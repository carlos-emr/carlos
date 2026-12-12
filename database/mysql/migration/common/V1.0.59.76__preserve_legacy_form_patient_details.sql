-- SPDX-License-Identifier: GPL-2.0-or-later
-- These forms snapshot a localized age (including days, weeks or months for
-- infants) and the two 50-character demographic names. Keep existing rows and
-- any wider clinic columns. A combined name also needs the comma and space.
DROP PROCEDURE IF EXISTS carlos_widen_form_76;
DELIMITER $$
CREATE PROCEDURE carlos_widen_form_76(IN tbl VARCHAR(64), IN col VARCHAR(64), IN capacity INT)
SQL SECURITY INVOKER
widen: BEGIN
    DECLARE kind, cs, coll VARCHAR(64);
    DECLARE old_width BIGINT;
    DECLARE plain_nullable BOOLEAN;
    DECLARE problem VARCHAR(160);

    SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, CHARACTER_SET_NAME, COLLATION_NAME,
           IS_NULLABLE = 'YES' AND (COLUMN_DEFAULT IS NULL OR COLUMN_DEFAULT = 'NULL')
           AND EXTRA = '' AND COLUMN_COMMENT = ''
      INTO kind, old_width, cs, coll, plain_nullable
      FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = tbl AND COLUMN_NAME = col;

    IF kind IN ('tinytext','text','mediumtext','longtext')
       OR (kind IN ('char','varchar') AND old_width >= capacity) THEN
        LEAVE widen;
    END IF;
    IF kind IS NULL OR kind NOT IN ('char','varchar') OR NOT COALESCE(plain_nullable, FALSE) THEN
        SET problem = CONCAT('Review the legacy form column before widening ', tbl, '.', col);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;

    -- MariaDB drops an inline CHECK on MODIFY. Refuse a custom definition
    -- before removing its validation. A table-level CHECK survives the change.
    IF EXISTS (SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = tbl
                 AND CONSTRAINT_TYPE = 'CHECK' AND CONSTRAINT_NAME = col) THEN
        SET problem = CONCAT('Review the column CHECK before widening ', tbl, '.', col);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;

    SET @form_ddl = CONCAT('ALTER TABLE `', REPLACE(tbl, '`', '``'), '` MODIFY COLUMN `',
        REPLACE(col, '`', '``'), '` VARCHAR(', capacity, ') CHARACTER SET ', cs,
        ' COLLATE ', coll, ' NULL DEFAULT NULL');
    PREPARE widen_column FROM @form_ddl;
    EXECUTE widen_column;
    DEALLOCATE PREPARE widen_column;
    SET @form_ddl = NULL;
END$$
DELIMITER ;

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
