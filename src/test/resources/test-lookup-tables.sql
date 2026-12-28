-- SPDX-License-Identifier: GPL-3.0-or-later
-- Copyright (c) 2025. Magenta Health. All Rights Reserved.
--
-- This software is published under the GPL GNU General Public License.
-- This program is free software; you can redistribute it and/or
-- modify it under the terms of the GNU General Public License
-- as published by the Free Software Foundation; either version 3
-- of the License, or (at your option) any later version.
--
-- This program is distributed in the hope that it will be useful,
-- but WITHOUT ANY WARRANTY; without even the implied warranty of
-- MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
-- GNU General Public License for more details.
--
-- You should have received a copy of the GNU General Public License
-- along with this program; if not, write to the Free Software
-- Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
--
-- This software was written for
-- Magenta Health
-- Toronto, Ontario, Canada
--
-- Modifications by CARLOS Contributors, 2026.

-- Test lookup tables for reference data
-- These tables are referenced by formula annotations or native SQL but do not have dedicated entity classes

-- Hibernate's legacy String mapping defaults to VARCHAR(255), whereas the production
-- V1 baseline stores complete base64 HL7 reports in LONGTEXT. Match that capacity so
-- real upload integration tests exercise the same storage contract as installed clinics.
ALTER TABLE hl7TextMessage MODIFY COLUMN message LONGTEXT;

-- Failed lab cleanup archives complete row XML; the production baseline uses TEXT.
ALTER TABLE recyclebin MODIFY COLUMN table_content TEXT;

-- eForm templates and saved instances store full HTML documents; the production V1 baseline uses MEDIUMTEXT.
ALTER TABLE eform MODIFY COLUMN form_html MEDIUMTEXT;
ALTER TABLE eform_data MODIFY COLUMN form_data MEDIUMTEXT;

-- ichppccode table: hbm2ddl cannot auto-create because @GeneratedValue(IDENTITY)
-- is incompatible with String-typed PK in H2
CREATE TABLE IF NOT EXISTS ichppccode (
    ichppccode VARCHAR(20) NOT NULL PRIMARY KEY,
    diagnostic_code VARCHAR(50),
    description VARCHAR(255)
);

-- icd9synonym table: referenced by FK from icd9 entity
CREATE TABLE IF NOT EXISTS icd9synonym (
    dxcode VARCHAR(10) NOT NULL PRIMARY KEY,
    synonym VARCHAR(255)
);

-- Gender lookup table used by the Demographic sex description formula
CREATE TABLE IF NOT EXISTS lst_gender (
    code char(1) NOT NULL PRIMARY KEY,
    description varchar(80),
    isactive tinyint(1) DEFAULT 1,
    displayorder int(10)
);

-- MySQL-compatible upserts run on both H2 MODE=MySQL and MariaDB.
INSERT INTO lst_gender (code, description, isactive, displayorder) VALUES
('M', 'Male', 1, 1),
('F', 'Female', 1, 2),
('X', 'Non-binary', 1, 3),
('U', 'Unknown', 1, 4),
('O', 'Other', 1, 5)
ON DUPLICATE KEY UPDATE description=VALUES(description), isactive=VALUES(isactive), displayorder=VALUES(displayorder);

-- Demographic merged table (for head record lookup)
CREATE TABLE IF NOT EXISTS demographic_merged (
    id int AUTO_INCREMENT PRIMARY KEY,
    demographic_no int NOT NULL,
    merged_to int,
    deleted tinyint(1) DEFAULT 0,
    created_date datetime DEFAULT CURRENT_TIMESTAMP
);

-- Health safety table (for alert count)
CREATE TABLE IF NOT EXISTS health_safety (
    id int AUTO_INCREMENT PRIMARY KEY,
    demographic_no int NOT NULL,
    description text,
    created_date datetime DEFAULT CURRENT_TIMESTAMP
);

-- Service restriction lookup table (for ProgramClientRestriction formula)
CREATE TABLE IF NOT EXISTS lst_service_restriction (
    id varchar(36) NOT NULL PRIMARY KEY,
    description varchar(255),
    isactive tinyint(1) DEFAULT 1
);

-- Joint admissions table (for ProgramQueue formula)
CREATE TABLE IF NOT EXISTS joint_admissions (
    id int AUTO_INCREMENT PRIMARY KEY,
    client_id int NOT NULL,
    head_client_id int,
    archived tinyint(1) DEFAULT 0,
    created_date datetime DEFAULT CURRENT_TIMESTAMP
);

-- =====================================================================
-- Reference data for healthcare domain integration tests
-- =====================================================================

-- Appointment status reference data
-- Table name must match @Table(name = "appointment_status") in AppointmentStatus.java
-- CREATE TABLE IF NOT EXISTS as safety net in case entity scan doesn't auto-create
CREATE TABLE IF NOT EXISTS appointment_status (
    id int AUTO_INCREMENT PRIMARY KEY,
    status varchar(10),
    description varchar(80),
    active int DEFAULT 1,
    editable int DEFAULT 1,
    icon varchar(50) DEFAULT '',
    color varchar(20) DEFAULT '',
    short_letters varchar(10),
    short_letter_colour varchar(20)
);

