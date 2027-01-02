# Fax Provider Configuration & UX Notes

## Before upgrading a clinic that used middleware

**SRFax is the only supported transport.** Upgrading stops all middleware submissions,
retries, delivery checks, remote cancellations, downloads and imports. No queued fax
is transferred to SRFax. Existing accounts, credentials, files and job history remain
in place. There is no relay setting or opt-in.

1. Stop new submissions. Reconcile outstanding jobs and the remote inbox with
   the old service. Record confirmed deliveries and cancellations. Arrange continued
   receipt of incoming faxes and check the remote inbox for late arrivals.
2. Stop fax workers on **all** old nodes before upgrading. Keep them stopped during
   any rollback until the queue and inbox have been reconciled again. An older
   worker could still transmit queued work.

## After installing the upgrade

1. Open **Administration > Faxes > Configure Fax**. The upgraded page shows a
   migration table when it finds blocked accounts. It lists account IDs, queued
   jobs, unconfirmed deliveries, outbound errors, older errors with unknown
   direction and pending local PDFs. Counts for a shared line repeat for each
   account. Do not add those counts together.
2. Check **Manage Faxes** and the original service before resending anything.
   A missing receipt does not establish non-delivery. After verifying the job,
   an administrator can select **Cancel locally** and confirm to retire a blocked
   outbound WAITING row with no provider ID. This only changes the local queue.
   It neither cancels a remote fax nor verifies its delivery. Reconcile submissions
   with a provider ID directly with the old service.
3. Reconcile local PDFs and remote messages through the clinic's normal document
   review workflow. If a local folder is unavailable, Configure Fax still lists
   files from readable folders and hides the total. Check storage access before
   reconciling those files. An empty local inbox says nothing about the remote
   inbox, which CARLOS no longer polls.
4. Use **Add SRFax account** if a working account already exists. Otherwise use
   the blank form. Configure and test a separate account on an available line.
   Keep the existing accounts intact. Never change the provider on an old record
   to release its jobs. Old jobs identify the account by line, so an SRFax account
   sharing a retired line is blocked even when the old row is inactive. Duplicate
   SRFax lines are blocked too. Resolve line reuse with the migration administrator
   after all jobs and files are accounted for.

`MIDDLEWARE` remains a database marker for retired accounts. Only explicit
`SRFAX` accounts are eligible. `FaxRouting` checks line ownership and
`FaxProviderClientFactory` refuses unsupported accounts.

## Admin UX Entry Points
- Navigation: **Administration > Faxes > Configure Fax** and **Administration > Faxes > Manage Faxes**
- Pages (internal, reached only through their controllers): `src/main/webapp/WEB-INF/jsp/admin/configureFax.jsp`,
  `src/main/webapp/WEB-INF/jsp/admin/manageFaxes.jsp`
- Addresses of the pages: `/admin/ViewConfigureFax`, `/admin/ViewManageFaxes`
- AJAX endpoints of Configure Fax: `POST /admin/ConfigureFax`, `POST /admin/TestFaxConnection`,
  `POST /admin/RestartFaxScheduler`, `GET /admin/FaxSchedulerStatus` and `GET /admin/PendingIncomingFaxes`;
  of Manage Faxes: `POST /admin/ManageFaxesSearch`, `GET /admin/ManageFaxesView` and
  `GET /admin/ManageFaxesPageCount` (one page as a picture, and how many there are), and `POST` to
  `/admin/ManageFaxesCancel`, `…CancelLocally`, `…Resend`, `…Resolve` and `…VerifyDelivery`
- Faxing an eForm or a document: `POST /fax/PrepareFax` makes the PDF and shows the cover page, `POST /fax/QueueFax` sends
  it, `POST /fax/CancelFax` drops it; `GET /fax/PreviewFax`, `/fax/PreviewFaxPage` and `/fax/FaxPageCount` show the PDF
  that this session has prepared. `POST /fax/CancelStagedEFormFax` drops an eForm that was to be faxed although content is
  missing. A document starts at `GET /documentManager/FaxDocument`.
- `ConfigureFax` stores all accounts of its form or none. Only then does it reset the waiting time after failed
  polls and start the scheduler; if that fails, the accounts stay saved and the answer says so.
