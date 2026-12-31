package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.SessionService;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.ApprovalHistory;
import vn.metamindcrew.service.NotificationService;
import vn.metamindcrew.service.SettingsService;
import vn.metamindcrew.util.Xlsx;

import java.time.LocalDate;
import java.util.*;

/**
 * Khu vực thành viên (trang "Tài khoản của tôi") + đăng ký sự kiện + duyệt hồ sơ tự sửa + trả lời tin nhắn.
 *  - Thành viên: thiết bị đang đăng nhập, hồ sơ công khai (gửi bản sửa chờ duyệt), bài báo đã gửi, sự kiện đã đăng ký, tin nhắn 2 chiều.
 *  - Quản trị: duyệt bản sửa hồ sơ (PROFILE_REVIEW), danh sách người đăng ký sự kiện (EVENT_MANAGE), trả lời tin nhắn (MESSAGE_MANAGE).
 */
public final class MemberController {
    static final String[] PROFILE_TEXT = {"fullName", "position", "shortBio", "field", "major", "school", "yearLabel", "email", "contactExtra", "avatarUrl"};
    static final String[] PROFILE_LIST = {"experiences", "achievements", "certificates"};

    private MemberController() {}

    public static void register(Router r) {
        r.get("/api/me/overview", MemberController::overview);
        r.get("/api/me/sessions", MemberController::sessions);
        r.post("/api/me/sessions/logout-others", MemberController::logoutOthers);
        r.post("/api/me/profile-request", MemberController::submitProfile);
        r.delete("/api/me/profile-request", MemberController::cancelProfile);
        r.get("/api/me/articles", MemberController::myArticles);
        r.put("/api/me/articles/{id}", MemberController::editArticle);
        r.get("/api/me/events", MemberController::myEvents);
        r.get("/api/me/messages", MemberController::myMessages);

        r.get("/api/public/events/{id}", MemberController::eventDetail);
        r.post("/api/events/{id}/register", ctx -> { vn.metamindcrew.service.EmailVerifyService.require(ctx.requireUser(), "đăng ký sự kiện"); return registerEvent(ctx); });
        r.delete("/api/events/{id}/register", MemberController::cancelEvent);

        r.get("/api/admin/profile-requests", MemberController::profileRequests);
        r.post("/api/admin/profile-requests/{id}/approve", MemberController::approveProfile);
        r.post("/api/admin/profile-requests/{id}/reject", MemberController::rejectProfile);
        r.get("/api/admin/events/{id}/registrations", MemberController::registrations);
        r.get("/api/admin/events/{id}/registrations/export", MemberController::exportRegistrations);
        r.delete("/api/admin/events/{id}/registrations/{rid}", MemberController::removeRegistration);
        r.post("/api/admin/messages/{id}/reply", MemberController::reply);
    }

    // ===================== Tài khoản của tôi =====================

    static Object overview(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("profile", Database.queryOne("SELECT id, slug, full_name, position, short_bio, field, major, school, year_label, email, contact_extra, avatar_url, " +
                "experiences, achievements, certificates, is_key_member FROM members WHERE user_id = ? ORDER BY id LIMIT 1", u.id()));
        out.put("request", Database.queryOne("SELECT id, data, status, review_note, reviewed_at, created_at FROM profile_requests WHERE user_id = ? ORDER BY id DESC LIMIT 1", u.id()));
        out.put("counts", Map.of(
                "articles", Database.count("SELECT COUNT(*) FROM articles WHERE submitted_by = ?", u.id()),
                "articlesNeedFix", Database.count("SELECT COUNT(*) FROM articles WHERE submitted_by = ? AND status = 'REVISION'", u.id()),
                "events", Database.count("SELECT COUNT(*) FROM event_registrations r JOIN events e ON e.id = r.event_id WHERE r.user_id = ? AND e.event_date >= CURRENT_DATE", u.id()),
                "newReplies", Database.count("SELECT COUNT(*) FROM admin_messages WHERE sender_id = ? AND reply IS NOT NULL AND NOT reply_seen", u.id())));
        return out;
    }

