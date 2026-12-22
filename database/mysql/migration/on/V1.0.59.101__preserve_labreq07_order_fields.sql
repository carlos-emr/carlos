-- SPDX-License-Identifier: AGPL-3.0-only
-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- The 2007 requisition and its existing print template submit ten fields absent
-- from the Ontario baseline. Existing orders carry no known values for them.
--
-- A database that ran OSCAR's update-2009-01-26.sql already has the name and address of the clinician as VARCHAR(32) and
-- VARCHAR(100). ADD COLUMN IF NOT EXISTS leaves such a column as it is, so all three are given their type, character set and
-- collation afterwards. A LONGTEXT of the site stays one. Without a change this costs nothing. The mode refuses to cut or to
-- replace a character, and lets a strict server copy a row with an impossible date or with the identifier 0.
SET @carlos_previous_sql_mode = @@SESSION.sql_mode;
SET SESSION sql_mode = 'STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO,ALLOW_INVALID_DATES';
ALTER TABLE formLabReq07
    ADD COLUMN IF NOT EXISTS copy2clinician TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS copyLname MEDIUMTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL,
    ADD COLUMN IF NOT EXISTS copyFname MEDIUMTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL,
    ADD COLUMN IF NOT EXISTS copyAddress MEDIUMTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL,
    ADD COLUMN IF NOT EXISTS psa_free TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS psa_total TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS psa_insured TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS psa_uninsured TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS fobt_nonCCC TINYINT(1) NULL,
    ADD COLUMN IF NOT EXISTS fobt_CCC TINYINT(1) NULL;
SET @carlos_labreq07 = (
    SELECT CONCAT('ALTER TABLE formLabReq07 ', GROUP_CONCAT('MODIFY COLUMN `', COLUMN_NAME, '` ',
               IF(DATA_TYPE = 'longtext', 'LONGTEXT', 'MEDIUMTEXT'), ' CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL' SEPARATOR ', '))
      FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'formLabReq07' AND COLUMN_NAME IN ('copyLname', 'copyFname', 'copyAddress'));
PREPARE carlos_labreq07_statement FROM @carlos_labreq07;
EXECUTE carlos_labreq07_statement;
DEALLOCATE PREPARE carlos_labreq07_statement;
SET SESSION sql_mode = @carlos_previous_sql_mode;
