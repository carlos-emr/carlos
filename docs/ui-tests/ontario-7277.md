# CARLOS EMR · Ontario billing and flowsheet testing on beta11

14 December 2026 · [Issue #7277](https://github.com/carlos-emr/carlos/issues/7277) · [Draft PR #7278](https://github.com/carlos-emr/carlos/pull/7278) · [806-case ledger](issue-7277/ontario.csv) · [159 reference differences](issue-7277/ontario-reference-deltas.csv)

**Prioritize the lost referral, filtered clinical history and unwanted print comments for release retesting.** The billing simulation also returned Pass on incomplete claims. The team should decide which checks the simulation promises before treating it as a readiness check.

**[Follow-up with 2026 OSCAR 19 and intent review](intent-7277.md)** corrects the office-location expectation in #16 and qualifies the grouped verdicts in #17. The counts and ledger below describe the original run at 52f0df80180.

## Results

| New opt-in replay | Pass | Fail | What was compared |
|---|---:|---:|---|
| [ohip-catalog](../../scripts/exploratory/ohip-catalog.js) | 5 | 5 | Active Ontario demo data against archived Ministry documents |
| [ohip-simulation](../../scripts/exploratory/ohip-simulation.js) | 61 | 96 | Single stored claim variations, browser verdict and unchanged claim status |
| [ohip-required-fields](../../scripts/exploratory/ohip-required-fields.js) | 0 | 178 | §4.10 service groups, one required header field absent per group |
| [ohip-invoice](../../scripts/exploratory/ohip-invoice.js) | 5 | 23 | Typed services, Next, Back to Edit, review and saved claim |
| [ohip-remittance](../../scripts/exploratory/ohip-remittance.js) | 7 | 0 | Multi-line upload, signed details, database and Summary |
| **Billing** | **78** | **302** | **380 checks** |
| [omd-entry](../../scripts/exploratory/omd-entry.js) | 173 | 0 | Add All, 163 measurement rows, stored observation and Custom Print |
| [omd-rules](../../scripts/exploratory/omd-rules.js) | 154 | 0 | Thresholds and visibility in four views per reading |
| [omd-history](../../scripts/exploratory/omd-history.js) | 50 | 31 | History, dated filters, preview, overlapping exams and older values |
| [omd-comments](../../scripts/exploratory/omd-comments.js) | 6 | 12 | Last Only and a single selected result with comments on and off |
| **Flowsheets** | **383** | **43** | **426 checks** |
| **Total** | **461** | **345** | **806 checks, including 10 SQL/reference checks** |

These are final-run assertions grouped into eight triage items below. A failing assertion can be another variant of one behavior or a difference from an archived rule. Manual probes, setup retries, existing suites and the 74 manifest tests are excluded. The [first](beta11-exploration-7277.md) and [second](beta11-extended-7277.md) passes added a separate 89 cases.

## Scope and evidence

The [beta10 to main comparison](https://github.com/carlos-emr/carlos/compare/e82bfe3876f40800581c57d28b88adc8f1498d55...44efa2e31597663769ee6704e8d1003e469b00db) drove selection. In particular, 1c0a0c02be8, e4ffd7c628b and ac53d625886 touched Ontario claim, form and payment paths. 18acd0d6528 changed hypertension split-component logic. The template and print changes include 92400219f8a and 894462db573. I followed data into related views even where those lines were unchanged. The tested build was main 44efa2e3159. There was no live beta10 comparison to establish introduction dates and no release branch retest.

I exercised the browser interactively and captured the additional checks as Node replays. Existing simulation, RA and workflow helpers provide fixtures and navigation. The new cases extend the ordinary invoice path beyond the Hospital Billing shortcut, vary stored claim contents beyond basic simulation/report checks, and add a five-line remittance. They do not regenerate the offline outgoing-file suite. The OMD harness already covers basic NRTF entry, asthma choices, a legacy Yes value, partial BP and selected reopened readings. The new checks cover combined entry, precise history, legacy No, same-day cross-template values and chart/print agreement. The existing A1C print test uses midnight readings. The end-of-day tests add times within a date.

### Reference limits

- Ontario Ministry of Health, [Interface to Health Care Systems Technical Specifications v6.2](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/docs/billing/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf), April 1, 2023. See claims §§4.7, 4.9–4.11, 4.13–4.14, 4.16–4.17 and remittances §5.6. [Ministry PDF address](https://files.ontario.ca/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf).
- Ministry [Diagnostic Codes](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/docs/billing/external/diagnostic_codes.pdf), September 2021. [Publisher address recorded with the archive](https://www.health.gov.on.ca/en/pro/programs/ohip/claims_submission/diagnostic_codes.pdf). The GitHub documents matched the local blobs. Replays pin SHA-256 hashes before extracting tables.
- Direct publisher access returned HTTP 403 from this environment, including the [OntarioMD specification site](https://www.ontariomd.ca/emr-certification/emr-specifications). The flowsheet crosswalk uses public CARLOS references [#3892](https://github.com/carlos-emr/carlos/issues/3892), [#3893](https://github.com/carlos-emr/carlos/issues/3893) and [#3900](https://github.com/carlos-emr/carlos/pull/3900) and the [implemented templates](https://github.com/carlos-emr/carlos/tree/44efa2e31597663769ee6704e8d1003e469b00db/src/main/resources/oscar/encounter/oscarMeasurements/flowsheets). Only DE16.066 and DE16.098 have requirement identifiers traced here. The rest are application behavior checks. The original OntarioMD text, current effective fee schedule, local exceptions and current regulatory compliance remain unverified.

## Billing findings

### 14. Back to Edit drops the referring clinician

From a synthetic Master Record open Ontario Create Invoice. Enter A005A, referral 123456 and FAKE-QA, leave the referral checkbox unchecked, select OTN and manual review, and enter diagnoses 250, 401 and 493. Next shows the number. Back to Edit clears both referral fields. Change units to two, go forward and save. The saved header has a blank ref_num. A330A and the A007A control behave the same way. All three diagnoses, service, units, location, payer and manual flag survived. Direct-save controls retained referral numbers. Check BillingOnFormViewModelAssembler.java lines 499–517 where absent rfcheck selects defaults. Retest both the edited form and stored header.

### 15. Review does not show the selected service location

Select a specific location in ordinary Create Invoice and press Next. The hidden xml_slicode matches the selection but [the SLI Code cell is empty](issue-7277/sli.png) for HDS, HED, HIP, HOP, HRP, IHF, OFF, OTN, PDF and RTF. OFF, OTN and HED survived direct saves. BillingOnReviewViewModelAssembler.java line 301 extracts text after a pipe from a plain code. Show a readable location before confirmation.

### 16. Manual service entry and review miss expected warnings

The original six Clinic Visit observations are withdrawn as evidence of a missing hospital warning. The default is a four-digit clinic number permitted for non-hospital diagnostics under §4.7. The updated replay selects Hospital Visit (02) and an admission date. J103C, J301C, J102C, G104A, G111A and X182B still reach Save without a specific SLI warning. Compare the typed-code path with grid-derived flags in billingON.jsp. WCB T101A and V302A gave no specific WSIB warning. S197A ($7,934.35) and S266A ($5,289.55) offered Save above the archived $5,000 single-line limit. The missing-diagnosis prompts for A007A and G400A worked. Confirm rule currency and exceptions before adding hard stops.

### 17. Simulation returns Pass on incomplete stored claims

Open OHIP simulation for the isolated provider and service date. Submit once and reload after each fixture change. All 54 positive controls passed. Of 103 single-claim cases expected to trigger review, only seven did so. Those detected were short and nonnumeric health numbers, version ##, five-digit referral, zero services and missing SLI on J103C/J301C. The other 96 returned Pass with zero errors. Examples include missing diagnoses, a $34.70 fee split across three services, $5,000.01, admission after service, and omitted referrals. §4.14 MOD 10 is a recommended check. U021A and U236A appear in §4.9 despite the §4.7 prefix restriction. H001A is an exploratory category check, outside the explicit relationship rows.

For §4.10, pages 40–63 yielded 885 unique explicit services after expanding C998B/C and C999B/C, merging identical H985A rows and leaving the H100A referral question mark unresolved. The T---A wildcard is sampled separately with T101A. Seven explicit combinations are in the single-claim suite. The remaining **1,411 service/field combinations** were placed in groups of up to eight lines sharing one missing header field. The 354 referral, 745 master-number and 312 admission-date combinations yielded 45, 94 and 39 groups respectively. All 178 reports used Clinic Visit (00), showed all their service codes and returned Pass. The follow-up found that facility validation depends on visit type. This tests a grouped verdict. Individual adjudication, all clinically valid combinations, current pricing and submission acceptance remain untested. Review the scope of OhipClaimFileService and the wording of Pass.

### 18. Ontario demo reference differences

The active demo contained 11,401 fee rows and 533 distinct diagnoses. Twenty service codes have unusual formats, including S573Z and 19 missing suffixes. Two prices exceed the archived limit. Of 722 professional and 472 technical §4.13 codes, 321 and 355 respectively matched active rows. Of those, 13 and 22 lacked sliFlag. The 635 archived diagnosis codes include 102 absent from this demo. Some codes are obsolete, restricted or for special purposes. Review the [code list](issue-7277/ontario-reference-deltas.csv) as text to preserve leading zeros. No duplicate effective code/date pairs, duplicate active diagnoses, empty diagnosis descriptions, unexpected diagnosis codes or invalid numeric fee strings were found. Resolve schedule versions before changing seed data.

**Remittance control.** One HR4 with five HR5 lines preserved amounts, claim association and explanation codes. $21.37 and −$21.37 offset. $0.01, $62.74 and $43.60 reconciled to $106.35 in Summary. The billed status stayed unchanged. No settlement or transmission was requested.

## Flowsheet findings

The five active omd XML templates contributed 38 asthma, 35 COPD, 33 heart failure, 37 diabetes and 20 hypertension measurement rows. Add All propagated the master observation time. All 163 values, comments and dates saved and the chart and Custom Print showed the readings. The 154 additional threshold checks compare the application's own high, low and normal indications in chart, print and both filtered views with the history window held open. They include strict versus inclusive cutoffs, partial BP, both components independently and sex-dependent rules. Passing these checks says nothing about medical appropriateness.

For **DE16.066** the Ontario diabetes and Queens CDM sheets kept simultaneous monofilament (FTLS) and tuning fork (NRTF) results separate when reopened by ID. For **DE16.098** the asthma sheet reopened Provided, Revised, Reviewed and an older No reading with its reference-only indicator. The classic diab XML is disabled in applicationContext.xml on this install. Its unavailable route was excluded from counts.

### 19. End Date hides observations made after midnight

Store readings at 00:00, 12:34 and 23:59 on 29 February 2024 with controls immediately before and after. Enter that day for Start Date and End Date and click go. Only the midnight reading appears. With a one-result limit the midnight value takes the place of the day's latest reading. In Custom Print select the same range and preview under print media. Only midnight appears there too. A normal February 28 end date also dropped the 23:59 reading. All six sheets reproduced the five date failures each, including the two diabetes variants. Inclusive start, empty ranges, Last Only and Clear behaved as expected. Check the midnight comparison in TemplateFlowSheetPage.jspf around lines 838–849 and TemplateFlowSheetPrint.jsp lines 729–731. Retest against an exclusive upper bound at the next local midnight.

### 20. Only out of Range can leave the BP row empty

Add 152/81 followed by four normal readings. On hypertension set #Of Elements to 8 and click go. [The orange reading is visible](issue-7277/bp-eight.png). Click Only out of Range. [All five cards disappear](issue-7277/bp-filter.png). The link drops numEle and the default four-result limit is applied before checking flags. Holding the window open keeps the correct indication. Preserve the requested window or apply the cap after filtering. The 154 rule checks isolate this interaction from flag calculation.

### 21. Hidden and unselected observations contribute comments

Open Custom Print, select one measurement, request its latest result, enable Print Comments and preview. In the [manual diabetes example](issue-7277/print-filter.png) a single FTLS result carried footnote 6 and 15 comments, including BP and NRTF rows that were not selected. All six sheets also kept comments from older readings under Last Only. Turning Print Comments off suppressed comments on all six. The JSPs accumulate comments before deciding which readings to show. Limit comments to visible observations and number them in output order. This concerns material from the same synthetic patient.

## Replay and limits

Tested the beta11 WAR on Tomcat 11.0.29 in Ubuntu 26.04 with MariaDB 11.8.8, Chromium 154, Playwright 1.60.0 and Node 24. Use an isolated English Ontario demo with provider 999998, synthetic patients, the local upload directories and the matching SQL database. Install pdftotext from poppler-utils and configure the harness MYSQL_* variables including MYSQL_PASSWORD. This run used a local mysql adapter to the disposable database container. The tests can change stored data. Keep them off production systems.

```sh
export QA_7277_DISPOSABLE=yes CHROME_PATH=/usr/bin/chromium
export BASE_URL=http://127.0.0.1:19081/carlos
node --test --test-concurrency=1 scripts/exploratory/ohip-*.js scripts/exploratory/omd-*.js
node --test scripts/playwright-suite-manifest.test.js
```

Use the same browser and app time zone as the demo for observation times. The ledger records the final individual script runs. The replays are opt-in and intentionally exit nonzero for unmet expectations. Each script uses a disposable fixture or reads public catalogue data. Use serial execution on replay. Reset the disposable environment after testing because manual data, interrupted runs, audit entries and uploaded synthetic files can remain. Integrate cleanup on interruption before automatic registration. No real records, Ministry transmission, live adjudication, external printing, Debian installation, upgrade, alternative province or additional browser engine was tested. No production code was edited.
