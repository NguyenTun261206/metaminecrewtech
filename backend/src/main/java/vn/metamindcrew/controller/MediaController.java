package vn.metamindcrew.controller;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;

import java.util.Base64;
import java.util.Map;

/**
 * Ảnh tải lên (ảnh đại diện, ảnh hồ sơ, ảnh dự án). Lưu trong CSDL vì ổ đĩa Render bị xóa mỗi lần deploy.
 * Chỉ nhận ảnh JPEG/PNG/WebP/GIF thật (kiểm tra chữ ký tệp, không tin phần mở rộng), tối đa 2MB.
 */
public final class MediaController {
    static final int MAX_BYTES = 2 * 1024 * 1024;

    private MediaController() {}

    public static void register(Router r) {
        r.post("/api/media", MediaController::upload);
        r.get("/api/media/{id}", MediaController::serve);
    }

    static String sniff(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        if (b.length > 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "image/gif";
        return null;
    }

    static Object upload(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        String b64 = ctx.required("dataBase64", "ảnh");
        byte[] data;
        try {
            data = Base64.getDecoder().decode(b64.replaceFirst("^data:[^,]*,", ""));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Ảnh tải lên bị lỗi, hãy chọn lại");
        }
        if (data.length == 0) throw ApiException.badRequest("Ảnh trống");
        if (data.length > MAX_BYTES) throw ApiException.badRequest("Ảnh tối đa 2MB. Hãy chọn ảnh nhỏ hơn.");
        String mime = sniff(data);
        if (mime == null) throw ApiException.badRequest("Chỉ nhận ảnh JPG, PNG, WebP hoặc GIF");
        String purpose = ctx.str("purpose");
        if (purpose == null || !purpose.matches("AVATAR|PROFILE|PROJECT|COMMUNITY|OTHER")) purpose = "OTHER";
        // Thành viên thường: tối đa 20 ảnh/ngày để tránh lạm dụng
        if ("MEMBER".equals(u.role()) && Database.count("SELECT COUNT(*) FROM media WHERE uploaded_by = ? AND created_at > NOW() - INTERVAL '1 day'", u.id()) >= 20) {
            throw new ApiException(429, "Bạn đã tải quá nhiều ảnh hôm nay");
        }
        String name = ctx.maxLen("fileName", "Tên tệp", 200);
        boolean portrait = purpose.equals("AVATAR") || purpose.equals("PROFILE");
        if (portrait && !mime.equals("image/gif")) {   // ảnh đại diện: tự căn khuôn mặt vào khung vuông
            byte[] sq = vn.metamindcrew.util.SmartCrop.square(data, 640);
            if (sq != null) { data = sq; mime = "image/jpeg"; }
        }
        // Có cấu hình Cloudinary thì lưu ngoài để database không bị đầy; lỗi thì lưu vào database như cũ
        String ext = vn.metamindcrew.service.StorageService.upload(data, mime, "image", name);
        if (ext != null && portrait) ext = ext.replace("/image/upload/", "/image/upload/c_thumb,g_face,ar_1:1,w_640/");
        long id = Database.insert("INSERT INTO media(mime, data, size_bytes, file_name, purpose, uploaded_by, external_url, auto_cropped) VALUES (?,?,?,?,?,?,?,?)",
                mime, ext == null ? data : null, data.length, name, purpose, u.id(), ext, portrait);
        ctx.status = 201;
        return Map.of("id", id, "url", "/api/media/" + id, "size", data.length, "mime", mime);
    }

    /** Một lần sau khi khởi động: tự căn các ảnh đại diện cũ (ảnh dọc bị cắt mất đầu, tóc). */
    public static void recropOldAvatars() {
        Thread.ofVirtual().start(() -> {
            try {
                int n = 0;
                for (var r : Database.query("SELECT m.id FROM media m WHERE NOT m.auto_cropped AND m.data IS NOT NULL AND m.mime <> 'image/gif' AND (m.purpose IN ('AVATAR','PROFILE') " +
                        "OR EXISTS (SELECT 1 FROM users u WHERE u.avatar_url = '/api/media/' || m.id) OR EXISTS (SELECT 1 FROM members x WHERE x.avatar_url = '/api/media/' || m.id) " +
                        "OR EXISTS (SELECT 1 FROM project_members p WHERE p.avatar_url = '/api/media/' || m.id)) LIMIT 500")) {
                    long id = ((Number) r.get("id")).longValue();
                    Map<String, Object> m = Database.queryOne("SELECT data FROM media WHERE id = ?", id);
                    byte[] sq = m == null ? null : vn.metamindcrew.util.SmartCrop.square((byte[]) m.get("data"), 640);
                    if (sq != null) {
                        Database.update("UPDATE media SET data = ?, size_bytes = ?, mime = 'image/jpeg', auto_cropped = TRUE WHERE id = ?", sq, sq.length, id);
                        n++;
                    } else Database.update("UPDATE media SET auto_cropped = TRUE WHERE id = ?", id);
                }
                if (n > 0) System.out.println("[MEDIA] Đã tự căn " + n + " ảnh đại diện cũ");
            } catch (Exception e) {
                System.err.println("[MEDIA] Tự căn ảnh cũ lỗi: " + e.getMessage());
            }
        });
    }

    static Object serve(Ctx ctx) {
        Map<String, Object> m = Database.queryOne("SELECT mime, data, external_url FROM media WHERE id = ?", ctx.idParam());
        if (m == null) throw ApiException.notFound("ảnh");
        if (m.get("externalUrl") != null) {
            ctx.status = 302;
            return new HttpApp.RawResponse("text/plain", new byte[0], Map.of("Location", (String) m.get("externalUrl"), "Cache-Control", "public, max-age=86400"));
        }
        return new HttpApp.RawResponse((String) m.get("mime"), (byte[]) m.get("data"), Map.of(
                "Cache-Control", "public, max-age=604800",
                "X-Content-Type-Options", "nosniff",
                "Content-Security-Policy", "default-src 'none'; img-src 'self'; style-src 'unsafe-inline'",
                "Cross-Origin-Resource-Policy", "cross-origin"));
    }
}
