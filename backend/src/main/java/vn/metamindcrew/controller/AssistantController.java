package vn.metamindcrew.controller;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.service.AssistantService;
import vn.metamindcrew.service.AuditService;

import java.util.Map;

/** Phản hồi 👍/👎 cho trợ lý và bộ câu hỏi thường gặp do Admin soạn. */
public final class AssistantController {
    static final RateLimiter FB_LIMIT = new RateLimiter(30, 10 * 60_000L);

    private AssistantController() {}

    /**
     * "Gặp người thật": chuyển câu hỏi trợ lý chưa trả lời được cho ban điều phối (mục Tin nhắn gửi Admin).
     * Đã đăng nhập: câu trả lời về mục Tin nhắn với Admin. Khách: cần tên và email để được liên hệ lại.
     */
    static Object handoff(Ctx ctx) {
        HANDOFF_LIMIT.check("handoff:" + ctx.clientIp(), "Bạn đã gửi nhiều yêu cầu, vui lòng đợi ban điều phối trả lời");
        String q = ctx.str("question");
        if (q == null || q.trim().length() < 5) throw ApiException.badRequest("Viết rõ câu hỏi (ít nhất 5 ký tự)");
        if (q.length() > 1500) throw ApiException.badRequest("Câu hỏi tối đa 1.500 ký tự");
        StringBuilder transcript = new StringBuilder();
        var h = ctx.body().path("history");
        if (h.isArray()) for (int i = Math.max(0, h.size() - 6); i < h.size(); i++) {
            String t = h.get(i).path("text").asText("").trim();
            if (t.isEmpty()) continue;
            transcript.append("\n").append("assistant".equals(h.get(i).path("role").asText()) || "bot".equals(h.get(i).path("role").asText()) ? "Trợ lý: " : "Hỏi: ")
                    .append(t.length() > 300 ? t.substring(0, 300) + "…" : t);
        }
        String content = "[Từ khung trợ lý] " + q.trim() + (transcript.length() > 0 ? "\n\nTrò chuyện trước đó:" + transcript : "");
        if (content.length() > 2000) content = content.substring(0, 2000);
        AuthUser u = ctx.user;
        String name, title = null, avatar = null;
        Long uid = null;
        if (u != null) {
            Map<String, Object> me = Database.queryOne("SELECT full_name, title, avatar_url FROM users WHERE id = ?", u.id());
            name = (String) me.get("fullName"); title = (String) me.get("title"); avatar = (String) me.get("avatarUrl"); uid = u.id();
        } else {
            String gn = ctx.str("name"), email = ctx.str("email");
            if (gn == null || gn.trim().length() < 2 || gn.length() > 80) throw ApiException.badRequest("Cho biết tên của bạn");
            if (email == null || !email.trim().matches("^[^@\\s]{1,64}@[^@\\s]{1,120}\\.[a-zA-Z]{2,}$")) throw ApiException.badRequest("Email chưa đúng, ban điều phối cần email để trả lời bạn");
            name = gn.trim() + " (khách)"; title = email.trim().toLowerCase();
        }
        Database.update("INSERT INTO admin_messages(sender_id, sender_name, sender_title, sender_avatar, content) VALUES (?,?,?,?,?)", uid, name, title, avatar, content);
        vn.metamindcrew.service.NotificationService.notifyMany(vn.metamindcrew.service.NotificationService.admins(), "MESSAGE", name + " cần ban điều phối hỗ trợ",
                vn.metamindcrew.service.NotificationService.snippet(q.trim(), 140), "admin/tin-nhan.html", uid);
        AuditService.action(ctx, "ASSISTANT_HANDOFF", "MESSAGE", null, Map.of(), "Chuyển câu hỏi từ trợ lý cho ban điều phối");
        return Map.of("ok", true, "message", u != null ? "Đã chuyển cho ban điều phối. Câu trả lời sẽ về Tài khoản của tôi › Tin nhắn với Admin." : "Đã chuyển cho ban điều phối, họ sẽ trả lời qua email " + title + ".");
    }

    static final RateLimiter HANDOFF_LIMIT = new RateLimiter(5, 60 * 60_000L);

