-- myCarlos send (#282, slice 1e): CARLOS's own record of the clinic's two send switches and each
-- patient's "may send at any time" switch, the signed "collected" acknowledgement, and the recall states.
-- Contract: carlos-portal docs/architecture/mycarlos-send.md (mycarlos-send/1): "Two clinic switches
-- (Q13)", "CARLOS: where it lands" (decision 6) and "Virus scanning".
--
-- RENUMBER AT MERGE: this file must apply after the 1d kit's V1.0.99__mycarlos_send_upload_requests.sql.
-- Take the next free number after it when both land, keep the bytes, and regenerate the schema contracts
-- and the CDS catalogue hashes with the repo's own tools (never by hand; CI byte-compares them).
--
-- No row in either switch table means the contract's default: for the clinic, requested ON, any time OFF,
-- a daily cap of 5; for a patient, may send at any time ON (staff turn it off for that patient). Every
-- change is audited by the application (LogAction, patient number only, never text). Times are Unix
-- seconds, as in the contract. No table is created by runtime application code.

-- Like V1.0.85, V1.0.86 and V1.0.99, refuse rather than skip what already exists: a database that applied
-- a draft of this file must be inspected, not silently left with the old shape.
DELIMITER //
CREATE PROCEDURE migrate_mycarlos_send_v100_preflight()
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()
      AND TABLE_NAME IN ('mycarlos_send_clinic_switch','mycarlos_send_patient_switch'))
     OR EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
      AND TABLE_NAME='mycarlos_inbound_send' AND COLUMN_NAME IN ('collected_ack','recall_state'))
     OR EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
      AND TABLE_NAME='mycarlos_inbound_send_file' AND COLUMN_NAME='description') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='myCarlos send switches already exist; inspect partial DDL before Flyway repair';
  END IF;
END//
CALL migrate_mycarlos_send_v100_preflight()//
DROP PROCEDURE migrate_mycarlos_send_v100_preflight//
DELIMITER ;

