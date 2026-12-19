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

-- A save receipt and its release pin are one immutable row. Historical rows receive
-- a pin only after explicit, verified import. Never infer an edition on first view.
CREATE TABLE IF NOT EXISTS native_form_ledger (
  native_table VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  demographic_no INT NOT NULL,
  record_id INT NOT NULL,
  form_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  edition VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  manifest_sha256 BINARY(32) NOT NULL,
  origin VARCHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  security_no INT NOT NULL,
  provider_no VARCHAR(32) NOT NULL,
  editor_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
  source_id INT,
  command_sha256 BINARY(32),
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  lastUpdateUser VARCHAR(100) NOT NULL,
  lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (native_table, demographic_no, record_id),
  UNIQUE KEY uq_native_form_editor (editor_id),
  CONSTRAINT ck_native_form_identity CHECK (demographic_no > 0 AND record_id > 0
      AND security_no > 0 AND provider_no <> '' AND native_table <> '' AND form_key <> '' AND edition <> ''),
  CONSTRAINT ck_native_form_origin CHECK (
    (origin = 'MOUNTED' AND editor_id IS NOT NULL AND source_id IS NOT NULL
      AND source_id >= 0 AND command_sha256 IS NOT NULL)
    OR (origin IN ('OSCAR19', 'CARLOS') AND editor_id IS NULL
      AND source_id IS NULL AND command_sha256 IS NULL)
  )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Supplemental notes are distinct from eForms and never alter an imported form.
CREATE TABLE IF NOT EXISTS native_form_note (
  form_class VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  demographic_no INT NOT NULL,
  form_id INT NOT NULL,
  note_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  note_text MEDIUMTEXT NOT NULL,
  lastUpdateUser VARCHAR(100) NOT NULL,
  lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (form_class, demographic_no, form_id, note_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
