# Report sessions and persistence ownership

Scope is release/2026.08, #7624 and #7625. The review started at 711fb5a1752, including #7603.
For the clinical helper lifecycle see [raw JDBC retirement](raw-jdbc-retirement.md).

## Which connection runs a query?

| Work | Account and owner | Transaction and deadline | Result lifetime and refusal |
|---|---|---|---|
| Charts, JPA, Spring JDBC and ordinary LegacyJdbcQuery | Application user, single Spring dataSource and clinical Hikari pool | JpaTransactionManager, DataSourceUtils, existing transaction and checkout bounds | Caller closes handles. Spring releases bound sessions at transaction end. Checkout failure propagates. |
| ConfiguredReportQuery identifiers, identifierColumn, columnNames and rows including readFirst | Application user, ReportConnectionGate opens an independent physical session through CarlosDataSource | Committed data only. Admission, login, statement setup and iteration share the configured report timeout. A bound transaction or tracked clinical loan is refused before waiting. | The cursor owns the statement, session and deadline until close. Detached results only. Existing time/row/identifier/text/CSV limits and localized notices still apply. |
| Administrator day-sheet overrides, demographic and referral labels, BC remittance summary | Same gate, ReportSession | Whole fill including subdatasets. Default 60, 30, 30 and 120 seconds respectively. A positive main template timeout sets the outer budget. Subdataset overrides still govern their own statements. Zero cannot disable the outer limit. | Fill and close before PDF export. An expired fill fails even if Jasper returned pages. Fixed typed Jasper data sources do not enter the gate. |
| BC billed and summary remittance CSV | Same gate, ReportSession | 120 seconds through the DAO's last write to the temporary file | Discard failed output before sending headers. Accounting CSV keeps its existing service reads. |
| Query by Example, Report by Template and dashboard | Restricted reporting account, ReportingConnectionService per use | Separate grant checks, account connection limit, existing deadlines. No fallback to application credentials. | Caller-owned overload closes rows and statement. Caller retires its own physical session. Missing grants, bad login and exhaustion fail closed. |
| Flyway, maintenance and advisory locks | Boot validator or explicit CDS owner | Schema gate precedes clinical work. Dedicated maintenance connections retain their own lock lifetimes. Ordinary report SQL uses the same admission and metadata guard as clinical work. | Existing maintenance finalizers and admission refusals apply. |

No second Spring DataSource is registered. Driver selection, MariaDB legacy URL translation, clinic timezone and connection properties come from the configured source. The report factory uses a fresh session for every admitted job. No report is allowed to borrow a caller's uncommitted state. Day-sheet rendering already suspends transactions. Label actions, configured SQL readers and remittance rendering consume committed records. End any clinical transaction and release its loans before submitting new work.

### Sizing, observing and reversing deployment

* Set `db_report_max_active` per node, default 2, range 1–64. There are as many FIFO waiting positions as active slots. No login worker starts in the queue. Overflow raises SQLTransientConnectionException. Expired work raises SQLTimeoutException. Time waiting to log in counts against the same absolute deadline. A slow driver retains its slot until it finishes and its late result is discarded.
* In ReportConnectionLeaseIntegrationTest a single occupied clinical loan prevents another borrower. With one report slot and one clinical slot, the active report and one waiter leave zero active clinical loans. A third report is rejected. A clinical SELECT and committed INSERT are visible on a second connection before the waiter starts. The delayed abort test also acquires the sole clinical loan before releasing the abort barrier. These are synthetic capacity tests, not production throughput estimates.
* A separate capped pool would also reserve headroom but would retain idle sessions and need a second reset, eviction and shutdown lifecycle. Per-job login trades that reuse for zero idle sessions and no recycling after an uncertain abort. Two slots allow a label and another report concurrently. With defaults reserve 32 + 2 application sessions per node, plus the restricted account, maintenance, migrations, other clients and administrator headroom. Budget across all nodes including overlap during upgrades. Reduce slots before deployment if the server cannot cover this sum.
* Monitor CarlosDataSource.getReportMetrics() per node. Waiting and active are gauges. Rejected, timedOut, aborted and discarded are cumulative, overlapping events. Partial reads and failures can abort without a timeout. Investigate sustained saturation, slow login, and cleanup warnings by exception type. Never include query text, parameters or patient identifiers. Shutdown wakes waiters and retires live sessions. Request and worker cleanup remain in place for abandoned cursors.
* Stop admission by draining the node before replacement. Roll back by redeploying the previous WAR and configuration after outstanding jobs finish. That restores shared-pool contention. Do not resume a staged CDS job under a different ruleset.

