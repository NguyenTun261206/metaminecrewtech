package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.service.*;
import vn.metamindcrew.util.Meet;

import java.time.*;
import java.util.*;

/**
 * v10 – Mở rộng: nhóm học tập tự lập (có kênh chat riêng, buổi học, phòng họp Jitsi),
 * bảng việc làm & thực tập (AI gợi ý tin hợp kỹ năng), khảo sát sau sự kiện.
 */
public final class SocialController {
    private SocialController() {}

    public static void register(Router r) {
        // Nhóm học tập
        r.get("/api/study-groups", SocialController::groups);
        r.post("/api/study-groups", SocialController::createGroup);
        r.get("/api/study-groups/{id}", SocialController::group);
        r.put("/api/study-groups/{id}", SocialController::updateGroup);
        r.delete("/api/study-groups/{id}", SocialController::deleteGroup);
        r.post("/api/study-groups/{id}/join", SocialController::join);
        r.post("/api/study-groups/{id}/leave", SocialController::leave);
        r.post("/api/study-groups/{id}/sessions", SocialController::addSession);
        r.delete("/api/study-sessions/{id}", SocialController::deleteSession);
        // Việc làm
        r.get("/api/jobs", SocialController::jobs);
        r.post("/api/jobs", ctx -> saveJob(ctx, null));
        r.put("/api/jobs/{id}", ctx -> saveJob(ctx, ctx.idParam()));
        r.delete("/api/jobs/{id}", SocialController::deleteJob);
        r.post("/api/jobs/{id}/apply", ctx -> { vn.metamindcrew.service.EmailVerifyService.require(ctx.requireUser(), "ứng tuyển"); return apply(ctx); });
        r.get("/api/jobs/{id}/applications", SocialController::applications);
        r.post("/api/job-applications/{id}/status", SocialController::applicationStatus);
        r.post("/api/admin/jobs/{id}/review", SocialController::reviewJob);
        // Khảo sát
        r.get("/api/surveys/{eventId}", SocialController::survey);
        r.post("/api/surveys/{eventId}", SocialController::answerSurvey);
        r.get("/api/admin/surveys/{eventId}", SocialController::surveyResults);
        r.post("/api/admin/surveys/{eventId}/send", SocialController::sendSurveyNow);
    }

    static String clean(String s, int max, String label, boolean req) { return LearnController.clean(s, max, label, req); }
    static ZoneId zone() { return DashboardController.zone(); }

    // ================= Nhóm học tập tự lập =================

    static String GROUP_COLS = "g.id, g.name, g.topic, g.description, g.owner_id, g.is_open, g.max_members, g.created_at, x.full_name AS owner_name, x.username AS owner_username, " +
            "(SELECT COUNT(*) FROM study_group_members m WHERE m.group_id = g.id) AS members, " +
            "(SELECT MIN(s.start_at) FROM study_sessions s WHERE s.group_id = g.id AND s.start_at > NOW() - INTERVAL '2 hours') AS next_session";

    static Object groups(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String q = Objects.toString(ctx.q("q"), "").trim();
        List<Object> args = new ArrayList<>();
        args.add(u.id());
        String where = "TRUE";
        if (!q.isEmpty()) { where = "(g.name ILIKE ? OR g.topic ILIKE ? OR g.description ILIKE ?)"; String l = "%" + q.replace("%", "") + "%"; args.add(l); args.add(l); args.add(l); }
        List<Map<String, Object>> list = Database.query("SELECT " + GROUP_COLS + ", EXISTS (SELECT 1 FROM study_group_members m WHERE m.group_id = g.id AND m.user_id = ?) AS joined " +
                "FROM study_groups g LEFT JOIN users x ON x.id = g.owner_id WHERE " + where + " ORDER BY joined DESC, next_session NULLS LAST, g.created_at DESC LIMIT 100", args.toArray());
        return Map.of("groups", list);
    }

    static Map<String, Object> loadGroup(long id) {
        Map<String, Object> g = Database.queryOne("SELECT g.*, (SELECT slug FROM chat_channels c WHERE c.id = g.channel_id) AS channel_slug FROM study_groups g WHERE g.id = ?", id);
        if (g == null) throw ApiException.notFound("nhóm học");
        return g;
    }

    static boolean isMember(long gid, long uid) {
        return Database.count("SELECT COUNT(*) FROM study_group_members WHERE group_id = ? AND user_id = ?", gid, uid) > 0;
    }

    static boolean isOwner(Map<String, Object> g, AuthUser u) {
        return u.isStaff() || (g.get("ownerId") != null && ((Number) g.get("ownerId")).longValue() == u.id());
    }

