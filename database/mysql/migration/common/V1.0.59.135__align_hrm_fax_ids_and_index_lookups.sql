-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-or-later

-- Preserve malformed identifiers for clinic reconciliation. Never attach a
-- record to ID zero (or a numeric prefix) by implicit MariaDB conversion.
CREATE TABLE IF NOT EXISTS LegacyIdentifierReview (
    sourceTable VARCHAR(64) NOT NULL,
    sourceId INT NOT NULL,
    sourceColumn VARCHAR(64) NOT NULL,
    originalValue VARCHAR(20) NOT NULL,
    PRIMARY KEY (sourceTable, sourceId, sourceColumn)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

DELIMITER $$
BEGIN NOT ATOMIC
    DECLARE parse_id TEXT;
    DECLARE previous_mode TEXT DEFAULT @@SESSION.sql_mode;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        SET SESSION sql_mode = previous_mode;
        RESIGNAL;
    END;
    SET SESSION sql_mode = 'STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO,ALLOW_INVALID_DATES';

    -- All identifiers below are literals. Test syntax before casting, and
    -- use exact decimal arithmetic for strings wider than a signed BIGINT.
    FOR field IN (
        SELECT 'HRMDocumentToDemographic' AS tbl, 'id' AS pk, 'demographicNo' AS col
        UNION ALL SELECT 'HRMDocumentToDemographic', 'id', 'hrmDocumentId'
        UNION ALL SELECT 'HRMDocumentToProvider', 'id', 'hrmDocumentId'
        UNION ALL SELECT 'FaxClientLog', 'faxLogId', 'requestId'
        UNION ALL SELECT 'FaxClientLog', 'faxLogId', 'faxId'
    ) DO
        SET parse_id = CONCAT(
            'CASE WHEN TRIM(s.', field.col, ') REGEXP ''^[+-]?[0-9]+$'' ',
            'AND INSTR(s.', field.col, ', CHAR(10)) = 0 THEN CASE WHEN CAST(TRIM(s.',
            field.col, ') AS DECIMAL(20,0)) BETWEEN -2147483648 AND 2147483647 ',
            'THEN CAST(TRIM(s.', field.col, ') AS SIGNED) END END');
        -- Retain noncanonical spellings too, including leading zeroes and signs.
        EXECUTE IMMEDIATE CONCAT(
            'INSERT INTO LegacyIdentifierReview (sourceTable, sourceId, sourceColumn, originalValue) ',
            'SELECT ?, s.', field.pk, ', ?, s.', field.col, ' FROM ', field.tbl, ' s ',
            'WHERE NOT (BINARY s.', field.col, ' <=> BINARY (', parse_id, ')) ',
            'ON DUPLICATE KEY UPDATE sourceId = VALUES(sourceId)'
        ) USING field.tbl, field.col;
        EXECUTE IMMEDIATE CONCAT(
            'UPDATE ', field.tbl, ' s JOIN LegacyIdentifierReview r ON r.sourceId = s.', field.pk,
            ' SET s.', field.col, ' = ', parse_id, ' WHERE r.sourceTable = ? AND r.sourceColumn = ? ',
            'AND BINARY r.originalValue = BINARY s.', field.col
        ) USING field.tbl, field.col;
    END FOR;

    ALTER TABLE HRMDocumentToDemographic
        MODIFY COLUMN demographicNo INT(11) DEFAULT NULL,
        MODIFY COLUMN hrmDocumentId INT(11) DEFAULT NULL;
    ALTER TABLE HRMDocumentToProvider
        MODIFY COLUMN hrmDocumentId INT(11) DEFAULT NULL;
    ALTER TABLE FaxClientLog
        MODIFY COLUMN requestId INT(11) DEFAULT NULL,
        MODIFY COLUMN faxId INT(11) DEFAULT NULL,
        ADD INDEX IF NOT EXISTS idx_fax_log_fax (faxId),
        ADD INDEX IF NOT EXISTS idx_fax_log_request_time (requestId, startTime);
    SET SESSION sql_mode = previous_mode;
END$$
DELIMITER ;

ALTER TABLE secObjPrivilege ADD INDEX IF NOT EXISTS idx_privilege_object_role (objectName, roleUserGroup);
ALTER TABLE serviceSpecialists ADD INDEX IF NOT EXISTS idx_service_specialist (serviceId, specId);
ALTER TABLE ProviderPreferenceAppointmentScreenForm ADD INDEX IF NOT EXISTS idx_screen_form_provider (providerNo);
ALTER TABLE ProviderPreferenceAppointmentScreenEForm ADD INDEX IF NOT EXISTS idx_screen_eform_provider (providerNo);
ALTER TABLE ProviderPreferenceAppointmentScreenQuickLink ADD INDEX IF NOT EXISTS idx_screen_link_provider (providerNo);
