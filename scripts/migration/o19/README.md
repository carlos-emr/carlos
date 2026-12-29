<!-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later -->
# OSCAR 19 → CARLOS migration tooling (experimental)

Development-side tooling for the `carlos-ctl import-o19` clinic importer.
Design and operational spec: `docs/oscar19-to-carlos-migration-plan.md`;
operator runbook for the shipped verbs: `docs/o19-import-deb.md`.
The importer itself is part of the `carlos-ctl` package, its own repository
since the split ([carlos-emr/carlos-ctl](https://github.com/carlos-emr/carlos-ctl),
`carlos_ctl/o19*.py`); this directory holds what stays beside the schema —
the manifest generator, its curation overlays, the shipped manifests' tests
(`tests/`) and rehearsal fixtures. For a verified extracted source archive, supply `--oscar-commit` with its
full pinned SHA instead of relying on git metadata; keep the archive provenance.
The generated manifests themselves are
`debian/assets/o19-manifest/*.json`, installed by `carlos-emr` under
`/usr/share/carlos-emr/o19-manifest/` and loaded by the CLI at run time.

> The migration path is **(experimental)**: every migration's output should
> receive a technical review — verification report, spot checks, UI smoke —
> before clinical use.

## Layout

```
generate_manifests.py    regenerates the shipped manifest modules from an
                         OSCAR 19 checkout + the CARLOS Flyway set (read-only)
verify_ddl_parse.py      checks that generator's DDL reader against a real
                         MariaDB (see "Verifying the DDL parse")
verify_sql_semantics.py  settles the merge/id-map and charset-repair
                         behaviour against a real MariaDB, and proves a
                         copied id into a merged parent lands on the right
                         row by NAME and an import_archived_ column keeps
                         a full latin1 TEXT (see "Verifying the ETL's SQL
                         semantics")
overrides_schema.py      hand-curated table/column classifications (durable)
overrides_props.py       hand-curated oscar.properties dispositions (durable)
build-o19-fixture.sh     builds the rehearsal database + turnkey inputs
fixtures/                vendored O19 demo data & stock properties
                         (PROVENANCE.md), synthetic clinic properties and
                         role/legacy-data cases (demo-data/roles.sql) and
                         clinical rows + text encodings the vendored
                         dataset lacks (demo-data/clinical.sql),
                         documents-tree manifest/generator + fixture rows,
                         documents/make-o19-bundle.sh (packs the inputs into
                         every --bundle variant used by the rehearsal), and
                         oscar15-site/: one clinic's OSCAR 15 schema (no
                         rows) with reproduce.py, which rebuilds it in
                         MariaDB and checks carlos-ctl's preflight and
                         adaptation ledger against expected/
```

## Packing the rehearsal bundles

```bash
scripts/migration/o19/fixtures/documents/make-o19-bundle.sh \
    /tmp/o19-inputs /tmp/o19-bundles
```

Writes `o19-bundle.tar`, `.tar.gz`, `.tar.enc` and `.tar.gz.enc`, the matching
`o19-bundle.sha256` (what `--bundle-sha256` verifies) and
`bundle-password.txt`. The password is a fixed test value: rehearsal and test
use only, never a clinic handoff.

## Regenerating the manifests

Use a JDK 25 toolchain on `PATH`. The generator compiles the isolated
`PhoneFields` registry and `PhoneConversionFields.java` in a private directory.
The resulting `PHONE_CONVERSION` metadata is shared by the provincial profiles.

```bash
git clone --branch OSCAR_19_RC1 --depth 1 \
    https://bitbucket.org/oscaremr/oscar.git /tmp/oscar19
git -C /tmp/oscar19 fetch --depth 1 origin \
    a7900d569d3faf741993e5e1da8c14021bbefede
git -C /tmp/oscar19 checkout --detach FETCH_HEAD
python3 scripts/migration/o19/generate_manifests.py --oscar-src /tmp/oscar19 \
    --ctl-src /path/to/carlos-ctl
CARLOS_CTL_SRC=/path/to/carlos-ctl \
    python3 -m unittest discover -s scripts/migration/o19/tests -t .
(cd /path/to/carlos-ctl && CARLOS_SRC="$OLDPWD" python3 -m unittest discover -s tests -t .)
```

`--ctl-src` names a checkout of carlos-emr/carlos-ctl: the generator borrows
the CLI's properties parser from it (or from `$CARLOS_CTL_SRC`, or the
installed package under `/usr/lib/carlos-ctl`) and refreshes the manifest
copy inlined in its `carlos_ctl/o19_preflight.py` — commit that in the
carlos-ctl repository when it changes. Without `--ctl-src` the JSON is
written and the inlined copy is left alone (`carlos-ctl o19-preflight
--write-standalone` inlines the installed manifest at any time).

