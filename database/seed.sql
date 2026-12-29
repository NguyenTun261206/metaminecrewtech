-- =====================================================================
--  Meta-mind-crew — Dữ liệu mẫu (lấy từ bản thiết kế Stitch)
--  Backend chỉ chạy file này khi bảng members còn trống.
--  Tài khoản đăng nhập (users) được backend tạo riêng để băm mật khẩu.
-- =====================================================================

-- ---------- Thành viên chủ chốt ----------
INSERT INTO members (slug, full_name, position, short_bio, field, major, school, year_label, email, contact_extra, avatar_url, experiences, achievements, certificates, sort_order) VALUES
('minh-anh', 'Nguyễn Minh Anh', 'Điều phối cộng đồng',
 'Sinh viên ĐH Bách Khoa. Phụ trách xây dựng lộ trình sinh hoạt và kết nối nhóm kỹ thuật liên trường.',
 'Công nghệ & Hệ thống', 'Khoa học Máy tính', 'ĐH Bách Khoa Hà Nội', 'Năm 3',
 'minhanh@metamindcrew.vn', 'Zalo / SĐT: 0904 821 956', 'assets/img/members/minh-anh.jpg',
 '["Thực tập sinh Kỹ sư Phần mềm tại startup giáo dục (6 tháng).","Trưởng nhóm kỹ thuật cho 4 dự án sinh viên liên trường về hệ thống web."]',
 '["Giải Nhì cuộc thi Sáng tạo Phần mềm Sinh viên Toàn quốc 2025.","Học bổng Sinh viên Nghiên cứu Khoa học cấp trường 2 năm liền."]',
 '["AWS Certified Cloud Practitioner.","Meta Front-End Developer Professional Certificate."]', 1),
('thao-vy', 'Trần Thảo Vy', 'Trưởng ban Nội dung',
 'Sinh viên ĐH Kinh tế Quốc dân. Biên tập bài báo thành viên và điều phối truyền thông giữa các câu lạc bộ.',
 'Kinh tế & Truyền thông', 'Kinh doanh Số & Marketing', 'ĐH Kinh tế Quốc dân', 'Năm 3',
 'thaovy@metamindcrew.vn', 'fb.com/thaovy.mmc', 'assets/img/members/thao-vy.jpg',
 '["Cộng tác viên truyền thông sự kiện cho 3 diễn đàn sinh viên cấp thành phố.","Biên tập viên chuyên mục Dự án & Học thuật tại Meta-mind-crew."]',
 '["Top 5 cuộc thi Giải quyết Tình huống Kinh doanh Sinh viên 2025.","Tác giả bài nghiên cứu đăng kỷ yếu hội thảo sinh viên khối Kinh tế."]',
 '["Google Digital Marketing & E-commerce Certificate.","IELTS Academic 7.5."]', 2),
('hoang-nam', 'Lê Hoàng Nam', 'Phụ trách Dự án',
 'Sinh viên ĐH Khoa học Tự nhiên. Hỗ trợ các đội nhóm lên kế hoạch nghiên cứu và công bố kết quả dự án.',
 'Nghiên cứu & Dữ liệu', 'Khoa học Dữ liệu', 'ĐH Khoa học Tự nhiên', 'Năm 4',
 'hoangnam@metamindcrew.vn', 't.me/hoangnam_mmc', 'assets/img/members/hoang-nam.jpg',
 '["Trợ lý nghiên cứu tại phòng thí nghiệm Phân tích Dữ liệu Ứng dụng.","Cố vấn phương pháp nghiên cứu cho 12 nhóm sinh viên đa ngành."]',
 '["Giải Nhất Data Science Hackathon Sinh viên khu vực 2025.","Đồng tác giả 1 bài báo khoa học cấp hội nghị quốc gia."]',
 '["Google Data Analytics Professional Certificate.","DeepLearning.AI Machine Learning Specialization."]', 3),
('gia-han', 'Phạm Gia Hân', 'Thiết kế Sản phẩm',
 'Sinh viên ĐH Kiến trúc. Định hướng giao diện đồng bộ giữa nền tảng web và ứng dụng di động của cộng đồng.',
 'Thiết kế & Sáng tạo', 'Thiết kế Đồ họa & Tương tác', 'ĐH Kiến trúc', 'Năm 3',
 'giahan@metamindcrew.vn', 'behance.net/giahan_mmc', 'assets/img/members/gia-han.jpg',
 '["Thiết kế UI/UX tự do cho các dự án ứng dụng học tập của sinh viên.","Phụ trách hệ thống nhận diện và giao diện Web/App cho Meta-mind-crew."]',
 '["Giải Ba cuộc thi Thiết kế Sản phẩm Số Sinh viên Toàn quốc 2025.","Triển lãm đồ án xuất sắc khoa Mỹ thuật Ứng dụng."]',
 '["Google UX Design Professional Certificate.","Adobe Certified Professional in Visual Design."]', 4);