    static Object sessions(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String mine = SessionService.sha256(ctx.token);
        List<Map<String, Object>> list = Database.query("SELECT id, ip, user_agent, created_at, last_seen_at, token_hash FROM sessions " +
                "WHERE user_id = ? AND expires_at > NOW() ORDER BY last_seen_at DESC", u.id());
        for (var s : list) s.put("current", mine.equals(String.valueOf(s.remove("tokenHash")).trim()));
        return Map.of("sessions", list);
    }

    static Object logoutOthers(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        int n = SessionService.removeAllForUser(u.id(), ctx.token);
        AuditService.action(ctx, "STAFF_LOGOUT_ALL", "USER", u.id(), Map.of("sessions", n), "Tự đăng xuất " + n + " thiết bị khác");
        return Map.of("ok", true, "sessions", n);
    }

    /** Thành viên gửi bản sửa hồ sơ công khai; Admin/Leader duyệt rồi mới hiện trên trang Giới thiệu. */
    static Object submitProfile(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        JsonNode b = ctx.body();
        ObjectNode data = Json.obj();
        int[] max = {120, 120, 600, 120, 160, 160, 40, 160, 160, 300};
        for (int i = 0; i < PROFILE_TEXT.length; i++) {
            String v = b.path(PROFILE_TEXT[i]).asText("").trim();
            if (v.length() > max[i]) throw ApiException.badRequest("Mục " + PROFILE_TEXT[i] + " tối đa " + max[i] + " ký tự");
            if (!v.isEmpty()) data.put(PROFILE_TEXT[i], v);
        }
        if (!data.has("fullName")) throw ApiException.badRequest("Vui lòng nhập họ tên hiển thị");
        String av = data.path("avatarUrl").asText("");
        if (!av.isEmpty() && !av.matches("^(/api/media/\\d+|https://\\S+)$")) throw ApiException.badRequest("Ảnh đại diện không hợp lệ");
        String email = data.path("email").asText("");
        if (!email.isEmpty() && !email.matches("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$")) throw ApiException.badRequest("Email không hợp lệ");
        for (String k : PROFILE_LIST) {
            ArrayNode arr = data.putArray(k);
            JsonNode n = b.get(k);
            List<String> items = new ArrayList<>();
            if (n != null && n.isArray()) n.forEach(x -> items.add(x.asText()));
            else if (n != null && n.isTextual()) items.addAll(Arrays.asList(n.asText().split("\\r?\\n")));
            for (String s : items) {
                s = s.trim();
                if (s.isEmpty()) continue;
                if (s.length() > 300 || arr.size() >= 10) throw ApiException.badRequest("Mỗi mục tối đa 10 dòng, mỗi dòng 300 ký tự");
                arr.add(s);
            }
        }
        Map<String, Object> member = Database.queryOne("SELECT id FROM members WHERE user_id = ? ORDER BY id LIMIT 1", u.id());
        Object memberId = member == null ? null : member.get("id");
        // Leader và Admin tự đăng thẳng lên trang Giới thiệu, không cần chờ duyệt
        if (u.isStaff() && vn.metamindcrew.service.SettingsService.flag("leader_profile_direct", true)) {
            Object mid = Database.tx(() -> {
                Database.update("DELETE FROM profile_requests WHERE user_id = ? AND status = 'PENDING'", u.id());
                return publishProfile(u.id(), memberId, data, Boolean.TRUE);
            });
            vn.metamindcrew.http.PublicCache.clear();
            AuditService.action(ctx, "PROFILE_SELF_PUBLISH", "PROFILE", ((Number) mid).longValue(), u.fullName() + " tự cập nhật hồ sơ trên trang Giới thiệu");
            Map<String, Object> m = Database.queryOne("SELECT slug FROM members WHERE id = ?", mid);
            return Map.of("ok", true, "published", true, "slug", m.get("slug"), "message", "Đã cập nhật. Hồ sơ của bạn đã hiện trên trang Giới thiệu.");
        }
        Map<String, Object> pending = Database.queryOne("SELECT id FROM profile_requests WHERE user_id = ? AND status = 'PENDING'", u.id());
        long id;
        if (pending != null) {
            id = ((Number) pending.get("id")).longValue();
            Database.update("UPDATE profile_requests SET data = ?::jsonb, member_id = ?, created_at = NOW() WHERE id = ?", data.toString(), memberId, id);
        } else {
            id = Database.insert("INSERT INTO profile_requests(user_id, member_id, data) VALUES (?,?,?::jsonb)", u.id(), memberId, data.toString());
        }
        AuditService.action(ctx, "PROFILE_SUBMIT", "PROFILE_REQUEST", id, "Gửi hồ sơ công khai chờ duyệt");
        vn.metamindcrew.service.NotificationService.notifyMany(vn.metamindcrew.service.NotificationService.moderatorsFor(u.id()), "MOD", u.fullName() + " gửi hồ sơ công khai chờ duyệt", null, "admin/ho-so-cong-khai.html", u.id());
        return Map.of("ok", true, "id", id, "message", "Đã gửi hồ sơ. Admin/Leader duyệt xong, hồ sơ sẽ hiện trên trang Giới thiệu.");
    }

