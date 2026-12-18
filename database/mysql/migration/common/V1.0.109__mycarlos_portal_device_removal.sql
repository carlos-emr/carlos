-- myCarlos device approval: record a device removed in the portal.
--
-- V1.0.85 lets an accepted device be marked removed only by staff in CARLOS (removal_reason 'staff', with the
-- provider). The portal also removes devices: the patient removes a phone, or clinic staff remove one while working in
-- the portal, and the portal reports it on the delivery feed. CARLOS now records that on the accepted-device row too,
-- as removal_reason 'portal' with no provider (the portal does not say who), so staff can approve the patient's next
-- phone as a first device. Only the removal CHECK changes; no row is rewritten, and every existing row still passes.
--
-- Idempotent: the CHECK is dropped if present, then added in its new form.
ALTER TABLE mycarlos_accepted_device DROP CONSTRAINT IF EXISTS chk_mycarlos_accepted_removal;
ALTER TABLE mycarlos_accepted_device ADD CONSTRAINT chk_mycarlos_accepted_removal CHECK ((removed_at IS NULL AND removal_id IS NULL AND removal_reason IS NULL AND removed_by_provider_no IS NULL) OR (removed_at IS NOT NULL AND removal_id IS NOT NULL AND removed_at>=accepted_at AND version>0 AND ((removal_reason='staff' AND removed_by_provider_no IS NOT NULL) OR (removal_reason='portal' AND removed_by_provider_no IS NULL))));
