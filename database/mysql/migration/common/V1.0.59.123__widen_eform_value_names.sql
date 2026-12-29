-- SPDX-License-Identifier: AGPL-3.0-or-later
-- Copyright (C) 2026 CARLOS Contributors
--
-- V1.0.59.123 — keep the whole field name of an eForm answer (#6913, #6922).
--
-- Answers are read back by field name, for example by an e$last# tag of a later form. The column held
-- 30 characters, and without a strict sql_mode the database cut a longer name without a message: the
-- answer was no longer found, and two names with the same first 30 characters became one.
-- 255 characters is also the longest name that the eForm instance REST API accepts.
--
-- Widening only: no row changes, the indexes stay, and names that were cut before stay cut. The
-- character set, collation, default and comment are kept. A column that is wide enough is left alone,
-- so a replay changes nothing.
-- An adopted OSCAR 19 database can still hold `eform_values` in MyISAM or an older InnoDB row format
-- (Compact/Redundant), where the composite index `(var_name, var_value(30))` overflows the 767/1000-byte
-- key limit once `var_name` widens to VARCHAR(255) (ERROR 1071). Convert to InnoDB DYNAMIC first.
SET @carlos_eform_values_engine_ddl = IFNULL(
    (SELECT IF(ENGINE <> 'InnoDB' OR ROW_FORMAT IN ('Compact', 'Redundant', 'Fixed'),
               'ALTER TABLE `eform_values` ENGINE=InnoDB ROW_FORMAT=DYNAMIC',
               'DO 0')
       FROM information_schema.TABLES
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'eform_values'),
    'DO 0');
PREPARE carlos_eform_values_engine_stmt FROM @carlos_eform_values_engine_ddl;
EXECUTE carlos_eform_values_engine_stmt;
DEALLOCATE PREPARE carlos_eform_values_engine_stmt;
SET @carlos_eform_values_engine_ddl = NULL;

SET @carlos_eform_name_ddl = (
    SELECT CONCAT('ALTER TABLE `eform_values` MODIFY COLUMN `var_name` VARCHAR(255) CHARACTER SET ',
               character_set_name, ' COLLATE ', collation_name,
               IF(is_nullable='YES', ' NULL', ' NOT NULL'),
               IF(column_default IS NULL, '', CONCAT(' DEFAULT ', column_default)),
               ' COMMENT ', QUOTE(column_comment))
      FROM information_schema.columns
     WHERE table_schema=DATABASE() AND table_name='eform_values' AND column_name='var_name'
       AND data_type IN ('varchar', 'char') AND character_maximum_length < 255);
SET @carlos_eform_name_ddl = COALESCE(@carlos_eform_name_ddl, 'DO 0');
PREPARE carlos_eform_name_statement FROM @carlos_eform_name_ddl;
EXECUTE carlos_eform_name_statement;
DEALLOCATE PREPARE carlos_eform_name_statement;
SET @carlos_eform_name_ddl = NULL;
