package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.service.AiAssist;
import vn.metamindcrew.service.AiService;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.BackupService;
import vn.metamindcrew.service.DriveBackupService;
import vn.metamindcrew.service.MailService;
import vn.metamindcrew.service.NotificationService;
import vn.metamindcrew.service.SettingsService;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * v14: bảng điều khiển sự kiện trong ngày, thành viên vắng lâu (Leader hỏi thăm),
 * "Có gì mới", trang trạng thái hệ thống công khai.
 */
public final class PulseController {
    private PulseController() {}

    public static void register(Router r) {
        r.get("/api/admin/events/{id}/live", PulseController::live);
        r.post("/api/admin/events/{id}/nudge", PulseController::nudge);
        r.get("/api/admin/inactive", PulseController::inactive);
        r.post("/api/admin/inactive/{id}/draft", PulseController::draft);
        r.post("/api/admin/inactive/{id}/send", PulseController::sendCare);
        r.get("/api/changelog", PulseController::changelog);
        r.post("/api/changelog/seen", PulseController::seen);
        r.get("/api/admin/changelog", PulseController::adminChangelog);
        r.post("/api/admin/changelog", PulseController::saveChangelog);
        r.put("/api/admin/changelog/{id}", PulseController::saveChangelog);
        r.delete("/api/admin/changelog/{id}", PulseController::deleteChangelog);
        r.post("/api/admin/changelog/ai", PulseController::changelogAi);
        r.get("/api/public/status", PulseController::status);
    }

    // ---------------- Sự kiện trực tiếp ----------------

    static Object live(Ctx ctx) {
        ctx.requirePermission("EVENT_MANAGE");
        long id = ctx.idParam();
        Map<String, Object> e = Database.queryOne("SELECT id, title, event_date, start_time, end_time, location, is_online, capacity FROM events WHERE id = ?", id);
        if (e == null) throw ApiException.notFound("sự kiện");
        List<Map<String, Object>> regs = Database.query("SELECT r.id, r.user_id, r.full_name, r.school, r.checked_in_at, u.username, " +
                "(u.last_seen_at > NOW() - INTERVAL '3 minutes') AS online FROM event_registrations r LEFT JOIN users u ON u.id = r.user_id WHERE r.event_id = ? ORDER BY r.checked_in_at DESC NULLS LAST, r.full_name", id);
        List<Map<String, Object>> in = new ArrayList<>(), out = new ArrayList<>();
        for (var r : regs) (r.get("checkedInAt") != null ? in : out).add(r);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("event", e);
        res.put("registered", regs.size());
        res.put("checkedIn", in.size());
        res.put("rate", regs.isEmpty() ? 0 : Math.round(in.size() * 100.0 / regs.size()));
        res.put("recent", in.subList(0, Math.min(8, in.size())));
        res.put("notArrived", out);
        // Người tới theo từng 10 phút (giờ Việt Nam)
        res.put("timeline", Database.query("SELECT to_char(date_bin('10 minutes', checked_in_at AT TIME ZONE ?, TIMESTAMP '2000-01-01'), 'HH24:MI') AS label, COUNT(*) AS value " +
                "FROM event_registrations WHERE event_id = ? AND checked_in_at IS NOT NULL GROUP BY 1 ORDER BY 1", NotificationService.zone.getId(), id));
        Long last = LAST_NUDGE.get(id);
        res.put("nudgedAt", last == null ? null : java.time.Instant.ofEpochMilli(last).toString());
        res.put("serverTime", java.time.Instant.now().toString());
        return res;
    }

    static final Map<Long, Long> LAST_NUDGE = new ConcurrentHashMap<>();

