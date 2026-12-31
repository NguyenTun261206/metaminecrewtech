package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.PasswordHasher;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.service.*;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * v9: trang chi tiết dự án & thành viên, xin tham gia dự án, bảng việc dự án (kanban),
 * đơn ứng tuyển vào cộng đồng (AI chấm sơ bộ), trang chia sẻ có ảnh xem trước (SEO), sitemap.
 */
public final class SiteController {
    private SiteController() {}

    public static void register(Router r) {
        r.get("/api/public/projects/{slug}", SiteController::projectDetail);
        r.post("/api/projects/{id}/join", SiteController::joinProject);
        r.get("/api/admin/projects/{id}/join-requests", SiteController::joinRequests);
        r.post("/api/admin/join-requests/{id}", SiteController::decideJoin);
        r.get("/api/admin/projects/{id}/tasks", SiteController::tasks);
        r.post("/api/admin/projects/{id}/tasks", SiteController::addTask);
        r.put("/api/admin/project-tasks/{id}", SiteController::updateTask);
        r.delete("/api/admin/project-tasks/{id}", SiteController::deleteTask);
        r.get("/api/public/members/{slug}", SiteController::memberDetail);
        r.post("/api/public/apply", SiteController::apply);
        r.get("/api/admin/applications", SiteController::applications);
        r.post("/api/admin/applications/{id}/approve", SiteController::approve);
        r.post("/api/admin/applications/{id}/reject", SiteController::reject);
        r.get("/share/du-an/{slug}", ctx -> share(ctx, "du-an"));
        r.get("/share/thanh-vien/{slug}", ctx -> share(ctx, "thanh-vien"));
        r.get("/api/public/sitemap.xml", SiteController::sitemap);
    }

    // ---------------- Dự án ----------------

    static Map<String, Object> findProject(String key, boolean publicOnly) {
        Map<String, Object> p = key.matches("\\d+")
                ? Database.queryOne("SELECT p.*, u.full_name AS leader_name FROM projects p LEFT JOIN users u ON u.id = p.leader_user_id WHERE p.id = ?", Long.parseLong(key))
                : Database.queryOne("SELECT p.*, u.full_name AS leader_name FROM projects p LEFT JOIN users u ON u.id = p.leader_user_id WHERE p.slug = ?", key);
        if (p == null || (publicOnly && !Boolean.TRUE.equals(p.get("isPublished")))) throw ApiException.notFound("dự án");
        return p;
    }

    static Object projectDetail(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        Map<String, Object> p = findProject(Objects.toString(ctx.pathParams.get("slug"), ""), true);
        p.remove("leaderUserId");
        for (String k : List.of("draft", "reviewNote", "reviewStatus", "submittedBy", "submittedAt", "sortOrder", "isPublished")) p.remove(k);   // không lộ bản nháp, góp ý duyệt
        p.put("categoryLabel", PublicController.CATEGORIES.getOrDefault((String) p.get("category"), (String) p.get("category")));
        List<Map<String, Object>> one = new ArrayList<>(List.of(p));
        PublicController.attachProjectMembers(one);
        long id = ((Number) p.get("id")).longValue();
        List<Map<String, Object>> tasks = Database.query("SELECT title, status, due_date, is_milestone FROM project_tasks WHERE project_id = ? ORDER BY is_milestone DESC, due_date NULLS LAST, sort_order, id", id);
        long done = tasks.stream().filter(t -> "DONE".equals(t.get("status"))).count();
        p.put("progress", tasks.isEmpty() ? null : Math.round(100.0 * done / tasks.size()));
        p.put("milestones", tasks.stream().filter(t -> Boolean.TRUE.equals(t.get("isMilestone"))).toList());
        p.put("taskCount", Map.of("total", tasks.size(), "done", done));
        if (ctx.user != null) p.put("myRequest", Database.queryOne("SELECT status, created_at FROM project_join_requests WHERE project_id = ? AND user_id = ? ORDER BY id DESC LIMIT 1", id, ctx.user.id()));
        p.put("followers", Database.count("SELECT COUNT(*) FROM follows WHERE target_type = 'PROJECT' AND target_id = ?", id));
        p.put("iFollow", ctx.user != null && Database.count("SELECT COUNT(*) FROM follows WHERE user_id = ? AND target_type = 'PROJECT' AND target_id = ?", ctx.user.id(), id) > 0);
        p.put("related", Database.query("SELECT id, slug, title, image_url, year FROM projects WHERE is_published AND id <> ? AND category = ? ORDER BY sort_order, id LIMIT 3", id, p.get("category")));
        return Map.of("project", p);
    }

