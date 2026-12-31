package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.service.AiService;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.ApprovalHistory;
import vn.metamindcrew.service.NotificationService;
import vn.metamindcrew.service.SettingsService;
import vn.metamindcrew.service.ImportService;
import vn.metamindcrew.util.Xlsx;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.*;

/** Trang Admin: Nội dung, Sự kiện & Dữ liệu + quản lý hồ sơ thành viên công khai và dự án. */
public final class ContentAdminController {

    private ContentAdminController() {}

    /** Giai đoạn thí sinh tiềm năng (theo prospectService của HHT Tuyển sinh). */
    public static final LinkedHashMap<String, String> STAGES = new LinkedHashMap<>();
    static {
        STAGES.put("NEW", "Mới");
        STAGES.put("CONTACTED", "Đã liên hệ");
        STAGES.put("INTERESTED", "Quan tâm");
        STAGES.put("REGISTERED", "Đã đăng ký");
        STAGES.put("ENROLLED", "Đã vào nhóm");
        STAGES.put("LOST", "Không theo nữa");
    }

    public static void register(Router r) {
        // Bài báo
        r.get("/api/admin/articles", ContentAdminController::articles);
        r.post("/api/admin/articles", ctx -> {
            AuthUser u = ctx.requirePermission("ARTICLE_REVIEW");
            long id = saveArticle(ctx, null, "APPROVED", u);
            AuditService.action(ctx, "ARTICLE_CREATE", "ARTICLE", id, "Thêm bài báo \"" + ctx.str("title") + "\"");
            ctx.status = 201;
            return Map.of("id", id);
        });
        r.put("/api/admin/articles/{id}", ctx -> {
            AuthUser u = ctx.requirePermission("ARTICLE_REVIEW");
            saveArticle(ctx, ctx.idParam(), null, u);
            AuditService.action(ctx, "ARTICLE_UPDATE", "ARTICLE", ctx.idParam(), "Sửa bài báo #" + ctx.idParam());
            return Map.of("ok", true);
        });
        r.delete("/api/admin/articles/{id}", ContentAdminController::deleteArticle);
        r.post("/api/admin/articles/{id}/approve", ctx -> review(ctx, "APPROVED"));
        r.post("/api/admin/articles/{id}/request-revision", ctx -> review(ctx, "REVISION"));
        r.post("/api/admin/articles/{id}/reject", ctx -> review(ctx, "REJECTED"));

        // Sự kiện
        r.get("/api/admin/events", ContentAdminController::events);
        r.post("/api/admin/events", ctx -> saveEvent(ctx, null));
        r.put("/api/admin/events/{id}", ctx -> saveEvent(ctx, ctx.idParam()));
        r.delete("/api/admin/events/{id}", ContentAdminController::deleteEvent);

        // Thí sinh tiềm năng
        r.get("/api/admin/candidates", ContentAdminController::candidates);
        r.post("/api/admin/candidates", ContentAdminController::createCandidate);
        r.get("/api/admin/candidates/export", ContentAdminController::exportCandidates);
        r.put("/api/admin/candidates/{id}", ContentAdminController::updateCandidate);
        r.post("/api/admin/candidates/{id}/invite", ContentAdminController::invite);
        r.delete("/api/admin/candidates/{id}", ContentAdminController::deleteCandidate);

        // Kiểm tra dữ liệu
        r.get("/api/admin/data-check", ContentAdminController::dataCheck);

        // Nhập dữ liệu nhanh bằng AI theo lô
        r.get("/api/admin/import", ctx -> { ctx.requirePermission("IMPORT_DATA"); return Map.of("batches", ImportService.list(), "aiAvailable", AiService.available()); });
        r.post("/api/admin/import/file", ctx -> {
            ctx.requirePermission("IMPORT_DATA");
            String name = ctx.required("fileName", "tên tệp");
            String b64 = ctx.required("dataBase64", "nội dung tệp");
            byte[] data;
            try { data = Base64.getDecoder().decode(b64.replaceFirst("^data:[^,]*,", "")); }
            catch (IllegalArgumentException e) { throw ApiException.badRequest("Tệp tải lên bị lỗi, hãy chọn lại"); }
            if (data.length > 6 * 1024 * 1024) throw ApiException.badRequest("Tệp tối đa 6MB");
            ctx.status = 201;
            return ImportService.createFromFile(name, data, ctx);
        });
        r.post("/api/admin/import/paste", ctx -> {
            ctx.requirePermission("IMPORT_DATA");
            ctx.status = 201;
            return ImportService.createFromPaste(ctx.required("text", "nội dung dán"), ctx.str("title"), ctx);
        });
        r.post("/api/admin/import/command", ctx -> {
            ctx.requirePermission("IMPORT_DATA");
            ctx.status = 201;
            return ImportService.createFromCommand(ctx.required("text", "yêu cầu"), ctx);
        });
        r.get("/api/admin/import/{id}", ctx -> { ctx.requirePermission("IMPORT_DATA"); return ImportService.get(ctx.idParam()); });
        r.put("/api/admin/import/{id}/tables/{t}", ctx -> {
            ctx.requirePermission("IMPORT_DATA");
            int t;
            try { t = Integer.parseInt(ctx.pathParams.get("t")); } catch (NumberFormatException e) { throw ApiException.badRequest("Bảng không hợp lệ"); }
            return ImportService.setTable(ctx.idParam(), t, ctx.body());
        });
        r.put("/api/admin/import/{id}/rows", ctx -> { ctx.requirePermission("IMPORT_DATA"); return ImportService.setRows(ctx.idParam(), ctx.body()); });
        r.post("/api/admin/import/{id}/apply", ctx -> { ctx.requirePermission("IMPORT_DATA"); return ImportService.apply(ctx.idParam(), ctx); });
        r.delete("/api/admin/import/{id}", ctx -> { ctx.requirePermission("IMPORT_DATA"); return ImportService.discard(ctx.idParam(), ctx); });

        // Hồ sơ thành viên công khai & dự án
        r.get("/api/admin/profiles", ctx -> { ctx.requirePermission("STAFF_VIEW"); return Map.of("profiles", Database.query("SELECT * FROM members ORDER BY sort_order, id")); });
        r.post("/api/admin/profiles", ctx -> saveProfile(ctx, null));
        r.put("/api/admin/profiles/{id}", ctx -> saveProfile(ctx, ctx.idParam()));
        r.delete("/api/admin/profiles/{id}", ContentAdminController::deleteProfile);
        r.get("/api/admin/projects", ContentAdminController::projects);
        r.post("/api/admin/projects", ctx -> saveProject(ctx, null));
        r.put("/api/admin/projects/{id}", ctx -> saveProject(ctx, ctx.idParam()));
        r.delete("/api/admin/projects/{id}", ContentAdminController::deleteProject);
    }

