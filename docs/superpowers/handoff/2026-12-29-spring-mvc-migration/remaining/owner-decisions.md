<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Decisions that belong to the owner

None of them stops the work. Each has a proposal; until there is an answer, the code stays as it is. The numbers DEF-… come from the list of defects of this work. Questions about access are in [access-findings.md](access-findings.md), section 1, each with a proposal as well.

## Asked in the pull request

1. The tickler migration: every change of a tickler overwrites its creation date (`ON UPDATE` in the column, DEF-203). The repair needs a file in `database/`.
2. May `debian/carlos-ctl.pin` point at a version with carlos-ctl#64? Then `Login2Action`, the last old name, can go.
3. About 470 public eForms open OSCAR 19 pages that CARLOS never answered (DEF-106, DEF-139). Proposal: answer the ones whose parameters fit through `LegacyPageRedirectFilter`, GET only; an issue of its own.
4. The 18 old preference pages without a link and four addresses with them go.
5. The older MCEDT interface (DEF-255) is **retired** on this branch (Administration now links unconditionally to `/mcedt/kaimcedt`). Remaining question: MCEDT pages for Ontario only?
6. About 40 repaired translations need a native speaker; 85 Portuguese keys carry the text of a neighbour. HTML entities stand in the texts for pl, es, fr and pt_BR.
7. Spring 7.0.12 and Tomcat 11.0.30 are out. A repair of the older inbox on `main` (c413227920) is missing from `release/2026.08`; DEF-066 is lost there on a promotion as well.
8. `CLAUDE.md` still describes the filter that goes (proposed text: `notes/filter-out.md`), and names `method=testConnection` (now `POST /admin/TestFaxConnection`) and `method=renewNoteLock` (now `/CaseManagementEntryRenewNoteLock`).
9. How long shall `csrf.log` and `waf.log` be kept? Nothing deletes them today.
10. Patches for `.github/` (`owner-*.patch` and `rx-owner-spotbugs-exclude.patch` in `patches.tar.xz`): the CodeQL model of our page annotations, and SpotBugs exclusions that name classes or methods which are gone. The patches cover a part of them. A look at `.github/spotbugs/spotbugs-exclude.xml` found these 50 entries without a class or method on this branch (line numbers in brackets; a few are generated names or belong to a parent class, and a few were stale on the release already). Best done once, when the last classes are converted: `PrintHRMReportController` (170), `ManageTeleplanController#updateteleplanICDCodesList` (236), `ManageTeleplanController#updateExplanatoryCodesList` (241), `ManageTeleplanController#sendFile` (253), `GenericDownload` (266), `ImageUploadController` (308), `providerupdate_jsp` (320), `demographicappthistory_jsp` (325), `DocumentUploadServlet` (342), `BillingDocumentErrorReportUploadController#execute` (348), `BillingDocumentErrorReportUploadController#requiresPost` (353), `Util#cleanFile` (358), `Util#downloadFile` (363), `ManageDocumentController#createIncomingCacheVersion` (388), `ManageDocumentController#displayIncomingDocs` (393), `ManageDocumentController#viewIncomingDocPageAsImage` (398), `ManageDocumentController#viewIncomingDocPageAsPdf` (403), `DelImageController` (407), `FaxController#getPreview` (428), `LoginResourceAction` (432), `NioFileManagerImpl#copyFileToOscarDocuments` (438), `PrintLabDaySheetController#execute` (443), `Util#setPreventionTypes` (461), `FlowsheetController#removeTarget` (466), `FlowsheetController#removeWarning` (471), `LabVersionComparator#lambda$0` (481), `RxUtil#getDurationUnitFromQuantityText` (529), `RxRePrescribeController#repcbAllLongTerm` (577), `RxRePrescribeController#represcribe2` (582), `RxRePrescribeController#represcribeMultiple` (587), `RxRePrescribeController#saveReRxDrugIdToStash` (592), `JDBCUtil#lambda$0` (658), `FileUploadCheck#addFile` (666), `FileUploadCheck#hasFileBeenUploadedByFileLocation` (671), `CaseManagementViewController#listNotes` (700, 1011), `EctDisplayController#execute` (705, 1021), `EFormViewForPdfGenerationServlet` (737), `ContentRenderingServlet` (749), `ImageRenderingServlet` (754), `CarlosDataSource#nativeSQL` (812), `CarlosDataSource#setCatalog` (827), `DemographicExportController` (897, 902, 907), `PATHL7Handler#parse` (923), `ExcellerisOntarioHandler#parse` (938), `RxDrugInfoController` (996), `DocumentTeleplanReportUploadServlet` (1005), `AuthenticationInWSS4JInterceptor` (1154), `AuthenticationOutWSS4JInterceptor#<init>` (1163), `EdtClientBuilder#newWSSOutInterceptorConfiguration` (1171), `ConfigureFaxController#isPasswordUnchanged` (1181).