    static Object cancelProfile(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Database.update("DELETE FROM profile_requests WHERE user_id = ? AND status = 'PENDING'", u.id());
        return Map.of("ok", true);
    }

    static Object myArticles(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of("articles", Database.query("SELECT id, source, published_date, title, summary, url, status, review_note, created_at, updated_at " +
                "FROM articles WHERE submitted_by = ? ORDER BY created_at DESC", u.id()));
    }

    /** Sửa bài đã gửi khi đang chờ duyệt hoặc bị yêu cầu sửa -> quay về chờ duyệt. */
    static Object editArticle(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> a = Database.queryOne("SELECT status, title FROM articles WHERE id = ? AND submitted_by = ?", ctx.idParam(), u.id());
        if (a == null) throw ApiException.notFound("bài báo");
        if (!List.of("PENDING", "REVISION").contains(a.get("status"))) throw ApiException.conflict("Bài đã được duyệt hoặc từ chối, không sửa được nữa");
        ContentAdminController.saveArticle(ctx, ctx.idParam(), null, u);
        Database.update("UPDATE articles SET status = 'PENDING', updated_at = NOW() WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "ARTICLE_SUBMIT", "ARTICLE", ctx.idParam(), "Sửa và gửi lại bài báo \"" + a.get("title") + "\"");
        return Map.of("ok", true, "message", "Đã gửi lại bài để duyệt");
    }

    static Object myEvents(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        return Map.of("events", Database.query("SELECT e.id, e.title, e.event_date, e.location, e.is_open, r.created_at AS registered_at, " +
                "e.event_date < CURRENT_DATE AS past FROM event_registrations r JOIN events e ON e.id = r.event_id WHERE r.user_id = ? ORDER BY e.event_date DESC", u.id()));
    }

    static Object myMessages(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        List<Map<String, Object>> list = Database.query("SELECT m.id, m.content, m.created_at, m.is_read, m.reply, m.replied_at, m.reply_seen, r.full_name AS replied_by_name " +
                "FROM admin_messages m LEFT JOIN users r ON r.id = m.replied_by WHERE m.sender_id = ? ORDER BY m.created_at DESC LIMIT 100", u.id());
        Database.update("UPDATE admin_messages SET reply_seen = TRUE WHERE sender_id = ? AND reply IS NOT NULL AND NOT reply_seen", u.id());
        return Map.of("messages", list);
    }

    // ===================== Sự kiện: đăng ký tham gia =====================

    static Object eventDetail(Ctx ctx) {
        Map<String, Object> e = Database.queryOne("SELECT id, title, event_date, start_time, end_time, location, description, is_open, capacity, registrations, form_fields, " +
                "(SELECT COUNT(*) FROM event_registrations r WHERE r.event_id = events.id) AS registered FROM events WHERE id = ?", ctx.idParam());
        if (e == null) throw ApiException.notFound("sự kiện");
        if (ctx.user != null) e.put("mine", Database.count("SELECT COUNT(*) FROM event_registrations WHERE event_id = ? AND user_id = ?", ctx.idParam(), ctx.user.id()) > 0);
        return Map.of("event", e);
    }

