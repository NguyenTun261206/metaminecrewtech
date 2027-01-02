package vn.metamindcrew.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.security.SessionService;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.Executors;

/** Máy chủ HTTP dựa trên com.sun.net.httpserver (có sẵn trong JDK). */
public class HttpApp {
    private final Router router;
    private final AppConfig cfg;
    private final Path staticDir;

    private static final Map<String, String> MIME = Map.ofEntries(
            Map.entry("html", "text/html; charset=utf-8"),
            Map.entry("webmanifest", "application/manifest+json"),
            Map.entry("js", "application/javascript; charset=utf-8"),
            Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("json", "application/json; charset=utf-8"),
            Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"),
            Map.entry("svg", "image/svg+xml"), Map.entry("ico", "image/x-icon"), Map.entry("webp", "image/webp"));

    /** Trình xử lý trả về giá trị này khi đã tự ghi phản hồi (SSE). */
    public static final Object STREAMED = new Object();

    public HttpApp(Router router, AppConfig cfg) {
        this.router = router;
        this.cfg = cfg;
        String dir = cfg.staticDir;
        this.staticDir = (dir == null || dir.isBlank()) ? null : Path.of(dir).toAbsolutePath().normalize();
    }

    public void start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(cfg.bindHost, cfg.port), 0);
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        System.out.println("[MMC] Backend đang chạy tại cổng " + cfg.port
                + (staticDir != null ? " (phục vụ giao diện từ " + staticDir + ")" : ""));
    }

    private void handle(HttpExchange ex) {
        Ctx ctx = new Ctx(ex);
        try {
            applyCors(ex);
            if ("OPTIONS".equals(ctx.method)) {
                send(ex, 204, null, null);
                return;
            }
            if ("/api/live".equals(ctx.path) && "GET".equals(ctx.method)) {
                vn.metamindcrew.service.LiveBus.stream(ex, ctx.q("t"));
                return;
            }
            if (!ctx.path.startsWith("/api/") && !ctx.path.startsWith("/share/")) {
                serveStatic(ctx);
                return;
            }
            String auth = ctx.header("Authorization");
            if (auth != null && auth.startsWith("Bearer ")) {
                ctx.token = auth.substring(7).trim();
                ctx.user = SessionService.verify(ctx.token);
            }

            Router.Handler h = router.match(ctx);
            if (h == null) throw ApiException.notFound("đường dẫn API");
            boolean cacheable = PublicCache.cacheable(ctx);
            if (cacheable) {
                var hit = PublicCache.get(ctx);
                if (hit != null) {
                    ex.getResponseHeaders().set("X-Cache", "HIT");
                    ex.getResponseHeaders().set("Cache-Control", "public, max-age=30");
                    send(ex, 200, hit.type(), hit.body());
                    return;
                }
            }
            Object result = h.handle(ctx);
            if (result == STREAMED) return;             // trình xử lý đã tự ghi (trả lời dần – SSE)
            if (!"GET".equals(ctx.method) && ctx.status < 400) PublicCache.clear();
            if (result instanceof RawResponse raw) {
                raw.headers.forEach((k, v) -> ex.getResponseHeaders().set(k, v));
                if (cacheable && ctx.status == 200) PublicCache.put(ctx, raw.contentType, raw.body);
                send(ex, ctx.status, raw.contentType, raw.body);
            } else {
                ctx.responseHeaders.forEach((k, v) -> ex.getResponseHeaders().set(k, v));
                byte[] body = Json.write(result == null ? Map.of("ok", true) : result).getBytes(StandardCharsets.UTF_8);
                if (cacheable && ctx.status == 200) {
                    PublicCache.put(ctx, "application/json; charset=utf-8", body);
                    ex.getResponseHeaders().set("Cache-Control", "public, max-age=30");
                }
                send(ex, ctx.status, "application/json; charset=utf-8", body);
            }
        } catch (ApiException e) {
            sendError(ex, e.status, e.getMessage());
        } catch (Database.DbException e) {
            String st = e.sqlState == null ? "" : e.sqlState;
            if (e.isUniqueViolation()) {
                sendError(ex, 409, "Dữ liệu bị trùng (tên đăng nhập, email hoặc mã đã tồn tại)");
            } else if (st.equals("23503")) {             // khóa ngoại: thứ được nhắc tới không tồn tại / đang được dùng
                sendError(ex, st.equals("23503") && "DELETE".equals(ctx.method) ? 409 : 404,
                        "DELETE".equals(ctx.method) ? "Không xóa được vì dữ liệu này đang được nơi khác dùng" : "Dữ liệu liên quan không tồn tại hoặc đã bị xóa");
            } else if (st.equals("23502") || st.equals("23514") || st.startsWith("22")) {   // thiếu trường bắt buộc, vi phạm ràng buộc, sai định dạng/quá dài
                System.err.println("[DB] " + ctx.method + " " + ctx.path + ": " + e.getMessage());
                sendError(ex, 400, "Dữ liệu gửi lên không hợp lệ (thiếu thông tin, sai định dạng hoặc quá dài)");
            } else {
                System.err.println("[DB] " + ctx.method + " " + ctx.path + ": " + e.getMessage());
                sendError(ex, 500, "Lỗi cơ sở dữ liệu, vui lòng thử lại sau");
            }
        } catch (Exception e) {
            System.err.println("[ERR] " + ctx.method + " " + ctx.path + ": " + e);
            e.printStackTrace();
            sendError(ex, 500, "Lỗi máy chủ, vui lòng thử lại sau");
        } finally {
            ex.close();
        }
    }

    private void applyCors(HttpExchange ex) {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        var h = ex.getResponseHeaders();
        if (cfg.corsOrigins.contains("*")) {
            h.set("Access-Control-Allow-Origin", "*");
        } else if (origin != null && cfg.corsOrigins.contains(origin.toLowerCase())) {
            h.set("Access-Control-Allow-Origin", origin);
            h.set("Vary", "Origin");
        }
        h.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        h.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
        h.set("Access-Control-Max-Age", "86400");
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy", "strict-origin-when-cross-origin");
        h.set("X-Frame-Options", "DENY");                 // API không bao giờ cần hiện trong khung của trang khác
        String path = ex.getRequestURI().getPath();
        if (path.startsWith("/api/") && !path.startsWith("/api/public/") && !path.startsWith("/api/media/"))
            h.set("Cache-Control", "no-store");           // dữ liệu riêng tư (đã đăng nhập) không lưu trong bộ nhớ đệm trình duyệt/proxy
    }

    private void serveStatic(Ctx ctx) throws IOException {
        if (staticDir == null) {
            if ("/".equals(ctx.path)) {
                byte[] b = Json.write(Map.of("name", "Meta-mind-crew API", "status", "ok", "docs", "/api/health"))
                        .getBytes(StandardCharsets.UTF_8);
                send(ctx.ex, 200, "application/json; charset=utf-8", b);
                return;
            }
            throw ApiException.notFound("trang");
        }
        String p = ctx.path.endsWith("/") ? ctx.path + "index.html" : ctx.path;
        // Đường dẫn đẹp: /du-an/ten-du-an, /thanh-vien/ten-thanh-vien (giống cấu hình rewrite trên Render)
        if (p.matches("^/du-an/[A-Za-z0-9-]+/?$")) p = "/du-an-chi-tiet.html";
        else if (p.matches("^/thanh-vien/[A-Za-z0-9-]+/?$")) p = "/thanh-vien-chi-tiet.html";
        else if (p.matches("^/@[A-Za-z0-9._-]+/?$")) p = "/portfolio.html";
        Path file = staticDir.resolve(p.substring(1)).normalize();
        if (!file.startsWith(staticDir)) throw ApiException.forbidden();
        if (!Files.isRegularFile(file)) {
            Path html = Path.of(file + ".html");
            if (Files.isRegularFile(html)) file = html;
            else {
                // Trang không có: trả trang 404 có giao diện (tài nguyên /assets thì trả lỗi JSON như cũ)
                Path nf = staticDir.resolve("404.html");
                if (!p.startsWith("/assets/") && Files.isRegularFile(nf)) {
                    ctx.ex.getResponseHeaders().set("Cache-Control", "no-cache");
                    send(ctx.ex, 404, "text/html; charset=utf-8", Files.readAllBytes(nf));
                    return;
                }
                throw ApiException.notFound("trang");
            }
        }
        String name = file.getFileName().toString();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
        // Tài nguyên trong /assets lưu lâu (HTML gắn ?v=mã băm nên đổi file là lấy bản mới); trang HTML luôn hỏi lại
        String q = ctx.ex.getRequestURI().getRawQuery();
        ctx.ex.getResponseHeaders().set("Cache-Control", "html".equals(ext) || p.equals("/sw.js") ? "no-cache"
                : p.startsWith("/assets/") && q != null && q.startsWith("v=") ? "public, max-age=31536000, immutable" : "public, max-age=86400");
        byte[] body = Files.readAllBytes(file);
        if (p.equals("/assets/js/config.js")) {
            // Giao diện do chính backend phục vụ (Ubuntu + nginx, chạy thử trên máy): gọi API cùng tên miền, không sang Render
            body = ("window.MMC_API_BASE = '';\n" + new String(body, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
        }
        if ("html".equals(ext)) {
            ctx.ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            ctx.ex.getResponseHeaders().set("Referrer-Policy", "strict-origin-when-cross-origin");
            if (p.startsWith("/admin/")) { ctx.ex.getResponseHeaders().set("Cache-Control", "no-store"); ctx.ex.getResponseHeaders().set("X-Frame-Options", "DENY"); }
            else ctx.ex.getResponseHeaders().set("X-Frame-Options", "SAMEORIGIN");
        }
        send(ctx.ex, 200, MIME.getOrDefault(ext, "application/octet-stream"), body);
    }

    private static void sendError(HttpExchange ex, int status, String message) {
        try {
            byte[] b = Json.write(Map.of("error", message, "status", status)).getBytes(StandardCharsets.UTF_8);
            send(ex, status, "application/json; charset=utf-8", b);
        } catch (IOException ignored) {}
    }

    private static void send(HttpExchange ex, int status, String type, byte[] body) throws IOException {
        if (type != null) ex.getResponseHeaders().set("Content-Type", type);
        if (body == null || status == 204) {
            ex.sendResponseHeaders(status, -1);
            return;
        }
        // Nén gzip phản hồi văn bản lớn (JSON, HTML, CSS, JS, SVG): nhẹ hơn 4-8 lần trên mạng di động
        String ae = ex.getRequestHeaders().getFirst("Accept-Encoding");
        if (body.length > 1024 && ae != null && ae.contains("gzip") && compressible(type)
                && !ex.getResponseHeaders().containsKey("Content-Encoding")) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream(body.length / 4 + 64);
            try (java.util.zip.GZIPOutputStream gz = new java.util.zip.GZIPOutputStream(bos)) { gz.write(body); }
            byte[] z = bos.toByteArray();
            if (z.length < body.length) {
                ex.getResponseHeaders().set("Content-Encoding", "gzip");
                ex.getResponseHeaders().add("Vary", "Accept-Encoding");
                body = z;
            }
        }
        ex.sendResponseHeaders(status, body.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(body);
        }
    }

    static boolean compressible(String type) {
        if (type == null) return false;
        String t = type.toLowerCase(java.util.Locale.ROOT);
        return t.startsWith("text/") || t.contains("json") || t.contains("javascript") || t.contains("xml") || t.contains("svg");
    }

    /** Phản hồi không phải JSON (vd tải file sao lưu). */
    public static class RawResponse {
        public final String contentType;
        public final byte[] body;
        public final Map<String, String> headers;

        public RawResponse(String contentType, byte[] body, Map<String, String> headers) {
            this.contentType = contentType;
            this.body = body;
            this.headers = headers;
        }
    }
}
