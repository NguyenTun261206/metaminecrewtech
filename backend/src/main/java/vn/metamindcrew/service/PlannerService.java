package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Json;

import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * AI Planner (v15): lập kế hoạch học theo tuần từ tài nguyên có thật trên web (bước lộ trình, khóa học, tài liệu,
 * thử thách, sự kiện, mentor, dự án đang tìm người, việc làm, bạn học), tự dời lịch khi trễ, nhìn lại hằng tuần, nhắc việc.
 * AI chỉ được chọn trong danh sách tài nguyên đưa cho nó (mã tham chiếu); thiếu thì ghi "cần tự tìm". Không có AI: lập theo quy tắc.
 */
public final class PlannerService {
    private PlannerService() {}

    public static final Map<String, String> DAY = Map.of("T2", "thứ 2", "T3", "thứ 3", "T4", "thứ 4", "T5", "thứ 5", "T6", "thứ 6", "T7", "thứ 7", "CN", "Chủ nhật");
    static final Map<String, Integer> DAY_IDX = Map.of("T2", 0, "T3", 1, "T4", 2, "T5", 3, "T6", 4, "T7", 5, "CN", 6);
    public static final Map<String, String> PART = Map.of("SANG", "Sáng", "CHIEU", "Chiều", "TOI", "Tối");
    static final Map<String, Integer> PART_HOURS = Map.of("SANG", 3, "CHIEU", 3, "TOI", 2);
    public static final Map<String, String> KIND = Map.ofEntries(Map.entry("PATH_STEP", "Lộ trình"), Map.entry("COURSE", "Khóa học"), Map.entry("CHALLENGE", "Thử thách"),
            Map.entry("DOC", "Tài liệu"), Map.entry("EVENT", "Sự kiện"), Map.entry("MENTOR", "Mentor"), Map.entry("PROJECT", "Dự án"), Map.entry("BUDDY", "Bạn học"),
            Map.entry("JOB", "Việc làm"), Map.entry("MILESTONE", "Mốc"), Map.entry("SELF", "Tự học"), Map.entry("FIND", "Cần tự tìm"));

    static java.time.ZoneId zone() { return NotificationService.zone; }

    public static String slotLabel(String code) {
        String[] p = code.split("_");
        return p.length < 2 ? code : PART.getOrDefault(p[1], p[1]) + " " + DAY.getOrDefault(p[0], p[0]);
    }

    static String norm(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace('đ', 'd'), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9+#]+", " ").trim();
    }

    static final Set<String> STOP = Set.of("toi", "minh", "muon", "duoc", "trong", "thang", "tuan", "nam", "hoc", "lam", "cho", "voi", "cac", "nhung", "mot", "co", "va", "de", "ve", "la",
            "thanh", "tro", "gioi", "biet", "can", "xin", "bat", "dau", "chua", "da", "nguoi", "tot", "hon", "nhat", "trinh", "do", "hien", "tai", "khoang", "kien", "thuc", "ky", "nang");

