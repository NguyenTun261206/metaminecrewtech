package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.service.*;

import java.util.*;

/**
 * Thành viên tự đăng dự án. Dự án mới ở trạng thái CHỜ DUYỆT (chưa hiện công khai) cho tới khi Admin/Leader duyệt.
 * Người đăng là trưởng dự án (leader_user_id): quản lý bảng việc, duyệt người xin tham gia như Admin.
 * Sửa dự án đã đăng: bản sửa lưu thành "bản nháp chờ duyệt", trang công khai vẫn hiện bản cũ cho tới khi được duyệt.
 */
public final class ProjectController {
    static final RateLimiter SUBMIT_LIMIT = new RateLimiter(10, 60 * 60_000L);
    static final String[] FIELDS = {"title", "category", "year", "description", "content", "imageUrl", "links", "status", "recruiting", "members"};

    private ProjectController() {}

    public static void register(Router r) {
        r.get("/api/me/projects", ProjectController::mine);
        r.post("/api/me/projects", ctx -> { EmailVerifyService.require(ctx.requireUser(), "đăng dự án"); return submit(ctx, null); });
        r.put("/api/me/projects/{id}", ctx -> { EmailVerifyService.require(ctx.requireUser(), "sửa dự án"); return submit(ctx, ctx.idParam()); });
        r.delete("/api/me/projects/{id}", ProjectController::withdraw);
        r.get("/api/admin/projects/review", ProjectController::reviewList);
        r.post("/api/admin/projects/{id}/review", ProjectController::review);
    }

    static Object mine(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        List<Map<String, Object>> own = Database.query("SELECT p.id, p.title, p.category, p.year, p.description, p.content, p.image_url, p.links, p.status, p.recruiting, p.slug, " +
                "p.is_published, p.review_status, p.review_note, p.draft IS NOT NULL AS has_draft, p.draft, p.submitted_at, p.updated_at, " +
                "(SELECT COUNT(*) FROM project_join_requests j WHERE j.project_id = p.id AND j.status = 'PENDING') AS join_pending, " +
                "(SELECT ROUND(100.0 * COUNT(*) FILTER (WHERE t.status = 'DONE') / NULLIF(COUNT(*), 0)) FROM project_tasks t WHERE t.project_id = p.id) AS progress " +
                "FROM projects p WHERE p.leader_user_id = ? ORDER BY p.id DESC", u.id());
        PublicController.attachProjectMembers(own);
        List<Map<String, Object>> joined = Database.query("SELECT DISTINCT p.id, p.title, p.slug, p.image_url, p.status, pm.responsibility FROM projects p " +
                "JOIN project_members pm ON pm.project_id = p.id JOIN members m ON m.id = pm.member_id " +
                "WHERE m.user_id = ? AND p.is_published AND (p.leader_user_id IS NULL OR p.leader_user_id <> ?) ORDER BY p.id DESC", u.id(), u.id());
        List<Map<String, Object>> requests = Database.query("SELECT j.id, j.status, j.created_at, p.title, p.slug FROM project_join_requests j JOIN projects p ON p.id = j.project_id " +
                "WHERE j.user_id = ? ORDER BY j.id DESC LIMIT 20", u.id());
        return Map.of("own", own, "joined", joined, "requests", requests, "categories", PublicController.CATEGORIES);
    }