    public static void register(Router r) {
        r.post("/api/assistant/handoff", AssistantController::handoff);
        r.post("/api/assistant/feedback", ctx -> {
            FB_LIMIT.check("afb:" + ctx.clientIp(), "Bạn gửi phản hồi quá nhanh");
            AssistantService.feedback(ctx.str("question"), ctx.str("answer"), Boolean.TRUE.equals(ctx.bool("helpful")), ctx.str("note"), ctx.str("engine"), ctx.user);
            return Map.of("ok", true);
        });
        r.get("/api/admin/assistant/faq", ctx -> {
            ctx.requirePermission("AI_CONFIG");
            return Map.of("items", Database.query("SELECT id, question, answer, keywords, link, enabled, hits, updated_at FROM assistant_faq ORDER BY enabled DESC, hits DESC, id DESC"));
        });
        r.post("/api/admin/assistant/faq", ctx -> saveFaq(ctx, null));
        r.put("/api/admin/assistant/faq/{id}", ctx -> saveFaq(ctx, ctx.idParam()));
        r.delete("/api/admin/assistant/faq/{id}", ctx -> {
            ctx.requirePermission("AI_CONFIG");
            Database.update("DELETE FROM assistant_faq WHERE id = ?", ctx.idParam());
            AuditService.action(ctx, "ASSISTANT_FAQ_DELETE", "ASSISTANT_FAQ", ctx.idParam(), "Xóa câu hỏi thường gặp #" + ctx.idParam());
            return Map.of("ok", true);
        });
        r.get("/api/admin/assistant/feedback", ctx -> {
            ctx.requirePermission("AI_CHECK");
            return Map.of("items", Database.query("SELECT f.id, f.question, f.answer, f.helpful, f.note, f.engine, f.handled, f.created_at, u.full_name AS user_name FROM assistant_feedback f " +
                            "LEFT JOIN users u ON u.id = f.user_id WHERE (? OR NOT f.handled) ORDER BY f.helpful, f.id DESC LIMIT 100", "all".equals(ctx.q("scope"))),
                    "stats", Database.queryOne("SELECT COUNT(*) FILTER (WHERE helpful) AS up, COUNT(*) FILTER (WHERE NOT helpful) AS down FROM assistant_feedback WHERE created_at > NOW() - INTERVAL '30 days'"));
        });
        r.post("/api/admin/assistant/feedback/{id}/handled", ctx -> {
            ctx.requirePermission("AI_CHECK");
            Database.update("UPDATE assistant_feedback SET handled = TRUE WHERE id = ?", ctx.idParam());
            return Map.of("ok", true);
        });
    }

    static Object saveFaq(Ctx ctx, Long id) {
        AuthUser u = ctx.requirePermission("AI_CONFIG");
        String q = ctx.required("question", "câu hỏi").trim();
        String a = ctx.required("answer", "câu trả lời").trim();
        if (q.length() > 300) throw ApiException.badRequest("Câu hỏi tối đa 300 ký tự");
        if (a.length() > 3000) throw ApiException.badRequest("Câu trả lời tối đa 3.000 ký tự");
        String link = ctx.maxLen("link", "Đường dẫn", 300);
        if (link != null && !link.isBlank() && !link.matches("^(https://\\S+|[\\w\\-/.]+\\.html([#?][\\w\\-=&#]*)?|[\\w\\-]+/[\\w\\-]+)$")) throw ApiException.badRequest("Đường dẫn phải là trang trong web (vd su-kien.html) hoặc https://…");
        Boolean en = ctx.bool("enabled");
        long fid;
        if (id == null) {
            fid = Database.insert("INSERT INTO assistant_faq(question, answer, keywords, link, enabled, created_by) VALUES (?,?,?,?, COALESCE(?, TRUE), ?)",
                    q, a, ctx.maxLen("keywords", "Từ khóa", 300), link == null || link.isBlank() ? null : link, en, u.id());
            ctx.status = 201;
        } else {
            fid = id;
            if (Database.update("UPDATE assistant_faq SET question = ?, answer = ?, keywords = ?, link = ?, enabled = COALESCE(?, enabled), updated_at = NOW() WHERE id = ?",
                    q, a, ctx.maxLen("keywords", "Từ khóa", 300), link == null || link.isBlank() ? null : link, en, id) == 0) throw ApiException.notFound("câu hỏi");
        }
        Long fb = ctx.integer("fromFeedback") == null ? null : ctx.integer("fromFeedback").longValue();
        if (fb != null) Database.update("UPDATE assistant_feedback SET handled = TRUE WHERE id = ?", fb);
        AuditService.action(ctx, id == null ? "ASSISTANT_FAQ_CREATE" : "ASSISTANT_FAQ_UPDATE", "ASSISTANT_FAQ", fid, (id == null ? "Thêm" : "Sửa") + " câu hỏi thường gặp: " + q);
        return Map.of("ok", true, "id", fid);
    }
}
