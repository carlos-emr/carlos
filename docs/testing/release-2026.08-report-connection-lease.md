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
The MariaDB gate requires all ten cases. They also check that request cleanup
respects a cursor transferred to asynchronous cleanup, invalidated connections
leave the pool, and retained CDS binary reads stop working once a lease closes.
Shutdown tests stop the pool with an active lease in the default state and
with changes to auto-commit, isolation or read-only mode. The physical session
and child handles must close, and repeated lease closure must be harmless.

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
