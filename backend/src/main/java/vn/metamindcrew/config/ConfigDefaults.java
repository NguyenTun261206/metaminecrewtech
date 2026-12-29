package vn.metamindcrew.config;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Json;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tham số nghiệp vụ có MỘT nguồn duy nhất (theo config/configDefaults.js của HHT Tuyển sinh).
 * Mỗi lần khởi động chỉ thêm khóa còn thiếu, không ghi đè giá trị Admin đã sửa.
 */
public final class ConfigDefaults {

    public record Def(String key, Object value, String type, String group, String label, String help,
                      Integer min, Integer max, List<String> options) {}

    public static final Map<String, Def> ALL = new LinkedHashMap<>();
    static {
        // ---- Công tắc hệ thống ----
        c("registration_open", true, "BOOL", "SWITCH", "Cho phép đăng ký thành viên mới", "Mở cổng Đăng ký vào cộng đồng cho sinh viên các trường");
        c("app_sync", true, "BOOL", "SWITCH", "Đồng bộ API phiên bản App", "Giữ đồng bộ phiên đăng nhập giữa Web và ứng dụng di động");
        c("maintenance_mode", false, "BOOL", "SWITCH", "Chế độ bảo trì hệ thống", "Tạm khóa truy cập công khai khi nâng cấp máy chủ (Admin, Leader vẫn đăng nhập được)");
        c("ai_enabled", true, "BOOL", "SWITCH", "AI soạn câu trả lời", "Tắt thì trợ lý và nhập liệu chỉ dùng bộ quy tắc, không gọi AI");
        c("ai_qa_enabled", true, "BOOL", "SWITCH", "Trợ lý hỏi đáp thành viên mới", "Bật/tắt trợ lý hỏi đáp trên trang công khai");

        // ---- AI ----
        c("llm_model", "gemini-2.5-flash", "STRING", "AI", "Mô hình chính", "Tên mô hình dùng để soạn câu trả lời và đọc dữ liệu");
        c("llm_fallback_model", "gemini-2.5-flash-lite", "STRING", "AI", "Mô hình dự phòng", "Dùng khi mô hình chính lỗi, quá tải hoặc sai tên");
        c("ai_style", "Thân thiện, chuẩn mực sinh viên Việt Nam", "STRING", "AI", "Phong cách phản hồi", "Cách xưng hô và mức độ trang trọng của câu trả lời",
                null, null, List.of("Thân thiện, chuẩn mực sinh viên Việt Nam", "Ngắn gọn, tập trung kỹ thuật", "Trang trọng, lịch sự"));
        c("ai_daily_limit", 30, "INT", "AI", "Giới hạn lượt gọi / thành viên / ngày", "Admin không bị giới hạn", 1, 1000);
        c("ai_max_words", 150, "INT", "AI", "Số từ tối đa mỗi câu trả lời", "Hướng dẫn độ dài cho AI", 50, 400);
        c("ai_extra_instructions", "", "STRING", "AI", "Hướng dẫn bổ sung", "Yêu cầu riêng gửi kèm cho AI (không thay được quy tắc chống bịa)");

        // ---- Bảo mật ----
        c("password_min_length", 8, "INT", "SECURITY", "Độ dài mật khẩu tối thiểu", "Áp dụng khi đặt hoặc đổi mật khẩu (luôn cần cả chữ và số)", 8, 64);
        c("session_ttl_hours", 72, "INT", "SECURITY", "Thời hạn phiên đăng nhập (giờ)", "Hết thời hạn phải đăng nhập lại", 1, 720);
        c("login_max_failed_attempts", 5, "INT", "SECURITY", "Số lần nhập sai trước khi tạm khóa", "Nhập sai mật khẩu liên tiếp bấy nhiêu lần thì tạm khóa tài khoản", 3, 20);
        c("login_lock_minutes", 15, "INT", "SECURITY", "Thời gian tạm khóa (phút)", "Tài khoản tự mở lại sau số phút này", 1, 1440);

        // ---- Thông báo trên đầu mọi trang ----
        c("site_banner_enabled", false, "BOOL", "BANNER", "Hiện thông báo", "Thanh thông báo trên đầu mọi trang công khai");
        c("site_banner_text", "", "STRING", "BANNER", "Nội dung thông báo", "Tối đa 300 ký tự");
        c("site_banner_level", "INFO", "STRING", "BANNER", "Mức thông báo", "INFO: tin thường, WARN: thay đổi lịch, URGENT: khẩn",
                null, null, List.of("INFO", "WARN", "URGENT"));
        c("site_banner_link", "", "STRING", "BANNER", "Liên kết xem chi tiết", "Để trống nếu không cần");
        c("site_banner_until", "", "STRING", "BANNER", "Tự ẩn sau ngày", "YYYY-MM-DD, để trống = hiện đến khi tắt");

        // ---- Nội dung ----
        cj("contact", """
                {"email":"lienhe@metamindcrew.vn","phone":"0904 821 956","phoneOwner":"Nguyễn Minh Anh","hours":"Thứ 2 – Thứ 7 • 08:30 – 20:00",
                 "facebook":"https://fb.com/metamindcrew.vn","zalo":"https://zalo.me/g/metamindcrew","telegram":"https://t.me/metamindcrew_official",
                 "tiktok":"https://www.tiktok.com/@metamindcrew.vn"}""", "CONTENT", "Thông tin liên hệ", "Email, số điện thoại, mạng xã hội trên trang Liên hệ");
        cj("stats_override", "{\"schools\": 14, \"membersLabel\": \"160+\"}", "CONTENT", "Số liệu hiển thị", "Số trường kết nối, nhãn số thành viên trên Trang chủ");
    }

