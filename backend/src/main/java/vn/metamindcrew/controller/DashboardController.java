package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.service.AuditService;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Trang Admin › Tổng quan & Phân tích (theo dashboard.js, visits.js, leader.js của HHT Tuyển sinh):
 * chỉ số tổng quan, lượt truy cập so với kỳ trước (nguồn, thiết bị, trang), báo cáo lãnh đạo, tin nhắn, lịch hẹn.
 */
public final class DashboardController {
    private static final String[] DOW = {"T2", "T3", "T4", "T5", "T6", "T7", "CN"};
    static final Map<String, String> PAGE_LABEL = new LinkedHashMap<>();
    static {
        PAGE_LABEL.put("trang-chu", "Trang chủ");
        PAGE_LABEL.put("gioi-thieu", "Giới thiệu");
        PAGE_LABEL.put("du-an", "Trang Dự án");
        PAGE_LABEL.put("bai-bao", "Trang Bài Báo");
        PAGE_LABEL.put("lien-he", "Liên hệ");
        PAGE_LABEL.put("dang-ky", "Trang Đăng ký mới");
        PAGE_LABEL.put("dang-nhap", "Đăng nhập");
    }
    static final Map<String, String> DEVICE_LABEL = Map.of("mobile", "Điện thoại", "tablet", "Máy tính bảng", "desktop", "Máy tính");

    private DashboardController() {}

    public static void register(Router r) {
        r.get("/api/admin/dashboard", DashboardController::dashboard);
        r.get("/api/admin/visits", DashboardController::visits);
        r.get("/api/admin/reports/leader", DashboardController::leaderReport);
        r.post("/api/admin/reports/generate", DashboardController::generateReport);
        r.put("/api/admin/reports/{id}", DashboardController::updateReport);
        r.get("/api/admin/reports", DashboardController::reports);
        r.get("/api/admin/messages", DashboardController::messages);
        r.post("/api/admin/messages/read-all", DashboardController::readAll);
        r.post("/api/admin/messages/{id}/read", DashboardController::readMessage);
        r.delete("/api/admin/messages/{id}", DashboardController::deleteMessage);
        r.get("/api/admin/appointments", DashboardController::appointments);
        r.post("/api/admin/appointments", DashboardController::createAppointment);
        r.delete("/api/admin/appointments/{id}", DashboardController::deleteAppointment);
    }

    static ZoneId zone() {
        return ZoneId.of(AppConfig.get().timezone);
    }

    static Double change(long cur, long prev) {
        if (prev == 0) return null;
        return Math.round((cur - prev) * 1000.0 / prev) / 10.0;
    }

