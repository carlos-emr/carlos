# Lab upload coverage for issues #3774 and PR #3915

## Storage and retry contract

The lab upload entry points use `FileUploadCheck.storeIfNew`: ON legacy CML, BC PathNet, inside-lab batch, signed-feed, manual form, REST HL7, and SOAP lab import. A checksum and the parsed lab's database writes commit together. Parser rejection, routing failure, or a failed database lookup rolls them back together, leaving the content retryable. Only an existing checksum produces a duplicate outcome. Empty CML reports and empty PathNet batches are rejected instead of committing a checksum without a lab.

**Wrong lab type.** A message with result values (`OBX-5`) in which the chosen type's reader finds no result is refused by `MessageUploader.routeReport`, and an XML file without a lab message is refused by `DefaultHandler`, so the same file can be uploaded again under the right type. A type typed under "Other" must be a listed type or one that `upload/message_config.xml` configures, in any letter case; any other is refused before a file is saved. A file whose first type did show results stays a duplicate: the upload page never replaces a stored report, which may already be reviewed, linked to a patient and filed. The page then names the lab type and date of the first upload below "Already uploaded" (`FileUploadCheck.findFirstUpload`); for "Other" and for a listed type without a reader of its own, such as EXCELLERIS, it names only the date, because the chosen type is not stored. `InsideLabUploadWrongTypeIntegrationTest` drives the page's action and the real upload handlers twice against H2.

`storeIfNew` takes a checksum-selected lock and starts an independent READ_COMMITTED transaction with REQUIRES_NEW. Duplicate lookup occurs inside that transaction. REQUIRED parser/DAO work joins it; an ambient caller transaction is suspended and restored. The lock remains held through commit or rollback, so a waiting upload observes the completed result, even when the caller already has a transaction. The 64 lock stripes bound memory use; different checksums can collide and serialize. Coordination is within one application instance, not across servers.

The former `addFile` API, which committed the checksum before the caller parsed the file and answered the same value for "already uploaded" and "could not check", was removed in #4086. The demographic (CDS) importer, its last caller, now stores each lab with `storeSavedFileIfNew`, so a failed parse no longer leaves a checksum that makes a re-import skip the lab and a failed lookup is reported as an import error. MD5 remains the existing duplicate-index format, not a security or authenticity check.