    static Object nudge(Ctx ctx) {
        AuthUser u = ctx.requirePermission("EVENT_MANAGE");
        long id = ctx.idParam();
        Map<String, Object> e = Database.queryOne("SELECT title, location, is_online, meet_link FROM events WHERE id = ?", id);
        if (e == null) throw ApiException.notFound("sự kiện");
        Long last = LAST_NUDGE.get(id);
        if (last != null && System.currentTimeMillis() - last < 10 * 60_000L) throw new ApiException(429, "Vừa nhắn xong, đợi 10 phút rồi hãy nhắn lại để khỏi làm phiền.");
        String msg = ctx.str("message");
        if (msg == null || msg.isBlank())
            msg = "Sự kiện \"" + e.get("title") + "\" đang diễn ra" + (Boolean.TRUE.equals(e.get("isOnline")) ? " trực tuyến" : e.get("location") != null ? " tại " + e.get("location") : "") + ". Ban tổ chức đang chờ bạn!";
        if (msg.length() > 500) throw ApiException.badRequest("Lời nhắn tối đa 500 ký tự");
        List<Long> ids = new ArrayList<>();
        for (var r : Database.query("SELECT DISTINCT user_id FROM event_registrations WHERE event_id = ? AND user_id IS NOT NULL AND checked_in_at IS NULL", id))
            ids.add(((Number) r.get("userId")).longValue());
        String link = Boolean.TRUE.equals(e.get("isOnline")) && e.get("meetLink") != null ? String.valueOf(e.get("meetLink")) : "tai-khoan.html#su-kien";
        NotificationService.notifyMany(ids, "EVENT", "Đang diễn ra: " + e.get("title"), msg, link, u.id());
        LAST_NUDGE.put(id, System.currentTimeMillis());
        AuditService.action(ctx, "EVENT_NUDGE", "EVENT", id, Map.of("count", ids.size()), "Nhắn " + ids.size() + " người chưa tới sự kiện");
        return Map.of("ok", true, "count", ids.size());
    }

    // ---------------- Thành viên vắng lâu ----------------

    static String scope(AuthUser u, List<Object> args) {
        if (u.isAdmin()) return "";
        args.add(u.id());
        return " AND (NOT EXISTS (SELECT 1 FROM group_members gm WHERE gm.user_id = u.id) OR EXISTS (SELECT 1 FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = u.id AND g.leader_id = ?))";
    }

    static Object inactive(Ctx ctx) {
        AuthUser u = ctx.requirePermission("STAFF_VIEW");
        int days = Math.max(7, Math.min(180, ctx.qInt("days", 21, 7, 180)));
        List<Object> args = new ArrayList<>();
        args.add(days);
        String sc = scope(u, args);
        List<Map<String, Object>> list = Database.query("SELECT u.id, u.username, u.full_name, u.school, u.last_seen_at, u.created_at, u.last_nudged_at, " +
                "COALESCE(EXTRACT(DAY FROM NOW() - u.last_seen_at), EXTRACT(DAY FROM NOW() - u.created_at))::int AS days, " +
                "(SELECT string_agg(g.name, ', ') FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = u.id) AS groups, " +
                "(SELECT COUNT(*) FROM event_registrations r WHERE r.user_id = u.id) AS events, " +
                "(SELECT COUNT(*) FROM community_posts p WHERE p.author_id = u.id) AS posts, " + vn.metamindcrew.service.CommunityService.AVATAR_SQL + " AS avatar " +
                "FROM users u WHERE u.status = 'ACTIVE' AND u.role = 'MEMBER' AND COALESCE(u.last_seen_at, u.created_at) < NOW() - make_interval(days => ?)" + sc +
                " ORDER BY COALESCE(u.last_seen_at, u.created_at) ASC LIMIT 200", args.toArray());
        return Map.of("members", list, "days", days);
    }

    static Map<String, Object> target(AuthUser u, long id) {
        List<Object> args = new ArrayList<>();
        args.add(id);
        String sc = scope(u, args);
        Map<String, Object> t = Database.queryOne("SELECT u.id, u.full_name, u.username, u.last_seen_at, " +
                "(SELECT string_agg(g.name, ', ') FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = u.id) AS groups " +
                "FROM users u WHERE u.id = ? AND u.status = 'ACTIVE'" + sc, args.toArray());
        if (t == null) throw ApiException.notFound("thành viên trong phạm vi bạn phụ trách");
        return t;
    }

