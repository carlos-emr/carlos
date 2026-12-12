# CARLOS date and time normalization for 2026.08

[Investigation #7177](https://github.com/carlos-emr/carlos/issues/7177) follows [phone normalization #7173](https://github.com/carlos-emr/carlos/issues/7173) and [draft PR #7174](https://github.com/carlos-emr/carlos/pull/7174).

**Approved scope.** Establish the field and reader contracts, then implement and rehearse an isolated EPSILON pilot. Keep existing clinical behaviour, schema and patient data unchanged in this first step. Both live shadow comparisons and clinical activation require separate decisions.

| Review material | Purpose |
| --- | --- |
| [Approved design and seven stages](plan.md) | Storage, DAO queries and value objects, filing, reader compatibility, rollout and recovery |
| [Field inventory](CARLOS-2026.08-temporal-fields.csv) | 2,579 provincial candidates, including 2,100 typed columns across the ON and BC contracts |
| [Reader inventory](CARLOS-2026.08-reader-candidates.csv) | 1,718 path and rule pairs across 1,133 paths. These are search results for review, not confirmed clinical classifications. |
| [Independent storage experiment](storage-probe.md) | Why the SQL value must be checked even when the ORM read appears correct |
| [Synthetic inputs](cases.tsv) and [Java checker](TemporalReview.java) | Proposed precision, offset and uncertainty contract |
| [MariaDB snapshot check](verify_temporal_snapshots.py) | Keyed comparisons in two disposable database versions |
| [Release checklist](release-checklist.csv) | 29 evidence requirements. All remain blocked for the application until demonstrated. |

The plan is the approved review snapshot. Its activation criteria still apply. The inventories refer to the pinned release commit. Track implementation progress and evidence on the issue and work PR. All files are provided as reviewable source. From this directory, run `sha256sum -c SHA256SUMS` to check the kit.

## Verification kit

For review of `carlos-emr/carlos` at `489299ebf2ff31208d093583673bc5fb3b12df7f` on `release/2026.08`. The proposed policy is provisional until clinical approval. The kit exercises synthetic data only. It contains no application migration. It cannot approve a site or replace native release qualification.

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

## What needs the future CARLOS integration test

Run the sixteen cases through the implemented upload, filing or explicit hold, commit and fresh read. Use the actual adapters and an independent SQL read. Generate a synthetic `actual.tsv` from persisted results, including unresolved dispositions. Do not construct it from the expected answers or copy the input columns without checking the retained evidence and bindings.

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
