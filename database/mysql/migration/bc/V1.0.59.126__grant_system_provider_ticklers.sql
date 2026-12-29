-- Copyright (c) 2026 CARLOS Contributors
-- SPDX-License-Identifier: AGPL-3.0-or-later
--
-- The chronic-disease reminders (CDM_ALERTS, ALERT_POLL_FREQUENCY) run in the background as the system
-- provider '-1' and close and create ticklers. That account has no role on purpose: it holds single rights,
-- which the baseline grants for patients, e-mail, faxes and messages. This adds the one the reminders need.
-- A row a clinic already has for this pair, a denial included, is left as it is.

INSERT INTO `secObjPrivilege` (`roleUserGroup`, `objectName`, `privilege`, `priority`, `provider_no`)
SELECT '-1', '_tickler', 'x', 0, '999998' FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `secObjPrivilege`
    WHERE `roleUserGroup` = '-1' AND `objectName` = '_tickler'
);
