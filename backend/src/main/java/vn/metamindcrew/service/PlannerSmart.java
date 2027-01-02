package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.security.AuthUser;

import java.util.*;

/**
 * v17 – AI Planner đọc tiến độ thật + kiểm tra nhanh cuối giai đoạn:
 *  - Tự đánh dấu xong việc khi có bằng chứng trên web (nộp thử thách, học hết khóa, được điểm danh, gửi đơn dự án/việc làm, đặt lịch mentor).
 *  - Ở mốc kiểm tra (MILESTONE), AI ra 5 câu trắc nghiệm theo nội dung đã học; dưới 60% thì tự thêm bài ôn vào tuần sau.
 */
public final class PlannerSmart {
    private PlannerSmart() {}

    static final String[][] EVIDENCE = {
            {"CHALLENGE", "EXISTS (SELECT 1 FROM challenge_submissions s WHERE s.challenge_id = i.ref_id AND s.user_id = p.user_id)"},
            {"COURSE", "(SELECT COUNT(*) FROM course_lessons l WHERE l.course_id = i.ref_id) > 0 AND NOT EXISTS (SELECT 1 FROM course_lessons l WHERE l.course_id = i.ref_id " +
                    "AND NOT EXISTS (SELECT 1 FROM course_progress cp WHERE cp.lesson_id = l.id AND cp.user_id = p.user_id))"},
            {"EVENT", "(EXISTS (SELECT 1 FROM event_registrations r WHERE r.event_id = i.ref_id AND r.user_id = p.user_id AND r.checked_in_at IS NOT NULL) " +
                    "OR EXISTS (SELECT 1 FROM attendance_records ar JOIN attendance_sessions s ON s.id = ar.session_id WHERE s.event_id = i.ref_id AND ar.user_id = p.user_id))"},
            {"PROJECT", "EXISTS (SELECT 1 FROM project_join_requests r WHERE r.project_id = i.ref_id AND r.user_id = p.user_id AND r.status <> 'DECLINED')"},
            {"JOB", "EXISTS (SELECT 1 FROM job_applications a WHERE a.job_id = i.ref_id AND a.user_id = p.user_id)"},
            {"MENTOR", "EXISTS (SELECT 1 FROM mentor_bookings b WHERE b.mentor_id = i.ref_id AND b.mentee_id = p.user_id AND b.status IN ('ACCEPTED','DONE') AND b.created_at >= p.created_at)"},
            {"PATH_STEP", "EXISTS (SELECT 1 FROM learning_path_progress lp WHERE lp.step_id = i.ref_id AND lp.user_id = p.user_id)"},
    };

    static volatile long lastRun = 0;

    /** Quét mọi kế hoạch đang chạy; trả về số việc vừa tự xong. */
    public static int autoTick() {
        if (!SettingsService.flag("planner_auto_tick", true)) return 0;
        lastRun = System.currentTimeMillis();
        Map<Long, List<String>> byUser = new LinkedHashMap<>();
        Set<Long> plans = new HashSet<>();
        int n = 0;
        for (String[] e : EVIDENCE) {
            try {
                List<Map<String, Object>> rows = Database.query("UPDATE plan_items i SET status = 'DONE', done_at = NOW(), stuck_at = NULL, auto_done = TRUE FROM plans p " +
                        "WHERE p.id = i.plan_id AND p.status = 'ACTIVE' AND i.status = 'TODO' AND i.kind = ? AND i.ref_id IS NOT NULL AND " + e[1] +
                        " RETURNING i.id, i.title, i.plan_id, p.user_id", e[0]);
                for (var r : rows) {
                    n++;
                    byUser.computeIfAbsent(((Number) r.get("userId")).longValue(), k -> new ArrayList<>()).add((String) r.get("title"));
                    plans.add(((Number) r.get("planId")).longValue());
                }
            } catch (Exception ex) { System.err.println("[Planner] Tự đánh dấu " + e[0] + " lỗi: " + ex.getMessage()); }
        }
        for (var en : byUser.entrySet()) {
            List<String> t = en.getValue();
            String body = t.size() == 1 ? t.get(0) : t.get(0) + " và " + (t.size() - 1) + " việc khác";
            try { NotificationService.webOnly(en.getKey(), "SYSTEM", "AI Planner đã tự đánh dấu xong " + t.size() + " việc", body, "ke-hoach.html", null); } catch (Exception ignored) { }
        }
        for (long pid : plans) try { PlannerService.checkFinished(pid); } catch (Exception ignored) { }
        return n;
    }

