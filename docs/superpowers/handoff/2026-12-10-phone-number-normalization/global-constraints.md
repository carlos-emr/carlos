## Global Constraints

- **Branch.** The `carlos` topic branch is cut from `release/2026.08` and its pull request
  targets `release/2026.08` (an owner exception, recorded in the PR description as #5442
  and #5444 were). The work does **not** continue on the branch this plan sits on, which was
  cut from `main`. The forward merge to `develop` is not part of this work (#7153).
- **No pull request and no issue is opened until the owner asks.** The issue's title, when
  asked for: "Phone and fax numbers: stored as E.164, read through one object, converted
  once" (type Feature; closes #7148; refers to #852, #3153, #7153).
- **Files under `database/`.** The owner gave permission on 2026-12-10 for this work, and
  the agents doing it, to create and edit files under `database/`. Tasks B7 and B28 do,
  and touch only the files they name. `.claude/settings.json` still lists
  `Write(database/**)` as denied and is not edited by this work; where the Write tool is
  refused for that reason, the file is written through the shell. The owner also gave
  permission on 2026-12-10 to edit three workflows under `.github/workflows/`:
  `maven-project.yml` (Tasks B7, B8 and B25 to B29 add their MariaDB test classes to the
  `-Dtest=` lists), `script-regressions.yml` (Task B13 adds its browser fixture step) and
  `db-schema-verify.yml` (Task B28 adds `src/main/java/db/migration/**` to its path filter).
  Each task changes only those lines, written through the shell where the Write tool is
  refused. Any other workflow change stops and reports.
- **Never edit a Flyway migration present in a published tag.** New migrations only:
  `V1.0.59.71` (SQL) and `V1.0.59.72` (Java). `V1.0.59.68` is reserved by PR #6291 and
  `V1.0.59.66` stays an unused gap.
- **Stored form grammar, verbatim:**
  `\+(?:1[2-9][0-9]{2}[2-9][0-9]{6}|1310[0-9]{4}|[2-9][0-9]{6,14})(?:;ext=[0-9]{1,10})?`
  Longest value 31 characters. Digits are the ten ASCII digits only.
- **Readable form:** `604-555-1234 ext. 22` for North America (assembled by CARLOS code);
  the library's international form for other countries (`+44 20 7946 0958 ext. 22`);
  `310-1234` for a Canadian 310 number.
- **Library boundary.** Only classes in `io.github.carlos_emr.carlos.phone` and its
  subpackages may import `com.google.i18n.phonenumbers`. Dependency:
  `com.googlecode.libphonenumber:libphonenumber:9.0.45`.
- **Column widths.** Contact columns narrower than 32 become `varchar(32)`. History and
  record columns that CARLOS fills from a contact field become `varchar(40)`. No marked
  input has `maxlength` under 40 (10 for an Ext box). A value is never cut off.
- **PHI.** No number, extension, note or patient identifier is logged or printed in a
  report. Logs name the table, field and fix only. Run reports are counts only.
- **Never refuse or rewrite a value the user did not change.** Machine interfaces never
  refuse because of format. Forms refuse, with the typed values kept.
- **The mapping rewrites nothing until a conversion is on record,** and never clears a
  value or drops anything from one.
- **Fields a page requires today stay as they are:** the pharmacy page asks for a fax on
  add and edit, the professional contact page for a work phone. Both rules stay in the
  pages' scripts only; the server and REST keep accepting a blank value.
- **Every commit passes CI by itself.** A commit that edits a file pinned in
  `docs/cds-spec-review.json` re-records its review in the same commit
  (`scripts/cds-spec-crosswalk.py --check` must pass). A pull request to `release/2026.08`
  needs a coverage floor record for every changed Java source
  (`scripts/coverage/manage-coverage-floors.py`) and a `pathBindings` entry in
  `docs/testing/release-2026.08-verification.json` for every changed production path
  (`scripts/ci/release-scope-audit.py`). Each task's last step before its commit is to add
  both for the files it touched.
- **Project rules** (from `CLAUDE.md`): new files carry the CARLOS copyright header
  (`docs/copyright-header-carlos.md`); no `@author`; `SafeEncode` / `<carlos:encode>` for
  every output; parameterized SQL only; `SecurityInfoManager.hasPrivilege` in every action;
  SecurityException text in paren form; test names
  `should<Action>_<context><Condition>` with exactly one underscore; class suffixes from
  `docs/architecture/layer-names.md`; Conventional Commits; never `--amend`, rebase,
  force-push or `--no-verify`; use "CARLOS" in user-facing text.
- **Tests are never skipped, disabled or quarantined to get green.**

