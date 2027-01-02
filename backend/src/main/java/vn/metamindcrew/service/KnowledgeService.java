package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Huấn luyện" AI của cộng đồng (v17): biến dữ liệu thật trên web (thành viên, dự án, sự kiện, bài viết, tài liệu, lộ trình,
 * sổ tay, câu hỏi thường gặp do Admin sửa) thành vector nghĩa bằng Ollama, để trợ lý và ô tìm kiếm hiểu câu hỏi theo nghĩa,
 * không chỉ khớp chữ. Cập nhật dần mỗi 10 phút, chỉ tính lại phần đã đổi.
 */
public final class KnowledgeService {
    private KnowledgeService() {}

    public record Doc(String key, String kind, String label, String title, String link, String info, float[] vec) {}

    static volatile List<Doc> INDEX = List.of();
    static volatile String indexModel = null;
    static volatile long lastBuild = 0, lastBuildMs = 0;
    static volatile String lastError = null;
    static volatile boolean building = false;
    static final Map<String, float[]> QCACHE = Collections.synchronizedMap(new LinkedHashMap<>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, float[]> e) { return size() > 300; }
    });

    public static boolean enabled() {
        return SettingsService.flag("ai_semantic_search", true) && SettingsService.flag("ai_enabled", true) && AiService.ollamaOn() && OllamaService.modelFor("embed") != null;
    }

    static String sha(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 16; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (Exception e) { return Integer.toHexString(s.hashCode()); }
    }

    /** Toàn bộ mục kiến thức hiện có trên web (chưa có vector). */
    static List<String[]> collect() {
        List<String[]> out = new ArrayList<>();   // key, kind, label, title, link, info
        for (var s : AssistantService.SOURCES) {
            try {
                for (var r : Database.query("SELECT " + s.title() + " AS title, " + s.link() + " AS link, " + s.extra() + " AS info FROM " + s.from() + " LIMIT 600")) {
                    String title = Objects.toString(r.get("title"), "").trim();
                    if (title.isEmpty()) continue;
                    String link = Objects.toString(r.get("link"), "");
                    out.add(new String[]{s.kind() + "|" + link + "|" + title.hashCode(), s.kind(), s.label(), AssistantService.cut(title, 280), link, AssistantService.cut(Objects.toString(r.get("info"), ""), 900)});
                }
            } catch (Exception e) { System.err.println("[Kiến thức AI] Bỏ qua " + s.kind() + ": " + e.getMessage()); }
        }
        for (String[] h : AssistantService.HELP) out.add(new String[]{"HELP|" + h[1], "HELP", "Hướng dẫn", h[1], h[3], h[2]});
        try {
            for (var f : Database.query("SELECT id, question, answer, link FROM assistant_faq WHERE enabled"))
                out.add(new String[]{"FAQ|" + f.get("id"), "FAQ", "Câu hỏi thường gặp", AssistantService.cut((String) f.get("question"), 280), (String) f.get("link"), AssistantService.cut((String) f.get("answer"), 900)});
        } catch (Exception ignored) { }
        return out;
    }

    /** Cập nhật vector cho phần đã đổi, xóa phần không còn; trả về số mục vừa tính lại. */
    public static synchronized Map<String, Object> rebuild(boolean force) {
        Map<String, Object> res = new LinkedHashMap<>();
        if (!enabled()) { res.put("ok", false); res.put("message", "Chưa bật: cần Ollama đang chạy và model hiểu nghĩa (vd bge-m3)"); return res; }
        building = true;
        long start = System.currentTimeMillis();
        int changed = 0;
        try {
            String model = OllamaService.modelFor("embed");
            Map<String, String> have = new HashMap<>();
            for (var r : Database.query("SELECT key, hash, model FROM ai_knowledge")) have.put((String) r.get("key"), r.get("hash") + "|" + r.get("model"));
            List<String[]> items = collect();
            Set<String> keep = new HashSet<>();
            List<String[]> todo = new ArrayList<>();
            for (String[] it : items) {
                keep.add(it[0]);
                String h = sha(it[3] + "\n" + it[5]);
                if (force || !(h + "|" + model).equals(have.get(it[0]))) todo.add(new String[]{it[0], it[1], it[2], it[3], it[4], it[5], h});
            }
            for (int i = 0; i < todo.size(); i += 16) {
                List<String[]> batch = todo.subList(i, Math.min(todo.size(), i + 16));
                List<String> texts = new ArrayList<>();
                for (String[] b : batch) texts.add(b[2] + ": " + b[3] + ". " + b[5]);
                float[][] vecs = OllamaService.embed(texts);
                if (vecs == null || vecs.length != batch.size()) throw new IllegalStateException("Model hiểu nghĩa không trả đủ vector");
                for (int k = 0; k < batch.size(); k++) {
                    String[] b = batch.get(k);
                    StringBuilder lit = new StringBuilder("{");
                    for (int z = 0; z < vecs[k].length; z++) { if (z > 0) lit.append(','); lit.append(vecs[k][z]); }
                    lit.append('}');
                    Database.update("INSERT INTO ai_knowledge(key, kind, label, title, link, info, hash, model, vec, updated_at) VALUES (?,?,?,?,?,?,?,?,?::real[],NOW()) " +
                            "ON CONFLICT (key) DO UPDATE SET kind = EXCLUDED.kind, label = EXCLUDED.label, title = EXCLUDED.title, link = EXCLUDED.link, info = EXCLUDED.info, hash = EXCLUDED.hash, model = EXCLUDED.model, vec = EXCLUDED.vec, updated_at = NOW()",
                            b[0], b[1], b[2], b[3], b[4], b[5], b[6], model, lit.toString());
                    changed++;
                }
            }
            int removed = 0;
            for (String k : have.keySet()) if (!keep.contains(k)) removed += Database.update("DELETE FROM ai_knowledge WHERE key = ?", k);
            load();
            lastError = null;
            res.put("ok", true); res.put("updated", changed); res.put("removed", removed); res.put("total", INDEX.size()); res.put("model", model);
            if (changed > 0 || removed > 0) AssistantService.clearCache();
        } catch (Exception e) {
            lastError = e.getMessage();
            res.put("ok", false); res.put("message", "Lỗi khi cập nhật kiến thức: " + e.getMessage()); res.put("updated", changed);
        } finally {
            building = false;
            lastBuild = System.currentTimeMillis();
            lastBuildMs = lastBuild - start;
        }
        return res;
    }

    /** Nạp vector từ CSDL vào bộ nhớ (chỉ model hiện tại). */
    static void load() {
        String model = OllamaService.modelFor("embed");
        List<Doc> docs = new ArrayList<>();
        for (var r : Database.query("SELECT key, kind, label, title, link, info, vec FROM ai_knowledge WHERE model = ?", model)) {
            Object v = r.get("vec");
            float[] f;
            try {
                Object arr = v instanceof java.sql.Array a ? a.getArray() : v;
                if (arr instanceof List<?> li) { f = new float[li.size()]; for (int i = 0; i < f.length; i++) f[i] = ((Number) li.get(i)).floatValue(); }
                else if (arr instanceof Float[] fa) { f = new float[fa.length]; for (int i = 0; i < fa.length; i++) f[i] = fa[i]; }
                else if (arr instanceof Object[] oa) { f = new float[oa.length]; for (int i = 0; i < oa.length; i++) f[i] = ((Number) oa[i]).floatValue(); }
                else continue;
            } catch (Exception e) { continue; }
            docs.add(new Doc((String) r.get("key"), (String) r.get("kind"), (String) r.get("label"), (String) r.get("title"), (String) r.get("link"), (String) r.get("info"), f));
        }
        INDEX = docs;
        indexModel = model;
    }

    /** Tìm theo nghĩa: top k mục gần câu hỏi nhất (độ giống ≥ ngưỡng). */
    public static List<Map<String, Object>> search(String q, int k, Set<String> kinds) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (q == null || q.isBlank() || !enabled()) return out;
        try {
            if (INDEX.isEmpty() || !Objects.equals(indexModel, OllamaService.modelFor("embed"))) load();
            if (INDEX.isEmpty()) return out;
            String key = AiService.norm(q).trim();
            float[] qv = QCACHE.get(key);
            if (qv == null) {
                float[][] e = OllamaService.embed(List.of(q));
                if (e == null || e.length == 0) return out;
                qv = e[0];
                QCACHE.put(key, qv);
            }
            double min = SettingsService.integer("ai_semantic_min", 50) / 100.0;
            PriorityQueue<Object[]> pq = new PriorityQueue<>(Comparator.comparingDouble(o -> (double) o[1]));
            for (Doc d : INDEX) {
                if (kinds != null && !kinds.contains(d.kind())) continue;
                if (d.vec().length != qv.length) continue;
                double s = 0;
                for (int i = 0; i < qv.length; i++) s += qv[i] * d.vec()[i];
                if (s < min) continue;
                pq.add(new Object[]{d, s});
                if (pq.size() > k) pq.poll();
            }
            List<Object[]> best = new ArrayList<>(pq);
            best.sort((a, b) -> Double.compare((double) b[1], (double) a[1]));
            for (Object[] o : best) {
                Doc d = (Doc) o[0];
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("kind", d.kind()); m.put("label", d.label()); m.put("title", d.title()); m.put("link", d.link()); m.put("info", d.info());
                m.put("similarity", Math.round((double) o[1] * 100) / 100.0);
                out.add(m);
            }
        } catch (Exception e) { lastError = e.getMessage(); }
        return out;
    }

    public static Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", enabled());
        m.put("model", OllamaService.modelFor("embed"));
        m.put("building", building);
        m.put("lastBuildAt", lastBuild == 0 ? null : java.time.Instant.ofEpochMilli(lastBuild).toString());
        m.put("lastBuildMs", lastBuildMs);
        m.put("lastError", lastError);
        m.put("inMemory", INDEX.size());
        try {
            m.put("byKind", Database.query("SELECT kind, label, COUNT(*)::int AS n, MAX(updated_at) AS updated_at FROM ai_knowledge GROUP BY kind, label ORDER BY n DESC"));
            m.put("total", Database.count("SELECT COUNT(*) FROM ai_knowledge"));
        } catch (Exception e) { m.put("total", 0); }
        try {
            m.put("faq", Database.count("SELECT COUNT(*) FROM assistant_faq WHERE enabled"));
            m.put("fixedFromFeedback", Database.count("SELECT COUNT(*) FROM assistant_faq WHERE enabled AND created_at > NOW() - INTERVAL '90 days'"));
            m.put("negativeOpen", Database.count("SELECT COUNT(*) FROM assistant_feedback WHERE NOT helpful AND created_at > NOW() - INTERVAL '30 days'"));
        } catch (Exception ignored) { }
        return m;
    }

    static final Map<String, Long> JOB = new ConcurrentHashMap<>();

    /** Gọi mỗi phút từ bộ lập lịch: 10 phút cập nhật một lần, 20 phút nạp sẵn model một lần. */
    public static void tick() {
        long now = System.currentTimeMillis();
        if (now - JOB.getOrDefault("warm", 0L) > 20 * 60_000L) { JOB.put("warm", now); try { OllamaService.warmup(); } catch (Exception ignored) { } }
        if (now - JOB.getOrDefault("index", 0L) > 10 * 60_000L && enabled()) { JOB.put("index", now); rebuild(false); }
    }
}
