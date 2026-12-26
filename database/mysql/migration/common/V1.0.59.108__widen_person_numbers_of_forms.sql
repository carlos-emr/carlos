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

-- A part of a health number, of a practitioner number, of a chart number or of a telephone number is the number of somebody else, or
-- of nobody. The original forms copy these numbers from the chart, and some of their columns are shorter than the longest number
-- there, so a server without strict mode cut it. A number that was cut before is not repaired: such a record keeps its part.
--
-- Type, character set, collation, NULL, default and comment of a column stay as the site has them, and a column that is long enough
-- is left alone, so the migration can be repeated. Two columns that are too short stay as they are. The billing of British Columbia
-- builds claim records of a fixed width from the table wcb, and the import of OSCAR 19 data copies formInvoice only between columns
-- of the same type.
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
    SET SESSION group_concat_max_len = 1048576;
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
                  FROM (          SELECT 'formLabReq' AS relation, 'healthNumber' AS number, 20 AS characters
                        UNION ALL SELECT 'formLabReq', 'version', 3
                        UNION ALL SELECT 'formLabReq', 'practitionerNo', 40
                        UNION ALL SELECT 'formLabReq07', 'healthNumber', 40
                        UNION ALL SELECT 'formLabReq07', 'practitionerNo', 40
                        UNION ALL SELECT 'formLabReq07', 'patientChartNo', 40
                        UNION ALL SELECT 'formLabReq10', 'healthNumber', 40
                        UNION ALL SELECT 'formLabReq10', 'practitionerNo', 40
                        UNION ALL SELECT 'formLabReq10', 'patientChartNo', 40
                        UNION ALL SELECT 'formLabReq10', 'hcType', 20
                        UNION ALL SELECT 'formConsult', 'p_healthcard', 40
                        UNION ALL SELECT 'formConsult', 'cl_phone', 50
                        UNION ALL SELECT 'formCounseling', 'cl_phone', 50) wanted
                  JOIN information_schema.COLUMNS c ON c.TABLE_NAME = wanted.relation AND c.COLUMN_NAME = wanted.number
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
