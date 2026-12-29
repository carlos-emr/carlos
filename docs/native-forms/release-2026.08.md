# Native forms on release/2026.08

**Draft for review.** Qualification uses format-1 package grants ([reviewed grant proposals](implementation.md#reproduce-the-qualification-stage)) installed into a generation `policy.json` (superseding the retired format-2 `qualification-catalog.json` that covered 60 workflows and 99 routes, 48 from the 49 in this round). The earlier Ontario and BC Rourke 2009 pilot was separate and has since been retired in favour of the generic engine. No original workflow has been retired. Synthetic qualification grants are for isolated testing only and must never be substituted for a clinic's deployment policy.

Use the [49-form results](release-trials.md) to distinguish baseline tests, migrations and candidate writes. The [screen and storage checks](evidence/release-2026.08.json) contain synthetic evidence only. The [earlier report](qualification.md) covers the original twelve candidates. See the [implementation and test procedure](implementation.md) for the installation layout.

See the [repeated installation and recovery checks](replay-and-recovery.md) for the 47 imported workflows, clock alignment, latest shortcuts and XML registration limits.

Track the original observations, reasons for corrections and evidence in the [Stable 2026 differences register](stable-2026-differences.md). Its screen counts identify the builds that were compared.

## Reference builds and scope

Use [OSCAR 19 Stable 2026](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/) for current comparisons. The stable branch, the build 5040 manifest and the June 13 release record identify the same source revision. Track the application and schema independently. A 19.5036 application on a 5040 database is an earlier compatibility test.

### Stable 2026 reference server

The build 5040 WAR from the June package matched the published SHA-256 digest `d6d9cf7dcd06d814de967e3d2342f7acff501bacafcde48f48d1b93610a8071b`. Its application classes were missing and `WEB-INF/lib/xmlParserAPIs-2.0.2.jar` was empty. Installing this archive alone did not produce a runnable reference. Keep the original artifact immutable and identify the executable reconstruction in every comparison.

The isolated reference combined the following inputs.

* The packaged JSPs, reports, configuration and libraries, omitting only the zero-byte JAR from the expanded web application.
* All 4,134 unmodified Java sources from the pinned Stable commit, compiled by JDK 25.0.3 with `--release 8 -g -proc:none -encoding UTF-8`. The compiler used the 391 packaged libraries plus the provided Servlet 2.5 and JSP 2.1 APIs. It produced 4,669 class files. The class archive digest was `ef9cb1b27e48ccaad358213cfa641140145f5df6d582efbfb541d94258764f35`.
* A disposable regional database. Check the 5,405 preserved files and the 4,669 compiled classes against their manifests after startup. Retain the original SQL export before adding supplemental fixtures. Keep actual browser submissions, SQL fixtures and test-only configuration in separate results.

The deployed Ontario application registered Rourke 2017. New and follow-up browser saves each wrote 434 “Not Discussed” flags and reopened the original revisions. The Rourke 2009 combined screen saved and reopened both visits with 347 selections each. The separate guide files are includes. Their direct URLs returned HTTP 500 even though all four guides opened within the combined screen. The original Rourke without a year and Rourke 2006 are also present. Rourke 2020 requires the CARLOS comparator. Stable had no corresponding native registry entry, application classes, table or JSP.

All 55 Ontario lab shortcuts were opened by name. The Stable application selected 209 checkboxes across 47 shortcuts. The original CARLOS application selected none. Verify field names alongside the 119 text inputs. Back and reload returned the initial AHEf and Fatigue presets after deliberately interrupted requests. This observation concerns the defaults only. Confirm a save by checking the resulting record in the database and reopening it.

### Stable 2026 clinical checks

The reconstructed reference returned 86 Ontario and 21 BC opening screens for 48 workflows. Six Ontario disability pages and the third Rh page had no form controls in the captured parent view. Exercise the dialogs or other entry points independently. The separate Rourke 2017 and BC-AR 2020 trials are outside these screen counts.

| Regional comparison | Browser-written revisions | SQL fixtures | Columns checked across all revisions |
| --- | ---: | ---: | ---: |
| Ontario primary export, including one Rourke 2009 visit | 33 | 6 | 6,056 |
| BC primary export | 17 | 3 | 11,396 |

Keep the first failed attempts. The packaged BC installation lacked the three historical BC-AR tables and menu entries. The disposable comparison added only the declarations from the pinned OSCAR source before the historical trials. With an empty EPDS field, the 2007 and 2012 page 1 saves failed with HTTP 500 and left the prior rows unchanged. Entering explicit synthetic responses on page 2 allowed pages 1 and 3 to save. Clinical imports must preserve the distinction between an unanswered field and a recorded zero.

| Workflow | Observation from Stable 2026 | Required regression check |
| --- | --- | --- |
| Rourke 2009 | In each province, two browser saves submitted 347 default selections and both reopened with 347. Ontario stored all 347 per visit. The narrower BC table stored none of those fields. | Compare the original physical rows separately from the default selections. Preserve all 1,227 Ontario and 813 BC columns per visit. Keep the nine unresolved BC fields available for review without assigning clinical meanings. |
| Rourke 2017 | Recorded “No” and “Ok” reopened in the original selection group. A single SQL null in the tested choice produced HTTP 500. Original CARLOS missed stored child rows when loading by primitive ID. | Exercise both DAO overloads, explicit answers, omitted choices, nulls, unrecognized values and an unrelated edit. Verify the actual saved values before and after reopening. Identify a displayed default when no answer was stored. |
| BC-AR 2020 | Page 2 opened with an empty hospital field despite the stored name. The first report included both dates and omitted the ultrasound age displayed as 20 weeks and 3 days. | Reopen the imported name. Verify the stored age and both dates in the generated PDF. |
| BC WCB | The browser sent a checked form request with a note. The row kept the note and stored zero for the request. The direct view and code 00100 hid the note. Code 19937 showed it. | Make the historical answer accessible without changing the stored request or generating a billing code. Verify the original row after each view. |

### Rourke answer preservation

The Stable 2026 Guide III JSP reads the two nine-month cow’s milk controls from the cereal fields. The CARLOS 2009 fallback reads the corresponding milk fields. Use opposite answers in those two rows, reopen the visit, change an unrelated note and compare both the original and appended rows. Confirm the answers independently on the report. A submission from an older window can be ambiguous when the displayed cereal value differs from the stored milk value. In that case require the clinician to reopen the chart before saving. Never infer which dietary answer was intended.

On Guide I, selecting “No” for the one-month hepatitis vaccine previously left “Ok” selected. Exercise both transitions. A new contradictory selection must fail before any insert. Preserve a pre-existing conflict on an unrelated edit and allow an explicit correction. Verify the two fields with no control on the combined page, `c_famHistory` and `c_lastVisited`, directly in both database rows. Preserve null, empty text, spacing and non-ASCII text.

The legacy 2009 writer locks the InnoDB demographic row before checking the latest revision and appending. Competing editors of the same source revision must not both succeed. Ontario’s Aria table and BC’s MyISAM table cannot roll back an inserted visit. For the legacy editor with XML enabled, the writer checks for INSERT triggers on these nontransactional tables before appending. A trigger could change the reserved archive time after the row becomes permanent. The application account must be able to see the table’s triggers in MariaDB metadata. Resolve any such triggers before using archived saves. For an archived Aria or MyISAM save, MariaDB returns the new ID and the stored columns in the insert statement. If XML construction fails, the editor receives the saved ID and the server logs an archive error without recording chart data. Check the archive before relying on it for recovery. On transactional tables a changed edit time aborts the transaction. After an uncertain response, check the history before retrying. The patient lock coordinates writers that follow this protocol. It does not make those legacy tables transactional.

A displayed “Not Discussed” default on an existing visit can represent an absent answer. Check that leaving the group untouched preserves the original representation, including SQL nulls and explicit zeros. Clicking the displayed choice intentionally must mark the editor as changed, even when the browser does not fire a change event. Exercise both explicit save and the timed save where available. Reopening an earlier revision must still show its original answers.

### Legacy Rourke 2017 and 2020 saves

These checks apply to the original CARLOS editors when their configurable packages are absent. Keep the source dump intact. The Stable Ontario 2017 parent table uses MyISAM. The CARLOS import contracts require InnoDB for the patient, parent and choice tables. Check the destination via the standard importer before restoring clinical access. A view, missing table or nontransactional target must fail before any append. Never test recovery by changing a production table.

1. Open the same saved visit in two independent sessions. Save different notes in sequence, then repeat at the same time on a new shared revision. Exactly one write per pair may commit. Check the original parent and choice rows. The losing editor must retain its text, display the conflict and keep the unsaved changes warning. Reconcile changes from the latest chart entry. Do not resubmit blindly.
2. Check both a new visit and an existing visit. Wait for two timed saves and clear a visit date or edit an answer during the first response. Verify that a newer edit keeps the unsaved warning active. Print and the growth charts must explain that they will use only saved answers and allow the clinician to cancel. A new visit should offer graph links on every guide after the first successful save. The second submission must use the first confirmed revision. Verify the printed output and both growth charts without reopening. Compare cleared, confirmed, unchanged, unrendered and missing choices with each original row.
3. Save and Save and Exit still use the same POST actions, patient access checks, provider identity and audit. Updated editors ask for the CARLOS manual save receipt so a refusal can leave the form on screen. Save follows the validated forward link. Save and Exit uses the encounter completion handler. Older documents keep their original navigation. Before upgrading, finish or reconcile outstanding edits and reopen the editor so old scripts cannot print a previously selected revision after a timed save.
4. With disposable data, force a child insert to fail and check rollback. Refuse an archived 2020 row, a mismatched patient, a missing or malformed source ID, or an earlier revision. Keep the two explicit new-visit values, 0 and −1. The transaction locks the chart before the latest revision check. Writers that bypass CARLOS must follow the same lock order to participate in this guarantee.

5. For both editions, import a visit with a positive answer that has no control in the editor. A previous page that omits the positive and supplies no list of cleared answers must receive a conflict (409) before either table changes. Reopen the visit with the current editor. Change a note, clear a visible value and confirm the hidden answer still exists in both revisions. Also test a previous page that submits every recognized positive without changing an answer. It must preserve false, null and unrelated historical values.
6. Repeat in both the original and installed editors with the chart’s form list open. Delay the response to **Save**, then repeat with **Save and Exit**. Change a measurement from 52 to 53 while the response is pending. The chart must refresh once with a link to the confirmed revision containing 52. The form must stay open, identify 53 as pending and warn before departure. In the original editor, check that the next save uses the confirmed revision. In the installed editor, verify that the saved editor cannot submit again. Open the confirmed revision from the chart, reconcile the later entry and save it. Reopen the result at 53 and compare every earlier row and choice. A refused submission must leave the draft intact and must not announce a new revision.

7. In each original editor, cancel a submission before the POST or leave a newer edit on screen after a confirmed manual save. Check the autosave notice. Wait two idle intervals and verify that no revision is appended. Change an answer and wait two more idle intervals. Exactly one timed save should use the last confirmed revision. If a POST went out and its result is unknown, further edits must leave writes blocked until the clinician reopens the record.

The release branch supplies the shared idle timer. The two original editors load the revision-aware component after that timer. The component checks for changes made while a request is in flight and uses the confirmed visit identifier for subsequent editing, reports and graphs. Check both scripts and their integrity attributes together during deployment. The configurable editor continues to use the native forms service.

### Integrating the release migrations

Use the [ordered migration list](../../scripts/flyway-merge-order.txt) for the exact build under test. The release reserves Ontario versions 1.0.59.86 and 1.0.59.87 for ONE ID, CMS and DHDR, 1.0.59.88 for HRM transport and audit, 1.0.59.89 for OLIS integration and audit, and 1.0.59.90 and 1.0.59.91 for eReferral and its hardening. The ledger, lab columns, invoice and antenatal tables from the draft now use 1.0.59.100 through 1.0.59.103 in that order. The four SQL files retain their original contents. Run qualification on fresh databases and compare the resulting physical contracts in both provinces. Keep earlier synthetic rehearsals and their original migration histories separate from this validation.

### Evidence from the Stable 2026 imports

The application at `a4822e65a0` opened 58 imported visits from 47 workflows on synthetic Ontario and BC charts. The database comparison found no changes to the 16,225 original cells after the application saved new revisions. WCB and BPMH opened the old record read-only and created a new entry. The other 45 workflows linked the new revision to the earlier one. WCB history kept the note and the stored request flag separate. A note alone did not generate a bill.

* The regional databases restored into separate schemas with all 478 Ontario tables, 508 BC tables and 63 receipts. The browser rechecked 114 direct openings and 44 shortcuts against the restored charts. The first WCB comparison crossed a calendar day. Reproducing the run with the same service date accounted for the difference in both links.
* The study forms used a separate chart with 22 imported visits across ten workflows. The trial verified 1,466 original cells after 31 additional saves. Eight visits used mapped IDs in the test fixture to avoid collisions. The comparison retained the source identifiers and did not alter the original charts.
* The Rourke 2017 import preserved 3,794 cells across two visits. Three manual submissions and one autosave created four further revisions. The BC-AR 2020 trial retained 185 source rows across seven visits. After restoration, six pages for each of eight visits exposed 9,152 controls. Three supported print requests succeeded. An unsupported selection produced an explicit HTTP 422. A further save and print check verified the ultrasound age of 20 weeks and 3 days with both dates unchanged.

A second rehearsal on `18ac1b1870` opened eight Stable study visits using the original IDs and compared all 776 cells and 728 displayed fields with the earlier mapped-ID trial. The full backup retained all demonstration rows. Only a separate synthetic database was initialized without five chart 1 rows whose IDs collided. All 410 cells in those five rows matched the unmodified backup. This is a test fixture procedure. A clinical transfer must stop on unresolved identity conflicts. Twelve appends plus a new caregiver record produced 13 receipts. All 39 prior receipts stayed intact.

For the 107 opening comparisons, 75 original CARLOS screens matched every pixel on the first pass. With the same date displayed, 98 matched. Check the nine differences on BC-AR 2012 page 3, the two three-page BC Newborn forms, CHF and FDI Function page 9. The Stable reference supplied 102 corresponding screens, of which 36 matched exactly. Stable has no native Rourke 2020. The five Rourke 2020 views all matched CARLOS. These are opening comparisons. The study, Rourke 2017, BC-AR 2020 and detached Rourke 2009 trials have separate evidence.

### Save and Exit after a browser upgrade

The application at `96474dbbca` uses versioned URLs for both `form-completion.js` and `completeEncounterPopup.js` in the encounter completion JSP. A warm standalone Tomcat browser previously kept the old scripts and rejected the new integrity attributes. Updating only one URL still left the popup open without refreshing the chart. Keep the version and integrity value together when changing either script.

To repeat the check, open the earlier page before deploying the update. Keep the same browser profile, deploy both scripts and the JSP together, then repeat with a clean profile. Verify one refresh each for Forms and Measurements and automatic popup closure. Repeat with the packaged no-store response headers. The six synthetic JSP submissions verified the popup and refresh calls on Tomcat 11.0.24. The test simulated the headers and performed no clinical writes. For actual saves from the chart's Forms list, check the list reload and the new link using the delayed-response procedure above.

### Checks on the original CARLOS editors

With the Rourke 2017 and 2020 packages absent, the synthetic trials at `96474dbbca` appended 36 visits across the two editions. These include 16 timed saves. Ten conflicting submissions returned HTTP 409 and created no revision. The chart comparisons matched 61 demographic fields at 261 checkpoints. In two separate authenticated browser sessions for the same provider, a shared start produced one append and one conflict per edition. The browser controlled the start, so these tests cannot establish the order of database operations.

The browser held four real responses, one per edition and action. For Save and Save and Exit the form submitted 52 cm. The test then set 53 cm programmatically while the editor blocked typing. When the response arrived, the original editor retained 53 cm and showed a warning. Cancelling reload kept the draft. Accepting reload opened the saved 52 cm. The chart opened the correct revision and the saved growth graphs were available. These trials used a synthetic appointment parameter without creating a clinical appointment.

The original Rourke 2009 editor reopened all eight test revisions on the Ontario fixture, including one seeded revision. Across repeated comparisons of 85 earlier rows, all 104,295 cells matched. A note change preserved 1,078 physical choice fields and the two unrendered text fields. Seven stale or ambiguous requests returned HTTP 409. Ordinary Save and Exit closed the form and refreshed the source list. A separate test that supplied a manual-request header confirmed the row and the same success response. Its browser harness held the response, so it verified closure only in a local replay. This trial used the legacy table. The detached 2009 storage pilot has separate recovery requirements.

### Handling chart refresh failure

An accepted form and an up-to-date chart are separate outcomes. At `18ac1b1870`, a matched chart can report a failed panel request after the save response. CARLOS keeps the confirmed revision and subsequent changes visible and asks the clinician to reload the chart. The helper checks all available patient identities. A closed, inaccessible or switched opener receives no changes. Never repeat a save to correct a chart refresh.

The modern chart loader returns false even when it starts the request. Its completion callback reports the actual result. Test a thrown loader, delayed failures on both panels, success and a change of patient before confirmation. Verify that a single failure notice appears and that an earlier callback cannot replace advice from a later save. The older two-argument chart loader displays HTTP failures in the affected panel.

The packaged build at `18ac1b1870` has SHA-256 `68f93406aa9fb73531a375434a727fc7ed57beb416c4e63231b5724e60f69892`. Of 13,316 archive entries, 13,308 matched `96474dbbca` exactly. Changes were limited to three scripts, four hosting pages and the build identifier. Jasper compiled all four pages with source settings 11 and 1.8. Six separate popup trials with synthetic owners covered ordinary Tomcat caching and simulated no-store headers. The warm upgrade fetched the changed callback script and reused only the unchanged popup script. Both panels refreshed once in each trial.

### BC Newborn 1.2.3 and BC Newborn 2008 1.2.5

Match OSCAR 19 Stable 2026 when the printed edition agrees. The earlier form retains its own score descriptions and time threshold. Correct its suction abbreviation to MEC. The 2008 form includes 100 in the upper heart rate category and in the separate time prompt. Use the 2008 respiratory and stimulus descriptions, section 3 heading and RM/RN, RM/RN, MD signer order. The printed table says “Resp. Effort”. Keep the entered scores, time values and signatures exactly as stored. See N01–N04 and A01–A04 in the [differences register](stable-2026-differences.md).

Check the three Apgar time points, pulse, minutes, seconds and all three signatures on screen, on the next revision and on paper. Repeat with marked history, an unmarked import and an absent reference package. Check all discharge pages. Do not replace their MD/RM labels. On the 2008 stillbirth report compare each individual Yes and No mark with its label, including both copies, empty pairs and historic dual answers. The corrected map changes twelve horizontal coordinates.

#### BC Newborn continuation print template

The original BC Newborn Record uses one scan for pages 2 and 3. Its deferred screening box and the word DEFERRED are printable PDF annotations. The legacy page importer drops annotations. The modular renderer preserves them. To give both paths the same background, the bundled PDF now incorporates the two original appearance streams into page content. The scan and existing appearance streams are unchanged.

The two print configuration files each map `ar2_9Test1a` to a single X at (109, 43). Both pages use that physical answer. The caption is always present, including when the answer is missing or unchecked.

##### Reproduce the PDF increment

Run this with Python 3.12 and PyMuPDF 1.26.6 from the root of a checkout that still has the template (it is now in `authoring/bc-newborn` of carlos-forms). The template retains the complete original file as its first 452,859 bytes. The check reconstructs a temporary copy and verifies the output digest without modifying the checkout.

```python
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory

import pymupdf

template = Path("src/main/resources/oscar/form/prop/bcnewborn2.pdf").read_bytes()
original = template[:452859]
assert sha256(original).hexdigest() == "1f8611de4aa1933f9b14d618838b686b243d8b77f7ab20051caaa44aa0c62a80"
with TemporaryDirectory() as directory:
    copy = Path(directory) / "bcnewborn2.pdf"
    copy.write_bytes(original)
    with pymupdf.open(copy) as doc:
        assert len(doc) == 1 and doc.can_save_incrementally()
        assert [(a.type[1], a.info["content"], a.flags) for a in doc[0].annots()] == [
            ("FreeText", "DEFERRED", 4), ("Square", "", 4)
        ]
        doc.bake(annots=True, widgets=False)
        doc.save(copy, incremental=True, no_new_id=True, encryption=pymupdf.PDF_ENCRYPT_KEEP)
    result = copy.read_bytes()
    assert result.startswith(original)
    assert sha256(result).hexdigest() == "16d4f3e54a6e0e904da4ca91c1498ba54c482a9d57ecf96a6c6c452d89df7883"
    assert result == template
```

`NativeNewbornUnitTest` and `FrmPDFServletNewbornUnitTest` check the marks on both continuation sheets, one for each PDF renderer. The legacy servlet imports onto Letter paper, placing the same mark 2.15 points lower relative to the page top.

### BC Newborn 1.2.2 and BC Newborn 2008 1.2.4

Keep every prior package in the archive with its original manifest. Check that the two gestational age fields still distinguish the antenatal history from the examination. The older edition corrects two English spelling errors in the stillbirth section. The 2008 edition restores the section number for Routine Procedures. These releases predate the clinical wording decision in 1.2.3 and 1.2.5 above.

### BC Newborn 2008 1.2.3

Keep 1.2.0, 1.2.1 and 1.2.2 in the archive for this edition. On page 1 the English transfer note now has one pair of parentheses. Since 1.2.2, page 2 agrees with the Public Health Nurse wording on the printed 2008 report and on page 3. Check both referral answers and both dates independently. Leave the original edition’s Community Health Nurse wording intact.

The 2008 report previously placed the six Section 7 Yes and No marks under opposite column headings. Check both copies of the report against the saved values. A blank must remain empty and both marks must appear if both were saved. The correction changes print positions only. Previously generated PDFs remain unchanged.

### BC Newborn 1.2.1

Keep the original and 2008 forms at version 1.2.0 in the archive when installing 1.2.1. A revision with a recorded manifest must use that exact package. An import without a manifest uses the current layout. The original edition retains 456 fields and the 2008 edition retains 516. These releases change captions only.

In the physical examination, item 12 is “Other”. The screening, risk and discharge choices called “Other” or “Other hospital” have no examination number. The original edition shows each of the three hyphenated examination terms once. The 2008 heading mentions stillbirths once. The original JSPs also use distinct translation keys for the numbered and unnumbered items. Check the links to the two sheets of Part 2 in the 2008 editor.

Check both appearances of the shared screening and transfer answers after saving the second and third pages of the original form. The 2008 edition has independent answers on those pages. Never use a caption change to infer a new Apgar score. The original edition retains its own threshold.

### Reopening Ontario histories

The synthetic Ontario replay at `18ac1b1870` opened 77 revisions across 37 workflows and followed 33 chart shortcuts twice. The two passes matched the patient, revision, displayed answers and record fields. Both storage comparisons preserved all 9,571 cells in the 36 primary tables. Separate digests covered the ledger and the Rourke 2020 history. Six additional links to the original Rourke guides opened the requested pages using the expected current or archived package. The title remains “Rourke Baby Record”.

A separate Rourke 2017 test copied two browser saves from Stable 2026. All 3,794 source cells, including 868 flags, remained unchanged after the new visit. The appended visit contained 437 flags. Eight reports produced 27 pages. In Annual, input of `80` followed by a space reopened as `80` after storage in a fixed-width column. A second editor received HTTP 409, kept its unsaved draft on screen and created no extra revision.

### Checking chart shortcuts before an import

On a restored copy, compare the highest ID on each chart with the row selected by `formEdited DESC, ID DESC` for tables with both columns. The earlier aligned import had no disagreements across 47 workflows and all 44 registered shortcuts opened the expected revisions. Imports from other sites can contain a correction dated later than the highest ID. Record conflicts before enabling writes. Preserve the original IDs and times. Review the intended latest visit with the clinical owner and verify the actual shortcut and the explicit revision links. See [clock and restore checks](replay-and-recovery.md#align-the-application-and-database-clocks).

### Checking the integrated release

At `3334b029f9` the release includes the hospital report migration at Ontario version 88. The four native-form migration bodies match their earlier versions exactly. The assembled WAR has SHA-256 `2baa7f084fe26d7cf1c628150e44193891e613ab407fc36a6af456a7eb3d6081`. All 9,239 application classes matched the clean Java 25 build. Jasper compiled 28 affected pages at both configured source levels.

### Scope of the Java and browser checks

The packaged application at `96474dbbca` has SHA-256 `149fa6965db633ecb2c04aa880ec53aacea99451b0303b1fa5a8235e0ba67f4d`. The later release merge through `142e45d685` added one CI settings file. The application, migration and package inputs remained unchanged.

The focused Java 25 run passed 3,279 tests from 207 classes without skips. This includes 114 tests in the nine installed-package families. The serial Node 22 run passed 9,447 cases across 659 files. The coverage measurement connects 63 shared sources to their exact revisions. The focused subset fell below at least one existing threshold in 31 files. All thresholds remain in force. The full combined release coverage check is separate.

The existing 10 pt allergy labels on BC-AR 2012 and 2020 use white on red (4.00 to 1). The Rourke 2017 and 2020 selected tabs use white on blue (3.83 to 1). Both combinations match the original CARLOS colors and fall below the [WCAG 2.2 minimum contrast for normal text](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html). Review the accessible names of the allergy checkboxes and reaction fields independently of the screen comparison.

### Earlier capture set

The CARLOS port starts from [release base 7a7e485658c](https://github.com/carlos-emr/carlos/tree/7a7e485658c). The unmodified comparison captures use [CARLOS d09ece3](https://github.com/carlos-emr/carlos/tree/d09ece3dacb5cb3c127aa31cbb79ed88452aeb0c) and the original OSCAR EMR 19.5036 application. The databases cover Ontario and British Columbia. OSCAR 19.5040 databases are additional schema inputs. All browser work uses synthetic patients and providers.

The separate [CARLOS forms](https://github.com/carlos-emr/carlos-forms/tree/f2973b5a5c52a0d88a008787bf1929f4453bb5ca) and [licensed Rourke](https://github.com/carlos-emr/carlos-forms-rourke/tree/29d9db1f065d4521e1e1a799f37873a1b73aba03) repositories contain the form definitions. Public availability grants no clinical rights. Use the applicable clinical agreements. Keep the original **Rourke** label and chart identifiers. Only its package directory uses 2000.

### What the original applications did

- CARLOS returned 111 views across 49 workflows, including four FDI popup views and one empty injection display. The selected answer reopened exactly for 45 workflows. Lab Req 2007 and 2010 added whitespace. Letterhead and Invoice returned HTTP 500 on the original save attempt.
- OSCAR 19.5036 supplied 107 captures, including its separate Rourke 2009 combined screen and an empty injection display. Thirty-six selected answers reopened after normalization. Two of those lab requisitions have the same whitespace defect as CARLOS. The two FDI forms saved 72 selections but displayed none when reopened. The first-pass count must not be read as a full-field test.
- Annual, Annual V2, MMSE and Perimenopausal failed on a unit-bearing age in a three-character OSCAR column. Vascular Tracker and Rh Immune Globulin also failed their original write paths. Six supplemental database fixtures were used to exercise migration for those records. The CARLOS release already preserves longer age snapshots through V1.0.59.76.
- The installed OSCAR source lacks the tables for Invoice and BC-AR, BC-AR 2007 and BC-AR 2012. It has no native Rourke 2020 route. An empty JSP or a different edition cannot supply equivalent evidence. The subsequent format 8 transfer used the supplemental Invoice contract described below.

### Migration

The synthetic comparison covers **46 revisions from 44 workflows, with 8,031 clinical cells**. Forty revisions came from the original GUI and six from SQL fixtures. The transfer used the OSCAR conversion and verification tools, including the P4 copy and P7 comparison. Thirty-six revisions accounted for 6,895 cells and ten rehabilitation revisions for another 1,136. Supplemental rows and subsequent rechecks of the same source rows are counted only once. The target-only BPMH field remained null.

These comparisons do not establish full-clinic compatibility. Complete a restore test from a representative de-identified backup before clinical use. Include duplicate study keys, historical editions, changed column order, mixed date formats, incomplete dates, unknown coded values, whitespace, nulls, long data and provincial variations. Verify every imported record's ownership and immutable release provenance. Use the [tested carlos-ctl 1.5.5 package](import-validation.md#format-8-transfer-check) with the matching format 8 schema map and migration digests. Keep the data directory separate from the trusted catalogue.

### Supplemental historical installations

The [supplemental evidence](evidence/historical-2026.08.json) includes matching source digests, per-view pixel comparisons, answer counts and report hashes. The following tests cover four workflows whose tables are missing from the fresh OSCAR profiles. They are separate from the 46-revision stock comparison. Both tests used only disposable databases and synthetic charts.

**BC antenatal records.** A separate 19.5036 installation used that release's own database scripts and WAR. Before applying its patch, the test populated the three older tables declared in `database/mysql/oscarinit_bc.sql` at OSCAR commit `a7900d569d3faf741993e5e1da8c14021bbefede`. The patch retained 695, 815 and 840 columns. On BC-AR 2007 and 2012, OSCAR failed to save page 1 because it tried to write an empty string to the nullable integer `ar2_EPDS2`. The original failed cases remain part of the trial. Selecting explicit zero responses in a separate OSCAR GUI trial allowed all nine pages to save. Never fill unanswered questions with zeros to enable a save.

P4 and P7 and an independent SQL comparison matched 12 source revisions, including three initial records and nine browser saves. The 9,400 cells included 2,707 SQL nulls and 4,692 empty strings. A separate transfer of the first three records tested the original blanks. CARLOS `1133dccf9c` appended nine revisions, retained the 2,350 source cells and checked 7,050 new cells. Both later editions retained eight absent responses, two explicit zeros and the recorded zero score. These three original records are included in the 12-revision trial.

CARLOS `63b89203ff` reopened all 36 historical pages in the complete transfer, passed nine ordinary saves and reopened ten further screening edits. Verified 15,325 cells across the 19 appended revisions and reconfirmed all 9,400 imported cells after printing. The 32 read-only reports opened as 75 pages. Text extracted from six screening reports distinguished empty scores from explicit zeros. All nine earlier read-only pages matched the first CARLOS build at both viewport and full height. The editable OSCAR and CARLOS screens have different toolbar states and spacing on every page.

**Personal Invoice.** The fresh Ontario 19.5036 install had no invoice table. For this supplemental trial only, the declared columns and field lengths in `form/formInvoice.jsp` supplied the test schema. The JSP matches the same OSCAR source commit above, SHA-256 `a63cf3e923b4565f60fe0182ce659cac1e0ef21b8215d33975303ebac0410ba9`. The original amount handler reported a script error. The original GUI still saved and reopened a synthetic invoice. P4 archived the unknown table. P7 verified one row in each archive. All 21 cells matched, including Unicode, CRLF, an empty string and a two-space string.

The earlier format 7 trial created the [supplemental target table](storage/optional-invoice.sql) and copied the archived row under supervision in the disposable database. CARLOS `1133dccf9c` reopened all 16 answers, rejected an amount with three decimal places and appended a revision with an edited amount and service date. The new ledger entry referenced revision 1. Both revisions reopened and all 21 source cells and both archives remained intact. Both PDF views had the same extracted text. The complete opening matched stock CARLOS. The viewport differed by one pixel. No billing row was created. The [format 8 transfer](import-validation.md#format-8-transfer-check) now copies compatible OSCAR Invoice histories directly to clinical storage on both profiles. All 21 columns matched on each. Previously archived rows remain in the archive pending supervised reconciliation.

## Release candidate checks

| Cohort | Application evidence | Remaining limits |
|---|---|---|
| Caregiver, Cost Questionnaire, FDI Disability, FDI Function, Grip Strength, Intake Information, Self Efficacy and Self Management | 41 opening views, 56 historical views, 1,076 imported answers, 8 appended revisions and 716 reopened controls. The 10 original rows were unchanged. FDI historical answers reopened and duplicate choices were refused. | The final FDI Function page intentionally displays the walking-aid instruction hidden by the original script. Review that correction. The other 40 opening views matched CARLOS. Retest the active metadata release before promotion. |
| Rourke 2020 | All four individual screens and All matched CARLOS. Tested manual saves, a rejected stale write (409), autosave followed by manual save, history and all 1,551 controls. The six-page report contained all five test markers after text ligature normalization. | CARLOS-only evidence. There is no equivalent native route on OSCAR 19.5036. Independently review graph, measurement, PDF and disclosure behavior with the licensed content. |
| Mental Health Forms 1, 14 and 42, Counseling, Position Hazard and Self Assessment | Six GUI imports, 307 cells, 262 controls and six successful append/reopen trials. Full and viewport images matched CARLOS. PDF tests checked the edited values in nine pages, four save-and-print receipts, a preview without a write, and five archived read-only reports. | Position Hazard has Ontario storage only. Counseling preserves the CARLOS heading, clinic details and date prompt, which differ from OSCAR. |
| Alpha, AdfV2, ImmunAllergies, MMSE and Perimenopausal | Verified 351 controls after edits, 387 unchanged original cells, 236 preserved nulls and five audit receipts. Five browser print actions produced nine pages. Twenty CARLOS comparisons cover blank and imported screens at viewport and full height. New age snapshots include units. The imported age string remains unchanged. | The original OSCAR saves for MMSE and Perimenopausal required SQL fixtures. The MMSE Registration wording differs between the originals and requires authoritative clinical and rights review. |
| Chart Checklist | All 325 controls and 107 calendar and status pairs opened. The full-height capture matched CARLOS, and the imported view matched OSCAR. The browser accepted 29 February 2024 and rejected 30 February without posting. Editing one answer preserved 333 original cells and all 109 nulls. The three-page print contained the edit and created no extra revision. | British Columbia only. A one-pixel viewport difference also occurs between the original CARLOS viewport and its own full-height capture. |
| Letterhead | All 13 controls reopened. The original returned HTTP 500 for an empty referral. The candidate saved SQL NULL, applied a selected specialist and preserved the original 26 cells. Eight installed CARLOS images matched, including a multiline update. Repeated the SQL and PDF trials and all 40 sizing checks on the corrected build, including changes from the specialist picker. | Original OSCAR text and spacing differ. Check local specialist directory data and longer referral destinations. |
| Rourke | The three regular full-height pages and viewports matched CARLOS. Both the 400-field and the 419-field numeric layout opened the unchanged 425-cell OSCAR revision. Seven edits retained previous revisions, 19 numeric-only values and the edition ledger. A stale edit returned 409. | The numeric routes restore broken translations and stylesheet references. Confirm these differences and the availability of historical guidance. The clinical label remains Rourke. |
| BC Labour and Birth, both editions | All 418 controls reopened. The full-height blank and imported pages matched CARLOS. Each form ran six time calculations by double-click and keyboard. Both provider sort orders retained the chart. Four one-page preview and read-only reports contained the expected text. Both previous revisions retained all 428 cells. | The original normalizes whitespace on six fields. The replacement preserves it. Confirm the server time zone matches the clinic configuration. |
| BC INR | All 157 controls and 41 calendars opened. The blank page matched both originals. The imported page matched OSCAR. Fifteen edits preserved all 168 original cells and the 43 SQL nulls. Two of six synthetic observations qualified and a same-day conflict was visible. | [Worksheet rules](bc-inr.md) describe permission and consent checks. Review local lab routing and identifiers before deployment. |
| BC Newborn, both editions | Six saves across 972 bindings left 1,002 source cells intact, including 304 SQL nulls and 165 empty strings. All 42 synchronization fields and all six preview and read-only report pairs were checked. | The six unmodified CARLOS captures differ by 1,404 to 6,321 pixels from the corrected headings and navigation. A supplemental replay with only these text corrections matched every pixel. Both continuation reports passed text extraction and PDF inspection on the repaired build. |
| Rourke 2006 | All four guides matched installed CARLOS at full height and viewport size. Checked 618 answers, 627 imported cells, four writes, a stale conflict and ten report actions including chart data. | The 44 live character counters no longer shift the next control under the pointer. Inspect graphs with the clinical team. |
| Mental Health | The installed referral, assessment and outcome screens matched CARLOS. Verified 81 bindings, 13 catalogues, 38 edits, six report pages and all 73 source cells. | The original OSCAR provider and assessment date label differ. The existing provider and role exclusions also apply to editors opened before installation. |
| Palliative Care | The installed opening view matched CARLOS and OSCAR. Nine edits reopened across 89 controls. All 95 source cells, preview and saved two-page report were checked. The seven topic controls were exercised with and without a configured HTTPS reference service. | The original public service was unavailable. Use the existing site property `resource` for a reviewed HTTPS root. The renderer shows an explicit notice for absent or invalid settings. Verify each target with the clinical team. |
| Annual and Annual V2 | Repeated all 52 scenarios on the same build as Letterhead. Eight full-page and viewport captures matched CARLOS. Six saves preserved 317 cells and ten pre-existing rows. Four planner launches, two consultation handoffs and 20 report comparisons passed. | OSCAR 19 could not save these forms under strict SQL. Both imported revisions used supplemental SQL. The V2 wording differs on OSCAR. Keep the visible warning when opening another layout. |
| Lab Req, 2007 and 2010 | All three opening screens matched CARLOS. All 58 routes saved and reopened. Recovered 209 flags and 119 text values. Verified 328 historical cells and ten new nulls, rejection of a non-leap date, read-only print and the alternate 2010 letterhead. | Four conflicting shortcuts require manual confirmation. No automatic eligibility declaration. Overflow and ambiguous orders returned HTTP 422 with a saved revision and no PDF. Verify eligibility, text placements and local print destinations. |
| Growth Charts, Growth 0–36 months and Health Passport | Four installed views matched CARLOS. The two Growth Chart screens also matched OSCAR. Four revisions preserved all 657 GUI-imported cells. Fifty-four PDFs placed 540 points within 0.0061 points of independently computed locations. Both Health Passport pages printed from either tab. | Eighteen out-of-range observations were reported outside the applicable grids. OSCAR uses different headings and demographics on Health Passport. Validate local chart selection and medication data. |
| Personal Invoice | All 16 fields reopened. A new revision preserved the original, and other providers and charts were denied. The opening matched CARLOS. Four width and length trials verified complete labelled continuation pages. A missing table produced a visible 503 with installation guidance. | The five stock database profiles initially lacked the table. The original CARLOS screen opened and its save failed. Flyway now creates the missing table. The supplemental OSCAR trial used synthetic data and the original JSP declaration. Verify site-specific definitions. |
| CHF | All 181 controls reopened across three edits. Eight calendars and five PDFs were checked. Retested the chart-specific Tips link and the sex input to the eGFR calculator. | Three corrected creatinine unit labels account for 927 changed pixels. Review the calculation described below and reconcile conflicting doses manually. |
| BC-AR, 2007 and 2012 | Checked all nine pages, 2,733 controls, 21,150 stored values, 24 new rows and 52 report responses. Eight blank pages matched CARLOS exactly. | The three restored 2012 ultrasound calendars changed 648 pixels. Tested four date buttons on the affected page. The stock OSCAR install had no corresponding tables. These history trials used BC fixtures. |
| BC WCB | The live blank screen matched CARLOS. All 59 fields, five lookups, three save paths, 11 carried answers and 50 note lines passed. The source remained unchanged. | After an initial simulation, [Save and Bill](replay-and-recovery.md#repeating-the-checks-with-timestamp-verification-enabled) opened the installed billing page with the expected patient, report and codes. No claim was submitted. Verify site-specific billing configuration before release. |
| Vascular Tracker | Verified a blank match, four retained inputs on rejection, two revisions, seven measurements, a stale edit and a two-page print. All 160 imported cells survived. | The OSCAR save failed with HTTP 500. Reopened a supplemental fixture. Final expanded history and diabetes spacing matched CARLOS in an offline replay. Repeat on the packaged build. |
| BPMH | Reopened the historical OSCAR allergy snapshot, preserved all 11 cells, rejected a stale draft and saved two pinned revisions. Five PDF pages retained all 18 expected markers. No active prescription changed. | The blank screen matched CARLOS. Historical medication review remains read-only. Recheck all locally supported prescription and allergy formats. |
| Rh Immune Globulin | All three opening screens matched CARLOS. Four saves, two injections, one retirement, three refreshes and a separate pregnancy passed. Retained all ten event details and all 81 imported cells. | OSCAR returned HTTP 200 without storing a row. Used a supplemental fixture. The original OSCAR injection labels differ. Confirm prevention history and workflow closure with clinical reviewers. |

The earlier Rourke 2009 Ontario pilot (now retired in favour of the generic engine) ran in an installed CARLOS copy. Four viewports and a combined 3,792 by 2,725 screen matched the original. The imported revision, two updates and a new record each reopened with 1,217 answers. Verified 4,908 stored cells, eleven reports, rejection of a stale write, wrong-source denial and visible storage failures. A separate database trial exercised rollback and simultaneous submission.

A second isolated run used the detached pilot at `22480cd1ec` with its tracked dependency lock and revision supplied at build time. The WAR SHA-256 was `122e0f095105176a0105f023357382a5bd91da458595d74dd60d124f265b6945`. The `153f195181` runner verified 14,604 answers across twelve populated openings. All 13 full captures matched the first pilot. It repeated the five comparisons to stock, 11 report requests and 403, 503 and recovery checks. The preparation tool now supplies both build inputs. Nine preparation tests and all ten pilot Java tests passed. The subsequent fixed test URLs were verified separately in Chromium. Historical page III still emits PDF character mapping warnings.

The 1,227-column original Aria or MyISAM table exceeds the InnoDB column limit. The pilot retains an archive with a read projection and writes revisions to five transactional tables. Do not deploy this projection. It is incompatible with the current CDS physical-table requirement. Reconcile 288 BC-only columns and confirm the distinct page III report and 414 missing original placements with the rights holder. Rehearse import, export, backup, restore and reversal before changing the original route.

The 112 initial comparison cases include 107 standard application captures and five isolated pilot captures. Of these, 103 matched CARLOS exactly. The nine differences were the six BC Newborn pages, FDI Function page 9, CHF and BC-AR 2012 page 3. A missing OSCAR source, a supplemental SQL record or a replay is identified separately. These results span multiple builds.

All figures refer to the builds actually exercised. A successful screen comparison does not establish print accuracy, side effects, accessibility, alternate languages or complete clinical equivalence. Compare all reachable states and buttons on the final immutable release. Confirm that an ambiguous or stale submission cannot create a duplicate revision.

## Wording and history changes

The current feature branches add four approved digests to the qualification catalogue. Keep the [previous general forms](https://github.com/carlos-emr/carlos-forms/tree/d42959ebe8cdf809842b95364a7967777157be53) and [previous Rourke releases](https://github.com/carlos-emr/carlos-forms-rourke/tree/bd8438e865f7b558d73fee9023902ff31d3b9cb0) available to the archive reader. Earlier screenshots and trial counts refer to the builds recorded with those runs.

* SF-36 1.2.2 separates the new emotional-health prompt from [unmarked history](implementation.md#select-a-historical-layout). This corrects a duplicated physical-health question on the patient form. It does not reinterpret older answers.
* Caregiver SF-36 1.2.2 restores the word “well” and corrects spelling. CES-D 1.2.2 removes duplicated words from the instructions.
* The original Rourke 2.0.1 numeric guide restores the feeding prompt. The fallback JSPs also restore 83 missing labels using the original English from CARLOS and OSCAR 19 Stable 2026. Where a locale had no message, the original English is available until reviewed translations exist. The units remain next to the original controls.
* The fallback counselling and reception assessments restore the word “well” where a CSS class had replaced it.

## Follow-up verification

The [format 8 installation](replay-and-recovery.md#format-8-transfer-and-restored-charts) includes automatic Invoice transfer and restored charts. The [OSCAR comparator inventory](source-replay.md) traces all 61 workflows to original activity or an explicit limitation. The [BC-AR 2020 populated trial](bc-ar-2020.md) covers original revisions, protected chart imports, long text and reporting. The [recovery checks](replay-and-recovery.md#current-xml-restore-rehearsal) distinguish original XML, regenerated XML and full synthetic database restoration. The earlier Rourke 2009 pilot rehearsal and its CDS rehearsal ran in a separate profile (now retired in favour of the generic engine).

## Implementation review

The single-page adapter binds each view, class, parent table, typed column and supported action in trusted Java code. An installed package may narrow that contract. It cannot choose a new SQL identifier, supply an executable script or add a report template. Rendering uses the original Struts entry points, chart authorization, a Spring-managed transaction, a typed opening snapshot, a page assembler and the shared JSP. Reports use registered server templates. A save-and-print receipt acknowledges the exact new version even if a later rendering operation fails. Unsaved previews do not consume the editor. History requests verify the patient, version, release and read access.

If a previously loaded optional package is removed while CARLOS is running, an explicitly identified older revision can still open on its legacy route after the authorization and ledger checks. A reference to a native release prevents fallback. Required packages, unscoped requests, incomplete installations and unverifiable releases still fail visibly. The server logs a missing optional directory without logging chart identifiers.

The original CARLOS CHF calculator assigned F to the hidden sex input in a condition. At age 60 and creatinine 150 µmol/L this returned 33 for both sexes. The corrected handlers retain M and return 44 for the male fixture, retain F and return 33 for the female fixture, and leave missing or nonpositive input uncalculated. The published formula, year-based age approximation and cap are unchanged. Review earlier calculations clinically before relying on them. No historical values are rewritten.

On BC-AR 2007 and 2012, a zero EPDS response and a TWEAK answer of No are real answers. Clearing the last answer previously left a score of zero on an unanswered screen. The adapter now preserves zero for an explicit response, writes SQL NULL for an unanswered EPDS integer and clears the text total for unanswered TWEAK questions. Delete clears a selected screening radio on an editable form. Repeating a selection or undoing an edit preserves the imported total. Both the viewer and the report writer check invalid responses and a total that disagrees with a complete set of answers. The original revision remains unchanged. A summary recorded without all underlying responses cannot be fully verified.

On the Health Passport, the original prescription view lost the PRN flag and substituted zero for missing numeric doses. It also placed screenings in vaccine slots. The new draft uses the authorized, ordered drug query with nullable bounds, shows missing-dose warnings and preserves recorded text. It checks each prevention type against the installed catalogue, including legacy aliases. Unclassified entries require review. A long prefilled text value shows a warning and is preserved as long as it is untouched. An edited value must fit the original entry limit.

A [Health Passport recheck](evidence/historical-2026.08.json) on `df601d53d4` passed 42 browser checks with 259 controls each, six ledger-linked saves and eight two-page PDF checks on six synthetic charts. Both opening pages matched stock CARLOS at full height and at 1280 by 960. Long directions and a second-page PRN entry without a frequency printed in full. The trial retained 265 original OSCAR fields and 2,153 prescription and prevention cells. The launch route reopened the last visited page. Four failed Tomcat root favicon requests were unrelated to the form.

The CHF entry checks now refuse changed nonblank creatinine values outside the original two- or three-digit format, zero values and a change that silently inherits a previous eGFR. An explicit manual estimate and a blank remain distinct. Undoing an edit restores the original creatinine and eGFR pair, including a manual estimate. The six combinations of three visits and the two recognized sex codes were tested in Chromium.

PSA on the 2007 and 2010 orders and vitamin D on the 2010 order require an explicit payment choice when requested. Presets and prenatal handoffs leave the declaration to the clinician. Conflicting insured and patient-paid marks block printing until reviewed. Applying either choice automatically would make a patient-specific declaration. Existing saved answers still load. Confirm each payment option manually during acceptance testing.

New 2010 lab requisitions check the male or female box only for a recognized chart code. Existing markers are retained. Review an unverifiable marker on screen. A direct contradiction within a revision blocks modular PDF output. On 2007 and 2010 records, missing split birth-date fields can be supplied from the same saved birth date for printing. Conflicting dates require review. The original JSP entry path warns on uncertain stored values. For BC WCB, the editor and chart recheck now normalize a single-digit month or day to a valid ISO date without changing the saved form.

The original CARLOS lab preset parser missed 209 expected selections on 47 of 55 shortcuts. The compatibility adapter accepts the approved historical checkbox encodings and preserves saved orders. An ambiguous Fatigue field and an invalid AHEf test mapping produce explicit warnings. No disputed order is selected automatically. Ontario migration V1.0.59.101 adds ten missing nullable fields to the 2007 table. It preserves historical orders. The release mapping copies all ten when present and leaves missing fields unknown. A previous deletion or omission cannot be recovered without the original source.

The original lab implementation passed 55 shortcut and three primary-route trials. The missing fields failed to persist before the migration. Afterward they all reopened. A populated print displayed its four test marks and a blank print displayed none. Real P4 copy and P7 comparison passed for both a 121-column OSCAR 19 source and a 131-column patched source. The BC contract is unchanged. Use matching releases of the schema, application and import maps throughout an import. Do not switch manifests in the middle of a conversion. Repeat these checks with the configurable lab adapter before deployment.

Both 36-month head circumference JPEGs in the original checkout were corrupt. The replacements match the last intact CARLOS files before commit c47ba476d82 and the originals in OSCAR EMR 19.5036 byte for byte. All 51 raster images under the form assets directory decoded. Verify actual graph data separately from image decoding.

See the [native forms stored-records verification procedure](../../scripts/native-forms-check/README.md) for the full backup, receipt verification, independent data checks and the limits of older XML files.

## Validation and release gates

The [offline validation results](evidence/hl7-2026.08.json) cover the 61 primary Questionnaires, six alternate presentations and two StructureDefinitions. They include the separate Rourke 2009 pilot. The validator ran 69 R4 checks, 67 SDC Advanced Rendering checks and 67 explicit [CARLOS v1](standards.md#carlos-specification-v1) checks. All 203 completed without errors or fatal findings. The 403 warnings concern 202 missing narratives and 201 language tags that could not be verified offline. The 1,456 informational messages include local codes, content types, SDC slicing and one successful validation message. The 135 checks shared with the previous run had identical diagnostics.

Use [the tested general packages](https://github.com/carlos-emr/carlos-forms/tree/91456a4c82d50e72df1510c2b43bac44818415e5) and [the tested Rourke packages](https://github.com/carlos-emr/carlos-forms-rourke/tree/6eaf92d4b97bdfc32ecc1fd0df931f6353db48a2) installed via format-1 `authoring/grants.json` into a generation `policy.json`. HL7 defines the SDC rendering-critical marker. CARLOS defines the layout extension. Conformance checks cannot establish a clinical interpretation or visual equivalence. Keep each prior release under its original digest.

Do not remove a legacy handler until the new one covers its actual entry points, implicit defaults, interactions, calculations, growth or medication data, specialist lookups, help, all print paths, history and retries. The verification must include the original screen, persisted SQL values, reopening on the candidate, and a rollback with any old windows still open. Keep a blocked route on its original implementation. Missing required releases and incompatible historical data must produce a visible error. Complete both provincial restore rehearsals, independent clinical sign-off, review resolution and CI before merging.
