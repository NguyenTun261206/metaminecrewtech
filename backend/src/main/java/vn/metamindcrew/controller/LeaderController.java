package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.service.AiAssist;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.CommunityService;
import vn.metamindcrew.service.NotificationService;
import vn.metamindcrew.util.Xlsx;

import java.time.LocalDate;
import java.util.*;

/**
 * Không gian Leader:
 *  - Hàng chờ: bài cộng đồng chờ duyệt / tự ẩn, báo cáo vi phạm (trong phạm vi), hồ sơ công khai chờ duyệt (dùng API sẵn có).
 *  - Nhóm: Admin lập nhóm và giao Leader; Leader quản lý thành viên, giao việc, gửi thông báo cho nhóm mình.
 */
public final class LeaderController {
    private LeaderController() {}

    public static void register(Router r) {
        r.get("/api/leader/overview", LeaderController::overview);
        r.get("/api/leader/queue/posts", LeaderController::queuePosts);
        r.post("/api/leader/posts/{id}/approve", ctx -> moderate(ctx, "approve"));
        r.post("/api/leader/posts/{id}/revision", ctx -> moderate(ctx, "revision"));
        r.post("/api/leader/posts/{id}/hide", ctx -> moderate(ctx, "hide"));
        r.post("/api/leader/posts/{id}/restore", ctx -> moderate(ctx, "restore"));
        r.post("/api/leader/posts/{id}/pin", ctx -> moderate(ctx, "pin"));
        r.get("/api/leader/queue/reports", LeaderController::queueReports);
        r.post("/api/leader/reports/resolve", LeaderController::resolveReport);

        r.get("/api/leader/groups", LeaderController::groups);
        r.get("/api/leader/leaders", LeaderController::leaders);
        r.post("/api/admin/groups", LeaderController::createGroup);
        r.put("/api/admin/groups/{id}", LeaderController::updateGroup);
        r.delete("/api/admin/groups/{id}", LeaderController::deleteGroup);
        r.get("/api/leader/users", LeaderController::searchUsers);
        r.get("/api/leader/groups/{id}/members", LeaderController::members);
        r.get("/api/leader/groups/{id}/members/export", LeaderController::exportMembers);
        r.post("/api/leader/groups/{id}/members", LeaderController::addMember);
        r.delete("/api/leader/groups/{id}/members/{uid}", LeaderController::removeMember);
        r.get("/api/leader/groups/{id}/tasks", LeaderController::tasks);
        r.post("/api/leader/groups/{id}/tasks", LeaderController::createTask);
        r.put("/api/leader/tasks/{id}", LeaderController::updateTask);
        r.delete("/api/leader/tasks/{id}", LeaderController::deleteTask);
        r.post("/api/leader/groups/{id}/announce", LeaderController::announce);
        r.get("/api/me/tasks", LeaderController::myTasks);
        r.post("/api/leader/groups/{id}/attendance", LeaderController::openAttendance);
        r.get("/api/leader/groups/{id}/attendance", LeaderController::attendance);
        r.post("/api/leader/attendance/{id}/close", LeaderController::closeAttendance);
        r.get("/api/me/attendance", LeaderController::myAttendance);
        r.post("/api/attendance/{id}/check", LeaderController::checkIn);
        r.get("/api/leader/groups/{id}/weekly-report", LeaderController::weeklyReport);
        r.post("/api/leader/groups/{id}/weekly-report/send", LeaderController::sendWeeklyReport);
        r.post("/api/leader/posts/{id}/ai-review", ctx -> { ctx.requirePermission("COMMUNITY_MODERATE"); return AiAssist.reviewPost(ctx.idParam(), ctx.user); });
    }

    static String groupFilter(AuthUser u, String alias, List<Object> args) {
        if (u.isAdmin()) return "";
        args.add(u.id());
        return " AND " + alias + ".leader_id = ?";
    }

    static Object overview(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        List<Object> a1 = new ArrayList<>();
        String s1 = CommunityService.scopeSql(u, "p.author_id", a1);
        long pending = Database.count("SELECT COUNT(*) FROM community_posts p WHERE p.status IN ('PENDING','HIDDEN')" + s1, a1.toArray());
        List<Object> a2 = new ArrayList<>();
        String s2 = CommunityService.scopeSql(u, "COALESCE(p.author_id, c.author_id, m.user_id)", a2);
        long reports = Database.count("SELECT COUNT(DISTINCT (r.target_type, r.target_id)) FROM content_reports r " +
                "LEFT JOIN community_posts p ON r.target_type = 'POST' AND p.id = r.target_id " +
                "LEFT JOIN community_comments c ON r.target_type = 'COMMENT' AND c.id = r.target_id " +
                "LEFT JOIN chat_messages m ON r.target_type = 'MESSAGE' AND m.id = r.target_id " +
                "WHERE r.status = 'OPEN'" + s2, a2.toArray());
        long profiles = ctx.can("PROFILE_REVIEW") ? Database.count("SELECT COUNT(*) FROM profile_requests WHERE status = 'PENDING'") : 0;
        List<Object> a3 = new ArrayList<>();
        String gf = groupFilter(u, "g", a3);
        long members = Database.count("SELECT COUNT(DISTINCT gm.user_id) FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE TRUE" + gf, a3.toArray());
        long overdue = Database.count("SELECT COUNT(*) FROM group_tasks t JOIN crew_groups g ON g.id = t.group_id WHERE t.status <> 'DONE' AND t.due_date < CURRENT_DATE" + gf, a3.toArray());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kpis", Map.of("pendingPosts", pending, "openReports", reports, "pendingProfiles", profiles, "members", members, "overdueTasks", overdue));
        out.put("canManageGroups", ctx.can("GROUP_MANAGE"));
        out.put("canReviewProfiles", ctx.can("PROFILE_REVIEW"));
        out.put("isAdmin", u.isAdmin());
        return out;
    }

