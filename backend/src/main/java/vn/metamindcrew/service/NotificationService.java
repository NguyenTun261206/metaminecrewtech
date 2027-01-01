package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;

import java.time.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thông báo trong web (chuông), cài đặt thông báo từng người, email (gửi ngay hoặc gom),
 * giờ yên lặng, và các nhắc việc tự động (việc sắp hạn, sự kiện sắp diễn ra, hàng chờ tồn đọng).
 */
public final class NotificationService {
    static final Pattern MENTION = Pattern.compile("(?<![\\w@])@([a-z0-9_.]{4,30})", Pattern.CASE_INSENSITIVE);
    static final ObjectMapper M = new ObjectMapper();

    /** Nhóm cài đặt → [nhãn, mô tả, web, email, âm thanh mặc định]. */
    public static final LinkedHashMap<String, Object[]> CATEGORIES = new LinkedHashMap<>();
    static {
        cat("MENTION", "Nhắc tên (@)", "Ai đó nhắc bạn hoặc trả lời tin nhắn của bạn", 1, 1, 1, 1);
        cat("COMMENT", "Bình luận và Hữu ích", "Bình luận, Hữu ích, câu trả lời được chọn", 1, 0, 0, 0);
        cat("FOLLOW", "Người và dự án đang theo dõi", "Người bạn theo dõi đăng bài, dự án bạn theo dõi có cập nhật", 1, 0, 0, 0);
        cat("MOD", "Kiểm duyệt (Admin, Leader)", "Bài chờ duyệt, báo cáo vi phạm, hồ sơ, tài liệu cần xem", 1, 1, 1, 1);
        cat("REVIEW", "Kết quả duyệt", "Bài, hồ sơ, tài liệu của bạn được duyệt hoặc cần sửa", 1, 1, 0, 0);
        cat("TASK", "Việc được giao và nhóm", "Giao việc mới, sắp tới hạn, quá hạn, vào nhóm, mượn đồ", 1, 1, 1, 1);
        cat("MSG", "Tin nhắn", "Tin nhắn riêng, Admin trả lời, tin nhắn gửi Admin", 1, 1, 1, 1);
        cat("EVENT", "Sự kiện, điểm danh, thông báo nhóm", "Sự kiện sắp diễn ra, vé, khảo sát, buổi học nhóm, bình chọn", 1, 1, 0, 1);
        cat("JOB", "Việc làm và thực tập", "Tin tuyển dụng hợp kỹ năng, đơn ứng tuyển", 1, 0, 0, 0);
        cat("REPORT", "Báo cáo", "Báo cáo tuần của các nhóm", 1, 0, 0, 0);
        cat("AI", "Trợ lý AI", "AI gợi ý lời giải, bản tin sáng", 1, 0, 0, 0);
        cat("NEWS", "Email chung từ ban điều phối", "Thư Admin gửi cho cả cộng đồng, nhóm hoặc người tham gia sự kiện", 1, 1, 0, 0);
        cat("SYSTEM", "Hệ thống", "Sao lưu, thông báo chung của Admin", 1, 0, 0, 0);
    }
    /** Luôn bật, không tắt được. */
    public static final String SECURITY = "SECURITY";

    static final Map<String, String> TYPE_CAT = new HashMap<>();
    static {
        map("NEWS", "NEWS");
        map("MENTION", "MENTION", "REPLY");
        map("COMMENT", "COMMENT", "LIKE", "SOLVED");
        map("FOLLOW", "FOLLOW", "FOLLOW_POST", "FOLLOW_PROJECT", "IDEA");
        map("JOB", "JOB", "JOB_APPLY");
        map("MOD", "MOD", "APPLICATION", "JOIN_REQUEST");
        map("REVIEW", "PROJECT", "GRADE", "POST_APPROVED", "POST_REVISION", "POST_HIDDEN", "PROFILE", "DOC");
        map("TASK", "TASK", "TASK_DUE", "GROUP", "LOAN");
        map("MSG", "DM", "MESSAGE", "MENTOR");
        map("EVENT", "EVENT", "ATTENDANCE", "POLL", "ANNOUNCE", "TICKET", "SURVEY", "STUDY");
        map("REPORT", "REPORT");
        map("AI", "AI_ANSWER", "AI_DIGEST");
        map("SYSTEM", "SYSTEM", "HEALTH");
        map(SECURITY, SECURITY);
    }

    private NotificationService() {}

    static void cat(String k, String label, String hint, int web, int email, int sound, int telegram) {
        CATEGORIES.put(k, new Object[]{label, hint, web, email, sound, telegram});
    }
    static void map(String cat, String... types) { for (String t : types) TYPE_CAT.put(t, cat); }

    public static String categoryOf(String type) { return TYPE_CAT.getOrDefault(type, "SYSTEM"); }

