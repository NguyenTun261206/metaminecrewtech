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
import vn.metamindcrew.service.AiAssist;
import vn.metamindcrew.service.AiService;
import vn.metamindcrew.service.AssistantService;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.NotificationService;
import vn.metamindcrew.service.PlannerService;
import vn.metamindcrew.service.SettingsService;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** AI Planner: kế hoạch học theo tuần (thành viên), chia việc nhóm và theo dõi (Leader), mục tiêu chưa có lộ trình (Admin). */
public final class PlannerController {
    private PlannerController() {}

    static final RateLimiter GEN_LIMIT = new RateLimiter(8, 24 * 3600_000L);
    static final RateLimiter STUCK_LIMIT = new RateLimiter(20, 3600_000L);
    static final RateLimiter SPLIT_LIMIT = new RateLimiter(20, 3600_000L);
    static final RateLimiter CMD_LIMIT = new RateLimiter(40, 3600_000L);
    static final RateLimiter TICK_LIMIT = new RateLimiter(60, 600_000L);
    static final Set<String> SLOT_OK = Set.of("T2", "T3", "T4", "T5", "T6", "T7", "CN");

    public static void register(Router r) {
        r.get("/api/planner", PlannerController::mine);
        r.get("/api/planner/history", PlannerController::history);
        r.post("/api/planner/generate", PlannerController::generate);
        r.post("/api/planner/{id}/start", PlannerController::start);
        r.put("/api/planner/{id}", PlannerController::update);
        r.delete("/api/planner/{id}", PlannerController::archive);
        r.post("/api/planner/items", PlannerController::addItem);
        r.post("/api/planner/items/{id}/done", PlannerController::done);
        r.post("/api/planner/items/{id}/skip", PlannerController::skip);
        r.delete("/api/planner/items/{id}", PlannerController::deleteItem);
        r.post("/api/planner/items/{id}/stuck", PlannerController::stuck);
        r.post("/api/planner/items/{id}/book", PlannerController::bookOne);
        r.post("/api/planner/items/{id}/quiz", ctx -> vn.metamindcrew.service.PlannerSmart.createQuiz(ctx.idParam(), ctx.requireUser()));
        r.post("/api/planner/quizzes/{id}/submit", ctx -> vn.metamindcrew.service.PlannerSmart.submitQuiz(ctx.idParam(), ctx.body().get("answers"), ctx.requireUser()));
        r.post("/api/planner/book-all", PlannerController::bookAll);
        r.post("/api/planner/busy", PlannerController::busy);
        r.post("/api/planner/replan", PlannerController::replanNow);
        r.post("/api/planner/review", PlannerController::reviewNow);
        r.get("/api/planner/templates", ctx -> { ctx.requireUser(); return Map.of("templates", Database.query("SELECT id, title, goal, description, level, weeks, hours_per_week, uses, jsonb_array_length(items) AS items FROM plan_templates WHERE is_published ORDER BY uses DESC, id DESC LIMIT 30")); });
        r.post("/api/planner/templates/{id}/use", PlannerController::useTemplate);
        r.post("/api/planner/{id}/invite", PlannerController::invite);
        r.post("/api/planner/invites/{id}/accept", ctx -> { AuthUser u = ctx.requireUser(); long pid = vn.metamindcrew.service.PlannerAuto.acceptInvite(u.id(), ctx.idParam()); return full(Database.queryOne("SELECT * FROM plans WHERE id = ?", pid), u.id()); });
        r.post("/api/planner/invites/{id}/decline", ctx -> { vn.metamindcrew.service.PlannerAuto.declineInvite(ctx.requireUser().id(), ctx.idParam()); return Map.of("ok", true); });
        r.post("/api/planner/{id}/leave-pair", ctx -> { vn.metamindcrew.service.PlannerAuto.leavePair(ctx.requireUser().id(), ctx.idParam()); return Map.of("ok", true); });
        r.post("/api/planner/command", ctx -> { AuthUser u = ctx.requireUser(); CMD_LIMIT.check("cmd:" + u.id(), "Bạn gõ lệnh nhanh quá, thử lại sau"); return vn.metamindcrew.service.PlannerAuto.command(u.id(), ctx.maxLen("text", "Câu lệnh", 300)); });
        r.post("/api/public/planner/tick", ctx -> { TICK_LIMIT.check("tick:" + ctx.clientIp(), "Thử lại sau ít phút"); return vn.metamindcrew.service.PlannerAuto.tickFromEmail(ctx.str("t")); });
        r.post("/api/admin/planner/run-jobs", ctx -> { ctx.requirePermission("CONFIG"); AuditService.action(ctx, "PLAN_RUN_JOBS", "PLAN", null, null, "Chạy ngay việc tự động của AI Planner"); return vn.metamindcrew.service.PlannerAuto.runAll(); });
        r.get("/api/admin/planner/stats", ctx -> { ctx.requirePermission("PLANNER_LEAD"); return vn.metamindcrew.service.PlannerAuto.stats(); });
        r.get("/api/admin/planner/templates", ctx -> { ctx.requirePermission("PATH_MANAGE"); return Map.of("templates", Database.query("SELECT t.*, u.full_name AS author FROM plan_templates t LEFT JOIN users u ON u.id = t.created_by ORDER BY t.is_published, t.id DESC LIMIT 100"),
                "donePlans", Database.query("SELECT p.id, p.goal, p.weeks, p.finished_at FROM plans p WHERE p.status = 'DONE' ORDER BY p.finished_at DESC LIMIT 30")); });
        r.post("/api/admin/planner/templates/generate", PlannerController::templateGenerate);
        r.post("/api/admin/planner/templates/from-plan/{id}", ctx -> { AuthUser u = ctx.requirePermission("PATH_MANAGE"); long id = vn.metamindcrew.service.PlannerAuto.templateFromPlan(ctx.idParam(), u.id(), true); ctx.status = 201; return Map.of("ok", true, "id", id); });
        r.put("/api/admin/planner/templates/{id}", PlannerController::templateUpdate);
        r.delete("/api/admin/planner/templates/{id}", ctx -> { ctx.requirePermission("PATH_MANAGE"); Database.update("DELETE FROM plan_templates WHERE id = ?", ctx.idParam()); return Map.of("ok", true); });
        r.get("/api/admin/planner/progress", PlannerController::progress);
        r.get("/api/admin/planner/groups", ctx -> Map.of("groups", leaderGroups(ctx.requirePermission("PLANNER_LEAD"))));
        r.post("/api/admin/planner/group-split", PlannerController::groupSplit);
        r.post("/api/admin/planner/group-apply", PlannerController::groupApply);
        r.get("/api/admin/planner/gaps", PlannerController::gaps);
        r.post("/api/admin/planner/gaps/draft", PlannerController::gapDraft);
    }

