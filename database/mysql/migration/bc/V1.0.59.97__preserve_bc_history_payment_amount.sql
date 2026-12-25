-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
-- A payment or adjustment can be the complete nine-character claim amount, and a debit or refund has a minus sign.
-- The packaged server cuts longer text without an error, which leaves the balance wrong by cents.
-- Preserve local wider columns, character set, collation, nullability and default.
SET @bc_payment_previous_sql_mode = @@SESSION.sql_mode;
SET SESSION sql_mode = 'STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO';
SET @bc_payment_widen_sql = (
    SELECT IF(CHARACTER_MAXIMUM_LENGTH >= 10, 'DO 0',
        CONCAT('ALTER TABLE `billing_history` MODIFY COLUMN `amount_received` VARCHAR(10) CHARACTER SET ',
            CHARACTER_SET_NAME, ' COLLATE ', COLLATION_NAME,
            IF(IS_NULLABLE = 'YES', ' NULL', ' NOT NULL'),
            IF(COLUMN_DEFAULT IS NULL, '', CONCAT(' DEFAULT ', COLUMN_DEFAULT)),
            ' COMMENT ', QUOTE(COLUMN_COMMENT)))
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'billing_history' AND COLUMN_NAME = 'amount_received'
        AND DATA_TYPE IN ('char', 'varchar', 'tinytext', 'text', 'mediumtext', 'longtext') AND EXTRA = ''
);
-- Missing or incompatible local definitions refuse migration rather than losing payment data.
PREPARE bc_payment_widen FROM @bc_payment_widen_sql;
EXECUTE bc_payment_widen;
DEALLOCATE PREPARE bc_payment_widen;
SET SESSION sql_mode = @bc_payment_previous_sql_mode;
