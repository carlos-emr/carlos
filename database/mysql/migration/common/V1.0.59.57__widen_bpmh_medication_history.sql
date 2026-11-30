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
    SELECT DATA_TYPE, CHARACTER_SET_NAME, COLLATION_NAME, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT, EXTRA
      INTO original_type, old_charset, old_collation, nullable, original_default, old_comment, old_extra
      FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'formBPMH' AND COLUMN_NAME = 'drugs';
    IF original_type IS NULL OR original_type NOT IN ('tinyblob', 'blob', 'mediumblob', 'longblob') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review formBPMH.drugs before widening';
    ELSEIF original_type IN ('tinyblob', 'blob') THEN
        IF COALESCE(old_extra, '') <> '' THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review extra attributes on formBPMH.drugs before widening';
        END IF;
        SET @bpmh_widen_ddl = CONCAT('ALTER TABLE formBPMH MODIFY COLUMN drugs MEDIUMBLOB',
            IF(old_charset IS NULL, '', CONCAT(' CHARACTER SET ', old_charset, ' COLLATE ', old_collation)),
            IF(nullable = 'YES', ' NULL', ' NOT NULL'),
            CASE WHEN original_default IS NULL THEN ''
                 WHEN LOCATE('mariadb', LOWER(VERSION())) > 0 THEN CONCAT(' DEFAULT ', original_default)
                 ELSE CONCAT(' DEFAULT (', QUOTE(original_default), ')') END,
            IF(COALESCE(old_comment, '') = '', '', CONCAT(' COMMENT ', QUOTE(old_comment))));
        PREPARE bpmh_widen_stmt FROM @bpmh_widen_ddl;
        EXECUTE bpmh_widen_stmt;
        DEALLOCATE PREPARE bpmh_widen_stmt;
    END IF;
END$$
DELIMITER ;
CALL carlos_widen_bpmh_drugs_57();
DROP PROCEDURE carlos_widen_bpmh_drugs_57;
SET @bpmh_widen_ddl = NULL;
