package vn.metamindcrew.tools;

import vn.metamindcrew.security.PasswordHasher;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/**
 * Đặt lại mật khẩu một tài khoản (mặc định Admin đầu tiên) ngay trên máy chủ, khi quên mật khẩu hoặc bị khóa.
 *   DATABASE_URL=... java -cp metamindcrew-backend.jar vn.metamindcrew.tools.ResetAdmin [ten_dang_nhap]
 * In ra tên đăng nhập + mật khẩu mới; gỡ tạm khóa; bắt đổi mật khẩu khi đăng nhập.
 */
public final class ResetAdmin {
    public static void main(String[] args) throws Exception {
        String url = System.getenv("DATABASE_URL");
        if (url == null || url.isBlank()) { System.err.println("Thiếu DATABASE_URL"); System.exit(1); }
        String[] j = vn.metamindcrew.config.AppConfig.toJdbcPublic(url);
        String pw = PasswordHasher.randomPassword(12);
        try (Connection c = DriverManager.getConnection(j[0], j[1], j[2])) {
            String user = args.length > 0 ? args[0] : null;
            if (user == null) {
                try (PreparedStatement ps = c.prepareStatement("SELECT username FROM users WHERE role = 'ADMIN' AND status <> 'DELETED' ORDER BY id LIMIT 1"); ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) { System.err.println("Chưa có tài khoản Admin nào (backend chưa chạy lần đầu?)"); System.exit(1); }
                    user = rs.getString(1);
                }
            }
            try (PreparedStatement ps = c.prepareStatement("UPDATE users SET password_hash = ?, must_change_pw = TRUE, failed_login_attempts = 0, locked_until = NULL, " +
                    "status = CASE WHEN status = 'LOCKED' THEN 'ACTIVE' ELSE status END WHERE lower(username) = lower(?) OR lower(email) = lower(?)")) {
                ps.setString(1, PasswordHasher.hash(pw)); ps.setString(2, user); ps.setString(3, user);
                if (ps.executeUpdate() == 0) { System.err.println("Không tìm thấy tài khoản: " + user); System.exit(1); }
            }
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sessions WHERE user_id = (SELECT id FROM users WHERE lower(username) = lower(?) OR lower(email) = lower(?))")) {
                ps.setString(1, user); ps.setString(2, user); ps.executeUpdate();
            } catch (Exception ignored) { }
            System.out.println("Tên đăng nhập: " + user);
            System.out.println("Mật khẩu mới:  " + pw + "   (web sẽ bắt đổi sau khi đăng nhập)");
        }
    }
}
