package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.Permissions;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.service.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * v7: giấy chứng nhận, hoạt động của tôi, tìm nhanh toàn hệ thống (Ctrl+K), AI phân tích tuần cho Admin,
 * dịch giao diện sang ngôn ngữ khác (AI + bộ nhớ đệm trong database).
 */
public final class FeatureController {
    private FeatureController() {}

    public static void register(Router r) {
        r.get("/api/member/certificates", FeatureController::myCertificates);
        r.get("/api/public/certificates/{code}", FeatureController::verify);
        r.post("/api/admin/events/{id}/certificates", FeatureController::issue);
        r.post("/api/admin/certificates/revoke", FeatureController::revoke);
        r.get("/api/member/activity", FeatureController::activity);
        r.get("/api/search", FeatureController::search);
        r.get("/api/admin/insight", FeatureController::insight);
        r.post("/api/i18n/translate", FeatureController::translate);
        r.put("/api/auth/lang", FeatureController::saveLang);
    }

    // ---------------- Giấy chứng nhận ----------------

    static Object myCertificates(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of("certificates", Database.query("SELECT code, title, detail, issued_at FROM certificates WHERE user_id = ? AND NOT revoked ORDER BY issued_at DESC", u.id()));
    }

    static Object verify(Ctx ctx) {
        String code = Objects.toString(ctx.pathParams.get("code"), "").trim().toUpperCase(Locale.ROOT);
        if (!code.matches("MMC-[A-Z0-9]{4}-[A-Z0-9]{4}")) throw ApiException.notFound("giấy chứng nhận");
        Map<String, Object> c = Database.queryOne("SELECT code, full_name, title, detail, issued_at, revoked FROM certificates WHERE code = ?", code);
        if (c == null) throw ApiException.notFound("giấy chứng nhận");
        c.put("valid", !Boolean.TRUE.equals(c.get("revoked")));
        c.remove("revoked");
        return Map.of("certificate", c);
    }

    /** Admin/Leader cấp chứng nhận cho người đăng ký sự kiện: {userIds:[...]} hoặc {all:true}. */
    static Object issue(Ctx ctx) {
        AuthUser u = ctx.requirePermission("EVENT_MANAGE");
        long eid = ctx.idParam();
        if (Database.count("SELECT COUNT(*) FROM events WHERE id = ?", eid) == 0) throw ApiException.notFound("sự kiện");
        List<Long> ids = new ArrayList<>();
        if (ctx.body().path("all").asBoolean(false)) {
            for (var r : Database.query("SELECT user_id FROM event_registrations WHERE event_id = ? AND user_id IS NOT NULL", eid)) ids.add(((Number) r.get("userId")).longValue());
        } else for (var x : ctx.body().path("userIds")) ids.add(x.asLong());
        if (ids.isEmpty()) throw ApiException.badRequest("Chưa chọn người nhận");
        int n = 0;
        for (Long id : ids) {
            if (Database.count("SELECT COUNT(*) FROM event_registrations WHERE event_id = ? AND user_id = ?", eid, id) == 0) continue;
            if (CertificateService.issueForEvent(eid, id, null, u.id()) != null) n++;
        }
        AuditService.action(ctx, "CERT_ISSUE", "EVENT", eid, Map.of("count", n), "Cấp " + n + " giấy chứng nhận tham gia");
        return Map.of("ok", true, "issued", n, "message", "Đã cấp " + n + " giấy chứng nhận");
    }

    static Object revoke(Ctx ctx) {
        ctx.requirePermission("EVENT_MANAGE");
        String code = ctx.required("code", "mã chứng nhận").trim().toUpperCase(Locale.ROOT);
        if (Database.update("UPDATE certificates SET revoked = TRUE WHERE code = ?", code) == 0) throw ApiException.notFound("giấy chứng nhận");
        AuditService.action(ctx, "CERT_REVOKE", "CERTIFICATE", null, Map.of("code", code), "Thu hồi giấy chứng nhận " + code);
        return Map.of("ok", true);
    }

    // ---------------- Hoạt động của tôi ----------------