    static Object draft(Ctx ctx) {
        AuthUser u = ctx.requirePermission("STAFF_VIEW");
        Map<String, Object> t = target(u, ctx.idParam());
        Map<String, Object> me = Database.queryOne("SELECT full_name FROM users WHERE id = ?", u.id());
        String first = String.valueOf(t.get("fullName")).replaceAll(".*\\s", "");
        String text = null;
        if (AiAssist.on("ai_care_message")) {
            try {
                text = AiAssist.text("Viết tin nhắn hỏi thăm ngắn (3 câu, tiếng Việt, ấm áp, không trách móc, không emoji) từ Leader gửi một thành viên lâu không vào cộng đồng sinh viên Meta-mind-crew. " +
                        "Hỏi thăm việc học, nhắc một hoạt động sắp tới nếu có, mời quay lại. Chỉ trả về tin nhắn.",
                        "Leader: " + me.get("fullName") + ". Thành viên: " + t.get("fullName") + (t.get("groups") != null ? ", nhóm " + t.get("groups") : "") + ". Sự kiện sắp tới: " + upcoming(), null, "care", 220, false);
            } catch (Exception ignored) { }
        }
        if (text == null || text.isBlank())
            text = "Chào " + first + ", mình là " + me.get("fullName") + " bên Meta-mind-crew. Lâu rồi không thấy bạn ghé cộng đồng, dạo này việc học của bạn ổn chứ? " +
                    (upcoming().isEmpty() ? "Khi rảnh bạn ghé xem các dự án và bài chia sẻ mới nhé." : "Sắp tới có " + upcoming() + ", bạn tham gia cùng mọi người nhé.") + " Cần hỗ trợ gì cứ nhắn mình.";
        return Map.of("text", text.trim());
    }

    static String upcoming() {
        Map<String, Object> e = Database.queryOne("SELECT title, event_date FROM events WHERE event_date >= CURRENT_DATE ORDER BY event_date LIMIT 1");
        return e == null ? "" : "sự kiện \"" + e.get("title") + "\" ngày " + LocalDate.parse(String.valueOf(e.get("eventDate"))).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM"));
    }

    /** Gửi lời hỏi thăm: tin nhắn riêng trong Chat + thông báo (email nếu người nhận bật). */
    static Object sendCare(Ctx ctx) {
        AuthUser u = ctx.requirePermission("STAFF_VIEW");
        Map<String, Object> t = target(u, ctx.idParam());
        long oid = ((Number) t.get("id")).longValue();
        String text = ctx.str("text");
        if (text == null || text.trim().length() < 5) throw ApiException.badRequest("Tin nhắn quá ngắn");
        if (text.length() > 1000) throw ApiException.badRequest("Tin nhắn tối đa 1.000 ký tự");
        if (oid == u.id()) throw ApiException.badRequest("Không gửi cho chính mình");
        long a = Math.min(u.id(), oid), b = Math.max(u.id(), oid);
        String slug = "dm-" + a + "-" + b;
        Database.update("INSERT INTO chat_channels(slug, name, description, kind, sort_order) VALUES (?, 'Tin nhắn riêng', 'Chỉ hai người thấy', 'DM', 90) ON CONFLICT (slug) DO NOTHING", slug);
        Map<String, Object> c = Database.queryOne("SELECT id FROM chat_channels WHERE slug = ?", slug);
        Database.update("INSERT INTO chat_channel_members(channel_id, user_id) VALUES (?,?), (?,?) ON CONFLICT DO NOTHING", c.get("id"), u.id(), c.get("id"), oid);
        Database.update("INSERT INTO chat_messages(channel_id, user_id, body) VALUES (?,?,?)", c.get("id"), u.id(), text.trim());
        Map<String, Object> me = Database.queryOne("SELECT full_name FROM users WHERE id = ?", u.id());
        NotificationService.notify(oid, "MESSAGE", me.get("fullName") + " gửi lời hỏi thăm", NotificationService.snippet(text.trim(), 160), "chat.html#" + slug, u.id());
        Database.update("UPDATE users SET last_nudged_at = NOW() WHERE id = ?", oid);
        AuditService.action(ctx, "CARE_MESSAGE", "USER", oid, null, "Gửi lời hỏi thăm " + t.get("fullName"));
        return Map.of("ok", true, "slug", slug);
    }

