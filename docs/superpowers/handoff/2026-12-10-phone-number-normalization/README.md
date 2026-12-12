# Phone and fax number normalization: handoff

> **Recovery update.** Start with the [integration review](integration-review.md) and [proposed PR text](proposed-pull-request.md). The original handoff below describes earlier revisions and historical results.


This folder lets another agent or person pick up the work at any point. It is updated
after every task. The files next to this README are copies of the working notes that
were kept outside git while the work ran:

| File | What it is |
|---|---|
| `progress.md` | The ledger: every task, review, fix round, ruling and owner decision, in order. **Read it first; the last lines say where the work stands.** |
| `global-constraints.md` | The rules every task must follow, copied from the plan. |
| `contract.md` | The contract between CARLOS and carlos-ctl (marker, CLI, environment, report JSON). |
| `reports/task-*-report.md` | Each implementer's report: what was built, tests run, fix rounds. |
| `findings/` | Task B0's verified facts (live MariaDB spikes and code reading). |

## Where the work is

| Repository | Branch | What is on it |
|---|---|---|
| `carlos-emr/carlos` | `claude/admiring-planck-pxf5wj` | Where the spec, the plan and this handoff are edited (docs only). |
| `carlos-emr/carlos` | `claude/phone-normalization-2026.08` | **The code**, plus a mirrored copy of the spec, plan, prototype and this handoff (updated with every sync), so draft PR #7174 carries everything. Cut from `release/2026.08` (998bbf0d5). |
| `carlos-emr/carlos-ctl` | `claude/admiring-planck-pxf5wj` | Part A (tasks A1 to A6), done; version 1.5.0. A follow-up removing the clinic prefix is pending (see below). |
| `carlos-emr/carlos-podman` | (not started) | Task C1. |

Authority, in order: the spec
(`docs/superpowers/specs/2026-12-10-phone-number-normalization-design.md`), then the
plan (`docs/superpowers/plans/2026-12-10-phone-number-normalization.md`). Both live on
`claude/admiring-planck-pxf5wj`. Tracking issue: #7173 (progress checklist, owner
decisions). Draft PR: #7174 (`claude/phone-normalization-2026.08` → `release/2026.08`).

## Taking over

0. Start with [`forward-plan.md`](forward-plan.md): where it stands, how the work is run,
   environment notes (MariaDB tiers, the OSCAR 19 source from Bitbucket via oscargalaxy.org),
   carry-forwards for each remaining task, and open questions for the owner. The same text
   is in the descriptions of #7173 and #7174.
1. Read `progress.md` from the bottom up to the last `complete` line, then the lines after it.
   An implementer or reviewer may have been running when work stopped. Check
   `git status` and `git log` on `claude/phone-normalization-2026.08`. Uncommitted changes
   are an unfinished task: review them against that task's brief, or discard them and
   re-run the task.
2. The checklist in #7173 and the description of #7174 mirror `progress.md`. Keep all
   three updated after each task.
3. Owner decisions are binding and are recorded as `Owner decision` lines. Rulings
   (`Ruling:`) may be revisited with a reason that is written down.

## How the work is run

The plan is executed with the `superpowers:subagent-driven-development` skill:

1. One implementer per task, working from that task's brief. The brief is the task's
   text, extracted from the plan by the skill's `scripts/task-brief PLAN N`.
2. Then one reviewer, for spec compliance and code quality.
3. Then fix rounds (at most 5), each with a scoped re-review.
4. Finally, a whole-branch review once every task is done.

Every decision is written to `progress.md` as a `Ruling:` or `Owner decision` line.

To resume:

1. Clone `carlos` and check out `claude/phone-normalization-2026.08` (for example as a
   worktree at `../carlos-release`). Keep a checkout of `claude/admiring-planck-pxf5wj`
   for the spec and plan.
2. Copy this folder's `progress.md`, `global-constraints.md` and `contract.md` into the
   skill's workspace (`<repo>/.superpowers/sdd/2026-12-10-phone-number-normalization/`,
   which git ignores).
3. Continue from the first task in `progress.md` without a "complete" line.

## Build and test

- **Java 25:** `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64`.
- **Phone unit tests**, run from the code checkout:
  `mvn -o -q test -Dtest='Phone*UnitTest,PublicSourceCorrections*UnitTest'`. Without a
  warm `~/.m2`, drop `-o`.
- **JSP compile** (`jspc` profile):
  `mvn -B -ntp package -Pjspc -DskipTests=true`. Delete `target/jspc*` to force
  re-translation.
- **MariaDB tier tests** (B7, B8, B25 to B29):
  - They need a MariaDB 11.8 server and the `CARLOS_TEST_MARIADB_*` environment
    variables (see `findings/b0-live-findings.md` and `findings/b0-read-findings.md`).
  - Each test class must be added to both `-Dtest=` lists of the ON and BC "Flyway
    schema" lanes in `.github/workflows/maven-project.yml`. The owner allowed that edit.
- **carlos-ctl:** `python3 -m unittest discover -s tests`. Running it with
  `CARLOS_SRC=<release checkout>` fails `test_manifest_loader` and
  `test_sql_escape_contract`. Both also fail at carlos-ctl's base commit `4b8cb5f`:
  carlos-ctl `main` follows develop's manifests. They are not caused by this work.

## Rules that are easy to miss

- Phone numbers are PHI. Never log a value; logs name only the table, field and fix.
- Tests and docs use fictional numbers only (`555-01XX`), apart from examples the spec
  quotes verbatim.
- Commits use Conventional Commits and end with the session trailers shown in
  `git log`. No model name or ID goes in commits or code.
- **The owner allowed:**
  - edits under `database/` for this work;
  - edits to `.github/workflows/maven-project.yml`, `script-regressions.yml` and
    `db-schema-verify.yml`, and only the lines the plan names. Where the Write tool is
    refused, write through the shell.
- The draft PR #7174 is updated as tasks land; keep #7173's checklist current. It is
  marked ready only when the owner asks.
- A published Flyway migration is never edited. The new migrations are only
  `V1.0.59.71` (SQL) and `V1.0.59.72` (Java).

## Open items

`progress.md` has the current list. At the time of writing:

- **Fixes H and L are removed** (owner, 2026-12-10: "no to any two area codes"). The spec
  and plan are amended. Task B3b removes them from the code already built, and
  carlos-ctl needs a follow-up commit that removes the clinic prefix (`CARLOS_PHONE_PREFIX`,
  `--clinic-prefix`, the `phoneprefix` summary line), if the amended plan says so.
- **Carry-forwards** are in `progress.md` as `Carry to Bn` lines. Examples: B13 must
  honour the browser flags in the case file; B27 must confirm that archive kinds
  `left` and `noted` leave the value unchanged.
- **Deferred minor findings** are in `progress.md` as `minor (deferred)` lines. The
  final whole-branch review triages them.
