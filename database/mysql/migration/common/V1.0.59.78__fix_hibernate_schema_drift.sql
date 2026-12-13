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

SET @bp_provider_no_ddl = COALESCE((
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
      AND LOWER(table_name) = 'billing_preferences'
      AND LOWER(column_name) = 'providerno'
    LIMIT 1
), 'SELECT 1');
PREPARE bp_provider_no_stmt FROM @bp_provider_no_ddl;
EXECUTE bp_provider_no_stmt;
DEALLOCATE PREPARE bp_provider_no_stmt;
SET @bp_provider_no_ddl = NULL;

SET @pfu_provider_no_ddl = COALESCE((
    SELECT IF(
        data_type IN ('varchar', 'char', 'text', 'mediumtext', 'longtext')
            AND (data_type IN ('text', 'mediumtext', 'longtext') OR character_maximum_length >= 6),
        'SELECT 1',
        CONCAT(
            'ALTER TABLE `', table_name, '` MODIFY COLUMN `', column_name,
            '` varchar(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL'
        )
    )
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND LOWER(table_name) = 'program_functional_user'
      AND LOWER(column_name) = 'provider_no'
    LIMIT 1
), 'SELECT 1');
PREPARE pfu_provider_no_stmt FROM @pfu_provider_no_ddl;
EXECUTE pfu_provider_no_stmt;
DEALLOCATE PREPARE pfu_provider_no_stmt;
SET @pfu_provider_no_ddl = NULL;
