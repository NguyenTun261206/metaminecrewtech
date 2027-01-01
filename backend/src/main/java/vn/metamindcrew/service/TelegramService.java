package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.Json;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Map;

/**
 * Thông báo qua Telegram (miễn phí, không cần cài app web).
 * Admin tạo bot với @BotFather rồi đặt biến môi trường TELEGRAM_BOT_TOKEN trên Render.
 * Mỗi người bấm "Kết nối Telegram" để lấy mã, mở bot và bấm Start là xong.
 * Máy chủ đọc tin nhắn mới của bot bằng getUpdates (không cần webhook).
 */
public final class TelegramService {
    private TelegramService() {}

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final SecureRandom RNG = new SecureRandom();
    private static volatile String botName;
    private static volatile boolean polling;

    public static String token() {
        String t = vn.metamindcrew.config.AppConfig.env("TELEGRAM_BOT_TOKEN");
        return t == null || t.isBlank() ? null : t.trim();
    }

    public static boolean enabled() { return token() != null; }

    static String api() {
        String base = vn.metamindcrew.config.AppConfig.env("TELEGRAM_API_BASE");
        return (base == null || base.isBlank() ? "https://api.telegram.org" : base.replaceAll("/+$", "")) + "/bot" + token() + "/";
    }

    static JsonNode call(String method, Map<String, Object> params, int timeoutSec) {
        try {
            var b = Json.obj();
            params.forEach((k, v) -> b.set(k, Json.M.valueToTree(v)));
            HttpRequest req = HttpRequest.newBuilder(URI.create(api() + method)).timeout(Duration.ofSeconds(timeoutSec))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(b.toString())).build();
            HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            JsonNode j = Json.parse(res.body());
            return j.path("ok").asBoolean(false) ? j.path("result") : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static String botName() {
        if (!enabled()) return null;
        if (botName == null) {
            JsonNode me = call("getMe", Map.of(), 10);
            if (me != null) botName = me.path("username").asText(null);
        }
        return botName;
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public static boolean send(String chatId, String html) {
        if (!enabled() || chatId == null) return false;
        return call("sendMessage", Map.of("chat_id", chatId, "text", html, "parse_mode", "HTML", "disable_web_page_preview", true), 15) != null;
    }

    public static void notifyUser(long userId, String title, String body, String link) {
        Map<String, Object> u = Database.queryOne("SELECT telegram_chat_id FROM users WHERE id = ? AND status = 'ACTIVE'", userId);
        if (u == null || u.get("telegramChatId") == null) return;
        String chat = (String) u.get("telegramChatId");
        String text = "🔔 <b>" + esc(title) + "</b>" + (body == null || body.isBlank() ? "" : "\n" + esc(body));
        java.util.List<Map<String, Object>> row = new java.util.ArrayList<>();
        if (link != null) row.add(urlButton("Mở trên web", link));
        row.add(Map.of("text", "✓ Đã đọc hết", "callback_data", "read:all"));
        Thread.ofVirtual().start(() -> reply(chat, text, java.util.List.of(row)));
    }

    /** Gửi tệp (bản sao lưu) bằng multipart/form-data. */
    public static boolean sendDocument(String chatId, String fileName, byte[] data, String caption) {
        if (!enabled() || chatId == null) return false;
        try {
            String boundary = "----mmc" + Long.toHexString(RNG.nextLong());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"chat_id\"\r\n\r\n" + chatId + "\r\n" +
                    "--" + boundary + "\r\nContent-Disposition: form-data; name=\"caption\"\r\n\r\n" + caption + "\r\n" +
                    "--" + boundary + "\r\nContent-Disposition: form-data; name=\"document\"; filename=\"" + fileName + "\"\r\nContent-Type: application/octet-stream\r\n\r\n";
            out.write(head.getBytes(StandardCharsets.UTF_8));
            out.write(data);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            HttpRequest req = HttpRequest.newBuilder(URI.create(api() + "sendDocument")).timeout(Duration.ofSeconds(90))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())).build();
            HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            return res.statusCode() < 300;
        } catch (Exception e) {
            System.err.println("[TELEGRAM] Gửi tệp lỗi: " + e.getMessage());
            return false;
        }
    }

