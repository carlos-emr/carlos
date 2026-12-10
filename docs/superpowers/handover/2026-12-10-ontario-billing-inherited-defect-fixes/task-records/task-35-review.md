# Task 35 review (D1: private code edit keeps GST flag and service date), ff6fde46c6

### Spec Compliance
- ✅ Spec compliant. Every brief item has its hunk: parseGstFlag + updateCodeByName (ServiceCodePersister.java diff @80-112), assembler "1"/"0" (BillingOnEditPrivateCodeViewModelAssembler.java:136), JSP gstChecked/checkbox/hidden/date/setfocus/listener (billingONEditPrivateCode.jsp:197-201, date input, setfocus body, DOMContentLoaded), tests named as briefed. addCodeByStr and ServiceCodeLoader untouched (Keep honoured).
- Checked: the toggle concern. JSP:127-133 `setFlag()` posts "1" when ticked and "0" when unticked from any state, wired at the checkbox onclick (:198). One `name="gstFlag"` field only. So unticking posts "0" and reaches the new FALSE branch. The new node test pins this and runs the page's own function body.
- Checked: failed-edit/add re-render. `capturePrivateCodeFields` (ServiceCodePersister.java:263) echoes the posted "1"/"0", which the new `gstChecked` test (`== '1'`) restores correctly.
- Checked: `setfocus()` on load is safe: `forms[1].service_code` is a text input (JSP:181), and `forms[1]` is the edit form (:162).
- ⚠️ Not verifiable from the diff: browser behaviour (flatpickr showing the prefilled readonly date, checkbox state after Search). The report says no Playwright check was added; the controller should make sure Tasks 43-49 cover it. I did not re-run the suite; the report's 47-pass and RED evidence is plausible and consistent with the diff.

### Strengths
- Keep-stored-flag rule is implemented narrowly (null = skip) with exact-case switch; other columns still update on an unusable flag, and a test asserts the row is still merged.
- Output is encoded with `carlos:encode` htmlAttribute; no scriptlets; the old JS-string-embedded flag is removed.
- The node test exercises the real `setFlag()` source rather than a copy, and guards the "never empty hidden value" regression.
- RED evidence shown honestly, including that the setFlag cases were already green.

### Issues
#### Critical (Must Fix)
None.
#### Important (Should Fix)
None.
#### Minor (Nice to Have)
1. ServiceCodePersister.java (parseGstFlag default branch): an unusable posted flag (e.g. a crafted "on") silently keeps the stored flag and the save reports success. Plan-mandated and only reachable by a hand-crafted POST (the page posts only "1"/"0"), so Minor; a debug/warn log of the refusal (no PHI) would remove the silence.
2. scripts/billing-on-private-code-gst-toggle.test.js:20-21: setFlag is extracted by searching for `'\n            }'` (12-space indent). Re-indenting the JSP breaks the test with a clear assertion message, but it is brittle. The markup regexes (:55-57) likewise pin exact attribute quoting.
3. BillingOnEditPrivateCodeViewModelAssemblerUnitTest.java: `shouldRenderStoredGstFlagAndDate_forPageContract` reads the JSP with a cwd-relative `Path.of("src/main/...")`; it works under Maven's default basedir but not from another working directory. The node test covers the checked/hidden markup more precisely than the string `contains` checks here.
4. The new node test file must be listed by Task 50 in `docs/testing/release-2026.08-node-cases.json` (report already flags it).
5. No test shows a date-less stored code renders an empty date input (null date -> "" via ConversionUtils) and no test for the edit failure re-render with gstFlag "0"/"1"; coverage wish only.

### Assessment
**Task quality:** Approved
**Reasoning:** The persistence rule, the "1"/"0" rendering, and the page state all match the brief, and the untick-posts-"0" requirement is verified against the real `setFlag()` and pinned by a test. Only polish-level findings remain.
