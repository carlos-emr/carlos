--
--  unDemo.sql removes fake data from an oscar database placed there by demo.sql
--  Copyright Peter Hutten-Czapski 2012-2017 released under the GNU General Public License version 3 or (at your option) any later version (SPDX-License-Identifier: GPL-3.0-or-later)
--  v 1.2
--

SELECT @id:=demographic_no FROM demographic d WHERE  d.last_name="PATIENT" AND d.first_name ="TEST" AND d.year_of_birth ="1961" LIMIT 1;
SELECT @id2:=demographic_no FROM demographic d WHERE  d.last_name="MACDONALD" AND d.first_name ="JOHN ALEXANDER" AND d.year_of_birth ="1815" LIMIT 1;

DELETE FROM `preventions` WHERE demographic_no IN (@id, @id2);
DELETE FROM `drugs` WHERE demographic_no IN (@id, @id2);
DELETE FROM `measurements` WHERE demographicNo IN (@id, @id2);
DELETE FROM `dxresearch` WHERE demographic_no IN (@id, @id2);
DELETE FROM `admission` WHERE client_id IN (@id, @id2);
DELETE FROM `demographic` WHERE demographic_no IN (@id, @id2);
DELETE FROM `appointment` WHERE demographic_no IN (@id, @id2);
DELETE FROM `appointmentArchive` WHERE demographic_no IN (@id, @id2);
DELETE FROM `patientLabRouting` WHERE demographic_no IN (@id, @id2);
DELETE FROM `casemgmt_note` WHERE demographic_no IN (@id, @id2);
DELETE FROM `casemgmt_cpp` WHERE demographic_no IN (@id, @id2);
DELETE FROM `casemgmt_issue` WHERE demographic_no IN (@id, @id2);
DELETE FROM `eChart` WHERE demographicNo IN (@id, @id2);
DELETE FROM `client_image` WHERE demographic_no IN (@id, @id2);

-- Guard: only delete low-id demo rows when demo patient records were actually found above.
-- If @id and @id2 are both NULL this database has no demo data so skip the block.
SET @has_demo_data = IF(COALESCE(@id, @id2) IS NOT NULL, 1, 0);

DELETE FROM `hl7TextInfo` WHERE `requesting_client`="DR. NORMAN BETHUNE" AND @has_demo_data;
DELETE FROM `hl7TextInfo` WHERE `requesting_client`="DR. OSCARDOC" AND @has_demo_data;
DELETE FROM `hl7TextMessage` WHERE `lab_id`<60 AND @has_demo_data;
DELETE FROM `measurements` WHERE `id`<17 AND @has_demo_data;
DELETE FROM `measurementsExt` WHERE `measurement_id`<17 AND @has_demo_data;
DELETE FROM `patientLabRouting` WHERE `lab_no`<60 AND @has_demo_data;
DELETE FROM `providerLabRouting` WHERE `lab_no`<60 AND @has_demo_data;
DELETE FROM `professionalSpecialists` WHERE `fName`="Sam" AND `lName`="Spade" AND @has_demo_data;
DELETE FROM `serviceSpecialists` WHERE `specId` <2 AND @has_demo_data;

-- DELETE FROM `messagelisttbl` WHERE `messagelisttbl`.`id` = 1;
-- DELETE FROM `messagetbl` WHERE `messagetbl`.`messageid` = 1;


DELETE FROM `drugs` WHERE `drugid`=1 AND @has_demo_data;