    static Map<String, Object> ownPlan(long id, long uid) {
        Map<String, Object> p = Database.queryOne("SELECT * FROM plans WHERE id = ? AND user_id = ?", id, uid);
        if (p == null) throw ApiException.notFound("kế hoạch");
        return p;
    }

    static Map<String, Object> full(Map<String, Object> p, long uid) {
        long pid = ((Number) p.get("id")).longValue();
        Map<String, Object> out = new LinkedHashMap<>(p);
        List<Map<String, Object>> items = Database.query("SELECT id, week, phase, sort_order, kind, ref_id, title, detail, hours, slot, due_date, status, stuck_at, booked, auto_done FROM plan_items WHERE plan_id = ? ORDER BY week, sort_order, id", pid);
        for (var it : items) {
            it.put("kindLabel", PlannerService.KIND.getOrDefault((String) it.get("kind"), (String) it.get("kind")));
            it.put("link", link(it));
            it.put("action", action(it, uid));
        }
        out.put("items", items);
        out.put("stats", PlannerService.stats(p));
        out.put("reviews", Database.query("SELECT week, text, created_at FROM plan_reviews WHERE plan_id = ? ORDER BY week DESC LIMIT 4", pid));
        out.put("aiAvailable", AiService.available() && AiAssist.on("ai_planner"));
        out.put("partner", vn.metamindcrew.service.PlannerAuto.partnerInfo(p));
        out.put("pendingInvite", Database.queryOne("SELECT i.id, u.full_name AS to_name FROM plan_invites i JOIN users u ON u.id = i.to_user_id WHERE i.from_plan_id = ? AND i.status = 'PENDING' LIMIT 1", pid));
        return out;
    }

    static String link(Map<String, Object> it) {
        Object ref = it.get("refId");
        return switch ((String) it.get("kind")) {
            case "PATH_STEP" -> ref == null ? "lo-trinh.html" : "lo-trinh.html?step=" + ref;
            case "COURSE" -> "khoa-hoc.html?id=" + ref;
            case "CHALLENGE" -> "thu-thach.html?id=" + ref;
            case "DOC" -> "thu-vien.html?id=" + ref;
            case "EVENT" -> "su-kien.html#su-kien-" + ref;
            case "MENTOR" -> "mentor.html?mentor=" + ref;
            case "PROJECT" -> "du-an-chi-tiet.html?id=" + ref;
            case "JOB" -> "viec-lam.html?id=" + ref;
            case "BUDDY" -> "tai-khoan.html#ban-hoc";
            case "FIND" -> "cong-dong.html";
            default -> null;
        };
    }

    /** Nút làm ngay cho việc cần đặt chỗ; null nếu đã đặt hoặc không cần. */
    static Map<String, Object> action(Map<String, Object> it, long uid) {
        if (!"TODO".equals(it.get("status")) || it.get("refId") == null) return null;
        long ref = ((Number) it.get("refId")).longValue();
        String kind = (String) it.get("kind");
        boolean booked = Boolean.TRUE.equals(it.get("booked"));
        switch (kind) {
            case "EVENT" -> {
                booked = booked || Database.count("SELECT COUNT(*) FROM event_registrations WHERE event_id = ? AND user_id = ?", ref, uid) > 0;
                return booked ? Map.of("label", "Đã đăng ký", "done", true) : Map.of("label", "Đăng ký", "type", "book");
            }
            case "PROJECT" -> {
                booked = booked || Database.count("SELECT COUNT(*) FROM project_join_requests WHERE project_id = ? AND user_id = ?", ref, uid) > 0
                        || Database.count("SELECT COUNT(*) FROM project_members pm JOIN users u ON u.id = ? WHERE pm.project_id = ? AND lower(pm.member_name) = lower(u.full_name)", uid, ref) > 0;
                return booked ? Map.of("label", "Đã gửi đơn", "done", true) : Map.of("label", "Xin tham gia", "type", "book");
            }
            case "MENTOR" -> { return Map.of("label", "Đặt lịch", "type", "link", "href", "mentor.html?mentor=" + ref); }
            case "BUDDY" -> { return booked ? Map.of("label", "Đã làm quen", "done", true) : Map.of("label", "Làm quen", "type", "book"); }
            case "JOB" -> { return Map.of("label", "Xem tin", "type", "link", "href", "viec-lam.html?id=" + ref); }
            default -> { return null; }
        }
    }

    static Object mine(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> active = Database.queryOne("SELECT * FROM plans WHERE user_id = ? AND status = 'ACTIVE' ORDER BY id DESC LIMIT 1", u.id());
        Map<String, Object> draft = Database.queryOne("SELECT * FROM plans WHERE user_id = ? AND status = 'DRAFT' ORDER BY id DESC LIMIT 1", u.id());
        out.put("active", active == null ? null : full(active, u.id()));
        out.put("draft", draft == null ? null : full(draft, u.id()));
        out.put("enabled", SettingsService.flag("planner_enabled", true));
        out.put("aiAvailable", AiService.available() && AiAssist.on("ai_planner"));
        out.put("generatesLeft", GEN_LIMIT.remaining("plan:" + u.id()));
        out.put("done", Database.count("SELECT COUNT(*) FROM plans WHERE user_id = ? AND status = 'DONE'", u.id()));
        out.put("invites", Database.query("SELECT i.id, i.created_at, p.goal, p.weeks, u.full_name AS from_name, u.username AS from_username FROM plan_invites i JOIN plans p ON p.id = i.from_plan_id JOIN users u ON u.id = p.user_id " +
                "WHERE i.to_user_id = ? AND i.status = 'PENDING' AND p.status = 'ACTIVE' ORDER BY i.id DESC", u.id()));
        out.put("templates", Database.count("SELECT COUNT(*) FROM plan_templates WHERE is_published"));
        return out;
    }

    static Object history(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of("plans", Database.query("SELECT p.id, p.goal, p.status, p.weeks, p.created_at, p.finished_at, " +
                "(SELECT COUNT(*) FROM plan_items i WHERE i.plan_id = p.id AND i.status = 'DONE') AS done_items, (SELECT COUNT(*) FROM plan_items i WHERE i.plan_id = p.id AND i.status <> 'SKIPPED') AS items " +
                "FROM plans p WHERE p.user_id = ? AND p.status IN ('DONE','ARCHIVED') ORDER BY p.id DESC LIMIT 20", u.id()));
    }

