-- SPDX-License-Identifier: AGPL-3.0-only
-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- The 2007 requisition and its existing print template submit ten fields absent
-- from the Ontario baseline. Existing orders carry no known values for them.
--
-- A database that ran OSCAR's update-2009-01-26.sql already has the name and address of the clinician as VARCHAR(32) and
-- VARCHAR(100). ADD COLUMN IF NOT EXISTS leaves such a column as it is, so all three are given their type, character set and
-- collation afterwards. A LONGTEXT of the site stays one. Without a change this costs nothing. The mode refuses to cut or to
-- replace a character, and lets a strict server copy a row with an impossible date or with the identifier 0. The compound
-- block guarantees the session's sql_mode is restored even if a statement fails.
DELIMITER $$
BEGIN NOT ATOMIC
    DECLARE previous_mode TEXT DEFAULT @@SESSION.sql_mode;
    DECLARE longest BIGINT UNSIGNED DEFAULT @@SESSION.group_concat_max_len;
    DECLARE strict INT DEFAULT @@SESSION.innodb_strict_mode;
    DECLARE alter_sql TEXT;
    DECLARE attempts INT DEFAULT 0;
    DECLARE skipped INT DEFAULT 1;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        SET SESSION sql_mode = previous_mode, group_concat_max_len = longest, innodb_strict_mode = strict;
        RESIGNAL;
    END;
    SET SESSION sql_mode = 'STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO,ALLOW_INVALID_DATES';
    SET SESSION group_concat_max_len = 1048576;
    SET SESSION innodb_strict_mode = OFF;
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
    WHILE skipped DO
        SET skipped = 0;
        BEGIN
            DECLARE CONTINUE HANDLER FOR 1684 SET skipped = 1;
            SELECT CONCAT('ALTER TABLE formLabReq07 ', GROUP_CONCAT('MODIFY COLUMN `', COLUMN_NAME, '` ',
                       IF(DATA_TYPE = 'longtext', 'LONGTEXT', 'MEDIUMTEXT'), ' CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL' SEPARATOR ', '))
              INTO alter_sql
              FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'formLabReq07' AND COLUMN_NAME IN ('copyLname', 'copyFname', 'copyAddress');
        END;
        IF skipped THEN
            SET attempts = attempts + 1;
            IF attempts >= 40 THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The table is locked by another session; repeat the migration';
            END IF;
            DO SLEEP(0.25);
        END IF;
    END WHILE;
    IF alter_sql IS NOT NULL THEN
        EXECUTE IMMEDIATE alter_sql;
    END IF;
    SET SESSION sql_mode = previous_mode, group_concat_max_len = longest, innodb_strict_mode = strict;
END$$
DELIMITER ;
