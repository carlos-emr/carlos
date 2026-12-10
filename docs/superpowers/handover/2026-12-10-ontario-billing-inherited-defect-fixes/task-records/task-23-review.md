# Task 23 review: Schedule of Benefits section 4.11 B/C exception fees (#7154 D2)

Reviewed: `dfe9c9bbff..5e55253a80` (one commit, 11 files), from the review package diff. Read-only. No suite re-run.

### Spec Compliance
- ✅ Spec compliant. Every file the brief lists has its hunk: the new `FeeCodeSuffixExceptions.java`, `FeeScheduleImportService.previewLine`, the JSP, all five bundles, `docs/billing-ontario-module.md` (bullet and package map), the new `FeeCodeSuffixExceptionsUnitTest` and `FeeScheduleImportServiceUnitTest`.
- ✅ **Code sets and ranges against the spec, code by code** (`docs/billing/moh-tech-spec-health-care-systems-manual.md:1613-1655`):
  - Check 1: I parsed every cell of the spec table and expanded each "TO" row. That gives 1448 (code, suffix) pairs plus the "XB / XC" rule.
  - Check 2: I took `B_AND_C`, `OWN_B`, `OWN_C` and `RANGES` straight from `FeeCodeSuffixExceptions.java:49-79` and reimplemented `hasOwnFee`.
  - Check 3: I compared the two over every code `[A-Z]000-[A-Z]999` × {B, C}. Result: **0 mismatches**. No code is missing or extra, and no list has duplicates (B_AND_C 25, OWN_B-only 46, OWN_C-only 13).
  - Check 4: A raw token grep of the section (102 tokens) shows every cell was parsed.
  - Spot checks:
    - G-list (33 codes) ✓.
    - Z-list Z431/434/439-443/448/449 ✓.
    - J489 is C-only and J490-J498 take both B and C (`:72-73`) ✓.
    - J894 is B-only ✓.
    - P015 is C-only ✓.
    - Every X code takes both suffixes (`:97`) ✓.
- ✅ `hasOwnFee` guards (`FeeCodeSuffixExceptions.java:93-109`):
  - A null code, a length other than 4, or a suffix other than B/C returns false.
  - A leading `X` returns true.
  - Ranges apply only to ASCII digits (`codeNumber`, `:111-122`).
  - `FeeScheduleLine.feeCode()` is always `rawLine.substring(0, 4)` (`FeeScheduleImportService.java:403`), so the length guard never drops a real code.
- ✅ `previewLine` (`FeeScheduleImportService.java:149-161`, `suffixFee` `:178-180`):
  - B ← `assistantCompFee()` and C ← `nonAnaesthetistFee()` only for exception codes. The flat value is never used for them, and a zero amount gives no row.
  - Ordinary codes keep the flat branch.
  - The A rule is unchanged (`:147`).
  - Rows still go through `compareBillingCode`, which keeps Task 22's filters and same-date/termination logic.
  - D2-2 holds: the own-fee path does not depend on the boxes being ticked.
- ✅ Brief tests:
  - All 16 `@CsvSource` cases are present, plus `null` (`FeeCodeSuffixExceptionsUnitTest.java:21-36`, `:108-110`).
  - All four named service tests match their brief inputs and expectations (`FeeScheduleImportServiceUnitTest.java` diff `:644-693`). `containsExactly` on the ordered map proves "none at 5.00 or 7.00".
- ✅ i18n:
  - Each key sits right after the later of the two `update*Fees` keys in each bundle. In fr that is `updateAssistantFees`.
  - I decoded all five values and compared them with the brief: all are verbatim and pure ASCII with `\uXXXX` escapes.
