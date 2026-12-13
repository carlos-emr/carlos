# EPSILON rehearsal on a disposable CARLOS restore

The switch is off when `CARLOS_TEMPORAL_REHEARSAL` is absent. Leave it absent on every clinical node. There is no live shadow reader, production conversion command or activation switch. The ordinary application continues to use its established filing rules.

The migration `V1.0.59.78` adds seven empty InnoDB tables to the ON and BC schemas. They are restricted in the report grants and query builder and classified as operational in the CDS export catalogue. No existing clinical column is converted. The old fields, the physical source, the report sort key and the independent CDS precision rules remain authoritative for their existing uses.

Earlier disposable builds used `V1.0.59.74` or `V1.0.59.77` for EPSILON. The release now uses those numbers for reciprocal relationships and ChartSpace respectively. If a rehearsal already applied the earlier EPSILON migration, preserve its records and start this build on a new disposable restore from the original snapshot. Do not change the migration history to make the old database pass validation.

## Evidence by stage

The [plan](plan.md#implementation-sequence) separates seven engineering checkpoints from the [29 release decisions](release-checklist.csv). The checks below use synthetic records. The release checklist stays blocked until the reviewers have evidence from an approved environment.

| Stage | Evidence on disposable data | Remaining decision or exercise |
| --- | --- | --- |
| 1. Fields and consumers | The contract check covers 2,603 provincial field candidates, 150 lab access paths and 1,718 reader inventory entries. | Review the meaning of each affected field and the exceptions in the [consumer matrix](pilot.md#consumer-review). |
| 2. Time semantics | The 16-case oracle checks original tokens, offsets, precision and the UTC value or its absence. The storage matrix includes MariaDB 11.4.14 and 11.8.8. | Confirm the sender rules and retained source quality at each site. |
| 3. Connections | Tests cover an invalid launcher, stale settings, reborrowed sessions, the CDS pool, unpooled maintenance, reporting and startup refusal. | Check installed roles, reconnects and zone data under the site's launcher and service accounts. |
| 4. Conversion | The native test interrupts and replays conversion, then rejects a changed key, altered source, missing event and changed timestamp. | Measure the profile, lock waits, storage and recovery window on an approved copy. |
| 5. Intake and filing | Four controller paths use synthetic identities. A separate Spring process exercises disk upload, HAPI, concurrent duplicate delivery, rollback, filing, holds and a fresh read against each provincial schema. | Exercise the complete deployed routes with site login, signing, routing and worker configuration. |
| 6. Readers | The [synthetic comparisons](pilot.md#reader-baselines) cover inbox pagination, graph inputs, PDF text, measurement APIs, the renal panel and CDS XML. They expose differences in the legacy readers. | Compare IDs, counts, ordering, permissions and output in every deployed reader, including printed output and CDS. |
| 7. Recovery and release | A synthetic dump restored into a second database passed read-only reconciliation. The package checks compare CLI modules, the four import manifests and the provincial schema contracts. | Restore site files and keys with the database, confirm the published packages and obtain clinical, privacy, operational and release approval. |

## Prepare a run

1. Use a disposable database and separate, restricted storage for the snapshot, evidence key and configuration. Keep the application and workers stopped. Apply the release migrations. A database name alone does not establish isolation. Verify the server, database, users, file roots and outbound integrations before using a restored copy.
2. Preserve the complete input snapshot and a separately computed SHA-256 digest. A digest supplied to the process binds the run to the operator's declaration. It cannot prove the supplied snapshot is complete. Establish permission and retention for multi-patient envelopes before collecting them.
3. Configure a regional clinic zone in the launcher, JVM, both CDS properties and each clinical MariaDB session. Set the actual session on connection, for example with Connector/J-compatible `connectionTimeZone=America/Toronto&forceConnectionTimeZoneToSession=true`. The preflight only reads the session. The named zones under test are Toronto, Vancouver, Regina and Dawson Creek. The separate OSCAR 19 UTC copy requires `+00:00`.
4. Supply the following environment to the maintenance process. Configure the same run on every participating application process. Keep credentials and evidence out of arguments, logs and the repository.

| Input | Meaning |
| --- | --- |
| `CARLOS_TEMPORAL_REHEARSAL` | Exact database name matching `temporal_rehearsal_[a-z0-9_]{1,44}`. A blank setting fails closed. |
| `CARLOS_TEMPORAL_RUN` | New UUID per generation. Reuse only for the same run. |
| `CARLOS_TEMPORAL_SNAPSHOT` | 64 hex digits for the preserved source snapshot. |
| `CARLOS_TEMPORAL_BUILD` | Full lowercase source revision of the tested build. |
| `CARLOS_TEMPORAL_KEY_FILE` | Absolute path to a regular, owner-only file containing 32 random binary bytes. Keep a recoverable protected copy separate from the dump. |
| `CARLOS_TEMPORAL_ZONE`, `CARLOS_TZ` | Exact, matching regional zone IDs. The packaged launcher also retains the original input before any fallback. |
| `CARLOS_TEMPORAL_REVISION` | Positive site revision. A mismatched restore must fail before writing evidence. |
| `CARLOS_TEMPORAL_SENDER` | Optional trusted sender region for the entire file intake run. Omit for an unknown sender. Never infer it from the host. Separate senders with different rules. |
| `CARLOS_TEMPORAL_ACTOR` | Account identifier for the rehearsal audit. |
| `CARLOS_TEMPORAL_PROPERTIES` | Absolute path to the effective properties file containing `cds.import.clinicalZone` and `cds.export.clinicalZone`. |
| `FLYWAY_URL`, `FLYWAY_USER`, `FLYWAY_PASSWORD` | Dedicated connection to the restored database. Use the release MariaDB driver. |

## Convert, recheck and retire

Run with the release JDK 25, its reviewed zone data and the unpacked WAR. Set `WEB_INF` to its `WEB-INF` directory. Stop at the first nonzero exit and keep the original copy intact.

```bash
set -e
temporal_rehearsal() {
    java "-Duser.timezone=$CARLOS_TEMPORAL_ZONE" \
        -cp "$WEB_INF/classes:$WEB_INF/lib/*" \
        io.github.carlos_emr.carlos.temporal.TemporalConversionCli "$1"
}
temporal_rehearsal PROFILE
temporal_rehearsal INITIALIZE
temporal_rehearsal APPLY
temporal_rehearsal APPLY
temporal_rehearsal VERIFY
temporal_rehearsal RECHECK
```

- **PROFILE** reads EPSILON groups, counting reports, clocks, unmatched or ambiguous routes and restrictions. A malformed group stops processing. This is a scoped profile. The wider clinic inventory in the release checklist remains separate.
- **INITIALIZE** creates or matches the site revision and inserts a new building generation. The rules fingerprint includes the supplied build, clinic and sender zones, Java rules version and a digest of the random key. Application startup and each clinical connection lease require a matching verified generation.
- **APPLY** stores authenticated AES-GCM ciphertext for the exact historical fragment, plus report and clock facts. It commits the checkpoint with each batch of 16 reports. Replay scans earlier keys again, verifies existing facts and refuses changed or missing sources. A historic fragment cannot prove the original envelope or establish a link to a legacy measurement.
- **VERIFY** repeats the scan, checks both directions of the stored associations and requires a drained queue. It serializes generation changes through the site row. Only one verified generation can receive rehearsal work.
- **RECHECK** reads the committed generation in a new read-only transaction. Run it before and after the isolated exercise, including after restore. This check reuses the converter's interpretation. The independent synthetic checker below supplies separate expected answers.
- **RETIRE** requires a drained queue. Stop intake, quiesce all writers, account for held results, recheck and then run `temporal_rehearsal RETIRE`. Retired generations cannot accept work. Retirement retains evidence. To undo the exercise discard the isolated working copy according to the agreed retention policy or restore the preserved database, files, configuration and key together. Do not switch a rehearsal database into ordinary service.

## Intake and filing boundaries

The upload adapter reads a complete, bounded UTF-8 EPSILON v2.3 ORU file before routing. It requires a final segment terminator. Unsupported delimiters, trailers, character encodings and malformed groups fail intake. The file length and existing checksum are checked. A well-framed but incomplete upstream delivery still needs external control totals. A rejected file needs an independently retained original for investigation and retry.

Each PID has a one-based message and patient position. OBR and OBX positions start at one within the relevant parent. MSH-7, OBR-6, OBR-7, OBR-14, OBR-22 and OBX-14 retain separate roles. No report or receipt clock replaces a missing observation. The file is stored once under a generation-specific authenticated digest. Replayed fragments must reproduce the observed report ID, patient, file, source bytes and derived events. CDS mirrors are excluded. Conflicting restrictions withhold the message.

Filing uses the existing transaction boundary. The queue and revision are committed with the intake. The callback must own the latest revision before deleting, deferring or completing the job. A rematch back to the earlier patient still has a different revision. A stale callback cannot complete it. The immediate path also verifies the captured evidence.

For the same patient and accession, the rehearsal orders distinct EPSILON reports by their first delivery. It normalizes segment terminators and ignores only the message time (MSH-7) and control ID (MSH-10) when comparing report content. A resend of the original after a correction stays in the audit trail as `NOT_CURRENT`, even when it arrives in a different file. The correction stays active.

Only a complete set of single, final values with matching patient, code, order, observation, value and unambiguous local seconds can be projected in the rehearsal. A missing or lossy clock, repeated value, incomplete mapping, restricted result or uncertain prior link prevents replacement. Held attempts are recorded separately from filed attempts. No general-purpose clinical release of a hold is implemented. Reconcile holds before any broader exercise. Do not reassign original patient evidence by editing these tables.

The comparison reader accepts up to 256 authorized report IDs from the chart service. In the native MariaDB test, reading one report and reading a full page of 256 reports each took nine SELECT statements. It requires one repeatable-read transaction and checks the current generation, route, source, clinical values and evidence links before returning results. It withholds restricted reports. A missing link, a changed patient or two active filings for one report stops the comparison. The graph counts held and undated rows separately. The latest eligible readings retain ties. A held competitor, undated observation or incomplete history prevents an automatic recency decision. Existing clinical screens, wire formats, reports and dosing logic have no automatic switch to the comparison reader.

## Reproducible checks

Use the repository's native MariaDB test setup with fresh schemas, 32 KiB InnoDB pages, regional time zone tables, `utf8mb4_general_ci` and the pinned JDK. The fixture account must be able to create and remove its own temporary schemas. Set `CARLOS_TEST_MARIADB_URL` to the server URL ending in a slash. Leave the rehearsal environment unset for these tests. The test constructs its own settings. Allow the fixture to start its child JVM with the test classpath. The child uses a synthetic Spring session and the guarded clinical pool on the temporary database.

`EpsilonUploadRoutesUnitTest` exercises the REST request and session identities, internal multipart upload and signed delivery. It uses the file saver, the EPSILON handler and transaction callbacks with mocked persistence. `EpsilonApplicationProbe` starts one layer later at the saved file. It delivers the sixteen reference cases for two charts, grouped by sender configuration. The `local` and `midnight` reports file complete sets. The other fourteen are held for review. They include both Toronto 01:30 readings. Their UTC evidence must retain the one-hour difference even though the legacy chart cannot preserve the offset.

Separate controls reject a two-report file at its second message, then deliver an accepted file twice concurrently. Fresh SQL requires one accepted copy, the exact observed second on the filed row, a held fraction and a drained queue. A separate accession starts at 9.7 and is corrected to 8.1. The probe resends the original alone and again with new transmission fields. It checks that only 9.7 is archived and that the comparison reader still returns 8.1. The checker compares all sixteen rows without using the application parser to compute its expectations. Neither test logs in to a deployed site.

```bash
mvn -Dtest=JdbcConnectorMariaDbIntegrationTest,EpsilonEnvelopeUnitTest,EpsilonFilingProjectionUnitTest,TemporalObservationHistoryUnitTest test
python3 -B scripts/ci/temporal_contract.py
python3 -B scripts/verify-cds-export-source-catalogue.py
python3 -B scripts/schema-contract.py --verify-files
```

For coordinated CDS tests, pass `--test-province bc` to `scripts/ci/run-cds-native-tier.py` alongside each of `--coordinated-shard import`, `--coordinated-shard export` and `--coordinated-shard shared` in the CI build environment. The default is Ontario. This selects the physical schema independently of the interchange profile. The release upgrade and schema refresh runners retain both provinces.

The native probe migrates both provincial schemas twice, exercises a failure at the 17th historical report, restarts and replays. It passes each of the 16 synthetic inputs through complete file parsing, the effective clinical EPSILON parser, capture and a fresh SQL read. The independent `TemporalReview.java --verify` process checks the keyed output. The probe challenges patient routing, altered time, deleted evidence, duplicate claims, stale retries, failed links, archived values and rollback. Its fixture inserts the router's physical rows directly. Authenticated UI, external delivery and real clinic reconciliation still require independent exercises.

Two clean Ubuntu 26.04 builds of [carlos-ctl candidate e53cb83](https://github.com/carlos-emr/carlos-ctl/commit/e53cb83ee762b3387c8b9466984b080aaa21d162) produced identical `carlos-ctl_1.5.1_all.deb` files of 441,064 bytes with SHA-256 `1a7f84d86b67bd46487067dbbce3968f55d9b5d743cdfb2ec2588408ee74c422`. The packaged import and ETL modules matched the source. The candidate combines the release 1.5.1 format-5 import with the temporal checks. Reproduce from a clean archive of the commit with `umask 0027` and `dpkg-buildpackage -us -uc -b`. The tag and published asset remain release-maintainer decisions.

After [#7156](https://github.com/carlos-emr/carlos/pull/7156), fresh MariaDB 11.8.8 databases applied 115 migrations in Ontario and 113 in BC. Both exports matched the physical schema contracts byte for byte. The installed CLI candidate passed all 150 import and schema cases against the application’s format-5 manifests on Ubuntu 26.04.

The local synthetic restore used a full MariaDB dump with binary evidence. The source upload, message, information and routing tables matched before and after conversion. A fresh connection verified the restored generation. Wrong key, changed site revision and one microsecond of time drift each stopped the check. This covers the isolated database only. The [release checklist](release-checklist.csv) still requires site files, measured volumes and timings, independent review, multi-node recovery and clinical and operational decisions.
