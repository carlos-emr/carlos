# Identical Ontario billing tasks in CARLOS and OSCAR 19

14 December 2026 · [Issue #7277](https://github.com/carlos-emr/carlos/issues/7277) · [Pricing issue #7283](https://github.com/carlos-emr/carlos/issues/7283) · [PR #7278](https://github.com/carlos-emr/carlos/pull/7278) · [Paired results](issue-7277/billing-pairs.csv)

## What changed for the operator

**CARLOS preserved the correct amounts across a rate change and when correcting a multi-unit line.** Both applications can lose the selected hospital location on Back to Edit and can save an incomplete batch. Check both the location and each service date before relying on the displayed amount.

[188 paired workflows](issue-7277/billing-pairs.csv) comprised 116 ordinary and 72 hospital cases. Initial saved fields agreed on 132 and differed on 56. This is a comparison of selected fields, including shared refusals and deliberate validation differences. It is not a count of defects. CARLOS saved claims in 173 scenarios, OSCAR in 182. Every case's history agreed with its own stored records on the checked invoice fields, including the 34 post-action readbacks per system. Four of the 12 post-action field differences involved only a blank admission becoming an empty string versus SQL NULL. Payment balances and allocations have a separate ledger.

The [400-visit family practice](family-month-7277.md) uses its own physician, appointments, reports and generated local files. For change scope I compared beta10 e82bfe3876f with beta11 main 44efa2e3159. The focus was dated fees and limits (c4b3d219c67), corrections (1c0a0c02be8), Ontario validation and settlement (e4ffd7c628b) and payment compatibility (1edc83d6ab4). The browser comparison is against OSCAR. It cannot by itself establish the first affected CARLOS release.

I used [CARLOS main 44efa2e3159](https://github.com/carlos-emr/carlos/commit/44efa2e31597663769ee6704e8d1003e469b00db) and [OSCAR 19 stable b425be066fa](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/) from 13 June 2026. I opened each synthetic Master Record, clicked the corresponding billing link, entered the same data and followed the same review, edit or cancellation steps. I checked the header and lines by patient in SQL and reopened Billing History to compare invoice ID, date, total, primary diagnosis and service codes with units. Corrections and Unbill went through the history row for the specific invoice, followed by a second SQL and history readback.

### Hospital Billing

| Action | CARLOS beta11 | OSCAR 19 |
|---|---|---|
| Two units on Nov 2 and 8 across the Nov 7 rate change | $24.68 and $46.90 | $24.68 twice |
| Click Nov 8, 2, 7 in that order | Review $46.90. Stored $24.68, $46.90, $46.90 chronologically | Calendar sorted the dates. Review $24.68. Stored $24.68 three times |
| Nov 6 and 7, then repeat with reverse clicks | Both runs switched to the new price on the 7th | Both runs kept the earlier price |
| Add a flat $11.11 line on both dates | $35.79 and $58.01 | $35.79 twice |
| Add 10% and 20% to the changing fee | $32.09 and $60.97 | $32.09 twice |
| Two units of a new code on Nov 4 and 10, first effective Nov 7 | Empty $0 header on the 4th and $11.34 on the 10th | Two empty $0 headers |
| Add a valid $11.11 line to the missing-price case | $11.11 and $22.45 | $11.11 twice |
| Nov 2 and 8, Back, reopen the calendar and close unchanged in Toronto | Saved Nov 1 and 7 | Saved Nov 1 and 7 |

Both held the same rate when both dates fell on the same side of the change. For different rates the confirmation showed a single charge. CARLOS used the first clicked date on review. OSCAR used the earliest displayed date and reused that price at Save. The same problem extended to premiums. For the three-date example the expected sum was $118.48. OSCAR saved $74.04, a $44.44 shortfall. These are test prices.

The beta10-to-beta11 change [c4b3d219c67](https://github.com/carlos-emr/carlos/commit/c4b3d219c67) explains the distinction. In CARLOS [BillingShortcutPg2Service](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingShortcutPg2Service.java#L161-L176) review calculates the first date. The [save loop](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingShortcutPg2Service.java#L542-L566) recalculates subsequent dates. OSCAR billingShortcutPg2.jsp lines 193–200 and 321–370 look up the fee before iterating over dates. A missing price requires its own check. The product should identify the date and service before committing any part of a batch.

### Back to Edit and field retention

**Hospital Billing loses the service location indicator after Back to Edit.** In each build I selected HIP, HOP or HED, supplied referral 234567, chose Nov 2 and reviewed X731A. Direct Save retained each selection. After Back without changes, the second review showed “Not Applicable” and the invoice stored 3821 for all three. Reselecting the code fixed all three. The facility 3642, referral, date and fee survived. This isolates the service location indicator (SLI) from a calendar edit or fee change.

In CARLOS the [first-page assembler](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingShortcutPg1ViewModelAssembler.java#L396-L407) obtains xml_p_sli from the provider. The selector in billingShortcutPg1.jsp lines 581–616 applies that default again. The default value itself is valid for the demo. Overwriting an explicit choice is the defect. Retest Back with and without a provider preference.

For ordinary invoices CARLOS left the selected SLI label blank at review but preserved the code on Save and through Back. OSCAR showed it and then reset it on Back. With the referral default off, a manually entered referral disappeared after Back on both applications. With the default checked it survived. Tests included edits to multiple units and WCB. Direct saves preserved the referral, manual flag and three diagnoses where supplied. A missing diagnosis prompted on both applications. I accepted the prompt, returned from review and closed the form. Neither wrote a claim.

### Corrections and Unbill

| From Billing History | CARLOS | OSCAR 19 |
|---|---|---|
| Change the second line from 3 × $3.57 to 4 × $3.57, retain the $22.22 first line | $14.28 line, $36.50 invoice | $42.84 line, $65.06 invoice |
| Change 2 to 3 units before the fee change | $37.02 | $74.04 |
| Change 2 to 3 units after the fee change | $70.35 | $74.04, starting from the already incorrect $24.68 |
| Change 1 to 3 units at $11.11 | $33.33 | $33.33 |
| Change only the primary diagnosis on a two-line invoice | Both lines changed to 493, total remained $32.93 | Same |
| Dismiss Unbill on the first of two dates | Both claims retained | Same |
| Confirm Unbill for just the first date | First header and item became D. Only the other date remained in history | Same |

OSCAR BillingCorrectionAction.java lines 491–513 multiply the submitted amount by the new count when units change. In the first example the submitted amount was already the old line total, $10.71. CARLOS [lineTotalForChangedUnits](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionService.java#L1021-L1039) derives a unit fee when the old total is unchanged. This exercises [1c0a0c02be8](https://github.com/carlos-emr/carlos/commit/1c0a0c02be8). Correcting a single date left the sibling date untouched in both builds.

### Percentage charges and validation

- On $11.11 with 10% and 20%, both saved all three lines totalling $14.44 in either premium order. Placing 10% between two services produced $35.15 for Only Above and $36.22 for All on both. A half-cent premium on $0.05 rounded up to $0.01. The separate legacy storage path in #7168 was outside this run.
- With a 10% premium entered as two units, CARLOS warned that it applied once and saved $11.11 + $1.11 = $12.22. OSCAR reviewed and listed $12.22 in history but stored $11.11 + $2.22 = $13.33 in the lines. The header understated the lines by $1.11. CARLOS explicitly forces one premium unit in the save loop.
- A zero-unit ordinary claim and two zero-unit hospital variants produced no CARLOS claim. The hospital review still offered Save after the validation error. Save led to a rejection page. OSCAR stored zero-unit items in all three cases. Both blocked duplicate codes and unknown codes in ordinary Create Invoice, including an unknown code alongside a valid one.
- With the installed fee tables, A007A was $34.70 versus $37.60, A005A $77.20 versus $86.15, and A007A plus G700A $39.80 versus $43.30 (CARLOS first). Each matched its own database. The CARLOS rows took effect in 2002–2011 and OSCAR's in 2022. No current schedule is inferred from either demo.

### Limits, units and payer changes

- I used a 10% premium with a $1.50 floor and $3.00 ceiling through Nov 6, then $2.00 and $4.50 from Nov 7. On Nov 6, $11.11 plus the minimum came to $12.61 in CARLOS and $13.11 in OSCAR. On $66.66 the totals were $69.66 and $71.16. Both agreed on Nov 7. An in-range base of $22.22 yielded $24.44 on both dates. A separate premium with a future minimum only yielded $12.22 versus $13.11 before it took effect. CARLOS looks up limits by billing date in BillingShortcutPg2Service line 479. OSCAR behaved as if the later limits applied throughout.
- Selecting just a minimum-bearing premium still charged $1.50 in CARLOS and $2 in OSCAR. Selecting a service without an effective price and its premium also left the premium alone. In CARLOS, Nov 2 and 8 produced $1.50 and $7.67. The first invoice needs an explicit missing-base decision.
- For OHIP and WCB, a blank count defaulted to one, 09 and 99 worked, and CARLOS refused 100, 1.5 and −1. OSCAR saved $357.00, $5.36 and −$3.57 at $3.57 per unit. The separate @ multiplier accepted 0 and 1.5 in both builds. Two $11.11 services at 0 retained two units for $0 and at 1.5 cost $33.33.
- I selected PAT, IFH, NOT, OCF, ODS, CPP, STD and BON in the billing form, each with single and mixed services. These checks cover the payer switch, review and stored data. They do not establish eligibility or assess payment by any program.

### Review overrides, corrections and settlement

**A diagnosis edit can change the charge.** Start with two lines at $22.22 and $10.71. On review edit only Total from $32.93 to $25.55, then Save. Both applications showed $25.55 in history while the line sum stayed $32.93. Changing just the diagnosis to 401 through Billing Correction restored $32.93 in both systems, including private billing. The patient-facing total rose $7.38. The discrepancy also reproduced on OHIP, WCB and PAT with zero, $32.92, $32.94 and $50. The equal-total controls reconciled. Editing a line to $8.79 instead recalculated the invoice to $31.01.

The ability to edit Total appears intentional. [onTotalChanged](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONReview.jsp#L819-L831) updates the displayed totals. [BillingClaimSubmissionService](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionService.java#L471-L524) takes the posted header and line values independently. Its separate Settle & Print path checks equality at lines 370–391. These paired cases exercised ordinary Save and the later Payments List. If an override represents a permitted adjustment, it needs a traceable amount that persists through corrections. If totals must equal charges, reject the mismatch before saving. Both demos warned on a line entered as 1.999 and then permitted saving a zero charge.

[22 paired payment tasks and 29 payment steps](issue-7277/billing-payments.csv) started with private invoices created through the form. From History, open Edit or Billing Correction, then Payments List. The runner locates each line by item ID and service code, checks all dialogs and compares payment rows to their item allocations. All allocations summed to their payment totals in each build. The two products agreed on the recorded financial outcome at 27 of 29 steps. One OSCAR popup closed while the diagnostic text was being read. I reran that scenario on a fresh chart and used only the complete run.

| Action on a $32.93 private invoice | CARLOS | OSCAR 19 |
|---|---|---|
| Pay first line then second, reverse order or split across both | $0 due | $0 due |
| Apply a $2.22 discount with $30.71 payment | $0 due | $0 due |
| Pay in full, then Refund Credit / Overpayment of $5.55 | $5.55 due | $5.55 due |
| Pay in full, then Refund / Write off of $5.55 | $27.38 paid, $5.55 due | $32.93 paid, $0 due |
| Refund / Write off of $1 before any payment | −$1 paid, $33.93 due | $0 paid, $32.93 due |
| Save & settle with $12.55 paid | PAT Settled, $20.38 due | PAT Settled, $20.38 due |
| Pay one cent short or one cent extra | $0.01 due or $0.01 credit | Same |
| Override Total to $25.55 then pay both original lines | $7.38 credit | $7.38 credit |
| Change the second line to $8.79 and pay $31.01 | $0 due | $0 due |

Both stored the two Refund / Write off entries. [BillingPaymentSaveService lines 112–142](https://github.com/carlos-emr/carlos/blob/44efa2e31597663769ee6704e8d1003e469b00db/src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentSaveService.java#L112-L142) deliberately subtracts the refund from paid. That explains the difference. Allowing a refund before a payment and allowing settlement with a balance are separate policy questions. The status guard in requireSettlement checks the prior and target status. If staff rely on Settled to mean paid in full, require a zero balance or an explicit adjustment. Ordinary Save left fully paid claims at P. Save & settle switched the header to S.

The payment ledger shows cumulative payment, discount, credit and refund columns. A refund is stored as a positive amount. The header paid value can be net of refunds.

### What OHIP Simulation detects

[50 paired simulation results](issue-7277/billing-simulations.csv) use an independent two-claim fixture. A005A on Sept 15 precedes A007A and G700A on Sept 16. I changed persisted values on the second invoice, reran the simulation in the UI and checked that the selected stored fields had not changed. These tests isolate downstream handling of existing records. They do not establish that the entry screen will create every input.

- CARLOS flagged a second line with zero or blank units. OSCAR passed it. At 99 both passed. At 100 CARLOS counted two errors. OSCAR reported three records and zero errors, with no visible codes or Pass. On a negative fee CARLOS showed a generic validation page without counts. OSCAR displayed Pass.
- Both flagged a short referral and missing facility for hospital or institutional visits. Neither flagged the missing referral in the A005A variant. Short referral plus zero units produced two errors in CARLOS and one in OSCAR.
- Both displayed Pass with a conflicting header total, invalid second-line code, invalid diagnosis or fee above $5,000. A simulation Pass is a limited validation result. No Ministry submission occurred. Both excluded a deleted item and included an item marked B when the parent remained open.
- Sept 15–16 showed all three services in CARLOS and only two in OSCAR. The [four-week comparison](family-month-7277.md) measures the impact on a family practice.

### Replay

Run only on throwaway local Ontario installations. Use the [build notes and harness login settings](intent-7277.md#reproduction). Start fresh, **omit** the older oscar19-control.sql fixtures that occupy the same test codes, and use b11db (MariaDB database carlos) and pay19db (MySQL database oscar) as Docker names. The database helpers assume the local demo container login settings. CARLOS uses http://127.0.0.1:19081/carlos and OSCAR uses http://127.0.0.1:19083/oscar. Set O19_USER, O19_PASSWORD and O19_PIN locally. Use a blank OHIP and billing number on demo provider 999998. Run with an application clock after Nov 2026 for the dated rates and hospital calendar. Ordinary invoices use the form's default date, Dec 14 in this run.

The [plan](../../scripts/exploratory/billing-pair-plan.js) shares inputs. The [browser runner](../../scripts/exploratory/billing-pairs.js) temporarily supplies a physician number and dated test rates and restores them on normal exit, SIGINT and SIGTERM. A database lock excludes other replays until cleanup finishes. If the process is killed or cleanup times out, keep the same demo settings and run `PAIR_RESTORE_ONLY=yes node scripts/exploratory/billing-pairs.js`. This checks the synthetic fee set and restores the temporary rates and provider numbers without launching a browser. For a partial or edited fixture, restore the demo snapshot. X729A changes from $12.34 to $23.45 on Nov 7. X730A first costs $5.67 on Nov 7. X731A–X733A cost $11.11, $3.57 and $0.05. X734A is absent. X735A–X738A cover percentages and limits. Synthetic records remain for review. Use a fresh database for a clean replay and discard all fixtures afterwards. Keep JSONL and diagnostics local.

```bash
export QA_7277_DISPOSABLE=yes QA_7277_BILLING_PAIRS=yes
export CHROME_PATH=/usr/bin/chromium BASE_URL=http://127.0.0.1:19081/carlos
for app in C O
do
  export QA_7277_OSCAR19=no
  if [ "$app" = O ]; then export QA_7277_OSCAR19=yes; fi
  node scripts/exploratory/billing-pairs.js > "pairs-$app.jsonl"
  node scripts/exploratory/billing-pair-simulations.js > "sim-$app.jsonl"
done
node scripts/exploratory/billing-pair-results.js pairs-{C,O}.jsonl > billing-pairs.csv
node scripts/exploratory/billing-payment-results.js pairs-{C,O}.jsonl > billing-payments.csv
node scripts/exploratory/billing-report-results.js simulation sim-{C,O}.jsonl > billing-simulations.csv
```

PAIR_CASES filters task names by regular expression. PAIR_FIRST_ID shifts the fixture range. Use unoccupied IDs between 727730 and 729999 and reserve 729450 for simulation. The paired result join requires each planned task once per application. It ignores installation-specific invoice IDs for comparison, then uses them to check that application's own history. Matching results can include shared losses. See the observations and mismatch columns for those cases.
