-- Keep the original .71 checksum intact for clinics already on that schema.
-- Restricted per-entry detail and clinic SQL inventories can exceed a TEXT column.
ALTER TABLE phone_number_original MODIFY detail LONGTEXT NULL;

-- Match the physical spelling from an adopted schema (including lower-case contact).
DROP PROCEDURE IF EXISTS carlos_contact_engine_711;
DELIMITER $$
CREATE PROCEDURE carlos_contact_engine_711(IN tbl VARCHAR(64))
SQL SECURITY INVOKER
BEGIN
    DECLARE physical VARCHAR(64);
    -- Absent or already InnoDB is normal. A scalar subquery returns NULL without
    -- warning 1329 for those cases and still fails on ambiguous physical names.
    SET physical = (SELECT TABLE_NAME FROM information_schema.TABLES
                     WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = LOWER(tbl)
                       AND TABLE_TYPE = 'BASE TABLE' AND ENGINE <> 'InnoDB');
    IF physical IS NOT NULL THEN
        SET @engine_711 = CONCAT('ALTER TABLE `', REPLACE(physical, '`', '``'), '` ENGINE=InnoDB');
        PREPARE engine_stmt_711 FROM @engine_711;
        EXECUTE engine_stmt_711;
        DEALLOCATE PREPARE engine_stmt_711;
        SET @engine_711 = NULL;
    END IF;
END$$
DELIMITER ;
CALL carlos_contact_engine_711('demographic');
CALL carlos_contact_engine_711('demographicExt');
CALL carlos_contact_engine_711('provider');
CALL carlos_contact_engine_711('property');
CALL carlos_contact_engine_711('clinic');
CALL carlos_contact_engine_711('site');
CALL carlos_contact_engine_711('Contact');
CALL carlos_contact_engine_711('professionalSpecialists');
CALL carlos_contact_engine_711('pharmacyInfo');
CALL carlos_contact_engine_711('billingreferral');
CALL carlos_contact_engine_711('billing_on_3rdPartyAddress');
CALL carlos_contact_engine_711('Institution');
CALL carlos_contact_engine_711('Facility');
CALL carlos_contact_engine_711('program');
DROP PROCEDURE carlos_contact_engine_711;

-- 2. Widen. The stored form is at most 31 characters; the readable form, kept by the
--    history copies and the forms CARLOS fills from a contact field, at most 36.
--    The helper keeps type, character set, collation, nullability, default, comment and
--    a column CHECK, and leaves a column alone when it is missing (a form table exists in
--    one province only), is a text type, or is already wide enough. It never names an
--    ALGORITHM: an InnoDB table widens in place, and a table that cannot is still widened.
DROP PROCEDURE IF EXISTS carlos_widen_phone_711;
-- Routines keep the sql_mode they are created under: strict, so a value is refused rather
-- than cut, and without NO_BACKSLASH_ESCAPES so stored defaults are reparsed as written.
SET @phone_widen_saved_mode = @@SESSION.sql_mode;
SET SESSION sql_mode = 'STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO';
DELIMITER $$
CREATE PROCEDURE carlos_widen_phone_711(IN tbl VARCHAR(64), IN col VARCHAR(64), IN target_width INT)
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
                    WHERE c.TABLE_SCHEMA = DATABASE() AND CAST(c.TABLE_NAME AS BINARY) = CAST(table_name_ AS BINARY) AND c.CONSTRAINT_TYPE = 'CHECK') THEN
        SET problem = CONCAT('Cannot verify column CHECK metadata before widening ', table_name_, '.', column_name_);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = problem;
    END IF;
    -- information_schema can show a four-byte character of a default as '?', while
    -- DEFAULT(column) keeps its bytes. The outer join supplies one row for an empty table.
    IF LOCATE('?', default_) > 0 THEN
        IF LOCATE('mariadb', LOWER(VERSION())) = 0 OR default_ NOT REGEXP '^''([^'']|'''')*''$' THEN
            SET problem = CONCAT('Cannot verify the default expression before widening ', table_name_, '.', column_name_);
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

CALL carlos_widen_phone_711('provider', 'work_phone', 32);
CALL carlos_widen_phone_711('providerArchive', 'work_phone', 40);
CALL carlos_widen_phone_711('site', 'phone', 32);
CALL carlos_widen_phone_711('site', 'fax', 32);
CALL carlos_widen_phone_711('clinic', 'clinic_phone', 32);
CALL carlos_widen_phone_711('Contact', 'residencePhone', 32);
CALL carlos_widen_phone_711('Contact', 'cellPhone', 32);
CALL carlos_widen_phone_711('Contact', 'workPhoneExtension', 10);
CALL carlos_widen_phone_711('Facility', 'contactPhone', 32);
CALL carlos_widen_phone_711('program', 'phone', 32);
CALL carlos_widen_phone_711('program', 'fax', 32);
CALL carlos_widen_phone_711('demographicExt', 'value', 32);
CALL carlos_widen_phone_711('property', 'value', 32);
DROP PROCEDURE carlos_widen_phone_711;