    // ===================== BÀI BÁO =====================

    static Object articles(Ctx ctx) {
        ctx.requirePermission("ARTICLE_REVIEW");
        String status = Optional.ofNullable(ctx.q("status")).orElse("PENDING").toUpperCase();
        List<Map<String, Object>> list = "ALL".equals(status)
                ? Database.query("SELECT id, source, published_date, title, summary, url, status, review_note, submitted_name, created_at, leader_ok_at, (SELECT full_name FROM users x WHERE x.id = articles.leader_ok_by) AS leader_ok_name FROM articles ORDER BY created_at DESC LIMIT 200")
                : Database.query("SELECT id, source, published_date, title, summary, url, status, review_note, submitted_name, created_at, leader_ok_at, (SELECT full_name FROM users x WHERE x.id = articles.leader_ok_by) AS leader_ok_name FROM articles WHERE status = ? ORDER BY created_at DESC", status);
        PublicController.attachArticleMembers(list);
        return Map.of("articles", list, "counts", Database.query("SELECT status, COUNT(*) AS count FROM articles GROUP BY status"),
                "twoStep", SettingsService.flag("approval_two_step", true), "isAdmin", ctx.user.isAdmin());
    }

    /** Tạo/sửa bài báo; memberSlugs là danh sách slug thành viên được nhắc đến. */
    static long saveArticle(Ctx ctx, Long id, String newStatus, AuthUser u) {
        String title = id == null ? ctx.required("title", "tiêu đề bài báo") : ctx.str("title");
        String source = id == null ? ctx.required("source", "nguồn báo") : ctx.str("source");
        if (title != null && title.length() > 300) throw ApiException.badRequest("Tiêu đề tối đa 300 ký tự");
        String url = ctx.str("url");
        if (url != null && !url.matches("^https?://.+")) throw ApiException.badRequest("Liên kết phải bắt đầu bằng http:// hoặc https://");
        LocalDate date = ctx.date("publishedDate");
        return Database.tx(() -> {
            long aid;
            if (id == null) {
                aid = Database.insert("INSERT INTO articles(source, published_date, title, summary, url, status, submitted_by, submitted_name) VALUES (?,?,?,?,?,?,?,?)",
                        source, date, title, ctx.str("summary"), url, newStatus, u.id(), u.fullName());
            } else {
                aid = id;
                int n = Database.update("UPDATE articles SET source = COALESCE(?, source), published_date = COALESCE(?, published_date), title = COALESCE(?, title), " +
                        "summary = COALESCE(?, summary), url = COALESCE(?, url), updated_at = NOW() WHERE id = ?", source, date, title, ctx.str("summary"), url, id);
                if (n == 0) throw ApiException.notFound("bài báo");
            }
            JsonNode slugs = ctx.body().get("memberSlugs");
            if (slugs != null && slugs.isArray()) {
                Database.update("DELETE FROM article_members WHERE article_id = ?", aid);
                for (JsonNode s : slugs) {
                    Database.update("INSERT INTO article_members(article_id, member_id) SELECT ?, id FROM members WHERE slug = ? ON CONFLICT DO NOTHING", aid, s.asText());
                }
            }
            return aid;
        });
    }

    static Object review(Ctx ctx, String status) {
        AuthUser by = ctx.requirePermission("ARTICLE_REVIEW");
        long id = ctx.idParam();
        Map<String, Object> a = Database.queryOne("SELECT title, status, leader_ok_by, submitted_by FROM articles WHERE id = ?", id);
        if (a == null) throw ApiException.notFound("bài báo");
        String note = ctx.maxLen("note", "Ghi chú", 1000);
        if ("REVISION".equals(status) && note == null) throw ApiException.badRequest("Hãy ghi rõ cần sửa gì để người gửi biết");
        // Duyệt 2 bước: Leader duyệt trước (bài vẫn chờ), Admin duyệt cuối mới đăng
        if ("APPROVED".equals(status) && !by.isAdmin() && SettingsService.flag("approval_two_step", true)) {
            if (a.get("leaderOkBy") != null) throw ApiException.conflict("Bài này đã qua bước Leader, đang chờ Admin duyệt cuối");
            Database.update("UPDATE articles SET leader_ok_by = ?, leader_ok_at = NOW(), review_note = COALESCE(?, review_note), updated_at = NOW() WHERE id = ?", by.id(), note, id);
            ApprovalHistory.add("ARTICLE", id, "LEADER", "LEADER_OK", note, by.id());
            NotificationService.notifyMany(NotificationService.admins(), "MOD", by.fullName() + " đã duyệt bước 1 bài báo, chờ Admin duyệt cuối",
                    NotificationService.snippet((String) a.get("title"), 140), "admin/duyet-bai-bao.html", by.id());
            AuditService.action(ctx, "ARTICLE_LEADER_OK", "ARTICLE", id, "Leader duyệt bước 1 bài báo \"" + a.get("title") + "\"");
            return Map.of("ok", true, "step", "LEADER_OK", "message", "Đã duyệt bước 1. Bài chờ Admin duyệt cuối.");
        }
        Database.update("UPDATE articles SET status = ?, review_note = ?, updated_at = NOW()" + ("APPROVED".equals(status) ? "" : ", leader_ok_by = NULL, leader_ok_at = NULL") + " WHERE id = ?", status, note, id);
        ApprovalHistory.add("ARTICLE", id, by.isAdmin() ? "ADMIN" : "LEADER", status, note, by.id());
        if (a.get("submittedBy") != null) {
            String t = switch (status) { case "APPROVED" -> "Bài báo của bạn đã được đăng"; case "REVISION" -> "Bài báo của bạn cần sửa thêm"; default -> "Bài báo của bạn chưa được duyệt"; };
            NotificationService.notify(((Number) a.get("submittedBy")).longValue(), "REVIEW", t, note != null ? note : NotificationService.snippet((String) a.get("title"), 140), "tai-khoan.html#bai-bao", by.id());
        }
        String verb = switch (status) {
            case "APPROVED" -> "Duyệt đăng bài báo";
            case "REVISION" -> "Yêu cầu sửa bài báo";
            default -> "Từ chối bài báo";
        };
        AuditService.action(ctx, "ARTICLE_" + status, "ARTICLE", id, Map.of("status", Map.of("from", a.get("status"), "to", status), "note", note == null ? "" : note),
                verb + " \"" + a.get("title") + "\"");
        return Map.of("ok", true);
    }