    private ConfigDefaults() {}

    private static void c(String key, Object v, String type, String group, String label, String help) {
        c(key, v, type, group, label, help, null, null, null);
    }

    private static void c(String key, Object v, String type, String group, String label, String help, int min, int max) {
        c(key, v, type, group, label, help, min, max, null);
    }

    private static void c(String key, Object v, String type, String group, String label, String help, Integer min, Integer max, List<String> options) {
        ALL.put(key, new Def(key, v, type, group, label, help, min, max, options));
    }

    private static void cj(String key, String json, String group, String label, String help) {
        ALL.put(key, new Def(key, Json.parse(json), "JSON", group, label, help, null, null, null));
    }

    /** Kiểm tra kiểu và biên trước khi lưu. */
    public static JsonNode validate(String key, JsonNode v) {
        Def d = ALL.get(key);
        if (d == null) throw ApiException.badRequest("Không có tham số: " + key);
        switch (d.type()) {
            case "BOOL" -> {
                if (!v.isBoolean()) throw ApiException.badRequest(d.label() + ": cần bật hoặc tắt");
            }
            case "INT" -> {
                if (!v.canConvertToInt() || (v.isTextual() && !v.asText().matches("-?\\d+"))) throw ApiException.badRequest(d.label() + ": cần là số nguyên");
                int n = v.asInt();
                if (d.min() != null && n < d.min() || d.max() != null && n > d.max()) {
                    throw ApiException.badRequest(d.label() + " phải từ " + d.min() + " đến " + d.max());
                }
                return Json.M.getNodeFactory().numberNode(n);
            }
            case "STRING" -> {
                String s = v.isNull() ? "" : v.asText().trim();
                int max = key.equals("ai_extra_instructions") ? 2000 : 300;
                if (s.length() > max) throw ApiException.badRequest(d.label() + " tối đa " + max + " ký tự");
                if (d.options() != null && !s.isEmpty() && !d.options().contains(s) && !key.equals("ai_style")) {
                    throw ApiException.badRequest(d.label() + " không hợp lệ");
                }
                if (key.equals("site_banner_link") && !s.isEmpty() && !s.matches("^(https?://|/|[\\w-]+\\.html).*")) {
                    throw ApiException.badRequest("Liên kết phải bắt đầu bằng http(s):// hoặc là trang trong website");
                }
                if (key.equals("site_banner_until") && !s.isEmpty() && !s.matches("\\d{4}-\\d{2}-\\d{2}")) {
                    throw ApiException.badRequest("Ngày tự ẩn có dạng YYYY-MM-DD");
                }
                return Json.M.getNodeFactory().textNode(s);
            }
            case "JSON" -> {
                if (!v.isObject()) throw ApiException.badRequest(d.label() + ": dữ liệu không hợp lệ");
            }
            default -> { }
        }
        return v;
    }
}
