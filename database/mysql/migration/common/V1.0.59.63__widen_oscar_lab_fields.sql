-- SPDX-License-Identifier: GPL-2.0-or-later
-- V64 uses the same widening rules for Ontario billing. V65 removes the helper.
DROP PROCEDURE IF EXISTS carlos_widen_o19_text_63;
SET @o19_saved_mode = @@SESSION.sql_mode;
SET SESSION sql_mode = 'STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO';
DELIMITER $$
CREATE PROCEDURE carlos_widen_o19_text_63(
    IN tbl VARCHAR(64), IN col VARCHAR(64), IN long_label BOOLEAN)
SQL SECURITY INVOKER
widen: BEGIN
    DECLARE kind, charset_name, collation_name_, nullable VARCHAR(64);
    DECLARE width_ BIGINT;
    DECLARE default_, extra_, comment_ TEXT;
    DECLARE problem VARCHAR(128);
    SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, CHARACTER_SET_NAME, COLLATION_NAME,
           IS_NULLABLE, COLUMN_DEFAULT, EXTRA, COLUMN_COMMENT
      INTO kind, width_, charset_name, collation_name_, nullable, default_, extra_, comment_
      FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = tbl AND COLUMN_NAME = col;
    IF kind IS NULL OR kind NOT IN ('char','varchar','tinytext','text','mediumtext','longtext') THEN
        SET problem = CONCAT('Expected an existing text column for OSCAR import: ', tbl, '.', col);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    IF kind IN ('mediumtext','longtext') OR
            (NOT long_label AND (kind = 'text' OR (kind = 'varchar' AND width_ >= 255))) THEN
        LEAVE widen;
    END IF;
    IF COALESCE(extra_, '') <> '' THEN
        SET problem = CONCAT('Review extra column attributes before widening ', tbl, '.', col);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    -- MariaDB supplies the SQL spelling of a default. MySQL supplies the
    -- literal value. Parentheses allow a literal default on MySQL TEXT.
    SET @o19_text_ddl = CONCAT('ALTER TABLE `', REPLACE(tbl, '`', '``'),
        '` MODIFY COLUMN `', REPLACE(col, '`', '``'), '` ',
        IF(long_label, 'MEDIUMTEXT', 'VARCHAR(255)'),
        ' CHARACTER SET ', charset_name, ' COLLATE ', collation_name_,
        IF(nullable = 'YES', ' NULL', ' NOT NULL'),
        CASE WHEN default_ IS NULL THEN ''
             WHEN LOCATE('mariadb', LOWER(VERSION())) > 0 THEN CONCAT(' DEFAULT ', default_)
             WHEN long_label THEN CONCAT(' DEFAULT (', QUOTE(default_), ')')
             ELSE CONCAT(' DEFAULT ', QUOTE(default_)) END,
        IF(COALESCE(comment_, '') = '', '', CONCAT(' COMMENT ', QUOTE(comment_))));
    PREPARE o19_widen FROM @o19_text_ddl;
    EXECUTE o19_widen;
    DEALLOCATE PREPARE o19_widen;
    SET @o19_text_ddl = NULL;
END$$
DELIMITER ;
SET SESSION sql_mode = @o19_saved_mode;
SET @o19_saved_mode = NULL;
CALL carlos_widen_o19_text_63('hl7TextInfo', 'discipline', TRUE);
CALL carlos_widen_o19_text_63('measurementMap', 'lab_type', FALSE);
