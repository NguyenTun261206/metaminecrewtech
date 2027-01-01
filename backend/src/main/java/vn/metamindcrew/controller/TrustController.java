package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.Passkeys;
import vn.metamindcrew.security.PasswordHasher;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.security.SessionService;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.MailService;
import vn.metamindcrew.service.NotificationService;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** v14: passkey (vân tay / Face ID / Windows Hello), xuất dữ liệu của tôi, xóa tài khoản có 7 ngày suy nghĩ. */
public final class TrustController {
    private TrustController() {}

    static final RateLimiter PASSKEY_LIMIT = new RateLimiter(30, 10 * 60_000L);

    public static void register(Router r) {
        r.post("/api/auth/passkey/register/options", TrustController::regOptions);
        r.post("/api/auth/passkey/register", TrustController::regFinish);
        r.post("/api/auth/passkey/login/options", TrustController::loginOptions);
        r.post("/api/auth/passkey/login", TrustController::loginFinish);
        r.get("/api/me/passkeys", TrustController::listPasskeys);
        r.delete("/api/me/passkeys/{id}", TrustController::deletePasskey);
        r.get("/api/me/export", TrustController::exportMine);
        r.post("/api/me/delete-request", TrustController::requestDelete);
        r.delete("/api/me/delete-request", TrustController::cancelDelete);
    }

    // ---------------- Passkey ----------------

    static Object regOptions(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        if (Database.count("SELECT COUNT(*) FROM passkeys WHERE user_id = ?", u.id()) >= 10) throw ApiException.badRequest("Mỗi tài khoản tối đa 10 passkey");
        String ch = Passkeys.newChallenge();
        Database.update("DELETE FROM webauthn_challenges WHERE expires_at < NOW()");
        Database.update("INSERT INTO webauthn_challenges(challenge, user_id, kind, expires_at) VALUES (?,?, 'REG', NOW() + INTERVAL '5 minutes')", ch, u.id());
        Map<String, Object> me = Database.queryOne("SELECT username, full_name FROM users WHERE id = ?", u.id());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("challenge", ch);
        out.put("rp", Map.of("name", "Meta-mind-crew"));
        out.put("user", Map.of("id", Passkeys.b64u(ByteBuffer.allocate(8).putLong(u.id()).array()), "name", me.get("username"), "displayName", me.get("fullName")));
        out.put("pubKeyCredParams", List.of(Map.of("type", "public-key", "alg", -7), Map.of("type", "public-key", "alg", -257)));
        out.put("timeout", 120000);
        out.put("attestation", "none");
        out.put("authenticatorSelection", Map.of("residentKey", "required", "requireResidentKey", true, "userVerification", "required"));
        out.put("excludeCredentials", Database.query("SELECT credential_id AS id, 'public-key' AS type FROM passkeys WHERE user_id = ?", u.id()));
        return out;
    }

    static Object regFinish(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        byte[] cdj = Passkeys.unb64u(ctx.str("clientDataJSON"));
        String[] cd = Passkeys.clientData(cdj, "webauthn.create");
        if (Database.update("DELETE FROM webauthn_challenges WHERE challenge = ? AND user_id = ? AND kind = 'REG' AND expires_at > NOW()", cd[1], u.id()) == 0)
            throw ApiException.badRequest("Yêu cầu tạo passkey đã hết hạn, hãy thử lại");
        var a = Passkeys.verifyRegistration(cdj, Passkeys.unb64u(ctx.str("attestationObject")), cd[0]);
        String name = ctx.str("name");
        if (name == null || name.isBlank()) name = NotificationService.deviceLabel(ctx.userAgent());
        name = name.trim().length() > 80 ? name.trim().substring(0, 80) : name.trim();
        try {
            Database.update("INSERT INTO passkeys(user_id, credential_id, public_key, alg, sign_count, name) VALUES (?,?,?,?,?,?)",
                    u.id(), Passkeys.b64u(a.credId()), a.keyB64(), a.alg(), a.signCount(), name);
        } catch (vn.metamindcrew.db.Database.DbException e) {
            if (e.isUniqueViolation()) throw new ApiException(409, "Passkey này đã được thêm");
            throw e;
        }
        AuditService.action(ctx, "PASSKEY_ADD", "USER", u.id(), Map.of("name", name), "Thêm passkey " + name);
        NotificationService.notify(u.id(), "SECURITY", "Đã thêm passkey mới", "Passkey \"" + name + "\" vừa được thêm vào tài khoản. Nếu không phải bạn, hãy xóa nó ở Tài khoản › Bảo mật và đổi mật khẩu.", "tai-khoan.html#bao-mat", null);
        return Map.of("ok", true, "name", name);
    }

