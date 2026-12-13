-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
-- Issue #6912 (W2B-D02-02): Align BC-only wcb.provider_no from int(10) unsigned to varchar(6)
-- matching provider.provider_no so alphanumeric and zero-padded provider IDs are preserved.

SET @wcb_provider_no_ddl = COALESCE((
    SELECT IF(
        data_type IN ('varchar', 'char', 'text', 'mediumtext', 'longtext')
            AND (data_type IN ('text', 'mediumtext', 'longtext') OR character_maximum_length >= 6),
        'SELECT 1',
        CONCAT(
            'ALTER TABLE `', table_name, '` MODIFY COLUMN `', column_name,
            '` varchar(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '''''
        )
    )
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'wcb'
      AND LOWER(column_name) = 'provider_no'
    LIMIT 1
), 'SELECT 1');
PREPARE wcb_provider_no_stmt FROM @wcb_provider_no_ddl;
EXECUTE wcb_provider_no_stmt;
DEALLOCATE PREPARE wcb_provider_no_stmt;
SET @wcb_provider_no_ddl = NULL;
