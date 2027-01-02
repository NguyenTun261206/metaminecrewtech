package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.service.AiService;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.SettingsService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;

/** API cho các trang công khai và chức năng của thành viên đã đăng nhập. */
public final class PublicController {
    private static final RateLimiter VISIT_LIMIT = new RateLimiter(60, 60_000L);
    private static final RateLimiter ASK_LIMIT = new RateLimiter(10, 60_000L);
    private static final Set<String> PAGES = Set.of("trang-chu", "gioi-thieu", "du-an", "bai-bao", "lien-he", "dang-ky", "dang-nhap");
    public static final Map<String, String> CATEGORIES = new LinkedHashMap<>();
    static {
        CATEGORIES.put("cong-nghe", "Công nghệ & Nghiên cứu");
        CATEGORIES.put("giao-duc", "Giáo dục & Dữ liệu");
        CATEGORIES.put("kinh-te", "Kinh tế & Cộng đồng");
        CATEGORIES.put("thiet-ke", "Thiết kế & Đời sống");
    }

    private PublicController() {}

    public static void register(Router r) {
        // version: để biết Render đã chạy bản code mới chưa; secretFile: có đọc được Secret Files (chỉ đếm số biến, không lộ tên/giá trị)
        r.get("/api/health", ctx -> Map.of("status", "ok", "time", new Date().toInstant().toString(), "version", "v17", "configFromFile", vn.metamindcrew.config.AppConfig.fileKeys().size()));
        r.get("/api/public/config", PublicController::config);
        r.get("/api/public/home", PublicController::home);
        r.get("/api/public/stats", PublicController::publicStats);
        r.get("/api/public/members", PublicController::members);
        r.get("/api/public/projects", PublicController::projects);
        r.get("/api/public/articles", PublicController::articles);
        r.get("/api/public/events", PublicController::events);
        r.get("/api/public/contact", PublicController::contact);
        r.post("/api/public/visit", PublicController::visit);
        r.post("/api/assistant/ask", PublicController::ask);
        r.post("/api/assistant/stream", PublicController::askStream);

        // Thành viên đã đăng nhập
        r.post("/api/messages", PublicController::sendMessage);
        r.post("/api/articles/submit", PublicController::submitArticle);
        r.post("/api/leader/nominations", PublicController::nominate);
    }