    // ---------------- Hàng chờ bài viết ----------------

    static Object queuePosts(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        List<Object> args = new ArrayList<>();
        String s = CommunityService.scopeSql(u, "p.author_id", args);
        List<Map<String, Object>> rows = Database.query("SELECT p.id, p.tag, p.title, p.body, p.image_url, p.status, p.review_note, p.ai_flag, p.created_at, p.updated_at, " +
                "u.full_name AS author_name, u.username AS author_username, u.created_at AS author_since, " +
                "(SELECT g.name FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = u.id ORDER BY g.name LIMIT 1) AS group_name, " +
                "(SELECT COUNT(*) FROM content_reports r WHERE r.target_type = 'POST' AND r.target_id = p.id AND r.status = 'OPEN') AS reports " +
                "FROM community_posts p JOIN users u ON u.id = p.author_id WHERE p.status IN ('PENDING','HIDDEN')" + s +
                " ORDER BY p.status, p.updated_at LIMIT 100", args.toArray());
        for (var p : rows) p.put("tagLabel", CommunityService.TAGS.get(String.valueOf(p.get("tag"))));
        return Map.of("posts", rows);
    }

    static Object moderate(Ctx ctx, String act) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long id = ctx.idParam();
        Map<String, Object> p = Database.queryOne("SELECT author_id, title, body, tag, status, pinned FROM community_posts WHERE id = ?", id);
        if (p == null) throw ApiException.notFound("bài viết");
        if (!CommunityService.inScope(u, ((Number) p.get("authorId")).longValue())) throw ApiException.forbidden();
        String note = ctx.body().path("note").asText("").trim();
        if (note.length() > 500) throw ApiException.badRequest("Ghi chú tối đa 500 ký tự");
        String title = "\"" + p.get("title") + "\"";
        switch (act) {
            case "approve", "restore" -> {
                Database.update("UPDATE community_posts SET status = 'PUBLISHED', review_note = NULL, reviewed_by = ?, reviewed_at = NOW() WHERE id = ?", u.id(), id);
                Database.update("UPDATE content_reports SET status = 'DISMISSED', handled_by = ?, handled_at = NOW() WHERE target_type = 'POST' AND target_id = ? AND status = 'OPEN'", u.id(), id);
                AuditService.action(ctx, "approve".equals(act) ? "POST_APPROVE" : "POST_RESTORE", "POST", id, ("approve".equals(act) ? "Duyệt bài " : "Hiện lại bài ") + title);
                long author = ((Number) p.get("authorId")).longValue();
                NotificationService.notify(author, "POST_APPROVED", "Bài của bạn đã lên bảng tin", NotificationService.snippet((String) p.get("title"), 120), "cong-dong.html?post=" + id, u.id());
                if ("approve".equals(act)) {
                    Map<String, Object> a = Database.queryOne("SELECT full_name FROM users WHERE id = ?", author);
                    CommunityController.afterPublish(id, author, (String) p.get("tag"), (String) p.get("title"), (String) p.get("body"), a == null ? "" : (String) a.get("fullName"));
                }
            }
            case "revision" -> {
                if (note.isEmpty()) throw ApiException.badRequest("Vui lòng ghi rõ cần sửa gì để tác giả biết");
                Database.update("UPDATE community_posts SET status = 'REVISION', review_note = ?, reviewed_by = ?, reviewed_at = NOW() WHERE id = ?", note, u.id(), id);
                AuditService.action(ctx, "POST_REVISION", "POST", id, Map.of("note", note), "Yêu cầu sửa bài " + title);
                NotificationService.notify(((Number) p.get("authorId")).longValue(), "POST_REVISION", "Leader đề nghị bạn sửa bài trước khi đăng", note, "cong-dong.html?view=mine", u.id());
            }
            case "hide" -> {
                Database.update("UPDATE community_posts SET status = 'HIDDEN', review_note = ?, reviewed_by = ?, reviewed_at = NOW() WHERE id = ?",
                        note.isEmpty() ? "Bài bị ẩn do vi phạm quy tắc cộng đồng" : note, u.id(), id);
                Database.update("UPDATE content_reports SET status = 'RESOLVED', handled_by = ?, handled_at = NOW() WHERE target_type = 'POST' AND target_id = ? AND status = 'OPEN'", u.id(), id);
                AuditService.action(ctx, "POST_HIDE", "POST", id, Map.of("note", note), "Ẩn bài " + title);
                Database.update("INSERT INTO moderation_actions(user_id, action, reason, by_user) VALUES (?, 'POST_HIDDEN', ?, ?)",
                        p.get("authorId"), (note.isEmpty() ? "Ẩn bài " : note + " – bài ") + title, u.id());
                NotificationService.notify(((Number) p.get("authorId")).longValue(), "POST_HIDDEN", "Bài của bạn đã bị ẩn",
                        note.isEmpty() ? "Bài vi phạm quy tắc cộng đồng" : note, "cong-dong.html?view=mine", u.id());
            }
            case "pin" -> {
                boolean pin = !Boolean.TRUE.equals(p.get("pinned"));
                if (pin && !"PUBLISHED".equals(p.get("status"))) throw ApiException.badRequest("Chỉ ghim được bài đã đăng");
                Database.update("UPDATE community_posts SET pinned = ? WHERE id = ?", pin, id);
                AuditService.action(ctx, "POST_PIN", "POST", id, (pin ? "Ghim bài " : "Bỏ ghim bài ") + title);
                return Map.of("ok", true, "pinned", pin);
            }
            default -> throw ApiException.badRequest("Thao tác không hợp lệ");
        }
        return Map.of("ok", true);
    }

    // ---------------- Báo cáo vi phạm ----------------

    static Object queueReports(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        List<Object> args = new ArrayList<>();
        String s = CommunityService.scopeSql(u, "COALESCE(p.author_id, c.author_id, m.user_id)", args);
        List<Map<String, Object>> rows = Database.query("SELECT r.target_type, r.target_id, COUNT(*) AS reports, MAX(r.created_at) AS last_at, " +
                "string_agg(DISTINCT r.reason, ' | ') AS reasons, " +
                "MAX(COALESCE(p.title, LEFT(c.body, 200), LEFT(m.body, 200))) AS content, " +
                "MAX(COALESCE(pu.full_name, cu.full_name, mu.full_name)) AS author_name, " +
                "MAX(CASE WHEN r.target_type = 'MESSAGE' THEN ch.slug END) AS channel, " +
                "MAX(CASE WHEN r.target_type = 'COMMENT' THEN c.post_id END) AS post_id, " +
                "BOOL_OR(COALESCE(p.status = 'HIDDEN', c.hidden, m.hidden, FALSE)) AS hidden " +
                "FROM content_reports r " +
                "LEFT JOIN community_posts p ON r.target_type = 'POST' AND p.id = r.target_id LEFT JOIN users pu ON pu.id = p.author_id " +
                "LEFT JOIN community_comments c ON r.target_type = 'COMMENT' AND c.id = r.target_id LEFT JOIN users cu ON cu.id = c.author_id " +
                "LEFT JOIN chat_messages m ON r.target_type = 'MESSAGE' AND m.id = r.target_id LEFT JOIN users mu ON mu.id = m.user_id " +
                "LEFT JOIN chat_channels ch ON ch.id = m.channel_id " +
                "WHERE r.status = 'OPEN'" + s + " GROUP BY r.target_type, r.target_id ORDER BY reports DESC, last_at DESC LIMIT 100", args.toArray());
        return Map.of("reports", rows);
    }

    static Object resolveReport(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        JsonNode b = ctx.body();
        String type = b.path("type").asText("").toUpperCase(Locale.ROOT);
        long id = b.path("id").asLong(0);
        String action = b.path("action").asText("");
        String table = switch (type) {
            case "POST" -> "community_posts";
            case "COMMENT" -> "community_comments";
            case "MESSAGE" -> "chat_messages";
            default -> throw ApiException.badRequest("Loại nội dung không hợp lệ");
        };
        Map<String, Object> row = Database.queryOne("SELECT " + ("MESSAGE".equals(type) ? "user_id" : "author_id") + " AS owner FROM " + table + " WHERE id = ?", id);
        if (row == null) throw ApiException.notFound("nội dung");
        if (row.get("owner") != null && !CommunityService.inScope(u, ((Number) row.get("owner")).longValue())) throw ApiException.forbidden();
        if (row.get("owner") == null && !u.isStaff()) throw ApiException.forbidden();
        if ("remove".equals(action)) {
            switch (type) {
                case "POST" -> Database.update("UPDATE community_posts SET status = 'HIDDEN', review_note = 'Bài bị ẩn do vi phạm quy tắc cộng đồng', reviewed_by = ?, reviewed_at = NOW() WHERE id = ?", u.id(), id);
                case "COMMENT" -> Database.update("UPDATE community_comments SET hidden = TRUE WHERE id = ?", id);
                default -> Database.update("UPDATE chat_messages SET hidden = TRUE WHERE id = ?", id);
            }
            Database.update("UPDATE content_reports SET status = 'RESOLVED', handled_by = ?, handled_at = NOW() WHERE target_type = ? AND target_id = ? AND status = 'OPEN'", u.id(), type, id);
            AuditService.action(ctx, "REPORT_RESOLVE", type, id, "Gỡ nội dung bị báo cáo (" + type + " #" + id + ")");
        } else if ("dismiss".equals(action)) {
            switch (type) {
                case "POST" -> Database.update("UPDATE community_posts SET status = 'PUBLISHED', review_note = NULL WHERE id = ? AND status = 'HIDDEN' AND review_note LIKE 'Tự ẩn%'", id);
                case "COMMENT" -> Database.update("UPDATE community_comments SET hidden = FALSE WHERE id = ?", id);
                default -> Database.update("UPDATE chat_messages SET hidden = FALSE WHERE id = ?", id);
            }
            Database.update("UPDATE content_reports SET status = 'DISMISSED', handled_by = ?, handled_at = NOW() WHERE target_type = ? AND target_id = ? AND status = 'OPEN'", u.id(), type, id);
            AuditService.action(ctx, "REPORT_DISMISS", type, id, "Bỏ qua báo cáo, giữ nội dung (" + type + " #" + id + ")");
        } else throw ApiException.badRequest("Thao tác không hợp lệ");
        return Map.of("ok", true);
    }

    // ---------------- Nhóm ----------------

    static Object groups(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        List<Object> args = new ArrayList<>();
        String gf = groupFilter(u, "g", args);
        List<Map<String, Object>> rows = Database.query("SELECT g.id, g.name, g.description, g.leader_id, l.full_name AS leader_name, " +
                "(SELECT COUNT(*) FROM group_members gm WHERE gm.group_id = g.id) AS member_count, " +
                "(SELECT COUNT(*) FROM group_tasks t WHERE t.group_id = g.id AND t.status <> 'DONE') AS open_tasks " +
                "FROM crew_groups g LEFT JOIN users l ON l.id = g.leader_id WHERE TRUE" + gf + " ORDER BY g.name", args.toArray());
        return Map.of("groups", rows);
    }

    static Object leaders(Ctx ctx) {
        ctx.requirePermission("GROUP_MANAGE");
        return Map.of("leaders", Database.query("SELECT id, full_name, username, role FROM users WHERE role IN ('ADMIN','LEADER') AND status = 'ACTIVE' ORDER BY role DESC, full_name"));
    }

    static Object[] readGroup(Ctx ctx) {
        String name = ctx.required("name", "Tên nhóm").trim();
        if (name.length() > 120) throw ApiException.badRequest("Tên nhóm tối đa 120 ký tự");
        String desc = ctx.maxLen("description", "Mô tả", 500);
        Integer leader = ctx.integer("leaderId");
        if (leader != null && Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND role IN ('ADMIN','LEADER')", leader) == 0)
            throw ApiException.badRequest("Người phụ trách phải là Leader hoặc Admin");
        return new Object[]{name, desc == null || desc.isBlank() ? null : desc.trim(), leader == null ? null : leader.longValue()};
    }

    static Object createGroup(Ctx ctx) {
        ctx.requirePermission("GROUP_MANAGE");
        Object[] v = readGroup(ctx);
        if (Database.count("SELECT COUNT(*) FROM crew_groups WHERE lower(name) = lower(?)", v[0]) > 0) throw ApiException.conflict("Đã có nhóm cùng tên");
        long id = Database.insert("INSERT INTO crew_groups(name, description, leader_id) VALUES (?,?,?)", v);
        if (v[2] != null) Database.update("INSERT INTO group_members(group_id, user_id, role_label) VALUES (?,?, 'Leader') ON CONFLICT DO NOTHING", id, v[2]);
        CommunityService.ensureGroupChannel(id, (String) v[0]);
        if (v[2] != null) NotificationService.notify((Long) v[2], "GROUP", "Bạn được giao phụ trách " + v[0], "Vào Không gian Leader để quản lý nhóm", "admin/khong-gian-leader.html", ctx.user.id());
        AuditService.action(ctx, "GROUP_CREATE", "GROUP", id, "Tạo nhóm \"" + v[0] + "\"");
        return Map.of("id", id);
    }

    static Object updateGroup(Ctx ctx) {
        ctx.requirePermission("GROUP_MANAGE");
        long id = ctx.idParam();
        if (Database.count("SELECT COUNT(*) FROM crew_groups WHERE id = ?", id) == 0) throw ApiException.notFound("nhóm");
        Object[] v = readGroup(ctx);
        if (Database.count("SELECT COUNT(*) FROM crew_groups WHERE lower(name) = lower(?) AND id <> ?", v[0], id) > 0) throw ApiException.conflict("Đã có nhóm cùng tên");
        Database.update("UPDATE crew_groups SET name = ?, description = ?, leader_id = ? WHERE id = ?", v[0], v[1], v[2], id);
        if (v[2] != null) Database.update("INSERT INTO group_members(group_id, user_id, role_label) VALUES (?,?, 'Leader') ON CONFLICT (group_id, user_id) DO UPDATE SET role_label = 'Leader'", id, v[2]);
        CommunityService.ensureGroupChannel(id, (String) v[0]);
        AuditService.action(ctx, "GROUP_UPDATE", "GROUP", id, "Sửa nhóm \"" + v[0] + "\"");
        return Map.of("ok", true);
    }

    static Object deleteGroup(Ctx ctx) {
        ctx.requirePermission("GROUP_MANAGE");
        long id = ctx.idParam();
        Map<String, Object> g = Database.queryOne("SELECT name FROM crew_groups WHERE id = ?", id);
        if (g == null) throw ApiException.notFound("nhóm");
        Database.update("DELETE FROM crew_groups WHERE id = ?", id);
        AuditService.action(ctx, "GROUP_DELETE", "GROUP", id, "Xóa nhóm \"" + g.get("name") + "\"");
        return Map.of("ok", true);
    }

    static Object searchUsers(Ctx ctx) {
        ctx.requirePermission("COMMUNITY_MODERATE");
        String q = Optional.ofNullable(ctx.q("q")).orElse("").trim();
        if (q.length() < 2) return Map.of("users", List.of());
        String like = "%" + q.replace("%", "\\%").replace("_", "\\_") + "%";
        return Map.of("users", Database.query("SELECT id, full_name, username, school, role FROM users WHERE status = 'ACTIVE' AND " +
                "(full_name ILIKE ? OR username ILIKE ? OR email ILIKE ?) ORDER BY full_name LIMIT 10", like, like, like));
    }

    static Object members(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        return Map.of("members", memberRows(gid));
    }

    static List<Map<String, Object>> memberRows(long gid) {
        return Database.query("SELECT u.id, u.full_name, u.username, u.school, u.role, gm.role_label, gm.joined_at, u.last_seen_at, " +
                CommunityService.AVATAR_SQL + " AS avatar, " +
                "(SELECT COUNT(*) FROM community_posts p WHERE p.author_id = u.id AND p.status = 'PUBLISHED' AND p.created_at > NOW() - INTERVAL '30 days') AS posts_month, " +
                "(SELECT COUNT(*) FROM community_reactions r JOIN community_posts p ON p.id = r.post_id WHERE p.author_id = u.id AND r.user_id <> u.id AND r.created_at > NOW() - INTERVAL '30 days') " +
                " + (SELECT COUNT(*) FROM community_comments c WHERE c.author_id = u.id AND NOT c.hidden AND c.created_at > NOW() - INTERVAL '30 days') AS points, " +
                "(SELECT COUNT(*) FROM group_tasks t WHERE t.group_id = gm.group_id AND t.assignee_id = u.id AND t.status <> 'DONE') AS open_tasks " +
                "FROM group_members gm JOIN users u ON u.id = gm.user_id WHERE gm.group_id = ? ORDER BY (gm.role_label = 'Leader') DESC, points DESC, u.full_name", gid);
    }

    static Object exportMembers(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        Map<String, Object> g = Database.queryOne("SELECT name FROM crew_groups WHERE id = ?", gid);
        List<List<Object>> rows = new ArrayList<>();
        int i = 0;
        for (var m : memberRows(gid)) {
            rows.add(Arrays.asList(++i, m.get("fullName"), m.get("username"), Objects.toString(m.get("school"), ""), m.get("roleLabel"),
                    m.get("postsMonth"), m.get("points"), m.get("openTasks"), m.get("lastSeenAt") == null ? "" : String.valueOf(m.get("lastSeenAt")).replace('T', ' ').replaceAll("\\..*", "")));
        }
        byte[] file = Xlsx.write("Thành viên", "THÀNH VIÊN NHÓM: " + g.get("name") + " – điểm hoạt động tính 30 ngày gần nhất.",
                List.of("STT", "Họ tên", "Tài khoản", "Trường", "Vai trò trong nhóm", "Bài (30 ngày)", "Điểm hoạt động", "Việc đang mở", "Hoạt động lần cuối (UTC)"),
                rows, new int[]{6, 26, 18, 26, 18, 12, 14, 12, 22});
        return new HttpApp.RawResponse("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", file,
                Map.of("Content-Disposition", "attachment; filename=\"thanh-vien-nhom-" + gid + ".xlsx\"", "Cache-Control", "no-store"));
    }

    static Object addMember(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        Integer uid = ctx.integer("userId");
        if (uid == null) throw ApiException.badRequest("Chọn thành viên cần thêm");
        Map<String, Object> target = Database.queryOne("SELECT full_name FROM users WHERE id = ? AND status = 'ACTIVE'", uid);
        if (target == null) throw ApiException.notFound("thành viên");
        String label = Optional.ofNullable(ctx.maxLen("roleLabel", "Vai trò trong nhóm", 60)).filter(s -> !s.isBlank()).orElse("Thành viên").trim();
        Database.update("INSERT INTO group_members(group_id, user_id, role_label) VALUES (?,?,?) ON CONFLICT (group_id, user_id) DO UPDATE SET role_label = EXCLUDED.role_label",
                gid, uid, label);
        Map<String, Object> gname = Database.queryOne("SELECT name FROM crew_groups WHERE id = ?", gid);
        NotificationService.notify(uid.longValue(), "GROUP", "Bạn được thêm vào " + gname.get("name"), "Vai trò: " + label + ". Nhóm có kênh chat riêng.", "chat.html#nhom-" + gid, u.id());
        AuditService.action(ctx, "GROUP_MEMBER_ADD", "GROUP", gid, Map.of("userId", uid, "roleLabel", label), "Thêm " + target.get("fullName") + " vào nhóm (" + label + ")");
        return Map.of("ok", true);
    }

    static Object removeMember(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        long uid;
        try { uid = Long.parseLong(ctx.pathParams.get("uid")); } catch (Exception e) { throw ApiException.badRequest("Mã không hợp lệ"); }
        Map<String, Object> g = Database.queryOne("SELECT leader_id FROM crew_groups WHERE id = ?", gid);
        if (g.get("leaderId") != null && ((Number) g.get("leaderId")).longValue() == uid) throw ApiException.badRequest("Không bỏ được Leader phụ trách. Admin đổi người phụ trách trước.");
        Map<String, Object> t = Database.queryOne("SELECT full_name FROM users WHERE id = ?", uid);
        Database.update("DELETE FROM group_members WHERE group_id = ? AND user_id = ?", gid, uid);
        AuditService.action(ctx, "GROUP_MEMBER_REMOVE", "GROUP", gid, Map.of("userId", uid), "Bỏ " + (t == null ? "#" + uid : t.get("fullName")) + " khỏi nhóm");
        return Map.of("ok", true);
    }

    // ---------------- Giao việc ----------------

    static Object tasks(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        return Map.of("tasks", Database.query("SELECT t.id, t.title, t.status, t.due_date, t.assignee_id, a.full_name AS assignee_name, t.updated_at, " +
                "(t.status <> 'DONE' AND t.due_date < CURRENT_DATE) AS overdue FROM group_tasks t LEFT JOIN users a ON a.id = t.assignee_id " +
                "WHERE t.group_id = ? ORDER BY CASE t.status WHEN 'TODO' THEN 1 WHEN 'DOING' THEN 2 ELSE 3 END, t.due_date NULLS LAST, t.id", gid));
    }

    static Object[] readTask(Ctx ctx, long gid) {
        String title = ctx.required("title", "Tên việc").trim();
        if (title.length() > 200) throw ApiException.badRequest("Tên việc tối đa 200 ký tự");
        Integer assignee = ctx.integer("assigneeId");
        if (assignee != null && Database.count("SELECT COUNT(*) FROM group_members WHERE group_id = ? AND user_id = ?", gid, assignee) == 0)
            throw ApiException.badRequest("Người nhận việc phải là thành viên của nhóm");
        LocalDate due = ctx.date("dueDate");
        String status = Optional.ofNullable(ctx.str("status")).orElse("TODO");
        if (!List.of("TODO", "DOING", "DONE").contains(status)) throw ApiException.badRequest("Trạng thái không hợp lệ");
        return new Object[]{title, assignee == null ? null : assignee.longValue(), due, status};
    }

    static Object createTask(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        Object[] v = readTask(ctx, gid);
        long id = Database.insert("INSERT INTO group_tasks(group_id, title, assignee_id, due_date, status, created_by) VALUES (?,?,?,?,?,?)",
                gid, v[0], v[1], v[2], v[3], u.id());
        AuditService.action(ctx, "TASK_CREATE", "TASK", id, "Giao việc \"" + v[0] + "\"");
        if (v[1] != null) NotificationService.notify((Long) v[1], "TASK", "Bạn được giao việc: " + v[0], v[2] == null ? null : "Hạn: " + v[2], "tai-khoan.html#viec", u.id());
        return Map.of("id", id);
    }

    static long taskGroup(AuthUser u, long id) {
        Map<String, Object> t = Database.queryOne("SELECT group_id FROM group_tasks WHERE id = ?", id);
        if (t == null) throw ApiException.notFound("việc");
        long gid = ((Number) t.get("groupId")).longValue();
        CommunityService.requireGroup(u, gid);
        return gid;
    }

    static Object updateTask(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        JsonNode b = ctx.body();
        // Người được giao việc tự chuyển trạng thái
        Map<String, Object> t = Database.queryOne("SELECT group_id, assignee_id, title FROM group_tasks WHERE id = ?", id);
        if (t == null) throw ApiException.notFound("việc");
        boolean assignee = t.get("assigneeId") != null && ((Number) t.get("assigneeId")).longValue() == u.id();
        if (assignee && b.size() == 1 && b.has("status") && !ctx.can("COMMUNITY_MODERATE")) {
            String st = b.path("status").asText("");
            if (!List.of("TODO", "DOING", "DONE").contains(st)) throw ApiException.badRequest("Trạng thái không hợp lệ");
            Database.update("UPDATE group_tasks SET status = ?, updated_at = NOW() WHERE id = ?", st, id);
            return Map.of("ok", true);
        }
        ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = taskGroup(u, id);
        if (b.size() == 1 && b.has("status")) {
            String st = b.path("status").asText("");
            if (!List.of("TODO", "DOING", "DONE").contains(st)) throw ApiException.badRequest("Trạng thái không hợp lệ");
            Database.update("UPDATE group_tasks SET status = ?, updated_at = NOW() WHERE id = ?", st, id);
        } else {
            Object[] v = readTask(ctx, gid);
            Database.update("UPDATE group_tasks SET title = ?, assignee_id = ?, due_date = ?, status = ?, updated_at = NOW() WHERE id = ?", v[0], v[1], v[2], v[3], id);
        }
        AuditService.action(ctx, "TASK_UPDATE", "TASK", id, "Cập nhật việc \"" + t.get("title") + "\"");
        return Map.of("ok", true);
    }

    static Object deleteTask(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long id = ctx.idParam();
        taskGroup(u, id);
        Map<String, Object> t = Database.queryOne("SELECT title FROM group_tasks WHERE id = ?", id);
        Database.update("DELETE FROM group_tasks WHERE id = ?", id);
        AuditService.action(ctx, "TASK_DELETE", "TASK", id, "Xóa việc \"" + t.get("title") + "\"");
        return Map.of("ok", true);
    }

    static Object myTasks(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of("tasks", Database.query("SELECT t.id, t.title, t.status, t.due_date, g.name AS group_name, " +
                "(t.status <> 'DONE' AND t.due_date < CURRENT_DATE) AS overdue FROM group_tasks t JOIN crew_groups g ON g.id = t.group_id " +
                "WHERE t.assignee_id = ? ORDER BY (t.status = 'DONE'), t.due_date NULLS LAST, t.id LIMIT 50", u.id()));
    }

    // ---------------- Thông báo nhóm ----------------

    static Object announce(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        String body = ctx.required("body", "Nội dung thông báo").trim();
        if (body.length() > 1500) throw ApiException.badRequest("Thông báo tối đa 1.500 ký tự");
        Map<String, Object> g = Database.queryOne("SELECT name FROM crew_groups WHERE id = ?", gid);
        Map<String, Object> ch = Database.queryOne("SELECT id FROM chat_channels WHERE slug = 'thong-bao'");
        if (ch == null) { CommunityService.ensureChannels(); ch = Database.queryOne("SELECT id FROM chat_channels WHERE slug = 'thong-bao'"); }
        long mid = Database.insert("INSERT INTO chat_messages(channel_id, user_id, body) VALUES (?,?,?)", ch.get("id"), u.id(), "[Nhóm " + g.get("name") + "] " + body);
        vn.metamindcrew.service.LiveBus.chat(((Number) ch.get("id")).longValue(), mid);
        List<Long> ids = new ArrayList<>();
        for (var m : Database.query("SELECT user_id FROM group_members WHERE group_id = ?", gid)) ids.add(((Number) m.get("userId")).longValue());
        NotificationService.notifyMany(ids, "ANNOUNCE", "Thông báo từ " + g.get("name"), NotificationService.snippet(body, 200), "chat.html#thong-bao", u.id());
        AuditService.action(ctx, "GROUP_ANNOUNCE", "GROUP", gid, Map.of("messageId", mid), "Gửi thông báo nhóm " + g.get("name"));
        return Map.of("ok", true, "message", "Đã đăng thông báo vào kênh #thong-bao");
    }

    // ---------------- Điểm danh ----------------

    static Object openAttendance(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        String title = ctx.required("title", "Tên buổi").trim();
        if (title.length() > 200) throw ApiException.badRequest("Tên buổi tối đa 200 ký tự");
        Integer minutes = Optional.ofNullable(ctx.integer("minutes")).orElse(15);
        if (minutes < 1 || minutes > 240) throw ApiException.badRequest("Thời gian mở điểm danh 1–240 phút");
        Integer eventId = ctx.integer("eventId");
        String code = String.format("%04d", new java.security.SecureRandom().nextInt(10000));
        long id = Database.insert("INSERT INTO attendance_sessions(group_id, event_id, title, code, closes_at, created_by) VALUES (?,?,?,?, NOW() + make_interval(mins => ?), ?)",
                gid, eventId, title, code, minutes, u.id());
        List<Long> ids = new ArrayList<>();
        for (var m : Database.query("SELECT user_id FROM group_members WHERE group_id = ?", gid)) ids.add(((Number) m.get("userId")).longValue());
        NotificationService.notifyMany(ids, "ATTENDANCE", "Mở điểm danh: " + title, "Vào Tài khoản của tôi › Việc được giao để điểm danh trong " + minutes + " phút. Mã do Leader đọc tại buổi.",
                "tai-khoan.html#viec", u.id());
        return Map.of("id", id, "code", code, "minutes", minutes);
    }

    static Object attendance(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        List<Map<String, Object>> sessions = Database.query("SELECT s.id, s.title, s.code, s.opens_at, s.closes_at, s.closes_at > NOW() AS open, " +
                "(SELECT COUNT(*) FROM attendance_records r WHERE r.session_id = s.id) AS present, " +
                "(SELECT string_agg(u.full_name, ', ' ORDER BY u.full_name) FROM attendance_records r JOIN users u ON u.id = r.user_id WHERE r.session_id = s.id) AS names " +
                "FROM attendance_sessions s WHERE s.group_id = ? ORDER BY s.opens_at DESC LIMIT 20", gid);
        long total = Database.count("SELECT COUNT(*) FROM attendance_sessions WHERE group_id = ?", gid);
        List<Map<String, Object>> rates = Database.query("SELECT u.id, u.full_name, " +
                "(SELECT COUNT(*) FROM attendance_records r JOIN attendance_sessions s ON s.id = r.session_id WHERE s.group_id = gm.group_id AND r.user_id = u.id) AS present " +
                "FROM group_members gm JOIN users u ON u.id = gm.user_id WHERE gm.group_id = ? ORDER BY present DESC, u.full_name", gid);
        for (var r : rates) r.put("rate", total == 0 ? 0 : Math.round(100.0 * ((Number) r.get("present")).longValue() / total));
        return Map.of("sessions", sessions, "total", total, "rates", rates);
    }

    static Object closeAttendance(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        Map<String, Object> s = Database.queryOne("SELECT group_id FROM attendance_sessions WHERE id = ?", ctx.idParam());
        if (s == null) throw ApiException.notFound("buổi điểm danh");
        CommunityService.requireGroup(u, ((Number) s.get("groupId")).longValue());
        Database.update("UPDATE attendance_sessions SET closes_at = NOW() WHERE id = ? AND closes_at > NOW()", ctx.idParam());
        return Map.of("ok", true);
    }

    static Object myAttendance(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of("open", Database.query("SELECT s.id, s.title, s.closes_at, g.name AS group_name, " +
                "EXISTS (SELECT 1 FROM attendance_records r WHERE r.session_id = s.id AND r.user_id = ?) AS checked " +
                "FROM attendance_sessions s JOIN crew_groups g ON g.id = s.group_id JOIN group_members gm ON gm.group_id = g.id AND gm.user_id = ? " +
                "WHERE s.closes_at > NOW() ORDER BY s.closes_at", u.id(), u.id()),
                "history", Database.queryOne("SELECT COUNT(*) AS present FROM attendance_records WHERE user_id = ?", u.id()));
    }

    static final vn.metamindcrew.security.RateLimiter CHECK_LIMIT = new vn.metamindcrew.security.RateLimiter(8, 10 * 60_000L);

    static Object checkIn(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        CHECK_LIMIT.check("att:" + u.id(), "Bạn nhập sai mã quá nhiều lần, thử lại sau ít phút");
        long id = ctx.idParam();
        Map<String, Object> s = Database.queryOne("SELECT s.code, s.title, s.closes_at > NOW() AS open, s.group_id FROM attendance_sessions s WHERE s.id = ?", id);
        if (s == null) throw ApiException.notFound("buổi điểm danh");
        if (Database.count("SELECT COUNT(*) FROM group_members WHERE group_id = ? AND user_id = ?", s.get("groupId"), u.id()) == 0) throw ApiException.forbidden();
        if (!Boolean.TRUE.equals(s.get("open"))) throw ApiException.badRequest("Buổi điểm danh đã đóng");
        String code = Optional.ofNullable(ctx.str("code")).orElse("").trim();
        if (!code.equals(s.get("code"))) throw ApiException.badRequest("Mã điểm danh chưa đúng, hỏi lại Leader nhé");
        Database.update("INSERT INTO attendance_records(session_id, user_id) VALUES (?,?) ON CONFLICT DO NOTHING", id, u.id());
        String cert = vn.metamindcrew.service.CertificateService.afterCheckIn(id, u.id());
        return Map.of("ok", true, "message", "Đã điểm danh: " + s.get("title") + (cert != null ? ". Bạn được cấp giấy chứng nhận tham gia (xem ở Tài khoản của tôi)." : ""));
    }

    // ---------------- Báo cáo tuần ----------------

    static Map<String, Object> weeklyData(long gid) {
        Map<String, Object> g = Database.queryOne("SELECT g.name, l.full_name AS leader_name FROM crew_groups g LEFT JOIN users l ON l.id = g.leader_id WHERE g.id = ?", gid);
        Map<String, Object> st = Database.queryOne("SELECT " +
                "(SELECT COUNT(*) FROM group_members WHERE group_id = ?) AS members, " +
                "(SELECT COUNT(*) FROM community_posts p JOIN group_members gm ON gm.user_id = p.author_id AND gm.group_id = ? WHERE p.status = 'PUBLISHED' AND p.created_at > NOW() - INTERVAL '7 days') AS posts, " +
                "(SELECT COUNT(*) FROM community_comments c JOIN group_members gm ON gm.user_id = c.author_id AND gm.group_id = ? WHERE NOT c.hidden AND c.created_at > NOW() - INTERVAL '7 days') AS comments, " +
                "(SELECT COUNT(*) FROM chat_messages m JOIN group_members gm ON gm.user_id = m.user_id AND gm.group_id = ? WHERE m.created_at > NOW() - INTERVAL '7 days') AS messages, " +
                "(SELECT COUNT(*) FROM group_tasks WHERE group_id = ? AND status = 'DONE' AND updated_at > NOW() - INTERVAL '7 days') AS tasks_done, " +
                "(SELECT COUNT(*) FROM group_tasks WHERE group_id = ? AND status <> 'DONE') AS tasks_open, " +
                "(SELECT COUNT(*) FROM group_tasks WHERE group_id = ? AND status <> 'DONE' AND due_date < CURRENT_DATE) AS tasks_overdue, " +
                "(SELECT COUNT(*) FROM attendance_sessions WHERE group_id = ? AND opens_at > NOW() - INTERVAL '7 days') AS sessions, " +
                "(SELECT COUNT(*) FROM attendance_records r JOIN attendance_sessions s ON s.id = r.session_id WHERE s.group_id = ? AND s.opens_at > NOW() - INTERVAL '7 days') AS attendances",
                gid, gid, gid, gid, gid, gid, gid, gid, gid);
        List<Map<String, Object>> active = Database.query("SELECT u.full_name, " +
                "(SELECT COUNT(*) FROM community_posts p WHERE p.author_id = u.id AND p.status = 'PUBLISHED' AND p.created_at > NOW() - INTERVAL '7 days') * 3 + " +
                "(SELECT COUNT(*) FROM community_comments c WHERE c.author_id = u.id AND c.created_at > NOW() - INTERVAL '7 days') + " +
                "(SELECT COUNT(*) FROM chat_messages m WHERE m.user_id = u.id AND m.created_at > NOW() - INTERVAL '7 days') / 5 AS score " +
                "FROM group_members gm JOIN users u ON u.id = gm.user_id WHERE gm.group_id = ? ORDER BY score DESC, u.full_name LIMIT 3", gid);
        active.removeIf(a -> ((Number) a.get("score")).longValue() == 0);
        List<Map<String, Object>> idle = Database.query("SELECT u.full_name, u.last_seen_at FROM group_members gm JOIN users u ON u.id = gm.user_id " +
                "WHERE gm.group_id = ? AND (u.last_seen_at IS NULL OR u.last_seen_at < NOW() - INTERVAL '14 days') ORDER BY u.full_name", gid);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("group", g.get("name"));
        out.put("leader", g.get("leaderName"));
        out.put("from", LocalDate.now().minusDays(7).toString());
        out.put("to", LocalDate.now().toString());
        out.put("stats", st);
        out.put("active", active);
        out.put("idle", idle);
        return out;
    }

    static Object weeklyReport(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        Map<String, Object> d = weeklyData(gid);
        if ("1".equals(ctx.q("ai"))) {
            String c = AiAssist.weeklyComment(vn.metamindcrew.http.Json.write(d), u);
            d.put("aiComment", c == null ? null : c);
            if (c == null) d.put("aiMessage", AiAssist.NO_AI);
        }
        return d;
    }

    static Object sendWeeklyReport(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long gid = ctx.idParam();
        CommunityService.requireGroup(u, gid);
        Map<String, Object> d = weeklyData(gid);
        @SuppressWarnings("unchecked") Map<String, Object> st = (Map<String, Object>) d.get("stats");
        String note = Optional.ofNullable(ctx.str("comment")).orElse("").trim();
        if (note.length() > 3000) note = note.substring(0, 3000);
        String content = "BÁO CÁO TUẦN – " + d.get("group") + " (" + d.get("from") + " → " + d.get("to") + ")\n" +
                "Thành viên: " + st.get("members") + " | Bài: " + st.get("posts") + " | Bình luận: " + st.get("comments") + " | Tin chat: " + st.get("messages") + "\n" +
                "Việc xong: " + st.get("tasksDone") + " | Đang mở: " + st.get("tasksOpen") + " | Quá hạn: " + st.get("tasksOverdue") + "\n" +
                "Buổi điểm danh: " + st.get("sessions") + " | Lượt có mặt: " + st.get("attendances") + "\n" +
                "Lâu không hoạt động (>14 ngày): " + ((List<?>) d.get("idle")).size() + " người" + (note.isEmpty() ? "" : "\nNhận xét: " + note);
        Map<String, Object> me = Database.queryOne("SELECT full_name, title, avatar_url FROM users WHERE id = ?", u.id());
        Database.insert("INSERT INTO admin_messages(sender_id, sender_name, sender_title, sender_avatar, content) VALUES (?,?,?,?,?)",
                u.id(), me.get("fullName"), Optional.ofNullable((String) me.get("title")).orElse("Leader " + d.get("group")), me.get("avatarUrl"), content);
        List<Long> admins = new ArrayList<>();
        for (var a : Database.query("SELECT id FROM users WHERE role = 'ADMIN' AND status = 'ACTIVE'")) admins.add(((Number) a.get("id")).longValue());
        NotificationService.notifyMany(admins, "REPORT", "Báo cáo tuần của " + d.get("group"), "Từ " + me.get("fullName"), "admin/tin-nhan.html", u.id());
        return Map.of("ok", true, "message", "Đã gửi báo cáo tuần tới Admin (mục Tin nhắn & lịch hẹn)");
    }
}
