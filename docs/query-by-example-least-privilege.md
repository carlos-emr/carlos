# Query by Example: least-privileged database access

Issue [#3372](https://github.com/carlos-emr/carlos/issues/3372) follows
[PR #3339](https://github.com/carlos-emr/carlos/pull/3339), which made Query by Example safe to
enable at the application layer. This document records the threat model, the database-layer
boundary chosen for it, and what operators and developers must do to deploy, upgrade, roll back
and rotate it.

## Summary

- Every Query by Example query now runs as a dedicated read-only database account,
  `carlos_report`. It never runs as the application account (`db_username`), and there is no
  fallback to it.
- MariaDB grants `carlos_report` `SELECT` only on the tables that
  [`src/main/resources/db/reporting/carlos_report_grants.sql`](../src/main/resources/db/reporting/carlos_report_grants.sql)
  lists as **reportable**. Tables holding credentials, tokens, keys, live session identifiers or
  integration settings are **restricted** and never granted. A table that no one has classified,
  for example one a future migration adds, is not granted either.
- The application validator from PR #3339 keeps its restricted-table list as defense in depth.
  The build fails if that list and the grant list disagree, if a migration creates a table the
  grant list does not classify, or if a column whose name looks like a credential would be
  granted.
- Before each query the application reads the account's own `SHOW GRANTS` and checks every line
  against the same grant list, which the WAR carries. It refuses an account that can read a
  restricted or unclassified table, a hidden column, or a table with hidden columns as a whole, or
  that holds anything beyond `SELECT`, including privileges inherited from a role or from `PUBLIC`.
- Packaged installs provision the account automatically (`carlos-ctl` 1.2.0, `db-users` and
  `db-migrate`). Where the account is not provisioned, Query by Example says so and runs nothing.

## Threat model

### What is being protected

| Asset | Where it lives |
|---|---|
| Login credentials: password hashes, PINs, MFA secrets, reset tokens | `security`, `SecurityArchive`, `SecurityToken` |
| REST API OAuth material: client secrets, access and request tokens, nonces | `ServiceClient`, `ServiceAccessToken`, `ServiceRequestToken`, `ServiceOAuthNonce` |
| Private keys | `oscarKeys`, `publicKeys` |
| Live HTTP session identifiers, which are enough to take over a clinician's session | `PageMonitor.session`, `casemgmt_note_lock.session_id`, `report_date.sessionid` |
| Integration credentials and configuration | `fax_config`, `emailConfig`, `AppDefinition`, `AppUser`, `oscarcommlocations`, `professionalSpecialists` (eData keys), `property`, `studylogin`, `OceanSetting`, `OscarJob` |
| Integrity of the clinical record | every table |

The clinical record itself (PHI) is **not** an asset this boundary withholds. Query by Example is
a reporting tool over patient data, gated by the `_admin` or `_report` read privilege, and that is
unchanged.

### Who can reach it

1. An authorized Query by Example user acting outside their remit (insider), or an attacker who
   has taken over such a user's session.
2. A validator bypass: a query that JSqlParser and MariaDB read differently, so that the
   application validator accepts something MariaDB executes as more than one safe `SELECT`.
3. Process failure: a developer adds a table holding secrets and does not add it to the
   validator's restricted list.

### Threats and the controls that answer them

| Threat | Before #3372 (application only) | Now (application and database) |
|---|---|---|
| Read a credential, token, key, session or integration table | Validator restricted list | Same list, **and** the reporting account has no grant on those tables |
| A new sensitive table is added | Readable until someone remembers the list | Not granted until classified; the build fails until it is |
| A secret column inside an otherwise reportable table | Readable | Column hidden by a column-level grant (`casemgmt_note.password`, `DigitalSignature.signatureImage`); build heuristic flags credential-like column names |
| An OSCAR 19 import keeps a column that CARLOS has no place for, whatever it holds, as `import_archived_<column>` in the live table | Readable | Hidden on every reportable table that an import copies or merges; the build fails for a table without the rule |
| Validator bypass leading to writes, DDL or file access | JDBC read-only session; app account has full rights on the schema | Reporting account has no write, DDL, `FILE`, `PROCESS`, routine or other-schema privilege |
| Runaway or parallel queries | 15-second JDBC timeout, row and output caps | Same, plus `MAX_STATEMENT_TIME 30` and `MAX_USER_CONNECTIONS 6` on the account |
| Someone grants the reporting account more by hand, through a role or through `PUBLIC` | n/a | The application refuses such an account on every query; the grant script revokes hand-made grants and roles and refuses to run while `PUBLIC` reaches the schema; `carlos-ctl check` reports it |

Reporting connections force `allowMultiQueries=false` after resolving MariaDB and legacy MySQL
URL options. The application pool keeps its own settings.

### Reporting-query findings fixed along the way

Classifying every table for the grant list turned up tables the PR #3339 restricted list missed.
They are now restricted at both layers:

- `PageMonitor` and `casemgmt_note_lock` store `request.getSession().getId()`, the live
  `JSESSIONID` of clinicians viewing pages or editing notes. A Query by Example user could read
  them and take over those sessions.
- `report_date` is an unused legacy table keyed by session identifier.
- `studylogin` holds research-portal usernames and passwords.
- `OceanSetting` holds the Ocean integration's settings document; `OscarJob` holds free-form
  scheduled-job configuration. Neither has reporting value, and either can carry credentials.

## Decision

**A dedicated read-only database account with an explicit per-table grant list.**

MariaDB does the refusing. The validator's checks come first and explain themselves better, but the
boundary does not rest on them, with one exception: MariaDB does not check a column that two tables
are matched by name on, so the application does (see [The application](#the-application)).

Options considered:

| Option | Why not chosen |
|---|---|
| Reporting views in a separate schema | A `SELECT *` view freezes its column list and breaks when a migration drops a column; views need a definer account that exists wherever a backup is restored; table names change, breaking saved favourites. |
| Roles on the application account, with `SET ROLE` per query | Shared pool state: a missed reset leaves an application connection in the reporting role or vice versa. It still needs root to provision, and gains nothing over a second account. |
| An application-side allowlist only | Not an independent boundary: a validator bypass defeats it. |
| A grant on the whole schema minus some tables | MariaDB privileges are additive; there is no "deny". New tables would be exposed by default. |

Per-table grants keep every existing query and saved favourite working. Unqualified table names
resolve exactly as before because the account connects to the same schema, and what a report may
read becomes a reviewed list that the build checks.

## How it works

### The grant list

`carlos_report_grants.sql` is the single source of truth. It holds one classification row per
table (`reportable`, or `restricted` with a reason, optionally with hidden columns), followed by a
MariaDB block that rebuilds the account's privileges from that list:

1. For each host entry of the account it revokes every privilege and every `PROXY` grant
   (`REVOKE ALL` leaves those), revokes every granted role, clears the default role, and sets
   `MAX_USER_CONNECTIONS 6` and `MAX_STATEMENT_TIME 30`.
2. It refuses to go on if `PUBLIC` holds any privilege that reaches the schema, because every
   account would inherit it. Step 1 has already run, so the refused account is left with nothing.
3. It grants `SELECT` on each reportable table that exists in the selected schema. Where columns
   are hidden it grants `SELECT (every other column)` instead.

   The reserved entry `import_archived_` hides every column whose name starts with it, including
   those only one clinic's OSCAR had. It stands on every reportable table that an OSCAR 19 import
   copies or merges, 433 of them, because the list cannot say what such a column holds. These
   tables are granted column by column before any import, so a column that an import adds is
   unreadable from the start, even before the grants are refreshed.

   The list also names the columns a stock OSCAR 19 leaves behind one by one, because
   `carlos-ctl check` (seen in 1.6.2) compares exact names. For a column that only the clinic's own
   OSCAR had, it says that the account `is missing columns the grant list gives it`, followed by
   an `import_archived_` name. That is a false alarm: the column is meant to stay hidden, and
   refreshing the grants does not change it.
4. It asserts that nothing outside the list survived, and fails loudly if anything did.

It runs as a MariaDB administrator with the CARLOS schema as the default database, needs MariaDB
10.4 or later, and is idempotent. Re-running it is how a change to the list reaches a database. It
runs with `sql_log_bin = 0`, so grants never ride the binary log into a point-in-time restore.

### Wildcards

MariaDB refuses `*` on a table with a column the account may not read. After an import that would
stop most saved queries that use `*`. So Query by Example, Report by Template and the dashboards
write `*` and `alias.*` out as the columns the account may read, in database order, just before the
query runs (`OscarReportProjection`). Such a report shows the same columns before and after an
import.

- For any table that an import copies or merges, CARLOS first asks MariaDB whether it allows `*`
  there (`SELECT * FROM <table> LIMIT 0`). Only if it refuses is the `*` written out.
- For 19 tables (16 in both provinces, three more in BC) the `*` is always written out, and the
  report stops if one of the table's own CARLOS columns is missing. When a template is checked
  without a database, the packaged column list stands in.
- On `provider` and `providerArchive`, which most reports join, `*` is written out as every column but
  the hidden `comments`.
- On `casemgmt_note` and `DigitalSignature`, which hide a column of CARLOS itself, `*` is refused.
  Name the columns.
- `*` over a `USING` or `NATURAL` join shows a shared column once, so it cannot be written out as a
  list for each table. After an import it is refused. Use `alias.*`, or name the columns. The same
  goes for a `*` over a parenthesised group of tables that has an alias.
- The 16,384-character limit applies to the submitted SQL. Writing `*` out may add up to 131,072
  characters across the statement. Past that, select fewer columns.

### The application

- `ReportingConnectionService` reads `db_reporting_username` and `db_reporting_password` from
  `carlos.properties` and connects to the same `db_uri` + `db_name` as the application. It refuses,
  without connecting, when the settings are missing, or when the username is the application
  account or `root`.
- Before returning the connection it runs `SHOW GRANTS`, which MariaDB answers with everything the
  session can use: the account's own grants, granted roles, the default role and grants to
  `PUBLIC`. Each line is checked against the grant list the WAR ships
  (`WEB-INF/classes/db/reporting/carlos_report_grants.sql`, read by `ReportingGrantList`). Only
  `USAGE ON *.*` and `SELECT` on a table the list calls reportable, granted to the account itself
  without `GRANT OPTION`, are accepted; a table with hidden columns only as a column-list grant
  that names none of them. Table names are compared exactly, or lower-cased when the server's
  `lower_case_table_names` is not 0. Anything else (a restricted or unclassified table, a
  table-wide grant on a table with hidden columns, a hidden column, any other privilege) closes
  the connection, and so does a grant list the application cannot read. The log names the kind
  of grant, never the line, because that line carries the password hash.
- `RptByExampleData` still validates first with `QueryByExampleSqlValidator`, still runs read-only
  with the 15-second timeout and row and output limits, and audits each outcome by query hash (see
  [The audit row](#the-audit-row)). Two outcomes are new: `unavailable` (no usable reporting
  account, nothing ran) and `denied` (MariaDB refused a table or column the account is not granted).
- The validator checks the statement JSqlParser returns, but MariaDB runs the text. So after its
  other checks, the validator writes that statement back out as SQL and compares its words with the
  words of the text, ignoring spacing and letter case. If they differ, the parser left out or
  misread a word that no check saw, and the query is refused with "The query could not be fully
  analyzed". The query itself still runs as written, so its column headings do not change. Report
  by Template and the dashboards use the same check. A few rare spellings that MariaDB accepts are
  refused too. The likeliest is `NATURAL INNER JOIN`, where the parser loses the word `NATURAL`:
  write `NATURAL JOIN`, which means the same.
- MariaDB does not check the account's right on a column that two tables are matched by name on
  (`USING (column)`, `NATURAL JOIN`). Joined with a made-up value, that tells whether a hidden
  column holds it. The validator therefore refuses `USING` with a hidden column, and `NATURAL JOIN`
  with anything but a table, in all three features. `ON a.column = b.column` is checked by MariaDB.
- The page tells the user which case applies. When the account is not configured, the warning
  appears as soon as the page opens.

### Patient restrictions (issue #6628)

The reporting account's grants decide which tables a query may read. The signed-in user's own
patient access is applied on top of them by `RptByExampleData` with `ReportCohortAccessResolver`:

- An account without `_demographic` read, or one that site or team privacy limits to some patients,
  may not use Query by Example: a free-form query cannot be kept inside those limits. The query is
  not run, the page says why, and the run is audited as `denied`.
- An account locked out of some patients' records (a `_demographic$N` or `_eChart$N` lockout) may
  run only a plain query of the `demographic` table that shows its `demographic_no` column under
  that name (no joins, grouping or `LIMIT`). Anything else is refused the same way. Rows about the
  locked patients are left out, and every result for such an account carries the same notice
  that it may be incomplete, whether or not a row was left out, with no count: a count would tell
  the user whether a locked patient matched the `WHERE` clause.
- For any other account, when the result shows a patient number column (`demographic_no`,
  `demographicno`, `demo_no`, `patient_no` or `patient_id`, read from a table), rows about patients
  the account may not open, such as a chart merged into another, are left out and the page says
  how many. A row whose patient column is NULL, blank, 0, negative or not a number names no
  patient (an appointment booked for no patient, an unmatched outer join) and is shown.

The `rowCount` the audit row records is the number of rows shown.

### The audit row

Every submitted run leaves exactly one row in the `log` audit table, whatever its outcome. Opening
the page is not a run and leaves none. The row is written by `RptByExample2Action` through
`RptByExampleData.auditRow`, after the run's outcome is final:

| Column | Value |
|---|---|
| `action` / `content` | `read` / `query_by_example` (`LogConst.READ`, `LogConst.CON_QUERY_BY_EXAMPLE`) |
| `provider_no`, `securityId`, `ip` | the signed-in user, as on every `LogAction` row |
| `contentId`, `demographic_no` | empty: a run is not about one patient |
| `data` | `queryHash=<SHA-256 hex of the SQL> queryLength=<n> durationMs=<n> rowCount=<n> outcome=<word>` |

The outcome is one of `success`, `history_failed` (the results were shown but the history row
could not be saved; it replaces `success`, it does not follow it), `rejected` (blank SQL or refused
by the validator), `unavailable`, `denied`, `timeout`, `failed` and `disabled`
(`QUERY_BY_EXAMPLE_ENABLED = false`). `rowCount` is the number of rows shown, so 0 for every
outcome but `success` and `history_failed`. Neither the SQL text nor any result value is copied: to
find which query a row names, hash the candidate SQL (for example from `reportByExamples`, the
history of successful queries) and compare.

The row is inserted in the request thread in a transaction of its own
(`LogAction.addLogSynchronousInNewTransaction`, `REQUIRES_NEW`), so it is committed before the
page answers. The query runs on the reporting account's own JDBC connection, outside any Spring
transaction, so a failed, refused or timed-out query has nothing the row could join or be rolled
back with. A failure to write the row is logged at ERROR (outcome and exception type only) and does
not change what the user is shown.

The INFO line `Query-by-Example audit provider=... queryHash=... queryLength=... durationMs=...
rowCount=... outcome=...` from `RptByExampleData` is still logged for tooling that reads it, but it
is diagnostics, not the audit trail: packaged installs log at WARN (`LOG_VERBOSITY` unset), so it
is normally not written. Unavailable runs also log a WARN naming the missing or refused setting,
and denied and failed runs a WARN by query hash.

### The build guards

`QueryByExampleReportingClassificationUnitTest` reads the grant list and every Flyway migration and
fails when:

- a table that any migration creates is not classified, spelled exactly as the schema spells it;
- a row names a table no migration creates (a typo would otherwise leave the real table
  unclassified);
- the restricted rows differ from `QueryByExampleSqlValidator.SECURITY_SENSITIVE_TABLES`;
- a hidden column does not exist (a typo would grant the real column);
- a reportable table that an OSCAR 19 import copies or merges, in Ontario or BC, does not hide
  `import_archived_` and the columns a stock OSCAR 19 leaves behind there (the message prints the
  entry to write);
- a value does not fit the script's own table, because MariaDB can cut it short and only warn, and
  a hidden column would be granted;
- a reportable table has a column whose name parts mark a credential (`password`, `secret`,
  `token`, `session`, `pin`, `mfa`, `private key`, ...) that is not hidden.

`RptByExampleDataReportingAccountIntegrationTest` runs Query by Example against an isolated H2
database through a restricted account provisioned from the same list. It shows that an
unclassified table and the restricted tables stay unreadable even when the application's
restricted list is removed, and that the account cannot write. H2 has no column privileges, so the
column-level behaviour is covered against MariaDB by carlos-ctl's live tests and by the browser
check below.

### Classifying a new table

When a migration adds a table, add one row to `carlos_report_grants.sql`, in alphabetical order:

- `('<table>', 'reportable', NULL, NULL),` for clinical, administrative or reference data;
- `('<table>', 'restricted', NULL, '<reason>'),` for anything holding credentials, tokens, keys,
  session identifiers or integration configuration. Add the lower-cased name to
  `QueryByExampleSqlValidator.SECURITY_SENSITIVE_TABLES` as well;
- `('<table>', 'reportable', '<column>[,<column>]', '<reason>'),` for a reportable table with a
  secret column;
- `('<table>', 'reportable', 'import_archived_', 'Columns an OSCAR 19 import keeps beside the CARLOS ones'),`
  for a reportable table that an OSCAR 19 import copies or merges (class `copy` or `merge` in
  `debian/assets/o19-manifest/o19map_schema.json`). The build test prints the entry if it is missing.

When in doubt, restrict. A restricted table can be reclassified later; a leaked secret cannot be
taken back.

## Deployment

### Packaged installs (Debian/Ubuntu)

Nothing to do by hand. `carlos-emr` depends on `carlos-ctl (>= 1.2.0)`, whose:

- `db-users` creates `carlos_report` on `localhost` and `127.0.0.1` with a generated password,
  records it as `db_reporting_username` and `db_reporting_password` in
  `/etc/carlos-emr/carlos.properties`, and applies the grant list shipped in the deployed webapp
  (`/usr/share/carlos-emr/webapp/carlos/WEB-INF/classes/db/reporting/carlos_report_grants.sql`)
  when the schema has tables;
- `db-migrate` (and every other migrating path: the postinst, `finish-install`) applies it again
  after each successful migration, so a reportable table that a migration adds is granted once it
  exists. A list that fails to apply is reported and never fails the migration;
- `check` reports the account: present on exactly its two hosts, named in `carlos.properties`,
  able to log in with the recorded password, and granted on each host exactly what the list
  gives it (every reportable table, the permitted columns of a table with hidden columns),
  with no restricted or unclassified table, hidden column, table-wide grant on a table with
  hidden columns, write privilege, role, `PROXY` or `PUBLIC` grant.

### Devcontainer

A fresh devcontainer database gets `carlos_report@'%'` from
`.devcontainer/db/scripts/populate_db.sh`, and the dev `carlos.properties` already names it. For a
database volume built before this change, or after adding a table, run this in the application
container and then `server restart`:

```bash
qbe-reporting-account
```

### Other deployments

As a MariaDB administrator, with your schema name in place of `carlos`:

```sql
CREATE USER 'carlos_report'@'<app host>' IDENTIFIED BY '<generated password>';
```

```bash
# WEBAPP: the deployed CARLOS webapp, for example /usr/local/tomcat/webapps/carlos
mariadb -u root carlos < "$WEBAPP/WEB-INF/classes/db/reporting/carlos_report_grants.sql"
```

Then set `db_reporting_username` and `db_reporting_password` in `carlos.properties` and restart.
Re-run the script after every schema migration. `carlos-podman` ships its own `carlos-ctl`; until
it provisions the account, Query by Example and Report by Template report that they are unavailable.

## Report by Template uses the same account

Both the report query and any parameter-choice queries use the dedicated `carlos_report`
account. The application checks the same schema, function and grant policy before saving a
template and again before running its SQL. Template queries can use set operations, and each
branch must meet the policy. Running a template requires `_admin` or `_report` read. Adding,
uploading, editing and deleting templates requires write access to `_admin` or
`_admin.reporting`.

Query by Example and Report by Template share the account's six concurrent connections.
Each template run or configuration request uses at most one reporting connection, opened
when the first statement passes validation. The template session uses the configured
`report_by_template.timeout_seconds` statement limit and the request applies its own shared
deadline and row and query limits. Users see a specific message when the account is unavailable,
at its connection limit, or refuses a query.

### Writing the query of a template

The text between the tags of `<query>` and `<param-query>` is SQL as it is typed. `<`, `>` and `&`
stand for themselves, tags such as `<b>` are part of the text, and a code such as `&lt;` stays a
code, because a query may need it. The editor and the stored template use only this form.

In titles, prompts and choices the codes of XML are read as the characters they stand for, so
`&lt;18` and `<18` give the same choice.

An uploaded file may also write its queries as standard XML, with `&lt;` for `<` or in CDATA
sections. When a query cannot run because a code or a CDATA section stands outside quotes, the
upload reads the queries of that report as XML and stores them in the form above. When codes stand
only inside quotes, the upload stores the query as it is written and says so. A file with a CDATA
section in another element, such as a choice, is refused.

## Upgrading

On a packaged upgrade the postinst runs `db-users` (account created, list applied to the existing
tables), then `db-migrate` (list applied again), then restarts the application. Query by Example
keeps working without operator action.

**The grants must match the release.** The application refuses an account that can read more than
the list of its own release allows. When a release hides more, as the one that hides the columns an
import leaves behind does, Query by Example, Report by Template and the dashboards stay unavailable
until the list has been applied again. The packages do that during the upgrade. On any other
deployment, run the script (see [Other deployments](#other-deployments)); in the devcontainer, run
`qbe-reporting-account`.

What users notice:

- Saved favourites keep working unless they read a restricted table.
- Queries reading `PageMonitor`, `casemgmt_note_lock`, `report_date`, `studylogin`, `OceanSetting`
  or `OscarJob` are now refused, in addition to the tables PR #3339 already refused.
- `SELECT *` on `casemgmt_note` or `DigitalSignature` is refused by the database. Name the columns
  instead, for example `SELECT note_id, demographic_no, observation_date, note FROM casemgmt_note`.
- `SELECT *` on `provider` or `providerArchive` shows every column but `comments`. A query that names
  `comments` is refused.
- A column that an OSCAR 19 import left behind (`import_archived_...`) can no longer be read on any
  table. `*` leaves it out, and a saved query or template that names one is refused. A database
  administrator can still read it.
- Template authors who previously relied on `_report` write need `_admin.reporting` write
  or `_admin` write. Providers who only run templates can keep their existing privileges.
- Report by Template refuses stored statements that reference restricted or unclassified tables,
  another schema, hidden columns or unapproved functions. It also refuses statements it cannot
  fully analyze. Administrators can review the affected templates and reasons in **Template Library**,
  then update the queries as needed. For tables with permanent exclusions, name the permitted
  columns explicitly throughout the statement, including across set operations.
  Where only columns that an import left behind are hidden, `*` keeps working (see
  [Wildcards](#wildcards)).

## Rollback

**After an OSCAR import, do not downgrade only the package on the retained
database.** An older package can grant table-wide access to archived columns,
including DHIR content locations, during provisioning or a later grant refresh.
Keep the site and both reporting interfaces offline and block reporting
account access before starting a rollback. A disabled Query by Example screen
alone does not block Report by Template or direct database clients.

Restore the matching pre-import database, documents, configuration and import
state with the prior package. Preserve and reconcile any clinical work recorded
after the snapshot before reopening the site. If the imported database must
remain in use, keep the compatible package and its grant list. Verify the
reporting account has no table-wide grants on affected tables and cannot read
any `import_archived_` field before restoring access.

- **Package downgrade** to a release without this change: the older application ignores the
  `db_reporting_*` keys and runs Query by Example on the application account again, as it did
  before. The `carlos_report` account stays behind with its read-only grants and is used by
  nothing. Remove it if you want with `DROP USER 'carlos_report'@'localhost',
  'carlos_report'@'127.0.0.1';`.
- **Templates that begin with a `WITH` clause.** From 2026.08.0, Report by Template accepts a
  statement with common table expressions and checks every table each part of it reads (#6942);
  Query by Example still accepts only a plain `SELECT`. An older release reads a common table
  expression's name as a table and refuses the template before running it, so after a downgrade
  it shows that refusal instead of its results. Nothing is deleted, but a template edited to use
  `WITH` no longer holds its earlier statement. Before downgrading, rewrite those templates without
  `WITH`, or copy the earlier statement aside before you edit a template that older releases must
  still run.
- **Turning Query by Example off** without a downgrade: set `QUERY_BY_EXAMPLE_ENABLED = false` in
  `carlos.properties` and run `carlos-ctl restart`.
- There is deliberately no switch that sends Query by Example back to the application account
  while this release is installed.

## Credential rotation

- `sudo carlos-ctl rotate` rotates the `carlos_report` password together with the other generated
  passwords, writes it to `carlos.properties`, and restarts the application.
- `sudo carlos-ctl db-users --new-passwords` does the same without the restart. Query by Example
  is unavailable until `carlos-ctl restart`, while the rest of the application keeps working.
- Manual deployments: `ALTER USER` the account, update `db_reporting_password`, restart.
- If the password leaks: rotate it. The account can change nothing and cannot read a restricted
  table. Still treat a leak as a PHI exposure, because reportable data includes patient records, and
  as an exposure of the hidden columns: whoever logs in to MariaDB with it can read those as well
  (see `HANDLER` under [Known limits](#known-limits)).

## Feature flag during rollout

`QUERY_BY_EXAMPLE_ENABLED` stays **`true`** by default. The decision:

- On packaged installs the account is provisioned by the same upgrade that ships this code, so
  Query by Example arrives already hardened and needs no opt-in.
- Where the account is missing (an unprovisioned devcontainer volume, a manual install, a podman
  deployment before its CLI catches up), the tool does not fall back to the application account.
  It shows that it is unavailable and runs nothing. Enabled-but-unprovisioned therefore fails
  closed. It never runs with only the application-level controls.
- `QUERY_BY_EXAMPLE_ENABLED = false` remains the switch for a site that wants the tool off
  entirely.

## Verification

| Layer | What |
|---|---|
| Unit | `ReportingConnectionServiceUnitTest` (settings, login refusal, `SHOW GRANTS` audit against the grant list, no password hash in logs), `ReportingGrantListUnitTest` (the reader the audit and the build checks share), `RptByExampleDataUnitTest` (`denied` and `unavailable` outcomes, no fallback), `RptByExample2ActionAuditUnitTest` (one audit row per run for every outcome, no SQL text, an audit failure leaves the results), `ReportActionSecurityMigrationUnitTest` (messages), `QueryByExampleSqlValidatorUnitTest`, `QueryByExampleReportingClassificationUnitTest` |
| Integration (H2) | `RptByExampleDataReportingAccountIntegrationTest` |
| Live MariaDB | carlos-ctl `tests/test_reporting.py` with `CARLOS_TEST_MARIADB_SOCKET` and `CARLOS_SRC`: the shipped list against a real server, including column grants, re-sync revoking hand-made and `PROXY` grants, and the `PUBLIC` refusal leaving no stale grant |
| Browser, packaged install | `scripts/report-query-by-example-least-privilege-playwright-checks.js` through the front door; `scripts/report-query-by-example-budgets-playwright-checks.js` reads each run's audit row from the `log` table |
| Deployment | `sudo carlos-ctl check` |

## Known limits

- The boundary withholds secrets and protects integrity. Patient access is applied on top of it
  (see [Patient restrictions](#patient-restrictions-issue-6628)), but for an account without
  patient lockouts that filter only sees a query that shows a patient number column: a query that
  shows none returns every row the reporting account can read.
- MariaDB's `HANDLER <table> OPEN` and `READ` ignore column grants: any `SELECT` on the table is
  enough to read all of it, hidden columns included (seen in 10.11.14 and 11.8.8). CARLOS never
  sends such a statement, because it runs only a single `SELECT`, but someone who logs in to
  MariaDB with the reporting password can. Restrict a table as a whole if not even that is
  acceptable; `HANDLER` cannot open a table the account has no grant on.
- A new column added to a reportable table is granted at the next sync. The build heuristic
  catches credential-like names; a secret under an innocuous name needs a reviewer. Until that
  sync, a `*` that CARLOS writes out leaves the new column out without saying so. `db-migrate`
  syncs after every migration.
- A table created at run time rather than by a Flyway migration is never granted.
- The grant script is MariaDB-specific (10.4 or later). The application's `SHOW GRANTS` audit also
  understands MySQL's output format.
- The validator traverses the parser's ordering, grouping, window and aggregate expressions, and
  through `MariaDbSqlParser.TableFinder` the parts that the parser's own table finder skips.
  It also refuses text whose count of unquoted SELECT tokens exceeds the number of visited
  query blocks and checks unquoted text for prohibited functions. Database grants are the
  independent enforcement layer for tables and columns.
- Comparing the words cannot catch text that the parser keeps but takes for something else, such
  as a function call it reads as part of a string. `MariaDbSqlParser` corrects or refuses the cases
  known for JSqlParser 5.4. Check them again with `MariaDbSqlParserUnitTest` when the library is
  upgraded.
- `BINARY` as an operator (`SELECT BINARY last_name`) is refused, because the parser reads a column
  called `BINARY` there. Write `CAST(last_name AS BINARY)` instead.
- The audit reads the grants when it opens a reporting connection. A privilege a database
  administrator adds while that one query runs is caught by the next query, not that one. The
  audit finds drift; it is not a lock on `GRANT`, and whoever can grant can already read the data.
