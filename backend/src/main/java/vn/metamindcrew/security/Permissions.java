package vn.metamindcrew.security;

import java.util.*;

/**
 * Vai trò và nhóm quyền (theo mô hình constants/roles.js của dự án HHT Tuyển sinh).
 *  - ADMIN   Quản trị hệ thống: TOÀN QUYỀN (có mặt trong mọi nhóm quyền).
 *  - LEADER  Leader điều phối: xem tổng quan, duyệt nội dung, sự kiện, thí sinh tiềm năng, nhập liệu, đề xuất bổ nhiệm.
 *  - MEMBER  Thành viên: chỉ dùng trang công khai và chức năng của chính mình.
 * Route chỉ khai báo NHÓM QUYỀN; thêm/bớt vai trò cho một chức năng chỉ cần sửa ở đây.
 * /api/auth/me trả danh sách quyền -> giao diện tự ẩn/hiện chức năng theo máy chủ.
 */
public final class Permissions {
    public static final List<String> ROLES = List.of("ADMIN", "LEADER", "MEMBER");

    public static final Map<String, String> ROLE_LABEL = Map.of(
            "ADMIN", "Quản trị hệ thống", "LEADER", "Leader điều phối", "MEMBER", "Thành viên");

    public static final Map<String, List<String>> GROUPS = new LinkedHashMap<>();
    static {
        g("ANALYTICS", "ADMIN", "LEADER");            // Tổng quan, lượt truy cập
        g("LEADER_REPORT", "ADMIN", "LEADER");        // Báo cáo lãnh đạo (xem, in)
        g("REPORT_MANAGE", "ADMIN");                  // Xuất/đổi trạng thái báo cáo
        g("MESSAGE_MANAGE", "ADMIN");                 // Tin nhắn gửi Admin
        g("APPOINTMENT_MANAGE", "ADMIN");             // Lịch hẹn của Admin
        g("STAFF_VIEW", "ADMIN", "LEADER");           // Xem danh sách thành viên / Leader
        g("STAFF_MANAGEMENT", "ADMIN");               // Thêm, sửa, khóa, xóa, cấp mật khẩu, xuất Excel
        g("LEADER_MANAGEMENT", "ADMIN");              // Phân quyền, hạ quyền, xuất mật khẩu mới cho Leader
        g("NOMINATION_PROPOSE", "ADMIN", "LEADER");   // Leader xin bổ nhiệm Leader khác
        g("NOMINATION_APPROVE", "ADMIN");             // Duyệt bổ nhiệm
        g("ARTICLE_REVIEW", "ADMIN", "LEADER");       // Duyệt bài báo
        g("ARTICLE_DELETE", "ADMIN");
        g("EVENT_MANAGE", "ADMIN", "LEADER");         // Quản lý sự kiện
        g("PROSPECT_MANAGE", "ADMIN", "LEADER");      // Thí sinh tiềm năng
        g("CONTENT_MANAGE", "ADMIN");                 // Hồ sơ công khai, dự án
        g("PROFILE_REVIEW", "ADMIN", "LEADER");       // Duyệt hồ sơ công khai thành viên tự sửa
        g("DATA_CHECK", "ADMIN", "LEADER");           // Kiểm tra dữ liệu
        g("IMPORT_DATA", "ADMIN", "LEADER");          // Nhập dữ liệu nhanh bằng AI
        g("AI_CHECK", "ADMIN", "LEADER");             // Kiểm tra trợ lý AI (xem, chạy)
        g("AI_CONFIG", "ADMIN");                      // Quản lý AI: khóa API, mô hình, giọng văn
        g("CONFIG", "ADMIN");                         // Điều khiển hệ thống, tham số bảo mật
        g("SITE_BANNER", "ADMIN", "LEADER");          // Thông báo trên đầu mọi trang
        g("BACKUP", "ADMIN");                         // Sao lưu, khôi phục
        g("REVISION_RESTORE", "ADMIN");               // Khôi phục bản cũ từ lịch sử thay đổi
        g("AUDIT_VIEW", "ADMIN", "LEADER");           // Nhật ký (phạm vi do máy chủ quyết định)
        g("COMMUNITY_MODERATE", "ADMIN", "LEADER");   // Duyệt/ẩn bài cộng đồng, xử lý báo cáo vi phạm, ẩn tin chat
        g("GROUP_MANAGE", "ADMIN");                   // Lập nhóm, giao Leader phụ trách (Leader quản lý thành viên, việc trong nhóm của mình)

        for (var e : GROUPS.entrySet()) {
            if (!e.getValue().contains("ADMIN")) throw new IllegalStateException("ADMIN phải có mọi nhóm quyền: " + e.getKey());
        }
    }

    private Permissions() {}

    private static void g(String group, String... roles) {
        GROUPS.put(group, List.of(roles));
    }

    public static boolean has(String role, String group) {
        List<String> r = GROUPS.get(group);
        if (r == null) throw new IllegalArgumentException("Nhóm quyền không tồn tại: " + group);
        return r.contains(role);
    }

    /** Danh sách nhóm quyền của một vai trò (trả cho giao diện quản trị). */
    public static List<String> of(String role) {
        List<String> out = new ArrayList<>();
        for (var e : GROUPS.entrySet()) if (e.getValue().contains(role)) out.add(e.getKey());
        return out;
    }
}
