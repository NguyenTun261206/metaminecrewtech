package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.config.ConfigDefaults;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.service.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

/**
 * Trang Admin › Hệ thống, AI & Nhật ký (theo adminSystem / aiKeys / assistantCheck / control / revisions / audit của HHT Tuyển sinh):
 *  - Quản lý AI: trạng thái, lượt dùng 14 ngày, khóa API (mã hóa trong CSDL, nhiều nhà cung cấp, thứ tự dự phòng), kiểm tra khóa.
 *  - Kiểm tra trợ lý AI: bộ câu hỏi chuẩn, chạy kiểm tra, câu sai lên đầu, "mới sai".
 *  - Cấu hình AI & Điều khiển hệ thống: tham số có kiểu/biên (ConfigDefaults), công tắc, thông báo đầu trang.
 *  - Sao lưu và lịch sử: bản sao lưu, lịch sử thay đổi từng dòng và khôi phục bản cũ.
 *  - Nhật ký / Nhật ký thao tác: lọc theo loại, mã thao tác, người làm, thời gian; xuất CSV.
 */
public final class SystemAdminController {
    /** Bảng có lịch sử thay đổi -> cột khóa, nhãn, cột hiển thị tên. */
    static final Map<String, String[]> REVISION_TABLES = new LinkedHashMap<>();
    static {
        REVISION_TABLES.put("members", new String[]{"id", "Hồ sơ công khai", "full_name"});
        REVISION_TABLES.put("projects", new String[]{"id", "Dự án", "title"});
        REVISION_TABLES.put("articles", new String[]{"id", "Bài báo", "title"});
        REVISION_TABLES.put("events", new String[]{"id", "Sự kiện", "title"});
        REVISION_TABLES.put("candidates", new String[]{"id", "Thí sinh tiềm năng", "full_name"});
        REVISION_TABLES.put("settings", new String[]{"key", "Cấu hình", "key"});
    }

