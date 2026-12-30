package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.Permissions;

import java.util.*;

/**
 * Dùng chung cho Cộng đồng, Chat tổng và Không gian Leader (v3):
 *  - kênh chat mặc định, trạng thái online, thông tin tác giả;
 *  - PHẠM VI của Leader: Leader chỉ xử lý nội dung của thành viên trong nhóm mình phụ trách
 *    và của thành viên chưa thuộc nhóm nào; Admin thấy tất cả.
 */
public final class CommunityService {
    public static final Map<String, String> TAGS = new LinkedHashMap<>();
    static {
        TAGS.put("KINH_NGHIEM", "Kinh nghiệm");
        TAGS.put("HOI_DAP", "Hỏi đáp");
        TAGS.put("TIM_DONG_DOI", "Tìm đồng đội");
        TAGS.put("CO_HOI", "Cơ hội");
    }

    /** SQL trả ảnh đại diện: ưu tiên ảnh hồ sơ công khai, sau đó ảnh tài khoản. */
    public static final String AVATAR_SQL = "COALESCE((SELECT m.avatar_url FROM members m WHERE m.user_id = u.id ORDER BY m.id LIMIT 1), u.avatar_url)";

    private CommunityService() {}

    public static void ensureChannels() {
        Database.update("INSERT INTO chat_channels(slug, name, description, staff_only_post, is_bot, sort_order) VALUES " +
                "('chung','chung','Trò chuyện chung của cả cộng đồng',FALSE,FALSE,1)," +
                "('hoi-dap-hoc-tap','hoi-dap-hoc-tap','Hỏi đáp kiến thức, tài liệu học tập',FALSE,FALSE,2)," +
                "('tim-dong-doi','tim-dong-doi','Ghép đội làm dự án, cuộc thi',FALSE,FALSE,3)," +
                "('du-an','du-an','Trao đổi về các dự án đang chạy',FALSE,FALSE,4)," +
                "('thong-bao','thong-bao','Thông báo chính thức từ Admin và Leader',TRUE,FALSE,5)," +
                "('tro-ly-ai','tro-ly-ai','Hỏi trợ lý AI về cộng đồng (chỉ bạn và trợ lý thấy câu trả lời ở kênh này)',FALSE,TRUE,6) " +
                "ON CONFLICT (slug) DO NOTHING");
        // Kênh nội bộ ban điều phối: chỉ Admin và Leader thấy
        Database.update("INSERT INTO chat_channels(slug, name, description, kind, sort_order) VALUES ('ban-dieu-phoi','ban-dieu-phoi','Kênh nội bộ của Admin và Leader (thành viên không thấy)','STAFF',0) ON CONFLICT (slug) DO NOTHING");
        ensureGroupChannels();
    }

    /** Mỗi nhóm có một kênh chat riêng (slug nhom-{id}); tạo bù cho nhóm còn thiếu. */
    public static void ensureGroupChannels() {
        for (var g : Database.query("SELECT g.id, g.name FROM crew_groups g WHERE NOT EXISTS (SELECT 1 FROM chat_channels c WHERE c.group_id = g.id)")) {
            ensureGroupChannel(((Number) g.get("id")).longValue(), (String) g.get("name"));
        }
    }

    public static void ensureGroupChannel(long groupId, String name) {
        Database.update("INSERT INTO chat_channels(slug, name, description, kind, group_id, sort_order) VALUES (?,?,?, 'GROUP', ?, 50) " +
                "ON CONFLICT (slug) DO UPDATE SET name = EXCLUDED.name, description = EXCLUDED.description",
                "nhom-" + groupId, name, "Kênh riêng của " + name + " (chỉ thành viên nhóm)", groupId);
    }

    /** Người dùng có vào được kênh không (kênh chung / kênh nhóm / tin nhắn riêng). */
    public static boolean canAccess(AuthUser u, Map<String, Object> ch) {
        String kind = String.valueOf(ch.get("kind"));
        long cid = ((Number) ch.get("id")).longValue();
        if ("GROUP".equals(kind)) {
            if (u.isAdmin()) return true;
            return Database.count("SELECT COUNT(*) FROM crew_groups g WHERE g.id = ? AND (g.leader_id = ? OR EXISTS (SELECT 1 FROM group_members gm WHERE gm.group_id = g.id AND gm.user_id = ?))",
                    ch.get("groupId"), u.id(), u.id()) > 0;
        }
        if ("DM".equals(kind) || "STUDY".equals(kind)) return Database.count("SELECT COUNT(*) FROM chat_channel_members WHERE channel_id = ? AND user_id = ?", cid, u.id()) > 0;
        if ("STAFF".equals(kind)) return u.isStaff();
        return true;
    }

