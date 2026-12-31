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
import vn.metamindcrew.service.*;
import vn.metamindcrew.util.Meet;
import vn.metamindcrew.util.Xlsx;

import java.time.LocalDate;
import java.util.*;

/**
 * v10 – Ban điều phối: lịch sử duyệt nhiều bước, ngân sách thu chi, tài sản & mượn đồ,
 * bảng tin nội bộ với biên bản họp do AI tóm tắt, tạo phòng họp Jitsi.
 */
public final class OrgController {
    private OrgController() {}

    public static void register(Router r) {
        r.get("/api/admin/approvals", OrgController::approvalHistory);
        r.post("/api/meet/link", OrgController::meetLink);
        // Ngân sách
        r.get("/api/admin/budget", OrgController::budget);
        r.post("/api/admin/budget", ctx -> saveBudget(ctx, null));
        r.put("/api/admin/budget/{id}", ctx -> saveBudget(ctx, ctx.idParam()));
        r.delete("/api/admin/budget/{id}", OrgController::deleteBudget);
        r.get("/api/admin/budget/export", OrgController::exportBudget);
        // Tài sản
        r.get("/api/assets", OrgController::assets);
        r.post("/api/assets/{id}/borrow", OrgController::borrow);
        r.get("/api/me/loans", OrgController::myLoans);
        r.post("/api/loans/{id}/cancel", OrgController::cancelLoan);
        r.get("/api/admin/assets", OrgController::adminAssets);
        r.post("/api/admin/assets", ctx -> saveAsset(ctx, null));
        r.put("/api/admin/assets/{id}", ctx -> saveAsset(ctx, ctx.idParam()));
        r.delete("/api/admin/assets/{id}", OrgController::deleteAsset);
        r.post("/api/admin/loans/{id}/{action}", OrgController::handleLoan);
        // Biên bản họp
        r.get("/api/admin/meetings", OrgController::meetings);
        r.post("/api/admin/meetings", ctx -> saveMeeting(ctx, null));
        r.put("/api/admin/meetings/{id}", ctx -> saveMeeting(ctx, ctx.idParam()));
        r.delete("/api/admin/meetings/{id}", OrgController::deleteMeeting);
        r.post("/api/admin/meetings/{id}/ai", OrgController::meetingAi);
        r.post("/api/admin/meetings/{id}/share", OrgController::shareMeeting);
    }

    static String clean(String s, int max, String label, boolean req) { return LearnController.clean(s, max, label, req); }

    // ================= Lịch sử duyệt =================

    static Object approvalHistory(Ctx ctx) {
        if (!ctx.requireUser().isStaff()) throw ApiException.forbidden();
        String type = Objects.toString(ctx.q("type"), "").toUpperCase(Locale.ROOT);
        switch (type) {
            case "ARTICLE" -> ctx.requirePermission("ARTICLE_REVIEW");
            case "PROFILE" -> ctx.requirePermission("PROFILE_REVIEW");
            case "JOB" -> ctx.requirePermission("JOB_MANAGE");
            default -> throw ApiException.badRequest("Loại không hợp lệ");
        }
        long id;
        try { id = Long.parseLong(Objects.toString(ctx.q("id"), "")); } catch (NumberFormatException e) { throw ApiException.badRequest("Thiếu mã"); }
        return Map.of("history", ApprovalHistory.of(type, id));
    }

    static Object meetLink(Ctx ctx) {
        ctx.requireUser();
        return Map.of("url", Meet.link(Objects.toString(ctx.str("name"), "Hop")));
    }

    // ================= Ngân sách =================

    static final List<String> BUDGET_CATS = List.of("Tài trợ", "Phí thành viên", "Bán vé", "Địa điểm", "Ăn uống", "In ấn", "Quà tặng", "Thiết bị", "Di chuyển", "Truyền thông", "Khác");