    /** Nhãn tiếng Việt của mã thao tác trong nhật ký (giao diện dùng để lọc và hiển thị). */
    public static final Map<String, String> ACTIONS = new LinkedHashMap<>();
    static {
        String[][] a = {
                {"LOGIN_SUCCESS", "Đăng nhập"}, {"LOGIN_FAILED", "Đăng nhập sai"}, {"LOGIN_LOCKED", "Bị tạm khóa đăng nhập"}, {"LOGOUT", "Đăng xuất"},
                {"USER_REGISTER", "Đăng ký tài khoản"}, {"NOMINATION_CREATE", "Đề xuất bổ nhiệm"}, {"PASSWORD_CHANGE", "Đổi mật khẩu"}, {"PROFILE_SELF_UPDATE", "Tự sửa hồ sơ"},
                {"STAFF_CREATE", "Tạo tài khoản"}, {"STAFF_UPDATE", "Sửa tài khoản"}, {"STAFF_DELETE", "Xóa tài khoản"}, {"STAFF_LOCK", "Khóa tài khoản"},
                {"STAFF_ACTIVATE", "Mở khóa tài khoản"}, {"STAFF_UNLOCK", "Gỡ tạm khóa"}, {"STAFF_RESET_PASSWORD", "Cấp lại mật khẩu"},
                {"STAFF_SET_PASSWORD", "Đặt mật khẩu"}, {"STAFF_LOGOUT_ALL", "Đăng xuất mọi thiết bị"}, {"STAFF_EXPORT", "Xuất danh sách tài khoản"},
                {"STAFF_EXPORT_PASSWORDS", "Cấp & xuất mật khẩu tạm"}, {"LEADER_GRANT", "Phân quyền Leader"}, {"LEADER_REVOKE", "Hạ quyền Leader"},
                {"LEADER_NEW_PASSWORD", "Xuất mật khẩu mới cho Leader"}, {"NOMINATION_PROPOSE", "Đề xuất bổ nhiệm"}, {"NOMINATION_APPROVE", "Duyệt bổ nhiệm"},
                {"NOMINATION_REJECT", "Từ chối bổ nhiệm"}, {"ARTICLE_SUBMIT", "Gửi bài báo"}, {"ARTICLE_CREATE", "Thêm bài báo"}, {"ARTICLE_UPDATE", "Sửa bài báo"},
                {"ARTICLE_APPROVED", "Duyệt bài báo"}, {"ARTICLE_REVISION", "Yêu cầu sửa bài"}, {"ARTICLE_REJECTED", "Từ chối bài báo"}, {"ARTICLE_DELETE", "Xóa bài báo"},
                {"EVENT_CREATE", "Tạo sự kiện"}, {"EVENT_UPDATE", "Sửa sự kiện"}, {"EVENT_DELETE", "Xóa sự kiện"},
                {"PROSPECT_CREATE", "Thêm thí sinh"}, {"PROSPECT_UPDATE", "Sửa thí sinh"}, {"PROSPECT_STAGE", "Chuyển giai đoạn thí sinh"},
                {"PROSPECT_INVITE", "Mời thí sinh"}, {"PROSPECT_DELETE", "Xóa thí sinh"}, {"PROSPECT_EXPORT", "Xuất thí sinh"},
                {"PROFILE_CREATE", "Thêm hồ sơ công khai"}, {"PROFILE_UPDATE", "Sửa hồ sơ công khai"}, {"PROFILE_DELETE", "Xóa hồ sơ công khai"},
                {"PROJECT_CREATE", "Thêm dự án"}, {"PROJECT_UPDATE", "Sửa dự án"}, {"PROJECT_DELETE", "Xóa dự án"},
                {"DATA_CHECK", "Kiểm tra dữ liệu"}, {"IMPORT_CREATE", "Tạo lô nhập liệu"}, {"IMPORT_APPLY", "Nạp dữ liệu"}, {"IMPORT_DISCARD", "Xóa lô nhập liệu"},
                {"MESSAGE_SEND", "Gửi tin nhắn Admin"}, {"MESSAGE_DELETE", "Xóa tin nhắn"}, {"APPOINTMENT_CREATE", "Tạo lịch hẹn"}, {"APPOINTMENT_DELETE", "Xóa lịch hẹn"},
                {"REPORT_GENERATE", "Xuất báo cáo lãnh đạo"}, {"POST_APPROVE", "Duyệt bài cộng đồng"}, {"POST_REVISION", "Yêu cầu sửa bài cộng đồng"},
                {"POST_HIDE", "Ẩn bài cộng đồng"}, {"POST_RESTORE", "Hiện lại bài cộng đồng"}, {"POST_PIN", "Ghim/bỏ ghim bài"}, {"POST_DELETE", "Xóa bài cộng đồng"},
                {"COMMENT_HIDE", "Ẩn bình luận"}, {"CHAT_HIDE", "Ẩn tin nhắn chat"}, {"REPORT_RESOLVE", "Xử lý báo cáo vi phạm"}, {"REPORT_DISMISS", "Bỏ qua báo cáo vi phạm"},
                {"GROUP_CREATE", "Tạo nhóm"}, {"GROUP_UPDATE", "Sửa nhóm"}, {"GROUP_DELETE", "Xóa nhóm"}, {"GROUP_MEMBER_ADD", "Thêm thành viên nhóm"},
                {"GROUP_MEMBER_REMOVE", "Bỏ thành viên khỏi nhóm"}, {"TASK_CREATE", "Giao việc"}, {"TASK_UPDATE", "Sửa việc"}, {"TASK_DELETE", "Xóa việc"},
                {"GROUP_ANNOUNCE", "Gửi thông báo nhóm"}, {"DOC_DELETE", "Xóa tài liệu"}, {"DOC_HIDE", "Ẩn tài liệu"}, {"DOC_SHOW", "Hiện lại tài liệu"},
                {"PASSWORD_RESET_EMAIL", "Đặt lại mật khẩu qua email"}, {"LOGIN_GOOGLE", "Đăng nhập bằng Google"}, {"REPORT_STATUS", "Đổi trạng thái báo cáo"},
                {"CONFIG_UPDATE", "Đổi cấu hình"}, {"SWITCH_TOGGLE", "Bật/tắt công tắc"}, {"BANNER_UPDATE", "Đổi thông báo đầu trang"},
                {"AI_KEY_ADD", "Thêm khóa AI"}, {"AI_KEY_UPDATE", "Sửa khóa AI"}, {"AI_KEY_DELETE", "Xóa khóa AI"}, {"AI_KEY_TEST", "Thử khóa AI"},
                {"AI_CHECK_QUESTION", "Sửa câu hỏi chuẩn"}, {"AI_CHECK_RUN", "Kiểm tra trợ lý AI"},
                {"BACKUP_CREATE", "Sao lưu thủ công"}, {"BACKUP_AUTO", "Sao lưu tự động"}, {"BACKUP_RESTORE", "Khôi phục sao lưu"}, {"BACKUP_DELETE", "Xóa bản sao lưu"},
                {"REVISION_RESTORE", "Khôi phục bản cũ"}, {"DATA_RESET", "Xóa toàn bộ dữ liệu"}, {"PROFILE_SUBMIT", "Gửi hồ sơ chờ duyệt"}, {"PROFILE_APPROVE", "Duyệt hồ sơ"}, {"PROFILE_REJECT", "Trả lại hồ sơ"},
                {"EVENT_REGISTER", "Đăng ký sự kiện"}, {"EVENT_UNREGISTER", "Hủy đăng ký sự kiện"}, {"EVENT_EXPORT", "Xuất danh sách đăng ký"}, {"MESSAGE_REPLY", "Trả lời tin nhắn"}, {"LOG_EXPORT", "Xuất nhật ký"}, {"SYSTEM", "Hệ thống"},
        };
        for (String[] x : a) ACTIONS.put(x[0], x[1]);
    }

    private SystemAdminController() {}

