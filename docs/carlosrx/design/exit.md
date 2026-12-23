# How CARLOS Rx becomes the default, and how legacy Rx goes away
Working paper of the paused CARLOS Rx work, 23 December 2026, checked against `release/2026.08` at `32c5f4f151`. Where it differs from [decisions.md](../decisions.md), that page wins.

**Assumed** = my judgement. Every patient here is FAKE.

Short paths: `J/` = `src/main/java/io/github/carlos_emr/carlos/`, `W/` = `src/main/webapp/WEB-INF/jsp/`.
The lists and small scripts behind the numbers are kept with the private evidence.
Other areas: [web.md](web.md), [tests.md](tests.md), [data.md](data.md), [engine.md](engine.md), [paper.md](paper.md).

| Word | Meaning here |
| --- | --- |
| Reader | Code outside Rx that shows or sends medications |
| Shipped value | What a release does when a clinic has stored nothing |
| Dry run | Delete legacy in a private copy and see what breaks |
| DHDR, CDS | Ontario's drug history viewer; Ontario's file format for moving a chart |

## 1. In short

1. 69 files outside legacy Rx use its classes: 61 Java files and 8 pages. I deleted legacy in a private copy. Exactly these 69
   broke, and nothing else.
2. Only 20 of the 69 need real work. The others leave in small steps that change nothing on the screen.
3. Legacy is about 61,700 lines of product code and 73,400 lines of tests. About 2,750 lines move to a shared place.
4. One clinic setting with four values and one personal choice decide which page opens. A stage is one changed word. Going back
   is the same word. No data is converted, ever.
5. While legacy is offered, an old address always opens the old page. Only the 15 links in the rest of CARLOS ask which page to
   open ([web.md](web.md) 6).
6. Two lists in the build show from the first day what still blocks the deletion. They may only get shorter.
7. Legacy is deleted only after one whole release line in which it was hidden, and only when the dry run shows no error.
8. Urgent repairs go first, on the legacy page. They wait for nothing in this plan.

## 2. Who depends on legacy Rx

### 2.1 How I checked

| Check | Result (measured) |
| --- | --- |
| The given list, 62 Java files and 8 pages | Two are legacy themselves (`J/prescription/util/DrugrefUtil.java`, `J/rx/StaticScriptBean.java`). One was missing (`J/demographic/cds/contract/CdsNativeExtensionContract.java:413`). True number: 61 and 8 |
| Compiled classes (`jdeps`) against a plain text search | The same 61 files. So a simple text test is enough for the build |
| Dry run, Java | With legacy 0 errors. Without legacy 407 errors, in exactly those 61 files. About 6 seconds |
| Dry run, 957 pages outside `W/rx` | With legacy 0 errors. Without legacy 49 errors, in exactly those 8 pages. About 33 seconds |
| Other branches | PR #7327: the same 69. `develop`: 71, because it has other files. The list must be made again after each forward merge |

### 2.2 By need, and what replaces it

One file can appear in several rows. The number after a name is a line that uses legacy. The full list is
kept with the private evidence.

