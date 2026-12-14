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
    0, 1, 0,
    0, 0, 0, 0,
    0, NOW(), 0,
    0, 0, 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `Facility`);

INSERT INTO `SystemPreferences` (`name`, `value`, `updateDate`)
SELECT
    'enable_digital_signatures',
    CASE WHEN COALESCE(MAX(COALESCE(f.`enableDigitalSignatures`, 0)), 1) <> 0 THEN 'true' ELSE 'false' END,
    NOW()
FROM `Facility` f
WHERE (f.`disabled` = 0 OR NOT EXISTS (SELECT 1 FROM `Facility` active_f WHERE active_f.`disabled` = 0))
  AND NOT EXISTS (
      SELECT 1 FROM `SystemPreferences` WHERE `name` = 'enable_digital_signatures'
  )
HAVING COUNT(*) > 0;

INSERT INTO `SystemPreferences` (`name`, `value`, `updateDate`)
SELECT
    'rx_interaction_warning_level',
    CAST(COALESCE(MIN(CASE WHEN f.`rxInteractionWarningLevel` BETWEEN 0 AND 4 THEN f.`rxInteractionWarningLevel` ELSE 0 END), 0) AS CHAR),
    NOW()
FROM `Facility` f
WHERE (f.`disabled` = 0 OR NOT EXISTS (SELECT 1 FROM `Facility` active_f WHERE active_f.`disabled` = 0))
  AND NOT EXISTS (
      SELECT 1 FROM `SystemPreferences` WHERE `name` = 'rx_interaction_warning_level'
  )
HAVING COUNT(*) > 0;

INSERT INTO `SystemPreferences` (`name`, `value`, `updateDate`)
SELECT
    'enable_group_notes',
    CASE WHEN COALESCE(MAX(COALESCE(f.`enableGroupNotes`, 0)), 0) <> 0 THEN 'true' ELSE 'false' END,
    NOW()
FROM `Facility` f
WHERE (f.`disabled` = 0 OR NOT EXISTS (SELECT 1 FROM `Facility` active_f WHERE active_f.`disabled` = 0))
  AND NOT EXISTS (
      SELECT 1 FROM `SystemPreferences` WHERE `name` = 'enable_group_notes'
  )
HAVING COUNT(*) > 0;

INSERT INTO `SystemPreferences` (`name`, `value`, `updateDate`)
SELECT
    'enable_encounter_time',
    CASE WHEN COALESCE(MAX(COALESCE(f.`enableEncounterTime`, 0)), 0) <> 0 THEN 'true' ELSE 'false' END,
    NOW()
FROM `Facility` f
WHERE (f.`disabled` = 0 OR NOT EXISTS (SELECT 1 FROM `Facility` active_f WHERE active_f.`disabled` = 0))
  AND NOT EXISTS (
      SELECT 1 FROM `SystemPreferences` WHERE `name` = 'enable_encounter_time'
  )
HAVING COUNT(*) > 0;
