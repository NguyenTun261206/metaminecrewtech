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
| `SEED_DEMO_DATA` | `true` = nạp dữ liệu mẫu khi CSDL trống |
| `AI_API_URL`, `AI_API_KEY`, `AI_MODEL` | (Không bắt buộc) 1 khóa AI dự phòng. Nên thêm khóa trong Admin › Hệ thống › Khóa API & mô hình. Không có khóa → dùng bộ quy tắc |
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
- **Admin · Tổng quan:** KPI; lượt truy cập 7 ngày + **Xem chi tiết** (7/30/90 ngày so với kỳ trước, người truy cập, phiên, người mới, trang, nguồn đến Google/Facebook/Zalo…, thiết bị, giờ đông nhất); **báo cáo lãnh đạo theo kỳ** (so kỳ trước, phễu thí sinh, hoạt động Leader, in/lưu PDF); tin nhắn; lịch hẹn.
- **Admin · Thành viên & Leader:** duyệt bổ nhiệm; tìm/lọc (đang hoạt động, đã khóa, tạm khóa do nhập sai, chưa đăng nhập); thêm (mật khẩu tạm hoặc tự đặt), sửa, khóa/mở khóa, **gỡ tạm khóa**, cấp mật khẩu tạm, **đặt mật khẩu cụ thể**, **đăng xuất mọi thiết bị**, xóa; phân quyền/hạ quyền/xuất mật khẩu mới cho Leader; **xuất Excel danh sách** và **cấp mật khẩu tạm hàng loạt & xuất Excel**; chi tiết tài khoản kèm hoạt động gần đây.
- **Admin · Nội dung:** duyệt/yêu cầu sửa/từ chối bài báo; sự kiện; thí sinh tiềm năng theo **giai đoạn chăm sóc** (Mới → Đã liên hệ → Quan tâm → Đã đăng ký → Đã vào nhóm / Không theo nữa), ghi chú, xuất Excel; **kiểm tra dữ liệu** 12 mục (lỗi / cần sửa / lưu ý); **nhập dữ liệu nhanh bằng AI theo lô**: dán bảng, **tải file Excel/CSV/Word**, hoặc **gõ yêu cầu bằng lời** → máy nhận ra bảng gì, dòng tiêu đề, cột nào là trường nào → so với dữ liệu hiện có: *Thêm mới / Cập nhật (cũ → mới) / Không đổi / Lỗi*, ô máy đoán được đánh dấu → chỉnh cách ghép cột, sửa từng dòng, chọn dòng → **Nạp**. Không có gì được ghi trước khi bấm Nạp; tài khoản mới được cấp mật khẩu tạm.
- **Admin · Hệ thống:** trạng thái AI; **khóa API & mô hình** (nhiều khóa Gemini/Groq/OpenAI, mã hóa trong CSDL, thứ tự ưu tiên, tự chuyển khóa/mô hình dự phòng khi lỗi, thử khóa); **kiểm tra trợ lý AI** bằng bộ câu hỏi chuẩn (ý bắt buộc / ý cấm, câu sai lên đầu, "mới sai", tự chạy mỗi đêm); cấu hình AI (giọng văn, giới hạn lượt, số từ, hướng dẫn bổ sung); công tắc hệ thống (kèm ai đổi lúc nào); bảo mật đăng nhập; sao lưu thủ công/tự động 02:00, tải về, khôi phục (tự sao lưu trước khi khôi phục); **lịch sử thay đổi** từng dòng (hồ sơ, dự án, bài báo, sự kiện, thí sinh, cấu hình) và khôi phục bản cũ; **nhật ký** có mã thao tác, đối tượng, chi tiết cũ → mới, IP, lọc theo loại / thao tác / người / ngày / từ khóa, xuất CSV.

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
