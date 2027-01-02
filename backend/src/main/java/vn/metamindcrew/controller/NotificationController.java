package vn.metamindcrew.controller;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.Permissions;
import vn.metamindcrew.service.NotificationService;

import java.util.*;

/** Chuông thông báo, trang Thông báo và Cài đặt thông báo. */
public final class NotificationController {
    private NotificationController() {}

    public static void register(Router r) {
        r.post("/api/live/ticket", ctx -> Map.of("ticket", vn.metamindcrew.service.LiveBus.ticket(ctx.requireUser())));
        r.post("/api/notifications/telegram/link", NotificationController::telegramLink);
        r.delete("/api/notifications/telegram", NotificationController::telegramUnlink);
        r.post("/api/notifications/telegram/test", NotificationController::telegramTest);
        r.get("/api/notifications", NotificationController::list);
        r.get("/api/notifications/count", NotificationController::count);
        r.post("/api/notifications/read", NotificationController::read);
        r.post("/api/notifications/unread", NotificationController::unread);
        r.post("/api/notifications/delete", NotificationController::delete);
        r.post("/api/notifications/clear-read", NotificationController::clearRead);
        r.get("/api/notifications/summary", NotificationController::summary);
        r.get("/api/notifications/prefs", NotificationController::getPrefs);
        r.put("/api/notifications/prefs", NotificationController::putPrefs);
    }

    static final String COLS = "n.id, n.type, n.category, n.title, n.body, n.link, n.read_at, n.created_at, n.hits, a.full_name AS actor_name, " +
            "COALESCE((SELECT m.avatar_url FROM members m WHERE m.user_id = a.id ORDER BY m.id LIMIT 1), a.avatar_url) AS actor_avatar ";

