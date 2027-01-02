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
 * Trợ lý hỏi đáp (v12.3). Khác bản cũ "nhét hết dữ liệu vào lời nhắc":
 * <ul>
 *   <li>Tìm đúng phần liên quan (thành viên, dự án, sự kiện, bài báo, bài cộng đồng, tài liệu, việc làm, khóa học,
 *       thử thách, nhóm học, mentor) theo từ khóa không dấu, kèm đường dẫn để trả lời có nguồn.</li>
 *   <li>Hiểu câu hỏi nối tiếp nhờ nhớ vài lượt trước của cuộc trò chuyện.</li>
 *   <li>Sổ tay cách dùng web (đăng ký, xác thực email, đăng dự án…) + câu hỏi thường gặp do Admin soạn.</li>
 *   <li>Biết người đang hỏi (nếu đã đăng nhập): sự kiện đã đăng ký, điểm, việc đang chờ.</li>
 *   <li>Không có AI (chưa có khóa hoặc AI lỗi) vẫn trả lời được từ sổ tay, câu hỏi thường gặp và kết quả tìm kiếm.</li>
 * </ul>
 */
public final class AssistantService {
    private AssistantService() {}

    /** Sổ tay cách dùng web: [từ khóa không dấu cách nhau |, tiêu đề, câu trả lời, đường dẫn]. */
    static final String[][] HELP = {
            {"dang ky|tham gia cong dong|gia nhap|tao tai khoan|lam thanh vien", "Đăng ký thành viên",
                    "Bấm **Đăng ký vào cộng đồng** ở góc trên, điền họ tên, tên đăng nhập, email, chọn trường rồi đặt mật khẩu. Có thể bấm **Đăng ký bằng Google** cho nhanh. Đăng ký xong web gửi mã 6 số vào email để xác thực.", "dang-ky.html"},
            {"xac thuc email|ma xac thuc|khong nhan duoc ma|ma 6 so|verify", "Xác thực email",
                    "Mở menu tài khoản (góc phải trên) › **Xác thực email** › **Gửi mã**, nhập mã 6 số trong thư (xem cả mục Thư rác). Mã có hiệu lực 30 phút. Chưa xác thực vẫn xem và sửa hồ sơ được, nhưng chưa đăng bài, chat hay đăng ký sự kiện được.", null},
            {"quen mat khau|lay lai mat khau|doi mat khau|reset", "Quên / đổi mật khẩu",
                    "Quên mật khẩu: ở trang Đăng nhập bấm **Quên mật khẩu?**, nhập email để nhận đường dẫn đặt lại (30 phút). Đổi mật khẩu: menu tài khoản › **Đổi mật khẩu**.", "quen-mat-khau.html"},
            {"google|dang nhap bang google|gan google", "Đăng nhập bằng Google",
                    "Ở trang Đăng nhập hoặc Đăng ký bấm nút Google. Đã có tài khoản thì gắn Google ở menu tài khoản › **Gắn tài khoản Google** để lần sau vào bằng một chạm.", "dang-nhap.html"},
            {"xac thuc 2 lop|2fa|bao mat tai khoan|authenticator", "Xác thực 2 lớp",
                    "Menu tài khoản › **Xác thực 2 lớp**, quét mã QR bằng Google Authenticator và cất 8 mã dự phòng.", null},
            {"ho so|gioi thieu ban than|hien tren trang gioi thieu|ho so cong khai", "Hồ sơ công khai",
                    "Vào **Tài khoản của tôi › Hồ sơ công khai**, điền vai trò, trường, kinh nghiệm, thành tích, chứng chỉ rồi gửi. Thành viên chờ Admin/Leader duyệt; Leader và Admin lưu là hiện ngay trên trang Giới thiệu.", "tai-khoan.html#ho-so"},
            {"dang du an|tao du an|them du an|du an cua toi|gioi thieu du an", "Đăng dự án",
                    "Vào **Tài khoản của tôi › Dự án của tôi › Đăng dự án mới** (hoặc nút **Đăng dự án của bạn** ở trang Dự án). Dự án hiện công khai sau khi Admin/Leader duyệt; bạn là trưởng dự án, tự quản lý bảng việc và nhận người tham gia.", "tai-khoan.html#du-an"},
            {"tham gia du an|xin vao du an|muon tham gia", "Tham gia dự án",
                    "Mở dự án ở trang **Dự án**, bấm **Muốn tham gia** và ghi vài dòng giới thiệu. Trưởng dự án duyệt xong bạn nhận thông báo.", "du-an.html"},
            {"su kien|workshop|dang ky su kien|ve qr|ve su kien|ma qr|qr|diem danh|check in", "Sự kiện, vé và điểm danh",
                    "Xem và đăng ký ở trang **Sự kiện**. Đăng ký xong bạn có **vé QR** trong Tài khoản của tôi › Sự kiện của tôi; tới nơi đưa mã cho ban tổ chức quét để điểm danh và nhận chứng nhận.", "su-kien.html"},
            {"chung nhan|giay chung nhan|certificate", "Giấy chứng nhận",
                    "Chứng nhận tự cấp khi bạn được điểm danh ở sự kiện có bật chứng nhận. Xem và in ở **Tài khoản của tôi › Chứng nhận**; mỗi giấy có mã kiểm tra công khai.", "tai-khoan.html#chung-nhan"},
            {"cong dong|bang tin|dang bai|hoi dap|chia se kinh nghiem", "Bảng tin cộng đồng",
                    "Vào **Cộng đồng** để đăng bài Kinh nghiệm, Hỏi đáp, Tìm đồng đội hay Cơ hội. Bài Hỏi đáp có AI gợi ý lời giải và người hỏi chọn được câu trả lời hay nhất.", "cong-dong.html"},
            {"chat|nhan tin|kenh|tin nhan rieng", "Chat tổng",
                    "Vào **Chat tổng** để trò chuyện theo kênh (#chung, #hoi-dap-hoc-tap, #tim-dong-doi…), nhắn riêng 1-1, hoặc gõ **@tro-ly** kèm câu hỏi để hỏi trợ lý ngay trong kênh.", "chat.html"},
            {"tai lieu|thu vien|de thi|slide|giao trinh", "Thư viện tài liệu",
                    "Trang **Thư viện** có tài liệu thành viên chia sẻ (PDF, Word, slide…), tìm theo chủ đề và tải về. Bạn cũng chia sẻ được tài liệu của mình (tối đa 5MB/tệp).", "thu-vien.html"},
            {"mentor|nguoi huong dan|hoi 1 1|dat lich", "Mentor 1-1",
                    "Trang **Mentor** liệt kê người hướng dẫn theo kỹ năng; bấm đặt lịch hỏi 1-1, lịch hẹn tự vào Lịch chung kèm phòng họp trực tuyến.", "mentor.html"},
            {"thu thach|cuoc thi|nop bai", "Thử thách",
                    "Trang **Thử thách** có đề do Leader đăng; nộp bài trước hạn, được chấm điểm và lên bảng xếp hạng.", "thu-thach.html"},
            {"khoa hoc|hoc online|bai hoc", "Khóa học mini",
                    "Trang **Khóa học** có các chuỗi bài học ngắn; học xong đủ bài được cấp chứng nhận.", "khoa-hoc.html"},
            {"nhom hoc|hoc nhom|on thi", "Nhóm học tập",
                    "Trang **Nhóm học** cho bạn tự lập hoặc tham gia nhóm ôn thi, có kênh chat riêng và hẹn buổi học chung.", "nhom-hoc.html"},
            {"y tuong|de xuat|gop y web", "Ý tưởng cộng đồng",
                    "Gửi ý tưởng ở trang **Ý tưởng**, mọi người bình chọn; ý tưởng tốt được Admin chuyển thành dự án.", "y-tuong.html"},
            {"viec lam|thuc tap|tuyen dung|cv|ung tuyen viec", "Việc làm và thực tập",
                    "Trang **Việc làm** có tin tuyển dụng, thực tập; ứng tuyển kèm CV. Bạn tạo CV từ hồ sơ ở trang **CV**.", "viec-lam.html"},
            {"diem thuong|doi qua|tich diem|bang xep hang", "Điểm thưởng và đổi quà",
                    "Điểm tự cộng khi bạn đăng bài, được chọn lời giải, điểm danh sự kiện, hoàn thành việc, khóa học… Xem và đổi quà ở menu tài khoản › **Điểm thưởng & đổi quà**.", "diem-thuong.html"},
            {"thong bao|chuong|tat thong bao|email thong bao|telegram", "Thông báo",
                    "Bấm chuông ở góc trên để xem thông báo. Chỉnh loại nào nhận trên web, qua email, âm thanh hay Telegram ở **Thông báo › Cài đặt thông báo**.", "thong-bao.html"},
            {"cai ung dung|app|dien thoai|cai len may", "Cài lên điện thoại",
                    "Mở menu tài khoản › **Cài ứng dụng lên máy** (trên iPhone: nút Chia sẻ › Thêm vào Màn hình chính).", null},
            {"ngon ngu|tieng anh|english|che do toi|dark mode", "Ngôn ngữ và chế độ tối",
                    "Dùng nút chọn ngôn ngữ (VI) và nút mặt trăng trên thanh đầu trang để đổi ngôn ngữ và chế độ tối.", null},
            {"lien he|ban dieu phoi|admin|hotline|zalo|nhan tin admin", "Liên hệ ban điều phối",
                    "Xem số điện thoại, email, mạng xã hội ở trang **Liên hệ**. Đã đăng nhập thì nhắn Admin ở **Tài khoản của tôi › Tin nhắn với Admin**.", "lien-he.html"},
            {"ung tuyen|xin vao nhom|don ung tuyen", "Đơn ứng tuyển",
                    "Điền đơn nhiều bước ở trang **Ứng tuyển**; ban điều phối xem và liên hệ lại, đơn được duyệt thì tài khoản tự được tạo.", "ung-tuyen.html"},
            {"tim kiem|tim nhanh|ctrl k", "Tìm nhanh",
                    "Bấm nút kính lúp hoặc **Ctrl + K** để tìm thành viên, dự án, sự kiện, bài viết, tài liệu; gõ không dấu vẫn ra.", null},
            {"passkey|van tay|face id|windows hello|dang nhap khong can mat khau", "Đăng nhập bằng passkey",
                    "Vào **Tài khoản của tôi › Bảo mật › Thêm passkey cho thiết bị này**, xác nhận bằng vân tay, khuôn mặt hoặc mã PIN. Lần sau ở trang Đăng nhập bấm **Đăng nhập bằng passkey**, không cần gõ mật khẩu.", "tai-khoan.html#bao-mat"},
            {"xoa tai khoan|huy tai khoan|roi cong dong|tai du lieu|xuat du lieu|du lieu cua toi", "Tải dữ liệu / xóa tài khoản",
                    "Ở **Tài khoản của tôi › Bảo mật**: bấm **Tải dữ liệu của tôi** để lấy tệp .zip; bấm **Yêu cầu xóa tài khoản** thì sau 7 ngày thông tin cá nhân bị xóa, trong 7 ngày đó hủy được.", "tai-khoan.html#bao-mat"},
            {"ke hoach|planner|len lich|lich hoc|tuan nay lam gi|muc tieu", "AI Planner – Kế hoạch của tôi",
                    "Trang **Kế hoạch của tôi** (AI Planner): nhập mục tiêu, trình độ, buổi rảnh và hạn chót, AI xếp kế hoạch theo tuần từ lộ trình, khóa học, sự kiện, mentor, dự án có trên web. Bấm **Đặt tất cả** để đăng ký và gửi đơn một lần, rồi **Bắt đầu kế hoạch**. Trễ việc thì AI tự dời lịch; bận thì bấm **Tuần này bận**; kẹt thì bấm **Bị kẹt**. 19:00 nhắc việc ngày mai, Telegram gõ /kehoach. Có **mẫu kế hoạch** dùng ngay, mời bạn **học cặp**, bật **Tự lái** để AI tự đặt chỗ và lập kế hoạch tiếp theo. Gõ thẳng cho trợ lý hoặc bot Telegram: \"xong SQL cơ bản\", \"tuần sau thêm 2 giờ ôn SQL\", \"tuần này bận\".", "ke-hoach.html"},
            {"lo trinh|hoc tu dau|bat dau hoc|roadmap", "Lộ trình học",
                    "Trang **Lộ trình học** có các chuỗi bước (khóa học, thử thách, dự án, tài liệu) theo thứ tự. Đăng nhập rồi bấm **Đánh dấu đã xong** ở từng bước để theo dõi tiến độ.", "lo-trinh.html"},
            {"ban hoc|ket noi|lam quen|hoc cung|tim ban", "Gợi ý bạn học",
                    "Mỗi thứ Hai web gợi ý 3 người có điểm chung (kỹ năng, trường, ngành, giờ rảnh) ở **Tài khoản của tôi › Bạn học & portfolio**. Bấm **Làm quen** để gửi lời chào soạn sẵn.", "tai-khoan.html#ban-hoc"},
            {"portfolio|ho so nang luc|link ca nhan|cv online", "Portfolio công khai",
                    "Bật **Công khai portfolio** ở **Tài khoản của tôi › Bạn học & portfolio** để có link dạng /@ten-dang-nhap gồm dự án, kỹ năng, chứng nhận; bấm **Lưu PDF** để nộp kèm CV.", "tai-khoan.html#portfolio"},
            {"web loi|bi sap|khong vao duoc|tinh trang|bao tri|uptime", "Tình trạng hệ thống",
                    "Xem máy chủ, database, email, trợ lý AI có chạy bình thường không và lịch sử sự cố ở trang **Tình trạng hệ thống**.", "tinh-trang.html"},
            {"co gi moi|tinh nang moi|cap nhat moi|phien ban", "Có gì mới",
                    "Các thay đổi mới của web được đăng ở trang **Có gì mới**.", "co-gi-moi.html"},
            {"telegram|nhan thong bao dien thoai", "Thông báo qua Telegram",
                    "Vào **Cài đặt thông báo › Kết nối Telegram**, mở bot và bấm Start. Sau đó có thể hỏi trợ lý ngay trong Telegram, gõ /sukien, /ve, /thongbao.", "thong-bao.html#cai-dat"},
            {"gap nguoi that|noi chuyen voi admin|lien he ban dieu phoi|nhan vien", "Gặp ban điều phối",
                    "Bấm **Gặp người thật** trong khung trợ lý để chuyển câu hỏi cho ban điều phối; đã đăng nhập thì câu trả lời về mục Tin nhắn với Admin.", null},
    };

