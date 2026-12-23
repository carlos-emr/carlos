# Proving CARLOS Rx: no errors, omissions, breaking changes or silent faults
Working paper of the paused CARLOS Rx work, 23 December 2026, checked against `release/2026.08` at `32c5f4f151`. Where it differs from [decisions.md](../decisions.md), that page wins.

assumption. The review reports that this paper used are kept with the private evidence.

Three words used below. **Parity:** the same work on both pages stores and prints the same. **Firewall:** nginx with
ModSecurity, as the Ubuntu package installs it. **Reader:** any screen, letter, export or service that shows what Rx stored.

## 1. In short

Legacy keeps its own tests, untouched, until the day it is deleted. The new module gets six proofs. Each closes one hole.

| Proof | Question | It fails when |
| --- | --- | --- |
| Arrow test (3) | Is the module really separate? | It names legacy, or reaches legacy through a shared class |
| Parity harness (4) | Does it store, show and print the same? | A difference is not on the approved list |
| Omission check (5) | Did we forget something legacy has? | A legacy control, choice, address, setting or column has no decision |
| Failure table (6) | Is the user told about every fault? | A call has no test for a fault, or a fault shows no words |
| Clinical tables (7) | Is the answer right? | An approved answer changes |
| People (10) | Can prescribers use it safely? | A stop rule is met |

**The first question for the owner:** which checks must be green before a merge? The owner decides that.

## 2. Which tests stay, which are shared, which are new

| Group | Count | What happens |
| --- | --- | --- |
| Java tests in `prescript` | 117 files, 1,485 test methods (measured) | Unchanged. Deleted with legacy |
| Other Java test files that name Rx classes, tables or addresses | 152 (measured) | Unchanged. Most guard readers and stay for good |
| Node tests named after Rx, allergy, pharmacy or drug | 60 files (measured) | Unchanged. Deleted with legacy |
| Browser checks | 98 scripts, 179 entries | Unchanged. None can drive the new page, because it has other controls |
| Case rows worth sharing | 16 Java classes, 442 test methods (measured) | Rows **copied** into shared tables |
| Pinned directions of PR #7327 | 40,388 inputs | Reused as they are |
| New for CARLOS Rx | about 40 Java classes, 22 Node files, 17 browser scripts (estimate; ChartSpace has 35, 17 and 1) | Written with the code |

The 16 classes cover directions, quantity, drug strength, allergy matching, interactions, renal input, limited use, the
unique drug list and clinic address. The names are in section 13.

**Copy, do not move.** The release plan names 47 Rx tests, and a recorded list pins every Node case.
Editing them would also make "legacy is unchanged" impossible to show. One reason to edit a legacy test is allowed: legacy now
calls a corrected rule, and the clinical approval is in the same pull request.

**One bridge test on the legacy side** (`LegacyRxCaseTablesUnitTest`) runs the legacy functions over the new tables. Where
legacy answers differently, the row must be on the approved list of section 4. That gives hundreds of comparisons in seconds,
without a browser. When legacy starts to call a corrected rule, its difference disappears and the entry must be removed.

**Licence.** Ten of the 16 classes are AGPL-3.0-or-later. Six are GPL-3.0-or-later (`RxUtilInstrucParser`, `RxUtilRegex`,
`RxUtilQuantityText`, `AllergyAtcClass`, `RxDrugDataAtcClassAllergy`, `RxInteractionWarningLevelResolver`). Rows copied from
those six stay GPL-3.0-or-later, in files of their own.

## 3. The arrow test

`CarlosRxArchitectureUnitTest` reads the new Java, pages, scripts, styles and `struts-carlosrx.xml`. It refuses the packages
`prescript.*` (except `prescript.sig`) and `rx.*`, `RxSessionBean`, `/rx/` addresses, `WEB-INF/jsp/rx/` and the legacy scripts.
Models exist (`PatientLetterArchitectureUnitTest`). ChartSpace has no such test to copy.

**Names alone are not enough (measured).** I traced the shared classes the module will use:

| Shared class | Legacy code it uses |
| --- | --- |
| `Drug`, the entity for table `drugs` | `RxPrescriptionData`, `RxUtil`, `DrugStrength` (`commn/model/Drug.java:35, 37, 59, 249, 254, 388, 777, 923`) |
| `DrugDao`, `DrugDaoImpl` | `DrugListItemDTO` (`DrugDaoImpl.java:49, 789`) |
| `FavoriteDaoImpl` | `DrugStrength` (`:36, 198-210`) |
| `CaseManagementNote`, the chart note entity | `RxPrescriptionData` (`:45`). Through it the fax and note managers reach legacy too |
| `DrugLookUpManager` | `RxDrugRef`, the client of the drug database (`:37`) |
| `PrescriptionManagerImpl`, `RxManagerImpl` | six and three legacy classes (`:34-52`, `:36-49`) |
| `PrescriptionSignatureStampService` | the session object `RxSessionBean` |

The other shared entities and DAOs I tried (prescription, allergy, pharmacy, indication, signature) are clean. So the test has
a second net: it follows imports from the new module and compares what reaches legacy with a closed list. That list may only
get shorter. It must be empty before legacy is deleted. The last proof is simple: remove legacy in a private copy, build it, and
run the module's tests.

## 4. The parity harness

### How one scenario runs

1. Make two FAKE patients who are alike: age, weight, allergies, drugs, pharmacy.
2. Do the work on the legacy page for the first. Read the rows and the paper. Clean up.
3. Do the same in CARLOS Rx for the second. Read the rows and the paper.
4. Compare every column. New row numbers become names ("first drug"). Dates become "days from today".
5. Look up each difference in the approved list.

The clean-up between the sides matters. The legacy card fills itself from earlier prescriptions, so the first
side would change the second.

### What is compared

| What | How |
| --- | --- |
| 20 tables, 272 columns (counted on the install): `drugs` 69, `prescription` 11, `drugReason` 11, `partial_date` 5, `favorites` 28, two favourite group tables 10, `demographicPharmacy` 7, `pharmacyInfo` 15, `allergies` 24, four chart note tables 37, `DigitalSignature` 8, `log` 10, `rx_submission_receipt` 9, `faxes` 16, `FaxClientLog` 8, `property` 4 | The column list comes from the database, so a new column cannot be forgotten (`scripts/lib/medication-snapshot.js` does this) |
| Every other table | The change in row count must be equal on both sides. `scripts/lib/residue-audit.js:35` counts 434 tables in under a second |
| Readers: both charts, chart print, consultation text, printed profile, Messenger PDF, eForm tags, flowsheet, discharge summary, medication history form, BC passport, REST, both exports | See below |
| Paper: print, PDF, fax file | Text line by line, order of drugs, pages, what the signature covers (`scripts/lib/rx-pdf-layout.js`) |
| Fax | The stored job and its file. The harness never sends |

Readers see only stored rows. If every column is equal, a reader gives the same answer. So readers run in two cases: once per
province on one patient with a rich history, and for each scenario with an approved difference in a column that reader uses.

### Scenarios

| Group | Scenarios | Number |
| --- | --- | --- |
| A. New drug | **full directions**; no length; "as needed" with and without length; "2 wks"; taper; both eyes; "Mitte 7 tablets"; cream or inhaler; typed quantity then new directions; custom drug; note only; **every rare field filled**; Long Term, Past Med and Compliance (yes, no, unknown); indication; partial and unknown dates; limited-use code (ON); two drugs in one prescription | 18 |
| B. Favourites | use; add from the card; edit and delete; groups; copy from a colleague | 5 |
| C. Renew | **one**; **several long-term**; changed dose; one stopped before; custom; outside prescriber; imported; old row with empty fields | 8 |
| D. Stop and correct | **discontinue (all 16 reasons)**; entered in error; delete; long-term switch; hide from chart summary; reorder; indication add and archive | 7 |
| E. Output | save only; **save and print**; edit and save again; **reprint own**; reprint a colleague's; print and add to note; drawn signature; stamp; fax to a stand-in | 9 |
| F. Pharmacy | choose; add; edit; remove and reorder | 4 |
| G. Allergies | **severe allergy, then a conflicting drug**; custom; quick buttons; none known; modify; inactivate; reactivate | 7 |
| H. Cross-over | saved in new, then **renewed**, stopped, edited, reprinted in legacy; saved in legacy, then renewed in new; both pages open for one patient | 6 |

