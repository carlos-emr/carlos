# A four-week Ontario family practice in CARLOS and OSCAR 19

14 December 2026 · [Tracking issue #7277](https://github.com/carlos-emr/carlos/issues/7277) · [Paired billing tasks and builds](billing-pairs-7277.md) · [PR #7278](https://github.com/carlos-emr/carlos/pull/7278)

[400 paired encounters](issue-7277/family-month.csv) · [20 daily totals](issue-7277/family-daily.csv) · [50 simulation windows](issue-7277/family-reports.csv) · [45 report views](issue-7277/family-center.csv)

**Both systems saved all 400 visits and exported the same 376 eligible invoices.** CARLOS billed $17,411.04 and OSCAR billed $19,058.92. The $1,647.88 gap is fully explained by the 14 installed service prices. Both exports have two known differences from the Ministry file specification. OSCAR's Unsettled report missed all 376 exported claims.

[Submission file comparison and hashes](issue-7277/family-files.csv) · [Report Center after generation](issue-7277/family-center-after.csv) · [Repeat simulation](issue-7277/family-reports-after.csv)

## The practice

One synthetic family physician saw 20 patients every weekday from 2 through 27 November 2026, 08:00 to 16:00 Toronto time. I interpreted eight hours as eight **clinical** hours. The schedule has no breaks, no overlapping visits, no weekends and no holiday adjustment. Each day includes every integer duration from 15 through 31 minutes, with extra slots of 29, 30 and 30 minutes. That gives 480 minutes a day, 160 hours over four weeks and a mean visit of 24 minutes. Appointment order rotates daily. These are scheduled times. The browser executed the month in accelerated time.

The 400 encounters used 360 synthetic charts. Forty follow-ups in weeks three and four reused the same patient from two weeks earlier. There were 114 encounters under age 18, 206 at 18–64 and 80 at 65–85, including infants. The mix included acute visits, preventive assessments, hypertension, diabetes, asthma, counselling, palliative follow-up, referrals, injections, blood draws, screening, immunization, work injuries and private visits. The [schedule generator](../../scripts/exploratory/family-month.js) defines the inputs. The labels describe test scenarios. Clinical eligibility, code combinations, time thresholds, premiums and current OHIP reimbursement require separate adjudication.

## What was checked

I created the provider, synthetic charts and appointments by SQL. Playwright opened each appointment's billing URL with the same schedule parameters on both applications, selected the billing program, provider, clinic and service location, entered services, units, diagnosis and any referral, then clicked Next and Save. I checked the visible patient and date on review. Booking the visit through the scheduler and clicking through its calendar are outside this run.

[Readback](../../scripts/exploratory/family-month-results.js) joins appointment, demographic, claim header and item records. Each appointment must become B with exactly one invoice on the intended patient and physician at the original date and start time. Checks include the invoice health number and version against the chart, birth date, sex, creator, visit type, facility, initial paid amount, end time, provider OHIP number, referral, OFF location, payer and status, every service code, units, service date, diagnosis, line status and cents. I also searched for unlinked claims and compared review, header and line sum to a separate date-effective fee-table lookup. For WCB, the header is W and lines are O in both systems. CARLOS explicitly maps the item in BillingClaimSubmissionService. A successful HTTP response alone cannot establish these outcomes.

Two early screening inputs per system used a diagnosis of 795 that the demos would not accept. They produced no claims. I used 917 on both systems and retried only the unsaved appointments. I also corrected four initial claims per system through Billing Correction, changing 916 to 917 for the adult general visit and 919 to 896 for immunization. All affected diagnoses changed and the invoice amounts stayed fixed. The retained schedule starts with the final inputs. Retries and corrections do not add encounters.

## Charges by payer

| Billing program | Visits | Lines | CARLOS | OSCAR 19 | OSCAR less CARLOS |
|---|---:|---:|---:|---:|---:|
| OHIP (HCP) | 356 | 448 | $16,196.24 | $17,724.92 | $1,528.68 |
| Workers’ compensation (WCB) | 20 | 20 | $694.00 | $752.00 | $58.00 |
| Private (PAT) | 24 | 24 | $520.80 | $582.00 | $61.20 |
| **All invoices** | **400** | **492** | **$17,411.04** | **$19,058.92** | **$1,647.88** |
| **In the local Ministry file** | **376** | **468** | **$16,890.24** | **$18,476.92** | **$1,586.68** |

All 800 appointment checks reconciled. No extra or unlinked invoices were found. Every visit was more expensive on the OSCAR installation. Weekly gross charges were as follows.

| Dates | Minutes | Visits | CARLOS | OSCAR 19 |
|---|---:|---:|---:|---:|
| Nov 2–6 | 2,400 | 100 | $4,361.15 | $4,773.75 |
| Nov 9–13 | 2,400 | 100 | $4,344.72 | $4,756.07 |
| Nov 16–20 | 2,400 | 100 | $4,352.41 | $4,764.37 |
| Nov 23–27 | 2,400 | 100 | $4,352.76 | $4,764.73 |

## Why the prices differ

A007A alone accounted for $533.60 of the difference. The [visit ledger](issue-7277/family-month.csv) shows each application's effective fee, review and saved amount.

| Service | Lines | CARLOS each | OSCAR 19 each | Monthly gap |
|---|---:|---:|---:|---:|
| A007A | 184 | $34.70 | $37.60 | $533.60 |
| K023A | 20 | $62.75 | $73.60 | $217.00 |
| A003A | 20 | $77.20 | $86.15 | $179.00 |
| A005A | 20 | $77.20 | $86.15 | $179.00 |
| A001A | 56 | $21.70 | $24.25 | $142.80 |
| K013A | 20 | $62.75 | $69.10 | $127.00 |
| K005A | 20 | $62.75 | $69.10 | $127.00 |
| K030A | 20 | $39.20 | $41.35 | $43.00 |
| G365A | 20 | $6.75 | $8.80 | $41.00 |
| K017A | 40 | $43.60 | $44.50 | $36.00 |
| G538A | 20 | $4.50 | $5.05 | $11.00 |
| G590A | 16 | $4.50 | $5.05 | $8.80 |
| G489A | 20 | $3.54 | $3.61 | $1.40 |
| G372A | 16 | $3.89 | $3.97 | $1.28 |

Fee tables came from the demo installations. These are amounts billed, before payments or adjudication. They are unsuitable as an earnings projection. The [controlled-rate comparisons](billing-pairs-7277.md) use matching prices on both installations to isolate calculation behavior.

## What office staff see

**The same date selection returns different services.** From Nov 2 through 27 the OHIP Simulation returned 468 services at $16,890.24 in CARLOS and 444 at $17,549.09 in OSCAR. Moving From to Sunday Nov 1 restored the first 24 services worth $927.83 in OSCAR. CARLOS was unchanged. For each of 20 individual dates, using the same date at both ends produced the day's eligible services on CARLOS and zero in OSCAR. Both showed zero errors throughout.

Across 50 identical windows each, CARLOS always matched the inclusive SQL result and OSCAR always matched the result excluding From. Nine windows had no services on the start date and therefore agreed on both interpretations. Four separate Monday–Friday reports on OSCAR excluded 94 service lines across four Mondays. Sunday controls recovered them.

The difference in simulation dates is deliberate on the CARLOS side. [BillingONCHeader1DaoImpl lines 520–532](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingONCHeader1DaoImpl.java#L520-L532) uses inclusive limits. OSCAR's BillingONCHeader1Dao lines 593–602 uses a strict lower limit. [CARLOS #4209](https://github.com/carlos-emr/carlos/commit/c1255e9cda8) predates beta10. A previous-day workaround on OSCAR can include an extra day's charges if carried over to CARLOS. The ledger shows both interpretations for every date range, including adjacent weekdays and empty Sundays.

Before generation the Billed dashboard listed all 400 open invoices in both systems. Each daily and weekly list matched the account, patient, date and time. Unbilled had no entries. CARLOS found all 16 G590A invoices totalling $627.20. OSCAR displayed “failed!!! No flu billing items” across the four weeks and month. I confirmed 16 G590A invoices totalling $682.40 in its Ontario tables.

I selected the physician in the doctor dashboard, changed the page size from 10 to 100 and followed Next across the monthly result. I used the separate Report Control form for Flu, Unsettled and OB. Flu lists invoice totals, which include the accompanying visit. The OSCAR billingReport_flu.jspf calls BillingDao.search_billflu (lines 477–486). That query joins Billing and BillingDetail and filters by creator. The operator was 999998 and the physician was 727727. The legacy billing table was empty for the month. CARLOS reads the Ontario claim and item tables by provider. Unsettled here refers to submitted claims. Before generation the dataset had no B headers and no obstetric services.

## Local Ministry submission files

I used Generate OHIP File, selected only the family physician and billing centre N on both applications, cleared the individual centre override and chose Nov 1 through 30. This identical full-calendar window includes all 20 working days on both sides. I clicked Create Report and downloaded each local claim file from its application link. No files were transmitted. These were disposable demos and the raw downloads and identity mappings remain outside the repository.

| File check | CARLOS | OSCAR 19 |
|---|---:|---:|
| Local name | HL960728.001 | HL960728.001 |
| File and download size | 68,526 bytes | 68,526 bytes |
| Download identical to server copy | Yes | Yes |
| 79-character records with CRLF | 846 | 846 |
| HEB / HEH / HER / HET / HEE | 1 / 376 / 0 / 468 / 1 | 1 / 376 / 0 / 468 / 1 |
| Trailer counts | HEE0376000000468 | HEE0376000000468 |
| Service fee sum | $16,890.24 | $18,476.92 |
| Unmatched, duplicate or private claims in file | 0 | 0 |

I joined each HEH account to its original invoice and appointment, checked the patient, referral, facility, location and program, and compared each service's code, fee, units, date and diagnosis with its stored item. Each sum matched the provider file summary. All 376 appointments appeared in the same order. **Only 2,214 bytes differed.** All were in the account field of the 376 HEH records (columns 24–31) or the fee field of the 468 HET records (columns 11–16). Local auto-increment IDs differ. Identical charges cannot be inferred from matching counts. The files matched after masking those fields in memory. See the [machine-readable summary with SHA-256 hashes](issue-7277/family-files.csv).

### Two shared format differences and one fixture limitation

The [Ministry v6.2 specification](https://files.ontario.ca/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf), chapter 4 §§4.2 and 4.7, specifies an EOF byte of 1A or 04 hex and zero fill in HEB positions 20–25. Both files ended after CRLF and used six spaces. Both passed the repository's structural checks and failed its strict physician profile. These [two known writer differences](../testing/ohip-outgoing.md) also occur through the real browser workflow. The CARLOS writer uses space(6) in OhipClaimFileService line 263. OSCAR does the same in JdbcBillingCreateBillingFile line 144.

The third warning was expected on the fixture. 338 of 376 claim headers used synthetic numbers failing the health-number checksum. A diagnostic copy in memory with only the two format fields normalized retained just the checksum warning and identical totals. Neither original file was altered. No conclusion about Ministry acceptance, reimbursement or live eligibility follows from these checks.

### Immediately after generation

Both systems moved the 376 exported headers to B with a batch link. The 468 items stayed O. All 24 PAT claims were unchanged. A fresh month simulation returned zero eligible records and $0.00 on both. The Billed dashboard then contained only those 24 private invoices.

**CARLOS Unsettled showed all 376 billed claims, while OSCAR displayed zero.** OSCAR billingReport_unsettled.jspf line 35 calls BillingDao.search_unsettled_history_daterange, which selects from the empty legacy Billing table. CARLOS uses the Ontario headers in BillingONCHeader1DaoImpl lines 813–830. The Flu report continued to show 16 versus zero. A practice reconciling outstanding submissions in OSCAR should cross-check the generated batch instead of relying on this report alone. No remittances were applied.

## Reproduce on disposable demos

Use the [paired setup](billing-pairs-7277.md#replay) with two clean databases. The dedicated provider is 727727, patient numbers span 731000–731399 and bookings 732000–732399. The setup checks for occupied ranges under a database lock and commits all four fixture inserts together. Use transactional tables on both demos. The Report Center script registers the synthetic physician in the billing report list. Report Center records the full comparison before it exits nonzero for a missing, extra or misattributed row or a flu count or amount mismatch. The historical OSCAR differences above are expected to trigger that exit. Reset the demos after use. Nothing goes to a payer.

```bash
export QA_7277_FAMILY_MONTH=yes
for app in C O
do
  export QA_7277_OSCAR19=no
  if [ "$app" = O ]; then export QA_7277_OSCAR19=yes; fi
  MONTH_SETUP=yes node scripts/exploratory/family-month.js > "visits-$app.jsonl"
  node scripts/exploratory/family-month-results.js "visits-$app.jsonl" > "audit-$app.jsonl"
  node scripts/exploratory/family-month-report.js > "reports-$app.jsonl"
  node scripts/exploratory/family-month-center.js > "center-$app.jsonl"
done
node scripts/exploratory/family-month-results.js compare audit-{C,O}.jsonl > family-month.csv
MONTH_DAILY=yes node scripts/exploratory/family-month-results.js compare audit-{C,O}.jsonl > family-daily.csv
node scripts/exploratory/billing-report-results.js month reports-{C,O}.jsonl > family-reports.csv
node scripts/exploratory/billing-report-results.js center center-{C,O}.jsonl > family-center.csv
```

After interruption, omit MONTH_SETUP and collect the next run in a separate file. Saved appointments are skipped. Supply all receipt files for the corresponding application to the audit. Check unresolved receipts against SQL before drawing conclusions. Each encounter should say OK on both sides and each day's count to check should be zero.

### Generate and check the actual files last

This step changes invoice status. Run once on each isolated demo after saving all pre-generation data. Provide a writable HOME_DIR inside the test containers (beta11qa at /var/lib/CarlosDocument/carlos/billing/download/ and o19qa at /var/lib/OscarDocument/oscar/billing/download/). Use the same batch date and Toronto billing centre. The export guard checks the dedicated provider, test number pattern, appointment set, 492 service rows and absence of an existing provider disk. The comparison expects one service per HET as these two builds produce. Preserve the original files locally. Keep the batch folder and raw JSONL outside git.

```bash
export QA_7277_LOCAL_FILE=yes
for app in C O
do
  export QA_7277_OSCAR19=no
  if [ "$app" = O ]; then export QA_7277_OSCAR19=yes; fi
  node scripts/exploratory/family-month-export.js ../batches
  MONTH_AFTER_FILE=yes node scripts/exploratory/family-month-report.js > "after-$app.jsonl"
  MONTH_AFTER_FILE=yes node scripts/exploratory/family-month-center.js > "center-after-$app.jsonl"
done
python3 -B scripts/exploratory/family-month-file.py ../batches > family-files.csv
MONTH_AFTER_FILE=yes node scripts/exploratory/billing-report-results.js month after-{C,O}.jsonl > family-reports-after.csv
MONTH_AFTER_FILE=yes node scripts/exploratory/billing-report-results.js center center-after-{C,O}.jsonl > family-center-after.csv
```

The [browser exporter](../../scripts/exploratory/family-month-export.js) records before and after state and checks the authenticated download. The [file comparison](../../scripts/exploratory/family-month-file.py) calls the repository's [outgoing checker](../../scripts/ohip_outgoing.py). Inspect the findings row even if the accounts reconcile. Neither runner contacts the Ministry.
