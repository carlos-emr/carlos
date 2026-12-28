# Report sessions and persistence ownership

Scope is release/2026.08, #7624 and #7625. The review started at 711fb5a1752, including #7603.
For the clinical helper lifecycle see [raw JDBC retirement](raw-jdbc-retirement.md).

## Which connection runs a query?

| Work | Account and owner | Transaction and deadline | Result lifetime and refusal |
|---|---|---|---|
| Charts, JPA, Spring JDBC and ordinary LegacyJdbcQuery | Application user, single Spring dataSource and clinical Hikari pool | JpaTransactionManager, DataSourceUtils, existing transaction and checkout bounds | Caller closes handles. Spring releases bound sessions at transaction end. Checkout failure propagates. |
| ConfiguredReportQuery identifiers, identifierColumn, columnNames and rows including readFirst | Application user, ReportConnectionGate lends an independent physical session opened through CarlosDataSource. The next configured query may reuse it | Committed data only. The wait in line, login, statement setup and iteration share the configured report timeout. A bound transaction or tracked clinical loan is refused before waiting. | The cursor owns the statement, session and deadline until close. Only a cursor read to its end hands the session on. Detached results only. Existing time/row/identifier/text/CSV limits and localized notices still apply. |
| Administrator day-sheet overrides, demographic and referral labels, BC remittance summary | Same gate, ReportSession. Always a new session. One batch of referral labels shares one | Each query may run 60, 30, 30 and 120 seconds respectively, or as long as its template says. The whole job gets 300 seconds including its wait in line, or longer if the template allows one query more. Zero in a template turns off the limit on its queries and never the limit on the job. | Fill and close before PDF export. An expired fill fails even if Jasper returned pages. Fixed typed Jasper data sources do not enter the gate. |
| BC billed and summary remittance CSV | Same gate, ReportSession. Always a new session | 300 seconds through the DAO's last write to the temporary file | Discard failed output before sending headers. Accounting CSV keeps its existing service reads. |
| Query by Example, Report by Template and dashboard | Restricted reporting account, ReportingConnectionService per use | Separate grant checks, account connection limit, existing deadlines. No fallback to application credentials. | Caller-owned overload closes rows and statement. Caller retires its own physical session. Missing grants, bad login and exhaustion fail closed. |
| Flyway, maintenance and advisory locks | Boot validator or explicit CDS owner | Schema gate precedes clinical work. Dedicated maintenance connections retain their own lock lifetimes. Ordinary report SQL uses the same admission and metadata guard as clinical work. | Existing maintenance finalizers and admission refusals apply. |

No second Spring DataSource is registered. Driver selection, MariaDB legacy URL translation, clinic timezone, connection properties, initialization statements and transaction isolation come from the configured source. Setup failures close the session before releasing capacity. Installing CDS guards requires a drained clinical pool and no active report sessions. No report is allowed to borrow a caller's uncommitted state. Day-sheet rendering already suspends transactions. Label actions, configured SQL readers and remittance rendering consume committed records. End any clinical transaction and release its loans before submitting new work.

### How the line works

A node holds at most `db_report_max_active` report sessions (default 4, range 1 to 64). They sit outside the clinical pool, so reports cannot take a chart's connection. When all are in use, up to `db_report_max_waiting` more reports (default 20, range 0 to 100) wait in the order they arrived. One more is refused at once.

* A report is refused only when the running and waiting reports together fill both limits. A session that is idle or closing takes a slot, but it never causes a refusal. A login that is slow, or a session that will not close, keeps its slot until it is really gone.
* The wait counts toward the report's own time limit. A configured query waits at most its configured timeout. A printout or export waits at most as long as one of its queries may run, and never more than 60 seconds.
* The first query of a configured report logs in. When its cursor has been read to the end, the session stays open for 500 ms for the next configured query. A clinical report runs each numerator once per patient, so without this one report logs in thousands of times. HikariCP uses the same 500 ms before it checks a connection again.
* A session is never reused after a timeout, an abort, an error or a partial read. It is never lent to a printout or export, because a template can change session settings. The new borrower gets a new wrapper, so a late cancel or a second close from the last borrower cannot reach it. CDS import guards are applied again for each loan.
* An idle session gives way at once to a report that needs a new one. Shutdown closes idle sessions with the rest.

### What the user sees

ReportCapacityException means that the line was full. A report whose time ran out in line gets a SQLTimeoutException caused by it. Both are answered with status 503 and "The server is busy running other reports, so this request was not completed. Please try again in a minute." in the user's language, on every page that uses the line. Nothing partial is shown. A configured query that ran too long still names its limit as before.

