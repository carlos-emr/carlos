<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Open points of access and security

State: 31 December 2026. The owner, 31 December 2026: "post the notes on branch this is all development I am the maintainer make it public". No patient data is in it.

Most of these points are on `release/2026.08` as well. The owner's rules for them stay: "make it secure but don't break what was working"; "receptionists have to see everyone"; access by role stays; no new checks for a single patient yet; close real holes narrowly.

Contents: 1. Open points by module. 2. What looks too tight on the release. 3. Found while designing Spring Security. 4. Pages that do not ask for the single patient. 5. The briefs for the access repairs of the release. All findings by number (`DEF-…`): [register.md](register.md). How the decisions came about: [work-log.md](work-log.md).

## 1. Open points by module

Decisions that wait for the owner: DEF-030, 031, 065, 087, 105, 108, 139, 140, 174, 175, 204, 205, 235, 236, 254, 276, 300, 301. DEF-066 to 069, 072 and 208 name the state before the release repaired them (#7945, #7946, #7949 are merged): compare first. Verified on `d48b731ea`: DEF-066 (role `_lab:r` part), DEF-067 (same-patient check + POST save), DEF-068, DEF-069, DEF-073, DEF-081, DEF-089, DEF-090, DEF-092, DEF-177 (role `_demographic:r` part), DEF-208, and retired `PatientListByAppt` / `RptDownloadCSVServlet` are already repaired or absent; DEF-072 remains open.


### Administration and schedule: access and audit, not repaired

Access stays by role (decision of the owner); no check for a single patient was added on this line. Rows are in `register.md` and `later-patient-locks.md`.

- Repaired in e1b2b210162 (all on the release too, not repaired there): roles, "Update" could give a provider a role that another of their rows holds already, so after one row was deleted the right was still there; no audit row for a new REST client, a new lab key pair, a change of who may open a schedule and "Fix Roles in Notes"; the row of a backup download did not name the file.
- DEF-301: `_admin.schedule.curprovider_only` only shortens the list of providers; the pages of the others can still be opened by address. Proposal: limit the user to their own schedule in a pull request of its own.
- The print page after booking (`appointmentaddrecordprint.jsp`) has no audit row and takes `creator` from the request.
- An administrator limited to a site sees and restricts providers of all sites on `/admin/GroupNoAcl`, as before.
- The planner lists (annual, antenatal) open with `_form` read; saving needs `_admin` or `_admin.misc` write.

### BC billing, contacts, ticklers: access and security, not repaired

No new check for a single patient was added on this line; the checks of `release/2026.08` were only moved.
- DEF-236: saving a service code (`billingAddCode`, `billingAddPrivateCode`, `billingEditCodeSave`) and the addresses around the Teleplan fee list accept `_billing` write, while their pages ask `_admin.billing` or `_admin`. The page of referral doctors asks `_admin`, its address `_billing`. Same on the release. Proposal: the narrower right of the page. Decision of the owner.
- DEF-235: every user with `_demographic` can see and change the contact directory of the clinic. Proposal: leave it.
- `billing/CA/BC/billingPreferences.jsp` prints provider names, form names and location descriptions without encoding (set by administrators).
- `/oscarMeasurements/.../ViewEditFlowsheet?demographic=…` does not ask about that patient (the parameter is not one of the known names). Same on the release.
- A hand-made address of the bill view with bills of two patients shows both below the first one's name. Same on the release.

- DEF-174: payment types are changed with `_billing` write, their page asks `_admin.billing` write. DEF-175: the INR record page opens with `_billing`, saving needs `_admin.billing`. Proposal for both: `_admin.billing` for both steps.

### Chart: weaknesses of access that are not repaired on the release
- Readings stored through the form window (`MeasurementDataController`), the health tracker and the follow-up form leave no row in the audit log. Repaired in `chart-review-rest.patch`; readings from eForms still have none of their own.
- These pages go on after the redirect to the login page because the `return` is missing: `encounter/Index2.jsp`, `casemgmt/noteBrowser.jsp`, `casemgmt/CaseManagementView.jsp`, `encounterLayout.jsp`, `TemplateFlowSheetPrint.jsp`, `DisplayMeasurementStyleSheet.jsp`, `EditMeasurementGroupStyle.jsp`. Not checked whether the servlet filter already stops such a request.
- Locks of single charts: see the list of later patient locks (`CppBoxController`/`ChartRequestProvider`). Left on purpose: access stays by role.
- DEF-140: notes locked with a password in OSCAR 19 are shown after the import to everybody who may read the notes.

### Demographics and reports: access and audit, not repaired

Access stays by role (decision of the owner); no check for a single patient was added on this line. The rows are in `later-patient-locks.md`: DEF-034 (patient sets), DEF-208 (history of addresses), servlets-1 (appointment list), servlets-2 (configured report), editappointment.jsp.

- DEF-044, not in that list yet: the pages for labels write "patient read" into the audit log before they know whether the user may read this patient: `ViewPrintDemoLabelController`, `ViewPrintDemoChartLabelController`, `ViewPrintAddressLabelController`, `ViewPrintClientLabLabelController`, lines 40-52 each.
- DEF-045: the existing check for one patient answers with an error page instead of 403 (`AppointmentManagerImpl:77-79`, `RuntimeException("Access Denied")`). Repair: `SecurityException`; the check itself stays as it is.
- The page of the demographic report admits readers of `_admin.reporting`, its handler asks for `_report`: such a user sees the form and gets 403 for the report.
- After the upload of a letter template the user is shown "Generate Letters", whose page needs `_report` or `_admin.reporting` read.

### Documents, laboratory, e-mail, fax, forms, eForms: weaknesses that are still open

Line numbers: the converted branch. The owner decided: access stays by role as on the release, no new checks for a single patient of our own. Where #7945 makes such a check, take its code over as it is.

Status of #7945 items (head `03db43009da`), verified on `d48b731ea`:
- requisition window: `c4cf2aac79f`, `1e6a29a38d5`, `3eb3a092858` (DEF-067) — **mix-up + POST repaired on `d48b731ea`** (`RequisitionLinkService.java:173-183` checks positive identity, report existence, and matching patient; `RequisitionLinkController.java:67` uses `POST /lab/SaveRequisitionLink`; no new per-patient user lock added under the access-by-role rule);
- older inbox: `1e9ff13370b` (DEF-066) — **role check repaired on `d48b731ea`** (`DmsInboxManageController` retired; `DocumentInboxLoader.java:234` checks `_lab` `"r"`; no new per-patient `visibleResults` filter added under the access-by-role rule);
- eForms: `b0371ff95b4`, `2f7428b47b0`, test `af3343619ba` (attachments, signature stamp, PDF of an eForm): DEF-072 — **still open** (owner decision / §3.9+: download/attachment helper vs browser renderer differ in author access);
- e-mail: DEF-068 and DEF-069 — **already repaired on `d48b731ea`** (`EmailManager.java:418-421` filters via `PatientRecordAccess.unlockedPatients`; `EmailComposeManager.java:142,148-150` checks `_email` READ and `isAllowedAccessToPatientRecord`, and `EmailComposeController.java:171-178,231-235` serves `/email/ViewSentEmail` view-only for read-only users without the encrypted message, stored password, or password-revealing clue).

Open and verified rows, by reading the code:
- DEF-070 `lab/CA/BC/searchreports.jsp:170-190`: names of patients whose record is closed (owner-deferred per-patient lock; `later-patient-locks.md`).
- DEF-071 three lists of a patient's eForms (`efmpatientformlist.jsp:75`, `…listdeleted.jsp:64`, `…listsingle.jsp:172`) do not ask for the lock of the chart (owner-deferred per-patient lock; `later-patient-locks.md`).
- DEF-073 **already repaired on `d48b731ea`**: `DocumentBrowserController.java:102` checks `rights.isAllowedAccessToPatientRecord(user, demographicNo)` for `function=demographic` (returns 403 on denial).
- DEF-074 **done (`11f4097ef`, `b36a0faa0`)**: `documentBrowser.jsp` repaired in `W3`; `documentReport.jsp` repaired in `W4` via `DocumentReportViewModelAssembler.java:169-170` (`function=provider`/`providers` restricts another provider's private documents to `_admin.document` or `_admin` readers).
- DEF-087 (owner-deferred) any kind of file can be uploaded as an eForm picture (`ImageUploadController:116,320`). DEF-105 (owner-deferred) the export of an eForm asks `_eform` r only.
- DEF-088 `FaxController#cancelStagedEFormFax` asks `_fax` r only (open; §3.9+ cleanup — preview token already protects staged cleanup).
- DEF-089 **done (Wave 2B; verified on `d48b731ea`)**: clinical value debug log dropped in `FrmFormController` (no public issue filed). DEF-090 **already repaired on `d48b731ea`**: `EmailManager.java:719` logs fixed text without echoing the caller's date.
- DEF-091 `IncomingDocUtil:1354,1375,1387,1398` show a path of the server in the message (open; §3.9). DEF-092 **already repaired on `d48b731ea`**: `form/formselect.jsp:75,77,109,111` encodes form names with `${carlos:forHtmlAttribute}` / `${carlos:forHtmlContent}`.
- Servlets `PatientListByAppt` and `RptDownloadCSVServlet` (module demographic): **retired / absent on `d48b731ea`** (no matches in `src/main/` or `src/test/resources/mvc/page-routes.tsv`).

### eForms: findings about access

- The role of a form (`_eform.<role>`): the viewer asks for it, also of the author of the stored copy. The download of an approved incomplete PDF (`ApprovedEFormPdfController.download`) lets the author through without it, because filling in a form does not ask for the role and this page follows the save. The release does the same; kept as it is. Question for the owner: shall the viewer let the author through as well?
- DEF-087 (owner): any kind of file can be uploaded as an eForm picture. DEF-105 (owner): the export of an eForm asks `_eform` r only. Both kept as in the release.

### integration: open points about rights

All of them are the same on `release/2026.08`. Nothing was changed; the owner decides.

- **DEF-254** Starting the automatic upload or download of claim files (`/mcedt/autoUpload`, `/mcedt/kaiautodl`) needs only the right to READ `_admin.billing`, although the start copies files into the outbox. Each step after it that sends,
  stores or deletes asks for the right to write. `AutomaticUploadController#start`, `AutomaticDownloadController#start`. Proposal: ask for write; this makes the right narrower.
- Ending one's own ONE ID link needs only the right to READ `_oneid.use`. `OneIdAccountController`. Left as it was.
- **DEF-276** The filter against forged requests reads the form before `LoginFilter` asks whether the account is still active. Nothing is changed or shown before the answer. Belongs to the Spring Security step (§3.10; owner-deferred).

### Prescriptions and messenger: access and audit

- Repaired on this line with the redirect after Archive and the like: `POST /messenger/ReDisplayMessages` and `POST /messenger/DeleteMessage` with `boxType=3` and `demographic_no` answered with the list of the messages of that patient. Both asked only for the role (`_msg`, `_demographic` read), not for the chart as `/messenger/DisplayMessages` does.
  They now lead to `/messenger/DisplayMessages`, whose check is the one it always had. On `d48b731ea`, DEF-177's role check is enforced in `MessageListController.java:132,141` (`requireRightToListPatient` at `:215-220` checks `_demographic` READ for `boxType=3`; `archiveOpened` also checks `requireOwnMessage`; no new per-patient lock added under the access-by-role rule). **The release has the gap as well** (`MsgReDisplayMessages2Action`, and the handler of the delete button); it needs the same repair there.
- **Pre-existing gap (§3.8 ON rights comparison, present on both `34d7cf4b22` and `f3458f6b6`, NOT a Spring regression):** `POST /messenger/LinkMessageToDemographic` (`MessageController.java:145-159` -> `MessengerDemographicManagerImpl.attachDemographicToMessage` at `:167-182`) checks `_msg` READ + message access + `_msg` WRITE for `demographicNo`, without checking `_demographic` READ. On Struts (`34d7cf4b22`), the insert into `msgDemoMap` already committed before `ViewMessage.jsp` refused with `403`; on Spring, PRG redirects to `/messenger/ViewMessage` (which then returns `403`). Flagged for follow-up hardening (preserve access by role; decide whether `_demographic` READ is required before linking).
- **Verified in Wave `W4` (`b36a0faa0`):** `messenger/msgSearchDemo.jsp` is mapped at `GET /demographic/DemographicLinkMsg` (`DemographicSearchController#choosePatientForMessage`) requiring `right:_demographic:r` (no additional `_msg:r` gate added, preserving existing access by role).

### Sign-in: commits of develop to compare

But sign-in itself has seven commits there whose titles the release does not have. Titles prove nothing. Look for each whether the release BEHAVES the same, and name a real gap as a point of the design; do not copy code of that line without asking the owner:
`14b845e2a4` failures of the sign-in service are audited (#2374), `6184428c39` PINs are hashed (#2502), `e67725acf2` no page without a token when the token cannot be made (#2505), `3221f33b08` session cookies and internal requests, `c0e2577d0c` scheme, host and port from trusted proxies, `bbcb4b55e2` and `24abe6b759` a sign-in that is revoked half way (ONE ID; AJAX answer).

## 2. What looks too tight in the release (carried over as it is)

1. SOAP `getProviders`/`getProviders2` need `_admin` read: outside programs with a doctor's account no longer get the list.
2. BC correction: an unknown invoice is a refusal (403) instead of "not found"; a missing row state is 400 without a page.
3. ManageEmails needs `_admin.email` in addition to `_email`; a log entry without a patient cannot be opened or resent and is missing from the list; one attachment of another patient refuses the whole email.
4. Ontario payments no longer open with `_tasks`, only for administrators (clinic, billing or invoices).
5. Adding an allergy reaction asks `_allergy` write; a role with `_rx` write only can no longer do it.
6. eForm: the stamp of another provider on a NEW form is refused, so an assistant cannot save a form with the doctor's stamp chosen.
7. Pap report: one unknown HPV or Pap status makes the whole patient unreadable in the report.
8. New note from an appointment: an unknown number or that of another patient is an error page instead of an empty note.
9. Search of specialists asks `_admin` and `_con`.
10. Sign-in: at most 128 names for one address in the lock list, 30 wrong SOAP passwords per minute and address (many clinics share one address); any value of `mfa.enable` other than false, off, no, 0 switches the second factor on.

The owner: "they could be too tight, fix as appropriate". None is changed yet.

## 3. Found while designing Spring Security

### Weaknesses found while designing

Release = 9b8a4759cb, line = our Spring MVC line (`m2`). Nothing here has been repaired; nothing was tried against a running server, all from reading the
sources and from the small trials. None lets a stranger into a chart by itself.

| # | Where | What | Who could use it | Release | Line | Proposal |
|---|---|---|---|---|---|---|
| 1 | `POST /login`, exempt from the token (`Owasp.CsrfGuard.properties`) | Another web site can send the sign-in form with an account of its own. The victim then works in the attacker's account (what is written lands there). Needs a valid account at this clinic without a second factor | somebody with an account | yes | in two cases: the clinic runs over plain HTTP (browsers do not send `Sec-Fetch-Site` there), or the other page is on a sibling host of the same site (`BrowserPolicyInterceptor` lets `same-site` pass). Refused when the browser says `cross-site` | Release: refuse `POST /login` when `Sec-Fetch-Site` is `cross-site` or `same-site`, as `OneIdLogin2Action` does for its address. Outside programs send no such header and are not touched. Line: refuse `same-site` for `/login`, too; one line in `BrowserPolicyInterceptor` or in the controller. Over plain HTTP nothing helps but the `Origin` header, which browsers send with each POST: compare it with the own host, if it is there. Not built into the design: it would be a new refusal, so it needs a yes |
| 2 | Token check of CSRFGuard (`TokenService`, `getParameter`) | A token is also accepted from the query string of a POST. An address with the token could end in a log, a bookmark or a `Referer`. No page of CARLOS writes such an address, so no token leaks today | somebody who reads a log, while that session lives, and also makes the victim's browser send a request | yes | yes | Design 5.3: the token in the address does not count. Comes with step 4; no repair of the release needed |
| 3 | same, `String.equals` | the comparison takes a time that depends on the common beginning. Not usable over a network with 32 random characters | nobody in practice | yes | yes | goes with step 4 (`CsrfFilter` compares in constant time) |
| 4 | `AccountAccessRevocationService.rotateSessionWithNoteLocks` with CSRFGuard | After the own change of a password the session has a new number, the tokens are kept by the old number: other windows of that user are refused at the next save (lost work, no security hole), and the old entry stays in memory until the restart | – | yes | yes | goes with step 4. If the release is to have it sooner: register the token under the new number at the same place |
| 5 | Plug-in point `sec.token.manager` (`SecurityTokenManager`) | `LoginFilter` hands any request with the parameter `token` or `request_token=true` to a class that the settings name, before every other rule. The repository has no such class, and without the setting nothing happens | only who can write the settings and the class path | yes | yes | **Owner's word:** remove the plug-in point (smaller surface) or keep it for a clinic that has its own class. Until that word the design keeps it, and it works as today in every detail (DESIGN 3.1), with a test class of its own |
| 6 | Tomcat file of a clinic that kept its own version (`suspendWrappedResponseAfterForward` missing) | The package warns and goes on. The second pass of the headers and the injected scripts run on a finished answer then; the script for the token may be missing (saves refused), headers were already set in the first pass | – | yes | yes | steps 2 and 4 make the headers independent of it. The script injection still needs it: keep the warning; consider to fail the start check of `carlos-ctl` |
| 7 | Lockouts, waiting codes and waiting credentials are in memory | A restart clears the lockouts. Two servers on one database would count apart. The count of wrong codes per account **is** in the database | somebody who can make the server restart | yes | yes | no change; the design keeps one server as the condition. To be written into the operator guide |
| 8 | `Login2Action.validateMfaAndCompleteLogin`, note in its text | A code that was used in another window between two reads **and** is the one that reaches the account's limit is not counted for the address. The account itself is blocked by the database | nobody in practice | yes | yes | step 5: `recordMfaAttempt` could answer "used before" apart from "blocked"; then the provider counts exactly. Small, in our own class |
| 9 | Dead way `PENDING_FACILITY` → redirect to `/select_facility` (two ONE ID controllers, `OneIdReturnDestination`) | The address does not exist on either line, and the completion service never asks for this state (`commitGrant(false, null)`). If it ever came, the user would stand on 404 with a session whose grant is not active | – | yes | yes | remove with step 5, or leave; no hole |

Looked at and in order: no difference between an unknown and a known name (text, order of checks, decoy hash); attempts reserved before the hash; a code counted once
in the database; no session before the sign-in; new session number at each step; revocation asked again at the end; redirect targets fixed; exempt addresses each have a
protection of their own; `/monitoring` only from the machine itself; render servlets need the machine itself **and** a grant.

Not looked at: the rights inside the plain servlets of `/servlet/…` (another agent), the crypto of ONE ID, SMART and mobile OAuth beyond their place in the chain.

## 4. Pages that do not ask for the single patient

### Pages that do not ask for the single patient (not repaired now, owner 31 December; rows marked repaired below are already closed on `d48b731ea`)

| DEF | What | Where | Proof | Weight | Release | Then |
|---|---|---|---|---|---|---|
| DEF-034 | The page "patient sets" adds a patient to a set and shows the sets of a patient without asking for the right to this patient; the window that adds from the record does the same. The page also stores with GET. | `demographic/demographicCohort.jsp:119-134,150-154`; `demographic/addDemoToPatientSet.jsp:47-66`; `ViewDemographicCohortController:35`, `ViewAddDemoToPatientSetController:35` | line: only the general right is declared, and the DAO asks nothing | high | yes | **owner-deferred (per-patient lock) / §3.9 (GET->POST)**: ask for the patient before the first read, POST for the save (test exists for the POST part) |
| DEF-068 | The search for sent e-mails shows subject, name and address for every patient, closed records included. | `ManageEmailsController:194-223`, `EmailManager:382-395,689-704` | test: a patient with a closed record in the result | high | yes | **already repaired on `d48b731ea`**: `EmailManager.java:418-421` filters results via `PatientRecordAccess.unlockedPatients` |
| DEF-070 | The search page of the PathNet reports (BC) shows the names of patients whose record is closed. | `ViewLabBcSearchReportsController:33`, `lab/CA/BC/searchreports.jsp:170-190` | test; the list for linking (`index.jsp:147-155`) leaves them out | high | yes | **owner-deferred (per-patient lock)**: the same check for each row |
| DEF-071 | The three lists of the eForms of a patient ignore the lock of the chart; one of them takes the number of a form and asks nothing about the patient. | `ViewEFormPageController`; `eform/efmpatientformlist.jsp:75`, `…listdeleted.jsp:64`, `…listsingle.jsp:172` | test; opening, deleting and restoring a form ask | high | yes | **owner-deferred (per-patient lock)**: `PatientRecordAccess.require` in the controller for the three addresses |
| DEF-073 | The document browser lists the documents of any patient without asking for this patient. | `ViewDocumentBrowserReadController:88` (only `_edoc`); its sister `ViewDocumentReport` asks | code read; open box in #6873 | high | yes | **already repaired on `d48b731ea`**: `DocumentBrowserController.java:102` enforces `isAllowedAccessToPatientRecord` for `function=demographic` |
| DEF-208 | The history of addresses and phone numbers of a patient is shown without asking whether the user may open this patient; closed records too. | `DemographicLookupController#history` (`/demographic/PhoneAndAddressHistory`, before `/demographicSupport`): general `_demographic` r only | read; no check in `AddressPhoneHistoryLoader` either | high | yes | **already repaired on `d48b731ea`**: `DemographicLookupController.java:116` calls `PatientRecordAccess.require(..., "_demographic", READ)` |

- servlets-1, servlets-2 (`defects.md`): appointment list, configured report
- parts about the patient of DEF-066, 067, 069, 072, 177, 178
- DEF-001 (from set std): `appointment/addappointment.jsp:1088-1118,1240-1256,1553-1660` (form for a new appointment) and `AppointmentAddRecordController:100-117` (booking) ask for the role's right only; as in the release.
- Seen by set std, as in the release: `appointment/editappointment.jsp:171-176,199-201,244-260,987-993,1608` prefers `demographic_no` of the request to the patient of the appointment, which alone is asked for; `appointmentaddrecordprint.jsp:90-122`; `appointmentviewrecordcard.jsp:89-104,229-236` and `appointmentgrouprecords.jsp:510` for an `appointment_no`.
- DEF-002 (madm; repair taken back with the commit "revert: leave the appointment pages to the right of the role"): card, booking with a printed card, group page with its list of the same time, and the form shown again after a text that is too long ask only for `_appointment` of the role, as on the release: `AppointmentCardController#showCard/#addAndPrint`, `AppointmentGroupController#show` with `AppointmentGroupSlotLoader#load`, `ViewEditAppointmentWriteController#show` (patient of the request), `AppointmentUpdateRecordController#handle` (before the text check). A tried repair with tests is in b47199ee2d. What the release does check there stays: the edit form and the page that books and prints load the patient through `DemographicManager` (`_demographic` r for this patient: `editappointment.jsp:176,251,1025,1082`, `appointmentaddrecordprint.jsp:92,120`, `AppointmentAddRecordController:110`); never replace these calls by a DAO.
- Seen by set bc-commn, as on the release (no check added): the shared gate of the chart pages asks for the patient only under the names `demographic_no`, `demographicNo`, `demographicId`, `demographicID`, `demoNo` (now `NamedPatientAccess`). Pages that take the patient under another name do not ask: `encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp:203` and `UpdateFlowsheet.jsp:86` (`demographic`), `encounter/oscarConsultationRequest/DisplayDemographicConsultationRequests.jsp:83`, `ConsultationFormRequest.jsp:125` and `ConfirmConsultationRequest.jsp:59` (`de`), `encounter/calculators.jsp:64` (`demo`).
- DEF-208 (set bc-commn; repair taken back with the commit "revert: leave the history of addresses to the right of the role"): `DemographicLookupController#history` asks only for `_demographic` r of the role, as on the release. Update: the release asks for the patient itself since #7913; taken over in mbc1 f6685b8071, nothing left to decide.
- Seen by set chart, as on the release (no check added): the boxes of the chart (`casemgmt/web/CppBoxController`, `/CaseManagementViewListNotes` and `…ListNotesBatch`; `ChartRequestProvider`) take the provider for the program-domain check and for the filter of the notes from the parameter `providerNo` of the request, not from the session.
- Seen by set on-billing, as on the release (no check added): the pages of Ontario billing ask for the right of the role (`_billing`) and not for the patient of a bill: `billings/ca/on/web/BillingHistoryController` (the list for a referral doctor by `demographic_no`; the history itself asks since release 9b8a4759cb), `BillingEntryController` (form and review of a bill), `BillingCorrectionController` and `ThirdPartyInvoiceController` (a bill by its number). The payments report leaves out locked patients since the same release.
- threads-D minor 1: both chart-note saves read the issues of the patient without a lock; two editors at once (needs a locking read in both saves and a test with two transactions). Goes with the common commit of all chart-note saves.
- Seen by set documents, as on the release (no check added): the fast mode of the incoming documents (`IncomingDocumentsController#show`, parameter `lastdemographic_no`) shows name, birth date and provider of the last three filed patients to a user with `_edoc` r, without asking for the patient's record.

## 5. Briefs for the access repairs of the release

### Separate small pull request: 12 access fixes for release/2026.08
Owner, 31 December, on the question of a separate pull request against `release/2026.08` with only these 12 fixes: "you can do that for those 12 fixes". Only these, nothing else on the way.

**Scope changed by the owner at 06:00 (read "Access stays by role" below, it wins over everything above and below it).** Left out completely, because they are checks for a patient only: patient sets; search for sent e-mails; PathNet search page; the three eForm lists; document browser; history of addresses and phone numbers. What remains, each only in its part about the role or about mixing up patients:
1. older inbox: the right to laboratory reports (`_lab` r) as everything beside it asks, no filter by patient;
2. requisition window: a report is linked only with a requisition of the same patient; no check of the patient against the user;
3. sent e-mail opened again: the stored password of the attachments and the text for users who may only read e-mail;
4. eForm: PDF download, attaching and preview ask for the role of the form, as opening does;
5. bar above the prescriptions: `_rx` r;
6. message list: only if the normal way asks for a right of the ROLE that the two others skip; if it is only the lock of the chart, leave it out.
A table by role (doctor, MOA roles, nurse, locum, admin; ON and BC) for each of the six, before any commit.

Base: `origin/release/2026.08` at 4fd5efbe2b8 (Struts: `…2Action`, `struts-*.xml`). Worktree `worktree rel`, detached (exists). You do not push and you open no pull request; I do that after an independent review.

The class names below are those of the Spring version. Find the same place in the release (`worktree struts` is that commit, built; `docs/spring-mvc-migration.md` in `worktree int` has old and new names). First prove for each that the release has the fault: a test that fails. If it does not, say so and leave it out.

-  The page "patient sets" adds a patient to a set and shows the sets of a patient without asking for the right to this patient; the window that adds from the record does the same. The page also stores with GET. | `demographic/demographicCohort.jsp:119-134,150-154`; `demographic/addDemoToPatientSet.jsp:47-66`; `ViewDemographicCohortController:35`, `ViewAddDemoToPatientSetController:35` | line: only the general right is declared, and the DAO asks nothing | high | yes | **repair**: ask for the patient before the first read, POST for the save (test exists for the POST part) |
-  The older inbox lists laboratory reports of all patients: neither the right to laboratory reports nor the right to the patient is asked. | `DmsInboxManageController#prepareForContentPage:577-605` | code read; everything beside it asks. `main` and `develop` have the repair (c413227920) and its test; a merge of 22 December lost it on the release line | high | yes | **repair**: `LabPatientAccess.visibleResults(…)` as at `:275`, test like the one on `main`. Tell the owner: a promotion of the release would take it from `main` too |
-  The window "link a requisition" links any report with any requisition, and without a patient it lists the requisitions of all patients. | `ViewLinkReqController:40` (`_lab` w, nothing about the patient), `lab/LinkReq.jsp:102-222` | code read; #7103 names the list only | high | yes | **repair**: `LabPatientAccess.requireLab` for the report, a requisition of the same patient, only patients the user may open; POST for the save |
-  The search for sent e-mails shows subject, name and address for every patient, closed records included. | `ManageEmailsController:194-223`, `EmailManager:382-395,689-704` | test: a patient with a closed record in the result | high | yes | **repair**: leave out the rows of patients the user may not open (`_demographic` and the lock of the chart) |
-  Opening a sent e-mail again shows its text and the stored password of its attachments to users who may only read e-mail; the lock of the chart is not asked. | `ManageEmailsController#resendEmail:314-400`, `EmailComposeManager:134-141` | test; sending itself asks `_email` w. #7103 names the password | high | yes | **repair**: `_email` w and `PatientRecordAccess.require` for the patient of the e-mail |
-  The search page of the PathNet reports (BC) shows the names of patients whose record is closed. | `ViewLabBcSearchReportsController:33`, `lab/CA/BC/searchreports.jsp:170-190` | test; the list for linking (`index.jsp:147-155`) leaves them out | high | yes | **repair**: the same check for each row |
-  The three lists of the eForms of a patient ignore the lock of the chart; one of them takes the number of a form and asks nothing about the patient. | `ViewEFormPageController`; `eform/efmpatientformlist.jsp:75`, `…listdeleted.jsp:64`, `…listsingle.jsp:172` | test; opening, deleting and restoring a form ask | high | yes | **repair**: `PatientRecordAccess.require` in the controller for the three addresses |
-  An eForm can be downloaded as PDF by users who may not open it: the locks and the role of the form are not asked. Attaching documents to it asks for neither, the preview not for the role. | `DownloadEFormPdfController:98-127`, `EFormAttachDocsController:84-168`, `DocumentPreviewController:310-324` | test; the whole check exists in `EFormInstanceService:945-973` | high | yes | **repair**: ask in one place: `EformDataManagerImpl.createEformPdfWithCompleteness` and `attachToEForm` |
-  The document browser lists the documents of any patient without asking for this patient. | `ViewDocumentBrowserReadController:88` (only `_edoc`); its sister `ViewDocumentReport` asks | code read; open box in #6873 | high | yes | **repair**: the check of the sister |
-  Two ways into the list of messages show the messages of a patient without asking for the chart; the normal way asks. | `MsgHandleMessagesController#execute`, `MsgReDisplayMessagesController` (both answer with `messenger/DisplayMessages.jsp`) | rx-2-s1; `MessengerRedUnitTest` on `mrx` | high | yes | **repair**: in work (`mrx`): one private method that prepares the list asks first |
-  The bar above the prescriptions shows the name of a patient without the right to prescriptions and without asking for the patient. | `prescript/gate/ViewTopLinksController:30` (only `_newCasemgmt.doctorName`), two addresses | read (rx 1). No page of CARLOS opens it, #5340 keeps it | high | yes | **repair**: `_rx` r and the patient |
-  The history of addresses and phone numbers of a patient is shown without asking whether the user may open this patient; closed records too. | `DemographicLookupController#history` (`/demographic/PhoneAndAddressHistory`, before `/demographicSupport`): general `_demographic` r only | read; no check in `AddressPhoneHistoryLoader` either | high | yes | **repair**: `PatientRecordAccess.require` for the patient; test with a closed record |

Rules
- Use the checks that exist (`PatientRecordAccess`, `LabPatientAccess`, `SecurityInfoManager.hasPrivilege` with the number of the patient, the check of the sister page). No new framework, no new right, no right becomes broader. The refusal looks like the one of the neighbours (`missing required sec object (_x)`).
- The check stands before the first read, and rows of a list that the user may not see are left out without a trace of them (no count, no name).
- Commit c413227920 on `main` has the repair of the older inbox; use it as it is, if it fits.
- Read the issues #7103 and #6873 (`gh api repos/carlos-emr/carlos/issues/<n>`); some points are named there.
- A page that people use every day must stay usable for those who may use it: name for each repair who gets a refusal now that did not before, by the shipped roles. If a shipped role would lose something that it needs for its work, do not decide it: report it.
- One commit for each repair or group of the same kind, `fix(area): …`, signed off, trailers as in `guide.md`. The text says what is asked now, not how it could be used before. No PHI, FAKE data. `database/`, `.github/`, `CLAUDE.md`, `GEMINI.md`, `.claude/` untouched.
- Small changes. This pull request comes back into #7678 through a merge, where the same places are Spring controllers: write a table (repair, file in the release, class in the Spring version, state there) for that.

##### Access stays by role, as it is (owner, 31 December, binding)
The owner: "we need to be careful; clinics have a circle of care, etc, receptionists have to see everyone etc," - "we do not need to get granular by patient, yet, though it would be good to be able to - but definitely existing approach of access and what can be done or seen with any patient etc" - "doctors and moas nurses and emr admins different rights".
1. The approach is the one of release/2026.08: the ROLE decides what a person may do or see, and that holds for any patient. Doctors, MOAs (shipped: receptionist, secretary, Medical Secretary, Clinical Assistant), nurses and EMR admins have different rights; those differences stay as they are.
2. NO NEW check for a single patient, in no page, list, download or service: no added `PatientRecordAccess`, `LabPatientAccess`, `isAllowedAccessToPatientRecord`, `getReadableDemographicIds`, `hasPrivilege(..., N)`. Findings of the kind "does not ask for this patient" or "ignores the lock of the chart" are not repaired now; they go to the list `later-patient-locks.md` (one line, file:line), for a later decision of the owner.
3. Checks for a patient that release/2026.08 already makes on a page stay exactly as they are there; the possibility is kept, also in the shared services. None is removed, none becomes wider or narrower.
4. New ones that this work has added since the release (in a worktree, committed or not): do not add more, list them in your report with the commit. The audit `reports/roles.md` decides what comes out.
5. A right for a ROLE that is missing is still repaired (page without any right, a download that skips the role its form asks for, a read-only user who stores something), but only with a table by role on an ordinary patient, before and after, from the shipped rows of both provinces. If a role loses something it can do today and may need, do not decide: owner's list.
6. Mixing up two patients (a report linked with the requisition of another patient, a save that lands on another record) is a data fault, not access. It is repaired.

Tests: each seen failing first, by a request through the action where that is possible, with a user who may and one who may not; the neighbours of each class; Checkstyle; the local gates of `prepush.py` that fit the release. `qt.py` compares with a finished build in `base/current` (Spring version); for the release use a copy of it that takes `worktree struts/target` instead. Places through `bin/slot.py`; `rel` goes before the modules. Look at `env.sh` first. Disk is short (8 GB for all): no full Maven build of your own without asking me.
Browser: name the exact Playwright checks of the pages; the browser agent runs them.
Report `reports/release-access.md`: for each repair file:line, the failing and the passing test, who is refused now; what you did not run. Hand back in at most 20 lines. You dispatch no sub-agents.

### Access on release/2026.08 after the merges of 31 December: not too tight, holes stay closed

The owner merged #7899, #7901, #7903, #7911, #7912, #7913 between 07:00 and 07:04 UTC; the release is at 930d3efe56 (worktree to read: `rel-new`; before: `worktree struts` 4fd5efbe2b8; difference: `lists of the join: release.diff`, `lists of the join: files.txt`). Asked about these access rules, the owner said at 07:20: **"they could be too tight, fix as appropriate"**. The older words stay: "receptionists have to see everyone", "doctors and moas nurses and emr admins different rights", "make it secure but don't break what was working", no big changes.

**Rule.** A rule of these merges that closes a real hole stays. Where it also takes away something that a shipped role did on the normal way (a link or button that this role is shown, a page it opened, a client program that is documented), it is loosened to the narrowest form that gives the normal way back and leaves the hole closed. Checks for a lock of a single patient (`isAllowedAccessToPatientRecord`, a right asked with the patient number) are the owner's decision now: they stay and are carried over, unless they refuse somebody for an ordinary patient without a lock. We add none of our own.

**Proven already.** The link "View" of an e-mail note in the chart (`casemgmt/ChartNotesAjax.jsp:611`) opens `/admin/ManageEmails?method=resendEmail&logId=…` with GET. #7913 answers 405 to GET there and asks `_admin.email` w and `_email` w. Shipped: doctor has `_email` x and no `_admin.email`; admin has both and gets the 405. So nobody can open a sent e-mail from the chart any more. The old rule asked `_email` r.

**Suspected, to be decided by reading** (shipped rows in `rights-model.tsv`):
1. Patient sets, eligibility (`DemographicSetEligibility2Action`): now also `_demographic` w through `ReportCohortAccessResolver`; `admin` has `_report` x and no `_demographic`.
2. Payments received (`BillingOnPayment2Action`): `_tasks` r became `_admin`/`_admin.billing`/`_admin.invoices` r. 19 shipped roles have `_tasks`, only admin the others. Who is shown the link, and what did the page show to a secretary or nurse? The hole (everybody sees all payments) stays closed; does a doctor need the own payments here?
3. SOAP `getProviders2` asks `_admin` r: which published or known client uses it with which account (a doctor's account, the kiosk, Integrator)? See `docs/` for the published contracts. A contract is not broken silently.
4. PDF of an eForm kept for a role: no exception for the copy the user saved (our own rule has one).
5. Strict signature stamps: only the signer or a copy of an established signature. A form that an MOA prepares for the doctor; an old form that a doctor only prints.
6. Correction of a BC bill: 400 without the posted state; which page or bookmark sends none?
7. New note with an appointment (`CaseManagementManagerImpl`, `NotesService`): walk-in, appointment of another provider, group visit, merged patient.
8. "Add a reaction" (`_allergy` w; the search before and the save after asked it already), `providerPrivilege.jsp`, forwarding rules, sites, prevention, contacts, HRM: anything else in the difference that asks or refuses more than before.
9. Open pull requests of the owner, for information: #7908 (second factor, REST audits, SMART), #7910 (billing). Read their access lines only.
