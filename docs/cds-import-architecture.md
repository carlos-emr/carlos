# CDS import architecture and framework integration

This document maps the import implementation to CARLOS's [Ontario billing architecture](billing-ontario-module.md) and [layer naming policy](architecture/layer-names.md). Use the [documentation index](cds-import.md) for the operating and clinical contracts.

## Responsibilities and dependency direction

```mermaid
flowchart TD
    Browser[Authenticated browser] --> Actions[Controllers, one object for all requests]
    Command[Verified carlos-ctl command] --> Cli[CLI adapter and delegated actor]
    Actions --> Application[Submission and import application services]
    Cli --> Application
    Actions --> Assemblers[Read-only view model assemblers]
    Assemblers --> Views[Immutable view models and internal JSPs]
    Application --> Source[Bounded source, upload and preparation services]
    Application --> Planner[Identity, validation and sealed work planning]
    Application --> Execution[Owned execution and recovery]
    Execution --> Unit[Fenced clinical unit transaction]
    Unit --> Writers[Focused category writers]
    Writers --> Daos[Participating CARLOS DAOs]
    Daos --> Models[Existing clinical entities and reviewed extensions]
    Unit --> Ledger[Native receipt, strict audit and checkpoint]
    Execution --> Reports[Streamed protected report generations]
```

The adapters enforce transport and authentication contracts. Application services own multi-step use cases. DAO methods access their entity's persistence boundary; services coordinate across DAOs. Normalization produces immutable decisions before native mutation. Views receive bounded presentation values, rather than managed entities, servlet state or source documents.

The importer uses the application's JPA entity manager and transaction manager. It does not introduce a second ORM, independent clinical database or generic vendor-object copier. New import entities represent durable work, provenance and reviewed source meaning that legacy projections cannot fully express.

## Class and package map

The module lives under `io.github.carlos_emr.carlos.demographic.cdsimport`.

| Package or component | Responsibility | Boundary |
| --- | --- | --- |
| `web/*Controller` | Method/version/parameter gates, native authorization, typed binding and HTTP result formatting | No state in the object; no source parsing or clinical transaction ownership |
| `web/CdsWebService` | Injected HTTP authentication/version gate and safe response projection | API 2 parameter, headers, JSON envelopes and status behavior; independent action privilege checks run first |
| `assembler/*ViewModelAssembler` | Read-only composition for one JSP | Bounded immutable output; no durable state changes |
| `viewmodel/*ViewModel` | Explicit render data | No managed clinical graph or physical file locator |
| `command/*Command` | Typed use-case input | Opaque IDs and reviewed options; no caller-selected server paths |
| `dto/*Dto` | Typed persistence, preparation and query boundaries | Finite data and opaque references; no request lifetime |
| `CdsUploadSubmissionService` | Coordinate an owned browser upload into one authorized submission | Resolve the immutable source without preclaiming acceptance; delegate durable acceptance |
| `CdsImportService` | Shared authorized import, recovery, status and dispatch API | Browser and CLI use the same engine |
| `CdsImportJobService` | Durable accepted request, source identity and immutable job document | Sole locked acceptance claim/acknowledgment path |
| `CdsUploadService` | Transfer receipts, chunk verification, quota and upload lifecycle | Byte transfer outside database transactions; short durable state transitions |
| `CdsImportPlanningService` | Source discovery, validation, identities, dependencies and expected work | Stream/spool; freeze the workset before clinical writes |
| `CdsXmlParser`, `CdsSchemaValidator`, `CdsSchemaTypeCursor` | Stream source values and diagnostics while validating the pinned wire contract | One compiled schema; type metadata follows its local declarations and namespace context; no occurrence-sized validation cache |
| `CdsNativePreparationService` and category preparation | Hash-bound native candidates and private prepared values | File I/O and semantic decisions outside the clinical write transaction |
| `CdsImportExecutionService` | Bounded execution, receipt verification, interruption recovery and finalization | Explicit physical ownership and epoch |
| `CdsImportUnitService` | Own one clinical transaction | Native rows, references, receipt, strict event and checkpoint commit together |
| Category `*Persister` / `*ImportService` | Persist one reviewed category occurrence | Join the unit transaction through participating DAO operations |
| `CdsImportLedgerService` and import DAOs | Run, patient, workset, lineage and recovery state | Versioned, locked and bounded operations |
| `CdsImportObservationService` | Protected current read model and composite browser status | Authorization before aggregates; bounded read-only snapshots; no file I/O |
| `CdsImportReviewService` | Versioned correction/decline/revalidation publication | Immutable original source; explicit compare-and-set and eligibility proofs |
| `CdsImportFileService` / publication services | Immutable source/native file generations and references | Proved ownership, publication and adoption; no filesystem/DB pseudo-atomicity |
| `CdsImportResultService` / `CdsImportReportService` | Generate, select and serve protected reports | Bounded streams, immutable generations and fenced selection |
| `CdsImportCleanupService` | Reconcile ownership and retire eligible private artifacts | Accepted, uncertain, shared and resumable evidence remains retained |
| `CdsImportAccessService` | Current actor, category, patient and execution scope | Database rights are rechecked; a captured actor is not a durable permission grant |
| `CdsImportMaintenanceService` and JDBC support | Drain ordinary writers and hold physical ownership | Dedicated connection lifetime, guard participation and explicit release |