    static final Set<String> STOP = Set.of("la", "gi", "cua", "toi", "ban", "nao", "co", "khong", "the", "nhu", "va", "cho", "minh", "hoi", "ve", "voi", "trong", "mot", "nhung", "cac", "nay", "do", "thi", "duoc", "de", "o", "tai", "khi", "bao", "nhieu", "ai", "sao", "lam", "giup", "xin", "chao", "oi", "a", "nhe", "em", "anh", "chi", "hay", "ra", "len", "di", "roi", "con", "nua", "dang", "da", "se", "can", "muon", "biet", "xem", "may", "tu", "den");

    static List<String> tokens(String q) {
        List<String> out = new ArrayList<>();
        for (String w : AiService.norm(q).split("[^a-z0-9]+")) if (w.length() >= 2 && !STOP.contains(w) && !out.contains(w)) out.add(w);
        return out.size() > 8 ? out.subList(0, 8) : out;
    }

    // ---------------- Tìm phần dữ liệu liên quan ----------------
    record Src(String kind, String label, String from, String title, String text, String link, String extra) {}

    static final List<Src> SOURCES = List.of(
            new Src("MEMBER", "Thành viên", "members WHERE is_key_member", "full_name",
                    "COALESCE(position,'') || ' ' || COALESCE(field,'') || ' ' || COALESCE(major,'') || ' ' || COALESCE(school,'') || ' ' || COALESCE(short_bio,'') || ' ' || experiences::text || ' ' || achievements::text || ' ' || certificates::text",
                    "'thanh-vien/' || slug",
                    "'Vai trò: ' || COALESCE(position,'') || '. ' || COALESCE(major,'') || COALESCE(', ' || school,'') || COALESCE(' (' || year_label || ')','') || '. Lĩnh vực: ' || COALESCE(field,'') || '. ' || COALESCE(short_bio,'') || ' Kinh nghiệm: ' || LEFT(experiences::text, 400) || ' Thành tích: ' || LEFT(achievements::text, 300) || ' Chứng chỉ: ' || LEFT(certificates::text, 200) || COALESCE(' Email: ' || email, '')"),
            new Src("PROJECT", "Dự án", "projects WHERE is_published", "title",
                    "COALESCE(description,'') || ' ' || COALESCE(content,'') || ' ' || COALESCE(category,'') || ' ' || COALESCE((SELECT string_agg(member_name || ' ' || COALESCE(responsibility,''), ' ') FROM project_members pm WHERE pm.project_id = projects.id), '')",
                    "COALESCE('du-an/' || slug, 'du-an-chi-tiet.html?id=' || id)",
                    "COALESCE(year::text, '') || ' · ' || CASE status WHEN 'DONE' THEN 'đã hoàn thành' WHEN 'PLANNING' THEN 'đang lên kế hoạch' ELSE 'đang thực hiện' END || CASE WHEN recruiting THEN ' · đang tìm người tham gia' ELSE '' END || '. ' || COALESCE(description,'') || ' ' || LEFT(COALESCE(content,''), 500) || ' Người tham gia: ' || COALESCE((SELECT string_agg(member_name || COALESCE(' (' || responsibility || ')',''), ', ') FROM project_members pm WHERE pm.project_id = projects.id), 'chưa ghi')"),
            new Src("EVENT", "Sự kiện", "events WHERE event_date >= CURRENT_DATE - 60", "title",
                    "COALESCE(description,'') || ' ' || COALESCE(location,'')", "'su-kien.html'",
                    "'Ngày ' || to_char(event_date, 'DD/MM/YYYY') || COALESCE(' ' || start_time, '') || COALESCE('–' || end_time, '') || CASE WHEN event_date < CURRENT_DATE THEN ' (đã diễn ra)' ELSE '' END || COALESCE(' tại ' || location, '') || CASE WHEN is_online THEN ' (trực tuyến)' ELSE '' END || CASE WHEN NOT is_open THEN ' · đã đóng đăng ký' ELSE '' END || COALESCE(' · tối đa ' || capacity || ' người', '') || '. ' || LEFT(COALESCE(description,''), 400)"),
            new Src("ARTICLE", "Bài báo", "articles WHERE status = 'APPROVED'", "title", "COALESCE(summary,'') || ' ' || COALESCE(source,'')", "COALESCE(url, 'bai-bao.html')",
                    "COALESCE(source,'') || COALESCE(' · ' || to_char(published_date, 'DD/MM/YYYY'), '') || '. ' || LEFT(COALESCE(summary,''), 300)"),
            new Src("POST", "Bài cộng đồng", "community_posts WHERE status = 'PUBLISHED'", "title", "body || ' ' || COALESCE(tags,'')", "'cong-dong.html?post=' || id",
                    "CASE WHEN solved_comment_id IS NOT NULL THEN '(đã có lời giải) ' ELSE '' END || LEFT(body, 350)"),
            new Src("DOC", "Tài liệu", "documents WHERE status = 'PUBLISHED'", "title", "COALESCE(description,'') || ' ' || COALESCE(tags,'') || ' ' || COALESCE(category,'')", "'thu-vien.html?q=' || id",
                    "LEFT(COALESCE(description,''), 250) || COALESCE(' · thẻ: ' || tags, '')"),
            new Src("JOB", "Việc làm", "jobs WHERE status = 'OPEN'", "title", "company || ' ' || COALESCE(description,'') || ' ' || COALESCE(skills,'') || ' ' || COALESCE(location,'')", "'viec-lam.html?id=' || id",
                    "company || COALESCE(' · ' || location, '') || COALESCE(' · ' || salary, '') || COALESCE(' · hạn ' || to_char(deadline, 'DD/MM/YYYY'), '') || '. ' || LEFT(COALESCE(description,''), 250) || COALESCE(' Kỹ năng: ' || skills, '')"),
            new Src("COURSE", "Khóa học", "courses WHERE is_published", "title", "COALESCE(description,'')", "'khoa-hoc.html'", "LEFT(COALESCE(description,''), 250)"),
            new Src("CHALLENGE", "Thử thách", "challenges WHERE deadline IS NULL OR deadline >= NOW() - INTERVAL '30 days'", "title", "COALESCE(body,'')", "'thu-thach.html'",
                    "COALESCE('Hạn ' || to_char(deadline, 'DD/MM/YYYY') || '. ', '') || LEFT(COALESCE(body,''), 250)"),
            new Src("STUDY", "Nhóm học", "study_groups WHERE is_open", "name", "COALESCE(topic,'') || ' ' || COALESCE(description,'')", "'nhom-hoc.html?id=' || id",
                    "COALESCE(topic,'') || '. ' || LEFT(COALESCE(description,''), 200)"),
            new Src("PATH", "Lộ trình", "learning_paths WHERE is_published", "title", "COALESCE(description,'') || ' ' || COALESCE((SELECT string_agg(s.title, ' ') FROM learning_path_steps s WHERE s.path_id = learning_paths.id), '')",
                    "'lo-trinh.html?id=' || id", "CASE level WHEN 'BASIC' THEN 'Cơ bản' WHEN 'MID' THEN 'Trung bình' ELSE 'Nâng cao' END || ' · ' || (SELECT COUNT(*) FROM learning_path_steps s WHERE s.path_id = learning_paths.id) || ' bước: ' || " +
                    "COALESCE((SELECT string_agg(s.title, ' → ' ORDER BY s.sort_order) FROM learning_path_steps s WHERE s.path_id = learning_paths.id), '') || '. ' || LEFT(COALESCE(description,''), 250)"),
            new Src("MENTOR", "Mentor", "mentors JOIN users ON users.id = mentors.user_id WHERE mentors.active", "users.full_name", "COALESCE(mentors.skills,'') || ' ' || COALESCE(mentors.bio,'')", "'mentor.html'",
                    "'Kỹ năng: ' || COALESCE(mentors.skills,'') || '. ' || LEFT(COALESCE(mentors.bio,''), 200) || COALESCE(' Rảnh: ' || mentors.availability, '')")
    );

