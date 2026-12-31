<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Continue PR #7678 from 31 December 2026

**Scope: the whole web layer, all of it in this pull request. Read [SCOPE.md](SCOPE.md) first.**

**Keep this PR in draft.** The Struts runtime has been removed. The comparison and application redesign are unfinished. The 29 December [README](README.md) is the original plan. This checkpoint supersedes its old counts, release position and prompt. Read the PR body, README, [rules](rules.md), [decisions](answers.md), [recorded access findings](security-findings.md), then [Web pages](../../../web-pages.md). Use this file with [validation](VALIDATION.md), [design acceptance](DESIGN.md), [the architecture guide](../../../architecture/mvc.md) and [the differences register](differences.md).

## Where the work stands, 31 December 2026, 16:59 UTC

1e3d7883e6e is the last pushed state of the code. The text of the pull request has the exact numbers, what was checked and what is open; it is brought up to date with every push. This section names what a newcomer cannot see there.

**Order of the owner since 31 December, 15:05 UTC:** finished work is pushed first, and reviews and browser checks go on beside ("might be good to push and then keep checking"). A line goes up when it compiles, its own tests and the tests over all pages pass, and the local gates are green. Findings are repaired on top.

| Part | State |
| --- | --- |
| Release | `release/2026.08` up to 3baad377503 is merged, `release/xray` stands there too |
| Prepared patches of the table in [README](README.md) | All but `filter-out`, the last step, are on the branch or worked into the line of their module. Do not apply them again |
| Review threads of the first round | Answered in the threads; the owner closes them |
| Modules on the branch | MCEDT (both interfaces) and Ontario billing |
| Modules converted, not on the branch yet | Chart, prescriptions with messenger and ticklers, administration, British Columbia billing with the common pages, demographics with the reports, and the other integrations. Chart, prescriptions, administration, demographics and the integrations are reviewed; their repairs are written or on the way. Of British Columbia billing the repairs of the review are in work |
| Common parts | Validation, tracing and the test for writes are finished and reviewed, and wait for their join. The page standard with tools and three examples is in its last repairs |
| Not begun | The complete comparison on the converted controllers, the other pages and scripts, the old servlets and most helper classes, the steps of Spring Security, coverage records of renamed classes |
| Access repairs for the release | A pull request of their own, #7945. What it changes comes here with the next merge of the release |

What is not on the branch exists only in the worktrees of the running session. The owner gets a copy of it as a Git bundle after larger steps. Do not count it as done.

## Where to start

1. Inspect the checkout and live PR. Keep all work in `carlos-emr/carlos#7678`, head `claude/fervent-wozniak-c3t9dk`, base `release/xray`. Work on the existing head branch. No new branches or PRs. Never base on or merge develop. Never rewrite history, force push or merge the PR. Only the owner merges. Sign off Conventional Commits with `git commit -s`.
2. Keep or restore the PR activity subscription. Follow new comments, reviews, CI and `release/2026.08`. The branch already contains the requested `75114ad4de` through `5093fcfa1b9`. The last checked release tip was `4fd5efbe2b8`. It was **only rehearsed**. Re-read all three refs before any update. Branch contents and current check runs outrank stale notes.
3. Confirm the six follow-ups through `a6ef7ce9ce5` are in your checkout. They are signed-off commits, not patches to reapply. Verify the actual remote head and DCO trailers. Follow [validation](VALIDATION.md) to finish the current checks, then the release integration and comparison. Re-run affected tests on each new revision. The owner wants checks before routine pushes, then the latest release. A handoff checkpoint is not a release sign-off.
4. Leave `database/`, `CLAUDE.md`, `GEMINI.md` and `.claude/` untouched. Reading is permitted. If the release itself changes a protected path, report the exact conflict to the owner. Use FAKE fixtures only. Never omit, skip, disable or dilute a test. Fix every proven defect you find, also one unrelated to the migration ([SCOPE.md](SCOPE.md)), with a failing test first, the fix and a numbered entry. Keep explicit rights unchanged without an owner decision. GitGuardian incidents 29763331 and 38744145 are the owner’s dashboard work. Report any distinct incident separately. Do not close review threads for the owner.
5. Use all useful agent slots. Give each writer an isolated detached worktree and disjoint feature, callers and tests. Keep the primary checkout for integration. Transfer reviewed changes in forward history with sign-off. A reviewer of a feature must have authored none of it. Serialize shared DB profiles, heavyweight Maven builds and evidence directories. Record the exact source, commands, selected and executed counts, zero skips, failures and residuals per batch.

