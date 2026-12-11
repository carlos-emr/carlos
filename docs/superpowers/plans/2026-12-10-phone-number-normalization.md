# Phone and Fax Number Normalization Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every phone and fax contact field in CARLOS holds nothing or one number as E.164
with an RFC 3966 extension (`+16045551234;ext=22`), read and written through one
`PhoneNumber` object, with legacy data converted once and every original archived.

**Architecture:** A phone package wraps libphonenumber behind strict rules of its own. Each
entity keeps the stored text in its field, returns the readable form from its existing
getter, and a JPA converter normalises what is written. One plain-JDBC class,
`PhoneNumberConversion`, converts legacy data from a Flyway Java migration, from
`carlos-ctl import-o19`, and from `carlos-ctl phone-convert`. One shared browser script
mirrors the North American rules on every form; the server applies the same rules by itself.

**Tech Stack:** Java 25, Hibernate 7.4 (JPA `AttributeConverter`), Spring 7, Struts 7.5.1,
Flyway 13.12.0, MariaDB 11.4+, libphonenumber 9.0.45, plain JavaScript (`node:test`,
Playwright for browser checks), Python 3 (`carlos-ctl`).

**Spec:** `docs/superpowers/specs/2026-12-10-phone-number-normalization-design.md` (approved
by the owner on 2026-12-10). This plan argues from it; where the two disagree, the spec
decides, and once Task B2 lands, the shared case file decides between two readings of the
spec. The prototype beside the spec
(`docs/superpowers/specs/2026-12-10-phone-number-normalization-prototype/`) is throwaway
reference code; its README lists eight places where it differs from the spec.

**Three parts, three repositories, one issue.** Part A is the `carlos-ctl` pull request,
Part B the `carlos` pull request, Part C the `carlos-podman` pull request. They are in one
plan because they share one contract (below). Part A is merged and released first and
stays inert until Part B's commit 9 ships the manifest marker. Parts B and C do not start
until Task B0 has run. Choices this plan made where the spec left one open are listed at
the end, under "Calls made in this plan".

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

## Cross-Repository Contract

Everything Part A and Part C know about Part B is in this section. Part A's tests fake the
Java launch against it; Part B's Task B27 implements it.

**The command.** Launched like `FlywayRunner`, from the deployed webapp:

```
java -cp <WEBAPP>/WEB-INF/classes:<WEBAPP>/WEB-INF/lib/* \
     io.github.carlos_emr.carlos.phone.conversion.PhoneNumberConversionCli \
     <mode> --route <route> [--local-area-code NNN] [--schema NAME]
            [--stale-archive-tables T1,T2,...]
```

| Part | Values |
|---|---|
| `<mode>` | `convert` (changes data), `dry-run` (reads everything, changes nothing, same report), `check` (shape-only count, no library, changes nothing) |
| `--route` | `import`, `demo-data`, `developer-build`, `container-image`, `operator-command`. The Flyway migration uses `migration` and is not launched this way |
| `--local-area-code` | three digits; refused before the run starts when not shaped like an area code or when a service code (`211`…`911`) |
| `--schema` | a schema other than the connection's, for the import's count over the staged dump. A table or column of the field list that the schema lacks is skipped and named in the report |
| `--stale-archive-tables` | route `import` only: contact tables the import emptied or replaced. Archive rows of earlier runs for these tables are deleted inside the run's own transaction, and only when no run of route `import` is on record yet. A second import-route run deletes nothing and changes nothing |
| Credentials | environment `FLYWAY_URL`, `FLYWAY_USER`, `FLYWAY_PASSWORD`, the same three `dbops.run_flyway` sets. Never argv |
| Exit status | `0` done (also when `check` finds values, and when a repeated run changes nothing); `2` bad arguments; `1` failure, with every change rolled back |
| stdout | exactly one JSON document (below). Human-readable lines go to stderr. Neither carries a value or an identifier |

```json
{
  "mode": "convert", "route": "import", "runId": 7, "changed": 1204,
  "notStored": 0, "sevenDigit": 31,
  "byKind": {"converted": 1100, "cleared": 40, "completed": 0, "typo-fixed": 12,
             "text-moved": 30, "note-added": 25, "text-not-kept": 2, "left": 1,
             "noted": 4, "corrected": 0},
  "emptied": {"text-moved": 9, "text-not-kept": 1},
  "byFix": {"A": 4, "B": 5, "C": 1, "D": 0, "E": 0, "G": 1, "I": 0, "J": 1, "K": 0},
  "zerosOrX": 3,
  "byField": [{"table": "demographic", "field": "phone", "kind": "converted", "count": 900}],
  "addedRows": {"demographicExt.phone_preference": 12, "demographicExt.phoneComment": 9},
  "skipped": [{"table": "site", "field": "fax", "reason": "column missing"}],
  "clinicSql": 3
}
```

`notStored` is the count of contact values that are neither empty nor of the stored shape
(after a `convert` it is 0). `check` fills `mode`, `route`, `notStored`, `byField` (kind
`not-stored`) and `skipped` only.

**The migration's one input.** `V1_0_59_72__Convert_phone_numbers` reads the environment
variable `CARLOS_PHONE_LOCAL_AREA_CODE` of the JVM it runs in, which
`carlos-ctl db-migrate --local-area-code NNN` sets. Unset means no area code.

**No clinic prefix (owner, 2026-12-10).** Fix H, the only reader of the clinic's
`phoneprefix`, is withdrawn, so the command has no `--clinic-prefix`, the report no
`clinicPrefix`, `byFix` no `H` or `L`, and the migration no `CARLOS_PHONE_PREFIX`. An
unknown option is a bad argument (exit status 2). `carlos-ctl` still reads `phoneprefix`
itself, to show it beside `sevenDigit`.

**The marker.** The OSCAR 19 schema manifest (`o19map_schema.json` under
`debian/assets/o19-manifest/`, installed under `/usr/share/carlos-emr/o19-manifest/`) gains
one top-level key, named like its neighbours. The manifest's `format` number does not
change: `carlos-ctl`'s loader ignores a top-level key it does not know, so an older
`carlos-ctl` reads the new manifest as before.

```json
"PHONE_CONVERSION": {
  "version": 1,
  "archive_table": "phone_number_original",
  "contact_columns": {"demographic": ["phone", "phone2"], "pharmacyInfo": ["phone1", "phone2", "fax"]},
  "contact_keys": {"demographicExt": ["demo_cell", "hPhoneExt", "wPhoneExt"],
                   "property": ["rxPhone", "faxnumber", "appointmentCardPhone", "appointmentCardFax", "pref.fax", "APPT_CARD_PHONE", "APPT_CARD_FAX"]},
  "whole_columns": {"provider": ["comments"], "clinic": ["clinic_delim_phone", "clinic_delim_fax"]},
  "notes_columns": {"Contact": ["note"], "professionalSpecialists": ["annotation"], "pharmacyInfo": ["notes"], "Institution": ["annotation"]},
  "notes_keys": {"demographicExt": ["phoneComment"]},
  "added_row_keys": {"demographicExt": ["phone_preference", "phoneComment"]}
}
```

The lists are generated from `PhoneFields` (Task B6) by the manifest generator, never typed
by hand. `carlos-ctl` treats the feature as present when the key exists with
`"version": 1`, and as absent otherwise (also when the manifest directory is missing).
A run's `id` is read from the table, never from the report, so a resumed import finds
it: `SELECT MIN(id) FROM phone_number_original WHERE kind='run' AND route='import'`. The first
import run is the one that converted: a repeated launch after a crash records a run row of
its own that changes nothing, and a database receives one import.

**The archive table,** as Part A's verification reads it (Task B7 creates it):

| Column | Type | Meaning |
|---|---|---|
| `id` | `bigint` auto-increment, primary key | |
| `run_id` | `bigint` null | `id` of the run's own row; null for a row written outside a run |
| `route` | `varchar(20)` not null | `migration`, `import`, `demo-data`, `developer-build`, `container-image`, `operator-command`, `rest`, `hl7`, `eform-endpoint`, `cds-import`, `form` |
| `kind` | `varchar(16)` not null | `run`, `converted`, `cleared`, `completed`, `typo-fixed`, `text-moved`, `note-added`, `text-not-kept`, `left`, `noted`, `corrected` |
| `table_name` | `varchar(64)` not null | `*` on a run row |
| `field_name` | `varchar(64)` not null | the column; for a key/value table, the key; `*` on a run row |
| `row_key` | `varchar(191)` not null | the primary key value as text; `*` on a run row |
| `value_before` | `mediumtext` null | |
| `value_after` | `mediumtext` null | |
| `fix` | `char(1)` null | |
| `detail` | `text` null | JSON. On a run row: the report above |
| `created_at` | `datetime` not null | |

Within one `run_id` there is exactly one row per (`table_name`, `field_name`, `row_key`)
among the value kinds, and one `note-added` row per notes field.

## Review Focus

Inputs and conditions the spec implies and does not spell out. Each has a test in the task
named.

1. **Digits that are not ASCII** (`٦٠٤-٥٥٥-١٢٣٤`, `６０４…` apart from the full-width fold):
   the library normalises them to digits, so a careless rule 5 or rule 8 would accept them.
   Only full-width ASCII is folded; any other non-ASCII digit is refused, and is never
   stored. Tests in Task B2.
2. **A very long or hostile value on a machine interface** (10,000 characters, nested
   brackets, thousands of separators): the parser bounds its work (input over 256
   characters is refused before any pattern runs) and returns in bounded time; the whole
   value still moves to the notes and the archive. Tests in Task B2 and Task B21.
3. **NULL versus empty, per column.** A setter given `null` or `""` must store what that
   column's writers store today. `billing_on_3rdPartyAddress.telephone` and `fax` are
   `NOT NULL DEFAULT ''` in the shipped schema, and an adopted OSCAR 19 database can have
   others; a setter that kept NULL where a form posts `""` would make those inserts fail.
   An untouched empty box is left unwritten one level up, by the form check and the
   intake, never by the setter guessing. The conversion never rewrites one as the other.
   Tests in Tasks B8, B9, B12 and B25.
4. **Comparison under the database's collation.** The schema's collations are
   case-insensitive and pad spaces: `'+16045551234 '` equals `'+16045551234'` and
   `';EXT=22'` equals `';ext=22'` in SQL. Every "is this the stored shape" and "does the
   column still hold what was read" test compares bytes (`BINARY`, or in Java), so a value
   with a trailing space or `;EXT=` is found, converted and archived. Tests in Task B8
   (`PhoneStorageCheck`) and Task B25.
5. **More than one row for the same patient and key in `demographicExt`.** The table keeps
   older rows; readers take the latest (`getLatestDemographicExt`: newest `dateCreated`,
   then highest `id`). The conversion converts and archives every row, but the preference,
   the "as received" line and the "extension differs" listing are decided from the latest
   row of each key only, once per patient. Tests in Task B26.

---

# Part A: `carlos-ctl` (lands first, inert until the marker ships)

Repository `carlos-emr/carlos-ctl`, branch cut from its default branch. Tests are stdlib
`unittest` with `unittest.mock.patch.object`; run them with
`python3 -m unittest discover -s tests -t .` and lint with `ruff check carlos_ctl tests`.
MariaDB-backed tests are gated per class on `CARLOS_TEST_MARIADB_SOCKET`, as
`tests/test_etl_mariadb.py` is. The Java class does not exist yet when this part is built:
every test fakes the launch against the contract above.

**File structure**

| File | Responsibility |
|---|---|
| `carlos_ctl/phones.py` (new) | The marker, the Java launch, the report, the area-code check, the warning text, the `phone-convert` verb |
| `carlos_ctl/dbops.py` | `run_flyway` takes extra environment; `db-migrate` takes `--local-area-code` and runs the check; `demo-data` runs the conversion |
| `carlos_ctl/dbadopt.py` | `db-baseline` dry-run counts and closing line |
| `carlos_ctl/o19host.py` | `Host.phone_conversion`, so a port inherits the step with one method |
| `carlos_ctl/o19import.py` | `--local-area-code`, the `phones` phase, the dry-run section, the wiring of verification |
| `carlos_ctl/o19etl.py` | Per-column `post_copy`, the archived-original check, the added-row allowance, `post_copy` for the merge check |
| `carlos_ctl/cli.py`, `man/carlos-ctl.8`, `docs/carlos-ctl.md`, `README.md`, `debian/changelog`, `pyproject.toml`, `carlos_ctl/__init__.py` | Verb table, usage, documentation, version 1.5.0 |
| `tests/test_phones.py`, `tests/test_phones_import.py`, `tests/test_phones_mariadb.py` (new) | Unit, import-driver and live-SQL tests |

### Task A1: The marker and the Java launch

**Files:**
- Create: `carlos_ctl/phones.py`, `tests/test_phones.py`
- Modify: `carlos_ctl/dbops.py` (`run_flyway`, lines 529-562), `carlos_ctl/o19host.py` (class `Host`)

**Interfaces:**
- Consumes: `o19manifest.load("o19map-schema")`, `o19manifest.ManifestError`;
  `dbops._find_java`, `dbops.run`, `dbops.WEBAPP`, `dbops.PROPERTIES`, `config.load`,
  `prop_get`, `prop_unescape`, `die`, `warn`, `log`.
