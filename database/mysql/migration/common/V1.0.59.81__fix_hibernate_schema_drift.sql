-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
-- Issue #6912 (UMB-05):
-- 1. Create the missing AppointmentSearch table used by ScheduleService and BookingWs (BUG-D02-02).
-- 2. Align billing_preferences.providerNo from int(10) unsigned to varchar(6) matching provider.provider_no (W2B-D02-02).
-- 3. Align program_functional_user.provider_no from bigint(20) to varchar(6) matching provider.provider_no (BUG-D02-08).

CREATE TABLE IF NOT EXISTS AppointmentSearch (
  id int(10) NOT NULL AUTO_INCREMENT,
  providerNo varchar(6) DEFAULT NULL,
  searchType varchar(100) DEFAULT NULL,
  searchName varchar(100) DEFAULT NULL,
  fileContents mediumblob DEFAULT NULL,
  updateDate datetime DEFAULT NULL,
  createDate datetime DEFAULT NULL,
  active tinyint(1) NOT NULL DEFAULT 1,
  uuid char(40) DEFAULT NULL,
  lastUpdateUser varchar(100) NOT NULL DEFAULT 'system',
  lastUpdateDate timestamp NOT NULL DEFAULT current_timestamp ON UPDATE current_timestamp,
  PRIMARY KEY (id),
  KEY providerNo (providerNo),
  KEY uuid (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Reproduce legacy integer assignment, including exponents (4E2 -> 400),
-- rounding and numeric prefixes (47A -> 47). CAST AS UNSIGNED differs.
-- IGNORE allows the same coercions under strict mode in this temporary table.
DROP TEMPORARY TABLE IF EXISTS carlos_6912_provider_ids;
CREATE TEMPORARY TABLE carlos_6912_provider_ids (numeric_id BIGINT)
IGNORE AS SELECT provider_no AS numeric_id,
                 CONVERT(provider_no USING utf8mb4) COLLATE utf8mb4_general_ci AS provider_no
          FROM provider;

-- MariaDB commits ALTER TABLE before the data update. Mark numeric conversions in
-- the same DDL so a retry can finish them without rewriting adopted string IDs.
SET @bp_provider_no_ddl = (
    SELECT CONCAT('ALTER TABLE `', table_name, '` MODIFY COLUMN `', column_name,
                  '` varchar(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT ''''')
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'billing_preferences'
      AND LOWER(column_name) = 'providerno'
      AND (data_type IN ('tinyint', 'smallint', 'mediumint', 'int', 'bigint')
           OR (data_type IN ('char', 'varchar') AND character_maximum_length < 6)
           OR column_comment = 'carlos_6912_pending_provider_id')
);

-- Stop before ALTER even on permissive servers. A six-character ID cannot
-- represent an oversized legacy number. Report one offending value for repair.
SET @oversized_id = NULL;
SET @width_check = IF(@bp_provider_no_ddl IS NULL, 'SELECT 1',
    'SELECT MAX(providerNo) INTO @oversized_id FROM billing_preferences WHERE CHAR_LENGTH(providerNo) > 6');
PREPARE width_stmt FROM @width_check;
EXECUTE width_stmt;
DEALLOCATE PREPARE width_stmt;
SET @width_check = IF(@oversized_id IS NULL, 'SELECT 1',
    CONCAT('SIGNAL SQLSTATE ''45000'' SET MESSAGE_TEXT = ',
           QUOTE(CONCAT('billing_preferences.providerNo exceeds six characters: ', @oversized_id))));
PREPARE width_stmt FROM @width_check;
EXECUTE width_stmt;
DEALLOCATE PREPARE width_stmt;
SET @oversized_id = NULL, @width_check = NULL;

SET @bp_provider_no_begin = COALESCE((
    SELECT CONCAT(@bp_provider_no_ddl,
                  IF(data_type IN ('char', 'varchar'), '', ' COMMENT ''carlos_6912_pending_provider_id'''))
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'billing_preferences'
      AND LOWER(column_name) = 'providerno'
      AND column_comment <> 'carlos_6912_pending_provider_id'
), 'SELECT 1');
PREPARE bp_provider_no_stmt FROM @bp_provider_no_begin;
EXECUTE bp_provider_no_stmt;
DEALLOCATE PREPARE bp_provider_no_stmt;

SET @bp_pending = EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'billing_preferences'
      AND LOWER(column_name) = 'providerno'
      AND column_comment = 'carlos_6912_pending_provider_id'
);
-- Count every possible provider before restoring a unique, nonzero digit string.
SET @bp_provider_no_reconcile = IF(@bp_pending,
    'UPDATE billing_preferences AS target
     JOIN (
         SELECT numeric_id, MIN(provider_no) AS canonical_id
         FROM carlos_6912_provider_ids
         WHERE numeric_id > 0
         GROUP BY numeric_id
         HAVING COUNT(*) = 1 AND canonical_id REGEXP ''^[0-9]{1,6}$''
     ) AS matches_provider
       ON target.providerNo REGEXP ''^[0-9]+$''
      AND CAST(target.providerNo AS UNSIGNED) = matches_provider.numeric_id
      AND target.providerNo <> matches_provider.canonical_id
     SET target.providerNo = matches_provider.canonical_id',
    'SELECT 1');
