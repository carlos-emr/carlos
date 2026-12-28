-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-or-later
--
-- Ontario ONE ID Identity & Shared ONE Access Provider Gateway Foundation (V1.0.59.86).
--
-- Creates 12 dedicated Ontario operational/security tables without altering the columns or rows of
-- `security` or `provider` (only the storage engine of an adopted `security` table is converted),
-- and idempotently seeds the 4 non-inheriting ONE ID security objects and default role grants:
--   _oneid.use             (clinician self-service/gateway eligibility; clinical roles only, never admin)
--   _admin.oneid.config    (identity & gateway draft/validate/activate administration; admin)
--   _admin.oneid.audit     (read-only redacted audit & gateway transaction log viewer; admin)
--   _admin.oneid.recovery  (supervised enrollment & emergency unlink recovery; unseeded by default)

-- An adopted OSCAR schema can still hold `security` as a MyISAM table. The foreign key of
-- `oneid_account_link` below needs InnoDB on both sides, so convert it first.
SET @oneid_engine_sql = IFNULL((SELECT IF(ENGINE = 'InnoDB', 'DO 0', 'ALTER TABLE `security` ENGINE=InnoDB') FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='security'), 'DO 0');
PREPARE oneid_engine_stmt FROM @oneid_engine_sql;
EXECUTE oneid_engine_stmt;
DEALLOCATE PREPARE oneid_engine_stmt;

CREATE TABLE IF NOT EXISTS `oneid_profile_config` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `deployment_id` VARBINARY(64) NOT NULL,
    `active_profile_json` LONGTEXT DEFAULT NULL,
    `draft_profile_json` LONGTEXT DEFAULT NULL,
    `encrypted_secrets_json` LONGTEXT DEFAULT NULL,
    `config_version` BIGINT NOT NULL DEFAULT 1,
    `profile_generation` BIGINT NOT NULL DEFAULT 1,
    `profile_status` VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    `direct_login_enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `step_up_enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `gateway_enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `direct_mode_generation` BIGINT NOT NULL DEFAULT 1,
    `step_up_mode_generation` BIGINT NOT NULL DEFAULT 1,
    `gateway_mode_generation` BIGINT NOT NULL DEFAULT 1,
    `updated_by_security_no` INT DEFAULT NULL,
    `updated_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_oneid_profile_deployment` (`deployment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Monotonic per-security_no epochs. Intentionally has NO foreign key ON DELETE CASCADE to security