    static Object deleteArticle(Ctx ctx) {
        ctx.requirePermission("ARTICLE_DELETE");
        Map<String, Object> a = Database.queryOne("SELECT title FROM articles WHERE id = ?", ctx.idParam());
        if (a == null) throw ApiException.notFound("bài báo");
        Database.update("DELETE FROM articles WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "ARTICLE_DELETE", "ARTICLE", ctx.idParam(), "Xóa bài báo \"" + a.get("title") + "\"");
        return Map.of("ok", true);
    }

    // ===================== SỰ KIỆN =====================

    static Object events(Ctx ctx) {
        ctx.requirePermission("EVENT_MANAGE");
        boolean all = "all".equals(ctx.q("scope"));
        return Map.of("events", Database.query("SELECT id, title, event_date, location, registrations, is_open, description, capacity, start_time, end_time, form_fields, certificate_enabled, is_online, meet_link, survey_enabled, survey_sent_at, " +
                "(SELECT COUNT(*) FROM event_registrations r WHERE r.event_id = events.id) AS registered, (SELECT COUNT(*) FROM event_registrations r WHERE r.event_id = events.id AND r.checked_in_at IS NOT NULL) AS checked_in, " +
                "(SELECT COUNT(*) FROM survey_responses s WHERE s.event_id = events.id) AS survey_count, (SELECT ROUND(AVG(rating)::numeric, 1) FROM survey_responses s WHERE s.event_id = events.id) AS survey_avg FROM events " +
                (all ? "" : "WHERE event_date >= CURRENT_DATE ") + "ORDER BY event_date"),
                "upcoming", Database.count("SELECT COUNT(*) FROM events WHERE event_date >= CURRENT_DATE"));
    }

    static Object saveEvent(Ctx ctx, Long id) {
        ctx.requirePermission("EVENT_MANAGE");
        String title = id == null ? ctx.required("title", "tên sự kiện") : ctx.str("title");
        LocalDate date = ctx.date("eventDate");
        if (id == null && date == null) throw ApiException.badRequest("Vui lòng chọn ngày diễn ra");
        Integer reg = ctx.integer("registrations");
        if (reg != null && reg < 0) throw ApiException.badRequest("Số đăng ký không được âm");
        Boolean open = ctx.bool("isOpen");
        Integer cap = ctx.integer("capacity");
        if (cap != null && cap < 1) cap = null;
        String st = hhmm(ctx.str("startTime")), et = hhmm(ctx.str("endTime"));
        String form = ctx.body().has("formFields") ? formFields(ctx.body().path("formFields")) : null;
        Boolean cert = ctx.bool("certificateEnabled");
        Boolean online = ctx.bool("isOnline"), survey = ctx.bool("surveyEnabled");
        String meet = ctx.str("meetLink");
        if (meet != null) meet = meet.trim();
        if (Boolean.TRUE.equals(online) && (meet == null || meet.isEmpty())) meet = vn.metamindcrew.util.Meet.link(title == null ? "Su-kien" : title);
        if (meet != null && !meet.isEmpty() && !vn.metamindcrew.util.Meet.isMeetUrl(meet)) throw ApiException.badRequest("Link phòng họp cần bắt đầu bằng https://");
        if (meet != null && meet.isEmpty()) meet = null;
        if (id == null) {
            long nid = Database.insert("INSERT INTO events(title, event_date, location, registrations, is_open, description, capacity, start_time, end_time, form_fields, certificate_enabled, is_online, meet_link, survey_enabled) VALUES (?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?)",
                    title, date, ctx.str("location"), reg == null ? 0 : reg, open == null || open, ctx.str("description"), cap, st, et, form, cert == null || cert,
                    Boolean.TRUE.equals(online), meet, survey == null || survey);
            AuditService.action(ctx, "EVENT_CREATE", "EVENT", nid, "Tạo sự kiện \"" + title + "\"");
            ctx.status = 201;
            return Map.of("id", nid);
        }
        if (online != null || ctx.body().has("meetLink") || survey != null)
            Database.update("UPDATE events SET is_online = COALESCE(?, is_online), meet_link = CASE WHEN ? THEN ? ELSE meet_link END, survey_enabled = COALESCE(?, survey_enabled) WHERE id = ?",
                    online, ctx.body().has("meetLink") || Boolean.TRUE.equals(online), meet, survey, id);
        Map<String, Object> cur = Database.queryOne("SELECT title, event_date, location, registrations, is_open FROM events WHERE id = ?", id);
        if (cur == null) throw ApiException.notFound("sự kiện");
        Database.update("UPDATE events SET title = COALESCE(?, title), event_date = COALESCE(?, event_date), location = COALESCE(?, location), " +
                "registrations = COALESCE(?, registrations), is_open = COALESCE(?, is_open), description = COALESCE(?, description), " +
                "capacity = CASE WHEN ? THEN ? ELSE capacity END, " +
                "start_time = CASE WHEN ? THEN ? ELSE start_time END, end_time = CASE WHEN ? THEN ? ELSE end_time END, " +
                "form_fields = CASE WHEN ? THEN ?::jsonb ELSE form_fields END, certificate_enabled = COALESCE(?, certificate_enabled) WHERE id = ?",
                title, date, ctx.str("location"), reg, open, ctx.str("description"), ctx.body().has("capacity"), cap,
                ctx.body().has("startTime"), st, ctx.body().has("endTime"), et, ctx.body().has("formFields"), form, cert, id);
        Map<String, Object> next = new HashMap<>();
        next.put("title", title); next.put("eventDate", date == null ? null : date.toString()); next.put("location", ctx.str("location"));
        next.put("registrations", reg); next.put("isOpen", open);
        AuditService.action(ctx, "EVENT_UPDATE", "EVENT", id, AuditService.diff(cur, next, "title", "eventDate", "location", "registrations", "isOpen"),
                "Cập nhật sự kiện \"" + cur.get("title") + "\"");
        return Map.of("ok", true);
    }

