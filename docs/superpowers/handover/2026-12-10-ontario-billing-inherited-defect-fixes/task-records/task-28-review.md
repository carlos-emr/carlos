# Task 28 review: invoice print POST-only and list limit (F8, F6)

Commit reviewed: 2b5f5f25dd (base eb9ed8d5c6). Read-only review; no tests re-run.

### Spec Compliance
- ✅ Spec compliant: every file the brief lists has its hunk:
  - `BillingInvoice2Action` has the constant (:69), the POST gates in both print methods (:96-98, :162-164), the 100-invoice refusal (:167-172) and the catch now calls `failPdfResponse` (:190-194).
  - `PdfRecordPrinter` has the record, the cache and `billingInvoiceTemplate()`; it drops `is` and widens the catch to `IOException`.
  - `HttpMethodGuardFilter` lists the 3 names and its comment names F8. `BillingOnStatusViewModel` has the getter.
  - Also changed: the JSP form and `submitForm`, the 5 bundles (values match the brief, `\uXXXX`), the Playwright probe, docs :124, the 6 Java test files and the node test.
- ✅ Breaking-change gate. I checked the implementer's caller audit independently and it holds. I grepped `src/main` (java, jsp, jspf, js, xml, html, properties, tag) for `BillingInvoice(Print|ListPrint)?`, `BillingInvoice2Action`, `getPrintPDF`, `getListPrintPDF`, `invoiceprint` and `invoicelistprint`, case-insensitive:
  - Routes: only `struts-scheduling.xml:229/232/235`. No other action name maps to `BillingInvoice2Action` or its 2 subclasses, and no other route's last segment collides with the 3 guarded names (the filter matches the exact last segment, `HttpMethodGuardFilter.java:551-570, :724`).
  - Subclasses: only `BillingInvoicePrint2Action` and `BillingInvoiceListPrint2Action`. Both delegate to the gated methods.
  - Page callers: `billingON3rdInv.jsp:74` (already `method="post"`) and `billingONStatus.jsp:552` (now `method="post"`). No `window.open`, `location.href`, `<a href>`, eForm/HTML reference, `struts-eform.xml` alias or `LegacyPageRedirectFilter` entry reaches these routes. `BillingONManager:37,83` only uses the class for `getResourceAsStream`. `printBillingInvoice` has only one caller (`BillingInvoice2Action:304`).
  - Result: no GET caller remains.
- ⚠️ Cannot verify from the diff:
  - The Playwright script was not run (the report says there was no Tomcat). That leaves 2 things unproven:
    - the real browser POST still downloads, i.e. CSRFGuard actually puts the token on the scripted `form.submit()`;
    - the filter's 405 carries `Allow: POST` end to end.
  - The controller should run `node scripts/billing-on-invoice-third-party-playwright-checks.js` against the dev Tomcat, or leave it to Task 47.

### Strengths
- Defence in depth, in 3 layers, all tested:
  - the action refuses non-POST after the unchanged privilege check (`BillingInvoice2Action.java:93-98, :159-164`);
  - the filter blocks GET and HEAD (`HttpMethodGuardFilter.java:787-789` sets `Allow` before `sendError`);
  - the contract manifest registers all 3 classes.
- The CSRF token reaches the now-POST form. The form has a real same-origin `action` and `method="post"` (`billingONStatus.jsp:552`). The page holds no control named `method`, `action` or `submit` that would shadow form properties (lines 552-759 checked). No `org.owasp.csrfguard.unprotected.*` entry covers billing. The patched client hooks `form.submit()` (`carlos-csrfguard.js:532-560`).
- The 100-invoice refusal is visible to the user in both places:
  - On the page, an alert shows the localized text, and nothing is posted (`billingONStatus.jsp:84-89`, pinned by the node test at 101 and 100).
  - On the server, the refusal comes before any file, printer or merge, as a 400 `RefusalNotice` with the new key. `shouldRefuseListPrint_whenMoreThanLimitInvoicesSelected` asserts that `INVOICE_DIR` stays empty and that `ConcatPDF` and the comment are never touched.
- The template cache is thread-safe:
  - The only reader and writer of `compiledInvoiceTemplate` is `static synchronized billingInvoiceTemplate()`, and no other method takes the class lock.
  - `printBillingInvoice` only reads the shared `JasperReport` (`getParameters()`, `fillReport`), so filling it concurrently is safe.
  - The source/mtime/length key is taken before the file is read, so an edit made during a compile causes a recompile on the next call rather than a stale hit.
