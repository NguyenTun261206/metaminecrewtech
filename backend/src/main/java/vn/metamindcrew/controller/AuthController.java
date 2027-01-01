package vn.metamindcrew.controller;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.*;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.SettingsService;
import vn.metamindcrew.service.MailService;
import vn.metamindcrew.service.EmailVerifyService;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Đăng ký, đăng nhập, đăng xuất, thông tin tài khoản, đổi mật khẩu (theo authService của HHT Tuyển sinh):
 *  - Nhập sai mật khẩu liên tiếp login_max_failed_attempts lần -> tạm khóa login_lock_minutes phút (Admin "Gỡ tạm khóa").
 *  - Phiên lưu ở máy chủ; /api/auth/me trả permissions để giao diện ẩn/hiện chức năng.
 */
public final class AuthController {
    private static final RateLimiter LOGIN_LIMIT = new RateLimiter(20, 10 * 60_000L);
    private static final RateLimiter REGISTER_LIMIT = new RateLimiter(5, 60 * 60_000L);
    /** Băm giả để thời gian trả lời như nhau dù tên đăng nhập có tồn tại hay không. */
    private static final String DUMMY_HASH = PasswordHasher.hash("mmc-dummy-password-1");

    static final String USER_FIELDS = "id, full_name, username, email, role, status, school, major, title, permissions, avatar_url, lang, " +
            "must_change_pw, last_login_at, password_changed_at, locked_until, created_at, " +
            "email_verified_at IS NOT NULL AS email_verified, password_random, google_sub IS NOT NULL AS google_linked, delete_requested_at, portfolio_public";

    private AuthController() {}

    public static void register(Router r) {
        r.post("/api/auth/register", AuthController::signup);
        r.post("/api/auth/login", AuthController::login);
        r.post("/api/auth/logout", AuthController::logout);
        r.get("/api/auth/me", AuthController::me);
        r.put("/api/auth/me", AuthController::updateMe);
        r.post("/api/auth/change-password", AuthController::changePassword);
    }

    static Object signup(Ctx ctx) {
        SettingsService.checkMaintenance(ctx);
        if (!SettingsService.flag("registration_open", true)) {
            throw new ApiException(403, "Cổng đăng ký thành viên mới đang tạm đóng");
        }
        REGISTER_LIMIT.check("reg:" + ctx.clientIp(), "Bạn đã đăng ký quá nhiều lần, vui lòng thử lại sau");

        String fullName = ctx.required("fullName", "họ và tên");
        String username = ctx.required("username", "tên đăng nhập").toLowerCase();
        String email = ctx.required("email", "email").toLowerCase();
        String password = ctx.required("password", "mật khẩu");
        String confirm = ctx.str("confirmPassword");

        if (fullName.length() > 120) throw ApiException.badRequest("Họ và tên quá dài");
        if (!username.matches("^[a-z0-9_.]{4,30}$")) {
            throw ApiException.badRequest("Tên đăng nhập 4–30 ký tự, chỉ gồm chữ thường không dấu, số, dấu _ hoặc .");
        }
        if (!email.matches("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$") || email.length() > 160) {
            throw ApiException.badRequest("Email không hợp lệ");
        }
        String pwErr = PasswordHasher.validate(password);
        if (pwErr != null) throw ApiException.badRequest(pwErr);
        if (password.toLowerCase().contains(username)) throw ApiException.badRequest("Mật khẩu không được chứa tên đăng nhập");
        if (confirm != null && !confirm.equals(password)) throw ApiException.badRequest("Mật khẩu nhập lại không khớp");
        if (!Boolean.TRUE.equals(ctx.bool("agree"))) throw ApiException.badRequest("Bạn cần đồng ý với Điều khoản tham gia");

        if (Database.count("SELECT COUNT(*) FROM users WHERE username = ?", username) > 0) {
            throw ApiException.conflict("Tên đăng nhập đã được sử dụng");
        }
        if (Database.count("SELECT COUNT(*) FROM users WHERE email = ?", email) > 0) {
            throw ApiException.conflict("Email đã được đăng ký");
        }
        long id = Database.insert("INSERT INTO users(full_name, username, email, password_hash, role, status, school, major, password_changed_at) " +
                        "VALUES (?,?,?,?, 'MEMBER', 'ACTIVE', ?, ?, NOW())",
                fullName, username, email, PasswordHasher.hash(password), ctx.maxLen("school", "Tên trường", 160), ctx.maxLen("major", "Ngành", 160));
        AuditService.security(id, fullName, "USER_REGISTER", "Đăng ký tài khoản thành viên mới @" + username, ctx.clientIp(), null);
        if (MailService.enabled()) EmailVerifyService.sendQuietly(id, ctx.clientIp());
        ctx.status = 201;
        return session(id, ctx);
    }

