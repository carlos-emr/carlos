# Task 33 report (C6, EA error report provider filter)

## Implemented
`BillingONEAReportDaoImpl.findByMagic(List<BillingProviderDto>, ...)`: removed the dead `providerAppender`/`hasProviderData` branch. Each DTO with a non-blank OHIP number now builds a `pa` (ohipNo/groupNo/specialty, index-suffixed params) merged with `providerSubclauseAppender.or(pa)`. If no clause results, returns an empty list without querying; otherwise `appender.and(providerSubclauseAppender)` before the date clauses. Single-provider overload untouched.

## Appender check
`ParamAppender.or(ParamAppender)` calls `QueryAppender.or(QueryAppender)`, which wraps the sub-clause in parentheses, then `mergeParams` copies the params. Params keep their `ohipNoN` suffix, so nothing collides. Behaves as the brief says; still fully parameterized. One caveat: `ParamAppender.and(clause,name,value)` skips a clause whose value is null, so a provider with an OHIP number but a null group or specialty drops that sub-clause (narrower filter, not wider than that provider's OHIP). The assembler's DTOs always default specialty to "00" and set a group number, so this does not arise in practice.

## Caller trace
`BillingOnStatusViewModelAssembler.buildRejectedRows` calls the list overload only when the provider is the literal "all", via `BillingOnLookupService.getProviderObjList("all")`, which is `providerDao.getActiveProviders()`.
Effect of the change on who is listed:
- Inactive providers: their EA rows no longer appear under "All Providers". That is the intended fix (they were previously included only because the filter was dropped).
- Active providers with no OHIP number: skipped, but an EA row is keyed by provider OHIP number, so such a provider has no rows to lose. No provider a user would expect is left out.
- The page gives no signal for either case. I judged none needed (rows of an inactive provider remain reachable by selecting that provider individually through the single-provider path). No UI added.
Note: when providerNo is empty the assembler iterates the dropdown providers and uses the single-provider overload, which is unchanged.

## TDD
RED: `mvn -B -ntp -q test -Dtest=BillingONEAReportDaoIntegrationTest ...` -> `Tests run: 8, Failures: 4`: shouldReturnOnlyListedProviders_whenFindingByProviderList, shouldReturnEmpty_whenNoProviderHasOhipNumber (`Expecting empty but was: [BillingONEAReport[id=4], BillingONEAReport[id=5]]`), shouldIgnoreProviderWithBlankOhipNumber_whenOthersAreListed, shouldReturnEmpty_whenProviderListIsEmpty (`Expecting empty but was: [BillingONEAReport[id=14]]`). Expected: the filter was never added.
GREEN: same plus `BillingOnErrorReportServiceIntegrationTest,BillingOnErrorReportServiceUnitTest`: exit 0; surefire XML: DaoIntegrationTest tests=8 failures=0 skipped=0 (includes Keep `shouldFindReports_byMagicParameters`), ErrorReportServiceIntegrationTest 4/0/0, ErrorReportServiceUnitTest 7/0/0.
`scripts/lint/check-bdd-test-naming.sh`: passed.

## Files
- src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingONEAReportDaoImpl.java
- src/test/java/io/github/carlos_emr/carlos/commn/dao/BillingONEAReportDaoIntegrationTest.java (4 new tests, plus fixture helpers)

## Concerns
None blocking. The test uses plain H2 persists (no MariaDB-only features); it matches `*Dao*IntegrationTest`, so CI will also run it on MariaDB (not run locally).