That is 64. Bold ones run on every pull request (9 journeys). Group H protects people who switch back, and colleagues who
never switched. One extra case runs at 23:30 local time, because legacy refuses evening saves on a UTC server (seen live).

**The switch has its own check.** Ten links open Rx through `/rx/choosePatient`. Each is followed with the
preference off, on, and set by the clinic. Off: the same page and address as today. On: the same patient in CARLOS Rx.
73 legacy browser checks use this address. So before the new page becomes the default, the runner must set the
test user to "legacy", once, in one shared place. Otherwise 73 checks break on one day.

### The approved list

`docs/carlosrx/approved-differences.json`. One entry is: scenario, place, legacy value, new value, reason, issue, approver's
role, link to the approval. Clinical places need the pharmacist or the prescriber, the rest need the owner. No wildcards. An
unlisted difference fails. An entry that no longer occurs fails too.

The reports already give about 15 candidates (kept with the private evidence). The
suite's own "expected failure" cannot be used, because the strict package run fails on known failures
(`scripts/deb-docker-validation.sh:58`).

### Where it lives and how it runs

| Part | Place |
| --- | --- |
| Scenarios, two drivers, snapshot, readers, paper, comparison | `scripts/lib/carlosrx-parity/`. The legacy driver uses `scripts/lib/rx-ui-workflow.js` |
| Runner | `scripts/carlosrx-parity-playwright-checks.js`; nine entries in `playwright-suite.json` (one per group, one for pull requests) |
| Test of the harness itself | `scripts/carlosrx-parity.test.js` with planted faults: changed column, missing row, extra row, unused approval, empty scenario |
| Java half: same input to both save paths on MariaDB, no browser | A class whose name ends in `DaoIntegrationTest`, tagged `mariadb-native`. It is picked up by name (`maven-project.yml:472`), with the package's empty `sql_mode` |

It lives outside the module, because it must know both sides. It is deleted with legacy.

```bash
CARLOS_DISPOSABLE_HOST=true CARLOS_PROVINCE=on DEBS_DIR=<debs> scripts/deb-docker-validation.sh up
CARLOS_DISPOSABLE_HOST=true scripts/deb-docker-validation.sh suite --expect-all --only carlosrx-parity-new ...
CARLOS_DISPOSABLE_HOST=true scripts/deb-docker-validation.sh audit     # server errors in the log
```

Then again with `CARLOS_PROVINCE=bc`. One container at a time per machine, because the ports are fixed. Every request passes the
real firewall. Each run first proves that the firewall blocks a known bad text and that the drug database answers. Otherwise a run
with either one switched off would look green.

**Fast:** one sign-in per group, patients made by SQL, several cards in one save. Estimate: 12 seconds per side, so under 5
minutes for the 9 journeys and about 30 minutes for all 64, per province.

**What it cannot prove.** Both pages use the same sig parser and drug data. "A shared bug can agree", as the project's earlier
paired comparison says (`docs/ui-tests/beta11-paired-7293.md`). Correctness comes from section 7.

On the day legacy is deleted, the last approved rows are frozen and become the expected rows of the new module.

## 5. The omission check

I built a working prototype (kept with the private evidence). It reads the page sources, not the screen.

