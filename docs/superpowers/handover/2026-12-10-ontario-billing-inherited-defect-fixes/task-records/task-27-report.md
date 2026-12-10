# Task 27 report: Invoice PDF item text and bill-to (#7154 C2)

Status: DONE_WITH_CONCERNS (one concern: the template render tests sit in a class that a plain `mvn test` (CI) does not run; see Concerns).

Commit: `bd79624d82 fix(billing): print item ampersands and the stored bill-to on invoice PDFs (#7154 C2)` on top of `479b5681b3`. Not pushed.

## What was implemented

- **New `src/main/java/io/github/carlos_emr/carlos/commn/printing/StyledReportText.java`**: a final class with a CARLOS header and `@since 2026-12-10`. `public static String escapeKeepingBreaks(String value)` returns `""` for null. Otherwise it replaces `&` first, then `<` and `>`, then turns `&lt;br/&gt;` back into `<br/>`. Because `&` is escaped first, only a real `<br/>` in the input can become `&lt;br/&gt;`, so an entity typed as text (`&lt;br/&gt;`) stays literal. A stored `<style ...>` tag is escaped, so it prints as text and is not applied as formatting.
- **`src/main/resources/org/oscarehr/common/web/BillingInvoiceTemplate.jrxml`**:
  - Declares `use_billext` and `billext_billto` (`java.lang.String`) after `remit_to_phone`.
  - Adds a bill-to textField at `x="40" y="83" width="208" height="120"`, `blankWhenNull="true"`, with no markup and no font. Its printWhen is `$P{billext_billto} != null && !$P{billext_billto}.trim().isEmpty()`.
  - Gives the seven patient fields (name, street, city/province, postal, Email, Tel, Chart No) the printWhen `($P{billext_billto} == null || $P{billext_billto}.trim().isEmpty()) && !"on".equals($P{use_billext})`. It sits before `<expression>`, as in `BCAR2020_pg2.jrxml:354`.
  - Wraps the six detail expressions in `io.github.carlos_emr.carlos.commn.printing.StyledReportText.escapeKeepingBreaks(...)`. They keep `markup="styled"` and `textAdjust="StretchHeight"`.
- **`docs/billing-ontario-module.md` §5.5**: adds one top-level bullet, "The invoice PDF prints the stored Bill-To, and item text as typed". It sits after the "OSCAR 19 payment history is read in place" bullet and before "A private bill saved from the review page…".
  - The brief's original line 534 falls inside that bullet's nested sub-list, which is about payment history.
  - A top-level bullet placed directly after that sub-list keeps the topics separate. Please move it if you meant a sub-bullet.
- `PdfRecordPrinter` is unchanged.

## How `PdfRecordPrinter` fills the new parameters, and who calls it

- `PdfRecordPrinter.printBillingInvoice` loops over the compiled template's own non-system parameters, so it fills only what the template declares:
  - **`use_billext`** defaults to `"off"`. If `billingONExtDao.getUseBillTo(header)` returns a row (key `useBillTo`), it takes that row's `getValue()`.
  - **`billext_billto`** defaults to `""`. If `billingONExtDao.getBillTo(header)` returns a row (key `billTo`), it takes that row's `getValue()`. That value can be null when the stored value is null, and the template treats null as "not set".
- **Only one caller renders this template.** `BillingInvoice2Action` (`printer.printBillingInvoice(invoiceNo, locale)`, line 269) is the only call to `printBillingInvoice`. The `BILLING_INVOICE_TEMPLATE_FILE` constant appears only in `PdfRecordPrinter` (grep over `src/main`).
- **Default template:** both parameters are now declared, so this path always passes them.
- **Custom `billing_template_file`:** it keeps its own parameter list. If it does not declare the new parameters they are never filled, and that file is not changed.
- **A missing parameter means "not set":**
  - Both printWhens are null-safe, so a missing or null `billext_billto` prints the patient block.
  - `!"on".equals(null)` is true, so a missing `use_billext` does not hide the patient block either.
  - `shouldPrintPatientBlock_whenBillToParametersAreAbsent` pins this: it passes neither parameter, and name, street and "Chart No: FAKE-CHART" still print.
