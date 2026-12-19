-- SPDX-License-Identifier: AGPL-3.0-only
-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- The 2007 requisition and its existing print template submit ten fields absent
-- from the Ontario baseline. Existing orders carry no known values for them.
ALTER TABLE formLabReq07
    ADD COLUMN IF NOT EXISTS copy2clinician TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS copyLname MEDIUMTEXT NULL,
    ADD COLUMN IF NOT EXISTS copyFname MEDIUMTEXT NULL,
    ADD COLUMN IF NOT EXISTS copyAddress MEDIUMTEXT NULL,
    ADD COLUMN IF NOT EXISTS psa_free TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS psa_total TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS psa_insured TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS psa_uninsured TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS fobt_nonCCC TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS fobt_CCC TINYINT(1) NULL;
