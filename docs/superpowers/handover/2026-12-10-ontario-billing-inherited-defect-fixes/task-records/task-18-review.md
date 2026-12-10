# Task 18 review: RA header reuse and renamed-copy refusal (#7154 B4)

Commit `a98d99c30d` (base `510ef6a818`), 12 files, +889/-16. Read the full review package once. Focused checks outside the diff are listed under each finding.

### Spec Compliance
- ✅ Spec compliant. Every file the brief lists has its hunk: `RaAlreadyImportedException.java` (new), `BillingOnRaService.java`, `RaHeaderDao.java`, `RaHeaderDaoImpl.java`, `OnRaImportService.java`, `onGenRA.jsp`, `docs/billing-ontario-module.md`, and the four named test classes. The extra `BillingOnRaImportTransactionIntegrationTest` is the test the controller asked for.
- Header lookup (`BillingOnRaService.java:230-255`) matches the brief's pseudo-code. It takes the lowest id with details and sets `recFlag=0`; otherwise it reuses the lowest empty id with `recFlag=1`; otherwise it persists a new header exactly as before.
- `recordSignature` is called at both group ends (`:188` before the next HR1 re-reads `payable`/`total`, and `:399` after the final merge). It records only when `recFlag == 1`, and on a repeated date it keeps the first payee and takes the latest total and running counts (`:429-437`).
- `refuseRenamedCopy` (`:402`, `:451-461`) runs once before `return true`. The match rules are in `sameRemittanceAdvice`/`sameAmount` (`:463-484`): payee and records/claims must be non-null and equal after trimming; totals have commas stripped and are compared with `BigDecimal.compareTo`; a parse failure is no match and there is no string fallback. `content` is never read.
  - Checked that the mapping fits: `mergeRaHeaderSummary` stores `records=count` and `claims=tCount` (`:497-498`), and that is what the signature passes.
- DAO HQL is exactly as briefed (`RaHeaderDaoImpl.java:65-71`), with parameters bound.
- `OnRaImportService.java:54,120-131`: `ALREADY_IMPORTED(true)` exists, the catch comes before `catch (Exception)`, all four attributes are set, and the INFO log uses `LogSafe.sanitize` on both names.
  - Checked the only caller (`ViewGenRa2Action.java:70-75`): `ok()` true means no `raImportFailed`, and the `SUCCESS` forward to `onGenRA.jsp` (`struts-billing.xml:884`) keeps the request attributes.
  - Checked that `importRAFile` has no other caller in `src/main` and that neither `OnRaImportService` nor `ViewGenRa2Action` is `@Transactional`, so the inner rollback cannot surface as an `UnexpectedRollbackException`.
- `onGenRA.jsp:130-142`: banner with hard-coded English (B4-1), a JSP comment, and all three values through `<carlos:encode>`. Docs: RA paragraph appended and §7 row added.
- Allowed deviation: `RaHeaderDaoIntegrationTest` flushes with `entityManager.flush()`, not the brief's `hibernateTemplate.flush()`. `RaHeaderDaoImpl` extends `AbstractDaoImpl` (JPA), so global-constraints prescribe `entityManager.flush()` here. Correct.
- Commit trailers: the three-line block is present, there is no `-s` duplicate, and the body has no model name (`git show -s a98d99c30d`).
- ⚠️ Cannot verify from the diff:
  - The manual Playwright re-upload check (`scripts/billing-on-ra-import-playwright-checks.js`) was not run because there is no Tomcat here. The controller should cover it in the Task 43-49 browser pass.
  - The report shows the GREEN table at 51 `BillingOnRaServiceUnitTest` cases. The 52nd (`shouldWriteDetailsUnderTheLowestEmptyHeader_whenItIsListedFirst`) is reported "re-run green" without output.
  - Coverage-floor records for the four changed or new sources are deferred to Task 51, as the report says.

### Strengths
- The refusal test design is strong. In `shouldImportNormally_whenAnOlderHeaderHasNoUsableSignature` (`BillingOnRaServiceUnitTest.java:638`), each of the eight stored headers differs from the file in exactly one field. Dropping any single match condition therefore makes that header match and the test fail.
- `stubCurrentByPaymentDate` also returns this import's own persisted headers, so the own-filename filter is exercised for real.
- The transaction IT is a real proof, not a mock:
  - It goes through the real `TransactionInterceptor`, the real transaction manager and real DAOs, with the test itself `NOT_SUPPORTED`.
  - Its control test (`:154`) shows the same queries see committed rows, so the empty result in `:138` is not vacuous.
  - The reported mutation (dropping `rollbackFor`) makes it fail.
- Keep behaviour is pinned by an explicit test (`shouldNotCompareTheFile_whenItWasAlreadyImportedUnderItsOwnName`): a file already imported under its own name writes nothing and is never compared.
- The exception message carries no file name (asserted). The banner is XSS-tested with `<img src=x>.001`. No PHI anywhere.

### Issues
#### Critical (Must Fix)
None.

