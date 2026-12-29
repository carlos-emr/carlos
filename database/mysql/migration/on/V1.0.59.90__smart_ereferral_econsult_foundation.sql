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
-- Ontario SMART-on-FHIR v2.0 Authorization Server, OntarioMD Contextual Launch, and
-- Ontario eReferral-eConsult (HL7 FHIR R4 Direct Messaging & SDC eForms) foundation schema
-- (V1.0.59.90).
--
-- Every clinical and administrative table carries UTC DATETIME(3) timestamps and avoids
-- plaintext secrets or raw PHI in operational logs. Plain idempotent DDL and guarded inserts only.

CREATE TABLE IF NOT EXISTS `fhir_smart_client` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `client_id` VARCHAR(128) NOT NULL,
    `display_name` VARCHAR(128) NOT NULL,
    `auth_method` VARCHAR(32) NOT NULL DEFAULT 'private_key_jwt',
    `client_secret_hash` VARCHAR(255) DEFAULT NULL,
    `jwks_uri` VARCHAR(512) DEFAULT NULL,
    `jwks_json` MEDIUMTEXT DEFAULT NULL,
    `redirect_uris_json` TEXT NOT NULL,
    `allowed_scopes` VARCHAR(1024) NOT NULL,
    `enabled` TINYINT(1) NOT NULL DEFAULT 1,
    `created_at` DATETIME(3) NOT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_fhir_smart_client_id` (`client_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `fhir_smart_launch_context` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `launch_token_hash` CHAR(64) NOT NULL,
    `provider_no` VARCHAR(16) NOT NULL,
    `security_no` INT NOT NULL,
    `demographic_no` INT NOT NULL,
    `encounter_id` VARCHAR(64) DEFAULT NULL,
    `service_request_id` VARCHAR(128) DEFAULT NULL,
    `oneid_browser_grant_id` BIGINT DEFAULT NULL,
    `auth_method` VARCHAR(32) NOT NULL,
    `expires_at` DATETIME(3) NOT NULL,
    `consumed_at` DATETIME(3) DEFAULT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_fhir_smart_launch_hash` (`launch_token_hash`),
    KEY `idx_fhir_smart_launch_expires` (`expires_at`),
    KEY `idx_fhir_smart_launch_security` (`security_no`),
    KEY `idx_fhir_smart_launch_oneid` (`oneid_browser_grant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `fhir_smart_authorization` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `grant_id` VARCHAR(64) NOT NULL,
    `client_id` VARCHAR(128) NOT NULL,
    `provider_no` VARCHAR(16) NOT NULL,
    `security_no` INT NOT NULL,
    `demographic_no` INT NOT NULL,
    `encounter_id` VARCHAR(64) DEFAULT NULL,
    `service_request_id` VARCHAR(128) DEFAULT NULL,
    `oneid_browser_grant_id` BIGINT DEFAULT NULL,
    `auth_method` VARCHAR(32) NOT NULL,
    `redirect_uri` VARCHAR(512) NOT NULL,
    `granted_scopes` VARCHAR(1024) NOT NULL,
    `code_hash` CHAR(64) DEFAULT NULL,
    `code_challenge` VARCHAR(128) NOT NULL,
    `code_expires_at` DATETIME(3) DEFAULT NULL,
    `code_consumed_at` DATETIME(3) DEFAULT NULL,
    `access_token_hash` CHAR(64) DEFAULT NULL,
    `access_expires_at` DATETIME(3) DEFAULT NULL,
    `refresh_token_hash` CHAR(64) DEFAULT NULL,
    `refresh_family_id` VARCHAR(64) DEFAULT NULL,
    `refresh_consumed_at` DATETIME(3) DEFAULT NULL,
    `status` VARCHAR(32) NOT NULL,
    `expires_at` DATETIME(3) NOT NULL,
    `revoked_at` DATETIME(3) DEFAULT NULL,
    `revocation_reason` VARCHAR(64) DEFAULT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_fhir_smart_auth_grant` (`grant_id`),
    UNIQUE KEY `uq_fhir_smart_auth_code` (`code_hash`),
    UNIQUE KEY `uq_fhir_smart_auth_access` (`access_token_hash`),
    UNIQUE KEY `uq_fhir_smart_auth_refresh` (`refresh_token_hash`),
    KEY `idx_fhir_smart_auth_security` (`security_no`, `status`),
    KEY `idx_fhir_smart_auth_provider` (`provider_no`, `status`),
    KEY `idx_fhir_smart_auth_oneid` (`oneid_browser_grant_id`, `status`),
    KEY `idx_fhir_smart_auth_family` (`refresh_family_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `fhir_smart_jti_replay` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `client_id` VARCHAR(128) NOT NULL,
    `jti_hash` CHAR(64) NOT NULL,
    `expires_at` DATETIME(3) NOT NULL,
    `created_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_fhir_smart_jti_client_hash` (`client_id`, `jti_hash`),
    KEY `idx_fhir_smart_jti_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `fhir_smart_signing_key` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `kid` VARCHAR(64) NOT NULL,
    `algorithm` VARCHAR(16) NOT NULL DEFAULT 'ES384',
    `public_jwk_json` TEXT NOT NULL,
    `encrypted_private_jwk` TEXT NOT NULL,
    `active` TINYINT(1) NOT NULL DEFAULT 1,
    `created_at` DATETIME(3) NOT NULL,
    `retired_at` DATETIME(3) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_fhir_smart_signing_kid` (`kid`),
    KEY `idx_fhir_smart_signing_active` (`active`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `ereferral_config` (
    `id` INT NOT NULL,
    `enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `smart_enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `direct_messaging_enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `contextual_launch_enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `cwm_analytics_enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `fhir_base_url` VARCHAR(512) DEFAULT NULL,
    `pccg_endpoint_url` VARCHAR(512) DEFAULT NULL,
    `otnhub_launch_url` VARCHAR(512) DEFAULT NULL,
    `allowed_partner_origins` TEXT DEFAULT NULL,
    `connect_timeout_seconds` INT NOT NULL DEFAULT 10,
    `read_timeout_seconds` INT NOT NULL DEFAULT 30,
    `max_retry_attempts` INT NOT NULL DEFAULT 5,
    `access_token_ttl_seconds` INT NOT NULL DEFAULT 900,
    `refresh_token_ttl_seconds` INT NOT NULL DEFAULT 28800,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `ereferral_credential_vault` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `credential_key` VARCHAR(128) NOT NULL,
    `credential_type` VARCHAR(32) NOT NULL,
    `encrypted_value` MEDIUMTEXT NOT NULL,
    `fingerprint_sha256` CHAR(64) DEFAULT NULL,
    `active` TINYINT(1) NOT NULL DEFAULT 1,
    `rotated_at` DATETIME(3) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_ereferral_cred_key` (`credential_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `ereferral_request` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `fhir_service_request_id` VARCHAR(128) NOT NULL,
    `consultation_request_id` INT DEFAULT NULL,
    `demographic_no` INT NOT NULL,
    `provider_no` VARCHAR(16) NOT NULL,
    `workflow_kind` VARCHAR(32) NOT NULL DEFAULT 'EREFERRAL',
    `actor_role` VARCHAR(32) NOT NULL DEFAULT 'REQUESTER',
    `status` VARCHAR(32) NOT NULL DEFAULT 'draft',
    `task_status` VARCHAR(32) DEFAULT NULL,
    `placer_identifier` VARCHAR(128) DEFAULT NULL,
    `central_intake_routing_id` VARCHAR(128) DEFAULT NULL,
    `revoked` TINYINT(1) NOT NULL DEFAULT 0,
    `revoked_at` DATETIME(3) DEFAULT NULL,
    `payload_json` MEDIUMTEXT DEFAULT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_ereferral_req_fhir_id` (`fhir_service_request_id`),
    KEY `idx_ereferral_req_consult` (`consultation_request_id`),
    KEY `idx_ereferral_req_demo` (`demographic_no`, `status`),
    KEY `idx_ereferral_req_provider` (`provider_no`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `ereferral_message_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `message_header_id` VARCHAR(128) NOT NULL,
    `event_code` VARCHAR(64) NOT NULL,
    `direction` VARCHAR(16) NOT NULL,
    `service_request_ref` VARCHAR(128) DEFAULT NULL,
    `correlation_id` VARCHAR(64) NOT NULL,
    `http_status` INT DEFAULT NULL,
    `outcome` VARCHAR(32) NOT NULL,
    `retry_count` INT NOT NULL DEFAULT 0,
    `next_retry_at` DATETIME(3) DEFAULT NULL,
    `dead_lettered` TINYINT(1) NOT NULL DEFAULT 0,
    `error_category` VARCHAR(64) DEFAULT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_ereferral_msg_header` (`message_header_id`),
    KEY `idx_ereferral_msg_sr` (`service_request_ref`),
    KEY `idx_ereferral_msg_retry` (`dead_lettered`, `next_retry_at`),
    KEY `idx_ereferral_msg_corr` (`correlation_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `ereferral_communication` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `fhir_communication_id` VARCHAR(128) NOT NULL,
    `ereferral_request_id` BIGINT NOT NULL,
    `direction` VARCHAR(16) NOT NULL,
    `sender_role` VARCHAR(32) NOT NULL,
    `sent_at` DATETIME(3) NOT NULL,
    `payload_redacted` TINYINT(1) NOT NULL DEFAULT 0,
    `message_text` MEDIUMTEXT DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_ereferral_comm_fhir_id` (`fhir_communication_id`),
    KEY `idx_ereferral_comm_req` (`ereferral_request_id`, `sent_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `ereferral_questionnaire_response` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `fhir_qr_id` VARCHAR(128) NOT NULL,
    `ereferral_request_id` BIGINT NOT NULL,
    `questionnaire_url` VARCHAR(512) NOT NULL,
    `status` VARCHAR(32) NOT NULL,
    `authored_at` DATETIME(3) DEFAULT NULL,
    `response_json` MEDIUMTEXT DEFAULT NULL,
    `narrative_html` MEDIUMTEXT DEFAULT NULL,
    `lastUpdateUser` VARCHAR(16) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_ereferral_qr_fhir_id` (`fhir_qr_id`),
    KEY `idx_ereferral_qr_req` (`ereferral_request_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `ereferral_audit_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `created_at` DATETIME(3) NOT NULL,
    `provider_no` VARCHAR(16) DEFAULT NULL,
    `demographic_no` INT DEFAULT NULL,
    `operation` VARCHAR(64) NOT NULL,
    `actor_role` VARCHAR(32) DEFAULT NULL,
    `client_id` VARCHAR(128) DEFAULT NULL,
    `outcome` VARCHAR(32) NOT NULL,
    `correlation_id` VARCHAR(64) NOT NULL,
    `error_category` VARCHAR(64) DEFAULT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_ereferral_audit_created` (`created_at`),
    KEY `idx_ereferral_audit_demo` (`demographic_no`, `created_at`),
    KEY `idx_ereferral_audit_corr` (`correlation_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Seed singleton default-off configuration row.
INSERT INTO `ereferral_config` (
    `id`, `enabled`, `smart_enabled`, `direct_messaging_enabled`,
    `contextual_launch_enabled`, `cwm_analytics_enabled`,
    `connect_timeout_seconds`, `read_timeout_seconds`, `max_retry_attempts`,
    `access_token_ttl_seconds`, `refresh_token_ttl_seconds`, `lastUpdateDate`
)
SELECT 1, 0, 0, 0, 0, 0, 10, 30, 5, 900, 28800, UTC_TIMESTAMP(3)
WHERE NOT EXISTS (SELECT 1 FROM `ereferral_config` WHERE `id` = 1);

-- Idempotently register Ontario eReferral/eConsult and SMART security objects (description <= 60 chars).
INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_ereferral', 'Ontario eReferral and eConsult clinical access', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_ereferral');

INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_admin.ereferral', 'Ontario eReferral and eConsult configuration and admin', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_admin.ereferral');

INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_admin.smart', 'SMART-on-FHIR v2.0 client and signing key administration', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_admin.smart');

-- Idempotently seed default role privileges.
INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'admin', '_admin.ereferral', 'x', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'admin' AND objectName = '_admin.ereferral'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'admin', '_admin.smart', 'x', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'admin' AND objectName = '_admin.smart'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'admin', '_ereferral', 'r', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'admin' AND objectName = '_ereferral'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'doctor', '_ereferral', 'r', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'doctor' AND objectName = '_ereferral'
);