    static Object login(Ctx ctx) {
        String username = ctx.required("username", "tên đăng nhập").toLowerCase();
        String password = ctx.required("password", "mật khẩu");
        LOGIN_LIMIT.check("login:" + ctx.clientIp(), "Quá nhiều lần đăng nhập từ máy này, vui lòng thử lại sau 10 phút");

        Map<String, Object> u = Database.queryOne("SELECT id, full_name, username, password_hash, status, role, failed_login_attempts, " +
                "locked_until > NOW() AS is_locked, CEIL(EXTRACT(EPOCH FROM (locked_until - NOW())) / 60) AS lock_left FROM users WHERE username = ? OR email = ?", username, username);
        if (u == null) {
            PasswordHasher.verify(password, DUMMY_HASH);
            AuditService.security(null, "Khách", "LOGIN_FAILED", "Đăng nhập sai: tên đăng nhập \"" + username + "\" không tồn tại", ctx.clientIp(), null);
            throw new ApiException(401, "Sai tên đăng nhập hoặc mật khẩu");
        }
        long id = ((Number) u.get("id")).longValue();
        String name = (String) u.get("fullName");
        if ("LOCKED".equals(u.get("status"))) throw new ApiException(403, "Tài khoản đã bị khóa, vui lòng liên hệ ban điều phối");
        if (Boolean.TRUE.equals(u.get("isLocked"))) {
            throw new ApiException(423, "Tài khoản đang tạm khóa do nhập sai mật khẩu nhiều lần. Thử lại sau "
                    + ((Number) u.get("lockLeft")).intValue() + " phút hoặc nhờ Admin gỡ tạm khóa.");
        }
        if (!PasswordHasher.verify(password, (String) u.get("passwordHash"))) {
            int max = SettingsService.integer("login_max_failed_attempts", 5);
            int minutes = SettingsService.integer("login_lock_minutes", 15);
            int fails = ((Number) u.get("failedLoginAttempts")).intValue() + 1;
            if (fails >= max) {
                Database.update("UPDATE users SET failed_login_attempts = 0, locked_until = NOW() + make_interval(mins => ?) WHERE id = ?", minutes, id);
                SessionService.removeAllForUser(id, null);
                SessionService.logEvent(id, false, "LOCKED", ctx.clientIp(), ctx.userAgent());
                vn.metamindcrew.service.NotificationService.notify(id, "SECURITY", "Tài khoản tạm khóa " + minutes + " phút vì nhập sai mật khẩu " + max + " lần",
                        "Có người vừa thử đăng nhập tài khoản của bạn từ IP " + ctx.clientIp() + ". Nếu không phải bạn, hãy đổi mật khẩu và bật xác thực 2 lớp.", "tai-khoan.html#bao-mat", null);
                AuditService.security(id, name, "LOGIN_LOCKED", "Tạm khóa @" + u.get("username") + " " + minutes + " phút do nhập sai mật khẩu " + max + " lần", ctx.clientIp(), Map.of("minutes", minutes));
                throw new ApiException(423, "Nhập sai quá " + max + " lần, tài khoản tạm khóa " + minutes + " phút");
            }
            Database.update("UPDATE users SET failed_login_attempts = ? WHERE id = ?", fails, id);
            SessionService.logEvent(id, false, "WRONG_PASSWORD", ctx.clientIp(), ctx.userAgent());
            AuditService.security(id, name, "LOGIN_FAILED", "Đăng nhập sai mật khẩu @" + u.get("username") + " (lần " + fails + "/" + max + ")", ctx.clientIp(), null);
            throw new ApiException(401, "Sai tên đăng nhập hoặc mật khẩu" + (max - fails <= 2 ? " (còn " + (max - fails) + " lần thử trước khi tạm khóa)" : ""));
        }
        if (SettingsService.flag("maintenance_mode", false) && "MEMBER".equals(u.get("role"))) {
            throw new ApiException(503, "Hệ thống đang bảo trì, vui lòng quay lại sau");
        }
        Database.update("UPDATE users SET last_login_at = NOW(), failed_login_attempts = 0, locked_until = NULL WHERE id = ?", id);
        AuditService.security(id, name, "LOGIN_SUCCESS", "Đăng nhập @" + u.get("username"), ctx.clientIp(), null);
        return TwoFactorController.loginOrChallenge(id, ctx);
    }

