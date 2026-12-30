package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.security.AuthUser;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/** Sao lưu toàn bộ dữ liệu nghiệp vụ thành JSON (lưu trong bảng backups) và khôi phục lại. */
public final class BackupService {
    /** Thứ tự bảng theo quan hệ khóa ngoại (cha trước, con sau). */
    static final List<String> TABLES = List.of(
            "users", "members", "projects", "project_members", "articles", "article_members",
            "events", "candidates", "leader_nominations", "admin_messages", "appointments", "reports", "settings",
            "media", "profile_requests", "event_registrations",
            "crew_groups", "group_members", "group_tasks", "community_posts", "community_comments", "community_reactions",
            "community_saves", "content_reports", "chat_channels", "chat_messages", "chat_reads",
            "chat_channel_members", "chat_reactions", "user_blocks", "polls", "poll_votes", "attendance_sessions", "attendance_records", "courses", "course_lessons", "course_progress", "certificates",
            "project_tasks", "project_join_requests", "applications", "comment_votes", "mentors", "mentor_bookings", "challenges", "challenge_submissions", "moderation_actions");
    // Thư viện tài liệu (documents, document_files) không nằm trong bản sao lưu cho nhẹ, và khôi phục không xóa thư viện.
    /** Bảng không có cột id tự tăng (khóa ghép). */
    static final java.util.Set<String> NO_ID = java.util.Set.of("article_members", "settings", "group_members",
            "community_reactions", "community_saves", "chat_reads", "chat_channel_members", "chat_reactions", "user_blocks",
            "poll_votes", "attendance_records", "course_progress", "comment_votes", "mentors");

    private static final int KEEP = 14;

    private BackupService() {}

    public static Map<String, Object> create(String kind, vn.metamindcrew.http.Ctx ctx, ZoneId zone) {
        AuthUser actor = ctx == null ? null : ctx.user;
        ObjectNode data = Json.obj();
        for (String t : TABLES) {
            Map<String, Object> row = Database.queryOne("SELECT COALESCE(json_agg(t), '[]'::json)::text AS rows FROM " + t + " t");
            data.set(t, Json.parse((String) row.get("rows")));
        }
        data.put("_version", 1);
        String json = data.toString();
        String name = "backup_" + ZonedDateTime.now(zone).format(DateTimeFormatter.ofPattern("yyyy_MM_dd_HHmm")) + ".json";
        long id = Database.insert("INSERT INTO backups(file_name, kind, size_bytes, data, created_by) VALUES (?,?,?,?,?)",
                name, kind, (long) json.getBytes(StandardCharsets.UTF_8).length, Database.jsonb(json), actor == null ? null : actor.id());
        // Giữ lại tối đa KEEP bản gần nhất
        Database.update("DELETE FROM backups WHERE id NOT IN (SELECT id FROM backups ORDER BY created_at DESC LIMIT " + KEEP + ")");
        if (actor == null) AuditService.system("BACKUP_AUTO", Map.of("file", name), "Hoàn tất sao lưu dữ liệu tự động " + name);
        else AuditService.action(ctx, "BACKUP_CREATE", "BACKUP", id, Map.of("file", name), "Tạo bản sao lưu thủ công " + name);
        return Database.queryOne("SELECT id, file_name, kind, size_bytes, created_at FROM backups WHERE id = ?", id);
    }

    public static void restore(long id, vn.metamindcrew.http.Ctx ctx) {
        Map<String, Object> b = Database.queryOne("SELECT file_name, data FROM backups WHERE id = ?", id);
        if (b == null) throw ApiException.notFound("bản sao lưu");
        JsonNode data = (JsonNode) b.get("data");
        // Trước khi khôi phục, tự sao lưu trạng thái hiện tại để có đường lui.
        create("MANUAL", ctx, ZoneId.of(vn.metamindcrew.config.AppConfig.get().timezone));
        Database.tx(() -> {
            // Khôi phục cả bảng không cần chép từng dòng vào lịch sử thay đổi.
            Database.queryOne("SELECT set_config('mmc.skip_revision', 'on', true)");
            for (int i = TABLES.size() - 1; i >= 0; i--) Database.update("DELETE FROM " + TABLES.get(i));
            for (String t : TABLES) {
                JsonNode rows = data.get(t);
                if (rows == null || rows.isEmpty()) continue;
                Database.update("INSERT INTO " + t + " SELECT * FROM json_populate_recordset(NULL::" + t + ", ?::json)", rows.toString());
                if (!NO_ID.contains(t)) {
                    Database.queryOne("SELECT setval(pg_get_serial_sequence('" + t + "', 'id'), GREATEST((SELECT COALESCE(MAX(id), 0) FROM " + t + "), 1))");
                }
            }
            return null;
        });
        SettingsService.invalidate();
        CommunityService.ensureChannels();   // bản sao lưu cũ (trước v3) không có kênh chat
        AuditService.action(ctx, "BACKUP_RESTORE", "BACKUP", id, Map.of("file", b.get("fileName")), "Khôi phục dữ liệu từ bản sao lưu " + b.get("fileName"));
    }

    public static byte[] download(long id) {
        Map<String, Object> b = Database.queryOne("SELECT data::text AS data FROM backups WHERE id = ?", id);
        if (b == null) throw ApiException.notFound("bản sao lưu");
        return ((String) b.get("data")).getBytes(StandardCharsets.UTF_8);
    }
}
