# CARLOS EMR · Beta11 follow-up on long charts, recall lists and remittances

14 December 2026 · [Tracking issue #7277](https://github.com/carlos-emr/carlos/issues/7277) · [Parent PR #7278](https://github.com/carlos-emr/carlos/pull/7278) · [Case ledger](issue-7277/scale/results.csv) · [Post-settlement checks](issue-7277/scale/post-settlement.csv) · [Replay scripts](../../scripts/exploratory/scale/)

Replay one suite per disposable database. Each runner takes a database lock before setup and holds it through browser work and verification. A second runner exits without seeding. After interruption, restore the pre-run snapshot before starting a fresh full replay.

**Review historical screening eligibility first.** A future exclusion can mark an earlier PAP, mammogram or FOBT result ineligible. A separate FOBT rule also counts future colonoscopies. A date-boundary problem from the previous flowsheet investigation can silently substitute older observations in a limited list.

This run exercised the Ontario demo on [main at 44efa2e3159](https://github.com/carlos-emr/carlos/commit/44efa2e31597663769ee6704e8d1003e469b00db). The original follow-up used the [parent snapshot](https://github.com/carlos-emr/carlos/commit/36c07163070fd091259b9a87d4536359a861dee2) headed for release/2026.08. [The beta10 diff](https://github.com/carlos-emr/carlos/compare/e82bfe3876f40800581c57d28b88adc8f1498d55...44efa2e31597663769ee6704e8d1003e469b00db) guided the checks. This report covers the CARLOS run. See the [OSCAR 19 follow-up](beta11-paired-7293.md) for the paired checks and investigation of intent, and the [family month](family-month-7277.md) for the original outbound files.

## What grew

I counted one separately identified browser operation with an outcome. A traversal includes every page. A report includes its whole roster. Each pair in the earlier comparison counts once. I excluded setup, database rows, screenshots, script development runs, retries and repeated controls.

| Operation | New | Passed | Review |
| --- | ---: | ---: | ---: |
| Page through a complete measurement history | 360 | 360 | 0 |
| Archive two selected readings and check the refreshed chart and archive | 360 | 360 | 0 |
| Submit a dated prevention report with 12 patients | 480 | 300 | 180 |
| Check an older range, refilter with a limit, or preview mixed print styles | 96 | 58 | 38 |
| Import a weekly remittance, inspect its summary, or reconcile it | 12 | 12 | 0 |
| Open an invoice from the patient's history after reconciliation | 400 | 400 | 0 |
| Search for the same bill in Correction and inspect its explanation codes | 400 | 400 | 0 |
| Calculate a coronary score and verify the highlighted risk grid | 1,000 | 1,000 | 0 |
| **New operations** | **3,108** | **2,890** | **218** |

The 1,950-case comparison base comprises the [first 17](beta11-exploration-7277.md), [72 extended](beta11-extended-7277.md), [806 Ontario](ontario-7277.md), [315 rechecks](intent-7277.md), [188 paired workflows and 50 simulations](billing-pairs-7277.md), then [400 visits, 50 simulations, 45 reports, six post-export checks and one file comparison](family-month-7277.md). Some previous rechecks overlap. I retained them in the base and excluded the parent payment breakdowns and fee reference rows. Even counting both history steps as one, all three flowsheet steps as one, and each remittance week as one, 2,676 new scenarios exceed the base. The measure is exploratory case volume. Repository-wide coverage percentages, manifest entries and independent defects are different measures.

The ledger also contains 15 matched recall controls, bringing it to 3,123 rows. Four of the controls reproduced the two eligibility problems. The [95 checks after settlement](issue-7277/scale/post-settlement.csv) and the [next-day controls](issue-7277/scale/date-controls.csv) are separate.

## Historical report findings

[Report changes in #7199](https://github.com/carlos-emr/carlos/commit/18acd0d6528) adjusted how screening cutoffs and flu eligibility work. The existing boundary and recall scripts exercise individual cutoffs. The [new reports](../../scripts/exploratory/scale/recall.js) cross four programs, 12 different starting dates and ten report dates on each roster. Month ends, leap day, daylight-saving weekends, six-month grace periods and year transitions interact with refusals, repeated tests, exclusions, archived records, two flu codes and age eligibility.

Of 5,760 displayed classifications, 210 disagreed with the as-of model across 180 reports. Thirty FOBT reports had two incorrect badges. All 120 Flu reports agreed. I found both problematic conditions in beta10 source too. These are related behaviors exposed by retesting the changed area. I did not run a beta10 server or establish a new regression in beta11.

### Later exclusions hide earlier eligibility

Enter a valid screening on 15 January 2024. Add an active ineligible event (refused value 2) dated 29 February. Run the report through 28 February. The affected patient displays **Ineligible** and the last procedure is blank. A matched patient without that event and one with it archived both display **Up to date**. On or after 29 February the exclusion belongs in the result. The [matched script](../../scripts/exploratory/scale/recall-controls.js) tests all three dates. Compare fake chart 742311 with 742310 and 742312.

[PapReport](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/prevention/reports/PapReport.java#L91-L103), [MammogramReport](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/prevention/reports/MammogramReport.java#L93-L106) and [FOBTReport](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/prevention/reports/FOBTReport.java#L98-L112) construct a filtered history, then evaluate ineligibility on the full list. [FluReport](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/prevention/reports/FluReport.java#L95-L114) checks the filtered list. Across the three screening programs, 108 up-to-date results and **72 due results** changed to ineligible. The effect on mailed letters or actual care was outside the test.

[Pap screenshot](issue-7277/scale/control-PAP-before.png) · [Mammogram](issue-7277/scale/control-MAM-before.png) · [FOBT](issue-7277/scale/control-FOBT-before.png) · [Flu control](issue-7277/scale/control-Inf-before.png)

### FOBT also counts later colonoscopies

Compare 742321 with 742320 and 742322 in the [31 December 2024 report](issue-7277/scale/control-COLONOSCOPY-before.png). All three had an FOBT on 17 November. Only the patient with an active colonoscopy on **1 January 2025** is already ineligible. This experiment excludes any ineligible FOBT entry from these three histories. The other 30 discrepant badges in the wide run arise from this condition.

[The ten-year check](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/prevention/reports/FOBTReport.java#L249-L270) tests the lower bound only. Retest with the existing strict ten-year lower bound and an inclusive upper bound on the report day. For both findings, confirm whether any historical exception is intended before changing clinical policy. The controls use the report date as the end of the observation window.

## Measurement history and flowsheets

[Long histories in #6337](https://github.com/carlos-emr/carlos/commit/d9095af7e9d) affect paging, record identity and the downstream chart. Existing measurement-history and API checks cover a small deletion and a first page. I created 42,768 synthetic observations in 120 charts. Each had three of 12 measurement types. Sources included a second provider, different instructions, accented text, and observed times that disagreed with import order. Groups of tied observations straddled 50-row boundaries.

The [history runner](../../scripts/exploratory/scale/long-history.js) compared all cells, selectable IDs and paging controls across 1,032 pages in 360 histories of 52–199 readings. It then selected the first and last items of each final page and clicked Delete. I compared 720 archived originals, all 42,048 survivors and the refreshed first pages. No mismatch was found.

I followed a stratified sample of 32 patients into diabetes and heart failure [flowsheets](../../scripts/exploratory/scale/flowsheet.js). The checks included exact record identity and detection of archived IDs in hidden elements. Custom Print used different ranges, counts and full histories on the same preview. These checks used print media CSS in Chromium. PDF rendering and printers were outside scope.

**Impact of existing finding [19](ontario-7277.md#19-end-date-hides-observations-made-after-midnight).** All 32 older-range checks passed. In 20 of 32 limited lists, 50 expected readings were missing and 50 others appeared in their place. The displayed count still looked correct. In 18 of 32 previews a timed observation disappeared on the end date. Of the 32 previews, 30 had a date-range row.

The [screen filter](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf#L839-L853) applies the date cutoff before counting elements. [The print filter](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPrint.jsp#L722-L738) also compares a timestamp with the parsed end date. For chart 741000, filter through 10 September 2026 and request three entries. Each row drops the 12:45 reading and includes an older one. In preview use A1C through 14 March, BP last five and LDL all. One A1C reading is missing. Moving only the end dates one day forward restores the expected IDs. The control checks the new day is empty. Retest inclusion up to, but excluding, the start of the following local day.

## Four weeks of remittances

[Ontario billing changes](https://github.com/carlos-emr/carlos/commit/e4ffd7c628b) and [legacy payment work](https://github.com/carlos-emr/carlos/commit/1edc83d6ab4) affect the path after file generation. The RA import and replay tests exercise small batches. This run continued from the exact [exported family month](issue-7277/family-files.csv). The original practice had 400 visits on 360 charts, including 40 returns. The 356 HCP and 20 WCB accounts total $16,890.24. The 24 private bills add $520.80 and stay outside the remittances.

I generated local HR1/HR4/HR5/HR6/HR8 fixtures. Payments, refusals, adjustments, partial and above-billed amounts, and zero-dollar lines were deliberately synthetic. They test the existing application rules and do not model the Ministry's adjudication decisions. I uploaded each file through the UI, reconciled the stored rows, opened the provider summary, compared its service amounts and explanation codes and confirmed Settle. No file went to a payer.

| Week | Invoices | Lines | Submitted | Synthetic payment | Settled | Still submitted |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 1 | 94 | 119 | $4,230.95 | $2,935.96 | 63 | 31 |
| 2 | 94 | 115 | $4,214.52 | $3,058.62 | 62 | 32 |
| 3 | 94 | 117 | $4,222.21 | $2,828.07 | 61 | 33 |
| 4 | 94 | 117 | $4,222.56 | $3,010.95 | 63 | 31 |
| **Total** | **376** | **468** | **$16,890.24** | **$11,833.60** | **249** | **127** |

- [Settlement](../../scripts/exploratory/scale/remittance.js) followed [the service](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OnRaSettlementService.java#L111-L143) and [DAO rules](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/commn/dao/RaDetailDaoImpl.java#L185-L216). Blank, I2 and 55 did not block settlement in these fixtures. AD or A2 held the account, including 32 mixed accounts with one paid, unflagged line. A settled header can coexist with unchanged item flags.
- [History and invoice](../../scripts/exploratory/scale/invoice-follow.js) matched the patient, provider, date, payer, service codes, units, fees, diagnosis, status, private balance and Unbill availability. I checked related invoices on return visits and opened each invoice in its own popup.
- [Correction](../../scripts/exploratory/scale/correction.js) searched by claim number for all 376 remitted accounts and invoice number for the 24 private controls. Each form matched the intended account, services, explanation list and payment section. The local dictionary lacks AD and A2. All 142 such lines on 127 bills retained their codes and used the implemented “Unknown” fallback. I2 and 55 displayed their local descriptions. This is a data limitation. No correction was saved.
- Rerunning the parent reports produced 45 matching views and 50 simulations with zero eligible lines. The monthly Unsettled view listed 127 and Billed listed the 24 private accounts. Flu showed 16 invoices totaling $627.20. Both Unbilled and OB were empty.

## Calculator consistency

[The new chart calculator menu](https://github.com/carlos-emr/carlos/commit/5cc14fe6391) already has opening, keyboard, invalid input, diabetes override and paste coverage. The [additional grid](../../scripts/exploratory/scale/coronary.js) used the linked calculator directly. It exercises 500 paired input changes across the nine adjacent age boundaries plus the range endpoints, both sexes and every pressure and total-cholesterol combination. Other factors rotate between pairs. The existing fixed test vectors are excluded. All 1,000 calculations agreed with the pinned points, level, percentage, active cells and colour. The same browser form was reused to expose stale selection.

An initial check used a uniform 10% threshold for moderate risk. At 12 points for men, 38 cases showed **LOW, 10%**. The [existing harness](../../scripts/gap-clinical-calculators-coronary-playwright-checks.js) explicitly uses 13 points and [the application](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/webapp/WEB-INF/jsp/encounter/calculators/CoronaryArteryDiseaseRiskPrediction.jsp#L369-L390) uses that same threshold. I corrected the expected band and reran the entire grid. Clinical appropriateness of that rule still needs a clinical owner. This check establishes software consistency only.

## Replay on a disposable Ontario installation

Use Node 24 with the repository's Playwright dependencies, Chromium, a loopback database and the [same demo login and build settings](intent-7277.md#reproduction). This run used the installed beta11 WAR, a local Tomcat and a synthetic Ontario database. It exercised no production endpoint, real patient, external payer, package installation or upgrade.

1. On CARLOS complete the [family-month setup and local generation](family-month-7277.md#reproduce-on-disposable-demos). Stop before any remittance. Confirm provider 727727, 376 submitted accounts, 24 private ones and 492 service lines in all. Take a disposable snapshot. Leave provider 741900 and patient ranges 741000–741119, 742000–742239 and 742310–742322 free.
2. Set the harness environment locally. The runner requires the exact demo URL and loopback SQL. It creates data, archives readings, imports synthetic files and settles invoices. It leaves that data for review. Restore the snapshot before repeating the write paths. Keep credentials and raw logs out of source control.
3. From the repository root use the following commands. These checks are opt-in because they need an exported month and change its state.

```sh
export BASE_URL=http://127.0.0.1:19081/carlos
export QA_7277_DISPOSABLE=yes QA_7277_SCALE=yes QA_7277_FAMILY_MONTH=yes
export QA_7277_OSCAR19=no
suite=scripts/exploratory/scale
node --test "$suite/ledger.test.js"
node "$suite/run.js" ../beta11-scale-results
```

The output directory must be new. Each module writes JSON Lines. The runner exports a sorted CSV after checking every ID. Exit 0 means all matched, 1 means at least one expectation failed and 2 indicates incomplete execution. A full reproduction of these findings should return 1. This investigation ran the modules in stages and used the same [ledger validator](../../scripts/exploratory/scale/ledger.js). The wrapper collects them into one command for the next clean snapshot.

Use SCALE_LANES from 1 through 4. The remittance and calculator sequences use one lane to preserve order. For a single module on a seeded installation, SCALE_PLAN=yes lists task IDs and SCALE_CASE accepts a regular expression. Avoid the seed, import and settlement switches when rerunning read-only checks. The archive action is destructive even without a seed switch. Only replay it on fresh synthetic histories. A partial attempt needs a separate results file. Discard its incomplete task before merging a complete retry, with a note in the run log. The validator rejects duplicate results.

### Additional controls after the run

```sh
out=../beta11-scale-results
SCALE_LANES=1 SCALE_NEXT_DAY=yes SCALE_CASE='^sheet-74100[024]$' \
  node "$suite/flowsheet.js" > "$out/gap.jsonl"
node "$suite/ledger.js" --date-controls "$out/gap.jsonl" > "$out/date-controls.csv"
SCALE_LANES=1 SCALE_CASE='-before$' SCALE_EVIDENCE_DIR="$out/screens" \
  node "$suite/recall-controls.js" > "$out/recheck.jsonl"
# Four of these five screenshots capture a failing expectation.
export MONTH_WEEKS=4 MONTH_AFTER_FILE=no
node scripts/exploratory/family-month-center.js > "$out/center.jsonl"
node scripts/exploratory/family-month-report.js > "$out/simulation.jsonl"
node "$suite/post-settlement.js" "$out/center.jsonl" "$out/simulation.jsonl" > "$out/post-settlement.csv"
```

### Failure accounting

- The first remittance pilot reversed the header field counts. The records field counts HR4 accounts and the claims field counts HR5 lines. I verified service-level matches before settlement and reused the same imported file. Invoice pilots also established that displayed health numbers include a version, the history list can reorder service codes and the private balance uses currency formatting. The final assertions preserve service identity, multiplicity and invoice-line order.
- A pilot selected XML examples inside comments. The saved checks use active diabetes rows and the active heart failure creatinine row. A pilot selector for the correction error table was also corrected. The reported outcomes come from the complete runs with those test assumptions corrected.
- Sheet 741056, with 591 active observations, timed out during the second filter at the original 30-second navigation limit while other checks were running. I repeated that chart in isolation with a 120-second navigation budget. The three-step retry took 65.9 seconds and its first range matched the original. I kept one complete attempt. The timeout is a performance observation under load and was excluded from the functional failure count.
- The [ledger tests](../../scripts/exploratory/scale/ledger.test.js) check uniqueness, missing or misreported results, calendar arithmetic, history page layout, calculator pairs, male risk boundaries and CSV ordering. The standard Playwright manifest tests passed. The standard manifest is unchanged.
