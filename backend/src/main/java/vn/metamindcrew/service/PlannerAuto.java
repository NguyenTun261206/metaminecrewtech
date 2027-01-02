package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.security.AuthUser;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI Planner tự động hóa (v16): mẫu kế hoạch (AI tự đề xuất từ kế hoạch hoàn thành), học cặp, email thứ Hai có nút tick,
 * nhắc mentor khi kẹt lâu, chế độ tự lái (tự đặt chỗ, tự đề xuất kế hoạch tiếp theo), lệnh bằng câu nói, thống kê cho Admin.
 */
public final class PlannerAuto {
    private PlannerAuto() {}

    static java.time.ZoneId zone() { return NotificationService.zone; }

    // ---------------- Liên kết tick trong email (ký HMAC, hết hạn 10 ngày) ----------------

    static String mac(String s) {
        try {
            javax.crypto.Mac m = javax.crypto.Mac.getInstance("HmacSHA256");
            m.init(new javax.crypto.spec.SecretKeySpec(("mmc-plan-tick|" + AppConfig.get().jwtSecret).getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(m.doFinal(s.getBytes(StandardCharsets.UTF_8))).substring(0, 22);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public static String tickToken(long itemId, long uid) {
        long exp = System.currentTimeMillis() / 1000 + 10 * 86400;
        String body = itemId + "." + uid + "." + exp;
        return body + "." + mac(body);
    }

    /** Tick xong từ email (không cần đăng nhập). Trả về tên việc. */
    public static Map<String, Object> tickFromEmail(String token) {
        String[] p = token == null ? new String[0] : token.split("\\.");
        if (p.length != 4) throw ApiException.badRequest("Liên kết không hợp lệ");
        String body = p[0] + "." + p[1] + "." + p[2];
        if (!java.security.MessageDigest.isEqual(mac(body).getBytes(StandardCharsets.UTF_8), p[3].getBytes(StandardCharsets.UTF_8))) throw ApiException.badRequest("Liên kết không hợp lệ");
        long exp;
        long itemId, uid;
        try { itemId = Long.parseLong(p[0]); uid = Long.parseLong(p[1]); exp = Long.parseLong(p[2]); } catch (Exception e) { throw ApiException.badRequest("Liên kết không hợp lệ"); }
        if (exp < System.currentTimeMillis() / 1000) throw new ApiException(410, "Liên kết đã hết hạn, mở trang Kế hoạch của tôi để đánh dấu");
        Map<String, Object> it = Database.queryOne("SELECT i.title, i.status, p.status AS plan_status FROM plan_items i JOIN plans p ON p.id = i.plan_id WHERE i.id = ? AND p.user_id = ?", itemId, uid);
        if (it == null) throw ApiException.notFound("việc");
        if (!"ACTIVE".equals(it.get("planStatus")) && !"DONE".equals(it.get("planStatus"))) throw ApiException.conflict("Kế hoạch này đã dừng");
        boolean already = "DONE".equals(it.get("status"));
        if (!already) PlannerService.setDone(itemId, uid, true);
        return Map.of("ok", true, "title", it.get("title"), "already", already);
    }

    // ---------------- Email thứ Hai ----------------

    static void weeklyEmails() {
        if (!MailService.enabled() || !SettingsService.flag("planner_weekly_email", true)) return;
        for (var p : Database.query("SELECT p.*, u.email, u.full_name, u.email_verified_at FROM plans p JOIN users u ON u.id = p.user_id WHERE p.status = 'ACTIVE' AND p.weekly_email AND u.status = 'ACTIVE'")) {
            try {
                long uid = ((Number) p.get("userId")).longValue(), pid = ((Number) p.get("id")).longValue();
                int week = PlannerService.currentWeek(p);
                if (p.get("weeklyEmailWeek") != null && ((Number) p.get("weeklyEmailWeek")).intValue() == week) continue;
                if (p.get("emailVerifiedAt") == null) continue;   // người dùng tắt ở trang Kế hoạch (weekly_email)
                List<Map<String, Object>> items = Database.query("SELECT id, title, slot, hours, kind FROM plan_items WHERE plan_id = ? AND week = ? AND status = 'TODO' ORDER BY sort_order", pid, week);
                Database.update("UPDATE plans SET weekly_email_week = ? WHERE id = ?", week, pid);
                if (items.isEmpty()) continue;
                String html = weeklyHtml(p, week, items, uid);
                MailService.send((String) p.get("email"), "Tuần " + week + " của kế hoạch: " + items.size() + " việc", MailService.layout("Việc tuần " + week, html));
            } catch (Exception e) { System.err.println("[PLANNER] email tuần: " + e.getMessage()); }
        }
    }

    public static String weeklyHtml(Map<String, Object> p, int week, List<Map<String, Object>> items, long uid) {
        var st = PlannerService.stats(p);
        String site = MailService.siteUrl();
        StringBuilder sb = new StringBuilder("<p>Chào " + esc((String) p.get("fullName")) + ",</p><p>Tuần " + week + "/" + p.get("weeks") + " của kế hoạch <b>" + esc((String) p.get("goal")) + "</b>. Tiến độ hiện tại <b>" + st.get("percent") + "%</b>.</p>" +
                "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"border-collapse:collapse\">");
        for (var it : items) {
            String url = site + "/ke-hoach.html?tick=" + tickToken(((Number) it.get("id")).longValue(), uid);
            sb.append("<tr><td style=\"padding:10px 0;border-bottom:1px solid #E8D6D2\"><b>").append(esc((String) it.get("title"))).append("</b><br><span style=\"color:#59413E;font-size:13px\">")
                    .append(esc(String.valueOf(it.get("slot") == null ? "" : it.get("slot")))).append(" · ").append(it.get("hours")).append(" giờ</span></td>")
                    .append("<td align=\"right\" style=\"padding:10px 0 10px 12px;border-bottom:1px solid #E8D6D2\"><a href=\"").append(url).append("\" style=\"display:inline-block;padding:8px 12px;border-radius:6px;background:#760009;color:#fff;text-decoration:none;font-size:13px\">Đã xong</a></td></tr>");
        }
        sb.append("</table><p style=\"margin-top:16px\"><a href=\"").append(site).append("/ke-hoach.html\">Mở kế hoạch của tôi</a></p>");
        return sb.toString();
    }

    static String esc(String s) { return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }

    // ---------------- Mẫu kế hoạch ----------------

    public static String goalKey(String goal) {
        List<String> t = PlannerService.tokens(goal);
        return t.isEmpty() ? null : String.join(" ", t.subList(0, Math.min(2, t.size())));
    }

    /** Chuyển các việc của một kế hoạch thành mẫu (bỏ việc "Rủ ai đó" và việc riêng tư, giữ tuần, giai đoạn, tài nguyên). */
    public static ArrayNode itemsOf(long planId) {
        ArrayNode arr = Json.M.createArrayNode();
        for (var it : Database.query("SELECT week, phase, kind, ref_id, title, detail, hours FROM plan_items WHERE plan_id = ? AND status <> 'SKIPPED' AND kind NOT IN ('BUDDY') ORDER BY week, sort_order", planId)) {
            ObjectNode o = arr.addObject();
            o.put("week", ((Number) it.get("week")).intValue());
            o.put("phase", (String) it.get("phase"));
            o.put("kind", (String) it.get("kind"));
            if (it.get("refId") != null && !"EVENT".equals(it.get("kind"))) o.put("refId", ((Number) it.get("refId")).longValue());
            else if ("EVENT".equals(it.get("kind"))) { o.put("kind", "FIND"); o.put("title", "Tham gia một sự kiện/workshop về chủ đề này"); o.put("hours", 2); continue; }
            o.put("title", (String) it.get("title"));
            o.put("detail", (String) it.get("detail"));
            o.put("hours", ((Number) it.get("hours")).doubleValue());
        }
        return arr;
    }

    public static long templateFromPlan(long planId, Long by, boolean ai) {
        Map<String, Object> p = Database.queryOne("SELECT * FROM plans WHERE id = ?", planId);
        if (p == null) throw ApiException.notFound("kế hoạch");
        String title = "Kế hoạch mẫu: " + PlannerService.cut((String) p.get("goal"), 150), desc = "Dựa trên một kế hoạch thành viên đã hoàn thành.";
        if (ai && AiAssist.on("ai_planner")) {
            try {
                String raw = AiAssist.text("Đặt tên ngắn (dưới 60 ký tự) và mô tả 1-2 câu cho một mẫu kế hoạch học của cộng đồng sinh viên. Không nêu tên người. Tiếng Việt, không emoji. TRẢ VỀ JSON {\"title\":\"...\",\"description\":\"...\"}",
                        "Mục tiêu: " + p.get("goal") + ". " + p.get("weeks") + " tuần, khoảng " + p.get("hoursPerWeek") + " giờ/tuần.", null, "planner_template", 200, true);
                if (raw != null) {
                    JsonNode j = Json.parse(AiService.extractJson(raw));
                    if (!j.path("title").asText("").isBlank()) title = PlannerService.cut(j.path("title").asText().trim(), 190);
                    if (!j.path("description").asText("").isBlank()) desc = PlannerService.cut(j.path("description").asText().trim(), 900);
                }
            } catch (Exception ignored) { }
        }
        return Database.insert("INSERT INTO plan_templates(title, goal, description, level, weeks, hours_per_week, items, is_published, source, goal_key, created_by) VALUES (?,?,?,?,?,?,?::jsonb,FALSE,?,?,?)",
                title, p.get("goal"), desc, p.get("level"), p.get("weeks"), p.get("hoursPerWeek"), itemsOf(planId).toString(), ai ? "AI" : "ADMIN", goalKey((String) p.get("goal")), by);
    }

    /** Dùng mẫu: tạo kế hoạch nháp với buổi rảnh của người dùng; bỏ tài nguyên đã bị xóa hoặc ẩn. */
    public static long useTemplate(long uid, long tid, List<String> slots) {
        Map<String, Object> t = Database.queryOne("SELECT * FROM plan_templates WHERE id = ? AND is_published", tid);
        if (t == null) throw ApiException.notFound("mẫu kế hoạch");
        if (slots.isEmpty()) slots = List.of("T3_TOI", "T5_TOI", "CN_SANG");
        LocalDate start = LocalDate.now(zone()).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        int weeks = ((Number) t.get("weeks")).intValue(), hpw = ((Number) t.get("hoursPerWeek")).intValue();
        List<PlannerService.Item> items = new ArrayList<>();
        List<String[]> phases = new ArrayList<>();
        for (JsonNode o : (JsonNode) t.get("items")) {
            String kind = o.path("kind").asText("SELF");
            Long ref = o.hasNonNull("refId") ? o.path("refId").asLong() : null;
            if (ref != null && !exists(kind, ref)) { kind = "SELF"; ref = null; }
            PlannerService.Item it = new PlannerService.Item(Math.max(1, Math.min(weeks, o.path("week").asInt(1))), kind, ref, o.path("title").asText("Việc"), o.hasNonNull("detail") ? o.path("detail").asText() : null, o.path("hours").asDouble(2));
            items.add(it);
            String ph = o.path("phase").asText(null);
            if (ph != null && phases.stream().noneMatch(x -> x[0].equals(ph))) phases.add(new String[]{ph, String.valueOf(it.week), String.valueOf(it.week)});
            for (String[] x : phases) if (x[0].equals(ph)) x[2] = String.valueOf(Math.max(Integer.parseInt(x[2]), it.week));
        }
        PlannerService.balance(items, weeks, hpw);
        PlannerService.assignSlots(items, slots, start);
        final List<String> fs = slots;
        long pid = Database.tx(() -> {
            Database.update("DELETE FROM plans WHERE user_id = ? AND status = 'DRAFT'", uid);
            long id = Database.insert("INSERT INTO plans(user_id, goal, level, slots, hours_per_week, learn_style, weeks, start_date, summary, engine, template_id) VALUES (?,?,?,?::jsonb,?,NULL,?,?,?,'template',?)",
                    uid, t.get("goal"), t.get("level"), Json.M.valueToTree(fs).toString(), hpw, weeks, start, "Theo mẫu \"" + t.get("title") + "\". " + PlannerService.cut((String) t.get("description"), 300), tid);
            int i = 0;
            for (var it : items) Database.update("INSERT INTO plan_items(plan_id, week, phase, sort_order, kind, ref_id, title, detail, hours, slot, due_date) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                    id, it.week, phases.isEmpty() ? null : PlannerService.phaseOf(phases, it.week), i++, it.kind, it.refId, PlannerService.cut(it.title, 250), it.detail == null ? null : PlannerService.cut(it.detail, 600), it.hours, it.slot, it.due);
            Database.update("UPDATE plan_templates SET uses = uses + 1 WHERE id = ?", tid);
            return id;
        });
        return pid;
    }

    static boolean exists(String kind, long ref) {
        String sql = switch (kind) {
            case "PATH_STEP" -> "SELECT COUNT(*) FROM learning_path_steps s JOIN learning_paths p ON p.id = s.path_id WHERE s.id = ? AND p.is_published";
            case "COURSE" -> "SELECT COUNT(*) FROM courses WHERE id = ? AND is_published";
            case "DOC" -> "SELECT COUNT(*) FROM documents WHERE id = ? AND status = 'PUBLISHED'";
            case "CHALLENGE" -> "SELECT COUNT(*) FROM challenges WHERE id = ? AND deadline > NOW()";
            case "PROJECT" -> "SELECT COUNT(*) FROM projects WHERE id = ? AND is_published AND recruiting";
            case "MENTOR" -> "SELECT COUNT(*) FROM mentors WHERE user_id = ? AND active";
            case "JOB" -> "SELECT COUNT(*) FROM jobs WHERE id = ? AND status = 'OPEN'";
            default -> null;
        };
        return sql != null && Database.count(sql, ref) > 0;
    }

    /** Thứ Hai 7:00: kế hoạch hoàn thành ≥ 80% mà mục tiêu chưa có mẫu → AI soạn mẫu (chưa đăng), báo Admin duyệt. */
    static void autoTemplates() {
        if (!SettingsService.flag("planner_auto_template", true)) return;
        Set<String> have = new HashSet<>();
        for (var t : Database.query("SELECT goal_key FROM plan_templates WHERE goal_key IS NOT NULL")) have.add((String) t.get("goalKey"));
        int made = 0;
        for (var p : Database.query("SELECT p.id, p.goal FROM plans p WHERE p.status = 'DONE' AND p.finished_at > NOW() - INTERVAL '60 days' ORDER BY p.finished_at DESC LIMIT 50")) {
            String k = goalKey((String) p.get("goal"));
            if (k == null || have.contains(k)) continue;
            long pid = ((Number) p.get("id")).longValue();
            if (Database.count("SELECT COUNT(*) FROM plan_items WHERE plan_id = ?", pid) < 4) continue;
            templateFromPlan(pid, null, true);
            have.add(k);
            if (++made >= 3) break;
        }
        if (made > 0) NotificationService.notifyMany(NotificationService.admins(), "SYSTEM", "AI đề xuất " + made + " mẫu kế hoạch mới", "Soạn từ các kế hoạch thành viên đã hoàn thành. Xem và đăng ở AI Planner cho nhóm › Mẫu kế hoạch.", "admin/ke-hoach-nhom.html", null);
    }

    // ---------------- Học cặp ----------------

    public static long invite(long uid, long planId, long toUser) {
        Map<String, Object> p = Database.queryOne("SELECT * FROM plans WHERE id = ? AND user_id = ?", planId, uid);
        if (p == null) throw ApiException.notFound("kế hoạch");
        if (!"ACTIVE".equals(p.get("status"))) throw ApiException.conflict("Bắt đầu kế hoạch trước khi mời học cặp");
        if (p.get("partnerPlanId") != null) throw ApiException.conflict("Kế hoạch đã có bạn học cặp");
        if (toUser == uid) throw ApiException.badRequest("Không thể tự mời chính mình");
        if (Database.count("SELECT COUNT(*) FROM users WHERE id = ? AND status = 'ACTIVE'", toUser) == 0) throw ApiException.notFound("thành viên");
        if (Database.count("SELECT COUNT(*) FROM plan_invites WHERE from_plan_id = ? AND status = 'PENDING'", planId) > 0) throw ApiException.conflict("Bạn đang chờ một lời mời khác được trả lời");
        long id = Database.insert("INSERT INTO plan_invites(from_plan_id, to_user_id) VALUES (?,?)", planId, toUser);
        String name = String.valueOf(Database.queryOne("SELECT full_name FROM users WHERE id = ?", uid).get("fullName"));
        NotificationService.notify(toUser, "MENTION", name + " mời bạn học cặp", "Cùng theo kế hoạch \"" + p.get("goal") + "\" (" + p.get("weeks") + " tuần). Nhận lời ở trang Kế hoạch của tôi.", "ke-hoach.html", uid);
        return id;
    }

    /** Nhận lời: tạo kế hoạch giống hệt (việc chưa xong, cùng tuần) cho người được mời, nối hai kế hoạch với nhau. */
    public static long acceptInvite(long uid, long inviteId) {
        Map<String, Object> inv = Database.queryOne("SELECT i.*, p.user_id AS owner, p.goal, p.partner_plan_id, p.status AS plan_status FROM plan_invites i JOIN plans p ON p.id = i.from_plan_id WHERE i.id = ? AND i.to_user_id = ?", inviteId, uid);
        if (inv == null) throw ApiException.notFound("lời mời");
        if (!"PENDING".equals(inv.get("status"))) throw ApiException.conflict("Lời mời đã được trả lời");
        if (!"ACTIVE".equals(inv.get("planStatus")) || inv.get("partnerPlanId") != null) throw ApiException.conflict("Kế hoạch này không còn nhận học cặp");
        long src = ((Number) inv.get("fromPlanId")).longValue(), owner = ((Number) inv.get("owner")).longValue();
        long pid = Database.tx(() -> {
            Database.update("UPDATE plans SET status = 'ARCHIVED' WHERE user_id = ? AND status IN ('ACTIVE','DRAFT')", uid);
            long id = Database.insert("INSERT INTO plans(user_id, goal, level, slots, hours_per_week, deadline, learn_style, weeks, start_date, status, summary, engine, partner_plan_id, started_at) " +
                    "SELECT ?, goal, level, slots, hours_per_week, deadline, learn_style, weeks, start_date, 'ACTIVE', summary, 'pair', id, NOW() FROM plans WHERE id = ?", uid, src);
            Database.update("INSERT INTO plan_items(plan_id, week, phase, sort_order, kind, ref_id, title, detail, hours, slot, due_date) " +
                    "SELECT ?, week, phase, sort_order, kind, ref_id, title, detail, hours, slot, due_date FROM plan_items WHERE plan_id = ? AND kind <> 'BUDDY'", id, src);
            Database.update("UPDATE plans SET partner_plan_id = ? WHERE id = ?", id, src);
            Database.update("UPDATE plan_invites SET status = 'ACCEPTED' WHERE id = ?", inviteId);
            Database.update("UPDATE plan_invites SET status = 'DECLINED' WHERE to_user_id = ? AND status = 'PENDING' AND id <> ?", uid, inviteId);
            return id;
        });
        String name = String.valueOf(Database.queryOne("SELECT full_name FROM users WHERE id = ?", uid).get("fullName"));
        NotificationService.notify(owner, "MENTION", name + " đã nhận lời học cặp", "Hai bạn giờ thấy tiến độ của nhau trong kế hoạch \"" + inv.get("goal") + "\".", "ke-hoach.html", uid);
        return pid;
    }

    public static void declineInvite(long uid, long inviteId) {
        int n = Database.update("UPDATE plan_invites SET status = 'DECLINED' WHERE id = ? AND to_user_id = ? AND status = 'PENDING'", inviteId, uid);
        if (n == 0) throw ApiException.notFound("lời mời");
    }

    public static void leavePair(long uid, long planId) {
        Map<String, Object> p = Database.queryOne("SELECT partner_plan_id FROM plans WHERE id = ? AND user_id = ?", planId, uid);
        if (p == null) throw ApiException.notFound("kế hoạch");
        if (p.get("partnerPlanId") == null) return;
        Database.update("UPDATE plans SET partner_plan_id = NULL WHERE id IN (?, ?)", planId, p.get("partnerPlanId"));
    }

    public static Map<String, Object> partnerInfo(Map<String, Object> plan) {
        if (plan.get("partnerPlanId") == null) return null;
        Map<String, Object> pp = Database.queryOne("SELECT p.*, u.full_name, u.username, u.avatar_url FROM plans p JOIN users u ON u.id = p.user_id WHERE p.id = ?", plan.get("partnerPlanId"));
        if (pp == null || !Set.of("ACTIVE", "DONE").contains((String) pp.get("status"))) return null;
        var st = PlannerService.stats(pp);
        int cw = PlannerService.currentWeek(pp);
        Map<String, Object> w = Database.queryOne("SELECT COUNT(*) FILTER (WHERE status = 'DONE') AS done, COUNT(*) FILTER (WHERE status <> 'SKIPPED') AS total FROM plan_items WHERE plan_id = ? AND week = ?", pp.get("id"), cw);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", pp.get("fullName")); out.put("username", pp.get("username")); out.put("avatar", pp.get("avatarUrl"));
        out.put("percent", st.get("percent")); out.put("streak", st.get("streak")); out.put("lastDone", st.get("lastDone"));
        out.put("weekDone", w.get("done")); out.put("weekTotal", w.get("total")); out.put("status", pp.get("status"));
        return out;
    }

    /** 20:00: nhắc bạn học cặp đang chậm hơn (≥ 15%) hoặc đã 3 ngày chưa tick trong khi bạn kia vẫn học. Mỗi kế hoạch tối đa 1 lần / 3 ngày. */
    static void partnerNudges() {
        for (var p : Database.query("SELECT p.* FROM plans p WHERE p.status = 'ACTIVE' AND p.partner_plan_id IS NOT NULL AND (p.partner_nudged_at IS NULL OR p.partner_nudged_at < NOW() - INTERVAL '3 days')")) {
            try {
                Map<String, Object> partner = partnerInfo(p);
                if (partner == null) continue;
                var mine = PlannerService.stats(p);
                int a = ((Number) mine.get("percent")).intValue(), b = ((Number) partner.get("percent")).intValue();
                boolean idle = mine.get("lastDone") == null || java.time.OffsetDateTime.parse(String.valueOf(mine.get("lastDone"))).isBefore(java.time.OffsetDateTime.now().minusDays(3));
                boolean partnerActive = partner.get("lastDone") != null && java.time.OffsetDateTime.parse(String.valueOf(partner.get("lastDone"))).isAfter(java.time.OffsetDateTime.now().minusDays(2));
                if (b - a >= 15 || (idle && partnerActive)) {
                    NotificationService.notify(((Number) p.get("userId")).longValue(), "SYSTEM", partner.get("name") + " đang " + (b > a ? "đi trước " + (b - a) + "%" : "học đều"),
                            "Bạn học cặp đã xong " + b + "% kế hoạch, bạn đang " + a + "%. Làm một việc nhỏ tối nay để bắt kịp nhé!", "ke-hoach.html", null);
                    Database.update("UPDATE plans SET partner_nudged_at = NOW() WHERE id = ?", p.get("id"));
                }
            } catch (Exception e) { System.err.println("[PLANNER] học cặp: " + e.getMessage()); }
        }
    }

    // ---------------- Kẹt lâu → gợi ý mentor ----------------

    static void stuckNudges() {
        for (var r : Database.query("SELECT i.id, i.title, i.plan_id, p.user_id, p.goal FROM plan_items i JOIN plans p ON p.id = i.plan_id WHERE p.status = 'ACTIVE' AND i.status = 'TODO' " +
                "AND i.stuck_at < NOW() - INTERVAL '3 days' AND i.stuck_nudged_at IS NULL LIMIT 200")) {
            try {
                List<String> toks = PlannerService.tokens(r.get("title") + " " + r.get("goal"));
                String mentor = null; Object mid = null;
                for (var m : Database.query("SELECT m.user_id, u.full_name, m.skills FROM mentors m JOIN users u ON u.id = m.user_id WHERE m.active AND u.status = 'ACTIVE' AND m.user_id <> ?", r.get("userId"))) {
                    String sk = PlannerService.norm(String.valueOf(m.get("skills")));
                    if (toks.stream().anyMatch(sk::contains)) { mentor = (String) m.get("fullName"); mid = m.get("userId"); break; }
                }
                NotificationService.notify(((Number) r.get("userId")).longValue(), "SYSTEM", "Vẫn kẹt ở \"" + PlannerService.cut((String) r.get("title"), 60) + "\"?",
                        mentor != null ? "Mentor " + mentor + " có đúng kỹ năng này. Đặt lịch 30 phút để gỡ nhanh, lời nhắn đã soạn sẵn." : "Đã 3 ngày rồi. Thử đăng câu hỏi lên Cộng đồng hoặc bấm Bị kẹt để trợ lý gợi ý lại.",
                        mentor != null ? "mentor.html?mentor=" + mid + "&topic=" + java.net.URLEncoder.encode("Mình đang kẹt ở: " + PlannerService.cut((String) r.get("title"), 40), StandardCharsets.UTF_8) : "ke-hoach.html", null);
                Database.update("UPDATE plan_items SET stuck_nudged_at = NOW() WHERE id = ?", r.get("id"));
            } catch (Exception e) { System.err.println("[PLANNER] kẹt: " + e.getMessage()); }
        }
    }

    /** Tóm tắt kế hoạch cho mentor (chỉ khi người hỏi bật chia sẻ với mentor). */
    public static Map<String, Object> mentorView(long menteeId) {
        Map<String, Object> p = Database.queryOne("SELECT * FROM plans WHERE user_id = ? AND status = 'ACTIVE' AND share_with_mentor ORDER BY id DESC LIMIT 1", menteeId);
        if (p == null) return null;
        var st = PlannerService.stats(p);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("goal", p.get("goal")); out.put("percent", st.get("percent")); out.put("week", st.get("week")); out.put("weeks", st.get("weeks"));
        List<String> stuck = new ArrayList<>();
        for (var r : Database.query("SELECT title FROM plan_items WHERE plan_id = ? AND stuck_at IS NOT NULL AND status = 'TODO' ORDER BY stuck_at DESC LIMIT 3", p.get("id"))) stuck.add((String) r.get("title"));
        out.put("stuck", stuck);
        List<String> next = new ArrayList<>();
        for (var r : Database.query("SELECT title FROM plan_items WHERE plan_id = ? AND status = 'TODO' ORDER BY week, sort_order LIMIT 3", p.get("id"))) next.add((String) r.get("title"));
        out.put("next", next);
        return out;
    }

    // ---------------- Tự lái ----------------

    /** 3:00 cho kế hoạch bật tự lái: tự đặt chỗ các việc trong 14 ngày tới (sự kiện không cần biểu mẫu, dự án đang tìm người, rủ bạn học). */
    static void autopilotBook() {
        LocalDate until = LocalDate.now(zone()).plusDays(14);
        for (var p : Database.query("SELECT p.id, p.user_id, p.goal, u.username, u.full_name, u.role FROM plans p JOIN users u ON u.id = p.user_id WHERE p.status = 'ACTIVE' AND p.autopilot AND u.status = 'ACTIVE'")) {
            try {
                AuthUser u = new AuthUser(((Number) p.get("userId")).longValue(), (String) p.get("username"), (String) p.get("fullName"), (String) p.get("role"));
                List<String> done = new ArrayList<>();
                for (var it : Database.query("SELECT i.*, ? AS goal FROM plan_items i WHERE i.plan_id = ? AND i.status = 'TODO' AND NOT i.booked AND i.ref_id IS NOT NULL AND i.kind IN ('EVENT','PROJECT','BUDDY') AND i.due_date <= ? ORDER BY i.due_date LIMIT 5",
                        p.get("goal"), p.get("id"), until)) {
                    Map<String, Object> r = vn.metamindcrew.controller.PlannerController.bookFor(it, u);
                    if (Boolean.TRUE.equals(r.get("ok"))) { Database.update("UPDATE plan_items SET auto_booked = TRUE WHERE id = ?", it.get("id")); done.add(String.valueOf(r.get("message"))); }
                }
                if (!done.isEmpty()) NotificationService.notify(u.id(), "SYSTEM", "Tự lái: AI đã đặt " + done.size() + " việc cho bạn", "• " + String.join("\n• ", done) + "\nKhông muốn thì hủy ở trang tương ứng, hoặc tắt Tự lái.", "ke-hoach.html", null);
            } catch (Exception e) { System.err.println("[PLANNER] tự lái: " + e.getMessage()); }
        }
    }

    /** Kế hoạch vừa xong (bật tự lái) → AI lập sẵn kế hoạch tiếp theo (bản nháp) và báo người dùng. */
    static void suggestNext() {
        for (var p : Database.query("SELECT p.* FROM plans p WHERE p.status = 'DONE' AND p.autopilot AND NOT p.next_suggested AND p.finished_at > NOW() - INTERVAL '7 days'")) {
            long uid = ((Number) p.get("userId")).longValue();
            try {
                Database.update("UPDATE plans SET next_suggested = TRUE WHERE id = ?", p.get("id"));
                if (Database.count("SELECT COUNT(*) FROM plans WHERE user_id = ? AND status IN ('ACTIVE','DRAFT')", uid) > 0) continue;
                String next = "Nâng cao sau khi hoàn thành: " + p.get("goal");
                if (AiAssist.on("ai_planner")) {
                    try {
                        String t = AiAssist.text("Gợi ý MỘT mục tiêu học tiếp theo, cụ thể, dưới 120 ký tự, cho sinh viên vừa hoàn thành mục tiêu dưới đây. Chỉ trả về câu mục tiêu, tiếng Việt, không emoji.", String.valueOf(p.get("goal")), null, "planner_next", 80, false);
                        if (t != null && t.trim().length() >= 5) next = PlannerService.cut(t.trim().replaceAll("^[\"']|[\"']$", ""), 280);
                    } catch (Exception ignored) { }
                }
                List<String> slots = new ArrayList<>();
                if (p.get("slots") instanceof JsonNode sl) for (JsonNode x : sl) slots.add(x.asText());
                PlannerService.generate(uid, new PlannerService.Input(next, "Vừa hoàn thành: " + PlannerService.cut((String) p.get("goal"), 80), slots, ((Number) p.get("hoursPerWeek")).intValue(), null, (String) p.get("learnStyle")));
                Database.update("UPDATE plans SET autopilot = TRUE WHERE user_id = ? AND status = 'DRAFT'", uid);
                NotificationService.notify(uid, "SYSTEM", "AI đã lập sẵn kế hoạch tiếp theo", "Mục tiêu gợi ý: " + next + ". Xem, sửa rồi bấm Bắt đầu.", "ke-hoach.html", null);
            } catch (Exception e) { System.err.println("[PLANNER] kế hoạch tiếp: " + e.getMessage()); }
        }
    }

    // ---------------- Lệnh bằng câu nói ----------------

    static final Pattern CMD = Pattern.compile("^\\s*(xong|da xong|hoan thanh|them|dời|doi|chuyen|bo qua|tuan nay ban|tuan \\d+ ban|ban tuan)\\b.*", Pattern.CASE_INSENSITIVE);

    public static boolean looksLikeCommand(String text) {
        String n = PlannerService.norm(text).replaceFirst("^(vao |trong )?tuan (sau|nay|\\d+) ", "");
        return n.matches("^(xong|da xong|hoan thanh|them|doi|chuyen|bo qua|ban)\\b.*") || n.matches(".*\\btuan (nay|sau|\\d+) ban\\b.*") || n.startsWith("ke hoach ");
    }

    /** Hiểu câu kiểu "xong bài SQL", "tuần sau thêm 2 giờ ôn SQL", "dời Workshop sang tuần 5", "tuần này bận", "bỏ qua việc Excel". */
    public static Map<String, Object> command(long uid, String text) {
        Map<String, Object> p = Database.queryOne("SELECT * FROM plans WHERE user_id = ? AND status = 'ACTIVE' ORDER BY id DESC LIMIT 1", uid);
        if (p == null) throw ApiException.notFound("kế hoạch đang chạy");
        if (text == null || text.isBlank()) throw ApiException.badRequest("Nhập câu lệnh");
        text = text.trim().replaceFirst("(?i)^kế hoạch[:\\s]+", "");
        long pid = ((Number) p.get("id")).longValue();
        int cw = PlannerService.currentWeek(p), weeks = ((Number) p.get("weeks")).intValue();
        List<Map<String, Object>> todo = Database.query("SELECT id, week, title, status, kind FROM plan_items WHERE plan_id = ? ORDER BY week, sort_order", pid);
        List<Map<String, Object>> actions = null;
        String engine = "rules";
        if (AiAssist.on("ai_planner")) {
            try { actions = aiParse(text, todo, cw, weeks); if (actions != null) engine = "ai"; } catch (Exception e) { actions = null; }
        }
        if (actions == null || actions.isEmpty()) { List<Map<String, Object>> rp = ruleParse(text, todo, cw, weeks); if (!rp.isEmpty() || actions == null) { actions = rp; engine = "rules"; } }
        if (actions.isEmpty()) return Map.of("ok", false, "message", "Mình chưa hiểu. Thử: \"xong SQL cơ bản\", \"tuần sau thêm 2 giờ ôn SQL\", \"dời Workshop sang tuần 5\", \"tuần này bận\".", "engine", engine);
        List<String> out = new ArrayList<>();
        Set<Long> mine = new HashSet<>();
        for (var t : todo) mine.add(((Number) t.get("id")).longValue());
        LocalDate start = LocalDate.parse(String.valueOf(p.get("startDate")).substring(0, 10));
        for (var a : actions) {
            String type = String.valueOf(a.get("type"));
            Long id = a.get("itemId") instanceof Number n ? n.longValue() : null;
            if (id != null && !mine.contains(id)) continue;
            String title = id == null ? null : todo.stream().filter(t -> ((Number) t.get("id")).longValue() == id).map(t -> (String) t.get("title")).findFirst().orElse("");
            switch (type) {
                case "DONE" -> { if (id != null) { PlannerService.setDone(id, uid, true); out.add("Đã tick xong \"" + title + "\""); } }
                case "SKIP" -> { if (id != null) { Database.update("UPDATE plan_items SET status = 'SKIPPED' WHERE id = ?", id); out.add("Đã bỏ qua \"" + title + "\""); } }
                case "MOVE" -> {
                    int w = Math.max(1, Math.min(weeks + 8, a.get("week") instanceof Number n ? n.intValue() : cw + 1));
                    if (id != null) { Database.update("UPDATE plan_items SET week = ?, due_date = ? WHERE id = ?", w, start.plusWeeks(w - 1).plusDays(6), id); if (w > weeks) { Database.update("UPDATE plans SET weeks = ? WHERE id = ?", w, pid); weeks = w; } out.add("Đã dời \"" + title + "\" sang tuần " + w); }
                }
                case "ADD" -> {
                    String t = String.valueOf(a.getOrDefault("title", "")).trim();
                    if (t.length() < 2) continue;
                    int w = Math.max(1, Math.min(weeks, a.get("week") instanceof Number n ? n.intValue() : cw));
                    double h = Math.max(0.5, Math.min(12, a.get("hours") instanceof Number n ? n.doubleValue() : 1));
                    Database.insert("INSERT INTO plan_items(plan_id, week, phase, sort_order, kind, title, hours, due_date) VALUES (?,?,(SELECT phase FROM plan_items WHERE plan_id = ? AND week = ? LIMIT 1),1000,'SELF',?,?,?)",
                            pid, w, pid, w, PlannerService.cut(t, 250), h, start.plusWeeks(w - 1).plusDays(6));
                    out.add("Đã thêm \"" + t + "\" (" + h + " giờ) vào tuần " + w);
                }
                case "BUSY" -> {
                    int w = a.get("week") instanceof Number n ? n.intValue() : cw;
                    int moved = PlannerService.replan(pid, w);
                    out.add(moved > 0 ? "Tuần " + w + " bận: đã dời " + moved + " việc sang các tuần sau" : "Tuần " + w + " không còn việc nào cần dời");
                }
                default -> { }
            }
        }
        if (out.isEmpty()) return Map.of("ok", false, "message", "Không tìm thấy việc khớp trong kế hoạch của bạn.", "engine", engine);
        return Map.of("ok", true, "message", String.join(". ", out) + ".", "actions", out, "engine", engine);
    }

    static List<Map<String, Object>> aiParse(String text, List<Map<String, Object>> items, int cw, int weeks) {
        StringBuilder sb = new StringBuilder();
        for (var t : items) if (!"SKIPPED".equals(t.get("status"))) sb.append(t.get("id")).append(" | tuần ").append(t.get("week")).append(" | ").append("DONE".equals(t.get("status")) ? "[xong] " : "").append(t.get("title")).append("\n");
        String raw = AiAssist.text("Bạn chuyển câu nói của sinh viên thành thao tác trên kế hoạch học. Tuần hiện tại: " + cw + "/" + weeks + ". \"tuần sau\" = " + (cw + 1) + ". " +
                        "Loại thao tác: DONE (tick xong), SKIP (bỏ qua), MOVE (dời sang tuần), ADD (thêm việc mới: title, week, hours), BUSY (tuần đó bận, dời hết việc). Chỉ dùng mã việc trong danh sách. " +
                        "Không chắc thì trả về danh sách rỗng. TRẢ VỀ JSON {\"actions\":[{\"type\":\"DONE\",\"itemId\":12},{\"type\":\"ADD\",\"title\":\"...\",\"week\":3,\"hours\":2}]}",
                "Câu: " + text + "\nVIỆC (mã | tuần | tên):\n" + sb, null, "planner_cmd", 300, true);
        if (raw == null) return null;
        JsonNode j = Json.parse(AiService.extractJson(raw));
        List<Map<String, Object>> out = new ArrayList<>();
        for (JsonNode a : j.path("actions")) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", a.path("type").asText("").toUpperCase(Locale.ROOT));
            if (a.hasNonNull("itemId")) m.put("itemId", a.path("itemId").asLong());
            if (a.hasNonNull("week")) m.put("week", a.path("week").asInt());
            if (a.hasNonNull("hours")) m.put("hours", a.path("hours").asDouble());
            if (a.hasNonNull("title")) m.put("title", a.path("title").asText());
            out.add(m);
            if (out.size() >= 5) break;
        }
        return out;
    }

    static List<Map<String, Object>> ruleParse(String text, List<Map<String, Object>> items, int cw, int weeks) {
        String n = PlannerService.norm(text);
        List<Map<String, Object>> out = new ArrayList<>();
        Integer week = null;
        Matcher mw = Pattern.compile("tuan (\\d+)").matcher(n);
        if (mw.find()) week = Integer.parseInt(mw.group(1));
        else if (n.contains("tuan sau")) week = cw + 1;
        else if (n.contains("tuan nay")) week = cw;
        n = n.replaceFirst("^(vao |trong )?tuan (sau|nay|\\d+) ", "");
        if (n.matches(".*\\bban\\b.*") && !n.matches("^(them|xong|doi|chuyen)\\b.*")) { out.add(new LinkedHashMap<>(Map.of("type", "BUSY", "week", week == null ? cw : week))); return out; }
        if (n.matches("^(them)\\b.*")) {
            Double hours = null;
            Matcher mh = Pattern.compile("(\\d+(?:[.,]\\d+)?) ?(gio|h|tieng)\\b").matcher(n);
            if (mh.find()) hours = Double.parseDouble(mh.group(1).replace(',', '.'));
            String t = text.replaceFirst("(?iu)^\\s*((vào|trong)\\s+)?tuần\\s+(sau|này|\\d+)\\s+", "").replaceFirst("(?iu)^\\s*thêm\\s*", "").replaceAll("(?iu)(^|\\s)\\d+([.,]\\d+)?\\s*(giờ|gio|h|tiếng)(?=\\s|$)", " ").replaceAll("(?iu)(vào\\s+)?tuần\\s+(sau|này|\\d+)", "").replaceAll("\\s+", " ").trim();
            Map<String, Object> m = new LinkedHashMap<>(Map.of("type", "ADD", "title", t, "week", week == null ? cw : week));
            if (hours != null) m.put("hours", hours);
            out.add(m);
            return out;
        }
        String type = n.matches("^(xong|da xong|hoan thanh)\\b.*") ? "DONE" : n.matches("^(doi|chuyen)\\b.*") ? "MOVE" : n.matches("^bo qua\\b.*") ? "SKIP" : null;
        if (type == null) return out;
        String q = n.replaceFirst("^(da xong|xong|hoan thanh|doi|chuyen|bo qua)\\s*", "").replaceAll("\\b(sang|toi|den|vao) tuan (sau|nay|\\d+)\\b", "").replaceAll("\\b(viec|bai)\\b", "").trim();
        Map<String, Object> best = null; int bestScore = 0;
        for (var t : items) {
            if (!"TODO".equals(t.get("status")) && !"SKIP".equals(type)) continue;
            String tn = PlannerService.norm((String) t.get("title"));
            int s = 0;
            for (String w : q.split(" ")) if (w.length() >= 2 && (" " + tn + " ").contains(" " + w)) s++;
            if (s > bestScore || (s == bestScore && s > 0 && best != null && ((Number) t.get("week")).intValue() == cw)) { best = t; bestScore = s; }
        }
        if (best == null) return out;
        Map<String, Object> m = new LinkedHashMap<>(Map.of("type", type, "itemId", best.get("id")));
        if ("MOVE".equals(type)) m.put("week", week == null ? cw + 1 : week);
        out.add(m);
        return out;
    }

    // ---------------- Thống kê cho Admin ----------------

    public static Map<String, Object> stats() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("counts", Database.queryOne("SELECT COUNT(*) FILTER (WHERE status = 'ACTIVE') AS active, COUNT(*) FILTER (WHERE status = 'DONE') AS done, COUNT(*) FILTER (WHERE status = 'ARCHIVED') AS archived, " +
                "COUNT(*) FILTER (WHERE status = 'DRAFT') AS draft, COUNT(*) FILTER (WHERE autopilot AND status = 'ACTIVE') AS autopilot, COUNT(*) FILTER (WHERE partner_plan_id IS NOT NULL AND status = 'ACTIVE') AS paired, " +
                "COUNT(*) FILTER (WHERE engine = 'ai') AS by_ai, COUNT(*) FILTER (WHERE engine = 'template') AS by_template FROM plans"));
        long finished = Database.count("SELECT COUNT(*) FROM plans WHERE status = 'DONE' OR (status = 'ARCHIVED' AND started_at IS NOT NULL)");
        long done = Database.count("SELECT COUNT(*) FROM plans WHERE status = 'DONE'");
        out.put("completionRate", finished == 0 ? null : Math.round(done * 100.0 / finished));
        Map<String, Object> avg = Database.queryOne("SELECT COALESCE(ROUND(AVG(pct)),0) AS avg FROM (SELECT p.id, 100.0 * COALESCE(SUM(i.hours) FILTER (WHERE i.status = 'DONE'),0) / NULLIF(SUM(i.hours) FILTER (WHERE i.status <> 'SKIPPED'),0) AS pct " +
                "FROM plans p JOIN plan_items i ON i.plan_id = p.id WHERE p.status = 'ACTIVE' GROUP BY p.id) x");
        out.put("avgProgress", avg.get("avg"));
        Map<String, Integer> goals = new LinkedHashMap<>();
        for (var r : Database.query("SELECT goal FROM plans WHERE created_at > NOW() - INTERVAL '90 days'")) { String k = goalKey((String) r.get("goal")); if (k != null) goals.merge(k, 1, Integer::sum); }
        out.put("topGoals", goals.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(8).map(e -> Map.of("key", e.getKey(), "n", e.getValue())).toList());
        out.put("topResources", Database.query("SELECT i.kind, i.title, COUNT(*) AS n, COUNT(*) FILTER (WHERE i.status = 'DONE') AS done FROM plan_items i WHERE i.ref_id IS NOT NULL AND i.kind NOT IN ('BUDDY') GROUP BY i.kind, i.title ORDER BY n DESC LIMIT 8"));
        out.put("stuckItems", Database.query("SELECT i.title, COUNT(*) AS n FROM plan_items i WHERE i.stuck_at IS NOT NULL GROUP BY i.title ORDER BY n DESC LIMIT 5"));
        out.put("weekly", Database.query("SELECT to_char(date_trunc('week', created_at AT TIME ZONE ?), 'YYYY-MM-DD') AS week, COUNT(*) AS n FROM plans WHERE created_at > NOW() - INTERVAL '8 weeks' GROUP BY 1 ORDER BY 1", zone().getId()));
        return out;
    }

    // ---------------- Lịch ----------------

    /** Admin bấm "Chạy ngay": chạy mọi việc tự động của AI Planner (không chờ giờ hẹn). */
    public static Map<String, Object> runAll() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("autoDone", PlannerSmart.autoTick());
        int moved = 0;
        for (var p : Database.query("SELECT id FROM plans WHERE status = 'ACTIVE'")) moved += PlannerService.replan(((Number) p.get("id")).longValue(), null);
        out.put("replanned", moved);
        autopilotBook(); suggestNext(); stuckNudges(); partnerNudges();
        Database.update("UPDATE plans SET weekly_email_week = NULL WHERE status = 'ACTIVE'");
        weeklyEmails(); autoTemplates();
        PlannerService.remindTomorrow();
        out.put("ok", true);
        return out;
    }

    /** Gọi từ PlannerService.tick (đã lọc phút < 15). */
    static void tick(ZonedDateTime now) {
        if (now.getHour() == 3) { autopilotBook(); suggestNext(); }
        if (now.getHour() == 10) stuckNudges();
        if (now.getHour() == 20) partnerNudges();
        if (now.getDayOfWeek() == DayOfWeek.MONDAY && now.getHour() == 7) { weeklyEmails(); autoTemplates(); }
    }
}