    /** Kiểm tra và chuẩn hóa nội dung gửi lên (dùng cho cả tạo mới và bản nháp). */
    static ObjectNode clean(JsonNode b, AuthUser u, boolean create) {
        ObjectNode o = Json.obj();
        String title = b.path("title").asText("").trim();
        if (create || b.has("title")) {
            if (title.length() < 4 || title.length() > 200) throw ApiException.badRequest("Tên dự án 4–200 ký tự");
            o.put("title", title);
        }
        String cat = b.path("category").asText("");
        if (create || b.has("category")) {
            if (!PublicController.CATEGORIES.containsKey(cat)) throw ApiException.badRequest("Chọn lĩnh vực của dự án");
            o.put("category", cat);
        }
        if (b.has("year") && !b.path("year").isNull() && !b.path("year").asText().isBlank()) {
            int y = b.path("year").asInt(0);
            if (y < 2000 || y > 2100) throw ApiException.badRequest("Năm không hợp lệ");
            o.put("year", y);
        }
        String desc = b.path("description").asText("").trim();
        if (create && desc.length() < 20) throw ApiException.badRequest("Mô tả ngắn cần ít nhất 20 ký tự để mọi người hiểu dự án");
        if (desc.length() > 600) throw ApiException.badRequest("Mô tả ngắn tối đa 600 ký tự");
        if (b.has("description")) o.put("description", desc);
        if (b.has("content")) {
            String c = b.path("content").asText("").trim();
            if (c.length() > 20000) throw ApiException.badRequest("Mô tả chi tiết tối đa 20.000 ký tự");
            o.put("content", c);
        }
        if (b.has("imageUrl")) {
            String img = b.path("imageUrl").asText("").trim();
            if (!img.isEmpty() && !img.matches("^/api/media/\\d+$") && !img.matches("^https://[^\\s\"'<>]{5,500}$")) throw ApiException.badRequest("Ảnh dự án không hợp lệ");
            o.put("imageUrl", img);
        }
        if (b.has("links")) o.set("links", b.get("links"));
        if (b.has("status")) o.put("status", b.path("status").asText("DOING"));
        if (b.has("recruiting")) o.put("recruiting", b.path("recruiting").asBoolean(true));
        // Người tham gia: luôn có người đăng ở đầu danh sách
        var members = o.putArray("members");
        Set<String> seen = new HashSet<>();
        Map<String, Object> me = Database.queryOne("SELECT u.full_name, m.slug, u.avatar_url FROM users u LEFT JOIN members m ON m.user_id = u.id WHERE u.id = ? LIMIT 1", u.id());
        String myName = (String) me.get("fullName");
        String myRole = null;
        for (JsonNode m : b.path("members")) if (myName.equalsIgnoreCase(m.path("memberName").asText("").trim())) myRole = m.path("responsibility").asText("");
        var first = members.addObject();
        first.put("memberName", myName);
        first.put("responsibility", myRole == null || myRole.isBlank() ? "Trưởng dự án" : myRole);
        if (me.get("slug") != null) first.put("slug", (String) me.get("slug"));
        seen.add(myName.toLowerCase(Locale.ROOT));
        for (JsonNode m : b.path("members")) {
            String n = m.path("memberName").asText("").trim();
            if (n.isEmpty() || !seen.add(n.toLowerCase(Locale.ROOT))) continue;
            var x = members.addObject();
            x.put("memberName", n.length() > 120 ? n.substring(0, 120) : n);
            x.put("responsibility", m.path("responsibility").asText(""));
            if (members.size() >= 30) break;
        }
        // Bộ lọc nội dung (từ cấm, quảng cáo, lừa đảo)
        String flag = AiAssist.moderate(o.path("title").asText(title), desc + "\n" + o.path("content").asText(""), u);
        if (flag != null) o.put("_flag", flag);
        return o;
    }

    static void apply(long pid, JsonNode d) {
        Database.update("UPDATE projects SET title = COALESCE(?, title), category = COALESCE(?, category), year = COALESCE(?, year), description = COALESCE(?, description), " +
                        "image_url = CASE WHEN ? THEN NULLIF(?, '') ELSE image_url END, updated_at = NOW() WHERE id = ?",
                d.has("title") ? d.path("title").asText() : null, d.has("category") ? d.path("category").asText() : null,
                d.has("year") ? d.path("year").asInt() : null, d.has("description") ? d.path("description").asText() : null,
                d.has("imageUrl"), d.path("imageUrl").asText(""), pid);
        ContentAdminController.saveProjectExtras(d, pid);
        ContentAdminController.writeMembers(pid, d.get("members"));
    }

