-- SPDX-License-Identifier: GPL-2.0-or-later
-- V64 uses the same widening rules for Ontario billing. V65 removes the helper.
DROP PROCEDURE IF EXISTS carlos_widen_o19_text_63;
SET @o19_saved_mode = @@SESSION.sql_mode;
SET SESSION sql_mode = 'STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO';
DELIMITER $$
CREATE PROCEDURE carlos_widen_o19_text_63(
    IN tbl VARCHAR(64), IN col VARCHAR(64), IN long_label BOOLEAN, IN apply_change BOOLEAN)
SQL SECURITY INVOKER
widen: BEGIN
    DECLARE kind, charset_name, collation_name_, nullable VARCHAR(64);
    DECLARE width_ BIGINT;
    DECLARE default_ LONGTEXT CHARACTER SET utf8mb4;
    DECLARE check_ LONGTEXT CHARACTER SET utf8mb4;
    DECLARE check_count INT DEFAULT 0;
    DECLARE extra_, comment_ TEXT CHARACTER SET utf8mb4;
    DECLARE problem VARCHAR(128);
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        IF NOT apply_change THEN
            DROP TEMPORARY TABLE IF EXISTS carlos_o19_widen_probe_63;
        END IF;
        RESIGNAL;
    END;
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
    -- LIKE omits foreign keys. Widening either end needs a coordinated change.
    IF EXISTS (SELECT 1 FROM information_schema.KEY_COLUMN_USAGE k
                WHERE k.REFERENCED_TABLE_NAME IS NOT NULL AND
                ((k.TABLE_SCHEMA = DATABASE() AND k.TABLE_NAME = tbl AND k.COLUMN_NAME = col)
                 OR (k.REFERENCED_TABLE_SCHEMA = DATABASE() AND k.REFERENCED_TABLE_NAME = tbl
                     AND k.REFERENCED_COLUMN_NAME = col))) THEN
        SET problem = CONCAT('Review foreign keys before widening ', tbl, '.', col);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    -- MariaDB names an inline check after its column. MODIFY discards it unless
    -- it is repeated. Table-level constraints are retained by the server.
    IF LOCATE('mariadb', LOWER(VERSION())) > 0 THEN
        SELECT COUNT(*), MAX(c.CHECK_CLAUSE) INTO check_count, check_
          FROM information_schema.CHECK_CONSTRAINTS c
         WHERE c.CONSTRAINT_SCHEMA = DATABASE() AND c.TABLE_NAME = tbl
           AND c.LEVEL = 'Column' AND c.CONSTRAINT_NAME = col;
        -- Metadata can replace four-byte characters with '?'. Never install an
        -- ambiguous expression as the clinic's constraint.
        IF check_count > 1 OR (check_count = 1 AND
                (check_ IS NULL OR CHAR_LENGTH(TRIM(check_)) = 0 OR LOCATE('?', check_) > 0)) THEN
            SET problem = CONCAT('Cannot preserve the column CHECK before widening ', tbl, '.', col);
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
        END IF;
    ELSEIF EXISTS (SELECT 1 FROM information_schema.TABLE_CONSTRAINTS c
                    WHERE c.TABLE_SCHEMA = DATABASE() AND c.TABLE_NAME = tbl AND c.CONSTRAINT_TYPE = 'CHECK') THEN
        SET problem = CONCAT('Cannot verify column CHECK metadata before widening ', tbl, '.', col);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    -- COLUMN_COMMENT contains the stored identifier metadata, including literal
    -- punctuation. In contrast, a four-byte data default can be rendered as
    -- '?' by information_schema even though DEFAULT(column) retains its bytes.
    -- The outer join also supplies one row when the table is empty.
    IF LOCATE('?', default_) > 0 THEN
        IF LOCATE('mariadb', LOWER(VERSION())) = 0 OR default_ NOT REGEXP '^''([^'']|'''')*''$' THEN
            SET problem = CONCAT('Cannot verify the default expression before widening ', tbl, '.', col);
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
        END IF;
        SET @o19_text_ddl = CONCAT('SELECT HEX(DEFAULT(t.`', REPLACE(col, '`', '``'),
            '`)) INTO @o19_default_hex FROM (SELECT 1) one_row LEFT JOIN `',
            REPLACE(tbl, '`', '``'), '` t ON FALSE');
        PREPARE o19_widen FROM @o19_text_ddl;
        EXECUTE o19_widen;
        DEALLOCATE PREPARE o19_widen;
        SET default_ = CONCAT('X''', @o19_default_hex, '''');
        SET @o19_default_hex = NULL;
    END IF;
    -- MariaDB supplies the SQL spelling of a default. MySQL supplies the
    -- literal value. Parentheses allow a literal default on MySQL TEXT.
    SET @o19_text_ddl = CONCAT('ALTER TABLE `', IF(apply_change, REPLACE(tbl, '`', '``'), 'carlos_o19_widen_probe_63'),
        '` MODIFY COLUMN `', REPLACE(col, '`', '``'), '` ',
        IF(long_label, 'MEDIUMTEXT', 'VARCHAR(255)'),
        ' CHARACTER SET ', charset_name, ' COLLATE ', collation_name_,
        IF(nullable = 'YES', ' NULL', ' NOT NULL'),
        CASE WHEN default_ IS NULL THEN ''
             WHEN LOCATE('mariadb', LOWER(VERSION())) > 0 THEN CONCAT(' DEFAULT ', default_)
             WHEN long_label THEN CONCAT(' DEFAULT (', QUOTE(default_), ')')
             ELSE CONCAT(' DEFAULT ', QUOTE(default_)) END,
        IF(COALESCE(comment_, '') = '', '', CONCAT(' COMMENT ', QUOTE(comment_))),
        IF(check_ IS NULL, '', CONCAT(' CHECK (', check_, ')')));
    PREPARE o19_widen FROM @o19_text_ddl;
    EXECUTE o19_widen;
    DEALLOCATE PREPARE o19_widen;
    SET @o19_text_ddl = NULL;
END$$
DELIMITER ;
SET SESSION sql_mode = @o19_saved_mode;
SET @o19_saved_mode = NULL;
-- Check every affected definition before the first implicitly committed ALTER.
CREATE TEMPORARY TABLE carlos_o19_widen_probe_63 LIKE hl7TextInfo;
CALL carlos_widen_o19_text_63('hl7TextInfo', 'discipline', TRUE, FALSE);
DROP TEMPORARY TABLE carlos_o19_widen_probe_63;
CREATE TEMPORARY TABLE carlos_o19_widen_probe_63 LIKE measurementMap;
CALL carlos_widen_o19_text_63('measurementMap', 'lab_type', FALSE, FALSE);
DROP TEMPORARY TABLE carlos_o19_widen_probe_63;
CALL carlos_widen_o19_text_63('hl7TextInfo', 'discipline', TRUE, TRUE);
CALL carlos_widen_o19_text_63('measurementMap', 'lab_type', FALSE, TRUE);
