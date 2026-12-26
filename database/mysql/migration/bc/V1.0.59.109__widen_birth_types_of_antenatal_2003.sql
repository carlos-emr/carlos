-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-only
--
-- This program is free software: you can redistribute it and/or modify
-- it under the terms of the GNU Affero General Public License as
-- published by the Free Software Foundation, version 3 of the License.
--
-- This program is distributed in the hope that it will be useful,
-- but WITHOUT ANY WARRANTY; without even the implied warranty of
-- MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
-- GNU Affero General Public License for more details.
--
-- You should have received a copy of the GNU Affero General Public License
-- along with this program. If not, see <https://www.gnu.org/licenses/>.
--
-- CARLOS EMR Project
-- https://github.com/carlos-emr/carlos

-- The antenatal record of 2003 offers types of an earlier birth in a list of its own, and the longest one has 27 characters. Its columns
-- held 15, so a server without strict mode kept only the beginning, and the way in which the birth ended was lost. The editions of
-- 2007 and 2012 have 30 characters for the same question. A text that was cut before is not repaired: such a record keeps its part.
--
-- Type, character set, collation, NULL, default and comment of a column stay as the site has them, and a column that is long enough
-- is left alone, so the migration can be repeated.
DELIMITER $$
BEGIN NOT ATOMIC
    DECLARE changes TEXT;
    DECLARE attempts INT DEFAULT 0;
    DECLARE skipped INT DEFAULT 1;
    DECLARE longest BIGINT UNSIGNED DEFAULT @@SESSION.group_concat_max_len;
    DECLARE strict INT DEFAULT @@SESSION.innodb_strict_mode;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        SET SESSION group_concat_max_len = longest, innodb_strict_mode = strict;
        RESIGNAL;
    END;
    SET SESSION group_concat_max_len = 1048576;
    SET SESSION innodb_strict_mode = OFF;
    -- information_schema leaves out a table that the server is still busy with (warning 1684), so the search is repeated.
    WHILE skipped DO
        SET skipped = 0;
        BEGIN
            DECLARE CONTINUE HANDLER FOR 1684 SET skipped = 1;
            SELECT GROUP_CONCAT('MODIFY COLUMN `', COLUMN_NAME, '` ', DATA_TYPE, '(30) CHARACTER SET ', CHARACTER_SET_NAME, ' COLLATE ', COLLATION_NAME,
                   IF(IS_NULLABLE = 'YES', ' NULL', ' NOT NULL'), IF(COLUMN_DEFAULT IS NULL, '', CONCAT(' DEFAULT ', COLUMN_DEFAULT)),
                   IF(COLUMN_COMMENT = '', '', CONCAT(' COMMENT ', QUOTE(COLUMN_COMMENT))) SEPARATOR ', ')
              INTO changes
              FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'formBCAR'
               AND COLUMN_NAME IN ('pg1_deliType1', 'pg1_deliType2', 'pg1_deliType3', 'pg1_deliType4', 'pg1_deliType5')
               AND DATA_TYPE IN ('char', 'varchar') AND CHARACTER_MAXIMUM_LENGTH < 30;
        END;
        IF skipped THEN
            SET attempts = attempts + 1;
            IF attempts >= 40 THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The table is locked by another session; repeat the migration';
            END IF;
            DO SLEEP(0.25);
        END IF;
    END WHILE;
    IF changes IS NOT NULL THEN
        -- Strict mode refuses silent truncation; NO_AUTO_VALUE_ON_ZERO keeps ID=0 rows; ALLOW_INVALID_DATES permits legacy zero dates.
        EXECUTE IMMEDIATE CONCAT('SET STATEMENT sql_mode=''STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO,ALLOW_INVALID_DATES'' FOR ALTER TABLE `formBCAR` ', changes);
    END IF;
    SET SESSION group_concat_max_len = longest, innodb_strict_mode = strict;
END$$
DELIMITER ;
