-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
-- Clinic Messages (site-aware SystemMessage) and Issue Editor delegated RBAC privileges.
-- Replaces legacy CAISI SystemMessage/FacilityMessage administration with core Clinic Messages
-- scoped optionally to CARLOS Sites (`site.site_id`), and promotes Issue Editor to core Admin.

ALTER TABLE `SystemMessage` ADD COLUMN IF NOT EXISTS `site_id` INT NULL;
CREATE INDEX IF NOT EXISTS `idx_system_message_expiry_site` ON `SystemMessage` (`expiryDate`, `site_id`);

INSERT INTO `secObjectName` (`objectName`, `description`, `orgapplicable`)
SELECT '_admin.systemMessage', 'Clinic Messages Administration', 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `secObjectName` WHERE `objectName` = '_admin.systemMessage');

INSERT INTO `secObjectName` (`objectName`, `description`, `orgapplicable`)
SELECT '_admin.issueEditor', 'Issue Editor Administration', 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `secObjectName` WHERE `objectName` = '_admin.issueEditor');

INSERT INTO `secObjPrivilege` (`roleUserGroup`, `objectName`, `privilege`, `priority`, `provider_no`)
SELECT 'admin', '_admin.systemMessage', 'x', 0, '999998' FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `secObjPrivilege`
    WHERE `roleUserGroup` = 'admin' AND `objectName` = '_admin.systemMessage'
);

INSERT INTO `secObjPrivilege` (`roleUserGroup`, `objectName`, `privilege`, `priority`, `provider_no`)
SELECT 'admin', '_admin.issueEditor', 'x', 0, '999998' FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `secObjPrivilege`
    WHERE `roleUserGroup` = 'admin' AND `objectName` = '_admin.issueEditor'
);
