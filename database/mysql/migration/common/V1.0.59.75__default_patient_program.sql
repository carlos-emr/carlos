-- Program identity is independent of facilities and legacy CAISI admissions.
CREATE TABLE IF NOT EXISTS program_info (
    program_id INT NOT NULL,
    name VARCHAR(70) NOT NULL,
    PRIMARY KEY (program_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

INSERT IGNORE INTO program_info (program_id, name) VALUES (0, 'CARLOS');
UPDATE program_info SET name = 'CARLOS' WHERE program_id = 0 AND CAST(name AS BINARY) <> CAST('CARLOS' AS BINARY);

ALTER TABLE demographic ADD COLUMN IF NOT EXISTS program_id INT NOT NULL DEFAULT 0;