INSERT INTO appointment_status (status, description, active, editable, icon, color) VALUES
('t', 'Confirmed', 1, 1, '', ''),
('N', 'No Show', 1, 1, '', ''),
('C', 'Cancelled', 1, 1, '', ''),
('H', 'Here', 1, 1, '', '')
ON DUPLICATE KEY UPDATE description=VALUES(description), active=VALUES(active), editable=VALUES(editable),
icon=VALUES(icon), color=VALUES(color);

-- Schedule template codes reference data
-- Table name matches @Table(name = "scheduletemplatecode") in ScheduleTemplateCode.java
CREATE TABLE IF NOT EXISTS scheduletemplatecode (
    id int AUTO_INCREMENT PRIMARY KEY,
    code char(1),
    description varchar(80),
    duration varchar(10),
    color varchar(20),
    confirm varchar(10) DEFAULT '',
    bookinglimit int DEFAULT 1
);

INSERT INTO scheduletemplatecode (id, code, description, duration, color, confirm, bookinglimit) VALUES
(1, 'A', 'Available', '15', '00FF00', '', 1),
(2, 'P', 'Primary Care', '15', '0000FF', '', 1),
(3, '-', 'Not Available', '15', 'FF0000', '', 0)
ON DUPLICATE KEY UPDATE code=VALUES(code), description=VALUES(description), duration=VALUES(duration),
color=VALUES(color), confirm=VALUES(confirm), bookinglimit=VALUES(bookinglimit);

-- =====================================================================
-- Tables referenced by formula columns
-- These tables are needed because formula subselects execute even when
-- the formula columns are not directly queried.
-- =====================================================================

-- casemgmt_note_ext table (used by CaseManagementNoteExt entity)
-- Defined defensively for tests that need the note extension table before entity DDL runs
CREATE TABLE IF NOT EXISTS casemgmt_note_ext (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    note_id BIGINT,
    key_val VARCHAR(255),
    `value` VARCHAR(255),
    date_value TIMESTAMP
);

-- secRole table (referenced by CaseManagementNote formula:
-- "select r.role_name from secRole r where r.role_no = reporter_caisi_role")
CREATE TABLE IF NOT EXISTS secRole (
    role_no INT AUTO_INCREMENT PRIMARY KEY,
    role_name VARCHAR(100),
    description VARCHAR(255)
);

-- program table (referenced by CaseManagementNote formula:
-- "select p.name from program p where p.id = program_no")
CREATE TABLE IF NOT EXISTS program (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(255),
    type VARCHAR(50),
    facilityId INT,
    description VARCHAR(255)
);

-- lst_field_category table (referenced by LookupTableDefValue formula:
-- "select t.description from lst_field_category t where t.id=moduleId")
CREATE TABLE IF NOT EXISTS lst_field_category (
    id VARCHAR(10) NOT NULL PRIMARY KEY,
    description VARCHAR(255)
);

-- lst_orgcd table (mapped by LstOrgcd)
CREATE TABLE IF NOT EXISTS lst_orgcd (
    code VARCHAR(8) NOT NULL PRIMARY KEY,
    description VARCHAR(240),
    activeyn INT,
    orderbyindex INT,
    codetree VARCHAR(80),
    fullCode VARCHAR(80),
    codeCsv VARCHAR(80)
);

-- app_lookuptable table (mapped by LookupTableDefValue)
CREATE TABLE IF NOT EXISTS app_lookuptable (
    tableId VARCHAR(20) NOT NULL PRIMARY KEY,
    table_name VARCHAR(255),
    description VARCHAR(255),
    activeyn BOOLEAN DEFAULT TRUE,
    readonly BOOLEAN DEFAULT FALSE,
    istree BOOLEAN DEFAULT FALSE,
    treecode_length INT DEFAULT 0,
    moduleid VARCHAR(10)
);

-- app_lookuptable_fields table (mapped by FieldDefValue)
CREATE TABLE IF NOT EXISTS app_lookuptable_fields (
    tableid VARCHAR(20) NOT NULL,
    fieldname VARCHAR(100) NOT NULL,
    fielddesc VARCHAR(255),
    fieldtype VARCHAR(10),
    edityn BOOLEAN DEFAULT TRUE,
    lookuptable VARCHAR(20),
    fieldsql VARCHAR(255),
    fieldindex INT,
    autoyn BOOLEAN DEFAULT FALSE,
    uniqueyn BOOLEAN DEFAULT FALSE,
    genericidx INT,
    fieldlength INT,
    PRIMARY KEY (tableid, fieldname)
);

-- BC billing lookup tables (no JPA entity, accessed via native SQL in BillingBCDao)
CREATE TABLE IF NOT EXISTS billinglocation (
    billinglocation varchar(10) DEFAULT '00',
    billinglocation_desc varchar(200) DEFAULT '',
    region varchar(5) DEFAULT ''
);