Shared support has no dependency on application services. `CdsImportUnitContext` carries only the transaction-local unit identity used by the writer and JDBC admission guard. The fingerprint and runtime identity belong to the service layer. Shared key and physical timeout primitives live in `utility`; clinical/precision refusal types belong to the common model.

Common DAOs return scalar records in `commn.dto`, including HQL constructor projections. `CdsImportProjections` constructs the existing application DTOs in services; report delivery retains its exact Java `DELIVERED` comparison. Transfer types do not call support services. Calendar lexical construction is self-contained in the temporal value type, so native date serialization does not depend on the XML parser.

Existing clinical entities and DAOs remain in their established persistence packages. See the [per-category data-access contract](cds-clinical-import-contract.md#data-access-and-framework-integration) for the concrete DAO list and the reasons some ordinary UI operations are unsuitable for migration.

## Browser jobs and foreground commands

The browser transfers bounded hashed chunks and receives an owned upload ID. Typed submission options become one durable accepted run. Once accepted, the job continues independently of the browser tab. A bookmark and owned upload history locate the same run after login or reconnect.

`CdsImportService` uses one worker and a queue of sixteen tasks per application context. Its dispatcher periodically queries bounded durable pending work. The queue improves scheduling; the database remains the work and recovery authority. A full queue or process restart does not erase a durable accepted job or resume request. Physical coordinator ownership excludes overlapping execution across contexts/nodes.

The web dispatcher starts explicitly from `ContextStartupListener`, after `OscarSpringContextLoader` has published the legacy `SpringUtils` bean factory and the clinical startup coordinator has either completed or deferred for retained maintenance. Starting it from `@PostConstruct`, `ContextRefreshedEvent` or `SmartLifecycle` is too early in CARLOS: those callbacks can run inside Spring refresh, before the legacy privilege lookup is ready. Early recovery would turn an infrastructure initialization failure into a misleading `ACCESS_REVOKED` result. Dispatcher startup and shutdown are idempotent; disabled workers and closed contexts cannot start another dispatcher. Import recovery still starts when ordinary clinical initialization remains deferred by maintenance.

The foreground CLI prints the durable accepted handle before long execution. The installed command reconstructs the explicit delegated actor and uses the same application services. It has a dedicated bounded context and connection pool; it does not start the complete web application's background workload. Browser and CLI normalization, checkpoints and report semantics remain shared.

Protected job observations separate database lookup, file access and fresh authorization. A bounded scalar binding prefetch belongs in the existing run DAO with explicit `SUPPORTS`, read-only semantics; its service boundary refuses an ambient transaction. It returns an immutable value object rather than a managed run entity. File reading and hashing occur after that lookup scope ends. The subsequent read-only observation transaction rechecks current binding and authorization, and uses its existing managed run for bounded aggregates. The preliminary snapshot never replaces those current checks. `CdsImportCoordinatorMariaDbIntegrationTest.shouldPrefetchOneImmutableBinding_withoutTransactionOrRetainedConnection` verifies this lifecycle with real Spring/JPA advice and a physical MariaDB connection pool.

Standalone `CdsImportLedgerService.status` and `snapshotLocation` use this same fresh scalar boundary, retaining their existing return types and errors. Pure row reads do not open the ledger's write-transaction template or retain a managed entity. This does not change the separate in-transaction observation methods, current permissions, control-probe frequency or the binding checks on either side of private file I/O. The same integration test exercises both public APIs, compares their results and raw query counts with the former entity reads, and checks that JDBC and JPA resources retire before file access.

The browser job endpoint uses `CdsImportService.observe` to obtain one `CdsImportStatusDto`. Its current job, bounded counts, review state and terminal predicates share one authorized read-only repeatable-read snapshot in `CdsImportObservationService`; the existing separate summary and CLI APIs keep their read-committed behavior. The snapshot has the existing 120-second transaction bound, ends before response serialization and never spans file I/O. The HTTP adapter applies the established safe projections. Splitting the job and summary into independently committed reads can pair an earlier report generation with a later terminal receipt and stop polling prematurely.

Browser view/request tokens fence asynchronous status success, error and timer effects, including reopening the same run. Bounded patient and diagnostic reads also belong to their current view. These are invocation-local coordination values; durable run IDs, source identity and the database remain authoritative for recovery. A stale response cannot revise a newer confirmed view or suppress a current request's failure.

## Source and transaction lifecycle

1. **Transfer or preaccept source preservation.** Validate ownership, limits and immutable options. Stream original bytes into protected owned storage. Retain uncertain acceptance rather than guessing rollback.
2. **Durable acceptance.** Resolve the existing submission identity or publish the accepted job document under the acceptance locks. Claim and acknowledgment belong to this application boundary.
3. **Discovery and planning.** Identify all source files and patient occurrences, validate the pinned XML/profile, prepare bounded records, resolve identities and build native/helper dependencies.
4. **Seal.** Freeze exact patient/copy/unit keys, source digests and dependencies. Unknown inventory becomes known only when this proof succeeds.
5. **Prepare native work.** Validate current policy and prepare native DTOs and file publication outside the clinical write transaction.
6. **Commit one unit.** Acquire current admission/run/epoch/unit/lineage locks, validate dependencies and current access, persist through the category writer, verify receipt data, and atomically commit native effects, evidence, event and checkpoint.
7. **Finalize a patient.** Reconcile exact sealed keys, row receipts and file dependencies before publishing its outcome and releasing its hold.
8. **Release and report.** Verify maintenance release when eligible, create immutable report files, reconcile cleanup and select one authoritative report generation. Report delivery remains distinct from clinical completion.

No transaction spans an entire source package or patient chart. A native unit can succeed before a later unit fails. The ledger records that partial truth and holds the affected incomplete chart until supported recovery proves its workset.

## Ownership and uncertain acknowledgments

The coordinator's dedicated advisory connection proves exclusive execution. Database owner epochs fence prior workers; chart holds protect incomplete clinical publication. A heartbeat or elapsed timeout is insufficient permission to take over.

The unit's explicit transaction owns commit acknowledgment. A lost acknowledgment can leave a committed native receipt and checkpoint. Recovery verifies those durable facts and the current physical target before skipping work. A failed command is not proof of rollback, and changing a namespace is not an idempotency strategy.

Administrative resume is a durable request. Pending recovery affects terminality even when reports from a previous attempt are available.

Each immutable completion receipt projects delivery of its own selected report generation using the fresh completion-time ledger state. A pending Resume observed in that snapshot keeps `cleanComplete=false` and `operationTerminal=false`. Requests accepted after that snapshot belong to later live status; an immutable prior receipt is historical evidence and is not rewritten. These receipt predicates use the base ledger summary. The operator facade additionally suppresses terminality for ordinary unresolved review work; use live protected status to decide whether further operator action is pending.

## Normalization and the existing model

Clinical mapping is explicit by category. Original source, logical corrections, source precision, author identity, consent and authority are independent facts. The importer validates against CARLOS's real storage and reader constraints before calling a writer; database enforcement still applies at the unit boundary.

ASCII code recognition uses the existing Guava `Ascii` utility, also used by Ontario billing. `CdsLaboratoryMeaning` supplies one shared Final/Pending decision for the native writer and message adapter; demographic preparation applies the same case-folding boundary only to the existing language lookup key. This does not normalize or replace Unicode clinical text. Runtime identity anchors both `Ascii` and `CharMatcher` code origins and their actual Guava JAR; a missing implementation refuses compatibility identity. The clinical contract records the unknown-value and source-preservation rules.

The writer composes a suitable existing DAO operation. It avoids ordinary UI manager behavior that can sign notes, reorder pharmacy relationships, create additional revisions, deduplicate a distinct occurrence, send outbound messages or independently commit. A narrow participating operation on an existing DAO is preferable when those ordinary side effects conflict with the reviewed migration contract.

For example, `DemographicDao.persistImportedDemographic` inserts a new historical patient in the caller's transaction, retaining entity lifecycle callbacks while excluding registration events/A04 output. Existing note persistence preserves explicitly supplied UUIDs and dates. HL7 message persistence remains insert-only. Related native identifiers are checked before receipt construction.

Some reads deliberately use bounded current projections because ordinary APIs cache membership, eagerly load directory graphs or apply incomplete identity predicates. These exceptions preserve CARLOS's mapped entities and semantics. They do not authorize unbounded lists or cached authorization. The [clinical contract](cds-clinical-import-contract.md) records the category-specific identity, source-preservation and native-reader constraints.

## Memory, I/O and backpressure

| Area | Mechanism |
| --- | --- |
| XML and binary payloads | Streaming parser/validation and bounded Base64/file buffers; private disk spools instead of a whole-document object graph |
| Schema diagnostics and types | Stream every diagnostic; disable duplicate PSVI error accumulation and classify types from the same hash-pinned XSD bytes with a depth-bounded cursor |
| Planning and grouping | Bounded pages and disk-backed occurrence/work metadata; complete sealed inventory |
| ORM | Short unit transactions and explicit lifecycle boundaries; no batch-sized retained entity graph |
| Native narratives | Bounded native projections with visible lossless source access when a target cannot carry the full value |
| Job metadata | Bounded hash-named immutable document; validation outside the clinical write transaction |
| Source-field work | Bounded helper pages; clinical occurrence totals remain separate |
| Worker scheduling | One worker, bounded queue, durable database rediscovery |
| Operator status | Finite aggregate groups and immutable projections; large complete evidence stays in streamed reports |
| Browser | Bounded chunks, bounded decoded status responses and paged render data |
| Native receipts | Server-side length/hash projection rather than materializing large native values |
| Filesystem storage | Reservations, inode/free-space admission and ownership-aware publication/retention |

Physical I/O controls check local interruption and the attempt's stall window on bounded reads; no stage has a clock of its own, and nothing limits how long a progressing import runs. Fresh physical ownership/control probes remain bounded in time and are forced at critical boundaries. Query optimization must preserve these checks, current permissions and all receipt hashes.

The [resource verification contract](cds-import-performance.md) defines the measured heap, RSS, cgroup, SQL, time and storage gates. A heap flag alone does not establish total memory use, and a CI throughput observation does not predict upload time or every production workload.

`CdsSchemaModel` reads classification metadata from the same hash-verified OntarioMD XSD bytes used by the JDK validator. `CdsSchemaTypeCursor` follows local and anonymous declarations, choices, sequences and attributes in that bounded model, including the standard implicit XML Schema Instance declarations. Unsupported schema constructs fail closed. When no local declaration matches, lookup follows the validator's global-declaration fallback, so a misplaced global element still receives bounded value handling. Namespace scopes resolve dynamic `xsi:type` values. Recognized dynamic types also guide streaming when the validator reports an invalid derivation or undeclared element; this prevents malformed input from selecting a buffering path. The JDK validator continues to decide all structural, value, derivation and identity constraints and emit schema defaults. Only a complete valid pass can publish `parse.seal`. See [JDK XML providers](cds-xml-providers.md) for the dependency and metadata boundaries.

The cursor retains schema declarations rather than input occurrences. XML depth, names and namespace diversity retain their existing admission limits. JDK validator PSVI augmentation is disabled because its ancestor error contexts otherwise retain every formatted diagnostic until document end. The protected JSONL stream remains complete; binary decoding, lexical checks, exact source custody and scalar witnesses retain their existing responsibilities. Intrinsic string-derived types such as `NCName`, `ID` and `IDREF` receive their real lexical values for validation. Document-wide identity state has separate token and aggregate-character guards; see the operator guide for refusal and recovery behavior.

## Security and presentation

Import administration and clinical source access are distinct scopes. Web routes use native sessions, method/version/CSRF checks and current role/provider/facility/program rules. Clinical source pages additionally check the requested patient, category, import hold and sensitivity restrictions. CLI operations require the independently verified root-owned delegation boundary.

Internal JSPs render encoded immutable view models. Browser code uses text-safe rendering and opaque IDs. Public errors carry stable codes and bounded technical classification; patient values, SQL, exception messages and physical paths are excluded from ordinary technical output. Complete clinical details remain in the authorized protected reports/source views.

## Implementation compatibility

The ruleset binds the actual implementation, including the finite native model/DAO dependencies, runtime and normalization policy. Module class families and reviewed ordinary dependencies are included. A changed delegated DAO operation must change compatibility identity, even if the importing service's source did not change.

Packaging additionally binds actual class files, dependency JARs, migration resources and relevant application resources. Resource-test and installed WAR hashes are recorded separately. If their raw hashes differ, a complete entry-level comparison and reviewed explanation are required; matching source IDs or class/JAR counts alone cannot prove byte parity.

## Developer change checklist

- Put HTTP adaptation in controllers, read-only render composition in assemblers, cross-DAO workflows in application services and entity operations in suitable DAOs.
- Keep commands, DTOs and prepared work bounded. Preserve explicit ownership of streams, locks, transactions and published files.
- Evaluate the existing DAO's actual callbacks, cache, propagation, audit and external side effects before reuse.
- Extend existing DAOs narrowly when their ordinary API cannot preserve required import semantics; keep ordinary callers' established contracts.
- Preserve source meaning and every disposition. Propagate failures that require rollback; report unknown acknowledgments explicitly.
- Add meaningful regressions for state transitions, races, malformed data and resource boundaries. Keep required CDS tests in CI.
- Update the relevant Markdown contracts and specification/source pins when their covered implementation changes.
- Record final exact-artifact evidence before release acceptance; retain historical failures and pending gates honestly.