    static Object registerEvent(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        String phone = ctx.str("phone");
        if (phone != null && !phone.replaceAll("[\\s.-]", "").matches("^\\+?\\d{9,12}$")) throw ApiException.badRequest("Số điện thoại không hợp lệ");
        String note = ctx.maxLen("note", "Ghi chú", 500);
        return Database.tx(() -> {
            Map<String, Object> e = Database.queryOne("SELECT title, event_date, is_open, capacity, form_fields FROM events WHERE id = ? FOR UPDATE", id);
            if (e == null) throw ApiException.notFound("sự kiện");
            if (!Boolean.TRUE.equals(e.get("isOpen"))) throw ApiException.conflict("Sự kiện đã đóng đăng ký");
            if (LocalDate.parse(String.valueOf(e.get("eventDate"))).isBefore(LocalDate.now(DashboardController.zone()))) throw ApiException.conflict("Sự kiện đã diễn ra");
            if (Database.count("SELECT COUNT(*) FROM event_registrations WHERE event_id = ? AND user_id = ?", id, u.id()) > 0) throw ApiException.conflict("Bạn đã đăng ký sự kiện này rồi");
            Object cap = e.get("capacity");
            if (cap != null && Database.count("SELECT COUNT(*) FROM event_registrations WHERE event_id = ?", id) >= ((Number) cap).longValue()) {
                throw ApiException.conflict("Sự kiện đã đủ số lượng đăng ký");
            }
            String answers = answers((com.fasterxml.jackson.databind.JsonNode) e.get("formFields"), ctx.body().path("answers"));
            Map<String, Object> me = Database.queryOne("SELECT full_name, email, school FROM users WHERE id = ?", u.id());
            long rid = Database.insert("INSERT INTO event_registrations(event_id, user_id, full_name, email, phone, school, note, answers) VALUES (?,?,?,?,?,?,?,?::jsonb)",
                    id, u.id(), me.get("fullName"), me.get("email"), phone == null ? null : phone.replaceAll("[\\s.-]", ""), me.get("school"), note, answers);
            String ticket = GrowthController.ensureTicket(rid);
            AuditService.action(ctx, "EVENT_REGISTER", "EVENT", id, "Đăng ký tham gia sự kiện \"" + e.get("title") + "\"");
            ctx.status = 201;
            return Map.of("ok", true, "ticket", ticket == null ? "" : ticket, "message", "Đã đăng ký tham gia \"" + e.get("title") + "\". Vé QR của bạn ở Tài khoản của tôi › Sự kiện.");
        });
    }

    /** Kiểm tra câu trả lời theo biểu mẫu của sự kiện. */
    static String answers(com.fasterxml.jackson.databind.JsonNode fields, com.fasterxml.jackson.databind.JsonNode in) {
        if (fields == null || !fields.isArray() || fields.isEmpty()) return null;
        var out = vn.metamindcrew.http.Json.M.createObjectNode();
        for (var f : fields) {
            String k = f.path("key").asText(), label = f.path("label").asText(), type = f.path("type").asText("text");
            var v = in.path(k);
            if ("checkbox".equals(type)) {
                boolean b = v.asBoolean(false);
                if (f.path("required").asBoolean() && !b) throw ApiException.badRequest("Vui lòng xác nhận: " + label);
                out.put(k, b);
                continue;
            }
            String t = v.isMissingNode() || v.isNull() ? "" : v.asText("").trim();
            if (t.length() > 1000) throw ApiException.badRequest("Câu trả lời \"" + label + "\" tối đa 1000 ký tự");
            if (f.path("required").asBoolean() && t.isEmpty()) throw ApiException.badRequest("Vui lòng trả lời: " + label);
            if ("select".equals(type) && !t.isEmpty()) {
                boolean ok = false;
                for (var o : f.path("options")) if (o.asText().equals(t)) ok = true;
                if (!ok) throw ApiException.badRequest("Lựa chọn không hợp lệ cho: " + label);
            }
            out.put(k, t);
        }
        return out.toString();
    }

