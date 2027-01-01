package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.Permissions;
import vn.metamindcrew.service.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * v9: kiểm duyệt nâng cao (khóa chat tạm thời, lịch sử vi phạm), mentor 1-1, thử thách & bảng xếp hạng, khóa học mini.
 */
public final class LearnController {
    private LearnController() {}

    public static void register(Router r) {
        // Kiểm duyệt nâng cao
        r.post("/api/leader/users/{id}/mute", LearnController::mute);
        r.post("/api/leader/users/{id}/unmute", LearnController::unmute);
        r.get("/api/leader/users/{id}/violations", LearnController::violations);
        // Mentor
        r.get("/api/mentors", LearnController::mentors);
        r.put("/api/mentors/me", LearnController::saveMentor);
        r.delete("/api/mentors/me", LearnController::stopMentor);
        r.post("/api/mentors/{id}/book", LearnController::book);
        r.get("/api/mentor-bookings", LearnController::bookings);
        r.post("/api/mentor-bookings/{id}/reply", LearnController::replyBooking);
        // Thử thách
        r.get("/api/challenges", LearnController::challenges);
        r.post("/api/challenges", LearnController::createChallenge);
        r.delete("/api/challenges/{id}", LearnController::deleteChallenge);
        r.post("/api/challenges/{id}/submit", LearnController::submit);
        r.get("/api/challenges/{id}/submissions", LearnController::submissions);
        r.post("/api/challenge-submissions/{id}/grade", LearnController::grade);
        r.get("/api/challenges/leaderboard", LearnController::leaderboard);
        // Khóa học
        r.get("/api/courses", LearnController::courses);
        r.get("/api/courses/{id}", LearnController::course);
        r.post("/api/courses/lessons/{id}/done", LearnController::lessonDone);
        r.get("/api/admin/courses", LearnController::adminCourses);
        r.post("/api/admin/courses", ctx -> saveCourse(ctx, null));
        r.put("/api/admin/courses/{id}", ctx -> saveCourse(ctx, ctx.idParam()));
        r.delete("/api/admin/courses/{id}", LearnController::deleteCourse);
    }