    /** Thành viên của kênh nhóm / tin nhắn riêng (để gửi thông báo); kênh chung trả rỗng. */
    public static List<Long> channelMembers(Map<String, Object> ch) {
        String kind = String.valueOf(ch.get("kind"));
        List<Map<String, Object>> rows;
        if ("GROUP".equals(kind)) rows = Database.query("SELECT user_id FROM group_members WHERE group_id = ?", ch.get("groupId"));
        else if ("DM".equals(kind) || "STUDY".equals(kind)) rows = Database.query("SELECT user_id FROM chat_channel_members WHERE channel_id = ?", ch.get("id"));
        else if ("STAFF".equals(kind)) rows = Database.query("SELECT id AS user_id FROM users WHERE role IN ('ADMIN','LEADER') AND status = 'ACTIVE'");
        else return List.of();
        List<Long> out = new ArrayList<>();
        for (var r : rows) out.add(((Number) r.get("userId")).longValue());
        return out;
    }

    /** Huy hiệu tính trực tiếp từ hoạt động (không cần lưu). */
    public static List<Map<String, String>> badges(long userId) {
        Map<String, Object> s = Database.queryOne("SELECT " +
                "(SELECT COUNT(*) FROM community_posts WHERE author_id = ? AND status = 'PUBLISHED') AS posts, " +
                "(SELECT COUNT(*) FROM community_reactions r JOIN community_posts p ON p.id = r.post_id WHERE p.author_id = ? AND r.user_id <> ?) AS likes, " +
                "(SELECT COUNT(*) FROM community_posts p JOIN community_comments c ON c.id = p.solved_comment_id WHERE c.author_id = ?) AS solved, " +
                "(SELECT COUNT(*) FROM community_comments WHERE author_id = ? AND NOT hidden) AS comments, " +
                "(SELECT COUNT(*) FROM attendance_records WHERE user_id = ?) AS attend, " +
                "(SELECT COUNT(*) FROM documents WHERE uploaded_by = ? AND status = 'PUBLISHED') AS docs",
                userId, userId, userId, userId, userId, userId, userId);
        List<Map<String, String>> out = new ArrayList<>();
        long posts = n(s.get("posts")), likes = n(s.get("likes")), solved = n(s.get("solved")), comments = n(s.get("comments")), attend = n(s.get("attend")), docs = n(s.get("docs"));
        if (posts >= 1) out.add(b("first_post", "Bài đầu tiên", "Đã đăng bài đầu tiên lên bảng tin"));
        if (posts >= 10) out.add(b("sharer", "Người chia sẻ", "Đăng từ 10 bài trở lên"));
        if (likes >= 20) out.add(b("loved", "Được yêu thích", "Nhận từ 20 lượt Hữu ích"));
        if (solved >= 3) out.add(b("solver", "Giải đáp nhiệt tình", "Có từ 3 câu trả lời được chọn là lời giải hay nhất"));
        if (comments >= 30) out.add(b("talker", "Sôi nổi", "Viết từ 30 bình luận"));
        if (attend >= 5) out.add(b("regular", "Chăm sinh hoạt", "Điểm danh từ 5 buổi sinh hoạt"));
        if (docs >= 3) out.add(b("librarian", "Thủ thư", "Chia sẻ từ 3 tài liệu"));
        Map<String, Object> top = Database.queryOne("SELECT p.author_id FROM community_reactions r JOIN community_posts p ON p.id = r.post_id " +
                "WHERE r.created_at >= date_trunc('month', NOW()) AND r.user_id <> p.author_id GROUP BY p.author_id ORDER BY COUNT(*) DESC LIMIT 1");
        if (top != null && n(top.get("authorId")) == userId) out.add(b("star_month", "Thành viên tích cực tháng", "Đứng đầu bảng xếp hạng tháng này"));
        return out;
    }

