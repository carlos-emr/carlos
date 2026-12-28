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
-- Common SMART platform. Preserve Ontario registrations, keys and outstanding grants.
-- The definitions include the two indexes added in ON V1.0.59.91.

-- Match the FHIR Patient projection without scanning the clinic for each identifier.
-- Disable case folding inside the pattern so only ASCII letters/digits survive, even
-- with a case-insensitive source collation. Fold the filtered key for case-insensitive
-- cards such as Quebec RAMQ. Preserve legacy SELECT * and INSERT shapes.
ALTER TABLE demographic
    ADD COLUMN IF NOT EXISTS fhir_hin VARCHAR(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin
        GENERATED ALWAYS AS (UPPER(REGEXP_REPLACE(hin, '(?-i)[^0-9A-Za-z]', ''))) VIRTUAL INVISIBLE,
    ADD INDEX IF NOT EXISTS idx_demographic_fhir_hin (fhir_hin);

-- Ontario only. Retain a visit request across Task updates and the latest
-- workflow status while a correction is waiting for clinician review.
-- Keep the correction's verified patient identifier with the revocable
-- clinical record, never in the operational delivery log.
ALTER TABLE IF EXISTS ereferral_request
    ADD COLUMN IF NOT EXISTS needs_in_person_visit TINYINT(1) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS status_after_correction VARCHAR(32) DEFAULT NULL,
    ADD COLUMN IF NOT EXISTS reconciliation_hcn VARCHAR(10) DEFAULT NULL;

-- Older Ontario handlers left reconciliation retries live after replacing the correction.
-- Use log insertion order, not timestamps (a retry changes lastUpdateDate). Keep the
-- current notification, unrelated deliveries and all completed history intact.
SET @smart_retire_reconciliations = IF(
    EXISTS (SELECT 1 FROM information_schema.tables
            WHERE table_schema = DATABASE() AND table_name = 'ereferral_message_log'),
    'UPDATE ereferral_message_log earlier
     JOIN ereferral_message_log later
       ON later.service_request_ref = earlier.service_request_ref AND later.id > earlier.id
      AND ((later.direction = ''INBOUND'' AND later.event_code = ''notify-data-correction''
            AND later.outcome = ''PROCESSED'')
        OR (later.direction = ''OUTBOUND'' AND later.event_code = ''notify-update-service-request''
            AND later.message_header_id LIKE ''mh-rec-%''))
     SET earlier.outcome = ''CANCELLED'', earlier.next_retry_at = NULL, earlier.dead_lettered = 0,
         earlier.error_category = ''RECONCILIATION_SUPERSEDED'',
         earlier.lastUpdateUser = ''SYSTEM'', earlier.lastUpdateDate = UTC_TIMESTAMP(3)
     WHERE earlier.direction = ''OUTBOUND'' AND earlier.event_code = ''notify-update-service-request''
       AND earlier.message_header_id LIKE ''mh-rec-%''
       AND earlier.outcome IN (''RETRY_PENDING'', ''IN_FLIGHT'', ''DEAD_LETTER'')',
    'DO 0');
PREPARE smart_retire_reconciliations FROM @smart_retire_reconciliations;
EXECUTE smart_retire_reconciliations;
DEALLOCATE PREPARE smart_retire_reconciliations;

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
    `lastUpdateUser` VARCHAR(100) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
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
    `lastUpdateUser` VARCHAR(100) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `client_id` VARCHAR(128) DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_fhir_smart_launch_hash` (`launch_token_hash`),
    KEY `idx_fhir_smart_launch_expires` (`expires_at`),
    KEY `idx_fhir_smart_launch_provider` (`provider_no`),
    KEY `idx_fhir_smart_launch_security` (`security_no`),
    KEY `idx_fhir_smart_launch_oneid` (`oneid_browser_grant_id`),
    KEY `idx_fhir_smart_launch_client` (`client_id`),
    KEY `idx_fhir_smart_launch_demo` (`demographic_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Bind optional target client_id and index client/patient revocations on upgraded Ontario launch tables.
ALTER TABLE `fhir_smart_launch_context`
    ADD COLUMN IF NOT EXISTS `client_id` VARCHAR(128) DEFAULT NULL,
    ADD INDEX IF NOT EXISTS `idx_fhir_smart_launch_client` (`client_id`),
    ADD INDEX IF NOT EXISTS `idx_fhir_smart_launch_demo` (`demographic_no`);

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
    `lastUpdateUser` VARCHAR(100) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_fhir_smart_auth_grant` (`grant_id`),
    UNIQUE KEY `uq_fhir_smart_auth_code` (`code_hash`),
    UNIQUE KEY `uq_fhir_smart_auth_access` (`access_token_hash`),
    UNIQUE KEY `uq_fhir_smart_auth_refresh` (`refresh_token_hash`),
    KEY `idx_fhir_smart_auth_expires` (`expires_at`),
    KEY `idx_fhir_smart_auth_security` (`security_no`, `status`),
    KEY `idx_fhir_smart_auth_provider` (`provider_no`, `status`),
    KEY `idx_fhir_smart_auth_oneid` (`oneid_browser_grant_id`, `status`),
    KEY `idx_fhir_smart_auth_family` (`refresh_family_id`, `status`),
    KEY `idx_fhir_smart_auth_client` (`client_id`, `status`),
    KEY `idx_fhir_smart_auth_demo` (`demographic_no`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Index client_id and demographic_no revocations on upgraded Ontario tables to avoid table-wide InnoDB gap locks.
ALTER TABLE `fhir_smart_authorization`
    ADD INDEX IF NOT EXISTS `idx_fhir_smart_auth_client` (`client_id`, `status`),
    ADD INDEX IF NOT EXISTS `idx_fhir_smart_auth_demo` (`demographic_no`, `status`);

CREATE TABLE IF NOT EXISTS `fhir_smart_jti_replay` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `client_id` VARCHAR(128) NOT NULL,
    `jti_hash` CHAR(64) NOT NULL,
    `expires_at` DATETIME(3) NOT NULL,
    `created_at` DATETIME(3) NOT NULL,
    `lastUpdateUser` VARCHAR(100) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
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
    `lastUpdateUser` VARCHAR(100) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_fhir_smart_signing_kid` (`kid`),
    KEY `idx_fhir_smart_signing_active` (`active`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Ontario V1.0.59.90 allowed missing actors. Preserve known actors and the original
-- UTC millisecond values, including local DST gaps, when upgrading those tables.
UPDATE `fhir_smart_client` SET `lastUpdateUser` = 'SYSTEM'
    WHERE `lastUpdateUser` IS NULL OR TRIM(`lastUpdateUser`) = '';
ALTER TABLE `fhir_smart_client`
    MODIFY COLUMN `lastUpdateUser` VARCHAR(100) NOT NULL,
    MODIFY COLUMN `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3);

UPDATE `fhir_smart_launch_context` SET `lastUpdateUser` = 'SYSTEM'
    WHERE `lastUpdateUser` IS NULL OR TRIM(`lastUpdateUser`) = '';
ALTER TABLE `fhir_smart_launch_context`
    MODIFY COLUMN `lastUpdateUser` VARCHAR(100) NOT NULL,
    MODIFY COLUMN `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3);

UPDATE `fhir_smart_authorization` SET `lastUpdateUser` = 'SYSTEM'
    WHERE `lastUpdateUser` IS NULL OR TRIM(`lastUpdateUser`) = '';
ALTER TABLE `fhir_smart_authorization`
    MODIFY COLUMN `lastUpdateUser` VARCHAR(100) NOT NULL,
    MODIFY COLUMN `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3);

UPDATE `fhir_smart_signing_key` SET `lastUpdateUser` = 'SYSTEM'
    WHERE `lastUpdateUser` IS NULL OR TRIM(`lastUpdateUser`) = '';
ALTER TABLE `fhir_smart_signing_key`
    MODIFY COLUMN `lastUpdateUser` VARCHAR(100) NOT NULL,
    MODIFY COLUMN `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3);