    static Object cancelEvent(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        Map<String, Object> e = Database.queryOne("SELECT title, event_date FROM events WHERE id = ?", ctx.idParam());
        if (e == null) throw ApiException.notFound("sự kiện");
        int n = Database.update("DELETE FROM event_registrations WHERE event_id = ? AND user_id = ?", ctx.idParam(), u.id());
        if (n == 0) throw ApiException.badRequest("Bạn chưa đăng ký sự kiện này");
        AuditService.action(ctx, "EVENT_UNREGISTER", "EVENT", ctx.idParam(), "Hủy đăng ký sự kiện \"" + e.get("title") + "\"");
        return Map.of("ok", true);
    }

    static Object registrations(Ctx ctx) {
        ctx.requirePermission("EVENT_MANAGE");
        Map<String, Object> e = Database.queryOne("SELECT form_fields FROM events WHERE id = ?", ctx.idParam());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("formFields", e == null ? null : e.get("formFields"));
        out.put("registrations", Database.query("SELECT r.id, r.user_id, r.full_name, r.email, r.phone, r.school, r.note, r.answers, r.created_at, r.checked_in_at, " +
                "(SELECT c.code FROM certificates c WHERE c.event_id = r.event_id AND c.user_id = r.user_id AND NOT c.revoked) AS certificate " +
                "FROM event_registrations r WHERE r.event_id = ? ORDER BY r.created_at", ctx.idParam()));
        return out;
    }

    static Object exportRegistrations(Ctx ctx) {
        ctx.requirePermission("EVENT_MANAGE");
        Map<String, Object> e = Database.queryOne("SELECT title, event_date FROM events WHERE id = ?", ctx.idParam());
        if (e == null) throw ApiException.notFound("sự kiện");
        List<List<Object>> rows = new ArrayList<>();
        Map<String, Object> ff = Database.queryOne("SELECT form_fields FROM events WHERE id = ?", ctx.idParam());
        var fields = ff == null ? null : (com.fasterxml.jackson.databind.JsonNode) ff.get("formFields");
        List<String> head = new ArrayList<>(List.of("STT", "Họ tên", "Email", "Điện thoại", "Trường", "Ghi chú"));
        List<Integer> widths = new ArrayList<>(List.of(6, 26, 28, 14, 26, 30));
        if (fields != null) for (var f : fields) { head.add(f.path("label").asText()); widths.add(24); }
        head.add("Đăng ký lúc (UTC)"); widths.add(20);
        int i = 0;
        for (var r : Database.query("SELECT full_name, email, phone, school, note, answers, created_at FROM event_registrations WHERE event_id = ? ORDER BY created_at", ctx.idParam())) {
            List<Object> row = new ArrayList<>(Arrays.asList(++i, r.get("fullName"), Objects.toString(r.get("email"), ""), Objects.toString(r.get("phone"), ""),
                    Objects.toString(r.get("school"), ""), Objects.toString(r.get("note"), "")));
            var ans = (com.fasterxml.jackson.databind.JsonNode) r.get("answers");
            if (fields != null) for (var f : fields) {
                var v = ans == null ? null : ans.get(f.path("key").asText());
                row.add(v == null ? "" : v.isBoolean() ? (v.asBoolean() ? "Có" : "Không") : v.asText());
            }
            row.add(String.valueOf(r.get("createdAt")).replace('T', ' ').replaceAll("\\..*", ""));
            rows.add(row);
        }
        byte[] file = Xlsx.write("Đăng ký", "DANH SÁCH ĐĂNG KÝ: " + e.get("title") + " (" + e.get("eventDate") + ") – có thông tin liên lạc cá nhân, chỉ dùng nội bộ.",
                head, rows, widths.stream().mapToInt(Integer::intValue).toArray());
        AuditService.action(ctx, "EVENT_EXPORT", "EVENT", ctx.idParam(), Map.of("count", rows.size()), "Xuất danh sách đăng ký \"" + e.get("title") + "\"");
        return new HttpApp.RawResponse("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", file,
                Map.of("Content-Disposition", "attachment; filename=\"dang-ky-su-kien-" + ctx.idParam() + ".xlsx\"", "Cache-Control", "no-store"));
    }

