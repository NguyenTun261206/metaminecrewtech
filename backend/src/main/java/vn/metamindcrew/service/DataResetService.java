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
    static final String[] TABLES = {"reward_redemptions", "rewards", "point_adjustments", "survey_responses", "job_applications", "jobs", "study_sessions", "study_group_members", "study_groups", "meeting_notes", "asset_loans", "assets", "budget_entries", "approval_history", "idea_votes", "ideas", "follows", "client_errors", "login_tickets", "moderation_actions", "course_progress", "certificates", "course_lessons", "courses", "challenge_submissions", "challenges", "mentor_bookings", "mentors", "comment_votes", "applications", "project_join_requests", "project_tasks", "known_devices", "notification_prefs", "poll_votes", "polls", "chat_reactions", "chat_channel_members", "user_blocks", "attendance_records",
            "attendance_sessions", "document_files", "documents", "notifications", "password_resets", "chat_reads", "chat_messages", "content_reports", "community_saves", "community_reactions",
            "community_comments", "community_posts", "group_tasks", "group_members", "crew_groups", "event_registrations", "profile_requests", "project_members", "article_members", "leader_nominations",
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
            counts.put("chat_channels", Database.update("DELETE FROM chat_channels WHERE kind NOT IN ('PUBLIC','STAFF')"));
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
}