    /** Cài đặt của một người (đã trộn với mặc định). */
    public static ObjectNode prefs(long userId) {
        Map<String, Object> row = Database.queryOne("SELECT prefs::text AS prefs, quiet_from, quiet_to, digest FROM notification_prefs WHERE user_id = ?", userId);
        JsonNode saved = null;
        try { if (row != null) saved = M.readTree((String) row.get("prefs")); } catch (Exception ignored) {}
        ObjectNode out = M.createObjectNode();
        ObjectNode p = out.putObject("prefs");
        for (var e : CATEGORIES.entrySet()) {
            ArrayNode a = p.putArray(e.getKey());
            JsonNode s = saved == null ? null : saved.get(e.getKey());
            for (int i = 0; i < 4; i++) {
                boolean def = ((Integer) e.getValue()[2 + i]) == 1;
                a.add(s != null && s.isArray() && s.size() > i ? s.get(i).asBoolean(def) : def);
            }
        }
        out.put("quietFrom", row == null ? "" : Objects.toString(row.get("quietFrom"), ""));
        out.put("quietTo", row == null ? "" : Objects.toString(row.get("quietTo"), ""));
        out.put("digest", row == null ? "now" : Objects.toString(row.get("digest"), "now"));
        return out;
    }

    public static void savePrefs(long userId, JsonNode body) {
        ObjectNode clean = M.createObjectNode();
        JsonNode in = body.path("prefs");
        for (String k : CATEGORIES.keySet()) {
            JsonNode a = in.get(k);
            if (a == null || !a.isArray()) continue;
            ArrayNode o = clean.putArray(k);
            for (int i = 0; i < 4; i++) o.add(a.size() > i && a.get(i).asBoolean());
        }
        String qf = time(body.path("quietFrom").asText("")), qt = time(body.path("quietTo").asText(""));
        String digest = body.path("digest").asText("now");
        if (!Set.of("now", "day", "week").contains(digest)) digest = "now";
        Database.update("INSERT INTO notification_prefs(user_id, prefs, quiet_from, quiet_to, digest, updated_at) VALUES (?, ?::jsonb, ?, ?, ?, NOW()) " +
                "ON CONFLICT (user_id) DO UPDATE SET prefs = EXCLUDED.prefs, quiet_from = EXCLUDED.quiet_from, quiet_to = EXCLUDED.quiet_to, digest = EXCLUDED.digest, updated_at = NOW()",
                userId, clean.toString(), qf, qt, digest);
    }

    static String time(String s) { return s.matches("^([01]\\d|2[0-3]):[0-5]\\d$") ? s : null; }

    public static ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");

    static boolean inQuiet(String from, String to) {
        if (from == null || to == null || from.isEmpty() || to.isEmpty()) return false;
        LocalTime now = LocalTime.now(zone), f = LocalTime.parse(from), t = LocalTime.parse(to);
        return f.isBefore(t) ? !now.isBefore(f) && now.isBefore(t) : !now.isBefore(f) || now.isBefore(t);
    }

    public static void notify(long userId, String type, String title, String body, String link, Long actorId) {
        if (actorId != null && actorId == userId) return;
        try {
            String cat = categoryOf(type);
            boolean webOn = true, emailOn = SECURITY.equals(cat), quiet = false, tgOn = SECURITY.equals(cat);
            String digest = "now";
            if (!SECURITY.equals(cat)) {
                ObjectNode p = prefs(userId);
                JsonNode a = p.path("prefs").path(cat);
                webOn = a.path(0).asBoolean(true);
                emailOn = a.path(1).asBoolean(false);
                tgOn = a.path(3).asBoolean(false);
                quiet = inQuiet(p.path("quietFrom").asText(), p.path("quietTo").asText());
                digest = p.path("digest").asText("now");
            }
            if (!webOn && !emailOn && !tgOn) return;
            // Gộp thông báo lặp lại (Hữu ích trên cùng bài, bình luận trên cùng bài) trong 6 giờ khi chưa đọc
            if (("LIKE".equals(type) || "COMMENT".equals(type)) && link != null) {
                Map<String, Object> old = Database.queryOne("SELECT id, hits FROM notifications WHERE user_id = ? AND type = ? AND link = ? AND read_at IS NULL " +
                        "AND created_at > NOW() - INTERVAL '6 hours' ORDER BY id DESC LIMIT 1", userId, type, link);
                if (old != null) {
                    int hits = ((Number) old.get("hits")).intValue() + 1;
                    String merged = "LIKE".equals(type) ? hits + " người thấy bài của bạn hữu ích" : hits + " bình luận mới trên bài của bạn";
                    Database.update("UPDATE notifications SET hits = ?, title = ?, body = ?, actor_id = ?, created_at = NOW() WHERE id = ?",
                            hits, merged, body == null ? null : cut(body, 400), actorId, old.get("id"));
                    LiveBus.noti(userId, Map.of("category", cat, "title", merged));
                    return;
                }
            }
            boolean mailNow = emailOn && MailService.enabled() && (SECURITY.equals(cat) || SettingsService.flag("email_notifications", true));
            String emailState = null;
            if (mailNow) emailState = (SECURITY.equals(cat) || ("now".equals(digest) && !quiet)) ? "SENT" : "PENDING";
            Database.update("INSERT INTO notifications(user_id, type, category, title, body, link, actor_id, email_state, read_at) VALUES (?,?,?,?,?,?,?,?, " +
                            (webOn ? "NULL" : "NOW()") + ")",
                    userId, type, cat, cut(title, 200), body == null ? null : cut(body, 400), link, actorId, emailState);
            if (webOn) LiveBus.noti(userId, Map.of("category", cat, "title", cut(title, 200)));
            if ("SENT".equals(emailState)) sendOne(userId, title, body, link);
            if (tgOn && (!quiet || SECURITY.equals(cat)) && TelegramService.enabled()) TelegramService.notifyUser(userId, title, body, link);
        } catch (Exception ignored) {
            // thông báo là phụ, không làm hỏng thao tác chính
        }
    }

