package vn.metamindcrew.security;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.service.SettingsService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

/**
 * Phiên đăng nhập lưu ở máy chủ (như sessionRepository của HHT Tuyển sinh): token ngẫu nhiên gửi cho trình duyệt,
 * CSDL chỉ giữ SHA-256 của token. Nhờ vậy khóa tài khoản, đổi quyền, cấp lại mật khẩu hay "đăng xuất mọi thiết bị"
 * có hiệu lực ngay lập tức.
 */
public final class SessionService {
    private static final SecureRandom RNG = new SecureRandom();
    private static volatile long lastCleanup = 0;

    private SessionService() {}

    public static String create(long userId, String ip, String userAgent) {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        int ttl = SettingsService.integer("session_ttl_hours", 72);
        Database.update("INSERT INTO sessions(user_id, token_hash, ip, user_agent, expires_at) VALUES (?,?,?,?, NOW() + make_interval(hours => ?))",
                userId, sha256(token), ip, userAgent == null ? null : userAgent.substring(0, Math.min(300, userAgent.length())), ttl);
        vn.metamindcrew.service.NotificationService.deviceLogin(userId, userAgent, ip);
        logEvent(userId, true, "OK", ip, userAgent);
        cleanup();
        return token;
    }

    /** Nhật ký đăng nhập của chính người dùng (giữ 90 ngày). Lỗi ghi nhật ký không ảnh hưởng đăng nhập. */
    public static void logEvent(long userId, boolean success, String reason, String ip, String userAgent) {
        try {
            Database.update("INSERT INTO login_events(user_id, success, reason, ip, device) VALUES (?,?,?,?,?)",
                    userId, success, reason, ip, vn.metamindcrew.service.NotificationService.deviceLabel(userAgent == null ? "" : userAgent));
        } catch (Exception ignored) { }
    }

    /** Trả về người dùng của phiên còn hiệu lực (tài khoản đang hoạt động), ngược lại null. */
    public static AuthUser verify(String token) {
        if (token == null || token.length() < 20 || token.length() > 100) return null;
        String h = sha256(token);
        Map<String, Object> row = Database.queryOne(
                "SELECT s.id AS sid, u.id, u.username, u.full_name, u.role, s.last_seen_at < NOW() - INTERVAL '5 minutes' AS stale " +
                        "FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token_hash = ? AND s.expires_at > NOW() AND u.status = 'ACTIVE'", h);
        if (row == null) return null;
        if (Boolean.TRUE.equals(row.get("stale"))) {
            Database.update("UPDATE sessions SET last_seen_at = NOW() WHERE id = ?", row.get("sid"));
        }
        return new AuthUser(((Number) row.get("id")).longValue(), (String) row.get("username"), (String) row.get("fullName"), (String) row.get("role"));
    }

    public static void remove(String token) {
        if (token != null) Database.update("DELETE FROM sessions WHERE token_hash = ?", sha256(token));
    }

    /** Đăng xuất mọi thiết bị; trả về số phiên đã hủy. exceptToken: giữ lại phiên đang dùng (khi tự đổi mật khẩu). */
    public static int removeAllForUser(long userId, String exceptToken) {
        if (exceptToken == null) return Database.update("DELETE FROM sessions WHERE user_id = ?", userId);
        return Database.update("DELETE FROM sessions WHERE user_id = ? AND token_hash <> ?", userId, sha256(exceptToken));
    }

    public static long activeCount(long userId) {
        return Database.count("SELECT COUNT(*) FROM sessions WHERE user_id = ? AND expires_at > NOW()", userId);
    }

    private static final java.util.concurrent.atomic.AtomicBoolean CLEANING = new java.util.concurrent.atomic.AtomicBoolean();

    private static void cleanup() {
        if (System.currentTimeMillis() - lastCleanup < 3_600_000 || !CLEANING.compareAndSet(false, true)) return;
        try {
            lastCleanup = System.currentTimeMillis();
            Database.update("DELETE FROM sessions WHERE expires_at < NOW() - INTERVAL '1 day'");
        } finally {
            CLEANING.set(false);
        }
    }

    public static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