    static Object loginOptions(Ctx ctx) {
        PASSKEY_LIMIT.check("pk:" + ctx.clientIp(), "Thử quá nhiều lần, đợi 10 phút");
        String ch = Passkeys.newChallenge();
        Database.update("DELETE FROM webauthn_challenges WHERE expires_at < NOW()");
        Database.update("INSERT INTO webauthn_challenges(challenge, kind, expires_at) VALUES (?, 'AUTH', NOW() + INTERVAL '5 minutes')", ch);
        return Map.of("challenge", ch, "timeout", 120000, "userVerification", "required", "allowCredentials", List.of());
    }

    static Object loginFinish(Ctx ctx) {
        PASSKEY_LIMIT.check("pk:" + ctx.clientIp(), "Thử quá nhiều lần, đợi 10 phút");
        byte[] cdj = Passkeys.unb64u(ctx.str("clientDataJSON"));
        String[] cd = Passkeys.clientData(cdj, "webauthn.get");
        if (Database.update("DELETE FROM webauthn_challenges WHERE challenge = ? AND kind = 'AUTH' AND expires_at > NOW()", cd[1]) == 0)
            throw new ApiException(401, "Yêu cầu đăng nhập đã hết hạn, hãy thử lại");
        Map<String, Object> pk = Database.queryOne("SELECT p.id, p.user_id, p.public_key, p.alg, p.sign_count, u.status, u.full_name, u.username, u.role FROM passkeys p JOIN users u ON u.id = p.user_id WHERE p.credential_id = ?",
                Passkeys.b64u(Passkeys.unb64u(ctx.str("id"))));
        if (pk == null) throw new ApiException(401, "Passkey này chưa gắn với tài khoản nào trên web (có thể đã bị xóa)");
        long uid = ((Number) pk.get("userId")).longValue();
        if (!"ACTIVE".equals(pk.get("status"))) throw new ApiException(403, "Tài khoản đã bị khóa, vui lòng liên hệ ban điều phối");
        long count = Passkeys.verifyAssertion(cdj, Passkeys.unb64u(ctx.str("authenticatorData")), Passkeys.unb64u(ctx.str("signature")),
                (String) pk.get("publicKey"), ((Number) pk.get("alg")).intValue(), cd[0]);
        long old = ((Number) pk.get("signCount")).longValue();
        if (count != 0 && count <= old) {
            AuditService.security(uid, (String) pk.get("fullName"), "PASSKEY_CLONED", "Bộ đếm passkey không tăng: có thể passkey đã bị sao chép", ctx.clientIp(), null);
            throw new ApiException(401, "Passkey có dấu hiệu bị sao chép, hãy đăng nhập bằng mật khẩu và xóa passkey này");
        }
        if (vn.metamindcrew.service.SettingsService.flag("maintenance_mode", false) && "MEMBER".equals(pk.get("role")))
            throw new ApiException(503, "Hệ thống đang bảo trì, vui lòng quay lại sau");
        Database.update("UPDATE passkeys SET sign_count = ?, last_used_at = NOW() WHERE id = ?", count, pk.get("id"));
        Database.update("UPDATE users SET last_login_at = NOW(), failed_login_attempts = 0, locked_until = NULL WHERE id = ?", uid);
        AuditService.security(uid, (String) pk.get("fullName"), "LOGIN_PASSKEY", "Đăng nhập bằng passkey @" + pk.get("username"), ctx.clientIp(), null);
        return AuthController.session(uid, ctx);       // passkey đã là xác thực mạnh (thiết bị + vân tay/mã PIN), không hỏi thêm mã 2 lớp
    }

    static Object listPasskeys(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of("passkeys", Database.query("SELECT id, name, created_at, last_used_at FROM passkeys WHERE user_id = ? ORDER BY id DESC", u.id()));
    }

    static Object deletePasskey(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        if (Database.update("DELETE FROM passkeys WHERE id = ? AND user_id = ?", ctx.idParam(), u.id()) == 0) throw ApiException.notFound("passkey");
        AuditService.action(ctx, "PASSKEY_DELETE", "USER", u.id(), null, "Xóa một passkey");
        return Map.of("ok", true);
    }

    // ---------------- Xuất dữ liệu của tôi ----------------

