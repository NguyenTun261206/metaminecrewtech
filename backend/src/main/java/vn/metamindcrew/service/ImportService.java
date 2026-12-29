package vn.metamindcrew.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.controller.PublicController;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.PasswordHasher;
import vn.metamindcrew.security.Permissions;
import vn.metamindcrew.util.Xlsx;

import java.time.LocalDate;
import java.util.*;
import java.util.function.BiFunction;

/**
 * Nhập liệu AI theo lô (theo services/importService.js của HHT Tuyển sinh):
 * tải file Excel/CSV/Word, dán bảng, hoặc gõ yêu cầu bằng lời -> nhận ra bảng là gì (Tài khoản thành viên, Hồ sơ công khai,
 * Dự án, Bài báo, Sự kiện, Thí sinh tiềm năng), dòng tiêu đề, cột nào là trường nào (AI nếu có khóa, không thì theo tên cột)
 * -> so với dữ liệu hiện có: Thêm mới / Cập nhật (cũ -> mới) / Không đổi / Lỗi; ô máy phải đoán được đánh dấu
 * -> người dùng xem, sửa, chọn dòng rồi bấm Nạp. Không có gì được ghi vào dữ liệu thật trước khi bấm Nạp.
 */
public final class ImportService {

    /** Loại bảng: nhãn, nhóm quyền để nạp, trường -> [nhãn, các tên cột thường gặp (không dấu)], trường bắt buộc. */
    record Kind(String label, String perm, LinkedHashMap<String, String[]> fields, List<String> required) {}

    static final LinkedHashMap<String, Kind> KINDS = new LinkedHashMap<>();
    static {
        KINDS.put("MEMBER", new Kind("Tài khoản thành viên", "STAFF_MANAGEMENT", f(
                "fullName", "Họ và tên|ho ten|ho va ten|ten|thanh vien|sinh vien|ten sinh vien",
                "username", "Tên đăng nhập|ten dang nhap|username|user|tai khoan",
                "email", "Email|email|mail|thu dien tu|e mail",
                "school", "Trường|truong|truong hoc|dai hoc|don vi",
                "major", "Ngành|nganh|chuyen nganh|nganh hoc|linh vuc",
                "project", "Dự án quan tâm|du an|du an quan tam"), List.of("fullName")));
        KINDS.put("PROFILE", new Kind("Hồ sơ thành viên công khai", "CONTENT_MANAGE", f(
                "fullName", "Họ và tên|ho ten|ho va ten|ten|thanh vien",
                "position", "Vai trò|vai tro|chuc vu|chuc danh|vi tri",
                "field", "Lĩnh vực|linh vuc|mang",
                "major", "Chuyên ngành|chuyen nganh|nganh",
                "school", "Trường|truong|dai hoc",
                "yearLabel", "Năm học|nam hoc|sinh vien nam|nam",
                "email", "Email|email|mail",
                "contactExtra", "Liên hệ khác|lien he|zalo|sdt|so dien thoai|facebook|mang xa hoi",
                "shortBio", "Giới thiệu ngắn|gioi thieu|mo ta|tieu su",
                "experiences", "Kinh nghiệm|kinh nghiem",
                "achievements", "Thành tích|thanh tich|giai thuong",
                "certificates", "Chứng chỉ|chung chi|bang cap"), List.of("fullName")));
        KINDS.put("PROJECT", new Kind("Dự án", "CONTENT_MANAGE", f(
                "title", "Tên dự án|ten du an|du an|ten",
                "category", "Lĩnh vực|linh vuc|nhom|phan loai",
                "year", "Năm|nam|nam thuc hien",
                "description", "Mô tả|mo ta|thong tin du an|gioi thieu|noi dung",
                "members", "Thành viên tham gia|thanh vien|thanh vien tham gia|nhom thuc hien"), List.of("title")));
        KINDS.put("ARTICLE", new Kind("Bài báo", "ARTICLE_REVIEW", f(
                "title", "Tiêu đề|tieu de|ten bai|bai bao|ten bai viet",
                "source", "Nguồn báo|nguon|bao|tap chi|nguon bao",
                "publishedDate", "Ngày đăng|ngay dang|ngay|ngay xuat ban|thoi gian",
                "url", "Liên kết|lien ket|link|url|duong dan",
                "summary", "Tóm tắt|tom tat|mo ta|noi dung",
                "members", "Thành viên được nhắc|thanh vien|nguoi duoc nhac|tac gia"), List.of("title")));
        KINDS.put("EVENT", new Kind("Sự kiện", "EVENT_MANAGE", f(
                "title", "Tên sự kiện|ten su kien|su kien|ten",
                "eventDate", "Ngày diễn ra|ngay|ngay dien ra|thoi gian|ngay to chuc",
                "location", "Địa điểm|dia diem|noi to chuc",
                "registrations", "Lượt đăng ký|luot dang ky|so dang ky|dang ky",
                "description", "Mô tả|mo ta|noi dung"), List.of("title")));
        KINDS.put("CANDIDATE", new Kind("Thí sinh tiềm năng", "PROSPECT_MANAGE", f(
                "fullName", "Họ và tên|ho ten|ho va ten|ung vien|ten",
                "school", "Trường|truong|dai hoc",
                "yearLabel", "Năm học|nam hoc|nam",
                "strength", "Lĩnh vực thế mạnh|the manh|linh vuc|nang luc|so truong",
                "score", "Điểm đánh giá|diem|diem danh gia",
                "email", "Email|email|mail",
                "phone", "Số điện thoại|so dien thoai|sdt|dien thoai|phone",
                "note", "Ghi chú|ghi chu"), List.of("fullName")));
    }

    private static LinkedHashMap<String, String[]> f(String... pairs) {
        LinkedHashMap<String, String[]> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put(pairs[i], pairs[i + 1].split("\\|"));
        return m;
    }

    private ImportService() {}

    static String norm(String s) { return AiService.norm(s); }

    static String clean(String s) { return s == null ? "" : s.replaceAll("\\s+", " ").trim(); }

    // ============================ ghép cột ============================

    static String matchField(String kind, String header) {
        String h = norm(header);
        if (h.isEmpty()) return null;
        var fields = KINDS.get(kind).fields();
        for (var e : fields.entrySet()) for (int i = 1; i < e.getValue().length; i++) if (e.getValue()[i].equals(h)) return e.getKey();
        String best = null;
        int bestLen = 0;
        for (var e : fields.entrySet()) {
            for (int i = 1; i < e.getValue().length; i++) {
                String s = e.getValue()[i];
                if (s.length() >= 3 && h.contains(s) && s.length() > bestLen) { best = e.getKey(); bestLen = s.length(); }
            }
        }
        return best;
    }

    /** Đoán bảng: thử từng loại × 10 dòng đầu, chọn dòng tiêu đề khớp nhiều trường nhất. */
    static ObjectNode detectTable(List<List<String>> grid) {
        String bestKind = null;
        int bestRow = 0, bestScore = 0;
        Map<Integer, String> bestMap = new LinkedHashMap<>();
        for (int r = 0; r < Math.min(10, grid.size()); r++) {
            List<String> row = grid.get(r);
            if (row.stream().filter(x -> !clean(x).isEmpty()).count() < 2) continue;
            for (String kind : KINDS.keySet()) {
                Map<Integer, String> mapping = new LinkedHashMap<>();
                Set<String> used = new HashSet<>();
                for (int ci = 0; ci < row.size(); ci++) {
                    String fld = matchField(kind, row.get(ci));
                    if (fld != null && used.add(fld)) mapping.put(ci, fld);
                }
                int score = used.size() + (used.containsAll(KINDS.get(kind).required()) ? 2 : 0);
                if (score > bestScore) { bestScore = score; bestKind = kind; bestRow = r; bestMap = mapping; }
            }
        }
        ObjectNode t = Json.obj();
        t.put("kind", bestKind == null ? "MEMBER" : bestKind);
        t.put("headerRow", bestRow);
        ObjectNode m = t.putObject("mapping");
        bestMap.forEach((ci, fld) -> m.put(String.valueOf(ci), fld));
        t.put("confidence", bestKind == null ? 0 : Math.min(0.6, 0.3 + bestMap.size() * 0.08));
        t.put("mapper", "NAME");
        t.putObject("globals");
        return t;
    }

