-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: GPL-2.0-or-later
--
-- Ontario Digital Health Drug Repository (DHDR) integration (V1.0.84), issue #3983.
--
-- Creates six Ontario operational tables, adds two columns to the ONE ID browser grant, seeds
-- the single DHDR settings row (disabled), and idempotently seeds two security objects:
--   _admin.dhdr.config  (DHDR settings administration; admin, full rights)
--   _admin.dhdr.audit   (read-only consent-unblock report and DHDR transaction log; admin)
--
-- Clinical use of DHDR is guarded by the existing _rx object and by _oneid.use, so no clinical
-- object is added here.
--
-- What these tables deliberately never hold: patient names, health card numbers, dates of
-- birth, request query strings, FHIR bodies, access tokens or secrets. The patient is recorded
-- by demographic_no only; names and health card numbers are joined from `demographic` when a
-- report is displayed. Messages returned by DHDR or the Context Management Service (CMS) are
-- length-bounded and have long digit runs removed before they are stored.
--
-- Every table carries the project's audit columns, `lastUpdateUser` and `lastUpdateDate`
-- (docs/database-schema-management.md): the provider number of the user whose request last
-- wrote the row, and when. Like every other time in these tables, `lastUpdateDate` is an
-- instant stored in UTC.
--
-- Every statement is safe to run twice. Plain DDL and guarded inserts only: no prepared or
-- dynamic SQL, because the OSCAR 19 import-manifest generator parses every migration.

