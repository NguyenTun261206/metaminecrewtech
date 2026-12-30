package vn.metamindcrew.controller;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.service.*;
import vn.metamindcrew.util.Xlsx;

import java.io.ByteArrayOutputStream;
import java.lang.management.ManagementFactory;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** v9: biểu đồ cho Admin, xuất toàn bộ dữ liệu ra Excel (zip), trang sức khỏe hệ thống + cảnh báo tự động. */
public final class OpsController {
    private OpsController() {}
    static final long STARTED = System.currentTimeMillis();

    public static void register(Router r) {
        r.get("/api/admin/charts", OpsController::charts);
        r.get("/api/admin/export/all", OpsController::exportAll);
        r.get("/api/admin/health", OpsController::health);
    }

    // ---------------- Biểu đồ ----------------

    static Object charts(Ctx ctx) {
        ctx.requirePermission("ANALYTICS");
        int days = ctx.qInt("days", 90, 14, 365);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("growth", Database.query("SELECT to_char(w, 'YYYY-MM-DD') AS week, " +
                "(SELECT COUNT(*) FROM users u WHERE u.role <> 'ADMIN' AND u.created_at >= w AND u.created_at < w + INTERVAL '7 days') AS new_members, " +
                "(SELECT COUNT(*) FROM users u WHERE u.role <> 'ADMIN' AND u.created_at < w + INTERVAL '7 days') AS total " +
                "FROM generate_series(date_trunc('week', NOW() - make_interval(days => ?)), date_trunc('week', NOW()), INTERVAL '7 days') w ORDER BY w", days));
        out.put("activity", Database.query("SELECT to_char(w, 'YYYY-MM-DD') AS week, " +
                "(SELECT COUNT(*) FROM community_posts p WHERE p.created_at >= w AND p.created_at < w + INTERVAL '7 days') AS posts, " +
                "(SELECT COUNT(*) FROM community_comments c WHERE c.created_at >= w AND c.created_at < w + INTERVAL '7 days') AS comments, " +
                "(SELECT COUNT(*) FROM chat_messages m WHERE m.created_at >= w AND m.created_at < w + INTERVAL '7 days') AS messages " +
                "FROM generate_series(date_trunc('week', NOW() - make_interval(days => ?)), date_trunc('week', NOW()), INTERVAL '7 days') w ORDER BY w", days));
        out.put("groups", Database.query("SELECT g.name, " +
                "(SELECT COUNT(*) FROM community_posts p JOIN group_members gm ON gm.user_id = p.author_id AND gm.group_id = g.id WHERE p.created_at > NOW() - make_interval(days => ?)) AS posts, " +
                "(SELECT COUNT(*) FROM group_tasks t WHERE t.group_id = g.id AND t.status = 'DONE' AND t.updated_at > NOW() - make_interval(days => ?)) AS tasks_done, " +
                "(SELECT COUNT(*) FROM attendance_records r JOIN attendance_sessions s ON s.id = r.session_id WHERE s.group_id = g.id AND r.checked_at > NOW() - make_interval(days => ?)) AS attendances " +
                "FROM crew_groups g ORDER BY g.name", days, days, days));
        out.put("sources", Database.query("SELECT COALESCE(source, 'Trực tiếp') AS label, COUNT(*) AS n FROM page_visits WHERE visited_at > NOW() - make_interval(days => ?) GROUP BY 1 ORDER BY n DESC LIMIT 8", days));
        out.put("devices", Database.query("SELECT device AS label, COUNT(*) AS n FROM page_visits WHERE visited_at > NOW() - make_interval(days => ?) GROUP BY 1 ORDER BY n DESC", days));
        out.put("schools", Database.query("SELECT school AS label, COUNT(*) AS n FROM users WHERE status = 'ACTIVE' AND role <> 'ADMIN' AND NULLIF(TRIM(school), '') IS NOT NULL GROUP BY school ORDER BY n DESC LIMIT 8"));
        out.put("days", days);
        return out;
    }

    // ---------------- Xuất toàn bộ dữ liệu ----------------

    record Sheet(String file, String title, String sql, List<String> head) {}