```bash
git status --short --branch
git worktree list
git remote -v
git fetch origin claude/fervent-wozniak-c3t9dk release/xray release/2026.08
git rev-list --left-right --count origin/claude/fervent-wozniak-c3t9dk...HEAD
git log -12 --first-parent --oneline
git merge-base --is-ancestor a6ef7ce9ce5 HEAD
gh pr view 7678 --repo carlos-emr/carlos --json headRefName,headRefOid,baseRefName,isDraft,mergeStateStatus
gh pr checks 7678 --repo carlos-emr/carlos
```

Investigate divergence or a missing ancestor before touching history. Preserve other work. Use full Git history for the `0d948b5fc6b` and `fe36b4c7da0` inputs. Check `git rev-parse --is-shallow-repository` and fetch the necessary history if shallow. On a fresh clone check out the existing tracking branch. For a worker use `git worktree add --detach <unused-directory> <verified-SHA>`. Never point a scratch runner at a shared live DB or at the main checkout’s target directory.

## Restore the work in a new environment

Both archives belong beside this file. From the checkout root run the commands below. Keep the printed temporary directory. Read the extracted README before using a patch. Do not rely on an agent session, a cached WAR or a remote artifact that can expire.

```bash
set -euo pipefail
H=docs/superpowers/handoff/2026-12-29-spring-mvc-migration
R=$PWD
W=$(mktemp -d)
printf '%s\n' "$W"
mkdir "$W/original" "$W/resume"
echo "69d34c80774242eff2c719d2935f82549aa449809e0860bb9fe56aebf99251aa  $H/work.tar.xz" | sha256sum --check --strict
echo "0babed108f87925e6a2098a359df9b53b86cd6b26f8288a3b3059d7f93982d72  $H/resume.tar.xz" | sha256sum --check --strict
tar -xJf "$H/work.tar.xz" -C "$W/original"
tar -xJf "$H/resume.tar.xz" -C "$W/resume"
(cd "$W/resume" && sha256sum --check --strict SHA256SUMS)
T=$W/original/tools
export CARLOS_REPO="$R"
```

* `work.tar.xz` has `wip/`, `drafts/` and `tools/`. Its original patches were prepared against `e9dbbbf60b`. Read [apply-order.txt](apply-order.txt), `plans/`, `tables/` and the relevant `notes/`. Check each against current code. Parts may already have been implemented. Do not blindly apply the archive or take an entire side of a conflict.
* `resume.tar.xz` adds a history and commit map, the comparison schedule, outstanding operations, exact focused tests, release resolution manifest and side-specific patches, 18 compatibility trial patches and a partial 19th patch. It excludes raw recordings, local private settings and licensed Rourke bundles. It contains no replacement for the original archive. Scratch paths mentioned by older notes are provenance, not a dependency for rebuilding.
* If the prior environment survives, `/workspace/scratch/recheck` contains isolated reports, runner plans and staged trials. `/workspace/scratch/pr7678-progress.md` is chronological scratch history. Later entries supersede earlier ones. Do not publish raw scratch logs, reuse private forms outside approved testing, or infer that an old process is still alive. Look at actual outcomes. Pinned runners which require an old HEAD will reject a later one by design. Rebuild against the real new source.

## What changed

Through `0d948b5fc6b`, 34 commits since `52a48c48a81` comprise 32 fix commits for 31 behavior groups, a design document update and a pagination test. `resume/history.tsv` lists those commits and the six follow-ups. See the register for the actual contract of each change. Work ranges from diagnosis selection, provider preferences, lab feeds, MFA and prescriptions through MCEDT, registration, encounter forms, booking, effective consent, documents, refused reads, chart printing and allergy searches. The two D165 commits preserve role and patient isolation. D166 handles real HTML checkbox values in both allergy choosers.

| Additional commit | What to retain |
| --- | --- |
| `7a4fb63934b` | Explicit DrugRef Dockerfile argument for the CI shell check. |
| `4225369d2d4` | Added regression tests for the chart context on all four existing allergy save redirects. |
| `5516b1ebf8f` | Both chart entry paths prepare the authorized header patient before sending layout content. D163 expanded. Convert the interim helper as part of the feature redesign. |
| `ba1d3fcede6` | Shared parse5 helper reads inline fixture scripts in the two JSP tests. |
| `7e264167a1e` | Survey console output is aggregate only. The metric is now `unstableRepeatRenders`. Detailed `--out` format and counts are preserved. |
| `a6ef7ce9ce5` | The stock Debian manifest now matches the two identical deployed editor copies from D138. |

