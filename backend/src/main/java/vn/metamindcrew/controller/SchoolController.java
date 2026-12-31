package vn.metamindcrew.controller;

import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.EmailCampaignService;
import vn.metamindcrew.service.SchoolService;

import java.util.Map;

/** Danh mục trường (tìm, chuẩn hóa, quản trị) và gửi email cho thành viên. */
public final class SchoolController {
    static final RateLimiter SEARCH_LIMIT = new RateLimiter(240, 60_000L);

    private SchoolController() {}

    public static void register(Router r) {
        r.get("/api/schools", ctx -> {
            SEARCH_LIMIT.check("sch:" + ctx.clientIp(), "Bạn tìm quá nhanh, chờ một chút nhé");
            return Map.of("items", SchoolService.search(ctx.q("q"), ctx.q("province"), ctx.qInt("limit", 12, 1, 50)));
        });
        r.get("/api/schools/resolve", ctx -> {
            SEARCH_LIMIT.check("sch:" + ctx.clientIp(), "Bạn tìm quá nhanh, chờ một chút nhé");
            String n = ctx.q("name");
            if (n == null || n.isBlank()) throw ApiException.badRequest("Thiếu tên trường");
            return SchoolService.resolve(n.length() > 160 ? n.substring(0, 160) : n);
        });

        // ---- Quản trị danh mục (Kiểm tra dữ liệu) ----
        r.get("/api/admin/schools", ctx -> {
            ctx.requirePermission("DATA_CHECK");
            return SchoolService.adminList(ctx.q("status"), ctx.q("q"), ctx.q("province"), ctx.qInt("page", 1, 1, 1000));
        });
        r.get("/api/admin/schools/duplicates", ctx -> {
            ctx.requirePermission("DATA_CHECK");
            return Map.of("items", SchoolService.duplicateSuggestions());
        });
        r.post("/api/admin/schools", ctx -> {
            AuthUser u = ctx.requirePermission("DATA_CHECK");
            long id = SchoolService.save(null, ctx.str("name"), ctx.str("code"), ctx.str("shortNames"), ctx.str("province"), ctx.str("kind"), ctx.str("status"), u.id());
            AuditService.action(ctx, "SCHOOL_CREATE", "SCHOOL", id, "Thêm trường " + ctx.str("name"));
            ctx.status = 201;
            return Map.of("ok", true, "id", id);
        });
        r.put("/api/admin/schools/{id}", ctx -> {
            AuthUser u = ctx.requirePermission("DATA_CHECK");
            SchoolService.save(ctx.idParam(), ctx.str("name"), ctx.str("code"), ctx.str("shortNames"), ctx.str("province"), ctx.str("kind"), ctx.str("status"), u.id());
            AuditService.action(ctx, "SCHOOL_UPDATE", "SCHOOL", ctx.idParam(), "Sửa trường " + ctx.str("name"));
            return Map.of("ok", true);
        });
        r.post("/api/admin/schools/{id}/merge", ctx -> {
            ctx.requirePermission("DATA_CHECK");
            Integer target = ctx.integer("targetId");
            if (target == null) throw ApiException.badRequest("Chọn trường đích");
            int n = SchoolService.merge(ctx.idParam(), target);
            AuditService.action(ctx, "SCHOOL_MERGE", "SCHOOL", ctx.idParam(), "Gộp trường #" + ctx.idParam() + " vào #" + target + " (" + n + " hồ sơ)");
            return Map.of("ok", true, "updated", n);
        });
        r.delete("/api/admin/schools/{id}", ctx -> {
            ctx.requirePermission("DATA_CHECK");
            SchoolService.deleteUnused(ctx.idParam());
            AuditService.action(ctx, "SCHOOL_DELETE", "SCHOOL", ctx.idParam(), "Xóa trường #" + ctx.idParam());
            return Map.of("ok", true);
        });
        r.post("/api/admin/schools/normalize", ctx -> {
            ctx.requirePermission("DATA_CHECK");
            int n = SchoolService.normalizeExisting();
            return Map.of("ok", true, "updated", n);
        });

        // ---- Gửi email cho thành viên ----
        r.get("/api/admin/email/preview", ctx -> {
            ctx.requirePermission("STAFF_MANAGEMENT");
            return EmailCampaignService.preview(ctx.q("audience"));
        });
        r.get("/api/admin/email/history", ctx -> {
            ctx.requirePermission("STAFF_MANAGEMENT");
            return Map.of("items", EmailCampaignService.history());
        });
        r.post("/api/admin/email/send", ctx -> {
            AuthUser u = ctx.requirePermission("STAFF_MANAGEMENT");
            Map<String, Object> res = EmailCampaignService.send(ctx.str("audience"), ctx.str("subject"), ctx.str("body"), ctx.str("audienceLabel"), u.id());
            AuditService.action(ctx, "EMAIL_CAMPAIGN", "EMAIL", ((Number) res.get("id")).longValue(), "Gửi email \"" + ctx.str("subject") + "\" tới " + res.get("recipients") + " người");
            return res;
        });
    }
}