The gate writes one warning for each report it turns away:

```
Report refused: Report capacity exhausted (4 running, 20 waiting). Limits: db_report_max_active=4, db_report_max_waiting=20
```

"Report timed out in line" is the other form. The page layers write nothing more. Neither line names the report, its SQL, a parameter, a user or a patient.

### Why this design, and why four sessions

A second connection pool with a fixed size would also keep reports away from charts. It was not chosen: it keeps sessions open all day, it does not limit how many reports wait, and it needs its own rules for a session whose cancellation is uncertain. A new login for every job avoids all three. It is far too slow for clinical reports, though, so configured queries share a session for a moment.

These runs compare the designs. The web server, MariaDB 10.11 and the browsers shared one 4-core machine with 2,818 FAKE patients, so do not read them as what a clinic will see.

| Test | Reports in the clinical pool (before) | A login for every query, 2 sessions | This design, 4 sessions |
|---|---|---|---|
| One clinical report with 12 columns | 14.1 s | 73.0 s, 33,818 logins | 13.8 s, 2 logins |
| Five people run a one-column report at once | All five in 13.5 to 15.5 s | Two finish, three refused | All five in 13.5 to 16.0 s |
| A report on 201 patients, database at least 1 ms away each way | 16.8 s | 23.0 s | 16.9 s |

| Five people run a 12-column report at once, a sixth prints labels | Slowest report | Labels |
|---|---|---|
| Reports in the clinical pool (before) | 27.3 s | 0.2 to 0.3 s |
| 2 sessions | 40.3 s | at most 0.2 s |
| 4 sessions | 24.9 s | at most 0.2 s |
| 8 sessions | 28.4 s | at most 0.4 s |

Four was the fastest, so it is the default. A larger database server may do better with more.

### Sizing, observing and reversing deployment

* Add up every client of the database server. A packaged single server can open 32 clinical connections, 4 report sessions, 6 for the restricted reporting account and 32 for DrugRef. That is 74 of the packaged `max_connections = 100`, before CDS maintenance, backups and administrators. A second web server on the same database, including one that overlaps during an upgrade, adds 36. Raise `max_connections` or lower the pools first.
* A value outside its range is ignored with a warning that names the setting, its range and the default used instead. A blank value or one that is not a number still stops startup, as it does for `db_max_active`.
* Read CarlosDataSource.getReportMetrics() per node. Waiting, active and idle are gauges. Logins, rejected, timedOut, aborted and discarded only grow, and one report can count in several. Many logins per report means that sessions are not being reused. Partial reads and failures can abort without a timeout.
* If reports are refused often, look for a slow report first. Raise `db_report_max_active` if the database has capacity to spare, or `db_report_max_waiting` if people would rather wait.
* After a failed close and abort the gate keeps the slot and tries again at growing intervals of up to 30 seconds. Shutdown wakes waiting reports and cancels logins in progress. The datasource waits up to five seconds for both clinical and report cleanup. A shutdown timeout means cleanup is still running. Investigate the driver and server sessions before replacing the node.
* Stop admission by draining the node before replacement. Roll back by redeploying the previous WAR and configuration after outstanding jobs finish. The earlier version ignores both settings and runs reports in the clinical pool again. Do not resume a staged CDS job under a different ruleset.

## Who writes each table?

The [inventory](persistence-ownership.tsv) lists Flyway CREATE targets and annotated entities. Keys are lowercased for comparison only. Use original case for physical SQL. Entity rows are owned by their JPA DAO/service. Other tables with listed writers are SQL-owned. Tables without either require schema-owner review before enabling application writes, including seed, archive and retired tables. Ordinary changes use the owning service, listeners, converters, version checks, audit and commit-aware cache invalidation. Flush before a projection that depends on pending writes. Read only required columns and apply the storage contracts below.

Run `java scripts/ci/io/github/carlos_emr/carlos/ci/PersistenceOwnership.java` with JDK 25. To propose an ownership change run it with `--generate`, review the TSV diff and record the owner, transaction, cache effects, test and review trigger here. Script Regressions checks entity and per-method DML membership including duplicate sites. Read-only projection counts and locking reads are informational. Bulk denotes recognized JPQL mutations. Both bulk and SQL writes bypass normal entity callbacks. Existing sites outside the cases below are a baseline for review by the named component owner on the next writer change. This is a literal-source check, not SQL execution tracing. It cannot infer arbitrary runtime strings, reflective code, stored procedures or every query builder. Review dynamic entries manually. Flyway DDL and data migrations remain under [schema management](../database-schema-management.md).