    static Object submit(Ctx ctx, Long id) {
        AuthUser u = ctx.requireUser();
        SUBMIT_LIMIT.check("prj:" + u.id(), "Bạn gửi dự án quá nhiều lần trong 1 giờ, thử lại sau");
        ObjectNode d = clean(ctx.body(), u, id == null);
        String flag = d.has("_flag") ? d.remove("_flag").asText() : null;
        boolean staff = u.isStaff() && flag == null && vn.metamindcrew.security.Permissions.allowed(u, "PROJECT_REVIEW");
        if (id == null) {
            if (Database.count("SELECT COUNT(*) FROM projects WHERE leader_user_id = ? AND review_status = 'PENDING'", u.id()) >= 3)
                throw ApiException.badRequest("Bạn đang có 3 dự án chờ duyệt. Chờ duyệt xong rồi đăng thêm nhé.");
            long pid = Database.tx(() -> {
                long p = Database.insert("INSERT INTO projects(title, category, is_published, sort_order, leader_user_id, submitted_by, review_status, submitted_at) VALUES (?,?,?, 50, ?, ?, ?, NOW())",
                        d.path("title").asText(), d.path("category").asText(), staff, u.id(), u.id(), staff ? "APPROVED" : "PENDING");
                apply(p, d);
                return p;
            });
            AuditService.action(ctx, "PROJECT_SUBMIT", "PROJECT", pid, "Thành viên đăng dự án \"" + d.path("title").asText() + "\"");
            if (!staff) NotificationService.notifyMany(NotificationService.moderatorsFor(u.id()), "MOD",
                    (flag != null ? "Bộ lọc giữ lại dự án của " : "Dự án mới chờ duyệt từ ") + u.fullName(), d.path("title").asText(), "admin/du-an.html#cho-duyet", u.id());
            ctx.status = 201;
            return Map.of("id", pid, "status", staff ? "APPROVED" : "PENDING", "message", staff ? "Đã đăng dự án."
                    : "Đã gửi dự án. Admin/Leader duyệt xong dự án sẽ hiện ở trang Dự án" + (flag != null ? " (bộ lọc thấy cần xem lại: " + flag + ")" : "") + ".");
        }
        Map<String, Object> p = Database.queryOne("SELECT id, title, is_published, review_status FROM projects WHERE id = ? AND leader_user_id = ?", id, u.id());
        if (p == null) throw ApiException.notFound("dự án của bạn");
        boolean published = Boolean.TRUE.equals(p.get("isPublished"));
        if (staff) {
            Database.tx(() -> { apply(id, d); Database.update("UPDATE projects SET draft = NULL WHERE id = ?", id); return null; });
            return Map.of("ok", true, "status", "APPROVED", "message", "Đã cập nhật dự án.");
        }
        if (!published) {
            // Chưa đăng: sửa thẳng rồi gửi duyệt lại
            Database.tx(() -> { apply(id, d); Database.update("UPDATE projects SET review_status = 'PENDING', review_note = NULL, submitted_at = NOW() WHERE id = ?", id); return null; });
        } else {
            Database.update("UPDATE projects SET draft = ?::jsonb, review_status = 'PENDING', review_note = NULL, submitted_at = NOW() WHERE id = ?", d.toString(), id);
        }
        AuditService.action(ctx, "PROJECT_EDIT_SUBMIT", "PROJECT", id, "Gửi bản sửa dự án \"" + p.get("title") + "\"");
        NotificationService.notifyMany(NotificationService.moderatorsFor(u.id()), "MOD", "Bản sửa dự án chờ duyệt từ " + u.fullName(), (String) p.get("title"), "admin/du-an.html#cho-duyet", u.id());
        return Map.of("ok", true, "status", "PENDING", "message", published
                ? "Đã gửi bản sửa. Trang công khai vẫn hiện bản cũ cho tới khi được duyệt."
                : "Đã cập nhật và gửi duyệt lại.");
    }

