-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-or-later

-- V1.0.6 leaves adopted tables untouched. Rebuild only its MyISAM
-- tables, preserving zero identifiers and legacy dates during the copy.
-- Exclude formRourke2009: its 1,515 columns exceed InnoDB's 1,017 limit.
DELIMITER $$
BEGIN NOT ATOMIC
    FOR legacy IN (
        SELECT TABLE_NAME AS tbl FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND ENGINE = 'MyISAM'
          AND BINARY TABLE_NAME IN (
              'bcpEligibleCodes', 'bill_recipients', 'billing_cdm_service_codes',
              'billing_history', 'billing_msp_servicecode_times', 'billing_private_transactions',
              'billing_service_code_conditions', 'billing_trayfees', 'billingstatus_types',
              'billingtypes', 'ctl_billingservice_age_rules', 'ctl_billingservice_sex_rules',
              'ctl_servicecodes_dxcodes', 'formBCAR2020', 'formBCAR2020Data',
              'formBCAR2020Text', 'formBCBirthSumMo2008', 'formBCClientChartChecklist',
              'formBCINR', 'formBCNewBorn', 'formBCNewBorn2008',
              'formECARES', 'formWCB',
              'hl7_link', 'hl7_message', 'hl7_msh',
              'hl7_obr', 'hl7_obx', 'hl7_orc',
              'hl7_pid', 'log_teleplantx', 'teleplan_adj_codes',
              'teleplan_refusal_code', 'teleplan_response_log', 'teleplan_submission_link',
              'teleplanC12', 'teleplanS00', 'teleplanS21',
              'teleplanS22', 'teleplanS23', 'teleplanS25',
              'wcb', 'wcb_bp_code', 'wcb_noi_code',
              'wcb_side'
          )
    ) DO
        EXECUTE IMMEDIATE CONCAT(
            'SET STATEMENT sql_mode=''STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO,ALLOW_INVALID_DATES'' ',
            'FOR ALTER TABLE `', legacy.tbl, '` ENGINE=InnoDB');
    END FOR;
END$$
DELIMITER ;
