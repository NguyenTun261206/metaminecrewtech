package vn.metamindcrew.controller;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.Permissions;
import vn.metamindcrew.service.NotificationService;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Lịch chung: sự kiện, hạn việc, buổi điểm danh, lịch hẹn của Admin. Xuất .ics và đường dẫn đăng ký cho Google Calendar. */
public final class CalendarController {
    private CalendarController() {}
    static final SecureRandom RNG = new SecureRandom();

    public static void register(Router r) {
        r.get("/api/calendar", CalendarController::list);
        r.get("/api/calendar/export", CalendarController::exportIcs);
        r.get("/api/calendar/link", CalendarController::link);
        r.post("/api/calendar/link/reset", CalendarController::resetLink);
        r.get("/api/public/calendar/{token}", CalendarController::feed);
    }

    static LocalDate parse(String s, LocalDate def) {
        try { return s == null || s.isBlank() ? def : LocalDate.parse(s); } catch (Exception e) { throw ApiException.badRequest("Ngày không hợp lệ (YYYY-MM-DD)"); }
    }

    static Object list(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        LocalDate today = LocalDate.now(DashboardController.zone());
        LocalDate from = parse(ctx.q("from"), today.withDayOfMonth(1).minusDays(7));
        LocalDate to = parse(ctx.q("to"), from.plusDays(42));
        if (to.isBefore(from) || from.plusDays(400).isBefore(to)) throw ApiException.badRequest("Khoảng ngày tối đa 400 ngày");
        return Map.of("items", items(u, from, to), "from", from.toString(), "to", to.toString());
    }

