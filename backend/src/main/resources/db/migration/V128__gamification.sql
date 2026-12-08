-- V128: Gamification (BA §10, §12.2 — chốt 08/12 triển khai cùng bounty).
-- Points are a SEPARATE currency from reputation: perks buy utilities/status
-- only, never tier, approval rights or reputation ranking (BA P1).
-- Ledger is append-only; user_points.balance is a cache of the ledger and
-- never goes negative. Every transfer goes through points_transactions with
-- an idempotency_key so retries/hooks can never double-award.
-- NOTE: the user's DB may already carry the OLD gamification tables from the
-- discarded feature/reputation-gamification branch (V125-V127 there) with a
-- schema missing newer columns — hence CREATE TABLE IF NOT EXISTS +
-- ADD COLUMN IF NOT EXISTS throughout, and balance_after stays nullable so
-- legacy ledger rows do not break.

CREATE TABLE IF NOT EXISTS user_points (
    user_id    BIGINT PRIMARY KEY REFERENCES "user"(id),
    balance    INT NOT NULL DEFAULT 0 CHECK (balance >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
ALTER TABLE user_points ADD COLUMN IF NOT EXISTS balance INT NOT NULL DEFAULT 0;
ALTER TABLE user_points ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE TABLE IF NOT EXISTS points_transactions (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT NOT NULL REFERENCES "user"(id),
    type            VARCHAR(30) NOT NULL,
    amount          INT NOT NULL,               -- signed: + award, - spend/stake
    balance_after   INT,                        -- NULL only for legacy rows
    ref_type        VARCHAR(30),
    ref_id          BIGINT,
    idempotency_key VARCHAR(120) UNIQUE,        -- NULL = no dedupe requested
    note            VARCHAR(300),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
ALTER TABLE points_transactions ADD COLUMN IF NOT EXISTS balance_after INT;
ALTER TABLE points_transactions ADD COLUMN IF NOT EXISTS ref_type VARCHAR(30);
ALTER TABLE points_transactions ADD COLUMN IF NOT EXISTS ref_id BIGINT;
ALTER TABLE points_transactions ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(120);
ALTER TABLE points_transactions ADD COLUMN IF NOT EXISTS note VARCHAR(300);
ALTER TABLE points_transactions ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
-- Unique index as the backstop when the table pre-existed without the
-- UNIQUE constraint on idempotency_key (NULLs stay distinct in Postgres).
CREATE UNIQUE INDEX IF NOT EXISTS uk_points_tx_idempotency
    ON points_transactions (idempotency_key);
CREATE INDEX IF NOT EXISTS idx_points_tx_user_created
    ON points_transactions (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_points_tx_type_created
    ON points_transactions (type, created_at);

CREATE TABLE IF NOT EXISTS daily_checkins (
    user_id      BIGINT NOT NULL REFERENCES "user"(id),
    checkin_date DATE NOT NULL,                 -- Asia/Ho_Chi_Minh calendar day
    streak       INT NOT NULL DEFAULT 1,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, checkin_date)
);
ALTER TABLE daily_checkins ADD COLUMN IF NOT EXISTS streak INT NOT NULL DEFAULT 1;
ALTER TABLE daily_checkins ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE TABLE IF NOT EXISTS perks (
    id            BIGSERIAL PRIMARY KEY,
    code          VARCHAR(40) NOT NULL UNIQUE,
    name          VARCHAR(120) NOT NULL,
    description   VARCHAR(500),
    cost          INT NOT NULL,
    duration_days INT,                          -- NULL = no expiry / one-shot
    active        CHAR(1) NOT NULL DEFAULT 'Y'
);
ALTER TABLE perks ADD COLUMN IF NOT EXISTS description VARCHAR(500);
ALTER TABLE perks ADD COLUMN IF NOT EXISTS duration_days INT;
ALTER TABLE perks ADD COLUMN IF NOT EXISTS active CHAR(1) NOT NULL DEFAULT 'Y';
CREATE UNIQUE INDEX IF NOT EXISTS uk_perks_code ON perks (code);

-- Perk catalog (BA §10.4, prices chốt 16/11). ON CONFLICT DO NOTHING so a
-- re-run / pre-existing catalog never overwrites local edits.
INSERT INTO perks (code, name, description, cost, duration_days) VALUES
    ('STREAK_FREEZE',   'Vé đóng băng streak', 'Bỏ lỡ 1 ngày điểm danh mà không mất chuỗi streak. Vé dùng trong 30 ngày kể từ khi đổi.', 100, 30),
    ('BOOST_SMALL',     'Boost hiển thị nhỏ',  'Skill của bạn được ưu tiên hiển thị trong danh sách trong 7 ngày.', 300, 7),
    ('BOOST_LARGE',     'Boost hiển thị lớn',  'Skill của bạn được ưu tiên hiển thị ở mức cao hơn trong 14 ngày.', 500, 14),
    ('PRIORITY_REVIEW', 'Ưu tiên duyệt',       'Skill mới tiếp theo của bạn được đưa lên đầu hàng đợi duyệt của admin (1 lần).', 800, NULL),
    ('EARLY_ACCESS',    'Truy cập sớm',        'Dùng thử tính năng mới trước khi mở cho mọi người.', 1200, NULL)
ON CONFLICT (code) DO NOTHING;

CREATE TABLE IF NOT EXISTS perk_redemptions (
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT NOT NULL REFERENCES "user"(id),
    perk_id      BIGINT NOT NULL REFERENCES perks(id),
    cost         INT NOT NULL,
    status       VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | USED | EXPIRED
    ref_skill_id BIGINT,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at   TIMESTAMPTZ
);
ALTER TABLE perk_redemptions ADD COLUMN IF NOT EXISTS cost INT NOT NULL DEFAULT 0;
ALTER TABLE perk_redemptions ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE perk_redemptions ADD COLUMN IF NOT EXISTS ref_skill_id BIGINT;
ALTER TABLE perk_redemptions ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE perk_redemptions ADD COLUMN IF NOT EXISTS expires_at TIMESTAMPTZ;
CREATE INDEX IF NOT EXISTS idx_perk_redemptions_user_status
    ON perk_redemptions (user_id, status);

CREATE TABLE IF NOT EXISTS skill_boosts (
    id            BIGSERIAL PRIMARY KEY,
    skill_id      BIGINT NOT NULL REFERENCES skills_master(id),
    user_id       BIGINT NOT NULL REFERENCES "user"(id),
    level         INT NOT NULL DEFAULT 1,       -- 1 = small, 2 = large
    starts_at     TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at    TIMESTAMPTZ NOT NULL,
    redemption_id BIGINT REFERENCES perk_redemptions(id)
);
ALTER TABLE skill_boosts ADD COLUMN IF NOT EXISTS level INT NOT NULL DEFAULT 1;
ALTER TABLE skill_boosts ADD COLUMN IF NOT EXISTS starts_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE skill_boosts ADD COLUMN IF NOT EXISTS redemption_id BIGINT;
CREATE INDEX IF NOT EXISTS idx_skill_boosts_skill_expires
    ON skill_boosts (skill_id, expires_at);

CREATE TABLE IF NOT EXISTS user_achievements (
    user_id    BIGINT NOT NULL REFERENCES "user"(id),
    code       VARCHAR(50) NOT NULL,            -- FIRST_STEP | STREAK_7 | STREAK_30 | ...
    awarded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, code)
);
ALTER TABLE user_achievements ADD COLUMN IF NOT EXISTS awarded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;

-- Priority-review perk flag: set when a PRIORITY_REVIEW redemption is
-- consumed for a skill entering the admin approval queue.
ALTER TABLE skills_master ADD COLUMN IF NOT EXISTS priority_review BOOLEAN NOT NULL DEFAULT FALSE;