    private static ObjectNode schemaJson() {
        ObjectNode s = Json.obj();
        KINDS.forEach((k, v) -> {
            ObjectNode o = s.putObject(k);
            o.put("label", v.label());
            ObjectNode fl = o.putObject("fields");
            v.fields().forEach((fk, fv) -> fl.put(fk, fv[0]));
        });
        return s;
    }

    private static ObjectNode aiDetect(String name, List<List<String>> grid) {
        StringBuilder sample = new StringBuilder();
        for (int i = 0; i < Math.min(12, grid.size()); i++) {
            sample.append(i + 1).append(": ");
            List<String> r = grid.get(i);
            for (int c = 0; c < r.size(); c++) sample.append('[').append(c).append("] ").append(r.get(c).length() > 40 ? r.get(c).substring(0, 40) : r.get(c)).append(" | ");
            sample.append('\n');
        }
        AiService.Result res = AiService.chat(
                "Bạn ghép bảng Excel của cộng đồng sinh viên Meta-mind-crew vào cơ sở dữ liệu. Trả JSON: {\"kind\": một trong các loại, \"headerRow\": số thứ tự dòng tiêu đề (bắt đầu 1), \"mapping\": {\"chỉ số cột\": \"tên trường\"}, \"confidence\": 0..1}. Chỉ ghép cột chắc chắn; cột không thuộc trường nào thì bỏ qua.",
                "Các loại bảng và trường:\n" + schemaJson() + "\n\nBảng \"" + name + "\" (dòng: [chỉ số cột] giá trị):\n" + sample, 0, 700, true);
        JsonNode j = Json.parse(AiService.extractJson(res.text()));
        String kind = j.path("kind").asText();
        if (!KINDS.containsKey(kind)) throw new IllegalStateException("AI trả loại bảng lạ");
        ObjectNode t = Json.obj();
        t.put("kind", kind);
        t.put("headerRow", Math.max(0, Math.min(grid.size() - 1, j.path("headerRow").asInt(1) - 1)));
        ObjectNode m = t.putObject("mapping");
        Set<String> used = new HashSet<>();
        j.path("mapping").fields().forEachRemaining(e -> {
            String fld = e.getValue().asText();
            if (KINDS.get(kind).fields().containsKey(fld) && used.add(fld) && e.getKey().matches("\\d{1,2}")) m.put(e.getKey(), fld);
        });
        t.put("confidence", Math.max(0, Math.min(1, j.path("confidence").asDouble(0.7))));
        t.put("mapper", "AI");
        t.putObject("globals");
        return t;
    }

    private static ObjectNode detectSheet(String name, List<List<String>> grid, List<String> warnings) {
        if (AiService.available()) {
            try {
                return aiDetect(name, grid);
            } catch (Exception e) {
                warnings.add(name + ": AI không ghép được cột (" + trimTo(e.getMessage(), 80) + ") – đã ghép theo tên cột. Hãy kiểm tra lại phần ghép cột.");
            }
        } else {
            warnings.add(name + ": Chưa có khóa AI – ghép cột theo tên cột. Hãy kiểm tra lại phần ghép cột.");
        }
        return detectTable(grid);
    }

    static String trimTo(String s, int n) {
        if (s == null) return "";
        return s.length() > n ? s.substring(0, n) + "…" : s;
    }

    // ============================ tạo lô ============================

    public static Map<String, Object> createFromFile(String fileName, byte[] data, Ctx ctx) {
        String name = trimTo(fileName == null ? "du-lieu" : fileName, 200);
        String lower = name.toLowerCase(Locale.ROOT);
        List<Xlsx.Sheet> sheets;
        if (lower.endsWith(".xlsx")) {
            sheets = Xlsx.readXlsx(data);
        } else if (lower.matches(".*\\.(csv|tsv|txt)$")) {
            sheets = List.of(new Xlsx.Sheet(name.replaceAll("\\.[^.]+$", ""), Xlsx.parseDelimited(new String(data, java.nio.charset.StandardCharsets.UTF_8))));
        } else if (lower.endsWith(".docx")) {
            Xlsx.Docx doc = Xlsx.readDocx(data);
            if (!doc.tables().isEmpty()) {
                return saveBatch(name, "FILE", doc.tables(), null, new ArrayList<>(List.of("Đã lấy " + doc.tables().size() + " bảng trong file Word – kiểm tra phần ghép cột.")), ctx);
            }
            return aiRowsFromText(doc.text(), name, "văn bản Word", ctx);
        } else if (lower.endsWith(".xls")) {
            throw ApiException.badRequest("File .xls (Excel 97-2003) chưa hỗ trợ — mở bằng Excel rồi Lưu thành .xlsx");
        } else {
            throw ApiException.badRequest("Chỉ nhận file .xlsx, .csv, .tsv hoặc .docx");
        }
        return saveBatch(name, "FILE", sheets, null, new ArrayList<>(), ctx);
    }

    public static Map<String, Object> createFromPaste(String text, String title, Ctx ctx) {
        if (text == null || text.length() > 500_000) throw ApiException.badRequest("Bảng dán tối đa 500.000 ký tự");
        List<List<String>> grid = Xlsx.parseDelimited(text);
        if (grid.size() < 2 || grid.get(0).size() < 2) {
            // Ghi chú tự nhiên (không phải bảng): để AI tách thành dòng
            if (AiService.available()) return aiRowsFromText(text, title == null ? "Ghi chú dán vào" : title, "ghi chú", ctx);
            throw ApiException.badRequest("Dán ít nhất 2 dòng (dòng tiêu đề + dữ liệu), các cột cách nhau bằng Tab (chép từ Excel) hoặc dấu phẩy. Ghi chú tự nhiên cần khóa AI.");
        }
        return saveBatch(title == null ? "Bảng dán" : trimTo(title, 200), "PASTE", List.of(new Xlsx.Sheet("Bảng dán", grid)), null, new ArrayList<>(), ctx);
    }

    /** Văn bản không có bảng -> AI trích thành các dòng theo một loại bảng. */
    static Map<String, Object> aiRowsFromText(String text, String title, String what, Ctx ctx) {
        String body = text == null ? "" : text.trim();
        if (body.length() < 20) throw ApiException.badRequest("Không đọc được nội dung chữ trong " + what + ". Hãy chép bảng ra Excel hoặc dán vào ô.");
        if (!AiService.available()) throw new ApiException(409, "Đọc " + what + " không có bảng cần khóa AI (Hệ thống › Quản lý AI). Không có AI: chép bảng ra Excel rồi tải lên.");
        AiService.Result res = AiService.chat(
                "Bạn trích dữ liệu của cộng đồng sinh viên Meta-mind-crew từ văn bản để nhập vào hệ thống. Chọn MỘT loại bảng phù hợp nhất và trả JSON {\"kind\": \"<loại>\", \"rows\": [{trường: giá trị chữ}], \"note\": \"giải thích ngắn\"}. Chỉ lấy thông tin có trong văn bản, không bịa. Ngày ghi dạng YYYY-MM-DD. Danh sách nhiều giá trị (thành viên, kinh nghiệm…) ngăn bằng dấu chấm phẩy.",
                "Các loại bảng và trường: " + schemaJson() + "\n\nVăn bản:\n" + trimTo(body, 24000), 0, 3500, true);
        JsonNode j;
        try { j = Json.parse(AiService.extractJson(res.text())); } catch (Exception e) { throw new ApiException(502, "AI trả kết quả không đọc được, hãy thử lại hoặc chép bảng ra Excel"); }
        return rowsToBatch(j, title, "FILE", new ArrayList<>(List.of("AI đọc " + what + " (không có bảng) và trích thành các dòng – kiểm tra kỹ từng dòng trước khi nạp.")), ctx);
    }

