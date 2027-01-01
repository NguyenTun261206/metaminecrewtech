package vn.metamindcrew.controller;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.PasswordHasher;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.security.SecretBox;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.NotificationService;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

/**
 * Xác thực 2 lớp (TOTP, RFC 6238) bằng ứng dụng Google Authenticator / Microsoft Authenticator…
 * Đăng nhập: đúng mật khẩu -> nhận "vé" 5 phút -> nhập mã 6 số (hoặc mã dự phòng) -> có phiên.
 */
public final class TwoFactorController {
    private TwoFactorController() {}
    static final SecureRandom RNG = new SecureRandom();
    static final RateLimiter VERIFY_LIMIT = new RateLimiter(10, 10 * 60_000L);

    public static void register(Router r) {
        r.get("/api/auth/2fa", TwoFactorController::status);
        r.post("/api/auth/2fa/setup", TwoFactorController::setup);
        r.post("/api/auth/2fa/enable", TwoFactorController::enable);
        r.post("/api/auth/2fa/disable", TwoFactorController::disable);
        r.post("/api/auth/2fa/verify", TwoFactorController::verifyLogin);
        r.post("/api/admin/users/{id}/2fa/reset", TwoFactorController::adminReset);
    }

    // ---------------- TOTP ----------------

    static final String B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    static String base32(byte[] b) {
        StringBuilder s = new StringBuilder();
        int buf = 0, bits = 0;
        for (byte x : b) {
            buf = (buf << 8) | (x & 0xFF); bits += 8;
            while (bits >= 5) { s.append(B32.charAt((buf >> (bits - 5)) & 31)); bits -= 5; }
        }
        if (bits > 0) s.append(B32.charAt((buf << (5 - bits)) & 31));
        return s.toString();
    }

    static byte[] unbase32(String s) {
        ByteBuffer out = ByteBuffer.allocate(s.length() * 5 / 8 + 1);
        int buf = 0, bits = 0;
        for (char c : s.toUpperCase(Locale.ROOT).replaceAll("[^A-Z2-7]", "").toCharArray()) {
            buf = (buf << 5) | B32.indexOf(c); bits += 5;
            if (bits >= 8) { out.put((byte) ((buf >> (bits - 8)) & 0xFF)); bits -= 8; }
        }
        return Arrays.copyOf(out.array(), out.position());
    }

