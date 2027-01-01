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
        g("PROJECT_REVIEW", "ADMIN", "LEADER");       // Duyệt dự án thành viên tự đăng / tự sửa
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
        g("GROUP_MANAGE", "ADMIN");
        g("FINANCE", "ADMIN", "LEADER");              // Ngân sách thu chi (Leader chỉ sửa/xóa khoản mình ghi)
        g("ASSET_MANAGE", "ADMIN", "LEADER");         // Tài sản, duyệt mượn đồ
        g("STAFF_BOARD", "ADMIN", "LEADER");          // Bảng tin nội bộ ban điều phối, biên bản họp
        g("JOB_MANAGE", "ADMIN", "LEADER");           // Duyệt tin việc làm, thực tập
        g("REWARD_MANAGE", "ADMIN", "LEADER");
        g("PATH_MANAGE", "ADMIN", "LEADER");          // Lộ trình học
        g("PLANNER_LEAD", "ADMIN", "LEADER");         // AI Planner: chia việc nhóm, theo dõi kế hoạch
        g("CHANGELOG_MANAGE", "ADMIN");               // Có gì mới        // Quà, duyệt đổi quà, cộng/trừ điểm                   // Lập nhóm, giao Leader phụ trách (Leader quản lý thành viên, việc trong nhóm của mình)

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

    /** Tên dễ hiểu của từng nhóm quyền (màn Phân quyền Leader chi tiết). */
    public static final Map<String, String> LABEL = new LinkedHashMap<>();
    static {
        LABEL.put("ANALYTICS", "Xem tổng quan, lượt truy cập");
        LABEL.put("LEADER_REPORT", "Xem, in báo cáo lãnh đạo");
        LABEL.put("STAFF_VIEW", "Xem danh sách thành viên, Leader");
        LABEL.put("NOMINATION_PROPOSE", "Đề xuất bổ nhiệm Leader");
        LABEL.put("ARTICLE_REVIEW", "Duyệt bài báo");
        LABEL.put("EVENT_MANAGE", "Quản lý sự kiện, biểu mẫu, chứng nhận");
        LABEL.put("PROSPECT_MANAGE", "Thí sinh tiềm năng");
        LABEL.put("PROFILE_REVIEW", "Duyệt hồ sơ công khai");
        LABEL.put("DATA_CHECK", "Kiểm tra dữ liệu");
        LABEL.put("IMPORT_DATA", "Nhập dữ liệu nhanh bằng AI");
        LABEL.put("AI_CHECK", "Kiểm tra trợ lý AI");
        LABEL.put("SITE_BANNER", "Thông báo đầu trang");
        LABEL.put("FINANCE", "Ngân sách thu chi");
        LABEL.put("ASSET_MANAGE", "Tài sản, duyệt mượn đồ");
        LABEL.put("STAFF_BOARD", "Bảng tin nội bộ, biên bản họp");
        LABEL.put("JOB_MANAGE", "Duyệt tin việc làm, thực tập");
        LABEL.put("REWARD_MANAGE", "Điểm thưởng và đổi quà");
        LABEL.put("PATH_MANAGE", "Lộ trình học");
        LABEL.put("PLANNER_LEAD", "AI Planner cho nhóm");
        LABEL.put("CHANGELOG_MANAGE", "Đăng tin Có gì mới");
        LABEL.put("PROJECT_REVIEW", "Duyệt dự án thành viên đăng");
        LABEL.put("AUDIT_VIEW", "Xem nhật ký");
        LABEL.put("COMMUNITY_MODERATE", "Duyệt bài cộng đồng, xử lý báo cáo, quản lý nhóm của mình");
    }

    private static final java.util.concurrent.ConcurrentHashMap<Long, Object[]> DENY = new java.util.concurrent.ConcurrentHashMap<>();

    /** Nhóm quyền Admin đã tắt riêng cho Leader này (lưu cột users.perm_denied, đệm 30 giây). */
    public static Set<String> denied(AuthUser u) {
        if (u == null || !"LEADER".equals(u.role())) return Set.of();
        Object[] c = DENY.get(u.id());
        long now = System.currentTimeMillis();
        if (c != null && (Long) c[1] > now) {
            @SuppressWarnings("unchecked") Set<String> s = (Set<String>) c[0];
            return s;
        }
        Set<String> s = new HashSet<>();
        try {
            Map<String, Object> r = vn.metamindcrew.db.Database.queryOne("SELECT perm_denied FROM users WHERE id = ?", u.id());
            String v = r == null ? null : (String) r.get("permDenied");
            if (v != null) for (String x : v.split(",")) if (!x.isBlank()) s.add(x.trim());
        } catch (Exception ignored) {}
        DENY.put(u.id(), new Object[]{s, now + 30_000});
        return s;
    }

    public static void invalidate(long userId) { DENY.remove(userId); }

    /** Quyền theo vai trò, trừ các nhóm Admin tắt riêng cho Leader. */
    public static boolean allowed(AuthUser u, String group) {
        return u != null && has(u.role(), group) && !denied(u).contains(group);
    }

    public static List<String> ofUser(AuthUser u) {
        List<String> out = of(u.role());
        out.removeAll(denied(u));
        return out;
    }

    /** Danh sách nhóm quyền của một vai trò (trả cho giao diện quản trị). */
    public static List<String> of(String role) {
        List<String> out = new ArrayList<>();
        for (var e : GROUPS.entrySet()) if (e.getValue().contains(role)) out.add(e.getKey());
        return out;
    }
}
