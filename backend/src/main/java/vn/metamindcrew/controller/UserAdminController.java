package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.*;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.util.Xlsx;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Trang Admin › Thành viên & Leader (theo staffService / adminStaffRoutes của HHT Tuyển sinh):
 * duyệt bổ nhiệm; thêm, sửa, khóa, xóa, cấp mật khẩu tạm, đặt mật khẩu, gỡ tạm khóa, đăng xuất mọi thiết bị;
 * phân quyền / hạ quyền Leader; xuất Excel danh sách hoặc "cấp mật khẩu tạm mới & xuất Excel".
 * Mọi thay đổi quyền/khóa/mật khẩu đều hủy phiên đăng nhập của tài khoản đó ngay lập tức.
 */
public final class UserAdminController {
    private static final String LIST_FIELDS = "id, full_name, username, email, role, status, school, major, title, permissions, avatar_url, " +
            "last_login_at, password_changed_at, created_at, must_change_pw, totp_enabled, locked_until, locked_until > NOW() AS temp_locked, " +
            "(SELECT COUNT(*) FROM sessions s WHERE s.user_id = users.id AND s.expires_at > NOW()) AS sessions";

    private UserAdminController() {}

    public static void register(Router r) {
        r.get("/api/admin/nominations", UserAdminController::nominations);
        r.post("/api/admin/nominations/{id}/approve", ctx -> decide(ctx, true));
        r.post("/api/admin/nominations/{id}/reject", ctx -> decide(ctx, false));

        r.get("/api/admin/users", UserAdminController::list);
        r.post("/api/admin/users", UserAdminController::create);
        r.post("/api/admin/users/export", UserAdminController::export);
        r.get("/api/admin/users/{id}", UserAdminController::detail);
        r.put("/api/admin/users/{id}", UserAdminController::update);
        r.post("/api/admin/users/{id}/reset-password", UserAdminController::resetPassword);
        r.post("/api/admin/users/{id}/set-password", UserAdminController::setPassword);
        r.post("/api/admin/users/{id}/lock", ctx -> setStatus(ctx, "LOCKED"));
        r.post("/api/admin/users/{id}/unlock", ctx -> setStatus(ctx, "ACTIVE"));
        r.post("/api/admin/users/{id}/clear-lockout", UserAdminController::clearLockout);
        r.post("/api/admin/users/{id}/logout-all", UserAdminController::logoutAll);
        r.delete("/api/admin/users/{id}", UserAdminController::remove);

        r.get("/api/admin/leaders", UserAdminController::leaders);
        r.get("/api/admin/leaders/{id}/permissions", UserAdminController::leaderPerms);
        r.put("/api/admin/leaders/{id}/permissions", UserAdminController::saveLeaderPerms);
        r.post("/api/admin/users/{id}/promote", UserAdminController::promote);
        r.post("/api/admin/users/{id}/demote", UserAdminController::demote);
    }

    // ---------------- Bổ nhiệm Leader ----------------

    static Object nominations(Ctx ctx) {
        ctx.requirePermission("STAFF_VIEW");
        String status = Optional.ofNullable(ctx.q("status")).orElse("PENDING");
        return Map.of("nominations", Database.query("SELECT id, nominee_user_id, nominee_name, nominee_school, proposer_name, position, status, created_at, decided_at " +
                "FROM leader_nominations WHERE status = ? ORDER BY created_at", status));
    }