- `BillingOnThirdPartyInvoiceViewModelAssembler.composeBillToAndRemitTo` is the on-screen rule. The PDF now follows the same order:
  1. A stored Bill-To wins.
  2. Otherwise, `useBillTo == "on"` prints a blank Bill-To.
  3. Otherwise, the patient block prints.
- One small difference from the screen: the PDF counts a whitespace-only stored Bill-To as "nothing stored", as the brief's `trim()` says. The screen would print the whitespace.

## Tests

`StyledReportTextUnitTest` (new; `@Tag("unit")`, `@Tag("billing")`, plain), 5 cases:
- `shouldEscapeAmpersandAndKeepBreaks_forItemDescriptions` (brief)
- `shouldReturnEmpty_forNullValue` (brief)
- `shouldEscapeStyleMarkup_forStoredDescription` (dispatch: a `<style ...>` tag comes out escaped)
- `shouldKeepEscapedBreakTextLiteral_whenStoredAsEntities` (extra: `&lt;br/&gt;` typed as text does not become a break)
- `shouldReturnValueUnchanged_forPlainText` (extra: service codes such as `A001A<br/>A007A` pass through unchanged)

`BillingInvoiceTemplateCompileTest` (existing; now 9 cases). Each case compiles once, fills with `JREmptyDataSource`, exports with `JasperExportManager.exportReportToPdf`, and reads the text with PDFBox 3 (`Loader.loadPDF`, `PDFTextStripper`, `setSortByPosition(true)`). Fixtures are "FAKE Patient", "1 FAKE St" and "FAKE-CHART".
- `shouldCompileWithRuntimeJasperReportsVersion` (kept, unchanged)
- `shouldPrintEachItemOnItsOwnLine_whenDescriptionContainsAmpersand` (brief)
- `shouldPrintStoredBillTo_whenBillExtBillToIsSet` (brief)
- `shouldPrintPatientBlock_whenNoBillToIsStored` (brief)
- `shouldPrintNoBillTo_whenUseBillToIsOnAndNothingStored` (brief)
- `shouldPrintStyleTagAsText_whenDescriptionHoldsMarkup` (extra: on the real PDF, the style tag prints as text and is not applied)
- `shouldPrintStoredBillTo_whenUseBillToIsOn` (extra: a stored Bill-To wins over `on`, and its stored line break is kept)
- `shouldPrintPatientBlock_whenStoredBillToIsBlank` (extra: a whitespace-only stored Bill-To counts as nothing)
- `shouldPrintPatientBlock_whenBillToParametersAreAbsent` (extra: a missing parameter counts as not set)

`bash scripts/lint/check-bdd-test-naming.sh`: "BDD test naming check passed. Scanned 616 files."

### RED

1. Command: `mvn -B -ntp -q test -Dtest='StyledReportTextUnitTest,BillingInvoiceTemplateCompileTest,JasperTemplateFontPolicyUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` (Java 25).
   - Result: compile failure, as predicted.
   - Output: `StyledReportTextUnitTest.java:[43,20] cannot find symbol  symbol: variable StyledReportText` (and the same for each call).
2. After adding `StyledReportText` and before touching the template, the same command was run again.
   - Result: `Tests run: 17, Failures: 5`. All 5 failures are in `BillingInvoiceTemplateCompileTest`, and every failure is the expected one:
     - `shouldPrintEachItemOnItsOwnLine_whenDescriptionContainsAmpersand`: the item line printed raw as `null Forms & letters<br/>Travel & time null null null null`. The styled parse failed on `&`, so the literal `<br/>` printed and both items shared one line. Null item columns printed "null".
     - `shouldPrintStyleTagAsText_whenDescriptionHoldsMarkup`: the tag was applied, so only `Forms` printed.
     - `shouldPrintStoredBillTo_whenBillExtBillToIsSet`: "FAKE Insurer & Co" was missing, because the template had no such parameter. Lines showed `FAKE Patient null` and `1 FAKE St null`.
     - `shouldPrintStoredBillTo_whenUseBillToIsOn`: the stored Bill-To was missing.
     - `shouldPrintNoBillTo_whenUseBillToIsOnAndNothingStored`: the text still contained "FAKE Patient".
   - The brief's two patient-block cases passed in RED, as expected, because the old template always printed the patient.
   - `StyledReportTextUnitTest` (5) and `JasperTemplateFontPolicyUnitTest` (3) passed.