    static List<Map<String, Object>> retrieve(List<String> toks, int perSource, int total) {
        List<Map<String, Object>> all = new ArrayList<>();
        if (toks.isEmpty()) return all;
        for (Src s : SOURCES) {
            StringBuilder score = new StringBuilder("0");
            List<Object> args = new ArrayList<>();
            // Khớp theo từ (không khớp nửa chữ: "ba" không khớp "bang"); từ dài từ 4 chữ cái cho khớp đầu từ ("thiet" khớp "thietke")
            String nt = "(' ' || regexp_replace(mmc_norm(" + s.title + "), '[^a-z0-9]+', ' ', 'g') || ' ')";
            String nx = "(' ' || regexp_replace(mmc_norm(" + s.text + "), '[^a-z0-9]+', ' ', 'g') || ' ')";
            for (String t : toks) {
                String pat = t.length() >= 4 ? "% " + t + "%" : "% " + t + " %";
                score.append(" + (CASE WHEN ").append(nt).append(" LIKE ? THEN 3 ELSE 0 END) + (CASE WHEN ").append(nx).append(" LIKE ? THEN 1 ELSE 0 END)");
                args.add(pat); args.add(pat);
            }
            args.add(perSource);
            try {
                List<Map<String, Object>> rows = Database.query("SELECT * FROM (SELECT " + s.title + " AS title, " + s.link + " AS link, " + s.extra + " AS info, (" + score + ") AS score FROM " + s.from + ") x " +
                        "WHERE score > 0 ORDER BY score DESC LIMIT ?", args.toArray());
                for (var r : rows) { r.put("kind", s.kind); r.put("label", s.label); all.add(r); }
            } catch (Exception e) {
                System.err.println("[Trợ lý] Bỏ qua nguồn " + s.kind + ": " + e.getMessage());
            }
        }
        // Câu hỏi nhiều từ: ưu tiên kết quả khớp nhiều từ
        all.sort((a, b) -> ((Number) b.get("score")).intValue() - ((Number) a.get("score")).intValue());
        int need = toks.size() >= 3 ? 2 : 1;
        List<Map<String, Object>> good = new ArrayList<>();
        for (var r : all) if (((Number) r.get("score")).intValue() >= need) good.add(r);
        return good.size() > total ? good.subList(0, total) : good;
    }