    static Object activity(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        List<Map<String, Object>> items = new ArrayList<>();
        add(items, "SELECT 'POST' AS kind, id, title AS text, created_at AS at, 'cong-dong.html?post=' || id AS link FROM community_posts WHERE author_id = ? AND status = 'PUBLISHED'", u.id());
        add(items, "SELECT 'ANSWER' AS kind, c.id, 'Câu trả lời được chọn là lời giải: ' || p.title AS text, c.created_at AS at, 'cong-dong.html?post=' || p.id AS link " +
                "FROM community_posts p JOIN community_comments c ON c.id = p.solved_comment_id WHERE c.author_id = ?", u.id());
        add(items, "SELECT 'TASK' AS kind, id, 'Hoàn thành việc: ' || title AS text, updated_at AS at, 'tai-khoan.html#viec' AS link FROM group_tasks WHERE assignee_id = ? AND status = 'DONE'", u.id());
        add(items, "SELECT 'ATTEND' AS kind, s.id, 'Có mặt: ' || s.title AS text, r.checked_at AS at, 'tai-khoan.html#viec' AS link FROM attendance_records r JOIN attendance_sessions s ON s.id = r.session_id WHERE r.user_id = ?", u.id());
        add(items, "SELECT 'EVENT' AS kind, e.id, 'Đăng ký sự kiện: ' || e.title AS text, r.created_at AS at, 'su-kien.html' AS link FROM event_registrations r JOIN events e ON e.id = r.event_id WHERE r.user_id = ?", u.id());
        add(items, "SELECT 'CERT' AS kind, id, title AS text, issued_at AS at, 'chung-nhan.html?code=' || code AS link FROM certificates WHERE user_id = ? AND NOT revoked", u.id());
        add(items, "SELECT 'DOC' AS kind, id, 'Chia sẻ tài liệu: ' || title AS text, created_at AS at, 'thu-vien.html' AS link FROM documents WHERE uploaded_by = ? AND status = 'PUBLISHED'", u.id());
        add(items, "SELECT 'GROUP' AS kind, g.id, 'Tham gia ' || g.name AS text, gm.joined_at AS at, 'chat.html#nhom-' || g.id AS link FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = ?", u.id());
        items.sort((a, b) -> String.valueOf(b.get("at")).compareTo(String.valueOf(a.get("at"))));
        Map<String, Object> stats = Database.queryOne("SELECT " +
                "(SELECT COUNT(*) FROM community_posts WHERE author_id = ? AND status = 'PUBLISHED') AS posts, " +
                "(SELECT COUNT(*) FROM community_comments WHERE author_id = ? AND NOT hidden) AS comments, " +
                "(SELECT COUNT(*) FROM group_tasks WHERE assignee_id = ? AND status = 'DONE') AS tasks, " +
                "(SELECT COUNT(*) FROM attendance_records WHERE user_id = ?) AS attendances, " +
                "(SELECT COUNT(*) FROM event_registrations WHERE user_id = ?) AS events, " +
                "(SELECT COUNT(*) FROM certificates WHERE user_id = ? AND NOT revoked) AS certificates",
                u.id(), u.id(), u.id(), u.id(), u.id(), u.id());
        Map<String, Object> me = Database.queryOne("SELECT full_name, school, major, created_at FROM users WHERE id = ?", u.id());
        return Map.of("items", items.size() > 200 ? items.subList(0, 200) : items, "stats", stats, "me", me);
    }

    static void add(List<Map<String, Object>> out, String sql, long uid) {
        try { out.addAll(Database.query(sql + " ORDER BY 4 DESC LIMIT 100", uid)); } catch (Exception ignored) {}
    }

    // ---------------- Tìm nhanh (Ctrl+K) ----------------

    static final RateLimiter SEARCH_LIMIT = new RateLimiter(120, 60_000L);