    static final RateLimiter JOIN_LIMIT = new RateLimiter(5, 60 * 60_000L);

    static Object joinProject(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        JOIN_LIMIT.check("join:" + u.id(), "Bạn gửi yêu cầu quá nhiều, thử lại sau");
        long id = ctx.idParam();
        Map<String, Object> p = Database.queryOne("SELECT title, recruiting, is_published, leader_user_id FROM projects WHERE id = ?", id);
        if (p == null || !Boolean.TRUE.equals(p.get("isPublished"))) throw ApiException.notFound("dự án");
        if (!Boolean.TRUE.equals(p.get("recruiting"))) throw ApiException.badRequest("Dự án hiện không nhận thêm người");
        if (Database.count("SELECT COUNT(*) FROM project_join_requests WHERE project_id = ? AND user_id = ? AND status = 'PENDING'", id, u.id()) > 0)
            throw ApiException.conflict("Bạn đã gửi yêu cầu, đang chờ trả lời");
        String msg = ctx.maxLen("message", "Lời nhắn", 1000);
        Map<String, Object> me = Database.queryOne("SELECT full_name, email FROM users WHERE id = ?", u.id());
        Database.insert("INSERT INTO project_join_requests(project_id, user_id, full_name, email, message) VALUES (?,?,?,?,?)", id, u.id(), me.get("fullName"), me.get("email"), msg);
        List<Long> to = new ArrayList<>(NotificationService.admins());
        if (p.get("leaderUserId") != null) to.add(((Number) p.get("leaderUserId")).longValue());
        NotificationService.notifyMany(to, "JOIN_REQUEST", u.fullName() + " muốn tham gia dự án " + p.get("title"), msg, "admin/du-an.html", u.id());
        ctx.status = 201;
        return Map.of("ok", true, "message", "Đã gửi yêu cầu tham gia. Leader dự án sẽ trả lời qua thông báo.");
    }

    static void requireProjectManager(AuthUser u, long projectId) {
        if (vn.metamindcrew.security.Permissions.allowed(u, "CONTENT_MANAGE")) return;
        if (Database.count("SELECT COUNT(*) FROM projects WHERE id = ? AND leader_user_id = ?", projectId, u.id()) > 0) return;
        throw ApiException.forbidden();
    }

    static Object joinRequests(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        requireProjectManager(u, ctx.idParam());
        return Map.of("requests", Database.query("SELECT id, user_id, full_name, email, message, status, created_at FROM project_join_requests WHERE project_id = ? ORDER BY status = 'PENDING' DESC, id DESC LIMIT 100", ctx.idParam()));
    }

    /** {accept: true|false, responsibility} – nhận thì tự thêm vào danh sách người tham gia. */
    static Object decideJoin(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> j = Database.queryOne("SELECT j.project_id, j.user_id, j.full_name, j.status, p.title FROM project_join_requests j JOIN projects p ON p.id = j.project_id WHERE j.id = ?", ctx.idParam());
        if (j == null) throw ApiException.notFound("yêu cầu");
        long pid = ((Number) j.get("projectId")).longValue();
        requireProjectManager(u, pid);
        if (!"PENDING".equals(j.get("status"))) throw ApiException.badRequest("Yêu cầu đã được xử lý");
        boolean ok = ctx.body().path("accept").asBoolean(false);
        Database.update("UPDATE project_join_requests SET status = ? WHERE id = ?", ok ? "ACCEPTED" : "DECLINED", ctx.idParam());
        if (ok) {
            String resp = ctx.maxLen("responsibility", "Vai trò", 200);
            Database.update("INSERT INTO project_members(project_id, member_id, member_name, responsibility, sort_order) VALUES (?, " +
                    "(SELECT id FROM members WHERE user_id = ? ORDER BY id LIMIT 1), ?, ?, (SELECT COALESCE(MAX(sort_order), 0) + 1 FROM project_members WHERE project_id = ?))",
                    pid, j.get("userId"), j.get("fullName"), resp == null ? "Thành viên" : resp, pid);
        }
        if (j.get("userId") != null) NotificationService.notify(((Number) j.get("userId")).longValue(), "GROUP",
                ok ? "Bạn đã được nhận vào dự án " + j.get("title") : "Dự án " + j.get("title") + " chưa nhận thêm người lần này",
                null, "du-an.html", u.id());
        AuditService.action(ctx, ok ? "JOIN_ACCEPT" : "JOIN_DECLINE", "PROJECT", pid, (ok ? "Nhận " : "Từ chối ") + j.get("fullName") + " vào dự án");
        return Map.of("ok", true);
    }