    /** Thông báo chỉ hiện trên web (email đã gửi riêng, đầy đủ hơn). */
    public static void webOnly(long userId, String type, String title, String body, String link, Long actorId) {
        try {
            String cat = categoryOf(type);
            if (!prefs(userId).path("prefs").path(cat).path(0).asBoolean(true)) return;
            Database.update("INSERT INTO notifications(user_id, type, category, title, body, link, actor_id) VALUES (?,?,?,?,?,?,?)",
                    userId, type, cat, cut(title, 200), body == null ? null : cut(body, 400), link, actorId);
            LiveBus.noti(userId, Map.of("category", cat, "title", cut(title, 200)));
        } catch (Exception ignored) { }
    }

    public static boolean wantsEmail(long userId, String type) {
        return prefs(userId).path("prefs").path(categoryOf(type)).path(1).asBoolean(false);
    }

    static void sendOne(long userId, String title, String body, String link) {
        // Chỉ gửi tới email đã xác thực (tránh gửi nhầm vào hộp thư người khác khi gõ sai email)
        Map<String, Object> u = Database.queryOne("SELECT email, full_name FROM users WHERE id = ? AND status = 'ACTIVE' AND email_verified_at IS NOT NULL", userId);
        if (u == null || u.get("email") == null) return;
        MailService.sendAsync((String) u.get("email"), title,
                "<p>Chào " + MailService.esc((String) u.get("fullName")) + ",</p><p><b>" + MailService.esc(title) + "</b></p>" +
                (body == null ? "" : "<p>" + MailService.esc(body) + "</p>") +
                (link == null ? "" : "<p><a href=\"" + MailService.siteUrl() + "/" + link + "\">Mở Meta-mind-crew</a></p>") +
                "<p style=\"color:#777;font-size:12px\">Đổi cách nhận thông báo ở mục Cài đặt thông báo.</p>");
    }

    public static void notifyMany(Collection<Long> users, String type, String title, String body, String link, Long actorId) {
        for (Long u : new LinkedHashSet<>(users)) if (u != null) notify(u, type, title, body, link, actorId);
    }

    /** Tất cả Admin đang hoạt động. */
    public static List<Long> admins() {
        return ids(Database.query("SELECT id FROM users WHERE role = 'ADMIN' AND status = 'ACTIVE'"));
    }

    /** Admin + Leader phụ trách tác giả này (Leader của nhóm tác giả, hoặc mọi Leader nếu tác giả chưa vào nhóm). */
    public static List<Long> moderatorsFor(long authorId) {
        return ids(Database.query("SELECT u.id FROM users u WHERE u.status = 'ACTIVE' AND (u.role = 'ADMIN' OR (u.role = 'LEADER' AND (" +
                "EXISTS (SELECT 1 FROM crew_groups g JOIN group_members gm ON gm.group_id = g.id WHERE g.leader_id = u.id AND gm.user_id = ?) OR " +
                "NOT EXISTS (SELECT 1 FROM group_members gm WHERE gm.user_id = ?))))", authorId, authorId));
    }

    static List<Long> ids(List<Map<String, Object>> rows) {
        List<Long> out = new ArrayList<>();
        for (var r : rows) out.add(((Number) r.get("id")).longValue());
        return out;
    }

    /** Tài khoản được nhắc bằng @tên_đăng_nhập trong đoạn văn. */
    public static Set<Long> mentioned(String text) {
        Set<String> names = new LinkedHashSet<>();
        Matcher m = MENTION.matcher(text == null ? "" : text);
        while (m.find() && names.size() < 10) names.add(m.group(1).toLowerCase(Locale.ROOT));
        Set<Long> ids = new LinkedHashSet<>();
        for (String n : names) {
            if (n.equals("tro-ly") || n.equals("troly")) continue;
            Map<String, Object> r = Database.queryOne("SELECT id FROM users WHERE username = ? AND status = 'ACTIVE'", n);
            if (r != null) ids.add(((Number) r.get("id")).longValue());
        }
        return ids;
    }

