-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
-- Let nurses see the E-Chart's Other Meds, Risk Factors, Family History and Medical History
-- sections. OSCAR seeded these four objects for doctor and admin only, so a nurse opening a
-- chart got those boxes empty. Grant read to the nurse roles CARLOS seeds (nurse, RN, RPN,
-- Nurse Manager) where the clinic has that role: a clinic that deleted one gets no row for it.
--
-- Each grant takes the role name from secRole, so it carries the clinic's own spelling: the
-- application matches role names exactly, and the primary key ignores case, so a row spelled
-- differently from secRole would grant nothing and stop an administrator granting the role
-- later. A role with any row of its own for one of these objects keeps it, grant or denial, so
-- a clinic that already decided keeps its decision. Administrators can remove these grants in
-- Administration. One statement per role and object: the shape the demo dataset contract
-- test (scripts/demo-dataset-contract.test.js) replays.

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.otherMeds', 'r', 0, NULL FROM secRole
WHERE role_name = 'nurse'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'nurse' AND objectName = '_newCasemgmt.otherMeds'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.riskFactors', 'r', 0, NULL FROM secRole
WHERE role_name = 'nurse'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'nurse' AND objectName = '_newCasemgmt.riskFactors'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.familyHistory', 'r', 0, NULL FROM secRole
WHERE role_name = 'nurse'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'nurse' AND objectName = '_newCasemgmt.familyHistory'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.medicalHistory', 'r', 0, NULL FROM secRole
WHERE role_name = 'nurse'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'nurse' AND objectName = '_newCasemgmt.medicalHistory'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.otherMeds', 'r', 0, NULL FROM secRole
WHERE role_name = 'RN'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'RN' AND objectName = '_newCasemgmt.otherMeds'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.riskFactors', 'r', 0, NULL FROM secRole
WHERE role_name = 'RN'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'RN' AND objectName = '_newCasemgmt.riskFactors'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.familyHistory', 'r', 0, NULL FROM secRole
WHERE role_name = 'RN'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'RN' AND objectName = '_newCasemgmt.familyHistory'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.medicalHistory', 'r', 0, NULL FROM secRole
WHERE role_name = 'RN'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'RN' AND objectName = '_newCasemgmt.medicalHistory'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.otherMeds', 'r', 0, NULL FROM secRole
WHERE role_name = 'RPN'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'RPN' AND objectName = '_newCasemgmt.otherMeds'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.riskFactors', 'r', 0, NULL FROM secRole
WHERE role_name = 'RPN'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'RPN' AND objectName = '_newCasemgmt.riskFactors'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.familyHistory', 'r', 0, NULL FROM secRole
WHERE role_name = 'RPN'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'RPN' AND objectName = '_newCasemgmt.familyHistory'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.medicalHistory', 'r', 0, NULL FROM secRole
WHERE role_name = 'RPN'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'RPN' AND objectName = '_newCasemgmt.medicalHistory'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.otherMeds', 'r', 0, NULL FROM secRole
WHERE role_name = 'Nurse Manager'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'Nurse Manager' AND objectName = '_newCasemgmt.otherMeds'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.riskFactors', 'r', 0, NULL FROM secRole
WHERE role_name = 'Nurse Manager'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'Nurse Manager' AND objectName = '_newCasemgmt.riskFactors'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.familyHistory', 'r', 0, NULL FROM secRole
WHERE role_name = 'Nurse Manager'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'Nurse Manager' AND objectName = '_newCasemgmt.familyHistory'
);

INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
SELECT role_name, '_newCasemgmt.medicalHistory', 'r', 0, NULL FROM secRole
WHERE role_name = 'Nurse Manager'
AND NOT EXISTS (
    SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'Nurse Manager' AND objectName = '_newCasemgmt.medicalHistory'
);