    static Object createGroup(Ctx ctx) {
        CommunityService.requireActive(ctx);
        CommunityService.requireCanPost(ctx.user);
        AuthUser u = ctx.user;
        String name = clean(ctx.str("name"), 120, "tên nhóm", true);
        String topic = clean(ctx.str("topic"), 120, "chủ đề", false);
        String desc = clean(ctx.str("description"), 1000, "mô tả", false);
        if (AiAssist.bad(name + " " + desc)) throw ApiException.badRequest("Nội dung có từ ngữ không phù hợp");
        int max = Math.max(2, Math.min(100, ctx.body().path("maxMembers").asInt(20)));
        if (Database.count("SELECT COUNT(*) FROM study_groups WHERE owner_id = ?", u.id()) >= 5) throw ApiException.badRequest("Mỗi người tạo tối đa 5 nhóm học");
        return Database.tx(() -> {
            long gid = Database.insert("INSERT INTO study_groups(name, topic, description, owner_id, is_open, max_members) VALUES (?,?,?,?,?,?)",
                    name, topic, desc, u.id(), !Boolean.FALSE.equals(ctx.bool("isOpen")), max);
            long cid = Database.insert("INSERT INTO chat_channels(slug, name, description, kind, sort_order) VALUES (?,?,?, 'STUDY', 60)",
                    "hoc-" + gid, name, "Kênh riêng của nhóm học " + name);
            Database.update("UPDATE study_groups SET channel_id = ? WHERE id = ?", cid, gid);
            Database.update("INSERT INTO study_group_members(group_id, user_id, role) VALUES (?,?, 'OWNER')", gid, u.id());
            Database.update("INSERT INTO chat_channel_members(channel_id, user_id) VALUES (?,?) ON CONFLICT DO NOTHING", cid, u.id());
            ctx.status = 201;
            return Map.of("id", gid, "channel", "hoc-" + gid, "message", "Đã tạo nhóm học. Nhóm có kênh chat riêng ở Chat tổng.");
        });
    }

    static Object group(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> g = Database.queryOne("SELECT " + GROUP_COLS + ", (SELECT slug FROM chat_channels c WHERE c.id = g.channel_id) AS channel_slug FROM study_groups g LEFT JOIN users x ON x.id = g.owner_id WHERE g.id = ?", id);
        if (g == null) throw ApiException.notFound("nhóm học");
        boolean member = isMember(id, u.id());
        g.put("joined", member);
        g.put("canManage", u.isStaff() || (g.get("ownerId") != null && ((Number) g.get("ownerId")).longValue() == u.id()));
        g.put("memberList", Database.query("SELECT x.id, x.username, x.full_name, m.role, " + CommunityService.AVATAR_SQL.replace("u.", "x.") + " AS avatar FROM study_group_members m JOIN users x ON x.id = m.user_id " +
                "WHERE m.group_id = ? ORDER BY m.role DESC, m.joined_at", id));
        List<Map<String, Object>> ss = Database.query("SELECT s.id, s.title, s.start_at, s.minutes, s.meet_link, s.note, x.full_name AS created_name FROM study_sessions s LEFT JOIN users x ON x.id = s.created_by " +
                "WHERE s.group_id = ? AND s.start_at > NOW() - INTERVAL '30 days' ORDER BY s.start_at", id);
        if (!member && !u.isStaff()) for (var s : ss) s.remove("meetLink");
        g.put("sessions", ss);
        if (!member && !u.isStaff()) g.remove("channelSlug");
        return g;
    }

    static Object updateGroup(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> g = loadGroup(ctx.idParam());
        if (!isOwner(g, u)) throw ApiException.forbidden();
        String name = clean(ctx.str("name"), 120, "tên nhóm", true);
        String topic = clean(ctx.str("topic"), 120, "chủ đề", false);
        String desc = clean(ctx.str("description"), 1000, "mô tả", false);
        int max = Math.max(2, Math.min(100, ctx.body().path("maxMembers").asInt(20)));
        Database.update("UPDATE study_groups SET name = ?, topic = ?, description = ?, is_open = ?, max_members = ? WHERE id = ?", name, topic, desc, !Boolean.FALSE.equals(ctx.bool("isOpen")), max, ctx.idParam());
        if (g.get("channelId") != null) Database.update("UPDATE chat_channels SET name = ? WHERE id = ?", name, g.get("channelId"));
        return Map.of("ok", true);
    }

    static Object deleteGroup(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> g = loadGroup(ctx.idParam());
        if (!isOwner(g, u)) throw ApiException.forbidden();
        Database.tx(() -> {
            Database.update("DELETE FROM study_groups WHERE id = ?", ctx.idParam());
            if (g.get("channelId") != null) Database.update("DELETE FROM chat_channels WHERE id = ?", g.get("channelId"));
            return null;
        });
        if (u.isStaff() && !Objects.equals(((Number) Objects.requireNonNullElse(g.get("ownerId"), 0)).longValue(), u.id()))
            AuditService.action(ctx, "STUDY_GROUP_DELETE", "STUDY_GROUP", ctx.idParam(), "Xóa nhóm học " + g.get("name"));
        return Map.of("ok", true);
    }