    static Object decide(Ctx ctx, boolean approve) {
        ctx.requirePermission("NOMINATION_APPROVE");
        long id = ctx.idParam();
        return Database.tx(() -> {
            Map<String, Object> n = Database.queryOne("SELECT * FROM leader_nominations WHERE id = ? FOR UPDATE", id);
            if (n == null) throw ApiException.notFound("đề xuất");
            if (!"PENDING".equals(n.get("status"))) throw ApiException.conflict("Đề xuất này đã được xử lý");
            Database.update("UPDATE leader_nominations SET status = ?, decided_at = NOW() WHERE id = ?", approve ? "APPROVED" : "REJECTED", id);
            String promoted = null;
            if (approve) {
                Object uid = n.get("nomineeUserId");
                if (uid == null) {
                    Map<String, Object> match = Database.queryOne("SELECT id FROM users WHERE full_name = ? AND role = 'MEMBER' LIMIT 1", n.get("nomineeName"));
                    if (match != null) uid = match.get("id");
                }
                if (uid != null) {
                    long userId = ((Number) uid).longValue();
                    Database.update("UPDATE users SET role = 'LEADER', title = COALESCE(?, title), updated_at = NOW() WHERE id = ? AND role <> 'ADMIN'", n.get("position"), userId);
                    SessionService.removeAllForUser(userId, null);
                    vn.metamindcrew.service.NotificationService.notify(userId, "SECURITY", "Bạn được bổ nhiệm làm Leader", "Đăng nhập lại để vào Không gian Leader.", "admin/khong-gian-leader.html", null);
                    promoted = "Đã nâng tài khoản thành Leader";
                }
            }
            AuditService.action(ctx, approve ? "NOMINATION_APPROVE" : "NOMINATION_REJECT", "NOMINATION", id,
                    Map.of("nominee", n.get("nomineeName"), "position", String.valueOf(n.get("position")), "proposer", String.valueOf(n.get("proposerName"))),
                    (approve ? "Duyệt" : "Từ chối") + " đề xuất bổ nhiệm Leader cho " + n.get("nomineeName"));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            out.put("message", approve ? (promoted != null ? "Đã duyệt bổ nhiệm. " + promoted + "." :
                    "Đã duyệt. Người được đề xuất chưa có tài khoản — hãy tạo tài khoản Leader cho " + n.get("nomineeName") + ".") : "Đã từ chối đề xuất");
            return out;
        });
    }

    // ---------------- Tài khoản ----------------

    static Object list(Ctx ctx) {
        ctx.requirePermission("STAFF_VIEW");
        StringBuilder sql = new StringBuilder("SELECT " + LIST_FIELDS + " FROM users WHERE 1=1");
        List<Object> args = new ArrayList<>();
        String role = ctx.q("role");
        if (role != null && !"all".equalsIgnoreCase(role)) { sql.append(" AND role = ?"); args.add(role.toUpperCase()); }
        String status = ctx.q("status");
        if ("active".equalsIgnoreCase(status)) sql.append(" AND status = 'ACTIVE' AND (locked_until IS NULL OR locked_until <= NOW())");
        else if ("locked".equalsIgnoreCase(status)) sql.append(" AND status = 'LOCKED'");
        else if ("temp_locked".equalsIgnoreCase(status)) sql.append(" AND locked_until > NOW()");
        else if ("never_login".equalsIgnoreCase(status)) sql.append(" AND last_login_at IS NULL");
        String q = ctx.q("q");
        if (q != null) {
            sql.append(" AND (full_name ILIKE ? OR username ILIKE ? OR school ILIKE ? OR email ILIKE ? OR major ILIKE ?)");
            for (int i = 0; i < 5; i++) args.add("%" + q + "%");
        }
        long total = Database.count("SELECT COUNT(*) FROM (" + sql + ") x", args.toArray());
        int limit = ctx.qInt("limit", 50, 1, 200);
        int offset = ctx.qInt("offset", 0, 0, 1_000_000);
        String sort = switch (Optional.ofNullable(ctx.q("sort")).orElse("")) {
            case "name" -> "full_name";
            case "login" -> "last_login_at DESC NULLS LAST";
            default -> "created_at DESC";
        };
        sql.append(" ORDER BY ").append(sort).append(" LIMIT ").append(limit).append(" OFFSET ").append(offset);
        return Map.of("users", Database.query(sql.toString(), args.toArray()), "total", total);
    }

    static Object detail(Ctx ctx) {
        ctx.requirePermission("STAFF_VIEW");
        Map<String, Object> u = Database.queryOne("SELECT " + LIST_FIELDS + " FROM users WHERE id = ?", ctx.idParam());
        if (u == null) throw ApiException.notFound("tài khoản");
        u.put("recentLogs", Database.query("SELECT action, detail, created_at, ip FROM audit_logs WHERE (target_type = 'USER' AND target_id = ?) OR actor_id = ? ORDER BY created_at DESC LIMIT 15",
                String.valueOf(ctx.idParam()), ctx.idParam()));
        return Map.of("user", u);
    }