    static final List<Sheet> SHEETS = List.of(
            new Sheet("tai-khoan", "Tài khoản", "SELECT full_name, username, email, role, status, school, major, created_at, last_seen_at FROM users ORDER BY id",
                    List.of("Họ tên", "Tên đăng nhập", "Email", "Vai trò", "Trạng thái", "Trường", "Ngành", "Tạo lúc", "Lần cuối vào")),
            new Sheet("ho-so-cong-khai", "Hồ sơ công khai", "SELECT full_name, slug, position, field, school, major, email, is_key_member FROM members ORDER BY sort_order, id",
                    List.of("Họ tên", "Đường dẫn", "Vị trí", "Lĩnh vực", "Trường", "Ngành", "Email", "Thành viên chủ chốt")),
            new Sheet("du-an", "Dự án", "SELECT title, slug, category, year, status, is_published, (SELECT string_agg(member_name || COALESCE(' (' || responsibility || ')', ''), '; ') FROM project_members pm WHERE pm.project_id = p.id) FROM projects p ORDER BY sort_order, id",
                    List.of("Tên", "Đường dẫn", "Lĩnh vực", "Năm", "Trạng thái", "Đang hiện", "Người tham gia")),
            new Sheet("su-kien", "Sự kiện", "SELECT title, event_date, start_time, location, capacity, (SELECT COUNT(*) FROM event_registrations r WHERE r.event_id = e.id), is_open FROM events e ORDER BY event_date",
                    List.of("Tên", "Ngày", "Giờ", "Địa điểm", "Số chỗ", "Đăng ký trên web", "Mở đăng ký")),
            new Sheet("dang-ky-su-kien", "Đăng ký sự kiện", "SELECT e.title, r.full_name, r.email, r.phone, r.school, r.note, r.created_at FROM event_registrations r JOIN events e ON e.id = r.event_id ORDER BY e.event_date, r.created_at",
                    List.of("Sự kiện", "Họ tên", "Email", "Điện thoại", "Trường", "Ghi chú", "Lúc")),
            new Sheet("bai-bao", "Bài báo", "SELECT title, source, published_date, status, url, submitted_name FROM articles ORDER BY id",
                    List.of("Tiêu đề", "Nguồn", "Ngày đăng", "Trạng thái", "Đường dẫn", "Người gửi")),
            new Sheet("thi-sinh", "Thí sinh tiềm năng", "SELECT full_name, school, email, phone, stage, score, source, note, created_at FROM candidates ORDER BY id",
                    List.of("Họ tên", "Trường", "Email", "Điện thoại", "Giai đoạn", "Điểm", "Nguồn", "Ghi chú", "Tạo lúc")),
            new Sheet("nhom", "Nhóm & thành viên", "SELECT g.name, l.full_name, u.full_name, gm.role_label, gm.joined_at FROM crew_groups g LEFT JOIN users l ON l.id = g.leader_id LEFT JOIN group_members gm ON gm.group_id = g.id LEFT JOIN users u ON u.id = gm.user_id ORDER BY g.name, u.full_name",
                    List.of("Nhóm", "Leader", "Thành viên", "Vai trò", "Vào nhóm lúc")),
            new Sheet("don-ung-tuyen", "Đơn ứng tuyển", "SELECT full_name, email, phone, school, major, skills, status, ai_score, created_at FROM applications ORDER BY id",
                    List.of("Họ tên", "Email", "Điện thoại", "Trường", "Ngành", "Kỹ năng", "Trạng thái", "Điểm sơ bộ", "Gửi lúc")),
            new Sheet("chung-nhan", "Giấy chứng nhận", "SELECT code, full_name, title, issued_at, revoked FROM certificates ORDER BY id",
                    List.of("Mã", "Họ tên", "Nội dung", "Cấp lúc", "Đã thu hồi")));

    static Object exportAll(Ctx ctx) {
        AuthUser u = ctx.requirePermission("STAFF_MANAGEMENT");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int total = 0;
        try (ZipOutputStream zip = new ZipOutputStream(bos)) {
            for (Sheet s : SHEETS) {
                List<List<Object>> rows = new ArrayList<>();
                try {
                    for (var r : Database.query(s.sql())) {
                        List<Object> row = new ArrayList<>();
                        for (Object v : r.values()) row.add(v == null ? "" : v instanceof Boolean b ? (b ? "Có" : "Không") : String.valueOf(v).replace('T', ' ').replaceAll("\\.\\d+Z$|Z$", ""));
                        rows.add(row);
                    }
                } catch (Exception e) { continue; }
                total += rows.size();
                int[] w = new int[s.head().size()];
                Arrays.fill(w, 22);
                zip.putNextEntry(new ZipEntry(s.file() + ".xlsx"));
                zip.write(Xlsx.write(s.title(), s.title().toUpperCase() + " – xuất ngày " + LocalDate.now() + ". Có thông tin cá nhân, chỉ dùng nội bộ.", s.head(), rows, w));
                zip.closeEntry();
            }
        } catch (java.io.IOException e) {
            throw new ApiException(500, "Không tạo được tệp xuất");
        }
        AuditService.action(ctx, "EXPORT_ALL", "SYSTEM", null, Map.of("rows", total), "Xuất toàn bộ dữ liệu ra Excel (" + total + " dòng)");
        return new HttpApp.RawResponse("application/zip", bos.toByteArray(),
                Map.of("Content-Disposition", "attachment; filename=\"meta-mind-crew-du-lieu-" + LocalDate.now() + ".zip\"", "Cache-Control", "no-store"));
    }

    // ---------------- Sức khỏe hệ thống ----------------

