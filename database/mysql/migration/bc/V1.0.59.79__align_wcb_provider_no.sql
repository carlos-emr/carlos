-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
-- Issue #6912 (W2B-D02-02): Align BC-only wcb.provider_no from int(10) unsigned to varchar(6)
-- matching provider.provider_no so alphanumeric and zero-padded provider IDs are preserved.

SET @wcb_provider_no_needs_convert = COALESCE((
    SELECT IF(
        data_type IN ('varchar', 'char', 'text', 'mediumtext', 'longtext')
            AND (data_type IN ('text', 'mediumtext', 'longtext') OR character_maximum_length >= 6),
        0,
        1
    )
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'wcb'
      AND LOWER(column_name) = 'provider_no'
    LIMIT 1
), 0);

SET @wcb_provider_no_ddl = IF(
    @wcb_provider_no_needs_convert = 1,
    COALESCE((
        SELECT CONCAT(
            'ALTER TABLE `', table_name, '` MODIFY COLUMN `', column_name,
            '` varchar(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '''''
        )
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND LOWER(table_name) = 'wcb'
          AND LOWER(column_name) = 'provider_no'
        LIMIT 1
    ), 'SELECT 1'),
    'SELECT 1'
);
PREPARE wcb_provider_no_stmt FROM @wcb_provider_no_ddl;
EXECUTE wcb_provider_no_stmt;
DEALLOCATE PREPARE wcb_provider_no_stmt;

-- Reconcile legacy integer-converted rows that uniquely match a zero-padded provider.provider_no
-- when no exact provider match exists.
SET @wcb_provider_no_reconcile = IF(
    @wcb_provider_no_needs_convert = 1
        AND EXISTS (
            SELECT 1
            FROM information_schema.tables
            WHERE table_schema = DATABASE()
              AND LOWER(table_name) = 'provider'
        ),
    'UPDATE wcb w JOIN (SELECT CAST(provider_no AS UNSIGNED) AS num_no, MIN(CONVERT(provider_no USING utf8mb4) COLLATE utf8mb4_general_ci) AS canonical_no FROM provider WHERE provider_no REGEXP ''^[0-9]+$'' GROUP BY CAST(provider_no AS UNSIGNED) HAVING COUNT(*) = 1) pm ON w.provider_no REGEXP ''^[0-9]+$'' AND CAST(w.provider_no AS UNSIGNED) = pm.num_no AND w.provider_no <> pm.canonical_no SET w.provider_no = pm.canonical_no WHERE NOT EXISTS (SELECT 1 FROM provider p_exact WHERE CONVERT(p_exact.provider_no USING utf8mb4) COLLATE utf8mb4_general_ci = w.provider_no)',
    'SELECT 1'
);
PREPARE wcb_reconcile_stmt FROM @wcb_provider_no_reconcile;
EXECUTE wcb_reconcile_stmt;
DEALLOCATE PREPARE wcb_reconcile_stmt;
SET @wcb_provider_no_ddl = NULL;
SET @wcb_provider_no_reconcile = NULL;
SET @wcb_provider_no_needs_convert = NULL;
