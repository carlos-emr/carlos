<!-- SPDX-License-Identifier: AGPL-3.0-only -->
<!-- Copyright (C) 2026 CARLOS Contributors -->
# CARLOS EMR test fixture: one OSCAR 15 site's schema

This directory holds the schema of one clinic's OSCAR 15 database: every table, column, index and
foreign key that the clinic's schema export lists. It holds no rows. carlos-ctl 1.4.0's
adaptive-column rule, its source fingerprint and its adaptation ledger were built and checked
against this schema.

`reproduce.py` rebuilds the schema as an empty MariaDB database. It then runs carlos-ctl's checks
over that database in both of the modes a migration uses. `expected/` holds what carlos-ctl 1.5.5
reported with this repository's manifests, so another person or agent can repeat the run and
compare.

| File | What it is |
|---|---|
| `columns.tsv` | One row per column: `TABLE_NAME`, `COLUMN_NAME`, `COLUMN_TYPE`, `IS_NULLABLE`, `COLUMN_KEY`, `COLUMN_DEFAULT`, `EXTRA` |
| `indexes.tsv` | One row per index column: `TABLE_NAME`, `INDEX_NAME`, `COLUMN_NAME`, `NON_UNIQUE`, `SEQ_IN_INDEX`, `INDEX_TYPE` |
| `foreign_keys.tsv` | One row per foreign-key column: `TABLE_NAME`, `COLUMN_NAME`, `CONSTRAINT_NAME`, `REFERENCED_TABLE_NAME`, `REFERENCED_COLUMN_NAME` |
| `reproduce.py` | Rebuilds the schema, runs the checks, and compares the results with `expected/` |
| `expected/` | The recorded outputs; see [What the run reports](#what-the-run-reports) |

## Where it came from

A CARLOS maintainer supplied the export for one site's migration. The site is not named here, on
purpose. The export is an Excel workbook, `Database_Schema.xlsx`: 416,937 bytes, SHA-256
`af2693a1f8ca6c036b92d25edaca2c8030130c0049b5c8a9c78dc884989ce2a5`. Its sheet headers are
`information_schema`'s own column names. The workbook is not committed; the three TSV files carry
every cell of it.

| Sheet | Rows (header excluded) | Written to |
|---|---:|---|
| `Columns` | 15,899 columns in 524 tables | `columns.tsv` |
| `Indexes` | 986 | `indexes.tsv` |
| `Foreign Key Relationships` | 32 | `foreign_keys.tsv` |

The export's types include 27 `enum` columns and no `zerofill` column. The most common types are
`varchar` (6,942), `tinyint` (4,652), `char` (1,285), `int` (1,132) and `date` (781).

The conversion is mechanical:

- **Files:** each sheet became one UTF-8 file with LF line endings. The header and row order are
  the same as the sheet's.
- **Escapes:** fields use the escapes of MariaDB's tab-separated batch output (`\\`, `\t`, `\n`,
  `\r`), and `\N` is NULL. No cell needed an escape.
- **Empty cells:** an empty `COLUMN_DEFAULT` is `\N`. An empty `COLUMN_KEY` or `EXTRA` is an empty
  field.
- **Defaults:** they are written unquoted, as MySQL and MariaDB before 10.2.7 report them. A
  workbook cell cannot tell an empty string from NULL, so `\N` stands for both: there is no
  default, the default is NULL, or the default is `''`.
- **Numbers:** Excel stores numbers as floats. Every one was integral: 302 defaults and every
  `NON_UNIQUE` and `SEQ_IN_INDEX`. Each is written as an integer.
- **Dates and times:** the workbook stores 31 defaults as dates or times. They are written as
  `YYYY-MM-DD HH:MM:SS` (24) or `HH:MM:SS` (7). So a `date` column's default reads
  `2001-01-01 00:00:00`, and two `facility_message` defaults read `1900-01-02 00:00:00`. The
  workbook does not keep the server's own spelling of these. Nothing here reads a default.

## What it contains, and what it does not

These are names and declarations only. No table data, no patient, provider or clinic values, and
no credentials. The 42 distinct non-NULL defaults were read one by one. Each is a stock OSCAR
value, such as `0`, `CURRENT_TIMESTAMP`, `N/A`, `#cccccc`, `MDS` or `R0000001`. None identifies
the site or a person. Some column names describe credential storage (`security.oneIdKey`,
`ProviderPreference.eRxPassword`, `Facility.integratorPassword`). The export names those columns
and carries no value for them.

## Reproducing the run

You need the following:

