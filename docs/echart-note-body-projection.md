# Reading selected eChart note bodies

Investigation [#7771](https://github.com/carlos-emr/carlos/issues/7771) for
[the chart CPU study](https://github.com/carlos-emr/carlos/issues/7692).
The control is [46524d579fb](https://github.com/carlos-emr/carlos/tree/46524d579fbc9107161ae885797c5a6a58127c70)
on `release/2026.08`, including #7700, #7710 and #7711.

## Decision

Pursue a **local eChart Load All** projection in a separate implementation.
With eight concurrent clients on the large chart, HTTP workers allocated
24.7 MiB less per response. The captured HTML was byte-identical.
Combined Tomcat and MariaDB CPU fell from 1,473 to 1,220 ms
per completion (17%). Throughput rose from 2.35 to 2.81 histories/s. The
projection reduced combined CPU in all four pairs at eight clients and
three of four at one client. The remaining serial pair used 4% more CPU
with the projection. Keep the ordinary page path for now. First-page
p95 rose in all four pooled cases despite lower CPU in the fetch.

Use a typed, read-only result with a dedicated display adapter. Keep the
current editor fallback, including the UUID and author captured with the
body. Route only the explicit whole-history operation through it. Do not
infer a production row threshold from two charts. Repeat on independent JVM
starts, with distinct targets, provider mixes and the packaged front door
before rollout. This spike changes no runtime behavior.

## Whole requests

Paired measurements show **control (A) / projection (B)**. The ordinary
chart had 289 stored rows and the large chart had 2,890. MiB measures
mean HTTP worker allocation per response. Process CPU is mean milliseconds per completion. The two
latency columns are elapsed milliseconds. Each side has 96 responses per
row, except 64 for each large Load All row.

| Chart, page × clients | MiB | Tomcat ms | MariaDB ms | p50 ms | p95 ms | Responses/s |
| --- | --- | --- | --- | --- | --- | --- |
| ordinary first ×1 | 9.61/9.39 | 112.8/126.6 | 47.3/49.5 | 222/237 | 322/345 | 4.35/4.04 |
| ordinary first ×8 | 9.61/9.45 | 152.1/131.3 | 65.5/63.8 | 611/544 | 769/878 | 12.15/13.26 |
| ordinary next ×1 | 9.16/8.89 | 80.5/77.6 | 46.1/47.9 | 188/195 | 295/292 | 5.20/5.00 |
| ordinary next ×8 | 9.16/8.89 | 118.5/140.7 | 63.8/65.7 | 557/599 | 777/930 | 13.12/12.16 |
| ordinary all ×1 | 22.38/19.83 | 227.9/330.1 | 58.7/56.7 | 319/313 | 497/462 | 3.01/3.04 |
| ordinary all ×8 | 22.37/19.81 | 344.6/327.4 | 102.3/95.9 | 1092/995 | 1571/1531 | 6.81/7.26 |
| large first ×1 | 26.58/26.36 | 143.7/134.8 | 51.0/51.0 | 251/255 | 380/402 | 3.77/3.73 |
| large first ×8 | 26.58/26.36 | 227.9/221.6 | 79.1/75.3 | 804/758 | 1007/1074 | 9.34/9.64 |
| large next ×1 | 26.13/25.86 | 137.0/102.1 | 47.6/44.8 | 217/197 | 332/264 | 4.41/4.95 |
| large next ×8 | 26.12/25.86 | 210.1/181.8 | 75.8/73.6 | 747/701 | 1076/890 | 9.83/10.55 |
| large all ×1 | 122.33/97.51 | 522.8/434.5 | 185.0/161.7 | 705/608 | 964/875 | 1.34/1.51 |
| large all ×8 | 122.33/97.66 | 1108.9/925.0 | 364.2/294.7 | 3180/2669 | 3581/3222 | 2.35/2.81 |

## Inside the selected body fetch

The first three columns after the workload are means around the local
DAO call, including transaction, JDBC and ORM work. CPU here is current
thread CPU. The last three columns count pairs favoring the projection
for DAO CPU, combined process CPU and HTTP p95 respectively. Each block
has only 16 or 24 observations, so a block p95 is especially sensitive to
a single pause. Whole-process CPU includes GC, JIT and background jobs.
For example, serial ordinary Load All used more Tomcat CPU despite
lower worker CPU in the fetch. These runs cannot isolate why.

| Chart, page × clients | DAO MiB | DAO CPU ms | DAO wall ms | Less DAO CPU | Less process CPU | Lower p95 |
| --- | --- | --- | --- | --- | --- | --- |
| ordinary first ×1 | 0.38/0.16 | 3.12/1.78 | 7.03/4.58 | 4/4 | 1/4 | 1/4 |
| ordinary first ×8 | 0.38/0.16 | 3.75/1.68 | 15.37/10.98 | 4/4 | 3/4 | 2/4 |
| ordinary next ×1 | 0.48/0.20 | 2.59/1.46 | 6.00/4.34 | 4/4 | 2/4 | 2/4 |
| ordinary next ×8 | 0.48/0.20 | 4.47/2.38 | 18.56/12.35 | 4/4 | 1/4 | 0/4 |
| ordinary all ×1 | 4.66/2.10 | 22.72/7.88 | 33.75/14.54 | 4/4 | 1/4 | 2/4 |
| ordinary all ×8 | 4.66/2.10 | 45.34/13.21 | 112.06/48.98 | 4/4 | 3/4 | 4/4 |
| large first ×1 | 0.38/0.17 | 2.49/1.31 | 6.59/4.26 | 4/4 | 2/4 | 2/4 |
| large first ×8 | 0.38/0.17 | 3.97/2.13 | 17.45/11.63 | 4/4 | 2/4 | 3/4 |
| large next ×1 | 0.47/0.20 | 2.36/1.21 | 5.61/3.70 | 4/4 | 3/4 | 3/4 |
| large next ×8 | 0.47/0.20 | 3.98/2.07 | 19.96/11.89 | 4/4 | 3/4 | 3/4 |
| large all ×1 | 45.51/20.69 | 124.74/46.26 | 183.77/78.79 | 4/4 | 3/4 | 4/4 |
| large all ×8 | 45.51/20.69 | 277.16/94.38 | 763.26/286.01 | 4/4 | 4/4 | 4/4 |

## SQL and conversion cost

The body SELECT shrank from 54 columns to 12. Each case had one such SELECT
and identical, unique sets of returned local IDs. The first 20 entries
included five other items. Load All had 271 or 2,485 total timeline entries.
Count SELECTs in a separate, warmed general-log capture. Replay only the
body SELECT for row counts, transfer and execution time.

| Chart | Request | SELECTs | Local rows | Body result bytes A/B | Server ms A/B |
| --- | --- | --- | --- | --- | --- |
| Ordinary | First | 34 | 15 | 15,142/5,076 | 0.21/0.10 |
| Ordinary | Next | 34 | 20 | 18,805/6,115 | 0.26/0.13 |
| Ordinary | All | 35 | 246 | 283,216/119,865 | 2.95/1.22 |
| Large | First | 34 | 15 | 15,142/5,304 | 0.21/0.11 |
| Large | Next | 34 | 20 | 18,848/6,747 | 0.27/0.13 |
| Large | All | 47 | 2,460 | 2,792,407/1,186,338 | 20.64/10.65 |

- Server time is median MariaDB `ANALYZE FORMAT=JSON`
  `query_block.r_total_time_ms` over 20 alternating pairs after four warmups.
  Bytes are session `Bytes_sent` deltas less the cost of an empty measurement
  using adjacent status reads. They include result metadata and protocol
  traffic. The uncompressed large HTML response was identical at 6,853,913
  bytes in the capture.
- Separately replay the large body SQL through `MariaDbCompatibilityDriver`
  in ABBA order, 32 iterations per block, dropping the first 12. Median
  buffered `executeQuery` wall time was 73.6/30.2 ms. This includes server,
  transfer and client buffering. Reading **only** temporal columns with
  JDBC date and timestamp getters took 63.5/10.5 ms of thread CPU and
  allocated 30.6/5.9 MiB. The control returns six date/time columns,
  including provider fields, versus just observation time. This loop reads
  every row even when Hibernate might reuse a provider. Do not add these
  standalone measurements to the DAO figures.
- A separate JFR profile used eight waves of four large histories per path
  with 256-frame stacks. Of 1,817/1,409 HTTP worker execution samples, 538/216
  contained the body DAO method. Classifying those stacks once each,
  temporal driver work accounted for 139/58, other MariaDB driver work
  237/106, remaining stacks with Hibernate 160/46, and other work 2/6.
  This counts driver frames first, including the compatibility adapter. The
  Hibernate category includes query processing and mapping. Truncation
  affected 31/28 worker samples. Sampling indicates where cost moved,
  without isolating exact hydration time.

## Equivalence checks and limits

All 2,176 timed responses passed the per-session byte comparison and batch
checks, with zero request failures. For the captures above, the multiset
of SELECTs outside the body fetch matched. Session setup and transaction
statements varied. Repeat captures if unrelated jobs overlap. One large
control capture included OneID cleanup and CDS job polling, so we repeated
the large captures with the chart idle between requests.

Additional untimed comparisons used the enlarged chart with these fixtures.

- An unsigned draft with a null UUID, null locks, blank UUID, missing
  provider, non-ASCII and escaped text, encounter duration and a drug
  annotation. Verify the prescription link as well as existing document,
  email, issue and revision markup. The schema requires a provider number,
  so the missing-provider case used a number absent from the directory.
- Enable group notes. Share an exact revision from another chart and add a
  newer unshared revision. Only the shared text appeared.
- Pause between the body and editor reads. Commit a body and UUID change
  on a second connection, release the reader and restore the fixture
  between paths. Both in-flight renders agreed and contained the old body.
  Each next request saw the new body. The in-flight HTML differed from the
  pre-edit snapshot. The existing fallback reads editors separately.
  A single snapshot across queries is still not guaranteed.
- Add a patient-specific `_eChart` denial for the logged-in provider.
  Both returned HTTP 403 with no batch and no body fetch. Remove it and
  compare the restored response. No new rows appeared in the database
  `log` table around either the allowed or denied requests. Tomcat logged
  the authorization refusals. This checks this action's immediate effects,
  excluding login, chart opening and asynchronous audit destinations.

These additional checks matched within each JVM time zone, America/Toronto
and UTC. The fixture included a valid pre-transition wall time on 8 March
2026. The invalid spring-forward time encountered during setup is described
below. This tests the rendered fragments and the current access checks for
one demo role. It does not cover every role, write workflow or legacy date.

## What the timeline reads

`CaseManagementView2Action.viewNotesOpt` checks patient access to both
`_eChart` and `_casemgmt.notes`, program domain and live roles.
`DefaultNoteService.findNotes` reads headers in update time and ID order,
keeps the latest per nonblank UUID, mixes in other entry types, sorts,
filters and slices. This study starts **after** that work (#6752).

| Consumer | Data needed from local bodies |
| --- | --- |
| `indexNotes`, `takeNote`, `ChartNoteLinkLoader` | Note ID. The ordered slice determines display order, irrespective of SQL row order. The latest link, email checks and document targets are separate reads. |
| `NoteDisplayLocal` | Signed flag, lock and provider number for editability. Null lock means unlocked. The selected page supplies issues, CPP flags and descriptions. |
| `getTimelineEditors` | ID, UUID and recorded provider number. Blank or absent UUIDs use the author. A changed key can trigger a fallback using the body snapshot. Keep this query unchanged (#7758). |
| `ChartNotesAjax.jsp` | Body, observation timestamp, encounter type, optional encounter hours and minutes, ID, signed state, provider number and revision. Editor labels come from the editor list. The history link displays the mapped UUID count, including its existing null semantics. |

The control loads a managed note and left-joined author, including history,
update time, earliest update by UUID, program and role names and provider
columns. The JSP neither renders that author object nor reads the historical
text to show a revision. CPP extensions are already lazy here. Prescription
annotations need the latest link and the note’s demographic number for
`loadLinkedPrescription` to look up the drug in the correct patient record.
Keep the observation timestamp on the same Hibernate mapping to preserve
date formatting.

Do not change the contract of `getNotes(List<Long>)` globally.
`visibleGroupNotes` reads full notes **before** authorization and pagination.
It needs the reporter role and owner, and can show repeated links to an
exact, superseded revision. REST `NotesService` and
`ChartSpaceNoteSearchLoader` also use `findNotes` and read provider names.

## Reproducing the comparison

Use a disposable instance with synthetic data only. Build the pinned WAR,
then use two paths in a private test deployment. Keep the same DAO transaction
boundary. A calls `CaseManagementNoteDAOImpl.getNotes(localNoteIds)`.
For B, replace just that call for `viewNotesOpt` with the following HQL,
binding the same list and returning an empty list for no IDs.

```sql
select n.id, n.note, n.observation_date, n.providerNo, n.signed, n.locked,
       n.encounter_type, n.uuid, n.revision, n.hourOfEncounterTime, n.minuteOfEncounterTime,
       n.demographic_no
from CaseManagementNote n where n.id in :ids
```

The experiment copied each `Object[]` into a fresh, unmanaged
`CaseManagementNote` via the corresponding setters. Use
`Boolean.TRUE.equals(row[5])` for the nullable lock. Keep the existing ID
matching, editors, issue and target batches and JSP. These incomplete objects
are only a measurement adapter. Never persist them, put them in the session
or expose them through the shared service to other callers.

### Workload

- JDK 25.0.3, Tomcat 11.0.24, fixed 2 GiB G1 heap, America/Toronto,
  Hibernate 7.4.14.Final and the WAR's MariaDB 3.5.11 driver. The Debian 13
  host and Ubuntu 26.04 MariaDB 11.8.6 container shared four CPU equivalents
  and 16 GiB. The database used a 1 GiB InnoDB buffer pool and 32 MiB
  temporary table limits.
- Load the [Ontario devcontainer fixture](../.devcontainer/db/scripts/populate_db.sh).
  Measure chart 1 as shipped. Then make nine more copies of its 289 rows in
  the same chart. For copy number *i* (1–9), add 10,000 × *i* to note IDs,
  move observation and update dates back *i* days, and replace each nonblank
  UUID with `MD5(CONCAT(i, uuid))` to preserve chains within each copy.
  One synthetic copy landed in the missing Toronto DST hour on 10 March
  2024. Both paths returned HTTP 500 in the common header read at 02:41:38
  before timing. Move that copy’s observation and update times to 03:41:38.
  Duplicate issue memberships, note links and extensions against the new
  IDs. Keep the original link targets. This stresses the body fetch with
  repeated content and a small author set.
- Open the chart with Playwright in eight separate sessions of the demo
  doctor. Replay each session's authenticated `CaseManagementView` POST on
  loopback, omitting the one-use `formOpening`. Keep chart context and
  request verification intact. Use `method=viewNotesOpt` with
  `(offset, numToReturn)` of `(0, 20)`, `(20, 20)` and `(0, 1000000)`.
  The last measures a whole history starting at zero. A browser that already
  appended a page can request a smaller remainder.
- Compare the entire uncompressed HTML within each session, including
  ordered IDs, links, editor controls and the trailing batch marker. Reject
  redirects, errors, empty batches, wrong offsets and changed response
  hashes. Each session has its own reference because locks and chart
  context can differ.
- Warm each case with 16 requests per path at eight clients after the
  reference checks. Run closed-loop blocks at one and eight clients in
  four pairs per case and concurrency, in order AB, BA, BA, AB.
  Use 24 requests per block except 16 for large Load All. Time from POST
  through the last byte, with no general logging or profiler in timed runs.
- Pool nearest-rank latencies. Divide completed responses by summed block
  wall time for throughput. Include response verification in block time.
  Divide Tomcat and MariaDB process user plus system CPU deltas from
  `/proc` by completions. Measure current-thread allocated bytes around
  the synchronous servlet chain and again around the DAO call using
  `ThreadMXBean`. These counts measure allocation traffic on that thread.
  They cannot measure retained heap or work on other threads.
