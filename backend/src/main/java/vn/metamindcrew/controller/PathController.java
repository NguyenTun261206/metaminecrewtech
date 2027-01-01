package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.service.AiAssist;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.CommunityService;
import vn.metamindcrew.service.NewsletterService;
import vn.metamindcrew.service.NotificationService;

import java.text.Normalizer;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** v14: lộ trình học, ghép bạn học hằng tuần, portfolio công khai (/@ten). */
public final class PathController {
    private PathController() {}

    public static void register(Router r) {
        r.get("/api/paths", PathController::listPaths);
        r.get("/api/paths/{id}", PathController::getPath);
        r.post("/api/paths/steps/{id}/done", ctx -> markStep(ctx, true));
        r.delete("/api/paths/steps/{id}/done", ctx -> markStep(ctx, false));
        r.get("/api/admin/paths", PathController::adminPaths);
        r.post("/api/admin/paths", PathController::savePath);
        r.put("/api/admin/paths/{id}", PathController::savePath);
        r.delete("/api/admin/paths/{id}", PathController::deletePath);
        r.get("/api/admin/paths/refs", PathController::refs);
        r.get("/api/me/buddies", PathController::buddies);
        r.post("/api/me/buddies/{id}/dismiss", PathController::dismissBuddy);
        r.post("/api/me/buddies/{id}/greeting", PathController::greeting);
        r.put("/api/me/portfolio", PathController::savePortfolio);
        r.get("/api/public/portfolio/{username}", PathController::portfolio);
    }

    static final Set<String> KINDS = Set.of("COURSE", "CHALLENGE", "PROJECT", "DOC", "LINK");
    static final Map<String, String> LEVEL = Map.of("BASIC", "Cơ bản", "MID", "Trung bình", "ADVANCED", "Nâng cao");

    // ---------------- Lộ trình ----------------

    static Object listPaths(Ctx ctx) {
        boolean staff = ctx.user != null && ctx.can("PATH_MANAGE");
        List<Map<String, Object>> list = Database.query("SELECT p.id, p.title, p.description, p.level, p.is_published, u.full_name AS author, " +
                "(SELECT COUNT(*) FROM learning_path_steps s WHERE s.path_id = p.id) AS steps, " +
                "(SELECT COUNT(DISTINCT pr.user_id) FROM learning_path_progress pr JOIN learning_path_steps s ON s.id = pr.step_id WHERE s.path_id = p.id) AS learners " +
                "FROM learning_paths p LEFT JOIN users u ON u.id = p.created_by WHERE p.is_published OR ? ORDER BY p.is_published DESC, p.id DESC", staff);
        if (ctx.user != null) for (var p : list)
            p.put("done", Database.count("SELECT COUNT(*) FROM learning_path_progress pr JOIN learning_path_steps s ON s.id = pr.step_id WHERE s.path_id = ? AND pr.user_id = ?", p.get("id"), ctx.user.id()));
        for (var p : list) p.put("levelLabel", LEVEL.getOrDefault(String.valueOf(p.get("level")), ""));
        return Map.of("paths", list);
    }

    static Object getPath(Ctx ctx) {
        Map<String, Object> p = Database.queryOne("SELECT p.id, p.title, p.description, p.level, p.is_published, u.full_name AS author FROM learning_paths p LEFT JOIN users u ON u.id = p.created_by WHERE p.id = ?", ctx.idParam());
        if (p == null || (!Boolean.TRUE.equals(p.get("isPublished")) && !(ctx.user != null && ctx.can("PATH_MANAGE")))) throw ApiException.notFound("lộ trình");
        List<Map<String, Object>> steps = Database.query("SELECT id, sort_order, kind, ref_id, title, url, note FROM learning_path_steps WHERE path_id = ? ORDER BY sort_order, id", p.get("id"));
        Set<Long> done = new HashSet<>();
        if (ctx.user != null) for (var d : Database.query("SELECT pr.step_id FROM learning_path_progress pr JOIN learning_path_steps s ON s.id = pr.step_id WHERE s.path_id = ? AND pr.user_id = ?", p.get("id"), ctx.user.id()))
            done.add(((Number) d.get("stepId")).longValue());
        boolean nextSet = false;
        for (var s : steps) {
            boolean d = done.contains(((Number) s.get("id")).longValue());
            s.put("done", d);
            s.put("link", linkOf(s));
            if (!d && !nextSet) { s.put("next", true); nextSet = true; }
        }
        p.put("steps", steps);
        p.put("levelLabel", LEVEL.getOrDefault(String.valueOf(p.get("level")), ""));
        p.put("learners", Database.count("SELECT COUNT(DISTINCT pr.user_id) FROM learning_path_progress pr JOIN learning_path_steps s ON s.id = pr.step_id WHERE s.path_id = ?", p.get("id")));
        return p;
    }

