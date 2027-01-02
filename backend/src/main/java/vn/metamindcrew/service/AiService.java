package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.security.AuthUser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.*;

/**
 * Gọi mô hình AI (như llmClient của HHT Tuyển sinh):
 *  - Thử lần lượt các khóa đang bật (theo ưu tiên) rồi khóa trong biến môi trường.
 *  - Lỗi 404 (sai tên mô hình) -> thử mô hình dự phòng với cùng khóa, không đánh dấu khóa lỗi.
 *  - Lỗi 401/403/429/5xx/hết thời gian -> ghi lỗi cho khóa đó rồi chuyển khóa kế tiếp.
 *  - Công tắc ai_enabled tắt hoặc không có khóa -> các chức năng dùng bộ quy tắc dự phòng.
 */
public final class AiService {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    private AiService() {}

    public record Result(String text, String provider, String model, long latencyMs) {}

    public static boolean available() {
        if (!SettingsService.flag("ai_enabled", true)) return false;
        return ollamaOn() || !AiKeyService.active().isEmpty();
    }

    // ---------------- v17: chia việc theo nhóm (chat / heavy / light), Ollama trước rồi mới tới khóa trên mạng ----------------
    public static final ThreadLocal<String> GROUP = new ThreadLocal<>();
    static final Set<String> LIGHT_TAGS = Set.of("MODERATION", "search", "idea", "cv", "application", "care", "buddy", "planner_next", "planner_cmd",
            "planner_template", "MATCH", "tags", "summary", "rewrite", "title", "TAG", "SUMMARY", "REWRITE", "morning_digest", "changelog");
    static final Set<String> CHAT_TAGS = Set.of("QA", "assistant", "telegram", "AUTO_ANSWER", "CHAT", "TELEGRAM");

    public static String groupOf(String tag) {
        if (tag == null) return "heavy";
        if (LIGHT_TAGS.contains(tag)) return "light";
        if (CHAT_TAGS.contains(tag)) return "chat";
        return "heavy";
    }

    static String route(String group) { return SettingsService.text("ai_route_" + (group == null ? "heavy" : group), "auto"); }

    public static boolean ollamaOn() {
        try { return SettingsService.flag("ollama_enabled", true) && OllamaService.healthy() && OllamaService.modelFor("chat") != null; } catch (Exception e) { return false; }
    }

    /** Ollama dùng được cho nhóm việc này (theo cài đặt tuyến). */
    public static boolean ollamaFor(String group) { return ollamaOn() && !"cloud".equals(route(group)); }

    private static List<String> modelsFor(AiKeyService.Key k) {
        LinkedHashSet<String> models = new LinkedHashSet<>();
        if (k.model() != null && !k.model().isBlank()) models.add(k.model().trim());
        String main = SettingsService.text("llm_model", "");
        String fb = SettingsService.text("llm_fallback_model", "");
        boolean gemini = "GEMINI".equals(k.provider());
        // Tên mô hình Gemini chỉ dùng cho khóa Gemini; nhà cung cấp khác dùng mô hình mặc định của họ.
        for (String m : List.of(main, fb)) {
            if (m == null || m.isBlank()) continue;
            if (m.startsWith("gemini") == gemini || "CUSTOM".equals(k.provider())) models.add(m.trim());
        }
        String def = AiKeyService.DEFAULT_MODEL.get(k.provider());
        if (def != null) models.add(def);
        // Mô hình đã tìm thấy từ lần hỏi danh sách trước (nếu mô hình mặc định đã bị ngừng)
        Discovered d = DISCOVERED.get(cacheKey(k));
        if (d != null && System.currentTimeMillis() - d.at < 6 * 3600_000L) models.addAll(d.models);
        models.removeIf(m -> AiKeyService.RETIRED.matcher(m).find());
        if (models.isEmpty()) models.add("gpt-5-mini");
        return new ArrayList<>(models).subList(0, Math.min(4, models.size()));
    }

    // ---------------- Tự tìm mô hình còn dùng được (GET /models) ----------------
    record Discovered(List<String> models, long at) {}
    static final Map<String, Discovered> DISCOVERED = new java.util.concurrent.ConcurrentHashMap<>();