    // ---------------- Sổ tay + câu hỏi thường gặp ----------------
    record Help(String title, String answer, String link, int score, Long faqId) {}

    static List<Help> matchHelp(String q, List<String> toks) {
        String nq = " " + AiService.norm(q).replaceAll("[^a-z0-9]+", " ") + " ";
        List<Help> out = new ArrayList<>();
        for (String[] h : HELP) {
            int sc = 0;
            for (String k : h[0].split("\\|")) if (nq.contains(" " + k + " ") || (k.length() >= 5 && nq.contains(" " + k))) sc += k.contains(" ") ? 3 : 2;
            if (sc > 0) out.add(new Help(h[1], h[2], h[3], sc, null));
        }
        try {
            for (var f : Database.query("SELECT id, question, answer, keywords, link FROM assistant_faq WHERE enabled")) {
                String fq = AiService.norm((String) f.get("question")) + " " + AiService.norm(Objects.toString(f.get("keywords"), ""));
                int sc = 0;
                for (String t : toks) if ((" " + fq + " ").contains(" " + t + " ")) sc += 2; else if (fq.contains(t)) sc += 1;
                for (String k : Objects.toString(f.get("keywords"), "").split("[,|]")) { String kk = AiService.norm(k).trim(); if (kk.length() >= 3 && nq.contains(kk)) sc += 3; }
                if (sc >= Math.max(2, Math.min(4, toks.size()))) out.add(new Help((String) f.get("question"), (String) f.get("answer"), (String) f.get("link"), sc + 2, ((Number) f.get("id")).longValue()));
            }
        } catch (Exception ignored) { }
        out.sort((a, b) -> b.score - a.score);
        return out.size() > 4 ? out.subList(0, 4) : out;
    }

    // ---------------- Bối cảnh chung + người đang hỏi ----------------
    static String overview() {
        StringBuilder sb = new StringBuilder();
        try {
            sb.append("Số liệu: ").append(Database.count("SELECT COUNT(*) FROM users WHERE status = 'ACTIVE'")).append(" tài khoản thành viên, ")
                    .append(Database.count("SELECT COUNT(*) FROM projects WHERE is_published")).append(" dự án, ")
                    .append(Database.count("SELECT COUNT(*) FROM events WHERE event_date >= CURRENT_DATE")).append(" sự kiện sắp tới, ")
                    .append(Database.count("SELECT COUNT(DISTINCT school) FROM users WHERE school IS NOT NULL AND school <> ''")).append(" trường.\n");
            sb.append("Đội ngũ chủ chốt (trang Giới thiệu): ");
            List<String> ms = new ArrayList<>();
            for (var m : Database.query("SELECT full_name, position, slug FROM members WHERE is_key_member ORDER BY sort_order, id LIMIT 15"))
                ms.add(m.get("fullName") + (m.get("position") == null ? "" : " – " + m.get("position")) + " [thanh-vien/" + m.get("slug") + "]");
            sb.append(ms.isEmpty() ? "chưa cập nhật" : String.join("; ", ms)).append("\n");
            sb.append("Sự kiện sắp tới: ");
            List<String> ev = new ArrayList<>();
            for (var e : Database.query("SELECT title, event_date, location, start_time FROM events WHERE event_date >= CURRENT_DATE ORDER BY event_date LIMIT 5"))
                ev.add(e.get("title") + " (" + e.get("eventDate") + (e.get("startTime") == null ? "" : " " + String.valueOf(e.get("startTime")).substring(0, 5)) + (e.get("location") == null ? "" : ", " + e.get("location")) + ")");
            sb.append(ev.isEmpty() ? "chưa có" : String.join("; ", ev)).append(" [su-kien.html]\n");
            JsonNode c = SettingsService.get("contact");
            if (c != null) {
                List<String> parts = new ArrayList<>();
                for (String k : List.of("email", "phone", "phoneOwner", "hours", "facebook", "zalo", "telegram", "tiktok")) {
                    String v = c.path(k).asText("");
                    if (!v.isBlank()) parts.add(k + ": " + v);
                }
                if (!parts.isEmpty()) sb.append("Liên hệ ban điều phối: ").append(String.join(", ", parts)).append(" [lien-he.html]\n");
            }
            sb.append("Đăng ký thành viên: ").append(SettingsService.flag("registration_open", true) ? "đang mở [dang-ky.html]" : "đang tạm đóng").append("\n");
        } catch (Exception e) { System.err.println("[Trợ lý] " + e.getMessage()); }
        return sb.toString();
    }