    private static void checkUsername(String u) {
        if (!u.matches("^[a-z0-9_.]{3,30}$")) throw ApiException.badRequest("Tên đăng nhập 3–30 ký tự: chữ thường không dấu, số, _ hoặc .");
    }

    private static void checkEmail(String e) {
        if (!e.matches("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$") || e.length() > 160) throw ApiException.badRequest("Email không hợp lệ");
    }

    /** Admin tạo tài khoản (thành viên hoặc Leader). Không tự đặt mật khẩu -> hệ thống cấp mật khẩu tạm, bắt đổi lần đầu. */
    static Object create(Ctx ctx) {
        String role = Optional.ofNullable(ctx.str("role")).orElse("MEMBER").toUpperCase();
        if (!Permissions.ROLES.contains(role)) throw ApiException.badRequest("Vai trò không hợp lệ");
        ctx.requirePermission("LEADER".equals(role) || "ADMIN".equals(role) ? "LEADER_MANAGEMENT" : "STAFF_MANAGEMENT");
        String fullName = ctx.required("fullName", "họ và tên");
        String username = ctx.required("username", "tên đăng nhập").toLowerCase();
        String email = ctx.required("email", "email").toLowerCase();
        checkUsername(username);
        checkEmail(email);
        String chosen = ctx.str("password");
        if (chosen != null) {
            String err = PasswordHasher.validate(chosen);
            if (err != null) throw ApiException.badRequest(err);
        }
        String password = chosen != null ? chosen : PasswordHasher.temporaryPassword();
        boolean mustChange = chosen == null || !Boolean.FALSE.equals(ctx.bool("mustChangePassword"));
        if (Database.count("SELECT COUNT(*) FROM users WHERE username = ?", username) > 0) throw ApiException.conflict("Tên đăng nhập đã tồn tại");
        if (Database.count("SELECT COUNT(*) FROM users WHERE email = ?", email) > 0) throw ApiException.conflict("Email đã được dùng cho tài khoản khác");
        long id = Database.insert("INSERT INTO users(full_name, username, email, password_hash, role, school, major, title, permissions, must_change_pw, password_changed_at) " +
                        "VALUES (?,?,?,?,?,?,?,?,?,?, NOW())",
                fullName, username, email, PasswordHasher.hash(password), role, ctx.str("school"), ctx.str("major"),
                ctx.str("title"), ctx.str("permissions"), mustChange);
        AuditService.action(ctx, "STAFF_CREATE", "USER", id, Map.of("username", username, "role", role, "chosenPassword", chosen != null),
                "Tạo tài khoản " + roleLabel(role) + " @" + username);
        ctx.status = 201;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("user", Database.queryOne("SELECT " + LIST_FIELDS + " FROM users WHERE id = ?", id));
        // Mật khẩu do Admin tự đặt thì Admin đã biết -> không trả lại qua API.
        if (chosen == null) out.put("tempPassword", password);
        return out;
    }

    static Map<String, Object> target(long id) {
        Map<String, Object> u = Database.queryOne("SELECT id, full_name, username, email, role, status, school, major, title, permissions, avatar_url FROM users WHERE id = ?", id);
        if (u == null) throw ApiException.notFound("tài khoản");
        return u;
    }

    /** Leader chỉ do người có LEADER_MANAGEMENT xử lý; thành viên cần STAFF_MANAGEMENT. */
    static void requireManage(Ctx ctx, Map<String, Object> u) {
        ctx.requirePermission("MEMBER".equals(u.get("role")) ? "STAFF_MANAGEMENT" : "LEADER_MANAGEMENT");
    }

