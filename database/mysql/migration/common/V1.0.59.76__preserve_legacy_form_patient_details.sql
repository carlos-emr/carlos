-- SPDX-License-Identifier: GPL-2.0-or-later
-- These forms snapshot a localized age (including days, weeks or months for
-- infants) and the two 50-character demographic names. Keep existing rows and
-- any wider clinic columns. A combined name also needs the comma and space.
DROP PROCEDURE IF EXISTS carlos_widen_form_76;
SET @form_widen_saved_mode = @@SESSION.sql_mode;
SET SESSION sql_mode = 'STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO';
DELIMITER $$
CREATE PROCEDURE carlos_widen_form_76(IN tbl VARCHAR(64), IN col VARCHAR(64), IN capacity INT)
SQL SECURITY INVOKER
widen: BEGIN
    DECLARE real_table, real_col, kind, charset_name, collation_name_, nullable VARCHAR(64);
    DECLARE width_ BIGINT;
    DECLARE default_ LONGTEXT CHARACTER SET utf8mb4;
    DECLARE check_ LONGTEXT CHARACTER SET utf8mb4;
    DECLARE check_count INT DEFAULT 0;
    DECLARE extra_, comment_ TEXT CHARACTER SET utf8mb4;
    DECLARE problem VARCHAR(160);

    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS c
                     JOIN information_schema.TABLES t
                       ON t.TABLE_SCHEMA = c.TABLE_SCHEMA
                      AND CAST(t.TABLE_NAME AS BINARY) = CAST(c.TABLE_NAME AS BINARY)
                    WHERE c.TABLE_SCHEMA = DATABASE() AND LOWER(c.TABLE_NAME) = LOWER(tbl)
                      AND t.TABLE_TYPE = 'BASE TABLE' AND LOWER(c.COLUMN_NAME) = LOWER(col)) THEN
        LEAVE widen;
    END IF;
    SELECT c.TABLE_NAME, c.COLUMN_NAME, c.DATA_TYPE, c.CHARACTER_MAXIMUM_LENGTH, c.CHARACTER_SET_NAME,
           c.COLLATION_NAME, c.IS_NULLABLE, c.COLUMN_DEFAULT, c.EXTRA, c.COLUMN_COMMENT
      INTO real_table, real_col, kind, width_, charset_name, collation_name_, nullable,
           default_, extra_, comment_
      FROM information_schema.COLUMNS c
      JOIN information_schema.TABLES t
        ON t.TABLE_SCHEMA = c.TABLE_SCHEMA
       AND CAST(t.TABLE_NAME AS BINARY) = CAST(c.TABLE_NAME AS BINARY)
     WHERE c.TABLE_SCHEMA = DATABASE() AND LOWER(c.TABLE_NAME) = LOWER(tbl)
       AND t.TABLE_TYPE = 'BASE TABLE' AND LOWER(c.COLUMN_NAME) = LOWER(col);
    IF real_table IS NULL THEN
        LEAVE widen;
    END IF;

    IF kind IN ('tinytext', 'text', 'mediumtext', 'longtext')
       OR (kind IN ('char', 'varchar') AND width_ >= capacity) THEN
        LEAVE widen;
    END IF;
    IF kind NOT IN ('char', 'varchar') THEN
        SET problem = CONCAT('Review the legacy form column before widening ', real_table, '.', real_col);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    IF COALESCE(extra_, '') <> '' THEN
        SET problem = CONCAT('Review extra column attributes before widening ', real_table, '.', real_col);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    -- Widening one end of a foreign key needs a coordinated change.
    IF EXISTS (SELECT 1 FROM information_schema.KEY_COLUMN_USAGE k
                WHERE k.REFERENCED_TABLE_NAME IS NOT NULL AND
                ((k.TABLE_SCHEMA = DATABASE() AND CAST(k.TABLE_NAME AS BINARY) = CAST(real_table AS BINARY)
                  AND LOWER(k.COLUMN_NAME) = LOWER(real_col))
                 OR (k.REFERENCED_TABLE_SCHEMA = DATABASE() AND CAST(k.REFERENCED_TABLE_NAME AS BINARY) = CAST(real_table AS BINARY)
                     AND LOWER(k.REFERENCED_COLUMN_NAME) = LOWER(real_col)))) THEN
        SET problem = CONCAT('Review foreign keys before widening ', real_table, '.', real_col);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;

    -- MariaDB names an inline check after its column, and MODIFY discards it unless it is
    -- repeated. Table-level constraints are kept by the server.
    IF LOCATE('mariadb', LOWER(VERSION())) > 0 THEN
        SELECT COUNT(*), MAX(c.CHECK_CLAUSE) INTO check_count, check_
          FROM information_schema.CHECK_CONSTRAINTS c
         WHERE c.CONSTRAINT_SCHEMA = DATABASE() AND CAST(c.TABLE_NAME AS BINARY) = CAST(real_table AS BINARY)
           AND c.LEVEL = 'Column' AND LOWER(c.CONSTRAINT_NAME) = LOWER(real_col);
        -- Metadata can show a four-byte character as '?'. Never install an ambiguous check.
        IF check_count > 1 OR (check_count = 1 AND
                (check_ IS NULL OR CHAR_LENGTH(TRIM(check_)) = 0 OR LOCATE('?', check_) > 0)) THEN
            SET problem = CONCAT('Cannot preserve the column CHECK before widening ', real_table, '.', real_col);
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
        END IF;
    ELSEIF EXISTS (SELECT 1 FROM information_schema.TABLE_CONSTRAINTS c
                    WHERE c.TABLE_SCHEMA = DATABASE() AND CAST(c.TABLE_NAME AS BINARY) = CAST(real_table AS BINARY)
                      AND c.CONSTRAINT_TYPE = 'CHECK') THEN
        SET problem = CONCAT('Cannot verify column CHECK metadata before widening ', real_table, '.', real_col);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;

    -- information_schema can show a four-byte character of a default as '?', while
    -- DEFAULT(column) keeps its bytes. The outer join supplies one row for an empty table.
    IF LOCATE('?', default_) > 0 THEN
        IF LOCATE('mariadb', LOWER(VERSION())) = 0 OR default_ NOT REGEXP '^''([^'']|'''')*''$' THEN
            SET problem = CONCAT('Cannot verify the default expression before widening ', real_table, '.', real_col);
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
        END IF;
        SET @form_ddl = CONCAT('SELECT HEX(DEFAULT(t.`', REPLACE(real_col, '`', '``'),
            '`)) INTO @form_default_hex FROM (SELECT 1) one_row LEFT JOIN `',
            REPLACE(real_table, '`', '``'), '` t ON FALSE');
        PREPARE widen_column FROM @form_ddl;
        EXECUTE widen_column;
        DEALLOCATE PREPARE widen_column;
        SET default_ = CONCAT('X''', @form_default_hex, '''');
        SET @form_default_hex = NULL;
    END IF;

    -- MariaDB supplies the SQL spelling of a default, MySQL the literal value.
    SET @form_ddl = CONCAT('ALTER TABLE `', REPLACE(real_table, '`', '``'),
        '` MODIFY COLUMN `', REPLACE(real_col, '`', '``'), '` VARCHAR(', capacity, ')',
        IF(charset_name IS NULL, '', CONCAT(' CHARACTER SET ', charset_name, ' COLLATE ', collation_name_)),
        IF(nullable = 'YES', ' NULL', ' NOT NULL'),
        CASE WHEN default_ IS NULL THEN ''
             WHEN LOCATE('mariadb', LOWER(VERSION())) > 0 THEN CONCAT(' DEFAULT ', default_)
             ELSE CONCAT(' DEFAULT ', QUOTE(default_)) END,
        IF(COALESCE(comment_, '') = '', '', CONCAT(' COMMENT ', QUOTE(comment_))),
        IF(check_ IS NULL, '', CONCAT(' CHECK (', check_, ')')));
    PREPARE widen_column FROM @form_ddl;
    EXECUTE widen_column;
    DEALLOCATE PREPARE widen_column;
    SET @form_ddl = NULL;
END$$
DELIMITER ;
SET SESSION sql_mode = @form_widen_saved_mode;
SET @form_widen_saved_mode = NULL;

CALL carlos_widen_form_76('formAnnual', 'age', 32);
CALL carlos_widen_form_76('formAnnual', 'pName', 102);
CALL carlos_widen_form_76('formAnnualV2', 'age', 32);
CALL carlos_widen_form_76('formAnnualV2', 'pName', 102);
CALL carlos_widen_form_76('formMMSE', 'age', 32);
CALL carlos_widen_form_76('formMMSE', 'pName', 102);
CALL carlos_widen_form_76('formPeriMenopausal', 'age', 32);
CALL carlos_widen_form_76('formPeriMenopausal', 'pName', 102);
CALL carlos_widen_form_76('formImmunAllergy', 'c_surname', 50);
CALL carlos_widen_form_76('formImmunAllergy', 'c_givenName', 50);
DROP PROCEDURE carlos_widen_form_76;