Use the exact source commit recorded in `fixtures/PROVENANCE.md`: the
`OSCAR_19_RC1` tag alone points to a different tree and does not reproduce
the shipped manifests. For verification, add `--check` to generation.

Outputs (generated — never hand-edit): `debian/assets/o19-manifest/
o19map_schema.json`, `o19map_props.json`, `o19_preflight.json` (schema
`"format": 9`, properties `"format": 1`, preflight `"format": 2`, which the
CLI's loader checks) and, with `--ctl-src`, the two
marker-delimited blocks in the CLI's `o19_preflight.py` (the data block and
the schema-patch block, below). Any O19 table
the overlays don't classify is emitted as
class `unknown`, which `test_manifest_integrity.py` refuses — classify it in
`overrides_schema.py` and bump `SCHEMA_MAP_VERSION` (`o19map-N`; deliberately
not CalVer-shaped so it can't be misread as a CARLOS release version).

`--check` regenerates in memory and exits non-zero on drift (for review);
it covers the three JSON manifests and, with `--ctl-src`, the generated
blocks in `o19_preflight.py`. The schema records the OSCAR 19 and `stable`
source commits. Unchanged inputs regenerate byte-identical output.
Credential-bearing stock defaults are never emitted (`SECRET_DEFAULT_KEYS`
lists the keys instead; the props phase always surfaces them for review).

The props generator also reads two files outside the O19 checkout:
`src/main/resources/carlos.properties`, to emit `CARLOS_DEFAULTS` (CARLOS's own
value for each `carry` key whose O19 default differs — the props report names
those so a baseline-skipped key cannot flip behaviour silently), and
`src/main/resources/oscarResources_en.properties`, to verify the
`BUNDLE_KEY_RENAMES` targets `overrides_props.BUNDLE_PREFIX_RENAMES` asks for.
A declared bundle prefix that matches no O19 key, or that still resolves in the
CARLOS bundle, fails generation.

The `drugs.special` regression in `verify_sql_semantics.py` loads the synthetic
`fixtures/drug-special.sql` into disposable schemas. Use `CARLOS_CTL_SRC` to
select the CLI checkout being tested. The rehearsal exercises both the charset
repair and an exact medication dump. A CLI that implements the charset repair
but lacks digest format 4 fails the medication transfer check. For older CLIs
that lack the charset repair itself, `--require-exact-special-repair` makes
the missing capability a failure. [Charset repair](https://github.com/carlos-emr/carlos-ctl/pull/18),
[exact transfer qualification](https://github.com/carlos-emr/carlos/issues/6420)

### Tables introduced on OSCAR's `stable` branch

Keep `--oscar-src` at the 2020 commit. The generator adds the reviewed
`STABLE_COPY_TABLES` from [the 2026 schema excerpt](fixtures/PROVENANCE.md)
to each province's source tables before classification. This keeps the
OSCAR 19 stock rows, properties and patch fingerprint reproducible.
The excerpt supplies only the source declarations. The Flyway schema
determines which columns have a live destination. Older dumps can omit
any of these tables.

Five of these tables are also native form histories: `formRourke2017`,
`form_boolean_value` and the three `formBCAR2020` tables. With the optional
`formInvoice` they make up `NATIVE_FORM_TABLES`. Since format 8 either
province copies all six verbatim (`"native_form": "verbatim-v1"`). The pinned
CLI refuses any other rule for them, so they take no value expression, no
preserved input and no archive class. The generator compares the
[Galaxy excerpt](fixtures/galaxy-native-tables.sql) with the `stable` excerpt
and stops when a column, a type, a nullability or a primary key differs.

### Rourke 2009 in Ontario and BC

Schema map `o19map-14` (format 9) copies `formRourke2009` verbatim in both
provinces. SQL NULL flags remain distinct from an explicit zero, even when
the old Java entity uses a primitive. Original zero dates are preserved.
Ontario retains its 1,227-column destination.

In BC, migration `V1.0.59.113` adds the 288 BC-only flags under
their original names on the reviewed 1,227-column CARLOS table. Each flag
defaults to SQL NULL. The combined destination has 1,515 columns. A record
from the 813-column BC edition keeps its own values, including explicit
zeros. No value is inferred for an absent question.

The migration leaves an already combined table, an adopted narrower
table and local variations alone. Preflight the actual source and destination
with a matching CLI before copying. If the pair fails the form checks,
retain the original database and resolve the schema difference before
continuing. A copy started with an earlier map requires its original package
pair or a restore of the pre-import backup before starting over.

### Shared answer flags

Mixed Rourke editions share the same checkbox table and can reuse the same
numeric IDs. With map format 9 and carlos-ctl 1.6.2 the clinical copy of
`form_boolean_value` requires the exact edition and an active parent in
the reviewed 2017 or 2020 layout. Other flags are retained in
`o19_archive.form_boolean_value` and `import_archived_form_boolean_value`.
See [chart archives and split Pro tables](../../../docs/native-forms/import-validation.md#oscar-pro-differences).

Schema map `o19map-11` archived that table instead. For a database imported
with it, the first clinical startup still copies the answers with an exact
edition and an imported Rourke 2017 parent, then records completion in
`property`. It uses `import_archived_ID` and
`import_archived_form_boolean_value` for that recovery.

`PRESERVE_EXPRESSION_INPUTS` keeps the original Ocean queue flag
and DHIR status alongside their live values. The derived values keep old
attachments out of new referrals and hold incomplete registry acknowledgements
for reconciliation. The import normalizes case and surrounding whitespace on
`pending` and `Submitted` while preserving the exact text in
`import_archived_status`. Include each new twin in the reporting exclusions
(`QueryByExampleReportingClassificationUnitTest` prints the row to write) and
review its exact schema before admitting it to the CDS inventory.

When changing the list, check both provincial installs for seed rows and
review foreign keys into merge tables. For example, both current and
historical consultations must remap `serviceId` through
`consultationServices`. The native test in `tests/test_stable_tables.py`
runs the CLI's ETL driver against clones of the migrated tables. It checks
content parity, service ID remapping and the reporting grants before and
after import. Use a disposable server with no existing `o19_import` schema.
The test uses the fixed staging name from `o19import.STAGING_SCHEMA` for
the CLI's P2 width checks, including lowercase and absent routing tables.
Those checks precede table name normalization. OSCAR stable records the
lab number in `EFormDocs` without the system that assigned it. A current
patient route cannot establish the original system, so the copy keeps the
number and assigns the existing `UNRESOLVED` source to active lab links.
This prevents the attachment DAO from interpreting the number as a native
legacy link with a null source. A fork's extra `lab_type` column stays in
the archive. Startup counts unresolved imported links without rewriting
them. See
[the operator guide](../../../docs/o19-import-deb.md#check-for-exceptions-before-cutover)
for the aggregate counts logged at startup.

### Columns from other OSCAR lines: `adaptive` and `held`

A clinic on another OSCAR line (an older OSCAR, an Open-O build) can bring
columns OSCAR 19 lacks but CARLOS has under the same name: a prevention's
SNOMED code, a patient's residential address or pronouns. For every copy or
merge table, `classify_unfilled_columns` rules on each CARLOS column the map
leaves unfilled, keyed by CARLOS's spelling:

- `adaptive`: `{column: {"origin": <dated script or "">, "type": <CARLOS
  COLUMN_TYPE>, "nullable": <CARLOS's declaration; null where the server
  decides it, a TIMESTAMP that says neither>, "primitive": true <only when
  a CARLOS entity reads it as a Java primitive>}}`, on copy tables only.
  carlos-ctl 1.4.0 (ETL contract 8) copies the dump's same-named column into
  it only when every value the dump's declaration allows arrives unchanged.
  It decides from the two declarations before reading a row. First the type
  (`adaptive_type_refusal`):
  - integers: one that holds the whole range (signed into unsigned never,
    unsigned into signed only when the target is wider; ZEROFILL is
    unsigned);
  - text: as many characters, with CHAR only from CHAR; for a TEXT target,
    as many bytes once in utf8mb4, counting a source in a character set
    other than utf8 or utf8mb4 at four bytes a character;
  - bytes: as many bytes, with BINARY only from the same BINARY;
  - any other type: the same declaration. For an ENUM or SET that means
    the same members in the same order, each spelled exactly: case and
    inner spaces are part of a value. `column_base_type` writes the type
    as the server's COLUMN_TYPE does, members included.

  Then the values the copy itself would rewrite (`adaptive_value_refusal`):
  no NULL the dump's column can hold (nullable, or not reported) into a
  column CARLOS declares NOT NULL or reads as a primitive, where it would
  become the type's zero; and no DATE, DATETIME or TIMESTAMP into a nullable
  one, where a zero date would become NULL. A ruling that does not say is
  read the way that refuses.

  A copied column therefore never meets the width check's refusal, which no
  `--accept` clears, and none of its values changes. Any other column is
  archived as before, and the preflight asks for a ruling and gives the
  reason. `origin` is cited in the operator's ledger.

  The rule decides from the ruling, so a rehearsal plans what a packaged
  import plans. The copy writes what the target declares, so P4 also puts
  the target's own declaration of each column it fills through the same
  tests (`adaptive_target_refusal`) and requires its text in utf8mb4, as
  CARLOS declares it. A target that would change a value, or that generates
  the column itself, is refused before the first write.

  `type` and `nullable` are what a migrated CARLOS database declares, so
  `test_manifest_integrity` holds every ruling to the physical schema
  contract (`database/mysql/schema-contract/`), and every text ruling to a
  utf8mb4 column of it. A guarded migration whose DDL the generator does
  not model, such as a widening built with CONCAT, fails that test instead
  of shipping a stale declaration, and a database the packaged migrations
  built never meets P4's refusal.
- `held`: `{column: reason}`, never filled this way. The reasons, first match
  wins: a merge table (its rows are matched against the CARLOS seed); a login
  or credential table (`ADAPTIVE_LOGIN_TABLES`, `CREDENTIAL_TABLES`); a
  primary or unique key; a generated column; a column naming ids of a table
  whose rows the import does not carry; a column a CARLOS forward migration
  added (no OSCAR line has it).

A column gets neither ruling when the map fills it, or when the map already
reads the dump's column of that name under another name, or drops it. Both keys are
additions an earlier carlos-ctl's loader passes over, so the manifest still
loads in a release before 1.4.0, which archives these columns as before.
`test_manifest_integrity.py`
(`TestAdaptiveAndHeldColumns`) checks the shipped lists against the CARLOS
columns and the overlays.

### The schema-patch block

With `--ctl-src`, the generator also rewrites a second block in
`o19_preflight.py`, between `BEGIN GENERATED SCHEMA PATCHES` and its end
marker: the dated `update-YYYY-MM-DD*.sql` scripts and, for each, the tables
and columns it left standing. What a script left standing is read in
statement order, so a script that drops a table no earlier script created
and creates it again (`update-2011-04-01.sql` and `DemographicContact`) left
the new one, and one that creates and then drops it left nothing. A script
that drops a table an earlier script left and creates it again
(`update-2011-03-14.sql` and `EyeformConsultationReport`) re-creates it: the
table stays the earlier script's, since a database that skipped the
re-creation has it too, and the re-creation is marked only by the columns
the earlier definition lacked. The CLI's `source-fingerprint`
finding matches a dump against it to report the dump's OSCAR line and patch
level. The finding is informational and changes nothing in the run. The
scripts come from the O19 checkout (`oscar`) and from CARLOS's frozen legacy set,
`database/mysql/updates/`, dated before `CARLOS_LEGACY_PATCHES_FROM`
(`later`: what stable lines and Open-O added after OSCAR 19 forked). A `later`
script is never credited with an object an OSCAR 19 install creates itself,
and a script whose objects all sit on tables only one province's install
scripts create (the dated scripts left out, since every province's sources
carry them) is tagged with that province, so the other province's dumps do
not report it missing. A script with objects on such tables and on tables
every clinic can have is marked by the latter alone. A
carlos-ctl checkout older than the block has no markers: the generator notes
that and leaves it alone rather than failing. CI's
`scripts/ci/prepare-cli-manifest-test-copy.py` refreshes only the data block,
so a carlos-ctl release carries the patch list it was committed with;
regenerate with `--ctl-src` and commit the block in carlos-ctl when the O19
pin or the legacy set changes.

## Verifying the DDL parse

`generate_manifests.py` reads the SQL with a hand-written DDL reader
(`walk_ddl` + `Schema`). That reader decides which columns exist, so it
decides what `carlos-ctl import-o19` copies, archives or leaves behind: a
column it silently misses is a column the import silently drops. Rather than
trust it, ask MariaDB.

```bash
python3 scripts/migration/o19/verify_ddl_parse.py --oscar-src /tmp/oscar19 \
    --mysql-arg=--socket=/run/mysqld/mysqld.sock --mysql-arg=-uroot
```

Every CREATE TABLE is replayed into a scratch schema under a probe name and
every ALTER TABLE against a probe built from the model's state at that point;
the resulting columns and primary key, read back from `information_schema`,
are compared with what the generator concluded from the same statement. Exit
0 means they agree everywhere they could be compared. The scratch schema
(`--db`, default `carlos_ddl_verify`) is **dropped and recreated on every
run** — point it at a throwaway server, never at a clinic's.

Statements a modern server refuses outright (a 2006 definition such as
`AUTO_INCREMENT` with no key, or an ALTER whose anchor column the model does
not carry) are reported as "not comparable" rather than as disagreements.

A probe table the script itself fails to build is counted and reported
separately, and it exits 1. That is a hole in the oracle rather than in the
generator, and it is not benign: the statements it hides are the widest
tables in the schema, which are the clinical encounter forms. It was one
before — a `varchar(191)` probe hit MariaDB's 65535-byte row cap at 86
columns and InnoDB's 1017-column cap above that, so 649 statements were
filed as "server refused" and the run still printed OK.

Run it after any change to the reader. It found three defects on its first
pass — a primary key recorded in the clause's spelling rather than the
column's, `ADD COLUMN ... AFTER x` appending instead of positioning, and
`CHANGE` matching a column name case-sensitively — each now also pinned by a
database-free unit test in `test_generator.py::TestTheDdlParser`.

**Why not an off-the-shelf SQL parser?** Measured on this corpus, not
assumed. sqlglot 30.18.0 (MySQL dialect) silently degrades 7 CREATE TABLE and
7 ALTER TABLE statements to opaque nodes carrying no column list — among them
`facility`, `custom_filter*`, `tickler_*` and `bed_check_time` — which would
drop those tables from the manifest with no error. simple-ddl-parser reads
those but returns a grouped result rather than an ordered statement stream,
and document order is load-bearing here (a file that DROPs then CREATEs the
same table must not be applied phase-ordered). sqlparse builds no DDL model
at all. The reader stays; this script is what makes it checkable, and is also
how you would prove a future library good enough to replace it.

## Verifying the ETL's SQL semantics

The subprocess boundary has a separate check against a disposable local
MariaDB server (root socket access, no password):

```bash
python3 scripts/migration/o19/verify_client_transport.py \
    --socket=/tmp/disposable-mariadb.sock
```

It refuses an existing `o19_import` schema/account, creates its own and
removes them afterwards. It checks carriage-return preservation, refusal
of local commands embedded in a dump, SQL failures despite inherited
`force`, ordinary dump syntax, and oversized binary CSV export with a
successful retry. Controls reproduce the previous failures with synthetic
data only. The packet-limit check temporarily changes the server's global
`max_allowed_packet`; use an isolated server, never a clinic's.

`o19etl.merge_statement` is an anti-join that reads the table it inserts into,
so whether the `NOT EXISTS` sees rows the same statement just added is an
engine question the unit tests cannot answer — they assert on generated SQL
text. It matters: if it did see them, a clinic table holding two rows on one
natural key would silently lose one.

```bash
python3 scripts/migration/o19/verify_sql_semantics.py \
    --mysql-arg=--socket=/run/mysqld/mysqld.sock --mysql-arg=-uroot
```

Builds the real tables, runs the real generated statements over four
seed/staging shapes, and asserts on rows: the CARLOS seed keeps its row, the
clinic's twins are preserved rather than deduplicated, every source id gets an
id-map entry (a source id with no entry is a dangling child foreign key), and
the "overridden" figure the operator's report carries adds up against what
actually landed. Scratch schemas are dropped and recreated on every run —
throwaway server only.

Answer on MariaDB 10.11.14 (2026-09-04): the anti-join does **not** see
same-statement inserts, and the id map's twin pairing holds in all four
shapes. Removing the surplus-twin fallback from `idmap_statements` breaks
three of them, which is what makes the check worth keeping.

The same script also pins the per-row charset repair, which turns on what
MySQL means by `latin1` — and MySQL's latin1 is **CP1252**, not ISO-8859-1.
Every mojibake a MySQL-based OSCAR 19 can produce is repaired, and correct
text is never altered, which is the property that actually matters: the text
in question is patient names. Mind the trap this check itself fell into —
building the sample mojibake with Python's ISO-8859-1 rather than CP1252
produces inputs no MySQL could hold and three false failures.

It also pins the digest against `max_allowed_packet`. `CONCAT` returns NULL
(warning 1301, no error) when its result would exceed that setting, and the
format-1 digest concatenated a document's whole HEX rendering: under the
clinic's stock 16M an 8.4 MB document was filed as a NULL, two different
documents hashed alike, and one table digested differently under 16M and 1G.
Format 2 hashed every TEXT/BLOB value on its own first, joined the row with
NULL-propagating `CONCAT`, and counted rows whose hash is NULL in a fourth
lane. Running the same check on MariaDB 11.8 (the server Ubuntu 26.04
ships) found the next layer: there `HEX()` is bounded by
`max_allowed_packet` as well (NULL with warning 1301; 10.11 did not do
this), and format 2's `IFNULL` filed that NULL as a stored NULL — the
fourth lane stayed at zero and the table again digested differently under
16M and 1G. Format 3 hashes a large binary value as its raw bytes
(`SHA2(col, 256)` with `LENGTH(col)`; measured, SHA2 over the column and
CONVERT are not bounded, a 20 MB LONGBLOB and LONGTEXT both hash under
16M) and guards every contribution with `CASE WHEN col IS NULL` on the
column, so a rendering the server refuses propagates into the row hash and
is counted. The check moves the global between 16M and 1G, requires the
same answer with nothing unhashed, requires the format-1 rendering to
disagree with itself, requires a deliberately broken join to be counted,
and — on a server that bounds `HEX()` — requires the format-2 spelling to
land its refused rows in the fourth lane rather than agree.

It also settles the capacity of an `import_archived_` column. TEXT is 65535
**bytes**: a latin1 `text` holds 65535 characters, a utf8mb4 one as few as
16383, and an archived column that took the CARLOS table's utf8mb4 lost half
of a full accented TEXT — with a warning `sql_mode=''` turns into silence.
The ALTER now carries the staging column's own charset and collation; the
check copies a full 65535-character latin1 TEXT and the six CP1252-only
bytes through the real plan/ALTER/copy path, asserts byte-identity and P7's
agreement, and re-runs the copy with the clause stripped to show the
truncation it guards against.

## Preserve medication doses during source export

**Package prerequisite.** carlos-ctl 1.3.6 rejects the supplemented dump during
staging. Its format 3 digests can also match a rounded stock dump. Use the procedure below
only with a released source preflight and destination importer that support the precision
supplement and digest format 4. Keep the original source available for re-export.
The matching package release and installed transfer rehearsal are tracked in
[#6420](https://github.com/carlos-emr/carlos/issues/6420).

MariaDB can print only six significant digits when dumping an OSCAR19 `FLOAT`. A dose
stored as the nearest float to one-third can therefore restore as a different number.
Once only the rounded dump remains, the original dose cannot be recovered by formatting it.

Use a quiescent source and the same database identity for the dump, the precision supplement
and the source digests. The supplement reads the original `drugs`, `favorites` and
`DrugDispensingMapping` rows. Its SQL belongs inside the dump for the throwaway staging
restore. Keep the database and report files private. The source-side tool ships in
`/usr/share/carlos-emr/o19-manifest/export-medication-floats.py` and runs with Python 3.4 or later.

The following example uses the local socket and an OSCAR19 database named `oscar`.
Retain any view exclusion or version-specific flags identified by the source assessment.
Stop all source writers before running the commands and keep them stopped until the format 4
digests have been generated.

```bash
set -euo pipefail
umask 077
mysqldump --single-transaction --quick --skip-triggers oscar |
  python3 /usr/share/carlos-emr/o19-manifest/export-medication-floats.py --complete-dump --db oscar |
  gzip > o19.sql.gz.partial
mv o19.sql.gz.partial o19.sql.gz
```

Use the matching standalone carlos-ctl preflight with `--digests o19-digests.json` and
pass the resulting file with the dump to `import-o19`. See the
[preflight command in the import runbook](../../../docs/o19-import-deb.md#1-assess-the-clinic-first-before-any-backup-is-shipped). A legacy format 3 report can match even after this
kind of dose rounding. Re-export from the original source when the receiving verifier
reports a medication-table difference. [carlos-ctl transfer verification](https://github.com/carlos-emr/carlos-ctl/pull/32)

## Building the rehearsal fixture

`build-o19-fixture.sh` embeds the exact medication `FLOAT` supplement (`export-medication-floats.py`)
and checks before creating the bundle that a compatible `carlos-ctl` importer (digest format 4 and
the medication `FLOAT` supplement, tracked in [#6420](https://github.com/carlos-emr/carlos/issues/6420))
is available in `/usr/lib/carlos-ctl`, `CARLOS_CTL_SRC`, or `--carlos-ctl-dir`. The compatibility
check stops before creating a dump whenever the importer lacks this support.

```bash
scripts/migration/o19/build-o19-fixture.sh \
    --oscar-src /tmp/oscar19 --out /tmp/o19-inputs \
    --province on \
    --mysql-cmd mariadb --mysql-arg -uroot --mysql-password-file /root/.o19pw
```

`--province on|bc` (default `on`) picks which OSCAR 19 install to build,
exactly as OSCAR's own `createdatabase_<p>.sh` does: the `_on` or `_bc`
init/data pair, OLIS for Ontario only (it is the Ontario lab network, and
`--with-olis` is refused for BC), and for BC the extra
`rourke2009_from_oscarinit_bc.sql`. The provincial clinical rows follow —
`clinical-on.sql` (OHIP claims) or `clinical-bc.sql` (MSP claims and
their service lines, a WorkSafeBC report, a BCAR form, a clinic-added MSP
visit type, and a Rourke 2009 record whose BC-only columns hold answers).
Neither province's billing tables exist in the other's database, so that
file is the one that cannot be shared. **The fixture's province must
match the CARLOS host it is imported into** — the import asserts the
manifest profile against the host's province before P0.

The clinic-example properties deliberately set `ldap.enabled=true`, which
is a preflight BLOCKER with no `--accept` (CARLOS has no LDAP
authentication, so staff could not log in after cutover). That is the
point — it exercises B5 — but it also means a rehearsal that passes
`--properties` gets a `no-go` until you do what a real clinic would do
and remediate it first: drop the three `ldap.*` lines from your copy of
`oscar.properties`, then re-run.

The password never goes on the command line (`-pSECRET` is refused): use
`--mysql-password-file` (exported as `MYSQL_PWD` for the client), a client
defaults file (`--mysql-arg --defaults-extra-file=FILE`), or a pre-set
`MYSQL_PWD`.

Creates a **latin1** `o19_fixture` database (init scripts in
`createdatabase_generic.sh` order, then the vendored `release/demo.sql` demo
dataset, the fixture document rows, `demo-data/roles.sql` — the synthetic
role/privilege and legacy-data cases the roles post-step reconciles — and
`demo-data/clinical.sql`, which adds the encounter notes, appointments,
ticklers and consultations the vendored dataset does not carry, together
with accented text in both the correctly-encoded and the deliberately
double-encoded form so the charset scan, the per-row repair and the
`charset-repair` sign-off are actually exercised, plus the province's own
`demo-data/clinical-<province>.sql`) and emits the
three turnkey inputs. The dump is `o19-fixture.sql.gz`, the documents
archive is `o19-documents.tar.gz`, and the synthetic clinic example is
`oscar.properties`. The documents archive carries the stock letter
eForm's `eform/images/editControl.js` from the same OSCAR 19 checkout.
The standalone `fixtures/documents/make-documents-tar.sh <output-dir>`
command generates the five original synthetic document and image files.
To include the stock editor when running the helper directly, pass
`<oscar-src>/src/main/webapp/share/javascript/eforms/editControl.js`
as the second argument.
The fixture still includes an orphan file and a chart row for
`demo_missing_scan.pdf` whose attachment is deliberately absent.

On a disposable CARLOS install for the fixture's province, pack the
inputs with [make-o19-bundle.sh](fixtures/documents/make-o19-bundle.sh)
after dropping the LDAP settings from the copy of `oscar.properties`
being packed. Run `carlos-ctl o19-preflight --bundle` with the bundle and
its SHA-256. In `/var/lib/carlos-emr/o19-import/preflight.json`, check
that `required_accepts` includes `missing-source-documents` and the
findings have neither `B5-ldap` nor `source-document-problems`. The
private `preflight-documents-details.txt` should list
`demo_missing_scan.pdf` as the single attachment needing a decision.

`--with-olis` additionally loads `olis/olisinit.sql` to exercise the
OLIS-dropped path. `--with-updates` applies the O19 `updates/*.sql` patch
history best-effort before the demo data (real dumps carry ~280 privilege
rows those patches add; 2006-era patches routinely fail on a modern server,
each failure is named with its diagnostic, and a failed file may have applied
its earlier statements — a rehearsal input, not a clinic). Note that
`update-2008-04-07.sql` recreates `secUserRole`: the stock assignments are
renumbered and every one becomes `activeyn = 1`, so the roles.sql cases
are the only NULL-activeyn rows left; the builder asserts the anchors the
rehearsal depends on (the seed clinician's two roles, a Facility, a
clinic row) after the replay.