- ✅ JSP: `<br/><small><fmt:message .../></small>` sits inside the flat-fee div (`ScheduleOfBenefitsUpload.jsp:154`). It is a fixed key, so no encoding issue.
- ✅ Docs:
  - There is a package-map line.
  - The bullet follows Task 22's bullet and records the Step 0 outcome and the empirical basis.
  - I checked the bullet's sample values against `fsm.txt`, `facility.txt` and `sob.txt`. J102 26.00/28.50, J103 51.00/38.05, X001 37.40/14.45 (anaes 0), J135 56.65/28.85, J894 80.10/49.90, E450 15.45/8.95 and C998 96.80/60.00 all match.
- ✅ Commit:
  - The subject is `fix(billing): ... (#7154 D2)`.
  - The trailer block is exactly the controller's three lines, with one `Signed-off-by` (no `-s` duplicate).
  - No model name appears outside the trailer.
- ⚠️ Cannot verify from diff:
  - The RED/GREEN runs and the i18n audit are claimed, not re-run. The report's counts are consistent with the diff: 56 CSV rows + 2 = 58, and 7 new service tests.
  - The controller should confirm that Task 46's browser check gets the `ownFeeCodesNote` assertion and the J102/R441 preview, as the report proposes.
  - Coverage floors are deferred to Task 51, as planned.

### Strengths
- **Mapping check on the whole file.** I scanned every current (open-ended) line of the 2026-11 Fee Schedule Master for exception codes:
  - 412 B rows and 443 C rows get a file amount.
  - The 100 B / 35 C rows with a zero amount are consistently professional-only codes (J151, J186-J189, J290, X121, X4xx) or technical-only codes (J318, J319, J323, X166).
  - So "no row when zero" is the right behaviour, not a lost price.
  - X121-X475 have an empty anaesthetist column and a non-zero non-anaesthetist column, which confirms that C must come from positions 65-75.
- **B-only codes behave as the design expects.** G176 B 167.13 is half of 334.25, and Z431 B 32.13 is half of 64.25. Z431 C is 6 × 15.96 units, and the class leaves it on the flat value, as §4.11 requires.
- **Small, readable class.** The data is split cleanly from the lookup, and the `SuffixRange` record mirrors the spec's "TO" rows one for one. The Javadoc explains why the rule exists, not just what it does.
- **Extra tests go beyond the brief:**
  - X001 with an empty anaesthetist column (`:696-708`) pins the 65-75 choice.
  - G176 B-only (`:711-722`).
  - Correction of a J102B stored at the flat value (`:725-744`), which is the upgrade path for clinics that already imported.
  - Range-edge rows, plus the length, lower-case and non-ASCII-digit guards.

### Issues
#### Critical (Must Fix)
- None.

#### Important (Should Fix)
- None. The code sets and ranges match the spec text exactly. See the 0-mismatch check above.

#### Minor (Nice to Have)
- `FeeScheduleImportService.java:157-161` with `BillingMoney.isNonZero` (`BillingMoney.java:204-206`): a sub-cent file placeholder now reaches the B/C path.
  - The 2026-11 file has `X4112020040199999999...` with anaesthetist = non-anaesthetist = `00000000001` ($0.0001).
  - Because X411 is an X code, a "Show new codes" upload now proposes X411C at 0.0001. `persistBillingCode` would store that as `"0.00"` (`BillingMoney.format`, HALF_UP to 2 places).
  - It is a single defunct line, and the A path already treats sub-cent amounts as non-zero. Fix: treat amounts that round to 0.00 as zero in `suffixFee`/`isNonZero`, or record it for the whole-branch review.
- `FeeScheduleImportServiceUnitTest.java` diff `:725-744`: the stored-at-flat correction is tested for B only. A matching C case (J102C stored at 7.00 → 28.50) would pin the other arm on the "changed fees" path. Coverage of the arm itself is already met.

### Assessment
**Task quality:** Approved
**Reasoning:** The §4.11 code sets and ranges match the specification exactly: I checked every code and suffix mechanically and found 0 mismatches. The column mapping holds across the whole current Fee Schedule Master, and the brief's behaviour, tests, i18n, docs and commit trailers are all in place. The only findings are a Minor sub-cent placeholder edge case and one missing symmetric test.