    /** ?filter=all|unread|mention &category= &q= &before=id &limit= */
    static Object list(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        int limit = ctx.qInt("limit", 20, 1, 60);
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder("n.user_id = ?");
        args.add(u.id());
        String filter = Objects.toString(ctx.q("filter"), "all");
        if ("unread".equals(filter)) where.append(" AND n.read_at IS NULL");
        else if ("mention".equals(filter)) where.append(" AND n.type IN ('MENTION','REPLY')");
        String cat = ctx.q("category");
        if (cat != null && !cat.isBlank() && !"ALL".equals(cat)) {
            where.append(" AND COALESCE(n.category, '') = ?");
            args.add(cat);
        }
        String q = ctx.q("q");
        if (q != null && !q.isBlank()) {
            where.append(" AND (n.title ILIKE ? OR COALESCE(n.body,'') ILIKE ?)");
            String like = "%" + q.trim().replace("%", "") + "%";
            args.add(like);
            args.add(like);
        }
        String before = ctx.q("before");
        if (before != null && before.matches("\\d+")) {
            where.append(" AND n.id < ?");
            args.add(Long.parseLong(before));
        }
        args.add(limit + 1);
        List<Map<String, Object>> rows = Database.query("SELECT " + COLS + "FROM notifications n LEFT JOIN users a ON a.id = n.actor_id WHERE " + where +
                " ORDER BY n.id DESC LIMIT ?", args.toArray());
        boolean more = rows.size() > limit;
        if (more) rows = new ArrayList<>(rows.subList(0, limit));
        for (var r : rows) {
            if (r.get("category") == null) r.put("category", NotificationService.categoryOf((String) r.get("type")));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("notifications", rows);
        out.put("more", more);
        out.put("unread", unreadCount(u.id()));
        out.put("mentions", Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL AND type IN ('MENTION','REPLY')", u.id()));
        List<Map<String, Object>> cats = new ArrayList<>();
        Map<String, Long> counts = new HashMap<>();
        for (var r : Database.query("SELECT COALESCE(category, type) AS c, COUNT(*) AS n FROM notifications WHERE user_id = ? GROUP BY 1", u.id())) {
            String c = String.valueOf(r.get("c"));
            if (!NotificationService.CATEGORIES.containsKey(c) && !NotificationService.SECURITY.equals(c)) c = NotificationService.categoryOf(c);
            counts.merge(c, ((Number) r.get("n")).longValue(), Long::sum);
        }
        for (var e : NotificationService.CATEGORIES.entrySet()) cats.add(Map.of("key", e.getKey(), "label", e.getValue()[0], "count", counts.getOrDefault(e.getKey(), 0L)));
        cats.add(Map.of("key", NotificationService.SECURITY, "label", "Bảo mật tài khoản", "count", counts.getOrDefault(NotificationService.SECURITY, 0L)));
        out.put("categories", cats);
        return out;
    }

    static long unreadCount(long uid) {
        return Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL", uid);
    }

    /** Số chưa đọc + thông báo mới nhất (để phát âm thanh đúng loại). */
    static Object count(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        vn.metamindcrew.service.CommunityService.touch(u);
        Map<String, Object> latest = Database.queryOne("SELECT id, type, COALESCE(category, '') AS category, title FROM notifications WHERE user_id = ? AND read_at IS NULL ORDER BY id DESC LIMIT 1", u.id());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("unread", unreadCount(u.id()));
        out.put("latest", latest);
        return out;
    }

    /** {id} đánh dấu một thông báo; {ids:[..]} nhiều; không có gì thì tất cả. Dọn thông báo cũ hơn 90 ngày. */
    static Object read(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        var b = ctx.body();
        if (b.hasNonNull("id")) Database.update("UPDATE notifications SET read_at = NOW() WHERE id = ? AND user_id = ? AND read_at IS NULL", b.path("id").asLong(), u.id());
        else if (b.path("ids").isArray()) {
            for (var x : b.path("ids")) Database.update("UPDATE notifications SET read_at = NOW() WHERE id = ? AND user_id = ? AND read_at IS NULL", x.asLong(), u.id());
        } else Database.update("UPDATE notifications SET read_at = NOW() WHERE user_id = ? AND read_at IS NULL", u.id());
        Database.update("DELETE FROM notifications WHERE user_id = ? AND created_at < NOW() - INTERVAL '90 days'", u.id());
        return Map.of("ok", true, "unread", unreadCount(u.id()));
    }

    static Object unread(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.body().path("id").asLong();
        Database.update("UPDATE notifications SET read_at = NULL WHERE id = ? AND user_id = ?", id, u.id());
        return Map.of("ok", true, "unread", unreadCount(u.id()));
    }

    static Object delete(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.body().path("id").asLong();
        if (Database.update("DELETE FROM notifications WHERE id = ? AND user_id = ?", id, u.id()) == 0) throw ApiException.notFound("thông báo");
        return Map.of("ok", true, "unread", unreadCount(u.id()));
    }

    static Object clearRead(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        int n = Database.update("DELETE FROM notifications WHERE user_id = ? AND read_at IS NOT NULL", u.id());
        return Map.of("ok", true, "deleted", n);
    }

    static Object summary(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return NotificationService.summary(u.id(), Permissions.allowed(u, "COMMUNITY_MODERATE"));
    }

    static Object getPrefs(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        var p = NotificationService.prefs(u.id());
        List<Map<String, Object>> cats = new ArrayList<>();
        boolean staff = Permissions.allowed(u, "COMMUNITY_MODERATE");
        for (var e : NotificationService.CATEGORIES.entrySet()) {
            if (!staff && ("MOD".equals(e.getKey()) || "REPORT".equals(e.getKey()))) continue;
            cats.add(Map.of("key", e.getKey(), "label", e.getValue()[0], "hint", e.getValue()[1]));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("categories", cats);
        out.put("settings", p);
        out.put("mailEnabled", vn.metamindcrew.service.MailService.enabled());
        out.put("telegramEnabled", vn.metamindcrew.service.TelegramService.enabled());
        Map<String, Object> tg = Database.queryOne("SELECT telegram_chat_id IS NOT NULL AS linked FROM users WHERE id = ?", u.id());
        out.put("telegramLinked", tg != null && Boolean.TRUE.equals(tg.get("linked")));
        return out;
    }

    static Object telegramLink(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        if (!vn.metamindcrew.service.TelegramService.enabled()) throw ApiException.badRequest("Admin chưa bật Telegram (cần biến TELEGRAM_BOT_TOKEN trong cấu hình máy chủ)");
        String code = vn.metamindcrew.service.TelegramService.newLinkCode(u.id());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", code);
        out.put("bot", vn.metamindcrew.service.TelegramService.botName());
        out.put("url", vn.metamindcrew.service.TelegramService.linkUrl(code));
        return out;
    }

    static Object telegramUnlink(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> r = Database.queryOne("SELECT telegram_chat_id FROM users WHERE id = ?", u.id());
        if (r != null && r.get("telegramChatId") != null) vn.metamindcrew.service.TelegramService.send((String) r.get("telegramChatId"), "Tài khoản đã ngắt kết nối Telegram trên web.");
        Database.update("UPDATE users SET telegram_chat_id = NULL, telegram_code = NULL WHERE id = ?", u.id());
        return Map.of("ok", true);
    }

    static Object telegramTest(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> r = Database.queryOne("SELECT telegram_chat_id FROM users WHERE id = ?", u.id());
        if (r == null || r.get("telegramChatId") == null) throw ApiException.badRequest("Bạn chưa kết nối Telegram");
        boolean ok = vn.metamindcrew.service.TelegramService.send((String) r.get("telegramChatId"), "<b>Thử thông báo</b>\nNếu bạn đọc được tin này, Telegram đã kết nối đúng.");
        if (!ok) throw new ApiException(502, "Không gửi được tin Telegram, hãy thử lại sau");
        return Map.of("ok", true, "message", "Đã gửi tin thử tới Telegram của bạn");
    }

    static Object putPrefs(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        NotificationService.savePrefs(u.id(), ctx.body());
        return Map.of("ok", true, "message", "Đã lưu cài đặt thông báo");
    }
}
