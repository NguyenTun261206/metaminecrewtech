# Meta-mind-crew — Website cộng đồng sinh viên đa lĩnh vực

Dự án được dựng từ bản thiết kế Google Stitch **"Meta-Mind-Crew Interface Design"** (11 màn hình) và tách thành 2 phần:

| Phần | Công nghệ | Thư mục | Deploy |
|---|---|---|---|
| **Frontend** | HTML + CSS (Tailwind biên dịch sẵn) + JavaScript thuần | `frontend/` | Render → *Static Site* |
| **Backend** | **Java 21** (JDK HttpServer, JDBC, không framework) + REST API JSON | `backend/` | Render → *Web Service (Docker)* |
| **Database** | PostgreSQL trên **Neon**, SQL viết tay | `database/` | Neon |

```
DuanMetamindcrew/
├── frontend/                 ← giao diện (mở được bằng Live Server)
│   ├── index.html            Trang chủ
│   ├── gioi-thieu.html       Giới thiệu (hồ sơ thành viên chủ chốt)
│   ├── du-an.html            Dự án (lọc theo lĩnh vực)
│   ├── bai-bao.html          Bài báo (lọc theo thành viên, tìm kiếm)
│   ├── lien-he.html          Liên hệ
│   ├── dang-ky.html          Đăng ký thành viên
│   ├── dang-nhap.html        Đăng nhập
│   ├── admin/                4 trang quản trị (Tổng quan, Thành viên & Leader, Nội dung, Hệ thống)
│   └── assets/
│       ├── css/              tailwind.css (đã build) + app.css
│       └── js/               config.js, api.js, common.js, pages/*.js, admin/*.js
├── backend/
│   ├── pom.xml, Dockerfile, run-local.bat, run-local.sh
│   └── src/main/java/vn/metamindcrew/
│       ├── Main.java                 khởi động + sao lưu tự động 02:00
│       ├── config/AppConfig.java     đọc biến môi trường / file .env
│       ├── db/                       Database (JDBC + HikariCP), Migrator (tạo bảng, dữ liệu mẫu)
│       ├── http/                     máy chủ HTTP, router, CORS, JSON
│       ├── security/                 phiên đăng nhập máy chủ, nhóm quyền, băm mật khẩu PBKDF2, mã hóa khóa AI, giới hạn tần suất
│       ├── service/                  AI, sao lưu/khôi phục, cấu hình, nhật ký
│       └── controller/               Auth, Public, Dashboard, UserAdmin, ContentAdmin, SystemAdmin
├── database/schema.sql               ← SQL gốc (bản sao nằm trong backend/src/main/resources/db)
├── design/stitch/*.html              ← HTML gốc xuất từ Stitch
├── design/build_frontend.py          ← script chuyển HTML Stitch → frontend
├── tests/api_v3.py, api_v4.py       ← kiểm tra API trên database trống
├── render.yaml                       ← Blueprint deploy 2 dịch vụ trên Render
└── .env.example
```

---

## 1. Chạy thử trên máy (Windows)

**Cần cài:** JDK 21 (Temurin), Maven 3.9+, (tùy chọn) PostgreSQL hoặc dùng luôn Neon.

1. Tạo file `backend\.env` từ `.env.example`, điền `DATABASE_URL` (Neon hoặc PostgreSQL local) và `ADMIN_INITIAL_PASSWORD`.
   Để backend phục vụ luôn giao diện, giữ dòng `STATIC_DIR=../frontend`.
2. Chạy `backend\run-local.bat` (hoặc mở thư mục `backend` bằng IntelliJ → chạy `Main`).
3. Mở **http://localhost:8080** → giao diện; **http://localhost:8080/api/health** → kiểm tra API.
4. Đăng nhập `admin` / mật khẩu trong `ADMIN_INITIAL_PASSWORD` → tự chuyển vào trang quản trị.

> Lần chạy đầu, backend tự tạo bảng (`schema.sql`), và tạo tài khoản Admin (không có dữ liệu mẫu).
> Nếu không đặt `ADMIN_INITIAL_PASSWORD`, mật khẩu ngẫu nhiên được in ra log — hãy đổi ngay sau khi đăng nhập.

Muốn chạy frontend riêng bằng **Live Server** (VS Code, cổng 5500): giữ backend chạy ở 8080, `config.js` tự gọi `http://localhost:8080`.

## 2. Tạo database trên Neon

1. Neon Console → dự án → **Connection Details** → chọn **Pooled connection** → sao chép chuỗi `postgresql://...?sslmode=require`.
2. Không cần chạy SQL thủ công: backend tự tạo bảng. (Muốn xem/chạy tay: mở *SQL Editor* và dán `database/schema.sql`.)

## 3. Đưa lên GitHub

```bash
cd D:\DuanMetamindcrew
git init
git add .
git commit -m "Meta-mind-crew: frontend HTML/CSS/JS + backend Java + PostgreSQL"
git branch -M main
git remote add origin https://github.com/<tai-khoan>/<ten-repo>.git
git push -u origin main
```

`.gitignore` đã loại `.env`, `target/`, `node_modules/` — **không commit mật khẩu database**.

## 4. Deploy lên Render

**Cách nhanh (Blueprint):** Render → **New → Blueprint** → chọn repo → Render đọc `render.yaml` và tạo 2 dịch vụ:

- `metamindcrew-api` (Docker, thư mục `backend`) — nhập `DATABASE_URL`, `ADMIN_INITIAL_PASSWORD`, `AI_API_KEY` (nếu có).
- `metamindcrew-web` (Static Site, thư mục `frontend`).

Sau khi tạo xong, kiểm tra URL thật Render cấp:
- Nếu backend **không** phải `https://metamindcrew-api.onrender.com`, sửa `PRODUCTION_API` trong `frontend/assets/js/config.js`.
- Nếu frontend **không** phải `https://metamindcrew-web.onrender.com`, sửa `CORS_ORIGINS` của backend.

**Cách thủ công:** tạo *Web Service* → Runtime **Docker**, Root Directory `backend`, Health Check `/api/health`; tạo *Static Site* → Root Directory `frontend`, Publish Directory `.`, Build Command để trống.

> Gói Free của Render "ngủ" sau 15 phút không dùng; lần gọi đầu có thể mất ~30–50 giây. Giao diện đã báo lỗi thân thiện và có nút **Thử lại**.

## 4b. Chạy trên máy chủ Ubuntu (song song với Render)