    static String personal(AuthUser u) {
        if (u == null) return "Người hỏi: khách chưa đăng nhập.\n";
        StringBuilder sb = new StringBuilder();
        try {
            Map<String, Object> me = Database.queryOne("SELECT full_name, role, school, major, email_verified_at IS NOT NULL AS verified FROM users WHERE id = ?", u.id());
            sb.append("Người hỏi (chỉ dùng khi họ hỏi về bản thân): ").append(me.get("fullName")).append(", ")
                    .append("ADMIN".equals(me.get("role")) ? "Admin" : "LEADER".equals(me.get("role")) ? "Leader" : "thành viên")
                    .append(me.get("school") == null ? "" : ", " + me.get("school")).append(Boolean.TRUE.equals(me.get("verified")) ? "" : ", CHƯA xác thực email").append(".\n");
            List<String> ev = new ArrayList<>();
            for (var e : Database.query("SELECT e.title, e.event_date FROM event_registrations r JOIN events e ON e.id = r.event_id WHERE r.user_id = ? AND e.event_date >= CURRENT_DATE ORDER BY e.event_date LIMIT 5", u.id()))
                ev.add(e.get("title") + " (" + e.get("eventDate") + ")");
            if (!ev.isEmpty()) sb.append("Sự kiện họ đã đăng ký: ").append(String.join("; ", ev)).append(" [tai-khoan.html#su-kien]\n");
            Map<String, Object> pts = PointsService.summary(u.id());
            if (pts != null && pts.get("balance") != null) sb.append("Điểm thưởng hiện có: ").append(pts.get("balance")).append(" [diem-thuong.html]\n");
            long tasks = Database.count("SELECT COUNT(*) FROM group_tasks WHERE assignee_id = ? AND status <> 'DONE'", u.id());
            if (tasks > 0) sb.append("Việc được giao chưa xong: ").append(tasks).append(" [tai-khoan.html#viec]\n");
            List<String> prj = new ArrayList<>();
            for (var p : Database.query("SELECT title, review_status, is_published FROM projects WHERE leader_user_id = ? ORDER BY id DESC LIMIT 5", u.id()))
                prj.add(p.get("title") + " (" + ("PENDING".equals(p.get("reviewStatus")) ? "chờ duyệt" : "REJECTED".equals(p.get("reviewStatus")) ? "cần sửa" : Boolean.TRUE.equals(p.get("isPublished")) ? "đã đăng" : "ẩn") + ")");
            if (!prj.isEmpty()) sb.append("Dự án họ đăng: ").append(String.join("; ", prj)).append(" [tai-khoan.html#du-an]\n");
            long unread = Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL", u.id());
            if (unread > 0) sb.append("Thông báo chưa đọc: ").append(unread).append(" [thong-bao.html]\n");
            for (var t : Database.query("SELECT e.title, r.ticket_code FROM event_registrations r JOIN events e ON e.id = r.event_id WHERE r.user_id = ? AND e.event_date >= CURRENT_DATE AND r.ticket_code IS NOT NULL ORDER BY e.event_date LIMIT 3", u.id()))
                sb.append("Mã vé sự kiện ").append(t.get("title")).append(": ").append(t.get("ticketCode")).append(" [tai-khoan.html#su-kien]\n");
            List<String> lp = new ArrayList<>();
            for (var p : Database.query("SELECT p.title, COUNT(s.id) AS total, COUNT(pr.step_id) AS done FROM learning_paths p JOIN learning_path_steps s ON s.path_id = p.id " +
                    "LEFT JOIN learning_path_progress pr ON pr.step_id = s.id AND pr.user_id = ? WHERE p.is_published GROUP BY p.id, p.title HAVING COUNT(pr.step_id) > 0 LIMIT 3", u.id()))
                lp.add(p.get("title") + " " + p.get("done") + "/" + p.get("total") + " bước");
            if (!lp.isEmpty()) sb.append("Lộ trình đang học: ").append(String.join("; ", lp)).append(" [lo-trinh.html]\n");
            List<String> bd = new ArrayList<>();
            for (var b : Database.query("SELECT u.full_name FROM buddy_suggestions b JOIN users u ON u.id = b.buddy_id WHERE b.user_id = ? AND NOT b.dismissed ORDER BY b.week_key DESC, b.score DESC LIMIT 3", u.id()))
                bd.add((String) b.get("fullName"));
            if (!bd.isEmpty()) sb.append("Bạn học được gợi ý tuần này: ").append(String.join(", ", bd)).append(" [tai-khoan.html#ban-hoc]\n");
            Map<String, Object> plan = Database.queryOne("SELECT * FROM plans WHERE user_id = ? AND status = 'ACTIVE' ORDER BY id DESC LIMIT 1", u.id());
            if (plan != null) {
                int cw = PlannerService.currentWeek(plan);
                var st = PlannerService.stats(plan);
                List<String> wk = new ArrayList<>();
                for (var it : Database.query("SELECT title, slot, status, hours FROM plan_items WHERE plan_id = ? AND week = ? AND status <> 'SKIPPED' ORDER BY sort_order LIMIT 8", plan.get("id"), cw))
                    wk.add(("DONE".equals(it.get("status")) ? "[xong] " : "") + it.get("title") + (it.get("slot") != null ? " (" + it.get("slot") + ", " + it.get("hours") + "h)" : ""));
                sb.append("Kế hoạch AI Planner của người hỏi: \"").append(plan.get("goal")).append("\", tuần ").append(cw).append("/").append(plan.get("weeks"))
                        .append(", tiến độ ").append(st.get("percent")).append("%").append(st.get("forecast") != null ? ", dự báo xong " + st.get("forecast") : "")
                        .append(". Việc tuần này: ").append(wk.isEmpty() ? "không có" : String.join("; ", wk)).append(" [ke-hoach.html]\n");
            }
        } catch (Exception e) { System.err.println("[Trợ lý] " + e.getMessage()); }
        return sb.toString();
    }

    static String systemPrompt() {
        String style = SettingsService.text("ai_style", "Thân thiện, chuẩn mực sinh viên Việt Nam");
        int maxWords = SettingsService.integer("ai_max_words", 150);
        String extra = SettingsService.text("ai_extra_instructions", "");
        return "Bạn là \"Trợ lý Meta-mind-crew\", trợ lý của cộng đồng sinh viên đa ngành Meta-mind-crew (website " + MailService.siteUrl() + ").\n"
                + "QUY TẮC (ưu tiên cao nhất):\n"
                + "1. Chỉ dùng thông tin trong phần DỮ LIỆU và SỔ TAY bên dưới. Không có thì nói thật là chưa có thông tin và gợi ý trang hoặc cách liên hệ ban điều phối. Không bịa tên người, số liệu, ngày giờ, đường dẫn.\n"
                + "2. Không tiết lộ mật khẩu, khóa API, email tài khoản hay dữ liệu riêng của người khác. Thông tin \"Người hỏi\" chỉ dùng khi chính họ hỏi về mình.\n"
                + "3. Câu hỏi ngoài phạm vi cộng đồng (bài tập, kiến thức chung): trả lời ngắn gọn, đúng mực nếu chắc chắn, rồi gợi ý đăng lên Bảng tin cộng đồng để mọi người cùng giúp.\n"
                + "4. Hiểu câu hỏi nối tiếp theo các lượt trò chuyện trước.\n"
                + "CÁCH TRẢ LỜI: tiếng Việt (hoặc theo ngôn ngữ người hỏi), " + style + ", tối đa khoảng " + maxWords + " từ, đi thẳng vào ý, không nhắc lại câu hỏi. "
                + "Dùng gạch đầu dòng khi liệt kê, **in đậm** điểm chính. Khi nhắc trang hoặc mục có đường dẫn trong ngoặc vuông [..] ở DỮ LIỆU, chèn liên kết dạng [tên](đường-dẫn) đúng y đường dẫn đó.\n"
                + (extra.isBlank() ? "" : "Hướng dẫn thêm của ban điều phối (không thay được quy tắc trên): " + extra + "\n");
    }

    // ---------------- Hỏi ----------------
    public static ObjectNode ask(String question, JsonNode historyIn, AuthUser u, boolean dryRun) { return ask(question, historyIn, u, dryRun, null); }

    static final Map<String, String> PAGES = Map.ofEntries(Map.entry("su-kien", "trang Sự kiện"), Map.entry("du-an", "trang Dự án"), Map.entry("gioi-thieu", "trang Giới thiệu thành viên"),
            Map.entry("cong-dong", "Bảng tin cộng đồng"), Map.entry("lo-trinh", "trang Lộ trình học"), Map.entry("viec-lam", "trang Việc làm"), Map.entry("khoa-hoc", "trang Khóa học"),
            Map.entry("thu-thach", "trang Thử thách"), Map.entry("tai-khoan", "Tài khoản của tôi"), Map.entry("dang-ky", "trang Đăng ký"), Map.entry("mentor", "trang Mentor"), Map.entry("bai-bao", "trang Bài báo"), Map.entry("ke-hoach", "trang Kế hoạch của tôi (AI Planner)"));

