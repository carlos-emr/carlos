# Report connection lease lifetime — release/2026.08

A long-running query or a pause between SQL calls does not give another
borrower permission to take a connection. HikariCP leaves it with the owner.
A waiting borrower can time out after `db_max_wait` milliseconds. Report by
Template keeps its own deadline (30 seconds by default, up to 300 seconds).
A leak warning after `db_leak_detection_threshold_ms` milliseconds does not
cancel a query or return a connection.

The pool ignores `db_remove_abandoned`, `db_remove_abandoned_timeout` and
`db_log_abandoned`. Debian upgrades preserve existing site settings, including
15-second and 360-second overrides. See the [release notes](../release-notes-2026.08.md#jdbc-and-packaged-installation)
for migration guidance.

## Ownership and shutdown

Each web or CLI datasource owns its outstanding leases. Returning a lease,
aborting it, invalidating it and shutting down its pool compete for the same
claim. Detaching a streaming report removes it from request cleanup only.
The datasource retains it until return or shutdown. A thread caches its
request index weakly so an empty index cannot keep a stopped web application
loaded. The pool registry and the active request index both hold live loans
strongly.

The first initialization attempt freezes the settings. A failed attempt can
retry with those settings. CDS admission is installed separately after the
schema check. Shutdown rejects new handoffs and disposes of a late initializer.
An already claimed return completes before the pool detaches its entries.
Unclaimed loans are aborted, physically closed and evicted while Hikari still
owns the entry. Closing an old lease again cannot reset the next session.
A five-second wait bounds each call to `close()`. A timeout reports an
incomplete drain. The cleanup worker retains ownership and a repeated
`close()` observes its result.

On ordinary return the lease closes any outstanding native binary statements
and finishes CDS cleanup. The return policy inspects physical auto-commit,
rolls back a manual transaction, restores auto-commit and lets Hikari finish
resetting the session. This covers large writes and vendor calls outside
Hikari's dirty tracking. A failed reset requires eviction. If discard cannot
be confirmed, the lease remains tracked for another discard attempt.
Cancellation while restoring SQL mode after a commit can leave the write
committed. Reconcile the outcome before retrying any application operation.

## HikariCP 7.0.2 upgrade checks

- `CarlosConnectionCheckout` starts one monotonic deadline. A cold caller
  or an extra-validation caller waits for a worker. A semaphore limits cold
  initialization to one. A warm web caller uses `HikariDataSource.getConnection()`
  directly under the bridge's checkout scope. No code writes a shared wait
  or casts the pool management bean.
- Hikari can call the driver's timeout setter, JDBC4 ping and timeout restore
  during a borrow, and can close an entry inline when its closer is full.
  The bridge bounds those calls and keeps a late validation's proxy out of
  circulation until completion and restoration. Recheck the order with the
  aged, interrupted, saturated-closer and late-handoff tests on every upgrade.
  A driver `Error` must reach the caller after the failed entry is evicted.
- The bridge uses Hikari's proxy type to recognize a pooled handle,
  `unwrap(Connection.class)` to inspect the actual session, and
  `SQLExceptionOverride` to evict on reset failure. Only the issuing
  datasource can authorize eviction. The one-slot tests also verify that
  a different pool cannot invalidate a loan.
- Run the forked shutdown tests with and without throwable stack traces.
  Failure detection must remain independent of exception stack frames.

## Regression coverage

`ReportConnectionLeaseIntegrationTest` loads the production datasource bean
and pool defaults. It puts a three-connection pool under pressure 16 seconds
after observing a 25-second query. All three connections must remain active
and the report must finish within its own deadline. A second case holds an
uncommitted transaction in a one-connection pool. After another borrower times
out, the original owner must still be able to commit on the same session.
The MariaDB gate requires all sixteen cases, including rollback with unread
streaming write results. They also check that request cleanup
respects a cursor transferred to asynchronous cleanup, invalidated connections
leave the pool, and retained CDS binary reads stop working once a lease closes.
Shutdown tests stop the pool with an active lease in the default state and
with changes to auto-commit, isolation or read-only mode. The physical session
and child handles must close, and repeated lease closure must be harmless.

## Checkout selection for #7533

Keep the warm caller-thread path. A worker per acquisition consistently
increased warm checkout latency and allocation. Direct synchronous Hikari
cannot enforce the deadline when a driver stalls. In a separate one-slot
control a simulated 700 ms ping took 703 ms with a 300 ms Hikari wait.
CARLOS timed out in 310 ms and recovered the slot. Hikari's leak task
records the thread that acquired its proxy. The warm path keeps that
stack on the request thread. For startup and extra validation, enable
CARLOS acquisition tracing when diagnosing callers.

### Measured comparison

The screening series used the pool at `eca6acce` and two scratch variants
on an isolated classpath with Spring 7.0.9 and stubs for unrelated services.
Across three rotated JVMs per variant, the median warm throughput was
32,413/s for the existing caller path and 4,773/s for the worker.
The second series below repeats the choice against the compiled candidate
at `d16ea768`. It uses JDK 25, HikariCP 7.0.2, Connector/J 3.5.11, Spring
7.0.11, a disposable MariaDB 11.8.9 server with 32 KiB pages, and 384 MiB
fixed heaps. The test factory connects directly to the synthetic database.
All variants keep lease, child and return handling. Only the checkout path
varies. The alternatives are confined to the benchmark.

- **Caller** uses the candidate's public Hikari checkout with the bounded
  validation adapter. **Worker** runs acquisition on a new virtual thread
  and waits on the caller's deadline. **Direct** calls Hikari synchronously.
- Four slots, four idle connections, 60 s leak warning and no acquisition
  tracing. The wait is 20 s with a 5 s validation timeout. The CDS profile
  enables an additional ping with a 30 s wait and 10 s validation timeout.
- One client measures checkout plus close and a separate single-row read.
  Four clients run parallel single-row reads, 1,000-row reads, Spring JDBC
  transactions, streaming reads with a fetch size of 50, and CDS validation.
  Saturation uses 12 clients. The aged case has one client idle 560 ms
  before each request. Its throughput includes that pause and its six
  measured observations per fork are a smoke check only.
- Each variant warms up for half the measured operation count. JVM launch
  order rotates caller/worker/direct, worker/direct/caller, direct/caller/worker.
  Each cell is the median of the three per-fork statistics. Times are
  microseconds. Allocation uses the JVM-wide thread allocation counter.
  The host also ran builds and tests. These figures are directional.
  No site-specific latency or throughput target was available.

| Workload | Path | Requests/s | Checkout p50 / p95 / p99 | Request p50 / p95 / p99 | Bytes/request |
| --- | --- | ---: | ---: | ---: | ---: |
| checkout | caller | 56535.1 | 3.9 / 8.0 / 52.0 | 5.5 / 10.8 / 93.1 | 1680 |
| checkout | worker | 12885.3 | 9.1 / 102.1 / 969.6 | 10.1 / 113.5 / 976.0 | 2249 |
| checkout | direct | 38076.4 | 2.2 / 19.7 / 197.1 | 3.2 / 22.5 / 262.8 | 1546 |
| single | caller | 1575.7 | 10.4 / 54.4 / 205.9 | 220.3 / 2417.3 / 6414.8 | 2321 |
| single | worker | 742.0 | 47.6 / 713.1 / 5819.5 | 245.4 / 5240.7 / 20064.6 | 2833 |
| single | direct | 1739.6 | 6.5 / 44.9 / 260.2 | 167.4 / 1817.6 / 6965.0 | 2155 |
| parallel | caller | 1700.8 | 10.4 / 74.8 / 299.4 | 377.8 / 6728.2 / 23985.4 | 2350 |
| parallel | worker | 3176.9 | 72.8 / 710.6 / 3561.6 | 313.5 / 4429.1 / 20305.8 | 2786 |
| parallel | direct | 2537.6 | 7.8 / 90.8 / 746.2 | 327.8 / 4075.5 / 16881.8 | 2181 |
| saturated | caller | 3404.5 | 18.5 / 12237.2 / 44591.2 | 502.8 / 16450.8 / 47253.5 | 2430 |
| saturated | worker | 1544.1 | 2150.3 / 24763.9 / 41023.3 | 3399.1 / 29159.9 / 47942.4 | 3595 |
| saturated | direct | 3773.3 | 15.7 / 11115.5 / 41325.8 | 529.8 / 14719.5 / 43893.8 | 2267 |
| read | caller | 1026.6 | 16.0 / 92.6 / 1039.4 | 1168.1 / 11504.7 / 30398.1 | 36638 |
| read | worker | 770.3 | 152.5 / 3662.6 / 15968.1 | 1356.6 / 19382.7 / 36887.2 | 37078 |
| read | direct | 1593.5 | 15.3 / 68.7 / 435.1 | 1243.9 / 6251.5 / 20310.0 | 36494 |
| spring | caller | 1127.3 | 21.2 / 127.3 / 540.6 | 1358.7 / 9761.1 / 27398.7 | 3278 |
| spring | worker | 770.3 | 80.0 / 2396.6 / 7847.8 | 1891.6 / 20840.1 / 36389.7 | 3748 |
| spring | direct | 1913.7 | 17.7 / 98.5 / 467.4 | 918.1 / 6521.0 / 22579.7 | 3089 |
| stream | caller | 851.9 | 18.4 / 88.0 / 429.3 | 2106.2 / 16801.3 / 29932.6 | 26547 |
| stream | worker | 857.6 | 174.4 / 3709.9 / 20199.1 | 1539.7 / 14926.9 / 31113.9 | 27106 |
| stream | direct | 1505.4 | 18.1 / 91.5 / 404.9 | 892.0 / 8607.8 / 25858.4 | 26414 |
| cds | caller | 984.6 | 712.7 / 8488.2 / 21128.1 | 1463.7 / 13627.2 / 26874.5 | 6131 |
| cds | worker | 937.1 | 741.0 / 9761.8 / 28851.3 | 1296.9 / 14702.2 / 33827.4 | 5572 |
| cds | direct | 3001.8 | 215.7 / 2260.9 / 6482.1 | 499.1 / 4489.3 / 14593.8 | 2221 |
| aged | caller | 1.7 | 6010.0 / 13310.3 / 13310.3 | 8853.8 / 19308.2 / 19308.2 | 6922 |
| aged | worker | 1.7 | 3023.1 / 8198.8 / 8198.8 | 8737.0 / 27706.1 / 27706.1 | 6433 |
| aged | direct | 1.8 | 860.5 / 3750.7 / 3750.7 | 1501.1 / 5520.3 / 5520.3 | 3132 |

All 438,354 measured requests in the second series completed without a
checkout timeout. Every workload ended with four idle slots, no active
loans and no waiting borrowers. Outstanding workers were checked separately
in the forked shutdown and Tomcat reload probes.

The worker was faster on the four-client point query. Streaming throughput
was close. The caller path had lower checkout p95 in both cases, and won
on warm checkout, single-client throughput, saturation and Spring transaction
throughput. Warm checkout allocated about 569 fewer bytes per request.
Shared CPU contention affected whole-request measurements. The consistent
cost on a warm lease and loss of the request stack justify retaining the
bounded adapter for web traffic. CDS keeps the explicit validation worker.

### Release rehearsal

- JDK 25 compiled the application, generated JDBC classes and tests. The WAR
  contains HikariCP 7.0.2 and Connector/J 3.5.11. DBCP2 and Commons Pool2
  are absent. The five changed production files retain their original licences.
- With Spring 7.0.11 and embedded Tomcat 11.0.29, two context reloads and
  the final stop retired dirty loans with and without throwable stack traces.
  The collection probe released all three former webapp class loaders.
- The generated-schema MariaDB run passed all 162 selected tests, including
  10 report lease cases, 8 purge cases and mixed JPA/JDBC commit and rollback.
  Ontario Flyway passed the 10 report cases through a legacy `jdbc:mysql:`
  URL. BC Flyway passed the DAO harness and four mixed transaction cases.
  The two Flyway runs preceded the final timeout counter refinement.
- The separate CDS run verified 137 test identities across 22 native suites.
  One retained-job recovery case needed a root-owned synthetic policy fixture
  on rerun. Both provincial migration chains completed.
- In the one-slot test, holding the lease yielded one active connection,
  zero idle connections and one waiter. Releasing it cleared the waiter
  and restored the idle slot. A timed-out caller incremented the timeout
  count once. Two simulated failed discard attempts incremented the
  discard count twice. The disposable server allowed 151 connections.
  Size production separately using the [capacity guidance](../release-notes-2026.08.md#jdbc-and-packaged-installation).
- An isolated Ubuntu fixture installed the preflight package fresh and
  exercised base → candidate → base using the real JAR, launcher and chart
  cutover block. The chart migration retained the file inode and encryption
  key. Read-only restarts preserved duplicate and escaped pool settings.
  The candidate Spring bean applied 32/20,000 and 32/250 in memory. The
  earlier alpha20 WAR's DBCP bean read the original −1/0 and −1/249 limits.
  Both configurations ran a query. This rehearsal covers the preflight
  components. The full Debian service matrix remains a release gate.

## Historical DBCP measurements for #6088

The earlier DBCP pool reclaimed a running report under pressure after 15
seconds. The following Java 25 component runs used a 20-second query, a
second active connection and a third checkout at 16 seconds. The original
configuration failed on H2 and MariaDB 11.8.8. The earlier fix raised the
timeout to 360 seconds. These hashes cover only those DBCP runs. Use the
current CI results for HikariCP qualification.

| Evidence | Cases | Failures | Errors/skips | JUnit SHA-256 |
| --- | ---: | ---: | --- | --- |
| report-connection-lease-valid-before-h2 | 3 | 1 | 0/0 | `59d6f6117120c19c63adca67926ef95c44aab461916203c66c2a0b533a88b35b` |
| report-connection-lease-valid-before-mariadb | 3 | 1 | 0/0 | `38694a435eb88ef54f1a7f8039197bdffd8f29c31e08e0807dfff5fae8555ad5` |
| report-connection-lease-final-h2 | 3 | 0 | 0/0 | `611ef028502e7ebbc00c8f34bddb8cf5acae7262cd8f94c21dba53a993c2b658` |
| report-connection-lease-final-mariadb | 3 | 0 | 0/0 | `3b4335a0705676840383ed081113fc20a1ee46daa82043e4ef89313740374da2` |
