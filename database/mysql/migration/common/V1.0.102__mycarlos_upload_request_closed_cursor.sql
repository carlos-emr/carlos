-- myCarlos send (#282, slice 2a): the clinic's place in the portal's list of upload requests that closed
-- without a send (declined by the patient, or expired). Contract: carlos-portal send-job routes version 2,
-- POST /internal/carlos/mycarlos/upload-requests/closed {after, limit}: the portal numbers each closed request
-- (seq, unique per clinic) and CARLOS asks for the ones after the last number it recorded.
--
-- NUMBER: V1.0.102 is the number claimed for this file (V1.0.101 is #6172's sms_transaction.expires_at). It
-- must apply after the 1e kit's V1.0.100__mycarlos_send_any_time_and_states.sql (which itself follows the 1d
-- kit's V1.0.99). If the number has to change at merge, keep the bytes, and regenerate the schema contracts and
-- the CDS catalogue hashes with the repo's own tools (never by hand; CI byte-compares them).
--
-- One row per clinic. No row means 0 (nothing recorded yet). The application moves closed_through forward in
-- the same transaction that records the page's declines and expiries on mycarlos_upload_request, whose state
-- CHECK (V1.0.99) already allows 'declined' and 'expired'. No patient, reference or time is kept here. No table
-- is created by runtime application code.

-- Like V1.0.85, V1.0.86, V1.0.99 and V1.0.100, refuse rather than skip what already exists: a database that
-- applied a draft of this file must be inspected, not silently left with the old shape.
DELIMITER //
CREATE PROCEDURE migrate_mycarlos_send_v102_preflight()
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()
      AND TABLE_NAME='mycarlos_upload_request_closed_cursor') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='myCarlos closed-request cursor already exists; inspect partial DDL before Flyway repair';
  END IF;
END//
CALL migrate_mycarlos_send_v102_preflight()//
DROP PROCEDURE migrate_mycarlos_send_v102_preflight//
DELIMITER ;

CREATE TABLE mycarlos_upload_request_closed_cursor (
  clinic_id VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  closed_through BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (clinic_id),
  CONSTRAINT chk_mycarlos_upload_request_closed_cursor CHECK (closed_through >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
