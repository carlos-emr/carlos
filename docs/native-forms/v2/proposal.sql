-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-only
--
-- This program is free software: you can redistribute it and/or modify
-- it under the terms of the GNU Affero General Public License as
-- published by the Free Software Foundation, version 3 of the License.
--
-- This program is distributed in the hope that it will be useful,
-- but WITHOUT ANY WARRANTY; without even the implied warranty of
-- MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
-- GNU Affero General Public License for more details.
--
-- You should have received a copy of the GNU Affero General Public License
-- along with this program. If not, see <https://www.gnu.org/licenses/>.
--
-- CARLOS EMR Project
-- https://github.com/carlos-emr/carlos

-- Design fixture only. Do not install, convert legacy tables or change live routes.
-- Run with UTC, strict mode and enforced CHECK / foreign key constraints on MariaDB 11.8.
CREATE TABLE form_definition_version (
    definition_id BIGINT NOT NULL AUTO_INCREMENT,
    form_key VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    edition VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    language_tag VARCHAR(35) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    region VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    release_no INT NOT NULL,
    answer_schema INT NOT NULL,
    renderer_contract INT NOT NULL,
    package_sha256 VARBINARY(32) NOT NULL,
    package_ref VARCHAR(160) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (definition_id),
    UNIQUE KEY uq_definition_release (form_key, edition, language_tag, region, release_no),
    CONSTRAINT ck_definition_numbers CHECK (release_no > 0 AND answer_schema > 0 AND renderer_contract > 0),
    CONSTRAINT ck_definition_identity CHECK (form_key <> '' AND edition <> '' AND language_tag <> ''
        AND region <> '' AND package_ref <> '' AND OCTET_LENGTH(package_sha256) = 32)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- A NULL chart_rev means this instance has never appeared on the chart.
CREATE TABLE form_instance (
    instance_id UUID NOT NULL,
    definition_id BIGINT NOT NULL,
    demographic_no INT NOT NULL,
    origin_site INT NOT NULL,
    program_id INT NULL,
    created_by INT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    last_seq INT NOT NULL DEFAULT 0,
    chart_rev INT NULL,
    chart_kind VARCHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'PUBLISHED',
    chart_updated_at DATETIME(6) NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (instance_id),
    KEY ix_form_chart (demographic_no, origin_site, chart_updated_at, instance_id),
    CONSTRAINT fk_instance_definition FOREIGN KEY (definition_id) REFERENCES form_definition_version (definition_id),
    CONSTRAINT ck_instance_owner CHECK (demographic_no > 0 AND origin_site >= 0 AND created_by > 0
        AND (program_id IS NULL OR program_id > 0)),
    CONSTRAINT ck_instance_head CHECK (last_seq >= 0 AND chart_kind = 'PUBLISHED'
        AND ((chart_rev IS NULL AND chart_updated_at IS NULL)
        OR (chart_rev IS NOT NULL AND chart_rev BETWEEN 1 AND last_seq AND chart_updated_at IS NOT NULL)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE form_revision (
    instance_id UUID NOT NULL,
    rev_no INT NOT NULL,
    compat_id INT NOT NULL AUTO_INCREMENT,
    parent_rev INT NULL,
    base_rev INT NULL,
    published_kind VARCHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'PUBLISHED',
    operation VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    revision_kind VARCHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    security_no INT NOT NULL,
    provider_no VARCHAR(6) NOT NULL,
    acting_site INT NOT NULL,
    appointment_scope INT NOT NULL,
    submitted_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    language_tag VARCHAR(35) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    attestation_ref VARBINARY(128) NULL,
    amended_rev INT NULL,
    snapshot JSON NOT NULL,
    snapshot_sha256 VARBINARY(32) NOT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (instance_id, rev_no),
    UNIQUE KEY uq_revision_compat (compat_id),
    UNIQUE KEY uq_revision_kind (instance_id, rev_no, revision_kind),
    UNIQUE KEY uq_revision_owner (instance_id, rev_no, revision_kind, security_no,
                                  provider_no, acting_site, appointment_scope),
    UNIQUE KEY uq_revision_operation (instance_id, rev_no, security_no, operation),
    CONSTRAINT fk_revision_instance FOREIGN KEY (instance_id) REFERENCES form_instance (instance_id),
    CONSTRAINT fk_revision_parent FOREIGN KEY (instance_id, parent_rev) REFERENCES form_revision (instance_id, rev_no),
    CONSTRAINT fk_revision_base FOREIGN KEY (instance_id, base_rev, published_kind)
        REFERENCES form_revision (instance_id, rev_no, revision_kind),
    CONSTRAINT fk_revision_amendment FOREIGN KEY (instance_id, amended_rev, published_kind)
        REFERENCES form_revision (instance_id, rev_no, revision_kind),
    CONSTRAINT ck_revision_history CHECK (rev_no > 0 AND published_kind = 'PUBLISHED'
        AND (parent_rev IS NULL OR parent_rev BETWEEN 1 AND rev_no - 1)
        AND (base_rev IS NULL OR base_rev BETWEEN 1 AND rev_no - 1)
        AND (amended_rev IS NULL OR amended_rev BETWEEN 1 AND rev_no - 1)),
    CONSTRAINT ck_revision_actor CHECK (security_no > 0 AND provider_no <> '' AND acting_site >= 0
        AND appointment_scope >= 0 AND language_tag <> ''),
    CONSTRAINT ck_revision_operation CHECK (
        (revision_kind = 'DRAFT' AND operation = 'AUTOSAVE') OR
        (revision_kind = 'DISCARDED' AND operation = 'DISCARD' AND parent_rev IS NOT NULL) OR
        (revision_kind = 'PUBLISHED' AND operation IN ('PUBLISH', 'ATTEST', 'AMEND', 'WITHDRAW'))),
    CONSTRAINT ck_revision_provenance CHECK (
        (operation = 'ATTEST') = (attestation_ref IS NOT NULL)
        AND (attestation_ref IS NULL OR OCTET_LENGTH(attestation_ref) > 0)
        AND (operation = 'AMEND') = (amended_rev IS NOT NULL)
        AND (operation NOT IN ('AMEND', 'WITHDRAW') OR base_rev IS NOT NULL)),
    CONSTRAINT ck_revision_snapshot CHECK (JSON_VALID(snapshot) AND JSON_TYPE(snapshot) = 'OBJECT'
        AND OCTET_LENGTH(snapshot_sha256) = 32 AND snapshot_sha256 = UNHEX(SHA2(snapshot, 256)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

ALTER TABLE form_instance ADD CONSTRAINT fk_instance_chart
    FOREIGN KEY (instance_id, chart_rev, chart_kind)
    REFERENCES form_revision (instance_id, rev_no, revision_kind);

-- The authoritative draft base is the referenced revision's base_rev.
CREATE TABLE form_draft (
    instance_id UUID NOT NULL,
    security_no INT NOT NULL,
    provider_no VARCHAR(6) NOT NULL,
    acting_site INT NOT NULL,
    appointment_scope INT NOT NULL,
    draft_rev INT NOT NULL,
    draft_kind VARCHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'DRAFT',
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (instance_id, security_no, provider_no, acting_site, appointment_scope),
    KEY ix_draft_owner (security_no, provider_no, acting_site, appointment_scope, instance_id),
    CONSTRAINT ck_draft_kind CHECK (draft_kind = 'DRAFT'),
    CONSTRAINT fk_draft_revision FOREIGN KEY (instance_id, draft_rev, draft_kind, security_no,
                                              provider_no, acting_site, appointment_scope)
        REFERENCES form_revision (instance_id, rev_no, revision_kind, security_no,
                                  provider_no, acting_site, appointment_scope)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE form_event (
    event_id UUID NOT NULL,
    instance_id UUID NOT NULL,
    rev_no INT NOT NULL,
    security_no INT NOT NULL,
    operation VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    recorded_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (event_id),
    UNIQUE KEY uq_event_revision (instance_id, rev_no),
    UNIQUE KEY uq_event_actor (event_id, security_no),
    CONSTRAINT fk_event_revision FOREIGN KEY (instance_id, rev_no, security_no, operation)
        REFERENCES form_revision (instance_id, rev_no, security_no, operation)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Reserve first inside the save transaction. Commit only after binding a result event.
CREATE TABLE form_request (
    security_no INT NOT NULL,
    request_id UUID NOT NULL,
    command_sha256 VARBINARY(32) NOT NULL,
    event_id UUID NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (security_no, request_id),
    UNIQUE KEY uq_request_event (event_id),
    CONSTRAINT ck_request_identity CHECK (security_no > 0 AND OCTET_LENGTH(command_sha256) = 32),
    CONSTRAINT fk_request_result FOREIGN KEY (event_id, security_no) REFERENCES form_event (event_id, security_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE form_delivery (
    event_id UUID NOT NULL,
    destination VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    retry_at DATETIME(6) NULL,
    delivered_at DATETIME(6) NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (event_id, destination),
    KEY ix_delivery_pending (retry_at, event_id),
    CONSTRAINT fk_delivery_event FOREIGN KEY (event_id) REFERENCES form_event (event_id),
    CONSTRAINT ck_delivery_status CHECK (attempts >= 0 AND destination <> ''
        AND ((delivered_at IS NULL AND retry_at IS NOT NULL)
        OR (delivered_at IS NOT NULL AND retry_at IS NULL AND attempts > 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
