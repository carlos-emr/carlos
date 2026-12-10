# Task 28 report: invoice print POST-only and list limit (F8, F6)

Status: DONE
Commit: 2b5f5f25dd fix(billing): POST-only invoice prints, 100-invoice list limit and template cache (#7154 F8 F6)
Base: eb9ed8d5c6

## Breaking-change gate: callers of the print routes (grepped before any change)

Grep over src/main/webapp, src/main/java, src/main/resources, scripts and docs (excluding docs/static javadoc)
for `BillingInvoice(Print|ListPrint)?\b`, `getPrintPDF`, `getListPrintPDF` (case-insensitive `billinginvoice` too):

| Reference | Kind | Method before | Action |
|---|---|---|---|
| `WEB-INF/classes/struts-scheduling.xml:229/232/235` | route mappings for BillingInvoicePrint, BillingInvoiceListPrint, BillingInvoice | n/a | unchanged |
| `WEB-INF/jsp/billing/CA/ON/billingON3rdInv.jsp:74` `<form action=".../BillingInvoicePrint" method="post">` | single print | POST already | unchanged (Keep) |
| `WEB-INF/jsp/billing/CA/ON/billingONStatus.jsp:543` `<form name="invoiceForm" action=".../BillingInvoiceListPrint">` submitted by `submitForm('print')` -> `document.invoiceForm.submit()` | list print | **GET** (no method attribute) | converted to `method="post"`; the only GET caller |
| `BillingInvoice2Action.execute()` dispatch on `method=getPrintPDF/getListPrintPDF`; `BillingInvoicePrint2Action`, `BillingInvoiceListPrint2Action` | Java callers | n/a | gated |
| `BillingONManager` imports `BillingInvoice2Action` only for `getResourceAsStream` of a properties file | not a route | n/a | unchanged |
| `scripts/billing-on-invoice-third-party-playwright-checks.js` (comments, list-print step, `BillingInvoice${id}_` copy names) | browser check | clicks the forms | extended with the 405 probe |
| docs: `struts-actions-detailed.md:124`, `docs/ui-tests/*.md`, the plan | prose | n/a | line 124 updated |

No redirect or URL is built to these routes in Java; no JS `window.open`/`location.href` reaches them; the
`BillingInvoice` route has no caller at all. The one GET caller is a form submitted by script; it became a
same-origin POST form with a real action, so the patched CSRFGuard client adds the token on `form.submit()`
(CLAUDE.md CSRF section). `carlosPostForm` was not needed because the form already exists in the page.
Pinned by `BillingOnPartialResultBannersJspIntegrationTest.shouldPostInvoiceListPrint_whenStatusPageRenders`
(rendered method/action/data attributes) and `scripts/billing-on-status-page.test.js` (source-level form tag and
the `submitForm` behaviour).

## What was implemented

- `BillingInvoice2Action`
  - `public static final int MAX_INVOICES_PER_LIST_PRINT = 100`.
  - `getPrintPDF` and `getListPrintPDF`: right after the unchanged privilege check, a non-POST request gets
    `Allow: POST` + `sendError(405)` and `NONE` (`isPost()`/`refuseNonPost()` helpers).
  - List over the limit: `RefusalNotice.send(..., 400, "error.refusal.billingInvoiceListTooLarge",
    "Too many invoices selected for one print")`, `NONE`, before any file is written or printer built.
  - The per-invoice `catch (Exception e) { log "Error" }` became `return failPdfResponse("Billing invoice list
    PDF render failed", e)`: one failed (or unparseable) invoice fails the whole list with 500, no merge, no comment.
- `PdfRecordPrinter`
  - `private record CompiledInvoiceTemplate(String source, long lastModified, long length, JasperReport report)`
    and one static entry.
  - package-private `static synchronized JasperReport billingInvoiceTemplate() throws JRException, IOException`:
    key `"classpath:" + BILLING_INVOICE_TEMPLATE_FILE` (0/0) or the `resolveTrustedPath` file's canonical path,
    `lastModified()`, `length()`. A missing clinic file throws `FileNotFoundException` (no stale cache hit). Only
    a successful compile is stored. Per-site `@SuppressFBWarnings(PATH_TRAVERSAL_IN)` with adjacent comment.
  - `printBillingInvoice` calls it; `is` dropped; the `FileNotFoundException` catch widened to `IOException`
    (message corrected from "Cannot file billing template file:" to "Cannot read billing template or clinic logo
    file:", since it also covers the logo stream); `net.sf...JRException` now imported.
- `HttpMethodGuardFilter.MUTATOR_ACTION_NAMES`: `billinginvoiceprint`, `billinginvoicelistprint`,
  `billinginvoice`, with a comment naming F8.
- `BillingOnStatusViewModel.getMaxInvoicesPerListPrint()` returns the action constant (compile-time constant, so
  no runtime class load of the action).
- `billingONStatus.jsp`: `<fmt:message ... var="tooManyInvoicesMessage"/>`; the form gets `method="post"`,
  `data-max-invoices="${statusModel.maxInvoicesPerListPrint}"`, `data-too-many-message` via
  `<carlos:encode context='htmlAttribute'/>`. `submitForm` counts `input[name="invoiceAction"]:checked`,
  alerts `dataset.tooManyMessage` and does not submit when over `Number(dataset.maxInvoices)`.
- i18n key `error.refusal.billingInvoiceListTooLarge` after `error.refusal.invalidSatelliteClinicAddress` in all
  five bundles, with the brief's values verbatim (`\uXXXX` escapes).
- Playwright `billing-on-invoice-third-party-playwright-checks.js` list-print step: after the download,
  `admin.request.get(<form action>, {params: {invoiceAction: headerId}})` must answer 405 with `Allow: POST`,
  `listPrintCopies()` unchanged, and the bill's `comment1` unchanged.
- `docs/struts-actions-detailed.md:124`: "Generates billing invoices (POST only; list print at most 100)".

## Tests

Added (brief): `BillingInvoice2ActionUnitTest` (`request.setMethod("POST")` in setup;
`shouldRejectGet_beforePrintingSingleInvoice`, `shouldRejectHead_beforePrintingInvoiceList`,
`shouldPrintList_whenExactlyLimitInvoicesSelected`, `shouldRefuseListPrint_whenMoreThanLimitInvoicesSelected`,
`shouldRefuseWholeList_whenOneInvoiceFailsToRender`); new `PdfRecordPrinterTemplateCacheUnitTest`
(`shouldReuseCompiledDefaultTemplate_whenCalledTwice`, `shouldRecompile_whenTemplateFileChanges`,
`shouldNotCacheFailedCompile_whenTemplateIsInvalid`, `shouldWriteNothing_whenTemplateFileIsMissing`);
`HttpMethodGuardFilterUnitTest.shouldBlockGet_whenInvoicePrintRouteRequested` x3; contract entries (3 in
`unconditionalMutators()`, 3 in `IN_SCOPE_EXPLICIT_CLASSES`);
`BillingOnStatusViewModelUnitTest.shouldExposeListPrintLimit_forStatusPage`;
`BillingOnPartialResultBannersJspIntegrationTest.shouldPostInvoiceListPrint_whenStatusPageRenders`;
new `scripts/billing-on-status-page.test.js` (101 refused with alert, 100 submits once).

Added (Additional tests rule):
- `shouldRejectGet_whenDedicatedListPrintRouteIsOpenedByLink` (the subclass route a link would hit).
- `shouldRefuseWholeList_whenOneInvoiceNumberIsNotANumber` (the widened catch also covers a bad id; it used to be
  silently skipped).
- `shouldReuseCompiledFileTemplate_whenFileIsUnchanged`, `shouldRecompile_whenTemplateSettingMovesBetweenFileAndDefault`,
  `shouldWriteNothing_whenTemplateDoesNotCompile` (covers the `JRException` catch line in `printBillingInvoice`).
- Invalid template asserted to fail twice (a failure is not remembered).
- Over-limit/HEAD tests also assert `INVOICE_DIR` (tempDir) empty and `ConcatPDF` untouched.
- JSP test also asserts the action and that the message resolved (no `???key???`).
- node test also pins the form tag attributes and the `fmt:message` line in the JSP source.
- Browser: the Playwright GET probe above (in the existing third-party invoice script).

### RED

1. `node --test scripts/billing-on-status-page.test.js` -> `# pass 1 # fail 2`: "more invoices than the limit
   are refused" (AssertionError: submitted/no alert) and the form-tag test (no `method="post"`). Expected: the
   page had no limit and a GET form.
2. Step 2 Maven command -> exit 1, compile failure as predicted: `cannot find symbol getMaxInvoicesPerListPrint()`
   (BillingOnStatusViewModelUnitTest) and `billingInvoiceTemplate()` (PdfRecordPrinterTemplateCacheUnitTest),
   plus the missing constant.
3. After stubs (constant; getter returning 0; an uncached compile method), same command -> `Tests run: 566,
   Failures: 16`:
   - contract `shouldRejectGetAndHead_withoutAnyMutationSideEffect` [2][3][4] (expected 405);
   - filter `shouldBlockGet_whenInvoicePrintRouteRequested` [1][2][3] (`sendError(405, ...)` wanted but not invoked);
   - JSP `shouldPostInvoiceListPrint_whenStatusPageRenders` (expected "post");
   - VM `shouldExposeListPrintLimit_forStatusPage` (expected 100);
   - action: GET single, HEAD list, GET dedicated list route (expected 405), over-limit (expected 400),
     render failure and bad id (whole list not refused);
   - cache: `shouldReuseCompiledDefaultTemplate_whenCalledTwice`, `shouldReuseCompiledFileTemplate_whenFileIsUnchanged`
     (not same instance).
   `shouldPrintList_whenExactlyLimitInvoicesSelected` passed on RED, as expected (the old code printed any count).

### GREEN

- `mvn -B -ntp -q test -Dtest='BillingInvoice2ActionUnitTest,PdfRecordPrinterTemplateCacheUnitTest,HttpMethodGuardFilterUnitTest,MutatorActionGetRejectionContractUnitTest,BillingOnStatusViewModelUnitTest,BillingOnPartialResultBannersJspIntegrationTest,BillingInvoiceTemplateUnitTest,JasperTemplateFontPolicyUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  -> exit 0. Surefire: BillingInvoice2ActionUnitTest 19/0 fail, PdfRecordPrinterTemplateCacheUnitTest 7/0,
  HttpMethodGuardFilterUnitTest 216/0, MutatorActionGetRejectionContractUnitTest 300/0 (entries [2][3][4] pass),
  BillingOnStatusViewModelUnitTest 7/0, BillingOnPartialResultBannersJspIntegrationTest 18/0,
  BillingInvoiceTemplateUnitTest 9/0, JasperTemplateFontPolicyUnitTest 3/0; 0 skipped.
  Keep tests included and passing: `shouldReturnNoResult_whenInvoiceListPdfIsStreamed`,
  `shouldReturnNoResult_whenDedicatedInvoiceListPrintActionIsSubmitted`,
  `shouldReturnNoResultWithHttpError_whenInvoiceListMergeWritesNoPdfBytes` (500 "Unable to generate billing invoice
  PDF"), `shouldRefuseTheEntireInvoiceList_whenTheSecondStagingFileCannotBeCreated`,
  `shouldRenderUsablePatientAndInvoiceLinks_whenTheStatusReportListsABill`, the single-print tests.
- `node --test scripts/billing-on-status-page.test.js scripts/billing-report-context.test.js scripts/jsp-inline-scripts.test.js`
  -> `# tests 25 # pass 25 # fail 0`.
- Extra regression run (exit 0): `OscarResourcesBundleParseTest, RefusalNoticeUnitTest, JspPageEncodingRegressionTest,
  RenameSideEffectsRegressionTest, StrutsBillingConfigTest, BillingOnStatusErUpdateStatus2ActionUnitTest,
  JspOutputEncodingPolicyUnitTest, ContainerRequestPathUnitTest, RxAllergyCsrfJspRegressionTest` and the i18n tests.
- `bash scripts/lint/check-bdd-test-naming.sh` -> passed (616 files). `bash scripts/lint/check-encoder-null-safety.sh` -> PASS.
- `node --check scripts/billing-on-invoice-third-party-playwright-checks.js` -> OK. **The Playwright script was not
  run**: no Tomcat in this environment (localhost:8080 unreachable). It must be run by hand against the dev Tomcat.

## Files changed

- src/main/java/io/github/carlos_emr/carlos/commn/web/BillingInvoice2Action.java
- src/main/java/io/github/carlos_emr/carlos/commn/service/PdfRecordPrinter.java
- src/main/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilter.java
- src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingOnStatusViewModel.java
- src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONStatus.jsp
- src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties
- scripts/billing-on-invoice-third-party-playwright-checks.js
- docs/struts-actions-detailed.md
- tests: BillingInvoice2ActionUnitTest, HttpMethodGuardFilterUnitTest, MutatorActionGetRejectionContractUnitTest,
  BillingOnStatusViewModelUnitTest, BillingOnPartialResultBannersJspIntegrationTest; new
  PdfRecordPrinterTemplateCacheUnitTest and scripts/billing-on-status-page.test.js

## Self-review

- Privilege checks untouched; the POST gate sits right after them (brief), so a GET without privilege still throws
  `SecurityException` as before.
- Refusals: over-limit is named on the page (alert before posting; 400 refusal key on the error page otherwise); a
  render failure answers 500 with the existing message. No PHI in logs or refusal text; ids in logs unchanged.
- Direct-response paths all return `NONE`. No new swallowing catch.
- Encoding: the only new JSP output is a model int in an attribute and the message through `<carlos:encode
  context='htmlAttribute'>`. JSP has `<html>` (no `lang="en"`).
- Every changed executable line of the four Java sources is exercised by the tests above (POST gate both methods,
  limit refusal, widened catch, cache default/file/missing/hit/miss/failed compile, printBillingInvoice IOException
  and JRException catches, VM getter, filter set). No JaCoCo report was generated here; Task 51 records floors.

## Concerns

- New `scripts/billing-on-status-page.test.js` and the changed Playwright script change
  `docs/testing/release-2026.08-node-cases.json`; Task 50 regenerates it (not edited here).
- `BillingOnStatusViewModel` (billings.ca.on.viewmodel) now imports `commn.web.BillingInvoice2Action` for the
  constant, as the brief directs. The constant is inlined at compile time.
- A list containing a non-numeric invoice id now fails the whole list with 500 instead of skipping it silently;
  this follows the brief's catch change and is pinned by a test.
- The log text for the template/logo read failure was corrected ("Cannot file" -> "Cannot read billing template or
  clinic logo file"); nothing asserts it.

---

# Fix round 1 (review: task-28-review.md, Important 1)

## Finding
`PdfRecordPrinter.printBillingInvoice` logs and swallows Jasper fill/export and logo failures, so the printer
returns normally having written nothing (or a non-PDF). In the list print, that empty staged file went into
`fileList`, the lenient `ConcatPDF.concat` skipped it, and the bill was still stamped "Printed".

## What changed
- `BillingInvoice2Action.getListPrintPDF`: each invoice now renders into a memory buffer and is checked with
  `isPdf` (as the single print already does) before its copy is written to `INVOICE_DIR`. A non-PDF/empty result
  returns `failPdfResponse(...)` (500 "Unable to generate billing invoice PDF"): no merge, no comment on any
  invoice, and no empty copy for the failed invoice (earlier invoices' copies stay, as before).
- The merge's return value (inputs skipped) is now checked: `skipped > 0` refuses the list with 500 and no
  comments. This covers a copy that starts `%PDF` but is damaged. I kept `ConcatPDF.concat` rather than
  `concatRequired`: the check gives the same guarantee, and the Keep tests mock `concat` by name, so switching
  would have meant editing them.
- Single print: already sent the PDF and stamped the comment only when `isPdf(buffer)` held; no code change.
  Empty output was already pinned (`shouldReturnNoResultWithHttpError_whenSingleInvoicePrinterWritesNoPdfBytes`);
  non-PDF bytes are now pinned too.
- Minor 2: the view model getter moved below `getEndDateMinus90()`, so the orphaned "Coalesce null Strings"
  Javadoc no longer sits on it. Minor 4: comment in `shouldNotCacheFailedCompile_whenTemplateIsInvalid`
  explaining which assertion pins "failure not stored". Minor 3 is resolved by the buffering (a failed invoice
  leaves no 0-byte copy). Minor 1 (hash-based cache key) not done; same-length edits within mtime granularity or
  mtime-preserving copies keep the old compile until the next change.

## Tests added (BillingInvoice2ActionUnitTest)
- `shouldRefuseWholeList_whenOneInvoiceRendersNoPdf` (parameterized: second printer writes "" and writes
  `<html>...`): 500, empty body, no ConcatPDF call, no comment, INVOICE_DIR holds only `BillingInvoice1_*`.
- `shouldRefuseWholeList_whenMergeLeavesOutAnInvoice`: concat writes a PDF but reports 1 skipped: 500, no comment.
- `shouldReturnNoResultWithHttpError_whenSingleInvoicePrinterWritesNonPdfBytes`: 500, no comment.

## RED
Reverted only `BillingInvoice2Action.java` to the round-0 commit and ran
`mvn -B -ntp -q test -Dtest='BillingInvoice2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
-> `Tests run: 23, Failures: 3`: `shouldRefuseWholeList_whenOneInvoiceRendersNoPdf` [1] and [2]
(`NoInteractionsWanted` on ConcatPDF: the empty invoice went to the merge) and
`shouldRefuseWholeList_whenMergeLeavesOutAnInvoice` (the merged PDF was sent). The single-print non-PDF test
passed on RED, as expected: that path already checked `isPdf`.

## GREEN (brief Step 4 commands)
- `mvn -B -ntp -q test -Dtest='BillingInvoice2ActionUnitTest,PdfRecordPrinterTemplateCacheUnitTest,HttpMethodGuardFilterUnitTest,MutatorActionGetRejectionContractUnitTest,BillingOnStatusViewModelUnitTest,BillingOnPartialResultBannersJspIntegrationTest,BillingInvoiceTemplateUnitTest,JasperTemplateFontPolicyUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  -> exit 0: 23, 7, 216, 300, 7, 18, 9, 3 tests; 0 failures, 0 skipped. Keep tests pass unchanged, including
  `shouldReturnNoResultWithHttpError_whenInvoiceListMergeWritesNoPdfBytes` (500 message) and
  `shouldRefuseTheEntireInvoiceList_whenTheSecondStagingFileCannotBeCreated`.
- `node --test scripts/billing-on-status-page.test.js scripts/billing-report-context.test.js scripts/jsp-inline-scripts.test.js` -> 25/25 pass.
- `bash scripts/lint/check-bdd-test-naming.sh` -> passed.
- Playwright still not run (no Tomcat here).