    static Object budget(Ctx ctx) {
        AuthUser u = ctx.requirePermission("FINANCE");
        List<Object> args = new ArrayList<>();
        StringBuilder w = new StringBuilder("TRUE");
        LocalDate from = parse(ctx.q("from")), to = parse(ctx.q("to"));
        if (from != null) { w.append(" AND b.occurred_on >= ?"); args.add(from); }
        if (to != null) { w.append(" AND b.occurred_on <= ?"); args.add(to); }
        if (ctx.q("eventId") != null && ctx.q("eventId").matches("\\d+")) { w.append(" AND b.event_id = ?"); args.add(Long.parseLong(ctx.q("eventId"))); }
        if (ctx.q("projectId") != null && ctx.q("projectId").matches("\\d+")) { w.append(" AND b.project_id = ?"); args.add(Long.parseLong(ctx.q("projectId"))); }
        String kind = ctx.q("kind");
        if ("INCOME".equals(kind) || "EXPENSE".equals(kind)) { w.append(" AND b.kind = ?"); args.add(kind); }
        List<Map<String, Object>> list = Database.query("SELECT b.id, b.kind, b.amount, b.category, b.note, b.occurred_on, b.event_id, b.project_id, b.group_id, b.receipt_url, b.created_at, b.created_by, " +
                "e.title AS event_title, p.title AS project_title, g.name AS group_name, x.full_name AS created_name FROM budget_entries b " +
                "LEFT JOIN events e ON e.id = b.event_id LEFT JOIN projects p ON p.id = b.project_id LEFT JOIN crew_groups g ON g.id = b.group_id LEFT JOIN users x ON x.id = b.created_by " +
                "WHERE " + w + " ORDER BY b.occurred_on DESC, b.id DESC LIMIT 500", args.toArray());
        for (var b : list) b.put("canEdit", u.isAdmin() || (b.get("createdBy") != null && ((Number) b.get("createdBy")).longValue() == u.id()));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("entries", list);
        out.put("totals", Database.queryOne("SELECT COALESCE(SUM(amount) FILTER (WHERE kind = 'INCOME'), 0) AS income, COALESCE(SUM(amount) FILTER (WHERE kind = 'EXPENSE'), 0) AS expense FROM budget_entries b WHERE " + w, args.toArray()));
        out.put("byCategory", Database.query("SELECT kind, category, SUM(amount) AS total FROM budget_entries b WHERE " + w + " GROUP BY kind, category ORDER BY total DESC", args.toArray()));
        out.put("byEvent", Database.query("SELECT e.id, e.title, COALESCE(SUM(b.amount) FILTER (WHERE b.kind = 'INCOME'), 0) AS income, COALESCE(SUM(b.amount) FILTER (WHERE b.kind = 'EXPENSE'), 0) AS expense " +
                "FROM budget_entries b JOIN events e ON e.id = b.event_id WHERE " + w + " GROUP BY e.id, e.title ORDER BY expense DESC LIMIT 20", args.toArray()));
        out.put("byMonth", Database.query("SELECT to_char(date_trunc('month', occurred_on), 'MM/YYYY') AS month, COALESCE(SUM(amount) FILTER (WHERE kind = 'INCOME'), 0) AS income, " +
                "COALESCE(SUM(amount) FILTER (WHERE kind = 'EXPENSE'), 0) AS expense FROM budget_entries b WHERE b.occurred_on > CURRENT_DATE - INTERVAL '12 months' GROUP BY date_trunc('month', occurred_on) ORDER BY date_trunc('month', occurred_on)"));
        out.put("categories", BUDGET_CATS);
        out.put("events", Database.query("SELECT id, title, event_date FROM events ORDER BY event_date DESC LIMIT 100"));
        out.put("projects", Database.query("SELECT id, title FROM projects ORDER BY id DESC LIMIT 100"));
        out.put("groups", Database.query("SELECT id, name FROM crew_groups ORDER BY name"));
        return out;
    }

    static LocalDate parse(String s) {
        try { return s == null || s.isBlank() ? null : LocalDate.parse(s); } catch (Exception e) { throw ApiException.badRequest("Ngày không hợp lệ"); }
    }

    static Long optId(JsonNode b, String f) { return b.hasNonNull(f) && b.path(f).asLong() > 0 ? b.path(f).asLong() : null; }

