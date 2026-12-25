-- SPDX-License-Identifier: AGPL-3.0-or-later
-- Copyright (C) 2026 CARLOS Contributors
--
-- V1.0.59.93 — performance indexes, third pass (common schema).
--
-- Adds DAO-justified indexes across RBAC, properties, eForms, encounter notes, ticklers,
-- billing reconciliation, scheduling, preventions, measurements, labs/documents, demographics,
-- faxes, HRM, and join tables, and removes provably redundant single-column shadow indexes
-- only after verifying a covering non-ignored BTREE index is present.
--
-- Safety rules:
--   * Idempotent for both fresh installs and upgraded/adopted installations.
--   * Guard-before-drop: covering composite indexes are created BEFORE dropping any shadow index.
--   * Never drops a UNIQUE index or an index required by a FOREIGN KEY.
--   * Never touches `log` or any index managed by V1.0.59.7.
--   * Online InnoDB secondary-index DDL only (no table rebuild, no row mutation).

DROP PROCEDURE IF EXISTS carlos_drop_shadow_index_1_0_59_93;
DELIMITER $$
CREATE PROCEDURE carlos_drop_shadow_index_1_0_59_93(
    IN target_table VARCHAR(64),
    IN shadow_index VARCHAR(64),
    IN covered_column VARCHAR(64))
SQL SECURITY INVOKER
body: BEGIN
    DECLARE shadow_is_non_unique INT DEFAULT 0;
    DECLARE cover_count INT DEFAULT 0;

    -- Confirm the candidate exists as a non-unique single-column index on covered_column.
    SELECT COUNT(*) INTO shadow_is_non_unique
      FROM (
        SELECT index_name
          FROM information_schema.statistics
         WHERE table_schema = DATABASE()
           AND table_name = target_table
           AND index_name = shadow_index
         GROUP BY index_name
        HAVING COUNT(*) = 1
           AND MIN(non_unique) = 1
           AND MIN(column_name) = covered_column
           AND MIN(sub_part) IS NULL
      ) AS candidate;

    IF shadow_is_non_unique = 0 THEN
        LEAVE body;
    END IF;

    -- Confirm another non-ignored BTREE index starts with covered_column (full width).
    SELECT COUNT(DISTINCT index_name) INTO cover_count
      FROM information_schema.statistics
     WHERE table_schema = DATABASE()
       AND table_name = target_table
       AND index_name <> shadow_index
       AND index_type = 'BTREE'
       AND ignored = 'NO'
       AND seq_in_index = 1
       AND column_name = covered_column
       AND sub_part IS NULL;

    IF cover_count = 0 THEN
        LEAVE body;
    END IF;

    SET @carlos_drop_idx_ddl = CONCAT(
        'ALTER TABLE `', REPLACE(target_table, '`', '``'),
        '` DROP INDEX `', REPLACE(shadow_index, '`', '``'), '`');
    PREPARE carlos_drop_idx_stmt FROM @carlos_drop_idx_ddl;
    EXECUTE carlos_drop_idx_stmt;
    DEALLOCATE PREPARE carlos_drop_idx_stmt;
END$$
DELIMITER ;

-- ==== TIER 1: Auth/RBAC, Properties, eForm Values, Encounter Notes, Ticklers, Billing RA/Payments ====
-- secUserRole: active role lookups by provider_no and role_name (SecuserroleDao / SecUserRoleDao).
CREATE INDEX IF NOT EXISTS `idx_secUserRole_provider_active` ON `secUserRole` (`provider_no`, `activeyn`);
CREATE INDEX IF NOT EXISTS `idx_secUserRole_role_name` ON `secUserRole` (`role_name`);

-- property: shared by UserPropertyDAO & PropertyDao (previously PK-only).
CREATE INDEX IF NOT EXISTS `idx_property_name_provider_no` ON `property` (`name`, `provider_no`);
CREATE INDEX IF NOT EXISTS `idx_property_provider_no` ON `property` (`provider_no`);

-- eform_values: per-form, per-patient, and template variable lookups.
CREATE INDEX IF NOT EXISTS `idx_eform_values_fdid_varname` ON `eform_values` (`fdid`, `var_name`);
CREATE INDEX IF NOT EXISTS `idx_eform_values_demographic_no` ON `eform_values` (`demographic_no`);
CREATE INDEX IF NOT EXISTS `idx_eform_values_fid_varname` ON `eform_values` (`fid`, `var_name`);

