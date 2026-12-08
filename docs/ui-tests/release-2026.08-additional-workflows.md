# Additional release 2026.08 workflow coverage

These core-suite checks use the shared live harness and an isolated synthetic
login. Set the usual BASE_URL, login, MySQL and Chromium environment variables.
Run each npm command individually or select its name with run-playwright-suite.
No real pharmacy, patient or provider preference should be used as a fixture.

| Check / npm suffix | User task | Persistence and cleanup |
| --- | --- | --- |
| `provider-quick-links-playwright` | Schedule → Preferences: reject empty fields; add a named URL containing literal `&` and percent escapes; close/reopen; remove; reopen again | Exact URL and label round-trip. Removes only the marker-owned link and verifies all original quick-link rows remain unchanged. |
| `pharmacy-editor-workflow-playwright` | Master Record → Prescriptions → Pharmacy: validate required name, add pharmacy, edit with confirmation, reopen notes/address, link/unlink/relink for a patient, deactivate with confirmation | Exact field checks, active association checks, reload after deletion. Owns its patient and pharmacy; refuses to delete a pharmacy unexpectedly linked to another patient. Requires `_rx` and `_rx.editPharmacy` write access. |

The scripts use UI controls for positive actions, database reads for independent
persistence checks, and narrowly owned cleanup. Expected validation/confirmation
dialogs are asserted; other browser/network failures remain fatal. They do not
send prescriptions or faxes, visit the example.invalid quick-link destination,
or claim appointment-screen token-expansion coverage.

Installed-DEB validation: both workflows pass on validation12 (Ubuntu 26.04,
8 GiB). The pharmacy editor was repeated three times after correcting a test
race that clicked Close while Bootstrap was still opening the modal. The check
now observes the real DOM transition before closing and waits for the modal to
be hidden; it does not invoke application handlers or use a fixed sleep. A second
broad-run race reloaded the opener during its own deletion refresh. The test now
waits for that refresh to settle before its independent persistence reload; the
corrected workflow passed again in the serial follow-up group.

