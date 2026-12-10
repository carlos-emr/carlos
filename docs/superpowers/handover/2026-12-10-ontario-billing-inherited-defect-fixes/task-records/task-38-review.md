# Task 38 review (D5, GST whole-number rate) - commit 790efd3005

### Spec Compliance
- ✅ Spec compliant. Every brief item has its hunk:
  - Action: `GstControl2Action.java` WHOLE_PERCENT `\d{1,3}` pattern, `> 100` check, try/catch removed, `NOT_SAVED_MESSAGE` text unchanged, blank branch kept.
  - Service: `GstSettingsService.java` throws `IllegalArgumentException("GST percent must be a whole number from 0 to 100")` for null, negative, >100 and fractional (stripTrailingZeros().scale() > 0), before the loop.
  - JSP: `gstControl.jsp` script block and `onclick` removed, `inputmode="numeric"` added, no `pattern`, `#gstControlErrors` block untouched, no new i18n key.
  - Tests: all brief tests are present with the names and value lists given. `shouldUpdateAllRows_whenSettingPercent` now uses "13".
- Whitespace: " 13 " is trimmed and saved as 13. This is the existing trim, and it is tested (`GstControl2ActionUnitTest.shouldSaveTypedNumber_whenPercentHasSurroundingWhitespace`).
- Sole-caller claim: the diff shows only the action calling the service. I did not re-grep (not a concrete risk beyond the report's grep).
- ⚠️ Cannot verify from the diff: the RED/GREEN numbers in the report, and that `JspOutputEncodingPolicyUnitTest`, the jsp-inline-scripts node test and the node inventory are unaffected (report says they are).

### Strengths
- `GstControl2Action.java` POST branch: every refused input gets the visible `NOT_SAVED_MESSAGE` via `#gstControlErrors`. The old silent digit-stripping (5.5 became 55, -5 became 5) is gone.
- ASCII-only `\d` closes the U+0663 trap that `new BigDecimal` would have saved as 3. It is tested (`GstControl2ActionUnitTest` refused list, `"٣"`).
- The `Integer.parseInt` after the pattern cannot throw: at most 3 ASCII digits. The dead catch was removed as the brief asked, so there is no swallowed exception.
- Service guard is defence in depth, with boundary tests (0, 100, "7.00") and refusal tests asserting `merge` never called.
- GET behaviour untouched. The action's `POST` check is unchanged and the report says the existing GET and contract tests pass.
- Refusal parity: the page `maxlength="3"` is consistent with the 3-digit pattern.

### Issues
#### Critical (Must Fix)
None.

#### Important (Should Fix)
None.

#### Minor (Nice to Have)
1. `GstControl2ActionUnitTest.java` (new `shouldNotRewriteEnteredPercent_forPageContract`) reads the JSP with the relative path `src/main/webapp/...`. It depends on the working directory being the repo root. The existing #7166 contract test does the same, so it is consistent, but it is fragile.
2. No browser check that "5.5" is refused and nothing saved (the report notes this and proposes adding it to the Task 43-49 Playwright scripts). The global "Additional tests" rule asks for a Playwright case when the change is browser-visible. The controller should confirm the Task 43-49 script gets the case, or accept the gap.
3. `GstControl2Action.java` leading zeros ("007") are saved as 7. This is harmless and matches the number typed, but it is not covered by a test. Fixed-width forms like "0013" (4 digits) are refused, which is correct.
4. The new `gstControl.jsp` page still has a bare `<html>` with no `lang`. This is pre-existing and not made worse; the constraint only forbids `lang="en"`. Unchanged by this task.

### Assessment
**Task quality:** Approved
**Reasoning:** The action and service now refuse every non-whole or out-of-range rate visibly, with the existing message and no second error block or i18n key. The tests cover the success, refusal and boundary paths. Only polish and a deferred browser check remain.
