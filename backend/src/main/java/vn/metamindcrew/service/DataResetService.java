package vn.metamindcrew.service;

import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.Ctx;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Xóa toàn bộ dữ liệu nội dung để bắt đầu lại: tự sao lưu trước, giữ lại tài khoản Admin,
 * cấu hình, khóa AI, bộ câu hỏi chuẩn, các bản sao lưu và nhật ký.
 */
public final class DataResetService {
    /** Thứ tự xóa: bảng con trước, bảng cha sau. */
    static final String[] TABLES = {"event_registrations", "profile_requests", "project_members", "article_members", "leader_nominations",
            "admin_messages", "appointments", "reports", "page_visits", "import_batches", "ai_usage", "ai_check_runs", "candidates",
            "events", "articles", "projects", "members", "media", "data_revisions"};

    private DataResetService() {}

    public static Map<String, Object> wipe(Ctx ctx, String reason) {
        Map<String, Object> backup = BackupService.create("MANUAL", ctx, ZoneId.of(AppConfig.get().timezone));
        Map<String, Object> counts = new LinkedHashMap<>();
        Database.tx(() -> {
            Database.queryOne("SELECT set_config('mmc.skip_revision', 'on', true)");
            for (String t : TABLES) {
                if (Database.count("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = ?", t) == 0) continue;
                counts.put(t, Database.update("DELETE FROM " + t));
            }
            counts.put("users", Database.update("DELETE FROM users WHERE role <> 'ADMIN'"));
            // Ảnh đại diện Admin có thể trỏ tới ảnh mẫu đã xóa
            Database.update("UPDATE users SET avatar_url = NULL WHERE avatar_url LIKE 'assets/img/members/%' OR avatar_url LIKE '/api/media/%'");
            return null;
        });
        String detail = reason + " (đã tự sao lưu " + backup.get("fileName") + ")";
        if (ctx == null) AuditService.system("DATA_RESET", Map.of("backup", backup.get("fileName"), "counts", counts), detail);
        else AuditService.action(ctx, "DATA_RESET", "SYSTEM", null, Map.of("backup", backup.get("fileName"), "counts", counts), detail);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("backup", backup.get("fileName"));
        out.put("counts", counts);
        return out;
    }

    /**
     * Bản nâng cấp v2 (12/2026): xóa MỘT LẦN toàn bộ dữ liệu mẫu/dữ liệu cũ khi chạy lần đầu, theo yêu cầu bắt đầu lại từ đầu.
     * Dấu đã chạy lưu ở bảng app_meta (không nằm trong bản sao lưu) nên khôi phục bản sao lưu cũ không làm nó chạy lại.
     */
    public static void runOnceV2Reset(AppConfig cfg) {
        if (cfg.seedDemoData) return;
        if (Database.count("SELECT COUNT(*) FROM app_meta WHERE key = 'v2_data_reset'") > 0) return;
        boolean hasData = Database.count("SELECT (SELECT COUNT(*) FROM members) + (SELECT COUNT(*) FROM projects) + (SELECT COUNT(*) FROM articles) " +
                "+ (SELECT COUNT(*) FROM events) + (SELECT COUNT(*) FROM users WHERE role <> 'ADMIN')") > 0;
        if (hasData) {
            Map<String, Object> r = wipe(null, "Nâng cấp bản mới: xóa toàn bộ dữ liệu cũ để bắt đầu lại");
            System.out.println("[MMC] Đã xóa dữ liệu cũ khi nâng cấp. Bản sao lưu: " + r.get("backup"));
        }
        Database.update("INSERT INTO app_meta(key, value) VALUES ('v2_data_reset', NOW()::text) ON CONFLICT (key) DO NOTHING");
    }
}