-- ---------- Dự án ----------
INSERT INTO projects (title, category, year, description, sort_order) VALUES
('Sổ tay Học bổng Liên trường', 'giao-duc', 2026,
 'Cổng tổng hợp học bổng, cơ hội thực tập nghiên cứu và tài liệu hướng dẫn nộp hồ sơ dành cho sinh viên nhiều trường đại học.', 1),
('Trạm Đổi Sách Sinh Viên', 'kinh-te', 2026,
 'Nền tảng kết nối sinh viên trao đổi giáo trình cũ, tài liệu ôn thi và dụng cụ học tập theo mô hình tuần hoàn giữa các trường.', 2),
('Bản đồ Không gian Tự học', 'thiet-ke', 2025,
 'Bản đồ gợi ý thư viện, góc học tập yên tĩnh và phòng đọc mở cửa muộn quanh các khu ký túc xá, có đánh giá từ chính sinh viên.', 3),
('Trợ lý Tóm tắt Tài liệu Học thuật', 'cong-nghe', 2025,
 'Công cụ giúp sinh viên trích xuất ý chính, lập dàn ý và sắp xếp trích dẫn khi đọc tài liệu học thuật tiếng Việt.', 4);

INSERT INTO project_members (project_id, member_id, member_name, responsibility, sort_order)
SELECT p.id, m.id, x.member_name, x.resp, x.ord
FROM (VALUES
  ('Sổ tay Học bổng Liên trường',        'minh-anh', 'Nguyễn Minh Anh', 'Kiến trúc hệ thống & tìm kiếm', 1),
  ('Sổ tay Học bổng Liên trường',        'hoang-nam','Lê Hoàng Nam',    'Thu thập & chuẩn hóa dữ liệu', 2),
  ('Sổ tay Học bổng Liên trường',        'thao-vy',  'Trần Thảo Vy',    'Biên tập nội dung & kết nối trường', 3),
  ('Trạm Đổi Sách Sinh Viên',            'thao-vy',  'Trần Thảo Vy',    'Mô hình vận hành & truyền thông', 1),
  ('Trạm Đổi Sách Sinh Viên',            'gia-han',  'Phạm Gia Hân',    'Thiết kế giao diện & luồng đổi sách', 2),
  ('Trạm Đổi Sách Sinh Viên',            NULL,       'Đỗ Minh Quân',    'Phát triển quản lý kho sách', 3),
  ('Bản đồ Không gian Tự học',           'gia-han',  'Phạm Gia Hân',    'Thiết kế bản đồ & thẻ địa điểm', 1),
  ('Bản đồ Không gian Tự học',           'minh-anh', 'Nguyễn Minh Anh', 'Tích hợp bộ lọc khoảng cách', 2),
  ('Bản đồ Không gian Tự học',           NULL,       'Vũ Ngọc Linh',    'Khảo sát thực địa & đánh giá', 3),
  ('Trợ lý Tóm tắt Tài liệu Học thuật',  'hoang-nam','Lê Hoàng Nam',    'Xây dựng mô hình trích xuất', 1),
  ('Trợ lý Tóm tắt Tài liệu Học thuật',  'minh-anh', 'Nguyễn Minh Anh', 'Giao diện đọc & xuất ghi chú', 2),
  ('Trợ lý Tóm tắt Tài liệu Học thuật',  NULL,       'Hoàng Đức Thịnh', 'Kiểm thử cùng sinh viên năm nhất', 3)
) AS x(project_title, slug, member_name, resp, ord)
JOIN projects p ON p.title = x.project_title
LEFT JOIN members m ON m.slug = x.slug;

-- ---------- Bài báo ----------
INSERT INTO articles (source, published_date, title, summary, url, status, submitted_name) VALUES
('Báo Sinh Viên Việt Nam', '2026-01-18',
 'Nhóm sinh viên Bách Khoa đạt giải Nhì Sáng tạo Phần mềm với công cụ kết nối học thuật',
 'Bài viết ghi nhận hành trình của Nguyễn Minh Anh và cộng sự khi xây dựng nền tảng hỗ trợ sinh viên nhiều trường ghép đội làm dự án thực tế ngay từ năm hai đại học.',
 'https://svvn.tienphong.vn', 'APPROVED', 'Trần Thảo Vy'),
