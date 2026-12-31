package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;

import java.util.*;

/**
 * Điểm thưởng: tự tính từ hoạt động thật (không cần ghi sổ từng lần), cộng/trừ tay của Admin, trừ điểm đã đổi quà.
 * Đổi quy tắc ở đây là áp cho mọi người ngay.
 */
public final class PointsService {
    private PointsService() {}

    /** {mã, nhãn, điểm mỗi lần, câu SQL đếm số lần cho user_id = ?} */
    public static final List<Map<String, Object>> RULES = new ArrayList<>();
    static final List<String> SQL = new ArrayList<>();

    static void rule(String key, String label, int pts, String sql) {
        RULES.add(Map.of("key", key, "label", label, "points", pts));
        SQL.add(sql);
    }

    static {
        rule("post", "Bài chia sẻ được đăng", 5, "SELECT COUNT(*) FROM community_posts WHERE author_id = ? AND status = 'PUBLISHED'");
        rule("solved", "Câu trả lời được chọn là lời giải", 10, "SELECT COUNT(*) FROM community_posts p JOIN community_comments c ON c.id = p.solved_comment_id WHERE c.author_id = ? AND p.author_id <> c.author_id");
        rule("comment", "Bình luận (tối đa 50 lần/tháng tính điểm)", 1, "SELECT COALESCE(SUM(LEAST(n, 50)), 0) FROM (SELECT COUNT(*) AS n FROM community_comments WHERE author_id = ? AND NOT hidden GROUP BY date_trunc('month', created_at)) x");
        rule("liked", "Lượt Hữu ích nhận được", 1, "SELECT COUNT(*) FROM community_reactions r JOIN community_posts p ON p.id = r.post_id WHERE p.author_id = ? AND r.user_id <> p.author_id");
        rule("event", "Có mặt tại sự kiện (quét vé)", 10, "SELECT COUNT(*) FROM event_registrations WHERE user_id = ? AND checked_in_at IS NOT NULL");
        rule("attend", "Điểm danh sinh hoạt nhóm", 5, "SELECT COUNT(*) FROM attendance_records WHERE user_id = ?");
        rule("task", "Việc được giao đã xong", 5, "SELECT COUNT(*) FROM group_tasks WHERE assignee_id = ? AND status = 'DONE'");
        rule("course", "Khóa học hoàn thành", 20, "SELECT COUNT(*) FROM certificates WHERE user_id = ? AND course_id IS NOT NULL AND NOT revoked");
        rule("article", "Bài báo bạn gửi được đăng", 15, "SELECT COUNT(*) FROM articles WHERE submitted_by = ? AND status = 'APPROVED'");
        rule("idea", "Ý tưởng được chọn làm dự án", 30, "SELECT COUNT(*) FROM ideas WHERE author_id = ? AND status IN ('CONVERTED','DONE')");
        rule("mentor", "Buổi mentor 1-1 đã hỗ trợ", 10, "SELECT COUNT(*) FROM mentor_bookings WHERE mentor_id = ? AND status = 'DONE'");
        rule("doc", "Tài liệu chia sẻ được duyệt", 5, "SELECT COUNT(*) FROM documents WHERE uploaded_by = ? AND status = 'PUBLISHED'");
        rule("challenge", "Điểm thử thách (mỗi 10 điểm chấm = 1 điểm thưởng)", 1, "SELECT COALESCE(SUM(score) / 10, 0) FROM challenge_submissions WHERE user_id = ? AND score IS NOT NULL");
    }

    public static Map<String, Object> summary(long uid) {
        long earned = 0;
        List<Map<String, Object>> parts = new ArrayList<>();
        for (int i = 0; i < RULES.size(); i++) {
            long n;
            try { n = Database.count(SQL.get(i), uid); } catch (Exception e) { n = 0; }
            int pts = (Integer) RULES.get(i).get("points");
            if (n > 0) parts.add(Map.of("label", RULES.get(i).get("label"), "count", n, "points", n * pts));
            earned += n * pts;
        }
        long adj = Database.count("SELECT COALESCE(SUM(points), 0) FROM point_adjustments WHERE user_id = ?", uid);
        long spent = Database.count("SELECT COALESCE(SUM(cost), 0) FROM reward_redemptions WHERE user_id = ? AND status IN ('REQUESTED','APPROVED','DELIVERED')", uid);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("earned", earned);
        out.put("adjusted", adj);
        out.put("spent", spent);
        out.put("total", earned + adj);
        out.put("balance", earned + adj - spent);
        out.put("parts", parts);
        return out;
    }

