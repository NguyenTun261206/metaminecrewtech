package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.PasswordHasher;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.security.SessionService;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.MailService;
import vn.metamindcrew.service.SettingsService;
import vn.metamindcrew.service.EmailVerifyService;
import vn.metamindcrew.security.AuthUser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

/**
 * Quên mật khẩu qua email (cần RESEND_API_KEY) và đăng nhập bằng Google (cần GOOGLE_CLIENT_ID).
 * Chưa cấu hình thì giao diện tự ẩn các nút này (xem /api/public/config).
 */
public final class AccountController {
    static final RateLimiter FORGOT_LIMIT = new RateLimiter(5, 60 * 60_000L);
    static final RateLimiter RESET_LIMIT = new RateLimiter(10, 60 * 60_000L);
    static final RateLimiter GOOGLE_LIMIT = new RateLimiter(20, 10 * 60_000L);
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private AccountController() {}

    public static void register(Router r) {
        r.post("/api/auth/forgot", AccountController::forgot);
        r.post("/api/auth/reset", AccountController::reset);
        r.post("/api/auth/google", AccountController::google);
        r.post("/api/auth/google/link", AccountController::googleLink);
        r.post("/api/auth/google/unlink", AccountController::googleUnlink);
        r.post("/api/auth/verify-email/send", ctx -> {
            AuthUser u = ctx.requireUser();
            VERIFY_LIMIT.check("ev:" + ctx.clientIp(), "Bạn thao tác quá nhiều lần, thử lại sau");
            return Map.of("ok", true, "message", EmailVerifyService.send(u.id(), ctx.clientIp()));
        });
        r.post("/api/auth/verify-email", ctx -> {
            VERIFY_LIMIT.check("ev:" + ctx.clientIp(), "Bạn thao tác quá nhiều lần, thử lại sau");
            String token = ctx.str("token");
            if (token != null && !token.isBlank()) {
                String name = EmailVerifyService.verifyToken(token.trim(), ctx.clientIp());
                return Map.of("ok", true, "message", "Đã xác thực email cho " + name + ". Cảm ơn bạn!");
            }
            AuthUser u = ctx.requireUser();
            EmailVerifyService.verifyCode(u.id(), ctx.str("code"), ctx.clientIp());
            return Map.of("ok", true, "message", "Đã xác thực email. Bạn dùng được đầy đủ chức năng cộng đồng.");
        });
    }

    static final RateLimiter VERIFY_LIMIT = new RateLimiter(30, 10 * 60_000L);

    public static String googleClientId() {
        String id = vn.metamindcrew.config.AppConfig.env("GOOGLE_CLIENT_ID");
        return id == null || id.isBlank() || !SettingsService.flag("google_login", true) ? null : id.trim();
    }

    static Object forgot(Ctx ctx) {
        FORGOT_LIMIT.check("forgot:" + ctx.clientIp(), "Bạn yêu cầu quá nhiều lần, vui lòng thử lại sau 1 giờ");
        if (!MailService.enabled()) throw new ApiException(503, "Chức năng gửi email chưa được bật. Liên hệ Admin để được cấp lại mật khẩu.");
        String email = ctx.required("email", "email").trim().toLowerCase(Locale.ROOT);
        Map<String, Object> u = Database.queryOne("SELECT id, full_name, email FROM users WHERE (email = ? OR username = ?) AND status = 'ACTIVE'", email, email);
        if (u != null && Database.count("SELECT COUNT(*) FROM password_resets WHERE user_id = ? AND created_at > NOW() - INTERVAL '2 minutes'", u.get("id")) == 0) {
            byte[] raw = new byte[32];
            new SecureRandom().nextBytes(raw);
            String token = HexFormat.of().formatHex(raw);
            Database.update("INSERT INTO password_resets(user_id, token_hash, expires_at, ip) VALUES (?,?, NOW() + INTERVAL '30 minutes', ?)",
                    u.get("id"), SessionService.sha256(token), ctx.clientIp());
            String link = MailService.siteUrl() + "/quen-mat-khau.html?token=" + token;
            MailService.sendAsync((String) u.get("email"), "Đặt lại mật khẩu Meta-mind-crew",
                    "<p>Chào " + MailService.esc((String) u.get("fullName")) + ",</p><p>Bạn (hoặc ai đó) vừa yêu cầu đặt lại mật khẩu. Bấm nút dưới đây trong 30 phút:</p>" +
                    "<p><a href=\"" + link + "\" style=\"display:inline-block;padding:10px 18px;background:#760009;color:#fff;border-radius:4px;text-decoration:none\">Đặt lại mật khẩu</a></p>" +
                    "<p>Nếu không phải bạn, hãy bỏ qua email này. Mật khẩu hiện tại vẫn giữ nguyên.</p>");
            AuditService.security(((Number) u.get("id")).longValue(), (String) u.get("fullName"), "PASSWORD_RESET_EMAIL", "Gửi email đặt lại mật khẩu", ctx.clientIp(), null);
        }
        // Luôn trả cùng một câu để không lộ email nào đã đăng ký
        return Map.of("ok", true, "message", "Nếu email có trong hệ thống, bạn sẽ nhận được thư hướng dẫn trong vài phút. Nhớ xem cả mục Thư rác.");
    }

