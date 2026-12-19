-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
-- Resolve the import marker only once. No source or conflicting sources
-- leave NULL, which always requires explicit confirmation on later starts.
UPDATE EFormDocs ed
SET lab_type = (
    SELECT MIN(UPPER(r.lab_type))
    FROM eform_data ef
    JOIN patientLabRouting r ON r.demographic_no = ef.demographic_no
    WHERE ef.fdid = ed.fdid AND r.lab_no = ed.document_no
      AND ef.demographic_no > 0 AND ed.document_no > 0
      AND UPPER(r.lab_type) IN ('HL7', 'MDS', 'CML', 'BCP')
    HAVING COUNT(DISTINCT UPPER(r.lab_type)) = 1
)
WHERE ed.doctype = 'L' AND ed.deleted IS NULL AND ed.lab_type = '__O19LAB__';