| Need | Files outside legacy | Replacement | Files to change |
| --- | --- | --- | --- |
| **Medication list, one drug, one script** (34 files) | Charts: `EctDisplayRx2Action` 75, `MedicationBlockLoader` 62 (ChartSpace), `ChartNotesAjax.jsp` 525. Chart print: `OscarChartPrinter` 746, `CaseManagementPrintPdf` 493. Forms, flowsheet, graphs: `FrmSetupForm2Action` 310, `TemplateFlowSheetPage.jspf` 618, `TemplateFlowSheetPrint.jsp` 885, `formbchppg1.jsp` 83, `formbchppg2.jsp` 84, `labValuesGraph.jsp` 253, `MeasurementGraphAction22Action` 213. Decision support, consultation, exports: `DSDemographicAccess` 328, `RxInformation` 44, `Cds4MedicationExportSupport` 78, `DemographicExportAction42Action` 1794. REST: `PrescriptionManagerImpl` 144, `RxManagerImpl` 305, `RxLookupService` 187, `RxWebService` 685 | `CurrentMedicationLoader` and the one rule `MedicationStatus` ([engine.md](engine.md) 8), in the shared package | 20 |
| | Chart note: `CaseManagementNote` 740, `NoteDisplay` 129, `NoteDisplayLocal` 187, `NoteDisplayNonNote` 221 | The method moves to its only user, `ChartNotesAjax.jsp` | 4 |
| | Dead code: `DrugDao` 164, `DrugDaoImpl` 787, `DrugMergedDemographicDaoImpl` 240, `PrescriptionManager` 99, `PdfRecordPrinter` 540, `DemographicExportHelper` 103, `EctIncomingEncounter2Action` 540-558 | Nothing. No caller, or only tests | 7 |
| | `Drug` 388 (a constructor only tests use), `PrescriptionSignatureStampService` 111, `FrmCustomedPDFServlet` 1174 | Removed; split ([data.md](data.md) 3); goes with legacy | 3 |
| **Directions, strength, dispensing text** (24) | `Drug` 249, `FavoriteDaoImpl` 198, `OmpO09Builder` 169, `CdsNativeExtensionContract` 413, `CdsExportMedicationMapper` 196, `CdsExportNativeMedicationMapper` 213, `CdsExportPreparedMedicationMapper` 82, `CdsClinicalNormalizationService` 117, `CdsImportedDispenseUnitResolver` 54, `CdsMedicationRenewalHistory` 82, `CdsMedicationResidualReader` 76, `BpmhDrug` 267, `BpmhForm2Handler` 569, `DrugConverterImpl` 101, `FavoriteConverterImpl` 76, `IllegalArgumentExceptionMapper` 44, `MedicationDetails` 180, and seven named above | `DrugStrength` and `PrescriptionDispensingFooter` move as they are. 35 functions (474 lines) are cut out of `RxUtil`; it keeps their names and calls them. Reading directions: the sig parser of PR #7327 | 23 |
| **Patient permission check** (9) | `J/integration/dhdr/web/`: `CheckDhdrConsentSession` 104, `PrintDhdrHistory` 109, `RecordDhdrConsentDecision` 104, `RecordDhdrViewletAttempt` 104, `RecordDhdrViewletOutcome` 111, `SearchDhdr` 102, `SubmitDhdrConsentContext` 109, `ViewDhdrHistory` 91, `ViewDhdrRxLinks` 80 (all end in `2Action`) | Exists: `J/utility/PatientRecordAccess.java:78` with `J/encounter/pageUtil/EncounterPatientContext.java:35`. They refuse a missing patient with other exceptions, so a test must pin today's answers | 9 |
| **Allergies, patient heading** (7) | `EctDisplayAllergy2Action` 79, `RxInformation` 60, `DemographicExportAction42Action` 1549, `FrmSetupForm2Action` 300, `PrescriptionManagerImpl` 228, `TemplateFlowSheetPage.jspf` 673; dead: `EctIncomingEncounter2Action` 549 | The shared `AllergyDao` and `Demographic` | 6 |
| **Letterhead, clinic address, pharmacy** (6) | `BillingOnReviewViewModelAssembler` 574, `ConsultationLetterDataAssembler` 240, `ConsultationFormRequest.jsp` 200, `formlabreq10.jsp` 87, `PrescriptionManagerImpl` 229, `FrmCustomedPDFServlet` 526 | One letterhead loader in the existing package `clinic`. The new paper needs the same facts ([paper.md](paper.md) 3) | 5 |
| **Rx session object** (4) | `CaseManagementView2Action` 511, `MsgAttachPDF2Action` 528, `PrescriptionSignatureStampService` 181, `FrmCustomedPDFServlet` 1352; and the listener in `web.xml:511` | Nothing. The new page needs none of it | 3 |
| **DrugRef client** (3) | `CdsExportDrugReferenceLookupService` 41, `DrugLookUpManager` 52, `ViewUpdateDrugref2Action` 55 | `DrugReferenceService` ([engine.md](engine.md) 2), in the shared package | 3 |

