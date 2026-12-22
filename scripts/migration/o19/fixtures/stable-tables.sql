-- OSCAR EMR, GNU GPL v2 (upstream COPYING). Schema only. See PROVENANCE.md.
-- https://bitbucket.org/oscaremr/oscar.git stable @ b425be066fa17f7dff0a4e0ee58e41bf89b83d81

-- database/mysql/oscarinit.sql

CREATE TABLE `AppointmentSearch` (
  `id` int(10) NOT NULL AUTO_INCREMENT,
  `providerNo` varchar(6) DEFAULT NULL,
  `searchType` varchar(100) DEFAULT NULL,
  `searchName` varchar(100) DEFAULT NULL,
  `fileContents` mediumblob,
  `updateDate` datetime DEFAULT NULL,
  `createDate` datetime DEFAULT NULL,
  `active` tinyint(1) DEFAULT NULL,
  `uuid` char(40) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `providerNo` (`providerNo`),
  KEY `uuid` (`uuid`)
);

CREATE TABLE `CVCImmunization` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `versionId` int(11) DEFAULT NULL,
  `snomedConceptId` varchar(255) DEFAULT NULL,
  `displayName` varchar(255) DEFAULT NULL,
  `picklistName` varchar(255) DEFAULT NULL,
  `generic` tinyint(1) DEFAULT NULL,
  `prevalence` int(11) DEFAULT NULL,
  `parentConceptId` varchar(255) DEFAULT NULL,
  `ispa` tinyint(1) DEFAULT NULL,
  `typicalDose` varchar(255) DEFAULT NULL,
  `typicalDoseUofM` varchar(255) DEFAULT NULL,
  `route` varchar(10) DEFAULT NULL,
  `strength` varchar(255) DEFAULT NULL,
  `shelfStatus` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

CREATE TABLE `CVCMapping` (
  `id` int(10) NOT NULL AUTO_INCREMENT,
  `oscarName` varchar(255) DEFAULT NULL,
  `cvcSnomedId` varchar(255) DEFAULT NULL,
  `preferCVC` tinyint(1) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

CREATE TABLE `CVCMedication` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `versionId` int(11) DEFAULT NULL,
  `din` int(11) DEFAULT NULL,
  `dinDisplayName` varchar(255) DEFAULT NULL,
  `snomedCode` varchar(255) DEFAULT NULL,
  `snomedDisplay` varchar(255) DEFAULT NULL,
  `status` varchar(40) DEFAULT NULL,
  `isBrand` tinyint(1) DEFAULT NULL,
  `manufacturerId` int(11) DEFAULT NULL,
  `manufacturerDisplay` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

CREATE TABLE `CVCMedicationGTIN` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `cvcMedicationId` int(11) NOT NULL,
  `gtin` varchar(255) NOT NULL,
  PRIMARY KEY (`id`)
);

CREATE TABLE `CVCMedicationLotNumber` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `cvcMedicationId` int(11) NOT NULL,
  `lotNumber` varchar(255) NOT NULL,
  `expiryDate` date DEFAULT NULL,
  PRIMARY KEY (`id`)
);

CREATE TABLE `DHIRSubmissionLog` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `demographicNo` int(11) DEFAULT NULL,
  `preventionId` int(11) DEFAULT NULL,
  `submitterProviderNo` varchar(255) DEFAULT NULL,
  `status` varchar(255) DEFAULT NULL,
  `dateCreated` datetime DEFAULT NULL,
  `transactionId` varchar(100) DEFAULT NULL,
  `bundleId` varchar(255) DEFAULT NULL,
  `response` mediumtext,
  `clientRequestId` varchar(100) DEFAULT NULL,
  `clientResponseId` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

-- database/mysql/updates/update-2018-07-23.sql also declares this column.
ALTER TABLE `DHIRSubmissionLog` ADD COLUMN `contentLocation` varchar(255);