    static Object dashboard(Ctx ctx) {
        ctx.requirePermission("ANALYTICS");
        ZoneId z = zone();
        Map<String, Object> out = new LinkedHashMap<>();

        Map<String, Object> kpi = new LinkedHashMap<>();
        kpi.put("totalMembers", Database.count("SELECT COUNT(*) FROM users"));
        kpi.put("newMembersThisMonth", Database.count("SELECT COUNT(*) FROM users WHERE created_at >= date_trunc('month', NOW())"));
        kpi.put("leaders", Database.count("SELECT COUNT(*) FROM users WHERE role = 'LEADER'"));
        kpi.put("pendingNominations", Database.count("SELECT COUNT(*) FROM leader_nominations WHERE status = 'PENDING'"));
        long week = Database.count("SELECT COUNT(*) FROM page_visits WHERE visited_at >= NOW() - INTERVAL '7 days'");
        long prevWeek = Database.count("SELECT COUNT(*) FROM page_visits WHERE visited_at >= NOW() - INTERVAL '14 days' AND visited_at < NOW() - INTERVAL '7 days'");
        kpi.put("weeklyVisits", week);
        kpi.put("weeklyGrowth", change(week, prevWeek));
        kpi.put("pendingArticles", Database.count("SELECT COUNT(*) FROM articles WHERE status = 'PENDING'"));
        out.put("kpi", kpi);

        out.putAll(dailySeries(7, z));
        out.put("topPages", Database.query("SELECT page, COUNT(*) AS count FROM page_visits WHERE visited_at >= NOW() - INTERVAL '7 days' " +
                "AND page IN ('du-an','bai-bao','dang-ky') GROUP BY page"));
        out.put("reports", Database.query("SELECT id, title, summary, status, created_at FROM reports ORDER BY created_at DESC LIMIT 5"));
        boolean msgs = ctx.can("MESSAGE_MANAGE");
        out.put("unreadMessages", msgs ? Database.count("SELECT COUNT(*) FROM admin_messages WHERE NOT is_read") : 0);
        out.put("messages", msgs ? Database.query("SELECT id, sender_name, sender_title, sender_avatar, content, is_read, created_at FROM admin_messages " +
                "ORDER BY is_read, created_at DESC LIMIT 6") : List.of());
        out.put("appointments", ctx.can("APPOINTMENT_MANAGE") ? Database.query("SELECT id, title, detail, start_at FROM appointments WHERE start_at >= date_trunc('day', NOW()) " +
                "ORDER BY start_at LIMIT 6") : List.of());
        out.put("updatedAt", ZonedDateTime.now(z).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        return out;
    }

    /** Lượt xem + người truy cập theo ngày trong n ngày gần nhất. */
    static Map<String, Object> dailySeries(int days, ZoneId z) {
        LocalDate today = LocalDate.now(z);
        Map<String, long[]> perDay = new HashMap<>();
        for (var row : Database.query("SELECT to_char(visited_at AT TIME ZONE ?, 'YYYY-MM-DD') AS d, COUNT(*) AS n, COUNT(DISTINCT visitor_hash) AS v FROM page_visits " +
                "WHERE visited_at >= NOW() - make_interval(days => ?) GROUP BY 1", z.getId(), days + 1)) {
            perDay.put((String) row.get("d"), new long[]{((Number) row.get("n")).longValue(), ((Number) row.get("v")).longValue()});
        }
        List<Map<String, Object>> list = new ArrayList<>();
        long sum = 0;
        for (int i = days - 1; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            long[] n = perDay.getOrDefault(d.toString(), new long[]{0, 0});
            sum += n[0];
            list.add(Map.of("date", d.toString(), "label", DOW[d.getDayOfWeek().getValue() - 1], "count", n[0], "visitors", n[1]));
        }
        return Map.of("visits", list, "visitsAverage", Math.round(sum / (double) days));
    }

    /** Lượt truy cập chi tiết: so với kỳ trước, trang, nguồn, thiết bị, giờ đông khách. */
    static Object visits(Ctx ctx) {
        ctx.requirePermission("ANALYTICS");
        int days = ctx.qInt("days", 7, 1, 365);
        ZoneId z = zone();
        String cur = "visited_at >= NOW() - make_interval(days => " + days + ")";
        String prev = "visited_at >= NOW() - make_interval(days => " + (days * 2) + ") AND visited_at < NOW() - make_interval(days => " + days + ")";
        Map<String, Object> c = Database.queryOne("SELECT COUNT(*) AS views, COUNT(DISTINCT visitor_hash) AS visitors, COUNT(DISTINCT session_hash) AS sessions, " +
                "COUNT(*) FILTER (WHERE is_new_visitor) AS new_visitors FROM page_visits WHERE " + cur);
        Map<String, Object> p = Database.queryOne("SELECT COUNT(*) AS views, COUNT(DISTINCT visitor_hash) AS visitors, COUNT(DISTINCT session_hash) AS sessions, " +
                "COUNT(*) FILTER (WHERE is_new_visitor) AS new_visitors FROM page_visits WHERE " + prev);
        Map<String, Object> kpi = new LinkedHashMap<>();
        for (String k : List.of("views", "visitors", "sessions", "newVisitors")) {
            long a = ((Number) c.get(k)).longValue(), b = ((Number) p.get(k)).longValue();
            kpi.put(k, Map.of("current", a, "previous", b, "change", change(a, b) == null ? "" : change(a, b)));
        }
        long sessions = ((Number) c.get("sessions")).longValue();
        kpi.put("pagesPerSession", sessions == 0 ? 0 : Math.round(((Number) c.get("views")).longValue() * 10.0 / sessions) / 10.0);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("days", days);
        out.put("kpi", kpi);
        out.putAll(dailySeries(Math.min(days, 90), z));
        List<Map<String, Object>> pages = Database.query("SELECT page, COUNT(*) AS views, COUNT(DISTINCT visitor_hash) AS visitors FROM page_visits WHERE " + cur + " GROUP BY page ORDER BY views DESC");
        pages.forEach(x -> x.put("label", PAGE_LABEL.getOrDefault((String) x.get("page"), (String) x.get("page"))));
        out.put("pages", pages);
        List<Map<String, Object>> sources = Database.query("SELECT COALESCE(source, 'direct') AS source, COUNT(DISTINCT visitor_hash) AS visitors, COUNT(*) AS views FROM page_visits WHERE " + cur + " GROUP BY 1 ORDER BY visitors DESC");
        sources.forEach(x -> x.put("label", PublicController.SOURCES.getOrDefault((String) x.get("source"), (String) x.get("source"))));
        out.put("sources", sources);
        List<Map<String, Object>> devices = Database.query("SELECT device, COUNT(DISTINCT visitor_hash) AS visitors, COUNT(*) AS views FROM page_visits WHERE " + cur + " GROUP BY device ORDER BY visitors DESC");
        devices.forEach(x -> x.put("label", DEVICE_LABEL.getOrDefault((String) x.get("device"), (String) x.get("device"))));
        out.put("devices", devices);
        out.put("hours", Database.query("SELECT EXTRACT(HOUR FROM visited_at AT TIME ZONE ?)::int AS hour, COUNT(*) AS views FROM page_visits WHERE " + cur + " GROUP BY 1 ORDER BY 1", z.getId()));
        out.put("conversions", Map.of(
                "registrations", Database.count("SELECT COUNT(*) FROM users WHERE created_at >= NOW() - make_interval(days => ?)", days),
                "aiQuestions", Database.count("SELECT COUNT(*) FROM ai_usage WHERE assistant = 'QA' AND created_at >= NOW() - make_interval(days => ?)", days)));
        return out;
    }

    /** Báo cáo lãnh đạo: chỉ số chính so với kỳ trước, phễu thí sinh tiềm năng, nội dung, hiệu suất Leader. */
    static Object leaderReport(Ctx ctx) {
        ctx.requirePermission("LEADER_REPORT");
        int days = ctx.qInt("days", 30, 7, 365);
        ZoneId z = zone();
        LocalDate to = LocalDate.now(z), from = to.minusDays(days - 1), pFrom = from.minusDays(days), pTo = from.minusDays(1);
        String[][] defs = {
                {"newMembers", "Thành viên mới", "SELECT COUNT(*) FROM users WHERE created_at::date BETWEEN ? AND ?"},
                {"visitors", "Người truy cập website", "SELECT COUNT(DISTINCT visitor_hash) FROM page_visits WHERE (visited_at AT TIME ZONE '" + z.getId() + "')::date BETWEEN ? AND ?"},
                {"views", "Lượt xem trang", "SELECT COUNT(*) FROM page_visits WHERE (visited_at AT TIME ZONE '" + z.getId() + "')::date BETWEEN ? AND ?"},
                {"articles", "Bài báo được duyệt", "SELECT COUNT(*) FROM articles WHERE status = 'APPROVED' AND updated_at::date BETWEEN ? AND ?"},
                {"events", "Sự kiện tổ chức", "SELECT COUNT(*) FROM events WHERE event_date BETWEEN ? AND ?"},
                {"candidates", "Thí sinh tiềm năng mới", "SELECT COUNT(*) FROM candidates WHERE created_at::date BETWEEN ? AND ?"},
                {"aiQuestions", "Câu hỏi gửi trợ lý AI", "SELECT COUNT(*) FROM ai_usage WHERE assistant = 'QA' AND created_at::date BETWEEN ? AND ?"},
        };
        List<Map<String, Object>> kpis = new ArrayList<>();
        for (String[] d : defs) {
            long cur = Database.count(d[2], from, to), prev = Database.count(d[2], pFrom, pTo);
            Map<String, Object> k = new LinkedHashMap<>();
            k.put("key", d[0]);
            k.put("label", d[1]);
            k.put("current", cur);
            k.put("previous", prev);
            k.put("change", change(cur, prev));
            kpis.add(k);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", Map.of("from", from.toString(), "to", to.toString(), "previousFrom", pFrom.toString(), "previousTo", pTo.toString(), "days", days));
        out.put("kpis", kpis);
        List<Map<String, Object>> funnel = new ArrayList<>();
        for (var e : ContentAdminController.STAGES.entrySet()) {
            funnel.add(Map.of("stage", e.getKey(), "label", e.getValue(), "count", Database.count("SELECT COUNT(*) FROM candidates WHERE stage = ?", e.getKey())));
        }
        out.put("funnel", funnel);
        out.put("leaders", Database.query("SELECT u.full_name, u.title, " +
                "(SELECT COUNT(*) FROM audit_logs a WHERE a.actor_id = u.id AND a.log_type = 'ACTION' AND a.created_at::date BETWEEN ? AND ?) AS actions, " +
                "(SELECT COUNT(*) FROM leader_nominations n WHERE n.proposer_id = u.id AND n.created_at::date BETWEEN ? AND ?) AS nominations, " +
                "(SELECT COUNT(*) FROM articles a WHERE a.submitted_by = u.id AND a.created_at::date BETWEEN ? AND ?) AS articles " +
                "FROM users u WHERE u.role = 'LEADER' ORDER BY actions DESC, u.full_name", from, to, from, to, from, to));
        out.put("topPages", Database.query("SELECT page, COUNT(*) AS views FROM page_visits WHERE (visited_at AT TIME ZONE ?)::date BETWEEN ? AND ? GROUP BY page ORDER BY views DESC LIMIT 5",
                z.getId(), from, to).stream().peek(x -> x.put("label", PAGE_LABEL.getOrDefault((String) x.get("page"), (String) x.get("page")))).toList());
        out.put("upcomingEvents", Database.query("SELECT title, event_date, location, registrations FROM events WHERE event_date >= CURRENT_DATE ORDER BY event_date LIMIT 5"));
        return out;
    }

    /** Tổng hợp gói "Báo cáo lãnh đạo" kỳ hiện tại từ dữ liệu thật. */
    static Object generateReport(Ctx ctx) {
        var u = ctx.requirePermission("REPORT_MANAGE");
        ZoneId z = zone();
        String period = ZonedDateTime.now(z).format(DateTimeFormatter.ofPattern("MM/yyyy"));
        ObjectNode p = Json.obj();
        p.put("period", period);
        p.put("totalMembers", Database.count("SELECT COUNT(*) FROM users"));
        p.put("newMembers", Database.count("SELECT COUNT(*) FROM users WHERE created_at >= date_trunc('month', NOW())"));
        p.put("leaders", Database.count("SELECT COUNT(*) FROM users WHERE role = 'LEADER'"));
        p.put("projects", Database.count("SELECT COUNT(*) FROM projects WHERE is_published"));
        p.put("approvedArticles", Database.count("SELECT COUNT(*) FROM articles WHERE status = 'APPROVED'"));
        p.put("pendingArticles", Database.count("SELECT COUNT(*) FROM articles WHERE status = 'PENDING'"));
        p.put("visitsThisMonth", Database.count("SELECT COUNT(*) FROM page_visits WHERE visited_at >= date_trunc('month', NOW())"));
        p.put("upcomingEvents", Database.count("SELECT COUNT(*) FROM events WHERE event_date >= CURRENT_DATE"));
        p.put("candidates", Database.count("SELECT COUNT(*) FROM candidates WHERE stage NOT IN ('LOST')"));
        String summary = String.format("%d thành viên (+%d tháng này), %d Leader, %d dự án, %d bài báo đã đăng, %d lượt truy cập trong tháng, %d thí sinh tiềm năng đang theo.",
                p.get("totalMembers").asLong(), p.get("newMembers").asLong(), p.get("leaders").asLong(), p.get("projects").asLong(),
                p.get("approvedArticles").asLong(), p.get("visitsThisMonth").asLong(), p.get("candidates").asLong());
        long id = Database.insert("INSERT INTO reports(title, summary, status, payload, created_by) VALUES (?,?, 'READY', ?, ?)",
                "Báo cáo lãnh đạo kỳ tháng " + period, summary, Database.jsonb(p.toString()), u.id());
        AuditService.action(ctx, "REPORT_GENERATE", "REPORT", id, Map.of("period", period), "Xuất báo cáo lãnh đạo kỳ tháng " + period);
        Map<String, Object> rep = Database.queryOne("SELECT id, title, summary, status, payload, created_at FROM reports WHERE id = ?", id);
        return Map.of("report", rep, "message", "Đã tổng hợp gói Báo cáo lãnh đạo kỳ tháng " + period + " và lưu vào lịch sử hệ thống.");
    }

    static Object updateReport(Ctx ctx) {
        ctx.requirePermission("REPORT_MANAGE");
        String status = ctx.required("status", "trạng thái");
        if (!List.of("DRAFT", "READY", "APPROVED").contains(status)) throw ApiException.badRequest("Trạng thái không hợp lệ");
        Map<String, Object> old = Database.queryOne("SELECT title, status FROM reports WHERE id = ?", ctx.idParam());
        if (old == null) throw ApiException.notFound("báo cáo");
        Database.update("UPDATE reports SET status = ? WHERE id = ?", status, ctx.idParam());
        AuditService.action(ctx, "REPORT_STATUS", "REPORT", ctx.idParam(), Map.of("status", Map.of("from", old.get("status"), "to", status)),
                "Đổi trạng thái \"" + old.get("title") + "\"");
        return Map.of("ok", true);
    }

    static Object reports(Ctx ctx) {
        ctx.requirePermission("LEADER_REPORT");
        return Map.of("reports", Database.query("SELECT r.id, r.title, r.summary, r.status, r.created_at, u.full_name AS created_by_name FROM reports r " +
                "LEFT JOIN users u ON u.id = r.created_by ORDER BY r.created_at DESC LIMIT 50"));
    }

    static Object messages(Ctx ctx) {
        ctx.requirePermission("MESSAGE_MANAGE");
        boolean unread = "unread".equals(ctx.q("filter"));
        int limit = ctx.qInt("limit", 30, 1, 200), offset = ctx.qInt("offset", 0, 0, 1_000_000);
        String where = unread ? " WHERE NOT is_read" : "";
        return Map.of("messages", Database.query("SELECT id, sender_id, sender_name, sender_title, sender_avatar, content, is_read, reply, replied_at, created_at FROM admin_messages" + where +
                        " ORDER BY created_at DESC LIMIT " + limit + " OFFSET " + offset),
                "total", Database.count("SELECT COUNT(*) FROM admin_messages" + where),
                "unread", Database.count("SELECT COUNT(*) FROM admin_messages WHERE NOT is_read"));
    }

    static Object readAll(Ctx ctx) {
        ctx.requirePermission("MESSAGE_MANAGE");
        int n = Database.update("UPDATE admin_messages SET is_read = TRUE WHERE NOT is_read");
        return Map.of("ok", true, "count", n);
    }

    static Object readMessage(Ctx ctx) {
        ctx.requirePermission("MESSAGE_MANAGE");
        Database.update("UPDATE admin_messages SET is_read = TRUE WHERE id = ?", ctx.idParam());
        return Map.of("ok", true);
    }

    static Object deleteMessage(Ctx ctx) {
        ctx.requirePermission("MESSAGE_MANAGE");
        Database.update("DELETE FROM admin_messages WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "MESSAGE_DELETE", "MESSAGE", ctx.idParam(), "Xóa tin nhắn #" + ctx.idParam());
        return Map.of("ok", true);
    }

    static Object appointments(Ctx ctx) {
        ctx.requirePermission("APPOINTMENT_MANAGE");
        return Map.of("appointments", Database.query("SELECT id, title, detail, start_at FROM appointments WHERE start_at >= date_trunc('day', NOW()) - INTERVAL '1 day' ORDER BY start_at"));
    }

    static Object createAppointment(Ctx ctx) {
        var u = ctx.requirePermission("APPOINTMENT_MANAGE");
        String title = ctx.required("title", "tiêu đề lịch hẹn");
        String start = ctx.required("startAt", "thời gian");
        OffsetDateTime at;
        try {
            at = start.length() <= 16 ? LocalDateTime.parse(start).atZone(zone()).toOffsetDateTime() : OffsetDateTime.parse(start);
        } catch (Exception e) {
            throw ApiException.badRequest("Thời gian không hợp lệ");
        }
        long id = Database.insert("INSERT INTO appointments(title, detail, start_at, created_by) VALUES (?,?,?,?)",
                title, ctx.maxLen("detail", "Ghi chú", 300), at, u.id());
        AuditService.action(ctx, "APPOINTMENT_CREATE", "APPOINTMENT", id, "Tạo lịch hẹn: " + title);
        ctx.status = 201;
        return Map.of("ok", true, "id", id);
    }

    static Object deleteAppointment(Ctx ctx) {
        ctx.requirePermission("APPOINTMENT_MANAGE");
        Map<String, Object> a = Database.queryOne("SELECT title FROM appointments WHERE id = ?", ctx.idParam());
        Database.update("DELETE FROM appointments WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "APPOINTMENT_DELETE", "APPOINTMENT", ctx.idParam(), "Xóa lịch hẹn " + (a == null ? "#" + ctx.idParam() : "\"" + a.get("title") + "\""));
        return Map.of("ok", true);
    }
}
