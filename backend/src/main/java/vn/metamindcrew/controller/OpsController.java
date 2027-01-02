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
        r.post("/api/client-errors", OpsController::clientError);
        r.get("/api/admin/client-errors", OpsController::clientErrors);
        r.delete("/api/admin/client-errors", OpsController::clearClientErrors);
        r.post("/api/admin/backups/{id}/offsite", ctx -> {
            ctx.requirePermission("BACKUP");
            int n = BackupService.sendOffsite(ctx.idParam());
            if (n == 0) throw ApiException.badRequest("Chưa gửi được: Admin cần kết nối Telegram (Cài đặt thông báo) hoặc cấu hình email RESEND_API_KEY");
            return Map.of("ok", true, "message", "Đã gửi bản sao lưu tới " + n + " nơi");
        });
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

    // ---------------- Lỗi giao diện (trình duyệt gửi về) ----------------

    static final vn.metamindcrew.security.RateLimiter ERR_LIMIT = new vn.metamindcrew.security.RateLimiter(30, 10 * 60_000L);

    /** Lỗi do trình duyệt trong ứng dụng (Zalo, Facebook, WeChat…) tự chèn mã vào trang: không phải lỗi của web, bỏ qua. */
    public static final java.util.regex.Pattern IN_APP = java.util.regex.Pattern.compile(
            "zaloJSV2|ZaloJavaScriptInterface|WeixinJSBridge|__gCrWeb|webkit\\.messageHandlers|instantSearchSDKJSBridge|FB_IAB|ToutiaoJSBridge|\\bM_ID\\b|Transition was aborted|ViewTransition", java.util.regex.Pattern.CASE_INSENSITIVE);

    public static void cleanInAppErrors() {
        // PostgreSQL: \\y là ranh giới từ (\\b trong Java)
        try { Database.update("DELETE FROM client_errors WHERE message ~* ?", IN_APP.pattern().replace("\\b", "\\y")); } catch (Exception ignored) { }
    }

    static String cut(String s, int n) { return s == null ? null : s.length() > n ? s.substring(0, n) : s; }

    static Object clientError(Ctx ctx) {
        try { ERR_LIMIT.check(ctx.clientIp(), "chậm lại"); } catch (ApiException e) { return Map.of("ok", true); }
        String msg = cut(Objects.toString(ctx.str("message"), "").trim(), 500);
        if (msg.isEmpty() || IN_APP.matcher(msg + " " + Objects.toString(ctx.str("stack"), "")).find()) return Map.of("ok", true);
        String page = cut(ctx.str("page"), 300), src = cut(ctx.str("source"), 300);
        if (page != null) page = page.replaceAll("[?#].*$", "");   // bỏ tham số (có thể chứa mã, token)
        String sig;
        try {
            var md = java.security.MessageDigest.getInstance("SHA-256");
            sig = java.util.HexFormat.of().formatHex(md.digest((msg + "|" + page + "|" + src).getBytes(java.nio.charset.StandardCharsets.UTF_8))).substring(0, 64);
        } catch (Exception e) { sig = String.valueOf((msg + page).hashCode()); }
        if (Database.count("SELECT COUNT(*) FROM client_errors") > 2000) Database.update("DELETE FROM client_errors WHERE id IN (SELECT id FROM client_errors ORDER BY last_at LIMIT 200)");
        Database.update("INSERT INTO client_errors(sig, message, source, page, stack, user_agent, user_id) VALUES (?,?,?,?,?,?,?) " +
                        "ON CONFLICT (sig) DO UPDATE SET hits = client_errors.hits + 1, last_at = NOW(), user_agent = EXCLUDED.user_agent",
                sig, msg, src, page, cut(ctx.str("stack"), 2000), cut(ctx.userAgent(), 300), ctx.user == null ? null : ctx.user.id());
        return Map.of("ok", true);
    }

    static Object clientErrors(Ctx ctx) {
        ctx.requirePermission("CONFIG");
        return Map.of("errors", Database.query("SELECT e.id, e.message, e.source, e.page, e.stack, e.user_agent, e.hits, e.first_at, e.last_at, u.full_name AS user_name " +
                "FROM client_errors e LEFT JOIN users u ON u.id = e.user_id ORDER BY e.last_at DESC LIMIT 100"),
                "last24h", Database.count("SELECT COALESCE(SUM(hits), 0) FROM client_errors WHERE last_at > NOW() - INTERVAL '1 day'"));
    }

    static Object clearClientErrors(Ctx ctx) {
        ctx.requirePermission("CONFIG");
        int n = Database.update("DELETE FROM client_errors");
        AuditService.action(ctx, "CLIENT_ERRORS_CLEAR", "SYSTEM", null, "Xóa " + n + " lỗi giao diện đã ghi");
        return Map.of("ok", true);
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
        Map<String, Object> ke = Database.queryOne("SELECT provider, last_error, last_error_at FROM ai_api_keys WHERE last_error IS NOT NULL ORDER BY last_error_at DESC LIMIT 1");
        out.put("aiLastError", ke == null ? null : ke.get("provider") + ": " + ke.get("lastError"));
        out.put("drive", vn.metamindcrew.service.DriveBackupService.mode());
        out.put("driveLastError", vn.metamindcrew.service.BackupService.lastDriveError);
        out.put("driveLastAt", vn.metamindcrew.service.BackupService.lastDriveAt);
        out.put("aiErrorBy", Database.query("SELECT assistant, COUNT(*) AS n FROM ai_usage WHERE NOT success AND created_at > NOW() - INTERVAL '1 day' GROUP BY assistant ORDER BY n DESC LIMIT 5"));
        out.put("aiPaused", AiAssist.paused());
        out.put("configFromFile", new java.util.TreeSet<>(vn.metamindcrew.config.AppConfig.fileKeys()));   // chỉ tên biến, không bao giờ trả giá trị
        out.put("lastBackup", Database.queryOne("SELECT file_name, created_at FROM backups ORDER BY created_at DESC LIMIT 1"));
        Runtime rt = Runtime.getRuntime();
        out.put("memoryUsedMb", (rt.totalMemory() - rt.freeMemory()) / 1024 / 1024);
        out.put("memoryMaxMb", rt.maxMemory() / 1024 / 1024);
        out.put("uptimeMinutes", (System.currentTimeMillis() - STARTED) / 60000);
        out.put("threads", ManagementFactory.getThreadMXBean().getThreadCount());
        out.put("users", Database.count("SELECT COUNT(*) FROM users WHERE status = 'ACTIVE'"));
        out.put("online", Database.count("SELECT COUNT(*) FROM users WHERE last_seen_at > NOW() - INTERVAL '5 minutes'"));
        out.put("clientErrors24h", Database.count("SELECT COALESCE(SUM(hits), 0) FROM client_errors WHERE last_at > NOW() - INTERVAL '1 day'"));
        out.put("telegram", TelegramService.enabled());
        out.put("publicCache", vn.metamindcrew.http.PublicCache.size());
        Map<String, Object> env = environment();
        out.put("environment", env);
        out.put("ollama", AiService.ollamaOn());
        List<Map<String, String>> warn = new ArrayList<>();
        long pct = (Long) out.get("dbPercent");
        if (env.get("tlsDaysLeft") instanceof Number n && n.intValue() < 14) warn.add(Map.of("level", n.intValue() < 3 ? "ERROR" : "WARN", "text", "Chứng chỉ HTTPS còn " + n + " ngày. Trên Ubuntu kiểm tra: sudo certbot renew --dry-run"));
        if (env.get("diskFreePercent") instanceof Number n && n.intValue() < 10) warn.add(Map.of("level", "WARN", "text", "Ổ đĩa máy chủ chỉ còn " + n + "% trống."));
        if (pct >= 80) warn.add(Map.of("level", pct >= 95 ? "ERROR" : "WARN", "text", "Database đã dùng " + pct + "% dung lượng. " + (StorageService.enabled() ? "Xóa bớt tài liệu/ảnh cũ hoặc nâng gói Neon." : "Nên bật lưu ảnh và tệp ngoài (Cloudinary).")));
        if ((Integer) out.get("aiKeys") == 0 && !AiService.ollamaOn()) warn.add(Map.of("level", "INFO", "text", "Chưa có khóa AI: dịch giao diện, bản tin sáng, phân tích tuần chỉ chạy bản cơ bản."));
        if ((Long) out.get("aiCalls24h") > 5 && (Long) out.get("aiErrors24h") * 2 > (Long) out.get("aiCalls24h"))
            warn.add(Map.of("level", "WARN", "text", "Hơn một nửa lượt gọi AI trong 24 giờ bị lỗi." + (out.get("aiLastError") != null ? " Lỗi gần nhất của khóa: " + out.get("aiLastError") + "." : "") +
                    " Vào Quản lý AI kiểm tra khóa (sai khóa, hết lượt miễn phí, hoặc tên model không còn)."));
        if (!MailService.enabled()) warn.add(Map.of("level", "INFO", "text", "Chưa cấu hình gửi email (RESEND_API_KEY): quên mật khẩu và thông báo email chưa hoạt động."));
        if (out.get("lastBackup") == null) warn.add(Map.of("level", "WARN", "text", "Chưa có bản sao lưu nào."));
        if ((Long) out.get("clientErrors24h") >= 20) warn.add(Map.of("level", "WARN", "text", "Có " + out.get("clientErrors24h") + " lỗi giao diện trong 24 giờ. Xem mục Lỗi giao diện bên dưới."));
        if ((Long) out.get("dbLatencyMs") > 800) warn.add(Map.of("level", "WARN", "text", "Database phản hồi chậm (" + out.get("dbLatencyMs") + " ms)."));
        out.put("warnings", warn);
        return out;
    }

    // ---------------- v17: Môi trường (Render hay Ubuntu, database, HTTPS, ổ đĩa, sao lưu trên máy) ----------------
    static volatile Object[] TLS = null;   // {thời điểm kiểm tra, số ngày còn lại hoặc null}

    static Map<String, Object> environment() {
        Map<String, Object> e = new LinkedHashMap<>();
        String os = null;
        try { for (String l : java.nio.file.Files.readAllLines(java.nio.file.Path.of("/etc/os-release"))) if (l.startsWith("PRETTY_NAME=")) os = l.substring(12).replace("\"", ""); } catch (Exception ignored) { }
        boolean render = System.getenv("RENDER") != null || System.getenv("RENDER_SERVICE_ID") != null;
        e.put("platform", render ? "Render" : os != null && os.contains("Ubuntu") ? "Ubuntu" : os != null ? os : System.getProperty("os.name"));
        e.put("os", os);
        String url = Objects.toString(vn.metamindcrew.config.AppConfig.env("DATABASE_URL"), "");
        String host = url.replaceAll("^[a-z]+://([^@/]*@)?", "").replaceAll("[:/?].*$", "").toLowerCase(Locale.ROOT);
        e.put("database", host.isEmpty() || host.equals("localhost") || host.startsWith("127.") ? "PostgreSQL trên máy này" : host.endsWith("neon.tech") ? "Neon" : "PostgreSQL ngoài");
        try { e.put("dbVersion", Database.queryOne("SHOW server_version").values().iterator().next()); } catch (Exception ignored) { }
        e.put("java", System.getProperty("java.version"));
        e.put("cpus", Runtime.getRuntime().availableProcessors());
        long ram = OllamaService.ramMb();
        if (ram > 0) e.put("ramMb", ram);
        try {
            java.io.File d = new java.io.File(java.nio.file.Files.isDirectory(java.nio.file.Path.of("/var/lib/metamindcrew")) ? "/var/lib/metamindcrew" : System.getProperty("user.dir"));
            e.put("diskFreeGb", Math.round(d.getUsableSpace() / 1e8) / 10.0);
            e.put("diskTotalGb", Math.round(d.getTotalSpace() / 1e8) / 10.0);
            if (d.getTotalSpace() > 0) e.put("diskFreePercent", Math.round(100.0 * d.getUsableSpace() / d.getTotalSpace()));
        } catch (Exception ignored) { }
        try (var st = java.nio.file.Files.list(java.nio.file.Path.of("/var/backups/metamindcrew"))) {
            st.filter(p -> p.getFileName().toString().endsWith(".dump")).max(Comparator.comparingLong(p -> p.toFile().lastModified()))
                    .ifPresent(p -> { e.put("lastDump", p.getFileName().toString()); e.put("lastDumpAt", java.time.Instant.ofEpochMilli(p.toFile().lastModified()).toString()); e.put("lastDumpMb", Math.round(p.toFile().length() / 1e5) / 10.0); });
        } catch (Exception ignored) { }
        String site = MailService.siteUrl();
        e.put("siteUrl", site);
        if (site != null && site.startsWith("https://")) {
            Object[] c = TLS;
            if (c == null || System.currentTimeMillis() - (long) c[0] > 6 * 3600_000L) {
                Integer days = null;
                String h = site.substring(8).replaceAll("[/:].*$", "");
                try (javax.net.ssl.SSLSocket so = (javax.net.ssl.SSLSocket) javax.net.ssl.SSLSocketFactory.getDefault().createSocket()) {
                    so.connect(new java.net.InetSocketAddress(h, 443), 4000);
                    so.setSoTimeout(4000);
                    so.startHandshake();
                    var cert = (java.security.cert.X509Certificate) so.getSession().getPeerCertificates()[0];
                    days = (int) ((cert.getNotAfter().getTime() - System.currentTimeMillis()) / 86_400_000L);
                } catch (Exception ignored) { }
                TLS = c = new Object[]{System.currentTimeMillis(), days};
            }
            if (c[1] != null) e.put("tlsDaysLeft", c[1]);
        }
        e.put("ollama", OllamaService.healthy() ? "Đang chạy" + (OllamaService.version == null ? "" : " " + OllamaService.version) + " · " + OllamaService.models().size() + " model" : "Không có");
        return e;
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