-- Single settings row (id = 1). OntarioMD DHDR01.02, DHDR02.03, DHDR09.01, DHDR12.01/02, OAG02.02.
CREATE TABLE IF NOT EXISTS `dhdr_config` (
    `id` INT NOT NULL,
    `enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `service_label` VARCHAR(64) NOT NULL DEFAULT 'DHDR EHR Service',
    `query_profile` VARCHAR(32) NOT NULL DEFAULT 'DOCUMENT_BUNDLE_2025',
    `endpoint_value` VARCHAR(255) DEFAULT NULL,
    `fhir_issuer_toolbar_key` VARCHAR(64) NOT NULL DEFAULT 'FHIR_iss',
    `pcoi_toolbar_key` VARCHAR(64) NOT NULL DEFAULT 'PCOI_url',
    `cms_toolbar_key` VARCHAR(64) NOT NULL DEFAULT 'hub.url',
    `consent_target` VARCHAR(1024) NOT NULL,
    `default_search_mode` VARCHAR(16) NOT NULL DEFAULT 'DAYS_BACK',
    `default_search_days` INT NOT NULL DEFAULT 120,
    `default_range_from_days_ago` INT DEFAULT NULL,
    `default_range_to_days_ago` INT DEFAULT NULL,
    `all_events_from_date` DATE NOT NULL DEFAULT '1900-01-01',
    `page_size` INT NOT NULL DEFAULT 50,
    `max_events` INT NOT NULL DEFAULT 1000,
    `search_deadline_seconds` INT NOT NULL DEFAULT 120,
    `min_token_seconds_for_override` INT NOT NULL DEFAULT 300,
    `disclaimer_info_url` VARCHAR(512) NOT NULL,
    `odb_formulary_url` VARCHAR(512) NOT NULL,
    `eap_url` VARCHAR(512) NOT NULL,
    `version` BIGINT NOT NULL DEFAULT 0,
    -- NULL until a user first saves the settings: the migration seeds the row.
    `lastUpdateUser` VARCHAR(6) DEFAULT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- One row per interaction with the DHDR EHR Service, successful or failed, and one row for a
-- search refused before anything was sent. OntarioMD DHDR15.01 (a to j) and OAG04.02.
CREATE TABLE IF NOT EXISTS `dhdr_transaction_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `started_at` DATETIME(3) NOT NULL,
    `completed_at` DATETIME(3) DEFAULT NULL,
    `ehr_service` VARCHAR(64) NOT NULL,
    `transaction_type` VARCHAR(32) NOT NULL,
    `emr_transaction_id` VARCHAR(64) DEFAULT NULL,
    `gateway_transaction_id` VARCHAR(128) DEFAULT NULL,
    `correlation_id` VARCHAR(128) DEFAULT NULL,
    `ehr_transaction_id` VARCHAR(128) DEFAULT NULL,
    `gateway_client_id` VARCHAR(255) DEFAULT NULL,
    `provider_no` VARCHAR(6) NOT NULL,
    `demographic_no` INT NOT NULL,
    `uao` VARCHAR(128) DEFAULT NULL,
    `status` VARCHAR(16) NOT NULL,
    `http_status` INT DEFAULT NULL,
    `outcome` VARCHAR(32) NOT NULL,
    `issues` TEXT DEFAULT NULL,
    `emr_message` VARCHAR(512) DEFAULT NULL,
    `search_mode` VARCHAR(16) DEFAULT NULL,
    `search_from` DATE DEFAULT NULL,
    `search_to` DATE DEFAULT NULL,
    `result_count` INT DEFAULT NULL,
    `bundle_id` VARCHAR(128) DEFAULT NULL,
    `document_ids` MEDIUMTEXT DEFAULT NULL,
    `dispense_refs` MEDIUMTEXT DEFAULT NULL,
    `support_ref` VARCHAR(64) NOT NULL,
    `lastUpdateUser` VARCHAR(6) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_dhdr_txlog_started` (`started_at`),
    KEY `idx_dhdr_txlog_demographic` (`demographic_no`, `started_at`),
    KEY `idx_dhdr_txlog_provider` (`provider_no`, `started_at`),
    KEY `idx_dhdr_txlog_request` (`emr_transaction_id`),
    KEY `idx_dhdr_txlog_gateway` (`gateway_transaction_id`),
    KEY `idx_dhdr_txlog_support` (`support_ref`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- One row per answer to the consent-block prompt (continue, refuse or cancel), linked to the
-- blocked search. OntarioMD DHDR09.04, DHDR13.02, DHDR15.02. `reason` is the user's own text and
-- is shown only on the consent-unblock report.
-- A blocked search has one decision (`uq_dhdr_override_search`).
-- The row is also the record of the consent session that follows a Continue. `grant_id` is the
-- ONE ID grant the session ran under; it has no foreign key, because this row outlives the
-- grant. `patient_opened_at` is when the patient context was first sent. `open_provider_no`
-- holds the user's provider number while the session is open and is NULL before and after:
-- a unique key admits any number of NULLs, so `uq_dhdr_override_open` allows a user one open
-- session and any number of finished ones.
CREATE TABLE IF NOT EXISTS `dhdr_consent_override` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `created_at` DATETIME(3) NOT NULL,
    `provider_no` VARCHAR(6) NOT NULL,
    `demographic_no` INT NOT NULL,
    `decision` VARCHAR(16) NOT NULL,
    `reason` VARCHAR(512) DEFAULT NULL,
    `search_transaction_id` BIGINT NOT NULL,
    `search_mode` VARCHAR(16) NOT NULL,
    `search_from` DATE DEFAULT NULL,
    `search_to` DATE DEFAULT NULL,
    `state` VARCHAR(32) NOT NULL,
    `hub_topic` VARCHAR(255) DEFAULT NULL,
    `grant_id` BIGINT DEFAULT NULL,
    `patient_opened_at` DATETIME(3) DEFAULT NULL,
    `open_provider_no` VARCHAR(6) DEFAULT NULL,
    `patient_close_status` VARCHAR(16) DEFAULT NULL,
    `final_outcome` VARCHAR(32) DEFAULT NULL,
    `completed_at` DATETIME(3) DEFAULT NULL,
    `resubmit_transaction_id` BIGINT DEFAULT NULL,
    `resubmit_outcome` VARCHAR(32) DEFAULT NULL,
    `version` BIGINT NOT NULL DEFAULT 0,
    `lastUpdateUser` VARCHAR(6) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_dhdr_override_created` (`created_at`),
    KEY `idx_dhdr_override_demographic` (`demographic_no`, `created_at`),
    KEY `idx_dhdr_override_provider` (`provider_no`, `created_at`),
    UNIQUE KEY `uq_dhdr_override_search` (`search_transaction_id`),
    UNIQUE KEY `uq_dhdr_override_open` (`open_provider_no`),
    KEY `idx_dhdr_override_grant` (`grant_id`, `patient_opened_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- One row per attempt to open the consent viewlet. OntarioMD VF05.01, VF06.01.
-- `viewlet_endpoint` holds the origin and path only, never the launch query string.
-- `blocked_origin` is the origin the page's frame policy refused, when that is why an attempt
-- failed: the origin only, never a path or a query string.
CREATE TABLE IF NOT EXISTS `dhdr_viewlet_attempt` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `override_id` BIGINT NOT NULL,
    `attempt_no` INT NOT NULL,
    `started_at` DATETIME(3) NOT NULL,
    `viewlet_endpoint` VARCHAR(512) NOT NULL,
    `provider_no` VARCHAR(6) NOT NULL,
    `status` VARCHAR(16) NOT NULL,
    `return_codes` VARCHAR(1024) DEFAULT NULL,
    `blocked_origin` VARCHAR(255) DEFAULT NULL,
    `completed_at` DATETIME(3) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(6) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_dhdr_viewlet_attempt` (`override_id`, `attempt_no`),
    KEY `idx_dhdr_viewlet_started` (`started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- The CMS hub topic of one ONE ID grant and what was sent on it at sign-in. Removed with its
-- grant, so a purged grant leaves no stale topic behind. Which patient is open on the topic is
-- recorded by the service that opened it (for DHDR, on `dhdr_consent_override`), because that
-- record must outlive the grant.
CREATE TABLE IF NOT EXISTS `cms_context_session` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `grant_id` BIGINT NOT NULL,
    `provider_no` VARCHAR(6) NOT NULL,
    `hub_topic` VARCHAR(255) NOT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `user_login_at` DATETIME(3) DEFAULT NULL,
    `sent_uao_upi` VARCHAR(128) DEFAULT NULL,
    `sent_app_language` VARCHAR(8) DEFAULT NULL,
    `version` BIGINT NOT NULL DEFAULT 0,
    `lastUpdateUser` VARCHAR(6) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_cms_session_grant` (`grant_id`),
    CONSTRAINT `fk_cms_session_grant` FOREIGN KEY (`grant_id`) REFERENCES `oneid_browser_grant` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- One row per attempt to set or clear context in CMS, successful or failed. OntarioMD CM07.01
-- and OAG04.02.
CREATE TABLE IF NOT EXISTS `cms_context_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `created_at` DATETIME(3) NOT NULL,
    `provider_no` VARCHAR(6) NOT NULL,
    `service_name` VARCHAR(64) NOT NULL,
    `action` VARCHAR(64) NOT NULL,
    `attempt_no` INT NOT NULL DEFAULT 1,
    `hub_topic` VARCHAR(255) DEFAULT NULL,
    `status` VARCHAR(16) NOT NULL,
    `http_status` INT DEFAULT NULL,
    `error_codes` VARCHAR(512) DEFAULT NULL,
    `cms_message` VARCHAR(1024) DEFAULT NULL,
    `emr_message` VARCHAR(512) DEFAULT NULL,
    `x_request_id` VARCHAR(64) DEFAULT NULL,
    `x_correlation_id` VARCHAR(128) DEFAULT NULL,
    `x_lob_tx_id` VARCHAR(128) DEFAULT NULL,
    `gateway_client_id` VARCHAR(255) DEFAULT NULL,
    `demographic_no` INT DEFAULT NULL,
    `support_ref` VARCHAR(64) NOT NULL,
    `lastUpdateUser` VARCHAR(6) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_cms_log_created` (`created_at`),
    KEY `idx_cms_log_provider` (`provider_no`, `created_at`),
    KEY `idx_cms_log_demographic` (`demographic_no`, `created_at`),
    KEY `idx_cms_log_request` (`x_request_id`),
    KEY `idx_cms_log_support` (`support_ref`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- The viewlet launch values ONE ID returns with the access token (toolbar addresses, authzid
-- and the rid claim), sealed with the same {ONEID1} envelope as the token and cleared with it.
ALTER TABLE `oneid_browser_grant`
    ADD COLUMN IF NOT EXISTS `encrypted_launch_context` LONGTEXT DEFAULT NULL;

-- The organisation ONE ID issued the grant's access token for, as the token itself names it
-- (its `uao` claim). A gateway call is refused unless this is the organisation selected on the
-- grant, so nothing is sent, or logged, under an organisation other than the token's. NULL on a
-- grant created with the gateway off, and on one whose token named no organisation.
ALTER TABLE `oneid_browser_grant`
    ADD COLUMN IF NOT EXISTS `token_uao_upi` VARCHAR(128) DEFAULT NULL;

-- The single settings row, disabled. The endpoint value has no default: Ontario Health supplies
-- it at onboarding, and DHDR cannot be enabled while it is blank.
INSERT INTO `dhdr_config` (
    `id`, `enabled`, `service_label`, `query_profile`, `endpoint_value`,
    `fhir_issuer_toolbar_key`, `pcoi_toolbar_key`, `cms_toolbar_key`,
    `consent_target`,
    `default_search_mode`, `default_search_days`, `all_events_from_date`,
    `page_size`, `max_events`, `search_deadline_seconds`, `min_token_seconds_for_override`,
    `disclaimer_info_url`, `odb_formulary_url`, `eap_url`, `version`, `lastUpdateDate`)
SELECT 1, 0, 'DHDR EHR Service', 'DOCUMENT_BUNDLE_2025', NULL,
       'FHIR_iss', 'PCOI_url', 'hub.url',
       'http://ehealthontario.ca/fhir/StructureDefinition/ca-on-medications-profile-MedicationDispense',
       'DAYS_BACK', 120, '1900-01-01',
       50, 1000, 120, 300,
       'https://forms.mgcs.gov.on.ca/en/dataset/014-5056-87',
       'https://www.ontario.ca/check-medication-coverage/',
       'https://www.ontario.ca/SADIE',
       -- UTC, because the application stores and reads this column as an instant in UTC
       -- whatever time zone the database session uses.
       0, UTC_TIMESTAMP(3)
WHERE NOT EXISTS (SELECT 1 FROM `dhdr_config` WHERE `id` = 1);

INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_admin.dhdr.config', 'Ontario DHDR settings', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_admin.dhdr.config');

INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_admin.dhdr.audit', 'Read-only Ontario DHDR consent report and transaction log', '0'
WHERE NOT EXISTS (SELECT 1 FROM secObjectName WHERE objectName = '_admin.dhdr.audit');

-- Default role grants, in the same form the ONE ID migration uses:
--   _admin.dhdr.config (x) and _admin.dhdr.audit (r) to admin.
INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'admin', '_admin.dhdr.config', 'x', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'admin' AND objectName = '_admin.dhdr.config'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'admin', '_admin.dhdr.audit', 'r', 0, '999998'
WHERE NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'admin' AND objectName = '_admin.dhdr.audit'
);
