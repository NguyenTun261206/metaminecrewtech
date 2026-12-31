package vn.metamindcrew.service;

import com.sun.net.httpserver.HttpExchange;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.security.AuthUser;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/**
 * Đẩy sự kiện thời gian thực (Server-Sent Events): tin chat mới, thông báo mới.
 * Trình duyệt mở 1 kết nối /api/live?t=VÉ (vé 60 giây lấy từ POST /api/live/ticket, vì EventSource không gửi được header),
 * máy chủ báo "có tin mới ở kênh X" rồi trình duyệt tự tải tin như cũ. Mất kết nối thì giao diện quay về hỏi định kỳ.
 */
public final class LiveBus {
    private LiveBus() {}

    static final class Sub {
        final AuthUser user;
        final BlockingQueue<String> q = new LinkedBlockingQueue<>(500);
        Sub(AuthUser u) { this.user = u; }
    }

    private static final Set<Sub> SUBS = ConcurrentHashMap.newKeySet();
    private static final Map<String, Object[]> TICKETS = new ConcurrentHashMap<>();
    private static final SecureRandom RNG = new SecureRandom();

    public static String ticket(AuthUser u) {
        long now = System.currentTimeMillis();
        TICKETS.entrySet().removeIf(e -> (long) e.getValue()[1] < now);
        byte[] b = new byte[24];
        RNG.nextBytes(b);
        String t = HexFormat.of().formatHex(b);
        TICKETS.put(t, new Object[]{u, now + 60_000});
        return t;
    }

    public static int connections() { return SUBS.size(); }

    static void offer(Sub s, String event, Object data) {
        String line = "event: " + event + "\ndata: " + Json.write(data) + "\n\n";
        if (!s.q.offer(line)) { s.q.clear(); s.q.offer("event: resync\ndata: {}\n\n"); }
    }

    /** Có tin mới trong kênh: báo cho người đang kết nối và có quyền vào kênh đó. */
    public static void chat(long channelId, long messageId) {
        if (SUBS.isEmpty()) return;
        Thread.ofVirtual().start(() -> {
            try {
                Map<String, Object> ch = Database.queryOne("SELECT id, slug, kind, group_id FROM chat_channels WHERE id = ?", channelId);
                if (ch == null) return;
                Map<String, Object> data = Map.of("channel", ch.get("slug"), "id", messageId);
                Map<Long, Boolean> seen = new HashMap<>();
                for (Sub s : SUBS) {
                    Boolean ok = seen.computeIfAbsent(s.user.id(), k -> CommunityService.canAccess(s.user, ch));
                    if (ok) offer(s, "chat", data);
                }
            } catch (Exception ignored) { }
        });
    }

    /** Tin riêng trong kênh (trợ lý AI trả lời riêng): chỉ báo cho người đó. */
    public static void chatFor(long userId, long channelId, long messageId) {
        if (SUBS.isEmpty()) return;
        Map<String, Object> ch = Database.queryOne("SELECT slug FROM chat_channels WHERE id = ?", channelId);
        if (ch == null) return;
        for (Sub s : SUBS) if (s.user.id() == userId) offer(s, "chat", Map.of("channel", ch.get("slug"), "id", messageId));
    }

    /** Thông báo mới cho một người (chuông cập nhật ngay). */
    public static void noti(long userId, Map<String, Object> data) {
        for (Sub s : SUBS) if (s.user.id() == userId) offer(s, "noti", data);
    }

    /** Giữ kết nối tối đa 10 phút (trình duyệt tự nối lại), gửi nhịp 25 giây để proxy không cắt. */
    public static void stream(HttpExchange ex, String ticket) throws IOException {
        Object[] t = ticket == null ? null : TICKETS.remove(ticket);
        if (t == null || (long) t[1] < System.currentTimeMillis()) {
            byte[] b = "{\"error\":\"Vé kết nối không hợp lệ\",\"status\":401}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            ex.sendResponseHeaders(401, b.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(b); }
            return;
        }
        AuthUser u = (AuthUser) t[0];
        long mine = SUBS.stream().filter(s -> s.user.id() == u.id()).count();
        if (mine >= 6) SUBS.stream().filter(s -> s.user.id() == u.id()).findFirst().ifPresent(s -> s.q.offer("CLOSE"));
        Sub sub = new Sub(u);
        SUBS.add(sub);
        var h = ex.getResponseHeaders();
        h.set("Content-Type", "text/event-stream; charset=utf-8");
        h.set("Cache-Control", "no-cache, no-transform");
        h.set("X-Accel-Buffering", "no");
        ex.sendResponseHeaders(200, 0);
        long end = System.currentTimeMillis() + 10 * 60_000;
        try (OutputStream os = ex.getResponseBody()) {
            os.write(("retry: 3000\nevent: hello\ndata: {\"ok\":true}\n\n").getBytes(StandardCharsets.UTF_8));
            os.flush();
            while (System.currentTimeMillis() < end) {
                String line = sub.q.poll(25, TimeUnit.SECONDS);
                if ("CLOSE".equals(line)) break;
                os.write((line == null ? ": ping\n\n" : line).getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
        } catch (IOException | InterruptedException ignored) {
        } finally {
            SUBS.remove(sub);
        }
    }
}