    // ---------------- Bảng việc dự án ----------------

    static Object tasks(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        requireProjectManager(u, ctx.idParam());
        return Map.of("tasks", Database.query("SELECT id, title, status, assignee_name, due_date, is_milestone, sort_order FROM project_tasks WHERE project_id = ? ORDER BY sort_order, id", ctx.idParam()));
    }

    static Object addTask(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long pid = ctx.idParam();
        requireProjectManager(u, pid);
        String title = ctx.required("title", "tên việc").trim();
        if (title.length() > 200) throw ApiException.badRequest("Tên việc tối đa 200 ký tự");
        if (Database.count("SELECT COUNT(*) FROM project_tasks WHERE project_id = ?", pid) >= 300) throw ApiException.badRequest("Mỗi dự án tối đa 300 việc");
        long id = Database.insert("INSERT INTO project_tasks(project_id, title, assignee_name, due_date, is_milestone, sort_order) VALUES (?,?,?,?,?, (SELECT COALESCE(MAX(sort_order), 0) + 1 FROM project_tasks WHERE project_id = ?))",
                pid, title, ctx.maxLen("assigneeName", "Người làm", 120), ctx.date("dueDate"), ctx.body().path("isMilestone").asBoolean(false), pid);
        ctx.status = 201;
        return Map.of("id", id);
    }

    static Object updateTask(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> t = Database.queryOne("SELECT project_id, status, title, is_milestone FROM project_tasks WHERE id = ?", ctx.idParam());
        if (t == null) throw ApiException.notFound("việc");
        requireProjectManager(u, ((Number) t.get("projectId")).longValue());
        String st = ctx.str("status");
        if ("DONE".equals(st) && !"DONE".equals(t.get("status")) && Boolean.TRUE.equals(t.get("isMilestone")))
            GrowthController.notifyProjectFollowers(((Number) t.get("projectId")).longValue(), "hoàn thành mốc " + t.get("title"), null, u.id());
        if (st != null && !st.matches("TODO|DOING|DONE")) throw ApiException.badRequest("Trạng thái không hợp lệ");
        String title = ctx.str("title");
        if (title != null && (title.isBlank() || title.length() > 200)) throw ApiException.badRequest("Tên việc 1–200 ký tự");
        Database.update("UPDATE project_tasks SET status = COALESCE(?, status), title = COALESCE(?, title), assignee_name = CASE WHEN ? THEN ? ELSE assignee_name END, " +
                        "due_date = CASE WHEN ? THEN ? ELSE due_date END, is_milestone = COALESCE(?, is_milestone), sort_order = COALESCE(?, sort_order), updated_at = NOW() WHERE id = ?",
                st, title, ctx.body().has("assigneeName"), ctx.maxLen("assigneeName", "Người làm", 120), ctx.body().has("dueDate"), ctx.date("dueDate"),
                ctx.bool("isMilestone"), ctx.integer("sortOrder"), ctx.idParam());
        return Map.of("ok", true);
    }

    static Object deleteTask(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> t = Database.queryOne("SELECT project_id FROM project_tasks WHERE id = ?", ctx.idParam());
        if (t == null) throw ApiException.notFound("việc");
        requireProjectManager(u, ((Number) t.get("projectId")).longValue());
        Database.update("DELETE FROM project_tasks WHERE id = ?", ctx.idParam());
        return Map.of("ok", true);
    }

    // ---------------- Thành viên ----------------