### GREEN

1. Command: `mvn -B -ntp -q test -Dtest='StyledReportTextUnitTest,BillingInvoiceTemplateCompileTest,JasperTemplateFontPolicyUnitTest,JasperBundledFontRenderingUnitTest,BillingInvoice2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`.
   - The first run had 1 failure, in my extra test `shouldPrintStoredBillTo_whenUseBillToIsOn`.
   - The template output was right: the PDF lines were `FAKE Insurer null` and `2 FAKE Ave`. The test asserted a line equal to "FAKE Insurer", but the Remit-To clinic name (null in the fixture) shares that y position.
   - I fixed the assertion: the text contains "FAKE Insurer", and "2 FAKE Ave" is its own line.
2. Rerun, `exit=0`:
   - StyledReportTextUnitTest 5/0 failures
   - BillingInvoiceTemplateCompileTest 9/0
   - JasperTemplateFontPolicyUnitTest 3/0 (the 120 px bill-to box fits one line of the bundled face)
   - JasperBundledFontRenderingUnitTest 2/0
   - BillingInvoice2ActionUnitTest 12/0
   - The ERROR log lines in that run come from `BillingInvoice2ActionUnitTest`'s own failure-path cases, which exercise these failures on purpose.

### Report font matrix

- **`bash scripts/check-report-fonts.sh`** (default test list): `exit=0`. Every scenario gave `Tests run: 137, Failures: 0, Errors: 0, Skipped: 0` and BUILD SUCCESS:
  - host-writable and host-unwritable: Inter-Regular.otf, SansSerif 12pt line 14.52pt
  - liberation-writable and liberation-unwritable: line 13.80pt
  - tall-writable and tall-unwritable: LiberationSans-TallLine, line 19.80pt
- **`REPORT_FONT_TESTS=BillingInvoiceTemplateCompileTest,JasperTemplateFontPolicyUnitTest bash scripts/check-report-fonts.sh`** (extra): the default list does not include the invoice template, so I also ran its render tests under the six host-font scenarios. All six gave `Tests run: 12, Failures: 0, Errors: 0, Skipped: 0`, `exit=0`.

## Self-review

- **Keep lines:**
  - A custom `billing_template_file` is untouched; no Java or template-loading change was made.
  - Items stay one per line, joined by `<br/>`. The `apconfig.xml` SQL is unchanged, and the ampersand test asserts both items as separate lines.
  - The patient block prints when nothing is stored, and when the parameters are missing.
- **PHI:** no logging was added. Fixtures use FAKE names only.
- **Coverage:** `StyledReportText` has two branches (null and non-null), and `StyledReportTextUnitTest` covers both. That test matches the `*UnitTest` include, so CI runs it.
- **Layer naming:** `StyledReportText` is a domain-noun static utility, with no `*Utils`/`*Helper` suffix.
- **No schema, `database/**` or `.github/**` change.**

## Concerns