    /** Thứ Hai 9:00: báo Leader/Admin số thành viên vắng quá 3 tuần. */
    public static void weeklyInactive() {
        ZonedDateTime now = ZonedDateTime.now(NotificationService.zone);
        if (now.getDayOfWeek() != java.time.DayOfWeek.MONDAY || now.getHour() != 9 || now.getMinute() >= 15) return;
        if (!SettingsService.flag("inactive_weekly", true)) return;
        for (var l : Database.query("SELECT id, role FROM users WHERE status = 'ACTIVE' AND role IN ('ADMIN','LEADER')")) {
            long lid = ((Number) l.get("id")).longValue();
            String sc = "ADMIN".equals(l.get("role")) ? "" : " AND (NOT EXISTS (SELECT 1 FROM group_members gm WHERE gm.user_id = u.id) OR EXISTS (SELECT 1 FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = u.id AND g.leader_id = " + lid + "))";
            long n = Database.count("SELECT COUNT(*) FROM users u WHERE u.status = 'ACTIVE' AND u.role = 'MEMBER' AND COALESCE(u.last_seen_at, u.created_at) < NOW() - INTERVAL '21 days' " +
                    "AND (u.last_nudged_at IS NULL OR u.last_nudged_at < NOW() - INTERVAL '30 days')" + sc);
            if (n > 0) NotificationService.webOnly(lid, "SYSTEM", n + " thành viên vắng hơn 3 tuần", "Gửi lời hỏi thăm có sẵn tin nhắn gợi ý ở Không gian Leader › Thành viên vắng lâu.", "admin/vang-lau.html", null);
        }
    }

    // ---------------- Có gì mới ----------------

    static Object changelog(Ctx ctx) {
        boolean staff = ctx.user != null && !"MEMBER".equals(ctx.user.role());
        List<Map<String, Object>> list = Database.query("SELECT id, version, title, body, audience, created_at FROM changelog WHERE is_published AND (audience = 'ALL' OR ?) ORDER BY id DESC LIMIT 30", staff);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("entries", list);
        out.put("seen", ctx.user == null ? null : Database.queryOne("SELECT changelog_seen_id FROM users WHERE id = ?", ctx.user.id()).get("changelogSeenId"));
        out.put("latest", list.isEmpty() ? 0 : list.get(0).get("id"));
        return out;
    }

    static Object seen(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.body().path("id").asLong(0);
        Database.update("UPDATE users SET changelog_seen_id = GREATEST(changelog_seen_id, ?) WHERE id = ?", id, u.id());
        return Map.of("ok", true);
    }

    static Object adminChangelog(Ctx ctx) {
        ctx.requirePermission("CHANGELOG_MANAGE");
        return Map.of("entries", Database.query("SELECT c.*, u.full_name AS author, (SELECT COUNT(*) FROM users x WHERE x.status = 'ACTIVE' AND x.changelog_seen_id >= c.id) AS seen_by " +
                "FROM changelog c LEFT JOIN users u ON u.id = c.created_by ORDER BY c.id DESC LIMIT 100"));
    }

    static Object saveChangelog(Ctx ctx) {
        AuthUser u = ctx.requirePermission("CHANGELOG_MANAGE");
        JsonNode b = ctx.body();
        String title = b.path("title").asText("").trim(), body = b.path("body").asText("").trim(), ver = b.path("version").asText("").trim();
        if (title.length() < 3 || title.length() > 200) throw ApiException.badRequest("Tiêu đề 3–200 ký tự");
        if (body.length() < 5 || body.length() > 5000) throw ApiException.badRequest("Nội dung 5–5.000 ký tự");
        if (ver.length() > 30) throw ApiException.badRequest("Phiên bản tối đa 30 ký tự");
        String aud = "STAFF".equals(b.path("audience").asText()) ? "STAFF" : "ALL";
        boolean pub = b.path("isPublished").asBoolean(true);
        long id;
        if (ctx.pathParams.containsKey("id")) {
            id = ctx.idParam();
            if (Database.update("UPDATE changelog SET version = ?, title = ?, body = ?, audience = ?, is_published = ? WHERE id = ?", ver.isEmpty() ? null : ver, title, body, aud, pub, id) == 0) throw ApiException.notFound("tin");
        } else id = Database.insert("INSERT INTO changelog(version, title, body, audience, is_published, created_by) VALUES (?,?,?,?,?,?)", ver.isEmpty() ? null : ver, title, body, aud, pub, u.id());
        AuditService.action(ctx, "CHANGELOG_SAVE", "CHANGELOG", id, null, "Lưu tin Có gì mới: " + title);
        return Map.of("ok", true, "id", id);
    }