| Measured | Result |
| --- | --- |
| Input | 40 legacy pages and 8 scripts, 0.34 seconds |
| Found | 392 different controls, 213 fixed choices in 26 lists |
| Screens compared with sources | The census has 1,063 kinds. 273 are not in the Rx pages: 108 are the Preferences page, the rest come from shared pages and widgets |
| Sources compared with screens | **54 of 362 comparable source controls never appeared on any of the 22 screens**, such as the clinic address choice (`ViewScript2.jsp:1668`), favourite group buttons (`FavoriteGroups.jsp:38-41`) and "archive indication" (`SelectReason.jsp:342`) |
| Planted faults in a private copy | New tick box, renamed list, extra choice, new script event: all reported. 20 empty lines added: nothing reported |
| Automatic link to the 632 rows of the first feature lists (since merged into the 439 of [features.md](../features.md)) | 137 controls fit one feature, 47 fit several, **208 need a person** (45 of them in the old editor `WriteScript.jsp`) |

So both nets are needed. The build check reads five lists from the sources:

| List | Size today |
| --- | --- |
| Controls, and fixed choices | 392 and 213 |
| Addresses in `struts-prescription.xml` | 72 |
| Settings the legacy code reads | 33 properties, 5 preferences (simple search; may miss some) |
| Columns of `drugs` and `prescription` | 69 and 11 |

`docs/carlosrx/legacy-controls.json` holds one entry per item: decision, place in CARLOS Rx, proving test, approver.
`scripts/carlosrx-legacy-controls.test.js` runs on every pull request and fails when:

- an item has no entry, or an entry has no item;
- a kept item has no place, or names a test that does not exist;
- a retired item has no reason and approver;
- an "unsure" item is left when the new page becomes the default.

The second net is the screen census. It gets one rich FAKE patient: two pharmacies, a favourite group, an inactive allergy, two
clinic addresses, a sharing colleague, a stored indication, and custom, imported, outside and stopped drugs.

It cannot see behaviour without a control, such as silent pre-filling. Parity and the problem lists cover that.

## 6. Silent faults

**One door.** Only `js/carlosrx/carlosrx-request.js` may talk to the server. A test refuses `fetch`, form posts and beacons
anywhere else in the module. The door returns one of a fixed set of outcomes. Each has a sentence in all five languages. A page
script that ignores an outcome fails its test.

CARLOS Rx's own refusals are JSON with a reason. A 403 in HTML therefore comes from the token filter or the firewall.

**HTTP 200 is not success.** After the idle limit CARLOS answers a script with a redirect to the sign-out page, which arrives as
200 with HTML (`LoginFilter.java:553-557`). Success needs JSON, the expected fields, the right patient and the newest request.

**A lost write is "unknown", not "failed".** The browser cannot tell whether the request arrived. So after F1, F2, F18 or F20 on a
write, the page asks the server what became of this save, and only then says so.

**Three lists must match exactly:** addresses in `struts-carlosrx.xml`, calls in the door, rows in
`scripts/fixtures/carlosrx/server-calls.json`. Node and Java tests read the same file, as the eForm carrier cases already do. A
new address without failure tests fails the build.

| Calls (estimate; the other areas fix the names) | Read | Check | Write |
| --- | --- | --- | --- |
| Open: page, patient, drugs, allergies, kept drafts | 5 | | |
| Find: search, product, earlier directions, favourites | 4 | | |
| Card: read directions, quantity and end date, price and limited use; keep, remove, undo | 3 | | 3 |
| Checks: allergy, interaction, same drug twice, kidney dose, no longer sold | | 5 | |
| Save: save, save and print, save after editing; ask what became of a save | 1 | | 3 |
| Output: preview, PDF, earlier prescriptions; print record, reprint, add to note, sign, stamp, pharmacy note, fax | 3 | | 7 |
| Pharmacy: list, search; choose, add, edit, remove, reorder | 2 | | 5 |
| Favourites: add, edit, delete, group, move, copy | | | 6 |
| Drug list: history; stop, delete, long-term, hide, reorder, indication add, indication archive | 1 | | 7 |
| Allergies: search; add, none known, modify, inactivate, reactivate | 1 | | 5 |
| Settings | 1 | | 1 |
| **63 calls** | **21** | **5** | **37** |

All failure cases. R read, C check, W write. N Node test with a stand-in server, J Java test, I installed package.

