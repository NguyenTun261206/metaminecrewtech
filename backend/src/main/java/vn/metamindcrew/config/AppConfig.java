package vn.metamindcrew.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/**
 * Đọc cấu hình từ biến môi trường (Render / file .env khi chạy local).
 */
public final class AppConfig {

    public final int port;
    public final String jdbcUrl;
    public final String dbUser;
    public final String dbPassword;
    /** Bí mật dùng băm người truy cập / chữ ký (APP_SECRET, tương thích tên cũ JWT_SECRET). */
    public final String jwtSecret;
    public final String encryptionSecret;
    public final List<String> corsOrigins;
    public final String aiApiUrl;
    public final String aiApiKey;
    public final String aiModel;
    public final String adminUsername;
    public final String adminEmail;
    public final String adminInitialPassword;
    public final boolean seedDemoData;
    public final String timezone;
    public final String staticDir;

    private AppConfig() {
        this.port = Integer.parseInt(env("PORT", "8080"));

        String dbUrl = env("DATABASE_URL", "postgresql://mmc:mmc@localhost:5432/mmc");
        String[] parsed = toJdbc(dbUrl);
        this.jdbcUrl = parsed[0];
        this.dbUser = parsed[1];
        this.dbPassword = parsed[2];

        String secret = env("APP_SECRET", env("JWT_SECRET", ""));
        if (secret.isBlank()) {
            byte[] b = new byte[48];
            new SecureRandom().nextBytes(b);
            secret = Base64.getEncoder().encodeToString(b);
            System.err.println("[CẢNH BÁO] Chưa đặt APP_SECRET — dùng khóa ngẫu nhiên: thống kê truy cập bị đếm lại và KHÓA API AI đã lưu sẽ không giải mã được sau khi khởi động lại.");
        }
        this.jwtSecret = secret;
        this.encryptionSecret = env("SECRET_ENCRYPTION_KEY", secret);

        this.corsOrigins = Arrays.stream(env("CORS_ORIGINS", "*").split(","))
                .map(s -> s.trim().replaceAll("/+$", "").toLowerCase()).filter(s -> !s.isEmpty()).toList();

        this.aiApiUrl = trimSlash(env("AI_API_URL", env("AI_BASE_URL", "https://generativelanguage.googleapis.com/v1beta/openai")));
        this.aiApiKey = env("AI_API_KEY", "");
        this.aiModel = env("AI_MODEL", "");

        this.adminUsername = env("ADMIN_USERNAME", "admin");
        this.adminEmail = env("ADMIN_EMAIL", "admin@metamindcrew.vn");
        this.adminInitialPassword = env("ADMIN_INITIAL_PASSWORD", "");
        this.seedDemoData = Boolean.parseBoolean(env("SEED_DEMO_DATA", "false"));
        this.timezone = env("APP_TIMEZONE", "Asia/Ho_Chi_Minh");
        this.staticDir = env("STATIC_DIR", "");
    }

    private static AppConfig INSTANCE;

    public static synchronized AppConfig get() {
        if (INSTANCE == null) INSTANCE = new AppConfig();
        return INSTANCE;
    }

    public boolean aiEnabled() {
        return aiApiKey != null && !aiApiKey.isBlank();
    }

    /** Biến đọc từ file .env (nếu có) — tiện khi chạy local trên Windows. */
    private static final java.util.Map<String, String> DOTENV = loadDotEnv();

    private static java.util.Map<String, String> loadDotEnv() {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (String name : new String[]{".env", "backend/.env"}) {
            java.nio.file.Path p = java.nio.file.Path.of(name);
            if (!java.nio.file.Files.isRegularFile(p)) continue;
            try {
                for (String line : java.nio.file.Files.readAllLines(p, StandardCharsets.UTF_8)) {
                    String l = line.trim();
                    if (l.isEmpty() || l.startsWith("#") || !l.contains("=")) continue;
                    int i = l.indexOf('=');
                    String v = l.substring(i + 1).trim();
                    if (v.length() >= 2 && (v.startsWith("\"") && v.endsWith("\"") || v.startsWith("'") && v.endsWith("'"))) {
                        v = v.substring(1, v.length() - 1);
                    }
                    m.putIfAbsent(l.substring(0, i).trim(), v);
                }
                System.out.println("[MMC] Đã đọc cấu hình từ " + p.toAbsolutePath());
            } catch (java.io.IOException ignored) {}
            break;
        }
        return m;
    }

    private static String env(String key, String def) {
        String v = System.getenv(key);
        if (v == null || v.isBlank()) v = DOTENV.get(key);
        if (v == null || v.isBlank()) v = System.getProperty(key);
        return (v == null || v.isBlank()) ? def : v.trim();
    }

    private static String trimSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    /**
     * Chuyển chuỗi kết nối kiểu Neon (postgresql://user:pass@host/db?sslmode=require)
     * thành JDBC URL + user + password. Nếu đã là jdbc:postgresql:// thì giữ nguyên.
     */
    static String[] toJdbc(String url) {
        if (url.startsWith("jdbc:")) {
            return new String[]{url, env("DB_USER", null), env("DB_PASSWORD", null)};
        }
        URI uri = URI.create(url.replaceFirst("^postgres(ql)?://", "http://"));
        String user = null, pass = null;
        if (uri.getRawUserInfo() != null) {
            String[] up = uri.getRawUserInfo().split(":", 2);
            user = URLDecoder.decode(up[0], StandardCharsets.UTF_8);
            if (up.length > 1) pass = URLDecoder.decode(up[1], StandardCharsets.UTF_8);
        }
        int port = uri.getPort() > 0 ? uri.getPort() : 5432;
        String query = uri.getRawQuery() == null ? "" : uri.getRawQuery();
        // channel_binding không được driver JDBC hỗ trợ theo cùng cú pháp → bỏ đi
        query = Arrays.stream(query.split("&"))
                .filter(p -> !p.isBlank() && !p.startsWith("channel_binding"))
                .reduce((a, b) -> a + "&" + b).orElse("");
        boolean local = "localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost());
        if (!query.contains("sslmode") && !local) {
            query = query.isEmpty() ? "sslmode=require" : query + "&sslmode=require";
        }
        String jdbc = "jdbc:postgresql://" + uri.getHost() + ":" + port + uri.getRawPath()
                + (query.isEmpty() ? "" : "?" + query);
        return new String[]{jdbc, user, pass};
    }
}