| Review owner and scope | Decision and review trigger | Verification |
|---|---|---|
| Prescribing, RxSourceVersionValidator.updateForm and updateImportedLongTerm on drugs, updateCommentLocked on prescription | Keep the scoped JDBC exceptions until the service can express locked comparison, exact comment retries and CDS classification in one writer. A generic merge would also write unrelated fields. Flush pending changes, lock and compare patient and version, increment row_version and lastUpdateDate on change, refresh the managed target and log strictly in the Spring transaction. No shared entity cache. Review on schema, audit or receipt changes. | RxConcurrencyIntegrationTest, CdsImportedDispenseUnitResolverIntegrationTest, RxPrescribeMariaDbIntegrationTest and RxSaveReceiptCommitIntegrationTest |
| Startup, ContextStartupListener.importRourkeAnswers | Only for proven imported parents. ResourceDatabasePopulator and the property marker participate in the default-data transaction before cache loading and jobs. The properties cache invalidates immediately and again on commit. Revisit when the OSCAR 19 archive is retired. | ClinicalStartupCountsIntegrationTest covers rollback, retry, warm cache, guard and idempotence. SingleNodeDaoCacheIntegrationTest covers transactional visibility. |
| Installation, ClinicFacilityFallback.ensureAndQueryVerified | Prefer the lowest enabled then existing Facility. Seed only if absent. Resolve in an isolated write transaction when available, re-read after failure, cache only a verified positive ID. The legacy fallback 1 is uncached. Revisit if provisioning becomes multi-writer. Serialize initial bootstrap across nodes. | ClinicFacilityFallbackAndPreferencesIntegrationTest |
| ONE ID, OneIdConsumedTokenJtiDaoImpl.insertReceipt and deleteExpiredBefore | The DAO owns unique receipt insertion and expiry cleanup. Regular receipts use a new transaction. Logout joins the caller's transaction. Keep bulk expiry separate from managed clinical objects. Review on receipt or transaction changes. | OneIdAuditTransactionIntegrationTest |
| MobileDao, RxFavoriteGroupService and RxSubmissionReceiptService | SQL-owned mobile authorization including pending request trimming, device and revocation state, ordered group membership, and submission identity. Keep Spring JDBC, row locks and transaction boundaries. Review on retry or ordering changes. | MobilePersistenceIntegrationTest, RxFavoriteGroupIntegrationTest and RxSaveReceiptCommitIntegrationTest |

## Storage decisions shared by Ontario and BC

OSCAR 19 imports now copy source NULLs for the six boxed note and admission fields. The independently pinned carlos-ctl (5981350ead63) still requires its original destination-facility rule. Keep the paired source and destination defaults for this importer only, including the adaptive 2019 columns. This preserves the existing import substitution of zero for missing values. It is not evidence of local provenance. Review NULL counts before migration and stop if provenance must be preserved. Change both together with the CLI and a populated routing rehearsal under #7399. Runtime edits preserve existing NULLs for both IDs. Both provincial manifests and the preflight schema versions changed. Finish a running copy with its original release, or start again on a fresh target. Never override the ledger to resume with a different mapping. Keep the CLI and installed manifests together. The report concurrency setting is deployment-owned.

No backfill, DDL, new constraint or baseline change. Intended changed rows from deployment are **zero for every property**. The counts below refer to synthetic examples per property before and after an unrelated save, not estimates of patient data. NULL means SQL NULL. Columns are nullable unless marked required. Physical types and defaults follow the released schema.

| Property or physical column | Type and default | Read, write and owning decision | Evidence |
|---|---|---|---|
| program.userDefined | int(1), 1 | Program supplies true only at the API. Persist nullable Boolean and explicit false. Retire LegacyProgramUserDefinedConverter. | ProgramNullableFieldsFlushIntegrationTest, 1 NULL → 1 NULL per unrelated edit |
| favorites.takemin, takemax | float, NULL | Rx displays 0, copies and deduplicates recorded bounds including NULL, 0 and 0.25. Retire LegacyZeroFloatConverter. | FavoriteDaoIntegrationTest, copied missing maximum 1 → 1, explicit zero kept separate |
| casemgmt_note.locked, archived | char(1) NULL, tinyint(1) 0 | Notes display false. Preserve NULL separately from explicit false. Keep locked=false and archived predicates unchanged. The note list and export map apply display defaults. | CaseManagementNoteLockMariaDbIntegrationTest and CaseManagementNoteLegacyFlagsIntegrationTest, 1 NULL → 1 NULL |
| admission.automatic_discharge, temporary_admission_flag | tinyint(1) 0, tinyint(1) NULL | Admission displays false. Preserve exact SQL flag comparisons including true temporary admissions. Retire LegacyFalseFlagConverter for notes and admissions. | AdmissionDaoIntegrationTest, 1 NULL → 1 NULL |
| casemgmt_note.position, appointmentNo | int 0, int NULL | Keep ordering and link predicates on stored values. Primitive API shows 0. Copy raw values for revisions. Retire LegacyZeroIntegerConverter and LegacyAppointmentNumberConverter. | Note suites above, NULL, zero and 42 stay distinct |
| messagelisttbl.sourceFacilityId, destinationFacilityId | int NULL | Messaging displays zero. The inbox predicate still includes NULL or destination below 1. Explicit cross-facility values are preserved. Retire LegacyFacilityIdConverter. | MessageListDaoIntegrationTest, 1 NULL → 1 NULL before explicit edit |
| demographicExt.hidden, demographicExtArchive.hidden, relationships.deleted | char(1) '0' | Retain LegacyCharZeroOneBooleanConverter. Trimmed 1 or case-insensitive true reads true. Writes use 1 or 0. Keep archive visibility and deleted-link filters. | LegacyConverterDaoIntegrationTest, 6 inputs → 6 unchanged stored markers per Flyway column |

