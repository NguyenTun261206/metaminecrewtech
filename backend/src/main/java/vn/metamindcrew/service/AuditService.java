package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.security.AuthUser;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Nhật ký có cấu trúc (như auditRepository của HHT Tuyển sinh):
 *   action  mã thao tác (STAFF_CREATE, ARTICLE_APPROVE…) – giao diện dịch sang tiếng Việt
 *   target  đối tượng bị tác động (USER #12, ARTICLE #5…)
 *   payload chi tiết (trường nào đổi từ gì sang gì)
 *   detail  câu mô tả tiếng Việt để đọc nhanh
 * log_type ACTION = "Nhật ký thao tác" (người làm), SYSTEM = "Nhật ký hệ thống" (máy tự chạy, đăng nhập, bảo mật).
 */
public final class AuditService {
    private AuditService() {}

    /** Ghi nhật ký thao tác của người dùng. */
    public static void action(Ctx ctx, String action, String targetType, Object targetId, Map<String, ?> payload, String detail) {
        AuthUser u = ctx == null ? null : ctx.user;
        insert(u == null ? null : u.id(), u == null ? "Khách" : u.fullName(), "ACTION", action, targetType, targetId, payload, detail,
                ctx == null ? null : ctx.clientIp());
    }

    public static void action(Ctx ctx, String action, String targetType, Object targetId, String detail) {
        action(ctx, action, targetType, targetId, null, detail);
    }

    /** Ghi nhật ký hệ thống (việc máy tự chạy, sự kiện bảo mật). */
    public static void system(String action, Map<String, ?> payload, String detail) {
        insert(null, "Hệ thống tự động", "SYSTEM", action, null, null, payload, detail, null);
    }

    public static void system(String detail) {
        system("SYSTEM", null, detail);
    }

    /** Sự kiện bảo mật gắn với một tài khoản (đăng nhập, đăng nhập sai, bị tạm khóa). */
    public static void security(Long userId, String actorName, String action, String detail, String ip, Map<String, ?> payload) {
        insert(userId, actorName == null ? "Khách" : actorName, "SYSTEM", action, userId == null ? null : "USER", userId, payload, detail, ip);
    }

    private static void insert(Long actorId, String actorName, String type, String action, String targetType, Object targetId,
                               Map<String, ?> payload, String detail, String ip) {
        try {
            Database.update("INSERT INTO audit_logs(actor_id, actor_name, log_type, action, target_type, target_id, payload, detail, ip) VALUES (?,?,?,?,?,?,?,?,?)",
                    actorId, actorName, type, action, targetType, targetId == null ? null : String.valueOf(targetId),
                    payload == null || payload.isEmpty() ? null : Database.jsonb(Json.write(payload)), detail, ip);
        } catch (Exception e) {
            System.err.println("[AUDIT] " + e.getMessage());
        }
    }

    /** So sánh bản cũ/mới -> {trường: {from, to}} chỉ gồm trường thay đổi. */
    public static Map<String, Object> diff(Map<String, Object> before, Map<String, Object> after, String... fields) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String f : fields) {
            Object a = before == null ? null : before.get(f), b = after == null ? null : after.get(f);
            if (b == null) continue;
            if (a == null || !String.valueOf(a).equals(String.valueOf(b))) out.put(f, Map.of("from", a == null ? "" : a, "to", b));
        }
        return out;
    }
}
