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

-- The installer of OSCAR 19 for British Columbia makes the text columns of five forms as TINYTEXT and TEXT; CARLOS has columns of 1 to 255
-- characters there. The pages of these forms let a clinician type more than CARLOS holds, for example "2.5" hours a day into two
-- characters, and the import of OSCAR 19 data stops at the first text that does not fit. Every such column gets at least the length that it
-- has in OSCAR 19:
--    the newborn records and the chart checklist   MEDIUMTEXT. They have 152 to 219 of these columns, and that many VARCHAR(255) are
--                                                  more than a row of any engine may have (65,535 bytes). TINYTEXT would fit, but holds
--                                                  fewer characters than now when they need three or four bytes.
--    intake information and internet access        VARCHAR(255), and MEDIUMTEXT for the three columns that are TEXT in OSCAR 19. Ontario
--                                                  has these two tables as well and gets the same columns.
-- MEDIUMTEXT also holds a full TEXT of a latin1 database, whose letters can take more bytes here (as in V1.0.59.27). The text columns of these
-- tables have no index, and nothing sorts by them. The original pages read and write MEDIUMTEXT like VARCHAR.
--
-- Character set, collation, NULL, default, comment and place of a column stay as the site has them, a saved text is not changed, and a
-- column that is long enough is left alone, so the migration can be repeated and completes one that was interrupted.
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
    -- A strict InnoDB refuses to rebuild a table when a row with every column full would not fit into a page. Upgrading
    -- COMPACT/REDUNDANT InnoDB tables to ROW_FORMAT=DYNAMIC lets MEDIUMTEXT values store off-page (20-byte pointers instead
    -- of 768-byte inline prefixes) so simultaneous writes across all 152-219 columns never fail with ERROR 1118.
    SET SESSION innodb_strict_mode = OFF;
    -- information_schema leaves out a table that the server is still busy with (warning 1684), so the search is repeated.
    WHILE skipped DO
        SET skipped = 0;
        BEGIN
            DECLARE CONTINUE HANDLER FOR 1684 SET skipped = 1;
            FOR form IN (
                SELECT c.TABLE_NAME AS relation,
                       CONCAT_WS(', ',
                           IF(MAX(t.ENGINE) = 'InnoDB' AND MAX(t.ROW_FORMAT) IN ('Compact', 'Redundant'), 'ROW_FORMAT=DYNAMIC', NULL),
                           GROUP_CONCAT('MODIFY COLUMN `', c.COLUMN_NAME, '` ', wanted.type, ' CHARACTER SET ', c.CHARACTER_SET_NAME, ' COLLATE ', c.COLLATION_NAME,
                               IF(c.IS_NULLABLE = 'YES', ' NULL', ' NOT NULL'), IF(c.COLUMN_DEFAULT IS NULL, '', CONCAT(' DEFAULT ', c.COLUMN_DEFAULT)),
                               IF(c.COLUMN_COMMENT = '', '', CONCAT(' COMMENT ', QUOTE(c.COLUMN_COMMENT))) SEPARATOR ', ')) AS changes
                  -- Without a name: every text column of the table, but not one that the import has added, which keeps the type of its source.
                  FROM (          SELECT 'formBCNewBorn' AS relation, NULL AS name, 'MEDIUMTEXT' AS type
                        UNION ALL SELECT 'formBCNewBorn2008', NULL, 'MEDIUMTEXT'
                        UNION ALL SELECT 'formBCClientChartChecklist', NULL, 'MEDIUMTEXT'
                        UNION ALL SELECT 'formIntakeInfo', 'studyID', 'VARCHAR(255)'
                        UNION ALL SELECT 'formIntakeInfo', 'sex', 'VARCHAR(255)'
                        UNION ALL SELECT 'formIntakeInfo', 'phone', 'VARCHAR(255)'
                        UNION ALL SELECT 'formIntakeInfo', 'contact', 'VARCHAR(255)'
                        UNION ALL SELECT 'formIntakeInfo', 'ethnoCulturalGr', 'MEDIUMTEXT'
                        UNION ALL SELECT 'formIntakeInfo', 'anyHealthPb', 'MEDIUMTEXT'
                        UNION ALL SELECT 'formIntakeInfo', 'howLongSmk', 'VARCHAR(255)'
                        UNION ALL SELECT 'formIntakeInfo', 'didHowLongSmk', 'VARCHAR(255)'
                        UNION ALL SELECT 'formIntakeInfo', 'weight', 'VARCHAR(255)'
                        UNION ALL SELECT 'formIntakeInfo', 'height', 'VARCHAR(255)'
                        UNION ALL SELECT 'formInternetAccess', 'studyID', 'VARCHAR(255)'
                        UNION ALL SELECT 'formInternetAccess', 'internetOtherTx', 'MEDIUMTEXT'
                        UNION ALL SELECT 'formInternetAccess', 'timeDaily', 'VARCHAR(255)'
                        UNION ALL SELECT 'formInternetAccess', 'timeWeekly', 'VARCHAR(255)') wanted
                  JOIN information_schema.COLUMNS c ON c.TABLE_NAME = wanted.relation AND c.COLUMN_NAME = IFNULL(wanted.name, c.COLUMN_NAME)
                  JOIN information_schema.TABLES t ON t.TABLE_SCHEMA = c.TABLE_SCHEMA AND t.TABLE_NAME = c.TABLE_NAME AND t.TABLE_TYPE = 'BASE TABLE'
                 WHERE c.TABLE_SCHEMA = DATABASE()
                   AND (c.DATA_TYPE = 'varchar' OR (c.DATA_TYPE = 'char' AND wanted.type = 'MEDIUMTEXT' AND c.COLUMN_NAME IN ('c_surname', 'c_givenName', 'c_city', 'c_postal', 'c_motherName', 'MothersName', 'c_phyMid')))
                   AND (wanted.type = 'MEDIUMTEXT' OR c.CHARACTER_MAXIMUM_LENGTH < 255)
                   AND LEFT(c.COLUMN_NAME, 16) <> 'import_archived_'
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