    public static void register(Router r) {
        // ---- Quản lý AI ----
        r.get("/api/admin/ai/status", SystemAdminController::aiStatus);
        r.post("/api/admin/ai/test", ctx -> {
            ctx.requirePermission("AI_CONFIG");
            List<Map<String, Object>> res = AiService.test(null);
            if (res.isEmpty()) throw ApiException.badRequest("Chưa có khóa AI nào đang bật. Hãy thêm khóa ở mục Khóa API.");
            AuditService.action(ctx, "AI_KEY_TEST", "AI_KEY", null, Map.of("ok", res.stream().filter(x -> Boolean.TRUE.equals(x.get("ok"))).count(), "total", res.size()),
                    "Thử toàn bộ khóa AI");
            return Map.of("results", res);
        });
        r.get("/api/admin/ai/keys", ctx -> { ctx.requirePermission("AI_CONFIG"); return Map.of("keys", AiKeyService.list(), "providers", AiKeyService.LABEL, "defaults", AiKeyService.DEFAULT_MODEL); });
        r.post("/api/admin/ai/keys", SystemAdminController::addKey);
        r.put("/api/admin/ai/keys/{id}", SystemAdminController::updateKey);
        r.delete("/api/admin/ai/keys/{id}", SystemAdminController::deleteKey);
        r.get("/api/admin/ai/keys/{id}/models", ctx -> {
            ctx.requirePermission("AI_CONFIG");
            long id = ctx.idParam();
            var k = AiKeyService.active().stream().filter(x -> Long.valueOf(id).equals(x.id())).findFirst()
                    .orElseThrow(() -> ApiException.badRequest("Khóa này đang tắt hoặc không giải mã được"));
            List<String> models = AiService.ranked(k);
            if (models.isEmpty()) throw new ApiException(502, "Không lấy được danh sách mô hình từ " + AiKeyService.LABEL.get(k.provider()) + " (khóa sai, hết hạn hoặc nhà cung cấp không hỗ trợ /models)");
            return Map.of("models", models.subList(0, Math.min(40, models.size())), "suggested", models.get(0));
        });
        r.post("/api/admin/ai/keys/{id}/test", ctx -> {
            ctx.requirePermission("AI_CONFIG");
            List<Map<String, Object>> res = AiService.test(ctx.idParam());
            if (res.isEmpty()) throw ApiException.badRequest("Khóa này đang tắt hoặc không giải mã được (đổi APP_SECRET?). Hãy bật hoặc nhập lại khóa.");
            return res.get(0);
        });

        // ---- Kiểm tra trợ lý AI ----
        r.get("/api/admin/ai/check", ctx -> {
            ctx.requirePermission("AI_CHECK");
            Map<String, Object> out = new LinkedHashMap<>(AssistantCheckService.latest());
            out.put("questions", AssistantCheckService.questions());
            out.put("history", Database.query("SELECT id, trigger, total, passed, started_at, finished_at FROM ai_check_runs ORDER BY id DESC LIMIT 10"));
            return out;
        });
        r.post("/api/admin/ai/check/run", ctx -> {
            var u = ctx.requirePermission("AI_CHECK");
            Map<String, Object> res = AssistantCheckService.run(u, "MANUAL");
            @SuppressWarnings("unchecked") Map<String, Object> run = (Map<String, Object>) res.get("run");
            AuditService.action(ctx, "AI_CHECK_RUN", "AI", run == null ? null : run.get("id"), Map.of("passed", run == null ? 0 : run.get("passed"), "total", run == null ? 0 : run.get("total")),
                    "Kiểm tra trợ lý AI: " + (run == null ? "" : run.get("passed") + "/" + run.get("total") + " câu đúng"));
            return res;
        });
        r.post("/api/admin/ai/check/questions", ctx -> saveQuestion(ctx, null));
        r.put("/api/admin/ai/check/questions/{id}", ctx -> saveQuestion(ctx, ctx.idParam()));
        r.delete("/api/admin/ai/check/questions/{id}", ctx -> {
            ctx.requirePermission("AI_CONFIG");
            Map<String, Object> q = Database.queryOne("SELECT question FROM ai_check_questions WHERE id = ?", ctx.idParam());
            if (q == null) throw ApiException.notFound("câu hỏi");
            Database.update("DELETE FROM ai_check_questions WHERE id = ?", ctx.idParam());
            AuditService.action(ctx, "AI_CHECK_QUESTION", "AI_CHECK_QUESTION", ctx.idParam(), "Xóa câu hỏi chuẩn \"" + q.get("question") + "\"");
            return Map.of("ok", true);
        });

        // ---- Cấu hình, công tắc, thông báo đầu trang ----
        r.get("/api/admin/settings", SystemAdminController::settings);
        r.put("/api/admin/settings", SystemAdminController::updateSettings);

        // ---- Sao lưu ----
        r.get("/api/admin/backups", SystemAdminController::backups);
        r.post("/api/admin/backups", ctx -> {
            ctx.requirePermission("BACKUP");
            ctx.status = 201;
            return Map.of("backup", BackupService.create("MANUAL", ctx, DashboardController.zone()));
        });
        r.post("/api/admin/backups/{id}/restore", ctx -> {
            ctx.requirePermission("BACKUP");
            if (!Boolean.TRUE.equals(ctx.bool("confirm"))) throw ApiException.badRequest("Cần xác nhận: khôi phục sẽ thay toàn bộ dữ liệu hiện tại");
            BackupService.restore(ctx.idParam(), ctx);
            return Map.of("ok", true, "message", "Đã khôi phục dữ liệu. Trạng thái trước khi khôi phục đã được tự sao lưu. Mọi người cần đăng nhập lại.");
        });
        r.get("/api/admin/backups/{id}/download", ctx -> {
            ctx.requirePermission("BACKUP");
            byte[] data = BackupService.download(ctx.idParam());
            Map<String, Object> b = Database.queryOne("SELECT file_name FROM backups WHERE id = ?", ctx.idParam());
            return new HttpApp.RawResponse("application/json; charset=utf-8", data,
                    Map.of("Content-Disposition", "attachment; filename=\"" + b.get("fileName") + "\"", "Cache-Control", "no-store"));
        });
        r.delete("/api/admin/backups/{id}", ctx -> {
            ctx.requirePermission("BACKUP");
            Map<String, Object> b = Database.queryOne("SELECT file_name FROM backups WHERE id = ?", ctx.idParam());
            if (b == null) throw ApiException.notFound("bản sao lưu");
            Database.update("DELETE FROM backups WHERE id = ?", ctx.idParam());
            AuditService.action(ctx, "BACKUP_DELETE", "BACKUP", ctx.idParam(), "Xóa bản sao lưu " + b.get("fileName"));
            return Map.of("ok", true);
        });

        r.post("/api/admin/system/reset-data", SystemAdminController::resetData);

        // ---- Lịch sử thay đổi ----
        r.get("/api/admin/revisions", SystemAdminController::revisions);
        r.post("/api/admin/revisions/{id}/restore", SystemAdminController::restoreRevision);

        // ---- Nhật ký ----
        r.get("/api/admin/logs", SystemAdminController::logs);
        r.get("/api/admin/logs/export", SystemAdminController::exportLogs);
    }