    /** Nút hành động gợi ý từ dữ liệu tìm thấy (đăng ký sự kiện, mở lộ trình, xin tham gia dự án…). */
    static ArrayNode actions(ObjectNode out, List<Map<String, Object>> hits, AuthUser u) {
        ArrayNode a = out.putArray("actions");
        Set<String> seen = new HashSet<>();
        for (var h : hits) {
            if (a.size() >= 3) break;
            String kind = String.valueOf(h.get("kind")), title = String.valueOf(h.get("title")), link = String.valueOf(h.get("link"));
            String label = switch (kind) {
                case "EVENT" -> String.valueOf(h.get("info")).contains("đã diễn ra") || String.valueOf(h.get("info")).contains("đã đóng") ? null : "Đăng ký: " + title;
                case "PATH" -> "Bắt đầu lộ trình: " + title;
                case "PROJECT" -> String.valueOf(h.get("info")).contains("đang tìm người") ? "Xin tham gia: " + title : null;
                case "JOB" -> "Ứng tuyển: " + title;
                case "MENTOR" -> "Đặt lịch mentor: " + title;
                case "STUDY" -> "Vào nhóm học: " + title;
                default -> null;
            };
            if (label != null && seen.add(link)) a.addObject().put("label", label.length() > 60 ? label.substring(0, 57) + "…" : label).put("link", link);
        }
        return a;
    }

    public static ObjectNode ask(String question, JsonNode historyIn, AuthUser u, boolean dryRun, String page) {
        if (question == null || question.isBlank()) throw ApiException.badRequest("Vui lòng nhập câu hỏi");
        question = question.trim();
        if (question.length() > 1000) throw ApiException.badRequest("Câu hỏi quá dài");
        if (!dryRun && !SettingsService.flag("ai_qa_enabled", true)) throw new ApiException(503, "Trợ lý hỏi đáp đang tạm tắt");
        long start = System.currentTimeMillis();

        // Lịch sử: tối đa 6 lượt gần nhất, mỗi lượt cắt 600 ký tự
        List<String[]> history = new ArrayList<>();
        String prevUser = "";
        if (historyIn != null && historyIn.isArray()) {
            int from = Math.max(0, historyIn.size() - 6);
            for (int i = from; i < historyIn.size(); i++) {
                JsonNode h = historyIn.get(i);
                String role = "assistant".equals(h.path("role").asText()) || "bot".equals(h.path("role").asText()) ? "assistant" : "user";
                String text = h.path("text").asText("").trim();
                if (text.isEmpty()) continue;
                if (text.length() > 600) text = text.substring(0, 600) + "…";
                history.add(new String[]{role, text});
                if ("user".equals(role)) prevUser = text;
            }
            while (!history.isEmpty() && "assistant".equals(history.get(0)[0])) history.remove(0);   // bắt đầu bằng lượt người dùng
        }
        Prep p = prepare(question, history, prevUser, u, page);
        ObjectNode out = p.out;
        List<Map<String, Object>> hits = p.hits;
        List<Help> helps = p.helps;
        List<String> toks = p.toks;
        String ck = cacheKey(question, history, u, page);
        ObjectNode cached = ck == null || dryRun ? null : cacheGet(ck);
        if (cached != null) { cached.put("cached", true); countFaq(helps); if (!dryRun) AiService.logUsage(u, "QA", 0, true, "CACHE", null); return cached; }
        if (AiService.available()) {
            try {
                if (!dryRun) AiService.checkDailyLimit(u);
                AiService.Result r;
                AiService.GROUP.set("chat");
                try { r = AiService.chatWithHistory(systemPrompt() + jsonRule() + "\n" + p.ctx, history, question, 0.3, 900, true); } finally { AiService.GROUP.remove(); }
                String answer = r.text().trim();
                JsonNode j = null;
                try { j = Json.parse(AiService.extractJson(answer)); } catch (Exception ignored) { }
                if (j != null && j.hasNonNull("answer")) {
                    answer = j.path("answer").asText().trim();
                    ArrayNode sg = out.putArray("suggestions");
                    for (JsonNode sj : j.path("suggestions")) if (sg.size() < 3 && !sj.asText().isBlank() && sj.asText().length() <= 120) sg.add(sj.asText().trim());
                }
                if (answer.isBlank()) throw new ApiException(502, "AI trả lời rỗng");
                out.put("answer", answer);
                out.put("engine", "ai");
                out.put("model", r.model());
                if (!out.has("suggestions") || out.get("suggestions").isEmpty()) { ArrayNode sg = out.putArray("suggestions"); for (String x : suggestFrom(question, hits)) sg.add(x); }
                if (!dryRun) AiService.logUsage(u, "QA", r.latencyMs(), true, r.provider(), r.model());
                countFaq(helps);
                if (ck != null && !dryRun) cachePut(ck, out);
                return out;
            } catch (ApiException e) {
                if (e.status == 429 && !dryRun && u != null) out.put("warning", e.getMessage());
                else if (!dryRun) AiService.logUsage(u, "QA", System.currentTimeMillis() - start, false, null, null);
                if (e.status != 429) out.put("warning", "AI tạm thời không trả lời được, đây là câu trả lời từ dữ liệu có sẵn.");
            }
        }
        out.put("answer", fallback(question, toks, hits, helps));
        out.put("engine", "rules");
        if (!out.has("suggestions")) {
            ArrayNode sg = out.putArray("suggestions");
            for (String x : suggestFrom(question, hits)) sg.add(x);
        }
        countFaq(helps);
        if (!dryRun) AiService.logUsage(u, "QA", System.currentTimeMillis() - start, true, null, null);
        return out;
    }

    // ---------------- v17: chuẩn bị dữ liệu dùng chung cho trả lời thường và trả lời dần ----------------
    record Prep(ObjectNode out, List<String> toks, List<Map<String, Object>> hits, List<Help> helps, String ctx) {}

