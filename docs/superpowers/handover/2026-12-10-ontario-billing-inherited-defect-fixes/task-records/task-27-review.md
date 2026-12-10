### Spec Compliance
- ✅ Spec compliant. Every brief item has a hunk:
  - StyledReportText.java:49-57: `&` first, then `<` and `>`, then `&lt;br/&gt;` back to `<br/>`; null gives "".
  - BillingInvoiceTemplate.jrxml: two parameters declared after remit_to_phone; the six detail expressions are wrapped (@@ -205); the bill-to textField is x=40 y=83 w=208 h=120 with blankWhenNull, no markup or font; all seven patient fields carry the specified printWhen before `<expression>`.
  - docs/billing-ontario-module.md §5.5: one bullet.
  - Tests: the 2 brief unit cases and the 4 brief template cases are present with the brief's inputs and assertions.
- Extras requested by the controller are present:
  - `<style>` injection: StyledReportTextUnitTest `shouldEscapeStyleMarkup_forStoredDescription`, and on a real PDF `shouldPrintStyleTagAsText_whenDescriptionHoldsMarkup`.
  - Missing parameters keep the patient block: `shouldPrintPatientBlock_whenBillToParametersAreAbsent`.
  - Report-font matrix: report's script run, 137 tests across 6 scenarios plus a run with the invoice test added. The matrix itself is not in the diff.
- Rename commit (eb9ed8d5c6): class renamed to BillingInvoiceTemplateUnitTest, baseline line removed (surefire-unmatched-baseline.txt, 1 deletion), no other references.
- Commit trailers match the controller block (Co-Authored-By / Claude-Session / Signed-off-by), no `-s`, no extra model naming.
- Bill-to box fit: y 83+120=203 ends above the Email field at y=208. The fixed-height box is 120 px and the report says JasperTemplateFontPolicyUnitTest passed.
- ⚠️ Cannot verify from diff: font-matrix and Maven results (the report's claims). `PdfRecordPrinter` filling `use_billext` / `billext_billto` (:410-423) is outside the diff; the report describes it and I did not re-open it.

### Strengths
- Escape ordering is correct, and the entity-typed-as-text case is pinned (StyledReportTextUnitTest `shouldKeepEscapedBreakTextLiteral_whenStoredAsEntities`).
- Tests render a real PDF and read it back with PDFBox. RED output showed the expected failures, so the tests prove behaviour.
- Null-safe printWhen: a missing `use_billext` or `billext_billto` degrades to the old patient block, so a custom or older caller is unaffected.
- A stored `<style>` tag is now printed, not applied. This is a real output-injection hardening.
- BDD names have one underscore and carry `unit`/`billing` tags. Fixtures are FAKE data, with no PHI.
- The doc bullet states the full rule, including that a whitespace-only stored value counts as nothing.

### Issues
#### Critical (Must Fix)
None.
#### Important (Should Fix)
None.
#### Minor (Nice to Have)
- BillingInvoiceTemplate.jrxml (bill-to textField, h=120): no `textAdjust`, so a stored Bill-To of more than about 8 lines (or very long lines) is clipped on the PDF. The screen shows all of it. This is in the brief's spec; consider noting it in the doc bullet.
- StyledReportText.java:57: only the lowercase `<br/>` is kept. A stored `<br />` or `<BR/>` prints as text. This matches what apconfig.xml generates, so it is correct today; the Javadoc already says "that one separator".
- BillingInvoiceTemplateUnitTest.java:106: `shouldPrintStoredBillTo_whenUseBillToIsOn` asserts `contains("FAKE Insurer")` loosely because of the shared y position with Remit-To. Acceptable.
- docs bullet is top-level after the payment-history sub-list rather than the brief's literal "after :534". The report explains it, and it is reasonable.

### Assessment
**Task quality:** Approved
**Reasoning:** The implementation matches the brief and the controller's additions. The template tests exercise real PDF output, including the refusal-like paths (blank, absent and `on` with nothing stored). No defects found.