    static Object memberDetail(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        String slug = Objects.toString(ctx.pathParams.get("slug"), "");
        Map<String, Object> m = Database.queryOne("SELECT id, user_id, slug, full_name, position, short_bio, field, major, school, year_label, email, contact_extra, avatar_url, " +
                "experiences, achievements, certificates, is_key_member FROM members WHERE slug = ?", slug);
        if (m == null) throw ApiException.notFound("thành viên");
        long mid = ((Number) m.remove("id")).longValue();
        Object uid = m.remove("userId");
        m.put("projects", Database.query("SELECT p.id, p.slug, p.title, p.year, p.image_url, pm.responsibility FROM project_members pm JOIN projects p ON p.id = pm.project_id " +
                "WHERE p.is_published AND (pm.member_id = ? OR pm.member_name = ?) ORDER BY p.year DESC NULLS LAST, p.id", mid, m.get("fullName")));
        m.put("articles", Database.query("SELECT a.title, a.source, a.published_date, a.url FROM article_members am JOIN articles a ON a.id = am.article_id " +
                "WHERE am.member_id = ? AND a.status = 'APPROVED' ORDER BY a.published_date DESC NULLS LAST LIMIT 20", mid));
        if (uid != null) {
            long u = ((Number) uid).longValue();
            Map<String, Object> acc = Database.queryOne("SELECT username FROM users WHERE id = ? AND status = 'ACTIVE'", u);
            m.put("username", acc == null ? null : acc.get("username"));
            m.put("certificatesIssued", Database.query("SELECT code, title, issued_at FROM certificates WHERE user_id = ? AND NOT revoked ORDER BY issued_at DESC LIMIT 20", u));
            m.put("badges", CommunityService.badges(u));
            m.put("stats", Database.queryOne("SELECT (SELECT COUNT(*) FROM community_posts WHERE author_id = ? AND status = 'PUBLISHED') AS posts, " +
                    "(SELECT COUNT(*) FROM challenge_submissions WHERE user_id = ? AND score IS NOT NULL) AS challenges, " +
                    "(SELECT COUNT(*) FROM mentor_bookings WHERE mentor_id = ? AND status = 'DONE') AS mentoring", u, u, u));
        }
        return Map.of("member", m);
    }

    // ---------------- Ứng tuyển vào cộng đồng ----------------

    static final RateLimiter APPLY_LIMIT = new RateLimiter(5, 60 * 60_000L);