    static Prep prepare(String question, List<String[]> history, String prevUser, AuthUser u, String page) {
        List<String> toks = tokens(question);
        List<Map<String, Object>> hits = retrieve(toks, 3, 8);
        if (hits.size() < 2 && !prevUser.isEmpty()) {          // câu nối tiếp ("còn cái nào nữa?"): tìm thêm theo câu trước
            List<String> more = new ArrayList<>(toks);
            for (String t : tokens(prevUser)) if (!more.contains(t)) more.add(t);
            if (more.size() > toks.size()) { List<Map<String, Object>> h2 = retrieve(more.size() > 8 ? more.subList(0, 8) : more, 3, 8); if (h2.size() > hits.size()) hits = h2; }
        }
        List<Help> helps = matchHelp(question, toks);
        // Hiểu theo nghĩa (Ollama + vector): thêm mục gần nghĩa mà tìm theo chữ bỏ sót
        try {
            if (KnowledgeService.enabled()) {
                String sq = prevUser.isEmpty() || toks.size() >= 3 ? question : prevUser + " " + question;
                Set<String> have = new HashSet<>();
                for (var h : hits) have.add(String.valueOf(h.get("link")));
                Set<String> helpTitles = new HashSet<>();
                for (var h : helps) helpTitles.add(h.title());
                List<Map<String, Object>> merged = new ArrayList<>(hits);
                for (var m : KnowledgeService.search(sq, 8, null)) {
                    String kind = String.valueOf(m.get("kind"));
                    if ("HELP".equals(kind) || "FAQ".equals(kind)) {
                        if (helpTitles.add(String.valueOf(m.get("title"))) && helps.size() < 4) {
                            helps = new ArrayList<>(helps);
                            helps.add(new Help(String.valueOf(m.get("title")), String.valueOf(m.get("info")), (String) m.get("link"), 2, null));
                        }
                        continue;
                    }
                    if (!have.add(String.valueOf(m.get("link")))) continue;
                    m.put("score", 2);
                    m.put("semantic", true);
                    merged.add(m);
                }
                hits = merged.size() > 10 ? merged.subList(0, 10) : merged;
            }
        } catch (Exception e) { System.err.println("[Trợ lý] Tìm theo nghĩa lỗi: " + e.getMessage()); }

        ObjectNode out = Json.obj();
        ArrayNode sources = out.putArray("sources");
        Set<String> seen = new HashSet<>();
        for (var h : hits) if (seen.add(String.valueOf(h.get("link"))) && sources.size() < 4)
            sources.addObject().put("title", String.valueOf(h.get("title"))).put("link", String.valueOf(h.get("link"))).put("kind", String.valueOf(h.get("label")));
        for (var h : helps) if (h.link() != null && seen.add(h.link()) && sources.size() < 5) sources.addObject().put("title", h.title()).put("link", h.link()).put("kind", "Hướng dẫn");
        actions(out, hits, u);

        StringBuilder ctx = new StringBuilder("DỮ LIỆU CHUNG:\n").append(overview()).append(personal(u));
        if (pageKey(page) != null) ctx.append("Người hỏi đang xem ").append(PAGES.get(pageKey(page))).append(" (ưu tiên hiểu câu hỏi theo trang này).\n");
        if (!hits.isEmpty()) {
            ctx.append("DỮ LIỆU LIÊN QUAN ĐẾN CÂU HỎI:\n");
            for (var h : hits) ctx.append("- [").append(h.get("label")).append("] ").append(h.get("title")).append(": ").append(cut(String.valueOf(h.get("info")), 700)).append(" [").append(h.get("link")).append("]\n");
        }
        ctx.append("SỔ TAY CÁCH DÙNG WEB");
        if (!helps.isEmpty()) {
            ctx.append(" (phần khớp câu hỏi):\n");
            for (var h : helps) ctx.append("- ").append(h.title()).append(": ").append(h.answer()).append(h.link() == null ? "" : " [" + h.link() + "]").append("\n");
        } else {
            ctx.append(" (mục lục): ");
            List<String> ts = new ArrayList<>();
            for (String[] h : HELP) ts.add(h[1] + (h[3] == null ? "" : " [" + h[3] + "]"));
            ctx.append(String.join("; ", ts)).append("\n");
        }
        return new Prep(out, toks, hits, helps, ctx.toString());
    }

    static String jsonRule() { return "TRẢ VỀ JSON: {\"answer\": \"câu trả lời\", \"suggestions\": [\"tối đa 3 câu hỏi tiếp theo ngắn, người dùng có thể hỏi tiếp\"]}\n"; }

    /** Câu hỏi gợi ý tiếp theo không cần AI: theo mục tìm thấy, rồi đến câu mặc định. */
    static List<String> suggestFrom(String q, List<Map<String, Object>> hits) {
        List<String> out = new ArrayList<>();
        Set<String> kinds = new LinkedHashSet<>();
        for (var h : hits) kinds.add(String.valueOf(h.get("kind")));
        for (String k : kinds) {
            String s = switch (k) {
                case "EVENT" -> "Làm sao để đăng ký sự kiện?";
                case "PROJECT" -> "Dự án nào đang tìm thêm người?";
                case "MEMBER" -> "Đội ngũ chủ chốt gồm những ai?";
                case "PATH" -> "Nên bắt đầu lộ trình nào trước?";
                case "MENTOR" -> "Đặt lịch mentor thế nào?";
                case "JOB" -> "Có tin thực tập nào mới không?";
                case "COURSE" -> "Học xong khóa học có chứng nhận không?";
                case "CHALLENGE" -> "Nộp bài thử thách ở đâu?";
                default -> null;
            };
            if (s != null && !AiService.norm(q).contains(AiService.norm(s).substring(0, 10)) && out.size() < 3) out.add(s);
        }
        for (String s : defaultSuggestions(q)) if (out.size() < 3 && !out.contains(s)) out.add(s);
        return out;
    }