    static Object join(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        Map<String, Object> g = loadGroup(id);
        if (isMember(id, u.id())) return Map.of("ok", true);
        if (!Boolean.TRUE.equals(g.get("isOpen"))) throw ApiException.badRequest("Nhóm đang đóng, không nhận thêm thành viên");
        if (Database.count("SELECT COUNT(*) FROM study_group_members WHERE group_id = ?", id) >= ((Number) g.get("maxMembers")).longValue()) throw ApiException.conflict("Nhóm đã đủ người");
        Database.update("INSERT INTO study_group_members(group_id, user_id) VALUES (?,?) ON CONFLICT DO NOTHING", id, u.id());
        if (g.get("channelId") != null) Database.update("INSERT INTO chat_channel_members(channel_id, user_id) VALUES (?,?) ON CONFLICT DO NOTHING", g.get("channelId"), u.id());
        if (g.get("ownerId") != null) NotificationService.notify(((Number) g.get("ownerId")).longValue(), "STUDY", u.fullName() + " vừa vào nhóm học " + g.get("name"), null, "nhom-hoc.html?id=" + id, u.id());
        return Map.of("ok", true, "message", "Đã vào nhóm. Kênh chat của nhóm có ở Chat tổng.");
    }

    static Object leave(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> g = loadGroup(id);
        if (g.get("ownerId") != null && ((Number) g.get("ownerId")).longValue() == u.id()) {
            Map<String, Object> next = Database.queryOne("SELECT user_id FROM study_group_members WHERE group_id = ? AND user_id <> ? ORDER BY joined_at LIMIT 1", id, u.id());
            if (next == null) throw ApiException.badRequest("Bạn là người duy nhất trong nhóm. Hãy xóa nhóm nếu không dùng nữa.");
            Database.update("UPDATE study_groups SET owner_id = ? WHERE id = ?", next.get("userId"), id);
            Database.update("UPDATE study_group_members SET role = 'OWNER' WHERE group_id = ? AND user_id = ?", id, next.get("userId"));
            NotificationService.notify(((Number) next.get("userId")).longValue(), "STUDY", "Bạn trở thành trưởng nhóm học " + g.get("name"), null, "nhom-hoc.html?id=" + id, u.id());
        }
        Database.update("DELETE FROM study_group_members WHERE group_id = ? AND user_id = ?", id, u.id());
        if (g.get("channelId") != null) Database.update("DELETE FROM chat_channel_members WHERE channel_id = ? AND user_id = ?", g.get("channelId"), u.id());
        return Map.of("ok", true);
    }

    static Object addSession(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        Map<String, Object> g = loadGroup(id);
        if (!isMember(id, u.id()) && !u.isStaff()) throw ApiException.forbidden();
        String title = clean(ctx.str("title"), 200, "nội dung buổi học", true);
        OffsetDateTime start;
        try { start = LocalDateTime.parse(ctx.required("startAt", "thời gian")).atZone(zone()).toOffsetDateTime(); }
        catch (ApiException e) { throw e; } catch (Exception e) { throw ApiException.badRequest("Thời gian không hợp lệ"); }
        if (start.isBefore(OffsetDateTime.now().minusMinutes(5))) throw ApiException.badRequest("Thời gian đã qua");
        if (start.isAfter(OffsetDateTime.now().plusDays(90))) throw ApiException.badRequest("Chỉ hẹn trong 90 ngày tới");
        int minutes = Math.max(15, Math.min(240, ctx.body().path("minutes").asInt(60)));
        String link = Objects.toString(ctx.str("meetLink"), "").trim();
        if (link.isEmpty() || ctx.body().path("newRoom").asBoolean(false)) link = Meet.link((String) g.get("name"));
        if (!Meet.isMeetUrl(link)) throw ApiException.badRequest("Link phòng họp cần bắt đầu bằng https://");
        String note = clean(ctx.str("note"), 500, "ghi chú", false);
        long sid = Database.insert("INSERT INTO study_sessions(group_id, title, start_at, minutes, meet_link, note, created_by) VALUES (?,?,?,?,?,?,?)", id, title, start, minutes, link, note, u.id());
        List<Long> mem = new ArrayList<>();
        for (var r : Database.query("SELECT user_id FROM study_group_members WHERE group_id = ?", id)) mem.add(((Number) r.get("userId")).longValue());
        NotificationService.notifyMany(mem, "STUDY", "Buổi học mới của " + g.get("name") + ": " + title, LearnController.vnTime(start.toInstant().toString()) + " · " + minutes + " phút", "nhom-hoc.html?id=" + id, u.id());
        ctx.status = 201;
        return Map.of("id", sid, "meetLink", link);
    }

    static Object deleteSession(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> s = Database.queryOne("SELECT s.group_id, s.created_by FROM study_sessions s WHERE s.id = ?", ctx.idParam());
        if (s == null) throw ApiException.notFound("buổi học");
        Map<String, Object> g = loadGroup(((Number) s.get("groupId")).longValue());
        boolean own = s.get("createdBy") != null && ((Number) s.get("createdBy")).longValue() == u.id();
        if (!own && !isOwner(g, u)) throw ApiException.forbidden();
        Database.update("DELETE FROM study_sessions WHERE id = ?", ctx.idParam());
        return Map.of("ok", true);
    }

