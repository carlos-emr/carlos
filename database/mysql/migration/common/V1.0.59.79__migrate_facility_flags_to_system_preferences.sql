-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
-- Migrate the 4 active clinic feature flags from legacy `Facility` to `SystemPreferences`
-- (`CLINIC_SETTINGS_KEYS`) and guarantee at least one default `Facility` row exists to satisfy
-- legacy foreign key constraints (e.g., `DigitalSignature.facilityId`, `admission.facility_id`,
-- `program.facilityId`).
--
-- Explicit TINYINT(1) -> 'true'/'false' conversion is required because
-- SystemPreferencesDaoImpl.isReadBooleanPreference() uses Boolean.parseBoolean().

INSERT INTO `Facility` (
    `name`, `description`, `hic`, `disabled`, `orgId`, `sectorId`,
    `enableHealthNumberRegistry`, `enableDigitalSignatures`, `ocanServiceOrgNumber`,
    `enableOcanForms`, `enableCbiForm`, `enableAnonymous`, `enablePhoneEncounter`,
    `enableGroupNotes`, `lastUpdated`, `enableEncounterTime`,
    `enableEncounterTransportationTime`, `rxInteractionWarningLevel`, `displayAllVacancies`
)
SELECT
    'Default Clinic', 'Default Clinic Facility', 0, 0, 0, 0,
    0, 0, 0,
    0, 0, 0, 0,
    0, NOW(), 0,
    0, 0, 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `Facility`);

INSERT INTO `SystemPreferences` (`name`, `value`, `updateDate`)
SELECT
    'enable_digital_signatures',
    CASE WHEN COALESCE(f.`enableDigitalSignatures`, 0) <> 0 THEN 'true' ELSE 'false' END,
    NOW()
FROM (
    SELECT `enableDigitalSignatures`
    FROM `Facility`
    ORDER BY `disabled` ASC, `id` ASC
    LIMIT 1
) f
WHERE NOT EXISTS (
    SELECT 1 FROM `SystemPreferences` WHERE `name` = 'enable_digital_signatures'
);

INSERT INTO `SystemPreferences` (`name`, `value`, `updateDate`)
SELECT
    'rx_interaction_warning_level',
    CAST(COALESCE(f.`rxInteractionWarningLevel`, 0) AS CHAR),
    NOW()
FROM (
    SELECT `rxInteractionWarningLevel`
    FROM `Facility`
    ORDER BY `disabled` ASC, `id` ASC
    LIMIT 1
) f
WHERE NOT EXISTS (
    SELECT 1 FROM `SystemPreferences` WHERE `name` = 'rx_interaction_warning_level'
);

INSERT INTO `SystemPreferences` (`name`, `value`, `updateDate`)
SELECT
    'enable_group_notes',
    CASE WHEN COALESCE(f.`enableGroupNotes`, 0) <> 0 THEN 'true' ELSE 'false' END,
    NOW()
FROM (
    SELECT `enableGroupNotes`
    FROM `Facility`
    ORDER BY `disabled` ASC, `id` ASC
    LIMIT 1
) f
WHERE NOT EXISTS (
    SELECT 1 FROM `SystemPreferences` WHERE `name` = 'enable_group_notes'
);

INSERT INTO `SystemPreferences` (`name`, `value`, `updateDate`)
SELECT
    'enable_encounter_time',
    CASE WHEN COALESCE(f.`enableEncounterTime`, 0) <> 0 THEN 'true' ELSE 'false' END,
    NOW()
FROM (
    SELECT `enableEncounterTime`
    FROM `Facility`
    ORDER BY `disabled` ASC, `id` ASC
    LIMIT 1
) f
WHERE NOT EXISTS (
    SELECT 1 FROM `SystemPreferences` WHERE `name` = 'enable_encounter_time'
);