    /** Mã kết nối 8 ký tự, hết hạn sau 30 phút. */
    public static String newLinkCode(long userId) {
        String abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(abc.charAt(RNG.nextInt(abc.length())));
        Database.update("UPDATE users SET telegram_code = ?, telegram_code_at = NOW() WHERE id = ?", sb.toString(), userId);
        return sb.toString();
    }

    // ================= Bot: lệnh, hỏi trợ lý, nút bấm =================

    static final vn.metamindcrew.security.RateLimiter CHAT_LIMIT = new vn.metamindcrew.security.RateLimiter(20, 10 * 60_000L);
    static final Map<String, java.util.List<String>> LAST_SUGGEST = new java.util.concurrent.ConcurrentHashMap<>();

    static final String[][] COMMANDS = {
            {"hoi", "Hỏi trợ lý Meta-mind-crew (hoặc nhắn thẳng câu hỏi)"},
            {"sukien", "Sự kiện sắp tới"},
            {"ve", "Vé sự kiện của tôi"},
            {"thongbao", "Thông báo chưa đọc"},
            {"duan", "Dự án mới nhất"},
            {"kehoach", "Việc tuần này trong kế hoạch (AI Planner)"},
            {"lotrinh", "Lộ trình học"},
            {"tim", "Tìm nhanh: /tim từ khóa"},
            {"baocao", "Tóm tắt hôm nay (Admin, Leader)"},
            {"moi", "Bắt đầu cuộc trò chuyện mới với trợ lý"},
            {"help", "Danh sách lệnh"},
            {"stop", "Ngắt kết nối tài khoản"}};

    static void setCommands() {
        java.util.List<Map<String, String>> list = new java.util.ArrayList<>();
        for (String[] c : COMMANDS) list.add(Map.of("command", c[0], "description", c[1]));
        call("setMyCommands", Map.of("commands", list), 10);
    }