- A MariaDB server reachable over a local socket. The recorded run used MariaDB 11.8.8.
- Python 3. The recorded run used 3.13.
- A carlos-ctl tree. The recorded outputs use the pinned CLI at `5981350` with the
  standalone preflight exported from the manifests at the time. The current check uses the
  CLI pinned in `debian/carlos-ctl.pin` and the current manifests.

The script imports nothing from outside the standard library and carlos-ctl.

```bash
# start a server if none is running; the script creates its own scratch database
# (carlos_oscar15_site_<random>) and drops only that one
service mariadb start

python3 scripts/ci/carlos_ctl_pin.py /tmp/carlos-ctl
python3 scripts/ci/prepare-cli-manifest-test-copy.py /tmp/carlos-ctl /tmp/ctl-current .

python3 scripts/migration/o19/fixtures/oscar15-site/reproduce.py \
    --carlos-ctl /tmp/ctl-current --check
```

### Steps

1. Load the schema. The script checks every declaration in `columns.tsv` against a strict grammar
   of the types this export uses, writes `schema.sql`, creates a new scratch database and loads
   the schema into it through the `mariadb` client.
2. Run source mode. This is the standalone `carlos_ctl/o19_preflight.py` that a clinic runs on its
   own OSCAR server. It runs as `python3 -I <ctl>/carlos_ctl/o19_preflight.py --db …`.
3. Run import mode in the same process. This is the check that `carlos-ctl import-o19 --dry-run`
   runs at P2, with `CARLOS_CTL_O19_MANIFEST_DIR` set to this repository's
   `debian/assets/o19-manifest`.
4. Build the adaptation ledger from the copy's columns. P2 writes the same ledger as
   `adaptation-ledger.txt` and `adaptation-ledger.json`.
5. Drop the scratch database it created (`--keep` keeps it), then compare five outputs byte for
   byte with `expected/`.

   - `adaptation-ledger.txt`
   - `adaptation-ledger.json`
   - `source-fingerprint.json`
   - `preflight-source.findings.txt` and `preflight-import.findings.txt`: one
     `severity id | title` line per finding.

### Exit status and options

`--check` prints a diff and exits 1 on any difference. When every output matches it prints
`check: every compared output matches expected/` and exits 0. A run that cannot drop its scratch
database says so and exits 2. A source-mode tool error (exit 3) or a missing source-mode report
stops the run before any comparison.

Every run leaves its files in the run directory that it names: the DDL, both reports as JSON, and
the source-mode report as a clinic reads it. It first removes any of those files that an earlier
run left in the same `--out`. Before that, it takes an advisory lock (`flock`) on its run directory
and holds it until it ends, so a second run given the same `--out` stops at once, before it removes
or writes anything there. Without `--out`, every run gets a new directory.

The client options are `--socket`, `--user` (default `root`) and `--mysql-arg`, which repeats. For
example, `--mysql-arg=--defaults-extra-file=/path/to/client.cnf` connects with a password; an
option-file argument is passed first, where the client reads it. A password on the command line
(`-pSECRET`, `--password=SECRET`) or a prompt for one (`-p`, `--password`) is refused before any
client starts, as the standalone preflight refuses it. Other options are
`--province on|bc` (default `on`), `--database`, which names the scratch database and must not
exist yet, and `--out`, which must be outside this directory. Use `--write-expected` only after a
deliberate change to the manifests or to carlos-ctl. It replaces `expected/` as one set, with the
run directory written as `<run directory>`; review that diff before you commit it.

While a run reads or replaces `expected/`, it holds an advisory lock (`flock`) on this directory.
`--check` holds it shared, so checks run side by side and wait while a set is being swapped in.
`--write-expected` holds it alone and stops at once if another run holds it in either mode. The
lock is not a file: the kernel releases it when the run ends, however it ends, so a killed run
leaves nothing to remove by hand. A `--write-expected` stopped part way can leave a partial staged
set (`.expected.` and 16 hex digits) or the set it was replacing (that name and `.old`) in this
directory. The next `--write-expected` first puts that set back if `expected/` is missing, then
removes the rest, and prints what it did. It moves or removes nothing else, so a copy you name
`.expected.bak` stays. If more than one set was left aside and `expected/` is missing, it touches
nothing and names them, for you to move the right one back. `--check` reports a missing
`expected/` and names any set left aside.

### Assumptions

The export cannot supply everything a CREATE TABLE needs, so `reproduce.py` makes these
assumptions:

- **Character set latin1.** It is OSCAR 15's default, and the export names none. It is also the
  cautious reading for the capacity rule. That rule counts a TEXT column in a character set other
  than utf8 or utf8mb4 at four utf8mb4 bytes for each byte it stores.
