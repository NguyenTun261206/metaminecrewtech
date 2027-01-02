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
        c("ollama_enabled", true, "BOOL", "AI", "Dùng AI Ollama trên máy chủ", "Ưu tiên Ollama cho mọi tính năng AI (miễn phí, dữ liệu không ra ngoài). Tắt thì chỉ dùng khóa AI trên mạng");
        c("ollama_url", "http://127.0.0.1:11434", "STRING", "AI", "Địa chỉ Ollama", "Chỉ nên là địa chỉ nội bộ của máy chủ (biến OLLAMA_URL ghi đè)");
        c("ollama_model_chat", "qwen2.5:3b", "STRING", "AI", "Model trò chuyện", "Trợ lý, Telegram, trả lời câu hỏi");
        c("ollama_model_heavy", "qwen2.5:3b", "STRING", "AI", "Model việc dài", "AI Planner, nhập dữ liệu, dịch, bản tin, báo cáo");
        c("ollama_model_light", "qwen2.5:1.5b", "STRING", "AI", "Model việc nhẹ", "Kiểm duyệt, gắn thẻ, tóm tắt ngắn, viết giúp");
        c("ollama_model_embed", "bge-m3", "STRING", "AI", "Model hiểu nghĩa", "Tạo vector nghĩa để trợ lý và ô tìm kiếm hiểu câu hỏi");
        c("ollama_num_ctx", 8192, "INT", "AI", "Độ dài ngữ cảnh Ollama", "Số token model đọc được mỗi lần (lớn hơn: hiểu nhiều hơn nhưng chậm và tốn RAM)", 2048, 32768);
        c("ollama_keep_alive", "30m", "STRING", "AI", "Giữ model trong bộ nhớ", "Thời gian giữ model nạp sẵn sau lần dùng cuối (vd 30m, 2h, -1 = luôn giữ)");
        c("ai_route_chat", "auto", "STRING", "AI", "Trợ lý chạy bằng", "auto: Ollama trước, lỗi thì khóa AI trên mạng; ollama: chỉ Ollama; cloud: chỉ khóa trên mạng", null, null, java.util.List.of("auto", "ollama", "cloud"));
        c("ai_route_heavy", "auto", "STRING", "AI", "Việc dài chạy bằng", "AI Planner, nhập dữ liệu, dịch, bản tin", null, null, java.util.List.of("auto", "ollama", "cloud"));
        c("ai_route_light", "auto", "STRING", "AI", "Việc nhẹ chạy bằng", "Kiểm duyệt, gắn thẻ, tóm tắt", null, null, java.util.List.of("auto", "ollama", "cloud"));
        c("ai_semantic_search", true, "BOOL", "AI", "Hiểu nghĩa câu hỏi", "Trợ lý và ô tìm kiếm dùng vector nghĩa (cần model hiểu nghĩa trên Ollama)");
        c("ai_semantic_min", 50, "INT", "AI", "Ngưỡng giống nghĩa (%)", "Chỉ dùng mục có độ giống nghĩa từ mức này (thấp: tìm rộng hơn nhưng dễ lạc đề)", 20, 95);
        c("ai_answer_cache", true, "BOOL", "AI", "Nhớ câu trả lời lặp lại", "Câu hỏi giống nhau (không hỏi về bản thân) trả lời ngay trong 15 phút");
        c("planner_auto_tick", true, "BOOL", "SWITCH", "Tự đánh dấu việc kế hoạch", "Nộp thử thách, được điểm danh, gửi đơn dự án, đặt lịch mentor… thì việc tương ứng trong kế hoạch tự xong");
        c("planner_quiz", true, "BOOL", "SWITCH", "Kiểm tra nhanh cuối giai đoạn", "Ở mốc kiểm tra, AI ra 5 câu trắc nghiệm; sai nhiều thì thêm bài ôn vào tuần sau");
        c("ai_enabled", true, "BOOL", "SWITCH", "AI soạn câu trả lời", "Tắt thì trợ lý và nhập liệu chỉ dùng bộ quy tắc, không gọi AI");
        c("ai_qa_enabled", true, "BOOL", "SWITCH", "Trợ lý hỏi đáp thành viên mới", "Bật/tắt trợ lý hỏi đáp trên trang công khai");
        c("community_enabled", true, "BOOL", "SWITCH", "Mở khu Cộng đồng & Chat tổng", "Tắt thì thành viên không đăng bài, bình luận, chat được (Admin, Leader vẫn dùng)");
        c("community_review_all", false, "BOOL", "SWITCH", "Duyệt mọi bài cộng đồng", "Bật thì mọi bài của thành viên đều chờ Leader duyệt; tắt thì chỉ duyệt bài của tài khoản mới");
        c("ai_moderation", true, "BOOL", "SWITCH", "AI kiểm duyệt bài cộng đồng", "AI đọc bài mới; bài có dấu hiệu vi phạm chuyển sang chờ Leader duyệt (luôn có bộ lọc từ ngữ dù tắt AI)");
        c("ai_morning_digest", true, "BOOL", "SWITCH", "Bản tin sáng do AI soạn", "7:00 mỗi sáng gửi mỗi người \"Hôm nay bạn cần làm gì\" vào chuông (và email nếu bật)");
        c("ai_weekly_insight", true, "BOOL", "SWITCH", "AI phân tích tuần cho Admin", "Báo cáo lãnh đạo có nhận xét AI; sáng thứ Hai gửi Admin bản phân tích tuần");
        c("ai_translate", true, "BOOL", "SWITCH", "AI dịch giao diện", "Khi người xem chọn ngôn ngữ khác, AI dịch phần chưa có trong từ điển và lưu lại để dùng lại");
        c("ai_auto_answer", true, "BOOL", "SWITCH", "AI gợi ý lời giải bài Hỏi đáp", "Bài Hỏi đáp vừa đăng được trợ lý AI bình luận gợi ý lời giải đầu tiên");
        c("email_notifications", false, "BOOL", "SWITCH", "Gửi email thông báo", "Gửi email khi được giao việc, có thông báo nhóm, mở điểm danh (cần cấu hình RESEND_API_KEY)");
        c("leader_profile_direct", true, "BOOL", "SWITCH", "Leader tự đăng hồ sơ Giới thiệu", "Leader và Admin sửa hồ sơ trên trang Giới thiệu là hiện ngay, không cần duyệt. Leader mới được phân quyền tự có hồ sơ cơ bản.");
        c("email_verify_required", true, "BOOL", "SWITCH", "Bắt buộc xác thực email", "Thành viên mới phải nhập mã gửi qua email trước khi đăng bài, bình luận, chat, đăng ký sự kiện (chỉ khi đã bật gửi email RESEND_API_KEY)");
        c("google_login", true, "BOOL", "SWITCH", "Đăng nhập bằng Google", "Hiện nút Google ở trang đăng nhập (cần biến GOOGLE_CLIENT_ID)");
        c("buddy_weekly", true, "BOOL", "SWITCH", "Gợi ý bạn học hằng tuần", "9:00 thứ Hai gợi ý mỗi thành viên 3 người nên kết nối (cùng kỹ năng, trường, nhóm, giờ rảnh)");
        c("inactive_weekly", true, "BOOL", "SWITCH", "Báo thành viên vắng lâu", "9:00 thứ Hai báo Leader số thành viên vắng hơn 3 tuần để gửi lời hỏi thăm");
        c("planner_enabled", true, "BOOL", "SWITCH", "AI Planner", "Trang Kế hoạch của tôi: lập kế hoạch học theo tuần, tự dời lịch, nhắc việc 19:00, nhìn lại tuần Chủ nhật");
        c("planner_weekly_email", true, "BOOL", "SWITCH", "Email kế hoạch thứ Hai", "7:00 thứ Hai gửi email việc tuần mới, mỗi việc có nút \"Đã xong\" bấm từ email");
        c("planner_auto_template", true, "BOOL", "SWITCH", "AI tự đề xuất mẫu kế hoạch", "Thứ Hai AI soạn mẫu kế hoạch từ các kế hoạch thành viên đã hoàn thành (chưa đăng, chờ duyệt)");
        c("ai_planner", true, "BOOL", "SWITCH", "AI lập kế hoạch", "AI xếp kế hoạch, viết nhìn lại tuần, chia việc nhóm (tắt thì lập theo quy tắc)");
        c("ai_buddy", true, "BOOL", "SWITCH", "AI soạn lời chào bạn học", "Nút \"AI soạn lời chào\" khi gợi ý bạn học (tắt thì dùng câu mẫu)");
        c("ai_care_message", true, "BOOL", "SWITCH", "AI soạn lời hỏi thăm", "Gợi ý tin nhắn hỏi thăm thành viên vắng lâu cho Leader (tắt thì dùng câu mẫu)");
        c("weekly_newsletter", true, "BOOL", "SWITCH", "Bản tin email hằng tuần", "8:00 sáng thứ Hai gửi thành viên email tóm tắt dự án, sự kiện và bài nổi bật trong tuần (cần RESEND_API_KEY; thành viên tắt được trong Cài đặt thông báo)");
        c("event_reminder_email", true, "BOOL", "SWITCH", "Email nhắc sự kiện kèm vé", "1 ngày trước sự kiện gửi người đăng ký email có giờ, địa điểm, mã vé QR và nút thêm vào Google Calendar");
        c("chat_bot_mentions", true, "BOOL", "SWITCH", "Gọi trợ lý AI bằng @tro-ly trong chat", "Thành viên gõ @tro-ly kèm câu hỏi ở các kênh chat để trợ lý trả lời công khai");

        // ---- AI ----
        c("llm_model", "gemini-3.8-flash", "STRING", "AI", "Mô hình chính", "Tên mô hình dùng để soạn câu trả lời và đọc dữ liệu");
        c("llm_fallback_model", "gemini-3.5-flash-lite", "STRING", "AI", "Mô hình dự phòng", "Dùng khi mô hình chính lỗi, quá tải hoặc sai tên");
        c("ai_style", "Thân thiện, chuẩn mực sinh viên Việt Nam", "STRING", "AI", "Phong cách phản hồi", "Cách xưng hô và mức độ trang trọng của câu trả lời",
                null, null, List.of("Thân thiện, chuẩn mực sinh viên Việt Nam", "Ngắn gọn, tập trung kỹ thuật", "Trang trọng, lịch sự"));
        c("ai_daily_limit", 30, "INT", "AI", "Giới hạn lượt gọi / thành viên / ngày", "Admin không bị giới hạn", 1, 1000);
        c("ai_max_words", 150, "INT", "AI", "Số từ tối đa mỗi câu trả lời", "Hướng dẫn độ dài cho AI", 50, 400);
        c("ai_extra_instructions", "", "STRING", "AI", "Hướng dẫn bổ sung", "Yêu cầu riêng gửi kèm cho AI (không thay được quy tắc chống bịa)");

        // ---- Bảo mật ----
        c("password_min_length", 8, "INT", "SECURITY", "Độ dài mật khẩu tối thiểu", "Áp dụng khi đặt hoặc đổi mật khẩu (luôn cần cả chữ và số)", 8, 64);
        c("escalate_remind_days", 2, "INT", "SECURITY", "Nhắc Leader khi bài/báo cáo chờ quá (ngày)", "Bài chờ duyệt hoặc báo cáo vi phạm chưa xử lý quá số ngày này thì nhắc Leader phụ trách", 1, 14);
        c("escalate_admin_days", 4, "INT", "SECURITY", "Chuyển lên Admin khi chờ quá (ngày)", "Quá số ngày này mà Leader chưa xử lý thì chuyển lên Admin", 1, 30);
        c("db_limit_mb", 500, "INT", "SECURITY", "Dung lượng database tối đa (MB)", "Gói Neon miễn phí khoảng 500MB; quá 80% sẽ cảnh báo vào chuông Admin", 100, 100000);
        c("community_banned_words", "", "STRING", "SECURITY", "Từ khóa cấm thêm", "Các từ/cụm từ cấm trong bài, bình luận, chat (cách nhau dấu phẩy). Bổ sung cho danh sách có sẵn");
        c("ai_translate_daily_limit", 3000, "INT", "SECURITY", "Giới hạn câu AI dịch mỗi ngày", "Giới hạn số câu mới AI dịch mỗi ngày để kiểm soát chi phí", 0, 100000);
        c("community_review_new_days", 7, "INT", "SECURITY", "Tài khoản mới cần duyệt bài (ngày)", "Bài cộng đồng của tài khoản tạo chưa đủ số ngày này sẽ chờ Leader duyệt", 0, 90);
        c("doc_max_mb", 5, "INT", "SECURITY", "Dung lượng tối đa mỗi tài liệu (MB)", "Thư viện tài liệu lưu trong database, nên để nhỏ", 1, 6);
        c("doc_quota_mb", 300, "INT", "SECURITY", "Tổng dung lượng thư viện (MB)", "Neon bản miễn phí có khoảng 500MB cho cả database", 50, 5000);
        c("community_report_threshold", 3, "INT", "SECURITY", "Số báo cáo để tự ẩn nội dung", "Bài, bình luận, tin chat bị đủ số người báo cáo sẽ tạm ẩn chờ Leader xem", 1, 20);
        c("session_ttl_hours", 72, "INT", "SECURITY", "Thời hạn phiên đăng nhập (giờ)", "Hết thời hạn phải đăng nhập lại", 1, 720);
        c("login_max_failed_attempts", 5, "INT", "SECURITY", "Số lần nhập sai trước khi tạm khóa", "Nhập sai mật khẩu liên tiếp bấy nhiêu lần thì tạm khóa tài khoản", 3, 20);
        c("public_cache_seconds", 30, "INT", "SECURITY", "Đệm dữ liệu trang công khai (giây)", "Trang chủ, dự án, thành viên, sự kiện tải nhanh hơn; dữ liệu mới vẫn hiện ngay sau khi sửa. 0 = tắt", 0, 600);
        c("approval_two_step", true, "BOOL", "SWITCH", "Duyệt 2 bước (Leader rồi Admin)", "Bài báo, hồ sơ công khai do thành viên gửi: Leader duyệt trước, Admin duyệt cuối. Tắt thì Leader duyệt là đăng luôn");
        c("jobs_review", true, "BOOL", "SWITCH", "Duyệt tin việc làm của thành viên", "Tin tuyển dụng do thành viên đăng phải chờ Admin/Leader duyệt");
        c("survey_auto_send", true, "BOOL", "SWITCH", "Tự gửi khảo sát sau sự kiện", "Sáng hôm sau sự kiện, người đã đăng ký nhận phiếu đánh giá trong chuông");
        c("backup_offsite", true, "BOOL", "SWITCH", "Gửi bản sao lưu ra ngoài mỗi tuần", "Đêm Chủ nhật (sau bản sao lưu 2 giờ sáng) gửi bản sao lưu nén qua Telegram của Admin đã kết nối và email Admin");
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
