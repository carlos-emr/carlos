-- Existing accounts have no consumed time step and no active backoff.
-- Keep these fields on downgrade so a subsequent upgrade retains consumed steps.
ALTER TABLE security
    ADD COLUMN IF NOT EXISTS last_used_totp_step BIGINT NULL,
    ADD COLUMN IF NOT EXISTS mfa_failure_count INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS mfa_last_failure_ms BIGINT NULL;