    static Object removeRegistration(Ctx ctx) {
        ctx.requirePermission("EVENT_MANAGE");
        long rid;
        try { rid = Long.parseLong(ctx.pathParams.get("rid")); } catch (Exception ex) { throw ApiException.badRequest("Mã không hợp lệ"); }
        Map<String, Object> r = Database.queryOne("SELECT full_name FROM event_registrations WHERE id = ? AND event_id = ?", rid, ctx.idParam());
        if (r == null) throw ApiException.notFound("lượt đăng ký");
        Database.update("DELETE FROM event_registrations WHERE id = ?", rid);
        AuditService.action(ctx, "EVENT_UNREGISTER", "EVENT", ctx.idParam(), "Xóa " + r.get("fullName") + " khỏi danh sách đăng ký");
        return Map.of("ok", true);
    }

    // ===================== Duyệt hồ sơ tự sửa =====================

    static Object profileRequests(Ctx ctx) {
        ctx.requirePermission("PROFILE_REVIEW");
        String status = Optional.ofNullable(ctx.q("status")).orElse("PENDING");
        List<Map<String, Object>> list = Database.query("SELECT p.id, p.user_id, p.member_id, p.data, p.status, p.review_note, p.reviewed_at, p.created_at, p.leader_ok_at, (SELECT full_name FROM users x WHERE x.id = p.leader_ok_by) AS leader_ok_name, " +
                "u.full_name AS user_name, u.username, m.full_name AS current_name, m.slug FROM profile_requests p JOIN users u ON u.id = p.user_id " +
                "LEFT JOIN members m ON m.id = p.member_id WHERE p.status = ? ORDER BY p.created_at DESC LIMIT 100", status);
        for (var p : list) {
            if (p.get("memberId") != null) p.put("current", Database.queryOne("SELECT full_name, position, short_bio, field, major, school, year_label, email, contact_extra, avatar_url, " +
                    "experiences, achievements, certificates FROM members WHERE id = ?", p.get("memberId")));
        }
        return Map.of("requests", list, "pending", Database.count("SELECT COUNT(*) FROM profile_requests WHERE status = 'PENDING'"),
                "twoStep", SettingsService.flag("approval_two_step", true), "isAdmin", ctx.user.isAdmin());
    }

