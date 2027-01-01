# Adopting a legacy OSCAR 19 / OpenO database

How to bring an existing clinic database into a `carlos-ctl`-managed CARLOS
install, in place — the schema is adopted where it stands and brought up to the
current migration level.

> This is **not** the same thing as `carlos-ctl import-o19`. That verb runs a
> full ETL from a separate OSCAR 19 estate into a CARLOS database; this page
> covers taking the clinic's own datadir and making it *be* the CARLOS
> database. Use `import-o19` when you are transforming and merging; use this
> when you are adopting.
>
> **A database with MyISAM tables is not adopted in place: use `import-o19`.**
> Most OSCAR 19 databases have them. See
> [Storage engines](#storage-engines-innodb-only) before you start.

---

## The short version

```bash
# 1. Decrypt and load the clinic dump
openssl enc -d -aes-256-cbc -pbkdf2 -in dump.tar.gz.enc -out dump.tar.gz
tar xzf dump.tar.gz
sudo carlos-ctl backup full                 # verified rollback point, before anything
sudo carlos-ctl db < dump.sql

# 2. Stop here if this lists MyISAM tables of the clinic (see "Storage engines" below)
echo "SELECT table_name, engine FROM information_schema.tables
      WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'
      AND engine <> 'InnoDB'" | sudo carlos-ctl db

# 3. Adopt — see the plan first if you like
sudo carlos-ctl db-baseline --dry-run
sudo carlos-ctl db-baseline

# 4. Apply the forward deltas. If the clinic confirmed a single area code
# for the seven-digit values counted above, append --local-area-code NNN.
sudo carlos-ctl db-migrate

# 5. Verify, then destroy the plaintext dump
sudo carlos-ctl db-validate
sudo carlos-ctl check
shred -u dump.sql dump.tar.gz
```

**Step 5's `shred` is not optional.** The decrypted dump is the clinic's entire
clinical record sitting in plaintext on disk. Remove it the moment the adoption
is verified, and prefer a working directory on encrypted storage until then.
Keep the encrypted original `dump.tar.gz.enc` as a recovery source under the
clinic's retention policy. OpenSSL prompts interactively for its passphrase.

Before planning or writing changes, `db-baseline` checks the live schema's
province-specific tables against the deployed ON and BC genesis files. It
refuses an opposite or mixed province schema, including with `--stamp-only`;
correct `CARLOS_PROVINCE` or select the matching database first. A schema with
only common tables has no province evidence and uses the configured province.

---

## Storage engines: InnoDB only

CARLOS migrations add foreign keys, and MariaDB needs InnoDB on both sides of
one. `db-baseline` does not convert an existing table and does not check its
engine yet, so it accepts a MyISAM database; the `db-migrate` that follows then
stops with `ERROR 1005 ... errno: 150 "Foreign key constraint is incorrectly
formed"`, and the service is not started.

* **A new clinic:** when the query in step 2 lists the clinic's tables as
  MyISAM, or the clinic delivers a separate MyISAM dump (`myisambackup.sql`),
  do not run `db-baseline`. Bring the clinic in with
  [`carlos-ctl import-o19`](o19-import-deb.md), which reads MyISAM sources.
  `formRourke2009` alone does not matter: CARLOS itself keeps it out of InnoDB.
* **A clinic adopted earlier** can still have single MyISAM tables. Some
  migrations convert the tables they need first, for example `V1.0.59.37`
  (`drugs`, `prescription`, `log`, `favorites`) and, in Ontario, `V1.0.59.86`
  (`security`). `V1.0.59.34`, `V1.0.59.35` and `V1.0.59.62` need
  `demographic`, `DigitalSignature` and `hl7TextMessage` in InnoDB and do not
  convert them: check these three before an upgrade.
  Also check `casemgmt_tmpsave` and `casemgmt_note`. Adding a prescription
  to a new encounter draft requires both tables to use InnoDB. If either
  table uses another engine, CARLOS refuses the append and keeps the draft.

---

## What `db-baseline` actually does, and why it has to

`db-baseline` stamps `flyway_schema_history` at **1.0.2**, not at 1 — stamping
at 1 would let Flyway re-run the province migrations, and `V1.0.1` DROPs and
recreates province tables. That part has always been right.

But a stamp at 1.0.2 is an **assertion**: it tells Flyway that common `V1` and
the province `V1.0.1`/`V1.0.2` are already satisfied and need not run. On a
genuine OSCAR 19 datadir that assertion is false. The datadir forked from this
lineage years before those files existed, so every column that has been part of
the schema *since* `V1` — rather than added by a later forward migration — is
simply absent.

Flyway's `baseline` command only writes the history row. It never executes
`V1__baseline_schema.sql`. So for most of this tool's life, adopting a legacy
database produced an install that looked completely healthy:

| check | result | why it is not enough |
|---|---|---|
| `db-migrate` | `applied 12 migration(s); schema is at 1.0.23` | forward deltas really did apply |
| `db-validate` | passes | compares the **history** against the WAR's migrations — not the live schema against either |
| first login | **fails** | `Unknown column 's1_0.mfaSecret'` |
| first screen after login | **500** | `ProviderPreference.defaultBillingLocation` missing |

`db-baseline` now makes the assertion true before stamping it. It reads the
genesis DDL out of the deployed WAR — the same files Flyway would have run —
and reconciles the live schema up to it:

* `CREATE TABLE IF NOT EXISTS` for a table the datadir never had;
* `ALTER TABLE ... ADD COLUMN IF NOT EXISTS` for every genesis column.

Both are no-ops on anything already present, which is what makes the pass safe
to run unconditionally and safe to repeat after an interruption. The session
pins `sql_mode` to empty first: seven genesis columns default to
`'0000-00-00'`, and under a `sql_mode` carrying `NO_ZERO_DATE` or `TRADITIONAL`
those `ADD COLUMN` statements fail *part way through*. The packaged MariaDB
drop-in already sets `sql_mode = ""`, but it is only read at server start and
`db-baseline` has no ordering against `db-apply-settings`. On a real
clinic import it touched 410 tables and 10,139 columns in one pass, of which
only the genuinely missing handful did any work.

Two caveats worth knowing:

* Added columns land at the **end** of the table rather than in their genesis
  position. Column order is not part of any contract CARLOS relies on —
  Hibernate binds by name — but a diff against a fresh install will show it.
* An **AUTO_INCREMENT** column missing from a table that otherwise exists
  stops adoption before any schema change or Flyway stamp. `ADD COLUMN ...
  AUTO_INCREMENT` requires the column to become a key in the same statement,
  and a table that has lost its auto-increment primary key needs a human, not
  a generated `ALTER`.

## Preparing the adopted data

Two forward migrations cannot run against a real clinic's data as it stands.
Both are properties of the *data*, not bugs in the schema, so `db-baseline`
clears them while it is adopting.

### `V1.0.5` — the unguarded `icd10` seed

`V1.0.5` restores the legacy common tables and seeds `icd10` with two
statements. The first says `INSERT IGNORE`; the second does not. Against a
datadir that already holds ICD-10 reference rows it dies on
`duplicate entry 14902 for key PRIMARY`.

`V1.0.5` ships unchanged in every published release tag, so it cannot be fixed
in place — editing it would break Flyway's checksum for every existing install.
Instead, `db-baseline` parses the keys that statement is about to insert,
copies any rows already holding those keys into
`carlos_adopt_backup_icd10`, and deletes exactly those keys. The migration then
lays down the canonical seed it always intended to. A legacy row the canonical
seed does not cover is left alone.

Two guards sit around this, because the premise — *the migration will lay down
the same rows* — is an assumption:

* Rows are only cleared when the live table's primary key really is its single
  leading integer column. The key parsed out of a seed tuple is its **first**
  field, so without that check a future seed whose leading field is something
  else (a `demographic_no`, say) would delete live rows that were never backed
  up.
* Before deleting, the codes are compared, and a row whose code differs is
  **moved rather than dropped**.

  `Icd10DaoImpl` resolves this table by **code string**, never by id, and
  nothing in the schema references `icd10.id` — `dxresearch` stores the code
  with no foreign key here. So a code the canonical seed would displace does
  not need deleting; it needs re-homing. Each diverging row is classified:

  | the live code | what happens |
  |---|---|
  | also on a row outside the collision range, or among the canonical replacements | it survives the migration anyway, so the row is replaced and nothing is lost |
  | found nowhere else | genuinely local to this clinic — the row is **re-homed** to a fresh id and keeps resolving |

  A code also survives when the first `INSERT IGNORE` statement will restore
  it at a vacant key. An occupied key is excluded: `INSERT IGNORE` would skip
  that row, so it cannot justify clearing the only live copy of the code.

  New ids are allocated above both the live maximum and every key the seed
  writes, so they collide with neither what is there nor what arrives next, and
  `AUTO_INCREMENT` is reserved past them before the first move, so an
  interruption cannot leave the next generated key inside the relocated range.

  Every move is named individually in the output — `14902->15972` — and the id
  it came from is recorded in `carlos_adopt_backup_icd10`. **This is the one
  thing worth checking afterwards:** the ids are internal and nothing in CARLOS
  stores them, but a clinic's own custom report or eForm conceivably could.

  Everything else in that comparison still fails closed — a missing code
  column, an unanswerable query, an unparseable row, or a collision count that
  moved mid-run all stop adoption, because each means the classification itself
  cannot be trusted. Survivor comparisons run in MariaDB using the code
  column's collation, matching application lookups. A case or trailing-space
  variant of a canonical code is not moved when the database considers it
  equivalent. Returning integer keys also avoids misreading codes containing
  tabs, newlines or backslashes escaped by the batch client.

* A previous adoption attempt may have left a backup table behind. A live row
  is moved or deleted only when every column matches the backed-up row;
  otherwise the run stops without stamping. This also protects a later import of a different
  legacy dump that reuses the same primary keys.

A regression test (`tests/test_dbadopt.py` in the carlos-ctl repository, run
by this repository's Debian Python regressions with `CARLOS_SRC` set) fails the build if a
*new* forward migration seeds a non-temporary table without `INSERT IGNORE`.
`V1.0.5` is carried there as a named, documented exception.

### `V1.0.11` / `V1.0.12` — the billing filename UNIQUE indexes

These add `UNIQUE` indexes over `billing_on_diskname.ohipfilename` and
`billing_on_filename.htmlfilename`. Legacy OHIP/MCEDT submission filenames
(`HA036013.001`) do not encode the year, so a clinic that bills every January
for a decade has ten genuinely **distinct, real** billing-submission rows
sharing one filename string.

None of that is duplicate data and none of it is safe to delete. The migrations
are right to refuse to discard it silently. `db-baseline` disambiguates
instead: the earliest known submission keeps its filename verbatim, and every
later row is suffixed. Unknown dates sort last; equal dates (including groups
with only unknown dates) use the lowest row ID first.
**The suffix always ends in the row's primary key**, so the
result is unique by construction — a `-YEAR` suffix alone collides again the
moment a clinic submits the same filename twice in one year, which is exactly
the shape these filenames take.

> **This is the one part of adoption that changes a value a human may later
> have to reconcile.** `ohipfilename` is the clinic's record of the filename
> actually sent to the Ministry, and after this it no longer matches. The
> original string is preserved in
> `carlos_adopt_backup_billing_on_diskname (row_id, column_name, original_value)`
> — keep that table.

The row's `timestamp` column is **pinned** during the rewrite. Both billing
tables declare it `ON UPDATE current_timestamp()`, so an ordinary `UPDATE`
would silently replace the clinic's record of *when* it submitted with the
adoption date — and on `billing_on_filename` that column is the very `ORDER BY`
the ranking depends on, so a second run would rank differently. The generated
statement assigns the column to itself to suppress the auto-update. That
self-assignment is not redundant; do not remove it.

Afterwards the pass re-counts duplicates and refuses to continue if any remain,
rather than letting `db-migrate` discover it later. That re-check is a hard
gate: a query that cannot be answered fails the run rather than reading as
zero.

Billing suffixes must fit the live column width without truncating their row
ID. If a later duplicate's suffix is too long, planning stops before any
database change; review the legacy column width before retrying. A suffix that
fits exactly uses the whole field, with the original filename retained in the
backup. The UPDATE also rejects oversized suffixes if rows change after planning.

## Stale migration history

The installer runs `carlos-ctl db-migrate` on the database it provisions, so
`flyway_schema_history` is already populated before an operator ever loads a
legacy dump over it. `mysqldump`'s `DROP TABLE IF EXISTS` then replaces the
data tables but **not** that one — an authentic OSCAR 19 dump never contained
it. The result is bookkeeping describing a schema that is no longer there, and
`db-baseline` used to refuse with *"flyway_schema_history already contains
migrations"*.

`db-baseline` detects inconsistent history in either of these cases, after
checking province compatibility:

* **No `BASELINE` row, and genesis tables or columns missing.** A history
  written by `migrate` against an empty database records `V1`/`V1.0.1`/`V1.0.2`
  as ordinary applied migrations. Missing genesis objects contradict those
  records. A complete genesis preserves this history.
* **A `BASELINE` row, and a recorded successful Ontario billing-index migration
  whose required uniqueness is missing.** The check matches both version and
  script for `V1.0.11` or `V1.0.12`, then verifies full-column, single-column
  UNIQUE indexes on `billing_on_diskname.ohipfilename` and
  `billing_on_filename.htmlfilename`. An equivalent index under another name
  counts; a nonunique, composite, wrong-column or prefix index does not.
  Failed or unrelated migrations do not establish this expectation.

Missing genesis objects **alone never invalidate a history with a `BASELINE`**:
an older legitimate adoption may predate genesis reconciliation. Its recorded
forward migrations remain authoritative when the index check finds no
contradiction. A failed metadata query aborts instead of guessing.

When history is stale, its table is **renamed** to
`flyway_schema_history_preadopt_<timestamp>`, retaining every history row. The
old applied-version list is disregarded when planning seed and billing
preparation. After reconciliation and preparation, a fresh baseline at `1.0.2`
is written; the subsequent `db-migrate` runs forward migrations again. Thus
parking history changes which migrations run, even though it preserves the
old bookkeeping. `--dry-run` reports the plan without renaming or changing
data. `--stamp-only` bypasses history repair.

The index check detects a concrete contradiction, not the origin of the data.
It can also park a real adoption's history if someone manually removed or
weakened a required billing index. Conversely, a replacement dump that retains
both required indexes, or history with no successful record of these Ontario
migrations, cannot be identified by this discriminator. This is not a general
detector for every restored database.

---

## Tables this leaves behind

| table | holds |
|---|---|
| `carlos_adopt_backup_icd10` | reference rows cleared so `V1.0.5`'s seed could apply |
| `carlos_adopt_backup_billing_on_diskname` | the `ohipfilename` values actually submitted to MOH |
| `carlos_adopt_backup_billing_on_filename` | the original `htmlfilename` values |
| `flyway_schema_history_preadopt_*` | inconsistent migration history, parked with all rows retained |

They are small, inert, and deliberately not cleaned up. Drop them only once the
clinic has signed off on the adopted data.

## Troubleshooting

**`db-migrate` fails after a successful `db-baseline`.** Read the error before
anything else. If it is a duplicate key on a table not covered above, that is a
new instance of the `V1.0.5` class of bug — file it rather than hand-editing
the deployed migration, because the next upgrade will overwrite the edit and
the checksum will not match.

**An adoption that was interrupted.** Re-run `carlos-ctl db-baseline`. Every
statement it issues is guarded or idempotent, and the backup tables are written
with `CREATE TABLE IF NOT EXISTS` / `INSERT IGNORE`, so the *first* recorded
original is preserved rather than overwritten with an already-rewritten value.
Re-running it after a *completed* adoption is a no-op as well: a seed collision
is only cleared for a migration Flyway will actually run, so the canonical rows
an applied migration already laid down are left where they are.

**"`carlos_adopt_backup_x` already exists with a different shape."** A backup
from an earlier adoption is still present, and the table it came from has
changed since — usually because a different legacy dump was loaded over the
database (mysqldump's `DROP TABLE IF EXISTS` does not know about the backup).
Move it aside under a new name; it holds rows an earlier run cleared.

**A schema that was already adopted with the old `--stamp-only` behaviour**
(or by an older package) is repaired by running `carlos-ctl db-baseline` again:
the reconciliation runs, the history is already correct, and the final stamp is
a no-op Flyway reports rather than an error.

**"`flyway_schema_history` already contains migrations" under `--stamp-only`.**
Not a regression: that flag is the pre-adoption verb in full, refusal included,
and it deliberately does not park a stale history — the whole point of the flag
is that it changes nothing but the stamp. Run `carlos-ctl db-baseline` without
it; the plain verb parks that history and reconciles the schema, which is what
the database in front of you needs anyway.

## See also

* [docs/carlos-ctl.md](https://github.com/carlos-emr/carlos-ctl/blob/main/docs/carlos-ctl.md) in the carlos-ctl repository — the full verb reference
* `docs/database-schema-management.md` — how the Flyway migration set is built
* `carlos-ctl(8)` — the man page
