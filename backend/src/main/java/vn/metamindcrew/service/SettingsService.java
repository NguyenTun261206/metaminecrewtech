package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/** Đọc/ghi bảng settings (giá trị JSONB). Có cache ngắn hạn. */
public final class SettingsService {
    private static volatile Map<String, JsonNode> cache;
    private static volatile long cacheAt;

    private SettingsService() {}

    /** Khóa ReentrantLock thay cho synchronized: luồng ảo (virtual thread) không bị "ghim" vào luồng hệ điều hành
     *  khi chờ CSDL, tránh treo máy chủ khi nhiều yêu cầu cùng đọc cấu hình (máy chủ ít nhân như Render). */
    private static final java.util.concurrent.locks.ReentrantLock LOCK = new java.util.concurrent.locks.ReentrantLock();

    public static Map<String, JsonNode> all() {
        Map<String, JsonNode> c = cache;
        if (c != null && System.currentTimeMillis() - cacheAt <= 15_000) return c;
        LOCK.lock();
        try {
            if (cache == null || System.currentTimeMillis() - cacheAt > 15_000) {
                Map<String, JsonNode> m = new LinkedHashMap<>();
                for (var row : Database.query("SELECT key, value FROM settings ORDER BY key")) {
                    m.put((String) row.get("key"), (JsonNode) row.get("value"));
                }
                cache = m;
                cacheAt = System.currentTimeMillis();
            }
            return cache;
        } finally {
            LOCK.unlock();
        }
    }

    public static JsonNode get(String key) {
        JsonNode v = all().get(key);
        if (v == null) {
            var d = vn.metamindcrew.config.ConfigDefaults.ALL.get(key);
            if (d != null) v = Json.M.valueToTree(d.value());
        }
        return v;
    }

    /** Thêm khóa cấu hình còn thiếu theo ConfigDefaults; không ghi đè giá trị Admin đã sửa. */
    public static void ensureDefaults() {
        for (var d : vn.metamindcrew.config.ConfigDefaults.ALL.values()) {
            Database.update("INSERT INTO settings(key, value) VALUES (?, ?) ON CONFLICT (key) DO NOTHING",
                    d.key(), Database.jsonb(Json.write(d.value())));
        }
        invalidate();
    }

    public static boolean flag(String key, boolean def) {
        JsonNode n = get(key);
        return n == null ? def : n.asBoolean(def);
    }

    public static int integer(String key, int def) {
        JsonNode n = get(key);
        return n == null ? def : n.asInt(def);
    }

    public static String text(String key, String def) {
        JsonNode n = get(key);
        return n == null || n.isNull() ? def : n.asText(def);
    }

    public static void set(String key, Object value) {
        JsonNode node = value instanceof JsonNode j ? j : Json.M.valueToTree(value);
        Database.update("INSERT INTO settings(key, value, updated_at) VALUES (?, ?, NOW()) " +
                "ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = NOW()", key, Database.jsonb(node.toString()));
        invalidate();
    }

    public static void invalidate() {
        cache = null;
        vn.metamindcrew.http.PublicCache.clear();
    }

    /** Chặn truy cập công khai khi bật chế độ bảo trì (Admin/Leader vẫn dùng được). */
    public static void checkMaintenance(Ctx ctx) {
        if (flag("maintenance_mode", false) && (ctx.user == null || !ctx.user.isStaff())) {
            throw new ApiException(503, "Hệ thống đang bảo trì, vui lòng quay lại sau");
        }
    }
}
