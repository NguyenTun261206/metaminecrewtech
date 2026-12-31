package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.service.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Thư viện tài liệu: thành viên chia sẻ tệp (PDF, Word, PowerPoint, Excel, ZIP, ảnh, TXT) hoặc đường dẫn.
 * Tệp lưu trong database (document_files) nên giới hạn dung lượng mỗi tệp và tổng thư viện (Điều khiển hệ thống).
 * AI tự gợi ý chuyên mục, thẻ, mô tả khi người tải lên để trống.
 */
public final class DocumentController {
    static final RateLimiter UPLOAD_LIMIT = new RateLimiter(10, 60 * 60_000L);
    public static final Map<String, String> CATEGORIES = new LinkedHashMap<>();
    static {
        CATEGORIES.put("GIAO_TRINH", "Giáo trình");
        CATEGORIES.put("BAI_GIANG", "Bài giảng, slide");
        CATEGORIES.put("DE_THI", "Đề thi, bài tập");
        CATEGORIES.put("CV_PHONG_VAN", "CV, phỏng vấn");
        CATEGORIES.put("KY_NANG", "Kỹ năng");
        CATEGORIES.put("NGHIEN_CUU", "Nghiên cứu");
        CATEGORIES.put("KHAC", "Khác");
    }
    static final Map<String, String> MIME = Map.ofEntries(
            Map.entry("pdf", "application/pdf"), Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"), Map.entry("doc", "application/msword"),
            Map.entry("ppt", "application/vnd.ms-powerpoint"), Map.entry("xls", "application/vnd.ms-excel"), Map.entry("zip", "application/zip"),
            Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"),
            Map.entry("txt", "text/plain; charset=utf-8"), Map.entry("md", "text/plain; charset=utf-8"));

    private DocumentController() {}

    public static void register(Router r) {
        r.get("/api/documents", DocumentController::list);
        r.post("/api/documents", ctx -> { vn.metamindcrew.service.EmailVerifyService.require(ctx.requireUser(), "chia sẻ tài liệu"); return create(ctx); });
        r.get("/api/documents/{id}/download", DocumentController::download);
        r.delete("/api/documents/{id}", DocumentController::delete);
        r.post("/api/documents/{id}/hide", DocumentController::hide);
        r.get("/api/leader/queue/docs", ctx -> {
            ctx.requirePermission("COMMUNITY_MODERATE");
            return Map.of("documents", Database.query("SELECT d.id, d.title, d.description, d.file_name, d.url, d.created_at, u.full_name AS uploader_name " +
                    "FROM documents d LEFT JOIN users u ON u.id = d.uploaded_by WHERE d.status = 'HIDDEN' ORDER BY d.created_at DESC LIMIT 50"));
        });
    }

    static Object list(Ctx ctx) {
        List<Object> args = new ArrayList<>();
        StringBuilder w = new StringBuilder(" WHERE d.status = 'PUBLISHED'");
        String cat = ctx.q("category");
        if (cat != null && CATEGORIES.containsKey(cat)) { w.append(" AND d.category = ?"); args.add(cat); }
        String q = ctx.q("q");
        if (q != null && !q.isBlank()) {
            w.append(" AND (d.title ILIKE ? OR d.description ILIKE ? OR d.tags ILIKE ?)");
            String like = "%" + q.trim().replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(like); args.add(like); args.add(like);
        }
        if ("1".equals(ctx.q("mine")) && ctx.user != null) { w.append(" AND d.uploaded_by = ?"); args.add(ctx.user.id()); }
        int limit = ctx.qInt("limit", 20, 1, 50), page = ctx.qInt("page", 1, 1, 500);
        long total = Database.count("SELECT COUNT(*) FROM documents d" + w, args.toArray());
        List<Object> a2 = new ArrayList<>(args);
        a2.add(limit); a2.add((page - 1) * limit);
        List<Map<String, Object>> rows = Database.query("SELECT d.id, d.title, d.description, d.category, d.tags, d.url, d.file_name, d.mime, d.size_bytes, d.downloads, d.created_at, " +
                "d.uploaded_by, u.full_name AS uploader_name, u.username AS uploader_username FROM documents d LEFT JOIN users u ON u.id = d.uploaded_by" + w +
                " ORDER BY d.created_at DESC LIMIT ? OFFSET ?", a2.toArray());
        for (var d : rows) {
            d.put("categoryLabel", CATEGORIES.getOrDefault(String.valueOf(d.get("category")), "Khác"));
            d.put("mine", ctx.user != null && d.get("uploadedBy") != null && ((Number) d.get("uploadedBy")).longValue() == ctx.user.id());
            d.put("canManage", ctx.user != null && (Boolean.TRUE.equals(d.get("mine")) || ctx.user.isStaff()));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("documents", rows);
        out.put("total", total);
        out.put("pages", Math.max(1, (total + limit - 1) / limit));
        out.put("categories", CATEGORIES);
        out.put("maxMb", SettingsService.integer("doc_max_mb", 5));
        long used = Database.count("SELECT COALESCE(SUM(d.size_bytes), 0) FROM documents d JOIN document_files f ON f.document_id = d.id WHERE f.data IS NOT NULL");
        out.put("usedMb", Math.round(used / 1048576.0 * 10) / 10.0);
        out.put("quotaMb", SettingsService.integer("doc_quota_mb", 300));
        return out;
    }

    static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static boolean starts(byte[] d, int... sig) {
        if (d.length < sig.length) return false;
        for (int i = 0; i < sig.length; i++) if ((d[i] & 0xff) != sig[i]) return false;
        return true;
    }

    /** Kiểm tra nội dung tệp khớp với phần mở rộng (chống đổi đuôi tệp độc hại). */
    static boolean contentOk(String ext, byte[] d) {
        return switch (ext) {
            case "pdf" -> starts(d, 0x25, 0x50, 0x44, 0x46);
            case "docx", "pptx", "xlsx", "zip" -> starts(d, 0x50, 0x4B, 0x03, 0x04);
            case "doc", "ppt", "xls" -> starts(d, 0xD0, 0xCF, 0x11, 0xE0);
            case "png" -> starts(d, 0x89, 0x50, 0x4E, 0x47);
            case "jpg", "jpeg" -> starts(d, 0xFF, 0xD8, 0xFF);
            case "txt", "md" -> {
                for (byte x : d) if (x == 0) yield false;
                try { StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(d)); yield true; } catch (Exception e) { yield false; }
            }
            default -> false;
        };
    }

