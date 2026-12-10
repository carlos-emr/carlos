# Handover: Ontario billing inherited-defect fixes (#7154, PR #7175)

This folder lets another agent or developer finish PR #7175 without the original session.
Read this file first, then `ledger.md`.

Remove this `docs/superpowers/handover/` folder before the PR leaves draft. It is working
material, not documentation. The plan file in `docs/superpowers/plans/` stays or goes on the same
decision.

## Where things are

| What | Where |
|---|---|
| Issue being fixed | carlos-emr/carlos#7154 (OSCAR 19 inherited Ontario billing defects) |
| PR | carlos-emr/carlos#7175: draft, base `release/2026.08`, head `claude/peaceful-sagan-bcxqf9` |
| Plan (Tasks 0-53, the binding requirements) | `docs/superpowers/plans/2026-12-10-ontario-billing-inherited-defect-fixes.md` |
| Plan, also posted on the PR | 8 PR comments, ids 7598913111 through 7598923247 |
| Progress ledger: every task, ruling, deferred minor and owed item | `ledger.md` (this folder) |
| Rules every implementer and reviewer followed | `global-constraints.md`, `implementer-instructions.md`, `reviewer-instructions.md`, `rereview-instructions.md` |
| Each task's implementer report and reviewer verdict | `task-records/task-N-report.md`, `task-records/task-N-review.md` |
| Out-of-scope defects found while planning | carlos-emr/carlos#7168 |
| Keep-list umbrella and split issues | #7159, #7160, #7161, #7162, #7163 |
| Merge base with `release/2026.08` | `998bbf0d52` (the "unfixed" build) |

To recreate a task brief: run the superpowers subagent-driven-development `task-brief` script on
the plan, or read the `### Task N` section of the plan directly.

## The user's standing rules (verbatim)

- "no writes on get must move to post"
- "ensure your work is pr to release/2026.08, complete and correct without errors or omissions,
  braking changes or silent failures. drive ci green. do your own code review and make inline
  comments. request code rabbit review. fix valid issues appropriately. commit -s sign off dco on
  my behalf"
- "build any additional tests needed to verify correct behaviour as well, java integration, unit,
  node, playwright etc"
- "make a plan to fix the genuine defects, ensure your work is complete and correct without errors
  omissions silent failures or breaking changes"; "pr to release/2026.08"; "one pr"
- "pr and push draft after the code fixes, put all plan details on the pr, and continue"

Commit trailers used on every commit:
`Signed-off-by: Michael Yingbull <michael@maplecreekmedical.ca>` (the DCO sign-off the user asked
for), plus the session's own Co-Authored-By and Claude-Session lines. Push only to
`claude/peaceful-sagan-bcxqf9`. Never force-push, amend or rebase. Never edit `database/**` or
`.github/**`. Use FAKE data only; never send anything to MOH/MCEDT.

## State at handover (2026-12-10, head `0f71461587`)

Done, each with an implementer, a task review, and fix rounds until the review came back clean:

- **Tasks 0-42:** all code fixes for #7154 (Parts A-F). Commit ranges are in the PR body table and
  in `ledger.md`.
- **Task 43:** browser-check environment. Unfixed debs built from `998bbf0d52`; harness proven
  (billing-on-hospital-shortcut, 10/10). No commit; see `task-records/task-43-report.md`.
- **Post-PR fix `cf9741e6db`:** SpotBugs IMPROPER_UNICODE on `BillingInvoice2Action.isPost()` now
  uses `"POST".equals`. Answered on review thread 4878706213.

Started, not finished:

- **Task 44:** `scripts/billing-on-issue-7141-playwright-checks.js` is committed and pushed in
  `0f71461587`. All ten steps fail on the unfixed install, each for its own defect. **Its task
  review was stopped before it finished, so it has not been reviewed.** Next step: review it
  against the plan's Task 44 using `reviewer-instructions.md`. Weigh the implementer's concerns in
  `task-records/task-44-report.md`:
  - A12 shows a generic banner on the unfixed build, not an error page.
  - C9 is reached by a saved-link GET.
  - C7 opens `/admin/ViewAdmin` directly.
  - A11 blanks the hidden field.

  Its commit carries the subagent's Claude-Session link; that was ruled acceptable (see the
  ledger).

## What remains, in order

1. **Review Task 44** (above). Fix findings, and finish with a scoped re-review.
2. **Tasks 45-48:** browser checks per the plan. Each step must fail on the unfixed install for its
   own defect. Owed browser steps recorded in the ledger, so they must appear in Tasks 45-49:
   - shortcut (T5);
   - gap billing (T7, T8);
   - correction, including a stale correction save (T9-T12);
   - RA renamed-copy banner (T18);
   - MOH re-upload (T19);
   - SOB upload line errors and termination (T22);
   - `ownFeeCodesNote` hint (T23);
   - payments window refusal message (T24);
   - invoice list print returns 405 on GET (T28);
   - one-row Action select-all (T31);
   - private code GST checkbox and stored date (T35);
   - Manage Billing Form "A&B #1" loads its bill type, and a 403 shows `msgLoadBillTypeFailed` (T36);
   - premium tab lists every code (T37);
   - GST "5.5" refused with nothing saved; extend `billing-on-gst-css-benefit-playwright-checks.js` (T38);
   - service code: older row selectable, and same-date round trip (T39);
   - registry refusal page shows the reason (T41);
   - indicator drill-down (T48). The fixture needs a non-refused test outside the window for the
     V4571/5551 patients so they read "Ineligible".