Cùng một mã nguồn chạy được cả trên Render lẫn Ubuntu 22.04/24.04 (AWS EC2, Lightsail, VPS). Trên Ubuntu, backend phục vụ luôn giao diện và tự gọi API cùng tên miền (không sang Render); nginx đứng trước ở cổng 80/443.

```bash
# trên máy Ubuntu (đăng nhập ssh bằng user ubuntu)
git clone https://github.com/NguyenTun261206/metaminecrewtech.git
cd metaminecrewtech
sudo bash deploy/ubuntu/install.sh                 # PostgreSQL ngay trên máy (để test)
# hoặc: sudo bash deploy/ubuntu/install.sh --db neon
# có tên miền trỏ về IP máy: thêm --domain test.metamindcrew.tech --email ban@gmail.com  (tự xin HTTPS)
```

Script cài Java 21, Maven, nginx, PostgreSQL; tạo file cấu hình `/etc/metamindcrew/metamindcrew.env` (tự sinh `APP_SECRET`, mật khẩu Admin, mật khẩu database), biên dịch, chạy dịch vụ systemd `metamindcrew`, cấu hình nginx (kể cả luồng thông báo thời gian thực `/api/live`), sao lưu database mỗi đêm vào `/var/backups/metamindcrew` (giữ 7 ngày). Cuối cùng in địa chỉ và mật khẩu Admin.

- **Bỏ Neon, chuyển dữ liệu đang có về máy Ubuntu** (chạy một lần, Neon chỉ bị đọc): `sudo bash deploy/ubuntu/import-from-neon.sh "postgresql://...neon.tech/neondb?sslmode=require"`. Script tải toàn bộ dữ liệu, ghi vào PostgreSQL trên máy (sao lưu bản cũ trước), hỏi `APP_SECRET` của Render để giữ khóa AI và 2FA.
- Mở cổng **80** (và **443** nếu dùng HTTPS) trong Security Group / Networking của AWS.
- Sửa cấu hình (khóa AI, Resend, Google…): `sudo nano /etc/metamindcrew/metamindcrew.env` rồi `sudo systemctl restart metamindcrew`.
- Cập nhật sau mỗi lần đẩy code: `sudo bash deploy/ubuntu/update.sh`.
- Quên mật khẩu / đăng nhập báo sai: `sudo bash deploy/ubuntu/reset-admin.sh` (in mật khẩu mới cho Admin, gỡ tạm khóa).
- Kiểm tra cấu hình và tình trạng (không in bí mật): `sudo bash deploy/ubuntu/check-env.sh`.
- AI Ollama chạy ngay trên máy (miễn phí, dữ liệu không ra ngoài): `sudo bash deploy/ubuntu/install-ollama.sh` rồi quản lý ở Admin › AI trên máy chủ (Ollama).
- Tự cập nhật mỗi khi đẩy mã lên GitHub: `sudo bash deploy/ubuntu/auto-update.sh --enable` (kiểm tra mỗi 2 phút; bản lỗi tự quay về bản cũ; `--status` xem tình trạng, `--disable` tắt).
- Xem log: `sudo journalctl -u metamindcrew -f`. Gỡ dịch vụ (giữ dữ liệu): `sudo bash deploy/ubuntu/uninstall.sh`.
- Đăng nhập Google trên máy này: thêm địa chỉ máy (vd `http://IP` hoặc `https://ten-mien`) vào "Authorized JavaScript origins".

## 5. Biến môi trường backend

| Biến | Ý nghĩa |
|---|---|
| `DATABASE_URL` | Chuỗi kết nối Neon (bắt buộc) |
| `APP_SECRET` | Bí mật máy chủ (Render tự sinh): mã hóa khóa AI trong CSDL, băm mã người truy cập. Không đổi sau khi đã chạy |
| `CORS_ORIGINS` | Domain frontend được phép gọi API, phân cách bằng dấu phẩy |
| `ADMIN_USERNAME`, `ADMIN_EMAIL`, `ADMIN_INITIAL_PASSWORD` | Tài khoản Admin tạo ở lần chạy đầu |
| `AI_API_URL`, `AI_API_KEY`, `AI_MODEL` | (Không bắt buộc) 1 khóa AI dự phòng. Nên thêm khóa trong Admin › Quản lý AI. Không có khóa → dùng bộ quy tắc |
| `APP_TIMEZONE` | Mặc định `Asia/Ho_Chi_Minh` |
| `STATIC_DIR` | (chỉ local) thư mục frontend để backend phục vụ chung |

## 6. Phân quyền (nhóm quyền giống dự án HHT Tuyển sinh)

Route chỉ khai báo **nhóm quyền**; bảng vai trò ↔ nhóm quyền nằm ở `backend/.../security/Permissions.java`. `/api/auth/me` trả danh sách quyền, giao diện tự ẩn/hiện nút theo máy chủ.

| Vai trò | Quyền |
|---|---|
| **Khách** | Xem trang công khai, đăng ký tài khoản |
| **MEMBER** | Đăng nhập, gửi tin nhắn cho Admin, gửi bài báo chờ duyệt, đổi mật khẩu |
| **LEADER** | Tổng quan, lượt truy cập, báo cáo lãnh đạo (xem/in), duyệt bài báo, sự kiện, thí sinh tiềm năng, kiểm tra dữ liệu, nhập dữ liệu AI (chỉ loại bảng mình có quyền), kiểm tra trợ lý AI, thông báo đầu trang, đề xuất bổ nhiệm, xem nhật ký thao tác của chính mình |
| **ADMIN** | Toàn quyền: tài khoản, mật khẩu, phân quyền Leader, duyệt bổ nhiệm, khóa AI & cấu hình, công tắc hệ thống, bảo mật đăng nhập, sao lưu/khôi phục, lịch sử thay đổi, toàn bộ nhật ký |

**Bảo mật:** mật khẩu PBKDF2-SHA256 (120.000 vòng, có muối). Phiên đăng nhập lưu ở máy chủ (bảng `sessions`, chỉ lưu mã băm) → khóa tài khoản, đổi quyền, cấp mật khẩu là đăng xuất người đó **ngay lập tức**. Nhập sai mật khẩu quá số lần cấu hình thì tài khoản tạm khóa (Admin bấm "Gỡ tạm khóa"). Không ai tự khóa/xóa chính mình hay xóa Admin cuối cùng.

## 7. Chức năng theo từng màn Stitch

