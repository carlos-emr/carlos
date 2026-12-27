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

## Regression coverage

`ReportConnectionLeaseIntegrationTest` loads the production datasource bean
and pool defaults. It puts a three-connection pool under pressure 16 seconds
after observing a 25-second query. All three connections must remain active
and the report must finish within its own deadline. A second case holds an
uncommitted transaction in a one-connection pool. After another borrower times
out, the original owner must still be able to commit on the same session.
The MariaDB gate requires all nine cases. They also check that request cleanup
respects a cursor transferred to asynchronous cleanup, invalidated connections
leave the pool, and retained CDS binary reads stop working once a lease closes.
The shutdown case changes auto-commit, stops the pool while the lease is active,
and then closes the lease. MariaDB aborts the physical session on shutdown, so
the borrower must be able to finish cleanup without resetting a detached entry.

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
