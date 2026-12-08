-- V129: Skill Market bounty (BA §11, §12.3 — chốt 08/12 triển khai cùng
-- gamification). The requester stakes points (escrow: deducted from the
-- balance immediately via the ledger, type BOUNTY_STAKE); claims are paid
-- out of that stake (BOUNTY_AWARD) or the stake is refunded
-- (BOUNTY_REFUND). Points stay locked while a claim is DISPUTED.
-- Idempotent DDL for the same reason as V128 (legacy tables may exist).

ALTER TABLE skill_requests ADD COLUMN IF NOT EXISTS bounty_points INT;
ALTER TABLE skill_requests ADD COLUMN IF NOT EXISTS bounty_status VARCHAR(20) NOT NULL DEFAULT 'NONE';
ALTER TABLE skill_requests ADD COLUMN IF NOT EXISTS bounty_expires_at TIMESTAMPTZ;
ALTER TABLE skill_requests ADD COLUMN IF NOT EXISTS bounty_staked_at TIMESTAMPTZ;
-- bounty_status: NONE | ACTIVE | FULFILLED | EXPIRED | REFUNDED

CREATE TABLE IF NOT EXISTS bounty_claims (
    id             BIGSERIAL PRIMARY KEY,
    request_id     BIGINT NOT NULL REFERENCES skill_requests(id),
    skill_id       BIGINT NOT NULL REFERENCES skills_master(id),
    claimant_id    BIGINT NOT NULL REFERENCES "user"(id),
    claim_type     VARCHAR(10) NOT NULL,        -- BUILD | MATCH
    status         VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    -- PENDING | ACCEPTED | REJECTED | DISPUTED | AUTO_AWARDED
    decide_by      TIMESTAMPTZ,                 -- creator decision deadline (claim + 7d)
    decided_at     TIMESTAMPTZ,
    reject_reason  VARCHAR(500),
    dispute_reason VARCHAR(500),
    disputed_by    BIGINT,
    admin_decision VARCHAR(20),                 -- AWARD | REFUND | REJECT_CLAIM
    admin_note     VARCHAR(500),
    resolved_by    BIGINT,
    resolved_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_bounty_claim_request_skill UNIQUE (request_id, skill_id)
);
ALTER TABLE bounty_claims ADD COLUMN IF NOT EXISTS decide_by TIMESTAMPTZ;
ALTER TABLE bounty_claims ADD COLUMN IF NOT EXISTS decided_at TIMESTAMPTZ;
ALTER TABLE bounty_claims ADD COLUMN IF NOT EXISTS reject_reason VARCHAR(500);
ALTER TABLE bounty_claims ADD COLUMN IF NOT EXISTS dispute_reason VARCHAR(500);
ALTER TABLE bounty_claims ADD COLUMN IF NOT EXISTS disputed_by BIGINT;
ALTER TABLE bounty_claims ADD COLUMN IF NOT EXISTS admin_decision VARCHAR(20);
ALTER TABLE bounty_claims ADD COLUMN IF NOT EXISTS admin_note VARCHAR(500);
ALTER TABLE bounty_claims ADD COLUMN IF NOT EXISTS resolved_by BIGINT;
ALTER TABLE bounty_claims ADD COLUMN IF NOT EXISTS resolved_at TIMESTAMPTZ;
ALTER TABLE bounty_claims ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
CREATE UNIQUE INDEX IF NOT EXISTS uk_bounty_claim_req_skill
    ON bounty_claims (request_id, skill_id);
CREATE INDEX IF NOT EXISTS idx_bounty_claims_request ON bounty_claims (request_id);
CREATE INDEX IF NOT EXISTS idx_bounty_claims_status_decide
    ON bounty_claims (status, decide_by);