- A failed compile is never stored; the setting moving between file and default recompiles. All are tested (`PdfRecordPrinterTemplateCacheUnitTest`).
- The extra tests are well chosen: the GET on the dedicated route, a non-numeric id, the file/default switch, and the `JRException` path in `printBillingInvoice`. HEAD/over-limit also assert that `INVOICE_DIR` is empty. The JSP integration test checks for `???key???`.
- The commit trailers match the controller block, without `-s`.

### Issues
#### Critical (Must Fix)
- None.

#### Important (Should Fix)
1. **F6's silent drop is only fixed for exceptions that escape the printer. The main render failure is still dropped silently, and the dropped bill is still stamped "Printed".** (Partly plan-mandated: the brief named only the outer catch and kept the printer's swallowing.)
   - **The path:**
     - `PdfRecordPrinter.printBillingInvoice` still catches and logs `JRException` (Jasper fill/export failures) and `IOException` (a clinic logo it cannot read) (`PdfRecordPrinter.java:~496-499`). It writes nothing, or a partial PDF.
     - `renderPrintPDF` still returns `true` (`BillingInvoice2Action.java:297-306`). The empty or partial staged file is added to `fileList` and its invoice to `renderedInvoiceNos` (:185-188).
     - The list then merges with the lenient `ConcatPDF.concat(fileList, pdfBuffer)` (:202). That call skips unreadable inputs (`ConcatPDF.java:120-156`, `normalizeSource` → `skipUnreadableSource`), and its "skipped" count is ignored.
   - **Effect:** the user gets a merged PDF missing a selected bill, and :208-210 still calls `addPrintedBillingComment` for that bill. That is exactly the F6 behaviour the brief describes ("silently drops any invoice that fails"). The commit message's claim, "One invoice that fails to render now fails the whole list", is true only for runtime exceptions.
   - **Fix (either one):**
     - use `ConcatPDF.concatRequired(fileList, pdfBuffer)`, which throws on any unreadable or zero-page input and is caught at :219 → 500, no comments;
     - or render each invoice into a buffer, check `isPdf` as the single path does (:115-125), and `failPdfResponse` otherwise.
   - **Test:** add one where the printer writes nothing (or writes non-PDF bytes) for the second invoice. Expect 500, no download and no comment.

#### Minor (Nice to Have)
1. Cache staleness edge, `PdfRecordPrinter.java:~370-381`: the key is path + `lastModified()` + `length()`.
   - A same-length edit within the filesystem's mtime granularity keeps the old compile until the next change.
   - So does a replacement that preserves an equal mtime (`cp -p`, `rsync -t`, tar extraction).
   - For typical admin edits this is fine. Hashing the bytes (read the small file, then SHA-256) would close the gap at negligible cost.
2. `BillingOnStatusViewModel.java:25, :240`: a view model in `billings.ca.on.viewmodel` now imports a web action class (`commn.web.BillingInvoice2Action`), inverting the layering (brief-directed). The new getter also sits right after the orphaned "Coalesce null Strings…" Javadoc (:238-240), so that comment now appears to document the wrong member. Add a blank line or move the getter.
3. `BillingInvoice2Action.java:184-193`: when invoice N fails, the empty or partial staged file `BillingInvoiceN_*.pdf` stays in `INVOICE_DIR` beside the good copies. This is pre-existing behaviour and the brief keeps the INVOICE_DIR copies, but a 0-byte "copy" there is misleading. Consider deleting the failing invoice's own staged file.
4. `PdfRecordPrinterTemplateCacheUnitTest.shouldNotCacheFailedCompile_whenTemplateIsInvalid`: rewriting the file changes its length, so the recovery half would pass even under a design that cached failures by key. The second `assertThatThrownBy` is what actually pins that a failure is not stored as a `null` report. This is acceptable; a comment would make the intent clearer.

### Assessment
**Task quality:** Needs fixes
**Reasoning:** F8 is complete and well defended: I verified the caller audit, the CSRF path and the thread-safe cache, and the 100-invoice limit is visible on the page and on the server. F6's "silently drops any invoice that fails" remains for Jasper fill/export and logo failures, which the printer swallows. The lenient merge then drops that invoice and still stamps it "Printed". The fix is one line (`concatRequired`) plus a test.
