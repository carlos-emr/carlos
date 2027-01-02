-- SPDX-License-Identifier: AGPL-3.0-or-later
-- Only on a new, isolated legacy regression snapshot. Both accounts use demo credentials.
START TRANSACTION;
INSERT INTO security (user_name, password, provider_no, pin, b_ExpireSet, forcePasswordReset,
                      passwordUpdateDate, pinUpdateDate, lastUpdateUser, lastUpdateDate)
SELECT 'chartlab', password, '1', pin, 0, 0, NOW(), NOW(), '999998', NOW()
FROM security WHERE user_name = 'carlosdoc';

-- Both providers are doctors in 10034. Only carlosdoc also holds admin.
INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
VALUES ('admin', '_resolvedissues', 'r', 0, '999998');

UPDATE issue SET role='nurse' WHERE issue_id IN (12, 13, 14, 15);
INSERT INTO casemgmt_issue (demographic_no, issue_id, resolved, program_id, type, update_date)
VALUES (1, 12, 0, 10034, 'nurse', NOW()), (1, 13, 1, 10034, 'nurse', NOW()),
       (12, 14, 0, 10034, 'nurse', NOW()), (12, 15, 1, 10034, 'nurse', NOW());
COMMIT;
