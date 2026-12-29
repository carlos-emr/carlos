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
-- A password change, a login edit and an unlink release the ONE ID tokens held for one login
-- (security_no). Without an index on that column the update reads every row of the queue, and so
-- waits for whoever has any one of them locked.
--
-- Plain idempotent MariaDB DDL only (no prepared or dynamic SQL).

ALTER TABLE `oneid_token_cleanup_queue`
    ADD INDEX IF NOT EXISTS `idx_oneid_cleanup_security_status` (`security_no`, `access_token_status`);
