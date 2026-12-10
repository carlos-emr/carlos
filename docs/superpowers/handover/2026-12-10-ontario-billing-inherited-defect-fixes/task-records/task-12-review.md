# Task 12 review: Correction save version check (A18)

Range reviewed: 99b4b7b188..0c10e20380 (one commit, `0c10e20380 fix(billing): refuse a stale Ontario bill correction (#7154 A18)`).

### Spec Compliance
- ✅ Spec compliant. Every brief file has its hunk, including both new files. Every brief test is present under its brief name.
- ✅ `BillingOnCorrectionVersion.of` (BillingOnCorrectionVersion.java:72-114) matches the brief:
  - Header fields are in the brief's order. A `ParseException` on admissionDate writes `unparseable` (:80-85). Total is `stripTrailingZeros().toPlainString()`.
  - Items are sorted by id with nulls first (:93), deleted ones included.
  - The three ext rows are written as value and status, or `-;`.
  - `paid` is not read. Output is lowercase hex from `HexFormat.of()`.
  - The class has a private constructor, the CARLOS header, `@since 2026-12-10` and no `@author`.
- ✅ The check is in the right place (BillingCorrectionService.java:274-284):
  - It runs after the not-found check and before `oldStatus` and `readLineCorrection`, so STALE wins over Task 11's row-pairing refusal, as the controller asked. `shouldRefuseAsStaleNotAsAMismatchedRow_whenAStaleFormsRowsAreAlsoOutOfDate` pins this.
  - It runs under the `findForUpdate` lock.
  - It skips a null or blank version, never logs the digest, and throws `BillingCorrectionRefusedException(Reason.STALE, null)`.
- ✅ The hash uses ascending id order whatever order the collection holds: the sort is inside `of`, and `shouldKeepTheVersion_forTheSameItemsInAnotherOrder` pins it.
- ✅ Everything a payment changes stays out of the hash. `paid` is not read, and payment rows and payment ext rows are never queried. I checked `BillingPaymentSaveService` (:112, :134, :241): the Payments window writes only `status`, `paid` and `billing_on_item_payment`/payment rows to the bill. Only the status change is hashed (report Concern 1; I agree a settle should make an open correction stale, because the form would post the old status back).
- ✅ Composer (BillingOnCorrectionRenderComposer.java:179, :189-195):
  - `correctionVersion` is package-private and returns "" for null.
  - It is called at the end of `compose`, on the assembler's `findWithItems` instance (BillingOnCorrectionViewModelAssembler.java:372).
  - I checked that nothing in the assembler or composer mutates `bCh1` before it is hashed: grep for `bCh1.set`/`setTotal`/`setStatus` finds nothing.
- ✅ View model: the field sits beside `dueDateString`, with constructor `nullToEmpty`, getter and builder (diff hunks at VM :354-355, :377, :399, :421, :443).
- ✅ JSP: one hidden input, `${carlos:forHtmlAttribute(...)}`, directly after `xml_billing_no` in the POST form (billingONCorrection.jsp:405). The A16 script is untouched.
- ✅ Docs (form-submission-guard.md:122-133) cover all six brief points.
- ✅ The commit message ends with the three-line controller trailer block and no `-s`. No model name appears in the changed files.
- ⚠️ Cannot verify from the diff:
  - The reported GREEN run (12 classes, 0 failures/skips) and the node/BDD-lint/SpotBugs results. I did not re-run them.
  - The report's claim that `closeReload`/`adminReload` re-render with no bill (and so an empty version). If that is wrong, a re-rendered pre-save version would be refused as STALE on the next save. That is the safe direction, not a silent overwrite.
  - The controller should confirm the node-inventory SHA change is picked up by Task 50, and that floor records for the 4 changed main sources are made by Task 51.

### Strengths
- The hash cannot be confused by field boundaries:
  - Fields are length-prefixed, and null (`-;`) cannot collide with any text (`n:text;`).
  - `shouldKeepTheFieldsApart_whenTwoExtensionValuesSwapTheirText` pins this.
  - BillingONExt.getStatus returns a primitive `char` (BillingONExt.java:123), so a present row always adds two tokens.