    static String hhmm(String v) {
        if (v == null || v.isBlank()) return null;
        if (!v.trim().matches("^([01]\\d|2[0-3]):[0-5]\\d$")) throw ApiException.badRequest("Giờ không hợp lệ (HH:mm)");
        return v.trim();
    }

    /** Biểu mẫu đăng ký: tối đa 10 câu hỏi; loại text | textarea | select | checkbox. */
    static String formFields(com.fasterxml.jackson.databind.JsonNode arr) {
        if (arr == null || !arr.isArray() || arr.isEmpty()) return null;
        if (arr.size() > 10) throw ApiException.badRequest("Biểu mẫu tối đa 10 câu hỏi");
        var out = vn.metamindcrew.http.Json.M.createArrayNode();
        int i = 0;
        for (var f : arr) {
            String label = f.path("label").asText("").trim();
            if (label.isEmpty()) continue;
            if (label.length() > 120) throw ApiException.badRequest("Câu hỏi tối đa 120 ký tự");
            String type = f.path("type").asText("text");
            if (!Set.of("text", "textarea", "select", "checkbox").contains(type)) type = "text";
            var o = out.addObject();
            o.put("key", "q" + (++i));
            o.put("label", label);
            o.put("type", type);
            o.put("required", f.path("required").asBoolean(false));
            if ("select".equals(type)) {
                var opts = o.putArray("options");
                for (var x : f.path("options")) { String t = x.asText("").trim(); if (!t.isEmpty() && opts.size() < 20) opts.add(t.length() > 80 ? t.substring(0, 80) : t); }
                if (opts.isEmpty()) throw ApiException.badRequest("Câu hỏi chọn \"" + label + "\" cần ít nhất một lựa chọn");
            }
        }
        return out.isEmpty() ? null : out.toString();
    }

    static Object deleteEvent(Ctx ctx) {
        ctx.requirePermission("EVENT_MANAGE");
        Map<String, Object> e = Database.queryOne("SELECT title FROM events WHERE id = ?", ctx.idParam());
        if (e == null) throw ApiException.notFound("sự kiện");
        Database.update("DELETE FROM events WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "EVENT_DELETE", "EVENT", ctx.idParam(), "Xóa sự kiện \"" + e.get("title") + "\"");
        return Map.of("ok", true);
    }

    // ===================== THÍ SINH TIỀM NĂNG =====================

    private static final String CAND_FIELDS = "id, full_name, school, year_label, strength, score, email, phone, status, stage, note, source, last_contact_at, created_at, updated_at";

    static Object candidates(Ctx ctx) {
        ctx.requirePermission("PROSPECT_MANAGE");
        StringBuilder sql = new StringBuilder("SELECT " + CAND_FIELDS + " FROM candidates WHERE 1=1");
        List<Object> args = new ArrayList<>();
        String stage = ctx.q("stage");
        if (stage != null && !"ALL".equalsIgnoreCase(stage)) { sql.append(" AND stage = ?"); args.add(stage.toUpperCase()); }
        else if (stage == null) sql.append(" AND stage NOT IN ('ENROLLED','LOST')");
        String q = ctx.q("q");
        if (q != null) {
            sql.append(" AND (full_name ILIKE ? OR school ILIKE ? OR email ILIKE ? OR phone ILIKE ? OR strength ILIKE ?)");
            for (int i = 0; i < 5; i++) args.add("%" + q + "%");
        }
        sql.append(" ORDER BY score DESC NULLS LAST, created_at DESC LIMIT 300");
        List<Map<String, Object>> list = Database.query(sql.toString(), args.toArray());
        list.forEach(c -> c.put("stageLabel", STAGES.getOrDefault((String) c.get("stage"), (String) c.get("stage"))));
        Map<String, Long> counts = new LinkedHashMap<>();
        STAGES.keySet().forEach(k -> counts.put(k, 0L));
        for (var row : Database.query("SELECT stage, COUNT(*) AS n FROM candidates GROUP BY stage")) counts.put((String) row.get("stage"), ((Number) row.get("n")).longValue());
        return Map.of("candidates", list, "stages", STAGES, "counts", counts);
    }

    private static void checkCandidate(Ctx ctx) {
        Integer score = ctx.integer("score");
        if (score != null && (score < 0 || score > 100)) throw ApiException.badRequest("Điểm đánh giá từ 0 đến 100");
        String email = ctx.str("email");
        if (email != null && !email.matches("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$")) throw ApiException.badRequest("Email không hợp lệ");
        String phone = ctx.str("phone");
        if (phone != null && !phone.replaceAll("[\\s.-]", "").matches("^\\+?\\d{9,12}$")) throw ApiException.badRequest("Số điện thoại không hợp lệ");
        String stage = ctx.str("stage");
        if (stage != null && !STAGES.containsKey(stage)) throw ApiException.badRequest("Giai đoạn không hợp lệ");
    }

