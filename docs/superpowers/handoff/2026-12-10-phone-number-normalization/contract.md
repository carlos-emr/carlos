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

