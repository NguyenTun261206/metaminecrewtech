package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;

import java.util.*;

/**
 * Admin gửi email cho thành viên: cả cộng đồng, chỉ Leader, một nhóm, người đăng ký một sự kiện, hoặc một người.
 * Chỉ gửi tới email đã xác thực và người không tắt "Email chung từ ban điều phối" trong Cài đặt thông báo.
 * Gửi dần trong nền (~2 thư/giây, đúng hạn mức Resend miễn phí); mỗi người cũng nhận một thông báo trên web.
 */
public final class EmailCampaignService {
    private EmailCampaignService() {}

    /** audience: ALL | LEADERS | GROUP:id | EVENT:id | USER:username */
    public static List<Map<String, Object>> recipients(String audience) {
        String base = "SELECT DISTINCT u.id, u.email, u.full_name FROM users u ";
        String cond = " u.status = 'ACTIVE' AND u.email IS NOT NULL AND u.email_verified_at IS NOT NULL";
        if (audience == null) throw ApiException.badRequest("Chọn người nhận");
        if (audience.equals("ALL")) return Database.query(base + "WHERE" + cond);
        if (audience.equals("LEADERS")) return Database.query(base + "WHERE u.role IN ('LEADER','ADMIN') AND" + cond);
        if (audience.equals("MEMBERS")) return Database.query(base + "WHERE u.role = 'MEMBER' AND" + cond);
        if (audience.startsWith("GROUP:")) return Database.query(base + "JOIN group_members gm ON gm.user_id = u.id WHERE gm.group_id = ? AND" + cond, num(audience));
        if (audience.startsWith("EVENT:")) return Database.query(base + "JOIN event_registrations r ON r.user_id = u.id WHERE r.event_id = ? AND" + cond, num(audience));
        if (audience.startsWith("USER:")) return Database.query(base + "WHERE (u.username = ? OR u.email = ?) AND" + cond, audience.substring(5).trim().toLowerCase(Locale.ROOT), audience.substring(5).trim().toLowerCase(Locale.ROOT));
        throw ApiException.badRequest("Nhóm người nhận không hợp lệ");
    }

    static long num(String a) {
        try { return Long.parseLong(a.substring(a.indexOf(':') + 1).trim()); } catch (Exception e) { throw ApiException.badRequest("Mã nhóm/sự kiện không hợp lệ"); }
    }

    public static Map<String, Object> preview(String audience) {
        List<Map<String, Object>> r = recipients(audience);
        long optedOut = r.stream().filter(x -> !NotificationService.wantsEmail(((Number) x.get("id")).longValue(), "NEWS")).count();
        long unverified = switch (audience) {
            case "ALL" -> Database.count("SELECT COUNT(*) FROM users WHERE status = 'ACTIVE' AND email_verified_at IS NULL");
            default -> 0;
        };
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("recipients", r.size() - optedOut);
        out.put("optedOut", optedOut);
        out.put("unverified", unverified);
        out.put("mailEnabled", MailService.enabled());
        return out;
    }

    public static String toHtml(String body) {
        StringBuilder sb = new StringBuilder();
        for (String para : body.replace("\r", "").split("\n\\s*\n")) {
            String p = MailService.esc(para.trim()).replace("\n", "<br>");
            p = p.replaceAll("\\*\\*(.+?)\\*\\*", "<b>$1</b>")
                 .replaceAll("(https://[\\w./?=&%#:+~-]+)", "<a href=\"$1\">$1</a>");
            if (!p.isBlank()) sb.append("<p>").append(p).append("</p>");
        }
        return sb.toString();
    }

    public static Map<String, Object> send(String audience, String subject, String body, String audienceLabel, long actorId) {
        if (!MailService.enabled()) throw new ApiException(503, "Web chưa bật gửi email. Đặt RESEND_API_KEY và MAIL_FROM trong cấu hình máy chủ (Render: Environment; Ubuntu: /etc/metamindcrew/metamindcrew.env) rồi thử lại.");
        if (subject == null || subject.isBlank() || subject.length() > 200) throw ApiException.badRequest("Tiêu đề 1–200 ký tự");
        if (body == null || body.isBlank() || body.length() > 10000) throw ApiException.badRequest("Nội dung 1–10.000 ký tự");
        if (Database.count("SELECT COUNT(*) FROM email_campaigns WHERE created_at > NOW() - INTERVAL '1 hour'") >= 5)
            throw new ApiException(429, "Đã gửi 5 đợt email trong 1 giờ qua. Chờ một lúc để tránh bị đánh dấu thư rác.");
        List<Map<String, Object>> list = new ArrayList<>(recipients(audience));
        list.removeIf(x -> !NotificationService.wantsEmail(((Number) x.get("id")).longValue(), "NEWS"));
        if (list.isEmpty()) throw ApiException.badRequest("Không có người nhận nào (cần email đã xác thực và chưa tắt nhận email chung).");
        if (list.size() > 2000) throw ApiException.badRequest("Tối đa 2.000 người mỗi đợt");
        long cid = sendBulk(list, subject.trim(), body, toHtml(body), body.replaceAll("\\s+", " ").trim(),
                audienceLabel == null ? audience : audienceLabel, actorId, "thong-bao.html");
        return Map.of("ok", true, "id", cid, "recipients", list.size(),
                "message", "Đang gửi tới " + list.size() + " người (khoảng " + Math.max(1, list.size() / 100) + " phút). Theo dõi ở Lịch sử gửi.");
    }

    /** Thân thư đầy đủ (lời chào + nội dung + dòng cách tắt nhận) cho một người. */
    public static String personal(String fullName, String html) {
        return "<p>Chào " + MailService.esc(fullName == null ? "bạn" : fullName) + ",</p>" + html +
                "<p style=\"color:#777;font-size:12px\">Bạn nhận thư này vì là thành viên Meta-mind-crew. Tắt mục \"Email chung từ ban điều phối\" trong Cài đặt thông báo nếu không muốn nhận.</p>";
    }

    /** Gửi nền cho danh sách đã lọc, ghi vào lịch sử gửi; trả mã đợt gửi. */
    public static long sendBulk(List<Map<String, Object>> list, String subject, String rawBody, String html, String snippet, String label, Long actorId, String link) {
        long cid = Database.insert("INSERT INTO email_campaigns(subject, body, audience, recipients, created_by) VALUES (?,?,?,?,?)",
                subject, rawBody, label, list.size(), actorId);
        Thread.startVirtualThread(() -> {
            int ok = 0, fail = 0;
            for (var r : list) {
                long uid = ((Number) r.get("id")).longValue();
                boolean sent = MailService.send((String) r.get("email"), subject, personal((String) r.get("fullName"), html));
                if (sent) ok++; else fail++;
                NotificationService.webOnly(uid, "NEWS", subject, snippet, link, actorId);
                try { Thread.sleep(550); } catch (InterruptedException e) { break; }
                if ((ok + fail) % 20 == 0) Database.update("UPDATE email_campaigns SET sent = ?, failed = ? WHERE id = ?", ok, fail, cid);
            }
            Database.update("UPDATE email_campaigns SET sent = ?, failed = ?, finished_at = NOW() WHERE id = ?", ok, fail, cid);
        });
        return cid;
    }

    public static List<Map<String, Object>> history() {
        return Database.query("SELECT c.id, c.subject, c.audience, c.recipients, c.sent, c.failed, c.created_at, c.finished_at, u.full_name AS by_name " +
                "FROM email_campaigns c LEFT JOIN users u ON u.id = c.created_by ORDER BY c.id DESC LIMIT 30");
    }
}
