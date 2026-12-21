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
-- OntarioMD Ontario Laboratories Information System (OLIS) v4.4 dual-transport configuration,
-- encrypted credential vault, cluster lease lock, scheduled polling state/history, PHIPA
-- transaction and consent-override audit logs, operational alerts, and runtime-loaded
-- nomenclature tables (V1.0.59.89).
--
-- Every table carries `lastUpdateUser` and UTC `lastUpdateDate`. Operational tables never store
-- raw PHI (patient names, HINs, DOBs, raw FHIR Bundles, or raw HL7 messages).
-- Plain idempotent DDL and guarded inserts only (no prepared or dynamic SQL).

CREATE TABLE IF NOT EXISTS `olis_config` (
    `id` INT NOT NULL,
    `enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `fhir_enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `hl7_soap_enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `fhir_service_code` VARCHAR(32) NOT NULL DEFAULT 'OLIS',
    `fhir_endpoint_path` VARCHAR(255) NOT NULL DEFAULT '/DiagnosticReport',
    `soap_endpoint_url` VARCHAR(512) DEFAULT NULL,
    `sending_application` VARCHAR(64) DEFAULT NULL,
    `sending_facility` VARCHAR(64) DEFAULT NULL,
    `hic_id` VARCHAR(64) DEFAULT NULL,
    `hic_name` VARCHAR(128) DEFAULT NULL,
    `poll_interval_minutes` INT NOT NULL DEFAULT 30,
    `connect_timeout_seconds` INT NOT NULL DEFAULT 10,
    `read_timeout_seconds` INT NOT NULL DEFAULT 45,
    `max_response_bytes` INT NOT NULL DEFAULT 4194304,
    `outage_alert_threshold` INT NOT NULL DEFAULT 3,
    `consecutive_failure_count` INT NOT NULL DEFAULT 0,
    `encrypted_mtls_keystore` MEDIUMTEXT DEFAULT NULL,
    `encrypted_mtls_password` TEXT DEFAULT NULL,
    `encrypted_wss_keystore` MEDIUMTEXT DEFAULT NULL,
    `encrypted_wss_password` TEXT DEFAULT NULL,
    `encrypted_client_secret` TEXT DEFAULT NULL,
    `truststore_pem` MEDIUMTEXT DEFAULT NULL,
    `pcoi_toolbar_key` VARCHAR(64) NOT NULL DEFAULT 'PCOI_url',
    `fhir_issuer_toolbar_key` VARCHAR(64) NOT NULL DEFAULT 'FHIR_iss',
    `last_success_at` DATETIME(3) DEFAULT NULL,
    `last_failure_at` DATETIME(3) DEFAULT NULL,
    `last_failure_category` VARCHAR(64) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `olis_provider_poll_state` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `scope_type` VARCHAR(24) NOT NULL,
    `provider_no` VARCHAR(16) DEFAULT NULL,
    `license_type` VARCHAR(16) NOT NULL,
    `license_number` VARCHAR(64) NOT NULL,
    `enabled` TINYINT(1) NOT NULL DEFAULT 1,
    `last_poll_timestamp` DATETIME(3) DEFAULT NULL,
    `continuation_pointer` VARCHAR(255) DEFAULT NULL,
    `last_run_status` VARCHAR(24) DEFAULT NULL,
    `last_error_category` VARCHAR(64) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_olis_poll_state_target` (`scope_type`, `license_type`, `license_number`),
    KEY `idx_olis_poll_state_enabled` (`enabled`, `scope_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `olis_poll_lock` (
    `lock_name` VARCHAR(64) NOT NULL,
    `owner_node` VARCHAR(128) DEFAULT NULL,
    `acquired_at` DATETIME(3) DEFAULT NULL,
    `expires_at` DATETIME(3) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`lock_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `olis_poll_run` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `trigger_type` VARCHAR(16) NOT NULL,
    `triggered_by_provider` VARCHAR(16) DEFAULT NULL,
    `started_at` DATETIME(3) NOT NULL,
    `completed_at` DATETIME(3) DEFAULT NULL,
    `status` VARCHAR(24) NOT NULL,
    `targets_polled` INT NOT NULL DEFAULT 0,
    `reports_received` INT NOT NULL DEFAULT 0,
    `reports_ingested` INT NOT NULL DEFAULT 0,
    `reports_duplicate` INT NOT NULL DEFAULT 0,
    `targets_failed` INT NOT NULL DEFAULT 0,
    `error_category` VARCHAR(64) DEFAULT NULL,
    `error_summary` VARCHAR(255) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_olis_poll_run_started` (`started_at`),
    KEY `idx_olis_poll_run_status` (`status`, `started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `olis_transaction_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `created_at` DATETIME(3) NOT NULL,
    `provider_no` VARCHAR(16) NOT NULL,
    `demographic_no` INT DEFAULT NULL,
    `transport` VARCHAR(16) NOT NULL,
    `query_profile` VARCHAR(32) NOT NULL,
    `outcome` VARCHAR(32) NOT NULL,
    `http_status` INT DEFAULT NULL,
    `x_request_id` VARCHAR(64) DEFAULT NULL,
    `x_correlation_id` VARCHAR(128) DEFAULT NULL,
    `x_gtwy_tx_id` VARCHAR(128) DEFAULT NULL,
    `x_lob_tx_id` VARCHAR(128) DEFAULT NULL,
    `consent_block_code` VARCHAR(16) DEFAULT NULL,
    `consent_override_used` TINYINT(1) NOT NULL DEFAULT 0,
    `result_count` INT NOT NULL DEFAULT 0,
    `duration_ms` BIGINT NOT NULL DEFAULT 0,
    `error_category` VARCHAR(64) DEFAULT NULL,
    `diagnostic_code` VARCHAR(64) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_olis_txlog_created` (`created_at`),
    KEY `idx_olis_txlog_demo` (`demographic_no`, `created_at`),
    KEY `idx_olis_txlog_provider` (`provider_no`, `created_at`),
    KEY `idx_olis_txlog_request` (`x_request_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `olis_consent_override_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `created_at` DATETIME(3) NOT NULL,
    `provider_no` VARCHAR(16) NOT NULL,
    `demographic_no` INT NOT NULL,
    `transport` VARCHAR(16) NOT NULL,
    `block_type` VARCHAR(24) NOT NULL,
    `decision` VARCHAR(16) NOT NULL,
    `consent_basis` VARCHAR(24) NOT NULL,
    `reason_text` VARCHAR(500) DEFAULT NULL,
    `pcoi_outcome_code` VARCHAR(64) DEFAULT NULL,
    `cms_hub_topic_hash` CHAR(64) DEFAULT NULL,
    `transaction_log_id` BIGINT DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_olis_override_created` (`created_at`),
    KEY `idx_olis_override_demo` (`demographic_no`, `created_at`),
    KEY `idx_olis_override_tx` (`transaction_log_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `olis_alert_event` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `created_at` DATETIME(3) NOT NULL,
    `alert_type` VARCHAR(32) NOT NULL,
    `severity` VARCHAR(16) NOT NULL,
    `message` VARCHAR(255) NOT NULL,
    `acknowledged` TINYINT(1) NOT NULL DEFAULT 0,
    `acknowledged_by` VARCHAR(16) DEFAULT NULL,
    `acknowledged_at` DATETIME(3) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_olis_alert_unack` (`acknowledged`, `created_at`),
    KEY `idx_olis_alert_type` (`alert_type`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `olis_request_nomenclature` (
    `code` VARCHAR(32) NOT NULL,
    `name` VARCHAR(255) NOT NULL,
    `category` VARCHAR(128) DEFAULT NULL,
    `sort_key` VARCHAR(64) DEFAULT NULL,
    `active` TINYINT(1) NOT NULL DEFAULT 1,
    `nomenclature_version` VARCHAR(64) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`code`),
    KEY `idx_olis_req_nom_active` (`active`, `sort_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `olis_result_nomenclature` (
    `code` VARCHAR(32) NOT NULL,
    `name` VARCHAR(255) NOT NULL,
    `category` VARCHAR(128) DEFAULT NULL,
    `units` VARCHAR(64) DEFAULT NULL,
    `active` TINYINT(1) NOT NULL DEFAULT 1,
    `nomenclature_version` VARCHAR(64) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`code`),
    KEY `idx_olis_res_nom_active` (`active`, `category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Seed singleton OLIS configuration row (disabled by default).
INSERT INTO `olis_config` (
    `id`, `enabled`, `fhir_enabled`, `hl7_soap_enabled`, `fhir_service_code`,
    `fhir_endpoint_path`, `poll_interval_minutes`, `connect_timeout_seconds`,
    `read_timeout_seconds`, `max_response_bytes`, `outage_alert_threshold`,
    `consecutive_failure_count`, `pcoi_toolbar_key`, `fhir_issuer_toolbar_key`,
    `lastUpdateDate`
)
SELECT 1, 0, 0, 0, 'OLIS', '/DiagnosticReport', 30, 10, 45, 4194304, 3, 0,
       'PCOI_url', 'FHIR_iss', UTC_TIMESTAMP(3)
WHERE NOT EXISTS (SELECT 1 FROM `olis_config` WHERE `id` = 1);

-- Seed singleton distributed lease lock row for OLIS HL7 polling.
INSERT INTO `olis_poll_lock` (
    `lock_name`, `owner_node`, `acquired_at`, `expires_at`, `lastUpdateUser`, `lastUpdateDate`
)
SELECT 'OLIS_HL7_POLL', NULL, NULL, NULL, NULL, UTC_TIMESTAMP(3)
WHERE NOT EXISTS (SELECT 1 FROM `olis_poll_lock` WHERE `lock_name` = 'OLIS_HL7_POLL');

-- Idempotently register OLIS clinical and administrative security objects.
INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_olis', 'Ontario Laboratories Information System (OLIS) clinical query access', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_olis');

INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_admin.olis', 'OntarioMD OLIS configuration, credential vault, polling, and nomenclature admin', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_admin.olis');

-- Idempotently seed default role privileges for OLIS.
INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'admin', '_admin.olis', 'x', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'admin' AND objectName = '_admin.olis'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'admin', '_olis', 'r', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'admin' AND objectName = '_olis'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'doctor', '_olis', 'r', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'doctor' AND objectName = '_olis'
);