    static Object deleteChangelog(Ctx ctx) {
        ctx.requirePermission("CHANGELOG_MANAGE");
        if (Database.update("DELETE FROM changelog WHERE id = ?", ctx.idParam()) == 0) throw ApiException.notFound("tin");
        return Map.of("ok", true);
    }

    /** AI viết lại ghi chú kỹ thuật thành tin "Có gì mới" dễ hiểu cho thành viên. */
    static Object changelogAi(Ctx ctx) {
        ctx.requirePermission("CHANGELOG_MANAGE");
        String notes = ctx.str("notes");
        if (notes == null || notes.trim().length() < 10) throw ApiException.badRequest("Ghi vài dòng về thay đổi trước đã");
        if (notes.length() > 4000) throw ApiException.badRequest("Tối đa 4.000 ký tự");
        if (!AiService.available()) throw ApiException.badRequest(AiAssist.NO_AI);
        String out = AiAssist.text("Bạn viết mục \"Có gì mới\" cho website cộng đồng sinh viên Meta-mind-crew. Từ ghi chú của ban điều phối, viết: dòng đầu là tiêu đề ngắn (dưới 70 ký tự), " +
                "sau đó một dòng trống, rồi 2–5 gạch đầu dòng \"- \" mô tả lợi ích cho thành viên bằng tiếng Việt đời thường, không thuật ngữ kỹ thuật, không emoji, không bịa tính năng.", notes.trim(), null, "changelog", 500, false);
        if (out == null || out.isBlank()) throw new ApiException(502, "AI chưa trả lời, thử lại sau");
        String[] parts = out.trim().split("\\n", 2);
        return Map.of("title", parts[0].replaceAll("^[#*\\s]+|[*]+$", "").trim(), "body", parts.length > 1 ? parts[1].trim() : "");
    }

    // ---------------- Trạng thái hệ thống ----------------

    /** Ghi một lần đo (gọi mỗi 15 phút). Mở/đóng sự cố tự động khi thành phần đổi trạng thái. */
    public static void recordStatus() {
        long t0 = System.nanoTime();
        boolean dbOk;
        try { Database.queryOne("SELECT 1 AS ok"); dbOk = true; } catch (Exception e) { dbOk = false; }
        int ms = (int) ((System.nanoTime() - t0) / 1_000_000);
        boolean mailOk = MailService.enabled();
        boolean aiOk = AiService.available() && !AiAssist.paused();
        if (!dbOk) return;                         // database lỗi thì không ghi được; khoảng trống sẽ hiện là sự cố
        Database.update("INSERT INTO status_checks(db_ok, db_ms, mail_ok, ai_ok) VALUES (?,?,?,?)", true, ms, mailOk, aiOk);
        incident("AI", AiService.available() && AiAssist.paused(), "Trợ lý AI tạm ngừng do lỗi liên tiếp");
        incident("DB", ms > 3000, "Cơ sở dữ liệu phản hồi chậm");
        // Khoảng trống > 40 phút giữa hai lần đo = máy chủ không chạy (đã tắt hoặc khởi động lại)
        Map<String, Object> gap = Database.queryOne("SELECT checked_at, LAG(checked_at) OVER (ORDER BY id) AS prev FROM status_checks ORDER BY id DESC LIMIT 1");
        if (gap != null && gap.get("prev") != null) {
            var prev = java.time.OffsetDateTime.parse(String.valueOf(gap.get("prev")));
            var cur = java.time.OffsetDateTime.parse(String.valueOf(gap.get("checkedAt")));
            if (java.time.Duration.between(prev, cur).toMinutes() > 40)
                Database.update("INSERT INTO status_incidents(component, title, started_at, resolved_at) VALUES ('API', 'Máy chủ không phản hồi', ?, ?)", prev, cur);
        }
        Database.update("DELETE FROM status_checks WHERE checked_at < NOW() - INTERVAL '90 days'");
    }