    static Object update(Ctx ctx) {
        long id = ctx.idParam();
        Map<String, Object> cur = target(id);
        requireManage(ctx, cur);
        String email = ctx.str("email");
        if (email != null) checkEmail(email.toLowerCase());
        String username = ctx.str("username");
        if (username != null) checkUsername(username.toLowerCase());
        Map<String, Object> next = new LinkedHashMap<>();
        next.put("fullName", ctx.maxLen("fullName", "Họ tên", 120));
        next.put("username", username == null ? null : username.toLowerCase());
        next.put("email", email == null ? null : email.toLowerCase());
        next.put("school", ctx.str("school"));
        next.put("major", ctx.str("major"));
        next.put("title", ctx.str("title"));
        next.put("avatarUrl", ctx.str("avatarUrl"));
        Database.update("UPDATE users SET full_name = COALESCE(?, full_name), username = COALESCE(?, username), email = COALESCE(?, email), " +
                        "school = COALESCE(?, school), major = COALESCE(?, major), title = COALESCE(?, title), avatar_url = COALESCE(?, avatar_url), updated_at = NOW() WHERE id = ?",
                next.get("fullName"), next.get("username"), next.get("email"), next.get("school"), next.get("major"), next.get("title"), next.get("avatarUrl"), id);
        Map<String, Object> diff = AuditService.diff(cur, next, "fullName", "username", "email", "school", "major", "title", "avatarUrl");
        if (next.get("username") != null && !next.get("username").equals(cur.get("username"))) SessionService.removeAllForUser(id, null);
        AuditService.action(ctx, "STAFF_UPDATE", "USER", id, diff, "Sửa thông tin tài khoản @" + cur.get("username"));
        return Map.of("user", Database.queryOne("SELECT " + LIST_FIELDS + " FROM users WHERE id = ?", id));
    }

    static Object resetPassword(Ctx ctx) {
        long id = ctx.idParam();
        Map<String, Object> cur = target(id);
        requireManage(ctx, cur);
        if (id == ctx.user.id()) throw ApiException.badRequest("Đổi mật khẩu của chính bạn bằng nút \"Đổi mật khẩu\"");
        String pw = PasswordHasher.temporaryPassword();
        Database.update("UPDATE users SET password_hash = ?, must_change_pw = TRUE, failed_login_attempts = 0, locked_until = NULL, password_changed_at = NOW(), updated_at = NOW() WHERE id = ?",
                PasswordHasher.hash(pw), id);
        int sessions = SessionService.removeAllForUser(id, null);
        boolean leader = !"MEMBER".equals(cur.get("role"));
        AuditService.action(ctx, leader ? "LEADER_NEW_PASSWORD" : "STAFF_RESET_PASSWORD", "USER", id, Map.of("sessions", sessions),
                (leader ? "Xuất mật khẩu mới cho Leader" : "Cấp lại mật khẩu cho tài khoản") + " @" + cur.get("username"));
        return Map.of("tempPassword", pw, "username", cur.get("username"),
                "message", "Mật khẩu mới chỉ hiển thị một lần, hãy gửi riêng cho người dùng. Họ phải đổi mật khẩu ở lần đăng nhập đầu.");
    }

    /** Đặt mật khẩu cụ thể cho tài khoản KHÁC (không áp dụng cho chính mình để phiên bị đánh cắp không chiếm được tài khoản Admin). */
    static Object setPassword(Ctx ctx) {
        long id = ctx.idParam();
        if (id == ctx.requireUser().id()) throw ApiException.badRequest("Đổi mật khẩu của chính bạn bằng nút \"Đổi mật khẩu\"");
        Map<String, Object> cur = target(id);
        requireManage(ctx, cur);
        String pw = ctx.required("newPassword", "mật khẩu mới");
        String err = PasswordHasher.validate(pw);
        if (err != null) throw ApiException.badRequest(err);
        if (pw.toLowerCase().contains(String.valueOf(cur.get("username")))) throw ApiException.badRequest("Mật khẩu không được chứa tên đăng nhập");
        boolean requireChange = !Boolean.FALSE.equals(ctx.bool("requireChange"));
        Database.update("UPDATE users SET password_hash = ?, must_change_pw = ?, failed_login_attempts = 0, locked_until = NULL, password_changed_at = NOW(), updated_at = NOW() WHERE id = ?",
                PasswordHasher.hash(pw), requireChange, id);
        SessionService.removeAllForUser(id, null);
        AuditService.action(ctx, "STAFF_SET_PASSWORD", "USER", id, Map.of("requireChange", requireChange), "Đặt mật khẩu cho @" + cur.get("username"));
        return Map.of("ok", true, "requireChange", requireChange);
    }

