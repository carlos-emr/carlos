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


-- One clinic-wide writer per logical form. Keep the first decision across package removals.
-- Check the whole definition on a retry. Never adopt a site table, a view,
-- or a differently cased name that could hide an existing binding.
DELIMITER $$
BEGIN NOT ATOMIC
    IF NOT EXISTS (SELECT 1 FROM information_schema.TABLES
                    WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'native_form_binding') THEN
        CREATE TABLE native_form_binding (
          form_key VARCHAR(128) NOT NULL,
          backend VARCHAR(16) NOT NULL,
          source_key VARCHAR(128),
          manifest_sha256 BINARY(32) NOT NULL,
          evidence TEXT NOT NULL,
          lastUpdateUser VARCHAR(100) NOT NULL,
          lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
          PRIMARY KEY (form_key),
          CONSTRAINT ck_native_binding_writer CHECK (form_key <> '' AND
            ((backend = 'GENERIC' AND source_key IS NULL)
             OR (backend IN ('MAPPED','CONTINUED') AND source_key IS NOT NULL AND source_key <> ''))),
          CONSTRAINT ck_native_binding_evidence CHECK (JSON_TYPE(evidence) = 'OBJECT')
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
    ELSEIF (
        (SELECT COUNT(*) = 1 AND MIN(BINARY TABLE_NAME = 'native_form_binding'
                AND TABLE_TYPE = 'BASE TABLE' AND ENGINE = 'InnoDB' AND TABLE_COLLATION = 'utf8mb4_bin')
           FROM information_schema.TABLES
          WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'native_form_binding')
        AND (SELECT COUNT(*) = 7 AND SUM(
                BINARY COLUMN_NAME = ELT(ORDINAL_POSITION, 'form_key', 'backend', 'source_key',
                                         'manifest_sha256', 'evidence', 'lastUpdateUser', 'lastUpdateDate')
                AND COLUMN_TYPE = ELT(ORDINAL_POSITION, 'varchar(128)', 'varchar(16)', 'varchar(128)',
                                      'binary(32)', 'text', 'varchar(100)', 'timestamp')
                AND IS_NULLABLE = IF(ORDINAL_POSITION = 3, 'YES', 'NO')
                AND COLLATION_NAME <=> IF(ORDINAL_POSITION IN (4, 7), NULL, 'utf8mb4_bin')
                AND COLUMN_DEFAULT <=> CASE ORDINAL_POSITION WHEN 3 THEN 'NULL' WHEN 7 THEN 'current_timestamp()' END
                AND EXTRA = IF(ORDINAL_POSITION = 7, 'on update current_timestamp()', '')
            ) = 7
            FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'native_form_binding')
        AND (SELECT COUNT(*) = 1 AND MIN(INDEX_NAME = 'PRIMARY' AND COLUMN_NAME = 'form_key' AND SUB_PART IS NULL)
               FROM information_schema.STATISTICS
              WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'native_form_binding')
        AND (SELECT COUNT(*) = 3 FROM information_schema.TABLE_CONSTRAINTS
              WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'native_form_binding')
        AND (SELECT COUNT(*) = 2 AND SUM(
                BINARY REPLACE(CHECK_CLAUSE, '`', '') = CASE CONSTRAINT_NAME
                    WHEN 'ck_native_binding_writer' THEN
                        'form_key <> '''' and (backend = ''GENERIC'' and source_key is null or backend in (''MAPPED'',''CONTINUED'') and source_key is not null and source_key <> '''')'
                    WHEN 'ck_native_binding_evidence' THEN 'json_type(evidence) = ''OBJECT'''
                END
            ) = 2
            FROM information_schema.CHECK_CONSTRAINTS
           WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'native_form_binding')
    ) IS NOT TRUE THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review the conflicting native_form_binding table or view before migration';
    END IF;
END$$
DELIMITER ;
