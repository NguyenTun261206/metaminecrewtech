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
├── database/schema.sql, seed.sql     ← SQL gốc (bản sao nằm trong backend/src/main/resources/db)
├── design/stitch/*.html              ← HTML gốc xuất từ Stitch
├── design/build_frontend.py          ← script chuyển HTML Stitch → frontend
├── tests/api_smoke.py                ← kiểm tra nhanh 60+ API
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

> Lần chạy đầu, backend tự tạo bảng (`schema.sql`), nạp dữ liệu mẫu từ thiết kế (`seed.sql`) và tạo tài khoản Admin.
> Nếu không đặt `ADMIN_INITIAL_PASSWORD`, mật khẩu ngẫu nhiên được in ra log — hãy đổi ngay sau khi đăng nhập.

Muốn chạy frontend riêng bằng **Live Server** (VS Code, cổng 5500): giữ backend chạy ở 8080, `config.js` tự gọi `http://localhost:8080`.

## 2. Tạo database trên Neon

1. Neon Console → dự án → **Connection Details** → chọn **Pooled connection** → sao chép chuỗi `postgresql://...?sslmode=require`.
2. Không cần chạy SQL thủ công: backend tự tạo bảng. (Muốn xem/chạy tay: mở *SQL Editor* và dán `database/schema.sql`, rồi `seed.sql`.)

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

## 5. Biến môi trường backend

| Biến | Ý nghĩa |
|---|---|
| `DATABASE_URL` | Chuỗi kết nối Neon (bắt buộc) |
| `APP_SECRET` | Bí mật máy chủ (Render tự sinh): mã hóa khóa AI trong CSDL, băm mã người truy cập. Không đổi sau khi đã chạy |
| `CORS_ORIGINS` | Domain frontend được phép gọi API, phân cách bằng dấu phẩy |
| `ADMIN_USERNAME`, `ADMIN_EMAIL`, `ADMIN_INITIAL_PASSWORD` | Tài khoản Admin tạo ở lần chạy đầu |
| `SEED_DEMO_DATA` | Mặc định `false`: CSDL mới chỉ có tài khoản Admin. `true` = nạp dữ liệu mẫu từ thiết kế Stitch (để thử) khi CSDL trống |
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

**Nâng cấp lên v2 tự dọn dữ liệu cũ:** lần đầu backend v2 khởi động với `SEED_DEMO_DATA=false`, nếu database còn dữ liệu cũ (dữ liệu mẫu bản trước) thì hệ thống tự sao lưu rồi xóa toàn bộ, chỉ giữ tài khoản Admin. Việc này chỉ chạy **một lần** (đánh dấu ở bảng `app_meta`).

**Dữ liệu mẫu:** mặc định không nạp (`SEED_DEMO_DATA=false`): database mới chỉ có tài khoản Admin. Muốn xem thử với dữ liệu từ thiết kế thì đặt `SEED_DEMO_DATA=true` cho một database trống.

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
python tests/api_smoke.py http://localhost:8080 admin <mật-khẩu-admin>
```
(Chạy trên CSDL thử nghiệm — script tạo/xóa dữ liệu mẫu.)

Danh sách API chi tiết: [`docs/API.md`](docs/API.md).