    static Object approveProfile(Ctx ctx) {
        AuthUser by = ctx.requirePermission("PROFILE_REVIEW");
        long id = ctx.idParam();
        Boolean show = ctx.bool("isKeyMember");
        if (!by.isAdmin() && SettingsService.flag("approval_two_step", true)) {
            Map<String, Object> pr = Database.queryOne("SELECT status, leader_ok_by, data->>'fullName' AS name FROM profile_requests WHERE id = ?", id);
            if (pr == null) throw ApiException.notFound("hồ sơ chờ duyệt");
            if (!"PENDING".equals(pr.get("status"))) throw ApiException.conflict("Hồ sơ này đã được xử lý");
            if (pr.get("leaderOkBy") != null) throw ApiException.conflict("Hồ sơ đã qua bước Leader, đang chờ Admin duyệt cuối");
            String note = ctx.maxLen("note", "Ghi chú", 500);
            Database.update("UPDATE profile_requests SET leader_ok_by = ?, leader_ok_at = NOW() WHERE id = ?", by.id(), id);
            ApprovalHistory.add("PROFILE", id, "LEADER", "LEADER_OK", note, by.id());
            NotificationService.notifyMany(NotificationService.admins(), "MOD", by.fullName() + " đã duyệt bước 1 hồ sơ của " + pr.get("name") + ", chờ Admin duyệt cuối", note, "admin/ho-so-cong-khai.html", by.id());
            AuditService.action(ctx, "PROFILE_LEADER_OK", "PROFILE_REQUEST", id, "Leader duyệt bước 1 hồ sơ của " + pr.get("name"));
            return Map.of("ok", true, "step", "LEADER_OK", "message", "Đã duyệt bước 1. Hồ sơ chờ Admin duyệt cuối.");
        }
        ApprovalHistory.add("PROFILE", id, by.isAdmin() ? "ADMIN" : "LEADER", "APPROVED", ctx.str("note"), by.id());
        return Database.tx(() -> {
            Map<String, Object> p = Database.queryOne("SELECT * FROM profile_requests WHERE id = ? FOR UPDATE", id);
            if (p == null) throw ApiException.notFound("hồ sơ chờ duyệt");
            if (!"PENDING".equals(p.get("status"))) throw ApiException.conflict("Hồ sơ này đã được xử lý");
            JsonNode d = (JsonNode) p.get("data");
            String t = d.path("fullName").asText();
            Object memberId = publishProfile(((Number) p.get("userId")).longValue(), p.get("memberId"), d, show);
            Database.update("UPDATE profile_requests SET status = 'APPROVED', member_id = ?, reviewed_by = ?, reviewed_at = NOW(), review_note = ? WHERE id = ?",
                    memberId, by.id(), ctx.maxLen("note", "Ghi chú", 500), id);
            AuditService.action(ctx, "PROFILE_APPROVE", "PROFILE", memberId, "Duyệt hồ sơ công khai của " + t);
            vn.metamindcrew.service.NotificationService.notify(((Number) p.get("userId")).longValue(), "PROFILE", "Hồ sơ công khai của bạn đã được duyệt",
                    "Hồ sơ đã hiện trên trang Giới thiệu", "tai-khoan.html#ho-so", by.id());
            return Map.of("ok", true, "message", "Đã duyệt, hồ sơ của " + t + " đã cập nhật");
        });
    }

    /** Ghi hồ sơ lên trang Giới thiệu (tạo mới hoặc cập nhật). Trả về id hồ sơ. */
    static Object publishProfile(long userId, Object memberId, JsonNode d, Boolean show) {
        String t = d.path("fullName").asText();
        Object[] vals = new Object[PROFILE_TEXT.length];
        for (int i = 0; i < PROFILE_TEXT.length; i++) vals[i] = d.hasNonNull(PROFILE_TEXT[i]) ? d.get(PROFILE_TEXT[i]).asText() : null;
        if (memberId == null) {
            String slug = ContentAdminController.slugify(t);
            if (slug.isEmpty()) slug = "thanh-vien";
            String base = slug;
            int n = 1;
            while (Database.count("SELECT COUNT(*) FROM members WHERE slug = ?", slug) > 0) slug = base + "-" + (++n);
            memberId = Database.insert("INSERT INTO members(user_id, slug, full_name, position, short_bio, field, major, school, year_label, email, contact_extra, avatar_url, " +
                            "experiences, achievements, certificates, is_key_member, sort_order) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?::jsonb,?::jsonb,?, 99)",
                    userId, slug, vals[0], vals[1], vals[2], vals[3], vals[4], vals[5], vals[6], vals[7], vals[8], vals[9],
                    d.path("experiences").toString(), d.path("achievements").toString(), d.path("certificates").toString(), show == null || show);
        } else {
            Database.update("UPDATE members SET full_name = ?, position = COALESCE(?, position), short_bio = ?, field = ?, major = ?, school = ?, year_label = ?, email = ?, " +
                            "contact_extra = ?, avatar_url = COALESCE(?, avatar_url), experiences = ?::jsonb, achievements = ?::jsonb, certificates = ?::jsonb, " +
                            "is_key_member = COALESCE(?, is_key_member), updated_at = NOW() WHERE id = ?",
                    vals[0], vals[1], vals[2], vals[3], vals[4], vals[5], vals[6], vals[7], vals[8], vals[9],
                    d.path("experiences").toString(), d.path("achievements").toString(), d.path("certificates").toString(), show, memberId);
        }
        if (d.hasNonNull("avatarUrl")) Database.update("UPDATE users SET avatar_url = ? WHERE id = ?", d.get("avatarUrl").asText(), userId);
        return memberId;
    }