| # | What goes wrong | What the browser gets | What the user is told | For | Test |
| --- | --- | --- | --- | --- | --- |
| F1 | No answer in time | Nothing | No answer from the server; try again. Write: as F3 | R C W | N |
| F2 | Network down | An error | The server cannot be reached; try again. Write: as F3 | R C W | N I |
| F3 | Answer lost after the save | An error, but the rows exist | "We do not know yet if this was saved", then the true result | W | N I |
| F4 | Signed out | 401 JSON, if the request asks for JSON (`UnauthenticatedRejectionResolver.java:176, 215`) | Signed out; your entries are kept | R C W | N J I |
| F5 | Idle limit reached | 200 with HTML | As F4 | R C W | N I |
| F6 | No right for this task | 403 from CARLOS | Which task your login may not do | R C W | J I (locum, nurse) |
| F7 | No access to this patient | 403 from CARLOS | You cannot open this patient's record | R C W | J |
| F8 | Security token missing or old | 403 HTML (`CarlosCsrfGuardFilter.java:185, 194`) | Page out of date; nothing saved; reload keeps the draft | W | N I |
| F9 | Firewall refuses the text | 403 with nginx's own page (`scripts/lib/playwright-harness.js:1638`) | A security filter refused this text; nothing saved | C W | N I |
| F10 | Too many requests | 429 (`RateLimitFilter`) | Wait a moment | R C W | N |
| F11 | Changed in another window or by a colleague | 409 | What changed; both versions kept | W | N J I |
| F12 | Already saved: double press, reload, second window | The first result | "Already saved at 10:32" | W | N J I |
| F13 | Drug, favourite, pharmacy or allergy is gone | 404 or 409 | Which one | R W | N J |
| F14 | A field is wrong | 400 with the field | A message at the field | W | N J |
| F15 | Text longer than the column | 400. Today MariaDB may cut it silently | How long it may be | W | J I |
| F16 | Request too large | 413 | The signature picture is too large | W | N |
| F17 | Server error | 500 | A server problem; "nothing saved" only when that is known | R C W | N J I |
| F18 | Server restarting | 502, 503, 504 | CARLOS is restarting. Write: as F3 | R C W | N |
| F19 | Half of a save fails | 500 and no rows at all | As F17 | W | J I |
| F20 | Wrong content | 200, but HTML, empty, cut or a field missing | As F1, never "none". Write: as F3 | R C W | N |
| F21 | Late answer, or another patient's | 200 | Not shown | R C | N |
| F22 | Drug database down or slow | A reason in the answer | "Not checked", with the reason, on each card | R C | N J I |
| F23 | Part of a check impossible | A list | Which allergy or drug was not checked | C | N J |
| F24 | Check never ran: setting off, level "None", no right | A reason | The card says so | C | J I (locum) |
| F25 | Old or just updated drug data | A date | The date, with the year | C | J |
| F26 | Script missing, blocked or wrong hash | A page that does nothing | A line in the page itself, removed by the script | R | I |
| F27 | Print window blocked, preview empty, PDF fails | No window, or an error inside the frame | "Saved, but not printed" | R W | N I |
| F28 | No fax account, number or right; queue refuses | Different reasons | The true one, and it stays | W | N J |
| F29 | Signature not stored | An error | "Not signed" | W | N J |
| F30 | Chart note locked or changed | 409 (seen live) | The text is kept and can be copied | W | N I |
| F31 | Server and browser on different days | Date refused (seen live) | Must not happen: the day comes from one place | W | J I |

Each **write** test asserts four things: words in an alert region; the words are true ("saved" only when the rows exist, and
never half a save); the entries are still there; one retry ends with exactly one save. Each **read** test: the area says it
could not load, and never looks like an empty list. Each **check** test: the card says "Not checked" and why.

| Test | Covers |
| --- | --- |
| `scripts/carlosrx-request.test.js` | Every call against every N case, with a stand-in server |
| `CarlosRxRefusalContractUnitTest` | Every address against every J case |
| `scripts/carlosrx-failures-playwright-checks.js` | The I cases on the package: every role, and one read, one check, one save and one other write |