    static Object reset(Ctx ctx) {
        RESET_LIMIT.check("reset:" + ctx.clientIp(), "Bạn thử quá nhiều lần, vui lòng thử lại sau");
        String token = ctx.required("token", "mã đặt lại").trim();
        String pw = ctx.required("password", "mật khẩu mới");
        Map<String, Object> r = Database.queryOne("SELECT pr.id, pr.user_id, u.username, u.full_name FROM password_resets pr JOIN users u ON u.id = pr.user_id " +
                "WHERE pr.token_hash = ? AND pr.used_at IS NULL AND pr.expires_at > NOW() AND u.status = 'ACTIVE'", SessionService.sha256(token));
        if (r == null) throw ApiException.badRequest("Liên kết đặt lại mật khẩu không đúng hoặc đã hết hạn. Bạn yêu cầu lại nhé.");
        String err = PasswordHasher.validate(pw);
        if (err != null) throw ApiException.badRequest(err);
        if (pw.toLowerCase(Locale.ROOT).contains(String.valueOf(r.get("username")))) throw ApiException.badRequest("Mật khẩu không được chứa tên đăng nhập");
        long uid = ((Number) r.get("userId")).longValue();
        Database.tx(() -> {
            // Bấm được liên kết trong hộp thư = sở hữu email: coi như đã xác thực email
            Database.update("UPDATE users SET password_hash = ?, must_change_pw = FALSE, password_random = FALSE, password_changed_at = NOW(), failed_login_attempts = 0, locked_until = NULL, " +
                            "email_verified_at = COALESCE(email_verified_at, NOW()) WHERE id = ?",
                    PasswordHasher.hash(pw), uid);
            Database.update("UPDATE password_resets SET used_at = NOW() WHERE user_id = ? AND used_at IS NULL", uid);
            return null;
        });
        SessionService.removeAllForUser(uid, null);
        AuditService.security(uid, (String) r.get("fullName"), "PASSWORD_CHANGE", "Đặt lại mật khẩu qua email", ctx.clientIp(), null);
        return Map.of("ok", true, "message", "Đã đặt mật khẩu mới. Bạn đăng nhập lại nhé.");
    }

    /** Kiểm tra mã Google (ID token) với Google, trả nội dung đã xác minh. */
    static JsonNode verifyGoogle(Ctx ctx) {
        GOOGLE_LIMIT.check("google:" + ctx.clientIp(), "Bạn thử quá nhiều lần, vui lòng thử lại sau");
        String clientId = googleClientId();
        if (clientId == null) throw new ApiException(503, "Đăng nhập Google chưa được bật");
        String cred = ctx.required("credential", "mã Google");
        JsonNode t;
        try {
            HttpResponse<String> res = HTTP.send(HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/tokeninfo?id_token=" + URLEncoder.encode(cred, StandardCharsets.UTF_8)))
                    .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) throw new ApiException(401, "Phiên Google không hợp lệ, bạn thử lại nhé");
            t = Json.parse(res.body());
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(502, "Không kiểm tra được với Google, thử lại sau");
        }
        String iss = t.path("iss").asText("");
        if (!clientId.equals(t.path("aud").asText()) || !(iss.equals("accounts.google.com") || iss.equals("https://accounts.google.com"))
                || !"true".equals(t.path("email_verified").asText()) || t.path("exp").asLong(0) * 1000 < System.currentTimeMillis())
            throw new ApiException(401, "Phiên Google không hợp lệ");
        return t;
    }

    static String googlePicture(JsonNode t) {
        String p = t.path("picture").asText("");
        return p.matches("^https://lh\\d\\.googleusercontent\\.com/\\S{1,900}$") ? p : null;
    }