- Produces:
  - `dbops.java_env() -> dict` (the `FLYWAY_URL`/`FLYWAY_USER`/`FLYWAY_PASSWORD`
    environment `run_flyway` builds today, moved into a function) and
    `dbops.run_flyway(command: str, extra_env: Optional[dict] = None) -> int`.
  - `phones.feature() -> Optional[dict]`: the manifest's `PHONE_CONVERSION` section when
    it has `"version": 1`, else `None`. A `ManifestError` or a missing directory is `None`.
  - `phones.valid_area_code(text: str) -> bool`: three digits, first 2-9, not ending `11`.
  - `phones.deployed_prefix() -> str`: `phoneprefix` from `dbops.PROPERTIES`, else `905-`.
    Shown in the summaries only; never passed to the conversion (as amended; see "Follow-up
    to Part A" below).
  - `phones.run_conversion(mode: str, route: str, *, area_code: Optional[str] = None,
    schema: Optional[str] = None, stale_tables: Sequence[str] = ()) -> dict`: launches the contract's command with
    `capture_output`, passes stderr through, returns the parsed JSON. Exit status other
    than 0, or stdout that is not one JSON object, is `die` with the status and no stdout
    echoed.
  - `phones.not_stored_lines(report: dict) -> List[str]`: the warning, counts only.
  - `Host.phone_conversion(self, mode, route, **kw) -> dict`: returns
    `phones.run_conversion(mode, route, **kw)`.

- [ ] **Step 1: Write the failing tests** in `tests/test_phones.py`, class `PhonesLaunchTest`:

```python
def test_feature_is_none_without_the_manifest_key(self):
    with mock.patch.object(phones.o19manifest, "load", return_value={"TABLES": {}}):
        self.assertIsNone(phones.feature())

def test_feature_is_none_when_the_manifest_cannot_be_loaded(self):
    with mock.patch.object(phones.o19manifest, "load",
                           side_effect=phones.o19manifest.ManifestError("gone")):
        self.assertIsNone(phones.feature())

def test_feature_returns_the_section_for_version_1(self):
    section = {"version": 1, "archive_table": "phone_number_original"}
    with mock.patch.object(phones.o19manifest, "load",
                           return_value={"PHONE_CONVERSION": section}):
        self.assertEqual(phones.feature(), section)

def test_area_code_shape(self):
    for good in ("604", "250", "905"):
        self.assertTrue(phones.valid_area_code(good))
    for bad in ("60", "6045", "104", "911", "211", "60a", "", " 604"):
        self.assertFalse(phones.valid_area_code(bad))

def test_launch_passes_credentials_by_environment_only(self):
    report = {"mode": "check", "route": "operator-command", "notStored": 0, "byField": []}
    calls = self._run_conversion("check", "operator-command", stdout=json.dumps(report))
    argv, env = calls[0]
    self.assertEqual(argv[1], "-cp")
    self.assertNotIn("carlos-flyway-runner.jar", argv[2])
    self.assertEqual(argv[3:], ["io.github.carlos_emr.carlos.phone.conversion.PhoneNumberConversionCli",
                                "check", "--route", "operator-command"])
    self.assertEqual(env["FLYWAY_USER"], "carlos")
    self.assertNotIn("s3cret", " ".join(argv))

def test_launch_adds_each_option_once(self):
    calls = self._run_conversion("convert", "import", area_code="604",
                                 schema="o19_import", stale_tables=("demographic", "provider"),
                                 stdout="{}")
    self.assertEqual(calls[0][0][6:], ["--local-area-code", "604",
                                       "--schema", "o19_import",
                                       "--stale-archive-tables", "demographic,provider"])

def test_launch_dies_on_a_failed_run_without_echoing_stdout(self):
    with self.assertRaises(SystemExit):
        self._run_conversion("convert", "import", stdout="604-555-1234", returncode=1)
    self.assertNotIn("604-555-1234", self.captured_output())

def test_warning_gives_counts_and_no_value(self):
    report = {"notStored": 1204, "byField": [
        {"table": "demographic", "field": "phone", "kind": "not-stored", "count": 1200},
        {"table": "pharmacyInfo", "field": "fax", "kind": "not-stored", "count": 4}]}
    text = "\n".join(phones.not_stored_lines(report))
    self.assertIn("1,204 phone and fax values in this database are not in the stored form.", text)
    self.assertIn("`carlos-ctl phone-convert --dry-run`", text)
    self.assertIn("demographic.phone: 1,200", text)
```

`_run_conversion` patches `dbops.config.load`, `dbops.WEBAPP`, `dbops.PROPERTIES`,
`dbops._find_java` and `phones.run` the way `tests/test_reporting.py::_flyway` does, and
returns the list of `(argv, env)` it saw.

- [ ] **Step 2: Run** `python3 -m unittest tests.test_phones -v`. Expected: FAIL,
  `ModuleNotFoundError: carlos_ctl.phones`.
- [ ] **Step 3: Implement.** Move the environment block of `run_flyway` into `java_env()`;
  add `extra_env` (merged after `java_env()`); write `phones.py` with the functions above.
  The warning's first two lines, verbatim:
  `"{n:,} phone and fax values in this database are not in the stored form."` and
  ``"See what a conversion would do with `carlos-ctl phone-convert --dry-run`, then run `carlos-ctl phone-convert`."``
  followed by one `"  {table}.{field}: {count:,}"` line per entry. Add
  `Host.phone_conversion`.
- [ ] **Step 4: Run** `python3 -m unittest tests.test_phones tests.test_reporting tests.test_host -v`.
  Expected: PASS.
- [ ] **Step 5: Commit** `feat: add the phone conversion marker and launcher`.

### Task A2: `carlos-ctl phone-convert`

**Files:**
- Modify: `carlos_ctl/phones.py`, `carlos_ctl/cli.py` (`_VERBS` 281-312, `_USAGE` 21-122)
- Test: `tests/test_phones.py`, `tests/test_cli_arguments.py`

**Interfaces:**
- Consumes: Task A1; `need_root`; `o19host.Host().app_running_refusal()`;
  `dbops.run_flyway("validate")`.
- Produces: `phones.cmd_phone_convert(argv) -> int`, registered as `"phone-convert"`.
  Options, parsed by hand as `dbadopt.cmd_db_baseline` does: `--dry-run`,
  `--local-area-code NNN`, `-h`/`--help`.

- [ ] **Step 1: Write the failing tests**, class `PhoneConvertVerbTest`. Each asserts on the
  `die` text and that `run_conversion` was not called:

| Test | Arrangement | Expected |
|---|---|---|
| `test_refuses_without_the_marker` | `feature()` is `None` | dies with `the installed CARLOS has no phone conversion` |
| `test_refuses_while_the_service_runs` | `app_running_refusal()` returns `"carlos-emr is active"` | dies quoting that reason |
| `test_refuses_with_a_migration_pending` | `run_flyway("validate")` returns 1 | dies with `` run `carlos-ctl db-migrate` first `` |
| `test_refuses_a_bad_area_code` | `--local-area-code 911` | dies with `not an area code` |
| `test_dry_run_changes_nothing` | `--dry-run` | one call, mode `dry-run`, route `operator-command`; prints counts by kind and by fix, `sevenDigit` and `phoneprefix: ` with `deployed_prefix()`; returns 0 |
| `test_convert_passes_the_area_code` | `--local-area-code 604`, `deployed_prefix()` is `604-` | one call, mode `convert`, `area_code="604"`, and no clinic prefix in the call or its argv |
| `test_convert_warns_to_back_up_first` | plain run | `warn` was called with text containing `backup` before the launch |

- [ ] **Step 2: Run** the class. Expected: FAIL, `cmd_phone_convert` missing.
- [ ] **Step 3: Implement** in this order inside `cmd_phone_convert`: help, option parse,
  `need_root("phone-convert")`, marker, area code, service state (skipped for
  `--dry-run`), pending migrations, warning, launch, summary lines. Add the verb to
  `_VERBS` and a usage block to `_USAGE`.
- [ ] **Step 4: Run** `python3 -m unittest discover -s tests -t .`. Expected: PASS,
  including `tests/test_verb_references.py`.
- [ ] **Step 5: Commit** `feat: add the phone-convert verb`.

### Task A3: `db-migrate` area code and the check; `db-baseline` counts; `demo-data`

**Files:**
- Modify: `carlos_ctl/dbops.py` (`cmd_db_migrate` 565-569, `cmd_demo_data` 937-1118),
  `carlos_ctl/dbadopt.py` (`cmd_db_baseline` 893-1059), `carlos_ctl/cli.py`
  (`_NO_ARGUMENT_VERBS` 321-326: remove `db-migrate`)
- Test: `tests/test_phones.py`, `tests/test_dbadopt.py`, `tests/test_cli_arguments.py`

**Interfaces:**
- Consumes: Task A1.
- Produces: `db-migrate [--local-area-code NNN]`; environment
  `CARLOS_PHONE_LOCAL_AREA_CODE` on the Flyway launch when the option is given.

- [ ] **Step 1: Write the failing tests.**

| Test | Expected |
|---|---|
| `test_db_migrate_without_the_marker_is_unchanged` | `run_flyway` called as `("migrate", None)`-equivalent (no phone variables in `extra_env`); `run_conversion` never called; nothing printed about phones |
| `test_db_migrate_area_code_without_the_marker_refuses` | dies with `the installed CARLOS has no phone conversion`; `run_flyway` not called |
| `test_db_migrate_sets_the_area_code_only_when_given` | with the marker and no option: `extra_env` holds no phone variable; with `--local-area-code 604`: `extra_env == {"CARLOS_PHONE_LOCAL_AREA_CODE": "604"}`; `CARLOS_PHONE_PREFIX` is never set |
| `test_db_migrate_warns_and_still_succeeds_when_values_remain` | Flyway returns 0, `check` reports `notStored` 3: `warn` receives `not_stored_lines`; return value 0 |
| `test_db_migrate_does_not_check_after_a_failed_migration` | Flyway returns 1: no `check`; return value 1 |
| `test_db_migrate_refuses_an_unknown_option` | `--frobnicate` dies with `unknown option` |
| `test_demo_data_runs_the_conversion_after_its_load` | with the marker: one `run_conversion("convert", "demo-data")` after the marker table is created and before the two closing `log` lines |
| `test_demo_data_already_loaded_runs_nothing` | the early path makes no launch |
| `test_demo_data_without_the_marker_is_unchanged` | no launch |
| `test_db_baseline_dry_run_reports_phone_counts` (in `tests/test_dbadopt.py`) | with the marker: output holds `seven-digit phone numbers: 31`, `phoneprefix: 905-` (from `deployed_prefix()`, not the report), counts by kind and by fix, and still ends with the existing `Nothing was changed.` line |
| `test_db_baseline_closing_line_names_the_area_code_option` | a real run with `sevenDigit` 31 ends `adopted. Now run: carlos-ctl db-migrate --local-area-code NNN (31 seven-digit phone numbers; this clinic's phoneprefix is 905-)`, the prefix from `deployed_prefix()`; with `sevenDigit` 0 the closing line is today's, unchanged |
| `test_db_baseline_without_the_marker_is_unchanged` | byte-identical output to today's fixtures |

- [ ] **Step 2: Run** them. Expected: FAIL.
- [ ] **Step 3: Implement.** `cmd_db_migrate` parses its one option by hand. `db-baseline`
  calls `phones.run_conversion("dry-run", "operator-command")` against
  the database being adopted (the class skips columns an OSCAR 19 schema lacks). Update
  `tests/test_cli_arguments.py::test_every_listed_verb_ignores_argv_in_its_handler` only
  by removing `db-migrate` from the set it reads.
- [ ] **Step 4: Run** the whole suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat: check for unconverted phone numbers after db-migrate`.

### Task A4: The import step

**Files:**
- Modify: `carlos_ctl/o19import.py` (`_parser` 3776, `_cmd_import_o19` 4986-5069,
  `RUN_FILES` 3743, the dry-run branch 5060-5065)
- Test: `tests/test_phones_import.py` (new), `tests/test_state.py`

**Interfaces:**
- Consumes: Task A1; `phase_done`, `mark_done`, `report_append`; `HOST`;
  `ctx["properties"]` (the bundle's `oscar.properties`, already parsed by `run_p2`);
  `STAGING_SCHEMA`; the schema manifest's `TABLES[table]["class"]`.
- Produces:
  - `import-o19 --local-area-code NNN` (argparse, in `_parser`).
  - `run_phones(ctx) -> None`, called between `run_p6` and `run_p7`. Phase key `"phones"`.
    It is a no-op, with no output and no ledger entry, when `phones.feature()` is `None`.
  - Ledger entry: `state["phases"]["phones"] = {"status": "done", "run_id": int,
    "appended": {"demographicExt": int}, "report": <the JSON report>}`.
  - `phones.stale_tables(section: dict, tables: dict) -> List[str]`: the tables of
    `contact_columns`, `contact_keys` and `whole_columns` whose manifest class is not
    `merge`.
  - `phones.bundle_prefix(properties) -> str`: `phoneprefix` from the bundle, else `905-`;
    shown in the dry-run section only, never passed to the conversion.

- [ ] **Step 1: Write the failing tests** in `tests/test_phones_import.py`, swapping the
  host with `mock.patch.object(o19import, "HOST", host)`:

| Test | Expected |
|---|---|
| `test_step_is_skipped_silently_without_the_marker` | `host.phone_conversion` not called; no `phones` key in the ledger; report unchanged |
| `test_area_code_without_the_marker_refuses_before_anything_runs` | dies with `the installed CARLOS has no phone conversion`; `run_p0` not called |
| `test_step_runs_after_props_and_before_verify` | call order recorded by fakes is `run_p4`, `run_p5`, `run_p6`, `run_phones`, `run_p7` |
| `test_step_passes_route_area_code_and_stale_tables` | `host.phone_conversion("convert", "import", area_code="604", stale_tables=[...copy-class contact tables only...])`; `property` (class `merge`) is not in the list |
| `test_step_records_run_id_and_added_rows_from_the_database` | `run_id` is the result of the `MIN(id)` query in the contract, `appended["demographicExt"]` the result of `appended_row_count_sql("demographicExt", ...)`; neither is taken from the report |
| `test_resumed_import_does_not_repeat_a_finished_step` | with `phases.phones.status == "done"`: no launch |
| `test_resumed_import_repeats_an_unfinished_step_safely` | no `phones` entry but an import run row exists: the launch happens again and the ledger ends with the same `run_id` and `appended` |
| `test_dry_run_reports_counts_from_the_staged_dump` | one `host.phone_conversion("dry-run", "import", schema="o19_import", area_code=...)`; the report gains a `Phone numbers (dry run)` section with counts by kind, by fix, `seven-digit phone numbers`, and `phoneprefix` (from `bundle_prefix`); no value appears |
| `test_dry_run_with_dev_target_says_the_count_was_not_run` | one line, no launch |

- [ ] **Step 2: Run** `python3 -m unittest tests.test_phones_import -v`. Expected: FAIL.
- [ ] **Step 3: Implement** `run_phones` and the dry-run section. The report section's
  lines are counts only. Add any new run file to `RUN_FILES` and to the man page so
  `tests/test_doc_contracts.py` passes.
- [ ] **Step 4: Run** the whole suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat: convert phone numbers as a step of import-o19`.

### Task A5: Verification is told what the step did

This is the part of the design that was read and never run. Prove it first, on MariaDB.

**Files:**
- Modify: `carlos_ctl/o19etl.py` (`copy_value_mismatch_sql` 5951-6007,
  `copy_content_parity` 6097-6231, `APPENDED_ROW_KEYS` 5691-5698, `row_parity` 7195,
  `merge_content_parity` 6481, `_merge_table_parity` 6579), `carlos_ctl/o19import.py`
  (`_row_parity` 2467-2560)
- Test: `tests/test_phones_mariadb.py` (new, live SQL), `tests/test_etl_sql.py`,
  `tests/test_merge_content_parity.py`

**Interfaces:**
- Consumes: the archive table of the contract; `state["phases"]["phones"]`.
- Produces:
  - `post_copy` replacements may be a pair: `{table: (condition, {column:
    expr_or_(condition, expr)})}`. A pair's own condition decides that column; a bare
    expression keeps today's meaning. The `document` use is unchanged.
  - `phones.post_copy(section: dict, run_id: int, arch_table: str) -> Dict[str, Tuple[str, Dict]]`:
    for every contact column, whole column and notes column, the pair
    `(EXISTS(archive row of this run for this table, column and s.<pk>), (that row's value_after))`;
    for a key/value table, one pair on the value column whose archive row is matched on
    `field_name = s.<key column>`. The archive row is read by `run_id`, `table_name`,
    `field_name` and `row_key = CAST(s.<pk> AS CHAR)`, and excludes kind `run`.
  - `phones.archived_original_mismatch_sql(table, entry, src_schema, dst_schema, run_id) -> str`:
    counts archive rows of the run whose `value_before` is not exactly (`<=>` on
    `BINARY`) the value the copy's own expression gives for the staged row.
  - `APPENDED_ROW_KEYS["demographicExt"] = ["id"]`, and `_row_parity` merges
    `state["phases"]["phones"]["appended"]` into the `appended` it passes. A row of
    `demographicExt` with no staging twin must have a key in the marker's
    `added_row_keys`; the twinless `phoneComment` rows must equal in number the run's
    `note-added` archive rows for `demographicExt` whose `value_before` is NULL.
  - `merge_content_parity(..., post_copy=None)` passed down to `_merge_table_parity`, so
    `property` is checked against the archive's "after", not excused.
  - Verification in phase `"P4"` passes no phone expectation (the step has not run);
    phase `"P7"` passes all of the above when `state["phases"]["phones"]` is done.

- [ ] **Step 1: Write the failing live test** `PhoneVerificationMariadbTest` in
  `tests/test_phones_mariadb.py`. It builds a staging schema and a target schema with
  uuid names, each holding `demographic(demographic_no, phone, phone2)`,
  `demographicExt(id, demographic_no, key_val, value)`, `pharmacyInfo(recordID, fax, notes)`,
  `provider(provider_no, comments)` and `property(id, name, value, provider_no)`, copies
  staging to target, then plays the step by SQL: it writes the archive rows and the
  changes a run would make (one converted phone, one cleared placeholder, one number with
  a note moved to `phoneComment`, a new `phoneComment` row, a new `phone_preference` row,
  a `provider.comments` with two tags changed, one `property` fax). Assertions:

| Test | Expected |
|---|---|
| `test_value_check_passes_with_every_change_archived` | `copy_content_parity` with `phones.post_copy(...)` reports no mismatch and marks no contact table unchecked |
| `test_value_check_fails_for_a_change_with_no_archive_row` | changing one more phone by SQL with no archive row gives one mismatch on `demographic` |
| `test_value_check_fails_when_the_stored_value_is_not_the_archived_after` | editing a converted value gives one mismatch |
| `test_archived_original_must_equal_the_staged_value` | `archived_original_mismatch_sql` is 0; after editing one `value_before` it is 1; a `value_before` that differs only by a trailing space counts as a mismatch |
| `test_row_count_allows_exactly_the_added_rows` | `row_parity` passes with `appended={"demographicExt": 2}`; fails with 1, with 3, and when the extra row's key is `demo_cell` |
| `test_merged_property_is_checked_not_excused` | `merge_content_parity` with `post_copy` reports `property` as checked and clean; without the archive row it reports a mismatch |
| `test_key_value_rows_pair_on_the_key_as_well_as_the_row` | two `demographicExt` rows of one patient, one archived: only that one is expected to differ |
| `test_p4_parity_is_not_told_about_phones` | `_row_parity(ctx, phase="P4")` builds no phone `post_copy` |

- [ ] **Step 2: Run** `CARLOS_TEST_MARIADB_SOCKET=/run/mysqld/mysqld.sock python3 -m unittest tests.test_phones_mariadb -v`.
  Expected: FAIL. If the merge helpers cannot express the expectation for `property`,
  stop and report to the owner: excusing `property` by name is the spec's stated
  fallback and is the owner's call to take, not the implementer's.
- [ ] **Step 3: Implement** the four changes above.
- [ ] **Step 4: Run** the whole suite, with and without the socket variable. Expected:
  PASS; `tests/test_etl_sql.py` and `tests/test_merge_content_parity.py` pass unchanged
  apart from new cases for the pair form.
- [ ] **Step 5: Commit** `feat: verify the import's phone conversion against its archive`.

### Task A6: Documentation and release 1.5.0

**Files:**
- Modify: `man/carlos-ctl.8`, `docs/carlos-ctl.md`, `README.md`, `carlos_ctl/cli.py`
  (`_USAGE`), `debian/changelog`, `pyproject.toml`, `carlos_ctl/__init__.py`

- [ ] **Step 1:** Document `phone-convert` (`--dry-run`, `--local-area-code`), `db-migrate
  --local-area-code`, `import-o19 --local-area-code`, the warning after `db-migrate`, the
  dry-run counts, and one sentence that all of it is off beside a CARLOS without the
  marker. State that the conversion needs the service stopped and that a failed migration
  is cleared with `carlos-ctl db-repair` and then `carlos-ctl db-migrate`.
- [ ] **Step 2:** Set the version to `1.5.0` in `pyproject.toml` and
  `carlos_ctl/__init__.py`; add the `debian/changelog` entry.
- [ ] **Step 3: Run** `python3 -m unittest discover -s tests -t .`, `ruff check carlos_ctl tests`
  and `groff -man -Tutf8 man/carlos-ctl.8 >/dev/null`. Expected: PASS, no warnings.
- [ ] **Step 4: Commit** `docs: document the phone conversion commands; release 1.5.0`.
- [ ] **Step 5:** Prove inertness against the released CARLOS: with `CARLOS_SRC` pointing
  at a `release/2026.08` checkout that lacks the marker, run the full suite. Expected:
  PASS with no phone step run. This is acceptance criterion "A newer `carlos-ctl` with a
  CARLOS release that lacks the manifest section runs … exactly as before".

### Follow-up to Part A: no clinic prefix in the launch (owner, 2026-12-10)

Part A was built and pushed (`carlos-ctl` 4b8cb5f..67413e4) before the owner withdrew
fixes H and L ("no to any two area codes!!!"). Fix H was the only reader of the clinic's
prefix in the conversion, so the contract above lost `--clinic-prefix`, the report's
`clinicPrefix`, `byFix` `H` and `L`, and `CARLOS_PHONE_PREFIX`. The class of Task B27 refuses
an unknown option with exit status 2, so this commit lands on the same `carlos-ctl` branch
before 1.5.0 is tagged (if it has been, the commit raises the version, and Task B28's pin
and `Depends` floor follow it) and before Task B27 runs Part A's live tests against the
class.
One commit,
`fix: stop passing the clinic prefix to the phone conversion`:

- `carlos_ctl/phones.py`: `run_conversion` loses `clinic_prefix` and the `--clinic-prefix`
  argument; `cmd_phone_convert` stops passing it; the `phoneprefix:` summary line takes the
  prefix from its caller (`deployed_prefix()`, or `bundle_prefix()` for the import) and no
  longer reads `report["clinicPrefix"]`. `deployed_prefix`, `bundle_prefix` and
  `DEFAULT_PREFIX` stay: the spec still shows the clinic's `phoneprefix` beside the count of
  seven-digit numbers, for the operator's choice of area code (decision 4).
- `carlos_ctl/dbops.py`: `cmd_db_migrate`'s `extra_env` no longer holds
  `CARLOS_PHONE_PREFIX` (only `CARLOS_PHONE_LOCAL_AREA_CODE`, when given); `cmd_demo_data`
  stops passing `clinic_prefix`.
- `carlos_ctl/dbadopt.py`: the `db-baseline` dry run stops passing `clinic_prefix`; its
  closing line takes the prefix from `phones.deployed_prefix()`, not from the report.
- `carlos_ctl/o19import.py`: `_phone_inputs` gives the area code for the launch; the
  bundle's prefix is used only for the dry-run section's `phoneprefix` line.
- Tests (`tests/test_phones.py`, `tests/test_phones_import.py`, `tests/test_dbadopt.py`): as
  Tasks A1 to A4 now state them; the fixture reports drop `clinicPrefix` and the `H` and
  `L` keys of `byFix`; no assertion names `--clinic-prefix`, `clinic_prefix` or
  `CARLOS_PHONE_PREFIX`; the assertions that the `phoneprefix:` line shows the properties'
  value stay.
- Documentation: `man/carlos-ctl.8` and `docs/carlos-ctl.md` describe the `phoneprefix`
  setting in the summary, which stays; neither names `--clinic-prefix` or
  `CARLOS_PHONE_PREFIX`, so no change is expected. Check, and correct anything that does.
- Run `python3 -m unittest discover -s tests -t .` and `ruff check carlos_ctl tests`.
  Expected: PASS.

---

# Part B: `carlos` (the large pull request)

Branch cut from `release/2026.08`. Eleven commits in the spec's order ("One issue, three
pull requests"); a commit may be several tasks, and each task ends in its own commit unless
it says "same commit as". Commands, from the repository root:

| What | Command |
|---|---|
| One Java test class | `mvn test -Dtest=<ClassName>` |
| Unit tests | `mvn test -Dgroups="unit"` |
| One script test | `node --test scripts/<name>.test.js` |
| All script tests, as CI runs them | `node scripts/run-node-release-tests.js --output target/node-ci-results.json` |
| Node case inventory (pins every `scripts/*.test.js` by hash) | `python3 scripts/ci/generate-node-case-inventory.py --report target/node-ci-results.json --output docs/testing/release-2026.08-node-cases.json` |
| Dependency lock | `mvn se.vandmo:dependency-lock-maven-plugin:lock` (file `dependencies-lock.json`) |
| CDS crosswalk | edit `reviewedImplementationSha256` and add a `reviewNotes` line in `docs/cds-spec-review.json`, run `python3 scripts/cds-spec-crosswalk.py --write-fixtures`, then `--check` |
| Coverage floor | `python3 scripts/coverage/manage-coverage-floors.py --import-from <evidence.json> --source <java path>` (records under `scripts/coverage/floors/`) |
| Scope audit | `python3 scripts/ci/release-scope-audit.py --inventory-only --output target/verification-tooling/scope.json` |
| Fresh ON and BC MariaDB tier | `python3 scripts/ci/run-cds-native-tier.py --maven <mvn>` (`--refresh-schema-contracts` regenerates `on.json` and `bc.json`) |

**File structure.** New code lives in one package tree; everything else is edits.

| Path | Responsibility |
|---|---|
| `src/main/java/io/github/carlos_emr/carlos/phone/PhoneNumber.java` | The immutable value: states, stored grammar, readable form, every output method |
| `…/phone/PhoneNumberParser.java` | The reader: rules 1 to 13, the fixes, taking out what is not the number, the extension-field reader. The only class with `PhoneNumber` that imports libphonenumber |
| `…/phone/PhoneFieldKind.java`, `PhoneRoute.java`, `PhoneFix.java`, `PhoneRefusal.java`, `PhoneReadContext.java`, `PhoneReading.java`, `ExtensionReading.java` | Small enums and records the reader takes and returns |
| `…/phone/PhoneFields.java`, `PhoneField.java` | The field list: every phone-like column and key, its kind, its notes field, its form controls |
| `…/phone/PhoneColumn.java` | The three lines every entity getter, setter and accessor share |
| `…/phone/StoredPhoneNumberConverter.java`, `PhoneStorageState.java`, `PhoneStorageCheck.java`, `PhoneConversionStateLoader.java` | The mapping, whether it is active, the shape-only count, the check at start |
| `…/phone/PhoneFormValidator.java`, `PhoneFormValue.java`, `PhoneFormResult.java` | The check behind every interactive writer |
| `…/phone/PhoneIntakeService.java`, `PhoneNoteComposer.java`, `PhonePreferenceService.java` | Machine interfaces: store, move, archive; the notes lines; the stored preference |
| `…/phone/archive/PhoneOriginalRow.java`, `PhoneOriginalWriter.java`, `PhoneOriginalDao.java` | One archive row; its JDBC insert (shared with the conversion); the Spring wrapper |
| `…/phone/adapter/XtnPhoneComposer.java`, `XtnPhoneParser.java`, `ContactPointPhoneComposer.java`, `CdsPhoneComposer.java`, `CdsPhoneParser.java` | HL7, FHIR and CDS shapes, so the core imports none of those libraries |
| `…/phone/conversion/PhoneNumberConversion.java`, `PhoneConversionReport.java`, `PublicSourceCorrections.java`, `ClinicSqlScan.java`, `PhoneNumberConversionCli.java` | The one-time conversion, plain JDBC, no Spring |
| `src/main/java/db/migration/common/V1_0_59_72__Convert_phone_numbers.java` | The Flyway Java migration; only calls the conversion. The one class outside the CARLOS namespace |
| `…/phone/review/PhoneReview2Action.java`, `PhoneReviewViewModelAssembler.java`, `PhoneReviewViewModel.java`, `PhoneReviewDao.java` | The review page |
| `src/main/webapp/share/javascript/carlosPhoneInput.js`, `src/main/webapp/WEB-INF/jspf/carlos-phone-input.jspf` | The shared browser script and the fragment that puts it on a page |
| `scripts/fixtures/phone/phone-number-cases.json`, `phone-entry-generated.json`, `public-source-corrections.json`; `scripts/generate-phone-entries.js` | The shared case file, the generated entries and their tool, the eleven corrections |
| `database/mysql/migration/common/V1.0.59.71__phone_number_columns_and_archive.sql` | Widening, InnoDB, the archive table |

Names the spec left to the builder are settled here: entity accessors are `<field>AsNumber()`
(`phoneAsNumber()`, `faxAsNumber()`, `privatePhoneNumberAsNumber()`), not `phoneNumber()`,
because three fields already end in `Number`. The run record is a row of kind `run` in the
archive table, so the schema change stays one table. "Marked seen" on the review page is
a `property` row per list (`phoneReview.seen.<list>`, value: the highest archive `id`
seen). The preference rows the conversion writes carry provider number `-1` (the system
account the demo data already exempts).

### Task B0: Verify first

Nothing else in Parts B and C starts until this task's findings are written down, because
each could change a later task. No product code. Output: a section "Verified before
building" appended to this plan, one line per item with what was run and what was seen.

**Files:**
- Modify: `docs/superpowers/plans/2026-12-10-phone-number-normalization.md`

- [ ] **Step 1: MariaDB 11.8, three runs** on a throwaway database, with Hibernate 7.4.14
  and Flyway 13.12.0 from the release's `pom.xml`: (a) an `AttributeConverter` on a
  `String` column normalises `:p` parameters and literals in `phone = …` queries and bulk
  updates, and not `LIKE` patterns; (b) a Java migration in package `db.migration.common`
  is found through `classpath:db/migration/common`, runs between SQL migrations in version
  order, a failure part way rolls its changes back, is recorded as failed, and
  `FlywayRunner repair` then `migrate` completes it; (c) `ALTER TABLE … MODIFY … varchar(32)`
  with `ALGORITHM=INSTANT` succeeds on InnoDB for a nullable, a `NOT NULL DEFAULT ''` and
  an indexed `varchar(20)` column. Expected: as the spec's "How this was checked" reports
  for 10.11.14. A different result stops the plan and goes to the owner.
- [ ] **Step 2:** In the `FlywayRunner` JVM, a Java migration reads an environment
  variable set by the launcher (`System.getenv`). Record the `sql_mode` of the migration's
  connection (the runner's URL has no `jdbcCompliantTruncation=false`).
- [ ] **Step 3:** List every tool that assumes a migration is a `.sql` file. Known:
  `scripts/schema-contract.py` refuses a history row whose type is not `SQL` (lines 78-85)
  and hashes only `V*.sql`; `scripts/ci/cds_war_manifest.py`;
  `CdsExportImplementationIdentityService`; `.devcontainer/db/scripts/populate_db.sh`
  (applies `V*.sql` with the `mariadb` client). Check `scripts/flyway-migration-order.test.js`,
  `scripts/migration/o19/generate_manifests.py` and `scripts/ci/verify-flyway-baseline.sh`.
  Task B28 changes each one found.
- [ ] **Step 4:** Run the `jspc` profile on the untouched branch and record its command
  and time; Tasks B9 to B20 use it to prove no JSP stops translating.
- [ ] **Step 5:** Trace which form-record columns CARLOS fills from a contact field (29
  candidates in the ON contract, 31 in BC, narrower than 40), starting from the sixteen
  `Frm*Record` classes that read `demographic` by JDBC and the four forms that limit such
  boxes (`formbchppg1.jsp`, `formMentalHealthForm1.jsp`, `formDischargeSummary.jsp`,
  `formbcinr.jsp`). Record the list, and that widening each to 40 keeps its table inside
  MariaDB's row size. Task B7 widens exactly this list.
- [ ] **Step 6:** Read how the CDS import writes `phoneComment` today and how the export
  treats it; whether the REST patient record carries every `demographicExt` key in
  `extras`; whether any reader depends on an empty `demo_cell`, `hPhoneExt` or `wPhoneExt`
  row existing; whether a disabled Master Record phone box is omitted from the request;
  whether any REST, SOAP or CDS length limit is under 36.
- [ ] **Step 7:** Nothing to verify here. Two points the spec left for a guide nobody
  could read were settled by the owner on 2026-12-10 as best practice, and the pull
  request says they are a best-practice choice and were not checked against the
  receivers' guides:
  - **FHIR.** A North American number goes out in the readable national form
    (`604-555-1234 ext. 22`) and any other number in the international form
    (`+44 20 7946 0958`), which are the two notations of E.123 that base FHIR points to.
    The preferred number, and only that one, carries `rank` 1, a standard element of
    `ContactPoint`. An extension is part of the value. Never a `*`.
  - **WCB and Teleplan.** Their fields are a three-digit area code and a seven-digit
    number. A number outside North America cannot be written that way, so both fields
    are left empty for it: nothing is sent in place of a number cut to fit. An extension
    is never sent in those fields.
- [ ] **Step 8:** Read every preset fax number in `eformbox` (about 700) and whether any
  shipped template carries a visible `otherFaxInput`. Record the count that does not read
  as one whole number; those are listed in the PR.
- [ ] **Step 9:** Read `scripts/ci/run-cds-native-tier.py` and one `@Tag("mariadb")` test:
  record the system property that hands a test its JDBC properties, and where a new
  MariaDB-backed test class is registered so the tier runs it. Tasks B7, B8, B23 to B28
  and B29 use it.
- [ ] **Step 10:** Read `scripts/ci/run-ci-browser-fixtures.py` and its contract file:
  record how a static browser fixture and its test are registered. Task B13 uses it.
- [ ] **Step 11: Commit** `docs: record what was verified before building the phone work`.

## Verified before building

Task B0, run and read on 2026-12-10 against `release/2026.08` at `998bbf0d5`. This section is
the record and stands on its own: the fuller logs it was written from
(`.superpowers/sdd/2026-12-10-phone-number-normalization/b0-live-findings.md` and
`b0-read-findings.md`) are working notes outside the repository (git-ignored) and may not
exist for a later reader. Live runs used MariaDB 11.8.10 and JDK 25, with Hibernate
7.4.14.Final, Flyway 13.12.0 and `mariadb-java-client` 3.5.11 as the release `pom.xml` pins
them, and fictional 555-01XX numbers only. Every result of items 1a, 1b and 1c on 11.8.10
matches what the spec's "How this was checked" reports for MariaDB 10.11.14. The one place
the plan's own wording was wrong (1a) is already corrected in Task B8.

- **1a. Converter on a `String` column.** Spike `b0/conv`: entity with
  `@Convert(converter = …)` on `phone varchar(32)`, a probe converter that rewrites every
  value and a spec-like one that converts only a whole number. What reached the server was
  read from the converter's own log, `org.hibernate.orm.jdbc.bind` at TRACE and MariaDB
  `general_log`. Seen: `:p`, HQL literals on either side of `=`, `in (:a, :b)`, Criteria
  `equal` and bulk `update … set phone = … where phone = …` (parameters and literals) are all
  converted, e.g. `set phone='+16045550102' where c1_0.phone='+16045550101'`. With the
  spec-like converter, `like '%604-555%'` matches nothing and `like '%604555%'` matches, as
  the spec reports. **But Hibernate passes every `LIKE` pattern through the converter
  too**: parameter, HQL literal and Criteria `like`. The probe turned `%604-555%` into
  `+1604555` before it reached the database, and a `LIKE` operand that is a whole number
  with no wildcard (`604-555-0103`) is converted by either converter. Affects Task B8:
  already amended (commit `69d21858d`): the converter returns any value holding `%` or `_`
  as given, pinned by `shouldPassLikePatternsThrough_whenConversionIsOnRecord`.
- **1b. Java migration through the release `FlywayRunner`.** The release WAR from item 4,
  the launcher built with `debian/build-flyway-runner.sh`, then launched as carlos-ctl
  `run_flyway()` does (`carlos-flyway-runner.jar:WEB-INF/classes:WEB-INF/lib/*`, `FLYWAY_URL`
  in the carlos-ctl `jdbc:mysql:` form, a non-SUPER user, locations `common,on`, server set
  to the packaged `sql_mode=''`). The only additions to `WEB-INF/classes/db/migration/common`
  were spike `V1.0.59.71` (SQL), `V1_0_59_72__Convert_phone_numbers` (Java) and `V1.0.59.73`
  (SQL). Seen: the full ON genesis and every release migration applied on 11.8.10; with
  failure forced after two rows, `.72` was recorded `JDBC`, `success=0`. Its row rewrites,
  archive inserts and its own log insert were all rolled back, and `.73` did not run. The
  next `migrate` was refused (`Detected failed migration to version 1.0.59.72`). `repair`
  then `migrate` applied `.72` and `.73` in version order (ranks 107, 108, 109). A fresh-JVM
  `validate` passed and a further `migrate` applied 0. Note for Task B28: with this
  container's `JAVA_TOOL_OPTIONS` set, the script's `FlywayRunnerJdbcTest` fails on the JVM's
  `Picked up …` banner; unset `JAVA_TOOL_OPTIONS` and `_JAVA_OPTIONS` when building the
  launcher by hand.
- **1c. `ALGORITHM=INSTANT` widening.** Synthetic `varchar(20)` tables in the release charset
  and collation (`utf8mb4` / `utf8mb4_general_ci`, `Dynamic`): nullable, `NOT NULL DEFAULT ''`
  and indexed (`KEY`) to `varchar(32)`, and nullable and indexed on to `varchar(40)`. Then the
  real genesis columns: `demographic.phone`/`phone2`, `billing_on_3rdPartyAddress.telephone`/`fax`
  (`varchar(15) NOT NULL DEFAULT ''`) and indexed `faxes.faxline` (`varchar(11)`) to
  `varchar(32)`. Seen: every one `Query OK, 0 rows affected`, data unchanged, `CHECK TABLE` OK.
  A control (`varchar(32)` → `varchar(64)`, past 255 bytes) was refused with ERROR 1846, so
  INSTANT does refuse when a rebuild is needed. Under the packaged `sql_mode=''`, 22 characters
  into `varchar(20)` were cut to 20 with warning 1265, as the spec reports. The release schema
  has no indexed or `NOT NULL DEFAULT ''` number column that is exactly `varchar(20)`.
- **2. Environment and `sql_mode` in the runner JVM.** The spike Java migration read
  `System.getenv("CARLOS_B0_SPIKE_ENV")`, set only in the launcher's environment, and wrote it
  to a table (`set-by-launcher-44`). carlos-ctl `run_flyway(command, extra_env)` merges
  `extra_env` into `os.environ` before it launches the JVM. The
  migration's own connection reported `@@SESSION.sql_mode = IGNORE_SPACE,STRICT_TRANS_TABLES`,
  with `autocommit=0`, `REPEATABLE-READ` and `utf8mb4_general_ci`, on a server whose global
  `sql_mode` is `''`. Connector/J's default `jdbcCompliantTruncation=true` adds
  `STRICT_TRANS_TABLES`: with `&jdbcCompliantTruncation=false` the session is `IGNORE_SPACE`
  only. So inside the migration a value too long for its column is **refused**
  (`ERROR 1406 Data too long`, seen on a widened `varchar(32)`), not cut. The application's own
  session differs: its URL passes `jdbcCompliantTruncation=false` (`db_name` in
  `src/main/resources/carlos.properties` L54; the probe above gave `IGNORE_SPACE` only for that
  form), so the running application
  does not get `STRICT_TRANS_TABLES` from the driver, and on a packaged server it still cuts an
  over-long value with a warning. Affects Tasks B25 and
  B28: a value the conversion writes that does not fit fails the whole migration and rolls it
  back. Run the widening (`V1.0.59.71`, Task B7) first, and the conversion must never write
  past a column's width.
- **3. Tools that assume a migration is a `.sql` file** (read). They break once `.72` is applied:
  - `scripts/schema-contract.py`: its digest, the `SQL`-only type check (L78-85), the expected
    set and `--verify-war`.
  - `CdsReleaseUpgradeProof.java` (`packagedMigrations`, L115-118).
  - `run-cds-native-tier.py` (`head_migrations`).
  - `CdsImportMariaDbBootstrap.java` L66-71 (migrates with `filesystem:` locations, so the CDS
    tier's reference databases never run `.72`, and the schema contracts would be refreshed from
    unconverted databases). Affects Task B28: add `classpath:db/migration/...`, or a filesystem
    location for the compiled classes.
  - `scripts/lib/deb-upgrade-expectations.py` (with `debian/rules` L247-250).
  - `scripts/ci/o19_package_lifecycle.py`.
  - `scripts/lib/flyway-ledger.js` and its four users (`flyway-migration-order.test.js`,
    `flyway-upgrade-check.test.js`, `flyway-record-release.js`, `flyway-migration-versions.test.js`).
    Its name pattern requires `.sql` and it reads only `database/mysql/migration/{common,on,bc}`.
    Appending the Java path to `scripts/flyway-merge-order.txt` makes `orderErrors` fail ("listed
    but no longer exists" / "not a versioned migration name"); leaving it out lets `.72` escape
    the order, upgrade and floor checks, never be recorded as released, and go unchecked for a
    duplicate 1.0.59.72. Affects Task B28: teach the ledger the Java migration's path.

  These skip `.72` without failing:
  - `populate_db.sh` and `reapply_security_migrations.sh` (`mariadb` client).
  - `verify-flyway-baseline.sh` and `prepare-o19-native.sh` (CLI with `filesystem:`).
  - The `flyway-maven-plugin` and `flyway.conf` (both `filesystem:`).

  These leave a coverage gap:
  - `CdsExportImplementationIdentityService` L94-95 hashes `.sql` only; it needs
    `db/migration/**/*.class`.
  - `cds_war_manifest.py` L166 and its test.
  - `migration_integrity.py` and the `release-scope-audit.py` byte-identical guard.
  - `MigrationColumnListContractUnitTest` L133-136, which does not read Java, so `PhoneNumberConversion`
    names its columns (Task B25).
  - `QueryByExampleReportingClassificationUnitTest` L225-235 reads SQL only, so it sees the archive
    table that `V1.0.59.71` creates but nothing the Java migration does. Affects Task B7: the
    archive table's `restricted` row in `carlos_report_grants.sql` (its Step 4) must come with the
    SQL migration, which this test can see; nothing the Java migration creates is classified.

  `generate_manifests.py` L1244-1259 is unaffected for schema. But if `phone_number_original`
  is given seed or copy rules, `schema-contract.py` `validate_seed_floors` (L44-63) sees the rows
  a fresh BC conversion archives. Affects Task B28 (and Task B7 if B7 gives the archive table
  such rules): account for those rows in the seed floors. `FlywayRunner`, `FlywaySchemaValidator` and
  the MariaDB test harnesses use `classpath:` and run `.72`. Affects Task B28: change each tool
  in the first group, add the class to the CDS identity, manifest and migration guards, and
  accept the `filesystem:` and SQL-client paths that skip `.72`. The path filter of
  `.github/workflows/db-schema-verify.yml` lacks `src/main/java/db/migration/**`. Task B28
  adds it (owner permission, 2026-12-10).
- **4. `jspc` profile on the untouched branch.** Profile `jspc` (`pom.xml` ~L2693,
  `jspc-maven-plugin` 5.0.0 on Tomcat 11.0.29 Jasper, executions `jspc` and
  `jspc-dispatched-fragments`), run as `make jspc` and CI do it: from the release root,
  `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -B -ntp package -Pjspc -DskipTests=true`.
  Seen: BUILD SUCCESS, 6 min 40 s with dependency downloads, and 4 min 45 s warm with `-o`
  (offline works). Translating 1001 JSPs took 35 s and the 8 fragments 0 s; the rest is
  compile, javadoc and the WAR. A rerun over an existing `target/` reported
  `Compilation completed in 0 min, 0 sec`: the plugin skips JSPs whose classes are up to date.
  Affects Tasks B9 to B20: to prove every JSP still translates, delete `target/jspc` and
  `target/jspc-fragments` first (or `mvn clean package -Pjspc -DskipTests=true`). An edited JSP
  is translated again either way.
- **5. Form-record columns filled from a contact field** (read from the sixteen `Frm*Record`
  classes, `BpmhForm2Handler`, `RehabStudyFormService` and the four forms):
  - **ON, 15 columns in 8 tables:**
    - `formBPMH.familyDrPhone`, `familyDrFax` (15)
    - `formConsult.cl_phone`, `cl_fax`, `p_phone`, `t_phone`, `t_fax` (16)
    - `formCounseling.cl_phone`, `cl_fax`, `p_phone` (16)
    - `formIntakeInfo.phone` (20)
    - `formLabReq.phoneNumber` (20)
    - `formLabReq07.phoneNumber` (20)
    - `formLabReq10.phoneNumber` (20)
    - `formMentalHealth.c_homePhone` (10)
  - **BC, 15 columns in 7 tables:** the same tables without `formLabReq07` and `formLabReq10`,
    plus `formBCINR.c_phone1` and `c_phone2` (20).
  - **Excluded:**
    - Typed by the user:
      - `formBCINR.c_phone3`
      - `formDischargeSummary.phoneNumber1-4`
      - `formMentalHealthForm1.telephoneNumber` and `faxNumber`
      - `formRhImmuneGlobulin` `famPhy*` and `refPhy*`
      - `formreceptionassessment.*`
      - `formIntakeInfo.contact`
    - Never posted: `formCounseling.t_phone` and `t_fax`.
    - Unreferenced: `formWCB.w_phone`.
    - Already `text`: `formBCHP` `pg1_phone`, `mdPhone` and `emergContactPhone`.
    - Already 60 or 70: `formBCAR*`, `formBCBirthSumMo*` and `formBCNewBorn*`.

  Row size after widening to 40: largest server row 17,114 bytes (`formLabReq10`, limit 65,535);
  largest InnoDB inline estimate 6,830 bytes (`formBCINR`, limit 8,126 on the packaged 16K page).
  Affects Task B7: widen exactly these 15 + 15 columns (17 distinct names), and change
  `FormIntakeInfo` L262 `columnDefinition` to `varchar(40)`. The `formBCHP` boxes (maxlength 15)
  belong to Tasks B13/B14, not B7.
- **6a. `phoneComment` in CDS.** No CDS element writes it. On import it is restored only as a
  carried `demographicExt` property (`CdsDemographicCarriedValuesResolver` L242-266). That
  resolver skips keys elements already wrote (`hPhoneExt`, `wPhoneExt`, `demo_cell`). On
  export, `CdsExportDemographicPhonesMapper` L118-140 `carryPopulated` carries it, with an
  empty row marked `PROPERTY_KEY_OF_AN_EMPTY_EXTENSION`. Affects Tasks B23/B24: append each
  note and "as received" line to `phoneComment` alongside the carry, and do not let the
  skip-set drop a converted note. Check that the empty-row marker still works once Task B10
  stops writing empty rows.
- **6b. REST `extras`.** `GET /demographics/{id}` and `/basic/{id}` carry every
  `demographicExt` row: `DemographicExtDaoImpl` L98-110 has no key or hidden filter, and
  `DemographicConverter` L214-219 maps every row. `/summary` exposes only `demo_cell`. Affects
  Task B21: whatever Tasks B10/B20 store is visible in `extras` as is.
- **6c. Empty `demo_cell` / `hPhoneExt` / `wPhoneExt` rows.** No functional reader needs one:
  - `OscarAppointmentDaoImpl` uses LEFT JOIN and `DemographicDaoImpl` uses EXISTS, so both
    tolerate a missing row.
  - `DemographicEditVersion.of` L231-235 digests the rows, so adding or removing one makes a
    form opened before the change stale once.
  - `PreventionReporting.jsp` L349-351 throws NPE on a NULL-valued row but not on a missing one.
  - `OscarChartPrinter` prints the labels only when a row exists.
  - REST `DemographicService` L424 and L591 set the contact phone to `""` when a row exists and
    to `null` when none does, so that output changes once rows stop being written.
  - `DemographicUpdate2Action` L218-228 recreates a row (value `""` or `null`) for every edited
    key on every save.

  Affects Tasks B10/B12: they may stop writing empty rows but never write NULL into an existing
  row. Affects Tasks B10 and B21: decide and pin the REST contact phone (`""` or `null`) for a
  patient with no row. Task B25 tells the operator that an edit form open across the upgrade is
  refused once.
- **6d. A disabled Master Record phone box.** It is omitted from the request
  (`DemographicEditHelper.getDisabled` L58-64 emits `disabled`). Today
  `DemographicUpdate2Action.applyForm` L393-394 then calls `setPhone(null)`, and L218-228 and
  L297-301 save a `null` extension row over the existing one: a clearing bug. Affects Task B12:
  a missing parameter for `phone`, `phone2`, `hPhoneExt`, `wPhoneExt` or `demo_cell` means
  "unchanged", and the reader is not run on it. The PR mentions the bug it fixes.
- **6e. Length limits under 36.**
  - XSDs: the CDS schema (`src/main/resources/cds-import/schema/EMR_Data_Migration_Schema_DT.xsd`
    L589-614) and the OMD/HRM schema (`ontariomd_hrm_dt.xsd` L531-554) both limit `phoneNumber`
    to 25 and `phoneExtension` to 5.
  - Export caps of 25: `CdsExportDemographicMapper` L587, `CdsExportPersonalContactMapper` L417,
    `CdsExportPharmacyMapper` L375.
  - Import caps: `CdsDemographicPersister` L876-877 (extension 5; `phoneNumber`, area code,
    exchange and number 25), and `CdsDemographicCarriedValuesResolver` L356 (25) and L646
    (`PHONE_MAX_LENGTH`).
  - `Demographic.PHONE_MAX_LENGTH = 20` (L92, checked L364-365) is enforced by REST
    `DemographicService` (L654, L700, L802-811) and the form actions.
  - REST and SOAP transfer objects have no `@Size` or `@Length`.

  Affects Task B21: raise or replace `PHONE_MAX_LENGTH` 20 in the patient check, which would
  refuse a valid readable number with an extension. Affects Task B23: in the resolver, L356 takes
  a carried `/phoneNumber` text token at most 25 long, and L646 accepts a carried `phone` or
  `phone2` only up to `Demographic.PHONE_MAX_LENGTH`; both must admit the stored and readable
  forms (L646 follows whatever B21 does to the constant; L356 needs its own change), or a
  carried number is cut or refused on import. Affects Tasks B23/B24: an
  extension over 5 digits goes into the note, not the element, and an extension never goes
  inside `phoneNumber`.
- **7. FHIR, WCB and Teleplan.** Nothing to verify. The owner settled both points on
  2026-12-10 as best practice (see Step 7 above), and the PR says they were not checked
  against the receivers' guides. Affects Task B22 only as Step 7 describes.
- **8. Preset fax numbers in eformbox** (`/home/user/eformbox`, files on disk and members of
  550 zips). It holds 923 occurrences in 458 distinct files. By mechanism, in files:
  - 378 with `otherFaxInput.value=`
  - 43 with `faxnumList` options
  - 37 with `recipientFaxNumber` values

  That is 264 distinct values, all North American, in these shapes: `999-999-9999`,
  `99999999999`, `9999999999`, `9-999-999-9999`, `(999)9999999`, `9 999 999 9999`, plus the
  two below. Two values carry surrounding whitespace. **Two do not read as one whole number**
  (4 occurrences, each template also copied under `National_Forms/`):
  - `'705-'` in `EDITHexpecteddeathinhome.html` L105.
  - `'833-9588-3539'` (11 digits, a typo) in the Ruxience Pfizerflex PSP 2021 form.

  Five presets are empty (10 occurrences; the Paxlovid form and two General Public Health
  requisition zips are live, two are commented out). **No shipped template carries its own
  `otherFaxInput`**, visible or hidden; the only one is the hidden box `faxControl.js` L7-23
  creates. Affects Tasks B15/B16: accept every shape above, trim a preset before reading it,
  treat an empty preset as "no number" without an error, and list the two bad presets in the PR. If Task B15 changes how
  `eformGenerator.jsp` L1043-1049 writes a preset, `visualEformEditor.jsp` L2809
  (`/"otherFaxInput"\)\.value="([\d-]*)"/`) must still read it back.
- **9. MariaDB-backed tests: two tiers.**

  **A. The CDS native tier** (`scripts/ci/run-cds-native-tier.py`):
  - A test gets its JDBC settings from a properties file named by `-Dcds.test.properties`.
    Also `-Dcds.ledger.test.properties`, and for a coordinated shard `-Dcds.export.test.properties`.
  - The file holds `jdbcUrl`, `jdbcUser` and `jdbcPassword`.
  - Tests are `@Tag("mariadb")` with `@EnabledIfSystemProperty` (e.g.
    `CdsImportLedgerMariaDbIntegrationTest` L54-58).
  - Register a class in the `CLASSES` tuple (L53-65), or in
    `scripts/ci/cds-coordinated-test-classes.json` when sharded, and optionally in
    `REQUIRED_CASES`.

  **B. The DAO tier** (`MariaDbDaoTestContextInitializer`):
  - Settings come from environment variables, not a system property: `CARLOS_TEST_MARIADB_DAO`,
    `_URL`, `_SCHEMA=flyway`, `_PROVINCE`, `_USER` and `_PASSWORD`.
  - With `flyway`, each context migrates a fresh database from `classpath:` (so `.72` runs there).
  - Pattern: `extends CarlosTestBase`, `@Tag("flyway-schema")`,
    `@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")`
    (`LegacyLabNativeMariaDbIntegrationTest` L19-23).
  - A class runs on MariaDB only once it is named in the explicit `-Dtest=` lists of the ON and
    BC "Flyway schema" lanes of `.github/workflows/maven-project.yml` (L431-438, L445-452).
    Those lanes run with `-Dgroups=spring-context | mariadb-native`; the "generated" lane
    excludes `flyway-schema`.

  Affects Task B7 (`PhoneSchemaMariaDbIntegrationTest`) and the physical tests of Tasks B8 and
  B25 to B29: use tier B, and each new class name must be added to those `-Dtest=` lists.
  The task that writes each class adds it to both lists (owner permission, 2026-12-10). Only the
  CDS tests of Tasks B23/B24 go in tier A. Task B28 also makes that tier's
  `CdsImportMariaDbBootstrap` run `.72` (item 3).
- **10. Static browser fixtures** (`scripts/ci/run-ci-browser-fixtures.py`, contract
  `docs/testing/release-2026.08-ci-browser-fixtures.json`, 21 fixtures). To add one:
  1. Write `scripts/<id>-browser-check.js`. The name must contain `browser`, `playwright` or
     `fixture`, and must not end `.test.js`. It launches the locked Chromium through
     `scripts/lib/playwright-harness`, loads `scripts/fixtures/…` with `page.setContent` (each
     call with the `nosemgrep` justification, as in `scripts/eform-select-prefill-fixture-check.js`
     L45-71), and makes its `node:assert` calls in the file itself (calls in helpers do not count).
     The runner checks the fixture source is unchanged before and after, that every launch is
     the locked Chromium and is closed, and that a `--test` fixture passes exactly its
     `requiredCases` with none skipped.
  2. Add a `run: node scripts/<id>-browser-check.js` step to
     `.github/workflows/script-regressions.yml`, in the contract's order.
  3. Add a contract row: `id`, `command`, `source`, `sourceSha256`, `minimumAssertions`, and
     `requiredCases` if and only if `--test` is used.
  4. Set the contract's `workflowSha256` to the edited workflow's hash.
  5. Raise the count in `scripts/ci/test_ci_browser_fixtures.py` L175 and in
     `docs/testing/release-2026.08-verification.md` L317 to 22.

  `scripts/*.test.js` is discovered without registration. Affects Task B13: write
  `scripts/carlos-phone-input.test.js` plus `scripts/phone-input-browser-check.js` with
  `scripts/fixtures/phone/phone-input-fixture.html`. Task B13 adds the `script-regressions.yml`
  step itself (owner permission, 2026-12-10) and computes `workflowSha256` after that edit. Check which contract file is current on the
  target branch first.

## Commit 1: the phone package

### Task B1: The library and `PhoneNumber`

**Files:**
- Modify: `pom.xml` (a `libphonenumber.version` property set to `9.0.45`, and the
  dependency `com.googlecode.libphonenumber:libphonenumber`), `dependencies-lock.json`
- Create: `…/phone/PhoneNumber.java`, `…/phone/package-info.java`
- Test: `src/test/java/io/github/carlos_emr/carlos/phone/PhoneNumberUnitTest.java`,
  `…/phone/PhoneLibraryBoundaryUnitTest.java`

**Interfaces:**
- Produces, on `public final class PhoneNumber`:

```java
public static PhoneNumber fromStored(String stored);   // never calls the library, never throws
public static PhoneNumber empty();
public static boolean isStoredShape(String text);      // the grammar, ASCII, whole string
public boolean isEmpty();
public boolean isNumber();          // stored shape
public boolean isUnreadable();      // neither
public boolean isShownAsStored();   // a number whose readable form does not read back
public String stored();             // the text given to fromStored, unchanged
@Override public String toString(); // readable form; stored text when it does not read back; text for unreadable
public String e164();               // "+16045551234"; "" unless isNumber
public String international();      // "+1 604-555-1234 ext. 22"
public String rfc3966();            // "tel:+1-604-555-1234;ext=22"
public String dialDigits();         // "6045551234"; "011…" outside North America; never the extension
public String countryCode();        // "1"
public String areaCode();           // "604"; "" for a 310 number and outside North America
public String localNumber();        // "5551234"
public String extension();          // "22" or ""
public String digits();             // every ASCII digit of the stored text, for search and for unreadable text
public PhoneNumber withoutExtension();
public PhoneNumber withFieldExtension(String extensionField); // the number's own extension wins; a blank or non-digit field adds nothing
public boolean sameNumberAs(PhoneNumber other);          // ignores extensions; for unreadable text compares digits, ignoring a leading 1 before ten digits; empty equals nothing
public boolean sameNumberAndExtensionAs(PhoneNumber other);
```

  `equals` and `hashCode` are by `stored()`. There is no public constructor and no method
  that takes typed text: that is `PhoneNumberParser` (Task B2).

- [ ] **Step 1: Write the failing tests** in `PhoneNumberUnitTest` (`@Tag("unit")`, plain
  class). One test per row; each asserts every listed method:

| Test | Stored | Expected |
|---|---|---|
| `shouldGiveEveryForm_forNorthAmericanNumberWithExtension` | `+16045551234;ext=22` | `toString` `604-555-1234 ext. 22`; `e164` `+16045551234`; `international` `+1 604-555-1234 ext. 22`; `rfc3966` `tel:+1-604-555-1234;ext=22`; `dialDigits` `6045551234`; parts `1`, `604`, `5551234`, `22` |
| `shouldGiveInternationalForm_forNumberOutsideNorthAmerica` | `+442079460958;ext=22` | `toString` `+44 20 7946 0958 ext. 22`; `dialDigits` `011442079460958`; `areaCode` `""` |
| `shouldShowSevenDigits_for310Number` | `+13101234` | `toString` `310-1234`; `dialDigits` `3101234`; `areaCode` `""` |
| `shouldKeepLeadingZeros_inExtension` | `+16045551234;ext=007` | `extension` `007`; `toString` `604-555-1234 ext. 007` |
| `shouldShowAsStored_whenReadableFormDoesNotReadBack` | `+2505551234`, `+16045551234;ext=7785550000`, `+13101234;ext=5551234` | `isNumber` true; `isShownAsStored` true; `toString` equals the stored text |
| `shouldReturnTextUnchanged_forUnreadableText` | `604-555-1234 (mom)`, `+16045551234;EXT=22`, `+16045551234 ` | `isUnreadable` true; `toString` and `stored` equal the input; `e164`, `dialDigits` `""`; `digits` `6045551234` (and `604555123422`) |
| `shouldBeEmpty_forNullAndBlank` | `null`, `""`, `"   "` | `isEmpty` true; `toString` `""`; `stored` returns what was given (`null` becomes `""`) |
| `shouldCompareNumbers_ignoringExtension` | `+16045551234;ext=22` and `+16045551234` | `sameNumberAs` true; `sameNumberAndExtensionAs` false |
| `shouldCompareUnreadableText_byDigits` | `1-604-555-1234` and `(604) 555-1234` | `sameNumberAs` true; two empties: false |
| `shouldPreferOwnExtension_overFieldExtension` | `+16045551234;ext=22` with field `201`; `+16045551234` with field `201`; with field `after 5pm` | `…;ext=22`; `…;ext=201`; unchanged |
| `shouldRefuseNonAsciiDigits_inStoredShape` | `+１６０４５５５１２３４`, `+1٦٠٤٥٥٥١٢٣٤` | `isStoredShape` false |

  `PhoneLibraryBoundaryUnitTest` (modelled on `PatientLetterArchitectureUnitTest`): walks
  `src/main/java` and `src/test/java`, and fails for any file outside
  `io/github/carlos_emr/carlos/phone/` whose text contains `com.google.i18n.phonenumbers`.
  Test `shouldKeepLibphonenumber_insideThePhonePackage`.

- [ ] **Step 2: Run** `mvn test -Dtest='PhoneNumberUnitTest,PhoneLibraryBoundaryUnitTest'`.
  Expected: compilation fails, `PhoneNumber` missing.
- [ ] **Step 3: Implement.** The readable North American form is assembled by hand
  (`AAA-EEE-NNNN`, ` ext. ` + digits); the library's `INTERNATIONAL` format is used only
  outside country code 1 and its ` ext. ` suffix is normalised to the same spelling. The
  "reads back" test for `toString` cannot call `PhoneNumberParser` yet: in this task it is
  a package-private hook `PhoneNumber.readBack` defaulting to "North American numbers with
  an extension not shaped like a telephone number read back; others are checked by the
  library's `parse` giving the same E.164"; Task B2 replaces the hook with the parser and
  the test above must still pass.
- [ ] **Step 4: Run** the two tests, then `mvn se.vandmo:dependency-lock-maven-plugin:lock`
  and `mvn validate`. Expected: PASS; the enforcer accepts the new dependency (it has no
  transitive dependencies).
- [ ] **Step 5: Commit** `feat: add the phone number value object and libphonenumber 9.0.45`.

### Task B2: The case file and the reader's rules 1 to 13

**Files:**
- Create: `scripts/fixtures/phone/phone-number-cases.json`, `…/phone/PhoneNumberParser.java`,
  `PhoneFieldKind.java`, `PhoneRoute.java`, `PhoneRefusal.java`, `PhoneReadContext.java`,
  `PhoneReading.java`, `ExtensionReading.java`
- Test: `…/phone/PhoneNumberParserUnitTest.java`, `…/phone/PhoneNumberCasesUnitTest.java`

**Interfaces:**
- Consumes: `PhoneNumber` (Task B1).
- Produces:

```java
public enum PhoneFieldKind { PHONE, FAX, PATIENT_PHONE, EXTENSION }
public enum PhoneRoute { FORM, MACHINE, CDS_IMPORT, CONVERSION, SETTER }   // as amended by Task B3b
public enum PhoneRefusal { AREA_CODE_NEEDED, DIGIT_COUNT, NOTE_BESIDE_NUMBER, MORE_THAN_ONE_NUMBER,
                           NOT_A_NUMBER, EXTENSION_NOT_DIGITS, EXTENSION_CONFLICT, TWO_PREFERRED;
                           public String messageKey(); }   // "phone.error.<camelCase>"
public record PhoneReadContext(PhoneFieldKind kind, PhoneRoute route, String recordRegion,
                               String localAreaCode) {                    // as amended by Task B3b
    public static PhoneReadContext of(PhoneFieldKind kind, PhoneRoute route); }
public record PhoneReading(Outcome outcome, PhoneNumber number, boolean markedPreferred,
                           PhoneFix fix, boolean leftoverDropped, boolean areaCodeAdded,
                           boolean plainAmbiguous, boolean rangeRecognised, boolean zerosOrX,
                           String movedText, PhoneRefusal refusal, int digitCount) {
    public enum Outcome { EMPTY, NUMBER, REFUSED } }
public record ExtensionReading(PhoneReading.Outcome outcome, String digits, PhoneFix fix, String movedText) {}

public final class PhoneNumberParser {
    public static final int MAX_INPUT_LENGTH = 256;
    public static PhoneReading read(String raw, PhoneReadContext context);     // order steps 1, 3 to 7
    public static PhoneReading takeOut(String raw, PhoneReadContext context);  // read, then step 8; never REFUSED
    public static ExtensionReading readExtension(String raw, PhoneRoute route);
    public static String fold(String raw);                                      // rule 1
}
```

  Route `SETTER` is rules 1 and 3 to 13 with no preference mark, no fix and no area code:
  what an entity setter may do without telling anyone. `recordRegion` is an ISO 3166-1
  alpha-2 code or `null`. `PhoneFix` exists as an enum in this task (values `A B C D E G H I J K L`
  as built; `A B C D E G I J K` after Task B3b)
  and no fix is applied until Task B3: in this task a value a fix would read is `REFUSED`.
  As built, this task also had route `ADD_PATIENT_FORM` and a `clinicPrefix` in the context,
  both for fix H only; Task B3b removes them.

- **The case file's shape,** fixed here because the browser test reads it too:

```json
{"cases": [
  {"name": "brackets and a space", "value": "(604) 555-1234", "kind": "phone", "route": "form",
   "country": null, "areaCode": null,
   "outcome": "number", "stored": "+16045551234", "shown": "604-555-1234",
   "preferred": false, "fix": null, "leftover": false, "moved": null, "refusal": null,
   "browser": true}
]}
```

  `browser: true` marks a case the script's test also runs (route `form`, North American
  or left-as-typed). As built the file also had a `prefix` key and route
  `add-patient-form`, for fix H only; Task B3b removes both. `operation` is `"read"` by default
  and `"takeOut"` or `"extension"` where the case is for those.

- [ ] **Step 1: Write the case file** from the spec. It must hold, with the answer the spec
  gives, every example in: "The stored form"; rules 1 to 13; "Extensions" under
  "Standards"; the standards' own written forms (nine); "What the library does to legacy
  values" (ten); the placeholder list, each word in two letter cases; the round-trip
  exception `+989601` as refused; and the Review Focus cases 1 and 2. Cases that need a fix
  or the take-out operation are written now with their final answers and carry
  `"since": "B3"` or `"since": "B4"`; `PhoneNumberCasesUnitTest` skips nothing: in this
  task it asserts those cases are `REFUSED`, and Tasks B3 and B4 delete the `since` keys.
- [ ] **Step 2: Write the failing tests.** `PhoneNumberCasesUnitTest` loads the file as
  `EFormDataUriCarrierUnitTest` loads its own (`resolveProjectPath`, Jackson) and asserts
  outcome, stored, shown, preferred, fix, leftover, moved and refusal for each case, with
  the case's `name` as the assertion description
  (`shouldReadEveryCase_asTheCaseFileSays`). `PhoneNumberParserUnitTest` holds the
  properties a list cannot:

| Test | Assertion |
|---|---|
| `shouldRefuseNonAsciiDigits_forArabicIndicAndOtherScripts` | `٦٠٤-٥٥٥-١٢٣٤`, `६०४-५५५-१२३४` are `REFUSED` with `NOT_A_NUMBER`; `６０４－５５５－１２３４` (full-width) reads as `+16045551234` |
| `shouldRefuseOverlongInput_beforeAnyPatternRuns` | a 10,000-character value of digits and brackets returns `REFUSED` in under 50 ms, and `takeOut` returns `EMPTY` with the whole value as `movedText` |
| `shouldNeverChangeDigits_forGeneratedAcceptedInput` | 200,000 seeded random strings over digits, separators, labels and letters: whenever `read` gives `NUMBER` on route `FORM` with no fix, the digits of `e164()` equal the typed digits apart from rule 8's allowances |
| `shouldReadBack_forEveryLibraryExampleNumber` | for each region's example numbers (fixed, mobile, toll-free, …) that the grammar holds: `read(fromStored(s).toString())` gives `s`, with no extension and with `;ext=1`, `;ext=12345`, `;ext=1234567890`; `+989601` is refused |
| `shouldBeStable_forStoredValues` | `read(s)` on a stored value gives `s` |
| `shouldNotFail_forRandomStoredShapes` | 300,000 seeded values matching the grammar: `fromStored(v).toString()` never throws, and `read(toString())` gives `v` or the value `isShownAsStored` |
| `shouldReportRange_withoutRefusing` | a North American number in an area code the library does not know reads as `NUMBER` with `rangeRecognised` false |
| `shouldDropLeftover_onEveryRoute` | `604-555-1234 ext`, `604-877-6000, ex`, `604 325-4116 loc`, `604-555-1234 (ex`, `604-770-2208 ,` give `+16045551234`-shaped numbers with `leftoverDropped` true on `FORM`, `MACHINE`, `CDS_IMPORT`, `CONVERSION`; on `SETTER` too |
| `shouldReadExtensionField_forDigitsAndLabels` | `22`, `x22`, `ext. 22` give `22`; `n/a` and `""` give `EMPTY`; `after 5pm`, `5551234`, `6045551234` are `REFUSED` (`EXTENSION_NOT_DIGITS`) |

- [ ] **Step 3: Run** `mvn test -Dtest='PhoneNumber*UnitTest'`. Expected: compilation fails.
- [ ] **Step 4: Implement** rules 1 to 13 in the spec's order. Points the signatures do not
  settle: bound the input at `MAX_INPUT_LENGTH` after the fold; "digit" means `'0'..'9'`
  everywhere, never `Character.isDigit`; rule 8 compares typed ASCII digits with the
  result's; rule 10 records the positions of separators before the library sees the
  value; the library is called with region `CA` and its result is used only after rules 7
  to 12 hold. Replace Task B1's `readBack` hook with a call to `read`.
- [ ] **Step 5: Run** the tests. Expected: PASS.
- [ ] **Step 6: Commit** `feat: read phone numbers by thirteen rules, from a shared case file`.

### Task B3: The typo fixes

Built in commits 0852f0045 and 63f7cc7dc with eleven fixes, H and L among them. The owner
withdrew H and L on 2026-12-10 ("no to any two area codes!!!"). This task is stated below
as amended by Task B3b, which makes the built code match it.

**Files:**
- Create: `…/phone/PhoneFix.java` (if not already split out)
- Modify: `…/phone/PhoneNumberParser.java`, `scripts/fixtures/phone/phone-number-cases.json`
- Test: `…/phone/PhoneFixUnitTest.java`

**Interfaces:**
- Produces: `PhoneFix.allowedOn(PhoneRoute route, PhoneFieldKind kind) -> boolean`, exactly
  the spec's second fix table: A, B, C, D, E, G, J on every route and kind (G by the
  field's own kind); I on every route, never `FAX`; K on `CONVERSION`, `MACHINE` and
  `CDS_IMPORT`, never on a form; none on `SETTER`. There is no H and no L (as amended by
  Task B3b).
  `PhoneNumberParser.readExtension` applies fix B on every route except `SETTER`.

- [ ] **Step 1: Add the cases.** Every example in the two fix tables, under "Not fixed",
  and in the bullet list "How they are used" (`604=555-1234 ex 22`, `T: 604=555-1234`,
  `555=1234` and `T: 555-1234` with and without area code 604, `604=555-1234 loc`),
  each on every route its row allows and on one route it does not. Remove
  `since: "B3"` from the cases written in Task B2.
- [ ] **Step 2: Write the failing tests** in `PhoneFixUnitTest`:

| Test | Assertion |
|---|---|
| `shouldAllowEachFix_onlyWhereItsRowSays` | `allowedOn` for all 9 fixes × 5 routes × 4 kinds equals a table written out in the test (as amended by Task B3b) |
| `shouldNeverCombineTwoFixes_forGeneratedInput` | 200,000 seeded values built by applying two different typo patterns to a valid number: none reads as `NUMBER` with a fix |
| `shouldUseNeither_whenTwoFixesDisagree` | a constructed value that two fixes read as different numbers is `REFUSED` (as built: C and K on `639-555-0123-45` on a Philippine record) |
| `shouldChangeOnlyWhatTheFixAllows_forGeneratedInput` | for each fix, over generated inputs: the digits of the result differ from the typed digits only by that fix's allowance (A: none; D: `00`; E: one `0`; K: country code added, trunk `0` removed; I: letters mapped by E.161) |
| `shouldReadFixB_inAnExtensionField` | `ex 22`, `loc 22`, `(x22)`, `Ext #1` give `22`, `22`, `22`, `1` with fix `B` |
| `shouldNotFollowAFix_withAnAreaCode` | `555=1234` with `localAreaCode` 604 on `CONVERSION`: `read` is `REFUSED` |

  As built, the table also held `shouldNameTheEarlierLetter_whenTwoFixesAgree` (H and L
  on `905-416-555-1234`) and a `CanadianAreaCodesUnitTest`, for fix L; Task B3b removes
  both.

- [ ] **Step 3: Run.** Expected: FAIL.
- [ ] **Step 4: Implement.** Each fix is tried by itself on the folded value with the
  preference mark off; its result must pass rules 4 to 13 (K excepted from rule 9, using
  `recordRegion` and the library's validity for that region). Collect the results of all
  allowed fixes; one distinct number means it is used and the earliest letter is named.
  The label words fix I refuses are the spec's twenty, as a constant.
- [ ] **Step 5: Run** `mvn test -Dtest='Phone*UnitTest'`. Expected: PASS.
- [ ] **Step 6: Commit** `feat: fix eleven clear phone number typos, one at a time` (the
  message as built; Task B3b's commit records the withdrawal).

### Task B3b: Remove fixes H and L

The owner's decision of 2026-12-10, "no to any two area codes!!!": a value that carries two
area codes is never fixed into a number (spec, "Fixing clear typos": "There is no fix H and
no fix L"). Task B3 built both, so this task takes them out of the code. Do it before
Task B5 starts; where Task B4 is already under way when this lands, right after B4.
It touches only the files below.

**Files:**
- Modify: `…/phone/PhoneFix.java`, `…/phone/PhoneRoute.java`, `…/phone/PhoneReadContext.java`,
  `…/phone/PhoneNumberParser.java`, `scripts/fixtures/phone/phone-number-cases.json`
- Delete: `…/phone/CanadianAreaCodes.java`, `src/main/resources/phone/canadian-area-codes.json`,
  `src/test/java/…/phone/CanadianAreaCodesUnitTest.java`
- Test: `…/phone/PhoneFixUnitTest.java`, `…/phone/PhoneNumberCasesUnitTest.java`, and any
  other test that builds a `PhoneReadContext` or names `ADD_PATIENT_FORM`

**What the change does:**
- `PhoneFix` loses `H` and `L`; its values are `A B C D E G I J K`. `allowedOn` loses their
  rows and is exactly the spec's second fix table.
- `PhoneNumberParser`: the H and L code paths go (`fixH`, `fixL`, their `case` arms in the
  fix loop, and any helper only they use). A value with two area codes then reads as
  `REFUSED` on every route. On a form, the unbracketed shapes in the spec's message
  table give `DIGIT_COUNT`. A first area code in parentheses gives
  `NOTE_BESIDE_NUMBER` (owner, 2026-12-11). The joined digits prevent a whole number
  from standing on its own, so `takeOut` empties the field.
- `CanadianAreaCodes`, its resource and its test are deleted: fix L was their only user
  (the spec names the list only in L's row, and the CDS import compares area codes as
  digits, not provinces).
- `PhoneReadContext` loses `clinicPrefix` (fix H was its only use; the add-patient form's
  prefill is "what was shown", which the form check of Task B11 gets as the field's `shown`
  value, so it needs no prefix in the reader). `PhoneReadContext.of(kind, route)` is
  unchanged.
- `PhoneRoute` loses `ADD_PATIENT_FORM`: once H is gone it answers every fix and rule
  exactly as `FORM` does, so the add-patient form uses `FORM`. Its Javadoc and the case
  file reader's route mapping (`add-patient-form`) go with it.
- The case file:
  - every case naming fix `H` or `L` is rewritten to the outcome the spec now gives. On
    route `form` it is `refused`: `digitCount` where the spec's message table names the
    shape, otherwise the refusal the matching `form` case already has; on `machine`,
    `cds-import` and `conversion` a `read` is `refused` with that refusal, and a twin with
    `operation: "takeOut"` is `empty` with the whole value as sent in `moved` (carrying
    `since: "B4"` if Task B4 has not landed); a case that only said a fix is not used
    keeps its outcome. The names lose "fix H" and "fix L" and say "two area codes";
  - every case on route `add-patient-form` moves to route `form`; one that then repeats a
    `form` case is deleted;
  - the `prefix` key goes from every case; the two rule 3 cases named "fix H does not
    undo rule 3" stay as rule 3 cases (`905-` alone is empty on `form` and `conversion`);
  - new cases, kind `phone` unless named: `902-782-555-0123`, `250-778-716-8990`, and
    `905-416-555-1234` as a patient's home phone (what OSCAR 19's `905-` prefill leaves),
    each on `form` (`refused`, `digitCount`, 13 digits, `browser: true`) and on
    `conversion` (`read`: `refused`, `digitCount`; `takeOut`: `empty`, the whole value in
    `moved`). New numbers other than these use 555-01XX.

- [ ] **Step 1: Rewrite the cases** as above, and change the tests:

| Test | Change |
|---|---|
| `shouldAllowEachFix_onlyWhereItsRowSays` | the written-out table is 9 fixes × 5 routes (`FORM`, `MACHINE`, `CDS_IMPORT`, `CONVERSION`, `SETTER`) × 4 kinds |
| `shouldNeverCombineTwoFixes_forGeneratedInput` | the generator applies no H or L pattern |
| `shouldNameTheEarlierLetter_whenTwoFixesAgree` | deleted: H and L were the only pair of fixes that could read one value alike, and B3's own search over generated values found no other. The earliest-letter rule stays in the parser |
| `shouldChangeOnlyWhatTheFixAllows_forGeneratedInput` | the generator makes no H or L input; `clinicPrefixDropped` and `sameProvinceAreaCodeDropped` go; each remaining fix is still seen more than 200 times |
| `shouldReadEveryCase_asTheCaseFileSays`, `shouldHoldEveryKey_forEveryCase` | read the case file without `prefix` and without route `add-patient-form` |
| `shouldRefuseTwoAreaCodes_onEveryRoute` (new, `PhoneFixUnitTest`) | `250-778-716-8990`, `905-416-555-1234`, `905-905-555-1234`, `604604-555-1234` and `902-782-555-0123`, in a phone, a fax and a patient's phone: `read` is `REFUSED` with no fix on `FORM`, `MACHINE`, `CDS_IMPORT` and `CONVERSION`; once Task B4 has landed, `takeOut` on `CONVERSION` is `EMPTY` with the whole value as `movedText` |

- [ ] **Step 2: Run** `mvn test -Dtest='Phone*UnitTest'` before the code change. Expected:
  FAIL (the rewritten cases and the new test).
- [ ] **Step 3: Remove** the code above. `grep -rn "CanadianAreaCodes\|clinicPrefix\|ADD_PATIENT_FORM\|add-patient-form" src scripts/fixtures/phone`
  finds nothing.
- [ ] **Step 4: Run** `mvn test -Dtest='Phone*UnitTest'`. Expected: PASS. Coverage floors
  and path bindings are left to Task B30, as for Tasks B1 to B3; none exists yet for the
  deleted files.
- [ ] **Step 5: Commit** `fix: never read a phone value with two area codes as one number`.

### Task B4: Taking out what is not the number; the corrections file

**Files:**
- Modify: `…/phone/PhoneNumberParser.java`, `scripts/fixtures/phone/phone-number-cases.json`
- Create: `scripts/fixtures/phone/public-source-corrections.json`,
  `…/phone/conversion/PublicSourceCorrections.java`
- Test: `…/phone/PhoneTakeOutUnitTest.java`, `…/phone/conversion/PublicSourceCorrectionsUnitTest.java`

**Interfaces:**
- Produces: `PhoneNumberParser.takeOut` complete (step 7, the operator's area code on
  `CONVERSION` only, then the four cases in the spec's order).
  `PublicSourceCorrections.load() -> PublicSourceCorrections` (from the classpath copy of
  the JSON) and `find(String table, String key, String field, String storedExactly) ->
  Optional<Correction>` with `record Correction(String corrected, String error, String source, String checkedOn)`.
  The JSON is packaged by a `pom.xml` resource entry copying
  `scripts/fixtures/phone/public-source-corrections.json` to `phone/` on the classpath.

- [ ] **Step 1: Add the cases** (`operation: "takeOut"`): every example under "Taking out
  what is not the number" and the "stands on its own" paragraph, each with and without
  area code 604, in a phone and in a fax field (the values with two area codes are Task
  B3b's; where B3b has not landed, fix L or H still reads some of them, so leave them to
  it); the seven-digit completion rules
  (service-code exchange, 310 never completed, `555-1234*` completed and marked);
  `555-1234 loc` with 604 completes (the prototype differs; the spec decides). Remove
  `since: "B4"`.
- [ ] **Step 2: Write the corrections file** with the eleven rows of "Corrections from
  public sources", each with `table`, `key`, `field`, `stored`, `corrected`, `error`,
  `source` and `checkedOn: "2026-12-10"`.
- [ ] **Step 3: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldNeverCutANumber_outOfALongerRunOfDigits` (generated) | for 100,000 seeded values, a kept number's digits appear in the input with no digit, and no digit-plus-joining-character, directly before or after |
| `shouldNeverReturnRefused_fromTakeOut` | over the same inputs the outcome is `NUMBER` or `EMPTY`, and `movedText` plus the kept number account for every non-separator character typed |
| `shouldRefuseOnAForm_whatTakeOutWouldTakeApart` | each take-out case, read on route `FORM`, is `REFUSED` with `NOTE_BESIDE_NUMBER`, `MORE_THAN_ONE_NUMBER`, `AREA_CODE_NEEDED`, `DIGIT_COUNT` or `NOT_A_NUMBER` as the spec's message table says |
| `shouldHoldOnlyReviewedCorrections_inTheFile` | every entry has a source; its `corrected` matches the grammar; `takeOut(stored)` on route `CONVERSION` with area code 604 and with none does **not** already give a number equal to `corrected`'s (a correction never overrides the rules); there are exactly eleven |
| `shouldMatchOnlyTheExactStoredValue_whenLookingUpACorrection` | `find("professionalSpecialists", "9038", "phone", "604-682344")` is present; the same key with `604-682-2344` is empty |

- [ ] **Step 4: Run.** Expected: FAIL. **Step 5: Implement.** **Step 6: Run.** Expected: PASS.
- [ ] **Step 7: Commit** `feat: take out what is not the number; add the reviewed corrections`.

### Task B5: Adapters for HL7, FHIR and CDS

**Files:**
- Create: `…/phone/adapter/XtnPhoneComposer.java`, `XtnPhoneParser.java`,
  `ContactPointPhoneComposer.java`, `CdsPhoneComposer.java`, `CdsPhoneParser.java`,
  `…/phone/adapter/package-info.java`
- Test: `…/phone/adapter/XtnPhoneUnitTest.java`, `ContactPointPhoneUnitTest.java`, `CdsPhoneUnitTest.java`

**Interfaces:**
- Produces:

```java
XtnPhoneComposer.fillUnformatted(ca.uhn.hl7v2.model.v26.datatype.XTN xtn, PhoneNumber number);
        // component 12: the readable form for a number, the text for unreadable, nothing for empty
XtnPhoneParser.typedValue(String component1, String countryCode, String areaCode, String localNumber,
                          String extension, String unformatted) -> String;
        // component 1 when present; else "+<cc> <area> <local> x<ext>" from 5 to 8; else component 12; else ""
ContactPointPhoneComposer.value(PhoneNumber number) -> String;      // readable form, or the text
ContactPointPhoneComposer.rank(boolean preferred) -> Integer;        // 1 or null
CdsPhoneComposer.phoneNumberText(PhoneNumber number) -> String;      // readable form without the extension
CdsPhoneComposer.extension(PhoneNumber number) -> String;
CdsPhoneComposer.fits(PhoneNumber number) -> boolean;                 // text ≤ 25 and extension ≤ 5
CdsPhoneParser.typedValue(String phoneNumberText, String areaCode, String number, String exchange) -> CdsTyped;
        // record CdsTyped(String value, boolean partsDisagree): see Task B23 for the parts rules
```

  `XtnPhoneParser` takes strings so it serves both `PhsStarHandler` classes whatever HAPI
  version structure they hold.

- [ ] **Step 1: Write the failing tests:** one per method, with `+16045551234;ext=22`,
  `+442079460958`, unreadable `unlisted`, and empty; for `XtnPhoneParser`, the five
  combinations in the spec's HL7 table row (component 1 present; 5 to 8 only; 12 only;
  1 and 12; all empty). For `CdsPhoneParser`: one text; `areaCode` 604 + `number`
  `5551234`; `areaCode` 416 + `number` `416-555-1234` (the number is read alone);
  `areaCode` 905 + `number` `416-555-1234` and `areaCode` 604 + `number` `416-555-1234`
  (`partsDisagree` true: two area codes, which are never fixed).
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run.** Expected: PASS;
  `PhoneLibraryBoundaryUnitTest` still passes (the adapters import HAPI, not libphonenumber).
- [ ] **Step 5: Commit** `feat: add HL7, FHIR and CDS adapters for phone numbers`.

## Commit 2: the lists that guard against omission

### Task B6: The field list and its build tests

**Files:**
- Create: `…/phone/PhoneFields.java`, `…/phone/PhoneField.java`,
  `src/test/resources/policy/phone-mapping-pending.txt`,
  `src/test/resources/policy/phone-raw-readers.txt`
- Test: `…/phone/PhoneFieldsContractUnitTest.java`, `…/phone/PhoneMappingPolicyUnitTest.java`,
  `…/phone/PhoneRawReaderPolicyUnitTest.java`

**Interfaces:**
- Produces:

```java
public record PhoneField(String table, String column, String key, String xmlTag, Category category,
                         PhoneFieldKind kind, Store store, String notesTable, String notesColumn,
                         String notesKey, String label, boolean filledFromContact,
                         List<String> entityClasses, List<String> formControls) {
    public enum Category { CONTACT, RECORD, FREE_TEXT, SETTING, PROTOCOL, NOT_A_PHONE }
    public enum Store { COLUMN, KEY_VALUE, XML_TAG, DELIMITED_LIST } }
public final class PhoneFields {
    public static List<PhoneField> all();
    public static List<PhoneField> contact();                 // category CONTACT, the 46 fields of the spec's scope table
    public static Optional<PhoneField> find(String table, String columnOrKey);
    public static boolean isContactKey(String table, String key);   // demographicExt and property
}
```

  `label` is the name used in a notes line and on the review page (`Home phone`, `Work
  phone`, `Cell phone`, `Fax`, `Phone`, `Home phone extension`, …). `formControls` are
  `"<jsp path>#<input name>"` strings, filled in Task B13.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldClassifyEveryPhoneLikeColumn_inBothSchemaContracts` | reads `database/mysql/schema-contract/on.json` and `bc.json`; every column whose name matches `(?i)phone\|fax\|tel\|cell\|pager\|mobile\|number\|area` is in `PhoneFields.all()`; fails naming the missing `table.column` |
| `shouldListExactlyTheSpecsContactFields_forTypeContract` | `contact()` equals the table under "Scope: which fields", row by row, written out in the test |
| `shouldRequireWidth40_forRecordColumnsFilledFromAContactField` | each `RECORD` field with `filledFromContact` is at least 40 wide in both contracts. **In this task the assertion reads the allowance file** `phone-mapping-pending.txt` (section `widths`) for columns not yet widened; Task B7 empties the section |
| `shouldMapEveryContactColumn_withTheConverterByField` (`PhoneMappingPolicyUnitTest`) | for each `COLUMN` contact field and each of its `entityClasses`: the field carries `@Convert(converter = StoredPhoneNumberConverter.class)` and `@Access(AccessType.FIELD)`, `@Column(length ≥ 32)`, a `String` getter, and a public `<field>AsNumber()` that is not a bean property. A field listed in `phone-mapping-pending.txt` (section `mapping`) is expected to fail these; a listed field that passes fails the test, so the file can only shrink |
| `shouldReviewEverySourceThatReadsAContactColumn_forRawSql` (`PhoneRawReaderPolicyUnitTest`) | scans `src/main/java`, `src/main/webapp` (JSP, JS), `src/main/resources` (`*.xml`, `*.jrxml`, `apconfig.xml`) and `release/` for SQL or JPQL text naming a contact column of a contact table, or `demographicExt.value`, `property.value`, `provider.comments`; every file found is a line of `phone-raw-readers.txt` (`<path> \| <handling> \| <note>`), and every line names a file that still matches |

  `handling` is one of `entity` (goes through the mapped entity), `object` (wraps the
  value in `PhoneNumber`), `digits` (search by digits), `marked` (an `apconfig.xml` or
  template variable that returns the readable form), `stored` (deliberately shows the
  stored form: Query by Example), `conversion`, or `pending`. This task writes every line
  as found today with `pending` where nothing handles the stored form yet; Task B19 ends
  with a test that no line is `pending`.

- [ ] **Step 2: Run.** Expected: FAIL (classes missing). **Step 3: Implement** the list from
  the spec's scope section, including the hand-listed columns a name scan cannot catch.
  **Step 4: Run.** Expected: PASS, with both pending sections full.
- [ ] **Step 5: Commit** `feat: list every phone field and fail the build for one that is missed`.

## Commit 3: the schema

### Task B7: Wider columns, InnoDB, the archive table

**Files:**
- Create:
  `database/mysql/migration/common/V1.0.59.71__phone_number_columns_and_archive.sql`
- Modify (regenerated by tools): `database/mysql/schema-contract/on.json`,
  `bc.json`, `o19-pre-copy-transitions.json`, `database/mysql/migration/README.md`
- Modify: `src/main/resources/db/reporting/carlos_report_grants.sql`;
  `…/report/data/QueryByExampleSqlValidator.java` (`SECURITY_SENSITIVE_TABLES`, line 98);
  the `@Column(length = …)` of every contact column in the entity classes of Task B9;
  `Demographic.PHONE_MAX_LENGTH` (20 becomes 32); `src/main/resources/cds-export/source-schema/*.json`;
  `debian/assets/o19-manifest/*.json`; `scripts/migration/o19/overrides_schema.py`;
  `scripts/flyway-merge-order.txt`; `.devcontainer/db/scripts/populate_db.sh`;
  `.claude/commands/carlos-dev/resetsql-developer.md`;
  `src/test/resources/policy/phone-mapping-pending.txt` (section `widths` emptied)
- Test: `…/phone/PhoneSchemaMariaDbIntegrationTest.java`

**Interfaces:**
- Consumes: `PhoneFields.contact()` and the `filledFromContact` record columns (Task B6);
  the list from Task B0 step 5.
- Produces: the table `phone_number_original` exactly as the contract's table gives it,
  `ENGINE=InnoDB`, charset and collation as the newest `CREATE TABLE` in
  `V1.0.59.*` declares, with indexes `(run_id, table_name, field_name, row_key)`,
  `(table_name, field_name, row_key, id)` and `(kind, id)`. Every contact column at least
  32 wide; every history and form-record column on the Task B0 list at least 40.

**The migration, in this order.** Every statement is conditional, so applying the file
twice changes nothing (the README's rule for a forward migration):

1. **InnoDB.** For each of the fourteen contact tables (`demographic`, `demographicExt`,
   `provider`, `property`, `clinic`, `site`, `Contact`, `professionalSpecialists`,
   `pharmacyInfo`, `billingreferral`, `billing_on_3rdPartyAddress`, `Institution`,
   `Facility`, `program`): the conditional `ALTER TABLE … ENGINE=InnoDB` of `V1.0.59.37`.
2. **Widen.** One procedure, `carlos_widen_phone_71(table_name, column_name, width)`,
   modelled on `carlos_widen_bpmh_note_60` in `V1.0.59.60`: it keeps the column's type,
   character set, collation, nullability, default and comment; does nothing when the
   column is a text type or already at least `width` wide; and **does nothing when the
   table or column does not exist** (form tables exist in one province only). It is called
   for the 20 contact columns of "Schema" with 32, for `demographicArchive.phone`,
   `demographicArchive.phone2` and `providerArchive.phone` with 40, and for each column of
   the Task B0 step 5 list with 40. The procedure is dropped at the end. No `ALGORITHM`
   clause.
3. **Create** `phone_number_original` with `CREATE TABLE IF NOT EXISTS`.

- [ ] **Step 1: Write the failing test** `PhoneSchemaMariaDbIntegrationTest`
  (`@Tag("integration") @Tag("mariadb")`, enabled and connected as Task B0 step 9
  records; it creates its own schema and drops it; it applies the migration file the way
  `FormBPMHDaoPersistenceIntegrationTest` applies `V1.0.59.60`):

| Test | Assertion |
|---|---|
| `shouldWidenNarrowColumns_keepingNullabilityAndDefault` | a nullable `varchar(20)`, a `NOT NULL DEFAULT ''` `varchar(20)` and an indexed `varchar(15)` contact column are `varchar(32)` afterwards with the same nullability, default, collation and index |
| `shouldLeaveColumn_whenAlready32OrWider` | `site.phone` at `varchar(50)` and a `text` column are unchanged |
| `shouldNotRebuildInnoDbTable_whenWidening` | the table's `TABLE_ID` in `information_schema.INNODB_SYS_TABLES` is the same before and after |
| `shouldConvertMyIsamContactTable_toInnoDb` | a contact table created `ENGINE=MyISAM` is InnoDB afterwards and its columns are widened |
| `shouldSkipFormTable_whenProvinceDoesNotHaveIt` | with one Task B0 form table dropped, the migration succeeds |
| `shouldChangeNothing_whenAppliedTwice` | the output of `SHOW CREATE TABLE` for every touched table is identical after a second application |
| `shouldCreateArchiveTable_withContractColumns` | column names, types and nullability equal the contract's table, row by row, written out in the test |

- [ ] **Step 2: Run** it on the MariaDB tier. Expected: FAIL, the migration file is missing.
- [ ] **Step 3: Write the migration.** Run the
  test. Expected: PASS on fresh ON and BC.
- [ ] **Step 4: Grants.** Add
  `('phone_number_original', 'restricted', NULL, 'Copies of phone and fax values, including values from restricted tables (professionalSpecialists, property)'),`
  to `carlos_report_grants.sql` in the file's one-row-per-line form, and
  `"phone_number_original"` to `SECURITY_SENSITIVE_TABLES`. Run
  `mvn test -Dtest='QueryByExample*UnitTest'`. Expected: PASS.
- [ ] **Step 5: Lengths.** Set each contact column's `@Column(length = …)` to the widened
  width and `Demographic.PHONE_MAX_LENGTH` to 32. No other entity change in this task.
- [ ] **Step 6: Regenerate,** each with its tool, never by hand:
  `python3 scripts/ci/run-cds-native-tier.py --maven mvn --refresh-schema-contracts`;
  `python3 scripts/generate-cds-export-source-schema.py --table <t>` for each changed
  table, a ruling for `phone_number_original` in the source catalogue (not exported: it
  holds copies, not chart data), then
  `python3 scripts/verify-cds-export-source-catalogue.py --refresh-contract-hashes`;
  a ruling for the new table in `scripts/migration/o19/overrides_schema.py` (a CARLOS
  table with no OSCAR 19 source) and
  `python3 scripts/migration/o19/generate_manifests.py --oscar-src <o19 tree>` then
  `--check`; `to_contract_sha256` for both provinces in `o19-pre-copy-transitions.json`;
  one appended line in `scripts/flyway-merge-order.txt`; the next-version line of the
  migration README.
- [ ] **Step 7:** `populate_db.sh` and the developer reset empty `phone_number_original`
  where they reload the other tables.
- [ ] **Step 8:** Empty the `widths` section of `phone-mapping-pending.txt`.
- [ ] **Step 9: Run** `mvn test -Dtest='PhoneFieldsContractUnitTest,QueryByExample*UnitTest,MigrationColumnListContractUnitTest,FlywaySchemaValidatorUnitTest,CdsExportSourceSchema*'`,
  `python3 scripts/ci/test_package_lifecycle.py`, `node --test scripts/flyway-migration-order.test.js`,
  `python3 scripts/cds-spec-crosswalk.py --check` (after re-recording the review of each
  pinned entity whose `@Column` changed). Expected: PASS.
- [ ] **Step 10: Commit** `feat: widen phone columns and add the archive of originals`.

## Commit 4: the entity, the stores, the forms

### Task B8: The converter, its state and the shape check

**Files:**
- Create: `…/phone/PhoneColumn.java`, `StoredPhoneNumberConverter.java`,
  `PhoneStorageState.java`, `PhoneStorageCheck.java`, `PhoneConversionStateLoader.java`
- Modify: `src/main/resources/applicationContext.xml` (the loader bean, after the bean of
  `FlywaySchemaValidator`)
- Test: `…/phone/StoredPhoneNumberConverterUnitTest.java`, `PhoneColumnUnitTest.java`,
  `PhoneConversionStateLoaderUnitTest.java`, `PhoneStorageCheckMariaDbIntegrationTest.java`;
  `src/test/java/…/phone/PhoneStorageStateTestSupport.java` (sets the state for tests)

**Interfaces:**
- Consumes: `PhoneNumber`, `PhoneNumberParser.read`, `PhoneFields`.
- Produces:

```java
public final class PhoneStorageState {
    public enum Status { NO_RUN_RECORD, VALUES_WAITING, ACTIVE }
    public static boolean active();            // false until the loader says otherwise
    public static Status status();
    public static long waitingCount();
    static void set(Status status, long waitingCount);   // the loader, and tests through the support class
}
@Converter
public final class StoredPhoneNumberConverter implements AttributeConverter<String, String> { … }
public final class PhoneColumn {
    public static String shown(String stored);                                  // null stays null
    public static String assign(String current, String typed, PhoneFieldKind kind);
    public static String assignExtension(String current, String typed);
    public static PhoneNumber number(String stored);
    public static boolean unchanged(String current, String typed, PhoneFieldKind kind);
}
public final class PhoneStorageCheck {
    public record Count(String table, String field, long count) {}
    public record Result(List<Count> notStored, List<Count> skipped) { public long total(); }
    public static Result notStored(Connection connection, String schemaOrNull) throws SQLException;
    public static boolean runOnRecord(Connection connection) throws SQLException;   // a row of kind 'run'
}
```

- **The converter's rule** (`convertToDatabaseColumn`; `convertToEntityAttribute` returns
  its argument): `null` and `""` as given; a value of the stored shape as given; a value
  holding `%` or `_` as given (Hibernate 7.4.14 passes every `LIKE` pattern, parameter,
  literal and Criteria alike, through the converter: Task B0, item 1a); when
  `!PhoneStorageState.active()`, as given; otherwise read with
  `PhoneReadContext.of(PHONE, SETTER)` and return `number.stored()` only when the outcome
  is `NUMBER` and `leftoverDropped` is false; anything else as given.
- **`PhoneColumn.unchanged`** is the first rule of "Saving": true when `typed` equals
  `shown(current)` after `PhoneNumberParser.fold` on both; or both read as the same number
  with the same extension; or `current` is null or blank and `typed` is null or reads as
  `EMPTY`.
- **`PhoneColumn.assign`:** when `current` and `typed` are both empty (null, blank, or a
  placeholder typed over nothing) it returns what today's setter stores: `null` for a
  `null` argument, otherwise `""`. It never decides between NULL and `''` any other way,
  because an entity cannot tell a new row from a loaded one and a kept NULL would fail an
  insert into a `NOT NULL` column. Otherwise: `current` (the same reference) when
  `unchanged`; else read on route `SETTER`: `NUMBER` gives the stored form, `EMPTY` gives
  `""` (`null` for a `null` argument), `REFUSED` gives `typed` as given. `assignExtension` is the same over `readExtension(typed, SETTER)`,
  which applies no fix: `x22` and `ext. 22` give `22`, anything it cannot read is kept.
- **`PhoneStorageCheck.notStored`** counts, per contact field, values that are not null,
  not blank and not of the stored shape. For a column and for a key/value key it is one
  SQL count whose shape test compares bytes
  (`NOT (CAST(col AS BINARY) REGEXP '^\\+(?:…)$')`); for the four XML tags and the two
  `|`-separated lists it reads the column and tests each value in Java. A table or
  column the schema lacks is returned under `skipped`. `phone_preference` is never
  counted. It never calls the library.
- **`PhoneConversionStateLoader`** (a Spring bean with the `DataSource`): at start sets
  `ACTIVE` when `runOnRecord` and the total is 0, `VALUES_WAITING` when a run is on
  record and the total is not 0, else `NO_RUN_RECORD`. It logs the status and the count
  and nothing else. A `SQLException` leaves the state passive, is logged, and does not
  stop the start.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldPassEveryValueThrough_whenNoConversionIsOnRecord` | passive: `(604) 555-1234`, `n/a`, `+16045551234`, `null`, `""` are returned as given |
| `shouldStoreReadableNumber_whenConversionIsOnRecord` | active: `(604) 555-1234 x22` and `604-555-1234 ext. 22` give `+16045551234;ext=22` |
| `shouldPassLikePatternsThrough_whenConversionIsOnRecord` | active: `%6045551234%`, `%604-555%`, `604555%`, `604_555_1234` and `+1604555%` are returned as given |
| `shouldStoreTheNumber_whenFormCheckReadsOtherSeparators` | `_`, `=` and `` ` `` between digits are separators (fix A) and `.` is one on every route (rule 6), owner 2026-12-10: the form check (`PhoneReadContext.of(PHONE, FORM)`) reads `604_555_1234`, `604=555-1234` and `604.555.1234` as `+16045551234` (fix A named for the first two, none for the dots), and `assign` of what the browser then posts (`604-555-1234`) stores `+16045551234`. `assign(null, "604.555.1234", PHONE)` stores `+16045551234` directly. `assign(null, "604_555_1234", PHONE)` keeps the text as given, because route `SETTER` applies no fix: a fix is made where it is shown or logged, never in a setter |
| `shouldNeverClearOrDrop_whenConversionIsOnRecord` | active: `n/a`, `905-`, `604-555-1234 ext`, `604-555-1234*`, `604=555-1234`, `604-555-1234 (mom)` are returned as given |
| `shouldKeepCurrent_whenTypedIsWhatWasShown` (`PhoneColumnUnitTest`) | `assign("+16045551234;ext=22", "604-555-1234 ext. 22", PHONE)` and `assign(…, "(604) 555-1234 x22", PHONE)` return the same reference |
| `shouldKeepUnreadableText_whenBrowserChangedOnlyItsSpaces` | current `604-555  1234 (mom)`, typed `" 604-555 1234 (mom)\r\n"`: the same reference |
| `shouldStoreWhatTodaysSetterStores_whenNothingStoredAndNothingTyped` | current `null` or `""` with typed `""`, `"  "` or `n/a`: `""`. With typed `null`: `null` |
| `shouldStoreEmpty_whenPlaceholderReplacesAValue` | current `+16045551234`, typed `n/a` or `""`: `""` |
| `shouldKeepTypedText_whenItCannotBeRead` | typed `604-555-1234 (mom)` over an empty field: the typed text |
| `shouldCountByBytes_notByCollation` (MariaDB) | `+16045551234 ` (trailing space) and `+16045551234;EXT=22` are counted; `+16045551234;ext=22`, `''`, `NULL` and a value of spaces are not |
| `shouldCountKeysTagsAndListEntries_perField` (MariaDB) | one legacy value in `demo_cell`, in `property` `rxPhone`, in `<xml_p_fax>` and in the second entry of `clinic_delim_phone` gives four counts with those field names; a `phone_preference` row of `home` gives none |
| `shouldReportMissingColumn_asSkipped` (MariaDB) | with `site.fax` dropped the result lists it under `skipped` and still counts the rest |
| `shouldBeActive_onlyWithARunRecordAndNothingWaiting` (loader) | the three statuses, from a faked `PhoneStorageCheck` |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run.** Expected: PASS.
- [ ] **Step 5: Commit** `feat: add the stored phone number converter and the check at start`.

### Task B9: The entity mapping

**Files:**
- Modify: `…/commn/model/Demographic.java`, `Provider.java`, `ProviderData.java`,
  `…/model/security/SecProvider.java`, `Clinic.java`, `Site.java`, `Contact.java`,
  `ProfessionalSpecialist.java`, `PharmacyInfo.java`, `Billingreferral.java`,
  `…/billing/CA/ON/model/Billing3rdPartyAddress.java`, `Institution.java`, `Facility.java`,
  `…/PMmodule/model/Program.java`; `src/test/resources/policy/phone-mapping-pending.txt`
  (section `mapping`: only the key/value entities of Task B10 remain)
- Test: `…/phone/PhoneEntityMappingIntegrationTest.java`, `…/phone/PhoneEntityBeanShapeUnitTest.java`

> **Amended during execution (B8 review, 2026-12-10):** an extension column
> (`Contact.workPhoneExtension`, kind EXTENSION) takes `StoredPhoneExtensionConverter`
> (Task B8 fix round 1), never `StoredPhoneNumberConverter`, which would rewrite a valid
> extension such as `13101234` into `+13101234`. `PhoneMappingPolicyUnitTest` requires the
> converter by kind. The SQL shape check anchors at the absolute end (`\z`), and a skipped
> field keeps the converter passive.

**Interfaces:**
- Consumes: `PhoneColumn`, `StoredPhoneNumberConverter` (Task B8).
- Produces, for every contact column `x` of these classes, exactly the spec's shape under
  "Where stored becomes shown": the field annotated `@Access(AccessType.FIELD)`,
  `@Convert(converter = StoredPhoneNumberConverter.class)` and `@Column(name, length)`;
  `getX()` returning `PhoneColumn.shown(x)`; `setX(String typed)` doing
  `x = PhoneColumn.assign(x, typed, kind)`; and `public PhoneNumber xAsNumber()`.
  `Contact.workPhoneExtension` uses `assignExtension`, and `Contact.workPhoneAsNumber()`
  returns the number `withFieldExtension(workPhoneExtension)`. `Provider`, `SecProvider`
  and `Program` are mapped by getter today: their number columns move to field access and
  the getters are marked `@Transient`. Field initialisers do not change.
  `getX()` of a NULL column is `null`, so `setX(getX())` never turns NULL into `''`.
- `Demographic.validateFieldLengths` measures `phoneAsNumber().stored()` and
  `phone2AsNumber().stored()` against `PHONE_MAX_LENGTH`, not the typed text.

- [ ] **Step 1: Write the failing tests.** `PhoneEntityMappingIntegrationTest` extends
  `CarlosTestBase`, is parameterised over every (entity class, column) that
  `PhoneFields.contact()` lists with store `COLUMN`, builds a minimal valid row per class
  from a factory map in the test, and sets the state through `PhoneStorageStateTestSupport`:

| Test | Assertion |
|---|---|
| `shouldStoreTheStoredForm_whenATypedNumberIsSaved` | `setX("(604) 555-1234 x22")`, flush: a native `SELECT` gives `+16045551234;ext=22`; reloaded, `getX()` gives `604-555-1234 ext. 22` and `xAsNumber().stored()` the stored form |
| `shouldWriteNothing_whenLoadedAndCommitted` | Hibernate's entity update count stays 0 |
| `shouldWriteNothing_whenTheShownValueIsPostedBack` | `setX(getX())`, flush: update count 0 |
| `shouldKeepUnreadableText_whenRowIsSavedForAnotherReason` | native insert of `604-555-1234 (mom)`; change another field; the column is byte-identical |
| `shouldStoreNullAndEmpty_asTodaysSetterDoes` | over a column holding `NULL`: `setX(getX())` leaves `NULL` with no update; `setX("")` stores `''`, as on the untouched branch. Over `''`: `setX("")` writes nothing |
| `shouldInsertANewRow_whenAnEmptyNumberIsSetOnANotNullColumn` | a new `Billing3rdPartyAddress` with `setTelephone("")` and `setFax("")` is inserted and holds `''` in both |
| `shouldRewriteNothing_whenNoConversionIsOnRecord` | passive: every legacy style from the case file, inserted natively, survives load, an unrelated change and flush byte for byte |
| `shouldStoreReadableValueWrittenPastTheEntity_onTheNextSaveOfItsRow` | active: native `(604) 555-9999`; load and commit: no update; change another field: column is `+16045559999` |
| `shouldLeavePlaceholderAndBareLabel_writtenPastTheEntity` | active: native `n/a` and `604-555-1234 ext` survive an unrelated save unchanged |
| `shouldNormaliseEqualityParameters_andNotLikePatterns` | `x = :p` with `604 555 1234 ext 22` matches; `x like :p` with `%604-555%` does not, with `%604555%` does |
| `shouldCopyExactly_throughBeanUtils` | `BeanUtils.copyProperties` gives the target the same stored value for a number and for unreadable text |
| `shouldAcceptLongNumbers_inThePatientLengthCheck` | a home phone typed with a ten-digit extension, and `+44 20 7946 0958 ext. 22`, pass `validateFieldLengths` |

  `PhoneEntityBeanShapeUnitTest`: for every such class, `Introspector.getBeanInfo` and
  Jackson's serialisation of a filled instance list the same property names as a list
  written out in the test from the untouched branch (no `…AsNumber`); Jackson reading
  `{"phone":"(604) 555-1234"}` into the entity leaves the stored form in the field
  (`shouldKeepTheSameJsonFields_forEveryMappedEntity`,
  `shouldStoreTheStoredForm_whenJacksonReadsATypedNumber`).

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement** class by class; after each,
  remove its lines from the `mapping` section. **Step 4: Run** the two tests,
  `PhoneMappingPolicyUnitTest`, the classes' existing tests, and the `jspc` profile
  (Task B0 step 4). Expected: PASS; no JSP stops translating.
- [ ] **Step 5:** Re-record the crosswalk review for each pinned entity; add floors and
  bindings. **Commit** `feat: map every phone column through the stored-form converter`.

### Task B10: Key/value rows, the provider XML and the clinic lists

**Files:**
- Modify: `…/commn/model/DemographicExt.java`, `Property.java`, `UserProperty.java`,
  `Clinic.java`, `src/main/java/io/github/carlos_emr/SxmlMisc.java`;
  `phone-mapping-pending.txt` (section `mapping` emptied)
- Test: `…/commn/model/DemographicExtPhoneUnitTest.java`, `PropertyPhoneUnitTest.java`,
  `ClinicDelimitedPhoneUnitTest.java`, `…/SxmlMiscPhoneUnitTest.java`; more rows in
  `PhoneEntityMappingIntegrationTest`

**Interfaces:**
- Consumes: `PhoneColumn`, `PhoneFields.isContactKey` and `PhoneFields.find` (for the kind
  of a key).
- Produces:
  - `DemographicExt`, `Property`, `UserProperty`: `key` (or `name`) and `value` mapped by
    field, so loading never runs a setter. One private `assign(String key, String value)`
    used by every constructor, `setKey` and `setValue`: for a contact key it stores
    `PhoneColumn.assign` (a number key) or `assignExtension` (`hPhoneExt`, `wPhoneExt`),
    for any other key the value as given. `getValue()` returns `PhoneColumn.shown` for a
    number key and the value as stored otherwise. `public PhoneNumber valueAsNumber()`
    (empty for a key that is not a number key). `PhoneMappingPolicyUnitTest` checks these
    classes for this shape in place of `@Convert`.
  - `SxmlMisc.getXmlContent(str, tag)` returns the readable form for `xml_p_pager`,
    `xml_p_cell`, `xml_p_phone2` and `xml_p_fax`.
    `SxmlMisc.replaceXmlContent(String xml, String tag, String typed) -> String` replaces
    only the text between the first literal `<tag>` and `</tag>` with
    `PhoneColumn.assign(currentText, typed, kind)`, keeps the pair when the value is
    cleared, adds the pair at the end when it is absent and the value is not empty, and
    returns the same reference when nothing changes. `createXmlDataString` uses it for the
    four tags. The XML is never parsed and written again.
  - `Clinic.getClinicDelimPhone()` and `getClinicDelimFax()` show each `|`-separated entry
    in the readable form; the setters `assign` entry by entry against the entry at the
    same position, and keep the typed number of entries and separators.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldStoreStoredForm_forANumberKeyFromEveryConstructorAndSetter` | each of the five `DemographicExt` constructors, `setValue` after `setKey`, and `setKey` after `setValue`, with key `demo_cell` and `(604) 555-1234`: the field holds `+16045551234`, `getValue()` `604-555-1234` |
| `shouldLeaveOtherKeysAlone_whenTheirValueLooksLikeANumber` | key `phoneComment` and a clinic's own key with `(604) 555-1234`: stored and returned as given |
| `shouldStoreDigits_forAnExtensionKey` | `hPhoneExt` with `x22`: `22`; with `after 5pm`: as given |
| `shouldNotTreatThePreference_asANumber` | `phone_preference` with `home`: `home` |
| `shouldReadAndWriteNumberProperties_byName` (`Property`, `UserProperty`) | `rxPhone`, `faxnumber`, `appointmentCardPhone`, `appointmentCardFax`, `pref.fax`, `APPT_CARD_PHONE`, `APPT_CARD_FAX` behave as number keys; `invoice_payee_info` does not |
| `shouldReplaceOnlyTheTagsText_leavingEveryOtherByte` (`SxmlMisc`) | on XML holding the four tags, other tags, `&amp;` text and a line break: after replacing `xml_p_fax`, everything outside that tag's text is byte-identical |
| `shouldUseTheFirstPair_whenATagAppearsTwice` | only the first is read and replaced |
| `shouldKeepTheEmptyPair_whenAValueIsCleared` | `<xml_p_fax></xml_p_fax>` remains |
| `shouldReturnTheSameXml_whenTheShownValueIsPostedBack` | the same reference |
| `shouldKeepEntriesAndSeparators_inAClinicList` | `604-555-1234\|\|(604) 555-9999` typed as shown: the same stored text; a changed second entry changes only that entry |
| `shouldWriteNothing_whenAKeyValueRowIsLoadedAndCommitted` (integration) | legacy text under `demo_cell` and `rxPhone`: update count 0, with the state passive and active |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run** these tests,
  `PhoneMappingPolicyUnitTest` (both pending sections of mapping now empty), every existing
  test of the five classes, and `jspc`. Expected: PASS.
- [ ] **Step 5: Commit** `feat: read and write phone values in key/value rows, provider XML and clinic lists`.

### Task B11: The form check and the archive writer

**Files:**
- Create: `…/phone/PhoneFormValidator.java`, `PhoneFormValue.java`, `PhoneFormResult.java`,
  `…/phone/archive/PhoneOriginalRow.java`, `PhoneOriginalWriter.java`, `PhoneOriginalDao.java`,
  `…/phone/archive/package-info.java`
- Modify: `src/main/resources/oscarResources_en.properties` and the `fr`, `es`, `pl`,
  `pt_BR` bundles; `applicationContext.xml` (the DAO bean)
- Test: `…/phone/PhoneFormValidatorUnitTest.java`, `…/phone/archive/PhoneOriginalWriterIntegrationTest.java`

**Interfaces:**
- Consumes: `PhoneNumberParser`, `PhoneColumn.unchanged`, `PhoneField`.
- Produces:

```java
public record PhoneFormValue(PhoneField field, String inputName, boolean present, String shown, String posted,
                             String extensionInputName, String extensionShown, String extensionPosted,
                             String preferredName /* "home", "work", "cell" or null */, boolean preferredTicked) {}
public record PhoneFormResult(Map<String, String> toStore,          // input name -> value for the setter; changed inputs only
                              Map<String, String> errors,           // input name -> message key
                              Map<String, Object[]> errorArguments,
                              String preferred,                     // "home" | "work" | "cell" | "" (remove) | null (no change)
                              List<PhoneOriginalRow> serverFixes) { // kind typo-fixed, route form
    public boolean refused(); }
public final class PhoneFormValidator {
    public static PhoneFormResult check(List<PhoneFormValue> values, PhoneRoute route,
                                        String notesBoxLabel /* null when the record has none */);
}
public record PhoneOriginalRow(Long runId, String route, String kind, String table, String field, String rowKey,
                               String before, String after, String fix, String detailJson) {}
public final class PhoneOriginalWriter {              // plain JDBC; the conversion uses it too
    public static void insert(Connection connection, PhoneOriginalRow row) throws SQLException;
    public static long insertRun(Connection connection, String route) throws SQLException;        // returns the run's id
    public static void finishRun(Connection connection, long runId, String reportJson) throws SQLException; }
public class PhoneOriginalDao {                       // Spring; joins the caller's transaction
    public void save(List<PhoneOriginalRow> rows, String rowKey); }
```

- `check` applies "Saving" to every value before it returns: an input the request does not
  carry (`present` false), or one that is `unchanged`, is not in `toStore` and never an
  error. A changed value is read on `route` (`FORM`; the add-patient form too, whose
  home phone gives its prefill as `shown`): `NUMBER` is stored; `EMPTY` clears; an inline
  extension goes to the extension input when that is empty or holds the same digits and is
  `EXTENSION_CONFLICT` otherwise; one `*` sets `preferred` and wins over a tick elsewhere;
  two are `TWO_PREFERRED`; a ticked box whose number ends empty gives `preferred` `""`.
  A fix the server applied (the posted text was not already the readable form) adds a row
  to `serverFixes`; the caller saves them with `PhoneOriginalDao` in the transaction of
  its own save, and only when nothing was refused.
- **Messages** (English; the other four bundles carry translations of the same keys):

| Key | Text |
|---|---|
| `phone.error.areaCodeNeeded` | `The area code is needed.` |
| `phone.error.digitCount` | `A number here has ten digits. This one has {0}.` |
| `phone.error.noteBesideNumber` | `Only the number goes here. Put the rest in {0}.` |
| `phone.error.noteNoNotesBox` | `Only the number goes here.` |
| `phone.error.moreThanOneNumber` | `One number per box.` |
| `phone.error.notANumber` | `This is not a phone number.` |
| `phone.error.extensionNotDigits` | `An extension is digits only, up to ten.` |
| `phone.error.extensionConflict` | `This number has an extension and the Ext box holds a different one.` |
| `phone.error.twoPreferred` | `Mark one number as preferred, not two.` |
| `phone.changedFrom` | `Changed from {0}` |
| `phone.preferred` | `Preferred` |
| `phone.faxExtensionNotDialled` | `The fax goes to the number. The extension is not dialled.` |
| `phone.required.fax` | `A fax number is needed.` |

- [ ] **Step 1: Write the failing tests** in `PhoneFormValidatorUnitTest`:

| Test | Assertion |
|---|---|
| `shouldStoreNothing_whenNothingWasChanged` | every legacy style as `shown` and posted back: `toStore` empty, no error |
| `shouldSkipAnInput_theRequestDoesNotCarry` | `present` false with unreadable text stored: not in `toStore`, no error |
| `shouldClear_whenAFieldHoldingLegacyTextIsEmptied` | `toStore` holds `""` |
| `shouldCheckEveryValue_beforeAnyIsAccepted` | one good and one bad value: `refused()`, and the error names only the bad input |
| `shouldRefuseWithTheSpecsMessage_forEachFlaggedExample` | each row of the spec's second table under "Typing a number on a form" gives its key; with `notesBoxLabel` null, `noteNoNotesBox` |
| `shouldMoveAnInlineExtension_toAnEmptyOrAgreeingExtBox` | `604-555-1234 x22` with box `""` or `22`: number and `22`; with box `201`: `EXTENSION_CONFLICT` |
| `shouldSetThePreference_fromATypedStar` | one `*` with another box ticked: the starred one; two `*`: `TWO_PREFERRED` |
| `shouldRemoveThePreference_whenItsNumberIsEmptied` | `preferred` is `""` |
| `shouldRecordAServerFix_onlyWhenTheServerMadeIt` | posted `604=555-1234`: one row, kind `typo-fixed`, fix `A`, route `form`; posted `604-555-1234`: none |
| `shouldSaveThePrefillAsEmpty_onTheAddPatientForm` | the prefill `905-` and `604` as `shown`, posted unchanged: `""`; `905-416-555-1234` posted: refused with `DIGIT_COUNT` (13), nothing stored (no fix reads two area codes) |

  `PhoneOriginalWriterIntegrationTest` (H2, the table created from the contract's
  columns): a row written and read back holds every column; `insertRun` then `finishRun`
  leave one row of kind `run` with the report in `detail`
  (`shouldWriteOneRow_withEveryColumn`, `shouldRecordARun_withItsReport`).

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run.** Expected: PASS.
- [ ] **Step 5: Commit** `feat: check posted phone values before any is saved`.

### Task B12: The interactive writers

**Files:**
- Modify: every interactive writer in the table under "Saving" in the spec, with its
  result page or JSP: patient (`DemographicAddRecord2Action`, `DemographicUpdate2Action`);
  provider (`provideraddarecord.jsp`, `providerupdate.jsp`); provider properties
  (`providerupdatepreference.jsp` with `ProviderPropertyAction`, `ProviderProperty2Action`,
  `ProEditPhoneNum2Action`, `ProEditFaxNum2Action` with `ProviderFaxUpdater`,
  `UserPreference2Action`); contacts and specialists (`Contact2Action`,
  `SpecialistContactEditPersister`, `DemographicContactCreator`,
  `EctConAddSpecialist2Action`); pharmacy (`RxManagePharmacy2Action`); clinic, site,
  facility, program, institution (`ClinicManage2Action`, `SitesManage2Action`,
  `ProgramManager2Action`, both `FacilityManager2Action` classes,
  `EctConAddInstitution2Action`); referral doctor and third-party address
  (`AddReferralDoc2Action`, `OnThirdPartyAddressEdit2Action`, BC `onAddEdit3rdAddr.jsp`)
- Test: one `…2ActionTest` (or the existing one) per writer;
  `…/phone/PhoneWriterInventoryUnitTest.java`

**Interfaces:**
- Consumes: `PhoneFormValidator.check`, `PhoneFormResult`, `PhoneOriginalDao` (Task B11);
  the entity setters (Tasks B9, B10).
- Produces: nothing new. Each writer builds its `PhoneFormValue` list from the stored row
  ("what was shown", as the spec defines it for the older `APPT_CARD_*` key, the
  lowest-numbered `property` row, a joined number and extension, an XML tag and a list
  entry), calls `check` before its first write, and on a refusal follows the one rule:
  **a refusal never shows the form filled from the stored row.** The paths behind these
  writers that no person types into (`ProfessionalSpecialist.applyProfessionalContact`,
  `ProfessionalSpecialistsManager`, a consultation request merging its specialist,
  `RxPharmacyData` with `PharmacyInfoDaoImpl`, `BillingThirdPartyService`, and the
  whole-record re-saves the spec lists) need no code: the entity setters of Tasks B9 and
  B10 cover them, and this task adds one test for each that an untouched number is not
  rewritten.

- [ ] **Step 1: Write the failing tests.** For each writer, three tests in its own test
  class, with `verifyNoInteractions` on the persistence dependency where a refusal is
  asserted:

| Test | Assertion |
|---|---|
| `shouldSaveTheStoredForm_forEachUsualStyle` | `6045551234`, `(604) 555-1234`, `1-604-555-1234 x22`: the entity receives the stored form |
| `shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber` | `604-555-1234 (mom)`: nothing saved; the answer carries the message key and the posted values |
| `shouldWriteNoContactField_whenNoneWasChanged` | legacy text in every contact field, and one field holding `NULL` behind an empty box, posted back as shown: no setter is called for them, a `NULL` column is still `NULL`, and no row is written for them |

  Plus the cases the spec names, each as its own test in the writer it belongs to: a
  Master Record save with the cell number and both extensions empty creates no
  `demographicExt` row and a history popup shows no change; a disabled phone box the
  request omits keeps its stored value; the appointment-card page does not save the older
  key's value under the newer key; a provider with duplicate `property` rows shows and
  compares the lowest-numbered row; the health-care-team specialist editor posts back the
  specialist's own private and cell numbers; `ProEditFaxNum2Action` accepts an empty fax
  (#7148) and `ext. 22`; the history rows of a patient and a provider save record every
  contact field, written or not, with its stored value, and hold the whole readable form
  of a number with a ten-digit extension and of one from another country; `UserPreference2Action`,
  `providerupdatepreference.jsp`, `providerupdate.jsp` and the add-patient action write
  nothing when any value is refused; the clinic page has an error path.
  `PhoneWriterInventoryUnitTest`: a list of the writers above, written out in the test,
  and for each the name of its test class; it fails when a listed class no longer calls
  `PhoneFormValidator.check` (`shouldCheckPhoneValues_inEveryListedWriter`).

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement,** one area at a time in the
  order above; the BC third-party address page is the model for drawing a form again
  with the posted values. `Contact2Action`, `SitesManage2Action` and
  `ProgramManager2Action` bind request parameters onto the entity: check first, bind,
  then put the stored value back into every phone field that is not in `toStore`, so an
  untouched box writes nothing (an empty one over NULL included). **Step 4: Run** each area's tests, `MutatorActionGetRejectionContractUnitTest`,
  and `jspc`. Expected: PASS.
- [ ] **Step 5: Commit** per area: `fix: check phone and fax values on the <area> forms`.

### Task B13: The shared browser script, its fragment and the marker on every box

**Files:**
- Create: `src/main/webapp/share/javascript/carlosPhoneInput.js`,
  `src/main/webapp/WEB-INF/jspf/carlos-phone-input.jspf`, `scripts/carlos-phone-input.test.js`,
  `scripts/generate-phone-entries.js`, `scripts/fixtures/phone/phone-entry-generated.json`,
  `scripts/fixtures/phone/phone-input-fixture.html` with its browser fixture test
  (registered as Task B0 step 10 records)
- Modify: every page in the table "Every box that takes a number" (the JSPs listed in this
  plan's file structure and the spec); `WEB-INF/jsp/administration` shell (the fragment,
  for the BC referral doctor page); `efmshowform_data.jsp`, `efmformadd_data.jsp`
  (`EForm.addHeadJavascript`) and the toolbar's fragment (the messages);
  `demographic-field-length-limits.jspf`; `PhoneFields` (`formControls`);
  `docs/testing/release-2026.08-node-cases.json`
- Test: `…/phone/PhoneEntryGeneratedUnitTest.java`, `…/phone/PhoneFormControlsPolicyUnitTest.java`

**Interfaces:**
- Consumes: the case file (Task B2), the message keys (Task B11).
- Produces, on `window.carlosPhoneInput` (and as `module.exports` under Node):

```js
read(value, kind, options)   // kind: "phone" | "fax" | "patient" | "ext"; options: {extValue}
  // -> {outcome: "number" | "empty" | "asTyped" | "flagged", shown, ext, preferred, fix, messageKey, messageArgs}
tidy(input)                  // what leaving a changed field does; returns the same object
setValue(input, value)       // for code that writes a number into a marked box; never flags
check(root)                  // root: a form, an element or the document; true when nothing under it is flagged
```

  Attributes: `data-carlos-phone` (`phone`, `fax`, `patient`, `ext`, `phone-list`,
  `fax-list`), `data-carlos-phone-ext` and `data-carlos-phone-preferred` (the `name` of the
  companion in the same form), `data-carlos-phone-skip` on a submit control that is not a
  save. There is no prefill attribute: the add-patient prefill is the box's own value, and
  a value the user did not change is never rewritten or flagged. `asTyped` is a number
  from another country left for the server. The fragment writes one
  `<script src>` tag and one hidden element `id="carlosPhoneMessages"` whose `data-`
  attributes carry the messages, encoded with `<carlos:encode context="htmlAttribute">`.
- **The generated entries.** `scripts/generate-phone-entries.js` writes 5,000 typed values
  from a fixed seed (20261210): digits in each usual style, extensions in each spelling,
  each slip a form may fix, each flagged shape, the prefill cases. The answers in the
  checked-in file are the Java reader's: `PhoneEntryGeneratedUnitTest` asserts them, and
  writes them with `-Dcarlos.phoneEntries.write=true`.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `scripts/carlos-phone-input.test.js`: every case with `"browser": true` | `read` gives the case's outcome, `shown`, extension, preference, fix and message key |
| the same file: `generated entries equal the tool's output` | running the generator gives the checked-in values |
| the same file: `never shows a number the server reads differently` | for each generated entry the script answers `number`: the Java answer for what the script shows is the same stored value the Java answer for what was typed gives |
| the same file: `never flags what the server accepts on a form` | no entry is `flagged` by the script and `number` or `empty` in the file |
| `shouldAgreeWithTheCheckedInAnswers_forEveryGeneratedEntry` (Java) | the file's answers equal `PhoneNumberParser.read` on route `FORM` |
| `shouldMarkEveryFormControl_boundToAContactField` (`PhoneFormControlsPolicyUnitTest`) | each `formControls` entry exists in its JSP and carries `data-carlos-phone`; has no `pattern`; `type` is `text` or `tel`; `maxlength` is absent or at least 40 (10 for `ext`); a `readonly` box is exempt; each page includes the fragment or is covered by the shell |
| the browser fixture test | on a static page: leaving a changed field shows the readable form; an unchanged field holding legacy text is never rewritten or flagged; a `change` made by script is ignored; `setValue` shows the readable form; a flagged field stops a submit button, a `form.submit()` from script and `check()` before an AJAX save, gets `aria-invalid` and `aria-describedby`, takes the focus, and its message goes when it is edited; a control with `formnovalidate` or the skip attribute submits; a form with controls named `method`, `action` and `submit` still works; a box added after load is covered; including the script twice installs it once; a `*` ticks "Preferred" and clears the other two |

- [ ] **Step 2: Run** `node --test scripts/carlos-phone-input.test.js` and the two Java tests.
  Expected: FAIL.
- [ ] **Step 3: Implement the script.** No library, no inline code. It listens on the
  document (`change` and `focusout` for trusted events only; `submit` in the capture
  phase) and wraps `HTMLFormElement.prototype.submit` once per window, calling the function
  it found. It reads a form's attributes with `getAttribute` and calls its methods through
  the prototype. It only ever writes the readable form of a number it has read.
- [ ] **Step 4: Mark the boxes,** page by page, and fill `formControls`. The patient's home
  and work boxes take their limit from `demographic-field-length-limits.jspf`, which gives
  40 for the two phone boxes whatever `PHONE_MAX_LENGTH` is. The add-patient form opened
  with a phone in the request passes it through `PhoneNumberParser` on the server.
- [ ] **Step 5: Run** the node tests through `node scripts/run-node-release-tests.js`,
  regenerate the node case inventory, run the Java tests, the fixture test and `jspc`.
  Expected: PASS.
- [ ] **Step 6: Commit** `feat: tidy typed phone numbers in the browser with one shared script`.

### Task B14: The pages' own formatters, validators and limits are removed

**Files:**
- Modify: `providerPhone.jsp`, `providerFax.jsp` (`validate()`); `ManagePharmacy2.jsp`
  (`isFaxNumberCorrect`); the two copies of `formatPhoneNum` and every call of them
  (the patient edit page's `onLoad` among them); `addappointment.jsp`,
  `editappointment.jsp` (`rePhone`); `provideraddarecordhtm.jsp` and the program page
  (`maxlength`); the four clinical forms of Task B0 step 5 (box limits); every hint that
  states a required format; `ProEditPhoneNum2Action`, `ProEditFaxNum2Action` (their
  patterns)
- Test: `PhoneFormControlsPolicyUnitTest` (more assertions)

**Interfaces:**
- Consumes: the script and markers (Task B13); the server check (Tasks B11, B12).
- Produces: no page-level phone rule remains except the two the owner kept: the pharmacy
  page stops an empty fax on add and on edit with `phone.required.fax`, and the
  professional contact page still asks for a work phone. Both stay in the pages' scripts;
  neither is added to the server.

- [ ] **Step 1: Write the failing test** `shouldDefineNoPhoneFormatterOrValidator_onAnyPage`:
  no file under `src/main/webapp` defines or calls `formatPhoneNum`, `checkPhone`,
  `isFaxNumberCorrect` or `rePhone`, and none holds the `###-###-####` pattern of the two
  `validate()` copies; `ProEditPhoneNum2Action` and `ProEditFaxNum2Action` hold no
  phone pattern. (`checkPhone`, the resend prompt's pattern, the cover page's length
  rule and `FaxManagerImpl.validateFaxNumber` are added to this test by Task B15.)
- [ ] **Step 2: Run.** Expected: FAIL, naming each file. **Step 3: Remove them.** The
  appointment screens ask `carlosPhoneInput.read(term, "phone").outcome === "number"`
  where `rePhone` was used. The pharmacy page's save handler calls
  `carlosPhoneInput.check` before its `$.post` and shows the server's message when the
  server refuses. **Step 4: Run** the test and `jspc`. Expected: PASS.
- [ ] **Step 5: Commit** `fix: remove each page's own phone formatter, validator and limit`.

### Task B15: One rule for a fax number typed when sending

**Files:**
- Modify: `…/fax/action/Fax2Action.java` (`validateFaxInputs`),
  `…/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormFax2Action.java`,
  `…/managers/FaxManagerImpl.java` (`resendFax`; `validateFaxNumber` removed),
  `WEB-INF/jsp/fax/CoverPage.jsp`, `ConsultationFormRequest.jsp` (`checkPhone` removed,
  `AddOtherFaxProvider`, its autocomplete), `admin/manageFaxes.jsp` (the resend prompt),
  `eform/eformFloatingToolbar/eform_floating_toolbar.js` (`remoteSave`, `remoteFax`),
  `library/eforms/faxControl.js` (`AddOtherFax`, `AddOtherFaxProvider`), the shared fax
  recipient autocomplete, the CPSO search on the specialist page
- Test: `…/fax/action/Fax2ActionTest.java`, `EctConsultationFormFax2ActionTest.java`,
  `FaxManagerImplResendUnitTest.java`, `scripts/fax-control-phone.test.js`,
  `scripts/eform-toolbar-phone.test.js`

**Interfaces:**
- Consumes: `PhoneNumberParser.read(typed, PhoneReadContext.of(FAX, FORM))`;
  `carlosPhoneInput.check`, `read` and `setValue`.
- Produces: `PhoneNumber` handed on from the three server paths (Task B16 hands it to the
  provider). A value that does not read as one whole number is refused with the reader's
  message key on every path. No archive row is written for a fix made here.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldAcceptEachUsualStyle_onEveryServerPath` | `6045551234`, `(604) 555-1234`, `604.555.1234`, `1-604-555-1234`, `+1 604 555 1234`, `604-555-1234 x22` are accepted by `Fax2Action`, `EctConsultationFormFax2Action` and `resendFax` |
| `shouldRefuseWithTheReason_onEveryServerPath` | `555-1234`, `604-555-123`, `604-555-1234 or 778-555-0000`, any seven characters: refused, nothing queued |
| `shouldWriteNoArchiveRow_forAFixToATypedFaxNumber` | `604=555-1234` is sent to `+16045551234` and `PhoneOriginalDao` is not called |
| `scripts/fax-control-phone.test.js` | `AddOtherFax` and `AddOtherFaxProvider` pass the value they read through `carlosPhoneInput.read`, and stop on `flagged` |
| `scripts/eform-toolbar-phone.test.js` | `remoteSave` and `remoteFax` call `carlosPhoneInput.check` before anything marks the eForm as submitting; after a flagged value is corrected, Save runs without a reload |

  Add to `shouldDefineNoPhoneFormatterOrValidator_onAnyPage`: `checkPhone`, the resend
  prompt's pattern, the cover page's jQuery Validate length rules on its fax boxes, and
  `FaxManagerImpl.validateFaxNumber`.

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** The three boxes
  (`recipientFaxNumber`, `additionalRecipient_fax`, `copytoSpecialistFax`,
  `remoteFaxNumber`) carry the marker; each handler that reads a box without submitting it
  calls `check` first; each piece of code that writes a number into a marked box calls
  `setValue`; where the number has an extension the page shows
  `phone.faxExtensionNotDialled`. **Step 4: Run,** with the existing fax tests. Expected: PASS.
- [ ] **Step 5: Commit** `fix: check a fax number typed at send time by one rule on every path`.

## Commit 5: using a number

### Task B16: Fax: what is dialled, and how fax numbers are compared

**Files:**
- Modify: `…/fax/provider/FaxDestination.java` (`forQueue`, `selectSenderNumber`),
  `FaxProviderClient.java`, `SRFaxProviderClient.java` (`toCallerId10`,
  `normalizeDestinationNumber`), `FaxRecipient` (`setFax`), `FaxImporter` (`sameFaxLine`),
  `EctConsultationFaxForm`, `EctConsultationFormRequestUtil`, `FrmCustomedPDFServlet`,
  `WEB-INF/jsp/rx/ViewScript2.jsp`, `WEB-INF/jsp/fax/CoverPage.jsp`,
  `ConsultationFormRequest.jsp` (three sender selections, two of them in JavaScript),
  `FaxManagerImpl` with `FaxConfigDaoImpl`, `EctConsultationFormFax2Action`,
  `…/dao/ProviderDaoImpl.java` (the `MAX(TRIM(value))` fax query)
- Test: `…/fax/provider/FaxDestinationUnitTest.java` and the existing fax tests (unchanged);
  `…/fax/provider/FaxDialDigitsDirectoryUnitTest.java`; `…/fax/FaxSenderAccountUnitTest.java`

**Interfaces:**
- Consumes: `PhoneNumber.dialDigits()`, `sameNumberAs`, `digits()`, `extension()`.
- Produces: `FaxProviderClient` send methods take the destination as a `PhoneNumber`.
  One helper, `FaxDestination.dialDigits(PhoneNumber number) -> String`: `dialDigits()`
  for a number; for unreadable text, today's strip to digits (the one hand-written rule
  that stays). `FaxDestination.selectSenderNumber` and the other seven sender-account
  sites compare with `sameNumberAs`; the two JavaScript comparisons are replaced by a
  selection computed on the server and written into the page.
  `ConfigureFax2Action.normalizeFaxNumber` (the protocol value `fax_config.faxNumber`)
  reads the typed value with the reader and stores `dialDigits()`: ten digits, as SRFax
  and the inbound match require. A number outside North America or with an extension is
  refused there with the reason.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldStoreTenDigits_forTheFaxAccountsOwnNumber` | `(604) 555-1234` and `1-604-555-1234` are stored as `6045551234`; `+44 20 7946 0958` and `604-555-1234 x22` are refused |
| `shouldDialTodaysDigits_forEveryDirectoryFaxValue` | over every fax value of the BC directory seed (`V1.0.6` data) and the preset numbers recorded in Task B0 step 8: where today's code gives dial digits, `dialDigits` of the converted value gives the same, except a value with an extension, which gives the number alone |
| `shouldSendElevenDigitsToSrfax_forANumberWithAnExtension` | stored `+16045551234;ext=22`: the SRFax destination is `16045551234` |
| `shouldSendCountryNumbersAs011_asToday` | `+442079460958` is dialled `011442079460958` |
| `shouldStripToDigits_forUnreadableText` | `604-555-1234 (mom)` gives `6045551234`, as today |
| `shouldSelectTheSameSenderAccount_forEachLegacyStyle` | `fax_config.faxNumber` `6045551234` is selected for a sender stored as `604-555-1234`, `(604) 555-1234`, `1-604-555-1234`, `604.555.1234`, `+16045551234` and `+16045551234;ext=22`, at each of the eight sites |
| `shouldMatchTheFaxLog_forANumberStoredWithoutALeadingOne` | the specialist fax match finds an eleven-digit log entry |
| `shouldOfferAProvider_whoseFaxRowsHoldOneNumber` | `ProviderDaoImpl`: rows `604-555-1234` and `(604) 555-1234`, converted, are identical and the provider is offered |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run** with every
  existing fax test. Expected: PASS with no existing expectation changed; a changed one is
  listed in the PR with its reason.
- [ ] **Step 5:** Set these files' lines in `phone-raw-readers.txt` to their handling.
  **Commit** `fix: dial and compare fax numbers through the phone object`.

### Task B17: BC billing parts, joining an extension, the history popup

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/Misc.java` (`areaCode`, `phoneNumber`; the
  phone callers of `cleanNumber`), the WCB and Teleplan callers;
  `DemographicContactCreator`, `ProfessionalSpecialist` (`workPhone`,
  `healthCareTeamConsultant`), `DemographicManagerImpl`, `Demographic2Action`,
  `OscarChartPrinter`, `PreventionReporting.jsp`, `edit-view.jsp` (the five joins); the
  Master Record's address and phone history popup; `EctDisplayContacts2Action`;
  `AppointmentMailer`; `demographicsearchresults.jsp:496`
- Test: `…/MiscPhonePartsUnitTest.java` and the existing WCB and Teleplan tests (unchanged);
  `…/phone/PhoneExtensionJoinUnitTest.java`; the popup's existing test class

**Interfaces:**
- Consumes: `PhoneNumber.areaCode()`, `localNumber()`, `withFieldExtension`,
  `sameNumberAndExtensionAs`, `toString()`.
- Produces: `Misc.areaCode(String)` and `Misc.phoneNumber(String)` keep their signatures
  and answer from `PhoneNumber.fromStored`-or-typed parts: for a number, `areaCode()` and
  `localNumber()`; for a number outside North America both are empty (Task B0 step 7);
  for unreadable text, today's rule. A patient's joined number is
  `demographic.phoneAsNumber().withFieldExtension(<hPhoneExt>)` everywhere.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldGiveTodaysParts_forANorthAmericanNumberWithoutExtension` | for each legacy style of `604-555-1234`, converted: `604` and `5551234`, byte-identical WCB and Teleplan output |
| `shouldGiveTheLocalNumber_whenTheNumberHasAnExtension` | `+16045551234;ext=22`: `604`, `5551234` in both WCB forms |
| `shouldSendNoParts_forANumberOutsideNorthAmerica` | `+442079460958`: area code and number are both empty in the WCB and Teleplan output |
| `shouldUseTodaysRule_forUnreadableText` | `604-555-1234 (mom)`: the first three digits, as today |
| `shouldJoinAsExtDot_atEachOfTheFiveSites` | number `+16045551234` with field `22` reads `604-555-1234 ext. 22` at every site |
| `shouldKeepTheNumbersOwnExtension_whenTheFieldDiffers` | `+16045551234;ext=22` with field `201` reads `604-555-1234 ext. 22`, and the Ext box still shows `201` |
| `shouldShowNoChange_forTheSameNumberInAnotherStyle` (popup) | a history row `604-555-1234` against `+16045551234`, and a row `604-555-1234 x22` against the readable form with `ext. 22`: not a change; text that is not a number is compared as text |
| `shouldShowTheWholeNumber_inTheContactsPanel` | `EctDisplayContacts2Action` no longer cuts at 15 |
| `shouldNotFail_whenTheClinicPhoneIsNull` | `AppointmentMailer` |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run** with the
  existing WCB and Teleplan tests and `jspc`. Expected: PASS.
- [ ] **Step 5: Commit** `fix: take billing parts and joined extensions from the phone object`.

### Task B18: Finding a record by number

**Files:**
- Create: `…/phone/PhoneSearch.java`
- Modify: `DemographicDaoImpl` (seven search queries and `getDemographicByNamePhoneEmail`),
  `SearchDemographicAutoComplete2Action`, `ProfessionalSpecialistDaoImpl`,
  `ContactDaoImpl`, `ProfessionalContactDaoImpl`, `Billing3rdPartyAddressDaoImpl`,
  `SelectPharmacy2.jsp`, `ConsultationFormRequest.jsp` (the in-page filters)
- Test: `…/phone/PhoneSearchUnitTest.java`, `…/commn/dao/PhoneSearchIntegrationTest.java`

**Interfaces:**
- Produces:

```java
public final class PhoneSearch {
    public static String digitsOf(String term);                         // ASCII digits only
    public static List<String> containsPatterns(String term);           // [] when the term has no digit
    public static List<String> prefixPatterns(String term);
    public static List<String> equalDigits(String term);
    public static String digitsExpression(String columnExpression);     // "function('REGEXP_REPLACE', <col>, '[^0-9]', '')" for JPQL
    public static String digitsSql(String columnExpression);            // the same for native SQL
}
```

  `containsPatterns("604-555-1234")` is `["%6045551234%"]`; for eleven digits starting
  with `1` it also holds the pattern without the `1`. `prefixPatterns("604")` is
  `["604%", "1604%"]`. `equalDigits("604-555-1234")` is `["6045551234", "16045551234"]`.
  Each DAO compares `digitsExpression(column)` with each pattern, joined by `or`, as bound
  parameters. A term with no digit adds no phone condition that can match.

- [ ] **Step 1: Write the failing tests.** `PhoneSearchIntegrationTest` (H2, `CarlosTestBase`),
  for each listed entry point, with one row stored `+16045551234;ext=22`, one holding the
  unreadable text `604-555-1234 (mom)`, and one holding `+17785550000`:

| Test | Assertion |
|---|---|
| `shouldFindTheRecord_forEachTypedStyle` | `6045551234`, `604-555-1234`, `(604) 555-1234`, `1-604-555-1234` find the first two rows and not the third |
| `shouldFindUnreadableText_byItsDigits` | `555-1234` finds both |
| `shouldMatchNothingByNumber_whenTheTermHasNoDigit` | `abc`, `%`, `-` return no row by number |
| `shouldFindByNumber_whateverTheMappingsState` | the same results with the state passive and active |
| `shouldCompareDigits_inTheEqualityLookup` | `getDemographicByNamePhoneEmail` with `(604) 555-1234` finds the stored row |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** The two in-page filters
  compare `digitsOf` on both sides. **Step 4: Run** with the DAOs' existing tests. Expected: PASS.
- [ ] **Step 5:** Set the DAOs' lines in `phone-raw-readers.txt` to `digits`.
  **Commit** `fix: search phone numbers by their digits`.

### Task B19: Readers past the entity: projections, eForm variables, labels, dashboards

**Files:**
- Modify: `BillingmasterDAO`, `OscarAppointmentDaoImpl` with `ScheduleService`,
  `CdsExportPrintedFormReadDao`, `DemographicReportColumns`, the sixteen `Frm*Record`
  classes of Task B0 step 5, `RxProviderData`; `…/eform/EFormUtil.java` (`readApValues`,
  `readApJson`), `src/main/resources/oscar/eform/apconfig.xml`; the six label templates
  (`label.xml`, `label-appt.xml`, `oscar/oscarDemographic/label.xml`,
  `AppointmentReceipt.xml`, `Chartlabel.xml`, `SexualHealthClinicLabel.xml`; `reflabel.xml`
  if it selects a number); the dashboards under `release/*.sql`;
  `src/test/resources/policy/phone-raw-readers.txt`
- Remove: every hand-written phone helper the earlier tasks left without a caller
- Test: `…/eform/EFormPhoneVariableIntegrationTest.java`, `…/phone/PhoneProjectionReadersUnitTest.java`,
  `…/phone/PhoneLabelTemplateUnitTest.java`; `PhoneRawReaderPolicyUnitTest` (one more test);
  `PhoneLibraryBoundaryUnitTest` (one more test)

**Interfaces:**
- Consumes: `PhoneColumn.shown`, `PhoneNumber`.
- Produces: in `apconfig.xml`, one new optional child of a `<databaseap>`:
  `<ap-phone>value</ap-phone>` (every selected value is one number),
  `<ap-phone>columns:phone,phone2</ap-phone>` (only those columns; used by `label`), or
  `<ap-phone>list:;</ap-phone>` (the SQL returns one number per row and the code joins
  the readable forms with the separator; used by `multisite_phone_list` and
  `multisite_fax_list`, whose SQL drops its `GROUP_CONCAT` and `REPLACE`). `EFormUtil`
  applies `PhoneColumn.shown` to a marked value in `readApValues` and `readApJson`. A
  clinic's own `apconfig.xml` without the element behaves as before. Each label template
  gets its numbers as report parameters holding the readable form.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldPrintTheReadableForm_forEveryMarkedVariable` | for each of the 29 definitions (names written out in the test): with the number stored as `+16045551234`, the variable gives `604-555-1234` |
| `shouldPrintBothNumbers_inTheLabelVariable` | `label` shows `phone` and `phone2` readable inside its text |
| `shouldJoinEachSitesReadableNumber_inTheMultiSiteLists` | two sites, one `+16045551234;ext=22`: `604-555-1234 ext. 22;778-555-0000` |
| `shouldStillFindTheProviderFax_cutFromTheXml` | the `<xml_p_fax>` lookup returns the readable number |
| `shouldLeaveAnUnmarkedDefinitionAlone_forAClinicsOwnFile` | a definition with no `<ap-phone>` returns the column as stored |
| `shouldShowTheReadableForm_inEachProjectionReader` | each class listed above, given a row holding the stored form, shows `604-555-1234 ext. 22` |
| `shouldPrintTheReadableForm_onEachLabelTemplate` | each template filled with a stored number prints the readable form |
| `shouldUseTheFallbackNumber_whenTheOnlyNumberWasAPlaceholder` | a provider whose Rx phone was `N/A`, converted to empty: the Rx header shows the clinic's number as it does today for a blank one; a contact whose fax was a placeholder is not offered in a fax pick-list |
| `shouldReturnTheStoredForm_toQueryByExample` | a query selecting `demographic.phone` returns `+16045551234;ext=22`; a list sorted by phone is in stored-form order |
| `shouldLeaveNoReader_pending` (`PhoneRawReaderPolicyUnitTest`) | no line of `phone-raw-readers.txt` has handling `pending` |
| `shouldNotBringBackARemovedHelper_forTypeContract` (`PhoneLibraryBoundaryUnitTest`) | none of the removed helper names (written out in the test as each is removed) is defined under `src/main/java` |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** The dashboards' "shorter than
  `###-###-####`" test becomes "not empty and not of the stored shape". Query by Example
  and Report by Template are not changed: their lines say `stored`.
  **Step 4: Run** with `jspc` and `bash scripts/check-report-fonts.sh` (the label
  templates are Jasper). Expected: PASS.
- [ ] **Step 5: Commit** `fix: show the readable form wherever a number is read past the entity`.

## Commit 6: the preferred number, and whatever is not the number

### Task B20: The stored preference

**Files:**
- Create: `…/phone/PhonePreferenceService.java`, `…/phone/PreferredPhone.java`
- Modify: `WEB-INF/jsp/demographic/add-form-personal.jsp`, `edit-form-personal.jsp`,
  `edit-view.jsp`, `demographiceditdemographic.jsp` (the check boxes and the word
  "preferred"); `DemographicAddRecord2Action`, `DemographicUpdate2Action`;
  `DemographicEditVersion` (the boxes are part of the stale-edit check); `apconfig.xml`
  (`preferredPhone`) with `EFormUtil`; `…/webserv/rest/conversion/DemographicContactFewConverter.java`;
  `applicationContext.xml`
- Test: `…/phone/PhonePreferenceServiceIntegrationTest.java`,
  `DemographicContactFewConverterUnitTest`, `EFormPhoneVariableIntegrationTest` (more rows),
  the two patient writers' tests

**Interfaces:**
- Consumes: `PhoneFormResult.preferred` (Task B11); `DemographicExtDao.getLatestDemographicExt`.
- Produces:

```java
public enum PreferredPhone { HOME, WORK, CELL;
    public String value();                                   // "home", "work", "cell"
    public static Optional<PreferredPhone> of(String value); }
public class PhonePreferenceService {
    public Optional<PreferredPhone> find(int demographicNo);                 // the latest phone_preference row
    public void set(int demographicNo, PreferredPhone preferred, String providerNo);
    public void remove(int demographicNo, String providerNo);
    public Optional<PreferredPhone> effective(int demographicNo, String home, String work, String cell);
    public PhoneNumber preferredNumber(int demographicNo, PhoneNumber home, PhoneNumber work, PhoneNumber cell,
                                       List<PreferredPhone> fallbackOrder); }
```

  `effective` is `find`, or, with no row, the one number whose stored text starts or ends
  with `*` (today's rule, for a database never converted). The check boxes are named
  `homePreferred`, `workPreferred` and `cellPreferred`. `preferredPhone` falls back home,
  cell, work; the REST converter falls back home, work.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldSaveAndShowThePreference_forEachOfTheThreeNumbers` | ticking each box writes `home`, `work` or `cell`; the form shows it ticked and the view page says "preferred" beside that number |
| `shouldKeepAtMostOne_whenAnotherBoxIsTicked` | the row holds the newly ticked one |
| `shouldRemoveThePreference_whenItsBoxIsCleared` and `…_whenItsNumberIsEmptied` | no effective preference afterwards |
| `shouldReturnThePreferredNumber_forHomeWorkAndCell` (variable and converter) | each returns that number; with no preference, each falls back in its own order |
| `shouldReturnTheStarredNumber_onADatabaseNeverConverted` | no row; work phone `604-555-9999*`: both readers return the work number, without the `*` |
| `shouldRefuseAStaleForm_whenOnlyThePreferenceChangedMeanwhile` | the Master Record's version check covers the boxes |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run** with `jspc`. Expected: PASS.
- [ ] **Step 5: Commit** `feat: keep a patient's preferred number as a setting with a check box`.

### Task B21: Machine interfaces take out what is not the number

**Files:**
- Create: `…/phone/PhoneIntakeService.java`, `PhoneIntakeValue.java`, `PhoneIntakeResult.java`,
  `PhoneNoteComposer.java`
- Modify: REST `DemographicService` with `DemographicConverter` and `DemographicManagerImpl`;
  `…/integration/hl7/handlers/PhsStarHandler.java` (ADT create and update; MFN^M02 staff);
  `DemographicExtService2Action`; `ClientManagerImpl`, `DemographicExtDaoImpl` (the generic
  ext writers); REST `PharmacyService`; REST `ProviderService.saveProviderSettings` with
  `ProviderManager2.updateProviderSettings`; REST `PersonaService.updatePreference`;
  `applicationContext.xml`
- Test: `…/phone/PhoneIntakeServiceUnitTest.java`, `PhoneNoteComposerUnitTest.java`,
  one integration test per interface (`…RestPhoneIntakeIntegrationTest`,
  `PhsStarHandlerPhoneIntakeIntegrationTest`, `DemographicExtServicePhoneIntakeIntegrationTest`)

**Interfaces:**
- Consumes: `PhoneNumberParser.takeOut`, `readExtension`; `PhoneOriginalDao`;
  `PhonePreferenceService`.
- Produces:

```java
public record PhoneIntakeValue(PhoneField field, String current, String sent) {}
public record PhoneIntakeResult(Map<PhoneField, String> toStore,     // changed values only, as each is to be stored
                                String notes,                        // the notes field's new text, or null for no change
                                Optional<PreferredPhone> preferred,  // set only when exactly one number carried a *
                                boolean worthALook,
                                List<PhoneOriginalRow> rows,
                                List<String> notices) {}             // "typo fixed, K", "text moved", "field emptied"; never a value
public class PhoneIntakeService {
    public PhoneIntakeResult read(String table, List<PhoneIntakeValue> values, String currentNotes,
                                  String notesSetByRequest, PhoneRoute route, String archiveRoute,
                                  String recordRegion, boolean asReceivedLines);
    public void record(PhoneIntakeResult result, String rowKey);       // archive rows, in the caller's transaction
}
public final class PhoneNoteComposer {
    public static String moved(String label, String text);              // "Home phone: mom"
    public static String asReceived(String label, String original);     // "Home phone as received: 604=875-8223"
    public static String append(String notes, List<String> lines);      // each on its own line at the end; a line already there word for word is not added
}
```

  `route` is `MACHINE` or `CDS_IMPORT`; `archiveRoute` is `rest`, `hl7`, `eform-endpoint`
  or `cds-import`. `read` never refuses. A value that equals what is stored (by
  `PhoneColumn.unchanged`) is left out of `toStore`, so its setter is never called and a
  NULL column stays NULL, and it gets no row. A missing, null or empty
  value clears, as today. An extension inside a patient's number stays with the number.
  Moved text goes after `notesSetByRequest` when the request sets the notes; on a record
  with no notes field the row's kind is `text-not-kept`. One row per changed column value
  and one `note-added` row per notes field per request. The log line is the table, the
  field and the kind.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldStoreTheStoredForm_andWriteNoRow_forAFormattingDifference` | `(604) 555-1234`: stored `+16045551234`, no archive row |
| `shouldFixATypoAndArchiveIt_forRestAndHl7` | `604=875-8223`: `+16048758223`, one row of kind `typo-fixed`, fix `A`, value as sent |
| `shouldMoveANote_afterTheNotesTheRequestSets` | `604-555-1234 (mom)` with a phone comment in the same request: the comment ends with `Home phone: mom`; rows `text-moved` and `note-added` |
| `shouldKeepTheNoteOnlyInTheArchive_whenTheRecordHasNoNotesField` | a provider setting: kind `text-not-kept` |
| `shouldEmptyAnExtensionField_thatHoldsNoExtension` | `hPhoneExt` `after 5pm`: emptied; the comment gains `Home phone extension: after 5pm` |
| `shouldSetThePreference_forOneStar_andNoneForTwo` | one `*`: stored without it, preference set; two: both stored without it, none set, `worthALook` |
| `shouldKeepAnInlineExtensionWithTheNumber_forRestAndHl7` | `604-555-1234 x22`: `+16045551234;ext=22`; the extension field is not touched |
| `shouldChangeNothing_whenARecordIsReadAndWrittenBack` (REST integration) | GET then PUT of the same body: no contact column differs byte for byte, no archive row |
| `shouldClear_whenTheNumberIsMissingNullOrEmpty` | as today, for REST and for an HL7 update with an empty field |
| `shouldNeverFail_forAHostileValue` | a 10,000-character value of digits, brackets and separators on REST and on HL7: accepted in bounded time; the field is emptied; the whole value is in the notes and in the archive row |
| `shouldLogOnlyTableFieldAndKind_whenTextIsMoved` (`LogCapture`) | no log event holds a digit of the number or a word of the note |
| `shouldNotAddALine_thatIsAlreadyThere` (`PhoneNoteComposer`) | appending the same line twice leaves one |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run** with the
  interfaces' existing tests. Expected: PASS; existing length limits unchanged.
- [ ] **Step 5: Commit** `feat: store the number and move the rest on REST, HL7 and the eForm endpoint`.

## Commit 7: HL7 and FHIR

### Task B22: What goes out, and the incoming reader

**Files:**
- Modify: `…/integration/fhir/model/Patient.java`, `Practitioner.java`, `Organization.java`;
  `…/commn/hl7/v2/OmpO09Builder.java` (lines 356-357 and the patient's XTN);
  `…/integration/hl7/handlers/PhsStarHandler.java` and `…/handlers/upload/PhsStarHandler.java`;
  the REST and SOAP transfer objects only where they read a column past the entity
- Test: the existing FHIR tests (unchanged), `…/integration/fhir/model/FhirPhoneOutputUnitTest.java`,
  `OmpO09BuilderPhoneUnitTest.java`, `PhsStarHandlerXtnUnitTest.java`,
  `…/webserv/PhoneReadableOutputIntegrationTest.java`

**Interfaces:**
- Consumes: `ContactPointPhoneComposer`, `XtnPhoneComposer`, `XtnPhoneParser` (Task B5);
  `PhonePreferenceService.effective` (Task B20); `PhoneIntakeService` (Task B21).
- Produces: nothing new.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldSendTheReadableForm_withRankOnThePreferredNumberOnly` | `Patient` with home `+16045551234`, work `+16045559999;ext=22` preferred: values `604-555-1234` and `604-555-9999 ext. 22`; only the work telecom has `rank` 1; no value holds `*` |
| `shouldSendTheInternationalForm_forANumberOutsideNorthAmerica` | `+442079460958` goes out as `+44 20 7946 0958` |
| `shouldSendUnreadableTextUnchanged_andAnEmptyValueAsToday` | for `Patient`, `Practitioner`, `Organization` |
| `shouldPutTheReadableForm_inComponent12` | the prescription message's patient and clinic numbers |
| `shouldReadTheNumber_fromComponents5To8_whenComponent1IsEmpty` | an ADT and an MFN^M02 with country `1`, area `604`, local `5551234`, extension `22` store `+16045551234;ext=22` |
| `shouldReadTheNumber_fromComponent12_whenTheOthersAreEmpty` | stores it |
| `shouldReadComponent1_asToday_whenItIsPresent` | components 5 to 12 are ignored |
| `shouldClearTheNumber_whenEveryComponentIsEmpty` | as today |
| `shouldReturnTheReadableForm_fromRestAndSoap_forEachLegacyStyle` | each legacy style of one number, converted, reads `604-555-1234`; a number that was starred reads without `*` |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** Catch a missing repetition
  as `CLAUDE.md` says (`RuntimeException`, then `Hl7Utils.rethrowUnlessHl7AccessFailure`).
  **Step 4: Run** with the existing FHIR and HL7 tests. Expected: PASS; a changed
  expectation is listed in the PR with its reason.
- [ ] **Step 5: Commit** `feat: send readable numbers on HL7 and FHIR and read structured XTN components`.

## Commit 8: CDS

Both tasks edit files pinned in `docs/cds-spec-review.json`: each commit re-records the
review of every pinned file it touched, and ends with
`python3 scripts/cds-spec-crosswalk.py --check`.

### Task B23: The CDS import writes through the reader

**Files:**
- Modify: `…/demographic/cdsimport/support/CdsPhoneComponents.java` (`combine` gives way to
  `CdsPhoneParser.typedValue`), `…/cdsimport/service/CdsDemographicPersister.java`,
  `CdsContactPersister.java` (`phoneWithExtension`), `CdsContactNormalizationService.java`,
  `CdsDemographicRelationsService.java`, the preferred-pharmacy writer, the class that
  builds `cds_import_preparation.payload`, the importer's ruleset digest input, the
  classes holding the fixed 20, 25, 30 and 5; `docs/cds-clinical-import-contract.md` (its
  line about phones); `docs/cds-spec-review.json`
- Create: `…/phone/adapter/CdsPhoneLimits.java`
- Test: `…/cdsimport/service/CdsPhoneImportIntegrationTest.java` (MariaDB tier), the
  existing CDS tests with literal phone strings (about 38 files; each changed expectation
  is the stored form of the same number)

**Interfaces:**
- Consumes: `CdsPhoneParser.typedValue` (Task B5), `PhoneIntakeService.read` with route
  `CDS_IMPORT`, `archiveRoute` `cds-import` and `asReceivedLines` true for the patient's
  own numbers (Task B21), `PhoneNoteComposer`.
- Produces: `CdsPhoneLimits` with `PHONE_COLUMN = 32`, `EXPORT_PHONE_TEXT = 25`,
  `CONTACT_PHONE = 30`, `EXPORT_EXTENSION = 5`, the one place the import and export
  classes read them from.
- **The parts rules** (`CdsPhoneParser.typedValue`): one text is the value. For
  `areaCode` and `number`: when `number` reads alone as a whole number, it is the value
  and the area code was sent twice, when its own area code equals `areaCode`; when its own
  area code differs from `areaCode`, the value carries two area codes, which is never
  fixed (owner, 2026-12-10): nothing kept, `partsDisagree` true, and both parts go to the
  notes as received; otherwise the parts are joined as written and read like any other value.
  The patient's record region for fix K is the country part of the address's ISO 3166-2
  subdivision code; a contact has none.
- An `extension` element is read with `readExtension(…, CDS_IMPORT)` and goes to the
  record's extension field. An extension inside the number's text goes there too when the
  element is absent; when the element holds a different one, the text's stays with the
  number, the element's goes to the field, and the patient is listed.
- Every value something was taken out of gets one import notice built from
  `PhoneIntakeResult.notices` (field and outcome, never the value) and its archive rows.
  The prepared payload holds the stored forms and the phone comment with its added lines.

- [ ] **Step 1: Write the failing tests** (each on a fixture chart; fresh ON and BC):

| Test | Assertion |
|---|---|
| `shouldStoreTheSameStoredForm_forBothInputShapes` | `604-555-1234` as one text, and as `areaCode` 604 with `number` `5551234` or with exchange: `+16045551234` |
| `shouldReadPartsSentTwice_onlyWhenTheAreaCodesAgree` | 416 + `416-555-1234`: `+14165551234`; 905 + `416-555-1234`, 604 + `416-555-1234` and 604 + `555-123`: nothing kept, an "as received" line with what was sent |
| `shouldUseTheAddressCountry_forFixK` | subdivision `GB-WIL`, home `44-1249 782204`: `+441249782204`, an "as received" line, a notice naming K and no value |
| `shouldWriteAsReceivedLines_afterTheChartsOwnComment` | home `604=875-8223`, work `604-555-1234 (mom)`, cell `unlisted`: `+16048758223`, `+16045551234`, empty; three lines `Home phone as received: …`, `Work phone as received: …`, `Cell phone as received: unlisted` after the chart's comment; a notice and an archive row for each |
| `shouldAddNoLine_forFormattingOrAPlaceholder` | `(604) 555-1234`, `N/A`: no line |
| `shouldPutTheExtension_whereTheRecordKeepsIt` | home `604-555-1234 x22`, no element: `+16045551234` and `hPhoneExt` `22`; element `201`: `+16045551234;ext=22`, `hPhoneExt` `201`, the patient listed; element `ex 22`: `22` |
| `shouldMoveAContactsText_afterTheChartsNote` | a contact's `604-555-1234 (sister)`: number stored, `Residence phone: sister` after the chart's `Note` |
| `shouldStoreALongNumber_thatWasDroppedBefore` | a patient's and a pharmacy's number of 21 to 31 stored characters is stored |
| `shouldLeaveNoPhone_onlyInTheLedger` | after importing fixtures in every legacy style and both shapes: every stored number is empty or of the stored shape; every source value is in `cds_import_field.original_value` as sent |
| `shouldPrepareWhatItWrites_byteForByte` | for an untouched chart, the prepared payload, the written values and the current values are identical, the phone comment included |

- [ ] **Step 2: Run** on the MariaDB tier. Expected: FAIL. **Step 3: Implement.**
  **Step 4: Run** `python3 scripts/ci/run-cds-native-tier.py --maven mvn`, the crosswalk
  check and the existing CDS unit tests. Expected: PASS.
- [ ] **Step 5: Commit** `feat: write CDS-imported phone numbers through the phone reader`.

### Task B24: The CDS export writes from the object

**Files:**
- Modify: `…/cdsexport/service/CdsExportDemographicRetainedPhonesReconciler.java`,
  `CdsExportDemographicRetainedCoreReconciler.java`, `CdsExportRetainedPharmacyBinding.java`,
  the contact rebuilder beside them, the export's phone element writer, the legacy CDS 4
  export's `Util.onlyNum` callers; `docs/cds-spec-review.json`
- Test: `…/cdsexport/service/CdsPhoneExportIntegrationTest.java` (MariaDB tier), the
  reconcilers' existing tests

**Interfaces:**
- Consumes: `CdsPhoneComposer.phoneNumberText`, `extension`, `fits` (Task B5),
  `CdsPhoneLimits`, the entities' `…AsNumber()`.
- Produces: nothing new. The two rebuilders build "what the import wrote" from the same
  joining the import uses, so the byte comparison keeps its meaning.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldReEmitTheOriginalElements_forAnUntouchedImportedChart` | including a chart whose numbers were fixed or moved by Task B23: no phone and no comment is reported as edited in CARLOS |
| `shouldEmitTheEditedNumber_withItsExtensionInItsOwnElement` | after an edit to `604-555-9999 ext. 22`: `phoneNumber` `604-555-9999`, `extension` `22` |
| `shouldCarryAValueThatDoesNotFit_inTheNativeRecord` | text over 25 or an extension over 5 is carried, never cut |
| `shouldWriteTheStoredTextCollapsed_forUnreadableText` | as today |
| `shouldTakeDigitsFromTheObject_inTheLegacyExport` | `Util.onlyNum`'s callers give the same digits as today for each legacy style, converted |
| `shouldExport_onAMigratedDatabase` | `CdsExportSourceSchemaValidator` accepts the widened schema |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run** the native
  tier, the packaged-WAR check and the crosswalk check. Expected: PASS.
- [ ] **Step 5: Commit** `feat: write CDS-exported phone numbers from the phone object`.

## Commit 9: the commit that converts

### Task B25: `PhoneNumberConversion`: every field, one transaction

**Files:**
- Create: `…/phone/conversion/PhoneNumberConversion.java`, `PhoneConversionReport.java`,
  `…/phone/conversion/package-info.java`
- Test: `…/phone/conversion/PhoneNumberConversionMariaDbIntegrationTest.java`,
  `PhoneConversionReportUnitTest.java`

**Interfaces:**
- Consumes: `PhoneFields`, `PhoneNumberParser.takeOut` and `readExtension` on route
  `CONVERSION`, `PhoneOriginalWriter`, `PhoneStorageCheck`, `SxmlMisc.replaceXmlContent`'s
  splice rule (re-used as a static method with no Spring).
- Produces:

```java
public final class PhoneNumberConversion {
    public enum Mode { CONVERT, DRY_RUN, CHECK }
    public record Options(Mode mode, String route, String localAreaCode,
                          String schema, List<String> staleArchiveTables) {}
    public static PhoneConversionReport run(Connection connection, Options options) throws SQLException;
}
public record PhoneConversionReport(…) { public String toJson(); }   // exactly the contract's document
```

  `run` uses the connection it is given and neither commits nor rolls back: its caller
  owns the transaction (Flyway for the migration, the command line otherwise). No Spring,
  no entity, no logging of a value.

- **How it works,** beyond the spec's table under "The one-time conversion":
  - `CONVERT` inserts the run row first (`insertRun`), walks each field of
    `PhoneFields.contact()` in primary-key order with a forward-only streaming read on a
    second statement, and finishes with `finishRun`. `DRY_RUN` does the same reads and
    builds the same report and writes nothing. `CHECK` returns `PhoneStorageCheck`'s
    counts.
  - Each change is one `UPDATE <table> SET <col> = ?[, <stamp> = <stamp>…] WHERE <pk> = ?
    AND <col> <=> ? AND BINARY <col> <=> BINARY ?`. The stamp columns are read from
    `information_schema.COLUMNS` (`EXTRA` containing `on update`) for the table. An update
    that changes no row is counted as `left` with detail `changed meanwhile`, never retried.
  - A value is never written longer than its column's `CHARACTER_MAXIMUM_LENGTH`: such a
    value is archived as `left` with detail `too long for column` and listed.
  - `NULL` and `''` are never rewritten as each other: clearing a field writes `''` only
    where the field held text.
  - A table or column the schema lacks is skipped and reported (`skipped`), which is what
    lets the same class count over the staged OSCAR 19 dump (`--schema`).
  - One archive row per column value: for `provider.comments` and the two clinic lists the
    row holds the whole column before and after, and its detail one entry per tag or list
    entry.
  - Kinds are assigned by the spec's order (corrected; text moved or not kept; completed;
    typo fixed; converted), with the rest in the detail. After the walk, in `CONVERT`,
    the self-check of "Originals" runs as two queries over the run's rows (same digits for
    `converted`; area code only for `completed`); a failure throws.

- [ ] **Step 1: Write the failing tests** (`@Tag("mariadb")`; a fixture loader in the test
  puts one row of each legacy kind into every contact field):

| Test | Assertion |
|---|---|
| `shouldGiveTheSpecsAction_forEveryRowOfItsTable` | each row of the table under "The one-time conversion", in a column, a key/value row, an XML tag and a list entry: the stated stored value and archive kind |
| `shouldArchiveEveryChange_inTheSameTransaction` | rolled back: no value changed and the archive is empty. Committed: every changed value has exactly one row for the run, and `byKind` equals a `GROUP BY kind` over the table |
| `shouldLeaveEveryValueEmptyOrStored_afterARun` | `PhoneStorageCheck.notStored` total is 0 |
| `shouldChangeNothing_onASecondRun` | no value differs and no archive row is added apart from the second run's own row |
| `shouldChangeOnlyTheValue_holdingEveryStampColumn` | `lastUpdateDate`, `lastUpdateUser`, `Contact.updateDate`, `pharmacyInfo.addDate`, `demographicExt.date_time` are unchanged; no `demographicArchive` or `providerArchive` row was written; every other column of every contact table is byte-identical |
| `shouldReturnTheSamePatients_fromTheRosterAsOfReport` | `PreventionReportUtil`'s "as of" answer for a past date is the same before and after a run |
| `shouldConvertValuesTheCollationWouldHide` | `+16045551234 ` and `+16045551234;EXT=22` are converted and archived; `+6045551234` is archived as `noted`; `+2505551234` as `left`, unchanged |
| `shouldNeverRewriteNullAsEmpty_orEmptyAsNull` | a `NULL` and a `''` column are untouched; a cleared placeholder becomes `''` |
| `shouldNeverCutAValue_onANonStrictConnection` | with `sql_mode=''`, a result longer than its column is archived as `left` and the column is unchanged |
| `shouldConvertRowsMarkedDeleted_likeAnyOther` | a deleted patient and an inactive provider are converted |
| `shouldKeepEntriesAndSeparators_inAClinicList` | `604-555-1234\|N/A\|(604) 555-9999` becomes `+16045551234\|\|+16045559999`, one archive row |
| `shouldWriteOneRow_forProviderCommentsWithSeveralTags` | four tags, three changed: one row, other bytes of the XML identical |
| `shouldCompleteSevenDigits_onlyInAPhoneFieldWithAnAreaCode` | with 604: `555-1234` in a phone field is `completed`; in a fax field, and everywhere with no area code, the field is emptied and the text moved; `310-1234` is `+13101234`; an exchange `911` is not completed |
| `shouldCountAndChangeNothing_inADryRunAndACheck` | the report of a dry run equals the real run's apart from `mode` and `runId`; the database is byte-identical |
| `shouldSkipWhatTheSchemaLacks_whenCountingOverAnotherSchema` | a schema with no `site.fax` and no `phone_number_original`: dry run reports the skip and its counts |
| `shouldPrintNoValue_inTheReport` | `toJson()` of a run over the fixture holds no digit run of seven or more and none of the fixture's note words |
| `shouldNeverFail_forGeneratedJunk` | 50,000 seeded values of letters, digits, punctuation, control characters and non-ASCII digits, up to 4,000 characters, in a patient phone column: the run completes and every field ends empty or of the stored shape |

- [ ] **Step 2: Run** on the MariaDB tier. Expected: FAIL. **Step 3: Implement.**
  **Step 4: Run.** Expected: PASS on fresh ON and BC.
- [ ] **Step 5: Commit** `feat: convert legacy phone values once, archiving every original`.

### Task B26: Notes, "as received" lines, the preference, the corrections and clinic SQL

**Files:**
- Modify: `…/phone/conversion/PhoneNumberConversion.java`
- Create: `…/phone/conversion/ClinicSqlScan.java`
- Test: `…/phone/conversion/PhoneConversionNotesMariaDbIntegrationTest.java`,
  `ClinicSqlScanUnitTest.java`

**Interfaces:**
- Consumes: `PhoneNoteComposer` (Task B21), `PublicSourceCorrections` (Task B4),
  `PhoneField.notesTable`, `notesColumn`, `notesKey`, `label`.
- Produces: `ClinicSqlScan.find(Connection) -> List<Finding>` with
  `record Finding(String kind, String id, String name, String column)`: report templates,
  saved queries and eForm HTML whose text names a contact column of a contact table. The
  run row's `detail` carries them under `clinicSql`, and the report gives the count.
- **Per record, after its number fields are read:**
  - Moved text is added to the record's notes field with `PhoneNoteComposer.append`, in the
    field order of the spec's table; the notes field gets one `note-added` row for the run
    with its text before and after. A patient with no `phoneComment` row gets a new row
    (provider number `-1`), counted under `addedRows`.
  - A patient's home, work and cell numbers get `asReceived` in place of `moved` whenever
    what is stored differs from what was there by more than formatting; a `*` taken off,
    a leftover dropped and a placeholder cleared add no line.
  - **The latest row decides.** `demographicExt` keeps older rows. Every row of a contact
    key is converted and archived, but the preference, the "as received" line and the
    "extension differs" listing are decided once per patient from the latest row of each
    key (newest `date_time`, then highest `id`), the row `getLatestDemographicExt` returns.
  - The preference row is written when the patient has no `phone_preference` row and
    exactly one of the three numbers was marked; more than one marks nobody and lists the
    patient (`worth a look`).
  - A correction is applied only where `PublicSourceCorrections.find` matches the exact
    stored value; its row is `corrected` with the source in its detail.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldAddAsReceivedLines_afterTheExistingComment` | home `604=875-8223`, work `555-1234` (604 given), cell `unlisted`, comment `call evenings`: the comment is `call evenings` then three lines; one `note-added` row with before and after; three value rows |
| `shouldAddNoLine_forFormattingAPlaceholderAStarOrALeftover` | `(604) 555-1234`, `N/A`, `604-555-1234*`, `604-555-1234 ext`: the comment is unchanged and no `phoneComment` row is created |
| `shouldMoveANote_toEachRecordsOwnNotesField` | `604-555-1234 (mom)` on a contact, a specialist, a pharmacy and an institution: `Residence phone: mom` (and the like) at the end of `note`, `annotation`, `notes`, `annotation` |
| `shouldKeepTheNoteInTheArchiveOnly_whereThereIsNoNotesField` | a referral doctor and a site: kind `text-not-kept`, the number stored |
| `shouldDecideFromTheLatestRow_whenAKeyHasSeveral` | a patient with three `demo_cell` rows, the oldest `604-555-0000*`, the latest `778-555-1111 (new)`: all three rows converted and archived; one "as received" line, for the latest; no preference from the old star |
| `shouldSetThePreference_forTheOnlyStarredNumber` | one starred: a row `home`, `work` or `cell`; two starred: none, and the patient listed; an existing preference row is kept |
| `shouldKeepBothExtensions_andListThePatient_whenTheyDiffer` | `604-555-1234 x22` with `hPhoneExt` `201` |
| `shouldEmptyAnExtensionField_thatHoldsNoExtension` | `hPhoneExt` `after 5pm`: emptied, `Home phone extension: after 5pm` in the comment |
| `shouldApplyEachCorrection_onlyToTheExactValueChecked` | on the BC seed all eleven are `corrected` with their source; a row edited first is left; on the ON seed the report's `corrected` is 0 |
| `shouldNotAddTheSameLineTwice_onASecondRun` | after legacy data is loaded over a converted database and converted again |
| `shouldFindClinicSql_thatNamesAContactColumn` | a report template, a saved query and an eForm seeded with `SELECT phone FROM demographic`: three findings; one that names no contact column: none |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run** this class
  and Task B25's. Expected: PASS.
- [ ] **Step 5: Commit** `feat: move notes, keep what was received and set the preference during conversion`.

### Task B27: The command line

**Files:**
- Create: `…/phone/conversion/PhoneNumberConversionCli.java`
- Test: `…/phone/conversion/PhoneNumberConversionCliUnitTest.java`,
  `PhoneNumberConversionCliMariaDbIntegrationTest.java`

**Interfaces:**
- Consumes: `PhoneNumberConversion.run` (Tasks B25, B26).
- Produces: `public static void main(String[] args)` implementing the Cross-Repository
  Contract exactly: modes, options, the three environment variables, one JSON document on
  stdout, human lines on stderr, exit status 0, 2 or 1. It opens one connection with
  auto-commit off, commits after a successful `convert`, rolls back on any failure, and
  never prints the URL, the user, the password, a value or an identifier. With route
  `import` and `--stale-archive-tables`, when no row of kind `run` and route `import`
  exists, it deletes the archive rows of earlier runs for those tables inside the same
  transaction; otherwise it deletes nothing.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldExitTwo_forEachBadArgument` | an unknown mode or route, `--local-area-code` `60`, `911`, `104`, a missing environment variable: status 2, nothing on stdout, no connection opened |
| `shouldPrintExactlyOneJsonDocument_onStdout` | the fields of the contract's example, by name and type |
| `shouldRollEverythingBack_andExitOne_whenTheRunFails` | a fault injected after half the fields: no value changed, no archive row, status 1 |
| `shouldDeleteStaleArchiveRows_onlyOnTheFirstImportRun` | the first `import` run removes earlier rows for the named tables and keeps the rest; a second `import` run removes none and changes nothing |
| `shouldRecordARunThatChangedNothing_onACleanDatabase` | `convert` on a converted database: one more run row, `changed` 0 |
| `shouldNeverPrintACredentialOrAValue` | stdout and stderr hold neither the password nor a fixture number |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run.** Expected: PASS.
  Then run Part A's live tests (`tests/test_phones_mariadb.py`) against this class in
  place of the fake. Expected: PASS; a difference is a defect in whichever side departs
  from the contract.
- [ ] **Step 5: Commit** `feat: run the phone conversion from the command line`.

### Task B28: The migration, the marker, the pin, and every route

**Files:**
- Create: `src/main/java/db/migration/common/V1_0_59_72__Convert_phone_numbers.java`
- Modify: `scripts/migration/o19/generate_manifests.py` (the `PHONE_CONVERSION` section,
  built from a JSON dump of `PhoneFields` that a small `main` in `PhoneFields` prints),
  `debian/assets/o19-manifest/o19map_schema.json` (regenerated), `debian/carlos-ctl.pin`
  (`tag=1.5.0` and its commit), `debian/control` (`carlos-ctl (>= 1.5.0)`), the post-install
  hint (it names `carlos-ctl db-repair` then `carlos-ctl db-migrate`);
  `scripts/schema-contract.py` and every tool Task B0 step 3 found;
  `scripts/flyway-merge-order.txt`; `.devcontainer/development/scripts/make` (runs the
  command line once after the database and the demo data are loaded, route
  `developer-build`); `scripts/deb-upgrade-verify.sh` (a beta 10 fixture with mixed
  formats); `database/mysql/migration/README.md` (one migration is Java) and the
  regenerated contracts
- Test: `…/phone/conversion/PhoneConversionMigrationMariaDbIntegrationTest.java`,
  `…/phone/conversion/BcDirectoryConversionMariaDbIntegrationTest.java`,
  `scripts/migration/o19/tests/` (the generator's test for the section),
  `debian/assets/tests/` (the pin and floor contract)

**Interfaces:**
- Consumes: `PhoneNumberConversion.run`; Part A released as `carlos-ctl` 1.5.0.
- Produces: `V1_0_59_72__Convert_phone_numbers extends BaseJavaMigration`: `migrate(Context)`
  calls `PhoneNumberConversion.run(context.getConnection(), new Options(CONVERT,
  "migration", System.getenv("CARLOS_PHONE_LOCAL_AREA_CODE"), null, List.of()))` and
  nothing else. It
  does not override `canExecuteInTransaction` (the default, true, is what makes a failure
  roll back). An area code that is not shaped like one throws before any read.
  The manifest gains the contract's `PHONE_CONVERSION` section, which is what switches
  Part A on.

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldRunBetweenTheSqlMigrations_andOnlyOnce` | through `FlywayRunner` on a fresh database loaded with every legacy kind: `V1.0.59.72` is recorded once, a second `migrate` changes nothing, `validate` passes |
| `shouldLeaveNothingToConvert_onFreshOnAndBc` | `PhoneStorageCheck` total 0 after `migrate`; the application's state loader gives `ACTIVE` |
| `shouldRollBackAndComplete_afterAFailurePartWay` | a fault injected part way: no value changed, the archive empty, the migration recorded as failed; after `repair`, `migrate` completes |
| `shouldCompleteSevenDigits_whenTheLauncherGivesAnAreaCode` | with `CARLOS_PHONE_LOCAL_AREA_CODE=604` in the runner's environment |
| `shouldGiveTheDesignsCounts_overTheBcDirectory` | on a fresh BC install with area code 604, over `billingreferral`, `pharmacyInfo` and `professionalSpecialists` (41,036 non-empty values): 40,897 a number as they stand (3 of them completed, 13 with a cut-off label dropped), 35 typo-fixed (A 4, B 10, C 4, D 2, E 1, G 1, I 1, J 2, K 10), 11 corrected, 19 with text moved and the number kept, 29 emptied with the text moved (9 of them fax fields; `250-778-716-8990` among them), 45 placeholders cleared (13 of zeros or `x`); longest stored value 23 characters. With no area code: 40,894 and 32 emptied |
| `shouldAcceptAJavaMigration_inTheSchemaContractTool` | `scripts/schema-contract.py` reads a history holding one `JDBC` row for `V1.0.59.72` and still refuses any other non-SQL row; its migration hash covers the Java class's source |
| `shouldWriteThePhoneSection_fromTheFieldList` (generator test) | the section's lists equal `PhoneFields`; `--check` fails when they drift |
| the pin contract test | the pin's tag and the `Depends` floor are both 1.5.0 |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement,** in this order: the migration;
  the schema-contract tool and the other tools of Task B0 step 3; the generator and the
  regenerated manifest; the pin and the floor; the developer build; the install test.
- [ ] **Step 4: Run** the MariaDB tier; `python3 scripts/migration/o19/generate_manifests.py
  --oscar-src <o19 tree> --check`; `python3 scripts/ci/test_package_lifecycle.py`;
  `bash scripts/deb-upgrade-verify.sh` from beta 10 with mixed formats (expected:
  converted data, archived originals, the service started, the packaged log audit
  passing, no command run by hand); the CI job that runs the pinned `carlos-ctl`'s suite
  against this tree. With the marker now present, run Part A's routes end to end:
  `import-o19` over a fixture dump (verification passes with no patient table excused,
  `property` checked, the added rows counted); the same import interrupted after the
  step commits and resumed (the same archive rows); the same dump by in-place adoption
  with the same area code (the same contact values, notes, lines and preference rows);
  `demo-data`; adoption over a history that already records `V1.0.59.72` (`db-migrate`
  succeeds with the warning; `phone-convert --dry-run` changes nothing; `phone-convert`
  ends it). Expected: PASS.
- [ ] **Step 5: Commit** `feat: convert phone numbers in a migration and switch the import step on`.

## Commit 10: the review page

### Task B29: Administration → "Phone numbers to review"

**Files:**
- Create: `…/phone/review/PhoneReview2Action.java`, `PhoneReviewViewModelAssembler.java`,
  `PhoneReviewViewModel.java`, `PhoneReviewDao.java`, `…/phone/review/package-info.java`,
  `src/main/webapp/WEB-INF/jsp/admin/phoneReview.jsp`
- Modify: `src/main/webapp/WEB-INF/classes/struts-admin.xml` (route `/admin/phoneReview`),
  `WEB-INF/jsp/administration/leftNav.jspf` (the entry, with the waiting count beside it),
  the five message bundles, `applicationContext.xml`,
  `MutatorActionGetRejectionContractUnitTest` (registration)
- Test: `…/phone/review/PhoneReview2ActionTest.java`, `PhoneReviewViewModelAssemblerUnitTest.java`,
  `PhoneReviewDaoMariaDbIntegrationTest.java`

**Interfaces:**
- Consumes: `PhoneFields`, `PhoneStorageState`, `PhoneStorageCheck`, the archive table,
  `PhoneNumber.isShownAsStored`.
- Produces: `PhoneReview2Action` with `method` values `view` (GET; needs `_admin` read;
  throws `SecurityException("missing required sec object (_admin)")` otherwise) and
  `markSeen` (POST only; `_admin` write; writes the `property` row
  `phoneReview.seen.<list>` holding the highest archive `id` shown, and nothing else).
  Patient, contact and provider values are shown only with `_demographic` read; without
  it the lists show where and why, and "hidden" for the value. Opening the page is logged
  with `LogAction` (the page, not its contents). `PhoneReviewDao` reads; it extends no
  other DAO and injects none. The view model has one list per heading of the spec's
  "Review page": `toReview`, `corrected`, `typosFixed`, `areaCodeAdded`, `notesMoved`,
  `notesNotKept`, `worthALook` (six sub-lists), `clinicSql`, and `conversion` (runs and
  counts, and the banner: no conversion on record, or the waiting count with
  `carlos-ctl phone-convert`).

- [ ] **Step 1: Write the failing tests.**

| Test | Assertion |
|---|---|
| `shouldRefuse_withoutAdministratorReadAccess` | `SecurityException` in paren form; no DAO call |
| `shouldHidePatientValues_withoutPatientReadAccess` | the lists hold places and reasons and no value |
| `shouldRejectGet_forMarkSeen` | 405 or `SecurityException`, and `verifyNoInteractions` on the DAO |
| `shouldLogTheViewing_andNoValue` | one `LogAction` call; no number in it |
| `shouldListLive_whatIsNotEmptyAndNotStored` | a value written past the entity appears; one corrected since does not; `+2505551234` and `+16045551234;ext=7785550000` appear with their reason; a row marked deleted appears only with "Include deleted records" |
| `shouldGroupToReview_byValue` | one line with a count for a value held by many rows |
| `shouldFillEachWorthALookList_fromItsFixture` | an unrecognised range; a plain `+` number that also reads as North American; a patient with two starred numbers; number and field with different extensions; an original ending in a label with no digits; an original that filled its column and ended in an extension |
| `shouldShowAreaCodeAdded_onlyWhileTheValueIsStillWhatTheRunWrote` | an edited one drops off the list |
| `shouldMarkAListSeen_withoutChangingData` | only the `property` row differs |
| `shouldSayNoConversionIsOnRecord_orGiveTheWaitingCount` | for `NO_RUN_RECORD` and `VALUES_WAITING`; the menu entry shows the same count |
| `shouldEncodeEveryValue_onThePage` | a note holding `<script>` is shown as text (`JspOutputEncodingPolicyUnitTest` passes with no new baseline entry) |

- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** Lists are paged with a unique
  `ORDER BY` (the archive `id`). **Step 4: Run** with `jspc`,
  `MutatorActionGetRejectionContractUnitTest` and the encoder lint
  (`bash scripts/lint/check-encoder-null-safety.sh`). Expected: PASS.
- [ ] **Step 5: Commit** `feat: add the phone numbers review page`.

## Commit 11: documentation, browser checks, release records

### Task B30: Prove it end to end and write it down

**Files:**
- Create: `docs/phone-numbers.md`, `scripts/phone-numbers-playwright-checks.js`,
  `scripts/phone-synthetic-load.py` (a synthetic database for timing)
- Modify: `CLAUDE.md` (a "Phone and Fax Numbers" section), the release notes, the OSCAR 19
  import runbook, `docs/testing/release-2026.08-verification.json`,
  `scripts/coverage/floors/`, existing browser checks and fixtures that type or seed
  seven-digit numbers, `package.json` (an `npm run` entry for the new check)

**Interfaces:**
- Consumes: everything above, on a running Tomcat with the devcontainer's database.

- [ ] **Step 1: Write the browser check.** For each page of "Every box that takes a
  number", and for the five send-time places:
  - type each usual style, leave the field, save, reload: the readable form each time;
  - the same saves with the script blocked (`page.route` aborting `carlosPhoneInput.js`):
    the same stored values, and the server's message with the typed values still in the
    form for each flagged example (two `*` in one post apart);
  - a flagged value stops the save before any request is sent, for a submit button, a
    submit from script and AJAX; Cancel, Search and tab buttons still work; the page's own
    confirmation is not shown; a good save carries its CSRF token;
  - a field holding legacy text, untouched, is never rewritten or flagged, including the
    pharmacy form filled by AJAX; a read-only box is never touched;
  - the patient's home and work boxes take 40 characters; an Ext box moves and conflicts
    as specified; a `*` ticks "Preferred" and clears the other two; each clear slip shows
    its "Changed from" line; the add-patient prefill cases;
  - on an eForm page the toolbar's fax box is tidied, the console logs no enforced policy
    violation, a flagged number stops Save and Fax, and Save works again after the
    correction without a reload;
  - the pharmacy page stops a blank fax on add and on edit and shows the server's message
    for a format refusal; the professional contact page still asks for a work phone; the
    Rx phone and Rx fax can be cleared;
  - a pharmacy whose fax the conversion emptied asks for a fax number when it is next
    edited; a box on each of the four clinical forms that CARLOS fills from a contact
    field shows the whole readable form of a number with a ten-digit extension; the
    messages under a field are the bundle's on every page, the eForm toolbar and the
    Administration shell included;
  - a server fix with the script blocked (`604=555-1234`), and `0044 20 7946 0958` with it,
    appear on the review page's "Typos fixed" list; a fix the browser made does not.

  It drops `carlosFormSubmission`, `demographicVersion`, `appointmentVersion` and
  `ticklerVersion` wherever it replays a captured POST.
- [ ] **Step 2: The end-to-end guard.** After this check and the existing browser and API
  checks have run against one database, run the command line in `check` mode: `notStored`
  equals the number of values the checks entered as unreadable text on purpose (a constant
  in the check), and no stored number holds a `*`.
- [ ] **Step 3: A database never converted.** With the archive emptied and legacy seed
  data loaded: the application starts; numbers show as stored; the review page says no
  conversion is on record; a fax to a stored number is dialled with today's digits; WCB
  and Teleplan output is byte-identical to the untouched branch's; `preferredPhone` and
  the REST contact converter return the starred number; the CDS export writes the stored
  text. Then one value written past the entities on a converted database: after a restart
  the mapping is passive, a typed number is still stored in the stored form, search finds
  a converted patient, the stray row saved for another reason keeps its value, and after
  the value is corrected on its form and the application restarted the mapping is active.
- [ ] **Step 4: Timing.** Use the synthetic database with 10,000 patients, within the
  owner-approved range of 5,000–15,000. Measure conversion run time, review page load
  time, and the time of the check at start. Record all three
  in the PR.
- [ ] **Step 5: Write `docs/phone-numbers.md`:** the stored form and the readable form;
  how to read and write a number in new code (the entity getter, `…AsNumber()`,
  `PhoneFormValidator`, `PhoneIntakeService`); how to add a contact field (the field
  list, the mapping, the marker, the raw-reader line); the query for the original value
  of any contact field; the pattern for a clinic's own SQL; the routes that convert and
  `carlos-ctl phone-convert`; how to raise the library's version (the property, the lock,
  the case-file and round-trip tests). Then the `CLAUDE.md` section (ten lines, pointing
  there), the release notes (both "will notice" lists of the spec, the back-up-first
  line, the changes of behaviour the PR lists) and the runbook (`--local-area-code`, the
  dry run's counts, the review page).
- [ ] **Step 6: Release records.** A coverage floor for every changed Java source and a
  `pathBindings` entry for every changed production path not already added by its task;
  `python3 scripts/ci/release-scope-audit.py --inventory-only --output target/verification-tooling/scope.json`
  reports no unbound path. Regenerate the JSP raw-output baseline if any count fell.
- [ ] **Step 7: Run everything:** `make install --run-tests`; the node tests; the MariaDB
  tier; the crosswalk check; `npm run test:login-playwright` (response-rewriting filters
  were not touched, and the script must still pass); the new browser check. Expected: PASS.
- [ ] **Step 8: Commit** `docs: describe phone number handling and record the release checks`.
- [ ] **Step 9: Prepare the pull request's text** and keep it for when the owner asks for
  the pull request. It records: the owner exception for a feature on `release/2026.08`;
  that `V1_0_59_72__Convert_phone_numbers` is the one class outside the CARLOS namespace;
  every input whose result changes (a fax number with an extension is dialled as the
  number alone; sender accounts now preselected; providers now offered; search now finds
  every style; Query by Example shows the stored form); each existing test expectation
  that changed, with its reason; the two best-practice choices (Task B0 step 7); the preset fax
  numbers that do not read as one number; the three timings; the defects fixed on the
  way and the ones to file separately, as the spec lists them.

---

# Part C: `carlos-podman`

Repository `carlos-emr/carlos-podman`. Starts after Task B27 exists in a built image.
Tests: `pytest tests/unit -q`, `tests/run-tests.sh`, `tests/db-migrate-integration.sh`.

### Task C1: Run the conversion from the image after the SQL migrations

**Files:**
- Modify: `carlos_ctl/` (the module that holds `db-migrate`, and the verb table), the
  README and the operator documentation
- Test: `tests/unit/test_phone_convert.py`, `tests/phone-convert-integration.sh`

**Interfaces:**
- Consumes: the Cross-Repository Contract's command.
- Produces: a verb `carlos-ctl phone-convert [--dry-run] [--local-area-code NNN] [--db NAME]`.
  It refuses while the application container is running. It runs the contract's command
  as a one-off container from the application image (`podman run --rm`, on the pod's
  network, the class path the image's webapp directory gives), with route
  `container-image`, the three `FLYWAY_*` variables passed by `--env` from the values
  `db-migrate` already resolves and never on the command line of the Java process. An
  image whose webapp has no
  `PhoneNumberConversionCli` class makes it refuse and say that the image has no phone
  conversion. `db-migrate` prints, after it applies `V1.0.59.71`, that the Java migration
  `V1.0.59.72` is not applied by this tool and that `carlos-ctl phone-convert` converts
  the data. The output is the report's counts only.

- [ ] **Step 1: Write the failing tests.** Unit, with the container runtime faked: the
  argv of the `podman run` holds the class name, the mode and `--route container-image`
  and no password; it refuses with the application container running; it refuses for an
  image without the class; `--dry-run` passes `dry-run`; a failed run exits non-zero and
  echoes no stdout. Integration (`tests/phone-convert-integration.sh`): a database with
  the SQL migrations applied and mixed legacy numbers ends with every contact value empty
  or of the stored shape and an archive row for each change; a second run changes nothing.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.** **Step 4: Run** the three
  test commands. Expected: PASS.
- [ ] **Step 5: Commit** `feat: run the phone conversion from the application image`.

---

## Calls made in this plan

Choices the spec left open or did not foresee. Each is the owner's to overrule.

- **A "Commit N" heading is one of the spec's eleven steps.** Its tasks commit separately,
  and every one of those commits passes CI.
- **Shrink-only pending files** (`phone-mapping-pending.txt`, and `pending` lines in
  `phone-raw-readers.txt`) let the build-failing lists land in commit 2, before the code
  that satisfies them. Both are empty of pending entries by the end of commit 5, and a
  test holds that.
- **A setter stores NULL and `''` exactly as today's setter does** (`null` for `null`,
  `''` for an empty or placeholder value typed over nothing). The spec's run of the
  mapping kept a NULL column NULL when a form posted an empty value; here that is done one
  level up: the form check and the intake leave an unchanged value out of what they hand
  to the setters, and the three writers that bind a request onto an entity put the stored
  value back. The first draft of this plan had the setter keep NULL instead. Checked
  against the release tree, that would have failed the insert of a new third-party
  address with a blank phone or fax (`billing_on_3rdPartyAddress.telephone` and `fax` are
  `NOT NULL`, the entity's fields start as null, and `BillingThirdPartyService` sets
  `""`), and of any row on an adopted database whose phone column is `NOT NULL`.
- **An extension setter applies no typo fix** (`x22` becomes `22`; `ex 22` is kept as
  given until the form check or an interface reads it), as a number setter applies none.
- **The conversion does not retry a value that changed under it** and never writes a value
  longer than its column; both are archived as `left` and listed.
- **Search matches digits with `REGEXP_REPLACE` on the column.** It cannot use an index;
  today's `LIKE '%…%'` cannot either. Task B30's timing run measures it.
- **eForm variables are marked with a new `<ap-phone>` element**; label templates get the
  readable form as report parameters.
- **The review page's route is `/admin/phoneReview`**, `markSeen` needs `_admin` write, and
  a list's "seen" mark is a `property` row.
- **MariaDB-backed tests in the phone package** create and drop their own schema, so they
  can run beside the CDS tier's.
- **The clinic's `phoneprefix` is shown, never used** (after the owner's decision of
  2026-12-10 withdrew fix H). The conversion takes no prefix; `carlos-ctl` reads the
  setting itself and shows it beside the count of seven-digit numbers, as the spec's
  "Seven-digit numbers are counted by the same class" asks, for the operator's choice of
  area code. The add-patient form gives its prefill to the form check as the home
  phone's `shown` value, which is all "Saving" needs to save an untouched prefill as
  empty. Route `ADD_PATIENT_FORM` and the `data-carlos-phone-prefill` attribute went with
  fix H, because nothing else read them.
- **`carlos-podman` gets its own `phone-convert` verb** and does not run the conversion
  inside its `db-migrate`, because that verb applies only the files the operator names.

## Self-review record

- **Spec coverage.** Each acceptance criterion maps to a task: rules and lists, B1 to B6;
  the entity and saving, B8 to B12 and B21; typing on a form, B13 to B15 and B30; using,
  B16 to B22; conversion and archive, B25 to B28; routes, A1 to A6, B28, B30 and C1; CDS,
  B23 and B24; the review page, B29. Not covered, by the spec's own choice: the ten lab
  handlers, and the items under "To file separately".
- **Open until Task B0 runs:** MariaDB 11.8, the environment variables in the runner's
  JVM, the `.sql`-only tools, the form-record columns, the CDS phone comment, the `eformbox` presets, and how the
  MariaDB tier and the browser fixtures register a test.
