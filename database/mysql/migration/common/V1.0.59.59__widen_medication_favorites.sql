-- SPDX-License-Identifier: GPL-2.0-or-later
-- Older OSCAR installations can already have wider columns. Collect only required
-- changes before rebuilding the table, preserving its defaults and existing values.
DROP PROCEDURE IF EXISTS carlos_widen_favorite_field_59;
DELIMITER $$
CREATE PROCEDURE carlos_widen_favorite_field_59(
    IN field_name VARCHAR(64), IN required_type VARCHAR(32), IN required_length INT,
    INOUT alterations LONGTEXT)
SQL SECURITY INVOKER
BEGIN
    DECLARE old_type, old_charset, old_collation VARCHAR(64);
    DECLARE old_column_type, old_extra, old_comment TEXT;
    DECLARE old_default LONGTEXT;
    DECLARE nullable VARCHAR(3);
    DECLARE old_length BIGINT;
    DECLARE widen BOOLEAN DEFAULT FALSE;
    DECLARE expression_sql TEXT DEFAULT '';
    DECLARE cursor_pos, escape_pos INT DEFAULT 1;
    DECLARE escaped_char CHAR(1);
    DECLARE no_backslash_escapes BOOLEAN DEFAULT FIND_IN_SET('NO_BACKSLASH_ESCAPES', @@SESSION.sql_mode) > 0;
    SELECT DATA_TYPE, COLUMN_TYPE, CHARACTER_MAXIMUM_LENGTH, CHARACTER_SET_NAME, COLLATION_NAME,
           IS_NULLABLE, COLUMN_DEFAULT, EXTRA, COLUMN_COMMENT
      INTO old_type, old_column_type, old_length, old_charset, old_collation,
           nullable, old_default, old_extra, old_comment
      FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'favorites' AND COLUMN_NAME = field_name;
    IF old_type IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Missing medication favorite column';
    ELSEIF field_name = 'repeat' THEN
        IF old_type NOT IN ('tinyint','smallint','mediumint','int','bigint') THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected favorite repeat type';
        END IF;
        SET widen = old_type IN ('tinyint','smallint','mediumint');
    ELSEIF old_type NOT IN ('char','varchar','tinytext','text','mediumtext','longtext') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected favorite text column type';
    ELSEIF field_name = 'special' THEN
        SET widen = old_type NOT IN ('mediumtext','longtext');
    ELSEIF old_type = 'tinytext' THEN
        -- TEXT limits are bytes. Keep the existing single-byte capacity while accommodating multibyte characters.
        SET widen = 255 < required_length * (SELECT MAXLEN FROM information_schema.CHARACTER_SETS WHERE CHARACTER_SET_NAME = old_charset);
        IF widen THEN SET required_type = 'TEXT'; END IF;
    ELSE
        SET widen = old_length < required_length;
    END IF;
    IF widen THEN
        -- MySQL marks an expression default in EXTRA and returns its SQL in COLUMN_DEFAULT.
        IF COALESCE(old_extra, '') <> '' AND
                (LOCATE('mariadb', LOWER(VERSION())) > 0 OR old_extra <> 'DEFAULT_GENERATED') THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review extra attributes on favorite column before widening';
        END IF;
        IF old_extra = 'DEFAULT_GENERATED' THEN
            -- MySQL escapes the SQL expression once in INFORMATION_SCHEMA. Decode that layer
            -- without evaluating the default, including embedded quotes and literal backslashes.
            decode_expression: LOOP
                SET escape_pos = LOCATE(CHAR(92), old_default, cursor_pos);
                IF escape_pos = 0 THEN
                    SET old_default = CONCAT(expression_sql, SUBSTRING(old_default, cursor_pos));
                    LEAVE decode_expression;
                END IF;
                SET escaped_char = SUBSTRING(old_default, escape_pos + 1, 1);
                SET expression_sql = CONCAT(expression_sql, SUBSTRING(old_default, cursor_pos, escape_pos - cursor_pos),
                    CASE BINARY escaped_char WHEN '0' THEN CHAR(0) WHEN 'n' THEN CHAR(10)
                         WHEN 'r' THEN CHAR(13) WHEN 'Z' THEN CHAR(26) WHEN 'b' THEN CHAR(8)
                         WHEN 't' THEN CHAR(9) ELSE escaped_char END);
                SET cursor_pos = escape_pos + 2;
            END LOOP;
        END IF;
        SET alterations = CONCAT_WS(', ', NULLIF(alterations, ''),
            CONCAT('MODIFY COLUMN ', CHAR(96), field_name, CHAR(96), ' ', required_type,
                IF(old_charset IS NULL, '', CONCAT(' CHARACTER SET ', old_charset, ' COLLATE ', old_collation)),
                IF(field_name = 'repeat' AND old_column_type LIKE '%unsigned%', ' UNSIGNED', ''),
                IF(field_name = 'repeat' AND old_column_type LIKE '%zerofill%', ' ZEROFILL', ''),
                IF(nullable = 'YES', ' NULL', ' NOT NULL'),
                CASE WHEN old_default IS NULL THEN ''
                     WHEN LOCATE('mariadb', LOWER(VERSION())) > 0 THEN CONCAT(' DEFAULT ', old_default)
                     WHEN old_extra = 'DEFAULT_GENERATED' THEN CONCAT(' DEFAULT (', old_default, ')')
                     WHEN required_type IN ('TEXT','MEDIUMTEXT') THEN CONCAT(' DEFAULT (', IF(no_backslash_escapes,
                             CONCAT(CHAR(39), REPLACE(old_default, CHAR(39), CHAR(39,39)), CHAR(39)),
                             QUOTE(old_default)), ')')
                     ELSE CONCAT(' DEFAULT ', IF(no_backslash_escapes,
                             CONCAT(CHAR(39), REPLACE(old_default, CHAR(39), CHAR(39,39)), CHAR(39)),
                             QUOTE(old_default))) END,
                IF(COALESCE(old_comment, '') = '', '', CONCAT(' COMMENT ', IF(no_backslash_escapes,
                        CONCAT(CHAR(39), REPLACE(old_comment, CHAR(39), CHAR(39,39)), CHAR(39)),
                        QUOTE(old_comment))))));
    END IF;
