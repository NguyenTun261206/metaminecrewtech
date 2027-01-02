package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Json;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * AI chạy ngay trên máy chủ bằng Ollama (v17): trò chuyện (kể cả trả lời dần từng chữ), vector nghĩa (embedding),
 * quản lý model (tải / xóa / đang nạp), giữ model luôn nạp sẵn để trả lời nhanh. Chỉ nói chuyện với địa chỉ nội bộ đã cấu hình.
 */
public final class OllamaService {
    private OllamaService() {}

    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).version(HttpClient.Version.HTTP_1_1).build();
    static volatile long healthAt = 0;
    static volatile boolean healthy = false;
    public static volatile String version = null;
    static volatile List<Map<String, Object>> modelsCache = List.of();
    public static final Map<String, Map<String, Object>> PULLS = new ConcurrentHashMap<>();

    public static String baseUrl() {
        String u = java.util.Objects.toString(AppConfig.env("OLLAMA_URL"), "");
        if (u.isBlank()) u = SettingsService.text("ollama_url", "http://127.0.0.1:11434");
        return u.replaceAll("/+$", "").replaceAll("/v1$", "");
    }

    /** Bật khi Admin không tắt và Ollama đang phản hồi. */
    public static boolean enabled() { return SettingsService.flag("ollama_enabled", true) && healthy(); }

    public static boolean healthy() {
        if (System.currentTimeMillis() - healthAt < 20_000) return healthy;
        refresh();
        return healthy;
    }

    public static synchronized void refresh() {
        try {
            HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl() + "/api/tags")).timeout(Duration.ofSeconds(4)).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode());
            List<Map<String, Object>> ms = new ArrayList<>();
            for (JsonNode m : Json.parse(r.body()).path("models")) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("name", m.path("name").asText());
                x.put("size", m.path("size").asLong());
                x.put("family", m.path("details").path("family").asText(""));
                x.put("params", m.path("details").path("parameter_size").asText(""));
                x.put("quant", m.path("details").path("quantization_level").asText(""));
                x.put("embedding", isEmbed(m.path("name").asText()));
                ms.add(x);
            }
            modelsCache = ms;
            healthy = true;
            if (version == null) {
                try { version = Json.parse(HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl() + "/api/version")).timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString()).body()).path("version").asText(null); } catch (Exception ignored) { }
            }
        } catch (Exception e) {
            healthy = false;
            modelsCache = List.of();
        }
        healthAt = System.currentTimeMillis();
    }

    static boolean isEmbed(String name) {
        String n = name.toLowerCase();
        return n.contains("embed") || n.startsWith("bge") || n.contains("e5") || n.contains("minilm") || n.contains("gte");
    }

    public static List<Map<String, Object>> models() { healthy(); return modelsCache; }

    static boolean has(String model) {
        if (model == null || model.isBlank()) return false;
        String m = model.contains(":") ? model : model + ":latest";
        for (var x : models()) { String n = String.valueOf(x.get("name")); if (n.equals(model) || n.equals(m)) return true; }
        return false;
    }

    /** Model cho một nhóm việc: chat (trợ lý), heavy (việc dài), light (việc ngắn), embed. Không có thì lấy model trò chuyện đầu tiên đã tải. */
    public static String modelFor(String group) {
        String want = switch (group) {
            case "light" -> SettingsService.text("ollama_model_light", "qwen2.5:1.5b");
            case "heavy" -> SettingsService.text("ollama_model_heavy", SettingsService.text("ollama_model_chat", "qwen2.5:3b"));
            case "embed" -> SettingsService.text("ollama_model_embed", "bge-m3");
            default -> SettingsService.text("ollama_model_chat", "qwen2.5:3b");
        };
        if (has(want)) return want.contains(":") || has(want + ":latest") ? want : want;
        if ("embed".equals(group)) { for (var x : models()) if (Boolean.TRUE.equals(x.get("embedding"))) return (String) x.get("name"); return null; }
        // nhóm nhẹ thiếu model riêng: dùng model trò chuyện; ngược lại dùng model nhẹ; cuối cùng model bất kỳ
        String alt = "light".equals(group) ? SettingsService.text("ollama_model_chat", "qwen2.5:3b") : SettingsService.text("ollama_model_light", "qwen2.5:1.5b");
        if (has(alt)) return alt;
        for (var x : models()) if (!Boolean.TRUE.equals(x.get("embedding"))) return (String) x.get("name");
        return null;
    }

    static int numCtx() { return Math.max(2048, Math.min(32768, SettingsService.integer("ollama_num_ctx", 8192))); }
    static String keepAlive() { return SettingsService.text("ollama_keep_alive", "30m"); }

    static ObjectNode chatBody(String model, String system, List<String[]> history, String user, double temperature, int maxTokens, boolean json, boolean stream) {
        ObjectNode b = Json.obj();
        b.put("model", model);
        b.put("stream", stream);
        b.put("keep_alive", keepAlive());
        if (json) b.put("format", "json");
        ObjectNode o = b.putObject("options");
        o.put("temperature", temperature);
        o.put("num_ctx", numCtx());
        if (maxTokens > 0) o.put("num_predict", maxTokens);
        ArrayNode msgs = b.putArray("messages");
        msgs.addObject().put("role", "system").put("content", system);
        if (history != null) for (String[] t : history) msgs.addObject().put("role", "assistant".equals(t[0]) ? "assistant" : "user").put("content", t[1]);
        msgs.addObject().put("role", "user").put("content", user);
        return b;
    }

    public record Stats(long firstTokenMs, double tokensPerSec, int evalCount) {}
    public static final ThreadLocal<Stats> LAST = new ThreadLocal<>();

    /** Trò chuyện không trả dần. */
    public static String chat(String model, String system, List<String[]> history, String user, double temperature, int maxTokens, boolean json) throws Exception {
        long start = System.currentTimeMillis();
        HttpRequest r = HttpRequest.newBuilder(URI.create(baseUrl() + "/api/chat")).timeout(Duration.ofSeconds(SettingsService.integer("ollama_timeout_s", 180)))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(chatBody(model, system, history, user, temperature, maxTokens, json, false).toString(), StandardCharsets.UTF_8)).build();
        HttpResponse<String> res = HTTP.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() >= 300) throw new IllegalStateException("Ollama " + res.statusCode() + ": " + PlannerService.cut(res.body(), 200));
        JsonNode j = Json.parse(res.body());
        String text = j.path("message").path("content").asText("");
        record(j, start, System.currentTimeMillis());
        if (text.isBlank()) throw new IllegalStateException("Ollama trả lời rỗng");
        return text;
    }

    static void record(JsonNode j, long start, long firstAt) {
        int n = j.path("eval_count").asInt(0);
        long evalNs = j.path("eval_duration").asLong(0);
        LAST.set(new Stats(firstAt - start, evalNs > 0 ? n / (evalNs / 1e9) : 0, n));
    }

    /** Trò chuyện trả dần: gọi onDelta với từng mẩu chữ, trả về toàn bộ câu trả lời. */
    public static String stream(String model, String system, List<String[]> history, String user, double temperature, int maxTokens, Consumer<String> onDelta) throws Exception {
        long start = System.currentTimeMillis();
        HttpRequest r = HttpRequest.newBuilder(URI.create(baseUrl() + "/api/chat")).timeout(Duration.ofSeconds(SettingsService.integer("ollama_timeout_s", 180)))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(chatBody(model, system, history, user, temperature, maxTokens, false, true).toString(), StandardCharsets.UTF_8)).build();
        HttpResponse<InputStream> res = HTTP.send(r, HttpResponse.BodyHandlers.ofInputStream());
        if (res.statusCode() >= 300) { try (InputStream in = res.body()) { throw new IllegalStateException("Ollama " + res.statusCode() + ": " + PlannerService.cut(new String(in.readAllBytes(), StandardCharsets.UTF_8), 200)); } }
        StringBuilder all = new StringBuilder();
        long first = 0;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(res.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isBlank()) continue;
                JsonNode j = Json.parse(line);
                if (j.has("error")) throw new IllegalStateException("Ollama: " + j.path("error").asText());
                String d = j.path("message").path("content").asText("");
                if (!d.isEmpty()) { if (first == 0) first = System.currentTimeMillis(); all.append(d); onDelta.accept(d); }
                if (j.path("done").asBoolean(false)) { record(j, start, first == 0 ? System.currentTimeMillis() : first); break; }
            }
        }
        if (all.length() == 0) throw new IllegalStateException("Ollama trả lời rỗng");
        return all.toString();
    }

    /** Vector nghĩa cho nhiều đoạn chữ (model embed). null khi chưa có model embed. */
    public static float[][] embed(List<String> texts) throws Exception {
        String model = modelFor("embed");
        if (model == null || texts.isEmpty()) return null;
        ObjectNode b = Json.obj();
        b.put("model", model);
        b.put("keep_alive", keepAlive());
        ArrayNode in = b.putArray("input");
        for (String t : texts) in.add(t.length() > 2000 ? t.substring(0, 2000) : t);
        HttpResponse<String> res = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl() + "/api/embed")).timeout(Duration.ofSeconds(120)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(b.toString(), StandardCharsets.UTF_8)).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() >= 300) throw new IllegalStateException("Ollama embed " + res.statusCode());
        JsonNode e = Json.parse(res.body()).path("embeddings");
        float[][] out = new float[e.size()][];
        for (int i = 0; i < e.size(); i++) {
            JsonNode v = e.get(i);
            float[] f = new float[v.size()];
            double norm = 0;
            for (int k = 0; k < f.length; k++) { f[k] = (float) v.get(k).asDouble(); norm += f[k] * f[k]; }
            norm = Math.sqrt(norm);
            if (norm > 0) for (int k = 0; k < f.length; k++) f[k] /= norm;
            out[i] = f;
        }
        return out;
    }

    public static List<Map<String, Object>> running() {
        List<Map<String, Object>> out = new ArrayList<>();
        try {
            for (JsonNode m : Json.parse(HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl() + "/api/ps")).timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString()).body()).path("models"))
                out.add(Map.of("name", m.path("name").asText(), "sizeVram", m.path("size_vram").asLong(), "size", m.path("size").asLong(), "expiresAt", m.path("expires_at").asText("")));
        } catch (Exception ignored) { }
        return out;
    }

    static final java.util.regex.Pattern MODEL_NAME = java.util.regex.Pattern.compile("^[a-z0-9][a-z0-9._-]{0,60}(:[a-z0-9._-]{1,40})?$");

    /** Tải model (chạy nền, theo dõi tiến độ trong PULLS). */
    public static void pull(String model) {
        if (model == null || !MODEL_NAME.matcher(model).matches()) throw ApiException.badRequest("Tên model không hợp lệ (ví dụ qwen2.5:3b)");
        if (!healthy()) throw new ApiException(503, "Ollama chưa chạy trên máy chủ");
        Map<String, Object> st = PULLS.get(model);
        if (st != null && "PULLING".equals(st.get("status"))) return;
        Map<String, Object> s = new ConcurrentHashMap<>(Map.of("status", "PULLING", "percent", 0, "message", "Bắt đầu tải"));
        PULLS.put(model, s);
        Thread.ofVirtual().start(() -> {
            try {
                ObjectNode b = Json.obj(); b.put("model", model); b.put("stream", true);
                HttpResponse<InputStream> res = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl() + "/api/pull")).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(b.toString())).build(), HttpResponse.BodyHandlers.ofInputStream());
                try (BufferedReader br = new BufferedReader(new InputStreamReader(res.body(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (line.isBlank()) continue;
                        JsonNode j = Json.parse(line);
                        if (j.has("error")) { s.put("status", "ERROR"); s.put("message", j.path("error").asText()); return; }
                        s.put("message", j.path("status").asText(""));
                        long tot = j.path("total").asLong(0), done = j.path("completed").asLong(0);
                        if (tot > 0) s.put("percent", (int) (done * 100 / tot));
                        if ("success".equals(j.path("status").asText())) { s.put("status", "DONE"); s.put("percent", 100); }
                    }
                }
                if (!"DONE".equals(s.get("status"))) { s.put("status", "ERROR"); s.put("message", "Tải dừng giữa chừng"); }
            } catch (Exception e) { s.put("status", "ERROR"); s.put("message", String.valueOf(e.getMessage())); }
            finally { healthAt = 0; }
        });
    }

    public static void delete(String model) throws Exception {
        if (model == null || !MODEL_NAME.matcher(model).matches()) throw ApiException.badRequest("Tên model không hợp lệ");
        ObjectNode b = Json.obj(); b.put("model", model);
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl() + "/api/delete")).header("Content-Type", "application/json")
                .method("DELETE", HttpRequest.BodyPublishers.ofString(b.toString())).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() >= 300) throw ApiException.badRequest("Không xóa được model: " + PlannerService.cut(r.body(), 160));
        healthAt = 0;
    }

    /** Nạp sẵn model vào bộ nhớ (khởi động và mỗi 20 phút) để câu hỏi đầu tiên không phải chờ nạp. */
    public static void warmup() {
        if (!SettingsService.flag("ollama_enabled", true)) return;
        refresh();
        if (!healthy) return;
        for (String g : List.of("chat", "light")) {
            String m = modelFor(g);
            if (m == null) continue;
            try {
                ObjectNode b = Json.obj(); b.put("model", m); b.put("keep_alive", keepAlive()); b.put("prompt", ""); b.put("stream", false);
                HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl() + "/api/generate")).timeout(Duration.ofSeconds(120)).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(b.toString())).build(), HttpResponse.BodyHandlers.discarding());
            } catch (Exception ignored) { }
        }
    }

    /** RAM máy chủ (MB) để gợi ý model. */
    public static long ramMb() {
        try {
            var os = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            return os.getTotalMemorySize() / 1024 / 1024;
        } catch (Throwable t) { return 0; }
    }

    public static List<Map<String, Object>> recommended() {
        long ram = ramMb();
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(Map.of("name", "qwen2.5:1.5b", "use", "Việc nhẹ (kiểm duyệt, gắn thẻ, tóm tắt) – nhanh nhất", "sizeGb", 1.0, "fits", ram == 0 || ram >= 3000));
        out.add(Map.of("name", "qwen2.5:3b", "use", "Trò chuyện, lập kế hoạch – tiếng Việt tốt, vẫn nhanh", "sizeGb", 1.9, "fits", ram == 0 || ram >= 4000));
        out.add(Map.of("name", "qwen2.5:7b", "use", "Chất lượng cao hơn nhưng chậm trên máy không có GPU", "sizeGb", 4.7, "fits", ram == 0 || ram >= 8000));
        out.add(Map.of("name", "bge-m3", "use", "Hiểu nghĩa câu hỏi (tìm kiếm theo nghĩa), đa ngôn ngữ", "sizeGb", 1.2, "fits", ram == 0 || ram >= 4000));
        return out;
    }
}
