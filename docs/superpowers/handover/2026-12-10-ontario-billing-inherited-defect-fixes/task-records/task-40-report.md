# Task 40 report: Ontario bonus indicator template SQL (#7154 D8)

**Status:** DONE_WITH_CONCERNS (one concern below; it is outside D8's scope)
**Base:** 8553337247
**Commit:** b0eb6a9001 `fix(billing): correct the Ontario bonus indicator queries (#7154 D8)`. Trailer block from global-constraints, no `-s`, not pushed.

## What was implemented (as the brief specifies)

- **`childhood_immunization_bonus.xml`, drill-down BILL subquery.** The inner `boc2` block is unchanged. The outer join is now `ON (boc2.id = boi.ch1_id)`, followed by `WHERE boi.service_code IN ${serviceCode} AND boi.service_date &lt;= ${upperLimit.date}` and `GROUP BY boc2.demographic_no`, then `) BILL`. The drill-down `<version>` is now `12-10-2026`. The indicator section did not change, so its version did not change either.
- **`breast_cancer_bonus.xml` and `cervical_cancer_bonus.xml`:**
  - The select now reads `IF(dxr.dxresearch_code IS NULL, 0, 1) AS dxexclusion`.
  - Both drill-down status columns (the display column and the query select) now read `OR dxr.dxresearch_code IS NOT NULL`.
  - Both `<version>` tags are now `12-10-2026`.
  - The `fin.dxexclusion > 0` tests are untouched.
- **`colorectal_cancer_bonus.xml`:**
  - The same `dxexclusion` change, keeping the trailing comma, and the same two status-column changes.
  - In both sections, `dxexclusions` is replaced by `dxexclusionCrohn` (`'555%'`), `dxexclusionColitis` (`'556%'`) and `dxexclusionHistory` (`'V1005'`). Both joins now use `( … LIKE ${dxexclusionCrohn} OR … LIKE ${dxexclusionColitis} OR … LIKE ${dxexclusionHistory} )`.
  - In both Sept 30 colonoscopy branches, the nested `INTERVAL DATE_ADD(…)` is now `DATE_ADD( ${upperLimit.date}, INTERVAL ${graceperiod} MONTH )`.
  - Both `<version>` tags are now `12-10-2026`.
- **`docs/release-notes-2026.08.md`:** the brief's bullet is added verbatim at the end of "Reports, charts and local customizations".
- **Kept unchanged:** the clinical codes (V4571, V4577, 555/556/V1005, and every service, tracking and exclusion code), the drill-down status order, and the counting of deleted dxresearch rows and deleted bills. No `database/**` or `.github/**` edits and no Flyway migration.

## Verification of the brief's ONLY_FULL_GROUP_BY claim

The new BILL derived table is:
`SELECT boc2.demographic_no, MAX(boi.service_code), MAX(boi.service_date) FROM billing_on_item boi JOIN (SELECT MAX(boi.ch1_id) AS id, boc.demographic_no … GROUP BY boc.demographic_no) boc2 ON (boc2.id = boi.ch1_id) WHERE <same filters> GROUP BY boc2.demographic_no`

- **Grouping is valid.** The only non-aggregated column is the group key. `service_code` and `service_date` are both wrapped in `MAX`. The inner block selects its own group key plus `MAX(ch1_id)`.
- **The outer drill-down is valid.** It has no GROUP BY, and every other derived table (DTaP, PNEU, ROT, MC, MM, VZ, TRACK) selects only its group key and aggregates.
- **The code comes from the latest bill.** The inner block defines "latest bill" as `MAX(boi.ch1_id)` over headers that have a qualifying item on or before the cutoff. The outer join keeps only items whose `ch1_id` is that header, and they belong to one patient. So each group holds only items of that patient's latest qualifying bill, and `MAX(service_code)` is one of that bill's codes: the lexicographically highest when the bill has several qualifying codes. The outer WHERE repeats the inner filters, so a non-immunization line on the same bill (for example A007A) is never picked.
- **No deviation was needed.** The brief's SQL is correct as written.

### MariaDB evidence (reachable after a local install)

- **Setup.** No server was reachable at first: there was no `mysqld`, the Docker daemon was down, and 127.0.0.1:3306 refused connections. I installed `mariadb-server` from the Ubuntu apt mirror (10.11.14-MariaDB). I ran it privately: datadir in the scratchpad, port 3307, bound to 127.0.0.1. I stopped it afterwards.
- **Schema.** Seven tables, created from the baseline DDL in the repository, which I only read: `demographic`, `preventions`, `dxresearch`, `measurements` and `measurementMap` from `V1__baseline_schema.sql`, and `billing_on_cheader1` and `billing_on_item` from `on/V1.0.1__on_schema.sql`.
- **Data.** FAKE rows only: `FAKE-*` names and the `999998` provider. There were 9 patients, including a V4571 patient, a V4577 patient, a colonoscopy patient with dx `5551`, an FOBT patient with `V1005`, and two children with bills.
- **How the queries ran.** A temporary probe test, deleted and never committed, built each template's queries the way production does: `IndicatorQueryHandler` with indicator params and ranges, and `DrilldownQueryHandler` with display columns, `getDrilldownParameters(null)` and ranges. Each ran through `buildBoundQuery` as a JDBC `PreparedStatement` with its bound parameters (MariaDB connector). Two session modes were used: `ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES,ERROR_FOR_DIVISION_BY_ZERO,NO_AUTO_CREATE_USER,NO_ENGINE_SUBSTITUTION`, and the same without `ONLY_FULL_GROUP_BY`.

| Query | Before (HEAD 8553337247) | After (b0eb6a9001) |
|---|---|---|
| Childhood drill-down, ONLY_FULL_GROUP_BY | `ERROR 1140: Mixing of GROUP columns … with no GROUP columns is illegal if there is no GROUP BY clause` | runs; 4001 → `G538A` (latest bill), 4002 → `G840A` |
| Childhood drill-down, no OFGB | 4001 → `0` (wrong); 4002 → `G840A` only because item id 2 happens to equal header id 2 | same as with OFGB |
| Breast indicator (Eligible / Ineligible), no OFGB | `2 / 1` with 2 truncation warnings; the V4571 patient is counted eligible | `1 / 2`, 0 warnings; the V4571 patient leaves the eligible count |
| Cervical indicator, no OFGB | `2 / 3` (2 warnings) | `1 / 4` (0 warnings); the V4577 patient is excluded |
| Colorectal indicator, no OFGB | `3 / 2` (3 warnings); neither `5551` nor `V1005` excluded | `1 / 4`; both excluded (the 1 remaining warning is the pre-existing `Column 'name' in GROUP BY is ambiguous` in the measurementMap subquery) |
| Colorectal drill-down Sept 30, colonoscopy rows | `0.0` | `15.5` (same as the FOBT row) |
| Childhood indicator | runs under OFGB (`0 / 2`) | unchanged |

- **Drill-down status for the excluded patients stays `Eligible`.** The status `CASE` tests `Eligible` before `Ineligible`, and that order is a Keep line, so the patients still read `Eligible` there. The exclusion shows in the indicator counts.
- **The maintainer's dashboard check is still open.** It imports the four templates in the real dev database and reads the counts in the UI. That is still owed to Task 52.

## Tests

- **New unit test:** `src/test/java/io/github/carlos_emr/carlos/dashboard/handler/ShippedBonusIndicatorTemplateSqlUnitTest.java`. It is tagged `unit` and `dashboard`, extends `CarlosUnitTestBase`, registers `DashboardManager` and `DemographicExtDao` mocks, and loads templates with `disallow-doctype-decl` and `setProviderNo("999998")`.
  - The four brief tests: `shouldJoinLatestBillOnHeaderId_forChildhoodImmunizationBonus`, `shouldNotCompareDxCodeNumerically_forScreeningBonusTemplates` (×3), `shouldNotNestDateAddInInterval_forShippedTemplates` and `shouldBindColorectalExclusionsAsLikePatterns_whenBuildingBoundQuery`.
  - Additional: `shouldBindColorectalExclusionsAsLikePatterns_whenBuildingDrilldownQuery` checks that the drill-down section binds LIKE as well and leaves no `${`.
  - Additional: `shouldUseGracePeriodDate_forColorectalColonoscopySept30` checks that the COLO, FOBT and FOBTM branches each use the grace-period date exactly twice.
  - Additional Keep pins: `shouldKeepShippedClinicalCodes_forBonusTemplates` (×8: dx exclusion codes and Q141A, Q140A and Q142A in both sections) and `shouldKeepServiceAndTrackingCodes_forChildhoodImmunizationBonus`.
- **New H2 integration test:** `src/test/java/io/github/carlos_emr/carlos/dashboard/handler/ShippedBonusIndicatorBillSubqueryIntegrationTest.java`. It is tagged `integration` and `dashboard`, and uses an isolated `jdbc:h2:mem:…;MODE=MySQL` database that is destroyed on close. It does not skip on H2, and its name is not `*Dao*IntegrationTest`, so it stays out of the MariaDB DAO job.
  - It extracts the BILL derived table from the real `DrilldownQueryHandler.buildBoundQuery` output of the shipped template, binds that slice of the parameters, and runs it.
  - The only substitution is the cutoff range, which becomes `DATE '2026-03-31'`, because H2 has no `STR_TO_DATE`.
  - `shouldReportLatestBillServiceCode_perPatient`: the latest bill's code wins over an older, higher code; a bill after the cutoff is ignored; a patient with only a non-immunization code gets no row.
  - `shouldCountDeletedBill_whenItIsTheLatest`: the Keep line on deleted bills.
- **H2 limitation.** H2 is not a faithful ONLY_FULL_GROUP_BY check: a probe showed it accepts some non-grouped selects. The test pins which bill is reported, and the grouping is proven by the MariaDB run above. The class Javadoc says so.

### RED (template changes stashed, tests at their final form)
Command: `mvn -B -ntp -q test -Dtest='ShippedBonusIndicatorTemplateSqlUnitTest,ShippedBonusIndicatorBillSubqueryIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
```
[ERROR] Tests run: 2, Failures: 1 … in Childhood immunization bonus drill-down latest-bill service code against isolated H2
[ERROR] Tests run: 17, Failures: 11 … in Shipped Ontario bonus indicator template SQL
  shouldReportLatestBillServiceCode_perPatient: Actual was {102="G840A"}  Expected [101="G538A", 102="G840A"]
  shouldJoinLatestBillOnHeaderId_forChildhoodImmunizationBonus: … to contain "ON(boc2.id=boi.ch1_id)"
  shouldNotCompareDxCodeNumerically_forScreeningBonusTemplates [1..3]: … not to contain "IFNULL(dxr.dxresearch_code,-1)>0"
  shouldNotNestDateAddInInterval_forShippedTemplates: Expecting empty but was: ["colorectal_cancer_bonus.xml"]
  shouldBindColorectalExclusionsAsLikePatterns_whenBuildingBoundQuery: … to contain "dxr.dxresearch_code LIKE ? OR dxr.dxresearch_code LIKE ? OR dxr.dxresearch_code LIKE ?"
  shouldBindColorectalExclusionsAsLikePatterns_whenBuildingDrilldownQuery: same
  shouldUseGracePeriodDate_forColorectalColonoscopySept30: expected: 2 but was: 0
  shouldKeepShippedClinicalCodes_forBonusTemplates [3..5] (new colorectal ids): expected "'555%'" but was: null
[ERROR] Tests run: 19, Failures: 12, Errors: 0, Skipped: 0
```
- **All four brief tests fail as the brief predicts.**
- **These pass on HEAD, as intended:** the Keep pins for codes that already exist (V4571, V4577 and Q14xA), the childhood codes pin, and `shouldCountDeletedBill_whenItIsTheLatest`.
- **Why the H2 run shows `{102="G840A"}`.** The old join matched item id 2 with header id 2 by coincidence, and the aggregate with no GROUP BY collapsed to a single row. Patient 101's latest bill was lost.
- **An earlier RED run failed for a test-side reason, now fixed.** It failed 16/17 because `@CsvSource` stripped the SQL single quotes from the expected values. I fixed the test with `quoteCharacter = '"'`; that was a test fault, not a template fault.

### GREEN
Same command after the template changes: `Tests run: 17, Failures: 0 … ShippedBonusIndicatorTemplateSqlUnitTest` and `Tests run: 2, Failures: 0 … ShippedBonusIndicatorBillSubqueryIntegrationTest`.

### Brief Step 4 command plus the H2 test (final run, after an import-only tidy-up), exit 0
`mvn -B -ntp -q test -Dtest='ShippedBonusIndicatorTemplateSqlUnitTest,ShippedBonusIndicatorBillSubqueryIntegrationTest,ShippedIndicatorTemplateSubstitutionUnitTest,DashboardQuerySecurityUnitTest,PreventionReadSafetyServiceUnitTest,RenameSideEffectsRegressionTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
```
Tests run: 17, Failures: 0, Errors: 0, Skipped: 0 -- ShippedBonusIndicatorTemplateSqlUnitTest
Tests run: 2,  Failures: 0, Errors: 0, Skipped: 0 -- ShippedBonusIndicatorBillSubqueryIntegrationTest
Tests run: 22, Failures: 0, Errors: 0, Skipped: 0 -- ShippedIndicatorTemplateSubstitutionUnitTest (includes shouldBuildIdenticalSql_forShippedTemplate)
Tests run: 50, Failures: 0, Errors: 0, Skipped: 0 -- DashboardQuerySecurityUnitTest (includes shouldValidateAllShippedTemplates_withoutFalseRejections)
Tests run: 43, Failures: 0, Errors: 0, Skipped: 0 -- PreventionReadSafetyServiceUnitTest
Tests run: 11, Failures: 0, Errors: 0, Skipped: 0 -- RenameSideEffectsRegressionTest
```
- **All Keep tests exist under the names the brief gives.**
- **The run logs `ERROR … IndicatorTemplateHandler - Date parsing error (Unparseable date: "2026")`.** It comes from `DashboardQuerySecurityUnitTest`'s own synthetic template, which predates this task. It does not appear in runs of the new tests alone.
- **The BDD lint passes:** `bash scripts/lint/check-bdd-test-naming.sh` reports "BDD test naming check passed".

## Files changed
- `src/main/resources/indicatorXMLTemplates/childhood_immunization_bonus.xml`
- `src/main/resources/indicatorXMLTemplates/breast_cancer_bonus.xml`
- `src/main/resources/indicatorXMLTemplates/cervical_cancer_bonus.xml`
- `src/main/resources/indicatorXMLTemplates/colorectal_cancer_bonus.xml`
- `docs/release-notes-2026.08.md`
- `src/test/java/io/github/carlos_emr/carlos/dashboard/handler/ShippedBonusIndicatorTemplateSqlUnitTest.java` (new)
- `src/test/java/io/github/carlos_emr/carlos/dashboard/handler/ShippedBonusIndicatorBillSubqueryIntegrationTest.java` (new; the extra H2 test)

## Self-review
- **Brief coverage.** Every file and line item in the brief is done. The parameter ids, names and values are verbatim, and the release-note text is verbatim.
- **No Task 51 coverage records needed.** No `src/main/java` file changed.
- **No new browser-visible UI.** The visible effects are dashboard numbers, which the maintainer's manual MariaDB check (Task 52) covers. No Playwright check was added.
- **Security and PHI.** All values bind as JDBC parameters: the LIKE patterns are bound, not concatenated. The tests use only synthetic data. No PHI appears in logs or messages.
- **No catch blocks were added.** The unit test's `read` helper rethrows `UncheckedIOException` with the template file name.
- **No temporary files committed.** The probe test was removed before commit, and the scratch MariaDB server was stopped.

## Concerns
1. **The breast, cervical and colorectal queries still fail under ONLY_FULL_GROUP_BY.** This predates this task and is outside D8. On MariaDB with `ONLY_FULL_GROUP_BY`, their indicator and drill-down queries fail both before and after this change: `ERROR 1055 'TRACK.service_code' isn't in GROUP BY` and `'d.last_name' isn't in GROUP BY`. They use `GROUP BY d.demographic_no` with non-aggregated joined columns, and MariaDB does not infer functional dependence. Fixing that means rewriting their GROUP BY or aggregating each column, which goes beyond the brief. They work under the server's default sql_mode, which has no `ONLY_FULL_GROUP_BY`. The brief's ONLY_FULL_GROUP_BY claim covers only the childhood drill-down, and that claim holds.
2. **The dashboard check in the dev database is still owed to Task 52** (import the templates; check that a V4571 patient and a 555x patient leave the eligible counts). The MariaDB run above already shows that behaviour on FAKE data, using the production bound queries.

## Fix round 1 (review Important 1: count arithmetic)

**Commit:** 0f776bba8e `fix(billing): count each patient once in the Ontario screening bonus indicators (#7154 D8)`. It sits on top of Task 41's 49fe377983. Same trailer block, no `-s`, not pushed. I staged only my four files, by path.

### What changed
- The indicator query in `breast_cancer_bonus.xml`, `cervical_cancer_bonus.xml` and `colorectal_cancer_bonus.xml` now counts each patient once:
  - `"% Eligible"` = `SUM( IF( ( <screened> ) AND NOT ( <excluded> ), 1, 0) )`
  - `"% Ineligible"` = `SUM( IF( ( <screened> ) AND NOT ( <excluded> ), 0, 1) )`
  - The `IF ( COUNT(fin.patient) > 0, …, 0 )` wrapper and the column aliases are unchanged.
- **I wrote Ineligible as the complement of Eligible, not as a separate `NOT screened OR excluded` expression.** The two are logically the same (De Morgan). The complement form makes Eligible + Ineligible = COUNT structural: even a NULL condition puts the patient in exactly one column. A three-line SQL comment above the columns says so; `filterQueryString` strips `--` lines.
- **`<screened>` is each template's own existing test, verbatim:**
  - breast: `fin.mam > 0`
  - cervical: `fin.pap > 0`
  - colorectal: `fin.colo > 0 OR fin.fobt > 0 OR fin.fobtm > 0`
  
  The old unscreened tests (`fin.mam = 0` and so on) were exactly their complements.
- **`<excluded>` is each template's existing exclusion expression, verbatim.** For breast that is `fin.dxexclusion > 0 OR fin.bexclusion LIKE ${exclusionCode}`. Cervical and colorectal already had `fin.refused = 2 OR` in front of it, so I kept that term; dropping it would change their shipped exclusion rule. The controller's wording named only the dx and billing terms, so flag this if `refused = 2` should go.
- **No version bump was needed.** Both `<version>` tags in each file are already `12-10-2026`.
- **Test-only change from review Minor 1.** The status assertion now requires `ORdxr.dxresearch_codeISNOTNULL` exactly twice per file.
- **Not addressed** (not requested by the ruling): review Minors 2 to 5.

### Tests
- **New in `ShippedBonusIndicatorTemplateSqlUnitTest`:** `shouldCountEachPatientOnce_forScreeningBonusIndicators`, ×3 via `@CsvSource`. Total 20 tests.
  - It compacts each template's indicator query.
  - It rejects the old `))-SUM(IF(` and `))+SUM(IF(` arithmetic.
  - It requires the exact Eligible and Ineligible expressions for that template's screened and excluded tests.
- **No H2 test.** H2 has no MySQL `IF()` function ("Syntax error … SELECT [*]IF (" in a probe), so the `fin` aggregate cannot run on H2. The behaviour is shown on MariaDB below.
- **Isolated worktree.** Task 41's uncommitted `BillingOnReviewDiagPersister.java` (three unused imports at the time) broke checkstyle in the shared tree. So I ran RED, GREEN and Keep in a temporary detached worktree of b0eb6a9001 plus only my four files. The worktree is now removed; I checked with `cmp` that its files were identical to the ones committed.

**RED** (templates at b0eb6a9001, new test): `mvn -B -ntp -q test -Dtest='ShippedBonusIndicatorTemplateSqlUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
```
[ERROR] Tests run: 20, Failures: 3 … in Shipped Ontario bonus indicator template SQL
[ERROR]   ShippedBonusIndicatorTemplateSqlUnitTest.shouldCountEachPatientOnce_forScreeningBonusIndicators:117  (×3)
Expecting actual:
  "SELECTIF(COUNT(fin.patient)>0,(SUM(IF(fin.mam>0,1,0))-SUM(IF(fin.dxexclusion>0ORfin.bexclusionLIKE${exclusionCode},1,0))),0)AS"%Eligible",…
not to contain: "))-SUM(IF("
```
The strengthened status-count assertion passed on b0eb6a9001, as expected, because both status blocks were already fixed there.

**GREEN plus the Step 4 Keep command (with the H2 test)**, exit 0:
```
Tests run: 20, Failures: 0, Errors: 0, Skipped: 0 -- ShippedBonusIndicatorTemplateSqlUnitTest
Tests run: 2,  Failures: 0, Errors: 0, Skipped: 0 -- ShippedBonusIndicatorBillSubqueryIntegrationTest
Tests run: 22, Failures: 0, Errors: 0, Skipped: 0 -- ShippedIndicatorTemplateSubstitutionUnitTest
Tests run: 50, Failures: 0, Errors: 0, Skipped: 0 -- DashboardQuerySecurityUnitTest
Tests run: 43, Failures: 0, Errors: 0, Skipped: 0 -- PreventionReadSafetyServiceUnitTest
Tests run: 11, Failures: 0, Errors: 0, Skipped: 0 -- RenameSideEffectsRegressionTest
```
The BDD lint passes.

### MariaDB before/after (FAKE data only)
- **Setup.** I restarted the scratch MariaDB 10.11 on the same private datadir and port 3307. I added four FAKE patients who are excluded but never screened:
  - breast: `FAKE-Breast NoTestA` and `NoTestB`, both V4571, no MAM;
  - cervical: `FAKE-Cervix NoTest`, V4577, no PAP;
  - colorectal: `FAKE-Colon NoTest`, dx 5562, no test.
  
  These join the earlier excluded-and-screened patients (V4571+MAM, V4577+PAP, 5551+colonoscopy, V1005+FOBT) and one screened, not excluded patient per template.
- **Probe.** A temporary probe test ran in the worktree; it was never in the main tree or any commit. It built each indicator query with `IndicatorQueryHandler.buildBoundQuery` and ran it as a JDBC `PreparedStatement` with the bound parameters. It counted patients by running the same bound `fin` subquery under `COUNT(fin.patient)`.

| Template | Patients | Before (b0eb6a9001) Eligible / Ineligible | After (0f776bba8e) Eligible / Ineligible |
|---|---|---|---|
| Breast | 5 | **-1** / 6 | 1 / 4 |
| Cervical | 8 | 0 / 8 | 1 / 7 |
| Colorectal | 8 | 0 / 8 | 1 / 7 |

- **Before:** Eligible went negative for breast, and the one screened, not excluded patient lost the credit in all three templates.
- **After:** Eligible + Ineligible = patients in every template, no value is negative, and the only eligible patient is the screened, not excluded one.

### Cleanup
- The MariaDB server is stopped (`pgrep mariadbd` finds nothing).
- The temporary worktree is removed and pruned.
- No `tmpprobe` directory exists in `/home/user/carlos`.
- The other scratch worktrees listed by `git worktree list` (`c-base`, `c-build`, `c-r08`) are not mine and were left alone.
