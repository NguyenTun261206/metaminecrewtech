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
            body.put("html", layout(subject, html));
            body.put("text", plain(html));        // bản chữ thuần: thư ít bị đánh dấu Spam hơn
            String replyTo = vn.metamindcrew.config.AppConfig.env("MAIL_REPLY_TO");
            if (replyTo != null && !replyTo.isBlank()) body.put("reply_to", replyTo.trim());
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

    /** Khung thư có nhận diện Meta-mind-crew (bảng HTML, chạy được cả Gmail, Outlook, điện thoại). */
    public static String layout(String subject, String content) {
        String site = siteUrl();
        return "<!doctype html><html lang=\"vi\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>" + esc(subject) + "</title></head>"
                + "<body style=\"margin:0;padding:0;background:#FFF8F5\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#FFF8F5;padding:24px 12px\"><tr><td align=\"center\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:560px;background:#ffffff;border:1px solid #E1BFBB;border-radius:8px;overflow:hidden\">"
                + "<tr><td style=\"background:#760009;padding:16px 24px\"><a href=\"" + site + "\" style=\"text-decoration:none\">"
                + "<img src=\"" + site + "/assets/img/icon-192.png\" width=\"36\" height=\"36\" alt=\"\" style=\"vertical-align:middle;border-radius:50%;border:0\">"
                + "<span style=\"vertical-align:middle;margin-left:10px;font-family:Arial,sans-serif;font-size:18px;font-weight:bold;color:#ffffff\">Meta-mind-crew</span></a></td></tr>"
                + "<tr><td style=\"padding:24px;font-family:Arial,sans-serif;font-size:15px;line-height:1.6;color:#1F1B17\">" + content + "</td></tr>"
                + "<tr><td style=\"padding:16px 24px;border-top:1px solid #F3DDD9;font-family:Arial,sans-serif;font-size:12px;line-height:1.5;color:#59413E\">"
                + "Email tự động từ cộng đồng sinh viên <a href=\"" + site + "\" style=\"color:#760009\">Meta-mind-crew</a>. Vui lòng không trả lời thư này.<br>"
                + "Chỉnh loại thư muốn nhận ở <a href=\"" + site + "/thong-bao.html\" style=\"color:#760009\">Cài đặt thông báo</a>.</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    static String plain(String html) {
        String t = html.replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("(?i)</p>|</li>|</h\\d>", "\n")
                .replaceAll("(?i)<a [^>]*href=\"([^\"]+)\"[^>]*>\\1</a>", "$1")
                .replaceAll("(?i)<a [^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>", "$2 ($1)").replaceAll("<[^>]+>", "")
                .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&");
        return t.replaceAll("[ \t]+", " ").replaceAll("\n\\s*\n+", "\n\n").trim() + "\n\n— Meta-mind-crew · " + siteUrl();
    }

    public static void sendAsync(String to, String subject, String html) {
        Thread.startVirtualThread(() -> send(to, subject, html));
    }
}