    record Part(String file, String sql) {}
    static final List<Part> MINE = List.of(
            new Part("tai-khoan.json", "SELECT id, username, full_name, email, email_verified_at, school, major, title, role, status, avatar_url, cover_url, bio_long, skills_json, socials, free_time, lang, goals, cv, created_at, last_login_at FROM users WHERE id = ?"),
            new Part("ho-so-cong-khai.json", "SELECT * FROM members WHERE user_id = ?"),
            new Part("bai-cong-dong.json", "SELECT id, tag, title, body, status, created_at FROM community_posts WHERE author_id = ? ORDER BY id"),
            new Part("binh-luan.json", "SELECT id, post_id, body, created_at FROM community_comments WHERE author_id = ? ORDER BY id"),
            new Part("tin-nhan-chat.json", "SELECT m.id, c.slug AS channel, m.body, m.created_at FROM chat_messages m JOIN chat_channels c ON c.id = m.channel_id WHERE m.user_id = ? ORDER BY m.id"),
            new Part("du-an.json", "SELECT id, title, category, status, description, review_status, created_at FROM projects WHERE leader_user_id = ? OR submitted_by = ? ORDER BY id"),
            new Part("dang-ky-su-kien.json", "SELECT r.id, e.title, e.event_date, r.ticket_code, r.checked_in_at, r.created_at FROM event_registrations r JOIN events e ON e.id = r.event_id WHERE r.user_id = ? ORDER BY r.id"),
            new Part("chung-nhan.json", "SELECT * FROM certificates WHERE user_id = ? ORDER BY id"),
            new Part("tai-lieu.json", "SELECT id, title, description, category, created_at FROM documents WHERE uploaded_by = ? ORDER BY id"),
            new Part("tin-nhan-admin.json", "SELECT * FROM admin_messages WHERE sender_id = ? ORDER BY id"),
            new Part("thong-bao.json", "SELECT type, title, body, link, read_at, created_at FROM notifications WHERE user_id = ? ORDER BY id DESC LIMIT 2000"),
            new Part("nhat-ky-dang-nhap.json", "SELECT success, reason, ip, device, created_at FROM login_events WHERE user_id = ? ORDER BY id DESC"),
            new Part("lo-trinh.json", "SELECT s.path_id, s.title, p.done_at FROM learning_path_progress p JOIN learning_path_steps s ON s.id = p.step_id WHERE p.user_id = ? ORDER BY p.done_at"),
            new Part("passkey.json", "SELECT name, created_at, last_used_at FROM passkeys WHERE user_id = ?"));

