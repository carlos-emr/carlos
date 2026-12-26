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
-- What CARLOS has to keep about an eReferral message to answer its sender correctly:
--
-- * ereferral_request.pending_correction_json / _at: a correction that a clinician has not decided on yet. The
--   referral itself stays as it was until the correction is accepted. Erased with payload_json on revocation.
-- * ereferral_request.task_applied_at: the time of the last status report that was applied, so that an older
--   one that arrives late does not undo it.
-- * ereferral_message_log: a MessageHeader.id is unique only within the stream of one sender (FHIR R4 3.4.1.4),
--   so the key is direction, client, source endpoint and header id. Bundle.id, the focus and the reply decide
--   how a repeated id is answered. The reply is a Task without patient data. Rows CARLOS sends leave the two
--   sender columns empty.
-- * ereferral_communication.earlier_texts_json: the texts an amended message had before. Erased on revocation.
--
-- FHIR ids are case-sensitive, hence utf8mb4_bin for every id a partner chooses.
--
-- Plain idempotent MariaDB DDL only (no prepared or dynamic SQL).

ALTER TABLE `ereferral_request`
    MODIFY COLUMN `fhir_service_request_id` VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    ADD COLUMN IF NOT EXISTS `pending_correction_json` MEDIUMTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL,
    ADD COLUMN IF NOT EXISTS `pending_correction_at` DATETIME(3) DEFAULT NULL,
    ADD COLUMN IF NOT EXISTS `task_applied_at` DATETIME(3) DEFAULT NULL;

ALTER TABLE `ereferral_message_log`
    MODIFY COLUMN `message_header_id` VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    MODIFY COLUMN `service_request_ref` VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin DEFAULT NULL,
    ADD COLUMN IF NOT EXISTS `client_id` VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS `source_endpoint` VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS `bundle_id` VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin DEFAULT NULL,
    ADD COLUMN IF NOT EXISTS `focus_ref` VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin DEFAULT NULL,
    ADD COLUMN IF NOT EXISTS `response_json` MEDIUMTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL,
    ADD UNIQUE INDEX IF NOT EXISTS `uq_ereferral_msg_stream` (`direction`, `client_id`, `source_endpoint`, `message_header_id`),
    DROP INDEX IF EXISTS `uq_ereferral_msg_header`;

ALTER TABLE `ereferral_communication`
    MODIFY COLUMN `fhir_communication_id` VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    ADD COLUMN IF NOT EXISTS `earlier_texts_json` MEDIUMTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL;

ALTER TABLE `ereferral_questionnaire_response`
    MODIFY COLUMN `fhir_qr_id` VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL;

-- Until now a waiting correction was a value of the referral status, which the next message replaced. Give every
-- such referral the status its last Task stands for, and carry the wait over to its own columns when a payload is
-- still stored.
UPDATE `ereferral_request`
SET `pending_correction_json` = CASE WHEN `payload_json` IS NOT NULL THEN `payload_json` ELSE `pending_correction_json` END,
    `pending_correction_at` = CASE WHEN `payload_json` IS NOT NULL THEN `lastUpdateDate` ELSE `pending_correction_at` END,
    `status` = CASE WHEN `task_status` IN ('completed', 'rejected', 'on-hold') THEN `task_status` ELSE 'active' END
WHERE `status` = 'data-correction-pending';