    // ===================== AI =====================

    static Object aiStatus(Ctx ctx) {
        ctx.requirePermission("AI_CHECK");
        boolean enabled = SettingsService.flag("ai_enabled", true);
        boolean hasKey = AiService.available();
        Map<String, Object> imp = Database.queryOne("SELECT COUNT(*) AS n, COALESCE(AVG(latency_ms), 0)::int AS avg_ms, " +
                "COALESCE(ROUND(100.0 * SUM(CASE WHEN success THEN 1 ELSE 0 END) / NULLIF(COUNT(*), 0)), 100)::int AS ok_rate " +
                "FROM ai_usage WHERE assistant = 'IMPORT' AND created_at >= NOW() - INTERVAL '30 days'");
        List<Map<String, Object>> assistants = new ArrayList<>();
        Map<String, Object> a1 = new LinkedHashMap<>();
        a1.put("key", "IMPORT");
        a1.put("name", "Trợ lý nhập liệu & lọc bài");
        a1.put("detail", "Độ trễ trung bình: " + imp.get("avgMs") + "ms • Tỉ lệ thành công " + imp.get("okRate") + "%");
        a1.put("status", enabled && hasKey ? "Ổn định" : "Chế độ quy tắc");
        a1.put("healthy", true);
        assistants.add(a1);
        long qa = Database.count("SELECT COUNT(*) FROM ai_usage WHERE assistant = 'QA' AND created_at >= NOW() - INTERVAL '7 days'");
        boolean qaOn = SettingsService.flag("ai_qa_enabled", true);
        Map<String, Object> a2 = new LinkedHashMap<>();
        a2.put("key", "QA");
        a2.put("name", "Trợ lý hỏi đáp thành viên mới");
        a2.put("detail", "Đã xử lý " + qa + " câu hỏi trong tuần");
        a2.put("status", qaOn ? "Đang bật" : "Đang tắt");
        a2.put("healthy", qaOn);
        assistants.add(a2);

        Map<String, Object> lastCheck = Database.queryOne("SELECT passed, total, finished_at FROM ai_check_runs WHERE finished_at IS NOT NULL ORDER BY id DESC LIMIT 1");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("assistants", assistants);
        out.put("configured", hasKey);
        out.put("enabled", enabled);
        out.put("model", SettingsService.text("llm_model", AppConfig.get().aiModel));
        out.put("fallbackModel", SettingsService.text("llm_fallback_model", ""));
        out.put("keys", Database.count("SELECT COUNT(*) FROM ai_api_keys WHERE enabled") + (AppConfig.get().aiEnabled() ? 1 : 0));
        out.put("keysWithError", Database.count("SELECT COUNT(*) FROM ai_api_keys WHERE enabled AND last_error IS NOT NULL"));
        out.put("lastCheck", lastCheck);
        out.put("usage", Database.query("SELECT to_char(created_at AT TIME ZONE ?, 'YYYY-MM-DD') AS day, assistant, COUNT(*) AS calls, " +
                "SUM(CASE WHEN success THEN 0 ELSE 1 END) AS errors, COALESCE(AVG(latency_ms), 0)::int AS avg_ms FROM ai_usage " +
                "WHERE created_at >= NOW() - INTERVAL '14 days' GROUP BY 1, 2 ORDER BY 1", DashboardController.zone().getId()));
        out.put("byModel", Database.query("SELECT COALESCE(provider, '—') AS provider, COALESCE(model, '—') AS model, COUNT(*) AS calls, " +
                "SUM(CASE WHEN success THEN 0 ELSE 1 END) AS errors FROM ai_usage WHERE created_at >= NOW() - INTERVAL '14 days' GROUP BY 1, 2 ORDER BY calls DESC"));
        return out;
    }