('Tạp chí Khoa học Trẻ', '2025-12-09',
 'Giải pháp trích xuất ý chính tài liệu tiếng Việt giành giải Nhất Data Science Hackathon',
 'Phỏng vấn Lê Hoàng Nam về mô hình xử lý văn bản học thuật giúp rút ngắn thời gian đọc tài liệu cho sinh viên năm nhất.',
 'https://khoahoctre.vn', 'APPROVED', 'Trần Thảo Vy'),
('Kỷ yếu Kinh tế Số 2025', '2025-11-04',
 'Mô hình trao đổi giáo trình tuần hoàn trong cộng đồng sinh viên liên trường',
 'Nghiên cứu trường hợp do Trần Thảo Vy đồng thực hiện, phân tích thói quen chia sẻ tài liệu và hiệu quả tiết kiệm chi phí học tập.',
 'https://kinhteso.vn', 'APPROVED', 'Trần Thảo Vy'),
('Diễn đàn Thiết kế Trẻ', '2025-10-21',
 'Từ đồ án sinh viên đến bản đồ không gian tự học thân thiện trên di động',
 'Chia sẻ của Phạm Gia Hân về cách thiết kế giao diện rõ ràng, dễ đọc cho sinh viên tìm chỗ học yên tĩnh quanh trường.',
 'https://thietketre.vn', 'APPROVED', 'Phạm Gia Hân'),
('VnExpress Giáo dục', '2026-02-06',
 'Khi sinh viên kỹ thuật và kinh tế ngồi chung bàn làm dự án cộng đồng',
 'Phóng sự ngắn về mô hình sinh hoạt đa lĩnh vực của Meta-mind-crew, nơi Nguyễn Minh Anh và Trần Thảo Vy cùng điều phối các nhóm liên ngành.',
 'https://vnexpress.net/giao-duc', 'APPROVED', 'Trần Thảo Vy'),
('Tạp chí Khoa học Sinh viên', '2026-12-29',
 'Ứng dụng AI hỗ trợ tóm tắt tài liệu cho sinh viên năm nhất',
 'Bài viết giới thiệu công cụ tóm tắt tài liệu do nhóm Meta-mind-crew phát triển.',
 'https://khoahocsinhvien.vn', 'PENDING', 'Trần Thảo Vy'),
('Diễn đàn Kiến trúc Trẻ', '2026-12-28',
 'Thiết kế không gian học tập mở tại ký túc xá liên trường',
 'Đề xuất bố trí không gian học tập mở cho ký túc xá dùng chung giữa các trường.',
 NULL, 'PENDING', 'Phạm Gia Hân');

INSERT INTO article_members (article_id, member_id)
SELECT a.id, m.id FROM (VALUES
  ('Nhóm sinh viên Bách Khoa đạt giải Nhì Sáng tạo Phần mềm với công cụ kết nối học thuật', 'minh-anh'),
  ('Giải pháp trích xuất ý chính tài liệu tiếng Việt giành giải Nhất Data Science Hackathon', 'hoang-nam'),
  ('Mô hình trao đổi giáo trình tuần hoàn trong cộng đồng sinh viên liên trường', 'thao-vy'),
  ('Từ đồ án sinh viên đến bản đồ không gian tự học thân thiện trên di động', 'gia-han'),
  ('Khi sinh viên kỹ thuật và kinh tế ngồi chung bàn làm dự án cộng đồng', 'minh-anh'),
  ('Khi sinh viên kỹ thuật và kinh tế ngồi chung bàn làm dự án cộng đồng', 'thao-vy'),
  ('Ứng dụng AI hỗ trợ tóm tắt tài liệu cho sinh viên năm nhất', 'minh-anh'),
  ('Thiết kế không gian học tập mở tại ký túc xá liên trường', 'gia-han')
) AS x(title, slug)
JOIN articles a ON a.title = x.title
JOIN members m ON m.slug = x.slug;

-- ---------- Sự kiện ----------
INSERT INTO events (title, event_date, location, registrations, is_open) VALUES
('Workshop Ghép đội Dự án Mùa Xuân',        '2027-01-05', 'Hội trường B1 ĐH Bách Khoa', 84, TRUE),
('Talkshow Chia sẻ Nghiên cứu Liên ngành',  '2027-01-12', 'Trực tuyến qua nền tảng cộng đồng', 112, TRUE),
('Ngày hội Trưng bày Sản phẩm Web & App',   '2027-01-25', 'Cơ sở ĐH Kinh tế Quốc dân', 0, TRUE);