    static Map<String, Object> session(long userId, Ctx ctx) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("token", SessionService.create(userId, ctx.clientIp(), ctx.userAgent()));
        out.put("user", userJson(userId));
        return out;
    }

    static Map<String, Object> userJson(long userId) {
        Map<String, Object> user = Database.queryOne("SELECT " + USER_FIELDS + " FROM users WHERE id = ?", userId);
        if (user != null) {
            user.put("roleLabel", Permissions.ROLE_LABEL.get(user.get("role")));
            user.put("grants", Permissions.of((String) user.get("role")));
        }
        return user;
    }

    static Object logout(Ctx ctx) {
        SessionService.remove(ctx.token);
        return Map.of("ok", true);
    }

    static Object me(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> user = userJson(u.id());
        if (user == null) throw ApiException.unauthorized();
        return Map.of("user", user, "permissions", Permissions.ofUser(u));
    }

    /** Thành viên tự cập nhật thông tin cơ bản của mình. */
    static Object updateMe(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String fullName = ctx.maxLen("fullName", "Họ và tên", 120);
        String email = ctx.str("email");
        if (email != null && !email.matches("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$")) throw ApiException.badRequest("Email không hợp lệ");
        String av = ctx.str("avatarUrl");
        if (av != null && !av.matches("^(/api/media/\\d+|https://\\S+)$")) throw ApiException.badRequest("Ảnh đại diện không hợp lệ");
        boolean emailChanged = false;
        if (email != null) {
            email = email.trim().toLowerCase();
            if (email.length() > 160) throw ApiException.badRequest("Email quá dài");
            if (Database.count("SELECT COUNT(*) FROM users WHERE email = ? AND id <> ?", email, u.id()) > 0) throw ApiException.conflict("Email này đã được tài khoản khác dùng");
            emailChanged = Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND email IS DISTINCT FROM ?", u.id(), email) > 0;
        }
        Database.update("UPDATE users SET full_name = COALESCE(?, full_name), email = COALESCE(?, email), " +
                        "school = COALESCE(?, school), major = COALESCE(?, major), avatar_url = COALESCE(?, avatar_url), updated_at = NOW() WHERE id = ?",
                fullName, email == null ? null : email.toLowerCase(), ctx.maxLen("school", "Tên trường", 160),
                ctx.maxLen("major", "Ngành", 160), ctx.maxLen("avatarUrl", "Đường dẫn ảnh", 1000), u.id());
        if (emailChanged) {
            Database.update("UPDATE users SET email_verified_at = NULL WHERE id = ?", u.id());
            AuditService.security(u.id(), u.fullName(), "EMAIL_CHANGE", "Đổi email tài khoản, cần xác thực lại", ctx.clientIp(), null);
            if (MailService.enabled()) EmailVerifyService.sendQuietly(u.id(), ctx.clientIp());
        }
        return me(ctx);
    }

    /** Tự đổi mật khẩu (cần mật khẩu hiện tại); các thiết bị khác bị đăng xuất, giữ phiên đang dùng. */
    static Object changePassword(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        // Tài khoản tạo bằng Google chưa có mật khẩu tự đặt: đặt mật khẩu lần đầu không cần mật khẩu cũ
        boolean firstSet = Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND password_random", u.id()) > 0;
        String current = firstSet ? "" : ctx.required("currentPassword", "mật khẩu hiện tại");
        String next = ctx.required("newPassword", "mật khẩu mới");
        String err = PasswordHasher.validate(next);
        if (err != null) throw ApiException.badRequest(err);
        if (next.toLowerCase().contains(u.username())) throw ApiException.badRequest("Mật khẩu không được chứa tên đăng nhập");
        if (next.equals(current)) throw ApiException.badRequest("Mật khẩu mới phải khác mật khẩu hiện tại");
        Map<String, Object> row = Database.queryOne("SELECT password_hash FROM users WHERE id = ?", u.id());
        if (row == null || (!firstSet && !PasswordHasher.verify(current, (String) row.get("passwordHash")))) {
            throw ApiException.badRequest("Mật khẩu hiện tại không đúng");
        }
        Database.update("UPDATE users SET password_hash = ?, must_change_pw = FALSE, password_random = FALSE, password_changed_at = NOW(), updated_at = NOW() WHERE id = ?",
                PasswordHasher.hash(next), u.id());
        int others = SessionService.removeAllForUser(u.id(), ctx.token);
        AuditService.action(ctx, "PASSWORD_CHANGE", "USER", u.id(), Map.of("otherSessions", others), "Tự đổi mật khẩu tài khoản @" + u.username());
        vn.metamindcrew.service.NotificationService.notify(u.id(), "SECURITY", "Mật khẩu tài khoản vừa được đổi",
                "Nếu không phải bạn đổi, hãy liên hệ Admin ngay.", null, null);
        return Map.of("ok", true, "message", "Đã đổi mật khẩu" + (others > 0 ? ", đã đăng xuất " + others + " thiết bị khác" : ""));
    }
}