Counts at this code checkpoint are 1,315 route rows, 37 moved operations out of roughly 790, and **935** Java classes still declaring `@PageController`. These counts are different units. Recount from `src/test/resources/mvc/page-routes.tsv`, `moved-operations.tsv` excluding its header and `rg -l '^@PageController\b' src/main/java`. The final target is zero transitional controllers and zero unexplained selector dispatches. A trial in an archive does not count.

## Finish in this order

1. **CI and release.** Finish the gates on the actual head. Check PR activity and status contexts, including workflow retries. Push only `git push origin HEAD:refs/heads/claude/fervent-wozniak-c3t9dk`. Once the checkpoint is verified, refresh release refs. Verify `git merge-base --is-ancestor origin/release/xray origin/release/2026.08` and check that the new commit is the real release tip. Only a non-forced fast-forward of the target ref to an exact newer release commit is authorized. No feature commits to the target. Verify the updated target, then merge `origin/release/xray` **into the PR branch** with ordinary merge history. Do not merge the PR itself. Resolve per path. See `resume/release/resolutions.tsv` and its README. Verify each accepted deletion is absent from the final index, including ancestor-only rows. Confirm protected paths unchanged, no unmerged stages, review locks and checksums, then rebuild and repeat the checks. Keep watching release updates.
2. **Compare before changing the architecture further.** [Validation](VALIDATION.md) specifies the five Ontario adjudications, outstanding 25 groups and separate D164. Complete the full Struts comparison and missing-right runs. Preserve raw history. Every discrepancy needs a decision, evidence and repair or registered reason. Do not start bulk patch integration based only on targeted tests.
3. **Integrate prepared sets.** Follow README plan step 3 and its order of frame, std-1, std-2, rx-1, rx-2, group-2, on-billing-1 and the three firewall-list tests. Check dependencies, update stale inputs, apply only still-needed changes and repeat the module gate in [DESIGN.md](DESIGN.md). Push after checks and follow CI.
4. **Finish operation moves.** Work through admin, demographic, integration, bc-commn, rx, on-billing, documents and chart. Match every module table to callers, tests, permissions and the frozen and retired inventories. Resolve chart before documents at the fax cover. Edit appointment add and edit pages last. Move form save and autosave together in a separate commit. Move all chart note saves together last. Respect the document activation order in [DESIGN.md](DESIGN.md).
5. **Finish controllers, services, forms, pages and scripts**, all rows of [SCOPE.md](SCOPE.md) in its order. Bring whole classes to the standard as touched. Finish feature grouping using `drafts/group/controller-table.tsv`, initially 262 small classes into about 69 features. Follow cohesion, not a quota. Remove the transitional framework with its last consumer. Retain the two upload safeguards. Finish the app/mvc renames together. After POST-only save and cancel routes exist, especially for `/provider/CppPreferences` and `/CaseManagementEntry`, retire `HttpMethodGuardFilter` with equivalent or stronger route tests. Follow [filter removal](notes/filter-out.md), [framework](notes/frame.md) and [wording](notes/words.md). Keep Login2Action until its external contract and authorized pin change are proven.
6. **Prove, review and finish.** Run the complete end-state matrix, independent reviews, repairs and reruns described in both companion files. Update [migration documentation](../../../spring-mvc-migration.md) with actual counts, old URLs, replacements, reasons, BC code list and slot-lock notes, deliberate differences and reproducible evidence. Review generated inventories, coverage floors, log line baselines, dependency locks and checksums at the end. Move enduring decisions and evidence into maintained docs and the PR. Delete this entire handover directory including both archives only after it is no longer needed. Recheck the final deletion commit and obtain independent review of the actual final tree. Leave draft only when everything is proven. The owner merges.

The [original owner questions](README.md#questions-for-the-owner) remain open unless the owner or the current upstream has resolved them. Do not open another PR, change the protected paths, resolve outstanding discussions, change province rights or retire a published interface by assumption. The later owner answer on the Rourke source is recorded in VALIDATION.md. Continue unrelated work when waiting on a real decision.
