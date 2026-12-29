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
-- Track 2 OntarioMD HRM v4.3, OLIS v4.4, and SMART-on-FHIR / eReferral hardening
-- (V1.0.59.91): adds operational lookup/pruning indexes and widens OLIS continuation_pointer
-- to accommodate longer gateway pagination cursors.
--
-- Plain idempotent MariaDB DDL only (no prepared or dynamic SQL).

-- HRM v4.3 operational and document lookup indexes ([B-13]).
ALTER TABLE `hrm_poll_item`
    ADD INDEX IF NOT EXISTS `idx_hrm_poll_item_file_del` (`remote_filename_sha256`, `remote_deleted`, `outcome`);

ALTER TABLE `HRMDocumentSubClass`
    ADD INDEX IF NOT EXISTS `idx_hrm_doc_subclass_doc` (`hrmDocumentId`);

ALTER TABLE `HRMDocumentComment`
    ADD INDEX IF NOT EXISTS `idx_hrm_doc_comment_doc` (`hrmDocumentId`);

ALTER TABLE `HRMDocument`
    ADD INDEX IF NOT EXISTS `idx_hrm_doc_hash` (`reportHash`),
    ADD INDEX IF NOT EXISTS `idx_hrm_doc_parent` (`parentReport`),
    ADD INDEX IF NOT EXISTS `idx_hrm_doc_received` (`timeReceived`);

-- OLIS v4.4 continuation pointer widening ([C-17]).
ALTER TABLE `olis_provider_poll_state`
    MODIFY COLUMN `continuation_pointer` VARCHAR(1024) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL;

-- SMART-on-FHIR v2.0 & Ontario eReferral cleanup / lookup indexes ([D-34]).
ALTER TABLE `fhir_smart_authorization`
    ADD INDEX IF NOT EXISTS `idx_fhir_smart_auth_expires` (`expires_at`);

ALTER TABLE `fhir_smart_launch_context`
    ADD INDEX IF NOT EXISTS `idx_fhir_smart_launch_provider` (`provider_no`);

ALTER TABLE `ereferral_message_log`
    ADD INDEX IF NOT EXISTS `idx_ereferral_msg_created` (`created_at`);
