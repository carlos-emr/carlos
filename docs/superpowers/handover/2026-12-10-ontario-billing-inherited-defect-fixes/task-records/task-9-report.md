# Task 9 report (A16)
Implemented setDisabledIfPresent + null-safe checkSettle; validateAllItems loops billingamount{idx} until a missing id.
New scripts/ontario-billing-correction-regressions.test.js (3 tests: third-party no-throw, first-party toggles all inputs, every rendered row validated incl. billingamounttmp decoy).
RED: `node --test scripts/ontario-billing-correction-regressions.test.js` -> 3 fail (Missing function setDisabledIfPresent x2; row 7 "abc" not rejected, validateAllItems returned true).
GREEN: same + ontario-billing-form-regressions.test.js -> pass 19, fail 0. check-bdd-test-naming passed.
Not run: the two billing-on-correction Playwright checks (no Tomcat at localhost:8080).
Note: the RED for test 1 fails on the missing helper rather than the TypeError, since the helper is looked up first.
