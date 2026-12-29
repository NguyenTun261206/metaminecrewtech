# API backend Meta-mind-crew

Mọi API trả JSON. Lỗi có dạng `{"error": "thông báo tiếng Việt", "status": 400}`.
API cần đăng nhập gửi header `Authorization: Bearer <token>` (token nhận từ đăng nhập/đăng ký).

## Công khai
| Phương thức | Đường dẫn | Mô tả |
|---|---|---|
| GET | `/api/health` | Kiểm tra máy chủ |
| GET | `/api/public/config` | Trạng thái đăng ký, bảo trì, danh mục lĩnh vực |
| GET | `/api/public/home` | Số liệu + thành viên chủ chốt (Trang chủ) |
| GET | `/api/public/members` | Hồ sơ chi tiết (Giới thiệu) |
| GET | `/api/public/projects?category=` | Dự án + thành viên tham gia |
| GET | `/api/public/articles?member=&q=` | Bài báo đã duyệt |
| GET | `/api/public/events` | Sự kiện sắp diễn ra |
| GET | `/api/public/contact` | Thông tin liên hệ |
| POST | `/api/public/visit` `{page}` | Ghi nhận lượt truy cập |
| POST | `/api/assistant/ask` `{question}` | Trợ lý hỏi đáp (AI hoặc quy tắc) |

## Tài khoản
| POST | `/api/auth/register` | `{fullName, username, email, password, confirmPassword, agree}` |
|---|---|---|
| POST | `/api/auth/login` | `{username, password}` → `{token, user}` (401 sai, 423 tạm khóa do nhập sai nhiều lần) |
| POST | `/api/auth/logout` | Hủy phiên hiện tại trên máy chủ |
| GET / PUT | `/api/auth/me` | Xem (kèm `permissions[]` = nhóm quyền) / tự sửa thông tin |
| POST | `/api/auth/change-password` | `{currentPassword, newPassword}` |
| POST | `/api/messages` | Thành viên gửi tin nhắn cho Admin `{content}` |
| POST | `/api/articles/submit` | Gửi bài báo chờ duyệt `{title, source, publishedDate, url, summary, memberSlugs[]}` |
| POST | `/api/leader/nominations` | (Leader) đề xuất bổ nhiệm `{nomineeName, nomineeSchool, position}` |

## Quản trị — mỗi API yêu cầu một nhóm quyền (xem `security/Permissions.java`)
- **Tổng quan** `ANALYTICS`: `GET /api/admin/dashboard`, `GET /api/admin/visits?days=7|30|90` (so kỳ trước, trang, nguồn, thiết bị, giờ)
- **Báo cáo lãnh đạo** `LEADER_REPORT`: `GET /api/admin/reports/leader?days=`; `REPORT_MANAGE`: `POST /api/admin/reports/generate`, `PUT /api/admin/reports/{id}` `{status}`
- **Tin nhắn / lịch hẹn** `MESSAGE_MANAGE` / `APPOINTMENT_MANAGE`: `POST /api/admin/messages/{id}/read`, `DELETE /api/admin/messages/{id}`, `GET|POST /api/admin/appointments`, `DELETE /api/admin/appointments/{id}`
- **Bổ nhiệm:** `GET /api/admin/nominations` (`STAFF_VIEW`), `POST /api/admin/nominations/{id}/approve|reject` (`NOMINATION_APPROVE`)
- **Tài khoản** (xem `STAFF_VIEW`; thành viên `STAFF_MANAGEMENT`; Leader/Admin `LEADER_MANAGEMENT`):
  `GET /api/admin/users?role=&status=all|active|locked|temp_locked|never_login&q=&sort=&limit=&offset=`, `GET /api/admin/users/{id}`,
  `POST /api/admin/users` `{fullName, username, email, role, password?}` → `tempPassword` khi không tự đặt, `PUT /api/admin/users/{id}`,
  `POST .../reset-password` → `tempPassword`, `POST .../set-password` `{newPassword, requireChange}`, `.../lock`, `.../unlock`, `.../clear-lockout`, `.../logout-all`,
  `.../promote` `{title, permissions}`, `.../demote`, `DELETE /api/admin/users/{id}`, `GET /api/admin/leaders`,
  `POST /api/admin/users/export` `{mode: "LIST"}` hoặc `{mode: "NEW_PASSWORDS", ids[], confirm: true}` → tệp .xlsx