    /** Ghi nhận thiết bị đăng nhập; báo bảo mật khi gặp thiết bị lạ (trừ lần đầu tiên của tài khoản). */
    public static void deviceLogin(long userId, String userAgent, String ip) {
        try {
            String ua = userAgent == null ? "" : userAgent;
            String label = deviceLabel(ua);
            String hash = Integer.toHexString((label + "|" + ua).hashCode());
            boolean hasAny = Database.count("SELECT COUNT(*) FROM known_devices WHERE user_id = ?", userId) > 0;
            int added = Database.update("INSERT INTO known_devices(user_id, ua_hash, label) VALUES (?,?,?) ON CONFLICT DO NOTHING", userId, hash, label);
            if (added > 0 && hasAny) notify(userId, SECURITY, "Đăng nhập từ thiết bị mới: " + label,
                    "Địa chỉ IP " + (ip == null ? "không rõ" : ip) + ". Nếu không phải bạn, hãy đổi mật khẩu ngay.", null, null);
        } catch (Exception ignored) {}
    }

    public static String deviceLabel(String ua) {
        String os = ua.contains("Windows") ? "Windows" : ua.contains("Android") ? "Android" : ua.contains("iPhone") || ua.contains("iPad") ? "iOS"
                : ua.contains("Mac OS") ? "macOS" : ua.contains("Linux") ? "Linux" : "Thiết bị khác";
        String br = ua.contains("Edg/") ? "Edge" : ua.contains("OPR/") ? "Opera" : ua.contains("Chrome/") ? "Chrome" : ua.contains("Firefox/") ? "Firefox"
                : ua.contains("Safari/") ? "Safari" : "Trình duyệt khác";
        return br + " trên " + os;
    }

    static String cut(String s, int n) { return s.length() > n ? s.substring(0, n - 1) + "…" : s; }

    public static String snippet(String s, int n) {
        if (s == null) return "";
        s = s.replaceAll("\\s+", " ").trim();
        return cut(s, n);
    }

    // ------------------------------------------------------------------
    //  Việc chạy định kỳ: gom email, nhắc hạn việc, nhắc sự kiện, hàng chờ tồn đọng, bản tin sáng
    // ------------------------------------------------------------------

