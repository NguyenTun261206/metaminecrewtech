package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.SessionService;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;

/**
 * Xác thực email: gửi mã 6 số + liên kết (hết hạn sau 30 phút). Thành viên chưa xác thực vẫn đăng nhập, xem và sửa hồ sơ
 * bình thường; chỉ các việc gửi nội dung cho người khác (đăng bài, bình luận, chat, đăng ký sự kiện, ứng tuyển) cần xác thực,
 * và chỉ khi web đã bật gửi email (RESEND_API_KEY) cùng công tắc "Bắt buộc xác thực email".
 */
public final class EmailVerifyService {
    private static final SecureRandom RNG = new SecureRandom();

    private EmailVerifyService() {}

    public static boolean required() {
        return MailService.enabled() && SettingsService.flag("email_verify_required", true);
    }

    public static boolean verified(long userId) {
        return Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND email_verified_at IS NOT NULL", userId) > 0;
    }

    /** Chặn việc cần email đã xác thực (Admin và Leader được miễn). */
    public static void require(AuthUser u, String action) {
        if (u == null || !required() || !"MEMBER".equals(u.role())) return;
        if (!verified(u.id())) throw new ApiException(403, "Bạn cần xác thực email trước khi " + action + ". Vào menu tài khoản › Xác thực email để nhận mã.");
    }

    /** Tài khoản có sẵn trước khi có tính năng này được coi là đã xác thực (chạy một lần). */
    public static void backfill() {
        try {
            if (SettingsService.flag("v12_email_backfilled", false)) return;
            int n = Database.update("UPDATE users SET email_verified_at = COALESCE(created_at, NOW()) WHERE email_verified_at IS NULL");
            SettingsService.set("v12_email_backfilled", true);
            if (n > 0) System.out.println("[MMC] Đánh dấu " + n + " tài khoản cũ là đã xác thực email.");
        } catch (Exception e) {
            System.err.println("[MMC] Không đánh dấu được email cũ: " + e.getMessage());
        }
    }

    /** Gửi mã mới. Trả về câu thông báo cho người dùng. */
    public static String send(long userId, String ip) {
        if (!MailService.enabled()) throw new ApiException(503, "Web chưa bật gửi email (Admin cần đặt RESEND_API_KEY). Bạn vẫn dùng web bình thường.");
        Map<String, Object> u = Database.queryOne("SELECT full_name, email, email_verified_at FROM users WHERE id = ?", userId);
        if (u == null || u.get("email") == null || String.valueOf(u.get("email")).isBlank()) throw ApiException.badRequest("Tài khoản chưa có email. Thêm email ở Thông tin tài khoản trước.");
        if (u.get("emailVerifiedAt") != null) return "Email của bạn đã được xác thực.";
        if (Database.count("SELECT COUNT(*) FROM email_verifications WHERE user_id = ? AND created_at > NOW() - INTERVAL '60 seconds'", userId) > 0)
            throw new ApiException(429, "Bạn vừa yêu cầu mã. Chờ 1 phút rồi gửi lại nhé.");
        if (Database.count("SELECT COUNT(*) FROM email_verifications WHERE user_id = ? AND created_at > NOW() - INTERVAL '1 day'", userId) >= 8)
            throw new ApiException(429, "Bạn đã yêu cầu quá nhiều mã hôm nay. Thử lại vào ngày mai.");
        String code = String.format("%06d", RNG.nextInt(1_000_000));
        byte[] raw = new byte[24];
        RNG.nextBytes(raw);
        String token = HexFormat.of().formatHex(raw);
        String email = String.valueOf(u.get("email"));
        Database.update("UPDATE email_verifications SET used_at = NOW() WHERE user_id = ? AND used_at IS NULL", userId);
        Database.update("INSERT INTO email_verifications(user_id, email, code_hash, token_hash, expires_at) VALUES (?,?,?,?, NOW() + INTERVAL '30 minutes')",
                userId, email, SessionService.sha256("ev|" + userId + "|" + code), SessionService.sha256(token));
        String link = MailService.siteUrl() + "/xac-thuc-email.html?token=" + token;
        boolean ok = MailService.send(email, "Mã xác thực email Meta-mind-crew: " + code,
                "<p>Chào " + MailService.esc((String) u.get("fullName")) + ",</p>" +
                "<p>Mã xác thực email của bạn là:</p>" +
                "<p style=\"font-size:28px;font-weight:bold;letter-spacing:6px;color:#760009\">" + code + "</p>" +
                "<p>Hoặc bấm nút dưới đây (trong 30 phút):</p>" +
                "<p><a href=\"" + link + "\" style=\"display:inline-block;padding:10px 18px;background:#760009;color:#fff;border-radius:4px;text-decoration:none\">Xác thực email</a></p>" +
                "<p>Nếu bạn không tạo tài khoản Meta-mind-crew, hãy bỏ qua email này.</p>");
        if (!ok) throw new ApiException(502, "Chưa gửi được email. Kiểm tra lại địa chỉ email hoặc thử lại sau ít phút.");
        AuditService.security(userId, (String) u.get("fullName"), "EMAIL_VERIFY_SENT", "Gửi mã xác thực email tới " + mask(email), ip, null);
        return "Đã gửi mã 6 số tới " + mask(email) + ". Mã có hiệu lực 30 phút, nhớ xem cả mục Thư rác.";
    }