CREATE TABLE `DocumentExtraReviewer` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `documentNo` int(11) DEFAULT NULL,
  `reviewerProviderNo` varchar(40) DEFAULT NULL,
  `reviewDateTime` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
);

CREATE TABLE `EFormDocs` (
  `id` int(10) NOT NULL AUTO_INCREMENT,
  `fdid` int(10) NOT NULL,
  `document_no` int(10) NOT NULL,
  `doctype` char(1) NOT NULL,
  `deleted` char(1) DEFAULT NULL,
  `attach_date` date DEFAULT NULL,
  `provider_no` varchar(6) NOT NULL,
  PRIMARY KEY (`id`)
);

CREATE TABLE `ISO36612` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `code` varchar(255) DEFAULT NULL,
  `province` varchar(255) DEFAULT NULL,
  `country` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

CREATE TABLE `PreventionReport` (
  `id` int(10) NOT NULL AUTO_INCREMENT,
  `providerNo` varchar(6) DEFAULT NULL,
  `reportName` varchar(255) DEFAULT NULL,
  `json` text,
  `updateDate` datetime DEFAULT NULL,
  `createDate` datetime DEFAULT NULL,
  `active` tinyint(1) DEFAULT NULL,
  `archived` tinyint(1) DEFAULT NULL,
  `uuid` varchar(50) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

CREATE TABLE `consultationRequestExtArchive` (
  `id` int(10) NOT NULL AUTO_INCREMENT,
  `originalId` int(10) NOT NULL,
  `requestId` int(10) NOT NULL,
  `name` varchar(100) NOT NULL,
  `value` text NOT NULL,
  `dateCreated` date NOT NULL,
  `consultationRequestArchiveId` int(10) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `requestId` (`requestId`)
);

CREATE TABLE `consultationRequestsArchive` (
  `Id` int(10) NOT NULL AUTO_INCREMENT,
  `referalDate` date DEFAULT NULL,
  `serviceId` int(10) DEFAULT NULL,
  `specId` int(10) DEFAULT NULL,
  `appointmentDate` date DEFAULT NULL,
  `appointmentTime` time DEFAULT NULL,
  `reason` text,
  `clinicalInfo` text,
  `currentMeds` text,
  `allergies` text,
  `providerNo` varchar(6) DEFAULT NULL,
  `demographicNo` int(10) DEFAULT NULL,
  `status` char(2) DEFAULT NULL,
  `statusText` text,
  `sendTo` varchar(20) DEFAULT NULL,
  `requestId` int(10) NOT NULL,
  `concurrentProblems` text,
  `urgency` char(2) DEFAULT NULL,
  `appointmentInstructions` varchar(256) DEFAULT NULL,
  `patientWillBook` tinyint(1) DEFAULT NULL,
  `followUpDate` date DEFAULT NULL,
  `site_name` varchar(255) DEFAULT NULL,
  `signature_img` varchar(20) DEFAULT NULL,
  `letterheadName` varchar(255) DEFAULT NULL,
  `letterheadAddress` text,
  `letterheadPhone` varchar(50) DEFAULT NULL,
  `letterheadFax` varchar(50) DEFAULT NULL,
  `lastUpdateDate` datetime NOT NULL,
  `fdid` int(10) DEFAULT NULL,
  `source` varchar(50) DEFAULT NULL,
  PRIMARY KEY (`Id`)
);

CREATE TABLE `erefer_attachment` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `demographic_no` int(11) DEFAULT NULL,
  `created` datetime DEFAULT NULL,
  `archived` tinyint(1) DEFAULT '0',
  PRIMARY KEY (`id`)
);

CREATE TABLE `erefer_attachment_data` (
  `erefer_attachment_id` int(11) NOT NULL DEFAULT '0',
  `lab_id` int(11) NOT NULL DEFAULT '0',
  `lab_type` varchar(20) NOT NULL DEFAULT '',
  PRIMARY KEY (`erefer_attachment_id`,`lab_id`,`lab_type`)
);

