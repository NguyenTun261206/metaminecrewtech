package vn.metamindcrew.service;

import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Danh mục trường đại học, học viện, cao đẳng ở Việt Nam.
 * <p>Mọi cột "trường" (users, members, candidates, event_registrations, applications, leader_nominations) đều đi qua
 * trigger mmc_school_canon trong CSDL: tên gõ khác dấu, khác hoa thường, viết tắt (ĐH, CĐ, TP.HCM), mã trường (BKA)
 * hay tên viết tắt (HUST, NEU) đều được đưa về đúng một tên. Tên lạ được ghi vào danh mục ở trạng thái CHỜ DUYỆT để
 * Admin duyệt hoặc gộp vào trường đúng.</p>
 */
public final class SchoolService {
    private SchoolService() {}

    /** Bảng/cột có tên trường (để gộp trường, đếm số người dùng). */
    static final String[][] COLUMNS = {
            {"users", "school"}, {"members", "school"}, {"candidates", "school"},
            {"event_registrations", "school"}, {"applications", "school"}, {"leader_nominations", "nominee_school"}};

    static String cleanName(String n) {
        String s = n.trim().replaceAll("\\s+", " ").replaceAll("\\(\\s+", "(").replaceAll("\\s+\\)", ")")
                .replace("Đại Học", "Đại học").replace("Cao Đẳng", "Cao đẳng").replace("Học Viện", "Học viện").replace("Học Viên", "Học viện")
                .replace("Trường Sĩ Quan", "Trường Sĩ quan").replace("Trường Sĩ  Quan", "Trường Sĩ quan").replace("Phân Hiệu", "Phân hiệu")
                .replace("Phân viện", "Phân viện").replace("ĐH ", "Đại học ").replace("Viện Đại học", "Viện Đại học");
        s = s.replaceAll("\\s*–\\s*", " – ").replaceAll("\\s+-\\s*", " - ");
        return s;
    }

