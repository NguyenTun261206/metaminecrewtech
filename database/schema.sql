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