    static Object setStatus(Ctx ctx, String status) {
        long id = ctx.idParam();
        if (id == ctx.requireUser().id()) throw ApiException.badRequest("Không thể tự khóa tài khoản của chính mình");
        Map<String, Object> cur = target(id);
        requireManage(ctx, cur);
        if ("ADMIN".equals(cur.get("role")) && "LOCKED".equals(status)) ensureAnotherAdmin(id);
        Database.update("UPDATE users SET status = ?, updated_at = NOW() WHERE id = ?", status, id);
        int sessions = "LOCKED".equals(status) ? SessionService.removeAllForUser(id, null) : 0;
        AuditService.action(ctx, "LOCKED".equals(status) ? "STAFF_LOCK" : "STAFF_ACTIVATE", "USER", id, Map.of("sessions", sessions),
                ("LOCKED".equals(status) ? "Khóa" : "Mở khóa") + " tài khoản @" + cur.get("username"));
        if (!"LOCKED".equals(status)) vn.metamindcrew.service.NotificationService.notify(id, "SECURITY", "Tài khoản của bạn đã được mở khóa", null, null, null);
        return Map.of("ok", true);
    }

    /** Gỡ tạm khóa do nhập sai mật khẩu nhiều lần (khác "Khóa tài khoản"). */
    static Object clearLockout(Ctx ctx) {
        long id = ctx.idParam();
        Map<String, Object> cur = target(id);
        requireManage(ctx, cur);
        Database.update("UPDATE users SET failed_login_attempts = 0, locked_until = NULL WHERE id = ?", id);
        AuditService.action(ctx, "STAFF_UNLOCK", "USER", id, "Gỡ tạm khóa đăng nhập @" + cur.get("username"));
        return Map.of("ok", true);
    }

    /** Đăng xuất tài khoản khỏi mọi thiết bị (nghi lộ mật khẩu, máy dùng chung). */
    static Object logoutAll(Ctx ctx) {
        long id = ctx.idParam();
        Map<String, Object> cur = target(id);
        requireManage(ctx, cur);
        int n = SessionService.removeAllForUser(id, id == ctx.user.id() ? ctx.token : null);
        AuditService.action(ctx, "STAFF_LOGOUT_ALL", "USER", id, Map.of("sessions", n), "Đăng xuất @" + cur.get("username") + " khỏi " + n + " thiết bị");
        return Map.of("ok", true, "sessions", n);
    }

    static Object remove(Ctx ctx) {
        long id = ctx.idParam();
        if (id == ctx.requireUser().id()) throw ApiException.badRequest("Không thể tự xóa tài khoản của chính mình");
        Map<String, Object> cur = target(id);
        requireManage(ctx, cur);
        if ("ADMIN".equals(cur.get("role"))) ensureAnotherAdmin(id);
        Database.update("DELETE FROM users WHERE id = ?", id);
        AuditService.action(ctx, "STAFF_DELETE", "USER", id, Map.of("username", cur.get("username"), "fullName", cur.get("fullName"), "role", cur.get("role")),
                "Xóa tài khoản @" + cur.get("username"));
        return Map.of("ok", true);
    }

    // ---------------- Leader ----------------

    static Object leaders(Ctx ctx) {
        ctx.requirePermission("STAFF_VIEW");
        return Map.of("leaders", Database.query("SELECT " + LIST_FIELDS + " FROM users WHERE role = 'LEADER' ORDER BY full_name"));
    }

