# Task 7 report (A9, A15)
Status: DONE_WITH_CONCERNS (Playwright check not re-run: no running Tomcat/dev DB here).

Implemented: `percentSubtotal(values)` (integer ten-thousandths, HALF_UP, null on unparseable) before `calculateTotal`; premium input now has id/name `percCodeSubtotal_${prow.rowIndex}` and `onBlur="calculateTotal();"`; `onCheckMaster` collects checked values, uses percentSubtotal ("0.00" on null), keeps the min/max clamp, and totals via `calculateTotal()`. Load-time loop untouched. Javadoc on `getItemObj`.

RED: `node --test scripts/ontario-billing-form-regressions.test.js` -> 3 new tests failed ("Missing function percentSubtotal"; id missing; Math.round still present), 6 pass.
GREEN: same command -> pass 9, fail 0 (includes the two Keep tests).
`mvn ... -Dtest=JspOutputEncodingPolicyUnitTest` -> Tests run: 6, Failures 0; no baseline change.
Extra cases added to the half-up test: [] -> "0.00", mixed bad value -> null, 5-decimal value -> null.
Not run: scripts/gap-billing-bill-form-validations-playwright-checks.js (needs live app). The `.first()` still hits a service row (service rows render before percentage rows).
Files: billingONReview.jsp, BillingClaimSubmissionService.java (Javadoc only), scripts/ontario-billing-form-regressions.test.js.
Concern: the premium input with an id is now summed by calculateTotal on load-time/blur; load-time value is "0.00" so no effect.

## Fix report: behavioural onCheckMaster test
Added `premium checkbox handler sums only checked boxes and totals through the page` (helper `premiumHandlerHarness`). It extracts onCheckMaster from the JSP, renders the percJsHandlers c:forEach per handler (iCheckNo/min/max substituted), loads percentSubtotal/updateElement/calculateTotal, and runs it against fake `document.forms[0]` with real names `percCode_N` / `percCodeSubtotal_N` / `total`. Covers (a) single bare checkbox 1.0050 -> 1.01 no double count, (b) several boxes with unchecked ones, (c) min and max clamp, (d) unparseable fee -> 0.00, (e) total = premium 2.14 + service 30.00 = 32.14.
Command: `node --test scripts/ontario-billing-form-regressions.test.js` -> pass 10, fail 0.