    /** Các mục lịch của một người trong khoảng ngày. */
    static List<Map<String, Object>> items(AuthUser u, LocalDate from, LocalDate to) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var e : Database.query("SELECT e.id, e.title, e.event_date, e.start_time, e.end_time, e.location, " +
                "EXISTS (SELECT 1 FROM event_registrations r WHERE r.event_id = e.id AND r.user_id = ?) AS mine FROM events e " +
                "WHERE e.event_date BETWEEN ? AND ? ORDER BY e.event_date, e.start_time NULLS FIRST", u.id(), from, to)) {
            out.add(item("EVENT", e.get("id"), (String) e.get("title"), e.get("eventDate"), e.get("startTime"), e.get("endTime"),
                    (String) e.get("location"), "su-kien.html#su-kien-" + e.get("id"), Boolean.TRUE.equals(e.get("mine"))));
        }
        String taskScope = u.isAdmin() ? "TRUE" : "(t.assignee_id = ? OR g.leader_id = ?)";
        List<Object> args = new ArrayList<>();
        if (!u.isAdmin()) { args.add(u.id()); args.add(u.id()); }
        args.add(from); args.add(to);
        for (var t : Database.query("SELECT t.id, t.title, t.due_date, t.status, t.assignee_id, g.name AS group_name, a.full_name AS assignee_name FROM group_tasks t " +
                "JOIN crew_groups g ON g.id = t.group_id LEFT JOIN users a ON a.id = t.assignee_id WHERE " + taskScope +
                " AND t.due_date BETWEEN ? AND ? ORDER BY t.due_date", args.toArray())) {
            boolean mine = t.get("assigneeId") != null && ((Number) t.get("assigneeId")).longValue() == u.id();
            Map<String, Object> it = item("TASK", t.get("id"), "Hạn: " + t.get("title"), t.get("dueDate"), null, null,
                    t.get("groupName") + (mine ? "" : " · " + Objects.toString(t.get("assigneeName"), "chưa giao")),
                    mine ? "tai-khoan.html#viec" : "admin/khong-gian-leader.html", mine);
            it.put("done", "DONE".equals(t.get("status")));
            out.add(it);
        }
        for (var s : Database.query("SELECT s.id, s.title, s.opens_at, s.closes_at, g.name AS group_name FROM attendance_sessions s JOIN crew_groups g ON g.id = s.group_id " +
                "WHERE (EXISTS (SELECT 1 FROM group_members gm WHERE gm.group_id = s.group_id AND gm.user_id = ?) OR g.leader_id = ? OR ?) " +
                "AND s.opens_at::date BETWEEN ? AND ? ORDER BY s.opens_at", u.id(), u.id(), u.isAdmin(), from, to)) {
            ZonedDateTime o = Instant.parse((String) s.get("opensAt")).atZone(DashboardController.zone());
            ZonedDateTime c = Instant.parse((String) s.get("closesAt")).atZone(DashboardController.zone());
            out.add(item("ATTENDANCE", s.get("id"), "Điểm danh: " + s.get("title"), o.toLocalDate().toString(), hm(o), hm(c),
                    (String) s.get("groupName"), "tai-khoan.html#viec", true));
        }
        for (var b : Database.query("SELECT b.id, b.start_at, b.minutes, b.topic, b.mentor_id, a.full_name AS mentor_name, c.full_name AS mentee_name FROM mentor_bookings b " +
                "JOIN users a ON a.id = b.mentor_id JOIN users c ON c.id = b.mentee_id WHERE b.status = 'ACCEPTED' AND (b.mentor_id = ? OR b.mentee_id = ?) AND b.start_at::date BETWEEN ? AND ?",
                u.id(), u.id(), from, to)) {
            ZonedDateTime s = Instant.parse((String) b.get("startAt")).atZone(DashboardController.zone());
            boolean asMentor = ((Number) b.get("mentorId")).longValue() == u.id();
            out.add(item("MENTOR", b.get("id"), (asMentor ? "Mentor cho " + b.get("menteeName") : "Hỏi mentor " + b.get("mentorName")), s.toLocalDate().toString(), hm(s),
                    hm(s.plusMinutes(((Number) b.get("minutes")).longValue())), NotificationService.snippet((String) b.get("topic"), 80), "mentor.html#lich", true));
        }
        for (var s : Database.query("SELECT s.id, s.title, s.start_at, s.minutes, g.id AS gid, g.name FROM study_sessions s JOIN study_groups g ON g.id = s.group_id " +
                "WHERE EXISTS (SELECT 1 FROM study_group_members m WHERE m.group_id = g.id AND m.user_id = ?) AND s.start_at::date BETWEEN ? AND ?", u.id(), from, to)) {
            ZonedDateTime st = Instant.parse((String) s.get("startAt")).atZone(DashboardController.zone());
            out.add(item("STUDY", s.get("id"), "Học nhóm: " + s.get("title"), st.toLocalDate().toString(), hm(st), hm(st.plusMinutes(((Number) s.get("minutes")).longValue())),
                    (String) s.get("name"), "nhom-hoc.html?id=" + s.get("gid"), true));
        }
        for (var l : Database.query("SELECT l.id, l.due_date, a.name FROM asset_loans l JOIN assets a ON a.id = l.asset_id WHERE l.user_id = ? AND l.status = 'APPROVED' AND l.due_date BETWEEN ? AND ?", u.id(), from, to)) {
            out.add(item("LOAN", l.get("id"), "Hạn trả: " + l.get("name"), l.get("dueDate"), null, null, "Mượn đồ", "muon-do.html", true));
        }
        if (Permissions.allowed(u, "APPOINTMENT_MANAGE")) {
            for (var a : Database.query("SELECT id, title, detail, start_at FROM appointments WHERE start_at::date BETWEEN ? AND ? ORDER BY start_at", from, to)) {
                ZonedDateTime s = Instant.parse((String) a.get("startAt")).atZone(DashboardController.zone());
                out.add(item("APPOINTMENT", a.get("id"), (String) a.get("title"), s.toLocalDate().toString(), hm(s), null,
                        (String) a.get("detail"), "admin/tin-nhan.html", true));
            }
        }
        // AI Planner: việc trong kế hoạch đang chạy (sự kiện đã có ở trên)
        for (var it : Database.query("SELECT i.id, i.title, i.due_date, i.slot, i.hours, i.status, i.kind FROM plan_items i JOIN plans p ON p.id = i.plan_id " +
                "WHERE p.user_id = ? AND p.status = 'ACTIVE' AND i.status <> 'SKIPPED' AND i.kind <> 'EVENT' AND i.due_date BETWEEN ? AND ? ORDER BY i.due_date, i.sort_order", u.id(), from, to)) {
            String slot = Objects.toString(it.get("slot"), "");
            String st = slot.startsWith("Sáng") ? "08:00" : slot.startsWith("Chiều") ? "14:00" : slot.startsWith("Tối") ? "19:30" : null;
            String en = null;
            if (st != null) {
                java.time.LocalTime t = java.time.LocalTime.parse(st).plusMinutes(Math.round(((Number) it.get("hours")).doubleValue() * 60));
                en = t.toString().substring(0, 5);
            }
            Map<String, Object> m = item("PLAN", it.get("id"), "Kế hoạch: " + it.get("title"), it.get("dueDate"), st, en, "AI Planner", "ke-hoach.html", true);
            m.put("done", "DONE".equals(it.get("status")));
            out.add(m);
        }
        out.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("date"))).thenComparing(m -> Objects.toString(m.get("start"), "")));
        return out;
    }

    static String hm(ZonedDateTime z) { return z.format(DateTimeFormatter.ofPattern("HH:mm")); }

    static Map<String, Object> item(String type, Object id, String title, Object date, Object start, Object end, String where, String link, boolean mine) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("id", id);
        m.put("title", title);
        m.put("date", String.valueOf(date));
        m.put("start", start);
        m.put("end", end);
        m.put("where", where);
        m.put("link", link);
        m.put("mine", mine);
        return m;
    }

    // ---------------- .ics ----------------

    static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r", "").replace("\n", "\\n");
    }

    static byte[] ics(AuthUser u, String name) {
        LocalDate today = LocalDate.now(DashboardController.zone());
        StringBuilder b = new StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Meta-mind-crew//Lich chung//VI\r\nCALSCALE:GREGORIAN\r\nMETHOD:PUBLISH\r\n")
                .append("X-WR-CALNAME:").append(esc(name)).append("\r\nX-WR-TIMEZONE:").append(DashboardController.zone().getId()).append("\r\n");
        String stamp = ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'"));
        String site = vn.metamindcrew.service.MailService.siteUrl();
        for (var it : items(u, today.minusDays(30), today.plusDays(180))) {
            LocalDate d = LocalDate.parse((String) it.get("date"));
            b.append("BEGIN:VEVENT\r\nUID:mmc-").append(String.valueOf(it.get("type")).toLowerCase()).append("-").append(it.get("id")).append("@metamindcrew\r\n")
             .append("DTSTAMP:").append(stamp).append("\r\n");
            if (it.get("start") != null) {
                LocalTime st = LocalTime.parse((String) it.get("start"));
                LocalTime en = it.get("end") != null ? LocalTime.parse((String) it.get("end")) : st.plusHours(1);
                if (!en.isAfter(st)) en = st.plusHours(1);
                b.append("DTSTART:").append(utc(d, st)).append("\r\nDTEND:").append(utc(d, en)).append("\r\n");
            } else {
                b.append("DTSTART;VALUE=DATE:").append(d.format(DateTimeFormatter.BASIC_ISO_DATE))
                 .append("\r\nDTEND;VALUE=DATE:").append(d.plusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE)).append("\r\n");
            }
            b.append("SUMMARY:").append(esc((String) it.get("title"))).append("\r\n");
            if (it.get("where") != null) b.append("LOCATION:").append(esc((String) it.get("where"))).append("\r\n");
            b.append("URL:").append(site).append("/").append(it.get("link")).append("\r\nEND:VEVENT\r\n");
        }
        b.append("END:VCALENDAR\r\n");
        return b.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String utc(LocalDate d, LocalTime t) {
        return ZonedDateTime.of(d, t, DashboardController.zone()).withZoneSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'"));
    }

    static Object exportIcs(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return new HttpApp.RawResponse("text/calendar; charset=utf-8", ics(u, "Meta-mind-crew – " + u.fullName()),
                Map.of("Content-Disposition", "attachment; filename=\"lich-meta-mind-crew.ics\"", "Cache-Control", "no-store"));
    }

    static String token(long uid, boolean renew) {
        if (!renew) {
            Map<String, Object> r = Database.queryOne("SELECT calendar_token FROM users WHERE id = ?", uid);
            if (r != null && r.get("calendarToken") != null) return (String) r.get("calendarToken");
        }
        byte[] b = new byte[24];
        RNG.nextBytes(b);
        String t = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        Database.update("UPDATE users SET calendar_token = ? WHERE id = ?", t, uid);
        return t;
    }

    static Object link(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of("path", "/api/public/calendar/" + token(u.id(), false) + ".ics");
    }

    static Object resetLink(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of("path", "/api/public/calendar/" + token(u.id(), true) + ".ics", "message", "Đã tạo đường dẫn mới, đường dẫn cũ không dùng được nữa");
    }

    /** Lịch đăng ký (Google Calendar, Outlook…): bí mật nằm trong đường dẫn, chỉ đọc. */
    static Object feed(Ctx ctx) {
        String t = Objects.toString(ctx.pathParams.get("token"), "").replaceAll("\\.ics$", "");
        if (!t.matches("[A-Za-z0-9_-]{20,64}")) throw ApiException.notFound("lịch");
        Map<String, Object> r = Database.queryOne("SELECT id, username, full_name, role FROM users WHERE calendar_token = ? AND status = 'ACTIVE'", t);
        if (r == null) throw ApiException.notFound("lịch");
        AuthUser u = new AuthUser(((Number) r.get("id")).longValue(), (String) r.get("username"), (String) r.get("fullName"), (String) r.get("role"));
        return new HttpApp.RawResponse("text/calendar; charset=utf-8", ics(u, "Meta-mind-crew – " + u.fullName()),
                Map.of("Cache-Control", "private, max-age=900"));
    }
}