- `TestFaxConnection` persists nothing but forwards submitted credentials to the provider, so it takes only POST like
  the operations that change something.
- `ManageFaxesCancel` asks the provider without an open transaction and stores its answer afterwards, also if that is
  "already sent". `ManageFaxesCancelLocally` takes back a fax that waits on the line of a retired account, and never
  asks a provider.

## Admin Setup Walkthrough (SRFax)

An SRFax account gives you three things: a **login email**, a **password**, and a numeric
**account number**. Only two of them authenticate CARLOS to the SRFax API. On
**Administration > Faxes > Configure Fax** (Fax Gateway Configuration card):

| SRFax value | Configure Fax field | Stored as | Used for |
|---|---|---|---|
| Account number (SRFax portal: Account > Account Details) | **SRFax Account Number** (`faxUser`) | `fax_config.faxUser` | `access_id` on every API call |
| Account password | **SRFax Password** (`faxPassword`) | `fax_config.faxPasswd` (AES) | `access_pwd` on every API call |
| Login email | **Sender / Notification Email** (`senderEmail`) | `fax_config.senderEmail` | `sSenderEmail` on `Queue_Fax` (delivery notifications); never used to authenticate |
| Fax number assigned to the account | **Your SRFax Fax Number** (`faxNumber`) | `fax_config.faxNumber` (10 digits) | `sCallerID` on outbound sends; join key to `faxes.faxline` |
| (your choice) | **Account Name** | `fax_config.accountName` | display label inside CARLOS |

Steps:
1. Enter the account number, password, fax number and sender email. Entering the login email
   in the account-number field is the classic mistake: SRFax rejects it and, before the
   connection test existed, the failure only surfaced minutes later as a scheduler error.
2. Click **Test SRFax connection**. It POSTs the form values as entered (nothing is saved) to
   `/admin/TestFaxConnection`, which runs a read-only `Get_Fax_Inbox` probe
   through `FaxProviderClient.verifyConnection`. A wrong account number/password comes back
   as `Connection failed: SRFax rejected the account number or password (SRFax API returned
   HTTP 403: Forbidden). Check both values in your SRFax portal; a proxy or firewall blocking
   the SRFax API produces the same response.` when SRFax answers with a bare HTTP 401/403 (its
   usual response to a bad `access_id`/`access_pwd` pair; the proxy/firewall sentence appears
   only for 403, which an egress block also yields); when SRFax instead returns a JSON `Failed`
   body, the message
   is `Connection failed: SRFax connection test failed: ` followed by SRFax's own reason text
   (for example `Invalid Access Code / Password`). A non-numeric account number (for example the login email) is refused
   before anything is sent to SRFax, on both the test and the save. When the
   password field still shows the mask (`**********`), the stored password for that config is
   tested instead; with no stored config the page asks you to enter the password.
3. Set **Enable Fax Gateway** to Enabled and tick **Poll for incoming faxes**, then click
   **Save Configuration**. Saving an active account auto-starts the scheduler; the Scheduler
   Health block should read **Scheduler Running** with no last error after the next poll.
4. Password field semantics: the page never shows the stored password. Leaving the stars
   unchanged keeps the saved password; typing a new value replaces it on save.

Inbound faxes land in the configured Inbox Queue (document review); outbound sends use the
clinician `_fax` entry points (eForm, consultation, prescription, document). The committed
browser check for this page is `scripts/fax-configure-playwright-checks.js`
(`npm run test:fax-configure-playwright`); the live loopback send/receive harness is
`scripts/e2e/fax/` (see its README).

## Required Permissions
- Fax configuration view/edit requires `_admin.fax` with write rights (`w`).
- Manage Faxes queue operations (cancel/resend/resolve) require `_admin.fax` write; the status
  search (`ManageFaxesSearch`) requires `_admin.fax` read.
  When the answer to a resend or a resolve does not arrive, the page says that the result is not
  known and lists the faxes again before another attempt: the first one may have gone out.
- Scheduler controls (status display + restart) are separately gated by `_admin.fax.restart`.
- Clinician send/receive uses `_fax`.

