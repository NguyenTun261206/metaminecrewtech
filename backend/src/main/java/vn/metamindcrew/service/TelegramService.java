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
        String text = "<b>" + esc(title) + "</b>" + (body == null || body.isBlank() ? "" : "\n" + esc(body)) +
                (link == null ? "" : "\n<a href=\"" + MailService.siteUrl() + "/" + esc(link) + "\">Mở Meta-mind-crew</a>");
        Thread.ofVirtual().start(() -> send(chat, text));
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

    /** Xử lý tin nhắn gửi tới bot: "/start MÃ" để kết nối, "/stop" để ngắt. */
    static void handle(JsonNode msg) {
        String chat = msg.path("chat").path("id").asText(null);
        String text = msg.path("text").asText("").trim();
        if (chat == null || text.isEmpty()) return;
        if (text.equalsIgnoreCase("/stop")) {
            int n = Database.update("UPDATE users SET telegram_chat_id = NULL WHERE telegram_chat_id = ?", chat);
            send(chat, n > 0 ? "Đã ngắt kết nối. Bạn sẽ không nhận thông báo Meta-mind-crew qua Telegram nữa." : "Telegram này chưa kết nối tài khoản nào.");
            return;
        }
        String code = text.replaceFirst("(?i)^/start\\s*", "").trim().toUpperCase();
        if (!code.matches("^[A-Z0-9]{8}$")) {
            send(chat, "Xin chào! Để nhận thông báo Meta-mind-crew, hãy vào web › Cài đặt thông báo › Kết nối Telegram rồi bấm nút mở bot.");
            return;
        }
        Map<String, Object> u = Database.queryOne("SELECT id, full_name FROM users WHERE telegram_code = ? AND telegram_code_at > NOW() - INTERVAL '30 minutes' AND status = 'ACTIVE'", code);
        if (u == null) {
            send(chat, "Mã không đúng hoặc đã hết hạn (30 phút). Hãy lấy mã mới trên web.");
            return;
        }
        Database.update("UPDATE users SET telegram_chat_id = NULL WHERE telegram_chat_id = ?", chat);
        Database.update("UPDATE users SET telegram_chat_id = ?, telegram_code = NULL, telegram_code_at = NULL WHERE id = ?", chat, u.get("id"));
        send(chat, "Đã kết nối tài khoản <b>" + esc((String) u.get("fullName")) + "</b>. Từ giờ thông báo quan trọng sẽ gửi tới đây. Gõ /stop để ngắt.");
    }

    /** Luồng đọc tin nhắn của bot (long polling). */
    public static void startPolling() {
        if (!enabled() || polling) return;
        polling = true;
        Thread.ofVirtual().name("telegram-poll").start(() -> {
            call("deleteWebhook", Map.of(), 10);
            long offset = 0;
            int errors = 0;
            while (polling) {
                JsonNode res = call("getUpdates", Map.of("offset", offset, "timeout", 25, "allowed_updates", java.util.List.of("message")), 35);
                if (res == null) {
                    try { Thread.sleep(Math.min(60_000, 3000L * (++errors))); } catch (InterruptedException e) { return; }
                    continue;
                }
                errors = 0;
                for (JsonNode upd : res) {
                    offset = Math.max(offset, upd.path("update_id").asLong() + 1);
                    try { if (upd.has("message")) handle(upd.get("message")); } catch (Exception ignored) { }
                }
            }
        });
    }

    public static String linkUrl(String code) {
        String b = botName();
        return b == null ? null : "https://t.me/" + b + "?start=" + URLEncoder.encode(code, StandardCharsets.UTF_8);
    }
}