    public static void tick() {
        if (System.currentTimeMillis() - lastRun > 5 * 60_000L) autoTick();
    }

    // ================= Kiểm tra nhanh cuối giai đoạn =================

    static Map<String, Object> milestone(long itemId, long uid) {
        Map<String, Object> it = Database.queryOne("SELECT i.id, i.plan_id, i.week, i.phase, i.title, i.kind, i.status, p.goal, p.level FROM plan_items i JOIN plans p ON p.id = i.plan_id " +
                "WHERE i.id = ? AND p.user_id = ?", itemId, uid);
        if (it == null) throw ApiException.notFound("việc");
        if (!"MILESTONE".equals(it.get("kind"))) throw ApiException.badRequest("Chỉ mốc kiểm tra mới có bài kiểm tra nhanh");
        return it;
    }

    public static Map<String, Object> createQuiz(long itemId, AuthUser u) {
        if (!SettingsService.flag("planner_quiz", true)) throw new ApiException(503, "Kiểm tra nhanh đang tắt");
        Map<String, Object> it = milestone(itemId, u.id());
        Map<String, Object> open = Database.queryOne("SELECT id, questions FROM plan_quizzes WHERE item_id = ? AND submitted_at IS NULL AND created_at > NOW() - INTERVAL '1 day' ORDER BY id DESC LIMIT 1", itemId);
        if (open != null) return publicQuiz(((Number) open.get("id")).longValue(), Json.parse(String.valueOf(open.get("questions"))), it);
        if (!AiService.available()) throw new ApiException(503, AiAssist.NO_AI);
        long pid = ((Number) it.get("planId")).longValue();
        int week = ((Number) it.get("week")).intValue();
        List<String> learned = new ArrayList<>();
        for (var r : Database.query("SELECT title, detail FROM plan_items WHERE plan_id = ? AND week <= ? AND kind NOT IN ('MILESTONE','BUDDY','MENTOR','JOB') ORDER BY week DESC, sort_order LIMIT 14", pid, week))
            learned.add("- " + r.get("title") + (r.get("detail") == null ? "" : ": " + PlannerService.cut(String.valueOf(r.get("detail")), 160)));
        String sys = AiAssist.base() + "Bạn ra đề kiểm tra nhanh cho sinh viên sau một giai đoạn học. Tạo đúng 5 câu trắc nghiệm, mỗi câu 4 lựa chọn, chỉ 1 đáp án đúng, " +
                "bám sát nội dung đã học, mức độ phù hợp trình độ. Trả JSON: {\"questions\":[{\"q\":\"câu hỏi\",\"options\":[\"A\",\"B\",\"C\",\"D\"],\"answer\":0,\"explain\":\"giải thích ngắn\",\"topic\":\"chủ đề\"}]}";
        String user = AiAssist.data("Mục tiêu: " + it.get("goal") + "\nTrình độ: " + Objects.toString(it.get("level"), "") + "\nGiai đoạn: " + Objects.toString(it.get("phase"), "") +
                "\nMốc: " + it.get("title") + "\nĐã học:\n" + String.join("\n", learned));
        JsonNode j = AiAssist.json(sys, user, u, "planner_quiz", 1600);
        ArrayNode qs = Json.M.createArrayNode();
        if (j != null) for (JsonNode q : j.path("questions")) {
            JsonNode opts = q.path("options");
            int ans = q.path("answer").asInt(-1);
            if (q.path("q").asText("").isBlank() || !opts.isArray() || opts.size() < 2 || opts.size() > 5 || ans < 0 || ans >= opts.size()) continue;
            ObjectNode x = qs.addObject();
            x.put("q", PlannerService.cut(q.path("q").asText().trim(), 400));
            ArrayNode o = x.putArray("options");
            for (JsonNode op : opts) o.add(PlannerService.cut(op.asText().trim(), 200));
            x.put("answer", ans);
            x.put("explain", PlannerService.cut(q.path("explain").asText(""), 400));
            x.put("topic", PlannerService.cut(q.path("topic").asText(""), 80));
            if (qs.size() >= 5) break;
        }
        if (qs.size() < 3) throw new ApiException(502, "AI chưa ra được đề kiểm tra, bạn thử lại sau nhé");
        long qid = Database.insert("INSERT INTO plan_quizzes(item_id, questions, total) VALUES (?,?,?)", itemId, Database.jsonb(qs.toString()), qs.size());
        return publicQuiz(qid, qs, it);
    }

