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
-- A hospital may use one report number for two different reports of a patient. A report marked as independent is no
-- longer listed as a version of the other. Reports from before keep their grouping: earlier use of the button is not
-- recorded anywhere, so it has to be pressed again.
--
-- INVISIBLE preserves existing SELECT * reports and positional INSERTs, such as those of the demo data.
-- Plain idempotent MariaDB DDL only (no prepared or dynamic SQL).

ALTER TABLE `HRMDocument`
    ADD COLUMN IF NOT EXISTS `independent` TINYINT(1) NOT NULL DEFAULT 0 INVISIBLE;