`scripts/rx-save-failure-retry-playwright-checks.js` already provokes F3 and F19 on a real server. I would copy its method.

## 7. Clinical tables

| Table | Expected answer | First rows from | Approver |
| --- | --- | --- | --- |
| Allergy and drug, about 120 rows | Warns (words, severity), no match, or not checked (why) | Review findings (kept with the private evidence); 52 existing tests | Pharmacist |
| Interactions, about 60 | Severity and words, none listed, or not checked | Review findings, among them NARDIL with DEMEROL; 24 tests | Pharmacist |
| Kidney dose, about 30 | Advice, none listed, or a value is missing | Review findings; 8 tests | Pharmacist |
| Directions, 40,388 pinned and about 150 chosen | Dose, route, frequency, length, "as needed", or "could not read" | PR #7327; review findings | Prescriber |
| Quantity, about 120 | Number and unit, or "please enter" | 112 tests; review findings | Prescriber and pharmacist |
| End date, about 60 | A date, or "no end" | Review findings | Prescriber |
| Current drug: 14 row states by 11 rules | Listed, dimmed or left out | Review findings | Prescriber |

- An empty answer is never a valid expected answer.
- Each row holds the input, the expected answer, its source, the approver's role and a link to the approval.
- A test fails when a row has no approval, or its expected answer changed without a new one.
- The author of the code may not approve.
- The allergy and interaction rows also run on the installed drug database, for ON and BC, and again after a drug data update,
  which today silently weakens recorded class allergies.

The owner names one pharmacist and one prescriber.

## 8. Where the tests run

| Place | Runs on | What we add | Extra time (estimate) | `.github` change? |
| --- | --- | --- | --- | --- |
| Node job (`script-regressions.yml:87-97`) | Every pull request | Omission check, failure table, harness test, script checks. No browser: Chromium is installed later (`:113`) | 1 min of 20 | No |
| Java on H2 (`maven-project.yml:181-205`) | Every pull request | Arrow test, clinical tables, refusals, wiring, real pages through `JspRenderServer` | 4 min of 60 | No |
| MariaDB (`:425-543`) | Every pull request | Java half of parity, half-failed saves, two windows, text length | 3 min of 100 | No for names ending in `DaoIntegrationTest`; **yes** for the ON and BC schema lists (`:485, :499`) |
| JSP compile (`:577-609`) | Every pull request | Nothing | 0 | No |
| Firewall engine (`waf-policy.yml:9-16`) | Only when firewall files change | Cases for the new free-text fields | 1 min of 25 | No |
| Installed package (`package-smoke.yml:5-17, 237-257`) | Pull requests into `main` and `release/**` only | 9 parity journeys and 12 module checks | 10 min; now 24-30 of 45 | **Yes** |
| All 64 scenarios, ON and BC | Nowhere today | Nightly | 90 min per province | **Yes** |
| Release (`packaged-full`) | By hand | Nothing: it runs the whole list three times per province | in its 12 h | No |

**Ask the owner for:**

1. The checks that must be green before a merge; the owner decides which. Proposed: Java, MariaDB, Node, both package jobs,
   release tooling. The package workflow is skipped for some paths, so its path
   test must move into a first job, as in `cds-export-resources.yml:28`.
2. The new names in the package job, or a second job beside it that uses the same packages, so nobody waits longer.
3. A nightly run of the parity set for ON and BC.
4. The new save tests in the ON and BC schema lists.
5. The standalone browser checks as one step. The project's own proposal measured 10 seconds
   (`docs/ui-tests/playwright-ci-proposal.md`).
6. Permission to land on `release/2026.08`. Features normally go to `develop` (`docs/release-process.md:38`), where the package
   job does not run on pull requests.

Until then: one command, `npm run carlosrx:verify`, runs everything on an installed package and writes a one-page result. The
author puts it in the pull request, and the code owner does not approve without it. Once the names are in the package job, a
Node test fails if one is taken out again.

