-- SPDX-License-Identifier: GPL-2.0-or-later
-- A reviewed BPMH medication list can exceed the 65,535-byte BLOB limit
-- after instructions, patient-reported use and notes have been serialized.
DROP PROCEDURE IF EXISTS carlos_widen_bpmh_drugs_57;
DELIMITER $$
CREATE PROCEDURE carlos_widen_bpmh_drugs_57()
SQL SECURITY INVOKER
BEGIN
    DECLARE original_type, old_charset, old_collation, nullable VARCHAR(64);
    DECLARE original_default, old_comment, old_extra TEXT;
    DECLARE expression_sql TEXT DEFAULT '';
    DECLARE cursor_pos, escape_pos INT DEFAULT 1;
    DECLARE escaped_char CHAR(1);
    DECLARE no_backslash_escapes BOOLEAN DEFAULT FIND_IN_SET('NO_BACKSLASH_ESCAPES', @@SESSION.sql_mode) > 0;
    SELECT DATA_TYPE, CHARACTER_SET_NAME, COLLATION_NAME, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT, EXTRA
      INTO original_type, old_charset, old_collation, nullable, original_default, old_comment, old_extra
      FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'formBPMH' AND COLUMN_NAME = 'drugs';
    IF original_type IS NULL OR original_type NOT IN ('tinyblob', 'blob', 'mediumblob', 'longblob') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review formBPMH.drugs before widening';
    ELSEIF original_type IN ('tinyblob', 'blob') THEN
        -- MySQL marks an expression default in EXTRA and returns its SQL in COLUMN_DEFAULT.
        IF COALESCE(old_extra, '') <> '' AND
                (LOCATE('mariadb', LOWER(VERSION())) > 0 OR old_extra <> 'DEFAULT_GENERATED') THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review extra attributes on formBPMH.drugs before widening';
        END IF;
        IF old_extra = 'DEFAULT_GENERATED' THEN
            -- MySQL escapes the SQL expression once in INFORMATION_SCHEMA. Decode that layer
            -- without evaluating the default, including embedded quotes and literal backslashes.
            decode_expression: LOOP
                SET escape_pos = LOCATE(CHAR(92), original_default, cursor_pos);
                IF escape_pos = 0 THEN
                    SET original_default = CONCAT(expression_sql, SUBSTRING(original_default, cursor_pos));
                    LEAVE decode_expression;
                END IF;
                SET escaped_char = SUBSTRING(original_default, escape_pos + 1, 1);
                SET expression_sql = CONCAT(expression_sql, SUBSTRING(original_default, cursor_pos, escape_pos - cursor_pos),
                    CASE BINARY escaped_char WHEN '0' THEN CHAR(0) WHEN 'n' THEN CHAR(10)
                         WHEN 'r' THEN CHAR(13) WHEN 'Z' THEN CHAR(26) WHEN 'b' THEN CHAR(8)
                         WHEN 't' THEN CHAR(9) ELSE escaped_char END);
                SET cursor_pos = escape_pos + 2;
            END LOOP;
        END IF;
        SET @bpmh_widen_ddl = CONCAT('ALTER TABLE formBPMH MODIFY COLUMN drugs MEDIUMBLOB',
            IF(old_charset IS NULL, '', CONCAT(' CHARACTER SET ', old_charset, ' COLLATE ', old_collation)),
            IF(nullable = 'YES', ' NULL', ' NOT NULL'),
            CASE WHEN original_default IS NULL THEN ''
                 WHEN LOCATE('mariadb', LOWER(VERSION())) > 0 THEN CONCAT(' DEFAULT ', original_default)
                 WHEN old_extra = 'DEFAULT_GENERATED' THEN CONCAT(' DEFAULT (', original_default, ')')
                 ELSE CONCAT(' DEFAULT (CAST(', IF(no_backslash_escapes,
                         CONCAT(CHAR(39), REPLACE(original_default, CHAR(39), CHAR(39,39)), CHAR(39)),
                         QUOTE(original_default)), ' AS BINARY))') END,
            IF(COALESCE(old_comment, '') = '', '', CONCAT(' COMMENT ', IF(no_backslash_escapes,
                    CONCAT(CHAR(39), REPLACE(old_comment, CHAR(39), CHAR(39,39)), CHAR(39)),
                    QUOTE(old_comment)))));
        PREPARE bpmh_widen_stmt FROM @bpmh_widen_ddl;
        EXECUTE bpmh_widen_stmt;
        DEALLOCATE PREPARE bpmh_widen_stmt;
    END IF;
END$$
DELIMITER ;
CALL carlos_widen_bpmh_drugs_57();
DROP PROCEDURE carlos_widen_bpmh_drugs_57;
SET @bpmh_widen_ddl = NULL;