    static Object generate(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        if (!SettingsService.flag("planner_enabled", true)) throw ApiException.conflict("AI Planner đang tạm tắt");
        String goal = ctx.maxLen("goal", "Mục tiêu", 300);
        if (goal == null || goal.trim().length() < 5) throw ApiException.badRequest("Hãy viết mục tiêu cụ thể hơn (ít nhất 5 ký tự)");
        String level = ctx.maxLen("level", "Trình độ", 120);
        List<String> slots = new ArrayList<>();
        for (JsonNode s : ctx.body().path("slots")) {
            String v = s.asText("");
            String[] p = v.split("_");
            if (p.length == 2 && SLOT_OK.contains(p[0]) && PlannerService.PART.containsKey(p[1]) && !slots.contains(v)) slots.add(v);
        }
        if (slots.isEmpty()) throw ApiException.badRequest("Chọn ít nhất một buổi rảnh trong tuần");
        Integer hpw = ctx.body().hasNonNull("hoursPerWeek") ? ctx.body().path("hoursPerWeek").asInt() : null;
        if (hpw != null && (hpw < 1 || hpw > 60)) throw ApiException.badRequest("Số giờ mỗi tuần từ 1 đến 60");
        LocalDate deadline = null;
        String d = ctx.str("deadline");
        if (d != null && !d.isBlank()) {
            try { deadline = LocalDate.parse(d); } catch (Exception e) { throw ApiException.badRequest("Hạn chót không hợp lệ"); }
            LocalDate today = LocalDate.now(NotificationService.zone);
            if (deadline.isBefore(today.plusDays(7))) throw ApiException.badRequest("Hạn chót cần cách hôm nay ít nhất 1 tuần");
            if (deadline.isAfter(today.plusWeeks(26))) throw ApiException.badRequest("Kế hoạch tối đa 26 tuần (khoảng 6 tháng)");
        }
        String style = ctx.str("style");
        if (style != null && !Set.of("PROJECT", "VIDEO", "READ").contains(style)) style = null;
        GEN_LIMIT.check("plan:" + u.id(), "Bạn đã lập kế hoạch nhiều lần hôm nay, thử lại vào ngày mai");
        long pid = PlannerService.generate(u.id(), new PlannerService.Input(goal.trim(), level, slots, hpw, deadline, style));
        AuditService.action(ctx, "PLAN_GENERATE", "PLAN", pid, null, "Lập kế hoạch: " + goal);
        ctx.status = 201;
        return full(Database.queryOne("SELECT * FROM plans WHERE id = ?", pid), u.id());
    }

    static Object start(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> p = ownPlan(ctx.idParam(), u.id());
        if (!"DRAFT".equals(p.get("status"))) throw ApiException.conflict("Kế hoạch này đã bắt đầu rồi");
        Database.tx(() -> {
            Database.update("UPDATE plans SET status = 'ARCHIVED' WHERE user_id = ? AND status = 'ACTIVE'", u.id());
            Database.update("UPDATE plans SET status = 'ACTIVE', started_at = NOW() WHERE id = ?", p.get("id"));
            // tick sẵn các bước lộ trình đã học trước đó
            Database.update("UPDATE plan_items i SET status = 'DONE', done_at = NOW() WHERE i.plan_id = ? AND i.kind = 'PATH_STEP' AND EXISTS (SELECT 1 FROM learning_path_progress pr WHERE pr.user_id = ? AND pr.step_id = i.ref_id)", p.get("id"), u.id());
            return null;
        });
        return full(Database.queryOne("SELECT * FROM plans WHERE id = ?", p.get("id")), u.id());
    }

    static Object update(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> p = ownPlan(ctx.idParam(), u.id());
        if (ctx.body().has("shareWithLeader")) Database.update("UPDATE plans SET share_with_leader = ? WHERE id = ?", ctx.body().path("shareWithLeader").asBoolean(), p.get("id"));
        if (ctx.body().has("shareWithMentor")) Database.update("UPDATE plans SET share_with_mentor = ? WHERE id = ?", ctx.body().path("shareWithMentor").asBoolean(), p.get("id"));
        if (ctx.body().has("weeklyEmail")) Database.update("UPDATE plans SET weekly_email = ? WHERE id = ?", ctx.body().path("weeklyEmail").asBoolean(), p.get("id"));
        if (ctx.body().has("autopilot")) Database.update("UPDATE plans SET autopilot = ? WHERE id = ?", ctx.body().path("autopilot").asBoolean(), p.get("id"));
        return Map.of("ok", true);
    }

    static Object archive(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> p = ownPlan(ctx.idParam(), u.id());
        if ("DRAFT".equals(p.get("status"))) Database.update("DELETE FROM plans WHERE id = ?", p.get("id"));
        else Database.update("UPDATE plans SET status = 'ARCHIVED' WHERE id = ?", p.get("id"));
        return Map.of("ok", true);
    }

    static Map<String, Object> ownItem(long id, long uid) {
        Map<String, Object> it = Database.queryOne("SELECT i.*, p.status AS plan_status, p.goal FROM plan_items i JOIN plans p ON p.id = i.plan_id WHERE i.id = ? AND p.user_id = ?", id, uid);
        if (it == null) throw ApiException.notFound("việc");
        return it;
    }

    static Object addItem(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long pid = ctx.body().path("planId").asLong();
        Map<String, Object> p = ownPlan(pid, u.id());
        if (!Set.of("DRAFT", "ACTIVE").contains((String) p.get("status"))) throw ApiException.conflict("Kế hoạch đã kết thúc");
        String title = ctx.maxLen("title", "Tên việc", 250);
        if (title == null || title.isBlank()) throw ApiException.badRequest("Nhập tên việc");
        int week = Math.max(1, Math.min(((Number) p.get("weeks")).intValue(), ctx.body().path("week").asInt(PlannerService.currentWeek(p))));
        double hours = Math.max(0.5, Math.min(12, ctx.body().path("hours").asDouble(1)));
        LocalDate start = LocalDate.parse(String.valueOf(p.get("startDate")).substring(0, 10));
        long id = Database.insert("INSERT INTO plan_items(plan_id, week, phase, sort_order, kind, title, hours, due_date) VALUES (?,?,(SELECT phase FROM plan_items WHERE plan_id = ? AND week = ? LIMIT 1),1000,'SELF',?,?,?)",
                pid, week, pid, week, title.trim(), hours, start.plusWeeks(week - 1).plusDays(6));
        ctx.status = 201;
        return Map.of("ok", true, "id", id);
    }