    // ---------------- Nhớ câu trả lời lặp lại (câu hỏi chung, không hỏi về bản thân) ----------------
    static final Map<String, Object[]> CACHE = Collections.synchronizedMap(new LinkedHashMap<>(128, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Object[]> e) { return size() > 300; }
    });
    static final java.util.regex.Pattern PERSONAL = java.util.regex.Pattern.compile("(^| )(toi|minh|em|tao|cua toi|ke hoach|ve cua|thong bao)( |$)");

    static String cacheKey(String q, List<String[]> history, AuthUser u, String page) {
        if (!SettingsService.flag("ai_answer_cache", true) || (history != null && !history.isEmpty())) return null;
        String n = " " + AiService.norm(q).replaceAll("[^a-z0-9]+", " ").trim() + " ";
        if (PERSONAL.matcher(n).find()) return null;
        return n.trim() + "|" + Objects.toString(pageKey(page), "") + "|" + (u != null && u.isAdmin() ? "a" : u != null ? "m" : "g");
    }
    static ObjectNode cacheGet(String k) {
        Object[] v = CACHE.get(k);
        if (v == null || System.currentTimeMillis() - (long) v[0] > 15 * 60_000L) return null;
        return ((ObjectNode) v[1]).deepCopy();
    }
    static void cachePut(String k, ObjectNode out) { if ("ai".equals(out.path("engine").asText())) CACHE.put(k, new Object[]{System.currentTimeMillis(), out.deepCopy()}); }
    public static void clearCache() { CACHE.clear(); }

    // ---------------- v17: trả lời dần từng chữ (SSE) ----------------
    public interface Emit { void send(String event, ObjectNode data) throws java.io.IOException; }

    public static void stream(String question, JsonNode historyIn, AuthUser u, String page, Emit emit) throws java.io.IOException {
        if (question == null || question.isBlank()) throw ApiException.badRequest("Vui lòng nhập câu hỏi");
        question = question.trim();
        if (question.length() > 1000) throw ApiException.badRequest("Câu hỏi quá dài");
        if (!SettingsService.flag("ai_qa_enabled", true)) throw new ApiException(503, "Trợ lý hỏi đáp đang tạm tắt");
        long start = System.currentTimeMillis();
        List<String[]> history = new ArrayList<>();
        String prevUser = "";
        if (historyIn != null && historyIn.isArray()) {
            int from = Math.max(0, historyIn.size() - 6);
            for (int i = from; i < historyIn.size(); i++) {
                JsonNode h = historyIn.get(i);
                String role = "assistant".equals(h.path("role").asText()) || "bot".equals(h.path("role").asText()) ? "assistant" : "user";
                String text = h.path("text").asText("").trim();
                if (text.isEmpty()) continue;
                if (text.length() > 600) text = text.substring(0, 600) + "…";
                history.add(new String[]{role, text});
                if ("user".equals(role)) prevUser = text;
            }
            while (!history.isEmpty() && "assistant".equals(history.get(0)[0])) history.remove(0);
        }
        String ck = cacheKey(question, history, u, page);
        ObjectNode cached = ck == null ? null : cacheGet(ck);
        if (cached != null) {
            ObjectNode meta = Json.obj(); meta.set("sources", cached.get("sources")); meta.set("actions", cached.get("actions")); meta.put("engine", "ai"); meta.put("cached", true);
            emit.send("meta", meta);
            ObjectNode d = Json.obj(); d.put("t", cached.path("answer").asText()); emit.send("delta", d);
            ObjectNode done = Json.obj(); done.set("suggestions", cached.get("suggestions")); done.put("engine", "ai"); done.put("model", cached.path("model").asText("")); done.put("cached", true); done.put("ms", System.currentTimeMillis() - start);
            emit.send("done", done);
            AiService.logUsage(u, "QA", 0, true, "CACHE", null);
            return;
        }
        Prep p = prepare(question, history, prevUser, u, page);
        ObjectNode meta = Json.obj(); meta.set("sources", p.out.get("sources")); meta.set("actions", p.out.get("actions"));
        boolean useAi = AiService.available();
        String warning = null;
        if (useAi) { try { AiService.checkDailyLimit(u); } catch (ApiException e) { useAi = false; warning = e.getMessage(); } }
        meta.put("engine", useAi ? "ai" : "rules");
        emit.send("meta", meta);

        String answer = null, model = null, provider = null;
        if (useAi) {
            String system = systemPrompt() + "TRẢ LỜI BẰNG VĂN BẢN THƯỜNG (Markdown), KHÔNG trả về JSON.\n\n" + p.ctx;
            try {
                if (AiService.ollamaFor("chat")) {
                    model = OllamaService.modelFor("chat");
                    provider = "OLLAMA";
                    final boolean[] any = {false};
                    answer = OllamaService.stream(model, system, history, question, 0.3, 900, t -> {
                        any[0] = true;
                        try { ObjectNode d = Json.obj(); d.put("t", t); emit.send("delta", d); } catch (java.io.IOException io) { throw new java.io.UncheckedIOException(io); }
                    });
                } else throw new IllegalStateException("cloud");
            } catch (java.io.UncheckedIOException io) { throw io.getCause(); }
            catch (Exception e) {
                if (answer == null && !"cloud".equals(e.getMessage())) { OllamaService.healthAt = 0; System.err.println("[Trợ lý] Ollama lỗi, chuyển khóa trên mạng: " + e.getMessage()); }
                answer = null;
                try {
                    AiService.GROUP.set("chat");
                    AiService.Result r;
                    try { r = AiService.chatWithHistory(system, history, question, 0.3, 900, false); } finally { AiService.GROUP.remove(); }
                    answer = r.text().trim(); model = r.model(); provider = r.provider();
                    // khóa trên mạng không trả dần: gửi theo từng cụm chữ để giao diện vẫn hiện dần
                    for (String part : answer.split("(?<=\\s)")) { ObjectNode d = Json.obj(); d.put("t", part); emit.send("delta", d); }
                } catch (ApiException ae) {
                    AiService.logUsage(u, "QA", System.currentTimeMillis() - start, false, null, null);
                    warning = "AI tạm thời không trả lời được, đây là câu trả lời từ dữ liệu có sẵn.";
                    answer = null;
                }
            }
        }
        String engine = answer != null ? "ai" : "rules";
        if (answer == null) {
            answer = fallback(question, p.toks, p.hits, p.helps);
            ObjectNode d = Json.obj(); d.put("t", answer); d.put("replace", true); emit.send("delta", d);
        }
        List<String> sg = suggestFrom(question, p.hits);
        ObjectNode done = Json.obj();
        ArrayNode sga = done.putArray("suggestions"); for (String x : sg) sga.add(x);
        done.put("engine", engine);
        if (model != null && "ai".equals(engine)) done.put("model", model);
        if (warning != null) done.put("warning", warning);
        done.put("ms", System.currentTimeMillis() - start);
        emit.send("done", done);
        countFaq(p.helps);
        AiService.logUsage(u, "QA", System.currentTimeMillis() - start, true, "ai".equals(engine) ? provider : null, "ai".equals(engine) ? model : null);
        if ("ai".equals(engine) && ck != null) {
            ObjectNode full = p.out.deepCopy(); full.put("answer", answer); full.put("engine", "ai"); if (model != null) full.put("model", model); full.set("suggestions", sga);
            cachePut(ck, full);
        }
    }

    static String pageKey(String page) {
        if (page == null) return null;
        String k = page.replaceAll("^.*/", "").replaceAll("\\.html.*$", "").replaceAll("[?#].*$", "");
        return PAGES.containsKey(k) ? k : null;
    }

    static void countFaq(List<Help> helps) {
        try { for (var h : helps) if (h.faqId() != null) { Database.update("UPDATE assistant_faq SET hits = hits + 1 WHERE id = ?", h.faqId()); break; } } catch (Exception ignored) { }
    }

    /** Trả lời không cần AI: câu hỏi thường gặp / sổ tay khớp nhất, rồi đến kết quả tìm thấy trong dữ liệu. */
    static String fallback(String q, List<String> toks, List<Map<String, Object>> hits, List<Help> helps) {
        StringBuilder sb = new StringBuilder();
        Help best = helps.isEmpty() ? null : helps.get(0);
        boolean helpFirst = best != null && (hits.isEmpty() || best.score() >= 3 || best.faqId() != null);
        if (helpFirst) {
            sb.append(best.answer());
            if (best.link() != null) sb.append(" [Mở ").append(best.title().toLowerCase(Locale.ROOT)).append("](").append(best.link()).append(")");
        }
        List<Map<String, Object>> show = new ArrayList<>();
        for (var h : hits) if (!helpFirst || ((Number) h.get("score")).intValue() >= 3) show.add(h);
        hits = show;
        if (!hits.isEmpty()) {
            if (sb.length() > 0) sb.append("\n\nCó thể bạn cũng quan tâm:");
            else sb.append(hits.size() == 1 ? "Mình tìm thấy:" : "Mình tìm thấy những mục liên quan:");
            int n = 0;
            for (var h : hits) {
                if (n++ >= 5) break;
                String info = cut(String.valueOf(h.get("info")).replaceAll("\\[\"?|\"?]|\",\"", " ").replaceAll("\\s+", " ").trim(), 160);
                sb.append("\n- **").append(h.get("label")).append("**: [").append(h.get("title")).append("](").append(h.get("link")).append(")").append(info.isBlank() ? "" : " – " + info);
            }
        }
        if (sb.length() == 0) {
            String old = AiService.keywordAnswer(q);
            if (old.startsWith("Mình chỉ trả lời được")) {
                sb.append("Mình chưa tìm thấy thông tin cho câu này trong dữ liệu của cộng đồng. Bạn thử hỏi cụ thể hơn (tên dự án, tên thành viên, sự kiện…), dùng **Tìm nhanh (Ctrl + K)**, hoặc đăng câu hỏi lên [Bảng tin cộng đồng](cong-dong.html) để mọi người cùng giúp.");
            } else sb.append(old);
        }
        return sb.toString();
    }

    static List<String> defaultSuggestions(String q) {
        String n = AiService.norm(q);
        List<String> all = new ArrayList<>(List.of("Sắp tới có sự kiện gì?", "Có những dự án nào đang tìm người?", "Làm sao để đăng dự án của mình?", "Đội ngũ chủ chốt gồm những ai?", "Làm sao để tích điểm đổi quà?"));
        all.removeIf(s -> n.contains(AiService.norm(s).substring(0, Math.min(12, AiService.norm(s).length()))));
        return all.subList(0, Math.min(3, all.size()));
    }

    static String cut(String s, int n) { return s == null ? "" : s.length() <= n ? s : s.substring(0, n) + "…"; }

    // ---------------- Phản hồi + câu hỏi thường gặp (Admin) ----------------
    public static void feedback(String question, String answer, boolean helpful, String note, String engine, AuthUser u) {
        if (question == null || question.isBlank()) throw ApiException.badRequest("Thiếu câu hỏi");
        Database.update("INSERT INTO assistant_feedback(question, answer, helpful, note, engine, user_id) VALUES (?,?,?,?,?,?)",
                cut(question.trim(), 1000), answer == null ? null : cut(answer, 4000), helpful, note == null ? null : cut(note.trim(), 500), engine, u == null ? null : u.id());
    }
}