**The shared package.** I propose `io.github.carlos_emr.carlos.medication`. The name is free (measured), and [data.md](data.md) 3 and [engine.md](engine.md) 3
propose the same. Rule: what only the prescribing pages need goes into `carlosrx`. What an entity, a chart, an export or a form also needs goes
into `medication`. `medication` never imports `carlosrx` or legacy. So `MedicationStatus` and `CurrentMedicationLoader` belong there: the entity
`Drug` and 20 readers need them.

**How the list gets shorter** (computed from the list; the print servlet counts as legacy, so it starts at 68):
dead code 61, chart note method 57, permission check 48, text rules 31, DrugRef client 28, letterhead 24, session object and allergies 21,
signature stamp 20, readers 0.

### 2.3 What else names Rx

| Kind | Result |
| --- | --- |
| Spring | No bean, timer or transaction in the legacy packages. `spring_managers.xml:35` scans all packages, so new services are found |
| Struts | 72 actions, all in `struts-prescription.xml`. One include line in `struts.xml` |
| Addresses used from outside | Five (section 4). 18 files name an Rx address: 16 in the product, 2 firewall files |
| Scheduled jobs, SQL seed rows, packaged eForms, `.do` and `.jsp` aliases | None names an Rx address or class. `release/tallMAN*.sql` only changes tables |
| eForm tags, ACE/ARB report, clinic reports | Read the tables by SQL (`apconfig.xml:1434-1499`). They keep working, because no table is dropped |
| REST and SOAP | `RxWebService.java:98-1034`, `/PrescriptionService`, `/AllergyService` (`spring_ws.xml:219, 251`). Addresses stay. The REST save runs legacy code, so it must move before the deletion |
| Shared classes only legacy uses | 17 classes, 1,956 lines, for example `RxSubmissionReceiptService`, `FavoritesDao`, `CtlFrequencyDao`. The new module reuses most. The rest goes too |
| Java tests | 38 test files outside the Rx test folders name legacy classes; 35 really use them |
| Documents | 32 files name legacy classes or pages |

## 3. What is deleted with legacy

| Part | Files | Lines | Counted with |
| --- | --- | --- | --- |
| `J/prescript` (data 13, dto 1, gate 26, pageUtil 39, util 18, web 3) | 100 | 33,332 | `find <dir> -name '*.java' \| xargs cat \| wc -l` |
| `J/prescription`, `J/rx` | 3 | 592 | same |
| Print servlet `J/form/pdfservlet/FrmCustomedPDFServlet.java`, `PrescriptionPdfServlet.java`. Only `ViewScript2.jsp:473` calls it | 2 | 2,011 | same |
| Pages `W/rx` | 40 | 18,790 | `find <dir> -type f` |
| `webapp/rx/`: one style sheet, three small pages, six pictures | 10 | 1,008 | same |
| `css/searchDrug3.css`, `css/allergies.css` | 2 | 1,444 | `wc -l` |
| Six scripts in `share/javascript` (`allergy-alerts`, `rx-allergy-dialog`, `rx-hide-cpp`, `rx-interaction-warnings`, `rx-patient-context`, `rx-profile-loader`) | 6 | 1,214 | `wc -l` |
| `struts-prescription.xml`, 72 actions | 1 | 275 | `grep -c '<action '` |
| Texts: 591 English keys (448 only legacy uses, 143 nobody uses), five languages | 5 | 2,997 | a script |
| **Product code** | **169** | **61,663** | |
| Java tests: `prescript` 117, `rx` 5, print servlet 2 | 124 | 42,124 | `find ... \| xargs cat \| wc -l` |
| Checks that name a legacy page, address or class: 87 browser, 43 Node or Python, 8 shared parts | 138 | 31,251 | a script |
| **Tests** | **262** | **73,375** | |

Also: the listener `web.xml:511`; the servlet `web.xml:622, 755` with its exception in `struts.xml:59-67`; `HttpMethodGuardFilter.java:205, 448`;
`UnauthenticatedRejectionResolver.java:61-63`; `PhoneFields.java:216-220`; 12 firewall rules and shared lines (`REQUEST-900-...conf:1071, 1269-1465,
2181, 2205`, `RESPONSE-999-...conf:52, 125-147`); 34 lines of a list in `src/test/resources/policy`; 102 coverage floors and 98 evidence files;
17 SpotBugs entries; 17 settings only legacy reads, less those the new page keeps: `RX_FOOTER`, `showRxHin`, `rx_paste_asterisk`.

