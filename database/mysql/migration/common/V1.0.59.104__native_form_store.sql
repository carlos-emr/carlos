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

-- Storage of the generic native form engine. docs/native-forms/spec/runtime.md describes the tables.
-- No statement here names a form. Existing form tables are read for their column names only and never changed.

-- CREATE TABLE IF NOT EXISTS would silently accept a site's own table or view of the same name.
DROP PROCEDURE IF EXISTS carlos_check_native_form_store;
DELIMITER $$
CREATE PROCEDURE carlos_check_native_form_store()
SQL SECURITY INVOKER
BEGIN
    IF EXISTS (
        SELECT 1
          FROM (SELECT 'native_form_source' AS name, 'next_id' AS marker
                UNION ALL SELECT 'native_form_release', 'manifest_sha256'
                UNION ALL SELECT 'native_form_instance', 'source_record_id'
                UNION ALL SELECT 'native_form_revision', 'snapshot_sha256'
                UNION ALL SELECT 'native_form_answer', 'answer_state'
                UNION ALL SELECT 'native_form_draft', 'opening_day'
                UNION ALL SELECT 'native_form_delivery', 'delivery_state') expected
          JOIN information_schema.TABLES t
            ON t.TABLE_SCHEMA = DATABASE() AND LOWER(t.TABLE_NAME) = expected.name
          LEFT JOIN information_schema.COLUMNS c
            ON c.TABLE_SCHEMA = DATABASE() AND c.TABLE_NAME = t.TABLE_NAME AND c.COLUMN_NAME = expected.marker
         WHERE t.TABLE_TYPE <> 'BASE TABLE' OR t.ENGINE <> 'InnoDB' OR c.COLUMN_NAME IS NULL
            OR (@@lower_case_table_names = 0 AND BINARY t.TABLE_NAME <> BINARY expected.name)
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review the conflicting native_form_* table or view before migration';
    END IF;
END$$
DELIMITER ;
CALL carlos_check_native_form_store();
DROP PROCEDURE carlos_check_native_form_store;

-- Where historical records are. The site controls it, it survives the removal of every package, and a package can
-- only cite source_key. The JSON columns have the shape of inventory.schema.json.
-- A frozen source is never written again: records continue in native_form_revision from next_id.
CREATE TABLE IF NOT EXISTS native_form_source (
  source_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  label VARCHAR(255) NOT NULL,
  form_names TEXT NOT NULL,
  origin VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  relations TEXT NOT NULL,
  access_policy TEXT NOT NULL,
  counts VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  listed VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  write_mode VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  high_water_id INT,
  next_id INT,
  lastUpdateUser VARCHAR(100) NOT NULL,
  lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (source_key),
  CONSTRAINT ck_native_source_identity CHECK (source_key <> '' AND label <> ''),
  CONSTRAINT ck_native_source_json CHECK (JSON_TYPE(form_names) = 'ARRAY' AND JSON_TYPE(relations) = 'OBJECT'
      AND JSON_TYPE(access_policy) = 'OBJECT' AND JSON_VALUE(relations, '$.record.table') IS NOT NULL),
  CONSTRAINT ck_native_source_codes CHECK (origin IN ('carlos', 'imported', 'archived')
      AND counts IN ('revisions', 'records') AND listed IN ('listed', 'direct', 'suppressed')
      AND write_mode IN ('none', 'append', 'frozen')),
  CONSTRAINT ck_native_source_continuation CHECK (
    (write_mode <> 'frozen' AND high_water_id IS NULL AND next_id IS NULL)
    OR (write_mode = 'frozen' AND high_water_id IS NOT NULL AND next_id IS NOT NULL
        AND high_water_id >= 0 AND next_id > high_water_id))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Every release that saved a record, so that a record keeps its name and its restrictions without its package.
CREATE TABLE IF NOT EXISTS native_form_release (
  release_id INT NOT NULL AUTO_INCREMENT,
  form_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  edition VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  form_release VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  specification VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  language_tag VARCHAR(35) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  label VARCHAR(255) NOT NULL,
  access_policy TEXT NOT NULL,
  manifest_sha256 BINARY(32) NOT NULL,
  lastUpdateUser VARCHAR(100) NOT NULL,
  lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (release_id),
  UNIQUE KEY uq_native_release_manifest (manifest_sha256),
  KEY ix_native_release_form (form_key, release_id),
  CONSTRAINT ck_native_release_identity CHECK (form_key <> '' AND edition <> '' AND form_release <> ''
      AND specification <> '' AND language_tag <> '' AND label <> ''),
  CONSTRAINT ck_native_release_access CHECK (JSON_TYPE(access_policy) = 'OBJECT')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- One record of one patient. source_record_id is the frozen source record that it continues.
CREATE TABLE IF NOT EXISTS native_form_instance (
  instance_id INT NOT NULL AUTO_INCREMENT,
  demographic_no INT NOT NULL,
  form_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  provider_no VARCHAR(32) NOT NULL,
  security_no INT NOT NULL,
  appointment_no INT,
  created_at DATETIME(6) NOT NULL,
  source_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin,
  source_record_id INT,
  lastUpdateUser VARCHAR(100) NOT NULL,
  lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (instance_id),
  UNIQUE KEY uq_native_instance_patient (instance_id, demographic_no),
  UNIQUE KEY uq_native_instance_origin (source_key, source_record_id),
  KEY ix_native_instance_chart (demographic_no, form_key),
  CONSTRAINT fk_native_instance_source FOREIGN KEY (source_key) REFERENCES native_form_source (source_key),
  CONSTRAINT ck_native_instance_identity CHECK (demographic_no > 0 AND form_key <> '' AND provider_no <> ''
      AND security_no > 0 AND (appointment_no IS NULL OR appointment_no > 0)),
  CONSTRAINT ck_native_instance_origin CHECK (source_record_id IS NULL OR (source_key IS NOT NULL AND source_record_id > 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Append only. previous_no makes the numbers of an instance an unbroken chain, so no revision can be skipped or
-- removed from the middle. revision_id is the address of a generic record. A continuation of a frozen source is
-- addressed by source_key and source_record_id, which continue the numbering of that source.
-- recorded_at is the clinic's wall-clock time as the clinician saw it.
CREATE TABLE IF NOT EXISTS native_form_revision (
  revision_id INT NOT NULL AUTO_INCREMENT,
  instance_id INT NOT NULL,
  demographic_no INT NOT NULL,
  revision_no INT NOT NULL,
  previous_no INT,
  source_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin,
  source_record_id INT,
  release_id INT NOT NULL,
  provider_no VARCHAR(32) NOT NULL,
  security_no INT NOT NULL,
  recorded_at DATETIME(6) NOT NULL,
  submission VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  is_complete TINYINT(1) NOT NULL,
  language_tag VARCHAR(35) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  snapshot LONGTEXT NOT NULL,
  snapshot_sha256 BINARY(32) NOT NULL,
  lastUpdateUser VARCHAR(100) NOT NULL,
  lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (revision_id),
  UNIQUE KEY uq_native_revision_number (instance_id, revision_no),
  UNIQUE KEY uq_native_revision_patient (revision_id, demographic_no),
  UNIQUE KEY uq_native_revision_source (source_key, source_record_id),
  KEY ix_native_revision_chart (demographic_no, revision_id),
  KEY ix_native_revision_previous (instance_id, previous_no),
  KEY ix_native_revision_release (release_id),
  CONSTRAINT fk_native_revision_instance FOREIGN KEY (instance_id, demographic_no)
      REFERENCES native_form_instance (instance_id, demographic_no),
  CONSTRAINT fk_native_revision_previous FOREIGN KEY (instance_id, previous_no)
      REFERENCES native_form_revision (instance_id, revision_no),
  CONSTRAINT fk_native_revision_release FOREIGN KEY (release_id) REFERENCES native_form_release (release_id),
  CONSTRAINT fk_native_revision_source FOREIGN KEY (source_key) REFERENCES native_form_source (source_key),
  CONSTRAINT ck_native_revision_chain CHECK ((revision_no = 1 AND previous_no IS NULL)
      OR (revision_no > 1 AND previous_no IS NOT NULL AND previous_no = revision_no - 1)),
  CONSTRAINT ck_native_revision_identity CHECK (demographic_no > 0 AND provider_no <> '' AND security_no > 0
      AND submission <> '' AND language_tag <> '' AND is_complete IN (0, 1)),
  CONSTRAINT ck_native_revision_source CHECK ((source_key IS NULL AND source_record_id IS NULL)
      OR (source_key IS NOT NULL AND source_record_id IS NOT NULL AND source_record_id > 0)),
  CONSTRAINT ck_native_revision_snapshot CHECK (JSON_TYPE(snapshot) = 'OBJECT'
      AND snapshot_sha256 = UNHEX(SHA2(snapshot, 256)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Typed copy of the snapshot for reporting. The snapshot is the clinical record.
-- row_key and ordinal are empty and 0 outside a repeating group.
CREATE TABLE IF NOT EXISTS native_form_answer (
  revision_id INT NOT NULL,
  demographic_no INT NOT NULL,
  link_id VARCHAR(191) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  row_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT '',
  ordinal INT NOT NULL DEFAULT 0,
  answer_state VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  value_text LONGTEXT,
  value_decimal DECIMAL(38,12),
  value_date DATE,
  value_code VARCHAR(255),
  lastUpdateUser VARCHAR(100) NOT NULL,
  lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (revision_id, link_id, row_key),
  KEY ix_native_answer_revision (revision_id, demographic_no),
  KEY ix_native_answer_question (link_id, demographic_no),
  CONSTRAINT fk_native_answer_revision FOREIGN KEY (revision_id, demographic_no)
      REFERENCES native_form_revision (revision_id, demographic_no),
  CONSTRAINT ck_native_answer_row CHECK (link_id <> '' AND ((row_key = '' AND ordinal = 0) OR (row_key <> '' AND ordinal > 0))),
  CONSTRAINT ck_native_answer_state CHECK ((answer_state = 'NULL' AND value_text IS NULL)
      OR (answer_state = 'BLANK' AND value_text IS NOT NULL AND OCTET_LENGTH(value_text) = 0)
      OR (answer_state = 'VALUE' AND value_text IS NOT NULL AND OCTET_LENGTH(value_text) > 0)
      OR (answer_state = 'UNREPRESENTED' AND value_text IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Unsaved work of one user. Never part of the chart. base_source is empty and base_id 0 for a new record.
CREATE TABLE IF NOT EXISTS native_form_draft (
  security_no INT NOT NULL,
  demographic_no INT NOT NULL,
  form_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  base_source VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT '',
  base_id INT NOT NULL DEFAULT 0,
  provider_no VARCHAR(32) NOT NULL,
  base_fingerprint VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin,
  manifest_sha256 BINARY(32) NOT NULL,
  opening_day DATE NOT NULL,
  kept_at DATETIME(6) NOT NULL,
  patch LONGTEXT NOT NULL,
  lastUpdateUser VARCHAR(100) NOT NULL,
  lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (security_no, demographic_no, form_key, base_source, base_id),
  KEY ix_native_draft_patient (demographic_no),
  CONSTRAINT ck_native_draft_identity CHECK (security_no > 0 AND demographic_no > 0 AND form_key <> '' AND provider_no <> ''),
  CONSTRAINT ck_native_draft_base CHECK ((base_source = '' AND base_id = 0 AND base_fingerprint IS NULL)
      OR (base_source <> '' AND base_id > 0 AND base_fingerprint IS NOT NULL)),
  CONSTRAINT ck_native_draft_patch CHECK (JSON_TYPE(patch) = 'OBJECT')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Confirmed operations and work for another system. One row for each receipt and effect, so a repeated request
-- finds its first result. The record is empty when nothing was saved with the operation.
CREATE TABLE IF NOT EXISTS native_form_delivery (
  delivery_id INT NOT NULL AUTO_INCREMENT,
  receipt_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  effect_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  operation VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  demographic_no INT NOT NULL,
  security_no INT NOT NULL,
  provider_no VARCHAR(32) NOT NULL,
  record_source VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin,
  record_id INT,
  delivery_state VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  command_sha256 BINARY(32) NOT NULL,
  payload LONGTEXT,
  result LONGTEXT,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  lastUpdateUser VARCHAR(100) NOT NULL,
  lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (delivery_id),
  UNIQUE KEY uq_native_delivery_effect (receipt_id, effect_key),
  KEY ix_native_delivery_state (delivery_state, delivery_id),
  KEY ix_native_delivery_patient (demographic_no),
  CONSTRAINT ck_native_delivery_identity CHECK (receipt_id <> '' AND effect_key <> '' AND operation <> ''
      AND demographic_no > 0 AND security_no > 0 AND provider_no <> ''),
  CONSTRAINT ck_native_delivery_record CHECK ((record_source IS NULL AND record_id IS NULL)
      OR (record_source IS NOT NULL AND record_source <> '' AND record_id IS NOT NULL AND record_id > 0)),
  CONSTRAINT ck_native_delivery_state CHECK (delivery_state IN ('PENDING', 'SENT', 'ACKNOWLEDGED', 'FAILED')),
  CONSTRAINT ck_native_delivery_content CHECK ((payload IS NULL OR JSON_VALID(payload))
      AND (result IS NULL OR JSON_VALID(result)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Every relation that the chart registers and that has an identifier and a patient column, as history only.
-- A reviewed site inventory adds what a table definition cannot tell. SourceInventory repeats exactly this
-- INSERT after an import has registered more relations.
-- information_schema skips a table that the server is still busy with, such as one of the tables created above
-- (warning 1684, an error in strict mode). The INSERT only adds what is missing, so it is repeated.
DROP PROCEDURE IF EXISTS carlos_seed_native_form_source;
DELIMITER $$
CREATE PROCEDURE carlos_seed_native_form_source()
SQL SECURITY INVOKER
BEGIN
    DECLARE attempts INT DEFAULT 0;
    DECLARE skipped INT DEFAULT 1;
    WHILE skipped DO
        SET skipped = 0;
        BEGIN
            DECLARE CONTINUE HANDLER FOR 1684 SET skipped = 1;
            INSERT INTO native_form_source (source_key, label, form_names, origin, relations, access_policy, counts, listed,
                                            write_mode, lastUpdateUser)
            SELECT found.relation, found.label, found.form_names, 'carlos',
                   JSON_COMPACT(JSON_MERGE_PATCH('{}', JSON_OBJECT('record', JSON_OBJECT('table', found.relation,
                       'id', found.id_column, 'patient', found.patient_column, 'created', found.created_column,
                       'edited', found.edited_column, 'author', found.author_column)))),
                   '{}', 'revisions', 'listed', 'none', 'system'
              FROM (SELECT t.TABLE_NAME AS relation, MIN(e.form_name) AS label,
                           JSON_ARRAYAGG(DISTINCT e.form_name ORDER BY e.form_name) AS form_names,
                           MAX(IF(c.EXTRA LIKE '%auto_increment%', c.COLUMN_NAME, NULL)) AS id_column,
                           MAX(IF(LOWER(c.COLUMN_NAME) = 'demographic_no' AND c.DATA_TYPE IN ('int', 'bigint'), c.COLUMN_NAME, NULL)) AS patient_column,
                           MAX(IF(LOWER(c.COLUMN_NAME) = 'formcreated', c.COLUMN_NAME, NULL)) AS created_column,
                           MAX(IF(LOWER(c.COLUMN_NAME) = 'formedited', c.COLUMN_NAME, NULL)) AS edited_column,
                           MAX(IF(LOWER(c.COLUMN_NAME) = 'provider_no', c.COLUMN_NAME, NULL)) AS author_column
                      FROM encounterForm e
                      JOIN information_schema.TABLES t
                        ON t.TABLE_SCHEMA = DATABASE() AND t.TABLE_TYPE = 'BASE TABLE' AND BINARY t.TABLE_NAME = BINARY e.form_table
                      JOIN information_schema.COLUMNS c ON c.TABLE_SCHEMA = t.TABLE_SCHEMA AND c.TABLE_NAME = t.TABLE_NAME
                     WHERE t.TABLE_NAME NOT LIKE 'native\\_form\\_%' AND e.form_name <> '' AND e.form_table REGEXP '^[A-Za-z][A-Za-z0-9_]{0,63}$'
                     GROUP BY t.TABLE_NAME) found
              LEFT JOIN native_form_source known ON known.source_key = found.relation
             WHERE known.source_key IS NULL AND found.id_column IS NOT NULL AND found.patient_column IS NOT NULL;
        END;
        IF skipped THEN
            SET attempts = attempts + 1;
            IF attempts >= 40 THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Tables are locked by another session; repeat the migration';
            END IF;
            DO SLEEP(0.25);
        END IF;
    END WHILE;
END$$
DELIMITER ;
CALL carlos_seed_native_form_source();
DROP PROCEDURE carlos_seed_native_form_source;
