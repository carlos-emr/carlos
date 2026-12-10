# Task 6 report (A7 ministry unit counts)

Implemented: `BillingReviewServiceParam.isMinistryServiceCount/isMinistryBillType`, `BillingOnConstants.BILLTYPE_MINISTRY_PREFIXES`,
validator rule (once per request, only for rows passing isValidMultiplier), `validateMinistryServiceCounts` backstop in `addABillingRecord`
(HCP/RMB/WCB, `MINISTRY_UNIT_SAVE_REJECTED`), shortcut page 2 `CalcResult.errorHtml` (shown on preview; Confirm throws before persistBills, both save paths).
Not touched: OhipClaimFileService, serviceAt/isValidMultiplier, third-party units.

RED (before implementation, the 3 test classes): validator 19 failures of 41, submission service 6 of 52, shortcut 6 of 13 (all reject/refuse/error tests; accept tests passed as pins).
GREEN: full brief command: validator 41, submission 52, shortcut calc 13, multisite 3, SLI label 6, BillingOnSave2Action 33, OhipClaimFile 66; 0 failures/errors/skips. BDD naming lint passes.

Extra tests: validator (all 18 reject combos, once-only message with several bad rows), submission (null unit, extra rejects), shortcut (parameterized 0/100/-1/1.5 preview, legacy `billing` path refusal with no persist, blank unit accepted).
Files: the 5 main + 3 test files in the brief.
Concerns: none. No Playwright check added (page-visible error text only; covered by unit tests).
