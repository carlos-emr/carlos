# CARLOS EMR · Which beta11 findings also occur in OSCAR 19?

14 December 2026 · [Issue #7277](https://github.com/carlos-emr/carlos/issues/7277) · [Stacked PR #7293](https://github.com/carlos-emr/carlos/pull/7293) · [Prior CARLOS investigation](beta11-scale-7277.md) · [Paired results](issue-7277/paired/results.csv) · [Timings](issue-7277/paired/timing.csv)

**Fix the two historical eligibility checks and the flowsheet end date first.** All three can hide relevant information in both systems. CARLOS also lacks descriptions for two Ministry codes that OSCAR displays. Both applications left two fully paid synthetic claims in Billed status. Confirm the intended handling of those codes with Ontario billing staff before changing settlement.

The comparison used the Ontario WAR from [CARLOS main at 44efa2e3159](https://github.com/carlos-emr/carlos/commit/44efa2e31597663769ee6704e8d1003e469b00db) on Ubuntu 26.04 and [OSCAR 19 stable at b425be066fa](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/) dated 13 June 2026. See the [source selection and build limitations](intent-7277.md#evidence-and-scope), including the unavailable Galaxy page, and [OSCAR build substitutions](intent-7277.md#reproduction). These were isolated synthetic demos. No payer connection, live billing or application changes. I compared affected paths to [beta10 source](https://github.com/carlos-emr/carlos/tree/e82bfe3876f40800581c57d28b88adc8f1498d55), without running a third server.

## Reading the results

The [Playwright probes](../../scripts/exploratory/scale/paired) planned 2,181 comparisons. Of 2,174 comparable results, 1,670 matched each other and 504 differed. The seven remaining slots come from one unavailable OSCAR diabetes route. These are follow-up observations, many overlapping the prior 3,108 checks. They do not increase that coverage total.

| Compared outcome | Same | Different | Unavailable | CARLOS outside expectation | OSCAR outside expectation |
| --- | ---: | ---: | ---: | ---: | ---: |
| Historical screening, 480 reports | 10 | 470 | 0 | 180 | 473 |
| Fifteen matched controls plus twelve calendar controls | 8 | 19 | 0 | 10 | 24 |
| Visible flowsheet readings | 16 | 12 | 7 | 20 | 20 |
| Four remittances, 400 invoices and one claim-only search | 404 | 1 | 0 | 0 | 1 |
| Presence of a description for 224 Ministry codes | 222 | 2 | 0 | 59 | 57 |
| Additional settlement and nine correction screens | 10 | 0 | 0 | 0 | 0 |
| Coronary scores and grid | 1,000 | 0 | 0 | 0 | 0 |
| **Total** | **1,670** | **504** | **7** | **269** | **575** |

Agreement compares the primary observed fields in each row. The two check columns compare each result with the specified model. A shared bug can agree, and one clock difference can affect hundreds of reports. The model predicts existing settlement and calculator rules. A match does not certify those rules. Detail columns retain dates, text, monetary totals or timing independently. For example, dictionary agreement measures whether a description is present.

## Screening eligibility

**Active future exclusion.** Both systems displayed **Ineligible** early in exactly the same 60 PAP, 60 mammogram and 60 FOBT cases at the later-exclusion position. In CARLOS, 72 of those 180 should have displayed due. With a 15 January 2024 screening and 29 February exclusion, run the report through 28 February. Only the chart with the active exclusion is already ineligible. Absent and archived controls stay eligible. Both implementations pass the full list to `ineligible(prevs)`. See CARLOS [PAP](../../src/main/java/io/github/carlos_emr/carlos/prevention/reports/PapReport.java#L96), [mammogram](../../src/main/java/io/github/carlos_emr/carlos/prevention/reports/MammogramReport.java#L99) and [FOBT](../../src/main/java/io/github/carlos_emr/carlos/prevention/reports/FOBTReport.java#L105), and the same OSCAR [report classes](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/src/main/java/oscar/oscarPrevention/reports/) around lines 73–82.

**Future colonoscopy.** Another 30 FOBT positions were ineligible early in both systems, within the same 60 reports. Both test only the [lower bound](../../src/main/java/io/github/carlos_emr/carlos/prevention/reports/FOBTReport.java#L249) of the ten-year window (OSCAR `FOBTReport.java` lines 242–260). The CARLOS model disagreed on 210 of 5,760 historical badges overall. The same 210 targeted early exclusions occurred in OSCAR, although other statuses often differed.

The [extra roster](../../scripts/exploratory/scale/paired/boundaries.js) separates the two checks from differences in server time. On the demo date of **14 December 2026**, chart 743100 has a recent test. Charts 743101 and 743105 add an exclusion and colonoscopy respectively for **15 December**. Both already show as ineligible on the 14th. Archived, refused colonoscopy and ten-year boundary controls behaved as expected. Of procedures on 13, 14 and 15 December 2016, only the 15th is inside the window. Repeat on 13–15 December 2026 to test the transition.

| Report on 14 December | CARLOS | OSCAR 19 |
| --- | --- | --- |
| PAP | [Screen](issue-7277/paired/C-PAP.png) | [Screen](issue-7277/paired/O-PAP.png) |
| Mammogram | [Screen](issue-7277/paired/C-Mammogram.png) | [Screen](issue-7277/paired/O-Mammogram.png) |
| FOBT | [Screen](issue-7277/paired/C-FOBT.png) | [Screen](issue-7277/paired/O-FOBT.png) |
| Influenza | [Screen](issue-7277/paired/C-Flu.png) | [Screen](issue-7277/paired/O-Flu.png) |

**Intent.** Both conditions predate beta11. The [beta11 change](https://github.com/carlos-emr/carlos/commit/b86cb9dda9a) closes a gap exactly on the grace cutoff. The [integration test](../../src/test/java/io/github/carlos_emr/carlos/prevention/reports/ScreeningReportIntegrationTest.java#L82-L97) includes the report day and excludes tomorrow for ordinary screenings. I found no documented exception for future exclusions or colonoscopies. Retest using only events through the report day, retaining an exclusive lower bound for the ten-year check.

**Deliberate differences.** OSCAR still computes several due cutoffs from the server clock and uses strict before-date filtering for PAP and mammogram. CARLOS [changed the reference date and equality check](https://github.com/carlos-emr/carlos/commit/392973ec734). OSCAR also used tomorrow’s FOBT date for 743111 and tomorrow’s refusal for 743103 on both the 13th and 14th. CARLOS used the prior test through the 14th. OSCAR counted `Flu` but missed the six `Inf` controls per day. CARLOS [explicitly supports both names](../../src/main/java/io/github/carlos_emr/carlos/prevention/reports/FluReport.java#L82-L84) under #6987. Preserve these CARLOS improvements.

## Flowsheet end dates and performance

[Finding 19](ontario-7277.md#19-end-date-hides-observations-made-after-midnight) reproduced on hypertension charts of 24, 156 and 591 observations and the shared BP row of a heart-failure chart. The [runner](../../scripts/exploratory/scale/paired/sheets.js) maps each visible record ID to its seeded measurement. BP was recorded at 12:45, glucose at 23:59 and LDL at 00:00. The three hypertension charts gave the following results.

| Action | Intended | CARLOS | OSCAR 19 |
| --- | --- | --- | --- |
| Initial display | 12 | 12 | 12 |
| Last three per type through 11 August | 9 | 9 including two older replacements | 7 |
| Last three per type from 7 through 22 July | 9 | 9 including two older replacements | 0 |
| Same list through empty 23 July | 9 | 9 correct | 0 |
| All in range through 22 July | 12 | 10 | 10 |
| Print preview through 22 July | 12 | 10 | 10 |
| Print preview through empty 23 July | 12 | 12 | 12 |

Both [screen](../../src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf#L839-L855) and [print](../../src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPrint.jsp#L731) compare precise timestamps against the selected day at midnight. OSCAR uses the same comparison in [TemplateFlowSheetPage.jspf](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/src/main/webapp/oscarEncounter/oscarMeasurements/TemplateFlowSheetPage.jspf) lines 776–815 and `TemplateFlowSheetPrint.jsp` line 616. Measurements remained stored. I found no evidence that losing the afternoon and evening was intended. Test an exclusive bound at the next local midnight, including clock-change days. CARLOS [deliberately counts after filtering](https://github.com/carlos-emr/carlos/commit/c1f213d71f7c). OSCAR consumes the limit before date filtering. The beta11 changes to the JSPs left this date comparison intact.

CARLOS diabetes also lost timed readings. OSCAR `diab2` returned HTTP 404, consistent with the [earlier installation limitation](intent-7277.md#reproduction). The ledger records one failed open and six unattempted actions. It makes no diabetes parity claim.

**Performance needs a matched environment.** Both large charts exceeded the exploratory 20-second click timeout under concurrent load. The complete reruns used 120 seconds. In [sequential controls](issue-7277/paired/timing.csv) I ran CARLOS, OSCAR, OSCAR, CARLOS with one browser lane, comparing initial load, recent and historical navigation twice. Across six navigation timings per size, CARLOS took 0.70–1.00 seconds at 24 readings and 12.56–14.83 seconds at 591. OSCAR took 0.50–0.74 and 8.07–10.66 seconds. The visible record sets repeated exactly. Different JVMs, databases and warmed caches limit attribution. Profile larger charts on comparable hardware before assigning a regression.

## Billing and remittance advice

### The monthly reconciliation matched by account

The [four weeks](family-month-7277.md) contain 400 visits and 492 services. The [remittance probe](../../scripts/exploratory/scale/paired/advice.js) verified four files, 376 remitted accounts and 468 service details per application, including the stored service date, payer, code, claim number, explanatory code and amounts. I reused the settled CARLOS month, imported and settled the matching OSCAR batches locally, then repeated the readback on both. The [correction probe](../../scripts/exploratory/scale/paired/accounts.js) searched all 400 invoices per application. No corrections were saved.

| Outcome | CARLOS | OSCAR 19 |
| --- | ---: | ---: |
| Submitted amount on local files | $16,890.24 | $18,476.92 |
| Simulated remittance payments | $11,833.60 | $12,946.46 |
| Settled / left billed / private | 249 / 127 / 24 | 249 / 127 / 24 |
| Incorrect header, item, claim or code results on invoice lookup | 0 | 0 |

The same payment rules used each installation’s fee schedule. The files were synthetic. The payment amounts carry no Ministry approval.

**Intentional scope.** Header status changed to S for settled bills. Individual service flags stayed O, the item checkboxes were clear, and private controls retained P. The [settlement service](../../src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OnRaSettlementService.java#L111) and [header update](../../src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnRaService.java#L971) explain this. OSCAR’s [settlement JSP](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/src/main/webapp/billing/CA/ON/onGenRAsettle.jsp) and `JdbcBillingRAImpl.java` lines 555–562 also update the header. Claim-only search opened the correct CARLOS account. OSCAR’s required invoice input blocked the form even though the [JSP](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/src/main/webapp/billing/CA/ON/billingONCorrection.jsp) has a fallback at lines 431–447. CARLOS has a dedicated `shouldFallBackToClaimNoLookup_whenBillingNoIsEmpty` test.

### The two extra missing descriptions in CARLOS

`AD` and `A2` were invented test values, absent from the December 2022 Ministry list and both dictionaries. All 142 such lines retained their codes and correctly used the [Unknown fallback](../../src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnCorrectionRenderComposer.java#L370-L371). OSCAR has the same fallback at line 716. The 224 distinct two-character codes in the [paired results](issue-7277/paired/results.csv) were checked against that edition. The replay reads the case IDs from those results. Check the [current Ministry list](https://www.ontario.ca/document/resources-for-physicians/claims-submission#section-10) before updating reference data.

The [dictionary test](../../scripts/exploratory/scale/paired/dictionary.js) created a separate one-line correction for each code and read each rendered explanation. CARLOS displayed 165 descriptions and 59 Unknown values. OSCAR displayed 167 and 57. All 57 gaps were shared. Each missing description corresponded to an absent table entry. The only extra CARLOS gaps were **33 (Approved)** and **W3 (service date older than three months)**. Both appear in OSCAR’s [patch19.sql](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/release/patch19.sql) lines 2027 and 2393. The [Ontario baseline](../../database/mysql/migration/on/V1.0.2__on_data.sql#L1541-L1912) lacks them and did not change since beta10. I found no evidence of deliberate removal. Review the 59 codes for an additive Ontario migration.

Presence alone does not establish accuracy. Among populated pairs, `51` had different wording, with CARLOS closer to the PDF. OSCAR displayed garbled punctuation for `49`, `C8`, `C9`, `DS` and `MX` in this installation. Both described an average “free” instead of “fee” for `49`. The ledger retains the exact displayed text. I excluded an initial OSCAR fixture error when a missing manual-review field caused an HTTP 500 at `m_review.equals`. All 224 final fixtures use the blank value from normal billing.

### Full payment can remain Billed

I [uploaded and settled](../../scripts/exploratory/scale/paired/settlement.js) one additional file per application and [reopened all nine invoices](../../scripts/exploratory/scale/paired/settlement-read.js). Each was an A007A account for $34.70 for a separate test provider. Both applications stored the same payment and code, and the correction screen matched the database header on every account.

| Payment | Explanation | Header in both systems |
| --- | --- | --- |
| $34.70 | Blank or 55 | Settled |
| $34.70 | 33 or W3 | **Billed** |
| $0.00 | 30, 35 or I2 | Settled |
| $0.00 | 31 or synthetic AD | Billed |

**Policy question.** The default [settlement queries](../../src/main/java/io/github/carlos_emr/carlos/commn/dao/RaDetailDaoImpl.java#L185-L216) use an explicit code list, independent of displayed description and amount paid. A missing dictionary entry alone cannot explain the hold. The list expressly permits `30`, `35` and `I2` but omits `33` and `W3`. The two fully paid holds and zero-dollar settlements deserve billing-owner review. I found no instruction requiring automatic settlement of the two paid combinations. These synthetic inputs exercise the application rules and do not prove that the Ministry sends every combination. A dictionary update alone would leave these decisions unchanged.

## Coronary calculator

All 1,000 input cases matched in score, label, percentage, highlighted cells and colour. All 38 male 12-point cases displayed **LOW and 10%**. [CARLOS](../../src/main/webapp/WEB-INF/jsp/encounter/calculators/CoronaryArteryDiseaseRiskPrediction.jsp#L381-L390), [OSCAR](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/src/main/webapp/oscarEncounter/calculators/CoronaryArteryDiseaseRiskPrediction.jsp) lines 320–325 and the [existing harness](../../scripts/gap-clinical-calculators-coronary-playwright-checks.js) place the male threshold at 13 points. This is deliberate software behavior. A clinician should confirm its appropriateness for the intended risk model.

## Replay on disposable installations

Use Node 24, the project Playwright dependencies and Chromium. Start from the [family month after local file generation](family-month-7277.md#generate-and-check-the-actual-files-last), before any remittance. Keep CARLOS on the local `carlos` database. For OSCAR create an isolated `oscarpaired` database in the local `pay19db` MySQL container with the same Ontario schema, SQL mode and patch, and point the test Tomcat at it. The browser and the SQL client must point to that same copy. The OSCAR SQL adapter uses the local container client. The login variables are the normal CARLOS harness settings plus `O19_USER`, `O19_PASSWORD` and `O19_PIN`. The OSCAR URL is fixed at `http://127.0.0.1:19083/oscar`. Keep the two services isolated from external integrations.

For this comparison I used a fresh OSCAR demo and copied only the synthetic month from the post-export database. Copy the `727727` provider with its site assignment if present, the `731000–731399` family charts, appointments `732000–732399`, their `billing_on_header` batch, and the corresponding `billing_on_cheader1`, `billing_on_item` and `billing_on_ext` rows with original keys. Verify 400 headers, 492 services and 376 exported accounts. Do not copy any real patient data. The other fixtures reserve 742000–742322 for historical reports, 743000–743002 for measurements, 743100–743111 for calendar controls, 744000–744223 and 745000–745008 for invoices, and provider 727729. Setup refuses occupied fixtures. The calendar data are fixed to 14 December 2026. Later clocks can change OSCAR’s due labels.

```bash
set -e
export QA_7277_DISPOSABLE=yes QA_7277_SCALE=yes QA_7277_PAIRED=yes
export BASE_URL=http://127.0.0.1:19081/carlos CHROME_PATH=/usr/bin/chromium
s=scripts/exploratory/scale/paired
out=$(mktemp -d)
for app in C O; do
  export QA_7277_OSCAR19=no
  if [ "$app" = O ]; then export QA_7277_OSCAR19=yes; fi
  PAIR_SEED=yes node "$s/recall.js" > "$out/$app-recall.jsonl"
  PAIR_SEED=yes PAIR_SCREENSHOTS="$out/$app" node "$s/boundaries.js" > "$out/$app-day.jsonl"
  PAIR_SEED=yes node "$s/sheets.js" > "$out/$app-sheets.jsonl"
  node "$s/risk.js" > "$out/$app-risk.jsonl"
  PAIR_IMPORT=yes PAIR_SETTLE=yes node "$s/advice.js" > "$out/$app-advice.jsonl"
  node "$s/accounts.js" > "$out/$app-accounts.jsonl"
  PAIR_SEED=yes node "$s/dictionary.js" > "$out/$app-codes.jsonl"
  PAIR_SEED=yes PAIR_IMPORT=yes PAIR_SETTLE=yes node "$s/settlement.js" > "$out/$app-settle.jsonl"
  node "$s/settlement-read.js" > "$out/$app-reopen.jsonl"
done
node "$s/compare.js" "$out"/*.jsonl > "$out/results.csv"
node --test "$s/compare.test.js" "$s/../ledger.test.js"
```

Use the three write flags only on the first pass. For repeat reads omit `PAIR_SEED`, `PAIR_IMPORT` and `PAIR_SETTLE`. If CARLOS already contains the scale investigation, omit the writes on its `recall.js` and `advice.js` steps immediately. A single browser lane is the default. `PAIR_FILTER` matches task keys, such as `^hyptension-197$`. The comparator requires every key once per application, with the documented 404 exception. To rerun a failed task replace all its previous rows. `PAIR_STRICT=yes` makes the comparator exit nonzero for any deviation or unavailable result.

```bash
for tag in C1 O1 O2 C2; do
  export QA_7277_OSCAR19=no
  if [[ $tag = O* ]]; then export QA_7277_OSCAR19=yes; fi
  PAIR_TIMING=yes PAIR_FILTER='^hyptension-(8|197)$' node "$s/sheets.js" > "$out/$tag.timing"
done
node "$s/timing.js" "$out"/{C1,O1,O2,C2}.timing > "$out/timing.csv"
```

The [historical roster](../../scripts/exploratory/scale/recall.js) defines the 12 ordered variants. Matched controls are absent, active and archived in that order. Calendar arrays are ordered by chart ID. Sheet labels use a zero-based reading index with zero newest. The four weekly results give settled accounts, billed accounts and service counts. Invoice fields are stored header, displayed status, stored item flags, service and checkbox pairs, displayed explanations and claim match. Additional paid controls show the two statuses, item flag, payment in cents, saved code, displayed codes and claim match. Timing rows are separate from the case count. Discard the disposable installs after use.
