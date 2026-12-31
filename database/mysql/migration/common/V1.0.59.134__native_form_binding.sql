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
-- An installation with an unrelated object of this name must stop for review.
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
