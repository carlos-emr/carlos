-- myCarlos delivery feed: record the patient's "stop sending" and its undo.
--
-- V1.0.86 limits mycarlos_delivery_event.kind to the delivery and device events. The portal also reports, for a
-- patient's binding, that the patient asked the clinic to stop sending to myCarlos (sending_stopped) and that the
-- patient resumed it (sending_resumed). CARLOS stores every event it collects in this table, so without these two
-- kinds the first stop would fail the CHECK, roll back the collection and leave the clinic's feed where it was.
-- Only the kind CHECK changes; no row is rewritten, and every existing row still passes.
--
-- Idempotent: the CHECK is dropped if present, then added in its new form.
ALTER TABLE mycarlos_delivery_event DROP CONSTRAINT IF EXISTS chk_mycarlos_event_kind;
ALTER TABLE mycarlos_delivery_event ADD CONSTRAINT chk_mycarlos_event_kind CHECK (kind IN ('picked_up','expired','removed','device_removed','anchor','sending_stopped','sending_resumed'));
