-- SPDX-License-Identifier: AGPL-3.0-or-later
-- Copyright (C) 2026 CARLOS Contributors
--
-- V1.0.59.95 — performance indexes, second pass (British Columbia schema).
--
-- Extends BC billingmaster index coverage (preserving the V1.0.19/V1.0.59.7 indexes) for
-- demographic+code+status and status+service_date queries, and drops duplicate secondary
-- indexes on hl7_message.message_id that duplicate its PRIMARY KEY.

-- billingmaster: demographic+code+status history checks and status+service_date reconciliation scans.
CREATE INDEX IF NOT EXISTS `idx_billingmaster_demo_code_status` ON `billingmaster` (`demographic_no`, `billing_code`, `billingstatus`);
CREATE INDEX IF NOT EXISTS `idx_billingmaster_status_service_date` ON `billingmaster` (`billingstatus`, `service_date`);

-- hl7_message: drop duplicate secondary indexes on message_id only when PRIMARY covers message_id.
DROP PROCEDURE IF EXISTS carlos_drop_hl7_message_dup_1_0_59_95;
DELIMITER $$
CREATE PROCEDURE carlos_drop_hl7_message_dup_1_0_59_95(IN dup_index VARCHAR(64))
SQL SECURITY INVOKER
body: BEGIN
    DECLARE pk_matches INT DEFAULT 0;
    DECLARE dup_matches INT DEFAULT 0;

    SELECT COUNT(*) INTO pk_matches
      FROM (
        SELECT index_name
          FROM information_schema.statistics
         WHERE table_schema = DATABASE()
           AND table_name = 'hl7_message'
           AND index_name = 'PRIMARY'
         GROUP BY index_name
        HAVING COUNT(*) = 1
           AND MIN(column_name) = 'message_id'
           AND MIN(sub_part) IS NULL
      ) AS pk_check;

    IF pk_matches = 0 THEN
        LEAVE body;
    END IF;

    SELECT COUNT(*) INTO dup_matches
      FROM (
        SELECT index_name
          FROM information_schema.statistics
         WHERE table_schema = DATABASE()
           AND table_name = 'hl7_message'
           AND index_name = dup_index
         GROUP BY index_name
        HAVING COUNT(*) = 1
           AND MIN(column_name) = 'message_id'
           AND MIN(sub_part) IS NULL
      ) AS dup_check;

    IF dup_matches = 0 THEN
        LEAVE body;
    END IF;

    SET @carlos_drop_bc_idx_ddl = CONCAT(
        'ALTER TABLE `hl7_message` DROP INDEX `', REPLACE(dup_index, '`', '``'), '`');
    PREPARE carlos_drop_bc_idx_stmt FROM @carlos_drop_bc_idx_ddl;
    EXECUTE carlos_drop_bc_idx_stmt;
    DEALLOCATE PREPARE carlos_drop_bc_idx_stmt;
END$$
DELIMITER ;

CALL carlos_drop_hl7_message_dup_1_0_59_95('message_id_2');
CALL carlos_drop_hl7_message_dup_1_0_59_95('message_id');
DROP PROCEDURE carlos_drop_hl7_message_dup_1_0_59_95;
SET @carlos_drop_bc_idx_ddl = NULL;
