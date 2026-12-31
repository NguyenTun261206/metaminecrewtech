package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.Permissions;
import vn.metamindcrew.service.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v11 – Tìm kiếm thông minh (không dấu, sai dấu, AI hiểu câu hỏi), thống kê cá nhân (chuỗi ngày, mục tiêu tháng),
 * điểm thưởng & đổi quà, nhập dữ liệu từ Google Sheets.
 */
public final class SmartController {
    private SmartController() {}

    public static void register(Router r) {
        r.get("/api/me/stats", SmartController::stats);
        r.put("/api/me/goals", SmartController::saveGoals);
        r.get("/api/rewards", SmartController::rewards);
        r.post("/api/rewards/{id}/redeem", SmartController::redeem);
        r.post("/api/redemptions/{id}/cancel", SmartController::cancelRedemption);
        r.get("/api/admin/rewards", SmartController::adminRewards);
        r.post("/api/admin/rewards", ctx -> saveReward(ctx, null));
        r.put("/api/admin/rewards/{id}", ctx -> saveReward(ctx, ctx.idParam()));
        r.delete("/api/admin/rewards/{id}", SmartController::deleteReward);
        r.post("/api/admin/redemptions/{id}/{action}", SmartController::handleRedemption);
        r.post("/api/admin/points", SmartController::adjustPoints);
        r.get("/api/admin/points/leaderboard", SmartController::leaderboard);
        r.post("/api/admin/import/sheets", SmartController::importSheets);
    }

    // ================= Tìm kiếm thông minh =================

    static final Map<String, String> KIND_LABEL = new LinkedHashMap<>();
    static {
        KIND_LABEL.put("MEMBER", "Thành viên");
        KIND_LABEL.put("PROJECT", "Dự án");
        KIND_LABEL.put("EVENT", "Sự kiện");
        KIND_LABEL.put("ARTICLE", "Bài báo");
        KIND_LABEL.put("POST", "Bảng tin cộng đồng");
        KIND_LABEL.put("DOC", "Thư viện tài liệu");
        KIND_LABEL.put("JOB", "Việc làm");
        KIND_LABEL.put("STUDY", "Nhóm học tập");
        KIND_LABEL.put("IDEA", "Ý tưởng");
        KIND_LABEL.put("USER", "Người dùng");
        KIND_LABEL.put("CANDIDATE", "Thí sinh tiềm năng");
    }

