-- SPDX-License-Identifier: AGPL-3.0-or-later
-- Copyright (C) 2026 CARLOS Contributors
--
-- V1.0.59.96 — keep the whole field name of an eForm answer (#6913, #6922).
--
-- Answers are read back by field name, for example by an e$last# tag of a later form. The column held
-- 30 characters, and without a strict sql_mode the database cut a longer name without a message: the
-- answer was no longer found, and two names with the same first 30 characters became one.
-- 255 characters is also the longest name that the eForm instance REST API accepts.
--
-- Widening only: no row changes, the indexes stay, and names that were cut before stay cut. The
-- character set, collation, default and comment are kept. A column that is wide enough is left alone,
-- so a replay changes nothing.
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