    static Object withdraw(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> p = Database.queryOne("SELECT title, is_published, draft IS NOT NULL AS has_draft FROM projects WHERE id = ? AND leader_user_id = ?", ctx.idParam(), u.id());
        if (p == null) throw ApiException.notFound("dự án của bạn");
        if (Boolean.TRUE.equals(p.get("isPublished"))) {
            if (!Boolean.TRUE.equals(p.get("hasDraft"))) throw ApiException.badRequest("Dự án đã đăng công khai. Muốn gỡ, nhắn Admin ở trang Tài khoản › Tin nhắn.");
            Database.update("UPDATE projects SET draft = NULL, review_status = 'APPROVED' WHERE id = ?", ctx.idParam());
            return Map.of("ok", true, "message", "Đã hủy bản sửa đang chờ duyệt.");
        }
        Database.update("DELETE FROM projects WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "PROJECT_WITHDRAW", "PROJECT", ctx.idParam(), "Rút dự án \"" + p.get("title") + "\"");
        return Map.of("ok", true, "message", "Đã rút dự án.");
    }

    static Object reviewList(Ctx ctx) {
        ctx.requirePermission("PROJECT_REVIEW");
        List<Map<String, Object>> rows = Database.query("SELECT p.id, p.title, p.category, p.year, p.description, p.content, p.image_url, p.links, p.status, p.is_published, p.draft, " +
                "p.submitted_at, p.review_status, u.full_name AS owner_name, u.username AS owner_username, u.school AS owner_school FROM projects p LEFT JOIN users u ON u.id = p.leader_user_id " +
                "WHERE p.review_status = 'PENDING' ORDER BY p.submitted_at NULLS LAST, p.id");
        PublicController.attachProjectMembers(rows);
        return Map.of("items", rows);
    }

    static Object review(Ctx ctx) {
        AuthUser by = ctx.requirePermission("PROJECT_REVIEW");
        long id = ctx.idParam();
        String action = ctx.required("action", "hành động");
        String note = ctx.maxLen("note", "Góp ý", 500);
        Map<String, Object> p = Database.queryOne("SELECT title, is_published, draft::text AS draft, leader_user_id, review_status FROM projects WHERE id = ?", id);
        if (p == null) throw ApiException.notFound("dự án");
        if (!"PENDING".equals(p.get("reviewStatus"))) throw ApiException.badRequest("Dự án không còn chờ duyệt");
        boolean isEdit = Boolean.TRUE.equals(p.get("isPublished")) && p.get("draft") != null;
        String msg;
        if ("approve".equals(action)) {
            Database.tx(() -> {
                if (isEdit) apply(id, Json.parse((String) p.get("draft")));
                Database.update("UPDATE projects SET is_published = TRUE, review_status = 'APPROVED', review_note = ?, draft = NULL, updated_at = NOW() WHERE id = ?", note, id);
                return null;
            });
            msg = isEdit ? "Bản sửa dự án \"" + p.get("title") + "\" đã được duyệt" : "Dự án \"" + p.get("title") + "\" đã được duyệt và hiện ở trang Dự án";
        } else if ("reject".equals(action)) {
            if (note == null || note.isBlank()) throw ApiException.badRequest("Ghi góp ý để người đăng biết cần sửa gì");
            if (isEdit) Database.update("UPDATE projects SET draft = NULL, review_status = 'APPROVED', review_note = ? WHERE id = ?", note, id);
            else Database.update("UPDATE projects SET review_status = 'REJECTED', review_note = ? WHERE id = ?", note, id);
            msg = (isEdit ? "Bản sửa dự án \"" : "Dự án \"") + p.get("title") + "\" cần chỉnh sửa";
        } else throw ApiException.badRequest("Hành động không hợp lệ");
        AuditService.action(ctx, "PROJECT_REVIEW", "PROJECT", id, ("approve".equals(action) ? "Duyệt " : "Trả lại ") + (isEdit ? "bản sửa " : "") + "dự án \"" + p.get("title") + "\"" + (note == null ? "" : ": " + note));
        if (p.get("leaderUserId") != null)
            NotificationService.notify(((Number) p.get("leaderUserId")).longValue(), "PROJECT", msg, note, "tai-khoan.html#du-an", by.id());
        return Map.of("ok", true);
    }
}