-- The clinic's two switches (Q13) and the daily cap on one patient's any-time messages (decision 6).
-- CARLOS sets the portal's module switches from these and refuses to file what they do not allow, so a
-- dishonest portal cannot get an any-time message filed against the clinic's choice.
CREATE TABLE mycarlos_send_clinic_switch (
  clinic_id VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  requested_on TINYINT(1) NOT NULL,
  any_time_on TINYINT(1) NOT NULL,
  any_time_daily_cap SMALLINT NOT NULL,
  changed_by_provider_no VARCHAR(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  changed_at BIGINT NOT NULL,
  row_version BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (clinic_id),
  CONSTRAINT chk_mycarlos_send_clinic_switch_values CHECK (
    requested_on IN (0,1) AND any_time_on IN (0,1) AND any_time_daily_cap BETWEEN 0 AND 100
    AND changed_at >= 0 AND row_version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- One patient's "may send at any time" switch (decision 6). Only a patient staff turned off (or back on)
-- has a row. Answers to requests are never stopped by it.
CREATE TABLE mycarlos_send_patient_switch (
  demographic_no INT NOT NULL,
  any_time_on TINYINT(1) NOT NULL,
  changed_by_provider_no VARCHAR(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  changed_at BIGINT NOT NULL,
  row_version BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (demographic_no),
  CONSTRAINT fk_mycarlos_send_patient_switch_demographic FOREIGN KEY (demographic_no)
    REFERENCES demographic(demographic_no),
  CONSTRAINT chk_mycarlos_send_patient_switch_values CHECK (
    demographic_no > 0 AND any_time_on IN (0,1) AND changed_at >= 0 AND row_version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- The inbound sends:
--   * the signed "collected" acknowledgement: CARLOS signs it once a message is fetched, opened and checked
--     into quarantine, and must re-send the same bytes on a repeat (the signature is randomised, and the
--     portal treats only the same bytes as a repeat);
--   * the recall states (slice 5): "recalled" ends a message that was not yet filed; a recall that came too
--     late leaves the message as it was ("filed") and keeps its own signed "recall_refused" answer beside it;
--   * the daily count: one patient's any-time messages (no request) claimed since the start of the clinic's
--     day, by an index on (demographic_no, request_id, claimed_at);
--   * filed no longer needs the Messenger row: a message is filed once its documents are routed to a
--     provider (routed_provider_no); the Messenger message "from the patient" is still to be designed, and
--     the application files a message of words alone only once that row exists.
ALTER TABLE mycarlos_inbound_send
  ADD COLUMN collected_at BIGINT NULL AFTER claimed_at,
  ADD COLUMN collected_ack_sha256 BINARY(32) NULL AFTER collected_at,
  ADD COLUMN collected_ack VARBINARY(4096) NULL AFTER collected_ack_sha256,
  ADD COLUMN recall_state VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER signed_ack,
  ADD COLUMN recall_reason VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER recall_state,
  ADD COLUMN recall_at BIGINT NULL AFTER recall_reason,
  ADD COLUMN recall_ack_sha256 BINARY(32) NULL AFTER recall_at,
  ADD COLUMN recall_ack VARBINARY(4096) NULL AFTER recall_ack_sha256,
  ADD KEY ix_mycarlos_inbound_send_any_time (demographic_no, request_id, claimed_at),
  DROP CONSTRAINT chk_mycarlos_inbound_send_state,
  ADD CONSTRAINT chk_mycarlos_inbound_send_state CHECK (state IN
    ('claimed','quarantined','pending_scan','scanner_unavailable','clean','rejected','filed','refused','recalled')),
  DROP CONSTRAINT chk_mycarlos_inbound_send_filed,
  ADD CONSTRAINT chk_mycarlos_inbound_send_filed CHECK (
    state <> 'filed' OR (routed_provider_no IS NOT NULL AND signed_ack IS NOT NULL AND finished_at IS NOT NULL)),
  ADD CONSTRAINT chk_mycarlos_inbound_send_collected CHECK (
    (collected_ack IS NULL AND collected_ack_sha256 IS NULL AND collected_at IS NULL)
    OR (collected_ack IS NOT NULL AND collected_ack_sha256 IS NOT NULL AND collected_at IS NOT NULL
        AND OCTET_LENGTH(collected_ack) BETWEEN 1 AND 4096)),
  -- A CHECK passes when its condition is unknown (NULL), so every comparison with a nullable column below is
  -- guarded by IS NOT NULL: without it, a recalled row with no recall_state, or recall fields with no
  -- recall_state, would be accepted.
  ADD CONSTRAINT chk_mycarlos_inbound_send_recalled CHECK (
    state <> 'recalled' OR (recall_state IS NOT NULL AND recall_state = 'recalled')),
  ADD CONSTRAINT chk_mycarlos_inbound_send_recall CHECK (
    (recall_state IS NULL AND recall_reason IS NULL AND recall_at IS NULL AND recall_ack IS NULL
        AND recall_ack_sha256 IS NULL)
    OR (recall_state IS NOT NULL AND recall_state = 'recalled' AND state = 'recalled' AND recall_reason IS NULL
        AND recall_at IS NOT NULL AND recall_ack IS NOT NULL AND recall_ack_sha256 IS NOT NULL
        AND OCTET_LENGTH(recall_ack) BETWEEN 1 AND 4096)
    OR (recall_state IS NOT NULL AND recall_state = 'recall_refused' AND state <> 'recalled'
        AND recall_reason IS NOT NULL
        AND recall_at IS NOT NULL AND recall_ack IS NOT NULL AND recall_ack_sha256 IS NOT NULL
        AND OCTET_LENGTH(recall_ack) BETWEEN 1 AND 4096));

-- Each file's description until it is filed: the patient's own name for the file, already cut to the
-- document description column (document.docdesc), because filing runs after the virus scan, often in a later
-- run, when the signed envelope that names the file is no longer at hand. It is the same text the document
-- row keeps once filed, and it is cleared when the file is filed (or its message refused), so this table
-- holds it only while the file waits in quarantine. NULL for a message collected before this column.
ALTER TABLE mycarlos_inbound_send_file
  ADD COLUMN description VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL AFTER media_type,
  ADD CONSTRAINT chk_mycarlos_inbound_send_file_description CHECK (
    description IS NULL OR (document_no IS NULL AND CHAR_LENGTH(description) BETWEEN 1 AND 255));