## SRFax API Mapping
Single endpoint (`POST https://www.srfax.com/SRF_SecWebSvc.php`, overridable via `srfax.api.url`
in carlos.properties — HTTPS on `srfax.com`/`*.srfax.com` only). Credentials on every call:
- `FaxConfig.faxUser` → `access_id` (the numeric SRFax account number)
- `FaxConfig.faxPasswd` → `access_pwd` (AES-encrypted at rest via `EncryptionUtils`)

Operations used:
- `Queue_Fax` — outbound send (`sCallerID` = the configured 10-digit fax number,
  `sToFaxNumber` = 11-digit dialable destination, single PDF as `sFileName_1`/`sFileContent_1`).
  The returned numeric `FaxDetailsID` is stored as `FaxJob.jobId`; a missing or non-numeric id
  fails the send (job goes to ERROR for a deliberate manual resend — never auto-retried, to avoid
  double transmission).
- `Get_Fax_Inbox` with `sViewedStatus=UNREAD` — inbound polling (unread-only pull).
- `Retrieve_Fax` (`sDirection=IN`, `sFaxFormat=PDF`, **no** `sMarkasViewed`) — inbound download.
- `Update_Viewed_Status` (`sMarkasViewed=Y`) — marks the fax read WITHOUT re-downloading it,
  issued only after the document is safely persisted locally.
- `Get_FaxStatus` — outbound delivery status polling by `sFaxDetailsID`.
- `Stop_Fax` — cancel from Manage Faxes. `Status=Success` distinguishes "Fax Cancelled" /
  "Fax cancelled but partially sent" (recorded as CANCELLED) from "Fax transmission completed"
  (already sent — recorded as SENT, surfaced to the admin in the status string).

Responses are parsed fail-closed: only `Status` of `Success`/`1` is accepted; failures and
unrecognized statuses raise `FaxProviderException`.

## Number Normalization Policy
- `fax_config.faxNumber` stores exactly **10 digits** (Configure Fax strips formatting and drops a
  leading `1` from an 11-digit entry; anything else is rejected with a row-level error). The
  10-digit value is also the join key between `FaxConfig.faxNumber` and `faxes.faxline`
  (entity field `FaxJob.fax_line`).
- At send time the SRFax client derives `sCallerID` (10-digit) and `sToFaxNumber` (11-digit,
  `1` prepended to a 10-digit destination).

## SRFax Duplicate Management Policy
Inbound duplicate prevention is read-state based — inbound SRFax files are **never deleted**
server-side:
1. Poll pulls unread-only (`sViewedStatus=UNREAD`).
2. `Retrieve_Fax` downloads WITHOUT marking read; the file is quarantined under
   `FAX_INCOMING_DIR/<configId>/`.
3. Only after the local file is safe is `Update_Viewed_Status` issued; the EMR import
   (EDoc "Received Fax" → configured inbox queue → unclaimed provider routing) then proceeds.
4. If mark-as-read fails, the next poll would see the same fax again — the importer therefore
   dedups by provider job id (`FaxDetailsID`, parsed from the pipe suffix of the inbox
   `FileName`): a fax whose id already maps to an imported row is not downloaded again; the
   importer just retries the mark-as-read.
A failed import (download/PDF validation) leaves the fax unread on SRFax so it is retried —
that is intentional, and pre-import error rows do not suppress the retry. The fax keeps one row in
Manage Faxes, found again by provider job id (file name when there is none) and line. Its status
shows the number of the last attempt. When the fax arrives, the same row becomes the received fax.

## Scheduler
- `FaxSchedulerJob` polls at `faxPollInterval` (default 60000 ms), running importer → sender →
  status updater per cycle. On a RuntimeException it stops and auto-restarts at a fixed
  10-minute interval (uncapped by design); OOM/JVM errors require manual restart.
- Admin status distinguishes **Scheduler Running**, **Scheduler Idle (No Active Fax Accounts)**
  (stopped without a recorded error — the benign startup state), and
  **Scheduler Stopped (Fatal Error)** (stopped with a recorded error).