3. **Task 49:** build the fixed debs from the branch head and run every new check. All must pass.
4. **Task 50:**
   - Documentation and i18n parity across all five bundles.
   - Regenerate the node case inventory (`scripts/ci/generate-node-case-inventory.py`). That fixes
     the red **Node Script Regressions** job. New or changed node tests:
     - `billing-on-status-page`
     - `billing-on-private-code-gst-toggle`
     - `manage-billing-form-bill-type-load`
     - `ontario-billing-correction-regressions`
     - `ontario-billing-form-regressions`
     - the new Playwright scripts
   - The Keep sweep.
5. **Task 51:** coverage floor records for every changed or new class. That fixes the red
   **Evidence adapters and reviewed matrix** job, whose `sourceBlob` / `missingSourceFloor` list
   names the exact files. The ledger has the per-task "Owed T51" class lists.
6. **Task 52:** full verification, plus the MariaDB DAO integration tests the ledger lists as
   "Owed T52":
   - BillingInrDao
   - RaDetail, RaHeader
   - BillingServiceDao
   - BillingONCHeader1Dao (`count_larrykain_other`)
   - BillingOnItemPaymentDao
   - BillingONExtDao
   - BillingONEAReportDao
   - CtlBillingServicePremiumDao
   - BillingONFavouriteDao

   Also the maintainer dashboard check on the dev MariaDB.
7. **Final whole-branch review** on the most capable model, then **one fix wave**. Must fix:
   - **T24:** the correction page shows "--$5.00" for a negative balance. Use
     `format(amount.abs())` in `formatCurrency`.
   - **T39 (silent failure):** a one-character perc/min/max (e.g. "5") is not stored, yet the page
     says "is updated". The cause is the `hasPercWithLimits` length>1 guard.

   Final-wave candidates are listed per task in the ledger (deferred minors). Examples:
   - T29: scale assertion.
   - T33: a test for OHIP with null group/specialty.
   - T42: verify `merge(a)` and `merge(b)`.
8. **Add to #7168 (not yet commented there):**
   - Breast, cervical and colorectal indicator queries fail under ONLY_FULL_GROUP_BY
     (pre-existing).
   - `alert-error` is unstyled under Bootstrap 5 on the service code page.
   - A ".00" fee blocks save for percentage codes.
   - The legacy shortcut stores only `percentageRows.get(0)` (T5).
9. **Task 53:** update the PR body. Its scratch source was not kept; edit the live body. Tick the
   checklist, add screenshots, mention the A6 deleted-bill-lines ruling and the C6 "All Providers"
   behaviour, then mark the PR ready.
10. **Get CI green.** Then post your own inline review comments, comment `@coderabbitai review`,
    and fix the findings that hold up. Ask before deciding on any security finding.

## CI at handover (head `0f71461587`)

- Red, expected: **Node Script Regressions** (Task 50) and **Evidence adapters and reviewed
  matrix** (Task 51). This is explained in PR comment 7599584072; do not post about it again.
- **Build and analyze:** on `cf9741e6db` the build and tests passed, but the SonarCloud step
  failed. Maven Central returned HTTP 429 (rate limited) for `sonar-maven-plugin`. A re-run from
  the session was refused with 403. Comment 7600252142 explains it. Check whether it passed on
  `0f71461587`.
- If Sonar raises S2083 on `MohFileStore`, add a per-file exclusion with a source-and-helper
  comment (see `SonarPathTraversalExclusionPolicyUnitTest`).
- Everything else that had finished was green.

## Rebuilding the browser environment

The session container, its Docker daemon and the scratch worktrees do not survive. Recreate them
as `task-records/task-43-report.md` describes. Known workarounds:

- Build the debs with `env -u JAVA_TOOL_OPTIONS`, and pass the proxy through `MAVEN_OPTS`.
  Otherwise `FlywayRunnerJdbcTest` sees an extra stderr line from the child JVM.
- `scripts/deb-docker-validation.sh up` needs `APT_FORCE_HTTPS=true` behind the proxy.
- `carlos-ctl` 1.3.9 is not published as a release. Build it from the pinned source with the
  `candidate_cli_package.py` path; its SHA-256 matched the pin.
- `debian/rules` uses its own `debian/build/m2`, so a mounted `~/.m2` does not seed it.
- Then: `CARLOS_DISPOSABLE_HOST=true DEBS_DIR=<debs> CARLOS_PROVINCE=on scripts/deb-docker-validation.sh up`,
  and `scripts/run-playwright-suite.js --only <check>`.

## Maven

Maven needs Java 25:

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 PATH=$JAVA_HOME/bin:$PATH
```

Focused unit tests:

```bash
mvn -q -o test -Dtest=<Class> -Dsurefire.failIfNoSpecifiedTests=false -DskipITs
```