**What moves, about 2,750 lines:** `DrugStrength` 732, `PrescriptionDispensingFooter` 939, `UniqueMedicationList` 181, the 35 functions 474,
`RxProviderData` and `RxSatelliteClinicAddress` 427. The other rules are written new ([engine.md](engine.md) 2).

**Must not be deleted, in spite of the name:** `css/oscarRx.css`, `share/javascript/rx.js`, `rx-input-validation.js`, `dhdr/dhdr-rx-links.js`, and 25
message keys with an Rx name that other pages use. No table and no column is ever dropped.

## 4. What must keep answering

| Address | Who uses it | While legacy is offered | Legacy hidden, and after the deletion |
| --- | --- | --- | --- |
| `/rx/choosePatient` | 10 links in 9 files: legacy chart, schedule, patient search, master record, Messenger, old CAISI chart, two REST answers. Browser bookmarks. PR #7453 adds one | Legacy page | GET goes to `/carlosrx/prescribe`, same patient |
| `/rx/showAllergy` | 3 links: `EctDisplayAllergy2Action:64`, `encounter-rx-allergies.jspf:47`, `AllergiesSummary:62` | Legacy page | GET goes to `/carlosrx/allergies` |
| `/rx/ViewStaticScript2` | 2 links: `ChartNotesAjax.jsp:538`, `casemgmt/prescriptions.jsp:94` | Legacy page | GET goes to `/carlosrx/prescribe` |
| `/rx/ViewPrintDrugProfile2` | Messenger, on the server (`MsgPdfAttachmentResolver:174`) | Legacy page | With the deletion, Messenger asks for `/carlosrx/medicationListPdf`. A redirect would not do, because Messenger includes the page. Sent messages hold the finished PDF, not the address |
| `/rx/updateDrugrefDB` | `admin/updateDrugref.jsp:69, 109` | As today | Moves to an administration address with its page |
| `/form/createcustomedpdf` and the other 67 `/rx/` addresses | Legacy pages only | As today | Hidden: as today. Deleted: a page that explains, with status 410: "This page has been replaced. Nothing was saved, printed or faxed." |
| REST, SOAP, eForm tags | Outside programs, installed eForms | Unchanged | Unchanged |
| `oscarRx/...` (OSCAR 19) | Possibly an old eForm. Not answered today | Unchanged | Added only when a real form needs it |

**While legacy is only hidden,** the first three addresses still open it for a patient who is already open there
(`J/prescript/pageUtil/RxSessionBeanResolver.java:225`). So an open window can finish its work.

**After the deletion** the means exist. `J/app/LegacyPageRedirectFilter.java:50-57`, a closed list for GET only, gets the first three. It passes the
parameters on as they are, so the new pages must take the old names: `demographicNo`, and `regionalIdentifier` and `cn` for the history of a drug. One
Struts entry `rx/*` answers all other old addresses with a notice page like `J/eform/EFormNotice.java:117`. The print address needs its own entry: Struts
skips it today (`struts.xml:67`), and `form/*` would answer it with a bare 404 (`struts-form.xml:142`). Each use writes one log line with the
address and nothing else, so we see when an entry can go.

## 5. Which page opens

The links decide ([web.md](web.md) 6). The 15 links in 13 files ask one class of the new module, `RxPageResolver`. A link hands over the address it has today and
gets the same one back, or the new one. For people on the older page the HTML stays the same, letter by letter. Both charts follow, because
ChartSpace uses the links of the legacy chart (`J/chartspace/LegacyNavbarCommands.java:50-51`).

**Clinic setting `carlosrx_mode`**, stored in `SystemPreferences`. **Personal choice** on the Preferences page: clinic default, CARLOS Rx,
older page.

| Setting | No own choice | Chose CARLOS Rx | Chose the older page |
| --- | --- | --- | --- |
| `off` | older | older | older |
| `choice` | older | CARLOS Rx | older |
| `default` | CARLOS Rx | CARLOS Rx | older |
| `only` | CARLOS Rx | CARLOS Rx | CARLOS Rx |