    public static String norm(String s) {
        return Normalizer.normalize(Objects.toString(s, ""), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('đ', 'd').replace('Đ', 'D').toLowerCase(Locale.ROOT);
    }

    static final Set<String> STOP = Set.of("cac", "cua", "nhung", "nao", "gi", "la", "va", "co", "khong", "ve", "cho", "toi", "minh", "tim", "xem", "o", "trong", "nam", "the", "mot", "voi", "duoc", "nay", "kia", "hay");

    static List<String> tokens(String q) {
        List<String> out = new ArrayList<>();
        for (String w : norm(q).split("[^a-z0-9+#.]+")) if (w.length() >= 2 && !STOP.contains(w) && out.size() < 6) out.add(w);
        return out;
    }

    /** Một nhóm kết quả: biểu thức văn bản để tìm, cột tiêu đề, phụ đề, liên kết, cột năm (để lọc theo năm). */
    record Src(String kind, String from, String title, String sub, String link, String text, String year, boolean login) {}

    static List<Src> sources(AuthUser u) {
        List<Src> s = new ArrayList<>();
        s.add(new Src("MEMBER", "members", "full_name", "COALESCE(position, field, '')", "COALESCE('thanh-vien/' || slug, 'gioi-thieu.html')",
                "full_name || ' ' || COALESCE(field,'') || ' ' || COALESCE(school,'') || ' ' || COALESCE(position,'') || ' ' || COALESCE(short_bio,'')", null, false));
        s.add(new Src("PROJECT", "projects WHERE is_published", "title", "COALESCE(category,'') || COALESCE(' · ' || year, '')", "COALESCE('du-an/' || slug, 'du-an-chi-tiet.html?id=' || id)",
                "title || ' ' || COALESCE(description,'') || ' ' || COALESCE(category,'')", "year", false));
        s.add(new Src("EVENT", "events", "title", "to_char(event_date, 'DD/MM/YYYY') || COALESCE(' · ' || location, '')", "'su-kien.html'",
                "title || ' ' || COALESCE(location,'') || ' ' || COALESCE(description,'')", "EXTRACT(YEAR FROM event_date)", false));
        s.add(new Src("ARTICLE", "articles WHERE status = 'APPROVED'", "title", "COALESCE(source,'')", "'bai-bao.html'",
                "title || ' ' || COALESCE(summary,'') || ' ' || COALESCE(source,'')", "EXTRACT(YEAR FROM published_date)", false));
        if (u != null) {
            s.add(new Src("POST", "community_posts WHERE status = 'PUBLISHED'", "title", "LEFT(body, 90)", "'cong-dong.html?post=' || id", "title || ' ' || body", "EXTRACT(YEAR FROM created_at)", true));
            s.add(new Src("DOC", "documents WHERE status = 'PUBLISHED'", "title", "COALESCE(tags,'')", "'thu-vien.html?q=' || id",
                    "title || ' ' || COALESCE(tags,'') || ' ' || COALESCE(description,'')", "EXTRACT(YEAR FROM created_at)", true));
            s.add(new Src("JOB", "jobs WHERE status = 'OPEN'", "title", "company || COALESCE(' · ' || location, '')", "'viec-lam.html?id=' || id",
                    "title || ' ' || company || ' ' || COALESCE(skills,'') || ' ' || description", "EXTRACT(YEAR FROM created_at)", true));
            s.add(new Src("STUDY", "study_groups", "name", "COALESCE(topic,'')", "'nhom-hoc.html?id=' || id", "name || ' ' || COALESCE(topic,'') || ' ' || COALESCE(description,'')", null, true));
            s.add(new Src("IDEA", "ideas", "title", "LEFT(body, 90)", "'y-tuong.html'", "title || ' ' || body", "EXTRACT(YEAR FROM created_at)", true));
            s.add(new Src("USER", "users WHERE status = 'ACTIVE'", "full_name", "'@' || username || COALESCE(' · ' || school, '')", "'ho-so.html?u=' || username",
                    "full_name || ' ' || username || ' ' || COALESCE(school,'') || ' ' || COALESCE(major,'')", null, true));
            if (Permissions.allowed(u, "PROSPECT_MANAGE"))
                s.add(new Src("CANDIDATE", "candidates", "full_name", "COALESCE(school,'')", "'admin/thi-sinh.html'",
                        "full_name || ' ' || COALESCE(email,'') || ' ' || COALESCE(phone,'') || ' ' || COALESCE(school,'')", null, true));
        }
        return s;
    }

    static List<Map<String, Object>> run(Src s, List<String> toks, boolean strict, Integer year, int limit) {
        String base = s.from.contains(" WHERE ") ? s.from + " AND " : s.from + " WHERE ";
        List<Object> args = new ArrayList<>();
        StringBuilder score = new StringBuilder("0");
        List<String> conds = new ArrayList<>();
        for (String t : toks) {
            String like = "%" + t.replace("%", "").replace("_", "\\_") + "%";
            conds.add("mmc_norm(" + s.text + ") LIKE ?");
            args.add(like);
        }
        List<Object> sargs = new ArrayList<>();
        for (String t : toks) {
            String like = "%" + t.replace("%", "").replace("_", "\\_") + "%";
            score.append(" + CASE WHEN mmc_norm(").append(s.title).append(") LIKE ? THEN 3 ELSE 0 END + CASE WHEN mmc_norm(").append(s.text).append(") LIKE ? THEN 1 ELSE 0 END");
            sargs.add(like);
            sargs.add(like);
        }
        String where = "(" + String.join(strict ? " AND " : " OR ", conds) + ")";
        if (year != null && s.year != null) { where += " AND " + s.year + " = ?"; args.add(year); }
        List<Object> all = new ArrayList<>(sargs);
        all.addAll(args);
        try {
            List<Map<String, Object>> rows = Database.query("SELECT " + s.title + " AS title, " + s.sub + " AS sub, " + s.link + " AS link, (" + score + ") AS score FROM " + base + where +
                    " ORDER BY score DESC LIMIT " + limit, all.toArray());
            for (var r : rows) { r.put("kind", s.kind); r.put("group", KIND_LABEL.get(s.kind)); }
            return rows;
        } catch (Exception e) {
            return List.of();   // bảng chưa có ở bản cũ: bỏ qua nhóm
        }
    }

    static final Pattern YEAR = Pattern.compile("\\b(20[1-3]\\d)\\b");
    static final Map<String, String> KIND_WORDS = Map.ofEntries(
            Map.entry("du an", "PROJECT"), Map.entry("su kien", "EVENT"), Map.entry("workshop", "EVENT"), Map.entry("bai bao", "ARTICLE"),
            Map.entry("thanh vien", "MEMBER"), Map.entry("tai lieu", "DOC"), Map.entry("viec lam", "JOB"), Map.entry("thuc tap", "JOB"),
            Map.entry("tuyen dung", "JOB"), Map.entry("nhom hoc", "STUDY"), Map.entry("y tuong", "IDEA"), Map.entry("bai viet", "POST"), Map.entry("hoi dap", "POST"));

    public static Object search(Ctx ctx) {
        String q = Objects.toString(ctx.q("q"), "").trim();
        FeatureController.SEARCH_LIMIT.check("s:" + ctx.clientIp(), "Tìm quá nhanh, thử lại sau ít giây");
        Map<String, Object> out = new LinkedHashMap<>();
        if (q.length() < 2) { out.put("results", List.of()); return out; }
        if (q.length() > 120) q = q.substring(0, 120);
        AuthUser u = ctx.user;
        String n = norm(q);
        Integer year = null;
        Matcher ym = YEAR.matcher(n);
        if (ym.find()) year = Integer.parseInt(ym.group(1));
        Set<String> kinds = new LinkedHashSet<>();
        for (var e : KIND_WORDS.entrySet()) if (n.contains(e.getKey())) kinds.add(e.getValue());
        String stripped = n;
        for (String k : KIND_WORDS.keySet()) if (stripped.contains(k)) stripped = stripped.replace(k, " ");
        if (year != null) stripped = stripped.replace(String.valueOf(year), " ");
        List<String> toks = tokens(stripped);
        String understood = null;
        // Câu hỏi dài: nhờ AI rút từ khóa, loại nội dung, năm
        boolean question = q.contains("?") || q.split("\\s+").length >= 5;
        if (question && u != null && AiService.available() && "1".equals(Objects.toString(ctx.q("ai"), "1"))) {
            JsonNode j = AiAssist.json("Bạn chuyển câu tìm kiếm tiếng Việt thành bộ lọc. Loại hợp lệ: " + String.join(",", KIND_LABEL.keySet()) +
                    ". Trả JSON {\"keywords\": [tối đa 4 từ khóa ngắn, giữ thuật ngữ], \"kinds\": [loại phù hợp hoặc rỗng], \"year\": số năm hoặc null}.", q, u, "search", 200);
            if (j != null) {
                List<String> kw = new ArrayList<>();
                for (JsonNode k : j.path("keywords")) kw.addAll(tokens(k.asText()));
                if (!kw.isEmpty()) toks = kw.size() > 6 ? kw.subList(0, 6) : kw;
                Set<String> ak = new LinkedHashSet<>();
                for (JsonNode k : j.path("kinds")) if (KIND_LABEL.containsKey(k.asText())) ak.add(k.asText());
                if (!ak.isEmpty()) kinds = ak;
                if (j.path("year").canConvertToInt() && j.path("year").asInt() > 2000) year = j.path("year").asInt();
                understood = "AI hiểu là: " + (kinds.isEmpty() ? "mọi loại" : String.join(", ", kinds.stream().map(KIND_LABEL::get).toList())) +
                        (toks.isEmpty() ? "" : " · từ khóa: " + String.join(", ", toks)) + (year == null ? "" : " · năm " + year);
            }
        }
        if (toks.isEmpty() && kinds.isEmpty() && year == null) toks = tokens(n);
        if (toks.isEmpty()) toks = List.of(n.replaceAll("[^a-z0-9]", "").isEmpty() ? n : n.replaceAll("\\s+", " ").trim());
        List<Map<String, Object>> res = new ArrayList<>();
        boolean relaxed = false;
        for (Src s : sources(u)) {
            if (!kinds.isEmpty() && !kinds.contains(s.kind)) continue;
            res.addAll(run(s, toks, true, year, 5));
        }
        // Không ra gì (gõ sai một từ): nới điều kiện, chỉ cần khớp một từ, xếp theo số từ khớp
        if (res.size() < 2 && toks.size() > 1) {
            relaxed = true;
            Set<String> seen = new HashSet<>();
            for (var r : res) seen.add(r.get("kind") + "|" + r.get("link"));
            for (Src s : sources(u)) {
                if (!kinds.isEmpty() && !kinds.contains(s.kind)) continue;
                for (var r : run(s, toks, false, year, 4)) if (seen.add(r.get("kind") + "|" + r.get("link"))) res.add(r);
            }
        }
        for (var r : res) r.remove("score");
        out.put("results", res);
        if (understood != null) out.put("understood", understood);
        else if (!kinds.isEmpty() || year != null) out.put("understood", "Lọc: " + (kinds.isEmpty() ? "mọi loại" : String.join(", ", kinds.stream().map(KIND_LABEL::get).toList())) + (year == null ? "" : " · năm " + year));
        if (relaxed && !res.isEmpty()) out.put("relaxed", true);
        return out;
    }

    // ================= Thống kê cá nhân =================

    static final List<String[]> GOAL_KEYS = List.of(
            new String[]{"posts", "Bài chia sẻ"}, new String[]{"comments", "Bình luận giúp người khác"}, new String[]{"events", "Sự kiện tham gia"},
            new String[]{"tasks", "Việc hoàn thành"}, new String[]{"studyDays", "Ngày hoạt động"});

    static Object stats(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long uid = u.id();
        // Hoạt động theo ngày trong 365 ngày: bài, bình luận, tin chat, điểm danh, việc xong, học bài
        List<Map<String, Object>> days = Database.query(
                "SELECT d::date AS day, SUM(n)::int AS n FROM (" +
                "SELECT created_at::date AS d, COUNT(*) AS n FROM community_posts WHERE author_id = ? AND created_at > NOW() - INTERVAL '366 days' GROUP BY 1 UNION ALL " +
                "SELECT created_at::date, COUNT(*) FROM community_comments WHERE author_id = ? AND created_at > NOW() - INTERVAL '366 days' GROUP BY 1 UNION ALL " +
                "SELECT created_at::date, COUNT(*) FROM chat_messages WHERE user_id = ? AND created_at > NOW() - INTERVAL '366 days' GROUP BY 1 UNION ALL " +
                "SELECT checked_at::date, COUNT(*) FROM attendance_records WHERE user_id = ? AND checked_at > NOW() - INTERVAL '366 days' GROUP BY 1 UNION ALL " +
                "SELECT updated_at::date, COUNT(*) FROM group_tasks WHERE assignee_id = ? AND status = 'DONE' AND updated_at > NOW() - INTERVAL '366 days' GROUP BY 1 UNION ALL " +
                "SELECT done_at::date, COUNT(*) FROM course_progress WHERE user_id = ? AND done_at > NOW() - INTERVAL '366 days' GROUP BY 1 UNION ALL " +
                "SELECT checked_in_at::date, COUNT(*) FROM event_registrations WHERE user_id = ? AND checked_in_at > NOW() - INTERVAL '366 days' GROUP BY 1" +
                ") x GROUP BY 1 ORDER BY 1", uid, uid, uid, uid, uid, uid, uid);
        Set<LocalDate> active = new HashSet<>();
        for (var d : days) active.add(LocalDate.parse(String.valueOf(d.get("day"))));
        LocalDate today = LocalDate.now(DashboardController.zone());
        int cur = 0;
        LocalDate p = active.contains(today) ? today : today.minusDays(1);
        while (active.contains(p)) { cur++; p = p.minusDays(1); }
        int best = 0, run = 0;
        for (LocalDate d = today.minusDays(365); !d.isAfter(today); d = d.plusDays(1)) { run = active.contains(d) ? run + 1 : 0; best = Math.max(best, run); }
        LocalDate m0 = today.withDayOfMonth(1);
        Map<String, Object> month = Database.queryOne("SELECT " +
                "(SELECT COUNT(*) FROM community_posts WHERE author_id = ? AND status = 'PUBLISHED' AND created_at >= ?) AS posts, " +
                "(SELECT COUNT(*) FROM community_comments WHERE author_id = ? AND NOT hidden AND created_at >= ?) AS comments, " +
                "(SELECT COUNT(*) FROM event_registrations WHERE user_id = ? AND (checked_in_at >= ? OR (checked_in_at IS NULL AND created_at >= ?))) AS events, " +
                "(SELECT COUNT(*) FROM group_tasks WHERE assignee_id = ? AND status = 'DONE' AND updated_at >= ?) AS tasks",
                uid, m0, uid, m0, uid, m0, m0, uid, m0);
        month.put("studyDays", active.stream().filter(d -> !d.isBefore(m0)).count());
        Map<String, Object> g = Database.queryOne("SELECT goals FROM users WHERE id = ?", uid);
        JsonNode goals = g != null && g.get("goals") instanceof JsonNode j ? j : Json.obj();
        List<Map<String, Object>> goalList = new ArrayList<>();
        for (String[] k : GOAL_KEYS) {
            int target = goals.path(k[0]).asInt(0);
            long done = ((Number) month.get(k[0])).longValue();
            goalList.add(Map.of("key", k[0], "label", k[1], "target", target, "done", done));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("days", days);
        out.put("streak", Map.of("current", cur, "best", best, "activeDays", active.size()));
        out.put("goals", goalList);
        out.put("month", today.getMonthValue() + "/" + today.getYear());
        out.put("points", PointsService.summary(uid));
        out.put("rank", PointsService.rank(uid));
        return out;
    }

    static Object saveGoals(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        ObjectNode o = Json.obj();
        for (String[] k : GOAL_KEYS) {
            int v = ctx.body().path(k[0]).asInt(0);
            if (v < 0 || v > 500) throw ApiException.badRequest("Mục tiêu phải từ 0 đến 500");
            if (v > 0) o.put(k[0], v);
        }
        Database.update("UPDATE users SET goals = ?::jsonb WHERE id = ?", o.toString(), u.id());
        return Map.of("ok", true, "message", "Đã lưu mục tiêu tháng");
    }

    // ================= Điểm thưởng & đổi quà =================

    static Object rewards(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("points", PointsService.summary(u.id()));
        out.put("rules", PointsService.RULES);
        out.put("rewards", Database.query("SELECT r.id, r.name, r.description, r.cost, r.stock, r.image_url, " +
                "(r.stock IS NULL OR r.stock > (SELECT COUNT(*) FROM reward_redemptions x WHERE x.reward_id = r.id AND x.status IN ('REQUESTED','APPROVED','DELIVERED'))) AS available " +
                "FROM rewards r WHERE r.is_active ORDER BY r.sort_order, r.cost"));
        out.put("history", Database.query("SELECT id, reward_name, cost, status, note, created_at FROM reward_redemptions WHERE user_id = ? ORDER BY id DESC LIMIT 50", u.id()));
        out.put("adjustments", Database.query("SELECT points, reason, created_at FROM point_adjustments WHERE user_id = ? ORDER BY id DESC LIMIT 30", u.id()));
        out.put("top", PointsService.top(10));
        return out;
    }

    static Object redeem(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        long rid = ctx.idParam();
        return Database.tx(() -> {
            Map<String, Object> r = Database.queryOne("SELECT name, cost, stock, is_active FROM rewards WHERE id = ? FOR UPDATE", rid);
            if (r == null || !Boolean.TRUE.equals(r.get("isActive"))) throw ApiException.notFound("quà");
            int cost = ((Number) r.get("cost")).intValue();
            if (r.get("stock") != null && Database.count("SELECT COUNT(*) FROM reward_redemptions WHERE reward_id = ? AND status IN ('REQUESTED','APPROVED','DELIVERED')", rid) >= ((Number) r.get("stock")).longValue())
                throw ApiException.conflict("Quà này đã hết");
            Database.queryOne("SELECT pg_advisory_xact_lock(?) IS NULL AS x", 880000L + u.id());   // chống bấm đổi 2 lần cùng lúc
            long bal = ((Number) PointsService.summary(u.id()).get("balance")).longValue();
            if (bal < cost) throw ApiException.badRequest("Bạn còn " + bal + " điểm, cần " + cost + " điểm để đổi quà này");
            long id = Database.insert("INSERT INTO reward_redemptions(reward_id, reward_name, user_id, cost) VALUES (?,?,?,?)", rid, r.get("name"), u.id(), cost);
            NotificationService.notifyMany(OrgController.managers("REWARD_MANAGE"), "MOD", u.fullName() + " đổi quà: " + r.get("name"), cost + " điểm", "admin/doi-qua.html", u.id());
            ctx.status = 201;
            return Map.of("id", id, "message", "Đã gửi yêu cầu đổi " + r.get("name") + ". Ban điều phối sẽ liên hệ trao quà.");
        });
    }

    static Object cancelRedemption(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        if (Database.update("UPDATE reward_redemptions SET status = 'CANCELLED', updated_at = NOW() WHERE id = ? AND user_id = ? AND status = 'REQUESTED'", ctx.idParam(), u.id()) == 0)
            throw ApiException.badRequest("Chỉ hủy được yêu cầu đang chờ duyệt");
        return Map.of("ok", true, "message", "Đã hủy, điểm được hoàn lại");
    }

    static Object adminRewards(Ctx ctx) {
        ctx.requirePermission("REWARD_MANAGE");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rewards", Database.query("SELECT r.*, (SELECT COUNT(*) FROM reward_redemptions x WHERE x.reward_id = r.id AND x.status IN ('REQUESTED','APPROVED','DELIVERED')) AS redeemed FROM rewards r ORDER BY r.sort_order, r.cost"));
        out.put("redemptions", Database.query("SELECT x.id, x.reward_name, x.cost, x.status, x.note, x.created_at, u.full_name AS user_name, u.username, h.full_name AS handled_name " +
                "FROM reward_redemptions x JOIN users u ON u.id = x.user_id LEFT JOIN users h ON h.id = x.handled_by ORDER BY CASE x.status WHEN 'REQUESTED' THEN 0 WHEN 'APPROVED' THEN 1 ELSE 2 END, x.id DESC LIMIT 200"));
        out.put("top", PointsService.top(20));
        out.put("rules", PointsService.RULES);
        return out;
    }

    static Object saveReward(Ctx ctx, Long id) {
        ctx.requirePermission("REWARD_MANAGE");
        String name = LearnController.clean(ctx.str("name"), 160, "tên quà", true);
        String desc = LearnController.clean(ctx.str("description"), 1000, "mô tả", false);
        int cost = ctx.body().path("cost").asInt(0);
        if (cost <= 0 || cost > 100000) throw ApiException.badRequest("Số điểm phải từ 1 đến 100.000");
        Integer stock = ctx.body().hasNonNull("stock") && !ctx.body().path("stock").asText().isBlank() ? ctx.body().path("stock").asInt() : null;
        if (stock != null && stock < 0) throw ApiException.badRequest("Số lượng không hợp lệ");
        String img = Objects.toString(ctx.str("imageUrl"), "").trim();
        if (!img.isEmpty() && !img.matches("^(/api/media/\\d+|https://[^\\s\"'<>]{5,490})$")) throw ApiException.badRequest("Ảnh không hợp lệ");
        boolean active = !Boolean.FALSE.equals(ctx.bool("isActive"));
        if (id == null) {
            long nid = Database.insert("INSERT INTO rewards(name, description, cost, stock, image_url, is_active) VALUES (?,?,?,?,?,?)", name, desc, cost, stock, img.isEmpty() ? null : img, active);
            AuditService.action(ctx, "REWARD_CREATE", "REWARD", nid, "Thêm quà " + name + " (" + cost + " điểm)");
            ctx.status = 201;
            return Map.of("id", nid);
        }
        if (Database.update("UPDATE rewards SET name = ?, description = ?, cost = ?, stock = ?, image_url = ?, is_active = ? WHERE id = ?", name, desc, cost, stock, img.isEmpty() ? null : img, active, id) == 0)
            throw ApiException.notFound("quà");
        AuditService.action(ctx, "REWARD_UPDATE", "REWARD", id, "Sửa quà " + name);
        return Map.of("ok", true);
    }

    static Object deleteReward(Ctx ctx) {
        ctx.requirePermission("REWARD_MANAGE");
        Map<String, Object> r = Database.queryOne("SELECT name FROM rewards WHERE id = ?", ctx.idParam());
        if (r == null) throw ApiException.notFound("quà");
        Database.update("DELETE FROM rewards WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "REWARD_DELETE", "REWARD", ctx.idParam(), "Xóa quà " + r.get("name"));
        return Map.of("ok", true);
    }

    static Object handleRedemption(Ctx ctx) {
        AuthUser by = ctx.requirePermission("REWARD_MANAGE");
        long id = ctx.idParam();
        String act = ctx.pathParams.get("action");
        Map<String, Object> x = Database.queryOne("SELECT user_id, reward_name, status FROM reward_redemptions WHERE id = ?", id);
        if (x == null) throw ApiException.notFound("yêu cầu đổi quà");
        String st = String.valueOf(x.get("status"));
        String to = switch (act) {
            case "approve" -> { if (!"REQUESTED".equals(st)) throw ApiException.conflict("Yêu cầu đã được xử lý"); yield "APPROVED"; }
            case "deliver" -> { if (!"REQUESTED".equals(st) && !"APPROVED".equals(st)) throw ApiException.conflict("Yêu cầu đã được xử lý"); yield "DELIVERED"; }
            case "reject" -> { if (!"REQUESTED".equals(st) && !"APPROVED".equals(st)) throw ApiException.conflict("Yêu cầu đã được xử lý"); yield "REJECTED"; }
            default -> throw ApiException.notFound("thao tác");
        };
        String note = LearnController.clean(ctx.str("note"), 500, "ghi chú", false);
        Database.update("UPDATE reward_redemptions SET status = ?, note = COALESCE(?, note), handled_by = ?, updated_at = NOW() WHERE id = ?", to, note, by.id(), id);
        String name = String.valueOf(x.get("rewardName"));
        String msg = switch (to) { case "APPROVED" -> "Yêu cầu đổi " + name + " đã được duyệt"; case "DELIVERED" -> "Bạn đã nhận " + name; default -> "Yêu cầu đổi " + name + " chưa được duyệt, điểm đã hoàn lại"; };
        NotificationService.notify(((Number) x.get("userId")).longValue(), "SYSTEM", msg, note, "diem-thuong.html", by.id());
        AuditService.action(ctx, "REDEEM_" + to, "REWARD", id, msg);
        return Map.of("ok", true);
    }

    static Object adjustPoints(Ctx ctx) {
        AuthUser by = ctx.requirePermission("REWARD_MANAGE");
        String username = Objects.toString(ctx.str("username"), "").trim().toLowerCase(Locale.ROOT).replaceFirst("^@", "");
        Map<String, Object> t = Database.queryOne("SELECT id, full_name FROM users WHERE username = ? AND status = 'ACTIVE'", username);
        if (t == null) throw ApiException.notFound("thành viên @" + username);
        int pts = ctx.body().path("points").asInt(0);
        if (pts == 0 || Math.abs(pts) > 5000) throw ApiException.badRequest("Số điểm cộng/trừ từ 1 đến 5.000");
        String reason = LearnController.clean(ctx.str("reason"), 300, "lý do", true);
        long uid = ((Number) t.get("id")).longValue();
        Database.insert("INSERT INTO point_adjustments(user_id, points, reason, by_user) VALUES (?,?,?,?)", uid, pts, reason, by.id());
        NotificationService.notify(uid, "SYSTEM", (pts > 0 ? "Bạn được cộng " + pts : "Bạn bị trừ " + (-pts)) + " điểm thưởng", reason, "diem-thuong.html", by.id());
        AuditService.action(ctx, "POINTS_ADJUST", "USER", uid, (pts > 0 ? "Cộng " : "Trừ ") + Math.abs(pts) + " điểm cho " + t.get("fullName") + ": " + reason);
        return Map.of("ok", true, "message", "Đã " + (pts > 0 ? "cộng " : "trừ ") + Math.abs(pts) + " điểm cho " + t.get("fullName"));
    }

    static Object leaderboard(Ctx ctx) {
        ctx.requirePermission("REWARD_MANAGE");
        return Map.of("top", PointsService.top(50));
    }

    // ================= Nhập dữ liệu từ Google Sheets =================

    static final Pattern SHEET = Pattern.compile("docs\\.google\\.com/spreadsheets/d/([A-Za-z0-9_-]{20,80})(?:/[^#?]*)?(?:[?#].*?gid=(\\d+))?");
    static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build();

    /** Lấy bảng tính Google Sheets (chế độ "Ai có đường liên kết đều xem được") dạng CSV để đưa vào Nhập dữ liệu nhanh. */
    static Object importSheets(Ctx ctx) {
        ctx.requirePermission("IMPORT_DATA");
        String url = Objects.toString(ctx.str("url"), "").trim();
        Matcher m = SHEET.matcher(url);
        if (!m.find()) throw ApiException.badRequest("Hãy dán đường liên kết Google Sheets (docs.google.com/spreadsheets/d/…)");
        String base = vn.metamindcrew.config.AppConfig.env("SHEETS_EXPORT_BASE");
        String exp = (base == null || base.isBlank() ? "https://docs.google.com" : base.replaceAll("/+$", "")) + "/spreadsheets/d/" + m.group(1) + "/export?format=csv" + (m.group(2) != null ? "&gid=" + m.group(2) : "");
        try {
            HttpResponse<byte[]> res = HTTP.send(HttpRequest.newBuilder(URI.create(exp)).timeout(Duration.ofSeconds(20)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            String type = res.headers().firstValue("Content-Type").orElse("");
            if (res.statusCode() >= 400 || type.contains("text/html"))
                throw ApiException.badRequest("Không đọc được bảng tính. Trong Google Sheets bấm Chia sẻ › \"Bất kỳ ai có đường liên kết\" › Người xem, rồi thử lại.");
            byte[] b = res.body();
            if (b.length > 2_000_000) throw ApiException.badRequest("Bảng tính quá lớn (tối đa 2MB). Hãy tách bớt dòng.");
            String csv = new String(b, StandardCharsets.UTF_8);
            if (csv.startsWith("\uFEFF")) csv = csv.substring(1);
            long rows = csv.lines().filter(l -> !l.isBlank()).count();
            AuditService.action(ctx, "IMPORT_SHEETS", "IMPORT", null, "Lấy dữ liệu từ Google Sheets (" + rows + " dòng)");
            return Map.of("csv", csv, "rows", rows, "message", "Đã lấy " + rows + " dòng từ Google Sheets");
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(502, "Không kết nối được Google Sheets, hãy thử lại sau");
        }
    }
}
