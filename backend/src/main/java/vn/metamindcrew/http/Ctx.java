package vn.metamindcrew.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import vn.metamindcrew.security.AuthUser;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

/** Ngữ cảnh của một request: tham số, body JSON, người dùng đăng nhập. */
public class Ctx {
    public final HttpExchange ex;
    public final String method;
    public final String path;
    public final Map<String, String> pathParams = new HashMap<>();
    public final Map<String, String> query;
    private JsonNode body;
    public AuthUser user;
    /** Token phiên (Bearer) của request, dùng khi đăng xuất / đổi mật khẩu. */
    public String token;
    public int status = 200;
    public final Map<String, String> responseHeaders = new LinkedHashMap<>();

    private static final int MAX_BODY = 9 * 1024 * 1024; // 9MB (tệp nhập liệu 6MB sau khi mã hóa base64)

    public Ctx(HttpExchange ex) {
        this.ex = ex;
        this.method = ex.getRequestMethod().toUpperCase();
        this.path = ex.getRequestURI().getPath();
        this.query = parseQuery(ex.getRequestURI().getRawQuery());
    }

    public JsonNode body() {
        if (body == null) {
            try (InputStream in = ex.getRequestBody()) {
                byte[] bytes = in.readNBytes(MAX_BODY + 1);
                if (bytes.length > MAX_BODY) throw new ApiException(413, "Dữ liệu gửi lên quá lớn");
                body = Json.parse(new String(bytes, StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw ApiException.badRequest("Không đọc được dữ liệu gửi lên");
            }
        }
        return body;
    }

    // ---------- tiện ích đọc body ----------
    public String str(String field) {
        JsonNode n = body().get(field);
        if (n == null || n.isNull()) return null;
        String s = n.isTextual() ? n.asText() : n.toString();
        s = s.trim();
        return s.isEmpty() ? null : s;
    }

    public String required(String field, String label) {
        String v = str(field);
        if (v == null) throw ApiException.badRequest("Vui lòng nhập " + label);
        return v;
    }

    public String maxLen(String field, String label, int max) {
        String v = str(field);
        if (v != null && v.length() > max) throw ApiException.badRequest(label + " tối đa " + max + " ký tự");
        return v;
    }

    public Integer integer(String field) {
        JsonNode n = body().get(field);
        if (n == null || n.isNull() || n.asText().isBlank()) return null;
        if (n.isNumber()) return n.asInt();
        try { return Integer.parseInt(n.asText().trim()); }
        catch (NumberFormatException e) { throw ApiException.badRequest("Trường " + field + " phải là số"); }
    }

    public Boolean bool(String field) {
        JsonNode n = body().get(field);
        if (n == null || n.isNull()) return null;
        return n.asBoolean();
    }

    public LocalDate date(String field) {
        String s = str(field);
        if (s == null) return null;
        try {
            if (s.matches("\\d{1,2}/\\d{1,2}/\\d{4}")) {
                String[] p = s.split("/");
                return LocalDate.of(Integer.parseInt(p[2]), Integer.parseInt(p[1]), Integer.parseInt(p[0]));
            }
            return LocalDate.parse(s.substring(0, Math.min(10, s.length())));
        } catch (Exception e) {
            throw ApiException.badRequest("Ngày không hợp lệ: " + s);
        }
    }

    public long idParam() {
        try { return Long.parseLong(pathParams.get("id")); }
        catch (Exception e) { throw ApiException.badRequest("Mã không hợp lệ"); }
    }

    public String q(String name) {
        String v = query.get(name);
        return (v == null || v.isBlank()) ? null : v.trim();
    }

    public int qInt(String name, int def, int min, int max) {
        try {
            int v = Integer.parseInt(query.getOrDefault(name, String.valueOf(def)));
            return Math.max(min, Math.min(max, v));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public String header(String name) {
        return ex.getRequestHeaders().getFirst(name);
    }

    public String clientIp() {
        String fwd = header("X-Forwarded-For");
        if (fwd != null && !fwd.isBlank()) return fwd.split(",")[0].trim();
        return ex.getRemoteAddress() == null ? "unknown" : ex.getRemoteAddress().getAddress().getHostAddress();
    }

    public AuthUser requireUser() {
        if (user == null) throw ApiException.unauthorized();
        return user;
    }

    /** Kiểm tra nhóm quyền (security/Permissions). */
    public AuthUser requirePermission(String group) {
        AuthUser u = requireUser();
        if (!vn.metamindcrew.security.Permissions.has(u.role(), group)) throw ApiException.forbidden();
        return u;
    }

    public boolean can(String group) {
        return user != null && vn.metamindcrew.security.Permissions.has(user.role(), group);
    }

    public String userAgent() {
        String ua = header("User-Agent");
        return ua == null ? "" : ua;
    }

    public AuthUser requireRole(String... roles) {
        AuthUser u = requireUser();
        for (String r : roles) if (r.equals(u.role())) return u;
        throw ApiException.forbidden();
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null || raw.isEmpty()) return m;
        for (String part : raw.split("&")) {
            int i = part.indexOf('=');
            String k = i < 0 ? part : part.substring(0, i);
            String v = i < 0 ? "" : part.substring(i + 1);
            m.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
        }
        return m;
    }
}