    static String linkOf(Map<String, Object> s) {
        Object ref = s.get("refId");
        return switch (String.valueOf(s.get("kind"))) {
            case "COURSE" -> ref == null ? "khoa-hoc.html" : "khoa-hoc.html#khoa-" + ref;
            case "CHALLENGE" -> ref == null ? "thu-thach.html" : "thu-thach.html#thu-thach-" + ref;
            case "PROJECT" -> ref == null ? "du-an.html" : "du-an-chi-tiet.html?id=" + ref;
            case "DOC" -> ref == null ? "thu-vien.html" : "thu-vien.html#tai-lieu-" + ref;
            default -> s.get("url") == null ? null : String.valueOf(s.get("url"));
        };
    }

    static Object markStep(Ctx ctx, boolean done) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> s = Database.queryOne("SELECT s.id, s.path_id, p.title FROM learning_path_steps s JOIN learning_paths p ON p.id = s.path_id WHERE s.id = ? AND p.is_published", id);
        if (s == null) throw ApiException.notFound("bước");
        if (done) Database.update("INSERT INTO learning_path_progress(user_id, step_id) VALUES (?,?) ON CONFLICT DO NOTHING", u.id(), id);
        else Database.update("DELETE FROM learning_path_progress WHERE user_id = ? AND step_id = ?", u.id(), id);
        try { vn.metamindcrew.service.PlannerService.syncPathStep(u.id(), id, done); } catch (Exception e) { System.err.println("[PLANNER] sync: " + e.getMessage()); }
        long total = Database.count("SELECT COUNT(*) FROM learning_path_steps WHERE path_id = ?", s.get("pathId"));
        long mine = Database.count("SELECT COUNT(*) FROM learning_path_progress pr JOIN learning_path_steps st ON st.id = pr.step_id WHERE st.path_id = ? AND pr.user_id = ?", s.get("pathId"), u.id());
        boolean finished = done && total > 0 && mine == total;
        if (finished) NotificationService.webOnly(u.id(), "SYSTEM", "Hoàn thành lộ trình \"" + s.get("title") + "\"", "Bạn đã đi hết " + total + " bước. Chúc mừng!", "lo-trinh.html?id=" + s.get("pathId"), null);
        return Map.of("ok", true, "done", mine, "total", total, "finished", finished);
    }

    static Object adminPaths(Ctx ctx) {
        ctx.requirePermission("PATH_MANAGE");
        List<Map<String, Object>> list = Database.query("SELECT p.id, p.title, p.description, p.level, p.is_published, p.created_at, " +
                "(SELECT COUNT(DISTINCT pr.user_id) FROM learning_path_progress pr JOIN learning_path_steps s ON s.id = pr.step_id WHERE s.path_id = p.id) AS learners FROM learning_paths p ORDER BY p.id DESC");
        for (var p : list) p.put("steps", Database.query("SELECT id, kind, ref_id, title, url, note FROM learning_path_steps WHERE path_id = ? ORDER BY sort_order, id", p.get("id")));
        return Map.of("paths", list);
    }

    static Object savePath(Ctx ctx) {
        AuthUser u = ctx.requirePermission("PATH_MANAGE");
        JsonNode b = ctx.body();
        String title = b.path("title").asText("").trim();
        if (title.length() < 3 || title.length() > 200) throw ApiException.badRequest("Tên lộ trình 3–200 ký tự");
        String desc = b.path("description").asText("").trim();
        if (desc.length() > 3000) throw ApiException.badRequest("Mô tả tối đa 3.000 ký tự");
        String level = b.path("level").asText("BASIC");
        if (!LEVEL.containsKey(level)) level = "BASIC";
        JsonNode steps = b.path("steps");
        if (!steps.isArray() || steps.isEmpty()) throw ApiException.badRequest("Lộ trình cần ít nhất 1 bước");
        if (steps.size() > 40) throw ApiException.badRequest("Tối đa 40 bước");
        List<Object[]> rows = new ArrayList<>();
        int i = 0;
        for (JsonNode s : steps) {
            String kind = s.path("kind").asText("LINK").toUpperCase(Locale.ROOT);
            if (!KINDS.contains(kind)) throw ApiException.badRequest("Loại bước không hợp lệ");
            String st = s.path("title").asText("").trim();
            if (st.isEmpty() || st.length() > 200) throw ApiException.badRequest("Bước " + (i + 1) + ": tên 1–200 ký tự");
            Long ref = s.hasNonNull("refId") && s.path("refId").asLong(0) > 0 ? s.path("refId").asLong() : null;
            String url = s.path("url").asText("").trim();
            if (!url.isEmpty() && !url.matches("^https?://\\S{3,490}$")) throw ApiException.badRequest("Bước " + (i + 1) + ": liên kết phải bắt đầu bằng http:// hoặc https://");
            String note = s.path("note").asText("").trim();
            if (note.length() > 500) throw ApiException.badRequest("Bước " + (i + 1) + ": ghi chú tối đa 500 ký tự");
            rows.add(new Object[]{s.path("id").asLong(0), i++, kind, ref, st, url.isEmpty() ? null : url, note.isEmpty() ? null : note});
        }
        boolean pub = b.path("isPublished").asBoolean(false);
        String lv = level;
        final long[] pid = {ctx.pathParams.containsKey("id") ? ctx.idParam() : 0};
        Database.tx(() -> {
            if (pid[0] == 0) pid[0] = Database.insert("INSERT INTO learning_paths(title, description, level, is_published, created_by) VALUES (?,?,?,?,?)", title, desc, lv, pub, u.id());
            else if (Database.update("UPDATE learning_paths SET title = ?, description = ?, level = ?, is_published = ? WHERE id = ?", title, desc, lv, pub, pid[0]) == 0) throw ApiException.notFound("lộ trình");
            // Giữ id các bước cũ (để tiến độ người học không mất), xóa bước bị bỏ, thêm bước mới
            List<Long> keep = new ArrayList<>();
            for (Object[] r : rows) {
                long sid = (Long) r[0];
                if (sid > 0 && Database.update("UPDATE learning_path_steps SET sort_order = ?, kind = ?, ref_id = ?, title = ?, url = ?, note = ? WHERE id = ? AND path_id = ?",
                        r[1], r[2], r[3], r[4], r[5], r[6], sid, pid[0]) > 0) keep.add(sid);
                else keep.add(Database.insert("INSERT INTO learning_path_steps(path_id, sort_order, kind, ref_id, title, url, note) VALUES (?,?,?,?,?,?,?)", pid[0], r[1], r[2], r[3], r[4], r[5], r[6]));
            }
            Database.update("DELETE FROM learning_path_steps WHERE path_id = ? AND NOT (id = ANY(?))", pid[0], keep.toArray(new Long[0]));
            return null;
        });
        AuditService.action(ctx, ctx.pathParams.containsKey("id") ? "PATH_UPDATE" : "PATH_CREATE", "LEARNING_PATH", pid[0], Map.of("steps", rows.size()), "Lưu lộ trình " + title);
        return Map.of("ok", true, "id", pid[0]);
    }

    static Object deletePath(Ctx ctx) {
        ctx.requirePermission("PATH_MANAGE");
        if (Database.update("DELETE FROM learning_paths WHERE id = ?", ctx.idParam()) == 0) throw ApiException.notFound("lộ trình");
        AuditService.action(ctx, "PATH_DELETE", "LEARNING_PATH", ctx.idParam(), null, "Xóa lộ trình");
        return Map.of("ok", true);
    }

    /** Danh sách để chọn khi thêm bước: khóa học, thử thách, dự án, tài liệu. */
    static Object refs(Ctx ctx) {
        ctx.requirePermission("PATH_MANAGE");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("COURSE", Database.query("SELECT id, title FROM courses WHERE is_published ORDER BY id DESC LIMIT 100"));
        out.put("CHALLENGE", Database.query("SELECT id, title FROM challenges ORDER BY id DESC LIMIT 100"));
        out.put("PROJECT", Database.query("SELECT id, title FROM projects WHERE is_published ORDER BY id DESC LIMIT 100"));
        out.put("DOC", Database.query("SELECT id, title FROM documents WHERE status = 'APPROVED' ORDER BY id DESC LIMIT 100"));
        return out;
    }

    // ---------------- Ghép bạn học ----------------

    static String norm(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace('đ', 'd'), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    static Set<String> skillSet(Object json) {
        Set<String> out = new HashSet<>();
        if (json instanceof JsonNode j) for (JsonNode s : j) { String n = norm(s.path("name").asText("")); if (!n.isEmpty()) out.add(n); }
        return out;
    }

    static final Set<String> TIME_WORDS = Set.of("sang", "chieu", "toi", "dem", "t2", "t3", "t4", "t5", "t6", "t7", "cn");

    static Set<String> timeSet(String s) {
        Set<String> out = new java.util.LinkedHashSet<>();
        String n = norm(s).replace("thu 2", "t2").replace("thu 3", "t3").replace("thu 4", "t4").replace("thu 5", "t5").replace("thu 6", "t6").replace("thu 7", "t7")
                .replace("chu nhat", "cn").replace("cuoi tuan", "t7 cn");
        for (String w : n.split(" ")) if (TIME_WORDS.contains(w)) out.add(w);
        return out;
    }
    static final Map<String, String> TIME_LABEL = Map.ofEntries(Map.entry("sang", "sáng"), Map.entry("chieu", "chiều"), Map.entry("toi", "tối"), Map.entry("dem", "đêm"),
            Map.entry("t2", "thứ 2"), Map.entry("t3", "thứ 3"), Map.entry("t4", "thứ 4"), Map.entry("t5", "thứ 5"), Map.entry("t6", "thứ 6"), Map.entry("t7", "thứ 7"), Map.entry("cn", "chủ nhật"));

    /** Tính lại gợi ý tuần này cho một người (tối đa 5, lấy 3 chưa ẩn để hiện). */
    static List<Map<String, Object>> compute(long uid) {
        Map<String, Object> me = Database.queryOne("SELECT id, school, major, skills_json, free_time FROM users WHERE id = ?", uid);
        if (me == null) return List.of();
        Set<String> mySkills = skillSet(me.get("skillsJson")), myTime = timeSet((String) me.get("freeTime"));
        Set<Long> myGroups = new HashSet<>();
        for (var g : Database.query("SELECT group_id FROM group_members WHERE user_id = ?", uid)) myGroups.add(((Number) g.get("groupId")).longValue());
        List<Map<String, Object>> cands = Database.query("SELECT u.id, u.school, u.major, u.skills_json, u.free_time, (u.last_seen_at > NOW() - INTERVAL '14 days') AS active, " +
                "ARRAY(SELECT gm.group_id FROM group_members gm WHERE gm.user_id = u.id) AS groups FROM users u WHERE u.status = 'ACTIVE' AND u.id <> ? " +
                "AND NOT EXISTS (SELECT 1 FROM user_blocks b WHERE (b.user_id = ? AND b.blocked_id = u.id) OR (b.user_id = u.id AND b.blocked_id = ?)) " +
                "AND NOT EXISTS (SELECT 1 FROM follows f WHERE f.user_id = ? AND f.target_type = 'USER' AND f.target_id = u.id) " +
                "ORDER BY u.last_seen_at DESC NULLS LAST LIMIT 400", uid, uid, uid, uid);
        List<Map<String, Object>> scored = new ArrayList<>();
        for (var c : cands) {
            int score = 0;
            List<String> why = new ArrayList<>();
            Set<String> sk = skillSet(c.get("skillsJson"));
            List<String> shared = new ArrayList<>();
            for (String s : sk) if (mySkills.contains(s)) shared.add(s);
            if (!shared.isEmpty()) { score += 3 * Math.min(3, shared.size()); why.add("Cùng quan tâm " + String.join(", ", originalNames(me.get("skillsJson"), shared))); }
            List<String> extra = new ArrayList<>();
            for (String s : sk) if (!mySkills.contains(s)) extra.add(s);
            if (!mySkills.isEmpty() && !extra.isEmpty() && shared.size() > 0) { score += 1; why.add("Biết thêm " + String.join(", ", originalNames(c.get("skillsJson"), extra.subList(0, Math.min(2, extra.size()))))); }
            if (me.get("school") != null && norm((String) me.get("school")).equals(norm((String) c.get("school"))) && !norm((String) me.get("school")).isEmpty()) { score += 2; why.add("Cùng trường " + c.get("school")); }
            if (me.get("major") != null && !norm((String) me.get("major")).isEmpty() && norm((String) me.get("major")).equals(norm((String) c.get("major")))) { score += 2; why.add("Cùng ngành " + c.get("major")); }
            boolean sameGroup = false;
            if (c.get("groups") instanceof java.sql.Array arr) {
                try { for (Object g : (Object[]) arr.getArray()) if (myGroups.contains(((Number) g).longValue())) sameGroup = true; } catch (Exception ignored) { }
            } else if (c.get("groups") instanceof Object[] arr2) { for (Object g : arr2) if (myGroups.contains(((Number) g).longValue())) sameGroup = true; }
            else if (c.get("groups") instanceof List<?> l) { for (Object g : l) if (myGroups.contains(((Number) g).longValue())) sameGroup = true; }
            if (sameGroup) { score += 2; why.add("Cùng nhóm sinh hoạt"); }
            Set<String> t = timeSet((String) c.get("freeTime"));
            t.retainAll(myTime);
            if (!t.isEmpty()) { score += Math.min(3, t.size()); why.add("Cùng rảnh " + String.join(", ", t.stream().map(x -> TIME_LABEL.getOrDefault(x, x)).toList())); }
            if (Boolean.TRUE.equals(c.get("active"))) score += 1;
            if (score >= 3) { c.put("score", score); c.put("why", why); scored.add(c); }
        }
        scored.sort((a, b) -> ((Integer) b.get("score")) - ((Integer) a.get("score")));
        String wk = NewsletterService.weekKey(ZonedDateTime.now(NotificationService.zone));
        Database.update("DELETE FROM buddy_suggestions WHERE user_id = ? AND week_key = ? AND NOT dismissed", uid, wk);
        int n = 0;
        for (var c : scored) {
            if (n++ >= 5) break;
            Database.update("INSERT INTO buddy_suggestions(user_id, week_key, buddy_id, score, reasons) VALUES (?,?,?,?,?::jsonb) ON CONFLICT DO NOTHING",
                    uid, wk, c.get("id"), c.get("score"), vn.metamindcrew.http.Json.M.valueToTree(c.get("why")).toString());
        }
        return scored;
    }

    static List<String> originalNames(Object json, List<String> normed) {
        List<String> out = new ArrayList<>();
        if (json instanceof JsonNode j) for (JsonNode s : j) if (normed.contains(norm(s.path("name").asText("")))) out.add(s.path("name").asText());
        return out.isEmpty() ? normed : out;
    }

    static Object buddies(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String wk = NewsletterService.weekKey(ZonedDateTime.now(NotificationService.zone));
        if (Database.count("SELECT COUNT(*) FROM buddy_suggestions WHERE user_id = ? AND week_key = ?", u.id(), wk) == 0 || "1".equals(ctx.q("refresh"))) compute(u.id());
        Map<String, Object> me = Database.queryOne("SELECT skills_json, free_time FROM users WHERE id = ?", u.id());
        List<Map<String, Object>> list = Database.query("SELECT b.buddy_id AS id, b.score, b.reasons, u.username, u.full_name, u.school, u.major, " + CommunityService.AVATAR_SQL + " AS avatar " +
                "FROM buddy_suggestions b JOIN users u ON u.id = b.buddy_id WHERE b.user_id = ? AND b.week_key = ? AND NOT b.dismissed AND u.status = 'ACTIVE' ORDER BY b.score DESC LIMIT 3", u.id(), wk);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("buddies", list);
        out.put("week", wk);
        out.put("missing", new ArrayList<String>() {{
            if (skillSet(me.get("skillsJson")).isEmpty()) add("kỹ năng");
            if (me.get("freeTime") == null || ((String) me.get("freeTime")).isBlank()) add("giờ rảnh");
        }});
        out.put("freeTime", me.get("freeTime"));
        return out;
    }

    static Object dismissBuddy(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String wk = NewsletterService.weekKey(ZonedDateTime.now(NotificationService.zone));
        Database.update("UPDATE buddy_suggestions SET dismissed = TRUE WHERE user_id = ? AND week_key = ? AND buddy_id = ?", u.id(), wk, ctx.idParam());
        return Map.of("ok", true);
    }

    /** AI soạn lời chào đầu tiên dựa trên điểm chung (không có AI: mẫu câu). */
    static Object greeting(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String wk = NewsletterService.weekKey(ZonedDateTime.now(NotificationService.zone));
        Map<String, Object> b = Database.queryOne("SELECT b.reasons, u.full_name, u.username FROM buddy_suggestions b JOIN users u ON u.id = b.buddy_id WHERE b.user_id = ? AND b.week_key = ? AND b.buddy_id = ?", u.id(), wk, ctx.idParam());
        if (b == null) throw ApiException.notFound("gợi ý");
        Map<String, Object> me = Database.queryOne("SELECT full_name FROM users WHERE id = ?", u.id());
        String reasons = b.get("reasons") == null ? "" : b.get("reasons").toString();
        String first = String.valueOf(b.get("fullName")).replaceAll(".*\\s", "");
        String text = null;
        if (AiAssist.on("ai_buddy")) {
            try {
                text = AiAssist.text("Viết một tin nhắn làm quen ngắn (2–3 câu, tiếng Việt, thân thiện, xưng mình–bạn, không emoji) giữa hai sinh viên trong cộng đồng Meta-mind-crew. " +
                        "Nhắc một điểm chung cụ thể và rủ cùng học hoặc trao đổi. Chỉ trả về tin nhắn.", "Người gửi: " + me.get("fullName") + ". Người nhận: " + b.get("fullName") + ". Điểm chung: " + reasons, null, "buddy", 200, false);
            } catch (Exception ignored) { }
        }
        if (text == null || text.isBlank())
            text = "Chào " + first + ", mình là " + me.get("fullName") + " bên Meta-mind-crew. Web gợi ý tụi mình có điểm chung (" +
                    reasons.replaceAll("[\\[\\]\"]", "").replace(",", ";") + "). Bạn có muốn cùng học hay trao đổi kinh nghiệm không?";
        return Map.of("text", text.trim(), "username", b.get("username"));
    }

    /** Thứ Hai 9:00: báo mỗi người có gợi ý mới (chạy trong bộ lập lịch 15 phút). */
    public static void weeklyBuddies() {
        ZonedDateTime now = ZonedDateTime.now(NotificationService.zone);
        if (now.getDayOfWeek() != java.time.DayOfWeek.MONDAY || now.getHour() != 9 || now.getMinute() >= 15) return;
        if (!vn.metamindcrew.service.SettingsService.flag("buddy_weekly", true)) return;
        String wk = NewsletterService.weekKey(now);
        for (var r : Database.query("SELECT id FROM users WHERE status = 'ACTIVE' AND last_seen_at > NOW() - INTERVAL '30 days' AND (skills_json IS NOT NULL OR free_time IS NOT NULL) " +
                "AND NOT EXISTS (SELECT 1 FROM buddy_suggestions b WHERE b.user_id = users.id AND b.week_key = ?)", wk)) {
            long id = ((Number) r.get("id")).longValue();
            try {
                int n = Math.min(3, compute(id).size());
                if (n > 0) NotificationService.webOnly(id, "SYSTEM", n + " người bạn nên kết nối tuần này", "Có điểm chung về kỹ năng, trường hoặc giờ rảnh. Xem ở Tài khoản › Tổng quan.", "tai-khoan.html#ban-hoc", null);
            } catch (Exception e) { System.err.println("[BUDDY] " + e.getMessage()); }
        }
    }

    // ---------------- Portfolio công khai ----------------

    static Object savePortfolio(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        JsonNode b = ctx.body();
        String ft = b.path("freeTime").asText("").trim();
        if (ft.length() > 200) throw ApiException.badRequest("Giờ rảnh tối đa 200 ký tự");
        if (b.has("isPublic")) Database.update("UPDATE users SET portfolio_public = ? WHERE id = ?", b.path("isPublic").asBoolean(false), u.id());
        if (b.has("freeTime")) Database.update("UPDATE users SET free_time = ? WHERE id = ?", ft.isEmpty() ? null : ft, u.id());
        Map<String, Object> me = Database.queryOne("SELECT username, portfolio_public, free_time FROM users WHERE id = ?", u.id());
        return Map.of("ok", true, "isPublic", me.get("portfolioPublic"), "freeTime", me.get("freeTime") == null ? "" : me.get("freeTime"), "username", me.get("username"));
    }

    static Object portfolio(Ctx ctx) {
        String username = ctx.pathParams.get("username").toLowerCase(Locale.ROOT).replaceFirst("^@", "");
        Map<String, Object> u = Database.queryOne("SELECT id, portfolio_public, cover_url, bio_long, role, created_at FROM users WHERE username = ? AND status = 'ACTIVE'", username);
        boolean self = u != null && ctx.user != null && ctx.user.id() == ((Number) u.get("id")).longValue();
        if (u == null || (!Boolean.TRUE.equals(u.get("portfolioPublic")) && !self)) throw ApiException.notFound("portfolio (chưa có hoặc chủ nhân chưa bật công khai)");
        long uid = ((Number) u.get("id")).longValue();
        Map<String, Object> d = new LinkedHashMap<>(GrowthController.cvOf(uid, false));
        if (d.get("cv") instanceof ObjectNode cv) { cv.remove("phone"); cv.remove("address"); cv.remove("hide"); }   // portfolio công khai không hiện số điện thoại, địa chỉ
        d.put("coverUrl", u.get("coverUrl"));
        d.put("bioLong", u.get("bioLong"));
        d.put("badge", CommunityService.roleLabel(u.get("role")));
        d.put("badges", CommunityService.badges(uid));
        d.put("memberSince", u.get("createdAt"));
        d.put("isPublic", Boolean.TRUE.equals(u.get("portfolioPublic")));
        d.put("isMe", self);
        d.put("plans", Database.query("SELECT goal, weeks, finished_at FROM plans WHERE user_id = ? AND status = 'DONE' ORDER BY finished_at DESC LIMIT 6", uid));
        d.put("paths", Database.query("SELECT p.id, p.title FROM learning_paths p WHERE p.is_published AND EXISTS (SELECT 1 FROM learning_path_steps s WHERE s.path_id = p.id) " +
                "AND NOT EXISTS (SELECT 1 FROM learning_path_steps s WHERE s.path_id = p.id AND NOT EXISTS (SELECT 1 FROM learning_path_progress pr WHERE pr.step_id = s.id AND pr.user_id = ?))", uid));
        d.put("posts", Database.query("SELECT id, tag, title, created_at FROM community_posts WHERE author_id = ? AND status = 'PUBLISHED' ORDER BY id DESC LIMIT 5", uid));
        return d;
    }
}
