-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
-- GAD7 and CRL: bind the two seeded measurement types to the numeric rule they need.
--
-- The seed (on/V1.0.2 and bc/V1.0.2) gives GAD7 rule 20 and CRL rule 24. Those numbers come from a
-- database that held numeric rules there; the seed itself ends at rule 17. measurementType.validation
-- has no foreign key, so the ids stayed open until the startup flowsheet import added rules of its
-- own: on a fresh install 20 became 'Yes' and 24 'Provided/Revised/Reviewed', and every GAD-7 score
-- was refused, together with the readings entered beside it.
--
-- Location: common/. Both province data files seed the two types.
--
-- GAD-7 totals run from 0 to 21. CRL takes the rule it had where the ids came from: 0 or more.
-- A type is changed only while its rule is missing or is exactly the one the import left there. The
-- id alone proves nothing: a database adopted from OSCAR can hold a correct rule 20, and a clinic
-- can have chosen another. Stored readings are not touched.
--
-- Rules are found by definition, never by id or name (validations.id is auto-increment). The ids are
-- compared as text with an explicit collation, so that neither the client's collation nor a
-- validation text that is no number stops the migration.
--
-- Idempotent: a second run finds no type to change and adds no rule.

SET @carlos_gad7_types = (
    SELECT COUNT(*) FROM `measurementType` t
    LEFT JOIN `validations` v ON CAST(v.`id` AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_bin = t.`validation`
    WHERE t.`type` = 'GAD7' AND (v.`id` IS NULL OR v.`regularExp` = 'Yes'));

INSERT INTO `validations` (`name`, `maxValue1`, `minValue`, `isNumeric`)
SELECT 'Numeric Value: 0 to 21', 21, 0, 1
FROM DUAL
WHERE @carlos_gad7_types > 0
  AND NOT EXISTS (
    SELECT 1 FROM `validations`
    WHERE `isNumeric` = 1 AND `minValue` = 0 AND `maxValue1` = 21
      AND COALESCE(`regularExp`, '') = '' AND COALESCE(`minLength`, 0) = 0 AND COALESCE(`maxLength`, 0) = 0
      AND COALESCE(`isTrue`, 0) = 0 AND COALESCE(`isDate`, 0) = 0);

SET @carlos_gad7_rule = (
    SELECT MIN(`id`) FROM `validations`
    WHERE `isNumeric` = 1 AND `minValue` = 0 AND `maxValue1` = 21
      AND COALESCE(`regularExp`, '') = '' AND COALESCE(`minLength`, 0) = 0 AND COALESCE(`maxLength`, 0) = 0
      AND COALESCE(`isTrue`, 0) = 0 AND COALESCE(`isDate`, 0) = 0);

UPDATE `measurementType` t
LEFT JOIN `validations` v ON CAST(v.`id` AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_bin = t.`validation`
SET t.`validation` = @carlos_gad7_rule
WHERE t.`type` = 'GAD7' AND (v.`id` IS NULL OR v.`regularExp` = 'Yes');

-- A maximum of 0 means no maximum (rule 14 of the seed: 'Numeric Value greater than or equal to 0').
SET @carlos_crl_types = (
    SELECT COUNT(*) FROM `measurementType` t
    LEFT JOIN `validations` v ON CAST(v.`id` AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_bin = t.`validation`
    WHERE t.`type` = 'CRL' AND (v.`id` IS NULL OR v.`regularExp` = 'Provided|Revised|Reviewed'));

INSERT INTO `validations` (`name`, `maxValue1`, `minValue`, `isNumeric`)
SELECT 'Numeric Value greater than or equal to 0', 0, 0, 1
FROM DUAL
WHERE @carlos_crl_types > 0
  AND NOT EXISTS (
    SELECT 1 FROM `validations`
    WHERE `isNumeric` = 1 AND `minValue` = 0 AND COALESCE(`maxValue1`, 0) = 0
      AND COALESCE(`regularExp`, '') = '' AND COALESCE(`minLength`, 0) = 0 AND COALESCE(`maxLength`, 0) = 0
      AND COALESCE(`isTrue`, 0) = 0 AND COALESCE(`isDate`, 0) = 0);

SET @carlos_crl_rule = (
    SELECT MIN(`id`) FROM `validations`
    WHERE `isNumeric` = 1 AND `minValue` = 0 AND COALESCE(`maxValue1`, 0) = 0
      AND COALESCE(`regularExp`, '') = '' AND COALESCE(`minLength`, 0) = 0 AND COALESCE(`maxLength`, 0) = 0
      AND COALESCE(`isTrue`, 0) = 0 AND COALESCE(`isDate`, 0) = 0);

UPDATE `measurementType` t
LEFT JOIN `validations` v ON CAST(v.`id` AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_bin = t.`validation`
SET t.`validation` = @carlos_crl_rule
WHERE t.`type` = 'CRL' AND (v.`id` IS NULL OR v.`regularExp` = 'Provided|Revised|Reviewed');

SET @carlos_gad7_types = NULL, @carlos_gad7_rule = NULL, @carlos_crl_types = NULL, @carlos_crl_rule = NULL;
