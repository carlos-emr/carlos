# Task 18 report: RA header reuse and renamed-copy refusal (#7154 B4)

**Status:** DONE_WITH_CONCERNS (concerns are minor, listed at the end)
**Commit:** `a98d99c30d` fix(billing): reuse an empty RA header and refuse a renamed copy of an imported RA (#7154 B4)
**Base:** `510ef6a818`

## What was implemented

- **Header lookup** (`BillingOnRaService.importRAFile`, first HR1 of a payment date). The old code kept only the
  *last* header id from `findCurrentByFilenamePaymentDate` and persisted a new header whenever that one had no
  details. Now every header of the file and date is examined: if any holds details, the lowest such id is used and
  `recFlag = 0` (nothing written); else if any exist, the lowest empty id is reused with `recFlag = 1` (no persist);
  else a new header is persisted exactly as before. The Task 17 `claimIdFromAccountingNumber` code is untouched.
- **Signature** `private record RaSignature(paymentDate, payable, total, records, claims)` in a `LinkedHashMap` by
  payment date. Recorded at both group ends (beside the in-loop merge before the next HR1 is read, and after the
  final merge) only when `recFlag == 1`. A repeated date keeps the first payable and takes the latest total and
  running counts.
- **Check** `refuseRenamedCopy` runs once after the final merge, before `return true`. For each signature, each
  `findCurrentByPaymentDate(date)` header with a different filename matches only when payable (non-null, trimmed),
  total (non-null, commas removed, trimmed, `BigDecimal.compareTo == 0`; parse failure = no match, no string
  fallback), records and claims (non-null, trimmed, equal to the counts) all match. `content` is never read. On a
  match: `throw new RaAlreadyImportedException(h.getFilename(), date, signature.total())`.
- **`RaAlreadyImportedException`** (new, CARLOS header, `serialVersionUID`, `@since 2026-12-10`), message
  "Remittance advice already imported from another file" (no file names, no PHI), getters as specified.
- **DAO** `RaHeaderDao.findCurrentByPaymentDate(String)`:
  `select h from RaHeader h where h.paymentDate = ?1 and h.status <> ?2 order by h.id`, `?2 = "D"`.
- **`OnRaImportService`**: `ImportOutcome.ALREADY_IMPORTED(true)`; `catch (RaAlreadyImportedException)` before
  `catch (Exception)` sets `raAlreadyImported` (TRUE), `raAlreadyImportedFile`, `raAlreadyImportedPaymentDate`,
  `raAlreadyImportedTotal`, logs INFO "RA file {} was not imported: the same remittance advice was already imported
  from {}" with `LogSafe.sanitize` on both names. `ViewGenRa2Action` unchanged (`ok()` true -> no "RA import failed").
- **`onGenRA.jsp`**: warning banner after the `raInboxNameTaken` block, hard-coded English (B4-1), JSP comment, all
  three values through `<carlos:encode>`.
- **Docs**: RA paragraph appended; §7 row `RaAlreadyImportedException | Exception | Renamed copy of an imported RA;
  rolls the import back` (placed alphabetically).

## Tests

Brief tests (all added): the 9 `BillingOnRaServiceUnitTest` cases, `OnRaImportServiceUnitTest.shouldReportAlreadyImported_whenTheServiceRefusesADuplicate`,
`RaHeaderDaoIntegrationTest.shouldReturnOnlyCurrentHeaders_byPaymentDate`, the two banner tests.

Additional tests:
- `BillingOnRaServiceUnitTest.shouldWriteDetailsUnderTheLowestEmptyHeader_whenItIsListedFirst` (other branch of the lowest-id choice).
- `BillingOnRaServiceUnitTest.shouldNotCompareTheFile_whenItWasAlreadyImportedUnderItsOwnName` (Keep: a re-import
  under its own name writes nothing and is not refused even when another file holds the same RA).
- `BillingOnRaServiceUnitTest.shouldStoreTheLatestTotalAndRunningCounts_whenAPaymentDateRepeatsWithoutAMatch`
  (stored header with the first group's 1/1 counts must not match the running 2/2 signature).
- `OnRaImportServiceUnitTest.shouldLogBothFileNames_whenTheServiceRefusesADuplicate` (LogCapture).
- **New H2 real-transaction test** `BillingOnRaImportTransactionIntegrationTest` (no existing H2/proxy test of
  `importRAFile` existed). Same approach as #7166's `BatchBillingSubmissionTransactionIntegrationTest`: the test runs
  with `Propagation.NOT_SUPPORTED`, the service is a `new BillingOnRaService(realRaDetailDao, realRaHeaderDao, mock)`
  behind a `ProxyFactory` + `TransactionInterceptor(realTransactionManager, AnnotationTransactionAttributeSource)`.
  A stored header for `PA9901.001` (20261115, 123.45) is committed first; rows are deleted before and after each test.
  - `shouldCommitNothingFromTheFirstGroup_whenALaterGroupIsARenamedCopy`: `PA9901.001-2` with a 20261101 group, then a
    matching 20261115 group -> throws; no `raheader` row for the copy, no `radetail` row, stored header untouched.
  - `shouldCommitEveryGroup_whenTheOtherFileHoldsADifferentRemittanceAdvice`: control, same file with stored total
    999.99 -> both headers and both details are committed and seen by the same queries (so the empty result above is
    not vacuous).
  - `shouldReuseTheCommittedEmptyHeader_whenTheSameZeroClaimFileIsImportedAgain`: two committed imports of a
    zero-claim file leave exactly one header with records/claims 0.
  - **Mutation proof**: with `rollbackFor = Exception.class` removed from the class annotation, the first test fails
    with `Expecting empty but was: [RaHeader[id=3], RaHeader[id=4]]` (both groups committed). Restored afterwards.
  - H2 note: the entity-generated schema makes `raheader.content` `varchar(255)` (Flyway has `text`), which cannot
    hold the summary every import merges. The test widens the column in `@BeforeEach` only when it is narrower than
    65535 (H2: `ALTER COLUMN ... SET DATA TYPE VARCHAR(65535)`; other DBs: `MODIFY content TEXT`). Widening only.

DAO flush: `RaHeaderDao` is **not** HibernateDaoSupport-based (it is `AbstractDaoImpl`, JPA `entityManager`), and the
test context keeps the Hibernate Session and JPA EntityManager separate, so the DAO test flushes with
`entityManager.flush()` (plus `clear()`), per global-constraints, not `hibernateTemplate.flush()`.

## TDD evidence

RED 1 (compile), command:
`mvn -B -ntp -q test -Dtest='BillingOnRaServiceUnitTest,OnRaImportServiceUnitTest,RaHeaderDaoIntegrationTest,BillingOnPartialResultBannersJspIntegrationTest,BillingOnRaImportTransactionIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
```
[ERROR] .../BillingOnRaImportTransactionIntegrationTest.java:[112,31] cannot find symbol  symbol: class RaAlreadyImportedException
[ERROR] .../BillingOnRaServiceUnitTest.java:[472,25] cannot find symbol  symbol: method findCurrentByPaymentDate(java.lang.Object)
[ERROR] .../BillingOnRaServiceUnitTest.java:[549,39] cannot find symbol  symbol: method getStoredFilename()
```
Expected: the exception, DAO method and enum value did not exist.

RED 2 (after adding the exception class, the DAO method and the `ALREADY_IMPORTED` constant only), same command:
`Tests run: 85, Failures: 8, Errors: 5` -
- 4 refusal unit tests: no exception thrown (no check yet);
- 3 reuse unit tests: `NullPointer ... RaHeader.getId() is null` - the old code persisted a NEW header (mock persist
  assigns no id), i.e. it did not reuse the existing header;
- both OnRaImportService tests: `but was: IMPORT_FAILED`;
- banner test: no banner;
- transaction IT: refusal test failed at the `assertThatThrownBy` (nothing thrown); the other two errored on the
  H2 `content VARCHAR(255)` limit, which led to the column widening above.

GREEN, the brief's Step 4 command plus the new IT and RaDetailDao Keep test:
`mvn -B -ntp -q test -Dtest='BillingOnRaServiceUnitTest,OnRaImportServiceUnitTest,RaHeaderDaoIntegrationTest,BillingOnPartialResultBannersJspIntegrationTest,DocumentUploadServletUnitTest,ViewOnGenRaSummary2ActionUnitTest,BillingOnRaImportTransactionIntegrationTest,ViewGenRa2ActionUnitTest,RaDetailDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` -> exit 0
```
RaHeaderDaoIntegrationTest                       tests=7  failures=0 errors=0 skipped=0
RaDetailDaoIntegrationTest                       tests=18 failures=0 errors=0 skipped=0
OnRaImportServiceUnitTest                        tests=9  failures=0 errors=0 skipped=0
BillingOnRaServiceUnitTest                       tests=51 failures=0 errors=0 skipped=0  (52 after the extra lowest-id test, re-run green)
BillingOnRaImportTransactionIntegrationTest      tests=3  failures=0 errors=0 skipped=0
ViewOnGenRaSummary2ActionUnitTest                tests=5  failures=0 errors=0 skipped=0
BillingOnPartialResultBannersJspIntegrationTest  tests=15 failures=0 errors=0 skipped=0
DocumentUploadServletUnitTest                    tests=23 failures=0 errors=0 skipped=0
```
(`ViewGenRa2ActionUnitTest` does not exist; the pattern matched nothing.) Keep tests in those classes all passed,
including `shouldResetHeaderTotals_whenImportFileContainsMultipleH1Records`, #7166's same-date / interleaved /
already-imported tests, `shouldReturnFalse_whenImportRAFileThrows`, `shouldFindCurrentHeaders_byFilenameAndPaymentDate`,
both parameterized banner tests and the DocumentUploadServlet tests. No H2 skips.

Also run: `JspOutputEncodingPolicyUnitTest`, `JspPageEncodingRegressionTest`, `MutatorActionGetRejectionContractUnitTest`
(exit 0); `scripts/lint/check-encoder-null-safety.sh` PASS; `scripts/lint/check-bdd-test-naming.sh` passed.

Manual Playwright (`scripts/billing-on-ra-import-playwright-checks.js`) was not run (no Tomcat here). By reading:
identical bytes re-uploaded under the same name keep the same key and land in the "header holds details -> write
nothing" path, so the script's expectation is unchanged.

## Files changed

- new `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/RaAlreadyImportedException.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnRaService.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OnRaImportService.java`
- `src/main/java/io/github/carlos_emr/carlos/commn/dao/RaHeaderDao.java`, `RaHeaderDaoImpl.java`
- `src/main/webapp/WEB-INF/jsp/billing/CA/ON/onGenRA.jsp`
- `docs/billing-ontario-module.md`
- tests: `BillingOnRaServiceUnitTest`, `OnRaImportServiceUnitTest`, `RaHeaderDaoIntegrationTest`,
  `BillingOnPartialResultBannersJspIntegrationTest`, new `BillingOnRaImportTransactionIntegrationTest`

## Self-review

- Matches the brief's algorithm and exact strings (exception message, log text, attribute names, banner wording,
  DAO HQL, doc row). No schema change; nothing under `database/**` or `.github/**`.
- Output encoded with `<carlos:encode>`; HQL parameterized; log uses `LogSafe`; no PHI anywhere (file names, a date
  and a total only). No security checks touched. No swallowed exception: the new catch sets the banner and logs.
- Every new branch has a test: lowest-id choice both ways, details/empty/none, `recFlag` 0/1 at both group ends,
  repeated date, own-file skip, each of the seven match conditions failing, total null/unparseable/different/equal,
  the service catch.

## Concerns

1. The DAO test uses `entityManager.flush()` rather than the dispatch note's `hibernateTemplate.flush()` because
   `RaHeaderDao` is a JPA DAO (the note said "if it is; check").
2. The new IT widens H2's `raheader.content` (entity-generated `varchar(255)`; production is `text`) in its own
   setup. It is widening only and idempotent, but it changes the shared in-memory schema for later test classes in
   the same JVM. An alternative is `@Column(columnDefinition = "text")` on the entity, which is outside this task.
3. A stored header with a NULL `filename` (possible in old data) counts as "another file"; if it fully matches, the
   banner names an empty file. Not reachable from CARLOS-written rows.
4. The new source files need coverage-floor records in Task 51 (`RaAlreadyImportedException`, and re-records for the
   changed `BillingOnRaService`, `OnRaImportService`, `RaHeaderDaoImpl`).

---

## Fix report (controller cleanup after review)

1. **H2 column width moved into the mapping.** `RaHeader.content` now has `@Column(length = 65535)` (the same as
   `BillingNotes.note`, using `length` and not `columnDefinition`), with a comment explaining two things:
   - Flyway declares the column `TEXT`.
   - The length only shapes generated test DDL; nothing in `src/main` sets hbm2ddl, so MariaDB runtime is unchanged.

   The ALTER helper in `BillingOnRaImportTransactionIntegrationTest` is removed completely: the method, the
   `DataSource` field, the `java.sql`/`javax.sql` imports and the `throws Exception` on `setUp`. The generated H2 DDL
   in the run log now reads `content varchar(65535)`, not a CLOB.
2. **Records and claims told apart.** This importer counts each H4 as a record (`count`, stored in `records`) and
   each H5 as a claim (`tCount`, stored in `claims`). The new fixture `twoClaimsThreeItemsFile()` holds two H4s, the
   second with two H5s, so it produces records "2" and claims "3".
   - `shouldRefuseTheFile_whenRecordsAndClaimsEachMatchTheirOwnField`: the stored header has records "2" and claims
     "3", so the file is refused. The test also asserts the persisted header's records/claims are 2/3.
   - `shouldImportNormally_whenTheStoredRecordsAndClaimsAreSwapped`: the stored header has records "3" and claims
     "2", so the file is not refused and one header and three details are written.
   - Mutation check: I swapped `count`/`tCount` in both `recordSignature` calls. The refusal test failed and the
     swapped-case test errored with `RaAlreadyImportedException`. I then restored the source; `git diff` was clean
     for that file.

Command (brief Step 4 + the transaction IT + RaDetailDao + the broader `BillingONCHeader1DaoIntegrationTest`;
there is no other H2 class touching RaHeader):
`mvn -B -ntp -q test -Dtest='BillingOnRaServiceUnitTest,OnRaImportServiceUnitTest,RaHeaderDaoIntegrationTest,BillingOnPartialResultBannersJspIntegrationTest,DocumentUploadServletUnitTest,ViewOnGenRaSummary2ActionUnitTest,BillingOnRaImportTransactionIntegrationTest,RaDetailDaoIntegrationTest,BillingONCHeader1DaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` -> exit 0
```
BillingOnRaServiceUnitTest                       tests=54 failures=0 errors=0 skipped=0
OnRaImportServiceUnitTest                        tests=9  failures=0 errors=0 skipped=0
RaHeaderDaoIntegrationTest                       tests=7  failures=0 errors=0 skipped=0
RaDetailDaoIntegrationTest                       tests=18 failures=0 errors=0 skipped=0
BillingOnRaImportTransactionIntegrationTest      tests=3  failures=0 errors=0 skipped=0
BillingONCHeader1DaoIntegrationTest              tests=63 failures=0 errors=0 skipped=0
BillingOnPartialResultBannersJspIntegrationTest  tests=15 failures=0 errors=0 skipped=0
DocumentUploadServletUnitTest                    tests=23 failures=0 errors=0 skipped=0
ViewOnGenRaSummary2ActionUnitTest                tests=5  failures=0 errors=0 skipped=0
```
BDD naming lint passed.

Files: `src/main/java/io/github/carlos_emr/carlos/commn/model/RaHeader.java` (now changed on the branch, so it needs a
Task 51 floor record), `BillingOnRaImportTransactionIntegrationTest.java`, `BillingOnRaServiceUnitTest.java`.
Not checked here: the generated-schema MariaDB DDL for `length = 65535`. Hibernate's MariaDB dialect normally emits
`text` for this length; Task 52 Step 5 runs the DAO tests there.