## 9. Gates a new module meets

| Gate | Where | What CARLOS Rx adds |
| --- | --- | --- |
| Read and write contract | `MutatorActionGetRejectionContractUnitTest.java:1358, 2461-2465` | The package and its action names. The module also has its own list: every action is declared read or write, and every write is called with GET |
| Method filter | `HttpMethodGuardFilter.java:94, 203` | Write addresses start with add, save, delete and so on |
| Address file | `struts.xml:175-191`; `script-regressions.yml:111-112` | `struts-carlosrx.xml` and one include line |
| JSP output policy | `JspOutputEncodingPolicyUnitTest` | The new pages pass it without an exception |
| Encoder, wording and Struts checks | `maven-project.yml:545-576` | `carlos:encode`; `missing required sec object (_rx)` |
| Script integrity and page policy | `mvc.md:21-33`; `chart-script-integrity.js:11-38`; `record-policy.jspf:24-28` | The pages on the list, SHA-384 on each script, `script-src 'self'`, `script-src-attr 'none'`, a browser check that no violation is reported |
| Layer names | `layer-names.md:35-52, 103-110` | The sanctioned endings. No project-wide test enforces them, so the arrow test does it for this package |
| Spring wiring | Models `HtmlPdfSpringWiringUnitTest`, `FormSubmissionGuardWiringRegressionTest` | A test that builds every bean and action of the module |
| Session state | `ChartSessionCarrierSourceUnitTest:163-176` | No patient data in login-wide state |
| Node case list | `script-regressions.yml:89-97` | Regenerate after every edit. Parallel pull requests will conflict here |
| Browser list | `playwright-suite-manifest.test.js:16, 60-64, 116-121, 199-207` | Entry and npm name per check. The smoke tier is full, use core |
| Coverage records | `release-verification.yml:92-99`; `coverage-floor-policy.md` | One measured record per Java file (ChartSpace: 68 files, 68 records). No zero floors |
| Release plan | `release-2026.08-verification.json`; `release_verification.py:229-232` | New tests bound to a workstream. The 47 legacy names stay |
| Firewall rules | `REQUEST-900-...conf:1269-1465, 2205`; `ClinicalProseWafExclusionRegressionTest` | The legacy exceptions go by address (11 rules for `/carlos/rx/`) or by old field name (`RESPONSE-999-...conf:136-147`), so they do not help new fields. A narrow rule, test row and engine case for each free-text field. In a JSON request the firewall calls the fields `json.<name>` (`main.conf:59-60`; `REQUEST-900-...conf:543`), so the cases must send the same kind of request as the page |
| Five languages | `i18n-validation-workflow.yml:56, 70, 133, 161` | Every key in en, es, fr, pl and pt_BR |
| Licence headers | `copyright-header-carlos.md:121`; `cleanroom-pr-verify.yml:42` | A licence line in every file. The guide's default is GPL, and the workflow looks only for GPL-2.0-only. So the arrow test also checks that each file says AGPL-3.0-or-later or GPL-3.0-or-later |
| Export triggers | `scripts/ci/cds-paths.txt:28-30, 50, 80-83` | Moving functions out of `Drug`, `RxUtil` or `DrugStrength` starts the export jobs |
| New table or column | `carlos_report_grants.sql`; `cds-export/source-schema/drugs.json` | Best avoided; else both, for ON and BC |
| Role, write and screen lists | `authz-read-routes.js:130-136, 226-232`; `mutation-families.js:513-614`; `ui-quality-surfaces.js:21`; `PhoneFields.java:214-219` | Every new address, write, screen and phone field |
| Accessibility | `accessibility-smoke`, report only and ON only | An own check that blocks, with card, dialog and preview open |
| Installed smoke test | `package-smoke.yml:237-268` | Names in the job; no error in the server log |
| Documentation | `docs/carlosrx/` | Design, tests, approved differences, legacy list, operator page |

## 10. Tests by people