    static Object create(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        if (!u.isStaff() && CommunityService.needsReview(u)) throw new ApiException(403, "Tài khoản mới cần hoạt động ít nhất " +
                SettingsService.integer("community_review_new_days", 7) + " ngày trước khi chia sẻ tài liệu");
        UPLOAD_LIMIT.check("doc:" + u.id(), "Bạn tải lên quá nhiều tài liệu, vui lòng thử lại sau");
        JsonNode b = ctx.body();
        String title = b.path("title").asText("").trim();
        if (title.length() < 3 || title.length() > 200) throw ApiException.badRequest("Tên tài liệu 3–200 ký tự");
        String desc = b.path("description").asText("").trim();
        if (desc.length() > 1000) throw ApiException.badRequest("Mô tả tối đa 1.000 ký tự");
        String cat = b.path("category").asText("");
        String tags = b.path("tags").asText("").trim();
        if (tags.length() > 300) tags = tags.substring(0, 300);
        String url = b.path("url").asText("").trim();
        String fileName = b.path("fileName").asText("").trim().replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_");
        byte[] data = null;
        String mime = null;
        if (!url.isEmpty()) {
            if (!url.matches("^https://\\S{4,500}$")) throw ApiException.badRequest("Đường dẫn phải bắt đầu bằng https://");
        } else {
            String b64 = b.path("dataBase64").asText("");
            if (b64.isEmpty() || fileName.isEmpty()) throw ApiException.badRequest("Chọn tệp hoặc nhập đường dẫn tài liệu");
            if (fileName.length() > 200) fileName = fileName.substring(fileName.length() - 200);
            try { data = Base64.getDecoder().decode(b64.replaceFirst("^data:[^,]*,", "")); } catch (Exception e) { throw ApiException.badRequest("Tệp không hợp lệ"); }
            int maxMb = SettingsService.integer("doc_max_mb", 5);
            if (data.length > maxMb * 1048576L) throw ApiException.badRequest("Tệp tối đa " + maxMb + "MB");
            String ext = ext(fileName);
            mime = MIME.get(ext);
            if (mime == null) throw ApiException.badRequest("Chỉ nhận PDF, Word, PowerPoint, Excel, ZIP, PNG, JPG, TXT");
            if (!contentOk(ext, data)) throw ApiException.badRequest("Nội dung tệp không khớp với đuôi ." + ext);
            long used = Database.count("SELECT COALESCE(SUM(d.size_bytes), 0) FROM documents d JOIN document_files f ON f.document_id = d.id WHERE f.data IS NOT NULL");
            if (!vn.metamindcrew.service.StorageService.enabled() && used + data.length > SettingsService.integer("doc_quota_mb", 300) * 1048576L)
                throw new ApiException(507, "Thư viện đã đầy dung lượng. Báo Admin dọn bớt hoặc chia sẻ bằng đường dẫn (Google Drive...)");
        }
        boolean ai = false;
        if (!CATEGORIES.containsKey(cat) || "KHAC".equals(cat) || tags.isEmpty() || desc.isEmpty()) {
            Map<String, Object> meta = AiAssist.documentMeta(title, desc, fileName.isEmpty() ? url : fileName, u);
            if (meta != null) {
                ai = true;
                if (!CATEGORIES.containsKey(cat) || "KHAC".equals(cat)) cat = String.valueOf(meta.get("category"));
                if (tags.isEmpty()) tags = String.valueOf(meta.get("tags"));
                if (desc.isEmpty()) desc = NotificationService.snippet(String.valueOf(meta.get("description")), 1000);
            }
        }
        if (!CATEGORIES.containsKey(cat)) cat = "KHAC";
        String flag = u.isStaff() ? null : AiAssist.moderate(title, desc, u);
        String status = flag == null ? "PUBLISHED" : "HIDDEN";
        long id = Database.insert("INSERT INTO documents(title, description, category, tags, url, file_name, mime, size_bytes, status, uploaded_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                title, desc.isEmpty() ? null : desc, cat, tags.isEmpty() ? null : tags, url.isEmpty() ? null : url, fileName.isEmpty() ? null : fileName, mime,
                data == null ? 0 : data.length, status, u.id());
        if (data != null) {
            String ext = vn.metamindcrew.service.StorageService.upload(data, mime, "raw", fileName);
            Database.update("INSERT INTO document_files(document_id, data, external_url) VALUES (?,?,?)", id, ext == null ? data : null, ext);
        }
        if (flag != null) NotificationService.notifyMany(NotificationService.moderatorsFor(u.id()), "MOD", "AI giữ lại tài liệu của " + u.fullName(),
                NotificationService.snippet(title, 140), "admin/khong-gian-leader.html", u.id());
        return Map.of("id", id, "status", status, "aiFilled", ai, "message", flag != null
                ? "Tài liệu bị bộ lọc tự động giữ lại (" + flag + "). Leader sẽ xem xét."
                : ai ? "Đã chia sẻ tài liệu. AI đã điền giúp chuyên mục, thẻ và mô tả." : "Đã chia sẻ tài liệu");
    }