    public static void sendQuietly(long userId, String ip) {
        Thread.startVirtualThread(() -> { try { send(userId, ip); } catch (Exception ignored) { } });
    }

    public static void verifyCode(long userId, String code, String ip) {
        if (code == null || !code.trim().matches("\\d{6}")) throw ApiException.badRequest("Mã gồm 6 chữ số");
        Map<String, Object> v = Database.queryOne("SELECT ev.id, ev.attempts, ev.code_hash, ev.email = u.email AS same_email, u.full_name FROM email_verifications ev " +
                "JOIN users u ON u.id = ev.user_id WHERE ev.user_id = ? AND ev.used_at IS NULL AND ev.expires_at > NOW() ORDER BY ev.id DESC LIMIT 1", userId);
        if (v == null || !Boolean.TRUE.equals(v.get("sameEmail"))) throw ApiException.badRequest("Mã đã hết hạn hoặc chưa được gửi. Bấm \"Gửi lại mã\".");
        int attempts = ((Number) v.get("attempts")).intValue();
        if (attempts >= 5) throw ApiException.badRequest("Nhập sai quá 5 lần. Bấm \"Gửi lại mã\" để nhận mã mới.");
        if (!SessionService.sha256("ev|" + userId + "|" + code.trim()).equals(v.get("codeHash"))) {
            Database.update("UPDATE email_verifications SET attempts = attempts + 1 WHERE id = ?", v.get("id"));
            throw ApiException.badRequest("Mã không đúng (còn " + (4 - attempts) + " lần thử)");
        }
        markVerified(userId, ((Number) v.get("id")).longValue(), (String) v.get("fullName"), ip);
    }

    /** Bấm liên kết trong email (không cần đăng nhập). Trả về họ tên. */
    public static String verifyToken(String token, String ip) {
        if (token == null || !token.matches("[0-9a-f]{48}")) throw ApiException.badRequest("Liên kết xác thực không đúng");
        Map<String, Object> v = Database.queryOne("SELECT ev.id, ev.user_id, ev.email = u.email AS same_email, u.full_name FROM email_verifications ev JOIN users u ON u.id = ev.user_id " +
                "WHERE ev.token_hash = ? AND ev.used_at IS NULL AND ev.expires_at > NOW()", SessionService.sha256(token));
        if (v == null || !Boolean.TRUE.equals(v.get("sameEmail"))) throw ApiException.badRequest("Liên kết đã hết hạn hoặc đã dùng. Đăng nhập rồi bấm \"Gửi lại mã\".");
        long uid = ((Number) v.get("userId")).longValue();
        markVerified(uid, ((Number) v.get("id")).longValue(), (String) v.get("fullName"), ip);
        return (String) v.get("fullName");
    }

    static void markVerified(long userId, long vid, String name, String ip) {
        Database.update("UPDATE email_verifications SET used_at = NOW() WHERE user_id = ? AND used_at IS NULL", userId);
        Database.update("UPDATE users SET email_verified_at = NOW() WHERE id = ?", userId);
        AuditService.security(userId, name, "EMAIL_VERIFIED", "Đã xác thực email", ip, null);
    }

    public static String mask(String email) {
        int at = email.indexOf('@');
        if (at <= 1) return email;
        return email.charAt(0) + "•••" + email.substring(at - 1);
    }
}