    static String cacheKey(AiKeyService.Key k) { return k.id() == null ? "env:" + k.baseUrl() : "id:" + k.id(); }

    /** Mức ưu tiên khi tự chọn: mô hình nhanh, rẻ, dùng cho chat văn bản. */
    static int score(String provider, String m) {
        String x = m.toLowerCase(Locale.ROOT);
        if (x.matches(".*(embed|tts|whisper|transcri|audio|image|imagen|veo|vision-only|moderation|realtime|live|robotics|computer-use|search|guard|rerank|ocr|dall|sora|lyria|nano-banana|omni|aqa|learnlm|gemma-3n|deep-research).*")) return -1;
        int s = 0;
        if (x.contains("preview") || x.contains("exp")) s -= 30;
        switch (provider) {
            case "GEMINI" -> { if (!x.startsWith("gemini")) return -1; if (x.matches("gemini-[\\d.]+-flash")) s += 100; else if (x.matches("gemini-[\\d.]+-flash-lite")) s += 80; else if (x.contains("flash")) s += 50; else if (x.contains("pro")) s += 20; }
            case "OPENAI" -> { if (!x.startsWith("gpt") && !x.matches("o\\d.*")) return -1; if (x.contains("mini")) s += 80; if (x.contains("nano")) s += 60; if (x.startsWith("gpt")) s += 20; }
            case "ANTHROPIC" -> { if (!x.startsWith("claude")) return -1; if (x.contains("haiku")) s += 80; else if (x.contains("sonnet")) s += 60; }
            case "GROQ" -> { if (x.contains("gpt-oss")) s += 80; else if (x.contains("llama") && x.contains("instant")) s += 70; else if (x.contains("llama") || x.contains("qwen")) s += 50; }
            case "MISTRAL" -> { if (x.contains("small")) s += 80; else if (x.contains("medium")) s += 60; if (x.contains("latest")) s += 10; }
            case "XAI" -> { if (!x.startsWith("grok")) return -1; if (x.contains("mini") || x.contains("fast")) s += 80; }
            case "DEEPSEEK" -> { if (x.contains("chat")) s += 80; }
            default -> s += 10;
        }
        // Phiên bản mới hơn được cộng điểm: gemini-3.8 > gemini-3.5
        var mv = java.util.regex.Pattern.compile("(\\d+)(?:\\.(\\d+))?").matcher(x);
        if (mv.find()) s += Math.min(19, Integer.parseInt(mv.group(1))) * 2 + (mv.group(2) == null ? 0 : Math.min(9, Integer.parseInt(mv.group(2).substring(0, 1)))) / 5;
        return s;
    }