#### Important (Should Fix)
None.

#### Minor (Nice to Have)
1. **H2 `raheader.content` widening in the IT** (`BillingOnRaImportTransactionIntegrationTest.java:96,106-125`). This is the implementer's concern, judged as test hygiene.
   - **Is it safe? Yes.**
     - The ALTER only widens (`VARCHAR(255)` to `VARCHAR(65535)`) and runs on its own pooled connection outside any transaction (DDL auto-commits in H2).
     - A wider column can only admit values a narrower one rejected, so no existing statement can start failing.
     - No test reads the `raheader` column metadata. Checked with `grep COLUMN_SIZE|CHARACTER_MAXIMUM_LENGTH|getColumns(` over `src/test/java`: the only hits are this IT, two MariaDB-only CDS tests and an unrelated unit test.
     - The MariaDB branch (`:120`) would only alter the per-context random database `MariaDbDaoTestContextInitializer` creates. The IT is not `*Dao*`, so the MariaDB DAO job never runs it.
   - **Can test order change results today? No.**
     - The only other classes that write `raheader` (`RaHeaderDaoIntegrationTest`, `RaDetailDaoIntegrationTest`) never set `content` beyond generator data, and they pass in isolation. Checked with `grep setContent|content` in both.
     - The IT re-checks and widens in every `@BeforeEach`. It is therefore independent of whether a later Spring context (another `@TestPropertySource`) re-ran `hbm2ddl.auto=create` on the shared `jdbc:h2:mem:testdb` and narrowed the column again.
     - Rows it commits are deleted before and after each test, by file name and claim number.
   - **Latent risk.** A future H2 test that writes more than 255 characters of `raheader.content` would pass only when it runs after this class in the same fork and context. With `forkCount=4` that is non-deterministic, so the test would be flaky.
   - **Silent skip.** The helper silently skips when the metadata lookup misses (`size = Integer.MAX_VALUE`, `:109`). The import would then fail loudly anyway, so this is cosmetic.
   - **Cleaner fix (recommended).** Put the width in the entity mapping: `@Column(length = 65535)` on `RaHeader.content` (`commn/model/RaHeader.java:68`). The precedent is `BillingNotes.note` (`billing/CA/BC/model/BillingNotes.java:65`). Then delete the ALTER helper.
     - It is DDL-only. No `hibernate.hbm2ddl.auto` is set anywhere in `src/main` (the only hit is `CdsProcessPersistence`, which sets `none`), and Hibernate does not check length on bind. Runtime behaviour on MariaDB is therefore unchanged, and there is no Flyway migration, so the "No schema change" rule holds.
     - H2 then generates `VARCHAR(65535)` for every class, independent of order.
     - The generated-schema MariaDB DAO job also stops silently truncating `content` at 255 (it runs with `jdbcCompliantTruncation=false`). Confirm the generated MariaDB DDL is a `text` type.
     - Prefer `length` over `columnDefinition = "text"`. On H2 that becomes a CLOB, and `RaHeaderDaoImpl.findByHeaderDetailsAndProviderMagic` (`:83-94`) selects the whole entity under `GROUP BY r.id`, which is riskier with a LOB column.
     - Cost: `RaHeader.java` is outside the brief's file list and would need a Task 51 floor record (its blob changes). Controller's call. Otherwise keep the helper and assert that the column was found instead of skipping.
2. **Records vs claims never distinguished by a fixture** (`BillingOnRaServiceUnitTest.java:889-912`; IT `h4`/`h5`). Every fixture pairs one H4 with one H5, so `count == tCount` throughout. A swapped `recordSignature(..., tCount, count)` would pass every test. The code is correct today (checked `:280,296,497-498`). Add one refusal case whose group holds one H4 with two H5 lines (records 1, claims 2) against a stored header "1"/"2", and a non-match where they are reversed.
3. **Informational: an own-name zero-claim re-import can be refused.** An own-name re-import of a zero-claim RA reuses its empty header (`recFlag=1`), so it is compared against other files. If a pre-fix duplicate of the same zero-claim RA exists under another name, the re-import shows "not imported … from the file <other>". Nothing is written either way and the RA is in CARLOS, so the outcome is harmless; the wording is only slightly off. No change needed. Mention it in the B4 issue notes if the reviewer wants it recorded.
4. **Report concern 3 (NULL `filename` counts as another file).** Agreed it is unreachable: `raheader.filename` is `NOT NULL` in the Flyway baseline (`CREATE TABLE raheader`, `filename varchar(30) NOT NULL`). No action.

### Assessment
**Task quality:** Approved

**Reasoning:** The implementation matches the brief line for line, covers every new branch with tests that fail for the right reason, and adds a real-transaction proof that a refused renamed copy commits nothing. The H2 widening is safe and order-independent today. Moving the width into `RaHeader.content`'s mapping (`length = 65535`, DDL-only) would remove the latent cross-class coupling, so it is a recommended cleanup rather than a blocker.
