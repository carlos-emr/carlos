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

-- The history of a chart asks every form relation for one patient. Most of them have no index for that and are read completely.
--
-- The relations come from native_form_source, suppressed ones as well because an installed form can list them again, and from
-- the form tables that a reviewed inventory can still register. A name is used only when this database has exactly that base
-- table and that column. Views and missing tables are left out. A relation that already has an index starting with the patient
-- column, whatever its name, gets no second one. No row changes: adding an index does not fire ON UPDATE CURRENT_TIMESTAMP.
--
-- Duration, measured on MariaDB 11.8: 3 to 6 seconds for a province with nearly empty tables. One table with 60,000 rows and
-- 1,227 columns took 17.6 seconds as InnoDB and 12.2 seconds as MyISAM. Other sessions wrote to it meanwhile, and the slowest of
-- these writes waited 0.2 seconds.
--
-- The answers and the notes of the engine are tables of CARLOS itself. An export asks them for one patient too, and no key of
-- theirs starts with the patient. InnoDB adds their primary key, so the rows also come in the order of the export.
ALTER TABLE native_form_answer ADD INDEX IF NOT EXISTS idx_native_form_patient (demographic_no);
ALTER TABLE native_form_note ADD INDEX IF NOT EXISTS idx_native_form_patient (demographic_no);

DROP PROCEDURE IF EXISTS carlos_index_form_patients;
DELIMITER $$
CREATE PROCEDURE carlos_index_form_patients()
SQL SECURITY INVOKER
BEGIN
    DECLARE attempts INT DEFAULT 0;
    DECLARE skipped INT DEFAULT 1;
    DECLARE refused TEXT DEFAULT NULL;
    -- information_schema leaves out a table that the server is still busy with (warning 1684), so the search is repeated.
    WHILE skipped DO
        SET skipped = 0, refused = NULL;
        BEGIN
            DECLARE CONTINUE HANDLER FOR 1684 SET skipped = 1;
            FOR form IN (
                SELECT DISTINCT c.TABLE_NAME AS relation, c.COLUMN_NAME AS patient
                  FROM (SELECT TABLE_NAME, COLUMN_NAME FROM information_schema.COLUMNS
                         WHERE TABLE_SCHEMA = DATABASE() GROUP BY TABLE_NAME, COLUMN_NAME) c
                  JOIN (SELECT TABLE_NAME FROM information_schema.TABLES
                         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' GROUP BY TABLE_NAME) t ON BINARY t.TABLE_NAME = BINARY c.TABLE_NAME
                  LEFT JOIN native_form_source s ON BINARY JSON_VALUE(s.relations, '$.record.table') = BINARY c.TABLE_NAME
                                                AND BINARY JSON_VALUE(s.relations, '$.record.patient') = BINARY c.COLUMN_NAME
                  LEFT JOIN (SELECT TABLE_NAME, COLUMN_NAME FROM information_schema.STATISTICS
                              WHERE TABLE_SCHEMA = DATABASE() AND SEQ_IN_INDEX = 1 AND INDEX_TYPE = 'BTREE' AND IGNORED = 'NO' AND SUB_PART IS NULL
                              GROUP BY TABLE_NAME, COLUMN_NAME) known ON BINARY known.TABLE_NAME = BINARY c.TABLE_NAME AND BINARY known.COLUMN_NAME = BINARY c.COLUMN_NAME
                 WHERE known.TABLE_NAME IS NULL
                   AND (s.source_key IS NOT NULL OR (LOWER(c.TABLE_NAME) LIKE 'form%' AND LOWER(c.COLUMN_NAME) = 'demographic_no'))
                 ORDER BY c.TABLE_NAME
            ) DO
                BEGIN
                    -- A customized relation can have reached a limit of the server or use the name for something else. The chart
                    -- still works without the index, so the upgrade goes on and the warning names what the site has to look at.
                    DECLARE CONTINUE HANDLER FOR 1061, 1069, 1071, 1118, 1709 SET refused = CONCAT_WS(', ', refused, form.relation);
                    -- A strict server refuses every ALTER of a table that has a zero date as a default or holds an impossible one.
                    EXECUTE IMMEDIATE CONCAT('SET STATEMENT sql_mode=''ALLOW_INVALID_DATES'' FOR ALTER TABLE `', REPLACE(form.relation, '`', '``'), '` ADD INDEX idx_native_form_patient (`', REPLACE(form.patient, '`', '``'), '`)');
                END;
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
    IF refused IS NOT NULL THEN
        SET refused = LEFT(CONCAT('Review the indexes of these form tables, the patient column has none: ', refused), 128);
        SIGNAL SQLSTATE '01000' SET MESSAGE_TEXT = refused;
    END IF;
END$$
DELIMITER ;
CALL carlos_index_form_patients();
DROP PROCEDURE carlos_index_form_patients;