| Stage | Who | What | May go on when |
| --- | --- | --- | --- |
| 1. Find problems | 5 prescribers (two long-time users, one new, one locum, one nurse practitioner), a pharmacist, a nurse | FAKE patients, both pages, changing order | Problems are fixed |
| 2. Confirm | 5 to 7 other prescribers | The same | No stop rule met |
| 3. Pilot, opt-in | Two clinics, ON and BC, 4 weeks | Real work, at least 1,000 prescriptions | No stop rule met |

**Tasks:** the ten everyday jobs already counted (open, new drug, favourite, renew one, renew all
but one, change a dose, stop, delete, print and fax, reprint). Then five with a trap: a severe allergy; a combination product;
an answer lost on save; a drug changed by a colleague; a text the firewall refuses.

**Measured:** time, clicks (today: new drug 4, renew one 4, favourite 3), wrong entries seen and unseen, lost entries, "I could
not find it", whether the trap was noticed. In the pilot the server counts outcomes by kind, without patient data.

**Why these numbers.** Ten people have a 94 % chance to show a problem that one in four users meets. That finds problems. It
does not prove safety. No harmful fault in 1,000 prescriptions means the true rate is probably below 0.3 %.

**Stop the rollout when:**

- a wrong patient, drug, dose, direction or allergy is stored or printed;
- a fault happens without words, or an entry is lost;
- a difference from legacy is not on the approved list;
- the planted severe allergy is missed by two or more of ten people, or more often than on the legacy page;
- an experienced user needs over 20 % more time for an everyday job on the third try (blocks "default", not "opt-in");
- more than one pilot user in five goes back for good (blocks "default").

| Step | Must be green |
| --- | --- |
| Opt-in | Sections 3, 6 and 7 complete; every kept item has its test; the 9 journeys; stage 2 |
| Clinic default | All 64 scenarios, ON and BC, on the installed package, three nights in a row; pilot |
| Default for all | No "unsure" item left; every reader checked |
| Legacy deleted | Empty list of shared classes that need legacy; expected rows frozen |

## 11. Decided against

| Idea | Why not |
| --- | --- |
| Recorded legacy rows from the start | They go stale with each legacy repair, for two provinces. Running both sides costs about 2 more minutes per pull request |
| Editing legacy browser checks to run on both pages | They hold on to inline handlers (45 scripts), and legacy would lose its guard |
| Comparing pictures | Two different pages by design |
| Putting the new journeys inside one of the seven named package checks | Possible without `.github`, but it hides them from the owner and weakens a legacy guard |
| Only the screen census | 54 controls never appeared |
| A proof file that must match every commit | It would conflict in every pull request, like the Node case list already does |
| All 64 scenarios on every pull request | About 30 minutes more in a job that has 15 to spare |

## 12. New facts and what I did not check

New: the shared `Drug` entity needs legacy code; the census holds 1,063 kinds, not 1,095; 54 source controls never appeared on a
screen; an idle time-out reaches scripts as 200; the legacy firewall
exceptions do not help new fields or JSON requests; the firewall engine job runs only when firewall files change; ON and BC
database lanes are fixed name lists; six of the 16 case classes are GPL, not AGPL.

Not checked: I ran no product test, build or browser. All times for new tests are estimates. The list of 63 calls is mine; the
other areas decide the real one. I did not try a legacy and a new save in one Java test, because the new one does not exist. The
settings count comes from a simple search.

## 13. The 16 case classes (test methods)

RxUtilInstrucParser 111, RxUtilQuantityText 93, RxUtilRegex 67, RxUniquePrescriptions 23, AllergyDrugIdentifierResolver 20,
AllergyAtcClass 19, DrugStrength 19, RxInteractionWarningService 15, RxDrugDataAtcClassAllergy 13, RxUtilEyeDirections 12,
RxUtilOralDirections 10, RxInteractionWarningLevelResolver 9, RxPharmacyDataComposePhone 9, RxSatelliteClinicAddress 9,
RenalDosingInput 8, LimitedUseLookup 5. Each name ends in `UnitTest`.