- Copy the ChartSpace **layout** choice (`J/chartspace/ChartSpaceLayoutService.java:124-143, 183-205`). There, blank means "follow the clinic".
  Do not copy the yes/no switch "open in ChartSpace". Its page always sends a value (`providerpreference.jsp:1193`), so saving
  Preferences once stores "no" for everybody, and a later clinic default reaches nobody.
- The new page names no old address. Legacy hands its addresses over at start-up ([web.md](web.md) 6.3). When legacy is gone, nothing is handed over,
  and the link "Open the older page" is gone too.

**Why not a redirect at the old address,** as ChartSpace does? Legacy returns to these three addresses itself, on 29 lines. A
redirect would throw a prescriber out in the middle of the work. Three steps would go wrong (read):

- The older allergy form counts a save as done only if the answer ends at `/rx/showAllergy` (`rx-allergy-dialog.js:299`). It would say that the save
  "could not be confirmed", although the allergy is stored. Someone may enter it twice.
- Five links prescribe a favourite through `/rx/choosePatient` (`usefav=true`, for example `FavoriteGroups.jsp:45`). The favourite would be lost.
- A drug renewed on the history page would be lost in the same way ([web.md](web.md) 6.1).

`off` is also the emergency stop. I propose that the server then refuses saves from CARLOS Rx pages that are still open, in words, with
the entries left on the screen. The owner decides.

## 6. Stages and gates

| Stage | Shipped value | What must be true first | Way back |
| --- | --- | --- | --- |
| 0. Repairs and foundations | `off` | Nothing changes on the screen, except the repairs | Next patch |
| 1. Preview by choice | `choice` | The 16 repairs are out. The column "First" in the table below is done. The opt-in gate of [tests.md](tests.md) 10: arrow test, failure table, clinical tables, 9 journeys, two rounds with prescribers | One click for a person. `off` for a clinic |
| 2. Clinic default | `choice`; a clinic stores `default` | All 64 scenarios for ON and BC, on the installed package, three nights in a row. Pilot: two clinics, 4 weeks, 1,000 prescriptions, no stop rule met | Clinic stores `choice` |
| 3. Default for everyone, older page one click away | `default` | No legacy control without a decision. Every reader uses the one rule. Five languages. 8 weeks of stage 2, and 90 % of saves there in CARLOS Rx (proposal) | Clinic stores `choice` |
| 4. Legacy hidden | `only` | One whole release line at stage 3. Under 1 % of saves in legacy (proposal). List of users empty. Dry run without errors | Clinic stores `default`. Legacy is still in the package |
| 5. Legacy deleted | none | One whole supported line at stage 4. Old rows open, renew, reprint and stop. All old addresses tested | None by setting. Clinics that need it stay on the older line |

**Release lines.** The target of the work is `release/2026.08`. New features normally go to `develop` (`docs/release-process.md:38`), so the module
needs the owner's exception, as ChartSpace got (PR #7156). Stages 3 and 4 start only in the first release of a new line, never in a patch: a
clinic that wants a security fix must not get a new page with it. From stage 1 on, legacy gets repairs only. Deletion happens on `develop` only.
Later, when a legacy repair from an older line meets the deleted files in a forward merge, keep the deletion and check CARLOS Rx for the same fault.

**Packages.** After an upgrade the only documented way back is to restore a backup, which loses the work since then. An older application may
even refuse to start on the newer tables (`docs/install-deb.md:526-540`). So the way back must be the setting. Nothing here needs a new DrugRef
([engine.md](engine.md) 6).

**Imported clinics.** The import knows no `carlosrx` name, so an imported clinic follows the shipped value. Its old rows with empty fields are one of the 64
scenarios. A clinic that skips a line reads about the change in the release notes, and in a line on the older page from stage 3 on.

### Both pages at once

Same tables, same codes, same version number on each row ([data.md](data.md) 2). Extra facts live only in a side table that legacy ignores. Six cross-over
scenarios test both directions ([tests.md](tests.md) 4, group H). One more rule: **readers first, writers second.** CARLOS Rx may store a
corrected value only when legacy can show it.