- The render-side and save-side ext lookups use the same DAO methods (`getBillTo`/`getDueDate`/`getUseBillTo`). These filter on `status='1'`, order by id and fail on duplicates (BillingONExtDaoImpl.java:204-270), so the two hashes are deterministic for the same DB state.
- Concurrency is sound. The header is read through the locking `findForUpdate`. Items and ext rows are read by non-locking reads issued after the lock, so a second click that waits on the lock sees the first save's commit.
- The extra tests address real risks:
  - STALE wins over Task 11's row-pairing refusal.
  - A real `addThirdPartyPayment` between render and save leaves the version unchanged and lets the save through, which pins the Keep line.
  - The blank-version branch.
  - The total at a different scale.
  - Legacy NULL items and a null id.
  - A `NoSuchAlgorithmException` fails loudly.
- The refusal paths are tested end to end: service STALE with nothing written (comment unchanged, no audit header/item entry), and action 409 with key `billing.billingCorrection.refused.stale`.
- TDD evidence includes a behavioural RED: 3 failures with the check block removed, one of them showing Task 11's generic exception firing first.

### Issues
#### Critical (Must Fix)
None.

#### Important (Should Fix)
None.

#### Minor (Nice to Have)
1. **No test ties the render-side version to the save-side version.**
   - Where: BillingOnCorrectionRenderComposerUnitTest.java:190-206 and BillingCorrectionServiceIntegrationTest.java:1224-1230.
   - The composer test stubs only `getBillTo`, so `getDueDate` and `getUseBillTo` both return null. If the composer passed those two in the wrong slots, the test would still pass.
   - The integration helper `currentVersion()` copies the service's expression instead of calling the composer.
   - So a slot mix-up in the composer, or a future divergence between the composer and the service, would make every correction with a due date or use-bill-to row refuse as STALE, and no test would catch it. Today's code is correct (composer :193-194 and service :281-282 use the same order).
   - Fix: stub three distinct ext rows in the composer test, or add one integration case that obtains the version through `BillingOnCorrectionRenderComposer.correctionVersion` and saves with it.
2. **Plan-mandated, legacy data: opening a bill with duplicate active ext rows now fails at render.**
   - Where: BillingOnCorrectionRenderComposer.java:193-194.
   - Render now calls all three ext lookups unconditionally. Before, `getDueDate` was called only when the due date was shown (:294-295), and `getBillTo` was never called on render.
   - `singleExtOrNull` throws `BillingDataLoadException` on duplicate active rows (BillingONExtDaoImpl.java:260-270).
   - The save path already called `getBillTo` (the `billTo` textarea is always posted, JSP :888) and `getUseBillTo` (service :373) unconditionally, so for those two only the failure point moves earlier.
   - For duplicate active `dueDate` rows on a bill whose page does not post `invoiceDueDate`, a bill that used to open and save now shows the "Billing data could not be loaded" page (mapped in struts-billing.xml:477-478). The failure is visible, so this is Minor. Worth noting for the whole-branch review.
3. **The docs overclaim on a second click.**
   - Where: docs/form-submission-guard.md:129-130.
   - "A second click of Save is answered the same way, because the first save changed the bill" holds only when the first save changed a hashed field.
   - A repeat of a save that changed nothing passes twice: the stored state is idempotent, and a second audit header row is written through `createBillingONHeader1Entry`. That is acceptable under the brief's "No extra double-click token", but the text should say "when the first save changed the bill".

### Assessment
**Task quality:** Approved
**Reasoning:** The check is correctly placed under the row lock, ahead of Task 11's pairing. The hash is deterministic and order-independent, and it excludes payment state, verified against what the Payments window actually writes. Both refusal paths and the Keep paths have real H2 coverage. The remaining points are test-sufficiency and wording polish.
