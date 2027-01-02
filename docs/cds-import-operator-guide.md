# CDS import operator guide — release/2026.08

Use the existing **Administration → Data Management → Demographic Import** page or the paired `carlos-ctl cds-import` command. Both call the same CARLOS import engine. This guide covers import; #3979 is the main import feature reference. For CDS 5.2 chart exports, see the [export operator guide](cds-export-operator-guide.md).

Read the [web workflow](cds-import-web.md), [clinical normalization contract](cds-clinical-import-contract.md), [maintenance admission procedure](cds-maintenance-admission.md), [legacy projection safeguards](cds-legacy-projection-contract.md) and [durable ledger contract](cds-import-ledger.md) before enabling a deployment.

## Prepare the deployment and transfer

1. Install the complete candidate application and forward Flyway migrations using the normal CARLOS deployment procedure. Keep `cds.import.enabled=false` during installation. Stop or drain every old application node, background clinical task, integration/feed and external writer before the migration window. The physical datasource barrier covers participating guarded connections; arbitrary external database clients and already copied clinical information require operational controls.
2. Back up the database, configured document store, upload store and entire durable CDS state together. Verify a restore on a disposable instance. Imported source fields can reference durable spools, and documents can be adopted across verified runs. Deleting a run directory or restoring only the database breaks that evidence.
3. Use the same frozen application classes, dependencies, Java 25 runtime and timezone data for browser and CLI operation. Their implementation fingerprint and effective normalization policy are durable provenance. A changed implementation or policy refuses unsafe execution/resume; retain the matching candidate for recovery. Never edit recorded hashes to force compatibility.
4. Configure the private, absolute source, staging and upload roots, explicit source namespace/profile registration, clinical timezone and operator/provider delegation. `cds.import.clinicalZone` is required when admission is enabled; an empty value refuses with `IMPORT_CLINICAL_ZONE_REQUIRED`, and an invalid zone refuses with `IMPORT_CLINICAL_ZONE_INVALID`. The instance JVM calendar must agree with the configured zone; the web import refuses a mismatch. The one-shot CLI establishes its trusted configured timezone before application boot. Provision the native-baseline witness key (`cds.nativeBaseline.keyRoot` and `cds.nativeBaseline.activeKey`, see the [import configuration](cds-import-configuration.md#native-baseline-witness-key)) before enabling admission: an import refuses with `NATIVE_BASELINE_KEY_UNAVAILABLE` without it, and the exporter needs the same key files to re-export imported charts. Packaged installs do not yet create this key ([carlos-ctl#26](https://github.com/carlos-emr/carlos-ctl/issues/26) tracks `carlos-ctl` support); escrow it with the other installation secrets. Authorized web status remains available for diagnosing execution incompatibility. CLI recovery still requires the original source registration and applicable delegation; retain these during recovery.
5. A web importer requires live `_admin` write or explicitly granted `_cds_import` write capability, as well as its provider/patient scope. Migration `V1.0.59.21` registers `_cds_import` without granting it to roles. Ordinary clinical source-field readers require their own category and patient access. CLI operation requires an independently verified, expiring root-owned OS-operator delegation and the configured provider scope.
6. CARLOS loads root-owned import configuration for each application context. Configuration edits require a controlled context/process restart. Database account, provider, role, facility/program and patient restrictions are rechecked at execution boundaries. Use the supported cancellation action for an active run; changing a properties file alone does not cancel a running JVM.
7. Enable the datasource maintenance guard and follow the documented drain/activation procedure. `maintenanceMode` is explicit admission, not evidence that unguarded old software or external clients have stopped. The worker verifies physical ownership, native transactional engines, trigger visibility/approval and the actual target catalogue before writing. Keep normal clinical access closed while any chart remains held or reconciliation is incomplete.

Receive the original package, ReadMe/instructions, source audit material and ExportEventLog through the clinic's approved secure transfer process. Preserve their original names, hashes and chain of custody. Keep passwords and decryption keys outside the patient package and command arguments. The importer accepts unencrypted XML/ZIP inputs; decrypt an encrypted delivery in a private directory with the approved local tool, entering the passphrase through its protected prompt/key mechanism. Verify the decrypted archive and its vendor manifest, then import its unmodified relative directory layout. Retain both original encrypted delivery and the approved decrypted evidence according to clinic policy. Do not upload an encrypted archive and interpret refusal as a completed migration.

The registered profiles are `pcon-2024-02` and `omd-5.2`. The supplied PCON and 5.2 schema pairs have identical bytes; namespace or XSD hash cannot infer the applicable narrative profile. Registration records the agreed source contract. The uploaded specification bundle provenance and normative crosswalk are in the [specification crosswalk](cds-spec-crosswalk.md).

## Submit and verify a rehearsal

The browser accepts XML or ZIP and transfers bounded, hashed chunks with resumable offsets. A batch with attachments should be one ZIP containing the patient XMLs and their permitted relative references. The host command additionally accepts an approved directory. Patient XML discovery uses bounded content detection and accepts the official suffix-free naming convention; XML-looking members whose root cannot be classified within the discovery budget remain explicit candidates for full validation. A bare XML includes only its referenced adjacent attachments. ZIP path traversal, links, collisions, CRC failures and unsupported archive forms are explicit refusals. No size, entry count or compression ratio refuses an archive; it is expanded until its store would reach the free-disk reserve. Ancillary audit/readme files remain in the immutable accepted snapshot.

Use the packaged Nginx/ModSecurity policy for browser transfers. It permits raw binary chunks only on the canonical `POST /carlos/form/cdsUpload` route with exactly one query `operation=chunk` and `Content-Type: application/octet-stream`. Other CRS checks and native authentication, CSRF, ownership and hash checks remain active. The application defaults to four-MiB chunks; its absolute configurable maximum and the WAF's binary ceiling are sixteen MiB. The global fifty-MiB request limit remains unchanged and applies to each chunk, not to the file: a file of any size is sent chunk by chunk, and no upload size or total is refused. A chunk is refused only when the upload store reaches its free-disk reserve (`UPLOAD_DISK_RESERVE_REFUSED`, HTTP 507); free space and resume the same upload. A chunk is failed only for silence, never for the time it takes: two minutes in which none of its bytes reach the server (`UPLOAD_CHUNK_STALLED`, HTTP 408) or the browser sees no progress, after which the page sends the same chunk again. A slow link that keeps moving needs no smaller chunk. Do not enable binary content types globally or disable CRS rules to work around a rejected upload. Verify this boundary with the [actual WAF gate](cds-import-waf-verification.md).

Perform a dry run with the intended source contract, provider, facility/program, identity/merge options and synthetic policy. Existing-chart merge is off by default. Read all schema, identity and native-constraint diagnostics. Review the complete discovered XML/file/byte inventory separately from patient occurrences; an unreadable XML cannot justify a fabricated patient count.

A dry run seals a plan and writes no clinical records. Its receipt explicitly distinguishes `DRY_RUN_COMPLETE` from clinical completion. Executing the same browser upload uses its separate execute acceptance identity. A repeated acceptance with the same submission and immutable options recovers its existing run; changing options is a new reviewed submission.

Reconcile source charts side by side, including every category and every choice supplied by the source. Inspect the complete original and normalized logical fields in their corresponding native module's **CDS source fields** view. Previews are explicitly bounded, and authorized original-value downloads retain the complete source. Native overflow markers are reconciliation notices, not excerpts presented as full clinical statements.

Check in particular:

- Patient identity, authority-qualified health numbers, DOB, exact name and active/merged-chart restrictions. Same health number under different known authorities is distinct; unknown/conflicting authorities cannot be resolved by guessing from a name.
- Medication currentness, strength/dose, prescribing authority, substitution, private notes and source author; source history does not authorize a new prescription. Incomplete projections are barred from renewal.
- Immunization refusal and unknown/year/month/full-date timing. For `CDS_IMMUNIZATION_DATE_PLACEHOLDER`, review the prevention comments. Reminders and dose rules use January 1 or the first of the month for these new imports even though the source lacks the exact day. A supplied full January 1 gets no notice. Older CDS imports with a `partial_date` row and imports with unknown timing still trigger a review warning and stop the rules.
- Unknown source note timestamps/authors, date-only notes, repeated contacts and nullable consent, care units, performed examinations and full goals.
- Report bytes and media/encoding warnings; both supplied representations and discrete observations. Source review metadata never creates a new local acknowledgement/signature.
- Laboratory flags/status, fractional/offset timestamps, original comments and blocked results. Source-blocked results require the separate sensitivity privilege and stay out of unrestricted legacy mirrors.
- Category-local residual/vendor fields, annotations and source-only overlength values. Legacy complete exports/APIs that cannot represent imported meaning refuse explicitly; consult the finite consumer inventory before enabling custom integrations.

## Completion, reports and recovery

Keep the run ID. A successful upload, HTTP202, printed acceptance, heartbeat or shell exit alone does not establish clinical completion. The status shows clinical state, discovery/seal state, committed/prior/pending units, per-patient outcomes, report delivery, cleanup and terminality separately. Read the complete protected **ImportEventLog**, **ImportErrorLog**, unit receipts and completion receipt. The seventeen event buckets distinguish Text/Binary Reports; helper source-field/contact/care units do not inflate source occurrence totals.

Every failed/review-required occurrence carries its source patient/copy, category, indexed source path where known, stable diagnostic code and proven outcome. Bounded operational failure evidence contains exception types, SQLState/vendor codes and limited class/method frames, with no exception messages, SQL text, credentials or patient values. Evidence/report delivery failures are visible operational failures and cannot rewrite a committed clinical outcome into rollback or success.

Each immutable completion receipt describes its selected report generation and the fresh completion-time ledger snapshot. A pending Resume observed in that snapshot keeps `cleanComplete=false` and `operationTerminal=false`. Requests accepted later appear in live status; the prior receipt remains historical evidence. The receipt uses the base ledger summary; live operator status additionally keeps ordinary unresolved review work nonterminal. Use the current protected status and the matching report generation when deciding what still requires action.

For a generic CLI failure, retain the printed protected operation-evidence location. If that file cannot be delivered, the CLI explicitly reports the delivery failure and emits the same bounded, message-free projection as `CDS_TECHNICAL` JSON. Its `clinicalAcceptance=RECONCILE_DURABLE_STATE` requires checking the original submission/run; it does not certify nonacceptance or rollback. Preserve the nonce, run handle and this technical evidence together.

When an import or resume ends without a clean completion, the CLI also prints, after its `RESULT` line, a `CDS_TECHNICAL` JSON line naming the run's latest unresolved blocking execution or preflight diagnostic (or, for a run that stopped before its seal, its recorded failure evidence). The line has the same shape as the generic failure line above (`code=CDS_OPERATION_FAILED`, `clinicalAcceptance=RECONCILE_DURABLE_STATE` and up to 16 `causes`), so one reader handles both. It adds the diagnostic's stable code as `diagnosticCode` and its `stage`. Its `causes` are the bounded, message-free failure evidence (exception types, SQLState/vendor codes and at most 32 class/method frames in all) that authorized web status shows for that diagnostic. A frame outside that grammar is left out and an unusual exception type is printed as `java.lang.Throwable`, so the rest of the cause chain is always kept. A unit that fails while writing names its failing layer rather than a bare `UNIT_WRITE_FAILED`; see the [ledger contract](cds-import-ledger.md#unit-failure-codes). If that evidence cannot be read, the CLI says so on a `CDS_DIAGNOSTIC` line; the exit status and durable outcome do not change.

Use the existing run's supported **Resume** after correcting a transient operational problem. An authorized request is durable: `resumeRequested=true` means recovery is pending, including when the recorded state still says `RUNNING`. It does not prove the previous worker is dead. A successor must verify exclusive physical coordinator and maintenance ownership before advancing its preparation epoch or clearing an older cancellation. The resume request stays pending throughout that preparation. It is consumed only in the transaction that enters a durable planning or execution phase and resets report/cleanup acknowledgements to pending. A crash is therefore rediscovered through either the queued request or that committed active phase; an old delivered receipt cannot certify the new attempt. The latest cancellation and review restrictions are checked again at the phase transition. A live/busy owner leaves the request pending; a heartbeat timeout alone never authorizes takeover. The configured web dispatcher can rediscover and retry this durable work after restart. If a one-shot CLI returns before ownership becomes available, inspect the same run and retry its supported **Resume**; do not submit the source again.

A later **Cancel** supersedes an earlier pending resume. Recovery still verifies current authorization, sealed expected work, immutable file hashes, row receipts and exact checkpoints, and skips only proven committed units. A lost commit acknowledgement requires reconciliation; blind whole-patient retry is unsafe. A changed existing chart or missing/corrupt referenced file is an explicit reconciliation conflict, never permission to overwrite it. Once any clinical unit was written, resume requires its matching accepted implementation, effective policy, runtime and dependencies; use retained compatible artifacts rather than forcing a new fingerprint or changing the namespace.

CLI exit `1` (`CDS_ARGUMENTS`) means invalid or conflicting arguments, before runtime startup. Exit `3` (`CDS_AUTHORIZATION`) means root-issued delegation or operator/provider/source authorization failed. Exit `2` covers configuration, bootstrap, delivery or runtime failures; preserve protected diagnostics and inspect durable state before retrying. An interrupted operation exits `130`. Configure the command using the [server property reference](cds-import-configuration.md).

A recorded abandonment returns `4`. Use `--status` to confirm `ABANDONED` and check the chart outcomes. [Abandonment procedure](#abandoning-an-import-that-cannot-complete) For the CLI, import/resume exit `0` requires a clean completed import or valid dry run, delivered reports, complete cleanup and verified maintenance release. Exit `4` can mean an accepted but pending recovery request, a refusal, partial work or an uncertain outcome; inspect its run ID, `resumeRequested`, stable `safeCode`, uncertainty flag and protected receipts. Exit `0` from **status** or **report** means that query succeeded; the returned clinical and operational fields still determine whether the import completed. A `COMPLETE` state alone is insufficient. There is no force flag for bypassing these checks.

**Cancel** is durable and cooperative at bounded work boundaries. It preserves committed units and their evidence. Closing the browser or losing the foreground command does not undo committed data. A failed/partial patient remains held until supported recovery proves its complete workset, or until a root-delegated operator for its provider abandons a stopped import that cannot complete ([below](#abandoning-an-import-that-cannot-complete)); never clear holds or the maintenance window by editing the database.

Corrections require the exact indexed field, original source identity, proposed logical value, clinical reason and current review version. Original XML/spools remain unchanged. A multi-error draft remains inactive until the combined corrected XML validates against the whole pinned schema and native preflight. Acknowledging a warning cannot remove a blocker. A decline remains a visible incomplete/refused disposition.

`CDS_NATIVE_DATE_REQUIRES_REVIEW` and `CDS_NATIVE_TIMESTAMP_REQUIRES_REVIEW` can describe valid source data that the current native Calendar/DATETIME representation cannot carry faithfully, including a cutover day or the first occurrence of a repeated DST clock. They do not establish malformed XML. Retain the accepted source and review the representation/runtime capability; do not change a genuine date or offset merely to force import, and do not guess an instant. A preflight blocker means no clinical writes for that unsealed attempt. Source-only note/report timing or appointment warnings describe an explicit retained-source projection and remain visible in the corresponding category and reports. `CDS_CALENDAR_STORAGE_ANCHOR_NORMALIZED` describes a calendar-only storage anchor, while `CDS_IMMUNIZATION_SUBSECOND_PRECISION_RETAINED_IN_SOURCE` identifies the whole-second native projection; neither discards the original date, fraction or offset.

When a source or effective policy changed after an actual zero-write failure, submit the revised immutable input/options and use the explicit **Approve unwritten revision** review. Both revisions must have no clinical target, checkpoint, hold or uncertain commit, checked under the same durable locks. Old provenance and plans remain retained. Any evidence of clinical writes requires recovery of the original run; changing the source namespace or deleting ledger rows is not a supported workaround.

Finish or cancel every import before upgrading CARLOS. The `carlos-emr` package enforces this
for the case that would leave the EMR closed: its preinst refuses an upgrade, before the service
is stopped, while the import maintenance window is open or any imported patient is still held,
and names the held runs. Finish such an import (resume it until it completes and releases
maintenance), cancel a stopped one that wrote nothing
([this opens CARLOS again](#cancelling-an-import-that-wrote-nothing)), or abandon a stopped one
that has written charts and cannot complete (below), then upgrade. The check is read-only, never blocks a fresh install, and continues
with a note when the local database cannot be reached. To upgrade anyway, for example to install
a fix for the import itself, run
`sudo env CARLOS_ALLOW_UPGRADE_DURING_CDS_IMPORT=1 apt install --no-remove <release files>` and then follow the
recovery below. Any change to the deployed import or
export classes changes the ruleset fingerprint, so after an upgrade an attempt accepted by the
earlier build is refused before any claim with `IMPORT_RULESET_OR_OPTIONS_INCOMPATIBLE`; its
committed units, patient holds and maintenance window are left exactly as they were, and its
report and cleanup retries still run. An attempt that had already committed units
(`PARTIAL_COMMITTED`) cannot be resumed or replayed on the new build: its checkpoints are bound
to the earlier ruleset (`SOURCE_REVISION_REVIEW_REQUIRED` on reuse), and there is no automatic
post-upgrade completion. Keep its run ID and reports, cancel it, and close it with the audited
abandon below; its charts then need clinical reconciliation against the original package. An upgraded installation also
needs the native-baseline key ([configuration](cds-import-configuration.md)) before any attempt
is admitted (`NATIVE_BASELINE_KEY_UNAVAILABLE`). Base-release units carry no field witness;
they stay readable (the exporter treats the absent witness as unknown evidence), and medication
preparations sealed before #3958 decode as day durations.

### Cancelling an import that wrote nothing

A stopped import keeps every ordinary clinical page closed (HTTP `503`), also when it stopped
before writing anything (for example `FAILED_BEFORE_WRITE`, or `REVIEW_REQUIRED` because the
file is wrong), so that its operator can correct and resume it. When it will not be resumed,
**cancel it**: with **Request cancellation** in the browser, or with `sudo carlos-ctl cds-import --provider <id>
--cancel <run-id>`. If the run holds no chart and has no committed or already complete record,
the cancel also releases the maintenance window through the ordinary owner and safety checks, and
CARLOS opens again. The import page says when CARLOS is closed because of the opened run, and
which step opens it.

- `maintenanceActive` in the status says whether CARLOS is closed now. `maintenanceReleaseState`
  is `RELEASE_PENDING` while the release is under way and `RELEASED` when it is verified.
- `RELEASE_DEFERRED` means that another import still holds a chart or is running;
  `REQUIRES_RECONCILIATION` means that a safety check failed. Clear the cause, then cancel the run
  again to retry. A resume instead withdraws the request and continues the import.
- Once `maintenanceActive` is `false`, CARLOS is open and a cancelled run needs nothing more, even
  if its own state still reads `RELEASE_DEFERRED`: another import opened CARLOS. Another cancel only
  clears that state. Do not use **Resume** for it: that imports again and closes CARLOS.
- A run that has written or reused records, or whose outcome is uncertain, keeps CARLOS closed
  after a cancel: resume it, or abandon it (below).
- Cancel **before** you switch the import settings off. CARLOS does not start without the
  maintenance guard while the window is still closed.

### Abandoning an import that cannot complete

A stopped import that has written charts keeps them held, and keeps every ordinary clinical page
closed (HTTP `503`), until it completes. When it cannot complete, because the same defect stops
every resume or because an upgrade changed the ruleset it is bound to, its operator closes it
with an audited **abandon**. This is the only supported way to release such holds: never set
`held` or `maintenance_active` by hand.

An abandon is a one-shot CLI control for a root-delegated operator acting for the run's provider:
the run's own operator, or another operator whose delegation (`cds.import.operator.*`) covers the
run's provider, facility and program. The web page has no abandon button, so an import started
in the browser is abandoned this way; the run keeps its original operator, and the abandon's
events and protected record name the operator who abandoned it. The same operator may also run
`--status`, `--report` and `--cancel` on that run, so it can cancel the run first (cancelling in
the browser works as well). `--resume` stays with the operator that started the run: a run started
in the browser is resumed in the browser. It refuses (exit `4`, `CDS_REASON: safeCode=...`) and changes
nothing unless the run is stopped after writing (`INCOMPLETE` or `RECONCILIATION_REQUIRED`),
already cancelled (`ABANDON_CANCEL_REQUIRED` otherwise), and has no pending resume
(`ABANDON_RESUME_PENDING`) or review (`ABANDON_REVIEW_PENDING`). An operator without such a
delegation, or another provider, is refused with `CDS_AUTHORIZATION` (exit `3`). Like a resume, it needs import admission enabled and
the maintenance window configured (`cds.import.enabled`, `cds.import.maintenanceGuardEnabled` and
`cds.import.maintenanceMode` all `true`), and it takes the coordinator lock and a new maintenance
owner, so no worker can still be running the import (`IMPORT_COORDINATOR_BUSY` or
`MAINTENANCE_OWNER_BUSY` otherwise). A refused request never takes the maintenance window.

The procedure:

1. Record the run's state and keep its reports: `sudo carlos-ctl cds-import --provider <id>
   --status <run-id>` and `--report <run-id>`.
2. Cancel it, if it is not already cancelled: `sudo carlos-ctl cds-import --provider <id>
   --cancel <run-id>`.
3. Open the import window if it is closed (the three properties above, then restart the service).
4. Abandon it, typing the run ID twice and stating the reason:
   `sudo carlos-ctl cds-import --provider <id> --abandon --run <run-id> --confirm <run-id>
   --reason "<reason>"`. Use an operational reason of at most 1000 characters on one line. The engine stores
   the reason in the protected run record. Other local users may see the argument while the command
   runs, and the shell history or sudo log may retain it. Keep patient and confidential details out of it.
5. Read the `RESULT` line: `state` is `ABANDONED`, the `outcomes` count the released charts as
   `ABANDONED`, and `maintenanceReleaseState` is `RELEASED`, or `RELEASE_DEFERRED` while another
   run still holds a chart (that run's own completion or abandon then reopens the clinic, and a
   resume of the abandoned run retries only its release proof). The CLI also prints
   `CDS_ABANDONED` and exits `4`: an abandoned import is never a clean completion.
6. Close the import window again and restart, as after any import.
7. Reconcile every released chart against the original package with clinical review.

What an abandon does: no clinical row, unit, checkpoint, lineage, source field or file is
deleted or changed. Each held chart's committed rows are re-verified against their sealed
receipts and the result recorded: `VERIFIED`; `CHANGED` when a row differs from its receipt or
its witness no longer verifies; `UNVERIFIABLE` when a unit's checkpoint disagrees with it or a
receipt cannot be read at all (for example because the witness key file is gone, which is itself
a reason a run cannot resume); or `NOT_WRITTEN`. Each receipt is checked on its own, so one that
cannot be read never stops the abandon. A changed chart is still released, with an `ERROR`
diagnostic. In one transaction each held chart
becomes `ABANDONED` without its hold, with a `PATIENT_ABANDONED` diagnostic and event and a chart
audit row (`import abandoned`), and the run becomes `ABANDONED` with a `RUN_ABANDONED` event that
names the operator and a salted SHA-256 digest of the reason (the salt is kept with the reason in
the protected record, so a short reason cannot be recovered by guessing) and a `RUN_ABANDONED`
diagnostic that points to the protected record. Maintenance is then released through the ordinary release proof, and
the reports are regenerated: `completion.json` gains an `abandonment` section (when and by whom,
the reason's digest, the release counts and the protected record's location), and
`ImportErrorLog` lists each released chart as `PATIENT_ABANDONED`.

Afterwards the run is final: a second abandon is refused with `IMPORT_ABANDONED`, and so is a
resume, except one that only retries a deferred or failed maintenance release. The released
charts are not completed imports. The CDS exporter refuses each of them with
`CDS_EXPORT_ABANDONED_IMPORT_REQUIRES_REVIEW`: an abandoned partial import has no verifiable
complete source, and CARLOS does not yet record a clinical reconciliation that could release a
chart (#6208). Exporting a mixed selection still packages its eligible charts and explicitly
lists the abandoned chart as held, with exit `5`; the abandoned chart does not turn the
whole export into an I/O failure. Ordinary chart access resumes after the maintenance
release is verified, while all previously committed clinical rows remain unchanged.
The run's lineage, units and checkpoints are kept, so each
released chart stays bound to its source patient: a later import of that patient meets the
earlier attempt and is refused (`PRIOR_IMPORT_MUST_RESUME`) rather than completing or replacing
an abandoned partial import. Reconcile such a chart by hand in CARLOS.

If an implementation update prevents an old zero-write attempt from resuming, cancel that attempt through the supported control and retain its run ID and evidence. Explicitly upload the original immutable package again under the same source namespace to create a new upload and acceptance on the current implementation, then review its **Approve unwritten revision** conflict. An upload already bound to an actual run does not become a new execution identity. Historical verification preserves the old acceptance, ruleset and cancellation, and checks its retained snapshot and, for web sources, the complete original chunk receipts. The source receipt digest and snapshot digest remain separate evidence. The cancel also asks for CARLOS to be opened again ([above](#cancelling-an-import-that-wrote-nothing)); `maintenanceActive=false` in the status is the proof that it was. Never open the window by hand.

Report or cleanup failure can be retried independently without repeating clinical writes. `cleanup COMPLETE` means the bounded ownership/reconciliation checks succeeded; accepted source, parse evidence, corrections and prior reports remain intentionally retained. Automatic housekeeping removes only proven unaccepted/owned temporary artifacts. Unknown ownership and uncertain acceptance are retained with an administrative alert. Do not use filesystem globs to purge accepted or shared run files.

The engine releases its clinical maintenance barrier only after proving zero outstanding holds, for an import that completed, was abandoned, or was cancelled before it wrote anything; a failure alone never releases it. This release precedes report delivery; a later report failure does not re-hold completed charts. `maintenanceReleaseState` reports the release outcome independently from `clinicalComplete`. Only verified release permits `maintenanceReleasePending=false` and `cleanComplete=true` for a completed import; `RELEASE_PENDING`, `RELEASE_DEFERRED` or `REQUIRES_RECONCILIATION` prevents clean operational success. Use the completed run's supported **Resume** to retry release proof and delivery without repeating clinical writes.

Restarting a node while import maintenance or chart holds remain retained does not clear that barrier. Login and authorized import, status, control and report routes remain available with their normal security checks. Sign in with your CARLOS password to run or follow an import: a session signed in with Direct ONE ID ends when maintenance starts, and ONE ID sign-in is closed until it is over. Ordinary clinical routes return HTTP `503` until both the actual database barrier has released and that node has completed its clinical startup work. After release, an ordinary clinical request starts at most one initializer on that node; pending initialization returns “Clinical startup initialization is pending.” with `Retry-After: 60` and `Cache-Control: no-store`. Follow that retry interval. A failed or deferred initializer has a 30-second retry cooldown, and a later ordinary clinical request can trigger another attempt; failure keeps clinical access closed.

This node readiness is separate from the import's durable clinical, report, cleanup and `maintenanceReleaseState` outcomes. An import exit `0` or clean receipt does not prove that every web node is ready for ordinary clinical work. Diagnose persistent startup failures through the server's safe startup logs and normal deployment recovery procedure; do not alter import holds or resubmit patient data to open clinical routes.

Before declaring the migration operationally complete or lifting separate clinic downtime controls, verify every expected patient/copy and occurrence, required report delivery, cleanup disposition, release proof, zero unresolved holds, successful ordinary clinical access on each initialized node and the maintenance procedure's downstream/backlog policy. Archive the receipt and reconcile with the source migration team. Retain evidence and backups according to clinic policy; this feature introduces no automatic patient-source purge policy.

## Resources, support and verification

No setting limits how large an import is or how long it runs. The source, archive expansion, entry count, decoded binary values and browser upload have no size ceiling: the free-disk reserve (`cds.import.minimumFreeDiskBytes`), checked as every writer starts and after every 16 MiB, is what stops an import its storage cannot hold. `cds.import.maxDurationMillis` is a stall window, not a time limit: an import that keeps making progress runs to its end however long it takes, and only a worker silent for the whole window is stopped (`IMPORT_WORKER_STALLED`). Parsing, base64, file publication, diagnostics and reports stream with bounded buffers, and the roster, entries and plan are kept on disk and in the database, so memory does not grow with the size of the source; increasing heap is not how a larger import is admitted. The XML depth, name, namespace, path and constrained-value guards count only what the pinned schema fixes, so a genuine CDS 5.2 file does not reach them; namespace prefixes are counted only while they are in scope, so a writer that declares a new prefix for every element is accepted (see the [XML input guards](cds-import-configuration.md#xml-input-guards)). The former `cds.import.maxSourceBytes`, `maxExpandedBytes`, `maxEntries`, `maxBinaryBytes`, `maxCompressionRatio`, `upload.maxFileBytes`, `upload.maxTotalBytes` and `upload.maxFiles` settings are retired: they are ignored, and the first import or upload logs `CDS_IMPORT_RETIRED_SETTINGS_IGNORED` once with the names of any still set; remove them when convenient. See the [configuration reference](cds-import-configuration.md#disk-reserve-and-stall-window). Allow disk and inodes for the original upload, the snapshot (the archive copy plus its expanded members), the parse and plan spools, document publication, retained review/report generations and backups.

Explicit XML Schema identity types (`ID`, `IDREF`, and their list/union derivatives, including `xsi:type` overrides) can require a document-wide identity table. Each XML source admits at most 16,384 identity value occurrences and 1,048,576 aggregate lexical UTF16 units before the validator retains them. The importer counts values conservatively, including duplicates and whitespace. `CDS_XML_IDENTITY_RESOURCE_LIMIT` stops validation with the original source and partial protected diagnostics retained. The source remains unsealed and clinical writes cannot start. Treat this as incomplete validation requiring source/deployment review; the report must never be interpreted as a complete list of source errors. Existing CDS clinical identifier fields continue to follow their declared schema types and normalization rules.

The CLI's `CDS_INPUT_DISK_RESERVE` reason means the required free-space reserve prevented further input work. `CDS_SOURCE_SNAPSHOT_FAILED` means the source-copy operation failed; inspect protected operational evidence and the relevant filesystem's capacity, access and health. `IMPORT_WORKER_STALLED` means the worker reached no checkpoint for the whole stall window, because one read, lock or statement never answered; find that cause (the storage, the database), then resume the same run. A worker that hangs without returning is released by the database instead, which closes its silent ownership sessions after the window plus a 300-second unwind allowance, exactly as for a dead process. None of these codes alone proves acceptance, rollback or absence of clinical writes. Retain the printed submission nonce and any accepted run ID, recover a lost handle with `--status-submission`, and inspect its durable outcome before resuming or retrying. Preserve accepted source, reports and state while restoring capacity.

The CARLOS project does not set a clinic's migration service cost or promise vendor support terms. Agree with the source vendor and migration operator on extraction/decryption, source correction, side-by-side clinical validation, downtime, reconciliation, retention and support ownership before the window. Supply support with the run ID, stable diagnostic code and protected evidence through an approved channel; ordinary chat/email logs should not contain source patient data or credentials.

The required [native CI tier](../scripts/ci/run-cds-native-tier.py) creates its own isolated MariaDB, applies the complete Ontario Flyway chain to fresh databases, and fails when any required physical database suite is absent, skipped or unsuccessful. It never reuses a supplied clinical database. See [CDS import native contracts](../.github/workflows/cds-import-native.yml), the [browser harness](../scripts/demographic-cds-import-playwright-checks.js), [installed CLI gate](cds-import-cli-verification.md) and the companion repositories' launcher gates. The complete wire fixture is [cds-import-all-categories.xml](../src/test/resources/demographic/cds-import-all-categories.xml). Subsystem tests and schema validation are evidence for their stated boundaries; they do not constitute an OntarioMD certification claim.