    /** Hỏi nhà cung cấp danh sách mô hình của khóa này (chuẩn OpenAI: GET {base}/models). */
    public static List<String> listModels(AiKeyService.Key k) {
        try {
            HttpRequest r = HttpRequest.newBuilder(URI.create(k.baseUrl() + "/models")).timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Bearer " + k.apiKey())
                    .header("x-api-key", k.apiKey()).header("anthropic-version", "2023-06-01").GET().build();
            HttpResponse<String> res = HTTP.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() >= 300) return List.of();
            List<String> out = new ArrayList<>();
            for (var n : Json.parse(res.body()).path("data")) {
                String id = n.path("id").asText("").replaceFirst("^models/", "");
                if (!id.isBlank()) out.add(id);
            }
            return out;
        } catch (Exception e) { return List.of(); }
    }

    /** Danh sách mô hình xếp theo mức phù hợp (cho giao diện chọn mô hình và tự chuyển). */
    public static List<String> ranked(AiKeyService.Key k) {
        List<String> all = new ArrayList<>(listModels(k));
        all.removeIf(m -> score(k.provider(), m) < 0 || AiKeyService.RETIRED.matcher(m).find());
        all.sort((a, b) -> score(k.provider(), b) - score(k.provider(), a));
        return all;
    }

    static List<String> discover(AiKeyService.Key k, Set<String> tried) {
        List<String> best = new ArrayList<>(ranked(k));
        best.removeAll(tried);
        List<String> pick = best.subList(0, Math.min(2, best.size()));
        if (!pick.isEmpty()) {
            DISCOVERED.put(cacheKey(k), new Discovered(new ArrayList<>(pick), System.currentTimeMillis()));
            System.out.println("[AI] " + k.provider() + ": mô hình đã cấu hình không còn, tự chuyển sang " + pick);
        }
        return pick;
    }

    /** Gọi chat completion với cơ chế chuyển khóa / mô hình dự phòng. */
    /** Các lượt hội thoại trước (role user|assistant, nội dung) chèn vào trước câu hỏi hiện tại. */
    static final ThreadLocal<List<String[]>> TURNS = new ThreadLocal<>();

    public static Result chatWithHistory(String system, List<String[]> history, String user, double temperature, int maxTokens, boolean json) {
        TURNS.set(history);
        try { return chat(system, user, temperature, maxTokens, json); } finally { TURNS.remove(); }
    }

    public static Result chat(String system, String user, double temperature, int maxTokens, boolean json) {
        if (!SettingsService.flag("ai_enabled", true)) throw new ApiException(503, "AI đang tắt trong Điều khiển hệ thống");
        String group = GROUP.get() == null ? "heavy" : GROUP.get();
        List<String> errors = new ArrayList<>();
        OllamaService.LAST.remove();
        if (ollamaFor(group)) {
            String model = OllamaService.modelFor(group);
            long start = System.currentTimeMillis();
            try {
                String text = OllamaService.chat(model, system, TURNS.get(), user, temperature, maxTokens, json);
                return new Result(text, "OLLAMA", model, System.currentTimeMillis() - start);
            } catch (Exception e) {
                errors.add("Ollama / " + model + ": " + e.getMessage());
                OllamaService.healthAt = 0;
                if ("ollama".equals(route(group))) throw new ApiException(502, "Ollama lỗi: " + e.getMessage());
            }
        }
        List<AiKeyService.Key> keys = "ollama".equals(route(group)) ? List.of() : AiKeyService.active();
        if (keys.isEmpty()) throw new ApiException(503, errors.isEmpty() ? "Chưa có khóa AI. Admin thêm khóa ở Quản lý AI hoặc cài Ollama" : "Không gọi được AI: " + errors.get(0));
        for (AiKeyService.Key k : keys) {
            List<String> queue = new ArrayList<>(modelsFor(k));
            Set<String> tried = new HashSet<>();
            boolean discovered = false, keyFailed = false;
            for (int i = 0; i < queue.size() && !keyFailed; i++) {
                String model = queue.get(i);
                if (!tried.add(model)) continue;
                long start = System.currentTimeMillis();
                try {
                    String text = call(k, model, system, user, temperature, maxTokens, json);
                    AiKeyService.markUsed(k.id());
                    AiKeyService.clearError(k.id());
                    return new Result(text, k.provider(), model, System.currentTimeMillis() - start);
                } catch (CallError e) {
                    errors.add((k.label() == null ? k.provider() : k.label()) + " / " + model + ": " + e.getMessage());
                    if (e.status == 404 || e.status == 400) {           // mô hình không còn: thử mô hình khác, cùng khóa
                        if (i == queue.size() - 1 && !discovered) { discovered = true; queue.addAll(discover(k, tried)); }
                        continue;
                    }
                    AiKeyService.markError(k.id(), e.getMessage());
                    keyFailed = true;                                   // chuyển sang khóa kế tiếp
                }
            }
            if (!keyFailed && !tried.isEmpty() && k.id() != null) AiKeyService.markError(k.id(), "Không mô hình nào dùng được: " + errors.get(errors.size() - 1));
        }
        throw new ApiException(502, "Không gọi được AI: " + String.join(" | ", errors.subList(Math.max(0, errors.size() - 3), errors.size())));
    }

    static final class CallError extends Exception {
        final int status;
        CallError(int status, String msg) { super(msg); this.status = status; }
    }

    static final Set<String> NO_REASONING = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static String call(AiKeyService.Key k, String model, String system, String user, double temperature, int maxTokens, boolean json) throws CallError {
        try {
            return call0(k, model, system, user, temperature, maxTokens, json, !NO_REASONING.contains(model));
        } catch (CallError e) {
            // Một số mô hình không nhận reasoning_effort / response_format: gọi lại kiểu tối giản trước khi coi là lỗi mô hình
            if (e.status == 400 || (e.status == 404 && e.getMessage().contains("không dùng được"))) {
                NO_REASONING.add(model);
                return call0(k, model, system, user, temperature, maxTokens, false, false);
            }
            throw e;
        }
    }

    private static String call0(AiKeyService.Key k, String model, String system, String user, double temperature, int maxTokens, boolean json, boolean extras) throws CallError {
        ObjectNode req = Json.obj();
        req.put("model", model);
        req.put("temperature", temperature);
        if (maxTokens > 0) req.put("max_tokens", maxTokens);
        if (extras && "GEMINI".equals(k.provider())) req.put("reasoning_effort", "low");   // trả lời nhanh hơn
        if (json && extras && !"CUSTOM".equals(k.provider()) && !"ANTHROPIC".equals(k.provider())) req.putObject("response_format").put("type", "json_object");
        ArrayNode msgs = req.putArray("messages");
        msgs.addObject().put("role", "system").put("content", system);
        List<String[]> turns = TURNS.get();
        if (turns != null) for (String[] t : turns) msgs.addObject().put("role", "assistant".equals(t[0]) ? "assistant" : "user").put("content", t[1]);
        msgs.addObject().put("role", "user").put("content", user);
        try {
            HttpRequest r = HttpRequest.newBuilder(URI.create(k.baseUrl() + "/chat/completions"))
                    .timeout(Duration.ofSeconds(60))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + k.apiKey())
                    .header("HTTP-Referer", MailService.siteUrl()).header("X-Title", "Meta-mind-crew")   // OpenRouter ghi nguồn gọi
                    .POST(HttpRequest.BodyPublishers.ofString(req.toString(), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> res = HTTP.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() >= 300) {
                String msg = switch (res.statusCode()) {
                    case 401, 403 -> "khóa không hợp lệ hoặc bị từ chối";
                    case 404 -> "không có mô hình " + model;
                    case 429 -> "hết hạn mức / quá nhiều yêu cầu";
                    case 402 -> "tài khoản hết tiền / hết hạn mức trả phí";
                    default -> "lỗi " + res.statusCode();
                };
                String detail = "";
                try { detail = Json.parse(res.body()).path("error").path("message").asText(""); } catch (Exception ignored) {}
                if (detail.isBlank()) { try { detail = Json.parse(res.body()).path(0).path("error").path("message").asText(""); } catch (Exception ignored) {} }
                if (detail.length() > 160) detail = detail.substring(0, 160) + "…";
                String low = detail.toLowerCase(Locale.ROOT);
                if ((res.statusCode() == 400 || res.statusCode() == 404) && (low.contains("model") || low.contains("not found") || low.contains("not supported") || low.contains("deprecat")))
                    throw new CallError(404, "mô hình " + model + " không dùng được" + (detail.isBlank() ? "" : " (" + detail + ")"));
                throw new CallError(res.statusCode(), msg + (detail.isBlank() ? "" : " (" + detail + ")"));
            }
            String text = Json.parse(res.body()).path("choices").path(0).path("message").path("content").asText("");
            if (text.isBlank()) throw new CallError(502, "AI trả lời rỗng");
            return text;
        } catch (CallError e) {
            throw e;
        } catch (Exception e) {
            throw new CallError(0, e instanceof java.net.http.HttpTimeoutException ? "hết thời gian chờ" : String.valueOf(e.getMessage()));
        }
    }

    public static void logUsage(AuthUser u, String assistant, long ms, boolean ok, String provider, String model) {
        OllamaService.Stats st = "OLLAMA".equals(provider) ? OllamaService.LAST.get() : null;
        OllamaService.LAST.remove();
        try {
            Database.update("INSERT INTO ai_usage(user_id, assistant, latency_ms, success, provider, model, first_token_ms, tokens_per_sec, task_group) VALUES (?,?,?,?,?,?,?,?,?)",
                    u == null ? null : u.id(), assistant, (int) ms, ok, provider, model, st == null ? null : (int) st.firstTokenMs(), st == null || st.tokensPerSec() <= 0 ? null : (float) st.tokensPerSec(), groupOf(assistant));
        } catch (Exception ignored) {}
    }

    /** Giới hạn lượt gọi AI / người / ngày theo cấu hình ai_daily_limit. */
    public static void checkDailyLimit(AuthUser u) {
        if (u == null || u.isAdmin()) return;
        int limit = SettingsService.integer("ai_daily_limit", 30);
        long used = Database.count("SELECT COUNT(*) FROM ai_usage WHERE user_id = ? AND created_at > date_trunc('day', NOW())", u.id());
        if (used >= limit) throw new ApiException(429, "Bạn đã dùng hết " + limit + " lượt AI hôm nay");
    }

    public static String extractJson(String s) {
        int a = s.indexOf('{'), b = s.lastIndexOf('}');
        if (a < 0 || b <= a) throw new IllegalStateException("AI không trả về JSON");
        return s.substring(a, b + 1);
    }

    // ================= TRỢ LÝ HỎI ĐÁP =================

    /** Lời nhắc hệ thống: quy tắc chống bịa luôn đứng trước hướng dẫn bổ sung của Admin. */
    public static String systemPrompt() {
        String style = SettingsService.text("ai_style", "Thân thiện, chuẩn mực sinh viên Việt Nam");
        int maxWords = SettingsService.integer("ai_max_words", 150);
        String extra = SettingsService.text("ai_extra_instructions", "");
        return "Bạn là trợ lý hỏi đáp của cộng đồng sinh viên Meta-mind-crew.\n"
                + "QUY TẮC (ưu tiên cao nhất): chỉ trả lời dựa trên DỮ LIỆU bên dưới; không có thông tin thì nói chưa có và gợi ý liên hệ ban điều phối. "
                + "Không bịa số liệu, tên người, ngày tháng. Không tiết lộ tài khoản, mật khẩu, khóa API hay dữ liệu nội bộ. "
                + "Trả lời thẳng vào ý, không nhắc lại câu hỏi.\n"
                + "Phong cách: " + style + ". Tối đa khoảng " + maxWords + " từ.\n"
                + (extra.isBlank() ? "" : "Hướng dẫn bổ sung của ban điều phối (không thay được quy tắc trên): " + extra + "\n");
    }

    /** Trả lời câu hỏi về cộng đồng dựa trên dữ liệu trong CSDL. dryRun: không tính lượt, không ghi log (dùng cho Kiểm tra trợ lý). */
    public static ObjectNode ask(String question, AuthUser u, boolean dryRun) {
        if (question == null || question.isBlank()) throw ApiException.badRequest("Vui lòng nhập câu hỏi");
        if (question.length() > 1000) throw ApiException.badRequest("Câu hỏi quá dài");
        if (!dryRun && !SettingsService.flag("ai_qa_enabled", true)) throw new ApiException(503, "Trợ lý hỏi đáp đang tạm tắt");
        long start = System.currentTimeMillis();
        ObjectNode out = Json.obj();
        if (available()) {
            if (!dryRun) checkDailyLimit(u);
            try {
                Result r = chat(systemPrompt() + "\nDỮ LIỆU:\n" + buildContext(), question, 0.3, 700, false);
                out.put("answer", r.text().trim());
                out.put("engine", "ai");
                out.put("model", r.model());
                if (!dryRun) logUsage(u, "QA", r.latencyMs(), true, r.provider(), r.model());
                return out;
            } catch (ApiException e) {
                if (!dryRun) logUsage(u, "QA", System.currentTimeMillis() - start, false, null, null);
                out.put("warning", e.getMessage());
            }
        }
        out.put("answer", keywordAnswer(question));
        out.put("engine", "rules");
        if (!dryRun) logUsage(u, "QA", System.currentTimeMillis() - start, true, null, null);
        return out;
    }

    public static String buildContext() {
        StringBuilder sb = new StringBuilder();
        sb.append("Thành viên chủ chốt:\n");
        for (var m : Database.query("SELECT full_name, position, school, major, field, email FROM members WHERE is_key_member ORDER BY sort_order")) {
            sb.append("- ").append(m.get("fullName")).append(" (").append(m.get("position")).append(") — ")
                    .append(m.get("major")).append(", ").append(m.get("school")).append(". Lĩnh vực: ").append(m.get("field"))
                    .append(". Email: ").append(m.get("email")).append('\n');
        }
        sb.append("Dự án:\n");
        for (var p : Database.query("SELECT title, year, description FROM projects WHERE is_published ORDER BY sort_order")) {
            sb.append("- ").append(p.get("title")).append(" (").append(p.get("year")).append("): ").append(p.get("description")).append('\n');
        }
        sb.append("Bài báo đã đăng:\n");
        for (var a : Database.query("SELECT title, source, published_date FROM articles WHERE status = 'APPROVED' ORDER BY published_date DESC NULLS LAST LIMIT 15")) {
            sb.append("- ").append(a.get("title")).append(" — ").append(a.get("source")).append(" (").append(a.get("publishedDate")).append(")\n");
        }
        sb.append("Sự kiện sắp tới:\n");
        for (var e : Database.query("SELECT title, event_date, location FROM events WHERE event_date >= CURRENT_DATE ORDER BY event_date LIMIT 10")) {
            sb.append("- ").append(e.get("title")).append(" ngày ").append(e.get("eventDate")).append(" tại ").append(e.get("location")).append('\n');
        }
        JsonNode contact = SettingsService.get("contact");
        if (contact != null) sb.append("Liên hệ: ").append(contact.toString()).append('\n');
        sb.append("Đăng ký thành viên: ").append(SettingsService.flag("registration_open", true) ? "đang mở tại trang Đăng ký" : "đang tạm đóng").append('\n');
        return sb.toString();
    }

    static String keywordAnswer(String q) {
        String l = norm(q);
        if (l.contains("dang ky") || l.contains("tham gia") || l.contains("gia nhap")) {
            return SettingsService.flag("registration_open", true)
                    ? "Bạn chọn \"Đăng ký vào cộng đồng\" ở góc trên, điền họ tên, tên đăng nhập, email và mật khẩu. Đăng ký xong bạn vào trang \"Tài khoản của tôi\" để tạo hồ sơ, gửi bài báo và đăng ký sự kiện."
                    : "Cổng đăng ký thành viên mới đang tạm đóng. Bạn liên hệ ban điều phối ở trang Liên hệ để được hướng dẫn.";
        }
        if (l.contains("lien he") || l.contains("email") || l.contains("so dien thoai") || l.contains("hotline") || l.contains("zalo")) {
            JsonNode c = SettingsService.get("contact");
            String email = c == null ? "" : c.path("email").asText(""), phone = c == null ? "" : c.path("phone").asText("");
            if (email.isEmpty() && phone.isEmpty()) return "Bạn xem thông tin liên hệ ở trang Liên hệ, hoặc đăng nhập rồi nhắn tin cho Admin ở trang Tài khoản của tôi.";
            return "Bạn có thể liên hệ ban điều phối" + (email.isEmpty() ? "" : " qua email " + email) + (phone.isEmpty() ? "" : (email.isEmpty() ? " qua" : " hoặc") + " số " + phone)
                    + ". Thành viên đã đăng nhập cũng có thể nhắn tin cho Admin ở trang Tài khoản của tôi.";
        }
        if (l.contains("su kien") || l.contains("workshop") || l.contains("talkshow") || l.contains("lich")) {
            var rows = Database.query("SELECT title, event_date, location FROM events WHERE event_date >= CURRENT_DATE ORDER BY event_date LIMIT 3");
            if (rows.isEmpty()) return "Hiện chưa có sự kiện sắp diễn ra. Bạn theo dõi trang Sự kiện nhé.";
            StringBuilder sb = new StringBuilder("Các sự kiện sắp tới:");
            for (var r : rows) sb.append("\n- ").append(r.get("title")).append(" (").append(r.get("eventDate")).append(r.get("location") == null ? "" : ", " + r.get("location")).append(")");
            return sb.append("\nĐăng ký tham gia ở trang Sự kiện.").toString();
        }
        if (l.contains("du an")) {
            var rows = Database.query("SELECT title FROM projects WHERE is_published ORDER BY sort_order LIMIT 6");
            if (rows.isEmpty()) return "Các dự án đang được cập nhật, bạn quay lại trang Dự án sau nhé.";
            StringBuilder sb = new StringBuilder("Một số dự án của cộng đồng: ");
            for (var r : rows) sb.append(r.get("title")).append("; ");
            return sb.append("xem chi tiết ở trang Dự án.").toString();
        }
        if (l.contains("bai bao")) return "Các bài báo nhắc tới thành viên và dự án ở trang Bài báo. Thành viên có thể gửi bài mới ở trang Tài khoản của tôi.";
        for (var m : Database.query("SELECT full_name, position FROM members WHERE is_key_member AND position IS NOT NULL AND position <> ''")) {
            String pos = norm((String) m.get("position"));
            if (pos.length() > 3 && l.contains(pos)) return m.get("fullName") + " phụ trách vai trò " + m.get("position") + ".";
        }
        if (l.contains("la gi") || l.contains("gioi thieu") || l.contains("meta mind") || l.contains("metamind") || l.contains("cong dong")) {
            return "Meta-mind-crew là cộng đồng sinh viên đa lĩnh vực, kết nối nhiều trường để chia sẻ kiến thức và cùng làm dự án thực tế. Bạn xem đội ngũ ở trang Giới thiệu, các dự án ở trang Dự án.";
        }
        return "Mình chỉ trả lời được câu hỏi cơ bản (giới thiệu, đăng ký, liên hệ, sự kiện, dự án, bài báo). Bạn có thể hỏi lại cụ thể hơn hoặc liên hệ ban điều phối ở trang Liên hệ.";
    }


    /** Chữ thường, bỏ dấu (so khớp tiếng Việt). */
    public static String norm(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace('đ', 'd'), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replaceAll("[^a-z0-9@.%+]+", " ").trim();
    }

    /** Kiểm tra nhanh từng khóa (hoặc khóa id) cho trang Hệ thống. */
    public static List<Map<String, Object>> test(Long onlyId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (AiKeyService.Key k : AiKeyService.active()) {
            if (onlyId != null && !onlyId.equals(k.id())) continue;
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", k.id());
            r.put("label", k.label() == null ? AiKeyService.LABEL.get(k.provider()) : k.label());
            r.put("provider", k.provider());
            String err = null;
            List<String> queue = new ArrayList<>(modelsFor(k));
            boolean disc = false;
            Set<String> tried = new HashSet<>();
            for (int i = 0; i < queue.size(); i++) {
                String model = queue.get(i);
                if (!tried.add(model)) continue;
                long start = System.currentTimeMillis();
                try {
                    String ans = call(k, model, "Trả lời đúng một từ.", "Gõ chữ OK", 0, 10, false);
                    r.put("ok", true);
                    r.put("model", model);
                    r.put("latencyMs", System.currentTimeMillis() - start);
                    r.put("message", "Phản hồi sau " + (System.currentTimeMillis() - start) + "ms với mô hình " + model + ": " + ans.trim());
                    AiKeyService.clearError(k.id());
                    err = null;
                    break;
                } catch (CallError e) {
                    err = model + ": " + e.getMessage();
                    if (e.status != 404 && e.status != 400) break;
                    if (i == queue.size() - 1 && !disc) { disc = true; queue.addAll(discover(k, tried)); }
                }
            }
            if (err != null) {
                r.put("ok", false);
                r.put("message", err);
                AiKeyService.markError(k.id(), err);
            }
            out.add(r);
        }
        return out;
    }
}
