# Migrating a clinic from OSCAR 19 (experimental)

<!-- Nine lines on carried OAuth credentials, by José Martínez Ríos (#5395), are not under CC BY 4.0.
They keep the terms they came with: legal/relicensing/outside-authors-2026-12-24.md. -->

`carlos-ctl import-o19` imports an OSCAR 19 clinic backup into a **stock
initial deploy** of the CARLOS Debian package. The feature is
**(experimental)**: every migration's output should receive a technical
review — verification report, spot checks, UI smoke — before clinical use.

Design and rationale: `docs/oscar19-to-carlos-migration-plan.md`.
Development tooling (manifest generator, rehearsal fixtures):
`scripts/migration/o19/README.md`.

## Other OSCAR variants

With carlos-ctl 1.6.2 and map format 9, review [the OSCAR Pro layouts and archive checks](native-forms/import-validation.md#oscar-pro-differences) before transferring a clinic. Stage the physical Rourke 2009 base and all four page tables together. Review the dry run and source-only tables. Retain the original dump and **back up `o19_archive` separately**. The standard CARLOS backup omits that database. Test restoration of both copies before cleanup.

The importer preserves the complete original table for supported chart forms carrying `archived`. It sends only explicitly active visits to the chart. For growth records with `chart_type`, CDC plots stay in the archive to prevent a change of chart standard. Reconcile any unknown status, chart type, patient or page before proceeding.

## Clinic settings

Use the matching `carlos-ctl` package with schema format 9 support. After copying the OSCAR 19
facilities, the importer replaces four installation defaults in
`SystemPreferences`. Digital signatures, group notes and encounter time are
each enabled if any enabled facility used that feature. The drug interaction
warning level is the lowest level across enabled facilities, with invalid
levels treated as zero. Verification checks all four settings before cutover.
Review the imported values in the report with the clinic.

## eForm assets in subfolders

An imported form can use an image, stylesheet, script or JSON file in a
subfolder of `eform/images`. CARLOS opens the exact relative path when viewing
and printing a form. For example, `${oscar_image_path}clinic/visit.png` needs
`eform/images/clinic/visit.png`. A different `visit.png` in the top directory
or in another folder cannot fill in for it. The filename is a query value, so
`+` means a space and `%2B` means a literal plus. The folder in that query
does not set the base URL for relative links inside a stylesheet or script.
Check those dependencies separately in the browser and PDF.

For provider stamps, the PDF renderer recognizes a literal file or a
literal folder followed by the standard `consult_sig_` prefix, provider
number and `.png`. The filename may be in a separate variable joined with
`+` or `concat()`. The renderer also recognizes
`concat('consult_sig_', provider, '.png')` after a literal directory. The
provider number comes from the saved form. Write the folder in the
same string as the image address or as `consult_sig_`, with a plain `/`. A
folder in a string of its own, or with `%2F`, may not be found. If a script
computes a folder
at runtime, check the preview before sending. The renderer cannot infer
arbitrary JavaScript paths or search other folders for a substitute.

Older versions of `carlos-ctl`, including 1.5.2 and 1.5.3, may list these
references in `documents-details.txt` as needing a template edit. Check the
file against the backup, reopen a saved form and preview the PDF before
editing anything. The warning alone does not establish that the file was
present in the backup. Recover missing or empty files from the original
source. Keep editor documents such as `.rtl` and HTML files at the top level.
The subfolder reader requires a filesystem that supports secure directory
streams, uses up to 32 path components including the filename and does not
follow symbolic links. It refuses a folder or file name that starts with a
dot. This includes provider stamps. A nested stamp that
is a symbolic link, a directory or an empty file counts as missing. Restore
the actual image from the backup at the exact path the form uses.

## Phone and fax numbers

Verify the backup before copying data.
During the dry run, review the counts by field, fix and outcome. The report also
shows how many numbers have seven digits and the clinic's configured prefix.
Only add `--local-area-code NNN` to the import command if the clinic confirms that
one area code applies to those local numbers. The prefix is informational. Without
an explicit area code the importer moves those values out of the dialable fields.
Keep the same option on resume.

The importer runs the conversion after copying the clinic and before verifying
the result. Its verification compares original and converted values with the
archive. If interrupted, use the same import command with `--resume`. Check
**Administration → Phone numbers to review** before cutover. Restrict access to
the archive and its backups as you would to the charts themselves.

## Technician handoff checklist

Use the detailed steps below with a senior technician responsible for the
cutover. Record the source server, target server, province, installed
package version, backup snapshot identifier and the person approving each
`--accept` flag. Rehearse the complete import and rollback on a disposable
copy before scheduling the clinic's cutover.

| checkpoint | proceed only when |
|---|---|
| Source assessment | Run the [document mode survey](eform-corpus-soak-method.md#document-mode-survey) on the clinic's exported blank eForms. The clinic has reviewed screen and PDF differences and every requested acknowledgement. No no-go finding remains unresolved. |
| Final export | Source Tomcat and other database writers are stopped; dump, documents and fresh content digests describe that same frozen state. |
| Target preparation | Correct province, unused stock schema, service stopped, backup configured and a tested restore procedure available. |
| Import | Command exits 0 and `import-report.txt` records verification passed. On failure, keep the workspace and follow the named remedy; do not delete ledgers or add acceptance flags merely to get past an error. |
| Before clinical use | Senior technician reviews the reports, properties, access privileges, migrated charts and document readability; clinic approves cutover. |
| Cleanup | Post-import backup succeeds, review is complete, and the archive handoff is retained securely. |

Commands containing `<...>`, `PASSFILE` or `/path/to/...` require your own
values. Run target administration commands with `sudo` or from a root
shell. Source database commands need a database account able to read the
whole schema, and source file commands need access to the document tree.
Keep the old server stopped and its original data intact until cutover
and rollback decisions are complete.

**On the podman deployment** (`carlos-emr/carlos-podman`) the same two verbs
exist and run the SAME engine: that repository supplies a `Host`
(`carlos_ctl/o19runtime.py`) and loads the importer from the CARLOS tree it
pins, so the phase order, the ledger, the resume rules, the refusals and the
verification report are this code, not a second copy. What differs there —
where the workspace lives, how the client reaches a database with no
published port, who takes the snapshot — is documented in that repository's
README under "Migrating a clinic from OSCAR 19". This guide is the Debian
package's.

The importer snapshots the complete input set privately and binds its ordered
hashes, the ETL rules and the target physical schema to the run. Keep sufficient
disk for those snapshots. When assessment and the real run use the same verified
input bytes, the real run hard-links the private snapshots instead of making a
second full copy; it rechecks their digests before using them. Cleanup removes
the extracted inputs and immutable source snapshots after verified
preservation; backup excludes both sets of raw inputs while retaining the ledgers,
reports and preserved archive export. Package purge also removes nested source
properties copies under the existing credential-removal policy.
Resume uses the same source set; changing a component
or upgrading the ETL during a partial import requires restoring the pre-import
backup and starting again. `staging-diagnostics.txt` and `source-set.json` in the private
workspace support diagnosis without printing clinical values on the terminal.

Source encodings and accepted collation aliases are retained in staging. Data is
then copied into Flyway-created CARLOS columns, with the CARLOS indexes and
comparison rules. Warnings, numeric loss and stored-value mismatches are checked
before checkpoints; keyless tables are checked by content and multiplicity.
Final verification checks the physical schema and declared foreign keys, then
refreshes optimizer statistics. See [the collation and index policy](database-collation-policy.md)
for the reviewed column exceptions and the forward migrations for existing hosts.

### OSCAR Galaxy native form histories

The [native form migration and recovery checks](native-forms/import-validation.md)
apply to Rourke 2017, BC-AR 2020 and the optional Personal Invoice in Ontario
and BC. Use a matching importer that recognizes schema format 9. The
importer checks the six tables when present and blocks incomplete,
conflicting or changed histories. Retain any archive from an older import
and assess old and live records in isolation before recovery.

**Rourke 2009 in Ontario and BC.** Both profiles preserve blank flags
(SQL NULL), explicit zeros and original zero dates. Ontario keeps its
existing 1,227 columns.

The new BC destination combines the 813 columns of
the OSCAR 19 BC edition with the 1,227 columns of the later edition. The
two editions share 525 columns. Migration `V1.0.59.113` adds the 288 BC-only
flags to the standard CARLOS table, preserving their names. The resulting
1,515 columns can hold the answers of either edition. An existing visit
keeps SQL NULL for each newly added field. An import cannot reconstruct
answers that the source never stored.

An adopted narrower or locally changed table is left untouched. Check
the actual source and destination using the matching CLI dry run. A
column count alone cannot establish compatibility. Keep a complete
backup of the original, including blank answers and earlier versions.
If a saved form cannot be represented, resolve the reported difference
before copying. For a copy already begun with an older map, finish with
the original package pair or restore the pre-import snapshot and start
again.

### Beta8 package pair and a beta7 import already in progress

CARLOS `2026.08.0-beta8` pairs with `carlos-ctl` 1.3.3 and schema manifest
`o19map-8`. OSCAR 19's `DigitalSignature.demographicId=-1` is retained exactly;
an invisible generated column maps only that sentinel to SQL NULL for the
patient foreign key. New signatures still require a real patient. Preflight
blocks other invalid patient references and unknown signature module values;
P7 checks the original signature values independently of the ETL mapping.
P4 freezes a uniquely inferred patient and module from the staged OSCAR
references in an app-owned receipt, and P7 checks that receipt against staging.
For eForms, only saved source `signatureValue` and Rich Text `Letter` fields
can supply that reference; conflicting patients or modules leave the signature
unreadable.
Read access to an unassigned signature uses only that frozen decision; later
eForm submissions cannot assign its patient. A row without a unique source
owner remains preserved but unreadable until separately reconciled.

This pair changes both the manifest and the ETL contract. A beta7 import that
has already copied rows **cannot** resume after installation. Keep CARLOS
stopped, retain the tester's reports for diagnosis, restore the pre-import
database, documents and import-state snapshot (or reset the disposable
rehearsal host), install both beta8 packages, and run a new assessment and
full import against the frozen OSCAR export. Remove the rehearsal's manually
inserted placeholder files and target eForm edits before starting. Do not use
`--cleanup` to convert a partially copied import into a new one.

The document phase recognizes only three known stock eForm collisions:
`blank.rtl` and `editor_help.html` are seeded and yield to the OSCAR source;
the package-managed `editControl2.js` stays at the packaged version and the
source copy is kept in the private collision archive. Other collisions stop
with a named refusal. An exact `${oscar_image_path}/` marker is normalized
to `${oscar_image_path}` after copying the eForms. Static asset checks ignore
HTML comments and script bodies, but still check real references. A target
placeholder cannot satisfy a document row or clinic eForm asset that has no
file in the source tar. P7 repeats source membership and service-account
readability checks after a resumed run.

## 1. Assess the clinic first (before any backup is shipped)

Write the standalone assessment script on the CARLOS host (it carries the
installed `carlos-emr`'s import manifest, so the assessment and the import
agree on every ruling; write it again after upgrading `carlos-emr`), copy
that ONE file to the OSCAR 19 server and run it against the live database:

```bash
sudo carlos-ctl o19-preflight --write-standalone o19_preflight.py
scp o19_preflight.py o19-server:
ssh o19-server python3 o19_preflight.py --db oscar --province on \
    --mysql-cmd mysql --mysql-arg=-uroot --mysql-password-file /root/.o19pw \
    --properties /path/to/oscar.properties --json preflight.json \
    --digests o19-digests.json
```

Set `--province on` for Ontario or `--province bc` for British Columbia
on **every standalone assessment**, including the final digest refresh.
The standalone file defaults to Ontario; it cannot read the target host's
configuration. The source assessment and target package must use the same
province.

`--digests` takes a content digest of every table — a SHA-256 per row,
aggregated two independent ways, with values that can reach megabytes
(TEXT and BLOB columns) hashed on their own first, a BLOB as its raw
bytes, so the two servers' `max_allowed_packet` settings cannot change
the result, and with any row a server would not render counted rather
than compared — and writes it
(0600) alongside the report. The document carries a format number; the
importer refuses one taken with an older `o19_preflight.py` (re-run the
assessment with the shipped copy rather than comparing under different
rules). Ship that file in the bundle: it is what lets the CARLOS host
prove the dump, the transfer and the restore carried every **value**,
not merely the right number of rows. It costs one full scan of the
database (measured at roughly 200k rows/s, so about two minutes for a
20M-row clinic) and can be run outside the cutover window, as long as it
runs against the same data the dump is taken from.

A table the assessment cannot hash is deliberately left OUT of the
document's `tables` and recorded in its `errors` map, so the import
treats it as **unverified** rather than reporting a clean transfer for
the one table nobody could measure. The run says so on stderr, naming
each table and the server's reason — most of them are copy-class
clinical or billing tables that no `--verdict` check counts, so they
raise no blocker and the verdict stays `go`. Fix the access (or the
crashed table) and re-run `--digests` while still at the clinic: at P2
the alternative is `--accept no-content-digests` or a second trip.

Client options that start with `-` need the `--mysql-arg=VALUE` form. The
password goes through `--mysql-password-file` (handed to the client as
`MYSQL_PWD`) or a client defaults file
(`--mysql-arg=--defaults-extra-file=/root/.my.cnf`); a bare interactive
`-p` is refused because every check runs its own client process.

The account must hold **SELECT on the whole schema** (`-uroot`, or a
`GRANT SELECT ON oscar.*`). MySQL and MariaDB filter
`information_schema.TABLES` by privilege, so a table a table-scoped
account holds nothing on is not listed at all — and a table that is not
listed produces no finding, which reads exactly like a table that does
not exist. The assessment proves its own reach with `SHOW GRANTS FOR
CURRENT_USER()` and refuses (no-go, no `--accept`) when it cannot: the
dump is taken as root regardless, so the bundle would carry tables the
clinic never signed off on.

Exit 0 means go. Exit 1 requires the clinic's approval of the listed
`--accept` sign-offs before proceeding. Exit 2 means no-go until the
blocking conditions are resolved. Clinics using **LDAP authentication**
must provision local credentials first. The assessment also refuses a
host whose province lacks a profile rehearsed end to end. The package
supports Ontario and British Columbia and selects the host's configured
province. The report tells the clinic what migrates, what becomes
archive-only (OLIS preferences and code lists, form modules that were removed,
antenatal ONAR forms), and what must be decided before cutover.

**A `go` is not a clearance of everything.** Some of the import's P4
refusals cannot be evaluated from the clinic at all, because they
compare the clinic's values against the CARLOS **target** schema, which
is not there: `overlength_precheck_sql` ("N value(s) longer than the
target column — refusing to truncate") and `coercion_precheck_sql`
("non-numeric value(s) in a column CARLOS stores as a number"). Neither
has an `--accept`. The manifest carries column lists, not target widths,
so nothing on the clinic side can predict them. The report names what it
could not measure under **NOT MEASURED HERE**, immediately above the
bundling recipe; read that list before shipping. The realistic instance
is charset-driven: TEXT/BLOB capacity is BYTES, so a latin1 `text`
holding 65535 characters at the clinic becomes a utf8mb4 `text` holding
65535 bytes in CARLOS, and an identically-declared column has genuinely
narrowed for any accented content — `casemgmt_note.note`, `eform_data`
and document descriptions are where a 20-year clinic accumulates long
pasted text. On the CARLOS host, `--dry-run` checks target column widths
against staging. When the column definitions establish that values fit,
as with stock OSCAR 19 `log.data`, the importer can skip the scan. When
measurement is needed on a large table with a declared, indexed, non-null
integer chunk key, it checks successive ID ranges. P4 still checks values
that depend on ID mappings created during the import.

## 2. Produce the three inputs on the OSCAR 19 server

During the cutover window, with Tomcat and all other database writers
stopped on the OSCAR 19 server, run the export as a Bash script with the
following failure settings. Work in a private directory: the dump,
documents and properties contain patient data or credentials. If any
command fails, stop and fix it before building or sending a bundle.

```bash
set -euo pipefail
umask 077
mkdir -p /srv/o19-export
chmod 700 /srv/o19-export
cd /srv/o19-export
mysqldump --single-transaction --quick --skip-triggers oscar \
    | gzip > o19.sql.gz
# Tomcat MUST already be stopped: OSCAR 19 tables are usually MyISAM, and
# --single-transaction gives a consistent snapshot only for transactional
# tables — against a live database it would produce a dump whose tables
# disagree with each other, which no check downstream can detect.
# --skip-triggers: mysqldump emits triggers by default and a trigger
# carries a DEFINER clause the schema-scoped restore account cannot set.
# VIEWS carry the same DEFINER clause and no flag strips it, so a schema
# holding any view needs --ignore-table=<db>.<view> for each one. The
# preflight lists them and prints the exact flags; the import migrates
# base tables only, so nothing is lost by leaving them out.
# one database, named as an argument: never --databases/--all-databases
# (the importer refuses a dump that names its own schema); on MySQL 5.6+
# add --set-gtid-purged=OFF
tar -C /var/lib/OscarDocument -czf o19-documents.tar.gz <context-dir>
# context-dir is the directory holding document/, eform/images/, ... —
# often oscar, oscar_mcmaster, or the database name
cp /path/to/oscar.properties .
# Always refresh the digests while the source is still frozen.
# The assessment uses exit 1 for acknowledgements, not a tool crash.
assessment_rc=0
python3 /path/to/o19_preflight.py --db oscar --mysql-cmd mysql \
    --province on --mysql-arg=-uroot --mysql-password-file /root/.o19pw \
    --properties oscar.properties --digests o19-digests.json \
    || assessment_rc=$?
if [ "$assessment_rc" -ne 0 ]; then
    echo "Assessment exit $assessment_rc: review its findings before bundling." >&2
    exit "$assessment_rc"
fi
gzip -t o19.sql.gz
tar -tzf o19-documents.tar.gz > /dev/null
```

For an assessment exit 1, obtain the clinic's approval and repeat the
assessment with exactly its approved `--accept` flags. Exit 2 is a no-go;
exit 3 is a tool failure. Never bundle after either. `pipefail` is required:
without it, `gzip` or `openssl` can succeed after the producer failed.

Bundle them (recommended single-file handoff, encrypted):

```bash
set -euo pipefail
umask 077
cd /srv/o19-export
tar -czf - o19.sql.gz o19-documents.tar.gz oscar.properties \
      o19-digests.json \
  | openssl enc -aes-256-cbc -pbkdf2 -iter 200000 -salt \
      -pass file:PASSFILE -out o19-bundle.tar.gz.enc
```

The root-only bundle above remains supported. Native OSCAR full backups may
also have nested context directories, multiple complementary EMR SQL dumps
(for example transactional and MyISAM parts), embedded documents and auxiliary
artifacts. Auxiliary `drugref`, `mysql` and `sys` dumps are retained outside the
EMR source set. Other artifacts are retained for the technical handoff. Links,
special files, absolute paths and traversal are refused.

Every SQL part must be a complete dump from the same stopped source. Identical
overlapping tables are restored once; conflicting definitions, data or relevant
session settings stop the import. Different dump orderings can be conservatively
reported as conflicts; resolve the source backup set rather than choosing a copy
arbitrarily. Incremental SQL replay is not supported. For separate files, repeat
`--dump FILE` for each SQL part. Repeat `--documents FILE` in full then incremental
restore order; the latest entry for a path wins. Deleted paths cannot be inferred
from an incremental archive and must be reconciled against the frozen source.

When roles or document ordering are ambiguous, include `o19-inputs.json` at any
level of the outer archive. Paths are relative to the outer archive root:

```json
{
  "format": 1,
  "dumps": ["backup/oscar.sql.gz", "backup/oscar-MyISAM.sql.gz"],
  "properties": "backup/oscar/oscar.properties",
  "documents": ["backup/documents-full.tar.gz", "backup/documents-incremental.tar.gz"],
  "digests": "backup/o19-digests.json"
}
```

`documents` and `digests` are optional. The importer never guesses the order of
multiple documents archives. Generic JSON artifacts are not mistaken for content
digests. Separately supplied content digests use `--o19-digests PATH`.
The outer bundle must be named `.tar`, `.tar.gz`, `.tar.enc` or `.tar.gz.enc`.

```bash
sha256sum o19-bundle.tar.gz.enc
```

Two different things are called a digest here, and only one of them
travels out of band:

* the **bundle SHA-256** — the `sha256sum` above, of the encrypted file.
  It proves the bundle arrived unaltered, so it must reach the CARLOS
  operator through a channel **separate** from the file itself (it is
  passed to the importer as `--bundle-sha256`).
* the **content digests** — `o19-digests.json`, per-table hashes of the
  clinic's data. They prove the dump carried every value, and they ride
  *inside* the bundle like the other inputs; sending them separately buys
  nothing, because they share the file's own channel either way.

Ship the bundle to the CARLOS host; send the password **and the bundle
SHA-256** through a separate channel. `openssl enc` provides
confidentiality only (no integrity check): that SHA-256, conveyed apart
from the file, is what proves the bundle arrived unaltered, and the
importer refuses to open a
bundle whose SHA-256 does not match.

## 3. Import on the CARLOS host

Prerequisites, all of them before the command below:

1. A **fresh install** of the carlos-emr package with the schema migrated
   (`carlos-ctl db-migrate`) and **never used clinically**. The importer
   verifies this mechanically and refuses anything else; there is no
   override, and the way back is
   `carlos-ctl destroy-data --confirm <server name>` followed by
   `carlos-ctl db-users` and `carlos-ctl db-migrate`.
2. **Do not log in to that deploy.** Verify it with `carlos-ctl check`.
   A successful login writes rows the sweep tolerates in the audit table
   only; anything else a session touches is a refusal.
3. **Stop the service**: `carlos-ctl stop`. A real run or a `--resume` is
   refused while `carlos-emr` is running *or starting* — its startup
   listener writes rows the row-parity gate rejects, and a live session
   could read a half-copied chart. The unit stays *enabled* after a stop,
   so the package also refuses to start it while an import is in progress:
   `carlos-emr.service` runs `/usr/lib/carlos-emr/carlos-emr-o19-guard`
   as an `ExecCondition=` on every start (a reboot, a colleague's
   `systemctl start`, an unattended upgrade's restart), `carlos-ctl start`
   / `restart` refuse with the same message on the terminal, and a package
   upgrade's postinst neither migrates the schema nor starts the service.
   The guard reads the run ledger; an import is "in progress" from the
   first phase after the staged assessment until P7 `verify` completes,
   and a corrupt ledger counts as in progress. Finish with `--resume` (or
   `--cleanup` for an abandoned dry run) and the next start proceeds.

   The guard can only see an import once its ledger exists, so it is not
   what keeps the package's own provisioning out. That is the
   database-ownership lock, `/var/lib/carlos-emr/.finish-install.lock`
   (the name predates the importer sharing it). `import-o19` takes it
   before it reads or writes its workspace and holds it until it exits:
   a real run, `--resume`, `--cleanup` and `--dry-run` all take it, and
   `o19-preflight` does not. `carlos-emr`'s and `carlos-emr-drugref`'s
   configure, `carlos-emr-provision.service` and `carlos-ctl finish-install`
   take the same lock *before* they check the guard. So an import started
   while one of them holds it is refused with nothing written; re-run it
   once that run has finished. A configure that finds an import holding
   the lock defers at once: `carlos-emr` does not touch the database,
   skips the steps serialized by the lock (`init-config`, the eForm render
   browser) and does not start the service, and `carlos-emr-drugref`
   fails its configure. Either one says to finish the import and then
   `dpkg-reconfigure` the package. A boot-time repair leaves the work for
   the next boot (carlos-ctl 1.1.2 and later; #3678).
4. **Configured backups.** The pre-import restic snapshot is the rollback
   point, and it now covers `/var/lib/carlos-emr/o19-import` as well as
   the database and the documents tree, so a restore rewinds the run's
   ledgers with the data they describe. Six things under it are
   deliberately excluded, and the list matters because a restore does not
   bring them back: `admin-credentials.txt*` (the break-glass note),
   `o19-derived-carlos.properties*` (the derived fragment, which carries
   the clinic's Teleplan/MCEDT/HCV/SMTP/PGP secrets in clear), `bundle/`
   and `bundle-assess/` (the clinic's whole source database as plaintext
   SQL and their documents tar), the clinic's own `oscar.properties`
   (inside the bundle today, but excluded by name at both depths, because
   the purge path shreds it by name), and `.lock`. The derived fragment
   is the one to notice: a rollback discards it. If the run had not yet applied it — that is, if you had
   not merged it into `carlos.properties` and run `carlos-ctl restart` —
   a re-run has to produce it again.
   A restore does not *delete* files added after the snapshot, so the
   discarded run's `etl-progress.json` is left beside
   the rewound `state.json`; the tool detects that pair and tells you to
   move the workspace aside before starting over (see the last section).
5. **Keep the bundle, its passfile and the bundle SHA-256** until
   `--cleanup`.
   Every `--resume` repeats the whole command with `--resume` appended,
   and re-reads the bundle.

Only one import may work in `/var/lib/carlos-emr/o19-import` at a time;
a second invocation is refused and names the pid of the one holding it.

```bash
sudo carlos-ctl import-o19 \
    --bundle /srv/migration/o19-bundle.tar.gz.enc \
    --bundle-sha256 <the SHA-256 the clinic conveyed separately> \
    --bundle-pass file:/srv/migration/passfile \
    --admin-user <break-glass-admin-name> \
    [--accept CLASS ...]        # the sign-offs preflight listed
```

`--admin-user` names the break-glass administrator created before the
seeded clinician is removed. It must be 1 to 30 letters or digits and
nothing else — the only user-name shape CARLOS's login accepts (a name
with `.`, `_`, `@` or `-` would be created and could never sign in); it
may not be the seeded `carlosdoc`; and it may not collide with a login
the dump already carries. The same rule is why the preflight and the P7
roles check list the clinic's own logins that fall outside it: OSCAR 19
never enforced it, and such an account imports intact but is refused at
the CARLOS login until it is renamed in Administration > Security.

The host needs, before the run: roughly 2.5 times the **uncompressed** dump
free on the server's data directory (staging restore, the copy into the
target and the archive schema) — the import asks the server for
`@@datadir` rather than assuming, because MariaDB on Ubuntu 26.04, the
platform this package ships against, uses `/var/lib/mariadb` and not the
older `/var/lib/mysql`, and twice the bundle plus twice the expanded documents tar
free on `/var/lib/carlos-emr`. That budget covers a run from start to
finish; a `--resume` asks only for what is still to be written, so a host
sized for the fresh run is not refused part-way through (the staging
restore, and once the copy is done the copy and the archive schema too,
are already on the volume, and a document tree P5 has restored is not
budgeted for a second time). MariaDB must be 10.5 or newer, because the
restore runs under a schema-scoped account that needs `BINLOG ADMIN`, and
the server must have no replicas attached: the import's binlog-off bulk copy
is not replica-safe, and a server with replicas is refused.

Findings that can proceed with the clinic's sign-off name an explicit
`--accept` class. The importer records the sign-off in the report.

| class | what it acknowledges |
|---|---|
| `archived-forms` | patient data in removed-module tables is preserved but has no UI |
| `unknown-as-archive` | tables and columns the manifest does not know are preserved whole, not migrated |
| `dropped-columns` | columns CARLOS has no home for held data (preserved as `import_archived_<column>`) |
| `charset-repair` | double-encoded text is repaired row by row during the copy |
| `keep-unrepairable-text` | preserve the complete original value where lossless repair leaves unresolved encoding |
| `appointment-status-codes` | the clinic gave a status code CARLOS adds (`f`, `h`) its own meaning, or uses a new code that matches a CARLOS code only when case is ignored; the clinic's row is carried and wins |
| `locked-notes` | staff who can read a patient's notes in CARLOS can also read notes OSCAR 19 protected with a password |
| `access-changes` | the clinic reviewed the visibility changes from disabling Programs and facility filtering and retiring provider-specific consent filtering |
| `review-consent` | the responsible reviewer approved the consent changes listed in `consent-review.tsv` |
| `latest-billing-generation` | use the highest ID for a repeated exact filename within one generation table after the clinic confirms it owns the surviving file |
| `olis-gone` | OLIS was in use, and searching OLIS stops at cutover. OLIS laboratory reports already in the charts are carried over and shown. OLIS preferences and code lists are only archived. An Ontario clinic can search OLIS again once it has set up the OLIS module of CARLOS, which is off by default, and holds the access that Ontario Health requires |
| `no-documents` | import without the documents tree (with `--skip-documents`) |
| `missing-source-documents` | attach source-unavailable PDF notices where chart files are absent from the source backup |
| `no-pre-backup` | no pre-import snapshot, or the backup unit failed |
| `unverified-bundle` | open a bundle whose SHA-256 was never conveyed |
| `carry-credentials` | live OAuth secrets and signing keys are copied verbatim |
| `content-transfer` | the restored staging schema does not match the content digests the clinic took before the dump |
| `no-content-digests` | the transfer's content could not be fully verified (usually: no content digests were shipped) |
| `content-migration` | a preserved copy, or a copied row's twin, holds the right number of rows but not the same values |

The standalone assessment can evaluate only nine of them (`archived-forms`,
`unknown-as-archive`, `olis-gone`, `dropped-columns`, `carry-credentials`,
`charset-repair`, `keep-unrepairable-text`, `appointment-status-codes` and
`locked-notes`). On the CARLOS host, `--dry-run` also checks staged document
references against the source tar.

**Locked notes.** The `B4-encrypted-notes` finding counts rows with
`casemgmt_note.locked = '1'`. The import preserves the note text, lock flag
and old password. CARLOS has no note-level password check. Use
`--accept locked-notes` only after the clinic agrees that everyone who can
read the patient's notes may read these notes after cutover. If no notes
are locked, enabling `casemgmt.note.password.enabled` alone produces an
advisory. If you replace the dump with `--resume --restage`, review the
replacement's locked notes and obtain fresh approval before accepting them.

Phases (state under `/var/lib/carlos-emr/o19-import/`): stock-deploy gate
→ pre-import backup → staged restore → preflight → data copy with
row-parity gate → documents restore with blocking reconciliation →
properties translation → verify. The backup runs before the staged
restore so the rollback point exists before any clinic-supplied SQL
executes. The restore itself runs as a throwaway database account whose
grants stop at the `o19_import` schema, with the client's `--one-database`
switch on, and a dump carrying `USE` / `CREATE DATABASE` statements (a
`mysqldump --databases` dump) is refused: the head of the stream is
checked before the client starts, and the rest is scanned as it is fed,
with the staging schema dropped on a hit. The account's grants and
`--one-database` limit SQL to staging. The client's `--binary-mode`
disables local commands such as `system` and `source`, which database
grants cannot restrict, and `--skip-force` stops on a SQL error even if a
local defaults file enables `force`. A rerun over existing
state requires `--resume` (a staged dump left behind by a dry run or an
assessment does not count); it is never continued implicitly. Once the
data copy has started, a resumed run re-checks the schema, replica and
disk gates — the disk gate for the remaining work only — but not the
emptiness sweep (the target is mid-import by
design) — the row-parity gate still verifies the outcome. `--restage`
drops and re-restores the staging schema and clears the recorded preflight
verdict with it.

Clinic-defined lookup lists, waiting-list criteria and similar merge-class
rows may receive new ids where a CARLOS seed already holds the old one;
their dependent rows are remapped through `o19_archive.<table>__idmap`, and
the report itemizes every table whose ids changed. Each merge table's live
rows are also snapshotted, before the merge inserts anything, into
`o19_archive.<table>__preseed` — afterwards a CARLOS seed row and a clinic
row the merge appended are both simply live rows, and the verification
needs to tell them apart. Nothing is dropped, whether the
manifest knows it or not. A table CARLOS has no home for — `archive`,
removed-module (`drop`), or a name the manifest has never seen — is
preserved twice: `o19_archive.<table>` and
`<emr-schema>.import_archived_<table>`. A column CARLOS has no home for —
curated as dropped, or added by a clinic's own fork — joins the live
table as `import_archived_<column>` with the source type, character
set and collation (a latin1 `text` holds 65535 characters; the same
column in the CARLOS table's utf8mb4 would hold as few as 16383) and
every row,
and is shadow-captured to `o19_archive` as well. Tables the manifest
classifies `reference` keep the CARLOS seed in the live table; the
clinic's rows go to `o19_archive.<table>`, where a locally curated code
can still be found. The verification counts all of it before it passes,
and then reads it. Every preserved copy must hold the same **values** as
staging (compared by content digest). Every copied row's twin in the live
schema must hold the value the copy actually wrote — rebuilt from the
copy's own expressions, so renames, curated expressions, the charset
repair, zero dates and enum fallbacks are expected exactly as the copy
applied them. Each merge table is read three ways against its pre-merge
snapshot: the CARLOS seed rows must still hold exactly what they held
(the merge's policy is that the seed WINS, which the row counts cannot
see — a merge that overwrote every seed row moves the same number of
rows), every appended clinic row must hold what the merge's own INSERT
produced (paired through the id map where the id moved), and every seed
row that beat a clinic row must carry that row's values in its
`import_archived_` columns. Any of these mismatches is a blocker cleared
only by `--accept content-migration`. A handful of tables are the
exception: a later step deliberately rewrites the rows the ETL wrote
(`security` gets the forced password reset, `secUserRole` its activated
assignments and canonical role names, `eform` its disabled forms,
`preventions` its folded types, `HRMDocument` its repointed report paths,
`secObjPrivilege` its normalized role names), so their twins no longer
hold the migrated value by design. The report names each as
`NOT CHECKED — <table>: <why>` rather than comparing it; their row sets
are still counted. The preflight sweeps the
archive-class, patient-data and removed-module tables, the last as an
advisory naming each one that holds rows.

What the import does with credentials: every clinic login keeps working
(legacy password hashes upgrade to bcrypt on first login) but **all users
get a forced password reset**; the seeded `carlosdoc` account is removed
after the break-glass administrator named by `--admin-user` is created
(credentials in `/var/lib/carlos-emr/o19-import/admin-credentials.txt`,
root-only).

Roles and privileges: CARLOS checks privileges exactly (no parent fallback)
and counts only active role assignments, so the import merges the clinic's
role matrix under CARLOS's seeded grants (CARLOS wins on the same
role/object, clinic rows append), gives clinic-custom roles that hold at
least one grant the CARLOS-era privileges of the closest stock role
(`--role-template 'Custom Role=doctor'` overrides the choice, repeatable,
case-insensitive; once the backfill has decided on it the mapping is
recorded and a `--resume` continues with it — a different one is refused;
before that a resume may add or correct the flag), activates
`activeyn`-NULL assignments of live accounts — except `admin` assignments,
which CARLOS deliberately treats as inactive when NULL: those stay dormant
and are listed — and creates the program membership and facility link
every **active** provider lacks. Exceptions the report states explicitly: a
custom role no stock role resembles (similarity below 0.3) gets **no**
CARLOS-era grants and is listed for manual grants in Administration; a
template that holds none of the CARLOS-era objects (every nurse- or
receptionist-class stock role — the seed grants them to doctor/admin only)
adds nothing; a provider with no active role gets a membership with the
least-privileged clinic role and is listed in `roles-details.txt`. The
`roles:` lines of the report say what was done; `privilege-diff.txt`
(root-only) itemises the clinic grants the CARLOS seed overrode, the seed
grants on the clinic's roles that the clinic's own matrix did not hold (a
removed grant comes back), the seed grants on the CARLOS roles this import
re-added to the clinic's catalogue (they granted nothing in O19 and are
live now on every assignment the clinic kept), the CARLOS-era grants the
backfill added to the clinic's custom roles from their templates, the
clinic grants on stock roles the seed does not hold (appended; those on
`_admin*` objects are named in the report),
and the grants on objects CARLOS no longer checks (not carried) — the six
ways the effective grant matrix differs from O19, with the middle two
being the categories where access is GAINED;
`roles-details.txt` names the providers whose assignments were activated
(provider = role), whose dormant admin rows were left alone, who received
the fallback membership, who hold an assignment to a re-added CARLOS-only
role, who hold no role, whose logins are expired, and whose user names
CARLOS's login refuses (letters and digits only). Prevention type codes
the importer knows (`Flu`, `VZ`, …) are
normalised to the Health Canada codes with an exact, case-sensitive match;
codes it cannot map stay as they are and are listed for review (they render
as unconfigured). The Rich Text Letter eForm is brought to 2026.3.0 from the
packaged scripts under `/usr/share/carlos-emr/schema/o19-fixups/` when the
clinic's row is the stock one (`form_name` `Rich Text Letter`, subject
starting `Rich Text Letter Generator`, as the database compares them); the
step re-reads the row afterwards and reports "modernised" only when it is,
otherwise it says what to apply by hand (an edited subject). A form that
was disabled stays disabled; a clinic with no stock row gets a new, enabled
Rich Text Letter. Retiring an eForm in OSCAR/CARLOS is a soft delete
(`status` 0), so a clinic that replaced its template legitimately holds a
retired `Rich Text Letter` row beside the live one: the retired row is left
retired and reported as an advisory, and only more than one ENABLED
addressable row is a P7 failure (that one is the v1 seed applied twice, and
disabling all but one clears it). The per-run files are retired with the same
`.completed-<timestamp>` suffix as `state.json` when the import is cleaned
up, so a later import in the same directory starts its own: `report.txt`,
`import-report.txt`, `import-report.json`, `etl-progress.json`,
`preflight.txt`, `preflight.json`, `adaptation-ledger.txt`,
`adaptation-ledger.json` (with any `.partial` copy of either left by a
P2 stopped while writing them), `o19-digests.json` (the run's own
0600 copy of the clinic's content digests — P2 measures the copy it took,
never the operator's file, and the ledger binds its sha256 so a resume
cannot substitute another), `content-transfer.json` (the P2 comparison of
those digests against the restored staging schema), the `*-details.txt`
files, `privilege-diff.txt`, `o19-archive-export/`,
`o19-derived-carlos.properties` and its dry-run twin
`o19-derived-carlos.properties.dry-run`. `admin-credentials.txt` is deliberately not among them; a
previous run's copy is set aside as `admin-credentials.txt.previous-<stamp>`
rather than overwritten.

On the CARLOS host the `carlos-emr` service must be stopped for the
whole import (`carlos-ctl stop`); a real run or `--resume` refuses while it
is active, because CARLOS's startup listener writes rows (program, site,
memberships) that the row-parity gate would then reject, and a session could
read a half-copied chart. Start it again only after the verified import and
the properties fragment have been applied. Until P7 `verify` has completed
the unit's `ExecCondition=` guard refuses every start, including the one
a reboot would otherwise perform (step 3 above).

Useful variants: `--dry-run` (stage + preflight + properties report only;
it still runs the P0 gates — a non-stock target is refused — and it is
refused over a workspace whose import is in progress, because it would
re-extract the bundle and rewrite the recorded inputs; its `--accept` flags
are not recorded — sign-offs persist only from a real run),
`--dump/--documents/--properties` instead of a bundle,
`--bundle-openssl-opt` for bundles encrypted by an older openssl
(`-md md5`, no `-pbkdf2`) — note that any `--bundle-openssl-opt` **replaces**
the default `-pbkdf2 -iter 200000` rather than adding to it, so pass the
creator's complete derivation options — `--skip-documents` with `--accept no-documents`,
`--accept unverified-bundle` to open a bundle whose SHA-256 was never
conveyed (a recorded sign-off, never a default), `--accept
carry-credentials` when the dump holds live OAuth consumer secrets or
signing keys (`ServiceClient`, `ServiceAccessToken`, `oscarKeys`, `publicKeys` rows are copied
verbatim and keep working against the migrated system — the preflight
reports it as blocker B9 and the ETL pre-checks refuse without the
sign-off; verify integration continuity before go-live), and
`--statement-timeout SECONDS` to bound every SQL statement of the import,
the staged restore's own client included (MariaDB `max_statement_time`; a
sparse or crafted dump cannot then hold one statement forever; 0, the
default, means no bound). `--bundle-cipher NAME` names the openssl cipher an
`.enc` bundle was made with (default `aes-256-cbc`), and `--province` may
only restate the host's configured province.

Unlike the assessment, `import-o19` has no verdict codes: it exits 0 when the
import completed and 1 on any refusal or failure.

`carlos-ctl o19-preflight` is the assessment-only form on the CARLOS host:
capacity checks, staged restore and the go/no-go report, with the exit
code as the verdict (0 go, 1 acknowledgements required, 2 no-go) and 3 for
any failure of the tool itself (an unreachable server, bad flags, a refused
dump, insufficient disk — never a verdict code); it records no verdict and
no sign-off, and refuses a workspace whose import is in progress.
`--province` may only restate the host's configured province: a value that
differs from `/etc/carlos-emr/carlos-emr.env` is refused before anything is
staged. The province selects the manifest profile the assessment reads —
which table is copied, which column is dropped, which rows count as
patient data were all decided against ONE province's CARLOS schema — and
a province the build carries no profile for is a no-go with no `--accept`.

Invoke it the same way as the import, minus the writing flags:

```bash
sudo carlos-ctl o19-preflight \
    --bundle /srv/migration/o19-bundle.tar.gz.enc \
    --bundle-sha256 <SHA-256> --bundle-pass file:/srv/migration/passfile
```

(or `--dump` plus `--properties` instead of a bundle). The host assessment
covers the nine standalone classes listed above. It also checks
`unverified-bundle` at bundle intake and can evaluate
`missing-source-documents` and `latest-billing-generation` against the
documents archive. Repeat any approved sign-offs on the real import.

`--fixups-dir` overrides where the packaged Rich Text Letter fixup
scripts are read from; it exists so the checked-out tree can be exercised
without installing the package, and a packaged host has no reason to pass
it.

`--dev-target` and `--mariadb-arg` exist for development databases only
(the devcontainer, where the database is a separate container reached over
TCP and carries the demo dataset): `--dev-target` needs `--mariadb-arg`,
and both are refused outright on a packaged host, where the stock-deploy
gate has no override.

## 4. After the import

1. **Properties**: review
   `/var/lib/carlos-emr/o19-import/o19-derived-carlos.properties` (0600;
   contains imported credentials — rotate/verify them), append the approved
   lines to `/etc/carlos-emr/carlos.properties`, then `carlos-ctl restart`.
   This step is deliberately never automatic. Read the `carlos-default`
   rows of the props section of `report.txt` alongside it: those are keys
   the clinic left on the stock OSCAR 19 value, which the import does not
   carry (CARLOS's own default wins) but where CARLOS's default says
   something *different* — consultation auto-include, lab display, the
   contacts UI. Each row names both values; restore any the clinic wants
   by adding the key to `/etc/carlos-emr/carlos.properties` yourself.

   Check the [clinical startup counts](#check-for-exceptions-before-cutover)
   after the restart. They identify any lab links or registry requests that
   need attention before clinical use.

   **Confirm the clinic’s site-access policy before clinical use.** An active
   `multisites` entry in OSCAR’s `oscar.properties` appears in the reviewed
   fragment for Ontario and BC. When OSCAR used `on`, `yes` or `true`
   (case-insensitive), check that the effective `multisites` value in
   `/etc/carlos-emr/carlos.properties` also enables the mode, unless the clinic
   has approved a change. A commented or absent key leaves CARLOS’s configured
   value in place. Older OSCAR Ontario billing screens could filter by site
   even with multisite mode off. If the clinic relied on that behavior, confirm
   its intended billing access with the clinic before opening CARLOS to staff.
   After the restart, use a site-restricted account to verify that it can see
   its assigned site and cannot see a different site.

   **Previously completed imports.** Earlier properties reports listed an
   explicit `multisites` entry as `unknown` and omitted it from the fragment.
   `--resume` keeps a completed properties phase’s existing fragment. Compare
   the original OSCAR setting with the deployed CARLOS setting, apply the
   clinic-approved value and restart if it changed. This configuration
   check can be completed on the existing import. CARLOS seeds the admin
   `_site_access_privacy` grant in both provinces, and a single-site clinic
   can also have site records.

   **CDL lab reports from an Open-O or later OSCAR build.** Such a build can
   have stored CDL reports without a date. The migration that dates them ran
   on the empty tables before the import. If the clinic has undated CDL
   reports, run the shipped file once on the EMR database, after the import
   has been verified and before the backup in step 2:
   `/usr/share/carlos-emr/schema/migration/common/V1.0.59.120__date_cdl_reports_from_their_message.sql`.
   It changes only CDL reports without a date, so running it twice does no
   harm. OSCAR 19 itself stored the date.

2. `carlos-ctl backup full` — the post-import snapshot.
3. **Technical review before clinical use**: start at
   `/var/lib/carlos-emr/o19-import/import-report.txt` — the validation
   report, written at the end of verification and built for exactly this
   review. It carries a header (manifest, dump digest, target schema,
   timestamps), a verdict line, **what arrived** (the P2 content-transfer
   verdict — whether the bytes that reached staging are the bytes the
   clinic measured — and the P5 document restore, then per-table row
   counts for
   every class: copy tables to the row with the break-glass delta itemized,
   merge tables in reverse — every staging row has a target twin —,
   preserved tables counted in every home they have (three for an
   archived, removed-module or unclassified table; two for a reference
   or merge table, which get no `import_archived_` twin — a merge
   table's eligible rows land in the live CARLOS table itself, while
   rows the manifest lists in `merge_exclude` stay archive-only),
   preserved columns counted by
   non-null value), **what did not arrive and where it went instead**
   (absent tables, reference tables CARLOS's own data won, merge rows
   CARLOS's seed won, removed-module and unclassified tables, preserved
   columns), **what was not checked, and why** (a transfer nobody could
   measure, skipped documents, a phase the run never completed), then
   findings ordered by severity — an accepted transfer disagreement, the
   properties fragment awaiting review, reassigned ids, dangling foreign
   keys — and the remaining operator steps.
   `import-report.json` is the same content machine-readable, for diffing
   two imports or feeding a checklist. `report.txt` next to it is the
   running phase log — chronological, and the place to look for what a
   given phase did. Add manual spot checks and a UI smoke of the migrated
   charts. `npm run test:o19-migrated-smoke` is that UI smoke, committed:
   it discovers its own fixtures from the migrated schema (the break-glass
   administrator, the patient with the most notes, that patient's newest
   note and signing provider, their appointment, prescription and lab) and
   then asks the application to render them — the forced password reset
   for the break-glass account and for a migrated clinician, patient
   search, the e-chart, the appointment history, the Rx module, the lab
   list, a preserved `import_archived_` column reconciled against its
   `o19_archive` shadow, and no page returning an error status or a stack
   trace. `scripts/migration/o19/rehearsal/ui-smoke.sh` drives it end to
   end (build, Tomcat, deploy, run) on a rehearsal host. It rewrites the
   `security` rows of the two accounts it logs in as and restores them, so
   run it against a REHEARSAL copy of the migration, not the clinic's live
   database after go-live. The report is written to be shareable; the
   per-patient lines of the spot check (which name patient identifiers) go
   to `verify-details.txt` next to it, root-only, as do `privilege-diff.txt`
   and `roles-details.txt`. When a value check finds rows that disagree, the
   report gives the count and `content-details.txt` (root-only) gives their
   primary keys — a key joins straight back to a patient, an appointment or
   a bill, so it stays out of the shareable document. A failed verification
   lists its first 40 problems in the report and in `report.txt`, then says
   how many more there are; the full list is in `verify-problems.txt`
   (root-only) beside them. When P0's pristine sweep refuses a target
   because its `security` table holds logins beyond the seeded clinician,
   it names them in `pristine-details.txt` (root-only) — a login name is a
   person, so the sweep line in `report.txt` gives only the count. Confirm each clinic-custom role's privileges in
   Administration > Security (the report names the template role used),
   and deal with expired, role-less or unloginable-by-name accounts
   before go-live.
4. `carlos-ctl import-o19 --cleanup` — drops the staging schema and the
   throwaway staging account, removes the extracted bundle and retires the
   run's `state.json`, ETL ledger, report, private files and the properties
   fragment (renamed with one `.completed-<timestamp>` suffix, so the finished
   run can neither be resumed nor mistaken for a fresh one; only
   `admin-credentials.txt` stays under its own name); the `o19_archive` schema
   (the verification copies: preserved tables under their own names, the
   dropped- and unknown-column shadows, the id maps, and the snapshot of
   CARLOS's own privilege seed) is kept for the clinic, as are the
   `import_archived_` tables and columns in the EMR schema, and so is
   its CSV export — but the export directory is retired with the rest of the
   run, so after `--cleanup` collect it from
   `/var/lib/carlos-emr/o19-import/o19-archive-export.completed-<timestamp>/`
   (root-only), not the unsuffixed path. It is renamed rather than kept in
   place so a second clinic's import into the same workspace cannot leave
   the first clinic's tables sitting beside its own; copy it out
   deliberately when handing it over.
   Cleanup is allowed after a passed verification, or while nothing has
   been written to the target (after a dry run or an aborted assessment) —
   never on a mid-import workspace, whose only resume ledger it would
   destroy, and never while any staging table CARLOS has no live home for
   still holds rows without its verified copy in `o19_archive` and its
   `import_archived_` twin (the refusal names the tables). That second
   check is asked of the *data* rather than of the run, so `--dev-target`
   does not waive it; and it is asked only of the copies the import owns,
   which nothing in the application writes — the live tables were verified
   at P7 and, by step 4, the EMR has been started (its startup writes
   `site`, `providersite`, `ProviderPreference` and audit rows) and reviewed,
   so re-measuring them here would refuse every cleanup that
   followed these steps in order.

## Tables from OSCAR stable

Since `o19map-13`, both provinces recognize 21 additional tables from OSCAR's
June 2026 `stable` schema, and the importer copies all of them. These include consultation
history and its extensions, eForm document links, additional document
reviewers, Rourke 2017 records with their answers, CVC vaccine data, DHIR submission logs,
eReferral attachments, and `formBCAR2020`, `formBCAR2020Data`
and `formBCAR2020Text`. The importer skips tables absent from older dumps.
The Rourke 2017 and BC-AR 2020 tables follow the stricter rules of the
[native form histories](#oscar-galaxy-native-form-histories).

Export a fresh standalone preflight from the updated package before
assessing the source. Check the adaptation ledger for the expected
`copy` entries and spot-check linked records after import. The five
additional `CVCImmunization` fields and `DHIRSubmissionLog.contentLocation`
have no native destination and remain available as archived columns.
The importer also preserves the original submission status and
referral archive flag in `import_archived_status`
and `import_archived_archived` on their respective tables. An earlier import
with `o19map-11` also added `import_archived_ID` to `formRourke2017`. The ledger labels
the preserved source values `dropped` even when a derived value also
appears in the live column.
Reports cannot read `import_archived_` columns, on these tables or on any
other that the import copies or merges, including the columns only one
clinic's OSCAR had. That holds as soon as the import adds them. On a
manually provisioned host, [apply the grant list](query-by-example-least-privilege.md#other-deployments)
of the installed release before the import. Saved reports can still use `*`
or a qualified wildcard such as `v.*`: they show the CARLOS columns, in
database order. For joins that combine same-named columns, qualify the
wildcard or list the columns. See
[Wildcards](query-by-example-least-privilege.md#wildcards) for details.

CDS export accepts every `import_archived_` column that the import adds for a
stock OSCAR 19 column, on every table, and leaves its values out of the
export. The list in `src/main/resources/cds-export/o19-archived-columns.json`
includes the current manifest and the original Rourke 2017 ID and ten Ontario
lab requisition fields preserved by `o19map-11`. Current imports copy those
fields directly. Earlier imports keep their recovery columns. A column that
only the clinic's own OSCAR had, and any other schema difference, still stops
every export with `CDS_EXPORT_CLINIC_SOURCE_UNREVIEWED`. The
`CDS_EXPORT_SOURCE` line on the technical channel (standard error of the
command, the web application log) names the tables and columns, never their
values. Have them reviewed before relying on CDS export. Keep the original and
archived values intact.

**Rollback after a completed import.** A package-only downgrade can expose
preserved data when an older package refreshes reporting grants. Follow the
[reporting rollback procedure](query-by-example-least-privilege.md#rollback)
before changing versions on an imported database.

### Check for exceptions before cutover

The packaged import and the normal post-import startup handle the following
safeguards automatically. Clinics do not need to run a conversion script.

- The importer matches `form_boolean_value` by edition and active record ID
  for reviewed Rourke 2017 and 2020 layouts. Other answers stay in
  `o19_archive.form_boolean_value` and `import_archived_form_boolean_value`.
  Verify the full count across active and archived answers. Check a chart
  with known answers in each applicable edition, including reused IDs.
  See the [native form migration and recovery checks](native-forms/import-validation.md).
- An earlier import with `o19map-11` archived `form_boolean_value` instead.
  At clinical startup, CARLOS still loads the archived answers whose form
  edition and ID match an imported Rourke 2017 record. An archived 2020
  form or an answer without a matching parent stays in the archive, even if
  a new patient later gets the same form number. Preserve that archive for
  access to other editions.
- CARLOS keeps imported Ocean attachment batches as history. It never sends
  them with a new referral. For a referral that was in progress at cutover,
  check its delivery status in Ocean before continuing. If still unsent,
  review and select the intended attachments on that referral.

Vaccination history needs no manual remapping at cutover. Both chart views
and the printout keep the recorded vaccine name and date even if codes are
missing or conflicting, or current and retired mappings disagree on the
preferred vaccine. The classic view groups affected generic names under
**Immunizations to verify**. Check the original record before relying on
an uncertain match. CARLOS does not use it to choose a vaccine for a new dose.

CARLOS automatically checks for unconfirmed imported eForm lab attachments and
pending DHIR submissions at every clinical startup. The import operator
can find both counts in the service journal after the post-import restart.

```sh
sudo journalctl -u carlos-emr -b --grep='Clinical startup unresolved_lab_links=' -n 1
```

Confirm the timestamp and successful startup. **If both counts are zero,
neither check requires chart review.** A missing line gives no assurance.
If startup fails, keep the clinic offline and investigate the logs.
If the journal is unavailable, this optional read-only query on the target
database gives the same counts.

```sql
SELECT
    (SELECT COUNT(*) FROM EFormDocs
     WHERE doctype = 'L' AND deleted IS NULL AND lab_type = 'UNRESOLVED') AS unresolved_lab_links,
    (SELECT COUNT(*) FROM DHIRSubmissionLog
     WHERE LOWER(status) REGEXP '^[[:space:]]*pending[[:space:]]*$') AS pending_dhir_submissions;
```

- If `unresolved_lab_links` is positive, confirm the affected attachments
  in the chart before printing or revising those forms through the API.
  OSCAR stable saved the lab number without the source system. Two systems
  can use the same number for the same patient. Even a single remaining
  route can point to a different result if the original route disappeared.
  CARLOS keeps the original number and marks these imported links
  `UNRESOLVED` until confirmed. The count excludes older native CARLOS links
  with a null source. A clinic fork's extra `lab_type` column stays in
  `import_archived_lab_type` for review.
  - Both attachment pickers show the original lab number to authorized
    users and label candidates with their source and number. Compare the
    original result with the chart. Select the verified result and uncheck
    only its matching unavailable entry. Leave other unresolved links checked.
    If another user changes the labs while the picker is open, CARLOS refuses
    the stale save. Reload the form and review the current selection.
    If the original cannot be verified, leave the link unresolved. When
    copying a saved form in the browser, an authorized user can retain
    the checked imported link. It remains unavailable until confirmed.
    An API revision with an unresolved link rolls back in full, preserving
    the previous form and its attachments.
  - If several unresolved links on the same form share a lab number, the
    picker cannot distinguish them. CARLOS stops a copy or an attempt to
    remove those links together. You can update other attachments on the
    original form if you leave all those links checked. Compare the original
    results, providers and dates with the lab team. If a separate form is
    needed, create one and attach only results you can verify individually.
    Keep the original for reference.
  - Copying an eForm with an active lab link requires permission to read
    the patient's labs, even when editing only the form text. If the save
    is refused, the original form and its attachments remain intact. Have
    a clinician with the required access reopen the original, review the
    attachments and save the intended changes. A user who cannot see the
    links cannot safely decide which ones the copy should retain.
  - If the correct patient route is missing, reconcile it with the clinic's lab team
    first. Reselecting the lab cannot restore a missing route. Never infer a source
    from the lab number alone or route a result to another patient to clear the check.
  - Reopen the current form, verify the attachment against the patient's chart and
    confirm the intended changes before retrying an API revision.
- If `pending_dhir_submissions` is positive, the clinic administrator should
  reconcile those requests with the immunization lead and DHIR support
  before resuming submissions for the affected immunizations. Use the
  original request or bundle identifiers and registry records to verify
  delivery through an authorized channel. A pending row may represent a
  request that reached the registry. OSCAR could record `Error` with a
  bundle ID after HTTP 201 and stop before saving the client request ID.
  The importer treats that combination as pending. It also recognizes
  `pending` and `Submitted` with mixed case, surrounding spaces, tabs or
  line breaks. It preserves the exact source text in `import_archived_status`.
  Confirmed CARLOS rejections remain retryable.
  CARLOS blocks a new submission for that immunization, even if a later
  log entry exists. Leave the block in place while delivery is uncertain.
  Do not edit or re-enter the held dose to bypass it. An unrelated eligible
  dose can proceed through its own **Save & Submit** review. CARLOS never
  sends part of a reviewed bundle. If the registry accepted the held dose,
  reconcile the local acknowledgement without resending. If it confirms non-delivery,
  arrange an audited correction with support before a new clinical review.
  The importer preserves the log. It cannot confirm delivery or release a
  pending request. Never delete log rows or reset statuses in bulk.
- CVC mappings retain the original clinic names. The prevention screens
  check current and retired names together (for example, `Inf` and `Flu`).
  A retired mapping can supply vaccine details but keeps the current history key.
  A preference under the current name replaces the configured choice only when
  the matching vaccine is available without a picklist name conflict. If the SNOMED
  code or CVC preference differs, CARLOS leaves the choice to the user.
  When a code identifies one configured vaccine type, all picklist
  labels for that code save a new dose under that type. Earlier generic doses count toward reminders when the saved
  label and code together identify that same type unambiguously. For
  example, **Generic influenza** can count toward the `Inf` reminder
  without renaming the original record. CDS import retains the configured
  key for the declared Health Canada type so that export can verify it.
  Existing doses keep their recorded names, including retired and generic
  picklist names.

Populated tables outside the manifest still require review, including
`SystemPreferences`. CARLOS derives its [clinic settings](#clinic-settings)
from the imported facilities. This update applies to new copies and does
not move data out of a completed import's archive.

## What is preserved rather than migrated

CARLOS has no home for some of what an OSCAR 19 database holds: modules it
removed, tables a clinic's own fork added, columns that no longer exist.
None of it is discarded. Every such table and column is preserved in two
places, and the verification counts both before it passes — then compares
each copy against staging by content digest, so a copy with the right
number of rows but the wrong values fails too:

| what | where it lands |
|---|---|
| a table CARLOS does not have (removed module, clinic fork) | `o19_archive.<table>` **and** `<emr-schema>.import_archived_<table>` |
| a reference table CARLOS seeds itself | `o19_archive.<table>` — CARLOS's own rows win in the live table |
| a merge table (CARLOS seeds it, the clinic also has rows) | `o19_archive.<table>` — every clinic row, including the ones a CARLOS seed row overrode |
| a column CARLOS does not have (dropped or clinic fork) | `<emr-schema>.<table>.import_archived_<column>`, source type and character set, every row, plus an `o19_archive` shadow capture |

A dump from another OSCAR line (an older OSCAR, an Open-O build) can also
carry a column OSCAR 19 lacks but CARLOS has under the same name: a
prevention's SNOMED code, a patient's residential address or pronouns. The
manifest rules on each such CARLOS column (`adaptive` or `held`; see
`scripts/migration/o19/README.md`). carlos-ctl 1.4.0 or later copies an
`adaptive` column into CARLOS's own column only when CARLOS's declaration
takes every value the dump's declaration allows, unchanged. Its type must
hold every such value, so a copied column never meets the width check's
refusal. It must keep a NULL wherever the dump's column can hold one: no
NOT NULL column and no column a CARLOS entity reads as a Java primitive,
unless the dump declares its own column NOT NULL. And it must not be a
nullable DATE, DATETIME or TIMESTAMP, where the copy would store a zero
date (`0000-00-00`) as NULL. The decision reads the manifest's ruling on
CARLOS's column, so the preflight and the import decide alike. The import
archives every other column as in the table above, including all `held`
columns (login tables, keys, columns CARLOS added itself), and keeps its
values as the clinic had them. The preflight lists both groups:
`adaptive-columns`, and `columns-need-ruling` with the reason each column
is archived. A `source-fingerprint` finding names the dump's OSCAR line
and patch level, and says when that level is only an estimate. P2 writes
`adaptation-ledger.txt` and `.json` beside the report: one line for each
table, one for each non-routine column of a copied or merged table, the
decision and its reason, and the manifest tables the dump lacks, split
into those whose CARLOS rows stand and those P4 empties. It records
names, types and scripts, never row values, and escapes any control
character a name carries. The ledger is optional and what P2 writes
after it is not, so P2 writes the ledger only when the workspace would
still have 16 MiB free after it; otherwise P2 logs why and writes none.

These columns are logged like the rest of the import. At P2 the terminal
shows the ledger's summary, and `report.txt` also lists the columns to be
filled and those awaiting a ruling. Before the copy, P4's `report.txt`
records the plan: one line for each adaptive column, to be filled or to be
archived, with the reason. The copy writes what the target's declaration
takes, so P4 also puts the target's own declaration of each column it
fills through the same tests, and requires its text in utf8mb4. A target
that would change a value (a narrower type, NOT NULL for a nullable
source, a nullable date, text in another character set: a development
target can), or that generates the column itself, which no copy can
write, is refused among P4's pre-checks, before the first write, with both
declarations. One that differs without changing a value gets a line of
its own in `report.txt`. In `report.txt`, on the terminal, in the
preflight report and in `adaptation-ledger.txt`, an ENUM or SET is shown
by its kind and member count, because its members can be values;
`adaptation-ledger.json` keeps them. If a table copy fails, its record in
`import-debug.jsonl` names the adaptive columns the copy was filling and
both sides' declared types and nullability (an ENUM or SET by kind only).
With `--debug` the trace also records the P2 decisions. An earlier
carlos-ctl ignores the rulings and archives these columns.

A merge is the one place where a *live* row can be a CARLOS row rather
than the clinic's. Merge policy is that CARLOS's seed wins on a shared
natural key — the clinic's row on that key is never inserted, so its
other columns (an edited encounter template, a local fee on a seeded
billing code, a customised measuring instruction) do not become live.
That is deliberate, and it is not the same thing as discarding them: the
whole staging table goes to `o19_archive.<table>`, the report names how
many rows the seed overrode on each table, and `--cleanup` will not drop
staging until that copy has been counted. There is no
`import_archived_` twin for a merge table, for the same reason a
reference table has none — the live table is not missing, it is holding
CARLOS's rows.

Most clinic rows on a shared key are untouched stock OSCAR rows, identical
to CARLOS's, so "N kept CARLOS's row" says little on its own. The import
also writes `merge-differences.txt` (root-only) beside the report: for each
merge table, the key of every clinic row that differs from the row now live
on that key, for the clinic to review and re-apply what it wants to keep.
The report gives each table's count.

Three groups of clinic-customised lookup data are not left to the
seed-wins rule (issue #6479):

- **Appointment statuses.** Booked appointments can carry a status
  code, so the clinic's own names, colours, icons, in-use settings and
  short letters win: where the clinic's row differs from every stock
  OSCAR 19 row for that code (fresh-install and upgraded variants both
  count as stock), its values are written onto CARLOS's row, which keeps
  its id. Codes are compared exactly, letter case included, so a clinic
  `A` beside CARLOS's `a` is carried as a status of its own. A clinic `f`
  or `h` with its own values, or a new code matching a CARLOS code only
  when case is ignored, is a blocker cleared by `--accept appointment-status-codes`:
  CARLOS gives `h` its own meaning (Confirmed, followed by Here).
- **Lab test mappings** (`measurementMap`) merge on lab type, identifier
  and LOINC code, so mappings the clinic added are carried. Verification
  stops if the merged mappings introduce competing flowsheet destinations
  for an identifier under the default identifier-only matching. Review the
  identifiers in `content-details.txt`, resolve
  the mappings with the clinic, then rehearse the corrected source on a
  fresh target.
- **Diagnosis code tables** (`icd9`, `icd10`, `ichppccode`, `OscarCode`)
  merge on the code: CARLOS's row wins where both have the code, and codes
  only the clinic has are added. The Disease Registry lists an entry only
  when its code has a row in its coding system's table, so after the copy
  the verification lists every registry entry (not deleted) whose code is
  still missing, by coding system, and fails until each is resolved: add
  the missing code rows to the CARLOS table, then re-run with `--resume`.
  If the table is missing, restore it from the CARLOS schema first. The
  codes and how many entries carry each are in
  `content-details.txt`; the report says how many of them the clinic's own
  OSCAR 19 table lacked as well.

The two homes answer different needs. `o19_archive` is the verification
copy and the source of the CSV export the clinic is handed; it survives
`--cleanup` by design, and the nightly `carlos-emr-backup` does not dump
it. The `import_archived_` objects live in the EMR schema, so they *are*
in that backup, they survive `--cleanup`, and they are reachable with an
ordinary SQL query a year later. Nothing in the application reads either:
no UI, no report, no API.

`carlos-ctl destroy-data` is what removes both. It drops the EMR schema
(taking the `import_archived_` objects with it) **and** the `o19_archive`
and `o19_import` schemas, and it destroys the
`/var/lib/carlos-emr/o19-import` workspace — shredding
`admin-credentials.txt` and `o19-derived-carlos.properties*` first,
because those hold a working administrator password and the clinic's
carried Teleplan/MCEDT/HCV/SMTP/PGP secrets in clear. Each schema is
named with its table count before it is dropped, and the estate is named
again in the summary: data is never destroyed silently. What it cannot
reach is the **retained backups** — `carlos-emr-backup` excludes the
credential note, the properties fragment and `bundle/`, but not
`o19-archive-export/`, and the EMR dump carries the `import_archived_`
objects. `destroy-data` says so when backups are kept; pass
`--including-backups`, or treat the repository as clinical records.

### What this means for Flyway

The import writes into the schema Flyway owns, so the contract is worth
stating exactly:

- **Flyway's history is untouched.** No migration is added, removed or
  re-checksummed, so `flyway validate` — and the application's boot gate
  (`carlos.flyway.onBoot=validate`), which is that same check — pass
  after an import exactly as before. Flyway compares its history table
  against the migration files; it does not diff the schema, so tables and
  columns the import adds are invisible to it.
- **Forward migrations keep applying.** `import_archived_` names cannot
  collide with a CARLOS column or table name, and the columns are added
  last, nullable and without a default.
- **One rule this places on future migrations: name your columns.** A
  column-less `INSERT INTO t VALUES (…)` binds by position, so it fails
  with `ER_WRONG_VALUE_COUNT_ON_ROW` against a table the import widened —
  aborting the migration, leaving a failed row in
  `flyway_schema_history`, and (under the boot gate) stopping the
  application until someone runs `flyway repair`. Thirteen tables the
  genesis files seed positionally are in the manifest's curated set alone
  (`security`, `property`, `secRole`, `Facility`, `ProviderPreference`,
  the `lst_*` lookups …), and a clinic's own fork can widen any copied
  table. `MigrationColumnListContractUnitTest` fails the build on a new
  migration that inserts positionally; the genesis and restore files are
  grandfathered, because every deployment applies them long before an
  import can widen anything.
- **Row width is checked before the first write.** MySQL refuses an
  `ALTER TABLE … ADD COLUMN` that would push a row past 65,535 declared
  bytes, and it refuses it mid-import. The manifest's curated columns
  leave every CARLOS table under half that ceiling (the widest,
  `formLabReq07`, reaches about 17 KB of the 64 KB), but a fork's
  columns are
  unbounded, so the ETL measures and refuses up front rather than failing
  part-way.
- **A migration that drops and recreates a table** would take its
  `import_archived_` columns with it. That is why `o19_archive` keeps its
  own copy of everything preserved: the live columns are the convenient
  copy, not the only one.

Archive-only data has no UI even where its table looks familiar:
deprecated antenatal forms (ONAR/AR), generic intake, OCAN, eyeform, drug
dispensing records, CAISI beds/rooms, PHR copies, Integrator consents,
report-runner templates, OLIS preferences and code lists. The preflight report enumerates
exactly which of these hold rows for a given clinic — that list is the
clinic's sign-off.

## Historical Ontario billing filenames

With **carlos-ctl 1.3.6** and **2026.08.0-beta10**, the live generation tables
retain rows that can be matched to files in the backup. The archive retains
the other source rows. Review a repeated name against the clinic's records
before accepting `latest-billing-generation`. Names shared between the two
generation tables and filenames that still collide under the target's
comparison rules require reconciliation. The private
`billing-files-details.txt` records the disposition of each affected row.

The following describes the beta 7 filename mapping and the reconciliation
of records already imported with it.

Use **carlos-ctl 1.3.2** with **2026.08.0-beta7** or the coordinated later
package pair. The schema manifest uses format 2 and the ETL uses contract 4;
older CLIs reject this manifest before copying.

OSCAR 19 can hold distinct submissions from different years under one OHIP
or HTML filename. CARLOS requires those names to be unique. The importer
checks both `billing_on_diskname.ohipfilename` and
`billing_on_filename.htmlfilename` using the target's comparisons, including
case, accents and trailing spaces. NULL remains NULL. Every submission, ID,
relationship, timestamp and original filename is retained.
The two columns share one file namespace: a basename used by just one row
in each table is also ambiguous, even without duplicates within either table.

Every member of a colliding group receives a deterministic name such as
`o19-claim-2021-42-0.claim` or `o19-html-2021-73-0.html`. These are historical
import identifiers, not newly submitted MOH filenames. Allocation reserves
all original names, including names resembling these generated candidates.
An old file named by several submissions cannot establish which submission
it belongs to, so no row is assigned that file automatically. Original
files included in the restored tree stay preserved; missing source files
and external/custom `HOME_DIR` files
still require the operator's existing transfer/reconciliation procedure.

The mappings are retained at `o19_archive.billing_on_diskname__filenames`
and `o19_archive.billing_on_filename__filenames`, exported as CSV, and
mirrored in the live `billing_filename_import` table included in normal
database backups. P4, P7 and cleanup verify the original values and mapping
against staging. The report gives counts; root-only
`billing-files-details.txt` inventories the affected row IDs, names and files
in the standard `billing/download` directory. A passing database verification
does not assert that ambiguous or overwritten historical files were recovered.
The update-audit fields record `carlos-ctl/import-o19` and the row's import
time. A later reconciliation records its own administrator and update time.

CARLOS refuses ambiguous historical downloads and regeneration with fixed
reconciliation guidance. A missing renamed file is not treated as an empty
claim selection. Original shared names remain blocked and reserved even
after a particular renamed submission is reconciled.
Audited downloads verify a private temporary snapshot and serve those exact
bytes, so concurrent regeneration cannot replace the content after verification.
The snapshot is removed when the response stream closes; large files are streamed
through disk without loading the whole submission into memory.

For each affected submission, a billing administrator must identify its
actual file from the clinic's retained evidence, place it under the exact
`imported_filename` in the configured `HOME_DIR`, and verify its contents.
Do not copy one surviving shared file to every renamed submission. If the
file cannot be identified, retain the evidence and leave the row ambiguous.
Record an established association through the privileged database interface:

```sql
UPDATE billing_filename_import
SET file_status = 'reconciled',
    file_sha256 = '<lowercase SHA-256 of the verified file>',
    reconciled_by = '<billing administrator>',
    reconciled_at = UTC_TIMESTAMP(),
    lastUpdateUser = '<billing administrator>',
    lastUpdateDate = CURRENT_TIMESTAMP
WHERE source_table = 'billing_on_diskname'
  AND source_id = <verified source row ID>
  AND imported_filename = '<exact allocated filename>'
  AND file_status IN ('ambiguous', 'reconciled');
```

Reconcile the HTML companion separately under `source_table =
'billing_on_filename'`. Record the review in the clinic's technical handoff
and take the normal post-import backup. CARLOS checks the reviewer, date,
regular file and SHA-256 before serving or using a reconciled file. If the
file subsequently changes, including through deliberate regeneration, review
the new output and update its recorded digest before downloading it. A shared
original basename is never a substitute for the allocated row's verified file.

### Recovering a beta6 import stopped at ERROR 1062

The beta6 error's generic `--resume` suggestion does not install this changed
import contract. Once copying has begun, package replacement and cross-contract
resume are deliberately refused. Keep the original encrypted bundle, passfile,
digest and private diagnostics. Use this sequence on the rehearsal host first:

1. Stop CARLOS and restore the exact **pre-import** database, documents and
   import-state snapshot using the backup runbook. Verify that they describe
   the pre-import installation before retiring any failed-run evidence.
2. Preserve the failed workspace in a uniquely named, private rollback
   directory. A restore does not delete later-created `etl-progress.json`
   or document files. Reconcile those leftovers against the restored snapshot;
   do not use the failed workspace's checkpoints for a fresh import.
3. After the restored database is verified, retire disposable `o19_import`
   and `o19_archive` schemas belonging to the discarded run. Preserve any
   archive export first. The canonical `billing_filename_import` table must
   be empty on a fresh target; its rows also identify a prior import. Restore
   the pristine target rather than clearing clinical rows to pass this gate.
4. Install the matched beta7/1.3.2 packages and complete the normal schema
   upgrade. Package locks and the pristine-target checks remain enforced.
5. Start a **fresh** import from the unchanged original bundle, repeating
   the original admin user and accepted conditions. Review P7 and the billing
   file inventory before clinical use. Same-version interrupted copies can
   subsequently use their original command with `--resume`.

An untouched pre-copy run retains the supported verified upgrade/rebind path;
the additive billing audit migration does not permit a partial-copy bypass.

## Troubleshooting

- *"the import runs ONLY on a stock initial deploy"* — the target holds
  demo or clinical rows. Reprovision a fresh schema; no flag overrides this.
- *"decryption failed"* on a bundle — wrong password, or the bundle was
  made by an older openssl: match its derivation, e.g.
  `--bundle-openssl-opt -md --bundle-openssl-opt md5`.
- *"the dump carries a USE / CREATE DATABASE statement"* — it was taken
  with `--databases` or `--all-databases`. Re-take it as
  `mysqldump <o19-db> > o19.sql` (see §2); the importer never lets a dump
  choose its own schema.
- *"restore into o19_import failed"* mentioning DEFINER clauses, GRANTs or
  server-wide SET statements — the restore runs as an account limited to the staging
  schema. Re-take the dump with `--skip-triggers --set-gtid-purged=OFF`
  (and without `--databases`); stock OSCAR 19 keeps nothing in triggers.
- *"ERROR 1227 ... you need (at least one of) the SUPER, SET USER
  privilege(s)"* during the restore — the schema holds a **view**, and
  mysqldump writes every view with a `DEFINER` clause the staging account
  cannot set. No mysqldump flag strips it, and the three flags above do
  not help. Re-take the dump with `--ignore-table=<db>.<view>` for each
  view; run `o19_preflight.py` on the OSCAR 19 server and it lists them
  with the exact flags. The import migrates base tables only, so leaving
  the views out costs nothing.
- *documents reconciliation FAILED* — a `document` row's file is missing,
  empty, named with a subdirectory or with a leading dot (CARLOS opens the
  basename only and refuses dot-leading names), an eForm references an
  image asset that is not there, or an HRM report is missing; the names
  are in `documents-details.txt` (root-only), the console and the report
  carry counts. If a source file was present and its target copy is missing,
  restore that exact file under `/var/lib/carlos-emr/CarlosDocument/carlos/`
  and use `--resume`. For chart files absent from the source tar,
  `--resume --accept missing-source-documents` attaches a PDF labeled
  “Source document unavailable” to each eligible record. To supply a
  missing HRM report or clinic eForm asset, recover the genuine source file,
  restore the pre-import snapshot, rebuild the tar and start a new import.
  The phase records the tar it restored and refuses a different one on resume.
  An eForm image reference that escapes `eform/images` is blocking too.
  Correct that eForm in the source, re-export the complete source set,
  restore the pre-import snapshot, and start a fresh import. Editing the
  target `form_html` and resuming cannot pass the P7 source-integrity check;
  disabling the form does not bypass reconciliation.
  Separately reported, not blocking: references CARLOS cannot route to
  because the form names a subdirectory or carries a query suffix while
  the asset itself is present. No tar can fix those — each needs
  `eform.form_html` edited in the target after go-live. HRM report files are moved from the whole `hrm/`
  tree (O19 nests them under `hrm/sftp_downloads/<date>/decrypted/`) into
  `document/` and every `HRMDocument.reportFile` is rewritten to its
  basename there; identical copies of one name are folded, differing
  copies of one name (or one name reached through two paths) are refused
  with the names listed privately. A `document` row's file never stands
  in for an HRM report: a report whose basename a `document` row also
  claims is refused when its file is under `hrm/`, and reported as a
  missing HRM report when it is not (the file of that name in
  `document/` is the other patient's).
- *the previous restore of the documents tar was interrupted* — a crash
  mid-merge; the same tar re-extracts and files already in place are
  verified rather than replaced, so a plain `--resume` completes it. Only
  a file whose content differs from the tar stops it.
- *--skip-documents cannot retire it* — the tree was already restored from
  a tar in this run; resume with that tar (reconciliation is what is left).
- *--resume: no import is recorded* — the workspace holds nothing beyond a
  staged dump (what a dry run or assessment leaves); run the import without
  `--resume`. The flag never starts a fresh import.
- *insufficient disk under … to open the bundle* — the state volume takes a
  private copy of the bundle (and its decrypted form, for an encrypted one)
  before the members can be sized; free space there and re-run.
- *ETL pre-checks failed: NOT NULL target column(s)* — the CARLOS schema
  gained a required column the manifest doesn't cover yet; report it (the
  fix is a `value_exprs` curation entry + regenerated manifest).
- *ETL pre-checks failed: the dump has no enabled Facility row* / *no
  `clinic` row* / *the dump has no X table — not an OSCAR 19 clinic dump*
  — nothing was written. CARLOS cannot log anyone in without an enabled
  `Facility`, letterheads and requisitions dereference the `clinic` row,
  and the roles step reads a fixed set of core tables; enable or create
  them on the OSCAR 19 side and re-export (preflight reports the Facility
  and clinic conditions as blockers).
- *ETL pre-checks failed: the server's sql_mode carries
  NO_BACKSLASH_ESCAPES* (or `ANSI_QUOTES`) — the import quotes clinic
  values with backslash escapes and refuses to run under those modes;
  clear them in the server configuration for the import.
- *ETL pre-checks failed: the staged dump carries N table/column name(s)
  outside the accepted identifier class* — a table or column whose name
  is not plain `[A-Za-z0-9_$]` (no OSCAR 19 schema has one); every
  statement runs as the database root, so such a name is refused rather
  than quoted. Rename it in the source and re-export. The clinic-side
  assessment scans both tables and columns for this and raises
  `identifier-class`, so it should be found before the bundle is built
  rather than at P4.
- *manifest column(s) not in the target schema* — the installed package's
  manifest names a column the deployed Flyway level lacks; report it.
- *ETL pre-checks failed (nothing was written)* — the copy refused before
  touching the target. On a `--resume` whose copy had already started the
  same message reads *(no further writes were made)*: the earlier phases'
  writes stand. Either way, fix the condition and `--resume`.
- *Unknown column* for `document.fileSignature`, `drugs.dispensingUnits`
  or `favorites.dispensingUnits` in Beta 10's **INFO** section indicates
  an older source layout. Leave these columns absent. The pinned OSCAR 19
  schema declares them as `VARCHAR(255)`, `VARCHAR(20)` and `VARCHAR(20)`
  respectively. Beta 11 checks only the fields present in the backup.
  Populated fields still require review of the retired workflow and
  `--accept dropped-columns`. The importer archives the original values.
- *Values exceed the target limit* (Beta 10 reported *longer than the target
  column*) blocks the copy. Beta 11 and carlos-ctl 1.5.0 show the column,
  affected count, longest value length and target capacity in the terminal and
  in `preflight.txt`. An ID range identifies the first affected scan window.
  Counts cover the full table. The four Ontario billing fields
  `billing_on_cheader1.hin`, `billing_on_filename.providerohipno`,
  `billing_on_header.provider_reg_num` and `billing_on_header.specialty`,
  plus `measurementMap.lab_type` in both provinces, now hold 255 characters.
  Both provinces store `hl7TextInfo.discipline` as `MEDIUMTEXT` (16,777,215
  bytes in the target encoding). The Inbox displays the full description
  after an `ORU_R01:` prefix. It abbreviates long unprefixed labels while
  retaining the complete stored discipline. If a value still exceeds a limit, report
  the column, count and lengths. Keep patient and billing values private.
- For a Beta 10 run stopped before the copy, install the matching packages
  and repeat the original import command with `--resume`. Package configuration
  can defer Flyway and service startup when the import ledger owns the target.
  If APT reports that the OSCAR 19 import owns the database and leaves
  `carlos-emr-drugref` half-configured, confirm that the candidate EMR and CLI
  are installed and that this is the only package error. Resume the import,
  review any newly reported source findings, and wait for import verification.
  Then run `sudo dpkg --configure carlos-emr-drugref` and check that
  `sudo dpkg --audit` produces no output before starting CARLOS.
  On resume, the importer verifies the recognized schema transition, the
  pre-copy ledger and the pristine target, then takes a recovery backup.
  A beta 10 installation can resume on the beta 11 package that adds the
  scratchpad history index. The importer checks the entire installed schema
  against the beta 10 contract recorded before the upgrade.
  If beta 10 already copied rows, finish that import with its original package
  or restore the pre-import snapshot and start again with beta 11. Consent
  approval and administrative role choices apply before the beta 11 copy.
  It runs the packaged Flyway migrations, validates the history and checks
  the physical schema against the new contract before copying any rows.
  Keep the ownership ledger in place throughout recovery. If someone added
  columns to `o19_import`, use `--resume --restage` with the original,
  unmodified bundle and its source digests. This rebuilds staging before
  copy. For a dry-run assessment, repeat the assessment from the original
  inputs on a stock target. For a partial copy, recover from the pre-import
  snapshot before starting a new run.
- *double-encoded text detected in: …* — the clinic's OSCAR 19 stored latin1
  bytes as UTF-8 (classic mojibake). Re-run with `--accept charset-repair`
  to apply the per-row latin1 to utf8mb4 repair during the copy. The
  preflight reports it as a BLOCKER, not an advisory: the ETL refuses
  without the flag, and it refuses at P4 — after the pre-import snapshot
  and the whole staging restore — so an assessment that called this
  advisory would cost the clinic a cutover window.
- *B8: text that looks double-encoded but does not round-trip …* — use
  `--accept keep-unrepairable-text` after reviewing the affected columns to
  retain each full original value that lossless repair cannot resolve.
  Losslessly repairable text still uses `charset-repair`, including the
  two reviewed ISO-8859-1 sequences in `drugs.special`. The standalone
  assessment reports `charset-b8-unmeasured` or `charset-exact-unmeasured`
  when the source engine cannot evaluate those checks. Regenerate the
  standalone assessment after upgrading and run it before exporting.
- *MariaDB error 1030 during a database width check, copy or verification*
  — the private `/var/lib/carlos-emr/o19-import/import-debug.jsonl` records
  the failing operation, identifiers, applicable key range and a UTC command
  to look up the underlying server error. Add `--debug` for progress and
  timing throughout those checks, including on a dry run or resume.
- *the dump uses collation(s) unavailable on this server* — the OSCAR 19
  server had collations this MariaDB lacks. Re-take the dump on a server
  whose collations match, or install them.
- *the dump has no '-- Dump completed' trailer* — it is truncated or the
  mysqldump was interrupted. Take a fresh one.
- *the dump carries SET @@GLOBAL.GTID_PURGED* — a MySQL 5.6+ GTID directive
  MariaDB rejects. Re-take it with `mysqldump --set-gtid-purged=OFF`.
- *this database server has replicas attached* — the binlog-off bulk copy is
  not replica-safe. Detach them for the duration of the import.
- *cannot grant BINLOG ADMIN to the staging account* — the server is older
  than MariaDB 10.5; the schema-scoped restore account needs that privilege.
  Once the copy has started a resume does not re-run the preflight either
  (its verdict was recorded before the first write).
- *the dump carries live credentials* — `ServiceClient` / `oscarKeys` /
  `publicKeys` rows; acknowledge with `--accept carry-credentials` (the
  preflight lists it as B9) and verify the integrations before go-live.
- *N locked casemgmt note(s)* — OSCAR 19 hid these notes behind a plain-text
  note password, and CARLOS has no note lock, so after cutover anyone who can
  read the chart can read them (each note, its locked flag and its old password
  are copied unchanged, and nothing is encrypted or lost). Agree this with the
  clinic before passing `--accept locked-notes` (preflight blocker B4); changing
  the backup set or properties with `--restage` clears previous sign-offs, so
  review any locked notes in the replacement before passing
  `--accept locked-notes` again.
- *non-numeric value(s) in a column CARLOS stores as a number* — the copy
  would store 0 for them under the import's `sql_mode=''`; curate a
  `value_exprs` entry or fix the values in the source.
- *this package carries the 'X' schema manifest and the host is configured
  for province 'Y'* — the manifest profile and the host disagree. Every
  ruling in a profile (which table is copied, which column is dropped,
  which rows count as patient data) was curated against ONE province's
  CARLOS schema, and the seed floors come from that province's migration
  set. Install a carlos-ctl whose profile matches, or correct the host's
  province.
- *the 'X' profile has not completed an end-to-end migration rehearsal* —
  the package carries that province's rulings but no rehearsal has taken
  a clinic database of it from P0 to a passing verification, so the
  import refuses. The refusal names the provinces this build does
  support.
- *`--role-template 'X': not a clinic-custom role with imported grants`* /
  *`'Y' is not a CARLOS stock role`* — on a fresh run this surfaces as
  *ETL pre-checks failed (nothing was written): --role-template …*, on a
  resume as *roles: --role-template …*; either way the flag names a role
  the dump does not have, a stock role name (those need no template), a
  role with no grants, or an unknown template. Fix the flag and `--resume`;
  nothing was written for that step and the bad mapping was not recorded.
  A custom role whose closest stock role is `admin` with a similarity
  below 0.5 is *held for the operator*: pass `--role-template 'X=admin'`
  to grant the administrator objects, or grant them by hand. Once the
  backfill has decided, a `--resume` that passes a *different* mapping is
  refused; pass the same mapping or none.
- *the staging schema o19_import already holds rows, and this workspace
  has no record of staging the dump offered now* — P1 will not drop a
  populated staging schema it cannot attribute: those rows may be the
  only copy of a dump whose file the operator has since deleted. Export
  or drop `o19_import` yourself if they are finished with, or pass
  `--restage` to say so. (`--restage` is also refused once the ETL has
  copied — at that point re-restoring staging would contradict the
  target.)
- *the target schema … already holds N table(s) preserved by a previous
  import* — the second arm of the inherited-import refusal. The first
  arm catches an `o19_archive` schema left by an earlier run; this one
  catches the `import_archived_` tables that survive `--cleanup` by
  design and live in the EMR schema. Both mean a previous clinic's data
  is still here: finish with it (`carlos-ctl destroy-data`, which now
  removes the whole estate, or drop the named objects) before importing a
  second clinic.
- *roles: Rich Text Letter fixup script(s) missing* — the package is
  incomplete (they ship under `/usr/share/carlos-emr/schema/o19-fixups/`);
  reinstall `carlos-emr` and `--resume`. *scripts ran but no row carries
  the 2026.3.0 marker* — not fatal: the import completes and P7 lists it
  as an advisory; apply the scripts by hand (they address the row named
  `Rich Text Letter` with a subject starting `Rich Text Letter Generator`;
  a clinic-edited subject needs a manual edit first).
- *this import completed under manifest X … retire it under the package
  that made it* — a package upgrade after a finished import. There is
  nothing to resume, but `--cleanup` is not a way round it either: the
  staging drop is gated on re-counting every staging table against the home
  it was copied into, and that classification comes from the INSTALLED
  manifest, so under the new one it would describe a different import.
  Reinstall the carlos-emr version that shipped manifest X, run
  `--cleanup`, then upgrade again. *A finished ETL cannot be continued
  under a different manifest* — the upgrade landed mid-run; the same
  package reinstall, then `--resume`, `--cleanup`, then upgrade.
  Beta 10 preserves a missing legacy billing appointment number as SQL NULL.
  Earlier import rules stored zero for the same input. An upgrade cannot
  distinguish those zeros from zeros already present in OSCAR. Use the
  original OSCAR dump to identify affected claims. Restoring the pre-import
  snapshot also replaces clinical work recorded after that backup.
  A workspace that has only been staged can resume after the importer verifies
  the untouched target. If a previous package has already copied rows, finish
  and clean up with the matching package pair, or follow the rollback
  procedure above and start a fresh import with the new pair.
- *the archive schema o19_archive of a previous import exists* — a fresh
  run on a host that imported a clinic before; `--cleanup` that run (or
  drop the schema once the clinic holds its CSV export) first, or the old
  archive tables would be exported into the new clinic's document tree.
- *carlos-emr is running — stop it for the duration of the import* — see
  §3; stop the service and re-run (or `--resume`).
- *a previous --cleanup was interrupted — run --cleanup again* — cleanup
  marks itself before dropping anything; repeat it.
- *cannot read state.json / the ETL ledger* — a corrupt ledger is fatal on
  purpose (a "fresh" reading would re-sweep a mid-import target); restore
  the pre-import snapshot if an import was in progress.
- *P5 reconciliation FAILURES* — the offending document names are in
  `documents-details.txt` (root-only); the report and the console carry
  the count. The batch client prints SQL NULL as the word `NULL`; the
  archive CSV export tells it from a stored `NULL` string by a companion
  flag, so an empty CSV field is a real NULL. Binary columns (BLOB,
  BINARY, VARBINARY, BIT, geometry) are written as the hexadecimal digits
  of the stored bytes -- a byte sequence that is not valid UTF-8 has no
  verbatim text form -- and `o19-archive-export/README.txt` lists which
  `table.column` cells are hex.
- *HEX could not render a non-NULL binary value* — MariaDB can return
  NULL with only a warning when a binary value's hexadecimal rendering
  exceeds `max_allowed_packet`. The importer refuses this incomplete
  CSV export. Ask the database administrator to raise the server's
  `max_allowed_packet` above twice the largest stored binary value in
  the named column, within MariaDB's supported limit, then repeat the
  import command with `--resume`. Do not hand off the partial export or
  run `--cleanup`. The database copies remain intact. The archive CSV
  export also runs when document restore is skipped with an approved
  `--accept no-documents`; that flag never skips archive-only records.
- *the two ledgers in /var/lib/carlos-emr/o19-import describe different
  runs* — the snapshot restore rewound `state.json` past an ETL ledger
  that survived it (the snapshot is taken before the dump is staged, so it
  carries no `etl-progress.json` to overwrite the later one with). The run
  cannot be resumed or cleaned up: move the workspace aside and start over
  against the restored database —
  `mv /var/lib/carlos-emr/o19-import /var/lib/carlos-emr/o19-import.rolled-back`.
- A failed run keeps its state for diagnosis; the documented rollback is
  restoring the pre-import restic snapshot. That rewinds the workspace with
  the database, which leaves the finished run's ETL ledger beside a
  `state.json` from before the staging restore; the next invocation says so
  and names the `mv` above, rather than starting the import over on top of
  a ledger that describes the run just discarded.

OAuth access tokens retain their original credentials and expiry, including O19
non-expiring grants. Preflight blocks grants without their original client or
provider; credential acknowledgement cannot override that ownership check.
Review the [OAuth continuity and cutover checks](oauth-o19-compatibility.md)
before go-live; token preservation does not require displaying tokens in the UI.


### Reviewing imported vaccination codes and consent

Preflight lists counts for each legacy prevention code. The import renames equivalent products such as Flu to Inf, keeps the original code and prevention ID in `o19_archive.prevention_type_original`, and leaves ambiguous products as recorded. Review those entries before relying on recalls.

When a consent decision changes, the importer writes `consent-review.tsv` in the private import state directory. The clinic privacy lead should compare the patient and consent type, the original flags and the proposed retirement against the source record. Record the reviewer and date in the clinic migration handover. After approval, resume with `--accept review-consent`. The EMR retains the flags and reasons in `Consent_migration_audit`.
