# CDS export operator guide

Use **CDS Export** at `/form/cdsExport` or the paired `carlos-ctl cds-export`
command. Both call the same durable application services. The implemented export
profile is `omd-5.2` (OntarioMD CDS 5.2). PCON is not an advertised export
profile. Export admission defaults off.

Read the [implementation contract](cds-export.md), [standards review](cds-export-spec-review.json)
and [release process](release-process.md) before enabling a deployment. Passing
XML validation does not establish clinical completeness or OntarioMD certification.

## Start on a new Debian installation

The package sets up private storage under `/var/lib/carlos-emr/cds-export`, creates independent
staging and delivery keys under `/etc/carlos-emr/cds-export-keys` and uses the clinic time zone.
Back up the keys and configuration with the data. A lost key must be restored from backup.

1. Sign in with administrator write access and demographic read access. Under **Administration**
   → **Data Management**, open **CDS 5.2 export (runs in the background)** and then
   **Chart export settings**. Sites with existing file policies continue using the registered
   recipient and audit IDs and do not have a browser settings page.
2. Supply the stable sender ID, clinic name, contact, recipient and agreed instructions for audit
   access. Verify any public recipient certificate with the recipient independently. Paste only a
   public X.509 certificate. Enable chart exports and save. Changing the policy invalidates delivery
   of jobs bound to the previous policy.
3. In the chart, choose **Export** and check the prefilled number. Alternatively choose a named
   patient set, a roster or patient numbers. Set membership is resolved at submission. Each
   patient still requires access. Keep **Reports** selected for encounter forms.
   **Laboratory results** is selected by default and requires `_lab_sensitive` read access,
   even for a chart with no lab results. No role has that right on a fresh installation.
   If the transfer requires lab results, arrange authorized access before submitting.
   Clear **Laboratory results** only if the agreed transfer excludes them. A refusal
   for a missing right creates no job.
4. Keep password protection unless another approved delivery method applies. Submit the job and
   check its status. Download the package after processing. For a password ZIP, use **Show ZIP
   password** separately. This repeats the authorization check and records password access. Send
   the password over a different secure channel. Use an AES-compatible archive reader such as
   7-Zip to extract the inner `cds-export.zip` on private encrypted storage. Extract that ZIP to
   read the transfer files. The certificate option uses the CMS instructions below.
5. An administrator may permit unencrypted delivery. The operator must explicitly acknowledge the
   warning for each submission. Protect the ZIP in storage and during transfer, including all
   extracted files, audit material, ReadMe and event log. An unprotected ZIP supplies no transport
   or storage protection on its own.

