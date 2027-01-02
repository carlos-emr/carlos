<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Who may see and do what

The rights model of CARLOS EMR as it is, how OpenEMR and FHIR handle the same question, and what could be added later. Decided by the owner on 31 December 2026: access
stays by role, nothing that works today breaks, and the model stays open for finer rules.

## The model today

A right is a row in `secObjPrivilege`: a role or one person, an object such as `_lab` or `_appointment`, a level. All questions go through `SecurityInfoManager`.

- **By role, for any patient.** A person has one or more roles, and the rights of the roles add up. The shipped roles differ widely: a doctor has over 130 rows, a nurse
  20, a receptionist 8 (among them appointments, patients and billing). An administrator runs the system and has no `_demographic`, `_eChart`, `_lab` or `_rx`.
- **Levels:** `r` read, `u` update, `w` write, `d` delete, `x` all, `o` no rights.
- **One person can differ from the role.** A row for the person counts more than the rows of the roles at the same priority, and "no rights" for the person always wins.
- **A clinic changes its roles itself.** So the shipped rows do not show who uses a page in a real clinic.
- **One patient can be closed,** with a row such as `_demographic$123` or `_eChart$123`. No such row is shipped. Only pages that ask for the patient know about it.
- **Sites and teams:** `_site_access_privacy` and `_team_access_privacy` limit a person to the own sites or team, on the pages that ask for them.
- **A page declares its right** on the handler (`@RequiresPrivilege`), see [web-pages.md](web-pages.md).

## How others do it

| Question | OpenEMR | FHIR and SMART | CARLOS |
|---|---|---|---|
| What decides | Groups of users; several groups add up, a denial wins | Nothing prescribed: the system behind it decides | Roles; they add up, a denial for the person wins |
| Levels | view, add only, limited write, write | create, read, update, delete, search | read, update, write, delete, all |
| One patient | An optional module. Administrators see all, roles can be exempt, and staff who are not attached to a patient can still book | Possible through attributes of the person, the patient and the purpose | Possible with a row for the patient, off by default |
| Sensitive content | A right for encounters marked "high" | Labels on the record, for example "restricted" | A closed record; notes by role of the issue |
| Emergency | Separate accounts that are switched on when needed | The person declares it, and that is recorded | Nothing of its own |
| Connected apps | | An app never gets more than the system behind it allows | The rights of the user count |

## What follows

Now, in the Spring MVC migration: no change of the model. One declared right for each page, one place that answers, holes closed narrowly, and a test that each role still
gets what it got on the release.

Later, if clinics want it, each as a decision of its own:

1. **Emergency access:** the person opens a closed record with a reason, for a short time, and the audit log keeps it. This should come before more records are closed.
2. **Closing records on more pages.** Off by default; the front desk can still find and book every patient; roles can be exempt. OpenEMR's module shows the same limits.
3. **A label on the record** ("restricted") instead of a row for each person and patient.
4. **A level "add only":** for example, add a note or a document and change none.

The FHIR resource `Permission` is still at maturity 0, so CARLOS should not build on it.

Sources, read on 31 December 2026: OpenEMR [groups](https://www.open-emr.org/wiki/index.php/Basic_User_ACLs_In_OpenEMR_And_How_To_Customize_Them),
[list of rights](https://open-emr.org/wiki/index.php/Access_Controls_Listing), [patient privacy module](https://www.open-emr.org/wiki/index.php/Patient_Privacy_Module),
[emergency access](https://www.open-emr.org/wiki/index.php/6._Emergency_Access_Procedure); FHIR [security](https://hl7.org/fhir/security.html),
[labels](https://hl7.org/fhir/security-labels.html), [audit](https://hl7.org/fhir/auditevent.html), [Permission](https://hl7.org/fhir/permission.html);
[SMART scopes](https://hl7.org/fhir/smart-app-launch/scopes-and-launch-context.html). Some of the OpenEMR pages are old; none lists the rights of each default group.
