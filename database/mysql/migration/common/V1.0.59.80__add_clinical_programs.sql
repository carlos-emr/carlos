-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
-- Core Clinical Programs, Referrals, Waitlist, and Program Staff tables + RBAC seeding.
-- Completely decoupled from legacy CAISI/PMmodule `program`/`admission`/`program_queue` tables.

CREATE TABLE IF NOT EXISTS `clinical_program` (
    `id` INT NOT NULL AUTO_INCREMENT,
    `name` VARCHAR(120) NOT NULL,
    `description` TEXT NULL,
    `site_id` INT NULL,
    `active` TINYINT(1) NOT NULL DEFAULT 1,
    `capacity` INT NULL,
    `waitlist_enabled` TINYINT(1) NOT NULL DEFAULT 1,
    `confidential` TINYINT(1) NOT NULL DEFAULT 0,
    `default_lead_provider_no` VARCHAR(6) NULL,
    `created_at` DATETIME NOT NULL,
    `updated_at` DATETIME NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_cp_active_site` (`active`, `site_id`),
    KEY `idx_cp_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `clinical_program_staff` (
    `id` INT NOT NULL AUTO_INCREMENT,
    `program_id` INT NOT NULL,
    `provider_no` VARCHAR(6) NOT NULL,
    `is_lead` TINYINT(1) NOT NULL DEFAULT 0,
    `active` TINYINT(1) NOT NULL DEFAULT 1,
    `created_at` DATETIME NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_cps_program_provider` (`program_id`, `provider_no`),
    KEY `idx_cps_provider` (`provider_no`, `active`),
    CONSTRAINT `fk_cps_program` FOREIGN KEY (`program_id`) REFERENCES `clinical_program` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS `clinical_program_referral` (
    `id` INT NOT NULL AUTO_INCREMENT,
    `program_id` INT NOT NULL,
    `demographic_no` INT NOT NULL,
    `referring_provider_no` VARCHAR(6) NOT NULL,
    `assigned_provider_no` VARCHAR(6) NULL,
    `status` VARCHAR(20) NOT NULL,
    `priority` VARCHAR(16) NOT NULL DEFAULT 'ROUTINE',
    `active_key` SMALLINT NULL,
    `reason` VARCHAR(255) NULL,
    `notes` TEXT NULL,
    `outcome_notes` TEXT NULL,
    `referred_at` DATETIME NOT NULL,
    `hold_started_at` DATETIME NULL,
    `hold_total_seconds` BIGINT NOT NULL DEFAULT 0,
    `enrolled_at` DATETIME NULL,
    `completed_at` DATETIME NULL,
    `tickler_id` INT NULL,
    `created_at` DATETIME NOT NULL,
    `updated_at` DATETIME NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_cpr_one_active` (`program_id`, `demographic_no`, `active_key`),
    KEY `idx_cpr_program_status` (`program_id`, `status`, `priority`, `referred_at`),
    KEY `idx_cpr_program_referred` (`program_id`, `referred_at`),
    KEY `idx_cpr_demo_status` (`demographic_no`, `status`),
    KEY `idx_cpr_assigned` (`assigned_provider_no`, `status`),
    CONSTRAINT `fk_cpr_program` FOREIGN KEY (`program_id`) REFERENCES `clinical_program` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

INSERT INTO `secObjectName` (`objectName`, `description`, `orgapplicable`)
SELECT '_admin.programs', 'Clinical Programs Administration', 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `secObjectName` WHERE `objectName` = '_admin.programs');

INSERT INTO `secObjectName` (`objectName`, `description`, `orgapplicable`)
SELECT '_program', 'Clinical Programs Referrals and Waitlist', 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `secObjectName` WHERE `objectName` = '_program');

INSERT INTO `secObjPrivilege` (`roleUserGroup`, `objectName`, `privilege`, `priority`, `provider_no`)
SELECT 'admin', '_admin.programs', 'x', 0, '999998' FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `secObjPrivilege`
    WHERE `roleUserGroup` = 'admin' AND `objectName` = '_admin.programs'
);

INSERT INTO `secObjPrivilege` (`roleUserGroup`, `objectName`, `privilege`, `priority`, `provider_no`)
SELECT 'admin', '_program', 'x', 0, '999998' FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `secObjPrivilege`
    WHERE `roleUserGroup` = 'admin' AND `objectName` = '_program'
);

INSERT INTO `secObjPrivilege` (`roleUserGroup`, `objectName`, `privilege`, `priority`, `provider_no`)
SELECT 'doctor', '_program', 'w', 0, '999998' FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `secObjPrivilege`
    WHERE `roleUserGroup` = 'doctor' AND `objectName` = '_program'
);

INSERT INTO `secObjPrivilege` (`roleUserGroup`, `objectName`, `privilege`, `priority`, `provider_no`)
SELECT 'nurse', '_program', 'w', 0, '999998' FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `secObjPrivilege`
    WHERE `roleUserGroup` = 'nurse' AND `objectName` = '_program'
);

INSERT INTO `secObjPrivilege` (`roleUserGroup`, `objectName`, `privilege`, `priority`, `provider_no`)
SELECT 'receptionist', '_program', 'r', 0, '999998' FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `secObjPrivilege`
    WHERE `roleUserGroup` = 'receptionist' AND `objectName` = '_program'
);