    static Object apply(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        APPLY_LIMIT.check("apply:" + ctx.clientIp(), "Bạn gửi đơn quá nhiều lần, thử lại sau 1 giờ");
        JsonNode b = ctx.body();
        if (!b.path("website").asText("").isEmpty()) return Map.of("ok", true, "message", "Đã nhận đơn");  // bẫy bot
        String name = LearnController.clean(b.path("fullName").asText(""), 120, "họ tên", true);
        String email = LearnController.clean(b.path("email").asText(""), 160, "email", true).toLowerCase(Locale.ROOT);
        if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw ApiException.badRequest("Email không hợp lệ");
        String phone = LearnController.clean(b.path("phone").asText(""), 20, "số điện thoại", false);
        if (phone != null && !phone.replaceAll("[\\s.-]", "").matches("^\\+?\\d{9,12}$")) throw ApiException.badRequest("Số điện thoại không hợp lệ");
        String school = LearnController.clean(b.path("school").asText(""), 160, "trường", true);
        String major = LearnController.clean(b.path("major").asText(""), 160, "ngành", false);
        String year = LearnController.clean(b.path("yearLabel").asText(""), 40, "năm học", false);
        String skills = LearnController.clean(b.path("skills").asText(""), 500, "kỹ năng", true);
        String interests = LearnController.clean(b.path("interests").asText(""), 500, "lĩnh vực quan tâm", false);
        String motivation = LearnController.clean(b.path("motivation").asText(""), 3000, "lý do tham gia", true);
        if (motivation.length() < 30) throw ApiException.badRequest("Hãy viết lý do tham gia ít nhất 30 ký tự");
        String portfolio = LearnController.url(b.path("portfolio").asText(""));
        if (!b.path("agree").asBoolean(false)) throw ApiException.badRequest("Vui lòng đồng ý để cộng đồng liên hệ qua email");
        if (Database.count("SELECT COUNT(*) FROM applications WHERE email = ? AND status = 'PENDING'", email) > 0) throw ApiException.conflict("Email này đã có đơn đang chờ duyệt");
        if (Database.count("SELECT COUNT(*) FROM users WHERE email = ?", email) > 0) throw ApiException.conflict("Email này đã có tài khoản. Hãy đăng nhập.");
        // AI chấm sơ bộ + gợi ý nhóm (có luật dự phòng)
        List<String> groups = new ArrayList<>();
        for (var g : Database.query("SELECT name FROM crew_groups ORDER BY name LIMIT 30")) groups.add((String) g.get("name"));
        Integer score = null; String note = null, group = null;
        JsonNode ai = AiAssist.on("ai_moderation") ? AiAssist.json("Bạn hỗ trợ ban tuyển thành viên cộng đồng sinh viên Meta-mind-crew. Đọc đơn ứng tuyển, chấm điểm phù hợp 0-100 " +
                "(nhiệt huyết, kỹ năng, mức độ cụ thể), nhận xét ngắn 1-2 câu tiếng Việt và chọn 1 nhóm phù hợp nhất trong danh sách (để trống nếu không có). " +
                "Trả JSON {\"score\":số,\"note\":\"...\",\"group\":\"...\"}.", "Các nhóm: " + groups + "\nĐơn: " + Json.write(Map.of("school", school, "major", Objects.toString(major, ""),
                "skills", skills, "interests", Objects.toString(interests, ""), "motivation", motivation)), null, "application", 300) : null;
        if (ai != null && ai.has("score")) {
            score = Math.max(0, Math.min(100, ai.path("score").asInt()));
            note = ai.path("note").asText(null);
            String gg = ai.path("group").asText("");
            if (groups.contains(gg)) group = gg;
        } else {
            int s = 40 + Math.min(30, motivation.length() / 20) + Math.min(20, skills.split("[,;]").length * 5) + (portfolio != null ? 10 : 0);
            score = Math.min(100, s);
            note = "Chấm theo luật: độ dài lý do, số kỹ năng" + (portfolio != null ? ", có portfolio" : "") + ".";
            String hay = (skills + " " + Objects.toString(interests, "")).toLowerCase(Locale.ROOT);
            for (String g : groups) for (String w : g.toLowerCase(Locale.ROOT).split("\\s+")) if (w.length() > 3 && hay.contains(w)) { group = g; break; }
        }
        long id = Database.insert("INSERT INTO applications(full_name, email, phone, school, major, year_label, skills, interests, motivation, portfolio, ai_score, ai_note, ai_group) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                name, email, phone, school, major, year, skills, interests, motivation, portfolio, score, note == null ? null : NotificationService.snippet(note, 1000), group);
        NotificationService.notifyMany(NotificationService.admins(), "APPLICATION", "Đơn ứng tuyển mới: " + name, school + " · điểm sơ bộ " + score, "admin/ung-tuyen.html", null);
        ctx.status = 201;
        return Map.of("ok", true, "id", id, "message", "Đã gửi đơn! Ban điều phối sẽ xem và trả lời qua email trong vài ngày.");
    }

    static Object applications(Ctx ctx) {
        ctx.requirePermission("STAFF_MANAGEMENT");
        String st = Objects.toString(ctx.q("status"), "PENDING");
        if (!st.matches("PENDING|APPROVED|REJECTED|ALL")) st = "PENDING";
        return Map.of("applications", Database.query("SELECT a.*, r.full_name AS reviewer_name FROM applications a LEFT JOIN users r ON r.id = a.reviewed_by " +
                        ("ALL".equals(st) ? "" : "WHERE a.status = ? ") + "ORDER BY a.created_at DESC LIMIT 200", "ALL".equals(st) ? new Object[0] : new Object[]{st}),
                "counts", Database.query("SELECT status, COUNT(*) AS n FROM applications GROUP BY status"));
    }

    /** Duyệt: tạo tài khoản thành viên với mật khẩu tạm (bắt đổi lần đầu), thêm vào nhóm nếu chọn, gửi email nếu có cấu hình. */
    static Object approve(Ctx ctx) {
        AuthUser u = ctx.requirePermission("STAFF_MANAGEMENT");
        long id = ctx.idParam();
        Map<String, Object> a = Database.queryOne("SELECT * FROM applications WHERE id = ?", id);
        if (a == null) throw ApiException.notFound("đơn");
        if (!"PENDING".equals(a.get("status"))) throw ApiException.badRequest("Đơn đã được xử lý");
        String email = (String) a.get("email");
        if (Database.count("SELECT COUNT(*) FROM users WHERE email = ?", email) > 0) throw ApiException.conflict("Email đã có tài khoản");
        String base = ContentAdminController.slugify(email.split("@")[0]).replace("-", "_");
        if (base.length() < 4) base = base + "_mmc";
        if (base.length() > 24) base = base.substring(0, 24);
        String username = base; int k = 2;
        while (Database.count("SELECT COUNT(*) FROM users WHERE username = ?", username) > 0) username = base + (k++);
        String pw = "Mmc" + Long.toString(Math.abs(new java.security.SecureRandom().nextLong()), 36).substring(0, 7) + "9";
        String finalUsername = username;
        long uid = Database.tx(() -> {
            long nid = Database.insert("INSERT INTO users(full_name, username, email, password_hash, role, status, school, major, must_change_pw, password_changed_at) VALUES (?,?,?,?, 'MEMBER', 'ACTIVE', ?, ?, TRUE, NOW())",
                    a.get("fullName"), finalUsername, email, PasswordHasher.hash(pw), a.get("school"), a.get("major"));
            Database.update("UPDATE applications SET status = 'APPROVED', user_id = ?, reviewed_by = ?, review_note = ? WHERE id = ?", nid, u.id(), ctx.maxLen("note", "Ghi chú", 500), id);
            Integer gid = ctx.integer("groupId");
            if (gid != null) Database.update("INSERT INTO group_members(group_id, user_id) VALUES (?,?) ON CONFLICT DO NOTHING", gid, nid);
            return nid;
        });
        boolean mailed = false;
        if (MailService.enabled()) {
            mailed = MailService.send(email, "Chào mừng bạn đến Meta-mind-crew!",
                    "<p>Chào " + MailService.esc((String) a.get("fullName")) + ",</p><p>Đơn ứng tuyển của bạn đã được duyệt. Tài khoản của bạn:</p>" +
                    "<p>Tên đăng nhập: <b>" + finalUsername + "</b><br>Mật khẩu tạm: <b>" + pw + "</b></p><p>Hãy đăng nhập tại <a href=\"" + MailService.siteUrl() + "/dang-nhap.html\">Meta-mind-crew</a> và đổi mật khẩu ngay.</p>");
        }
        AuditService.action(ctx, "APPLICATION_APPROVE", "USER", uid, Map.of("username", finalUsername), "Duyệt đơn ứng tuyển, tạo tài khoản @" + finalUsername);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true); out.put("username", finalUsername); out.put("mailed", mailed);
        if (!mailed) out.put("password", pw);   // chưa gửi được email: Admin tự chuyển mật khẩu tạm
        return out;
    }