    static Object download(Ctx ctx) {
        long id = ctx.idParam();
        Map<String, Object> d = Database.queryOne("SELECT d.status, d.url, d.file_name, d.mime, d.uploaded_by, f.data, f.external_url FROM documents d LEFT JOIN document_files f ON f.document_id = d.id WHERE d.id = ?", id);
        if (d == null) throw ApiException.notFound("tài liệu");
        boolean owner = ctx.user != null && d.get("uploadedBy") != null && ((Number) d.get("uploadedBy")).longValue() == ctx.user.id();
        if (!"PUBLISHED".equals(d.get("status")) && !owner && (ctx.user == null || !ctx.user.isStaff())) throw ApiException.notFound("tài liệu");
        Database.update("UPDATE documents SET downloads = downloads + 1 WHERE id = ?", id);
        if (d.get("url") != null) return Map.of("url", d.get("url"));
        if (d.get("externalUrl") != null) return Map.of("url", d.get("externalUrl"));
        if (d.get("data") == null) throw ApiException.notFound("tệp tài liệu (có thể đã mất khi khôi phục bản sao lưu)");
        String name = String.valueOf(d.get("fileName"));
        String ascii = name.replaceAll("[^A-Za-z0-9._-]", "_");
        return new HttpApp.RawResponse(String.valueOf(d.get("mime")), (byte[]) d.get("data"), Map.of(
                "Content-Disposition", "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20"),
                "X-Content-Type-Options", "nosniff", "Cache-Control", "private, max-age=600"));
    }

    static Object delete(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> d = Database.queryOne("SELECT title, uploaded_by FROM documents WHERE id = ?", id);
        if (d == null) throw ApiException.notFound("tài liệu");
        boolean owner = d.get("uploadedBy") != null && ((Number) d.get("uploadedBy")).longValue() == u.id();
        if (!owner && !u.isStaff()) throw ApiException.forbidden();
        Database.update("DELETE FROM documents WHERE id = ?", id);
        if (!owner) AuditService.action(ctx, "DOC_DELETE", "DOCUMENT", id, "Xóa tài liệu \"" + d.get("title") + "\"");
        return Map.of("ok", true);
    }

    static Object hide(Ctx ctx) {
        AuthUser u = ctx.requirePermission("COMMUNITY_MODERATE");
        long id = ctx.idParam();
        boolean show = ctx.body().path("show").asBoolean(false);
        Map<String, Object> d = Database.queryOne("SELECT title, uploaded_by FROM documents WHERE id = ?", id);
        if (d == null) throw ApiException.notFound("tài liệu");
        Database.update("UPDATE documents SET status = ? WHERE id = ?", show ? "PUBLISHED" : "HIDDEN", id);
        AuditService.action(ctx, show ? "DOC_SHOW" : "DOC_HIDE", "DOCUMENT", id, (show ? "Hiện lại" : "Ẩn") + " tài liệu \"" + d.get("title") + "\"");
        if (d.get("uploadedBy") != null) NotificationService.notify(((Number) d.get("uploadedBy")).longValue(), "DOC", show ? "Tài liệu của bạn đã được hiện lại" : "Tài liệu của bạn đã bị ẩn",
                (String) d.get("title"), "thu-vien.html", u.id());
        return Map.of("ok", true);
    }
}