    /** Nhắc buổi học trước 1 giờ. */
    public static void studyReminders() {
        for (var s : Database.query("SELECT s.id, s.group_id, s.title, s.start_at, g.name FROM study_sessions s JOIN study_groups g ON g.id = s.group_id " +
                "WHERE NOT s.reminded AND s.start_at BETWEEN NOW() AND NOW() + INTERVAL '75 minutes'")) {
            Database.update("UPDATE study_sessions SET reminded = TRUE WHERE id = ?", s.get("id"));
            List<Long> mem = new ArrayList<>();
            for (var r : Database.query("SELECT user_id FROM study_group_members WHERE group_id = ?", s.get("groupId"))) mem.add(((Number) r.get("userId")).longValue());
            NotificationService.notifyMany(mem, "STUDY", "Sắp đến buổi học " + s.get("title") + " (" + s.get("name") + ")", "Bắt đầu lúc " + LearnController.vnTime(s.get("startAt")) + ". Mở trang nhóm để vào phòng họp.", "nhom-hoc.html?id=" + s.get("groupId"), null);
        }
    }

    // ================= Việc làm & thực tập =================

    static final Map<String, String> JOB_KIND = new LinkedHashMap<>();
    static {
        JOB_KIND.put("INTERN", "Thực tập");
        JOB_KIND.put("JOB", "Việc làm");
        JOB_KIND.put("PARTTIME", "Bán thời gian");
        JOB_KIND.put("FREELANCE", "Dự án tự do");
    }
    static final Map<String, String> APP_STATUS = new LinkedHashMap<>();
    static {
        APP_STATUS.put("SENT", "Đã gửi");
        APP_STATUS.put("VIEWED", "Đã xem");
        APP_STATUS.put("INTERVIEW", "Mời phỏng vấn");
        APP_STATUS.put("ACCEPTED", "Nhận");
        APP_STATUS.put("DECLINED", "Chưa phù hợp");
        APP_STATUS.put("WITHDRAWN", "Đã rút");
    }

    /** Điểm hợp: số kỹ năng của người dùng có trong tin (không dấu, không phân biệt hoa thường). */
    static Set<String> mySkills(long uid) {
        Set<String> s = new HashSet<>();
        Map<String, Object> u = Database.queryOne("SELECT skills_json::text AS sj, major, (SELECT skills FROM mentors WHERE user_id = users.id) AS ms FROM users WHERE id = ?", uid);
        if (u == null) return s;
        try {
            for (JsonNode x : Json.parse(Objects.toString(u.get("sj"), "[]"))) s.add(AiService.norm(x.path("name").asText()));
        } catch (Exception ignored) { }
        for (String x : Objects.toString(u.get("ms"), "").split("[,;]")) if (!x.isBlank()) s.add(AiService.norm(x.trim()));
        s.remove("");
        return s;
    }

    static int match(Set<String> skills, Map<String, Object> j) {
        if (skills.isEmpty()) return 0;
        String text = AiService.norm(j.get("title") + " " + j.get("skills") + " " + j.get("requirements") + " " + j.get("description"));
        int n = 0;
        for (String s : skills) if (s.length() >= 2 && text.contains(s)) n++;
        return n;
    }

    static Object jobs(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        boolean mod = ctx.can("JOB_MANAGE");
        String view = Objects.toString(ctx.q("view"), "open");
        List<Object> args = new ArrayList<>();
        args.add(u.id());
        args.add(u.id());
        String where;
        switch (view) {
            case "mine" -> { where = "j.posted_by = ?"; args.add(u.id()); }
            case "applied" -> { where = "EXISTS (SELECT 1 FROM job_applications a WHERE a.job_id = j.id AND a.user_id = ?)"; args.add(u.id()); }
            case "pending" -> { if (!mod) throw ApiException.forbidden(); where = "j.status = 'PENDING'"; }
            default -> where = "j.status = 'OPEN' AND (j.deadline IS NULL OR j.deadline >= CURRENT_DATE)";
        }
        String kind = ctx.q("kind");
        if (kind != null && JOB_KIND.containsKey(kind)) { where += " AND j.kind = ?"; args.add(kind); }
        String q = Objects.toString(ctx.q("q"), "").trim();
        if (!q.isEmpty()) { where += " AND (j.title ILIKE ? OR j.company ILIKE ? OR j.skills ILIKE ?)"; String l = "%" + q.replace("%", "") + "%"; args.add(l); args.add(l); args.add(l); }
        List<Map<String, Object>> list = Database.query("SELECT j.id, j.title, j.company, j.kind, j.location, j.salary, j.description, j.requirements, j.skills, j.apply_url, j.deadline, j.status, j.review_note, j.created_at, " +
                "j.posted_by, x.full_name AS posted_name, (SELECT COUNT(*) FROM job_applications a WHERE a.job_id = j.id AND a.status <> 'WITHDRAWN') AS applicants, " +
                "(SELECT a.status FROM job_applications a WHERE a.job_id = j.id AND a.user_id = ?) AS my_status, (SELECT a.id FROM job_applications a WHERE a.job_id = j.id AND a.user_id = ?) AS my_app_id FROM jobs j LEFT JOIN users x ON x.id = j.posted_by WHERE " + where +
                " ORDER BY j.created_at DESC LIMIT 100", args.toArray());
        Set<String> skills = mySkills(u.id());
        for (var j : list) {
            j.put("kindLabel", JOB_KIND.get(String.valueOf(j.get("kind"))));
            j.put("match", match(skills, j));
            j.put("mine", j.get("postedBy") != null && ((Number) j.get("postedBy")).longValue() == u.id());
            if (j.get("myStatus") != null) j.put("myStatusLabel", APP_STATUS.get(String.valueOf(j.get("myStatus"))));
            if (!Boolean.TRUE.equals(j.get("mine")) && !mod) j.remove("applicants");
        }
        if ("open".equals(view) && "match".equals(ctx.q("sort"))) list.sort((a, b) -> Integer.compare((Integer) b.get("match"), (Integer) a.get("match")));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jobs", list);
        out.put("kinds", JOB_KIND);
        out.put("canModerate", mod);
        out.put("pending", mod ? Database.count("SELECT COUNT(*) FROM jobs WHERE status = 'PENDING'") : 0);
        out.put("hasSkills", !skills.isEmpty());
        return out;
    }