    static Object reject(Ctx ctx) {
        AuthUser u = ctx.requirePermission("STAFF_MANAGEMENT");
        long id = ctx.idParam();
        Map<String, Object> a = Database.queryOne("SELECT full_name, email, status FROM applications WHERE id = ?", id);
        if (a == null) throw ApiException.notFound("đơn");
        if (!"PENDING".equals(a.get("status"))) throw ApiException.badRequest("Đơn đã được xử lý");
        String note = ctx.maxLen("note", "Lý do", 500);
        Database.update("UPDATE applications SET status = 'REJECTED', reviewed_by = ?, review_note = ? WHERE id = ?", u.id(), note, id);
        if (MailService.enabled() && ctx.body().path("notify").asBoolean(false)) {
            MailService.sendAsync((String) a.get("email"), "Kết quả ứng tuyển Meta-mind-crew", "<p>Chào " + MailService.esc((String) a.get("fullName")) +
                    ",</p><p>Cảm ơn bạn đã quan tâm. Đợt này ban điều phối chưa nhận thêm thành viên phù hợp với đơn của bạn." +
                    (note == null ? "" : " Góp ý: " + MailService.esc(note)) + "</p><p>Hẹn gặp bạn ở các sự kiện mở của cộng đồng!</p>");
        }
        AuditService.action(ctx, "APPLICATION_REJECT", "APPLICATION", id, "Từ chối đơn ứng tuyển của " + a.get("fullName"));
        return Map.of("ok", true);
    }

    // ---------------- Chia sẻ có ảnh xem trước + sitemap ----------------