    static Object google(Ctx ctx) {
        JsonNode t = verifyGoogle(ctx);
        String sub = t.path("sub").asText();
        String email = t.path("email").asText("").toLowerCase(Locale.ROOT);
        String name = t.path("name").asText(email);
        Map<String, Object> u = Database.queryOne("SELECT id, status, role, full_name FROM users WHERE google_sub = ?", sub);
        boolean isNew = false;
        if (u == null) {
            u = Database.queryOne("SELECT id, status, role, full_name FROM users WHERE email = ? AND google_sub IS NULL", email);
            // Google đã xác minh email này: gắn Google vào tài khoản có cùng email và coi email là đã xác thực
            if (u != null) Database.update("UPDATE users SET google_sub = ?, email_verified_at = COALESCE(email_verified_at, NOW()) WHERE id = ?", sub, u.get("id"));
            else if (Database.count("SELECT COUNT(*) FROM users WHERE email = ?", email) > 0)
                throw ApiException.conflict("Email " + email + " đã thuộc một tài khoản gắn với Google khác. Đăng nhập bằng mật khẩu rồi gắn lại Google ở trang Tài khoản.");
        }
        long id;
        if (u == null) {
            SettingsService.checkMaintenance(ctx);
            if (!SettingsService.flag("registration_open", true)) throw new ApiException(403, "Cổng đăng ký thành viên mới đang tạm đóng");
            String base = email.replaceAll("@.*$", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.]", "");
            if (base.length() < 4) base = (base + "user").substring(0, 4);
            if (base.length() > 24) base = base.substring(0, 24);
            String username = base;
            for (int i = 2; Database.count("SELECT COUNT(*) FROM users WHERE username = ?", username) > 0; i++) username = base + i;
            id = Database.insert("INSERT INTO users(full_name, username, email, password_hash, role, status, google_sub, password_changed_at, email_verified_at, password_random, avatar_url) " +
                            "VALUES (?,?,?,?, 'MEMBER', 'ACTIVE', ?, NOW(), NOW(), TRUE, ?)",
                    name.length() > 120 ? name.substring(0, 120) : name, username, email, PasswordHasher.hash(PasswordHasher.temporaryPassword() + "x9"), sub, googlePicture(t));
            isNew = true;
            AuditService.security(id, name, "USER_REGISTER", "Đăng ký bằng Google @" + username, ctx.clientIp(), null);
        } else {
            id = ((Number) u.get("id")).longValue();
            if ("LOCKED".equals(u.get("status"))) throw new ApiException(403, "Tài khoản đã bị khóa, vui lòng liên hệ ban điều phối");
            if (SettingsService.flag("maintenance_mode", false) && "MEMBER".equals(u.get("role"))) throw new ApiException(503, "Hệ thống đang bảo trì, vui lòng quay lại sau");
        }
        Database.update("UPDATE users SET last_login_at = NOW(), avatar_url = COALESCE(avatar_url, ?) WHERE id = ?", googlePicture(t), id);
        AuditService.security(id, name, "LOGIN_GOOGLE", "Đăng nhập bằng Google", ctx.clientIp(), null);
        Object res = TwoFactorController.loginOrChallenge(id, ctx);
        if (res instanceof Map<?, ?> m) {
            Map<String, Object> out = new java.util.LinkedHashMap<>();
            m.forEach((k, v) -> out.put(String.valueOf(k), v));
            out.put("isNew", isNew);
            out.put("needsProfile", Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND (school IS NULL OR school = '')", id) > 0);
            return out;
        }
        return res;
    }

    /** Gắn tài khoản Google vào tài khoản đang đăng nhập (để lần sau đăng nhập bằng một chạm). */
    static Object googleLink(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        JsonNode t = verifyGoogle(ctx);
        String sub = t.path("sub").asText();
        String email = t.path("email").asText("").toLowerCase(Locale.ROOT);
        Map<String, Object> other = Database.queryOne("SELECT id, username FROM users WHERE google_sub = ?", sub);
        if (other != null && ((Number) other.get("id")).longValue() != u.id())
            throw ApiException.conflict("Tài khoản Google này đã gắn với tài khoản @" + other.get("username") + ". Gỡ ở tài khoản đó trước.");
        Database.update("UPDATE users SET google_sub = ?, avatar_url = COALESCE(avatar_url, ?), " +
                "email_verified_at = CASE WHEN lower(email) = ? THEN COALESCE(email_verified_at, NOW()) ELSE email_verified_at END WHERE id = ?", sub, googlePicture(t), email, u.id());
        AuditService.security(u.id(), u.fullName(), "GOOGLE_LINK", "Gắn tài khoản Google " + EmailVerifyService.mask(email), ctx.clientIp(), null);
        return Map.of("ok", true, "message", "Đã gắn Google (" + EmailVerifyService.mask(email) + "). Lần sau bấm \"Đăng nhập với Google\" là vào được.");
    }

    static Object googleUnlink(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        if (Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND password_random", u.id()) > 0)
            throw ApiException.badRequest("Tài khoản của bạn tạo bằng Google và chưa có mật khẩu. Hãy đặt mật khẩu (Đổi mật khẩu) trước khi gỡ Google, kẻo không đăng nhập lại được.");
        Database.update("UPDATE users SET google_sub = NULL WHERE id = ?", u.id());
        AuditService.security(u.id(), u.fullName(), "GOOGLE_UNLINK", "Gỡ tài khoản Google", ctx.clientIp(), null);
        return Map.of("ok", true, "message", "Đã gỡ Google khỏi tài khoản.");
    }
}