    /** Yêu cầu bằng lời ("Thêm sự kiện Hackathon ngày 20/3 ở ĐH Bách Khoa") -> AI đổi thành các dòng thay đổi để duyệt. */
    public static Map<String, Object> createFromCommand(String text, Ctx ctx) {
        String instruction = trimTo(clean(text), 2000);
        if (instruction.length() < 8) throw ApiException.badRequest("Nhập yêu cầu thay đổi cụ thể hơn");
        if (!AiService.available()) throw new ApiException(409, "Yêu cầu bằng lời cần khóa AI (Hệ thống › Quản lý AI). Không có AI: dán bảng hoặc tải file Excel.");
        StringBuilder existing = new StringBuilder("Hồ sơ công khai hiện có: ");
        for (var m : Database.query("SELECT full_name, position FROM members ORDER BY sort_order")) existing.append(m.get("fullName")).append(" (").append(m.get("position")).append("); ");
        existing.append("\nDự án hiện có: ");
        for (var p : Database.query("SELECT title FROM projects ORDER BY sort_order")) existing.append(p.get("title")).append("; ");
        existing.append("\nSự kiện sắp tới: ");
        for (var e : Database.query("SELECT title, event_date FROM events WHERE event_date >= CURRENT_DATE ORDER BY event_date")) existing.append(e.get("title")).append(" ").append(e.get("eventDate")).append("; ");
        existing.append("\nLĩnh vực dự án: ").append(PublicController.CATEGORIES.values());
        AiService.Result res = AiService.chat(
                "Bạn chuyển yêu cầu sửa dữ liệu của ban điều phối Meta-mind-crew thành các dòng thay đổi để người dùng duyệt. Trả JSON {\"kind\": \"MEMBER\"|\"PROFILE\"|\"PROJECT\"|\"ARTICLE\"|\"EVENT\"|\"CANDIDATE\", \"rows\": [{trường: giá trị chữ}], \"note\": \"giải thích ngắn\"}. Với dữ liệu đã có, ghi đúng tên/tiêu đề có sẵn và chỉ các trường cần đổi. Ngày dạng YYYY-MM-DD (năm hiện tại " + LocalDate.now().getYear() + "). Không bịa số liệu không có trong yêu cầu.",
                "Trường theo loại: " + schemaJson() + "\n" + existing + "\n\nYêu cầu: " + instruction, 0, 2500, true);
        JsonNode j;
        try { j = Json.parse(AiService.extractJson(res.text())); } catch (Exception e) { throw new ApiException(502, "AI trả kết quả không đọc được, hãy viết lại yêu cầu rõ hơn"); }
        List<String> w = new ArrayList<>(List.of("Yêu cầu: \"" + trimTo(instruction, 300) + "\""));
        return rowsToBatch(j, "Yêu cầu: " + trimTo(instruction, 80), "COMMAND", w, ctx);
    }

    private static Map<String, Object> rowsToBatch(JsonNode j, String title, String source, List<String> warnings, Ctx ctx) {
        String kind = KINDS.containsKey(j.path("kind").asText()) ? j.path("kind").asText() : "MEMBER";
        List<JsonNode> rows = new ArrayList<>();
        for (JsonNode r : j.path("rows")) if (rows.size() < 300 && r.isObject()) rows.add(r);
        if (rows.isEmpty()) throw new ApiException(422, "AI không tìm ra dữ liệu nào" + (j.hasNonNull("note") ? ": " + trimTo(j.get("note").asText(), 200) : ""));
        List<String> fields = new ArrayList<>();
        for (String fk : KINDS.get(kind).fields().keySet()) if (rows.stream().anyMatch(r -> r.hasNonNull(fk) && !r.get(fk).asText().isBlank() || r.path(fk).isArray())) fields.add(fk);
        List<List<String>> grid = new ArrayList<>();
        grid.add(fields.stream().map(fk -> KINDS.get(kind).fields().get(fk)[0]).toList());
        for (JsonNode r : rows) {
            List<String> line = new ArrayList<>();
            for (String fk : fields) {
                JsonNode v = r.path(fk);
                if (v.isArray()) { List<String> parts = new ArrayList<>(); v.forEach(x -> parts.add(x.asText())); line.add(String.join("; ", parts)); }
                else line.add(v.isMissingNode() || v.isNull() ? "" : clean(v.asText()));
            }
            grid.add(line);
        }
        ObjectNode t = Json.obj();
        t.put("kind", kind);
        t.put("headerRow", 0);
        ObjectNode m = t.putObject("mapping");
        for (int i = 0; i < fields.size(); i++) m.put(String.valueOf(i), fields.get(i));
        t.putObject("globals");
        t.put("confidence", 0.8);
        t.put("mapper", "AI");
        if (j.hasNonNull("note")) warnings.add("AI: " + trimTo(j.get("note").asText(), 300));
        return saveBatch(title, source, List.of(new Xlsx.Sheet(KINDS.get(kind).label(), grid)), List.of(t), warnings, ctx);
    }

    private static Map<String, Object> saveBatch(String title, String source, List<Xlsx.Sheet> sheets, List<ObjectNode> tables, List<String> warnings, Ctx ctx) {
        List<Xlsx.Sheet> usable = sheets.stream().filter(s -> !s.grid().isEmpty()).toList();
        if (usable.isEmpty()) throw ApiException.badRequest("File không có dữ liệu");
        if (usable.stream().anyMatch(s -> s.grid().size() > Xlsx.MAX_ROWS + 10)) throw ApiException.badRequest("Mỗi bảng tối đa " + Xlsx.MAX_ROWS + " dòng – chia nhỏ file");
        ArrayNode sh = Json.arr(), tb = Json.arr();
        for (int i = 0; i < usable.size(); i++) {
            Xlsx.Sheet s = usable.get(i);
            ObjectNode o = sh.addObject();
            o.put("name", s.name());
            o.set("grid", Json.M.valueToTree(s.grid()));
            tb.add(tables != null && i < tables.size() ? tables.get(i) : detectSheet(s.name(), s.grid(), warnings));
        }
        long id = Database.insert("INSERT INTO import_batches(title, source, sheets, tables, warnings, created_by) VALUES (?,?,?::jsonb,?::jsonb,?::jsonb,?)",
                trimTo(title, 200), source, sh.toString(), tb.toString(), Json.write(warnings), ctx.user.id());
        AuditService.action(ctx, "IMPORT_CREATE", "IMPORT", id, Map.of("title", title, "source", source, "sheets", usable.size()),
                "Tạo lô nhập liệu \"" + trimTo(title, 80) + "\"");
        return get(id);
    }

    // ============================ so với dữ liệu hiện có ============================

    /** Dữ liệu hiện có để so (nạp một lần cho mỗi lần xem lô). */
    static final class Context {
        final List<Map<String, Object>> users = Database.query("SELECT id, full_name, username, email, school, major, role FROM users");
        final List<Map<String, Object>> profiles = Database.query("SELECT id, slug, full_name, position, field, major, school, year_label, email, contact_extra, short_bio FROM members");
        final List<Map<String, Object>> projects = Database.query("SELECT id, title, category, year, description FROM projects");
        final List<Map<String, Object>> articles = Database.query("SELECT id, title, source, published_date, url, summary FROM articles");
        final List<Map<String, Object>> events = Database.query("SELECT id, title, event_date, location, registrations, description FROM events");
        final List<Map<String, Object>> candidates = Database.query("SELECT id, full_name, school, year_label, strength, score, email, phone FROM candidates");
    }

    /** Kết quả đánh giá một dòng. */
    static final class Eval {
        final ArrayNode fields = Json.arr();
        final List<String> errors = new ArrayList<>(), notes = new ArrayList<>();
        final Map<String, Object> values = new LinkedHashMap<>();
        Map<String, Object> cur;
        String title = "(chưa có tên)";
        String action;

        void add(String key, String label, Object value, Object old, boolean guess) {
            if (value == null || String.valueOf(value).isBlank()) return;
            ObjectNode f = fields.addObject();
            f.put("key", key).put("label", label).put("value", String.valueOf(value));
            if (cur != null && old != null && !String.valueOf(old).equals(String.valueOf(value))) f.put("old", String.valueOf(old));
            else if (cur != null && old == null) f.put("old", "");
            if (guess) f.put("guess", true);
        }

        void finish() {
            boolean changed = false;
            for (JsonNode x : fields) if (x.has("old")) changed = true;
            action = !errors.isEmpty() ? "ERROR" : cur == null ? "CREATE" : changed ? "UPDATE" : "SAME";
        }
    }

    private static Map<String, Object> find(List<Map<String, Object>> rows, String col, String value) {
        if (value == null || value.isBlank()) return null;
        String n = norm(value);
        for (var r : rows) if (r.get(col) != null && norm(String.valueOf(r.get(col))).equals(n)) return r;
        return null;
    }

    private static final java.util.regex.Pattern EMAIL = java.util.regex.Pattern.compile("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$");

