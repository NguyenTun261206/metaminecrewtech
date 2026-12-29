package vn.metamindcrew.util;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Đọc/ghi file Excel (.xlsx) và Word (.docx) bằng JDK thuần (một file xlsx/docx là gói zip chứa XML).
 * Đủ cho nhập liệu (đọc chữ trong ô, bảng trong Word) và xuất danh sách — không cần Apache POI.
 */
public final class Xlsx {
    public static final int MAX_SHEETS = 10;
    public static final int MAX_ROWS = 2000;
    public static final int MAX_COLS = 40;

    private Xlsx() {}

    public record Sheet(String name, List<List<String>> grid) {}

    // ============================ GHI ============================

    /** Một bảng tính: dòng tiêu đề (đậm, nền đỏ), ghi chú ở dòng 1, dữ liệu từ dòng 3. */
    public static byte[] write(String sheetName, String note, List<String> headers, List<List<Object>> rows, int[] widths) {
        StringBuilder sheet = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">")
                .append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"3\" topLeftCell=\"A4\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>")
                .append("<cols>");
        for (int i = 0; i < headers.size(); i++) {
            int w = widths != null && i < widths.length ? widths[i] : 18;
            sheet.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1).append("\" width=\"").append(w).append("\" customWidth=\"1\"/>");
        }
        sheet.append("</cols><sheetData>");
        int r = 1;
        if (note != null) {
            sheet.append("<row r=\"1\" ht=\"34\" customHeight=\"1\">").append(cell(0, 1, note, 3)).append("</row>");
        }
        r = 3;
        sheet.append("<row r=\"3\">");
        for (int i = 0; i < headers.size(); i++) sheet.append(cell(i, 3, headers.get(i), 1));
        sheet.append("</row>");
        for (List<Object> row : rows) {
            r++;
            sheet.append("<row r=\"").append(r).append("\">");
            for (int i = 0; i < row.size(); i++) sheet.append(cell(i, r, row.get(i), 0));
            sheet.append("</row>");
        }
        sheet.append("</sheetData>");
        if (note != null && headers.size() > 1) sheet.append("<mergeCells count=\"1\"><mergeCell ref=\"A1:").append(col(headers.size() - 1)).append("1\"/></mergeCells>");
        sheet.append("<autoFilter ref=\"A3:").append(col(headers.size() - 1)).append(Math.max(3, r)).append("\"/>");
        sheet.append("</worksheet>");

        String styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
                "<fonts count=\"3\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>" +
                "<font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>" +
                "<font><b/><sz val=\"11\"/><color rgb=\"FF760009\"/><name val=\"Calibri\"/></font></fonts>" +
                "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>" +
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF760009\"/></patternFill></fill></fills>" +
                "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs>" +
                "<cellXfs count=\"4\"><xf/><xf fontId=\"1\" fillId=\"2\" applyFont=\"1\" applyFill=\"1\"><alignment wrapText=\"1\" vertical=\"center\"/></xf>" +
                "<xf applyAlignment=\"1\"><alignment wrapText=\"1\" vertical=\"top\"/></xf>" +
                "<xf fontId=\"2\" applyFont=\"1\" applyAlignment=\"1\"><alignment wrapText=\"1\" vertical=\"center\"/></xf></cellXfs></styleSheet>";

        Map<String, String> files = new LinkedHashMap<>();
        files.put("[Content_Types].xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
                "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/></Types>");
        files.put("_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
        files.put("xl/workbook.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
                "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"" + esc(sheetName.length() > 31 ? sheetName.substring(0, 31) : sheetName) +
                "\" sheetId=\"1\" r:id=\"rId1\"/></sheets><definedNames><definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"0\" hidden=\"1\">'" +
                esc(sheetName) + "'!$A$3:$" + col(headers.size() - 1) + "$" + Math.max(3, r) + "</definedName></definedNames></workbook>");
        files.put("xl/_rels/workbook.xml.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
                "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>");
        files.put("xl/styles.xml", styles);
        files.put("xl/worksheets/sheet1.xml", sheet.toString());

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bos)) {
            for (var e : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bos.toByteArray();
    }

    private static String cell(int c, int r, Object v, int style) {
        String ref = col(c) + r;
        String s = style > 0 ? " s=\"" + style + "\"" : "";
        if (v == null) return "<c r=\"" + ref + "\"" + s + "/>";
        if (v instanceof Number n) return "<c r=\"" + ref + "\"" + s + "><v>" + n + "</v></c>";
        String text = String.valueOf(v);
        // Chống chèn công thức khi mở bằng Excel (=, +, -, @ ở đầu)
        if (!text.isEmpty() && "=+-@".indexOf(text.charAt(0)) >= 0) text = "'" + text;
        return "<c r=\"" + ref + "\" t=\"inlineStr\"" + s + "><is><t xml:space=\"preserve\">" + esc(text) + "</t></is></c>";
    }

    static String col(int i) {
        StringBuilder sb = new StringBuilder();
        i++;
        while (i > 0) {
            int m = (i - 1) % 26;
            sb.insert(0, (char) ('A' + m));
            i = (i - 1) / 26;
        }
        return sb.toString();
    }

    private static String esc(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                default -> { if (ch >= 0x20 || ch == '\n' || ch == '\t' || ch == '\r') sb.append(ch); }
            }
        }
        return sb.toString();
    }

    // ============================ ĐỌC ============================

    private static Map<String, byte[]> unzip(byte[] data, long maxTotal) throws IOException {
        Map<String, byte[]> out = new HashMap<>();
        long total = 0;
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                byte[] b = zin.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, maxTotal - total + 1));
                total += b.length;
                if (total > maxTotal) throw new IOException("File giải nén quá lớn");
                out.put(e.getName(), b);
            }
        }
        return out;
    }

    private static Document xml(byte[] b) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(false);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); // chống XXE
        f.setXIncludeAware(false);
        f.setExpandEntityReferences(false);
        DocumentBuilder db = f.newDocumentBuilder();
        return db.parse(new ByteArrayInputStream(b));
    }

    /** Đọc các trang tính của file .xlsx thành lưới chữ. */
    public static List<Sheet> readXlsx(byte[] data) {
        try {
            Map<String, byte[]> z = unzip(data, 60L * 1024 * 1024);
            if (!z.containsKey("xl/workbook.xml")) throw new IllegalArgumentException("Không phải file Excel .xlsx");
            List<String> shared = new ArrayList<>();
            if (z.containsKey("xl/sharedStrings.xml")) {
                NodeList sis = xml(z.get("xl/sharedStrings.xml")).getElementsByTagName("si");
                for (int i = 0; i < sis.getLength(); i++) shared.add(textOf((Element) sis.item(i), "t"));
            }
            Set<Integer> dateStyles = dateStyles(z.get("xl/styles.xml"));
            Map<String, String> rels = new HashMap<>();
            if (z.containsKey("xl/_rels/workbook.xml.rels")) {
                NodeList rs = xml(z.get("xl/_rels/workbook.xml.rels")).getElementsByTagName("Relationship");
                for (int i = 0; i < rs.getLength(); i++) {
                    Element e = (Element) rs.item(i);
                    String t = e.getAttribute("Target");
                    rels.put(e.getAttribute("Id"), t.startsWith("/") ? t.substring(1) : "xl/" + t);
                }
            }
            NodeList sheets = xml(z.get("xl/workbook.xml")).getElementsByTagName("sheet");
            List<Sheet> out = new ArrayList<>();
            for (int i = 0; i < sheets.getLength() && out.size() < MAX_SHEETS; i++) {
                Element s = (Element) sheets.item(i);
                if ("hidden".equals(s.getAttribute("state")) || "veryHidden".equals(s.getAttribute("state"))) continue;
                String path = rels.getOrDefault(s.getAttribute("r:id"), "xl/worksheets/sheet" + (i + 1) + ".xml");
                byte[] sx = z.get(path);
                if (sx == null) continue;
                List<List<String>> grid = trim(readSheet(xml(sx), shared, dateStyles));
                if (!grid.isEmpty()) out.add(new Sheet(s.getAttribute("name"), grid));
            }
            return out;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Không đọc được file Excel: " + e.getMessage());
        }
    }

    private static Set<Integer> dateStyles(byte[] styles) throws Exception {
        Set<Integer> out = new HashSet<>();
        if (styles == null) return out;
        Document d = xml(styles);
        Set<Integer> customDate = new HashSet<>();
        NodeList fmts = d.getElementsByTagName("numFmt");
        for (int i = 0; i < fmts.getLength(); i++) {
            Element f = (Element) fmts.item(i);
            String code = f.getAttribute("formatCode").toLowerCase().replaceAll("\"[^\"]*\"|\\[[^]]*]", "");
            if (code.matches(".*[dy].*") || code.matches(".*m+.*y.*")) customDate.add(Integer.parseInt(f.getAttribute("numFmtId")));
        }
        NodeList xfsParents = d.getElementsByTagName("cellXfs");
        if (xfsParents.getLength() == 0) return out;
        NodeList xfs = ((Element) xfsParents.item(0)).getElementsByTagName("xf");
        for (int i = 0; i < xfs.getLength(); i++) {
            String id = ((Element) xfs.item(i)).getAttribute("numFmtId");
            int n = id.isEmpty() ? 0 : Integer.parseInt(id);
            if ((n >= 14 && n <= 22) || (n >= 45 && n <= 47) || customDate.contains(n)) out.add(i);
        }
        return out;
    }

    private static List<List<String>> readSheet(Document d, List<String> shared, Set<Integer> dateStyles) {
        List<List<String>> grid = new ArrayList<>();
        NodeList rows = d.getElementsByTagName("row");
        for (int i = 0; i < rows.getLength() && grid.size() < MAX_ROWS + 10; i++) {
            Element row = (Element) rows.item(i);
            int rIdx = row.hasAttribute("r") ? Integer.parseInt(row.getAttribute("r")) - 1 : grid.size();
            if (rIdx > MAX_ROWS + 50) break;
            while (grid.size() <= rIdx) grid.add(new ArrayList<>());
            List<String> line = grid.get(rIdx);
            NodeList cells = row.getElementsByTagName("c");
            for (int j = 0; j < cells.getLength(); j++) {
                Element c = (Element) cells.item(j);
                int ci = c.hasAttribute("r") ? colIndex(c.getAttribute("r")) : line.size();
                if (ci >= MAX_COLS) continue;
                String type = c.getAttribute("t");
                String v = textOf(c, "v");
                String text;
                if ("s".equals(type)) text = v.isEmpty() ? "" : shared.get(Integer.parseInt(v.trim()));
                else if ("inlineStr".equals(type)) text = textOf(c, "t");
                else if ("b".equals(type)) text = "1".equals(v) ? "Có" : "Không";
                else if ("e".equals(type)) text = "";
                else {
                    text = v;
                    String st = c.getAttribute("s");
                    if (!v.isEmpty() && !st.isEmpty() && dateStyles.contains(Integer.parseInt(st))) {
                        try {
                            LocalDate date = LocalDate.of(1899, 12, 30).plusDays((long) Double.parseDouble(v));
                            text = String.format("%02d/%02d/%d", date.getDayOfMonth(), date.getMonthValue(), date.getYear());
                        } catch (NumberFormatException ignored) {}
                    } else if (v.matches("-?\\d+\\.0+")) {
                        text = v.substring(0, v.indexOf('.'));
                    }
                }
                while (line.size() <= ci) line.add("");
                line.set(ci, text.replaceAll("\\s+", " ").trim());
            }
        }
        return grid;
    }

    private static int colIndex(String ref) {
        int n = 0;
        for (char ch : ref.toCharArray()) {
            if (!Character.isLetter(ch)) break;
            n = n * 26 + (Character.toUpperCase(ch) - 'A' + 1);
        }
        return n - 1;
    }

    private static String textOf(Element e, String tag) {
        NodeList ts = e.getElementsByTagName(tag);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ts.getLength(); i++) {
            Node n = ts.item(i);
            // bỏ phần phiên âm (rPh) trong chuỗi chia sẻ
            if (n.getParentNode() != null && "rPh".equals(n.getParentNode().getNodeName())) continue;
            sb.append(n.getTextContent());
        }
        return sb.toString();
    }

    /** Word: các bảng (mỗi bảng thành 1 lưới) + toàn bộ chữ (để AI đọc khi không có bảng). */
    public record Docx(List<Sheet> tables, String text) {}

    public static Docx readDocx(byte[] data) {
        try {
            Map<String, byte[]> z = unzip(data, 60L * 1024 * 1024);
            byte[] doc = z.get("word/document.xml");
            if (doc == null) throw new IllegalArgumentException("Không phải file Word .docx");
            Document d = xml(doc);
            List<Sheet> tables = new ArrayList<>();
            NodeList tbls = d.getElementsByTagName("w:tbl");
            for (int i = 0; i < tbls.getLength() && tables.size() < MAX_SHEETS; i++) {
                Element tbl = (Element) tbls.item(i);
                if (tbl.getParentNode() != null && hasAncestor(tbl, "w:tbl")) continue; // bỏ bảng lồng
                List<List<String>> grid = new ArrayList<>();
                for (Node tr = tbl.getFirstChild(); tr != null; tr = tr.getNextSibling()) {
                    if (!"w:tr".equals(tr.getNodeName())) continue;
                    List<String> line = new ArrayList<>();
                    for (Node tc = tr.getFirstChild(); tc != null; tc = tc.getNextSibling()) {
                        if ("w:tc".equals(tc.getNodeName())) line.add(paragraphText((Element) tc).replaceAll("\\s+", " ").trim());
                    }
                    grid.add(line);
                }
                grid = trim(grid);
                if (grid.size() >= 2) tables.add(new Sheet("Bảng " + (tables.size() + 1), grid));
            }
            return new Docx(tables, paragraphText(d.getDocumentElement()).trim());
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Không đọc được file Word: " + e.getMessage());
        }
    }

    private static boolean hasAncestor(Node n, String name) {
        for (Node p = n.getParentNode(); p != null; p = p.getParentNode()) if (name.equals(p.getNodeName())) return true;
        return false;
    }

    private static String paragraphText(Element root) {
        StringBuilder sb = new StringBuilder();
        NodeList ps = root.getElementsByTagName("w:p");
        for (int i = 0; i < ps.getLength(); i++) {
            NodeList ts = ((Element) ps.item(i)).getElementsByTagName("w:t");
            for (int j = 0; j < ts.getLength(); j++) sb.append(ts.item(j).getTextContent());
            sb.append('\n');
        }
        return sb.toString();
    }

    /** Bảng dán từ Excel (Tab) hoặc CSV (dấu phẩy / chấm phẩy, có ngoặc kép). */
    public static List<List<String>> parseDelimited(String text) {
        String t = text.replace("\r\n", "\n").replace('\r', '\n');
        if (t.startsWith("\uFEFF")) t = t.substring(1);
        String firstLine = t.contains("\n") ? t.substring(0, t.indexOf('\n')) : t;
        char sep = firstLine.contains("\t") ? '\t' : count(firstLine, ';') > count(firstLine, ',') ? ';' : ',';
        List<List<String>> grid = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < t.length() && t.charAt(i + 1) == '"') { cell.append('"'); i++; }
                else if (ch == '"') quoted = false;
                else cell.append(ch);
            } else if (ch == '"' && cell.length() == 0) quoted = true;
            else if (ch == sep) { row.add(cell.toString().trim()); cell.setLength(0); }
            else if (ch == '\n') { row.add(cell.toString().trim()); cell.setLength(0); grid.add(row); row = new ArrayList<>(); }
            else cell.append(ch);
            if (grid.size() > MAX_ROWS + 10) break;
        }
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString().trim()); grid.add(row); }
        for (List<String> r : grid) while (r.size() > MAX_COLS) r.remove(r.size() - 1);
        return trim(grid);
    }

    private static int count(String s, char c) {
        int n = 0;
        for (char x : s.toCharArray()) if (x == c) n++;
        return n;
    }

    /** Bỏ dòng trống cuối, cột trống bên phải, cân độ rộng các dòng. */
    public static List<List<String>> trim(List<List<String>> grid) {
        int last = grid.size() - 1;
        while (last >= 0 && grid.get(last).stream().allMatch(x -> x == null || x.isBlank())) last--;
        List<List<String>> rows = new ArrayList<>(grid.subList(0, last + 1));
        int width = 0;
        for (List<String> r : rows) {
            int w = r.size();
            while (w > 0 && (r.get(w - 1) == null || r.get(w - 1).isBlank())) w--;
            width = Math.max(width, w);
        }
        List<List<String>> out = new ArrayList<>();
        for (List<String> r : rows) {
            List<String> line = new ArrayList<>();
            for (int i = 0; i < width; i++) line.add(i < r.size() && r.get(i) != null ? r.get(i) : "");
            out.add(line);
        }
        return out;
    }
}