    static Object search(Ctx ctx) {
        String q = Objects.toString(ctx.q("q"), "").trim();
        SEARCH_LIMIT.check("s:" + ctx.clientIp(), "Tìm quá nhanh, thử lại sau ít giây");
        Map<String, Object> out = new LinkedHashMap<>();
        if (q.length() < 2) { out.put("results", List.of()); return out; }
        if (q.length() > 80) q = q.substring(0, 80);
        String like = "%" + q.replace("%", "").replace("_", "\\_") + "%";
        AuthUser u = ctx.user;
        List<Map<String, Object>> res = new ArrayList<>();
        group(res, "MEMBER", "Thành viên", "SELECT full_name AS title, COALESCE(position, field, '') AS sub, 'gioi-thieu.html#tv-' || slug AS link FROM members " +
                "WHERE (full_name ILIKE ? OR COALESCE(field,'') ILIKE ? OR COALESCE(school,'') ILIKE ?) LIMIT 5", like, like, like);
        group(res, "PROJECT", "Dự án", "SELECT title, COALESCE(category, '') AS sub, 'du-an.html#du-an-' || id AS link FROM projects WHERE is_published AND (title ILIKE ? OR COALESCE(description,'') ILIKE ?) LIMIT 5", like, like);
        group(res, "EVENT", "Sự kiện", "SELECT title, to_char(event_date, 'DD/MM/YYYY') || COALESCE(' · ' || location, '') AS sub, 'su-kien.html' AS link FROM events WHERE title ILIKE ? OR COALESCE(location,'') ILIKE ? ORDER BY event_date DESC LIMIT 5", like, like);
        group(res, "ARTICLE", "Bài báo", "SELECT title, COALESCE(source, '') AS sub, 'bai-bao.html' AS link FROM articles WHERE status = 'APPROVED' AND title ILIKE ? LIMIT 5", like);
        if (u != null) {
            group(res, "POST", "Bảng tin cộng đồng", "SELECT title, LEFT(body, 90) AS sub, 'cong-dong.html?post=' || id AS link FROM community_posts WHERE status = 'PUBLISHED' AND (title ILIKE ? OR body ILIKE ?) ORDER BY id DESC LIMIT 5", like, like);
            group(res, "DOC", "Thư viện tài liệu", "SELECT title, COALESCE(tags, '') AS sub, 'thu-vien.html?q=' || id AS link FROM documents WHERE status = 'PUBLISHED' AND (title ILIKE ? OR COALESCE(tags,'') ILIKE ? OR COALESCE(description,'') ILIKE ?) LIMIT 5", like, like, like);
            group(res, "USER", "Người dùng", "SELECT full_name AS title, '@' || username || COALESCE(' · ' || school, '') AS sub, 'ho-so.html?u=' || username AS link FROM users " +
                    "WHERE status = 'ACTIVE' AND (full_name ILIKE ? OR username ILIKE ?) LIMIT 5", like, like);
        }
        if (u != null && Permissions.allowed(u, "PROSPECT_MANAGE")) {
            group(res, "CANDIDATE", "Thí sinh tiềm năng", "SELECT full_name AS title, COALESCE(school, '') AS sub, 'admin/thi-sinh.html' AS link FROM candidates WHERE full_name ILIKE ? OR COALESCE(email,'') ILIKE ? OR COALESCE(phone,'') ILIKE ? LIMIT 5", like, like, like);
        }
        out.put("results", res);
        return out;
    }

    static void group(List<Map<String, Object>> res, String kind, String label, String sql, Object... args) {
        try {
            for (var r : Database.query(sql, args)) { r.put("kind", kind); r.put("group", label); res.add(r); }
        } catch (Exception ignored) { /* bảng hoặc cột chưa có ở bản cũ: bỏ qua nhóm này */ }
    }

    // ---------------- AI phân tích tuần cho Admin ----------------

    public static Map<String, Object> insightData() {
        Map<String, Object> st = Database.queryOne("SELECT " +
                "(SELECT COUNT(*) FROM users WHERE status = 'ACTIVE' AND role <> 'ADMIN') AS members, " +
                "(SELECT COUNT(*) FROM users WHERE created_at > NOW() - INTERVAL '7 days') AS new_members, " +
                "(SELECT COUNT(*) FROM users WHERE status = 'ACTIVE' AND role <> 'ADMIN' AND (last_seen_at IS NULL OR last_seen_at < NOW() - INTERVAL '14 days')) AS idle_members, " +
                "(SELECT COUNT(*) FROM community_posts WHERE created_at > NOW() - INTERVAL '7 days') AS posts, " +
                "(SELECT COUNT(*) FROM community_posts WHERE created_at BETWEEN NOW() - INTERVAL '14 days' AND NOW() - INTERVAL '7 days') AS posts_prev, " +
                "(SELECT COUNT(*) FROM chat_messages WHERE created_at > NOW() - INTERVAL '7 days') AS messages, " +
                "(SELECT COUNT(*) FROM community_posts WHERE status = 'PENDING') AS pending, " +
                "(SELECT COUNT(*) FROM content_reports WHERE status = 'OPEN') AS reports, " +
                "(SELECT COUNT(*) FROM group_tasks WHERE status <> 'DONE' AND due_date < CURRENT_DATE) AS overdue, " +
                "(SELECT COUNT(*) FROM events WHERE event_date BETWEEN CURRENT_DATE AND CURRENT_DATE + 14) AS events_soon");
        List<Map<String, Object>> groups = Database.query("SELECT g.name, l.full_name AS leader, " +
                "(SELECT COUNT(*) FROM group_members gm WHERE gm.group_id = g.id) AS members, " +
                "(SELECT COUNT(*) FROM community_posts p JOIN group_members gm ON gm.user_id = p.author_id AND gm.group_id = g.id WHERE p.created_at > NOW() - INTERVAL '7 days') AS posts, " +
                "(SELECT COUNT(*) FROM group_tasks t WHERE t.group_id = g.id AND t.status = 'DONE' AND t.updated_at > NOW() - INTERVAL '7 days') AS done, " +
                "(SELECT COUNT(*) FROM group_tasks t WHERE t.group_id = g.id AND t.status <> 'DONE' AND t.due_date < CURRENT_DATE) AS overdue " +
                "FROM crew_groups g LEFT JOIN users l ON l.id = g.leader_id ORDER BY g.name");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("stats", st);
        out.put("groups", groups);
        return out;
    }