- **Trang chủ / Giới thiệu / Dự án / Bài báo / Liên hệ:** dữ liệu thật từ CSDL; thanh **thông báo đầu trang** (Tin thường / Lưu ý / Khẩn) do Admin–Leader bật.
- **Đăng ký / Đăng nhập:** kiểm tra dữ liệu, bắt buộc đổi mật khẩu tạm do Admin cấp.
### Trang quản trị: mỗi chức năng trong sơ đồ draw.io là một trang riêng (`frontend/admin/`)

| Nhóm | Trang | Chức năng |
|---|---|---|
| Tổng quan | `index.html` Tổng quan | KPI, lượt truy cập 7 ngày, báo cáo, tin nhắn, lịch hẹn (màn Stitch) |
| | `luot-truy-cap.html` Lượt truy cập | 7/30/90 ngày so với kỳ trước: người truy cập, phiên, người mới, theo ngày, trang, nguồn đến, thiết bị, giờ |
| | `bao-cao.html` Báo cáo lãnh đạo | Báo cáo theo kỳ (in / lưu PDF), xuất gói báo cáo, đổi trạng thái |
| | `tin-nhan.html` Tin nhắn & lịch hẹn | Toàn bộ tin nhắn (lọc chưa đọc, đọc hết), lịch hẹn |
| Người dùng | `thanh-vien.html` Quản lý thành viên | Thêm, sửa, khóa, xóa, cấp lại / đặt mật khẩu, gỡ tạm khóa, đăng xuất mọi thiết bị, bộ lọc, xuất Excel, cấp mật khẩu tạm hàng loạt |
| | `leader.html` Quản lý Leader | Thêm, sửa, phân quyền, hạ quyền, xuất mật khẩu mới, khóa |
| | `duyet-leader.html` Duyệt Leader | Đề xuất bổ nhiệm do Leader gửi: duyệt / từ chối, xem đã xử lý |
| Nội dung & dữ liệu | `duyet-bai-bao.html` Duyệt bài báo | Chờ duyệt / đã đăng / yêu cầu sửa / từ chối; thêm, sửa, xóa |
| | `su-kien.html` Quản lý sự kiện | Sắp diễn ra / đã qua; tạo, sửa, đóng mở đăng ký, xóa |
| | `thi-sinh.html` Thí sinh tiềm năng | Giai đoạn chăm sóc, ghi chú, mời vào nhóm, xuất Excel |
| | `kiem-tra-du-lieu.html` Kiểm tra dữ liệu | 12 mục kiểm tra, mở thẳng trang cần sửa |
| | `nhap-lieu.html` Nhập dữ liệu nhanh bằng AI | Dán bảng / tải Excel-CSV-Word / gõ yêu cầu → xem trước → chọn dòng → Nạp |
| Trí tuệ nhân tạo | `quan-ly-ai.html` Quản lý AI | Trạng thái trợ lý, khóa API (thêm, thử, bật/tắt, ưu tiên), lượt dùng 14 ngày |
| | `cau-hinh-ai.html` Cấu hình AI | Phong cách, giới hạn lượt, mô hình chính/dự phòng, số từ, hướng dẫn bổ sung |
| | `kiem-tra-ai.html` Kiểm tra trợ lý AI | Chạy bộ câu hỏi chuẩn, câu sai/mới sai, sửa câu hỏi, lịch sử |
| Hệ thống | `dieu-khien.html` Điều khiển hệ thống | Công tắc, thông báo đầu trang, bảo mật đăng nhập, thông tin liên hệ |
| | `sao-luu.html` Sao lưu & lịch sử | Sao lưu / tải / khôi phục, lịch sử thay đổi từng dòng và khôi phục bản cũ |
| | `nhat-ky.html` Nhật ký hệ thống | Đăng nhập, bảo mật, việc máy tự chạy |
| | `nhat-ky-thao-tac.html` Nhật ký thao tác | Ai làm gì, giá trị cũ → mới, lọc, xuất CSV |

Menu bên trái tự ẩn mục không có quyền (Leader chỉ thấy các trang của mình). Khung trang lấy từ màn Stitch "Admin: Tổng quan"; các khối đã thiết kế trong Stitch được tách nguyên sang trang riêng bằng `design/build_admin.py`.

### Phía thành viên và khách (bản v2)

| Trang | Dành cho | Chức năng |
|---|---|---|
| `su-kien.html` Sự kiện | Mọi người | Sự kiện sắp diễn ra / đã qua; thành viên bấm đăng ký, hủy đăng ký; giới hạn số chỗ |
| `tai-khoan.html` Tài khoản của tôi | Thành viên đã đăng nhập | Tổng quan việc cần làm; sửa thông tin + ảnh đại diện; **hồ sơ công khai** (gửi bản sửa, Admin/Leader duyệt rồi mới hiện); bài báo đã gửi (sửa và gửi lại khi bị yêu cầu sửa); sự kiện đã đăng ký; tin nhắn hai chiều với Admin; đổi mật khẩu, xem thiết bị đang đăng nhập |
| Chatbot "Hỏi trợ lý" | Mọi trang công khai | Trả lời từ dữ liệu thật (thành viên, dự án, bài báo, sự kiện, liên hệ). Có khóa AI thì dùng AI, chưa có thì trả lời theo bộ quy tắc. Bật/tắt ở Điều khiển hệ thống › "Trợ lý hỏi đáp thành viên mới" |

Ảnh tải lên (ảnh đại diện, hồ sơ, dự án) được thu nhỏ ngay trên trình duyệt rồi lưu trong database (bảng `media`), vì ổ đĩa Render bị xóa sau mỗi lần deploy. Chỉ nhận JPG/PNG/WebP/GIF thật, tối đa 2MB.

**Xóa toàn bộ dữ liệu:** Admin vào Sao lưu & lịch sử › "Xóa toàn bộ dữ liệu…", gõ `XOA TOAN BO DU LIEU`. Hệ thống tự sao lưu trước, giữ lại tài khoản Admin, cấu hình, khóa AI, bản sao lưu và nhật ký.


**Dữ liệu:** database mới chỉ có tài khoản Admin. Muốn xóa sạch dữ liệu đang có: Admin › Sao lưu & lịch sử › "Xóa toàn bộ dữ liệu…" (tự sao lưu trước).

### Cộng đồng, Chat tổng, Không gian Leader (bản v3)

Menu đầu trang có thêm mục **Cộng đồng**; bên dưới là thanh chuyển giữa 3 khu:

| Trang | Dành cho | Chức năng |
|---|---|---|
| `cong-dong.html` Bảng tin chia sẻ | Mọi người xem; thành viên đăng | Đăng bài kèm ảnh theo 4 chủ đề (Kinh nghiệm, Hỏi đáp, Tìm đồng đội, Cơ hội); lọc, tìm; Hữu ích, bình luận, lưu bài, báo cáo vi phạm; bài của tôi kèm trạng thái chờ duyệt / cần sửa; xếp hạng thành viên tích cực tuần |
| `chat.html` Chat tổng | Thành viên đăng nhập | Kênh #chung, #hoi-dap-hoc-tap, #tim-dong-doi, #du-an, #thong-bao (chỉ Admin/Leader đăng), **#tro-ly-ai** (hỏi riêng trợ lý AI). Gõ `@tro-ly câu hỏi` ở kênh khác để trợ lý trả lời công khai. Số tin chưa đọc, người đang online, thu hồi / báo cáo tin |
| `khong-gian-leader.html` | Leader, Admin | Số liệu; hàng chờ bài cộng đồng, báo cáo vi phạm, hồ sơ thành viên; nhóm phụ trách: thành viên + điểm hoạt động, xuất Excel, giao việc (Cần làm / Đang làm / Xong), gửi thông báo vào #thong-bao. Admin lập nhóm và chọn Leader phụ trách |
| `tai-khoan.html` › Việc được giao | Thành viên | Xem việc Leader giao, bấm Bắt đầu / Đánh dấu xong |

Quy tắc kiểm duyệt (đổi ở Điều khiển hệ thống): tài khoản dưới **7 ngày** đăng bài phải chờ duyệt; nội dung bị **3** người báo cáo tự ẩn; có công tắc đóng khu cộng đồng, bắt duyệt mọi bài, bật/tắt `@tro-ly`. Chat không cần WebSocket: trình duyệt hỏi tin mới mỗi 4 giây, chạy được trên Render bản miễn phí.

### Bản v4: thông báo, nhắn tin, Leader nâng cao, thư viện, AI hỗ trợ

| Tính năng | Ở đâu |
|---|---|
| **Chuông thông báo** (được @nhắc tên, bình luận, Hữu ích, trả lời, tin riêng, giao việc, điểm danh, bài được duyệt…) | Biểu tượng chuông trên header, tự cập nhật mỗi phút |
| **@nhắc tên** (gõ @ hiện gợi ý), **trả lời trích dẫn**, **thả cảm xúc** | Bảng tin, bình luận, Chat tổng |
| **Hồ sơ cộng đồng** `ho-so.html?u=…`: thống kê, **huy hiệu**, nhóm, bài đã đăng, nhắn riêng, chặn | Bấm vào tên bất kỳ ai |
| **Xếp hạng Tuần / Tháng**: Hữu ích (1 điểm) + lời giải hay nhất (5 điểm) | Cột phải bảng tin |
| **Lời giải hay nhất** cho bài Hỏi đáp, lọc "Chưa có lời giải" | Bảng tin |
| **Kênh chat riêng của từng nhóm** (tự tạo khi lập nhóm), **tin nhắn riêng 1-1** có chặn | Chat tổng |
| **Bình chọn** (Leader/Admin ở kênh chung, mọi thành viên trong kênh nhóm) | Nút "Bình chọn" trong Chat |
| **Điểm danh** bằng mã 4 số, tỉ lệ đi sinh hoạt | Không gian Leader; thành viên điểm danh ở Tài khoản › Việc & điểm danh |
| **Báo cáo tuần** của nhóm: in, gửi Admin (vào Tin nhắn & lịch hẹn) | Không gian Leader |
| **Thư viện tài liệu** `thu-vien.html` (PDF, Word, PowerPoint, Excel, ZIP, ảnh, TXT hoặc đường dẫn) | Thanh khu cộng đồng |
| **Quên mật khẩu qua email**, **đăng nhập Google** | Trang Đăng nhập (tự hiện khi đã cấu hình) |

**AI hỗ trợ (mọi chỗ AI làm được):** kiểm duyệt bài mới (bài nghi vi phạm chuyển sang chờ duyệt), tự gợi ý lời giải cho bài Hỏi đáp, "AI viết giúp" khi soạn bài (sửa câu chữ, gợi ý tiêu đề và chủ đề), tóm tắt bài dài và tóm tắt kênh chat, gợi ý đồng đội cho bài "Tìm đồng đội" và gợi ý nhóm hợp với bạn, gợi ý lựa chọn bình chọn, soạn thông báo nhóm, đánh giá bài chờ duyệt cho Leader, nhận xét báo cáo tuần, tự điền chuyên mục, thẻ, mô tả tài liệu, trợ lý trong chat (`#tro-ly-ai`, `@tro-ly`). Chưa có khóa AI thì các chỗ làm được bằng quy tắc vẫn chạy (bộ lọc từ ngữ, gợi ý theo từ khóa, trích đoạn), chỗ cần AI thật sẽ báo rõ. Mỗi người có giới hạn lượt AI/ngày (Quản lý AI). Có thể dùng AI chạy trên máy (Ollama, LM Studio) với địa chỉ `http://localhost:…`.

