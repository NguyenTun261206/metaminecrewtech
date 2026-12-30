package vn.metamindcrew.controller;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;

import java.util.Map;

/** Chuông thông báo trên header. */
public final class NotificationController {
    private NotificationController() {}

    public static void register(Router r) {
        r.get("/api/notifications", NotificationController::list);
        r.get("/api/notifications/count", NotificationController::count);
        r.post("/api/notifications/read", NotificationController::read);
    }

    static Object list(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        int limit = ctx.qInt("limit", 20, 1, 50);
        return Map.of("notifications", Database.query("SELECT n.id, n.type, n.title, n.body, n.link, n.read_at, n.created_at, a.full_name AS actor_name, " +
                        "COALESCE((SELECT m.avatar_url FROM members m WHERE m.user_id = a.id ORDER BY m.id LIMIT 1), a.avatar_url) AS actor_avatar " +
                        "FROM notifications n LEFT JOIN users a ON a.id = n.actor_id WHERE n.user_id = ? ORDER BY n.id DESC LIMIT ?", u.id(), limit),
                "unread", Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL", u.id()));
    }

    static Object count(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        vn.metamindcrew.service.CommunityService.touch(u);
        return Map.of("unread", Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL", u.id()));
    }

    /** {id} đánh dấu một thông báo; không có id thì đánh dấu tất cả. Dọn thông báo cũ hơn 90 ngày. */
    static Object read(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        var b = ctx.body();
        if (b.hasNonNull("id")) Database.update("UPDATE notifications SET read_at = NOW() WHERE id = ? AND user_id = ? AND read_at IS NULL", b.path("id").asLong(), u.id());
        else Database.update("UPDATE notifications SET read_at = NOW() WHERE user_id = ? AND read_at IS NULL", u.id());
        Database.update("DELETE FROM notifications WHERE user_id = ? AND created_at < NOW() - INTERVAL '90 days'", u.id());
        return Map.of("ok", true);
    }
}