## Who writes each table?

The [inventory](persistence-ownership.tsv) lists Flyway CREATE targets and annotated entities. Keys are lowercased for comparison only. Use original case for physical SQL. Entity rows are owned by their JPA DAO/service. Other tables with listed writers are SQL-owned. Tables without either require schema-owner review before enabling application writes, including seed, archive and retired tables. Ordinary changes use the owning service, listeners, converters, version checks, audit and commit-aware cache invalidation. Flush before a projection that depends on pending writes. Read only required columns and apply the storage contracts below.

Run `java scripts/ci/PersistenceOwnership.java` with JDK 25. To propose an ownership change run it with `--generate`, review the TSV diff and record the owner, transaction, cache effects, test and review trigger here. Script Regressions checks entity and per-method DML membership including duplicate sites. Read-only projection counts and locking reads are informational. Bulk denotes recognized JPQL mutations. Both bulk and SQL writes bypass normal entity callbacks. Existing sites outside the cases below are a baseline for review by the named component owner on the next writer change. This is a literal-source check, not SQL execution tracing. It cannot infer arbitrary runtime strings, reflective code, stored procedures or every query builder. Review dynamic entries manually. Flyway DDL and data migrations remain under [schema management](../database-schema-management.md).

| Review owner and scope | Decision and review trigger | Verification |
|---|---|---|
| Prescribing, RxSourceVersionValidator.updateForm and updateImportedLongTerm on drugs, updateCommentLocked on prescription | Keep the scoped JDBC exceptions until the service can express locked comparison, exact comment retries and CDS classification in one writer. A generic merge would also write unrelated fields. Flush pending changes, lock and compare patient and version, increment row_version and lastUpdateDate on change, refresh the managed target and log strictly in the Spring transaction. No shared entity cache. Review on schema, audit or receipt changes. | RxConcurrencyIntegrationTest, CdsImportedDispenseUnitResolverIntegrationTest, RxPrescribeMariaDbIntegrationTest and RxSaveReceiptCommitIntegrationTest |
| Startup, ContextStartupListener.importRourkeAnswers | Only for proven imported parents. ResourceDatabasePopulator and the property marker participate in the default-data transaction before cache loading and jobs. The properties cache invalidates immediately and again on commit. Revisit when the OSCAR 19 archive is retired. | ClinicalStartupCountsIntegrationTest covers rollback, retry, warm cache, guard and idempotence. SingleNodeDaoCacheIntegrationTest covers transactional visibility. |
| Installation, ClinicFacilityFallback.ensureAndQueryVerified | Prefer the lowest enabled then existing Facility. Seed only if absent. Resolve in an isolated write transaction when available, re-read after failure, cache only a verified positive ID. The legacy fallback 1 is uncached. Revisit if provisioning becomes multi-writer. Serialize initial bootstrap across nodes. | ClinicFacilityFallbackAndPreferencesIntegrationTest |
| MobileDao, RxFavoriteGroupService and RxSubmissionReceiptService | SQL-owned mobile authorization, device and revocation state, ordered group membership, and submission identity. Keep Spring JDBC, row locks and transaction boundaries. Review on retry or ordering changes. | MobilePersistenceIntegrationTest, RxFavoriteGroupIntegrationTest and RxSaveReceiptCommitIntegrationTest |

## Storage decisions shared by Ontario and BC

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

All 14 NullSafeEnumConverter subclasses remain. ConverterContractUnitTest checks every constant and the fallback categories. Explicit writes encode the enum name or NULL. Hibernate dynamic updates omit unchanged converted values, including after a detached merge. A displayed default does not authorize a transition, retry, reroute or data correction. Same-value fallback assignments cannot normalize legacy storage. Reconcile unexpected counts against the producing writer and OSCAR import provenance with the indicated domain owner before any normalization. Stop on unexpected changes. Restore the pre-change snapshot before attempting a data repair. No clinical values belong in diagnostics.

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

LegacyConverterDaoIntegrationTest checks five historical tickler inputs before and after unrelated merges, then explicit edits. No standard enum replacement is justified by empty tables. Phone encodings are unaffected. New CDS deployments fingerprint the live character converter and mapped classes. Missing required resources still fail. Complete staged work with its original build or stage afresh after upgrade. Planning and execution refuse changed rulesets with `IMPORT_RULESET_OR_OPTIONS_INCOMPATIBLE` before clinical writes.