CREATE TABLE IF NOT EXISTS `form_boolean_value` (
   `form_name` varchar(50) NOT NULL,
   `form_id` int(10) NOT NULL,
   `field_name` varchar(50) NOT NULL,
   `value` tinyint(1),
   PRIMARY KEY (`form_name`,`form_id`,`field_name`)
 );

CREATE TABLE IF NOT EXISTS `formRourke2017` (
   `ID` int(10) NOT NULL AUTO_INCREMENT,
   `demographic_no` int(10),
   `c_male` varchar(2),
   `c_female` varchar(2),
   `provider_no` varchar(6),
   `formCreated` date,
   `formEdited` timestamp NOT NULL ON UPDATE CURRENT_TIMESTAMP,
   `c_lastVisited` char(3),
   `c_birthRemarks` text,
   `c_riskFactors` text,
   `c_famHistory` text,
   `c_pName` varchar(60),
   `c_birthDate` date,
   `c_length` varchar(6),
   `c_headCirc` varchar(6),
   `c_birthWeight` varchar(7),
   `c_dischargeWeight` varchar(7),
   `c_fsa` char(3),
   `start_of_gestation` DATE,
   `c_APGAR1min` int(11),
   `c_APGAR5min` int(11),
   `p1_date1w` date,
   `p1_date2w` date,
   `p1_date1m` date,
   `p1_ht1w` varchar(5),
   `p1_wt1w` varchar(5),
   `p1_hc1w` varchar(5),
   `p1_ht2w` varchar(5),
   `p1_wt2w` varchar(5),
   `p1_hc2w` varchar(5),
   `p1_ht1m` varchar(5),
   `p1_wt1m` varchar(5),
   `p1_hc1m` varchar(5),
   `p1_pConcern1w` text,
   `p1_pConcern2w` text,
   `p1_pConcern1m` text,
   `p1_development1w` text,
   `p1_development2w` text,
   `p1_development1m` text,
   `p1_problems1w` text,
   `p1_problems2w` text,
   `p1_problems1m` text,
   `p1_signature2w` varchar(250),
   `p2_date2m` date,
   `p2_date4m` date,
   `p2_date6m` date,
   `p2_ht2m` varchar(5),
   `p2_wt2m` varchar(5),
   `p2_hc2m` varchar(5),
   `p2_ht4m` varchar(5),
   `p2_wt4m` varchar(5),
   `p2_hc4m` varchar(5),
   `p2_ht6m` varchar(5),
   `p2_wt6m` varchar(5),
   `p2_hc6m` varchar(5),
   `p2_pConcern2m` text,
   `p2_pConcern4m` text,
   `p2_pConcern6m` text,
   `p2_nutrition2m` text,
   `p2_nutrition4m` text,
   `p2_development2m` text,
   `p2_development4m` text,
   `p2_development6m` text,
   `p2_problems2m` text,
   `p2_problems4m` text,
   `p2_problems6m` text,
   `p2_signature2m` varchar(250),
   `p2_signature4m` varchar(250),
   `p3_date9m` date,
   `p3_date12m` date,
   `p3_date15m` date,
   `p3_ht9m` varchar(5),
   `p3_wt9m` varchar(5),
   `p3_hc9m` varchar(5),
   `p3_ht12m` varchar(5),
   `p3_wt12m` varchar(5),
   `p3_hc12m` varchar(5),
   `p3_ht15m` varchar(5),
   `p3_wt15m` varchar(5),
   `p3_hc15m` varchar(5),
   `p3_pConcern9m` text,
   `p3_pConcern12m` text,
   `p3_pConcern15m` text,
   `p3_nutrition12m` text,
   `p3_nutrition15m` text,
   `p3_development9m` text,
   `p3_development12m` text,
   `p3_development15m` text,
   `p3_problems9m` text,
   `p3_problems12m` text,
   `p3_problems15m` text,
   `p3_signature9m` varchar(250),
   `p3_signature12m` varchar(250),
   `p3_signature15m` varchar(250),
   `p4_date18m` date,
   `p4_date24m` date,
   `p4_date48m` date,
   `p4_ht18m` varchar(5),
   `p4_wt18m` varchar(5),
   `p4_hc18m` varchar(5),
   `p4_ht24m` varchar(5),
   `p4_wt24m` varchar(5),
   `p4_hc24m` varchar(5),
   `p4_ht48m` varchar(5),
   `p4_bmi24m` varchar(5),
   `p4_bmi48m` varchar(10),
   `p4_wt48m` varchar(5),
   `p4_pConcern18m` text,
   `p4_pConcern24m` text,
   `p4_pConcern48m` text,
   `p4_problems18m` text,
   `p4_problems24m` text,
   `p4_problems48m` text,
   `p4_signature18m` varchar(250),
   `p4_signature24m` varchar(250),
   `p4_signature48m` varchar(250),
   `p1_signature1w` varchar(250),
   `p1_signature1m` varchar(250),
   `p2_signature6m` varchar(250),
   `p1_pNutrition1w` text,
   `p1_pNutrition2w` text,
   `p1_pNutrition1m` text,
   `p1_education1w` text,
   `p1_education2w` text,
   `p1_education1m` text,
   `p1_pPhysical1w` text,
   `p1_pPhysical2w` text,
   `p1_pPhysical1m` text,
   `p1_immunization1w` text,
   `p1_immunization2w` text,
   `p1_immunization1m` text,
   `p2_nutrition6m` text,
   `p2_education2m` text,
   `p2_education4m` text,
   `p2_education6m` text,
   `p2_physical2m` text,
   `p2_physical4m` text,
   `p2_physical6m` text,
   `p2_immunization6m` text,
   `p3_nutrition9m` text,
   `p3_education9m` text,
   `p3_education12m` text,
   `p3_education15m` text,
   `p3_physical9m` text,
   `p3_physical12m` text,
   `p3_physical15m` text,
   `p4_nutrition18m` text,
   `p4_nutrition24m` text,
   `p4_nutrition48m` text,
   `p4_education18m` text,
   `p4_education24m` text,
   `p4_education48m` text,
   `p4_development18m` text,
   `p4_development24m` text,
   `p4_development48m` text,
   `p4_development36m` text,
   `p4_development60m` text,
   `p4_physical18m` text,
   `p4_physical24m` text,
   `p4_physical48m` text,
   `p4_nippisingattained` text,
   PRIMARY KEY (`ID`),
   KEY `formRourke2017_demographic_no` (`demographic_no`)
 );