    static Object addKey(Ctx ctx) {
        var u = ctx.requirePermission("AI_CONFIG");
        long id = AiKeyService.add(ctx.str("provider"), ctx.str("apiKey"), ctx.maxLen("label", "Tên gợi nhớ", 80), ctx.str("baseUrl"),
                ctx.maxLen("model", "Mô hình", 80), ctx.integer("priority"), u.id());
        Map<String, Object> k = Database.queryOne("SELECT provider, key_hint, label FROM ai_api_keys WHERE id = ?", id);
        AuditService.action(ctx, "AI_KEY_ADD", "AI_KEY", id, Map.of("provider", k.get("provider"), "key", k.get("keyHint")),
                "Thêm khóa AI " + AiKeyService.LABEL.get(k.get("provider")) + " " + k.get("keyHint"));
        ctx.status = 201;
        // Thử ngay để Admin biết khóa có chạy không.
        List<Map<String, Object>> test = AiService.test(id);
        return Map.of("id", id, "test", test.isEmpty() ? Map.of() : test.get(0), "keys", AiKeyService.list());
    }

    static Object updateKey(Ctx ctx) {
        ctx.requirePermission("AI_CONFIG");
        long id = ctx.idParam();
        Map<String, Object> cur = Database.queryOne("SELECT label, model, enabled, priority, key_hint, provider FROM ai_api_keys WHERE id = ?", id);
        if (cur == null) throw ApiException.notFound("khóa AI");
        Integer pr = ctx.integer("priority");
        if (pr != null && (pr < 0 || pr > 999)) throw ApiException.badRequest("Thứ tự ưu tiên từ 0 đến 999");
        Database.update("UPDATE ai_api_keys SET label = COALESCE(?, label), model = CASE WHEN ? THEN ? ELSE model END, enabled = COALESCE(?, enabled), " +
                        "priority = COALESCE(?, priority) WHERE id = ?",
                ctx.maxLen("label", "Tên gợi nhớ", 80), ctx.body().has("model"), blank(ctx.maxLen("model", "Mô hình", 80)), ctx.bool("enabled"), pr, id);
        Map<String, Object> next = new HashMap<>();
        next.put("label", ctx.str("label"));
        next.put("model", ctx.str("model"));
        next.put("enabled", ctx.bool("enabled"));
        next.put("priority", pr);
        AuditService.action(ctx, "AI_KEY_UPDATE", "AI_KEY", id, AuditService.diff(cur, next, "label", "model", "enabled", "priority"),
                "Sửa khóa AI " + AiKeyService.LABEL.get(cur.get("provider")) + " " + cur.get("keyHint"));
        return Map.of("keys", AiKeyService.list());
    }

    static Object deleteKey(Ctx ctx) {
        ctx.requirePermission("AI_CONFIG");
        Map<String, Object> cur = Database.queryOne("SELECT key_hint, provider FROM ai_api_keys WHERE id = ?", ctx.idParam());
        if (cur == null) throw ApiException.notFound("khóa AI");
        Database.update("DELETE FROM ai_api_keys WHERE id = ?", ctx.idParam());
        AuditService.action(ctx, "AI_KEY_DELETE", "AI_KEY", ctx.idParam(), "Xóa khóa AI " + AiKeyService.LABEL.get(cur.get("provider")) + " " + cur.get("keyHint"));
        return Map.of("keys", AiKeyService.list());
    }

    static Object saveQuestion(Ctx ctx, Long id) {
        ctx.requirePermission("AI_CONFIG");
        long qid = AssistantCheckService.saveQuestion(id, ctx.str("question"), ctx.body().get("mustInclude"), ctx.body().get("mustNot"), ctx.bool("enabled"));
        AuditService.action(ctx, "AI_CHECK_QUESTION", "AI_CHECK_QUESTION", qid, (id == null ? "Thêm" : "Sửa") + " câu hỏi chuẩn \"" + ctx.str("question") + "\"");
        if (id == null) ctx.status = 201;
        return Map.of("id", qid, "questions", AssistantCheckService.questions());
    }

    // ===================== CẤU HÌNH =====================

    /** Nhóm quyền cần để sửa từng nhóm tham số. */
    static String permFor(String group) {
        return switch (group) {
            case "AI" -> "AI_CONFIG";
            case "BANNER" -> "SITE_BANNER";
            default -> "CONFIG";
        };
    }