    static String parseDate(String raw, List<String> errors, String label) {
        String s = clean(raw);
        if (s.isEmpty()) return null;
        try {
            if (s.matches("\\d{4}-\\d{1,2}-\\d{1,2}.*")) {
                String[] p = s.substring(0, Math.min(10, s.length())).split("-");
                return LocalDate.of(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2].replaceAll("\\D.*", ""))).toString();
            }
            var m = java.util.regex.Pattern.compile("(\\d{1,2})[/.-](\\d{1,2})(?:[/.-](\\d{2,4}))?").matcher(s);
            if (m.find()) {
                int y = m.group(3) == null ? LocalDate.now().getYear() : Integer.parseInt(m.group(3));
                if (y < 100) y += 2000;
                return LocalDate.of(y, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1))).toString();
            }
        } catch (Exception ignored) {}
        errors.add(label + " \"" + s + "\" không đọc được (dùng dd/mm/yyyy)");
        return null;
    }

    static List<String> splitList(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String p : raw.split("\\s*(?:;|\\n|•)\\s*")) if (!p.isBlank()) out.add(clean(p));
        return out;
    }

    static Eval evalMember(Map<String, String> raw, Context c) {
        Eval e = new Eval();
        String name = trimTo(clean(raw.get("fullName")), 120);
        if (name.isEmpty()) e.errors.add("Thiếu họ tên");
        String email = clean(raw.get("email")).toLowerCase();
        if (!email.isEmpty() && !EMAIL.matcher(email).matches()) e.errors.add("Email \"" + email + "\" không hợp lệ");
        String username = clean(raw.get("username")).toLowerCase();
        if (!username.isEmpty() && !username.matches("^[a-z0-9_.]{3,30}$")) e.errors.add("Tên đăng nhập \"" + username + "\" chỉ gồm chữ thường không dấu, số, _ hoặc .");
        e.cur = find(c.users, "email", email);
        if (e.cur == null) e.cur = find(c.users, "username", username);
        if (e.cur == null && email.isEmpty() && username.isEmpty()) e.cur = find(c.users, "fullName", name);
        boolean guessUser = false;
        if (e.cur == null && username.isEmpty() && !name.isEmpty()) { username = suggestUsername(name, c); guessUser = true; }
        e.values.put("fullName", name);
        e.values.put("username", e.cur == null ? username : null);
        e.values.put("email", email.isEmpty() ? null : email);
        e.values.put("school", blank(raw.get("school")));
        e.values.put("major", blank(raw.get("major")));
        e.add("fullName", "Họ và tên", name, e.cur == null ? null : e.cur.get("fullName"), false);
        if (e.cur == null) e.add("username", "Tên đăng nhập", username, null, guessUser);
        e.add("email", "Email", e.values.get("email"), e.cur == null ? null : e.cur.get("email"), false);
        e.add("school", "Trường", e.values.get("school"), e.cur == null ? null : e.cur.get("school"), false);
        e.add("major", "Ngành", e.values.get("major"), e.cur == null ? null : e.cur.get("major"), false);
        if (e.cur == null && email.isEmpty()) e.notes.add("Chưa có email – tài khoản dùng email tạm, nên bổ sung sau");
        if (e.cur != null && "ADMIN".equals(e.cur.get("role"))) e.errors.add("Không sửa tài khoản Admin bằng nhập liệu");
        e.title = name.isEmpty() ? e.title : name;
        e.finish();
        return e;
    }

    static String suggestUsername(String fullName, Context c) {
        String[] parts = norm(fullName).split(" ");
        String base = parts.length == 0 ? "thanhvien" : parts[parts.length - 1] + (parts.length > 1 ? "_" + parts[0] : "");
        base = base.replaceAll("[^a-z0-9_]", "");
        if (base.length() > 20) base = base.substring(0, 20);
        if (base.length() < 3) base = "tv_" + base;
        String u = base;
        int i = 1;
        while (find(c.users, "username", u) != null) u = base + (++i);
        return u;
    }

    static Eval evalProfile(Map<String, String> raw, Context c) {
        Eval e = new Eval();
        String name = trimTo(clean(raw.get("fullName")), 120);
        if (name.isEmpty()) e.errors.add("Thiếu họ tên");
        String email = clean(raw.get("email")).toLowerCase();
        if (!email.isEmpty() && !EMAIL.matcher(email).matches()) e.errors.add("Email \"" + email + "\" không hợp lệ");
        e.cur = find(c.profiles, "fullName", name);
        String[][] simple = {{"position", "Vai trò"}, {"field", "Lĩnh vực"}, {"major", "Chuyên ngành"}, {"school", "Trường"},
                {"yearLabel", "Năm học"}, {"contactExtra", "Liên hệ khác"}, {"shortBio", "Giới thiệu ngắn"}};
        e.values.put("fullName", name);
        e.add("fullName", "Họ và tên", name, e.cur == null ? null : e.cur.get("fullName"), false);
        for (String[] s : simple) {
            String v = blank(raw.get(s[0]));
            e.values.put(s[0], v);
            e.add(s[0], s[1], v, e.cur == null ? null : e.cur.get(s[0]), false);
        }
        e.values.put("email", email.isEmpty() ? null : email);
        e.add("email", "Email", e.values.get("email"), e.cur == null ? null : e.cur.get("email"), false);
        for (String[] s : new String[][]{{"experiences", "Kinh nghiệm"}, {"achievements", "Thành tích"}, {"certificates", "Chứng chỉ"}}) {
            List<String> l = splitList(raw.get(s[0]));
            e.values.put(s[0], l.isEmpty() ? null : l);
            if (!l.isEmpty()) e.add(s[0], s[1], String.join("; ", l), e.cur == null ? null : "(danh sách cũ)", false);
        }
        e.title = name.isEmpty() ? e.title : name;
        e.finish();
        return e;
    }

    static Eval evalProject(Map<String, String> raw, Context c) {
        Eval e = new Eval();
        String title = trimTo(clean(raw.get("title")), 200);
        if (title.isEmpty()) e.errors.add("Thiếu tên dự án");
        e.cur = find(c.projects, "title", title);
        String catRaw = clean(raw.get("category"));
        String cat = null;
        boolean guess = false;
        if (!catRaw.isEmpty()) {
            String n = norm(catRaw);
            for (var en : PublicController.CATEGORIES.entrySet()) {
                if (en.getKey().equals(catRaw) || norm(en.getValue()).equals(n)) cat = en.getKey();
            }
            if (cat == null) {
                for (var en : PublicController.CATEGORIES.entrySet()) {
                    for (String word : norm(en.getValue()).split(" ")) if (word.length() >= 4 && n.contains(word)) { cat = en.getKey(); guess = true; }
                }
            }
            if (cat == null) e.errors.add("Lĩnh vực \"" + catRaw + "\" không khớp: " + String.join(", ", PublicController.CATEGORIES.values()));
        } else if (e.cur == null) {
            cat = "cong-nghe";
            guess = true;
            e.notes.add("Chưa có lĩnh vực – tạm xếp Công nghệ & Nghiên cứu");
        }
        Integer year = null;
        String y = clean(raw.get("year"));
        if (!y.isEmpty()) {
            if (y.matches(".*\\b(20\\d{2})\\b.*")) year = Integer.parseInt(y.replaceAll(".*\\b(20\\d{2})\\b.*", "$1"));
            else e.errors.add("Năm \"" + y + "\" không hợp lệ");
        }
        e.values.put("title", title);
        e.values.put("category", cat);
        e.values.put("year", year);
        e.values.put("description", blank(raw.get("description")));
        List<Map<String, String>> members = new ArrayList<>();
        for (String part : splitList(raw.get("members"))) {
            String[] nv = part.split("\\s*(?:[-–:]|\\(|\\))\\s*", 2);
            members.add(Map.of("memberName", clean(nv[0]), "responsibility", nv.length > 1 ? clean(nv[1].replace(")", "")) : ""));
        }
        e.values.put("members", members.isEmpty() ? null : members);
        e.add("title", "Tên dự án", title, e.cur == null ? null : e.cur.get("title"), false);
        e.add("category", "Lĩnh vực", cat == null ? null : PublicController.CATEGORIES.get(cat), e.cur == null ? null : PublicController.CATEGORIES.get(String.valueOf(e.cur.get("category"))), guess);
        e.add("year", "Năm", year, e.cur == null ? null : e.cur.get("year"), false);
        e.add("description", "Mô tả", trimTo((String) e.values.get("description"), 160), e.cur == null ? null : trimTo((String) e.cur.get("description"), 160), false);
        if (!members.isEmpty()) e.add("members", "Thành viên tham gia", members.stream().map(m -> m.get("memberName")).reduce((a, b) -> a + ", " + b).orElse(""), e.cur == null ? null : "(danh sách cũ)", false);
        e.title = title.isEmpty() ? e.title : title;
        e.finish();
        return e;
    }

    static Eval evalArticle(Map<String, String> raw, Context c) {
        Eval e = new Eval();
        String title = trimTo(clean(raw.get("title")), 300);
        if (title.isEmpty()) e.errors.add("Thiếu tiêu đề");
        e.cur = find(c.articles, "title", title);
        String source = blank(raw.get("source"));
        if (source == null && e.cur == null) { source = "Chưa rõ nguồn"; e.notes.add("Chưa có nguồn báo"); }
        String url = blank(raw.get("url"));
        if (url != null && !url.matches("^https?://\\S+$")) e.errors.add("Liên kết phải bắt đầu bằng http:// hoặc https://");
        String date = parseDate(raw.get("publishedDate"), e.errors, "Ngày đăng");
        e.values.put("title", title);
        e.values.put("source", source);
        e.values.put("publishedDate", date);
        e.values.put("url", url);
        e.values.put("summary", blank(raw.get("summary")));
        List<String> names = splitList(raw.get("members"));
        List<String> known = new ArrayList<>();
        for (String n : names) {
            if (find(c.profiles, "fullName", n) != null) known.add(n);
            else e.notes.add("\"" + n + "\" chưa có hồ sơ công khai nên không gắn được");
        }
        e.values.put("members", known.isEmpty() ? null : known);
        e.add("title", "Tiêu đề", title, e.cur == null ? null : e.cur.get("title"), false);
        e.add("source", "Nguồn báo", source, e.cur == null ? null : e.cur.get("source"), false);
        e.add("publishedDate", "Ngày đăng", date, e.cur == null ? null : e.cur.get("publishedDate"), false);
        e.add("url", "Liên kết", url, e.cur == null ? null : e.cur.get("url"), false);
        e.add("summary", "Tóm tắt", trimTo((String) e.values.get("summary"), 160), e.cur == null ? null : trimTo((String) e.cur.get("summary"), 160), false);
        if (!known.isEmpty()) e.add("members", "Thành viên được nhắc", String.join(", ", known), e.cur == null ? null : "(danh sách cũ)", false);
        e.title = title.isEmpty() ? e.title : title;
        e.finish();
        return e;
    }

    static Eval evalEvent(Map<String, String> raw, Context c) {
        Eval e = new Eval();
        String title = trimTo(clean(raw.get("title")), 200);
        if (title.isEmpty()) e.errors.add("Thiếu tên sự kiện");
        String date = parseDate(raw.get("eventDate"), e.errors, "Ngày diễn ra");
        e.cur = find(c.events, "title", title);
        if (e.cur == null && date == null && e.errors.isEmpty()) e.errors.add("Thiếu ngày diễn ra");
        Integer reg = null;
        String r = clean(raw.get("registrations")).replaceAll("[^0-9]", "");
        if (!r.isEmpty()) reg = Integer.parseInt(r.length() > 7 ? r.substring(0, 7) : r);
        e.values.put("title", title);
        e.values.put("eventDate", date);
        e.values.put("location", blank(raw.get("location")));
        e.values.put("registrations", reg);
        e.values.put("description", blank(raw.get("description")));
        e.add("title", "Tên sự kiện", title, e.cur == null ? null : e.cur.get("title"), false);
        e.add("eventDate", "Ngày diễn ra", date, e.cur == null ? null : e.cur.get("eventDate"), !clean(raw.get("eventDate")).matches(".*\\d{4}.*"));
        e.add("location", "Địa điểm", e.values.get("location"), e.cur == null ? null : e.cur.get("location"), false);
        e.add("registrations", "Lượt đăng ký", reg, e.cur == null ? null : e.cur.get("registrations"), false);
        e.add("description", "Mô tả", trimTo((String) e.values.get("description"), 160), e.cur == null ? null : trimTo((String) e.cur.get("description"), 160), false);
        if (date != null && LocalDate.parse(date).isBefore(LocalDate.now())) e.notes.add("Ngày diễn ra đã qua");
        e.title = title.isEmpty() ? e.title : title;
        e.finish();
        return e;
    }

    static Eval evalCandidate(Map<String, String> raw, Context c) {
        Eval e = new Eval();
        String name = trimTo(clean(raw.get("fullName")), 120);
        if (name.isEmpty()) e.errors.add("Thiếu họ tên");
        String phone = clean(raw.get("phone")).replaceAll("[\\s.-]", "").replaceFirst("^\\+84", "0");
        if (!phone.isEmpty() && !phone.matches("^0\\d{9}$")) e.errors.add("Số điện thoại \"" + phone + "\" không hợp lệ");
        String email = clean(raw.get("email")).toLowerCase();
        if (!email.isEmpty() && !EMAIL.matcher(email).matches()) e.errors.add("Email \"" + email + "\" không hợp lệ");
        Integer score = null;
        boolean guess = false;
        String sc = clean(raw.get("score")).replace(',', '.');
        if (!sc.isEmpty()) {
            try {
                double d = Double.parseDouble(sc.replaceAll("/.*", "").replaceAll("[^0-9.]", ""));
                if (d <= 10) { d *= 10; guess = true; }   // "9,4" thang 10 -> 94/100
                score = (int) Math.round(Math.min(100, d));
            } catch (NumberFormatException ex) { e.errors.add("Điểm \"" + sc + "\" không đọc được"); }
        }
        e.cur = find(c.candidates, "phone", phone);
        if (e.cur == null) e.cur = find(c.candidates, "email", email);
        if (e.cur == null) e.cur = find(c.candidates, "fullName", name);
        e.values.put("fullName", name);
        e.values.put("school", blank(raw.get("school")));
        e.values.put("yearLabel", blank(raw.get("yearLabel")));
        e.values.put("strength", blank(raw.get("strength")));
        e.values.put("score", score);
        e.values.put("email", email.isEmpty() ? null : email);
        e.values.put("phone", phone.isEmpty() ? null : phone);
        e.values.put("note", blank(raw.get("note")));
        e.add("fullName", "Họ và tên", name, e.cur == null ? null : e.cur.get("fullName"), false);
        e.add("school", "Trường", e.values.get("school"), e.cur == null ? null : e.cur.get("school"), false);
        e.add("yearLabel", "Năm học", e.values.get("yearLabel"), e.cur == null ? null : e.cur.get("yearLabel"), false);
        e.add("strength", "Lĩnh vực thế mạnh", e.values.get("strength"), e.cur == null ? null : e.cur.get("strength"), false);
        e.add("score", "Điểm đánh giá", score, e.cur == null ? null : e.cur.get("score"), guess);
        e.add("phone", "Số điện thoại", e.values.get("phone"), e.cur == null ? null : e.cur.get("phone"), false);
        e.add("email", "Email", e.values.get("email"), e.cur == null ? null : e.cur.get("email"), false);
        e.add("note", "Ghi chú", e.values.get("note"), null, false);
        e.title = name.isEmpty() ? e.title : name;
        e.finish();
        return e;
    }

    static String blank(String s) {
        String c = clean(s);
        return c.isEmpty() ? null : c;
    }

    static final Map<String, BiFunction<Map<String, String>, Context, Eval>> EVAL = Map.of(
            "MEMBER", ImportService::evalMember, "PROFILE", ImportService::evalProfile, "PROJECT", ImportService::evalProject,
            "ARTICLE", ImportService::evalArticle, "EVENT", ImportService::evalEvent, "CANDIDATE", ImportService::evalCandidate);

    // ============================ xem lô ============================

    record Batch(long id, Map<String, Object> row, ArrayNode sheets, ArrayNode tables, ObjectNode state) {}

    static Batch load(long id, boolean lock) {
        Map<String, Object> b = Database.queryOne("SELECT b.*, u.full_name AS created_by_name FROM import_batches b LEFT JOIN users u ON u.id = b.created_by WHERE b.id = ?" + (lock ? " FOR UPDATE OF b" : ""), id);
        if (b == null) throw ApiException.notFound("lô nhập liệu");
        return new Batch(id, b, (ArrayNode) b.get("sheets"), (ArrayNode) b.get("tables"), (ObjectNode) b.get("rowState"));
    }

    static Map<String, String> rowValues(JsonNode table, JsonNode grid, int ri, JsonNode st) {
        Map<String, String> raw = new LinkedHashMap<>();
        table.path("mapping").fields().forEachRemaining(e -> {
            if (!e.getValue().asText().isEmpty()) raw.put(e.getValue().asText(), clean(grid.path(ri).path(Integer.parseInt(e.getKey())).asText("")));
        });
        table.path("globals").fields().forEachRemaining(e -> {
            if (!e.getValue().asText().isBlank() && clean(raw.get(e.getKey())).isEmpty()) raw.put(e.getKey(), clean(e.getValue().asText()));
        });
        if (st != null) st.path("edits").fields().forEachRemaining(e -> raw.put(e.getKey(), e.getValue().asText()));
        return raw;
    }

    static List<Map<String, Object>> buildRows(Batch b, Context ctx) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int ti = 0; ti < b.tables().size(); ti++) {
            JsonNode table = b.tables().get(ti);
            JsonNode sheet = b.sheets().get(ti);
            String kind = table.path("kind").asText();
            if (sheet == null || !KINDS.containsKey(kind) || table.path("skip").asBoolean(false)) continue;
            JsonNode grid = sheet.path("grid");
            for (int ri = table.path("headerRow").asInt(0) + 1; ri < grid.size(); ri++) {
                boolean any = false;
                for (JsonNode x : grid.get(ri)) if (!x.asText().isBlank()) any = true;
                if (!any) continue;
                String key = ti + ":" + ri;
                JsonNode st = b.state().get(key);
                Map<String, String> raw = rowValues(table, grid, ri, st);
                if (raw.values().stream().allMatch(v -> clean(v).isEmpty())) continue;
                Eval ev = EVAL.get(kind).apply(raw, ctx);
                boolean guessed = false;
                for (JsonNode fld : ev.fields) if (fld.path("guess").asBoolean(false)) guessed = true;
                boolean applied = st != null && st.hasNonNull("appliedAt");
                boolean valid = ev.action.equals("CREATE") || ev.action.equals("UPDATE");
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("key", key);
                r.put("table", ti);
                r.put("sheet", sheet.path("name").asText());
                r.put("rowNo", ri + 1);
                r.put("kind", kind);
                r.put("kindLabel", KINDS.get(kind).label());
                r.put("title", ev.title);
                r.put("action", applied ? "APPLIED" : ev.action);
                r.put("plannedAction", ev.action);
                r.put("fields", ev.fields);
                r.put("errors", ev.errors);
                r.put("notes", ev.notes);
                r.put("review", guessed);
                r.put("edited", st != null && st.path("edits").size() > 0);
                r.put("raw", raw);
                r.put("selected", !applied && valid && (st == null || !st.has("selected") || st.get("selected").asBoolean()));
                r.put("applied", applied);
                r.put("appliedResult", st == null ? null : st.path("result").asText(null));
                r.put("applyError", st == null ? null : st.path("error").asText(null));
                rows.add(r);
            }
        }
        return rows;
    }

    static Map<String, Object> summary(List<Map<String, Object>> rows) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("total", rows.size());
        for (String a : List.of("CREATE", "UPDATE", "SAME", "ERROR", "APPLIED")) s.put(a, rows.stream().filter(r -> a.equals(r.get("action"))).count());
        s.put("REVIEW", rows.stream().filter(r -> Boolean.TRUE.equals(r.get("review")) && !Boolean.TRUE.equals(r.get("applied"))).count());
        s.put("selected", rows.stream().filter(r -> Boolean.TRUE.equals(r.get("selected"))).count());
        return s;
    }

    public static Map<String, Object> get(long id) {
        Batch b = load(id, false);
        List<Map<String, Object>> rows = buildRows(b, new Context());
        Map<String, Object> batch = new LinkedHashMap<>();
        Map<String, Object> row = b.row();
        batch.put("id", id);
        batch.put("title", row.get("title"));
        batch.put("source", row.get("source"));
        batch.put("status", row.get("status"));
        batch.put("createdAt", row.get("createdAt"));
        batch.put("createdByName", row.get("createdByName"));
        batch.put("appliedAt", row.get("appliedAt"));
        batch.put("warnings", row.get("warnings"));
        ArrayNode tables = Json.arr();
        for (int i = 0; i < b.tables().size(); i++) {
            ObjectNode t = ((ObjectNode) b.tables().get(i)).deepCopy();
            JsonNode grid = b.sheets().get(i).path("grid");
            t.put("sheet", b.sheets().get(i).path("name").asText());
            ArrayNode preview = t.putArray("grid");
            for (int r = 0; r < Math.min(60, grid.size()); r++) preview.add(grid.get(r));
            t.put("rowCount", grid.size());
            tables.add(t);
        }
        batch.put("tables", tables);
        Map<String, Object> kinds = new LinkedHashMap<>();
        KINDS.forEach((k, v) -> {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("label", v.label());
            Map<String, String> fl = new LinkedHashMap<>();
            v.fields().forEach((fk, fv) -> fl.put(fk, fv[0]));
            o.put("fields", fl);
            o.put("required", v.required());
            o.put("perm", v.perm());
            kinds.put(k, o);
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("batch", batch);
        out.put("rows", rows);
        out.put("summary", summary(rows));
        out.put("kinds", kinds);
        out.put("aiAvailable", AiService.available());
        return out;
    }

    public static List<Map<String, Object>> list() {
        return Database.query("SELECT b.id, b.title, b.source, b.status, b.created_at, b.applied_at, b.applied_count, u.full_name AS created_by_name, " +
                "(SELECT COALESCE(SUM(jsonb_array_length(x -> 'grid')), 0) FROM jsonb_array_elements(b.sheets) x)::int AS row_count " +
                "FROM import_batches b LEFT JOIN users u ON u.id = b.created_by WHERE b.status <> 'DISCARDED' ORDER BY b.created_at DESC LIMIT 30");
    }

    private interface Mutation { void apply(Batch b); }

    private static Map<String, Object> mutate(long id, Mutation fn) {
        Database.tx(() -> {
            Batch b = load(id, true);
            if ("DISCARDED".equals(b.row().get("status"))) throw ApiException.conflict("Lô đã xóa");
            fn.apply(b);
            Database.update("UPDATE import_batches SET tables = ?::jsonb, row_state = ?::jsonb, updated_at = NOW() WHERE id = ?", b.tables().toString(), b.state().toString(), id);
            return null;
        });
        return get(id);
    }

    /** Đổi cách ghép cột của một bảng: loại bảng (hoặc SKIP), dòng tiêu đề, cột -> trường, giá trị chung. */
    public static Map<String, Object> setTable(long id, int ti, JsonNode body) {
        return mutate(id, b -> {
            if (ti < 0 || ti >= b.tables().size()) throw ApiException.notFound("bảng");
            ObjectNode t = (ObjectNode) b.tables().get(ti);
            JsonNode grid = b.sheets().get(ti).path("grid");
            if (body.has("kind")) {
                String k = body.get("kind").asText();
                if ("SKIP".equals(k)) t.put("skip", true);
                else if (KINDS.containsKey(k)) {
                    if (!k.equals(t.path("kind").asText())) { t.putObject("mapping"); t.putObject("globals"); }
                    t.put("kind", k);
                    t.put("skip", false);
                } else throw ApiException.badRequest("Loại bảng không hợp lệ");
            }
            if (body.has("headerRow")) {
                int h = body.get("headerRow").asInt(-1);
                if (h < 0 || h >= grid.size()) throw ApiException.badRequest("Dòng tiêu đề không hợp lệ");
                t.put("headerRow", h);
            }
            String kind = t.path("kind").asText();
            if (body.path("mapping").isObject()) {
                var fields = KINDS.get(kind).fields();
                ObjectNode m = Json.obj();
                Set<String> used = new HashSet<>();
                body.get("mapping").fields().forEachRemaining(e -> {
                    String fld = e.getValue().asText();
                    if (fld.isEmpty()) return;
                    if (!fields.containsKey(fld)) throw ApiException.badRequest("Trường \"" + fld + "\" không thuộc bảng " + KINDS.get(kind).label());
                    if (!used.add(fld)) throw ApiException.badRequest("Trường \"" + fields.get(fld)[0] + "\" đang ghép cho 2 cột");
                    if (!e.getKey().matches("\\d{1,2}")) throw ApiException.badRequest("Cột không hợp lệ");
                    m.put(e.getKey(), fld);
                });
                t.set("mapping", m);
            }
            if (body.path("globals").isObject()) {
                ObjectNode g = Json.obj();
                body.get("globals").fields().forEachRemaining(e -> {
                    if (KINDS.get(kind).fields().containsKey(e.getKey()) && !e.getValue().asText().isBlank()) g.put(e.getKey(), trimTo(clean(e.getValue().asText()), 500));
                });
                t.set("globals", g);
            }
            t.put("mapper", "MANUAL");
            t.put("confidence", 1);
        });
    }

    /** Chọn/bỏ chọn nhiều dòng, hoặc sửa một dòng. */
    public static Map<String, Object> setRows(long id, JsonNode body) {
        return mutate(id, b -> {
            String key = body.path("key").asText(null);
            if (key != null && key.matches("\\d{1,2}:\\d{1,5}") && body.path("edits").isObject()) {
                ObjectNode st = b.state().has(key) ? (ObjectNode) b.state().get(key) : b.state().putObject(key);
                ObjectNode ed = st.putObject("edits");
                body.get("edits").fields().forEachRemaining(e -> ed.put(e.getKey(), trimTo(e.getValue().asText(""), 4000)));
            }
            if (body.path("selected").isBoolean() && body.path("keys").isArray()) {
                int n = 0;
                for (JsonNode k : body.get("keys")) {
                    if (++n > 5000 || !k.asText().matches("\\d{1,2}:\\d{1,5}")) continue;
                    ObjectNode st = b.state().has(k.asText()) ? (ObjectNode) b.state().get(k.asText()) : b.state().putObject(k.asText());
                    st.put("selected", body.get("selected").asBoolean());
                }
            }
        });
    }

    public static Map<String, Object> discard(long id, Ctx ctx) {
        Database.update("UPDATE import_batches SET status = 'DISCARDED', updated_at = NOW() WHERE id = ?", id);
        AuditService.action(ctx, "IMPORT_DISCARD", "IMPORT", id, "Xóa lô nhập liệu #" + id + " (không đụng dữ liệu đã nạp)");
        return Map.of("ok", true);
    }

    // ============================ nạp ============================

    @SuppressWarnings("unchecked")
    static String applyRow(String kind, Eval e, Ctx ctx, List<Map<String, Object>> createdAccounts) {
        Map<String, Object> v = e.values;
        Map<String, Object> cur = e.cur;
        return Database.tx(() -> switch (kind) {
            case "MEMBER" -> {
                if (cur == null) {
                    String pw = PasswordHasher.temporaryPassword();
                    String email = v.get("email") != null ? (String) v.get("email") : v.get("username") + "@chua-co-email.metamindcrew.vn";
                    long id = Database.insert("INSERT INTO users(full_name, username, email, password_hash, role, school, major, must_change_pw) VALUES (?,?,?,?, 'MEMBER', ?, ?, TRUE)",
                            v.get("fullName"), v.get("username"), email, PasswordHasher.hash(pw), v.get("school"), v.get("major"));
                    createdAccounts.add(Map.of("fullName", v.get("fullName"), "username", v.get("username"), "tempPassword", pw));
                    AuditService.action(ctx, "STAFF_CREATE", "USER", id, Map.of("via", "import"), "Tạo tài khoản thành viên @" + v.get("username") + " (nhập liệu)");
                    yield "Đã tạo tài khoản @" + v.get("username");
                }
                Database.update("UPDATE users SET full_name = COALESCE(?, full_name), email = COALESCE(?, email), school = COALESCE(?, school), major = COALESCE(?, major), updated_at = NOW() WHERE id = ?",
                        v.get("fullName"), v.get("email"), v.get("school"), v.get("major"), cur.get("id"));
                AuditService.action(ctx, "STAFF_UPDATE", "USER", cur.get("id"), Map.of("via", "import"), "Cập nhật tài khoản @" + cur.get("username") + " (nhập liệu)");
                yield "Đã cập nhật tài khoản";
            }
            case "PROFILE" -> {
                Object exp = v.get("experiences") == null ? null : Database.jsonb(Json.write(v.get("experiences")));
                Object ach = v.get("achievements") == null ? null : Database.jsonb(Json.write(v.get("achievements")));
                Object cer = v.get("certificates") == null ? null : Database.jsonb(Json.write(v.get("certificates")));
                if (cur == null) {
                    String slug = uniqueSlug(ContentSlug.slugify((String) v.get("fullName")));
                    long id = Database.insert("INSERT INTO members(slug, full_name, position, field, major, school, year_label, email, contact_extra, short_bio, experiences, achievements, certificates, sort_order) " +
                                    "VALUES (?,?,?,?,?,?,?,?,?,?, COALESCE(?, '[]'::jsonb), COALESCE(?, '[]'::jsonb), COALESCE(?, '[]'::jsonb), (SELECT COALESCE(MAX(sort_order),0)+1 FROM members))",
                            slug, v.get("fullName"), v.get("position"), v.get("field"), v.get("major"), v.get("school"), v.get("yearLabel"), v.get("email"),
                            v.get("contactExtra"), v.get("shortBio"), exp, ach, cer);
                    AuditService.action(ctx, "PROFILE_CREATE", "PROFILE", id, Map.of("via", "import"), "Thêm hồ sơ công khai " + v.get("fullName") + " (nhập liệu)");
                    yield "Đã thêm hồ sơ (chưa có ảnh)";
                }
                Database.update("UPDATE members SET position = COALESCE(?, position), field = COALESCE(?, field), major = COALESCE(?, major), school = COALESCE(?, school), " +
                                "year_label = COALESCE(?, year_label), email = COALESCE(?, email), contact_extra = COALESCE(?, contact_extra), short_bio = COALESCE(?, short_bio), " +
                                "experiences = COALESCE(?, experiences), achievements = COALESCE(?, achievements), certificates = COALESCE(?, certificates), updated_at = NOW() WHERE id = ?",
                        v.get("position"), v.get("field"), v.get("major"), v.get("school"), v.get("yearLabel"), v.get("email"), v.get("contactExtra"), v.get("shortBio"), exp, ach, cer, cur.get("id"));
                AuditService.action(ctx, "PROFILE_UPDATE", "PROFILE", cur.get("id"), Map.of("via", "import"), "Cập nhật hồ sơ công khai " + cur.get("fullName") + " (nhập liệu)");
                yield "Đã cập nhật hồ sơ";
            }
            case "PROJECT" -> {
                long pid;
                if (cur == null) {
                    pid = Database.insert("INSERT INTO projects(title, category, year, description, sort_order) VALUES (?,?,?,?, (SELECT COALESCE(MAX(sort_order),0)+1 FROM projects))",
                            v.get("title"), v.get("category"), v.get("year"), v.get("description"));
                } else {
                    pid = ((Number) cur.get("id")).longValue();
                    Database.update("UPDATE projects SET category = COALESCE(?, category), year = COALESCE(?, year), description = COALESCE(?, description), updated_at = NOW() WHERE id = ?",
                            v.get("category"), v.get("year"), v.get("description"), pid);
                }
                if (v.get("members") != null) {
                    Database.update("DELETE FROM project_members WHERE project_id = ?", pid);
                    int o = 1;
                    for (var m : (List<Map<String, String>>) v.get("members")) {
                        Database.update("INSERT INTO project_members(project_id, member_id, member_name, responsibility, sort_order) VALUES (?, (SELECT id FROM members WHERE full_name = ? LIMIT 1), ?, ?, ?)",
                                pid, m.get("memberName"), m.get("memberName"), blank(m.get("responsibility")), o++);
                    }
                }
                AuditService.action(ctx, cur == null ? "PROJECT_CREATE" : "PROJECT_UPDATE", "PROJECT", pid, Map.of("via", "import"),
                        (cur == null ? "Thêm" : "Cập nhật") + " dự án \"" + v.get("title") + "\" (nhập liệu)");
                yield cur == null ? "Đã thêm dự án" : "Đã cập nhật dự án";
            }
            case "ARTICLE" -> {
                long aid;
                LocalDate d = v.get("publishedDate") == null ? null : LocalDate.parse((String) v.get("publishedDate"));
                if (cur == null) {
                    aid = Database.insert("INSERT INTO articles(source, published_date, title, summary, url, status, submitted_by, submitted_name) VALUES (?,?,?,?,?, 'PENDING', ?, ?)",
                            v.get("source"), d, v.get("title"), v.get("summary"), v.get("url"), ctx.user.id(), ctx.user.fullName());
                } else {
                    aid = ((Number) cur.get("id")).longValue();
                    Database.update("UPDATE articles SET source = COALESCE(?, source), published_date = COALESCE(?, published_date), summary = COALESCE(?, summary), url = COALESCE(?, url), updated_at = NOW() WHERE id = ?",
                            v.get("source"), d, v.get("summary"), v.get("url"), aid);
                }
                if (v.get("members") != null) {
                    for (String n : (List<String>) v.get("members")) {
                        Database.update("INSERT INTO article_members(article_id, member_id) SELECT ?, id FROM members WHERE full_name = ? ON CONFLICT DO NOTHING", aid, n);
                    }
                }
                AuditService.action(ctx, cur == null ? "ARTICLE_CREATE" : "ARTICLE_UPDATE", "ARTICLE", aid, Map.of("via", "import"),
                        (cur == null ? "Thêm bài báo chờ duyệt" : "Cập nhật bài báo") + " \"" + trimTo((String) v.get("title"), 80) + "\" (nhập liệu)");
                yield cur == null ? "Đã thêm, chờ duyệt ở mục Duyệt bài báo" : "Đã cập nhật bài báo";
            }
            case "EVENT" -> {
                LocalDate d = v.get("eventDate") == null ? null : LocalDate.parse((String) v.get("eventDate"));
                long eid;
                if (cur == null) {
                    eid = Database.insert("INSERT INTO events(title, event_date, location, registrations, description) VALUES (?,?,?, COALESCE(?, 0), ?)",
                            v.get("title"), d, v.get("location"), v.get("registrations"), v.get("description"));
                } else {
                    eid = ((Number) cur.get("id")).longValue();
                    Database.update("UPDATE events SET event_date = COALESCE(?, event_date), location = COALESCE(?, location), registrations = COALESCE(?, registrations), description = COALESCE(?, description) WHERE id = ?",
                            d, v.get("location"), v.get("registrations"), v.get("description"), eid);
                }
                AuditService.action(ctx, cur == null ? "EVENT_CREATE" : "EVENT_UPDATE", "EVENT", eid, Map.of("via", "import"),
                        (cur == null ? "Tạo" : "Cập nhật") + " sự kiện \"" + v.get("title") + "\" (nhập liệu)");
                yield cur == null ? "Đã thêm sự kiện" : "Đã cập nhật sự kiện";
            }
            case "CANDIDATE" -> {
                long cid;
                if (cur == null) {
                    cid = Database.insert("INSERT INTO candidates(full_name, school, year_label, strength, score, email, phone, note, source) VALUES (?,?,?,?,?,?,?,?, 'Nhập liệu')",
                            v.get("fullName"), v.get("school"), v.get("yearLabel"), v.get("strength"), v.get("score"), v.get("email"), v.get("phone"), v.get("note"));
                } else {
                    cid = ((Number) cur.get("id")).longValue();
                    Database.update("UPDATE candidates SET school = COALESCE(?, school), year_label = COALESCE(?, year_label), strength = COALESCE(?, strength), score = COALESCE(?, score), " +
                                    "email = COALESCE(?, email), phone = COALESCE(?, phone), note = COALESCE(?, note), updated_at = NOW() WHERE id = ?",
                            v.get("school"), v.get("yearLabel"), v.get("strength"), v.get("score"), v.get("email"), v.get("phone"), v.get("note"), cid);
                }
                AuditService.action(ctx, cur == null ? "PROSPECT_CREATE" : "PROSPECT_UPDATE", "CANDIDATE", cid, Map.of("via", "import"),
                        (cur == null ? "Thêm" : "Cập nhật") + " thí sinh tiềm năng " + v.get("fullName") + " (nhập liệu)");
                yield cur == null ? "Đã thêm ứng viên" : "Đã cập nhật ứng viên";
            }
            default -> throw ApiException.badRequest("Loại dữ liệu không hỗ trợ");
        });
    }

    static String uniqueSlug(String base) {
        String s = base.isEmpty() ? "thanh-vien" : base;
        String u = s;
        int i = 1;
        while (Database.count("SELECT COUNT(*) FROM members WHERE slug = ?", u) > 0) u = s + "-" + (++i);
        return u;
    }

    public static Map<String, Object> apply(long id, Ctx ctx) {
        Batch b = load(id, false);
        if ("DISCARDED".equals(b.row().get("status"))) throw ApiException.conflict("Lô đã xóa");
        List<Map<String, Object>> rows = buildRows(b, new Context()).stream()
                .filter(r -> Boolean.TRUE.equals(r.get("selected")) && ("CREATE".equals(r.get("action")) || "UPDATE".equals(r.get("action")))).toList();
        if (rows.isEmpty()) throw ApiException.badRequest("Chưa chọn dòng hợp lệ nào để nạp");
        for (String kind : new LinkedHashSet<>(rows.stream().map(r -> (String) r.get("kind")).toList())) {
            if (!ctx.can(KINDS.get(kind).perm())) throw new ApiException(403, "Bạn không có quyền nạp " + KINDS.get(kind).label());
        }
        int ok = 0, failed = 0;
        List<Map<String, Object>> errors = new ArrayList<>();
        List<Map<String, Object>> accounts = new ArrayList<>();
        ObjectNode result = Json.obj();
        for (var r : rows) {
            String kind = (String) r.get("kind");
            @SuppressWarnings("unchecked") Map<String, String> raw = (Map<String, String>) r.get("raw");
            // Tính lại ngay trước khi ghi (dữ liệu có thể vừa đổi, tên đăng nhập tự sinh không trùng)
            Eval fresh = EVAL.get(kind).apply(raw, new Context());
            ObjectNode st = result.putObject((String) r.get("key"));
            try {
                if ("ERROR".equals(fresh.action)) throw ApiException.badRequest(String.join("; ", fresh.errors));
                String msg = "SAME".equals(fresh.action) ? "Không đổi" : applyRow(kind, fresh, ctx, accounts);
                st.put("appliedAt", java.time.Instant.now().toString()).put("result", msg).put("selected", false);
                if (!"SAME".equals(fresh.action)) ok++;
            } catch (Exception e) {
                failed++;
                errors.add(Map.of("key", r.get("key"), "rowNo", r.get("rowNo"), "sheet", r.get("sheet"), "message", String.valueOf(e.getMessage())));
                st.put("error", String.valueOf(e.getMessage()));
            }
        }
        final int okF = ok, failedF = failed;
        Database.tx(() -> {
            Batch fresh = load(id, true);
            result.fields().forEachRemaining(e -> {
                ObjectNode cur = fresh.state().has(e.getKey()) ? (ObjectNode) fresh.state().get(e.getKey()) : fresh.state().putObject(e.getKey());
                cur.setAll((ObjectNode) e.getValue());
                if (!e.getValue().has("error")) cur.remove("error");
            });
            int total = buildRows(fresh, new Context()).size();
            long applied = 0;
            for (JsonNode s : fresh.state()) if (s.hasNonNull("appliedAt")) applied++;
            Database.update("UPDATE import_batches SET row_state = ?::jsonb, status = ?, applied_count = ?, applied_at = NOW(), updated_at = NOW() WHERE id = ?",
                    fresh.state().toString(), applied >= total ? "APPLIED" : "PARTIAL", (int) applied, id);
            return null;
        });
        AuditService.action(ctx, "IMPORT_APPLY", "IMPORT", id, Map.of("ok", okF, "failed", failedF), "Nạp lô nhập liệu #" + id + ": " + okF + " dòng thành công, " + failedF + " lỗi");
        Map<String, Object> out = new LinkedHashMap<>(get(id));
        out.put("ok", okF);
        out.put("failed", failedF);
        out.put("errors", errors);
        out.put("createdAccounts", accounts);
        return out;
    }

    /** Tạo slug không dấu (dùng chung với ContentAdminController). */
    static final class ContentSlug {
        static String slugify(String s) {
            return norm(s).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        }
    }

    static boolean canApply(AuthUser u, String kind) {
        return Permissions.has(u.role(), KINDS.get(kind).perm());
    }
}
