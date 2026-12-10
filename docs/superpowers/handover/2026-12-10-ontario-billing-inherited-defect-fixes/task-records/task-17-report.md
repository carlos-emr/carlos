# Task 17 report (B1, B3)

Implemented: OB_CODES/COLPOSCOPY_CODES are package-private List<String>; BillingRaReportService/BillingOnRaService.getRABillingNo4Code take List<String> (null/empty -> empty list, no DAO call; billingNo <= 0 skipped; HashSet dedupe kept); new static claimIdFromAccountingNumber (blank/null 0, ASCII digits -> int, otherwise -1, overflow -1) replaces the HR4 validnum loop.

RED: `mvn -o test -Dtest=<4 classes>` failed at testCompile: getRABillingNo4Code(String,List) mismatch, claimIdFromAccountingNumber not found, assembler captor type mismatch (as predicted).
GREEN: same plus ViewOnGenRaSummary2ActionUnitTest: OnRaSummaryViewModelAssemblerUnitTest 2, BillingOnRaServiceUnitTest 40, BillingRaReportServiceUnitTest 6, ViewOnGenRaSummary2ActionUnitTest 5, RaDetailDaoIntegrationTest 17 (H2, real query with a two-code list); all pass, 0 skipped. check-bdd-test-naming passes.
Extra tests: null and 11-digit accounting numbers in the parameterized case (coverage of the overflow branch).
DAO query itself was already correct (binds the list); the new H2 test guards the list contract. It is named *DaoIntegrationTest so the MariaDB job runs it; not run on MariaDB here.
Files: the 3 main files, 3 existing tests, new OnRaSummaryViewModelAssemblerUnitTest.
Follow-up commit adds shouldMatchTheFullObAndColposcopyLists_whenFindingByServiceCodes (all 22 codes, H2, RaDetailDaoIntegrationTest now 18 passing). Concerns: none.
