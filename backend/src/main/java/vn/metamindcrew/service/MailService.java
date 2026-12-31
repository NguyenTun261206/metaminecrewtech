package vn.metamindcrew.service;

import vn.metamindcrew.http.Json;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Gửi email qua Resend (https://resend.com, gói miễn phí 3.000 email/tháng) bằng HTTP, không cần thư viện SMTP.
 * Biến môi trường: RESEND_API_KEY, MAIL_FROM (vd "Meta-mind-crew <no-reply@ten-mien-cua-ban>"), SITE_URL (địa chỉ trang web).
 * Chưa đặt RESEND_API_KEY thì mọi chức năng email tự tắt.
 */
public final class MailService {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private MailService() {}

    public static boolean enabled() {
        String k = vn.metamindcrew.config.AppConfig.env("RESEND_API_KEY");
        return k != null && !k.isBlank();
    }

    public static String siteUrl() {
        String s = vn.metamindcrew.config.AppConfig.env("SITE_URL");
        if (s == null || s.isBlank()) s = "https://duannguyentuan.id.vn";
        return s.replaceAll("/+$", "");
    }

    public static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** Gửi đồng bộ; trả true nếu nhà cung cấp nhận thư. */
    public static boolean send(String to, String subject, String html) {
        return send(to, subject, html, null, null);
    }

    /** Gửi kèm một tệp đính kèm (ví dụ bản sao lưu), tối đa ~20MB. */
    public static boolean send(String to, String subject, String html, String fileName, byte[] file) {
        if (!enabled() || to == null || to.isBlank()) return false;
        try {
            String from = vn.metamindcrew.config.AppConfig.env("MAIL_FROM");
            if (from == null || from.isBlank()) from = "Meta-mind-crew <onboarding@resend.dev>";
            var body = Json.obj();
            body.put("from", from);
            body.putArray("to").add(to);
            body.put("subject", subject);
            if (fileName != null && file != null) {
                var att = body.putArray("attachments").addObject();
                att.put("filename", fileName);
                att.put("content", java.util.Base64.getEncoder().encodeToString(file));
            }
            body.put("html", "<div style=\"font-family:Arial,sans-serif;font-size:15px;line-height:1.6;color:#1F1B17\">" + html +
                    "<hr style=\"border:0;border-top:1px solid #E1BFBB\"><p style=\"font-size:12px;color:#59413E\">Email tự động từ Meta-mind-crew. Vui lòng không trả lời thư này.</p></div>");
            String base = vn.metamindcrew.config.AppConfig.env("RESEND_API_BASE");   // chỉ để kiểm thử
            HttpRequest req = HttpRequest.newBuilder(URI.create((base == null || base.isBlank() ? "https://api.resend.com" : base) + "/emails"))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + vn.metamindcrew.config.AppConfig.env("RESEND_API_KEY"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
            HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() >= 300) {
                System.err.println("[MMC] Gửi email lỗi " + res.statusCode() + ": " + res.body());
                return false;
            }
            return true;
        } catch (Exception e) {
            System.err.println("[MMC] Gửi email lỗi: " + e.getMessage());
            return false;
        }
    }

    public static void sendAsync(String to, String subject, String html) {
        Thread.startVirtualThread(() -> send(to, subject, html));
    }
}