-- so deleting and recreating a security row can never reset account/mode generations to 1.
CREATE TABLE IF NOT EXISTS `oneid_security_epoch` (
    `security_no` INT NOT NULL,
    `account_generation` BIGINT NOT NULL DEFAULT 1,
    `direct_mode_generation` BIGINT NOT NULL DEFAULT 1,
    `step_up_mode_generation` BIGINT NOT NULL DEFAULT 1,
    `verified_notification_email` VARCHAR(255) DEFAULT NULL,
    `supervised_channel_ref` VARCHAR(128) DEFAULT NULL,
    `updated_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`security_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Active 1-to-1 bindings with byte-exact VARBINARY deployment/issuer/subject storage.
CREATE TABLE IF NOT EXISTS `oneid_account_link` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `deployment_id` VARBINARY(64) NOT NULL,
    `issuer_exact` VARBINARY(512) NOT NULL,
    `subject_exact` VARBINARY(512) NOT NULL,
    `security_no` INT NOT NULL,
    `expected_provider_no` VARCHAR(6) NOT NULL,
    `link_generation` BIGINT NOT NULL DEFAULT 1,
    `subject_fingerprint` VARCHAR(64) NOT NULL,
    `enrollment_verification_mode` VARCHAR(32) NOT NULL,
    `verified_by_security_no` INT DEFAULT NULL,
    `linked_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_oneid_link_subject` (`deployment_id`, `issuer_exact`, `subject_exact`),
    UNIQUE KEY `uq_oneid_link_security` (`deployment_id`, `security_no`),
    KEY `idx_oneid_link_provider` (`expected_provider_no`),
    CONSTRAINT `fk_oneid_account_link_security` FOREIGN KEY (`security_no`) REFERENCES `security` (`security_no`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Append-only link lifecycle evidence; no FK to security so history survives SecurityDelete2Action.
CREATE TABLE IF NOT EXISTS `oneid_account_link_history` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `deployment_id` VARBINARY(64) NOT NULL,
    `issuer_exact` VARBINARY(512) NOT NULL,
    `subject_exact` VARBINARY(512) NOT NULL,
    `subject_fingerprint` VARCHAR(64) NOT NULL,
    `security_no` INT NOT NULL,
    `expected_provider_no` VARCHAR(6) NOT NULL,
    `link_generation` BIGINT NOT NULL,
    `event_type` VARCHAR(32) NOT NULL,
    `actor_security_no` INT DEFAULT NULL,
    `reason_code` VARCHAR(64) DEFAULT NULL,
    `reason_note` VARCHAR(512) DEFAULT NULL,
    `support_ref` VARCHAR(64) NOT NULL,
    `event_time` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_oneid_link_hist_security` (`security_no`, `event_time`),
    KEY `idx_oneid_link_hist_subject` (`deployment_id`, `subject_fingerprint`, `event_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Single-use OIDC launch and form_post continuation state; stores only SHA-256 hashes and {ONEID1} ciphertexts.
CREATE TABLE IF NOT EXISTS `oneid_auth_attempt` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `deployment_id` VARBINARY(64) NOT NULL,
    `attempt_hex8` VARCHAR(8) NOT NULL,
    `flow_type` VARCHAR(32) NOT NULL,
    `status` VARCHAR(32) NOT NULL,
    `correlation_cookie_sha256` VARCHAR(64) NOT NULL,
    `state_sha256` VARCHAR(64) NOT NULL,
    `continuation_token_sha256` VARCHAR(64) DEFAULT NULL,
    `client_ip_sha256` VARCHAR(64) NOT NULL,
    `intended_security_no` INT DEFAULT NULL,
    `intended_provider_no` VARCHAR(6) DEFAULT NULL,
    `profile_generation` BIGINT NOT NULL,
    `expected_issuer_exact` VARBINARY(512) NOT NULL,
    `expected_client_id` VARCHAR(255) NOT NULL,
    `return_destination` VARCHAR(64) NOT NULL,
    `requested_scopes` VARCHAR(1024) NOT NULL,
    `requested_uao_upi` VARCHAR(128) DEFAULT NULL,
    `encrypted_pkce_verifier` TEXT NOT NULL,
    `encrypted_nonce` TEXT NOT NULL,
    `encrypted_staged_payload` LONGTEXT DEFAULT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `expires_at` DATETIME(3) NOT NULL,
    `claimed_at` DATETIME(3) DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_oneid_attempt_state` (`state_sha256`),
    UNIQUE KEY `uq_oneid_attempt_continuation` (`continuation_token_sha256`),
    KEY `idx_oneid_attempt_expires` (`expires_at`),
    KEY `idx_oneid_attempt_security` (`intended_security_no`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Browser-scoped authorization grants across Direct Login and Step-Up modes.
CREATE TABLE IF NOT EXISTS `oneid_browser_grant` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `deployment_id` VARBINARY(64) NOT NULL,
    `grant_handle_sha256` VARCHAR(64) NOT NULL,
    `assurance_cookie_sha256` VARCHAR(64) DEFAULT NULL,
    `flow_mode` VARCHAR(32) NOT NULL,
    `status` VARCHAR(32) NOT NULL,
    `security_no` INT NOT NULL,
    `expected_provider_no` VARCHAR(6) NOT NULL,
    `link_generation` BIGINT NOT NULL,
    `account_generation` BIGINT NOT NULL,
    `profile_generation` BIGINT NOT NULL,
    `mode_generation` BIGINT NOT NULL,
    `gateway_generation` BIGINT DEFAULT NULL,
    `issuer_exact` VARBINARY(512) NOT NULL,
    `subject_exact` VARBINARY(512) NOT NULL,
    `broker_sid_exact` VARBINARY(512) DEFAULT NULL,
    `selected_uao_upi` VARCHAR(128) DEFAULT NULL,
    `selected_uao_name` VARCHAR(255) DEFAULT NULL,
    `encrypted_entitlements` LONGTEXT DEFAULT NULL,
    `encrypted_access_token` LONGTEXT DEFAULT NULL,
    `access_token_expires_at` DATETIME(3) DEFAULT NULL,
    `upstream_idp` VARCHAR(255) DEFAULT NULL,
    `acr_value` VARCHAR(128) DEFAULT NULL,
    `amr_values` VARCHAR(255) DEFAULT NULL,
    `broker_iat` DATETIME(3) NOT NULL,
    `broker_auth_time` DATETIME(3) DEFAULT NULL,
    `idle_expires_at` DATETIME(3) NOT NULL,
    `absolute_expires_at` DATETIME(3) NOT NULL,
    `broker_expires_at` DATETIME(3) NOT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `updated_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_oneid_grant_handle` (`grant_handle_sha256`),
    KEY `idx_oneid_grant_security_status` (`security_no`, `status`),
    KEY `idx_oneid_grant_sid` (`deployment_id`, `broker_sid_exact`),
    KEY `idx_oneid_grant_subject` (`deployment_id`, `issuer_exact`, `subject_exact`),
    KEY `idx_oneid_grant_expires` (`absolute_expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Cross-node atomic replay registry enforcing DC_GR_10 access-token and logout-token jti uniqueness.
CREATE TABLE IF NOT EXISTS `oneid_consumed_token_jti` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `issuer_exact` VARBINARY(512) NOT NULL,
    `token_use` VARCHAR(16) NOT NULL,
    `jti_exact` VARBINARY(255) NOT NULL,
    `consumed_at` DATETIME(3) NOT NULL,
    `expires_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_oneid_jti` (`issuer_exact`, `token_use`, `jti_exact`),
    KEY `idx_oneid_jti_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Quarantined encrypted upstream tokens for RFC 7009 revocation and RP-initiated end-session logout.
CREATE TABLE IF NOT EXISTS `oneid_token_cleanup_queue` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `deployment_id` VARBINARY(64) NOT NULL,
    `grant_id` BIGINT DEFAULT NULL,
    `security_no` INT DEFAULT NULL,
    `profile_generation` BIGINT NOT NULL,
    `revocation_url` VARCHAR(512) NOT NULL,
    `end_session_url` VARCHAR(512) DEFAULT NULL,
    `client_id` VARCHAR(255) NOT NULL,
    `revocation_assertion_audience` VARCHAR(512) NOT NULL,
    `signing_key_alias` VARCHAR(128) NOT NULL,
    `access_token_status` VARCHAR(32) NOT NULL,
    `encrypted_access_token` LONGTEXT DEFAULT NULL,
    `refresh_token_status` VARCHAR(32) NOT NULL DEFAULT 'NONE',
    `encrypted_refresh_token` LONGTEXT DEFAULT NULL,
    `encrypted_id_token_hint` LONGTEXT DEFAULT NULL,
    `logout_state_sha256` VARCHAR(64) DEFAULT NULL,
    `attempt_count` INT NOT NULL DEFAULT 0,
    `next_retry_at` DATETIME(3) DEFAULT NULL,
    `retain_until` DATETIME(3) NOT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `updated_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_oneid_cleanup_grant` (`grant_id`),
    KEY `idx_oneid_cleanup_status_retry` (`access_token_status`, `next_retry_at`),
    KEY `idx_oneid_cleanup_refresh_retry` (`refresh_token_status`, `next_retry_at`),
    KEY `idx_oneid_cleanup_retain` (`retain_until`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Local provider Under Authority Of (UAO) assignments for LOCAL_AUTHORIZATION + RP_PICKER mode.
CREATE TABLE IF NOT EXISTS `oneid_uao_authority` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `provider_no` VARCHAR(6) NOT NULL,
    `uao_upi_exact` VARBINARY(128) NOT NULL,
    `friendly_name` VARCHAR(255) NOT NULL,
    `uao_type` VARCHAR(64) NOT NULL DEFAULT 'Organization',
    `is_default` TINYINT(1) NOT NULL DEFAULT 0,
    `active` TINYINT(1) NOT NULL DEFAULT 1,
    `updated_by_security_no` INT DEFAULT NULL,
    `updated_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_oneid_uao_provider_upi` (`provider_no`, `uao_upi_exact`),
    KEY `idx_oneid_uao_provider_active` (`provider_no`, `active`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Structured, PHI-free, secret-free ONE ID identity security audit trail.
CREATE TABLE IF NOT EXISTS `oneid_security_audit` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `event_time` DATETIME(3) NOT NULL,
    `deployment_id` VARBINARY(64) NOT NULL,
    `event_type` VARCHAR(64) NOT NULL,
    `outcome` VARCHAR(32) NOT NULL,
    `reason_code` VARCHAR(64) DEFAULT NULL,
    `security_no` INT DEFAULT NULL,
    `actor_security_no` INT DEFAULT NULL,
    `grant_id` BIGINT DEFAULT NULL,
    `client_ip_sha256` VARCHAR(64) DEFAULT NULL,
    `support_ref` VARCHAR(64) NOT NULL,
    `detail_summary` VARCHAR(512) DEFAULT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_oneid_audit_time_id` (`event_time`, `id`),
    KEY `idx_oneid_audit_security_time` (`security_no`, `event_time`),
    KEY `idx_oneid_audit_support_ref` (`support_ref`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Transactional account-holder security notification outbox.
CREATE TABLE IF NOT EXISTS `oneid_notification_outbox` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `deployment_id` VARBINARY(64) NOT NULL,
    `idempotency_key` VARCHAR(128) NOT NULL,
    `security_no` INT NOT NULL,
    `event_type` VARCHAR(64) NOT NULL,
    `status` VARCHAR(32) NOT NULL,
    `encrypted_recipient` TEXT NOT NULL,
    `encrypted_payload` LONGTEXT NOT NULL,
    `attempt_count` INT NOT NULL DEFAULT 0,
    `next_retry_at` DATETIME(3) DEFAULT NULL,
    `last_error_code` VARCHAR(64) DEFAULT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `updated_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_oneid_outbox_idempotency` (`idempotency_key`),
    KEY `idx_oneid_outbox_status_retry` (`status`, `next_retry_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- PHI-free, secret-free ONE Access Provider Gateway transaction audit log (Gateway Transport Spec v1.0).
CREATE TABLE IF NOT EXISTS `oneid_gateway_transaction_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `started_at` DATETIME(3) NOT NULL,
    `completed_at` DATETIME(3) DEFAULT NULL,
    `duration_ms` BIGINT DEFAULT NULL,
    `deployment_id` VARBINARY(64) NOT NULL,
    `profile_generation` BIGINT NOT NULL,
    `security_no` INT NOT NULL,
    `initiating_provider_no` VARCHAR(6) NOT NULL,
    `grant_id` BIGINT NOT NULL,
    `selected_uao_upi` VARCHAR(128) DEFAULT NULL,
    `demographic_no` INT DEFAULT NULL,
    `service_code` VARCHAR(32) NOT NULL,
    `operation_name` VARCHAR(128) NOT NULL,
    `http_method` VARCHAR(16) NOT NULL,
    `endpoint_origin` VARCHAR(255) NOT NULL,
    `endpoint_path` VARCHAR(512) NOT NULL,
    `http_status` INT DEFAULT NULL,
    `outcome_category` VARCHAR(32) NOT NULL,
    `token_seconds_remaining` BIGINT DEFAULT NULL,
    `x_request_id` VARCHAR(64) NOT NULL,
    `x_correlation_id` VARCHAR(64) DEFAULT NULL,
    `x_gtwy_tx_id` VARCHAR(128) DEFAULT NULL,
    `x_lob_tx_id` VARCHAR(128) DEFAULT NULL,
    `fhir_issue_code` VARCHAR(64) DEFAULT NULL,
    `support_ref` VARCHAR(64) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_oneid_gtwy_started_id` (`started_at`, `id`),
    KEY `idx_oneid_gtwy_provider_started` (`initiating_provider_no`, `started_at`),
    KEY `idx_oneid_gtwy_demo_started` (`demographic_no`, `started_at`),
    KEY `idx_oneid_gtwy_req_id` (`x_request_id`),
    KEY `idx_oneid_gtwy_support_ref` (`support_ref`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Idempotent explicit-column security object definitions (4 distinct non-inheriting objects).
INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_oneid.use', 'Ontario ONE ID clinician identity and gateway access', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_oneid.use');

INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_admin.oneid.config', 'Ontario ONE ID identity and gateway configuration', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_admin.oneid.config');

INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_admin.oneid.audit', 'Read-only Ontario ONE ID audit and gateway logs', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_admin.oneid.audit');

INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_admin.oneid.recovery', 'Ontario ONE ID supervised recovery and unlink', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_admin.oneid.recovery');

-- Default role grants:
--   _oneid.use seeded ONLY to clinical roles (doctor, nurse, locum, psychiatrist), NEVER admin.
--   _admin.oneid.config (x) and _admin.oneid.audit (r) seeded to admin.
--   _admin.oneid.recovery deliberately unseeded to generic roles by default.
INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'doctor', '_oneid.use', 'x', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'doctor' AND objectName = '_oneid.use'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'nurse', '_oneid.use', 'x', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'nurse' AND objectName = '_oneid.use'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'locum', '_oneid.use', 'x', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'locum' AND objectName = '_oneid.use'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'psychiatrist', '_oneid.use', 'x', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'psychiatrist' AND objectName = '_oneid.use'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'admin', '_admin.oneid.config', 'x', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'admin' AND objectName = '_admin.oneid.config'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'admin', '_admin.oneid.audit', 'r', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'admin' AND objectName = '_admin.oneid.audit'
);