    static String h(Object s) {
        return s == null ? "" : String.valueOf(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static String apiBase(Ctx ctx) {
        String host = ctx.ex.getRequestHeaders().getFirst("Host");
        String proto = Objects.toString(ctx.ex.getRequestHeaders().getFirst("X-Forwarded-Proto"), "http");
        return host == null ? "" : proto + "://" + host;
    }

    /** Trang HTML nhỏ có thẻ Open Graph cho Facebook/Zalo, rồi chuyển người xem sang trang thật. */
    static Object share(Ctx ctx, String kind) {
        String slug = Objects.toString(ctx.pathParams.get("slug"), "");
        String site = MailService.siteUrl();
        String title, desc, img, target;
        if ("du-an".equals(kind)) {
            Map<String, Object> p = findProject(slug, true);
            title = (String) p.get("title");
            desc = Objects.toString(p.get("description"), "Dự án của cộng đồng sinh viên Meta-mind-crew");
            img = (String) p.get("imageUrl");
            target = site + "/du-an/" + Objects.toString(p.get("slug"), String.valueOf(p.get("id")));
        } else {
            Map<String, Object> m = Database.queryOne("SELECT full_name, position, short_bio, avatar_url, slug FROM members WHERE slug = ?", slug);
            if (m == null) throw ApiException.notFound("thành viên");
            title = m.get("fullName") + (m.get("position") != null ? " – " + m.get("position") : "");
            desc = Objects.toString(m.get("shortBio"), "Thành viên cộng đồng sinh viên Meta-mind-crew");
            img = (String) m.get("avatarUrl");
            target = site + "/thanh-vien/" + m.get("slug");
        }
        if (img == null) img = site + "/assets/img/logo-mmc-512.jpg";
        else if (img.startsWith("/api/")) img = apiBase(ctx) + img;
        else if (!img.startsWith("http")) img = site + "/" + img;
        if (desc.length() > 200) desc = desc.substring(0, 197) + "…";
        String html = "<!DOCTYPE html><html lang=\"vi\"><head><meta charset=\"UTF-8\"><title>" + h(title) + " – Meta-mind-crew</title>" +
                "<meta name=\"description\" content=\"" + h(desc) + "\"><link rel=\"canonical\" href=\"" + h(target) + "\">" +
                "<meta property=\"og:type\" content=\"website\"><meta property=\"og:site_name\" content=\"Meta-mind-crew\">" +
                "<meta property=\"og:title\" content=\"" + h(title) + "\"><meta property=\"og:description\" content=\"" + h(desc) + "\">" +
                "<meta property=\"og:image\" content=\"" + h(img) + "\"><meta property=\"og:url\" content=\"" + h(target) + "\">" +
                "<meta name=\"twitter:card\" content=\"summary_large_image\"><meta http-equiv=\"refresh\" content=\"0; url=" + h(target) + "\"></head>" +
                "<body><p><a href=\"" + h(target) + "\">" + h(title) + "</a></p></body></html>";
        return new HttpApp.RawResponse("text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8), Map.of("Cache-Control", "public, max-age=600"));
    }

    static Object sitemap(Ctx ctx) {
        String site = MailService.siteUrl();
        StringBuilder b = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        for (String p : List.of("", "gioi-thieu.html", "du-an.html", "bai-bao.html", "su-kien.html", "lien-he.html", "ung-tuyen.html", "dang-ky.html"))
            b.append("<url><loc>").append(h(site + "/" + p)).append("</loc></url>\n");
        for (var p : Database.query("SELECT slug, updated_at FROM projects WHERE is_published AND slug IS NOT NULL"))
            b.append("<url><loc>").append(h(site + "/du-an/" + p.get("slug"))).append("</loc><lastmod>").append(String.valueOf(p.get("updatedAt")).substring(0, 10)).append("</lastmod></url>\n");
        for (var m : Database.query("SELECT slug FROM members WHERE slug IS NOT NULL"))
            b.append("<url><loc>").append(h(site + "/thanh-vien/" + m.get("slug"))).append("</loc></url>\n");
        b.append("</urlset>\n");
        return new HttpApp.RawResponse("application/xml; charset=utf-8", b.toString().getBytes(StandardCharsets.UTF_8), Map.of("Cache-Control", "public, max-age=3600"));
    }
}
