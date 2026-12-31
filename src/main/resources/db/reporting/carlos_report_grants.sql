-- Copyright (c) 2026 CARLOS Contributors.
-- SPDX-License-Identifier: AGPL-3.0-or-later
--
-- Query by Example reporting account: table classification and grant sync (issue #3372).
--
-- Query by Example runs every submitted SELECT as a dedicated read-only database account
-- (`carlos_report` unless @carlos_report_user names another), never as the application
-- account. This file is the one place that decides what that account may read. It lists
-- every CARLOS table as `reportable` or `restricted`, then rebuilds the account's privileges
-- from that list. See docs/query-by-example-least-privilege.md.
--
-- HOW TO RUN IT
--   As a MariaDB administrator, with the CARLOS schema as the default database, after the
--   account exists:
--
--     mariadb --protocol=socket --user=root carlos < carlos_report_grants.sql
--
--   On a packaged install `carlos-ctl db-users` and `carlos-ctl db-migrate` run the copy
--   shipped in the deployed webapp (WEB-INF/classes/db/reporting/). The devcontainer runs it
--   when it builds its database. Running it again is safe and is how a change to this list
--   reaches the database: every run revokes everything the account holds, then grants the
--   current list.
--
-- THE RULES
--   * Only a `reportable` table that EXISTS in the selected schema is granted, and only
--     SELECT. A table that a later migration adds stays unreadable until it is listed here;
--     QueryByExampleReportingClassificationUnitTest fails the build until it is.
--   * A `restricted` table holds credentials, tokens, keys, live session identifiers or
--     integration configuration. It is never granted, and
--     QueryByExampleSqlValidator.SECURITY_SENSITIVE_TABLES must name the same tables, so the
--     application refuses them too.
--   * `excluded_columns` hides one or more secret columns of an otherwise reportable table:
--     every other column is granted. The database then refuses `SELECT *` on that table, so
--     a report names the columns it needs.
--   * The reserved import_archived_ entry hides every column whose name starts with it. An
--     OSCAR 19 import gives that name to a source column CARLOS has no place for, a clinic's
--     own additions included, and nobody has reviewed those for reporting. Every reportable
--     table the importer copies or merges carries the entry, so its other columns are granted
--     by name even before an import: a column the import adds is never readable. CARLOS then
--     writes out `SELECT *` as the granted columns.
--     Also list the known preserved columns by name: carlos-ctl check matches exact names.
--     QueryByExampleReportingClassificationUnitTest fails the build when either is missing.
--   * The account may hold at most 6 connections, and each statement may run for at most
--     30 seconds. The application stops a query after 15 seconds; this limit is the fallback
--     if that cancel fails.
--   * Nothing else is granted: no writes, no DDL, no FILE, no PROCESS, no routines and no
--     other schema. Roles and PROXY grants held by the account are revoked.
--   * The run refuses to grant anything while PUBLIC holds privileges reaching the schema.
--     It revokes the account's own privileges first, so a refused run leaves it with none.
--
-- ROW FORMAT (tests and tooling parse it, so keep one row per line)
--   ('<table>', 'reportable', NULL, NULL),
--   ('<table>', 'reportable', '<column>[,<column>]', '<why the columns are hidden>'),
--   ('<table>', 'reportable', 'import_archived_', '<why the columns are hidden>'),
--   ('<table>', 'restricted', NULL, '<why the table is never reportable>'),
--   Names are written exactly as the schema spells them. Reasons are plain text with no quotes.

SET SESSION sql_log_bin = 0;
-- Most tables are granted by column. A server configured with a shorter limit would cut the lists.
SET SESSION group_concat_max_len = 1048576;

DROP TEMPORARY TABLE IF EXISTS carlos_report_tables;
CREATE TEMPORARY TABLE carlos_report_tables (
    table_name VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL PRIMARY KEY,
    access ENUM('reportable', 'restricted') NOT NULL,
    excluded_columns VARCHAR(512) NULL,
    reason VARCHAR(255) NULL
) ENGINE = MEMORY;

INSERT INTO carlos_report_tables (table_name, access, excluded_columns, reason) VALUES
('access_type', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('admission', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('agency', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('allergies', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('app_lookuptable', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('app_lookuptable_fields', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('AppDefinition', 'restricted', NULL, 'External application definitions; config holds integration consumer keys and secrets'),
('appointment', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('appointment_status', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('appointmentArchive', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('AppointmentSearch', 'restricted', NULL, 'Provider booking rules and private XML configuration'),
('appointmentType', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('AppUser', 'restricted', NULL, 'Per-provider authentication data for external applications'),
('batch_billing', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('batchEligibility', 'reportable', NULL, NULL),
('bcpEligibleCodes', 'reportable', NULL, NULL),
('bed', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('bed_type', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('bill_recipients', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billactivity', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billcenter', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_cdm_service_codes', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_filename_import', 'reportable', NULL, NULL),
('billing_history', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_msp_servicecode_times', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_3rdPartyAddress', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_cheader1', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_cheader2', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_diskname', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_eareport', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_errorCode', 'reportable', NULL, NULL),
('billing_on_ext', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_favourite', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_filename', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_header', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_item', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_item_payment', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_payment', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_premium', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_proc', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_repo', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_on_transaction', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_payment_type', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_preferences', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_private_transactions', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_service_code_conditions', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billing_trayfees', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billingdetail', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billinginr', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billinglocation', 'reportable', NULL, NULL),
('billingmaster', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billingnote', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billingperclimit', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billingreferral', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billingservice', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billingstatus_types', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billingtypes', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('billingvisit', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('caisi_form', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('caisi_form_data', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('caisi_form_data_tmpsave', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('caisi_form_instance', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('caisi_role', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('casemgmt_cpp', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('casemgmt_issue', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('casemgmt_issue_notes', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('casemgmt_note', 'reportable', 'password,import_archived_', 'Legacy note-lock password column, plaintext in imported OSCAR data'),
('casemgmt_note_ext', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('casemgmt_note_link', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('casemgmt_note_lock', 'restricted', NULL, 'Live HTTP session identifiers of clinicians editing notes'),
('casemgmt_tmpsave', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('CdsClientForm', 'reportable', 'import_archived_,import_archived_serviceInitiationDate', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('cds_export_attempt', 'restricted', NULL, 'Protected export artifact and active-download ownership; use authorized CDS workflows'),
('cds_export_event', 'restricted', NULL, 'Protected export disclosure and lifecycle audit; use authorized CDS workflows'),
('cds_export_held_patient', 'restricted', NULL, 'Protected export record of patients held back from a package; use authorized CDS workflows'),
('cds_export_run', 'restricted', NULL, 'Protected export requests and artifact ownership; use authorized CDS workflows'),
('cds_import_admission', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_checkpoint', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_dependency', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_diagnostic', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_event', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_field', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_file', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_file_reference', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_identity', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_lineage', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_patient', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_preparation', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_review', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_run', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_unit', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_import_upload', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('cds_laboratory_result', 'restricted', NULL, 'Protected import evidence or source-restricted clinical data; use authorized CDS workflows'),
('CdsClientFormData', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('CdsFormOption', 'reportable', NULL, NULL),
('CdsHospitalisationDays', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('chartspace_layout', 'reportable', NULL, NULL),
('client_image', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('client_referral', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ClientLink', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('clinic', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('clinic_location', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('clinic_nbr', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('clinical_program', 'reportable', NULL, NULL),
('clinical_program_referral', 'restricted', NULL, 'Clinical program referrals may include confidential behavioral health programs; use authorized program workflows'),
('clinical_program_staff', 'reportable', NULL, NULL),
('cms_context_log', 'restricted', NULL, 'Private clinical context audit records'),
('cms_context_session', 'restricted', NULL, 'Private clinical context session state'),
('config_Immunization', 'reportable', NULL, NULL),
('Consent', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('Consent_migration_audit', 'reportable', NULL, NULL),
('consentType', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('consultationRequestExt', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('consultationRequestExtArchive', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the consultationRequestExtArchive schema'),
('consultationRequests', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('consultationRequestsArchive', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the consultationRequestsArchive schema'),
('consultationResponse', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('consultationServices', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('consultdocs', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('consultResponseDoc', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('Contact', 'reportable', 'import_archived_,import_archived_programNo', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ContactSpecialty', 'reportable', NULL, NULL),
('country_codes', 'reportable', NULL, NULL),
('criteria', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('criteria_selection_option', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('criteria_type', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('criteria_type_option', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('cssStyles', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_billingservice', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_billingservice_age_rules', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_billingservice_premium', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_billingservice_sex_rules', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_billingtype', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_diagcode', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_doc_class', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_doctype', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_document', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_frequency', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_servicecodes_dxcodes', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ctl_specialinstructions', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('CtlRelationships', 'reportable', NULL, NULL),
('custom_filter', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('custom_filter_assignees', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('custom_filter_providers', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('CVCImmunization', 'reportable', 'import_archived_,import_archived_typicalDose,import_archived_typicalDoseUofM,import_archived_route,import_archived_strength,import_archived_shelfStatus', 'Preserved OSCAR vaccine details outside the live catalogue'),
('CVCMapping', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the CVCMapping schema'),
('CVCMedication', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the CVCMedication schema'),
('CVCMedicationGTIN', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the CVCMedicationGTIN schema'),
('CVCMedicationLotNumber', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the CVCMedicationLotNumber schema'),
('dashboard', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('dataExport', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('default_issue', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('default_role_access', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographic', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographic_merged', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographicaccessory', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographicArchive', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('DemographicContact', 'reportable', 'import_archived_,import_archived_contactTypeId', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographiccust', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographiccustArchive', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographicExt', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographicExtArchive', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographicPharmacy', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographicQueryFavourites', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographicSets', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('demographicstudy', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('Department', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('desannualreviewplan', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('desaprisk', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('dhdr_config', 'restricted', NULL, 'Ontario DHDR integration configuration'),
('dhdr_consent_override', 'restricted', NULL, 'Ontario DHDR consent override decisions and reasons; use the DHDR consent report'),
('dhdr_transaction_log', 'restricted', NULL, 'Ontario DHDR interaction audit log; use the DHDR transaction log'),
('dhdr_viewlet_attempt', 'restricted', NULL, 'Ontario DHDR consent viewlet connection audit log'),
('DHIRSubmissionLog', 'reportable', 'import_archived_,import_archived_contentLocation,import_archived_status', 'Preserved OSCAR response address and original submission status'),
('diagnosticcode', 'reportable', NULL, NULL),
('DigitalSignature', 'reportable', 'signatureImage,import_archived_', 'Handwritten signature images used to sign prescriptions and forms'),
('diseases', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('document', 'reportable', 'import_archived_,import_archived_fileSignature', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('document_review', 'reportable', NULL, NULL),
('document_storage', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('documentDescriptionTemplate', 'reportable', NULL, NULL),
('DocumentExtraReviewer', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the DocumentExtraReviewer schema'),
('DrugProduct', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('drugReason', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('drugs', 'reportable', 'import_archived_,import_archived_dispensingUnits', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('dsGuidelineProviderMap', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('dsGuidelines', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('dx_associations', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('dxCodeTranslations', 'reportable', NULL, NULL),
('dxphcpgroup', 'reportable', NULL, NULL),
('dxresearch', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('eChart', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('eform', 'reportable', 'import_archived_,import_archived_disableUpdate', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('eform_data', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('eform_groups', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('eform_values', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('EFormDocs', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the EFormDocs schema'),
('EFormReportTool', 'reportable', 'import_archived_,import_archived_endDate,import_archived_startDate', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('emailAttachment', 'restricted', NULL, 'Patient attachment names and server paths'),
('emailConfig', 'restricted', NULL, 'Outbound email account configuration, including provider credentials'),
('emailLog', 'restricted', NULL, 'Sent-email log, including passwords and password hints for encrypted messages'),
('encounter', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('encounterForm', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('encountertemplate', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('encounterWindow', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('Episode', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('erefer_attachment', 'reportable', 'import_archived_,import_archived_archived', 'Original Ocean queue state before closing imported batches'),
('erefer_attachment_data', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the erefer_attachment_data schema'),
('ereferral_audit_log', 'restricted', NULL, 'Ontario eReferral/eConsult and SMART-on-FHIR PHIPA access audit log'),
('ereferral_communication', 'restricted', NULL, 'Ontario eReferral/eConsult FHIR Communication threads'),
('ereferral_config', 'restricted', NULL, 'Ontario eReferral/eConsult and SMART-on-FHIR platform configuration'),
('ereferral_credential_vault', 'restricted', NULL, 'Ontario eReferral/eConsult encrypted OAuth and signing credential vault'),
('ereferral_message_log', 'restricted', NULL, 'Ontario eReferral/eConsult FHIR messaging operational audit log'),
('ereferral_questionnaire_response', 'restricted', NULL, 'Ontario eReferral/eConsult SDC QuestionnaireResponse payloads'),
('ereferral_request', 'restricted', NULL, 'Ontario eReferral/eConsult FHIR ServiceRequest tracking'),
('Facility', 'reportable', 'import_archived_,import_archived_allowSims,import_archived_enableIntegratedReferrals,import_archived_integratorEnabled,import_archived_integratorPassword,import_archived_integratorUrl,import_archived_integratorUser,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('facility_message', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('favorites', 'reportable', 'import_archived_,import_archived_dispensingUnits', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('favoritesprivilege', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('fax_config', 'restricted', NULL, 'Fax gateway accounts and passwords'),
('FaxClientLog', 'reportable', 'import_archived_,import_archived_faxId,import_archived_requestId', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('faxes', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('fhir_smart_audit_log', 'restricted', NULL, 'SMART-on-FHIR access audit log'),
('fhir_smart_authorization', 'restricted', NULL, 'SMART-on-FHIR v2.0 authorization code and token hashes'),
('fhir_smart_client', 'restricted', NULL, 'SMART-on-FHIR v2.0 confidential client registrations and secret hashes'),
('fhir_smart_config', 'restricted', NULL, 'SMART-on-FHIR platform configuration'),
('fhir_smart_jti_replay', 'restricted', NULL, 'SMART-on-FHIR v2.0 private_key_jwt jti replay cache'),
('fhir_smart_launch_context', 'restricted', NULL, 'SMART-on-FHIR v2.0 short-lived EHR launch handles'),
('fhir_smart_signing_key', 'restricted', NULL, 'SMART-on-FHIR v2.0 encrypted server JWK signing keys'),
('fileUploadCheck', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('Flowsheet', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('flowsheet_customization', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('flowsheet_drug', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('flowsheet_dx', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('FlowSheetUserCreated', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('form', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('form2MinWalk', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('form_boolean_value', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the form_boolean_value schema'),
('form_hsfo2_visit', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formAdfV2', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formAlpha', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formAnnual', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formAnnualV2', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBCAR', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBCAR2007', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBCAR2012', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBCAR2020', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the formBCAR2020 schema'),
('formBCAR2020Data', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the formBCAR2020Data schema'),
('formBCAR2020Text', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the formBCAR2020Text schema'),
('formBCBirthSumMo', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBCBirthSumMo2008', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBCClientChartChecklist', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBCHP', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBCINR', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBCNewBorn', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBCNewBorn2008', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formBPMH', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formCaregiver', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formCESD', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formchf', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formConsult', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formCostQuestionnaire', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formCounseling', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formDischargeSummary', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formECARES', 'reportable', NULL, NULL),
('formFalls', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formGripStrength', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formGrowth0_36', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formGrowthChart', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formHomeFalls', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formImmunAllergy', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formIntakeInfo', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formInternetAccess', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formInvoice', 'restricted', NULL, 'Personal invoices require the authoring provider'),
('formLabReq', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formLabReq07', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formLabReq10', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formLateLifeFDIDisability', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formLateLifeFDIFunction', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formMentalHealth', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formMentalHealthForm1', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formMentalHealthForm14', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formMentalHealthForm42', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formMMSE', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formNoShowPolicy', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formPalliativeCare', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formPeriMenopausal', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formPositionHazard', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formreceptionassessment', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formRhImmuneGlobulin', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formRourke', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formRourke2006', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formRourke2009', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formRourke2017', 'reportable', 'import_archived_,import_archived_ID', 'Imported parent ID for matching archived checkbox answers'),
('formRourke2020', 'reportable', NULL, NULL),
('formSatisfactionScale', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formSelfAdministered', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formSelfAssessment', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formSelfEfficacy', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formSelfManagement', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formSF36', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formSF36Caregiver', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formTreatmentPref', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formVTForm', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('formWCB', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('frm_labreq_preset', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('functional_user_type', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('FunctionalCentre', 'reportable', 'import_archived_,import_archived_enableCbiForm', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('groupMembers_tbl', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('GroupNoteLink', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('groups_tbl', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('gstControl', 'reportable', NULL, NULL),
('hash_audit', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('health_safety', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hl7_link', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hl7_message', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hl7_msh', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hl7_obr', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hl7_obx', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hl7_orc', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hl7_pid', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('HL7HandlerMSHMapping', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hl7TextInfo', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hl7TextMessage', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('HnrDataValidation', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('HRMCategory', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('HRMDocument', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('HRMDocumentComment', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('HRMDocumentSubClass', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('HRMDocumentToDemographic', 'reportable', 'import_archived_,import_archived_demographicNo,import_archived_hrmDocumentId', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('HRMDocumentToProvider', 'reportable', 'import_archived_,import_archived_hrmDocumentId', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('HRMProviderConfidentialityStatement', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('HRMSubClass', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hrm_alert_event', 'restricted', NULL, 'Ontario HRM SFTP outage and ingestion alert log'),
('hrm_poll_item', 'restricted', NULL, 'Ontario HRM SFTP per-file poll audit log'),
('hrm_poll_lock', 'restricted', NULL, 'Ontario HRM SFTP distributed polling lease lock'),
('hrm_poll_run', 'restricted', NULL, 'Ontario HRM SFTP polling run audit log'),
('hrm_sftp_config', 'restricted', NULL, 'Ontario HRM SFTP configuration and encrypted transport credentials'),
('hsfo2_patient', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hsfo2_system', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('hsfo_recommit_schedule', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('icd10', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('icd9', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('Icd9Synonym', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ichppccode', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('immunizations', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('incomingLabRules', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('incomingLabRulesType', 'reportable', NULL, NULL),
('indicatorTemplate', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('Institution', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('InstitutionDepartment', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ISO36612', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the ISO36612 schema'),
('issue', 'reportable', 'import_archived_,import_archived_archived', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('IssueGroup', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('IssueGroupIssues', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('joint_admissions', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('labMeasurementFilingQueue', 'restricted', NULL, 'Internal pending lab filing and patient routing metadata'),
('labPatientPhysicianInfo', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('labReportInformation', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('labRequestReportLink', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('labTestResults', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('log', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('log_letters', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('log_teleplantx', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('LookupCodeValue', 'reportable', NULL, NULL),
('LookupList', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('LookupListItem', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('lst_admission_status', 'reportable', 'import_archived_,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('lst_discharge_reason', 'reportable', 'import_archived_,import_archived_code,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('lst_field_category', 'reportable', 'import_archived_,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('lst_gender', 'reportable', 'import_archived_,import_archived_lastUpdateDate,import_archived_lastUpdateUser,import_archived_progDesc', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('lst_organization', 'reportable', 'import_archived_,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('lst_orgcd', 'reportable', 'import_archived_,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('lst_program_type', 'reportable', 'import_archived_,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('lst_sector', 'reportable', 'import_archived_,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('lst_service_restriction', 'reportable', 'import_archived_,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsMSH', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsNTE', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsOBR', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsOBX', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsPID', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsPV1', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsZFR', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsZLB', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsZMC', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsZMN', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mdsZRG', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('measurementCSSLocation', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('measurementGroup', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('measurementGroupStyle', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('measurementMap', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('measurements', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('measurementsDeleted', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('measurementsExt', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('measurementType', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('measurementTypeDeleted', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('messagelisttbl', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('messagetbl', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('messengerMembershipLock', 'reportable', NULL, NULL),
('mobile_authorization', 'restricted', NULL, 'Pending authorization, consent and hashed credentials'),
('mobile_client', 'restricted', NULL, 'Trusted OAuth client registration, redirect and audience'),
('mobile_device', 'restricted', NULL, 'Verified key assignments and login membership'),
('mobile_proof', 'restricted', NULL, 'Device proof replay ledger'),
('mobile_revocation', 'restricted', NULL, 'Restricted audit delivery and grant withdrawal records'),
('msgDemoMap', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('mygroup', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('MyGroupAccessRestriction', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('native_form_answer', 'restricted', NULL, 'Clinical answers of native forms require chart and form authorization'),
('native_form_binding', 'restricted', NULL, 'Site storage decisions, release pins and historical source evidence'),
('native_form_delivery', 'restricted', NULL, 'Clinical content of confirmed native form operations and work for other systems'),
('native_form_draft', 'restricted', NULL, 'Unsaved clinical answers, private to one user'),
('native_form_instance', 'restricted', NULL, 'Patient and author of each native form record'),
('native_form_ledger', 'restricted', NULL, 'Native form editor identities, release pins and submission receipts'),
('native_form_note', 'restricted', NULL, 'Patient-linked supplemental clinical notes require chart authorization'),
('native_form_release', 'restricted', NULL, 'Access restrictions of native form releases'),
('native_form_revision', 'restricted', NULL, 'Complete clinical content of native form revisions requires chart and form authorization'),
('native_form_source', 'restricted', NULL, 'Access restrictions and locations of historical form records'),
('OceanSetting', 'restricted', NULL, 'Ocean integration settings document; may carry integration credentials'),
('o19_imported_signature_owner', 'restricted', NULL, 'Frozen patient ownership evidence for imported unassigned signatures'),
('olis_alert_event', 'restricted', NULL, 'OntarioMD OLIS operational outage and security alert events'),
('olis_config', 'restricted', NULL, 'OntarioMD OLIS integration configuration and encrypted mTLS/WS-Security vault'),
('olis_consent_override_log', 'restricted', NULL, 'OntarioMD OLIS PHIPA consent override audit log'),
('olis_poll_lock', 'restricted', NULL, 'OntarioMD OLIS distributed cluster lease lock state'),
('olis_poll_run', 'restricted', NULL, 'OntarioMD OLIS polling execution audit history'),
('olis_provider_poll_state', 'restricted', NULL, 'OntarioMD OLIS per-practitioner and facility polling watermarks'),
('olis_request_nomenclature', 'restricted', NULL, 'OntarioMD OLIS runtime-loaded test request nomenclature reference table'),
('olis_result_nomenclature', 'restricted', NULL, 'OntarioMD OLIS runtime-loaded test result nomenclature reference table'),
('olis_transaction_log', 'restricted', NULL, 'OntarioMD OLIS PHIPA clinical and gateway transaction audit log'),
('oneid_account_link', 'restricted', NULL, 'Ontario ONE ID federated identity account links'),
('oneid_account_link_history', 'restricted', NULL, 'Ontario ONE ID account link lifecycle history'),
('oneid_auth_attempt', 'restricted', NULL, 'Ontario ONE ID single-use OIDC launch and continuation state'),
('oneid_browser_grant', 'restricted', NULL, 'Ontario ONE ID active browser grants and encrypted tokens'),
('oneid_consumed_token_jti', 'restricted', NULL, 'Ontario ONE ID consumed JWT replay prevention registry'),
('oneid_gateway_transaction_log', 'restricted', NULL, 'ONE Access Provider Gateway operational transaction audit log'),
('oneid_notification_outbox', 'restricted', NULL, 'Ontario ONE ID encrypted account security notification outbox'),
('oneid_profile_config', 'restricted', NULL, 'Ontario ONE ID and ONE Access Gateway configuration and encrypted secrets'),
('oneid_security_audit', 'restricted', NULL, 'Ontario ONE ID authentication and link security audit trail'),
('oneid_security_epoch', 'restricted', NULL, 'Ontario ONE ID per-account generation counters and verified contacts'),
('oneid_token_cleanup_queue', 'restricted', NULL, 'Ontario ONE ID quarantined upstream tokens pending revocation or logout'),
('oneid_uao_authority', 'restricted', NULL, 'Ontario ONE ID provider Under Authority Of assignments'),
('oscar_msg_type', 'reportable', NULL, NULL),
('OscarCode', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('oscarcommlocations', 'restricted', NULL, 'Remote messaging locations and their authentication data'),
('OscarJob', 'restricted', NULL, 'Scheduled job definitions with free-form configuration strings'),
('OscarJobType', 'reportable', NULL, NULL),
('oscarKeys', 'restricted', NULL, 'Messaging key pairs, including private keys'),
('other_id', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('PageMonitor', 'restricted', NULL, 'Live HTTP session identifiers of clinicians viewing shared pages'),
('partial_date', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('patientLabRouting', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('pharmacyInfo', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('phone_number_original', 'restricted', NULL, 'Copies of phone and fax values, including values from restricted tables (professionalSpecialists, property)'),
('pmm_log', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('prescribe', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('prescription', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('PreventionReport', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the PreventionReport schema'),
('preventions', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('preventionsExt', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('PreventionsLotNrs', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('PrintResourceLog', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('professionalSpecialists', 'restricted', NULL, 'eData integration keys and endpoints stored per specialist'),
('program', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('program_access', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('program_access_roles', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('program_client_restriction', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('program_clientstatus', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('program_functional_user', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('program_info', 'reportable', NULL, NULL),
('program_provider', 'reportable', 'import_archived_,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('program_provider_team', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('program_queue', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('program_team', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('programSignature', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('property', 'restricted', NULL, 'Provider and system properties, including integration credentials'),
('provider', 'reportable', 'import_archived_,comments', 'Imported columns and legacy credentials in provider comments'),
('provider_default_program', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('provider_facility', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('providerArchive', 'reportable', 'import_archived_,comments', 'Imported columns and legacy credentials in provider comments'),
('providerbillcenter', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('providerExt', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('providerLabRouting', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('providerLabRoutingFavorites', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('providerLabRoutingLock', 'reportable', NULL, NULL),
('ProviderPreference', 'reportable', 'import_archived_,import_archived_encryptedMyOscarPassword,import_archived_eRx_SSO_URL,import_archived_eRxEnabled,import_archived_eRxFacility,import_archived_eRxPassword,import_archived_eRxTrainingMode,import_archived_eRxUsername', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ProviderPreferenceAppointmentScreenEForm', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ProviderPreferenceAppointmentScreenForm', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ProviderPreferenceAppointmentScreenQuickLink', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('providersite', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('providerstudy', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('publicKeys', 'restricted', NULL, 'Service key pairs, including private keys'),
('queue', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('queue_document_link', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('quickList', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('quickListUser', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('radetail', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('raheader', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('rbt_groups', 'reportable', 'import_archived_', 'Preserved OSCAR fields outside the rbt_groups schema'),
('recyclebin', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('rehabStudy2004', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('relationships', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('remoteAttachments', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('RemoteDataLog', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('RemoteReferral', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('report', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('LegacyIdentifierReview', 'restricted', NULL, 'Unvalidated patient, report and fax identifiers retained for reconciliation'),
('report_date', 'restricted', NULL, 'Legacy report scratch table keyed by HTTP session identifier'),
('report_letters', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('reportagesex', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('reportByExamples', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('reportByExamplesFavorite', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('reportConfig', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('reportFilter', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('reportItem', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('reportprovider', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('reportTableFieldCaption', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('reporttemp', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('reportTemplates', 'reportable', 'import_archived_,import_archived_category', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ResourceStorage', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('room', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('rschedule', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('rx_favorite_group', 'reportable', NULL, NULL),
('rx_favorite_group_member', 'reportable', NULL, NULL),
('rx_submission_receipt', 'restricted', NULL, 'Opaque prescription submission identities and recovery state'),
('scheduledate', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('scheduleholiday', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('scheduletemplate', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('scheduletemplatecode', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('scratch_pad', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('secObjectName', 'reportable', 'import_archived_,import_archived_note', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('secObjPrivilege', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('secPrivilege', 'reportable', NULL, NULL),
('secRole', 'reportable', 'import_archived_,import_archived_displayOrder,import_archived_isActive,import_archived_lastUpdateDate,import_archived_lastUpdateUser', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('security', 'restricted', NULL, 'Login password hashes, PINs and MFA secrets'),
('SecurityArchive', 'restricted', NULL, 'Historical password hashes and PINs'),
('SecurityToken', 'restricted', NULL, 'Password-reset and one-time login tokens'),
('secUserRole', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ServiceAccessToken', 'restricted', NULL, 'REST API OAuth access tokens and token secrets'),
('ServiceClient', 'restricted', NULL, 'REST API OAuth client keys and client secrets'),
('ServiceOAuthNonce', 'restricted', NULL, 'REST API OAuth replay-protection records with consumer keys'),
('ServiceRequestToken', 'restricted', NULL, 'REST API OAuth request tokens, token secrets and verifiers'),
('serviceSpecialists', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('site', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('specialistsJavascript', 'reportable', NULL, NULL),
('specialty', 'reportable', NULL, NULL),
('study', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('studydata', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('studylogin', 'restricted', NULL, 'Research-study portal usernames and passwords'),
('survey', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('surveyData', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('SystemMessage', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('SystemPreferences', 'reportable', NULL, NULL),
('table_modification', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('teleplan_adj_codes', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('teleplan_refusal_code', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('teleplan_response_log', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('teleplan_submission_link', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('teleplanC12', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('teleplanS00', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('teleplanS21', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('teleplanS22', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('teleplanS23', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('teleplanS25', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('tickler', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('tickler_category', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('tickler_comments', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('tickler_link', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('tickler_text_suggest', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('tickler_update', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('ticklerdocs', 'reportable', NULL, NULL),
('user_ds_message_prefs', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('vacancy', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('vacancy_client_match', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('vacancy_template', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('validations', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('view', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('waitingList', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('waitingListName', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('wcb', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('wcb_bp_code', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('wcb_noi_code', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('wcb_side', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),
('workflow', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones');

DELIMITER //
BEGIN NOT ATOMIC
    DECLARE v_schema VARCHAR(64) DEFAULT DATABASE();
    DECLARE v_user VARCHAR(128) DEFAULT COALESCE(NULLIF(@carlos_report_user, ''), 'carlos_report');
    -- With lower_case_table_names=0 (the Linux default) table names are case-sensitive, so a
    -- table is granted only when its exact spelling is listed. A server that folds names
    -- stores them in lower case, so the comparison folds too.
    DECLARE v_fold BOOLEAN DEFAULT @@lower_case_table_names <> 0;
    DECLARE v_privilege MEDIUMTEXT;

    IF v_schema IS NULL THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'carlos_report_grants.sql: select the CARLOS database before running this script';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM mysql.global_priv WHERE User = v_user) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'carlos_report_grants.sql: create the reporting account before granting it tables';
    END IF;
    -- Every host entry of the account, captured before the grants below change anything.
    DROP TEMPORARY TABLE IF EXISTS carlos_report_hosts;
    CREATE TEMPORARY TABLE carlos_report_hosts ENGINE = MEMORY
        AS SELECT Host AS host FROM mysql.global_priv WHERE User = v_user;

    -- Start from nothing: no privileges, no proxy grants, no roles, no default role. Then the
    -- resource limits. (REVOKE ALL leaves PROXY grants in place, so they go one by one.) This
    -- runs before any refusal below, so a sync that stops still leaves nothing stale behind.
    FOR account IN (SELECT host FROM carlos_report_hosts) DO
        EXECUTE IMMEDIATE CONCAT('REVOKE ALL PRIVILEGES, GRANT OPTION FROM ',
            QUOTE(v_user), '@', QUOTE(account.host));
        FOR proxied IN (SELECT Proxied_user AS proxied_user, Proxied_host AS proxied_host
                          FROM mysql.proxies_priv WHERE User = v_user AND Host = account.host) DO
            EXECUTE IMMEDIATE CONCAT('REVOKE PROXY ON ', QUOTE(proxied.proxied_user), '@',
                QUOTE(proxied.proxied_host), ' FROM ', QUOTE(v_user), '@', QUOTE(account.host));
        END FOR;
        FOR granted IN (SELECT Role AS role FROM mysql.roles_mapping
                         WHERE User = v_user AND Host = account.host) DO
            EXECUTE IMMEDIATE CONCAT('REVOKE `', REPLACE(granted.role, '`', '``'), '` FROM ',
                QUOTE(v_user), '@', QUOTE(account.host));
        END FOR;
        EXECUTE IMMEDIATE CONCAT('SET DEFAULT ROLE NONE FOR ', QUOTE(v_user), '@', QUOTE(account.host));
        EXECUTE IMMEDIATE CONCAT('ALTER USER ', QUOTE(v_user), '@', QUOTE(account.host),
            ' WITH MAX_USER_CONNECTIONS 6 MAX_STATEMENT_TIME 30');
    END FOR;

    -- A privilege granted to PUBLIC applies to every account, this one included, and no revoke
    -- above can take it back. Refuse rather than leave a boundary that is not really there.
    IF EXISTS (SELECT 1 FROM mysql.global_priv
                WHERE User = 'PUBLIC' AND COALESCE(JSON_VALUE(Priv, '$.access'), 0) <> 0)
       OR EXISTS (SELECT 1 FROM mysql.db WHERE User = 'PUBLIC' AND v_schema LIKE Db)
       OR EXISTS (SELECT 1 FROM mysql.tables_priv WHERE User = 'PUBLIC' AND Db = v_schema)
       OR EXISTS (SELECT 1 FROM mysql.columns_priv WHERE User = 'PUBLIC' AND Db = v_schema)
       OR EXISTS (SELECT 1 FROM mysql.procs_priv WHERE User = 'PUBLIC' AND Db = v_schema) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'carlos_report_grants.sql: PUBLIC holds privileges that reach the CARLOS schema; revoke them (SHOW GRANTS FOR PUBLIC) and run this script again';
    END IF;

    -- SELECT on every reportable table that exists here, minus any excluded columns.
    FOR reportable IN (
        SELECT t.TABLE_NAME AS table_name, r.excluded_columns AS excluded_columns
          FROM information_schema.TABLES t
          JOIN carlos_report_tables r
            ON r.access = 'reportable'
           AND (CASE WHEN v_fold THEN LOWER(r.table_name) = LOWER(t.TABLE_NAME)
                     ELSE r.table_name = CONVERT(t.TABLE_NAME USING utf8mb4) COLLATE utf8mb4_bin END)
         WHERE t.TABLE_SCHEMA = v_schema AND t.TABLE_TYPE = 'BASE TABLE'
    ) DO
        IF reportable.excluded_columns IS NULL THEN
            SET v_privilege = 'SELECT';
        ELSE
            SET v_privilege = NULL;
            SELECT CONCAT('SELECT (', GROUP_CONCAT(CONCAT('`', REPLACE(c.COLUMN_NAME, '`', '``'), '`')
                                          ORDER BY c.ORDINAL_POSITION SEPARATOR ', '), ')')
              INTO v_privilege
              FROM information_schema.COLUMNS c
             WHERE c.TABLE_SCHEMA = v_schema
               AND c.TABLE_NAME = reportable.table_name
               AND (FIND_IN_SET('import_archived_', reportable.excluded_columns) = 0
                    OR LEFT(LOWER(c.COLUMN_NAME), CHAR_LENGTH('import_archived_')) <> 'import_archived_')
               AND FIND_IN_SET(LOWER(c.COLUMN_NAME),
                               LOWER(REPLACE(reportable.excluded_columns, ' ', ''))) = 0;
        END IF;
        -- NULL when every column is excluded: then the table is simply not granted.
        IF v_privilege IS NOT NULL THEN
            FOR account IN (SELECT host FROM carlos_report_hosts) DO
                EXECUTE IMMEDIATE CONCAT('GRANT ', v_privilege, ' ON `', REPLACE(v_schema, '`', '``'),
                    '`.`', REPLACE(reportable.table_name, '`', '``'), '` TO ',
                    QUOTE(v_user), '@', QUOTE(account.host));
            END FOR;
        END IF;
    END FOR;

    -- The privileges were rebuilt from nothing above, so this fails only if this file is wrong.
    IF EXISTS (SELECT 1 FROM mysql.global_priv
                WHERE User = v_user AND COALESCE(JSON_VALUE(Priv, '$.access'), 0) <> 0)
       OR EXISTS (SELECT 1 FROM mysql.db WHERE User = v_user)
       OR EXISTS (SELECT 1 FROM mysql.procs_priv WHERE User = v_user)
       OR EXISTS (SELECT 1 FROM mysql.proxies_priv WHERE User = v_user)
       OR EXISTS (SELECT 1 FROM mysql.roles_mapping WHERE User = v_user)
       OR EXISTS (SELECT 1 FROM mysql.tables_priv tp
                   WHERE tp.User = v_user
                     AND (tp.Db <> v_schema
                          OR tp.Table_priv NOT IN ('', 'Select')
                          OR tp.Column_priv NOT IN ('', 'Select')
                          OR NOT EXISTS (
                              SELECT 1 FROM carlos_report_tables r
                               WHERE r.access = 'reportable'
                                 AND (CASE WHEN v_fold THEN LOWER(r.table_name) = LOWER(tp.Table_name)
                                           ELSE r.table_name = CONVERT(tp.Table_name USING utf8mb4) COLLATE utf8mb4_bin END)))) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'carlos_report_grants.sql: the reporting account holds a privilege outside the reportable list after the sync';
    END IF;

    DROP TEMPORARY TABLE carlos_report_hosts;
END//
DELIMITER ;

DROP TEMPORARY TABLE carlos_report_tables;