CREATE TABLE `rbt_groups` (
  `id` int(11) AUTO_INCREMENT,
  `tid` int(11) DEFAULT NULL,
  `group_name` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

-- database/mysql/oscarinit_bc.sql

CREATE TABLE IF NOT EXISTS `formBCAR2020` (
  `id` int(10) NOT NULL AUTO_INCREMENT,
  `demographic_no` int(10) NOT NULL,
  `provider_no` varchar(6) NOT NULL,
  `formCreated` date DEFAULT NULL,
  `formEdited` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `id` (`id`)
);

CREATE TABLE IF NOT EXISTS `formBCAR2020Data` (
  `form_id` int(10) NOT NULL,
   `provider_no` varchar(6) NOT NULL,
  `page_no` int(1) NOT NULL,
  `field` varchar(255) NOT NULL,
  `val` varchar(255) NOT NULL DEFAULT '',
  `field_edited` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `form_data` (`form_id`,`page_no`,`field`(20))
);

CREATE TABLE IF NOT EXISTS `formBCAR2020Text` (
  `form_id` int(10) NOT NULL,
  `provider_no` varchar(6) NOT NULL,
  `page_no` int(1) NOT NULL,
  `field` varchar(255) NOT NULL,
  `val` text NOT NULL,
  `field_edited` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `form_data` (`form_id`,`page_no`,`field`(20))
);