-- The replay cache is written by the server during client authentication.
-- Upgrade the existing Ontario cache as well as the fresh common table.
-- Use DATETIME(3) (UTC, matching all sibling SMART/eReferral tables) to avoid DST-gap failures.
ALTER TABLE `fhir_smart_jti_replay`
    ADD COLUMN IF NOT EXISTS `lastUpdateUser` VARCHAR(100) NOT NULL DEFAULT 'SYSTEM',
    ADD COLUMN IF NOT EXISTS `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3);
-- The temporary default above applies to legacy rows only. New writes must identify the actor.
ALTER TABLE `fhir_smart_jti_replay` ALTER COLUMN `lastUpdateUser` DROP DEFAULT;

CREATE TABLE IF NOT EXISTS `fhir_smart_config` (
    `id` INT NOT NULL,
    `smart_enabled` TINYINT(1) NOT NULL DEFAULT 0,
    `fhir_base_url` VARCHAR(512) DEFAULT NULL,
    `access_token_ttl_seconds` INT NOT NULL DEFAULT 900,
    `refresh_token_ttl_seconds` INT NOT NULL DEFAULT 28800,
    `allow_standalone_launch` TINYINT(1) NOT NULL DEFAULT 0,
    `allow_backend_services` TINYINT(1) NOT NULL DEFAULT 0,
    `lastUpdateUser` VARCHAR(100) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `fhir_smart_audit_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `created_at` DATETIME(3) NOT NULL,
    `provider_no` VARCHAR(16) DEFAULT NULL,
    `target_provider_no` VARCHAR(16) DEFAULT NULL,
    `demographic_no` INT DEFAULT NULL,
    `operation` VARCHAR(64) NOT NULL,
    `actor_role` VARCHAR(32) DEFAULT NULL,
    `client_id` VARCHAR(128) DEFAULT NULL,
    `outcome` VARCHAR(32) NOT NULL,
    `correlation_id` VARCHAR(64) NOT NULL,
    `error_category` VARCHAR(64) DEFAULT NULL,
    `lastUpdateUser` VARCHAR(100) NOT NULL,
    `lastUpdateDate` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_fhir_smart_audit_created` (`created_at`),
    KEY `idx_fhir_smart_audit_demo` (`demographic_no`, `created_at`),
    KEY `idx_fhir_smart_audit_corr` (`correlation_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Backfill only the effective Ontario switch when a canonical HTTPS /fhir/r4 fhir_base_url is configured.