    static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    static String vnTime(Object iso) {
        return Instant.parse(String.valueOf(iso)).atZone(VN).format(DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"));
    }
    static String clean(String s, int max, String label, boolean required) {
        s = s == null ? "" : s.trim();
        if (required && s.isEmpty()) throw ApiException.badRequest("Vui lòng nhập " + label);
        if (s.length() > max) throw ApiException.badRequest(label.substring(0, 1).toUpperCase() + label.substring(1) + " tối đa " + max + " ký tự");
        return s.isEmpty() ? null : s;
    }
    static String url(String s) {
        if (s == null || s.isBlank()) return null;
        s = s.trim();
        if (!s.matches("^https?://[^\\s\"'<>]{3,490}$")) throw ApiException.badRequest("Đường dẫn cần bắt đầu bằng http:// hoặc https://");
        return s;
    }

    // ================= Kiểm duyệt nâng cao =================

    static Map<String, Object> target(Ctx ctx, AuthUser mod) {
        long id = ctx.idParam();
        Map<String, Object> t = Database.queryOne("SELECT id, full_name, role FROM users WHERE id = ?", id);
        if (t == null) throw ApiException.notFound("tài khoản");
        if (!CommunityService.inScope(mod, id) || id == mod.id()) throw ApiException.forbidden();
        if (!"MEMBER".equals(t.get("role"))) throw ApiException.badRequest("Chỉ tạm khóa được tài khoản thành viên");
        return t;
    }

    static Object mute(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        Map<String, Object> t = target(ctx, u);
        int hours = ctx.body().path("hours").asInt(24);
        if (hours < 1 || hours > 24 * 30) throw ApiException.badRequest("Thời gian khóa 1 giờ đến 30 ngày");
        String reason = clean(ctx.str("reason"), 300, "lý do", true);
        Database.update("UPDATE users SET muted_until = NOW() + make_interval(hours => ?), mute_reason = ? WHERE id = ?", hours, reason, t.get("id"));
        Database.update("INSERT INTO moderation_actions(user_id, action, reason, by_user) VALUES (?, 'MUTE', ?, ?)", t.get("id"), reason + " (" + hours + " giờ)", u.id());
        AuditService.action(ctx, "USER_MUTE", "USER", ((Number) t.get("id")).longValue(), Map.of("hours", hours, "reason", reason), "Tạm khóa đăng bài/chat " + t.get("fullName") + " " + hours + " giờ");
        NotificationService.notify(((Number) t.get("id")).longValue(), "SECURITY", "Bạn bị tạm khóa đăng bài và chat " + hours + " giờ", "Lý do: " + reason, "cong-dong.html", u.id());
        return Map.of("ok", true);
    }

    static Object unmute(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        Map<String, Object> t = target(ctx, u);
        Database.update("UPDATE users SET muted_until = NULL, mute_reason = NULL WHERE id = ?", t.get("id"));
        Database.update("INSERT INTO moderation_actions(user_id, action, reason, by_user) VALUES (?, 'UNMUTE', NULL, ?)", t.get("id"), u.id());
        AuditService.action(ctx, "USER_UNMUTE", "USER", ((Number) t.get("id")).longValue(), "Gỡ tạm khóa " + t.get("fullName"));
        NotificationService.notify(((Number) t.get("id")).longValue(), "SECURITY", "Bạn đã được gỡ tạm khóa đăng bài và chat", null, "cong-dong.html", u.id());
        return Map.of("ok", true);
    }

    static Object violations(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long id = ctx.idParam();
        if (!CommunityService.inScope(u, id)) throw ApiException.forbidden();
        Map<String, Object> user = Database.queryOne("SELECT id, full_name, username, muted_until > NOW() AS muted, muted_until, mute_reason FROM users WHERE id = ?", id);
        if (user == null) throw ApiException.notFound("tài khoản");
        List<Map<String, Object>> reports = Database.query(
                "SELECT r.target_type, r.reason, r.status, r.created_at, COALESCE(p.title, LEFT(c.body, 120), LEFT(m.body, 120)) AS content FROM content_reports r " +
                "LEFT JOIN community_posts p ON r.target_type = 'POST' AND p.id = r.target_id " +
                "LEFT JOIN community_comments c ON r.target_type = 'COMMENT' AND c.id = r.target_id " +
                "LEFT JOIN chat_messages m ON r.target_type = 'MESSAGE' AND m.id = r.target_id " +
                "WHERE (p.author_id = ? OR c.author_id = ? OR m.user_id = ?) ORDER BY r.created_at DESC LIMIT 100", id, id, id);
        List<Map<String, Object>> actions = Database.query("SELECT a.action, a.reason, a.created_at, b.full_name AS by_name FROM moderation_actions a LEFT JOIN users b ON b.id = a.by_user " +
                "WHERE a.user_id = ? ORDER BY a.created_at DESC LIMIT 100", id);
        return Map.of("user", user, "reports", reports, "actions", actions);
    }

    // ================= Mentor =================

    static Object mentors(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String q = Objects.toString(ctx.q("q"), "").trim();
        List<Object> args = new ArrayList<>();
        String where = "m.active AND x.status = 'ACTIVE'";
        if (!q.isEmpty()) { where += " AND (m.skills ILIKE ? OR x.full_name ILIKE ?)"; args.add("%" + q + "%"); args.add("%" + q + "%"); }
        List<Map<String, Object>> list = Database.query("SELECT x.id, x.full_name, x.username, x.school, x.major, m.skills, m.bio, m.availability, " +
                "COALESCE((SELECT mm.avatar_url FROM members mm WHERE mm.user_id = x.id ORDER BY mm.id LIMIT 1), x.avatar_url) AS avatar_url, " +
                "(SELECT COUNT(*) FROM mentor_bookings b WHERE b.mentor_id = x.id AND b.status = 'DONE') AS sessions " +
                "FROM mentors m JOIN users x ON x.id = m.user_id WHERE " + where + " ORDER BY sessions DESC, x.full_name LIMIT 100", args.toArray());
        Map<String, Object> mine = Database.queryOne("SELECT skills, bio, availability, active FROM mentors WHERE user_id = ?", u.id());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mentors", list);
        out.put("me", mine);
        return out;
    }

    static Object saveMentor(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        String skills = clean(ctx.str("skills"), 300, "kỹ năng", true);
        String bio = clean(ctx.str("bio"), 1000, "giới thiệu", false);
        String av = clean(ctx.str("availability"), 300, "thời gian rảnh", false);
        Database.update("INSERT INTO mentors(user_id, skills, bio, availability, active) VALUES (?,?,?,?, TRUE) ON CONFLICT (user_id) DO UPDATE SET skills = EXCLUDED.skills, bio = EXCLUDED.bio, availability = EXCLUDED.availability, active = TRUE",
                u.id(), skills, bio, av);
        return Map.of("ok", true, "message", "Bạn đã có tên trong danh sách mentor");
    }

    static Object stopMentor(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Database.update("UPDATE mentors SET active = FALSE WHERE user_id = ?", u.id());
        return Map.of("ok", true);
    }

    static Object book(Ctx ctx) {
        CommunityService.requireActive(ctx);
        CommunityService.requireCanPost(ctx.user);
        AuthUser u = ctx.user;
        long mentor = ctx.idParam();
        if (mentor == u.id()) throw ApiException.badRequest("Bạn không thể tự đặt lịch với chính mình");
        if (Database.count("SELECT COUNT(*) FROM mentors WHERE user_id = ? AND active", mentor) == 0) throw ApiException.notFound("mentor");
        String topic = clean(ctx.str("topic"), 500, "nội dung muốn hỏi", true);
        OffsetDateTime start;
        try { start = LocalDateTime.parse(ctx.required("startAt", "thời gian")).atZone(VN).toOffsetDateTime(); }
        catch (ApiException e) { throw e; } catch (Exception e) { throw ApiException.badRequest("Thời gian không hợp lệ"); }
        if (start.isBefore(OffsetDateTime.now().plusMinutes(30))) throw ApiException.badRequest("Hãy chọn thời gian sau ít nhất 30 phút nữa");
        if (start.isAfter(OffsetDateTime.now().plusDays(60))) throw ApiException.badRequest("Chỉ đặt lịch trong 60 ngày tới");
        int minutes = ctx.body().path("minutes").asInt(30);
        if (minutes != 30 && minutes != 45 && minutes != 60) minutes = 30;
        if (Database.count("SELECT COUNT(*) FROM mentor_bookings WHERE mentee_id = ? AND status = 'PENDING'", u.id()) >= 3) throw ApiException.badRequest("Bạn đang có 3 lịch chờ mentor trả lời, hãy đợi thêm");
        long id = Database.insert("INSERT INTO mentor_bookings(mentor_id, mentee_id, start_at, minutes, topic) VALUES (?,?,?,?,?)", mentor, u.id(), start, minutes, topic);
        NotificationService.notify(mentor, "MENTOR", u.fullName() + " đặt lịch hỏi mentor lúc " + vnTime(start.toInstant().toString()), NotificationService.snippet(topic, 200), "mentor.html#lich", u.id());
        ctx.status = 201;
        return Map.of("id", id, "message", "Đã gửi yêu cầu. Mentor xác nhận thì lịch tự vào Lịch chung của bạn.");
    }

    static Object bookings(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String cols = "b.id, b.start_at, b.minutes, b.topic, b.meet_link, b.status, b.reply, b.created_at, ";
        List<Map<String, Object>> asMentor = Database.query("SELECT " + cols + "b.mentee_id, x.full_name AS other_name, x.username AS other_username FROM mentor_bookings b JOIN users x ON x.id = b.mentee_id WHERE b.mentor_id = ? ORDER BY b.start_at DESC LIMIT 100", u.id());
        Map<Object, Map<String, Object>> plans = new java.util.HashMap<>();
        for (var b : asMentor) {
            Object mid = b.remove("menteeId");
            if (Set.of("PENDING", "ACCEPTED").contains((String) b.get("status"))) b.put("plan", plans.computeIfAbsent(mid, k -> vn.metamindcrew.service.PlannerAuto.mentorView(((Number) k).longValue())));
        }
        return Map.of(
                "asMentor", asMentor,
                "asMentee", Database.query("SELECT " + cols + "x.full_name AS other_name, x.username AS other_username FROM mentor_bookings b JOIN users x ON x.id = b.mentor_id WHERE b.mentee_id = ? ORDER BY b.start_at DESC LIMIT 100", u.id()));
    }

    /** {action: ACCEPT|DECLINE|DONE|CANCEL, reply, meetLink} */
    static Object replyBooking(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> b = Database.queryOne("SELECT mentor_id, mentee_id, status, start_at FROM mentor_bookings WHERE id = ?", id);
        if (b == null) throw ApiException.notFound("lịch hẹn");
        long mentor = ((Number) b.get("mentorId")).longValue(), mentee = ((Number) b.get("menteeId")).longValue();
        String act = Objects.toString(ctx.str("action"), "");
        String reply = clean(ctx.str("reply"), 500, "lời nhắn", false);
        String link = url(ctx.str("meetLink"));
        String st = String.valueOf(b.get("status"));
        String next;
        if ("CANCEL".equals(act)) {
            if (u.id() != mentee && u.id() != mentor) throw ApiException.forbidden();
            if (!st.equals("PENDING") && !st.equals("ACCEPTED")) throw ApiException.badRequest("Lịch này không hủy được nữa");
            next = "CANCELLED";
        } else {
            if (u.id() != mentor) throw ApiException.forbidden();
            next = switch (act) {
                case "ACCEPT" -> { if (!st.equals("PENDING")) throw ApiException.badRequest("Lịch đã được xử lý"); yield "ACCEPTED"; }
                case "DECLINE" -> { if (!st.equals("PENDING")) throw ApiException.badRequest("Lịch đã được xử lý"); yield "DECLINED"; }
                case "DONE" -> { if (!st.equals("ACCEPTED")) throw ApiException.badRequest("Chỉ đánh dấu xong lịch đã nhận"); yield "DONE"; }
                default -> throw ApiException.badRequest("Thao tác không hợp lệ");
            };
        }
        Database.update("UPDATE mentor_bookings SET status = ?, reply = COALESCE(?, reply), meet_link = COALESCE(?, meet_link) WHERE id = ?", next, reply, link, id);
        long other = u.id() == mentor ? mentee : mentor;
        String label = Map.of("ACCEPTED", "nhận", "DECLINED", "từ chối", "DONE", "hoàn thành", "CANCELLED", "hủy").get(next);
        NotificationService.notify(other, "MENTOR", u.fullName() + " đã " + label + " lịch hỏi mentor lúc " + vnTime(b.get("startAt")), reply, "mentor.html#lich", u.id());
        return Map.of("ok", true, "status", next);
    }

    // ================= Thử thách =================

    static Object challenges(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        List<Map<String, Object>> list = Database.query("SELECT c.id, c.title, c.body, c.deadline, c.max_score, c.created_at, c.deadline > NOW() AS open, x.full_name AS author_name, " +
                "(SELECT COUNT(*) FROM challenge_submissions s WHERE s.challenge_id = c.id) AS submissions FROM challenges c LEFT JOIN users x ON x.id = c.created_by " +
                "ORDER BY c.deadline > NOW() DESC, c.deadline LIMIT 100");
        Map<Long, Map<String, Object>> mine = new HashMap<>();
        for (var s : Database.query("SELECT id, challenge_id, url, note, score, feedback, updated_at FROM challenge_submissions WHERE user_id = ?", u.id()))
            mine.put(((Number) s.get("challengeId")).longValue(), s);
        for (var c : list) c.put("mine", mine.get(((Number) c.get("id")).longValue()));
        return Map.of("challenges", list, "canManage", Permissions.allowed(u, "COMMUNITY_MODERATE"));
    }

    static Object createChallenge(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        String title = clean(ctx.str("title"), 200, "tên thử thách", true);
        String body = clean(ctx.str("body"), 10000, "đề bài", true);
        OffsetDateTime dl;
        try { dl = LocalDateTime.parse(ctx.required("deadline", "hạn nộp")).atZone(VN).toOffsetDateTime(); }
        catch (ApiException e) { throw e; } catch (Exception e) { throw ApiException.badRequest("Hạn nộp không hợp lệ"); }
        if (dl.isBefore(OffsetDateTime.now())) throw ApiException.badRequest("Hạn nộp phải ở tương lai");
        int max = ctx.body().path("maxScore").asInt(100);
        if (max < 1 || max > 1000) max = 100;
        long id = Database.insert("INSERT INTO challenges(title, body, deadline, max_score, created_by) VALUES (?,?,?,?,?)", title, body, dl, max, u.id());
        List<Long> all = new ArrayList<>();
        for (var r : Database.query("SELECT id FROM users WHERE status = 'ACTIVE' AND id <> ? LIMIT 2000", u.id())) all.add(((Number) r.get("id")).longValue());
        NotificationService.notifyMany(all, "EVENT", "Thử thách mới: " + title, "Hạn nộp " + vnTime(dl.toInstant().toString()), "thu-thach.html", u.id());
        AuditService.action(ctx, "CHALLENGE_CREATE", "CHALLENGE", id, "Tạo thử thách \"" + title + "\"");
        ctx.status = 201;
        return Map.of("id", id);
    }

    static Object deleteChallenge(Ctx ctx) {
        ctx.requirePermission("COMMUNITY_MODERATE");
        if (Database.update("DELETE FROM challenges WHERE id = ?", ctx.idParam()) == 0) throw ApiException.notFound("thử thách");
        AuditService.action(ctx, "CHALLENGE_DELETE", "CHALLENGE", ctx.idParam(), "Xóa thử thách");
        return Map.of("ok", true);
    }

    static Object submit(Ctx ctx) {
        CommunityService.requireActive(ctx);
        CommunityService.requireCanPost(ctx.user);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        Map<String, Object> c = Database.queryOne("SELECT title, deadline > NOW() AS open FROM challenges WHERE id = ?", id);
        if (c == null) throw ApiException.notFound("thử thách");
        if (!Boolean.TRUE.equals(c.get("open"))) throw ApiException.badRequest("Thử thách đã hết hạn nộp");
        String link = url(ctx.str("url"));
        String note = clean(ctx.str("note"), 5000, "mô tả bài làm", false);
        if (link == null && note == null) throw ApiException.badRequest("Hãy dán đường dẫn bài làm hoặc mô tả bài làm");
        Database.update("INSERT INTO challenge_submissions(challenge_id, user_id, url, note) VALUES (?,?,?,?) " +
                "ON CONFLICT (challenge_id, user_id) DO UPDATE SET url = EXCLUDED.url, note = EXCLUDED.note, score = NULL, feedback = NULL, updated_at = NOW()", id, u.id(), link, note);
        return Map.of("ok", true, "message", "Đã nộp bài. Bạn có thể nộp lại trước hạn.");
    }

    static Object submissions(Ctx ctx) {
        ctx.requirePermission("COMMUNITY_MODERATE");
        return Map.of("submissions", Database.query("SELECT s.id, s.url, s.note, s.score, s.feedback, s.updated_at, x.full_name, x.username FROM challenge_submissions s " +
                "JOIN users x ON x.id = s.user_id WHERE s.challenge_id = ? ORDER BY s.score DESC NULLS LAST, s.updated_at", ctx.idParam()));
    }

    static Object grade(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long id = ctx.idParam();
        Map<String, Object> s = Database.queryOne("SELECT s.user_id, c.max_score, c.title FROM challenge_submissions s JOIN challenges c ON c.id = s.challenge_id WHERE s.id = ?", id);
        if (s == null) throw ApiException.notFound("bài nộp");
        int score = ctx.body().path("score").asInt(-1);
        if (score < 0 || score > ((Number) s.get("maxScore")).intValue()) throw ApiException.badRequest("Điểm từ 0 đến " + s.get("maxScore"));
        String fb = clean(ctx.str("feedback"), 1000, "nhận xét", false);
        Database.update("UPDATE challenge_submissions SET score = ?, feedback = ?, graded_by = ? WHERE id = ?", score, fb, u.id(), id);
        NotificationService.notify(((Number) s.get("userId")).longValue(), "GRADE", "Bài thử thách \"" + s.get("title") + "\" được " + score + "/" + s.get("maxScore") + " điểm", fb, "thu-thach.html", u.id());
        return Map.of("ok", true);
    }

    static Object leaderboard(Ctx ctx) {
        ctx.requireUser();
        String period = Objects.toString(ctx.q("period"), "all");
        String since = "month".equals(period) ? " AND s.updated_at > date_trunc('month', NOW())" : "";
        return Map.of("leaders", Database.query("SELECT x.full_name, x.username, SUM(s.score) AS total, COUNT(*) AS done, " +
                "COALESCE((SELECT mm.avatar_url FROM members mm WHERE mm.user_id = x.id ORDER BY mm.id LIMIT 1), x.avatar_url) AS avatar_url " +
                "FROM challenge_submissions s JOIN users x ON x.id = s.user_id WHERE s.score IS NOT NULL" + since + " GROUP BY x.id ORDER BY total DESC, done DESC LIMIT 20"));
    }

    // ================= Khóa học mini =================

    static Object courses(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of("courses", Database.query("SELECT c.id, c.title, c.description, c.image_url, " +
                "(SELECT COUNT(*) FROM course_lessons l WHERE l.course_id = c.id) AS lessons, " +
                "(SELECT COUNT(*) FROM course_progress p JOIN course_lessons l ON l.id = p.lesson_id WHERE l.course_id = c.id AND p.user_id = ?) AS done " +
                "FROM courses c WHERE c.is_published ORDER BY c.id DESC", u.id()));
    }

    static Object course(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        boolean staff = Permissions.allowed(u, "COMMUNITY_MODERATE");
        Map<String, Object> c = Database.queryOne("SELECT id, title, description, image_url, is_published FROM courses WHERE id = ?", id);
        if (c == null || (!Boolean.TRUE.equals(c.get("isPublished")) && !staff)) throw ApiException.notFound("khóa học");
        List<Map<String, Object>> lessons = Database.query("SELECT l.id, l.title, l.content, l.video_url, l.quiz, l.sort_order, " +
                "EXISTS (SELECT 1 FROM course_progress p WHERE p.lesson_id = l.id AND p.user_id = ?) AS done FROM course_lessons l WHERE l.course_id = ? ORDER BY l.sort_order, l.id", u.id(), id);
        for (var l : lessons) {   // không lộ đáp án trước khi làm
            JsonNode q = (JsonNode) l.get("quiz");
            if (q != null && q.isObject()) { var o = (com.fasterxml.jackson.databind.node.ObjectNode) q.deepCopy(); o.remove("answer"); l.put("quiz", o); }
        }
        c.put("lessons", lessons);
        Map<String, Object> cert = Database.queryOne("SELECT code FROM certificates WHERE course_id = ? AND user_id = ? AND NOT revoked", id, u.id());
        c.put("certificate", cert == null ? null : cert.get("code"));
        return Map.of("course", c);
    }

    static Object lessonDone(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long lid = ctx.idParam();
        Map<String, Object> l = Database.queryOne("SELECT l.course_id, l.quiz, c.title, c.is_published FROM course_lessons l JOIN courses c ON c.id = l.course_id WHERE l.id = ?", lid);
        if (l == null || !Boolean.TRUE.equals(l.get("isPublished"))) throw ApiException.notFound("bài học");
        JsonNode q = (JsonNode) l.get("quiz");
        if (q != null && q.isObject() && q.has("answer")) {
            int ans = ctx.body().path("answer").asInt(-1);
            if (ans != q.path("answer").asInt(-2)) return Map.of("ok", false, "correct", false, "message", "Chưa đúng, bạn xem lại bài và thử lần nữa nhé");
        }
        Database.update("INSERT INTO course_progress(user_id, lesson_id) VALUES (?,?) ON CONFLICT DO NOTHING", u.id(), lid);
        long cid = ((Number) l.get("courseId")).longValue();
        long total = Database.count("SELECT COUNT(*) FROM course_lessons WHERE course_id = ?", cid);
        long done = Database.count("SELECT COUNT(*) FROM course_progress p JOIN course_lessons x ON x.id = p.lesson_id WHERE x.course_id = ? AND p.user_id = ?", cid, u.id());
        String code = null;
        if (total > 0 && done >= total) code = issueCourseCertificate(cid, u.id(), (String) l.get("title"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true); out.put("correct", true); out.put("done", done); out.put("total", total); out.put("certificate", code);
        return out;
    }

    static String issueCourseCertificate(long courseId, long userId, String title) {
        Map<String, Object> have = Database.queryOne("SELECT code FROM certificates WHERE course_id = ? AND user_id = ?", courseId, userId);
        if (have != null) return (String) have.get("code");
        Map<String, Object> u = Database.queryOne("SELECT full_name FROM users WHERE id = ?", userId);
        String code = CertificateService.newCode();
        Database.update("INSERT INTO certificates(code, user_id, full_name, title, detail, course_id) VALUES (?,?,?,?,?,?) ON CONFLICT DO NOTHING",
                code, userId, u.get("fullName"), "Chứng nhận hoàn thành khóa học: " + title, "Hoàn thành toàn bộ bài học và câu hỏi kiểm tra", courseId);
        NotificationService.notify(userId, "EVENT", "Chúc mừng! Bạn hoàn thành khóa học " + title, "Mã chứng nhận " + code, "chung-nhan.html?code=" + code, null);
        return code;
    }

    static Object adminCourses(Ctx ctx) {
        ctx.requirePermission("COMMUNITY_MODERATE");
        List<Map<String, Object>> list = Database.query("SELECT c.id, c.title, c.description, c.image_url, c.is_published, " +
                "(SELECT COUNT(DISTINCT p.user_id) FROM course_progress p JOIN course_lessons l ON l.id = p.lesson_id WHERE l.course_id = c.id) AS learners, " +
                "(SELECT COUNT(*) FROM certificates x WHERE x.course_id = c.id AND NOT x.revoked) AS finished FROM courses c ORDER BY c.id DESC");
        for (var c : list) c.put("lessons", Database.query("SELECT id, title, content, video_url, quiz, sort_order FROM course_lessons WHERE course_id = ? ORDER BY sort_order, id", c.get("id")));
        return Map.of("courses", list);
    }

    /** {title, description, imageUrl, isPublished, lessons:[{title, content, videoUrl, quiz:{question, options[], answer}}]} */
    static Object saveCourse(Ctx ctx, Long id) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        String title = clean(ctx.str("title"), 200, "tên khóa học", true);
        String desc = clean(ctx.str("description"), 3000, "mô tả", false);
        String img = ctx.str("imageUrl");
        if (img != null && !img.isBlank() && !img.matches("^/api/media/\\d+$|^https://[^\\s\"'<>]{5,500}$")) throw ApiException.badRequest("Ảnh không hợp lệ");
        boolean pub = ctx.body().path("isPublished").asBoolean(false);
        JsonNode lessons = ctx.body().path("lessons");
        if (!lessons.isArray() || lessons.isEmpty()) throw ApiException.badRequest("Khóa học cần ít nhất 1 bài học");
        if (lessons.size() > 40) throw ApiException.badRequest("Tối đa 40 bài học");
        return Database.tx(() -> {
            long cid;
            if (id == null) cid = Database.insert("INSERT INTO courses(title, description, image_url, is_published, created_by) VALUES (?,?,?,?,?)", title, desc, img == null || img.isBlank() ? null : img, pub, u.id());
            else {
                cid = id;
                if (Database.update("UPDATE courses SET title = ?, description = ?, image_url = ?, is_published = ? WHERE id = ?", title, desc, img == null || img.isBlank() ? null : img, pub, id) == 0)
                    throw ApiException.notFound("khóa học");
            }
            // Giữ id bài học cũ (để không mất tiến độ người học) theo thứ tự
            List<Long> old = new ArrayList<>();
            for (var r : Database.query("SELECT id FROM course_lessons WHERE course_id = ? ORDER BY sort_order, id", cid)) old.add(((Number) r.get("id")).longValue());
            int i = 0;
            for (JsonNode l : lessons) {
                String lt = clean(l.path("title").asText(""), 200, "tên bài học", true);
                String content = clean(l.path("content").asText(""), 20000, "nội dung bài", false);
                String video = url(l.path("videoUrl").asText(""));
                String quiz = null;
                JsonNode q = l.path("quiz");
                if (q.isObject() && !q.path("question").asText("").isBlank()) {
                    var o = Json.M.createObjectNode();
                    o.put("question", clean(q.path("question").asText(), 300, "câu hỏi", true));
                    var opts = o.putArray("options");
                    for (var x : q.path("options")) if (!x.asText("").isBlank() && opts.size() < 6) opts.add(x.asText().trim());
                    if (opts.size() < 2) throw ApiException.badRequest("Câu hỏi của bài \"" + lt + "\" cần ít nhất 2 đáp án");
                    int ans = q.path("answer").asInt(0);
                    if (ans < 0 || ans >= opts.size()) throw ApiException.badRequest("Đáp án đúng của bài \"" + lt + "\" không hợp lệ");
                    o.put("answer", ans);
                    quiz = o.toString();
                }
                if (i < old.size()) Database.update("UPDATE course_lessons SET title = ?, content = ?, video_url = ?, quiz = ?::jsonb, sort_order = ? WHERE id = ?", lt, content, video, quiz, i, old.get(i));
                else Database.update("INSERT INTO course_lessons(course_id, title, content, video_url, quiz, sort_order) VALUES (?,?,?,?,?::jsonb,?)", cid, lt, content, video, quiz, i);
                i++;
            }
            for (int k = i; k < old.size(); k++) Database.update("DELETE FROM course_lessons WHERE id = ?", old.get(k));
            AuditService.action(ctx, id == null ? "COURSE_CREATE" : "COURSE_UPDATE", "COURSE", cid, (id == null ? "Tạo" : "Sửa") + " khóa học \"" + title + "\"");
            if (id == null) ctx.status = 201;
            return Map.of("id", cid);
        });
    }

    static Object deleteCourse(Ctx ctx) {
        ctx.requirePermission("COMMUNITY_MODERATE");
        if (Database.update("DELETE FROM courses WHERE id = ?", ctx.idParam()) == 0) throw ApiException.notFound("khóa học");
        AuditService.action(ctx, "COURSE_DELETE", "COURSE", ctx.idParam(), "Xóa khóa học");
        return Map.of("ok", true);
    }
}
