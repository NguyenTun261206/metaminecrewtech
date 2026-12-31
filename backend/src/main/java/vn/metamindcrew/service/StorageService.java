package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.http.Json;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;

/**
 * Lưu ảnh và tệp tài liệu ra ngoài database (Cloudinary, gói miễn phí ~25GB) để Neon không bị đầy.
 * Bật bằng biến môi trường CLOUDINARY_URL=cloudinary://API_KEY:API_SECRET@CLOUD_NAME.
 * Không đặt biến này thì vẫn lưu trong database như cũ.
 */
public final class StorageService {
    private StorageService() {}
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    record Conf(String key, String secret, String cloud, String base) {}

    static Conf conf() {
        String u = vn.metamindcrew.config.AppConfig.env("CLOUDINARY_URL");
        if (u == null || u.isBlank()) return null;
        try {
            URI x = URI.create(u.trim());
            String[] kv = x.getUserInfo().split(":", 2);
            String base = Optional.ofNullable(vn.metamindcrew.config.AppConfig.env("CLOUDINARY_API_BASE")).filter(s -> !s.isBlank()).orElse("https://api.cloudinary.com");
            return new Conf(kv[0], kv[1], x.getHost(), base.replaceAll("/$", ""));
        } catch (Exception e) {
            System.err.println("[STORAGE] CLOUDINARY_URL không hợp lệ, dùng database");
            return null;
        }
    }

    public static boolean enabled() { return conf() != null; }

    static String sha1(String s) throws Exception {
        byte[] h = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder b = new StringBuilder();
        for (byte x : h) b.append(String.format("%02x", x));
        return b.toString();
    }

    /**
     * Tải lên, trả về đường dẫn https cố định; lỗi thì trả null (nơi gọi sẽ lưu vào database thay thế).
     * kind: "image" cho ảnh, "raw" cho tài liệu (PDF, Word…).
     */
    public static String upload(byte[] data, String mime, String kind, String fileName) {
        Conf c = conf();
        if (c == null) return null;
        try {
            long ts = System.currentTimeMillis() / 1000;
            String folder = "metamindcrew/" + ("raw".equals(kind) ? "tai-lieu" : "anh");
            Map<String, String> sign = new TreeMap<>();
            sign.put("folder", folder);
            sign.put("timestamp", String.valueOf(ts));
            if ("raw".equals(kind) && fileName != null) {
                String pid = fileName.replaceAll("[^A-Za-z0-9._-]", "_");
                sign.put("public_id", UUID.randomUUID().toString().substring(0, 8) + "_" + (pid.length() > 80 ? pid.substring(pid.length() - 80) : pid));
            }
            StringBuilder toSign = new StringBuilder();
            for (var e : sign.entrySet()) { if (toSign.length() > 0) toSign.append('&'); toSign.append(e.getKey()).append('=').append(e.getValue()); }
            String signature = sha1(toSign + c.secret());
            StringBuilder form = new StringBuilder();
            Map<String, String> fields = new LinkedHashMap<>(sign);
            fields.put("api_key", c.key());
            fields.put("signature", signature);
            fields.put("file", "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(data));
            for (var e : fields.entrySet()) {
                if (form.length() > 0) form.append('&');
                form.append(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)).append('=').append(URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
            }
            HttpRequest req = HttpRequest.newBuilder(URI.create(c.base() + "/v1_1/" + c.cloud() + "/" + kind + "/upload"))
                    .timeout(Duration.ofSeconds(60)).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form.toString())).build();
            HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                System.err.println("[STORAGE] Cloudinary " + res.statusCode() + ": " + res.body().substring(0, Math.min(200, res.body().length())));
                return null;
            }
            JsonNode j = Json.parse(res.body());
            String url = j.path("secure_url").asText("");
            return url.startsWith("https://") || url.startsWith("http://127.0.0.1") ? url : null;
        } catch (Exception e) {
            System.err.println("[STORAGE] " + e.getMessage());
            return null;
        }
    }
}
