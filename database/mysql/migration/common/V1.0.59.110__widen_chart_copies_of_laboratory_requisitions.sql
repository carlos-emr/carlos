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

-- The original requisitions copy names, addresses and postal codes from the chart, and some of their columns are shorter than the
-- column of the chart, so a server without strict mode cut the rest. The laboratory recognizes the patient by this name and answers
-- to this address. A column gets the length of the longest text that its form composes from demographic, provider, clinic and program: a
-- full name is "last name, first name", and the requisition of 2010 writes "MRP: " before the practitioner of the patient, joins the city
-- and the province of the clinic, and takes the address of a program for that of the clinic. A text that was cut before is not repaired:
-- such a record keeps its part, and the chart has the whole text.
--
-- Type, character set, collation, NULL, default and comment of a column stay as the site has them, and a column that is long enough
-- is left alone, so the migration can be repeated. A province lacks some of the tables.
DELIMITER $$
BEGIN NOT ATOMIC
    DECLARE attempts INT DEFAULT 0;
    DECLARE skipped INT DEFAULT 1;
    DECLARE longest BIGINT UNSIGNED DEFAULT @@SESSION.group_concat_max_len;
    DECLARE strict INT DEFAULT @@SESSION.innodb_strict_mode;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        SET SESSION group_concat_max_len = longest, innodb_strict_mode = strict;
        RESIGNAL;
    END;
    -- The changes of one table have more characters than some sites allow here.
    SET SESSION group_concat_max_len = 1048576;
    -- A strict InnoDB refuses to rebuild a table when a row with every column full would not fit into a page. That is so for some of
    -- these tables without this change too, above all in the older row formats; the rows that are stored fit as before. SET STATEMENT
    -- is no way to do it: the server does not put this setting back.
    SET SESSION innodb_strict_mode = OFF;
    -- information_schema leaves out a table that the server is still busy with (warning 1684), so the search is repeated.
    WHILE skipped DO
        SET skipped = 0;
        BEGIN
            DECLARE CONTINUE HANDLER FOR 1684 SET skipped = 1;
            FOR form IN (
                SELECT c.TABLE_NAME AS relation, GROUP_CONCAT('MODIFY COLUMN `', c.COLUMN_NAME, '` ', c.DATA_TYPE, '(', wanted.characters, ') CHARACTER SET ', c.CHARACTER_SET_NAME, ' COLLATE ', c.COLLATION_NAME,
                       IF(c.IS_NULLABLE = 'YES', ' NULL', ' NOT NULL'), IF(c.COLUMN_DEFAULT IS NULL, '', CONCAT(' DEFAULT ', c.COLUMN_DEFAULT)),
                       IF(c.COLUMN_COMMENT = '', '', CONCAT(' COMMENT ', QUOTE(c.COLUMN_COMMENT))) SEPARATOR ', ') AS changes
                  FROM (          SELECT 'formLabReq' AS relation, 'patientName' AS copy, 102 AS characters
                        UNION ALL SELECT 'formLabReq', 'patientAddress', 60
                        UNION ALL SELECT 'formLabReq', 'patientCity', 80
                        UNION ALL SELECT 'formLabReq', 'province', 20
                        UNION ALL SELECT 'formLabReq', 'patientPC', 9
                        UNION ALL SELECT 'formLabReq', 'provName', 62
                        UNION ALL SELECT 'formLabReq', 'reqProvName', 62
                        UNION ALL SELECT 'formLabReq', 'clinicAddress', 60
                        UNION ALL SELECT 'formLabReq', 'clinicCity', 40
                        UNION ALL SELECT 'formLabReq', 'clinicPC', 15
                        UNION ALL SELECT 'formLabReq07', 'patientName', 102
                        UNION ALL SELECT 'formLabReq07', 'patientLastName', 50
                        UNION ALL SELECT 'formLabReq07', 'patientFirstName', 50
                        UNION ALL SELECT 'formLabReq07', 'patientCity', 80
                        UNION ALL SELECT 'formLabReq07', 'provName', 62
                        UNION ALL SELECT 'formLabReq07', 'reqProvName', 62
                        UNION ALL SELECT 'formLabReq07', 'clinicName', 100
                        UNION ALL SELECT 'formLabReq07', 'clinicPC', 15
                        UNION ALL SELECT 'formLabReq10', 'patientName', 102
                        UNION ALL SELECT 'formLabReq10', 'patientLastName', 50
                        UNION ALL SELECT 'formLabReq10', 'patientFirstName', 50
                        UNION ALL SELECT 'formLabReq10', 'patientCity', 80
                        UNION ALL SELECT 'formLabReq10', 'provName', 67
                        UNION ALL SELECT 'formLabReq10', 'reqProvName', 62
                        UNION ALL SELECT 'formLabReq10', 'clinicName', 100
                        UNION ALL SELECT 'formLabReq10', 'clinicAddress', 255
                        UNION ALL SELECT 'formLabReq10', 'clinicCity', 81
                        UNION ALL SELECT 'formLabReq10', 'clinicPC', 15) wanted
                  JOIN information_schema.COLUMNS c ON c.TABLE_NAME = wanted.relation AND c.COLUMN_NAME = wanted.copy
                 WHERE c.TABLE_SCHEMA = DATABASE() AND c.DATA_TYPE IN ('char', 'varchar') AND c.CHARACTER_MAXIMUM_LENGTH < wanted.characters
                 GROUP BY c.TABLE_NAME
            ) DO
                -- Strict mode refuses silent truncation; NO_AUTO_VALUE_ON_ZERO keeps ID=0 rows; ALLOW_INVALID_DATES permits legacy zero dates.
                EXECUTE IMMEDIATE CONCAT('SET STATEMENT sql_mode=''STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO,ALLOW_INVALID_DATES'' FOR ALTER TABLE `', form.relation, '` ', form.changes);
            END FOR;
        END;
        IF skipped THEN
            SET attempts = attempts + 1;
            IF attempts >= 40 THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Tables are locked by another session; repeat the migration';
            END IF;
            DO SLEEP(0.25);
        END IF;
    END WHILE;
    SET SESSION group_concat_max_len = longest, innodb_strict_mode = strict;
END$$
DELIMITER ;
