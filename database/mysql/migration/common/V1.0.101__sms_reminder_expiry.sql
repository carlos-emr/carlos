-- Appointment reminder texts keep their send deadline across queue retries and provider moves.
-- Older rows retain NULL and continue to have no deadline.
ALTER TABLE sms_transaction
    ADD COLUMN IF NOT EXISTS expires_at DATETIME NULL AFTER next_attempt_at;