    /** Phân quyền: nâng thành Leader hoặc cập nhật phạm vi quản lý của Leader. */
    static Object promote(Ctx ctx) {
        ctx.requirePermission("LEADER_MANAGEMENT");
        long id = ctx.idParam();
        Map<String, Object> cur = target(id);
        if ("ADMIN".equals(cur.get("role"))) throw ApiException.badRequest("Tài khoản Admin đã có toàn quyền");
        String perms = ctx.maxLen("permissions", "Phạm vi quản lý", 255);
        String title = ctx.maxLen("title", "Chức danh", 120);
        Database.update("UPDATE users SET role = 'LEADER', permissions = COALESCE(?, permissions), title = COALESCE(?, title), updated_at = NOW() WHERE id = ?", perms, title, id);
        if (!"LEADER".equals(cur.get("role"))) SessionService.removeAllForUser(id, null);
        Map<String, Object> diff = new LinkedHashMap<>();
        if (!"LEADER".equals(cur.get("role"))) diff.put("role", Map.of("from", cur.get("role"), "to", "LEADER"));
        diff.putAll(AuditService.diff(cur, mapOf("permissions", perms, "title", title), "permissions", "title"));
        vn.metamindcrew.service.NotificationService.notify(id, "SECURITY", "Bạn được phân quyền Leader", "Đăng nhập lại để vào Không gian Leader.", "admin/khong-gian-leader.html", null);
        AuditService.action(ctx, "LEADER_GRANT", "USER", id, diff, "Phân quyền Leader cho @" + cur.get("username") + (perms != null ? ": " + perms : ""));
        return Map.of("ok", true);
    }

    /** Phân quyền Leader chi tiết: Admin bật/tắt từng nhóm quyền cho từng Leader. */
    static Object leaderPerms(Ctx ctx) {
        ctx.requirePermission("LEADER_MANAGEMENT");
        long id = ctx.idParam();
        Map<String, Object> cur = target(id);
        if (!"LEADER".equals(cur.get("role"))) throw ApiException.badRequest("Tài khoản này không phải Leader");
        Map<String, Object> d = Database.queryOne("SELECT perm_denied FROM users WHERE id = ?", id);
        Set<String> denied = new HashSet<>();
        if (d.get("permDenied") != null) for (String x : ((String) d.get("permDenied")).split(",")) if (!x.isBlank()) denied.add(x.trim());
        List<Map<String, Object>> groups = new ArrayList<>();
        for (String g : vn.metamindcrew.security.Permissions.of("LEADER")) {
            groups.add(Map.of("key", g, "label", vn.metamindcrew.security.Permissions.LABEL.getOrDefault(g, g), "on", !denied.contains(g)));
        }
        return Map.of("user", Map.of("id", id, "fullName", cur.get("fullName"), "username", cur.get("username")), "groups", groups);
    }

    static Object saveLeaderPerms(Ctx ctx) {
        ctx.requirePermission("LEADER_MANAGEMENT");
        long id = ctx.idParam();
        Map<String, Object> cur = target(id);
        if (!"LEADER".equals(cur.get("role"))) throw ApiException.badRequest("Tài khoản này không phải Leader");
        List<String> leaderGroups = vn.metamindcrew.security.Permissions.of("LEADER");
        List<String> off = new ArrayList<>();
        for (var x : ctx.body().path("denied")) if (leaderGroups.contains(x.asText())) off.add(x.asText());
        Database.update("UPDATE users SET perm_denied = ?, updated_at = NOW() WHERE id = ?", off.isEmpty() ? null : String.join(",", off), id);
        vn.metamindcrew.security.Permissions.invalidate(id);
        AuditService.action(ctx, "LEADER_PERMS", "USER", id, Map.of("denied", String.join(", ", off)),
                "Phân quyền chi tiết cho Leader @" + cur.get("username") + (off.isEmpty() ? ": bật đủ quyền" : ": tắt " + off.size() + " nhóm quyền"));
        vn.metamindcrew.service.NotificationService.notify(id, "SECURITY", "Admin đã thay đổi quyền Leader của bạn",
                off.isEmpty() ? "Bạn có đủ quyền Leader." : "Một số chức năng đã được tắt. Tải lại trang quản trị để cập nhật menu.", "admin/index.html", null);
        return Map.of("ok", true);
    }

