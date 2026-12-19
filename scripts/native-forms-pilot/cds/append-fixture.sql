-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-only
-- Disposable two-chart CDS rehearsal only. Run once after install-history.sql.
SET NAMES utf8mb4;
DELIMITER //
BEGIN NOT ATOMIC
  DECLARE revision_id INT;
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  START TRANSACTION;
  IF COALESCE(DATABASE(),'') <> 'cds_export_test'
     OR (SELECT COUNT(*) FROM demographic) <> 2
     OR (SELECT COUNT(*) FROM demographic WHERE demographic_no IN (555005,555006)
         AND first_name='Sam' AND last_name='DEMO') <> 2
     OR (SELECT COUNT(*) FROM native_form_partition_profile WHERE logical_name='formRourke2009'
         AND phase='READY' AND archive_rows=3 AND archive_max=734017) <> 1
     OR (SELECT COUNT(*) FROM native_form_ledger) <> 3
     OR (SELECT COUNT(*) FROM native_form_ledger WHERE native_table='formRourke2009'
         AND record_id IN (734001,734009,734017) AND demographic_no=IF(record_id=734009,555006,555005)
         AND origin IN ('CARLOS','OSCAR19') AND form_key='rourke-2009' AND edition='2009'
         AND manifest_sha256=UNHEX('bce7169ba20efb66e995d2f77acbcf642f5e5addabedc46abb2d4b9c315d0da0')) <> 3
     OR (SELECT COUNT(*) FROM native_rourke2009) <> 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Unexpected CDS rehearsal fixture';
  END IF;
  INSERT INTO native_rourke2009(demographic_no,provider_no,formCreated,formEdited,c_birthRemarks)
    VALUES(555005,'999998','2025-04-04','2025-04-04 16:30:03','Saved follow-up été');
  SET revision_id = LAST_INSERT_ID();
  IF NOT EXISTS (SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()
          AND TABLE_NAME='formRourke2009_archive' AND AUTO_INCREMENT BETWEEN 734018 AND revision_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='CDS revision overlaps the historical sequence';
  END IF;
  INSERT INTO native_rourke2009_p1(ID,p1_pConcern1w) VALUES(revision_id,'Updated ☃');
  INSERT INTO native_rourke2009_p2(ID) VALUES(revision_id);
  INSERT INTO native_rourke2009_p3(ID) VALUES(revision_id);
  INSERT INTO native_rourke2009_p4(ID) VALUES(revision_id);
  INSERT INTO native_form_ledger(native_table,demographic_no,record_id,form_key,edition,manifest_sha256,
      origin,security_no,provider_no,editor_id,source_id,command_sha256,lastUpdateUser)
    SELECT native_table,demographic_no,revision_id,form_key,edition,manifest_sha256,
           'MOUNTED',security_no,provider_no,'f172800e-d815-4281-8fdc-3b8fd7c4521b',record_id,
           UNHEX(SHA2('synthetic-cds-rehearsal',256)),provider_no
      FROM native_form_ledger WHERE native_table='formRourke2009' AND record_id=734017
          AND demographic_no=555005;
  IF ROW_COUNT() <> 1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Missing CDS rehearsal ledger key';
  END IF;
  COMMIT;
END //
DELIMITER ;