    static void incident(String comp, boolean bad, String title) {
        Map<String, Object> open = Database.queryOne("SELECT id FROM status_incidents WHERE component = ? AND resolved_at IS NULL ORDER BY id DESC LIMIT 1", comp);
        if (bad && open == null) Database.update("INSERT INTO status_incidents(component, title) VALUES (?,?)", comp, title);
        if (!bad && open != null) Database.update("UPDATE status_incidents SET resolved_at = NOW() WHERE id = ?", open.get("id"));
    }

    static Object status(Ctx ctx) {
        Map<String, Object> out = new LinkedHashMap<>();
        long t0 = System.nanoTime();
        Database.queryOne("SELECT 1 AS ok");
        int ms = (int) ((System.nanoTime() - t0) / 1_000_000);
        List<Map<String, Object>> comps = new ArrayList<>();
        comps.add(comp("API", "Máy chủ web", "OK", "Đang chạy"));
        comps.add(comp("DB", "Cơ sở dữ liệu", ms > 3000 ? "SLOW" : "OK", "Phản hồi " + ms + " ms"));
        comps.add(comp("MAIL", "Gửi email", MailService.enabled() ? "OK" : "OFF", MailService.enabled() ? "Đang bật" : "Chưa bật"));
        comps.add(comp("AI", "Trợ lý AI", !AiService.available() ? "OFF" : AiAssist.paused() ? "DOWN" : "OK",
                !AiService.available() ? "Chưa bật (web vẫn trả lời theo bộ quy tắc)" : AiAssist.paused() ? "Tạm ngừng do lỗi liên tiếp, tự thử lại sau 10 phút" : "Đang chạy"));
        comps.add(comp("BACKUP", "Sao lưu", "OK", DriveBackupService.enabled() ? "Mỗi đêm, bản tuần gửi lên Google Drive" : "Mỗi đêm"));
        out.put("components", comps);
        // 30 ngày: mỗi ngày số lần đo (kỳ vọng 96), có sự cố hay không
        List<Map<String, Object>> days = Database.query("WITH d AS (SELECT generate_series(CURRENT_DATE - 29, CURRENT_DATE, INTERVAL '1 day')::date AS day) " +
                "SELECT to_char(d.day, 'YYYY-MM-DD') AS day, (SELECT COUNT(*) FROM status_checks s WHERE (s.checked_at AT TIME ZONE ?)::date = d.day) AS checks, " +
                "(SELECT COUNT(*) FROM status_incidents i WHERE (i.started_at AT TIME ZONE ?)::date <= d.day AND COALESCE((i.resolved_at AT TIME ZONE ?)::date, CURRENT_DATE) >= d.day) AS incidents FROM d ORDER BY d.day",
                NotificationService.zone.getId(), NotificationService.zone.getId(), NotificationService.zone.getId());
        Map<String, Object> first = Database.queryOne("SELECT MIN(checked_at) AS t FROM status_checks");
        long expected = 0, got = 0;
        for (var d : days) {
            long c = ((Number) d.get("checks")).longValue(), inc = ((Number) d.get("incidents")).longValue();
            boolean tracked = first.get("t") != null && !LocalDate.parse((String) d.get("day")).isBefore(LocalDate.parse(String.valueOf(first.get("t")).substring(0, 10)));
            boolean today = LocalDate.parse((String) d.get("day")).equals(LocalDate.now(NotificationService.zone));
            String st = !tracked ? "NONE" : inc > 0 ? "INCIDENT" : (!today && c < 80) ? "PARTIAL" : "OK";
            d.put("state", st);
            if (tracked && !today) { expected += 96; got += Math.min(96, c); }
        }
        out.put("days", days);
        out.put("uptime30", expected == 0 ? null : Math.round(got * 1000.0 / expected) / 10.0);
        out.put("incidents", Database.query("SELECT component, title, started_at, resolved_at FROM status_incidents WHERE started_at > NOW() - INTERVAL '30 days' ORDER BY started_at DESC LIMIT 20"));
        out.put("checkedAt", java.time.Instant.now().toString());
        return out;
    }

    static Map<String, Object> comp(String key, String name, String state, String detail) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key); m.put("name", name); m.put("state", state); m.put("detail", detail);
        return m;
    }

}
