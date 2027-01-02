package vn.metamindcrew.controller;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.service.*;

import java.util.*;

/** v17: trang Admin › AI Ollama – trạng thái máy AI, chia việc, model, kiến thức cộng đồng, thống kê, thử nhanh. */
public final class AiOllamaController {
    private AiOllamaController() {}

    static final String[] SETTINGS = {"ollama_enabled", "ollama_model_chat", "ollama_model_heavy", "ollama_model_light", "ollama_model_embed", "ollama_num_ctx", "ollama_keep_alive",
            "ai_route_chat", "ai_route_heavy", "ai_route_light", "ai_semantic_search", "ai_answer_cache", "ai_extra_instructions", "ai_style", "ai_enabled"};

    public static void register(Router r) {
        r.get("/api/admin/ai/ollama", AiOllamaController::status);
        r.post("/api/admin/ai/ollama/refresh", ctx -> { ctx.requirePermission("AI_CONFIG"); OllamaService.refresh(); return status(ctx); });
        r.post("/api/admin/ai/ollama/pull", ctx -> {
            ctx.requirePermission("AI_CONFIG");
            String m = ctx.required("model", "tên model").trim().toLowerCase(Locale.ROOT);
            OllamaService.pull(m);
            AuditService.action(ctx, "AI_MODEL_PULL", "AI", m, "Tải model AI " + m);
            return Map.of("ok", true, "message", "Đang tải " + m + " trên máy chủ");
        });
        r.delete("/api/admin/ai/ollama/models", ctx -> {
            ctx.requirePermission("AI_CONFIG");
            String m = Objects.toString(ctx.q("name"), "").trim();
            OllamaService.delete(m);
            AuditService.action(ctx, "AI_MODEL_DELETE", "AI", m, "Xóa model AI " + m);
            return Map.of("ok", true);
        });
        r.post("/api/admin/ai/ollama/warmup", ctx -> { ctx.requirePermission("AI_CONFIG"); Thread.ofVirtual().start(OllamaService::warmup); return Map.of("ok", true, "message", "Đang nạp sẵn model vào bộ nhớ"); });
        r.post("/api/admin/ai/ollama/test", AiOllamaController::test);
        r.post("/api/admin/ai/knowledge/rebuild", ctx -> {
            ctx.requirePermission("AI_CONFIG");
            boolean force = ctx.body().path("force").asBoolean(false);
            Map<String, Object> res = KnowledgeService.rebuild(force);
            AuditService.action(ctx, "AI_KNOWLEDGE_REBUILD", "AI", null, "Cập nhật kiến thức AI" + (force ? " (tính lại toàn bộ)" : "") + ": " + res.getOrDefault("updated", 0) + " mục");
            return res;
        });
        r.get("/api/admin/ai/knowledge/search", ctx -> {
            ctx.requirePermission("AI_CHECK");
            String q = Objects.toString(ctx.q("q"), "").trim();
            if (q.isEmpty()) throw ApiException.badRequest("Nhập câu hỏi để thử");
            if (q.length() > 300) q = q.substring(0, 300);
            return Map.of("enabled", KnowledgeService.enabled(), "results", KnowledgeService.search(q, 8, null));
        });
        r.get("/api/admin/ai/stats", AiOllamaController::stats);
    }

    static Object status(Ctx ctx) {
        ctx.requirePermission("AI_CHECK");
        OllamaService.healthy();
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("url", OllamaService.baseUrl());
        o.put("healthy", OllamaService.healthy());
        o.put("version", OllamaService.version);
        o.put("enabled", SettingsService.flag("ollama_enabled", true));
        o.put("models", OllamaService.models());
        o.put("running", OllamaService.running());
        o.put("pulls", OllamaService.PULLS);
        o.put("recommended", OllamaService.recommended());
        o.put("ramMb", OllamaService.ramMb());
        Map<String, Object> use = new LinkedHashMap<>();
        for (String g : List.of("chat", "heavy", "light", "embed")) use.put(g, OllamaService.modelFor(g));
        o.put("using", use);
        Map<String, Object> st = new LinkedHashMap<>();
        for (String k : SETTINGS) st.put(k, SettingsService.get(k));
        o.put("settings", st);
        o.put("cloudKeys", AiKeyService.active().size());
        o.put("aiAvailable", AiService.available());
        o.put("knowledge", KnowledgeService.stats());
        try {
            o.put("today", Database.queryOne("SELECT COUNT(*)::int AS calls, COALESCE(SUM(CASE WHEN provider = 'OLLAMA' THEN 1 ELSE 0 END),0)::int AS ollama, " +
                    "COALESCE(SUM(CASE WHEN provider = 'CACHE' THEN 1 ELSE 0 END),0)::int AS cached, " +
                    "COALESCE(ROUND(AVG(first_token_ms) FILTER (WHERE first_token_ms IS NOT NULL)),0)::int AS avg_first_ms, " +
                    "COALESCE(ROUND(AVG(tokens_per_sec) FILTER (WHERE tokens_per_sec IS NOT NULL)::numeric, 1),0)::float AS avg_tps, " +
                    "COALESCE(ROUND(AVG(latency_ms) FILTER (WHERE success AND provider IS NOT NULL AND provider <> 'CACHE')),0)::int AS avg_ms " +
                    "FROM ai_usage WHERE created_at > date_trunc('day', NOW())"));
        } catch (Exception e) { o.put("today", Map.of()); }
        return o;
    }