- **MyISAM.** This keeps the widest form tables under InnoDB's row-size limit. No compared check
  reads the engine of an empty table.
- **Declarations as exported.** Each `COLUMN_TYPE` goes into the CREATE TABLE as the export
  spells it, and only after it matches the script's grammar of the types this export uses
  (`COLUMN_TYPE_RE`); one that does not stops the run before the server is touched.
- **Keys and nullability.** Each table keeps its column order, `NOT NULL`, `AUTO_INCREMENT` and
  primary key, in the export's `SEQ_IN_INDEX` order. A table without a `PRIMARY` index row takes
  its `COLUMN_KEY = 'PRI'` columns instead. An `AUTO_INCREMENT` column outside the primary key
  gets a plain key.
- **No secondary indexes or foreign keys.** The export gives no prefix lengths. The two checks
  that are run read table and column names and declarations; neither reads an index.
- **No rows.** The checks that read values belong to the import's later steps: overlength
  values, charset repairs and numeric coercion. A dry run reaches them over a staged dump. This
  copy has nothing to stage.

## What the run reports

The figures below come from carlos-ctl `5981350` with this repository's manifest
`o19map-14+37148f37`, province `on`. Both modes use the same table classifications.

### Ledger summary

`adaptation ledger: 524 table(s) (7 unknown to the manifest); columns: 11 adaptive, 7
needs-ruling, 0 archived, 20 dropped, 14 absent`

Tables: 89 archive, 344 copy, 27 drop, 40 merge, 17 reference, 7 unknown. Another 85 manifest
tables are not in this schema, so CARLOS's own empty or seeded tables stand in for them; none of
them is one whose rows P4 would clear instead.

### Adaptive columns (11 in 8 tables)

The OSCAR 19 map does not carry these columns, but CARLOS has each under the same name. CARLOS's
declaration takes every value the source declaration allows, unchanged: its type can hold each
one, it keeps a NULL wherever the source can hold one, and it is no date type whose zero date the
copy would store as NULL. So the import copies the column into CARLOS's instead of archiving it.
The ledger names the dated OSCAR script that each one came with.

| Column | Type |
|---|---|
| `HRMDocumentSubClass.sendingFacilityId` | `varchar(50)` |
| `indicatorTemplate.metricLabel` | `varchar(255)` |
| `indicatorTemplate.metricSetName` | `varchar(255)` |
| `preventions.snomedId` | `varchar(255)` |
| `provider.practitionerNoType` | `varchar(255)` |
| `providerArchive.practitionerNoType` | `varchar(255)` |
| `ProviderPreferenceAppointmentScreenEForm.eFormName` | `varchar(255)` |
| `surveyData.period` | `int(10)` |
| `surveyData.randomness` | `int(10)` |
| `surveyData.version` | `int(10)` |
| `view.providerNo` | `varchar(6)` |

### Columns needing a ruling (7)

CARLOS has a column of the same name but does not fill it from these. Each is kept as
`import_archived_<column>`. These are also the seven columns of `B2-unknown-columns`.

| Column | Reason |
|---|---|
| `HRMCategory.sendingFacilityId` | merge table |
| `ResourceStorage.reference_date` | a `datetime` can hold a zero date, which the copy would store as NULL in CARLOS's nullable `datetime` |
| `ResourceStorage.update_date` | the same |
| `lst_discharge_reason.id` | primary key |
| `security.delegateOneIdEmail` | login table |
| `security.oneIdEmail` | login table |
| `security.oneIdKey` | login table |

### Other columns

- **Dropped (20).** The ledger uses this label for source values preserved
  in `import_archived_<column>`.
  - `FaxClientLog` retains both original IDs. Both HRM link tables retain
    `hrmDocumentId`, and `HRMDocumentToDemographic` also retains `demographicNo`.
    The live columns accept signed 32-bit integers and use NULL for invalid data.
  - `DHIRSubmissionLog` retains `contentLocation` and the original `status`.
    The live status holds an interrupted acknowledgement as pending when
    OSCAR wrote an error with a bundle ID but no client request ID. Other
    statuses copy unchanged. The five CVC tables also have live destinations.
  - `Facility`: `allowSims`, `enableIntegratedReferrals`, `integratorEnabled`,
    `integratorPassword`, `integratorUrl`, `integratorUser`.
  - `ProviderPreference`: `encryptedMyOscarPassword`, `eRx_SSO_URL`, `eRxEnabled`,
    `eRxFacility`, `eRxPassword`, `eRxTrainingMode`, `eRxUsername`.