    static Object done(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> it = ownItem(ctx.idParam(), u.id());
        if (!"ACTIVE".equals(it.get("planStatus")) && !"DONE".equals(it.get("planStatus"))) throw ApiException.conflict("Bấm \"Bắt đầu kế hoạch\" trước khi đánh dấu việc");
        boolean d = ctx.body().path("done").asBoolean(true);
        PlannerService.setDone(((Number) it.get("id")).longValue(), u.id(), d);
        Map<String, Object> p = Database.queryOne("SELECT * FROM plans WHERE id = ?", it.get("planId"));
        return Map.of("ok", true, "stats", PlannerService.stats(p), "finished", "DONE".equals(p.get("status")));
    }

    static Object skip(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> it = ownItem(ctx.idParam(), u.id());
        boolean s = ctx.body().path("skip").asBoolean(true);
        Database.update("UPDATE plan_items SET status = ? WHERE id = ?", s ? "SKIPPED" : "TODO", it.get("id"));
        return Map.of("ok", true);
    }

    static Object deleteItem(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> it = ownItem(ctx.idParam(), u.id());
        Database.update("DELETE FROM plan_items WHERE id = ?", it.get("id"));
        return Map.of("ok", true);
    }

    /** "Bị kẹt": trợ lý gợi ý cách gỡ, kèm mentor đúng kỹ năng và nút đăng câu hỏi lên Cộng đồng. */
    static Object stuck(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> it = ownItem(ctx.idParam(), u.id());
        STUCK_LIMIT.check("stuck:" + u.id(), "Bạn hỏi nhiều quá, thử lại sau ít phút");
        String note = ctx.maxLen("note", "Mô tả", 600);
        Database.update("UPDATE plan_items SET stuck_at = NOW() WHERE id = ?", it.get("id"));
        String q = "Mình đang kẹt ở việc \"" + it.get("title") + "\" trong kế hoạch \"" + it.get("goal") + "\"" + (note == null || note.isBlank() ? "" : ": " + note) + ". Gợi ý cách gỡ ngắn gọn và tài liệu/trang trên web giúp được.";
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            var a = AssistantService.ask(q, null, u, false, "ke-hoach");
            out.put("answer", a.path("answer").asText(""));
            out.put("sources", a.path("sources"));
        } catch (Exception e) { out.put("answer", "Trợ lý đang bận. Bạn thử đăng câu hỏi lên Cộng đồng hoặc đặt lịch mentor bên dưới."); }
        List<String> toks = PlannerService.tokens(it.get("title") + " " + it.get("goal"));
        List<Map<String, Object>> mentors = new ArrayList<>();
        for (var m : Database.query("SELECT m.user_id, u.full_name, m.skills FROM mentors m JOIN users u ON u.id = m.user_id WHERE m.active AND u.status = 'ACTIVE' AND m.user_id <> ? ORDER BY m.created_at DESC LIMIT 30", u.id())) {
            String sk = String.valueOf(m.get("skills")).toLowerCase();
            String nk = java.text.Normalizer.normalize(sk.replace('đ', 'd'), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
            if (toks.stream().anyMatch(nk::contains)) mentors.add(Map.of("id", m.get("userId"), "name", m.get("fullName"), "skills", m.get("skills"), "href", "mentor.html?mentor=" + m.get("userId")));
            if (mentors.size() >= 3) break;
        }
        out.put("mentors", mentors);
        out.put("postDraft", Map.of("title", "Kẹt ở: " + it.get("title"), "body", "Mình đang làm \"" + it.get("title") + "\" (mục tiêu: " + it.get("goal") + ")." + (note == null || note.isBlank() ? "" : "\n\n" + note) + "\n\nMọi người gợi ý giúp mình với!"));
        return out;
    }

    static Object bookOne(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> it = ownItem(ctx.idParam(), u.id());
        return book(it, u, ctx.str("message"));
    }

