package vn.metamindcrew.db;

import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.security.PasswordHasher;
import vn.metamindcrew.service.AuditService;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Tạo bảng (schema.sql) và tài khoản Admin đầu tiên. Không nạp dữ liệu mẫu. */
public final class Migrator {
    private Migrator() {}

    public static void run(AppConfig cfg) {
        Database.runScript(resource("/db/schema.sql"));
        System.out.println("[MMC] Đã kiểm tra/tạo lược đồ cơ sở dữ liệu.");

        ensureAdmin(cfg);
        // Tham số nghiệp vụ: chỉ thêm khóa còn thiếu, không ghi đè giá trị Admin đã sửa.
        vn.metamindcrew.service.SettingsService.ensureDefaults();
        vn.metamindcrew.service.AssistantCheckService.seedDefaults();
        vn.metamindcrew.service.CommunityService.ensureGroupChannels();
    }

    /** Tạo tài khoản Admin đầu tiên nếu hệ thống chưa có Admin nào. */
    private static void ensureAdmin(AppConfig cfg) {
        if (Database.count("SELECT COUNT(*) FROM users WHERE role = 'ADMIN'") > 0) return;
        String pw = cfg.adminInitialPassword;
        boolean generated = false;
        if (pw == null || pw.isBlank()) {
            pw = PasswordHasher.randomPassword(12);
            generated = true;
        }
        Database.update("INSERT INTO users(full_name, username, email, password_hash, role, title, permissions, must_change_pw) " +
                        "VALUES ('Quản trị viên', ?, ?, ?, 'ADMIN', 'Quản trị viên hệ thống', 'Toàn quyền', ?) ON CONFLICT (username) DO NOTHING",
                cfg.adminUsername, cfg.adminEmail, PasswordHasher.hash(pw), generated);
        System.out.println("=================================================================");
        System.out.println("[MMC] Đã tạo tài khoản Admin: " + cfg.adminUsername);
        if (generated) System.out.println("[MMC] Mật khẩu tạm thời: " + pw + "  (hãy đổi ngay sau khi đăng nhập)");
        else System.out.println("[MMC] Mật khẩu: giá trị của ADMIN_INITIAL_PASSWORD");
        System.out.println("=================================================================");
        AuditService.system("Tạo tài khoản Admin khởi tạo @" + cfg.adminUsername);
    }

    private static String resource(String path) {
        try (InputStream in = Migrator.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("Thiếu tài nguyên " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