    static Object createCandidate(Ctx ctx) {
        ctx.requirePermission("PROSPECT_MANAGE");
        String name = ctx.required("fullName", "họ tên ứng viên");
        checkCandidate(ctx);
        String phone = ctx.str("phone");
        long id = Database.insert("INSERT INTO candidates(full_name, school, year_label, strength, score, email, phone, stage, note, source) VALUES (?,?,?,?,?,?,?, COALESCE(?, 'NEW'),?,?)",
                name, ctx.str("school"), ctx.str("yearLabel"), ctx.str("strength"), ctx.integer("score"), ctx.str("email"),
                phone == null ? null : phone.replaceAll("[\\s.-]", ""), ctx.str("stage"), ctx.maxLen("note", "Ghi chú", 2000), ctx.maxLen("source", "Nguồn", 60));
        AuditService.action(ctx, "PROSPECT_CREATE", "CANDIDATE", id, "Thêm thí sinh tiềm năng " + name);
        ctx.status = 201;
        return Map.of("id", id);
    }

    static Object updateCandidate(Ctx ctx) {
        ctx.requirePermission("PROSPECT_MANAGE");
        long id = ctx.idParam();
        Map<String, Object> cur = Database.queryOne("SELECT " + CAND_FIELDS + " FROM candidates WHERE id = ?", id);
        if (cur == null) throw ApiException.notFound("ứng viên");
        checkCandidate(ctx);
        String stage = ctx.str("stage");
        String phone = ctx.str("phone");
        boolean contacted = Boolean.TRUE.equals(ctx.bool("contacted")) || (stage != null && !stage.equals(cur.get("stage")) && !"NEW".equals(stage));
        Database.update("UPDATE candidates SET full_name = COALESCE(?, full_name), school = COALESCE(?, school), year_label = COALESCE(?, year_label), " +
                        "strength = COALESCE(?, strength), score = COALESCE(?, score), email = COALESCE(?, email), phone = COALESCE(?, phone), stage = COALESCE(?, stage), " +
                        "note = COALESCE(?, note), source = COALESCE(?, source), last_contact_at = CASE WHEN ? THEN NOW() ELSE last_contact_at END, " +
                        "status = CASE WHEN ? = 'ENROLLED' THEN 'JOINED' ELSE status END, updated_at = NOW() WHERE id = ?",
                ctx.maxLen("fullName", "Họ tên", 120), ctx.str("school"), ctx.str("yearLabel"), ctx.str("strength"), ctx.integer("score"), ctx.str("email"),
                phone == null ? null : phone.replaceAll("[\\s.-]", ""), stage, ctx.maxLen("note", "Ghi chú", 2000), ctx.maxLen("source", "Nguồn", 60), contacted, stage, id);
        Map<String, Object> next = new HashMap<>();
        for (String k : List.of("fullName", "school", "strength", "email", "phone", "stage", "note")) next.put(k, ctx.str(k));
        next.put("score", ctx.integer("score"));
        String label = stage != null && !stage.equals(cur.get("stage"))
                ? "Chuyển " + cur.get("fullName") + " sang \"" + STAGES.get(stage) + "\""
                : "Cập nhật thí sinh tiềm năng " + cur.get("fullName");
        AuditService.action(ctx, stage != null && !stage.equals(cur.get("stage")) ? "PROSPECT_STAGE" : "PROSPECT_UPDATE", "CANDIDATE", id,
                AuditService.diff(cur, next, "fullName", "school", "strength", "score", "email", "phone", "stage", "note"), label);
        return Map.of("ok", true);
    }

