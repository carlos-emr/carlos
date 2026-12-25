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
-- An OLIS answer with embedded reports is often larger than 4 MiB, the former default of
-- olis_config.max_response_bytes. The new default is 10 MiB. A clinic that chose a value of its own keeps it.
--
-- olis_provider_poll_state.continuation_pointer: OLIS accepts a page pointer for ten minutes only, so polling no
-- longer keeps one between two runs, and one that is still stored is of no use.
--
-- Plain idempotent MariaDB SQL only (no prepared or dynamic SQL).

ALTER TABLE `olis_config`
    MODIFY COLUMN `max_response_bytes` INT NOT NULL DEFAULT 10485760;

UPDATE `olis_config`
SET `max_response_bytes` = 10485760
WHERE `max_response_bytes` = 4194304;

UPDATE `olis_provider_poll_state`
SET `continuation_pointer` = NULL
WHERE `continuation_pointer` IS NOT NULL;
