# Concurrent eChart Load All on release/2026.08

[Study #7759](https://github.com/carlos-emr/carlos/issues/7759) asks whether
making some clinicians wait to retrieve older notes protects others opening
a chart. The original two trials stopped generating first pages when Load All
finished, and the prototype differed from the merged implementation.

## Decision

**Keep admission off by default.** Limiting concurrent histories protected
first pages in both large-chart bursts. Four active histories cut first-page
p95 by 80% and 68% while Load All p95, including waiting, fell by 20% and 7%.
Two active histories protected first pages even more, but the slowest waiter
spent nearly five seconds in the queue. The best setting depends on the
arrival pattern and how long a clinic can accept a pending request.

No candidate cleared the completion threshold in every comparison. For
example, with large histories 400 ms apart on the reverse run, p95 was
957 ms unrestricted and 1,642 ms at four. There was effectively no waiting
at four in that cell. The difference cannot be attributed to the queue.
Run order, JVM warm-up and variation on the shared host are large enough
to prevent a general recommendation. The first measured cell on each JVM
was especially slow despite the serial warm-up.

### Large-chart burst

Values are p95 milliseconds, **forward / reverse**. A zero here rounds to
less than half a millisecond. Full completion includes waiting.

| Active | First page | Next page | Full wait | Full service | Full completion |
| --- | ---: | ---: | ---: | ---: | ---: |
| Off | 2,538 / 2,483 | 3,084 / 2,633 | 0 / 0 | 5,822 / 6,016 | 5,822 / 6,030 |
| 2 | 305 / 275 | 450 / 310 | 4,879 / 4,551 | 969 / 907 | 5,531 / 5,152 |
| 4 | 516 / 798 | 666 / 796 | 3,482 / 4,488 | 1,764 / 2,125 | 4,641 / 5,585 |
| 8 | 1,697 / 1,109 | 1,063 / 1,134 | 3,410 / 2,258 | 3,661 / 3,500 | 5,527 / 4,883 |

At four, sampled peak active JDBC leases fell from 26 / 28 to 9 / 9
and peak pool waiters from 7 / 8 to 0 / 0. JVM CPU seconds went from
14.20 / 15.30 to 11.93 / 14.11 and GC time from 282 / 346 ms to 105 / 156 ms.
Scheduling lag p95 reached 59 / 47 ms unrestricted versus 7 / 15 ms at four.
Those delays matter, but are small relative to the first-page difference.

### Other workloads and uncertainty

Across 32 cells, all 3,392 scheduled requests succeeded, including 512 full
histories. Combined throughput ranged from 11.96 to 14.33 reads/s. The
[CSV](echart-admission.csv) reports both percentiles and resource use for
every cell. The largest sampling gap was 268 ms.

On the 300-note burst, the unrestricted first-page p95 was 1,779 / 385 ms.
At two it was 215 / 179 ms, but on the second start Load All p95 rose from
778 to 1,403 ms. The smaller limit can trade a shorter foreground delay
for a longer wait on a small chart. At the slower arrival rate, even the
unrestricted small-chart histories finished in 210 / 222 ms at p95.
A cap that rarely engages is a poor explanation for variation in those cells.

For a follow-up, compare two and four against unrestricted after sustained
concurrent warm-up, randomize repeated blocks, and put the generator on
another host. Include a mix of note lengths, links and patient sizes within
each block. Agree on an absolute waiting-time budget with clinicians and
collect enough histories to estimate tail uncertainty before rollout.

## Decision rule

The following screening thresholds were chosen before the measurements.
They are provisional and have no standing as clinical service levels.

- Reduce first-page p95 by at least 20% in the large-chart burst on both starts.
- Keep Load All p95, including waiting, within 10% of unrestricted in every
  matched comparison. Treat a foreground p95 increase over both 10% and 50 ms
  as material. Require all requests to complete correctly.
- Even a passing candidate would need replication at representative clinic
  sizes and an agreed wait budget before changing the package.

## What competes

The driver sits **before** the packaged HTTPS endpoint. One FIFO shared by the
test users dispatches up to 2, 4 or 8 Load All operations at once. The control
dispatches immediately. At most 14 more can wait for up to 60 s. The queue
contains client callbacks, so a waiter holds no Tomcat thread, JDBC connection
or upstream HTTP request. First and next pages bypass the queue entirely.

Each cell uses 21 separate doctor logins and one synthetic chart with 300 or
2,890 signed notes, each a day apart. The first page is 20 notes. Load All
requests the remainder from offset 20 with a limit of 1,000,000. This exercises
the integrated `CaseManagementView` / `viewNotesOpt` read and JSP, including
the batching in #7711. These are short, unlinked notes. The driver verifies
the batch count, offset and exact sequence of saved IDs against the database.
It times retrieval through reading and checking the response, excluding
browser layout and painting.

| Call | Doctors | Arrivals from start of cell |
| --- | ---: | --- |
| Load All | 16 | One each, 25 ms apart (burst) or 400 ms apart (spread) |
| First page | 4 | 72 starting at 250 ms, one every 100 ms, rotating doctors |
| Next 20 | 1 | 18 starting at 300 ms, one every 400 ms |

These are open-loop requests. A slow response can overlap the next scheduled
read for the same foreground doctor. Every cell drains before the next one.
Reversing the entire matrix on a second JVM puts each comparison at the
opposite end of the run. Both starts warm each chart with one first page per
doctor and four sequential histories. The one-second gaps, warm-up, logins
and separate failure controls are outside the measured intervals.

## Installation and functional checks

Tested commit [46524d579fb](https://github.com/carlos-emr/carlos/commit/46524d579fbc9107161ae885797c5a6a58127c70),
including #7710 and #7711, on one disposable Ontario demo. The host quota was
four CPUs with 16 GiB RAM. The JVM saw five processors. MariaDB, nginx,
Tomcat and the driver shared the quota. This includes client-side competition
and local network costs. It does not model WAN latency, a production patient
mix, other clinical workflows or a multi-node installation.

- Ubuntu 26.04, MariaDB 11.8.6, Tomcat 11.0.30, OpenJDK 25.0.5.1, G1,
  2 GiB heap, 32 connections. The two JVM starts shared one database.
- Packaged nginx 1.28.3, TLS, ModSecurity 3.0.17 and CRS 3.3.8.
  The application ran under its service account using the package launcher.
  The test container had no systemd, so services were started directly and
  the migration's stopped-service check used the container process list.
  The local test package omitted DrugRef, the eForm renderer and the
  national address index. No client connected directly to Tomcat.
- Node 24.19.0, Playwright 1.61.1. Each doctor signed in with Chromium.
  The driver used that context's request client with CSRF and no redirects.
  The timed operation is a direct unfiltered POST, without an opening token.
  It excludes the rest of chart startup.

Outside timing, hold the one active slot, fill two waiting places, reject
the next submission, cancel one waiter and retry the rejected request.
With both waiting places occupied, an ordinary read must still succeed.
Remove the remaining original waiter's doctor role before releasing the
slot. The test expects an application-marked 403 with no notes, followed by
a successful complete retry for the other doctor. This checks execution-time
authorization without changing a shared account. Queue expiry is tested
separately without a server.

The installed [Playwright workflow](../../scripts/echart-notes-pagination-retry-playwright-checks.js)
passed all 12 steps. It checks that a pending page finishes before Load All,
a failed page or partial 200 leaves a visible retry, and a filter reset
supersedes the old request. The bounded queue runs in the driver, so this
UI check exercises the integrated release independently. A real admission
layer would still need end-to-end UI coverage of its own overload responses.

## Reading the measurements

[Per-start results](echart-admission.csv) include the two starts separately.
All latencies are nearest-rank milliseconds for successful reads. With 16
histories and 18 next pages per cell, their p95 is the slowest request.
Compare the same size, spacing and start. Percentiles of individual stages
do not add up to the percentile of the total.

- `lag95` measures start time minus planned arrival. Node timers can fire
  a fraction of a millisecond early.
  `wait` runs from submission to dispatch. `service` includes the HTTPS
  round trip, reading the body and validating it. `total` starts at planned
  arrival, including scheduling and queue delays. The driver counts failed
  reads separately and exits unsuccessfully on any failure.
- `requestsPerSec` is successful reads of all kinds divided by wall time
  from the first scheduled request through the last completion. It can be
  nearly constant when the foreground stream outlasts the histories.
- `cpuSec`, `collections` and `gcMs` are differences between the first and
  last in-window Tomcat JVM samples. GC time is the sum reported by the GC
  beans. It is not an estimate of user-visible pauses. The CPU counter
  excludes MariaDB, nginx and the client.
- The optional probe samples active JDBC leases and threads waiting for
  one from the CARLOS data source approximately every 20 ms. `meanActive`
  averages observations, `peakActive` and `peakWaiting` are sampled maxima,
  and `sampleGapMs` includes the edges of each window. Short spikes can be
  missed.

## Reproduce

Use only an isolated, disposable Ontario demo with synthetic data. Complete
the [installed browser setup](../ui-tests/deb-install-validation.md) including
first-login reset, Playwright, the test login variables and local MariaDB
access. Use Node 22 or later, the local HTTPS front door and JDK 25. Run the
following from the checkout, outside the packaged web root.

```sh
dir=scripts/exploratory/echart-admission
node --test scripts/echart-admission.test.js
mkdir -p target/admission
javac -d target/admission "$dir/Probe.java"
echo 'Premain-Class: Probe' > target/admission/manifest
jar cfm target/admission/probe.jar target/admission/manifest -C target/admission Probe.class
```

For each of `forward` and `reverse`, start a **fresh** test JVM. Copy the jar
somewhere readable by the service account. Append
`-javaagent:/path/to/probe.jar=/run/carlos-emr/forward.csv` to
`CARLOS_JAVA_OPTS` on that test instance, changing the filename for the second
start. The sampler requires a new file. It uses public counters and opens no
listener. Wait for readiness, then run the following with the matching order.
Keep the client and server clocks synchronized. Copy the probe file to the
working directory before stopping the JVM if its run directory is ephemeral.

```sh
order=forward
QA_7759_DISPOSABLE=yes node "$dir/run.js" "$order" > "$order.jsonl"
node "$dir/summary.js" "$order.jsonl" "/run/carlos-emr/$order.csv" > "$order-results.csv"
```

Check the exit code and control results before interpreting the CSV. Remove
the probe option and discard the test instance afterwards. No benchmark code
or configuration is installed by CARLOS.

## If a deployment needs admission control

The experiment models one budget across callers. A limit in one browser
cannot protect the clinic. A per-JVM limit of four across three replicas
could admit twelve histories to one database. Scope any future budget to
the shared bottleneck. For a shared database use one logical coordinator
across nodes, with bounded leases and explicit release on every terminal
path. If CPU alone is the constraint, measure per-node limits separately.

Gate only a positively identified full-history operation, before borrowing a
connection or occupying a servlet worker. Ordinary requests share the same
POST action. A path-only proxy limit would also delay first pages and other
chart operations. Avoid storing request bodies, credentials or chart content
in an external queue. Retain a short-lived opaque ticket and re-enter normal
session, CSRF, patient, role and program checks when executing. Drop cancelled,
expired and superseded tickets. Allow a running request to finish before
releasing its slot if server cancellation cannot be confirmed.

Keep the single-chart sequencing from #7697. Backlog overflow and timeout
must surface as a failed load with an explicit retry at the same offset.
Only commit a current response with its complete batch marker (#7685).
Do not silently return an empty success. Provide an off switch that stops
issuing tickets, resolves outstanding waiters explicitly and restores direct
requests. This study adds no runtime switch. Omitting the driver leaves the
current unrestricted behavior intact.