    public static String code(byte[] key, long counter) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array());
            int o = h[h.length - 1] & 0xF;
            int bin = ((h[o] & 0x7F) << 24) | ((h[o + 1] & 0xFF) << 16) | ((h[o + 2] & 0xFF) << 8) | (h[o + 3] & 0xFF);
            return String.format("%06d", bin % 1_000_000);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    static boolean check(String secretB32, String input) {
        if (input == null) return false;
        String c = input.replaceAll("\\s", "");
        if (!c.matches("\\d{6}")) return false;
        byte[] key = unbase32(secretB32);
        long step = System.currentTimeMillis() / 1000 / 30;
        for (long d = -1; d <= 1; d++) {
            if (MessageDigest.isEqual(code(key, step + d).getBytes(), c.getBytes())) return true;
        }
        return false;
    }

    static String sha(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : h) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** Mã 6 số hoặc mã dự phòng (dùng 1 lần). */
    static boolean verifyUser(long uid, String input) {
        Map<String, Object> r = Database.queryOne("SELECT totp_secret, totp_backup FROM users WHERE id = ?", uid);
        if (r == null || r.get("totpSecret") == null) return false;
        if (check(SecretBox.decrypt((String) r.get("totpSecret")), input)) return true;
        String in = input == null ? "" : input.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (in.length() == 10 && r.get("totpBackup") != null) {
            List<String> codes = new ArrayList<>(Arrays.asList(((String) r.get("totpBackup")).split(",")));
            if (codes.remove(sha(in))) {
                Database.update("UPDATE users SET totp_backup = ? WHERE id = ?", String.join(",", codes), uid);
                return true;
            }
        }
        return false;
    }

    // ---------------- Đăng nhập ----------------

    /** Gọi sau khi đã đúng mật khẩu: bật 2 lớp thì trả vé, không thì tạo phiên luôn. */
    public static Map<String, Object> loginOrChallenge(long uid, Ctx ctx) {
        if (Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND totp_enabled", uid) == 0) return AuthController.session(uid, ctx);
        byte[] b = new byte[24];
        RNG.nextBytes(b);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        Database.update("DELETE FROM login_tickets WHERE expires_at < NOW()");
        Database.update("INSERT INTO login_tickets(ticket_hash, user_id, expires_at) VALUES (?,?, NOW() + INTERVAL '5 minutes')", sha(ticket), uid);
        return Map.of("need2fa", true, "ticket", ticket);
    }

    static Object verifyLogin(Ctx ctx) {
        VERIFY_LIMIT.check("2fa:" + ctx.clientIp(), "Nhập sai quá nhiều lần, thử lại sau 10 phút");
        String ticket = Objects.toString(ctx.str("ticket"), "");
        Map<String, Object> t = Database.queryOne("SELECT user_id, attempts FROM login_tickets WHERE ticket_hash = ? AND expires_at > NOW()", sha(ticket));
        if (t == null) throw new ApiException(401, "Phiên xác thực đã hết hạn, hãy đăng nhập lại");
        long uid = ((Number) t.get("userId")).longValue();
        if (!verifyUser(uid, ctx.str("code"))) {
            int a = ((Number) t.get("attempts")).intValue() + 1;
            if (a >= 5) Database.update("DELETE FROM login_tickets WHERE ticket_hash = ?", sha(ticket));
            else Database.update("UPDATE login_tickets SET attempts = ? WHERE ticket_hash = ?", a, sha(ticket));
            vn.metamindcrew.security.SessionService.logEvent(uid, false, "WRONG_2FA", ctx.clientIp(), ctx.userAgent());
            Map<String, Object> u = Database.queryOne("SELECT full_name FROM users WHERE id = ?", uid);
            AuditService.security(uid, (String) u.get("fullName"), "LOGIN_2FA_FAILED", "Nhập sai mã xác thực 2 lớp (lần " + a + "/5)", ctx.clientIp(), null);
            throw ApiException.badRequest(a >= 5 ? "Sai quá 5 lần, hãy đăng nhập lại" : "Mã xác thực chưa đúng");
        }
        Database.update("DELETE FROM login_tickets WHERE ticket_hash = ?", sha(ticket));
        return AuthController.session(uid, ctx);
    }

    // ---------------- Cài đặt ----------------

    static Object status(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> r = Database.queryOne("SELECT totp_enabled, totp_backup FROM users WHERE id = ?", u.id());
        String bk = (String) r.get("totpBackup");
        return Map.of("enabled", Boolean.TRUE.equals(r.get("totpEnabled")), "backupLeft", bk == null || bk.isBlank() ? 0 : bk.split(",").length,
                "recommended", u.isStaff());
    }

    static Object setup(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        if (Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND totp_enabled", u.id()) > 0) throw ApiException.badRequest("Xác thực 2 lớp đang bật. Tắt trước nếu muốn đổi điện thoại.");
        byte[] k = new byte[20];
        RNG.nextBytes(k);
        String secret = base32(k);
        Database.update("UPDATE users SET totp_secret = ? WHERE id = ?", SecretBox.encrypt(secret), u.id());
        String label = URLEncoder.encode("Meta-mind-crew:" + u.username(), StandardCharsets.UTF_8).replace("+", "%20");
        return Map.of("secret", secret, "otpauth", "otpauth://totp/" + label + "?secret=" + secret + "&issuer=Meta-mind-crew&digits=6&period=30");
    }

    static Object enable(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> r = Database.queryOne("SELECT totp_secret FROM users WHERE id = ?", u.id());
        if (r.get("totpSecret") == null) throw ApiException.badRequest("Hãy bấm Bắt đầu cài đặt trước");
        if (!check(SecretBox.decrypt((String) r.get("totpSecret")), ctx.str("code"))) throw ApiException.badRequest("Mã chưa đúng. Kiểm tra giờ trên điện thoại và thử mã mới.");
        List<String> plain = new ArrayList<>(), hashed = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            StringBuilder c = new StringBuilder();
            for (int j = 0; j < 10; j++) c.append(B32.charAt(RNG.nextInt(32)));
            plain.add(c.substring(0, 5) + "-" + c.substring(5));
            hashed.add(sha(c.toString()));
        }
        Database.update("UPDATE users SET totp_enabled = TRUE, totp_backup = ? WHERE id = ?", String.join(",", hashed), u.id());
        AuditService.action(ctx, "2FA_ENABLE", "USER", u.id(), "Bật xác thực 2 lớp");
        NotificationService.notify(u.id(), "SECURITY", "Đã bật xác thực 2 lớp", "Từ nay đăng nhập cần mã từ ứng dụng trên điện thoại.", null, null);
        return Map.of("ok", true, "backupCodes", plain);
    }

    static Object disable(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> r = Database.queryOne("SELECT password_hash FROM users WHERE id = ?", u.id());
        if (!PasswordHasher.verify(Objects.toString(ctx.str("password"), ""), (String) r.get("passwordHash"))) throw ApiException.badRequest("Mật khẩu chưa đúng");
        if (!verifyUser(u.id(), ctx.str("code"))) throw ApiException.badRequest("Mã xác thực chưa đúng");
        Database.update("UPDATE users SET totp_enabled = FALSE, totp_secret = NULL, totp_backup = NULL WHERE id = ?", u.id());
        AuditService.action(ctx, "2FA_DISABLE", "USER", u.id(), "Tắt xác thực 2 lớp");
        NotificationService.notify(u.id(), "SECURITY", "Đã tắt xác thực 2 lớp", "Nếu không phải bạn, hãy đổi mật khẩu ngay.", null, null);
        return Map.of("ok", true);
    }

    /** Người dùng mất điện thoại: Admin tắt giúp. */
    static Object adminReset(Ctx ctx) {
        ctx.requirePermission("STAFF_MANAGEMENT");
        long id = ctx.idParam();
        Map<String, Object> t = Database.queryOne("SELECT username FROM users WHERE id = ?", id);
        if (t == null) throw ApiException.notFound("tài khoản");
        Database.update("UPDATE users SET totp_enabled = FALSE, totp_secret = NULL, totp_backup = NULL WHERE id = ?", id);
        AuditService.action(ctx, "2FA_RESET", "USER", id, "Tắt xác thực 2 lớp giúp @" + t.get("username"));
        NotificationService.notify(id, "SECURITY", "Admin đã tắt xác thực 2 lớp của bạn", "Hãy bật lại ở Tài khoản › Bảo mật.", null, null);
        return Map.of("ok", true);
    }
}