**Biến môi trường mới (không bắt buộc):**
- `RESEND_API_KEY`, `MAIL_FROM`, `SITE_URL`: gửi email qua [Resend](https://resend.com) (miễn phí 3.000 thư/tháng). Cần xác minh tên miền gửi trên Resend.
- `GOOGLE_CLIENT_ID`: tạo OAuth Client ID loại "Web application" trên Google Cloud Console, thêm `https://metamindcrew.tech` (và `https://www.metamindcrew.tech`) vào "Authorized JavaScript origins".

Công tắc mới ở Điều khiển hệ thống: AI kiểm duyệt, AI gợi ý lời giải, gửi email thông báo, đăng nhập Google, dung lượng thư viện.

### Bản v6–v7: thông báo đầy đủ, lịch, chứng nhận, đa ngôn ngữ

- **Chuông thông báo + trang Thông báo + Cài đặt thông báo**: lọc, đọc/chưa đọc, xóa, tắt từng loại; web / email / âm thanh; giờ yên lặng; gom email theo ngày, tuần. Thông báo bảo mật luôn bật.
- **Số liệu Trang chủ** (trường, dự án, thành viên) luôn tính từ dữ liệu thật và tự cập nhật mỗi phút.
- **Lịch chung** (`lich.html`, cũng có trong trang quản trị): sự kiện, hạn việc, điểm danh, lịch hẹn; tải `.ics` hoặc thêm vào Google Calendar bằng đường dẫn riêng.
- **Bản tin sáng** 7:00 do AI soạn; **nhắc và chuyển cấp** bài chờ duyệt / báo cáo vi phạm (Leader → Admin).
- **Tìm nhanh Ctrl+K** ở mọi trang: thành viên, dự án, sự kiện, bài viết, tài liệu, người dùng, trang quản trị.
- **Biểu mẫu đăng ký sự kiện** (tối đa 10 câu hỏi), câu trả lời có trong file Excel.
- **Giấy chứng nhận** (`chung-nhan.html?code=`): tự cấp khi điểm danh buổi gắn sự kiện, Admin cấp/thu hồi, mã kiểm tra công khai, in / lưu PDF.
- **Hoạt động của tôi**: dòng thời gian trong Tài khoản của tôi, in được.
- **Chế độ tối**: nút ở thanh trên cùng, dùng bảng màu tối của design system Stitch.
- **Phân quyền Leader chi tiết**: Quản lý Leader › Quyền chi tiết.
- **Phân tích tuần** ở Báo cáo lãnh đạo; sáng thứ Hai gửi vào chuông của Admin.
- **Đa ngôn ngữ**: Tiếng Việt, English, 中文, 日本語, 한국어, Français. Từ điển sẵn cho menu và nút; phần còn lại AI dịch một lần rồi lưu vào database (cần khóa AI; giới hạn mỗi ngày ở Điều khiển hệ thống).

### Bản v9: 15 nâng cấp

- **Trang chi tiết dự án** `/du-an/<ten>` (tiến độ, mốc, liên kết, xin tham gia) và **trang thành viên** `/thanh-vien/<ten>`; nút chia sẻ có ảnh xem trước (Facebook, Zalo).
- **Ứng tuyển** (`ung-tuyen.html`, 3 bước): AI chấm sơ bộ, gợi ý nhóm; Admin duyệt ở **Đơn ứng tuyển** → tự tạo tài khoản.
- **SEO**: robots.txt, sitemap.xml (tĩnh + `/api/public/sitemap.xml`), thẻ mô tả/Open Graph, đường dẫn đẹp (rewrite trong `render.yaml`).
- **Hỏi đáp**: thẻ #chủ-đề, bình chọn câu trả lời ↑↓, câu trả lời điểm cao lên đầu.
- **Mentor 1-1**, **Thử thách** (chấm điểm, bảng xếp hạng), **Khóa học mini** (video, câu hỏi, chứng nhận khi học xong).
- **Bảng việc dự án** (Cần làm / Đang làm / Xong, kéo thả), % tiến độ hiện ra trang công khai.
- **Biểu đồ** ở Tổng quan, **xuất toàn bộ dữ liệu** ra gói Excel ở Sao lưu & lịch sử.
- **Kiểm duyệt nâng cao**: từ khóa cấm tự thêm, tạm khóa chat/đăng bài, lịch sử vi phạm.
- **Xác thực 2 lớp** (Google Authenticator, 8 mã dự phòng; Admin tắt giúp khi mất điện thoại).
- **Lưu ảnh và tệp ra Cloudinary**: đặt `CLOUDINARY_URL=cloudinary://KEY:SECRET@CLOUD_NAME` trên Render. Không đặt thì lưu trong database như cũ.
- **Sức khỏe hệ thống**: dung lượng database, AI, email, sao lưu; tự báo vào chuông Admin khi có cảnh báo.

## 7c. Nâng cấp v10

| Nhóm | Chức năng | Trang |
|---|---|---|
| Ổn định | Đệm API công khai 30 giây (tự xóa khi có thay đổi), ảnh thu nhỏ `?w=`, ghi lỗi giao diện, gửi bản sao lưu ra ngoài mỗi Chủ nhật (Telegram/email) | Admin › Sức khỏe hệ thống, Sao lưu |
| Thành viên | Theo dõi người/dự án, trang cá nhân tùy chỉnh (ảnh bìa, kỹ năng có mức độ, mạng xã hội, bài ghim), CV tự tạo (3 mẫu, in PDF), vé QR sự kiện, ý tưởng & bình chọn | `ho-so.html`, `cv.html`, `y-tuong.html`, Tài khoản › Sự kiện |
| Ban điều phối | Duyệt 2 bước Leader → Admin (bài báo, hồ sơ), lịch sử duyệt, ngân sách thu chi (xuất Excel), tài sản & mượn đồ, biên bản họp do AI tóm tắt + kênh #ban-dieu-phoi, quét vé QR bằng camera | `admin/noi-bo.html`, `admin/ngan-sach.html`, `admin/tai-san.html`, `admin/quet-ve.html` |
| Mở rộng | Nhóm học tập tự lập (kênh chat riêng, buổi học), việc làm & thực tập (gợi ý theo kỹ năng, ứng tuyển kèm CV), khảo sát sau sự kiện (AI tóm tắt góp ý), phòng họp Jitsi, thông báo Telegram | `nhom-hoc.html`, `viec-lam.html`, `khao-sat.html`, `muon-do.html` |

Biến mới (tùy chọn): `TELEGRAM_BOT_TOKEN`, `TELEGRAM_ADMIN_CHAT_ID`, `JITSI_BASE` (mặc định https://meet.jit.si). Nhóm quyền mới: `FINANCE`, `ASSET_MANAGE`, `STAFF_BOARD`, `JOB_MANAGE` (Admin tắt riêng cho từng Leader được). Kiểm tra: `python3 tests/api_v10.py` (có rà quyền toàn bộ API quản trị).

## 7d. Tốc độ tải (v10.1)

- Font biểu tượng chỉ tải đúng ~190 biểu tượng dự án dùng: 1,1 MB → 24 KB. Danh sách tự tính lại mỗi lần dựng (`design/material-symbols-names.txt`).
- 3 font chữ gộp 1 yêu cầu, preconnect tới Google Fonts và máy chủ API.
- CSS/JS gắn `?v=mã băm`, trình duyệt lưu 1 năm (render.yaml), đổi file là tự lấy bản mới.
- Backend nén gzip JSON/HTML; API công khai đệm 30 giây; cấu hình chung và cài đặt thông báo đệm trong phiên.
- Ảnh trang chủ WebP theo cỡ màn hình, logo 96px, ảnh đại diện bản thu nhỏ.
- Khung chờ (skeleton), tải trước trang khi rê chuột, chuyển trang mượt, tự thử lại khi máy chủ vừa thức dậy.

Thứ tự dựng giao diện: `python3 design/build_frontend.py` → build Tailwind → chạy lại `build_frontend.py` (để mã băm của CSS mới đúng).

## 7e. Nâng cấp v11

| Chức năng | Ở đâu | Ghi chú |
|---|---|---|
| Chat & thông báo thời gian thực | Chat tổng, chuông | Server-Sent Events `/api/live` (vé 60 giây từ `POST /api/live/ticket`); mất kết nối thì tự quay về hỏi định kỳ |
| Tìm kiếm thông minh | Ctrl+K | Không dấu/sai dấu (hàm SQL `mmc_norm`), nhận "dự án … năm 2026", câu dài nhờ AI hiểu ý, gõ sai một từ vẫn ra kết quả gần đúng |
| Thống kê của tôi | `thong-ke.html` | Bản đồ hoạt động 12 tháng, chuỗi ngày, mục tiêu tháng, thứ hạng |
| Điểm thưởng & đổi quà | `diem-thuong.html`, `admin/doi-qua.html` | Điểm tự tính từ hoạt động thật (quy tắc trong `PointsService`), Admin cộng/trừ, duyệt đổi quà; nhóm quyền `REWARD_MANAGE` |
| Cài như ứng dụng (PWA) | Menu tài khoản › Cài ứng dụng | `manifest.webmanifest`, `sw.js` (tự đổi phiên bản khi dựng), `offline.html` |
| Thanh thao tác nhanh trên điện thoại | Trang quản trị | Duyệt, Quét vé, Tin nhắn, Thông báo, Menu |
| Nhập từ Google Sheets | Nhập dữ liệu nhanh bằng AI | Bảng phải chia sẻ "Bất kỳ ai có đường liên kết" |
| Kiểm tra trợ năng, SEO, tốc độ | `admin/kiem-tra-trang.html` | Chấm điểm 10 trang công khai ngay trên trình duyệt |

Kiểm tra: `python3 tests/api_v11.py`.

## 7l. Bản v17 – AI Ollama trên máy chủ, trợ lý trả lời dần, huấn luyện AI cộng đồng
- **AI chạy ngay trên máy chủ (Ollama)**: mọi tính năng AI (trợ lý, Telegram, AI Planner, nhập dữ liệu, dịch, kiểm duyệt…) gọi Ollama trước; khóa AI trên mạng chỉ là dự phòng.
  Cài trên Ubuntu: `sudo bash deploy/ubuntu/install-ollama.sh` (tải model theo RAM: 8 GB → `qwen2.5:3b` + `bge-m3`). Ollama chỉ nghe `127.0.0.1:11434`, không cần mở cổng.
  Biến môi trường tùy chọn: `OLLAMA_URL` (mặc định `http://127.0.0.1:11434`). Trên Render không có Ollama: web tự dùng khóa AI như cũ.
- **Chia việc theo nhóm**: Trò chuyện / Việc dài / Việc nhẹ / Hiểu nghĩa, mỗi nhóm một model và một tuyến (Ollama trước · chỉ Ollama · chỉ khóa trên mạng).
- **Trả lời dần từng chữ**: `POST /api/assistant/stream` (Server-Sent Events `meta` → `delta`… → `done`); nginx không đệm đường dẫn này. Câu hỏi chung lặp lại được trả ngay từ bộ nhớ 15 phút.
- **Khung chat mới** (theo bản demo đã duyệt): tiêu đề một dòng, chữ to, một nút làm chính, nguồn gộp lại, nút đánh giá mờ, gợi ý dạng viên tròn, phóng to có danh sách cuộc trò chuyện (lưu trên máy), nút dừng trả lời, theo chế độ sáng/tối.
- **Huấn luyện AI cộng đồng**: dữ liệu web + sổ tay + câu hỏi thường gặp được biến thành vector nghĩa (`bge-m3`), tự cập nhật phần đổi mỗi 10 phút; trợ lý hiểu câu hỏi theo nghĩa. Admin sửa "tính cách & hướng dẫn riêng".
- **Trang Admin › AI trên máy chủ (Ollama)**: trạng thái, thời gian ra chữ đầu, token/giây, chọn model, tải/xóa model, cập nhật kiến thức, thử tìm theo nghĩa, thống kê 14 ngày, thử nhanh.
- **Sức khỏe hệ thống › Môi trường**: Render hay Ubuntu, loại database, ổ đĩa, hạn chứng chỉ HTTPS, bản sao lưu hằng đêm trên máy, Ollama.
- **AI Planner đọc tiến độ thật**: nộp thử thách, học hết khóa, được điểm danh, gửi đơn dự án/việc làm, mentor nhận lịch → việc tự xong (5 phút quét một lần; công tắc `planner_auto_tick`).
- **Kiểm tra nhanh cuối giai đoạn**: ở mốc kiểm tra, AI ra 5 câu trắc nghiệm; dưới 60% tự thêm 2 giờ ôn vào tuần sau (công tắc `planner_quiz`).
- Kiểm tra: `tests/api_v17.py` (cần Ollama giả ở 11434 và AI giả ở 9099).

## 7k. Bản v16 – AI Planner tự động hóa

- **Mẫu kế hoạch**: Admin/Leader (quyền lộ trình) để AI lập mẫu từ một mục tiêu, hoặc tạo từ kế hoạch thành viên đã hoàn thành; thứ Hai 7:00 AI tự đề xuất mẫu mới (chưa đăng, báo Admin duyệt). Thành viên bấm **Dùng mẫu này**, việc xếp theo buổi rảnh của họ; tài nguyên đã bị xóa/ẩn tự đổi thành tự học.
- **Học cặp**: mời một người theo cùng kế hoạch (người nhận có bản giống hệt), hai người thấy tiến độ của nhau; 20:00 ai chậm hơn ≥ 15% hoặc 3 ngày chưa tick được nhắc.
- **Email thứ Hai** (7:00): danh sách việc tuần mới, mỗi việc có nút **Đã xong** bấm thẳng từ email (liên kết ký HMAC, hết hạn 10 ngày, không cần đăng nhập). Tắt ở trang Kế hoạch.
- **Mentor**: người hỏi bật "Cho mentor xem kế hoạch" thì mentor thấy mục tiêu, tiến độ, chỗ kẹt ngay trong lịch hẹn. Kẹt quá 3 ngày → 10:00 gợi ý đúng mentor, mở sẵn hộp đặt lịch có lời nhắn.
- **Tự lái** (mỗi người tự bật): 3:00 AI tự đặt chỗ việc trong 14 ngày tới (sự kiện không cần biểu mẫu, gửi đơn dự án, rủ bạn học) và báo lại; xong kế hoạch thì AI lập sẵn kế hoạch tiếp theo (nháp).
- **Lệnh bằng câu nói**: ô "Nói với AI Planner" (gõ hoặc micro), chatbot và bot Telegram hiểu "xong SQL cơ bản", "tuần sau thêm 2 giờ ôn SQL", "dời Workshop sang tuần 5", "tuần này bận", "bỏ qua …". AI hiểu câu tự do; chưa có AI thì dùng quy tắc.
- **Thống kê** ở trang AI Planner cho nhóm: đang chạy, tỉ lệ hoàn thành, tiến độ trung bình, mục tiêu phổ biến, tài nguyên dùng nhiều, chỗ hay kẹt. Nút **Chạy ngay việc tự động** (quyền CONFIG).
- Công tắc mới: `planner_weekly_email`, `planner_auto_template`. Kiểm tra: `tests/api_v16.py` (với `/tmp/run_mail.sh`).

## 7j. Bản v15 – AI Planner

- Trang **Kế hoạch của tôi** (`ke-hoach.html`, cũng có trong trang quản trị › Cá nhân): nhập mục tiêu, trình độ, buổi rảnh, hạn chót → AI xếp kế hoạch theo tuần, chỉ từ tài nguyên có thật (bước lộ trình, khóa học, tài liệu, thử thách, sự kiện giữ đúng ngày giờ, mentor, dự án đang tìm người, việc làm, bạn học cùng mục tiêu). Chưa có khóa AI thì xếp theo quy tắc. Mỗi tuần không vượt số giờ rảnh.
- **Đặt tất cả**: đăng ký sự kiện (kèm vé QR), gửi đơn dự án, rủ bạn học; sự kiện cần biểu mẫu và lịch mentor thì mở trang tương ứng.
- Theo dõi: tick việc (đồng bộ hai chiều với Lộ trình học), tiến độ %, dự báo ngày xong, chuỗi ngày học, **Bị kẹt** (trợ lý gợi ý + mentor đúng kỹ năng + đăng câu hỏi lên Cộng đồng), **Tuần này bận**, thêm/bỏ việc.
- Tự động: 3:00 dời việc trễ, 19:00 nhắc việc ngày mai, Chủ nhật 8:00 nhìn lại tuần. Việc có trên Lịch chung và file .ics; Telegram `/kehoach`; chatbot trả lời theo kế hoạch của người hỏi; hoàn thành thì hiện trên portfolio.
- Leader/Admin: trang **AI Planner cho nhóm** – AI chia việc theo kỹ năng rồi giao vào bảng việc nhóm; bảng tiến độ (chỉ thành viên bật chia sẻ); Admin/Leader có quyền lộ trình xem **mục tiêu chưa có lộ trình** và để AI soạn nháp lộ trình (chưa đăng).
- Công tắc ở Điều khiển hệ thống: `planner_enabled`, `ai_planner`. Giới hạn 8 lần lập kế hoạch mỗi ngày mỗi người. Quyền mới `PLANNER_LEAD`.
- Kiểm tra: `tests/api_v15.py` (với `/tmp/run.sh`, phần AI cần máy chủ AI giả).

## 7i. Bản v14

| Hạng mục | Nội dung |
|---|---|
| Passkey | Đăng nhập bằng vân tay / Face ID / Windows Hello (WebAuthn, kiểm tra chữ ký ES256/RS256 trên máy chủ, không thư viện ngoài). Thêm/xóa ở Tài khoản › Bảo mật |
| Dữ liệu của tôi | Tải gói .zip dữ liệu cá nhân; yêu cầu xóa tài khoản, sau 7 ngày ẩn danh hóa (hủy được trong 7 ngày) |
| Lộ trình học | Trang `lo-trinh.html`; Admin/Leader soạn ở Admin › Lộ trình học (quyền `PATH_MANAGE`) |
| Bạn học | Thứ Hai 9:00 gợi ý 3 người (kỹ năng, trường, ngành, nhóm, giờ rảnh), AI soạn lời chào, gửi thành tin nhắn riêng |
| Portfolio | `/@ten-dang-nhap` (rewrite trong `render.yaml`), bật ở Tài khoản › Bạn học & portfolio, lưu PDF |
| Sự kiện trực tiếp | Admin › Sự kiện trực tiếp: tự cập nhật 5 giây, người tới theo 10 phút, nhắn người chưa tới |
| Vắng lâu | Admin › Thành viên vắng lâu: gợi ý lời hỏi thăm, gửi tin nhắn riêng; báo Leader mỗi thứ Hai |
| Có gì mới | Admin › Có gì mới (AI viết lại từ ghi chú); hộp nhắc góc dưới cho người chưa xem; trang `co-gi-moi.html` |
| Sao lưu Google Drive | Bản sao lưu Chủ nhật gửi lên Drive (`GOOGLE_DRIVE_*`), giữ 8 bản mới nhất |
| Trạng thái | Trang công khai `tinh-trang.html`: thành phần, 30 ngày, sự cố (đo mỗi 15 phút) |
| Trợ lý web | Nút hành động (đăng ký sự kiện, bắt đầu lộ trình…), hiểu trang đang xem, nói để hỏi / đọc to, "Gặp người thật" chuyển cho ban điều phối |
| Bot Telegram | Hỏi trợ lý ngay trong Telegram (nhớ lịch sử), lệnh /sukien /ve /thongbao /duan /lotrinh /tim /baocao /moi, nút gợi ý và nút mở web, trả lời trong nhóm khi được nhắc tên, giới hạn 20 tin/10 phút |

## 7h. Bản v13

| Hạng mục | Nội dung |
|---|---|
| Nhật ký đăng nhập | Tài khoản › Bảo mật: 30 lượt đăng nhập gần nhất (thiết bị, IP, đúng/sai), đếm lần sai trong 7 ngày, đăng xuất từng thiết bị. Bị tạm khóa do sai mật khẩu → thông báo + email cho chủ tài khoản. Nhật ký giữ 90 ngày |
| Bản tin tuần | 8:00 thứ Hai tự gửi email tóm tắt dự án mới, sự kiện 2 tuần tới, bài cộng đồng nổi bật, bài báo; mỗi tuần tối đa 1 lần, tuần trống không gửi. Admin › Gửi email thành viên: xem trước, gửi thử, gửi ngay. Công tắc `weekly_newsletter` |
| Số liệu cộng đồng | Trang công khai `so-lieu.html`: thành viên theo trường, tỉnh/thành, loại trường; dự án theo lĩnh vực, tình trạng; tăng trưởng 12 tháng; hoạt động 6 tháng. Chỉ số tổng hợp |
| Email nhắc sự kiện | 1 ngày trước sự kiện: email riêng từng người đăng ký (kể cả không có tài khoản) gồm giờ, địa điểm, mã vé, nút Google Calendar. Admin xem trước ở Quản lý sự kiện › Đăng ký. Công tắc `event_reminder_email` |
| Xem trước email | Nút Xem trước ở Gửi email thành viên: khung đúng như hộp thư, chuyển cỡ Máy tính / Điện thoại |

## 7g. Bản v12.7 (rà lỗi toàn hệ thống)

| Hạng mục | Nội dung |
|---|---|
| Rà soát | Gọi thử 145 API GET và 242 API ghi với 3 vai trò, dữ liệu sai kiểu; mở 82 trang × 4 vai trò × 2 cỡ màn |
| Lỗi dữ liệu | Lỗi khóa ngoại / thiếu trường / sai định dạng trả 400–409 kèm lời nhắn rõ thay vì 500 |
| Khởi động | Các bước chuyển đổi dữ liệu (danh mục trường, mô hình AI, hồ sơ Leader) chạy xong trước khi nhận yêu cầu; một bước lỗi không làm dừng máy chủ |
| Email | Khung thư có logo và màu Meta-mind-crew, kèm bản chữ thuần (ít vào Spam); `MAIL_REPLY_TO` tùy chọn |
| Bảo mật | API riêng tư `Cache-Control: no-store`, `X-Frame-Options: DENY`; trang tĩnh thêm HSTS và Permissions-Policy |
| Trang 404 | `404.html` có logo và đường về trang chủ |

## 7f. Nâng cấp v12

| Chức năng | Ở đâu | Ghi chú |
|---|---|---|
| Danh mục trường (≈540 trường ĐH, học viện, CĐ) | Ô "Trường" ở mọi biểu mẫu; Admin › Danh mục trường | Trigger CSDL `mmc_school_canon` đưa mọi cách gõ (khác dấu, ĐH/CĐ, mã BKA, viết tắt HUST) về một tên; tên lạ vào "Chờ duyệt" để gộp |
| Xác thực email | Đăng ký tự gửi mã 6 số + liên kết `xac-thuc-email.html` | Chỉ bắt buộc khi đã đặt `RESEND_API_KEY` và bật "Bắt buộc xác thực email"; tài khoản có sẵn được coi là đã xác thực |
| Gửi email thành viên | Admin › Gửi email thành viên | Tất cả / thành viên / Leader / một nhóm / người đăng ký sự kiện / một người; AI soạn giúp; chỉ gửi email đã xác thực |
| Google | Nút Google ở Đăng nhập và Đăng ký; menu tài khoản › Gắn tài khoản Google | Tài khoản Google mới: email đã xác thực, lấy ảnh đại diện, mời bổ sung trường/ngành; đặt mật khẩu không cần mật khẩu cũ |
| AI nhiều nhà cung cấp | Admin › Quản lý AI | Gemini (mặc định `gemini-3.8-flash`), Claude, OpenAI, Groq, OpenRouter, DeepSeek, Mistral, xAI, dịch vụ chuẩn OpenAI; mô hình bị ngừng thì tự hỏi `/models` và chuyển; nút "Chọn mô hình" |

| Thành viên tự đăng dự án | Tài khoản của tôi › Dự án của tôi; nút "Đăng dự án của bạn" ở trang Dự án | Chờ Admin/Leader duyệt (quyền `PROJECT_REVIEW`, ở Admin › Quản lý dự án); người đăng là trưởng dự án, tự quản lý bảng việc và nhận người tham gia; sửa dự án đã đăng thành bản nháp chờ duyệt |

| Leader tự lên trang Giới thiệu | Menu tài khoản › Hồ sơ trên trang Giới thiệu (cả trong trang quản trị) | Được phân quyền Leader là tự có hồ sơ cơ bản (trigger `mmc_leader_profile`), Leader/Admin sửa là hiện ngay; hạ quyền thì ẩn; công tắc "Leader tự đăng hồ sơ Giới thiệu" |
| Trợ lý AI nâng cấp | Nút "Hỏi trợ lý", kênh #tro-ly-ai; Admin › Cấu hình AI (câu hỏi thường gặp, phản hồi 👎) | `AssistantService`: tìm đúng dữ liệu liên quan (11 nguồn) kèm đường dẫn, nhớ 6 lượt trước, sổ tay cách dùng web, biết người đang hỏi; không có AI vẫn trả lời từ sổ tay/dữ liệu |

Kiểm tra: `python3 tests/api_v12.py` (cần máy chủ chạy với email giả lập, xem đầu file), `python3 tests/api_v12b.py`, `python3 tests/api_v12c.py`, `python3 tests/api_v13.py` (email giả lập, chờ khoảng 2 phút cho bộ lập lịch), `python3 tests/api_v14.py` (Drive giả lập), `python3 tests/api_v14b.py` (Telegram giả lập).

## 8. Sửa giao diện

- Sửa trực tiếp các file `.html` trong `frontend/`. Nếu thêm class Tailwind mới, build lại CSS:
  ```bash
  cd frontend
  npm install
  npm run build:css
  ```
- `design/build_frontend.py` tạo lại toàn bộ `.html` từ `design/stitch/` (sẽ **ghi đè** chỉnh sửa tay trong các file `.html`).

## 9. Kiểm tra API

```bash
python tests/api_v3.py http://localhost:8080      # Cộng đồng, Chat, Leader (database trống)
python tests/api_v4.py http://localhost:8080      # v4 (database trống; phần AI cần máy chủ AI giả ở cổng 9099)
```
(Chạy trên CSDL thử nghiệm — script tạo/xóa dữ liệu mẫu.)

Danh sách API chi tiết: [`docs/API.md`](docs/API.md).
