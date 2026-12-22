-- SPDX-License-Identifier: AGPL-3.0-only
-- Copyright (c) 2026 CARLOS Contributors
-- The archive remains unchanged for P7, cleanup and recovery. Match the
-- edition byte-for-byte even on case-insensitive databases. Newly created
-- forms never have an imported ID. Duplicate or invalid answers must fail
-- the transaction rather than overwrite a clinical record.
INSERT INTO form_boolean_value (form_name, form_id, field_name, value)
SELECT 'formRourke2017', a.form_id, a.field_name, a.value
FROM import_archived_form_boolean_value a
JOIN formRourke2017 f ON f.ID = a.form_id AND f.import_archived_ID = f.ID
WHERE LENGTH(a.form_name) = LENGTH('formRourke2017')
  AND CAST(a.form_name AS BINARY(50)) = CAST('formRourke2017' AS BINARY(50));