| CARLOS Rx stores | Legacy today (read) | First |
| --- | --- | --- |
| No end date | `isCurrent` fails inside and answers "no" (`RxPrescriptionData.java:1590`). The drug is dimmed and leaves the interaction check. `DisplayRxRecord.jsp:240` prints "null" | Repair 6: legacy uses the shared rule |
| No quantity | A renewal turns it into "0" (`RxPrescriptionData.java:1867-1877`) | Legacy keeps it empty, or the owner accepts it |
| No print date before the first print | A reprint says "Originally Printed: null" (`Preview2.jsp:636`) | Legacy prints the day it was written |
| No product number for a generic | The allergy check needs a class code or a number | Repair 1 |

Unsaved work is not shared. Each page shows how many unsaved entries the other one holds ([data.md](data.md) 4), and the switch link warns.

**Rights are not the same.** By decision 10 of the owner (23 December 2026, [decisions.md](../decisions.md)), a person with `_rx` r may reprint and fax again in CARLOS Rx. Legacy asks for `_rx` w
(`RxRePrescribe2Action.java:128, 199`; `FrmCustomedPDFServlet.java:1588-1591`). So a clinic that goes back takes this away from its helpers. The
administration page says so beside the setting.

### Measured without health data

| Number | From |
| --- | --- |
| Saves and people per week and page | The audit log. The new save writes the same row, starting with `page=carlosrx`. The query for it ran on the test install (270 saves, 9 people) |
| Who went back, and why | A change of choice writes one entry with a reason from a fixed list. No free text |
| Refused and failed saves, by kind | Counted by the server ([tests.md](tests.md) 10) |
| Use of old addresses | The log line of section 4 |

One administration page shows these numbers as counts. Nothing leaves the clinic by itself; a pilot clinic copies them out by hand.

## 7. Checks in the build

This project writes such rules as plain JUnit tests that read the source: `PatientLetterArchitectureUnitTest`, `HtmlPdfArchitectureUnitTest`, `JdomRemovalPolicyUnitTest`
(closest: it also proves that it read more than 1,000 files, lines 87-88), `RemovedJspReferenceRegressionTest`. Lists that may only shrink exist too, for example
`src/test/resources/policy/phone-raw-readers.txt`. No new library is needed.

| Check | Fails when | Tried? |
| --- | --- | --- |
| `CarlosRxArchitectureUnitTest` (same test as [tests.md](tests.md) 3) | A file of `carlosrx` or `medication` names a legacy package, session object, page, script, style, address or text key; or fewer files were read than expected | Yes, as a script. On ChartSpace's 89 files it reports only the two legacy imports in `MedicationBlockLoader`. Of five planted files it reports the three bad ones, all six kinds of fault, and not the two good ones |
| `policy/legacy-rx-files.txt`, the deletion list | A new file appears in a legacy folder without a line and a reason. Expected: `SharedRxRules` ([engine.md](engine.md) 7) and `LegacyRxPageService` ([web.md](web.md) 9) | |
| `policy/legacy-rx-users.txt`, the list that may only shrink | A file outside legacy starts to use a class or an address of it, or a line is no longer true. The closed lists of [tests.md](tests.md) 3 and [web.md](web.md) 11 are parts of it | The first content is ready (kept with the private evidence) |
| `scripts/legacy-rx-removal-dry-run.sh` | Never blocks. It deletes legacy in a copy, compiles Java and pages, and prints what is left, by need | Yes, under a minute after a normal build |
| `CarlosRxLicenceHeaderUnitTest` | Section 8 | |

The dry run cannot see a class name inside a text. `DrugDaoImpl.java:787-798` has one, in a query. The text list does see it.

## 8. Licence

| Files | Licence |
| --- | --- |
| New files of `carlosrx`, their tests, pages, scripts, styles | AGPL-3.0-or-later |
| New files in `medication` and `clinic` | AGPL-3.0-or-later |
| Files that move, and functions cut out of `RxUtil` | GPL-3.0-or-later, with their old notices (`RxUtil` and `RxProviderData`: McMaster 2001-2002) |
| Anything adapted from ChartSpace: all 68 of its Java files are GPL (measured) | GPL-3.0-or-later |
| Case rows copied from six GPL test classes ([tests.md](tests.md) 2), member lists for penicillins and sulfa ([engine.md](engine.md) 2) | GPL-3.0-or-later, in files of their own |