    static Object config(Ctx ctx) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("registrationOpen", SettingsService.flag("registration_open", true));
        m.put("maintenance", SettingsService.flag("maintenance_mode", false));
        m.put("appSync", SettingsService.flag("app_sync", true));
        m.put("aiAssistant", SettingsService.flag("ai_qa_enabled", true));
        m.put("plannerQuiz", SettingsService.flag("planner_quiz", true) && vn.metamindcrew.service.AiService.available());
        m.put("categories", CATEGORIES);
        m.put("googleClientId", AccountController.googleClientId());
        m.put("mailEnabled", vn.metamindcrew.service.MailService.enabled());
        m.put("emailVerifyRequired", vn.metamindcrew.service.EmailVerifyService.required());
        m.put("communityEnabled", SettingsService.flag("community_enabled", true));
        // Thông báo trên đầu mọi trang (Điều khiển hệ thống)
        String until = SettingsService.text("site_banner_until", "");
        boolean expired = !until.isBlank() && LocalDate.parse(until).isBefore(LocalDate.now(java.time.ZoneId.of(AppConfig.get().timezone)));
        if (SettingsService.flag("site_banner_enabled", false) && !expired && !SettingsService.text("site_banner_text", "").isBlank()) {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("text", SettingsService.text("site_banner_text", ""));
            b.put("level", SettingsService.text("site_banner_level", "INFO"));
            b.put("link", SettingsService.text("site_banner_link", ""));
            m.put("banner", b);
        }
        return m;
    }

    /** Số liệu Trang chủ, luôn tính từ dữ liệu thật: thêm trường/thành viên/dự án là số tự tăng. */
    static Map<String, Object> stats() {
        long schools = Database.count("SELECT COUNT(DISTINCT LOWER(TRIM(school))) FROM (" +
                "SELECT school FROM users WHERE status = 'ACTIVE' AND role <> 'ADMIN' AND NULLIF(TRIM(school), '') IS NOT NULL " +
                "UNION ALL SELECT school FROM members WHERE NULLIF(TRIM(school), '') IS NOT NULL) s");
        long projects = Database.count("SELECT COUNT(*) FROM projects WHERE is_published");
        long members = Database.count("SELECT COUNT(*) FROM users WHERE status = 'ACTIVE' AND role <> 'ADMIN'");
        long groups = Database.count("SELECT COUNT(*) FROM crew_groups");
        long events = Database.count("SELECT COUNT(*) FROM events");
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("schools", schools);
        s.put("projects", projects);
        s.put("members", members);
        s.put("membersLabel", String.valueOf(members));
        s.put("groups", groups);
        s.put("events", events);
        return s;
    }

    static Object publicStats(Ctx ctx) {
        return stats();
    }

    static Object home(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("stats", stats());
        out.put("members", Database.query("SELECT slug, full_name, position, short_bio, field, avatar_url FROM members " +
                "WHERE is_key_member ORDER BY sort_order, id LIMIT 8"));
        return out;
    }

    static Object members(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        return Map.of("members", Database.query("SELECT slug, full_name, position, short_bio, field, major, school, year_label, email, " +
                "contact_extra, avatar_url, experiences, achievements, certificates FROM members WHERE is_key_member ORDER BY sort_order, id"));
    }

    static final String PROJ_COLS = "id, title, category, year, description, image_url, slug, status, recruiting, " +
            "(SELECT ROUND(100.0 * COUNT(*) FILTER (WHERE t.status = 'DONE') / NULLIF(COUNT(*), 0)) FROM project_tasks t WHERE t.project_id = p.id) AS progress";

    static Object projects(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        String cat = ctx.q("category");
        List<Map<String, Object>> list = cat == null || "all".equals(cat)
                ? Database.query("SELECT " + PROJ_COLS + " FROM projects p WHERE is_published ORDER BY sort_order, year DESC, id")
                : Database.query("SELECT " + PROJ_COLS + " FROM projects p WHERE is_published AND category = ? ORDER BY sort_order, year DESC, id", cat);
        attachProjectMembers(list);
        return Map.of("projects", list, "categories", CATEGORIES);
    }

    static void attachProjectMembers(List<Map<String, Object>> projects) {
        if (projects.isEmpty()) return;
        Map<Object, Map<String, Object>> byId = new HashMap<>();
        for (var p : projects) {
            p.put("categoryLabel", CATEGORIES.getOrDefault((String) p.get("category"), (String) p.get("category")));
            p.put("members", new ArrayList<>());
            byId.put(((Number) p.get("id")).longValue(), p);
        }
        Long[] ids = byId.keySet().toArray(new Long[0]);
        String in = String.join(",", Collections.nCopies(ids.length, "?"));
        for (var pm : Database.query("SELECT pm.project_id, pm.member_name, pm.responsibility, COALESCE(NULLIF(pm.avatar_url, ''), m.avatar_url) AS avatar_url, pm.avatar_url AS own_avatar_url, m.slug FROM project_members pm " +
                "LEFT JOIN members m ON m.id = pm.member_id WHERE pm.project_id IN (" + in + ") ORDER BY pm.sort_order, pm.id", (Object[]) ids)) {
            @SuppressWarnings("unchecked")
            List<Object> l = (List<Object>) byId.get(((Number) pm.remove("projectId")).longValue()).get("members");
            pm.put("initials", initials((String) pm.get("memberName")));
            l.add(pm);
        }
    }

    static Object articles(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        String member = ctx.q("member");
        String q = ctx.q("q");
        StringBuilder sql = new StringBuilder("SELECT a.id, a.source, a.published_date, a.title, a.summary, a.url FROM articles a WHERE a.status = 'APPROVED'");
        List<Object> args = new ArrayList<>();
        if (member != null && !"all".equals(member)) {
            sql.append(" AND EXISTS (SELECT 1 FROM article_members am JOIN members m ON m.id = am.member_id WHERE am.article_id = a.id AND m.slug = ?)");
            args.add(member);
        }
        if (q != null) {
            sql.append(" AND (a.title ILIKE ? OR a.source ILIKE ?)");
            args.add("%" + q + "%");
            args.add("%" + q + "%");
        }
        sql.append(" ORDER BY a.published_date DESC NULLS LAST, a.id DESC");
        List<Map<String, Object>> list = Database.query(sql.toString(), args.toArray());
        attachArticleMembers(list);
        return Map.of("articles", list,
                "members", Database.query("SELECT slug, full_name FROM members WHERE is_key_member ORDER BY sort_order, id"));
    }

    static void attachArticleMembers(List<Map<String, Object>> list) {
        if (list.isEmpty()) return;
        Map<Long, Map<String, Object>> byId = new HashMap<>();
        for (var a : list) {
            a.put("members", new ArrayList<>());
            byId.put(((Number) a.get("id")).longValue(), a);
        }
        Long[] ids = byId.keySet().toArray(new Long[0]);
        String in = String.join(",", Collections.nCopies(ids.length, "?"));
        for (var row : Database.query("SELECT am.article_id, m.slug, m.full_name, m.avatar_url FROM article_members am JOIN members m ON m.id = am.member_id " +
                "WHERE am.article_id IN (" + in + ") ORDER BY m.sort_order", (Object[]) ids)) {
            @SuppressWarnings("unchecked")
            List<Object> l = (List<Object>) byId.get(((Number) row.remove("articleId")).longValue()).get("members");
            l.add(row);
        }
    }

    static Object events(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        return Map.of("events", Database.query("SELECT id, title, event_date, start_time, end_time, location, description, registrations, is_open, capacity, form_fields, is_online, " +
                "(SELECT COUNT(*) FROM event_registrations r WHERE r.event_id = events.id) AS registered FROM events " +
                ("past".equals(ctx.q("scope")) ? "WHERE event_date < CURRENT_DATE ORDER BY event_date DESC LIMIT 30" : "WHERE event_date >= CURRENT_DATE ORDER BY event_date LIMIT 50")),
                "mine", ctx.user == null ? List.of() : Database.query("SELECT event_id FROM event_registrations WHERE user_id = ?", ctx.user.id())
                        .stream().map(r -> r.get("eventId")).toList());
    }

    static Object contact(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        JsonNode c = SettingsService.get("contact");
        return Map.of("contact", c == null ? Json.obj() : c);
    }

    private static final java.util.regex.Pattern BOT = java.util.regex.Pattern.compile(
            "bot|crawl|spider|slurp|facebookexternalhit|zalo|preview|headless|lighthouse|curl|wget|python-requests|java/", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("^[A-Za-z0-9-]{16,64}$");
    public static final Map<String, String> SOURCES = new LinkedHashMap<>();
    static {
        SOURCES.put("direct", "Vào thẳng / gõ địa chỉ");
        SOURCES.put("google", "Google");
        SOURCES.put("facebook", "Facebook");
        SOURCES.put("zalo", "Zalo");
        SOURCES.put("tiktok", "TikTok");
        SOURCES.put("youtube", "YouTube");
        SOURCES.put("telegram", "Telegram");
        SOURCES.put("bing", "Bing");
        SOURCES.put("internal", "Trong trang");
        SOURCES.put("other", "Trang khác");
    }

    /** Nguồn đến: ưu tiên utm_source, sau đó tên miền trang giới thiệu. */
    static String sourceOf(String utm, String referrer) {
        String probe = ((utm == null ? "" : utm) + " " + (referrer == null ? "" : referrer.replaceFirst("^https?://([^/?#]+).*$", "$1"))).toLowerCase();
        if (probe.isBlank()) return "direct";
        for (String k : SOURCES.keySet()) {
            if (k.equals("direct") || k.equals("internal") || k.equals("other")) continue;
            if (probe.contains(k) || (k.equals("facebook") && probe.matches(".*\\b(fb|m\\.facebook|l\\.facebook)\\b.*")) || (k.equals("youtube") && probe.contains("youtu.be"))) return k;
        }
        if (probe.contains("metamindcrew")) return "internal";
        return "other";
    }

    static String deviceOf(String ua) {
        String u = ua.toLowerCase();
        if (u.matches(".*(ipad|tablet|kindle|silk).*") || (u.contains("android") && !u.contains("mobile"))) return "tablet";
        if (u.matches(".*(mobi|iphone|ipod|android|phone).*")) return "mobile";
        return "desktop";
    }

    /**
     * Ghi 1 lượt xem (như visitStatsService của HHT Tuyển sinh): người truy cập nhận diện bằng mã ngẫu nhiên lưu trên
     * máy họ, chỉ lưu dạng băm theo bí mật máy chủ -> đếm được người, người mới/quay lại; không lưu IP. Bot không tính.
     */
    static Object visit(Ctx ctx) {
        String page = ctx.str("page");
        String ua = ctx.userAgent();
        if (page == null || !PAGES.contains(page) || ua.isBlank() || BOT.matcher(ua).find()) return Map.of("ok", false);
        VISIT_LIMIT.check("visit:" + ctx.clientIp(), "Quá nhiều yêu cầu");
        String visitor = ctx.str("visitorId"), session = ctx.str("sessionId");
        if (visitor == null || !ID.matcher(visitor).matches()) visitor = ctx.clientIp() + "|" + LocalDate.now();
        if (session == null || !ID.matcher(session).matches()) session = visitor + "|" + LocalDate.now();
        String src = sourceOf(ctx.str("utmSource"), ctx.str("referrer"));
        Database.update("INSERT INTO page_visits(page, visitor_hash, session_hash, is_new_visitor, source, device) VALUES (?,?,?,?,?,?)",
                page, hash("v|" + visitor), hash("s|" + session), Boolean.TRUE.equals(ctx.bool("isNew")), src, deviceOf(ua));
        return Map.of("ok", true);
    }

    static Object ask(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        ASK_LIMIT.check("ask:" + ctx.clientIp(), "Bạn hỏi quá nhanh, vui lòng đợi một chút");
        Object cmd = planCommand(ctx.user, ctx.str("question"));
        if (cmd != null) return cmd;
        return vn.metamindcrew.service.AssistantService.ask(ctx.str("question"), ctx.body().get("history"), ctx.user, false, ctx.str("page"));
    }

    /** v17: trả lời dần từng chữ (Server-Sent Events: meta → delta… → done). Lỗi trước khi bắt đầu trả về JSON như thường. */
    static Object askStream(Ctx ctx) throws java.io.IOException {
        SettingsService.checkMaintenance(ctx);
        ASK_LIMIT.check("ask:" + ctx.clientIp(), "Bạn hỏi quá nhanh, vui lòng đợi một chút");
        String q = ctx.str("question");
        if (q == null || q.isBlank()) throw ApiException.badRequest("Vui lòng nhập câu hỏi");
        Object cmd = planCommand(ctx.user, q);
        var h = ctx.ex.getResponseHeaders();
        h.set("Content-Type", "text/event-stream; charset=utf-8");
        h.set("Cache-Control", "no-cache, no-transform");
        h.set("X-Accel-Buffering", "no");
        ctx.ex.sendResponseHeaders(200, 0);
        try (java.io.OutputStream os = ctx.ex.getResponseBody()) {
            vn.metamindcrew.service.AssistantService.Emit emit = (ev, data) -> {
                os.write(("event: " + ev + "\ndata: " + data.toString() + "\n\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                os.flush();
            };
            if (cmd != null) {
                @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) cmd;
                var meta = vn.metamindcrew.http.Json.obj(); meta.putArray("sources"); meta.putArray("actions"); meta.put("engine", "planner");
                emit.send("meta", meta);
                var d = vn.metamindcrew.http.Json.obj(); d.put("t", String.valueOf(m.get("answer"))); emit.send("delta", d);
                var done = vn.metamindcrew.http.Json.obj(); var sg = done.putArray("suggestions"); for (Object o : (List<?>) m.get("suggestions")) sg.add(String.valueOf(o)); done.put("engine", "planner");
                emit.send("done", done);
            } else {
                try {
                    vn.metamindcrew.service.AssistantService.stream(q, ctx.body().get("history"), ctx.user, ctx.str("page"), emit);
                } catch (ApiException e) {
                    var err = vn.metamindcrew.http.Json.obj(); err.put("error", e.getMessage()); err.put("status", e.status);
                    emit.send("error", err);
                }
            }
        } catch (java.io.IOException ignored) { }   // người dùng đóng khung chat giữa chừng
        return vn.metamindcrew.http.HttpApp.STREAMED;
    }

    /** Câu kiểu "xong bài SQL", "tuần này bận" từ người có kế hoạch đang chạy → thao tác thẳng trên kế hoạch (AI Planner). */
    public static Map<String, Object> planCommand(AuthUser u, String q) {
        if (u == null || q == null || !vn.metamindcrew.service.PlannerAuto.looksLikeCommand(q)) return null;
        if (Database.count("SELECT COUNT(*) FROM plans WHERE user_id = ? AND status = 'ACTIVE'", u.id()) == 0) return null;
        try {
            Map<String, Object> r = vn.metamindcrew.service.PlannerAuto.command(u.id(), q);
            if (!Boolean.TRUE.equals(r.get("ok"))) return null;
            return Map.of("answer", "**Kế hoạch:** " + r.get("message") + " [Mở kế hoạch](ke-hoach.html)", "sources", List.of(), "suggestions", List.of("Tuần này mình còn việc gì?", "Tuần này bận", "Tiến độ kế hoạch của mình"), "planCommand", true);
        } catch (Exception e) { return null; }
    }

    static Object sendMessage(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String content = ctx.required("content", "nội dung tin nhắn");
        if (content.length() > 2000) throw ApiException.badRequest("Tin nhắn tối đa 2000 ký tự");
        Map<String, Object> me = Database.queryOne("SELECT full_name, title, avatar_url FROM users WHERE id = ?", u.id());
        Database.update("INSERT INTO admin_messages(sender_id, sender_name, sender_title, sender_avatar, content) VALUES (?,?,?,?,?)",
                u.id(), me.get("fullName"), me.get("title"), me.get("avatarUrl"), content);
        AuditService.action(ctx, "MESSAGE_SEND", "MESSAGE", null, "Gửi tin nhắn tới Admin");
        vn.metamindcrew.service.NotificationService.notifyMany(vn.metamindcrew.service.NotificationService.admins(), "MESSAGE", u.fullName() + " gửi tin nhắn tới Admin", vn.metamindcrew.service.NotificationService.snippet(content, 140), "admin/tin-nhan.html", u.id());
        ctx.status = 201;
        return Map.of("ok", true, "message", "Đã gửi tin nhắn tới Admin");
    }

    /** Thành viên gửi bài báo để Admin/Leader duyệt. */
    static Object submitArticle(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ContentAdminController.saveArticle(ctx, null, "PENDING", u);
        AuditService.action(ctx, "ARTICLE_SUBMIT", "ARTICLE", id, "Gửi bài báo chờ duyệt #" + id);
        ctx.status = 201;
        return Map.of("ok", true, "id", id);
    }

    /** Leader đề xuất bổ nhiệm Leader mới. */
    static Object nominate(Ctx ctx) {
        AuthUser u = ctx.requirePermission("NOMINATION_PROPOSE");
        String name = ctx.required("nomineeName", "họ tên người được đề xuất");
        String position = ctx.required("position", "vị trí đề xuất");
        Long nomineeId = ctx.integer("nomineeUserId") == null ? null : ctx.integer("nomineeUserId").longValue();
        long id = Database.insert("INSERT INTO leader_nominations(nominee_user_id, nominee_name, nominee_school, proposer_id, proposer_name, position) VALUES (?,?,?,?,?,?)",
                nomineeId, name, ctx.str("nomineeSchool"), u.id(), u.fullName(), position);
        vn.metamindcrew.service.NotificationService.notifyMany(vn.metamindcrew.service.NotificationService.admins(), "MOD", u.fullName() + " đề xuất bổ nhiệm Leader: " + name, position, "admin/duyet-leader.html", u.id());
        AuditService.action(ctx, "NOMINATION_CREATE", "NOMINATION", id, Map.of("nominee", name, "position", position), "Gửi đề xuất bổ nhiệm Leader cho " + name);
        ctx.status = 201;
        return Map.of("ok", true, "id", id);
    }

    static String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        String[] p = name.trim().split("\\s+");
        String a = p.length > 1 ? p[p.length - 2].substring(0, 1) : "";
        return (a + p[p.length - 1].charAt(0)).toUpperCase();
    }

    /** HMAC-SHA256 theo bí mật máy chủ (không đảo ngược được, không lưu mã gốc). */
    static String hash(String s) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(("mmc-visit|" + AppConfig.get().jwtSecret).getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(s.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (Exception e) {
            return null;
        }
    }
}