    static Object exportMine(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        var om = vn.metamindcrew.http.Json.M.writerWithDefaultPrettyPrinter();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int files = 0;
        try (ZipOutputStream zip = new ZipOutputStream(bos)) {
            zip.putNextEntry(new ZipEntry("DOC-TRUOC.txt"));
            zip.write(("Dữ liệu của bạn trên Meta-mind-crew, xuất ngày " + LocalDate.now() + ".\n" +
                    "Mỗi tệp .json là một loại dữ liệu (tài khoản, bài viết, đăng ký sự kiện...). Mở bằng trình soạn thảo bất kỳ.\n" +
                    "Không có mật khẩu, mã xác thực 2 lớp hay khóa passkey trong gói này.\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (Part p : MINE) {
                Object data;
                try {
                    int n = p.sql().split("\\?", -1).length - 1;
                    Object[] args = new Object[n];
                    java.util.Arrays.fill(args, u.id());
                    data = Database.query(p.sql(), args);
                } catch (Exception e) { continue; }   // bảng chưa có ở bản database cũ: bỏ qua
                zip.putNextEntry(new ZipEntry(p.file()));
                zip.write(om.writeValueAsBytes(data));
                zip.closeEntry();
                files++;
            }
        } catch (java.io.IOException e) {
            throw new ApiException(500, "Không tạo được tệp xuất");
        }
        AuditService.action(ctx, "EXPORT_MINE", "USER", u.id(), Map.of("files", files), "Tải về dữ liệu của chính mình");
        return new HttpApp.RawResponse("application/zip", bos.toByteArray(),
                Map.of("Content-Disposition", "attachment; filename=\"du-lieu-cua-toi-" + LocalDate.now() + ".zip\"", "Cache-Control", "no-store"));
    }

    // ---------------- Xóa tài khoản (7 ngày suy nghĩ) ----------------

    static Object requestDelete(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> me = Database.queryOne("SELECT role, password_hash, password_random, email, email_verified_at, full_name FROM users WHERE id = ?", u.id());
        if ("ADMIN".equals(me.get("role")) && Database.count("SELECT COUNT(*) FROM users WHERE role = 'ADMIN' AND status = 'ACTIVE' AND id <> ?", u.id()) == 0)
            throw ApiException.badRequest("Bạn là Quản trị viên duy nhất. Hãy cấp quyền Admin cho người khác trước khi xóa tài khoản.");
        if (!Boolean.TRUE.equals(me.get("passwordRandom")) && !PasswordHasher.verify(String.valueOf(ctx.str("password")), (String) me.get("passwordHash")))
            throw ApiException.badRequest("Mật khẩu chưa đúng");
        Database.update("UPDATE users SET delete_requested_at = NOW() WHERE id = ?", u.id());
        AuditService.action(ctx, "ACCOUNT_DELETE_REQUEST", "USER", u.id(), null, "Yêu cầu xóa tài khoản (xóa sau 7 ngày)");
        NotificationService.notify(u.id(), "SECURITY", "Tài khoản sẽ bị xóa sau 7 ngày",
                "Bạn vừa yêu cầu xóa tài khoản. Trong 7 ngày, vào Tài khoản › Bảo mật bấm \"Hủy yêu cầu xóa\" để giữ lại.", "tai-khoan.html#bao-mat", null);
        return Map.of("ok", true, "deleteAt", java.time.Instant.now().plus(java.time.Duration.ofDays(7)).toString());
    }

    static Object cancelDelete(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Database.update("UPDATE users SET delete_requested_at = NULL WHERE id = ?", u.id());
        AuditService.action(ctx, "ACCOUNT_DELETE_CANCEL", "USER", u.id(), null, "Hủy yêu cầu xóa tài khoản");
        return Map.of("ok", true);
    }

    /**
     * Chạy định kỳ: tài khoản yêu cầu xóa quá 7 ngày được ẩn danh hóa (không xóa cứng để bài viết, dự án của nhóm không bị gãy):
     * xóa thông tin cá nhân, ảnh, phiên, passkey, hồ sơ công khai; tên hiện là "Thành viên đã rời".
     */
    public static void purgeDeleted() {
        for (var r : Database.query("SELECT id FROM users WHERE delete_requested_at < NOW() - INTERVAL '7 days' AND status <> 'DELETED'")) {
            long id = ((Number) r.get("id")).longValue();
            try {
                Database.tx(() -> {
                    Database.update("DELETE FROM sessions WHERE user_id = ?", id);
                    Database.update("DELETE FROM passkeys WHERE user_id = ?", id);
                    Database.update("DELETE FROM login_events WHERE user_id = ?", id);
                    Database.update("DELETE FROM notifications WHERE user_id = ?", id);
                    Database.update("DELETE FROM follows WHERE user_id = ? OR (target_type = 'USER' AND target_id = ?)", id, id);
                    Database.update("UPDATE members SET is_key_member = FALSE, user_id = NULL, email = NULL, contact_extra = NULL WHERE user_id = ?", id);
                    Database.update("UPDATE users SET status = 'DELETED', username = 'da-roi-' || id, email = 'da-roi-' || id || '@deleted.invalid', email_verified_at = NULL, full_name = 'Thành viên đã rời', " +
                            "avatar_url = NULL, cover_url = NULL, bio_long = NULL, skills_json = NULL, socials = NULL, cv = NULL, cv_public = FALSE, portfolio_public = FALSE, " +
                            "free_time = NULL, google_sub = NULL, totp_enabled = FALSE, totp_secret = NULL, totp_backup = NULL, calendar_token = NULL, telegram_chat_id = NULL, school = NULL, major = NULL, " +
                            "password_hash = ?, delete_requested_at = NULL WHERE id = ?", PasswordHasher.hash(Passkeys.newChallenge()), id);
                    return null;
                });
                AuditService.system("ACCOUNT_PURGED", Map.of("userId", id), "Đã xóa thông tin cá nhân của tài khoản #" + id + " sau 7 ngày");
            } catch (Exception e) {
                System.err.println("[PURGE] Tài khoản " + id + ": " + e.getMessage());
            }
        }
    }

    /** Nhắc 1 ngày trước khi xóa. */
    public static void remindDeletion() {
        for (var r : Database.query("SELECT id FROM users WHERE delete_requested_at BETWEEN NOW() - INTERVAL '6 days 1 hour' AND NOW() - INTERVAL '6 days' AND status = 'ACTIVE'"))
            NotificationService.notify(((Number) r.get("id")).longValue(), "SECURITY", "Ngày mai tài khoản của bạn sẽ bị xóa",
                    "Muốn giữ lại, vào Tài khoản › Bảo mật bấm \"Hủy yêu cầu xóa\".", "tai-khoan.html#bao-mat", null);
    }

}
