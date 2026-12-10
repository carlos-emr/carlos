# Task 37 report (D7, Manage Billing Form premium list)

Commit: see `git log -1` (subject "fix(billing): Manage Billing Form lists every premium code once (#7154 D7)").

## Implemented
- `CtlBillingServicePremiumDaoImpl.search_ctlpremium`: JPQL now ends `order by b.serviceCode, c.billingserviceDate desc`.
- `ManageBillingFormViewModelAssembler.buildPremiumDeleteRows()`: package-private; description map via `putIfAbsent` (newest first), codes = sorted distinct `findByStatus("A")` codes (TreeSet), chunks of three, blanks past the end, "" description for a code with no fee row; array cap and `rCount - 3` loop and null guards removed.
- `manageBillingform_premium.jspf`: cells 2 and 3 wrapped in `<c:if test="${not empty row.codeN}">` (the `<td>`s stay).

## Delete of a code with no fee row (confirmed works)
`ManageBillingFormPremiumDelete2Action` (unchanged) collects every parameter containing "service" and calls `BillingFormConfigurationService.removePremiumServiceCodes`, which does `ctlBillingServicePremiumDao.findByServiceCode(code)` then `remove(id)` per row. This touches only `ctl_billingservice_premium`, never `billingservice`, so no fee row is needed. Proven by new H2 DAO test `shouldRemovePremium_whenItHasNoFeeRow` (premium "Z700A" with no fee row is absent from `search_ctlpremium` but present in `findByStatus`; the same findByServiceCode+remove sequence removes it). The action's mocked service test and `BillingFormConfigurationServiceUnitTest` (16 tests) also pass.

## Other callers of `search_ctlpremium`
grep over `src` (main, jsp, jspf, xml): only the interface declaration (`CtlBillingServicePremiumDao`), the impl, a Javadoc mention in `dto/PremiumRow.java`, and `ManageBillingFormViewModelAssembler.buildPremiumDeleteRows` (the sole caller). Existing tests: none reference it besides the new ones. The added ORDER BY therefore affects nobody else.

## Tests added
- `ManageBillingFormViewModelAssemblerUnitTest` (new, 5): the four brief tests plus `shouldReturnNoRows_whenNoActivePremiumCodes`.
- `CtlBillingServicePremiumDaoIntegrationTest`: `shouldOrderByCodeThenNewestFeeDate_whenSearchingPremium` (asserts full order Z800A, Z900A Newer, Z900A Older) and `shouldRemovePremium_whenItHasNoFeeRow`. Added `BillingServiceDao` autowire and an `entityManagerFactory` EntityManager (same unit name BillingServiceDaoIntegrationTest uses). No H2 skips; the queries are plain JPQL, MariaDB-safe (to be run in Task 52 Step 5).

## RED (before the DAO/assembler/jspf change; method already made package-private so tests compile)
Command: `mvn -B -ntp -q test -Dtest='ManageBillingFormViewModelAssemblerUnitTest,CtlBillingServicePremiumDaoIntegrationTest' ...`
```
Tests run: 5, Failures: 4 -- ManageBillingFormViewModelAssemblerUnitTest
  shouldShowAllCodes_whenFewerThanFourActive / shouldListPremiumCode_whenItHasNoFeeRow /
  shouldListEveryActivePremiumCodeOnce_whenCodesHaveSeveralFeeRows: Expecting actual ... (rows dropped / duplicated)
  shouldSkipEmptyPremiumCells_forPageContract: Expecting actual ... (no c:if)
Tests run: 4, Failures: 1 -- CtlBillingServicePremiumDaoIntegrationTest
  shouldOrderByCodeThenNewestFeeDate_whenSearchingPremium:
    actual   [("Z900A","Older"), ("Z900A","Newer"), ("Z800A","Other code")]
    expected [("Z800A","Other code"), ("Z900A","Newer"), ("Z900A","Older")]
```
(shouldRemovePremium_whenItHasNoFeeRow and shouldReturnNoRows_whenNoActivePremiumCodes pass before the change: they pin existing behaviour. The first DAO run also failed to inject with persistence unit "testPersistenceUnit"; fixed to "entityManagerFactory".)

## GREEN
`mvn -B -ntp -q test -Dtest='ManageBillingFormViewModelAssemblerUnitTest,CtlBillingServicePremiumDaoIntegrationTest,ManageBillingFormService2ActionUnitTest,BillingFormConfigurationServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` -> exit 0. Surefire XML: ManageBillingFormViewModelAssemblerUnitTest 5/0 fail; CtlBillingServicePremiumDaoIntegrationTest 4/0 fail/0 skipped (includes keep `shouldReturnMatchingPremiums_whenSearchingByServiceCode`); ManageBillingFormService2ActionUnitTest 12/0; BillingFormConfigurationServiceUnitTest 16/0.
`bash scripts/lint/check-encoder-null-safety.sh` -> Result: PASS (0 violating files). `bash scripts/lint/check-bdd-test-naming.sh` -> passed.

## Keep tests
All named Keep tests were found under their names (`shouldReturnMatchingPremiums_whenSearchingByServiceCode`, `ManageBillingFormService2ActionUnitTest`). `ManageBillingFormPremiumDelete2Action` has no dedicated unit test; coverage is `BillingFormConfigurationServiceUnitTest` (remove paths) plus the new DAO test. Action unchanged.

## Notes / concerns
- No browser check added (could be folded into Tasks 43-49 scripts; not done here).
- Codes with null serviceCode in `findByStatus` are skipped.
- Task 36 files untouched. No push.

## Fix round 1
Added `shouldSkipPremiumWithNullServiceCode_whenListingActiveCodes` (findByStatus returns a null-code premium and A001A; expects one row for A001A). Test-only commit; production code unchanged.
RED (guard temporarily removed): `Tests run: 6, Errors: 1` -- `NullPointerException: Cannot invoke "java.lang.Comparable.compareTo(Object)" because "k1" is null` at the new test. Guard restored afterwards.
GREEN: Step 4 command (plus BillingFormConfigurationServiceUnitTest not rerun): ManageBillingFormViewModelAssemblerUnitTest 6/0 failures, CtlBillingServicePremiumDaoIntegrationTest 4/0, ManageBillingFormService2ActionUnitTest 12/0; BDD naming check passes.
