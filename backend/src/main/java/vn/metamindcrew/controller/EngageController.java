package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.SessionService;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.EmailCampaignService;
import vn.metamindcrew.service.MailService;
import vn.metamindcrew.service.NewsletterService;
import vn.metamindcrew.service.NotificationService;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v13: nhật ký đăng nhập + đăng xuất từng thiết bị, số liệu cộng đồng công khai,
 * bản tin tuần, xem trước email trước khi gửi hàng loạt.
 */
public final class EngageController {
    private EngageController() {}

    public static void register(Router r) {
        r.get("/api/me/logins", EngageController::logins);
        r.delete("/api/me/sessions/{id}", EngageController::revokeSession);
        r.get("/api/public/community-stats", EngageController::communityStats);
        r.get("/api/admin/newsletter/preview", EngageController::newsletterPreview);
        r.post("/api/admin/newsletter/send", EngageController::newsletterSend);
        r.post("/api/admin/email/render", EngageController::renderEmail);
        r.post("/api/admin/events/{id}/reminder-preview", EngageController::eventReminderPreview);
    }

    // ---------------- Nhật ký đăng nhập ----------------

    static Object logins(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        List<Map<String, Object>> list = Database.query("SELECT success, reason, ip, device, created_at FROM login_events WHERE user_id = ? " +
                "AND created_at > NOW() - INTERVAL '90 days' ORDER BY id DESC LIMIT 30", u.id());
        long fails = Database.count("SELECT COUNT(*) FROM login_events WHERE user_id = ? AND NOT success AND created_at > NOW() - INTERVAL '7 days'", u.id());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("events", list);
        out.put("failed7d", fails);
        return out;
    }

    static Object revokeSession(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> s = Database.queryOne("SELECT token_hash, user_agent FROM sessions WHERE id = ? AND user_id = ?", id, u.id());
        if (s == null) throw ApiException.notFound("phiên đăng nhập");
        if (SessionService.sha256(ctx.token).equals(String.valueOf(s.get("tokenHash")).trim()))
            throw ApiException.badRequest("Đây là thiết bị bạn đang dùng. Muốn thoát thì bấm Đăng xuất.");
        Database.update("DELETE FROM sessions WHERE id = ? AND user_id = ?", id, u.id());
        String dev = NotificationService.deviceLabel(s.get("userAgent") == null ? "" : (String) s.get("userAgent"));
        AuditService.action(ctx, "SESSION_REVOKE", "USER", u.id(), Map.of("device", dev), "Tự đăng xuất thiết bị " + dev);
        return Map.of("ok", true);
    }

    // ---------------- Số liệu cộng đồng (công khai, chỉ số tổng hợp) ----------------

    static Object communityStats(Ctx ctx) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("members", Database.count("SELECT COUNT(*) FROM users WHERE status = 'ACTIVE'"));
        totals.put("leaders", Database.count("SELECT COUNT(*) FROM users WHERE status = 'ACTIVE' AND role IN ('LEADER','ADMIN')"));
        totals.put("schools", Database.count("SELECT COUNT(DISTINCT school) FROM users WHERE status = 'ACTIVE' AND COALESCE(school,'') <> ''"));
        totals.put("projects", Database.count("SELECT COUNT(*) FROM projects WHERE is_published AND review_status = 'APPROVED'"));
        totals.put("events", Database.count("SELECT COUNT(*) FROM events"));
        totals.put("registrations", Database.count("SELECT COUNT(*) FROM event_registrations"));
        totals.put("posts", Database.count("SELECT COUNT(*) FROM community_posts WHERE status = 'PUBLISHED'"));
        totals.put("articles", Database.count("SELECT COUNT(*) FROM articles WHERE status = 'APPROVED'"));
        out.put("totals", totals);

        // Trường: top 8, phần còn lại gộp "Trường khác"
        List<Map<String, Object>> schools = Database.query("SELECT school AS label, COUNT(*) AS value FROM users WHERE status = 'ACTIVE' AND COALESCE(school,'') <> '' " +
                "GROUP BY school ORDER BY value DESC, school LIMIT 9");
        if (schools.size() == 9) {
            long top = 0;
            for (int i = 0; i < 8; i++) top += ((Number) schools.get(i).get("value")).longValue();
            schools = new ArrayList<>(schools.subList(0, 8));
            long rest = ((Number) totals.get("members")).longValue() - top - Database.count("SELECT COUNT(*) FROM users WHERE status = 'ACTIVE' AND COALESCE(school,'') = ''");
            if (rest > 0) schools.add(new LinkedHashMap<>(Map.of("label", "Trường khác", "value", rest)));
        }
        out.put("bySchool", schools);
        out.put("byProvince", Database.query("SELECT s.province AS label, COUNT(*) AS value FROM users u JOIN schools s ON s.name = u.school " +
                "WHERE u.status = 'ACTIVE' AND s.province IS NOT NULL AND s.province <> '' GROUP BY s.province ORDER BY value DESC LIMIT 8"));
        out.put("byKind", Database.query("SELECT CASE s.kind WHEN 'DH' THEN 'Đại học' WHEN 'CD' THEN 'Cao đẳng' WHEN 'HV' THEN 'Học viện' ELSE 'Khác' END AS label, COUNT(*) AS value " +
                "FROM users u JOIN schools s ON s.name = u.school WHERE u.status = 'ACTIVE' GROUP BY 1 ORDER BY value DESC"));
        out.put("byCategory", Database.query("SELECT category AS key, COUNT(*) AS value FROM projects WHERE is_published AND review_status = 'APPROVED' GROUP BY category ORDER BY value DESC"));
        out.put("projectStatus", Database.query("SELECT status AS key, COUNT(*) AS value FROM projects WHERE is_published AND review_status = 'APPROVED' GROUP BY status"));