- Saving a configuration with an active account auto-starts the scheduler.
- Inbound account-level poll failures (provider listing or client setup) retry after
  1, 2, 4, 8, 16 and 32 minutes, then at most once per hour. The first failure
  in each outage is logged once at ERROR so error monitoring can detect it. Once retries
  reach the hourly cap, each failed retry logs a WARN with its consecutive failure count.
  Recovery is logged once at WARN. These messages omit provider response text and stack traces.
  Other accounts and already-downloaded local imports continue on their normal schedule.
  A single fax that cannot be fetched waits in the same steps, without delaying other faxes of the
  account, and is tried for as long as it is unread at the provider. Saving the account ends the wait.
- **Configure Fax** displays failing inbound accounts, consecutive failed polls, the first
  failure time and the next retry time. Refresh after a retry to see recovery. Correcting
  credentials takes effect at the next scheduled retry. The state is local to this application
  instance, resets on application restart, and is discarded for removed or disabled accounts
  on the next poll; it is not a persistent outage history or an outbound fax status.

## Configuration Expectations
- The form rejects relay settings and the fixed API endpoint is used automatically (see `srfax.api.url` above).
- `faxUser`/`faxPassword` are the SRFax `access_id`/`access_pwd` — the UI labels them
  "SRFax Account Number" / "SRFax Password"; `senderEmail` is the notification address only.
- "Poll incoming faxes" maps to `FaxConfig.download`; the Inbox Queue selects the document
  review queue incoming faxes are filed into.

## Files to Know
- Provider API contract: `src/main/java/io/github/carlos_emr/carlos/fax/provider/FaxProviderClient.java`
- Provider resolver: `src/main/java/io/github/carlos_emr/carlos/fax/provider/FaxProviderClientFactory.java`
- SRFax implementation: `src/main/java/io/github/carlos_emr/carlos/fax/provider/SRFaxProviderClient.java`
- Account eligibility: `src/main/java/io/github/carlos_emr/carlos/fax/provider/FaxRouting.java`
- Core pipeline: `src/main/java/io/github/carlos_emr/carlos/fax/core/{FaxSchedulerJob,FaxImporter,FaxSender,FaxStatusUpdater}.java`
- Admin controllers: `src/main/java/io/github/carlos_emr/carlos/fax/admin/{ConfigureFaxController,ManageFaxesController}.java`
- Clinician controller: `src/main/java/io/github/carlos_emr/carlos/fax/action/FaxController.java`, with `FaxPreparationService`
  (makes the PDF), `FaxCoverPageService` (sends and drops), `FaxSourceService` (whose record it is) and `FaxPreviewClaims`
  (which session may use which file)
- Admin UI: `src/main/webapp/WEB-INF/jsp/admin/{configureFax.jsp,manageFaxes.jsp,faxStatusResults.jsp}`
- Send dialog: `src/main/webapp/WEB-INF/jsp/fax/CoverPage.jsp`

## Document streaming and limits

SRFax downloads decode the JSON base64 field directly into a private
spool file. `FaxJob.documentPath` is transient and excluded from JSON/XML; the
importer consumes it, validates the PDF with file-backed partial reads, and moves
it into quarantine before acknowledging the provider. Failed downloads and rejected
PDFs remove their temporary files and leave the remote fax available for retry.
The database `document` column remains compatible with existing metadata and older
base64 backups; new transfers do not put payloads in it.

Outbound requests stream base64 from the prepared document file, including SRFax's
form escaping. Metadata is limited to
1 MiB separately from the document. `fax.max_response_mb` continues to bound total
response bytes (default 512 MiB), including chunked responses, as a disk/network
safety limit; increasing it no longer requires a proportional document buffer.

Provider calls discard their HTTP connection before closing response streams,
including gzip decoder wrappers, so rejected or over-limit bodies are not drained
outside those limits. Implicit HTTP-client retries are disabled; the fax workflow
owns retry decisions. `FaxResponseAbortIntegrationTest` checks SRFax with
declared, chunked, compressed, malformed, and HTTP 503 replies whose final bytes
remain withheld until the caller returns.

`FaxStreamingMemoryIntegrationTest` runs SRFax against a local synthetic
provider in a separate JVM with `-Xmx48m -XX:+ExitOnOutOfMemoryError`. It transfers
8 MiB and 256 MiB PDFs in both directions, validates/quarantines inbound files,
checks SHA-256 digests, and prints sampled peak heap use. Run it with the following command.

```sh
mvn -Dtest=FaxStreamingMemoryIntegrationTest test
```
