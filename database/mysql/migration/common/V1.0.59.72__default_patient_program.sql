-- Program identity is independent of facilities and legacy CAISI admissions.
CREATE TABLE IF NOT EXISTS program_info (
    program_id INT NOT NULL,
    name VARCHAR(70) NOT NULL,
    PRIMARY KEY (program_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

INSERT INTO program_info (program_id, name) VALUES (0, 'CARLOS')
ON DUPLICATE KEY UPDATE name = VALUES(name);

ALTER TABLE demographic ADD COLUMN IF NOT EXISTS program_id INT NOT NULL DEFAULT 0;
