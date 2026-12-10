# Task 11 report: correction line matching and header fixes (A6)

**Status:** DONE_WITH_CONCERNS
**Commit:** `e1f2ce76fc` fix(billing): match correction lines one to one and refuse unpriced codes (#7154 A6)
**Base:** `49a770dcaf`

## What was implemented

`BillingCorrectionService`:
- **Matching (`updateBillingItems`).** Posted rows are matched one to one against the *active* stored
  lines only, sorted by id: pass 1 takes the first untaken line with equal serviceCode, serviceCount and
  fee strings, and pass 2 takes the first untaken line with an equal code. An unmatched row is appended.
  Any active line left untaken is `markDeleted()` (Keep: soft delete, the row stays). Deleted lines are
  never matched, so they stay D. The update body is unchanged except that the `DEFUNCT_FEE` guard was
  dropped from the unit-rescale condition, which nothing in this path can produce any more.
  `DEFUNCT_FEE` itself stays because other classes use it.
- **Pricing.** The posted amount is trimmed, and null is treated as blank.
  - A blank amount whose code is unknown (both lookups null) or terminated before the service date
    throws `BillingCorrectionRefusedException(ITEM_FEE_UNAVAILABLE, refusableCode(code))`.
  - A non-blank amount that `new BigDecimal` rejects throws the same refusal.
  - The new `refusableCode` returns the code only when it matches `[A-Za-z0-9_]{1,10}`; otherwise it
    returns null.
- **`hasInvoiceChanged`.** Every pair, including status and the two date strings, now goes through
  `differs(stored, posted)`, which is `!Objects.equals(nullToEmpty(stored), nullToEmpty(posted))`.
  `oldStatus` is read as `"thirdParty".equals(request.getParameter("oldStatus"))`.
- **Provider and RMA.** `billingProvider = providerDao.getProvider(posted provider_no)`. When it is null,
  the existing "provider not found" `BillingValidationException` is thrown. The OHIP and RMA numbers both
  come from `billingProvider`, and the old mismatch block is deleted. *Placement deviation:* the lookup
  and throw run just before the audit-trail snapshot rather than at the old line 429. This follows the
  existing comment rule ("Parse input dates BEFORE writing the audit-trail row so a BVE on bad input
  leaves no orphan repo entry"). A unit test pins that no audit row is written.
- **Status D (`updateInvoice`).** After the total recompute and before `merge`, every active item of a
  status-D bill is `markDeleted()`. The header total is kept.
- **Javadoc.** The `updateInvoice` Javadoc now names the item-fee refusal.

`BillingONItem.equals`: the natural-key fallback adds `&& isDeleted() == item.isDeleted()`. A new
Javadoc says so and notes that `hashCode` is unchanged; the contract still holds.

## Tests

New `BillingCorrectionServiceRefusalUnitTest` (unit, billing, extends `CarlosUnitTestBase`, 14 tests):
- The brief's 7 tests: terminated code, unknown code, non-code `<b>X</b>` (argument null), "defunct"
  amount, unchanged header with NULL fields (submitClose, no header audit row), RMA from the new
  provider, and unknown provider (no merge, and also no audit row).
- Extras:
  - an amount of spaces on an unknown code is refused;
  - no `billingamount` parameter at all is refused (covers the null branch);
  - an over-long code is refused without being named;
  - a blank amount on a current code is priced from the schedule × units (67.40);
  - a typed amount with spaces is stored trimmed;
  - a status-only change still writes the header audit row;
  - a visit-date-only change still writes the header audit row.

`BillingCorrectionServiceIntegrationTest` (H2):
- New helpers: the overload `persistItem(code, units, fee, status)` (the 3-argument version passes "O"),
  `postRow`, `reloadWithItems` and `itemWithId`. The overload merges the header first, because the
  previous call's `clear()` detached it; that is what makes two `persistItem` calls in one test work.
- The brief's 4 tests: `shouldAddANewLine_whenACodeIsPostedAgainAfterItsLineWasDeleted`,
  `shouldCorrectEachLine_whenTwoLinesShareACode`, `shouldSoftDeleteTheLine_whenACorrectionRemovesIt`
  (Keep) and `shouldMarkEveryLineDeleted_whenTheBillIsDeleted`.
- Extras:
  - `shouldMatchTheExactLineFirst_whenTwoLinesShareACodeAndArePostedInAnotherOrder` pins pass 1;
  - `shouldKeepAnEarlierDeletedLine_whenTheBillIsDeleted` covers the `isActive()` false branch of the
    status-D loop;
  - `shouldAddANewLine_whenACorrectionAddsACode` covers the no-match/append path and a pass-2 code
    mismatch.

`BillingCorrectionSettlementTransactionIntegrationTest` (real transaction proxy, H2):
- New `shouldRollBackTheHeaderChange_whenALineHasNoFeeToTake`. The header is changed (status S, comment)
  before a Z999Z blank-amount row is refused. After the refusal the bill is still O, the comment is null,
  the total is 100.00, nothing is paid, the one line is unchanged and there are no payment rows.

`BillingONItemEqualsContractUnitTest`:
- The brief's 2 tests: `shouldNotEqual_whenOnlyOneItemIsDeleted` and
  `shouldEqual_whenBothItemsAreDeletedWithTheSameNaturalKey`.
- An extra `shouldEqual_whenBothIdsMatchAndOnlyOneItemIsDeleted` pins that the flag applies only to the
  fallback.

`bash scripts/lint/check-bdd-test-naming.sh`: passed (605 files).

## TDD evidence

**RED.** Command:

```
mvn -B -ntp -q test -Dtest='BillingCorrectionServiceIntegrationTest,BillingCorrectionServiceRefusalUnitTest,BillingONItemEqualsContractUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1
```

Result: `Tests run: 55, Failures: 12, Errors: 2, Skipped: 0`. Every failure was predicted by the brief.

- `shouldAddANewLine…`: expected "D" but was "O". The deleted 99.00 line was matched and revived, which
  is what gave 60.00.
- `shouldCorrectEachLine…`: expected "1" but was "3", so line a became 3/60.00.
- `shouldMarkEveryLineDeleted…`: the item stayed O.
- Refusal tests (terminated code, unknown code, spaces, non-code, too long, "defunct"):
  - unknown, spaces, non-code and too long failed with `IllegalArgumentException` from `setFee`
    ("BillingONItem fee is not a valid BigDecimal");
  - terminated and "defunct" failed with the generic `BillingValidationException` "one or more item fees
    could not be parsed".
- `shouldSaveTheCorrection_whenAnUnchangedHeaderHasNullFields`: NPE (`getParameter("oldStatus")` is
  null, then `.equals`).
- `shouldTakeTheRmaNumber…`: expected "0002" but was "0001".
- `shouldRefuseTheCorrection_whenThePostedProviderIsUnknown`: failed. The provider check threw, but only
  after `createBillingONCHeader1Entry`, and the test asserts that no audit row is written.
- `shouldStoreTheTrimmedAmount…`: `IllegalArgumentException` (" 45.00 " was not trimmed).
- `shouldNotEqual_whenOnlyOneItemIsDeleted`: the two items were equal.

`shouldSoftDeleteTheLine` (Keep) passed before the change, as expected. So did the pricing and header
audit characterisation extras.

**GREEN.** Command: the same, plus `BillingCorrectionSettlementUnitTest`,
`BillingCorrectionSettlementTransactionIntegrationTest`, `BillingONCHeader1UnitTest` and
`BillingONItemUnitTest` (the brief's Step 4), and three more correction tests:
`BillingCorrectionServiceValidationThrowsUnitTest`, `BillingCorrectionServiceLineTotalUnitTest` and
`UpdateBillingOnCorrection2ActionUnitTest`, plus `BillingCorrectionRefusedJspIntegrationTest`.

Result: exit 0, 176 tests, 0 failures, 0 errors, 0 skipped.

| Test class | Tests |
| --- | --- |
| BillingCorrectionServiceIntegrationTest | 31 |
| BillingCorrectionServiceRefusalUnitTest | 14 |
| BillingONItemEqualsContractUnitTest | 13 |
| BillingCorrectionSettlementUnitTest | 20 |
| BillingCorrectionSettlementTransactionIntegrationTest | 4 |
| BillingONCHeader1UnitTest | 39 |
| BillingONItemUnitTest | 21 |
| BillingCorrectionServiceValidationThrowsUnitTest | 12 |
| BillingCorrectionServiceLineTotalUnitTest | 10 |
| UpdateBillingOnCorrection2ActionUnitTest | 8 |
| BillingCorrectionRefusedJspIntegrationTest | 4 |

The Keep tests are all green:
- `shouldSoftDeleteTheLine_whenACorrectionRemovesIt`;
- `shouldScaleTheUnitFee_whenOnlyTheUnitCountIsCorrected`;
- `shouldKeepTheTypedLineTotal_whenTheAmountIsCorrectedWithTheUnitCount`;
- `shouldPriceTheNewUnitCountOnce_whenTheAmountIsClearedWithTheUnitCount`;
- the 10 existing equals-contract tests;
- Task 10's tests.

The H2 integration tests did not skip.

## Files changed

- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionService.java`
- `src/main/java/io/github/carlos_emr/carlos/commn/model/BillingONItem.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionServiceRefusalUnitTest.java` (new)
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionServiceIntegrationTest.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionSettlementTransactionIntegrationTest.java`
- `src/test/java/io/github/carlos_emr/carlos/commn/model/BillingONItemEqualsContractUnitTest.java`

## Self-review

- **Brief coverage.** Every bullet of Step 3 is done. There is one deliberate deviation: the provider
  lookup runs before the audit row, as described above. Besides `nullToEmpty`, there is one small extra
  helper, `differs`, which keeps the 13 comparisons readable.
- **Coverage.** I traced every changed executable line and branch outcome to a test:
  - the null amount, the blank amount and the non-numeric amount;
  - an unknown code, a terminated code and a current code;
  - both outcomes of `refusableCode`;
  - pass-1 and pass-2 hits and misses, and the append path;
  - the soft delete;
  - the status-D loop with an active line and with an already-deleted line;
  - both outcomes of `differs` and `nullToEmpty`;
  - the provider: null and found.

  I removed the unreachable `code != null` from `refusableCode`, because the posted code is checked
  non-empty before it gets there. Task 51 measures coverage.
- **Security and PHI.**
  - The refusal argument is a service code, and only a plain code (`[A-Za-z0-9_]{1,10}`) is named.
  - The page already encodes the argument with `<carlos:encode>`.
  - The provider-not-found message keeps the existing `LogSafe.sanitize`.
  - No new log lines.
  - No PHI.
- **SpotBugs.** The validation `new BigDecimal(fee);` follows the same pattern as
  `BillingONItem.setFee:181`.
- **Nothing else** relies on the `BillingONItem.equals` natural-key fallback in main code. I checked for
  list `contains`/`indexOf`/`remove` and for hashed sets of items.

## Concerns

1. **A later save of a status-D bill can zero its total.** After this change a deleted bill has only D
   lines. The correction page lists only active lines (`BillingOnCorrectionRenderComposer:318`), so a
   later save of that bill posts no rows. `recomputeTotalFromItems` then sums no active items, and the
   header total becomes 0.00. That happens whether the bill stays D (say, only the comment is edited) or
   is reopened to O.
   - Before this change the lines stayed O, so a re-save kept the total.
   - The brief's A6-2 ("header total is kept when a bill is set to status D") holds for the save that
     deletes the bill. It does not hold for a later save.
   - I did not add a guard, because the brief does not ask for one.
   - A possible one-line guard: skip the total update when the bill's new status is D.
   - The controller should decide, or note it in #7163.
2. **Legacy NULL item fields can still NPE.** The existing update body still calls `.equals` on stored
   item fields (`getServiceCount()`, `getFee()`, `getDx()`, `getServiceDate()`). A legacy line with a
   NULL there would NPE. The brief keeps that body "unchanged", so I left it as it is.

---

## Fix report (controller rulings on concerns 1 and 2)

**Commit:** `3f9917c37f` fix(billing): keep a deleted bill's lines and compare legacy NULL line fields safely (#7154 A6)

### Ruling 1: deleting a bill leaves its lines as they are

**What changed**
- Removed the status-D block in `updateInvoice` that marked every active line deleted. Behaviour is now
  as it was before this task.
- In its place is a comment saying why the lines are left alone: the page lists only active lines, so
  marking them D would zero the total on a re-save and lose the lines on un-delete, and nothing records
  which lines to restore.
- The commit body says this part of A6 is deferred because un-delete depends on it.
- Everything else in A6 is kept: one-to-one matching, `isDeleted()` in `BillingONItem.equals`, the
  ITEM_FEE_UNAVAILABLE refusal, null-safe `hasInvoiceChanged`, and the RMA fix.

**Tests that pin the kept behaviour**
- `shouldMarkEveryLineDeleted_whenTheBillIsDeleted` and `shouldKeepAnEarlierDeletedLine_whenTheBillIsDeleted`
  are replaced in `BillingCorrectionServiceIntegrationTest` (H2) by two tests:
  - `shouldLeaveTheLinesActiveAndKeepTheTotal_whenTheBillIsDeletedAndSavedAgain`. A D save leaves the
    header D with its total of 30.00 (A6-2), and the line stays active at 30.00. A second save of the
    D bill (comment changed) keeps the total at 30.00 and the line active.
  - `shouldRestoreTheLinesAndTotal_whenADeletedBillIsUndeleted`. A D save, then D→O posting the same
    row: the header is O with a total of 30.00, and the same line id is O at 1 unit, 30.00.

**Docs:** no Javadoc or doc text said deleting a bill deletes its lines. `docs/billing-ontario-module.md`
§5.3 only defines the D marker, so it was not changed. The only wording to remove was my own comment.

### Ruling 2: legacy NULL line fields

**What changed**
- In the item-update code of `updateBillingItems`, the audit comparisons now use `Objects.equals` for
  stored units, fee and dx.
- The service-date comparison now uses a new null-safe `differentDay(Date, Date)`.
- The unit-rescale condition reuses `unitsChanged`, the null-safe units comparison.
- `lineTotalForChangedUnits` already returns the posted fee when a stored value is NULL.
- Fee is compared as a string, which is unchanged behaviour: any textual change still writes the audit
  row.

**Tests**
- `shouldSaveThePostedValues_whenTheStoredLineHasNullFields` (H2): the stored line has NULL units, fee,
  dx and service date, set with a bulk JPQL UPDATE. Posting 2 units at 40.00 stores 2, 40.00, dx 250 and
  a service date, with a total of 40.00 and an item audit row.
- `shouldSaveTheLine_whenALegacyBillHasNoBillingDate` (unit): the bill has a NULL billing date, so the
  page posts a blank date and an unchanged line. This covers the path where the stored date is set but
  the posted date is null. The save gives submitClose, the line's date is now null, and an audit row is
  written.

### RED (against the previous commit's service, with the new tests)

- `shouldLeaveTheLinesActive…`: failure at :753 (the line was D).
- `shouldRestoreTheLinesAndTotal…`: failure at :788.
- `shouldSaveThePostedValues…`: NPE, "Cannot invoke String.equals(Object) because the return value of
  BillingONItem.getServiceCount() is null".
- `shouldSaveTheLine_whenALegacyBillHasNoBillingDate`: NPE in `Date.compareTo` ("date is null").

### GREEN

Command:

```
mvn -B -ntp -q test -Dtest='BillingCorrectionServiceIntegrationTest,BillingCorrectionServiceRefusalUnitTest,BillingONItemEqualsContractUnitTest,BillingCorrectionSettlementUnitTest,BillingCorrectionSettlementTransactionIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1
```

Result: exit 0, 84 tests, 0 failures, 0 errors, 0 skipped.

| Test class | Tests |
| --- | --- |
| BillingCorrectionServiceIntegrationTest | 32 |
| BillingCorrectionServiceRefusalUnitTest | 15 |
| BillingONItemEqualsContractUnitTest | 13 |
| BillingCorrectionSettlementUnitTest | 20 |
| BillingCorrectionSettlementTransactionIntegrationTest | 4 |

The BDD naming lint passed.

### Notes

- In `differentDay`, the case where both dates are NULL is not exercised. It is one boolean expression
  (`stored != posted`), so it has no separate branch.
- A blank posted appointment date against a bill that has a stored billing date still NPEs in
  `BillingONCHeader1.setBillingDate(null)`. That bug predates this task and is outside these rulings. I
  did not touch it.

---

## Fix report, round 2 (review: same-code pairing, plus folded items)

**Commit:** `e52083a1c7` fix(billing): pair correction rows with the lines they were rendered from (#7154 A6)

### Important: rows are paired with the lines they were rendered from

The correction page gives every row two sets of fields:
- the values it was rendered with, in hidden fields `xml_service_code{n}`, `xml_billing_unit{n}` and
  `xml_billing_amount{n}`, numbered from 1;
- the edited values, in `servicecode{i}`, `billingunit{i}` and `billingamount{i}`, numbered from 0.

Here `n` is `i + 1` (see `billingONCorrection.jsp` :774-791).

`updateBillingItems` is split into two steps.

**`readLineCorrection`** reads, prices and pairs the rows, and writes nothing:
- **Pairing.** For each row, `renderedLine` pairs it one to one with the first unpaired active line whose
  stored code, units and amount equal the rendered values. Stored NULL is read as "", which is what the
  page renders. Lines are taken in ascending id order.
- **Cleared rows still pair.** A row whose code the user cleared is still paired, so pairing follows the
  page order. Its line is then left out of the kept set and soft-deleted.
- **New rows.** A row with no rendered code is a new line.
- **Out-of-date page.** If a row's rendered values match no remaining line, the page is older than the
  bill. **I chose to refuse** with the generic `BillingValidationException`: "Bill change rejected:
  service row N no longer matches this bill, which changed after the page was opened. Nothing was
  saved; reopen the bill and make the correction again." Treating the row as a new line is not clearly
  safe: it could bill a service twice beside the line it was meant to edit. Task 12's version check will
  catch most of these earlier.
- **Removed lines.** Active lines not kept by any non-empty row are collected for soft-delete.

**`applyLineCorrection`** applies the edits:
- Each paired line takes its row's values. Its old values go to the audit trail first.
- `lineTotalForChangedUnits` runs against the paired line's own stored values.
- The row's Settle box sets the paired line's status.
- New rows are appended, and the collected lines are soft-deleted.

**Rendering order.** `BillingOnCorrectionRenderComposer.loadBillItems` now sorts active lines by id, so
the page order and the pairing order agree. It is now package-private so it can be tested.

**Tests.** `BillingCorrectionServiceIntegrationTest` (H2) has a new helper, `renderRow(i, code, units,
amount)`, which posts the hidden rendered values plus the edited fields, as the real page does. New
tests:
- `shouldApplyEachEditToItsOwnLine_whenSameCodeLinesAreEditedIntoEachOthersValues`: the review's exact
  scenario. a=(2, 60.00, O) and b=(3, 90.00, S), with the Settle box ticked in row 2; total 150.00; item
  audit rows for exactly a and b.
- `shouldChangeOnlyTheSecondLine_whenTwoIdenticalLinesShareACodeAndOnlyTheSecondIsEdited`: the first
  line stays (1, 30.00), the second becomes (2, 60.00), the total is 90.00, and only the second line is
  audited.
- `shouldKeepTheStoredLineAndAddAnother_whenANewRowRepeatsItsCode`: a new A007A row beside the stored
  A007A line. The stored line is unchanged, a second line is added at (2, 60.00), the total is 90.00, and
  nothing is audited.
- `shouldRefuseAndChangeNothing_whenARowNoLongerMatchesAStoredLine`: the rendered (2, 60.00) no longer
  matches the stored (1, 30.00). The save is refused naming row 1; the line and the comment are
  unchanged; no header or item audit row is written.

**Existing tests updated to post rendered values.** Before this change the tests posted only the edited
fields. To the new code that is a page with no rendered rows, so every line would be "new". They now
post what the real page posts. The updates:
- `shouldUseCorrectedItemTotal…`, `shouldScaleTheUnitFee…`, `shouldKeepTheTypedLineTotal…` and
  `shouldPriceTheNewUnitCountOnce…`;
- `postUnitCorrection`, which is used by the two third-party settle tests;
- the earlier A6 tests;
- `BillingCorrectionSettlementUnitTest.thirdPartyBillWithItem`;
- the `BillingCorrectionServiceRefusalUnitTest` setUp;
- the two correction posts in `BillingCorrectionSettlementTransactionIntegrationTest`.

Their assertions are unchanged, with two exceptions:
- `shouldMatchTheExactLineFirst_whenTwoLinesShareACodeAndArePostedInAnotherOrder` asserted the old
  pass-1 behaviour (pairing by edited values). That behaviour is the defect, so I replaced the test with
  the review scenario.
- `shouldSoftDeleteTheLine_whenACorrectionRemovesIt` now renders both rows and clears the K005A row, as
  the page does. Its assertions are unchanged.

**Composer test.** `BillingOnCorrectionRenderComposerUnitTest.shouldRenderTheActiveLinesInIdOrder_whenTheBillHoldsThemOutOfOrder`:
lines with ids 9, 1 (D) and 3 render as 3, then 9, with their Settle flags.

### Folded items

**1. Blank appointment date on a bill that has a billing date.** `updateBillingONCHeader1` now refuses
with "Bill correction rejected: the service date is blank; enter the service date and save again." The
check runs before the provider lookup and the audit row. The date is not nulled.
Test: `shouldRefuseTheCorrection_whenTheServiceDateIsBlankOnABillThatHasOne`. It asserts no merge, no
header audit row, and that the billing date is unchanged.

**2. Blank amount with no service date.** The amount is now refused before any schedule lookup, with
"Bill correction rejected: service row N has no amount and the bill has no service date to price it
from; enter the service date or type the amount." I used a validation error, not ITEM_FEE_UNAVAILABLE,
because that message ("no fee ... for this service date, it may have ended") would mislead here. The
wrong comment ("ServiceDate must be valid ... both NPE on null") is rewritten: a blank date parses to
null, typed amounts save without a date, and a blank amount needs one.
Test: `shouldRefuseTheCorrection_whenABlankAmountHasNoServiceDateToPriceFrom`. It asserts no
`searchBillingCode` call and no merge.

**3. Refusals before the header audit row.** `updateInvoice` now runs `readLineCorrection`, which does
all pricing, refusals and pairing, *before* `updateBillingONCHeader1`. A refused line therefore leaves no
header change and no audit row, even in principle.
- New unit test: `shouldWriteNoHeaderAuditRow_whenALineIsRefusedWithAHeaderChange`.
- The refusal-before-header ordering is also checked in the H2 stale-row test and in the unit test
  `shouldRefuseTheCorrection_whenARowNoLongerMatchesTheBill`.
- The misleading "status S, settle" comment in
  `shouldRollBackTheHeaderChange_whenALineHasNoFeeToTake` is rewritten.

**Also hardened while restructuring.** A missing `xml_diagnostic_detail` used to NPE on `dx.length()`;
it is now read as "". A missing `billingunit` used to NPE on `unit.matches`; it now becomes "1" with the
existing warning.
Test: `shouldTreatMissingRowFieldsAsBlank_whenARowPostsOnlyItsCode`. It covers a stored line with NULL
units and fee rendered as blanks, and no rendered units or amount posted.

**4. Javadoc.**
- `BillingONItem.DEFUNCT_FEE` and `setFee` now name only the remaining writers:
  `BillingOnClaimLoader.getCodeFeeResult` and `BillingServiceDaoImpl.getCodeDescription` (the actual
  methods at :141 and :519). They also say that the correction page no longer writes the sentinel.
- `Reason.ITEM_FEE_UNAVAILABLE` now covers both causes: a blank amount on an unknown or ended code, and
  an amount that is not a number.
- The `updateInvoice` Javadoc lists the new validation refusals.

### RED

The new service tests were run against the previous commit's `BillingCorrectionService`. Result: 9 run,
6 failures, 1 error.

Failed:
- `shouldApplyEachEditToItsOwnLine…` (:717, wrong pairing);
- `shouldRefuseAndChangeNothing…` (:795, no refusal);
- `shouldRefuseTheCorrection_whenABlankAmountHasNoServiceDateToPriceFrom`;
- `…whenARowNoLongerMatchesTheBill`;
- `…whenTheServiceDateIsBlankOnABillThatHasOne`;
- `shouldWriteNoHeaderAuditRow…`;
- `shouldTreatMissingRowFieldsAsBlank…` (an NPE on `dx.length()`).

`shouldChangeOnlyTheSecondLine…` and `shouldKeepTheStoredLineAndAddAnother…` passed on the old code by
coincidence: neither pairs a row by an edited value that equals another line. They stay as guards for
the new pairing.

### GREEN

Command:

```
mvn -B -ntp -q test -Dtest='BillingCorrectionServiceIntegrationTest,BillingCorrectionServiceRefusalUnitTest,BillingONItemEqualsContractUnitTest,BillingCorrectionSettlementUnitTest,BillingCorrectionSettlementTransactionIntegrationTest,BillingOnCorrectionRenderComposerUnitTest,BillingOnCorrectionViewModelAssemblerUnitTest,BillingCorrectionServiceValidationThrowsUnitTest,BillingCorrectionServiceLineTotalUnitTest,UpdateBillingOnCorrection2ActionUnitTest,BillingCorrectionRefusedJspIntegrationTest,BillingONItemUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1
```

Result: exit 0, 161 tests, 0 failures, 0 errors, 0 skipped.

| Test class | Tests |
| --- | --- |
| BillingCorrectionServiceIntegrationTest | 35 |
| BillingCorrectionServiceRefusalUnitTest | 20 |
| BillingONItemEqualsContractUnitTest | 13 |
| BillingCorrectionSettlementUnitTest | 20 |
| BillingCorrectionSettlementTransactionIntegrationTest | 4 |
| BillingOnCorrectionRenderComposerUnitTest | 4 |
| BillingOnCorrectionViewModelAssemblerUnitTest | 10 |
| BillingCorrectionServiceValidationThrowsUnitTest | 12 |
| BillingCorrectionServiceLineTotalUnitTest | 10 |
| UpdateBillingOnCorrection2ActionUnitTest | 8 |
| BillingCorrectionRefusedJspIntegrationTest | 4 |
| BillingONItemUnitTest | 21 |

The BDD naming lint passed.

### Notes

- The stale-row refusal names the row number only: no code, no patient value.
- I added no log line for the new refusals. Each one reaches the user through the existing
  `billingValidationError` mapping.
- Browser coverage for the pairing (two same-code lines edited into each other's values) belongs in
  Task 45's A6 row. I did not write a Playwright check here.

---

## Fix report, round 3 (service-code change on an existing row)

**Commit:** `99b4b7b188` fix(billing): replace a correction line whose code is changed (#7154 A6)

### What changed

`readLineCorrection` now handles a row paired with a stored line whose edited code differs from that
line's code. The comparison is trimmed, with NULL read as "". In that case:
- The row's `stored` is set to null, so the row is a new line priced as a new row: a typed amount is
  taken as given, and a blank amount is priced from the schedule, with the ITEM_FEE_UNAVAILABLE refusal
  when it can't be. `lineTotalForChangedUnits` is therefore never applied across codes.
- The stored line stays claimed (`paired`), so it is not given to another row, but it is not `kept`, so
  it is soft-deleted.

This restores what every earlier version did on a code change: the old line goes to D and a new line is
added under the new code.

`applyLineCorrection` now writes each soft-deleted line's values to the audit trail
(`createBillingONItemEntry`) before `markDeleted()`. Before this, a removed or replaced line was flipped
to D with no repo entry; earlier versions did the same.
- **The deletion** is recorded by that audit row, plus the D row, which stays.
- **The addition** is the new `billing_on_item` row itself. The repo stores prior versions of a line,
  and a new line has none, so it gets no repo entry, as before.

The Javadoc of `readLineCorrection` and `applyLineCorrection` says all this.

### Tests (H2, `BillingCorrectionServiceIntegrationTest`)

- **(a)** `shouldReplaceTheLine_whenARowsCodeIsChangedWithATypedAmount`. Row 1 is rendered as A007A at
  1 unit, 30.00, then edited to K005A at 1 unit, 45.00. Afterwards:
  - the A007A line is D and still holds A007A, 30.00;
  - there is one active K005A line, with a new id, at 45.00;
  - the total is 45.00;
  - the item audit row is exactly the A007A line.
- **(b)** `shouldPriceTheNewCodeFromTheSchedule_whenARowsCodeIsChangedWithABlankAmount`. Row 1 is
  edited to K005A at 2 units with a blank amount, and the K005A schedule fee is 50.00. Afterwards:
  - the A007A line is D;
  - K005A is priced once from the schedule at 100.00, not scaled from 30.00;
  - the total is 100.00;
  - the A007A line is audited.
- **(c)** `shouldReplaceTheLineAndAddAnother_whenRowOnesCodeIsChangedAndItsOldCodeIsAddedBelow`. This is
  the old in-place shape: row 1 is retyped as K005A at 50.00, and A007A at 30.00 is entered again in
  empty row 2. Afterwards:
  - the original line is D;
  - there are two new active lines, K005A at 50.00 and A007A at 30.00;
  - the total is 80.00;
  - the original line is audited.

  `shouldAddANewLine_whenACorrectionAddsACode`, the empty-row variant, is kept as it is.
- **Keep test.** `shouldSoftDeleteTheLine_whenACorrectionRemovesIt` now also asserts that the removed
  K005A line is audited.

The `BillingCorrectionServiceRefusalUnitTest` refusal tests post Z999Z or `<b>X</b>` into a row rendered
as A007A. They now take this replace path and still refuse with ITEM_FEE_UNAVAILABLE, naming the new
code.

### RED

The four tests above were run against the previous commit's service: 4 run, 4 failures.
- (a) and (c): "expected D but was O". The line was rewritten in place.
- (b): failed at :969.
- Soft-delete: the audited ids were `[]`.

### GREEN

The command is the same as in round 2. That covers the five classes named for this round,
`BillingOnCorrectionRenderComposerUnitTest`, and the other correction tests.

Result: exit 0, 164 tests, 0 failures, 0 errors, 0 skipped.

| Test class | Tests |
| --- | --- |
| BillingCorrectionServiceIntegrationTest | 38 |
| BillingCorrectionServiceRefusalUnitTest | 20 |
| BillingONItemEqualsContractUnitTest | 13 |
| BillingCorrectionSettlementUnitTest | 20 |
| BillingCorrectionSettlementTransactionIntegrationTest | 4 |
| BillingOnCorrectionRenderComposerUnitTest | 4 |
| BillingOnCorrectionViewModelAssemblerUnitTest | 10 |
| BillingCorrectionServiceValidationThrowsUnitTest | 12 |
| BillingCorrectionServiceLineTotalUnitTest | 10 |
| UpdateBillingOnCorrection2ActionUnitTest | 8 |
| BillingCorrectionRefusedJspIntegrationTest | 4 |
| BillingONItemUnitTest | 21 |

The BDD naming lint passed.
