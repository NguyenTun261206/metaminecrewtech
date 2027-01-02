-- =====================================================================
--  Meta-mind-crew — Lược đồ cơ sở dữ liệu (PostgreSQL / Neon)
--  Chạy được nhiều lần (idempotent). Backend tự chạy file này khi khởi động.
-- =====================================================================

-- ---------- Tài khoản & phân quyền ----------
CREATE TABLE IF NOT EXISTS users (
    id              BIGSERIAL PRIMARY KEY,
    full_name       VARCHAR(120) NOT NULL,
    username        VARCHAR(60)  NOT NULL UNIQUE,
    email           VARCHAR(160) NOT NULL UNIQUE,
    password_hash   VARCHAR(255) NOT NULL,
    role            VARCHAR(20)  NOT NULL DEFAULT 'MEMBER'  CHECK (role IN ('ADMIN','LEADER','MEMBER')),
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'  CHECK (status IN ('ACTIVE','LOCKED')),
    school          VARCHAR(160),
    major           VARCHAR(160),
    title           VARCHAR(120),          -- chức danh hiển thị, vd "Trưởng ban Nội dung"
    permissions     VARCHAR(255),          -- mô tả quyền của Leader, vd "Quản lý Bài báo & Truyền thông"
    avatar_url      TEXT,
    must_change_pw  BOOLEAN      NOT NULL DEFAULT FALSE,
    last_login_at   TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_users_role   ON users(role);
CREATE INDEX IF NOT EXISTS idx_users_status ON users(status);

-- ---------- Hồ sơ thành viên công khai (Trang chủ, Giới thiệu) ----------
CREATE TABLE IF NOT EXISTS members (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    slug            VARCHAR(80)  NOT NULL UNIQUE,
    full_name       VARCHAR(120) NOT NULL,
    position        VARCHAR(120),                 -- "Điều phối cộng đồng"
    short_bio       TEXT,                         -- mô tả ngắn trên Trang chủ
    field           VARCHAR(120),                 -- "Công nghệ & Hệ thống"
    major           VARCHAR(160),                 -- "Khoa học Máy tính"
    school          VARCHAR(160),                 -- "ĐH Bách Khoa Hà Nội"
    year_label      VARCHAR(40),                  -- "Năm 3"
    email           VARCHAR(160),
    contact_extra   VARCHAR(160),                 -- "Zalo / SĐT: 0904 821 956", "fb.com/..."
    avatar_url      TEXT,
    experiences     JSONB NOT NULL DEFAULT '[]'::jsonb,
    achievements    JSONB NOT NULL DEFAULT '[]'::jsonb,
    certificates    JSONB NOT NULL DEFAULT '[]'::jsonb,
    is_key_member   BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order      INT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- Dự án ----------
CREATE TABLE IF NOT EXISTS projects (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    category        VARCHAR(40)  NOT NULL,        -- cong-nghe | giao-duc | kinh-te | thiet-ke
    year            INT,
    description     TEXT,
    leader_user_id  BIGINT REFERENCES users(id) ON DELETE SET NULL,
    is_published    BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order      INT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS project_members (
    id              BIGSERIAL PRIMARY KEY,
    project_id      BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    member_id       BIGINT REFERENCES members(id) ON DELETE SET NULL,
    member_name     VARCHAR(120) NOT NULL,
    responsibility  VARCHAR(200),
    sort_order      INT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_project_members_project ON project_members(project_id);

-- ---------- Bài báo ----------
CREATE TABLE IF NOT EXISTS articles (
    id              BIGSERIAL PRIMARY KEY,
    source          VARCHAR(160) NOT NULL,        -- tên báo / tạp chí
    published_date  DATE,
    title           VARCHAR(300) NOT NULL,
    summary         TEXT,
    url             TEXT,
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING','APPROVED','REVISION','REJECTED')),
    review_note     TEXT,
    submitted_by    BIGINT REFERENCES users(id) ON DELETE SET NULL,
    submitted_name  VARCHAR(120),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_articles_status ON articles(status);

CREATE TABLE IF NOT EXISTS article_members (
    article_id      BIGINT NOT NULL REFERENCES articles(id) ON DELETE CASCADE,
    member_id       BIGINT NOT NULL REFERENCES members(id) ON DELETE CASCADE,
    PRIMARY KEY (article_id, member_id)
);

-- ---------- Sự kiện ----------
CREATE TABLE IF NOT EXISTS events (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    event_date      DATE NOT NULL,
    location        VARCHAR(200),
    registrations   INT NOT NULL DEFAULT 0,
    is_open         BOOLEAN NOT NULL DEFAULT TRUE,   -- đang mở đăng ký
    description     TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- Thí sinh tiềm năng ----------
CREATE TABLE IF NOT EXISTS candidates (
    id              BIGSERIAL PRIMARY KEY,
    full_name       VARCHAR(120) NOT NULL,
    school          VARCHAR(160),
    year_label      VARCHAR(40),
    strength        VARCHAR(200),
    score           INT CHECK (score BETWEEN 0 AND 100),
    email           VARCHAR(160),
    status          VARCHAR(20) NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW','INVITED','JOINED','REJECTED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- Đề xuất bổ nhiệm Leader ----------
CREATE TABLE IF NOT EXISTS leader_nominations (
    id              BIGSERIAL PRIMARY KEY,
    nominee_user_id BIGINT REFERENCES users(id) ON DELETE CASCADE,
    nominee_name    VARCHAR(120) NOT NULL,
    nominee_school  VARCHAR(160),
    proposer_id     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    proposer_name   VARCHAR(120),
    position        VARCHAR(160),
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    decided_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- Tin nhắn gửi Admin & lịch hẹn ----------
CREATE TABLE IF NOT EXISTS admin_messages (
    id              BIGSERIAL PRIMARY KEY,
    sender_id       BIGINT REFERENCES users(id) ON DELETE SET NULL,
    sender_name     VARCHAR(120) NOT NULL,
    sender_title    VARCHAR(120),
    sender_avatar   TEXT,
    content         TEXT NOT NULL,
    is_read         BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS appointments (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    detail          VARCHAR(300),
    start_at        TIMESTAMPTZ NOT NULL,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- Báo cáo lãnh đạo ----------
CREATE TABLE IF NOT EXISTS reports (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    summary         TEXT,
    status          VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','READY','APPROVED')),
    payload         JSONB,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- Thống kê truy cập ----------
CREATE TABLE IF NOT EXISTS page_visits (
    id              BIGSERIAL PRIMARY KEY,
    page            VARCHAR(60) NOT NULL,
    visitor_hash    VARCHAR(64),
    visited_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_page_visits_time ON page_visits(visited_at);

-- ---------- Cấu hình hệ thống (bật/tắt, AI, thông tin liên hệ) ----------
CREATE TABLE IF NOT EXISTS settings (
    key             VARCHAR(80) PRIMARY KEY,
    value           JSONB NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- Sử dụng AI ----------
CREATE TABLE IF NOT EXISTS ai_usage (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    assistant       VARCHAR(40) NOT NULL,          -- IMPORT | QA | TEST
    latency_ms      INT,
    success         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- Sao lưu ----------
CREATE TABLE IF NOT EXISTS backups (
    id              BIGSERIAL PRIMARY KEY,
    file_name       VARCHAR(160) NOT NULL,
    kind            VARCHAR(20) NOT NULL DEFAULT 'MANUAL' CHECK (kind IN ('AUTO','MANUAL')),
    size_bytes      BIGINT NOT NULL DEFAULT 0,
    data            JSONB NOT NULL,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- Nhật ký hệ thống & thao tác ----------
CREATE TABLE IF NOT EXISTS audit_logs (
    id              BIGSERIAL PRIMARY KEY,
    actor_id        BIGINT REFERENCES users(id) ON DELETE SET NULL,
    actor_name      VARCHAR(120) NOT NULL,
    log_type        VARCHAR(20) NOT NULL CHECK (log_type IN ('ACTION','SYSTEM')),
    detail          TEXT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_audit_logs_time ON audit_logs(created_at DESC);

-- =====================================================================
--  NÂNG CẤP 12/2026 — Admin theo mô hình dự án HHT Tuyển sinh (MMC NCKH)
--  (mọi câu lệnh đều chạy lại được nhiều lần)
-- =====================================================================

-- ---------- Bảo mật đăng nhập: tạm khóa khi nhập sai, phiên lưu ở máy chủ ----------
ALTER TABLE users ADD COLUMN IF NOT EXISTS failed_login_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN IF NOT EXISTS locked_until TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN IF NOT EXISTS password_changed_at TIMESTAMPTZ;

CREATE TABLE IF NOT EXISTS sessions (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash      CHAR(64) NOT NULL UNIQUE,          -- chỉ lưu SHA-256 của token
    ip              VARCHAR(64),
    user_agent      VARCHAR(300),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_seen_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at      TIMESTAMPTZ NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_sessions_user ON sessions(user_id);
CREATE INDEX IF NOT EXISTS idx_sessions_expires ON sessions(expires_at);

-- ---------- Nhật ký có cấu trúc: mã thao tác, đối tượng, chi tiết, IP ----------
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS action VARCHAR(60);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS target_type VARCHAR(40);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS target_id VARCHAR(80);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS payload JSONB;
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS ip VARCHAR(64);
CREATE INDEX IF NOT EXISTS idx_audit_logs_action ON audit_logs(action);

-- ---------- Lịch sử thay đổi: chép bản cũ trước mỗi lần sửa/xóa (để khôi phục) ----------
CREATE TABLE IF NOT EXISTS data_revisions (
    id              BIGSERIAL PRIMARY KEY,
    table_name      TEXT NOT NULL,
    row_key         TEXT NOT NULL,
    op              TEXT NOT NULL CHECK (op IN ('UPDATE', 'DELETE')),
    old_data        JSONB NOT NULL,
    changed         TEXT[] NOT NULL DEFAULT '{}',
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_data_revisions_row ON data_revisions(table_name, row_key, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_data_revisions_time ON data_revisions(created_at DESC);

CREATE OR REPLACE FUNCTION mmc_keep_revision() RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE
  ign  TEXT[] := array_remove(string_to_array(coalesce(TG_ARGV[1], ''), ','), '') || ARRAY['updated_at'];
  o    JSONB := to_jsonb(OLD) - ign;
  n    JSONB;
  diff TEXT[] := '{}';
BEGIN
  IF current_setting('mmc.skip_revision', true) = 'on' THEN RETURN NULL; END IF;
  IF TG_OP = 'UPDATE' THEN
    n := to_jsonb(NEW) - ign;
    IF o = n THEN RETURN NULL; END IF;
    SELECT coalesce(array_agg(k ORDER BY k), '{}') INTO diff FROM jsonb_object_keys(o) k WHERE o -> k IS DISTINCT FROM n -> k;
  END IF;
  INSERT INTO data_revisions (table_name, row_key, op, old_data, changed)
  VALUES (TG_TABLE_NAME, to_jsonb(OLD) ->> TG_ARGV[0], TG_OP, o, diff);
  RETURN NULL;
END $fn$;

DROP TRIGGER IF EXISTS trg_rev_members ON members;
CREATE TRIGGER trg_rev_members AFTER UPDATE OR DELETE ON members FOR EACH ROW EXECUTE FUNCTION mmc_keep_revision('id', '');
DROP TRIGGER IF EXISTS trg_rev_projects ON projects;
CREATE TRIGGER trg_rev_projects AFTER UPDATE OR DELETE ON projects FOR EACH ROW EXECUTE FUNCTION mmc_keep_revision('id', '');
DROP TRIGGER IF EXISTS trg_rev_articles ON articles;
CREATE TRIGGER trg_rev_articles AFTER UPDATE OR DELETE ON articles FOR EACH ROW EXECUTE FUNCTION mmc_keep_revision('id', '');
DROP TRIGGER IF EXISTS trg_rev_events ON events;
CREATE TRIGGER trg_rev_events AFTER UPDATE OR DELETE ON events FOR EACH ROW EXECUTE FUNCTION mmc_keep_revision('id', '');
DROP TRIGGER IF EXISTS trg_rev_candidates ON candidates;
CREATE TRIGGER trg_rev_candidates AFTER UPDATE OR DELETE ON candidates FOR EACH ROW EXECUTE FUNCTION mmc_keep_revision('id', '');
DROP TRIGGER IF EXISTS trg_rev_settings ON settings;
CREATE TRIGGER trg_rev_settings AFTER UPDATE OR DELETE ON settings FOR EACH ROW EXECUTE FUNCTION mmc_keep_revision('key', '');

-- ---------- Thí sinh tiềm năng: giai đoạn chăm sóc, ghi chú ----------
ALTER TABLE candidates ADD COLUMN IF NOT EXISTS stage VARCHAR(20) NOT NULL DEFAULT 'NEW';
ALTER TABLE candidates ADD COLUMN IF NOT EXISTS phone VARCHAR(20);
ALTER TABLE candidates ADD COLUMN IF NOT EXISTS note TEXT;
ALTER TABLE candidates ADD COLUMN IF NOT EXISTS source VARCHAR(60);
ALTER TABLE candidates ADD COLUMN IF NOT EXISTS last_contact_at TIMESTAMPTZ;
ALTER TABLE candidates ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- ---------- Thống kê truy cập: người truy cập (băm), nguồn, thiết bị ----------
ALTER TABLE page_visits ADD COLUMN IF NOT EXISTS session_hash VARCHAR(64);
ALTER TABLE page_visits ADD COLUMN IF NOT EXISTS is_new_visitor BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE page_visits ADD COLUMN IF NOT EXISTS source VARCHAR(40);
ALTER TABLE page_visits ADD COLUMN IF NOT EXISTS device VARCHAR(10) NOT NULL DEFAULT 'desktop';

-- ---------- Nhập liệu AI theo lô ----------
CREATE TABLE IF NOT EXISTS import_batches (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    source          VARCHAR(10) NOT NULL CHECK (source IN ('FILE','PASTE','COMMAND')),
    sheets          JSONB NOT NULL,                     -- [{name, grid:[[...]]}]
    tables          JSONB NOT NULL,                     -- [{kind, headerRow, mapping, globals, confidence, mapper, skip}]
    row_state       JSONB NOT NULL DEFAULT '{}'::jsonb, -- {"t:r": {selected, edits, appliedAt, result, error}}
    warnings        JSONB NOT NULL DEFAULT '[]'::jsonb,
    status          VARCHAR(12) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','PARTIAL','APPLIED','DISCARDED')),
    applied_count   INT NOT NULL DEFAULT 0,
    applied_at      TIMESTAMPTZ,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- Khóa API AI (mã hóa AES-256-GCM, chỉ trả 4 ký tự đầu/cuối) ----------
CREATE TABLE IF NOT EXISTS ai_api_keys (
    id              BIGSERIAL PRIMARY KEY,
    provider        VARCHAR(12) NOT NULL CHECK (provider IN ('GEMINI','GROQ','OPENAI','CUSTOM')),
    label           VARCHAR(80),
    base_url        VARCHAR(300) NOT NULL,
    key_cipher      TEXT NOT NULL,
    key_hint        VARCHAR(20) NOT NULL,
    key_sha         CHAR(64) NOT NULL UNIQUE,
    enabled         BOOLEAN NOT NULL DEFAULT TRUE,
    priority        INT NOT NULL DEFAULT 10,
    model           VARCHAR(80),
    last_used_at    TIMESTAMPTZ,
    last_error      TEXT,
    last_error_at   TIMESTAMPTZ,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE ai_usage ADD COLUMN IF NOT EXISTS provider VARCHAR(12);
ALTER TABLE ai_usage ADD COLUMN IF NOT EXISTS model VARCHAR(80);

-- ---------- Kiểm tra trợ lý AI: bộ câu hỏi chuẩn ----------
CREATE TABLE IF NOT EXISTS ai_check_questions (
    id              BIGSERIAL PRIMARY KEY,
    question        TEXT NOT NULL,
    must_include    JSONB NOT NULL DEFAULT '[]'::jsonb,  -- ["ý A|cách viết khác", "ý B"]
    must_not        JSONB NOT NULL DEFAULT '[]'::jsonb,
    enabled         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS ai_check_runs (
    id              BIGSERIAL PRIMARY KEY,
    trigger         VARCHAR(10) NOT NULL DEFAULT 'MANUAL' CHECK (trigger IN ('MANUAL','NIGHTLY')),
    total           INT NOT NULL DEFAULT 0,
    passed          INT NOT NULL DEFAULT 0,
    started_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    started_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finished_at     TIMESTAMPTZ
);
CREATE TABLE IF NOT EXISTS ai_check_results (
    id              BIGSERIAL PRIMARY KEY,
    run_id          BIGINT NOT NULL REFERENCES ai_check_runs(id) ON DELETE CASCADE,
    question_id     BIGINT REFERENCES ai_check_questions(id) ON DELETE SET NULL,
    question        TEXT NOT NULL,
    status          VARCHAR(6) NOT NULL CHECK (status IN ('PASS','FAIL','ERROR')),
    answer          TEXT,
    engine          VARCHAR(10),
    missing         JSONB NOT NULL DEFAULT '[]'::jsonb,
    forbidden       JSONB NOT NULL DEFAULT '[]'::jsonb,
    error           TEXT,
    latency_ms      INT
);
CREATE INDEX IF NOT EXISTS idx_ai_check_results_run ON ai_check_results(run_id);
ALTER TABLE ai_api_keys ADD COLUMN IF NOT EXISTS model VARCHAR(80);

-- =====================================================================
--  NÂNG CẤP v2 (12/2026): ảnh tải lên, khu vực thành viên, đăng ký sự kiện, tin nhắn 2 chiều
-- =====================================================================

-- Thông tin nội bộ của ứng dụng (KHÔNG nằm trong bản sao lưu)
CREATE TABLE IF NOT EXISTS app_meta (
    key             VARCHAR(60) PRIMARY KEY,
    value           TEXT,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Ảnh tải lên (lưu trong CSDL vì ổ đĩa Render bị xóa sau mỗi lần deploy)
CREATE TABLE IF NOT EXISTS media (
    id              BIGSERIAL PRIMARY KEY,
    mime            VARCHAR(40) NOT NULL CHECK (mime IN ('image/jpeg','image/png','image/webp','image/gif')),
    data            BYTEA NOT NULL,
    size_bytes      INT NOT NULL,
    file_name       VARCHAR(200),
    purpose         VARCHAR(30) NOT NULL DEFAULT 'OTHER',
    uploaded_by     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Ảnh dự án
ALTER TABLE projects ADD COLUMN IF NOT EXISTS image_url TEXT;

-- Thành viên tự sửa hồ sơ công khai -> chờ Admin/Leader duyệt
CREATE TABLE IF NOT EXISTS profile_requests (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    member_id       BIGINT REFERENCES members(id) ON DELETE CASCADE,
    data            JSONB NOT NULL,
    status          VARCHAR(12) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    review_note     TEXT,
    reviewed_by     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    reviewed_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_profile_requests_status ON profile_requests(status, created_at);

-- Đăng ký tham gia sự kiện
CREATE TABLE IF NOT EXISTS event_registrations (
    id              BIGSERIAL PRIMARY KEY,
    event_id        BIGINT NOT NULL REFERENCES events(id) ON DELETE CASCADE,
    user_id         BIGINT REFERENCES users(id) ON DELETE CASCADE,
    full_name       VARCHAR(120) NOT NULL,
    email           VARCHAR(160),
    phone           VARCHAR(20),
    school          VARCHAR(160),
    note            VARCHAR(500),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (event_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_event_registrations_event ON event_registrations(event_id);
ALTER TABLE events ADD COLUMN IF NOT EXISTS capacity INT;

-- Tin nhắn 2 chiều: Admin trả lời thành viên
ALTER TABLE admin_messages ADD COLUMN IF NOT EXISTS reply TEXT;
ALTER TABLE admin_messages ADD COLUMN IF NOT EXISTS replied_at TIMESTAMPTZ;
ALTER TABLE admin_messages ADD COLUMN IF NOT EXISTS replied_by BIGINT REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE admin_messages ADD COLUMN IF NOT EXISTS reply_seen BOOLEAN NOT NULL DEFAULT FALSE;

-- =====================================================================
--  NÂNG CẤP v3: Cộng đồng chia sẻ kinh nghiệm, Chat tổng, Không gian Leader
-- =====================================================================
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_seen_at TIMESTAMPTZ;

-- Nhóm do Admin lập, giao cho một Leader phụ trách
CREATE TABLE IF NOT EXISTS crew_groups (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(120) NOT NULL UNIQUE,
    description     VARCHAR(500),
    leader_id       BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS group_members (
    group_id        BIGINT NOT NULL REFERENCES crew_groups(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_label      VARCHAR(60) NOT NULL DEFAULT 'Thành viên',
    joined_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (group_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_group_members_user ON group_members(user_id);
CREATE TABLE IF NOT EXISTS group_tasks (
    id              BIGSERIAL PRIMARY KEY,
    group_id        BIGINT NOT NULL REFERENCES crew_groups(id) ON DELETE CASCADE,
    title           VARCHAR(200) NOT NULL,
    assignee_id     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    due_date        DATE,
    status          VARCHAR(10) NOT NULL DEFAULT 'TODO' CHECK (status IN ('TODO','DOING','DONE')),
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_group_tasks_group ON group_tasks(group_id, status);

-- Bảng tin cộng đồng
CREATE TABLE IF NOT EXISTS community_posts (
    id              BIGSERIAL PRIMARY KEY,
    author_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    tag             VARCHAR(20) NOT NULL CHECK (tag IN ('KINH_NGHIEM','HOI_DAP','TIM_DONG_DOI','CO_HOI')),
    title           VARCHAR(160) NOT NULL,
    body            TEXT NOT NULL,
    image_url       TEXT,
    status          VARCHAR(12) NOT NULL DEFAULT 'PUBLISHED' CHECK (status IN ('PENDING','PUBLISHED','REVISION','HIDDEN')),
    review_note     VARCHAR(500),
    reviewed_by     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    reviewed_at     TIMESTAMPTZ,
    pinned          BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_community_posts_status ON community_posts(status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_community_posts_author ON community_posts(author_id);
CREATE TABLE IF NOT EXISTS community_comments (
    id              BIGSERIAL PRIMARY KEY,
    post_id         BIGINT NOT NULL REFERENCES community_posts(id) ON DELETE CASCADE,
    author_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    body            VARCHAR(2000) NOT NULL,
    hidden          BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_community_comments_post ON community_comments(post_id, id);
CREATE TABLE IF NOT EXISTS community_reactions (
    post_id         BIGINT NOT NULL REFERENCES community_posts(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (post_id, user_id)
);
CREATE TABLE IF NOT EXISTS community_saves (
    post_id         BIGINT NOT NULL REFERENCES community_posts(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (post_id, user_id)
);

-- Báo cáo vi phạm (bài, bình luận, tin nhắn chat)
CREATE TABLE IF NOT EXISTS content_reports (
    id              BIGSERIAL PRIMARY KEY,
    target_type     VARCHAR(10) NOT NULL CHECK (target_type IN ('POST','COMMENT','MESSAGE')),
    target_id       BIGINT NOT NULL,
    reporter_id     BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    reason          VARCHAR(300),
    status          VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','RESOLVED','DISMISSED')),
    handled_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    handled_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (target_type, target_id, reporter_id)
);
CREATE INDEX IF NOT EXISTS idx_content_reports_open ON content_reports(status, target_type, target_id);

-- Chat tổng
CREATE TABLE IF NOT EXISTS chat_channels (
    id              BIGSERIAL PRIMARY KEY,
    slug            VARCHAR(40) NOT NULL UNIQUE,
    name            VARCHAR(80) NOT NULL,
    description     VARCHAR(200),
    staff_only_post BOOLEAN NOT NULL DEFAULT FALSE,
    is_bot          BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order      INT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS chat_messages (
    id              BIGSERIAL PRIMARY KEY,
    channel_id      BIGINT NOT NULL REFERENCES chat_channels(id) ON DELETE CASCADE,
    user_id         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    body            VARCHAR(2000) NOT NULL,
    is_bot          BOOLEAN NOT NULL DEFAULT FALSE,
    for_user_id     BIGINT REFERENCES users(id) ON DELETE CASCADE,   -- kênh trợ lý: chỉ người hỏi thấy
    hidden          BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_chat_messages_channel ON chat_messages(channel_id, id);
CREATE TABLE IF NOT EXISTS chat_reads (
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    channel_id      BIGINT NOT NULL REFERENCES chat_channels(id) ON DELETE CASCADE,
    last_read_id    BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, channel_id)
);
INSERT INTO chat_channels(slug, name, description, staff_only_post, is_bot, sort_order) VALUES
 ('chung', 'chung', 'Trò chuyện chung của cả cộng đồng', FALSE, FALSE, 1),
 ('hoi-dap-hoc-tap', 'hoi-dap-hoc-tap', 'Hỏi đáp kiến thức, tài liệu học tập', FALSE, FALSE, 2),
 ('tim-dong-doi', 'tim-dong-doi', 'Ghép đội làm dự án, cuộc thi', FALSE, FALSE, 3),
 ('du-an', 'du-an', 'Trao đổi về các dự án đang chạy', FALSE, FALSE, 4),
 ('thong-bao', 'thong-bao', 'Thông báo chính thức từ Admin và Leader', TRUE, FALSE, 5),
 ('tro-ly-ai', 'tro-ly-ai', 'Hỏi trợ lý AI về cộng đồng (chỉ bạn và trợ lý thấy câu trả lời ở kênh này)', FALSE, TRUE, 6)
ON CONFLICT (slug) DO NOTHING;

-- =====================================================================
--  NÂNG CẤP v4: thông báo, @nhắc tên, trả lời & cảm xúc chat, kênh nhóm, tin nhắn riêng,
--  bình chọn, điểm danh, lời giải hay nhất, thư viện tài liệu, AI hỗ trợ, quên mật khẩu, Google
-- =====================================================================
CREATE TABLE IF NOT EXISTS notifications (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type            VARCHAR(30) NOT NULL,
    title           VARCHAR(200) NOT NULL,
    body            VARCHAR(400),
    link            VARCHAR(300),
    actor_id        BIGINT REFERENCES users(id) ON DELETE SET NULL,
    read_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_notifications_user ON notifications(user_id, id DESC);

-- Bình luận do trợ lý AI viết (gợi ý lời giải) và lời giải hay nhất
ALTER TABLE community_comments ALTER COLUMN author_id DROP NOT NULL;
ALTER TABLE community_comments ADD COLUMN IF NOT EXISTS is_bot BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE community_posts ADD COLUMN IF NOT EXISTS solved_comment_id BIGINT;
ALTER TABLE community_posts ADD COLUMN IF NOT EXISTS ai_flag VARCHAR(300);
ALTER TABLE community_posts ADD COLUMN IF NOT EXISTS ai_summary TEXT;

-- Kênh nhóm (chỉ thành viên nhóm) và tin nhắn riêng 1-1
ALTER TABLE chat_channels ADD COLUMN IF NOT EXISTS kind VARCHAR(10) NOT NULL DEFAULT 'PUBLIC';
ALTER TABLE chat_channels ADD COLUMN IF NOT EXISTS group_id BIGINT REFERENCES crew_groups(id) ON DELETE CASCADE;
CREATE TABLE IF NOT EXISTS chat_channel_members (
    channel_id      BIGINT NOT NULL REFERENCES chat_channels(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    blocked         BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (channel_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_chat_channel_members_user ON chat_channel_members(user_id);
ALTER TABLE chat_messages ADD COLUMN IF NOT EXISTS reply_to_id BIGINT;
ALTER TABLE chat_messages ADD COLUMN IF NOT EXISTS poll_id BIGINT;
CREATE TABLE IF NOT EXISTS chat_reactions (
    message_id      BIGINT NOT NULL REFERENCES chat_messages(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    emoji           VARCHAR(8) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (message_id, user_id, emoji)
);
CREATE TABLE IF NOT EXISTS user_blocks (
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    blocked_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, blocked_id)
);

-- Bình chọn trong kênh chat
CREATE TABLE IF NOT EXISTS polls (
    id              BIGSERIAL PRIMARY KEY,
    channel_id      BIGINT NOT NULL REFERENCES chat_channels(id) ON DELETE CASCADE,
    question        VARCHAR(300) NOT NULL,
    options         JSONB NOT NULL,
    multi           BOOLEAN NOT NULL DEFAULT FALSE,
    closes_at       TIMESTAMPTZ,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS poll_votes (
    poll_id         BIGINT NOT NULL REFERENCES polls(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    option_idx      INT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (poll_id, user_id, option_idx)
);

-- Điểm danh buổi sinh hoạt
CREATE TABLE IF NOT EXISTS attendance_sessions (
    id              BIGSERIAL PRIMARY KEY,
    group_id        BIGINT REFERENCES crew_groups(id) ON DELETE CASCADE,
    event_id        BIGINT REFERENCES events(id) ON DELETE SET NULL,
    title           VARCHAR(200) NOT NULL,
    code            VARCHAR(10) NOT NULL,
    opens_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    closes_at       TIMESTAMPTZ NOT NULL,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS attendance_records (
    session_id      BIGINT NOT NULL REFERENCES attendance_sessions(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    checked_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (session_id, user_id)
);

-- Thư viện tài liệu (tệp lưu trong bảng document_files, tối đa vài MB mỗi tệp)
CREATE TABLE IF NOT EXISTS documents (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    description     VARCHAR(1000),
    category        VARCHAR(40) NOT NULL DEFAULT 'KHAC',
    tags            VARCHAR(300),
    url             TEXT,
    mime            VARCHAR(120),
    file_name       VARCHAR(200),
    size_bytes      INT,
    status          VARCHAR(12) NOT NULL DEFAULT 'PUBLISHED' CHECK (status IN ('PENDING','PUBLISHED','HIDDEN')),
    downloads       INT NOT NULL DEFAULT 0,
    uploaded_by     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_documents_status ON documents(status, created_at DESC);
CREATE TABLE IF NOT EXISTS document_files (
    document_id     BIGINT PRIMARY KEY REFERENCES documents(id) ON DELETE CASCADE,
    data            BYTEA NOT NULL
);

-- Quên mật khẩu qua email, đăng nhập Google
CREATE TABLE IF NOT EXISTS password_resets (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash      VARCHAR(64) NOT NULL UNIQUE,
    expires_at      TIMESTAMPTZ NOT NULL,
    used_at         TIMESTAMPTZ,
    ip              VARCHAR(64),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE users ADD COLUMN IF NOT EXISTS google_sub VARCHAR(64);
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_google_sub ON users(google_sub) WHERE google_sub IS NOT NULL;

-- =====================================================================
--  NÂNG CẤP v6: trung tâm thông báo + cài đặt thông báo
-- =====================================================================
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS category VARCHAR(20);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS hits INT NOT NULL DEFAULT 1;
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS email_state VARCHAR(10);   -- NULL | PENDING | SENT
CREATE INDEX IF NOT EXISTS idx_notifications_email ON notifications(email_state) WHERE email_state = 'PENDING';

CREATE TABLE IF NOT EXISTS notification_prefs (
    user_id         BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    prefs           JSONB NOT NULL DEFAULT '{}'::jsonb,   -- {"MENTION":[web,email,sound],...}
    quiet_from      VARCHAR(5),
    quiet_to        VARCHAR(5),
    digest          VARCHAR(10) NOT NULL DEFAULT 'now',   -- now | day | week
    last_digest_at  TIMESTAMPTZ,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS known_devices (
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    ua_hash         VARCHAR(64) NOT NULL,
    label           VARCHAR(120),
    first_seen      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, ua_hash)
);

-- Việc sắp tới hạn đã được nhắc chưa (để không nhắc lặp)
ALTER TABLE group_tasks ADD COLUMN IF NOT EXISTS reminded_at TIMESTAMPTZ;
-- Sự kiện đã nhắc người đăng ký chưa
ALTER TABLE events ADD COLUMN IF NOT EXISTS reminded_at TIMESTAMPTZ;
-- Số liệu Trang chủ giờ luôn tính từ dữ liệu thật
DELETE FROM settings WHERE key = 'stats_override';

-- =====================================================================
--  NÂNG CẤP v7: lịch chung, nhắc & chuyển cấp, biểu mẫu sự kiện, giấy chứng nhận,
--  phân quyền Leader chi tiết, đa ngôn ngữ
-- =====================================================================
ALTER TABLE users ADD COLUMN IF NOT EXISTS calendar_token VARCHAR(48);
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_calendar_token ON users(calendar_token) WHERE calendar_token IS NOT NULL;
ALTER TABLE users ADD COLUMN IF NOT EXISTS perm_denied TEXT;          -- nhóm quyền Admin tắt riêng cho Leader này (cách nhau dấu phẩy)
ALTER TABLE users ADD COLUMN IF NOT EXISTS lang VARCHAR(5);

ALTER TABLE community_posts ADD COLUMN IF NOT EXISTS reminded_at TIMESTAMPTZ;
ALTER TABLE community_posts ADD COLUMN IF NOT EXISTS escalated_at TIMESTAMPTZ;
ALTER TABLE content_reports ADD COLUMN IF NOT EXISTS reminded_at TIMESTAMPTZ;
ALTER TABLE content_reports ADD COLUMN IF NOT EXISTS escalated_at TIMESTAMPTZ;

ALTER TABLE events ADD COLUMN IF NOT EXISTS start_time VARCHAR(5);
ALTER TABLE events ADD COLUMN IF NOT EXISTS end_time VARCHAR(5);
ALTER TABLE events ADD COLUMN IF NOT EXISTS form_fields JSONB;        -- [{key,label,type,options,required}]
ALTER TABLE events ADD COLUMN IF NOT EXISTS certificate_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE event_registrations ADD COLUMN IF NOT EXISTS answers JSONB;

CREATE TABLE IF NOT EXISTS certificates (
    id              BIGSERIAL PRIMARY KEY,
    code            VARCHAR(20) NOT NULL UNIQUE,
    user_id         BIGINT REFERENCES users(id) ON DELETE CASCADE,
    full_name       VARCHAR(120) NOT NULL,
    title           VARCHAR(200) NOT NULL,
    detail          VARCHAR(400),
    event_id        BIGINT REFERENCES events(id) ON DELETE SET NULL,
    session_id      BIGINT REFERENCES attendance_sessions(id) ON DELETE SET NULL,
    issued_by       BIGINT REFERENCES users(id) ON DELETE SET NULL,
    issued_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    revoked         BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_certificates_event_user ON certificates(event_id, user_id) WHERE event_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_certificates_user ON certificates(user_id);

CREATE TABLE IF NOT EXISTS i18n_cache (
    lang            VARCHAR(5) NOT NULL,
    src_hash        VARCHAR(64) NOT NULL,
    src             TEXT NOT NULL,
    dst             TEXT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (lang, src_hash)
);

-- v8: ảnh riêng cho người tham gia dự án không có hồ sơ trong cộng đồng (khách mời, giảng viên…)
ALTER TABLE project_members ADD COLUMN IF NOT EXISTS avatar_url TEXT;

-- =====================================================================
--  NÂNG CẤP v9: trang chi tiết, ứng tuyển, hỏi đáp, mentor, thử thách, khóa học,
--  bảng việc dự án, kiểm duyệt nâng cao, xác thực 2 lớp, lưu ảnh ngoài
-- =====================================================================
ALTER TABLE projects ADD COLUMN IF NOT EXISTS slug VARCHAR(160);
CREATE UNIQUE INDEX IF NOT EXISTS idx_projects_slug ON projects(slug) WHERE slug IS NOT NULL;
ALTER TABLE projects ADD COLUMN IF NOT EXISTS content TEXT;               -- mô tả dài
ALTER TABLE projects ADD COLUMN IF NOT EXISTS links JSONB;                -- [{label,url}]
ALTER TABLE projects ADD COLUMN IF NOT EXISTS status VARCHAR(12) NOT NULL DEFAULT 'DOING';  -- PLANNING|DOING|DONE
ALTER TABLE projects ADD COLUMN IF NOT EXISTS recruiting BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE IF NOT EXISTS project_tasks (
    id              BIGSERIAL PRIMARY KEY,
    project_id      BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    title           VARCHAR(200) NOT NULL,
    status          VARCHAR(10) NOT NULL DEFAULT 'TODO' CHECK (status IN ('TODO','DOING','DONE')),
    assignee_name   VARCHAR(120),
    due_date        DATE,
    is_milestone    BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order      INT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_project_tasks_project ON project_tasks(project_id, status);

CREATE TABLE IF NOT EXISTS project_join_requests (
    id              BIGSERIAL PRIMARY KEY,
    project_id      BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    user_id         BIGINT REFERENCES users(id) ON DELETE CASCADE,
    full_name       VARCHAR(120) NOT NULL,
    email           VARCHAR(160),
    message         VARCHAR(1000),
    status          VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','ACCEPTED','DECLINED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_join_req_user ON project_join_requests(project_id, user_id) WHERE user_id IS NOT NULL AND status = 'PENDING';

CREATE TABLE IF NOT EXISTS applications (
    id              BIGSERIAL PRIMARY KEY,
    full_name       VARCHAR(120) NOT NULL,
    email           VARCHAR(160) NOT NULL,
    phone           VARCHAR(20),
    school          VARCHAR(160),
    major           VARCHAR(160),
    year_label      VARCHAR(40),
    skills          VARCHAR(500),
    interests       VARCHAR(500),
    motivation      TEXT,
    portfolio       VARCHAR(500),
    ai_score        INT,
    ai_note         VARCHAR(1000),
    ai_group        VARCHAR(120),
    status          VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    review_note     VARCHAR(500),
    user_id         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    reviewed_by     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_applications_status ON applications(status, created_at);

ALTER TABLE community_posts ADD COLUMN IF NOT EXISTS tags VARCHAR(200);
CREATE TABLE IF NOT EXISTS comment_votes (
    comment_id      BIGINT NOT NULL REFERENCES community_comments(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    value           SMALLINT NOT NULL CHECK (value IN (-1, 1)),
    PRIMARY KEY (comment_id, user_id)
);

CREATE TABLE IF NOT EXISTS mentors (
    user_id         BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    skills          VARCHAR(300) NOT NULL,
    bio             VARCHAR(1000),
    availability    VARCHAR(300),
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS mentor_bookings (
    id              BIGSERIAL PRIMARY KEY,
    mentor_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    mentee_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    start_at        TIMESTAMPTZ NOT NULL,
    minutes         INT NOT NULL DEFAULT 30,
    topic           VARCHAR(500) NOT NULL,
    meet_link       VARCHAR(300),
    status          VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','ACCEPTED','DECLINED','DONE','CANCELLED')),
    reply           VARCHAR(500),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_mentor_bookings ON mentor_bookings(mentor_id, start_at);

CREATE TABLE IF NOT EXISTS challenges (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    body            TEXT NOT NULL,
    deadline        TIMESTAMPTZ NOT NULL,
    max_score       INT NOT NULL DEFAULT 100,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS challenge_submissions (
    id              BIGSERIAL PRIMARY KEY,
    challenge_id    BIGINT NOT NULL REFERENCES challenges(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    url             VARCHAR(500),
    note            TEXT,
    score           INT,
    feedback        VARCHAR(1000),
    graded_by       BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (challenge_id, user_id)
);

CREATE TABLE IF NOT EXISTS courses (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    description     TEXT,
    image_url       TEXT,
    is_published    BOOLEAN NOT NULL DEFAULT FALSE,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS course_lessons (
    id              BIGSERIAL PRIMARY KEY,
    course_id       BIGINT NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    title           VARCHAR(200) NOT NULL,
    content         TEXT,
    video_url       VARCHAR(500),
    quiz            JSONB,                      -- {question, options[], answer}
    sort_order      INT NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS course_progress (
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    lesson_id       BIGINT NOT NULL REFERENCES course_lessons(id) ON DELETE CASCADE,
    done_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, lesson_id)
);
ALTER TABLE certificates ADD COLUMN IF NOT EXISTS course_id BIGINT REFERENCES courses(id) ON DELETE SET NULL;
CREATE UNIQUE INDEX IF NOT EXISTS idx_certificates_course_user ON certificates(course_id, user_id) WHERE course_id IS NOT NULL;

ALTER TABLE users ADD COLUMN IF NOT EXISTS muted_until TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN IF NOT EXISTS mute_reason VARCHAR(300);
CREATE TABLE IF NOT EXISTS moderation_actions (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    action          VARCHAR(30) NOT NULL,
    reason          VARCHAR(500),
    by_user         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_moderation_user ON moderation_actions(user_id, created_at DESC);

ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_secret TEXT;            -- mã hóa bằng APP_SECRET
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_backup TEXT;            -- mã dự phòng (đã băm), cách nhau dấu phẩy
CREATE TABLE IF NOT EXISTS login_tickets (
    ticket_hash     VARCHAR(64) PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    attempts        INT NOT NULL DEFAULT 0,
    expires_at      TIMESTAMPTZ NOT NULL
);

-- Ảnh lưu ngoài (Cloudinary): data rỗng, đường dẫn trong external_url
ALTER TABLE media ADD COLUMN IF NOT EXISTS external_url TEXT;
ALTER TABLE media ALTER COLUMN data DROP NOT NULL;
ALTER TABLE document_files ADD COLUMN IF NOT EXISTS external_url TEXT;
ALTER TABLE document_files ALTER COLUMN data DROP NOT NULL;

-- v10: ảnh đại diện đã được tự căn (cắt vuông theo khuôn mặt)
ALTER TABLE media ADD COLUMN IF NOT EXISTS auto_cropped BOOLEAN NOT NULL DEFAULT FALSE;

-- =====================================================================
--  NÂNG CẤP v10: ổn định, theo dõi, CV, vé QR, ý tưởng, duyệt nhiều bước,
--  ngân sách, tài sản, biên bản họp, trang cá nhân, nhóm học, việc làm,
--  khảo sát sau sự kiện, phòng họp Jitsi, Telegram
-- =====================================================================
CREATE TABLE IF NOT EXISTS client_errors (
    id              BIGSERIAL PRIMARY KEY,
    sig             VARCHAR(64) NOT NULL UNIQUE,
    message         VARCHAR(500) NOT NULL,
    source          VARCHAR(300),
    page            VARCHAR(300),
    stack           VARCHAR(2000),
    user_agent      VARCHAR(300),
    user_id         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    hits            INT NOT NULL DEFAULT 1,
    first_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS follows (
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    target_type     VARCHAR(10) NOT NULL CHECK (target_type IN ('USER','PROJECT')),
    target_id       BIGINT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, target_type, target_id)
);
CREATE INDEX IF NOT EXISTS idx_follows_target ON follows(target_type, target_id);

ALTER TABLE users ADD COLUMN IF NOT EXISTS cv JSONB;
ALTER TABLE users ADD COLUMN IF NOT EXISTS cv_public BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS cover_url TEXT;
ALTER TABLE users ADD COLUMN IF NOT EXISTS bio_long TEXT;
ALTER TABLE users ADD COLUMN IF NOT EXISTS skills_json JSONB;
ALTER TABLE users ADD COLUMN IF NOT EXISTS socials JSONB;
ALTER TABLE users ADD COLUMN IF NOT EXISTS pinned_post_id BIGINT;
ALTER TABLE users ADD COLUMN IF NOT EXISTS telegram_chat_id VARCHAR(40);
ALTER TABLE users ADD COLUMN IF NOT EXISTS telegram_code VARCHAR(12);
ALTER TABLE users ADD COLUMN IF NOT EXISTS telegram_code_at TIMESTAMPTZ;

ALTER TABLE event_registrations ADD COLUMN IF NOT EXISTS ticket_code VARCHAR(16);
ALTER TABLE event_registrations ADD COLUMN IF NOT EXISTS checked_in_at TIMESTAMPTZ;
ALTER TABLE event_registrations ADD COLUMN IF NOT EXISTS checked_in_by BIGINT REFERENCES users(id) ON DELETE SET NULL;
CREATE UNIQUE INDEX IF NOT EXISTS idx_event_registrations_ticket ON event_registrations(ticket_code) WHERE ticket_code IS NOT NULL;
ALTER TABLE events ADD COLUMN IF NOT EXISTS is_online BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE events ADD COLUMN IF NOT EXISTS meet_link TEXT;
ALTER TABLE events ADD COLUMN IF NOT EXISTS survey_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE events ADD COLUMN IF NOT EXISTS survey_questions JSONB;
ALTER TABLE events ADD COLUMN IF NOT EXISTS survey_sent_at TIMESTAMPTZ;

CREATE TABLE IF NOT EXISTS ideas (
    id              BIGSERIAL PRIMARY KEY,
    author_id       BIGINT REFERENCES users(id) ON DELETE SET NULL,
    title           VARCHAR(160) NOT NULL,
    body            TEXT NOT NULL,
    kind            VARCHAR(10) NOT NULL DEFAULT 'PROJECT' CHECK (kind IN ('PROJECT','EVENT','WEB','OTHER')),
    status          VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','PLANNED','DONE','REJECTED','CONVERTED')),
    admin_note      VARCHAR(1000),
    project_id      BIGINT REFERENCES projects(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS idea_votes (
    idea_id         BIGINT NOT NULL REFERENCES ideas(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (idea_id, user_id)
);

CREATE TABLE IF NOT EXISTS approval_history (
    id              BIGSERIAL PRIMARY KEY,
    target_type     VARCHAR(20) NOT NULL,
    target_id       BIGINT NOT NULL,
    step            VARCHAR(10) NOT NULL,          -- LEADER | ADMIN | AUTHOR
    action          VARCHAR(20) NOT NULL,          -- SUBMIT | LEADER_OK | APPROVED | REVISION | REJECTED
    note            VARCHAR(1000),
    by_user         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_approval_history_target ON approval_history(target_type, target_id);
ALTER TABLE articles ADD COLUMN IF NOT EXISTS leader_ok_by BIGINT REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE articles ADD COLUMN IF NOT EXISTS leader_ok_at TIMESTAMPTZ;
ALTER TABLE profile_requests ADD COLUMN IF NOT EXISTS leader_ok_by BIGINT REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE profile_requests ADD COLUMN IF NOT EXISTS leader_ok_at TIMESTAMPTZ;

CREATE TABLE IF NOT EXISTS budget_entries (
    id              BIGSERIAL PRIMARY KEY,
    kind            VARCHAR(8) NOT NULL CHECK (kind IN ('INCOME','EXPENSE')),
    amount          BIGINT NOT NULL CHECK (amount > 0),
    category        VARCHAR(60) NOT NULL DEFAULT 'Khác',
    note            VARCHAR(500),
    occurred_on     DATE NOT NULL DEFAULT CURRENT_DATE,
    event_id        BIGINT REFERENCES events(id) ON DELETE SET NULL,
    project_id      BIGINT REFERENCES projects(id) ON DELETE SET NULL,
    group_id        BIGINT REFERENCES crew_groups(id) ON DELETE SET NULL,
    receipt_url     TEXT,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_budget_entries_date ON budget_entries(occurred_on);

CREATE TABLE IF NOT EXISTS assets (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(160) NOT NULL,
    code            VARCHAR(40),
    category        VARCHAR(60) NOT NULL DEFAULT 'Khác',
    status          VARCHAR(12) NOT NULL DEFAULT 'AVAILABLE' CHECK (status IN ('AVAILABLE','BORROWED','BROKEN','LOST')),
    note            VARCHAR(500),
    image_url       TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS asset_loans (
    id              BIGSERIAL PRIMARY KEY,
    asset_id        BIGINT NOT NULL REFERENCES assets(id) ON DELETE CASCADE,
    user_id         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    purpose         VARCHAR(300) NOT NULL,
    from_date       DATE NOT NULL,
    due_date        DATE NOT NULL,
    status          VARCHAR(10) NOT NULL DEFAULT 'REQUESTED' CHECK (status IN ('REQUESTED','APPROVED','REJECTED','RETURNED','CANCELLED')),
    note            VARCHAR(300),
    handled_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    returned_at     TIMESTAMPTZ,
    reminded_at     DATE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_asset_loans_asset ON asset_loans(asset_id);

CREATE TABLE IF NOT EXISTS meeting_notes (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    meeting_date    DATE NOT NULL DEFAULT CURRENT_DATE,
    raw_notes       TEXT,
    summary         TEXT,
    decisions       TEXT,
    action_items    JSONB NOT NULL DEFAULT '[]'::jsonb,
    meet_link       TEXT,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS study_groups (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(120) NOT NULL,
    topic           VARCHAR(120),
    description     VARCHAR(1000),
    owner_id        BIGINT REFERENCES users(id) ON DELETE SET NULL,
    is_open         BOOLEAN NOT NULL DEFAULT TRUE,
    max_members     INT NOT NULL DEFAULT 20,
    channel_id      BIGINT REFERENCES chat_channels(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS study_group_members (
    group_id        BIGINT NOT NULL REFERENCES study_groups(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role            VARCHAR(10) NOT NULL DEFAULT 'MEMBER',
    joined_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (group_id, user_id)
);
CREATE TABLE IF NOT EXISTS study_sessions (
    id              BIGSERIAL PRIMARY KEY,
    group_id        BIGINT NOT NULL REFERENCES study_groups(id) ON DELETE CASCADE,
    title           VARCHAR(200) NOT NULL,
    start_at        TIMESTAMPTZ NOT NULL,
    minutes         INT NOT NULL DEFAULT 60,
    meet_link       TEXT,
    note            VARCHAR(500),
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    reminded        BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS jobs (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    company         VARCHAR(160) NOT NULL,
    kind            VARCHAR(10) NOT NULL DEFAULT 'INTERN' CHECK (kind IN ('JOB','INTERN','PARTTIME','FREELANCE')),
    location        VARCHAR(160),
    salary          VARCHAR(100),
    description     TEXT NOT NULL,
    requirements    TEXT,
    skills          VARCHAR(300),
    apply_url       TEXT,
    deadline        DATE,
    status          VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','OPEN','CLOSED','REJECTED')),
    review_note     VARCHAR(500),
    posted_by       BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS job_applications (
    id              BIGSERIAL PRIMARY KEY,
    job_id          BIGINT NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    message         VARCHAR(2000),
    cv_snapshot     JSONB,
    status          VARCHAR(10) NOT NULL DEFAULT 'SENT' CHECK (status IN ('SENT','VIEWED','INTERVIEW','ACCEPTED','DECLINED','WITHDRAWN')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (job_id, user_id)
);

CREATE TABLE IF NOT EXISTS survey_responses (
    id              BIGSERIAL PRIMARY KEY,
    event_id        BIGINT NOT NULL REFERENCES events(id) ON DELETE CASCADE,
    user_id         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    rating          INT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    answers         JSONB NOT NULL DEFAULT '{}'::jsonb,
    comment         VARCHAR(2000),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (event_id, user_id)
);

-- v10.1: chỉ mục cho các truy vấn hay chạy (tải nhanh hơn khi dữ liệu nhiều)
CREATE INDEX IF NOT EXISTS idx_notifications_unread ON notifications(user_id) WHERE read_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_study_sessions_group ON study_sessions(group_id, start_at);
CREATE INDEX IF NOT EXISTS idx_study_group_members_user ON study_group_members(user_id);
CREATE INDEX IF NOT EXISTS idx_idea_votes_user ON idea_votes(user_id);
CREATE INDEX IF NOT EXISTS idx_jobs_status ON jobs(status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_job_applications_user ON job_applications(user_id);
CREATE INDEX IF NOT EXISTS idx_event_registrations_user ON event_registrations(user_id);
CREATE INDEX IF NOT EXISTS idx_asset_loans_user ON asset_loans(user_id);
CREATE INDEX IF NOT EXISTS idx_follows_user ON follows(user_id);

-- =====================================================================
--  NÂNG CẤP v11: tìm kiếm không dấu, mục tiêu tháng, điểm và đổi quà
-- =====================================================================
-- Bỏ dấu tiếng Việt + chữ thường: "Lập trình" và "lap trinh" tìm ra nhau
CREATE OR REPLACE FUNCTION mmc_norm(t text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
  SELECT lower(translate(coalesce(t, ''),
    'áàảãạăắằẳẵặâấầẩẫậđéèẻẽẹêếềểễệíìỉĩịóòỏõọôốồổỗộơớờởỡợúùủũụưứừửữựýỳỷỹỵÁÀẢÃẠĂẮẰẲẴẶÂẤẦẨẪẬĐÉÈẺẼẸÊẾỀỂỄỆÍÌỈĨỊÓÒỎÕỌÔỐỒỔỖỘƠỚỜỞỠỢÚÙỦŨỤƯỨỪỬỮỰÝỲỶỸỴ',
    'aaaaaaaaaaaaaaaaadeeeeeeeeeeeiiiiiooooooooooooooooouuuuuuuuuuuyyyyyAAAAAAAAAAAAAAAAADEEEEEEEEEEEIIIIIOOOOOOOOOOOOOOOOOUUUUUUUUUUUYYYYY'))
$$;

ALTER TABLE users ADD COLUMN IF NOT EXISTS goals JSONB;

CREATE TABLE IF NOT EXISTS point_adjustments (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    points          INT NOT NULL,
    reason          VARCHAR(300) NOT NULL,
    by_user         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_point_adjustments_user ON point_adjustments(user_id);

CREATE TABLE IF NOT EXISTS rewards (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(160) NOT NULL,
    description     VARCHAR(1000),
    cost            INT NOT NULL CHECK (cost > 0),
    stock           INT,
    image_url       TEXT,
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order      INT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS reward_redemptions (
    id              BIGSERIAL PRIMARY KEY,
    reward_id       BIGINT REFERENCES rewards(id) ON DELETE SET NULL,
    reward_name     VARCHAR(160) NOT NULL,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    cost            INT NOT NULL,
    status          VARCHAR(10) NOT NULL DEFAULT 'REQUESTED' CHECK (status IN ('REQUESTED','APPROVED','DELIVERED','REJECTED','CANCELLED')),
    note            VARCHAR(500),
    handled_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_reward_redemptions_user ON reward_redemptions(user_id);

-- =====================================================================
--  NÂNG CẤP v12: danh mục trường, xác thực email, Google nâng cấp
-- =====================================================================

-- Khóa so khớp tên trường: bỏ dấu, bỏ ký tự đặc biệt, viết tắt quen dùng → dạng đầy đủ.
-- "ĐH Bách khoa - HN", "đại học bách khoa hà nội", "Trường Đại Học Bách Khoa Hà Nội" → cùng một khóa.
CREATE OR REPLACE FUNCTION mmc_school_key(t text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
  SELECT btrim(regexp_replace(
    regexp_replace(regexp_replace(regexp_replace(regexp_replace(regexp_replace(regexp_replace(regexp_replace(regexp_replace(regexp_replace(
      ' ' || regexp_replace(mmc_norm(t), '[^a-z0-9]+', ' ', 'g') || ' ',
      ' truong ', ' ', 'g'),
      ' (dh|dai hoc) ?qg ', ' dai hoc quoc gia ', 'g'),
      ' dhqg ', ' dai hoc quoc gia ', 'g'),
      ' dh ', ' dai hoc ', 'g'),
      ' cd ', ' cao dang ', 'g'),
      ' hv ', ' hoc vien ', 'g'),
      ' (tp )?(hcm|tphcm|tp hcm|ho chi minh|thanh pho ho chi minh|sai gon) ', ' tphcm ', 'g'),
      ' (tp )?(ha noi|hn) ', ' ha noi ', 'g'),
      ' (va|and|&) ', ' ', 'g'),
    '\s+', ' ', 'g'))
$$;

CREATE TABLE IF NOT EXISTS schools (
    id              BIGSERIAL PRIMARY KEY,
    code            VARCHAR(16),                         -- mã tuyển sinh (BKA, KHA…)
    name            VARCHAR(160) NOT NULL,
    short_names     VARCHAR(200),                        -- viết tắt, cách nhau dấu cách: "HUST BKHN"
    province        VARCHAR(60),
    kind            VARCHAR(8)   NOT NULL DEFAULT 'DH',  -- DH | CD | HV | KHAC
    status          VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'PENDING', 'HIDDEN')),
    name_key        TEXT         NOT NULL DEFAULT '',
    alias_keys      TEXT[]       NOT NULL DEFAULT '{}',   -- viết tắt KHÔNG trùng với trường khác
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_schools_name_key ON schools(name_key);
CREATE INDEX IF NOT EXISTS idx_schools_alias ON schools USING GIN (alias_keys);
CREATE INDEX IF NOT EXISTS idx_schools_status ON schools(status);

CREATE OR REPLACE FUNCTION mmc_school_keys() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  NEW.name := btrim(regexp_replace(NEW.name, '\s+', ' ', 'g'));
  NEW.name_key := mmc_school_key(NEW.name);
  RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_schools_keys ON schools;
CREATE TRIGGER trg_schools_keys BEFORE INSERT OR UPDATE OF name ON schools FOR EACH ROW EXECUTE FUNCTION mmc_school_keys();

-- Đưa tên trường người dùng nhập về đúng tên trong danh mục; tên lạ thì ghi thêm vào danh mục ở trạng thái CHỜ DUYỆT
-- (lần sau ai gõ khác dấu/viết tắt kiểu khác vẫn khớp về cùng một tên, Admin gộp hoặc duyệt sau).
CREATE OR REPLACE FUNCTION mmc_school_find(t text) RETURNS text LANGUAGE plpgsql STABLE AS $$
DECLARE k text; hit text; up text;
BEGIN
  IF t IS NULL OR btrim(t) = '' THEN RETURN NULL; END IF;
  k := mmc_school_key(t);
  IF k = '' THEN RETURN NULL; END IF;
  SELECT name INTO hit FROM schools WHERE name_key = k AND status <> 'HIDDEN' LIMIT 1;
  IF hit IS NOT NULL THEN RETURN hit; END IF;
  up := upper(replace(k, ' ', ''));
  SELECT name INTO hit FROM schools WHERE status = 'ACTIVE' AND (alias_keys @> ARRAY[lower(up)] OR upper(code) = up)
     ORDER BY (upper(code) = up) DESC LIMIT 1;
  RETURN hit;
END $$;

-- Đưa tên trường người dùng nhập về đúng tên trong danh mục; tên lạ thì ghi thêm vào danh mục ở trạng thái CHỜ DUYỆT
-- (lần sau ai gõ khác dấu/viết tắt kiểu khác vẫn khớp về cùng một tên; Admin duyệt hoặc gộp sau).
CREATE OR REPLACE FUNCTION mmc_school_canon(t text) RETURNS text LANGUAGE plpgsql AS $$
DECLARE k text; raw text; hit text;
BEGIN
  IF t IS NULL OR btrim(t) = '' THEN RETURN NULL; END IF;
  raw := left(btrim(regexp_replace(t, '\s+', ' ', 'g')), 160);
  hit := mmc_school_find(raw);
  IF hit IS NOT NULL THEN RETURN hit; END IF;
  k := mmc_school_key(raw);
  IF k = '' OR length(k) < 3 THEN RETURN raw; END IF;
  INSERT INTO schools(name, status, kind) VALUES (raw, 'PENDING',
     CASE WHEN k LIKE '%cao dang%' THEN 'CD' WHEN k LIKE '%hoc vien%' THEN 'HV' WHEN k LIKE '%dai hoc%' THEN 'DH' ELSE 'KHAC' END)
     ON CONFLICT (name_key) DO NOTHING;
  SELECT name INTO hit FROM schools WHERE name_key = k LIMIT 1;
  RETURN coalesce(hit, raw);
END $$;

CREATE OR REPLACE FUNCTION mmc_school_fix() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF TG_TABLE_NAME = 'leader_nominations' THEN NEW.nominee_school := mmc_school_canon(NEW.nominee_school);
  ELSE NEW.school := mmc_school_canon(NEW.school); END IF;
  RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_school_users ON users;
CREATE TRIGGER trg_school_users BEFORE INSERT OR UPDATE OF school ON users FOR EACH ROW EXECUTE FUNCTION mmc_school_fix();
DROP TRIGGER IF EXISTS trg_school_members ON members;
CREATE TRIGGER trg_school_members BEFORE INSERT OR UPDATE OF school ON members FOR EACH ROW EXECUTE FUNCTION mmc_school_fix();
DROP TRIGGER IF EXISTS trg_school_candidates ON candidates;
CREATE TRIGGER trg_school_candidates BEFORE INSERT OR UPDATE OF school ON candidates FOR EACH ROW EXECUTE FUNCTION mmc_school_fix();
DROP TRIGGER IF EXISTS trg_school_regs ON event_registrations;
CREATE TRIGGER trg_school_regs BEFORE INSERT OR UPDATE OF school ON event_registrations FOR EACH ROW EXECUTE FUNCTION mmc_school_fix();
DROP TRIGGER IF EXISTS trg_school_apps ON applications;
CREATE TRIGGER trg_school_apps BEFORE INSERT OR UPDATE OF school ON applications FOR EACH ROW EXECUTE FUNCTION mmc_school_fix();
DROP TRIGGER IF EXISTS trg_school_nom ON leader_nominations;
CREATE TRIGGER trg_school_nom BEFORE INSERT OR UPDATE OF nominee_school ON leader_nominations FOR EACH ROW EXECUTE FUNCTION mmc_school_fix();

-- Xác thực email
ALTER TABLE users ADD COLUMN IF NOT EXISTS email_verified_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN IF NOT EXISTS password_random BOOLEAN NOT NULL DEFAULT FALSE;   -- tài khoản tạo bằng Google, chưa tự đặt mật khẩu
CREATE TABLE IF NOT EXISTS email_verifications (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    email           VARCHAR(160) NOT NULL,
    code_hash       VARCHAR(64) NOT NULL,
    token_hash      VARCHAR(64) NOT NULL,
    attempts        INT NOT NULL DEFAULT 0,
    expires_at      TIMESTAMPTZ NOT NULL,
    used_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_email_verif_user ON email_verifications(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_email_verif_token ON email_verifications(token_hash);

-- Email Admin gửi cho thành viên (lưu lịch sử)
CREATE TABLE IF NOT EXISTS email_campaigns (
    id              BIGSERIAL PRIMARY KEY,
    subject         VARCHAR(200) NOT NULL,
    body            TEXT NOT NULL,
    audience        VARCHAR(200) NOT NULL,
    recipients      INT NOT NULL DEFAULT 0,
    sent            INT NOT NULL DEFAULT 0,
    failed          INT NOT NULL DEFAULT 0,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finished_at     TIMESTAMPTZ
);

-- v12.1: thành viên tự đăng dự án (chờ Admin/Leader duyệt)
ALTER TABLE projects ADD COLUMN IF NOT EXISTS submitted_by BIGINT REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE projects ADD COLUMN IF NOT EXISTS review_status VARCHAR(12) NOT NULL DEFAULT 'APPROVED';  -- PENDING | APPROVED | REJECTED
ALTER TABLE projects ADD COLUMN IF NOT EXISTS review_note VARCHAR(500);
ALTER TABLE projects ADD COLUMN IF NOT EXISTS draft JSONB;              -- bản sửa của chủ dự án đang chờ duyệt (dự án đã đăng)
ALTER TABLE projects ADD COLUMN IF NOT EXISTS submitted_at TIMESTAMPTZ;
CREATE INDEX IF NOT EXISTS idx_projects_review ON projects(review_status) WHERE review_status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_projects_leader ON projects(leader_user_id);

-- v12.2: Leader tự có hồ sơ trên trang Giới thiệu (tạo khi được phân quyền Leader, ẩn khi bị hạ quyền)
CREATE OR REPLACE FUNCTION mmc_leader_profile(uid bigint) RETURNS void LANGUAGE plpgsql AS $$
DECLARE u record; s text; base text; n int := 1;
BEGIN
  SELECT id, full_name, email, school, major, avatar_url, title INTO u FROM users WHERE id = uid;
  IF u.id IS NULL THEN RETURN; END IF;
  IF EXISTS (SELECT 1 FROM members WHERE user_id = uid) THEN
    UPDATE members SET is_key_member = TRUE, updated_at = NOW() WHERE user_id = uid;
    RETURN;
  END IF;
  base := trim(both '-' from regexp_replace(mmc_norm(u.full_name), '[^a-z0-9]+', '-', 'g'));
  IF base = '' THEN base := 'leader'; END IF;
  s := left(base, 70);
  WHILE EXISTS (SELECT 1 FROM members WHERE slug = s) LOOP n := n + 1; s := left(base, 70) || '-' || n; END LOOP;
  -- Không chép email tài khoản ra trang công khai: Leader tự thêm email liên hệ nếu muốn
  INSERT INTO members(user_id, slug, full_name, position, school, major, avatar_url, is_key_member, sort_order)
  VALUES (uid, s, u.full_name, COALESCE(NULLIF(u.title, ''), 'Leader'), u.school, u.major, u.avatar_url, TRUE, 50);
END $$;

CREATE OR REPLACE FUNCTION mmc_leader_profile_trg() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF NEW.role = 'LEADER' AND NEW.status = 'ACTIVE' AND (TG_OP = 'INSERT' OR OLD.role IS DISTINCT FROM 'LEADER') THEN
    PERFORM mmc_leader_profile(NEW.id);
  ELSIF TG_OP = 'UPDATE' AND OLD.role = 'LEADER' AND NEW.role = 'MEMBER' THEN
    UPDATE members SET is_key_member = FALSE, updated_at = NOW() WHERE user_id = NEW.id;
  END IF;
  RETURN NULL;
END $$;
DROP TRIGGER IF EXISTS trg_leader_profile ON users;
CREATE TRIGGER trg_leader_profile AFTER INSERT OR UPDATE OF role ON users FOR EACH ROW EXECUTE FUNCTION mmc_leader_profile_trg();

-- v12.3: trợ lý AI nâng cấp — câu hỏi thường gặp do Admin soạn, phản hồi 👍/👎 của người dùng
CREATE TABLE IF NOT EXISTS assistant_faq (
    id              BIGSERIAL PRIMARY KEY,
    question        VARCHAR(300) NOT NULL,
    answer          TEXT NOT NULL,
    keywords        VARCHAR(300),
    link            VARCHAR(300),
    enabled         BOOLEAN NOT NULL DEFAULT TRUE,
    hits            INT NOT NULL DEFAULT 0,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS assistant_feedback (
    id              BIGSERIAL PRIMARY KEY,
    question        VARCHAR(1000) NOT NULL,
    answer          TEXT,
    helpful         BOOLEAN NOT NULL,
    note            VARCHAR(500),
    engine          VARCHAR(20),
    user_id         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    handled         BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_assistant_feedback_open ON assistant_feedback(helpful, handled, created_at DESC);

-- =====================================================================
--  v13: nhật ký đăng nhập, bản tin tuần, email nhắc sự kiện
-- =====================================================================
CREATE TABLE IF NOT EXISTS login_events (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    success         BOOLEAN NOT NULL,
    reason          VARCHAR(40),                  -- OK | WRONG_PASSWORD | LOCKED | WRONG_2FA
    ip              VARCHAR(64),
    device          VARCHAR(80),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_login_events_user ON login_events(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS newsletters (
    week_key        VARCHAR(10) PRIMARY KEY,      -- vd 2027-W02: mỗi tuần gửi tối đa một lần
    campaign_id     BIGINT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE event_registrations ADD COLUMN IF NOT EXISTS reminder_emailed_at TIMESTAMPTZ;

-- =====================================================================
--  v14: passkey, xóa tài khoản, lộ trình học, ghép bạn học, portfolio,
--       có gì mới, lịch sử trạng thái hệ thống
-- =====================================================================
CREATE TABLE IF NOT EXISTS passkeys (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    credential_id   VARCHAR(512) NOT NULL UNIQUE,   -- base64url
    public_key      TEXT NOT NULL,                  -- X.509 SubjectPublicKeyInfo, base64
    alg             INT NOT NULL,                   -- -7 ES256, -257 RS256
    sign_count      BIGINT NOT NULL DEFAULT 0,
    name            VARCHAR(80),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_used_at    TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_passkeys_user ON passkeys(user_id);
CREATE TABLE IF NOT EXISTS webauthn_challenges (
    challenge       VARCHAR(100) PRIMARY KEY,
    user_id         BIGINT REFERENCES users(id) ON DELETE CASCADE,
    kind            VARCHAR(10) NOT NULL,           -- REG | AUTH
    expires_at      TIMESTAMPTZ NOT NULL
);

ALTER TABLE users ADD COLUMN IF NOT EXISTS delete_requested_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN IF NOT EXISTS portfolio_public BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS free_time VARCHAR(200);
ALTER TABLE users ADD COLUMN IF NOT EXISTS changelog_seen_id BIGINT NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS learning_paths (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    description     TEXT,
    level           VARCHAR(20) NOT NULL DEFAULT 'BASIC',   -- BASIC | MID | ADVANCED
    is_published    BOOLEAN NOT NULL DEFAULT FALSE,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS learning_path_steps (
    id              BIGSERIAL PRIMARY KEY,
    path_id         BIGINT NOT NULL REFERENCES learning_paths(id) ON DELETE CASCADE,
    sort_order      INT NOT NULL DEFAULT 0,
    kind            VARCHAR(12) NOT NULL DEFAULT 'LINK',    -- COURSE | CHALLENGE | PROJECT | DOC | LINK
    ref_id          BIGINT,
    title           VARCHAR(200) NOT NULL,
    url             VARCHAR(500),
    note            VARCHAR(500)
);
CREATE INDEX IF NOT EXISTS idx_lp_steps_path ON learning_path_steps(path_id, sort_order);
CREATE TABLE IF NOT EXISTS learning_path_progress (
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    step_id         BIGINT NOT NULL REFERENCES learning_path_steps(id) ON DELETE CASCADE,
    done_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, step_id)
);

CREATE TABLE IF NOT EXISTS buddy_suggestions (
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    week_key        VARCHAR(10) NOT NULL,
    buddy_id        BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    score           INT NOT NULL,
    reasons         JSONB,
    dismissed       BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (user_id, week_key, buddy_id)
);

CREATE TABLE IF NOT EXISTS changelog (
    id              BIGSERIAL PRIMARY KEY,
    version         VARCHAR(30),
    title           VARCHAR(200) NOT NULL,
    body            TEXT NOT NULL,
    audience        VARCHAR(10) NOT NULL DEFAULT 'ALL',     -- ALL | STAFF
    is_published    BOOLEAN NOT NULL DEFAULT TRUE,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS status_checks (
    id              BIGSERIAL PRIMARY KEY,
    checked_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    db_ok           BOOLEAN NOT NULL,
    db_ms           INT,
    mail_ok         BOOLEAN,
    ai_ok           BOOLEAN,
    note            VARCHAR(300)
);
CREATE INDEX IF NOT EXISTS idx_status_checks_time ON status_checks(checked_at DESC);
CREATE TABLE IF NOT EXISTS status_incidents (
    id              BIGSERIAL PRIMARY KEY,
    component       VARCHAR(20) NOT NULL,                   -- API | DB | MAIL | AI
    title           VARCHAR(200) NOT NULL,
    started_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    resolved_at     TIMESTAMPTZ,
    auto            BOOLEAN NOT NULL DEFAULT TRUE
);
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_status_check;
ALTER TABLE users ADD CONSTRAINT users_status_check CHECK (status IN ('ACTIVE','LOCKED','DELETED'));
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_nudged_at TIMESTAMPTZ;

-- v14: lịch sử trò chuyện với bot Telegram (giữ 12 lượt gần nhất mỗi cuộc trò chuyện)
CREATE TABLE IF NOT EXISTS telegram_history (
    id              BIGSERIAL PRIMARY KEY,
    chat_id         VARCHAR(40) NOT NULL,
    role            VARCHAR(10) NOT NULL,
    text            TEXT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_telegram_history_chat ON telegram_history(chat_id, id DESC);

-- =====================================================================
--  v15: AI Planner – kế hoạch học theo tuần của từng thành viên
-- =====================================================================
CREATE TABLE IF NOT EXISTS plans (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    goal            VARCHAR(300) NOT NULL,
    level           VARCHAR(120),
    slots           JSONB,                              -- ["T3_TOI","T5_TOI","CN_SANG"]
    hours_per_week  INT NOT NULL DEFAULT 6,
    deadline        DATE,
    learn_style     VARCHAR(20),                        -- PROJECT | VIDEO | READ
    weeks           INT NOT NULL DEFAULT 8,
    start_date      DATE NOT NULL DEFAULT CURRENT_DATE, -- thứ Hai của tuần 1
    status          VARCHAR(10) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','ACTIVE','DONE','ARCHIVED')),
    share_with_leader BOOLEAN NOT NULL DEFAULT FALSE,
    summary         TEXT,
    engine          VARCHAR(10),
    replan_note     TEXT,
    replanned_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    started_at      TIMESTAMPTZ,
    finished_at     TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_plans_user ON plans(user_id, status);
CREATE TABLE IF NOT EXISTS plan_items (
    id              BIGSERIAL PRIMARY KEY,
    plan_id         BIGINT NOT NULL REFERENCES plans(id) ON DELETE CASCADE,
    week            INT NOT NULL,
    phase           VARCHAR(120),
    sort_order      INT NOT NULL DEFAULT 0,
    kind            VARCHAR(12) NOT NULL,              -- PATH_STEP COURSE CHALLENGE DOC EVENT MENTOR PROJECT BUDDY JOB MILESTONE SELF FIND
    ref_id          BIGINT,
    title           VARCHAR(250) NOT NULL,
    detail          VARCHAR(600),
    hours           NUMERIC(4,1) NOT NULL DEFAULT 1,
    slot            VARCHAR(60),
    due_date        DATE,
    status          VARCHAR(8) NOT NULL DEFAULT 'TODO' CHECK (status IN ('TODO','DONE','SKIPPED')),
    done_at         TIMESTAMPTZ,
    stuck_at        TIMESTAMPTZ,
    booked          BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX IF NOT EXISTS idx_plan_items_plan ON plan_items(plan_id, week, sort_order);
CREATE TABLE IF NOT EXISTS plan_reviews (
    id              BIGSERIAL PRIMARY KEY,
    plan_id         BIGINT NOT NULL REFERENCES plans(id) ON DELETE CASCADE,
    week            INT NOT NULL,
    text            TEXT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (plan_id, week)
);

-- v16: AI Planner tự động hóa – mẫu kế hoạch, học cặp, tự lái, email tuần, mentor xem kế hoạch
CREATE TABLE IF NOT EXISTS plan_templates (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(200) NOT NULL,
    goal            VARCHAR(300) NOT NULL,
    description     VARCHAR(1000),
    level           VARCHAR(120),
    weeks           INT NOT NULL DEFAULT 8,
    hours_per_week  INT NOT NULL DEFAULT 6,
    items           JSONB NOT NULL DEFAULT '[]'::jsonb,
    is_published    BOOLEAN NOT NULL DEFAULT FALSE,
    source          VARCHAR(10) NOT NULL DEFAULT 'ADMIN',   -- ADMIN | AI
    goal_key        VARCHAR(120),
    uses            INT NOT NULL DEFAULT 0,
    created_by      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE plans ADD COLUMN IF NOT EXISTS template_id BIGINT REFERENCES plan_templates(id) ON DELETE SET NULL;
ALTER TABLE plans ADD COLUMN IF NOT EXISTS partner_plan_id BIGINT REFERENCES plans(id) ON DELETE SET NULL;
ALTER TABLE plans ADD COLUMN IF NOT EXISTS autopilot BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE plans ADD COLUMN IF NOT EXISTS share_with_mentor BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE plans ADD COLUMN IF NOT EXISTS weekly_email_week INT;
ALTER TABLE plans ADD COLUMN IF NOT EXISTS partner_nudged_at TIMESTAMPTZ;
ALTER TABLE plans ADD COLUMN IF NOT EXISTS next_suggested BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE plans ADD COLUMN IF NOT EXISTS weekly_email BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE plan_items ADD COLUMN IF NOT EXISTS stuck_nudged_at TIMESTAMPTZ;
ALTER TABLE plan_items ADD COLUMN IF NOT EXISTS auto_booked BOOLEAN NOT NULL DEFAULT FALSE;
CREATE TABLE IF NOT EXISTS plan_invites (
    id              BIGSERIAL PRIMARY KEY,
    from_plan_id    BIGINT NOT NULL REFERENCES plans(id) ON DELETE CASCADE,
    to_user_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status          VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','ACCEPTED','DECLINED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_plan_invites_to ON plan_invites(to_user_id, status);

-- v17: AI Ollama trên máy chủ – tốc độ từng lượt, kiến thức cộng đồng (vector nghĩa)
ALTER TABLE ai_usage ADD COLUMN IF NOT EXISTS first_token_ms INT;
ALTER TABLE ai_usage ADD COLUMN IF NOT EXISTS tokens_per_sec REAL;
ALTER TABLE ai_usage ADD COLUMN IF NOT EXISTS task_group VARCHAR(10);
CREATE TABLE IF NOT EXISTS ai_knowledge (
    key             VARCHAR(300) PRIMARY KEY,          -- KIND|đường dẫn
    kind            VARCHAR(12) NOT NULL,
    label           VARCHAR(40) NOT NULL,
    title           VARCHAR(300) NOT NULL,
    link            VARCHAR(300),
    info            TEXT,
    hash            VARCHAR(64) NOT NULL,
    model           VARCHAR(80) NOT NULL,
    vec             REAL[] NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE plan_items ADD COLUMN IF NOT EXISTS auto_done BOOLEAN NOT NULL DEFAULT FALSE;
CREATE TABLE IF NOT EXISTS plan_quizzes (
    id              BIGSERIAL PRIMARY KEY,
    item_id         BIGINT NOT NULL REFERENCES plan_items(id) ON DELETE CASCADE,
    questions       JSONB NOT NULL,
    score           INT,
    total           INT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    submitted_at    TIMESTAMPTZ
);
