package vn.metamindcrew.db;

import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.security.PasswordHasher;
import vn.metamindcrew.service.AuditService;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Tạo bảng (schema.sql), nạp dữ liệu mẫu (seed.sql) và tài khoản mặc định. */
public final class Migrator {
    private Migrator() {}

    public static void run(AppConfig cfg) {
        Database.runScript(resource("/db/schema.sql"));
        System.out.println("[MMC] Đã kiểm tra/tạo lược đồ cơ sở dữ liệu.");

        if (cfg.seedDemoData && Database.count("SELECT COUNT(*) FROM members") == 0) {
            Database.runScript(resource("/db/seed.sql"));
            System.out.println("[MMC] Đã nạp dữ liệu mẫu từ thiết kế Stitch.");
        }
        ensureAdmin(cfg);
        if (cfg.seedDemoData) ensureDemoAccounts();
        // Tham số nghiệp vụ: chỉ thêm khóa còn thiếu, không ghi đè giá trị Admin đã sửa.
        vn.metamindcrew.service.SettingsService.ensureDefaults();
        vn.metamindcrew.service.AssistantCheckService.seedDefaults();
        vn.metamindcrew.service.DataResetService.runOnceV2Reset(cfg);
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
        Database.update("INSERT INTO users(full_name, username, email, password_hash, role, title, permissions, avatar_url, must_change_pw) " +
                        "VALUES (?, ?, ?, ?, 'ADMIN', 'Quản trị viên hệ thống', 'Toàn quyền', " +
                        "(SELECT avatar_url FROM members WHERE slug = 'minh-anh'), ?) ON CONFLICT (username) DO NOTHING",
                cfg.seedDemoData ? "Nguyễn Minh Anh" : "Quản trị viên", cfg.adminUsername, cfg.adminEmail, PasswordHasher.hash(pw), generated);
        Database.update("UPDATE members SET user_id = (SELECT id FROM users WHERE username = ?) WHERE slug = 'minh-anh' AND user_id IS NULL",
                cfg.adminUsername);
        System.out.println("=================================================================");
        System.out.println("[MMC] Đã tạo tài khoản Admin: " + cfg.adminUsername);
        if (generated) System.out.println("[MMC] Mật khẩu tạm thời: " + pw + "  (hãy đổi ngay sau khi đăng nhập)");
        else System.out.println("[MMC] Mật khẩu: giá trị của ADMIN_INITIAL_PASSWORD");
        System.out.println("=================================================================");
        AuditService.system("Tạo tài khoản Admin khởi tạo @" + cfg.adminUsername);
    }

    /** Tài khoản Leader/Thành viên mẫu theo thiết kế (mật khẩu ngẫu nhiên, Admin cấp lại khi cần). */
    private static void ensureDemoAccounts() {
        if (Database.count("SELECT COUNT(*) FROM users") > 1) return;
        Object[][] demo = {
                {"Trần Thảo Vy", "thaovy_neu", "thaovy@metamindcrew.vn", "LEADER", "ACTIVE", "ĐH Kinh tế Quốc dân", "Marketing", "Trưởng ban Nội dung", "Quản lý Bài báo & Truyền thông", "thao-vy"},
                {"Lê Hoàng Nam", "hoangnam_khtn", "hoangnam@metamindcrew.vn", "LEADER", "ACTIVE", "ĐH Khoa học Tự nhiên", "Khoa học Dữ liệu", "Phụ trách Dự án", "Quản lý Dự án & Nhóm nghiên cứu", "hoang-nam"},
                {"Phạm Gia Hân", "giahan_kt", "giahan@metamindcrew.vn", "MEMBER", "ACTIVE", "ĐH Kiến trúc", "Thiết kế đồ họa", "Thiết kế Sản phẩm", null, "gia-han"},
                {"Nguyễn Minh Quân", "minhquan_bk", "minhquan@sv.edu.vn", "MEMBER", "ACTIVE", "ĐH Bách Khoa", "Công nghệ", null, null, null},
                {"Hoàng Lan Phương", "lanphuong_neu", "lanphuong@sv.edu.vn", "MEMBER", "ACTIVE", "ĐH Kinh tế Quốc dân", "Marketing", null, null, null},
                {"Trần Đức Thịnh", "ducthinh_kt", "ducthinh@sv.edu.vn", "MEMBER", "LOCKED", "ĐH Kiến trúc", "Thiết kế đồ họa", null, null, null},
        };
        for (Object[] d : demo) {
            Database.update("INSERT INTO users(full_name, username, email, password_hash, role, status, school, major, title, permissions, avatar_url) " +
                            "VALUES (?,?,?,?,?,?,?,?,?,?, (SELECT avatar_url FROM members WHERE slug = ?)) ON CONFLICT DO NOTHING",
                    d[0], d[1], d[2], PasswordHasher.hash(PasswordHasher.randomPassword(16)), d[3], d[4], d[5], d[6], d[7], d[8], d[9]);
            if (d[9] != null) {
                Database.update("UPDATE members SET user_id = (SELECT id FROM users WHERE username = ?) WHERE slug = ? AND user_id IS NULL", d[1], d[9]);
            }
        }
        // Gắn Leader phụ trách cho các dự án mẫu
        Database.update("UPDATE projects SET leader_user_id = (SELECT id FROM users WHERE username = 'hoangnam_khtn') WHERE leader_user_id IS NULL");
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