    public static void startScheduler(String tz) {
        try { zone = ZoneId.of(tz); } catch (Exception ignored) {}
        ScheduledExecutorService ses = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "notify-jobs");
            t.setDaemon(true);
            return t;
        });
        ses.scheduleAtFixedRate(NotificationService::tick, 2, 15, TimeUnit.MINUTES);
    }

    static void tick() {
        try { sendDigests(); } catch (Exception e) { System.err.println("[NOTIFY] digest: " + e.getMessage()); }
        try { taskReminders(); } catch (Exception e) { System.err.println("[NOTIFY] task: " + e.getMessage()); }
        try { eventReminders(); } catch (Exception e) { System.err.println("[NOTIFY] event: " + e.getMessage()); }
        try { staleQueue(); } catch (Exception e) { System.err.println("[NOTIFY] queue: " + e.getMessage()); }
        try { morningDigest(); } catch (Exception e) { System.err.println("[NOTIFY] digest-am: " + e.getMessage()); }
        if (ZonedDateTime.now(zone).getMinute() < 15) { try { vn.metamindcrew.controller.OpsController.autoCheck(); } catch (Exception e) { System.err.println("[NOTIFY] health: " + e.getMessage()); } }
        try { vn.metamindcrew.controller.PulseController.recordStatus(); } catch (Exception e) { System.err.println("[STATUS] " + e.getMessage()); }
        try { vn.metamindcrew.controller.TrustController.remindDeletion(); vn.metamindcrew.controller.TrustController.purgeDeleted(); } catch (Exception e) { System.err.println("[PURGE] " + e.getMessage()); }
        try { PlannerService.tick(); } catch (Exception e) { System.err.println("[PLANNER] " + e.getMessage()); }
        try { vn.metamindcrew.controller.PathController.weeklyBuddies(); } catch (Exception e) { System.err.println("[BUDDY] " + e.getMessage()); }
        try { vn.metamindcrew.controller.PulseController.weeklyInactive(); } catch (Exception e) { System.err.println("[INACTIVE] " + e.getMessage()); }
        try { NewsletterService.tick(); } catch (Exception e) { System.err.println("[NOTIFY] newsletter: " + e.getMessage()); }
        try { if (ZonedDateTime.now(zone).getHour() == 3 && ZonedDateTime.now(zone).getMinute() < 15) Database.update("DELETE FROM login_events WHERE created_at < NOW() - INTERVAL '90 days'"); } catch (Exception ignored) { }
        try { weeklyInsight(); } catch (Exception e) { System.err.println("[NOTIFY] insight: " + e.getMessage()); }
        try { vn.metamindcrew.controller.OrgController.loanReminders(); } catch (Exception e) { System.err.println("[NOTIFY] loan: " + e.getMessage()); }
        try { vn.metamindcrew.controller.SocialController.studyReminders(); } catch (Exception e) { System.err.println("[NOTIFY] study: " + e.getMessage()); }
        try { vn.metamindcrew.controller.SocialController.sendSurveys(); } catch (Exception e) { System.err.println("[NOTIFY] survey: " + e.getMessage()); }
    }

    /** Gửi email gom: theo ngày lúc 20:00, theo tuần tối Chủ nhật; người "gửi ngay" nhưng đang giờ yên lặng thì gửi khi hết giờ. */
    static void sendDigests() {
        if (!MailService.enabled()) return;
        ZonedDateTime now = ZonedDateTime.now(zone);
        List<Map<String, Object>> users = Database.query("SELECT DISTINCT n.user_id FROM notifications n WHERE n.email_state = 'PENDING'");
        for (var r : users) {
            long uid = ((Number) r.get("userId")).longValue();
            ObjectNode p = prefs(uid);
            if (inQuiet(p.path("quietFrom").asText(), p.path("quietTo").asText())) continue;
            String d = p.path("digest").asText("now");
            Map<String, Object> last = Database.queryOne("SELECT last_digest_at FROM notification_prefs WHERE user_id = ?", uid);
            ZonedDateTime lastAt = last == null || last.get("lastDigestAt") == null ? null : Instant.parse(String.valueOf(last.get("lastDigestAt"))).atZone(zone);
            boolean due = switch (d) {
                case "day" -> now.getHour() >= 20 && (lastAt == null || lastAt.toLocalDate().isBefore(now.toLocalDate()));
                case "week" -> now.getDayOfWeek() == DayOfWeek.SUNDAY && now.getHour() >= 20 && (lastAt == null || lastAt.isBefore(now.minusDays(6)));
                default -> true;
            };
            if (!due) continue;
            List<Map<String, Object>> items = Database.query("SELECT id, title, body, link FROM notifications WHERE user_id = ? AND email_state = 'PENDING' ORDER BY id LIMIT 40", uid);
            if (items.isEmpty()) continue;
            Map<String, Object> u = Database.queryOne("SELECT email, full_name FROM users WHERE id = ? AND status = 'ACTIVE' AND email_verified_at IS NOT NULL", uid);
            if (u != null && u.get("email") != null) {
                StringBuilder html = new StringBuilder("<p>Chào " + MailService.esc((String) u.get("fullName")) + ", bạn có " + items.size() + " thông báo mới:</p><ul>");
                for (var it : items) html.append("<li><b>").append(MailService.esc((String) it.get("title"))).append("</b>")
                        .append(it.get("body") == null ? "" : " – " + MailService.esc((String) it.get("body"))).append("</li>");
                html.append("</ul><p><a href=\"").append(MailService.siteUrl()).append("/thong-bao.html\">Xem tất cả thông báo</a></p>");
                MailService.sendAsync((String) u.get("email"), "Meta-mind-crew: " + items.size() + " thông báo mới", html.toString());
            }
            Database.update("UPDATE notifications SET email_state = 'SENT' WHERE user_id = ? AND email_state = 'PENDING' AND id <= ?", uid, items.get(items.size() - 1).get("id"));
            Database.update("INSERT INTO notification_prefs(user_id, last_digest_at) VALUES (?, NOW()) ON CONFLICT (user_id) DO UPDATE SET last_digest_at = NOW()", uid);
        }
    }

    /** Nhắc việc còn 1 ngày tới hạn (một lần) và báo Leader khi việc quá hạn. */
    static void taskReminders() {
        LocalDate today = LocalDate.now(zone);
        for (var t : Database.query("SELECT t.id, t.title, t.assignee_id, t.due_date, g.leader_id, g.name AS group_name FROM group_tasks t JOIN crew_groups g ON g.id = t.group_id " +
                "WHERE t.status <> 'DONE' AND t.assignee_id IS NOT NULL AND t.due_date IS NOT NULL AND t.reminded_at IS NULL AND t.due_date <= ?", today.plusDays(1))) {
            LocalDate due = LocalDate.parse(String.valueOf(t.get("dueDate")));
            long assignee = ((Number) t.get("assigneeId")).longValue();
            if (due.isBefore(today)) {
                notify(assignee, "TASK_DUE", "Việc đã quá hạn: " + t.get("title"), "Hạn " + due + ". Cập nhật trạng thái ở Tài khoản của tôi.", "tai-khoan.html#viec", null);
                if (t.get("leaderId") != null) notify(((Number) t.get("leaderId")).longValue(), "TASK_DUE", "Việc quá hạn trong " + t.get("groupName") + ": " + t.get("title"),
                        "Hạn " + due, "admin/khong-gian-leader.html", null);
            } else {
                notify(assignee, "TASK_DUE", (due.equals(today) ? "Hôm nay là hạn: " : "Ngày mai tới hạn: ") + t.get("title"), "Hạn " + due, "tai-khoan.html#viec", null);
            }
            Database.update("UPDATE group_tasks SET reminded_at = NOW() WHERE id = ?", t.get("id"));
        }
    }

    /** Nhắc người đã đăng ký sự kiện diễn ra ngày mai (một lần). */
    static void eventReminders() {
        LocalDate tomorrow = LocalDate.now(zone).plusDays(1);
        boolean mail = MailService.enabled() && SettingsService.flag("event_reminder_email", true);
        for (var e : Database.query("SELECT id, title, event_date, start_time, end_time, location, is_online, meet_link FROM events WHERE event_date = ? AND reminded_at IS NULL", tomorrow)) {
            Database.update("UPDATE events SET reminded_at = NOW() WHERE id = ?", e.get("id"));
            if (!mail) {
                List<Long> users = ids(Database.query("SELECT DISTINCT user_id AS id FROM event_registrations WHERE event_id = ? AND user_id IS NOT NULL", e.get("id")));
                notifyMany(users, "EVENT", "Ngày mai diễn ra: " + e.get("title"), "Bạn đã đăng ký sự kiện này.", "su-kien.html", null);
                continue;
            }
            // Email riêng từng người (có mã vé) + thông báo trên web; người đăng ký không có tài khoản cũng nhận qua email đã điền
            List<Map<String, Object>> regs = Database.query("SELECT r.id, r.user_id, r.full_name, " +
                    "CASE WHEN r.user_id IS NULL THEN r.email WHEN u.email_verified_at IS NOT NULL THEN u.email END AS email " +
                    "FROM event_registrations r LEFT JOIN users u ON u.id = r.user_id WHERE r.event_id = ? AND r.reminder_emailed_at IS NULL", e.get("id"));
            String title = "Ngày mai diễn ra: " + e.get("title");
            for (var r : regs) if (r.get("userId") != null) webOnly(((Number) r.get("userId")).longValue(), "EVENT", title, "Bạn đã đăng ký sự kiện này. Vé QR ở Tài khoản của tôi › Sự kiện.", "su-kien.html", null);
            Thread.startVirtualThread(() -> {
                for (var r : regs) {
                    String to = (String) r.get("email");
                    if (to == null || to.isBlank()) continue;
                    String code = vn.metamindcrew.controller.GrowthController.ensureTicket(((Number) r.get("id")).longValue());
                    boolean ok = MailService.send(to, title, eventEmail(e, (String) r.get("fullName"), code, r.get("userId") != null));
                    if (ok) Database.update("UPDATE event_registrations SET reminder_emailed_at = NOW() WHERE id = ?", r.get("id"));
                    try { Thread.sleep(550); } catch (InterruptedException ex) { return; }
                }
            });
        }
    }

    /** Thư nhắc sự kiện: giờ, địa điểm, mã vé, nút thêm vào Google Calendar. */
    public static String eventEmail(Map<String, Object> e, String name, String ticket, boolean hasAccount) {
        String site = MailService.siteUrl();
        LocalDate d = LocalDate.parse(String.valueOf(e.get("eventDate")));
        String st = (String) e.get("startTime"), et = (String) e.get("endTime");
        boolean online = Boolean.TRUE.equals(e.get("isOnline"));
        String where = online ? "Trực tuyến" : e.get("location") == null ? "Ban tổ chức sẽ thông báo" : (String) e.get("location");
        String when = d.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", new Locale("vi", "VN"))) +
                (st != null ? ", " + st + (et != null ? " – " + et : "") : "");
        String dates;
        if (st != null && st.matches("\\d{1,2}:\\d{2}")) {
            java.time.LocalDateTime a = d.atTime(java.time.LocalTime.parse(st.length() == 4 ? "0" + st : st));
            java.time.LocalDateTime b = et != null && et.matches("\\d{1,2}:\\d{2}") ? d.atTime(java.time.LocalTime.parse(et.length() == 4 ? "0" + et : et)) : a.plusHours(2);
            if (!b.isAfter(a)) b = a.plusHours(2);
            var f = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
            dates = a.format(f) + "/" + b.format(f);
        } else {
            var f = java.time.format.DateTimeFormatter.BASIC_ISO_DATE;
            dates = d.format(f) + "/" + d.plusDays(1).format(f);
        }
        String enc = java.net.URLEncoder.encode(String.valueOf(e.get("title")), java.nio.charset.StandardCharsets.UTF_8);
        String gcal = "https://calendar.google.com/calendar/render?action=TEMPLATE&text=" + enc + "&dates=" + dates + "&ctz=" + zone.getId() +
                "&location=" + java.net.URLEncoder.encode(where, java.nio.charset.StandardCharsets.UTF_8) +
                "&details=" + java.net.URLEncoder.encode("Meta-mind-crew · " + site + "/su-kien.html" + (ticket != null ? " · Mã vé " + ticket : ""), java.nio.charset.StandardCharsets.UTF_8);
        StringBuilder h = new StringBuilder();
        h.append("<p>Chào ").append(MailService.esc(name == null ? "bạn" : name)).append(",</p>")
         .append("<p>Ngày mai là sự kiện bạn đã đăng ký:</p>")
         .append("<p style=\"font-size:18px;font-weight:bold;margin:8px 0\">").append(MailService.esc(String.valueOf(e.get("title")))).append("</p>")
         .append("<p style=\"margin:0 0 4px\"><b>Thời gian:</b> ").append(MailService.esc(when)).append("</p>")
         .append("<p style=\"margin:0 0 4px\"><b>Địa điểm:</b> ").append(MailService.esc(where)).append("</p>");
        if (online && e.get("meetLink") != null) h.append("<p style=\"margin:0 0 4px\"><b>Phòng họp:</b> <a href=\"").append(MailService.esc(String.valueOf(e.get("meetLink")))).append("\">Vào phòng họp</a></p>");
        if (ticket != null) h.append("<div style=\"margin:16px 0;padding:14px;border:1px dashed #760009;border-radius:8px;text-align:center\">")
                .append("<div style=\"font-size:13px;color:#59413E\">Mã vé của bạn</div>")
                .append("<div style=\"font-family:Consolas,monospace;font-size:24px;letter-spacing:3px;font-weight:bold;color:#760009\">").append(MailService.esc(ticket)).append("</div>")
                .append("<div style=\"font-size:13px;color:#59413E\">").append(hasAccount ? "Đưa mã QR ở Tài khoản của tôi › Sự kiện cho ban tổ chức quét, hoặc đọc mã này." : "Đọc mã này cho ban tổ chức khi tới nơi.").append("</div></div>");
        h.append("<p><a href=\"").append(MailService.esc(gcal)).append("\" style=\"display:inline-block;background:#760009;color:#ffffff;text-decoration:none;padding:10px 18px;border-radius:6px;font-weight:bold\">Thêm vào Google Calendar</a>");
        if (hasAccount) h.append(" &nbsp;<a href=\"").append(site).append("/tai-khoan.html#su-kien\" style=\"color:#760009\">Mở vé QR</a>");
        h.append("</p><p style=\"color:#777;font-size:12px\">Bạn nhận thư này vì đã đăng ký sự kiện trên Meta-mind-crew.</p>");
        return h.toString();
    }

    /** Nhắc và chuyển cấp: bài chờ duyệt / báo cáo vi phạm chưa xử lý quá N ngày -> nhắc Leader phụ trách; quá M ngày -> chuyển lên Admin. */
    static void staleQueue() {
        int remind = SettingsService.integer("escalate_remind_days", 2), admin = SettingsService.integer("escalate_admin_days", 4);
        for (var p : Database.query("SELECT id, title, author_id, created_at < NOW() - make_interval(days => ?) AS to_admin, reminded_at IS NULL AS fresh, escalated_at IS NULL AS not_escalated " +
                "FROM community_posts WHERE status = 'PENDING' AND created_at < NOW() - make_interval(days => ?) AND (reminded_at IS NULL OR escalated_at IS NULL) LIMIT 50", admin, remind)) {
            long author = ((Number) p.get("authorId")).longValue();
            if (Boolean.TRUE.equals(p.get("toAdmin")) && Boolean.TRUE.equals(p.get("notEscalated"))) {
                notifyMany(admins(), "MOD", "Chuyển lên Admin: bài chờ duyệt quá " + admin + " ngày", snippet((String) p.get("title"), 140), "admin/khong-gian-leader.html", null);
                Database.update("UPDATE community_posts SET escalated_at = NOW(), reminded_at = COALESCE(reminded_at, NOW()) WHERE id = ?", p.get("id"));
            } else if (Boolean.TRUE.equals(p.get("fresh"))) {
                List<Long> leaders = new ArrayList<>(moderatorsFor(author));
                leaders.removeAll(admins());
                notifyMany(leaders.isEmpty() ? admins() : leaders, "MOD", "Nhắc: bài chờ duyệt quá " + remind + " ngày", snippet((String) p.get("title"), 140), "admin/khong-gian-leader.html", null);
                Database.update("UPDATE community_posts SET reminded_at = NOW() WHERE id = ?", p.get("id"));
            }
        }
        for (var r : Database.query("SELECT id, reason, created_at < NOW() - make_interval(days => ?) AS to_admin, reminded_at IS NULL AS fresh, escalated_at IS NULL AS not_escalated " +
                "FROM content_reports WHERE status = 'OPEN' AND created_at < NOW() - make_interval(days => ?) AND (reminded_at IS NULL OR escalated_at IS NULL) LIMIT 50", admin, remind)) {
            if (Boolean.TRUE.equals(r.get("toAdmin")) && Boolean.TRUE.equals(r.get("notEscalated"))) {
                notifyMany(admins(), "MOD", "Chuyển lên Admin: báo cáo vi phạm chưa xử lý quá " + admin + " ngày", r.get("reason") == null ? null : snippet((String) r.get("reason"), 140), "admin/khong-gian-leader.html", null);
                Database.update("UPDATE content_reports SET escalated_at = NOW(), reminded_at = COALESCE(reminded_at, NOW()) WHERE id = ?", r.get("id"));
            } else if (Boolean.TRUE.equals(r.get("fresh"))) {
                List<Long> leaders = ids(Database.query("SELECT id FROM users WHERE role = 'LEADER' AND status = 'ACTIVE'"));
                notifyMany(leaders.isEmpty() ? admins() : leaders, "MOD", "Nhắc: báo cáo vi phạm chưa xử lý quá " + remind + " ngày",
                        r.get("reason") == null ? null : snippet((String) r.get("reason"), 140), "admin/khong-gian-leader.html", null);
                Database.update("UPDATE content_reports SET reminded_at = NOW() WHERE id = ?", r.get("id"));
            }
        }
    }

    /** 7:00 mỗi sáng: "Hôm nay bạn cần làm gì" cho người hoạt động trong 30 ngày, nếu có việc. AI viết lại cho tự nhiên khi có khóa. */
    static void morningDigest() {
        ZonedDateTime now = ZonedDateTime.now(zone);
        if (now.getHour() != 7 || !SettingsService.flag("ai_morning_digest", true)) return;
        for (var r : Database.query("SELECT id, full_name, role FROM users WHERE status = 'ACTIVE' AND last_seen_at > NOW() - INTERVAL '30 days' " +
                "AND NOT EXISTS (SELECT 1 FROM notifications n WHERE n.user_id = users.id AND n.type = 'AI_DIGEST' AND n.created_at > NOW() - INTERVAL '20 hours') LIMIT 500")) {
            long uid = ((Number) r.get("id")).longValue();
            boolean staff = !"MEMBER".equals(r.get("role"));
            @SuppressWarnings("unchecked") List<String> lines = (List<String>) summary(uid, staff).get("lines");
            List<String> real = new ArrayList<>(lines);
            real.removeIf(l -> l.endsWith("thông báo chưa đọc"));
            if (real.isEmpty()) continue;
            String body = String.join(" · ", real);
            if (AiAssist.on("ai_morning_digest")) {
                String ai = AiAssist.text("Bạn là trợ lý của cộng đồng sinh viên Meta-mind-crew. Viết 1-2 câu tiếng Việt thân thiện, chào buổi sáng và nhắc việc cần làm hôm nay. " +
                        "Chỉ dùng thông tin được cung cấp, không bịa thêm.", "Tên: " + r.get("fullName") + ". Việc hôm nay: " + body, null, "morning_digest", 160, false);
                if (ai != null && !ai.isBlank() && ai.length() < 380) body = ai;
            }
            notify(uid, "AI_DIGEST", "Bản tin sáng: hôm nay bạn cần làm gì", body, staff ? "admin/thong-bao.html" : "thong-bao.html", null);
        }
    }

    /** 8:00 sáng thứ Hai: gửi Admin bản phân tích tuần. */
    static void weeklyInsight() {
        ZonedDateTime now = ZonedDateTime.now(zone);
        if (now.getDayOfWeek() != DayOfWeek.MONDAY || now.getHour() != 8 || !SettingsService.flag("ai_weekly_insight", true)) return;
        for (Long a : admins()) {
            if (Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'REPORT' AND title LIKE 'Phân tích tuần%' AND created_at > NOW() - INTERVAL '5 days'", a) > 0) continue;
            Map<String, Object> ins = vn.metamindcrew.controller.FeatureController.buildInsight(null);
            @SuppressWarnings("unchecked") List<String> rules = (List<String>) ins.get("rules");
            String body = ins.get("ai") != null ? (String) ins.get("ai") : String.join(" ", rules);
            notify(a, "REPORT", "Phân tích tuần của cộng đồng", snippet(body, 390), "admin/bao-cao.html", null);
        }
    }

    /** Tóm tắt hôm nay cho người dùng (luật cố định; thêm 1 câu AI nếu có khóa). */
    public static Map<String, Object> summary(long userId, boolean staff) {
        List<String> lines = new ArrayList<>();
        long unread = Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL", userId);
        if (unread > 0) lines.add(unread + " thông báo chưa đọc");
        long tasks = Database.count("SELECT COUNT(*) FROM group_tasks WHERE assignee_id = ? AND status <> 'DONE' AND due_date IS NOT NULL AND due_date <= CURRENT_DATE + 2", userId);
        if (tasks > 0) lines.add(tasks + " việc của bạn tới hạn trong 2 ngày");
        if (staff) {
            long pending = Database.count("SELECT COUNT(*) FROM community_posts WHERE status = 'PENDING'");
            long reports = Database.count("SELECT COUNT(*) FROM content_reports WHERE status = 'OPEN'");
            long profiles = Database.count("SELECT COUNT(*) FROM profile_requests WHERE status = 'PENDING'");
            long msgs = Database.count("SELECT COUNT(*) FROM admin_messages WHERE NOT is_read");
            if (pending > 0) lines.add(pending + " bài chờ duyệt");
            if (reports > 0) lines.add(reports + " báo cáo vi phạm chưa xử lý");
            if (profiles > 0) lines.add(profiles + " hồ sơ chờ duyệt");
            if (msgs > 0) lines.add(msgs + " tin nhắn gửi Admin chưa đọc");
        }
        long events = Database.count("SELECT COUNT(*) FROM events WHERE event_date BETWEEN CURRENT_DATE AND CURRENT_DATE + 3");
        if (events > 0) lines.add(events + " sự kiện trong 3 ngày tới");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("lines", lines);
        out.put("text", lines.isEmpty() ? "Không có việc gì gấp. Bạn đã xử lý hết!" : String.join(" · ", lines) + ".");
        return out;
    }
}