PREPARE bp_reconcile_stmt FROM @bp_provider_no_reconcile;
EXECUTE bp_reconcile_stmt;
DEALLOCATE PREPARE bp_reconcile_stmt;

-- Clear the marker only after reconciliation succeeds. Repeating the update is safe.
SET @bp_provider_no_finish = IF(@bp_pending, @bp_provider_no_ddl, 'SELECT 1');
PREPARE bp_finish_stmt FROM @bp_provider_no_finish;
EXECUTE bp_finish_stmt;
DEALLOCATE PREPARE bp_finish_stmt;
SET @bp_provider_no_ddl = NULL, @bp_provider_no_begin = NULL, @bp_pending = NULL,
    @bp_provider_no_reconcile = NULL, @bp_provider_no_finish = NULL;

-- MariaDB commits ALTER TABLE before the data update. Mark numeric conversions in
-- the same DDL so a retry can finish them without rewriting adopted string IDs.
SET @pfu_provider_no_ddl = (
    SELECT CONCAT('ALTER TABLE `', table_name, '` MODIFY COLUMN `', column_name,
                  '` varchar(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL')
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'program_functional_user'
      AND LOWER(column_name) = 'provider_no'
      AND (data_type IN ('tinyint', 'smallint', 'mediumint', 'int', 'bigint')
           OR (data_type IN ('char', 'varchar') AND character_maximum_length < 6)
           OR column_comment = 'carlos_6912_pending_provider_id')
);

-- Stop before ALTER even on permissive servers. A six-character ID cannot
-- represent an oversized legacy number. Report one offending value for repair.
SET @oversized_id = NULL;
SET @width_check = IF(@pfu_provider_no_ddl IS NULL, 'SELECT 1',
    'SELECT MAX(provider_no) INTO @oversized_id FROM program_functional_user WHERE CHAR_LENGTH(provider_no) > 6');
PREPARE width_stmt FROM @width_check;
EXECUTE width_stmt;
DEALLOCATE PREPARE width_stmt;
SET @width_check = IF(@oversized_id IS NULL, 'SELECT 1',
    CONCAT('SIGNAL SQLSTATE ''45000'' SET MESSAGE_TEXT = ',
           QUOTE(CONCAT('program_functional_user.provider_no exceeds six characters: ', @oversized_id))));
PREPARE width_stmt FROM @width_check;
EXECUTE width_stmt;
DEALLOCATE PREPARE width_stmt;
SET @oversized_id = NULL, @width_check = NULL;

SET @pfu_provider_no_begin = COALESCE((
    SELECT CONCAT(@pfu_provider_no_ddl,
                  IF(data_type IN ('char', 'varchar'), '', ' COMMENT ''carlos_6912_pending_provider_id'''))
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'program_functional_user'
      AND LOWER(column_name) = 'provider_no'
      AND column_comment <> 'carlos_6912_pending_provider_id'
), 'SELECT 1');
PREPARE pfu_provider_no_stmt FROM @pfu_provider_no_begin;
EXECUTE pfu_provider_no_stmt;
DEALLOCATE PREPARE pfu_provider_no_stmt;

SET @pfu_pending = EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'program_functional_user'
      AND LOWER(column_name) = 'provider_no'
      AND column_comment = 'carlos_6912_pending_provider_id'
);
-- Count every possible provider before restoring a unique, nonzero digit string.
SET @pfu_provider_no_reconcile = IF(@pfu_pending,
    'UPDATE program_functional_user AS target
     JOIN (
         SELECT numeric_id, MIN(provider_no) AS canonical_id
         FROM carlos_6912_provider_ids
         WHERE numeric_id > 0
         GROUP BY numeric_id
         HAVING COUNT(*) = 1 AND canonical_id REGEXP ''^[0-9]{1,6}$''
     ) AS matches_provider
       ON target.provider_no REGEXP ''^[0-9]+$''
      AND CAST(target.provider_no AS UNSIGNED) = matches_provider.numeric_id
      AND target.provider_no <> matches_provider.canonical_id
     SET target.provider_no = matches_provider.canonical_id',
    'SELECT 1');
PREPARE pfu_reconcile_stmt FROM @pfu_provider_no_reconcile;
EXECUTE pfu_reconcile_stmt;
DEALLOCATE PREPARE pfu_reconcile_stmt;

-- Clear the marker only after reconciliation succeeds. Repeating the update is safe.
SET @pfu_provider_no_finish = IF(@pfu_pending, @pfu_provider_no_ddl, 'SELECT 1');
PREPARE pfu_finish_stmt FROM @pfu_provider_no_finish;
EXECUTE pfu_finish_stmt;
DEALLOCATE PREPARE pfu_finish_stmt;
SET @pfu_provider_no_ddl = NULL, @pfu_provider_no_begin = NULL, @pfu_pending = NULL,
    @pfu_provider_no_reconcile = NULL, @pfu_provider_no_finish = NULL;

DROP TEMPORARY TABLE carlos_6912_provider_ids;
