-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
--
-- This software is published under the GNU Affero General Public License.
-- This program is free software; you can redistribute it and/or
-- modify it under the terms of the GNU Affero General Public License
-- as published by the Free Software Foundation; version 3
-- of the License, or (at your option) any later version.
--
-- This program is distributed in the hope that it will be useful,
-- but WITHOUT ANY WARRANTY; without even the implied warranty of
-- MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
-- GNU Affero General Public License for more details.
--
-- You should have received a copy of the GNU Affero General Public License
-- along with this program; if not, see <https://www.gnu.org/licenses/>.
--
-- SPDX-License-Identifier: AGPL-3.0-or-later
--
-- CARLOS EMR Project
-- https://github.com/carlos-emr/carlos
--
-- Size and time of a file on the OntarioMD HRM server when it was fetched, so that a file which the hospital replaces
-- under the same name is fetched again. Rows from before stay empty: their files are recognised by name alone.
--
-- Plain idempotent MariaDB DDL only (no prepared or dynamic SQL).

ALTER TABLE `hrm_poll_item`
    ADD COLUMN IF NOT EXISTS `remote_size_bytes` BIGINT DEFAULT NULL,
    ADD COLUMN IF NOT EXISTS `remote_modified_epoch_seconds` BIGINT DEFAULT NULL;