-- casemgmt_note: appointment lookup + index-only MAX(note_id) GROUP BY uuid and revision history.
CREATE INDEX IF NOT EXISTS `idx_casemgmt_note_appointmentNo` ON `casemgmt_note` (`appointmentNo`);
CREATE INDEX IF NOT EXISTS `idx_casemgmt_note_demo_uuid` ON `casemgmt_note` (`demographic_no`, `uuid`);
CREATE INDEX IF NOT EXISTS `idx_casemgmt_note_uuid_update_date` ON `casemgmt_note` (`uuid`, `update_date`);
CALL carlos_drop_shadow_index_1_0_59_93('casemgmt_note', 'uuid', 'uuid');

-- tickler_update (previously PK-only) & tickler assignee inbox composite.
CREATE INDEX IF NOT EXISTS `idx_tickler_update_tickler_no` ON `tickler_update` (`tickler_no`);
CREATE INDEX IF NOT EXISTS `idx_tickler_assigned_status_service_date` ON `tickler` (`task_assigned_to`, `status`, `service_date`);
CALL carlos_drop_shadow_index_1_0_59_93('tickler', 'idx_tickler_task_assigned_to', 'task_assigned_to');

-- radetail & billing_on_payment: OHIP RA reconciliation and payment history lookups.
CREATE INDEX IF NOT EXISTS `idx_radetail_billing_no_raheader` ON `radetail` (`billing_no`, `raheader_no`);
CREATE INDEX IF NOT EXISTS `idx_radetail_raheader_ohip` ON `radetail` (`raheader_no`, `providerohip_no`);
CREATE INDEX IF NOT EXISTS `idx_radetail_claim_no` ON `radetail` (`claim_no`);
CREATE INDEX IF NOT EXISTS `idx_billing_on_payment_billing_no_pay_date` ON `billing_on_payment` (`billing_no`, `pay_date`);
CREATE INDEX IF NOT EXISTS `idx_billing_on_payment_pay_date` ON `billing_on_payment` (`pay_date`);

-- ==== TIER 2: Scheduling, Preventions, DxResearch, Measurements, Labs/Docs, Demographics, Faxes, HRM ====
CREATE INDEX IF NOT EXISTS `idx_appointment_demo_date_time` ON `appointment` (`demographic_no`, `appointment_date`, `start_time`);
CREATE INDEX IF NOT EXISTS `idx_scheduledate_provider_sdate_status` ON `scheduledate` (`provider_no`, `sdate`, `status`);
CALL carlos_drop_shadow_index_1_0_59_93('scheduledate', 'scheduledate_pno', 'provider_no');
CREATE INDEX IF NOT EXISTS `idx_rschedule_provider_status_sdate` ON `rschedule` (`provider_no`, `status`, `sdate`);

CREATE INDEX IF NOT EXISTS `idx_preventions_demo_deleted_type_date` ON `preventions` (`demographic_no`, `deleted`, `prevention_type`(50), `prevention_date`);
CREATE INDEX IF NOT EXISTS `idx_preventions_type_date_deleted` ON `preventions` (`prevention_type`(50), `prevention_date`, `deleted`);
CALL carlos_drop_shadow_index_1_0_59_93('preventions', 'preventions_demographic_no', 'demographic_no');

CREATE INDEX IF NOT EXISTS `idx_dxresearch_code_system_status` ON `dxresearch` (`dxresearch_code`, `coding_system`, `status`);

CREATE INDEX IF NOT EXISTS `idx_measurements_appointmentNo` ON `measurements` (`appointmentNo`);
CREATE INDEX IF NOT EXISTS `idx_measurements_type_dateObserved` ON `measurements` (`type`, `dateObserved`);
CREATE INDEX IF NOT EXISTS `idx_measurements_dateEntered` ON `measurements` (`dateEntered`);
CALL carlos_drop_shadow_index_1_0_59_93('measurements', 'type', 'type');

CREATE INDEX IF NOT EXISTS `idx_measurementsExt_measurement_id_keyval` ON `measurementsExt` (`measurement_id`, `keyval`);
CALL carlos_drop_shadow_index_1_0_59_93('measurementsExt', 'measurement_id', 'measurement_id');
CREATE INDEX IF NOT EXISTS `idx_measurementMap_loinc_code` ON `measurementMap` (`loinc_code`);

CREATE INDEX IF NOT EXISTS `idx_queue_document_link_doc_queue_status` ON `queue_document_link` (`document_id`, `queue_id`, `status`);
CREATE INDEX IF NOT EXISTS `idx_queue_document_link_status_queue` ON `queue_document_link` (`status`, `queue_id`);
CREATE INDEX IF NOT EXISTS `idx_document_doccreator` ON `document` (`doccreator`);
CREATE INDEX IF NOT EXISTS `idx_document_updatedatetime` ON `document` (`updatedatetime`);
CREATE INDEX IF NOT EXISTS `idx_document_doctype_status` ON `document` (`doctype`, `status`);

