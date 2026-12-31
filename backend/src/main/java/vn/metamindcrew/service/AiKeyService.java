package vn.metamindcrew.service;

import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.security.SecretBox;
import vn.metamindcrew.security.SessionService;

import java.util.*;

/**
 * Khóa API AI lưu trong CSDL (như aiKeyService của HHT Tuyển sinh): mã hóa AES-256-GCM, chỉ trả 4 ký tự đầu/cuối,
 * chống trùng bằng SHA-256. Thêm/sửa/xóa khóa có hiệu lực ngay, không cần khởi động lại.
 * Mọi nhà cung cấp đều gọi theo chuẩn OpenAI (/chat/completions).
 */
public final class AiKeyService {
    public static final Map<String, String> BASE_URL = new LinkedHashMap<>();
    public static final Map<String, String> DEFAULT_MODEL = new LinkedHashMap<>();
    public static final Map<String, String> LABEL = new LinkedHashMap<>();
    static {
        // Mô hình mặc định chỉ là lựa chọn đầu tiên: nếu nhà cung cấp đã ngừng mô hình đó, máy chủ tự hỏi
        // danh sách mô hình (GET /models) của khóa và chọn mô hình phù hợp nhất (xem AiService.discover).
        p("GEMINI", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-3.8-flash");
        p("GROQ", "Groq", "https://api.groq.com/openai/v1", "openai/gpt-oss-20b");
        p("OPENAI", "OpenAI (ChatGPT)", "https://api.openai.com/v1", "gpt-5-mini");
        p("ANTHROPIC", "Anthropic (Claude)", "https://api.anthropic.com/v1", "claude-haiku-5-5");
        p("OPENROUTER", "OpenRouter (nhiều mô hình)", "https://openrouter.ai/api/v1", "openrouter/auto");
        p("DEEPSEEK", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat");
        p("MISTRAL", "Mistral AI", "https://api.mistral.ai/v1", "mistral-small-latest");
        p("XAI", "xAI (Grok)", "https://api.x.ai/v1", "grok-3-mini");
        LABEL.put("CUSTOM", "Dịch vụ khác (chuẩn OpenAI: Ollama, LM Studio…)");
    }
    private static void p(String code, String label, String url, String model) {
        LABEL.put(code, label); BASE_URL.put(code, url); DEFAULT_MODEL.put(code, model);
    }

    /** Một khóa sẵn sàng dùng (đã giải mã). */
    public record Key(Long id, String provider, String baseUrl, String apiKey, String model, String label) {}

    private AiKeyService() {}

    public static String detectProvider(String key) {
        if (key.startsWith("AIza")) return "GEMINI";
        if (key.startsWith("gsk_")) return "GROQ";
        if (key.startsWith("sk-ant-")) return "ANTHROPIC";
        if (key.startsWith("sk-or-")) return "OPENROUTER";
        if (key.startsWith("xai-")) return "XAI";
        if (key.startsWith("sk-")) return "OPENAI";   // DeepSeek cũng bắt đầu bằng sk-: chọn tay "DeepSeek" khi thêm khóa
        return null;
    }

    public static String hint(String key) {
        return key.length() <= 10 ? "••••" : key.substring(0, 4) + "…" + key.substring(key.length() - 4);
    }

    /** Danh sách cho giao diện (không bao giờ trả khóa thật). */
    public static List<Map<String, Object>> list() {
        List<Map<String, Object>> rows = Database.query("SELECT id, provider, label, base_url, key_hint, model, enabled, priority, last_used_at, " +
                "last_error, last_error_at, created_at, key_cipher FROM ai_api_keys ORDER BY priority, id");
        for (var r : rows) {
            r.put("readable", SecretBox.decrypt((String) r.remove("keyCipher")) != null);
            r.put("providerLabel", LABEL.get(r.get("provider")));
        }
        return rows;
    }

    public static long add(String provider, String apiKey, String label, String baseUrl, String model, Integer priority, Long actorId) {
        String key = apiKey == null ? "" : apiKey.trim();
        if (key.length() < 10 || key.length() > 300 || key.contains(" ")) throw ApiException.badRequest("Khóa API không hợp lệ");
        String p = provider == null || provider.equals("AUTO") ? detectProvider(key) : provider;
        if (p == null) throw ApiException.badRequest("Không nhận ra nhà cung cấp của khóa này, hãy chọn nhà cung cấp (hoặc \"Dịch vụ khác\" và nhập địa chỉ API)");
        if (!LABEL.containsKey(p)) throw ApiException.badRequest("Nhà cung cấp không hợp lệ");
        String url = "CUSTOM".equals(p) ? baseUrl : BASE_URL.get(p);
        // https bắt buộc; riêng máy chủ AI chạy ngay trên máy (Ollama, LM Studio…) được dùng http://localhost
        if (url == null || !(url.matches("^https://[\\w.-]+(:\\d+)?(/[\\w./-]*)?$") || url.matches("^http://(localhost|127\\.0\\.0\\.1)(:\\d+)?(/[\\w./-]*)?$")))
            throw ApiException.badRequest("Địa chỉ API phải dạng https://… (hoặc http://localhost cho AI chạy trên máy)");
        url = url.replaceAll("/+$", "").replaceAll("/chat/completions$", "");
        String sha = SessionService.sha256("ai-key|" + key);
        if (Database.count("SELECT COUNT(*) FROM ai_api_keys WHERE key_sha = ?", sha) > 0) throw ApiException.conflict("Khóa này đã có trong danh sách");
        return Database.insert("INSERT INTO ai_api_keys(provider, label, base_url, key_cipher, key_hint, key_sha, model, priority, created_by) VALUES (?,?,?,?,?,?,?,?,?)",
                p, label, url, SecretBox.encrypt(key), hint(key), sha, model == null || model.isBlank() ? null : model.trim(),
                priority == null ? 10 : priority, actorId);
    }

    /** Các khóa đang bật, đã giải mã, theo thứ tự ưu tiên; cuối cùng là khóa trong biến môi trường (nếu có). */
    public static List<Key> active() {
        List<Key> out = new ArrayList<>();
        try {
            for (var r : Database.query("SELECT id, provider, label, base_url, key_cipher, model FROM ai_api_keys WHERE enabled ORDER BY priority, id")) {
                String k = SecretBox.decrypt((String) r.get("keyCipher"));
                if (k == null) continue;
                out.add(new Key(((Number) r.get("id")).longValue(), (String) r.get("provider"), (String) r.get("baseUrl"), k, (String) r.get("model"), (String) r.get("label")));
            }
        } catch (Exception e) {
            System.err.println("[AI] Không đọc được khóa trong CSDL: " + e.getMessage());
        }
        AppConfig cfg = AppConfig.get();
        if (cfg.aiEnabled()) {
            String p = Optional.ofNullable(detectProvider(cfg.aiApiKey)).orElse("CUSTOM");
            String model = cfg.aiModel == null || cfg.aiModel.isBlank() ? null : cfg.aiModel.split(",")[0].trim();
            out.add(new Key(null, p, cfg.aiApiUrl, cfg.aiApiKey, model, "Biến môi trường AI_API_KEY"));
        }
        return out;
    }

    /** Mô hình Google đã ngừng phục vụ (gọi sẽ lỗi): thay bằng mặc định mới khi khởi động. */
    public static final java.util.regex.Pattern RETIRED = java.util.regex.Pattern.compile(
            "^(models/)?gemini-(1\\.0|1\\.5|2\\.0)[\\w.-]*$|^(models/)?gemini-2\\.5-(flash|pro)(-preview[\\w.-]*)?$|^(models/)?gemini-[\\w.-]*-preview-\\d\\d-\\d{2,4}$|^gemini-pro$");

    public static void migrateRetiredModels() {
        try {
            int n = 0;
            for (var r : Database.query("SELECT id, model FROM ai_api_keys WHERE model IS NOT NULL")) {
                if (RETIRED.matcher(String.valueOf(r.get("model")).trim()).find()) n += Database.update("UPDATE ai_api_keys SET model = NULL, last_error = NULL WHERE id = ?", r.get("id"));
            }
            for (String k : List.of("llm_model", "llm_fallback_model")) {
                String v = SettingsService.text(k, "");
                if (v != null && RETIRED.matcher(v.trim()).find()) {
                    Database.update("UPDATE settings SET value = to_jsonb(?::text) WHERE key = ?", k.equals("llm_model") ? DEFAULT_MODEL.get("GEMINI") : "gemini-3.5-flash-lite", k);
                    n++;
                }
            }
            if (n > 0) { SettingsService.invalidate(); System.out.println("[AI] Đã thay " + n + " mô hình Gemini đã ngừng phục vụ bằng mô hình mới"); }
        } catch (Exception e) { System.err.println("[AI] Không cập nhật được mô hình cũ: " + e.getMessage()); }
    }

    public static void markUsed(Long id) {
        if (id != null) Database.update("UPDATE ai_api_keys SET last_used_at = NOW() WHERE id = ?", id);
    }

    public static void markError(Long id, String error) {
        if (id != null) Database.update("UPDATE ai_api_keys SET last_error = ?, last_error_at = NOW() WHERE id = ?",
                error.length() > 300 ? error.substring(0, 300) : error, id);
    }

    public static void clearError(Long id) {
        if (id != null) Database.update("UPDATE ai_api_keys SET last_error = NULL, last_error_at = NULL WHERE id = ? AND last_error IS NOT NULL", id);
    }
}
