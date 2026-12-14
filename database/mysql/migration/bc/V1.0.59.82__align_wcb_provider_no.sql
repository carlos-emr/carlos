-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
-- Issue #6912 (W2B-D02-02): Align BC-only wcb.provider_no from int(10) unsigned to varchar(6)
-- matching provider.provider_no so alphanumeric and zero-padded provider IDs are preserved.

-- MariaDB commits ALTER TABLE before the data update. Mark numeric conversions in
-- the same DDL so a retry can finish them without rewriting adopted string IDs.
SET @wcb_provider_no_ddl = (
    SELECT CONCAT('ALTER TABLE `', table_name, '` MODIFY COLUMN `', column_name,
                  '` varchar(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT ''''')
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'wcb'
      AND LOWER(column_name) = 'provider_no'
      AND (data_type IN ('tinyint', 'smallint', 'mediumint', 'int', 'bigint')
           OR (data_type IN ('char', 'varchar') AND character_maximum_length < 6)
           OR column_comment = 'carlos_6912_pending_provider_id')
);

SET @wcb_provider_no_begin = COALESCE((
    SELECT CONCAT(@wcb_provider_no_ddl,
                  IF(data_type IN ('char', 'varchar'), '', ' COMMENT ''carlos_6912_pending_provider_id'''))
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'wcb'
      AND LOWER(column_name) = 'provider_no'
      AND column_comment <> 'carlos_6912_pending_provider_id'
), 'SELECT 1');
PREPARE wcb_provider_no_stmt FROM @wcb_provider_no_begin;
EXECUTE wcb_provider_no_stmt;
DEALLOCATE PREPARE wcb_provider_no_stmt;

SET @wcb_pending = EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'wcb'
      AND LOWER(column_name) = 'provider_no'
      AND column_comment = 'carlos_6912_pending_provider_id'
);
-- Only a unique numeric match can recover a lost prefix. Exact and ambiguous IDs stay put.
SET @wcb_provider_no_reconcile = IF(@wcb_pending,
    'UPDATE wcb AS target
     JOIN (
         SELECT CAST(provider_no AS UNSIGNED) AS numeric_id,
                MIN(CONVERT(provider_no USING utf8mb4) COLLATE utf8mb4_general_ci) AS canonical_id
         FROM provider WHERE provider_no REGEXP ''^[0-9]+$''
         GROUP BY CAST(provider_no AS UNSIGNED) HAVING COUNT(*) = 1
     ) AS matches_provider
       ON target.provider_no REGEXP ''^[0-9]+$''
      AND CAST(target.provider_no AS UNSIGNED) = matches_provider.numeric_id
      AND target.provider_no <> matches_provider.canonical_id
     SET target.provider_no = matches_provider.canonical_id',
    'SELECT 1');
PREPARE wcb_reconcile_stmt FROM @wcb_provider_no_reconcile;
EXECUTE wcb_reconcile_stmt;
DEALLOCATE PREPARE wcb_reconcile_stmt;

-- Clear the marker only after reconciliation succeeds. Repeating the update is safe.
SET @wcb_provider_no_finish = IF(@wcb_pending, @wcb_provider_no_ddl, 'SELECT 1');
PREPARE wcb_finish_stmt FROM @wcb_provider_no_finish;
EXECUTE wcb_finish_stmt;
DEALLOCATE PREPARE wcb_finish_stmt;
SET @wcb_provider_no_ddl = NULL, @wcb_provider_no_begin = NULL, @wcb_pending = NULL,
    @wcb_provider_no_reconcile = NULL, @wcb_provider_no_finish = NULL;