CREATE INDEX IF NOT EXISTS `idx_patientLabRouting_demo_type_lab` ON `patientLabRouting` (`demographic_no`, `lab_type`, `lab_no`);
CALL carlos_drop_shadow_index_1_0_59_93('patientLabRouting', 'demographic', 'demographic_no');
CREATE INDEX IF NOT EXISTS `idx_providerLabRouting_labno_type_prov` ON `providerLabRouting` (`lab_no`, `lab_type`, `provider_no`);
CALL carlos_drop_shadow_index_1_0_59_93('providerLabRouting', 'labno_index', 'lab_no');

CREATE INDEX IF NOT EXISTS `idx_hl7TextInfo_health_no` ON `hl7TextInfo` (`health_no`);
CREATE INDEX IF NOT EXISTS `idx_hl7TextMessage_fileUploadCheck_id` ON `hl7TextMessage` (`fileUploadCheck_id`);

CREATE INDEX IF NOT EXISTS `idx_demographicExt_demo_keyval` ON `demographicExt` (`demographic_no`, `key_val`);
CREATE INDEX IF NOT EXISTS `idx_demographicExt_keyval_value` ON `demographicExt` (`key_val`, `value`(100));
CREATE INDEX IF NOT EXISTS `idx_demographicArchive_demo_update` ON `demographicArchive` (`demographic_no`, `lastUpdateDate`);

CREATE INDEX IF NOT EXISTS `idx_faxes_stamp` ON `faxes` (`stamp`);
CREATE INDEX IF NOT EXISTS `idx_faxes_demographicNo` ON `faxes` (`demographicNo`);
CREATE INDEX IF NOT EXISTS `idx_faxes_filename` ON `faxes` (`filename`);
CREATE INDEX IF NOT EXISTS `idx_faxes_status_faxline_jobId` ON `faxes` (`status`, `faxline`, `jobId`);
CALL carlos_drop_shadow_index_1_0_59_93('faxes', 'faxstatus', 'status');

CREATE INDEX IF NOT EXISTS `idx_HRMDocument_reportHash` ON `HRMDocument` (`reportHash`);
CREATE INDEX IF NOT EXISTS `idx_HRMDocument_reportLessDemoHash` ON `HRMDocument` (`reportLessDemographicInfoHash`);
CREATE INDEX IF NOT EXISTS `idx_HRMDocument_parentReport` ON `HRMDocument` (`parentReport`);
CREATE INDEX IF NOT EXISTS `idx_HRMDocumentToProvider_providerNo_signedOff` ON `HRMDocumentToProvider` (`providerNo`, `signedOff`);

-- ==== TIER 3: Unindexed clinical/join tables & pre-existing redundant shadow drops ====
CREATE INDEX IF NOT EXISTS `idx_eform_groups_group_name_fid` ON `eform_groups` (`group_name`, `fid`);
CREATE INDEX IF NOT EXISTS `idx_EFormDocs_fdid_doctype` ON `EFormDocs` (`fdid`, `doctype`);
CREATE INDEX IF NOT EXISTS `idx_consultResponseDoc_responseId_docType` ON `consultResponseDoc` (`responseId`, `docType`);
CREATE INDEX IF NOT EXISTS `idx_security_provider_no` ON `security` (`provider_no`);
CREATE INDEX IF NOT EXISTS `idx_casemgmt_note_ext_keyval_date` ON `casemgmt_note_ext` (`key_val`, `date_value`);
CREATE INDEX IF NOT EXISTS `idx_casemgmt_issue_demo_issue` ON `casemgmt_issue` (`demographic_no`, `issue_id`);
CREATE INDEX IF NOT EXISTS `idx_program_provider_program_id` ON `program_provider` (`program_id`);
CREATE INDEX IF NOT EXISTS `idx_mygroup_provider_no` ON `mygroup` (`provider_no`);
CREATE INDEX IF NOT EXISTS `idx_ctl_billingservice_type_group` ON `ctl_billingservice` (`servicetype`, `service_group`);

-- Drop pre-existing strict left-prefix shadows (verified covered by existing composites).
CALL carlos_drop_shadow_index_1_0_59_93('admission', 'client_id', 'client_id');
CALL carlos_drop_shadow_index_1_0_59_93('casemgmt_note_lock', 'casemgmt_note_lock_providerNo', 'provider_no');
CALL carlos_drop_shadow_index_1_0_59_93('MyGroupAccessRestriction', 'myGroupNo', 'myGroupNo');
CALL carlos_drop_shadow_index_1_0_59_93('reportFilter', 'report_id', 'report_id');

DROP PROCEDURE carlos_drop_shadow_index_1_0_59_93;
SET @carlos_drop_idx_ddl = NULL;
