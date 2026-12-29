-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
--
-- This software is published under the GNU Affero General Public License.
-- This program is free software; you can redistribute it and/or
-- modify it under the terms of the GNU Affero General Public License
-- as published by the Free Software Foundation; either version 3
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
-- OntarioMD Health Report Manager (HRM) v4.3 SFTP transport, encrypted credential vault,
-- cluster lease lock, poll execution audit, and outage alerting tables (V1.0.59.88).
--
-- Every table carries the project's audit columns `lastUpdateUser` and UTC `lastUpdateDate`.
-- No patient health information (names, HINs, DOBs, raw clinical XML, or unhashed filenames)
-- is ever stored in these operational tables.
--
-- Plain idempotent DDL and guarded inserts only (no prepared or dynamic SQL).

CREATE TABLE IF NOT EXISTS `hrm_sftp_config` (
    `id` INT NOT NULL,
    `enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `sftp_host` VARCHAR(255) DEFAULT NULL,
    `sftp_port` INT NOT NULL DEFAULT 22,
    `sftp_username` VARCHAR(128) DEFAULT NULL,
    `remote_directory` VARCHAR(255) NOT NULL DEFAULT 'Test',
    `poll_interval_minutes` INT NOT NULL DEFAULT 30,
    `max_file_size_bytes` INT NOT NULL DEFAULT 26214400,
    `known_hosts_entry` TEXT DEFAULT NULL,
    `host_key_fingerprint` VARCHAR(128) DEFAULT NULL,
    `encrypted_ssh_private_key` MEDIUMTEXT DEFAULT NULL,
    `encrypted_ssh_passphrase` TEXT DEFAULT NULL,
    `encrypted_aes_decryption_key` TEXT DEFAULT NULL,
    `delete_remote_after_commit` TINYINT(1) NOT NULL DEFAULT 1,
    `outage_alert_threshold` INT NOT NULL DEFAULT 3,
    `consecutive_failure_count` INT NOT NULL DEFAULT 0,
    `last_success_at` DATETIME(3) DEFAULT NULL,
    `last_failure_at` DATETIME(3) DEFAULT NULL,
    `last_failure_category` VARCHAR(64) DEFAULT NULL,
    `demo_matching_mode` VARCHAR(16) NOT NULL DEFAULT 'FOUR_WAY',
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `hrm_poll_lock` (
    `lock_name` VARCHAR(64) NOT NULL,
    `owner_node` VARCHAR(128) DEFAULT NULL,
    `acquired_at` DATETIME(3) DEFAULT NULL,
    `expires_at` DATETIME(3) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`lock_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `hrm_poll_run` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `trigger_type` VARCHAR(16) NOT NULL,
    `triggered_by_provider` VARCHAR(16) DEFAULT NULL,
    `started_at` DATETIME(3) NOT NULL,
    `completed_at` DATETIME(3) DEFAULT NULL,
    `status` VARCHAR(24) NOT NULL,
    `files_discovered` INT NOT NULL DEFAULT 0,
    `files_ingested` INT NOT NULL DEFAULT 0,
    `files_duplicate` INT NOT NULL DEFAULT 0,
    `files_failed` INT NOT NULL DEFAULT 0,
    `error_category` VARCHAR(64) DEFAULT NULL,
    `error_summary` VARCHAR(255) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_hrm_poll_run_started` (`started_at`),
    KEY `idx_hrm_poll_run_status` (`status`, `started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `hrm_poll_item` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `poll_run_id` BIGINT NOT NULL,
    `remote_filename_sha256` CHAR(64) NOT NULL,
    `payload_sha256` CHAR(64) DEFAULT NULL,
    `outcome` VARCHAR(32) NOT NULL,
    `hrm_document_id` INT DEFAULT NULL,
    `remote_deleted` TINYINT(1) NOT NULL DEFAULT 0,
    `error_code` VARCHAR(64) DEFAULT NULL,
    `processed_at` DATETIME(3) NOT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_hrm_poll_item_run` (`poll_run_id`),
    KEY `idx_hrm_poll_item_doc` (`hrm_document_id`),
    KEY `idx_hrm_poll_item_outcome` (`outcome`, `processed_at`),
    CONSTRAINT `fk_hrm_poll_item_run` FOREIGN KEY (`poll_run_id`) REFERENCES `hrm_poll_run` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `hrm_alert_event` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `alert_type` VARCHAR(32) NOT NULL,
    `severity` VARCHAR(16) NOT NULL,
    `poll_run_id` BIGINT DEFAULT NULL,
    `message` VARCHAR(255) NOT NULL,
    `acknowledged_by` VARCHAR(16) DEFAULT NULL,
    `acknowledged_at` DATETIME(3) DEFAULT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_hrm_alert_unack` (`acknowledged_at`, `created_at`),
    KEY `idx_hrm_alert_type` (`alert_type`, `created_at`),
    KEY `idx_hrm_alert_run` (`poll_run_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Seed singleton SFTP configuration row (disabled by default).
INSERT INTO `hrm_sftp_config` (
    `id`, `enabled`, `sftp_port`, `remote_directory`, `poll_interval_minutes`,
    `max_file_size_bytes`, `delete_remote_after_commit`, `outage_alert_threshold`,
    `consecutive_failure_count`, `demo_matching_mode`, `lastUpdateDate`
)
SELECT 1, 0, 22, 'Test', 30, 26214400, 1, 3, 0, 'FOUR_WAY', UTC_TIMESTAMP(3)
WHERE NOT EXISTS (SELECT 1 FROM `hrm_sftp_config` WHERE `id` = 1);

-- Seed singleton distributed lease lock row for HRM SFTP polling.
INSERT INTO `hrm_poll_lock` (
    `lock_name`, `owner_node`, `acquired_at`, `expires_at`, `lastUpdateUser`, `lastUpdateDate`
)
SELECT 'HRM_SFTP_POLL', NULL, NULL, NULL, NULL, UTC_TIMESTAMP(3)
WHERE NOT EXISTS (SELECT 1 FROM `hrm_poll_lock` WHERE `lock_name` = 'HRM_SFTP_POLL');
