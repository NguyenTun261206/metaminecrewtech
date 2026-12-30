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

## v3 – Cộng đồng, Chat tổng, Không gian Leader

### Bảng tin cộng đồng
| Phương thức | Đường dẫn | Quyền | Ghi chú |
|---|---|---|---|
| GET | `/api/community/posts?tag=&q=&view=all\|mine\|saved&page=` | Công khai (mine/saved cần đăng nhập) | Bài đã đăng, ghim lên đầu |
| GET | `/api/community/posts/{id}` | Công khai | Kèm `commentList` |
| POST | `/api/community/posts` | Thành viên | `{tag, title, body, imageUrl}`; tài khoản mới → `PENDING` |
| PUT / DELETE | `/api/community/posts/{id}` | Tác giả (Leader/Admin xóa trong phạm vi) | |
| POST | `/api/community/posts/{id}/like`, `/save`, `/comments` | Thành viên | Bật/tắt |
| DELETE | `/api/community/comments/{id}` | Tác giả / Leader | |
| POST | `/api/community/report` | Thành viên | `{type: POST\|COMMENT\|MESSAGE, id, reason}`; đủ ngưỡng tự ẩn |
| GET | `/api/community/sidebar`, `/api/public/community/highlights` | Công khai | Chủ đề, xếp hạng tuần, trang chủ |

### Chat tổng (chỉ thành viên đăng nhập, giao diện hỏi tin mới mỗi 4 giây)
| GET | `/api/chat/channels` | Kênh + số tin chưa đọc |
| GET | `/api/chat/channels/{slug}/messages?after=&before=&limit=` | Tin nhắn |
| POST | `/api/chat/channels/{slug}/messages` | `{body}`; `#thong-bao` chỉ Admin/Leader; `#tro-ly-ai` hoặc `@tro-ly …` → trợ lý AI trả lời |
| DELETE | `/api/chat/messages/{id}` | Thu hồi tin mình / Leader ẩn tin |
| GET | `/api/chat/online` | Người đang online (3 phút) |

### Không gian Leader (`COMMUNITY_MODERATE`; nhóm do Admin lập: `GROUP_MANAGE`)
| GET | `/api/leader/overview` | Số liệu trong phạm vi |
| GET | `/api/leader/queue/posts`, `/api/leader/queue/reports` | Hàng chờ |
| POST | `/api/leader/posts/{id}/approve\|revision\|hide\|restore\|pin` | `{note}` |
| POST | `/api/leader/reports/resolve` | `{type, id, action: remove\|dismiss}` |
| GET | `/api/leader/groups`, `/api/leader/groups/{id}/members`, `/members/export` | |
| POST / DELETE | `/api/leader/groups/{id}/members`, `/members/{uid}` | Leader quản lý nhóm mình |
| POST / PUT / DELETE | `/api/admin/groups`, `/api/admin/groups/{id}` | Admin |
| GET / POST | `/api/leader/groups/{id}/tasks`; PUT/DELETE `/api/leader/tasks/{id}` | Người được giao tự đổi trạng thái |
| POST | `/api/leader/groups/{id}/announce` | Đăng vào `#thong-bao` |
| GET | `/api/me/tasks` | Việc của tôi |

**Phạm vi Leader:** chỉ nội dung của thành viên trong nhóm mình phụ trách và thành viên chưa vào nhóm nào. Admin thấy tất cả.

## v6 – Trung tâm thông báo, cài đặt thông báo, số liệu thật

| Phương thức | Đường dẫn | Mô tả |
|---|---|---|
| GET | /api/notifications?filter=all\|unread\|mention&category=&q=&before=&limit= | Danh sách thông báo, số chưa đọc, đếm theo loại |
| GET | /api/notifications/count | Số chưa đọc + thông báo mới nhất (để phát âm thanh) |
| POST | /api/notifications/read | `{id}` một cái, `{ids:[]}` nhiều cái, `{}` tất cả |
| POST | /api/notifications/unread | `{id}` đánh dấu chưa đọc |
| POST | /api/notifications/delete | `{id}` xóa một thông báo |
| POST | /api/notifications/clear-read | Xóa các thông báo đã đọc |
| GET | /api/notifications/summary | Tóm tắt hôm nay (Admin/Leader thấy thêm hàng chờ) |
| GET/PUT | /api/notifications/prefs | Cài đặt: `prefs{LOAI:[web,email,âm thanh]}`, `quietFrom`, `quietTo`, `digest` (now/day/week) |
| GET | /api/public/stats | Số trường, dự án, thành viên, nhóm, sự kiện (luôn tính từ dữ liệu thật) |

Việc chạy nền mỗi 15 phút: gửi email gom (20:00 hằng ngày / tối Chủ nhật), nhắc việc sắp hạn và quá hạn, nhắc sự kiện ngày mai, nhắc Admin hàng chờ tồn đọng (8:00).
Thông báo bảo mật (thiết bị lạ, đổi mật khẩu, mở khóa, đổi quyền) luôn được gửi, không tắt được.

## v7 – Lịch chung, biểu mẫu sự kiện, chứng nhận, tìm nhanh, hoạt động, quyền Leader chi tiết, phân tích tuần, đa ngôn ngữ

| Phương thức | Đường dẫn | Mô tả |
|---|---|---|
| GET | /api/calendar?from=&to= | Lịch của người đăng nhập: sự kiện, hạn việc, điểm danh, lịch hẹn (Admin) |
| GET | /api/calendar/export | Tải tệp .ics |
| GET / POST | /api/calendar/link, /api/calendar/link/reset | Đường dẫn đăng ký lịch riêng (Google Calendar, Outlook) |
| GET | /api/public/calendar/{token}.ics | Lịch đăng ký (không cần đăng nhập, bí mật nằm trong đường dẫn) |
| POST | /api/events/{id}/register | Thêm `answers{q1..}` theo biểu mẫu của sự kiện |
| — | /api/admin/events (POST/PUT) | Thêm `startTime`, `endTime`, `formFields[]`, `certificateEnabled` |
| GET | /api/member/certificates | Giấy chứng nhận của tôi |
| GET | /api/public/certificates/{code} | Kiểm tra mã chứng nhận |
| POST | /api/admin/events/{id}/certificates | Cấp chứng nhận `{userIds:[]}` hoặc `{all:true}` |
| POST | /api/admin/certificates/revoke | Thu hồi `{code}` |
| GET | /api/member/activity | Dòng thời gian hoạt động của tôi |
| GET | /api/search?q= | Tìm nhanh (Ctrl+K); khách chỉ thấy nội dung công khai |
| GET/PUT | /api/admin/leaders/{id}/permissions | Phân quyền Leader chi tiết `{denied:[nhóm quyền]}` |
| GET | /api/admin/insight | Phân tích tuần (AI + nhận xét theo luật) |
| POST | /api/i18n/translate | `{lang, texts[]}` dịch giao diện, lưu vào bảng i18n_cache |
| PUT | /api/auth/lang | Lưu ngôn ngữ của tài khoản |

Việc chạy nền mới: bản tin sáng 7:00 (AI_DIGEST), phân tích tuần gửi Admin 8:00 thứ Hai, nhắc Leader khi bài chờ duyệt/báo cáo quá `escalate_remind_days` ngày và chuyển Admin khi quá `escalate_admin_days` ngày.