## Behaviour

| Number | Question | Proposal |
|---|---|---|
| DEF-029 | May the immunization grid get an upper limit? Scope row 5 forbids new limits | 100 rows and 100 columns |
| DEF-032 | Three settings have no effect or no page | Remove `quickChartSize` and the default queue from the pages, keep the REST names |
| DEF-033 | Seven pages that nothing links to | Keep them here with their rights, decide under #7034 |
| DEF-064 | "Last used" of a quick list is written by every opening and read by nothing | Stop writing it, keep the table |
| DEF-107 | Opening a form creates missing measurement types | Leave it, it is set-up data |
| DEF-138 | The sorting arrows of the flowsheet editor do nothing | Remove them |
| DEF-141 | A chronic disease report counts readings where its title says patients | Count patients, each once with the last reading |
| DEF-143 | Is the classic chart still offered? | Ask first; it needs work in a page that few use |
| DEF-173 | What does a remittance without bills show? (#7019) | Zero |
| DEF-206 | The retired prescription editor (3,700 lines) is still there | **Done** (`2ad51a862a` merge): retired on `claude/fervent-wozniak-c3t9dk` |
| DEF-234 | The older bill correction of British Columbia (#4695) | **Done** (`2ad51a862a` merge): retired on `claude/fervent-wozniak-c3t9dk` |
| DEF-238 | "Save & Submit" of an immunization to the provincial registry always ends as not submitted | Connect it to the new ONE ID sign-in, as an issue with a trial; hide the button until then |
| DEF-275 | A form of up to 50 MiB is held in memory | Larger than 1 MiB into a file, deleted at the end of the request |
| DEF-299 | A preference that is stored twice shows one row and saves the other | See the note of the administration |

## Also open

- `isNewONbilling=false` is **retired** on `claude/fervent-wozniak-c3t9dk` (`478d334fd` merge); `OntarioBillingModeStartupValidator` fails fast if an Ontario deployment sets it explicitly. BC `Billing`/`BillingDao` stay intact. Follow-up question: retire orphaned `POST /billing/CA/ON/ViewGenRASummary` and `ViewGenRASummaryDetail` (linked only to each other)?
- Eight points of the release's own access checks that may be too tight, and what is left as it is: [access-findings.md](access-findings.md), section 2.
- The names of waiting lists have no unique key, and `demographicPharmacy.demographic_no` has no index. Both need `database/`.
- REST `removePharmacy` leaves the links of patients to the pharmacy.
- Clinics in British Columbia with private billing should compare amounts that were stored with the wrong fee (#7952) with their invoices. Release notes should say so, and mention #7908.
- `EformLogErrorController` carries the name of another company from its origin; `oneIdOrganisationSwitchAnnounce.js` names two licences. Both need a word from the owner.
- The Maven checksum record has to run completely once before a release (1,229 of 1,428 files were compared).
- This branch also changes `CLAUDE.md`, `GEMINI.md` and `.claude/commands/cleanroom-spec/cleanroom-spec.md`, from before the order to leave them alone.
- The removal of `/servlet/OscarDownload` and of the scatter chart rests on the public eForms, `carlos-forms` and CARLOS itself. A clinic with other pages of its own could still call them.
- The copies of a prescription without a proven signer print without a stamp (#7926).
- A rule for documents whose name on the disk is taken by another one.

## Decisions recorded on 2 January 2027

- **Legacy JSP form retirement (overrides earlier parity hold):** On `claude/fervent-wozniak-c3t9dk`, do **not** merge `origin/claude/fervent-wozniak-c3t9dk-w7-forms` (`a129da17db`). Retire the **99 covered legacy hardcoded form JSPs** (plus orphaned assets and retired controllers/services/`Frm*Record` classes) onto `form/engine` + `carlos-forms` / `carlos-forms-rourke` packages (`carlos-ctl forms install`). Uninstalled retired addresses and save/workflow/print POSTs are answered cleanly via `RemovedForms` (HTTP 503 explanation, audited, no PHI or raw input reflected). Keep **14 files** under `WEB-INF/jsp/form/`: the **3 uncovered clinical forms** (`formDischargeSummary.jsp` + `formDischargeSummaryPrint.jsp`, `formcounsellorassessment.jsp`, `formreceptionassessment.jsp`), `formSaved.jsp`, `formselect.jsp`, `formXmlUpload.jsp`, `formXmlUploadSuccess.jsp`, and `form/engine/**`. Keep `form/bcArStyle.css` because `admin/securityupdatesecurity.jsp` still loads it.
- **Pending `.github/workflows/maven-project.yml` patch from the owner (legacy-writer MariaDB tests):** Drop the 3 pinned legacy-writer MariaDB integration tests and their matching `scripts/ci/verify-mariadb-dao-reports.py` entries:
  - `BCAR2020FormSaveTransactionIntegrationTest` [15] (`.github/workflows/maven-project.yml` lines 542 and 569; `scripts/ci/verify-mariadb-dao-reports.py` lines 531, 630)
  - `Growth0To36FormPersistenceIntegrationTest` [20] (`.github/workflows/maven-project.yml` lines 542, 555, and 569; `scripts/ci/verify-mariadb-dao-reports.py` lines 466, 553, 602, 644)
  - `RehabStudyFormDaoIntegrationTest` [69] (`.github/workflows/maven-project.yml` lines 555 and 569; `scripts/ci/verify-mariadb-dao-reports.py` lines 476, 554, 603, 645)
  Once that owner patch lands, the **7 kept pure-JPA storage service/type classes** (`BCAR2020FormSaveService`, `Growth0To36FormService`, `Growth0To36FormValues`, `RehabStudyFormService`, `RehabStudyForms`, `RehabStudyFormType`, `RehabStudyFormValues`) can be deleted as well. `FormBPMHDaoPersistenceIntegrationTest` [2] (`.github/workflows/maven-project.yml` lines 555 and 569; `scripts/ci/verify-mariadb-dao-reports.py` lines 62, 499, 556, 574, 614) stays because it tests the kept `FormBPMH` entity and DAO (`FormBPMH`, `FormBPMHDao`, `FormBPMHDaoImpl`).
- **Other `.github/` form-retirement scan (read-only; `.github/` untouched):** `.github/spotbugs/spotbugs-exclude.xml` (lines 127, 133, 138, 647) references `io.github.carlos_emr.carlos.form.FrmRecordHelp`, which is still kept (not stale yet). No other `.github/` references to the retired form classes, JSPs, or orphaned JS assets were found.
- **Explicit QA holds kept unchanged:** Classic Chart (`CaseManagementView.jsp`), Legacy Rx (`rx/*`), Legacy Schedule (`provider/*` / `schedule/*`), BC `billing` table (`Billing`/`BillingDao`), InboxHub plus the 13 shared `oscarMDS/` pages and shared `mds/` infrastructure, and `mcedt/mailbox/` remain kept.
- **Pending `.github/workflows/script-regressions.yml` patch from the owner (classic inbox browser check):** `scripts/inbox-classic-list-browser-checks.js` was repurposed in place so `.github/` stayed untouched and `test_ci_browser_fixtures.py` remains at `30`. If the owner prefers to remove the old fixture slot entirely, apply these 3 changes in lockstep:
  1. `.github/workflows/script-regressions.yml` lines 186–187: remove `run: node --test scripts/inbox-classic-list-browser-checks.js`.
  2. `docs/testing/release-2026.08-ci-browser-fixtures.json`: remove the `"id": "inbox-classic-list-browser-checks"` entry (and update `workflowSha256`).
  3. `scripts/ci/test_ci_browser_fixtures.py` line 182: decrement `30` to `29`.