### Enum profiles and review owners

Run [the aggregate profile](../../scripts/sql/profile-persistence-enums.sql) on a consistent snapshot before and after deployment. An absent group has count zero. Binary comparisons distinguish exact, padded, case variant, empty, whitespace, NULL and unknown values as returned by MariaDB. CHAR storage can already have removed padding. The disposable fresh schema profile found one exact fax provider and no unexpected enum rows. No customer database was sampled.

All 14 NullSafeEnumConverter subclasses remain. ConverterContractUnitTest checks every constant and the fallback categories. Explicit writes encode the enum name or NULL. Hibernate dynamic updates omit unchanged converted values, including after a detached merge. A displayed default does not authorize a transition, retry, reroute or data correction. Same-value fallback assignments cannot normalize legacy storage. Hibernate reads the stored booking source, visibility, status and priority back after inserts and updates so later snapshots in the same transaction see the latest tokens. This can add a read after a write on drivers without returning support. Reconcile unexpected counts against the producing writer and OSCAR import provenance with the indicated domain owner before any normalization. Stop on unexpected changes. Restore the pre-change snapshot before attempting a data repair. No clinical values belong in diagnostics.

| Columns | Type and SQL default | Converter prefix, fallback and review owner |
|---|---|---|
| appointment.bookingSource, appointmentArchive.bookingSource | varchar(32) NULL | AppointmentBookingSource, NULL, scheduling and CDS |
| ClientLink.linkType | varchar(32) required | ClientLinkType, NULL, client registry |
| DigitalSignature.ModuleType | enum NULL | DigitalSignatureModuleType, NULL, signing |
| emailAttachment.documentType | varchar(20) NULL | EmailAttachmentDocumentType, NULL, messaging |
| emailConfig.emailProvider, emailType | varchar(20) NULL | EmailConfigProvider and EmailConfigType, NULL, mail configuration |
| emailLog.chartDisplayOption, status, transactionType | varchar(20) NULL | EmailLogChartDisplayOption, EmailLogStatus and EmailLogTransactionType, NULL, mail history |
| fax_config.providerType | varchar(25) MIDDLEWARE | FaxConfigProviderType, MIDDLEWARE, fax configuration |
| faxes.status | varchar(32) NULL | FaxJobStatus, NULL, fax dispatch |
| HnrDataValidation.validationType | varchar(32) required | HnrDataValidationType, NULL, registry |
| tickler.status, tickler_update.status | char(1) NULL | TicklerStatus, A, tasks and history |
| tickler.priority | varchar(6) Normal | TicklerPriority, Normal, tasks |

The live mappings retain a read-only copy of the database token for making a new history entry. The archive maps the typed view for reads and uses the recorded token for writes. Archive setters encode explicit edits. LegacyConverterDaoIntegrationTest checks five historical tickler inputs through detached edits and initial history snapshots, then explicit edits. It verifies six live visibility markers in new demographic archives and seven booking-source inputs through both appointment archive DAOs. Existing history, new copies and the live rows retain the same stored markers. The CDS appointment importer accepts only known booking sources. Phone imports retain their separate encodings. No standard enum replacement is justified by empty tables. Phone encodings are unaffected. New CDS deployments fingerprint the live character converter and mapped classes. Missing required resources still fail. Complete staged work with its original build or stage afresh after upgrade. Planning and execution refuse changed rulesets with `IMPORT_RULESET_OR_OPTIONS_INCOMPATIBLE` before clinical writes.