    /** Leader đang hoạt động chưa có hồ sơ: tạo hồ sơ cơ bản trên trang Giới thiệu (chạy một lần khi nâng cấp). */
    public static void backfillLeaderProfiles() {
        try {
            if (vn.metamindcrew.service.SettingsService.flag("v12_leader_profiles", false)) return;
            int n = Database.query("SELECT mmc_leader_profile(id) FROM users WHERE role = 'LEADER' AND status = 'ACTIVE' AND NOT EXISTS (SELECT 1 FROM members m WHERE m.user_id = users.id)").size();
            vn.metamindcrew.service.SettingsService.set("v12_leader_profiles", true);
            if (n > 0) System.out.println("[MMC] Tạo hồ sơ Giới thiệu cho " + n + " Leader.");
        } catch (Exception e) { System.err.println("[MMC] Không tạo được hồ sơ Leader: " + e.getMessage()); }
    }

    static Object rejectProfile(Ctx ctx) {
        AuthUser by = ctx.requirePermission("PROFILE_REVIEW");
        String note = ctx.required("note", "lý do");
        Map<String, Object> p = Database.queryOne("SELECT data->>'fullName' AS name, status, user_id FROM profile_requests WHERE id = ?", ctx.idParam());
        if (p == null) throw ApiException.notFound("hồ sơ chờ duyệt");
        if (!"PENDING".equals(p.get("status"))) throw ApiException.conflict("Hồ sơ này đã được xử lý");
        Database.update("UPDATE profile_requests SET status = 'REJECTED', review_note = ?, reviewed_by = ?, reviewed_at = NOW(), leader_ok_by = NULL WHERE id = ?", note, by.id(), ctx.idParam());
        ApprovalHistory.add("PROFILE", ctx.idParam(), by.isAdmin() ? "ADMIN" : "LEADER", "REJECTED", note, by.id());
        AuditService.action(ctx, "PROFILE_REJECT", "PROFILE_REQUEST", ctx.idParam(), "Trả lại hồ sơ của " + p.get("name") + ": " + note);
        vn.metamindcrew.service.NotificationService.notify(((Number) p.get("userId")).longValue(), "PROFILE", "Hồ sơ công khai cần sửa thêm", note, "tai-khoan.html#ho-so", by.id());
        return Map.of("ok", true);
    }

    // ===================== Trả lời tin nhắn =====================

    static Object reply(Ctx ctx) {
        AuthUser by = ctx.requirePermission("MESSAGE_MANAGE");
        String text = ctx.required("reply", "nội dung trả lời");
        if (text.length() > 2000) throw ApiException.badRequest("Trả lời tối đa 2000 ký tự");
        Map<String, Object> m = Database.queryOne("SELECT sender_name, sender_id FROM admin_messages WHERE id = ?", ctx.idParam());
        if (m == null) throw ApiException.notFound("tin nhắn");
        if (m.get("senderId") == null) throw ApiException.badRequest("Người gửi không còn tài khoản để nhận trả lời");
        Database.update("UPDATE admin_messages SET reply = ?, replied_at = NOW(), replied_by = ?, reply_seen = FALSE, is_read = TRUE WHERE id = ?", text, by.id(), ctx.idParam());
        AuditService.action(ctx, "MESSAGE_REPLY", "MESSAGE", ctx.idParam(), "Trả lời tin nhắn của " + m.get("senderName"));
        vn.metamindcrew.service.NotificationService.notify(((Number) m.get("senderId")).longValue(), "MESSAGE", "Admin đã trả lời tin nhắn của bạn", text, "tai-khoan.html#tin-nhan", ctx.user.id());
        return Map.of("ok", true);
    }
}