    static long n(Object o) { return o == null ? 0 : ((Number) o).longValue(); }

    static Map<String, String> b(String code, String label, String desc) { return Map.of("code", code, "label", label, "description", desc); }

    /** Ghi nhận người dùng đang hoạt động (dùng cho "đang online"), tối đa 1 lần / 30 giây. */
    public static void touch(AuthUser u) {
        Database.update("UPDATE users SET last_seen_at = NOW() WHERE id = ? AND (last_seen_at IS NULL OR last_seen_at < NOW() - INTERVAL '30 seconds')", u.id());
    }

    public static String roleLabel(Object role) {
        if ("ADMIN".equals(role)) return "Admin";
        if ("LEADER".equals(role)) return "Leader";
        return "";
    }

    public static String tag(String raw) {
        String t = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!TAGS.containsKey(t)) throw ApiException.badRequest("Chủ đề bài viết không hợp lệ");
        return t;
    }

    /** Leader được xử lý nội dung của tác giả này không? */
    public static boolean inScope(AuthUser mod, long authorId) {
        if (mod.isAdmin()) return true;
        if (!Permissions.allowed(mod, "COMMUNITY_MODERATE")) return false;
        if (mod.id() == authorId) return true;
        return Database.count("SELECT COUNT(*) FROM users a WHERE a.id = ? AND a.role = 'MEMBER' AND (" +
                "NOT EXISTS (SELECT 1 FROM group_members gm WHERE gm.user_id = a.id) OR " +
                "EXISTS (SELECT 1 FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = a.id AND g.leader_id = ?))",
                authorId, mod.id()) > 0;
    }

    /** Điều kiện SQL lọc tác giả (bí danh cột a.id) theo phạm vi của người xử lý. Trả "" với Admin. */
    public static String scopeSql(AuthUser mod, String authorCol, List<Object> args) {
        if (mod.isAdmin()) return "";
        args.add(mod.id());
        args.add(mod.id());
        return " AND (" + authorCol + " = ? OR EXISTS (SELECT 1 FROM users a WHERE a.id = " + authorCol + " AND a.role = 'MEMBER' AND (" +
                "NOT EXISTS (SELECT 1 FROM group_members gm WHERE gm.user_id = a.id) OR " +
                "EXISTS (SELECT 1 FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = a.id AND g.leader_id = ?))))";
    }

    /** Nhóm mà người dùng được quản lý: Admin = mọi nhóm, Leader = nhóm mình phụ trách. */
    public static void requireGroup(AuthUser u, long groupId) {
        Map<String, Object> g = Database.queryOne("SELECT leader_id FROM crew_groups WHERE id = ?", groupId);
        if (g == null) throw ApiException.notFound("nhóm");
        if (u.isAdmin()) return;
        Object lid = g.get("leaderId");
        if (lid == null || ((Number) lid).longValue() != u.id()) throw ApiException.forbidden();
    }

    /** Người dùng mới (dưới N ngày) đăng bài thì cần Leader duyệt. */
    public static boolean needsReview(AuthUser u) {
        if (u.isStaff()) return false;
        if (SettingsService.flag("community_review_all", false)) return true;
        int days = SettingsService.integer("community_review_new_days", 7);
        return Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND created_at > NOW() - make_interval(days => ?)", u.id(), days) > 0;
    }

    public static int reportThreshold() {
        return Math.max(1, SettingsService.integer("community_report_threshold", 3));
    }

    /** Thành viên đang bị Leader/Admin tạm khóa đăng bài, bình luận, chat. */
    public static void requireCanPost(AuthUser u) {
        if (u == null || u.isStaff()) return;
        Map<String, Object> r = Database.queryOne("SELECT muted_until, mute_reason FROM users WHERE id = ? AND muted_until > NOW()", u.id());
        if (r != null) {
            String until = java.time.Instant.parse(String.valueOf(r.get("mutedUntil"))).atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"));
            throw new ApiException(403, "Bạn đang bị tạm khóa đăng bài và chat đến " + until + (r.get("muteReason") != null ? " (lý do: " + r.get("muteReason") + ")" : ""));
        }
    }

    public static void requireActive(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        if (!SettingsService.flag("community_enabled", true) && !u.isStaff())
            throw new ApiException(503, "Khu cộng đồng đang tạm đóng để bảo trì");
    }
}
