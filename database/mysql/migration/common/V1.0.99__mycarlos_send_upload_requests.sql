-- myCarlos send (#282, slice 1d): the clinic's upload requests, the inbound sends it collects, and the
-- two security objects. Contract: carlos-portal docs/architecture/mycarlos-send.md (mycarlos-send/1).
--
-- RENUMBER AT MERGE: V1.0.99 is the next free number on 15 Dec 2026 (develop ends at V1.0.86; open pull
-- requests claim V1.0.87 to V1.0.98). Use the next free number when this lands, keep the bytes, and
-- regenerate the schema contracts and the CDS catalogue hashes with the repo's own tools.
--
-- Nothing here holds a message's words after filing, a key, or a file's bytes. A request's words
-- (need, why) are the staff member's own plain text for the patient, at most 512 bytes each, and are
-- kept so the clinic can show what it asked. The collected files live in quarantine and then the
-- document store, never in these tables. Times are Unix seconds, as in the contract.
-- No table is created by runtime application code.

-- Like V1.0.85 and V1.0.86, refuse rather than skip a table that already exists: a database that
-- applied a draft of this file must be inspected, not silently left with the old shape.
DELIMITER //
CREATE PROCEDURE migrate_mycarlos_send_v99_preflight()
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()
      AND TABLE_NAME IN ('mycarlos_upload_request','mycarlos_inbound_send','mycarlos_inbound_send_file')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='myCarlos send tables already exist; inspect partial DDL before Flyway repair';
  END IF;
END//
CALL migrate_mycarlos_send_v99_preflight()//
DROP PROCEDURE migrate_mycarlos_send_v99_preflight//
DELIMITER ;

-- The clinic's own copy of each request it made (the portal keeps only the opaque reference and the
-- limits). CARLOS is the authority on withdrawal.
CREATE TABLE mycarlos_upload_request (
  id BIGINT NOT NULL AUTO_INCREMENT,
  clinic_id VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  request_ref CHAR(22) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  demographic_no INT NOT NULL,
  recipient_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  provider_no VARCHAR(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  need VARCHAR(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  why VARCHAR(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  max_files SMALLINT NOT NULL DEFAULT 3,
  max_bytes BIGINT NOT NULL,
  created_at BIGINT NOT NULL,
  expires_at BIGINT NOT NULL,
  signer_kid VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  signed_request VARBINARY(4096) NOT NULL,
  request_sha256 BINARY(32) NOT NULL,
  state VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'open',
  re_asks_request_id BIGINT NULL,
  created_by_provider_no VARCHAR(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  state_changed_at BIGINT NOT NULL,
  row_version BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uq_mycarlos_upload_request_ref (clinic_id, request_ref),
  KEY ix_mycarlos_upload_request_patient (demographic_no, state),
  KEY ix_mycarlos_upload_request_provider (provider_no, state),
  KEY ix_mycarlos_upload_request_expiry (state, expires_at),
  CONSTRAINT fk_mycarlos_upload_request_demographic FOREIGN KEY (demographic_no)
    REFERENCES demographic(demographic_no),
  CONSTRAINT fk_mycarlos_upload_request_reasks FOREIGN KEY (re_asks_request_id) REFERENCES mycarlos_upload_request(id),
  CONSTRAINT chk_mycarlos_upload_request_state CHECK (state IN ('open','answered','withdrawn','declined','expired','answer_refused')),
  CONSTRAINT chk_mycarlos_upload_request_patient CHECK (demographic_no > 0),
  CONSTRAINT chk_mycarlos_upload_request_words CHECK (
    OCTET_LENGTH(need) BETWEEN 1 AND 512 AND OCTET_LENGTH(why) BETWEEN 1 AND 512),
  CONSTRAINT chk_mycarlos_upload_request_limits CHECK (max_files BETWEEN 1 AND 10 AND max_bytes >= 1),
  CONSTRAINT chk_mycarlos_upload_request_window CHECK (
    created_at >= 0 AND expires_at > created_at AND expires_at - created_at <= 2592000),
  CONSTRAINT chk_mycarlos_upload_request_versions CHECK (row_version >= 0 AND state_changed_at >= 0),
  CONSTRAINT chk_mycarlos_upload_request_bytes CHECK (OCTET_LENGTH(signed_request) BETWEEN 1 AND 4096)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- One send the upload-sync job claimed from the portal. CARLOS keys its own filing on
-- (device_key_id, message_id, chain_head): the same triple again re-issues the stored acknowledgement
-- byte for byte and files nothing twice; the same (device_key_id, message_id) with another chain head
-- is a signed refusal (duplicate_message), which the unique key below cannot hold, so the service
-- checks it first. request_id is null for an any-time message.
CREATE TABLE mycarlos_inbound_send (
  id BIGINT NOT NULL AUTO_INCREMENT,
  clinic_id VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  device_key_id CHAR(43) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  message_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  chain_head CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  request_id BIGINT NULL,
  demographic_no INT NOT NULL,
  accepted_device_id BIGINT NOT NULL,
  state VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'claimed',
  refusal_reason VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
  file_count SMALLINT NOT NULL DEFAULT 0,
  total_bytes BIGINT NOT NULL DEFAULT 0,
  routed_provider_no VARCHAR(6) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL,
  message_row_id INT NULL,
  device_created_at BIGINT NOT NULL,
  device_expires_at BIGINT NOT NULL,
  claimed_at BIGINT NOT NULL,
  finished_at BIGINT NULL,
  ack_sha256 BINARY(32) NULL,
  signed_ack VARBINARY(4096) NULL,
  row_version BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uq_mycarlos_inbound_send_identity (clinic_id, device_key_id, message_id, chain_head),
  KEY ix_mycarlos_inbound_send_message (clinic_id, device_key_id, message_id),
  KEY ix_mycarlos_inbound_send_request (request_id, state),
  KEY ix_mycarlos_inbound_send_patient (demographic_no, state),
  KEY ix_mycarlos_inbound_send_scan (state, claimed_at),
  CONSTRAINT fk_mycarlos_inbound_send_demographic FOREIGN KEY (demographic_no)
    REFERENCES demographic(demographic_no),
  CONSTRAINT fk_mycarlos_inbound_send_device FOREIGN KEY (accepted_device_id)
    REFERENCES mycarlos_accepted_device(id),
  CONSTRAINT fk_mycarlos_inbound_send_request FOREIGN KEY (request_id) REFERENCES mycarlos_upload_request(id),
  CONSTRAINT chk_mycarlos_inbound_send_state CHECK (state IN
    ('claimed','quarantined','pending_scan','scanner_unavailable','clean','rejected','filed','refused')),
  CONSTRAINT chk_mycarlos_inbound_send_patient CHECK (demographic_no > 0 AND accepted_device_id > 0),
  CONSTRAINT chk_mycarlos_inbound_send_counts CHECK (file_count >= 0 AND total_bytes >= 0 AND row_version >= 0),
  CONSTRAINT chk_mycarlos_inbound_send_times CHECK (
    device_created_at >= 0 AND device_expires_at >= device_created_at AND claimed_at >= 0),
  CONSTRAINT chk_mycarlos_inbound_send_ack CHECK (
    (signed_ack IS NULL AND ack_sha256 IS NULL)
    OR (signed_ack IS NOT NULL AND ack_sha256 IS NOT NULL AND OCTET_LENGTH(signed_ack) BETWEEN 1 AND 4096)),
  CONSTRAINT chk_mycarlos_inbound_send_refusal CHECK (
    (state = 'refused' AND refusal_reason IS NOT NULL) OR (state <> 'refused' AND refusal_reason IS NULL)),
  CONSTRAINT chk_mycarlos_inbound_send_filed CHECK (
    state <> 'filed' OR (message_row_id IS NOT NULL AND signed_ack IS NOT NULL AND finished_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- One row per file of a send: its own scan result, since the message stays in quarantine until every
-- file is clean. quarantine_token names the file under the quarantine folder (a generated name, never
-- the patient's file name, which is not kept here).
CREATE TABLE mycarlos_inbound_send_file (
  id BIGINT NOT NULL AUTO_INCREMENT,
  send_id BIGINT NOT NULL,
  ordinal SMALLINT NOT NULL,
  attachment_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  media_type VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  plain_bytes BIGINT NOT NULL,
  plain_sha256 BINARY(32) NOT NULL,
  scan_state VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'pending_scan',
  scan_backend VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
  scanned_at BIGINT NULL,
  quarantine_token CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
  document_no INT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_mycarlos_inbound_send_file_place (send_id, ordinal),
  UNIQUE KEY uq_mycarlos_inbound_send_file_attachment (send_id, attachment_id),
  KEY ix_mycarlos_inbound_send_file_scan (scan_state),
  CONSTRAINT fk_mycarlos_inbound_send_file_send FOREIGN KEY (send_id) REFERENCES mycarlos_inbound_send(id),
  CONSTRAINT chk_mycarlos_inbound_send_file_scan CHECK (scan_state IN
    ('pending_scan','scanner_unavailable','clean','rejected')),
  CONSTRAINT chk_mycarlos_inbound_send_file_size CHECK (ordinal >= 0 AND plain_bytes >= 0),
  CONSTRAINT chk_mycarlos_inbound_send_file_scanned CHECK (
    (scan_state IN ('clean','rejected') AND scan_backend IS NOT NULL AND scanned_at IS NOT NULL)
    OR (scan_state IN ('pending_scan','scanner_unavailable') AND scanned_at IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Security objects.
--   _portal.upload_request -> portal.upload_request.manage: create or withdraw an upload request. Any
--     role may be given it from Administration; the doctor and nurse roles have it by default (the
--     contract's decision 7).
--   _mycarlos_inbox: see the queue of messages patients sent, and accept or reject one. Administrator
--     by default; the clinic's owner group is named separately in settings.
INSERT IGNORE INTO secObjectName (objectName, description, orgapplicable) VALUES
    ('_portal.upload_request', 'Ask a patient to send files through myCarlos', '0'),
    ('_mycarlos_inbox', 'Review messages and files patients sent through myCarlos', '0');

INSERT IGNORE INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no) VALUES
    ('admin', '_portal.upload_request', 'x', 0, '999998'),
    ('doctor', '_portal.upload_request', 'x', 0, '999998'),
    ('nurse', '_portal.upload_request', 'x', 0, '999998'),
    ('admin', '_mycarlos_inbox', 'x', 0, '999998');
