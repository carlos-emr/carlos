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

-- Original forms copy the name and the address of the patient from the chart, and the names of the clinic and of clinicians from their
-- records. Some of these columns are shorter than what the form writes: 30 characters for a surname that has 50 in the chart, or 60 to
-- 80 for "last name, first name". So a hyphenated name was cut by a server without strict mode and refused by a strict one. They get the
-- length of the longest text that the form writes:
--    50, 80, 9 and 100  surname or given names, city and postal code of the chart, name of the clinic
--    62 and 102         "last name, first name" of a clinician and of the patient; 175 has the alias of the patient in brackets as well
--    61                 first name and last name of a clinician, also when it comes from the list that the form opens
--    65 and 69          "Dr.", first name and last name of a clinician and of a specialist; 255 is the address of the specialist
--    174                street, city, province and postal code of the patient in one line
--    202                "last name,first name" of a contact in the health care team
-- A text that was cut before is not repaired: such a record keeps its part.
--
-- Type, character set, collation, NULL, default, comment and place of a column stay as the site has them, and a column that is long
-- enough is left alone, so the migration can be repeated and completes one that was interrupted. A province lacks some of the tables.
-- formInvoice and formRourke2017 stay as they are, because the import of OSCAR 19 data copies them only between columns of the same
-- type. So does wcb, whose columns have the width of the claim.
DELIMITER $$
BEGIN NOT ATOMIC
    DECLARE attempts INT DEFAULT 0;
    DECLARE skipped INT DEFAULT 1;
    DECLARE longest INT UNSIGNED DEFAULT @@SESSION.group_concat_max_len;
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
                  FROM (          SELECT 'formBCAR' AS relation, 'c_surname' AS copy, 50 AS characters
                        UNION ALL SELECT 'formBCAR', 'c_givenName', 50
                        UNION ALL SELECT 'formBCAR', 'c_city', 80
                        UNION ALL SELECT 'formBCAR', 'c_postal', 9
                        UNION ALL SELECT 'formBCAR2007', 'c_surname', 50
                        UNION ALL SELECT 'formBCAR2007', 'c_givenName', 50
                        UNION ALL SELECT 'formBCAR2007', 'c_city', 80
                        UNION ALL SELECT 'formBCAR2007', 'c_postal', 9
                        UNION ALL SELECT 'formBCAR2012', 'c_surname', 50
                        UNION ALL SELECT 'formBCAR2012', 'c_givenName', 50
                        UNION ALL SELECT 'formBCAR2012', 'c_city', 80
                        UNION ALL SELECT 'formBCAR2012', 'c_postal', 9
                        UNION ALL SELECT 'formBCBirthSumMo', 'c_surname', 50
                        UNION ALL SELECT 'formBCBirthSumMo', 'c_givenName', 50
                        UNION ALL SELECT 'formBCBirthSumMo', 'c_city', 80
                        UNION ALL SELECT 'formBCBirthSumMo', 'c_postal', 9
                        UNION ALL SELECT 'formBCBirthSumMo2008', 'c_surname', 50
                        UNION ALL SELECT 'formBCBirthSumMo2008', 'c_givenName', 50
                        UNION ALL SELECT 'formBCBirthSumMo2008', 'c_city', 80
                        UNION ALL SELECT 'formBCBirthSumMo2008', 'c_postal', 9
                        UNION ALL SELECT 'formBCNewBorn', 'c_surname', 50
                        UNION ALL SELECT 'formBCNewBorn', 'c_givenName', 50
                        UNION ALL SELECT 'formBCNewBorn', 'c_city', 80
                        UNION ALL SELECT 'formBCNewBorn', 'c_postal', 9
                        UNION ALL SELECT 'formBCNewBorn2008', 'c_city', 80
                        UNION ALL SELECT 'formBCClientChartChecklist', 'c_surname', 50
                        UNION ALL SELECT 'formBCClientChartChecklist', 'c_givenName', 50
                        UNION ALL SELECT 'formRhImmuneGlobulin', 'motherSurname', 50
                        UNION ALL SELECT 'formRhImmuneGlobulin', 'motherFirstname', 50
                        UNION ALL SELECT 'formRhImmuneGlobulin', 'motherCity', 80
                        UNION ALL SELECT 'formMentalHealth', 'c_address', 174
                        UNION ALL SELECT 'formAdfV2', 'c_patientname', 102
                        UNION ALL SELECT 'formAlpha', 'pName', 102
                        UNION ALL SELECT 'formBCAR', 'pg1_moName', 102
                        UNION ALL SELECT 'formBCAR2007', 'pg1_moName', 102
                        UNION ALL SELECT 'formBCAR2012', 'pg1_moName', 102
                        UNION ALL SELECT 'formBCNewBorn', 'c_motherName', 102
                        UNION ALL SELECT 'formBCNewBorn2008', 'MothersName', 102
                        UNION ALL SELECT 'formConsult', 'p_name', 102
                        UNION ALL SELECT 'formDischargeSummary', 'clientName', 102
                        UNION ALL SELECT 'formGrowth0_36', 'patientName', 102
                        UNION ALL SELECT 'formMentalHealth', 'c_pName', 102
                        UNION ALL SELECT 'formMentalHealthForm1', 'clientName', 102
                        UNION ALL SELECT 'formMentalHealthForm14', 'clientName', 102
                        UNION ALL SELECT 'formRourke2006', 'c_pName', 102
                        UNION ALL SELECT 'formchf', 'pName', 102
                        UNION ALL SELECT 'formCounseling', 'p_name', 175
                        UNION ALL SELECT 'formRourke2009', 'c_pName', 175
                        UNION ALL SELECT 'formConsult', 'cl_name', 100
                        UNION ALL SELECT 'formCounseling', 'cl_name', 100
                        UNION ALL SELECT 'formConsult', 'doc_name', 65
                        UNION ALL SELECT 'formConsult', 't_name', 69
                        UNION ALL SELECT 'formConsult', 't_address1', 255
                        UNION ALL SELECT 'formBCAR', 'pg1_priCare', 61
                        UNION ALL SELECT 'formBCAR', 'c_phyMid', 61
                        UNION ALL SELECT 'formBCAR2007', 'pg1_priCare', 61
                        UNION ALL SELECT 'formBCAR2012', 'pg1_priCare', 61
                        UNION ALL SELECT 'formBCBirthSumMo', 'c_phyMid', 61
                        UNION ALL SELECT 'formBCBirthSumMo2008', 'c_phyMid', 61
                        UNION ALL SELECT 'formBCNewBorn', 'c_phyMid', 61
                        UNION ALL SELECT 'formCounseling', 'doc_name', 61
                        UNION ALL SELECT 'formDischargeSummary', 'providerName', 62
                        UNION ALL SELECT 'formMentalHealth', 'c_referredBy', 62
                        UNION ALL SELECT 'formBPMH', 'familyDrName', 202) wanted
                  JOIN information_schema.COLUMNS c ON c.TABLE_NAME = wanted.relation AND c.COLUMN_NAME = wanted.copy
                 WHERE c.TABLE_SCHEMA = DATABASE() AND c.DATA_TYPE IN ('char', 'varchar') AND c.CHARACTER_MAXIMUM_LENGTH < wanted.characters
                 GROUP BY c.TABLE_NAME
            ) DO
                -- A strict server refuses every ALTER of a table that has a zero date as a default or holds an impossible one.
                EXECUTE IMMEDIATE CONCAT('SET STATEMENT sql_mode=''ALLOW_INVALID_DATES'' FOR ALTER TABLE `', form.relation, '` ', form.changes);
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