    static Map<String, Object> publicQuiz(long qid, JsonNode qs, Map<String, Object> it) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (JsonNode q : qs) {
            List<String> opts = new ArrayList<>();
            for (JsonNode o : q.path("options")) opts.add(o.asText());
            out.add(Map.of("q", q.path("q").asText(), "options", opts));
        }
        return Map.of("quizId", qid, "title", "Kiểm tra nhanh: " + it.get("title"), "questions", out);
    }

    public static Map<String, Object> submitQuiz(long quizId, JsonNode answers, AuthUser u) {
        Map<String, Object> qz = Database.queryOne("SELECT q.id, q.item_id, q.questions, q.submitted_at FROM plan_quizzes q JOIN plan_items i ON i.id = q.item_id JOIN plans p ON p.id = i.plan_id " +
                "WHERE q.id = ? AND p.user_id = ?", quizId, u.id());
        if (qz == null) throw ApiException.notFound("bài kiểm tra");
        if (qz.get("submittedAt") != null) throw ApiException.conflict("Bài kiểm tra này đã nộp");
        if (answers == null || !answers.isArray()) throw ApiException.badRequest("Thiếu câu trả lời");
        JsonNode qs = Json.parse(String.valueOf(qz.get("questions")));
        int score = 0;
        List<Map<String, Object>> review = new ArrayList<>();
        Set<String> weak = new LinkedHashSet<>();
        for (int i = 0; i < qs.size(); i++) {
            JsonNode q = qs.get(i);
            int pick = i < answers.size() && answers.get(i).canConvertToInt() ? answers.get(i).asInt() : -1;
            boolean ok = pick == q.path("answer").asInt();
            if (ok) score++; else if (!q.path("topic").asText("").isBlank()) weak.add(q.path("topic").asText()); else weak.add(PlannerService.cut(q.path("q").asText(), 60));
            review.add(Map.of("q", q.path("q").asText(), "correct", q.path("answer").asInt(), "picked", pick, "ok", ok, "explain", q.path("explain").asText("")));
        }
        int total = qs.size();
        Database.update("UPDATE plan_quizzes SET score = ?, total = ?, submitted_at = NOW() WHERE id = ?", score, total, quizId);
        long itemId = ((Number) qz.get("itemId")).longValue();
        Map<String, Object> it = Database.queryOne("SELECT plan_id, week, phase FROM plan_items WHERE id = ?", itemId);
        boolean pass = score * 100 >= 60 * total;
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("score", score); res.put("total", total); res.put("pass", pass); res.put("review", review);
        if (pass) {
            PlannerService.setDone(itemId, u.id(), true);
            res.put("message", "Đạt " + score + "/" + total + ". Mốc đã được đánh dấu xong.");
        } else {
            int nextWeek = ((Number) it.get("week")).intValue() + 1;
            String topics = String.join(", ", weak);
            Database.update("INSERT INTO plan_items(plan_id, week, phase, sort_order, kind, title, detail, hours) VALUES (?,?,?,?,?,?,?,?)",
                    it.get("planId"), nextWeek, it.get("phase"), 99, "SELF", "Ôn lại sau kiểm tra nhanh", PlannerService.cut("Ôn các phần còn yếu: " + topics, 590), 2);
            res.put("message", "Đạt " + score + "/" + total + ". AI đã thêm 2 giờ ôn lại vào tuần " + nextWeek + " – làm lại kiểm tra khi sẵn sàng.");
            res.put("reviewWeek", nextWeek);
        }
        return res;
    }
}
