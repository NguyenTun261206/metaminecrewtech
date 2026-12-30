package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Thông báo trong web (chuông trên header) + nhận diện @nhắc tên. */
public final class NotificationService {
    static final Pattern MENTION = Pattern.compile("(?<![\\w@])@([a-z0-9_.]{4,30})", Pattern.CASE_INSENSITIVE);
    /** Loại thông báo gửi kèm email (khi đã cấu hình gửi email và bật "Gửi email thông báo"). */
    static final Set<String> EMAIL_TYPES = Set.of("TASK", "ANNOUNCE", "ATTENDANCE");

    private NotificationService() {}

    public static void notify(long userId, String type, String title, String body, String link, Long actorId) {
        if (actorId != null && actorId == userId) return;
        try {
            // Gộp thông báo "Hữu ích" lặp lại trên cùng một bài trong 6 giờ
            if ("LIKE".equals(type) && Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'LIKE' AND link = ? AND read_at IS NULL AND created_at > NOW() - INTERVAL '6 hours'", userId, link) > 0) return;
            Database.update("INSERT INTO notifications(user_id, type, title, body, link, actor_id) VALUES (?,?,?,?,?,?)",
                    userId, type, cut(title, 200), body == null ? null : cut(body, 400), link, actorId);
            if (EMAIL_TYPES.contains(type) && MailService.enabled() && SettingsService.flag("email_notifications", false)) {
                Map<String, Object> u = Database.queryOne("SELECT email, full_name FROM users WHERE id = ? AND status = 'ACTIVE'", userId);
                if (u != null) MailService.sendAsync((String) u.get("email"), title,
                        "<p>Chào " + MailService.esc((String) u.get("fullName")) + ",</p><p>" + MailService.esc(title) + "</p>" +
                        (body == null ? "" : "<p>" + MailService.esc(body) + "</p>") +
                        (link == null ? "" : "<p><a href=\"" + MailService.siteUrl() + "/" + link + "\">Mở Meta-mind-crew</a></p>"));
            }
        } catch (Exception ignored) {
            // thông báo là phụ, không làm hỏng thao tác chính
        }
    }

    public static void notifyMany(Collection<Long> users, String type, String title, String body, String link, Long actorId) {
        for (Long u : new LinkedHashSet<>(users)) if (u != null) notify(u, type, title, body, link, actorId);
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

    static String cut(String s, int n) { return s.length() > n ? s.substring(0, n - 1) + "…" : s; }

    public static String snippet(String s, int n) {
        if (s == null) return "";
        s = s.replaceAll("\\s+", " ").trim();
        return cut(s, n);
    }
}