-- ---------- Thí sinh tiềm năng ----------
INSERT INTO candidates (full_name, school, year_label, strength, score) VALUES
('Ngô Bảo Trâm',  'ĐH Ngoại thương',         'Năm 3', 'Phân tích kinh doanh & Quản trị sản phẩm', 94),
('Bùi Quang Huy', 'ĐH Công nghệ (ĐHQGHN)',   'Năm 2', 'Kỹ thuật dữ liệu & Hệ thống web', 91),
('Lý Thu Hà',     'ĐH Sư phạm Hà Nội',       'Năm 2', 'Truyền thông giáo dục & Nội dung số', 88);

-- ---------- Đề xuất bổ nhiệm Leader ----------
INSERT INTO leader_nominations (nominee_name, nominee_school, proposer_name, position) VALUES
('Đỗ Minh Khoa', 'ĐH Khoa học Tự nhiên', 'Lê Hoàng Nam', 'Leader nhóm Dữ liệu'),
('Vũ Ngọc Mai',  'ĐH Kinh tế Quốc dân',  'Trần Thảo Vy', 'Leader Truyền thông');

-- ---------- Tin nhắn gửi Admin ----------
INSERT INTO admin_messages (sender_name, sender_title, sender_avatar, content, is_read, created_at) VALUES
('Trần Thảo Vy', 'Ban Nội dung',      'assets/img/members/thao-vy.jpg',   'Nhờ Admin duyệt 2 bài báo mới về mô hình giáo trình tuần hoàn.', FALSE, NOW() - INTERVAL '2 hours'),
('Lê Hoàng Nam', 'Phụ trách Dự án',   'assets/img/members/hoang-nam.jpg', 'Đã gửi đề xuất bổ nhiệm Leader phụ trách nhóm Dữ liệu ĐH KHTN.', FALSE, NOW() - INTERVAL '1 day'),
('Phạm Gia Hân', 'Thiết kế Sản phẩm', 'assets/img/members/gia-han.jpg',   'Xin lịch họp chốt giao diện App di động cùng ban kỹ thuật.', FALSE, NOW() - INTERVAL '2 days');

-- ---------- Lịch hẹn ----------
INSERT INTO appointments (title, detail, start_at) VALUES
('Phỏng vấn thí sinh tiềm năng đợt 4', 'Phòng họp trực tuyến • 6 ứng viên liên trường', date_trunc('day', NOW()) + INTERVAL '14 hours'),
('Họp giao ban Leader hàng tuần', 'Tổng kết tiến độ dự án & duyệt nhân sự', date_trunc('day', NOW()) + INTERVAL '19 hours 30 minutes'),
('Kiểm tra sao lưu & cấu hình AI cuối năm', 'Bảo trì định kỳ cùng đội vận hành', date_trunc('day', NOW()) + INTERVAL '1 day 9 hours');

-- ---------- Báo cáo lãnh đạo ----------
INSERT INTO reports (title, summary, status) VALUES
('Báo cáo tăng trưởng Quý IV/2026', 'Mở rộng thêm 3 trường đối tác mới, 28 dự án hoàn thiện.', 'READY'),
('Đánh giá hiệu suất Leader các ban', '12/12 Leader đạt KPI hướng dẫn thành viên mới trong tháng.', 'APPROVED'),
('Kế hoạch đồng bộ Web & App 2027', 'Chuẩn hóa API đăng nhập và bảng tin dự án cho bản di động.', 'DRAFT');

-- ---------- Cấu hình hệ thống ----------
INSERT INTO settings (key, value) VALUES
('registration_open', 'true'),
('app_sync',          'true'),
('maintenance_mode',  'false'),
('ai_style',          '"Thân thiện, chuẩn mực sinh viên Việt Nam"'),
('ai_daily_limit',    '30'),
('ai_qa_enabled',     'true'),
('stats_override',    '{"schools": 14, "membersLabel": "160+"}'),
('contact', '{
   "email": "lienhe@metamindcrew.vn",
   "phone": "0904 821 956",
   "phoneOwner": "Nguyễn Minh Anh",
   "hours": "Thứ 2 – Thứ 7 • 08:30 – 20:00",
   "facebook": "https://fb.com/metamindcrew.vn",
   "zalo": "https://zalo.me/g/metamindcrew",
   "telegram": "https://t.me/metamindcrew_official",
   "tiktok": "https://www.tiktok.com/@metamindcrew.vn"
 }')
ON CONFLICT (key) DO NOTHING;

-- ---------- Nhật ký khởi tạo ----------
INSERT INTO audit_logs (actor_name, log_type, detail) VALUES
('Hệ thống tự động', 'SYSTEM', 'Khởi tạo cơ sở dữ liệu và dữ liệu mẫu Meta-mind-crew');