**Saved-file cleanup (#4086).** Entry points write the upload to disk before storing it. `FileUploadCheck.storeSavedFileIfNew` removes that file when nothing can reference it: a recorded duplicate, a failed duplicate lookup, a transaction that never started, a rejected parse, or a confirmed rollback. It keeps the file after a commit and after a commit whose outcome is unknown. The signed feed (`/lab/newLabUpload`) also removes its decrypted copy when the signature fails, and the SOAP document endpoints remove their saved PDF or FHIR file on rollback. PathNet keeps its deliberate diagnostic copy of a batch that was not stored.

REST prepares its response lookup/conversion before committing, so a lookup failure cannot return an error after permanently claiming the file. Invalid input returns 400, genuine duplicates return 409, and storage failures return 500. SOAP PDF and FHIR document parsing also receives an independent transaction; rejected parsing returns the initialized failure response and rolls back document/routing rows. SOAP failures do not return raw database exception messages.

**Rejected-insert logging (#4436).** A handler that fails calls `MessageUploader.clean(fileId)` from its `catch` block, inside the `storeIfNew` transaction. When the failure was a rejected insert, Hibernate has already marked that transaction rollback-only and left the failed entity in the session with no id, so the first query `clean` ran threw `AssertionFailure` (HHH000099, which Hibernate itself logs at ERROR) out of the handler before it logged the real cause. An administrator then read a Hibernate assertion while the database's own error appeared only at WARN. `clean` now returns without touching the session when the enclosing transaction is rollback-only, because nothing in a rollback-only transaction can commit. A healthy transaction is cleaned as before, because `IHAPOIHandler` returns a per-message failure string, which the caller commits, and relies on `clean` to undo its rows first. A call with no transaction runs the cleanup in a transaction of its own, so a failure part-way leaves every row stored rather than some recycled and some not. A cleanup that fails inside the caller's transaction is logged at WARN by type and location, not thrown, so it cannot replace the failure that brought the handler there; the transaction is marked rollback-only so the half-finished cleanup cannot commit, and the failure is rethrown only if the transaction cannot be marked. `MessageUploaderCleanIntegrationTest` pins all five cases against real Hibernate and Spring transactions on H2, plus the doomed case under a transaction manager set to fail early on rollback-only, which reports that state by throwing `UnexpectedRollbackException`, and `HL7HandlerStorageFailureIntegrationTest` drives the real `HL7Handler` through `storeSavedFileIfNew` with an oversized last name and asserts the handler logs the database rejection at ERROR, Hibernate logs no assertion, and the checksum, raw message and saved copy are all gone.

## Files and routing

PathNet writes its archive inside the storage transaction. A failed copy rolls back the lab and checksum; a later rollback removes the archive. An archive whose deletion fails remains tracked, preventing a second diagnostic copy. File ownership begins only after CREATE_NEW succeeds: a failed open must never remove an existing destination. ON CML applies the same ownership rule, and both actions preserve the validated original multipart filename.

FHIR-generated PDFs are deleted after a confirmed rollback and retained after commit or an unknown commit outcome. A failed deletion is scheduled again at JVM shutdown. PDF/FHIR inbox routing uses the non-swallowing DAO operation so a routing failure can roll back the upload. Missing patient/provider matches can use the established unmatched/unclaimed routes; database failures must propagate rather than masquerade as missing matches. Asynchronous audit entries remain outside the lab transaction.

## Java validation

The review first passed 831 selected Java tests in 35 top-level classes, including 812 tests in the lab packages. Those results precede the final REST response-lookup regression and merge of the current `release/2026.08` base; they are not a claimed final-head full-suite total.

After that merge, production and all test sources were clean-built at `3dee684719`, and all **88 affected regression tests in 16 classes passed**, with no failures, errors, or skips. This is the current focused validation total; it supersedes the earlier 792/815/817 totals. The selection covers:

- `FileUploadCheckUnitTest` and `FileUploadCheckTransactionUnitTest`: commit/rollback, an ambient caller transaction, joined rollback-only work, and concurrent commit/duplicate versus rollback/retry. The latter uses a real H2 database and Spring `DataSourceTransactionManager`, checking persisted rows. The lock test observes the queued waiter before allowing the first upload to complete.
- SOAP endpoint/regression and REST endpoint/upload tests, including response-lookup failure before commit.
- `LabArchiveOwnershipUnitTest`, `LabUploadEntryPointsUnitTest`, Inside Lab, PathNet, and CML action tests.
- `ABCDParserUnitTest`, `CMLHandlerUnitTest`, `FHIRCommunicationRequestHandlerUnitTest`, `UtilitiesUploadUnitTest`, and `SubmitLabByFormControllerTest`.

`RecordingTransactionManager` models REQUIRED joins, rollback-only state, and REQUIRES_NEW suspend/resume. It complements the database-backed tests rather than replacing them.

Run test classes serially on a constrained VM (`-Dtest.forkCount=1 -Djunit.jupiter.execution.parallel.enabled=false`), with a resource check before each class. The initial file-copy failure fixture exposed an infinite generated stream after its one simulated exception; the release branch's corrected fixture now keeps failing subsequent reads. The corrected test passed without temporary-file growth. This explains that test's cgroup OOM, not earlier host crashes.

The original #3774 JaCoCo measurements used a different base and smaller selection; no new line-coverage percentage is claimed here.

## Installed Debian package and browser validation

On 2026-09-26, all three Debian packages (`carlos-emr`, `carlos-emr-drugref`, `carlos-emr-eform-renderer`) were built in the Ubuntu 26.04 `carlos-val` VM from `3dee684719`, then installed as local validation version `2026.08.0~alpha14+pr3915.1`. DrugRef and Chromium inputs match the branch's pinned versions. All 8,197 deployed WAR entries matched the tested build, allowing only the expected Debian build-identity stamp. No loose class overlays were used.

The source also passed all **1,014 JavaScript tests**, serially. Four Playwright workflows passed against the packaged Ontario install, with no skips:

| Workflow | Verified behavior |
|---|---|
| `application-health` | Authenticated application routes render without HTTP, authentication, or browser failures. |
| `lab-upload` | Invalid content remains retryable; HL7 stores once and routes to the synthetic patient; duplicates are refused; a wrong CML key is denied; header-only CML is rejected twice without a checksum; a valid legacy CML report stores its result and patient route once. |
| `lab-upload-rollback` | A run-specific MariaDB trigger rejects HL7 metadata after checksum/raw-message insertion; no partial lab or checksum remains; dropping the trigger allows the exact same file to succeed. Also runs the normal lab-upload assertions. |
| `document-upload` | Inbox and chart PDF uploads, patient attachment, empty-file rejection, and forwarding with visible errors, recipient selection, and persisted routing. |

`scripts/lab-upload-playwright-checks.js` is the `core` Ontario-only workflow; `scripts/lab-upload-rollback-playwright-checks.js` and `scripts/lab-upload-signed-feed-playwright-checks.js` are `extended` Ontario-only workflows.

`lab-upload-signed-feed` (#4086) drives the signed sender feed, `lab/newLabUpload`, with `use_http_response_code`, the way an external lab sender does: it registers a per-run sender key, encrypts and signs a synthetic CML lab with the legacy protocol, and asserts that a failure after the checksum is recorded answers 500 and leaves no checksum, lab rows or decrypted copy; that the retry of the same bytes answers 200 and routes the lab to the synthetic patient; that a real duplicate answers 409; and that a wrong signature answers 406. With `LAB_UPLOAD_DOCUMENT_STORE` set it also counts the decrypted copies in `DOCUMENT_DIR` after each step (found by content, because the copy is named after the servlet container's temp file). It installs a throwaway server key pair only when the server has none, and removes it again. `lab-upload` likewise counts its archived `LabUpload.lab-upload-probe-*` files after each step when the store is set, so a rejected, rolled-back or duplicate upload that leaves a copy behind fails the check. Set `CML_UPLOAD_KEY` to the isolated server's configured key to exercise all keyed CML cases, and `LAB_UPLOAD_DOCUMENT_STORE` to its actual `DOCUMENT_DIR` to verify archive cleanup. The rollback and signed-feed workflows additionally require CREATE/DROP TRIGGER privileges in the isolated synthetic-data database. Set `LAB_UPLOAD_JOURNAL_UNIT` (`carlos-emr` on a package install) or `LAB_UPLOAD_SERVER_LOG` (a console log file) and both also read the server log across their injected failure, asserting that an ERROR event names the database's refusal by its exception types, that no ERROR event quotes the trigger's own message (a database quotes the value it refuses, which is part of a patient's report), that the message stands in Hibernate's warning for the same upload, and that HHH000099 does not appear (`scripts/lib/server-log.js`, unit-tested by `scripts/server-log.test.js`); without either, that half is skipped with a notice. Their triggers apply only to the run's random accession and are removed in `finally` and cleanup. All three workflows remove their synthetic database rows and their own archived files.

```bash
npm run test:lab-upload-playwright
npm run test:lab-upload-rollback-playwright
npm run test:lab-upload-signed-feed-playwright
# Or select each workflow separately through the suite runner:
node scripts/run-playwright-suite.js --only lab-upload-rollback --province ON
```

Builds and tests ran one at a time, with CPU/memory caps and host/guest resource monitoring. The first document workflow was interrupted when guest memory crossed the reserve during first-use chart initialization and reported a blank chart; it is not counted as a pass. Returning unused JVM heap with runtime MinHeapFreeRatio=20/MaxHeapFreeRatio=40 restored the reserve without restarting the application. The complete document workflow then passed. BC PathNet has Java regression coverage; its browser flow was not exercised on this Ontario installation.

## Static-analysis model regression

Semgrep's custom path-traversal rule initially flagged the signed-feed uploader even though
its saved path is constrained by `validateExistingDocumentPath`. The rule now models that
helper's enforced `DOCUMENT_DIR` boundary, matching the existing CodeQL model. On CI's
Semgrep 1.160.0, the new fixture first reproduced three false positives with the old rule;
the corrected rule passed while still detecting raw paths, canonicalization-only helpers,
and one-argument upload validation. All four custom rule schemas validated and the
originally flagged action scanned with zero findings. This scanner/fixture change does
not alter the packaged application code validated above.