    public static Map<String, Object> healthData() {
        Map<String, Object> out = new LinkedHashMap<>();
        long t0 = System.nanoTime();
        Database.count("SELECT 1");
        out.put("dbLatencyMs", (System.nanoTime() - t0) / 1_000_000);
        long dbBytes = Database.count("SELECT pg_database_size(current_database())");
        int limitMb = SettingsService.integer("db_limit_mb", 500);
        out.put("dbBytes", dbBytes);
        out.put("dbLimitMb", limitMb);
        out.put("dbPercent", Math.round(100.0 * dbBytes / (limitMb * 1024.0 * 1024.0)));
        out.put("mediaBytes", Database.count("SELECT COALESCE(SUM(size_bytes), 0) FROM media WHERE data IS NOT NULL"));
        out.put("documentBytes", Database.count("SELECT COALESCE(SUM(size_bytes), 0) FROM documents d WHERE EXISTS (SELECT 1 FROM document_files f WHERE f.document_id = d.id AND f.data IS NOT NULL)"));
        out.put("tables", Database.query("SELECT relname AS name, pg_total_relation_size(c.oid) AS bytes FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace " +
                "WHERE c.relkind = 'r' AND n.nspname = current_schema() ORDER BY bytes DESC LIMIT 8"));
        out.put("storage", StorageService.enabled() ? "Cloudinary" : "Database");
        out.put("mail", MailService.enabled());
        out.put("aiKeys", AiKeyService.active().size());
        out.put("aiErrors24h", Database.count("SELECT COUNT(*) FROM ai_usage WHERE NOT success AND created_at > NOW() - INTERVAL '1 day'"));
        out.put("aiCalls24h", Database.count("SELECT COUNT(*) FROM ai_usage WHERE created_at > NOW() - INTERVAL '1 day'"));
        out.put("lastBackup", Database.queryOne("SELECT file_name, created_at FROM backups ORDER BY created_at DESC LIMIT 1"));
        Runtime rt = Runtime.getRuntime();
        out.put("memoryUsedMb", (rt.totalMemory() - rt.freeMemory()) / 1024 / 1024);
        out.put("memoryMaxMb", rt.maxMemory() / 1024 / 1024);
        out.put("uptimeMinutes", (System.currentTimeMillis() - STARTED) / 60000);
        out.put("threads", ManagementFactory.getThreadMXBean().getThreadCount());
        out.put("users", Database.count("SELECT COUNT(*) FROM users WHERE status = 'ACTIVE'"));
        out.put("online", Database.count("SELECT COUNT(*) FROM users WHERE last_seen_at > NOW() - INTERVAL '5 minutes'"));
        List<Map<String, String>> warn = new ArrayList<>();
        long pct = (Long) out.get("dbPercent");
        if (pct >= 80) warn.add(Map.of("level", pct >= 95 ? "ERROR" : "WARN", "text", "Database đã dùng " + pct + "% dung lượng. " + (StorageService.enabled() ? "Xóa bớt tài liệu/ảnh cũ hoặc nâng gói Neon." : "Nên bật lưu ảnh và tệp ngoài (Cloudinary).")));
        if ((Integer) out.get("aiKeys") == 0) warn.add(Map.of("level", "INFO", "text", "Chưa có khóa AI: dịch giao diện, bản tin sáng, phân tích tuần chỉ chạy bản cơ bản."));
        if ((Long) out.get("aiCalls24h") > 5 && (Long) out.get("aiErrors24h") * 2 > (Long) out.get("aiCalls24h")) warn.add(Map.of("level", "WARN", "text", "Hơn một nửa lượt gọi AI trong 24 giờ bị lỗi. Kiểm tra khóa AI (có thể hết lượt)."));
        if (!MailService.enabled()) warn.add(Map.of("level", "INFO", "text", "Chưa cấu hình gửi email (RESEND_API_KEY): quên mật khẩu và thông báo email chưa hoạt động."));
        if (out.get("lastBackup") == null) warn.add(Map.of("level", "WARN", "text", "Chưa có bản sao lưu nào."));
        if ((Long) out.get("dbLatencyMs") > 800) warn.add(Map.of("level", "WARN", "text", "Database phản hồi chậm (" + out.get("dbLatencyMs") + " ms)."));
        out.put("warnings", warn);
        return out;
    }

    static Object health(Ctx ctx) {
        ctx.requirePermission("CONFIG");
        return healthData();
    }

    /** Chạy mỗi giờ (trong lịch nền): cảnh báo vào chuông Admin, tối đa 1 lần/ngày cho mỗi loại. */
    public static void autoCheck() {
        try {
            Map<String, Object> h = healthData();
            @SuppressWarnings("unchecked") List<Map<String, String>> warn = (List<Map<String, String>>) h.get("warnings");
            for (var w : warn) {
                if ("INFO".equals(w.get("level"))) continue;
                String title = "Cảnh báo hệ thống: " + w.get("text");
                for (Long a : NotificationService.admins()) {
                    if (Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'HEALTH' AND title = ? AND created_at > NOW() - INTERVAL '1 day'", a, NotificationService.snippet(title, 200)) > 0) continue;
                    NotificationService.notify(a, "HEALTH", title, null, "admin/trang-thai.html", null);
                }
            }
        } catch (Exception e) {
            System.err.println("[HEALTH] " + e.getMessage());
        }
    }
}