END$$
DELIMITER ;

SET @carlos_favorite_alterations = '';
CALL carlos_widen_favorite_field_59('customName', 'VARCHAR(120)', 120, @carlos_favorite_alterations);
CALL carlos_widen_favorite_field_59('freqcode', 'VARCHAR(120)', 120, @carlos_favorite_alterations);
CALL carlos_widen_favorite_field_59('duration', 'VARCHAR(1024)', 1024, @carlos_favorite_alterations);
CALL carlos_widen_favorite_field_59('quantity', 'VARCHAR(1024)', 1024, @carlos_favorite_alterations);
CALL carlos_widen_favorite_field_59('repeat', 'INT', 0, @carlos_favorite_alterations);
CALL carlos_widen_favorite_field_59('special', 'MEDIUMTEXT', 0, @carlos_favorite_alterations);
CALL carlos_widen_favorite_field_59('unit', 'VARCHAR(50)', 50, @carlos_favorite_alterations);
CALL carlos_widen_favorite_field_59('method', 'VARCHAR(50)', 50, @carlos_favorite_alterations);
CALL carlos_widen_favorite_field_59('route', 'VARCHAR(120)', 120, @carlos_favorite_alterations);
CALL carlos_widen_favorite_field_59('drug_form', 'VARCHAR(120)', 120, @carlos_favorite_alterations);
CALL carlos_widen_favorite_field_59('unitName', 'VARCHAR(50)', 50, @carlos_favorite_alterations);
SET @carlos_favorite_ddl = IF(@carlos_favorite_alterations = '', 'DO 0',
    CONCAT('ALTER TABLE favorites ', @carlos_favorite_alterations));
PREPARE carlos_favorite_stmt FROM @carlos_favorite_ddl;
EXECUTE carlos_favorite_stmt;
DEALLOCATE PREPARE carlos_favorite_stmt;
DROP PROCEDURE carlos_widen_favorite_field_59;
SET @carlos_favorite_alterations = NULL;
SET @carlos_favorite_ddl = NULL;