        // Tăng trưởng 12 tháng: thành viên mới mỗi tháng + tổng cộng dồn
        List<Map<String, Object>> growth = Database.query(
                "WITH m AS (SELECT generate_series(date_trunc('month', NOW()) - INTERVAL '11 months', date_trunc('month', NOW()), INTERVAL '1 month') AS month) " +
                "SELECT to_char(m.month, 'MM/YYYY') AS label, " +
                "(SELECT COUNT(*) FROM users u WHERE u.status = 'ACTIVE' AND date_trunc('month', u.created_at) = m.month) AS joined, " +
                "(SELECT COUNT(*) FROM users u WHERE u.status = 'ACTIVE' AND u.created_at < m.month + INTERVAL '1 month') AS total, " +
                "(SELECT COUNT(*) FROM community_posts p WHERE p.status = 'PUBLISHED' AND date_trunc('month', p.created_at) = m.month) AS posts, " +
                "(SELECT COUNT(*) FROM projects p WHERE p.is_published AND p.review_status = 'APPROVED' AND date_trunc('month', p.created_at) = m.month) AS projects, " +
                "(SELECT COUNT(*) FROM events e WHERE date_trunc('month', e.event_date::timestamp) = m.month) AS events " +
                "FROM m ORDER BY m.month");
        out.put("growth", growth);
        out.put("updatedAt", java.time.Instant.now().toString());
        return out;
    }

    // ---------------- Bản tin tuần & xem trước email ----------------

    static Object newsletterPreview(Ctx ctx) {
        ctx.requirePermission("STAFF_MANAGEMENT");
        return NewsletterService.preview();
    }

    static Object newsletterSend(Ctx ctx) {
        AuthUser u = ctx.requirePermission("STAFF_MANAGEMENT");
        JsonNode b = ctx.body();
        if (b.path("test").asBoolean(false)) {
            Map<String, Object> me = Database.queryOne("SELECT email, full_name, email_verified_at IS NOT NULL AS ok FROM users WHERE id = ?", u.id());
            if (!MailService.enabled()) throw new ApiException(503, "Web chưa bật gửi email (cần RESEND_API_KEY).");
            if (me == null || me.get("email") == null) throw ApiException.badRequest("Tài khoản của bạn chưa có email");
            Map<String, Object> nb = NewsletterService.build();
            boolean ok = MailService.send((String) me.get("email"), "[Thử] " + nb.get("subject"), EmailCampaignService.personal((String) me.get("fullName"), (String) nb.get("html")));
            if (!ok) throw new ApiException(502, "Nhà cung cấp email từ chối thư, xem nhật ký Resend.");
            return Map.of("ok", true, "message", "Đã gửi bản thử tới " + me.get("email"));
        }
        Map<String, Object> r = NewsletterService.send(u.id(), b.path("force").asBoolean(false));
        AuditService.action(ctx, "NEWSLETTER_SEND", "SYSTEM", null, Map.of("recipients", r.get("recipients")), "Gửi bản tin tuần tới " + r.get("recipients") + " người");
        return r;
    }

    /** Dựng đúng thư người nhận sẽ thấy (khung, lời chào, chân thư) để xem trước trên máy tính và điện thoại. */
    static Object renderEmail(Ctx ctx) {
        ctx.requirePermission("STAFF_MANAGEMENT");
        String subject = ctx.str("subject");
        String body = ctx.str("body");
        if (body == null || body.isBlank()) throw ApiException.badRequest("Chưa có nội dung để xem trước");
        if (body.length() > 10000) throw ApiException.badRequest("Nội dung tối đa 10.000 ký tự");
        String s = subject == null || subject.isBlank() ? "(Chưa có tiêu đề)" : subject.trim();
        return Map.of("subject", s, "page", MailService.layout(s, EmailCampaignService.personal("Tên thành viên", EmailCampaignService.toHtml(body))));
    }

    static Object eventReminderPreview(Ctx ctx) {
        ctx.requirePermission("CONTENT_MANAGE");
        Map<String, Object> e = Database.queryOne("SELECT id, title, event_date, start_time, end_time, location, is_online, meet_link FROM events WHERE id = ?", ctx.idParam());
        if (e == null) throw ApiException.notFound("sự kiện");
        String title = "Ngày mai diễn ra: " + e.get("title");
        return Map.of("subject", title, "page", MailService.layout(title, NotificationService.eventEmail(e, "Tên thành viên", "VABCD12345", true)),
                "sendsOn", LocalDate.parse(String.valueOf(e.get("eventDate"))).minusDays(1).toString());
    }
}