The test reads every file of the two packages, the pages, scripts, styles and tests. Each needs exactly one `SPDX-License-Identifier` line. It must say AGPL-3.0-or-later,
unless the file is in `policy/carlosrx-gpl3-files.txt` with the file it came from. JSON files and pictures are covered by a `REUSE.toml` entry. The project
guide says "GPL-3.0-or-later by default" for new files (`docs/copyright-header-carlos.md:121`), so it needs one sentence from the owner.
No workflow checks this today.

## 9. Pull requests

50 pull requests. "List" is the number of outside users left.

| Pull requests | What | Its own proof | Safe alone, because |
| --- | --- | --- | --- |
| **A1-A16** to `release/2026.08`, first | The 16 repairs of [plan.md](../plan.md), one each, in the order of risk. The rule is written once in its final place; legacy calls it. Each repair brings the small part of a new service that it needs ([engine.md](engine.md) 13) | A test that fails before; the clinical table | Legacy users gain at once |
| **B1** | Build checks, lists, licence test, `docs/carlosrx/` | Planted faults | Tests only. The repairs do not wait for it |
| **B2** | Dry-run script | Runs on the present tree | Tool only |
| **B3** (list 61), **B4** (57) | Dead code; chart note method to its page | Existing tests | Nothing calls it; same text |
| **B5** (48) | Nine DHDR actions use the shared patient check | Same answer for each refused case | Same rights, same words |
| **B6** (31), **B7** | Text rules to `medication`, after PR #7327. The parser leaves `prescript`, best inside #7327 | Legacy tests unchanged; the export jobs | `RxUtil` keeps its names |
| **B8** (28), **B9** (24), **B10** (20) | DrugRef client; letterhead; session object, allergies, stamp | One test for each user | Same output |
| **B11** | `RxPageResolver`, setting, choice, 15 links, count of unsaved entries. Shipped value `off` | The 12 cells of section 5. HTML unchanged. The three old addresses open legacy for `off`, `choice` and `default` | Nobody sees it |
| **C1-C10** | The module in slices: list and allergies; search and card; warnings; save; paper; fax; renew, stop, undo; favourites, pharmacy, preferences; keyboard and lost connection; administration page and languages. Each with its firewall rules | Its parity scenarios and failure rows | Hidden while `off` |
| **D1-D5** (0) | Readers: charts 3 files, chart print 2, forms and graphs 7, decision support and exports 4, REST 4 | Same text before and after, on MariaDB | One area each |
| **E1, E2, E3** | Shipped value `choice`, `default`, `only`. E3 also lets the three old addresses lead to the new pages | The gate of section 6 | The setting undoes it |
| **F1** on `develop` | The 15 links and Messenger's PDF get the new addresses for good. Three old addresses go into the redirect list, the rest to the notice page | Each link and every old address | Legacy was hidden for a line |
| **F2** | Pages, scripts, styles, Struts file, firewall rules, with their browser checks | The test that finds removed pages still named | Nothing leads there any more |
| **F3, F4, F5** | Java, listener and servlet with their tests; texts, settings, import list; documents, coverage records, SpotBugs, owners file | The dry run is now the real build | Nothing uses it |

Reviewers of F2 to F5 compare the deleted files with the deletion list. They do not read 60,000 lines.

The moves (B) go to the same line as the repairs. If functions left `RxUtil` only on `develop`, every later repair would conflict in the forward merge.
D can start after C1. E2 needs the one rule in every reader. E3 needs the empty list.

## 10. Decided against

