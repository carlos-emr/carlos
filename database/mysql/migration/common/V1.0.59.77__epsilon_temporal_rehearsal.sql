-- SPDX-License-Identifier: GPL-2.0-or-later
-- Empty, restricted companion tables. No clinical row is rewritten here.
-- Provision only in a rehearsal database. There is no default site or generation.
CREATE TABLE IF NOT EXISTS temporal_configuration (
    singleton TINYINT NOT NULL DEFAULT 1,
    zone_id VARCHAR(80) NOT NULL,
    revision BIGINT NOT NULL,
    tzdb_version VARCHAR(40) NOT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (singleton),
    CONSTRAINT temporal_one_site CHECK (singleton = 1 AND revision > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS temporal_run (
    run_id BINARY(16) NOT NULL,
    snapshot_id BINARY(32) NOT NULL,
    rules_id BINARY(32) NOT NULL,
    site_revision BIGINT NOT NULL,
    checkpoint INT NOT NULL DEFAULT 0,
    state VARCHAR(16) NOT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (run_id),
    CONSTRAINT temporal_run_state CHECK (state IN ('BUILDING','VERIFIED','RETIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- AES-GCM with a separate key held by the rehearsal operator. No plaintext
-- envelope, accessions, result values or patient identifiers in diagnostics.
CREATE TABLE IF NOT EXISTS temporal_original (
    run_id BINARY(16) NOT NULL,
    digest BINARY(32) NOT NULL,
    evidence_kind VARCHAR(16) NOT NULL,
    byte_count INT NOT NULL,
    sealed LONGBLOB NOT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (run_id, evidence_kind, digest),
    CONSTRAINT temporal_evidence_kind CHECK (evidence_kind IN ('FILE','FRAGMENT')),
    CONSTRAINT temporal_evidence_size CHECK (byte_count > 0 AND OCTET_LENGTH(sealed) = byte_count + 28),
    CONSTRAINT temporal_original_run FOREIGN KEY (run_id) REFERENCES temporal_run(run_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS lab_temporal_report (
    run_id BINARY(16) NOT NULL,
    lab_no INT NOT NULL,
    report_id INT NOT NULL,
    patient_no INT NOT NULL,
    upload_id INT NOT NULL,
    evidence_kind VARCHAR(16) NOT NULL,
    digest BINARY(32) NOT NULL,
    fragment_hash BINARY(32) NOT NULL,
    message_no INT NOT NULL,
    pid_no INT NOT NULL,
    sender_zone VARCHAR(80) NULL,
    source_role VARCHAR(16) NOT NULL,
    sort_utc DATETIME(6) NULL,
    disposition VARCHAR(24) NOT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (run_id, lab_no),
    UNIQUE KEY temporal_info (run_id, report_id),
    UNIQUE KEY temporal_report_patient (run_id, lab_no, patient_no),
    UNIQUE KEY temporal_delivery (run_id, upload_id, evidence_kind, digest, message_no, pid_no),
    KEY temporal_inbox (run_id, patient_no, sort_utc, report_id),
    CONSTRAINT temporal_report_original FOREIGN KEY (run_id, evidence_kind, digest)
        REFERENCES temporal_original(run_id, evidence_kind, digest),
    CONSTRAINT temporal_ordinals CHECK (message_no > 0 AND pid_no > 0 AND patient_no >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS lab_temporal_event (
    run_id BINARY(16) NOT NULL,
    lab_no INT NOT NULL,
    patient_no INT NOT NULL,
    obr_no INT NOT NULL,
    obx_no INT NOT NULL,
    event_role VARCHAR(16) NOT NULL,
    disposition VARCHAR(20) NOT NULL,
    source_precision VARCHAR(16) NOT NULL,
    offset_seconds INT NULL,
    token_hash BINARY(32) NULL,
    occurred_utc DATETIME(6) NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (run_id, lab_no, patient_no, obr_no, obx_no, event_role),
    KEY temporal_observed (run_id, patient_no, event_role, occurred_utc, lab_no, obr_no, obx_no),
    CONSTRAINT temporal_event_report FOREIGN KEY (run_id, lab_no, patient_no)
        REFERENCES lab_temporal_report(run_id, lab_no, patient_no),
    CONSTRAINT temporal_role CHECK ((event_role='MESSAGE' AND obr_no=0 AND obx_no=0)
        OR (event_role IN ('SERVICE','COLLECTION','RECEIPT','STATUS') AND obr_no>0 AND obx_no=0)
        OR (event_role='OBSERVATION' AND obr_no>0 AND obx_no>0)),
    CONSTRAINT temporal_status CHECK (disposition IN ('MISSING','EMPTY','EXPLICIT_NULL','INVALID',
        'PARTIAL','ZONE_UNKNOWN','GAP','AMBIGUOUS','CONFLICT','UNREPRESENTABLE','RESOLVED')),
    CONSTRAINT temporal_instant CHECK ((disposition='RESOLVED') = (occurred_utc IS NOT NULL)),
    CONSTRAINT temporal_source CHECK ((disposition='MISSING') = (token_hash IS NULL)),
    CONSTRAINT temporal_precision CHECK (occurred_utc IS NULL OR
        source_precision IN ('SECOND','FRACTION_1','FRACTION_2','FRACTION_3','FRACTION_4'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Each enqueue appends a revision. The existing queue alone schedules retries.
CREATE TABLE IF NOT EXISTS lab_temporal_attempt (
    attempt BIGINT NOT NULL AUTO_INCREMENT,
    run_id BINARY(16) NOT NULL,
    lab_no INT NOT NULL,
    patient_no INT NOT NULL,
    disposition VARCHAR(24) NOT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (attempt),
    KEY temporal_pending (run_id, lab_no, attempt),
    UNIQUE KEY temporal_attempt_patient (attempt, run_id, lab_no, patient_no),
    CONSTRAINT temporal_attempt_report FOREIGN KEY (run_id, lab_no)
        REFERENCES lab_temporal_report(run_id, lab_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Preserve old links after archival. Deliberately no cascade to clinical rows.
CREATE TABLE IF NOT EXISTS lab_measurement_time (
    run_id BINARY(16) NOT NULL,
    lab_no INT NOT NULL,
    patient_no INT NOT NULL,
    obr_no INT NOT NULL,
    obx_no INT NOT NULL,
    event_role VARCHAR(16) NOT NULL DEFAULT 'OBSERVATION',
    value_rep INT NOT NULL,
    attempt BIGINT NOT NULL,
    measurement_id INT NOT NULL,
    archive_id INT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (run_id, measurement_id),
    UNIQUE KEY temporal_filed_value (attempt, obr_no, obx_no, value_rep),
    UNIQUE KEY temporal_archive (run_id, archive_id),
    CONSTRAINT temporal_value CHECK (value_rep > 0 AND event_role='OBSERVATION' AND patient_no>0),
    CONSTRAINT temporal_link_event FOREIGN KEY (run_id, lab_no, patient_no, obr_no, obx_no, event_role)
        REFERENCES lab_temporal_event(run_id, lab_no, patient_no, obr_no, obx_no, event_role),
    CONSTRAINT temporal_link_attempt FOREIGN KEY (attempt, run_id, lab_no, patient_no)
        REFERENCES lab_temporal_attempt(attempt, run_id, lab_no, patient_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