    static Object demote(Ctx ctx) {
        ctx.requirePermission("LEADER_MANAGEMENT");
        long id = ctx.idParam();
        Map<String, Object> cur = target(id);
        if (!"LEADER".equals(cur.get("role"))) throw ApiException.badRequest("Tài khoản này không phải Leader");
        Database.update("UPDATE users SET role = 'MEMBER', permissions = NULL, perm_denied = NULL, updated_at = NOW() WHERE id = ?", id);
        SessionService.removeAllForUser(id, null);
        vn.metamindcrew.service.NotificationService.notify(id, "SECURITY", "Quyền Leader của bạn đã được thu hồi", "Tài khoản trở về quyền thành viên.", null, null);
        AuditService.action(ctx, "LEADER_REVOKE", "USER", id, Map.of("role", Map.of("from", "LEADER", "to", "MEMBER"), "permissions", String.valueOf(cur.get("permissions"))),
                "Hạ quyền Leader @" + cur.get("username") + " về thành viên");
        return Map.of("ok", true);
    }

    // ---------------- Xuất Excel ----------------

    /**
     * mode LIST: danh sách tài khoản, KHÔNG có mật khẩu (mật khẩu băm một chiều, không ai xem lại được).
     * mode NEW_PASSWORDS: cấp mật khẩu tạm MỚI cho tài khoản đã chọn (trừ chính mình), ghi vào tệp để phát;
     * mật khẩu cũ hết hiệu lực, người dùng bị đăng xuất và phải đổi mật khẩu ở lần đăng nhập đầu.
     */
    static Object export(Ctx ctx) {
        String mode = Optional.ofNullable(ctx.str("mode")).orElse("LIST");
        boolean withPw = "NEW_PASSWORDS".equals(mode);
        ctx.requirePermission(withPw ? "LEADER_MANAGEMENT" : "STAFF_MANAGEMENT");
        String role = ctx.str("role");
        Map<Long, String> issued = new LinkedHashMap<>();
        List<Map<String, Object>> rows;
        if (withPw) {
            if (!Boolean.TRUE.equals(ctx.bool("confirm"))) throw ApiException.badRequest("Cần xác nhận: cấp mật khẩu tạm mới sẽ làm mật khẩu cũ hết hiệu lực");
            Set<Long> ids = new LinkedHashSet<>();
            JsonNode arr = ctx.body().get("ids");
            if (arr != null && arr.isArray()) for (JsonNode x : arr) if (x.canConvertToLong() && x.asLong() > 0 && x.asLong() != ctx.user.id()) ids.add(x.asLong());
            if (ids.isEmpty()) throw ApiException.badRequest("Chọn ít nhất một tài khoản (không tính tài khoản của bạn) để cấp mật khẩu tạm");
            if (ids.size() > 200) throw ApiException.badRequest("Mỗi lần cấp tối đa 200 tài khoản");
            Database.tx(() -> {
                for (long id : ids) {
                    Map<String, Object> u = Database.queryOne("SELECT id, role FROM users WHERE id = ? FOR UPDATE", id);
                    if (u == null) throw ApiException.notFound("tài khoản #" + id);
                    if ("ADMIN".equals(u.get("role"))) throw ApiException.badRequest("Không cấp mật khẩu hàng loạt cho tài khoản Admin");
                    String pw = PasswordHasher.temporaryPassword();
                    Database.update("UPDATE users SET password_hash = ?, must_change_pw = TRUE, failed_login_attempts = 0, locked_until = NULL, password_changed_at = NOW() WHERE id = ?",
                            PasswordHasher.hash(pw), id);
                    SessionService.removeAllForUser(id, null);
                    issued.put(id, pw);
                }
                return null;
            });
            rows = new ArrayList<>();
            for (long id : issued.keySet()) rows.add(Database.queryOne("SELECT " + LIST_FIELDS + " FROM users WHERE id = ?", id));
            AuditService.action(ctx, "STAFF_EXPORT_PASSWORDS", "USER", null, Map.of("count", issued.size(), "ids", issued.keySet()), "Cấp và xuất mật khẩu tạm cho " + issued.size() + " tài khoản");
        } else {
            rows = role == null || "all".equalsIgnoreCase(role) ? Database.query("SELECT " + LIST_FIELDS + " FROM users ORDER BY role, full_name")
                    : Database.query("SELECT " + LIST_FIELDS + " FROM users WHERE role = ? ORDER BY full_name", role.toUpperCase());
            AuditService.action(ctx, "STAFF_EXPORT", "USER", null, Map.of("count", rows.size()), "Xuất danh sách " + rows.size() + " tài khoản ra Excel");
        }
        ZoneId z = DashboardController.zone();
        DateTimeFormatter f = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");
        java.util.function.Function<Object, String> fmt = v -> v == null ? "" : OffsetDateTime.parse(String.valueOf(v).replace("Z", "+00:00")).atZoneSameInstant(z).format(f);
        List<String> headers = new ArrayList<>(List.of("STT", "Tên đăng nhập"));
        if (withPw) headers.add("Mật khẩu tạm");
        headers.addAll(List.of("Họ tên", "Vai trò", "Chức danh / Quyền", "Trường", "Email", "Trạng thái", "Đăng nhập gần nhất", "Đổi mật khẩu gần nhất"));
        List<List<Object>> data = new ArrayList<>();
        int i = 0;
        for (var u : rows) {
            List<Object> line = new ArrayList<>(List.of(++i, u.get("username")));
            if (withPw) line.add(issued.get(((Number) u.get("id")).longValue()));
            String status = "LOCKED".equals(u.get("status")) ? "Đã khóa" : Boolean.TRUE.equals(u.get("tempLocked")) ? "Tạm khóa (nhập sai)" : "Hoạt động";
            line.addAll(Arrays.asList(u.get("fullName"), Permissions.ROLE_LABEL.get(u.get("role")),
                    String.join(" • ", Arrays.asList(Objects.toString(u.get("title"), ""), Objects.toString(u.get("permissions"), ""))).replaceAll("^ • | • $", ""),
                    Objects.toString(u.get("school"), ""), u.get("email"), status, fmt.apply(u.get("lastLoginAt")), fmt.apply(u.get("passwordChangedAt"))));
            data.add(line);
        }
        String now = OffsetDateTime.now().atZoneSameInstant(z).format(f);
        String note = withPw
                ? "MẬT KHẨU TẠM CẤP LÚC " + now + " – TÀI LIỆU MẬT: phát riêng từng người, xóa tệp sau khi phát. Người dùng phải đổi mật khẩu ở lần đăng nhập đầu."
                : "DANH SÁCH TÀI KHOẢN META-MIND-CREW – xuất lúc " + now + ". Mật khẩu được mã hóa một chiều nên không có trong tệp; cần mật khẩu thì dùng \"Cấp mật khẩu tạm & xuất Excel\".";
        int[] widths = withPw ? new int[]{6, 20, 18, 26, 18, 30, 26, 28, 18, 20, 20} : new int[]{6, 20, 26, 18, 30, 26, 28, 18, 20, 20};
        byte[] file = Xlsx.write(withPw ? "Mật khẩu tạm" : "Tài khoản", note, headers, data, widths);
        String day = LocalDate.now(z).toString();
        return new HttpApp.RawResponse("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", file,
                Map.of("Content-Disposition", "attachment; filename=\"" + (withPw ? "mat-khau-tam-" : "tai-khoan-") + day + ".xlsx\"", "Cache-Control", "no-store"));
    }

    private static Map<String, Object> mapOf(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static void ensureAnotherAdmin(long excludeId) {
        if (Database.count("SELECT COUNT(*) FROM users WHERE role = 'ADMIN' AND status = 'ACTIVE' AND id <> ?", excludeId) == 0) {
            throw ApiException.conflict("Hệ thống cần ít nhất một Admin đang hoạt động");
        }
    }

    static String roleLabel(String role) {
        return switch (role) {
            case "ADMIN" -> "Admin";
            case "LEADER" -> "Leader";
            default -> "thành viên";
        };
    }
}
