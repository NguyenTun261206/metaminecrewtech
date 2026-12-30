package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;

import java.security.SecureRandom;
import java.util.Map;

/** Giấy chứng nhận tham gia: mã kiểm tra công khai, cấp tự động khi điểm danh buổi gắn với sự kiện. */
public final class CertificateService {
    private CertificateService() {}
    static final SecureRandom RNG = new SecureRandom();
    static final String ALPHA = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    public static String newCode() {
        StringBuilder b = new StringBuilder("MMC-");
        for (int i = 0; i < 8; i++) {
            if (i == 4) b.append('-');
            b.append(ALPHA.charAt(RNG.nextInt(ALPHA.length())));
        }
        return b.toString();
    }

    /** Cấp (hoặc trả mã đã có) giấy chứng nhận cho người tham gia sự kiện. */
    public static String issueForEvent(long eventId, long userId, Long sessionId, Long issuedBy) {
        Map<String, Object> have = Database.queryOne("SELECT code, revoked FROM certificates WHERE event_id = ? AND user_id = ?", eventId, userId);
        if (have != null) {
            if (Boolean.TRUE.equals(have.get("revoked"))) Database.update("UPDATE certificates SET revoked = FALSE, issued_at = NOW() WHERE event_id = ? AND user_id = ?", eventId, userId);
            return (String) have.get("code");
        }
        Map<String, Object> e = Database.queryOne("SELECT title, event_date, location FROM events WHERE id = ?", eventId);
        Map<String, Object> u = Database.queryOne("SELECT full_name FROM users WHERE id = ?", userId);
        if (e == null || u == null) return null;
        String code = newCode();
        Database.update("INSERT INTO certificates(code, user_id, full_name, title, detail, event_id, session_id, issued_by) VALUES (?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING",
                code, userId, u.get("fullName"), "Chứng nhận tham gia: " + e.get("title"),
                "Ngày " + e.get("eventDate") + (e.get("location") == null ? "" : " tại " + e.get("location")), eventId, sessionId, issuedBy);
        NotificationService.notify(userId, "EVENT", "Bạn được cấp giấy chứng nhận tham gia " + e.get("title"),
                "Mã kiểm tra " + code + ". Tải về ở Tài khoản của tôi › Chứng nhận.", "chung-nhan.html?code=" + code, issuedBy);
        return code;
    }

    /** Sau khi điểm danh: nếu buổi điểm danh gắn với sự kiện có bật chứng nhận thì tự cấp. */
    public static String afterCheckIn(long sessionId, long userId) {
        try {
            Map<String, Object> s = Database.queryOne("SELECT s.event_id, e.certificate_enabled FROM attendance_sessions s JOIN events e ON e.id = s.event_id WHERE s.id = ?", sessionId);
            if (s == null || !Boolean.TRUE.equals(s.get("certificateEnabled"))) return null;
            return issueForEvent(((Number) s.get("eventId")).longValue(), userId, sessionId, null);
        } catch (Exception e) {
            return null;
        }
    }
}