    /** Markdown đơn giản của trợ lý → HTML Telegram (in đậm, liên kết, gạch đầu dòng). Liên kết tương đối đổi thành địa chỉ đầy đủ. */
    static String toHtml(String md) {
        String site = MailService.siteUrl();
        String t = esc(md == null ? "" : md.trim());
        t = t.replaceAll("\\*\\*(.+?)\\*\\*", "<b>$1</b>");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[([^\\]]{1,120})\\]\\(([^)\\s]{1,300})\\)").matcher(t);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String u = m.group(2).replace("&amp;", "&");
            if (!u.matches("^https?://.*")) u = site + "/" + u.replaceFirst("^/", "");
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement("<a href=\"" + u.replace("\"", "%22") + "\">" + m.group(1) + "</a>"));
        }
        m.appendTail(sb);
        return sb.toString().replaceAll("(?m)^\\s*[-*]\\s+", "• ").replaceAll("(?m)^#+\\s*", "");
    }

    static String abs(String link) {
        if (link == null) return MailService.siteUrl();
        return link.matches("^https?://.*") ? link : MailService.siteUrl() + "/" + link.replaceFirst("^/", "");
    }

    static Map<String, Object> urlButton(String text, String link) { return Map.of("text", text.length() > 40 ? text.substring(0, 38) + "…" : text, "url", abs(link)); }

    static boolean reply(String chat, String html, Object keyboard) {
        Map<String, Object> p = new java.util.LinkedHashMap<>();
        p.put("chat_id", chat); p.put("text", html.length() > 4000 ? html.substring(0, 3990) + "…" : html); p.put("parse_mode", "HTML"); p.put("disable_web_page_preview", true);
        if (keyboard != null) p.put("reply_markup", Map.of("inline_keyboard", keyboard));
        if (call("sendMessage", p, 15) != null) return true;
        p.put("text", html.replaceAll("<[^>]+>", ""));      // HTML lỗi (hiếm): gửi lại dạng chữ thường
        p.remove("parse_mode");
        return call("sendMessage", p, 15) != null;
    }

    static vn.metamindcrew.security.AuthUser linked(String chat) {
        Map<String, Object> u = Database.queryOne("SELECT id, username, full_name, role FROM users WHERE telegram_chat_id = ? AND status = 'ACTIVE'", chat);
        return u == null ? null : new vn.metamindcrew.security.AuthUser(((Number) u.get("id")).longValue(), (String) u.get("username"), (String) u.get("fullName"), (String) u.get("role"));
    }

    static String help(vn.metamindcrew.security.AuthUser u) {
        StringBuilder sb = new StringBuilder("<b>Trợ lý Meta-mind-crew trên Telegram</b>\nNhắn thẳng câu hỏi (ví dụ: <i>tuần này có sự kiện gì?</i>) hoặc dùng lệnh:\n");
        for (String[] c : COMMANDS) if (!c[0].equals("baocao") || (u != null && !"MEMBER".equals(u.role()))) sb.append("/").append(c[0]).append(" – ").append(esc(c[1])).append("\n");
        sb.append(u == null ? "\nChưa kết nối tài khoản: vào web › Cài đặt thông báo › <b>Kết nối Telegram</b> để nhận thông báo, xem vé và thông báo riêng." : "\nĐã kết nối tài khoản <b>" + esc(u.fullName()) + "</b>.");
        return sb.toString();
    }

    static void history(String chat, String role, String text) {
        Database.update("INSERT INTO telegram_history(chat_id, role, text) VALUES (?,?,?)", chat, role, text.length() > 1500 ? text.substring(0, 1500) : text);
        Database.update("DELETE FROM telegram_history WHERE chat_id = ? AND id NOT IN (SELECT id FROM telegram_history WHERE chat_id = ? ORDER BY id DESC LIMIT 12)", chat, chat);
    }

    /** Hỏi trợ lý (cùng bộ não với khung chat trên web), nhớ 6 lượt trước của cuộc trò chuyện Telegram này. */
    static void ask(String chat, String question, vn.metamindcrew.security.AuthUser u) {
        var pc = vn.metamindcrew.controller.PublicController.planCommand(u, question);
        if (pc != null) { reply(chat, "<b>Kế hoạch:</b> " + esc(String.valueOf(pc.get("answer")).replace("**Kế hoạch:** ", "").replace(" [Mở kế hoạch](ke-hoach.html)", "")), java.util.List.of(java.util.List.of(urlButton("Mở kế hoạch", "ke-hoach.html")))); return; }
        call("sendChatAction", Map.of("chat_id", chat, "action", "typing"), 5);
        var h = Json.M.createArrayNode();
        java.util.List<Map<String, Object>> rows = Database.query("SELECT role, text FROM telegram_history WHERE chat_id = ? ORDER BY id DESC LIMIT 6", chat);
        java.util.Collections.reverse(rows);
        for (var r : rows) h.addObject().put("role", (String) r.get("role")).put("text", (String) r.get("text"));
        com.fasterxml.jackson.databind.node.ObjectNode r;
        try { r = AssistantService.ask(question, h, u, false); }
        catch (vn.metamindcrew.http.ApiException e) { reply(chat, esc(e.getMessage()), null); return; }
        String answer = r.path("answer").asText("");
        history(chat, "user", question);
        history(chat, "assistant", answer);
        java.util.List<java.util.List<Map<String, Object>>> kb = new java.util.ArrayList<>();
        java.util.List<String> sug = new java.util.ArrayList<>();
        int i = 0;
        for (var s : r.path("suggestions")) { if (i >= 3) break; sug.add(s.asText()); kb.add(java.util.List.of(Map.of("text", "💬 " + cut(s.asText(), 60), "callback_data", "q:" + i++))); }
        LAST_SUGGEST.put(chat, sug);
        for (var a : r.path("actions")) if (kb.size() < 6) kb.add(java.util.List.of(urlButton("➜ " + a.path("label").asText(), a.path("link").asText())));
        java.util.List<Map<String, Object>> src = new java.util.ArrayList<>();
        for (var s : r.path("sources")) if (src.size() < 2) src.add(urlButton(s.path("title").asText(), s.path("link").asText()));
        if (!src.isEmpty()) kb.add(src);
        reply(chat, toHtml(answer) + (r.has("warning") ? "\n\n<i>" + esc(r.path("warning").asText()) + "</i>" : ""), kb.isEmpty() ? null : kb);
    }

    static String cut(String s, int n) { return s == null ? "" : s.length() <= n ? s : s.substring(0, n - 1) + "…"; }
    static String d(Object date) {
        try { return java.time.LocalDate.parse(String.valueOf(date).substring(0, 10)).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM")); } catch (Exception e) { return String.valueOf(date); }
    }

    static void events(String chat) {
        java.util.List<Map<String, Object>> list = Database.query("SELECT id, title, event_date, start_time, location, is_online, is_open FROM events WHERE event_date >= CURRENT_DATE ORDER BY event_date, start_time NULLS LAST LIMIT 6");
        if (list.isEmpty()) { reply(chat, "Chưa có sự kiện sắp tới. Xem lại sau nhé!", java.util.List.of(java.util.List.of(urlButton("Trang Sự kiện", "su-kien.html")))); return; }
        StringBuilder sb = new StringBuilder("<b>Sự kiện sắp tới</b>\n");
        for (var e : list) sb.append("\n• <b>").append(esc((String) e.get("title"))).append("</b>\n   ").append(d(e.get("eventDate"))).append(e.get("startTime") != null ? " · " + esc((String) e.get("startTime")) : "")
                .append(" · ").append(Boolean.TRUE.equals(e.get("isOnline")) ? "Trực tuyến" : esc(String.valueOf(e.get("location") == null ? "" : e.get("location")))).append(Boolean.TRUE.equals(e.get("isOpen")) ? "" : " · <i>đã đóng đăng ký</i>");
        reply(chat, sb.toString(), java.util.List.of(java.util.List.of(urlButton("Đăng ký trên web", "su-kien.html"))));
    }

    static void tickets(String chat, vn.metamindcrew.security.AuthUser u) {
        if (u == null) { reply(chat, "Cần kết nối tài khoản trước: vào web › Cài đặt thông báo › <b>Kết nối Telegram</b>.", null); return; }
        java.util.List<Map<String, Object>> list = Database.query("SELECT e.id, e.title, e.event_date, e.start_time, e.location, r.id AS rid, r.ticket_code, r.checked_in_at FROM event_registrations r JOIN events e ON e.id = r.event_id " +
                "WHERE r.user_id = ? AND e.event_date >= CURRENT_DATE - 1 ORDER BY e.event_date LIMIT 5", u.id());
        if (list.isEmpty()) { reply(chat, "Bạn chưa đăng ký sự kiện nào sắp diễn ra.", java.util.List.of(java.util.List.of(urlButton("Xem sự kiện", "su-kien.html")))); return; }
        StringBuilder sb = new StringBuilder("<b>Vé của bạn</b>\n");
        for (var t : list) {
            String code = t.get("ticketCode") != null ? (String) t.get("ticketCode") : vn.metamindcrew.controller.GrowthController.ensureTicket(((Number) t.get("rid")).longValue());
            sb.append("\n• <b>").append(esc((String) t.get("title"))).append("</b> – ").append(d(t.get("eventDate"))).append(t.get("startTime") != null ? " " + esc((String) t.get("startTime")) : "")
                    .append("\n   Mã vé: <code>").append(esc(code)).append("</code>").append(t.get("checkedInAt") != null ? " ✅ đã điểm danh" : "");
        }
        reply(chat, sb.append("\n\nĐọc mã vé cho ban tổ chức, hoặc mở mã QR trên web.").toString(), java.util.List.of(java.util.List.of(urlButton("Mở vé QR", "tai-khoan.html#su-kien"))));
    }

    static void notifications(String chat, vn.metamindcrew.security.AuthUser u) {
        if (u == null) { reply(chat, "Cần kết nối tài khoản trước: vào web › Cài đặt thông báo › <b>Kết nối Telegram</b>.", null); return; }
        java.util.List<Map<String, Object>> list = Database.query("SELECT title, body, created_at FROM notifications WHERE user_id = ? AND read_at IS NULL ORDER BY id DESC LIMIT 6", u.id());
        long total = Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL", u.id());
        if (list.isEmpty()) { reply(chat, "Bạn không có thông báo chưa đọc. 🎉", null); return; }
        StringBuilder sb = new StringBuilder("<b>" + total + " thông báo chưa đọc</b>\n");
        for (var n : list) sb.append("\n• ").append(esc((String) n.get("title"))).append(n.get("body") != null ? "\n   <i>" + esc(cut((String) n.get("body"), 120)) + "</i>" : "");
        reply(chat, sb.toString(), java.util.List.of(java.util.List.of(Map.of("text", "✓ Đánh dấu đã đọc hết", "callback_data", "read:all"), urlButton("Mở trên web", "thong-bao.html"))));
    }

    static void projects(String chat) {
        java.util.List<Map<String, Object>> list = Database.query("SELECT id, slug, title, category, recruiting FROM projects WHERE is_published AND review_status = 'APPROVED' ORDER BY id DESC LIMIT 5");
        if (list.isEmpty()) { reply(chat, "Chưa có dự án công khai.", null); return; }
        StringBuilder sb = new StringBuilder("<b>Dự án mới nhất</b>\n");
        java.util.List<java.util.List<Map<String, Object>>> kb = new java.util.ArrayList<>();
        for (var p : list) {
            sb.append("\n• ").append(esc((String) p.get("title"))).append(Boolean.TRUE.equals(p.get("recruiting")) ? " · <i>đang tìm người</i>" : "");
            if (kb.size() < 3) kb.add(java.util.List.of(urlButton((String) p.get("title"), p.get("slug") != null ? "du-an/" + p.get("slug") : "du-an-chi-tiet.html?id=" + p.get("id"))));
        }
        reply(chat, sb.toString(), kb);
    }

    static void paths(String chat, vn.metamindcrew.security.AuthUser u) {
        java.util.List<Map<String, Object>> list = Database.query("SELECT p.id, p.title, (SELECT COUNT(*) FROM learning_path_steps s WHERE s.path_id = p.id) AS total, " +
                "(SELECT COUNT(*) FROM learning_path_progress pr JOIN learning_path_steps s ON s.id = pr.step_id WHERE s.path_id = p.id AND pr.user_id = ?) AS done FROM learning_paths p WHERE p.is_published ORDER BY p.id DESC LIMIT 5", u == null ? -1 : u.id());
        if (list.isEmpty()) { reply(chat, "Chưa có lộ trình học nào.", null); return; }
        StringBuilder sb = new StringBuilder("<b>Lộ trình học</b>\n");
        java.util.List<java.util.List<Map<String, Object>>> kb = new java.util.ArrayList<>();
        for (var p : list) {
            sb.append("\n• ").append(esc((String) p.get("title"))).append(" – ").append(p.get("total")).append(" bước").append(u != null && ((Number) p.get("done")).longValue() > 0 ? " (bạn đã xong " + p.get("done") + ")" : "");
            if (kb.size() < 3) kb.add(java.util.List.of(urlButton((String) p.get("title"), "lo-trinh.html?id=" + p.get("id"))));
        }
        reply(chat, sb.toString(), kb);
    }

    static void plan(String chat, vn.metamindcrew.security.AuthUser u) {
        if (u == null) { reply(chat, "Kết nối tài khoản trước (Cài đặt thông báo › Kết nối Telegram) để xem kế hoạch của bạn.", null); return; }
        Map<String, Object> p = Database.queryOne("SELECT * FROM plans WHERE user_id = ? AND status = 'ACTIVE' ORDER BY id DESC LIMIT 1", u.id());
        if (p == null) { reply(chat, "Bạn chưa có kế hoạch đang chạy. Lập kế hoạch với AI trên web nhé.", java.util.List.of(java.util.List.of(urlButton("Lập kế hoạch", "ke-hoach.html")))); return; }
        int cw = PlannerService.currentWeek(p);
        var st = PlannerService.stats(p);
        StringBuilder sb = new StringBuilder("<b>Kế hoạch: " + esc((String) p.get("goal")) + "</b>\nTuần " + cw + "/" + p.get("weeks") + " · tiến độ " + st.get("percent") + "%" +
                (((Number) st.get("streak")).intValue() > 0 ? " · chuỗi " + st.get("streak") + " ngày" : "") + "\n");
        var items = Database.query("SELECT title, slot, status FROM plan_items WHERE plan_id = ? AND week = ? AND status <> 'SKIPPED' ORDER BY sort_order", p.get("id"), cw);
        if (items.isEmpty()) sb.append("\nTuần này không có việc nào.");
        for (var it : items) sb.append("\n").append("DONE".equals(it.get("status")) ? "✅ " : "▫️ ").append(esc((String) it.get("title"))).append(it.get("slot") != null ? " <i>(" + esc((String) it.get("slot")) + ")</i>" : "");
        reply(chat, sb.toString(), java.util.List.of(java.util.List.of(urlButton("Mở kế hoạch", "ke-hoach.html"))));
    }

    static void search(String chat, String q) {
        if (q.isBlank()) { reply(chat, "Gõ <code>/tim từ khóa</code>, ví dụ <code>/tim robot</code>.", null); return; }
        var toks = AssistantService.tokens(q);
        var hits = AssistantService.retrieve(toks, 2, 6);
        if (hits.isEmpty()) { reply(chat, "Không tìm thấy gì khớp \"" + esc(q) + "\". Thử từ khóa khác, hoặc nhắn câu hỏi để trợ lý trả lời.", null); return; }
        StringBuilder sb = new StringBuilder("<b>Kết quả cho \"" + esc(q) + "\"</b>\n");
        java.util.List<java.util.List<Map<String, Object>>> kb = new java.util.ArrayList<>();
        for (var h : hits) {
            sb.append("\n• [").append(esc(String.valueOf(h.get("label")))).append("] ").append(esc(String.valueOf(h.get("title"))));
            if (kb.size() < 4) kb.add(java.util.List.of(urlButton(String.valueOf(h.get("title")), String.valueOf(h.get("link")))));
        }
        reply(chat, sb.toString(), kb);
    }

    static void report(String chat, vn.metamindcrew.security.AuthUser u) {
        if (u == null || "MEMBER".equals(u.role())) { reply(chat, "Lệnh này dành cho Admin và Leader đã kết nối tài khoản.", null); return; }
        Map<String, Object> r = Database.queryOne("SELECT " +
                "(SELECT COUNT(*) FROM users WHERE created_at >= CURRENT_DATE AND status = 'ACTIVE') AS new_members, " +
                "(SELECT COUNT(*) FROM users WHERE last_seen_at >= CURRENT_DATE) AS active_today, " +
                "(SELECT COUNT(*) FROM community_posts WHERE status = 'PENDING') AS pending_posts, " +
                "(SELECT COUNT(*) FROM projects WHERE review_status = 'PENDING') AS pending_projects, " +
                "(SELECT COUNT(*) FROM articles WHERE status = 'PENDING') AS pending_articles, " +
                "(SELECT COUNT(*) FROM admin_messages WHERE NOT is_read) AS unread_messages, " +
                "(SELECT COUNT(*) FROM events WHERE event_date = CURRENT_DATE) AS events_today");
        StringBuilder sb = new StringBuilder("<b>Tóm tắt hôm nay</b>\n")
                .append("\n👥 Thành viên mới: ").append(r.get("newMembers")).append(" · đang hoạt động: ").append(r.get("activeToday"))
                .append("\n📝 Chờ duyệt: ").append(r.get("pendingPosts")).append(" bài cộng đồng, ").append(r.get("pendingProjects")).append(" dự án, ").append(r.get("pendingArticles")).append(" bài báo")
                .append("\n✉️ Tin nhắn gửi Admin chưa đọc: ").append(r.get("unreadMessages"))
                .append("\n📅 Sự kiện hôm nay: ").append(r.get("eventsToday"));
        java.util.List<Map<String, Object>> row = new java.util.ArrayList<>();
        row.add(urlButton("Trang quản trị", "admin/index.html"));
        if (((Number) r.get("eventsToday")).longValue() > 0) row.add(urlButton("Sự kiện trực tiếp", "admin/su-kien-truc-tiep.html"));
        reply(chat, sb.toString(), java.util.List.of(row));
    }

    /** Xử lý một tin nhắn gửi tới bot. */
    static void handle(JsonNode msg) {
        String chat = msg.path("chat").path("id").asText(null);
        String text = msg.path("text").asText("").trim();
        if (chat == null || text.isEmpty()) return;
        boolean group = !"private".equals(msg.path("chat").path("type").asText("private"));
        String bn = botName();
        if (group) {   // Trong nhóm: chỉ trả lời lệnh hoặc khi được nhắc tên bot
            boolean mentioned = bn != null && text.toLowerCase().contains("@" + bn.toLowerCase());
            if (!text.startsWith("/") && !mentioned) return;
        }
        if (bn != null) text = text.replaceAll("(?i)@" + java.util.regex.Pattern.quote(bn), "").trim();
        try { CHAT_LIMIT.check("tg:" + chat, "Bạn nhắn hơi nhanh, đợi vài phút rồi thử lại nhé."); }
        catch (vn.metamindcrew.http.ApiException e) { reply(chat, esc(e.getMessage()), null); return; }
        String cmd = text.startsWith("/") ? text.split("\\s+", 2)[0].substring(1).toLowerCase() : "";
        String arg = text.startsWith("/") ? (text.contains(" ") ? text.substring(text.indexOf(' ') + 1).trim() : "") : text;
        var u = linked(chat);
        switch (cmd) {
            case "stop" -> {
                int n = Database.update("UPDATE users SET telegram_chat_id = NULL WHERE telegram_chat_id = ?", chat);
                reply(chat, n > 0 ? "Đã ngắt kết nối. Bạn sẽ không nhận thông báo Meta-mind-crew qua Telegram nữa. Vẫn có thể hỏi trợ lý như khách." : "Telegram này chưa kết nối tài khoản nào.", null);
            }
            case "start" -> {
                String code = arg.toUpperCase();
                if (!code.matches("^[A-Z0-9]{8}$")) { reply(chat, "Xin chào! " + help(u), null); return; }
                Map<String, Object> x = Database.queryOne("SELECT id, full_name FROM users WHERE telegram_code = ? AND telegram_code_at > NOW() - INTERVAL '30 minutes' AND status = 'ACTIVE'", code);
                if (x == null) { reply(chat, "Mã không đúng hoặc đã hết hạn (30 phút). Hãy lấy mã mới trên web.", null); return; }
                Database.update("UPDATE users SET telegram_chat_id = NULL WHERE telegram_chat_id = ?", chat);
                Database.update("UPDATE users SET telegram_chat_id = ?, telegram_code = NULL, telegram_code_at = NULL WHERE id = ?", chat, x.get("id"));
                reply(chat, "Đã kết nối tài khoản <b>" + esc((String) x.get("fullName")) + "</b>. Thông báo quan trọng sẽ gửi tới đây.\n\n" + help(linked(chat)), null);
            }
            case "help", "trogiup" -> reply(chat, help(u), null);
            case "sukien" -> events(chat);
            case "ve" -> tickets(chat, u);
            case "thongbao" -> notifications(chat, u);
            case "duan" -> projects(chat);
            case "lotrinh" -> paths(chat, u);
            case "kehoach" -> plan(chat, u);
            case "tim" -> search(chat, arg);
            case "baocao" -> report(chat, u);
            case "moi" -> { Database.update("DELETE FROM telegram_history WHERE chat_id = ?", chat); reply(chat, "Đã bắt đầu cuộc trò chuyện mới. Bạn muốn hỏi gì?", null); }
            case "hoi", "" -> {
                if (arg.isBlank()) { reply(chat, "Nhắn câu hỏi của bạn, ví dụ: <i>Làm sao tham gia dự án?</i>", null); return; }
                ask(chat, arg, u);
            }
            default -> reply(chat, "Không có lệnh /" + esc(cmd) + ". " + help(u), null);
        }
    }

    /** Bấm nút dưới tin nhắn: hỏi tiếp câu gợi ý, đánh dấu đã đọc. */
    static void handleCallback(JsonNode cb) {
        String id = cb.path("id").asText();
        String chat = cb.path("message").path("chat").path("id").asText(null);
        String data = cb.path("data").asText("");
        call("answerCallbackQuery", Map.of("callback_query_id", id), 5);
        if (chat == null) return;
        var u = linked(chat);
        if (data.startsWith("q:")) {
            java.util.List<String> sug = LAST_SUGGEST.get(chat);
            int i;
            try { i = Integer.parseInt(data.substring(2)); } catch (NumberFormatException e) { return; }
            if (sug == null || i >= sug.size()) { reply(chat, "Gợi ý này đã cũ, bạn nhắn lại câu hỏi nhé.", null); return; }
            try { CHAT_LIMIT.check("tg:" + chat, "Bạn nhắn hơi nhanh, đợi vài phút rồi thử lại nhé."); }
            catch (vn.metamindcrew.http.ApiException e) { reply(chat, esc(e.getMessage()), null); return; }
            reply(chat, "💬 <i>" + esc(sug.get(i)) + "</i>", null);
            ask(chat, sug.get(i), u);
        } else if (data.equals("read:all") && u != null) {
            int n = Database.update("UPDATE notifications SET read_at = NOW() WHERE user_id = ? AND read_at IS NULL", u.id());
            reply(chat, "Đã đánh dấu đã đọc " + n + " thông báo.", null);
        }
    }

    /** Luồng đọc tin nhắn của bot (long polling). */
    public static void startPolling() {
        if (!enabled() || polling) return;
        polling = true;
        Thread.ofVirtual().name("telegram-poll").start(() -> {
            call("deleteWebhook", Map.of(), 10);
            setCommands();
            long offset = 0;
            int errors = 0;
            while (polling) {
                JsonNode res = call("getUpdates", Map.of("offset", offset, "timeout", 25, "allowed_updates", java.util.List.of("message", "callback_query")), 35);
                if (res == null) {
                    try { Thread.sleep(Math.min(60_000, 3000L * (++errors))); } catch (InterruptedException e) { return; }
                    continue;
                }
                errors = 0;
                for (JsonNode upd : res) {
                    offset = Math.max(offset, upd.path("update_id").asLong() + 1);
                    final JsonNode up = upd;
                    Thread.ofVirtual().start(() -> {   // mỗi tin xử lý riêng: câu hỏi AI chậm không chặn người khác
                        try {
                            if (up.has("message")) handle(up.get("message"));
                            else if (up.has("callback_query")) handleCallback(up.get("callback_query"));
                        } catch (Exception e) { System.err.println("[TELEGRAM] " + e.getMessage()); }
                    });
                }
            }
        });
    }

    public static String linkUrl(String code) {
        String b = botName();
        return b == null ? null : "https://t.me/" + b + "?start=" + URLEncoder.encode(code, StandardCharsets.UTF_8);
    }
}