    static Object invite(Ctx ctx) {
        ctx.requirePermission("PROSPECT_MANAGE");
        Map<String, Object> c = Database.queryOne("SELECT full_name, status FROM candidates WHERE id = ?", ctx.idParam());
        if (c == null) throw ApiException.notFound("ứng viên");
        Database.update("UPDATE candidates SET status = 'INVITED', stage = CASE WHEN stage IN ('NEW','CONTACTED') THEN 'INTERESTED' ELSE stage END, " +
                "last_contact_at = NOW(), updated_at = NOW() WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "PROSPECT_INVITE", "CANDIDATE", ctx.idParam(), "Mời ứng viên " + c.get("fullName") + " vào nhóm");
        return Map.of("ok", true, "message", "Đã đánh dấu mời " + c.get("fullName") + " vào nhóm");
    }

    static Object deleteCandidate(Ctx ctx) {
        ctx.requirePermission("PROSPECT_MANAGE");
        Map<String, Object> c = Database.queryOne("SELECT full_name FROM candidates WHERE id = ?", ctx.idParam());
        if (c == null) throw ApiException.notFound("ứng viên");
        Database.update("DELETE FROM candidates WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "PROSPECT_DELETE", "CANDIDATE", ctx.idParam(), "Xóa thí sinh tiềm năng " + c.get("fullName"));
        return Map.of("ok", true);
    }

    static Object exportCandidates(Ctx ctx) {
        ctx.requirePermission("PROSPECT_MANAGE");
        List<Map<String, Object>> list = Database.query("SELECT " + CAND_FIELDS + " FROM candidates ORDER BY stage, score DESC NULLS LAST");
        List<List<Object>> rows = new ArrayList<>();
        int i = 0;
        for (var c : list) {
            rows.add(Arrays.asList(++i, c.get("fullName"), Objects.toString(c.get("school"), ""), Objects.toString(c.get("yearLabel"), ""),
                    Objects.toString(c.get("strength"), ""), c.get("score") == null ? "" : c.get("score"), Objects.toString(c.get("email"), ""),
                    Objects.toString(c.get("phone"), ""), STAGES.getOrDefault((String) c.get("stage"), ""), Objects.toString(c.get("source"), ""), Objects.toString(c.get("note"), "")));
        }
        byte[] file = Xlsx.write("Thí sinh tiềm năng", "THÍ SINH TIỀM NĂNG META-MIND-CREW – có thông tin liên lạc cá nhân, chỉ dùng nội bộ.",
                List.of("STT", "Họ tên", "Trường", "Năm", "Điểm mạnh", "Điểm", "Email", "Điện thoại", "Giai đoạn", "Nguồn", "Ghi chú"),
                rows, new int[]{6, 24, 26, 10, 30, 8, 26, 14, 16, 16, 36});
        AuditService.action(ctx, "PROSPECT_EXPORT", "CANDIDATE", null, Map.of("count", list.size()), "Xuất " + list.size() + " thí sinh tiềm năng ra Excel");
        return new HttpApp.RawResponse("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", file,
                Map.of("Content-Disposition", "attachment; filename=\"thi-sinh-tiem-nang-" + LocalDate.now() + ".xlsx\"", "Cache-Control", "no-store"));
    }

    // ===================== KIỂM TRA DỮ LIỆU =====================

    static Object dataCheck(Ctx ctx) {
        ctx.requirePermission("DATA_CHECK");
        List<Map<String, Object>> checks = new ArrayList<>();
        checks.add(check("duplicate_email", "Tài khoản", "Tài khoản trùng email", "error",
                "SELECT lower(email) AS label, NULL::bigint AS id FROM users GROUP BY lower(email) HAVING COUNT(*) > 1", "thanh-vien.html"));
        checks.add(check("never_login", "Tài khoản", "Tài khoản tạo hơn 30 ngày chưa đăng nhập lần nào", "info",
                "SELECT full_name || ' (@' || username || ')' AS label, id FROM users WHERE last_login_at IS NULL AND created_at < NOW() - INTERVAL '30 days'", "thanh-vien.html"));
        checks.add(check("placeholder_email", "Tài khoản", "Tài khoản dùng email tạm (chưa có email thật)", "warn",
                "SELECT full_name AS label, id FROM users WHERE email LIKE '%@chua-co-email.metamindcrew.vn'", "thanh-vien.html"));
        checks.add(check("article_no_url", "Bài báo", "Bài báo thiếu liên kết nguồn", "warn",
                "SELECT title AS label, id FROM articles WHERE url IS NULL OR url = ''", "duyet-bai-bao.html"));
        checks.add(check("article_no_member", "Bài báo", "Bài báo đã đăng chưa gắn thành viên nào", "info",
                "SELECT title AS label, id FROM articles a WHERE status = 'APPROVED' AND NOT EXISTS (SELECT 1 FROM article_members m WHERE m.article_id = a.id)", "duyet-bai-bao.html"));
        checks.add(check("article_stale", "Bài báo", "Bài báo chờ duyệt quá 7 ngày", "warn",
                "SELECT title AS label, id FROM articles WHERE status = 'PENDING' AND created_at < NOW() - INTERVAL '7 days'", "duyet-bai-bao.html"));
        checks.add(check("project_no_leader", "Dự án", "Dự án chưa gắn Leader phụ trách", "warn",
                "SELECT title AS label, id FROM projects WHERE leader_user_id IS NULL", null));
        checks.add(check("project_no_member", "Dự án", "Dự án chưa có người tham gia", "info",
                "SELECT title AS label, id FROM projects p WHERE NOT EXISTS (SELECT 1 FROM project_members m WHERE m.project_id = p.id)", null));
        checks.add(check("profile_missing", "Hồ sơ công khai", "Hồ sơ công khai thiếu ảnh hoặc email", "warn",
                "SELECT full_name AS label, id FROM members WHERE avatar_url IS NULL OR avatar_url = '' OR email IS NULL OR email = ''", null));
        checks.add(check("event_past_open", "Sự kiện", "Sự kiện đã qua nhưng vẫn mở đăng ký", "warn",
                "SELECT title AS label, id FROM events WHERE event_date < CURRENT_DATE AND is_open", "su-kien.html"));
        checks.add(check("candidate_no_contact", "Thí sinh tiềm năng", "Thí sinh chưa có email lẫn số điện thoại", "error",
                "SELECT full_name AS label, id FROM candidates WHERE (email IS NULL OR email = '') AND (phone IS NULL OR phone = '') AND stage NOT IN ('LOST','ENROLLED')", "thi-sinh.html"));
        checks.add(check("candidate_stale", "Thí sinh tiềm năng", "Thí sinh \"Mới\" quá 14 ngày chưa liên hệ", "info",
                "SELECT full_name AS label, id FROM candidates WHERE stage = 'NEW' AND last_contact_at IS NULL AND created_at < NOW() - INTERVAL '14 days'", "thi-sinh.html"));
        long errors = checks.stream().filter(c -> "error".equals(c.get("level"))).mapToLong(c -> (long) c.get("count")).sum();
        long warns = checks.stream().filter(c -> "warn".equals(c.get("level"))).mapToLong(c -> (long) c.get("count")).sum();
        if ("1".equals(ctx.q("log"))) AuditService.action(ctx, "DATA_CHECK", "SYSTEM", null, Map.of("errors", errors, "warnings", warns), "Chạy kiểm tra toàn bộ dữ liệu");
        return Map.of("checks", checks, "errors", errors, "warnings", warns);
    }

    private static Map<String, Object> check(String key, String group, String label, String level, String sql, String link) {
        long n = Database.count("SELECT COUNT(*) FROM (" + sql + ") x");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("group", group);
        m.put("label", label);
        m.put("level", level);
        m.put("count", n);
        m.put("unit", "error".equals(level) ? "lỗi" : "mục");
        m.put("link", link);
        m.put("samples", n == 0 ? List.of() : Database.query(sql + " LIMIT 10").stream().map(s -> s.get("label")).toList());
        return m;
    }

    static String slugify(String s) {
        String n = Normalizer.normalize(s.toLowerCase().replace('đ', 'd'), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    // ===================== HỒ SƠ CÔNG KHAI & DỰ ÁN =====================

    static Object saveProfile(Ctx ctx, Long id) {
        ctx.requirePermission("CONTENT_MANAGE");
        String name = id == null ? ctx.required("fullName", "họ tên") : ctx.str("fullName");
        String slug = Optional.ofNullable(ctx.str("slug")).orElse(name == null ? null : slugify(name));
        Object exp = list(ctx, "experiences"), ach = list(ctx, "achievements"), cert = list(ctx, "certificates");
        if (id == null) {
            if (slug == null || slug.isBlank()) slug = "thanh-vien";
            String baseSlug = slug;
            for (int i = 2; Database.count("SELECT COUNT(*) FROM members WHERE slug = ?", slug) > 0; i++) slug = baseSlug + "-" + i;
            long nid = Database.insert("INSERT INTO members(slug, full_name, position, short_bio, field, major, school, year_label, email, contact_extra, avatar_url, experiences, achievements, certificates, sort_order, user_id, is_key_member) " +
                            "VALUES (?,?,?,?,?,?,?,?,?,?,?, COALESCE(?, '[]'::jsonb), COALESCE(?, '[]'::jsonb), COALESCE(?, '[]'::jsonb), COALESCE(?, 99), ?, COALESCE(?, TRUE))",
                    slug, name, ctx.str("position"), ctx.str("shortBio"), ctx.str("field"), ctx.str("major"), ctx.str("school"), ctx.str("yearLabel"),
                    ctx.str("email"), ctx.str("contactExtra"), ctx.str("avatarUrl"), exp, ach, cert, ctx.integer("sortOrder"),
                    ctx.integer("userId") == null ? null : ctx.integer("userId").longValue(), ctx.bool("isKeyMember"));
            AuditService.action(ctx, "PROFILE_CREATE", "PROFILE", nid, "Thêm hồ sơ thành viên công khai " + name);
            ctx.status = 201;
            return Map.of("id", nid);
        }
        int n = Database.update("UPDATE members SET slug = COALESCE(?, slug), full_name = COALESCE(?, full_name), position = COALESCE(?, position), short_bio = COALESCE(?, short_bio), " +
                        "field = COALESCE(?, field), major = COALESCE(?, major), school = COALESCE(?, school), year_label = COALESCE(?, year_label), email = COALESCE(?, email), " +
                        "contact_extra = COALESCE(?, contact_extra), avatar_url = COALESCE(?, avatar_url), experiences = COALESCE(?, experiences), " +
                        "achievements = COALESCE(?, achievements), certificates = COALESCE(?, certificates), sort_order = COALESCE(?, sort_order), " +
                        "is_key_member = COALESCE(?, is_key_member), updated_at = NOW() WHERE id = ?",
                ctx.str("slug"), name, ctx.str("position"), ctx.str("shortBio"), ctx.str("field"), ctx.str("major"), ctx.str("school"), ctx.str("yearLabel"),
                ctx.str("email"), ctx.str("contactExtra"), ctx.str("avatarUrl"), exp, ach, cert, ctx.integer("sortOrder"), ctx.bool("isKeyMember"), id);
        if (n == 0) throw ApiException.notFound("hồ sơ");
        AuditService.action(ctx, "PROFILE_UPDATE", "PROFILE", id, "Cập nhật hồ sơ công khai " + (name == null ? "#" + id : name));
        return Map.of("ok", true);
    }

    private static Object list(Ctx ctx, String field) {
        JsonNode n = ctx.body().get(field);
        if (n == null || n.isNull()) return null;
        if (n.isTextual()) {
            ArrayNode a = Json.arr();
            for (String line : n.asText().split("\\r?\\n")) if (!line.isBlank()) a.add(line.trim());
            return Database.jsonb(a.toString());
        }
        return Database.jsonb(n.toString());
    }

    static Object deleteProfile(Ctx ctx) {
        ctx.requirePermission("CONTENT_MANAGE");
        Map<String, Object> m = Database.queryOne("SELECT full_name FROM members WHERE id = ?", ctx.idParam());
        if (m == null) throw ApiException.notFound("hồ sơ");
        Database.update("DELETE FROM members WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "PROFILE_DELETE", "PROFILE", ctx.idParam(), "Xóa hồ sơ công khai " + m.get("fullName"));
        return Map.of("ok", true);
    }

    static Object projects(Ctx ctx) {
        ctx.requirePermission("STAFF_VIEW");
        List<Map<String, Object>> list = Database.query("SELECT p.id, p.title, p.category, p.year, p.description, p.image_url, p.sort_order, p.is_published, p.leader_user_id, u.full_name AS leader_name, " +
                "p.slug, p.content, p.links, p.status, p.recruiting, p.review_status, " +
                "(SELECT COUNT(*) FROM project_join_requests j WHERE j.project_id = p.id AND j.status = 'PENDING') AS join_pending, " +
                "(SELECT ROUND(100.0 * COUNT(*) FILTER (WHERE t.status = 'DONE') / NULLIF(COUNT(*), 0)) FROM project_tasks t WHERE t.project_id = p.id) AS progress " +
                "FROM projects p LEFT JOIN users u ON u.id = p.leader_user_id ORDER BY p.sort_order, p.id");
        PublicController.attachProjectMembers(list);
        return Map.of("projects", list);
    }

    static Object saveProject(Ctx ctx, Long id) {
        ctx.requirePermission("CONTENT_MANAGE");
        String title = id == null ? ctx.required("title", "tên dự án") : ctx.str("title");
        String cat = ctx.str("category");
        if (cat != null && !PublicController.CATEGORIES.containsKey(cat)) throw ApiException.badRequest("Lĩnh vực không hợp lệ");
        if (id == null && cat == null) throw ApiException.badRequest("Vui lòng chọn lĩnh vực");
        Long leader = ctx.integer("leaderUserId") == null ? null : ctx.integer("leaderUserId").longValue();
        return Database.tx(() -> {
            long pid;
            if (id == null) {
                pid = Database.insert("INSERT INTO projects(title, category, year, description, leader_user_id, is_published, sort_order, image_url) VALUES (?,?,?,?,?, COALESCE(?, TRUE), COALESCE(?, 99), ?)",
                        title, cat, ctx.integer("year"), ctx.str("description"), leader, ctx.bool("isPublished"), ctx.integer("sortOrder"), ctx.str("imageUrl"));
            } else {
                pid = id;
                int n = Database.update("UPDATE projects SET title = COALESCE(?, title), category = COALESCE(?, category), year = COALESCE(?, year), description = COALESCE(?, description), " +
                        "leader_user_id = CASE WHEN ? THEN ? ELSE leader_user_id END, is_published = COALESCE(?, is_published), sort_order = COALESCE(?, sort_order), " +
                        "image_url = CASE WHEN ? THEN ? ELSE image_url END, updated_at = NOW() WHERE id = ?",
                        title, cat, ctx.integer("year"), ctx.str("description"), ctx.body().has("leaderUserId"), leader, ctx.bool("isPublished"), ctx.integer("sortOrder"),
                        ctx.body().has("imageUrl"), ctx.str("imageUrl"), id);
                if (n == 0) throw ApiException.notFound("dự án");
            }
            saveProjectExtras(ctx.body(), pid);
            writeMembers(pid, ctx.body().get("members"));
            // Admin bật hiển thị một dự án đang chờ duyệt (không có bản nháp) = duyệt luôn
            Database.update("UPDATE projects SET review_status = 'APPROVED' WHERE id = ? AND is_published AND draft IS NULL AND review_status <> 'APPROVED'", pid);
            AuditService.action(ctx, id == null ? "PROJECT_CREATE" : "PROJECT_UPDATE", "PROJECT", pid, (id == null ? "Thêm" : "Cập nhật") + " dự án \"" + (title == null ? pid : title) + "\"");
            if (id == null) ctx.status = 201;
            return Map.of("id", pid);
        });
    }

    /** v9: đường dẫn đẹp, mô tả dài, liên kết sản phẩm, trạng thái, đang tuyển người. */
    /** Ghi lại danh sách người tham gia (nếu gửi lên). */
    static void writeMembers(long pid, JsonNode members) {
        if (members == null || !members.isArray()) return;
        Database.update("DELETE FROM project_members WHERE project_id = ?", pid);
        int order = 1;
        for (JsonNode m : members) {
            String name = m.path("memberName").asText("").trim();
            if (name.isEmpty()) continue;
            if (name.length() > 120) name = name.substring(0, 120);
            if (order > 40) throw ApiException.badRequest("Tối đa 40 người tham gia");
            String av = m.path("avatarUrl").asText("").trim();
            if (!av.isEmpty() && !av.matches("^/api/media/\\d+$") && !av.matches("^https://[^\\s\"'<>]{5,500}$")) throw ApiException.badRequest("Ảnh người tham gia không hợp lệ");
            String resp = m.path("responsibility").asText("").trim();
            Database.update("INSERT INTO project_members(project_id, member_id, member_name, responsibility, sort_order, avatar_url) " +
                            "VALUES (?, (SELECT id FROM members WHERE slug = ? OR full_name = ? LIMIT 1), ?, ?, ?, ?)",
                    pid, m.path("slug").asText(""), name, name, resp.isEmpty() ? null : (resp.length() > 200 ? resp.substring(0, 200) : resp), order++, av.isEmpty() ? null : av);
        }
    }

    static void saveProjectExtras(JsonNode b, long pid) {
        Map<String, Object> cur = Database.queryOne("SELECT title, slug FROM projects WHERE id = ?", pid);
        String slug = b.has("slug") ? b.path("slug").asText("").trim() : (cur.get("slug") == null ? "" : (String) cur.get("slug"));
        slug = slugify(slug.isEmpty() ? (String) cur.get("title") : slug);
        if (slug.length() > 140) slug = slug.substring(0, 140).replaceAll("-$", "");
        if (slug.isEmpty()) slug = "du-an-" + pid;
        String base = slug; int k = 2;
        while (Database.count("SELECT COUNT(*) FROM projects WHERE slug = ? AND id <> ?", slug, pid) > 0) slug = base + "-" + (k++);
        String content = b.has("content") ? b.path("content").asText("").trim() : null;
        if (content != null && content.length() > 20000) throw ApiException.badRequest("Mô tả chi tiết tối đa 20.000 ký tự");
        String links = null;
        if (b.has("links")) {
            var arr = vn.metamindcrew.http.Json.M.createArrayNode();
            for (JsonNode l : b.path("links")) {
                String label = l.path("label").asText("").trim(), url = l.path("url").asText("").trim();
                if (url.isEmpty()) continue;
                if (!url.matches("^https?://[^\\s\"'<>]{3,490}$")) throw ApiException.badRequest("Liên kết không hợp lệ: " + url);
                var o = arr.addObject(); o.put("label", label.isEmpty() ? url : (label.length() > 80 ? label.substring(0, 80) : label)); o.put("url", url);
                if (arr.size() >= 8) break;
            }
            links = arr.toString();
        }
        String status = b.path("status").asText("");
        if (!status.matches("PLANNING|DOING|DONE")) status = null;
        Boolean rec = b.has("recruiting") ? b.path("recruiting").asBoolean() : null;
        Database.update("UPDATE projects SET slug = ?, content = CASE WHEN ? THEN ? ELSE content END, links = CASE WHEN ? THEN ?::jsonb ELSE links END, " +
                "status = COALESCE(?, status), recruiting = COALESCE(?, recruiting) WHERE id = ?",
                slug, content != null, content == null || content.isEmpty() ? null : content, links != null, links, status, rec, pid);
    }

    static Object deleteProject(Ctx ctx) {
        ctx.requirePermission("CONTENT_MANAGE");
        Map<String, Object> p = Database.queryOne("SELECT title FROM projects WHERE id = ?", ctx.idParam());
        if (p == null) throw ApiException.notFound("dự án");
        Database.update("DELETE FROM projects WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "PROJECT_DELETE", "PROJECT", ctx.idParam(), "Xóa dự án \"" + p.get("title") + "\"");
        return Map.of("ok", true);
    }
}
