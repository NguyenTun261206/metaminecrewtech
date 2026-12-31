package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.service.*;

import java.security.SecureRandom;
import java.util.*;

/**
 * v10 – Giữ chân thành viên: theo dõi người/dự án, trang cá nhân tùy chỉnh, tạo CV từ hồ sơ,
 * vé sự kiện có mã QR (quét để điểm danh), gửi và bình chọn ý tưởng.
 */
public final class GrowthController {
    private GrowthController() {}

    public static void register(Router r) {
        r.post("/api/follows", GrowthController::toggleFollow);
        r.get("/api/follows", GrowthController::myFollows);
        r.put("/api/me/page", GrowthController::savePage);
        r.get("/api/me/cv", ctx -> cvOf(ctx.requireUser().id(), true));
        r.put("/api/me/cv", GrowthController::saveCv);
        r.post("/api/me/cv/ai", GrowthController::cvAi);
        r.get("/api/cv/{username}", GrowthController::viewCv);
        r.get("/api/me/tickets", GrowthController::myTickets);
        r.get("/api/admin/tickets/{code}", GrowthController::ticketInfo);
        r.post("/api/admin/tickets/checkin", GrowthController::checkIn);
        r.get("/api/ideas", GrowthController::ideas);
        r.post("/api/ideas", ctx -> { vn.metamindcrew.service.EmailVerifyService.require(ctx.requireUser(), "gửi ý tưởng"); return createIdea(ctx); });
        r.post("/api/ideas/{id}/vote", GrowthController::vote);
        r.delete("/api/ideas/{id}", GrowthController::deleteIdea);
        r.post("/api/admin/ideas/{id}/status", GrowthController::ideaStatus);
        r.post("/api/admin/ideas/{id}/convert", GrowthController::convertIdea);
        r.post("/api/ideas/ai", GrowthController::ideaAi);
    }

    static final SecureRandom RNG = new SecureRandom();

    static String clean(String s, int max, String label, boolean required) {
        return LearnController.clean(s, max, label, required);
    }

    // ================= Theo dõi =================