    static Object saveBudget(Ctx ctx, Long id) {
        AuthUser u = ctx.requirePermission("FINANCE");
        JsonNode b = ctx.body();
        String kind = Objects.toString(ctx.str("kind"), "");
        if (!kind.equals("INCOME") && !kind.equals("EXPENSE")) throw ApiException.badRequest("Chọn Thu hoặc Chi");
        long amount = b.path("amount").asLong(0);
        if (amount <= 0 || amount > 10_000_000_000L) throw ApiException.badRequest("Số tiền phải lớn hơn 0");
        String cat = clean(ctx.str("category"), 60, "hạng mục", false);
        if (cat == null) cat = "Khác";
        String note = clean(ctx.str("note"), 500, "ghi chú", false);
        LocalDate on = ctx.date("occurredOn");
        if (on == null) on = LocalDate.now(DashboardController.zone());
        String receipt = Objects.toString(ctx.str("receiptUrl"), "").trim();
        if (!receipt.isEmpty() && !receipt.matches("^(/api/media/\\d+|https://[^\\s\"'<>]{5,490})$")) throw ApiException.badRequest("Ảnh hóa đơn không hợp lệ");
        Long ev = optId(b, "eventId"), pr = optId(b, "projectId"), gr = optId(b, "groupId");
        if (id == null) {
            long nid = Database.insert("INSERT INTO budget_entries(kind, amount, category, note, occurred_on, event_id, project_id, group_id, receipt_url, created_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    kind, amount, cat, note, on, ev, pr, gr, receipt.isEmpty() ? null : receipt, u.id());
            AuditService.action(ctx, "BUDGET_CREATE", "BUDGET", nid, Map.of("kind", kind, "amount", amount), (kind.equals("INCOME") ? "Ghi khoản thu " : "Ghi khoản chi ") + String.format("%,d", amount) + "đ – " + cat);
            ctx.status = 201;
            return Map.of("id", nid);
        }
        Map<String, Object> old = Database.queryOne("SELECT amount, created_by FROM budget_entries WHERE id = ?", id);
        if (old == null) throw ApiException.notFound("khoản thu chi");
        if (!u.isAdmin() && (old.get("createdBy") == null || ((Number) old.get("createdBy")).longValue() != u.id())) throw new ApiException(403, "Leader chỉ sửa được khoản do mình ghi");
        Database.update("UPDATE budget_entries SET kind = ?, amount = ?, category = ?, note = ?, occurred_on = ?, event_id = ?, project_id = ?, group_id = ?, receipt_url = ? WHERE id = ?",
                kind, amount, cat, note, on, ev, pr, gr, receipt.isEmpty() ? null : receipt, id);
        AuditService.action(ctx, "BUDGET_UPDATE", "BUDGET", id, Map.of("amount", Map.of("from", old.get("amount"), "to", amount)), "Sửa khoản thu chi #" + id);
        return Map.of("ok", true);
    }

    static Object deleteBudget(Ctx ctx) {
        AuthUser u = ctx.requirePermission("FINANCE");
        Map<String, Object> old = Database.queryOne("SELECT amount, kind, category, created_by FROM budget_entries WHERE id = ?", ctx.idParam());
        if (old == null) throw ApiException.notFound("khoản thu chi");
        if (!u.isAdmin() && (old.get("createdBy") == null || ((Number) old.get("createdBy")).longValue() != u.id())) throw new ApiException(403, "Leader chỉ xóa được khoản do mình ghi");
        Database.update("DELETE FROM budget_entries WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "BUDGET_DELETE", "BUDGET", ctx.idParam(), "Xóa khoản " + ("INCOME".equals(old.get("kind")) ? "thu " : "chi ") + String.format("%,d", ((Number) old.get("amount")).longValue()) + "đ – " + old.get("category"));
        return Map.of("ok", true);
    }

    static Object exportBudget(Ctx ctx) {
        @SuppressWarnings("unchecked") Map<String, Object> d = (Map<String, Object>) budget(ctx);
        @SuppressWarnings("unchecked") List<Map<String, Object>> list = (List<Map<String, Object>>) d.get("entries");
        List<List<Object>> rows = new ArrayList<>();
        for (var b : list) {
            rows.add(new ArrayList<>(Arrays.asList(String.valueOf(b.get("occurredOn")), "INCOME".equals(b.get("kind")) ? "Thu" : "Chi", b.get("amount"), b.get("category"),
                    Objects.toString(b.get("eventTitle"), Objects.toString(b.get("projectTitle"), Objects.toString(b.get("groupName"), ""))), Objects.toString(b.get("note"), ""),
                    Objects.toString(b.get("createdName"), ""), b.get("receiptUrl") == null ? "" : "Có")));
        }
        @SuppressWarnings("unchecked") Map<String, Object> t = (Map<String, Object>) d.get("totals");
        long inc = ((Number) t.get("income")).longValue(), exp = ((Number) t.get("expense")).longValue();
        byte[] file = Xlsx.write("Thu chi", "SỔ THU CHI – Tổng thu " + String.format("%,d", inc) + "đ, tổng chi " + String.format("%,d", exp) + "đ, còn lại " + String.format("%,d", inc - exp) + "đ",
                List.of("Ngày", "Loại", "Số tiền (đ)", "Hạng mục", "Sự kiện / dự án / nhóm", "Ghi chú", "Người ghi", "Hóa đơn"), rows, new int[]{12, 8, 14, 16, 30, 40, 20, 8});
        AuditService.action(ctx, "BUDGET_EXPORT", "BUDGET", null, "Xuất sổ thu chi ra Excel (" + rows.size() + " dòng)");
        return new HttpApp.RawResponse("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", file,
                Map.of("Content-Disposition", "attachment; filename=\"so-thu-chi-" + LocalDate.now() + ".xlsx\"", "Cache-Control", "no-store"));
    }

    // ================= Tài sản & mượn đồ =================

    static final Map<String, String> ASSET_STATUS = Map.of("AVAILABLE", "Sẵn sàng", "BORROWED", "Đang cho mượn", "BROKEN", "Hỏng", "LOST", "Mất");
    static final Map<String, String> LOAN_STATUS = Map.of("REQUESTED", "Chờ duyệt", "APPROVED", "Đang mượn", "REJECTED", "Từ chối", "RETURNED", "Đã trả", "CANCELLED", "Đã hủy");

    static Object assets(Ctx ctx) {
        ctx.requireUser();
        List<Map<String, Object>> list = Database.query("SELECT a.id, a.name, a.code, a.category, a.status, a.note, a.image_url, " +
                "(SELECT MIN(l.due_date) FROM asset_loans l WHERE l.asset_id = a.id AND l.status = 'APPROVED') AS busy_until FROM assets a WHERE a.status IN ('AVAILABLE','BORROWED') ORDER BY a.category, a.name");
        for (var a : list) a.put("statusLabel", ASSET_STATUS.get(String.valueOf(a.get("status"))));
        return Map.of("assets", list);
    }

    static Object borrow(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        Map<String, Object> a = Database.queryOne("SELECT name, status FROM assets WHERE id = ?", id);
        if (a == null) throw ApiException.notFound("đồ dùng");
        if ("BROKEN".equals(a.get("status")) || "LOST".equals(a.get("status"))) throw ApiException.badRequest("Đồ này đang hỏng hoặc thất lạc");
        String purpose = clean(ctx.str("purpose"), 300, "mục đích mượn", true);
        LocalDate from = ctx.date("fromDate"), due = ctx.date("dueDate");
        LocalDate today = LocalDate.now(DashboardController.zone());
        if (from == null || due == null) throw ApiException.badRequest("Chọn ngày mượn và ngày trả");
        if (from.isBefore(today)) throw ApiException.badRequest("Ngày mượn không được ở quá khứ");
        if (due.isBefore(from) || due.isAfter(from.plusDays(30))) throw ApiException.badRequest("Ngày trả phải sau ngày mượn và tối đa 30 ngày");
        if (Database.count("SELECT COUNT(*) FROM asset_loans WHERE asset_id = ? AND status IN ('REQUESTED','APPROVED') AND user_id = ?", id, u.id()) > 0) throw ApiException.conflict("Bạn đã có yêu cầu mượn đồ này");
        if (Database.count("SELECT COUNT(*) FROM asset_loans WHERE asset_id = ? AND status = 'APPROVED' AND NOT (due_date < ? OR from_date > ?)", id, from, due) > 0)
            throw ApiException.conflict("Đồ này đã có người mượn trong khoảng ngày đó");
        long lid = Database.insert("INSERT INTO asset_loans(asset_id, user_id, purpose, from_date, due_date) VALUES (?,?,?,?,?)", id, u.id(), purpose, from, due);
        NotificationService.notifyMany(managers("ASSET_MANAGE"), "LOAN", u.fullName() + " xin mượn " + a.get("name"), from + " → " + due + ": " + purpose, "admin/tai-san.html", u.id());
        ctx.status = 201;
        return Map.of("id", lid, "message", "Đã gửi yêu cầu mượn. Bạn sẽ nhận thông báo khi được duyệt.");
    }

    static List<Long> managers(String group) {
        List<Long> ids = new ArrayList<>();
        for (var r : Database.query("SELECT id, role, perm_denied FROM users WHERE role IN ('ADMIN','LEADER') AND status = 'ACTIVE'")) {
            if ("LEADER".equals(r.get("role")) && Objects.toString(r.get("permDenied"), "").contains(group)) continue;
            ids.add(((Number) r.get("id")).longValue());
        }
        return ids;
    }

    static Object myLoans(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        List<Map<String, Object>> list = Database.query("SELECT l.id, l.purpose, l.from_date, l.due_date, l.status, l.note, l.returned_at, l.created_at, a.name AS asset_name, a.code " +
                "FROM asset_loans l JOIN assets a ON a.id = l.asset_id WHERE l.user_id = ? ORDER BY l.created_at DESC LIMIT 50", u.id());
        for (var l : list) l.put("statusLabel", LOAN_STATUS.get(String.valueOf(l.get("status"))));
        return Map.of("loans", list);
    }

    static Object cancelLoan(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        if (Database.update("UPDATE asset_loans SET status = 'CANCELLED' WHERE id = ? AND user_id = ? AND status = 'REQUESTED'", ctx.idParam(), u.id()) == 0)
            throw ApiException.badRequest("Chỉ hủy được yêu cầu đang chờ duyệt");
        return Map.of("ok", true);
    }

    static Object adminAssets(Ctx ctx) {
        ctx.requirePermission("ASSET_MANAGE");
        List<Map<String, Object>> assets = Database.query("SELECT a.*, (SELECT COUNT(*) FROM asset_loans l WHERE l.asset_id = a.id) AS loans FROM assets a ORDER BY a.category, a.name");
        for (var a : assets) a.put("statusLabel", ASSET_STATUS.get(String.valueOf(a.get("status"))));
        List<Map<String, Object>> loans = Database.query("SELECT l.id, l.asset_id, l.purpose, l.from_date, l.due_date, l.status, l.note, l.returned_at, l.created_at, a.name AS asset_name, " +
                "x.full_name AS user_name, x.username, h.full_name AS handled_name, (l.status = 'APPROVED' AND l.due_date < CURRENT_DATE) AS overdue FROM asset_loans l JOIN assets a ON a.id = l.asset_id " +
                "LEFT JOIN users x ON x.id = l.user_id LEFT JOIN users h ON h.id = l.handled_by ORDER BY CASE l.status WHEN 'REQUESTED' THEN 0 WHEN 'APPROVED' THEN 1 ELSE 2 END, l.due_date LIMIT 300");
        for (var l : loans) l.put("statusLabel", LOAN_STATUS.get(String.valueOf(l.get("status"))));
        return Map.of("assets", assets, "loans", loans, "statuses", ASSET_STATUS);
    }

    static Object saveAsset(Ctx ctx, Long id) {
        ctx.requirePermission("ASSET_MANAGE");
        String name = clean(ctx.str("name"), 160, "tên đồ dùng", true);
        String code = clean(ctx.str("code"), 40, "mã", false);
        String cat = clean(ctx.str("category"), 60, "loại", false);
        String note = clean(ctx.str("note"), 500, "ghi chú", false);
        String st = Objects.toString(ctx.str("status"), "AVAILABLE");
        if (!ASSET_STATUS.containsKey(st)) st = "AVAILABLE";
        String img = Objects.toString(ctx.str("imageUrl"), "").trim();
        if (!img.isEmpty() && !img.matches("^(/api/media/\\d+|https://[^\\s\"'<>]{5,490})$")) throw ApiException.badRequest("Ảnh không hợp lệ");
        if (id == null) {
            long nid = Database.insert("INSERT INTO assets(name, code, category, status, note, image_url) VALUES (?,?,?,?,?,?)", name, code, cat == null ? "Khác" : cat, st, note, img.isEmpty() ? null : img);
            AuditService.action(ctx, "ASSET_CREATE", "ASSET", nid, "Thêm tài sản " + name);
            ctx.status = 201;
            return Map.of("id", nid);
        }
        if (Database.update("UPDATE assets SET name = ?, code = ?, category = ?, status = ?, note = ?, image_url = ? WHERE id = ?", name, code, cat == null ? "Khác" : cat, st, note, img.isEmpty() ? null : img, id) == 0)
            throw ApiException.notFound("tài sản");
        AuditService.action(ctx, "ASSET_UPDATE", "ASSET", id, "Sửa tài sản " + name);
        return Map.of("ok", true);
    }

    static Object deleteAsset(Ctx ctx) {
        ctx.requirePermission("ASSET_MANAGE");
        Map<String, Object> a = Database.queryOne("SELECT name FROM assets WHERE id = ?", ctx.idParam());
        if (a == null) throw ApiException.notFound("tài sản");
        if (Database.count("SELECT COUNT(*) FROM asset_loans WHERE asset_id = ? AND status = 'APPROVED'", ctx.idParam()) > 0) throw ApiException.conflict("Đồ đang có người mượn, hãy đánh dấu đã trả trước");
        Database.update("DELETE FROM assets WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "ASSET_DELETE", "ASSET", ctx.idParam(), "Xóa tài sản " + a.get("name"));
        return Map.of("ok", true);
    }

    static Object handleLoan(Ctx ctx) {
        AuthUser by = ctx.requirePermission("ASSET_MANAGE");
        long id = ctx.idParam();
        String act = ctx.pathParams.get("action");
        Map<String, Object> l = Database.queryOne("SELECT l.*, a.name AS asset_name FROM asset_loans l JOIN assets a ON a.id = l.asset_id WHERE l.id = ?", id);
        if (l == null) throw ApiException.notFound("yêu cầu mượn");
        String st = String.valueOf(l.get("status"));
        String note = clean(ctx.str("note"), 300, "ghi chú", false);
        long uid = l.get("userId") == null ? 0 : ((Number) l.get("userId")).longValue();
        String asset = (String) l.get("assetName");
        switch (act) {
            case "approve" -> {
                if (!"REQUESTED".equals(st)) throw ApiException.conflict("Yêu cầu này đã được xử lý");
                if (Database.count("SELECT COUNT(*) FROM asset_loans WHERE asset_id = ? AND status = 'APPROVED' AND id <> ? AND NOT (due_date < ? OR from_date > ?)", l.get("assetId"), id,
                        LocalDate.parse(String.valueOf(l.get("fromDate"))), LocalDate.parse(String.valueOf(l.get("dueDate")))) > 0)
                    throw ApiException.conflict("Trùng lịch với một lượt mượn đã duyệt");
                Database.update("UPDATE asset_loans SET status = 'APPROVED', note = ?, handled_by = ? WHERE id = ?", note, by.id(), id);
                Database.update("UPDATE assets SET status = 'BORROWED' WHERE id = ? AND status = 'AVAILABLE'", l.get("assetId"));
                if (uid > 0) NotificationService.notify(uid, "LOAN", "Được duyệt mượn " + asset, "Nhớ trả trước ngày " + l.get("dueDate") + (note == null ? "" : ". " + note), "muon-do.html", by.id());
            }
            case "reject" -> {
                if (!"REQUESTED".equals(st)) throw ApiException.conflict("Yêu cầu này đã được xử lý");
                Database.update("UPDATE asset_loans SET status = 'REJECTED', note = ?, handled_by = ? WHERE id = ?", note, by.id(), id);
                if (uid > 0) NotificationService.notify(uid, "LOAN", "Chưa duyệt mượn " + asset, note, "muon-do.html", by.id());
            }
            case "return" -> {
                if (!"APPROVED".equals(st)) throw ApiException.conflict("Chỉ đánh dấu trả cho lượt đang mượn");
                Database.update("UPDATE asset_loans SET status = 'RETURNED', returned_at = NOW(), note = COALESCE(?, note), handled_by = ? WHERE id = ?", note, by.id(), id);
                if (Database.count("SELECT COUNT(*) FROM asset_loans WHERE asset_id = ? AND status = 'APPROVED'", l.get("assetId")) == 0)
                    Database.update("UPDATE assets SET status = 'AVAILABLE' WHERE id = ? AND status = 'BORROWED'", l.get("assetId"));
                if (uid > 0) NotificationService.notify(uid, "LOAN", "Đã ghi nhận bạn trả " + asset, "Cảm ơn bạn!", "muon-do.html", by.id());
            }
            default -> throw ApiException.notFound("thao tác");
        }
        AuditService.action(ctx, "LOAN_" + act.toUpperCase(Locale.ROOT), "ASSET", ((Number) l.get("assetId")).longValue(), switch (act) {
            case "approve" -> "Duyệt cho mượn " + asset;
            case "reject" -> "Từ chối cho mượn " + asset;
            default -> "Ghi nhận trả " + asset;
        });
        return Map.of("ok", true);
    }

    /** Nhắc trả đồ: còn 1 ngày và quá hạn (mỗi lượt tối đa 1 lần/ngày). */
    public static void loanReminders() {
        LocalDate today = LocalDate.now(DashboardController.zone());
        for (var l : Database.query("SELECT l.id, l.user_id, l.due_date, a.name FROM asset_loans l JOIN assets a ON a.id = l.asset_id WHERE l.status = 'APPROVED' " +
                "AND l.due_date <= ? AND (l.reminded_at IS NULL OR l.reminded_at < ?)", today.plusDays(1), today)) {
            LocalDate due = LocalDate.parse(String.valueOf(l.get("dueDate")));
            Database.update("UPDATE asset_loans SET reminded_at = ? WHERE id = ?", today, l.get("id"));
            if (l.get("userId") == null) continue;
            long uid = ((Number) l.get("userId")).longValue();
            if (due.isBefore(today)) {
                NotificationService.notify(uid, "LOAN", "Quá hạn trả " + l.get("name"), "Hạn trả là " + due + ". Hãy trả sớm cho ban điều phối.", "muon-do.html", null);
                if (due.plusDays(1).equals(today))
                    NotificationService.notifyMany(managers("ASSET_MANAGE"), "LOAN", "Có đồ quá hạn chưa trả: " + l.get("name"), "Hạn " + due, "admin/tai-san.html", null);
            } else NotificationService.notify(uid, "LOAN", "Nhắc trả " + l.get("name") + (due.equals(today) ? " hôm nay" : " ngày mai"), "Hạn trả " + due, "muon-do.html", null);
        }
    }

    // ================= Biên bản họp (bảng tin nội bộ) =================

    static Object meetings(Ctx ctx) {
        ctx.requirePermission("STAFF_BOARD");
        return Map.of("meetings", Database.query("SELECT m.id, m.title, m.meeting_date, m.raw_notes, m.summary, m.decisions, m.action_items, m.meet_link, m.created_at, m.updated_at, " +
                "x.full_name AS created_name FROM meeting_notes m LEFT JOIN users x ON x.id = m.created_by ORDER BY m.meeting_date DESC, m.id DESC LIMIT 100"),
                "staff", Database.query("SELECT id, full_name FROM users WHERE role IN ('ADMIN','LEADER') AND status = 'ACTIVE' ORDER BY full_name"),
                "aiAvailable", AiService.available());
    }

    static Object saveMeeting(Ctx ctx, Long id) {
        AuthUser u = ctx.requirePermission("STAFF_BOARD");
        String title = clean(ctx.str("title"), 200, "tên cuộc họp", true);
        LocalDate d = ctx.date("meetingDate");
        if (d == null) d = LocalDate.now(DashboardController.zone());
        String raw = clean(ctx.str("rawNotes"), 20000, "ghi chép", false);
        String summary = clean(ctx.str("summary"), 5000, "tóm tắt", false);
        String decisions = clean(ctx.str("decisions"), 5000, "quyết định", false);
        String link = Objects.toString(ctx.str("meetLink"), "").trim();
        if (ctx.body().path("newRoom").asBoolean(false)) link = Meet.link(title);
        if (!link.isEmpty() && !Meet.isMeetUrl(link)) throw ApiException.badRequest("Link phòng họp cần bắt đầu bằng https://");
        ArrayNode items = Json.M.createArrayNode();
        for (JsonNode a : ctx.body().path("actionItems")) {
            String task = a.path("task").asText("").trim();
            if (task.isEmpty()) continue;
            ObjectNode o = items.addObject();
            o.put("task", task.length() > 200 ? task.substring(0, 200) : task);
            o.put("owner", a.path("owner").asText("").length() > 80 ? a.path("owner").asText().substring(0, 80) : a.path("owner").asText(""));
            o.put("due", a.path("due").asText("").matches("^\\d{4}-\\d{2}-\\d{2}$") ? a.path("due").asText() : "");
            o.put("done", a.path("done").asBoolean(false));
            if (items.size() >= 30) break;
        }
        if (id == null) {
            long nid = Database.insert("INSERT INTO meeting_notes(title, meeting_date, raw_notes, summary, decisions, action_items, meet_link, created_by) VALUES (?,?,?,?,?,?::jsonb,?,?)",
                    title, d, raw, summary, decisions, items.toString(), link.isEmpty() ? null : link, u.id());
            AuditService.action(ctx, "MEETING_CREATE", "MEETING", nid, "Tạo biên bản họp \"" + title + "\"");
            ctx.status = 201;
            return Map.of("id", nid, "meetLink", link);
        }
        if (Database.update("UPDATE meeting_notes SET title = ?, meeting_date = ?, raw_notes = ?, summary = ?, decisions = ?, action_items = ?::jsonb, meet_link = ?, updated_at = NOW() WHERE id = ?",
                title, d, raw, summary, decisions, items.toString(), link.isEmpty() ? null : link, id) == 0) throw ApiException.notFound("biên bản");
        return Map.of("ok", true, "meetLink", link);
    }

    static Object deleteMeeting(Ctx ctx) {
        ctx.requirePermission("STAFF_BOARD");
        Map<String, Object> m = Database.queryOne("SELECT title FROM meeting_notes WHERE id = ?", ctx.idParam());
        if (m == null) throw ApiException.notFound("biên bản");
        Database.update("DELETE FROM meeting_notes WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "MEETING_DELETE", "MEETING", ctx.idParam(), "Xóa biên bản họp \"" + m.get("title") + "\"");
        return Map.of("ok", true);
    }

    /** AI đọc ghi chép thô → tóm tắt, quyết định, việc cần làm (ai, hạn). Lưu luôn vào biên bản. */
    static Object meetingAi(Ctx ctx) {
        AuthUser u = ctx.requirePermission("STAFF_BOARD");
        Map<String, Object> m = Database.queryOne("SELECT title, meeting_date, raw_notes FROM meeting_notes WHERE id = ?", ctx.idParam());
        if (m == null) throw ApiException.notFound("biên bản");
        String raw = Objects.toString(m.get("rawNotes"), "").trim();
        if (raw.length() < 20) throw ApiException.badRequest("Hãy dán ghi chép cuộc họp (ít nhất vài câu) rồi bấm lưu trước");
        if (!AiService.available()) throw ApiException.badRequest(AiAssist.NO_AI);
        JsonNode j = AiAssist.json("Bạn là thư ký ban điều phối một cộng đồng sinh viên. Đọc ghi chép cuộc họp và viết biên bản tiếng Việt. Chỉ dùng thông tin có trong ghi chép, không bịa. " +
                        "Ngày họp: " + m.get("meetingDate") + ". Trả JSON {\"summary\": tóm tắt 3-5 câu, \"decisions\": [các quyết định, mỗi ý 1 câu], " +
                        "\"actionItems\": [{\"task\": việc cần làm, \"owner\": tên người phụ trách nếu có, \"due\": hạn dạng YYYY-MM-DD nếu ghi chép có nói, không thì \"\"}]}",
                "Cuộc họp: " + m.get("title") + "\n\n" + (raw.length() > 12000 ? raw.substring(0, 12000) : raw), u, "meeting", 1500);
        if (j == null) throw new ApiException(502, "AI đang bận, hãy thử lại sau");
        StringBuilder dec = new StringBuilder();
        for (JsonNode x : j.path("decisions")) dec.append("• ").append(x.asText()).append("\n");
        ArrayNode items = Json.M.createArrayNode();
        for (JsonNode a : j.path("actionItems")) {
            ObjectNode o = items.addObject();
            o.put("task", a.path("task").asText(""));
            o.put("owner", a.path("owner").asText(""));
            o.put("due", a.path("due").asText("").matches("^\\d{4}-\\d{2}-\\d{2}$") ? a.path("due").asText() : "");
            o.put("done", false);
        }
        Database.update("UPDATE meeting_notes SET summary = ?, decisions = ?, action_items = ?::jsonb, updated_at = NOW() WHERE id = ?",
                j.path("summary").asText(""), dec.toString().trim(), items.toString(), ctx.idParam());
        return Map.of("summary", j.path("summary").asText(""), "decisions", dec.toString().trim(), "actionItems", items);
    }

    /** Đăng tóm tắt biên bản vào kênh chat nội bộ #ban-dieu-phoi và báo ban điều phối. */
    static Object shareMeeting(Ctx ctx) {
        AuthUser u = ctx.requirePermission("STAFF_BOARD");
        Map<String, Object> m = Database.queryOne("SELECT title, meeting_date, summary, decisions, action_items, meet_link FROM meeting_notes WHERE id = ?", ctx.idParam());
        if (m == null) throw ApiException.notFound("biên bản");
        StringBuilder sb = new StringBuilder("📝 Biên bản: " + m.get("title") + " (" + m.get("meetingDate") + ")\n");
        if (m.get("summary") != null) sb.append(m.get("summary")).append("\n");
        if (m.get("decisions") != null && !String.valueOf(m.get("decisions")).isBlank()) sb.append("Quyết định:\n").append(m.get("decisions")).append("\n");
        JsonNode items = (JsonNode) m.get("actionItems");
        if (items != null && items.size() > 0) {
            sb.append("Việc cần làm:\n");
            for (JsonNode a : items) sb.append("• ").append(a.path("task").asText()).append(a.path("owner").asText("").isEmpty() ? "" : " – " + a.path("owner").asText())
                    .append(a.path("due").asText("").isEmpty() ? "" : " (hạn " + a.path("due").asText() + ")").append("\n");
        }
        String body = sb.toString().trim();
        if (body.length() > 1990) body = body.substring(0, 1990) + "…";
        Map<String, Object> ch = Database.queryOne("SELECT id FROM chat_channels WHERE slug = 'ban-dieu-phoi'");
        if (ch == null) { CommunityService.ensureChannels(); ch = Database.queryOne("SELECT id FROM chat_channels WHERE slug = 'ban-dieu-phoi'"); }
        long mid = Database.insert("INSERT INTO chat_messages(channel_id, user_id, body) VALUES (?,?,?)", ch.get("id"), u.id(), body);
        LiveBus.chat(((Number) ch.get("id")).longValue(), mid);
        List<Long> staff = new ArrayList<>();
        for (var r : Database.query("SELECT id FROM users WHERE role IN ('ADMIN','LEADER') AND status = 'ACTIVE'")) staff.add(((Number) r.get("id")).longValue());
        NotificationService.notifyMany(staff, "ANNOUNCE", u.fullName() + " chia sẻ biên bản họp: " + m.get("title"), NotificationService.snippet(Objects.toString(m.get("summary"), ""), 160), "admin/noi-bo.html", u.id());
        return Map.of("ok", true, "message", "Đã đăng vào kênh #ban-dieu-phoi");
    }
}