    static long n(Map<String, Object> m, String k) { return m.get(k) == null ? 0 : ((Number) m.get(k)).longValue(); }

    /** Nhận xét theo luật (dùng khi chưa có khóa AI). */
    public static List<String> ruleInsight(Map<String, Object> d) {
        @SuppressWarnings("unchecked") Map<String, Object> s = (Map<String, Object>) d.get("stats");
        @SuppressWarnings("unchecked") List<Map<String, Object>> groups = (List<Map<String, Object>>) d.get("groups");
        List<String> out = new ArrayList<>();
        long posts = n(s, "posts"), prev = n(s, "postsPrev");
        if (posts + prev > 0) out.add(posts >= prev ? "Bảng tin sôi nổi hơn tuần trước: " + posts + " bài (tuần trước " + prev + ")."
                : "Bảng tin trầm hơn tuần trước: " + posts + " bài (tuần trước " + prev + "). Nên gợi ý chủ đề hoặc tổ chức hỏi đáp.");
        if (n(s, "newMembers") > 0) out.add(n(s, "newMembers") + " thành viên mới trong tuần, nên chào mừng ở #chung và xếp nhóm.");
        if (n(s, "idleMembers") > 0) out.add(n(s, "idleMembers") + " thành viên không hoạt động hơn 14 ngày. Leader nên nhắn hỏi thăm.");
        if (n(s, "overdue") > 0) out.add(n(s, "overdue") + " việc đang quá hạn. Xem lại khối lượng giao cho từng người.");
        if (n(s, "pending") + n(s, "reports") > 0) out.add("Hàng chờ: " + n(s, "pending") + " bài chờ duyệt, " + n(s, "reports") + " báo cáo vi phạm.");
        for (var g : groups) {
            if (n(g, "members") > 0 && n(g, "posts") == 0 && n(g, "done") == 0) out.add("Nhóm " + g.get("name") + " chưa có hoạt động tuần này" + (g.get("leader") == null ? " và chưa có Leader phụ trách." : "."));
            if (n(g, "overdue") >= 3) out.add("Nhóm " + g.get("name") + " có " + n(g, "overdue") + " việc quá hạn.");
        }
        if (n(s, "eventsSoon") > 0) out.add(n(s, "eventsSoon") + " sự kiện trong 2 tuần tới, nhớ mở đăng ký và nhắc thành viên.");
        if (out.isEmpty()) out.add("Chưa đủ dữ liệu để nhận xét. Khi có thành viên, bài viết và việc được giao, phần này sẽ tự cập nhật.");
        return out;
    }

    public static Map<String, Object> buildInsight(AuthUser u) {
        Map<String, Object> d = insightData();
        List<String> rules = ruleInsight(d);
        String ai = null;
        if (AiAssist.on("ai_weekly_insight")) {
            ai = AiAssist.text("Bạn là trợ lý phân tích cho Admin cộng đồng sinh viên Meta-mind-crew. Viết tiếng Việt, ngắn gọn, thực tế. " +
                            "Dựa CHỈ vào số liệu được cung cấp, đưa ra 3-5 gạch đầu dòng: điểm nổi bật, nhóm/điểm đáng lo, và việc nên làm tuần tới. Không bịa số liệu.",
                    "Số liệu 7 ngày qua (JSON): " + Json.write(d), u, "weekly_insight", 500, false);
        }
        Map<String, Object> out = new LinkedHashMap<>(d);
        out.put("rules", rules);
        out.put("ai", ai);
        return out;
    }

