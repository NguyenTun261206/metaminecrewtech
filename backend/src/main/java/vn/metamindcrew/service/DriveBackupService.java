package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.metamindcrew.config.AppConfig;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

/**
 * Tải bản sao lưu lên Google Drive (v14). Hai cách, chọn theo biến môi trường:
 *  1) Tài khoản Gmail cá nhân: GOOGLE_DRIVE_CLIENT_ID + GOOGLE_DRIVE_CLIENT_SECRET + GOOGLE_DRIVE_REFRESH_TOKEN (khuyên dùng).
 *  2) Service account (hợp với Shared Drive của Google Workspace): GOOGLE_DRIVE_SA_JSON (nội dung tệp JSON, hoặc bản base64).
 * Cả hai cần GOOGLE_DRIVE_FOLDER_ID (thư mục đích). Chỉ xin quyền drive.file: ứng dụng chỉ thấy tệp do chính nó tạo.
 * Giữ 8 bản mới nhất trong thư mục, bản cũ hơn tự xóa.
 */
public final class DriveBackupService {
    private DriveBackupService() {}

    static final ObjectMapper M = new ObjectMapper();
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    static final String SCOPE = "https://www.googleapis.com/auth/drive.file";

    static String env(String k) { String v = AppConfig.env(k); return v == null || v.isBlank() ? null : v.trim(); }
    static String api() { String b = env("GOOGLE_DRIVE_API_BASE"); return b == null ? "https://www.googleapis.com" : b.replaceAll("/+$", ""); }

    public static String mode() {
        if (env("GOOGLE_DRIVE_FOLDER_ID") == null) return null;
        if (env("GOOGLE_DRIVE_REFRESH_TOKEN") != null && env("GOOGLE_DRIVE_CLIENT_ID") != null && env("GOOGLE_DRIVE_CLIENT_SECRET") != null) return "OAUTH";
        if (env("GOOGLE_DRIVE_SA_JSON") != null) return "SERVICE_ACCOUNT";
        return null;
    }
    public static boolean enabled() { return mode() != null; }

    static String form(Map<String, String> m) {
        StringBuilder sb = new StringBuilder();
        m.forEach((k, v) -> sb.append(sb.length() == 0 ? "" : "&").append(k).append('=').append(URLEncoder.encode(v, StandardCharsets.UTF_8)));
        return sb.toString();
    }

    static String token() throws Exception {
        String tokenUrl;
        String body;
        if ("OAUTH".equals(mode())) {
            tokenUrl = env("GOOGLE_DRIVE_TOKEN_URL") != null ? env("GOOGLE_DRIVE_TOKEN_URL") : "https://oauth2.googleapis.com/token";
            body = form(Map.of("grant_type", "refresh_token", "refresh_token", env("GOOGLE_DRIVE_REFRESH_TOKEN"),
                    "client_id", env("GOOGLE_DRIVE_CLIENT_ID"), "client_secret", env("GOOGLE_DRIVE_CLIENT_SECRET")));
        } else {
            String raw = env("GOOGLE_DRIVE_SA_JSON");
            if (!raw.startsWith("{")) raw = new String(Base64.getDecoder().decode(raw), StandardCharsets.UTF_8);
            JsonNode sa = M.readTree(raw);
            tokenUrl = env("GOOGLE_DRIVE_TOKEN_URL") != null ? env("GOOGLE_DRIVE_TOKEN_URL") : sa.path("token_uri").asText("https://oauth2.googleapis.com/token");
            long now = System.currentTimeMillis() / 1000;
            String header = b64(M.writeValueAsBytes(Map.of("alg", "RS256", "typ", "JWT")));
            String claims = b64(M.writeValueAsBytes(Map.of("iss", sa.path("client_email").asText(), "scope", SCOPE, "aud", tokenUrl, "iat", now, "exp", now + 3600)));
            String pem = sa.path("private_key").asText().replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initSign(key);
            s.update((header + "." + claims).getBytes(StandardCharsets.US_ASCII));
            String jwt = header + "." + claims + "." + b64(s.sign());
            body = form(Map.of("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion", jwt));
        }
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(tokenUrl)).timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IllegalStateException("Google từ chối cấp quyền (" + r.statusCode() + "): " + shorten(r.body()));
        return M.readTree(r.body()).path("access_token").asText();
    }

    static String b64(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
    static String shorten(String s) { return s == null ? "" : s.replaceAll("\\s+", " ").substring(0, Math.min(200, s.length())); }

    /** Tải lên; trả null nếu thành công, hoặc lời báo lỗi. */
    public static String upload(String name, byte[] data) {
        if (!enabled()) return "Chưa cấu hình Google Drive";
        try {
            String tok = token();
            String boundary = "mmc" + System.nanoTime();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            String meta = M.writeValueAsString(Map.of("name", name, "parents", java.util.List.of(env("GOOGLE_DRIVE_FOLDER_ID")), "description", "Bản sao lưu tự động Meta-mind-crew"));
            b.write(("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" + meta + "\r\n--" + boundary + "\r\nContent-Type: application/gzip\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            b.write(data);
            b.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(api() + "/upload/drive/v3/files?uploadType=multipart&supportsAllDrives=true&fields=id,name"))
                    .timeout(Duration.ofMinutes(3)).header("Authorization", "Bearer " + tok).header("Content-Type", "multipart/related; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(b.toByteArray())).build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2) {
                String msg = shorten(r.body());
                if (msg.contains("storageQuotaExceeded") || msg.contains("do not have storage quota"))
                    return "Service account không có dung lượng Drive riêng: dùng cách Gmail cá nhân (refresh token) hoặc Shared Drive.";
                return "Drive báo lỗi " + r.statusCode() + ": " + msg;
            }
            cleanup(tok);
            return null;
        } catch (Exception e) {
            return "Không tải lên Drive được: " + e.getMessage();
        }
    }

    /** Giữ 8 bản sao lưu mới nhất do web tạo trong thư mục. */
    static void cleanup(String tok) {
        try {
            String q = URLEncoder.encode("'" + env("GOOGLE_DRIVE_FOLDER_ID") + "' in parents and name contains 'meta-mind-crew' and trashed = false", StandardCharsets.UTF_8);
            HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(api() + "/drive/v3/files?q=" + q + "&orderBy=createdTime%20desc&pageSize=50&fields=files(id,name)&supportsAllDrives=true&includeItemsFromAllDrives=true"))
                    .timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + tok).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) return;
            int i = 0;
            for (JsonNode f : M.readTree(r.body()).path("files")) {
                if (i++ < 8) continue;
                HTTP.send(HttpRequest.newBuilder(URI.create(api() + "/drive/v3/files/" + f.path("id").asText() + "?supportsAllDrives=true"))
                        .timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + tok).DELETE().build(), HttpResponse.BodyHandlers.discarding());
            }
        } catch (Exception ignored) { }
    }
}