    public static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        for (String t : norm(s).split(" ")) if (t.length() >= 2 && !STOP.contains(t) && !out.contains(t) && !t.matches("\\d+")) out.add(t);
        // cụm hay gặp
        String n = norm(s);
        if (n.contains("data analyst") || n.contains("phan tich du lieu")) { out.add("data"); out.add("sql"); out.add("du lieu"); }
        if (n.contains("frontend") || n.contains("front end")) { out.add("html"); out.add("css"); out.add("javascript"); out.add("react"); }
        if (n.contains("backend") || n.contains("back end")) { out.add("java"); out.add("api"); out.add("sql"); }
        if (n.contains("thiet ke") || n.contains("ui") || n.contains("ux")) { out.add("figma"); out.add("thiet ke"); }
        return out.size() > 10 ? out.subList(0, 10) : out;
    }

    /** Điểm khớp: số từ khóa xuất hiện trong văn bản đã bỏ dấu. */
    static String scoreSql(String expr, List<String> toks, List<Object> args) {
        if (toks.isEmpty()) return "0";
        StringBuilder sb = new StringBuilder("(0");
        for (String t : toks) { sb.append(" + (CASE WHEN (' ' || regexp_replace(mmc_norm(").append(expr).append("), '[^a-z0-9+#]+', ' ', 'g') || ' ') LIKE ? THEN 1 ELSE 0 END)"); args.add("% " + t + (t.length() >= 4 ? "%" : " %")); }
        return sb.append(")").toString();
    }

    record Cand(String code, String kind, long refId, String title, String info, double hours, LocalDate date, String time) {}

    /** Tài nguyên có thật trên web khớp mục tiêu. */
    static Map<String, Cand> candidates(long uid, String goal, String level, LocalDate until) {
        List<String> toks = tokens(goal + " " + (level == null ? "" : level));
        Map<String, Cand> out = new LinkedHashMap<>();
        LocalDate today = LocalDate.now(zone());
        // Lộ trình: 2 lộ trình khớp nhất, lấy từng bước
        List<Object> a = new ArrayList<>();
        String sc = scoreSql("p.title || ' ' || COALESCE(p.description,'') || ' ' || COALESCE((SELECT string_agg(s.title, ' ') FROM learning_path_steps s WHERE s.path_id = p.id),'')", toks, a);
        for (var p : Database.query("SELECT * FROM (SELECT p.id, p.title, " + sc + " AS sc FROM learning_paths p WHERE p.is_published) x WHERE sc > 0 ORDER BY sc DESC LIMIT 2", a.toArray()))
            for (var s : Database.query("SELECT id, kind, title, note FROM learning_path_steps WHERE path_id = ? ORDER BY sort_order, id", p.get("id"))) {
                long sid = ((Number) s.get("id")).longValue();
                out.put("S" + sid, new Cand("S" + sid, "PATH_STEP", sid, (String) s.get("title"), "Bước của lộ trình \"" + p.get("title") + "\"" + (s.get("note") != null ? ": " + s.get("note") : ""), 3, null, null));
            }
        query(out, "C", "COURSE", "SELECT id, title, LEFT(COALESCE(description,''),160) AS info FROM courses c WHERE is_published", "c.title || ' ' || COALESCE(c.description,'')", toks, 3, 4);
        query(out, "D", "DOC", "SELECT id, title, LEFT(COALESCE(description,''),160) AS info FROM documents d WHERE status = 'PUBLISHED'", "d.title || ' ' || COALESCE(d.description,'') || ' ' || COALESCE(d.tags,'')", toks, 4, 1.5);
        query(out, "H", "CHALLENGE", "SELECT id, title, 'Hạn ' || COALESCE(to_char(deadline, 'DD/MM'),'mở') AS info FROM challenges ch WHERE deadline IS NULL OR deadline > NOW()", "ch.title || ' ' || COALESCE(ch.body,'')", toks, 3, 3);
        query(out, "P", "PROJECT", "SELECT id, title, LEFT(COALESCE(description,''),160) AS info FROM projects pr WHERE is_published AND recruiting AND review_status = 'APPROVED' AND COALESCE(leader_user_id, 0) <> " + uid,
                "pr.title || ' ' || COALESCE(pr.description,'') || ' ' || COALESCE(pr.content,'') || ' ' || COALESCE(pr.category,'')", toks, 2, 3);
        query(out, "J", "JOB", "SELECT id, title, company || COALESCE(' · ' || location,'') AS info FROM jobs j WHERE status = 'OPEN'", "j.title || ' ' || COALESCE(j.skills,'') || ' ' || COALESCE(j.description,'')", toks, 2, 1);
        // Mentor đúng kỹ năng
        a = new ArrayList<>();
        sc = scoreSql("COALESCE(m.skills,'') || ' ' || COALESCE(m.bio,'')", toks, a);
        a.add(uid);
        for (var m : Database.query("SELECT * FROM (SELECT m.user_id AS id, u.full_name AS title, COALESCE(m.skills,'') AS info, " + sc + " AS sc FROM mentors m JOIN users u ON u.id = m.user_id WHERE m.active AND u.status = 'ACTIVE' AND m.user_id <> ?) x WHERE sc > 0 ORDER BY sc DESC LIMIT 2", a.toArray())) {
            long id = ((Number) m.get("id")).longValue();
            out.put("M" + id, new Cand("M" + id, "MENTOR", id, "Hỏi mentor " + m.get("title"), "Kỹ năng: " + m.get("info"), 1, null, null));
        }
        // Sự kiện trong thời gian kế hoạch (giữ đúng ngày giờ)
        a = new ArrayList<>();
        sc = scoreSql("e.title || ' ' || COALESCE(e.description,'')", toks, a);
        a.add(today); a.add(until);
        for (var e : Database.query("SELECT * FROM (SELECT e.id, e.title, e.event_date, e.start_time, COALESCE(e.location, CASE WHEN e.is_online THEN 'Trực tuyến' END) AS loc, " + sc + " AS sc FROM events e " +
                "WHERE e.is_open AND e.event_date BETWEEN ? AND ?) x WHERE sc > 0 ORDER BY event_date LIMIT 4", a.toArray())) {
            long id = ((Number) e.get("id")).longValue();
            LocalDate d = LocalDate.parse(String.valueOf(e.get("eventDate")).substring(0, 10));
            out.put("E" + id, new Cand("E" + id, "EVENT", id, (String) e.get("title"), d.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM")) + (e.get("startTime") != null ? " · " + e.get("startTime") : "") +
                    (e.get("loc") != null ? " · " + e.get("loc") : ""), 2, d, (String) e.get("startTime")));
        }
        // Bạn học: người có kế hoạch cùng mục tiêu hoặc kỹ năng khớp
        a = new ArrayList<>();
        String sc1 = scoreSql("COALESCE((SELECT string_agg(pl.goal, ' ') FROM plans pl WHERE pl.user_id = u.id AND pl.status = 'ACTIVE'),'') || ' ' || COALESCE(u.skills_json::text,'')", toks, a);
        a.add(uid);
        for (var b : Database.query("SELECT * FROM (SELECT u.id, u.full_name AS title, COALESCE(u.school,'') AS info, " + sc1 + " AS sc FROM users u WHERE u.status = 'ACTIVE' AND u.id <> ? " +
                "AND u.last_seen_at > NOW() - INTERVAL '30 days') x WHERE sc > 0 ORDER BY sc DESC LIMIT 2", a.toArray())) {
            long id = ((Number) b.get("id")).longValue();
            out.put("B" + id, new Cand("B" + id, "BUDDY", id, "Rủ " + b.get("title") + " học cùng", "Cùng mục tiêu hoặc kỹ năng" + (b.get("info").toString().isEmpty() ? "" : " · " + b.get("info")), 0.5, null, null));
        }
        return out;
    }

    static void query(Map<String, Cand> out, String prefix, String kind, String base, String textExpr, List<String> toks, int limit, double hours) {
        List<Object> a = new ArrayList<>();
        String sc = scoreSql(textExpr, toks, a);
        String alias = base.replaceAll(".* FROM [a-z_]+ ([a-z]+) .*", "$1");
        String sql = base.replaceFirst("SELECT ", "SELECT " + sc + " AS sc, ");
        try {
            for (var r : Database.query("SELECT * FROM (" + sql + ") x WHERE sc > 0 ORDER BY sc DESC LIMIT " + limit, a.toArray())) {
                long id = ((Number) r.get("id")).longValue();
                out.put(prefix + id, new Cand(prefix + id, kind, id, (String) r.get("title"), (String) r.get("info"), hours, null, null));
            }
        } catch (Exception e) { System.err.println("[PLANNER] Bỏ qua " + kind + ": " + e.getMessage() + " " + alias); }
    }

    // ---------------- Lập kế hoạch ----------------

    public record Input(String goal, String level, List<String> slots, Integer hoursPerWeek, LocalDate deadline, String style) {}

    public static long generate(long uid, Input in) {
        LocalDate today = LocalDate.now(zone());
        LocalDate start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        int weeks = in.deadline() == null ? 8 : (int) Math.max(2, Math.min(26, Math.ceil((ChronoUnit.DAYS.between(start, in.deadline()) + 1) / 7.0)));
        List<String> slots = in.slots().isEmpty() ? List.of("T3_TOI", "T5_TOI", "CN_SANG") : in.slots();
        int hpw = in.hoursPerWeek() != null && in.hoursPerWeek() > 0 ? in.hoursPerWeek() : slots.stream().mapToInt(s -> PART_HOURS.getOrDefault(s.split("_")[1], 2)).sum();
        LocalDate until = start.plusWeeks(weeks).minusDays(1);
        Map<String, Cand> cands = candidates(uid, in.goal(), in.level(), until);

        List<Item> items = null;
        String summary = null, engine = "rules";
        List<String[]> phases = null;
        if (AiAssist.on("ai_planner")) {
            try {
                Object[] r = aiPlan(in, weeks, hpw, cands);
                if (r != null) { items = castItems(r[0]); summary = (String) r[1]; phases = castPhases(r[2]); engine = "ai"; }
            } catch (Exception e) { System.err.println("[PLANNER] AI lỗi, dùng quy tắc: " + e.getMessage()); }
        }
        if (items == null || items.isEmpty()) { items = rulePlan(in, weeks, hpw, cands); summary = null; phases = null; engine = "rules"; }
        if (phases == null) phases = defaultPhases(weeks, in.goal());
        if (summary == null || summary.isBlank())
            summary = weeks + " tuần, khoảng " + hpw + " giờ mỗi tuần. " + items.stream().filter(i -> "MILESTONE".equals(i.kind) || "CHALLENGE".equals(i.kind)).count() + " mốc kiểm tra" +
                    (items.stream().anyMatch(i -> "PROJECT".equals(i.kind)) ? ", có làm dự án thật" : "") + ".";

        balance(items, weeks, hpw);
        assignSlots(items, slots, start);
        final List<Item> fin = items;
        final List<String[]> ph = phases;
        final String sum = summary, eng = engine;
        return Database.tx(() -> {
            Database.update("DELETE FROM plans WHERE user_id = ? AND status = 'DRAFT'", uid);
            long pid = Database.insert("INSERT INTO plans(user_id, goal, level, slots, hours_per_week, deadline, learn_style, weeks, start_date, summary, engine) VALUES (?,?,?,?::jsonb,?,?,?,?,?,?,?)",
                    uid, in.goal(), in.level(), Json.M.valueToTree(slots).toString(), hpw, in.deadline(), in.style(), weeks, start, sum, eng);
            int i = 0;
            for (Item it : fin) {
                Database.update("INSERT INTO plan_items(plan_id, week, phase, sort_order, kind, ref_id, title, detail, hours, slot, due_date) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                        pid, it.week, phaseOf(ph, it.week), i++, it.kind, it.refId, cut(it.title, 250), it.detail == null ? null : cut(it.detail, 600), it.hours, it.slot, it.due);
            }
            return pid;
        });
    }

    static final class Item {
        int week; String kind; Long refId; String title; String detail; double hours; String slot; LocalDate due;
        Item(int week, String kind, Long refId, String title, String detail, double hours) { this.week = week; this.kind = kind; this.refId = refId; this.title = title; this.detail = detail; this.hours = hours; }
    }
    @SuppressWarnings("unchecked") static List<Item> castItems(Object o) { return (List<Item>) o; }
    @SuppressWarnings("unchecked") static List<String[]> castPhases(Object o) { return (List<String[]>) o; }

    static String cut(String s, int n) { return s == null ? null : s.length() <= n ? s : s.substring(0, n - 1) + "…"; }

    static List<String[]> defaultPhases(int weeks, String goal) {
        int a = Math.max(1, Math.round(weeks * 0.35f)), b = Math.max(a + 1, Math.round(weeks * 0.75f));
        List<String[]> p = new ArrayList<>();
        p.add(new String[]{"Nền tảng", "1", String.valueOf(a)});
        if (b > a) p.add(new String[]{"Thực hành với dự án", String.valueOf(a + 1), String.valueOf(Math.min(b, weeks))});
        if (weeks > b) p.add(new String[]{"Hoàn thiện và về đích", String.valueOf(b + 1), String.valueOf(weeks)});
        return p;
    }

    static String phaseOf(List<String[]> ph, int week) {
        for (String[] p : ph) if (week >= Integer.parseInt(p[1]) && week <= Integer.parseInt(p[2])) return p[0];
        return ph.isEmpty() ? null : ph.get(ph.size() - 1)[0];
    }

    /** Kế hoạch theo quy tắc: học trước, dự án giữa kỳ, mốc kiểm tra, về đích cuối kỳ. */
    static List<Item> rulePlan(Input in, int weeks, int hpw, Map<String, Cand> cands) {
        List<Item> items = new ArrayList<>();
        double[] load = new double[weeks + 1];
        List<Cand> learn = new ArrayList<>();
        for (Cand c : cands.values()) if (Set.of("PATH_STEP", "COURSE", "DOC").contains(c.kind())) learn.add(c);
        if (learn.isEmpty()) {
            learn.add(new Cand("F1", "FIND", 0, "Tìm tài liệu nhập môn về " + cut(in.goal(), 80), "Web chưa có lộ trình cho mục tiêu này. Gợi ý: hỏi trên Bảng tin cộng đồng hoặc đặt lịch mentor.", 3, null, null));
            learn.add(new Cand("F2", "SELF", 0, "Học và ghi chép kiến thức cốt lõi", "Tự học theo tài liệu đã tìm", 3, null, null));
        }
        int projWeek = Math.max(2, (int) Math.ceil(weeks * 0.45));
        int learnUntil = Math.max(1, projWeek);
        for (Cand c : learn) {
            int w = 1;
            while (w < weeks && load[w] + c.hours() > hpw) w++;
            if (w > learnUntil && w < weeks) { /* còn chỗ thì vẫn xếp tiếp */ }
            items.add(new Item(w, c.kind(), c.refId() == 0 ? null : c.refId(), c.title(), c.info(), c.hours()));
            load[w] += c.hours();
        }
        for (Cand c : cands.values()) if ("EVENT".equals(c.kind())) {
            int w = (int) Math.min(weeks, Math.max(1, ChronoUnit.WEEKS.between(LocalDate.now(zone()).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), c.date()) + 1));
            Item it = new Item(w, "EVENT", c.refId(), c.title(), c.info(), c.hours());
            it.due = c.date(); it.slot = c.info().split(" · ")[0] + (c.time() != null ? " " + c.time() : "");
            items.add(it); load[w] += c.hours();
        }
        List<Cand> ch = cands.values().stream().filter(c -> "CHALLENGE".equals(c.kind())).toList();
        int[] mWeeks = {Math.max(2, weeks / 3), Math.max(3, weeks * 2 / 3)};
        for (int i = 0; i < Math.min(ch.size(), 2); i++) items.add(new Item(Math.min(weeks, mWeeks[i]), "CHALLENGE", ch.get(i).refId(), ch.get(i).title(), "Mốc kiểm tra · " + ch.get(i).info(), 3));
        if (ch.isEmpty() && weeks >= 4) items.add(new Item(Math.max(2, weeks / 2), "MILESTONE", null, "Tự kiểm tra: làm một bài tập nhỏ với kiến thức đã học", "Mốc giữa kỳ", 2));
        cands.values().stream().filter(c -> "BUDDY".equals(c.kind())).findFirst().ifPresent(c -> items.add(new Item(1, "BUDDY", c.refId(), c.title(), c.info(), 0.5)));
        cands.values().stream().filter(c -> "MENTOR".equals(c.kind())).findFirst().ifPresent(c -> items.add(new Item(Math.max(2, weeks / 2), "MENTOR", c.refId(), c.title(), "Xem lại bài, hỏi hướng đi · " + c.info(), 1)));
        var proj = cands.values().stream().filter(c -> "PROJECT".equals(c.kind())).findFirst();
        if (proj.isPresent()) {
            items.add(new Item(projWeek, "PROJECT", proj.get().refId(), "Xin tham gia dự án \"" + proj.get().title() + "\"", proj.get().info(), 1));
            for (int w = projWeek + 1; w <= Math.max(projWeek + 1, weeks - 1) && w <= weeks; w++) items.add(new Item(w, "SELF", null, "Làm phần việc trong dự án \"" + cut(proj.get().title(), 60) + "\"", null, 3));
        } else if (weeks >= 3) {
            for (int w = projWeek; w <= weeks - 1; w++) items.add(new Item(w, "SELF", null, "Làm sản phẩm thực hành cho mục tiêu", "Áp dụng kiến thức vào một sản phẩm nhỏ có thể đưa lên portfolio", 3));
        }
        cands.values().stream().filter(c -> "JOB".equals(c.kind())).findFirst().ifPresent(c -> items.add(new Item(Math.max(1, weeks - 1), "JOB", c.refId(), "Xem và ứng tuyển: " + c.title(), c.info(), 1)));
        items.add(new Item(weeks, "MILESTONE", null, "Về đích: đưa sản phẩm lên portfolio, cập nhật CV", "Bật portfolio ở Tài khoản › Bạn học & portfolio", 2));
        items.sort((x, y) -> x.week != y.week ? x.week - y.week : 0);
        return items;
    }

    /** Nhờ AI xếp kế hoạch, chỉ từ danh sách tài nguyên (mã) đã cho. */
    static Object[] aiPlan(Input in, int weeks, int hpw, Map<String, Cand> cands) {
        StringBuilder res = new StringBuilder();
        for (Cand c : cands.values()) res.append(c.code()).append(" | ").append(KIND.get(c.kind())).append(" | ").append(c.title()).append(" | ").append(cut(c.info(), 140))
                .append(c.date() != null ? " | NGÀY CỐ ĐỊNH" : "").append(" | ~").append(c.hours()).append("h\n");
        String sys = "Bạn là AI Planner của cộng đồng sinh viên Meta-mind-crew. Lập kế hoạch học theo tuần, thực tế, không quá tải.\n" +
                "QUY TẮC: chỉ dùng tài nguyên trong danh sách (ghi đúng mã). Việc không có trong danh sách thì dùng mã SELF (tự làm) hoặc FIND (cần tự tìm tài liệu) và ghi rõ. " +
                "Mỗi tuần tổng giờ không vượt quá " + hpw + " giờ. Sự kiện có NGÀY CỐ ĐỊNH giữ nguyên (máy chủ tự xếp đúng tuần). " +
                "Thứ tự: nền tảng trước, thực hành/dự án giữa kỳ, có 2–3 mốc kiểm tra (MILESTONE hoặc thử thách), tuần cuối là về đích (sản phẩm cho portfolio). Tiếng Việt, không emoji.\n" +
                "TRẢ VỀ JSON: {\"summary\":\"1-2 câu\",\"phases\":[{\"name\":\"...\",\"from\":1,\"to\":4}],\"items\":[{\"week\":1,\"code\":\"S12|SELF|FIND|MILESTONE\",\"title\":\"việc cụ thể\",\"hours\":2,\"note\":\"ghi chú ngắn\"}]}";
        String user = "Mục tiêu: " + in.goal() + "\nTrình độ: " + (in.level() == null ? "không nói" : in.level()) + "\nSố tuần: " + weeks + "\nGiờ mỗi tuần: " + hpw +
                "\nThích học: " + (in.style() == null ? "không nói" : in.style()) + "\nTÀI NGUYÊN CÓ TRÊN WEB (mã | loại | tên | thông tin):\n" + (res.length() == 0 ? "(không có)\n" : res);
        String raw = AiAssist.text(sys, user, null, "planner", 1800, true);
        if (raw == null) return null;
        JsonNode j = Json.parse(AiService.extractJson(raw));
        List<Item> items = new ArrayList<>();
        Set<String> usedCodes = new HashSet<>();
        for (JsonNode it : j.path("items")) {
            int w = Math.max(1, Math.min(weeks, it.path("week").asInt(1)));
            String code = it.path("code").asText("SELF").trim().toUpperCase(Locale.ROOT);
            double h = Math.max(0.5, Math.min(12, it.path("hours").asDouble(2)));
            String title = it.path("title").asText("").trim(), note = it.path("note").asText("").trim();
            Cand c = cands.get(code);
            if (c != null) {
                if (!usedCodes.add(code) && !"PROJECT".equals(c.kind())) continue;
                Item x = new Item(w, c.kind(), c.refId(), title.isEmpty() ? c.title() : title, note.isEmpty() ? c.info() : note, h);
                if (c.date() != null) {
                    x.week = (int) Math.min(weeks, Math.max(1, ChronoUnit.WEEKS.between(LocalDate.now(zone()).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), c.date()) + 1));
                    x.due = c.date(); x.slot = c.info().split(" · ")[0] + (c.time() != null ? " " + c.time() : "");
                }
                items.add(x);
            } else if (!title.isEmpty()) {
                String kind = code.equals("FIND") ? "FIND" : code.equals("MILESTONE") ? "MILESTONE" : "SELF";
                items.add(new Item(w, kind, null, title, note.isEmpty() ? null : note, h));
            }
            if (items.size() >= 60) break;
        }
        if (items.size() < 3) return null;
        List<String[]> ph = new ArrayList<>();
        for (JsonNode p : j.path("phases")) {
            int f = Math.max(1, p.path("from").asInt(1)), t = Math.min(weeks, p.path("to").asInt(weeks));
            if (!p.path("name").asText("").isBlank() && t >= f) ph.add(new String[]{cut(p.path("name").asText().trim(), 100), String.valueOf(f), String.valueOf(t)});
        }
        items.sort((x, y) -> x.week - y.week);
        return new Object[]{items, cut(j.path("summary").asText(""), 400), ph.isEmpty() ? null : ph};
    }

    /** Cân giờ: tuần nào vượt giờ rảnh thì đẩy việc (trừ sự kiện, mốc về đích) sang tuần sau còn chỗ; hết chỗ thì bỏ bớt việc tự làm lặp lại. */
    static void balance(List<Item> items, int weeks, int hpw) {
        for (int w = 1; w <= weeks; w++) {
            final int fw = w;
            double load = items.stream().filter(i -> i.week == fw).mapToDouble(i -> i.hours).sum();
            if (load <= hpw + 0.01) continue;
            List<Item> movable = new ArrayList<>();
            for (Item i : items) if (i.week == w && i.due == null && !("MILESTONE".equals(i.kind) && i.week == weeks)) movable.add(i);
            // dời việc sau cùng trước (giữ thứ tự học)
            for (int k = movable.size() - 1; k >= 0 && load > hpw + 0.01; k--) {
                Item it = movable.get(k);
                int target = -1;
                for (int t = w + 1; t <= weeks; t++) {
                    final int ft = t;
                    double tl = items.stream().filter(i -> i.week == ft).mapToDouble(i -> i.hours).sum();
                    if (tl + it.hours <= hpw + 0.01) { target = t; break; }
                }
                if (target > 0) { it.week = target; load -= it.hours; }
            }
        }
        // còn quá tải: bỏ bớt các việc tự làm lặp lại (giữ ít nhất 1 mỗi loại)
        for (int w = weeks; w >= 1; w--) {
            final int fw = w;
            double load = items.stream().filter(i -> i.week == fw).mapToDouble(i -> i.hours).sum();
            var it = items.iterator();
            while (load > hpw + 0.01 && it.hasNext()) {
                Item x = it.next();
                if (x.week == w && "SELF".equals(x.kind) && x.title.startsWith("Làm ") && items.stream().filter(y -> y != x && y.title.equals(x.title)).count() > 0) { load -= x.hours; it.remove(); }
            }
            if (load > hpw + 0.01) for (Item x : items) if (x.week == w && x.due == null && x.hours > 1 && load > hpw + 0.01) { double cut = Math.min(x.hours - 1, load - hpw); x.hours -= cut; load -= cut; }
        }
        items.sort((x, y) -> x.week - y.week);
    }

    /** Gán buổi học (Tối thứ 3…) và ngày cụ thể cho từng việc trong tuần của nó. */
    static void assignSlots(List<Item> items, List<String> slots, LocalDate start) {
        Map<Integer, Integer> cursor = new HashMap<>();
        for (Item it : items) {
            if (it.due != null) continue;
            int k = cursor.merge(it.week, 1, Integer::sum) - 1;
            List<String> use = slots;
            if (it.week == 1) {   // tuần đầu: bỏ các buổi đã qua
                LocalDate today = LocalDate.now(zone());
                List<String> left = slots.stream().filter(x -> !start.plusDays(DAY_IDX.getOrDefault(x.split("_")[0], 6)).isBefore(today)).toList();
                if (!left.isEmpty()) use = left;
            }
            String s = use.get(k % use.size());
            it.slot = slotLabel(s);
            it.due = start.plusWeeks(it.week - 1).plusDays(DAY_IDX.getOrDefault(s.split("_")[0], 6));
        }
    }

    // ---------------- Tiến độ, dời lịch ----------------

    public static int currentWeek(Map<String, Object> plan) {
        LocalDate start = LocalDate.parse(String.valueOf(plan.get("startDate")).substring(0, 10));
        return (int) Math.max(1, ChronoUnit.WEEKS.between(start, LocalDate.now(zone())) + 1);
    }

    public static Map<String, Object> stats(Map<String, Object> plan) {
        long pid = ((Number) plan.get("id")).longValue();
        Map<String, Object> s = Database.queryOne("SELECT COALESCE(SUM(hours) FILTER (WHERE status <> 'SKIPPED'),0) AS total, COALESCE(SUM(hours) FILTER (WHERE status = 'DONE'),0) AS done, " +
                "COUNT(*) FILTER (WHERE status = 'DONE') AS done_items, COUNT(*) FILTER (WHERE status <> 'SKIPPED') AS items, MAX(stuck_at) FILTER (WHERE status = 'TODO') AS stuck_at, MAX(done_at) AS last_done FROM plan_items WHERE plan_id = ?", pid);
        double total = ((Number) s.get("total")).doubleValue(), done = ((Number) s.get("done")).doubleValue();
        int cw = currentWeek(plan), weeks = ((Number) plan.get("weeks")).intValue();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("percent", total == 0 ? 0 : (int) Math.round(done * 100 / total));
        out.put("week", Math.min(cw, weeks));
        out.put("weeks", weeks);
        out.put("doneItems", s.get("doneItems"));
        out.put("items", s.get("items"));
        out.put("hoursDone", done);
        out.put("hoursTotal", total);
        LocalDate start = LocalDate.parse(String.valueOf(plan.get("startDate")).substring(0, 10));
        double elapsed = Math.max(1, ChronoUnit.DAYS.between(start, LocalDate.now(zone())) / 7.0);
        if (done > 0 && total > done) {
            double pace = done / elapsed;
            out.put("forecast", LocalDate.now(zone()).plusDays((long) Math.ceil((total - done) / pace * 7)).toString());
        } else if (total > 0 && done >= total) out.put("forecast", LocalDate.now(zone()).toString());
        out.put("endDate", start.plusWeeks(weeks).minusDays(1).toString());
        out.put("stuckAt", s.get("stuckAt"));
        out.put("lastDone", s.get("lastDone"));
        // chuỗi ngày có tick xong
        int streak = 0;
        Set<String> days = new HashSet<>();
        for (var r : Database.query("SELECT DISTINCT (done_at AT TIME ZONE ?)::date::text AS d FROM plan_items WHERE plan_id = ? AND done_at > NOW() - INTERVAL '60 days'", zone().getId(), pid)) days.add((String) r.get("d"));
        LocalDate d = LocalDate.now(zone());
        if (!days.contains(d.toString())) d = d.minusDays(1);
        while (days.contains(d.toString())) { streak++; d = d.minusDays(1); }
        out.put("streak", streak);
        return out;
    }

    /** Dời các việc chưa xong của những tuần đã qua (hoặc tuần được báo bận) sang các tuần tới, không vượt giờ mỗi tuần. */
    public static int replan(long pid, Integer busyWeek) {
        Map<String, Object> p = Database.queryOne("SELECT * FROM plans WHERE id = ?", pid);
        if (p == null || !"ACTIVE".equals(p.get("status"))) return 0;
        int cw = currentWeek(p), weeks = ((Number) p.get("weeks")).intValue(), hpw = ((Number) p.get("hoursPerWeek")).intValue();
        int fromWeek = busyWeek != null ? busyWeek + 1 : cw;
        List<Map<String, Object>> move = busyWeek != null
                ? Database.query("SELECT id, hours FROM plan_items WHERE plan_id = ? AND status = 'TODO' AND kind <> 'EVENT' AND week = ? ORDER BY sort_order", pid, busyWeek)
                : Database.query("SELECT id, hours FROM plan_items WHERE plan_id = ? AND status = 'TODO' AND kind <> 'EVENT' AND week < ? ORDER BY week, sort_order", pid, cw);
        if (move.isEmpty() || (busyWeek == null && move.size() < 2)) return 0;
        Map<Integer, Double> load = new HashMap<>();
        for (var r : Database.query("SELECT week, SUM(hours) AS h FROM plan_items WHERE plan_id = ? AND status = 'TODO' AND week >= ? GROUP BY week", pid, fromWeek)) load.put(((Number) r.get("week")).intValue(), ((Number) r.get("h")).doubleValue());
        if (busyWeek != null) load.remove(busyWeek);
        int maxWeek = weeks;
        List<String> slots = new ArrayList<>();
        if (p.get("slots") instanceof JsonNode sl) for (JsonNode x : sl) slots.add(x.asText());
        if (slots.isEmpty()) slots = List.of("T3_TOI", "T5_TOI", "CN_SANG");
        LocalDate start = LocalDate.parse(String.valueOf(p.get("startDate")).substring(0, 10));
        // tuần đầu sau khi bận/trễ nhẹ hơn: chỉ dùng 85% giờ
        int w = fromWeek;
        for (var m : move) {
            double h = ((Number) m.get("hours")).doubleValue();
            while (load.getOrDefault(w, 0.0) + h > (w == fromWeek ? hpw * 0.85 : hpw) && load.getOrDefault(w, 0.0) > 0) w++;
            load.merge(w, h, Double::sum);
            maxWeek = Math.max(maxWeek, w);
            String s = slots.get((int) (load.get(w) / 2) % slots.size());
            Database.update("UPDATE plan_items SET week = ?, slot = ?, due_date = ? WHERE id = ?", w, slotLabel(s), start.plusWeeks(w - 1).plusDays(DAY_IDX.getOrDefault(s.split("_")[0], 6)), m.get("id"));
        }
        String note = (busyWeek != null ? "Tuần " + busyWeek + " bận: " : "Còn " + move.size() + " việc của tuần trước chưa xong: ") + "đã dời " + move.size() + " việc sang tuần " + fromWeek +
                (maxWeek > fromWeek ? "–" + maxWeek : "") + (maxWeek > weeks ? ", kế hoạch kéo dài thêm " + (maxWeek - weeks) + " tuần" : ", vẫn kịp hạn") + ".";
        Database.update("UPDATE plans SET weeks = ?, replan_note = ?, replanned_at = NOW() WHERE id = ?", maxWeek, note, pid);
        return move.size();
    }

    // ---------------- Việc xong, đồng bộ lộ trình ----------------

    public static void setDone(long itemId, long uid, boolean done) {
        Map<String, Object> it = Database.queryOne("SELECT i.id, i.kind, i.ref_id, i.plan_id FROM plan_items i JOIN plans p ON p.id = i.plan_id WHERE i.id = ? AND p.user_id = ?", itemId, uid);
        if (it == null) throw ApiException.notFound("việc");
        Database.update("UPDATE plan_items SET status = ?, done_at = ?, stuck_at = NULL WHERE id = ?", done ? "DONE" : "TODO", done ? java.time.OffsetDateTime.now() : null, itemId);
        if ("PATH_STEP".equals(it.get("kind")) && it.get("refId") != null) {
            if (done) Database.update("INSERT INTO learning_path_progress(user_id, step_id) VALUES (?,?) ON CONFLICT DO NOTHING", uid, it.get("refId"));
            else Database.update("DELETE FROM learning_path_progress WHERE user_id = ? AND step_id = ?", uid, it.get("refId"));
        }
        if (done) checkFinished(((Number) it.get("planId")).longValue());
    }

    /** Gọi khi thành viên tick bước lộ trình ở trang Lộ trình: tick luôn việc tương ứng trong kế hoạch. */
    public static void syncPathStep(long uid, long stepId, boolean done) {
        Database.update("UPDATE plan_items i SET status = ?, done_at = ? FROM plans p WHERE p.id = i.plan_id AND p.user_id = ? AND p.status = 'ACTIVE' AND i.kind = 'PATH_STEP' AND i.ref_id = ?",
                done ? "DONE" : "TODO", done ? java.time.OffsetDateTime.now() : null, uid, stepId);
    }

    static void checkFinished(long pid) {
        if (Database.count("SELECT COUNT(*) FROM plan_items WHERE plan_id = ? AND status = 'TODO'", pid) > 0) return;
        Map<String, Object> p = Database.queryOne("SELECT user_id, goal, status FROM plans WHERE id = ?", pid);
        if (p == null || !"ACTIVE".equals(p.get("status"))) return;
        Database.update("UPDATE plans SET status = 'DONE', finished_at = NOW() WHERE id = ?", pid);
        NotificationService.notify(((Number) p.get("userId")).longValue(), "SYSTEM", "Hoàn thành kế hoạch \"" + cut((String) p.get("goal"), 80) + "\"",
                "Chúc mừng! Kế hoạch đã được ghi vào portfolio. Lập kế hoạch tiếp theo ở trang Kế hoạch của tôi.", "ke-hoach.html", null);
    }

    // ---------------- Lịch tự động ----------------

    /** Gọi mỗi 15 phút: 3:00 dời lịch tự động, 19:00 nhắc việc ngày mai, Chủ nhật 8:00 nhìn lại tuần. */
    public static void tick() {
        ZonedDateTime now = ZonedDateTime.now(zone());
        if (now.getMinute() >= 15) return;
        if (!SettingsService.flag("planner_enabled", true)) return;
        if (now.getHour() == 3) for (var p : Database.query("SELECT id, user_id FROM plans WHERE status = 'ACTIVE'")) {
            try {
                int n = replan(((Number) p.get("id")).longValue(), null);
                if (n > 0) NotificationService.webOnly(((Number) p.get("userId")).longValue(), "SYSTEM", "AI đã dời " + n + " việc trong kế hoạch", "Các việc tuần trước chưa xong được chuyển sang tuần này và tuần sau, không dồn quá giờ rảnh.", "ke-hoach.html", null);
            } catch (Exception e) { System.err.println("[PLANNER] replan: " + e.getMessage()); }
        }
        if (now.getHour() == 19) remindTomorrow();
        if (now.getDayOfWeek() == DayOfWeek.SUNDAY && now.getHour() == 8) weeklyReviews();
        try { PlannerAuto.tick(now); } catch (Exception e) { System.err.println("[PLANNER] tự động: " + e.getMessage()); }
    }

    static void remindTomorrow() {
        LocalDate tm = LocalDate.now(zone()).plusDays(1);
        Map<Long, List<String>> byUser = new LinkedHashMap<>();
        for (var r : Database.query("SELECT p.user_id, i.title, i.slot FROM plan_items i JOIN plans p ON p.id = i.plan_id WHERE p.status = 'ACTIVE' AND i.status = 'TODO' AND i.due_date = ? ORDER BY i.sort_order", tm))
            byUser.computeIfAbsent(((Number) r.get("userId")).longValue(), k -> new ArrayList<>()).add(r.get("title") + (r.get("slot") != null ? " (" + r.get("slot") + ")" : ""));
        byUser.forEach((uid, list) -> NotificationService.notify(uid, "SYSTEM", "Ngày mai trong kế hoạch: " + list.size() + " việc", "• " + String.join("\n• ", list), "ke-hoach.html", null));
    }

    static void weeklyReviews() {
        for (var p : Database.query("SELECT * FROM plans WHERE status = 'ACTIVE'")) {
            try {
                long pid = ((Number) p.get("id")).longValue();
                int week = currentWeek(p);
                if (Database.count("SELECT COUNT(*) FROM plan_reviews WHERE plan_id = ? AND week = ?", pid, week) > 0) continue;
                String text = review(p, week);
                Database.update("INSERT INTO plan_reviews(plan_id, week, text) VALUES (?,?,?) ON CONFLICT DO NOTHING", pid, week, text);
                NotificationService.notify(((Number) p.get("userId")).longValue(), "SYSTEM", "Nhìn lại tuần " + week + " của kế hoạch", text, "ke-hoach.html", null);
            } catch (Exception e) { System.err.println("[PLANNER] review: " + e.getMessage()); }
        }
    }

    public static String review(Map<String, Object> p, int week) {
        long pid = ((Number) p.get("id")).longValue();
        Map<String, Object> w = Database.queryOne("SELECT COUNT(*) FILTER (WHERE status = 'DONE') AS done, COUNT(*) FILTER (WHERE status <> 'SKIPPED') AS total, " +
                "COALESCE(SUM(hours) FILTER (WHERE status = 'DONE'),0) AS hours FROM plan_items WHERE plan_id = ? AND week = ?", pid, week);
        List<String> next = new ArrayList<>();
        for (var r : Database.query("SELECT title FROM plan_items WHERE plan_id = ? AND week = ? AND status = 'TODO' ORDER BY sort_order LIMIT 4", pid, week + 1)) next.add((String) r.get("title"));
        String base = "Tuần " + week + ": xong " + w.get("done") + "/" + w.get("total") + " việc, học " + w.get("hours") + " giờ.";
        if (AiAssist.on("ai_planner")) {
            try {
                String t = AiAssist.text("Bạn là AI Planner. Viết lời nhìn lại tuần học 2–3 câu tiếng Việt, thân thiện, cụ thể, không emoji, không bịa số liệu: nhận xét, việc tuần tới, một lời khuyên.",
                        "Mục tiêu: " + p.get("goal") + ". " + base + " Việc tuần tới: " + String.join("; ", next), null, "planner_review", 220, false);
                if (t != null && !t.isBlank()) return t.trim();
            } catch (Exception ignored) { }
        }
        return base + (next.isEmpty() ? " Tuần tới không có việc mới, bạn ôn lại phần đã học nhé." : " Tuần tới: " + String.join("; ", next) + ".");
    }
}