    /** Đặt chỗ cho một việc: đăng ký sự kiện, xin tham gia dự án, gửi lời làm quen bạn học. */
    static Map<String, Object> book(Map<String, Object> it, AuthUser u, String message) {
        if (it.get("refId") == null) throw ApiException.badRequest("Việc này không cần đặt chỗ");
        long ref = ((Number) it.get("refId")).longValue();
        String kind = (String) it.get("kind");
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("itemId", it.get("id"));
        res.put("title", it.get("title"));
        try {
            switch (kind) {
                case "EVENT" -> {
                    Map<String, Object> e = Database.queryOne("SELECT title, event_date, is_open, capacity, form_fields FROM events WHERE id = ?", ref);
                    if (e == null) throw ApiException.notFound("sự kiện");
                    if (Database.count("SELECT COUNT(*) FROM event_registrations WHERE event_id = ? AND user_id = ?", ref, u.id()) > 0) { res.put("message", "Bạn đã đăng ký sự kiện này"); break; }
                    JsonNode ff = (JsonNode) e.get("formFields");
                    boolean needForm = false;
                    if (ff != null && ff.isArray()) for (JsonNode f : ff) if (f.path("required").asBoolean()) needForm = true;
                    if (needForm) { res.put("needManual", true); res.put("href", "su-kien.html#su-kien-" + ref); res.put("message", "Sự kiện cần điền biểu mẫu, mở trang sự kiện để đăng ký"); break; }
                    if (!Boolean.TRUE.equals(e.get("isOpen"))) throw ApiException.conflict("Sự kiện đã đóng đăng ký");
                    if (LocalDate.parse(String.valueOf(e.get("eventDate")).substring(0, 10)).isBefore(LocalDate.now(NotificationService.zone))) throw ApiException.conflict("Sự kiện đã diễn ra");
                    Object cap = e.get("capacity");
                    if (cap != null && Database.count("SELECT COUNT(*) FROM event_registrations WHERE event_id = ?", ref) >= ((Number) cap).longValue()) throw ApiException.conflict("Sự kiện đã đủ người");
                    Map<String, Object> me = Database.queryOne("SELECT full_name, email, school FROM users WHERE id = ?", u.id());
                    long rid = Database.insert("INSERT INTO event_registrations(event_id, user_id, full_name, email, school, note) VALUES (?,?,?,?,?,?)", ref, u.id(), me.get("fullName"), me.get("email"), me.get("school"), "Đăng ký từ AI Planner");
                    GrowthController.ensureTicket(rid);
                    res.put("message", "Đã đăng ký \"" + e.get("title") + "\". Vé QR ở Tài khoản › Sự kiện");
                }
                case "PROJECT" -> {
                    Map<String, Object> p = Database.queryOne("SELECT title, recruiting, is_published, leader_user_id FROM projects WHERE id = ?", ref);
                    if (p == null || !Boolean.TRUE.equals(p.get("isPublished"))) throw ApiException.notFound("dự án");
                    if (!Boolean.TRUE.equals(p.get("recruiting"))) throw ApiException.conflict("Dự án hiện không nhận thêm người");
                    if (Database.count("SELECT COUNT(*) FROM project_join_requests WHERE project_id = ? AND user_id = ?", ref, u.id()) > 0) { res.put("message", "Bạn đã gửi đơn cho dự án này"); break; }
                    Map<String, Object> me = Database.queryOne("SELECT full_name, email FROM users WHERE id = ?", u.id());
                    String msg = message != null && !message.isBlank() ? message : "Mình muốn tham gia để thực hành cho mục tiêu: " + it.get("goal") + " (gửi từ AI Planner).";
                    Database.insert("INSERT INTO project_join_requests(project_id, user_id, full_name, email, message) VALUES (?,?,?,?,?)", ref, u.id(), me.get("fullName"), me.get("email"), PlannerService_cut(msg, 1000));
                    List<Long> to = new ArrayList<>(NotificationService.admins());
                    if (p.get("leaderUserId") != null) to.add(((Number) p.get("leaderUserId")).longValue());
                    NotificationService.notifyMany(to, "JOIN_REQUEST", u.fullName() + " muốn tham gia dự án " + p.get("title"), msg, "admin/du-an.html", u.id());
                    res.put("message", "Đã gửi đơn xin tham gia \"" + p.get("title") + "\"");
                }
                case "BUDDY" -> {
                    Map<String, Object> b = Database.queryOne("SELECT id, full_name FROM users WHERE id = ? AND status = 'ACTIVE'", ref);
                    if (b == null) throw ApiException.notFound("thành viên");
                    String text = "Chào " + b.get("fullName") + ", mình đang theo kế hoạch \"" + it.get("goal") + "\" trên Meta-mind-crew. Thấy bạn cùng hướng, mình học chung nhé?";
                    NotificationService.notify(ref, "MENTION", u.fullName() + " rủ bạn học cùng", text, "tai-khoan.html#ban-hoc", u.id());
                    res.put("message", "Đã gửi lời rủ học cùng tới " + b.get("fullName"));
                }
                case "MENTOR" -> { res.put("needManual", true); res.put("href", "mentor.html?mentor=" + ref); res.put("message", "Chọn giờ hẹn với mentor ở trang Mentor"); }
                default -> throw ApiException.badRequest("Việc này không cần đặt chỗ");
            }
            if (!Boolean.TRUE.equals(res.get("needManual"))) Database.update("UPDATE plan_items SET booked = TRUE WHERE id = ?", it.get("id"));
            res.put("ok", !Boolean.TRUE.equals(res.get("needManual")));
        } catch (ApiException e) {
            res.put("ok", false);
            res.put("message", e.getMessage());
        }
        return res;
    }

    /** Cho chế độ tự lái (gọi từ bộ lập lịch). */
    public static Map<String, Object> bookFor(Map<String, Object> it, AuthUser u) { return book(it, u, null); }

    static List<String> readSlots(Ctx ctx) {
        List<String> slots = new ArrayList<>();
        for (JsonNode s : ctx.body().path("slots")) {
            String v = s.asText("");
            String[] p = v.split("_");
            if (p.length == 2 && SLOT_OK.contains(p[0]) && PlannerService.PART.containsKey(p[1]) && !slots.contains(v)) slots.add(v);
        }
        return slots;
    }

    static Object useTemplate(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        GEN_LIMIT.check("plan:" + u.id(), "Bạn đã lập kế hoạch nhiều lần hôm nay, thử lại vào ngày mai");
        long pid = vn.metamindcrew.service.PlannerAuto.useTemplate(u.id(), ctx.idParam(), readSlots(ctx));
        ctx.status = 201;
        return full(Database.queryOne("SELECT * FROM plans WHERE id = ?", pid), u.id());
    }

    static Object invite(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String un = ctx.str("username");
        Long to = ctx.body().hasNonNull("userId") ? ctx.body().path("userId").asLong() : null;
        if (to == null && un != null) { var r = Database.queryOne("SELECT id FROM users WHERE lower(username) = lower(?) AND status = 'ACTIVE'", un.trim().replaceFirst("^@", "")); if (r != null) to = ((Number) r.get("id")).longValue(); }
        if (to == null) throw ApiException.notFound("thành viên");
        vn.metamindcrew.service.PlannerAuto.invite(u.id(), ctx.idParam(), to);
        return Map.of("ok", true);
    }

