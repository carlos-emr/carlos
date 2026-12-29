# Ontario Billing Inherited-Defect Fixes (#7154) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship one PR into `release/2026.08` that does two things, without changing any deliberate behaviour listed in #7163:
- fixes the 48 Ontario (OHIP) billing defects that CARLOS inherited from OSCAR 19 and that #7154 lists as not deliberate;
- carries the 11 CARLOS-only fixes from the closed PR #7166 (#7141 items A4, A5, A11, A12, A13, A17, B3, C7, C9, C11 and D5).

**Architecture:** Each item is fixed where its defect lives, behind a failing unit, DAO-integration, JSP-render or node test written first. Nothing is refused or left out silently: correction refusals go to a 409 page, claim-file and batch leave-outs are named on the result page, and imports list what they skipped. No schema change. Every changed Java source gets a new coverage floor record from one focused JaCoCo run at the end (Task 51). Five browser checks prove each fix on the installed packages: the steps fail on an unfixed build and pass on the fixed one (Tasks 43-49).

**Tech Stack:** Java 25, Debian packages on Ubuntu 26.04 in Docker, Playwright with the repo's harness, Struts 7.5.1, Spring 7.0.11, Hibernate 7.2.7, JSP/JSTL with the `carlos` encoder taglib, JasperReports, JUnit 5, AssertJ, Mockito, H2 integration tests, `node:test`, the Python coverage tooling under `scripts/coverage/`.

**Spec:**
- carlos-emr/carlos#7154: the items, their defect parts and Keep lines.
- #7163: the Keep checklist.
- PR #7166 (closed): its commits are the base of this branch.

Every item was re-checked against `release/2026.08` at `998bbf0d52`, then against this branch's base `cc560ed1e3` (`998bbf0d52` plus #7166). Those findings are folded into the tasks below. Companion issues: #7141 (CARLOS-only defects), #7159 (E1), #7160 (B1 "All Providers"), #7161 (B2), #7162 (C8 checkbox reply).

## Global Constraints

- **Branch and PR.**
  - Work on `claude/peaceful-sagan-bcxqf9`. It is already pushed at `cc560ed1e3`: `release/2026.08` (`998bbf0d52`) fast-forwarded to the 13 commits of PR #7166 (branch `claude/keen-gauss-mddttb`).
  - #7166 is closed and its work ships in this PR. Do not rewrite, squash or revert its commits.
  - Open exactly one PR, into `release/2026.08`, the oldest affected supported line.
  - Keep the branch's `-SNAPSHOT` version and its SCM tag `HEAD`.
  - Maintainers forward-merge it into `main`, `release/2026.12` and `develop` (`docs/release-process.md`, "Supported-release fix cycle", and #7157).
- **Carried from #7166.**
  - #7141 items A4 (shortcut SLI label), A5 (batch number released when a new claim file fails validation), A11 (INR update error shown), A12 (missing patient is a row failure), A13 (row already removed), A17 (thread-safe claim-file date formatters), B3 (RA groups that repeat a payment date), C7 (Payments Received link), C9 (status report visit-location filter and data-load wording), C11 (unconfirmed payments note) and D5 (GST percent not saved is explained).
  - Their tests are Keep tests for every task below that touches the same code.
  - #7166 never ran its full unit suite; Task 52 Step 4 runs it on the whole branch.
  - #7166 promised a browser check, `scripts/billing-on-issue-7141-playwright-checks.js`, that was never written; Task 44 writes it.
  - #7166 added no coverage floor records; Task 51 records its sources too.
  - #7165 (B6, multipart temp files) stays its own PR.
- **In scope:** 48 items.
  - Fixed in full: A1, A3, A4, A9, A11, A14, A15, A16, A18, A19, A20, B7, C1, C3, C4, C5, C6, C10, D1, D4, D6, D7, D8, E2, E3, F3, F4, F6, F7.
  - Defect part only, Keep line preserved: A2, A5, A6, A7, A8, A10, A21, B1, B3, B4, C2, C8, D2, D3, D5, F1, F2, F5, F8.
- **Out of scope; do not touch:**
  - E1 (#7159), B2 (#7161), B1's "All Providers" path (#7160), C8's checkbox reply and `handleStateChange` (#7162), and B5 (#7027).
  - F9, and the "not defects" parts of A2, A21, B1 and B3.
  - The CARLOS-only parts tracked in #7141, except the 11 carried from #7166.
- **No schema change.** No Flyway migration. No edit under `database/**` or `.github/**`; agents are write-denied there.
- **Keep lines.** Before changing an item, read its entry in #7163. Each task names the existing tests that pin its Keep behaviour, and they must still pass unchanged unless the task says otherwise.
- **Security rules (CLAUDE.md):**
  - Output: `<carlos:encode>`, `${carlos:forXxx()}` or `SafeEncode` only, never `<c:out>`, `fn:escapeXml`, `Encode.*` or `<e:...>`.
  - SQL and HQL: parameterized only.
  - `SecurityInfoManager.hasPrivilege` checks stay exactly as they are.
  - Logs: `LogSafe` only. No PHI (HIN, name, DOB, diagnosis text) in a log, exception message or refusal text.
  - File paths: `PathValidationUtils`.
  - Mutator 2Actions refuse GET/HEAD and are registered in `MutatorActionGetRejectionContractUnitTest`.
  - Direct-response actions `return NONE`.
- **Visible refusals.**
  - Every refused or left-out bill, claim, row or file is named on the page the user is looking at, by row number, claim number or file name.
  - Never name a patient by HIN or name.
  - No new `catch` may swallow an exception without a message.
- **i18n.** A new key goes into all five bundles, `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`. Each bundle gets a real translation, with non-ASCII written as `\uXXXX` escapes like the neighbouring keys. A page that already shows hard-coded English beside the new text keeps hard-coded English; the task says so.
- **Tests.**
  - JUnit 5, AssertJ, Mockito.
  - BDD names `should<Action>_<context>()` with exactly one underscore; `scripts/lint/check-bdd-test-naming.sh` enforces this.
  - Unit tests are tagged `@Tag("unit")`, plus `@Tag("billing")` for billing. They extend `CarlosUnitTestBase` when SpringUtils or properties are touched.
  - DAO integration tests extend `CarlosTestBase`, are tagged `integration`, `dao` and `billing`, and flush with `hibernateTemplate.flush()` for HibernateDaoSupport DAOs or `entityManager.flush()` for JPA DAOs.
  - Log assertions use `LogCapture`.
  - JS tests are `node:test` files under `scripts/*.test.js`.
- **Naming and headers.**
  - Follow the layer-name policy (`docs/architecture/layer-names.md`): no new `*Manager`, `*Helper`, `*Utils` or `*Prep`, and a static utility is a domain noun.
  - New files carry the CARLOS header (`docs/copyright-header-carlos.md`), no `@author`, and `@since 2026-12-10`.
- **Release-branch CI** (what a PR into `release/2026.08` must pass, beyond the rules above):
  - **No new test may skip on H2,** and no new MariaDB-only or `@Tag("flyway-schema")` test is added. Routing either kind needs `.github/workflows/maven-project.yml` and `docs/testing/release-2026.08-verification.json` edits, and `.github/**` is off limits.
  - **New DAO integration tests must also pass on MariaDB.** CI runs every `*Dao*IntegrationTest` on a generated-schema MariaDB with zero skips allowed. Task 52 Step 5 runs them there.
  - **JSP language attribute.** A changed or new JSP must not contain `<html … lang="en">`. A new page uses `<html lang="${pageContext.request.locale.language}">`, as `WEB-INF/jsp/common/formSubmissionRefused.jsp` does.
  - **Node inventory.** `docs/testing/release-2026.08-node-cases.json` pins the SHA-256 and case list of every `scripts/*.test.js`. It also lists generated cases: `scripts/base-url-credentials.test.js` adds cases for each script that defines `validateBaseUrl(`, so new Playwright checks change it too. Task 50 regenerates it once, after the last script change.
  - **ON billing 2Actions are outside `MutatorActionGetRejectionContractUnitTest`'s automatic package scan** (`IN_SCOPE_PACKAGE_PREFIXES`). A task that changes an action's GET/POST behaviour registers that class explicitly (`IN_SCOPE_EXPLICIT_CLASSES` plus the right list), and adds the route to `HttpMethodGuardFilter.MUTATION_INTENT_PARAMS_BY_ROUTE` when a parameter other than the route or `method` picks the write.
  - **SpotBugs** findings on new code are fixed. A false positive gets a per-site `@SuppressFBWarnings` with a justification and an adjacent `//` comment (the exclude file is under `.github`).
  - **Coverage freshness fails both ways.** Every source changed since `currentMain` (`e53e6cb555`) needs a floor whose `sourceBlob` is the branch's blob, so a changed file with an older record must be re-recorded (`sourceBlob:` problem), and a new one must get a record (`missingSourceFloor:`). A record for a source unchanged since `currentMain` fails as `sourceOutsideComparison:`, so Task 51 records only the files the branch changes.
- **Line numbers** are for `cc560ed1e3`, the branch base. If the branch has moved, find the code by method name; Task 0 lists what moved.
- **`$SCRATCH`** is a private working folder outside the repository, such as the session scratchpad. Packages, run documents and the PR body go there; nothing in it is committed.
- **Java test command:**
  `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 PATH=/usr/lib/jvm/java-25-openjdk-amd64/bin:$PATH` once per shell, then
  `mvn -B -ntp -q test -Dtest='<Class1>,<Class2>' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`.
- **Coverage.**
  - The tests in each task must execute every changed executable line of the changed `src/main/java` files, and every new branch outcome.
  - Many touched sources already have 100% line and instruction floors on changed lines, so an uncovered line blocks Task 51.
  - Floors are never lowered, and no waiver is added.
- **Commits.**
  - One commit per task: Conventional Commits, `git commit -s` (DCO), with `#7154 <item ids>` in the subject.
  - End each message with the session's attribution trailers.
  - Never put a model name or ID in a commit, the PR or this file.

## Review Focus

These are inputs that no item's own tests exercise but that real clinic data will hit. Each has a test in the task named.

1. **Rows imported from OSCAR 19 with NULL or blank columns.**
   - Cases: a claim header with no province or health-card type, an RA header with no total or content, a favourite with no provider number.
   - Expected: the row is left out or handled with a message, never a `NullPointerException`.
   - Tests: Task 3 (RMB claim with NULL province), Task 18 (RA header with NULL total/content) and Task 42 (favourite with NULL provider).
2. **Money written at different scales or with separators.**
   - Cases: `"100"` against `"100.00"`, `"5.0"`, `"1,234.50"`.
   - Expected: compare as `BigDecimal` with `compareTo`, and display in the page's existing two-decimal format.
   - Tests: Task 24 (balance 45.00 from mixed scales) and Task 18 (stored total `"1,234.50"` matches 1234.50).
3. **The same form posted twice** (double click, reload, back-and-resubmit).
   - Expected: the second post changes nothing and says so.
   - Tests: Task 12 (second correction post → 409 STALE, nothing written), Task 13 (INR batch token), Task 22 (fee schedule double post is idempotent).
4. **Markup in names echoed by the new messages** (file names, service codes).
   - Expected: shown as text.
   - Tests: Task 10 (refusal page argument), Task 18 (RA banner file name) and Task 19 (inbox name banner).
5. **Values exactly at a new limit.**
   - Expected: the limit itself is accepted and one past it is refused.
   - Tests:
     - Task 6: units `"99"` and `"01"` accepted; `"100"` and `"0"` refused.
     - Task 28: 100 invoices print; 101 are refused.
     - Task 38: GST `"0"` and `"100"` accepted; `"101"`, `"-1"` and `"5.5"` refused.

## Decisions

Each task applies the default below. A default the user changes before execution is edited into its task before that task starts; the PR lists the final choice.

| ID | Question | Default applied | Task |
|---|---|---|---|
| A2-1 | Add a Ctrl-Z/Ctrl-D end-of-file marker to claim files | No: regeneration copies generation's bytes | 1 |
| A20-1 | A claim with `header_id` 0 or null during regeneration | Not treated as filed in another batch | 2 |
| A5-1 | An unsendable WCB or RMB claim in a claim file | Left out with a named message, keeps its status; the rest of the file is written; every fatal check stays | 3 |
| A5-2 | Which "other province" test WCB uses | The RMB conversion's test (non-blank and not exactly "ON") | 3 |
| A3-1 | Rounding of GST on batch-bill lines | Per line, HALF_UP to cents, so the lines sum to the total | 4 |
| A4-1 | Unit count on a percentage line of the shortcut | Stored as "1"; page 2 warns that the unit count was ignored | 5 |
| A7-1 | Where the 1-99 whole-unit rule applies | Bill entry validator, the save backstop (HCP/RMB/WCB) and shortcut page 2; "1.00" is refused on Ministry bill types; third-party types keep fractional units | 6 |
| A9-1 | Premium subtotal that does not parse | `percentSubtotal` returns null and the page uses 0.00 | 7 |
| A1-1 | A correction settles a bill whose payments exceed the corrected total | Refuse with the 409 page (`PAID_EXCEEDS_TOTAL`); nothing is saved | 10 |
| A6-1 | A blank amount on a terminated or unknown code | Refused with the 409 "fee unavailable" page, not priced from the last fee | 11 |
| A6-2 | Header total when a bill is set to status D | Kept; every active line becomes D | 11 |
| A18-1 | Scope of the correction version check | `updateInvoice` page only; skipped when no version is posted; no separate double-click token (a second click is answered as stale) | 12 |
| A8-1 | INR batch post with no submission token; a row already billed that day | Absent token = STALE (409); one already-billed row refuses the whole batch | 13 |
| A8-2 | Report context shown after an INR refusal | Restore the submitted provider, service date and clinic location. Use "all" when an older form omits the provider filter. Issue a fresh token and leave rows unticked. | 13 |
| A10-1 | A batch row that cannot be billed | Named and unticked; the whole batch still rolls back | 15 |
| F7-1 | How develop's #3080 and #3933 reach 2026.08 | Hand-ported hunks, not `git cherry-pick`; `BillingBCSetup2Action` out of scope | 16 |
| B1-1 | RA lines with no linked claim (billing_no <= 0) in the OB and colposcopy totals | Left out | 17 |
| B3-1 | An HR4 accounting number that is not all ASCII digits ("12-3", "-0000123") | Imported unlinked (billing_no -1); blank stays 0 | 17 |
| B4-1 | A renamed copy of an RA already imported | The whole file is refused with an English banner naming the stored file; nothing is written; the copy stays stored | 18 |
| B4-2 | What makes two RA files "the same" | Same payment date, payee, total (compared as numbers), record count and claim count. A different RA with all five equal would also be refused, visibly; RA headers store no group number to tell them apart | 18 |
| B7-1 | A billing report stored under a numbered name (`name-2`) | No extra notice | 19 |
| E2-1 | Which OBEC response codes leave the chart unchanged | 90-99 and 9A-9M, each with its own reason; any other non-numeric code keeps today's handling (#7159) | 20 |
| E3-1 | The unused copy of `NextDay` in `PMmodule/utility/DateUtils.java` | Left unchanged | 21 |
| D3-1 | Where termination-only rows are listed | Under "changed fees", "new codes" and "force" | 22 |
| D3-2 | Re-uploading a future-dated file | Fixed here: proposes nothing | 22 |
| D3-3 | A same-date row whose termination the file moves later | Proposed as a termination change | 22 |
| D3-4 | Several stored rows with one effective date | The apply updates the highest id (the row billing reads) | 22 |
| D3-5 | A fee line whose date cannot be read | Fails the preview with a line error, instead of failing the apply | 22 |
| D2-1 | Which file columns hold the B and C fees of §4.11 exception codes | B ← positions 32-42, C ← 65-75 (empirical, matched to the Schedule of Facility Costs and SOB P fees); Step 0 tries the Ministry layout PDF once and stops if it disagrees | 23 |
| D2-2 | Own-fee B/C rows when the flat-fee boxes are unticked | Proposed anyway | 23 |
| D2-3 | The A row of an exception code with zero GP and specialist fees | Unchanged rule (falls back to positions 32-42, e.g. X001A 37.40) | 23 |
| C1-1 | Which balance the invoice PDF's `balance_owing` uses | `BillingPaymentLedger.balance`, the same rule as the payments window, history and correction page | 24 |
| C1-2 | The correction page's "Payment" figure | Net of refunds, less credits (`netPaid() - credits()`) | 24 |
| C1-3 | Deleting a payment that would leave net paid below zero (a later refund exists) | Refused: "Delete the refunds recorded after this payment first." | 24 |
| C1-4 | `BillingOnHistoryBalanceCalculator.balance`, which has no caller after Task 24 | Left in place with its tests | 24 |
| F1-1 | Which bill statuses the payments window may settle | O, P or blank; B and X (bad debt) are refused; only S can be posted | 25 |
| F1-2 | Language of the payment refusals | English literals, like the existing save refusals | 25 |
| F2-1 | A refund row left on a bill that moved back to the Ministry, or on a deleted bill | Not deletable from the payments window until the bill is third-party and not deleted again | 25 |
| F3-1 | When the payment deletion is audited | After the deletion commits (`LogAction.addLogSynchronous`); a refused or not-found deletion writes no log row | 26 |
| F3-2 | What the deletion audit records | Action `delete`, content `billing`, the bill id, the patient number and `paymentId=<n>`; no amounts | 26 |
| C2-1 | Invoice PDF "Bill To" when the bill stores one | The stored Bill-To replaces the patient block, as on screen | 27 |
| C2-2 | Invoice PDF with nothing stored and `useDemoClinicInfoOnInvoice` off | The patient block still prints, as today (the screen shows none) | 27 |
| F6-1 | List-print limit | The constant 100 (`BillingInvoice2Action.MAX_INVOICES_PER_LIST_PRINT`), not a setting; one invoice that fails to render fails the whole list | 28 |
| C3-1 | `findByMagic` (paid bills by payment date) | Fixed with the same EXISTS rewrite as `findByMagic2` | 29 |
| C5-1 | Payments Received "Outstanding" | Bill-wide: the item-fee total less the whole ledger (`ledger.balance(totalBilled)`), not limited to the window | 30 |
| C5-2 | A stored `payMethod` of "0" or of a deleted type | Shown as "(Payment type no longer available)" | 30 |
| C5-3 | Cash and debit totals on Payments Received | Unchanged: gross of refunds | 30 |
| C4-1 | Which bills the GST report counts | Third-party pay programs only, deleted bills excluded, end date inclusive | 32 |
| C6-1 | Providers with no OHIP number in the EA report | Skipped; with none left the report is empty instead of unfiltered | 33 |
| C10-1 | Two visit types that map to one report column | Still overwrite each other, as today (not summed) | 34 |
| D1-1 | Accepted GST flag values on private-code edit | "1"/"true" and "0"/"false", exact case; anything else keeps the stored flag | 35 |
| D4-1 | Allowed bill types on Manage Billing Form add | The page's option values only | 36 |
| D4-2 | Control characters in form descriptions | Refused with the length-limit message, extended to name control characters | 36 |
| D5-1 | GST percent range | Whole numbers 0-100; refused with #7166's existing message, which does not name the range; no `pattern` attribute | 38 |
| D8-1 | Colorectal exclusion codes | Fixed with three `LIKE` parameters; no Flyway migration; the release note tells clinics to re-import | 40 |
| D8-2 | Drill-down status order | Unchanged ("No Test" before "Ineligible") | 40 |
| F4-1 | Which diagnosis codes the review may add to the registry | Offered by the clinic's properties and present in `icd9`; a refusal logs at ERROR without the code | 41 |
| F5-1 | Who is recorded on a deleted favourite | The deleting provider, in `provider_no` | 42 |

## Out of scope

Found while planning and not fixed here. The PR lists them, and each needs its own issue:
- Bill entry renders service-code rows 0-11, but the validator, the review (`FIELD_SERVICE_NUM=10`) and the form echo read only rows 0-9, so codes in rows 11 and 12 (including single-click codes that land there) are dropped without a message.
- `getPatientCurBillingDemo` throws a `NullPointerException` for a chart with no sex or a missing demographic record.
- Two-letter province codes that are not Ministry codes ("US", "QC") still go out as RMB claims and are rejected one claim at a time.
- The non-bonus `colorectal_cancer.xml` indicator has the same `NOT IN` wildcard exclusion that Task 40 fixes in the bonus template.
- The generic `billing/web/DbManageBillingformAdd2Action` (route `billing/DbManageBillingformAdd`) accepts the unchecked fields that Task 36 refuses on the Ontario page.
- A renamed RA copy that Task 18 refuses stays stored in `DOCUMENT_DIR`, and in the MOH inbox when the upload servlet put it there.
- `BillingOnCorrectionRenderComposer.formatCurrency` prints "--$5.00" for a negative amount.
- The legacy `BillingCorrectionSubmit` route has no correction-version check; Task 12 covers `updateInvoice`.
- For §4.11 exception codes with zero GP and specialist fees, the A row still takes the assistant fee (X001A 37.40); see D2-3.
- `BillingOnHistoryBalanceCalculator.balance` has no caller after Task 24 (C1-4).

Still open elsewhere: E1 (#7159), B1 "All Providers" (#7160), B2 (#7161), C8's checkbox reply and `handleStateChange` (#7162) and B5 (#7027) are not in this plan; #7163 tracks the deliberate CARLOS behaviours it keeps.

---

---

### Task 0: Branch, baseline and this plan

**Files:**
- Modify: `docs/superpowers/plans/2026-12-10-ontario-billing-inherited-defect-fixes.md` (this file; committed before review, at the plan stage)

- [ ] **Step 1: Check out the branch.**
  Run `git fetch origin release/2026.08 claude/peaceful-sagan-bcxqf9 claude/keen-gauss-mddttb && git checkout -B claude/peaceful-sagan-bcxqf9 origin/claude/peaceful-sagan-bcxqf9`.
  Expected: HEAD is `cc560ed1e3` or a descendant, and the tree is clean.
- [ ] **Step 2: Bring in anything that landed since.**
  - If `git rev-list --count HEAD..origin/claude/keen-gauss-mddttb` is not 0, #7166's old branch received more commits after it was closed. Run `git merge --signoff origin/claude/keen-gauss-mddttb`.
  - If `git rev-list --count HEAD..origin/release/2026.08` is not 0, run `git merge --signoff origin/release/2026.08`.

  Resolve any conflict in favour of both changes and rerun the affected tests.
  Then run `git diff --stat cc560ed1e3 HEAD` with these paths:
  - `src/main/java/io/github/carlos_emr/carlos/billings`
  - `src/main/java/io/github/carlos_emr/carlos/commn/dao`
  - `src/main/java/io/github/carlos_emr/DocumentUploadServlet.java`
  - `src/main/java/io/github/carlos_emr/carlos/util/DateUtils.java`
  - `src/main/webapp/WEB-INF/jsp/billing`
  - `src/main/resources/oscarResources_en.properties`
  - `scripts/coverage/floors`

  For each file listed, re-locate the line ranges of the tasks that name it by method name. If an incoming change already fixes or reshapes an item, stop and report before starting that item's task.
- [ ] **Step 3: Run the baseline.**
  Run:
  ```
  mvn -B -ntp -T 2 test -Dtest='io.github.carlos_emr.carlos.billings.ca.on.**.*Test,io.github.carlos_emr.carlos.billing.**.*Test,AdministrationPopupLinkContextPathUnitTest,BillingONCHeader1DaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=2
  ```
  Then run `node --test scripts/ontario-billing-form-regressions.test.js`.
  Expected at `cc560ed1e3`: 2758 tests, 0 failures, 0 errors, 11 skipped, BUILD SUCCESS (measured 2026-12-10); the node file passes. At `998bbf0d52` the billing set alone was 2665 tests, 0 failures, 0 errors, 11 skipped. Record the counts; Task 52 compares against them.
- [ ] **Step 4: Commit any plan changes and push.**
  The plan was committed and pushed at the plan stage. If review changed it, run `git add docs/superpowers/plans/2026-12-10-ontario-billing-inherited-defect-fixes.md && git commit -s -m "docs(billing): update the #7154 plan after review"`, then `git push origin claude/peaceful-sagan-bcxqf9`. Otherwise there is nothing to commit.

## Part A: claim file and bill entry

### Task 1: Group claim file regeneration bytes (A2)
**Items:** A2. Regenerating a group disk writes `"\n"` after every member, so the file ends with a blank line and differs from the generated file. **Keep:** members are joined with a bare CR (#7163), and regeneration adopts generation's join, not the reverse. The writer still ends the file with one platform newline (`BillingOutputFilesUnitTest:38-39`).
**Decision defaults:** A2-1: no Ctrl-Z/Ctrl-D end-of-file marker is added.
**Files:**
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnDiskService.java` (`regenerateGroupDisk` :474-510, the append at :497)
- Test (existing) `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnDiskServiceGroupDiskUnitTest.java`
**Interfaces:**
- Consumes: `OhipClaimFileService.getValue()`, `writeFile(String)`, `writeNewFile(String, BillingOutputFiles.NewFiles)`.
- Produces: no signature change.
- [ ] **Step 1: Write the failing tests** in `BillingOnDiskServiceGroupDiskUnitTest`:
  - `shouldWriteSameBytesAsGeneration_whenRegeneratingTwoMemberGroupDisk`:
    - Generation, set up as :186: `givenGroupMembers(provider("101"), provider("102"))`. `claimFileFactory.getObject()` returns `memberWriter("bodyA", BigDecimal.TEN, 1)`, `memberWriter("bodyB", BigDecimal.TEN, 1)`, then a mock `ohipFile`. Call `service.generateNewDisk(allProvidersRequest())`.
    - Regeneration, set up as :344: re-stub `diskCreationService.getProvider("20")` to return the same two providers, and the factory to return new writers `regenA` ("bodyA") and `regenB` ("bodyB"). The request carries `diskId` "20". Call `service.regenerateDisk(request)`.
    - Expect `verify(ohipFile).writeNewFile(eq("bodyAbodyB"), any(BillingOutputFiles.NewFiles.class))` and `verify(regenB).writeFile("bodyAbodyB")`. The last member writer writes the group file.
  - Update `shouldOmitEmptyProvider_whenRegeneratingGroupDisk` (:354): `verify(zero).writeFile("zero-body\n")` becomes `verify(zero).writeFile("zero-body")`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingOnDiskServiceGroupDiskUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected: FAIL in both tests (regeneration writes `"bodyA\nbodyB\n"` and `"zero-body\n"`).
- [ ] **Step 3: Implement.**
  - At :497, `value.append(objFile.getValue()).append('\n');` becomes `value.append(objFile.getValue());`. This is the join `writeGroupMembers` uses at :450.
  - Add a one-line comment: each member body already ends with CR, and generation and regeneration must write the same bytes (#7154 A2).
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingOnDiskServiceGroupDiskUnitTest,BillingOnDiskServiceUnitTest,BillingOutputFilesUnitTest,OhipClaimFileServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected: PASS, including these Keep tests:
  - `shouldIncludeZeroTotalProvider_whenProviderHasClaimItems` (:186, `writeNewFile(eq("zero-bodypaid-body"), …)`)
  - `BillingOutputFilesUnitTest.shouldKeepBothCompleteOutputsWithoutPrivateLinks_whenTheTransactionCommits` (:38-39)
  - `OhipClaimFileServiceUnitTest.shouldKeepOriginalDownloadAvailable_whenPreparingRegeneration` (:213) and `shouldPreserveExistingPermissions_whenReplacingDownload` (:227)
  - #7166's `shouldRetireNewGroupDisk_whenMemberClaimFileCannotBeBuilt` (:738), `shouldRetireNewGroupDisk_whenSecondMemberFailsValidation` (:751), and `BillingOnDiskServiceUnitTest` :302, :313 and :324
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): regenerate group claim files with the bytes generation wrote (#7154 A2)"`
  Files: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnDiskService.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnDiskServiceGroupDiskUnitTest.java`.

### Task 2: Regeneration leaves out claims filed in a later batch (A20)
**Items:** A20. Regenerating an older claim file re-sends a claim that was corrected and filed again in a later file. It also moves that claim's `header_id` back to the old batch. **Keep:** regeneration still selects by the claim numbers in the old file. A missing file still regenerates empty (`readInBillingNo`). Bonus claims regenerate as they were filed.
**Decision defaults:** A20-1: a claim with `header_id` 0 (or null) is not treated as filed in another batch.
**Files:**
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileService.java` (`createBillingFileStr` loop :804-825; `reportClaimLeftOutWithoutItems` :721; `updateHeader1BilledBatchId` :1153-1159)
- Modify `docs/billing-ontario-module.md` (bullet "Regeneration claim selection (issue #4475)", :1148-1155)
- Test (existing) `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileServiceUnitTest.java`
**Interfaces:**
- Consumes:
  - `currentBatchHeader.getId()`. During regeneration this is the original batch id: `BillingDiskCreationService.prepareBatchHeader` copies it, and `getBatchHeaderObj` (:1250-1256) checks it.
  - `BillingONCHeader1.getHeaderId()` (Integer) and `propBillingNo`.
- Produces:
  - `private boolean filedInAnotherBatch(BillingONCHeader1 h)`
  - `private void reportClaimLeftOut(Integer claimId, String reason)`
  - Constants `LEFT_OUT_NO_ITEMS` and `LEFT_OUT_FILED_IN_LATER_BATCH = " was sent again in a later claim file and was left out of this regenerated file."`
  - The refusal `BillingFileWriteException("Cannot finalize OHIP output: claim was filed in another batch")`
- [ ] **Step 1: Write the failing tests** in `OhipClaimFileServiceUnitTest`:
  - `shouldLeaveOutClaimFiledInLaterBatch_whenRegeneratingEarlierFile`:
    - Claim `a` = `hcpHeader()` (12345678), status "B", headerId 42. Claim `b` = `hcpHeader()` with `setEntityId(b, 12345679)`, status "B", headerId 99; its item is `hcpItem()` with ch1Id 12345679.
    - Set up the data: `stubPatient123(... "ON" ...)`, `writeFiledRecords("HJ999998.003", "1234567890AB19800101", "12345678", "12345679")` and `stubRegeneratedClaims(List.of(a, b), List.of(itemA, itemB))`.
    - Stage a batch header with id "42" through `stageRegeneratedBatchHeader(header, () -> { })`, as :455 does. Call `prepare(service)`, `setOhipFilename("HJ999998.003")`, `readInBillingNo()` and `setEFlag("1")`.
    - Call `createBillingFileStr(loggedInInfo, "42", new String[]{"B"}, true, "P", false)`.
    - Expect: `claimRecord(getValue(), "12345678")` exists; `getValue()` has no "12345679"; `getErrorMsg()` contains "The billing no:12345679 was sent again in a later claim file"; `getErrorFatalMsg()` is empty.
    - Then stub `cheaderDao.find(12345678)` → `a` and `headerDao.find(42)` → a new `BillingONHeader`, and call `finalizeGeneratedDisk()`. Expect `verify(cheaderDao, never()).find(12345679)` and `b.getHeaderId()` still 99.
  - `shouldRegenerateLegacyClaim_whenHeaderIdIsZero`: the same, with `b` headerId 0. Both records are written and there is no "sent again" message.
  - `shouldRefuseFinalization_whenBilledClaimBelongsToAnotherBatch`: `cheaderDao.find(42)` returns status "B" with headerId 7. `updateHeader1BilledBatchId("42", "12")` throws `BillingFileWriteException` containing "filed in another batch", and `verify(cheaderDao, never()).merge(any())`.
  - `shouldMoveCorrectedClaimToNewBatch_whenClaimIsNotBilled`: status "O", headerId 7. After `updateHeader1BilledBatchId("42", "12")`, the claim has headerId 12, status "B" and one `merge`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='OhipClaimFileServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected:
  - FAIL in `shouldLeaveOutClaimFiledInLaterBatch…`: 12345679 is written.
  - FAIL in `shouldRefuseFinalization_whenBilledClaimBelongsToAnotherBatch`: there is no refusal.
  - The other two pass already (regression pins).
- [ ] **Step 3: Implement.**
  - `reportClaimLeftOut` sets `errorPartMsg = "The billing no:" + claimId + reason + "<br>"` and appends it to `errorMsg`. `reportClaimLeftOutWithoutItems` calls it with `LEFT_OUT_NO_ITEMS = " has no service item to send and was left out of this file. Correct it or mark it as 'Delete'."`, so its text is unchanged.
  - `filedInAnotherBatch(h)` is true only when all of these hold:
    - `propBillingNo != null`
    - `currentBatchHeader != null`, and its id is not blank
    - `h.getHeaderId()` is non-null and not 0
    - `!String.valueOf(h.getHeaderId()).equals(currentBatchHeader.getId())`
  - In the loop, after the no-items block (:807-815) and before `patientCount++` (:817): when `filedInAnotherBatch(h)` is true, call `reportClaimLeftOut(h.getId(), LEFT_OUT_FILED_IN_LATER_BATCH)`, print or clear `errorPartMsg` as :809-813 does, then `continue`.
  - `createSiteBillingFileStr` never sets `propBillingNo`, so leave it unchanged.
  - In `updateHeader1BilledBatchId`, after the not-found check (:1155): when `BillingONCHeader1.BILLED.equals(header.getStatus())` and headerId is non-null, non-zero and `!= Integer.parseInt(batchId)`, throw the refusal before any setter or `merge`.
  - Docs: replace :1148-1155 with the new rule:
    - Regeneration writes only claims still linked to this batch, or never linked (`header_id` 0).
    - A claim filed again later is reported and left out.
    - Finalizing refuses to move a billed claim between batches.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='OhipClaimFileServiceUnitTest,OhipClaimFileBonusRegenerationIntegrationTest,BillingOnDiskServiceUnitTest,BillingOnDiskServiceGroupDiskUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected: PASS, including these Keep tests:
  - `shouldRejectFinalization_whenClaimHeaderDisappears` (:429) and `shouldKeepRegenerationMetadataUnchanged_untilClaimFinalization` (:455)
  - the bonus and chart-refresh regeneration tests (:754, :797, :817, :837, :857, :881). They use bid "0", so the filter is off.
  - #7166's `shouldAbortAsClaimFileFailure_whenAdmissionDateIsUnparseable` (:704)
  - `OhipClaimFileBonusRegenerationIntegrationTest`. Its claims are status O/I with headerId 0, so they are allowed.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): leave claims filed in a later batch out of a regenerated claim file (#7154 A20)"`
  Files: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileService.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileServiceUnitTest.java`, `docs/billing-ontario-module.md`.

### Task 3: Claim file leaves out unsendable WCB and RMB claims (A5)
**Items:** A5. Two kinds of claim break the claim file:
- A WCB claim for a patient whose health card is not from Ontario goes out as RMB.
- An RMB claim whose chart health-card type is not two letters ("US-AK", blank or null) writes a Header 2 of the wrong length. That error is fatal, so the whole provider file is refused.

**Keep:** every fatal length check stays (#4280): `buildHeader1` :412, `buildHeader2` :430 and `rightJustify`. #7166's batch-number release on a fatal error stays; a left-out claim does not trigger it.
**Decision defaults:** A5-1: leave the claim out of the file with a message. The claim keeps its status, and the rest of the file is written.
**Files:**
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileService.java` (`buildHeader1` :388-394; `createBillingFileStr` loop :804-825; `createSiteBillingFileStr` loop :974-997; `updateDemoData` :1217-1244)
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnDiskService.java` (`requireValidClaimFile`, the warning suffix at :527-528)
- Modify `docs/billing-ontario-module.md` (§5.5 "Money and claim-file rules", :452)
- Test (existing) `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileServiceUnitTest.java` and `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnDiskServiceGroupDiskUnitTest.java`
**Interfaces:**
- Consumes:
  - `reportClaimLeftOut` (Task 2) and `isBilledWithoutPatient` (:1202)
  - `lookupService.getPatientCurBillingDemo`. Its index 5 is the raw chart `hc_type`, which may be null.
- Produces:
  - `private String refreshPatientAndCheckSendable(LoggedInInfo)`. It returns null, or one of the two reasons below.
  - `private static boolean isOtherProvince(String province)`: true when the value is non-null, not blank and not exactly "ON".
  - `LEFT_OUT_WCB_OUT_OF_PROVINCE = " is a WCB claim for a patient whose health card is not from Ontario; WCB claims need an Ontario health number. It was left out of this file. Bill WSIB directly or correct the claim."`
  - `LEFT_OUT_PROVINCE_NOT_TWO_LETTERS = " has a health card type that is not a two-letter province code, so it cannot be sent as a reciprocal (RMB) claim. It was left out of this file. Correct the patient's health card type or the claim's pay program."`
- [ ] **Step 1: Write the failing tests** in `OhipClaimFileServiceUnitTest`. Unless a test says otherwise, it uses `hcpHeader()`/`hcpItem()`, status "O", a staged `completeBatchHeader()` (id "42"), `prepare(service)` and `createBillingFileStr(loggedInInfo, "42", new String[]{"O"}, true, "P", false)`.
  - `shouldLeaveWcbClaimOutAndUnbilled_whenPatientHealthCardIsNotOntario`:
    - The header pay program is "WCB", and the chart fields end with "BC", "F".
    - Expect: `getValue()` has no "12345678"; `getErrorMsg()` contains "12345678 is a WCB claim"; `getErrorFatalMsg()` is empty.
    - Call `setEFlag("1")` after `prepare(service)` and before the run. Then stub `headerDao.find(42)` and call `finalizeGeneratedDisk()`. Expect `verify(cheaderDao, never()).find(12345678)` and status "O".
  - `shouldKeepWcbPayProgram_whenPatientHealthCardIsOntario`: WCB with chart "ON". `claimRecord(…, "12345678")` contains "12345678WCBP".
  - `shouldSendHcpClaimAsRmb_whenPatientHealthCardIsAnotherProvince`: HCP with chart "BC". The record contains "12345678RMBP". The HER line is 81 characters and ends with "BC" plus 47 spaces. The fatal message is empty.
  - `shouldLeaveRmbClaimOut_whenHealthCardTypeIsLongerThanTwoLetters`: HCP with chart "US-AK". The claim is left out, the message contains "not a two-letter province code", and the fatal message is empty. Today it reads "Header 2 length wrong".
  - Review Focus: `@ParameterizedTest @NullAndEmptySource` `shouldLeaveRmbClaimOutWithoutError_whenProvinceIsMissing(String hcType)`.
    - The claim is one migrated from OSCAR 19: `setPayProgram("RMB")` and `setProvince(null)`.
    - Build the chart fields with `Arrays.asList("DOE", "JANE", "19800101", "1234567890", "AB", hcType, "F")`, because `List.of` refuses null.
    - Expect `assertThatCode(...).doesNotThrowAnyException()`, no record, the two-letter message and an empty fatal message.
  - `shouldLeaveWcbClaimOutOfTheSiteFile_whenPatientHealthCardIsNotOntario`: as the first test, through `createSiteBillingFileStr(loggedInInfo, "42", new String[]{"O"})`. `getHtmlCode()` contains `"<td colspan='9'><font color='red'>The billing no:12345678 is a WCB claim"`.
  - In `BillingOnDiskServiceGroupDiskUnitTest`, `shouldDescribeLeftOutClaims_whenClaimFileHasClaimLevelErrors`: `writer.getErrorMsg()` returns `"The billing no:77 is a WCB claim … left out of this file.<br>"`. The warning contains "Claims named as left out were not sent and keep their status".
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='OhipClaimFileServiceUnitTest,BillingOnDiskServiceGroupDiskUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected:
  - FAIL in the WCB tests: the claim is written as "RMBP".
  - FAIL in the "US-AK" and missing-province tests: "Header 2 length wrong" is fatal, and null writes "null".
  - FAIL in the suffix test.
  - The HCP→RMB and WCB-Ontario tests pass already (pins).
- [ ] **Step 3: Implement.**
  - Move :393-394 out of `buildHeader1` into `refreshPatientAndCheckSendable`, which runs `currentClaimWithoutPatient = isBilledWithoutPatient(currentClaimHeader)` and then `updateDemoData(...)`. It then returns, in this order:
    - `LEFT_OUT_WCB_OUT_OF_PROVINCE` when `"WCB".equals(payProgram)` and `isOtherProvince(province)`;
    - `LEFT_OUT_PROVINCE_NOT_TWO_LETTERS` when `isRMB()` and (`province == null` or `!province.matches("[A-Za-z]{2}")`);
    - otherwise null.
  - `updateDemoData` (:1243) converts to RMB only when `"HCP".equals(payProgram)` and `isOtherProvince(province)`. Bonus claims still get "ON" (:1228), so they are never left out.
  - Both loops become, in order:
    - the no-items check;
    - Task 2's batch check (per-provider loop only);
    - `currentClaimHeader = buildClaimHeaderDto(...)`, then `refreshPatientAndCheckSendable`;
    - on a reason: `reportClaimLeftOut(id, reason)`, print or clear `errorPartMsg` (the per-provider loop as :809-813, the site loop with `printSiteErrorPartMsg()`), then `continue`;
    - only then `patientCount++`. In the site loop this moves `patientCount++` (:982) below the check.
  - In `BillingOnDiskService` (:527-528), the suffix becomes `" The file was written. Claims named as left out were not sent and keep their status; the ministry is likely to reject the others."`
  - Docs §5.5: add a bullet, in the same leave-out wording as the no-items bullet: "A WCB claim for an out-of-province card, or an RMB claim whose health-card type is not two letters, stays out of the claim file."
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='OhipClaimFileServiceUnitTest,OhipClaimFileBonusRegenerationIntegrationTest,BillingOnDiskServiceGroupDiskUnitTest,BillingOnDiskServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected: PASS, including these Keep tests:
  - `shouldStopProvider_whenClaimFileHasBatchBreakingError` (:693), `shouldWarnAndContinue_whenClaimFileHasClaimLevelErrors` (:708) and `shouldNotWriteGroupFile_whenMemberClaimFileCannotBeBuilt` (:722)
  - #7166's retire tests: :738, :751, and `BillingOnDiskServiceUnitTest` :302, :313, :324
  - `shouldReportOversizedValueAsFatal_insteadOfThrowing` (:1189), `shouldReportMissingBirthDateAsFatal_whenClaimIsBilledForAPatient` (:728) and `shouldAbortAsClaimFileFailure_whenAdmissionDateIsUnparseable` (:704)
  - the bonus regeneration tests (:754-:881)
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): leave WCB out-of-province and malformed RMB claims out of the claim file (#7154 A5)"`
  Files: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileService.java`, `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnDiskService.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileServiceUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnDiskServiceGroupDiskUnitTest.java`, `docs/billing-ontario-module.md`.

### Task 4: Batch billing header formats and line fees (A3)
**Items:** A3. Batch billing stores headers in the wrong formats:
- dob holds only the day of the month (`Demographic.getDateOfBirth()` is the day).
- sex holds "F"/"M".
- province holds the raw hc_type, so "US-AK" does not fit `char(2)`.
- A null hc_type throws an NPE.

Item fees also do not sum to the total: GST and percentage lines are stored at their base value.

**Keep:** the `createBill`/`createBills` return value (the total string) and every existing refusal. #7166's non-throwing `isBillableDemographic` stays, and no new throw path is added.
**Decision defaults:** none apply.
**Files:**
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnHeaderCreationService.java` (`createBills` :109-130; `createBillInternal` :146-158; `assembleHeader1` :171-184; `addItems` :213-232; `calcTotal` :246-288)
- Test (existing) `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnHeaderCreationServiceUnitTest.java`
**Interfaces:**
- Consumes:
  - `BillingDemographicSummary.fromDemographic(Demographic)` (`src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/`). dob is yyyy+mm+dd, zero-padded. hcType is "ON" when null or shorter than 2; otherwise it is the first two letters, upper-cased.
  - The sex rule `sex != null && sex.startsWith("F") ? "2" : "1"` (`src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnFormDemographicLoader.java:95`).
- Produces:
  - `private record BatchBillAmounts(List<BigDecimal> lineFees, BigDecimal total)`
  - `private BatchBillAmounts calcAmounts(List<String> codes, Date serviceDate)`, which replaces `calcTotal`
  - `addItems(BillingONCHeader1, List<String> codes, List<String> dxcodes, Date serviceDate, List<BigDecimal> lineFees)`
- [ ] **Step 1: Write the failing tests** in `BillingOnHeaderCreationServiceUnitTest`:
  - Update the `demographic(id, hcType)` fixture (:395-406). `setDateOfBirth("1985-06-15")` becomes `setYearOfBirth("1985")`, `setMonthOfBirth("06")` and `setDateOfBirth("15")`.
  - `shouldStoreBillEntryFormats_whenCreatingBatchBill`: month "6", day "5", hcType "on", sex "F". Expect dob "19850605", sex "2", province "ON" and payProgram "HCP".
  - `@ParameterizedTest @CsvSource(value = {"F,2", "M,1", "NULL,1"}, nullValues = "NULL")` `shouldStoreSexCode_forChartSex(String sex, String expected)`.
  - `shouldUseHcpAndOntario_whenHcTypeIsNull`: hcType null gives "HCP" and "ON". Today it throws an NPE.
  - `shouldStoreTwoLetterProvince_whenHcTypeIsLonger`: "US-AK" gives province "US" and "RMB".
  - `shouldStoreGstInclusiveFee_whenServiceCodeIsGstFlagged`: value "100.00" with GST "5" gives item fee "105.00" and total "105.00".
  - `shouldStorePercentageLineFee_soLineFeesSumToTotal`: with `stubPercentageBatch()` and `createPercentageBatch`, the fees are ["30.00", "15.00"] and the total is "45.00".
  - `shouldStoreClampedPercentageFee_whenLimitApplies`: with `limit(7, "1.00", "10.00")`, the fees are ["30.00", "10.00"] and the total is "40.00".
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingOnHeaderCreationServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected:
  - FAIL in the dob, sex, null-hcType and "US-AK" tests: they get dob "05", sex "F", an NPE and "US-AK".
  - FAIL in the fee tests: they get fees "100.00" and "0.00".
- [ ] **Step 3: Implement.**
  - `assembleHeader1` builds `BillingDemographicSummary s = fromDemographic(demo)`, then sets `setDob(s.dob())`, `setProvince(s.hcType())`, `setPayProgram("ON".equals(s.hcType()) ? "HCP" : "RMB")`, and the sex by the rule above.
  - `calcAmounts` keeps `calcTotal`'s rules and DAO calls, in the same order, and runs once per batch:
    - A non-percentage line is value + (gstFlag ? gst%/100 at scale 8 HALF_UP × value, rounded to 2 HALF_UP : 0).
    - The percentage base is the sum of those lines.
    - Each percentage line is base × percent at 2 HALF_UP, then clamped. The existing limit checks and throws are unchanged.
    - A code that `searchBillingCode` does not find gets a `BillingMoney.zeroAmount()` placeholder. `addItems`' `requireBillingService` still throws for it, as today.
  - `addItems` sets `item.setFee(lineFees.get(i).setScale(2, RoundingMode.HALF_UP).toPlainString())`. The total string stays `total.toString()`.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingOnHeaderCreationServiceUnitTest,BillingOnHeaderCreationServiceIntegrationTest,BatchBillingSubmissionTransactionIntegrationTest,BatchBillingSubmissionServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected: PASS, including these Keep tests:
  - `shouldUseRmbPayProgram_forNonOntarioHcType` (:165)
  - the GST tests (:180 "105.00", :194 "108.33")
  - the percentage-limit tests (:249-354)
  - `shouldPersistZeroFee_whenLegacyServiceValueIsWhitespaceOnly` (:133) and `shouldThrowValidationAndNotPersist_whenServiceCodeMissingForItemCreation` (:150)
  - #7166's `shouldReturnRowFailures_whenPatientRecordIsMissingUnderRealTransaction` (:73)
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): store batch bills with bill-entry formats and fees that sum to the total (#7154 A3)"`
  Files: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnHeaderCreationService.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnHeaderCreationServiceUnitTest.java`.

### Task 5: Billing shortcut multisite save and percentage rows (A4)
**Items:** A4. Two defects on the billing shortcut:
- With multisites on, a save fails with "malformed xml_provider", because page 1 posts a bare provider number.
- A percentage code with unit count u is stored with fee u × the premium, while page 2 shows and totals it once.

**Keep:** bill entry's strict `beforePipe` stays. The non-multisite hospital header stores `xml_provider` as posted ("999998|123456"). #7166's SLI label on the confirmation page stays.
**Decision defaults:** A4-1: a percentage line is stored with unit "1". Page 2 warns that it is billed once and that its unit count was ignored.
**Files:**
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionService.java` (`getClaimHeader1HospObj` :554-555; a new helper beside `beforePipe` :762)
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingShortcutPg2Service.java` (`assemble` :157-158; `calculate` :371-497, after the percentage rows at :431; `persistBills` :522; `persistLegacyBillingRecord` :581; `CalcResult` :728)
- Test (existing) `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionServiceUnitTest.java`: make `hospitalBillingRequest()` (:639) package-private `static`.
- Test (new) `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionServiceMultisiteUnitTest.java`: extends `CarlosUnitTestBase`, `@Isolated("Temporarily sets multisites property")`.
- Test (new) `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingShortcutPg2ServiceCalculationUnitTest.java`: extends `CarlosUnitTestBase`, `@Isolated("Temporarily sets isNewONbilling property")`.
**Interfaces:**
- Consumes: `IsPropertiesOn.isMultisitesEnable()`, `SafeEncode.forHtml` and `BillingShortcutPg2ViewModel.Builder.warningMsg`.
- Produces:
  - `private String providerNoFromSelection(String raw)`. It returns the text before a pipe at index > 0, or `raw` when there is no pipe. A pipe at index 0 throws `BillingValidationException` with `beforePipe`'s message.
  - `CalcResult.warningHtml` (String, default "")
- [ ] **Step 1: Write the failing tests.** New classes carry `@Tag("unit")`, `@Tag("billing")` and the CARLOS header.
  - `BillingClaimSubmissionServiceMultisiteUnitTest`. Copy setUp from :70-80. Save and restore `multisites` as `AdminPrivilegeBoundaryAndMultisiteUnitTest:107-135` does.
    - `shouldAcceptBareProviderNumber_whenMultisitesEnabled`: `hospitalBillingRequest()` with `xml_provider` "999998". `getBillingClaimHospObj(request, "2026-04-28", "25.25", lines)` gives header providerNo "999998".
    - `shouldTakeNumberBeforePipe_whenMultisitesEnabledAndPipePosted`: "999998|123456" gives "999998".
    - `shouldRefuseProviderStartingWithPipe_whenMultisitesEnabled`: "|123456" throws `BillingValidationException`.
  - `BillingShortcutPg2ServiceCalculationUnitTest`:
    - Build the service as `BillingShortcutPg2ValidationUnitTest.newSvc()` does, keeping the `BillingServiceDao` and `BillingClaimSubmissionService` mocks.
    - Base request: `serviceDate0`="A007A", `serviceUnit0`="1", `serviceDate1`="E409A", `serviceUnit1`="3", `billDate`="2026-04-02", `submit`="Next", `xml_billtype`="ODP | Bill OHIP".
    - Stub `findByServiceCodeAndLatestDate(eq("A007A"), any())` → value "30.00", percentage "". Stub "E409A" → value "", percentage "0.5".
    - `shouldStorePercentageLineOnce_whenPercentageCodeHasUnitCount`: add `addition`="Confirm" and `button`="Save", with `isNewONbilling`="true". Capture `getHospitalSubmission(any(), eq("2026-04-02"), total, lines)`. Expect total "45.00", the E409A line with unit "1" and price "15.00", and the A007A line with unit "1".
    - `shouldStorePercentageLineOnce_onLegacyBillingPath`:
      - Set `isNewONbilling`="false".
      - Add `clinic_no` "1", `demographic_no` "123", `appointment_no` "0", `start_time` "09:00", `xml_location` "0000|Clinic", `xml_visittype` "00| Clinic" and `dxCode` "401".
      - Register a `DemographicManager` mock that returns a named patient. Make `billingDao.persist` and `billingDetailDao.persist` set ids 77 and 1.
      - The captured E409A `BillingDetail` has billingUnit "1" and billingAmount "1500".
    - `shouldWarnThatUnitWasIgnored_whenPercentageCodeHasUnitCount` (no `addition`): `getCombinedMsgs()` contains "Warning: percentage code E409A is billed once; its unit count was ignored."
    - `shouldNotWarn_whenPercentageUnitIsOne`: with `serviceUnit1`="01", there is no "billed once".
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingClaimSubmissionServiceMultisiteUnitTest,BillingShortcutPg2ServiceCalculationUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected:
  - FAIL in the bare-number test ("malformed xml_provider").
  - FAIL in both store tests: unit "3", and billingAmount "4500".
  - FAIL in the warning test: no message.
- [ ] **Step 3: Implement.**
  - :554-555 calls `providerNoFromSelection(requiredParam(val, "xml_provider"))`. The non-multisite branch (:557) and `beforePipe` stay.
  - :522 and :581 pass `"1"` instead of `row.unit()` and `first.unit()`.
  - In `calculate`, after both percentage sources: for each row whose trimmed unit is not "1" or "01", append `"<br><font color='orange'>Warning: percentage code " + SafeEncode.forHtml(row.code()) + " is billed once; its unit count was ignored.</font><br>"` to `warningHtml`.
  - In `assemble`, after :158: `b.warningMsg(demo.warningMsg + calc.warningHtml)`.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingClaimSubmissionServiceMultisiteUnitTest,BillingShortcutPg2ServiceCalculationUnitTest,BillingClaimSubmissionServiceUnitTest,BillingShortcutPg2SliLabelUnitTest,BillingShortcutPg2ValidationUnitTest,BillingShortcutPg2ServicePostSaveActionUnitTest,BillingShortcutPg2RedirectUrlUnitTest,BillingShortcutPg2Save2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected: PASS, including these Keep tests:
  - `shouldBuildHospitalClaimHeaderAndItems_fromLines` (:553, "999998|123456", fee "20.00")
  - `shouldBuildHospitalItemTotals_withoutBinaryFloatingPointRounding` (:291)
  - #7166's `BillingShortcutPg2SliLabelUnitTest`

  Then re-run `scripts/billing-on-hospital-shortcut-playwright-checks.js`.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): save multisite shortcut bills and store percentage rows once (#7154 A4)"`
  Files: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionService.java`, `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingShortcutPg2Service.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionServiceUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionServiceMultisiteUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingShortcutPg2ServiceCalculationUnitTest.java`.

### Task 6: Unit count validation for Ministry claims (A7)
**Items:** A7. Bill entry, the final save and the shortcut accept units -1, 0, 1.5 and 9999 on OHIP, WCB and bonus claims. The claim file then warns, or writes a bad count.
**Keep:**
- `checkItem`'s 01-99 check stays a warning; `OhipClaimFileService` :651-657 is not touched.
- `serviceAt` keeps `isValidMultiplier`.
- Third-party bill types keep fractional units.
- The correction page and INR units are unchanged.

**Decision defaults:** A7-1: the scope is bill entry (the validator), the save backstop for HCP/RMB/WCB, and shortcut page 2.

A blank unit is allowed, and it means 1 at every step:
- review: `BillingReviewLoader.defaultParamValue` (:312-313)
- save: `BillingClaimSubmissionService.getDefaultUnit` (:725-727)
- shortcut: `BillingShortcutPg2Service` (:391)

**Files:**
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/support/BillingReviewServiceParam.java` (two statics beside `isValidMultiplier` :42)
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/support/BillingOnConstants.java` (add `BILLTYPE_MINISTRY_PREFIXES = "ODP|WCB|BON"` beside :65)
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/validator/BillingOnReviewValidator.java` (`validate` :119-130)
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionService.java` (`addABillingRecord` :161; new `validateMinistryServiceCounts` beside `validatePrivateCodes` :181)
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingShortcutPg2Service.java` (`calculate`; `assemble`, before `persistBills` :164; `CalcResult`)
- Test (existing): `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/validator/BillingOnReviewValidatorUnitTest.java` and `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionServiceUnitTest.java`
- Test (Task 5's new class): `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingShortcutPg2ServiceCalculationUnitTest.java`
**Interfaces:**
- Produces:
  - `public static boolean isMinistryServiceCount(String value)`: true for null or blank, otherwise `value.trim().matches("0?[1-9]|[1-9][0-9]")`.
  - `public static boolean isMinistryBillType(String billType)`: true when the trimmed value matches `"(" + BILLTYPE_MINISTRY_PREFIXES + ").*"`.
  - In `BillingClaimSubmissionService`, the package-visible `static final String MINISTRY_UNIT_SAVE_REJECTED = "Save rejected: service units for OHIP, WCB and bonus claims must be a whole number from 1 to 99. Return to edit the bill."`
  - `CalcResult.errorHtml`
- [ ] **Step 1: Write the failing tests.**
  - `BillingOnReviewValidatorUnitTest`: post `serviceCode0` "A007A", with the DAO returning `List.of("A007A")` as :368 does.
    - Review Focus: `@ParameterizedTest @ValueSource(strings = {"", " ", "1", "01", "99", " 5 "})` `shouldAcceptUnit_whenMinistryCountIsOneToNinetyNine`. Bill type "ODP | Bill OHIP" gives `codeValid` true.
    - Review Focus: `@ParameterizedTest @CsvSource` over ("ODP | Bill OHIP", "WCB | WSIB", "BON | Bonus Codes") × ("0", "100", "00", "-1", "1.5", "9999"), `shouldRejectUnit_whenMinistryCountIsOutsideOneToNinetyNine`. `codeValid` is false, and exactly one message contains "whole number from 1 to 99".
    - `shouldAcceptFractionalUnits_forThirdPartyBillTypes`: "PAT | Bill Patient" with unit "1.5" gives `codeValid` true.
  - `BillingClaimSubmissionServiceUnitTest`:
    - `@CsvSource({"HCP,0", "RMB,100", "WCB,1.5"})` `shouldRejectSave_whenMinistryClaimHasUnitOutsideOneToNinetyNine`. Build `new BillingClaimSubmission(new BillingClaimHeaderDto().withPayProgram(p), List.of(new BillingClaimItemDto().withServiceCode("A007A").withServiceNumber(u)))`. `addBillingRecord` throws `BillingValidationException` containing "whole number from 1 to 99", and `verifyNoInteractions(mockPersister)`.
    - `@ValueSource(strings = {"", "01", "99"})` `shouldSaveMinistryClaim_whenUnitIsBlankOrInRange`: HCP, with the persister returning 1234, is saved.
    - `shouldSaveFractionalUnit_whenPayProgramIsPrivate`: "PAT" with "1.5" is saved.
  - `BillingShortcutPg2ServiceCalculationUnitTest`:
    - `shouldShowUnitError_whenShortcutUnitIsZero`: `serviceUnit0` "0", preview. `getCombinedMsgs()` contains "Error: service units for OHIP, WCB and bonus claims must be a whole number from 1 to 99."
    - `shouldRefuseSave_whenShortcutUnitIsOutOfRangeOnConfirm`: "100" with `addition`="Confirm" throws `BillingValidationException`, and `verify(saveObj, never()).getHospitalSubmission(any(), any(), any(), any())`.
    - `shouldAcceptFractionalShortcutUnit_whenBillTypeIsThirdParty`: "PAT | Bill Patient" with "1.5" shows no error.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingOnReviewValidatorUnitTest,BillingClaimSubmissionServiceUnitTest,BillingShortcutPg2ServiceCalculationUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected: FAIL in every reject and refuse test, because no rule exists yet. The accept tests pass already (pins).
- [ ] **Step 3: Implement.**
  - Validator:
    - Read `xml_billtype` once, before the loop.
    - Check a row only when `isMinistryBillType` is true and the row passed `isValidMultiplier`.
    - On the first failure, set `codeValid = false` and add one ERROR: `"Service units for OHIP, WCB and bonus claims must be a whole number from 1 to 99. Please go back to correct them."`
  - Backstop:
    - `addABillingRecord` calls `validateMinistryServiceCounts(BillingClaimSubmission.fromLegacy(val))` right after :161, before any persister call.
    - It throws `MINISTRY_UNIT_SAVE_REJECTED` when the header payProgram is HCP, RMB or WCB and any item's `serviceNumber()` fails `isMinistryServiceCount`.
  - Page 2:
    - In `calculate`: when `isMinistryBillType(xml_billtype)` is true and any line in `lines` fails, set `errorHtml` once to `"<br><font color='red'>Error: service units for OHIP, WCB and bonus claims must be a whole number from 1 to 99.</font><br>"`. Percentage rows are stored with unit 1 (Task 5).
    - `assemble` sets `b.errorMsg(demo.errorMsg + calc.errorHtml)`.
    - After the Confirm check and before `persistBills`, throw `MINISTRY_UNIT_SAVE_REJECTED` when `errorHtml` is not empty. This also covers the legacy `billing` path.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingOnReviewValidatorUnitTest,BillingClaimSubmissionServiceUnitTest,BillingShortcutPg2ServiceCalculationUnitTest,BillingClaimSubmissionServiceMultisiteUnitTest,BillingShortcutPg2SliLabelUnitTest,BillingOnSave2ActionUnitTest,OhipClaimFileServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected: PASS, including these Keep tests:
  - `shouldRejectMalformedMultipliers_beforeReviewCanOfferSave` (:368). It posts no `xml_billtype`, so the rule is off.
  - `shouldSkipA003AGuard_whenBillTypeIsNotODP` (:314)
  - the private-code tests (:87-116)
  - `shouldReturnGeneratedBillingId_fromAddABillingRecord` (:226). Its payProgram is null, so it is not checked.
  - #7166's `BillingShortcutPg2SliLabelUnitTest`
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): require 1-99 whole-unit counts on OHIP, WCB and bonus claims (#7154 A7)"`
  Files: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/support/BillingReviewServiceParam.java`, `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/support/BillingOnConstants.java`, `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/validator/BillingOnReviewValidator.java`, `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionService.java`, `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingShortcutPg2Service.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/validator/BillingOnReviewValidatorUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionServiceUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingShortcutPg2ServiceCalculationUnitTest.java`.

### Task 7: Review page percentage subtotal and total (A9, A15)
**Items:**
- A9: a percentage premium subtotal on the review page rounds half-cents down ("1.0050" shows 1.00), because it is summed and rounded in binary floating point.
- A15: the review total leaves out the percentage lines when a service subtotal is edited.

**Keep:**
- The subtotal stays an editable field, and the server stores it as posted.
- The min/max clamp stays.
- Service rows render before percentage rows, so `input[id^="percCodeSubtotal_"]` `.first()` is still a service row.

**Decision defaults:** none apply. There is no server-side recompute.
**Files:**
- Modify `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONReview.jsp` (percentage subtotal input :536; `onCheckMaster` :557-600; the main script, beside `calculateTotal` :804)
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionService.java` (one Javadoc sentence on `getItemObj` :485)
- Test (existing) `scripts/ontario-billing-form-regressions.test.js`
**Interfaces:**
- Produces: `function percentSubtotal(values)`. It is top level, at 4-space indent, just before `calculateTotal`. It returns a "0.00"-style string, or `null` when a value does not parse.
- [ ] **Step 1: Write the failing tests** in `ontario-billing-form-regressions.test.js`:
  - `test('percentage premium subtotal rounds half-cents up like the server')`: `load(review, ['percentSubtotal'], {})`. Expected values:
    - ["1.0050"] → "1.01"; ["0.5025", "0.5025"] → "1.01"; ["0.5750"] → "0.58"; ["2.1350"] → "2.14"
    - ["1.0049"] → "1.00"; ["1.0051"] → "1.01"; ["12"] → "12.00"; ["-1.0050"] → "-1.01"; ["abc"] → null
  - `test('percentage subtotal inputs are found by the total')`:
    - Source: `review` matches `id="percCodeSubtotal_${prow.rowIndex}" name="percCodeSubtotal_${prow.rowIndex}"` with `onBlur="calculateTotal();"`.
    - Behaviour: `load(review, ['updateElement', 'calculateTotal'], …)`. `querySelectorAll` asserts the selector `"input[id^='percCodeSubtotal_']"` and returns `[{value: '30.00'}, {value: '15.01'}]`. Expect `total`, `gstBilledTotal` and `stotal` to become "45.01".
  - `test('premium checkboxes total through calculateTotal')`: the `onCheckMaster` source, from `function onCheckMaster` to `var ntotal`, contains `percentSubtotal(` and `calculateTotal();` and has no `Math.round`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `node --test scripts/ontario-billing-form-regressions.test.js`
  Expected: FAIL in all three: `percentSubtotal` is missing, the input has no id, and `Math.round` is still used.
- [ ] **Step 3: Implement.**
  - `percentSubtotal`, using integers only:
    ```js
    // each value: /^(-?)(\d+)(?:\.(\d{1,4}))?$/ -> sign * (int * 10000 + Number(frac.padEnd(4, '0')))
    // sum = exact integer ten-thousandths; abs = Math.abs(sum)
    // cents = Math.sign(sum) * Math.floor((abs + 50) / 100)   // HALF_UP, as Java RoundingMode.HALF_UP
    // return (cents / 100).toFixed(2); any unparseable value -> return null
    ```
  - In `onCheckMaster`, for each handler:
    - Collect the checked `percCode_N` values into an array, handling both the single-box and the many-box case.
    - Set `ssubtotal = percentSubtotal(values)`, or "0.00" when it returns null.
    - Keep the clamp (:580-584).
    - Replace the total loop (:586-599) with `calculateTotal();`.
  - Leave the load-time loop (:602-613) as it is. It runs before the main script defines `calculateTotal`, and every premium is "0.00" at that point.
  - :536 becomes `<input type="text" id="percCodeSubtotal_${prow.rowIndex}" name="percCodeSubtotal_${prow.rowIndex}" value="0.00" onBlur="calculateTotal();"/>`. `rowIndex` comes from the service rows' sequence, so the id is unique.
  - Javadoc on `getItemObj`: "The percentage line fee is the posted `percCodeSubtotal_i`. The review page rounds it half-up to cents (`percentSubtotal`), and it is stored as posted because the field is editable."
- [ ] **Step 4: Run the tests and the Keep tests.**
  - Run: `node --test scripts/ontario-billing-form-regressions.test.js`. Expected: PASS, including `'OHIP line edits preserve cents without private-payer total fields'` (:88) and `'private totals remain synchronized when their fields are present'` (:104).
  - Run: `mvn -B -ntp -q test -Dtest='JspOutputEncodingPolicyUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: PASS, with no baseline change.
  - Re-run `scripts/gap-billing-bill-form-validations-playwright-checks.js` (:152-166).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): round premium subtotals half-up and include them in the review total (#7154 A9 A15)"`
  Files: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONReview.jsp`, `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingClaimSubmissionService.java`, `scripts/ontario-billing-form-regressions.test.js`.

### Task 8: Bill entry checks, SLI echo, grid click and favourites icon (A14, A21)
**Items:**
- A14, bill entry:
  - The referral code is never checked.
  - The service date is not checked when an admission date is set.
  - The SLI code falls back to "Not applicable" after Back to Edit.
  - In single-click mode, a code picked from the grid is dropped, because the browser ignores the second `onClick` attribute.
- A21: the favourites header shows an inert "?" icon.

**Keep:**
- The rows 10+ double-click fix (#7019, `onDblClickServiceCode` :382) is not redone.
- The alert texts are unchanged.
- The Edit link still opens the favourites editor (#7163).
- The N/A SLI option stays first and stays the default.

**Decision defaults:** none apply. In single-click mode, the code is added only when the box is checked.
**Files:**
- Modify `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingON.jsp` (`checkAllDates` :228-252; favourites header :849-853; `xml_slicode` options :1166-1200; grid inputs :1279/:1281, :1332/:1334 and :1386/:1388)
- Modify `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnFormViewModelAssembler.java` (echo keys :545-548)
- Test (existing) `scripts/ontario-billing-form-regressions.test.js` and `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnFormViewModelAssemblerUnitTest.java`
**Interfaces:**
- Produces: the echo key `xml_slicode` in `requestParamEchoes`, and the JSP variable `__sliEcho`.
- [ ] **Step 1: Write the failing tests.**
  - Node set-up for the date tests: `formNoCif = form.replace(/<\/?c:if[^>]*>/g, '')`. Load `checkAllDates`, `checkServiceDate` and `isInteger` from it. Stub `document.forms[0]` with `xml_provider` {value: "999998"}, `xml_visittype.options` (three `{selected: false}`), `xml_vdate`, `service_date` and `referralCode`, and capture `alert`.
  - `test('referral code is checked when a service date is set')`, with service_date "2026-01-15":
    - referral "12" → false, with alert "Wrong referral code!"
    - "123456" → true; "" → true
  - `test('service date is checked even when an admission date is set')`: xml_vdate "2026-01-10" with service_date "2999-01-01" → false, and the alert contains "Wrong year".
  - `test('single-click grid inputs carry exactly one onclick attribute')`: there are 3 `<input` … `/>` blocks with `name="xml_${carlos:forHtmlAttribute(entry.serviceCode)}"`. In each, `/\bonclick\s*=/gi` matches once, and the block contains `if (this.checked) onClickServiceCode(this);`.
  - `test('every SLI option re-selects from the echoed value')`: for each of HDS, HED, HIP, HOP, HRP, IHF, OFF, OTN, PDF and RTF, `form` contains `__sliEcho eq '<code>' ? 'selected' : ''`.
  - `test('favourites header has no inert help icon and the pen labels the Edit link')`: `form` has no `fa-circle-question`, and `/<a[^>]*ViewBillingONFavourite[^>]*>\s*<i class="fa-solid fa-pen-to-square" aria-hidden="true"><\/i>/` matches.
  - In `BillingOnFormViewModelAssemblerUnitTest`, `shouldEchoSliCode_whenReturningFromReview`: set up as :225, with `xml_slicode` "HOP". `model.getRequestParamEchoes().get("xml_slicode")` is "HOP".
- [ ] **Step 2: Run them and confirm they fail.** Run: `node --test scripts/ontario-billing-form-regressions.test.js`, then `mvn -B -ntp -q test -Dtest='BillingOnFormViewModelAssemblerUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
  Expected:
  - FAIL in the five new node tests: the chain stops at service_date, there are two onclick attributes, nothing is echoed, and the "?" icon is still there.
  - FAIL in the Java test: the echo is null.
- [ ] **Step 3: Implement.**
  - Rewrite `checkAllDates` as sequential checks. Each returns `false` on failure, in this order, and the function ends with `return true`:
    1. provider "000000";
    2. the admission check, kept inside its `<c:if test="${not formModel.multisite.rmaEnabled}">`;
    3. `xml_vdate` is set and `!checkServiceDate(...)`;
    4. `service_date` is set and `!checkServiceDate(...)`;
    5. the referral is non-empty and (its length is not 6, or `!isInteger`): `alert("Wrong referral code!")`.
  - Add `"xml_slicode"` to the echo array (:545-548).
  - SLI options:
    - Before `<select name="xml_slicode">`, add `<c:set var="__sliEcho" value="${formModel.requestContext.requestParamEchoes['xml_slicode']}"/>`.
    - Give each of the 10 code options `${__sliEcho eq 'HDS' ? 'selected' : ''}`, using that option's own code.
    - These are constant literals only, so `JspOutputEncodingPolicyUnitTest` is satisfied.
  - On each grid input, replace both attributes with `onclick="refreshServicesChecked(this);<c:if test='${formModel.visit.singleClickEnabled}'> if (this.checked) onClickServiceCode(this);</c:if>"`.
  - Favourites header:
    - Delete `<i class="fa-solid fa-circle-question"></i>&nbsp;` (:849).
    - Move the pen inside the anchor: `<a …><i class="fa-solid fa-pen-to-square" aria-hidden="true"></i> <fmt:message key="oscar.billing.ca.on.billingON.edit"/></a>`. That key exists in all five bundles.
- [ ] **Step 4: Run the tests and the Keep tests.**
  - Run: `node --test scripts/ontario-billing-form-regressions.test.js` and `mvn -B -ntp -q test -Dtest='BillingOnFormViewModelAssemblerUnitTest,JspOutputEncodingPolicyUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`.
  - Expected: PASS, including the existing node tests at :29-76 (percent, visit and RMA admission dates).
  - In `scripts/gap-billing-bill-form-validations-playwright-checks.js`, add a step at Back to Edit (:137-143): pick SLI "HOP", go to review, press Back to Edit, and assert `select[name="xml_slicode"]` is "HOP". Re-run the script.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): check referral and service dates, keep SLI and single-click codes on bill entry (#7154 A14 A21)"`
  Files: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingON.jsp`, `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnFormViewModelAssembler.java`, `scripts/ontario-billing-form-regressions.test.js`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnFormViewModelAssemblerUnitTest.java`, `scripts/gap-billing-bill-form-validations-playwright-checks.js`.

### Task 9: Correction page script error and row validation (A16)
**Items:** A16. Two defects on the correction page:
- On a third-party bill, changing the status throws a TypeError, because the page has no `payDate`/`payment` inputs. The `billTo` toggle after it never runs.
- `validateAllItems` checks only the first 6 fee rows, while the page renders `max(items, 6)` rows.

**Keep:** first-party bills behave as before, and the alert texts are unchanged. Do not touch the A18 `correctionVersion` input; Task 12 adds it to this JSP.
**Decision defaults:** none apply.
**Files:**
- Modify `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONCorrection.jsp` (`validateAllItems` :151-156; `checkSettle` :239-268, with the new helper beside it)
- Test (new) `scripts/ontario-billing-correction-regressions.test.js`
**Interfaces:**
- Produces: `function setDisabledIfPresent(id, disabled)`. It sets `.disabled` only when `getElementById(id)` is not null.
- [ ] **Step 1: Write the failing tests** in the new `ontario-billing-correction-regressions.test.js`:
  - The file starts with `/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */`, uses `node:test` and reads `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONCorrection.jsp`.
  - The functions sit 12 spaces deep, so the file has its own `functionByBraces(source, name)` extractor. It starts at `function name(` and counts `{`/`}` to the matching close.
  - `test('changing status on a third-party bill does not throw')`:
    - Load `checkSettle` and `setDisabledIfPresent`. `getElementById` returns objects for `thirdParty`, `thirdPartyPymnt`, `billTo` and `billTotal`, and null for `payment`, `payDate`, `refund` and `oldPayment`.
    - For 'P', 'O' and 'S', `checkSettle(status)` does not throw.
    - After 'O', `billTo.disabled` is true; after 'P', it is false.
  - `test('every rendered fee row is validated')`:
    - Load `validateAllItems`, `validateNum` and `parseDate`.
    - Stub `provider_no` (selected option "999998"), `status` ("O"), `payProgram` ("HCP"), `xml_appointment_date` ("2026-01-15") and the rows `billingamount0..7` ("10.00").
    - With `billingamount7` = "abc", it returns false and alerts "Item value must be numeric.".
    - With row 7 = "12.34", it returns true.
- [ ] **Step 2: Run them and confirm they fail.** Run: `node --test scripts/ontario-billing-correction-regressions.test.js`
  Expected:
  - FAIL in the first test: a TypeError on `payment`/`payDate`, and `setDisabledIfPresent` is missing.
  - FAIL in the second test: row 7 is not checked, so it returns true.
- [ ] **Step 3: Implement.**
  - In both the 'P' and the else branch of `checkSettle`, use `setDisabledIfPresent(id, …)` for `payment`, `oldPayment`, `payDate`, `refund` and `billTo`. Keep the 'S' branch's existing null check.
  - In `validateAllItems`, replace the fixed loop with `for (idx = 0; (billamt = document.getElementById("billingamount" + idx)) != null; ++idx) { if (!validateNum(billamt)) return false; }`. Look ids up one by one: a prefix selector would also match `billingamounttmp*`.
- [ ] **Step 4: Run the tests and the Keep tests.**
  - Run: `node --test scripts/ontario-billing-correction-regressions.test.js scripts/ontario-billing-form-regressions.test.js`
  - Expected: PASS. `scripts/run-node-release-tests.js` and `npm run test:scripts` pick up the new file without configuration.
  - Re-run `scripts/billing-on-correction-delete-playwright-checks.js` and `scripts/billing-on-correction-save-another-playwright-checks.js`.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): stop the correction page script error on third-party bills and validate every fee row (#7154 A16)"`
  Files: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONCorrection.jsp`, `scripts/ontario-billing-correction-regressions.test.js`.

## Part B: corrections, INR, batch billing and the bill creator

### Task 10: Correction refusal page and settle after repricing (shared refusal, A1)

**Items:** A1 — a third-party bill settled while its items are corrected collects the old total, and a settle on a bill whose corrected total is below what was paid silently over-collects. Today every correction refusal shows only the generic "could not be validated" page. **Keep:** the F2 third-party-to-Ministry refund branch (`updateBillingONCHeader1` :477-496) is unchanged; the Ministry settle still runs after the recompute; one payment per settle under the header row lock.

**Decision defaults:** A1-1: a correction that leaves the paid amount above the new total is refused (409 page, reason `PAID_EXCEEDS_TOTAL`); nothing is saved.

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionRefusedException.java`
- Create: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingCorrectionRefused.jsp`
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionService.java` (`updateInvoice` :290-298; `updateBillingONCHeader1` :383, :497-517; `recordMinistrySettlement` :532-534; new `settleThirdPartyBalance`)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/UpdateBillingOnCorrection2Action.java` (`execute` :103)
- Modify: `src/main/webapp/WEB-INF/classes/struts-billing.xml` (`billing/CA/ON/UpdateBillingONCorrection` :601-611)
- Modify: `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties` (after `billing.billingCorrection.title`: en :5896, es :4647, fr :4135, pl :4213, pt_BR :5418)
- Modify: `docs/billing-ontario-module.md` (bullet list :466-470)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionServiceIntegrationTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionSettlementUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/UpdateBillingOnCorrection2ActionUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingCorrectionRefusedJspIntegrationTest.java` (new)

**Interfaces:**
- Consumes: nothing new.
- Produces:
  - `public class BillingCorrectionRefusedException extends BillingValidationException`, with nested `public enum Reason { STALE, ITEM_FEE_UNAVAILABLE, PAID_EXCEEDS_TOTAL }`.
  - Its constructor is `(Reason reason, String argument)`. Its accessors are `Reason reason()`, `String argument()` and `String messageKey()`.
  - Message keys: `billing.billingCorrection.refused.stale`, `.itemFeeUnavailable`, `.paidExceedsTotal`.
  - Request attributes: `correctionRefusalKey`, `correctionRefusalArgument` (String or null) and `correctionBillingNo` (Integer).
  - Struts result `correctionRefused`.

- [ ] **Step 1: Write the failing tests.**
  - In `BillingCorrectionServiceIntegrationTest`:
    - `shouldSettleTheCorrectedTotal_whenAUnitChangeRaisesAThirdPartyBill`.
      Setup: `persistedHeader.setTotal(100.00)` and `setPayProgram("PAT")`, then `persistItem("A007A","2","100.00")` and `prepareCorrection("PAT")`.
      Post `servicecode0=A007A`, `billingunit0=3`, `billingamount0=100.00` and `xml_diagnostic_detail=250`.
      Expect total 150.00, paid 150.00, one payment with `total_payment` 150.00, and `billExtDao.getAccountVal(id, BillingONExtDao.KEY_PAYMENT)` 150.00. Today all of these are 100.00.
    - `shouldCollectOnlyTheRemainder_whenAPartlyPaidThirdPartyBillIsCorrectedAndSettled`.
      Setup: first call `service.addThirdPartyPayment` with `billing_no`, `amtPaid=30.00`, `payMethod=<persistedPaymentType id>` and `payType=P`. Then make a new `MockHttpServletRequest` and make the same post as above.
      Expect payments of 30.00 and 120.00, and paid 150.00.
  - In `BillingCorrectionSettlementUnitTest`, the common setup for these tests:
    - Use the `setUp` bill with `payProgram=PAT`, and post `payProgram=PAT`, `oldStatus=thirdParty` and `xml_diagnostic_detail=250`.
    - Add one item with `bill.addBillingItem`: id 7, `A007A`, dx `250`, serviceDate 2026-03-04, status O.
    - The tests:
      - `shouldSettleAfterRepricing_whenAThirdPartyBillHasItems`.
        Setup: total 100.00, the item is 2 × "100.00", ledger `List.of()`. Post `servicecode0=A007A`, `billingunit0=3`, `billingamount0=100.00`.
        Expect `verify(payments).createPayment(eq(bill), any(), eq("P"), eq(new BigDecimal("150.00")), eq(""), eq("999998"))`.
      - `shouldRefuseSettlement_whenTheCorrectedTotalIsBelowWhatWasPaid`.
        Setup: total 100.00, paid 80.00, the item is 1 × "100.00", ledger `List.of(oscar19(7, BillingONExtDao.KEY_PAYMENT, "80.00"))`. Post units 1 and amount 60.00.
        Expect `BillingCorrectionRefusedException` with `reason()` `PAID_EXCEEDS_TOTAL` and `argument()` null, and that `createPayment` is never called.
  - `shouldRefuseWithPaidExceedsTotal_whenAMinistrySettleFindsAnOverpaidBill`: the `setUp` bill as is (HCP, total 50.00), paid 51.00. Expect reason `PAID_EXCEEDS_TOTAL`, and `verify(payments, never()).persist(any(BillingONPayment.class))`.
  - In `UpdateBillingOnCorrection2ActionUnitTest`:
    - `shouldShowTheRefusalWith409_whenTheServiceRefusesTheCorrection`.
      Setup: post `xml_billing_no=42`; the service throws `new BillingCorrectionRefusedException(Reason.ITEM_FEE_UNAVAILABLE, "A007A")`.
      Expect:
      - the result `correctionRefused`;
      - status 409;
      - the header `Cache-Control: no-store`;
      - `correctionRefusalKey` is `billing.billingCorrection.refused.itemFeeUnavailable`;
      - `correctionRefusalArgument` is `A007A`;
      - `correctionBillingNo` is 42.
    - `shouldLeaveOtherValidationFailuresToTheGlobalMapping_whenTheServiceRejectsTheCorrection`: the service throws `new BillingValidationException("x")`. Expect it to propagate, and the status stays 200.
  - New `BillingCorrectionRefusedJspIntegrationTest`:
    - Tags `integration` and `billing`. Uses `JspRenderServer` with a `@TempDir static Path`, as `BillingOnPartialResultBannersJspIntegrationTest` does.
    - Review Focus test `shouldEncodeTheRefusalArgument_whenItContainsMarkup`.
      Setup: the key `billing.billingCorrection.refused.itemFeeUnavailable`, the argument `<b>X</b>`, the bill number 42.
      Expect:
      - the raw body contains `Service code &lt;b&gt;X&lt;/b&gt; has no fee`;
      - `document().select("#billing-correction-refused b")` is empty;
      - the title text is `Bill not saved`.
    - `shouldLinkBackToTheAdminBill_whenAdminSubmitWasPosted`.
      Setup: POST with `adminSubmit=adminSubmit`, the key `...refused.paidExceedsTotal`, the argument null, the bill number 42.
      Expect:
      - the reopen link `href` is `/carlos/billing/CA/ON/BillingONCorrection?billing_no=42&admin`;
      - the text contains `This bill cannot be settled`;
      - a button calls `history.back()`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingCorrectionServiceIntegrationTest,BillingCorrectionSettlementUnitTest,UpdateBillingOnCorrection2ActionUnitTest,BillingCorrectionRefusedJspIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: FAIL. Test compilation fails because `BillingCorrectionRefusedException` does not exist.
- [ ] **Step 3: Implement.**
  - **Exception.** The message is `"Bill correction refused: " + reason.name()`. `messageKey()` is the reason's key. The argument is a service code or null, never a patient value.
  - **Action.** Wrap `return service.updateInvoice(...)` in `try { … } catch (BillingCorrectionRefusedException e)`. On a refusal:
    - set status 409 and `Cache-Control: no-store`;
    - set the three attributes, with `correctionBillingNo = Integer.valueOf(request.getParameter("xml_billing_no"))` (the service has already parsed it);
    - return `"correctionRefused"`.

    Other `BillingValidationException`s still reach the `billing-on` global mapping.
  - **Struts.** Add `<result name="correctionRefused">/WEB-INF/jsp/billing/CA/ON/billingCorrectionRefused.jsp</result>` after `adminReload`.
  - **JSP.** Follow the shape of `WEB-INF/jsp/common/formSubmissionRefused.jsp`:
    - the CARLOS header, plus a comment block with `@since 2026-12-10`;
    - `contentType="text/html;charset=UTF-8" pageEncoding="UTF-8"`, `fmt:setBundle basename="oscarResources"`, `<html lang="${pageContext.request.locale.language}">` (never `lang="en"`: the i18n CI job fails it), Bootstrap 5.3.8.

    The body:
    - `<h1>` with the title key.
    - The refusal: `<div class="alert alert-warning" role="alert" id="billing-correction-refused"><fmt:message key="${correctionRefusalKey}"><fmt:param value="${carlos:forHtmlContent(correctionRefusalArgument)}"/></fmt:message></div>`.
    - A `<button type="button" onclick="history.back()">` with `.refused.back`.
    - A link `href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/BillingONCorrection?billing_no=${carlos:forUriComponent(correctionBillingNo)}<c:if test="${not empty param.adminSubmit}">&amp;admin</c:if>"` with `.refused.reopen`.

    No other request data is printed.
  - **A1.** In `updateBillingONCHeader1`, delete the block `else if (statusChangedToSettled && !nowMohPayProgram) {…}` (:497-517) and the local at :383.
  - In `updateInvoice`, turn the Ministry `if` (:294-298) into `if / else if (bCh1.isSettled() && !BillingONCHeader1.SETTLED.equals(oldStatus)) settleThirdPartyBalance(bCh1, request.getLocale(), loggedInInfo.getLoggedInProviderNo())`. Fix the comment at :292-293.
  - New `private void settleThirdPartyBalance(BillingONCHeader1 bCh1, Locale locale, String providerNo)`. It computes `outstanding = bCh1.getTotal().subtract(paymentLedger(bCh1).netPaid())`, which is now the recomputed total. Then:
    - **Above zero:** `createPaymentAndMergeHeader(bCh1, locale, BillingONPayment.PAYMENT, outstanding, "", providerNo)`.
    - **Zero:** do nothing.
    - **Below zero:**
      - log one `warn` that names only `LogSafe.sanitize(String.valueOf(bCh1.getId()))`;
      - throw `new BillingCorrectionRefusedException(Reason.PAID_EXCEEDS_TOTAL, null)`.
  - In `recordMinistrySettlement` :532-534, throw the same refusal instead of the "payments exceed the invoice total" `BillingValidationException`.
  - **i18n.** Add these keys in all five bundles:
    - `.refused.title=Bill not saved`
    - `.refused.stale=This bill changed after you opened it (in another window, by another user, or by an earlier click of Save). Nothing in this submission was saved. Reopen the bill to see its current state, then make your correction again.`
    - `.refused.itemFeeUnavailable=Service code {0} has no fee in the schedule for this service date (it may have ended). Nothing was saved. Go back and type the amount for that line, or remove the code.`
    - `.refused.paidExceedsTotal=This bill cannot be settled: the payments recorded on it are more than its total. Nothing was saved. Record a refund in the Payments window first.`
    - `.refused.back=Go back`
    - `.refused.reopen=Reopen the bill`

    The three reason keys go through `MessageFormat`, so an apostrophe in a translation is `’`. fr puts ` ` before `:`.
  - **Docs.** Add a bullet: "**Settling collects the corrected total.** A correction that also settles the bill settles it after the items are repriced; if the payments already exceed the corrected total, the save is refused (HTTP 409, `billingCorrectionRefused.jsp`) and nothing is written."
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command, adding `BillingCorrectionSettlementTransactionIntegrationTest,BillingCorrectionServiceValidationThrowsUnitTest,OscarResourcesBundleParseTest,JspOutputEncodingPolicyUnitTest`. Expected: PASS, including these Keep tests:
  - `shouldUseCorrectedItemTotal_whenSettlingDuringFeeEdit`
  - `shouldScaleTheUnitFee_whenOnlyTheUnitCountIsCorrected`
  - `shouldNotCollectAgain_whenAPrivateInvoiceIsReopenedAndSettledAgain`
  - `shouldPersistSettlementAndPaidBalance_whenMinistryInvoiceIsSettled`
  - `shouldNotDuplicateSettlement_whenSavedAgainOrReopenedAndResettled`
  - `shouldRejectSettlement_whenPaidAmountExceedsTotal` (still a `BillingValidationException`)
  - `shouldKeepThirdPartySettlement_whenInvoiceIsPatientBilled` (50.00)
  - `shouldCountOscar19CorrectionPagePayment_whenThirdPartyInvoiceIsSettled` (30.00)
  - `shouldCarryForwardEveryOscar19Refund_whenThirdPartyInvoiceIsReversedToMinistry`
  - `shouldRecordOnePayment_whenSettlementRequestsOverlap`
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): settle the corrected total and show correction refusals (#7154 A1)"` with the files above.

### Task 11: Correction line matching and header fixes (A6)

**Items:** A6 — four problems on the correction page:
- A posted line can match a deleted line and bring it back, and two lines with one code collapse onto one line.
- A blank amount for a terminated or unknown code blocks the save with the generic page or a 500.
- An unchanged header with a null field throws an NPE.
- A provider change keeps the old RMA number, and deleting a bill leaves its lines active.

**Keep:** a line removed from the form is soft-deleted (status D, the row stays); a typed amount is taken as given; a status-D bill keeps its header total.

**Decision defaults:** A6-1: a blank amount on a terminated or unknown code is refused with the 409 "fee unavailable" page, not priced from the last fee. A6-2: the header total is kept when a bill is set to status D.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionService.java`:
  - `updateInvoice` :269-290;
  - `updateBillingONCHeader1` :392, :429, :458-459, :465-474;
  - `updateBillingItems` :640-657, :681-728;
  - `hasInvoiceChanged` :797-809.
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/model/BillingONItem.java` (`equals` :369-385 and its Javadoc)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionServiceIntegrationTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionServiceRefusalUnitTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/model/BillingONItemEqualsContractUnitTest.java` (existing)

**Interfaces:**
- Consumes: `BillingCorrectionRefusedException(Reason.ITEM_FEE_UNAVAILABLE, String)` and the `correctionRefused` page from Task 10.
- Produces: `BillingONItem.equals` now also compares `isDeleted()` in its natural-key fallback. `hashCode` is unchanged.

- [ ] **Step 1: Write the failing tests.**
  - In `BillingCorrectionServiceIntegrationTest`, add the overload `persistItem(code, units, fee, status)`; the 3-argument helper passes `"O"`. Every test below calls `prepareCorrection("HCP")`, posts `status=O` and `xml_diagnostic_detail=250`, and reloads with `findWithItems`.
    - `shouldAddANewLine_whenACodeIsPostedAgainAfterItsLineWasDeleted`.
      Setup: `persistItem("A007A","1","99.00","D")` first, then `persistItem("A007A","1","30.00")`. Post one row: A007A, 1, 30.00.
      Expect the 99.00 line still D, exactly one active line, and total 30.00. Today the result is two active lines and 60.00.
    - `shouldCorrectEachLine_whenTwoLinesShareACode`.
      Setup: line a = A007A 1 30.00 and line b = A007A 2 60.00. Post (A007A, 1, 30.00) and (A007A, 3, 60.00).
      Expect a at (1, 30.00), b at (3, 90.00), and total 120.00.
    - `shouldSoftDeleteTheLine_whenACorrectionRemovesIt` (**Keep**).
      Setup: lines A007A 30.00 and K005A 50.00. Post only A007A.
      Expect the K005A row still exists with status D, and total 30.00.
    - `shouldMarkEveryLineDeleted_whenTheBillIsDeleted`.
      Setup: header total 30.00, line A007A 1 30.00. Post `status=D` with that row.
      Expect the header is D, every item is D, and the total is still 30.00.
  - New `BillingCorrectionServiceRefusalUnitTest`:
    - Tags `unit` and `billing`; extends `CarlosUnitTestBase`.
    - Mocks as in `BillingCorrectionSettlementUnitTest`, plus a `BillingServiceDao billingServiceDao` field.
    - Bill 42 has status O, HCP, total 50.00 and one item: id 7, A007A, 1, "50.00", dx 250, 2026-03-04, O.
    - Posts `status=O` and `xml_appointment_date=2026-03-04`.
    - The tests:
      - `shouldRefuseTheCorrection_whenABlankAmountNamesATerminatedCode`.
        Setup: `searchBillingCode(eq("A007A"), eq("ON"), any(Date.class))` returns value "50.00" with termination date 2026-01-01. Post `billingamount0=""`.
        Expect reason `ITEM_FEE_UNAVAILABLE`, `argument()` "A007A", and `verify(headers, never()).merge(any())`.
      - `shouldRefuseTheCorrection_whenABlankAmountNamesAnUnknownCode`: post code Z999Z; both lookups return null. Expect argument "Z999Z".
      - `shouldRefuseWithoutNamingTheCode_whenThePostedCodeIsNotACode`: post code `<b>X</b>` with a blank amount, unknown. Expect argument null.
      - `shouldRefuseTheCorrection_whenTheAmountIsNotANumber`: post `billingamount0=defunct`. Expect `ITEM_FEE_UNAVAILABLE`, argument "A007A".
      - `shouldSaveTheCorrection_whenAnUnchangedHeaderHasNullFields`.
        Setup: a bill with no items. Stored as null: refNum, comment, location, province, manReview, visitType, faciltyNum, payProgram and clinic. billingDate is 2026-03-04 and provider is 999998. Post "" for each matching parameter, post no `oldStatus`, and post `xml_vdate=""`.
        Expect `submitClose`, and `verify(audit, never()).createBillingONCHeader1Entry(any(), any())`.
      - `shouldTakeTheRmaNumberFromTheNewProvider_whenTheProviderChanges`: post `provider_no=999997`; `getProvider("999997")` returns OHIP 654321 and RMA 0002. Expect the bill's OHIP to be 654321 and its RMA 0002.
      - `shouldRefuseTheCorrection_whenThePostedProviderIsUnknown`: post `provider_no=999990`, which resolves to null. Expect a `BillingValidationException` containing "provider not found", and no merge.
  - In `BillingONItemEqualsContractUnitTest` (transient items, ch1Id 1, code A007A):
    - `shouldNotEqual_whenOnlyOneItemIsDeleted`: one item has `markDeleted()`. Expect them not equal.
    - `shouldEqual_whenBothItemsAreDeletedWithTheSameNaturalKey`: both are deleted. Expect them equal.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingCorrectionServiceIntegrationTest,BillingCorrectionServiceRefusalUnitTest,BillingONItemEqualsContractUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected FAIL:
  - `shouldAddANewLine…` (60.00);
  - `shouldCorrectEachLine…` (a becomes 3/60.00);
  - `shouldMarkEveryLineDeleted…` (items stay O);
  - the four refusal tests (generic `BillingValidationException`, or `IllegalArgumentException` from `setFee("")`);
  - the null-fields test (NPE);
  - the RMA test (RMA 0001);
  - `shouldNotEqual_whenOnlyOneItemIsDeleted`.
- [ ] **Step 3: Implement.**
  - **Matching.** Replace :681-728 with one-to-one matching over active items only:

    ```java
    List<BillingONItem> active = bItemsExisting.stream().filter(BillingONItem::isActive)
            .sorted(Comparator.comparing(BillingONItem::getId, Comparator.nullsLast(Comparator.naturalOrder())))
            .toList();
    Map<BillingONItem, BillingONItem> match = new IdentityHashMap<>();       // posted row -> stored item
    Set<BillingONItem> taken = Collections.newSetFromMap(new IdentityHashMap<>());
    // pass 1: first untaken active item with equal serviceCode, serviceCount and fee strings
    // pass 2: rows still unmatched take the first untaken active item with equal serviceCode
    for (BillingONItem posted : bItemsCurrent) {
        BillingONItem stored = match.get(posted);
        if (stored != null) { /* existing update body :687-713, unchanged */ }
        else bCh1.addBillingItem(posted);
    }
    for (BillingONItem stored : active) if (!taken.contains(stored)) stored.markDeleted();   // Keep
    ```

    Deleted items are never matched, so they stay D.
  - **Dead check.** At :704 drop `!BillingONItem.DEFUNCT_FEE.equals(fee) &&`; nothing writes `DEFUNCT_FEE` here any more. Keep the constant: it is used at `BillingOnClaimLoader:141`, `BillingServiceDaoImpl:519` and `BillingReviewLoader:114`.
  - **Pricing (:640-657).** Trim the posted amount.
    - **Blank amount.** Look it up as today. If `bService == null` or `bService.getTerminationDate().before(serviceDate)`, throw `new BillingCorrectionRefusedException(Reason.ITEM_FEE_UNAVAILABLE, refusableCode(serviceCodeId))`.
    - **Non-blank amount.** If `new BigDecimal(fee)` throws `NumberFormatException`, throw the same refusal.
    - New `private static String refusableCode(String code)`. It returns `code` when the code matches `[A-Za-z0-9_]{1,10}`, else null.
  - **`hasInvoiceChanged` (:797-809).** Compare every pair, including status and the two date strings, as `!Objects.equals(nullToEmpty(stored), nullToEmpty(posted))`. Add a new `private static String nullToEmpty(String)`. At :392 use `"thirdParty".equals(request.getParameter("oldStatus"))`.
  - **Provider and RMA.**
    - At :429 use `Provider billingProvider = providerDao.getProvider(request.getParameter("provider_no"))`.
    - If it is null, throw the existing `"Billing correction rejected: provider not found [provider_no=" + LogSafe.sanitize(...) + "]"` exception, now raised here.
    - :458-459 take the OHIP and RMA numbers from `billingProvider`.
    - Delete :465-474.
  - **Status D.** In `updateInvoice`, after the total is set and before `bCh1Dao.merge` (:290), add: `if (BillingONCHeader1.DELETED.equals(bCh1.getStatus())) bCh1.getBillingItems().forEach(item -> { if (item.isActive()) item.markDeleted(); });`.
  - **`BillingONItem.equals`.** Add `&& isDeleted() == item.isDeleted()` to the natural-key fallback only, and say so in the Javadoc.
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command, adding `BillingCorrectionSettlementUnitTest,BillingCorrectionSettlementTransactionIntegrationTest,BillingONCHeader1UnitTest,BillingONItemUnitTest`. Expected: PASS, including these Keep tests:
  - `shouldSoftDeleteTheLine_whenACorrectionRemovesIt`
  - `shouldScaleTheUnitFee_whenOnlyTheUnitCountIsCorrected`
  - `shouldKeepTheTypedLineTotal_whenTheAmountIsCorrectedWithTheUnitCount`
  - `shouldPriceTheNewUnitCountOnce_whenTheAmountIsClearedWithTheUnitCount`
  - the 10 existing equals-contract tests
  - Task 10's tests
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): match correction lines one to one and refuse unpriced codes (#7154 A6)"` with the files above.

### Task 12: Correction save version check (A18)

**Items:** A18 — saving the correction page overwrites any change made to the bill after the page was opened, whether by another window, another user or an earlier click of Save. **Keep:** a post without `correctionVersion` (a page opened before the upgrade) is saved as today; payments made in the Payments window are not a conflict.

**Decision defaults:** A18-1:
- Only the `updateInvoice` correction page is covered.
- When no `correctionVersion` is posted, the check is skipped. The legacy `BillingCorrectionSubmit` route is out of scope.
- No extra double-click token.

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnCorrectionVersion.java`
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionService.java` (`updateInvoice`, after the not-found check :254-260, before `oldStatus` :262)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnCorrectionRenderComposer.java` (`compose` :138-176; new `correctionVersion`)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingOnCorrectionViewModel.java` (field beside `dueDateString` :119, constructor :230, getter :314, builder :383/:449)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONCorrection.jsp` (one hidden input after :398; the A16 script edits are not touched)
- Modify: `docs/form-submission-guard.md` (new paragraph after the BC correction paragraph :110-121)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnCorrectionVersionUnitTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionServiceIntegrationTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnCorrectionRenderComposerUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/UpdateBillingOnCorrection2ActionUnitTest.java` (existing)

**Interfaces:**
- Consumes: `BillingCorrectionRefusedException(Reason.STALE, null)` and the `correctionRefused` result (Task 10).
- Produces:
  - `public final class BillingOnCorrectionVersion` with `public static String of(BillingONCHeader1 billWithItems, BillingONExt billTo, BillingONExt dueDate, BillingONExt useBillTo)`, which returns 64 lowercase hex characters.
  - The request parameter `correctionVersion`.
  - `BillingOnCorrectionViewModel.getCorrectionVersion()` and `Builder.correctionVersion(String)` (null becomes "").
  - In the composer, package-private `String correctionVersion(BillingONCHeader1 bCh1)`.

- [ ] **Step 1: Write the failing tests.**
  - New `BillingOnCorrectionVersionUnitTest` (tags `unit` and `billing`, plain). The base is bill 42 with items id 7 (A007A, 1, "30.00", O) and id 8.
    - `shouldChangeTheVersion_whenAnItemFeeChanges`: change item 7's fee from 30.00 to 31.00. Expect the versions to differ.
    - `shouldChangeTheVersion_whenADeletedLineIsRestored`: change item 7's status from D to O. Expect the versions to differ.
    - `shouldKeepTheVersion_whenOnlyPaidChanges`: change paid from 0.00 to 30.00. Expect the versions to be equal.
    - `shouldKeepTheVersion_forTheSameItemsInAnotherOrder`: add items 7 and 8 in either order. Expect the versions to be equal.
    - `shouldChangeTheVersion_whenTheUseBillToStatusChanges`: ext value "on" with status '1', then '0', then absent. Expect three different versions.
    - `shouldReturnAHexDigest_whenTheStoredAdmissionDateIsUnparseable`: set the field `admissionDate` to "garbage" with `ReflectionTestUtils`. Expect `[0-9a-f]{64}` and no exception.
  - In `BillingCorrectionServiceIntegrationTest`:
    - Add a helper `currentVersion()`. It computes `BillingOnCorrectionVersion.of(h, billExtDao.getBillTo(h), billExtDao.getDueDate(h), billExtDao.getUseBillTo(h))` with `h = bCh1Dao.findWithItems(id)`.
    - Every test uses `persistItem("A007A","1","30.00")` and `prepareCorrection("HCP")`, and posts `status=O`, row 0 = A007A, 1, 30.00 and dx 250.
    - The tests:
      - `shouldRefuseTheCorrection_whenTheBillChangedAfterThePageWasRendered`.
        Setup: take `v = currentVersion()`. Set the stored comment to "other", then flush and clear. Post `correctionVersion=v`.
        Expect `BillingCorrectionRefusedException` with STALE. After flush and clear, the comment is still "other", and `verify(billRepoDao, never()).createBillingONCHeader1Entry(any(), any())`.
      - `shouldSaveTheCorrection_whenTheVersionMatches`: post v with `comment=fixed`. Expect `submitClose` and the comment "fixed".
      - `shouldSaveTheCorrection_whenNoVersionIsPosted`: post `comment=fixed` with no version. Expect `submitClose`.
      - Review Focus `shouldRefuseTheSecondPost_whenTheSameCorrectionFormIsPostedTwice`.
        Setup: post v with `comment=first`; expect `submitClose`. Flush and clear, then post the same request again.
        Expect for the second post:
        - STALE;
        - after flush and clear, the comment is "first";
        - `verify(billRepoDao, times(1)).createBillingONCHeader1Entry(any(), any())`;
        - one active A007A 30.00 line;
        - no payment rows (`assertNoPaymentRowsForHeader()`).
  - In `BillingOnCorrectionRenderComposerUnitTest`:
    - `shouldComputeTheCorrectionVersion_fromTheBillAndItsExtensions`.
      Setup: bill 42 with item 7. `bExtDao.getBillTo(bill)` returns ext "Acme" with status '1'; the other two return null.
      Expect `composer.correctionVersion(bill)` equals `BillingOnCorrectionVersion.of(bill, billTo, null, null)`.
    - `shouldLeaveTheCorrectionVersionEmpty_whenNoBillIsLoaded`: expect `correctionVersion(null)` to be "", and `verifyNoInteractions(bExtDao)`.
  - In `UpdateBillingOnCorrection2ActionUnitTest`, Review Focus `shouldAnswer409WithTheStaleRefusal_whenTheSameFormIsPostedTwice`.
    Setup: the service answers `submitClose`, then throws `new BillingCorrectionRefusedException(Reason.STALE, null)`. Post the same request twice.
    Expect the second result `correctionRefused`, status 409, and `correctionRefusalKey` `billing.billingCorrection.refused.stale`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingOnCorrectionVersionUnitTest,BillingCorrectionServiceIntegrationTest,BillingOnCorrectionRenderComposerUnitTest,UpdateBillingOnCorrection2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: FAIL. Test compilation fails because `BillingOnCorrectionVersion` and `correctionVersion(...)` are missing.
- [ ] **Step 3: Implement.**
  - **`BillingOnCorrectionVersion`.** A static utility with a private constructor. It digests SHA-256 over length-prefixed fields, copying `BillingCorrectionSubmitService.rowState`/`appendField` (`billings/ca/bc/pageUtil`, :187-218): a Date becomes millis, and null becomes `-;`. The fields, in order:
    - **Header:**
      - status, payProgram, payee, refNum, visitType, faciltyNum, manReview;
      - `getBillingDate()`; `getAdmissionDate()` (a `ParseException` writes the field `unparseable`);
      - providerNo, providerOhipNo, providerRmaNo;
      - comment, clinic, province, location;
      - total as `stripTrailingZeros().toPlainString()`.
    - **Items:** every item, deleted ones included, sorted by id with nulls first: id, serviceCode, serviceCount, fee, dx, serviceDate, status.
    - **The three ext rows:** each one's value and status, or `-;` when absent.
    - Not `paid`.
  - **Composer.** `correctionVersion(bCh1)` returns "" for null, else `of(bCh1, bExtDao.getBillTo(bCh1), bExtDao.getDueDate(bCh1), bExtDao.getUseBillTo(bCh1))`. `compose` calls `b.correctionVersion(correctionVersion(bCh1))`. The bill is the `findWithItems` instance from the assembler (:372).
  - **JSP.** After :398 add `<input type="hidden" name="correctionVersion" value="${carlos:forHtmlAttribute(correctionModel.correctionVersion)}"/>`.
  - **Check.** It runs in `updateInvoice` under the `findForUpdate` lock, after the not-found check and before `oldStatus`. When the posted `correctionVersion` is non-blank and differs from `of(bCh1, billExtDao.getBillTo(bCh1), billExtDao.getDueDate(bCh1), billExtDao.getUseBillTo(bCh1))`, throw `new BillingCorrectionRefusedException(Reason.STALE, null)` before anything is written. The digest is never logged.
  - **Docs.** Add an "Ontario bill correction" paragraph covering:
    - `UpdateBillingONCorrection` posts `correctionVersion`, computed by `BillingOnCorrectionVersion` when the page renders and again under the row lock;
    - a mismatch gives 409 STALE on `billingCorrectionRefused.jsp`, and nothing is written;
    - a post with no version is saved unchecked;
    - `paid` is excluded;
    - a second click of Save is answered as stale;
    - `BillingCorrectionSubmit` is not covered.
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command, adding `BillingOnCorrectionViewModelAssemblerUnitTest,BillingCorrectionSettlementUnitTest,BillingCorrectionServiceRefusalUnitTest,JspOutputEncodingPolicyUnitTest`. Expected: PASS, including Tasks 10-11's tests and `shouldRenderFirstPartyDefaults_whenBCh1IsNull`.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): refuse a stale Ontario bill correction (#7154 A18)"` with the files above.

### Task 13: INR batch double-submit and already-billed guard (A8)

**Items:** A8 — Generate INR Batch Billing can be submitted twice (a double click, a reload or a second window) and bills the same rows twice. Each row commits on its own. **Keep:** `search_inrbilling_dt_billno` still filters only `status<>'D'`, so a row last billed on an earlier date is billed again.

**Decision defaults:** A8-1: a post with no submission token counts as STALE (refused). If any row is already billed for that date, the whole batch is refused and nothing is written. A8-2: after a batch refusal, restore the submitted provider filter, service date and clinic location with a fresh token and unticked rows.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/utility/FormSubmissionGuard.java` (`Scope`: add `INR_BATCH` after `FLOWSHEET_CREATE` :133)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billing/CA/dao/BillingInrDao.java` (:40-45)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billing/CA/dao/BillingInrDaoImpl.java` (new `findForUpdate`)
- Create: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/validator/InrBillingServiceDateValidator.java`
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingInrReportViewModelAssembler.java` (`assemble` :72-120; new `assembleAfterRefusal`)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingInrReportViewModel.java` (fields :67-80, constructor :82-98, builder :135-156)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewInrBillingGeneration2Action.java` (constructor :76-84, `execute` :111-146)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewOnInrBillingGeneration2Action.java` (constructor :75-81, `execute` :108-129)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/inr/reportINR.jsp` (banner under :81, token beside :112)
- Modify: `src/main/webapp/WEB-INF/classes/struts-billing.xml` (:1004-1007, :1009-1014)
- Modify: the five bundles (after `admin.admin.btnINRBatchBilling`: en :1446, es :1328, fr :1180, pl :1199, pt_BR :1433)
- Modify: `docs/form-submission-guard.md` (after the paragraph Task 12 added)
- Test: `ViewInrBillingGeneration2ActionUnitTest` and `ViewOnInrBillingGeneration2ActionUnitTest` (existing, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/`)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/validator/InrBillingServiceDateValidatorUnitTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingInrReportViewModelAssemblerUnitTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/billing/CA/dao/BillingInrDaoIntegrationTest.java` (existing)

**Interfaces:**
- Consumes: nothing new.
- Produces:
  - `FormSubmissionGuard.Scope.INR_BATCH`, documented as "the INR Batch Billing generate actions, no binding".
  - `BillingInr BillingInrDao.findForUpdate(Integer id)`, which returns null for a null id or a missing row.
  - `public static List<Integer> InrBillingServiceDateValidator.alreadyBilled(List<BillingInr> rows, Date serviceDate)`.
  - `BillingInrReportViewModel.getFormSubmissionToken()` / `getRefusalMessage()`, with builder setters of the same names.
  - `BillingInrReportViewModelAssembler.assembleAfterRefusal(HttpServletRequest, LoggedInInfo, String refusalMessage)`.
  - The constructors become:
    - `ViewInrBillingGeneration2Action(SecurityInfoManager, BillingInrDao, BillingDao, BillingDetailDao, BillingInrReportViewModelAssembler, PlatformTransactionManager)`;
    - `ViewOnInrBillingGeneration2Action(SecurityInfoManager, BillingInrDao, BillingOnClaimPersister, BillingInrReportViewModelAssembler, PlatformTransactionManager)`.
  - Results `submissionRefused` and `refused`.
  - Keys `billing.inr.alreadyBilledRows` and `billing.inr.serviceDateMissing`.

- [ ] **Step 1: Write the failing tests.**
  - In both action tests:
    - `newAction()` passes a `@Mock BillingInrReportViewModelAssembler` and `transactions = new io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager()`.
    - `setUp` posts `FormSubmissionGuard.PARAMETER = FormSubmissionGuard.issue(mockRequest.getSession(), Scope.INR_BATCH, null)`.
    - Update `shouldThrowBillingValidationException_whenClinicNumberInvalid` (legacy): also post `xml_appointment_date=2026-04-26`.
  - New tests in `ViewOnInrBillingGeneration2ActionUnitTest`. Unless stated, they post `inrbilling7=on`, `clinic_no=C1` and `xml_appointment_date=2026-04-26`.
    - `shouldRefuseTheWholeBatch_whenARowWasBilledOnTheServiceDate`.
      Setup: `findForUpdate(7)` returns status A with `createDateTime` 2026-04-26.
      Expect:
      - the result `refused`;
      - status 409;
      - `reportInrModel` is the model returned by `assembleAfterRefusal`;
      - the captured message is `1 of the 1 selected INR rows were already billed on this service date (their Last Bill Date is this date). Nothing was billed. Select the rows still to bill and generate again.`;
      - `addOneClaimHeaderRecord` is never called;
      - `transactions.rollbacks` is 1.
    - `shouldBillTheRowAgain_whenItWasLastBilledOnAnEarlierDate` (**Keep**): the locked row is A with 2026-03-26. Expect one claim, and the row's `createDateTime` becomes 2026-04-26.
    - `shouldReplayTheFirstResult_whenTheSameRenderingIsSubmittedTwice`: expect the second post returns `SUCCESS`, and `addOneClaimHeaderRecord` is called `times(1)`.
    - `shouldRefuseAsStale_whenNoTokenIsPosted`: expect `submissionRefused`, 409, `formSubmissionMessageKey=global.formSubmission.stale`, and `search_inrbilling_dt_billno` never called.
    - `shouldRefuseAsStale_whenTheTokenIsUnknown`: post the token `not-issued`. Expect the same results.
    - `shouldRefuseTheBatch_whenNoServiceDateIsPosted`: post no date. Expect `refused`, with the message `Enter a service date before generating INR billing. Nothing was billed.`.
  - `ViewInrBillingGeneration2ActionUnitTest` gets the same refusal tests, asserting that `mockBillingDao.persist` is never called. Its replay test is `shouldCloseTheWindowWithoutBilling_whenTheSameRenderingIsSubmittedTwice`, with a fresh `MockHttpServletResponse` for the second post. Expect `NONE`, `self.close()` in the body, and `persist` called `times(1)`.
  - New `InrBillingServiceDateValidatorUnitTest` (`unit`, `billing`):
    - `shouldFlagTheRow_whenItWasBilledOnTheSameDay`: id 7, A, 2026-04-26 with service day 2026-04-26. Expect `[7]`.
    - `shouldIgnoreTheRow_whenItWasBilledOnAnotherDay`: 2026-03-26. Expect `[]`.
    - `shouldIgnoreTheRow_whenItIsNotAccepted`: status O, same day. Expect `[]`.
    - `shouldIgnoreTheRow_whenItWasNeverBilled`: A with a null date. Expect `[]`.
  - New `BillingInrReportViewModelAssemblerUnitTest` (extends `CarlosUnitTestBase`):
    - `shouldIssueASubmissionToken_whenAssemblingTheReport`: expect `FormSubmissionGuard.attempt(session, token, Scope.INR_BATCH, null, 0).verdict()` to be `PROCEED`.
    - `shouldListEveryProvidersRows_whenAssemblingAfterARefusalWithoutAProvider`: no `provider_no`. Expect `findCurrentByProviderNo("%")`, `providerView` "all", and the refusal message kept.
    - `shouldKeepTheChosenProvider_whenAssemblingAfterARefusal`: post `provider_no=999998`, `xml_appointment_date` and `xml_location`. Expect `findCurrentByProviderNo("999998")` and the submitted date and location in the model.
  - In `BillingInrDaoIntegrationTest`:
    - Add `@PersistenceContext(unitName = "entityManagerFactory") EntityManager`.
    - `shouldReturnTheRow_whenLockingItForUpdate`: persist and flush. Expect the same id back.
    - `shouldReturnNull_whenLockingAMissingOrNullId`: `findForUpdate(-1)` and `findForUpdate(null)`. Expect null for both.
    - `shouldReturnAcceptedRowsAndSkipDeletedOnes_whenSearchingForBilling` (**Keep**): persist a `Demographic` as `CaseManagementPrintVisibilityIntegrationTest` does. A row with status A is returned; a row with status D gives an empty list.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='ViewInrBillingGeneration2ActionUnitTest,ViewOnInrBillingGeneration2ActionUnitTest,InrBillingServiceDateValidatorUnitTest,BillingInrReportViewModelAssemblerUnitTest,BillingInrDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: FAIL. Test compilation fails on `Scope.INR_BATCH`, the new constructors, `findForUpdate` and the validator.
- [ ] **Step 3: Implement.**
  - **DAO.** `findForUpdate` runs the native `SELECT * FROM billinginr WHERE billinginr_no = ?1 FOR UPDATE` with `BillingInr.class`, the same as `BillingONCHeader1DaoImpl.findForUpdate` (:132-142).
  - **Validator.** A final class with a private constructor. A row counts when `"A".equals(status)`, `createDateTime != null`, and its local day (`Instant.ofEpochMilli(d.getTime()).atZone(ZoneId.systemDefault()).toLocalDate()`) equals the service day. It returns the ids in input order.
  - **Assembler.**
    - `assemble` adds `.formSubmissionToken(FormSubmissionGuard.issue(request.getSession(), Scope.INR_BATCH, null))`.
    - `assembleAfterRefusal` builds the same model with `refusalMessage`. Its `providerView` is the submitted `provider_no`, or "all" when it is blank. The generate form carries `provider_no` as a hidden input. Keep submitted `xml_appointment_date` and `xml_location` on refusal and use the configured defaults when either parameter is absent.
  - **Both actions.** After the session, privilege and POST checks (unchanged), the flow is:

    ```java
    Attempt attempt = FormSubmissionGuard.attempt(request.getSession(), request.getParameter(PARAMETER),
            Scope.INR_BATCH, null, DEFAULT_WAIT_MILLIS);
    switch verdict: ABSENT -> return refuse(request, response, STALE);
                    ALREADY_SAVED -> end as the first post did (legacy: close script + NONE; ON: SUCCESS);
                    PROCEED -> continue;  default -> return refuse(request, response, verdict);
    List<Integer> ids = the posted inrbilling ids, distinct, ascending;
    try (Claim claim = attempt.claim()) {
        String refusal = new TransactionTemplate(transactionManager).execute(status -> {
            claim.storageStarted();
            if (ids.isEmpty()) return null;
            Date day = ConversionUtils.fromDateString(appointmentDate);
            if (day == null) { status.setRollbackOnly(); return bundle "billing.inr.serviceDateMissing"; }
            List<BillingInr> locked = ids -> billingInrDao.findForUpdate(id), nulls dropped;
            List<Integer> billed = InrBillingServiceDateValidator.alreadyBilled(locked, day);
            if (!billed.isEmpty()) { status.setRollbackOnly();
                return MessageFormat.format(bundle "billing.inr.alreadyBilledRows",
                        String.valueOf(billed.size()), String.valueOf(ids.size())); }
            for (Integer id : ids) { existing loop body: search_inrbilling_dt_billno(id) -> persistOne… }
            return null;
        });
        if (refusal != null) { 409; Cache-Control no-store;
            request.setAttribute("reportInrModel", assembler.assembleAfterRefusal(request, loggedInInfo, refusal));
            return "refused"; }
        claim.saved("billed");
    }
    ```

    - Move the legacy close-script write into a private `closeWindow(response)`. The normal end and the replay both use it.
    - Leave the `creator` line alone; Task 16 changes it.
  - **Struts.** Add to both actions:
    - `<result name="submissionRefused">/WEB-INF/jsp/common/formSubmissionRefused.jsp</result>`
    - `<result name="refused">/WEB-INF/jsp/billing/CA/ON/inr/reportINR.jsp</result>`
  - **JSP.**
    - Beside :112: `<input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(reportInrModel.formSubmissionToken)}">`.
    - Under :81: `<c:if test="${not empty reportInrModel.refusalMessage}"><div class="alert alert-warning" role="alert" id="inr-billing-refused"><carlos:encode value="${reportInrModel.refusalMessage}"/></div></c:if>`.
  - **i18n.** Add these keys in all five bundles. The page's column labels stay hard-coded English.
    - `billing.inr.alreadyBilledRows={0} of the {1} selected INR rows were already billed on this service date (their Last Bill Date is this date). Nothing was billed. Select the rows still to bill and generate again.`
    - `billing.inr.serviceDateMissing=Enter a service date before generating INR billing. Nothing was billed.`
  - **Docs.** Add an "INR Batch Billing" paragraph covering: the scope; ABSENT counts as STALE; the rows are locked in ascending order; a same-day status-A row refuses the whole batch with 409 and a banner; the run is now one transaction.
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command, adding `FormSubmissionGuardUnitTest,BillingReportViewActionsAuthorizedUnitTest,MissingBillingActionPrivilegeUnitTest,OscarResourcesBundleParseTest,JspOutputEncodingPolicyUnitTest`. Expected: PASS, including `shouldBillTheRowAgain_whenItWasLastBilledOnAnEarlierDate`, `shouldReturnAcceptedRowsAndSkipDeletedOnes_whenSearchingForBilling` and every existing test in both action classes.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): guard INR batch generation against repeats and same-day rebilling (#7154 A8)"` with the files above.

### Task 14: INR record trailing spaces and legacy bill id (A11, A19)

**Items:** two defects:
- A11: the INR update form posts HIN and DOB with a trailing space, which is stored as `"1234567890 "`.
- A19: legacy INR generation attaches the detail line to whatever bill `search_billing_no_by_appt(demographicNo, 0)` returns, which can be another appointment-0 bill.

**Keep:**
- #7166's error-code path in `InrBillingRecordUpdate2Action` (:108-120: a missing or invalid `billinginr_no` sets `errorCode`);
- the "Service code not found" validation;
- the Task 13 guard.

**Decision defaults:** none.

**Files:**
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/inr/updateINRbilling.jsp` (:135, :141)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/InrBillingRecordUpdate2Action.java` (`execute` :173-174)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewInrBillingGeneration2Action.java` (`persistOneBilling` :202-205)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/InrBillingRecordUpdate2ActionUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewInrBillingGeneration2ActionUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/UpdateInrBillingJspRegressionTest.java` (new)

**Interfaces:**
- Consumes: the Task 13 test setup (token in `setUp`, `RecordingTransactionManager transactions`).
- Produces: nothing new.

- [ ] **Step 1: Write the failing tests.**
  - In `InrBillingRecordUpdate2ActionUnitTest`:
    - Common setup: grant `_admin.billing` `w`; post `billinginr_no=1`, `service_code=A007A`, `diag_code=250` and `inraction=update`. `findGst(anyString(), any())` returns one `BillingService` (A007A, "33.70", "Office visit"). `find(1)` returns a `BillingInr` with status O.
    - `shouldStoreHinAndDobWithoutTrailingSpace_whenThePostPadsThem`: post `demo_hin="1234567890 "` and `demo_dob="19800102 "`. Expect `SUCCESS`, `merge` called, `getHin()` "1234567890" and `getDob()` "19800102".
    - `shouldKeepHinAndDobNull_whenThePostOmitsThem`: expect `getHin()` and `getDob()` to be null.
  - New `UpdateInrBillingJspRegressionTest` (`unit`, `billing`; reads the JSP source like `PendingDocumentsJspRegressionTest`):
    - `shouldRenderHinAndDobWithoutTrailingSpace_inTheUpdateForm`: expect the source to contain `demoHin}' context='htmlAttribute'/>"` and `demoDob}' context='htmlAttribute'/>"`, and not to contain `context='htmlAttribute'/> "`.
  - In `ViewInrBillingGeneration2ActionUnitTest`:
    - Update `shouldPersistBillingAndDetail_perInrBillingParam`:
      - replace the `search_billing_no_by_appt(101, 0)` stub with `doAnswer(i -> { ReflectionTestUtils.setField(i.getArgument(0), "id", 9999); return null; }).when(mockBillingDao).persist(any(Billing.class))`;
      - add `verify(mockBillingDao, never()).search_billing_no_by_appt(anyInt(), anyInt())`.

      The detail's `billingNo` stays 9999.
    - Update `shouldSkipMerge_whenInrIsDeleted` the same way.
    - New `shouldAttachTheDetailToTheNewBill_whenThePatientHasAnotherAppointmentZeroBill`: `persist` sets id 501, and `search_billing_no_by_appt(101, 0)` returns 400. Expect the detail's `billingNo` to be 501.
    - New `shouldThrowBillingValidationException_whenThePersistedBillHasNoId`: `persist` leaves the id null. Expect:
      - a `BillingValidationException` with "Unable to resolve generated INR billing number";
      - `mockBillingDetailDao.persist` never called;
      - `transactions.rollbacks` is 1.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='InrBillingRecordUpdate2ActionUnitTest,UpdateInrBillingJspRegressionTest,ViewInrBillingGeneration2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected FAIL:
  - the trailing-space test (`"1234567890 "`);
  - the JSP regression;
  - `shouldAttachTheDetailToTheNewBill…` (400);
  - `shouldThrowBillingValidationException_whenThePersistedBillHasNoId` (no exception, because the unstubbed lookup returns 0);
  - the two updated tests (`search_billing_no_by_appt` is called).
- [ ] **Step 3: Implement.**
  - **JSP.** Remove the space before the closing quote at :135 and :141, so the value ends in `/>"`.
  - **Update action.** At :173-174, trim null-safely: `demoHin == null ? null : demoHin.trim()`, and the same for `demoDob`. This defends pages opened before the upgrade. The `errorCode` lines at :111 and :118 are not touched.
  - **Legacy generation.** Replace :202-205 with `Integer billNo = billing.getId(); if (billNo == null) throw new BillingValidationException("Unable to resolve generated INR billing number");`. `Billing.id` is `IDENTITY`, so `persist` sets it, also inside Task 13's transaction.
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command, adding `ViewOnInrBillingGeneration2ActionUnitTest,BillingDaoIntegrationTest`. Expected: PASS, including:
  - #7166's `shouldReturnError_whenBillingInrNoMissing` (asserts `errorCode` "Missing billing INR number.");
  - `shouldSetErrorCode_whenBillingInrNoIsNotANumber`;
  - `shouldNotMergeButRenderError_whenServiceCodeUnknown`;
  - Task 13's refusal tests.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): trim INR HIN/DOB and attach legacy INR detail to the new bill (#7154 A11 A19)"` with the files above.

### Task 15: Batch billing names the failing row (A10)

**Items:** A10 — when one row of a batch cannot be billed, or is no longer in the batch, the page says only "The batch was not confirmed as billed" and does not say which row. **Keep:**
- the whole batch rolls back on any row failure (`BatchBillingSubmissionService` is `@Transactional`);
- #7166's row-failure mechanism and its tests;
- messages name rows by place only, never by patient or fee code.

**Decision defaults:** A10-1: the failing row is named and unticked; the all-or-nothing rollback stays.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BatchBillingSubmissionService.java`:
  - `RowFailure` :74;
  - `submitAll` :156-160 and the billing loop :177-190;
  - `lockSelectedRows` :199-215;
  - `validateRows` :240-251;
  - new nested `RowNotBilledException`.
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BatchBill2Action.java` (`doBatchBill` :217-241; new `showRowFailures`)
- Modify: the five bundles (after `billing.batchbilling.rowNotInBatch`: en :7764, es :12988, fr :13635, pl :12963, pt_BR :13188)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BatchBillingSubmissionServiceUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BatchBillingSubmissionTransactionIntegrationTest.java` (existing, from #7166)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BatchBill2ActionUnitTest.java` (existing)

**Interfaces:**
- Consumes: #7166's `RowFailure(int rowIndex, Row row, String message)`, `SubmitResult.failures()` and `BatchBill2Action.showRefusedBatch(...)`.
- Produces:
  - `RowFailure` gains a component `Kind kind`. The nested enum is `public enum Kind { PATIENT_NOT_FOUND, REMOVED, NOT_BILLED }`. A 3-argument constructor is kept and defaults to `PATIENT_NOT_FOUND`, so #7166's tests compile unchanged.
  - `public static class RowNotBilledException extends BillingValidationException`, with constructor `(RowFailure failure, int rowCount, Throwable cause)` and accessors `RowFailure failure()` and `int rowCount()`.
  - Keys `billing.batchbilling.notBilledRow`, `rowNotBilled`, `rowsRemoved`, `rowRemoved`.

- [ ] **Step 1: Write the failing tests.**
  - In `BatchBillingSubmissionServiceUnitTest`:
    - Update `shouldPropagateFailureAndStopProcessingLaterRows_whenCollaboratorFails` (:86). Expect `RowNotBilledException` with:
      - `failure().rowIndex()` 1, `failure().kind()` `NOT_BILLED`;
      - `rowCount()` 3;
      - a cause that is the `IllegalStateException` "simulated create failure";
      - message "Batch billing row 2 of 3 could not be billed", without "43" or "K005A".

      The existing "later rows never billed" checks stay.
    - Rename and update `shouldThrowBillingValidationException_whenBatchRowIsNoLongerInTheBatch` (:118) to `shouldReturnRemovedRowFailure_whenBatchRowIsNoLongerInTheBatch`. Expect `submittedCount()` 0, and one failure with rowIndex 0, `REMOVED` and message "no longer in the batch". `createBill` and `merge` are never called.
    - New `shouldNameEveryRemovedRow_inSubmissionOrder`: rows (A007A, 42), (K005A, 43) and (G489A, 44); only 43 is still in the batch. Expect failures with rowIndex `[0, 2]`, both `REMOVED`, and `isBillableDemographic` never called.
    - New `shouldRollBackTheWholeBatch_whenARowCannotBeBilled` (**Keep**): `new AnnotationTransactionAttributeSource().getTransactionAttribute(BatchBillingSubmissionService.class.getMethod("submitAll", List.class, String.class, Date.class, String.class), BatchBillingSubmissionService.class).rollbackOn(new RowNotBilledException(failure, 1, new IllegalStateException()))` is true.
  - In `BatchBillingSubmissionTransactionIntegrationTest` (real proxies, as #7166 built them):
    - `shouldReturnRemovedRowFailure_whenBatchRowIsGoneUnderRealTransaction`: `findForUpdate(43,"K005A")` returns `List.of()`. Expect no exception, one `REMOVED` failure at index 0, and `merge` never called.
    - `shouldRollBackAndNameTheRow_whenCreatingABillFailsUnderRealTransaction`: `getDemographicById(43)` returns `new Demographic()`. The mocked DAOs make `createBill` throw inside the proxied header service. Expect `RowNotBilledException` (not `UnexpectedRollbackException`), `failure().rowIndex()` 0, and `merge` never called.
  - In `BatchBill2ActionUnitTest`:
    - `shouldMarkAndUntickTheFailingRow_whenARowCannotBeBilled`.
      Setup: bills `A007A;250;41;999998`, `…42…` and `…43…`. The service throws `RowNotBilledException(new RowFailure(1, new Row("A007A","250",42,"999998"), "could not be billed", Kind.NOT_BILLED), 3, new IllegalStateException("x"))`.
      Expect:
      - `SUCCESS`;
      - the refusal message `Row 2 of the 3 selected rows could not be billed. It is marked below and has been unticked. Nothing in this batch was billed: generate the batch again to bill the other selected rows.`, without "42";
      - refused = {`A007A;250;42;999998`};
      - label key `billing.batchbilling.rowNotBilled`, whose text is "Could not be billed".
    - `shouldMarkAndUntickTheRemovedRows_whenRowsAreNoLongerInTheBatch`.
      Setup: `SubmitResult(0, [RowFailure(0, row41, "no longer in the batch", REMOVED)])` for bills 41 and 42.
      Expect:
      - the message `1 of the 2 selected rows are no longer in the batch (removed, perhaps in another window). They are marked below and have been unticked. Nothing in this batch was billed.`;
      - refused = {`A007A;250;41;999998`};
      - label `billing.batchbilling.rowRemoved`, whose text is "No longer in the batch".
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BatchBillingSubmissionServiceUnitTest,BatchBillingSubmissionTransactionIntegrationTest,BatchBill2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: FAIL. Test compilation fails on `RowNotBilledException` and `RowFailure.Kind`.
- [ ] **Step 3: Implement.**
  - **Lock misses are row failures, not exceptions.** They are found before any write, which is #7166's rule. `lockSelectedRows` collects `new RowFailure(rows.indexOf(row), row, "no longer in the batch", Kind.REMOVED)` for every empty `findForUpdate`, sorted by rowIndex. When there are any, `submitAll` returns `new SubmitResult(0, removed)` before `validateRows`. `validateRows` passes `Kind.PATIENT_NOT_FOUND` explicitly.
  - **Billing loop.** Make it an indexed loop. Wrap the `createBill`…`merge` body in `catch (RuntimeException e) { throw new RowNotBilledException(new RowFailure(index, row, "could not be billed", Kind.NOT_BILLED), rows.size(), e); }`. The exception is rethrown, so the proxy still rolls back. Failures at commit time keep the generic `notBilled` message.
  - The `RowNotBilledException` message is `"Batch billing row " + (rowIndex + 1) + " of " + rowCount + " could not be billed"`.
  - **Action.** Move the body of the `!result.failures().isEmpty()` branch (:217-230) into `private String showRowFailures(ResourceBundle, String[] billingInfo, List<RowFailure>)`. The first failure's kind picks the message key and label:
    - `PATIENT_NOT_FOUND` → `rowsNotFound` / `rowNotFound`, as today;
    - `REMOVED` → `rowsRemoved` / `rowRemoved` (arguments: count, selected);
    - `NOT_BILLED` → `notBilledRow` / `rowNotBilled` (arguments: rowIndex + 1, selected).

    Arguments go through `String.valueOf`.
  - Add `catch (BatchBillingSubmissionService.RowNotBilledException failed)` before `catch (RuntimeException e)` (:236). It logs `warn("BatchBill doBatchBill: batch rolled back at row {} of {}: {}", …, LogSafe.exceptionTrace(failed))` and returns `showRowFailures(oscarResource, billingInfo, List.of(failed.failure()))`.
  - **i18n.** Add these keys in all five bundles; translate them:
    - `notBilledRow=Row {0} of the {1} selected rows could not be billed. It is marked below and has been unticked. Nothing in this batch was billed: generate the batch again to bill the other selected rows.`
    - `rowNotBilled=Could not be billed`
    - `rowsRemoved={0} of the {1} selected rows are no longer in the batch (removed, perhaps in another window). They are marked below and have been unticked. Nothing in this batch was billed.`
    - `rowRemoved=No longer in the batch`
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command, adding `BatchBillingRemovalServiceUnitTest,MutatorActionGetRejectionContractUnitTest,OscarResourcesBundleParseTest`. Expected: PASS, including:
  - #7166's `shouldReturnRowFailures_whenPatientRecordIsMissingUnderRealTransaction`;
  - `shouldReturnRowFailureAndNotMarkAnyRowsBilled_whenDemographicIsUnbillable`;
  - `shouldMarkTheRowsWhosePatientIsGone_whenSubmissionFailsValidation`;
  - `shouldShowBatchAgainWithMessage_whenRemovedRowIsNoLongerInBatch`;
  - `shouldShowMessageOnErrorPage_whenBatchCannotBeShownAgain`;
  - `shouldShowTheFormAgainWithTheSelectionsKept_whenBatchSubmissionServiceRollsBack`;
  - `shouldMarkAndUntickTheRowsAlreadyBilled_whenSubmissionHasRowsAlreadyBilled`;
  - `shouldLockEveryRowInPatientOrder_beforeReadingAnythingElse`.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): name and untick the batch row that could not be billed (#7154 A10)"` with the files above.

### Task 16: Bill creator is always the session provider (F7)

**Items:** F7 — six write paths store the creator from a request parameter, so a crafted post can set any creator, and a post without the field stores null:
- `curUser` in the two INR generation actions and in the OHIP report service;
- `doccreator` in flu billing and INR create;
- `creator` in `BatchBill2Action.add`.

**Keep:** the hidden `curUser` inputs stay (develop keeps them); in normal use the creator is the same value as today.

**Decision defaults:** F7-1: apply develop's #3080 (3e7603b37c) and the `OhipReportGenerationService` part of #3933 (fa24c35117) as hand ports with the same hunks, not `git cherry-pick`. Cite both develop commits in the commit message. `BillingBCSetup2Action` is out of scope.

**Files** (paths under `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/`):
- Modify: `web/ViewInrBillingGeneration2Action.java` and `web/ViewOnInrBillingGeneration2Action.java` (the line `String creator = request.getParameter("curUser");`, which was :113 / :110 before Task 13)
- Modify: `service/OhipReportGenerationService.java` (Javadoc :159-163, `generateReport` :164 and :187, `generateReportLocked` :190-191, :199, :243, :252)
- Modify: `web/ViewGenReport2Action.java` (:79) and `web/ViewGenGroupReport2Action.java` (:100)
- Modify: `web/FluBillingAdd2Action.java` (:215), `web/InrBillingCreate2Action.java` (:105), `web/BatchBill2Action.java` (`add` :344-345, :382, :390)
- Test (existing, under `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/`): `web/ViewInrBillingGeneration2ActionUnitTest`, `web/ViewOnInrBillingGeneration2ActionUnitTest`, `service/OhipReportGenerationServiceDependencyInjectionUnitTest`, `web/ReportActionDependencyInjectionUnitTest`, `web/FluBillingAdd2ActionUnitTest`, `web/InrBillingCreate2ActionUnitTest`, `web/BatchBill2ActionUnitTest`

**Interfaces:**
- Consumes: Task 13's INR constructors and test setup.
- Produces: `public List<FailedProvider> generateReport(LoggedInInfo loggedInInfo, HttpServletRequest request, Mode mode)`, replacing `generateReport(HttpServletRequest, Mode)`.

- [ ] **Step 1: Write the failing tests.**
  - **From #3080** (both INR action tests):
    - `setUp` adds `when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998")`.
    - In `shouldPersistBillingAndDetail_perInrBillingParam` / `shouldPersistClaim_perInrBillingParam`, post `curUser=spoofed` and expect creator "999998".
  - **From #3933:**
    - `OhipReportGenerationServiceDependencyInjectionUnitTest` gets a `LoggedInInfo loggedInInfo` mock returning "999998". All 15 `generateReport(request, …)` calls become `generateReport(loggedInInfo, request, …)` (:130 … :533).
    - In `shouldRequestFreshExtractInstance_perProviderInBatch`, :299 posts `curUser=spoofed`. Add `ArgumentCaptor<BillActivity>`, then `verify(billActivityDao, times(2)).persist(…)`, then creators `containsOnly("999998")`.
    - In `ReportActionDependencyInjectionUnitTest`, :237 and :252-253 become `generateReport(loggedInInfo, request, …)`.
  - **New tests:**
    - In `FluBillingAdd2ActionUnitTest`, `shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsPosted`.
      Setup: `getLoggedInProviderNo()` returns "999998". Post `functionid=101`, `svcCode=G590A`, `providers=123456##999998`, `clinicNo=1`, `appointment_no=0` and `doccreator=spoofed`. `findByServiceCode("G590A")` returns value "12.34".
      Expect: capture the `Billing` passed to `persistFluBilling`; its creator is "999998".
    - In `InrBillingCreate2ActionUnitTest`, `shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsPosted`: post `demoid=1234` and `doccreator=spoofed`. Expect the captured `Command.creator()` to be "999998".
    - In `BatchBill2ActionUnitTest`, `shouldRecordTheSessionProviderAsCreator_whenAddIgnoresThePostedCreator`.
      Setup: POST `demographic_no=41`, `createdate=2026/04/26 10:00:00`, `xml_other1=A007A` and `creator=spoofed`. `find(41,"A007A")` returns an empty list. `loggedInInfo.getLoggedInProviderNo()` returns "999998".
      Expect `action().add()` returns `saved`, and the persisted `BatchBilling` creator is "999998".
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='ViewInrBillingGeneration2ActionUnitTest,ViewOnInrBillingGeneration2ActionUnitTest,OhipReportGenerationServiceDependencyInjectionUnitTest,ReportActionDependencyInjectionUnitTest,FluBillingAdd2ActionUnitTest,InrBillingCreate2ActionUnitTest,BatchBill2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: FAIL. Test compilation fails on the new `generateReport` signature.
- [ ] **Step 3: Implement.**
  - **INR actions.** `String creator = loggedInInfo.getLoggedInProviderNo();`. This is 3e7603b37c's one-line hunk in each file.
  - **`OhipReportGenerationService`.** Run `git fetch origin develop`, then copy the hunks of `git diff 998bbf0d52 origin/develop -- src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipReportGenerationService.java` exactly (for the INR actions, `git show 3e7603b37c`):
    - the Javadoc hunk, with three `@param` lines and develop's `@return` text;
    - the signature;
    - `generateReportLocked(loggedInInfo, request, mode, monthCode, selection, eligible)` and its signature;
    - `String creator = loggedInInfo.getLoggedInProviderNo();` before `int batchOrdinal = 1;`;
    - delete `String curUser = …` (:243);
    - pass `creator` at :252.

    The callers pass their `loggedInInfo` (`ViewGenReport2Action` :64, `ViewGenGroupReport2Action` :67).
  - **r08-only fixes.** These are not on develop and must be forward-merged:
    - `FluBillingAdd2Action:215` uses `loggedInInfo.getLoggedInProviderNo()` (null-checked at :104);
    - `InrBillingCreate2Action:105` does the same;
    - `BatchBill2Action.add` replaces :344-345 with `String creatorProviderNo = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo();`, after the privilege check.
  - `doBatchBill`'s session `user` (:188) is session-derived; leave it.
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command, adding `BatchBillingSubmissionTransactionIntegrationTest,BillingInrCreationServiceUnitTest,MutatorActionGetRejectionContractUnitTest`. Expected: PASS, including the Task 13-15 tests and #7166's `BatchBill2ActionUnitTest` tests.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): record the session provider as bill creator (#7154 F7)"`. The body reads "Hand port of develop 3e7603b37c (#3080) and of the OhipReportGenerationService hunks of fa24c35117 (#3933), with the same content so the forward merge resolves cleanly; flu, INR create and batch add are new here." Commit the files above.

## Part C: remittance advice, MOH reports, OBEC and the fee schedule

### Task 17: RA summary OB/colposcopy codes and accounting numbers (B1, B3)

**Items:** B1 — the RA summary's OB and colposcopy totals are always 0.00: the 16 OB and 6 colposcopy codes reach the `serviceCode in ?2` query as ONE quoted string. B3 — an RA whose HR4 accounting number is "12-3", "12 3" or "-" fails to import ("RA import failed"): the character check passes it to `Integer.parseInt`. **Keep:** several HR1 records with one payment date (now #7166's per-date groups, `RaGroupState`); a blank accounting number stays 0 and "00000123" stays 123; the "all" provider path and `OnRaSummaryTotalsService` are untouched.

**Decision defaults:** B1-1: rows with billing_no <= 0 are left out of the OB/colposcopy billing-number lists.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/OnRaSummaryViewModelAssembler.java` (`OB_CODES`/`COLPOSCOPY_CODES` :46-49, `assemble` :77-78)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingRaReportService.java` (`getRABillingNo4Code` :99-102)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnRaService.java` (`importRAFile` HR4 :272-293, `getRABillingNo4Code` :633-641)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnRaServiceUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingRaReportServiceUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/OnRaSummaryViewModelAssemblerUnitTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/dao/RaDetailDaoIntegrationTest.java` (existing)

**Interfaces:**
- Consumes: nothing new.
- Produces: `public List<String> BillingOnRaService.getRABillingNo4Code(String id, List<String> codes)`; `public List<String> BillingRaReportService.getRABillingNo4Code(String raNo, List<String> codes)`; package-private `static int BillingOnRaService.claimIdFromAccountingNumber(String accountingNumber)`; package-private `static final List<String> OnRaSummaryViewModelAssembler.OB_CODES` / `COLPOSCOPY_CODES`.

- [ ] **Step 1: Write the failing tests** in `BillingOnRaServiceUnitTest`:
  - `shouldPassEachCodeAsItsOwnElement_whenLookingUpBillingNos` — `getRABillingNo4Code("99", List.of("P006A", "P020A"))`; verify `findByRaHeaderNoAndServiceCodes(99, List.of("P006A", "P020A"))`.
  - `shouldReturnNoBillingNos_whenNoCodesAreGiven` — `List.of()` and `null`; both return an empty list; `findByRaHeaderNoAndServiceCodes` never called.
  - `shouldLeaveOutUnlinkedClaims_whenBillingNoIsNotPositive` — rows with billingNo -1, 0, 12; expect exactly `["12"]`.
  - `shouldMapAccountingNumber_toClaimId` (`@ParameterizedTest @MethodSource`) — `"        "`→0, `"00000123"`→123, `"12-3    "`→-1, `"12 3    "`→-1, `"ABC12345"`→-1, `"-       "`→-1, `"-0000123"`→-1, `"１２３     "` (full-width 123)→-1.
  - `shouldImportTheClaimAsUnlinked_whenTheAccountingNumberIsNotAllDigits` — `stubStatefulRaDaos()` (:288); file `h1("20260401","000001000","0")`, `h4("12-3    ")`, `h5()`; no exception; one `RaDetail` with billingNo -1.
  - `shouldLinkTheClaim_whenTheAccountingNumberIsZeroPadded` — same with `h4("00000123")`; one detail with billingNo 123.
  - Update `shouldDedupeBillingNos_whenGetRABillingNo4Code` (:193-207): stub `findByRaHeaderNoAndServiceCodes(99, List.of("A001A"))` and call `getRABillingNo4Code("99", List.of("A001A"))`; same expected `["1001","1002"]`.
  - In `OnRaSummaryViewModelAssemblerUnitTest` (new, `CarlosUnitTestBase` for `IsPropertiesOn`, `@Tag("unit") @Tag("billing")`, mock `BillingRaReportService`):
    - `shouldPassTheObAndColposcopyCodesAsSeparateElements_whenAssemblingASummary` — `assemble("5", "")`; captor on `getRABillingNo4Code(eq("5"), captor)`: first call holds exactly the 16 codes `P006A, P020A, P022A, P028A, P023A, P007A, P009A, P011A, P008B, P018B, E502A, C989A, E409A, E410A, E411A, H001A` in that order, second exactly `A004A, A005A, Z731A, Z666A, Z730A, Z720A`; no element contains `'`.
    - `shouldShowTheObTotal_whenTheReportServiceFindsObClaims` — `getRASummary` answer puts `xml_ob_total` = 12.50 and `xml_co_total` = 3.00 into argument 4 and returns `List.of()`; `getObTotal()` is 12.50 and `getCoTotal()` 3.00 (`isEqualByComparingTo`).
  - In `BillingRaReportServiceUnitTest`: `shouldAddToTheObTotal_whenTheAccountIsInTheObList` — one row shaped like :46 with account "11", amountpay and amountsubmit "30.00"; OB list `["11"]`, CO list `[]`; totals `xml_ob_total` 30.00, `xml_co_total` 0. `shouldDelegateTheCodeList_toTheRemittanceAdviceService` — `getRABillingNo4Code("5", List.of("P006A"))` returns the mocked `["11"]`.
  - In `RaDetailDaoIntegrationTest`: `shouldMatchEveryListedCode_whenServiceCodesAreSeparateElements` — three generated `RaDetail` rows on raHeaderNo 100: P006A/billingNo 11, A004A/12, A001A/13; `hibernateTemplate.flush()` like :81; `findByRaHeaderNoAndServiceCodes(100, List.of("P006A","A004A"))` billing numbers are exactly {11, 12}.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingOnRaServiceUnitTest,BillingRaReportServiceUnitTest,OnRaSummaryViewModelAssemblerUnitTest,RaDetailDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL — compilation (no `getRABillingNo4Code(String, List)`, no `claimIdFromAccountingNumber`, `OB_CODES` private String); the DAO test fails only if the DAO were wrong (it guards the list contract).
- [ ] **Step 3: Implement.**
  - Assembler: `OB_CODES = List.of("P006A", …, "H001A")` and `COLPOSCOPY_CODES = List.of("A004A", …, "Z720A")`, same codes and order as today, without quotes; package-private.
  - `BillingRaReportService.getRABillingNo4Code(String raNo, List<String> codes)` delegates unchanged.
  - `BillingOnRaService.getRABillingNo4Code(String id, List<String> codes)`: null or empty `codes` → `List.of()` with no DAO call (an empty JPQL `in` list is invalid); pass `codes` itself; skip rows with `getBillingNo() <= 0` (B1-1); keep the `HashSet` dedupe. Drop the `Arrays.asList(codes)` at :636 (`Arrays` stays imported for :562).
  - `claimIdFromAccountingNumber(String)`: trim; empty → 0; matches `[0-9]+` (ASCII only; `Integer.parseInt` alone would accept full-width digits) → `Integer.parseInt`; anything else → -1. Javadoc: HR4 accounting number is 8 characters, alphanumeric ([Ministry manual v6.2, p. 95](https://files.ontario.ca/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf#page=95) and [p. 167](https://files.ontario.ca/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf#page=167)); CARLOS writes the claim id zero-padded (`OhipClaimFileService:402`).
  - Replace the `validnum` loop and if/else at :272-293 with `accountno = claimIdFromAccountingNumber(account); account = String.valueOf(accountno);`. HR4 is per record and outside #7166's group bookkeeping (:183-213); HR5's `setBillingNo(Integer.parseInt(account))` (:338) now always gets an integer string.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingOnRaServiceUnitTest,BillingRaReportServiceUnitTest,OnRaSummaryViewModelAssemblerUnitTest,RaDetailDaoIntegrationTest,ViewOnGenRaSummary2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldResetHeaderTotals_whenImportFileContainsMultipleH1Records` (:247), #7166's `shouldSaveDetailsOfEveryGroup_whenTwoH1RecordsShareAPaymentDate` (:315), `shouldResumeFirstGroup_whenAnotherPaymentDateComesBetween` (:335), `shouldSaveNoDetails_whenFileWithRepeatedPaymentDateWasAlreadyImported` (:354), `shouldImportDetails_whenFileEndsWithBlankLineAndSubmittedAmountIsCents` (:626), `shouldAbortImport_whenFileContainsTruncatedRecord` (:658), `shouldCalculateRASummaryTotals_withoutBinaryFloatingPointRounding` (:46), `shouldReturnNonNullResult_byRaHeaderNoAndServiceCodes` (:632), `ViewOnGenRaSummary2ActionUnitTest` :110 and :123.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): RA summary finds OB and colposcopy claims; non-numeric accounting numbers import unlinked (#7154 B1, B3)"` with `OnRaSummaryViewModelAssembler.java`, `BillingRaReportService.java`, `BillingOnRaService.java`, `BillingOnRaServiceUnitTest.java`, `BillingRaReportServiceUnitTest.java`, `OnRaSummaryViewModelAssemblerUnitTest.java`, `RaDetailDaoIntegrationTest.java`.

### Task 18: RA header reuse and renamed-copy refusal (B4)

**Items:** B4 — re-uploading a zero-claim RA adds one more empty header each time, and the same RA uploaded under another name (or stored by the upload servlet as `name-2`) is imported a second time with all its claims. **Keep:** the file-name-and-payment-date key; a re-import of a file whose header holds details writes nothing; #7166's per-payment-date groups; the stored RA file is never overwritten or deleted.

**Decision defaults:** B4-1: a renamed copy matching any HR1 block refuses the whole file (nothing written; the class rollback undoes earlier blocks). The banner is hard-coded English like its neighbours on `onGenRA.jsp`.

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/RaAlreadyImportedException.java`
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnRaService.java` (`importRAFile` group end :183-188, header lookup/persist :226-259, final merge :406-411; new record beside `RaGroupState` :414-417)
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/dao/RaHeaderDao.java` (:38-50), `src/main/java/io/github/carlos_emr/carlos/commn/dao/RaHeaderDaoImpl.java` (after `findByFilenamePaymentDate` :58-63)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OnRaImportService.java` (`ImportOutcome` :49-66, catches :111-121)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/onGenRA.jsp` (new block after :129)
- Modify: `docs/billing-ontario-module.md` (RA paragraph :82-97, §7 table row after :712)
- Test: `BillingOnRaServiceUnitTest.java`, `OnRaImportServiceUnitTest.java` (existing, `ton/service/`); `src/test/java/io/github/carlos_emr/carlos/commn/dao/RaHeaderDaoIntegrationTest.java` (existing); `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPartialResultBannersJspIntegrationTest.java` (existing)

**Interfaces:**
- Consumes: Task 17's `BillingOnRaService` (same file).
- Produces: `List<RaHeader> RaHeaderDao.findCurrentByPaymentDate(String paymentDate)`; `public class RaAlreadyImportedException extends Exception` with `(String storedFilename, String paymentDate, String total)` and getters `getStoredFilename()`, `getPaymentDate()`, `getTotal()`; `OnRaImportService.ImportOutcome.ALREADY_IMPORTED` (`ok()` true); request attributes `raAlreadyImported` (Boolean.TRUE), `raAlreadyImportedFile`, `raAlreadyImportedPaymentDate`, `raAlreadyImportedTotal`.

- [ ] **Step 1: Write the failing tests** in `BillingOnRaServiceUnitTest` (`h1`/`h4`/`h5`/`h7` builders :548-610; "stored" headers below have payable "PAYABLE", records "1", claims "1", status "N" unless stated):
  - `shouldWriteNoDetails_whenAnEarlierHeaderOfTheFileHoldsTheDetails` — `findCurrentByFilenamePaymentDate` returns [header 7 (one detail), header 8 (no details)] in that order; file `h1("20260401","000001000","0")`, `h4("00000001")`, `h5()`; no `RaHeader` and no `RaDetail` persist (today the last id, 8, is empty, so a new header and the detail are written).
  - `shouldReuseTheEmptyHeader_whenTheSameZeroClaimFileIsImportedAgain` — current [header 7, 0 details], `findByFilenamePaymentDate` [header 7]; file `h1("20260401","000001000","0")`, `h7("40","C","00001000","+","PAYMENT")`; no `RaHeader` persist; header 7 merged once with records "0", claims "0", content containing "PAYMENT".
  - `shouldWriteDetailsUnderTheLowestEmptyHeader_whenSeveralEmptyHeadersMatch` — current [header 9, header 7], both empty; `h1`,`h4`,`h5`; no header persist; one detail with raHeaderNo 7.
  - `shouldRefuseTheFile_whenAnotherFileAlreadyHoldsTheSameRemittanceAdvice` — `stubStatefulRaDaos()`; `findCurrentByPaymentDate("20261115")` answers stored header {filename "PA0001.001", total "123.45"} plus this import's persisted headers of that date; import `tempDir/PA0001.001-2` = `h1("20261115","000012345","0")`, `h4("00000001")`, `h5()`; throws `RaAlreadyImportedException` with storedFilename "PA0001.001", paymentDate "20261115", total "123.45".
  - `shouldRefuseTheWholeFile_whenOnlyOneOfItsPaymentDatesWasImportedFromAnotherFile` — same stored header; file holds a 20261101 group (total 000099999) before the 20261115 group; throws.
  - `shouldCompareTheWholeGroup_whenAPaymentDateRepeatsInTheFile` — stored {total "123.45", records "2", claims "2"}; file 20261115 / 20261120 / 20261115 groups (each `h1`,`h4`,`h5`, 20261115 totals 000012345); throws (signature uses the running counts 2/2).
  - `shouldRefuseTheFile_whenTheStoredTotalIsWrittenWithAThousandsSeparator` — stored total "1,234.50", file total "000123450"; throws with total "1234.50".
  - `shouldImportNormally_whenOnlyThePaymentDateMatches` — stored total "999.99"; no throw; one header and one detail persisted.
  - `shouldImportNormally_whenAnOlderHeaderHasNoUsableSignature` — stored headers (OSCAR 19 migrations), each failing one field: total null; total "N/A"; payable null; content null and records null; records "2"; claims null; claims "2"; payable "OTHER PAYEE"; no throw, header and detail persisted.
  - In `OnRaImportServiceUnitTest`: `shouldReportAlreadyImported_whenTheServiceRefusesADuplicate` — pattern of :179; `importRAFile` throws `new RaAlreadyImportedException("PA0001.001","20261115","123.45")`; outcome `ALREADY_IMPORTED`, `ok()` true, the four attributes TRUE / "PA0001.001" / "20261115" / "123.45".
  - In `RaHeaderDaoIntegrationTest.QueryOperations`: `shouldReturnOnlyCurrentHeaders_byPaymentDate` — generated headers status N, S, D on "20261115" and N on "20261201"; `hibernateTemplate.flush()`; `findCurrentByPaymentDate("20261115")` is exactly [N row, S row] in id order.
  - In `BillingOnPartialResultBannersJspIntegrationTest` (own `@Test`s; the parameterized pair asserts an em dash this banner does not have):
    - `shouldShowTheAlreadyImportedBanner_withTheStoredFileNameEncoded` — onGenRA.jsp with `onGenRAModel` = `OnRaViewModel.builder().build()`, `raAlreadyImported` TRUE, file `<img src=x>.001`, date "20261115", total "123.45"; exactly one div mentioning "Remittance advice not imported"; `page.body()` contains `&lt;img src=x&gt;.001`; `html.select("img[src=x]")` empty; text contains "payment date 20261115, total 123.45"; no div mentions "RA import failed"; `table.report-print-table` has 1 match.
    - `shouldLeaveTheAlreadyImportedBannerOut_whenNothingWasRefused` — only `onGenRAModel`; no div mentions "Remittance advice not imported".
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingOnRaServiceUnitTest,OnRaImportServiceUnitTest,RaHeaderDaoIntegrationTest,BillingOnPartialResultBannersJspIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL — compilation (no `findCurrentByPaymentDate`, `RaAlreadyImportedException`, `ALREADY_IMPORTED`); after stubbing, the reuse tests see a new header persisted and the banner test finds no banner.
- [ ] **Step 3: Implement.**
  - Header lookup, replacing :226-259. It runs only for the first HR1 of a payment date; a continued group already returned at :212.
    ```
    headers = raHeaderDao.findCurrentByFilenamePaymentDate(filename, paymentdate)   // ordered by date only
    withDetails = headers whose raDetailDao.findByRaHeaderNo(id) is non-empty
    if (!withDetails.isEmpty())  { raNo = lowest id of withDetails; recFlag = 0; }
    else if (!headers.isEmpty()) { raNo = lowest id of headers;     recFlag = 1; }   // reuse, no persist
    else                         { persist the new header exactly as :243-257; recFlag = 1; }
    ```
  - Signature: `private record RaSignature(String paymentDate, String payable, String total, int records, int claims)` in a `LinkedHashMap<String, RaSignature>` by payment date. At both group ends — beside the merge at :183-188 (before :191 re-reads `payable`/`total`) and at :406-409 — when `recFlag == 1`, put `(paymentdate, payable, total, count, tCount)`; on a repeated date keep the first `payable` and take the new total and counts (what `mergeRaHeaderSummary` stores last).
  - Check once, after the final merge and before `return true` (:411): for each signature, each `findCurrentByPaymentDate(date)` header with `!filename.equals(h.getFilename())` matches only if ALL hold: payable non-null and `trim()` equal; total non-null, commas removed, trimmed, parses as `BigDecimal` and `compareTo(new BigDecimal(signature.total())) == 0` (a parse failure on either side is no match; no string fallback); records non-null and trimmed equal to `String.valueOf(records)`; claims likewise. `content` is never read. On a match throw `new RaAlreadyImportedException(h.getFilename(), date, signature.total())`; `rollbackFor = Exception.class` (:84) undoes the whole file.
  - `RaAlreadyImportedException`: CARLOS header, `serialVersionUID`, message "Remittance advice already imported from another file" (no file names, no PHI).
  - DAO: `select h from RaHeader h where h.paymentDate = ?1 and h.status <> ?2 order by h.id`, `?2` = "D".
  - `OnRaImportService`: `catch (RaAlreadyImportedException e)` before `catch (Exception)` (:116); set the four attributes; INFO "RA file {} was not imported: the same remittance advice was already imported from {}" with `LogSafe.sanitize` on both names; return `ALREADY_IMPORTED`. `ViewGenRa2Action` is unchanged: `ok()` true means no "RA import failed" banner.
  - `onGenRA.jsp` after :129: `<c:if test="${raAlreadyImported}">` `<div class="alert alert-warning" role="alert">Remittance advice not imported: CARLOS already has this remittance advice (payment date X, total Y) from the file Z. Nothing was changed.</div>` with X/Y/Z as `<carlos:encode value="${raAlreadyImportedPaymentDate}"/>`, `…Total`, `…File`. Hard-coded English (B4-1), with a JSP comment like :118-121.
  - Docs: append to the RA paragraph: a re-import under a known name reuses its header, even an empty one; a copy under another name is recognised by payment date, payee, total, claim and record counts and refused with the banner; nothing is written. §7 row `RaAlreadyImportedException | Exception | Renamed copy of an imported RA; rolls the import back`.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingOnRaServiceUnitTest,OnRaImportServiceUnitTest,RaHeaderDaoIntegrationTest,BillingOnPartialResultBannersJspIntegrationTest,DocumentUploadServletUnitTest,ViewOnGenRaSummary2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldResetHeaderTotals_whenImportFileContainsMultipleH1Records` (:247), #7166's :315, :335 and :354 tests, `shouldReturnFalse_whenImportRAFileThrows` (:179), `shouldFindCurrentHeaders_byFilenameAndPaymentDate` (:82), both parameterized banner tests (:106, :126), `DocumentUploadServletUnitTest` :158, :177 and `shouldShowTheInboxCopyWarning_onTheRaPage` (:393). Manual: `scripts/billing-on-ra-import-playwright-checks.js` still re-uploads identical bytes (same name, same key).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): reuse an empty RA header and refuse a renamed copy of an imported RA (#7154 B4)"` with `RaAlreadyImportedException.java`, `BillingOnRaService.java`, `RaHeaderDao.java`, `RaHeaderDaoImpl.java`, `OnRaImportService.java`, `onGenRA.jsp`, `docs/billing-ontario-module.md`, `BillingOnRaServiceUnitTest.java`, `OnRaImportServiceUnitTest.java`, `RaHeaderDaoIntegrationTest.java`, `BillingOnPartialResultBannersJspIntegrationTest.java`.

### Task 19: MOH report upload stores without overwriting (B7)

**Items:** B7 — uploading a billing report (E/F/B/X/R/L) overwrites any file of the same name in DOCUMENT_DIR (which also holds patient documents and stored RA files) and in the MOH inbox, and writes both before checking the prefix or the inbox setting. **Keep:** a byte-identical re-upload keeps its name (browser check `scripts/gap-billing-moh-return-files-playwright-checks.js:125`); the filename (inbox/archive) branch :139-155 is untouched; the upload branch stays POST-only; `DocumentUploadServlet` behaviour and tests are unchanged.

**Decision defaults:** B7-1: no extra notice when the upload is stored under a numbered name (`name-2`).

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/MohFileStore.java`
- Modify: `src/main/java/io/github/carlos_emr/DocumentUploadServlet.java` (constants :99-113, `InboxCopy` :141-149, `copyToInbox` :331-358, `storeWithoutOverwriting` :394-408, `storeUnderName` :420-431, `numberedName` :439-447)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingDocumentErrorReportUpload2Action.java` (`execute` upload branch :117-138, `saveFile` :191-193, `saveFileDetailed` :195-273, `SaveReportFileResult` :457-465)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingEAreport.jsp` (comment :23-34, new row after :65)
- Modify: `docs/billing-ontario-module.md` (after the RA paragraph; package map :113-118)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/MohFileStoreUnitTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingDocumentErrorReportUpload2ActionUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPartialResultBannersJspIntegrationTest.java` (existing)

**Interfaces:**
- Consumes: nothing new.
- Produces: `public final class MohFileStore` with `public static final int MAX_STORED_NAME_LENGTH = 30`, `public enum InboxCopy { COPIED, NAME_TAKEN, FAILED }`, `public static String storeWithoutOverwriting(Path source, String requestedName, File directory) throws IOException`, `public static InboxCopy copyToInbox(Path source, String storedName, File inboxDirectory)`, `public static String numberedName(String name, int number)`; request attribute `reportInboxNameTaken` (the stored name).

- [ ] **Step 1: Write the failing tests.** `MohFileStoreUnitTest` (plain, `@Tag("unit") @Tag("billing")`, `@TempDir`):
  - `shouldStoreUnderNumberedName_whenTheDirectoryHoldsADifferentFile` — dir holds `X1234.001` = "old"; storing "new" returns "X1234.001-2"; `X1234.001` still "old".
  - `shouldKeepTheName_whenTheDirectoryHoldsTheSameBytes` — returns "X1234.001"; the dir holds one file.
  - `shouldReportCopied_whenTheInboxNameIsFree` / `shouldReportNameTaken_whenTheInboxHoldsADifferentFile` — COPIED with the bytes copied / NAME_TAKEN with the inbox file unchanged.
  - `shouldReportFailed_whenTheInboxIsNotADirectory` — `inboxDirectory` is a regular file; FAILED.
  - `shouldKeepNumberedName_withinTheStoredFileNameWidth` — `numberedName(<30-char name>, 12)` has length 30 and ends "-12".
  - In `BillingDocumentErrorReportUpload2ActionUnitTest` (fixture: `tempDir/documents` and `tempDir/inbox`; mocked `CarlosProperties` DOCUMENT_DIR / ONEDT_INBOX; upload at `tempDir/upload.tmp` via `setFile1`/`setFile1FileName`; privilege granted; POST; `xRecord(mailFile)` = 60-char X line, char 2 = '2', `mailFile` at 8-20):
    - `shouldStoreUnderNumberedName_whenDocumentDirHoldsADifferentFileWithTheUploadedName` — documents hold `X1234.001` = "old bytes"; upload `xRecord("NEWFILE00001")` as X1234.001; SUCCESS; `X1234.001` still "old bytes"; `X1234.001-2` and inbox `X1234.001-2` hold the upload; `messages` has an entry containing "NEWFILE00001".
    - `shouldReuseTheName_whenTheSameReportIsUploadedAgain` — both folders already hold the same bytes as X1234.001; SUCCESS; no `X1234.001-2` in either folder; `reportInboxNameTaken` null.
    - `shouldWarnAndStillShowReport_whenTheInboxHoldsADifferentFileUnderTheStoredName` — inbox holds `X1234.001` = "other"; SUCCESS; `reportInboxNameTaken` = "X1234.001"; inbox file still "other".
    - `shouldRefuseOutsideUseReport_whenTheInboxHoldsADifferentFileUnderTheStoredName` — L1234.001, inbox holds a different `L1234.001`; ERROR (not "outside"); action error "This outside use report was not opened: the MOH inbox already holds a different file named L1234.001. Nothing was overwritten."
    - `shouldWriteNothing_whenTheUploadedNameHasAnUnsupportedPrefix` — Q1234.001; `spy` with `getText("errors.incorrectFileFormat")` → "The File format is incorrect! Report cannot be generated."; ERROR with that error; both folders empty.
    - `shouldWriteNothing_whenTheInboxIsNotConfigured` — ONEDT_INBOX null; ERROR "MOH report directory is not configured."; documents folder empty.
    - `shouldShowFileAccessError_whenTheInboxCopyFails` — `mockStatic(MohFileStore.class, CALLS_REAL_METHODS)` with `copyToInbox` → FAILED; ERROR "MOH report file could not be read."
  - In `BillingOnPartialResultBannersJspIntegrationTest` (add `PAGES + "billingEAreport.jsp"` to the builder list :57-60): `shouldEncodeTheStoredName_whenTheInboxAlreadyHeldADifferentReport` — `ReportName` "Claim File Rejection Report", `reportInboxNameTaken` `<img src=x>X1234.001`; body contains `&lt;img src=x&gt;X1234.001`; no `img[src=x]`; text contains "This report was not copied to the MOH inbox". `shouldLeaveTheInboxWarningOut_whenTheReportReachedTheInbox` — no attribute; that text is absent.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='MohFileStoreUnitTest,BillingDocumentErrorReportUpload2ActionUnitTest,BillingOnPartialResultBannersJspIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL — `MohFileStore` does not exist; with it stubbed, the action overwrites (`X1234.001` becomes the upload), returns "outside" for L, writes Q and the unconfigured-inbox upload, and the page has no warning row.
- [ ] **Step 3: Implement.**
  - Move the store helpers into `MohFileStore` (static noun class, private constructor, CARLOS header) with ONE `ReentrantLock` and `MAX_NUMBERED_NAMES = 999`. `copyToInbox` takes the lock for the store only, logs NAME_TAKEN (warn) and FAILED (error) as :346-357 do, with `LogSafe`.
  - `DocumentUploadServlet`: keep package-private `storeWithoutOverwriting` and `numberedName` delegating, and `MAX_STORED_NAME_LENGTH = MohFileStore.MAX_STORED_NAME_LENGTH`, so `DocumentUploadServletUnitTest` (:418, :439-444) is unchanged. Its private `copyToInbox(Path, String, String)` keeps the blank-inbox check (:332-335) then returns `MohFileStore.copyToInbox(spool, storedName, new File(inboxFolder))`. Delete the servlet's lock, `InboxCopy`, `storeUnderName`.
  - Action, upload branch: (1) prefix of `FilenameUtils.getName(file1FileName)` in "EFBXRL", case-sensitive like `getData` (:339-375), else `addActionError(getText("errors.incorrectFileFormat"))`, ERROR; (2) `saveFileDetailed` checks DOCUMENT_DIR (:202-214) and ONEDT_INBOX (:237-250, moved up) before any write; (3) `requestedName = validatePath(fileName, placeDir).getName()`; (4) `MohFileStore.storeWithoutOverwriting(file.toPath(), requestedName, placeDir)`; (5) `copyToInbox(file.toPath(), storedName, inboxDirFile)`, FAILED → `FILE_ACCESS_ERROR_MESSAGE`.
  - `SaveReportFileResult` gains `String storedName` and `MohFileStore.InboxCopy inboxCopy`. In `execute`: NAME_TAKEN for an `L` name → the action error above, ERROR (the `billingLreport` chain reads the inbox by name and would show the other file); NAME_TAKEN otherwise → `reportInboxNameTaken = storedName`; then `getData(loggedInInfo, storedName, "DOCUMENT_DIR", request)` and the outside/success choice by `storedName`. Remove `FileOutputStream` and `FileUtils.copyFile`. `saveFile` stays, routed through the new `saveFileDetailed`.
  - `billingEAreport.jsp` after :65: `<c:if test="${not empty reportInboxNameTaken}">` table row "This report was not copied to the MOH inbox: the inbox already holds a different file named <carlos:encode value="${reportInboxNameTaken}"/>." Hard-coded English like the page; add the attribute to the comment's parameter list.
  - Docs: sentence after the RA paragraph: "The billing report upload stores the same way (`MohFileStore`, shared with `DocumentUploadServlet`): an unsupported prefix or a missing folder writes nothing, and an inbox name holding a different file is reported, never overwritten." Package-map lines for `MohFileStore.java`.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='MohFileStoreUnitTest,BillingDocumentErrorReportUpload2ActionUnitTest,BillingOnPartialResultBannersJspIntegrationTest,DocumentUploadServletUnitTest,MutatorActionGetRejectionContractUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldRejectUploadBranch_whenRequestIsGet` (:200), `shouldAllowReadOnlyOutsideReport_whenFilenameRequestIsGet` (:245), `shouldShowImportError_whenClaimsErrorReportImportFails` (:317), `shouldNotApplyObecOutputSpec_whenRReportParseVerdictIsFalse` (:348), `DocumentUploadServletUnitTest` :158, :177, :275, :303, :404, :436.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): MOH report upload stores without overwriting and checks before writing (#7154 B7)"` with `MohFileStore.java`, `DocumentUploadServlet.java`, `BillingDocumentErrorReportUpload2Action.java`, `billingEAreport.jsp`, `docs/billing-ontario-module.md`, `MohFileStoreUnitTest.java`, `BillingDocumentErrorReportUpload2ActionUnitTest.java`, `BillingOnPartialResultBannersJspIntegrationTest.java`.

### Task 20: OBEC system-information and unauthorized-user codes (E2)

**Items:** E2 — OBEC response codes 90-99 (health card validation system information) mark the chart's version code invalid, and one 9A-9M code (unauthorized validation user) makes the parser refuse the whole file. **Keep:** 50-59 are still skipped with "does not require an update"; any other non-numeric code ("XX") still refuses the file in the parser (E1, #7159) and gets the "unparseable response code" reason in the apply service.

**Decision defaults:** E2-1: skip 90-99 (and 9A-9M) only; no whitelist.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingObecOutputApplyService.java` (`applyOutputSpec` :105-122)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingEdtObecOutputSpecificationParser.java` (`init` :116-120)
- Modify: `docs/billing-ontario-module.md` (§7 row :671)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingObecOutputApplyServiceUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingEdtObecOutputSpecificationParserUnitTest.java` (existing)

**Interfaces:**
- Consumes: nothing new.
- Produces: no signature change; two new skip-reason texts.

- [ ] **Step 1: Write the failing tests** in `BillingObecOutputApplyServiceUnitTest` (`record(hin, ver, code)` :89):
  - `shouldLeaveTheChartUnchangedAndSaySo_whenResponseCodeIsSystemInformation` (`@ValueSource(strings = {"90","95","99"})`) — one record ("1234567890","AB",code); applied 0, skipped 1, reasons exactly `["Skipped row 1: response code " + code + " is health card validation system information, not a verdict on the card; the chart was not changed"]`; `searchByHealthCard`, `updateDemographic` and `batchEligibilityDao` never called.
  - `shouldLeaveTheChartUnchangedAndSaySo_whenResponseCodeIsUnauthorizedUser` (`{"9A","9M"}`) — reasons exactly `["Skipped row 1: response code " + code + " means this account is not authorized for health card validation; the chart was not changed"]`; same `never()`s.
  - `shouldKeepTheUnparseableReason_whenResponseCodeIsOutsideTheUnauthorizedRange` (`{"9N","9a"}`) — reason "Skipped row 1: unparseable response code 9N" (resp. 9a).
  - In `BillingEdtObecOutputSpecificationParserUnitTest`: `shouldKeepTheRecord_whenResponseCodeIsAnUnauthorizedUserCode` — `fixedWidthLine("1234567890","AB","9C","20261231","Second")` (:176), `searchByHealthCard` → `List.of()`; `verdict` true, one record with response code "9C", `verifyNoInteractions(batchEligibilityDao)`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingObecOutputApplyServiceUnitTest,BillingEdtObecOutputSpecificationParserUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL — 90-99 reach `searchByHealthCard`; 9A/9M get the "unparseable" reason; the parser sets verdict false for "9C".
- [ ] **Step 3: Implement.**
  - Apply service: before the range test at :122, `if (responseCodeNum >= 90 && responseCodeNum <= 99)` → `skippedCount++`, the system-information reason, `continue`.
  - In the `NumberFormatException` branch (:107-119): if `safeValue(responseCode)` matches `9[A-M]` (precompiled `Pattern`, case-sensitive) → `skippedCount++`, the unauthorized reason, no warn log, `continue`; otherwise the existing log and reason. Reasons carry only the row label and the code (no HIN).
  - Parser :116: call `batchEligibilityDao.find(Integer.parseInt(obecResponse))` only when `obecResponse` does not match `9[A-M]`; such a record is kept with no MOH text. Other non-numeric codes still throw into :150 (E1 unchanged).
  - Docs :671 cell: "Applies parsed OBEC output records to charts; skips 50-59 (no update needed), 90-99 (system information) and 9A-9M (unauthorized user) with a reason".
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingObecOutputApplyServiceUnitTest,BillingEdtObecOutputSpecificationParserUnitTest,BillingDocumentErrorReportUpload2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldSkipUnparseableResponseCode_andContinueLoop` (:102), `shouldSkipResponseCodeInPassThroughRange_whenResponseCodeIs50To59` (:133), `shouldFlipVerToInvalidMarker_andAppendAlertReasonWhenVersionsMatch` (:202), `shouldNotExposeRawHinInSkipReasons_forSecurityContract` (:259), `shouldSetVerdictFalse_whenResponseCodeIsNotNumeric` (:129), `shouldClearPreviouslyParsedRows_whenLaterRecordLayoutIsMalformed` (:150).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): OBEC system-information and unauthorized-user codes leave the chart unchanged (#7154 E2)"` with `BillingObecOutputApplyService.java`, `BillingEdtObecOutputSpecificationParser.java`, `docs/billing-ontario-module.md`, `BillingObecOutputApplyServiceUnitTest.java`, `BillingEdtObecOutputSpecificationParserUnitTest.java`.

### Task 21: OBEC report end date across February (E3)

**Items:** E3 — the OBEC report's end date stops at 28 February of a common year when the range crosses it (e.g. 2026-01-31 + 56 days gives 2026-2-28 instead of 2026-3-28), so the file covers up to 84 fewer days than asked. **Keep:** the unpadded `year-month-day` output; the 3-argument `NextDay` (:308) and `Obec2Action` unchanged.

**Decision defaults:** E3-1: leave the dead copy in `src/main/java/io/github/carlos_emr/carlos/PMmodule/utility/DateUtils.java` unchanged.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/util/DateUtils.java` (`NextDay(int,int,int,int)` :428-570)
- Test: `src/test/java/io/github/carlos_emr/carlos/util/DateUtilsNextDayUnitTest.java` (new)

**Interfaces:**
- Consumes: nothing new.
- Produces: no signature change (`public String NextDay(int day, int month, int year, int numDays)`, instance method).

- [ ] **Step 1: Write the failing tests** in `DateUtilsNextDayUnitTest` (plain, `@Tag("unit")`, CARLOS header, like `DateUtilsDayDifferenceUnitTest`; `new DateUtils()` as `Obec2Action:94` does):
  - `shouldReachMarch28_whenAdding56DaysToJanuary31InACommonYear` — (31,1,2026,56) → "2026-3-28".
  - `shouldLeaveFebruary_whenAdding28DaysToFebruary28InACommonYear` — (28,2,2026,28) → "2026-3-28".
  - `shouldCrossALeapDay_whenAdding56DaysToJanuary31InALeapYear` — (31,1,2028,56) → "2028-3-27".
  - `shouldRollIntoNextYear_whenAddingDaysToLateDecember` — (20,12,2026,15) → "2027-1-4".
  - `shouldReturnTheStartDate_whenNumberOfDaysIsNotPositive` — (15,6,2026,0) and (15,6,2026,-5) → "2026-6-15".
  - `shouldMatchCalendarArithmetic_forEveryStartDateAndUpToNinetyDays` — every start date 2026-01-01..2028-12-31 × numDays 1..90 equals `LocalDate.plusDays` formatted `getYear() + "-" + getMonthValue() + "-" + getDayOfMonth()`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='DateUtilsNextDayUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL in the first three and the loop (they get "2026-2-28", "2026-2-28", and wrong 28-Feb results).
- [ ] **Step 3: Implement.** Replace the body: `LocalDate end = LocalDate.of(year, month, day).plusDays(Math.max(0, numDays));` and return the unpadded `y-M-d` string as above. `java.time.LocalDate` is already imported (:36). Invalid day/month now throws `DateTimeException`; `Obec2Action` builds its parts from `LocalDate.parse` (:117-121), so that is unreachable.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='DateUtilsNextDayUnitTest,DateUtilsDayDifferenceUnitTest,Obec2ActionMethodGuardUnitTest,ObecData*UnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldCreateReport_whenBeginDateIsPosted` (:141).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): OBEC report end date crosses February correctly (#7154 E3)"` with `DateUtils.java`, `DateUtilsNextDayUnitTest.java`.

### Task 22: Fee schedule same-date corrections and terminations (D3)

**Items:** D3 — a Ministry fee schedule line with the same effective date as the stored row is silently skipped even when its fee or termination date changed, so terminated codes (1186 of 7534 lines of the 2026-11 master, e.g. A765 terminated 20260400) stay billable; and re-uploading a future-dated file inserts a second row with the same future date. **Keep:** re-uploading the same file proposes nothing (00d5ad70c4); an unchanged fee is left out under "Show codes with changed fees"; percentage premiums are never priced; settings carry forward on a new row.

**Decision defaults:** D3-1: termination-only rows are listed under "changed fees", "new codes" and "force". D3-2: the future-dated duplicate row is fixed in this task.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/FeeScheduleImportService.java` (`applyAll` :108-117, `applySelected` :121-130, `compareBillingCode` :154-198, `persistBillingCode` :229-266, `parseLine` :281-310, `FeeScheduleLine` :340-359)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/dto/FeeScheduleAppliedChange.java` (record :35, `toViewMap` :43)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/ScheduleOfBenefitsUpload.jsp` (result item :229)
- Modify: `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties` (after `sobUpload.valueUpdatedTo`: en :10026, es :7382, fr :10370, pl :9915, pt_BR :8362)
- Modify: `docs/billing-ontario-module.md` (bullet after :559)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/FeeScheduleImportServiceUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/ScheduleOfBenefitsUpdate2ActionUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/commn/dao/BillingServiceDaoIntegrationTest.java` (existing)

**Interfaces:**
- Consumes: nothing new.
- Produces: `record FeeScheduleAppliedChange(String code, BigDecimal value, String terminationDate)` plus a 2-argument constructor `(code, value)` (terminationDate null); `toViewMap()` key `terminationDate` (ISO or null); i18n key `oscar.billing.CA.ON.billingON.sobUpload.terminatesOn`; `FeeScheduleLine` gains `serviceDate` and `terminationIso` (ISO strings).

- [ ] **Step 1: Write the failing tests** in `FeeScheduleImportServiceUnitTest` (clock 2026-04-28 UTC; add `datedLine(code, effective, termination, gpFee)`; rows `row(id, date, value, termination)` with dates from `BillingDates.serviceDate("…")`; request `(addNew, addChanged, force, null, null)` written N/C/F):
  - `shouldProposeNoChange_whenTheSameFileIsUploadedAgain` — `findMostRecentByServiceCode("A001A")` and `findByServiceCodeAndDate("A001A", 2026-04-28)` return row 2026-04-28 / "1.01" / 9999-12-31; line A001 20260428 99999999 `00000010050`; request N+C+F; no change.
  - `shouldNotProposeASecondRow_whenAFutureDatedFileIsUploadedAgain` — current 2026-04-01 / "1.01"; `findByServiceCodeAndDate(…, 2027-04-01)` returns 2027-04-01 / "2.00"; line 20270401 99999999 `00000020000`; request N+C; no change.
  - `shouldLeaveOutAnUnchangedFee_whenShowingOnlyChangedFees` — current 2026-04-01 / "1.01"; line 20260428 `00000010050`; C; no change. `shouldProposeAForcedRewrite_whenOnlyForceIsChosen` — same with F; one change, old 1.01, new 1.01, diff 0.00.
  - `shouldProposeTermination_whenTheFileEndsACodeWithTheSameEffectiveDate` (`@ParameterizedTest`, requests N, C, F) — row A765A 2025-06-01 / "16.55" / null from both lookups; line A765 20250601 20260400 `00000165500`; one change: terminationDate "20260400", oldPrice 16.55, diff 0.00.
  - `shouldProposeTermination_whenTheCurrentRowHasAnEarlierDate` — current 2024-04-01 / "16.55" / null, no same-date row; same line; C; one change, diff 0.00, terminationDate "20260400".
  - `shouldProposeCorrection_whenTheSameEffectiveDateCarriesANewFee` — row 2026-04-28 / "1.01" from both lookups; line 20260428 `00000020000`; C → old 1.01, new 2.00, diff 0.99; N alone → no change.
  - `shouldFindTheSameDateRow_throughTheCurrentRowWhenTheDateLookupIsEmpty` — current 2026-04-28 / "1.01", `findByServiceCodeAndDate` unstubbed; line 20260428 `00000010050`; F; no change.
  - `shouldReportALineError_whenTheTerminationDateIsNotADate` — line A001 20260428 20261301; one validation error line 1, field "line"; no change.
  - `shouldUpdateTheStoredRowInPlace_whenTheAppliedChangeHasTheSameEffectiveDate` — same-date row id 4 2025-06-01 / "16.55"; `applySelected("A765A|16.55|20250601|20260400|Desc")`; `merge(row 4)`, never `persist`; `formatIsoDate(row.getTerminationDate())` "2026-04-01"; applied view map `terminationDate` "2026-04-01".
  - `shouldUpdateTheNewestRow_whenTwoRowsShareTheEffectiveDate` — same-date rows id 5 and 9 ("1.01"); `applySelected("A001A|2.00|20260428|99999999|Minor")`; row 9 merged with "2.00", row 5 untouched, no persist; applied `terminationDate` null.
  - `shouldWriteTerminationOntoCurrentRow_whenOnlyTheTerminationChanges` — current id 3 2024-04-01 / "16.55", no same-date row; `applySelected("A765A|16.55|20250601|20260400|Desc")`; `merge(row 3)` with termination 2026-04-01, no persist.
  - `shouldInsertANewRow_whenTheSamePriceStartsWithoutATermination` — same current; `"A765A|16.55|20250601|99999999|Desc"`; one `persist`, no merge.
  - Review Focus `shouldWriteOneRow_whenTheSameAppliedChangeIsPostedTwice` — current id 3 2024-04-01 / "16.55"; `applySelected("A765A|17.00|20250601|99999999|Desc")` persists one row (capture it and give it id 10); then stub `findByServiceCodeAndDate("A765A", 2025-06-01)` to return that row and call `applySelected` again with the same string. The second call merges row 10 with "17.00" and persists nothing: `persist` `times(1)` over both calls.
  - In `ScheduleOfBenefitsUpdate2ActionUnitTest`: `shouldExposeTheTerminationDate_whenAnAppliedChangeEndsACode` — like :145 but `applySelected` returns `new FeeScheduleApplyResult(List.of(new FeeScheduleAppliedChange("A765A", new BigDecimal("16.55"), "2026-04-01")), List.of())`; request attribute `changes` has one map with `terminationDate` "2026-04-01".
  - In `BillingServiceDaoIntegrationTest.FindByServiceCodeAndDate` (:727): `shouldFindTheRow_byServiceCodeAndAFutureDate` — `createBillingService("A765A","20270401")` and `("A765A","20260401")` persisted, `hibernateTemplate.flush()`; the query for 2027-04-01 returns exactly the 2027 row.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='FeeScheduleImportServiceUnitTest,ScheduleOfBenefitsUpdate2ActionUnitTest,BillingServiceDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL — compilation (3-argument `FeeScheduleAppliedChange`); then the future-dated, termination and correction tests (skipped or duplicated today) and the apply tests (always `persist`).
- [ ] **Step 3: Implement.**
  - `parseLine`: inside the existing try, `serviceDate = BillingDates.ohipEffectiveDate(effective, LocalDate.now(clock))` and `terminationIso = OhipScheduleDates.terminationDate(termination)`; a bad date lands in the existing catch as a "line" error.
  - `sameDateRow(code, isoDate, current)`: the `findByServiceCodeAndDate(code, BillingDates.serviceDate(isoDate))` row with the greatest `getId()`; else `current` when `BillingDates.formatIsoDate(current.getBillingserviceDate())` equals `isoDate`; else null. `storedTermination(row)` = "9999-12-31" when null, else `formatIsoDate`.
  - `compareBillingCode`, with `sameDate = sameDateRow(…, line.serviceDate(), existing)` and `reference = sameDate != null ? sameDate : existing`:
    ```
    reference == null            -> today's new-code filters (:163-166)
    isPercentageCode(reference)  -> null
    oldPrice from reference (malformed -> null, as :178-181)
    feeChanged        = oldPrice.compareTo(fee) != 0
    terminationChanged = !feeChanged && (sameDate != null ? !terminationIso.equals(storedTermination(sameDate))
                                                          : terminationIso.compareTo(storedTermination(existing)) < 0)
    listed = terminationChanged ? (N || C || F)        // D3-1
           : feeChanged         ? (C || F)
           : sameDate == null && F && !C               // today's forced rewrite
    ```
    Remove the :186-188 same-date skip (covered by `sameDate`). Description from `reference`; `newCode = reference == null`.
  - `persistBillingCode` returns the `FeeScheduleAppliedChange` or null: percentage guard first (on `current` and on the same-date row); same-date row → set value and termination, `merge`, description unchanged; else `current` with `BillingMoney.amountOrZeroLegacyBigDecimal(current.getValue()).compareTo(value) == 0` and `termDate.compareTo(storedTermination(current)) < 0` → set termination, `merge`; else insert as today. Applied terminationDate = `termDate` unless "9999-12-31" (then null). `applyAll`/`applySelected` add the returned change when non-null.
  - JSP :229: after the value add `<c:if test="${not empty h.terminationDate}"> <fmt:message key="oscar.billing.CA.ON.billingON.sobUpload.terminatesOn"/> <carlos:encode value='${h.terminationDate}' context='html'/></c:if>`. No render test (the page uses Struts tags).
  - `terminatesOn`: en "terminates on"; es "termina el"; fr "prend fin le"; pl "wygasa dnia"; pt_BR "termina em".
  - Docs bullet: terminations are written onto the stored row; a same-date change updates that row (newest id); re-uploading the same or a future-dated file proposes nothing.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='FeeScheduleImportServiceUnitTest,ScheduleOfBenefitsUpdate2ActionUnitTest,ScheduleOfBenefitsActionsUnitTest,BillingServiceDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1 && bash scripts/check-i18n-properties.sh` Expected: PASS, including `shouldPreviewChangedCode_withStoredDecimalHalfUpRounding` (:87), `shouldPreviewExistingCode_withMissingStoredServiceDate` (:133), `shouldPersistSelectedChanges_withNormalizedDates` (:166), `shouldLeavePercentagePremiumOutOfThePreview_whenTheFileListsItsPlaceholderPrice` (:190), `shouldWriteNoRowForAPercentagePremium_whenOneIsPostedBackByHand` (:203), `shouldCarryTheCodeSettingsForward_whenANewPriceIsApplied` (:215), `shouldApplySelected_whenChangesParamProvidedAndForceUpdateFalse` (:145).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): fee schedule import applies same-date corrections and terminations (#7154 D3)"` with `FeeScheduleImportService.java`, `FeeScheduleAppliedChange.java`, `ScheduleOfBenefitsUpload.jsp`, the five `oscarResources_*.properties`, `docs/billing-ontario-module.md`, `FeeScheduleImportServiceUnitTest.java`, `ScheduleOfBenefitsUpdate2ActionUnitTest.java`, `BillingServiceDaoIntegrationTest.java`.

### Task 23: Schedule of Benefits §4.11 B/C exception fees (D2)

**Items:** D2 — for codes the Schedule of Benefits prices separately with suffix B or C (§4.11 exceptions: J and X codes, E450/E451, G176…), the fee schedule import proposes the operator's flat assistant/anaesthetist value (e.g. J102B 5.00) instead of the file's fee (J102B 26.00, J102C 28.50). §4.11 of the technical specification lists the B/C codes exempt from the rule that a B or C claim counts time units ("number of services must be greater than '01'"): their B and C are flat technical and professional fees, which is why they need the file's own amounts. **Keep:** ordinary codes (e.g. R441) still take the operator's flat B/C values; the A row rule `firstNonZero(gp, specialist, assistantComp)` is unchanged.

**Decision defaults:** D2-1: empirical mapping, B ← `substring(31,42)` (`assistantCompFee`, positions 32-42) and C ← `substring(64,75)` (`nonAnaesthetistFee`, positions 65-75); Step 0 is a gate. D2-2: own-fee B/C rows are proposed even when the flat-fee boxes are unticked.

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/FeeCodeSuffixExceptions.java`
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/FeeScheduleImportService.java` (`previewLine` :132-152, as left by Task 22)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/ScheduleOfBenefitsUpload.jsp` (hint after :153, inside the div ending :154)
- Modify: `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties` (after the later of `updateAssistantFees`/`updateAnaesthetistFees`: en :10004, es :7360, fr :10348, pl :9893, pt_BR :8340; +1 after Task 22 where that key sits above)
- Modify: `docs/billing-ontario-module.md` (bullet after Task 22's; package map :113-118)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/FeeCodeSuffixExceptionsUnitTest.java` (new); `FeeScheduleImportServiceUnitTest.java` (existing)

**Interfaces:**
- Consumes: Task 22's `FeeScheduleLine` and `compareBillingCode`.
- Produces: `public final class FeeCodeSuffixExceptions` with `public static boolean hasOwnFee(String feeCode, char suffix)`; i18n key `oscar.billing.CA.ON.billingON.sobUpload.ownFeeCodesNote`.

- [ ] **Step 0: Layout gate.** Try once to fetch "OHIP Physician Fee Schedule Master Record Layout" from https://wayback.archive-it.org/16312/20220505184900/https://health.gov.on.ca/en/pro/programs/ohip/sob/schedule_master/fsm_layout.pdf. Obtained and it names positions 32-42 / 65-75 as something other than the technical (B) and professional (C) fee → STOP and report. Not obtained → continue and record the empirical basis in the docs bullet.
- [ ] **Step 1: Write the failing tests.** `FeeCodeSuffixExceptionsUnitTest` (plain, `@Tag("unit") @Tag("billing")`), `shouldMatchSpecException_forCodeAndSuffix` (`@CsvSource`): J100 B true; J399 C true; J400 B false; J400 C true; J489 B false; J489 C true; J490 B true; J894 C false; X001 B true; X001 A false; G176 C false; P015 C true; Y700 B false; A001 B false; R441 B false; J10A B false; plus `null` code → false.
  - In `FeeScheduleImportServiceUnitTest` (add `feeLine(code, gp, assistantComp, specialist, anaesthetist, nonAnaesthetist)`, 11-digit fields, 4 implied decimals; `findMostRecentByServiceCode` empty):
    - `shouldTakeTechnicalAndProfessionalFeesFromTheFile_forASuffixExceptionCode` — J102: gp 0, asst `00000260000`, spec 0, anaes = non-anaes `00000285000`; request `(true,false,false, 5.00, 7.00)`; changes exactly J102A 26.00, J102B 26.00, J102C 28.50; none at 5.00 or 7.00.
    - `shouldKeepTheOperatorsFlatValue_forAnOrdinaryAssistantCode` — R441: gp `00006811500`, asst `00001032800`, anaes = non-anaes `00001276800`; flats 12.00 / 15.00; R441A 681.15, R441B 12.00, R441C 15.00.
    - `shouldProposeNoTechnicalRow_whenTheFileHasNoAmountForAnExceptionCode` — J151: all zero except non-anaes `00000300000`; flat B 12.00, C null; exactly one change, J151C 30.00.
    - `shouldProposeOwnFeeRows_withoutTheFlatFeeBoxesTicked` — J102 as above, flats null; J102A, J102B 26.00, J102C 28.50.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='FeeCodeSuffixExceptionsUnitTest,FeeScheduleImportServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL — `FeeCodeSuffixExceptions` missing; J102B/J102C come out as 5.00/7.00 or are absent with null flats; J151B 12.00 appears.
- [ ] **Step 3: Implement.**
  - `FeeCodeSuffixExceptions` (static noun class beside `OhipScheduleDates`; CARLOS header). null, length ≠ 4, or suffix not 'B'/'C' → false; first letter 'X' → true; then explicit sets and inclusive ranges over the 3-digit part (only when ASCII digits), per [Ministry manual v6.2, pp. 65–66](https://files.ontario.ca/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf#page=65) (cite in Javadoc):
    - B only: C983, C988, E101, G176-G179, G249, G254, G261-G263, G265-G267, G286, G288-G292, G294, G296-G301, G305, G306, G321, G322, G366, G509, G518, G519, J894, Z431, Z434, Z439-Z443, Z448, Z449; range J490-J498.
    - C only: C985, E005, E008, E049, E052, E054, E055, E056, E100, E475, E505, J400, P015; range J489-J498.
    - B and C: C998, C999, E400, E401, E450, E451, J402, J403, J405-J408, J422, J425, J427, J428, J435, J438, J459, J462-J464, J480, J482, J483; ranges J100-J399, J500-J507, J602-J689, J802-J889, Y602-Y689, Y802-Y889. (List the G/Z/J codes individually; the dashes here are shorthand for consecutive codes all on the list.)
  - `previewLine`: for B, `if (hasOwnFee(code,'B'))` → `compareBillingCode(line,"B", line.assistantCompFee(), …)` only when that fee is non-zero, never the flat value; otherwise today's flat branch. C likewise with `line.nonAnaesthetistFee()` and the anaesthetist flat value. Own-fee rows pass Task 22's filters and same-date/termination logic.
  - JSP: `<br/><small><fmt:message key="oscar.billing.CA.ON.billingON.sobUpload.ownFeeCodesNote"/></small>` under the two flat-fee boxes.
  - `ownFeeCodesNote`: en "Codes the Ministry file prices separately for B and C (Schedule of Benefits §4.11 exceptions, for example J and X codes) take their fees from the file, not from these values."; es "Los códigos a los que el archivo del Ministerio asigna precios propios para B y C (excepciones de la sección §4.11 del Schedule of Benefits, por ejemplo los códigos J y X) toman sus honorarios del archivo, no de estos valores."; fr "Les codes dont le fichier du ministère fixe séparément les tarifs B et C (exceptions du §4.11 du Schedule of Benefits, par exemple les codes J et X) prennent leurs honoraires dans le fichier, et non dans ces valeurs."; pl "Kody, dla których plik Ministerstwa podaje osobne opłaty B i C (wyjątki z §4.11 Schedule of Benefits, np. kody J i X), biorą opłaty z pliku, a nie z tych wartości."; pt_BR "Códigos que o arquivo do Ministério precifica separadamente para B e C (exceções da §4.11 do Schedule of Benefits, por exemplo códigos J e X) usam as taxas do arquivo, não estes valores."
  - Docs bullet: §4.11 exception codes take B from positions 32-42 and C from positions 65-75 of the Fee Schedule Master line; basis (unless Step 0 found the layout): they equal the Schedule of Facility Costs technical fee and the SOB P fee in every sample (J102 26.00/28.50, J103 51.00/38.05, X001 37.40/14.45), sources https://www.ontario.ca/page/ohip-schedule-benefits-and-fees and the 2026-04-01 SOB / 2026-08-14 Facility Costs PDFs. Package-map line for `FeeCodeSuffixExceptions.java`.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='FeeCodeSuffixExceptionsUnitTest,FeeScheduleImportServiceUnitTest,ScheduleOfBenefitsActionsUnitTest,ScheduleOfBenefitsUpdate2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1 && bash scripts/check-i18n-properties.sh` Expected: PASS, including Task 22's tests, `shouldLeavePercentagePremiumOutOfThePreview_whenTheFileListsItsPlaceholderPrice` (:190) and `shouldCarryTheCodeSettingsForward_whenANewPriceIsApplied` (:215).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): Schedule of Benefits B/C exception codes take their fees from the file (#7154 D2)"` with `FeeCodeSuffixExceptions.java`, `FeeScheduleImportService.java`, `ScheduleOfBenefitsUpload.jsp`, the five `oscarResources_*.properties`, `docs/billing-ontario-module.md`, `FeeCodeSuffixExceptionsUnitTest.java`, `FeeScheduleImportServiceUnitTest.java`.

## Part D: third-party payments, invoice print and status reports

### Task 24: Payment ledger balance (C1)

**Items:** C1: the payments window, the correction page and billing history take a refunded payment off the balance in full, and deleting a discounted or credited payment leaves its discount and credit on the invoice, so the PDF `balance_owing` stays low. **Keep:** the ledger's OSCAR 19 rules from #7166 (C11), the payments-window note text, and the third-party invoice page's balance. That page already uses the header's net `paid` (`BillingOnThirdPartyInvoiceViewModelAssembler.java:226-239`), so it is not changed.

**Decision defaults:**
- C1-1: `BillingOnInvoiceTotalsService.calculateBalanceOwing` delegates to `BillingPaymentLedger.balance`.
- C1-2: the correction page's "Payment" figure is net of refunds: `netPaid() - credits()`.
- C1-3 (negative-paid guard): refuse a deletion that would leave net paid below zero. A negative `payment` ext value would break every later `getAccountVal` read, as the comment at `BillingPaymentDeletionService.java:127-129` already says for refunds.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/BillingPaymentLedger.java` (new `balance` after `credits()` :204-206); `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPayments2Action.java` (`listPayments` :246; `buildPaymentsViewModel` Javadoc :318-323, param :330, items :340-354, running rows :383-399; `unlistedPaid` :448-458)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnHistoryBalanceService.java` (`calculate` :63-68); `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnCorrectionRenderComposer.java` (`composePaidAndPayer` :237-258); `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentDeletionService.java` (`deletePayment` :104-149); `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnInvoiceTotalsService.java` (`calculateBalanceOwing` :62-76)
- Modify: `docs/billing-ontario-module.md` (§5.4 :441-446; §5.5 :495-505; known-defect bullet :1168-1170)
- Test (all existing): `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/BillingPaymentLedgerUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPayments2ActionUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnHistoryBalanceServiceUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnCorrectionRenderComposerUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentDeletionServiceUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnInvoiceTotalsServiceUnitTest.java`

**Interfaces:**
- Consumes: nothing new.
- Produces: `public BigDecimal balance(BigDecimal total)` on `BillingPaymentLedger`; `static BigDecimal unlistedNet(BillingPaymentLedger ledger)` in `BillingOnPayments2Action`, replacing `unlistedPaid`. The 7-arg `buildPaymentsViewModel` parameter is renamed `unlistedNet`.

- [ ] **Step 1: Write the failing tests**
  - `BillingPaymentLedgerUnitTest`:
    - `shouldSubtractNetPaidAndDiscounts_whenRefundRecorded`: `recorded(1,"60.00","0.00")` with discount 5.00, and `recorded(2,"0.00","10.00")`. `balance(100.00)` is 45.00.
    - `shouldAddCredits_toBalance`: the same rows, with credit 3.00 added to row 1. `balance(100.00)` is 48.00.
    - `shouldCountUnconfirmedOscar19Refund_inBalance`: the fixture of :137-148. `balance(50.00)` is 40.00.
    - `shouldKeepTwoDecimals_whenAmountsHaveMixedScale`: `recorded(1,"60.00","0")` with discount `new BigDecimal("5.0")`, and `recorded(2,"0","10")`. `balance(new BigDecimal("100"))` `isEqualTo(new BigDecimal("45.00"))`, and `toPlainString()` is "45.00".
    - `shouldTreatNullTotal_asZero`: with no payments, `balance(null)` `isEqualTo(new BigDecimal("0.00"))`.
  - `BillingOnPayments2ActionUnitTest`:
    - `shouldShowRefundInPageBalance_whenPaymentWasRefunded`. Setup: POST `listPayments()` with billingNo 42; header total `new BigDecimal("100")`; `find3rdPartyPaymentsByBillingNoWithExtItems(42)` returns `carlosPayment(1,"60.00")` with discount `5.0`, and row 2 with `total_refund` 10. Expect attribute `balance` 45.00, `getBalanceDisplay()` equal to `NumberFormat.getCurrencyInstance().format(new BigDecimal("45.00"))`, and row balances in the same format for 35.00 and 45.00.
    - `shouldAddItemRefund_toItemBalance`: an item with fee "100", paid "60.00", refund "10" and discount "5.0" shows the currency format of 45.00 as its `balanceDisplay()`.
    - Update `shouldEndRunningBalanceAtPageBalance_whenOscar19AmountsUnconfirmed`: :264 calls `unlistedNet` (still 70.00) and :267 uses `ledger.balance(total)`; the rows 100/30/10 stay. Update :290 to call `unlistedNet`.
  - `BillingOnHistoryBalanceServiceUnitTest`: `shouldSubtractRefundedPayments_whenComputingHistoryBalance`. Total 100.00, `payment("60.00","5.00",null)`, and a row with `total_refund` 10.00. `calculate("42").balance()` is 45.00 and the result is not partial.
  - `BillingOnCorrectionRenderComposerUnitTest`: `shouldShowNetPaymentAndBalance_whenThirdPartyBillHasRefund`. Header total 100.00, PAT, billingDate 2026-03-04; `get3rdPartBillProp("42")` returns `new Properties()`; payment rows as in the action test. `compose(b, request, loggedInInfo, header, "42", true, "PAT")` gives payment "$50.00" and balance "$45.00". This test also lifts the composer's coverage floor (0.0 lines today) above zero, which Task 51 Step 5 requires.
  - `BillingPaymentDeletionServiceUnitTest`:
    - `shouldReduceDiscountExt_whenDiscountedPaymentDeleted`. Setup: `paymentWithHeader(42,7)` with id 101, paid 40.00 and discount 5.00; `stubOtherPayments(payment,"20.00","0.00")`; `getAccountVal(42,KEY_DISCOUNT)` returns 5.00. Expect `setExtItem(42,7,KEY_DISCOUNT,"0.00",any,'1')` and header paid 20.00.
    - `shouldReduceCreditExt_whenCreditedPaymentDeleted`: credit 2.00 against a stored 3.00 writes `KEY_CREDIT` "1.00".
    - `shouldLeaveDiscountAndCreditExt_whenDeletedPaymentHasNone`: the :286 fixture never writes either key.
    - `shouldRefuseDelete_whenNetPaidWouldFallBelowZero`: id 101 paid 60.00; `stubOtherPayments(payment,"0.00","10.00")`. Expect `BillingValidationException`, with no remove, item delete, merge or `setExtItem`.
  - `BillingOnInvoiceTotalsServiceUnitTest`: `stubInvoice` (:76-81) stubs `find3rdPartyPaymentsByBillingNoWithExtItems(any())`.
    - New `shouldSubtractDiscountsAndAddCredits_whenComputingBalanceOwing`: total 100.00; paid 60.00 with discount 5.00 and credit 3.00; refund 10.00. Expect 48.00.
    - Rename :140 to `shouldRoundEachPaymentToCents_acrossHighPrecisionInputs`, expecting 0.01.
    - Rename :161 to `shouldTreatNullTotalAsZero_whenHeaderTotalIsNull`, expecting 0.00 with no throw.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingPaymentLedgerUnitTest,BillingOnPayments2ActionUnitTest,BillingOnHistoryBalanceServiceUnitTest,BillingOnCorrectionRenderComposerUnitTest,BillingPaymentDeletionServiceUnitTest,BillingOnInvoiceTotalsServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: compile FAIL, because `balance` and `unlistedNet` do not exist. With stubs in place, the new tests fail on gross-paid figures (60.00 paid, 35.00 balance).
- [ ] **Step 3: Implement.**
  - Ledger: `balance` = `(total == null ? 0 : total) - netPaid() - discounts() + credits()`, then `setScale(2, HALF_UP)`. Its Javadoc says it is the one balance rule.
  - Action:
    - :246 becomes `ledger.balance(total)`.
    - The running sum at :394 adds `entry.net()`; :398 adds `unlistedNet` = `netPaid()` minus the sum of `entry.net()`.
    - The item balance becomes `itemTotal - itemPaid + itemRefund - itemDiscount + itemCredit`, with the refund read by `parseDec(getRefund())`. It stays out of `amountUnreadable`, because `BillingClaimItemDto` (:55-61) already refuses a malformed refund. `realPaid` is unchanged.
  - History: :63-68 returns `ledger.balance(bCh1.getTotal())`.
  - Composer: `balance = ledger.balance(bCh1.getTotal())` and `payment = ledger.netPaid().subtract(ledger.credits())`; drop the unused `refund`, `discount`, `credit` and `total` locals and the empty refund block (:251-255).
  - Deletion: compute `netPaid` (:121) before `deleteByPaymentId` (:116); below zero, throw `BillingValidationException("Delete the refunds recorded after this payment first.")`. After the refund write, a private `reduceAccountVal(billingNo, demoNo, key, removed, now)` writes `getAccountVal - removed`, floored at 0 and scaled to 2, through `setExtItem(..., '1')`. It writes `KEY_DISCOUNT` and `KEY_CREDIT` only for a non-zero removed amount.
  - Totals: `BillingPaymentLedger.of(header, paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(invoiceNo)).balance(header.getTotal())`, with the Javadoc at :62-65 updated.
  - Docs: §5.4 says "total - netPaid - discounts + credits (`BillingPaymentLedger.balance`)"; §5.5 adds that a deletion removes the payment's discount and credit and refuses a negative net paid; delete :1168-1170.
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command with `BillingOnHistoryBalanceCalculatorUnitTest,BillingOnThirdPartyInvoiceViewModelAssemblerUnitTest,BillingOnThirdPartyPaymentsNoteUnitTest` added. Expected: PASS, including:
  - #7166's `shouldNameNoSystem_whenPaymentsNoteIsShown`;
  - the ledger tests at :81-257;
  - `shouldRebalanceHeaderAndUpdateExtKeys_onHappyPath`, `shouldKeepOscar19Refunds_whenDeletingCarlosPaymentFromUnconfirmedInvoice` and `shouldRefuseDeletion_whenOscar19PaymentAmountCannotBeConfirmed`;
  - `shouldRenderInvoice_withoutCallingUnusedPaymentTotalLoaders` (87.00).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): one net-of-refunds balance for third-party bills (#7154 C1)"` with the 6 Java files, the 6 test files and `docs/billing-ontario-module.md`.

### Task 25: Payment window status and bill guards (F1, F2)

**Items:**
- F1: the payments window can set any status, including Settle on a billed (B) or bad-debt (X) bill.
- F2: payments can be saved or deleted on an OHIP/RMB/WCB bill or on a deleted bill.

**Keep:** a correction that moves a third-party bill back to the Ministry still carries its refunds forward (`BillingCorrectionSettlementUnitTest.shouldCarryForwardEveryOscar19Refund_whenThirdPartyInvoiceIsReversedToMinistry` :229). Save-and-settle with no amounts still settles once.

**Decision defaults:**
- F1-1: X (bad debt) cannot be settled; only O, P or a blank status settles.
- F1-2: the refusal texts are English literals, like the existing save refusals.
- F2-1: a refund row left on a bill that moved back to the Ministry stays undeletable here until the bill is third-party again.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/model/BillingONCHeader1.java` (new method after `isOhipBill` :463-465)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentSaveService.java` (`saveThirdPartyPayment` :104-114; `updateStatusOnly` :232-243)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentDeletionService.java` (after `findForUpdate` :96-100)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPayments2Action.java` (status-only path :656-660)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentSaveServiceUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentDeletionServiceUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPayments2ActionUnitTest.java` (existing)

**Interfaces:**
- Consumes: Task 24's deletion order (unconfirmed refusal, then the negative-paid guard).
- Produces: `public boolean acceptsThirdPartyPayments()` on `BillingONCHeader1`. It is true when payProgram is not HCP, RMB or WCB and `!isDeleted()`.

- [ ] **Step 1: Write the failing tests**
  - Update the helpers first:
    - `headerWithPaidAndDemo` (:387-398) adds `h.setPayProgram("PAT")`.
    - `paymentWithHeader` (:95-111) adds `ch1.setPayProgram("PAT")`.
  - In `BillingPaymentSaveServiceUnitTest`, use the Command shape of `shouldUpdateHeaderStatus_whenNewStatusDiffers` (:310) unless a test says otherwise:
    - `shouldRefuseStatus_whenPostedStatusIsNotSettle`: status O, newStatus "D". Expect `BillingValidationException` containing "Only Settle", status still O, and no `merge`.
    - `shouldRefuseSettle_whenBillStatusIsBilled`: status B. Expect a refusal containing "cannot be settled".
    - `shouldRefuseSettle_whenBillIsBadDebt`: status X. Same refusal.
    - `shouldSettle_whenBillIsPatientBilled`: status P. Expect status S and `merge` once.
    - `shouldSettle_whenBillHasNoStatus`: status null. Expect status S.
    - `shouldRefuseWholeSave_whenSettleRefused`: status B, paid 10.00, newStatus S. Expect a refusal, `bPaymentDao.persist` never called, and status B.
    - `shouldRefusePayment_whenBillIsOhip` (payProgram HCP), `shouldRefusePayment_whenBillIsWcb` (WCB) and `shouldRefusePayment_whenBillIsDeleted` (status D, PAT): paid 10.00 and no status. Expect a refusal containing "third-party" and no `persist` or `merge`.
    - `shouldRefuseStatusOnly_whenBillIsRmb`: `updateStatusOnly(101,"S")` on an RMB bill. Expect a refusal and no `merge`.
  - In `BillingPaymentDeletionServiceUnitTest`:
    - `shouldRefuseDelete_whenBillIsOhip` (payProgram HCP) and `shouldRefuseDelete_whenBillIsDeleted` (status D). Expect a refusal containing "Ministry or deleted", with no `remove`, `deleteByPaymentId` or `setExtItem`.
    - `shouldDeleteRefundRow_afterBillMovedBackToThirdParty`: PAT bill; row 101 has refund 30.00; `stubOtherPayments(payment,"50.00","0.00")`. Expect header paid 50.00 and `KEY_REFUND` "0.00".
  - In `BillingOnPayments2ActionUnitTest`: `shouldWriteRejectionJson_whenStatusOnlySettleRefused`.
    - Setup: `openInvoice4242()` and `windowSave("0.00","4242")` with status "S". `updateStatusOnly(4242,"S")` throws `BillingValidationException("This bill cannot be settled from its current status; status not updated.")`.
    - Expect a response containing `"ret":1` and that reason, `transactions.commits` 0, and no exception escaping.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingPaymentSaveServiceUnitTest,BillingPaymentDeletionServiceUnitTest,BillingOnPayments2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: FAIL in the new refusal tests (nothing is refused yet) and in the action test (the exception escapes `savePayment`). `shouldSettle_whenBillIsPatientBilled`, `shouldSettle_whenBillHasNoStatus` and `shouldDeleteRefundRow_afterBillMovedBackToThirdParty` already pass; they pin the paths that must stay open.
- [ ] **Step 3: Implement.**
  - Entity: add `acceptsThirdPartyPayments()` with a one-line Javadoc naming F2.
  - Save service: two private static checks, run in both methods right after the null check.
    - `requireThirdPartyBill(header, outcome)` throws "Payments can only be recorded on a third-party bill that is not deleted; " + outcome + ".". It runs before the `updateStatusOnly` early return.
    - `requireSettlement(header, newStatus, outcome)` runs only when the status changes: inside the :111 branch before `setStatusStrict`, and in `updateStatusOnly` after the early return (:238-240).
      - When newStatus is not "S", it throws "Only Settle can be set from the payments window; " + outcome + ".".
      - When the current status is not null, blank, O or P, it throws "This bill cannot be settled from its current status; " + outcome + ".".
    - `outcome` is "payment not saved" or "status not updated", matching :107 and :236.
  - Deletion: after :100, if `!ch1.acceptsThirdPartyPayments()`, throw `BillingValidationException("Payments on a Ministry or deleted bill cannot be deleted here.")`. The order is: this check, the unconfirmed refusal, Task 24's guard, then the writes.
  - Action: wrap :657 in `try { ... } catch (BillingValidationException e)`. In the catch, log `logger.warn("savePayment status refused: {}", e.getMessage())` and `return writeRejectionJson(e.getMessage())`, as :679-683 does.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingPaymentSaveServiceUnitTest,BillingPaymentDeletionServiceUnitTest,BillingOnPayments2ActionUnitTest,BillingCorrectionSettlementUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: PASS, including:
  - `shouldLockAndMergeHeader_whenStatusOnlyUpdateRequested` and `shouldUpdateHeaderStatus_whenNewStatusDiffers` (O to S);
  - `shouldSettleOnce_whenSaveAndSettleIsSentTwiceWithNoAmounts`;
  - `shouldCarryForwardEveryOscar19Refund_whenThirdPartyInvoiceIsReversedToMinistry`;
  - every Task 24 deletion test.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): settle only open third-party bills from the payments window (#7154 F1 F2)"` with the 4 Java files and 3 test files.

### Task 26: Payment deletion audit (F3)

**Items:** F3: deleting a payment leaves no audit record of who removed it from which bill. **Keep:** a refused or not-found deletion still lists the payments again, and writes nothing.

**Decision defaults:**
- F3-1: audit after the deletion commits, with `LogAction.addLogSynchronous`.
- F3-2: the audit data is `paymentId=<n>` only, with no amounts.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentDeletionService.java` (`deletePayment` :82 signature and its last statement :145-148; add a nested record after :149)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPayments2Action.java` (`deletePayment` :718-760)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentDeletionServiceUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPayments2ActionUnitTest.java` (existing)

**Interfaces:**
- Consumes: Task 25's refusals, which throw before any return.
- Produces:
  - `public record DeletedPayment(int billingNo, Integer demographicNo)` nested in `BillingPaymentDeletionService`.
  - `public DeletedPayment deletePayment(int paymentId)`, which was `void`.

- [ ] **Step 1: Write the failing tests**
  - In `BillingPaymentDeletionServiceUnitTest`: `shouldReturnBillAndPatient_whenPaymentDeleted`. Use the happy-path fixture (:286). `service.deletePayment(101)` returns `new DeletedPayment(42, 7)`.
  - In `BillingOnPayments2ActionUnitTest`, build a POST request with `id` "9" and `billingNo` "4242", and a header for `find(4242)` as in :391-424.
    - `shouldAuditDeletion_whenPaymentDeleted`: the deletion mock returns `new DeletedPayment(4242, 77)`. Verify with `logActionMock` that `LogAction.addLogSynchronous(mockLoggedInInfo, LogConst.DELETE, LogConst.CON_BILLING, "4242", "77", "paymentId=9")` is called once.
    - `shouldAuditWithoutPatient_whenBillHasNoPatient`: returns `DeletedPayment(4242, null)`. The 5th argument is `null`.
    - `shouldNotAudit_whenDeletionRefused`: throws `BillingValidationException`. Verify `addLogSynchronous` is never called.
    - `shouldNotAudit_whenPaymentNotFound`: throws `PaymentNotFoundException(9)`. Verify `addLogSynchronous` is never called.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingPaymentDeletionServiceUnitTest,BillingOnPayments2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: compile FAIL, because `DeletedPayment` does not exist.
- [ ] **Step 3: Implement.**
  - Service: `return new DeletedPayment(billingNo, ch1.getDemographicNo())` after the last `setExtItem`, and update the Javadoc `@return`.
  - Action:
    - Declare `BillingPaymentDeletionService.DeletedPayment deleted` before the try and assign it at :733.
    - After the try/catch, before `return listPayments()`, call `LogAction.addLogSynchronous(LoggedInInfo.getLoggedInInfoFromSession(request), LogConst.DELETE, LogConst.CON_BILLING, String.valueOf(deleted.billingNo()), ViewBillingOnHistory2Action.auditPatientNumber(String.valueOf(deleted.demographicNo())), "paymentId=" + paymentId)`. Hoist `paymentId` out of the try.
    - Each catch returns before this point, so a refused deletion is never audited.
    - The call runs outside the transaction, which `@Transactional` on the service (:57) ends when `deletePayment` returns.
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command. Expected: PASS, including:
  - `shouldListPaymentsWithReason_whenDeletionIsRefused`;
  - Task 25's `shouldRefuseDelete_whenBillIsOhip`;
  - Task 24's deletion tests.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): audit third-party payment deletions (#7154 F3)"` with the 2 Java files and 2 test files.

### Task 27: Invoice PDF item text and bill-to (C2)

**Items:**
- C2: an item description holding `&` breaks the invoice PDF's styled item columns.
- C2: the PDF always prints the patient under "Bill To:", even when the bill stores a Bill-To.

**Keep:**
- a custom `billing_template_file` is untouched;
- items stay one per line, joined by `<br/>` (`oscar/eform/apconfig.xml:2921-2963`);
- the patient block prints when nothing is stored.

**Decision defaults:** C2-1: the stored Bill-To wins over the computed patient block, as on screen.

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/commn/printing/StyledReportText.java` (CARLOS header)
- Modify: `src/main/resources/org/oscarehr/common/web/BillingInvoiceTemplate.jrxml`:
  - parameters after :64;
  - patient fields :95-97, :104-112, :113-121;
  - detail expressions :208, :212, :216, :220, :224, :228.
- Modify: `docs/billing-ontario-module.md` (§5.5, one bullet after :534)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/printing/StyledReportTextUnitTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/service/BillingInvoiceTemplateCompileTest.java` (existing)

**Interfaces:**
- Consumes: nothing new.
- Produces:
  - `public static String escapeKeepingBreaks(String value)` on the final class `StyledReportText`.
  - New template parameters `use_billext` and `billext_billto` (`java.lang.String`). `PdfRecordPrinter` already fills them (:410-423).

- [ ] **Step 1: Write the failing tests**
  - In `StyledReportTextUnitTest` (`@Tag("unit")`, `@Tag("billing")`, plain):
    - `shouldEscapeAmpersandAndKeepBreaks_forItemDescriptions`: `"Forms & letters<br/>A < B > C"` becomes `"Forms &amp; letters<br/>A &lt; B &gt; C"`.
    - `shouldReturnEmpty_forNullValue`: `null` becomes `""`.
  - In `BillingInvoiceTemplateCompileTest`, compile the template, fill it with `JasperFillManager.fillReport(report, params, new JREmptyDataSource())` and export with `JasperExportManager.exportReportToPdf`. Read the text with PDFBox 3 `Loader.loadPDF` and `PDFTextStripper` (`setSortByPosition(true)`). Use `first_last_name` "FAKE Patient" and `address_street_number_and_name` "1 FAKE St".
    - `shouldPrintEachItemOnItsOwnLine_whenDescriptionContainsAmpersand`: `bill_item_description` is `"Forms & letters<br/>Travel & time"`. The text has the lines "Forms & letters" and "Travel & time", and does not contain `&amp;` or `<br/>`.
    - `shouldPrintStoredBillTo_whenBillExtBillToIsSet`: `billext_billto` is "FAKE Insurer & Co" and `use_billext` "off". The text contains "FAKE Insurer & Co" and not "FAKE Patient" or "1 FAKE St".
    - `shouldPrintPatientBlock_whenNoBillToIsStored`: `billext_billto` is "" and `use_billext` "off". The text contains "FAKE Patient" and "1 FAKE St".
    - `shouldPrintNoBillTo_whenUseBillToIsOnAndNothingStored`: `billext_billto` is "" and `use_billext` "on". The text contains neither name nor street, and still contains "Bill To:".
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='StyledReportTextUnitTest,BillingInvoiceTemplateCompileTest,JasperTemplateFontPolicyUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: compile FAIL for `StyledReportText`; the template tests fail on the patient block and the broken item line.
- [ ] **Step 3: Implement.**
  - `escapeKeepingBreaks`: replace `&` first, then `<` and `>`, then turn `&lt;br/&gt;` back into `<br/>`. Null gives "".
  - Template:
    - Declare `use_billext` and `billext_billto` after :64.
    - Wrap each of the six detail expressions as `io.github.carlos_emr.carlos.commn.printing.StyledReportText.escapeKeepingBreaks($P{...})`.
    - Add a bill-to textField at `x="40" y="83" width="208" height="120"` with `blankWhenNull="true"`, no `markup` and no font. Its printWhen is `$P{billext_billto} != null && !$P{billext_billto}.trim().isEmpty()`. The 120 px box fits under the font policy and stays clear of the Email line at y=208.
    - The seven patient fields get the printWhen `($P{billext_billto} == null || $P{billext_billto}.trim().isEmpty()) && !"on".equals($P{use_billext})`. Put it before `<expression>`, as `oscar/form/bcar2020/BCAR2020_pg2.jrxml:354` does.
  - Docs: one §5.5 bullet stating the PDF bill-to rule.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='StyledReportTextUnitTest,BillingInvoiceTemplateCompileTest,JasperTemplateFontPolicyUnitTest,JasperBundledFontRenderingUnitTest,BillingInvoice2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`, then `bash scripts/check-report-fonts.sh`. Expected: PASS, including `shouldCompileWithRuntimeJasperReportsVersion`.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): print item ampersands and the stored bill-to on invoice PDFs (#7154 C2)"` with `StyledReportText.java`, the jrxml, the 2 test files and the docs.

### Task 28: Invoice print POST-only and list limit (F8, F6)

**Items:**
- F8: a GET link prints invoices and stamps a "Printed" comment on each.
- F6: one list print can render thousands of invoices, compiling the template once per invoice, and silently drops any invoice that fails.

**Keep:** single print from `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingON3rdInv.jsp:74` (already POST); merge failure still answers 500 "Unable to generate billing invoice PDF"; the copies left in `INVOICE_DIR`; the Playwright list-print download.

**Decision defaults:** F6-1: the list limit is the constant 100, not a setting.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/web/BillingInvoice2Action.java` (`getPrintPDF` :82-87; `getListPrintPDF` :147-174; catch :171-173); `src/main/java/io/github/carlos_emr/carlos/commn/service/PdfRecordPrinter.java` (`printBillingInvoice` :343-354, :444, :448); `src/main/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilter.java` (`MUTATOR_ACTION_NAMES` :111-145); `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingOnStatusViewModel.java` (getter near :243)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONStatus.jsp` (`submitForm` :74-82; form :543); `scripts/billing-on-invoice-third-party-playwright-checks.js` (list-print step :486-500); `docs/struts-actions-detailed.md:124`
- Modify: `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`, adding the key after `error.refusal.invalidSatelliteClinicAddress` (en :13610, es :13857, fr :14469, pl :14100, pt_BR :14043)
- Test (existing): `src/test/java/io/github/carlos_emr/carlos/commn/web/BillingInvoice2ActionUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilterUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingOnStatusViewModelUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPartialResultBannersJspIntegrationTest.java`
- Test (new): `src/test/java/io/github/carlos_emr/carlos/commn/service/PdfRecordPrinterTemplateCacheUnitTest.java`, `scripts/billing-on-status-page.test.js`

**Interfaces:**
- Consumes: Task 27's template, which is the one the cache compiles.
- Produces: `public static final int MAX_INVOICES_PER_LIST_PRINT = 100` on `BillingInvoice2Action`; i18n key `error.refusal.billingInvoiceListTooLarge`; `public int getMaxInvoicesPerListPrint()` on `BillingOnStatusViewModel`; package-private `static synchronized JasperReport billingInvoiceTemplate() throws JRException, IOException` on `PdfRecordPrinter`.

- [ ] **Step 1: Write the failing tests**
  - `BillingInvoice2ActionUnitTest`: `registerActionDependencies` (:86) adds `request.setMethod("POST")`.
    - `shouldRejectGet_beforePrintingSingleInvoice` (GET, invoiceNo "1") and `shouldRejectHead_beforePrintingInvoiceList` (HEAD, invoiceAction "1"): NONE, 405, `Allow` "POST", no `PdfRecordPrinter` constructed and no comment.
    - `shouldPrintList_whenExactlyLimitInvoicesSelected`: invoiceAction "1".."100", ConcatPDF mocked as at :291-296. Expect NONE, `application/pdf`, 100 printers and 100 `addPrintedBillingComment` calls.
    - `shouldRefuseListPrint_whenMoreThanLimitInvoicesSelected`: "1".."101". Expect NONE and 400; `RefusalNotice.KEY_ATTRIBUTE` set to "error.refusal.billingInvoiceListTooLarge"; 0 printers; `tempDir` empty; no ConcatPDF call and no comment.
    - `shouldRefuseWholeList_whenOneInvoiceFailsToRender`: invoiceAction "1","8"; the second printer throws `IllegalStateException("FAKE render failure")`. Expect 500, an empty body, no ConcatPDF call and no comment.
  - `PdfRecordPrinterTemplateCacheUnitTest` (`CarlosUnitTestBase`, tags unit and billing). Register mocks of `BillingONCHeader1Dao`, `BillingONExtDao`, `ProviderDao` and `ClinicDAO`, and restore `billing_template_file` in `@AfterEach`.
    - `shouldReuseCompiledDefaultTemplate_whenCalledTwice`: property "". The two results are `isSameAs`.
    - `shouldRecompile_whenTemplateFileChanges`: copy the default template to `@TempDir`/`invoice.jrxml` and point the property at it. Add `<parameter name="fake_extra" class="java.lang.String" />` and `setLastModified(+2000 ms)`. The second result is a new object that declares `fake_extra`.
    - `shouldNotCacheFailedCompile_whenTemplateIsInvalid`: "not xml" throws `JRException`; after a valid template is written, the next call returns a report.
    - `shouldWriteNothing_whenTemplateFileIsMissing`: with a missing file, `new PdfRecordPrinter(out).printBillingInvoice(1, Locale.CANADA)` leaves `out` empty.
  - `HttpMethodGuardFilterUnitTest` (`MutatorActions`): parameterized `shouldBlockGet_whenInvoicePrintRouteRequested` over "/carlos/BillingInvoicePrint", "/carlos/BillingInvoiceListPrint" and "/carlos/BillingInvoice", with the assertions of :370-381.
  - `MutatorActionGetRejectionContractUnitTest`: add `Arguments.of("io.github.carlos_emr.carlos.commn.web.<Class>", "_billing", "r")` to `unconditionalMutators()` (:163) for `BillingInvoice2Action`, `BillingInvoicePrint2Action` and `BillingInvoiceListPrint2Action`. Add the same 3 names to `IN_SCOPE_EXPLICIT_CLASSES` (:1276).
  - `BillingOnStatusViewModelUnitTest`: `shouldExposeListPrintLimit_forStatusPage` expects 100.
  - `BillingOnPartialResultBannersJspIntegrationTest`: `shouldPostInvoiceListPrint_whenStatusPageRenders`. Render `billingONStatus.jsp` with `status(0)`; `form[name=invoiceForm]` has method "post", `data-max-invoices` "100" and a non-empty `data-too-many-message`.
  - New `scripts/billing-on-status-page.test.js` (CARLOS header, `node:test`): read the JSP, take `submitForm` by brace matching from `function submitForm(`, and run it in `vm` with a fake `document.invoiceForm` whose `dataset` is `{maxInvoices:'100', tooManyMessage:'FAKE too many'}`.
    - 101 checked: alerts "FAKE too many" and does not submit.
    - 100 checked: submits once and does not alert.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingInvoice2ActionUnitTest,PdfRecordPrinterTemplateCacheUnitTest,HttpMethodGuardFilterUnitTest,MutatorActionGetRejectionContractUnitTest,BillingOnStatusViewModelUnitTest,BillingOnPartialResultBannersJspIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` and `node --test scripts/billing-on-status-page.test.js`. Expected: compile FAIL (missing constant, getter and cache method). After stubbing, FAIL on the GET/HEAD prints, the 101-invoice list, the swallowed failure, the filter, the contract, the form method and the client check.
- [ ] **Step 3: Implement.**
  - Action:
    - In both print methods, right after the privilege check: if `!"POST".equalsIgnoreCase(request.getMethod())`, then `setHeader("Allow","POST")`, `sendError(SC_METHOD_NOT_ALLOWED)` and return NONE.
    - When `invoiceNos.length > MAX_INVOICES_PER_LIST_PRINT`, call `RefusalNotice.send(request, response, SC_BAD_REQUEST, "error.refusal.billingInvoiceListTooLarge", "Too many invoices selected for one print")` and return NONE before any file is written.
    - The catch at :171-173 becomes `return failPdfResponse("Billing invoice list PDF render failed", e)`.
  - Printer: a cache with one entry, `private record CompiledInvoiceTemplate(String source, long lastModified, long length, JasperReport report)`.
    - The key is "classpath:" + `BILLING_INVOICE_TEMPLATE_FILE`, or the `resolveTrustedPath` file with its `lastModified()` and `length()`. Only a successful compile is stored.
    - Replace :343-354 with the call, drop `is`, and widen :444 to `IOException`.
  - Filter: add "billinginvoiceprint", "billinginvoicelistprint" and "billinginvoice", with a comment naming F8. View model: return the action constant.
  - JSP:
    - The form at :543 gets `method="post"`, `data-max-invoices="${statusModel.maxInvoicesPerListPrint}"` and `data-too-many-message="<carlos:encode value='${tooManyInvoicesMessage}' context='htmlAttribute'/>"`. Set the message with `<fmt:message key="error.refusal.billingInvoiceListTooLarge" var="tooManyInvoicesMessage"/>`.
    - `submitForm` compares the count of `input[name="invoiceAction"]:checked` with `Number(form.dataset.maxInvoices)`, and alerts `dataset.tooManyMessage` when over the limit.
  - i18n:
    - en: "Select at most 100 invoices to print at once."
    - es: "Seleccione como m\u00e1ximo 100 facturas para imprimir a la vez."
    - fr: "S\u00e9lectionnez au plus 100 factures \u00e0 imprimer en une fois."
    - pl: "Wybierz najwy\u017cej 100 faktur do jednorazowego wydruku."
    - pt_BR: "Selecione no m\u00e1ximo 100 faturas para imprimir de uma vez."
  - Playwright: after list print, `admin.request.get` of the form action (`evaluate(f => f.action)`) with invoiceAction set to the header id answers 405, and `listPrintCopies` is unchanged.
  - Docs: line :124 says "Generates billing invoices (POST only; list print at most 100)".
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 commands, plus `BillingInvoiceTemplateCompileTest,JasperTemplateFontPolicyUnitTest` and `node --test scripts/billing-report-context.test.js scripts/jsp-inline-scripts.test.js`. Expected: PASS, including:
  - `shouldReturnNoResult_whenInvoiceListPdfIsStreamed`, `shouldReturnNoResult_whenDedicatedInvoiceListPrintActionIsSubmitted` and `shouldReturnNoResultWithHttpError_whenInvoiceListMergeWritesNoPdfBytes`;
  - `shouldRefuseTheEntireInvoiceList_whenTheSecondStagingFileCannotBeCreated`;
  - `shouldRenderUsablePatientAndInvoiceLinks_whenTheStatusReportListsABill`;
  - `shouldRejectGetAndHead_withoutAnyMutationSideEffect` for the 3 new entries.

  Then, by hand, run `node scripts/billing-on-invoice-third-party-playwright-checks.js` against the dev Tomcat.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): POST-only invoice prints, 100-invoice list limit and template cache (#7154 F8 F6)"` with the 4 Java files, the JSP, the 5 properties files, the Playwright script, the docs, the 6 Java test files and the node test.

### Task 29: Billing status report totals (C3)

**Items:** C3: the billing status report repeats an item once per matching payment and per RA row, so totals are multiplied. Paid amounts ignore refunds. The patient count includes rows that the RA-code filter then hides. **Keep:**
- #7166's visit-location filter in `findByMagic` (`h.faciltyNum`, :551);
- unpaid items listed when no payment filter is given;
- "%" means any claim number.

**Decision defaults:** C3-1: `findByMagic` is fixed in the same task.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingONCHeader1DaoImpl.java` (`findByMagic` :539-573; `findByMagic2` 13-arg :597-668; new private `startOfNextDay`)
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingOnItemPaymentDao.java` (:40)
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingOnItemPaymentDaoImpl.java` (:72-87)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnClaimLoader.java` (:259, :463)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnStatusViewModelAssembler.java` (`patientCount++` :481 moves after the RA filter :484-488)
- Modify: `src/test/resources/test-context-full.xml` (add `io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment` after :294)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/dao/BillingONCHeader1DaoIntegrationTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/dao/BillingOnItemPaymentDaoIntegrationTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/dao/BillingOnItemPaymentDaoImplUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnClaimLoaderUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnStatusViewModelAssemblerUnreadableCountUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/architecture/BillingTestNamingArchitectureTest.java` (existing)

**Interfaces:**
- Consumes: nothing new.
- Produces: `BigDecimal getNetAmountPaidByItemId(int itemId)` replaces `getAmountPaidByItemId` on `BillingOnItemPaymentDao`.

- [ ] **Step 1: Write the failing tests**
  - In `BillingONCHeader1DaoIntegrationTest`:
    - `shouldReturnEachItemOnce_whenSeveralPaymentsAndRaRowsMatch`. Setup:
      - an HCP header with status B today and item A007A;
      - 2 payments dated today, using the fixture of :167-172;
      - 3 `RaDetail` rows with the header id, service code A007A and claimNo "FAKE-C1". Fill the other not-null columns with FAKE values.

      Call the 13-arg `findByMagic2` with billing dates today..today and DEMO_NO. Expected row counts:
      - payment dates today..today with claimNo "%": 1;
      - the same dates with claimNo "FAKE-C1": 1;
      - the same dates with claimNo "FAKE-C2": 0;
      - payment dates lastWeek..yesterday with claimNo null: 0.
    - `shouldReturnEachHeaderOnce_whenBillHasSeveralPayments`: the same header with 2 payments today. `findByMagic(List.of("HCP"),"B",PROVIDER_NO,today,today,null,null,today,today)` returns 1 header; the payment range lastWeek..yesterday returns 0.
  - In the new `BillingOnItemPaymentDaoIntegrationTest` (`CarlosTestBase`; tags `integration`, `dao`, `billing`; `entityManager.flush()`):
    - `shouldSubtractRefunds_whenSummingItemPayments`: rows for item 11 with paid 60.00 and refund 0.00, and with paid 0.00 and refund 10.00. Set ch1Id, billingOnPaymentId and paymentTimestamp. Expect `getNetAmountPaidByItemId(11)` to be `50.00`.
    - `shouldReturnZero_whenItemHasNoPayments`: item 12 gives `0.00`.
  - Add `BillingOnItemPaymentDaoIntegrationTest.java` to `SHARED_BILLING_TESTS` (:54-70).
  - In `BillingOnItemPaymentDaoImplUnitTest`:
    - Rename the calls at :53 and :60 to `getNetAmountPaidByItemId`.
    - Add `shouldReturnZero_whenSumsAreNull`: `getSingleResult` returns `new Object[]{null, null}`, giving `0.00`.
  - In `BillingOnClaimLoaderUnitTest`, rename the stubs at :243 and :268 and the comment at :195.
  - In `BillingOnStatusViewModelAssemblerUnreadableCountUnitTest`: `shouldCountOnlyRowsMatchingRaCode_whenRaCodeFilterApplied`.
    - Rows: `headerWithTotal("10.00")` and `headerWithTotal("10.00").withId("124")`.
    - `req.setParameter("raCode","33")`; `findBillingNosWithErrorCode(any(), eq("33"))` returns `Set.of("123")`.
    - Expect `vm.getPatientCount()` to be 1.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingONCHeader1DaoIntegrationTest,BillingOnItemPaymentDaoIntegrationTest,BillingOnItemPaymentDaoImplUnitTest,BillingOnClaimLoaderUnitTest,BillingOnStatusViewModelAssemblerUnreadableCountUnitTest,BillingTestNamingArchitectureTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: compile FAIL (the renamed method). After stubbing, the new tests fail: 6 rows instead of 1, 2 headers, 60.00, and a count of 2.
- [ ] **Step 3: Implement.**
  - `findByMagic2`:
    - Drop the `BillingONPayment bp` and `RaDetail rd` joins (:601-619).
    - When either payment date is set, add one `EXISTS (SELECT bp.id FROM BillingONPayment bp WHERE bp.billingNo = ch1.id ...)`. Each date bound goes inside it, through `ParamAppender.addParam`.
    - When claimNo is not null, add `EXISTS (SELECT rd.id FROM RaDetail rd WHERE rd.billingNo = ch1.id AND rd.serviceCode = bi.serviceCode)`, with `AND rd.claimNo = :claimNo` unless the claimNo is "%".
    - The order becomes `ch1.billingDate, ch1.billingTime, ch1.id, bi.id`.
  - `findByMagic`: the base becomes `SELECT h FROM BillingONCHeader1 h`, with the same payment EXISTS (always present, because the method lists paid bills) and the order `h.billingDate, h.billingTime, h.id`.
  - Both methods use `startOfNextDay(Date)`, extracted unchanged from :559-566.
  - DAO: `select sum(boip.paid), sum(boip.refund) from BillingOnItemPayment boip where boip.billingOnItemId = ?1` reads an `Object[]`. A null sum counts as zero. The result is paid - refund at scale 2, and `NoResultException` gives 0.00. Update the Javadoc to say "net of refunds".
  - Loader: rename the 2 calls. Assembler: move `patientCount++` below the RA `continue`.
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command. Expected: PASS, including #7166's `shouldReturnOnlyBillsOfTheLocation_whenFindByMagicGivenVisitLocation`, `shouldIncludeUnpaidItems_whenServiceAndPaymentFiltersAreAbsent`, `shouldUseAmountPaidByItemId_whenPayProgramIsPAT` and `shouldExposeUnreadableCount_whenAmountPaidResultReportsUnreadable`.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): count each status-report item once with net payments (#7154 C3)"` with the 5 Java files, `test-context-full.xml` and the 6 test files.

### Task 30: Payments Received report (C5)

**Items:**
- C5: an item paid before the report window shows that earlier payment as paid in the window.
- C5: "Outstanding" ignores payments outside the window and all discounts.
- C5: a removed payment type makes the invoice page fail, and a type recorded on a bill can still be removed.

**Keep:**
- the report reads all ledgers in one query (`shouldReadFullLedgersInOneQuery_whenSeveralInvoicesHaveZeroTotalPayments`);
- the outstanding column stays hidden for HCP/RMB/WCB and deleted bills;
- the zero-activity skip still applies.

**Decision defaults:** C5-1: outstanding is bill-wide, `ledger.balance(totalBilled)`, not limited to the window.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnPaymentViewModelAssembler.java` (`buildThirdPartyReport` :494-497, :507-512, :580-591; `fullLedgers` :621-649; `paymentsInWindow` :655-667); `src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingONExtDao.java` (after :55); `src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingONExtDaoImpl.java` (`getPayMethodDesc` :109-114; new method)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnThirdPartyInvoiceViewModelAssembler.java` (:187-196); `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingOnThirdPartyInvoiceViewModel.java` (field near :107, constructor :162, getter :211, builder :256 and :301); `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/RemovePaymentType2Action.java` (constructor :56-66; :89, :102-113)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingON3rdInv.jsp:251`; `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`, adding the key after `oscar.billing.CA.ON.3rdpartyinvoice.dueDate` (en :10029, es :9981, fr :10340, pl :9875, pt_BR :8365)
- Test (all existing): `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnPaymentViewModelAssemblerUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnThirdPartyInvoiceViewModelAssemblerUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/commn/dao/BillingONExtDaoIntegrationTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/RemovePaymentType2ActionUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPartialResultBannersJspIntegrationTest.java`

**Interfaces:**
- Consumes: `BillingPaymentLedger.balance(BigDecimal)` from Task 24.
- Produces: `boolean existsByKeyAndValue(String key, String value)` on `BillingONExtDao`; `getPayMethodDesc` returns `null` for an unknown or non-numeric type; `boolean isPaymentMethodRemoved()` and `Builder paymentMethodRemoved(boolean)` on `BillingOnThirdPartyInvoiceViewModel`; `RemovePaymentType2Action(SecurityInfoManager, BillingPaymentTypeDao, BillingONPaymentDao, BillingONExtDao)`; i18n key `oscar.billing.CA.ON.3rdpartyinvoice.paymentMethodRemoved`.

- [ ] **Step 1: Write the failing tests**
  - In `BillingOnPaymentViewModelAssemblerUnitTest`, use `thirdPartyInvoice(123,...)` and item 987 with fee "100.00":
    - `shouldCountOnlyWindowItemPayments_whenItemWasAlsoPaidEarlier`: the window returns payment id 2 (paid 40.00); the full ledger holds ids 1 (30.00) and 2; item payments are (payment 1, 30.00) and (payment 2, 40.00). The item `amtPaid` is "40.00".
    - `shouldCountEarlierPayments_inOutstanding`: the window holds id 2 with 40.00; the full ledger holds id 1 with 60.00 and id 2. Expect `outstandingAmt` "0.00" and `outstandingBold` false.
    - `shouldSubtractDiscounts_fromOutstanding`: the window and the ledger hold id 2 with paid 60.00 and discount 5.00. Expect "35.00".
    - Rewrite `shouldNotReadFullLedgers_whenEveryPaymentInWindowHasTotals` (:379-398) as `shouldReadFullLedger_whenEveryPaymentInWindowHasTotals`: the full query is called once with `[123]` and the paid total is "10.00".
  - In `BillingOnThirdPartyInvoiceViewModelAssemblerUnitTest`, from the fixture of :95-160:
    - `shouldFlagRemovedPaymentType_whenPayMethodNamesMissingType`: `findByBillingNoAndKey(42,"payMethod")` returns a row "9", and `getPayMethodDesc` returns null. Expect `isPaymentMethodRemoved()` true and label "".
    - `shouldShowPaymentTypeName_whenPayMethodNamesExistingType`: returns "FAKE Cheque". Expect the flag false and the label "FAKE Cheque".
  - In `BillingONExtDaoIntegrationTest`, persist a `BillingPaymentType` "FAKE Cheque":
    - `shouldReturnNull_whenPayMethodNamesRemovedType`: value "99999" gives `null`.
    - `shouldReturnNull_whenPayMethodIsNotANumber`: "cash" gives `null`.
    - `shouldReturnTypeName_whenPayMethodNamesExistingType`: gives "FAKE Cheque".
    - `shouldReportPayMethodInUse_whenExtRowNamesType`: a payMethod row with the type's id and status '0'. `existsByKeyAndValue("payMethod", id)` is true; for "99999" it is false.
  - In `RemovePaymentType2ActionUnitTest`, the six constructions (:114, :127, :140, :153, :166, :185) pass a `mockExtDao`, and :115 asserts `isEqualTo(ActionSupport.NONE)`.
    - Add `shouldRefuseRemoveAndReturnRet1_whenTypeIsRecordedOnABill`: payment count 0 and `existsByKeyAndValue("payMethod","5")` true. Expect `"ret":1` with "This payment type is recorded on some bills!" and `remove` never called.
  - In `BillingOnPartialResultBannersJspIntegrationTest`: `shouldShowRemovedPaymentTypeLabel_whenPaymentTypeWasRemoved`. Render `invoice(false)` with `.paymentMethodRemoved(true)`; the text contains "(Payment type no longer available)".
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingOnPaymentViewModelAssemblerUnitTest,BillingOnThirdPartyInvoiceViewModelAssemblerUnitTest,BillingONExtDaoIntegrationTest,RemovePaymentType2ActionUnitTest,BillingOnPartialResultBannersJspIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`. Expected: compile FAIL (missing builder, DAO method and constructor). After stubbing, FAIL on 70.00 instead of 40.00, on 60.00 and 40.00 outstanding, on the NPE and `NumberFormatException` in `getPayMethodDesc`, and on the removal.
- [ ] **Step 3: Implement.**
  - Assembler:
    - Keep in `itemPaymentsByInvoiceAndItem` only rows whose `billingOnPaymentId` is a window payment id.
    - `fullLedgers` reads every invoice with at least one window payment, in one `find3rdPartyPaymentsByBillingNosWithExtItems` call; the `hasNoTotals` filter goes. The loop does `continue` when `fullLedgers.get(id)` is null (no window payment, so the row was skipped anyway), and `paymentsInWindow` loses its null branch.
    - Outstanding becomes `fullLedger.balance(totalBilled)`. Update the `fullLedgers` Javadoc.
  - DAO: `getPayMethodDesc` returns null on `NumberFormatException` or a missing type, after `MiscUtils.getLogger().warn("payMethod names no payment type: {}", LogSafe.sanitize(value))`.
    - `existsByKeyAndValue` is a JPQL `select count(e) from BillingONExt e where e.keyVal = ?1 and e.value = ?2`, of any status, and returns `> 0`.
  - Invoice assembler: when the description is null, set `paymentMethodRemoved(true)` and the label "". View model: add the boolean field, getter and builder method.
  - JSP :251: use `<c:choose>`, showing `(<fmt:message key="oscar.billing.CA.ON.3rdpartyinvoice.paymentMethodRemoved"/>)` when removed, and otherwise the current cell.
  - Action: inject `BillingONExtDao`. When the payment count is 0 but `existsByKeyAndValue(BillingONExtDao.KEY_PAY_METHOD, String.valueOf(paymentTypeId))` is true, return `ret` 1 with the reason "This payment type is recorded on some bills!". `return null` at :89 and :113 becomes `return NONE`.
  - i18n, written as `\uXXXX` escapes: en "Payment type no longer available"; es "Tipo de pago ya no disponible"; fr "Type de paiement retir\u00e9"; pl "Rodzaj p\u0142atno\u015bci nie jest ju\u017c dost\u0119pny"; pt_BR "Tipo de pagamento n\u00e3o est\u00e1 mais dispon\u00edvel".
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 command plus `BillingPaymentLedgerUnitTest`. Expected: PASS, including:
  - `shouldReadFullLedgersInOneQuery_whenSeveralInvoicesHaveZeroTotalPayments` (65.00);
  - `shouldFlagPaymentsPartial_whenThirdPartyItemFeeCannotBeTallied`;
  - `shouldRenderInvoice_withoutCallingUnusedPaymentTotalLoaders`;
  - `shouldRejectNonPostMethods_beforeMutating`.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): window-true payments report and safe removed payment types (#7154 C5)"` with the 6 Java files, the JSP, the 5 properties files and the 5 test files.

### Task 31: Billing status page checkboxes (C8)

**Items:**
- C8: the "ALL" bill-type box is always rendered checked, even when the search covered only some types.
- C8: the "Action" header link does nothing when the list has one invoice, and throws when it has none.

**Keep:** `handleStateChange` (:180-190) is not touched; issue #7162 decides it. `changeStatus` (:119-126) and the per-type boxes are unchanged.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingOnStatusViewModel.java` (getter near `getBillTypes` :243)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONStatus.jsp` (`checkAll` :193-197; `#ALL` :274-275)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingOnStatusViewModelUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPartialResultBannersJspIntegrationTest.java` (existing)
- Test: `scripts/billing-on-status-page.test.js` (existing from Task 28)

**Interfaces:**
- Consumes: Task 28's node test file and its brace-matching extractor.
- Produces: `public boolean isAllBillTypesSelected()` on `BillingOnStatusViewModel`.

- [ ] **Step 1: Write the failing tests**
  - In `BillingOnStatusViewModelUnitTest`:
    - `shouldReportAllBillTypesSelected_forDefaultTypes`: `builder().billTypes(DEFAULT_BILL_TYPES).build().isAllBillTypesSelected()` is true.
    - `shouldReportNotAllSelected_whenOnlyPatSearched`: `billTypes(List.of("PAT"))` gives false.
  - In `BillingOnPartialResultBannersJspIntegrationTest`:
    - `shouldLeaveAllUnchecked_whenSearchCoversSomeBillTypes`: render with `billTypes(List.of("PAT"))`. `#ALL` has no `checked` attribute.
    - `shouldCheckAll_whenEveryBillTypeSelected`: render with `DEFAULT_BILL_TYPES`. `#ALL` has `checked`.
  - In `scripts/billing-on-status-page.test.js`, extract `checkAll` and run it with `isChecked = false`:
    - a single box `{checked:false}` ends checked;
    - `undefined` does not throw;
    - a 2-box array ends with both checked, and a second call unchecks both.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingOnStatusViewModelUnitTest,BillingOnPartialResultBannersJspIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` and `node --test scripts/billing-on-status-page.test.js`. Expected: compile FAIL (missing getter); the JSP test fails on the always-checked box, and the node test fails on the single box and on `undefined`.
- [ ] **Step 3: Implement.**
  - Getter: `billTypes.containsAll(DEFAULT_BILL_TYPES)`.
  - JSP :275: replace the bare `checked` with `${statusModel.allBillTypesSelected ? 'checked' : ''}`.
  - `checkAll`:
    - start with `var boxes = !group ? [] : (group.length === undefined ? [group] : group);`;
    - loop over `boxes` with a `var`-declared index, which also ends the implicit global `i`;
    - keep the `isChecked` toggle.
- [ ] **Step 4: Run the tests and the Keep tests.** Run the Step 2 commands plus `node --test scripts/billing-report-context.test.js scripts/jsp-inline-scripts.test.js`. Expected: PASS, including:
  - `shouldExposeDefaultBillTypes_matchingLegacyScriptlet` and `shouldDefaultBillTypesToEmpty_whenNotSet`;
  - `shouldRenderUsablePatientAndInvoiceLinks_whenTheStatusReportListsABill`;
  - Task 28's `submitForm` cases.

  Manual: on the dev status page with a one-row result, the "Action" header link ticks that row.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): truthful ALL box and single-row select-all on billing status (#7154 C8)"` with the view model, the JSP and the 3 test files.

## Part E: reports and billing setup

### Task 32: GST report bill selection and date window (C4)

**Items:** C4 — the GST report leaves out GST charged on the end date, lists and totals a bill twice when it has two `provider_no` ext rows, and lists deleted bills and bills switched away from third party. **Keep:** none.

**Decision defaults:** C4-1: only bills whose claim header pay program matches `BillingOnConstants.BILLINGMATCHSTRING_3RDPARTY` (`PAT|OCF|ODS|CPP|STD|IFH`) count; status `D` bills are left out and every other status stays; the end date is inclusive.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/GstReportService.java` (constructor :59-65, `getGST` :67-96)
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingONExtDaoImpl.java` (`find(Integer, String, Date, Date)` :274-283)
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingONExtDao.java` (Javadoc for `find` :87)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/GstReportServiceUnitTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/dao/BillingONExtDaoIntegrationTest.java` (existing)

**Interfaces:**
- Consumes: nothing new.
- Produces: `public GstReportService(BillingONExtDao dao, DemographicManager demographicManager, BillingServiceDao billingServiceDao, BillingONCHeader1Dao billingONCHeader1Dao)`; `BillingONExtDao.find(Integer billingNo, String key, Date start, Date end)` now matches `dateTime >= start AND dateTime < end` (end exclusive). `getGST` keeps its signature.

- [ ] **Step 1: Write the failing tests** in `GstReportServiceUnitTest` (`@Tag("unit") @Tag("billing")`, plain Mockito like `BillingOnLookupServiceUnitTest`, `LoggedInInfo` null). Shared fixture: `dao.find("provider_no", "100")` returns one ext row with billingNo 5; `headerDao.find(Integer.valueOf(5))` returns a header with status "O" and payProgram "PAT" (stub with an `Integer`: the service calls the `find(Object)` overload, not `find(int)`); `dao.find(eq(5), eq("gst"), any(), any())` returns one row (value "1.30", demographicNo 7, dateTime 2026-02-28 14:30); `dao.find(eq(5), eq("total"), any(), any())` returns one row with value "11.30".
  - `shouldListEachBillOnce_whenProviderHasSeveralProviderNoRows` — `provider_no` returns two rows, both billingNo 5; expect one result with gst "1.30" and total "11.30", and `find(eq(5), eq("gst"), any(), any())` called exactly once.
  - `shouldSkipBill_whenClaimHeaderIsDeleted` — header status "D"; expect an empty list and `find(any(), eq("gst"), any(), any())` never called.
  - `shouldSkipBill_whenPayProgramIsNotThirdParty` — bills 5 (payProgram "HCP") and 6 (payProgram null); expect an empty list and no "gst" call.
  - `shouldSkipBill_whenClaimHeaderIsMissing` — `headerDao.find(Integer.valueOf(5))` returns null; expect an empty list.
  - `shouldQueryUpToDayAfterEndDate_whenEndDateGiven` — `getGST(null, "100", "2026-02-01", "2026-02-28")`; capture the date arguments of the "gst" and the "total" calls; start equals `ConversionUtils.fromDateString("2026-02-01")`, end equals `ConversionUtils.fromDateString("2026-03-01")` for both keys.
  - `shouldPassNullEnd_whenEndDateIsBlank` — endDate ""; the captured "gst" end is null (unchanged behaviour: no rows).
  - In `BillingONExtDaoIntegrationTest` add `shouldReturnRowCreatedOnLastDay_whenEndIsExclusiveNextDay` — persist two "gst" ext rows for `parentHeader.getId()`: value "1.30" dated 2026-02-28 14:30, and value "2.60" dated 2026-03-01 00:00:00.000; `hibernateTemplate.flush()`; `find(id, "gst", 2026-02-01, 2026-03-01)` returns exactly the "1.30" row, and `find(id, "gst", 2026-02-01, 2026-02-28)` is empty.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='GstReportServiceUnitTest,BillingONExtDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL — `GstReportServiceUnitTest` does not compile (no four-argument constructor); the integration test gets two rows (`<=` also matches the row at 2026-03-01 00:00).
- [ ] **Step 3: Implement.**
  - `GstReportService`: add the `BillingONCHeader1Dao` constructor parameter (Spring wires by constructor; no `new GstReportService(` exists in `src`).
  - Collect billing numbers into a `LinkedHashSet<Integer>` (first-seen order, no duplicates).
  - `Date start = ConversionUtils.fromDateString(startDate)`; `Date endExclusive` = `fromDateString(endDate)` plus one calendar day (`Calendar.add(Calendar.DAY_OF_MONTH, 1)`, local midnight), or null when the parse gives null. Pass `start`/`endExclusive` to both the "gst" and the "total" lookups.
  - Per billing number: `header = billingONCHeader1Dao.find(billingNo)`; skip unless `header != null && !header.isDeleted() && header.getPayProgram() != null && header.getPayProgram().matches(BillingOnConstants.BILLINGMATCHSTRING_3RDPARTY)`. No logging of skipped bills.
  - `BillingONExtDaoImpl.find`: change `b.dateTime <= ?4` to `b.dateTime < ?4`. Javadoc on the interface method: "`start` inclusive, `end` exclusive; pass the day after the last reported day."
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='GstReportServiceUnitTest,BillingONExtDaoIntegrationTest,GstReportViewModelAssemblerUnitTest,GstReportViewModelUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `BillingONExtDaoIntegrationTest.shouldReturnNonNullResult_whenFindingByBillingNoKeyAndDateRange` (:413-421).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): GST report counts each third-party bill once through the end date (#7154 C4)"` with `GstReportService.java`, `BillingONExtDaoImpl.java`, `BillingONExtDao.java`, `GstReportServiceUnitTest.java`, `BillingONExtDaoIntegrationTest.java`.

### Task 33: EA error report provider filter (C6)

**Items:** C6 — the "All Providers" EA error report lists every EA row in the date range, including rows of inactive and unknown providers, because the provider filter is built and then dropped. **Keep:** the single-provider overload `findByMagic(String, String, String, Date, Date, String)` (:113-131) is unchanged.

**Decision defaults:** C6-1: a provider with a null or blank OHIP number is skipped; when no provider remains, the search returns an empty list instead of all rows.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingONEAReportDaoImpl.java` (`findByMagic(List<BillingProviderDto>, Date, Date, String)` :133-165)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/dao/BillingONEAReportDaoIntegrationTest.java` (existing, nested `QueryOperations`)

**Interfaces:**
- Consumes: nothing new.
- Produces: no signature change.

- [ ] **Step 1: Write the failing tests** in `BillingONEAReportDaoIntegrationTest.QueryOperations`. Shared fixture: three rows from `createReport(n)` (n = 1, 2, 3) with providerOHIPNo "111111", "222222", "333333", groupNo "0000", specialty "00", codeDate 2026-03-04, each `dao.persist`-ed. Query window 2026-03-01 to 2026-03-31, reportName "". DTOs are `new BillingProviderDto()` with `setOhipNo`, `setBillingGroupNo("0000")`, `setSpecialtyCode("00")`.
  - `shouldReturnOnlyListedProviders_whenFindingByProviderList` — DTOs 111111 and 222222; expect exactly two rows, OHIP numbers {"111111", "222222"}.
  - `shouldReturnEmpty_whenNoProviderHasOhipNumber` — one DTO with ohipNo null; expect an empty list.
  - `shouldIgnoreProviderWithBlankOhipNumber_whenOthersAreListed` — DTOs with ohipNo "" and "111111"; expect exactly one row, OHIP "111111" (the blank provider must not widen to every 0000/00 row).
  - `shouldReturnEmpty_whenProviderListIsEmpty` — `List.of()`; expect an empty list.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingONEAReportDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL in all four (each returns the three rows: the provider clause is never added).
- [ ] **Step 3: Implement.**
  - Delete the unused `providerAppender` and the `hasProviderData` branch.
  - For each DTO at index i: skip it when `getOhipNo()` is null or `isBlank()`; otherwise build `pa` with the three existing `:ohipNo`+i, `:billingGroupNo`+i, `:specialtyCode`+i clauses and call `providerSubclauseAppender.or(pa)` (the `ParamAppender` overload merges the parameters; `QueryAppender.or` adds the parentheses).
  - If `providerSubclauseAppender.getWhereClause().isEmpty()` after the loop, return `new ArrayList<>()` without querying. Otherwise `appender.and(providerSubclauseAppender)` before the date clauses. Stays parameterized.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingONEAReportDaoIntegrationTest,BillingOnErrorReportServiceIntegrationTest,BillingOnErrorReportServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldFindReports_byMagicParameters` (:146-165, generated DTOs, still empty).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): EA error report keeps the provider filter (#7154 C6)"` with `BillingONEAReportDaoImpl.java`, `BillingONEAReportDaoIntegrationTest.java`.

### Task 34: Visit report visit types and "other" facility count (C10)

**Items:** C10 — the visit report page fails with an error when a billed visit has a null or blank visit type, and the LK "other" count leaves out claims with no facility number. **Keep:** "other" still means visit type not `00`; a NULL visit type is still not counted as "other".

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/report/data/VisitReportData.java` (`getCreatorCount` :63-97, `getApptProviderCount` :99-133)
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/dao/BillingONCHeader1DaoImpl.java` (`count_larrykain_other` :448-463)
- Test: `src/test/java/io/github/carlos_emr/carlos/report/data/VisitReportDataUnitTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/dao/BillingONCHeader1DaoIntegrationTest.java` (existing, nested `CountLarrykainOther` :774-797)

**Interfaces:**
- Consumes: nothing new.
- Produces: package-private `static String[] toVisitCounts(List<Object[]> rows)` in `VisitReportData`; no DAO signature change.

- [ ] **Step 1: Write the failing tests** in `VisitReportDataUnitTest` (`@Tag("unit") @Tag("billing")`, no base class):
  - `shouldSkipUnusableVisitTypes_whenCountingVisits` — rows `[null,3L]`, `["",4L]`, `["  ",8L]`, `["02",5L]`, `["0x",1L]`, `["09",2L]`, `["0-",6L]`; expect exactly `["0","0","5","0","0","0"]`.
  - `shouldUseLastDigit_forTwoCharacterVisitType` — row `["05",7L]`; expect index 5 "7" and the other five "0".
  - In `CountLarrykainOther` add `shouldCountClaimWithNullFacility_whenCountingOtherVisits` — persist `createHeader(DEMO_NO, PROVIDER_NO, "O", today)` with visitType "02" and faciltyNum null, and a second with visitType "02" and faciltyNum "F001"; `entityManager.flush()`; `count_larrykain_other("F001","F002","F003","F004","F005", yesterday, nextWeek).get(0)` equals `1L`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='VisitReportDataUnitTest,BillingONCHeader1DaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL — the unit test does not compile (no `toVisitCounts`); the integration test gets 0 (`NULL <> 'F001'` is unknown).
- [ ] **Step 3: Implement.**
  - `toVisitCounts`: start from six "0" entries. For each row: trim `row[0]` (null counts as blank); skip the row when blank or when its last character is not `0`-`5`; otherwise put `String.valueOf(row[1])` at that digit's index. Both getters call it; the `isNewONbilling`/`SpringUtils` lookups stay as they are.
  - Two groups that map to the same index still overwrite each other (out of scope, as today).
  - `count_larrykain_other` JPQL facility clause becomes `(b.faciltyNum is null or (b.faciltyNum<>?1 and b.faciltyNum<>?2 and b.faciltyNum<>?3 and b.faciltyNum<>?4 and b.faciltyNum<>?5))`; parameters unchanged.
  - Do not log skipped visit types.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: the Step 2 command. Expected: PASS, including `CountLarrykainOther.shouldReturnCount_ofOtherVisitBillings` and #7166's `shouldReturnOnlyBillsOfTheLocation_whenFindByMagicGivenVisitLocation`.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): visit report survives blank visit types and counts claims with no facility (#7154 C10)"` with `VisitReportData.java`, `BillingONCHeader1DaoImpl.java`, `VisitReportDataUnitTest.java`, `BillingONCHeader1DaoIntegrationTest.java`.

### Task 35: Private code edit keeps GST flag and service date (D1)

**Items:** D1 — editing a private billing code saves its GST flag as off unless the user re-ticks it, and the issued date is always empty, so every edit forces the date to be picked again. **Keep:** private codes keep one row per code; the add path still stores GST only for a posted "1".

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/ServiceCodePersister.java` (`updateCodeByName` :80-92; new `parseGstFlag`)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnEditPrivateCodeViewModelAssembler.java` (`handleSearch` :123-143, line :136)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONEditPrivateCode.jsp` (`setfocus` :50-63, checkbox :206, hidden :208, date :215-216, listener :237-239)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/ServiceCodePersisterUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnEditPrivateCodeViewModelAssemblerUnitTest.java` (new)

**Interfaces:**
- Consumes: nothing new.
- Produces: `private static Boolean parseGstFlag(String raw)` in `ServiceCodePersister`; `formFields["gstFlag"]` is now always "1" or "0" after a search hit.

- [ ] **Step 1: Write the failing tests** in `ServiceCodePersisterUnitTest`:
  - `shouldStoreTrue_whenEditPostsGstFlagOn` — `@ValueSource(strings = {"1", "true"})`; one row with gstFlag false; `updateCodeByName("_X1", "Desc", "10.00", "0.00", "2026-01-15", value)`; the merged row's `getGstFlag()` is TRUE.
  - `shouldStoreFalse_whenEditPostsGstFlagOff` — `@ValueSource(strings = {"0", "false"})`; row gstFlag true; flag becomes FALSE.
  - `shouldKeepStoredFlag_whenEditPostsNoUsableGstFlag` — `@NullAndEmptySource @ValueSource(strings = {"on"})`; row gstFlag true; flag stays TRUE and the row is still merged with description "Desc".
  - In `BillingOnEditPrivateCodeViewModelAssemblerUnitTest` (`@Tag("unit") @Tag("billing")`, plain Mockito, `MockHttpServletRequest` with submit "Search", service_code "X1"; `ServiceCodeLoader` mock, `getPrivateBillingCodeDesc()` returns `List.of()`):
  - `shouldRenderGstFlagAsOneOrZero_whenStoredFlagLoaded` — `@CsvSource({"true,1", "false,0", "null,0"})`; `getBillingCodeAttr("_X1")` returns `new BillingCodeAttribute("_X1", "Desc", "10.00", "0.00", "2026-01-15", stored)`; `getFormFields()` has gstFlag = expected and billingservice_date "2026-01-15".
  - `shouldRenderStoredGstFlagAndDate_forPageContract` — `billingONEditPrivateCode.jsp` text contains `formFields[\"billingservice_date\"]` inside the date input's value and `<c:if test="${gstChecked}">checked</c:if>`, and no longer contains `value="" id="gstFlag"`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='ServiceCodePersisterUnitTest,BillingOnEditPrivateCodeViewModelAssemblerUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL in `shouldStoreTrue…("1")`, `shouldKeepStoredFlag…` (stored false), `shouldRenderGstFlagAsOneOrZero…` ("true" rendered) and the page-contract test.
- [ ] **Step 3: Implement.**
  - `parseGstFlag`: null gives null; otherwise switch on `raw.trim()`: "1" and "true" give TRUE, "0" and "false" give FALSE, anything else null. Exact case (no `equalsIgnoreCase`, which SpotBugs flags as `IMPROPER_UNICODE`).
  - `updateCodeByName`: per row, `Boolean f = parseGstFlag(gstFlag); if (f != null) b.setGstFlag(f);`. Signature and other fields unchanged. `addCodeByStr` unchanged.
  - Assembler `handleSearch`: `formFields.put("gstFlag", "true".equals(attr.gstFlag()) ? "1" : "0")`. Do not change `ServiceCodeLoader` (shared; `ServiceCodeLoaderUnitTest` pins "false").
  - JSP: `<c:set var="gstChecked" value="${privateCodeModel.formFields['gstFlag'] == '1'}"/>` before the checkbox; checkbox gets `<c:if test="${gstChecked}">checked</c:if>`; hidden `gstFlag` value `<carlos:encode value='${gstChecked ? "1" : "0"}' context='htmlAttribute'/>`; date input value `<carlos:encode value='${privateCodeModel.formFields[\"billingservice_date\"]}' context='htmlAttribute'/>` (flatpickr reads it). Delete the gst branch :54-62 from `setfocus()` and call `setfocus()` inside the existing `DOMContentLoaded` listener. No scriptlets. Messages stay English constants (page already hard-codes English).
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='ServiceCodePersisterUnitTest,BillingOnEditPrivateCodeViewModelAssemblerUnitTest,ServiceCodeLoaderUnitTest,BillingOnEditPrivateCodeButtonValuesUnitTest,PrivateBillingCodeCreationIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldMergeEachMatchingRow_whenUpdateCodeByName` (:73, posts "true"), `shouldPersistNewCode_whenAddCodeByStr` (:102) and `shouldUpdatePrivateCodeAndReturnMutationState_whenSavingPrivateCodeEdit` (:271).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): editing a private code keeps its GST flag and shows its date (#7154 D1)"` with `ServiceCodePersister.java`, `BillingOnEditPrivateCodeViewModelAssembler.java`, `billingONEditPrivateCode.jsp`, `ServiceCodePersisterUnitTest.java`, `BillingOnEditPrivateCodeViewModelAssemblerUnitTest.java`.

### Task 36: Manage Billing Form bill-type load and add rules (D4)

**Items:** D4 — on Manage Billing Form, a service type name containing `&`, `#`, `+` or `%` loads the wrong bill type, a failed load writes the server's error page into the panel, and the add form's server accepts any type id (including empty), any length and any bill type, failing with a bare 500 on a long bill type. **Keep:** existing billing forms are not re-validated; the add form still posts to `DbManageBillingformAdd` (struts-billing.xml:628); the duplicate-id message.

**Decision defaults:** D4-1: the bill type must be one of the page's option values (`no`, `ODP`, `WCB`, `NOT`, `IFH`, `PAT`, `OCF`, `ODS`, `CPP`, `STD`).

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ManageBillingFormAdd2Action.java` (`execute` :103-170)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/manageBillingform.jsp` (`manageType` :93-104; message var before the script :46)
- Modify: `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/ManageBillingFormAdd2ActionUnitTest.java` (new)

**Interfaces:**
- Consumes: nothing new.
- Produces: i18n key `billing.manageBillingform.msgLoadBillTypeFailed`; JS variable `msgLoadBillTypeFailed` in `manageBillingform.jsp`.

- [ ] **Step 1: Write the failing tests** in `ManageBillingFormAdd2ActionUnitTest` (`@Tag("unit") @Tag("billing")`, extends `CarlosUnitTestBase`, static mocks of `ServletActionContext` and `LoggedInInfo` exactly as `ManageBillingFormBillTypeSave2ActionUnitTest`; construct with `new ManageBillingFormAdd2Action(securityInfoManager, ctlBillingServiceDao, billingFormConfigurationService)` after the static mocks; POST; `_admin.billing w` granted; valid base fields typeid "Z01", type "Test Form", group1-3 "G1"/"G2"/"G3", billtype "no"; `findByServiceTypeId("Z01")` returns empty). Each refusal asserts the result `NONE`, a redirect starting `/billing/CA/ON/ManageBillingform?errorMessage=`, and `verifyNoInteractions(billingFormConfigurationService)`:
  - `shouldRedirectWithError_whenTypeIdIsNotOneToThreeLettersOrDigits` — `@ValueSource(strings = {"A&B", "", "ABCD", "A B"})`; redirect contains `errorMessage=Error%3A+Service+Type+ID+must+be+1+to+3+letters+or+digits.`
  - `shouldRedirectWithError_whenDescriptionBreaksLimit` — `@MethodSource`: type "x".repeat(151); type "Bad\tName"; group1 "x".repeat(31); group2 "x".repeat(31); group3 "x".repeat(31); redirect contains `errorMessage=Error%3A+Type+Description+must+be+at+most+150+characters`.
  - `shouldRedirectWithError_whenBillTypeIsNotOffered` — `@ValueSource(strings = {"XXXXXX", "", "pat"})`; redirect contains `errorMessage=Error%3A+Invalid+bill+type.`
  - `shouldAddBillingForm_whenAllFieldsValid` — base fields; `addBillingForm` called once with three services whose `getServiceType()` is "Z01", a seed whose `getServiceType()` is "Z01", and a null bill type; redirect equals `/billing/CA/ON/ManageBillingform`.
  - `shouldAddBillingForm_whenDescriptionsAreAtMaximumLength` — type "x".repeat(150), groups "y".repeat(30), billtype "PAT"; `addBillingForm` called once with a `CtlBillingType` whose bill type is "PAT".
  - `shouldEncodeBillTypeRequestAndReportFailure_forPageContract` — `manageBillingform.jsp` text contains `new URLSearchParams(`, `if (!response.ok)` and `carlos:forJavaScript(msgLoadBillTypeFailed)`, and not `"type_id=" + stype`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='ManageBillingFormAdd2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL in the three refusal tests (the action adds the form) and the page-contract test.
- [ ] **Step 3: Implement.**
  - Constants: `TYPE_ID = Pattern.compile("[A-Za-z0-9]{1,3}")`; `CONTROL_CHARACTER = Pattern.compile("\\p{Cntrl}")`; `ALLOWED_BILL_TYPES = Set.of("no","ODP","WCB","NOT","IFH","PAT","OCF","ODS","CPP","STD")`; messages `"Error: Service Type ID must be 1 to 3 letters or digits."`, `"Error: Type Description must be at most 150 characters and Group Descriptions at most 30, without line breaks or other control characters."`, `"Error: Invalid bill type."` (English literals like the existing ones; none echoes the type id).
  - Order in `execute`: existing required-field check, then type id, then descriptions (helper `fits(value, max)` = length ≤ max and no control character; type 150, each group 30), then bill type, then the existing duplicate check. Each refusal uses `redirectWithError(...)` and returns `NONE`.
  - JSP: add `<fmt:message var="msgLoadBillTypeFailed" key="billing.manageBillingform.msgLoadBillTypeFailed"/>` before the `<script>`, `var msgLoadBillTypeFailed = '${carlos:forJavaScript(msgLoadBillTypeFailed)}';` inside it, and replace the body of `manageType` (keep `showManageType(true)`):
    ```js
    var url = "${pageContext.request.contextPath}/billing/CA/ON/ManageBillingformBilltype";
    var params = new URLSearchParams({type_id: stype, type_name: stype_name});
    fetch(url + "?" + params.toString(), {method: "get"})
        .then(function (response) { if (!response.ok) { throw new Error(String(response.status)); } return response.text(); })
        .then(function (html) { document.getElementById("manage_type").innerHTML = html; })
        .catch(function () { document.getElementById("manage_type").textContent = msgLoadBillTypeFailed; });
    ```
  - i18n, after `billing.manageBillingform.btnManage.msgRequiredField` (en :5873, es :8615, fr :8170, pl :9326, pt_BR :5395):
    - en `The bill type could not be loaded. Reload the page and try again.`
    - es `No se pudo cargar el tipo de factura. Vuelva a cargar la página e inténtelo de nuevo.`
    - fr `Le type de facturation n’a pas pu être chargé. Rechargez la page et réessayez.`
    - pl `Nie udało się wczytać typu rozliczenia. Odśwież stronę i spróbuj ponownie.`
    - pt_BR `Não foi possível carregar o tipo de cobrança. Recarregue a página e tente novamente.`
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='ManageBillingFormAdd2ActionUnitTest,UntestedBillingActionPrivilegeUnitTest,Consolidated3043FieldShimRegressionUnitTest,MutatorActionGetRejectionContractUnitTest,JspOutputEncodingPolicyUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` and `bash scripts/check-i18n-properties.sh` Expected: PASS. Manual browser check on Manage Billing Form: a service type named `A&B #1` loads its bill type; with the bill-type route returning 403 the panel shows the new message.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): Manage Billing Form encodes bill-type requests and checks new form input (#7154 D4)"` with `ManageBillingFormAdd2Action.java`, `manageBillingform.jsp`, the five `oscarResources_*.properties`, `ManageBillingFormAdd2ActionUnitTest.java`.

### Task 37: Manage Billing Form premium list (D7)

**Items:** D7 — the premium tab of Manage Billing Form never shows the last 1-3 active premium codes (none at all when there are three or fewer), shows a code once per fee row, and hides codes that have no fee row, so those codes cannot be deleted. **Keep:** `ManageBillingFormPremiumDelete2Action` is unchanged; rows of three.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/dao/CtlBillingServicePremiumDaoImpl.java` (`search_ctlpremium` :70-76)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/ManageBillingFormViewModelAssembler.java` (`buildPremiumDeleteRows` :167-207)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/manageBillingform_premium.jspf` (cells :68-75)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/ManageBillingFormViewModelAssemblerUnitTest.java` (new)
- Test: `src/test/java/io/github/carlos_emr/carlos/commn/dao/CtlBillingServicePremiumDaoIntegrationTest.java` (existing)

**Interfaces:**
- Consumes: nothing from Task 36 (different files; `manageBillingform.jsp` as Task 36 left it).
- Produces: `buildPremiumDeleteRows()` becomes package-private (no other signature change).

- [ ] **Step 1: Write the failing tests** in `ManageBillingFormViewModelAssemblerUnitTest` (`@Tag("unit") @Tag("billing")`, plain Mockito; call `buildPremiumDeleteRows()` directly so `CarlosProperties` is not touched; `CtlBillingServicePremium` fixtures with `setServiceCode`):
  - `shouldListEveryActivePremiumCodeOnce_whenCodesHaveSeveralFeeRows` — `findByStatus("A")` returns D001D, A001A, B001B, A001A, C001C; `search_ctlpremium("A")` returns (A001A,"New"), (A001A,"Old"), (B001B,"B desc"), (C001C,"C desc"), (D001D,"D desc"); expect two rows: `(A001A,"New",B001B,"B desc",C001C,"C desc")` and `(D001D,"D desc","","","","")`.
  - `shouldShowAllCodes_whenFewerThanFourActive` — codes A001A, B001B with one fee row each; expect one row `(A001A,…,B001B,…,"","")`.
  - `shouldListPremiumCode_whenItHasNoFeeRow` — `findByStatus` returns E001E, `search_ctlpremium` returns nothing; expect one row `(E001E,"","","","","")`.
  - `shouldSkipEmptyPremiumCells_forPageContract` — `manageBillingform_premium.jspf` contains `<c:if test="${not empty row.code2}">` and `<c:if test="${not empty row.code3}">`.
  - In `CtlBillingServicePremiumDaoIntegrationTest` add `shouldOrderByCodeThenNewestFeeDate_whenSearchingPremium` — autowire `BillingServiceDao`; persist `BillingService` rows for code "Z900A" dated 2025-01-01 ("Older") and 2026-01-01 ("Newer"), and an active (`status "A"`) premium for "Z900A"; the first `search_ctlpremium("A")` row with code "Z900A" has description "Newer".
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='ManageBillingFormViewModelAssemblerUnitTest,CtlBillingServicePremiumDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL (method is private / rows dropped; the integration order is unspecified, so "Newer" is not guaranteed first; the page-contract test fails).
- [ ] **Step 3: Implement.**
  - DAO JPQL: append `order by b.serviceCode, c.billingserviceDate desc`. Signature unchanged.
  - Assembler: `descByCode` = `LinkedHashMap` filled by `putIfAbsent(serviceCode, nullToEmpty(description))` over `search_ctlpremium("A")` (first = newest). Codes = distinct `getServiceCode()` of `findByStatus("A")`, sorted (`TreeSet`). Emit `PremiumDeleteRow`s in chunks of three; `code2/desc2` and `code3/desc3` are "" past the end; a code with no fee row has desc "". Delete the array cap and the `rCount - 3` loop. Both DAO methods return `getResultList()`; drop the null guards.
  - jspf: wrap the checkbox and texts of the second and third cells (keep the `<td>`s) in `<c:if test="${not empty row.code2}">` / `<c:if test="${not empty row.code3}">`, so no empty `service` checkbox is posted.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='ManageBillingFormViewModelAssemblerUnitTest,CtlBillingServicePremiumDaoIntegrationTest,ManageBillingFormService2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldReturnMatchingPremiums_whenSearchingByServiceCode`.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): Manage Billing Form lists every premium code once (#7154 D7)"` with `CtlBillingServicePremiumDaoImpl.java`, `ManageBillingFormViewModelAssembler.java`, `manageBillingform_premium.jspf`, `ManageBillingFormViewModelAssemblerUnitTest.java`, `CtlBillingServicePremiumDaoIntegrationTest.java`.

### Task 38: GST control whole-number rate (D5)

**Items:** D5 — on Manage GST Control, "5.5" is saved as 55 and "-5" as 5 (the page strips every non-digit before posting), and the server saves any number, including negative and over-100 rates. **Keep:** whole-number rates (`gstControl.gstPercent int(3)`); #7166's `#gstControlErrors` block (`gstControl.jsp` :54-60) and its `NOT_SAVED_MESSAGE` for blank and unreadable input (`GstControl2Action` :56-57).

**Decision defaults:** D5-1: a rate is a whole number from 0 to 100. The error display (the CARLOS-only #7141 D5 part) is already done by #7166 (cc560ed1e3); this task adds no second error block and no i18n key, and refuses with the existing `NOT_SAVED_MESSAGE`.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/GstControl2Action.java` (`execute` :76-105)
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/service/GstSettingsService.java` (`setCurrentPercent` :64-70)
- Modify: `src/main/webapp/WEB-INF/jsp/admin/gstControl.jsp` (script :40-48, input :65-66, submit :70)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/GstControl2ActionUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/service/GstSettingsServiceUnitTest.java` (existing)

**Interfaces:**
- Consumes: #7166's `GstControl2Action.NOT_SAVED_MESSAGE` and the test's `NOT_SAVED`, `newService()`, `newAction(service, method, percent)`.
- Produces: `GstSettingsService.setCurrentPercent(BigDecimal)` throws `IllegalArgumentException("GST percent must be a whole number from 0 to 100")` for null, negative, above 100 or fractional values.

- [ ] **Step 1: Write the failing tests** in `GstControl2ActionUnitTest`:
  - `shouldPersist_whenPercentIsWholeNumberFromZeroToHundred` — `@ValueSource(strings = {"0", "13", "100"})`, POST; `getActionErrors()` is empty and `setCurrentPercent(new BigDecimal(value))` is called once.
  - `shouldAddErrorAndNotPersist_whenPercentIsNotWholeNumberFromZeroToHundred` — `@ValueSource(strings = {"101", "-1", "5.5", "1000", "1e2"})`, POST; `getActionErrors()` contains exactly `NOT_SAVED`; `setCurrentPercent` never called.
  - `shouldNotRewriteEnteredPercent_forPageContract` — `gstControl.jsp` contains neither `extractNums`, `submitcheck` nor `replace(/\D/g`, and contains `inputmode="numeric"`.
  - In `GstSettingsServiceUnitTest`: `shouldThrow_whenPercentIsNotWholeNumberFromZeroToHundred` — `@ValueSource(strings = {"7.5", "-1", "101"})`; `IllegalArgumentException` with message "GST percent must be a whole number from 0 to 100", `merge` never called. `shouldThrow_whenPercentIsNull`. `shouldStorePercent_whenWholeNumberAtBoundaryOrWithZeroFraction` — `@ValueSource(strings = {"0", "100", "7.00"})`; each row merged with that value.
  - Update `shouldUpdateAllRows_whenSettingPercent` (:94-106): set and assert `"13"` instead of `"7.50"`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='GstControl2ActionUnitTest,GstSettingsServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL for "101", "-1", "5.5", "1000" and "1e2" (persisted), the page-contract test, and the service throw tests.
- [ ] **Step 3: Implement.**
  - Action: `private static final Pattern WHOLE_PERCENT = Pattern.compile("\\d{1,3}")`. In the POST branch: blank stays `NOT_SAVED_MESSAGE`; else if `!WHOLE_PERCENT.matcher(v).matches() || Integer.parseInt(v) > 100`, `addActionError(NOT_SAVED_MESSAGE)`; else `setCurrentPercent(new BigDecimal(v))`. Remove the `try`/`catch (NumberFormatException)`: after the pattern it cannot be reached and would leave a dead branch. `NOT_SAVED_MESSAGE` text unchanged.
  - Service: before the loop, throw the `IllegalArgumentException` when `percent == null`, `percent.signum() < 0`, `percent.compareTo(BigDecimal.valueOf(100)) > 0` or `percent.stripTrailingZeros().scale() > 0` (defence in depth; the action never sends such a value).
  - JSP: delete the script block :40-48 and `onclick="submitcheck()"` on the submit (:70); add `inputmode="numeric"` to the input. Do not add a `pattern` attribute: the browser would show its own message instead of `#gstControlErrors`.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='GstControl2ActionUnitTest,GstSettingsServiceUnitTest,GstControlDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including #7166's `shouldAddError_whenPostedPercentIsBlank`, `shouldAddNoError_whenRequestIsGet`, `shouldRenderActionErrors_forPageContract`, `shouldReturnValidationError_insteadOfThrowingForInvalidGstPercent` and `shouldNotPersistGstPercent_whenRequestIsGet`, and `shouldNotMerge_whenTableIsEmpty` ("5.00").
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): GST control saves only whole-number rates from 0 to 100 (#7154 D5)"` with `GstControl2Action.java`, `GstSettingsService.java`, `gstControl.jsp`, `GstControl2ActionUnitTest.java`, `GstSettingsServiceUnitTest.java`.

### Task 39: Service code edit targets the chosen fee row (D6)

**Items:** D6 — on Manage Billing Service Code, editing an older fee row saves its values over the newest row; a stale or crafted row id edits another code's row; a refused add (same issue date) has already saved a percentage-limit row, and the next Save after it updates the newest row instead of the same-date one; after any save message the style list shows only "None" and the next Save clears the code's style. **Keep (F9 is not a defect):** `AddEditServiceCode2Action` refuses GET only when `action` is non-blank (:83-96), unchanged.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/ServiceCodePersister.java` (`findSubmittedBillingService` :327-337, `handleAddSubmit` :339-393, `populatePropFromRequest` :440-447) — as left by Task 35
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/AddEditServiceCodeViewModelAssembler.java` (`applyMutationResult` :122-129, `handleSingleEdit` :165-195)
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/ON/addEditServiceCode.jsp` (:207)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/ServiceCodePersisterUnitTest.java` (existing, with Task 35's tests)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/AddEditServiceCodeViewModelAssemblerUnitTest.java` (existing)

**Interfaces:**
- Consumes: Task 35's `ServiceCodePersister` (disjoint region).
- Produces: same-date refusal `AddEditServiceCodeResult.codes()` = `{issueDate: existingRowId}`; refusal `prop` carries `displaystyle`. No signature change.

- [ ] **Step 1: Write the failing tests.** Request argument order: `(submitFrm, action, serviceCode, billingserviceNo, description, value, percentage, billingserviceDate, terminationDate, sliFlag, servicecodeStyle, min, max)`; base edit request `("Save","editA001A","A001A", no, "New description","12.34","10","2026-05-01","9999-12-31", true, style, "01","09")`. In `ServiceCodePersisterUnitTest`:
  - `shouldRefuseEdit_whenRowIdBelongsToAnotherCode` — no "17", style "3,color:red;"; `dao.find(17)` returns a row with serviceCode "B002B"; alert "error", message contains "is not updated", action "editA001A", `prop` displaystyle "3", `merge` never called, `verifyNoInteractions(percLimitDao)`.
  - `shouldRefuseEdit_whenRowIdDoesNotExist` — no "18", `dao.find(18)` returns null; alert "error", no merge.
  - `shouldRefuseEdit_whenNoRowIdAndCodeHasSeveralRows` — no null, style null; `findByServiceCode("A001A")` returns two rows; alert "error", no merge, `prop` has no "displaystyle".
  - `shouldEditOnlyRow_whenNoRowIdAndCodeHasOneRow` — no "", style "-1,None"; one row; alert "success" and that row's description "New description", merged once.
  - `shouldNotPersistPercLimit_whenSameDateEntryExists` — add request `("Add Service Code","addA003A","A003A",null,"Dup","33.00","50","2026-01-01","9999-12-31",false,"-1","10.00","90.00")`; `findByServiceCodeAndDate` returns a row with `setBillingserviceNo(42)` dated 2026-01-01; `percLimitDao.persist` never called, message contains "entry for this Issue Date", `codes()` equals `{"2026-01-01":"42"}`.
  - Update `shouldReturnDuplicateDateResultAndNotPersistService_whenAddEditAddFindsSameDate` (:253): give `duplicate` `setBillingserviceNo(7)` and date 2026-05-01 (otherwise `getId()` is null), and assert `codes()` equals `{"2026-05-01":"7"}`.
  - In `AddEditServiceCodeViewModelAssemblerUnitTest`: `shouldListAllRowsAndSelectChosen_whenEditingSingleOlderRow` — params action "single1", service_code "A001A", billingservice_no "1"; `find(1)` returns row id 1 (A001A, 2025-01-01); `findByServiceCode("A001A")` returns [row id 2 (2026-01-01), row id 1]; `getCodes()` has exactly ("2026-01-01","2"), ("2025-01-01","1") in that order, `prop` billingservice_date "2025-01-01", action "editA001A".
  - `shouldRenderNoRow_whenChosenRowBelongsToAnotherCode` — `find(1)` returns a "B002B" row; `getCodes()` empty, action "search", `findByServiceCode` never called.
  - `shouldReloadCssStyles_whenRenderingMutationResult` — `cssStylesDao.findAll()` returns one style id 3 name "warning"; `assemble(req, null, new AddEditServiceCodeResult("error","msg","editA001A","",new Properties(),Map.of()))`; `getCssStyles()` has one entry with id "3".
  - `shouldPostRowIdWheneverOneRowExists_forPageContract` — `addEditServiceCode.jsp` contains `fn:length(addEditModel.codes) > 0` and not `fn:length(addEditModel.codes) > 1`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='ServiceCodePersisterUnitTest,AddEditServiceCodeViewModelAssemblerUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL in the another-code, several-rows, same-date, single-row-listing, other-code-render, CSS and page-contract tests.
- [ ] **Step 3: Implement.**
  - `findSubmittedBillingService`: with an id, return the row only when it is non-null and `request.serviceCode().equals(bs.getServiceCode())`, else null; without an id, return the row only when `findByServiceCode` has exactly one row, else null. Null keeps the existing refusal text (:300-305); no new message.
  - `handleAddSubmit`: move the `BillingPercLimit` persist (:368-375) after the same-date check, just before `dao.persist(bs)`; type the list `List<BillingService>` (drop the raw type and `@SuppressWarnings`); the refusal returns `Map.of(MyDateFormat.getMyStandardDate(existing.getBillingserviceDate()), existing.getId().toString())` for `existing = scadList.get(0)`.
  - `populatePropFromRequest`: when `servicecodeStyle()` is non-null and does not start with "-1", set `displaystyle` to the part before the first ",".
  - Assembler `handleSingleEdit`: add `serviceCode.equals(bs.getServiceCode())` to the row check; on a match put every `findByServiceCode(serviceCode)` row into `codes` (same loop as `handleSearch` :138-142) and fill `prop` from the chosen row. `applyMutationResult`: add `state.cssStyles = loadCssStyles();`.
  - JSP :207: `fn:length(addEditModel.codes) > 0`, so a single row posts its id. Any new message text stays constants plus `SafeEncode.forHtml`.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='ServiceCodePersisterUnitTest,AddEditServiceCodeViewModelAssemblerUnitTest,AddEditServiceCode2ActionUnitTest,PrivateBillingCodeCreationIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldUpdateServiceCodeAndPercLimit_whenAddEditSaveEditsExistingCode` (:188, row code already "A001A"), `shouldRejectMalformedBillingServiceNo_whenEditingExistingCode` (:217) and `shouldPersistServiceCodeAndPercLimit_whenAddEditSaveAddsNewCode` (:229).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): service code edit saves the chosen fee row and keeps its style (#7154 D6)"` with `ServiceCodePersister.java`, `AddEditServiceCodeViewModelAssembler.java`, `addEditServiceCode.jsp`, `ServiceCodePersisterUnitTest.java`, `AddEditServiceCodeViewModelAssemblerUnitTest.java`.

### Task 40: Ontario bonus indicator template SQL (D8)

**Items:** D8 — in the shipped Ontario bonus indicators, the childhood immunization drill-down reports the wrong service code (and fails under ONLY_FULL_GROUP_BY), the breast, cervical and colorectal diagnosis exclusions never apply, and the colorectal "Sept 30" column shows 0 for every colonoscopy patient. **Keep:** clinical codes exactly as shipped (V4571, V4577, 555/556/V1005, all service and tracking codes); drill-down status order; deleted dxresearch rows and deleted bills still counted, as in the sibling templates.

**Decision defaults:** D8-1: include the colorectal `LIKE` parameter fix (`555%`, `556%` never match through `IN`). No Flyway migration: stored copies are not rewritten.

**Files:**
- Modify: `src/main/resources/indicatorXMLTemplates/childhood_immunization_bonus.xml` (BILL subquery :320-334, drill-down `<version>` :167)
- Modify: `src/main/resources/indicatorXMLTemplates/breast_cancer_bonus.xml` (:62, :154, :192, `<version>` :15, :113)
- Modify: `src/main/resources/indicatorXMLTemplates/cervical_cancer_bonus.xml` (:64, :155, :192, `<version>` :15, :113)
- Modify: `src/main/resources/indicatorXMLTemplates/colorectal_cancer_bonus.xml` (:32, :65, :71-73, :168, :215, :247, :297, :335, :346-348, `<version>` :15, :161)
- Modify: `docs/release-notes-2026.08.md` (Upgrade notes, "Reports, charts and local customizations" :1251)
- Test: `src/test/java/io/github/carlos_emr/carlos/dashboard/handler/ShippedBonusIndicatorTemplateSqlUnitTest.java` (new)

**Interfaces:**
- Consumes: nothing new.
- Produces: colorectal parameters `dxexclusionCrohn` (`'555%'`), `dxexclusionColitis` (`'556%'`), `dxexclusionHistory` (`'V1005'`) replace `dxexclusions` in both sections.

- [ ] **Step 1: Write the failing tests** in `ShippedBonusIndicatorTemplateSqlUnitTest` (`@Tag("unit") @Tag("dashboard")`, extends `CarlosUnitTestBase`, registers `DashboardManager` and `DemographicExtDao` mocks; loads XML as `ShippedIndicatorTemplateSubstitutionUnitTest.load` does: `disallow-doctype-decl`, `setProviderNo("999998")`). Text tests read the raw file and remove all whitespace before comparing:
  - `shouldJoinLatestBillOnHeaderId_forChildhoodImmunizationBonus` — contains `ON(boc2.id=boi.ch1_id)` and `GROUPBYboc2.demographic_no`; does not contain `boc2.id=boi.id)`.
  - `shouldNotCompareDxCodeNumerically_forScreeningBonusTemplates` — `@ValueSource` breast, cervical, colorectal file names; no `IFNULL(dxr.dxresearch_code,-1)>0`, no `IFNULL(dxr.dxresearch_code,-1)ASdxexclusion`; contains `IF(dxr.dxresearch_codeISNULL,0,1)ASdxexclusion` and `ORdxr.dxresearch_codeISNOTNULL`.
  - `shouldNotNestDateAddInInterval_forShippedTemplates` — no shipped `*.xml` in the directory matches `INTERVAL\s+DATE_ADD\(` (original text).
  - `shouldBindColorectalExclusionsAsLikePatterns_whenBuildingBoundQuery` — `IndicatorQueryHandler` with `setParameters(xml.getIndicatorParameters())`, `setRanges(xml.getIndicatorRanges())`, `buildBoundQuery(xml.getIndicatorQuery())`; `parameters()` contains "555%", "556%" and "V1005"; the whitespace-collapsed `sql()` contains `dxr.dxresearch_code LIKE ? OR dxr.dxresearch_code LIKE ? OR dxr.dxresearch_code LIKE ?` and not `dxr.dxresearch_code IN`.
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='ShippedBonusIndicatorTemplateSqlUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL in all four.
- [ ] **Step 3: Implement.**
  - Childhood BILL subquery: inner `boc2` block unchanged; the outer join becomes `ON (boc2.id = boi.ch1_id)`, then `WHERE boi.service_code IN ${serviceCode} AND boi.service_date &lt;= ${upperLimit.date}` and `GROUP BY boc2.demographic_no`, before `) BILL`.
  - Breast :62, cervical :64, colorectal :65 (keep its trailing comma): `IF(dxr.dxresearch_code IS NULL, 0, 1) AS dxexclusion`. The `fin.dxexclusion > 0` tests stay.
  - Drill-down status columns (breast :154, :192; cervical :155, :192; colorectal :247, :335): `OR IFNULL(dxr.dxresearch_code, -1) > 0` becomes `OR dxr.dxresearch_code IS NOT NULL`.
  - Colorectal :215 and :297: the colonoscopy branch's date becomes `DATE_ADD( ${upperLimit.date}, INTERVAL ${graceperiod} MONTH )`, like the FOBT branches.
  - Colorectal :32 and :168: replace `dxexclusions` with `<parameter id="dxexclusionCrohn" name="Exclude Dx Crohn" value="'555%'" />`, `<parameter id="dxexclusionColitis" name="Exclude Dx Colitis" value="'556%'" />`, `<parameter id="dxexclusionHistory" name="Exclude Dx History" value="'V1005'" />`; joins :71-73 and :346-348 become `ON ( d.demographic_no = dxr.demographic_no AND ( dxr.dxresearch_code LIKE ${dxexclusionCrohn} OR dxr.dxresearch_code LIKE ${dxexclusionColitis} OR dxr.dxresearch_code LIKE ${dxexclusionHistory} ) )`.
  - Set each changed section's `<version>` to the commit date in the existing `MM-DD-YYYY` form.
  - Release note bullet: "The shipped Ontario bonus indicators (childhood immunization, breast, cervical and colorectal cancer screening) are corrected: diagnosis exclusions now apply and the childhood drill-down shows the code of the latest bill. A clinic that imported one of them earlier keeps the old copy: import the corrected template, deactivate the old indicator, and add the new one to the dashboard."
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='ShippedBonusIndicatorTemplateSqlUnitTest,ShippedIndicatorTemplateSubstitutionUnitTest,DashboardQuerySecurityUnitTest,PreventionReadSafetyServiceUnitTest,RenameSideEffectsRegressionTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldBuildIdenticalSql_forShippedTemplate` and `shouldValidateAllShippedTemplates_withoutFalseRejections`. Manual (maintainer, MariaDB dev database): import the four templates; a patient with V4571 leaves the breast eligible count and a patient with a 555x code leaves the colorectal one.
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): correct the Ontario bonus indicator queries (#7154 D8)"` with the four XML files, `docs/release-notes-2026.08.md`, `ShippedBonusIndicatorTemplateSqlUnitTest.java`.

### Task 41: Billing review disease registry code check (F4)

**Items:** F4 — the billing review step saves any posted diagnosis code to the patient's disease registry as ICD-9, including codes the clinic never offered and codes that are not ICD-9. **Keep:** a requested registry write that cannot be done throws `BillingValidationException` before the bill is saved (existing contract); the page's prompt logic is unchanged.

**Decision defaults:** F4-1: both checks — the code must be offered by the clinic's `code_to_add_patientDx` / `code_to_match_patientDx` properties exactly as the page offers it, and it must exist in the `icd9` table.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnReviewDiagPersister.java` (constructor :58-60, `persistIfRequested` :72-152)
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnReviewDiagPersisterUnitTest.java` (existing)

**Interfaces:**
- Consumes: `Icd9Dao.findByCode(String)`; `UserPropertyDAO.getProp(String)`; `UserProperty.CODE_TO_ADD_PATIENTDX`, `CODE_TO_MATCH_PATIENTDX`.
- Produces: `public BillingOnReviewDiagPersister(DxresearchDAO dxresearchDAO, Icd9Dao icd9Dao, UserPropertyDAO userPropertyDAO)` (replaces the one-argument constructor).

- [ ] **Step 1: Write the failing tests** in `BillingOnReviewDiagPersisterUnitTest`. Add `@Mock Icd9Dao icd9Dao` and `@Mock UserPropertyDAO userPropertyDAO`; in `setUp` build the persister with all three and stub by default `getProp(CODE_TO_ADD_PATIENTDX)` → a `UserProperty` with value "401" and `icd9Dao.findByCode("401")` → `new Icd9("401", "Essential hypertension")` (so :110, :202, :223, :244 and :258 need no change). All requests: addToPatientDx "yes", demographic_no "1".
  - `shouldRefuseRegistryWrite_whenCodeIsNotConfiguredForAdding` — add property "250", dxCode "401"; `BillingValidationException` whose message contains "not offered for the disease registry"; `save` never called; `logCapture.messages()` equals `["addToPatientDx refused: code not offered for the registry"]`.
  - `shouldRefuseRegistryWrite_whenNoPropertyIsConfigured` — both `getProp` return null; exception, no save.
  - `shouldRefuseRegistryWrite_whenCodeIsNotInIcd9Table` — `findByCode("401")` returns null; exception, no save.
  - `shouldRefuseRegistryWrite_whenPostedMatchDiffersFromConfiguredMatch` — match property "401:4011", dxCode "401", codeMatchToPatientDx "250"; exception, no save.
  - `shouldSaveConfiguredMatch_whenMatchIsConfiguredAndKnown` — match property "250, 401 : 4011" ("250" has no colon and is ignored), dxCode "401", match "4011", `findByCode("4011")` returns an `Icd9`; saved `Dxresearch` code "4011", coding system "icd9".
  - `shouldSave_whenAddListHasSpacesAroundCode` — add property " 250 , 401 "; saved code "401".
  - Update `shouldPreferCodeMatchToPatientDx_whenBothFieldsProvided` (:127): post match "4011" (not "401.1"), stub match property "401:4011" and `findByCode("4011")`; expect "4011".
  - Update `shouldExposePublicConstructor_forSpringInstantiation` (:298): `getDeclaredConstructor(DxresearchDAO.class, Icd9Dao.class, UserPropertyDAO.class)`; keep the public assertion (#1921 guard).
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingOnReviewDiagPersisterUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL to compile (no three-argument constructor); with it, the four refusal tests fail (the row is saved).
- [ ] **Step 3: Implement.**
  - Run the new checks after the existing missing-demographic, missing-code and non-numeric-demographic checks, before building the `Dxresearch`.
  - `private boolean isOfferedRegistryCode(String dxCode, String dxCodeMatch)`: when `dxCodeMatch` is non-empty, parse the match property (null property = ""): split on ",", split each entry at its first ":", trim both sides, skip entries without ":", later entries replace earlier ones (as the page's JS object does); require `dxCodeMatch.equals(map.get(dxCode))`. Otherwise require `dxCode` in the add property split on "," with each item trimmed.
  - Then require `icd9Dao.findByCode(dxCodeAdd) != null` (exact `icd9` match; not `DiagnosticCodeDao`, which is the OHIP table).
  - On either failure: `MiscUtils.getLogger().error("addToPatientDx refused: code not offered for the registry")` (no code, no demographic) and throw `new BillingValidationException("Add-to-patient-dx refused: the diagnostic code is not offered for the disease registry or is not an ICD-9 code — no record was saved.")`.
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingOnReviewDiagPersisterUnitTest,ViewBillingOnReview2ActionUnitTest,BillingOnReviewViewModelAssemblerUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: PASS, including `shouldNotPersist_whenAddToPatientDxNotRequested`, `shouldThrow_whenOptedInButDemoNoMissing`, `shouldThrow_whenOptedInButBothDxFieldsEmpty`, `shouldThrow_whenDemoNoIsNonNumeric`, `shouldBeAnnotatedAsSpringServiceBean_so1921StaysFixed`, and the class's `@AfterEach` log assertions (no "401" in any log line).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): billing review adds only offered ICD-9 codes to the disease registry (#7154 F4)"` with `BillingOnReviewDiagPersister.java`, `BillingOnReviewDiagPersisterUnitTest.java`.

### Task 42: Billing favourites delete by name (F5)

**Items:** F5 — a billing favourite can be deleted only by the provider who last edited it (others, including its creator, get "deleted" while nothing changes), a repeated or stale delete still says "deleted", and an edit rewrites soft-deleted rows and says "updated" for a name with no current row. **Keep:** favourites are one shared clinic list keyed by name; an edit updates every current row with that name and records the editor.

**Decision defaults:** F5-1: the deleting provider is recorded in `provider_no` on the deleted rows.

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnLookupService.java` (constants :78-91, `delBillingFavouriteList` :730-741, `updateBillingFavouriteList` :760-770, `processFavouriteEdit` :799-814, `handleFavouriteDelete` :837-849)
- Modify: `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnLookupServiceUnitTest.java` (existing)
- Test: `src/test/java/io/github/carlos_emr/carlos/billing/CA/ON/dao/BillingONFavouriteDaoIntegrationTest.java` (existing)

**Interfaces:**
- Consumes: nothing new.
- Produces: `private static final String KEY_NOT_FOUND = "billing.billingOnFavourite.msgNotFound"`; i18n key `billing.billingOnFavourite.msgNotFound`. Signatures of `delBillingFavouriteList(String, String)` and `updateBillingFavouriteList(String, String, String)` unchanged.

- [ ] **Step 1: Write the failing tests** in `BillingOnLookupServiceUnitTest`. Rows: A (name "Morning", provider "100", deleted 0), B ("200", 0), C ("300", 1). Delete request `("Search","Delete","Morning","999998",Map.of())`; edit request `("Save","editMorning","Morning","999998",Map.of("serviceCode0","A001A","dx","123"))`.
  - `shouldSoftDeleteEveryCurrentRow_whenAnotherProviderDeletesSharedFavourite` — `findByName("Morning")` returns A, B, C; A and B have deleted 1 and provider "999998"; C keeps provider "300" and is never merged; messageKey `billing.billingOnFavourite.msgDeleted`, messageLevel "success".
  - `shouldDeleteFavourite_whenMigratedRowHasNullProviderNo` — one current row with provider null (an OSCAR 19 row); deleted 1, provider "999998", key `msgDeleted`.
  - `shouldReportNotFound_whenDeletingNameWithNoCurrentRow` — only C; no merge; key `billing.billingOnFavourite.msgNotFound`, messageName "Morning", level "warning", action "search".
  - `shouldUpdateEveryCurrentRowAndRecordEditor_whenEditingSharedFavourite` — A, B, C; A and B have serviceDx "A001A|1|1|123|" and provider "999998"; C unchanged and not merged; key `msgUpdated`.
  - `shouldReportNotFound_whenEditingNameWithNoCurrentRow` — only C; key `msgNotFound`, level "warning", action "search"; no merge.
  - Update `shouldSoftDeleteFavouriteAndReturnMutationState_whenDeleting` (:118-138): stub `findByName("Morning")` instead of `findByNameAndProviderNo`; same assertions.
  - In `BillingONFavouriteDaoIntegrationTest` add `shouldFindByName_whenRowHasNullProviderNo` — persist a favourite "O19Fav" with provider null, deleted 0; `findByName("O19Fav")` has size 1 and `findByNameAndProviderNo("O19Fav", "999998")` is empty (the old delete path matched nothing).
- [ ] **Step 2: Run them and confirm they fail.** Run: `mvn -B -ntp -q test -Dtest='BillingOnLookupServiceUnitTest,BillingONFavouriteDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` Expected: FAIL in the five new unit tests and the updated delete test (the service still calls `findByNameAndProviderNo`); the DAO test passes already and pins the migrated-row shape.
- [ ] **Step 3: Implement.**
  - `delBillingFavouriteList`: iterate `findByName(name)`, skip `getDeleted() == 1`, `setDeleted(1)`, `setProviderNo(providerNo)`, `merge`; return true only when at least one row was deleted. Keep the method-level `@Transactional` and `findByNameAndProviderNo` (DAO, still tested).
  - `updateBillingFavouriteList`: skip `getDeleted() == 1`; return true only when at least one row was updated.
  - `handleFavouriteDelete` false → `new FavouriteMutationResult(KEY_NOT_FOUND, name, LEVEL_WARNING, "search", formFields)`; `processFavouriteEdit` false → the same with its `formFields`.
  - Delete `KEY_NOT_DELETED` and `KEY_NOT_UPDATED`: nothing returns false for a failure (DAO errors propagate), so they become unused. Leave their bundle keys in place.
  - i18n, after `billing.billingOnFavourite.msgNotDeleted` (en :6067, es :4796, fr :4279, pl :4362, pt_BR :5589); no ASCII apostrophe (rendered through `MessageFormat`):
    - en `{0} was not found. It may already have been deleted. Search again to see the current list.`
    - es `{0} no se encontró. Es posible que ya se haya eliminado. Busque de nuevo para ver la lista actual.`
    - fr `{0} est introuvable. Il a peut-être déjà été supprimé. Relancez la recherche pour voir la liste actuelle.`
    - pl `Nie znaleziono {0}. Mogło zostać już usunięte. Wyszukaj ponownie, aby zobaczyć aktualną listę.`
    - pt_BR `{0} não foi encontrado. Pode já ter sido excluído. Pesquise novamente para ver a lista atual.`
- [ ] **Step 4: Run the tests and the Keep tests.** Run: `mvn -B -ntp -q test -Dtest='BillingOnLookupServiceUnitTest,BillingOnLookupServiceAnnotationUnitTest,BillingONFavouriteDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` and `bash scripts/check-i18n-properties.sh` Expected: PASS, including `shouldPersistFavouriteAndReturnMutationState_whenSavingAdd` and the three method-level `@Transactional` tests (:89-102).
- [ ] **Step 5: Commit.** `git commit -s -m "fix(billing): any billing editor can delete a shared favourite; report a missing one (#7154 F5)"` with `BillingOnLookupService.java`, the five `oscarResources_*.properties`, `BillingOnLookupServiceUnitTest.java`, `BillingONFavouriteDaoIntegrationTest.java`.

---

## Browser checks

The checks run against the installed Debian packages in a disposable Ubuntu 26.04 container, as `docs/ui-tests/deb-install-validation.md` and `scripts/deb-docker-validation.sh` describe. Each check runs twice:
- on an **unfixed** build of `998bbf0d52` (`release/2026.08` before #7166 and before this plan), where the steps for the fixed defects must fail;
- on the **fixed** build of this branch, where every step must pass.

That is the proof #7166 promised and never delivered, extended to the #7154 items.

**Rules for every new check script:**
- Follow an existing Ontario billing check, such as `scripts/billing-on-hospital-shortcut-playwright-checks.js` or `scripts/billing-on-ra-import-playwright-checks.js`:
  - use `scripts/lib/playwright-harness`, `workflow-session` and `settleOperations`;
  - use FAKE- patients and run-marker fixtures;
  - clean up every row and file the check writes;
  - reach screens by clicks, never by typed URLs, except where a step is a direct request on purpose (GET/HEAD refusal, replayed POST, crafted POST);
  - send nothing to MOH/MCEDT.
- **One step per item.**
  - Each item is its own named step, `"<issue>-<item>: <expectation>"`, for example `"7154-A16: correction page has no script error on a third-party bill"`.
  - A failing step records its name and the check moves on to the next step.
  - At the end the check fails, listing every failed step name. One defect must not hide the others.
- **Registration:**
  - add an entry to `scripts/playwright-suite.json`: tier `core`, provinces `["ON"]`, `assertsDatabase: true`, a timeout, and its `env`, `notes` and `fixtures`;
  - add an npm script in `package.json`;
  - add a navigation-map entry wherever `scripts/playwright-suite-manifest.test.js` requires one.
- **Never assert PHI.** Assert codes, amounts, row numbers, file names, statuses and message keys or texts.
- **A step that passes on the unfixed build** proves nothing. Fix its fixture until it reproduces the defect. If the defect cannot be reached through the packaged app, keep the step for the fixed build and give the reason in the PR.

### Task 43: Browser environment and the unfixed packages

**Files:** none in the repository. Packages go under `$SCRATCH/debs-unfixed` and `$SCRATCH/debs-fixed`.

- [ ] **Step 1: Start Docker.**
  Run `dockerd` if `docker info` fails, then `docker pull ubuntu:26.04`. Expected: the image pulls.
  This session has already started Docker and pulled the image.
- [ ] **Step 2: Build the unfixed packages.**
  - Create a worktree at `998bbf0d52`.
  - Build in a `ubuntu:26.04` container with `--network host`. Follow `.github/workflows/package-smoke.yml`, job `build`:
    - apt sources switched to `https://`, and `Acquire::https::CaInfo` set to `/root/.ccr/ca-bundle.crt` mounted read-only;
    - `Acquire::https::Proxy` and `HTTPS_PROXY` set to the session proxy (`http://127.0.0.1:42639`);
    - install the same package list as that job;
    - add the CA to the system store with `update-ca-certificates`, so Java and Maven trust it;
    - set `JAVA_TOOL_OPTIONS=-Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=42639`;
    - mount `~/.m2` to seed Maven;
    - run `dpkg-buildpackage -us -uc -b`.
  - Expected: `carlos-emr_*_amd64.deb` and `carlos-emr-drugref_*_all.deb`.
  - Then run `debian/fetch-carlos-ctl.sh`, or follow `scripts/ci/candidate_cli_package.py describe`, to get the pinned `carlos-ctl` deb into the same folder.
  - If a download host is refused by the proxy (a 403 in the `[agent-proxy]` lines), stop and report the host. Do not work around it.
- [ ] **Step 3: Start the unfixed install.**
  Run:
  ```
  CARLOS_DISPOSABLE_HOST=true DEBS_DIR=$SCRATCH/debs-unfixed CARLOS_PROVINCE=on BUILD_PROXY=http://127.0.0.1:42639 BUILD_CA_BUNDLE=/root/.ccr/ca-bundle.crt scripts/deb-docker-validation.sh up
  ```
  Expected: `carlos-ctl check` passes, the fixtures are staged, and `/root/suite-env.sh` is written.
  This host has a hybrid cgroup layout with `/sys/fs/cgroup/unified`, which the script supports.
- [ ] **Step 4: Confirm a known check runs.**
  Inside the container, run `scripts/billing-on-hospital-shortcut-playwright-checks.js` through `scripts/run-playwright-suite.js --only billing-on-hospital-shortcut`. Expected: PASS. This proves the harness works before any new check is written.

### Task 44: Browser check carried from #7166 (#7141 items)

**Files:**
- Create: `scripts/billing-on-issue-7141-playwright-checks.js`
- Modify: `scripts/playwright-suite.json`, `package.json`

Steps, each one named `7141-<item>`:

| Item | User path | Fixed build | Unfixed build |
|---|---|---|---|
| A4 | Master Record ▸ Hospital Billing shortcut ▸ choose an SLI code ▸ Continue | The confirmation page shows the chosen SLI code. "Not Applicable" appears only for blank or clinic-number values. | The SLI row is blank. |
| A5 | Billing ▸ Generate claim file with one claim that fails validation | The batch number is released, and the disk-name, filename and batch-header rows are gone. | The rows stay. |
| A11 | INR billing ▸ update a record with a blank billing INR number | The popup stays open and shows "Missing billing INR number." | The popup closes. |
| A12 | Batch billing with one row whose patient record is deleted from the fixture | The batch page shows the `billing.batchbilling.rowsNotFound` text: that row is marked "Patient record not found" and unticked, the other selections stay ticked, and nothing in the batch is billed (no new `billing_on_cheader1` row for the run marker). | An unexpected-rollback error page. |
| A13 | Batch billing ▸ remove a row, then post the same removal again | The batch page shows the `billing.batchbilling.rowNotInBatch` text, and the other selections are kept. | A blank page. |
| B3 | Upload MOH files ▸ an RA file whose HR1 groups repeat a payment date | Every group's details are imported (`radetail` count = items in the file). | Groups after the first are lost. |
| C7 | Administration ▸ Billing ▸ Payments Received | The popup URL is under the context path and the page loads. | It opens without the context path. |
| C9 | Billing status report filtered by visit location | Rows are listed, with no data-load error. | `UnknownPathException`; the page shows a claim-file failure. |
| C11 | Third-party payments page, with an unconfirmed payment | The note does not say "imported". | It says "imported". |
| D5 | Administration ▸ GST control ▸ save a blank percent, then "abc" | `#gstControlErrors` explains why nothing was saved. | Dropped without a message. |

A17 (date formatter thread safety) has no browser step; its unit tests stand.

- [ ] **Step 1:** Write the script with these ten steps and register it.
- [ ] **Step 2:** Run it on the unfixed install. Expected: exactly the ten steps fail, and the listing names `7141-A4` … `7141-D5`.
- [ ] **Step 3:** Commit `test(billing-on): browser check for the #7141 fixes carried from #7166`.

### Task 45: Browser check for claims, bill entry, corrections, batch and INR (#7154 A items, F7)

**Files:**
- Create: `scripts/billing-on-7154-claims-playwright-checks.js`
- Modify: `scripts/playwright-suite.json`, `package.json`

Steps, each one named `7154-<item>`:

| Item | User path | Fixed build | Unfixed build |
|---|---|---|---|
| A1 | (a) Unpaid third-party bill, A007A × 2 at 100.00 ▸ Correction page ▸ units 3 and status Settled ▸ Save. (b) A third-party bill of 100.00 with 80.00 paid ▸ amount 60.00 and status Settled ▸ Save | (a) One payment of 150.00 and paid 150.00. (b) The 409 page "This bill cannot be settled", and the bill is unchanged. | (a) A payment of 100.00. (b) Saved with paid above the total. |
| A2 | Generate a two-member group claim file, then Regenerate it | The regenerated file's bytes equal the generated file's. Read it from the container's OHIP folder. | The regenerated file ends with a blank line. |
| A3 | Batch billing ▸ bill two FAKE- patients (one female, one with hc type blank) | The `billing_on_cheader1` rows have dob `yyyyMMdd`, sex "2"/"1", hc type "ON" and pay program from the hc type, and the line fees sum to the total. | Wrong formats. |
| A4 | Hospital Billing shortcut ▸ a service code and a percentage code with unit 3 ▸ Continue ▸ Save | Page 2 shows "is billed once; its unit count was ignored", and the stored percentage line has unit "1" and the fee shown on page 2. The multisite part is pinned by unit tests: the installed packages run with multisites off. | No warning; the stored fee is 3 × the premium. |
| A5 | Generate a claim file containing a WCB claim for a patient whose health card is BC, and an HCP claim for a patient whose health card type is "US-AK" | The file is written for the provider's other claims. The result page names both claims as left out, and both keep their status. | The WCB claim goes out as RMB, and "Header 2 length wrong" refuses the whole provider file. |
| A6 | Correction page of a bill with two lines of the same code, one deleted line, and a terminated code with a blank amount | Both lines stay distinct, and the deleted line does not come back. Saving with the terminated code shows the 409 "fee unavailable" page. | Lines collapse or come back. |
| A7 | Bill entry ▸ unit count `1.5`, then `0`, then `100`, then `99` | The first three are refused with the unit-count message; `99` passes. | All are accepted. |
| A8 | INR batch ▸ generate one owned row. Then (a) replay its POST with and without the token, (b) reopen and submit the same row and date, (c) select the owned provider and a nondefault clinic location and submit the same row and date, (d) use the refused form to reselect the row and submit a different valid date. | (a) The same result with the token and a 409 stale page without it, (b) a 409 already-billed explanation, (c) the same explanation with the submitted provider, date and location retained, the row unticked, a fresh token and the original claim and receipt intact, (d) exactly one additional claim and receipt for the new date. | The captured POST and fresh same-day submissions generate duplicate bills. |
| A9, A15 | Bill entry with a percentage premium whose subtotal is 1.0050 ▸ review page | Subtotal 1.01, and the review total includes it. | 1.00, and the total leaves it out. |
| A10 | Batch billing ▸ tick rows 1-3 ▸ remove row 2 in a second tab ▸ Generate in the first tab | Row 2 is marked "No longer in the batch" and unticked, rows 1 and 3 stay ticked, and nothing is billed. The "could not be billed" path is pinned by unit and transaction tests: the packaged app cannot be made to fail one row on demand. | The generic "not confirmed as billed" message; no row is named. |
| A11 | INR update form of a record ▸ Save without changes | The stored HIN and DOB have no trailing space. | Each gains a trailing space. |
| A14 | Bill entry ▸ referral code `12` with a service date set; then an admission date with a service date in 2999; then SLI "HOP" ▸ review ▸ Back to Edit; then, with single-click on, one click on a grid code | "Wrong referral code!" and "Wrong year" alerts; SLI "HOP" is still selected; the code is added once. | No alerts; SLI is "Not applicable"; the grid click adds nothing. |
| A16 | Correction page of a third-party bill with 8 rows, row 7 invalid | There is no script error (`assertNoPageErrors`), and row 7 is reported. | A script error; rows past 6 are not validated. |
| A18 | Open the same bill's correction page in two tabs ▸ save tab 1 ▸ save tab 2. Then post tab 1's form again. | Tab 2 and the replay both get the 409 STALE page, and only tab 1's change is stored. | Last writer wins. |
| A20 | Claim B filed in batch 2 ▸ regenerate batch 1 | The result names claim B as left out, and B keeps batch 2. | B is resubmitted. |
| A21 | Billing pop-up | There is no "?" icon, and the pen icon sits inside the Edit link. | The "?" icon is present. |
| F7 | Crafted POST to `FluBillingAdd` and `InrBillingCreate` with `doccreator=spoofed`, and to `BatchBill?method=add` with `creator=spoofed` | The stored creator is the logged-in provider. | `spoofed`. |

A19 (legacy INR generation route) has no screen that opens it; its unit test stands.

- [ ] **Step 1:** Write the script with these steps and register it.
- [ ] **Step 2:** Run it on the unfixed install. Expected: every step fails except where the fixture cannot produce the defect on `998bbf0d52`. List any such step with the reason.
- [ ] **Step 3:** Commit `test(billing-on): browser check for the #7154 claim and bill-entry fixes`.

### Task 46: Browser check for remittance advice, MOH reports, OBEC and the fee schedule (#7154 B, D2, D3, E items)

**Files:**
- Create: `scripts/billing-on-7154-remittance-playwright-checks.js`
- Modify: `scripts/playwright-suite.json`, `package.json`

| Item | User path | Fixed build | Unfixed build |
|---|---|---|---|
| B1 | Import an RA with one P006A item (30.00) and one A004A item (12.00) ▸ RA Summary for the provider | OB total 30.00 and colposcopy total 12.00. | 0 and 0. |
| B3 | Import an RA whose HR4 accounting number is `12-3` | The import succeeds with no "RA import failed" banner, and the item is stored unlinked (`radetail.billing_no` -1). | "RA import failed". |
| B4 | Import RA `PA0001.001`, then the same content as `PA0001.002`. Also re-import a zero-claim RA under its own name. | The second file gives the "Remittance advice not imported" banner naming `PA0001.001`, with no new `raheader`. The zero-claim re-import adds no header. | Imported twice. |
| B7 | Billing report upload of `X1234.001` twice with different bytes, then `Q1234.001` | The second is stored as `X1234.001-2` and the first is intact. `Q…` writes nothing and is refused. | Overwritten; `Q…` stored. |
| D2 | Schedule of Benefits upload of a synthetic file with J102 (positions 32-42 = 26.00, 65-75 = 28.50, 1-based) and the flat B/C boxes at 5.00/7.00; the same file also lists R441 | The preview shows J102B 26.00 and J102C 28.50; R441B and R441C still take 5.00/7.00. | J102B/C show 5.00/7.00. |
| D3 | Upload a line that terminates a stored code on the same effective date (termination `20260400`) ▸ apply. Then upload the same file again. | The preview lists the code with "terminates on 2026-04-01"; after apply the same stored row (no new row) has termination 2026-04-01. The re-upload proposes nothing. | The line is skipped and the code stays billable. |
| E2 | Upload an OBEC response (`R…`) with one row coded 99 and one coded 9C | Both rows are listed as skipped, with the "health card validation system information" and "not authorized for health card validation" reasons, and both charts' version codes are unchanged. | The 9C row makes the whole file refused; with 9C removed, the 99 row marks the version code invalid. |
| E3 | Reports ▸ OBEC ▸ start 2026-01-31, 56 days | The generated range ends 2026-03-28. | It ends 2026-02-28. |

- [ ] **Step 1:** Write the script and register it.
- [ ] **Step 2:** Run it on the unfixed install. Expected: all eight steps fail.
- [ ] **Step 3:** Commit `test(billing-on): browser check for the #7154 remittance and fee schedule fixes`.

### Task 47: Browser check for payments, invoices and the status page (#7154 C1-C3, C5, C8, F1-F3, F6, F8)

**Files:**
- Create: `scripts/billing-on-7154-payments-playwright-checks.js`
- Modify: `scripts/playwright-suite.json`, `package.json`

| Item | User path | Fixed build | Unfixed build |
|---|---|---|---|
| C1 | Third-party bill (PAT, status P) total 100.00 with a payment of 60.00 carrying a 5.00 discount, then a refund of 10.00 ▸ Payments window. Then delete the discounted payment; then delete the refund; then delete the discounted payment again | The balance shows 45.00. The first delete is refused with "Delete the refunds recorded after this payment first." and nothing changes. After the refund and then the payment are deleted, the bill's `discount` ext value is 0.00 and the balance shows 100.00. | The balance is not 45.00 (the refund is not added back); the first delete goes through; the discount ext stays 5.00. |
| C2 | Invoice PDF of a bill whose item description is `Forms & letters` and whose stored Bill-To is `FAKE Insurer & Co` | The PDF renders; its text contains `Forms & letters` and `FAKE Insurer & Co`, and not the patient's FAKE- name or street. | The item line is broken or missing, and "Bill To:" shows the patient. |
| C3 | Status page ▸ Settled/Paid with a payment-date range, for a PAT bill with items of 50.00 and 50.00, payments of 30.00, 30.00 and 40.00, and a refund of 10.00. Then Rejected with RA code 33, for two HCP bills of which only one has an RA error row with code 33 | Two item rows; billed total 100.00 and paid total 90.00 (the refund sits on the first item's payments). The RA-code search shows one row and a patient count of 1. | Six item rows and a tripled billed total; the paid total ignores the refund; a patient count of 2. |
| C5 | Payments Received for a window that holds the second of two payments (30.00 before the window, 40.00 inside) on a 100.00 bill. Then Administration ▸ payment types ▸ remove the type named by that bill's `payMethod` ext row (no payment row uses it). Then delete that type by SQL, as legacy data, and reopen the invoice | The item paid shows 40.00 and outstanding 30.00. The removal is refused with "This payment type is recorded on some bills!". The invoice page loads and shows "(Payment type no longer available)". | Paid 70.00 and outstanding 60.00; the type is removed; the invoice page fails. |
| C8 | Status page ▸ search with only "Bill Patient" ticked; then a search whose result has one invoice ▸ click the "Action" header link | "ALL" is not checked. The header link ticks the single row. | "ALL" is checked; the link does nothing. |
| F1 | Payments window of a PAT bill in status X (bad debt) ▸ enter 10.00 ▸ Save & settle | The alert says "This bill cannot be settled from its current status; payment not saved." No payment row is written and the status stays X. | The payment is saved and the status becomes S. |
| F2 | Crafted savePayment POSTs (with the CSRF token) for an HCP bill and for a deleted PAT bill; a crafted deletePayment POST for a payment on the deleted bill | The saves answer `ret` 1 with "Payments can only be recorded on a third-party bill that is not deleted; payment not saved."; the delete lists the payments with "Payments on a Ministry or deleted bill cannot be deleted here."; nothing is written. | Saved and deleted. |
| F3 | Payments window ▸ delete a payment | One new `log` row with action `delete`, content `billing`, contentId the bill id and data `paymentId=<id>`. A refused delete (C1's first) writes none. | No `log` row. |
| F6 | Status page ▸ tick 101 invoices ▸ Print; then a crafted POST of 101 `invoiceAction` ids; then tick 2 ▸ Print | The alert says "Select at most 100 invoices to print at once." and nothing is posted. The crafted POST answers 400 with that notice and writes no file to `INVOICE_DIR`. The 2-invoice print downloads one PDF. | 101 invoices print. |
| F8 | GET and HEAD to `BillingInvoicePrint`, `BillingInvoiceListPrint` and `BillingInvoice` with a real invoice id | 405 with `Allow: POST`, and the bill's `comment1` gains no "Printed" note. The status page's list print still works by POST (F6's 2-invoice print). | 200 with a PDF, and the "Printed" note is written. |

- [ ] **Step 1:** Write the script and register it.
- [ ] **Step 2:** Run it on the unfixed install. Expected: all ten steps fail.
- [ ] **Step 3:** Commit `test(billing-on): browser check for the #7154 payment and invoice fixes`.

### Task 48: Browser check for reports and billing setup (#7154 C4, C6, C10, D1, D4-D8, F4, F5)

**Files:**
- Create: `scripts/billing-on-7154-setup-playwright-checks.js`
- Modify: `scripts/playwright-suite.json`, `package.json`

| Item | User path | Fixed build | Unfixed build |
|---|---|---|---|
| C4 | GST report from 2026-02-01 to 2026-02-28, with a third-party bill on 2026-02-28, a bill with two provider rows, a deleted bill and an HCP bill | Only the two third-party bills, each once, the 28th included. | The 28th is missing and bills are doubled. |
| C6 | Error report (EA) search for provider X, with EA rows for X and Y | Only X's rows. | Every provider's rows. |
| C10 | Visit report with a claim whose visit type is blank, and an LK claim with no facility | The report renders and the LK "other" count includes the claim. | A crash. |
| D1 | Private code edit of a code with GST on and a service date ▸ Save without touching them | The GST flag is still on, and the date is shown and kept. | The flag is cleared and the date is empty. |
| D4 | Manage Billing Form ▸ Manage the service type named `A&B #1`; then Manage again with the bill-type request answered 500 by `page.route`; then a crafted add POST with type id `ABCD` | Its own bill type loads; the failed load shows the `billing.manageBillingform.msgLoadBillTypeFailed` text in the panel; the add is refused with "Service Type ID must be 1 to 3 letters or digits." and no `ctl_billingservice` row is written. | Another type's bill type (or none) loads; the server's error page is written into the panel; the add is saved. |
| D5 | GST control ▸ `5.5`, `-1`, `101`, then `13` | The first three are refused with #7166's not-saved message in `#gstControlErrors` and the stored rate is unchanged; `13` is saved as 13. | 5.5 is stored as 55, -1 as 1, 101 as 101. |
| D6 | Service code edit of the older of two fee rows | The older row changes and the newest is untouched. | The newest is overwritten. |
| D7 | Manage Billing Form premium list with 7 codes, one with two fee rows | All 7 listed once. | The last 1-3 are missing and duplicates appear. |
| D8 | Seed the installed WAR's `breast_cancer_bonus.xml`, `colorectal_cancer_bonus.xml` and `childhood_immunization_bonus.xml` into `indicatorTemplate` by SQL, as `scripts/dashboard-display-playwright-checks.js` does, for a fixture provider whose FAKE- roster holds: a woman aged 50-74 with dx V4571; a patient aged 50-74 with dx `5551`; a patient with a colonoscopy bill dated inside the grace period; a child whose latest immunization bill has a different code from an older one ▸ open each indicator and its drill-down | The drill-downs list the V4571 and `5551` patients as "Ineligible" and the indicators count them under "% Ineligible"; the colonoscopy patient counts in the "Sept 30" column; the childhood drill-down shows the latest bill's code. | Neither patient is "Ineligible"; the "Sept 30" column is 0; the drill-down shows an unrelated bill item's code or none. |
| F4 | Billing review ▸ post a diagnosis code that is not configured and not an ICD-9 code | Refused, and no `dxresearch` row. | The row is written. |
| F5 | Favourite saved by provider A ▸ provider B deletes it; then delete a name that does not exist | The deletion works for B, and "not found" is shown for the missing name. | B cannot delete it, and "success" is shown. |

- [ ] **Step 1:** Write the script and register it.
- [ ] **Step 2:** Run it on the unfixed install. Expected: all eleven steps fail.
- [ ] **Step 3:** Tear down with `scripts/deb-docker-validation.sh down`, then commit `test(billing-on): browser check for the #7154 report and setup fixes`.

### Task 49: Browser checks on the fixed packages

**Files:** none (a failure goes back to its owning task).

- [ ] **Step 1: Build the fixed packages.** Build this branch's HEAD as in Task 43 Step 2, into `$SCRATCH/debs-fixed`.
- [ ] **Step 2: Start the fixed install.** Run Task 43 Step 3 with `DEBS_DIR=$SCRATCH/debs-fixed`.
- [ ] **Step 3: Run the new checks.** Run the five new checks. Expected: every step passes.
- [ ] **Step 4: Run the existing Ontario billing checks.** Run `scripts/run-playwright-suite.js --province ON` on every manifest entry whose name starts with `billing-on-`, `gap-billing` or `audit-log-billing-on`. That is 54 Ontario billing entries at `cc560ed1e3`.
  Expected: PASS. For a failure, run it on the unfixed install; if it fails there too, it is pre-existing and goes in the PR as such.
- [ ] **Step 5: Run the log audit.** Run `scripts/deb-docker-validation.sh audit`. Expected: no new server-log errors.
- [ ] **Step 6: Tear down.** Run `scripts/deb-docker-validation.sh down`. Keep the JUnit and run logs for the PR's "How Was This Tested?".

---

## Closing tasks

### Task 50: Documentation, i18n parity and the Keep sweep

**Files:**
- Modify: `docs/testing/release-2026.08-node-cases.json` (regenerated in Step 5)
- Modify (only if a check below finds a gap): `docs/billing-ontario-module.md`, `docs/form-submission-guard.md`, `docs/struts-actions-detailed.md`, `src/main/resources/oscarResources_*.properties`

**Interfaces:**
- Consumes: the i18n keys, docs bullets and Keep tests named by Tasks 1-42 and the checks of Tasks 44-48.
- Produces: nothing new.

- [ ] **Step 1: Check i18n parity.**
  Run `bash scripts/check-i18n-properties.sh`, then the `OscarResourcesBundleParseTest` Java test.
  Expected: exit 0 with "All locale files are in sync and encoding is clean" (`998bbf0d52` is clean), and PASS.
- [ ] **Step 2: Check every key is used and defined.**
  Run `git diff origin/release/2026.08...HEAD -- src/main/resources/oscarResources_en.properties`.
  Expected: every added key appears in some changed JSP, Java or JS file, and every key named in a changed file exists in `_en`.
- [ ] **Step 3: Read the docs diff.**
  Run `git diff origin/release/2026.08...HEAD -- docs/`.
  Expected: these sections describe the new behaviour, and no sentence elsewhere still describes the old one:
  - `docs/billing-ontario-module.md`:
    - RA import and summary (B1, B3, B4, B7);
    - fee schedule (D2, D3);
    - claim file and regeneration (A2, A5, A20);
    - OBEC (E2);
    - payments and balances (C1, F1, F2, F3);
    - invoice print (F6, F8).
  - `docs/form-submission-guard.md` (A8).
  - `docs/struts-actions-detailed.md` (F8).

  Also run `git grep -n "regenerat\|settle\|balance\|INR batch" docs/billing-ontario-module.md` and read each hit against the change.
- [ ] **Step 4: Run the Keep sweep.**
  Collect every existing test named under "Keep" or "Step 4" in Tasks 1-42 into one `-Dtest=` list and run it.
  Expected: PASS. Each Keep behaviour in #7163 for an in-scope item is pinned by at least one passing test. List any Keep line with no test in the PR body under "Keep behaviours not covered by a test".
- [ ] **Step 5: Regenerate the Node case inventory.**
  Run, with Node 22 and a venv holding `scripts/ci/requirements.txt` (as `script-regressions.yml` does):
  ```
  node scripts/run-node-release-tests.js --output target/node-ci-results.json
  python3 scripts/ci/generate-node-case-inventory.py --report target/node-ci-results.json --output docs/testing/release-2026.08-node-cases.json --replace
  git diff --stat docs/testing/release-2026.08-node-cases.json
  ```
  Expected: the run passes with no skip or todo. The diff changes only the hashes and cases of the `.test.js` files this branch adds or changes (`ontario-billing-form-regressions.test.js`, `ontario-billing-correction-regressions.test.js`, and any other a task names), plus the generated `base-url-credentials.test.js` cases for the five new Playwright checks. Any other change means a script outside this plan changed: stop and find out why.
- [ ] **Step 6: Commit.**
  Run `git commit -s -m "docs(billing): align Ontario billing docs and the node case inventory with the #7154 fixes"` with the inventory and any docs or bundle fix.

### Task 51: Coverage floor records

**Files:**
- Create: `scripts/coverage/floors/<source path>.json` for every changed or new `src/main/java` file.
- Create: `scripts/coverage/evidence/<sha256>.json`, written by the importer.

**Interfaces:**
- Consumes: the committed code from Tasks 1-50.
- Produces: per-source floor records whose `sourceBlob` equals the branch's blob. `release-verification.yml` checks them with `--freshness-only`.

- [ ] **Step 1: Freeze the code.**
  Run `git status --porcelain`. Expected: empty.
  Then record `M=$(git rev-parse HEAD)`, `T=$(git rev-parse HEAD:src/main/java)` and `BASE=e53e6cb555125a942bbb28e52097972a24c88ad1`. `BASE` is `currentMain` in `docs/testing/release-2026.08-verification.json`.
- [ ] **Step 2: List the changed sources.**
  Run:
  ```
  git diff --name-only --no-renames --diff-filter=AM origin/release/2026.08...HEAD -- src/main/java > $SCRATCH/changed-sources.txt
  ```
  Expected: every Java file the tasks list under Create or Modify, plus the 14 sources #7166 changed, and nothing else. #7166 added no records.
  A `D` (deleted) entry would need a `kind: "remove"` record; none is planned.
  Cross-check: `--freshness-only` (Step 7) run now must fail with `missingSourceFloor` for exactly this list.
- [ ] **Step 3: Run the measured tests.**
  Run:
  ```
  CHANGED_TESTS=$(git diff --name-only --diff-filter=AM origin/release/2026.08...HEAD -- src/test/java | sed -n 's#.*/\([A-Za-z0-9_]*Test\)\.java$#\1#p' | paste -sd, -)
  mvn -B -ntp test jacoco:report -Dtest="io.github.carlos_emr.carlos.billings.ca.on.**.*Test,io.github.carlos_emr.carlos.billing.**.*Test,AdministrationPopupLinkContextPathUnitTest,BillingONCHeader1DaoIntegrationTest,$CHANGED_TESTS" -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1
  ```
  Expected: 0 failures, 0 errors, and `target/site/jacoco/jacoco.xml` written.
  The billing packages must be in the run. Floors are measured on all lines changed since `BASE`, including earlier release-line changes in the same files.
- [ ] **Step 4: Write the run document.**
  Write `$SCRATCH/measured-floors.json` with a scratch script; the script is not committed.
  Copy the field shape of `scripts/coverage/evidence/1d6b26160173970cc5b4cb877876919e780bf5799a37f18592c1479497add628.json`:
  - `schemaVersion` 1 and `base` = `BASE`.
  - `sourceTree` and `baselineSourceTree` = `T`; `baselineCommit` = `M`.
  - `comparisonSha256` = SHA-256 of `git diff --no-ext-diff --no-textconv --no-renames --raw -z --no-abbrev $BASE $M -- src/main/java`.
  - `baselineReportSha256` = SHA-256 of `jacoco.xml`.
  - `baselineLane` = `"Local JaCoCo run at <M short> (OpenJDK 25): <the exact Step 3 command>. Focused run for the #7154 Ontario billing fixes and the #7141 fixes carried from #7166; no zero-floor waiver is added."`
  - `baselineTestCounts` {tests, failures, errors, skipped}: count `<testcase>` elements across `target/surefire-reports/TEST-*.xml`, with `baselineTestCountFormat` `"Surefire testcase elements across the hashed XML reports."`
  - `baselineSelectedTestClasses`: the class names from those reports, sorted.
  - `baselineTestReportsSha256`: SHA-256 of a `{report file name: SHA-256}` JSON object with sorted keys, compact separators and a final LF, plus `baselineTestReportsHashFormat` with exactly that wording.
  - `files`: for each path in `changed-sources.txt`, `{lines, instructions, branches, sourceBlob}`.
    - Take the metrics from `measure(<jacoco.xml path>, <diff text>)`. Load it from `scripts/coverage/check-coverage-floors.py` with `importlib.util.spec_from_file_location`.
    - The diff text is `git diff --no-ext-diff --src-prefix=a/ --dst-prefix=b/ --no-renames -U0 $BASE $M -- src/main/java`.
    - `sourceBlob` is `git rev-parse $M:<path>`.
    - A source with no executable changed lines, such as an interface or a plain record, gets 100.0 for all three metrics. That is the checker's own `percentage(0, 0)`, and earlier evidence records interfaces the same way (`PMmodule/dao/ProviderDao.java`).
- [ ] **Step 5: Compare with the existing floors.**
  The existing floor for a source is `scripts/coverage/floors/<path>.json` if it exists; otherwise its row in the seed that `release-coverage-floors.json` names.
  Expected:
  - Each measured metric is at least the existing floor.
  - Every changed source measures above 0% lines. `BillingOnCorrectionRenderComposer` is 0.0 today, so Task 24's tests must lift it.

  If a metric is below its floor, return to the owning task and add the test that covers the missed lines. `measure` lists them in `missedLines`/`missedBranchLines`. Then repeat Steps 1-5. Never import a lower measurement, and never add a waiver.
- [ ] **Step 6: Import the records.**
  Run:
  ```
  python3 scripts/coverage/manage-coverage-floors.py --import-from $SCRATCH/measured-floors.json $(sed 's/^/--source /' $SCRATCH/changed-sources.txt)
  ```
  Expected: one record per changed source, plus the archived evidence file. No other record changes. None of these sources carries `requiredRefusalLines` today; if one does by then, add its `refusalLineMappings` as `docs/testing/coverage-floor-policy.md` describes.
- [ ] **Step 7: Check freshness.**
  Run:
  ```
  python3 scripts/coverage/check-coverage-floors.py --freshness-only --floors scripts/coverage/release-coverage-floors.json --base $BASE --output target/coverage-freshness.json
  ```
  Expected: exit 0. Also run `python3 -m unittest discover -s scripts/coverage -p 'test_*.py'`; expected PASS.
- [ ] **Step 8: Commit.**
  Run `git add scripts/coverage/floors scripts/coverage/evidence && git commit -s -m "test(coverage): record floors for the #7154 and #7166 Ontario billing fixes"`.
  Any later code change repeats Steps 1-8 for the files it touches.

### Task 52: Full verification

**Files:** none (a failure goes back to its owning task).

- [ ] **Step 1: Billing test set.** Run the Task 0 Step 3 command.
  Expected: 0 failures and 0 errors. Tests = the Task 0 baseline + the tests added; skipped unchanged.
- [ ] **Step 2: Other changed test classes.** Run every test class from `git diff --name-only --diff-filter=AM origin/release/2026.08...HEAD -- 'src/test/java/**/*Test.java'` that is outside the billing packages.
  Expected: PASS.
- [ ] **Step 3: Contract and policy tests.** Run `MutatorActionGetRejectionContractUnitTest`, `HttpMethodGuardFilterUnitTest`, `JspOutputEncodingPolicyUnitTest`, `OscarResourcesBundleParseTest`, `JasperTemplateFontPolicyUnitTest` and `StrutsGlobalConfigUnitTest`.
  Expected: PASS. `src/test/resources/policy/jsp-raw-scriptlet-baseline.txt` is unchanged, or only lower.
- [ ] **Step 4: Whole test suite on H2,** as the `tests` job of `maven-project.yml` runs it. Run:
  ```
  mvn -B -ntp test -Dtest.forkCount=2
  bash scripts/check-ci-permission-test.sh
  python3 scripts/ci/verify-h2-reports.py --reports target/surefire-reports --permission-reports target/ci-permission-reports
  ```
  Expected: 0 failures and 0 errors, and the report check passes (no unrouted H2 skip). For any failure, run that class at `origin/release/2026.08`:
  - if it also fails there, it is pre-existing: list it in the PR;
  - otherwise fix it in the owning task.
- [ ] **Step 5: DAO tests on MariaDB,** as the `mariadb-dao-tests` job runs them.
  - Start `mariadb:11.8.8` with `--innodb-page-size=32768 --sql-mode= --innodb-strict-mode=OFF` and an empty root password, as that job's "Start physical MariaDB" step does.
  - Generated-schema lane: set `CARLOS_TEST_MARIADB_DAO=true`, `CARLOS_TEST_MARIADB_SCHEMA=generated` and `CARLOS_TEST_MARIADB_URL=jdbc:mariadb://127.0.0.1:3306/`, then run `DAO_TESTS=$(git diff --name-only --diff-filter=AM origin/release/2026.08...HEAD -- src/test/java | sed -n 's#.*/\([A-Za-z0-9_]*\(Dao\|DAO\)[A-Za-z0-9_]*IntegrationTest\)\.java$#\1#p' | paste -sd, -)` and `mvn -B -ntp test -Dtest="$DAO_TESTS" '-Dgroups=spring-context | mariadb-native' -DexcludedGroups=flyway-schema -Dtest.forkCount=1`. Expected list: the ten classes the tasks change, `BillingInrDaoIntegrationTest`, `RaDetailDaoIntegrationTest`, `RaHeaderDaoIntegrationTest`, `BillingServiceDaoIntegrationTest`, `BillingONCHeader1DaoIntegrationTest`, `BillingONExtDaoIntegrationTest`, `BillingOnItemPaymentDaoIntegrationTest` (new), `BillingONEAReportDaoIntegrationTest`, `BillingONFavouriteDaoIntegrationTest` and `CtlBillingServicePremiumDaoIntegrationTest`, plus any that #7166 changed.
  - Flyway lane: for the changed classes that the job's Flyway `-Dtest` list names (`BillingONCHeader1DaoIntegrationTest` among them), run the job's Flyway-lane command with `-Dtest` narrowed to them.
  - Expected: 0 failures, 0 errors and 0 skipped in both lanes.
- [ ] **Step 6: Release evidence tooling,** as `release-verification.yml` runs it. Run:
  ```
  python3 scripts/ci/run-python-release-tests.py --start scripts/ci --output target/verification-tooling/python.json
  python3 scripts/ci/run-python-release-tests.py --start scripts/coverage --output target/verification-tooling/coverage-python.json
  python3 scripts/ci/verify-release-evidence.py validate-plan
  python3 scripts/ci/release-scope-audit.py --inventory-only --output target/verification-tooling/scope.json
  python3 scripts/ci/run-python-release-tests.py --start debian/assets/tests --output target/verification-tooling/debian-python.json
  python3 scripts/ci/run-python-release-tests.py --start scripts/migration/o19/tests --top-level . --output target/verification-tooling/o19-python.json
  ```
  The last two are `debian-python-tests.yml`, which any `src/main/java` change triggers. The commands need `libxml2-utils` and `scripts/ci/requirements.txt` installed, as the workflows do.
  Expected: every command exits 0.
- [ ] **Step 7: SpotBugs on the changed classes.** Run `MAVEN_OPTS=-Xmx4g mvn -B -ntp compile com.github.spotbugs:spotbugs-maven-plugin:spotbugs -Pspotbugs,skip-dependency-lock -Dspotbugs.maxHeapMb=4096 -DskipTests -T 1C`, as `spotbugs.yml` does. Then list the `BugInstance` entries of `target/spotbugs-result.xml` (or `target/spotbugsTemp.xml`) whose source file is one `git diff --name-only origin/release/2026.08...HEAD -- src/main/java` lists.
  Expected: none on lines this branch added. Fix a real one in its owning task; a false positive gets the per-site suppression the Global Constraints describe.
- [ ] **Step 8: JSP compilation.** Run:
  ```
  mvn -B -ntp package -Pjspc -DskipTests=true
  mvn -B -ntp dependency:build-classpath -DincludeScope=compile -Dmdep.outputFile=target/jsp-classpath.txt
  python3 scripts/check-jsp-directives.py --classpath-file target/jsp-classpath.txt
  ```
  Expected: BUILD SUCCESS and no directive errors.
- [ ] **Step 9: Lints.** Run:
  - `bash scripts/lint/check-encoder-null-safety.sh`
  - `bash scripts/lint/check-security-exception-message-convention.sh`
  - `scripts/lint/check-bdd-test-naming.sh`
  - `bash scripts/check-i18n-properties.sh`
  - `bash scripts/lint/check-struts-dtd.sh`
  - `bash scripts/validate_struts_actions.sh`
  - `node scripts/ci/check-workflow-paths.js`
  - every JSP the branch changes or adds: `git diff --name-only origin/release/2026.08...HEAD -- '*.jsp' '*.jspf' | xargs grep -lE '<html[^>]+lang="en"'` prints nothing, and each one that uses `fmt:message` has `fmt:setBundle`.
  - DCO: `for c in $(git rev-list origin/release/2026.08..HEAD); do git log -1 --format=%B $c | grep -qE '^Signed-off-by: .+ <.+>' || echo $c; done` prints nothing.

  Expected: all exit 0 and print no offender.
- [ ] **Step 10: Node tests and their inventory.** Run `node scripts/run-node-release-tests.js --output target/node-ci-results.json`, then `python3 scripts/ci/generate-node-case-inventory.py --report target/node-ci-results.json --output target/node-cases.json` and `diff -u docs/testing/release-2026.08-node-cases.json target/node-cases.json`.
  Expected: PASS with no skip or todo, including `ontario-billing-form-regressions.test.js` and `ontario-billing-correction-regressions.test.js`, and no diff. A diff means a `.test.js` file or a Playwright check changed after Task 50: repeat Task 50 Step 5.
- [ ] **Step 11: Freshness.** Repeat Task 51 Step 7. Expected: exit 0.
- [ ] **Step 12: Browser checks.** If any code changed after Task 49, rebuild the fixed packages and rerun Task 49 Steps 2-6. Expected: as in Task 49.
- [ ] **Step 13: What CI checks that cannot run here.** SonarCloud's quality gate (needs its token) and the six native CDS tiers (any `commn/dao` or `commn/model` edit triggers them) run only in CI. After the PR opens, read their results; a failure goes back to its owning task.

### Task 53: Pull request

**Files:** none in the repository.

- [ ] **Step 1: Push.** Run `git push -u origin claude/peaceful-sagan-bcxqf9`. On a network error, retry up to 4 times with backoff.
- [ ] **Step 2: Write the body from `.github/PULL_REQUEST_TEMPLATE.md`, keeping its headings.**
  - **Description:**
    - the 48 #7154 items, grouped as in this plan, one line each: the defect as the user saw it, then the fix;
    - #7166's table of its 11 #7141 fixes, kept with its commit ids, under a heading saying they were carried from the closed PR #7166;
    - the Decisions table with any defaults the user changed;
    - what stays out of scope, and why.
  - **Related Issues:**
    - `Refs #7154`. Do not close it: E1, B2 and B5 stay open.
    - `Refs #7163`.
    - `Refs #7141`. It stays open until the forward merge.
    - `Supersedes #7166`.
    - Also `Related to #7157` (forward merge), `#7105` (C11 wording) and `#7165` (B6, separate).
  - **Target Branch:** `release/2026.08` is the oldest affected supported line. Forward merges go to `main`, `release/2026.12` and `develop`. On `develop`, A1's double-multiply part (fixed only on 2026.08) and the F7 flu, INR-create and batch-bill reads arrive through the forward merge.
  - **How Was This Tested?** The Task 52 commands with their counts. For each of the five new browser checks, the steps that failed on the unfixed build and passed on the fixed one. The existing Ontario billing browser checks run on the fixed build, with any pre-existing failure.
  - **Checklist:** tick only what is true. DCO, Conventional Commits, no PHI, tests, target branch, version and SCM metadata kept, no published Flyway migration edited.
  - The body ends with the session's PR footer lines.
- [ ] **Step 3: Open the PR.**
  Run:
  ```
  gh api repos/carlos-emr/carlos/pulls -f base=release/2026.08 -f head=claude/peaceful-sagan-bcxqf9 -f title='fix(billing): fix Ontario billing defects from #7154 and #7141' -F body=@$SCRATCH/pr-body.md
  ```
  Expected: 201 and the PR URL. Report the URL, and ask the user whether to watch the PR.
