-- A scheduler chart correction does not rewrite the immutable CDS receipt.
-- Index the appointment reference itself, including pre-existing receipts.
-- JSON_SEARCH locates the reference even if other targets precede it. Source-only
-- units have no appointment target. Keep the generated key textual like refs[].id.
ALTER TABLE cds_import_unit
    ADD COLUMN IF NOT EXISTS appointment_target VARCHAR(12)
        AS (CASE WHEN category = 'Appointments' AND JSON_VALID(target_references)
                 THEN JSON_VALUE(target_references,
                      REPLACE(JSON_UNQUOTE(JSON_SEARCH(target_references, 'one', 'appointment',
                                                       NULL, '$.refs[*].table')), '.table', '.id'))
            END) VIRTUAL,
    ADD INDEX IF NOT EXISTS idx_cds_appointment_target (appointment_target);
