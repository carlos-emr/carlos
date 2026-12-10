# Task 23 report: Schedule of Benefits section 4.11 B/C exception fees (#7154 D2)

**Status:** DONE
**Commit:** `5e55253a80` fix(billing): Schedule of Benefits B/C exception codes take their fees from the file (#7154 D2)
**Base:** `dfe9c9bbff`

## Step 0: layout gate

I tried once to fetch `https://wayback.archive-it.org/16312/20220505184900/https://health.gov.on.ca/en/pro/programs/ohip/sob/schedule_master/fsm_layout.pdf`.
It failed again: HTTP 200, `text/html`, 470 bytes, titled "Rate limit reached" (saved at
`/tmp/claude-0/s/964493108428/scratchpad/dl-layout2/fsm_layout.pdf`, the same content as the earlier attempt).
The layout was not obtained, so I continued on the empirical basis and recorded it in the docs bullet.

## Empirical check (read-only data in `/tmp/claude-0/s/964493108428/scratchpad/dl-sob/`)

The Fee Schedule Master is `fsm.txt`, the 2026-11-09 text (`moh-ohip-fee-schedule-master-text-2026-11-09.txt`):
7534 lines, each 75 characters plus CR. I decoded it with `/tmp/claude-0/s/964493108428/scratchpad/t23/fsm.py`.
Fields are 0-based `[20,31)` gp, `[31,42)` asst, `[42,53)` spec, `[53,64)` anaes and `[64,75)` non-anaes, each with
4 implied decimals.

| Code | §4.11 | asst (32-42) | anaes (54-64) | non-anaes (65-75) | SOB / Facility Costs |
|---|---|---|---|---|---|
| J102 | B,C | 26.00 | 28.50 | 28.50 | Facility Costs J102 26.00; SOB J102 H 22.40 / **P 28.50** |
| J103 | B,C | 51.00 | 38.05 | 38.05 | Facility Costs 51.00; SOB P 38.05 |
| X001 | B,C (X) | 37.40 | **0.00** | 14.45 | Facility Costs 37.40; SOB P 14.45 |
| X091 | B,C (X) | 27.40 | 0.00 | 11.70 | Facility Costs 27.40; SOB P 11.70 |
| J135 | B,C | 56.65 | 28.85 | 28.85 | Facility Costs 56.65; SOB P 28.85 |
| J894 | B only | 80.10 | 49.90 | 49.90 | Facility Costs 80.10; SOB P 49.90 |
| E450 | B,C | 15.45 | 8.95 | 8.95 | Facility Costs 15.45; SOB P 8.95 |
| C998 | B,C | 96.80 | 60.00 | 60.00 | SOB C998B 96.80, C998C 60.00 (special-visit premium) |
| G176 | B only | 167.13 (gp 334.25) | 0 | 0 | not cross-checked |
| R441 (ordinary) | no | 103.28 | 127.68 | 127.68 | SOB R441: Asst **8** units, fee 681.15, Anae **8** units; 8 × $12.91 = 103.28, 8 × $15.96 = 127.68 |
| E005 | C only | 77.46 | 95.76 | 95.76 | 6 × 12.91 / 6 × 15.96 (unit-based values) |

Findings:

- For every exception code sampled, positions 32-42 equal the technical (B) fee and positions 65-75 equal the
  professional (C) fee.
- X codes have nothing in positions 54-64 (anaesthetist), so the C source has to be 65-75 (non-anaesthetist), as the
  brief chose. For J codes the two columns are equal.
- For an ordinary code (R441), the B/C columns hold base units priced at the unit fee (assistant $12.91, anaesthetist
  $15.96, SOB lines 3930 and 4189). That is not the amount of one claim, so the flat-value Keep line is right.
- J894 has a non-anaesthetist amount (49.90), but §4.11 lists only J894B, so J894C keeps the flat value. That follows
  the spec and the brief (`J894 C false`).
- The test value J151 non-anaes 30.00 is synthetic; the real file has 21.45. That does not matter, because the test is
  about the empty B column.

## What I implemented

- **New** `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/FeeCodeSuffixExceptions.java`
  - A static noun class with a CARLOS header and `@since 2026-12-10`. `hasOwnFee(String, char)` returns false for a
    null code, a code that is not 4 characters, or a suffix other than `'B'`/`'C'`, and true for a leading `'X'`.
  - It then checks the B-only, C-only and B+C sets, and finally the inclusive ranges. A range applies only when the
    3-digit part is ASCII digits.
  - The lists match the brief and `docs/billing/moh-tech-spec-health-care-systems-manual.md` §4.11 (lines
    1613-1655, cited in the Javadoc).
- **`FeeScheduleImportService.previewLine`**
  - B and C now go through `suffixFee`. An exception code takes `assistantCompFee()` (B) or `nonAnaesthetistFee()`
    (C) and never the flat value. Other codes take the flat value as before.
  - A row is proposed only when the chosen fee is non-zero. Own-fee rows therefore appear with the boxes unticked
    (D2-2), and none appears for a zero file amount.
  - The rows still pass through Task 22's `compareBillingCode` filters and its same-date/termination logic.
  - The A row is unchanged (D2-3: X001A 37.40).
- **JSP** `ScheduleOfBenefitsUpload.jsp`: `<br/><small><fmt:message key="...sobUpload.ownFeeCodesNote"/></small>` under
  the two flat-fee boxes, inside the same div. No `lang="en"` in the page.
- **i18n**: `oscar.billing.CA.ON.billingON.sobUpload.ownFeeCodesNote` is in all five bundles, right after the later of
  `updateAssistantFees`/`updateAnaesthetistFees` (en 10017, es 7369, fr 10357, pl 9902, pt_BR 8349). The texts are
  the brief's, verbatim, with every non-ASCII character (accents, Polish letters, `§`) written as `\uXXXX`.
- **Docs** `docs/billing-ontario-module.md`:
  - a package-map line for `FeeCodeSuffixExceptions.java`;
  - a bullet after Task 22's D3 bullet. It covers the §4.11 rule, the 32-42/65-75 mapping, rows proposed with the
    boxes unticked, no row for a zero amount, the unchanged A rule, and R441 as an example of unit-valued columns.
  - The bullet's basis: layout not obtained, sample matches, and the ontario.ca page with the 2026-04-01 SOB and
    2026-08-14 Facility Costs PDFs.

## Tests

`FeeCodeSuffixExceptionsUnitTest` (new; `@Tag("unit") @Tag("billing")`):

- `shouldMatchSpecException_forCodeAndSuffix` has 56 `@CsvSource` rows. They cover:
  - all 16 plan cases;
  - range edges (J099, J498/J499, J507/J508, J601/J602, J689/J690, J889/J890, Y602/Y689/Y802/Y889/Y890);
  - each list shape (B-only, C-only, B+C, X);
  - a wrong length (J10, J1000), a lower-case suffix and a lower-case code.
- `shouldReturnFalse_forNullCode`.
- `shouldReturnFalse_forNonAsciiDigitsInARange` uses Arabic-Indic digits.
- 58 tests in total.

`FeeScheduleImportServiceUnitTest` gained the `feeLine(...)` and `prices(result)` helpers and 7 tests:

- the 4 tests the plan names:
  - `shouldTakeTechnicalAndProfessionalFeesFromTheFile_forASuffixExceptionCode`
  - `shouldKeepTheOperatorsFlatValue_forAnOrdinaryAssistantCode` (Keep)
  - `shouldProposeNoTechnicalRow_whenTheFileHasNoAmountForAnExceptionCode`
  - `shouldProposeOwnFeeRows_withoutTheFlatFeeBoxesTicked`
- 3 additional tests:
  - `shouldTakeTheProfessionalFeeFromTheNonAnaesthetistColumn_forARadiologyCode`: real X001 values, with anaes empty
    and non-anaes 14.45. It pins the 65-75 choice and D2-3 (X001A 37.40).
  - `shouldTakeOnlyTheListedSuffixFromTheFile_forACodeExemptForBOnly`: G176B 167.13 from the file, G176C at flat
    15.00.
  - `shouldProposeTheFilesFee_whenAnExceptionCodeWasStoredAtTheFlatValue`: a stored J102B at 5.00 is corrected to
    26.00 under "changed fees" (diff 21.00). This is the path for clinics that already imported the wrong value.

There are no refusal paths in this change: nothing new is refused. The visible part, the hint and the J102/R441
preview, is already planned in Task 46's browser check (plan row D2). That check should also assert that the
`ownFeeCodesNote` text renders under the flat-fee boxes.

### RED

1. `mvn -B -ntp -q test -Dtest='FeeCodeSuffixExceptionsUnitTest,FeeScheduleImportServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
   gave exit 1, a test compilation failure:
   `FeeCodeSuffixExceptionsUnitTest.java:[104,20] cannot find symbol  symbol: variable FeeCodeSuffixExceptions`.
   That was expected, because the class did not exist yet.
2. To see the behavioural failures, I moved `FeeCodeSuffixExceptionsUnitTest` aside temporarily and ran
   `-Dtest='FeeScheduleImportServiceUnitTest'` with the same flags. Result: `Tests run: 42, Failures: 6`. The R441
   Keep test passed. The failures were the ones the brief predicts:
   - J102: `{"J102A"="26.00", "J102B"="5.00", "J102C"="7.00"}`, where `J102B=26.00, J102C=28.50` was expected.
   - J151: `{"J151B"="12.00"}`, where `["J151C"="30.00"]` was expected.
   - Boxes unticked: `{"J102A"="26.00"}`, size 1, where 3 were expected.
   - X001, G176 and the stored-at-flat correction also failed. The correction produced an empty change list,
     because the flat value 5.00 equalled the stored value.

### GREEN and Keep

`mvn -B -ntp -q test -Dtest='FeeCodeSuffixExceptionsUnitTest,FeeScheduleImportServiceUnitTest,ScheduleOfBenefitsActionsUnitTest,ScheduleOfBenefitsUpdate2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1 && bash scripts/check-i18n-properties.sh`
exited 0 and every suite passed with 0 failures, 0 errors and 0 skipped:

| Suite | Tests |
|---|---|
| `FeeCodeSuffixExceptionsUnitTest` | 58 |
| `FeeScheduleImportServiceUnitTest` | 42 |
| `ScheduleOfBenefitsActionsUnitTest` | 16 |
| `ScheduleOfBenefitsUpdate2ActionUnitTest` | 14 |

The i18n audit shows 100% coverage and clean encoding for all locales. The suites include all of Task 22's tests,
plus `shouldLeavePercentagePremiumOutOfThePreview_whenTheFileListsItsPlaceholderPrice` and
`shouldCarryTheCodeSettingsForward_whenANewPriceIsApplied`. The two `ERROR ... ScheduleOfBenefitsUpload2Action`
log lines in the output come from Task 22's existing bad-file tests, which exercise that path on purpose.

`bash scripts/lint/check-bdd-test-naming.sh`: passed (615 files).

## Files changed

- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/FeeCodeSuffixExceptions.java` (new)
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/FeeScheduleImportService.java`
- `src/main/webapp/WEB-INF/jsp/billing/CA/ON/ScheduleOfBenefitsUpload.jsp`
- `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties` (+1 line each)
- `docs/billing-ontario-module.md`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/FeeCodeSuffixExceptionsUnitTest.java` (new)
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/FeeScheduleImportServiceUnitTest.java`

## Self-review

- **Completeness against the brief:** every listed file is changed, the i18n texts are verbatim, the docs bullet and
  package-map line are in place, and the Step 0 outcome is recorded.
- **Coverage:** every new executable line and branch outcome is executed by the tests, including the non-ASCII digit
  branch, the length, suffix and null guards, each set, and each range edge. In `previewLine`, both arms of
  `suffixFee` run for B and for C, and both zero and non-zero amounts are tested.
- **Rules:**
  - no security checks touched;
  - no logging added and no PHI;
  - JSP output is a `fmt:message` with a fixed key;
  - no new `catch`;
  - layer naming: a static domain noun class with a private constructor.
- **No overbuilding:** case folding is deliberately left out (Ministry codes are upper case).

## Concerns

- The column mapping is empirical. The Ministry layout PDF hit the rate limit on both attempts, so the evidence is the
  sample matches above. A future maintainer who obtains `fsm_layout.pdf` should confirm that positions 32-42 and 65-75
  are the technical and professional fees.
- A clinic that imported earlier with the flat values holds wrong J/X B/C rows, for example J102B 5.00. The next
  "changed fees" or "force" upload proposes the correction, as the added test shows. There is no automatic
  migration, which matches "No schema change".
- Coverage floor records for the new and changed sources are left to Task 51, as planned.

---

## Fix round 1

### Finding 1 (Important): X411C proposed at 0.00. The premise does not hold.

**What the parser does.** `parseLine` reads every fee column through `BillingMoney.ohipFeeAmountLegacyBigDecimal`, which is
`BillingAmounts.ohipFeeAmount`: `decimal(raw).movePointLeft(4).setScale(MONEY_SCALE /*2*/, RoundingMode.HALF_UP)`.

- The file's `00000000001` therefore becomes **0.00** at parse time, not 0.0001. That is already the value
  `persistBillingCode` would store, because `BillingMoney.format` also uses HALF_UP to 2 places.
- `BillingMoney.isNonZero(0.00)` is false, so no X411C row is proposed.
- The A path is the same: `firstNonZero` sees 0.00 everywhere, and a new code with a zero fee returns null.
- The rule the coordinator asked for (propose only when the stored amount is greater than 0.00) is therefore already
  the code's behaviour.

**Reuse of the percentage-premium rule:** that rule (`isPercentageCode`: a stored value of `.00` or blank) tests a
stored row, not a file amount, so it does not fit here.

**Changes made:**

- No code guard was added, because it would be dead code.
- I added a Javadoc paragraph on `suffixFee` that records the contract: amounts are read at the stored scale, so the
  X411C $0.0001 placeholder gets no row.
- New test `shouldProposeNoRow_whenAnExceptionCodesFileAmountIsASubCentPlaceholder`. It uses the X411 line verbatim
  from `fsm.txt` with "new codes" and "force" ticked and flats 5.00/7.00. It asserts no validation errors and no
  changes. It passes on the current code.

**Mutation check (to show the test is not vacuous):**

- I temporarily changed the C column parse to `new BigDecimal(rawLine.substring(64, 75)).movePointLeft(4)`, which
  does not round.
- `mvn ... -Dtest='FeeScheduleImportServiceUnitTest#shouldProposeNoRow_whenAnExceptionCodesFileAmountIsASubCentPlaceholder'`
  then gave exit 1:
  `Expecting empty but was: [FeeScheduleChange[feeCode=X411C, oldPrice=null, newPrice=0.00, ... (non-a:0.0001) ...]]`.
- I then restored the source; `git diff` shows only the Javadoc change. So the test pins the rounding contract that
  prevents the 0.00 row.

**Sub-cent scan.** Script: `/tmp/claude-0/s/964493108428/scratchpad/t23/subcent.py`. It reads the code sets and
ranges straight from `FeeCodeSuffixExceptions.java` (B_AND_C 25, OWN_B 71, OWN_C 38, 8 ranges) and checks every line
of `fsm.txt`.

- It looks for §4.11 B (32-42) or C (65-75) amounts that are non-zero but not whole cents.
- Exactly one hit: **X411C**, effective 20200401, open-ended, `00000000001` ($0.0001, rounds to 0.00).
- X411B is 0, so no B placeholder exists.

### Finding 2 (Minor): C-side twin of the stored-at-flat correction

New test `shouldProposeTheFilesProfessionalFee_whenAnExceptionCodeWasStoredAtTheFlatValue`:

- A stored J102C at 7.00, with the request on "changed fees" and anaesthetist flat 7.00.
- It asserts a single change, J102C, from 7.00 to 28.50, with diff 21.50 and `newCode` false.
- It passes.

### Runs

The brief's Step 4 command plus `bash scripts/check-i18n-properties.sh` exited 0. Every suite had 0 failures, 0 errors
and 0 skipped:

| Suite | Tests |
|---|---|
| `FeeCodeSuffixExceptionsUnitTest` | 58 |
| `FeeScheduleImportServiceUnitTest` | 44 (+2) |
| `ScheduleOfBenefitsActionsUnitTest` | 16 |
| `ScheduleOfBenefitsUpdate2ActionUnitTest` | 14 |

The i18n audit reports "All locale files are in sync and encoding is clean". `check-bdd-test-naming.sh` passed.

### Files

- `FeeScheduleImportService.java`: Javadoc only.
- `FeeScheduleImportServiceUnitTest.java`: +2 tests.
