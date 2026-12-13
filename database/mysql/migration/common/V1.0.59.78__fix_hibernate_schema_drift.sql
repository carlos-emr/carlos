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
  PRIMARY KEY (id),
  KEY providerNo (providerNo),
  KEY uuid (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

SET @bp_provider_no_needs_convert = COALESCE((
    SELECT IF(
        data_type IN ('varchar', 'char', 'text', 'mediumtext', 'longtext')
            AND (data_type IN ('text', 'mediumtext', 'longtext') OR character_maximum_length >= 6),
        0,
        1
    )
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'billing_preferences'
      AND LOWER(column_name) = 'providerno'
    LIMIT 1
), 0);

SET @bp_provider_no_ddl = IF(
    @bp_provider_no_needs_convert = 1,
    COALESCE((
        SELECT CONCAT(
            'ALTER TABLE `', table_name, '` MODIFY COLUMN `', column_name,
            '` varchar(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '''''
        )
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND LOWER(table_name) = 'billing_preferences'
          AND LOWER(column_name) = 'providerno'
        LIMIT 1
    ), 'SELECT 1'),
    'SELECT 1'
);
PREPARE bp_provider_no_stmt FROM @bp_provider_no_ddl;
EXECUTE bp_provider_no_stmt;
DEALLOCATE PREPARE bp_provider_no_stmt;

-- Reconcile legacy integer-converted rows that uniquely match a zero-padded provider.provider_no
-- when no exact provider match exists (preserves legacy numeric join semantics without guessing).
SET @bp_provider_no_reconcile = IF(
    @bp_provider_no_needs_convert = 1
        AND EXISTS (
            SELECT 1
            FROM information_schema.tables
            WHERE table_schema = DATABASE()
              AND LOWER(table_name) = 'provider'
        ),
    'UPDATE billing_preferences bp JOIN (SELECT CAST(provider_no AS UNSIGNED) AS num_no, MIN(CONVERT(provider_no USING utf8mb4) COLLATE utf8mb4_general_ci) AS canonical_no FROM provider WHERE provider_no REGEXP ''^[0-9]+$'' GROUP BY CAST(provider_no AS UNSIGNED) HAVING COUNT(*) = 1) pm ON bp.providerNo REGEXP ''^[0-9]+$'' AND CAST(bp.providerNo AS UNSIGNED) = pm.num_no AND bp.providerNo <> pm.canonical_no SET bp.providerNo = pm.canonical_no WHERE NOT EXISTS (SELECT 1 FROM provider p_exact WHERE CONVERT(p_exact.provider_no USING utf8mb4) COLLATE utf8mb4_general_ci = bp.providerNo)',
    'SELECT 1'
);
PREPARE bp_reconcile_stmt FROM @bp_provider_no_reconcile;
EXECUTE bp_reconcile_stmt;
DEALLOCATE PREPARE bp_reconcile_stmt;
SET @bp_provider_no_ddl = NULL;
SET @bp_provider_no_reconcile = NULL;
SET @bp_provider_no_needs_convert = NULL;

SET @pfu_provider_no_needs_convert = COALESCE((
    SELECT IF(
        data_type IN ('varchar', 'char', 'text', 'mediumtext', 'longtext')
            AND (data_type IN ('text', 'mediumtext', 'longtext') OR character_maximum_length >= 6),
        0,
        1
    )
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'program_functional_user'
      AND LOWER(column_name) = 'provider_no'
    LIMIT 1
), 0);

SET @pfu_provider_no_ddl = IF(
    @pfu_provider_no_needs_convert = 1,
    COALESCE((
        SELECT CONCAT(
            'ALTER TABLE `', table_name, '` MODIFY COLUMN `', column_name,
            '` varchar(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL'
        )
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND LOWER(table_name) = 'program_functional_user'
          AND LOWER(column_name) = 'provider_no'
        LIMIT 1
    ), 'SELECT 1'),
    'SELECT 1'
);
PREPARE pfu_provider_no_stmt FROM @pfu_provider_no_ddl;
EXECUTE pfu_provider_no_stmt;
DEALLOCATE PREPARE pfu_provider_no_stmt;

SET @pfu_provider_no_reconcile = IF(
    @pfu_provider_no_needs_convert = 1
        AND EXISTS (
            SELECT 1
            FROM information_schema.tables
            WHERE table_schema = DATABASE()
              AND LOWER(table_name) = 'provider'
        ),
    'UPDATE program_functional_user pfu JOIN (SELECT CAST(provider_no AS UNSIGNED) AS num_no, MIN(CONVERT(provider_no USING utf8mb4) COLLATE utf8mb4_general_ci) AS canonical_no FROM provider WHERE provider_no REGEXP ''^[0-9]+$'' GROUP BY CAST(provider_no AS UNSIGNED) HAVING COUNT(*) = 1) pm ON pfu.provider_no REGEXP ''^[0-9]+$'' AND CAST(pfu.provider_no AS UNSIGNED) = pm.num_no AND pfu.provider_no <> pm.canonical_no SET pfu.provider_no = pm.canonical_no WHERE NOT EXISTS (SELECT 1 FROM provider p_exact WHERE CONVERT(p_exact.provider_no USING utf8mb4) COLLATE utf8mb4_general_ci = pfu.provider_no)',
    'SELECT 1'
);
PREPARE pfu_reconcile_stmt FROM @pfu_provider_no_reconcile;
EXECUTE pfu_reconcile_stmt;
DEALLOCATE PREPARE pfu_reconcile_stmt;
SET @pfu_provider_no_ddl = NULL;
SET @pfu_provider_no_reconcile = NULL;
SET @pfu_provider_no_needs_convert = NULL;
