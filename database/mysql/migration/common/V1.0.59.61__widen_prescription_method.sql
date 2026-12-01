-- SPDX-License-Identifier: GPL-2.0-or-later
-- Issued prescriptions must retain the same administration methods as favorites.
DROP PROCEDURE IF EXISTS carlos_widen_prescription_method_61;
DELIMITER $$
CREATE PROCEDURE carlos_widen_prescription_method_61()
SQL SECURITY INVOKER
BEGIN
    DECLARE field_type, field_charset, field_collation, nullable VARCHAR(64);
    DECLARE field_length BIGINT;
    DECLARE field_default, field_extra, field_comment TEXT;
    DECLARE expression_sql TEXT DEFAULT '';
    DECLARE cursor_pos, escape_pos INT DEFAULT 1;
    DECLARE escaped_char CHAR(1);
    DECLARE no_backslash_escapes BOOLEAN DEFAULT FIND_IN_SET('NO_BACKSLASH_ESCAPES', @@SESSION.sql_mode) > 0;
    SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, CHARACTER_SET_NAME, COLLATION_NAME,
           IS_NULLABLE, COLUMN_DEFAULT, EXTRA, COLUMN_COMMENT
      INTO field_type, field_length, field_charset, field_collation,
           nullable, field_default, field_extra, field_comment
      FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'drugs' AND COLUMN_NAME = 'method';
    IF field_type IS NULL OR field_type NOT IN ('char','varchar','tinytext','text','mediumtext','longtext') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review the drugs.method definition before widening';
    ELSEIF field_length < 50 THEN
        -- MySQL marks an expression default in EXTRA and returns its SQL in COLUMN_DEFAULT.
        IF COALESCE(field_extra, '') <> '' AND
                (LOCATE('mariadb', LOWER(VERSION())) > 0 OR field_extra <> 'DEFAULT_GENERATED') THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review extra attributes on drugs.method before widening';
        END IF;
        IF field_extra = 'DEFAULT_GENERATED' THEN
            -- MySQL escapes the SQL expression once in INFORMATION_SCHEMA. Decode that layer
            -- without evaluating the default, including embedded quotes and literal backslashes.
            decode_expression: LOOP
                SET escape_pos = LOCATE(CHAR(92), field_default, cursor_pos);
                IF escape_pos = 0 THEN
                    SET field_default = CONCAT(expression_sql, SUBSTRING(field_default, cursor_pos));
                    LEAVE decode_expression;
                END IF;
                SET escaped_char = SUBSTRING(field_default, escape_pos + 1, 1);
                SET expression_sql = CONCAT(expression_sql, SUBSTRING(field_default, cursor_pos, escape_pos - cursor_pos),
                    CASE BINARY escaped_char WHEN '0' THEN CHAR(0) WHEN 'n' THEN CHAR(10)
                         WHEN 'r' THEN CHAR(13) WHEN 'Z' THEN CHAR(26) WHEN 'b' THEN CHAR(8)
                         WHEN 't' THEN CHAR(9) ELSE escaped_char END);
                SET cursor_pos = escape_pos + 2;
            END LOOP;
        END IF;
        SET @carlos_method_ddl = CONCAT('ALTER TABLE drugs MODIFY COLUMN method VARCHAR(50)',
            IF(field_charset IS NULL, '', CONCAT(' CHARACTER SET ', field_charset, ' COLLATE ', field_collation)),
            IF(nullable = 'YES', ' NULL', ' NOT NULL'),
            CASE WHEN field_default IS NULL THEN ''
                 WHEN LOCATE('mariadb', LOWER(VERSION())) > 0 THEN CONCAT(' DEFAULT ', field_default)
                 WHEN field_extra = 'DEFAULT_GENERATED' THEN CONCAT(' DEFAULT (', field_default, ')')
                 ELSE CONCAT(' DEFAULT ', IF(no_backslash_escapes,
                         CONCAT(CHAR(39), REPLACE(field_default, CHAR(39), CHAR(39,39)), CHAR(39)),
                         QUOTE(field_default))) END,
            IF(COALESCE(field_comment, '') = '', '', CONCAT(' COMMENT ', IF(no_backslash_escapes,
                    CONCAT(CHAR(39), REPLACE(field_comment, CHAR(39), CHAR(39,39)), CHAR(39)),
                    QUOTE(field_comment)))));
        PREPARE carlos_method_stmt FROM @carlos_method_ddl;
        EXECUTE carlos_method_stmt;
        DEALLOCATE PREPARE carlos_method_stmt;
    END IF;
END$$
DELIMITER ;
CALL carlos_widen_prescription_method_61();
DROP PROCEDURE carlos_widen_prescription_method_61;
SET @carlos_method_ddl = NULL;