    static Object test(Ctx ctx) {
        ctx.requirePermission("AI_CONFIG");
        String group = Objects.toString(ctx.str("group"), "chat");
        if (!List.of("chat", "heavy", "light").contains(group)) group = "chat";
        String q = Objects.toString(ctx.str("question"), "Giới thiệu ngắn về cộng đồng Meta-mind-crew trong 2 câu.").trim();
        if (q.length() > 500) q = q.substring(0, 500);
        long start = System.currentTimeMillis();
        AiService.GROUP.set(group);
        try {
            AiService.Result r = AiService.chat("Bạn là trợ lý của cộng đồng sinh viên Meta-mind-crew. Trả lời tiếng Việt ngắn gọn.", q, 0.3, 300, false);
            OllamaService.Stats s = OllamaService.LAST.get();
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true); out.put("text", r.text()); out.put("provider", r.provider()); out.put("model", r.model()); out.put("ms", System.currentTimeMillis() - start);
            if (s != null) { out.put("firstTokenMs", s.firstTokenMs()); out.put("tokensPerSec", Math.round(s.tokensPerSec() * 10) / 10.0); }
            AiService.logUsage(ctx.user, "AI_TEST", r.latencyMs(), true, r.provider(), r.model());
            return out;
        } catch (ApiException e) {
            return Map.of("ok", false, "message", e.getMessage(), "ms", System.currentTimeMillis() - start);
        } finally { AiService.GROUP.remove(); }
    }

    /** Thống kê AI: theo ngày, theo nơi chạy, theo tính năng, độ hài lòng. */
    static Object stats(Ctx ctx) {
        ctx.requirePermission("AI_CHECK");
        String dq = Objects.toString(ctx.q("days"), "").replaceAll("\\D", "");
        int days = Math.max(1, Math.min(90, dq.isEmpty() || dq.length() > 3 ? 14 : Integer.parseInt(dq)));
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("days", days);
        o.put("summary", Database.queryOne("SELECT COUNT(*)::int AS calls, COALESCE(ROUND(100.0 * SUM(CASE WHEN success THEN 1 ELSE 0 END) / NULLIF(COUNT(*),0)),100)::int AS ok_rate, " +
                "COALESCE(ROUND(AVG(latency_ms) FILTER (WHERE success AND provider IS NOT NULL AND provider <> 'CACHE')),0)::int AS avg_ms, " +
                "COALESCE(ROUND(AVG(first_token_ms) FILTER (WHERE first_token_ms IS NOT NULL)),0)::int AS avg_first_ms, " +
                "COUNT(DISTINCT user_id)::int AS users FROM ai_usage WHERE created_at > NOW() - make_interval(days => ?)", days));
        o.put("daily", Database.query("SELECT to_char(date_trunc('day', created_at), 'YYYY-MM-DD') AS day, COUNT(*)::int AS calls, " +
                "SUM(CASE WHEN provider = 'OLLAMA' THEN 1 ELSE 0 END)::int AS ollama, SUM(CASE WHEN provider IS NOT NULL AND provider NOT IN ('OLLAMA','CACHE') THEN 1 ELSE 0 END)::int AS cloud, " +
                "SUM(CASE WHEN provider IS NULL THEN 1 ELSE 0 END)::int AS rules, SUM(CASE WHEN NOT success THEN 1 ELSE 0 END)::int AS failed " +
                "FROM ai_usage WHERE created_at > NOW() - make_interval(days => ?) GROUP BY 1 ORDER BY 1", days));
        o.put("byProvider", Database.query("SELECT COALESCE(provider, 'RULES') AS provider, COUNT(*)::int AS calls, COALESCE(ROUND(AVG(latency_ms)),0)::int AS avg_ms FROM ai_usage " +
                "WHERE created_at > NOW() - make_interval(days => ?) GROUP BY 1 ORDER BY 2 DESC", days));
        o.put("byFeature", Database.query("SELECT assistant AS feature, COALESCE(task_group, '') AS grp, COUNT(*)::int AS calls, COALESCE(ROUND(AVG(latency_ms)),0)::int AS avg_ms, " +
                "COALESCE(ROUND(100.0 * SUM(CASE WHEN success THEN 1 ELSE 0 END) / NULLIF(COUNT(*),0)),100)::int AS ok_rate FROM ai_usage " +
                "WHERE created_at > NOW() - make_interval(days => ?) GROUP BY 1, 2 ORDER BY 3 DESC LIMIT 25", days));
        try {
            o.put("feedback", Database.queryOne("SELECT COUNT(*)::int AS total, COALESCE(SUM(CASE WHEN helpful THEN 1 ELSE 0 END),0)::int AS up, COALESCE(SUM(CASE WHEN NOT helpful THEN 1 ELSE 0 END),0)::int AS down " +
                    "FROM assistant_feedback WHERE created_at > NOW() - make_interval(days => ?)", days));
        } catch (Exception e) { o.put("feedback", Map.of()); }
        return o;
    }
}