CREATE TABLE IF NOT EXISTS billingvisit (
    visittype varchar(10) DEFAULT '00',
    visit_desc varchar(100) DEFAULT '',
    region varchar(5) DEFAULT ''
);

CREATE TABLE IF NOT EXISTS wcb_side (
    sidetype char(2) DEFAULT '00',
    sidedesc varchar(30) DEFAULT '',
    usagenote varchar(255) DEFAULT ''
);

-- Fix wcb table: dual entity mapping (Wcb + WCB) causes hbm2ddl to create
-- the id column without IDENTITY when primitive int id (from WCB.java) is processed last.
-- This ALTER ensures auto-increment works for both entity types.
ALTER TABLE wcb MODIFY COLUMN id INT AUTO_INCREMENT;

-- Insert default secrole record for FK constraints (program_provider.role_id -> secrole.role_no).
-- The secrole table is managed by the Secrole entity, so hbm2ddl drops and recreates it empty.
INSERT INTO secRole (role_no, role_name, description) VALUES (1, 'doctor', 'Doctor role')
ON DUPLICATE KEY UPDATE role_name=VALUES(role_name), description=VALUES(description);

-- Native population reporting joins this un-mapped baseline table.
-- The production log query explicitly selects this index; H2 ignores index hints.
CREATE INDEX IF NOT EXISTS `datetime` ON `log` (`dateTime`);

CREATE TABLE IF NOT EXISTS IssueGroupIssues (
    issueGroupId INT NOT NULL,
    issue_id INT NOT NULL,
    UNIQUE (issueGroupId, issue_id)
);

-- Legacy Facility table retained for FK compatibility (program.facilityId, demographic_merged, etc.)
-- after removing the Facility JPA entity and UI. Aligned column-for-column with V1__baseline_schema.sql.
CREATE TABLE IF NOT EXISTS Facility (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE,
    description VARCHAR(150) DEFAULT NULL,
    contactName VARCHAR(255) DEFAULT NULL,
    contactEmail VARCHAR(255) DEFAULT NULL,
    contactPhone VARCHAR(255) DEFAULT NULL,
    hic TINYINT(1) NOT NULL,
    disabled TINYINT(1) NOT NULL,
    orgId INT NOT NULL,
    sectorId INT NOT NULL,
    enableHealthNumberRegistry TINYINT(1) NOT NULL,
    enableDigitalSignatures TINYINT(1) NOT NULL,
    ocanServiceOrgNumber INT NOT NULL DEFAULT 0,
    enableOcanForms TINYINT(1) NOT NULL,
    enableCbiForm TINYINT(1) NOT NULL,
    enableAnonymous TINYINT(1) NOT NULL,
    enablePhoneEncounter TINYINT(1) NOT NULL,
    enableGroupNotes TINYINT(1) NOT NULL DEFAULT 0,
    lastUpdated DATETIME NOT NULL,
    enableEncounterTime TINYINT(1) NOT NULL,
    enableEncounterTransportationTime TINYINT(1) NOT NULL,
    registrationIntake INT DEFAULT NULL,
    rxInteractionWarningLevel INT NOT NULL,
    displayAllVacancies INT NOT NULL,
    vacancyWithdrawnTicklerProvider VARCHAR(25) DEFAULT NULL,
    vacancyWithdrawnTicklerDemographic INT DEFAULT NULL,
    assignNewVacancyTicklerProvider VARCHAR(25) DEFAULT NULL,
    assignNewVacancyTicklerDemographic INT DEFAULT NULL,
    assignRejectedVacancyApplicant VARCHAR(25) DEFAULT NULL
);

INSERT INTO Facility (
    id, name, description, hic, disabled, orgId, sectorId,
    enableHealthNumberRegistry, enableDigitalSignatures, ocanServiceOrgNumber,
    enableOcanForms, enableCbiForm, enableAnonymous, enablePhoneEncounter,
    enableGroupNotes, lastUpdated, enableEncounterTime,
    enableEncounterTransportationTime, rxInteractionWarningLevel, displayAllVacancies
) VALUES (
    1, 'Clinic', 'Default Clinic', 0, 0, 0, 0,
    0, 1, 0,
    0, 0, 0, 0,
    0, CURRENT_TIMESTAMP, 0,
    0, 0, 0
) ON DUPLICATE KEY UPDATE name = VALUES(name);

-- Legacy program_queue table retained in baseline schema and referenced by LookupDao.
CREATE TABLE IF NOT EXISTS program_queue (
    queue_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    client_id BIGINT NOT NULL DEFAULT 0,
    referral_date DATETIME DEFAULT NULL,
    provider_no BIGINT NOT NULL DEFAULT 0,
    notes VARCHAR(255) DEFAULT NULL,
    program_id BIGINT NOT NULL DEFAULT 0,
    status VARCHAR(30) DEFAULT NULL,
    referral_id BIGINT DEFAULT NULL,
    temporary_admission_flag TINYINT(1) DEFAULT NULL,
    present_problems VARCHAR(255) DEFAULT NULL,
    intake_id INT DEFAULT NULL
);
