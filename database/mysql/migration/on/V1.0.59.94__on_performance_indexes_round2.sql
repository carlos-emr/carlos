-- SPDX-License-Identifier: AGPL-3.0-or-later
-- Copyright (C) 2026 CARLOS Contributors
--
-- V1.0.59.94 — performance indexes, second pass (Ontario billing schema).
--
-- Adds composite indexes for Ontario billing header, extension, and item queries
-- and drops strict left-prefix shadow indexes only after confirming covering composites exist.

DROP PROCEDURE IF EXISTS carlos_drop_shadow_index_1_0_59_94;
DELIMITER $$
CREATE PROCEDURE carlos_drop_shadow_index_1_0_59_94(
    IN target_table VARCHAR(64),
    IN shadow_index VARCHAR(64),
    IN covered_column VARCHAR(64))
SQL SECURITY INVOKER
body: BEGIN
    DECLARE shadow_is_non_unique INT DEFAULT 0;
    DECLARE cover_count INT DEFAULT 0;

    SELECT COUNT(*) INTO shadow_is_non_unique
      FROM (
        SELECT index_name
          FROM information_schema.statistics
         WHERE table_schema = DATABASE()
           AND table_name = target_table
           AND index_name = shadow_index
         GROUP BY index_name
        HAVING COUNT(*) = 1
           AND MIN(non_unique) = 1
           AND MIN(column_name) = covered_column
           AND MIN(sub_part) IS NULL
      ) AS candidate;

    IF shadow_is_non_unique = 0 THEN
        LEAVE body;
    END IF;

    SELECT COUNT(DISTINCT index_name) INTO cover_count
      FROM information_schema.statistics
     WHERE table_schema = DATABASE()
       AND table_name = target_table
       AND index_name <> shadow_index
       AND index_type = 'BTREE'
       AND ignored = 'NO'
       AND seq_in_index = 1
       AND column_name = covered_column
       AND sub_part IS NULL;

    IF cover_count = 0 THEN
        LEAVE body;
    END IF;

    SET @carlos_drop_idx_on_ddl = CONCAT(
        'ALTER TABLE `', REPLACE(target_table, '`', '``'),
        '` DROP INDEX `', REPLACE(shadow_index, '`', '``'), '`');
    PREPARE carlos_drop_idx_on_stmt FROM @carlos_drop_idx_on_ddl;
    EXECUTE carlos_drop_idx_on_stmt;
    DEALLOCATE PREPARE carlos_drop_idx_on_stmt;
END$$
DELIMITER ;

-- billing_on_cheader1: provider + billing_date + status reports and billing review lists.
CREATE INDEX IF NOT EXISTS `idx_billing_on_cheader1_prov_date_status` ON `billing_on_cheader1` (`provider_no`, `billing_date`, `status`);
CALL carlos_drop_shadow_index_1_0_59_94('billing_on_cheader1', 'provider_no', 'provider_no');

-- billing_on_ext: invoice key/status lookups, payment linkage, and patient extension queries.
CREATE INDEX IF NOT EXISTS `idx_billing_on_ext_billing_key_status` ON `billing_on_ext` (`billing_no`, `key_val`, `status`);
CALL carlos_drop_shadow_index_1_0_59_94('billing_on_ext', 'billing_no', 'billing_no');
CREATE INDEX IF NOT EXISTS `idx_billing_on_ext_payment_id` ON `billing_on_ext` (`payment_id`);
CREATE INDEX IF NOT EXISTS `idx_billing_on_ext_demographic_no` ON `billing_on_ext` (`demographic_no`);

-- billing_on_item: diagnostic code + service date clinical/billing reports.
CREATE INDEX IF NOT EXISTS `idx_billing_on_item_dx_service_date` ON `billing_on_item` (`dx`, `service_date`);

DROP PROCEDURE carlos_drop_shadow_index_1_0_59_94;
SET @carlos_drop_idx_on_ddl = NULL;
