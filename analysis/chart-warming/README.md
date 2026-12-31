# Should CARLOS warm the day's charts?

Related to #7882 and #7692. **Keep on-demand loading.** The [design review](DESIGN.md)
found no safe advance read contract for this release. The experiment below
estimates opportunities, waste and costs *if* one existed. No application,
packaging, scheduler or default changes.

## Reproduce

Use a disposable Ubuntu 26.04 container with Python 3, OpenJDK 25 and MariaDB 11.8
running on loopback. Check out 4fd5efbe2b840fece125de9ea0b79449945f66b2
for the release resources (or use this branch, which leaves them unchanged).
Place these Maven Central artifacts in a dedicated directory as jars.

- com.github.ben-manes.caffeine:caffeine:3.3.1
- com.zaxxer:HikariCP:7.0.2
- org.mariadb.jdbc:mariadb-java-client:3.5.11
- org.slf4j:slf4j-api:2.0.17 (no logging provider)

From this directory run the following once in the container. Destroy the
container afterwards. The fixture creates a local account with SELECT only
on generated data. The replay takes no patient input.

```sh
REPLAY_PASSWORD=$(mariadb -N -B < fixture.sql) || exit 1
export REPLAY_PASSWORD
LIBS=/libs sh run.sh > results.csv
unset REPLAY_PASSWORD
python3 summarize.py < results.csv
```

One fresh JVM per arm and size, 128–256 MiB heap, six pool connections,
one cold and five subsequent days per JVM. MariaDB stays up. Each day starts
with an empty patient cache. Run 0 includes first-use costs after pool startup.
The subsequent runs retain JVM and bundle state. They can still include JIT.
The runs share a host with other work during testing. Treat timing
as exploratory. Compare counts first.

## Workload and interpretation

Clinic-local virtual minutes, 07:30–16:30 inclusive. Four providers start
together at 08:00 then every 90 or 30 minutes. There are 16 or 64 distinct
patients plus a return, a duplicate trigger, one cancellation, one walk-in,
one remote visit, one move, new bookings, late arrivals and no-shows.
See day() and Visit for the deterministic trace. Ordinary bookings are known
at 07:00. Typical opens are two minutes after the slot and six after arrival.
One advance grant is absent, one is revoked, two generations change and a
provider changes. These are synthetic transitions, not CARLOS security tests.
The fixture projects 16, 256 or 2,048 revision rows in the DAO's order.
Each open checks latest IDs and metadata against a formula. No real charts
are opened. The fixture models version changes by key, without writing data.

A reads on demand. B moves the first English bundle lookup ahead of opens.
C–E include B. C scans the morning snapshot once in appointment order.
D15/D5 prepare once at window entry or later booking. E uses arrival or
selection one minute before opening for remote and walk-in visits. A single
worker finishes preparation before that minute's concurrent opens. It skips
under pool, JVM heap or process CPU pressure. This is optimistic about lead
time and cannot measure concurrent interference from a real worker. Entries
are single-use, limited to 64 and expire after 20 virtual minutes. Each day
adds 37 unrelated large-index reads, one every 15 minutes.

The CSV reports nearest-rank per-day percentiles in microseconds. Opens time
the bundle lookup, index retrieval and fixture checks. AM and PM are the first
completed opens in each half-day. Probe measures the unrelated query, pool
measures connection acquisition. SQL counts fixture SELECTs including probes
and preparation. CPU is JVM process time, excluding MariaDB. Wall time is for
compressed replay, so opens × 1,000,000 / wall_us gives replay opens/second.
Heap sums pool peaks (an upper bound), RSS is process high-water, GC counts
collections. Peak rows measure cache occupancy, not retained heap bytes.
Unused includes invalidations. Duplicates are coalesced triggers.

The summary script prints patient count, arm, loads, hits, PM hits, unused,
SQL, CPU, open p50/p95, probe p95 and cold prime/AM times in that order.

## Results

[All 72 days](results.csv). Medians of five subsequent runs, including the
median of per-day p95s. Times in microseconds, except CPU in milliseconds.
Small and busy days completed 14 and 58 opens respectively. No SQL failures.

| Patients | Arm | Loads | Hits (PM) | Unused | SQL | CPU | Open p50 | Open p95 | Probe p95 |
|---:|:---|---:|---:|---:|---:|---:|---:|---:|---:|
|16|A|0|0|0|51|560|2999|9982|18129|
|16|B|0|0|0|51|580|2532|13604|17279|
|16|C|13|0|13|64|710|3171|16505|16700|
|16|D15|16|8 (5)|8|59|460|960|9285|16068|
|16|D5|16|8 (5)|8|59|780|210|13000|16544|
|16|E|15|10 (5)|5|56|1080|217|10870|21067|
|64|A|0|0|0|95|520|3408|16438|19517|
|64|B|0|0|0|95|470|4006|14474|17132|
|64|C|58|0|58|153|620|2311|7763|9852|
|64|D15|64|47 (27)|17|112|430|106|4340|9595|
|64|D5|64|47 (27)|17|112|350|122|4116|8127|
|64|E|59|54 (30)|5|100|430|91|2338|13788|

C expires before the first slot by construction. Even an eight-hour lifetime
from 07:30 would miss the last slot and repeat. Longer retention would require
the same freshness guarantees. Both rolling windows cover the same opens
because the late visits exceed both lifetimes. A move three minutes before the
original booking invalidates an extra load in both windows. E wastes five loads on changes
including cancellation and revocation. Busy-day utilization reaches 54/59
(92%). Each load costs one SELECT and can displace at most one, so SQL breaks
even only at 100% before generation checks. With validation cost V per hit,
load cost L and avoided cost S, break-even is L/(S−V) if S exceeds V.
Including probes, busy B costs 1.64 queries and 8.10 JVM ms per completed
open, C 2.64 and 10.69, D15 1.93 and 7.41, D5 1.93 and 6.03, E 1.72 and
7.41. CPU and probe tails vary considerably, including between D arms doing
identical SQL. Do not infer CPU savings or acceptable contention.

Cold B moves 222/385 ms (small/busy) of bundle work ahead of the first
completion, versus A's first completions at 426/460 ms. This isolated JVM
starts without login or schedule rendering, either of which could have
already loaded the bundle. There is no case here for additional priming.

## Remaining release evidence

These are index retrievals, not click-to-usable notes or sidebar timings.
No installed application measurements of schedule/events, poll p95, chart
throughput, permissions, content, audits, retained bytes or unrelated user
impact are claimed. The branch still calls getWarnings per patient. Repeat
with the same #7862 optimization across arms, real authorization and version
checks, and a separate audit action before considering a pilot. Compare the
first visible, interactive #encMainDiv note and completion of expected panels
from an actual synthetic clinician click against A. Reject any mismatch,
stale answer, missed audit or regression in unrelated traffic. Until then
keep advance reads disabled and #7882 open.