| Idea | Why not |
| --- | --- |
| A redirect at the old address, as ChartSpace does | Section 5 |
| The same, with a word such as `rxView=legacy` in each of the 29 lines | Possible: I put it in on a copy. But it changes 17 legacy files, and one forgotten line throws a prescriber out. With the links, legacy stays untouched |
| The same, with a memory of the choice for each patient | The chart opens Rx and allergies of one patient in two windows (`EctDisplayRx2Action:64`, `EctDisplayAllergy2Action:63`). A memory cannot tell them apart |
| Two yes/no settings | Four states need four words. A yes/no cannot say "follow the clinic" |
| ArchUnit or another rule library | The text test finds the same 61 files as the compiled classes |
| Deleting legacy step by step while it is still offered | A half page is worse than an old page. Freeze it, hide it, then delete it whole |
| A table that compares both medication lists in daily work | Both pages use one rule after repair 6. The parity harness compares them |
| Sending usage numbers to the project | Not needed. Counts stay in the clinic |

## 11. Risks

| Risk | Guard |
| --- | --- |
| A link is forgotten, or an old address redirects too early | The list of users; the test of B11 for the three old addresses ([web.md](web.md) 11) |
| A new caller of legacy appears during the work (PR #7453 is one) | The shrinking list fails |
| A forward merge brings legacy use back | Both lists are made again on the target line and compared |
| A file is deleted that another page needs | Dry run; the "must not be deleted" list; the test that finds removed pages still named |
| The CDS import fingerprint does not notice changed directions | It does not list `RxUtil`, `DrugStrength` or the dispensing text today, although five classes of the import use them. B6 adds the package to `CdsRulesetFingerprint` and to `scripts/ci/cds-paths.txt:50, 80-83` |
| 73 legacy browser checks use `/rx/choosePatient` ([tests.md](tests.md) 4). From E3 on it leads to the new page. 47 checks go through links, which follow from E2 on | The test clinic stores `choice`, in one place, before E2. A personal choice is not enough, because `only` overrules it |
| A check is red when a pull request is ready | The owner decides which checks must be green before a merge |
| A clinic switches to `only` while people work | Open older windows can finish. The page tells administrators to do it after hours |

## 12. For the owner

1. One setting with four values? In `default` a prescriber may still choose the older page. In `only`, the last stage, not.
2. A new shipped value only in the first release of a new line? And the numbers: 8 weeks, 90 %, 1 %, one whole line hidden?
3. Repairs, moves and the hidden module on `release/2026.08`, the deletion on `develop` only?
4. Does `off` refuse saves from open pages?
5. AGPL-3.0-or-later for new files of this module, as a sentence in the header guide?
6. Which of these checks must be green before a merge?
7. Is the print servlet part of legacy, as I treat it?

## 13. New findings

- 29 lines in legacy lead back to three of its addresses. Steps that matter for safety depend on them: saving an allergy, picking a favourite, renewing from the
  history page. Whoever adds a redirect there later must know it.
- Two classes are named `RxUtil`. The small one (`J/prescription/util/RxUtil.java:46`) draws a picture that one REST call returns (`RxWebService:1021`). It
  must move with the REST readers (D5), or that call breaks.
- When the print servlet goes, its address ends in a bare 404 unless it gets an entry of its own (section 4).
- Corrected counts: 61 outside Java files, not 62; `W/rx` holds 40 files, not 41; `webapp/rx` 10, not 9; the sig package 25 files, not 26.
- The import fingerprint does not cover `EctDisplayRx2Action`.
- Two results in `struts-prescription.xml:187, 193` point at an appointment page (`appointmentstatusedit.jsp`).
- `RxUtil` is not the only caller of the new parser, as its package note says: `RxPrescriptionData` and `RxCardQuantityResolver` use one of its classes.
- `release/tallMAN*.sql` can rewrite drug names in both databases with mixed capitals ("AFAtinib"). Name comparisons in the new rules must ignore capitals.
- Nothing calls `release/run_rxquery.sh`. I suggest deleting it.

## 14. Not checked

- Installed eForms of real clinics. The test install has three; none names Rx.
- Names that code builds while it runs.
- The `carlos-ctl` repository.
- Maven, the test suites and a browser. I compiled and searched only. So the resolver, the redirects and the `rx/*` entry are designed, not run.
- PR #7318 and PR #7453 after their merge.
- That CARLOS sends no usage data is my assumption.