    static Object saveJob(Ctx ctx, Long id) {
        CommunityService.requireActive(ctx);
        CommunityService.requireCanPost(ctx.user);
        AuthUser u = ctx.user;
        String title = clean(ctx.str("title"), 200, "vị trí", true);
        String company = clean(ctx.str("company"), 160, "đơn vị tuyển", true);
        String kind = Objects.toString(ctx.str("kind"), "INTERN");
        if (!JOB_KIND.containsKey(kind)) kind = "INTERN";
        String loc = clean(ctx.str("location"), 160, "địa điểm", false);
        String salary = clean(ctx.str("salary"), 100, "mức lương", false);
        String desc = clean(ctx.str("description"), 5000, "mô tả công việc", true);
        String req = clean(ctx.str("requirements"), 3000, "yêu cầu", false);
        String skills = clean(ctx.str("skills"), 300, "kỹ năng", false);
        String url = LearnController.url(ctx.str("applyUrl"));
        LocalDate deadline = ctx.date("deadline");
        if (deadline != null && deadline.isBefore(LocalDate.now(zone()))) throw ApiException.badRequest("Hạn nộp đã qua");
        if (AiAssist.bad(title + " " + desc)) throw ApiException.badRequest("Nội dung có từ ngữ không phù hợp");
        boolean direct = ctx.can("JOB_MANAGE") || !SettingsService.flag("jobs_review", true);
        if (id == null) {
            if (Database.count("SELECT COUNT(*) FROM jobs WHERE posted_by = ? AND created_at > NOW() - INTERVAL '1 day'", u.id()) >= 5) throw ApiException.badRequest("Mỗi ngày đăng tối đa 5 tin");
            long nid = Database.insert("INSERT INTO jobs(title, company, kind, location, salary, description, requirements, skills, apply_url, deadline, status, posted_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                    title, company, kind, loc, salary, desc, req, skills, url, deadline, direct ? "OPEN" : "PENDING", u.id());
            ApprovalHistory.add("JOB", nid, "AUTHOR", "SUBMIT", null, u.id());
            if (direct) afterOpen(nid);
            else NotificationService.notifyMany(OrgController.managers("JOB_MANAGE"), "MOD", u.fullName() + " đăng tin tuyển dụng chờ duyệt", title + " – " + company, "viec-lam.html?view=pending", u.id());
            ctx.status = 201;
            return Map.of("id", nid, "status", direct ? "OPEN" : "PENDING", "message", direct ? "Đã đăng tin" : "Đã gửi tin, tin sẽ hiện sau khi Admin/Leader duyệt");
        }
        Map<String, Object> j = Database.queryOne("SELECT posted_by, status FROM jobs WHERE id = ?", id);
        if (j == null) throw ApiException.notFound("tin tuyển dụng");
        boolean own = j.get("postedBy") != null && ((Number) j.get("postedBy")).longValue() == u.id();
        if (!own && !ctx.can("JOB_MANAGE")) throw ApiException.forbidden();
        String status = String.valueOf(j.get("status"));
        if ("REJECTED".equals(status) && own && !direct) status = "PENDING";
        String reqStatus = ctx.str("status");
        if ("CLOSED".equals(reqStatus) || ("OPEN".equals(reqStatus) && "CLOSED".equals(status) && (own || direct))) status = reqStatus;
        Database.update("UPDATE jobs SET title = ?, company = ?, kind = ?, location = ?, salary = ?, description = ?, requirements = ?, skills = ?, apply_url = ?, deadline = ?, status = ?, updated_at = NOW() WHERE id = ?",
                title, company, kind, loc, salary, desc, req, skills, url, deadline, status, id);
        return Map.of("ok", true, "status", status);
    }

    /** Tin vừa mở: báo những người có kỹ năng hợp (tối đa 200 người, 2 kỹ năng khớp trở lên). */
    static void afterOpen(long jobId) {
        Thread.ofVirtual().start(() -> {
            try {
                Map<String, Object> j = Database.queryOne("SELECT id, title, company, skills, requirements, description, posted_by FROM jobs WHERE id = ?", jobId);
                if (j == null) return;
                int sent = 0;
                for (var r : Database.query("SELECT id FROM users WHERE status = 'ACTIVE' AND (skills_json IS NOT NULL OR EXISTS (SELECT 1 FROM mentors m WHERE m.user_id = users.id)) LIMIT 2000")) {
                    long uid = ((Number) r.get("id")).longValue();
                    if (j.get("postedBy") != null && ((Number) j.get("postedBy")).longValue() == uid) continue;
                    if (match(mySkills(uid), j) >= 2) {
                        NotificationService.notify(uid, "JOB", "Tin hợp kỹ năng của bạn: " + j.get("title"), String.valueOf(j.get("company")), "viec-lam.html?id=" + jobId, null);
                        if (++sent >= 200) break;
                    }
                }
            } catch (Exception ignored) { }
        });
    }

    static Object deleteJob(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> j = Database.queryOne("SELECT posted_by, title FROM jobs WHERE id = ?", ctx.idParam());
        if (j == null) throw ApiException.notFound("tin tuyển dụng");
        boolean own = j.get("postedBy") != null && ((Number) j.get("postedBy")).longValue() == u.id();
        if (!own && !ctx.can("JOB_MANAGE")) throw ApiException.forbidden();
        Database.update("DELETE FROM jobs WHERE id = ?", ctx.idParam());
        if (!own) AuditService.action(ctx, "JOB_DELETE", "JOB", ctx.idParam(), "Xóa tin tuyển dụng \"" + j.get("title") + "\"");
        return Map.of("ok", true);
    }

    static Object reviewJob(Ctx ctx) {
        AuthUser by = ctx.requirePermission("JOB_MANAGE");
        long id = ctx.idParam();
        Map<String, Object> j = Database.queryOne("SELECT title, status, posted_by FROM jobs WHERE id = ?", id);
        if (j == null) throw ApiException.notFound("tin tuyển dụng");
        String act = Objects.toString(ctx.str("action"), "");
        String note = clean(ctx.str("note"), 500, "ghi chú", false);
        if (!"PENDING".equals(j.get("status"))) throw ApiException.conflict("Tin này đã được xử lý");
        if ("APPROVE".equals(act)) {
            Database.update("UPDATE jobs SET status = 'OPEN', review_note = ?, updated_at = NOW() WHERE id = ?", note, id);
            ApprovalHistory.add("JOB", id, by.isAdmin() ? "ADMIN" : "LEADER", "APPROVED", note, by.id());
            afterOpen(id);
        } else if ("REJECT".equals(act)) {
            if (note == null) throw ApiException.badRequest("Hãy ghi lý do để người đăng biết");
            Database.update("UPDATE jobs SET status = 'REJECTED', review_note = ?, updated_at = NOW() WHERE id = ?", note, id);
            ApprovalHistory.add("JOB", id, by.isAdmin() ? "ADMIN" : "LEADER", "REJECTED", note, by.id());
        } else throw ApiException.badRequest("Thao tác không hợp lệ");
        if (j.get("postedBy") != null) NotificationService.notify(((Number) j.get("postedBy")).longValue(), "REVIEW",
                "APPROVE".equals(act) ? "Tin tuyển dụng của bạn đã được đăng" : "Tin tuyển dụng của bạn chưa được duyệt", note == null ? (String) j.get("title") : note, "viec-lam.html?view=mine", by.id());
        AuditService.action(ctx, "JOB_" + act, "JOB", id, ("APPROVE".equals(act) ? "Duyệt" : "Từ chối") + " tin tuyển dụng \"" + j.get("title") + "\"");
        return Map.of("ok", true);
    }

    static Object apply(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        Map<String, Object> j = Database.queryOne("SELECT title, company, status, deadline, posted_by FROM jobs WHERE id = ?", id);
        if (j == null || !"OPEN".equals(j.get("status"))) throw ApiException.notFound("tin tuyển dụng");
        if (j.get("deadline") != null && LocalDate.parse(String.valueOf(j.get("deadline"))).isBefore(LocalDate.now(zone()))) throw ApiException.badRequest("Tin đã hết hạn nộp");
        if (j.get("postedBy") != null && ((Number) j.get("postedBy")).longValue() == u.id()) throw ApiException.badRequest("Bạn không thể ứng tuyển tin của chính mình");
        String msg = clean(ctx.str("message"), 2000, "lời nhắn", true);
        String snap = Json.write(GrowthController.cvOf(u.id(), true));
        try {
            Database.insert("INSERT INTO job_applications(job_id, user_id, message, cv_snapshot) VALUES (?,?,?,?::jsonb)", id, u.id(), msg, snap);
        } catch (Database.DbException e) {
            if (!e.isUniqueViolation()) throw e;
            if (Database.update("UPDATE job_applications SET status = 'SENT', message = ?, cv_snapshot = ?::jsonb, created_at = NOW() WHERE job_id = ? AND user_id = ? AND status = 'WITHDRAWN'", msg, snap, id, u.id()) == 0)
                throw ApiException.conflict("Bạn đã ứng tuyển tin này rồi");
        }
        if (j.get("postedBy") != null) NotificationService.notify(((Number) j.get("postedBy")).longValue(), "JOB_APPLY", u.fullName() + " ứng tuyển " + j.get("title"), NotificationService.snippet(msg, 140), "viec-lam.html?id=" + id, u.id());
        ctx.status = 201;
        return Map.of("ok", true, "message", "Đã gửi hồ sơ kèm CV của bạn tới người đăng tin");
    }

    static Object applications(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> j = Database.queryOne("SELECT title, posted_by FROM jobs WHERE id = ?", id);
        if (j == null) throw ApiException.notFound("tin tuyển dụng");
        boolean own = j.get("postedBy") != null && ((Number) j.get("postedBy")).longValue() == u.id();
        if (!own && !ctx.can("JOB_MANAGE")) throw ApiException.forbidden();
        List<Map<String, Object>> list = Database.query("SELECT a.id, a.message, a.cv_snapshot, a.status, a.created_at, x.full_name, x.username FROM job_applications a JOIN users x ON x.id = a.user_id " +
                "WHERE a.job_id = ? AND a.status <> 'WITHDRAWN' ORDER BY a.created_at DESC", id);
        for (var a : list) a.put("statusLabel", APP_STATUS.get(String.valueOf(a.get("status"))));
        if (own) Database.update("UPDATE job_applications SET status = 'VIEWED' WHERE job_id = ? AND status = 'SENT'", id);
        return Map.of("applications", list, "statuses", APP_STATUS);
    }

    static Object applicationStatus(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> a = Database.queryOne("SELECT a.user_id, a.status, j.posted_by, j.title FROM job_applications a JOIN jobs j ON j.id = a.job_id WHERE a.id = ?", id);
        if (a == null) throw ApiException.notFound("đơn ứng tuyển");
        String st = Objects.toString(ctx.str("status"), "");
        long applicant = ((Number) a.get("userId")).longValue();
        if ("WITHDRAWN".equals(st)) {
            if (applicant != u.id()) throw ApiException.forbidden();
        } else {
            boolean own = a.get("postedBy") != null && ((Number) a.get("postedBy")).longValue() == u.id();
            if (!own && !ctx.can("JOB_MANAGE")) throw ApiException.forbidden();
            if (!Set.of("INTERVIEW", "ACCEPTED", "DECLINED", "VIEWED").contains(st)) throw ApiException.badRequest("Trạng thái không hợp lệ");
            NotificationService.notify(applicant, "JOB_APPLY", "Đơn ứng tuyển " + a.get("title") + ": " + APP_STATUS.get(st).toLowerCase(Locale.ROOT),
                    clean(ctx.str("note"), 500, "lời nhắn", false), "viec-lam.html?view=applied", u.id());
        }
        Database.update("UPDATE job_applications SET status = ? WHERE id = ?", st, id);
        return Map.of("ok", true);
    }

    // ================= Khảo sát sau sự kiện =================

    static final List<Map<String, String>> DEFAULT_Q = List.of(
            Map.of("key", "content", "label", "Nội dung có hữu ích không?"),
            Map.of("key", "organize", "label", "Khâu tổ chức (giờ giấc, địa điểm, hỗ trợ)"),
            Map.of("key", "again", "label", "Bạn có muốn tham gia sự kiện tương tự?"));

    static Map<String, Object> surveyEvent(long eventId) {
        Map<String, Object> e = Database.queryOne("SELECT id, title, event_date, survey_enabled FROM events WHERE id = ?", eventId);
        if (e == null) throw ApiException.notFound("sự kiện");
        return e;
    }

    static Object survey(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long eid = Long.parseLong(ctx.pathParams.get("eventId"));
        Map<String, Object> e = surveyEvent(eid);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("event", e);
        out.put("questions", DEFAULT_Q);
        out.put("registered", Database.count("SELECT COUNT(*) FROM event_registrations WHERE event_id = ? AND user_id = ?", eid, u.id()) > 0);
        out.put("answered", Database.queryOne("SELECT rating, answers, comment, created_at FROM survey_responses WHERE event_id = ? AND user_id = ?", eid, u.id()));
        out.put("open", Boolean.TRUE.equals(e.get("surveyEnabled")) && !LocalDate.parse(String.valueOf(e.get("eventDate"))).isAfter(LocalDate.now(zone())));
        return out;
    }

    static Object answerSurvey(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long eid = Long.parseLong(ctx.pathParams.get("eventId"));
        Map<String, Object> e = surveyEvent(eid);
        if (!Boolean.TRUE.equals(e.get("surveyEnabled"))) throw ApiException.badRequest("Sự kiện này không mở khảo sát");
        if (LocalDate.parse(String.valueOf(e.get("eventDate"))).isAfter(LocalDate.now(zone()))) throw ApiException.badRequest("Sự kiện chưa diễn ra");
        if (Database.count("SELECT COUNT(*) FROM event_registrations WHERE event_id = ? AND user_id = ?", eid, u.id()) == 0) throw new ApiException(403, "Chỉ người đã đăng ký sự kiện mới đánh giá được");
        int rating = ctx.body().path("rating").asInt(0);
        if (rating < 1 || rating > 5) throw ApiException.badRequest("Hãy chọn số sao từ 1 đến 5");
        ObjectNode ans = Json.obj();
        for (var q : DEFAULT_Q) {
            int v = ctx.body().path("answers").path(q.get("key")).asInt(0);
            if (v >= 1 && v <= 5) ans.put(q.get("key"), v);
        }
        String comment = clean(ctx.str("comment"), 2000, "góp ý", false);
        Database.update("INSERT INTO survey_responses(event_id, user_id, rating, answers, comment) VALUES (?,?,?,?::jsonb,?) ON CONFLICT (event_id, user_id) " +
                "DO UPDATE SET rating = EXCLUDED.rating, answers = EXCLUDED.answers, comment = EXCLUDED.comment, created_at = NOW()", eid, u.id(), rating, ans.toString(), comment);
        return Map.of("ok", true, "message", "Cảm ơn bạn đã đánh giá!");
    }

    static Object surveyResults(Ctx ctx) {
        AuthUser u = ctx.requirePermission("EVENT_MANAGE");
        long eid = Long.parseLong(ctx.pathParams.get("eventId"));
        Map<String, Object> e = surveyEvent(eid);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("event", e);
        out.put("questions", DEFAULT_Q);
        out.put("count", Database.count("SELECT COUNT(*) FROM survey_responses WHERE event_id = ?", eid));
        out.put("registered", Database.count("SELECT COUNT(*) FROM event_registrations WHERE event_id = ?", eid));
        out.put("avg", Database.queryOne("SELECT ROUND(AVG(rating)::numeric, 2) AS rating, ROUND(AVG((answers->>'content')::int)::numeric, 2) AS content, " +
                "ROUND(AVG((answers->>'organize')::int)::numeric, 2) AS organize, ROUND(AVG((answers->>'again')::int)::numeric, 2) AS again FROM survey_responses WHERE event_id = ?", eid));
        out.put("distribution", Database.query("SELECT rating, COUNT(*) AS n FROM survey_responses WHERE event_id = ? GROUP BY rating ORDER BY rating DESC", eid));
        List<Map<String, Object>> comments = Database.query("SELECT rating, comment, created_at FROM survey_responses WHERE event_id = ? AND comment IS NOT NULL ORDER BY created_at DESC LIMIT 200", eid);
        out.put("comments", comments);
        if ("1".equals(ctx.q("ai")) && !comments.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (var c : comments) sb.append("- (").append(c.get("rating")).append("★) ").append(c.get("comment")).append("\n");
            String s = sb.length() > 8000 ? sb.substring(0, 8000) : sb.toString();
            String text = AiService.available() ? AiAssist.text("Tóm tắt góp ý sau sự kiện của sinh viên bằng tiếng Việt: 3 điểm được khen, 3 điểm cần cải thiện, 1-2 đề xuất cho lần sau. Chỉ dựa trên góp ý được cho, gạch đầu dòng ngắn.",
                    "Sự kiện: " + e.get("title") + "\n" + s, u, "survey", 600, false) : null;
            out.put("aiSummary", text == null ? AiAssist.NO_AI : text);
        }
        return out;
    }

    static int sendSurvey(long eid) {
        Map<String, Object> e = Database.queryOne("SELECT title FROM events WHERE id = ?", eid);
        if (e == null) return 0;
        Database.update("UPDATE events SET survey_sent_at = NOW() WHERE id = ?", eid);
        List<Long> ids = new ArrayList<>();
        for (var r : Database.query("SELECT DISTINCT user_id FROM event_registrations WHERE event_id = ? AND user_id IS NOT NULL AND NOT EXISTS " +
                "(SELECT 1 FROM survey_responses s WHERE s.event_id = event_registrations.event_id AND s.user_id = event_registrations.user_id)", eid)) ids.add(((Number) r.get("userId")).longValue());
        NotificationService.notifyMany(ids, "SURVEY", "Bạn thấy sự kiện " + e.get("title") + " thế nào?", "Dành 1 phút đánh giá để lần sau tốt hơn.", "khao-sat.html?e=" + eid, null);
        return ids.size();
    }

    static Object sendSurveyNow(Ctx ctx) {
        ctx.requirePermission("EVENT_MANAGE");
        long eid = Long.parseLong(ctx.pathParams.get("eventId"));
        surveyEvent(eid);
        int n = sendSurvey(eid);
        AuditService.action(ctx, "SURVEY_SEND", "EVENT", eid, "Gửi phiếu khảo sát tới " + n + " người");
        return Map.of("ok", true, "message", "Đã gửi phiếu khảo sát tới " + n + " người");
    }

    /** 9 giờ sáng hôm sau sự kiện: tự gửi phiếu đánh giá (một lần). */
    public static void sendSurveys() {
        if (!SettingsService.flag("survey_auto_send", true)) return;
        if (ZonedDateTime.now(zone()).getHour() < 9) return;
        for (var e : Database.query("SELECT id FROM events WHERE survey_enabled AND survey_sent_at IS NULL AND event_date < CURRENT_DATE AND event_date >= CURRENT_DATE - 3")) {
            sendSurvey(((Number) e.get("id")).longValue());
        }
    }
}