-- A previously disabled platform or non-canonical/blank issuer must never become enabled on upgrade.
-- Match the HTTPS scheme without regard to case, but keep the route case-sensitive under Ontario's collation.
-- Validate the authority separately from the path so a malformed port cannot be part of the hostname.
-- Accept DNS labels, public IPv4 and bracketed global unicast IPv6. Keep nonempty URI path segments,
-- rejecting dot traversal, invalid percent escapes and controls as in SmartOriginValidator.
SET @smart_backfill = IF(
    EXISTS (SELECT 1 FROM information_schema.tables
            WHERE table_schema = DATABASE() AND table_name = 'ereferral_config'),
    'INSERT INTO fhir_smart_config
        (id, smart_enabled, fhir_base_url, access_token_ttl_seconds,
         refresh_token_ttl_seconds, lastUpdateUser, lastUpdateDate)
     SELECT id,
            CASE WHEN enabled <> 0 AND smart_enabled <> 0 AND issuer IS NOT NULL THEN 1 ELSE 0 END,
            issuer,
            access_token_ttl_seconds,
            refresh_token_ttl_seconds,
            COALESCE(NULLIF(TRIM(lastUpdateUser), ''''), ''SYSTEM''),
            COALESCE(lastUpdateDate, UTC_TIMESTAMP(3))
     FROM (
        SELECT id, enabled, smart_enabled, access_token_ttl_seconds, refresh_token_ttl_seconds,
               lastUpdateUser, lastUpdateDate,
               CASE WHEN TRIM(fhir_base_url) REGEXP ''(?-i)^(?i:https)://[^/]+(/([A-Za-z0-9._~!$&''''()+,;=:@-]|%[0-9A-Fa-f]{2}|[^[:ascii:][:cntrl:][:space:]])+)*/fhir/r4/?$''
                    AND BINARY TRIM(fhir_base_url) NOT REGEXP ''[[:cntrl:]]|[.][.]|/[.]/|%2[eE]''
                    AND (issuer_port = '''' OR CAST(issuer_port AS UNSIGNED) BETWEEN 1 AND 65535)
                    AND (
                        (BINARY issuer_host REGEXP ''^([A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?[.])*[A-Za-z]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?[.]?$''
                         AND LOWER(issuer_host) NOT REGEXP ''^0x|(^|[.])(localhost|local|internal)[.]?$'')
                        OR (IS_IPV4(issuer_host) AND issuer_host NOT REGEXP CONCAT(
                            ''(^|[.])0[0-9]|^(0|10|127|22[4-9]|2[3-5][0-9]|169[.]254|192[.](0[.][02]|168)|'',
                            ''100[.](6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])|172[.](1[6-9]|2[0-9]|3[01])|'',
                            ''198[.](1[89]|51[.]100)|203[.]0[.]113)[.]''))
                        OR (issuer_host LIKE ''[%]'' AND HEX(INET6_ATON(
                            SUBSTRING(issuer_host, 2, CHAR_LENGTH(issuer_host) - 2)))
                            REGEXP ''^(?!2002|20010000|20010DB8)[23][0-9A-F]{31}$'')
                    )
                    THEN TRIM(TRAILING ''/'' FROM TRIM(fhir_base_url)) ELSE NULL END AS issuer
        FROM (
            SELECT legacy.*,
                   REGEXP_REPLACE(authority, '':[0-9]{1,5}$'', '''') AS issuer_host,
                   SUBSTRING(REGEXP_SUBSTR(authority, '':[0-9]{1,5}$''), 2) AS issuer_port
            FROM (
                SELECT config.*, SUBSTRING_INDEX(SUBSTRING(TRIM(fhir_base_url), 9), ''/'', 1) AS authority
                FROM ereferral_config config WHERE id = 1
            ) AS legacy
        ) AS parsed
     ) AS legacy_config
     WHERE NOT EXISTS (SELECT 1 FROM fhir_smart_config WHERE id = 1)',
    'DO 0');
PREPARE smart_backfill FROM @smart_backfill;
EXECUTE smart_backfill;
DEALLOCATE PREPARE smart_backfill;

INSERT INTO fhir_smart_config (id, lastUpdateUser, lastUpdateDate)
SELECT 1, 'SYSTEM', UTC_TIMESTAMP(3)
WHERE NOT EXISTS (SELECT 1 FROM fhir_smart_config WHERE id = 1);

-- Ontario already provisioned this object in V1.0.59.90. An absent grant on an
-- existing object may be an intentional local policy. Only seed a new installation.
SET @smart_new_admin_object = NOT EXISTS (
    SELECT 1 FROM secObjectName WHERE objectName = '_admin.smart'
);

INSERT INTO secObjectName (objectName, description, orgapplicable)
SELECT '_admin.smart', 'SMART-on-FHIR v2.0 client and signing key administration', '0'
WHERE @smart_new_admin_object;

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT 'admin', '_admin.smart', 'x', 0, '999998'
WHERE @smart_new_admin_object AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE objectName = '_admin.smart'
);