- **Absent (14).** These are mapped but missing from this schema; CARLOS's default applies.
  - `DemographicContact.programNo`
  - `DigitalSignature.ModuleType`
  - `formLabReq07`: `copy2clinician`, `copyAddress`, `copyFname`, `copyLname`, `fobt_CCC`,
    `fobt_nonCCC`, `psa_free`, `psa_insured`, `psa_total`, `psa_uninsured`. CARLOS keeps these
    order fields since `V1.0.59.101`.
  - `lst_orgcd.codeCsv`
  - `lst_orgcd.fullCode`

### Unknown tables (7)

These are kept whole in `o19_archive` and as `import_archived_<table>` once
`--accept unknown-as-archive` is given:

- `dxCodeTranslations`
- `formintakea`, `formintakeb`, `formintakec`
- `IntegratorFileLog`
- `log_archive`
- `SurveillanceData`

### Source fingerprint

The schema matches OSCAR's dated scripts through `update-2016-03-30.sql`. Against OSCAR's own
scripts it counts 295 present, 23 absent and 1 partial (`update-2016-08-30.sql`). A script that
touches only what British Columbia's install creates, such as `update-2008-02-21.sql`
(`formbcar2007`), is not counted against this Ontario run.

- **Absent before that level:** 13 scripts.
- **Present after it:** 5 scripts.
- **Later lines:** 11 scripts that only later lines (stable, Open-O) carry are present, from
  `update-2017-04-04.sql` to `update-2023-02-20.sql`. This is consistent with a site that took
  some later Open-O scripts.

The fingerprint is read from names only, and no import decision reads it.

### Findings and verdicts

Both modes return `no-go`, and each report's `exit_code` is 2.

**Blockers that come from the copy, not the site.** `facility-none-enabled`, `clinic-missing` and
`no-properties` come from an empty copy checked without `oscar.properties`. They say nothing about
the site: on its own server these checks read its `Facility` and `clinic` rows and the
`oscar.properties` it supplies.

**Blockers that describe the schema.** Import mode also reports `B2-unknown-columns` (4 tables).
It requires `--accept unknown-as-archive`, the run's only required acceptance.

**A blocker the copy cannot raise.** `B2-unknown-tables` counts only the unknown tables that hold
rows, so this empty copy does not raise it. On the site's server it will, for each of the seven
unknown tables that holds rows. The same `--accept unknown-as-archive` acknowledges it.

**Other findings.** Import mode adds `adaptive-columns` (info) and `columns-need-ruling`
(advisory). Source mode reports `column-checks-deferred` (advisory) instead, because it has no
CARLOS schema to compare against.

## Troubleshooting a failed check

**Only the ledger's second line differs (`manifest o19map-13+…`).** The manifests in
`debian/assets/o19-manifest` were regenerated after `expected/` was recorded. Read the rest of the
diff. If every other change is intended, record the run with `--write-expected` and commit it with
the manifest change, along with the manifest version named under "What the run reports".

**Everything differs, starting with the province.** `expected/` is Ontario. With `--province bc`
the manifest version, the provincial tables and the counts all differ.

**The import mode fails, or `o19ledger` cannot be imported.** The carlos-ctl tree is older than
1.4.0, or not the pinned commit. Check `git -C <ctl> log -1` against the pin.

**`source-fingerprint.json` or the source-mode findings differ, but the ledger does not.** The
standalone `o19_preflight.py` carries its own generated data block. That block can be older or
newer than this repository's manifests. Compare the `[manifest …]` header of the run's
`preflight-source.txt` with the ledger's. To test the pinned code with this tree's data, run
`scripts/ci/prepare-cli-manifest-test-copy.py <ctl> <copy> <this repository>`, as CI does, and
point `--carlos-ctl` at the copy.

**Quoted types read differently (`int` instead of `int(10)`).** The server is MySQL 8.0.19 or
later, which drops integer display widths from `COLUMN_TYPE`. Use MariaDB. The capacity rule
compares integers by size and sign, so the decisions stay the same, but the ledger's text changes.

**The load fails.** The run stops before any check. The run directory's `schema.sql` is exactly
what was sent. MyISAM must be available, because every table names it.

**`_database_mb` in the inventory differs.** That figure depends on the engine and the server, and
no compared output carries it.

**Converting the workbook again.** Apply [the rules above](#where-it-came-from). The result should
match these files byte for byte. Read the sheets in full mode: openpyxl's read-only mode drops
trailing empty cells.
