-- SPDX-License-Identifier: GPL-2.0-or-later
-- Copyright (C) 2026 CARLOS Contributors
--
-- Phone and fax numbers (#7148): room for the stored form and the readable form, and the
-- table that keeps every value the conversion meets as it was. Every statement is
-- conditional, so applying this file twice changes nothing.

-- 1. The conversion rewrites the contact tables and records the originals in one
--    transaction, which needs a transactional engine (the statement of V1.0.59.37).
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('demographic') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('demographicExt') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('provider') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('property') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('clinic') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('site') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('Contact') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('professionalSpecialists') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('pharmacyInfo') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('billingreferral') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('billing_on_3rdPartyAddress') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('Institution') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('Facility') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', CONCAT('ALTER TABLE `', REPLACE(TABLE_NAME, '`', '``'), '` ENGINE=InnoDB')) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND LOWER(TABLE_NAME)=LOWER('program') AND TABLE_TYPE='BASE TABLE'), 'DO 0');
PREPARE phone_engine_stmt FROM @phone_engine_sql;
EXECUTE phone_engine_stmt;
DEALLOCATE PREPARE phone_engine_stmt;
SET @phone_engine_sql = NULL;

-- 2. Widen. The stored form is at most 31 characters; the readable form, kept by the
--    history copies and the forms CARLOS fills from a contact field, at most 36.
--    The helper keeps type, character set, collation, nullability, default, comment and
--    a column CHECK, and leaves a column alone when it is missing (a form table exists in
--    one province only), is a text type, or is already wide enough. It never names an
--    ALGORITHM: an InnoDB table widens in place, and a table that cannot is still widened.
DROP PROCEDURE IF EXISTS carlos_widen_phone_71;
-- Routines keep the sql_mode they are created under: strict, so a value is refused rather
-- than cut, and without NO_BACKSLASH_ESCAPES so stored defaults are reparsed as written.
SET @phone_widen_saved_mode = @@SESSION.sql_mode;
SET SESSION sql_mode = 'STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO';
DELIMITER $$
CREATE PROCEDURE carlos_widen_phone_71(IN tbl VARCHAR(64), IN col VARCHAR(64), IN target_width INT)
SQL SECURITY INVOKER
widen: BEGIN
    DECLARE kind, charset_name, collation_name_, nullable VARCHAR(64);
    DECLARE table_name_, column_name_ VARCHAR(64);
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
      INTO table_name_, column_name_, kind, width_, charset_name, collation_name_, nullable,
           default_, extra_, comment_
      FROM information_schema.COLUMNS c
      JOIN information_schema.TABLES t
        ON t.TABLE_SCHEMA = c.TABLE_SCHEMA
       AND CAST(t.TABLE_NAME AS BINARY) = CAST(c.TABLE_NAME AS BINARY)
     WHERE c.TABLE_SCHEMA = DATABASE() AND LOWER(c.TABLE_NAME) = LOWER(tbl)
       AND t.TABLE_TYPE = 'BASE TABLE' AND LOWER(c.COLUMN_NAME) = LOWER(col);
    IF kind IN ('tinytext', 'text', 'mediumtext', 'longtext') OR
            (kind IN ('char', 'varchar') AND width_ >= target_width) THEN
        LEAVE widen;
    END IF;
    IF kind NOT IN ('char', 'varchar') THEN
        SET problem = CONCAT('Review the column type before widening ', table_name_, '.', column_name_);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    IF COALESCE(extra_, '') <> '' THEN
        SET problem = CONCAT('Review extra column attributes before widening ', table_name_, '.', column_name_);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    -- Widening one end of a foreign key needs a coordinated change.
    IF EXISTS (SELECT 1 FROM information_schema.KEY_COLUMN_USAGE k
                WHERE k.REFERENCED_TABLE_NAME IS NOT NULL AND
                ((k.TABLE_SCHEMA = DATABASE() AND CAST(k.TABLE_NAME AS BINARY) = CAST(table_name_ AS BINARY)
                  AND LOWER(k.COLUMN_NAME) = LOWER(column_name_))
                 OR (k.REFERENCED_TABLE_SCHEMA = DATABASE() AND CAST(k.REFERENCED_TABLE_NAME AS BINARY) = CAST(table_name_ AS BINARY)
                     AND LOWER(k.REFERENCED_COLUMN_NAME) = LOWER(column_name_)))) THEN
        SET problem = CONCAT('Review foreign keys before widening ', table_name_, '.', column_name_);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    -- MariaDB names an inline check after its column, and MODIFY discards it unless it is
    -- repeated. Table-level constraints are kept by the server.
    IF LOCATE('mariadb', LOWER(VERSION())) > 0 THEN
        SELECT COUNT(*), MAX(c.CHECK_CLAUSE) INTO check_count, check_
          FROM information_schema.CHECK_CONSTRAINTS c
         WHERE c.CONSTRAINT_SCHEMA = DATABASE() AND CAST(c.TABLE_NAME AS BINARY) = CAST(table_name_ AS BINARY)
           AND c.LEVEL = 'Column' AND LOWER(c.CONSTRAINT_NAME) = LOWER(column_name_);
        -- Metadata can show a four-byte character as '?'. Never install an ambiguous check.
        IF check_count > 1 OR (check_count = 1 AND
                (check_ IS NULL OR CHAR_LENGTH(TRIM(check_)) = 0 OR LOCATE('?', check_) > 0)) THEN
            SET problem = CONCAT('Cannot preserve the column CHECK before widening ', table_name_, '.', column_name_);
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
        END IF;
    ELSEIF EXISTS (SELECT 1 FROM information_schema.TABLE_CONSTRAINTS c
                    WHERE c.TABLE_SCHEMA = DATABASE() AND CAST(c.TABLE_NAME AS BINARY) = CAST(table_name_ AS BINARY)
                      AND c.CONSTRAINT_TYPE = 'CHECK') THEN
        SET problem = CONCAT('Cannot verify column CHECK metadata before widening ', table_name_, '.', column_name_);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    -- information_schema can show a four-byte character of a default as '?', while
    -- DEFAULT(column) keeps its bytes. The outer join supplies one row for an empty table.
    IF LOCATE('?', default_) > 0 THEN
        IF LOCATE('mariadb', LOWER(VERSION())) = 0 OR default_ NOT REGEXP '^''([^'']|'''')*''$' THEN
            SET problem = CONCAT('Cannot verify the default expression before widening ', tbl, '.', col);
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
        END IF;
        SET @phone_widen_ddl = CONCAT('SELECT HEX(DEFAULT(t.`', REPLACE(column_name_, '`', '``'),
            '`)) INTO @phone_default_hex FROM (SELECT 1) one_row LEFT JOIN `',
            REPLACE(table_name_, '`', '``'), '` t ON FALSE');
        PREPARE phone_widen_stmt FROM @phone_widen_ddl;
        EXECUTE phone_widen_stmt;
        DEALLOCATE PREPARE phone_widen_stmt;
        SET default_ = CONCAT('X''', @phone_default_hex, '''');
        SET @phone_default_hex = NULL;
    END IF;
    -- MariaDB supplies the SQL spelling of a default, MySQL the literal value.
    SET @phone_widen_ddl = CONCAT('ALTER TABLE `', REPLACE(table_name_, '`', '``'),
        '` MODIFY COLUMN `', REPLACE(column_name_, '`', '``'), '` ', UPPER(kind), '(', target_width, ')',
        IF(charset_name IS NULL, '', CONCAT(' CHARACTER SET ', charset_name, ' COLLATE ', collation_name_)),
        IF(nullable = 'YES', ' NULL', ' NOT NULL'),
        CASE WHEN default_ IS NULL THEN ''
             WHEN LOCATE('mariadb', LOWER(VERSION())) > 0 THEN CONCAT(' DEFAULT ', default_)
             ELSE CONCAT(' DEFAULT ', QUOTE(default_)) END,
        IF(COALESCE(comment_, '') = '', '', CONCAT(' COMMENT ', QUOTE(comment_))),
        IF(check_ IS NULL, '', CONCAT(' CHECK (', check_, ')')));
    PREPARE phone_widen_stmt FROM @phone_widen_ddl;
    EXECUTE phone_widen_stmt;
    DEALLOCATE PREPARE phone_widen_stmt;
    SET @phone_widen_ddl = NULL;
END$$
DELIMITER ;
SET SESSION sql_mode = @phone_widen_saved_mode;
SET @phone_widen_saved_mode = NULL;

-- Contact columns: room for the stored form, at most 31 characters (15 digits and a
-- ten-digit extension).
-- Contact.workPhoneExtension keeps its width: it holds the extension's digits alone (1-10).
CALL carlos_widen_phone_71('demographic', 'phone', 32);
CALL carlos_widen_phone_71('demographic', 'phone2', 32);
CALL carlos_widen_phone_71('provider', 'phone', 32);
CALL carlos_widen_phone_71('clinic', 'clinic_fax', 32);
CALL carlos_widen_phone_71('Contact', 'workPhone', 32);
CALL carlos_widen_phone_71('Contact', 'fax', 32);
CALL carlos_widen_phone_71('professionalSpecialists', 'phone', 32);
CALL carlos_widen_phone_71('professionalSpecialists', 'fax', 32);
CALL carlos_widen_phone_71('professionalSpecialists', 'privatePhoneNumber', 32);
CALL carlos_widen_phone_71('professionalSpecialists', 'cellPhoneNumber', 32);
CALL carlos_widen_phone_71('professionalSpecialists', 'pagerNumber', 32);
CALL carlos_widen_phone_71('pharmacyInfo', 'phone1', 32);
CALL carlos_widen_phone_71('pharmacyInfo', 'phone2', 32);
CALL carlos_widen_phone_71('pharmacyInfo', 'fax', 32);
CALL carlos_widen_phone_71('billingreferral', 'phone', 32);
CALL carlos_widen_phone_71('billingreferral', 'fax', 32);
CALL carlos_widen_phone_71('billing_on_3rdPartyAddress', 'telephone', 32);
CALL carlos_widen_phone_71('billing_on_3rdPartyAddress', 'fax', 32);
CALL carlos_widen_phone_71('Institution', 'phone', 32);
CALL carlos_widen_phone_71('Institution', 'fax', 32);

-- History copies and form records CARLOS fills from a contact field: room for the
-- readable form, at most 36 characters.
CALL carlos_widen_phone_71('demographicArchive', 'phone', 40);
CALL carlos_widen_phone_71('demographicArchive', 'phone2', 40);
CALL carlos_widen_phone_71('providerArchive', 'phone', 40);
CALL carlos_widen_phone_71('formBCINR', 'c_phone1', 40);
CALL carlos_widen_phone_71('formBCINR', 'c_phone2', 40);
CALL carlos_widen_phone_71('formBPMH', 'familyDrPhone', 40);
CALL carlos_widen_phone_71('formBPMH', 'familyDrFax', 40);
CALL carlos_widen_phone_71('formConsult', 'cl_phone', 40);
CALL carlos_widen_phone_71('formConsult', 'cl_fax', 40);
CALL carlos_widen_phone_71('formConsult', 'p_phone', 40);
CALL carlos_widen_phone_71('formConsult', 't_phone', 40);
CALL carlos_widen_phone_71('formConsult', 't_fax', 40);
CALL carlos_widen_phone_71('formCounseling', 'cl_phone', 40);
CALL carlos_widen_phone_71('formCounseling', 'cl_fax', 40);
CALL carlos_widen_phone_71('formCounseling', 'p_phone', 40);
CALL carlos_widen_phone_71('formIntakeInfo', 'phone', 40);
CALL carlos_widen_phone_71('formLabReq', 'phoneNumber', 40);
CALL carlos_widen_phone_71('formLabReq07', 'phoneNumber', 40);
CALL carlos_widen_phone_71('formLabReq10', 'phoneNumber', 40);
CALL carlos_widen_phone_71('formMentalHealth', 'c_homePhone', 40);
DROP PROCEDURE carlos_widen_phone_71;

-- 3. The originals: one row per column value a conversion met that was not in the stored
--    form, and one row per run (kind 'run', with '*' for table, field and row). Rows are
--    never edited or deleted. Restricted to the reporting account (carlos_report_grants.sql).
CREATE TABLE IF NOT EXISTS phone_number_original (
    id BIGINT NOT NULL AUTO_INCREMENT,
    run_id BIGINT NULL,
    route VARCHAR(20) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    table_name VARCHAR(64) NOT NULL,
    field_name VARCHAR(64) NOT NULL,
    row_key VARCHAR(191) NOT NULL,
    value_before MEDIUMTEXT NULL,
    value_after MEDIUMTEXT NULL,
    fix CHAR(1) NULL,
    detail TEXT NULL,
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    KEY phone_number_original_run (run_id, table_name, field_name, row_key),
    KEY phone_number_original_field (table_name, field_name, row_key, id),
    KEY phone_number_original_kind (kind, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