The companion CLI change in [carlos-ctl #65](https://github.com/carlos-emr/carlos-ctl/pull/65)
also retries setup during `finish-install`, including automatic recovery on boot. A failed
retry keeps the incomplete-install marker. These commands and the recovery hook require
a CLI release containing that change. The currently pinned 1.6.2 predates it.

On the paired CLI, `sudo carlos-ctl cds-export setup-status` checks the installation and
`sudo carlos-ctl cds-export repair-setup` provisions missing defaults. Repair leaves configured
paths, properties and keys intact. Resolve setup warnings before enabling admission. Restart the
application after editing its property files.

If setup reports `CDS_SETUP_RESTORE_KEY`, restore the original staging key named by
`cds.export.masterKey.active`. For `CDS_SETUP_RESTORE_DELIVERY_KEY`, restore
`delivery.hmac` from the same installation. Keep both in the configured master key
directory. The setup helper refuses to create substitute keys for a configured store.
`CDS_SETUP_ZONE_INVALID` means the clinic needs a valid time zone such as
`America/Toronto`. A mismatch between import and export time zones also requires review.

### Managed configuration and custom storage

`CDS_SETUP_PROPERTIES` means setup could not safely read or update
`/etc/carlos-emr/carlos.properties`. A root-owned link can point directly to a
root-owned regular file. Keep every directory in both paths root-owned and free of
group or other write access. Repair appends missing defaults in place and keeps the
link, target inode and existing policy configuration. Resolve any concurrent edit
in the managed source before retrying.

`CDS_SETUP_ACCESS` means the `carlos` service account cannot reach or use a required
path. Check search permission on every parent and read access to the properties
and key files. Typical modes are `0750 root:carlos` for protected directories,
`0640 root:carlos` for files and `0700 carlos:carlos` for private data directories.
Keep shared service data outside home and temporary directories.

The packaged service permits writes to the `store`, `import` and `settings`
directories under `/var/lib/carlos-emr/cds-export`. For a custom export store,
import staging directory or settings directory, create the private directory
first. If setup reports `CDS_SETUP_SANDBOX`, use `sudo systemctl edit carlos-emr`
to grant access to each required directory. For example, an installation with
three custom directories could use this drop-in.

```ini
[Service]
ReadWritePaths=/srv/clinic/cds/store
ReadWritePaths=/srv/clinic/cds/import
ReadWritePaths=/srv/clinic/cds/settings
```

Include only the directories in use. Keep the selection, policy and key roots
read-only for the service. Run `sudo systemctl daemon-reload` and
`sudo systemctl restart carlos-emr`, then repeat `sudo carlos-ctl cds-export setup-status`.
Setup refuses custom writable locations outside the packaged roots if it cannot
confirm a grant from systemd. Retain the original store and keys for existing jobs.

### Export a form separately

Open **Export forms** under **Administration** → **Data Management** or on the CDS page. Choose an installed form and format, then one
patient number or one patient set. PDF takes the current record, FHIR R4 includes all
versions and XML follows the package. This download is separate from chart export jobs.

By default, the ZIP withholds XML with missing required elements. To inspect those
files, select **Include incomplete XML for review** before downloading. The ZIP puts
them in `incomplete/record-N.xml`. XML with no missing required elements stays at the
root as `record-N.xml`. The option leaves PDF, FHIR and record refusals unchanged.

To see the underlying answers, select **Include saved form as FHIR R4**. This separate
checkbox adds `source/record-N.fhir.json` for the same eligible revision, even when
its incomplete XML is withheld. A refused record supplies no source file. Leave the
box unchecked to limit disclosure. The file can contain answers the XML omits,
patient and record identifiers, and the author. Choose standalone FHIR R4 for all revisions.
Both XML options reset after submission. Select them again for each download.

**The ZIP is unencrypted.** Acknowledge the protection requirements and use secure
storage and transfer.

1. For XML, `records` in `result.txt` counts only XML documents, including review copies.
   When required elements are missing, check `incompleteXmlIncluded` and
   `incompleteXmlWithheld`. If you requested saved forms, check `sourceFhirIncluded`
   and `sourceFhirFailed`. A FHIR encoding failure leaves the XML decision unchanged.
   `incompleteCharts` counts each affected chart once.
2. Match files by `N`. Each eligible record gets a number, including withheld records,
   so the XML filenames can skip numbers. With either choice, look in the ZIP root
   for `record-N-missing.txt` listing absent required elements and `record-N-omitted.txt`
   listing saved answers the format could not carry. Each list appears when needed.
3. If present, open `record-N-review.txt` for [reasons and source identifiers](native-forms/spec/README.md#xml-review-reasons).
   Compare them with the saved revision and the requested demographics. A value may
   exist elsewhere in the chart or be unusable in this format. The report also flags
   explicit unassessed defaults where the edition has no corresponding question.
   Those elements count as present.
4. In the FHIR `QuestionnaireResponse`, match question identifiers to `linkId`.
   Check the item's `stored-value` extension if it has no typed answer.

When reviewing history, keep the package that saved each record installed. A change
to the missing-element check alone leaves the XML rules compatible. The stricter
check applies. If a release lacks the selected format or uses different mapping
rules, the ZIP skips that record, counts the chart as incomplete and checks the
remaining eligible records individually. A change to the installed generation
during the export stops further reads for that chart.

The download does not validate the recipient's XML schema (XSD). Check conformance
before delivery, even if every element is present. Use only packages released for your
clinic and validated with your recipient. If your clinic must deliver Rourke
2009 XML, **defer the upgrade** until the clinic has an approved package release
and your clinical lead and recipient accept the [documented differences](https://github.com/carlos-emr/carlos-forms-rourke/pull/3).
The chart summary and optional FHIR file preserve information for review. Neither
guarantees that the recipient can import a complete XML record.

### Check export access before upgrading

The old **Demographic Export** and dedicated Rourke XML pages have been removed.
Replace bookmarks with `/form/cdsExport` for charts and `/form/exportForms` for
standalone forms. Old requests do not redirect or submit jobs. Check the
[Ontario and BC comparison](cds-chart-comparison.md) with the clinic before rollout.

1. Review the operators who previously used `_demographicExport`. The new pages
   require `_demographic` read and either `_admin` write or `_cds_export` write.
   The two Administration menus also require `_admin` or `_admin.backup` read to show
   **Data Management**. Backup or old export access alone grants no export rights.
   Only assign `_cds_export` write to operators authorized to export multiple charts.
   The upgrade makes no automatic grants.
2. Complete [setup](#start-on-a-new-debian-installation) before staff need charts.
   The CDS menu stays available for setup when admission is off. The patient chart
   button appears only when export is enabled, a profile qualifies and the operator
   has the required rights. The old PGP settings cannot enable CDS or configure
   its recipient. Check delivery and decryption with a synthetic chart.
3. Exercise each role with a single patient, a patient set, a denied patient and
   a form with a narrower read right. Verify the review report, the expected chart
   summaries and each required form package. Resolve any held charts or refused
   prints before promising a complete delivery.

**Check the patient list before switching provider exports.** To reproduce the
legacy provider picker, choose **Primary provider (MRP) roster — active patients
only (AC)**. The existing all-status option also selects inactive patients.
In both modes, a selected chart brings its entire Merge Records group, which
can include inactive records. Confirm authority to disclose the full group.

**Confirm the spelling of each saved patient set.** CDS matches the exact name,
including case and accents, even if the database treats two names as equivalent.
It excludes archived memberships and counts each selected patient number once.
If no members remain, CDS refuses the selection. It never runs a saved query in
place of an empty set. Check the membership first if the old export relied on
either behaviour. The same name check applies when exporting a form separately.

## Prepare a deployment with file policies

1. Install the matching application and CLI candidate, apply the normal forward
   Flyway migrations, and retain database, document and durable CDS storage backups
   together. Use Java25 and the same frozen application/dependency/timezone bytes
   for web and CLI work. An accepted job records those compatibility bindings.
   The CLI uses a minimal `C.UTF-8` process locale and sets Java's default time
   zone to the configured clinical zone. Give the web JVM the same effective
   locale and default zone ID; equivalent aliases such as `UTC` and `Etc/UTC`
   are different runtime bindings and prevent shared recovery. On Debian installs,
   set `CARLOS_TZ` in `/etc/carlos-emr/carlos-emr.env` to the exact configured
   clinical zone ID, then restart the service before submitting a job.
   Original import fingerprints and metadata must never be rewritten to force
   compatibility. After an upgrade, a READY package stays downloadable until it
   expires; it does not depend on the build that made it. A job that was queued or
   still running when the export implementation changed ends in review with
   `CDS_EXPORT_RUNTIME_CHANGED` and must be submitted again. Rebuilding identical
   source (a new build date or build number only) does not change the binding.
2. Keep `cds.export.enabled=false` until the deployment's permissions, policies,
   storage and recipient-tool checks are complete. Import enablement is independent.
   Export does not require enabling import or entering an import maintenance window.
3. Grant the acting provider/account the independent export permission or current
   administration authority, demographic reads and every selected clinical-domain
   and patient-specific read. The ledger migration seeds the administrator export
   permission; it preserves an existing customized grant/denial on replay.
   A saved job ID or Unix root identity does not replace clinical authorization.
   Selecting Laboratory Results also requires read access to `_lab_sensitive`,
   which no role receives by default, selecting ProblemList requires read
   access to `_dxresearch` (the Disease Registry), and selecting Reports requires read
   access to `_eform` (Reports carry every eForm of the chart; the doctor role has it by
   default). Every export also requires read access to `_rx`, because each chart's preferred
   pharmacy is read with its demographics, and selecting clinical notes, alerts and special
   needs, ProblemList, risk factors, or personal, family or past health history requires read
   access to `_eChart`, because each chart's case management is read whether or not it holds a
   note. Admission checks every selected category's
   role-level right and refuses a missing one by name (CLI exit 3, browser
   "Export refused" notice naming the right) before anything is accepted.
4. Configure `cds.export.clinicalZone` explicitly and consistently with the clinic
   and `cds.import.clinicalZone`. Configure protected selection, retained import,
   export-store and master-key roots. Store/key IDs are immutable bindings for
   accepted jobs; retain the original configured roots/keys while their artifacts
   remain available. Never rotate a missing or invalid existing key as a recovery
   shortcut. An installation that has imported CDS charts also needs the import's
   native-baseline witness key files (`cds.nativeBaseline.keyRoot`, see the import
   configuration) to re-export them; without them the job stops with
   `CDS_EXPORT_NATIVE_BASELINE_KEY_UNAVAILABLE`.
5. Configure the root-controlled sender, recipient certificate and audit arrangement
   under `cds.export.policyRoot`. The exact manifest/file hashes, recipient pin,
   validity, scope and approved audit text are rechecked at disclosure boundaries.
   See [registered policy](cds-export.md#registered-disclosure-policy) for file
   shapes and ownership requirements. Request-supplied certificates/paths are not
   accepted.
6. Establish a usable arrangement for complete historical patient audit access
   after migration, including information outside the exported CPP. Record its
   actual access instructions and approved provider/recipient/profile scope in
   the audit registration. Confirm the recipient can use it and agree how long it
   remains accessible. The registration verifies an approved arrangement and
   binds its bytes; software cannot independently prove an external archive or
   support agreement is available. The export carries each patient's current
   demographic snapshot and enrolment history only. Superseded demographic values
   (earlier names, health cards, addresses, phone numbers, physicians, extension
   values, alerts and patient notes kept in `demographicArchive`,
   `demographicExtArchive` and `demographiccustArchive`) are not exported, and this
   arrangement is where they remain available.
7. Verify the receiving recipient tool authenticates CMS AES-256-GCM with RSA-OAEP
   SHA-256/MGF1-SHA-256 and opens the exact resulting ZIP. The recipient keeps its
   private key. The application stores only the registered public certificate.
   Confirm the receiving importer accepts the chosen profile/package before a
   production transfer.
8. Enable admission when those deployment prerequisites and the candidate's
   executed release checks are satisfied. Leave the online worker enabled for
   browser/detached work. A paused or absent compatible web worker leaves a
   durable job waiting; detached acceptance does not mean completion.

The database source gate needs full schema visibility to detect unreadable or
unreviewed sources. Capturing the stock nontransactional Rourke table additionally
requires a READ lock on it, held only while each chart's rows of that table are read. A missing permission or unknown populated source
requires review; deleting clinical rows or weakening the gate is not a resolution.
Catalogue matching follows MariaDB's existing table-name case mode. Column names, types,
collations and keys remain exact, and unknown or ambiguous table mappings still require review.

Document reports read their files from the configured `DOCUMENT_DIR`. That directory,
each of its parent directories and every directory and file below it must be the real
directory or regular file (never a symbolic link), owned by `root` or the account the
export runs as, and not writable by group or others. Configure `DOCUMENT_DIR` with its
real path: a path that passes through a symbolic link, such as the packaged
`OscarDocument` compatibility link or a symlinked data volume, or a group-writable parent
stops the whole job for review with `CDS_EXPORT_DOCUMENT_STORAGE_UNTRUSTED` before any
document is read. A problem with one document holds only its patient:
`CDS_EXPORT_NATIVE_REPORT_FILE_MISSING` (the file the document row names is not there, for
example after a purge), `CDS_EXPORT_NATIVE_REPORT_FILENAME_UNSUPPORTED` (a stored name
that is absolute, leaves the directory, or contains a colon, backslash or control
character). A document of any size is exported: `cds.export.maxDocumentBytes` (1 GiB, which held
the patient of a larger file with `CDS_EXPORT_NATIVE_REPORT_FILE_TOO_LARGE`) is retired; a value
still set is ignored and named once in the log (`CDS_EXPORT_RETIRED_SETTINGS_IGNORED`).

Each patient's file is in a folder named for the patient's primary physician (MRP) and
billing number. A physician with no billing number recorded keeps a folder with the name only,
and patients with no primary physician are in the `Unassigned` folder; neither holds a patient.

## Submit and recover a browser job

Open the normal authenticated CDS Export page. Choose the authorizing provider,
optional facility, a patient set, the primary-provider/MRP roster or explicit patient
numbers, the clinical categories, registered recipient and approved audit
arrangement. Demographics are always selected. Choose either all patient statuses
or active (`AC`) patients only for an MRP roster. Both use the assigned provider
independently of enrolment. Patient status is checked when the roster is captured.
Resuming from that selection preserves the original list.

On a clinic-managed site, **Show ZIP password** appears only when the selected
job has a downloadable password-protected package. Changing the delivery choice
for a new submission leaves earlier jobs unchanged. For a certificate or an
acknowledged unprotected ZIP, use **Download package**. If the page loses its
connection, refresh the saved job before trying to download again.

Keep the generated submission key. Submit once. HTTP 202 confirms an immutable
durable request; processing continues online after the response. Reload or reopen
the saved job ID, or use **Check submission** with the original key after a lost
acknowledgement. Reusing that key cannot create another job with different intent. The
page waits as long as the server keeps answering; it gives up only after 30 seconds with
no answer at all, and then says the submission could not be confirmed and names the key
to check.

While a worker runs a job, the page shows its stage and how many patients it is exporting,
with a moving progress bar. A patient is counted as processed only when the package is
published, so the exported and held counts appear when the job ends (`processedPatients` in
the command line's status stays 0 until then). A long capture is not a stalled job. A job no
worker owns (waiting, or stopped by a restart) shows its plain count and no moving bar, and
needs a resume. A stopped job that keeps finished charts for a resume says how many and until
when; after a resume, the page says how many charts were adopted unchanged and how many were
built again (see "Resuming a stopped export").

Only **Transfer package ready** with complete patient counts and an available
artifact permits package download. The POST download rechecks current clinical
and disclosure authorization. A stale/offline status disables controls until the
server confirms the job again. Download diagnostics separately when a job needs
review; a diagnostic report is not a clinical package.

Cancellation and resume use the observed revision. Lease-only heartbeats preserve that revision;
state, progress and control changes still invalidate stale observations. If a control outcome cannot
be confirmed, refresh the original job before retrying. Logging out or closing
the page does not cancel an accepted export.

## Use the command line

Run as an authorized Unix operator through sudo. Root-issued delegation is bound
to the exact arguments, and the provider still needs current clinical permissions.

Every value the demographic screens write is exported; none holds the patient. The patient
alert (the Alert box) is exported as an AlertsAndSpecialNeeds item when that category is
selected. Details CDS 5.2 Demographics has no place for (preferred name, alias, pronoun, gender
identity, the referral doctor, the nurse, resident and midwife, the "Date Joined" and health card
"EFF Date", ethnicity, consents (including "No Consent" on a contact or pharmacy, which is an
instruction not to contact them), paper-chart status, First Nations details, a site's own extra
fields, and a phone extension or mobile number too long for the CDS phone element) travel exactly
in one NewCategory record per patient,
`CARLOS.NativeDemographic.v1`. Select NewCategory to send them; without it they are not
exported and the ReadMe says so. A care-team provider is sent with the provider number and the
provider's public name. No demographic value holds the patient, including one an interface
other than the demographic screens saved (the REST API, the registration feed): a name, sex,
status or birth date the screens would have refused is exported by a documented rule (an empty
name, gender U, an empty status, the birth date 0001-01-01), a character no XML file can hold is
shown as U+FFFD, and the stored value travels exactly in the `CARLOS.NativeDemographic.v1`
record, which a CARLOS import restores. A hidden or repeated extension row is exported the same
way, and so is a value a receiving CARLOS would otherwise store in another form (a language code
such as ENG, an issuer or province such as CA-ON, a postal code typed with its space, a health
number with spaces).

The same holds for roster, pharmacy and contact values: a fee-for-service or clinic-defined
roster status, a roster entry missing its date, a second preferred pharmacy, Phone 2 or Notes on
a pharmacy, an inactive or internal contact, an e-mail with a "+", a SIN typed with spaces and a
province of "Other" all travel in the `CARLOS.NativeDemographic.v1` record instead of holding the
patient. A specialist or dietician on the health care team (an external contact) is exported as
a Demographics Contact whose purpose is the role ("Specialist", "Dietician"). Removed pharmacy
links and deleted contacts are no longer in the chart and are not exported. No contact, health care team or
pharmacy value holds a patient: two family or referring physicians on the health care team (the
element states one, so neither is chosen and both travel in the record), a physician with the
MRP box ticked, a name longer than 50 characters (written as its first 50, stored whole in the
record), a contact saved without a name, a long or legacy relationship, and a pharmacy link that
points at a missing row or shares first rank with another are all exported, with the stored
values exact in the `CARLOS.NativeDemographic.v1` record. A patient
re-rostered without a termination is exported with the current enrolment; the earlier episode's
snapshot stays in the audit arrangement. A roster entry missing its date is not written as an
enrolment: the OntarioMD guide requires the date and CARLOS's own importer refuses one without
it.

A chart that came from an earlier CDS import and was then edited in CARLOS is exported like any
other chart: the patient moved (a new city or postal code on an imported Formatted address, one
with several street lines, or two addresses of one type), a new mobile number where the imported
one had an extension, a phone of a type the file had twice, edited middle names, a value or date
the import kept only in the file (a time-zone offset included), an edited patient note that was
too long to import, re-rostering, a move to fee for service or another physician. The current
CARLOS value is exported and the imported value it replaced stays in the import's protected
source fields, listed as replaced in the export audit; it is not in the package. Unedited
imported charts export exactly as before, and a save that leaves an imported-only value blank
does not erase it. An imported enrolment that CARLOS no longer shows (the patient was moved to
fee for service, non-rostered or another roster status, or re-rostered to another physician,
without a termination) is not exported as a current enrolment: like an earlier roster state on
any chart, it stays in the import's protected source fields and the audit, and the file carries
the current state instead (the new enrolment, or the fee-for-service state in the NewCategory
record). Closed imported enrolments, an imported enrolment that is still current, one ended
with a termination in CARLOS, and the whole history of a chart whose roster was not edited
export as imported. An imported contact deleted in Manage Contacts is not exported, and one
marked Inactive travels in the native demographic record, as for any chart; a person deleted and
added again, or added again with a second relationship, is exported as one contact with the
current relationships. An imported preferred pharmacy removed on the
prescription pharmacy screen is not exported, and when another pharmacy was made the first
preference that pharmacy is exported as PreferredPharmacy and the imported one travels in the
native demographic record. In each case the imported values stay in the import's protected
source fields, listed as replaced in the export audit. An imported contact edited in the contact
editor or saved again in Manage Contacts is exported with what the chart now says: an edited
first name replaces the imported first and middle names, an edited phone replaces the imported
number of that kind, a changed relationship or emergency-contact or decision-maker box replaces
the purposes it stood for, and everything not edited stays as imported. A contact whose file gave
it several purposes (the relationship box then reads "Multiple source purposes; see imported
Contact details") keeps those purposes until that relationship is changed. A family or referring
doctor added to the health care team of an imported chart is exported as that chart's physician.
Still held: an imported chart that matched an existing CARLOS chart whose values the import
cannot prove.

Native chart support includes demographics/external physicians, all seven history/note
categories, prescriptions and printed scripts, current measurements, supported
HL7 ORU results, and document reports with their attachments. A document is exported as
the chart shows it: an uploaded or scanned document as its file, declared with the type its
stored name or content type gives when the file's bytes bear that out (otherwise as the type
the bytes show, or `bin`), and an Add HTML or Add Link document as its stored HTML text. A
deleted document, or one whose patient link was deleted, is not exported and does not hold
the patient. The package does not say how a document was received (Media), because CARLOS
does not record it. Every review of a document is exported as a ReportReviewed with the
reviewer's name, OHIP number (six digits only) and review date: the first reviewer, each
later reviewer, each review record and each provider who acknowledged the document in the
inbox; the same provider reviewing on the same day is written once. The element holds a date
only, so the exact review times, and every inbox comment on the document, are kept in the
report's Notes. Unacknowledged and unclaimed inbox routes are not exported. The reviews of a
deleted document are not exported either, like the document. A document that came from an
earlier CDS import is exported from its imported elements, unchanged; a review recorded in
CARLOS afterwards (acknowledging it in the inbox, with or without a comment, or a review
record) is added after the sending EMR's reviewers as one more ReportReviewed. The review rows,
with their exact times and comments, are added to the report's Notes when the imported report
has none, was not edited in CARLOS and the text fits the 32,000 characters CDS allows;
otherwise they travel in a separate Text report, "CARLOS reviews of an imported report",
beside it (the sending EMR's Notes are never rewritten, and a long text is carried whole
rather than holding the patient). An imported document reviewed or
edited through the document's edit page is exported too: the review is one more
ReportReviewed, an edited class, subclass, source author or facility, observation date or
received date is exported as it now reads, and every edited value (description and type
included) travels with the value it replaced in that separate report. When the
file of an imported document was replaced on the edit page, the current file is exported as the
report's content, and the name, type and SHA-256 fingerprint of the file the import brought
travel with it. The imported file itself is still in CARLOS's document directory (the edit
page does not delete it) but is not put in the package, since the chart no longer shows it.
An imported report that the import kept for review of its file type (an HTML file, a file of a
type CARLOS does not recognise, or text whose encoding the sender did not state) is exported
like any other, with the type the sending EMR declared and its original bytes; it does not hold
the patient. Every type CARLOS's own export declares except `html` and `bin` (PDF, text, JPEG,
PNG, TIFF, GIF, BMP, Word `doc` and `docx`, RTF) is imported as that type when its bytes bear it
out, so a CARLOS-to-CARLOS move keeps the documents viewable; HTML is never shown as a web page
inside CARLOS (see the [import contract](cds-import.md#report-file-types)). An imported report
with an empty file still holds the patient, as does one the sending EMR marked as Text although it
is a file (or as Binary although it is text), which a CDS file cannot carry unchanged.

A document restricted to a program is exported when the exporting provider, and the operator
when one runs the export, both work in that program (are members of it under Program
Management), which is who the chart shows it to; a document flagged as restricted but without a
program is shown to everyone and exported. When either does not work in the program, the
patient is held with `CDS_EXPORT_DOCUMENT_PROGRAM_SCOPE`: add the provider to the program, or
run the export as a provider who works in it, and export the patient again.

Hospital Report Manager (HRM) reports filed to a chart are exported as Reports entries and no
longer hold the patient. Each report is exported from its stored HRM message as the report
viewer shows it: the report text, or the attached file (PDF, image) of a binary report; its
class and subclass, event and received dates, author, sending facility and facility report
number, accompanying observations (OBR content), result status, message ID and recipient.
Each provider sign-off with a sign-off time is a ReportReviewed with the provider's name, OHIP
number and date; the exact sign-off times, the comments on the report (with their authors'
names), its subclasses and the details CARLOS keeps about it (description, category, duplicate
count, the patient identity the report named) are in the report's Notes. A deleted comment and
unsigned inbox routing are not exported. A report whose stored message file is missing, or not
recorded, is still exported from what CARLOS recorded about it (class, subclass, dates, facility
report number, observations), with a Notes statement that its content could not be read; a
stored file that is not a readable HRM message is attached exactly as stored (`xml`). Only an
unusual link holds the patient: a link whose chart or report number is spelled other than
CARLOS writes it (`CDS_EXPORT_HRM_REPORT_LINK_REQUIRES_REVIEW`) or a sign-off state CARLOS never
writes (`CDS_EXPORT_HRM_SIGN_OFF_STATUS_REQUIRES_REVIEW`). A message that holds several reports
is exported as one report for each (CARLOS shows the first and says that the file holds more; the
Notes of each say which one it is). A report, document or embedded laboratory document whose comments and reviews are longer
than Notes can carry (32,000 characters) is exported with a second report beside it, subclass
"CARLOS context of a report", that holds the complete text; the first report's Notes name the
reference that both carry. HRM files are read from `DOCUMENT_DIR` under the
same storage rules as document files. HRM reports not yet matched to any chart are still left
out and counted as unlinked inbox rows (see below).

Revised notes retain
the original and edits in one clinical occurrence. A clinical note whose latest
revision is archived (removed from the active record) is still exported, because the
encounter list still shows it, but its text begins with a statement that it is
archived and not current: ClinicalNotes has no status field, and the receiving
importer, CARLOS included, files it as an ordinary note carrying that statement. An
archived family history, past health, problem, risk factor or alert item likewise has Notes
that begin with a statement that it is archived and not current; its archive state also
travels in `CARLOS.History.Archived.v1`, from which a CARLOS importer restores it. A
history item longer than its description element (250 characters, 120 for a risk
factor, 1,000 for an alert) has no description; its complete text is in the versioned
`CARLOS.History.Narrative.v1` residual (whitespace escaped), from which a CARLOS
importer restores the item's exact text, and also in Notes when Notes has room for it
(32,000 characters for family history, 64,000 for past health, problems and risk
factors). An alert's Notes are no longer than its description, so a long alert travels
in the residual only. No length of a history item holds the patient: when the Notes a sending
EMR wrote, the current text and the item's other values (Treatment, Exposure Details and the
like) do not fit Notes together, whole parts are left out, never cut, and each stays exact in
the item's CARLOS residual. Text pasted with a character an XML document cannot carry (a
control character from a word processor, for example) does not hold the patient either: the
exported text shows the replacement character (U+FFFD) where it stood and the exact text travels
in the record's CARLOS residual; the same rule applies to the master record note, to stored
HTML documents and to inbox comments. A master record note longer than the 64,000 characters
CDS allows is written as its first characters followed by the line "[CARLOS: shortened to the
CDS limit of 64,000 characters]"; the whole note travels in the CARLOS demographic record
(NewCategory), from which a receiving CARLOS restores it. A receiving CARLOS also restores the
exact text of a note, CPP item, patient note, prescription, allergy or vaccine value shown with
U+FFFD (see `docs/cds-import.md`). Personal history, which CDS allows only as
residual data, travels in the same carrier, so a CARLOS importer restores it exactly, line
breaks included. That carrier is an escaped JSON string (quotes, `\u0020` for each space,
`\n` for each line break), which another EMR shows literally, so the same text is also
written in plain words in `CARLOS.History.NarrativeText.v1`, followed by the item's Social
History Start Date and Resolution Date; residual content is collapsed to single spaces by
every schema-aware reader, so this copy is written that way. A CARLOS importer never reads the
copy.

Note access is decided per note, in the note's own program, because an export has no
selected chart program. A note filed under a program needs the provider's single
membership in that program, the note role's read grant (same role, role default or
program grant) and, when facility filtering is on, the export's facility. A note
filed with no program (`program_no` empty or `0`, written by a provider without a
program) needs only the patient's program domain, as in the chart when no program
is selected. The chart opened with a selected program applies that program's role
grants to every note and hides role-less unscoped notes, so the export can include
notes such a chart view hides. A patient issue filed under a program is exported when
it is the program of its linked notes or one the provider works in. CARLOS keeps one
issue per patient for every program, so in a clinic with several programs a note can
be filed under an issue another program created; such an issue is exported with the
notes that link it, as the chart shows it beside them, and its program is carried
(`FOREIGN_PROGRAM_ISSUE_FOLLOWS_LINKED_NOTE_ACCESS`). Only an issue of a program the
provider does not work in that no exported note links (picked in the encounter
editor and never saved with a note) still holds the patient for review.

A note that CARLOS attached to another record is exported with the other notes, and says
what it is attached to. CARLOS attaches a note when a document is filed ("Document ...
created at ..."), a prescription is discontinued (the reason), an eForm or a tickler is
saved with a note, or an e-mail is sent; a CDS import made by an older OSCAR release
attached its data notes (text starting `imported.cms4.2011.06`) to other notes, allergies,
prescriptions, preventions or the patient record. Each such note is exported once, as the
encounter shows it: a ClinicalNotes entry whose text begins with a line such as
`[CARLOS: this note is attached to another record in the sending system: document 12.]`,
or, when the note is filed in a CPP section, that CPP item, which keeps the same facts in
its supporting data. The record type and number of every revision's link travel exactly in
the note's source details. The note is not copied into the allergy, medication, lab or
report it is attached to: it stays under the note's own program access rules. Charts with
such notes are no longer held. A link whose note no longer exists, or whose note names a
patient number with no chart, still holds every chart for review.

A CAISI group note is exported once, with the chart it was written in, never with the
other charts it was shared with. In a recipient chart the shared note is a read-only
display of another chart's note (group notes often name the other members), so it is not
part of the recipient's package, and sharing a note no longer holds the recipient chart.

Choose all seven history/note categories together: PersonalHistory, FamilyHistory,
PastHealth, ProblemList, RiskFactors, AlertsAndSpecialNeeds and ClinicalNotes. Select
NewCategory when exporting native measurements/labs or printed prescription context.
It carries generic observations, complete original lab messages and printed script
history. If you leave NewCategory out, no chart is held for it: each chart is exported from
its standard fields and the ReadMe lists, for each patient, how many records were not exported
and why (`Patient records not exported: Printed prescription records
(NO_CDS_ELEMENT_NEW_CATEGORY_NOT_SELECTED): 3`, and likewise for laboratory report source
records, inbox comments on imported laboratory results, measurement source records,
measurements with no CDS element, and appointment source records). A measurement with no CDS
element and a printed prescription's text exist only in NewCategory, so they are not in such
a package at all. Deleted measurements (a clinician's deletion or an HL7 result superseded by a
newer version) are not exported, as with the legacy exporter. Lab results that CARLOS
copies into the measurement flowsheets travel only with their HL7 report under
LaboratoryResults, never as care elements: without LaboratoryResults they are not exported.
With it, a copied result whose report is no longer linked to the patient (the lab was unlinked
or matched to another patient) is not exported either and does not hold the patient: the
ReadMe lists such readings for the patient by test name, date and count (`Patient records not
exported: Laboratory readings whose report is not linked to this chart (HbA1c, 2020-02-29): 2`).
Unlinking a lab now archives the readings it filed, so the ReadMe lists only readings that an
earlier unlink left on the chart, including charts migrated from OSCAR 19; unlinking the same
report again archives them.
Excluding a required supporting category requests review; the exporter does not silently expand
the accepted selection.

A lab's inbox acknowledgements are exported. Every provider who acknowledged an HL7 report
(Acknowledge in the inbox or lab view) appears as a ResultReviewer on every result of that
report, with the provider's name, the OHIP number when the provider record holds a six-digit
OHIP billing number, and the acknowledgement date and time. An acknowledgement or inbox
comment is never lost: the routing row that carries it travels whole in the report's
NewCategory supporting record (`CARLOS.NativeLaboratory.v1`), with its provider number,
status and time. Routes that are new, filed without acknowledging, removed from an inbox or
waiting in the unclaimed inbox are inbox workflow and are not exported. A route with a
status CARLOS does not write (anything but new, filed, removed, acknowledged or blank) or an
acknowledgement by a provider number with no provider record holds the patient. A lab that
came from an earlier CDS import is exported from its imported elements, which keep the
reviewers the sending EMR recorded; a provider who acknowledged it in CARLOS is added after
them as one more ResultReviewer, and an inbox comment on it travels whole in a NewCategory
record (`CARLOS.ImportedLaboratoryReview.v1`); without NewCategory the result is still
exported and the comment is listed in the ReadMe as not exported.

Lab feeds are exported as CARLOS received them. A report uploaded inside an XML file (Excelleris
ON, PATHL7) is stored with a line feed between its segments and is read the way CARLOS's lab
display reads it; before this release every such report held its patient with
`CDS_EXPORT_NATIVE_LAB_INCOMPLETE_MESSAGE`. Export those patients again. A structured numeric result (such as ">60"
for eGFR, or a titre "1:20") is the result text with its unit. An embedded document (the PDF
pathology, cytology and histology reports LifeLabs sends through Excelleris) is a Lab Report
under Reports, attached as the decoded file, with the report's accession number in its Notes
and the report's inbox acknowledgements as its reviewers; a document the patient or the
laboratory blocked says so in its Notes; without Reports the chart is still
exported and the document is listed in the ReadMe as not exported. A time the laboratory sent
only to the minute or hour is exported as its date (CDS requires seconds, which are never
invented); the exact time is in the NewCategory record. An ordered test with no result yet (a
pending, cancelled or fee line) adds no result and travels only in that record. A result the
laboratory sent without a collection time (no OBX-14 or OBR-7, as in Epsilon's general results)
is exported with the report date the chart lists for that lab, at the precision the laboratory
sent it, and the NewCategory record says that the message carried no collection time and which
field the date came from; when the upload stored no date, the date is the message's own time
(MSH-7) or, failing that, the day CARLOS received the report. No laboratory value holds its
patient any longer: a value of any type, including a malformed structured numeric, is the
laboratory's text of it; a laboratory name that is missing is written empty; a time that is no
calendar time, or whose offset no date-time can hold, is stated in the result's laboratory
information as `Collection time sent by the laboratory: ...` or `Requisition time sent by the
laboratory: ...`; and a report whose header names another message type (Spire sends `MDM^R01`),
whose segments are indented or whose comments were broken across lines is read the way CARLOS's
lab display reads it. Export patients held for those reasons again. A stored lab message that
names several patients (a batch some lab feeds send) no longer holds the patient: only this
patient's part of it is exported, the part whose patient identity matches the chart by health
number or, when the message gives none, by name and birth date, as the lab inbox matches a lab to
a patient. Another patient's results never leave the clinic. When no part of such a message is
the patient's, nothing of it is exported and the ReadMe names the report for that patient
(`Patient records not exported: Laboratory report naming several patients, none of them this
patient (2026-07-09, Example Lab, accession 123): 1`); check the lab's patient match.

Vaccines export under Immunizations. A name, manufacturer, lot, route, site or dose typed
longer than CDS allows (120 characters; 250 for instructions) is not cut and does not hold the
patient: it is written whole in the vaccine's Notes as a labelled line ("Name: ...",
"Lot number: ..."), and a vaccine whose name moved there is named by its prevention type. Prevention screenings (the Screenings types and
OtherB) export only under PastHealth, so a package without the history categories carries no
screening history; its ReadMe says so. Superseded or removed prevention versions are not
exported: when a prevention is edited, CARLOS keeps the earlier version as a deleted row, and a
deleted prevention is also only flagged. Only the current version of each prevention is sent,
as the legacy exporter did, and the earlier versions do not hold the patient for review.

A prevention restricted to a program (data from OSCAR 19 or CAISI; CARLOS itself never sets
one) follows the document rule: it is exported when the exporting provider, and the operator when
one runs the export, both work in that program (are members of it under Program Management). A
prevention flagged as restricted but without a program, or explicitly unrestricted, is exported
as any other. When either does not work in the program, or the restriction flag holds a value
other than 0, 1 or empty, the patient is held with `CDS_EXPORT_PREVENTION_PROGRAM_SCOPE`: add the
provider to the program, or run the export as a provider who works in it, and export the patient
again. The flag and program travel with the exported entry in its CARLOS residual.

A vaccine imported without a configured ImmunizationType is filed in CARLOS as `OtherA`
("Other immunization or injection"). It is exported as an immunization, from its original
imported elements. With the shipped prevention configuration `OtherA` is itself classified as an
immunization (see below); a configuration that files `OtherA` elsewhere relies on the import's
own sealed receipt, which proves where the row came from and keeps it out of a PastHealth-only
export (it is a vaccine, not a screening) without holding the patient. There, if the receipt
cannot be verified (an import from before native-baseline witnesses, or a receipt that no longer
matches), the patient is held. If the vaccine's type was changed after the import, the patient
is held. A receipt that cannot be opened because the native-baseline key is missing
stops the job with `CDS_EXPORT_NATIVE_BASELINE_KEY_UNAVAILABLE`: restore the key files
([native-baseline witness key](cds-import-configuration.md#native-baseline-witness-key)) and
resume.

A vaccine that came from an earlier CDS import and was then edited in CARLOS is exported as the
chart shows it now: CARLOS keeps the imported entry as an earlier version, and the current version
is exported like any vaccine recorded in CARLOS. The imported values stay in the import's
protected source fields, listed as replaced in the export audit. An imported vaccine deleted in
CARLOS is not exported, as any deleted prevention is not. Neither holds the patient.

An `OtherA` entry recorded in CARLOS itself ("Other immunization or injection") is exported as
an immunization without an ImmunizationType, with its name, lot, route, site and dose; an entry
recorded without a name is named "Other immunization or injection". The CARLOS importer files
such an entry as `OtherA` again. This applies when the prevention configuration files `OtherA` as
the shipped one does (an injection item under the Other heading). Another injection item without
a declared type, or an `OtherA` your configuration files elsewhere, is placed where the
prevention screen files it and by its form: under the Screenings heading it is a screening, and
otherwise an injection form makes it an immunization. A type no item of the file names (OSCAR 19
data, or an item the file no longer lists) is an immunization without an ImmunizationType. No
prevention type holds a patient any more (`CATEGORY_NOT_PROVEN` and `UNKNOWN_TYPE` are gone). Such
items exist only if the server's prevention file (`PREVENTION_ITEMS`) was changed; no CARLOS
screen creates one. To have ImmunizationType written for one, declare a `healthCanadaType` on that
item of the file (it is written only for a CT-020 value). An Rh immune globulin injection recorded with the Rh Immune Globulin form is exported as an
immunization named "Rh immune globulin", with its lot, route and site; its product, dosage and
reason are in the CARLOS residual.

Disease Registry entries and episodes (pregnancies included) export under ProblemList, after
the Ongoing Concerns items. Before this release any chart with either was held. An active or
resolved registry entry is sent with its code, the code's description from the ICD-9, ICD-10,
ICHPPC or MSP code table, its start date at the precision the registry shows (a year, a
year-month or a full date) and, when resolved, the day it was resolved. A current or completed
episode is sent with its dates, code, description and notes. Registry entries deleted from the
registry and episodes saved as Deleted are not exported and do not hold the patient. A code the
code table does not list, or from a system without a code table here (the SNOMED CT pregnancy
codes), is still sent with its code and no standard description. A code its table describes on
more than one row (the bundled BC MSP table continues some long descriptions on a second row) is
sent with each description, in table order, joined by " / ". An entry saved without a start date
is sent without an onset date, and so is one whose stored date is not a calendar day (a mistyped
year the database could not hold); the stored value travels in the item's CARLOS details. Only an
entry or episode with a status no CARLOS or OSCAR 19 screen writes holds the patient
(`CDS_EXPORT_NATIVE_PROBLEM_REGISTRY_STATUS_REQUIRES_REVIEW`,
`CDS_EXPORT_NATIVE_EPISODE_STATUS_REQUIRES_REVIEW`). A diagnosis that is both an Ongoing Concern
and a registry entry is two records in CARLOS and is sent as two ProblemList items. Selecting
ProblemList requires read access to `_dxresearch` (the Disease Registry), which by default only
the doctor role has; admission refuses a missing one by name.

A prescription's reasons (indications, the Reason link on the Rx page) are exported with it.
Every reason the chart shows travels in full in the CARLOS extension
`CARLOS.Medication.Reasons.v1`: its coding system, code, comments, primary flag, the provider who
recorded it and the date. The standard ProblemCode holds a single ICD-9 code with no coding
system, so it carries the code of the reason that is the prescription's indication: the reason
marked primary, or the only reason when none is marked (the Rx page does not mark the reasons it
records). It is left out when several reasons compete, or the code is not ICD-9 or does not fit
its ten characters; the reasons are still in the extension. Archived reasons are shown nowhere in
CARLOS and are not exported; they do not hold the patient. On a medication that came from an
earlier CDS import, the sending EMR's ProblemCode is kept as it was and reasons recorded in CARLOS
are added beside it. A reason whose patient differs from its prescription's patient, or whose
prescription no longer exists, holds both charts (`CDS_EXPORT_AMBIGUOUS_SOURCE`); CARLOS does not
write such a reason, so it means the data was changed outside CARLOS and needs correcting.

Database-selected prescriptions require a working configured `drugref_url`. Public
DIN qualification sends the DIN and lookup option only. The clinician's authored name
and complete compound-strength text remain intact; the standard strength uses the
database's first ingredient. A prescription whose DIN DrugRef no longer lists (a product
removed from the installed drug dictionary), or a catalogue pick saved without a DIN, is
exported without the DIN element, with its name and strength as written and the stored
identifier in the CARLOS residual; it no longer holds the patient. A malformed or mismatched
reference answer still requires review, and an unavailable reference service produces an
explicit failure. Inspect diagnostics and restore that dependency before resuming; no DIN-free
fallback hides an outage.

Ordinary prescription, allergy and CPP entries no longer hold a patient when the screen saved
values a CDS element cannot hold: "Past medication" Yes beside status Active (both are sent as
saved); a treatment type that disagrees with the short-term box; the as-needed box without a
frequency (sent as frequency `PRN`, as for "2 puffs prn"); directions that name no duration ("use
as directed", "apply thin layer", "2 puffs prn", or "1 tab BID" with no length: the Rx page stores
duration `0`, which is sent as no Duration, never as a 0-day course); a duration typed without
a unit, with a unit that is not days, weeks, months or years, or as text such as "10 days" in
the duration box (sent as no Duration; the exact values are in the CARLOS residual; a unit box
that kept only the first letter of "days", "weeks", "months" or "years", in either case, is read
as that unit, as CARLOS itself reads it); a prescription written with the Note button (sent with
the drug name "Prescription note (no drug named)" and the note as its instructions); a quantity
typed as text such as "30 tabs" (left out of Quantity, kept in the CARLOS residual); a
prescription with OSCAR's "no date" default (sent without that date); a dispense interval
over 10 or a protocol over 20 characters, or any other value longer than its CDS element
(left out of its element, kept in the CARLOS residual; a drug name over 120 characters is sent
whole as the first line of the prescription's Notes); a prescription recorded for an outside
provider (sent without a prescriber; the outside name and number are in the CARLOS residual); an
allergy reaction over 120 characters
(sent in full in the allergy's Notes); an allergy from an OSCAR 19 database that records the
entering provider or First Databank identifiers, or carries a code CARLOS does not list (the
whole stored row is sent in the CARLOS residual `CARLOS.Allergy.Source.v1`); a brand allergy
saved without a DIN; an allergen picked
under the allergy search's "ATC Class" heading (named by its description, as the other search
headings are); a CPP item with two
or more assigned diagnoses (all listed in its Notes, none in the single code element); a
free-text Age at Onset or an over-long Treatment, Exposure, Relationship or Problem Status (in the
item's Notes); a CPP field its section has no element for, such as a Medical History Treatment or
Procedure or a Family History Resolution Date (in the item's Notes, labelled), or a Social History
Start or Resolution Date (in its plain-text copy, `CARLOS.History.NarrativeText.v1`). The CPP
editor's "Hide Cpp" choice is a display setting and stays in the CARLOS residual only. An item
imported from a CDS file and then archived, edited, given a new issue or
CPP date, or given a new observation date in CARLOS is also exported (for a CPP item saved
through the note API, which sets that date, the imported start or onset date is then no longer
written as an element: the chart no longer holds it, and both dates are in the CARLOS residual).
An imported CPP item is exported as well after its section's issue was marked resolved, acute,
certain or major in the chart's issue list. An
imported CPP item moved into another CPP section is exported under its new section, with the
elements of its imported record kept in the CARLOS residual. An allergy reaction over 120
characters is also sent in a CARLOS residual that a receiving CARLOS restores in full. A
receiving CARLOS also restores a prescription's quantity unit and as-needed box, and a vaccine's
typed "Other" provider and reminder date, from the CARLOS residuals. When such a chart is
exported again, an imported prescription or vaccine whose restored value was changed in place
since the import holds the patient (`RESTORED_SOURCE_CONTEXT_CHANGED_REQUIRES_REVIEW`): the
original residual sent with it would contradict the chart.

A protected UTF-8 selection file directly inside the configured selection root
has this shape:

```json
{"version":1,"patients":[27,28]}
```

Submit selected patients in the foreground:

```sh
sudo carlos-ctl cds-export --provider 123456 \
  --patients-file /etc/carlos-emr/cds-selections/transfer.json \
  --profile omd-5.2 --categories Demographics,AllergiesAndAdverseReactions \
  --recipient registered-recipient --audit-plan approved-audit \
  --submission-key transfer-2026-11-08
```

For an MRP roster, replace `--patients-file` and its path with `--physicians 123456`
for all statuses or `--active-physicians 123456` for active patients only.
Both options accept a comma-separated list. Use the matching application and
CLI versions. An older engine cannot accept the new selector. Keep all workers
on a compatible version while those jobs exist.

The file may list any number of patients and either roster option accepts any
number of physicians. A patient named twice, a
number that is not a positive integer, or anything beside the two members still
refuses the file. The web form takes the same lists; a list too long for the
packaged web server's form limit (16 MiB for a form without files, ModSecurity's
`SecRequestBodyNoFilesLimit`; about two million patient numbers) goes through the
patients file.

Replace the example provider, protected path and registered identifiers with
approved deployment values. To discover a physician roster, replace
`--patients-file ...` with `--physicians 123456,234567`. Omit
`--categories` to request all sixteen categories. Add `--detach` to return
after durable acceptance and let a compatible online worker continue.

Existing jobs keep their original intent:

```sh
sudo carlos-ctl cds-export --provider 123456 --status-submission transfer-2026-11-08
sudo carlos-ctl cds-export --provider 123456 --status RUN_ID
sudo carlos-ctl cds-export --provider 123456 --report RUN_ID
sudo carlos-ctl cds-export --provider 123456 --resume RUN_ID
sudo carlos-ctl cds-export --provider 123456 --cancel RUN_ID
sudo carlos-ctl cds-export --provider 123456 --download RUN_ID \
  --artifact package --output /var/lib/carlos-emr/recipient-delivery/transfer.cms
```

Replace `RUN_ID` with the saved UUID. The download directory must already be a
private service-owned directory that passes the protected-directory checks. The
destination must be new; an existing file is refused unchanged. The CLI waits in
the foreground unless detached. Stopping a wait does not request durable
cancellation. Resume is subject to the original binding and current authorization.

| Exit | Meaning |
| --- | --- |
| 0 | Completed foreground export, or a successful observation/control/detached acceptance. Read the durable result; these are different outcomes. |
| 1 | Invalid/conflicting arguments. |
| 2 | Configuration/runtime failure or an unconfirmed result (`CDS_EXPORT_UNCERTAIN`); inspect the original durable job. `CDS_EXPORT_NOT_STARTED: <code>` means this command did not submit or change any job (for example a missing `cds.export.clinicalZone` or an unknown submission key). |
| 3 | Authorization denied. `CDS_EXPORT_DELEGATION_NOT_CONFIGURED` means the operator has no `cds.export.operator.<user>.providers` delegation; `CDS_EXPORT_DELEGATION_DENIED` means the delegation does not cover the requested provider or facility; `lack read access to _object` names a role right the provider is missing; `CDS_EXPORT_AUTHORIZATION` is any other current permission refusal. |
| 4 | Review, failed or incomplete foreground work, or unavailable artifact. |
| 5 | The package is ready but leaves out held patients; it is not a complete migration. |
| 130 | Waiting interrupted (Ctrl-C); durable cancellation was not requested. The lease is released before the process exits, so the job can be resumed at once. A SIGTERM-stopped wait exits 143 with the same meaning. |

The exit code is always the job's own outcome. A foreground export prints a progress line every
15 seconds; when the job is done the command waits up to 30 seconds for that reporting to stop
(it can be waiting on a status read the database has not answered). If it has not stopped, the
command prints `CDS_EXPORT_PROGRESS_LINGERING` on standard error, leaves it to end with the
process (it prints nothing more) and still exits with the job's code. Until this change it
exited 2 with `CDS_EXPORT_PROGRESS_CLEANUP_INCOMPLETE` after the job had finished.

### How long an export takes, and what can stop a large one

Plan on about one second for each chart, plus about half a minute to start and the time to
read each chart's stored documents: an ordinary chart costs about 1,100 database statements,
whatever the size of the roster. That estimate is derived from the statement counts of this
release and is to be confirmed by the installed scaling lane; before this release the same
chart cost about 7,100 statements and 4 to 4.5 seconds, so 10,000 charts took about 12 hours.
The time grows with the roster, not faster: each chart is authorized, verified and captured on
its own.

No setting stops an export for how long it runs, how many charts it holds or how large its
package is. There is no count, size or time limit on a whole export: a roster, the package's
file list, the per-chart packaging records, the ReadMe and event log and the archive are written
to protected storage as the export goes, so the application's memory does not grow with the
roster, and a package of any size is delivered (see "Receive and decrypt the package" for a
package larger than 32 GiB).

- `cds.export.maxDurationMillis` (default 24 hours) is not a time limit for the job. It is how
  long the export worker may show no sign of life before it is treated as dead. A worker that is
  still working is never stopped. A worker that hangs for that long ends its attempt: the log
  shows `CDS_EXPORT_WORKER_STALLED`, and the job becomes `FAILED` with the code
  `CDS_EXPORT_WORKER_STALLED` whether or not the hung worker ever returns. Nothing is published.
  The job is not restarted on its own, so a step that always hangs cannot loop: find the cause
  (the database, the storage, the renderer), then resume the job.
- `cds.export.downloadTimeoutSeconds` (default 900) is not a time limit for a download either.
  It is how long a download may make no progress before it is ended
  (`CDS_EXPORT_DOWNLOAD_STOPPED`); a download that keeps moving is never ended for how long a
  large package takes to send. Before this release it bounded the whole transfer.
- Reading a chart from the database has no time limit. `cds.export.captureTimeoutSeconds`
  (formerly 120 seconds for one chart) is no longer used: a chart that takes longer to read is
  read to the end, and a worker that stops is ended by `cds.export.maxDurationMillis` above.
  The stock Rourke 2009 form table is locked against changes only while one chart's Rourke rows
  are read, not for as long as the chart takes; staff saving a Rourke form during an export
  wait at most that long.
- No single database statement has a time limit that fails an export. When the database is
  busy, or another session holds a lock the export needs, the export waits and asks again (30
  seconds, then 60, 120 and so on) until it is answered; before, a statement that took longer
  than 30 or 120 seconds, or a connection silent for the 60-second socket timeout, failed the
  job. An export that only ever waits is still ended by `cds.export.maxDurationMillis` above.
  The socket timeout of the database connection settings is unchanged for everything else; the
  export raises it for its own reads and puts it back.
- If the database connection is lost while a chart is being read, the export reads that chart
  again from the start, up to three more times. Only when the connection is lost every time
  does the job become `FAILED` with `CDS_EXPORT_DATABASE_UNAVAILABLE`: check that the database
  is running and reachable, then resume the job. Nothing is published by a failed job.
- These settings are no longer used: `cds.export.maxPatients`, `cds.export.maxPackageMembers`,
  `cds.export.maxPackageIndexBytes`, `cds.export.maxSupportingBytes`,
  `cds.export.maxMetadataBytes`, `cds.export.maxZipBytes`, `cds.export.maxCiphertextBytes`,
  `cds.export.maxStagedFileBytes`, `cds.export.captureTimeoutSeconds`, `cds.export.maxIndexRows`,
  `cds.export.maxIndexBytes`, `cds.export.maxNativeRows`, `cds.export.maxLookupRows` and
  `cds.export.maxDocumentBytes`. If your configuration still sets one, whatever its value (an
  invalid `maxIndexBytes` used to stop every export with `CDS_EXPORT_CONFIGURATION_INVALID`),
  the application logs `CDS_EXPORT_RETIRED_SETTINGS_IGNORED` once with the setting names and
  carries on; remove them when convenient.

A job that stops before it is READY keeps the charts it finished for a resume, which adopts
each one whose records are unchanged; see "Resuming a stopped export" below.

The only thing that ends a large export for its size is a real storage failure. It ends the job
as `FAILED` (not for review) with one of these codes, publishes nothing and truncates nothing;
fix the storage and resume the job:

| Code | Meaning | What to do |
| --- | --- | --- |
| `CDS_EXPORT_DISK_RESERVE` | Free space in the export store fell below `cds.export.minimumFreeBytes` (default 512 MiB). The export stops before the disk is full so the rest of the server keeps working. | Free or add space in the store named by `cds.export.store.<id>.root`. Plan for about three times the size of the finished package while the job runs (the charts' files, the archive, its encrypted delivery). Then resume. |
| `CDS_EXPORT_DISK_FULL` | The file system refused a write: no space left, or a quota was reached. | The same. |
| `CDS_EXPORT_IO_FAILED` | Any other read or write failure of the store (a device error, a file that no longer authenticates). The application log has the technical detail. | Repair the storage, then resume. |
| `CDS_EXPORT_DATABASE_UNAVAILABLE` | The database connection was lost while the export read from it, and again on every retry (for a chart: four readings in a row). | Check that the database is running and reachable from the application, then resume. |

The codes `CDS_EXPORT_RESOURCE_LIMIT`, `CDS_EXPORT_PACKAGE_VOLUME_LIMIT`,
`CDS_EXPORT_PACKAGE_ENTRY_LIMIT`, `CDS_EXPORT_PACKAGE_INVENTORY_LIMIT`,
`CDS_EXPORT_DELIVERY_BYTE_LIMIT`, `CDS_EXPORT_COHORT_LIMIT_REQUIRES_REVIEW` and
`CDS_EXPORT_SUPPORTING_FILES_RESOURCE_LIMIT` no longer exist: no size of an export or of one
chart stops it.

A download of a finished package re-checks every chart's current authorization several times.
That check now costs one short pass per chart, so it no longer dominates a large download. While
the package is being sent, a check keeps it moving (a block at least every 10 seconds), so a long
check never makes the connection go quiet. The check before the first byte cannot send anything;
the packaged nginx lets the download route wait up to 24 hours for it (other pages keep 300
seconds). A proxy or load balancer of your own in front of nginx needs the same allowance for
`/carlos/form/cdsExportDownload`.

### Resuming a stopped export

A job that stops before it is READY (a failure, a review code, a restart of the application or
the command, an interrupted wait, a worker found stalled) keeps the charts it finished,
encrypted in its protected export store, for seven days from when it stopped. Everything else
the stopped attempt staged is erased by the retention sweep as before. The job's status says how
many finished charts are kept and until when: the browser page shows "This stopped job keeps N
finished chart(s), encrypted, until ...", and the command line reports `keptCharts` and
`keptUntil` in its JSON and prints `CDS_EXPORT_CHARTS_KEPT: N finished chart(s) are kept,
encrypted, until ...` when a foreground `--export` or `--resume` stops.

Fix the cause, then resume (`--resume RUN_ID`, or **Resume export**). The resumed attempt goes
through the whole roster again: every chart is read, authorized and audited exactly as before,
and a kept chart is adopted only when the patient's records, rows and stored document files
alike, are exactly the ones it was built from. A chart whose records changed, a patient who was
held, and a chart printed from live reference data (a consultation letter or an encounter form) are
built again; a patient no longer selected is not exported. Adopted charts are copied into the
new attempt, recorded in the chart audit and counted: the status reports `adoptedCharts` and
`builtCharts`, and the page "N chart(s) adopted unchanged from a stopped attempt; M built from
current records". A resumed attempt still reads every chart to compare it, so it is faster than
the first run but not free: leave a large export running rather than stopping it to continue
later. After seven days the kept charts are erased, and a resume then builds every chart again.

Cancelling a stopped job that keeps charts erases them at once: **Cancel export** asks first,
and `--cancel` prints `CDS_EXPORT_CHARTS_ERASED: the N finished chart(s) the stopped job kept
were erased`. The job's recorded outcome and code stay as they were, and a later resume builds
every chart again. A cancellation of a running job, and a READY package, behave as before.
If another tab or worker changed the job after the page loaded, reload its entry from
the saved-job list before using Resume or Cancel. A stale revision is refused; it does
not authorize a control against a newer state.

Kept charts occupy the export store until they are adopted, cancelled or seven days have passed:
about their share of the finished package. A job stopped for `CDS_EXPORT_DISK_RESERVE` or
`CDS_EXPORT_DISK_FULL` keeps what it finished too; add space and resume, or cancel the job to
free that space at the next retention sweep.

### Held patients

The following ordinary charts are exported and are not held:

- an imported prescription that was deleted, discontinued or hidden from the CPP in CARLOS: it
  is sent as no longer current (Nullified, Aborted or Obsolete, past medication Yes), and the
  reason, date and the rest of its current row travel in the CARLOS residual
  `CARLOS.Medication.CurrentSource.v1`;
- an imported allergy changed in CARLOS after its import (archived, or a value changed through
  the REST service): it is sent as the chart now holds it, and a value CDS has no field for
  travels with the allergy's current row in the CARLOS residual `CARLOS.Allergy.Source.v1`;
- an imported prescription whose strength was typed over the import's placeholder: the typed
  strength is sent in the CARLOS residual and the sender's original Strength is no longer sent;
- an appointment whose name box holds something other than the patient's name, or that has
  remarks (OSCAR 19 reminder marks such as "Emailed:"): each is sent as a labelled line after
  the appointment's notes (`Booking name: `, `Remarks: `); a reason-list label too long to
  stand before the reason opens the notes as `Reason: `;
- an appointment with notes longer than the 32,000 characters CDS allows (the Edit Appointment
  form accepts 32,768): the notes are cut at the limit and end with the line
  `[CARLOS: shortened to the CDS limit of 32,000 characters]`;
- an appointment that runs past midnight (23:30 for 60 minutes), has no length (duration 0) or
  ends between minutes: the start is sent as stored, with the length to the next day, no
  Duration, or the started minute counted;
- an appointment whose status code has no definition in Administration > Schedule Management >
  Appointment Status Setting (the stored code is sent), or whose provider number names no
  provider record (sent without Provider);
- a vaccine or screening whose text is longer than Notes can hold: whole parts are left out of
  Notes, never cut, and stay exact in the CARLOS residual;
- a laboratory result, flag or other value longer than its CDS element.

A selected patient whose chart this release cannot represent completely (an
unmapped value, a chart that changed during capture, access restricted for that
patient) is held back: it is left out of the package and named, never silently
omitted, and the other selected patients are still exported. The job reaches
READY with a nonzero held count; the browser labels it "Transfer package ready
without N held patient(s) — not a complete migration", and the CLI prints
`CDS_EXPORT_PATIENTS_HELD` and exits 5. The diagnostic report (`--report`, or the
browser's report download) lists every held chart number with its safe code, however
many there are, and every event of the job, and
the encrypted package ReadMe lists the same patients for the recipient. Correct
or review those charts and export them in a new job. A failure that concerns the
whole job (storage, recipient policy, audit arrangement or runtime change)
still stops it, and a job in which every patient was held produces no package.

A chart released by an abandoned CDS import keeps only the part of its source committed before
that import stopped. The exporter refuses it with `CDS_EXPORT_ABANDONED_IMPORT_REQUIRES_REVIEW`
and never exports it as a completed import. CARLOS does not yet record a clinical reconciliation
that could release such a chart for export (#6208), so the refusal persists;
transfer that chart by other means. This is a patient hold, not a storage failure: a mixed
selection still packages the eligible charts, lists the abandoned chart in the diagnostic
report and recipient ReadMe, and exits `5`. Ordinary chart access remains available after
the import has verified maintenance release; abandoning never removes committed notes.

A provider record's format never holds a patient. A billing number (`ohip_no`) that is not
exactly six digits (a BC MSP number, a placeholder, a longer number or one with spaces) is
exported as no OHIP number; the provider is still named. A practitioner number with no
"Practitioner No. Type", or a CPSO number with spaces or more than six characters, is not sent
as PrimaryPhysicianCPSO. Receivers use the CPSO number to match the physician, so set the type
and number on the provider record (Administration > Providers) before exporting if you want
them sent. A provider name holding a control character (pasted from another program) no longer
holds the patients that name it: the character is written as the replacement character U+FFFD.

A chart with many measurements (years of INR, glucose or blood pressure flowsheet
entries) is exported whole. The export reads its measurements in windows of 8,192
measurements and about 64 MiB of rows, so a larger chart takes longer but never holds more
than one window of measurement rows in memory. A chart's prescriptions, printed
prescriptions, allergies, appointments, vaccines, screenings, Disease Registry entries,
laboratory reports, documents, hospital (HRM) reports, notes and CPP items (the seven history
categories, a run of notes at a time with each note's revisions, extensions and issue links)
are read the same way: no count of them stops an export or holds a patient. A chart with more
than 8,192 notes, or with more than 131,072 entries in its issue list, no longer stops the job
with `CDS_EXPORT_RESOURCE_LIMIT`. No number of occurrences in one chart stops an export either.
`cds.export.maxNativeRows`, `maxLookupRows`, `maxIndexBytes` and `maxIndexRows` are no longer
read (a value left in the properties file is ignored, and named once in the log with the other
retired settings), and `CDS_EXPORT_NATIVE_CARE_PATIENT_LIMIT_EXCEEDED` no longer exists.
Upgrading applies migration `V1.0.59.46`, which indexes `measurementsDeleted` (deleted
and superseded measurements) by patient and by original measurement id. On a clinic
with many refiled lab results the index build adds a little time to the upgrade.
Migration `V1.0.59.47` indexes `cds_laboratory_result` (laboratory results brought in by a
CDS import) by the local report each is bound to. Without it, exporting an imported chart
slowed as the clinic's imported results grew, and a chart of about two thousand imported
results failed on a statement timeout.
Migration `V1.0.59.48` indexes `cds_import_unit` (the import's record of each imported entry) so
that one chart's entries are read in order from the index. Without it the capture sorted every
entry of an imported chart again for each page it read, and the time grew with the square of the
chart. On a clinic with many imported charts the index build adds a little time to the upgrade.
Migration `V1.0.59.49` adds five nullable columns to `cds_export_attempt`: the pointer to an
attempt's sealed finished-chart checkpoint and how many of its charts it adopted. It changes no
row.

No setting limits how much of a chart is captured. `cds.export.maxCapturedFields` and
`cds.export.maxCapturedBytes` are retired: remove them from `carlos.properties`. If they are
still set the export starts as before, ignores them and names them once in the log
(`CDS_EXPORT_RETIRED_SETTING_IGNORED`). A captured chart is written to the encrypted staging
area and read back from it, so a long chart needs staging disk, about 105 KiB for each
record of a chart that came from an earlier CDS import (430 MiB for 4,096 records), and a full
disk stops the job as a storage failure.

These counts no longer stop a job either: more than 10,000 preventions on one chart or rows in
the vaccine catalogue, more than 8,192 problem-list entries and episodes on one chart, more
than 100,000 current eForms on one chart, a course import of more than 4,096 copies, and a
database of more than 1,025 tables (a clinic with many local tables used to end every export
with `CDS_EXPORT_CLINIC_SOURCE_UNREVIEWED`). A chart with a very long note history also needs
much less memory to check its note revisions than before (40 bytes for each note instead of
several kilobytes).

A long chart that came from an earlier CDS import still needs memory and time, because the
export checks every imported record against its import receipts and several of those steps
hold the whole chart. Measured on the reference host: a chart of 512 imported notes and 512
imported laboratory results exports under the defaults; one of 2,048 and 2,048 needed
`cds.export.cliHeapMiB=1024` on that host (the default is 512; its old generation peaked at
649 MiB) and then exported in about 8 minutes, while on a faster host it exported at the
default heap in under 11 minutes. Reading the chart no longer has a time limit (before, the
job failed with `CDS_EXPORT_EXECUTION_FAILED` when one chart took more than 120 s to read),
and a chart with more than 8,192 notes is no longer held. With too small a heap nothing
refuses the chart, but the export slows to a crawl in garbage collection and does not finish:
cancel it, raise `cds.export.cliHeapMiB` (at least 128; neither CARLOS nor `carlos-ctl` sets an
upper limit, as a long chart may need more than any number chosen in advance) and start a new
export. Ordinary charts entered through the screens need neither.

An appointment that came from an earlier CDS import and was later deleted, or cut to be
pasted elsewhere, is not exported, as the day sheet no longer shows it; CARLOS's archive copy of
the booking is what proves the removal, and a booking that disappeared without one still holds
the patient (`CDS_EXPORT_APPOINTMENT_DELETION_REQUIRES_REVIEW`). A reason-list item chosen
later for an imported appointment is written before its imported purpose, as the day sheet
shows it. When the label and a long imported purpose do not fit the 250 characters CDS allows
together, the imported purpose is kept whole and the label is written as the first line of the
appointment notes (`Reason: <label>`); neither is cut.

Every appointment also has a CARLOS source record in the NewCategory category
(`CARLOS.Appointment.Source.v1`). It holds the appointment exactly as stored: the complete notes
when they were cut, the exact start and end, the status code, the provider number, and the
scheduler values CDS has no field for (type, location, resources, urgency, billing, style,
booking source). A receiving CARLOS restores from it the exact end, the complete notes and the
scheduler values; another EMR can ignore it. If you do not select NewCategory, these records
are not written: the appointments are still exported from their standard fields, and the ReadMe
lists for each patient `Patient records not exported: Appointment source records
(NO_CDS_ELEMENT_NEW_CATEGORY_NOT_SELECTED)` with their number. Only an appointment whose stored
date or start is not a date or a time of day at all (a zero date in migrated data) holds its
patient, with `CDS_EXPORT_APPOINTMENT_START_NOT_A_CALENDAR_TIME`; correct the booking and export
again.

A care value that came from an earlier CDS import and was later deleted in the
chart (the way CARLOS corrects a measurement) is not exported, as any deleted
measurement is not; the corrected value recorded afterwards is exported like any other
measurement. The imported value stays in the import's protected source fields, listed
as replaced in the export audit (accounted as removed when every value of that imported
care entry was deleted), and the patient is no longer held.

Every chart the export read is in the normal chart audit (`log`): an `EXPORT`
row for each patient of a prepared package, and a `read` row marked
`CDS_EXPORT_CHART_ACCESS ... outcome=HELD` for a held patient or `outcome=STOPPED`
for a job that stopped after reading the chart. The job outcome itself stays in
the export ledger. A failed, refused or cancelled job's staged files are released
to the retention sweep at once (within about a minute while the online worker
runs), except the finished charts of a stopped job, which are kept, encrypted,
for a resume for seven days from the stop (see "Resuming a stopped export").
Cancelling the job erases them at once. A chart a resumed attempt adopts is
recorded as a `read` row marked `CDS_EXPORT_CHART_ADOPTED` with the attempt it
came from, and gets its `EXPORT` row when the package is prepared, like every
chart.

A source the export cannot close for any patient (a changed pinned table, or a
populated must-be-empty table with no patient link) stops the whole job with
`CDS_EXPORT_CLINIC_SOURCE_UNREVIEWED`, once, instead of holding every patient. A
row in a patient-linked must-be-empty table holds only that patient
(`CDS_EXPORT_CLINICAL_SOURCE_UNREVIEWED`). Either way the blocking table names
are printed on the technical channel (CLI standard error, web application log)
as `CDS_EXPORT_SOURCE: {"code":...,"tables":[...],"more":0,"columns":[...],"moreColumns":0}`,
with no row values. `columns` names, as `table.column`, the columns of a changed
table that the reviewed structure does not have; `more` and `moreColumns` count
the names left out after the first twenty. The columns an OSCAR 19 import keeps
beside CARLOS's own (`import_archived_...`) are not a change when the import
manifest names them: the export runs and leaves them out.

Chart records that CDS 5.2 has no element for (encounter forms, eForms,
consultations and the earlier versions CARLOS keeps of each edited consultation request, ticklers, e-mails, faxes, messages, consents, the cumulative
patient profile, the patient photo and similar) do not hold a patient. When
Reports is selected, each record is exported as a Reports entry holding a PDF
"CARLOS data summary": every stored field of the record and its related rows
with the exact value, clearly marked as not an original document. The one
exception is the password and password hint of an encrypted e-mail: the summary
says a value is held but never prints it. Each saved
encounter form is one record, labelled "revision n of m" (Notes and the summary
title add "saved <time>" when the revision stores its save time). The ReadMe counts each
patient's data summaries by kind. A record whose summary cannot be made into a PDF at all (not
even a one-page notice, tried twice) is not held either: its summary is exported as HTML text,
beside a second text report holding the exact record, and the Notes of both say why.

Two kinds of record also travel as the clinician prints them, as a second Reports
entry beside their data summary (which stays the complete record):

- each consultation request: the consultation letter CARLOS prints (Report class
  Other Letter, SubClass "Consultation request letter", the referral date and the
  referring provider);
- the latest eligible revision of each encounter form. Reports includes one additional
  PDF when an approved package can print it. Earlier revisions keep their summaries.
  The package selects the report and sheets. A package without a print layout produces
  a list of questions and answers in order. The summary always contains the stored fields.
  Check the package's [chart export setting](native-forms/spec/README.md#registration)
  if it offers several reports. The site must grant access to every required source,
  and both providers must meet any extra package or source restrictions for this patient.

The printed entry is made only when the exporting provider (and the operator, for a
delegated export) holds read rights on consultations (`_con`) or forms (`_form`) for
the patient; without them the record still travels as its data summary. A printed
form that cannot be produced never holds the patient: the data summary's Notes say
"could not be produced" with a reason category (`NOT_AUTHORIZED`,
`FORM_PACKAGE_NOT_INSTALLED`, `FORM_ENGINE_NOT_RUNNING`, `FORM_RELEASE_MISSING`,
`FORM_RELEASE_UNAVAILABLE`, `FORM_REPORT_REFUSED`, `FORM_MAPPING_MISMATCH`,
`CONSULTANT_CONTACT_UNAVAILABLE`, `RENDER_FAILED`), never a value. A consultation
letter whose stored signature image or installed clinic logo
(`faxLogoInConsultation`) cannot be read is still exported, without it, and both
Notes say so (`SIGNATURE_UNAVAILABLE`, `LOGO_UNAVAILABLE`); nothing is substituted.
When the configured logo file is not installed (the packaged sample path is not),
the letter prints without a logo, as the clinic's own Print does, and nothing is
noted. A request whose consultant is a professional contact on the patient's health care team
(`ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS`) prints that contact's own name, phone, fax
and address, as the chart's own Print now does too; a value the contact lacks prints blank, and
no CPSO number is needed, so contacts brought in by a CDS import print as well. (Earlier releases
showed the title of an unrelated directory specialist with the same number, or could not print
the letter at all; both the chart and the export are corrected.) A personal contact cannot be
chosen as a consultant. When the contact link was removed from the database or is damaged (it
names a contact that no longer exists or one that is not professional), the request travels as
its data summary with `CONSULTANT_CONTACT_UNAVAILABLE`; the patient is not held. When Reports is not selected these records are
not exported, like any other unselected category. Long form histories (years of
Rourke visits, for example) export in full. No number or size of such records
holds a chart: a single record too large for one PDF (more than 400,000 fields of
one table, 1,000,000 fields, 64 MiB of text or 32 MiB of embedded images) is
written as several Reports entries whose Notes say "Part n of m". A summary whose
PDF cannot show everything never holds the chart either. When a value has a
character the bundled fonts cannot draw (Hindi, Punjabi, Tamil and Thai text, a
pasted control character), an image could not be drawn, or no PDF could be made at
all, the entry's Notes and the page say so and the exact record is attached inside
the PDF: open the PDF's attachments (or run `pdfdetach -saveall`) for
`carlos-data-summary-record.json`, which holds every stored text value exactly,
and for each image as its own file.

eForms get more than a data summary. Every eForm the chart lists also travels as the
form itself: a second Reports entry holding a PDF of the saved eForm as CARLOS displays
it (SubClass the form name, the form's date, the provider who saved it as author, and
the "additional information" in Notes), rendered when the export runs by the same
Chromium renderer that prints and faxes eForms. The data summary stays: it is the
record of every stored value. A render never holds a patient. When the form cannot be
rendered completely, its data summary carries a short note saying so and why (the
renderer could not show all of the form's content; rendering timed out, or the
rendering browser failed, on the second of two attempts; the eForm changed while the
export ran; or the export ran outside the web application); the export never approves
an incomplete form the way a clinician can when printing. eForms the chart no longer
lists (deleted, or replaced by an edit) and patient-independent eForms are not
exported; the ReadMe counts them per patient as "Patient records not exported".

Rendering needs the web application's renderer (see "eForm rendering" below), so
browser-submitted exports render eForms and command-line exports hand their job to the
web application when it is running.

Records written by older OSCAR releases, which installations upgraded from them still
hold, travel the same way instead of holding the patient:

- the pre-CME encounter (eChart: social, family and medical history, ongoing concerns,
  reminders and encounter text), one "Legacy encounter" record per saved revision,
  "eChart revision n of m";
- the encounter immunization schedule that predates preventions, one "Immunization
  schedule" record per saved revision;
- patient relationships entered on the classic demographic page, one "Patient
  relationship" record in the chart that shows the relationship (the related patient's
  chart shows its own inverse entry; the summary names the related patient by CARLOS
  patient number only);
- legacy laboratory reports: MDS ("MDS laboratory report", with all of its segments),
  CML ("CML laboratory report", with its test lines and upload header) and BC PathNet
  ("PathNet laboratory report", with its order, request and result rows), each with
  Report class Lab Report, plus the "Laboratory requisition link" that ties a CML or HL7
  report to the requisition it answered.

A legacy laboratory report belongs to the chart its lab routing names, exactly the chart
in which CARLOS lists it; a report not matched to any patient is in no chart and is not
exported (its inbox routes are counted as unlinked, below). These reports are written in
Reports, as Lab Report entries, whenever LaboratoryResults or Reports is selected: a job that
selects LaboratoryResults without Reports still exports them there (and nothing else of
Reports), and never holds a patient for them. The job's status, the export page, the report
and the ReadMe ("Legacy laboratory reports written in Reports (Reports not selected)") say how
many it wrote that way; the ReadMe also counts each patient's records by kind. A job that
selects neither category exports none of them.

A program admission whose admission notes, discharge notes or discharge reason are
filled in is exported as a "Program admission" data summary (program, dates, status
and the narratives) instead of holding the patient. Admissions without them are
program membership and are not exported. Program membership still decides who may
read the chart, exactly as before.

Records of removed CARLOS features (the old study, survey, CAISI form and HSFO
modules and similar) are never exported and never hold a patient. The encrypted
ReadMe lists, for each patient, each such table holding the patient's rows and
how many, and, for the whole job, each such table with no patient link that holds
rows.

Inbox items that are linked to no patient yet are not part of any chart and no longer
hold every patient: an HL7 lab or HRM report the inbox has not matched to a chart (or
a lab unlinked from its chart), and the routing, acknowledgement and reviewer rows of
an incoming document (fax, scan, upload) not yet filed to a chart. They are not
exported. Each job counts them per table (`providerLabRouting`, `document_review`,
`DocumentExtraReviewer`, `HRMDocument`, `HRMDocumentComment`, `HRMDocumentSubClass`,
`HRMDocumentToProvider`) when its capture begins: the counts are recorded in the
export ledger as `UNLINKED_SOURCE_ROWS` events, listed as `unlinkedSourceRows` in the
diagnostic report (`--report`, or the browser's report download), written to the
package ReadMe ("Unlinked inbox tables not exported", one table and row count each)
and to the application log as `CDS_EXPORT_UNLINKED_SOURCE_ROWS`. Table names and
counts only, never identifiers. File or match those items in the inbox before the
transfer if the receiving clinic needs them. A row whose link is broken rather than
absent (a link to a chart number that does not exist, a document filed under another
module, a lab type spelled differently from its patient link, a parent row that is
missing) could belong to any chart, so it still holds every patient
(`CDS_EXPORT_CLINICAL_SOURCE_UNREVIEWED`, naming the table).

Populated tables that this release does not know (another tool's bookkeeping
table, a local backup copy) do not block an export. They are listed by name and
estimated row count in the package ReadMe and in a protected log line
(`CDS_EXPORT_UNREVIEWED_LOCAL_TABLES`), and their contents are not exported. The
package-created `_carlos_demo_seed_complete` marker is ruled local operational.

### Rourke package rollout and recovery

The Rourke Baby Record guides are licensed work. The export prints them only with the
layout, wording and artwork of an approved installed package. CARLOS never substitutes
pages of its own. Upgrade both readers before installing packages with `chartExport`.
For 2017 and 2020 verify that `print` with selection `all` produces only guides 1–4
and any continuation pages. The 2006 and 2009 packages use the same selection and
2000 selects the answers sheet. Check that no growth charts appear. Keep the writing
packages or approve compatible presenters for existing records. Without a package,
check the latest summary's Notes.
A legacy visit with no configured reader gives `FORM_PACKAGE_NOT_INSTALLED`.
A missing saved release gives `FORM_RELEASE_MISSING`. A process without the form
engine gives `FORM_ENGINE_NOT_RUNNING`.

Use the same [approved form installation](native-forms/spec/runtime.md#installed-generation)
for the web server and command line. Check that both processes can read
`carlos.forms.root` (default `/var/lib/carlos-emr/native-forms`), including
`CURRENT`, the selected generation, its policy, inventory and licensed assets.
Check the clinic's `billregion` in both configurations. Load the generation in
CARLOS first and verify the source inventory there. The CLI checks the existing
inventory and cannot install it. If the CLI sees the new generation before
CARLOS applies its inventory, it checks the pending mismatch again on the next
catalogue access after five seconds. A refusal already recorded in a capture
stays with it. Start a fresh export after confirming the inventory.

Test both exports with synthetic visits after an upgrade or restore. Compare
the saved identity, ticks and notes against the data summary. There is no need
to reopen or save a visit to export it.

For a visit saved before package tracking, a single approved reader for its
table and edition supplies the layout. The captured 2017 immunization notes print
on their respective guides. A known package release requires its original approval
or a permitted presenter. A missing, revoked, damaged, ambiguous or incompatible
package refuses the PDF. Check the summary's Notes for
`FORM_PACKAGE_NOT_INSTALLED`, `FORM_RELEASE_MISSING`, `FORM_RELEASE_UNAVAILABLE`,
`FORM_ENGINE_NOT_RUNNING`, `FORM_MAPPING_MISMATCH` or `FORM_REPORT_REFUSED`. Check
the grants, source inventory and the package's `print` report with selection `all`
before retrying.

For rollback, stop affected exports, restore the last verified generation by
atomically switching `CURRENT`, then check the inventory and access rules in
CARLOS. Retain approved historical releases for visits saved since that
generation. Never change a visit or ledger entry to force a print. Start a
fresh export after changing the installation and check the resulting summaries.
A resumed export reads the records again and may refuse the printed attachment
if its package no longer matches.

The export no longer reads the templates and artwork in `oscar/form/rourke2017` and
`oscar/form/rourke2020`. The print buttons of the original form pages still do. These
files are licensed work and are to be removed from CARLOS once those pages print from
the installed package. Before removing them, verify chart printing after upgrade, restore
and installation without packages. Separately test standalone growth charts and
[OSCAR 19 eForms](eform-oscar19-compatibility.md). The 2009 XML export and
optional eForm imports are independent.

### eForm rendering

The export renders eForms in the web application, through the eForm renderer of
`docs/eform-browser-pdf-renderer.md` (on the packaged install the
`carlos-emr-render-browser` service). Check it with the renderer's startup probe in the
application log before a large export. Renders run one at a time, so the export never
holds more than one of the renderer's two slots and a clinician's print or fax always
keeps the other. Each render takes a few seconds and is bounded by the renderer's own
limits (30 seconds to start the browser, 90 to render). The export waits for the
renderer rather than give a form up:

- When the renderer is busy (clinicians printing or faxing), the export waits in its
  queue for as long as it takes.
- After three browser failures or timeouts in a row the renderer is left alone for five
  minutes; the export waits that out and then carries on.
- A form whose render timed out or failed is tried once more after the patient's other
  eForms. Only a form that fails twice carries the "could not be rendered" note, which
  then says "on the second of two attempts".

So a broken or stopped renderer slows an export down (five minutes for every three
failed attempts) instead of producing charts without their rendered forms: check the
renderer before a large export, and cancel the job if it is not working. A cancel ends
any of these waits within a second. A wait is not progress: an export that only waits
for `cds.export.maxDurationMillis` is ended as stalled (`CDS_EXPORT_WORKER_STALLED`) and
can be resumed. The application log records, for each chart with eForms, one line
`CDS_EXPORT_EFORM_RENDERS rendered=<n> unavailable=<n> retried=<n> renderMs=<total>
longestMs=<max>` (counts and times only).

| Property | Default | Meaning |
| --- | --- | --- |
| `cds.export.eformRenderIntervalMillis` | `250` | Pause between two export renders (0 or more, no maximum). |
| `cds.export.cliRendererHandoffSeconds` | `120` | How long a foreground command-line export that selects Reports leaves its job to the web application before running it itself (0 or more, no maximum; 0 never hands off). |
| `eform_pdf_browser_base_url` | derived | Where the renderer reaches the application. A render without a request uses `http://127.0.0.1:<port>/<context>` from Tomcat's single plain-HTTP connector (18080 on the packaged install); set it when Tomcat has several plain connectors or only TLS. |

The command-line process cannot render. A foreground `--export` or `--resume` that
selects Reports prints `{"event":"HANDOFF",...}` and waits while the running web
application claims the job (it looks for queued jobs every few seconds) and exports it,
eForms rendered. If no web application claims the job within
`cds.export.cliRendererHandoffSeconds` (the web application is stopped, export is
disabled there, or it is busy with another export), the command prints
`{"event":"HANDOFF_FALLBACK",...}` and exports the job itself: every eForm is still in
the package through its data summary, noted "the export ran outside the web
application". `--detach` always leaves the job to the web application.

## Receive and decrypt the package

The delivered file is authenticated CMS, containing a ZIP with per-physician
patient XML and supporting ReadMe/event files. ZIP entries use STORED compression
so repetitive clinical text does not violate receiving archive-ratio safeguards.
The private staging store is separately encrypted; no plaintext fallback is used
when recipient/key verification fails.

A package whose ZIP is at most 32 GiB is delivered as one CMS file (the download is named
`cds-export.p7m`). A compatible OpenSSL recipient command is:

```sh
openssl cms -decrypt -inform DER -in transfer.cms \
  -recip recipient-certificate.pem -inkey recipient-private-key.pem \
  -out recipient-private-work/transfer.pending.zip
```

Run in a private recipient-owned work directory with a new output name. Treat
any nonzero exit as failed authentication/decryption and discard that newly
created partial output. Promote the output to its final new name only after
success; never pass a partial ZIP to an importer or overwrite an existing
transfer. The mandatory interoperability tests run this OpenSSL command and
compare the recovered ZIP byte for byte before the real receiving parser reads
it. The exact installed CLI/browser qualification independently decrypts and
checks actual completed job downloads. For large packages, choose a recipient
with a streaming CMS parser and verify its resource budget. The large-byte
qualification uses a separate streaming recipient; OpenSSL interoperability
uses a bounded fixture.

### A package larger than 32 GiB

One AES-GCM message cannot carry more than about 64 GiB, so a larger package cannot be one CMS
file. No package is refused for that. When the ZIP is larger than 32 GiB the delivery is a tar
archive instead (the download is named `cds-export-parts.tar`; with the command line, the file
you name with `--output`). It holds:

- `part-000000000001.cms`, `part-000000000002.cms`, and so on: each is a CMS file exactly like
  the single one above, encrypted to the same recipient certificate under its own key, carrying
  the next 16 MiB of the ZIP;
- `manifest.json`, last: the number of parts, the part size, and the length and SHA-256 of the
  ZIP.

The recipient decrypts the parts in name order and joins the results:

```sh
mkdir recipient-private-work/parts
tar -xf cds-export-parts.tar -C recipient-private-work/parts
: > recipient-private-work/transfer.pending.zip
for part in recipient-private-work/parts/part-*.cms; do
  openssl cms -decrypt -inform DER -in "$part" \
    -recip recipient-certificate.pem -inkey recipient-private-key.pem \
    >> recipient-private-work/transfer.pending.zip || exit 1
done
sha256sum recipient-private-work/transfer.pending.zip
```

The file names sort in part order. Any failed part means the whole transfer failed: discard the
partial ZIP. Compare the ZIP's length and SHA-256 with `zipBytes` and `zipSha256` in
`manifest.json` before passing it to an importer; a missing, repeated or reordered part changes
both. The SHA-256 CARLOS reports for the delivery is of the tar file as downloaded.

Validate the ReadMe's full paths, sender/group contact, software/schema identity,
physician/patient totals and audit access instructions. Reconcile event/category
counts with the selected transfer and receiving import results. ReadMe and event
information is inside the encrypted delivery, because it can identify patients.
Use the receiving importer's protected input procedure; do not upload recipient
private keys to CARLOS or send keys/passwords through the export form.

## Review, retention and support

An unsupported, inconsistent, ambiguous, inaccessible or unrepresented clinical
fact prevents a complete migration. Preserved native history and deletion context
are supported; unsupported legacy formats and archival carriers can require review.
Known patient/parent relationships keep unrelated charts outside the selection.
An unresolved owner or an unclassified clinical source can still require clinic-wide
review because its relationship to the selected charts cannot be established.
The exporter neither
silently omits those facts nor inserts them into generic notes. Review the safe
diagnostic code and source/mapping evidence with an authorized clinical reviewer.
Do not delete source rows, restamp original import metadata or manually set a
job to READY. Submit a new approved request after a genuine source/policy change.

Artifact availability is time limited. Retention leases keep active downloads
separate from cleanup. Expired/cancelled artifacts may become unavailable even
when an earlier file was downloaded; preserve the recipient's verified transfer
and agreed audit-access arrangement according to its retention obligations.
Retained artifacts continue to require their original configured store/key
binding. Status and diagnostics remain recovery tools even when new admission
is disabled or active clinical settings are invalid.

CARLOS does not define a paid migration service, vendor price list or response-time
promise in this feature. Before transfer, the deploying organization must identify
its responsible support contact and agree the scope and cost of assistance,
clinical review, receiving-system work and audit access with its support/recipient
providers. Record the agreed contact, coverage hours and charges with the transfer
plan; do not infer that custom conversion or vendor support is free. Public
project issue reports must omit patient data, credentials and private keys.

See the [implementation contract](cds-export.md) for detailed source, job,
publication, compatibility and recorded verification boundaries.

The approved V1.0.59.43 forward migration seeds independent `_cds_import=x` only for an existing `admin` role with `_admin=x` or `_admin=w`, preserving every existing import grant or denial. Other roles receive no grant. `provider_no` is permission-row metadata, not a scope restriction used by the privilege evaluator. This durable independent import grant requires separate revocation if administration is later removed.

The clinic `site` directory and `providersite` membership are reference configuration, like `clinic` and `program`; normal web startup creates them. The exporter still pins their entire physical schema, while patient/provider facts and sender context use their owning projections. Populated unsupported clinical tables continue to require review. Protected logs identify the pinned source-table name that blocks closure, without row identifiers or values.

Reviewed provider preferences, report definitions, referral directories and messaging
locks do not block a clinical export merely by existing. Their contents are not
published or executed. The [source rulings](cds-export-source-rulings.md) identify
the exact tables and owning evidence; clinical instances remain separately gated.

## The legacy CDS 4 export

The older demographic export (Demographic Export, template CMS4) remains available and is not
this exporter. It now names the laboratory without the HL7 type suffix and writes the
laboratory's test name as TestName when no other name was imported, exports weights whose unit
text was edited ("kg", "Kilograms") and converts weights recorded in pounds to kilograms (to
0.01 kg), and puts the patient alert first in NoteAboutPatient (#3959). A document larger than
`cds.legacyExport.maxEmbeddedDocumentBytes` (bytes; default 64 MB, at most 1 GB) is not read
into memory: it is copied into the archive beside its patient's XML, as
`document_<chart>_<document>.<extension>`, and its report's FilePath names that file, as the CDS
schema allows (#3968). Nothing has to be transferred separately, and an importer that resolves
FilePath, as CARLOS does, finds the document in the package. The per-document limit alone does
not bound memory, because every embedded document of a chart is held Base64-encoded in that
patient's XML until it is written. `cds.legacyExport.maxEmbeddedPatientBytes` (bytes; default
256 MB, at most 1 GB; an unset, non-numeric or non-positive value means the default) is the
most document bytes embedded for one patient: documents are embedded in chart order until the
next one would pass that total, and that document and every later one of the patient is carried
as a file in the same way. Neither limit leaves a document out; they only decide between
embedded Content and a FilePath. A document that cannot be exported at all (its file cannot be
read or copied, or its id cannot name a file) no longer stops the export: the other documents
and patients are exported, and `ExportEvent.log` in the archive names the document, its patient
and the reason, which the ReadMe's error count points to. Only a failure of the export itself,
such as its working directory disappearing, still fails the whole export.

HRM reports follow the same two limits and count against the same per-patient total. While an
HRM report file is parsed, its Base64 media is decoded straight into the export's working
directory instead of into memory; it is then embedded, or carried as
`hrm_<chart>_<HRM document>_<report>.<extension>` with FilePath (a text report as a UTF-8 `.txt`
file). What remains in memory is one HRM file's report fields and text at a time. An HRM file
that cannot be read or parsed is recorded in `ExportEvent.log`; it used to count as a file with
no reports and was left out without a word.

A chart that cannot be exported no longer stops the export or disappears from it. If its file
cannot be named or written, the chart is recorded in `ExportEvent.log` by chart number and
reason, and the charts after it are still exported; the export used to stop there, drop every
later chart and report success. A contact-only record is noted in the log. When anything was
left out (a chart, a document, an HRM report, a chart refused by a patient directive), the
archive is still produced but the response is not a success: `X-Export-Status` is `incomplete`,
`X-Export-Incomplete-Count` gives the number of charts affected and
`X-Export-Incomplete-Charts` their numbers (as many as fit in 1,000 characters). The export page
downloads the archive and shows a warning naming the charts instead of its success message; the
ReadMe has a "Charts exported incompletely" line and `ExportEvent.log` an entry for each item,
both without that limit, and the audit record's outcome is `incomplete`. A failure that leaves
nothing writable (the working directory gone, the disk refusing every write) fails the export
as a whole. A chart with no most responsible provider is exported at the top of the archive and
counted in the ReadMe as "No most responsible physician"; it used to fail the whole export.
A download that cannot start is answered as an error, and one that breaks off part-way is
audited as `stream_failed`; both used to be reported and audited as a success.

Each generated file is re-read with the JDK's predefined-entity ceilings
lifted, so a large chart's escaped notes are no longer reported as failing the schema, and a
file that cannot be re-read is reported as such rather than as a schema failure (#5845).


## Charts linked by Merge Records

Selecting a member exports its head and all linked members as one patient file, under the
head's physician folder. Each member must pass its own access checks. If one fails, the
whole group is held; review the protected ReadMe for the head and refused member. Counts
in job status refer to patient files. The ReadMe also gives the selected-chart count,
member-to-head mapping, per-member section counts and merge-link notes.

A stopped job can keep and adopt an unchanged whole-group file. Merge, unmerge, head or
privilege changes cause a rebuild on resume. Changes after an attempt's selection are
reported; newly linked charts are considered on the next attempt. Cancel removes the kept
files. Selecting NewCategory includes the exact member demographics and merge-link records;
without it, the ReadMe names those omitted carriers while clinical sections still contain
the selected records of every member. A receiving CARLOS puts all records on the head and
keeps merge structure as protected source rather than recreating linked patient charts.
