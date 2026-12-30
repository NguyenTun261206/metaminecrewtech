package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;

import java.util.List;
import java.util.Map;

/** Lịch sử duyệt nhiều bước: ai duyệt bước nào, lúc nào, ghi chú gì. */
public final class ApprovalHistory {
    private ApprovalHistory() {}

    public static void add(String type, long id, String step, String action, String note, Long by) {
        try {
            Database.update("INSERT INTO approval_history(target_type, target_id, step, action, note, by_user) VALUES (?,?,?,?,?,?)",
                    type, id, step, action, note == null || note.isBlank() ? null : (note.length() > 1000 ? note.substring(0, 1000) : note), by);
        } catch (Exception ignored) { }
    }

    public static List<Map<String, Object>> of(String type, long id) {
        return Database.query("SELECT h.step, h.action, h.note, h.created_at, u.full_name AS by_name FROM approval_history h LEFT JOIN users u ON u.id = h.by_user " +
                "WHERE h.target_type = ? AND h.target_id = ? ORDER BY h.created_at, h.id", type, id);
    }
}
