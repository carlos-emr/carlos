# CARLOS EMR · Beta11 testing of repeated lab results, prescriptions, phone searches, signed notes and measurement saves

15 December 2026 · [Tracking issue #7277](https://github.com/carlos-emr/carlos/issues/7277) · [PR #7293](https://github.com/carlos-emr/carlos/pull/7293) · [500 results](issue-7277/follow/results.csv) · [Reopened lab reports and OSCAR comparisons](issue-7277/follow/lab-controls.csv) · [Validation messages](issue-7277/follow/validation-copy.csv)

**Prioritize incorrect collection times and incomplete lab comments.** CARLOS put a next-day result under the previous morning's timestamp in 20 reports. Comments changed in 36 reports. Six had both symptoms, leaving 50 distinct cases for review. All 120 saved lab reports reopened with HTTP 200. The discrepancies were visible again on a second login.

## Defect tickets

| Ticket | Priority | Reproduction and retest scope |
|---|---|---|
| [#7302](https://github.com/carlos-emr/carlos/issues/7302) | High | [Collection times](#a-next-day-results-display-the-first-time) for repeated CML and GDML tests, with MDS as the control |
| [#7303](https://github.com/carlos-emr/carlos/issues/7303) | High | [Literal punctuation in manual lab notes](#b-clinical-notation-changes-on-reopening) across all three formats and four row layouts |
| [#7304](https://github.com/carlos-emr/carlos/issues/7304) | Low | [Visible list tags](#c-visible-markup-in-a-measurement-warning) in the five separate Add All diagnostics |

## What was counted

| Completed browser workflow | Cases | Passed | Review |
|---|---:|---:|---:|
| Rewrite a prescription and save it | 120 | 120 | 0 |
| Search a household roster after changing cell numbers | 120 | 120 | 0 |
| Read, collapse and expand a signed encounter with Markdown enabled | 80 | 80 | 0 |
| Save two lab results and inspect the stored message and viewer | 120 | 70 | 50 |
| Save two measurements, correcting any oversized comments | 60 | 60 | 0 |
| **Total** | **500** | **450** | **50** |

These are parameterized Playwright cases. Each has a stable ID, its own inputs and expected outcome, and one recorded verdict across the whole operation. The [ledger](../../scripts/exploratory/scale/follow/ledger.js) requires exactly one result for each planned ID. It rejects duplicate, missing, unknown and inconsistent results. Preparation, pilots, separate diagnostic checks, the second look at 120 reports and 15 OSCAR controls contribute zero to the total. The [previous expansion](beta11-scale-7277.md) counted 3,108 cases. PR #7293 now adds 3,608 to the 1,950 in its parent, for 5,558 across the stack.

## Coverage audit

Tested [CARLOS main at 44efa2e3159](https://github.com/carlos-emr/carlos/commit/44efa2e31597663769ee6704e8d1003e469b00db) against the change history from [beta10](https://github.com/carlos-emr/carlos/commit/e82bfe3876f40800581c57d28b88adc8f1498d55). The branch contains QA code only. This is targeted coverage of changed workflows and their downstream effects. It does not claim full coverage of every changed file.

| Area and relevant commits | Existing checks reviewed | Added behavior |
|---|---|---|
| Rx, 0329612123b and f7ca16f1169 | rx-strength-quantity, rx-prescription-lifecycle and the earlier rx-monitoring work | Replace an existing 17-day quantity on a new card. Cross four dose forms with six hourly intervals and five durations around day and week boundaries. Count scheduled administrations strictly before the end, then round the total quantity up once. Check the response, edited fields and one persisted prescription with the new directions. |
| Patient search, 1c267bd159a and f66047a6f38 | patient-search-modes, phone-numbers and the earlier patient-lookup work | Change 20 cell numbers through the editor on 80 charts. In ten households, search the old, replacement, shared and partial numbers under active, inactive and all filters. Compare exact, deduplicated chart IDs with an independent contact list. Query formats include country and international prefixes, punctuation and labels. |
| Encounter, 16be631fe97 and 9fc3305e9a2 | note-format-toolbar, chart pagination, NoteMarkdown unit tests and earlier selection checks | Read 16 synthetic clinical fragments under five formatting contexts from saved signed notes. Check signs, measurements, bracketed text, links, headings, emphasis and the original editor source before and after collapse and expand. Visible whitespace is normalized. This does not exercise signing. |
| Manual lab, 18acd0d6528, cc9de630b4d and 04efc628c5d | lab-manual-entry-cumulative, lab-qualified-results and the [single-note checks](beta11-extended-7277.md) | Cross three formats with ten note examples and four layouts. Keep two rows, delete the first draft, delete a middle draft or repeat a code on the next day. Vary final and preliminary status, comment placement, flags and units. Check the raw message and each displayed comment within its own result. |
| Add All, 04efc628c5d and c774069edf7 | measurement-validation, measurement-group-entry, omd-entry and omd-comments | Twelve profiles on each of ASTH, COPD, chf, diab2 and hyptension. Pair different readings at 23:55 and 00:05 across month end. Use 254, 255, 256, 512 and 1,024 characters, French, symbols and newlines. Cover overflows on the first, second and both rows. Verify retained input, zero partial writes, correction in the same popup, one note, two readings, exact comments and times and the refreshed chart. |

## Reproduction and triage

### A. Next-day results display the first time

1. Use Create Lab with CML, request time 2026-09-18 07:35, a unique accession and a synthetic patient. Add two final results with the same name and code 7941. Enter 4.25 mg/L at 2026-09-18 08:05 and 2.75 mg/L at 2026-09-19 00:15. Set flags A and N, with a reference interval of 1 to 4. Give each its own note.
2. Submit, open the full result, then check the time next to each value. Repeat with GDML and MDS. See IDs ending in `repeat-routine` in the [raw time and viewer comparison](issue-7277/follow/lab-controls.csv).
3. The second value should keep the date and time entered for it throughout storage and display. If a format permits only a shared time, warn and keep an editable draft before saving conflicting times.

| CARLOS format | Saved HL7 | Display of the second result | Mismatched times |
|---|---|---|---:|
| CML | Shared order time. Second OBX-14 has 20260919001500 | Sep 18 at 08:05 | 10/10 repeats |
| GDML | One order from the first test. Both OBX-14 fields empty | Sep 18 at 08:05 | 10/10 repeats |
| MDS | A separate OBR-7 for each result | Sep 19 at 00:15 | 0/10 repeats |

The [CML viewer handler](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/CMLHandler.java#L142-L144) reads OBR-7 for every observation. The [GDML generator](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/lab/ca/all/util/GDMLLabHL7Generator.java#L184-L200) takes the first date and [leaves OBX-14 empty](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/lab/ca/all/util/GDMLLabHL7Generator.java#L279-L297). The [GDML parser](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/GDMLHandler.java#L207-L212) intentionally falls back to order time if the result time is absent. The manual form accepts both times without warning. This can reverse the apparent timing of a trend. Test the saved message as well as the viewer when fixing it.

### B. Clinical notation changes on reopening

Use the same form, assigning a test note to one result and a distinct control note to the other. Start with two different codes at the same time to isolate comment loss. Repeat after deleting draft rows and on a next-day repeat. The viewer should reproduce the complete text next to the correct result.

| Entered text in a note | Reopened result | Cases |
|---|---|---:|
| `Review Count 4.5 x 10^9 per L today` | Ends at `10` in all three formats | 12 |
| `Review Lying 120/80 &#124; Standing 115/72 today` | Ends at `120/80` in all three formats | 12 |
| `Review Sample drawn ~ 3 hours after meal today` | Ends at `drawn` in CML and MDS | 8 |
| Same approximate time | GDML keeps both phrases and drops the approximation sign | 4 |

The original text is present in the raw bytes. [CML](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/lab/ca/all/util/CMLLabHL7Generator.java#L205-L208), [GDML](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/lab/ca/all/util/GDMLLabHL7Generator.java#L305-L308) and [MDS](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/lab/ca/all/util/MDSLabHL7Generator.java#L364-L367) append free text directly into the notes segment. HL7 interprets the characters as component, field and repetition delimiters. [GDML's shared comment helper](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/MessageHandler.java#L140-L145) joins repetitions. Reading actual HL7 structure is expected. The defect is losing literal keyboard input during manual entry. Verify delimiter escaping and decoding across the whole round trip. This extends finding 10 in #7277. It is distinct from the multiline failure in [#7295](https://github.com/carlos-emr/carlos/issues/7295).

### Comparison with 2026 OSCAR 19 and attribution

Used [stable b425be066fa from 13 June 2026](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/) with the [previously documented build and dependency substitutions](intent-7277.md#reproduction). Matched five inputs per Lab Name choice. Three same-time controls passed. All 12 next-day repeats stored separate observation times but showed the first time twice. All nine delimiter examples truncated the note. OSCAR's SubmitLabByFormAction selects the CML handler for every lab choice and CMLHandler reads the order timestamp. These choices exercise one legacy implementation. CARLOS MDS preserves the timestamps, and CARLOS GDML keeps more of the approximation example.

The generators and the CML timestamp method predate beta11. GDML parsing changed since beta10. These results establish current impact without establishing that beta11 introduced the symptoms. Only these 15 lab scenarios were paired in this round. No downstream filing, treatment, transmission or real patient harm was tested.

### C. Visible markup in a measurement warning

Open Add All on any of the five flowsheets. Enter a valid reading and 256 characters in its comment. Save. The first warning visibly includes literal `<li>` and `</li>` around the sentence in [all five diagnostics](issue-7277/follow/validation-copy.csv). The [length check](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/pageUtil/EctMeasurementsController.java#L271-L275) uses [an HTML-wrapped message](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/resources/oscarResources_en.properties#L8024). [The popup](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/AddMeasurementData.jsp#L190-L198) creates its own list item and sets its text. Supply a plain-text message for the popup. Rejection above 255 is intentional. The 60 save cases checked the limit, validation feedback, retry and clinical writes. The copy check is a separate cosmetic finding.

For #7304, the OSCAR 19 comparison is source-only. The [legacy action](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/src/main/java/oscar/oscarEncounter/oscarMeasurements/pageUtil/EctMeasurementsAction.java) checks the reading value's length. Its [popup](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/src/main/webapp/oscarEncounter/oscarMeasurements/AddMeasurementData.jsp) appends the returned message directly. An equivalent OSCAR comment warning was not exercised in the browser.

## Replay on disposable demos

Use Node 24, Chromium, the harness dependencies and the [Ontario test configuration](beta11-exploration-7277.md) for the beta11 WAR. This run used the existing Ubuntu 26.04 CARLOS container with MariaDB 11.8.8 and the synthetic provider 999998. Configure the normal Playwright login and loopback MySQL settings for database `carlos`. Start the normal app on port 19081 and a second copy of the same WAR on 19082 against the same demo database with `encounter.render_markdown=true` and formatting enabled for the provider. Use English and America/Toronto. No billing setup is needed.

Use fresh fixtures. IDs 751000–751119, 751200–751299, 751400–751479 and 751600–751659 must be free, as must lab accessions FR72770001–FR72770120. Use a database without other matches to the synthetic phone prefixes. The scripts write records and leave them for inspection. Restore a disposable snapshot before a full rerun.

```bash
export BASE_URL=http://127.0.0.1:19081/carlos
export QA_7277_DISPOSABLE=yes QA_7277_SCALE=yes QA_7277_FOLLOW=yes
suite=scripts/exploratory/scale/follow
out=/tmp/qa-7277-follow
bash "$suite/run.sh" "$out"
```

Use a new output directory. The runner sets up the charts, performs the edits, saves the readings and reports, then exports results.csv. The expected exit for this build is 1 with 50 review rows. Exit 0 means all matched. Treat a missing or incomplete CSV, assertions or exit 2 as a run problem. For a single module on prepared fixtures, use `SCALE_CASE` to select IDs and omit `SCALE_SEED`. Do not submit an already saved fixture a second time.

The lab ledger compares the saved count, indexed accession, two raw observation arrays, HTTP status, displayed accession, per-result checks and absence of the deleted comment. Each raw array records value, unit, flag, status and note text. Each displayed array records the unit/flag match, time match and text. The raw extractor rejoins bytes following the NTE prefix to detect the original keyboard input, including an unescaped pipe. It is not a general HL7 parser or a conformance test. The second CSV contains the actual result tables and both timestamp fields.

For the optional comparisons, provision a separate local OSCAR Ontario demo using the [OSCAR build instructions](intent-7277.md#reproduction). Import OscarON19.sql and patch19.sql into schema `oscarfollow` on MySQL 5.7 container `pay19db`, point the OSCAR app at that schema and provide a writable `/var/lib/OscarDocument/oscar/document`. Use the documented demo login settings and port 19083. Run after the primary suite. The message diagnostic returns 1 when the visible copy differs. The comparison CSV includes all CARLOS reopens and only the 15 selected OSCAR reports.

```bash
export QA_7277_PAIRED=yes
QA_7277_OSCAR19=no node "$suite/lab-controls.js" > "$out/reopened.jsonl"
QA_7277_OSCAR19=yes node "$suite/lab-controls.js" > "$out/oscar.jsonl"
node "$suite/evidence.js" labs "$out/reopened.jsonl" "$out/oscar.jsonl" "$out/labs.jsonl" > "$out/lab-controls.csv"
node "$suite/validation-copy.js" > "$out/copy.jsonl"
node "$suite/evidence.js" copy "$out/copy.jsonl" > "$out/validation-copy.csv"
node --test scripts/playwright-suite-manifest.test.js scripts/exploratory/scale/{ledger.test,paired/compare.test,follow/ledger.test}.js
```

### Execution notes

- The individual modules ran in batches. The wrapper assembles those same entry points for a fresh database. All 95 offline tests passed. No application files or default suite registrations changed.
- Discarded a phone run where tabs shared a named search popup. Reran the full roster with one tab and enforced one lane per login. Excluded initial setup attempts and pilot reports.
- One deleted-first-row GDML case timed out waiting for the draft to disappear before submission. A single retry on its unused accession passed. The cause remains unconfirmed. The OSCAR comparison initially lacked its document directory. After creating it and verifying no saved report, all 15 controls completed.
- Kept one completed outcome per ID across the batches. The evidence exporter checks that each CARLOS report has the same observation-level result after reopening. Outputs contain only synthetic examples.