    /** Admin: AI lập mẫu từ một mục tiêu (dùng tài nguyên có thật), lưu chưa đăng. */
    static Object templateGenerate(Ctx ctx) {
        AuthUser u = ctx.requirePermission("PATH_MANAGE");
        String goal = ctx.maxLen("goal", "Mục tiêu", 300);
        if (goal == null || goal.trim().length() < 5) throw ApiException.badRequest("Nhập mục tiêu của mẫu");
        int weeks = Math.max(2, Math.min(26, ctx.body().path("weeks").asInt(8)));
        int hpw = Math.max(1, Math.min(40, ctx.body().path("hoursPerWeek").asInt(6)));
        SPLIT_LIMIT.check("tpl:" + u.id(), "Thử lại sau ít phút");
        LocalDate deadline = LocalDate.now(NotificationService.zone).with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)).plusWeeks(weeks).minusDays(1);
        // Lập nháp cho chính Admin rồi chuyển thành mẫu, xóa nháp (giữ nguyên nháp cũ của Admin nếu có)
        Map<String, Object> old = Database.queryOne("SELECT id FROM plans WHERE user_id = ? AND status = 'DRAFT'", u.id());
        if (old != null) Database.update("UPDATE plans SET status = 'ARCHIVED' WHERE id = ?", old.get("id"));
        long pid = vn.metamindcrew.service.PlannerService.generate(u.id(), new vn.metamindcrew.service.PlannerService.Input(goal.trim(), ctx.str("level"), List.of("T3_TOI", "T5_TOI", "CN_SANG"), hpw, deadline, null));
        long tid = vn.metamindcrew.service.PlannerAuto.templateFromPlan(pid, u.id(), true);
        Database.update("DELETE FROM plans WHERE id = ?", pid);
        if (old != null) Database.update("UPDATE plans SET status = 'DRAFT' WHERE id = ?", old.get("id"));
        ctx.status = 201;
        return Map.of("ok", true, "id", tid);
    }

    static Object templateUpdate(Ctx ctx) {
        ctx.requirePermission("PATH_MANAGE");
        long id = ctx.idParam();
        if (Database.count("SELECT COUNT(*) FROM plan_templates WHERE id = ?", id) == 0) throw ApiException.notFound("mẫu kế hoạch");
        String title = ctx.maxLen("title", "Tên mẫu", 200), desc = ctx.maxLen("description", "Mô tả", 1000);
        if (title != null && !title.isBlank()) Database.update("UPDATE plan_templates SET title = ? WHERE id = ?", title.trim(), id);
        if (desc != null) Database.update("UPDATE plan_templates SET description = ? WHERE id = ?", desc.trim(), id);
        if (ctx.body().has("isPublished")) Database.update("UPDATE plan_templates SET is_published = ? WHERE id = ?", ctx.body().path("isPublished").asBoolean(), id);
        AuditService.action(ctx, "PLAN_TEMPLATE_UPDATE", "PLAN_TEMPLATE", id, null, "Sửa mẫu kế hoạch");
        return Map.of("ok", true);
    }

    static String PlannerService_cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n); }

    static Object bookAll(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long pid = ctx.body().path("planId").asLong();
        Map<String, Object> p = ownPlan(pid, u.id());
        if (!Set.of("DRAFT", "ACTIVE").contains((String) p.get("status"))) throw ApiException.conflict("Kế hoạch đã kết thúc");
        List<Map<String, Object>> results = new ArrayList<>();
        for (var it : Database.query("SELECT i.*, p.goal FROM plan_items i JOIN plans p ON p.id = i.plan_id WHERE i.plan_id = ? AND i.status = 'TODO' AND NOT i.booked AND i.ref_id IS NOT NULL AND i.kind IN ('EVENT','PROJECT','BUDDY','MENTOR') ORDER BY i.week, i.sort_order", pid)) {
            if (action(it, u.id()) instanceof Map<String, Object> a && Boolean.TRUE.equals(a.get("done"))) continue;
            results.add(book(it, u, null));
        }
        long ok = results.stream().filter(r -> Boolean.TRUE.equals(r.get("ok"))).count();
        if (!results.isEmpty()) AuditService.action(ctx, "PLAN_BOOK_ALL", "PLAN", pid, null, "Đặt tất cả từ kế hoạch: " + ok + "/" + results.size());
        return Map.of("results", results, "ok", ok, "total", results.size());
    }

    static Map<String, Object> activePlan(long uid) {
        Map<String, Object> p = Database.queryOne("SELECT * FROM plans WHERE user_id = ? AND status = 'ACTIVE' ORDER BY id DESC LIMIT 1", uid);
        if (p == null) throw ApiException.notFound("kế hoạch đang chạy");
        return p;
    }

    static Object busy(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> p = activePlan(u.id());
        int week = ctx.body().path("week").asInt(PlannerService.currentWeek(p));
        int n = PlannerService.replan(((Number) p.get("id")).longValue(), week);
        return Map.of("ok", true, "moved", n, "note", n == 0 ? "Tuần " + week + " không còn việc nào cần dời" : String.valueOf(Database.queryOne("SELECT replan_note FROM plans WHERE id = ?", p.get("id")).get("replanNote")));
    }

    static Object replanNow(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> p = activePlan(u.id());
        int n = PlannerService.replan(((Number) p.get("id")).longValue(), null);
        return Map.of("ok", true, "moved", n);
    }

    static Object reviewNow(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> p = activePlan(u.id());
        int week = Math.max(1, PlannerService.currentWeek(p));
        String t = PlannerService.review(p, week);
        Database.update("INSERT INTO plan_reviews(plan_id, week, text) VALUES (?,?,?) ON CONFLICT (plan_id, week) DO UPDATE SET text = EXCLUDED.text, created_at = NOW()", p.get("id"), week, t);
        return Map.of("week", week, "text", t);
    }

    // ---------------- Leader & Admin ----------------

    static Object progress(Ctx ctx) {
        AuthUser u = ctx.requirePermission("PLANNER_LEAD");
        String scope = u.isAdmin() ? "TRUE" : "EXISTS (SELECT 1 FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = p.user_id AND g.leader_id = ?)";
        List<Object> a = new ArrayList<>();
        if (!u.isAdmin()) a.add(u.id());
        List<Map<String, Object>> out = new ArrayList<>();
        for (var p : Database.query("SELECT p.*, us.full_name, us.username, us.avatar_url, (SELECT string_agg(g.name, ', ') FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = p.user_id) AS groups " +
                "FROM plans p JOIN users us ON us.id = p.user_id WHERE p.status = 'ACTIVE' AND p.share_with_leader AND " + scope + " ORDER BY us.full_name LIMIT 200", a.toArray())) {
            Map<String, Object> s = PlannerService.stats(p);
            int cw = ((Number) s.get("week")).intValue(), weeks = ((Number) s.get("weeks")).intValue();
            int expected = (int) Math.round(Math.min(1.0, (cw - 0.5) / weeks) * 100);
            int pct = ((Number) s.get("percent")).intValue();
            String state = s.get("stuckAt") != null ? "STUCK" : (s.get("lastDone") == null && cw >= 3) || pct + 35 < expected ? "DROPPED" : pct + 12 < expected ? "BEHIND" : "ON_TRACK";
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("userId", p.get("userId")); r.put("name", p.get("fullName")); r.put("username", p.get("username")); r.put("avatar", p.get("avatarUrl")); r.put("groups", p.get("groups"));
            r.put("goal", p.get("goal")); r.put("percent", pct); r.put("expected", expected); r.put("week", cw); r.put("weeks", weeks); r.put("state", state);
            r.put("lastDone", s.get("lastDone")); r.put("streak", s.get("streak"));
            r.put("stuckItem", s.get("stuckAt") == null ? null : Database.queryOne("SELECT title FROM plan_items WHERE plan_id = ? AND stuck_at IS NOT NULL AND status = 'TODO' ORDER BY stuck_at DESC LIMIT 1", p.get("id")).get("title"));
            out.add(r);
        }
        long privateCount = Database.count("SELECT COUNT(*) FROM plans p WHERE p.status = 'ACTIVE' AND NOT p.share_with_leader AND " + scope, a.toArray());
        return Map.of("members", out, "privateCount", privateCount);
    }

    static List<Map<String, Object>> leaderGroups(AuthUser u) {
        return u.isAdmin() ? Database.query("SELECT id, name FROM crew_groups ORDER BY name") : Database.query("SELECT id, name FROM crew_groups WHERE leader_id = ? ORDER BY name", u.id());
    }

    static Map<String, Object> checkGroup(AuthUser u, long gid) {
        Map<String, Object> g = Database.queryOne("SELECT id, name, leader_id FROM crew_groups WHERE id = ?", gid);
        if (g == null) throw ApiException.notFound("nhóm");
        if (!u.isAdmin() && (g.get("leaderId") == null || ((Number) g.get("leaderId")).longValue() != u.id())) throw ApiException.forbidden();
        return g;
    }

    /** AI chia mục tiêu chung của nhóm thành việc cho từng thành viên theo kỹ năng (chỉ xem trước, chưa lưu). */
    static Object groupSplit(Ctx ctx) {
        AuthUser u = ctx.requirePermission("PLANNER_LEAD");
        SPLIT_LIMIT.check("split:" + u.id(), "Bạn chia việc nhiều lần quá, thử lại sau");
        long gid = ctx.body().path("groupId").asLong();
        Map<String, Object> g = checkGroup(u, gid);
        String goal = ctx.maxLen("goal", "Mục tiêu nhóm", 300);
        if (goal == null || goal.trim().length() < 5) throw ApiException.badRequest("Nhập mục tiêu chung của nhóm");
        int weeks = Math.max(1, Math.min(26, ctx.body().path("weeks").asInt(6)));
        List<Map<String, Object>> members = Database.query("SELECT u.id, u.full_name, u.major, COALESCE(u.skills_json::text,'') AS skills FROM group_members gm JOIN users u ON u.id = gm.user_id WHERE gm.group_id = ? AND u.status = 'ACTIVE' ORDER BY u.full_name", gid);
        if (members.isEmpty()) throw ApiException.conflict("Nhóm chưa có thành viên");
        LocalDate today = LocalDate.now(NotificationService.zone);
        List<Map<String, Object>> tasks = new ArrayList<>();
        String engine = "rules";
        if (AiAssist.on("ai_planner")) {
            try {
                StringBuilder ms = new StringBuilder();
                for (var m : members) ms.append(m.get("id")).append(" | ").append(m.get("fullName")).append(" | ngành: ").append(m.get("major") == null ? "?" : m.get("major")).append(" | kỹ năng: ").append(PlannerServiceCut(String.valueOf(m.get("skills")), 160)).append("\n");
                String raw = AiAssist.text("Bạn là AI Planner chia việc cho nhóm sinh viên. Chia mục tiêu thành 6–14 việc cụ thể, giao đúng người theo kỹ năng, cân bằng khối lượng, có thứ tự theo tuần. " +
                                "Chỉ dùng mã thành viên trong danh sách. Tiếng Việt, không emoji. TRẢ VỀ JSON: {\"tasks\":[{\"title\":\"...\",\"assigneeId\":12,\"week\":1,\"reason\":\"vì sao giao người này (ngắn)\"}]}",
                        "Mục tiêu nhóm: " + goal + "\nSố tuần: " + weeks + "\nTHÀNH VIÊN (mã | tên | ngành | kỹ năng):\n" + ms, null, "planner_group", 1400, true);
                if (raw != null) {
                    JsonNode j = Json.parse(AiService.extractJson(raw));
                    Set<Long> ids = new java.util.HashSet<>();
                    for (var m : members) ids.add(((Number) m.get("id")).longValue());
                    for (JsonNode t : j.path("tasks")) {
                        long aid = t.path("assigneeId").asLong();
                        String title = t.path("title").asText("").trim();
                        if (title.isEmpty()) continue;
                        int w = Math.max(1, Math.min(weeks, t.path("week").asInt(1)));
                        tasks.add(task(title, ids.contains(aid) ? aid : null, members, today.plusWeeks(w).minusDays(1), t.path("reason").asText("")));
                        if (tasks.size() >= 20) break;
                    }
                    if (tasks.size() >= 2) engine = "ai"; else tasks.clear();
                }
            } catch (Exception e) { System.err.println("[PLANNER] chia việc AI lỗi: " + e.getMessage()); tasks.clear(); }
        }
        if (tasks.isEmpty()) {
            String[] phases = {"Thống nhất yêu cầu và chia vai trò", "Thiết kế giải pháp và phân chia phần việc", "Làm phần việc được giao (đợt 1)", "Ghép các phần, kiểm thử", "Sửa lỗi, hoàn thiện", "Báo cáo kết quả, demo"};
            for (int i = 0; i < phases.length; i++) {
                var m = members.get(i % members.size());
                int w = Math.max(1, (int) Math.round((i + 1) * weeks / (double) phases.length));
                tasks.add(task(phases[i] + " – " + PlannerServiceCut(goal, 80), ((Number) m.get("id")).longValue(), members, today.plusWeeks(w).minusDays(1), "Chia lần lượt (chưa có AI)"));
            }
        }
        return Map.of("group", g, "goal", goal, "tasks", tasks, "engine", engine, "members", members.stream().map(m -> Map.of("id", m.get("id"), "name", m.get("fullName"))).toList());
    }

    static String PlannerServiceCut(String s, int n) { return s == null ? "" : s.length() <= n ? s : s.substring(0, n) + "…"; }

    static Map<String, Object> task(String title, Long aid, List<Map<String, Object>> members, LocalDate due, String reason) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("title", PlannerServiceCut(title, 190));
        t.put("assigneeId", aid);
        t.put("assigneeName", aid == null ? null : members.stream().filter(m -> ((Number) m.get("id")).longValue() == aid).map(m -> m.get("fullName")).findFirst().orElse(null));
        t.put("dueDate", due.toString());
        t.put("reason", reason);
        return t;
    }

    static Object groupApply(Ctx ctx) {
        AuthUser u = ctx.requirePermission("PLANNER_LEAD");
        long gid = ctx.body().path("groupId").asLong();
        Map<String, Object> g = checkGroup(u, gid);
        Set<Long> memberIds = new java.util.HashSet<>();
        for (var m : Database.query("SELECT user_id FROM group_members WHERE group_id = ?", gid)) memberIds.add(((Number) m.get("userId")).longValue());
        int n = 0;
        for (JsonNode t : ctx.body().path("tasks")) {
            String title = t.path("title").asText("").trim();
            if (title.isEmpty()) continue;
            if (title.length() > 200) title = title.substring(0, 200);
            Long aid = t.hasNonNull("assigneeId") ? t.path("assigneeId").asLong() : null;
            if (aid != null && !memberIds.contains(aid)) aid = null;
            LocalDate due = null;
            try { if (t.hasNonNull("dueDate")) due = LocalDate.parse(t.path("dueDate").asText()); } catch (Exception ignored) { }
            Database.insert("INSERT INTO group_tasks(group_id, title, assignee_id, due_date, created_by) VALUES (?,?,?,?,?)", gid, title, aid, due, u.id());
            if (aid != null) NotificationService.notify(aid, "TASK", "Việc mới trong nhóm " + g.get("name"), title + (due == null ? "" : " · hạn " + due), "tai-khoan.html#viec", u.id());
            if (++n >= 30) break;
        }
        if (n == 0) throw ApiException.badRequest("Không có việc nào để giao");
        AuditService.action(ctx, "PLAN_GROUP_APPLY", "GROUP", gid, null, "Giao " + n + " việc từ AI Planner cho nhóm " + g.get("name"));
        return Map.of("ok", true, "created", n);
    }

    /** Mục tiêu thành viên hay đặt nhưng web chưa có lộ trình phù hợp. */
    static Object gaps(Ctx ctx) {
        ctx.requirePermission("PATH_MANAGE");
        List<Map<String, Object>> paths = Database.query("SELECT id, title, COALESCE(description,'') AS d, COALESCE((SELECT string_agg(s.title, ' ') FROM learning_path_steps s WHERE s.path_id = p.id),'') AS steps FROM learning_paths p WHERE is_published");
        List<String> pathText = paths.stream().map(p -> String.join(" ", PlannerService.tokens(p.get("title") + " " + p.get("d") + " " + p.get("steps")))).toList();
        Map<String, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (var p : Database.query("SELECT p.goal, p.user_id, p.created_at FROM plans p WHERE p.created_at > NOW() - INTERVAL '120 days' ORDER BY p.id DESC LIMIT 1000")) {
            List<String> t = PlannerService.tokens((String) p.get("goal"));
            if (t.isEmpty()) continue;
            boolean covered = false;
            for (String pt : pathText) { int hit = 0; for (String x : t) if ((" " + pt + " ").contains(" " + x)) hit++; if (hit >= Math.max(1, Math.min(2, t.size()))) { covered = true; break; } }
            if (covered) continue;
            String key = t.get(0) + (t.size() > 1 ? " " + t.get(1) : "");
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        groups.forEach((k, list) -> {
            Set<Object> users = new java.util.HashSet<>();
            list.forEach(x -> users.add(x.get("userId")));
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("key", k);
            r.put("people", users.size());
            r.put("examples", list.stream().map(x -> (String) x.get("goal")).distinct().limit(3).toList());
            r.put("goal", list.get(0).get("goal"));
            out.add(r);
        });
        out.sort((x, y) -> ((Integer) y.get("people")) - ((Integer) x.get("people")));
        return Map.of("gaps", out.size() > 12 ? out.subList(0, 12) : out, "paths", paths.size());
    }

    /** AI soạn bản nháp lộ trình (chưa đăng) cho một mục tiêu thiếu lộ trình. */
    static Object gapDraft(Ctx ctx) {
        AuthUser u = ctx.requirePermission("PATH_MANAGE");
        String goal = ctx.maxLen("goal", "Mục tiêu", 300);
        if (goal == null || goal.isBlank()) throw ApiException.badRequest("Thiếu mục tiêu");
        SPLIT_LIMIT.check("gap:" + u.id(), "Thử lại sau ít phút");
        String title = "Lộ trình: " + PlannerServiceCut(goal, 150), desc = "Bản nháp cho mục tiêu thành viên hay đặt: " + goal;
        List<String[]> steps = new ArrayList<>();
        if (AiAssist.on("ai_planner")) {
            try {
                String raw = AiAssist.text("Bạn soạn lộ trình học cho cộng đồng sinh viên. 6–9 bước từ cơ bản tới làm sản phẩm, mỗi bước 1 dòng cụ thể và ghi chú ngắn. Tiếng Việt, không emoji. " +
                        "TRẢ VỀ JSON: {\"title\":\"...\",\"description\":\"1-2 câu\",\"steps\":[{\"title\":\"...\",\"note\":\"...\"}]}", "Mục tiêu: " + goal, null, "planner_path", 900, true);
                if (raw != null) {
                    JsonNode j = Json.parse(AiService.extractJson(raw));
                    if (!j.path("title").asText("").isBlank()) title = PlannerServiceCut(j.path("title").asText().trim(), 190);
                    if (!j.path("description").asText("").isBlank()) desc = PlannerServiceCut(j.path("description").asText().trim(), 900);
                    for (JsonNode s : j.path("steps")) if (!s.path("title").asText("").isBlank()) steps.add(new String[]{PlannerServiceCut(s.path("title").asText().trim(), 190), PlannerServiceCut(s.path("note").asText("").trim(), 480)});
                }
            } catch (Exception e) { System.err.println("[PLANNER] nháp lộ trình: " + e.getMessage()); }
        }
        if (steps.size() < 3) {
            steps.clear();
            for (String s : new String[]{"Kiến thức nền tảng", "Công cụ và môi trường làm việc", "Bài tập thực hành cơ bản", "Kiến thức nâng cao", "Làm một dự án nhỏ", "Trình bày sản phẩm, xin góp ý"})
                steps.add(new String[]{s + " – " + PlannerServiceCut(goal, 80), "Admin bổ sung tài liệu, khóa học cụ thể"});
        }
        final String ft = title, fd = desc;
        long pid = Database.tx(() -> {
            long id = Database.insert("INSERT INTO learning_paths(title, description, level, is_published, created_by) VALUES (?,?,'BASIC',FALSE,?)", ft, fd, u.id());
            int i = 0;
            for (String[] s : steps) Database.update("INSERT INTO learning_path_steps(path_id, sort_order, kind, title, note) VALUES (?,?,'LINK',?,?)", id, i++, s[0], s[1].isEmpty() ? null : s[1]);
            return id;
        });
        AuditService.action(ctx, "PATH_DRAFT_AI", "PATH", pid, null, "AI soạn nháp lộ trình: " + ft);
        ctx.status = 201;
        return Map.of("ok", true, "pathId", pid, "title", ft, "steps", steps.size());
    }

    /** Dùng cho trang quản trị: nhóm Leader quản lý. */
    public static List<Map<String, Object>> groupsFor(AuthUser u) { return leaderGroups(u); }
}