    static String kind(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.contains("cao đẳng") && !n.contains("đại học")) return "CD";
        if (n.startsWith("học viện") || n.startsWith("nhạc viện")) return "HV";
        if (n.contains("đại học") || n.contains("trường sĩ quan") || n.startsWith("khoa ") || n.startsWith("viện")) return "DH";
        return "KHAC";
    }

    /** Nạp danh mục lần đầu (khi chưa có trường ACTIVE nào) rồi chuẩn hóa toàn bộ dữ liệu cũ. */
    public static void seed() {
        try {
            if (Database.count("SELECT COUNT(*) FROM schools WHERE status = 'ACTIVE' AND created_by IS NULL AND code IS NOT NULL") > 0) return;
            int n = 0;
            try (InputStream in = SchoolService.class.getResourceAsStream("/db/schools.txt")) {
                if (in == null) return;
                BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                String line;
                while ((line = br.readLine()) != null) {
                    String[] p = line.split("\\|", -1);
                    if (p.length < 3 || p[1].isBlank()) continue;
                    String name = cleanName(p[1]);
                    n += Database.update("INSERT INTO schools(code, name, short_names, province, kind, status) VALUES (?,?,?,?,?, 'ACTIVE') " +
                                    "ON CONFLICT (name_key) DO UPDATE SET status = 'ACTIVE', code = COALESCE(EXCLUDED.code, schools.code), " +
                                    "short_names = COALESCE(EXCLUDED.short_names, schools.short_names), province = EXCLUDED.province, kind = EXCLUDED.kind",
                            p[0].isBlank() ? null : p[0].trim(), name, p.length > 3 && !p[3].isBlank() ? p[3].trim() : null, p[2].trim(), kind(name));
                }
            }
            recomputeAliases();
            int fixed = normalizeExisting();
            System.out.println("[MMC] Đã nạp " + n + " trường vào danh mục, chuẩn hóa " + fixed + " dòng dữ liệu cũ.");
        } catch (Exception e) {
            System.err.println("[MMC] Không nạp được danh mục trường: " + e.getMessage());
        }
    }

    /** Chạy lại trigger trên dữ liệu đang có: đưa tên trường cũ về tên chuẩn. */
    public static int normalizeExisting() {
        int n = 0;
        for (String[] c : COLUMNS) {
            n += Database.update("UPDATE " + c[0] + " SET " + c[1] + " = " + c[1] + " WHERE " + c[1] + " IS NOT NULL AND " + c[1] + " <> ''");
        }
        return n;
    }

    /** Viết tắt chỉ dùng để khớp khi không trùng giữa hai trường (TLU vừa là Thăng Long vừa là Thủy Lợi thì bỏ). */
    public static void recomputeAliases() {
        List<Map<String, Object>> rows = Database.query("SELECT id, code, short_names FROM schools WHERE status = 'ACTIVE'");
        Map<Long, Set<String>> cand = new HashMap<>();
        Map<String, Integer> count = new HashMap<>();
        Set<String> codes = new HashSet<>();
        for (var r : rows) if (r.get("code") != null) codes.add(String.valueOf(r.get("code")).toLowerCase(Locale.ROOT));
        for (var r : rows) {
            Set<String> a = new LinkedHashSet<>();
            String sn = (String) r.get("shortNames");
            if (sn != null) {
                String whole = AiService.norm(sn).replaceAll("[^a-z0-9]", "");
                if (whole.length() >= 3) a.add(whole);
                for (String tok : sn.split("[\\s/,;–-]+")) {
                    if (tok.matches("[A-ZĐ0-9][A-Za-zĐ0-9]{1,15}") && tok.chars().filter(Character::isUpperCase).count() >= 2) {
                        String t = AiService.norm(tok).replaceAll("[^a-z0-9]", "");
                        if (t.length() >= 3) a.add(t);
                    }
                }
            }
            long id = ((Number) r.get("id")).longValue();
            cand.put(id, a);
            for (String x : a) count.merge(x, 1, Integer::sum);
        }
        for (var e : cand.entrySet()) {
            List<String> keep = new ArrayList<>();
            for (String x : e.getValue()) if (count.get(x) == 1 && !codes.contains(x)) keep.add(x);
            Database.update("UPDATE schools SET alias_keys = ?::text[] WHERE id = ?", "{" + String.join(",", keep) + "}", e.getKey());
        }
    }

    // Viết tắt hay gõ khi tìm (chỉ dùng cho ô tìm kiếm)
    static final Map<String, String> SEARCH_EXPAND = Map.ofEntries(
            Map.entry("bk", "bach khoa"), Map.entry("bkhn", "bach khoa ha noi"), Map.entry("sp", "su pham"), Map.entry("spkt", "su pham ky thuat"),
            Map.entry("ktqd", "kinh te quoc dan"), Map.entry("kt", "kinh te"), Map.entry("cn", "cong nghe"), Map.entry("cnc", "cong nghe cao"),
            Map.entry("gtvt", "giao thong van tai"), Map.entry("nt", "ngoai thuong"), Map.entry("ngthuong", "ngoai thuong"),
            Map.entry("tm", "thuong mai"), Map.entry("yd", "y duoc"), Map.entry("khtn", "khoa hoc tu nhien"), Map.entry("khxhnv", "khoa hoc xa hoi nhan van"),
            Map.entry("bcvt", "buu chinh vien thong"), Map.entry("cntt", "cong nghe thong tin"), Map.entry("qg", "quoc gia"), Map.entry("hcm", "tphcm"),
            Map.entry("dn", "da nang"), Map.entry("ct", "can tho"), Map.entry("tn", "thai nguyen"), Map.entry("hp", "hai phong"));

    public static List<Map<String, Object>> search(String q, String province, int limit) {
        String key = q == null ? "" : String.valueOf(Database.queryOne("SELECT mmc_school_key(?) AS k", q).get("k"));
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder("status = 'ACTIVE'");
        if (province != null && !province.isBlank()) { where.append(" AND province = ?"); args.add(province); }
        String compact = key.replace(" ", "");
        StringBuilder order = new StringBuilder();
        if (!key.isBlank()) {
            StringBuilder tok = new StringBuilder();
            for (String t : key.split(" ")) {
                String e = SEARCH_EXPAND.getOrDefault(t, t);
                tok.append(" AND name_key LIKE ?");
                args.add("%" + e + "%");
            }
            where.append(" AND ((TRUE").append(tok).append(") OR lower(code) LIKE ? OR EXISTS (SELECT 1 FROM unnest(alias_keys) a WHERE a LIKE ?)")
                 .append(" OR (' ' || lower(regexp_replace(coalesce(short_names, ''), '[^A-Za-z0-9]+', ' ', 'g')) || ' ') LIKE ?)");
            args.add(compact + "%");
            args.add(compact + "%");
            args.add("% " + compact + "%");
            order.append("(lower(code) = ? OR ? = ANY(alias_keys)) DESC, (name_key = ?) DESC, (name_key LIKE ?) DESC, ");
            args.add(compact); args.add(compact); args.add(key); args.add(key + "%");
        }
        order.append("CASE kind WHEN 'DH' THEN 0 WHEN 'HV' THEN 1 WHEN 'CD' THEN 2 ELSE 3 END, length(name), name");
        args.add(Math.max(1, Math.min(50, limit)));
        return Database.query("SELECT id, code, name, short_names, province, kind FROM schools WHERE " + where + " ORDER BY " + order + " LIMIT ?", args.toArray());
    }

    /** Tên chuẩn cho chuỗi gõ vào (không ghi gì), kèm vài gợi ý gần giống khi chưa khớp. */
    public static Map<String, Object> resolve(String name) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> hit = Database.queryOne("SELECT s.name, s.status FROM schools s WHERE s.name = mmc_school_find(?)", name);
        out.put("match", hit == null ? null : hit.get("name"));
        out.put("pending", hit != null && "PENDING".equals(hit.get("status")));
        if (hit == null || "PENDING".equals(hit.get("status"))) {
            List<Map<String, Object>> sug = search(name, null, 4);
            if (sug.isEmpty()) {
                // Gần giống theo từng từ (gõ thiếu/sai một chữ): lấy các trường chung nhiều từ nhất
                sug = Database.query("WITH q AS (SELECT unnest(string_to_array(mmc_school_key(?), ' ')) AS w) " +
                        "SELECT s.id, s.code, s.name, s.short_names, s.province, s.kind, COUNT(*) AS hits FROM schools s JOIN q ON length(q.w) >= 2 AND (' ' || s.name_key || ' ') LIKE '% ' || q.w || ' %' " +
                        "WHERE s.status = 'ACTIVE' AND q.w NOT IN ('dai','hoc','cao','dang','truong','vien') GROUP BY s.id ORDER BY hits DESC, length(s.name) LIMIT 4", name);
            }
            out.put("suggestions", sug);
        }
        return out;
    }

    // ---------------- Quản trị ----------------

    static final String USAGE = "(SELECT school AS s FROM users UNION ALL SELECT school FROM members UNION ALL SELECT school FROM candidates " +
            "UNION ALL SELECT school FROM event_registrations UNION ALL SELECT school FROM applications UNION ALL SELECT nominee_school FROM leader_nominations)";

    public static Map<String, Object> adminList(String status, String q, String province, int page) {
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder("TRUE");
        if (status != null && !status.isBlank() && !"ALL".equals(status)) { where.append(" AND sc.status = ?"); args.add(status); }
        if (province != null && !province.isBlank()) { where.append(" AND sc.province = ?"); args.add(province); }
        String exact = "";
        if (q != null && !q.isBlank()) {
            String key = String.valueOf(Database.queryOne("SELECT mmc_school_key(?) AS k", q).get("k"));
            exact = key;
            for (String t : key.split(" ")) { if (t.isBlank()) continue; where.append(" AND (sc.name_key LIKE ? OR lower(coalesce(sc.code,'')) = ? OR ? = ANY(sc.alias_keys))"); args.add("%" + t + "%"); args.add(t); args.add(t); }
        }
        long total = Database.count("SELECT COUNT(*) FROM schools sc WHERE " + where, args.toArray());
        List<Object> a2 = new ArrayList<>(args);
        a2.add(exact);
        a2.add((Math.max(1, page) - 1) * 50);
        List<Map<String, Object>> rows = Database.query("SELECT sc.id, sc.code, sc.name, sc.short_names, sc.province, sc.kind, sc.status, sc.alias_keys, sc.created_at, " +
                "(SELECT COUNT(*) FROM " + USAGE + " u WHERE u.s = sc.name) AS used FROM schools sc WHERE " + where +
                " ORDER BY (sc.name_key = ?) DESC, CASE sc.status WHEN 'PENDING' THEN 0 ELSE 1 END, used DESC, length(sc.name), sc.name LIMIT 50 OFFSET ?", a2.toArray());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", rows);
        out.put("total", total);
        out.put("pending", Database.count("SELECT COUNT(*) FROM schools WHERE status = 'PENDING'"));
        out.put("provinces", Database.query("SELECT province, COUNT(*) AS n FROM schools WHERE province IS NOT NULL GROUP BY province ORDER BY province"));
        return out;
    }

    /** Thêm / sửa trường. Đổi tên thì mọi dữ liệu đang ghi tên cũ đổi theo. */
    public static long save(Long id, String name, String code, String shortNames, String province, String kind, String status, Long actorId) {
        String n = name == null ? "" : cleanName(name);
        if (n.length() < 4 || n.length() > 160) throw ApiException.badRequest("Tên trường 4–160 ký tự");
        if (kind != null && !kind.matches("DH|CD|HV|KHAC")) throw ApiException.badRequest("Loại trường không hợp lệ");
        if (status != null && !status.matches("ACTIVE|PENDING|HIDDEN")) throw ApiException.badRequest("Trạng thái không hợp lệ");
        Map<String, Object> dup = Database.queryOne("SELECT id, name FROM schools WHERE name_key = mmc_school_key(?)", n);
        if (dup != null && (id == null || ((Number) dup.get("id")).longValue() != id))
            throw ApiException.conflict("Đã có trường \"" + dup.get("name") + "\" (trùng tên khi bỏ dấu, viết tắt). Hãy gộp thay vì tạo mới.");
        long sid;
        if (id == null) {
            sid = Database.insert("INSERT INTO schools(code, name, short_names, province, kind, status, created_by) VALUES (?,?,?,?,?,?,?)",
                    blank(code), n, blank(shortNames), blank(province), kind == null ? kind(n) : kind, status == null ? "ACTIVE" : status, actorId);
        } else {
            Map<String, Object> cur = Database.queryOne("SELECT name FROM schools WHERE id = ?", id);
            if (cur == null) throw ApiException.notFound("trường");
            String old = (String) cur.get("name");
            Database.tx(() -> {
                Database.update("UPDATE schools SET code = ?, name = ?, short_names = ?, province = ?, kind = COALESCE(?, kind), status = COALESCE(?, status) WHERE id = ?",
                        blank(code), n, blank(shortNames), blank(province), kind, status, id);
                if (!old.equals(n)) for (String[] c : COLUMNS) Database.update("UPDATE " + c[0] + " SET " + c[1] + " = ? WHERE " + c[1] + " = ?", n, old);
                return null;
            });
            sid = id;
        }
        recomputeAliases();
        return sid;
    }

    /** Gộp trường nguồn vào trường đích: mọi dữ liệu ghi tên nguồn chuyển sang tên đích, rồi xóa nguồn. */
    public static int merge(long sourceId, long targetId) {
        if (sourceId == targetId) throw ApiException.badRequest("Chọn một trường khác để gộp vào");
        Map<String, Object> s = Database.queryOne("SELECT name, short_names FROM schools WHERE id = ?", sourceId);
        Map<String, Object> t = Database.queryOne("SELECT name, short_names FROM schools WHERE id = ?", targetId);
        if (s == null || t == null) throw ApiException.notFound("trường");
        int[] n = {0};
        Database.tx(() -> {
            // Xóa nguồn trước để trigger không tạo lại nó; ghi tên nguồn thành viết tắt của đích để lần sau gõ vẫn khớp
            Database.update("DELETE FROM schools WHERE id = ?", sourceId);
            for (String[] c : COLUMNS) n[0] += Database.update("UPDATE " + c[0] + " SET " + c[1] + " = ? WHERE " + c[1] + " = ?", t.get("name"), s.get("name"));
            return null;
        });
        recomputeAliases();
        return n[0];
    }

    public static int deleteUnused(long id) {
        Map<String, Object> s = Database.queryOne("SELECT name FROM schools WHERE id = ?", id);
        if (s == null) throw ApiException.notFound("trường");
        long used = Database.count("SELECT COUNT(*) FROM " + USAGE + " u WHERE u.s = ?", s.get("name"));
        if (used > 0) throw ApiException.badRequest("Trường đang được " + used + " hồ sơ dùng. Hãy gộp vào trường đúng thay vì xóa.");
        return Database.update("DELETE FROM schools WHERE id = ?", id);
    }

    /** Gợi ý trường trùng: tên chờ duyệt gần giống tên đã có (nhiều từ chung). */
    public static List<Map<String, Object>> duplicateSuggestions() {
        return Database.query("SELECT p.id AS source_id, p.name AS source_name, a.id AS target_id, a.name AS target_name, " +
                "similarity_score FROM (SELECT p.id AS pid, a.id AS aid, " +
                "(SELECT COUNT(*) FROM unnest(string_to_array(p.name_key, ' ')) w WHERE length(w) >= 2 AND w NOT IN ('dai','hoc','cao','dang','vien') AND (' ' || a.name_key || ' ') LIKE '% ' || w || ' %')::float " +
                "/ GREATEST(1, (SELECT COUNT(*) FROM unnest(string_to_array(p.name_key, ' ')) w WHERE length(w) >= 2 AND w NOT IN ('dai','hoc','cao','dang','vien'))) AS similarity_score " +
                "FROM schools p, schools a WHERE p.status = 'PENDING' AND a.status = 'ACTIVE') x " +
                "JOIN schools p ON p.id = x.pid JOIN schools a ON a.id = x.aid WHERE similarity_score >= 0.75 ORDER BY p.id, similarity_score DESC, length(a.name) LIMIT 60");
    }

    static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
