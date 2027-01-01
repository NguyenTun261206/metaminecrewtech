package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bản tin email hằng tuần (v13): 8:00 sáng thứ Hai gửi thành viên tóm tắt 7 ngày qua —
 * dự án mới, sự kiện sắp tới, bài cộng đồng được nhiều người thấy hữu ích, bài báo mới.
 * Chỉ gửi người có email đã xác thực và chưa tắt "Email chung từ ban điều phối"; mỗi tuần tối đa một lần.
 */
public final class NewsletterService {
    private NewsletterService() {}

    static ZoneId zone() { return NotificationService.zone; }

    public static String weekKey(ZonedDateTime t) {
        return t.get(IsoFields.WEEK_BASED_YEAR) + "-W" + String.format("%02d", t.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
    }

    static final Map<String, String> CAT = Map.of("cong-nghe", "Công nghệ", "giao-duc", "Giáo dục", "kinh-te", "Kinh tế", "thiet-ke", "Thiết kế");
    static final Map<String, String> TAG = Map.of("KINH_NGHIEM", "Kinh nghiệm", "HOI_DAP", "Hỏi đáp", "TIM_DONG_DOI", "Tìm đồng đội", "CO_HOI", "Cơ hội");

    /** Dựng nội dung bản tin (chưa có lời chào riêng từng người). */
    public static Map<String, Object> build() {
        String site = MailService.siteUrl();
        LocalDate today = LocalDate.now(zone());
        List<Map<String, Object>> projects = Database.query("SELECT id, slug, title, category, description FROM projects " +
                "WHERE is_published AND review_status = 'APPROVED' AND COALESCE(submitted_at, created_at) > NOW() - INTERVAL '7 days' ORDER BY id DESC LIMIT 5");
        List<Map<String, Object>> events = Database.query("SELECT id, title, event_date, start_time, location, is_online FROM events " +
                "WHERE event_date BETWEEN ? AND ? ORDER BY event_date, start_time NULLS LAST LIMIT 5", today, today.plusDays(14));
        List<Map<String, Object>> posts = Database.query("SELECT p.id, p.title, p.tag, u.full_name, " +
                "(SELECT COUNT(*) FROM community_reactions r WHERE r.post_id = p.id) AS likes FROM community_posts p JOIN users u ON u.id = p.author_id " +
                "WHERE p.status = 'PUBLISHED' AND p.created_at > NOW() - INTERVAL '7 days' ORDER BY likes DESC, p.id DESC LIMIT 5");
        List<Map<String, Object>> articles = Database.query("SELECT title, source, url FROM articles WHERE status = 'APPROVED' AND created_at > NOW() - INTERVAL '7 days' ORDER BY id DESC LIMIT 3");
        long newMembers = Database.count("SELECT COUNT(*) FROM users WHERE created_at > NOW() - INTERVAL '7 days' AND status = 'ACTIVE'");

        StringBuilder h = new StringBuilder();
        List<String> facts = new ArrayList<>();
        if (!projects.isEmpty()) {
            facts.add(projects.size() + " dự án mới");
            h.append(section("Dự án mới"));
            for (var p : projects) {
                String link = site + (p.get("slug") != null ? "/du-an/" + p.get("slug") : "/du-an-chi-tiet.html?id=" + p.get("id"));
                h.append(item(link, (String) p.get("title"), CAT.getOrDefault(String.valueOf(p.get("category")), ""), NotificationService.snippet((String) p.get("description"), 140)));
            }
        }
        if (!events.isEmpty()) {
            facts.add(events.size() + " sự kiện trong 2 tuần tới");
            h.append(section("Sự kiện sắp tới"));
            for (var e : events) {
                String when = LocalDate.parse(String.valueOf(e.get("eventDate"))).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM")) +
                        (e.get("startTime") != null ? " · " + e.get("startTime") : "");
                String where = Boolean.TRUE.equals(e.get("isOnline")) ? "Trực tuyến" : e.get("location") == null ? "" : (String) e.get("location");
                h.append(item(site + "/su-kien.html", (String) e.get("title"), when, where));
            }
        }
        if (!posts.isEmpty()) {
            facts.add(posts.size() + " bài chia sẻ nổi bật");
            h.append(section("Được quan tâm trên Cộng đồng"));
            for (var p : posts) {
                long likes = ((Number) p.get("likes")).longValue();
                h.append(item(site + "/cong-dong.html?post=" + p.get("id"), (String) p.get("title"), TAG.getOrDefault(String.valueOf(p.get("tag")), ""),
                        "của " + p.get("fullName") + (likes > 0 ? " · " + likes + " người thấy hữu ích" : "")));
            }
        }
        if (!articles.isEmpty()) {
            h.append(section("Bài báo về thành viên"));
            for (var a : articles) h.append(item(a.get("url") == null ? site + "/bai-bao.html" : String.valueOf(a.get("url")), (String) a.get("title"), (String) a.get("source"), ""));
        }
        if (newMembers > 0) facts.add(newMembers + " thành viên mới");
        boolean empty = projects.isEmpty() && events.isEmpty() && posts.isEmpty() && articles.isEmpty();

        String intro = null;
        if (!empty && AiAssist.on("weekly_newsletter")) {
            try {
                intro = AiAssist.text("Bạn viết lời mở đầu bản tin tuần cho cộng đồng sinh viên Meta-mind-crew. Viết 2 câu tiếng Việt, thân thiện, không dùng emoji, " +
                        "không bịa số liệu ngoài dữ liệu được cho, không dùng markdown.", "Tuần qua: " + String.join(", ", facts) + ".", null, "newsletter", 200, false);
            } catch (Exception ignored) { }
        }
        if (intro == null || intro.isBlank())
            intro = "Tuần qua cộng đồng có " + (facts.isEmpty() ? "nhiều hoạt động" : String.join(", ", facts)) + ". Dưới đây là những điểm đáng chú ý.";
        String html = "<p>" + MailService.esc(intro.trim()) + "</p>" + h +
                "<p style=\"margin-top:24px\"><a href=\"" + site + "/cong-dong.html\" style=\"display:inline-block;background:#760009;color:#ffffff;" +
                "text-decoration:none;padding:10px 18px;border-radius:6px;font-weight:bold\">Vào Cộng đồng</a></p>";
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("subject", "Bản tin tuần Meta-mind-crew · " + today.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        out.put("html", html);
        out.put("intro", intro.trim());
        out.put("empty", empty);
        out.put("counts", Map.of("projects", projects.size(), "events", events.size(), "posts", posts.size(), "articles", articles.size(), "newMembers", newMembers));
        return out;
    }

    static String section(String t) {
        return "<h3 style=\"margin:22px 0 8px;font-size:16px;color:#760009;border-bottom:1px solid #F3DDD9;padding-bottom:6px\">" + MailService.esc(t) + "</h3>";
    }

    static String item(String link, String title, String meta, String desc) {
        return "<p style=\"margin:0 0 12px\"><a href=\"" + MailService.esc(link) + "\" style=\"color:#1F1B17;font-weight:bold;text-decoration:none\">" + MailService.esc(title) + "</a>" +
                (meta == null || meta.isBlank() ? "" : "<br><span style=\"font-size:13px;color:#59413E\">" + MailService.esc(meta) + "</span>") +
                (desc == null || desc.isBlank() ? "" : "<br><span style=\"font-size:14px;color:#3B2B29\">" + MailService.esc(desc) + "</span>") + "</p>";
    }

    /** Người nhận: email đã xác thực, đang hoạt động, chưa tắt email chung. */
    static List<Map<String, Object>> audience() {
        List<Map<String, Object>> list = new ArrayList<>(EmailCampaignService.recipients("ALL"));
        list.removeIf(x -> !NotificationService.wantsEmail(((Number) x.get("id")).longValue(), "NEWS"));
        return list;
    }

    public static Map<String, Object> preview() {
        Map<String, Object> b = build();
        Map<String, Object> out = new LinkedHashMap<>(b);
        out.put("page", MailService.layout((String) b.get("subject"), EmailCampaignService.personal("Tên thành viên", (String) b.get("html"))));
        out.put("recipients", audience().size());
        out.put("mailEnabled", MailService.enabled());
        out.put("enabled", SettingsService.flag("weekly_newsletter", true));
        out.put("sentThisWeek", Database.count("SELECT COUNT(*) FROM newsletters WHERE week_key = ?", weekKey(ZonedDateTime.now(zone()))) > 0);
        out.put("nextRun", "Thứ Hai, 8:00");
        return out;
    }

    /** Gửi bản tin tuần này (Admin bấm, hoặc lịch tự động). force: gửi lại dù tuần này đã gửi. */
    public static Map<String, Object> send(Long actorId, boolean force) {
        if (!MailService.enabled()) throw new ApiException(503, "Web chưa bật gửi email (cần RESEND_API_KEY).");
        Map<String, Object> b = build();
        if (Boolean.TRUE.equals(b.get("empty"))) throw ApiException.badRequest("Tuần này chưa có dự án, sự kiện hay bài nổi bật nào để gửi.");
        List<Map<String, Object>> list = audience();
        if (list.isEmpty()) throw ApiException.badRequest("Chưa có người nhận (cần email đã xác thực và chưa tắt email chung).");
        String wk = weekKey(ZonedDateTime.now(zone()));
        if (Database.update("INSERT INTO newsletters(week_key) VALUES (?) ON CONFLICT DO NOTHING", wk) == 0 && !force)
            throw new ApiException(409, "Bản tin tuần này đã được gửi. Gửi lại sẽ làm phiền thành viên.");
        String subject = (String) b.get("subject");
        long cid = EmailCampaignService.sendBulk(list, subject, "[Bản tin tuần] " + b.get("intro"), (String) b.get("html"),
                (String) b.get("intro"), "Bản tin tuần " + wk, actorId, "cong-dong.html");
        Database.update("UPDATE newsletters SET campaign_id = ? WHERE week_key = ?", cid, wk);
        return Map.of("ok", true, "recipients", list.size(), "message", "Đang gửi bản tin tới " + list.size() + " người. Theo dõi ở Lịch sử gửi.");
    }

    /** Gọi mỗi 15 phút từ bộ lập lịch. */
    public static void tick() {
        ZonedDateTime now = ZonedDateTime.now(zone());
        if (now.getDayOfWeek() != DayOfWeek.MONDAY || now.getHour() != 8) return;
        if (!SettingsService.flag("weekly_newsletter", true) || !MailService.enabled()) return;
        if (Database.count("SELECT COUNT(*) FROM newsletters WHERE week_key = ?", weekKey(now)) > 0) return;
        try {
            send(null, false);
        } catch (ApiException e) {
            // tuần trống hoặc chưa có người nhận: ghi nhận để không thử lại mỗi 15 phút
            Database.update("INSERT INTO newsletters(week_key) VALUES (?) ON CONFLICT DO NOTHING", weekKey(now));
        }
    }
}