1. **The template render tests do not run in CI.** `BillingInvoiceTemplateCompileTest` (the brief's named file) is in `src/test/resources/surefire-unmatched-baseline.txt`. Its name ends in `CompileTest` and its package has no included segment, so the pom's Surefire `<includes>` never select it.
   - It runs under `-Dtest=…`, which is how the brief's commands ran it, but a plain `mvn test` skips it.
   - As a result, CI does not cover the 8 new rendering cases or the Keep case for "patient block prints when nothing is stored".
   - Suggested follow-up (not done, because the brief names this file): rename it to `BillingInvoiceTemplateUnitTest` and drop its baseline line. `SurefireIncludeCoverageUnitTest` allows the baseline to shrink.
2. **Doc placement:** the §5.5 bullet is top-level, after the OSCAR 19 payment-history bullet. The reason is under "What was implemented".
3. **Whitespace-only Bill-To:** the PDF treats it as "nothing stored", as the brief's `trim()` says, while the screen would print the whitespace. This is a minor divergence and only affects whitespace-only stored values.

## Files changed

- `src/main/java/io/github/carlos_emr/carlos/commn/printing/StyledReportText.java` (new)
- `src/main/resources/org/oscarehr/common/web/BillingInvoiceTemplate.jrxml`
- `src/test/java/io/github/carlos_emr/carlos/commn/printing/StyledReportTextUnitTest.java` (new)
- `src/test/java/io/github/carlos_emr/carlos/commn/service/BillingInvoiceTemplateCompileTest.java`
- `docs/billing-ontario-module.md`

## Fix 1 (controller ruling on Concern 1): rename the template test

Commit: `eb9ed8d5c6 test(billing): name the invoice template test as a unit test (#7154 C2)`. Not pushed.

### What changed

- `git mv`'d `BillingInvoiceTemplateCompileTest` to `src/test/java/io/github/carlos_emr/carlos/commn/service/BillingInvoiceTemplateUnitTest.java`. Its neighbours in `commn/service` are all named `*UnitTest` or `*IntegrationTest`, and the class is tagged `unit` and `billing`. The class name and its self-reference are updated; the 9 cases are unchanged.
- Removed `io.github.carlos_emr.carlos.commn.service.BillingInvoiceTemplateCompileTest` from `src/test/resources/surefire-unmatched-baseline.txt`.
- The old name is no longer referenced in `src` or `scripts`. It still appears in the brief and in the history earlier in this report.
- Updated commands under the new name:
  - Brief Step 2: `mvn -B -ntp -q test -Dtest='StyledReportTextUnitTest,BillingInvoiceTemplateUnitTest,JasperTemplateFontPolicyUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  - Brief Step 4: `mvn -B -ntp -q test -Dtest='StyledReportTextUnitTest,BillingInvoiceTemplateUnitTest,JasperTemplateFontPolicyUnitTest,JasperBundledFontRenderingUnitTest,BillingInvoice2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`, then `bash scripts/check-report-fonts.sh`
  - Font matrix with the invoice test: `REPORT_FONT_TESTS=BillingInvoiceTemplateUnitTest,JasperTemplateFontPolicyUnitTest bash scripts/check-report-fonts.sh`

### Correction to Concern 1

My original Concern 1 overstated the gap.
- The baseline is enforced by `SurefireIncludeCoverageUnitTest`. Its model of the includes is older than `pom.xml`. The pom's Surefire `<includes>` now read `**/*Test.java` and `**/*Tests.java`, under the comment "Discover all existing test classes, including legacy *Test names".
- So a plain `mvn test` already selected `BillingInvoiceTemplateCompileTest`. The include run below shows this directly: a stale compiled `BillingInvoiceTemplateCompileTest.class` left in `target/test-classes` was also picked up and ran, 9/9 passing.
- The rename still helps. It lines the class up with its neighbours and with the guard's model, and it shrinks the baseline backlog. Neither the old nor the new name was ever hidden from the pom includes.
- I deleted the stale `.class` from `target/` afterwards. It is not tracked.

### Tests run (logs in the session scratchpad, `t27fix-*.log`)

- `bash scripts/lint/check-bdd-test-naming.sh`: "BDD test naming check passed. Scanned 616 files.", exit 0.
- `mvn -B -ntp -q test -Dtest='SurefireIncludeCoverageUnitTest,BillingInvoiceTemplateUnitTest,StyledReportTextUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`: exit 0. This includes the baseline guard (`shouldNotAddTestClasses_thatSurefireNeverSelects`).
- Include-pattern run, without `-Dtest` (target/surefire-reports cleared first): `mvn -B -ntp test '-Dgroups=billing & unit'`.
  - Result: `Tests run: 4002, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS.
  - The pom includes selected the renamed class: `TEST-io.github.carlos_emr.carlos.commn.service.BillingInvoiceTemplateUnitTest.xml` reports `tests="9" errors="0" skipped="0" failures="0"`.
  - Matching log lines:
    - `Tests run: 9, Failures: 0, Errors: 0, Skipped: 0 ... -- in io.github.carlos_emr.carlos.commn.service.BillingInvoiceTemplateUnitTest`
    - `Tests run: 5 ... -- in StyledReportText`