- **Bài báo** `ARTICLE_REVIEW` (xóa: `ARTICLE_DELETE`): `GET /api/admin/articles?status=`, `POST /api/admin/articles`, `PUT|DELETE /api/admin/articles/{id}`, `POST /api/admin/articles/{id}/approve|request-revision|reject` `{note}`
- **Sự kiện** `EVENT_MANAGE`: `GET|POST /api/admin/events`, `PUT|DELETE /api/admin/events/{id}`
- **Thí sinh tiềm năng** `PROSPECT_MANAGE`: `GET /api/admin/candidates?stage=&q=`, `POST /api/admin/candidates`, `PUT /api/admin/candidates/{id}` `{stage, note, phone, contacted…}`, `POST .../invite`, `DELETE .../{id}`, `GET /api/admin/candidates/export` (.xlsx)
- **Kiểm tra dữ liệu** `DATA_CHECK`: `GET /api/admin/data-check?log=1`
- **Nhập liệu theo lô** `IMPORT_DATA` (nạp từng loại còn cần quyền của loại đó):
  `GET /api/admin/import`, `POST /api/admin/import/file` `{fileName, dataBase64}` (.xlsx/.csv/.tsv/.docx ≤ 6MB), `POST /api/admin/import/paste` `{text}`, `POST /api/admin/import/command` `{text}` (cần khóa AI),
  `GET /api/admin/import/{id}`, `PUT /api/admin/import/{id}/tables/{t}` `{kind|"SKIP", headerRow, mapping{cột: trường}, globals}`, `PUT /api/admin/import/{id}/rows` `{key, edits}` hoặc `{keys[], selected}`,
  `POST /api/admin/import/{id}/apply` → `{ok, failed, errors, createdAccounts}`, `DELETE /api/admin/import/{id}`
- **Hồ sơ công khai & dự án** `CONTENT_MANAGE`: `GET|POST /api/admin/profiles`, `PUT|DELETE /api/admin/profiles/{id}`, `GET|POST /api/admin/projects`, `PUT|DELETE /api/admin/projects/{id}`
- **AI:** `GET /api/admin/ai/status`, `GET /api/admin/ai/check`, `POST /api/admin/ai/check/run` (`AI_CHECK`);
  `GET|POST /api/admin/ai/keys`, `PUT|DELETE /api/admin/ai/keys/{id}`, `POST /api/admin/ai/keys/{id}/test`, `POST /api/admin/ai/test`, `POST|PUT|DELETE /api/admin/ai/check/questions[/{id}]` (`AI_CONFIG`)
- **Cấu hình:** `GET|PUT /api/admin/settings` — nhóm SWITCH/SECURITY/CONTENT cần `CONFIG`, AI cần `AI_CONFIG`, BANNER cần `SITE_BANNER`. Kiểu và biên của từng tham số ở `config/ConfigDefaults.java`.
- **Sao lưu** `BACKUP`: `GET|POST /api/admin/backups`, `POST /api/admin/backups/{id}/restore` `{confirm: true}`, `GET .../download`, `DELETE /api/admin/backups/{id}`
- **Lịch sử thay đổi** `REVISION_RESTORE`: `GET /api/admin/revisions?table=&key=&q=`, `POST /api/admin/revisions/{id}/restore`
- **Nhật ký** `AUDIT_VIEW` (Leader chỉ thấy thao tác của mình): `GET /api/admin/logs?type=ACTION|SYSTEM&action=&actor=&from=&to=&q=&limit=&offset=`, `GET /api/admin/logs/export` (.csv)

## Bản v2: ảnh, thành viên, sự kiện, chatbot
- **Ảnh:** `POST /api/media` `{dataBase64, fileName, purpose: AVATAR|PROFILE|PROJECT|OTHER}` (đăng nhập; JPG/PNG/WebP/GIF ≤ 2MB) → `{url: "/api/media/{id}"}`; `GET /api/media/{id}` (công khai)
- **Tài khoản của tôi** (đăng nhập): `GET /api/me/overview`, `GET /api/me/sessions`, `POST /api/me/sessions/logout-others`,
  `POST|DELETE /api/me/profile-request` (gửi / rút bản sửa hồ sơ công khai), `GET /api/me/articles`, `PUT /api/me/articles/{id}` (sửa khi chờ duyệt / bị yêu cầu sửa),
  `GET /api/me/events`, `GET /api/me/messages` (kèm trả lời của Admin)
- **Sự kiện:** `GET /api/public/events?scope=past` (kèm `registered`, `capacity`, `mine[]`), `GET /api/public/events/{id}`, `POST|DELETE /api/events/{id}/register` `{phone, note}`;
  Admin (`EVENT_MANAGE`): `GET /api/admin/events/{id}/registrations`, `.../registrations/export` (.xlsx), `DELETE .../registrations/{rid}`
- **Duyệt hồ sơ** (`PROFILE_REVIEW`): `GET /api/admin/profile-requests?status=`, `POST .../{id}/approve` `{isKeyMember, note}`, `POST .../{id}/reject` `{note}`
- **Tin nhắn:** `GET /api/admin/messages?filter=unread`, `POST /api/admin/messages/read-all`, `POST /api/admin/messages/{id}/reply` `{reply}` (`MESSAGE_MANAGE`)
- **Báo cáo:** `GET /api/admin/reports` (`LEADER_REPORT`)
- **Xóa toàn bộ dữ liệu** (Admin): `POST /api/admin/system/reset-data` `{confirm: "XOA TOAN BO DU LIEU"}`
- **Chatbot:** `POST /api/assistant/ask` `{question}` (công khai, giới hạn tần suất theo IP)