The quick-link check exposed #3771: Add returned HTTP 403 because its dynamic
form lacked a CSRF token. It passes with the separate fix #3772. Other findings
from this promotion review are scratchpad integrity (#3767, fix #3768) and
pharmacy filtering (#3769, fix #3770). These test and fix PRs target
release/2026.08 independently; use their combined validation tree until merged.

The integration build passed 12,458 Java tests (zero failures/errors, 51 skips),
771 Node tests and 1,587 packaging/CLI tests. Suite-manifest tests passed all
18 cases. Code review follow-ups and the broad installed suite are tracked in
#3773; focused live passes alone do not certify every application workflow.

## Incoming PDF workflow (fixed package validation pending)

`npm run test:incoming-pdf-extraction-playwright` requires `INCOMINGDOCUMENT_DIR`
as seen by the test process, with queue `1/File` already created by the application,
plus `pdfinfo` and `pdftotext` (Ubuntu `poppler-utils`). Run inside the disposable
VM as its test administrator, or with permission to create service-owned fixtures.
The test creates three synthetic PDFs exclusively and assigns the queue service's
ownership, so a permissions error cannot masquerade as collision protection.
It preserves and restores the test provider's three incoming-document preferences.

The workflow navigates from the schedule through Inbox, opens its own PDF, checks
that all nine mutation verbs reject GET and a tokenless POST is rejected, refuses
whole-document extraction, preserves an existing destination, cancels without
submission, rejects an out-of-range page, then extracts page 2. Independent PDF
inspection verifies pages 1 and 3 remain and only page 2 is extracted; an unrelated
`T<source>` document must survive unchanged. Both outputs are reopened through the UI.

Installed validation12 negative controls confirmed #3775 (source changes on an
existing-output collision) and #3776 (GET rotation returns 200 and changes a PDF).
Issue #3777 / fix #3778 covers Cancel and range validation. The complete positive
workflow needs all three separate fixes and will intentionally fail on the old
package. Oversized range testing is confined to bounded Node tests, never an
unfixed browser. No output from these probes is a real patient document.

## Fixes from the pre-release issue review

Nine core-suite checks: seven for fixes that had only source and unit tests, one for the
PDF document preview, found broken while running them, and one for Send to MRP, whose
refusals had only Java tests. Each is entered the way a user reaches the page and reads the
stored rows afterwards. The two hospital-report checks, the PDF preview check and the Send
to MRP check need `DOCUMENT_DIR` (the installed document store) and skip without it; the
OHIP check needs `OHIP_DISK_DIR` (the application's `HOME_DIR`).

| Check / npm suffix | User task | Persistence and cleanup |
| --- | --- | --- |
| `demographic-inactive-care-team-playwright` | Master Record → Edit: a patient whose MRP, nurse, midwife, resident and enrolled-to provider are inactive shows each one selected and marked inactive; save with an unrelated change; then choose a rostered status and accept the question that sets Enrolled To to the MRP (#7003) | All five assignments are read back after each save. Two throwaway inactive provider rows and the patient's `demographiccust`, extension and archive rows are removed and asserted gone. |
| `demographic-stored-province-playwright` | Master Record → Edit → Update Record on a record that holds `BC`/`AB`, `OT`/`US` and `CA-QC`/`CA-NS` (#6986) | The stored provinces are read after each save: `CA-BC`/`CA-AB`, and the other four unchanged; never Ontario. Skips when `iso3166.2.enabled` is off. |
| `login-pin-length-playwright` | Login page with a five and a six digit PIN, a wrong six digit PIN, a seventh digit, and the original four digit PIN (#6993) | A throwaway login; only its `security.pin` is changed. Makes two refused sign-ins. Skips when the PIN is stored hashed or is not asked for. |
| `inbox-hrm-file-forward-playwright` | Inbox → list mode → tick a hospital report → Forward to a second provider, who signs in and finds it; tick another → File (#6990). One of the three reports listed has no result status (#7001) | `HRMDocumentToProvider` is read after each action: one unsigned row for the recipient, the sender's sign-off with its time, no `providerLabRouting` row. The filed report is still gone after a new search. Three owned reports, their files and a throwaway login are removed and asserted gone. |
| `hrm-viewer-relinked-patient-playwright` | Inbox → a hospital report → (remove) the patient → link a second patient → Master, Appt Hist, Msg, Tickler, E-Chart (#7000) | The request each button makes is read for the patient it names: the second patient every time, never the first. The link row is read after the unlink and the re-link. A second owned patient, the report and the admissions are removed and asserted gone. |
| `billing-on-bonus-claim-regenerate-playwright` | Generate OHIP diskette for one provider holding a patient claim and a bonus (status I) claim; download the file; then the R button regenerates it and it is downloaded again (#6994) | The bonus claim's HEH record has the health number, version code and date of birth blank, the patient claim's the chart's, both claims are billed, and regeneration leaves the claim records and the disk summary unchanged. The group-disk fixture's providers, both claims, the disk rows and the claim file are removed and asserted gone. |
| `typed-percent-keeps-session-playwright` | A request with a bare `%`; then Inbox → Search for a name holding `%`, `&` and `+` (#6991) | Reads only. The session id is compared before and after, and the inbox's own request for its list is watched for its status and the name it carries. |
| `inbox-pdf-preview-playwright` | With the login's Display Document As preference set to PDF: the document viewer popup, then Inbox → preview mode → the document's card (#6903) | The preview's element, its frame's request and the served bytes are read. One owned PDF with its routing rows is removed and asserted gone; the preference is put back as it was. |
| `document-send-to-mrp-playwright` | A document's page → Send to MRP → OK, first for a patient whose MRP number names no provider, then, on the same page, after the MRP is changed to an existing provider (#6990) | The answer, the box, the failure marker and every routing row of the document are read after each press: refused with nothing routed, then New in the MRP's Inbox. One owned PDF with its routing rows is removed and asserted gone; the patient's MRP is put back. |

`typed-percent-keeps-session` found a defect the source tests had missed: the lab search
page sent the typed name encoded, but the inbox it opened repeated the name unencoded in its
own request for the list, which was refused. `Index.jsp` now encodes every value of that request, and
`scripts/typed-text-request-encoding.test.js` runs the page's request builder directly.

With the PDF preference the document viewer, and each Inbox preview card, showed a blank
preview. The preview was an `<object>`, which every page's baseline policy refuses
(`object-src 'none'`, #6903), and the other checks never saw it because they run with the
default preference, page images. The preview is now a frame on the same display route.
`inbox-pdf-preview` failed on the policy violation before the change, and
`scripts/inbox-pdf-preview.test.js` keeps `<object>`, `<embed>` and `<applet>` out of the
web application.