    static Object settings(Ctx ctx) {
        ctx.requireUser();
        if (!ctx.can("CONFIG") && !ctx.can("SITE_BANNER") && !ctx.can("AI_CONFIG")) throw ApiException.forbidden();
        Map<String, JsonNode> all = SettingsService.all();
        // Lần đổi gần nhất của mỗi khóa (ai, lúc nào) lấy từ nhật ký.
        Map<String, Map<String, Object>> lastChange = new HashMap<>();
        for (var row : Database.query("SELECT DISTINCT ON (k) k, actor_name, created_at FROM (" +
                "SELECT jsonb_object_keys(payload) AS k, actor_name, created_at FROM audit_logs WHERE action IN ('CONFIG_UPDATE','SWITCH_TOGGLE','BANNER_UPDATE') AND payload IS NOT NULL" +
                ") x ORDER BY k, created_at DESC")) {
            lastChange.put((String) row.get("k"), Map.of("by", row.get("actorName"), "at", row.get("createdAt")));
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (ConfigDefaults.Def d : ConfigDefaults.ALL.values()) {
            String perm = permFor(d.group());
            if (!ctx.can(perm)) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", d.key());
            m.put("group", d.group());
            m.put("type", d.type());
            m.put("label", d.label());
            m.put("help", d.help());
            m.put("min", d.min());
            m.put("max", d.max());
            m.put("options", d.options());
            m.put("value", all.containsKey(d.key()) ? all.get(d.key()) : Json.M.valueToTree(d.value()));
            m.put("default", Json.M.valueToTree(d.value()));
            m.put("lastChange", lastChange.get(d.key()));
            items.add(m);
        }
        Map<String, Object> plain = new LinkedHashMap<>();
        items.forEach(i -> plain.put((String) i.get("key"), i.get("value")));
        return Map.of("items", items, "settings", plain, "groups", Map.of(
                "SWITCH", "Điều khiển hệ thống", "AI", "Cấu hình AI", "SECURITY", "Bảo mật đăng nhập", "BANNER", "Thông báo đầu trang", "CONTENT", "Nội dung trang công khai"));
    }

    static Object updateSettings(Ctx ctx) {
        ctx.requireUser();
        if (!ctx.can("CONFIG") && !ctx.can("SITE_BANNER")) throw ApiException.forbidden();
        JsonNode body = ctx.body();
        if (!body.isObject() || body.isEmpty()) throw ApiException.badRequest("Không có thay đổi nào");
        Map<String, JsonNode> clean = new LinkedHashMap<>();
        Iterator<Map.Entry<String, JsonNode>> it = body.fields();
        while (it.hasNext()) {
            var e = it.next();
            ConfigDefaults.Def d = ConfigDefaults.ALL.get(e.getKey());
            if (d == null) throw ApiException.badRequest("Không được phép sửa cấu hình: " + e.getKey());
            ctx.requirePermission(permFor(d.group()));
            clean.put(e.getKey(), ConfigDefaults.validate(e.getKey(), e.getValue()));
        }
        Map<String, Object> diff = new LinkedHashMap<>();
        List<String> labels = new ArrayList<>();
        boolean onlySwitch = true, onlyBanner = true;
        for (var e : clean.entrySet()) {
            JsonNode before = SettingsService.get(e.getKey());
            if (before != null && before.equals(e.getValue())) continue;
            ConfigDefaults.Def d = ConfigDefaults.ALL.get(e.getKey());
            SettingsService.set(e.getKey(), e.getValue());
            diff.put(e.getKey(), Map.of("from", before == null ? "" : display(before), "to", display(e.getValue())));
            labels.add(d.label() + ": " + ("BOOL".equals(d.type()) ? (e.getValue().asBoolean() ? "Bật" : "Tắt") : shorten(display(e.getValue()))));
            if (!"SWITCH".equals(d.group())) onlySwitch = false;
            if (!"BANNER".equals(d.group())) onlyBanner = false;
        }
        if (!diff.isEmpty()) {
            String action = onlySwitch ? "SWITCH_TOGGLE" : onlyBanner ? "BANNER_UPDATE" : "CONFIG_UPDATE";
            AuditService.action(ctx, action, "SETTING", String.join(",", diff.keySet()), diff, "Cập nhật cấu hình: " + String.join("; ", labels));
        }
        return Map.of("ok", true, "changed", diff.keySet(), "settings", SettingsService.all());
    }

    private static Object display(JsonNode v) {
        if (v.isBoolean()) return v.asBoolean();
        if (v.isNumber()) return v.numberValue();
        if (v.isTextual()) return v.asText();
        return v.toString();
    }

    private static String shorten(Object o) {
        String s = String.valueOf(o);
        return s.length() > 60 ? s.substring(0, 57) + "…" : s;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    // ===================== SAO LƯU & LỊCH SỬ =====================

    static Object backups(Ctx ctx) {
        ctx.requirePermission("BACKUP");
        return Map.of("backups", Database.query("SELECT b.id, b.file_name, b.kind, b.size_bytes, b.created_at, u.full_name AS created_by_name " +
                "FROM backups b LEFT JOIN users u ON u.id = b.created_by ORDER BY b.created_at DESC"));
    }

    public static final String RESET_PHRASE = "XOA TOAN BO DU LIEU";

    /**
     * Xóa toàn bộ dữ liệu nội dung để bắt đầu lại (chỉ Admin): tự sao lưu trước, giữ lại tài khoản Admin,
     * cấu hình, khóa AI, bộ câu hỏi chuẩn, các bản sao lưu và nhật ký.
     */
    static Object resetData(Ctx ctx) {
        var u = ctx.requirePermission("BACKUP");
        if (!"ADMIN".equals(u.role())) throw ApiException.forbidden();
        if (!RESET_PHRASE.equals(ctx.str("confirm"))) throw ApiException.badRequest("Gõ đúng \"" + RESET_PHRASE + "\" để xác nhận");
        Map<String, Object> r = DataResetService.wipe(ctx, "Xóa toàn bộ dữ liệu để bắt đầu lại");
        return Map.of("ok", true, "backup", r.get("backup"), "counts", r.get("counts"),
                "message", "Đã xóa toàn bộ dữ liệu. Bản sao lưu trước khi xóa: " + r.get("backup") + " (khôi phục được nếu cần).");
    }

    static Object revisions(Ctx ctx) {
        ctx.requirePermission("REVISION_RESTORE");
        String table = ctx.q("table");
        StringBuilder sql = new StringBuilder("SELECT id, table_name, row_key, op, old_data, changed, created_at FROM data_revisions WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (table != null && REVISION_TABLES.containsKey(table)) { sql.append(" AND table_name = ?"); args.add(table); }
        String key = ctx.q("key");
        if (key != null) { sql.append(" AND row_key = ?"); args.add(key); }
        String q = ctx.q("q");
        if (q != null) { sql.append(" AND old_data::text ILIKE ?"); args.add("%" + q + "%"); }
        sql.append(" ORDER BY created_at DESC LIMIT ").append(ctx.qInt("limit", 50, 1, 200));
        List<Map<String, Object>> list = Database.query(sql.toString(), args.toArray());
        for (var r : list) {
            String[] meta = REVISION_TABLES.get((String) r.get("tableName"));
            JsonNode old = (JsonNode) r.get("oldData");
            r.put("tableLabel", meta == null ? r.get("tableName") : meta[1]);
            r.put("title", meta == null ? r.get("rowKey") : old.path(meta[2]).asText(String.valueOf(r.get("rowKey"))));
            r.put("exists", meta != null && Database.count("SELECT COUNT(*) FROM " + r.get("tableName") + " WHERE " + meta[0] + "::text = ?", r.get("rowKey")) > 0);
        }
        Map<String, String> tables = new LinkedHashMap<>();
        REVISION_TABLES.forEach((k, v) -> tables.put(k, v[1]));
        return Map.of("revisions", list, "tables", tables);
    }

    /**
     * Khôi phục bản cũ: dòng đã xóa thì thêm lại; dòng đã sửa thì ghi đè các cột bằng giá trị cũ.
     * Thao tác khôi phục cũng đi qua trigger nên lại có bản lưu -> có thể hoàn tác.
     */
    static Object restoreRevision(Ctx ctx) {
        ctx.requirePermission("REVISION_RESTORE");
        long id = ctx.idParam();
        Map<String, Object> rev = Database.queryOne("SELECT table_name, row_key, op, old_data::text AS old FROM data_revisions WHERE id = ?", id);
        if (rev == null) throw ApiException.notFound("bản lưu");
        String table = (String) rev.get("tableName");
        String[] meta = REVISION_TABLES.get(table);
        if (meta == null) throw ApiException.badRequest("Bảng này không hỗ trợ khôi phục");
        String keyCol = meta[0];
        String key = (String) rev.get("rowKey");
        List<String> cols = Database.query("SELECT column_name FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = ? ORDER BY ordinal_position", table)
                .stream().map(c -> (String) c.get("columnName")).toList();
        String merged = "COALESCE((SELECT to_jsonb(x) FROM " + table + " x WHERE x." + keyCol + "::text = ?), '{}'::jsonb) || ?::jsonb" +
                (cols.contains("updated_at") ? " || jsonb_build_object('updated_at', NOW())" : "");
        Database.tx(() -> {
            boolean exists = Database.count("SELECT COUNT(*) FROM " + table + " WHERE " + keyCol + "::text = ?", key) > 0;
            if (exists) {
                StringBuilder set = new StringBuilder();
                for (String c : cols) if (!c.equals(keyCol)) set.append(set.isEmpty() ? "" : ", ").append(c).append(" = r.").append(c);
                Database.update("UPDATE " + table + " t SET " + set + " FROM jsonb_populate_record(NULL::" + table + ", " + merged + ") r WHERE t." + keyCol + "::text = ?",
                        key, rev.get("old"), key);
            } else {
                Database.update("INSERT INTO " + table + " SELECT * FROM jsonb_populate_record(NULL::" + table + ", " + merged + ")", key, rev.get("old"));
                if ("id".equals(keyCol)) Database.queryOne("SELECT setval(pg_get_serial_sequence('" + table + "', 'id'), GREATEST((SELECT MAX(id) FROM " + table + "), 1))");
            }
            return null;
        });
        if ("settings".equals(table)) SettingsService.invalidate();
        AuditService.action(ctx, "REVISION_RESTORE", table.toUpperCase(), key, Map.of("revision", id, "op", rev.get("op")),
                "Khôi phục bản cũ " + meta[1].toLowerCase() + " #" + key + ("DELETE".equals(rev.get("op")) ? " (đã bị xóa)" : ""));
        return Map.of("ok", true, "message", "DELETE".equals(rev.get("op")) ? "Đã thêm lại dòng đã xóa" : "Đã đưa dữ liệu về bản cũ");
    }

    // ===================== NHẬT KÝ =====================

    /** Admin xem mọi nhật ký; Leader chỉ xem thao tác của chính mình (không xem sự kiện bảo mật của người khác). */
    private static String logWhere(Ctx ctx, List<Object> args) {
        ctx.requirePermission("AUDIT_VIEW");
        StringBuilder w = new StringBuilder(" WHERE 1=1");
        if (!"ADMIN".equals(ctx.user.role())) {
            w.append(" AND actor_id = ?");
            args.add(ctx.user.id());
        }
        String type = ctx.q("type");
        if ("ACTION".equalsIgnoreCase(type) || "SYSTEM".equalsIgnoreCase(type)) { w.append(" AND log_type = ?"); args.add(type.toUpperCase()); }
        String action = ctx.q("action");
        if (action != null && action.matches("[A-Z_]{2,60}")) { w.append(" AND action = ?"); args.add(action); }
        String actor = ctx.q("actor");
        if (actor != null) { w.append(" AND actor_name ILIKE ?"); args.add("%" + actor + "%"); }
        String from = ctx.q("from"), to = ctx.q("to");
        try {
            if (from != null) { w.append(" AND created_at >= ?::date"); args.add(LocalDate.parse(from)); }
            if (to != null) { w.append(" AND created_at < ?::date + 1"); args.add(LocalDate.parse(to)); }
        } catch (Exception e) {
            throw ApiException.badRequest("Ngày lọc có dạng YYYY-MM-DD");
        }
        String q = ctx.q("q");
        if (q != null) {
            w.append(" AND (detail ILIKE ? OR actor_name ILIKE ? OR ip ILIKE ? OR target_id = ?)");
            args.add("%" + q + "%"); args.add("%" + q + "%"); args.add("%" + q + "%"); args.add(q);
        }
        return w.toString();
    }

    static Object logs(Ctx ctx) {
        List<Object> args = new ArrayList<>();
        String where = logWhere(ctx, args);
        int limit = ctx.qInt("limit", 50, 1, 500);
        int offset = ctx.qInt("offset", 0, 0, 1_000_000);
        long total = Database.count("SELECT COUNT(*) FROM audit_logs" + where, args.toArray());
        List<Map<String, Object>> logs = Database.query("SELECT id, actor_id, actor_name, log_type, action, target_type, target_id, payload, detail, ip, created_at FROM audit_logs" + where +
                " ORDER BY created_at DESC, id DESC LIMIT " + limit + " OFFSET " + offset, args.toArray());
        logs.forEach(l -> l.put("actionLabel", ACTIONS.getOrDefault((String) l.get("action"), (String) l.get("action"))));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("logs", logs);
        out.put("total", total);
        out.put("actions", ACTIONS);
        out.put("scope", "ADMIN".equals(ctx.user.role()) ? "ALL" : "SELF");
        return out;
    }

    static Object exportLogs(Ctx ctx) {
        List<Object> args = new ArrayList<>();
        String where = logWhere(ctx, args);
        List<Map<String, Object>> logs = Database.query("SELECT created_at, log_type, action, actor_name, target_type, target_id, detail, ip, payload::text AS payload FROM audit_logs" + where +
                " ORDER BY created_at DESC LIMIT 10000", args.toArray());
        StringBuilder csv = new StringBuilder("\uFEFFThời gian,Loại,Thao tác,Người làm,Đối tượng,Mã đối tượng,Mô tả,IP,Chi tiết\r\n");
        for (var l : logs) {
            csv.append(String.join(",", List.of(
                    cell(l.get("createdAt")), cell("SYSTEM".equals(l.get("logType")) ? "Hệ thống" : "Thao tác"),
                    cell(ACTIONS.getOrDefault((String) l.get("action"), String.valueOf(l.get("action")))), cell(l.get("actorName")),
                    cell(l.get("targetType")), cell(l.get("targetId")), cell(l.get("detail")), cell(l.get("ip")), cell(l.get("payload"))))).append("\r\n");
        }
        AuditService.action(ctx, "LOG_EXPORT", "AUDIT", null, Map.of("count", logs.size()), "Xuất " + logs.size() + " dòng nhật ký ra CSV");
        return new HttpApp.RawResponse("text/csv; charset=utf-8", csv.toString().getBytes(StandardCharsets.UTF_8),
                Map.of("Content-Disposition", "attachment; filename=\"nhat-ky-" + LocalDate.now(DashboardController.zone()) + ".csv\"", "Cache-Control", "no-store"));
    }

    /** Ô CSV an toàn: có ngoặc kép, chặn công thức Excel (=, +, -, @). */
    private static String cell(Object v) {
        String s = v == null ? "" : String.valueOf(v);
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