    static Object insight(Ctx ctx) {
        AuthUser u = ctx.requirePermission("LEADER_REPORT");
        return buildInsight(u);
    }

    // ---------------- Dịch giao diện ----------------

    public static final Map<String, String> LANGS = new LinkedHashMap<>();
    static {
        LANGS.put("en", "English");
        LANGS.put("zh", "Simplified Chinese (简体中文)");
        LANGS.put("ja", "Japanese (日本語)");
        LANGS.put("ko", "Korean (한국어)");
        LANGS.put("fr", "French (Français)");
    }
    static final RateLimiter TR_LIMIT = new RateLimiter(60, 60_000L);

    static String sha(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 16; i++) b.append(String.format("%02x", h[i]));
            return b.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** {lang, texts:[...]} -> {translations:{text: dịch}}. Có sẵn trong bộ đệm thì trả ngay; phần còn lại nhờ AI dịch rồi lưu lại. */
    static Object translate(Ctx ctx) {
        String lang = Objects.toString(ctx.str("lang"), "");
        if (!LANGS.containsKey(lang)) throw ApiException.badRequest("Ngôn ngữ chưa hỗ trợ");
        TR_LIMIT.check("tr:" + ctx.clientIp(), "Dịch quá nhanh, thử lại sau ít giây");
        LinkedHashSet<String> texts = new LinkedHashSet<>();
        for (var t : ctx.body().path("texts")) {
            String s = t.asText("").trim();
            if (s.isEmpty() || s.length() > 600 || !s.matches("(?s).*\\p{L}.*")) continue;
            texts.add(s);
            if (texts.size() >= 80) break;
        }
        Map<String, String> out = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        for (String s : texts) {
            Map<String, Object> r = Database.queryOne("SELECT dst FROM i18n_cache WHERE lang = ? AND src_hash = ?", lang, sha(s));
            if (r != null) out.put(s, (String) r.get("dst")); else missing.add(s);
        }
        boolean aiOn = AiAssist.on("ai_translate");
        int daily = SettingsService.integer("ai_translate_daily_limit", 3000);
        if (!missing.isEmpty() && aiOn && Database.count("SELECT COUNT(*) FROM i18n_cache WHERE created_at > NOW() - INTERVAL '1 day'") < daily) {
            for (int i = 0; i < missing.size(); i += 25) {
                List<String> part = missing.subList(i, Math.min(missing.size(), i + 25));
                var arr = Json.M.createArrayNode();
                part.forEach(arr::add);
                JsonNode res = AiAssist.json("You are a professional UI translator for a Vietnamese student community website named Meta-mind-crew. " +
                                "Translate each Vietnamese string into " + LANGS.get(lang) + ". Keep it short and natural for a website UI. " +
                                "Keep the placeholder {n} exactly as is (it stands for a number), and keep people's names, @usernames, #channel names, URLs, emoji and the brand name 'Meta-mind-crew' unchanged. " +
                                "Return ONLY a JSON object {\"t\":[...]} with the translations in the same order and the same count.",
                        arr.toString(), null, "translate", 3000);
                JsonNode t = res == null ? null : res.path("t");
                if (t == null || !t.isArray() || t.size() != part.size()) continue;
                for (int k = 0; k < part.size(); k++) {
                    String dst = t.get(k).asText("").trim();
                    if (dst.isEmpty() || dst.length() > 1500) continue;
                    out.put(part.get(k), dst);
                    Database.update("INSERT INTO i18n_cache(lang, src_hash, src, dst) VALUES (?,?,?,?) ON CONFLICT DO NOTHING", lang, sha(part.get(k)), part.get(k), dst);
                }
            }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("translations", out);
        m.put("ai", aiOn);
        return m;
    }

    static Object saveLang(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String lang = Objects.toString(ctx.str("lang"), "vi");
        if (!"vi".equals(lang) && !LANGS.containsKey(lang)) throw ApiException.badRequest("Ngôn ngữ chưa hỗ trợ");
        Database.update("UPDATE users SET lang = ? WHERE id = ?", lang, u.id());
        return Map.of("ok", true);
    }
}