    static Object toggleFollow(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        String type = Objects.toString(ctx.str("type"), "").toUpperCase(Locale.ROOT);
        long id = ctx.body().path("id").asLong(0);
        if (!type.equals("USER") && !type.equals("PROJECT")) throw ApiException.badRequest("Chỉ theo dõi được người hoặc dự án");
        if (type.equals("USER")) {
            if (id == u.id()) throw ApiException.badRequest("Bạn không cần tự theo dõi mình");
            if (Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND status = 'ACTIVE'", id) == 0) throw ApiException.notFound("thành viên");
        } else if (Database.count("SELECT COUNT(*) FROM projects WHERE id = ? AND is_published", id) == 0) throw ApiException.notFound("dự án");
        boolean now;
        if (Database.update("DELETE FROM follows WHERE user_id = ? AND target_type = ? AND target_id = ?", u.id(), type, id) > 0) now = false;
        else {
            if (Database.count("SELECT COUNT(*) FROM follows WHERE user_id = ?", u.id()) >= 500) throw ApiException.badRequest("Bạn đã theo dõi tối đa 500 người/dự án");
            Database.update("INSERT INTO follows(user_id, target_type, target_id) VALUES (?,?,?) ON CONFLICT DO NOTHING", u.id(), type, id);
            now = true;
            if (type.equals("USER") && Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'FOLLOW' AND actor_id = ? AND created_at > NOW() - INTERVAL '7 days'", id, u.id()) == 0)
                NotificationService.notify(id, "FOLLOW", u.fullName() + " bắt đầu theo dõi bạn", null, "ho-so.html?u=" + Database.queryOne("SELECT username FROM users WHERE id = ?", u.id()).get("username"), u.id());
        }
        long n = Database.count("SELECT COUNT(*) FROM follows WHERE target_type = ? AND target_id = ?", type, id);
        return Map.of("following", now, "followers", n);
    }

    static Object myFollows(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of(
                "users", Database.query("SELECT x.id, x.username, x.full_name, " + CommunityService.AVATAR_SQL.replace("u.", "x.") + " AS avatar FROM follows f JOIN users x ON x.id = f.target_id " +
                        "WHERE f.user_id = ? AND f.target_type = 'USER' AND x.status = 'ACTIVE' ORDER BY f.created_at DESC", u.id()),
                "projects", Database.query("SELECT p.id, p.title, p.slug FROM follows f JOIN projects p ON p.id = f.target_id WHERE f.user_id = ? AND f.target_type = 'PROJECT' ORDER BY f.created_at DESC", u.id()),
                "followers", Database.count("SELECT COUNT(*) FROM follows WHERE target_type = 'USER' AND target_id = ?", u.id()));
    }

    /** Báo người theo dõi dự án (gọi khi dự án có cập nhật). */
    public static void notifyProjectFollowers(long projectId, String title, String body, Long actor) {
        try {
            Map<String, Object> p = Database.queryOne("SELECT slug, title FROM projects WHERE id = ?", projectId);
            if (p == null) return;
            List<Long> ids = new ArrayList<>();
            for (var r : Database.query("SELECT user_id FROM follows WHERE target_type = 'PROJECT' AND target_id = ? LIMIT 1000", projectId)) ids.add(((Number) r.get("userId")).longValue());
            String link = p.get("slug") != null ? "du-an/" + p.get("slug") : "du-an-chi-tiet.html?id=" + projectId;
            NotificationService.notifyMany(ids, "FOLLOW_PROJECT", "Dự án " + p.get("title") + ": " + title, body, link, actor);
        } catch (Exception ignored) { }
    }

    // ================= Trang cá nhân tùy chỉnh =================

    static final List<String> SOCIALS = List.of("facebook", "github", "linkedin", "tiktok", "youtube", "website");

    static Object savePage(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        JsonNode b = ctx.body();
        String cover = b.path("coverUrl").asText("").trim();
        if (!cover.isEmpty() && !cover.matches("^(/api/media/\\d+|https://[^\\s\"'<>]{5,490})$")) throw ApiException.badRequest("Ảnh bìa không hợp lệ");
        String bio = clean(b.path("bioLong").asText(null), 3000, "giới thiệu", false);
        if (bio != null && AiAssist.bad(bio)) throw ApiException.badRequest("Phần giới thiệu có từ ngữ không phù hợp");
        ArrayNode skills = Json.M.createArrayNode();
        for (JsonNode s : b.path("skills")) {
            String name = s.path("name").asText("").trim();
            if (name.isEmpty()) continue;
            if (name.length() > 40) throw ApiException.badRequest("Tên kỹ năng tối đa 40 ký tự");
            int lv = Math.max(1, Math.min(5, s.path("level").asInt(3)));
            ObjectNode o = skills.addObject();
            o.put("name", name);
            o.put("level", lv);
            if (skills.size() >= 20) break;
        }
        ObjectNode soc = Json.obj();
        for (String k : SOCIALS) {
            String v = b.path("socials").path(k).asText("").trim();
            if (v.isEmpty()) continue;
            if (!v.matches("^https?://[^\\s\"'<>]{3,300}$")) throw ApiException.badRequest("Liên kết " + k + " cần bắt đầu bằng https://");
            soc.put(k, v);
        }
        Long pin = b.hasNonNull("pinnedPostId") && b.path("pinnedPostId").asLong() > 0 ? b.path("pinnedPostId").asLong() : null;
        if (pin != null && Database.count("SELECT COUNT(*) FROM community_posts WHERE id = ? AND author_id = ? AND status = 'PUBLISHED'", pin, u.id()) == 0)
            throw ApiException.badRequest("Chỉ ghim được bài đã đăng của chính bạn");
        Database.update("UPDATE users SET cover_url = ?, bio_long = ?, skills_json = ?::jsonb, socials = ?::jsonb, pinned_post_id = ?, updated_at = NOW() WHERE id = ?",
                cover.isEmpty() ? null : cover, bio, skills.toString(), soc.toString(), pin, u.id());
        return Map.of("ok", true, "message", "Đã lưu trang cá nhân");
    }

    // ================= CV =================

    /** Gom dữ liệu CV: thông tin tài khoản + phần tự viết + hoạt động thật trên web. */
    static Map<String, Object> cvOf(long uid, boolean self) {
        Map<String, Object> u = Database.queryOne("SELECT id, username, full_name, email, school, major, cv, cv_public, skills_json, socials, " +
                CommunityService.AVATAR_SQL + " AS avatar FROM users u WHERE id = ? AND status = 'ACTIVE'", uid);
        if (u == null) throw ApiException.notFound("thành viên");
        JsonNode cv = u.get("cv") instanceof JsonNode j ? j : Json.obj();
        Map<String, Object> m = Database.queryOne("SELECT position, short_bio, field, major, school, year_label, experiences, achievements, certificates FROM members WHERE user_id = ? ORDER BY id LIMIT 1", uid);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("user", Map.of("fullName", u.get("fullName"), "username", u.get("username"), "avatar", Objects.toString(u.get("avatar"), ""),
                "school", Objects.toString(m != null && m.get("school") != null ? m.get("school") : u.get("school"), ""),
                "major", Objects.toString(m != null && m.get("major") != null ? m.get("major") : u.get("major"), ""),
                "yearLabel", m == null ? "" : Objects.toString(m.get("yearLabel"), ""),
                "email", cv.path("showEmail").asBoolean(true) || self ? Objects.toString(u.get("email"), "") : ""));
        out.put("cv", cv);
        out.put("isPublic", Boolean.TRUE.equals(u.get("cvPublic")));
        out.put("skills", u.get("skillsJson") == null ? Json.M.createArrayNode() : u.get("skillsJson"));
        out.put("socials", u.get("socials") == null ? Json.obj() : u.get("socials"));
        out.put("profile", m == null ? Map.of() : m);
        out.put("projects", Database.query("SELECT DISTINCT p.id, p.title, p.year, p.description, pm.responsibility AS role_label FROM projects p JOIN project_members pm ON pm.project_id = p.id " +
                "LEFT JOIN members mm ON mm.id = pm.member_id WHERE p.is_published AND mm.user_id = ? UNION " +
                "SELECT p.id, p.title, p.year, p.description, 'Trưởng dự án' FROM projects p WHERE p.is_published AND p.leader_user_id = ? ORDER BY year DESC NULLS LAST LIMIT 12", uid, uid));
        out.put("certificates", Database.query("SELECT code, title, detail, issued_at FROM certificates WHERE user_id = ? AND NOT revoked ORDER BY issued_at DESC LIMIT 20", uid));
        out.put("challenges", Database.query("SELECT c.title, s.score, c.max_score FROM challenge_submissions s JOIN challenges c ON c.id = s.challenge_id WHERE s.user_id = ? AND s.score IS NOT NULL ORDER BY s.score DESC LIMIT 6", uid));
        out.put("courses", Database.query("SELECT c.title FROM courses c WHERE EXISTS (SELECT 1 FROM course_lessons l WHERE l.course_id = c.id) AND NOT EXISTS (SELECT 1 FROM course_lessons l WHERE l.course_id = c.id " +
                "AND NOT EXISTS (SELECT 1 FROM course_progress p WHERE p.lesson_id = l.id AND p.user_id = ?)) LIMIT 10", uid));
        out.put("events", Database.query("SELECT e.title, e.event_date FROM event_registrations r JOIN events e ON e.id = r.event_id WHERE r.user_id = ? AND (r.checked_in_at IS NOT NULL OR EXISTS " +
                "(SELECT 1 FROM attendance_records a JOIN attendance_sessions s ON s.id = a.session_id WHERE s.event_id = e.id AND a.user_id = ?)) ORDER BY e.event_date DESC LIMIT 10", uid, uid));
        out.put("mentorSessions", Database.count("SELECT COUNT(*) FROM mentor_bookings WHERE mentor_id = ? AND status = 'DONE'", uid));
        out.put("community", Database.queryOne("SELECT (SELECT COUNT(*) FROM community_posts WHERE author_id = ? AND status = 'PUBLISHED') AS posts, " +
                "(SELECT COUNT(*) FROM community_posts p JOIN community_comments c ON c.id = p.solved_comment_id WHERE c.author_id = ?) AS solved", uid, uid));
        out.put("groups", Database.query("SELECT g.name, gm.role_label FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = ?", uid));
        return out;
    }

    static Object saveCv(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        JsonNode b = ctx.body();
        ObjectNode cv = Json.obj();
        cv.put("headline", Objects.toString(clean(b.path("headline").asText(null), 120, "chức danh", false), ""));
        cv.put("summary", Objects.toString(clean(b.path("summary").asText(null), 1500, "giới thiệu", false), ""));
        cv.put("phone", Objects.toString(clean(b.path("phone").asText(null), 20, "số điện thoại", false), ""));
        cv.put("address", Objects.toString(clean(b.path("address").asText(null), 120, "địa chỉ", false), ""));
        cv.put("showEmail", b.path("showEmail").asBoolean(true));
        String tpl = b.path("template").asText("classic");
        cv.put("template", Set.of("classic", "modern", "compact").contains(tpl) ? tpl : "classic");
        ArrayNode exp = cv.putArray("experiences");
        for (JsonNode e : b.path("experiences")) {
            String title = e.path("title").asText("").trim();
            if (title.isEmpty()) continue;
            ObjectNode o = exp.addObject();
            o.put("title", clean(title, 120, "vị trí", true));
            o.put("org", Objects.toString(clean(e.path("org").asText(null), 120, "nơi làm", false), ""));
            o.put("time", Objects.toString(clean(e.path("time").asText(null), 40, "thời gian", false), ""));
            o.put("desc", Objects.toString(clean(e.path("desc").asText(null), 600, "mô tả", false), ""));
            if (exp.size() >= 10) break;
        }
        ArrayNode hide = cv.putArray("hide");
        for (JsonNode h : b.path("hide")) if (h.asText().matches("^[a-zA-Z]{2,20}$")) hide.add(h.asText());
        Database.update("UPDATE users SET cv = ?::jsonb, cv_public = ? WHERE id = ?", cv.toString(), b.path("isPublic").asBoolean(false), u.id());
        return Map.of("ok", true, "message", "Đã lưu CV");
    }

    static Object cvAi(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        if (!AiService.available()) throw ApiException.badRequest(AiAssist.NO_AI);
        Map<String, Object> d = cvOf(u.id(), true);
        String data = Json.write(d);
        if (data.length() > 6000) data = data.substring(0, 6000);
        JsonNode j = AiAssist.json("Bạn viết CV tiếng Việt cho sinh viên. Chỉ dùng dữ liệu được cho, không bịa thành tích, số liệu, nơi làm. " +
                        "Trả JSON {\"headline\": chức danh ngắn <= 8 từ, \"summary\": đoạn giới thiệu 3-4 câu ngôi thứ nhất}.",
                "Dữ liệu:\n" + data, u, "cv", 500);
        if (j == null) throw new ApiException(502, "AI đang bận, hãy thử lại sau");
        return Map.of("headline", j.path("headline").asText(""), "summary", j.path("summary").asText(""));
    }

    static Object viewCv(Ctx ctx) {
        AuthUser me = ctx.requireUser();
        Map<String, Object> t = Database.queryOne("SELECT id, cv_public FROM users WHERE username = ? AND status = 'ACTIVE'", ctx.pathParams.get("username").toLowerCase(Locale.ROOT));
        if (t == null) throw ApiException.notFound("CV");
        long uid = ((Number) t.get("id")).longValue();
        boolean ok = uid == me.id() || Boolean.TRUE.equals(t.get("cvPublic")) || me.isStaff()
                || Database.count("SELECT COUNT(*) FROM job_applications a JOIN jobs j ON j.id = a.job_id WHERE a.user_id = ? AND j.posted_by = ?", uid, me.id()) > 0;
        if (!ok) throw new ApiException(403, "Người này chưa chia sẻ CV");
        return cvOf(uid, uid == me.id());
    }

    // ================= Vé QR sự kiện =================

    static String newTicket() {
        String abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder("V");
        for (int i = 0; i < 9; i++) sb.append(abc.charAt(RNG.nextInt(abc.length())));
        return sb.toString();
    }

    /** Bảo đảm lượt đăng ký có mã vé (tạo khi chưa có). */
    public static String ensureTicket(long regId) {
        Map<String, Object> r = Database.queryOne("SELECT ticket_code FROM event_registrations WHERE id = ?", regId);
        if (r == null) return null;
        if (r.get("ticketCode") != null) return (String) r.get("ticketCode");
        for (int i = 0; i < 5; i++) {
            String code = newTicket();
            try {
                if (Database.update("UPDATE event_registrations SET ticket_code = ? WHERE id = ? AND ticket_code IS NULL", code, regId) > 0) return code;
                return (String) Database.queryOne("SELECT ticket_code FROM event_registrations WHERE id = ?", regId).get("ticketCode");
            } catch (Database.DbException e) {
                if (!e.isUniqueViolation()) throw e;
            }
        }
        return null;
    }

    static Object myTickets(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        List<Map<String, Object>> list = Database.query("SELECT r.id, r.ticket_code, r.checked_in_at, r.created_at, e.id AS event_id, e.title, e.event_date, e.start_time, e.location, e.is_online, e.meet_link " +
                "FROM event_registrations r JOIN events e ON e.id = r.event_id WHERE r.user_id = ? ORDER BY e.event_date DESC LIMIT 50", u.id());
        for (var r : list) {
            if (r.get("ticketCode") == null) r.put("ticketCode", ensureTicket(((Number) r.get("id")).longValue()));
            boolean past = java.time.LocalDate.parse(String.valueOf(r.get("eventDate"))).isBefore(java.time.LocalDate.now(DashboardController.zone()));
            r.put("past", past);
            if (!Boolean.TRUE.equals(r.get("isOnline")) || past) r.remove("meetLink");
        }
        return Map.of("tickets", list);
    }

    static Map<String, Object> ticket(String code) {
        code = Objects.toString(code, "").trim().toUpperCase(Locale.ROOT);
        if (code.startsWith("MMC:")) code = code.substring(4);
        if (!code.matches("^V[A-Z0-9]{9}$")) throw ApiException.badRequest("Mã vé không hợp lệ");
        Map<String, Object> t = Database.queryOne("SELECT r.id, r.ticket_code, r.full_name, r.school, r.user_id, r.checked_in_at, e.id AS event_id, e.title, e.event_date, " +
                "c.full_name AS checked_by FROM event_registrations r JOIN events e ON e.id = r.event_id LEFT JOIN users c ON c.id = r.checked_in_by WHERE r.ticket_code = ?", code);
        if (t == null) throw ApiException.notFound("vé");
        return t;
    }

    static Object ticketInfo(Ctx ctx) {
        ctx.requirePermission("EVENT_MANAGE");
        return ticket(ctx.pathParams.get("code"));
    }

    static Object checkIn(Ctx ctx) {
        AuthUser by = ctx.requirePermission("EVENT_MANAGE");
        Map<String, Object> t = ticket(ctx.str("code"));
        Long expect = ctx.body().hasNonNull("eventId") ? ctx.body().path("eventId").asLong() : null;
        if (expect != null && expect > 0 && expect != ((Number) t.get("eventId")).longValue())
            throw new ApiException(409, "Vé này của sự kiện khác: " + t.get("title"));
        Map<String, Object> out = new LinkedHashMap<>(t);
        if (t.get("checkedInAt") != null) {
            out.put("already", true);
            out.put("message", t.get("fullName") + " đã điểm danh trước đó");
            return out;
        }
        Database.update("UPDATE event_registrations SET checked_in_at = NOW(), checked_in_by = ? WHERE id = ?", by.id(), t.get("id"));
        out.put("already", false);
        out.put("message", "Đã điểm danh: " + t.get("fullName"));
        if (t.get("userId") != null) {
            long uid = ((Number) t.get("userId")).longValue();
            Map<String, Object> e = Database.queryOne("SELECT certificate_enabled FROM events WHERE id = ?", t.get("eventId"));
            if (e != null && Boolean.TRUE.equals(e.get("certificateEnabled"))) out.put("certificate", CertificateService.issueForEvent(((Number) t.get("eventId")).longValue(), uid, null, by.id()));
            NotificationService.notify(uid, "TICKET", "Bạn đã điểm danh tại " + t.get("title"), "Cảm ơn bạn đã tham gia!", "tai-khoan.html#su-kien", by.id());
        }
        AuditService.action(ctx, "TICKET_CHECKIN", "EVENT", ((Number) t.get("eventId")).longValue(), "Quét vé " + t.get("ticketCode") + " của " + t.get("fullName"));
        return out;
    }

    // ================= Ý tưởng =================

    static final Map<String, String> IDEA_KIND = new LinkedHashMap<>();
    static final Map<String, String> IDEA_STATUS = new LinkedHashMap<>();
    static {
        IDEA_KIND.put("PROJECT", "Dự án");
        IDEA_KIND.put("EVENT", "Sự kiện");
        IDEA_KIND.put("WEB", "Cải tiến web");
        IDEA_KIND.put("OTHER", "Khác");
        IDEA_STATUS.put("OPEN", "Đang bình chọn");
        IDEA_STATUS.put("PLANNED", "Đã lên kế hoạch");
        IDEA_STATUS.put("CONVERTED", "Đã thành dự án");
        IDEA_STATUS.put("DONE", "Đã làm");
        IDEA_STATUS.put("REJECTED", "Chưa phù hợp");
    }

    static Object ideas(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String sort = "new".equals(ctx.q("sort")) ? "i.created_at DESC" : "votes DESC, i.created_at DESC";
        List<Object> args = new ArrayList<>();
        args.add(u.id());
        String where = "TRUE";
        String kind = ctx.q("kind");
        if (kind != null && IDEA_KIND.containsKey(kind)) { where += " AND i.kind = ?"; args.add(kind); }
        String st = ctx.q("status");
        if (st != null && IDEA_STATUS.containsKey(st)) { where += " AND i.status = ?"; args.add(st); }
        List<Map<String, Object>> list = Database.query("SELECT i.id, i.title, i.body, i.kind, i.status, i.admin_note, i.project_id, i.created_at, i.author_id, x.full_name AS author_name, x.username AS author_username, " +
                "(SELECT COUNT(*) FROM idea_votes v WHERE v.idea_id = i.id) AS votes, EXISTS (SELECT 1 FROM idea_votes v WHERE v.idea_id = i.id AND v.user_id = ?) AS voted, " +
                "(SELECT slug FROM projects p WHERE p.id = i.project_id) AS project_slug " +
                "FROM ideas i LEFT JOIN users x ON x.id = i.author_id WHERE " + where + " ORDER BY " + sort + " LIMIT 100", args.toArray());
        for (var i : list) {
            i.put("kindLabel", IDEA_KIND.get(String.valueOf(i.get("kind"))));
            i.put("statusLabel", IDEA_STATUS.get(String.valueOf(i.get("status"))));
            i.put("mine", i.get("authorId") != null && ((Number) i.get("authorId")).longValue() == u.id());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ideas", list);
        out.put("kinds", IDEA_KIND);
        out.put("statuses", IDEA_STATUS);
        out.put("canManage", ctx.can("CONTENT_MANAGE"));
        return out;
    }

    static Object createIdea(Ctx ctx) {
        CommunityService.requireActive(ctx);
        CommunityService.requireCanPost(ctx.user);
        AuthUser u = ctx.user;
        String title = clean(ctx.str("title"), 160, "tên ý tưởng", true);
        String body = clean(ctx.str("body"), 3000, "mô tả", true);
        String kind = Objects.toString(ctx.str("kind"), "PROJECT");
        if (!IDEA_KIND.containsKey(kind)) kind = "OTHER";
        if (AiAssist.bad(title + " " + body)) throw ApiException.badRequest("Nội dung có từ ngữ không phù hợp");
        if (Database.count("SELECT COUNT(*) FROM ideas WHERE author_id = ? AND created_at > NOW() - INTERVAL '1 day'", u.id()) >= 5) throw ApiException.badRequest("Mỗi ngày gửi tối đa 5 ý tưởng");
        long id = Database.insert("INSERT INTO ideas(author_id, title, body, kind) VALUES (?,?,?,?)", u.id(), title, body, kind);
        Database.update("INSERT INTO idea_votes(idea_id, user_id) VALUES (?, ?) ON CONFLICT DO NOTHING", id, u.id());
        ctx.status = 201;
        return Map.of("id", id, "message", "Đã gửi ý tưởng. Mọi người bình chọn càng nhiều, Admin càng sớm xem xét.");
    }

    static Object vote(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        Map<String, Object> i = Database.queryOne("SELECT status, author_id, title FROM ideas WHERE id = ?", id);
        if (i == null) throw ApiException.notFound("ý tưởng");
        boolean voted;
        if (Database.update("DELETE FROM idea_votes WHERE idea_id = ? AND user_id = ?", id, u.id()) > 0) voted = false;
        else {
            if (!"OPEN".equals(i.get("status")) && !"PLANNED".equals(i.get("status"))) throw ApiException.badRequest("Ý tưởng này đã đóng bình chọn");
            Database.update("INSERT INTO idea_votes(idea_id, user_id) VALUES (?, ?) ON CONFLICT DO NOTHING", id, u.id());
            voted = true;
        }
        long n = Database.count("SELECT COUNT(*) FROM idea_votes WHERE idea_id = ?", id);
        if (voted && (n == 10 || n == 25 || n == 50)) {
            NotificationService.notifyMany(NotificationService.admins(), "IDEA", "Ý tưởng \"" + i.get("title") + "\" đã có " + n + " lượt bình chọn", null, "y-tuong.html", null);
            if (i.get("authorId") != null) NotificationService.notify(((Number) i.get("authorId")).longValue(), "IDEA", "Ý tưởng của bạn đã có " + n + " lượt bình chọn", NotificationService.snippet((String) i.get("title"), 120), "y-tuong.html", null);
        }
        return Map.of("voted", voted, "votes", n);
    }

    static Object deleteIdea(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> i = Database.queryOne("SELECT author_id, title FROM ideas WHERE id = ?", ctx.idParam());
        if (i == null) throw ApiException.notFound("ý tưởng");
        boolean own = i.get("authorId") != null && ((Number) i.get("authorId")).longValue() == u.id();
        if (!own && !ctx.can("CONTENT_MANAGE")) throw ApiException.forbidden();
        Database.update("DELETE FROM ideas WHERE id = ?", ctx.idParam());
        if (!own) AuditService.action(ctx, "IDEA_DELETE", "IDEA", ctx.idParam(), "Xóa ý tưởng \"" + i.get("title") + "\"");
        return Map.of("ok", true);
    }

    static Object ideaStatus(Ctx ctx) {
        ctx.requirePermission("CONTENT_MANAGE");
        long id = ctx.idParam();
        String st = Objects.toString(ctx.str("status"), "");
        if (!IDEA_STATUS.containsKey(st) || "CONVERTED".equals(st)) throw ApiException.badRequest("Trạng thái không hợp lệ");
        String note = clean(ctx.str("note"), 1000, "ghi chú", false);
        Map<String, Object> i = Database.queryOne("SELECT title FROM ideas WHERE id = ?", id);
        if (i == null) throw ApiException.notFound("ý tưởng");
        Database.update("UPDATE ideas SET status = ?, admin_note = ?, updated_at = NOW() WHERE id = ?", st, note, id);
        notifyVoters(id, "Ý tưởng \"" + i.get("title") + "\": " + IDEA_STATUS.get(st).toLowerCase(Locale.ROOT), note);
        AuditService.action(ctx, "IDEA_STATUS", "IDEA", id, "Đổi trạng thái ý tưởng \"" + i.get("title") + "\" thành " + IDEA_STATUS.get(st));
        return Map.of("ok", true);
    }

    static void notifyVoters(long ideaId, String title, String body) {
        List<Long> ids = new ArrayList<>();
        for (var r : Database.query("SELECT user_id FROM idea_votes WHERE idea_id = ? UNION SELECT author_id FROM ideas WHERE id = ? AND author_id IS NOT NULL", ideaId, ideaId))
            ids.add(((Number) r.get("userId")).longValue());
        NotificationService.notifyMany(ids, "IDEA", title, body, "y-tuong.html", null);
    }

    /** Chuyển ý tưởng thành dự án (ẩn, Admin bổ sung rồi mới công khai). */
    static Object convertIdea(Ctx ctx) {
        ctx.requirePermission("CONTENT_MANAGE");
        long id = ctx.idParam();
        Map<String, Object> i = Database.queryOne("SELECT title, body, author_id, project_id FROM ideas WHERE id = ?", id);
        if (i == null) throw ApiException.notFound("ý tưởng");
        if (i.get("projectId") != null) throw ApiException.conflict("Ý tưởng này đã thành dự án");
        long pid = Database.insert("INSERT INTO projects(title, category, year, description, leader_user_id, is_published, sort_order) VALUES (?, 'cong-nghe', ?, ?, ?, FALSE, 99)",
                i.get("title"), java.time.Year.now().getValue(), i.get("body"), i.get("authorId"));
        Database.update("UPDATE ideas SET status = 'CONVERTED', project_id = ?, updated_at = NOW() WHERE id = ?", pid, id);
        notifyVoters(id, "Ý tưởng \"" + i.get("title") + "\" đã được chọn làm dự án", "Admin đang chuẩn bị, dự án sẽ công khai khi sẵn sàng.");
        AuditService.action(ctx, "IDEA_CONVERT", "PROJECT", pid, "Chuyển ý tưởng \"" + i.get("title") + "\" thành dự án (đang ẩn)");
        return Map.of("ok", true, "projectId", pid, "message", "Đã tạo dự án ở trạng thái ẩn. Vào Quản lý dự án để bổ sung và công khai.");
    }

    /** AI: viết rõ ý tưởng + tìm ý tưởng trùng. */
    static Object ideaAi(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String title = clean(ctx.str("title"), 160, "tên ý tưởng", false);
        String body = clean(ctx.str("body"), 3000, "mô tả", true);
        List<Map<String, Object>> similar = new ArrayList<>();
        Set<String> words = new HashSet<>();
        for (String w : (Objects.toString(title, "") + " " + body).toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (w.length() >= 4) words.add(w);
        if (!words.isEmpty()) {
            for (var r : Database.query("SELECT id, title, body FROM ideas WHERE status IN ('OPEN','PLANNED') ORDER BY created_at DESC LIMIT 300")) {
                String t = (r.get("title") + " " + r.get("body")).toLowerCase(Locale.ROOT);
                long hit = words.stream().filter(t::contains).count();
                if (hit * 3 >= words.size() && hit >= 2) similar.add(Map.of("id", r.get("id"), "title", r.get("title")));
                if (similar.size() >= 3) break;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("similar", similar);
        if (AiService.available()) {
            JsonNode j = AiAssist.json("Bạn giúp sinh viên viết rõ một ý tưởng cho cộng đồng. Giữ đúng ý người viết, không thêm cam kết. " +
                    "Trả JSON {\"title\": tên ngắn <= 12 từ, \"body\": mô tả 3 phần: Vấn đề / Cách làm / Cần ai giúp, mỗi phần 1-2 câu}.", "Tên: " + title + "\nMô tả: " + body, u, "idea", 500);
            if (j != null) { out.put("title", j.path("title").asText("")); out.put("body", j.path("body").asText("")); }
        }
        return out;
    }
}
