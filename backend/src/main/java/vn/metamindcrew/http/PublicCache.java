package vn.metamindcrew.http;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Đệm ngắn hạn cho API công khai (khách chưa đăng nhập): trang chủ, dự án, thành viên, sự kiện…
 * Mỗi lần có thao tác ghi (POST/PUT/DELETE thành công) thì xóa đệm để dữ liệu mới hiện ngay.
 */
public final class PublicCache {
    private PublicCache() {}

    record Entry(byte[] body, String type, long until) {}

    private static final ConcurrentHashMap<String, Entry> MAP = new ConcurrentHashMap<>();
    static volatile int ttlSeconds = 30;

    public static boolean cacheable(Ctx ctx) {
        try { ttlSeconds = Math.max(0, Math.min(600, vn.metamindcrew.service.SettingsService.integer("public_cache_seconds", 30))); } catch (Exception ignored) { }
        return "GET".equals(ctx.method) && ctx.user == null && ctx.token == null && ctx.path.startsWith("/api/public/")
                && !ctx.path.startsWith("/api/public/calendar/") && !ctx.path.startsWith("/api/public/certificates/") && ttlSeconds > 0;
    }

    static String key(Ctx ctx) {
        String q = ctx.ex.getRequestURI().getRawQuery();
        return ctx.path + (q == null ? "" : "?" + q);
    }

    public static Entry get(Ctx ctx) {
        Entry e = MAP.get(key(ctx));
        if (e == null) return null;
        if (e.until < System.currentTimeMillis()) { MAP.remove(key(ctx)); return null; }
        return e;
    }

    public static void put(Ctx ctx, String type, byte[] body) {
        if (MAP.size() > 500) MAP.clear();
        MAP.put(key(ctx), new Entry(body, type, System.currentTimeMillis() + ttlSeconds * 1000L));
    }

    public static void clear() { MAP.clear(); }

    public static void setTtl(int s) { ttlSeconds = Math.max(0, Math.min(600, s)); }
    public static int size() { return MAP.size(); }
}
