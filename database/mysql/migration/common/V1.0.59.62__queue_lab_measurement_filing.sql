-- SPDX-License-Identifier: GPL-2.0-or-later
-- Commit pending chart filing with the uploaded HL7 report and its checksum.
-- The CARLOS target schema creates HL7 messages in InnoDB before OSCAR 19 data is imported.
CREATE TABLE IF NOT EXISTS labMeasurementFilingQueue (
    lab_no INT NOT NULL,
    patient_no INT NOT NULL,
    next_attempt_at TIMESTAMP NULL DEFAULT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL DEFAULT 'system',
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (lab_no),
    CONSTRAINT fk_lab_measurement_filing_message FOREIGN KEY (lab_no)
        REFERENCES hl7TextMessage (lab_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
