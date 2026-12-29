# CARLOS EMR · Beta11 appointment, patient identity, prescribing, calculator and eForm tests

15 December 2026 · [Tracker #7277](https://github.com/carlos-emr/carlos/issues/7277) · [PR #7293](https://github.com/carlos-emr/carlos/pull/7293) · [600 results](issue-7277/round/results.csv) · [200 OSCAR 19 comparisons](issue-7277/round/comparison.csv) · [Playwright scripts](../../scripts/exploratory/scale/round)

**514 cases passed and 86 need review.** The most concerning results involve patient identity. With a missing birth date the master record could display 126 years. With an impossible date the prescription header could display a different, plausible birthday. The tests used synthetic records and established display behavior only.

| Browser operation | Cases | Passed | Review | Follow-up |
|---|---:|---:|---:|---|
| Create recurring appointments with potential conflicts | 160 | 160 | 0 | All 60 blocked series left the original booking intact |
| Read age on three patient screens | 90 | 33 | 57 | [#7305](https://github.com/carlos-emr/carlos/issues/7305) · High, partial-date policy needs confirmation |
| Check the date of birth in prescribing | 30 | 17 | 13 | [#7306](https://github.com/carlos-emr/carlos/issues/7306) · High, numeric rollover |
| Refresh the open renal dosing panel | 120 | 120 | 0 | Included 40 unusable inputs and subsequent recovery |
| Change an existing fracture calculation | 80 | 64 | 16 | [#6946](https://github.com/carlos-emr/carlos/issues/6946) · W3B-D06-08, heading only |
| Edit, save and reopen two copies of an eForm | 120 | 120 | 0 | Original field values preserved |
| **Total** | **600** | **514** | **86** | **Two new tickets and one known issue** |

## Reproduction and assessment

For the birth-date checks, use the [fixture and routes](../../scripts/exploratory/scale/round/birth.js) on a fresh Ontario demo as described below. SQL supplies the three stored components before opening the screens. These cases represent existing records, including legacy values. They do not establish which values can be entered through registration. Each visit checks the stored inputs, HTTP status, synthetic patient and displayed age or DOB. Ages below are as of 15 December 2026 in Toronto.

| Synthetic chart | Stored components | Master record | Classic eChart tooltip | Consultation requests | Prescribing DOB |
|---|---|---|---|---|---|
| 751860 | 2000-02-29 | 26 years | 26 years | 26 | Feb 29, 2000 |
| 751861 | 2001-02-29 | 25 years | 25 years | 25 | Mar 1, 2001 |
| 751862 | All SQL NULL | 126 years | Blank | 126 | Blank |
| 751863 | 0000-00-00 | 2024 years | 2024 years | 2026 | Nov 30, 0002 |
| 751871 | 1980-00-21 | 46 years | 46 years | 46 | Dec 21, 1979 |
| 751876 | 1991-04-31 | 35 years | 35 years | 35 | May 1, 1991 |

### Age in the master record, eChart and consultations

Open each patient's master record, hover over DOB in classic eChart and compare with the consultation list. On 751863 even the two implausible ages disagree. Of the 57 cases flagged under [#7305](https://github.com/carlos-emr/carlos/issues/7305), 20 came from the master record, 17 from eChart and 20 from consultations.

[Demographic](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/commn/model/Demographic.java#L1451-L1483) explicitly defaults missing components to [1900, 01 and 01](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/commn/model/Demographic.java#L64-L66). The [master record](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/MasterRecordViewModelAssembler.java#L122-L125) calculates age through a [lenient calendar](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/PMmodule/utility/Utility.java#L691-L699). [eChart](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/encounter/display/EchartHeaderViewModelAssembler.java#L166-L178) suppresses blank years but accepts zero. The [consultation page](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/DisplayDemographicConsultationRequests.jsp#L221) uses [component arithmetic](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/util/UtilDateUtilities.java#L225-L243).

The tests propose blank or explicit unknown for dates that cannot yield a precise age. Defaulting partial dates is deliberate in the model. Product review should decide whether to label a partial age as an estimate. Fully absent or impossible dates should never yield an unqualified age. The ten valid profiles, including leap day, unpadded components and year boundaries, passed on all four screens.

### Birth date in prescribing

Open prescribing for 751861 and compare the date beside the pharmacy information with the stored components. Repeat with 751871 to exercise a change of year. [Demographic.getBirthDay](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/commn/model/Demographic.java#L1728-L1743) materializes a lenient GregorianCalendar, [RxPatientData](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPatientData.java#L160-L164) returns the normalized Date and [TopLinks2](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/webapp/WEB-INF/jsp/rx/TopLinks2.jspf#L123-L124) formats it. No policy was found authorizing a replacement birthday. [Strict validation already exists for renal inputs](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/prescript/util/RenalDosingInput.java#L89-L100).

Retest [#7306](https://github.com/carlos-emr/carlos/issues/7306) with all 13 numeric rollovers and the seven incomplete profiles that already displayed blank. Verify that invalid or absent DOB remains unknown while valid values still render. This check covered the header. Printing and issuing prescriptions were outside its scope.

### Fracture calculator heading

Open Osteoporotic Fracture, calculate for male age 86 with T-score 0, then change to female age 50 with T-score `< -2.5` and calculate again. The highlighted 13.9% appears under `<-5`. Compare [the selector](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/webapp/WEB-INF/jsp/encounter/calculators/OsteoporoticFracture.jsp#L444-L450) with [the hard-coded table heading](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/webapp/WEB-INF/jsp/encounter/calculators/OsteoporoticFracture.jsp#L489-L494). This is the existing [#6946 item W3B-D06-08](https://github.com/carlos-emr/carlos/issues/6946). It affected both sexes in all eight bands for that column. All 80 numerical results and highlights agreed with the pinned application table. The test makes no independent clinical assessment of that table.

## Matched controls

The [June 13, 2026 OSCAR 19 source](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/) ran separately with the same 30 birth profiles and 80 calculator transitions. The [comparison](issue-7277/round/comparison.csv) preserves both readings, including HTTP failures. It compares patient and status plus age or DOB, or the selected score, heading, cell and probability. Whitespace and capitalization are normalized for comparison. Agreement can include the same defect.

| Operation | Same | Different | OSCAR HTTP 500 |
|---|---:|---:|---:|
| Master record | 25 | 5 | 0 |
| Classic eChart | 23 | 0 | 7 |
| Consultation requests | 30 | 0 | 0 |
| Prescribing | 23 | 0 | 7 |
| Calculator | 80 | 0 | 0 |
| **Total** | **181** | **5** | **14** |

The [OSCAR master page](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/src/main/webapp/demographic/demographiceditdemographic.jsp) showed 0 years for three absent or empty year cases and two zero year cases. CARLOS showed 126 years three times, 2024 once and 2025 once. OSCAR reproduced all 13 Rx rollovers and all 16 heading discrepancies. Seven missing-component records failed to open on each of two OSCAR screens. CARLOS opened all of them. Those 14 unavailable controls cannot establish display parity. No other modules were replayed on OSCAR in this round.

## Coverage against the beta10 change history

The application was [main at 44efa2e3159](https://github.com/carlos-emr/carlos/commit/44efa2e31597663769ee6704e8d1003e469b00db). The [delta from beta10](https://github.com/carlos-emr/carlos/compare/e82bfe3876f40800581c57d28b88adc8f1498d55...44efa2e31597663769ee6704e8d1003e469b00db) guided selection of changed and related behavior. There was no direct beta10 replay to date the introduction of a defect.

| Related changes | Nearby checks already in the harness | New behavior exercised |
|---|---|---|
| Clinic-wide conflicts and status handling, 183fcf98087, cdfe1d87c12 and db99af9ab8d | appointment-recurrence and calendar-recurrence | [160 series](../../scripts/exploratory/scale/round/repeats.js) cross two repeat rules, ten block statuses and eight time windows. Repeat every other day past a null-program block or weekly up to a program 17 block in a clinic without program scoping. Cover adjacent minutes, both endpoints, inside, spanning, exact and off-cycle. Verify case-sensitive C-prefix and exact D exclusions, null and empty statuses, stored dates, copied fields and the untouched block. The calendar jumps to the target month, then a browser click selects the day. The 100 accepted series each created three bookings, leaving 460 patient appointments including originals. |
| Master record, chart header and imported dates, c5b529a6660, 05274114a0e, 3d376c1b7ec and 1b6524bf991 | Screen-specific chart display and growth-chart checks | [30 profiles across four screens](../../scripts/exploratory/scale/round/birth.js) use the same synthetic patient for all four observations. Verify the calendar date by round trip and calculate age independently, including leap centuries and blank versus null components. |
| Clinical workflow and prescribing changes, 18acd0d6528 and 0329612123b | rx-renal-input-matrix and renal-correction | [120 live refreshes](../../scripts/exploratory/scale/round/renal.js) on ten charts, both sexes aged 18, 39, 62, 78 and 95. Stage CIPRO 500MG once per chart. Supply 12 successive weight and creatinine pairs in SQL, refreshing the same open panel each time. Verify conversions, floored values at 4/5 and 30/31, stale highlight removal, unusable units, qualified values, refusal state and recovery. Verified 260 measurements including 20 setup rows, zero saved prescriptions. This covers measurements only. Lab precedence and clinical appropriateness were outside scope. |
| Calculator access and menu, 5cc14fe6391 and 16be631fe97 | clinical-calculators-playwright-checks | [80 edited calculations](../../scripts/exploratory/scale/round/fracture.js) cross two sexes, ages 50, 59, 64, 69, 74, 79, 84 and 85, and all five scores. Each starts with another sex, age band and score. Verify probability, average, six row values, the single selected cell, all seven highlighted cells and the header. The calculator opens directly. |
| Radio selection and eForm instance writes, b68a4b907c4 and 734491c2023 | eform-saved-render, eform-select-prefill and eform-subject-preservation | [120 two-save workflows](../../scripts/exploratory/scale/round/forms.js) cross Unknown → Yes, Yes → No and No → Unknown with clearing, amending, adding or moving content and ten clinical text variants. Check the subject, radio, checkbox, date, selection and notes, including Unicode, comparison signs and newlines. Reopen each copy and inspect both stored value sets. The runner suppresses window close to retain the test tab. An early pilot expected a successor link, which [the model reserves for PUT](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/commn/model/EFormData.java#L94-L96). The browser correctly retained 240 active copies. |

## Counting and verification

The [manifest and ledger](../../scripts/exploratory/scale/round/ledger.js) require one result per planned case. An individual assertion, setup, pilot, retry or OSCAR replay adds nothing to the total. The [offline tests](../../scripts/exploratory/scale/round/ledger.test.js) check for collisions with both previous expansion inventories, planned inputs and rejected incomplete or inconsistent evidence. The review count includes proposed safety expectations. It is not a count of independent defects.

Execution used batches of the five modules. A local disk-space warning prompted a second check of the saved eForm count and regeneration of both CSV files from the retained observations. The regenerated files were byte-identical. All 103 offline tests passed, including eight added here. These opt-in cases leave the standard Playwright suite manifest unchanged. After the [500-case run](beta11-follow-7277.md), PR #7293 adds 4,208 cases in total. With 1,950 in parent [#7278](https://github.com/carlos-emr/carlos/pull/7278), the stack contains 6,158.

## Replay

Use an isolated, disposable Ontario demo with no external integrations. The run used an Ubuntu 26.04 container, local Tomcat, MariaDB 11.8.8, Node 24, Chromium, English UI and Toronto time. Set the harness login (`TEST_USER`, `TEST_PASSWORD`, `TEST_PIN`), local SQL client settings (`MYSQL_HOST`, `MYSQL_USER`, `MYSQL_PASSWORD`, `MYSQL_DATABASE=carlos`) and Chromium path as needed. Use provider 999998, reason code 1, program scoping off and local DrugRef 1.0.2 at bae19b0127a with CIPRO 500MG. Keep provider 999998 free from 2029-01-01 through 2036-03-22. Reserve chart numbers 751300–751309, 751481–751599, 751700–751889 and 751890. The fixtures persist. Restore the demo snapshot before rerunning.

From the repository root with the Playwright dependencies installed, choose a new output directory and run in Bash.

```bash
d=scripts/exploratory/scale/round
out=/tmp/qa-7277-round
export BASE_URL=http://127.0.0.1:19081/carlos
export QA_7277_DISPOSABLE=yes QA_7277_SCALE=yes QA_7277_ROUND=yes
bash "$d/run.sh" "$out"
```

The [runner](../../scripts/exploratory/scale/round/run.sh) writes five JSONL files and `results.csv`. A complete ledger with review cases exits 1. Check errors and require the complete ledger before interpreting the result. The browser modules use exit 2 for incomplete execution. For just the DOB reproduction on a separate fresh snapshot, run `SCALE_SEED=yes node "$d/birth.js"` with the same settings.

For the optional [OSCAR replay](../../scripts/exploratory/scale/round/legacy.js), use the [build and dependency notes](intent-7277.md#reproduction) for JDK 8, Tomcat 9 and MySQL 5.7.44. Use a fresh UTF-8 Ontario database from `release/OscarON19.sql` and `release/patch19.sql` with **no patients**. Skip the earlier control SQL. Use Docker container `round19db`, database `oscarround`, a local MySQL client config at `/opt/demo/client.cnf` inside that container, program OSCAR, provider 999998 and the application at `http://127.0.0.1:19083/oscar`. Set `O19_USER`, `O19_PASSWORD` and `O19_PIN` for this demo. The script creates the synthetic patients and admissions. Run the comparison on the same calendar date.

```bash
QA_7277_OSCAR19=yes SCALE_SEED=yes node "$d/legacy.js" > "$out/oscar.jsonl"
node "$d/compare.js" "$out/oscar.jsonl" "$out"/{repeats,birth,renal,fracture,forms}.jsonl > "$out/comparison.csv"
```

For offline verification of the harness and evidence validators, run the following command.

```bash
node --test scripts/playwright-suite-manifest.test.js scripts/exploratory/scale/{ledger.test,paired/compare.test,follow/ledger.test,round/ledger.test}.js
```
