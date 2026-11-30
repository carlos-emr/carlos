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
    SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, CHARACTER_SET_NAME, COLLATION_NAME,
           IS_NULLABLE, COLUMN_DEFAULT, EXTRA, COLUMN_COMMENT
      INTO field_type, field_length, field_charset, field_collation,
           nullable, field_default, field_extra, field_comment
      FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'drugs' AND COLUMN_NAME = 'method';
    IF field_type IS NULL OR field_type NOT IN ('char','varchar','tinytext','text','mediumtext','longtext') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review the drugs.method definition before widening';
    ELSEIF field_length < 50 THEN
        IF COALESCE(field_extra, '') <> '' THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review extra attributes on drugs.method before widening';
        END IF;
        SET @carlos_method_ddl = CONCAT('ALTER TABLE drugs MODIFY COLUMN method VARCHAR(50)',
            IF(field_charset IS NULL, '', CONCAT(' CHARACTER SET ', field_charset, ' COLLATE ', field_collation)),
            IF(nullable = 'YES', ' NULL', ' NOT NULL'),
            CASE WHEN field_default IS NULL THEN ''
                 WHEN LOCATE('mariadb', LOWER(VERSION())) > 0 THEN CONCAT(' DEFAULT ', field_default)
                 ELSE CONCAT(' DEFAULT ', QUOTE(field_default)) END,
            IF(COALESCE(field_comment, '') = '', '', CONCAT(' COMMENT ', QUOTE(field_comment))));
        PREPARE carlos_method_stmt FROM @carlos_method_ddl;
        EXECUTE carlos_method_stmt;
        DEALLOCATE PREPARE carlos_method_stmt;
    END IF;
END$$
DELIMITER ;
CALL carlos_widen_prescription_method_61();
DROP PROCEDURE carlos_widen_prescription_method_61;
SET @carlos_method_ddl = NULL;
