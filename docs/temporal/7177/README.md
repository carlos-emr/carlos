# CARLOS EMR date and time normalization for 2026.08

[Investigation #7177](https://github.com/carlos-emr/carlos/issues/7177) follows [phone normalization #7173](https://github.com/carlos-emr/carlos/issues/7173) and [draft PR #7174](https://github.com/carlos-emr/carlos/pull/7174).

**Approved scope.** Establish the field and reader contracts, then implement and rehearse an isolated EPSILON pilot. The additive migration creates seven empty restricted tables. It leaves existing columns and clinical rows untouched. Only a separately configured disposable database can run the new paths. Both live shadow comparisons and clinical activation require separate decisions.

| Review material | Purpose |
| --- | --- |
| [Approved design and seven stages](plan.md) | Storage, DAO queries and value objects, filing, reader compatibility, rollout and recovery |
| [Pilot roles and consumer matrix](pilot.md) | Links to the field registry, current writers, readers, tests and remaining evidence |
| [Rehearsal procedure and limits](rehearsal.md) | Run the converter, verify committed evidence and rehearse recovery on a disposable database |
| [Field inventory](CARLOS-2026.08-temporal-fields.csv) | 2,603 provincial candidates, including 2,122 typed columns across the ON and BC contracts |
| [Reader inventory](CARLOS-2026.08-reader-candidates.csv) | 1,718 path and rule pairs across 1,133 paths. These are search results for review, not confirmed clinical classifications. |
| [Independent storage experiment](storage-probe.md) | Why the SQL value must be checked even when the ORM read appears correct |
| [Synthetic inputs](cases.tsv) and [Java checker](TemporalReview.java) | Proposed precision, offset and uncertainty contract |
| [MariaDB snapshot check](verify_temporal_snapshots.py) | Keyed comparisons in two disposable database versions |
| [Release checklist](release-checklist.csv) | 29 evidence requirements. All remain blocked for the application until demonstrated. |

The [initial review snapshot](https://github.com/carlos-emr/carlos/blob/4705a41edb858ca6b10aaedfc2d9775f7e59dfb1/docs/temporal/7177/plan.md) preserves the original proposal. The current plan groups all seven stages in one CARLOS PR, with one companion CLI PR. The activation criteria still apply. The reader links use the original release snapshot. The field inventory also includes the two provincial phone archive timestamps introduced by #7174 at `07fca47e`. Track implementation progress and evidence on the issue and work PR. All files are provided as reviewable source. From this directory, run `sha256sum -c SHA256SUMS` to check the kit.

## Check the release contract

Run these commands from the repository root with Python 3.10 or newer. The first compares the inventory with both checked-in database contracts and the shipped import profiles. The second tests the checks themselves. Neither opens a database.

```bash
python3 -B scripts/ci/temporal_contract.py
python3 -B -m unittest discover -s scripts/ci -p 'test_temporal_contract.py'
```

The checker compares columns by province, table and name. It checks physical attributes, primary keys, index positions, mapping category, warning flags, required associations and pilot membership. The import comparison checks whether a value expression exists. Review its actual SQL whenever the manifest changes. For a new field, add the reviewed metadata, disposition, handling rule and source commit to the CSV. Keep the approved design snapshot intact and record the reason in the PR.

The reader inventory records the lexical search at the pinned release commit. The checker verifies each link and compares the sorted paths, rules, counts and line references with an independent SHA-256 fingerprint. To refresh that snapshot, verify the locations against the new release tree before updating the pin and fingerprint. The release checklist is a blank template. All 29 gates must stay blocked here. Record decisions and evidence in a separate run copy.

The [lab access list](../../../scripts/ci/temporal-lab-access.tsv) covers the original 93 lab paths plus additional source, query, CDS, wire schema and metadata references. Each line holds a path, matching line count and SHA-256 of the sorted matching lines after trimming. This detects same-count replacements while ignoring indentation and line moves. Generate a candidate separately and inspect the source diff for every affected path.

```bash
candidate=$(mktemp)
python3 -B scripts/ci/temporal_contract.py --print-lab-access > "$candidate"
diff -u scripts/ci/temporal-lab-access.tsv "$candidate"
```

Review new reads, writes and removals before accepting any new fingerprint. Record the event role, authority, access restrictions, relevant tests and compatibility decision. This lexical check can flag comments and declarations. It can miss aliases, dynamic SQL, changes outside matching lines, reordered logic and local reports. Compare actual results independently before changing behaviour.

After an approved kit change, regenerate the manifest from this directory and inspect its diff.

```bash
sha256sum README.md plan.md pilot.md rehearsal.md storage-probe.md CARLOS-2026.08-*.csv cases.tsv TemporalReview.java ParserCheck.java verify_temporal_snapshots.py release-checklist.csv > SHA256SUMS
sha256sum -c SHA256SUMS
```

## Verification kit

For review of `carlos-emr/carlos` at `489299ebf2ff31208d093583673bc5fb3b12df7f` on `release/2026.08`. The proposed policy is provisional until clinical approval. The kit exercises synthetic data only. The standalone kit contains no application migration. The companion application branch includes the schema and rehearsal adapters. It cannot approve a site or replace native release qualification.

## What runs today

1. Use a JDK 25 installation. In the extracted kit directory run the two Java commands below. The first checks the comparison logic, twenty deliberate faults and Toronto time zone rules. The second emits the same sixteen input rows as `cases.tsv`. No libraries or database are required.

```bash
java TemporalReview.java --self-test
java TemporalReview.java --inputs
```

2. To test actual SQL snapshot sensitivity, use a trusted checkout of the release above, Python 3.10 or later and local Docker images `mariadb:11.4` and `mariadb:11.8.8`. Run the next command from the repository root, substituting the extracted kit path. The probe imports three snapshot functions from the checkout. It uses isolated synthetic databases on tmpfs with no network, ports, host mounts or downloads. It never opens a clinic database. It stops each test container on completion.

```bash
python3 -B /path/to/kit/verify_temporal_snapshots.py
```

Both versions should detect a swap, duplicate, deletion and a one-microsecond change with keyed UTC snapshots. The intentionally weaker local-time and unkeyed checks should miss the swap. Failure means the comparison method, database setup or prerequisites must be examined.

The separate Hibernate probe is documented in [storage-probe.md](storage-probe.md). It shows why a second, independent database connection is required even after a successful object round trip.

## Run the application parser comparison

From the CARLOS repository root, compile the production EPSILON parser alongside the independent oracle. The script regression workflow repeats this comparison under UTC, Toronto, Vancouver, Regina and Dawson Creek JVM defaults.

```bash
classes=$(mktemp -d)
javac --release 25 -d "$classes" -sourcepath src/main/java \
  docs/temporal/7177/TemporalReview.java docs/temporal/7177/ParserCheck.java
java -cp "$classes" ParserCheck
```

[ParserCheck](ParserCheck.java) compares status, precision, supplied offset, UTC instant and Toronto day with all 16 literal answers in the independent checker. It reads only synthetic inputs. The adapter never emits a post-filing result file. For the additional tests, run the repository Java suite, including the native MariaDB configuration of `JdbcConnectorMariaDbIntegrationTest`. The native probe uses the disposable test schema created by that test and needs named time zone tables.

Use the pinned development JDK and current MariaDB zone tables. The pilot compares historical and future clocks against reviewed offsets for Toronto, Vancouver, Regina and Dawson Creek. Run `node scripts/measurement-whtr-browser-check.js` with the locked Playwright installation to check the actual measurement JSP script in Chromium. The browser fixture uses synthetic rows without a running clinic.

The native report must include both JDBC URL forms for each of these cases. The release checker verifies the invocation names as well as the total.

- `shouldPreserveUtcMicroseconds_whenWrittenByHibernateAndJdbc` compares the UTC text of committed rows by ID, then checks a fresh ORM read. It covers both statement protocols, strict and permissive SQL, early dates, the 2038 and 2106 boundaries, repeated clocks, nulls and refused writes. The query checks which rows fall on a given day in Toronto and Vancouver. It verifies ordered IDs at both ends of a 23-hour day and a 25-hour day, including both occurrences of 01:30.
- `shouldVerifySiteOnEachBorrow_afterRestoreAndReconnect` tests an isolated configuration row, a stale restore, a dedicated unpooled CDS maintenance connection and the JVM setting after a new physical connection. The validator only reads. The test owns all fixture writes.
- `shouldDetectUtcSession_whenReborrowedForClinicalUse` exercises the CARLOS pool using one physical connection. It detects a UTC session returned to a clinical caller and verifies the reset across four named zones. See the [pilot observations](pilot.md).

## Committed results and remaining end-to-end checks

The native JDBC test `shouldRehearseEpsilonOnBothProvincialSchemas` migrates an empty database for each province. In separate verified generations, it delivers all sixteen cases through the application’s saved-file handler with a synthetic provider session. A fresh read-only connection supplies the persisted accession, patient, order, observation and clock fields to the standalone checker. The [procedure](rehearsal.md) describes the concurrent duplicate, rollback and filing controls and the boundary between this exercise and deployed authentication.

For release qualification repeat the sixteen cases through authenticated upload, filing or explicit hold, commit and fresh read. Use the actual adapters and an independent SQL read. Generate a synthetic `actual.tsv` from persisted results, including unresolved dispositions. Do not construct it from the expected answers or copy the input columns without checking the retained evidence and bindings.

```bash
java TemporalReview.java --verify actual.tsv
```

Exit 0 means the whole fixed synthetic contract matched. Exit 1 indicates a mismatch. Exit 2 indicates an invocation or input file problem. Treat any other nonzero exit, timeout or missing test as a failed run. The comparison accepts row reordering, checks identities and multiplicity, and requires byte-exact field strings. The output file is ASCII TSV with a single header, at most 64 KiB and no extra lines. No real patient or production data is permitted.

### Test adapter contract

The first seven columns are in `cases.tsv`. Append the remaining six in this order. The notation below uses single spaces for readability. In a file use one tab between fields.

```text
case_id patient obr obx value_rep raw source_zone raw_sha256 status precision supplied_offset utc clinic_day
```

- Use each case ID once. `P1` and `P2` are synthetic patient labels, not chart numbers. Map the *observed* patient and source positions back to these fixture labels using an independently maintained fixture map. The OBR, OBX and value repetition positions are one-based. Keep the source envelope identity in the map. Cases with different source-zone rules need separate envelopes or configurations. Do not take a sender zone from the host. Also run a separate physical multi-patient file and repeated-value test.
- `raw` is the original OBX-14 token, OBR-7 absent. A dash denotes a missing field in this fixture. For other columns a dash means unavailable. `raw_sha256` is lowercase SHA-256 over the original ASCII token or a dash for missing input. Use the stored evidence, with the full file, patient fragment and delivery digests checked separately. Hashes here apply only to synthetic data.
- `source_zone` is a trusted IANA sender zone or a dash. `supplied_offset` is the explicitly supplied offset with a colon, including +00:00. Use a dash when the zone rules supplied the offset. `precision` is DAY, HOUR, MINUTE, SECOND, FRACTION_4 or UNKNOWN in this corpus. Preserve trailing fractional digit count separately.
- `status` is RESOLVED, PARTIAL, MISSING, GAP, AMBIGUOUS, INVALID, CONFLICT or ZONE_UNKNOWN. The proposed pilot requires a clock to at least seconds for exact ordering. An offset cannot supply missing precision. An authoritative zone and conflicting offset require review. Only RESOLVED rows have a UTC and clinic day in this test. Calendar-only parts are still present in original evidence and must be tested separately as calendar values.
- `utc` uses Java Instant.toString() and `clinic_day` uses LocalDate.toString() in America/Toronto for resolved rows. As an example, foldA and foldB resolve to 05:30Z and 06:30Z on 2 November 2025. A row with an unresolved time must retain the correct status and a dash in both derived columns.
- The file contains fixed synthetic cases for the reference checker. An independent reader must additionally validate file completeness, exact bytes, partial calendar intervals, patient linkage, links to newly generated IDs and archived IDs, access decisions, visibility, actual clinical outputs and restart behaviour. Use the accompanying checklist. Fixed test answers alone cannot demonstrate production coverage.

## Release evidence

Use one copy of `release-checklist.csv` per build, environment, province and run. Enter the run ID, environment, responsible reviewer, result, evidence reference and disposition. Keep identifiers and clinical details in protected systems. The default state is BLOCKED. A passing reference check does not turn an application gate green. The release verification matrix remains authoritative. An unexecuted test, unsupported configuration or unexplained difference keeps activation blocked.