    /** Cùng quy tắc như summary() nhưng tính cho mọi người trong 1 câu SQL (bảng xếp hạng). */
    static final String TOTALS =
            "SELECT uid, SUM(p)::bigint AS total FROM (" +
            "SELECT author_id AS uid, COUNT(*) * 5 AS p FROM community_posts WHERE status = 'PUBLISHED' GROUP BY 1 UNION ALL " +
            "SELECT c.author_id, COUNT(*) * 10 FROM community_posts p JOIN community_comments c ON c.id = p.solved_comment_id WHERE p.author_id <> c.author_id GROUP BY 1 UNION ALL " +
            "SELECT author_id, SUM(LEAST(n, 50)) FROM (SELECT author_id, COUNT(*) AS n FROM community_comments WHERE NOT hidden GROUP BY author_id, date_trunc('month', created_at)) x GROUP BY 1 UNION ALL " +
            "SELECT p.author_id, COUNT(*) FROM community_reactions r JOIN community_posts p ON p.id = r.post_id WHERE r.user_id <> p.author_id GROUP BY 1 UNION ALL " +
            "SELECT user_id, COUNT(*) * 10 FROM event_registrations WHERE checked_in_at IS NOT NULL AND user_id IS NOT NULL GROUP BY 1 UNION ALL " +
            "SELECT user_id, COUNT(*) * 5 FROM attendance_records GROUP BY 1 UNION ALL " +
            "SELECT assignee_id, COUNT(*) * 5 FROM group_tasks WHERE status = 'DONE' AND assignee_id IS NOT NULL GROUP BY 1 UNION ALL " +
            "SELECT user_id, COUNT(*) * 20 FROM certificates WHERE course_id IS NOT NULL AND NOT revoked GROUP BY 1 UNION ALL " +
            "SELECT submitted_by, COUNT(*) * 15 FROM articles WHERE status = 'APPROVED' AND submitted_by IS NOT NULL GROUP BY 1 UNION ALL " +
            "SELECT author_id, COUNT(*) * 30 FROM ideas WHERE status IN ('CONVERTED','DONE') AND author_id IS NOT NULL GROUP BY 1 UNION ALL " +
            "SELECT mentor_id, COUNT(*) * 10 FROM mentor_bookings WHERE status = 'DONE' GROUP BY 1 UNION ALL " +
            "SELECT uploaded_by, COUNT(*) * 5 FROM documents WHERE status = 'PUBLISHED' AND uploaded_by IS NOT NULL GROUP BY 1 UNION ALL " +
            "SELECT user_id, SUM(score) / 10 FROM challenge_submissions WHERE score IS NOT NULL GROUP BY 1 UNION ALL " +
            "SELECT user_id, SUM(points) FROM point_adjustments GROUP BY 1) t GROUP BY uid";

    /** Bảng xếp hạng theo tổng điểm tích lũy (không trừ điểm đã đổi quà). */
    public static List<Map<String, Object>> top(int n) {
        return Database.query("SELECT u.id, u.username, u.full_name, t.total FROM (" + TOTALS + ") t JOIN users u ON u.id = t.uid " +
                "WHERE u.status = 'ACTIVE' AND u.role <> 'ADMIN' AND t.total > 0 ORDER BY t.total DESC, u.id LIMIT " + Math.max(1, Math.min(200, n)));
    }

    public static Map<String, Object> rank(long uid) {
        Map<String, Object> r = Database.queryOne("WITH t AS (SELECT t.uid, t.total FROM (" + TOTALS + ") t JOIN users u ON u.id = t.uid WHERE u.status = 'ACTIVE' AND u.role <> 'ADMIN' AND t.total > 0) " +
                "SELECT (SELECT COUNT(*) FROM t) AS of, (SELECT COUNT(*) + 1 FROM t WHERE total > COALESCE((SELECT total FROM t WHERE uid = ?), 0)) AS rank, EXISTS (SELECT 1 FROM t WHERE uid = ?) AS ranked", uid, uid);
        return Map.of("rank", Boolean.TRUE.equals(r.get("ranked")) ? r.get("rank") : 0, "of", r.get("of"));
    }
}
