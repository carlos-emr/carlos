-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
-- Read-only MariaDB profile. Execute on a consistent snapshot. Never emit individual values.
-- CHAR padding already removed by the server cannot be distinguished from the original input.
WITH raw_values AS (
    SELECT 'appointment.bookingSource' AS field_name, BINARY `bookingSource` AS stored, BINARY 'OSCAR' AS valid_names FROM `appointment`
    UNION ALL
    SELECT 'appointmentArchive.bookingSource' AS field_name, BINARY `bookingSource` AS stored, BINARY 'OSCAR' AS valid_names FROM `appointmentArchive`
    UNION ALL
    SELECT 'ClientLink.linkType' AS field_name, BINARY `linkType` AS stored, BINARY 'HNR,OSCAR_CAISI' AS valid_names FROM `ClientLink`
    UNION ALL
    SELECT 'DigitalSignature.ModuleType' AS field_name, BINARY `ModuleType` AS stored, BINARY 'CONSULTATION,E_FORM,PRESCRIPTION' AS valid_names FROM `DigitalSignature`
    UNION ALL
    SELECT 'emailAttachment.documentType' AS field_name, BINARY `documentType` AS stored, BINARY 'EFORM,DOC,LAB,FORM,HRM' AS valid_names FROM `emailAttachment`
    UNION ALL
    SELECT 'emailConfig.emailProvider' AS field_name, BINARY `emailProvider` AS stored, BINARY 'GMAIL,OUTLOOK,SENDGRID,LOCAL' AS valid_names FROM `emailConfig`
    UNION ALL
    SELECT 'emailConfig.emailType' AS field_name, BINARY `emailType` AS stored, BINARY 'SMTP,API' AS valid_names FROM `emailConfig`
    UNION ALL
    SELECT 'emailLog.chartDisplayOption' AS field_name, BINARY `chartDisplayOption` AS stored, BINARY 'WITHOUT_NOTE,WITH_FULL_NOTE' AS valid_names FROM `emailLog`
    UNION ALL
    SELECT 'emailLog.status' AS field_name, BINARY `status` AS stored, BINARY 'SUCCESS,FAILED,RESOLVED,UNCONFIRMED' AS valid_names FROM `emailLog`
    UNION ALL
    SELECT 'emailLog.transactionType' AS field_name, BINARY `transactionType` AS stored, BINARY 'EFORM,CONSULTATION,TICKLER,DIRECT' AS valid_names FROM `emailLog`
    UNION ALL
    SELECT 'fax_config.providerType' AS field_name, BINARY `providerType` AS stored, BINARY 'MIDDLEWARE,SRFAX' AS valid_names FROM `fax_config`
    UNION ALL
    SELECT 'faxes.status' AS field_name, BINARY `status` AS stored, BINARY 'RECEIVED,SENT,COMPLETE,ERROR,WAITING,CANCELLED,RESOLVED,UNKNOWN,RESENT' AS valid_names FROM `faxes`
    UNION ALL
    SELECT 'HnrDataValidation.validationType' AS field_name, BINARY `validationType` AS stored, BINARY 'PICTURE,HC_INFO,OTHER' AS valid_names FROM `HnrDataValidation`
    UNION ALL
    SELECT 'tickler.priority' AS field_name, BINARY `priority` AS stored, BINARY 'High,Normal,Low' AS valid_names FROM `tickler`
    UNION ALL
    SELECT 'tickler.status' AS field_name, BINARY `status` AS stored, BINARY 'A,C,D' AS valid_names FROM `tickler`
    UNION ALL
    SELECT 'tickler_update.status' AS field_name, BINARY `status` AS stored, BINARY 'A,C,D' AS valid_names FROM `tickler_update`
), categories AS (
    SELECT field_name, CASE
        WHEN stored IS NULL THEN 'null'
        WHEN LENGTH(stored) = 0 THEN 'empty'
        WHEN stored REGEXP '^[[:space:]]+$' THEN 'whitespace'
        WHEN FIND_IN_SET(stored, valid_names) > 0 THEN 'exact'
        WHEN FIND_IN_SET(BINARY REGEXP_REPLACE(stored, '^[[:space:]]+|[[:space:]]+$', ''), valid_names) > 0 THEN 'padded'
        WHEN FIND_IN_SET(BINARY LOWER(CONVERT(stored USING utf8mb4)),
                         BINARY LOWER(CONVERT(valid_names USING utf8mb4))) > 0 THEN 'case_variant'
        ELSE 'unknown'
    END AS category
    FROM raw_values
)
SELECT field_name, category, COUNT(*) AS row_count
FROM categories GROUP BY field_name, category ORDER BY field_name, category;
