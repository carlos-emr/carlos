# CARLOS 2026.08 release notes

## Changes since Beta 12

- CARLOS has retired the Lab and Billing Day Sheets, the legacy Clinical Reports
  tool (including run history and downloads) and the optional Sexual Health Clinic
  Label. Remove bookmarks to `report/printLabDaySheetAction`, `RunClinicalReport`,
  `report/RemoveClinicalReport`, `report/ViewClinicalExport` and `report/ViewReportExport`.
  Remove `showSexualHealthLabel` from local configuration. OSCAR 19 imports flag
  that setting as retired. Old requests for `labelName=SexualHealthClinicLabel`
  return HTTP 400 after authorization.
  The regular appointment Day Sheet, Report by Template, Disease Registry,
  measurement flowsheets and standard chart and lab labels remain available.
  The upgrade leaves patient records and locally installed template files in place.

- CARLOS has retired the built-in prompts for BC fees 14050, 14051 and 14052 and Ontario
  fees Q040A and Q050A because they did not check all eligibility requirements. Clinics can
  still enter these codes. Clinical flowsheets and clinic-supplied rules are unchanged,
  as are BC claim checks and optional chronic disease ticklers.
- A forced reset requires a different password even when the clinic has disabled complexity checks.
- Preventions with a missing, blank or unrecognized status now show “Status not known”.
  Check the original record and select an outcome before saving an edit. The upgrade
  does not change stored entries. Completion counts can fall, especially after an
  OSCAR 19 import. Review saved dashboard queries for numeric comparisons such as
  `p.refused = 0`. Use `p.refused = '0'` for given doses so MariaDB does not count
  blank or nonnumeric codes as zero. REST clients should check `statusUnknown: true`
  before interpreting the refusal and eligibility flags.
- The unpaged lab list now shows the provider's acknowledgement separately from the result flag.
  Feeds using the shared HL7 flag rules now flag significant increases (`U`), significant decreases
  (`D`), worsening (`W`) and resistance (`R`) for review. Missing OBX-8 values remain unknown.
- Historical HSFO visit imports can store A1C percentages of 1 or more. If an older import stored
  0.999, compare it with the source record. The upgrade cannot recover a value that was clipped.

### Including records in an eChart print

In the open chart, choose **Print** and select **All** or a date range. Check
**Documents (PDF)**, **Hospital Report Manager (HRM)** in Ontario, or both.
Each option applies to one print. Selecting individual notes clears both options.
With neither checked, the print is unchanged.

- Active patient PDFs follow the existing chart pages. CARLOS uses the document
  observation date (`observationdate`) and recognizes a PDF by its media type or
  filename extension. The same document number appears once.
- HRM follows Documents. CARLOS uses the time it received the report (`timeReceived`).
  Among versions received during the selected days, the newest accessible version
  wins using the HRM viewer’s message date, process date and document number rules.
  A later correction outside the range will not appear in this historical print.
- Both sections run oldest first, with document number ascending for ties.
  A range includes both dates in the server’s time zone. Undated records appear
  last and only with **All**.

The chart checks each section’s read permission (`_edoc` or `_hrm`) and leaves
inaccessible items out. If an eligible file is missing, unreadable or cannot be
printed, or a cancellation is ambiguous, the print window shows an error and
CARLOS sends no partial PDF. Check the records in their chart panels before retrying.

## Beta 12

CARLOS no longer requires ModSecurity 3.0.17. The usual three `.deb` files
(`carlos-emr`, `carlos-emr-drugref`, `carlos-ctl`) install on Ubuntu 26.04 again.
Beta 11 itself still needs the two `libmodsecurity` files from its release page.
[Beta 11 upgrade command](install-deb.md#upgrades)

## Beta 11 for clinics moving from OSCAR 19

- When editing a saved encounter note, CARLOS retrieves the complete text for that patient. A failed read leaves the current editor open. Cutting an appointment validates and keeps its patient and chart details before removing the source appointment.
- Prescription renewals show when the interaction service is unavailable. Re-prescribing keeps the no-substitution instruction. Prevention reminders distinguish completed doses from refusals and ineligible entries and honor the patient's recorded follow-up date. A missing numeric measurement can no longer mark a flowsheet result as in range. The combined Framingham/UKPDS calculator has been retired.
- Corrected lab messages retain their current results. Repeated result comments and critical flags remain visible in the affected feeds. BC PathNet uploads preserve the HL7 delimiters, apostrophes in names and backslashes in comments. PathNet debug logs record the segment count without copying patient information or results from uploaded lab messages. Lab forwarding waits for the selected report's receipt. Referral searches retain requests whose service has been removed.
- Patient-specific restrictions apply to tickler counts. An open session picks up role revocations on its next chart request. The CMS4 received-reports export excludes deleted documents and retired links. Ontario invoice balances and BC negative payments use the corrected arithmetic. BC Teleplan writes whole-dollar and one-decimal claim amounts as exact cents. It keeps empty batches and ambiguous WCB claims out of the export.
- In Inbox Hub, hospital-report searches by patient name include ordinary clinic patients without a shelter admission, and date searches include the entire last selected day. Printing preserves all TIFF pages and reports a failure if a requested attachment cannot be included. The original attachment remains available to download. Ontario MCEDT refreshes a resource list after one submit or delete and waits for the matching Ministry confirmation before treating a claim file as sent.
- The OSCAR 19 importer preserves ambiguous vaccine names and longer billing and lab fields. It records the original values when it translates equivalent vaccine names. On migrations with affected consent rows, review the private consent report before accepting the decision. Review held administrative role assignments before granting clinic access. These migration changes require carlos-ctl 1.5.0. The prescribing change requires DrugRef 1.0.2.

## Before upgrading integrations

Review the [production integration settings](production-integration-overrides.md#before-upgrading-to-202608)
for changes to DrugRef, MCEDT and HCV configuration, SOAP request limits and SMART client
registration. Reload any [ONE ID login pages](oneid-identity-profile.md) left open during the upgrade.

CARLOS no longer ships `release/ExcellerisDownload.sh`. If a scheduled job runs that
file from a CARLOS checkout, [switch to direct Excelleris uploads](excelleris-pull.md#replacing-excellerisdownloadsh-with-excelleris_pullpy)
before updating the checkout. The upgrade leaves separately installed copies in place.

### Allergy reactions in REST responses

`GET /allergies/active?demographicNo={id}` and `GET /demographics/{id}?includes[]=allergies` now return
the recorded `reaction`, matching the existing `/allergies/active/precision` behaviour.
JSON includes `"reaction": null` for a missing value and `"reaction": ""` for a stored
empty string. Demographic XML omits the `reaction` element for a missing value and
returns an empty element for an empty string.

Clients that expected a nonempty string should handle both cases and apply any
localized placeholder only for display. Earlier responses could substitute
“No reaction noted” for missing data. The same words can be a clinician's actual
entry, so clients should preserve them. [#7312](https://github.com/carlos-emr/carlos/issues/7312)

## XML processing

The JDK now supplies the JAXP transformer. CARLOS no longer bundles Saxon-HE.
A dedicated [DOM serializer](dom-serialization.md) preserves the XML format used for
lab upload responses, OLIS messages, form archives, messenger, report queries,
immunizations and antenatal risk settings.

The immunization schedule shows legacy comments that contain unsupported
markup as read-only text. XML elements named `html` in ordinary namespaces and
supported inline XHTML remain editable. Saving other changes preserves the original comments.

OLIS applies its response size limit to incoming bytes. XML conversion can
no longer push a reply over the limit by expanding Unicode characters.

When a compact XML string still contains malformed UTF-16 after legacy
conversion, CARLOS now applies the usual escaping to markup characters,
control characters and U+2028 following an unpaired surrogate. CARLOS drops
NUL and continues escaping the text that follows it. Both versions reject remaining unpaired
surrogates when writing UTF-8. Recoverable form archive values still produce
the legacy bytes. The [compatibility notes](dom-serialization.md#legacy-input)
give examples. Well-formed text is unaffected.

## Clinic reports and rules

CARLOS now compiles JasperReports templates and Drools rules with the Java 25
runtime compiler. Startup requires the `jdk.compiler` module, an unpacked WAR
and a writable Tomcat work directory. JSP compilation is unchanged.

Before upgrading, unpack the new WAR in a staging directory. Run this command
from that directory with Java 25, your Tomcat installation's `lib/*` (for
example `/usr/share/tomcat11/lib/*` on Debian/Ubuntu or `$CATALINA_HOME/lib/*`
in a container image, so container-provided Servlet/JSP/EL APIs resolve without
bundling them into `WEB-INF/lib`), and your own file paths. Only check trusted
clinic files. Reports and rules can contain executable code.

```sh
java -cp 'WEB-INF/classes:WEB-INF/lib/*:/usr/share/tomcat11/lib/*' \
  io.github.carlos_emr.carlos.report.ClinicCompilerCheck \
  /site/label.xml /site/invoice.jrxml /site/prevention.drl
```

The check compiles each file without filling reports or firing rules. It
prints the file name and compiler diagnostic for each failure and returns
a nonzero status if any file fails. The JDK rejects Java imports of missing
packages even when unused. Remove obsolete imports such as
`net.sf.jasperreports.engine.images.*`, correct other errors and rerun the
check before switching over. Verify flowsheet colours and recommendations
and print a label, Rourke page and billing report with test data in staging.

## Age at a clinical event

The chart and prevention report now show the same age for a given birth date
and local event day (#7308). A vaccination on the day of birth shows **0 days**,
even if recorded at midnight. Ages display in days through day 13, weeks through
day 69, months until the second birthday and years thereafter.

For these displays and child immunization intervals, count from the original
date. If the anniversary is missing, use the last day of that month. From
January 31, one month ends on February 28 in 2026 and two months end on March 31.
A February 29 birth reaches its anniversary on February 28 in a common year
and February 29 in a leap year. Timed intervals such as lab matching also
require the original time of day.

The Rourke forms, measurement dialog and completed-age search filters use the
first day of the following month for a missing anniversary. For example, a
February 29 birthday advances on March 1 in a common year for these purposes.
Calendar-year searches compare birth years alone.

## Annual review lists and prevention reminders

Before replacing the old web application, [back up and transfer the clinic's
annual review lists and prevention settings](clinical-planner-upgrade.md).
Annual review edits now live in a dedicated directory outside `DOCUMENT_DIR`.
Review the `ANNUAL_REVIEW_CONFIG_DIR` setting before switching nodes.
Older versions can read only
one row of a custom prevention selection, so check compatibility before rollback.

## Changes to know before upgrading or rolling back

- **Search engines and crawlers.** CARLOS now sends `X-Robots-Tag: noindex, nofollow`
  on application responses. The WAR no longer supplies `robots.txt`. If Tomcat
  serves CARLOS at the host root and you want to keep discouraging all crawling,
  serve `User-agent: *` and `Disallow: /` on separate lines at `/robots.txt`
  through the host's web server before upgrading. Keep this file outside the
  exploded WAR so redeployment preserves it.
  Crawlers look at the host root even when CARLOS runs under `/carlos/`.
  On a shared host, coordinate with the site owner before changing crawler rules.
  A crawler denied access cannot read the indexing header. Keep authentication
  in place regardless of the crawler policy.
  For the Debian package, see “Search indexing and crawling” in the
  [operator guide](https://github.com/carlos-emr/carlos/blob/release/2026.08/debian/carlos-emr.README.Debian).
- **Alternating schedules.** Week A and week B now alternate every Sunday,
  even across New Year. Upgrading leaves stored days unchanged. Saving an
  older period again restores the rotation from its original start date.
  If the weeks had switched at New Year, check both weeks in the calendar
  after saving to confirm the provider's working days, hours and sites.
- **Spring configuration.** CARLOS has removed AspectJ. REST auditing and CDS
  authorization now use Spring advisors with Spring's infrastructure-only
  auto-proxy creator. A second auto-proxy creator in the same context stops
  startup because it can duplicate audit rows or move authorization checks
  inside a transaction. Before upgrading, remove any extra proxy creator from
  site-specific Spring configuration, convert any site-specific `@Aspect`
  beans to Spring `Advisor` beans, and mark any custom auto-proxied `Advisor`
  bean definitions with `BeanDefinition.ROLE_INFRASTRUCTURE` (ordinary
  `Advisor` beans are no longer auto-proxied).
- **PIN sign-in and rollback.** The first time a provider signs in where their
  PIN is required, CARLOS stores the PIN again as a BCrypt hash, and every PIN
  set or changed from now on is stored the same way. Earlier versions cannot read these hashes. After
  a rollback, those providers cannot sign in where a PIN is required until an
  administrator sets a new PIN in the older version. Plan for that before you
  roll back.
- **MFA sign-in limit.** After five wrong authenticator codes, MFA sign-in to
  that account is refused on every server and in every browser. It works again
  once five minutes have passed since the last wrong code. A correct sign-in
  resets the count. Each code is accepted only once. Each server holds at most
  three sign-ins waiting for a code for the same account.
- **Annual review plans.** A saved plan now reopens with only the risks that
  were ticked when it was saved, plus the age and sex groups that apply to the
  patient and any checklist item recorded as done or not applicable. Earlier
  versions listed every configured risk, so reopened plans show fewer risk
  sections. Nothing that was recorded is lost. A new plan still offers every
  configured risk.
- **Ocean eReferral attachments.** When the Ocean toolbar fetches the
  attachments queued for a referral, CARLOS hands them over once and archives
  them, as OSCAR 19 did. A later referral for the same patient never carries an
  earlier referral's attachments. Fetching them needs consultation write access
  for the patient, the same access needed to queue them.
- **DHIR immunization submission.** This release cannot send immunizations to
  DHIR, also after a ONE ID sign-in. Keep `dhir.enabled` at `false`, its
  default. Immunizations are saved in the chart as before.
- **Signed eForms imported from OSCAR 19.** Beta 11 could save an old signature
  reference but leave the signature area blank when a form or Rich Text Letter
  was reopened.
  With this fix, CARLOS uses the signature ID in a local path such as
  `/oscar/imageRenderingServlet` to display and print the original imported
  image. You do not need to re-sign the form or connect to the old server.
  CARLOS holds the PDF back and asks you when a pad or letter signature fails
  to load or is hidden in the print layout. This also applies to letter
  signatures saved in CARLOS. A screen-only duplicate is allowed when the same
  signature is visible in print. Review the original before sending.
- **Corrections from the review.** The rewritten parts were reviewed, and the
  faults found there are corrected. Some corrections need a step from you: see
  [After the corrections from the review](#after-the-corrections-from-the-review).
- **Columns an OSCAR 19 import left behind.** Query by Example, Report by
  Template and the dashboards can no longer read them (`import_archived_...`),
  on any table. `*` leaves them out, and a saved query or template that names
  one is refused. The packages refresh the reporting account's rights during
  the upgrade. On any other deployment, apply the grant list again; until then
  these reports are unavailable. See
  [Upgrading](query-by-example-least-privilege.md#upgrading).
- **Rourke Baby Record.** The Rourke is licensed work, so CARLOS no longer
  contains its pages, growth charts or notes. Install the edition your clinic
  uses from [carlos-forms-rourke](https://github.com/carlos-emr/carlos-forms-rourke)
  with `carlos-ctl forms install` before you upgrade a clinic that records
  Rourke visits. Ontario's Forms menu shows Rourke 2017 by default, and without
  the package that entry explains that the form is not installed. Saved visits
  stay in the database, and open and print once the package is installed.
- **Printing native forms requires the installed form package.** Before upgrading,
  [check each edition used for printing and historical reprints](README-form-resources.md#printing).
  Install only editions approved for the intended clinical use. The public
  [form definitions](https://github.com/carlos-emr/carlos-forms) currently are for review and testing with invented records.
  Reopen the form from the chart to print it. CARLOS no longer uses clinic
  PDFs or layouts in `pdfFORMDIR`. Where an original editor remains available, it
  can still open and save records without a package. The old PDF print endpoint
  returns HTTP 422 and produces no PDF. This change does not affect eForms or prescriptions.
- **Translations.** French, Spanish, Polish and Portuguese messages that showed
  codes such as "xe9" in place of accented letters now display correctly.

## Upgrading phone and fax numbers

Verify a full backup before the upgrade. The package converts existing contact
numbers during migration. OSCAR 19 imports run the same conversion after copying
the clinic. Choose `--local-area-code` only after checking the dry run with the
clinic. An ambiguous value, including a number with two area codes, can leave a
contact without a dialable number. Review those contacts in **Administration →
Phone numbers to review** before using them for care.

Contact numbers are stored in international form, with `;ext=` for an extension.
Applications and local reports that read the database directly should expect the
new format. North American numbers appear as groups of three, three and four
digits on screen. CARLOS keeps originals in the restricted `phone_number_original`
table. See the [OSCAR 19 operator guide](o19-import-deb.md) for the import steps.

### What clinic staff will see

- Phone and fax fields format usual entries on leaving the box. A leading North
  American 1 disappears. Extensions read `ext. 22` or move into a separate Ext
  box. A corrected slip is shown. Check flagged numbers and move annotations to
  the notes box before saving. Untouched legacy text survives unrelated edits.
- Choose **Preferred** beside home, work or cell. A star still selects the
  preference and is removed from the number. A converted patient comment may
  include the original number with its annotation.
- Phone searches accept common punctuation. Sorting follows the stored form.
  Placeholders become empty, which may select a fallback number or remove a
  recipient from a fax list. A pharmacy still requires a fax on edit.
- Check the selected sending account and recipient. Matching accounts can be
  preselected, and providers with usable numbers appear in the directory.
  Faxes dial only the destination number. A displayed extension is excluded.
  Correct an emptied or incomplete destination before sending.

### What integrations and reports will see

REST and SOAP return readable numbers and separate preferences. Keep the existing
omission and clear behavior of each endpoint in mind when sending an update.
Machine input may move annotations into notes or the restricted archive. Empty
HL7 fields can clear a number, and structured XTN input can now supply it.
Prescription HL7 uses readable text. FHIR uses rank 1 for a preferred number.
CDS separates a number from its inline extension. Legacy CDS 4 can return ten
domestic digits where an input previously had a leading 1. The conversion alone
does not advance SOAP patient update timestamps. Review direct SQL filters and
sort order, including Query by Example and Report by Template. The
[phone guide](phone-numbers.md) includes examples and the operator checks.

## Follow-up fixes for clinical and billing workflows

- Acknowledging an HL7 result or filing it on behalf of another provider leaves reports
  for other patients and newer corrections unread, even when they share an accession.
- Prescriptions recognize written counts such as “twice daily” and “2 times a week”
  and keep decimal course lengths when calculating quantities. Clearing a refill quantity
  or duration under **More** removes that limit. A blank repeat count sets a recorded repeat count to zero.
  If no repeat count was recorded, the staged count is preserved.
  Imported medication strengths expressed per hour or per volume require reconciliation
  before renewal when they cannot be represented safely.
- In the modern chart, opening another note prompts you to save or discard a recovered
  draft even if you have not typed since reopening it. Changing a patient's appointment
  to another patient refreshes the chart number, phone number and roster status.
- Mammography reminders consider the latest active record across merged charts. The
  bundled DTaP-IPV rules use the corrected dose labels and dates. Locally customized
  rules are unchanged.
- A waiting fax can be claimed by one sender or cancelled before transmission. If
  dispatch is interrupted or the service reply is unreadable, the status stays
  **UNKNOWN**. Confirm that sending has stopped and check with the fax service.
  In **Manage Faxes**, record **verify delivered** or, only if the fax was neither
  delivered nor queued, **verify not delivered**. This records the outcome without
  transmitting anything. Use **resend** separately if another attempt is needed.
- Ontario batch billing checks that the latest applicable fee is active on the date of
  service. In BC, correcting an invoice-linked WCB report preserves existing codes and
  report details. Reopening a payment confirmation no longer posts the payment again.
  Open a fresh **Receive Payment** form for each instalment, and reopen any payment
  forms left open during the upgrade.

## Dose, strength and quantity numbers are written as plain decimals

ISMP Canada's *Do Not Use* list bans a trailing zero ("1.0 mg" is read as 10 mg) and a
missing leading zero (".5 mg" is read as 5 mg). A review of every place CARLOS turns a
dose, strength or quantity number into text (#6185) found the following, all now written by
one formatter: the exact plain decimal, with no trailing zero, always a leading zero, no
exponent and no rounding.

- **Rounded dose.** The structured dose (take 1-2) was rounded to three decimal places for
  display, so a dose of 0.0625 was shown as "0.062" on the Rx record, the Rx page's staging
  card, the BC health passport forms and the VT form. The Rx page posts that text back as
  the dose, so opening and saving such a prescription stored 0.062. The dose is now shown in
  full and saved unchanged. A dose with no finite decimal form is shown to the precision it
  is stored in: a third of a tablet reads "0.33333334" where it read "0.333". The
  instruction text the prescriber typed ("Take 1/3 tab") is not changed.
- **Quantity.** A quantity typed with a decimal amount and a unit was split at its first
  run of digits: "2.5 mL" was saved, printed and faxed as `Qty:2 .5 mL`. It is now saved as
  `Qty:2.5 mL`. A typed quantity is written as a plain decimal, with or without a unit:
  ".5 mL" is saved as `Qty:0.5 mL`, "30.0 mL" as `Qty:30 mL` and "30.0" as `Qty:30`. The
  default quantity carried over from the previous prescription for the same drug keeps its
  decimal amount.
- **Strength.** DrugRef sends an ingredient strength as "250.0". CARLOS copied that into
  the generic name and strength stored with a new prescription ("amoxicillin 250.0mg
  capsule"), showed it on the Drug Information page and wrote it to the CDS 5.2 export.
  New prescriptions store "250mg". The generic name of a combination product now names
  every ingredient's strength; the strength of a second ingredient was left out when it
  equalled the first's. The REST medication service stored "500.0 mg", or the word "null"
  for a strength or unit the client did not send; it now stores "500 mg" and leaves a
  missing part out.
- **Other pages.** The Edit Favorites and Copy Favorites pages showed "1.0" for a dose of
  1, and the immunization submission review page showed "Dose Qty: 1.0". The BPMH form's
  "How I take it" column left the dose out ("Take TAB BID") when the stored instruction
  text had no direction line; it now reads "Take 1 TAB BID", and "Take 1 to 3 TAB BID" for
  a range.

Prescriptions saved before this change keep the text they were saved with, and the upgrade
rewrites none of it:

- A stored "250.0mg" stays. The medication lists treat it as the same product as a "250mg"
  written afterwards, so a renewal is still listed once. The "discontinued before" notice
  and the check for an existing favourite compare the stored text exactly: the notice can
  show although a later prescription written before the upgrade is still active, and saving
  a favourite again adds a second one.
- A dose that a save had already rounded stays rounded.
- A quantity that was split stays split, and re-prescribing it copies it as it is. It
  cannot be repaired by rule: "2.5 mL" and "2.25 mL" were both stored as the quantity "2"
  with the unit ".5 mL". Review these prescriptions, typically liquids, drops and creams:

  ```sql
  SELECT drugid, demographic_no, quantity, unitName FROM drugs WHERE unitName LIKE '.%';
  ```

REST clients: `quantity` on a drug or a favourite is a whole number. A stored quantity that
is not a whole number ("2.5", or imported text such as "100 mL") is now omitted from the response;
reading such a drug used to fail the whole request. An update that states no quantity keeps
that stored quantity and its unit, and the `instructions` text still states it. `strength`
is now reported for a strength of one digit ("5 mg") and for one stored without a unit. For
a combination it is the first ingredient's, with that ingredient's unit: "5 mg / 20 mg"
reads 5 and "mg", where it read 20 and "mg / ". A strength stored earlier with an exponent
("1.0E7 unit") reads as that number. A strength is read only when the stored text starts
with it. Text in which another number follows the first before any unit ("1,000 mg",
"1 000 mg", "1/2 mg", "1 / 2 mg", "5/20 mg", "5 - 10 mg", "1:1000", or a fraction
character after the digits) has no `strength`: the first digits of such text are not the
amount, and neither is the next ingredient's number. Text that starts with a unit
("mg/5mL", stored when a unit is sent without a strength) is returned as `strengthUnit`
with no `strength`.
For the same product, a REST update that omits the strength or echoes the projected amount
and unit keeps the stored dosage, including additional ingredients. An updated amount, unit
or product uses the replacement's fields.
For `250 mg/5 mL` and `1 g per 100 g`, the returned unit includes the denominator. When
the product information cannot distinguish a same-mass slash concentration from a combination,
`strengthUnit` carries the complete dosage and `strength` is absent. Copying that response
preserves both amounts. A nonzero
strength too small for the REST numeric field is left unknown. On a same-product edit,
an explicit JSON null for a fractional dispense quantity is indistinguishable from an
echo of the old response and retains that quantity. [REST representation follow-up](https://github.com/carlos-emr/carlos/issues/6401)

Changing a dispense amount on a same-product REST edit keeps the stored unit, including a unit
written next to the amount in a legacy quantity such as `2.5 mL`. When the legacy text does not
clearly identify the unit, the update is refused and the existing prescription stays active.

OSCAR19 transfers that use the new exact-dose supplement require a matching carlos-ctl
release on the source and destination. The current 1.3.6 importer rejects that dump, and
its format 3 digests can accept rounded doses in a stock dump. Preserve the original source
until the installed package pair passes transfer verification.
[#6420](https://github.com/carlos-emr/carlos/issues/6420)

Rolling back to an earlier 2026.08 build keeps the prescriptions this build saved. The
earlier build's REST drug list fails on a quantity that is not a whole number, as it already
did for one typed without a unit; this build saves "2.5" for a quantity typed as "2.5 mL",
where the earlier build saved "2".

The inventory, with each place checked and the findings that are not number formatting, is
in `docs/testing/dose-text-format-inventory.md`.

## Ontario OHIP billing after a single-site import

OHIP Simulation and Generate OHIP File now show eligible physicians and their
billing disk history when a single-site clinic has no provider-site assignments.
The seeded administrator can use both pages with the existing role configuration.
When multisite mode is enabled, an operator restricted by site alone sees only
providers who share an assigned site. An explicit team billing restriction
continues to apply in either clinic mode.

During an OSCAR 19 migration, compare the source `multisites` setting with
the setting in CARLOS before opening billing to staff. This also applies to
completed imports. A clinic that relied on site assignments to restrict billing
with multisite mode disabled must enable multisite mode and verify access for its
operators. [OSCAR 19 import guide](o19-import-deb.md)

## Explicit consent on MEDITECH reports

When a MEDITECH report carries `Y` in ZPD-3, the full lab viewer and the classic
inbox preview show **(BLOCKED)** beside each result, including narrative text.
The tooltip says “Do Not Disclose Without Explicit Patient Consent”. The advisory
leaves the result visible. An absent or empty indicator or `N` leaves it unmarked.
[#7369](https://github.com/carlos-emr/carlos/issues/7369)

**Generated PDFs.** The standard results table includes `BLOCKED` in the status
column for marked results. Narrative sections have no such column and do not
print the advisory. Check the full report in CARLOS before sharing a PDF.

## Unlinking a lab archives the readings it filed

Unlinking a lab report from a patient (Unlink on the lab page) now also archives the
readings the report had filed to that patient's chart. After a wrong patient match is
corrected, flowsheets, the Health Tracker, graphs, decision-support colours and the
prevention reports no longer show the other patient's values (#6214). The
readings are moved to the same measurement archive that a clinician's deletion and a
superseded report version use: nothing is deleted, and the audit log records the unlink and
each archived reading by its identifier. The lab page then shows how many readings were
archived, in a notice that closes itself. When the report is matched to a patient again,
its current version is filed for that patient, as for a report matched after upload.

Unlink acts on the report shown. Other versions of the same accession keep their own
patient and readings. For a split Dynacare report, the archive count includes the old
combined readings. CARLOS immediately refiles the parts still on the chart and updates
the abnormal flags. The routing change, archive, refiling and audit rows are saved together.
Readings left on a chart by an unlink made before this change, including charts migrated
from OSCAR 19, are not changed by the upgrade: unlinking the same report again archives
them. Unlink now accepts only POST, which is what the lab page sends, and needs the `_lab`
update right on each chart it changes, so a patient-specific lab rule or a locked record
refuses it as it already refuses opening that lab.

## Demographic updates save together or not at all

A patient update through the demographic manager is now one transaction: the archive
copy of the previous record, the patient record and its extensions are saved together.
A failure partway through, such as an extension the database refuses, no longer leaves
an archive row or a changed patient behind. The same applies to saving a patient's
custom fields (alert, notes, nurse, resident, midwife) with their archive copy.

`PUT /ws/rs/demographics` has run as one transaction since 2026.08.0-beta8, including
the custom fields and the waiting-list entry it changes. Inside that transaction the
previous alert and notes were overwritten without an archive row; they are archived
again. When an update is refused or one of its writes fails, the transaction is rolled
back and nothing of it is saved. When the outcome is uncertain, because no response
arrived or the server reported a failure while committing, the update may have been
saved: reload the patient before deciding whether to resubmit. An update whose audit
row cannot be written is not saved. Existing records are unchanged. Custom fields
overwritten through this endpoint on 2026.08.0-beta8 were not archived and cannot be
reconstructed.

Three requests that this endpoint used to accept or fail on unclearly are now refused
with HTTP 409 and a JSON error code, and save nothing: a second extension with a key
the patient already holds (`DUPLICATE_DEMOGRAPHIC_EXTENSION_KEY`), an extension id
that is not one of this patient's stored extensions (`DEMOGRAPHIC_EXTENSION_NOT_FOUND`;
the id alone could re-point another patient's extension to this patient), and a
waiting list on which the patient has no current entry (`WAITING_LIST_ENTRY_NOT_FOUND`; the
patient was saved and the waiting-list note dropped without an error, or, when the entry
had been removed through the application or carried no history flag, the patient was given
a current entry on the list). Every extension
is saved under the patient being updated, whatever patient number the request gives it.
An update that names a waiting list now locks that list's current entries until it is
saved. When another update of the same list is in progress or has just changed them, the
request is refused with HTTP 409 `WAITING_LIST_CHANGED` and nothing is saved.
Integrations that send extension ids or a waiting-list id should reload the patient on
these codes.

An update that records a waiting-list note no longer moves the patient down the list.
The entry that replaces the patient's entry used to be dated today, and a list is
numbered by start date, so the patient was placed behind everyone who had joined
later. The replacement now keeps the start date, and entries with the same start date
keep their order. Entries already re-dated this way
keep the date they were given; the earlier entry, with the original date, is still
stored as history. Removing a patient from a waiting list now waits for an update of
that list that is in progress, instead of reporting success while the update leaves
the patient on the list.

An Ontario OBEC response that invalidates a health-card version code now archives the
patient with the code that was replaced; the archive row used to hold the `##` marker.

Reassigning patients to another MRP (Administration, Update Demographic Provider) no
longer replaces a patient's stored preferred name with the alias. The reassignment
updates from a copy of the patient, and the copy took the name shown, which is the alias
when one is set, as the preferred name. Preferred names replaced this way are not
restored by the upgrade.

## Note lock recovery

When another window takes a note lock, a refused toolbar save now explains that
the lock was lost and tells the clinician to copy their text and reopen the chart.
The draft remains available, and autosave stops for that editor. Opening a different
editor restores its own saving. Close still asks before discarding unsaved text,
dates or issue changes, including after a lock is lost.

A note lock left by an editor that is gone no longer blocks the note. Reopening a chart
after closing a laptop, losing a connection or a browser crash used to ask "You have
started to edit this note in another window" and then refuse every save with "note lock
lost"; a colleague was told the note was being edited by another user until the old
session expired. An open editor now tells the server about once a minute that it is still
there. A lock with no such sign for five minutes is handed to the next person who opens
the note, without a prompt. A note someone is really editing is protected as before, with
the same two messages. `casemgmt.note_lock_timeout_minutes` sets the five minutes (2 to
1440). Lock rows carried over from OSCAR 19 count as abandoned and block nobody.
[Chart note edit locks](chart-note-locks.md) ·
[#3423](https://github.com/carlos-emr/carlos/issues/3423)

Opening a chart whose last unsigned note is being edited by another provider now gives a
new note that can be saved. The chart said "Another user is currently editing this note"
and opened a new note, but that note had no lock of its own, so every save and draft save
of it was refused. The message is shown once, and text restored from an unsaved draft is
carried into the new note ([#6992](https://github.com/carlos-emr/carlos/issues/6992)).

## Fixes from the pre-release issue review

These were found while deciding which open issues had to be fixed before 2026.08.0. Each
either lost or hid clinical or billing data, or stopped a clinic that upgraded from OSCAR 19
from working.

### Patient record

- Saving the master record no longer changes a patient's province to Ontario. The mailing
  and residential province lists started on Ontario whenever the stored value was a bare
  code (`BC`, `AB`, `OT`, `US`) or empty, which is what an OSCAR 19 database and the CDS
  import hold, and the save stored what the lists showed. The lists now start on the
  record's own value and keep a value they do not know. Provinces already changed this way
  are not restored by the upgrade. [#6986](https://github.com/carlos-emr/carlos/issues/6986)
- Saving the master record no longer clears a patient's MRP, nurse, midwife, resident or
  enrolled-to provider when that provider has been made inactive. The assigned provider is
  always in the list, marked inactive, and the blank choice is still there to clear the
  assignment on purpose. [#7003](https://github.com/carlos-emr/carlos/issues/7003)

### Sign-in and sessions

- A provider whose PIN is five or six digits can sign in where a PIN is required. Login
  accepted only a four-digit PIN, although the administration pages allow up to six and
  OSCAR 19 accounts arrive with longer ones. [#6993](https://github.com/carlos-emr/carlos/issues/6993)
- Typing a `%` into the allergy search, the diagnosis-code lookup on the prescription page
  or the lab search no longer signs the user out. Such a request is answered as a bad
  request and the session is kept. A lab search for a name or health number holding `%`,
  `&` or `+` also shows its results; the Inbox it opened used to come up empty.
  [#6991](https://github.com/carlos-emr/carlos/issues/6991)

### Inbox, laboratory and hospital reports

- The Inbox no longer comes up empty when a hospital report on the page has no result
  status. [#7001](https://github.com/carlos-emr/carlos/issues/7001)
- A BioTest, CDL, Spire or TrueNorth upload files every message after a duplicate. The
  rest of the file used to be dropped without an error once one message repeated a result
  already on file. [#7002](https://github.com/carlos-emr/carlos/issues/7002)
- The Inbox's bulk **Forward** and **File** work on hospital reports. A forwarded report
  now reaches its recipients and a filed one is signed off; both used to report success
  and do nothing. They require `_hrm` write and access to the report's patients, and a
  refused or failed bulk action now says so. [#6990](https://github.com/carlos-emr/carlos/issues/6990)
- After a hospital report is unlinked and linked to another patient, its Msg, Tickler,
  E-Chart, Master and Appt Hist buttons open the patient it is linked to now. [#7000](https://github.com/carlos-emr/carlos/issues/7000)
- The packaged web firewall no longer refuses about one in 400 correctly signed lab
  uploads because the Base64 of the key or signature happened to spell a keyword. A result
  refused for its signature could never be delivered. [#6976](https://github.com/carlos-emr/carlos/issues/6976)

### Preventions and flowsheets

- The Flu and Child Immunization reports, the shipped flowsheets, the health tracker and
  the BC health passport form find immunizations recorded under the current type codes
  (`Inf`, `Pneu-P-23`, `MMR-Var`, `Var`, `HPV`, `HA`, `HB`) as well as the retired names
  (`Flu`, `Pneumovax`, `MMRV`, `VZ`, `HPV Vaccine`, `HepA`, `HepB`). Immunized patients
  were listed for recall and vaccines shown as never given. [#6987](https://github.com/carlos-emr/carlos/issues/6987)
- The flowsheet and health tracker buttons that add an immunization or open a recorded one
  show the form instead of an error page. [#6999](https://github.com/carlos-emr/carlos/issues/6999)

### Prescriptions

- Amending a brand allergy, for example to correct its reaction, keeps its own ATC code
  and DIN. After a drug data refresh or an OSCAR 19 import the amendment could take
  another product's codes, so the allergy stopped warning about its own drug. [#6989](https://github.com/carlos-emr/carlos/issues/6989)

### Billing

- Ontario: a claim with status I (a bonus or incentive billed for no one patient) no
  longer fails the provider's whole OHIP claim file for its blank date of birth and health
  number. Regenerating a file that holds such a claim writes it as it was filed, without
  the name, health number and date of birth of the patient whose chart it was entered from.
  One exception remains: a patient's claim changed to status I in Billing Correction is
  filed without them, but its record still names the patient, so a regenerated file writes
  them back. [#6994](https://github.com/carlos-emr/carlos/issues/6994)
- Ontario: generating or simulating the OHIP claim file no longer fails when a billed
  patient has no MRP. [#6995](https://github.com/carlos-emr/carlos/issues/6995)
- British Columbia: a favourite service code ticked in the third group of the bill form
  is billed. Its tick disappeared and the code was left off the bill without a message.
  [#6996](https://github.com/carlos-emr/carlos/issues/6996)

### Forms

- BC Antenatal Record 2020: the Tdap date shows and saves its own date instead of the
  influenza date, and a checkbox that was disabled and enabled again can be ticked and
  stays ticked after saving. [#7004](https://github.com/carlos-emr/carlos/issues/7004)

## Fixes from the second pre-release review

A second pass over the pre-release findings looked for problems a clinic moving from OSCAR 19
would meet in daily use. Records already changed by one of these defects before the upgrade,
such as preferences that were turned off or contact links marked as decision maker, are not
corrected by the upgrade.

### Packaged web firewall

- Clinical text is no longer refused as a smuggled request. A chart note, tickler,
  consultation, message, prescription or encounter form with a line such as "Plan: get CBC",
  "day 3 post op", "Order head CT" or "copy sent" was answered 403, and the clinician lost
  what they typed. The request-smuggling rule (CRS 921110) no longer reads the raw body of a
  POST on the routes that carry clinical text; it still checks every field.
  [#6910](https://github.com/carlos-emr/carlos/issues/6910)
- Reply, Reply All, Forward and Delete on a message no longer post the message body back, so
  a message with a pasted link or a line like "day 3 post op" can be answered and deleted.
- Ordinary words that CRS also knows as shell commands ("Call", "Start", "Date", "Type",
  "Print" and others) are accepted in named text fields on 35 more pages, and in fields that
  15 existing firewall rules did not name: the ScratchPad, document add and edit, the Rx PDF and fax, paste to chart,
  lab labels, consultation fax, contacts, the waiting list, Ontario and BC billing notes, WCB,
  episodes, the eForm subject, and the preference and administration pages. Script markup in
  those fields is still refused.

### Chart and notes

- Edit on another note while the open note has unsaved text asks once, saves the open note
  and opens the one clicked, as in OSCAR 19. It used to ask a second time whether to continue
  "in another window", then fail with a script error, and the note never opened. When the
  clicked note really is open in another of the provider's windows, its lock moves to this
  window only after the open note has been saved or closed, so that save keeps its own lock.
  The note opens only once the server confirms this window holds its lock: if another provider
  was handed the lock while the open note was being saved, the user is told the note is being
  edited by another user and no editor opens that could not save. After "continue in this
  window", saving the note is no longer refused as if the lock had been lost. A server that
  does not answer that check gets "This note could not be opened for editing.  Try again.",
  not the "another window" refusal, and so does one that has not answered within twenty seconds.
  [#6916](https://github.com/carlos-emr/carlos/issues/6916)
- A message linked to a patient opens from the chart's Messages panel for a provider who is
  not its sender or a recipient; it used to open as "not found".
  [#6934](https://github.com/carlos-emr/carlos/issues/6934)
- Each section of the chart's print now needs the permission its chart panel needs:
  Medications `_rx`, Labs `_lab`, Preventions `_prevention` and Allergies `_allergy`. A user
  without one no longer sees that print option. A print that asks for the section anyway is
  refused, for example "missing required sec object (_rx)", and prints nothing. Notes and the
  other sections print as before. Before, such a print included medications and allergies the
  user's chart does not show them, and a print with preventions failed part way. With the
  seeded roles, a role that opens charts without these permissions, such as the nurse role,
  no longer has those three options or Labs; check custom roles before upgrading. The chart print offered over
  REST (`/ws/rs/recordUX/{id}/print`) follows the same rule and, like the encounter's print,
  refuses a print that the patient's imported CDS record cannot fill. A print that includes
  notes now also checks the imported history entries, which print among the notes when the
  history sections are not printed. A refused REST chart print is answered before the PDF
  starts and is no longer logged as a failed write.
- The Measurements popup fills the observation date with the clinic's day. From the late
  afternoon (16:00 in British Columbia, 19:00 in Ontario) it used to fill in tomorrow's date.
  [#6946](https://github.com/carlos-emr/carlos/issues/6946)

### Patient record, appointments and schedule

- Create new patient from an appointment search keeps the booking: after Add Record the
  user goes back to the booking for the new patient, and the form starts with the name that
  was searched. [#6918](https://github.com/carlos-emr/carlos/issues/6918)
- The appointment type is kept. An appointment whose type is no longer in the list opens with
  that type selected instead of a blank one that the next save stored, and choosing the blank
  entry no longer writes "undefined" into the notes, resources and location.
  [#6921](https://github.com/carlos-emr/carlos/issues/6921)
- A patient's appointment history lists the newest visit first, as in OSCAR 19.
- The day sheet's W-, W+, 2W, 4W, 3M, 6M, M- and M+ buttons jump from the date the day sheet
  shows. After the month view's Go they jumped from 30 November 1899.
  [#6945](https://github.com/carlos-emr/carlos/issues/6945)
- Editing a tickler assigned to a provider who has since been made inactive keeps that
  assignee; the next save used to reassign the tickler to the first active provider. Edit
  Tickler opens when the tickler's creator or assignee has no provider record; it used to show
  an error page. A printed tickler list shows its rows; it used to print blank.

### Inbox, laboratory and hospital reports

- A MEDITECH report with two exams shows and prints each exam's text once, under its own
  heading. The text used to be missing when the first exam had no result lines.
  [#6925](https://github.com/carlos-emr/carlos/issues/6925)
- A lab PDF with more than one comment on an order prints every comment on its own full-width
  row.
- An Excelleris Ontario report with several versions opens when a test has a blank order
  status; it used to show an error.
- An Interior Health report from a department the parser does not list is filed as LAB
  instead of failing its whole upload file.
- When a later part of a Dynacare report omits the collection date on the order, CARLOS
  uses the message date to match the parts. Earlier readings and their abnormal flags
  stay visible. Each reading keeps its own collection time.
- A Dynacare upload rechecks the abnormal status of the labs it stored, not the clinic's
  oldest labs, and an old lab that no longer parses no longer fails the upload.
- Normal and Abnormal filter one patient's inbox, as they do the provider's inbox.
  [#6926](https://github.com/carlos-emr/carlos/issues/6926)
- A deleted document no longer makes every inbox page say "Results are incomplete", and a
  page of deleted documents no longer stops the list before the documents after it.
  [#6927](https://github.com/carlos-emr/carlos/issues/6927)
- A hospital report opened from the chart shows its earlier versions, and an earlier version
  of a report linked to more than one patient opens for the patient whose chart it came from.
  [#6928](https://github.com/carlos-emr/carlos/issues/6928)
- The lab value and graph pages match a legacy BC lab result to its own order. They could
  leave a patient's results out and show another patient's result in their place. The lab
  value history opens for those BC results; it used to show an error.
  [#6912](https://github.com/carlos-emr/carlos/issues/6912)
- A patient's lab list shows the newest lab first, and a lab with no readable date is listed
  instead of failing the whole list.

### Preventions and reports

- The Pap, mammogram and FOBT screening reports no longer fail for the whole list when a
  patient's last test falls on the report's cutoff day; that test counts as due.
- The day sheet's prevention stop signs follow the clinic's setting when several schedules
  load at once. A hidden stop sign could show, or the day sheet could fail.
  [#6894](https://github.com/carlos-emr/carlos/issues/6894)
- The disease registry's Automatch runs again; it failed before adding anything. Rebuilding
  the registry entries from the issue associations is one change: a failure part way through
  leaves the registry as it was instead of with those entries removed. A chart saved just as
  Automatch finishes can, rarely, be left without the registry entry its issue gives;
  the chart note itself is saved, and running Automatch again adds the entry.
  [#6930](https://github.com/carlos-emr/carlos/issues/6930)
- A clinic setting stored twice under one name, such as the hidden prevention items, no
  longer empties the prevention sidebar and fails the Preventions page. Removing a
  measurement group's decision support removes every stored copy of its setting.
  [#6738](https://github.com/carlos-emr/carlos/issues/6738)
- The Security Log Report's "Admin" choice, its default, lists every audit entry again.
  [#6940](https://github.com/carlos-emr/carlos/issues/6940)

### Prescriptions and allergies

- ReRx of two saved drugs of the same brand with different directions shows a card for each,
  and Save works. [#6915](https://github.com/carlos-emr/carlos/issues/6915)
- The allergy list shows an allergy whose severity is empty or not a number as Unknown; the
  page used to fail.
- Allergy search shows the drug classes beside each brand again, so an allergy can be
  recorded against the whole class.

### Consultations, documents, contacts and fax

- A patient's address with an apostrophe, ampersand or quote prints as written on the
  consultation letter and fax, not as `Queen&#39;s Quay`.
  [#6946](https://github.com/carlos-emr/carlos/issues/6946)
- A saved consultation request shows its own specialist's phone, fax and address. It could
  show another specialist's and fax that number.
  [#6933](https://github.com/carlos-emr/carlos/issues/6933)
- The chart note filed with an uploaded document names and links that document. When two
  uploads landed together, each patient's note could open the other patient's document.
  [#6927](https://github.com/carlos-emr/carlos/issues/6927)
- Editing a professional contact linked to a patient no longer marks it as the patient's
  substitute decision maker and emergency contact.
  [#6919](https://github.com/carlos-emr/carlos/issues/6919)
- A fax the fax service took but did not answer in time is no longer sent again every
  minute. It stays **UNKNOWN** until an operator verifies delivery with the service. [#6934](https://github.com/carlos-emr/carlos/issues/6934)
- The document uploader's Remove button and the BC bill form's search buttons show their
  icons again.

### eForms

- The insert buttons (medications, allergies, referral doctor and others) work on a saved
  form reopened from the chart. They used to answer "Please contact an administrator".
  [#6922](https://github.com/carlos-emr/carlos/issues/6922)
- The Rich Text Letter's Preventions list leaves out refused and ineligible vaccines, which
  read as given.
- The CSRF token is no longer stored as one of the form's values.
  [#6909](https://github.com/carlos-emr/carlos/issues/6909)
- An eForm's database lookup answers only for a patient the user may open, as the chart
  does; it used to answer for any patient with eForm access alone.

### Billing

- Ontario: batch billing bills a standing row again on each new service date, as in OSCAR 19.
  After the first run every row was refused and the whole batch rolled back. A submit for a
  service date the patient already has an active bill for with that fee code is still
  refused, even after a later date was billed, and nothing in that batch is billed. A late
  entry for an earlier visit is billed and no longer moves the row's last-billed date back.
  The refused form marks the rows already billed and leaves them unticked; Select All no
  longer ticks them again.
  [#6935](https://github.com/carlos-emr/carlos/issues/6935)
- Ontario: a payment typed on the bill review page for a private invoice counts toward the
  invoice's paid total.
- Ontario: opening an RA's Summary for all providers no longer sets the RA's stored totals
  to zero.
- Ontario: the diagnostic-code search opens on the code or words typed on the bill.
  [#6944](https://github.com/carlos-emr/carlos/issues/6944)
- Ontario: double-clicking a service code from row 10 of the code lists onward copies the
  code itself, not a code with a digit of the row number in front.
- British Columbia: Send no longer uploads a Teleplan batch twice by accident. A batch marked
  sent is never sent again, and a second Send of a batch that is being sent (a double click,
  another window) is refused at once and uploads nothing. When CARLOS cannot confirm that
  Teleplan received an upload, the batch stays unsent and the submission page shows a warning
  beside it: check with MSP whether the claims arrived before sending it again, because a
  resend after an upload that did arrive submits the claims twice. Until then the batch can be
  sent again only from that warning's Send again, after confirming the check, and a Send from
  a window opened before the upload sends nothing. CARLOS records each upload in the database
  before sending it and keeps the record until the upload is settled, so the warning survives a
  restart of CARLOS during the upload and a failure to mark an accepted batch sent. An upload
  still on its way shows as under way, with no Send at all, in other windows; Send again appears
  once it has ended, at once when CARLOS knows the outcome is unknown and otherwise fifteen
  minutes after it started. A Send's Teleplan login and upload are each stopped after two
  minutes, so an upload can no longer be under way when Send again appears. A group export's claim file, which several providers' batches name,
  is sent once: a Send of any of those batches holds them all, finds the file sent when one of
  them is, and marks them all sent. Every outcome tells the user what
  happened, including a failed Teleplan
  login, a connection that never reached Teleplan, and a claim file the server cannot read
  (in those cases nothing is sent). Going back to an earlier release: an earlier release does
  not read these upload records. It shows a batch with the warning as an ordinary unsent batch
  with Send, and sends it again if asked; it does the same with a batch shown as under way.
  Before going back, stop CARLOS, so that no Send can start after the list below is taken. Then
  list every batch with a `teleplan.unconfirmedSend.` record in the `property` table
  (`SELECT name, value FROM property WHERE name LIKE 'teleplan.unconfirmedSend.%'`; the name
  ends with the batch's `billactivity` id). Every Send records its upload there before the upload
  starts, so the list holds every batch shown with the warning or as under way, including one
  whose upload stopping CARLOS cut short. Do not send any of them from the earlier release until
  MSP has confirmed that its claims did not arrive. The records stay in the database and take
  effect again after upgrading.
  [#7011](https://github.com/carlos-emr/carlos/issues/7011)
- British Columbia: a service time picked with the mouse reaches the bill.
  [#6937](https://github.com/carlos-emr/carlos/issues/6937)
- British Columbia: Save and Bill on a WCB form opens a WCB bill with the form's service codes
  and diagnosis, and changing the billing physician keeps it a WCB bill, also when that
  physician bills privately by default.
  [#6938](https://github.com/carlos-emr/carlos/issues/6938)

### Preferences

- Switching the schedule's group, site or provider no longer turns preferences off (Rx date
  of birth, the lab acknowledge comment, single-line CPP, the maximised encounter window,
  weekend view, the immunization warnings) or clears the appointment-screen form and eForm
  shortcuts and the Rx QR code. Only the full Preferences page saves those, including a
  Preferences page that was open during the upgrade.
  [#6911](https://github.com/carlos-emr/carlos/issues/6911)

## New-appointment day-sheet acknowledgment

Opening or printing the new-appointments day sheet is read-only. Appointment
writers must use **Acknowledge new appointments** to mark the displayed rows as
Daysheet Printed. The form now carries the displayed appointment IDs and versions.
Appointments booked or edited after preview are left unchanged, with a skipped
count in the result; preview again before acknowledging them. Repeating the same
submission does not acquire newly booked appointments or create duplicate archives.
Incomplete, malformed or oversized selections are refused before any update.

## Audit identifiers after model diagnostic redaction

Demographic-extension, consent-type, appointment and disease-registry creation audit
rows now identify their affected records explicitly. Newly saved extensions and
consent types are logged after persistence assigns their ids; a failed consent-type
save emits no creation event. Extension events retain the sanitized field key,
appointments retain patient/provider identifiers, and diagnoses retain the coding
system and entry id. Extension values, appointment text and diagnosis codes are not
added to audit data. Existing historical audit rows are unchanged.

These events no longer depend on entity `toString()` formatting. The model diagnostic
redactions remain in place. See [the audit contract](security-object-diagnostics.md).

## Installation, configuration and release hardening

Packaged starts reconcile the mandatory modern-chart flag before Tomcat, even
after deferred configure or configuration restore. A second check as the service
user validates the effective configuration and original encryption key. Root
never repairs a legacy home override; startup names conflicting files and refuses
an unusable override or missing key. See [key recovery](startup-encryption-key.md)
and [chart cutover](modern-chart-cutover.md).

Upgrades preserve the published beta6/beta7 Tomcat conffile bytes, avoiding a
comment-only dpkg prompt on edited hosts. Hosts that installed intermediate
snapshot payloads can still receive a normal conffile prompt. The unchanged
nginx distribution default-site symlink is retired; custom files/targets are
preserved. Certificate regeneration keeps an operator-stopped nginx stopped.
Unattended installs announce a retained true debconf stop-port-conflicts answer;
fresh defaults remain false and saved/preseeded choices are retained.

A release tag builds the WAR and software bill of materials into a draft. The
Debian workflow adds the packages, verifies their versions, checksums and
provenance against the tagged build, and publishes the verified assets. An
existing frozen draft can also use the full release qualification matrix. The
[publication procedure](testing/release-publication.md) describes both paths.

## eForm signatures

A saved eForm signature is shown when its stored address is a local one:
`/imageRenderingServlet?source=signature_stored` and a numeric signature id, written without an
application path or under a path of one segment. That covers the deployed path, OSCAR 19's
`/oscar`, and the path a clinic used before it was changed. An address that names another host or a
deeper path is not used. Then, and when the image itself cannot be loaded, the form shows a note
that the saved signature cannot be shown, instead of an empty space that looks unsigned, and the
value is kept unchanged. A new signature the form cannot accept is reported the same way.

A printed form carries the signature stamp of a provider only when CARLOS can tell that this
provider signed it: the provider saved the copy, or it was made from a copy that the provider
saved. CARLOS cannot tell this for a form that a doctor signed and somebody else saved again
before the update. Such a form can be saved again and keeps its text, but no signer is recorded and
no stamp is printed. What these older copies do in the end is still open:
[#7926](https://github.com/carlos-emr/carlos/issues/7926) defines the signing workflow.

The signature position passed to `signatureControl.initialize` may be a whole or decimal number,
also negative, in px, %, em, rem, cm, mm, in or pt. The size may be a number of pixels or a
percentage.

## Measurement charts, CML revisions and CDM forms

Single-point and constant-value measurement charts now draw useful markers and axes.
Point labels retain Java HALF_EVEN rounding and the server's locale/date conventions.
Graph failures return explicit 422, 500 or 503 responses; embedded lab and medication
graphs provide a visible retry control.
Graphs opened in their own window (measurement history, Health Tracker, flowsheets) say
what went wrong: the drawing service is busy or not running, or an unexpected problem was
logged (each with a Retry button); or which stored values cannot be drawn and why, naming
the measurement type or lab test, such as a blood pressure not in the form 120/80 or a
value with no date (without Retry). The page is styled like the CARLOS error page.
The medication-profile graph keeps its default height up to 20 drugs, then grows 30 px per
drug; 11 to 19 drugs no longer draw a shorter chart than 10.
Measurement, lab and medication graphs are drawn by the bundled render browser that eForm
print and fax use. Graphs have one browser of their own beside the two they share with
eForm PDFs, so a graph no longer waits behind PDF renders while its own browser is free;
while every browser is busy, or the service is down, graphs ask to be retried. A standalone
WAR without the render-browser service shows no graphs.

Qualified bounds such as `<5` continue to plot as 5 pending the clinical decision in
[#6118](https://github.com/carlos-emr/carlos/issues/6118). The parser reads left to right in one pass. It accepts one
number with supported qualifiers/units and rejects titres, dates, exponents, ranges
and malformed grouping, preventing digit groups from being joined into a different
value. Stored results and source reports remain available unchanged.

CML versions are ordered by result stage, comparable OBR-22 revision clocks,
correction status, completeness and arrival. A same-revision partial final delivered
late no longer replaces the complete final. Collection dates do not demote a
correction whose revision clock is absent. Filing retains the whole-report rule:
the current version replaces every earlier version's measurements, including readings
omitted by a partial correction. Those readings remain in the earlier report/PDF.
Acknowledgement files all older versions resolved for that transaction and preserves
prior acknowledgement audit data. Unlink remains a single-report operation.

Chronic disease (CDM) reports include readings throughout the last selected day.
Guideline and abnormal range reports use each patient's latest observation in the
period, breaking ties by entry time. A result such as `>90` counts as above 60
but cannot establish a range. Text such as `negative` still counts toward the
patient total but cannot meet a numeric guideline. Percentages may change when
you rerun a report.

CDM report tabs keep their own definitions through conversion/validation errors and
corrected resubmission. Invalid or expired forms refuse the report with a recovery
message instead of using another tab's group. Lab history and graph access now
require patient-level `_lab` read rights; unmatched history retains its existing
invalid-demographic message. See the [shipping contract](testing/measurement-integrity-acceptance.md).

## Fixed Jasper report downloads

Ontario patient end-year statements now load bound,
typed queries before rendering and prohibit PDF cache storage. A failed report
returns an error instead of an empty or partial successful download. Statements
with missing invoice total/paid amounts fail explicitly without substituting zero.

## Patient birthday XML compatibility

Patient birthday XML is emitted as `xs:dateTime`, including midnight and the
application zone's offset, for patient records and nested appointment/consultation
responses. Earlier beta6 deployments using MOXy could emit a date-only value;
clients built against that actual output must accept the timestamp and offset.
This restores the published schema shape but is not byte-for-byte compatibility
with every beta6 provider. Existing date-only input remains accepted; REST JSON
is unchanged.

## HCV and MCEDT transport diagnostics

The existing transport logging switches now record fixed request/response events
and numeric HTTP status instead of SOAP bodies, headers or attachment contents.
HCV and MCEDT callers enable these diagnostics when their respective
`hcv.logging.skip` or `mcedt.logging.skip` setting is absent. Transport diagnostics
leave message and attachment streams for their normal consumers.

## OAuth query encoding

OAuth clients should encode a literal plus sign as `%2B` in query names
and values. In accordance with RFC 5849 section 3.4.1.3.1, the verifier
and the live check now interpret an unescaped `+` in a query as a space.
Clients that already percent-encode literal plus signs need no change.

## REST appointment update compatibility

Existing schedule integrations can continue updating appointments without sending
`editVersion`; omitted, null or blank tokens retain last-writer-wins behavior.
Clients that round-trip the full response already send the token and therefore
participate in conflict detection; after a successful write, fetch a fresh
appointment before reusing it, and handle HTTP 409 by reloading and reconciling
the intended change. Clients can explicitly use conflict detection by echoing
`editVersion` from the `AppointmentTo1` response to `POST /schedule/getAppointment`;
the day and `fetchDays` summaries do not include it. A supplied stale token returns
HTTP 409 if another writer has changed the appointment. Both paths preserve
transactional archiving and server-managed audit fields. This applies to full appointment updates and the status, type and
urgency update routes. See the [REST appointment contract](api-collections-index.md#rest-appointment-edit-compatibility-and-conflict-detection)
and [#5663](https://github.com/carlos-emr/carlos/issues/5663).

## Inbox document types

Document rows in the Inbox now always show the document's type (for example `others`)
in the Discipline column, so they sort and group the same way in every view. The Inbox
Hub's first, unfiltered list and its documents-only view, and the legacy Inbox page's
documents view, previously showed the document's saved description there instead.
Views that mix labs and documents, the patient and name searches, and the REST inbox
(`/ws/rs/inbox/mine` and `/ws/services/inbox/mine`, whose document items carry the type
in `discipline`) already showed the type and are unchanged, except that a document saved
with no type is now listed with an empty value. Previously such a document ended the
list, hiding every document after it. See
[#5685](https://github.com/carlos-emr/carlos/issues/5685).

## Corrections from the promotion review

These entries correct candidate behavior found while reviewing `release/2026.08`
for promotion. Where an earlier section of these notes describes the candidate
behavior differently, this section is the current one.

### Unmodified API clients keep working

- **SOAP document lists return file contents again.** `getDocumentsUpdateAfterDate`,
  `getDocumentsByProgramProviderDemographicDate` and `getDocumentsByDemographicIdAfter`
  return each document's contents inline when the request carries no
  `X-Carlos-Document-List-Profile` header, as they did before the candidate. A client
  that wants metadata only sends `X-Carlos-Document-List-Profile: metadata`.
  `legacy-inline` still selects inline contents and faults the whole page when a stored
  file cannot be read; without the header such a file is left out of the page and logged.
- **SOAP schedule synchronization never refuses a timestamp-only request.**
  `getAppointmentsUpdatedAfterDate`, `getAppointmentArchivesUpdatedAfterDate` and
  `getAppointmentsByProgramProviderDemographicDate` no longer answer with the
  "splits a shared update timestamp" fault. When a page would end between appointments
  updated in the same second, the response also carries the rest of that second, so a
  client that continues from the newest timestamp it received loses no row. A page can
  therefore hold more rows than requested, by the rest of that one second and never
  more than 5,000 rows. A client that must page through more than 5,000 appointments
  updated in one second uses `X-Carlos-Schedule-Sync-Profile: timestamp-id`.
- **REST patient lists and searches include the health card number again.**
  Demographic lists, search results, inbox items and the patients embedded in
  appointment and consultation responses carry `hin` as before. Patients the caller may
  not read are still left out of lists and totals, and SIN is still not returned.
- **Provider billing identifiers are returned without `_billing` read.** `billingNo`,
  `ohipNo`, `hsoNo` and `rmaNo` appear where the answer includes the provider's record over
  REST or SOAP. Two answers only name a provider, by number, name and type: the OAuth status
  route (`oauth/info`) and a patient's own `provider`, `doctors`, `nurses` and `midwives`. A
  client that needs the billing identifiers reads the provider from `providerService`. The
  older REST rule that another provider's record is a summary unless the caller is that
  provider or an administrator is unchanged.
- **The SOAP provider list is open to every account that can sign in.** `getProviders` and
  `getProviders2` give an administrator (`_admin` read) the whole record. Any other account
  gets number, names, specialty, status, team, type and the four billing identifiers of each
  provider. Birth date, sex, address, telephone numbers, e-mail, title, activity, licence
  number and confidentiality date are empty for these accounts, and `comments` is empty for
  everyone. A program that reads one of these fields signs in with an administrator account.
  See [provider billing identifiers](provider-billing-api-policy.md#the-soap-provider-list).
- **`X-Carlos-Appointment-Write-Mode` is honoured on a deployed server.** The header was
  read from the wrong request object behind the service proxy and ignored. `guarded`
  now requires `editVersion` (HTTP 400 without it), `legacy-echo` ignores an echoed
  version, and an unknown mode is refused with HTTP 400 before any update. Requests
  without the header behave as described under
  [REST appointment update compatibility](#rest-appointment-update-compatibility).
- **REST reads no longer fail with HTTP 500 while writing their audit entry.** The
  tickler list and search routes and stored demographic-set reads ran in a read-only
  transaction that the audit insert joined. The REST audit entry is now written in a
  transaction of its own, after the request's transaction has ended, so a failed or
  refused REST write also keeps its `REST WS: FAILURE` entry.

### Report by Template uses the reporting database account

Report by Template now runs reports and builds parameter choices with the read-only
`carlos_report` account. CARLOS Debian packages provision this account during
installation and upgrade. On other deployments, configure the account before
using Report by Template. See [reporting account setup](query-by-example-least-privilege.md).

Only users with `_admin` or `_admin.reporting` write access can save, upload or
delete templates. If a template author previously relied on `_report` write,
assign `_admin.reporting` write to that author. Users with report read access can
still run permitted reports.
Administrators can review templates that need SQL changes in **Template Library**.

### Report limits are settings

Report by Template and the configured form and antenatal reports keep their
previous limits by default, and each limit is now a setting in `carlos.properties`
that takes effect at the next restart:

| Setting | Default | Maximum |
|---|---|---|
| `report_by_template.max_rows` | 10000 | 100000 |
| `report_by_template.timeout_seconds` | 30 | 300 |
| `report_by_template.max_html_mb` | 10 | 50 |
| `report_by_template.max_columns` | 256 | 2000 |
| `report_by_template.max_cell_chars` | 65536 | 1048576 |
| `report_by_template.max_csv_mb` | 5 | 50 |
| `configured_report.max_rows` | 10000 | 100000 |
| `configured_report.max_identifier_rows` | 100000 | 1000000 |
| `configured_report.timeout_seconds` | 30 | 300 |
| `configured_report.max_output_chars` | 5242880 | 52428800 |
| `configured_report.max_csv_mb` | 5 | 50 |

A value that is not a whole number of at least 1 keeps the default, a value above the
maximum is capped, and either case is logged once. A report stopped by a limit names
the limit and the setting an administrator can raise. A Report by Template whose CSV
is over the CSV limit is shown again, without its CSV and XLSX downloads. Raise the row
and output limits only with heap to spare: a configured report holds every row until the
page or file is written. See [report limits](test/report-template-budgets.md) and
[report query boundaries](report-query-boundaries.md). Query by Example limits are
unchanged.

Report by Template's **Export to CSV** and **Export to XLSX** are now built on the server
from the report's own result, which is kept in your session for 30 minutes (your three
most recent reports). The result page no longer carries the report's data, so a download
is always exactly what the query returned. Exporting from an expired page, or one left
open across the upgrade, shows "This report result is no longer available" with a **Run
the report again** button. Because the data no longer travels back through the web
firewall, `report_by_template.max_csv_mb` can now be raised to 50. Each user who runs
reports can hold up to three times that setting in server memory until the results
expire, more only while their newest result is a sequence larger than that by itself (with
a 5 MiB CSV limit and a 50 MiB HTML limit, a sequence of four 5 MiB CSVs keeps 20 MiB). All
users together hold at most an eighth of the server's maximum heap (256 MiB with the
packaged 2 GiB); beyond it the oldest results are dropped and their users asked to run the
report again. Downloads are never cached by the browser.

### British Columbia billing

- Administration ▸ Reports ▸ Usage Report works on British Columbia and other
  non-Ontario installs. Its Billing figure counts Ontario invoices, so there it shows
  "n/a" instead of the whole report failing with HTTP 500.
- BC now uses one Teleplan workflow for previews and claim files. The old
  `NEW_BC_TELEPLAN` setting has no effect. Before switching from group exports,
  use **Get Teleplan Sequence #** in Manage Teleplan to synchronize the counter
  with MSP. A clinic with earlier claim logs and no saved sequence must do
  this before generating its first file.
- Preview and Generate list active providers with billing numbers, including
  nurse practitioners. All Providers leaves claims for inactive practitioners
  open. Check for outstanding claims before deactivating a provider.
- Correcting a WorkSafeBC fee code updates the selected claim and report
  together. It keeps the original billed amount. Check that amount before
  submitting a recoded claim.
- Generate writes one timestamped claim file and HTML report per selection.
  Existing group files remain in the Activity List. Date filters apply only
  to previews. Upload Remittance Files remains available alongside Manage
  Teleplan. The writer includes claim comments in P58 and rounds WorkSafeBC
  service units up in P20. Previously exported files remain unchanged.
- After the upgrade, open Bill Status and choose **Not Submitted**. ICBC claims that an
  earlier version set aside after a resubmission are marked UNSENT there. A WorkSafeBC bill
  that was resubmitted in an earlier version may have gone to MSP instead: check the
  resubmitted WorkSafeBC bills against your remittances.
- When a single provider exceeds 9,000 Teleplan records, Generate stops
  between invoices and prompts you to generate the remaining invoices.
  Send the resulting files in sequence. For multiple providers, select
  fewer providers. Correct invalid nonzero ICBC claim numbers before export.
- A remittance filename conflict can also follow an interrupted import.
  Verify posted payments before retrying. Before reverting to the group
  exporter, [reconcile pending journals](testing/bc-teleplan-outgoing.md#recovering-an-interrupted-publication)
  with the current writer. The older version cannot read the new filenames.
- MSP remittance and remittance summary PDFs no longer answer HTTP 500 when a stored
  Teleplan amount is malformed. The row is printed, the field is shown as an unparsed
  Teleplan amount with its source text, and totals are marked as known amounts only
  with a count of the fields left out. Payments and Refunds reports no longer list
  held (S04) lines as $0.00 rows.
- Teleplan batch files listed in the Activity List are downloaded only
  within the reader's billing scope. Each MSP claim file and HTML report generated by this
  release records the practitioners it covers (migration `common/V1.0.59.69`). A
  provider-scoped reader, or a billing administrator restricted by site or team privacy,
  sees a file only when every practitioner it covers is in scope; a shared MSP file whose
  other practitioners are out of scope is shown without a link. The provider list for
  generation offers only practitioners the reader may generate for.
- Batches generated before the upgrade carry no practitioner record, because an archived
  file can hold claims for several practitioners whatever its header says. They are not
  backfilled and are treated as clinic-wide: a reader with `_admin.billing` read and no
  site or team privacy restriction still lists and downloads them, and scoped readers no
  longer see them. Where a scoped provider needs a pre-upgrade file, an unrestricted
  billing administrator downloads it for them.
- A new British Columbia install has its billing reference lists again (#6997,
  migration `bc/V1.0.59.70`). Eight lists were created empty: claim status types and
  bill types, MSP start-time codes, service code conditions, chronic disease
  management service codes, service code age rules, and the Teleplan adjustment and
  explanatory codes. Without them the claim status list on the billing pages offered
  no statuses, the age, start-time and condition rules of a service code were not
  applied when a claim was checked, and Teleplan explanatory and adjustment codes on
  rejected claims and remittances showed without their meaning. The migration adds the rows of the
  legacy BC build, and only the entries a clinic does not already hold: a status,
  rule or code a clinic has entered or reworded is left exactly as it is, and nothing
  is updated or deleted.
- A clinic imported from OSCAR 19 keeps its own copies of those eight lists, as
  before. The import replaces the seeded rows with the clinic's rows, so a claim is
  checked against the same rules and codes the clinic used in OSCAR. A dump that does
  not contain one of these tables leaves the CARLOS list in place; a table the clinic
  kept empty in OSCAR stays empty.

### Laboratory results

A corrected report from a source other than CML is filed to measurements again even
when it carries fewer final results than the report it corrects, and the superseded
version's values are archived. Flowsheets, graphs and decision support then show the
corrected values. Corrections received by a candidate build that skipped them are not
re-filed.

For these sources the report received last is the current one, because only CML reports
carry revision evidence. If such a source re-sends an older version after a newer one, the
older version's values are filed and the newer version's are archived. Only measurements
filed for the same patient are archived, so another patient's report that shares the
accession number is left alone.

### Consultations

The team consultation list no longer comes up empty when one patient on the page is
restricted for the viewer. That patient's requests are left out with a notice, paging
counts the rows that are shown, and a list that cannot be loaded says so
([#5775](https://github.com/carlos-emr/carlos/issues/5775)).

### Chart

- A chart module that refreshes itself after a form or other window is closed no longer
  lengthens its own reload address by one copy of the chart context on every refresh. The
  address, and the links the module prints, stay the same for the life of the chart window.
- Saving a chart note no longer changes the update time of every issue of the patient. An
  issue's update time moves again only when the issue itself changes, so the issue lists that
  show what changed since a given time, and the issues the REST API returns, no longer report
  every issue of the patient as changed by each note save.

### Security and access

- Managing eForm templates, shared assets and groups now requires `_admin.eform` write or
  `_admin` write. Clinical staff can still fill and save patient forms. Letter templates on
  clinic disk open without document scripts, and new and saved forms use the same browser
  policy. Review grants, templates and shared assets before granting library access after
  upgrading. [Upgrade audit](eform-library-privilege.md#6-upgrading) · [#6515](https://github.com/carlos-emr/carlos/issues/6515)

- Document popups check access to the stored document's patient or queue before
  showing it. Deleting requires document write access and a form submission.
- Creating and updating providers requires write access to `_admin` or
  `_admin.userAdmin`. Saving BC Billing Settings requires `_admin` write access.
  The Teleplan page opens with read access to `_billing` or `_admin.billing`.
  Operations that save or submit data require write access to either one, and Get
  Remittance requires write access to `_admin.billing`, as the import does. The
  configured `BILLING_SUPERUSER` is the only account that can change the Teleplan
  password. Eligibility lookups require `_billing` read access. Review custom roles
  that previously used read grants to save these settings.
- Providers with `_lab` write access can view and change their own lab forwarding
  rules. Accessing another provider's rules also requires `_admin` or
  `_admin.misc` write access. Updates to forwarding rules, provider preferences,
  program and staff management, demographic extensions and message restoration
  require a form submission.
- The note and issue history popup prints the patient name and the issue title as
  text. Markup stored in either was previously run in the reader's browser.
- The eForm version list prints each saved form's name and subject as text, the
  patient-independent eForm lists print the saving provider's name as text, and the
  document pages print stored document sub-classes, queue names and provider names as
  text. Markup stored in any of them was previously run in the reader's browser. The
  document information shown by the Document Browser and Browse Notes leaves a missing
  acknowledging provider's name or date, annotation or tickler message blank instead of
  printing `null` ([#3057](https://github.com/carlos-emr/carlos/issues/3057)).
- Hospital reports (HRM) follow the patient's own access rules. A provider who is
  locked out of a patient, or lacks `_demographic` or `_hrm` read for that patient,
  cannot list, open, print, download or change that patient's hospital reports from
  the chart, the HRM list, the inbox or as an attachment, and the inbox sidebar neither
  names that patient nor counts the report. Reports not yet matched to a patient are
  unaffected. Before upgrading, check custom roles: a role that holds `_hrm` but not
  `_demographic` read can no longer open patient-matched hospital reports. The seeded
  roles are not affected; only `doctor` holds `_hrm`, and it holds both.
- Changing your own password from Preferences applies the clinic's password policy on
  the server as well as in the browser. A password that does not meet it, or a new PIN
  shorter than `password_pin_min_length`, is refused with the form's message and
  nothing is saved.

### eForms and printing

- Saving an eForm with a drop-down left blank no longer selects every option that has
  no `value` attribute. A choice made from such a drop-down is restored when the form
  is reopened, printed or faxed, and a multiple-selection list keeps every chosen option.
- A clinic-authored eForm that puts the instance marker `${fdid}` in the value of a named
  field (a hidden input, a text or date box, or a text area) keeps the marker when a new
  form is saved, so the reopened form shows its own id again. The candidate saved such a
  field empty, because a new form posts it blank. A value typed into the field is still saved.
- Saving an eForm stores every value the browser submitted. The candidate found a form's
  fields by scanning its text while each value it wrote re-serialised the whole form, so
  the scan could step over fields and save them blank or unticked, with no error: fields
  that sit side by side after self-closing markup such as `<br />`, a field after one
  whose long default was replaced by a short value, and a field whose name contains `&`.
  Of the forms shipped under `release/`, the Ontario lab requisition was affected (its
  "Urine C&S" box and three hidden measurement fields). The form is now read once and
  written once. A field whose tag is written in capitals is always found, and a value
  no longer lands on an earlier element that only shares the field's name, such as a
  `<meta>` tag or an anchor. Forms saved earlier are not changed; the non-blank values
  submitted with them were also stored in `eform_values`. [#6988](https://github.com/carlos-emr/carlos/issues/6988)
- Printing, faxing or attaching a form, hospital report, message or letter no longer
  falls back to a plain-text copy because the page is deeply nested, has an element
  with very many attributes or contains a very large amount of escaped text. The print
  path now states its own XML limits instead of inheriting the JDK defaults; see
  [HTML to PDF rendering](html-pdf-rendering.md). A page that declares a DOCTYPE with an
  internal subset is refused.

### Stale forms and repeated submissions

- **Edit Appointment.** Saving a form that was opened before someone else changed or
  cancelled the appointment no longer puts the old values back. The save is refused
  with HTTP 409, a message that nothing from the form was stored and a link to reopen
  the appointment. Update, Update and Receipt, the status buttons, Cut, Delete, the
  group actions and the repeat-booking anchor are covered. A second click on a form
  whose first submission was saved ends as saved, on the repeat-booking page as well.
  On the Group Appointment page a second click on Add Group Appointment, Group Update,
  Group Cancel or Group Delete, a click while a slow save is still out, or a reload of the
  result ends on the first save's page and writes nothing again: the page carries a
  one-time submission token, so Group Update is no longer refused as another user's change
  and Add Group Appointment no longer books the ticked providers twice. A request that carries no
  `appointmentVersion` keeps the previous last-writer-wins behavior. Saving, cutting and
  deleting from the popup also apply a patient-specific denial of the appointment's
  patient (an `_appointment$N` restriction or a locked chart), as the REST API does.
- **Ticklers.** Editing a tickler, and Complete, Delete and Activate on the tickler
  lists, refuse a task someone else changed after the page was shown, name the refused
  tasks and still apply the rest. A deleted task can no longer be turned into a
  completed one from a stale list. Legacy ticklers stored without a patient can be
  completed and deleted again by users with the tickler right.
- **Messenger.** A compose page sends its message once, after a double click, a second
  click on a slow response or a reload. A sent page that is changed and sent again is
  shown back unsent with an explanation. A request without the page's submission token
  sends each time, as before.
- **Security Records.** Saving a login from Administration ▸ Security Records on a page
  opened before another administrator saved the same login no longer undoes that change
  (for example a forced password reset, an expiry, a lock or the MFA setting). The stale
  save is refused with HTTP 409, nothing in it is stored (a new password or PIN included),
  and the page offers to reopen the record as it is now. A second click on a form whose
  first save went through ends as saved, unless it carries a new password or PIN. Any save
  to the login after the page was opened counts as a change, including the user changing
  their own password and Reset MFA pressed on the same page; reopen the record to continue.
  A request without the form's `securityVersion` field saves as before.
- **Prescriptions.** When the reply to a save is lost and the prescription is edited and
  saved again, the answer is no longer "already saved". CARLOS says that the earlier
  version was saved and the changes were not (HTTP 409, code
  `RX_SAVED_EARLIER_VERSION`), and the page shows a standing notice with a button to
  reopen prescribing; nothing is written by the refused request. An unchanged repeat is
  still answered `RX_ALREADY_SAVED`, and the notice then also offers the saved
  prescription for printing. See [Rx recovery](rx/release-2026.08-recovery.md).

### Text that does not fit

- A Messenger subject longer than 128 characters, and a document description longer than
  255 (248 for a link, to which CARLOS adds " (link)"), is refused with a message instead of
  being cut short without notice. The typed text is kept where the page already kept it.
  Reply, Reply All and Forward shorten an over-long "Re:" or "Fwd:" subject in the compose
  box. Characters are counted as the database counts them, so an emoji is one character.
- The same applies to every other place a description is typed: the document viewer and
  inbox, filing an incoming document, and the HRM report viewer's Set Description refuse
  a description longer than 255 characters with a message, and nothing is saved.
- Descriptions CARLOS builds itself or receives through the API are shortened to 255
  characters at a character boundary instead of being cut by the database: annotated
  copies (which always keep " (annotated)"), eForm template documents, FHIR referral
  attachments, REST document uploads and consultation attachments (a file name used as
  the description keeps its extension), and OTN eConsult imports. API clients keep
  working, and the upload response shows the stored description.

### Audit trail

- A sign-in is recorded once, naming the facility the session was bound to. A provider
  who chooses among several facilities still has one entry for the sign-in and one
  for the choice.
- Booking, editing, cancelling, changing the status of and deleting an appointment
  are recorded under the appointment and its patient with the user and client
  address, including the Group Appt and Repeat actions. The deletion entry is now action
  `delete`, content `appointment`; it was action `Appointment.delete` with no content.
  Entries written before the upgrade are not rewritten, so a query over a period that
  spans the upgrade must match both forms.
  An edit made on the Edit Appointment popup is recorded once, as action
  `AppointmentManager.updateAppointment` (the entry an edit through the REST API also
  writes), and names a changed status. Adjust saved audit queries.
- Audit entries for allergies, prescriptions, drug reasons, reprints and chart notes
  no longer copy the allergen, drug, instructions, diagnostic code or note text into
  the audit log. They identify the record by id. Opening the chart on a new, unsaved
  note writes no entry.
- Recording, editing and deleting a prevention, entering and deleting a measurement,
  saving an Ontario invoice, opening a patient's Billing History and each run of the
  Demographic Report Tool are now audited.
- Each Query by Example run now writes one audit log entry (`read` /
  `query_by_example`) whatever its outcome: success, rejected, refused, unavailable, timed
  out, failed, disabled or history not saved. The entry names the user and records the
  query's SHA-256 hash, length, duration, row count and outcome, never the SQL or any
  result. The only record before was an INFO log line, which packaged installs (logging at
  WARN) never wrote.
- Viewing a document is recorded once, as `read`/`document` under the patient; the
  second entry with content `Document` is no longer written. An upload filed onto a
  chart is recorded under that patient.
- A refused attempt to open a locked patient's Master Record is recorded in that
  patient's audit trail as action `no right`. Such entries do not add the patient to
  the refused user's recent-patient lists.

### Packaging and database migrations

`release/2026.08` now contains `main` through 2026.09 snapshot 30. Four migrations that
had not been released were renumbered to follow the two that `main` published at the
same versions: `bc/V1.0.59.36__preserve_bc_history_amount`,
`common/V1.0.59.37__rx_favorite_groups`, `common/V1.0.59.38__rx_submission_receipts`
and `common/V1.0.59.39__rx_original_versions`. A database migrated by an unreleased
candidate build that applied them under their old numbers must be rebuilt from a
published release before upgrading. The package now depends on `carlos-ctl` 1.3.3,
which reads the format 3 OSCAR 19 schema manifest this release installs. The bundled
stock eForm asset list records the current `editControl2.js`.

Beta 11 adds `common/V1.0.59.63`, `on/V1.0.59.64` and `common/V1.0.59.65`, which widen
OSCAR lab and Ontario billing fields, and `common/V1.0.59.67`, which indexes scratch-pad
provider history. `V1.0.59.67` reached `release/2026.08` before the three widenings did.
Upgrades from a published release are unaffected, because `2026.08.0-beta10` stops at
`V1.0.59.62`. A database migrated by a `release/2026.08` snapshot build that already
applied `V1.0.59.67` refuses the three lower versions: `carlos-ctl db-migrate` and
`db-validate` fail and CARLOS does not start. Rebuild such a database from a published
release before upgrading, as for the renumbered migrations above. Do not enable
out-of-order migration for it.

Each library family now ships at one version (#5711). `httpclient5-cache` moves from 5.3.1
to 5.6.5, beside `httpclient5` 5.6.5, and `jackson-datatype-jsr310` from 2.17.1 to 2.22.4,
the version of the rest of Jackson. The text CDS import and export write is unchanged, and
a negative fractional duration now reads back exactly. The build fails when a family splits
again; see [dependency convergence](dependency-convergence.md). The jsr310 jar is part of
the CDS ruleset fingerprint, so finish or cancel CDS imports before upgrading, as for any
upgrade.

JDOM is no longer in the WAR (#5482, #7426). CARLOS reads and writes XML through its own
ordered tree, built on the JDK's SAX parser; see [the XML tree](xml-tree.md). Every XML text
CARLOS stores, displays, downloads or sends is unchanged byte for byte: flowsheets, report
templates, archived rows, exports and the OntarioMD request. A site-local JSP, eForm
scriptlet or plugin that imports `org.jdom2` no longer compiles or loads, so change it before
upgrading; the removed APIs are listed in the [Java API migration](upgrade-2026.08-java-api.md).
`db.ResultSetBuilder` is gone. The JDOM jar was part of the CDS ruleset fingerprint, so finish
or cancel CDS imports before upgrading, as for any upgrade. Server log lines about unreadable
XML now name `SAXParseException` or `IllegalArgumentException` instead of JDOM's exception
classes; log searches for `JDOMParseException` should look for `SAXParseException`. The
`org.jdom2.output.LineSeparator` system property no longer has an effect, and TrAX
`javax.xml.transform.disable-output-escaping` / `enable-output-escaping` processing
instructions are written verbatim and never disable XML escaping.

### Fixed in the promotion to `main`

These were found while promoting the release candidate to `main`.

Sign-in and accounts:

- **Staff signing in together are no longer told their account is locked.** Each sign-in
  takes one of `login_max_failed_times` attempt slots while its password is checked. A
  correct sign-in that found every slot held by sign-ins still being checked was refused
  as locked although nothing had failed; with the default `login_lock=false` the slots
  belong to everyone behind one clinic address. Such a sign-in now waits up to 10 seconds
  for a slot, then asks the user to try again without counting anything against the
  account. A `login_max_failed_times` of 0 or less again means the first failure locks.
- **The first MFA enrolment works after a password-hash upgrade.** A sign-in that upgraded
  a legacy password hash made the MFA setup in the same sign-in refuse the enrolment as a
  stale edit.
- **OAuth consent accepts a provider with a blank or unset status.** The consent page
  required status `1`, while sign-in admits any status but `0`, so such a provider could
  sign in but not approve an API client.

Privileges and administration:

- **A blank per-provider privilege row denies again.** Clearing every box on a provider's
  row of the privilege screen stores a blank privilege, which earlier releases treated as a
  revocation. The candidate ignored such rows, so the role's grant came back on upgrade.
  Within its priority tier a blank provider row now denies every right. It cannot lift a
  role's `o`.
- **Multisite installations keep an unrestricted administrator.** The seed data gives the
  `admin` role `_site_access_privacy`, and the shipped `carlos.properties` names `admin` as
  the multisite super-root role (`multioffice.admin.role.name`). With `multisites=on` the
  candidate treated every administrator as site-scoped: after upgrading nobody could assign
  `admin`, administer an administrator's login (their own included) or change a privilege
  row, and British Columbia Teleplan generation for All Providers was refused to everyone.
  A full administrator (`_admin` write) holding the configured super-root role is
  unrestricted again; site administrators use another role. See
  [delegated administration](delegated-administration-boundaries.md).
- **Delegated administrators can add a role to a login that already holds a higher one.**
  On the provider role page, Add was refused when the row's existing role was above what the
  delegate may manage, although Add does not change that role. Update and Delete still check it.
- **A role change and its audit entry are saved together.** Adding, changing or deleting a
  provider role writes its audit entry in the same transaction; if the entry cannot be
  written, the change is not saved.
- **The administration menus offer Appointment Types and Group Preference only to users who
  may open them**: `_admin.schedule` or `_admin` write, and `_admin` write.

Reports and dashboards:

- **Query by Example shows rows that name no patient.** The candidate dropped every row whose
  patient column was empty, zero or not a number, for every user and without notice, so
  appointments booked for no patient and unmatched outer-join rows disappeared even for an
  administrator. Such rows are shown unless the user has patient lockouts. Rows about patients
  the user may not open are still withheld, and the page now says how many. A refusal for a
  site- or team-scoped account or an account without `_demographic` read now says why,
  instead of blaming the reporting account's database grants, and is audited as denied.
- **Reports and dashboards keep patients who have no MRP for site- and team-scoped users.** A
  patient without a most responsible provider was left out of every scoped user's report and
  dashboard cohorts. Such a patient is kept again; a patient whose MRP is outside the user's
  scope is still left out. The Day Sheet lists every patient booked with a provider the user
  may see, whoever the patient's MRP is.
- **Dashboard drilldowns keep rows that name no patient**, such as an appointment booked for
  no patient, for users without patient restrictions.
- **A dashboard drilldown or export stopped by a report limit names the limit** and the
  `carlos.properties` setting that raises it, as the configured reports do, instead of a bare
  error page.

British Columbia billing:

- **The Teleplan submission page offers only what the user may do.** It listed every billing
  provider and All Providers, and offered Send and the MSP and HTML downloads for every
  batch, although anything outside the user's billing scope is refused. It now lists only the
  practitioners the user may generate for, offers All Providers only to a clinic-wide billing
  administrator, and shows Send and the downloads only for batches the user may read or send.
  Send itself refuses a batch with claims outside the user's scope.

Laboratory results:

- **Excelleris Ontario results keep filing through the clinic's PATHL7 mappings.** Until
  ExcellerisON had a lab type of its own, the measurement-mapping page saved every lab's codes
  as PATHL7. The candidate ignored those rows for Ontario reports, so local Excelleris codes
  mapped before the upgrade stopped reaching flowsheets. A local (non-LOINC) code now falls
  back to the clinic's own PATHL7 mapping when that mapping names one LOINC code.
- **A stored lab report that cannot be read shows a message** in the lab display and the inbox
  preview instead of an error page.

Documents and scratch pad:

- **Links saved before this release open again.** Add Link used to store a link as a small
  script, which the document viewer no longer runs. A saved link now opens the address the
  browser opened: the `http://` that the old Add Link put in front of every `https://`
  address is removed, and spaces and similar characters are encoded. A saved link whose
  address is still not a valid web address shows that address as text instead of a blank page.
- **A scratch pad over 64 KB saves again.** The candidate refused more than 65,535 bytes, the
  size of the column before migration `V1.0.59.27` made it `MEDIUMTEXT`. What limits a save now
  is the packaged web application firewall, which refuses a form post over 16,777,216 bytes. The
  text is encoded in that post: letters, digits and spaces count once, most punctuation three
  times, a line break or an accented letter six times, and Chinese or Japanese characters nine
  times. A scratch pad too large to save is not sent: the page says so and keeps the text.
  Before, the firewall's refusal was reported as a failed save, and autosave sent the text
  again every 30 seconds.

Packaging:

- **nginx starts after upgrading an installation whose rate limits were edited.** The new
  front-door site uses variables and connection zones that the candidate declared in
  `carlos-emr-limits.conf`. That file is a conffile, so an installation that had edited it kept
  its own copy on upgrade, `nginx -t` failed and nginx did not start after the next reboot. The
  declarations now live in new files, `conf.d/carlos-emr-site-http.conf`,
  `conf.d/carlos-emr-smart-http.conf` and `conf.d/carlos-emr-mobile-http.conf`, that are always
  installed with the site.
- **nginx also starts after upgrading from a release before 2026.08.0-beta10 with an edited
  limits file.** A `carlos-emr-limits.conf` kept from 2026.08.0-beta9 or earlier does not declare
  `carlos_wsrest`, `carlos_wsrevoke`, `carlos_wssoap` or `carlos_wssoap_conn`, and older alphas
  lack more, so `nginx -t` failed in the same way. Configure now declares each zone the site
  uses that no loaded file declares, with this release's default, in
  `conf.d/carlos-emr-limits-missing.conf`, which it rewrites at every configure and names in its
  output. Zones the operator declares are left out, including one in a file the scan does not
  read, once `nginx -t` reports it declared twice. A deleted limits file is not replaced, since
  it also declares the upstream; configure prints the command that restores it.

## Corrections from the review of the rewritten parts

The parts that were rewritten for 2026.08 were reviewed against their specifications and the behaviour of the
earlier version ([#7483](https://github.com/carlos-emr/carlos/issues/7483)). These corrections matter most in daily
work. [The full list](release-2026.08-review-corrections.md) has every correction that a user can notice.

- **Labs and Inbox.** Results with several abnormal flags are marked abnormal again. Results and comments in several
  lines are shown in full, and text reports show in the preview and in print. A file that cannot be read under the
  chosen lab type is refused instead of being filed as an empty report. The classic inbox lists every result.
- **Hospital reports.** A new version goes unsigned to everyone who held an earlier one, and the record of who signed
  the original stays. Only the newest version is listed. CARLOS names each report that it could not fetch or read.
- **Chart.** Charts that hold a group note load again. When a colleague changed a note while you had unsaved text for
  it, the chart opens on the newest version with your text beside it.
- **Forms.** Marks on printed Rourke 2017 and 2020 records stand beside the item they belong to. The printed BC
  Antenatal Record 2020 no longer cuts long entries. Flowsheets name the finding again, so a Yes is no longer read as a
  completed check.
- **eForms and letters.** Forms signed in OSCAR 19 show their signature. Boxes that share a name, and boxes that were
  cleared, are saved as you left them. A PDF is held back when a signature or a picture would be missing in it.
- **Email and fax.** Email to a patient who refused email is blocked. CARLOS says when a delivery is unconfirmed instead
  of calling the message not sent.
- **Patient record.** Saving no longer replaces or erases values that the form does not show or that are not in its lists.
- **Billing.** BC private statements print each unpaid bill once. BC claims keep apostrophes and accented names readable.
  Ontario claims that the ministry would refuse are left out of the file and named on the report.
- **Ontario services.** OLIS reports go only into the chart of their own patient. eReferral messages reach the patient
  and the referral they name, and the packaged firewall accepts them. eConsult opens with the patient of its window.
- **ONE ID and connected applications.** A ONE ID session follows the normal inactivity limit. Users can link their own
  ONE ID with the confirmation of a second person. A connected application gets only the records its user may open.
- **Reports.** Cancer screening, vaccine and preventive care bonus reports count correctly after their templates are
  imported again.

## Upgrade notes

### After the corrections from the review

Before the upgrade:

- **HTTPS host names.** The packaged server closes the connection when a browser asks for a host name it does not know.
  List every further name in use in `/etc/carlos-emr/nginx/https-names.conf`, for example
  `server_name emr.clinic.example;`. Access by IP address still works.
- **Encryption key and settings file.** CARLOS does not start when the encryption key is missing although encrypted data
  is stored, or when `carlos.properties` in the home folder exists but cannot be read. See
  [startup encryption key](startup-encryption-key.md).
- **Pre-release Ontario databases (`V1.0.59.86`).** `on/V1.0.59.86` was updated in place to convert a MyISAM `security`
  table to InnoDB before adding foreign keys. Published beta databases are unaffected, but any pre-release development
  or staging database that already applied the earlier unpublished `V1.0.59.86` must be rebuilt before migrating.
- **Pre-release Ontario and BC databases (`V1.0.59.120`).** The unpublished CDL migration now skips invalid leap
  days when looking for a report date. Rebuild development or staging databases that ran the earlier version of
  `common/V1.0.59.120` before migrating, as its Flyway checksum has changed. Published beta databases are unaffected.

After the upgrade, every clinic:

- **Excelleris BC (PATHL7).** Review older reports with the inbox filter set to show all results. If the only
  result in an order had no test code and was abnormal, CARLOS may have stored the report without an abnormal
  flag. Opening the report now shows that result, but the upgrade leaves the stored inbox flag unchanged.
  Filtering for abnormal reports alone can still hide these reports.
- **Alpha and CDL collection times.** New uploads convert times with an explicit UTC offset to the server's
  time zone. Previously stored times and dates recovered by the CDL migration (`V1.0.59.120`) can still reflect
  the laboratory's local clock. Check the original message when comparing results across the upgrade.
- **Stored times.** Specialist appointments, and visits booked by other programs, may be stored one hour early. The
  upgrade does not correct them. Run the queries in [Stored times of day](stored-times-of-day.md) and compare the records
  with the specialist's confirmation.
- **Review saved dashboard indicators.** The upgrade leaves imported copies unchanged. Before using Ontario
  screening or immunization bonus counts, check the reporting windows and diagnosis exclusions in your local
  templates. For childhood immunization, also check that the drill-down shows the latest bill's code.
  Use dashboard administration to import and select any clinic-approved replacements.
- **College Type.** Choose the College Type in each physician's provider record. Without it, letters no longer print
  "MD". See [Rich Text Letter](rich-text-letter-eform.md).
- **eForms.** Generate forms made with "Strict User Signatures" again. For the Ontario lab requisition, reload
  `release/ontarioLab.sql`. For the Rourke eForm, reload `legacy-eforms/RourkeEform.sql` of
  [carlos-forms-rourke](https://github.com/carlos-emr/carlos-forms-rourke) once, including for clinics that previously used the national loader.
- **Automatic eForm follow-ups.** The visual editor now marks the attachments it creates for follow-up reminders.
  Earlier attachments do not distinguish automatic reminders from manual ones. The first resave of an older form may create
  another reminder for the same order. Check for an existing follow-up before acting on both.
- **Rourke 2017 and 2020 prints.** Earlier prints could place a few answers off their circle or omit them. Reprint a
  Rourke 2017 or 2020 record if the clinic relies on an earlier printout.
- **eForm report tables.** Remove a table of the eForm report tool and add it again to get a column for each long field
  name.
- **Report by Template.** Templates whose queries lost text around HTML tags still hold the full SQL in their stored XML,
  and titles or descriptions displaying `&quot;` clear after being saved once more. Open and re-save affected templates.
- **Spoken languages.** Patients whose record held the garbled Norwegian entry ("Bokmål, Norwegian") display properly
  right away and update on their next save. Unlisted spoken languages that were erased by an earlier save are not
  restored automatically.
- **Removed pages and settings.** The Purge Audit Log page (along with `log.purge.*`) and the unused Tickler email option
  (`tickler_email_*`) have been removed. Remove any local references to them; an OSCAR 19 import reports them as dropped.
- **CDM Indicators flowsheet.** A "Yes" entered under the earlier label "Screened" may have meant "screened, negative".
  It now reads "Depressed: Yes". Check such entries.
- **Custom flowsheets.** Make a copy again that was filled by hand while copying a template did not work. Press Revert on
  an item that was saved with a wrong rule.
- **Periodic Health Visit flowsheet.** Adacel, Boostrix and shingles vaccines that were entered from this sheet are
  stored as the children's vaccine (DTaP) or as chickenpox vaccine (Var, VZ). The sheet no longer lists them and says
  that Preventions has no entry. Look in Preventions before you give a dose. To correct a record, enter the dose again
  under Tdap, RZV (Shingrix) or LZV (Zostavax) with its original date and lot, then delete the wrong record. Some adults
  did have chickenpox vaccine, so look at each record. A clinic's own copy of this flowsheet keeps the earlier lines and
  goes on storing doses under the wrong type until the copy is made again.
- **ICBC claims (BC).** ICBC claims that were corrected or resubmitted in an earlier version were set aside and never
  sent. In Billing, Bill Status, choose Not Submitted, all practitioners and no dates, and leave every bill type ticked:
  these claims are marked UNSENT. CARLOS does not send them by itself, because one can have been paid meanwhile. Check
  each one. For a claim over 90 days old choose a submission code in Adjust Bill, then resubmit it.
- **Health numbers.** When two charts hold the same health number, correct one of them. Until then the Master Record is
  not saved.
- **Episodes.** Roles without chart rights, such as receptionist, no longer see or save episodes.
- **Firewall log.** Remove old copies of `/var/log/carlos-emr/modsec/modsec_audit.log`. They can hold a password that the
  firewall refused by mistake. Change such a password.
- **Password history.** A value of `password.pastPasswordsToNotUse` that is not a number switches the rule off.

Ontario:

- **ONE ID.** Give the right `_admin.oneid.recovery` to at least two people. A clinic that already activated a profile
  checks the corrected issuer, then saves, validates and activates it. When `oneid.gateway.allowedOrigins` is set in the
  server file, add `https://provider.ontariohealth.ca` and the address of the context service.
- **SMART applications.** Enter the FHIR R4 Base URL in the eReferral and SMART settings. Without it every application is
  refused. Then press the button that creates the signing key.
- **eReferral and eConsult.** Enter the credential of the messaging partner, and a CMS entry under Subscribed Gateway
  Products.
- **OLIS.** Upload the Test Request Nomenclature. Complete the licence type of the providers listed on the OLIS settings
  page. OLIS FHIR results now file under their collection date rather than the import date; measurements already imported
  earlier keep their recorded date and are not rewritten automatically.
- **Hospital reports.** Two active providers with one licence number leave a report unassigned: correct the records.
  Press Retry Skipped Files once. Mark reports as independent again that were marked before the upgrade.

British Columbia:

- **Area code.** Clear `phoneprefix = 905-` in `/etc/carlos-emr/carlos.properties`, or enter the clinic's own area code.
- **Billing debits.** Compare debits of 1,000 dollars or more that were entered with cents. Their cents were cut and
  cannot be restored automatically.

Before a return to an older version, note the mail password. It is now stored encrypted and has to be entered again there.

### Startup configuration and mandatory modern chart

Every deployment must load a durable external `carlos.properties`. Classpath-only
configuration is refused even if `encryption.util.secret.key` is valid. Startup
persists `AbandonOldChart=true` to the loaded external file when absent/false;
read-only deployments must provision that setting and a valid key beforehand.
Missing keys are generated only into writable external configuration. Packaged
Debian installs and the devcontainer already select external files; manual,
demo and CI WAR installs must select one, for example with
`-Dcarlos_override_properties=/absolute/path/to/carlos.properties`.

Modern chart notes and CPP changes no longer update historical `eChart` rows.
Query by Example and custom reports reading those rows see historical data,
not subsequent chart changes. Messenger encounter attachments are labelled
**Historical encounter** snapshots, consultation/form prefills use CPP, and
legacy encounter-editor writes return HTTP 410. Historical chart print access
remains read-only and patient-scoped.
Messenger's Attach Patient window also offers **All current chart notes and CPP**:
every current note and the CPP from the modern chart, as the chart prints them,
without locked notes. Preview is audited like the chart print, and so is attaching.

Keep the same external file, `AbandonOldChart=true` and the original encryption
key on rollback. Restoring an older false/absent flag while retaining modern-only
writes risks presenting stale historical charts. Generating a replacement key
cannot decrypt existing encrypted data. See [startup encryption keys](startup-encryption-key.md)
and [modern chart cutover and rollback](modern-chart-cutover.md).

### JDBC and packaged installation

The JDBC pool now uses HikariCP through `CarlosDataSource`. The pool leaves a
borrowed connection with its owner even during long gaps between SQL calls.
This protects open transactions and advisory locks. If all connections are
busy, a new request waits up to `db_max_wait` milliseconds for a slot.
Request and worker cleanup still release legacy JDBC resources, and Report by
Template still enforces `report_by_template.timeout_seconds`.

**Pool limits on upgrade.** The web pool applies these limits in memory when
it initializes. It logs a warning when it adjusts a value. A zero wait used
to fail immediately when the pool was full. It now allows up to 20 seconds.

| Setting | Legacy value | New limit |
| --- | --- | --- |
| `db_max_active` | Zero or negative (including unlimited) | 32 connections |
| `db_max_wait` | Zero (immediate) or negative (unlimited) | 20,000 ms |
| `db_max_wait` | 1–249 ms | 250 ms |

Positive pool sizes and waits of at least 250 ms are unchanged. Check the
combined capacity across application instances and dedicated connections.
Set explicit limits if the defaults exceed database capacity or the request
budget. Allow for cold startup and driver validation in that wait. A very
short wait can expire before the first physical connection opens. Restart
the service after changing settings.

The pool also bounds MariaDB login and the initial server greeting so one
stalled login cannot block all replacement connections. The effective
`connectTimeout` is at most the checkout wait and Hikari's login timeout.
Shorter positive driver limits still apply. This leaves `socketTimeout` for
queries unchanged.

Pooled MariaDB connections enforce `forceTransactionEnd=true` so the driver
sends a rollback even when a streaming result still has unread rows. This
prevents the pool from committing pending writes when it restores auto-commit.
Ending a manual transaction can cost an extra round trip if it had no work.

**Rollback.** The package preserves pool settings and their precedence in
`carlos.properties` and legacy home overrides. Read-only deployments need no
pool configuration writes. A previous DBCP version will use the original
values. Keep `AbandonOldChart=true` and the existing encryption key. Check
active and retained CDS jobs for compatibility before switching versions.

**Site configuration.** The pool ignores `db_remove_abandoned`,
`db_remove_abandoned_timeout`, `db_log_abandoned`, `db_max_idle` and
`db_validationQuery`. Debian upgrades leave those overrides in place. You can
remove them after the rollback window. The new `db_min_idle` (default 0) sets
the minimum number of idle connections. A busy pool can retain up to
`db_max_active` idle connections. HikariCP validates connections using JDBC.
On return, CARLOS checks an autocommit connection if at least 500 ms have
passed since it was opened or last validated. This detects idle sessions that
expired during a long lease or a series of checkouts without SQL. Set
`db_test_on_borrow=true` to check every checkout instead.

**Capacity and monitoring.** Budget one `db_max_active` per web instance,
four slots per active CDS CLI process, and separate capacity for dedicated
lock sessions, reporting connections, other clients and database administration.
Compare that total with MariaDB's `max_connections` before rollout. Read
`getNumActive()`, `getNumIdle()` and `getNumWaiters()` on the Spring
`dataSource` bean for current demand. `getCheckoutTimeoutCount()` counts
acquisition and validation timeouts that reach callers. An immediate transient
driver failure during a validation ping leaves this counter unchanged.
`getDiscardFailureCount()` includes failed attempts that recover on retry.
Both counters start at zero when Spring creates the bean. Check changes in these
counters alongside request latency and database load. No pool tuning MBean
or new HTTP endpoint is exposed.

**Leak warnings.** The web pool logs a possible leak after a checkout lasts
`db_leak_detection_threshold_ms` milliseconds (default 60000, 0 disables
warnings). A long report may trigger a warning and still finish normally.
If warnings persist and callers time out, check the allocation stack and fix
the missing close. A leak can occupy a slot until cleanup or pool shutdown.

**Custom Java and JSP code.** Rebuild extensions that use
`OscarTrackingBasicDataSource`, its public `debugMap` field or Commons DBCP.
Use `javax.sql.DataSource` for JDBC access. `CarlosDataSource` provides
`isConnectionTracked(connection)` for membership and `trackedConnectionCount()`
for the current count. For a diagnostic snapshot with acquisition traces, enable
`db_capture_acquisition_traces=true` before calling `logDebugMapToError()`.
Code that used `synchronized (debugMap)` for its own shared state must use its own lock.

MariaDB Connector/J 3.5.11 replaces MySQL Connector/J. The compatibility adapter
accepts legacy driver names and MySQL-style URLs, including those still produced
by the pinned `carlos-ctl` 1.3.1 for **new** packaged installs. WAR/devcontainer
defaults use the native MariaDB driver and URL. In MySQL-style configuration,
Connector/J's `yes`/`no` values for Boolean options keep working; native
`jdbc:mariadb:` URLs follow MariaDB's own Boolean values. Configuration that requests
non-UTF-8 `characterEncoding`, non-utf8mb4 `connectionCollation`, DNS SRV (`dnsSrv`),
or explicit FIPS/JSSE provider selection is refused rather than silently ignored.
Review overrides and TLS requirements against the
[MariaDB connector migration guide](mariadb-connector-migration.md) before upgrade.

The debconf `carlos-emr/stop-port-conflicts` default is now **false**.
Non-interactive installs leave competing services running unless explicitly
preseeded true, so a port conflict leaves the installation **NOT ready**.
Interactive configuration asks again whenever it finds a conflict. Free the
ports and run `sudo carlos-ctl finish-install`; see [installation](install-deb.md).

A `/etc/carlos-emr/carlos.properties` that is a link to a managed file (configuration
management, a shared volume) stays a link through the configure and the boot-time
provisioner. `carlos-ctl` (through 1.5.1) writes each setting by replacing the file with a
new one that keeps only its owner, group and mode, which turned the link into a regular file
that later edits of the managed file never reached. The package now runs the `carlos-ctl`
commands it calls that write settings through `carlos-emr-properties-keeper`: `init-config`
and `db-users` in the configure (the `db-users` of the `carlos-emr-drugref` package's configure
too), and `finish-install --boot` in `carlos-emr-provision.service`.
The keeper records what `carlos.properties` was, writes the new settings into that original
file in place, and puts it back, so a link stays a link and a regular file keeps its inode,
other hard links, ACLs and extended attributes. The file takes the mode and owner `carlos-ctl`
set, so `init-config` still repairs a `carlos.properties` whose permissions drifted, including a
managed link's target (`0640 root:carlos`). Where that mode or owner is refused (a mount that
rejects `chmod`), nothing is copied: `carlos.properties` stays the file `carlos-ctl` wrote and
a warning says so (for a link, how to restore it). If the command or the keeper is stopped
part-way, the next configure or boot finishes the job. If the managed file (or another hard
link) is changed while `carlos-ctl` runs, nothing is overwritten: `carlos.properties` stays a
regular file with the settings `carlos-ctl` wrote, a warning names both files and the command
that restores the link, and for a regular file the original is kept as
`carlos.properties.keeper-conflict` (`carlos.properties.keeper-conflict-2`, and so on, while an
earlier one is still there, so an unmerged one is never replaced). The one-time chart access
defaults are appended in place to `carlos.properties`, or to the file its link names, so that file
keeps its inode too. A `carlos-ctl init-config` or `carlos-ctl db-users` you
run yourself, or another `carlos-ctl` command that runs them, still replaces the file: run it
as `sudo /usr/lib/carlos-emr/carlos-emr-properties-keeper -- carlos-ctl <command>` to keep the
link.

### XML, SOAP and PDF consumers

The JAXB/provider migration changes XML serialization and generated WSDL/XSD
contracts. #5722 restores declared date-times for cleared calendars, present
empty map containers, valid anonymous map schemas and the beta6 REST appointment
sequence. Numeric versus literal character protocols and the beta6 Glassfish
drug sequence versus the published Prescription WSDL still need supported-client
or version/migration decisions (#5721); they must not be treated as accepted
compatibility. Namespace declarations and lexical forms may also differ.
Stored XML is now written with `standalone="no"`. Validate clients against their
actual previous provider and the birthday change above; see
[release verification](testing/release-2026.08-verification.md).

Xerces is no longer bundled: `org.apache.xerces.*`, `org.apache.xml.serialize.*`,
`org.apache.html.dom.*` and `org.apache.wml.*` imports in local customizations
need migration. Default JAXP discovery uses the JDK `java.xml` provider and its
JDK 25 limits; see [XML provider policy](cds-xml-providers.md).

The old OpenPDF `com.lowagie.*` API is removed; migrate custom PDF code to
`org.openpdf.*`. Jasper-generated PDFs now use a PDF 2.0 header. Rehearse local
printer, fax and PDF-tool workflows, especially if they depended on PDF 1.x.
See [Jasper/OpenPDF migration](jasperreports-openpdf3.md).

### Reports, charts and local customizations

- BC CSV exports use ungrouped decimal money (for example `1234.50`) and
  `dd-MMM-yy` dates. Update downstream parsers that assumed localized values.
- Dx Research XLSX exports use string cells. Report by Template and Clinical
  Reports **Export to XLS** now download OOXML `oscarReport.xlsx` rather than
  BIFF8 `oscarReport.xls`. Adjust filename, media-type and cell-type assumptions.
  The Jasper CSV/XLS exporters and `OscarDocumentCreator.CSV`/`EXCEL` modes are
  removed; use the dedicated [spreadsheet exporters](spreadsheet-exports.md).
- Measurement-chart images require the render-browser service and return 503
  when rendering is unavailable. Check that service in standalone deployments.
  Restored upstream Chart.js defaults also show gridlines on Dashboard, Growth
  Chart and Health Tracker charts.
- Graphs use a third render browser of their own, so the packaged render-browser
  unit's memory ceiling rises by one browser's peak, 300 MiB (`MemoryHigh=1324M`,
  `MemoryMax=1836M`). Raise any local override of those limits to match.
- displaytag, JFreeChart, production POI and Selenium are removed from the WAR.
  `/taglibs.jsp` no longer declares `display` or `display-el` prefixes.
  Table paging/sorting is client-side, so old displaytag `d-…-p/s/o` bookmarks
  no longer select a page or ordering. Migrate local JSPs, plugins and reports
  before deployment; restoring removed jars alone is not a supported migration.
- CARLOS no longer bundles the breast, cervical and colorectal screening templates or the five Ontario
  screening and immunization bonus templates. The optional Doctors of BC, BC billing and panel dashboard
  SQL loaders have also been removed. Clinics can still import their own indicator XML.

The [Java API migration guide](upgrade-2026.08-java-api.md) lists the original
29 changed types plus subsequent removals, replacements and behavior contracts.
It also covers object diagnostics/equality, audit text and JavaScript encoding.

### HTTP responses, permissions and validation

- REST demographic and pharmacy lists reject negative offsets or limits, and
  limits above 500 patients or 5000 pharmacies, with HTTP 400. Clients that used
  `limit=-1` or `offset=-1` must send a supported page size and a nonnegative
  offset instead. See the [REST list contract](api-collections-index.md#rest-list-pagination-and-demographic-validation).
- REST demographic creation and update reject over-length values in fields
  checked by `Demographic.validateFieldLengths()` with HTTP 400 and a `text/plain`
  body naming the fields and limits. Checked fields include names, pronouns,
  gender, title, addresses and contact details. JSON/XML clients
  must handle this plain-text error response; submitted patient values are not
  included.
- Email-resolution requests distinguish invalid input (400), missing records
  (404) and conflicting identity (409). Manage Emails requires `_email` READ
  for viewing and WRITE for mutations; update custom role assignments.
- Dashboard tickler dates/times are parsed strictly. Demographic add/edit share
  text limits, and merges refuse missing patient records.
- Patient merge/unmerge is transactional, locks participant rows in stable
  order and rolls back links and audits together. The REST unmerge DAO's
  reversed parent/child bindings are corrected.
- Document additional-review actions derive the reviewer from the authenticated
  session and preserve the first reviewer/time; forged hidden reviewer fields
  no longer select an actor.
- Both clinical risk calculators refuse HDL greater than or equal to total
  cholesterol and clear stale results until inputs are corrected.
- `FormBCAR2020Text` now maps to the shipped `TEXT` column instead of generated
  `VARCHAR(255)`, preserving long form text in generated schemas.

The last four items include production corrections delivered in `8e70d7a8`
(#5701), despite that commit's `test(release)` title. The
[verification guide](testing/release-2026.08-verification.md) separates implemented
regressions from installed, vendor and client qualification still required.

### Privileges, reports and documents to review

- Privilege rows are evaluated per security object in a fixed order. Before upgrading, look
  for rows whose meaning changed:
  `SELECT * FROM secObjPrivilege WHERE priority < 0 OR (roleUserGroup = '_all' AND objectName NOT LIKE '%$%') OR privilege REGEXP '[rwud]{2}';`
  - A privilege saved as several letters (`ru`, `rw`, `ruw`, `rd`; the provider privilege
    screen saves ticked boxes this way) grants each right its letters name. Earlier releases
    read `ru`, `uw` and `ruw` as their first letter alone and granted nothing for other
    combinations such as `rw` or `rd`.
  - An `_all` row of `|or|` limits every user to read on its object, and an `_all` row of `o`
    denies everyone. Merged charts use such rows on `_eChart$N`.
  - A negative priority counts as priority 0.
- Pages that depended on a role now require that exact role name, in any letter case: the
  Ontario Billing Report Centre's switch to the new report page (`admin` or `doctor`), Program
  Management listing every program and the waiting list's Create List link (`admin`), and the
  `er_clerk` and `Vaccine Provider` start pages. Earlier releases accepted any role containing
  the name, so `doctor2`, `locum doctor`, `admin2` and `er_clerk2` no longer qualify.
- A privilege check made for patient `0`, `-1`, `null` or a number with leading zeros is
  refused. Earlier releases treated it as a check with no patient, so a local page or link that
  passes such a value instead of leaving the patient out is now refused.
- Query by Example requires `_admin` or `_admin.reporting` read; `_report` no longer opens it.
  See [Query by Example](query-by-example-least-privilege.md). Generating the Age-Sex report
  requires `_report` or `_admin.reporting` write. Opening the new-flowsheet editor requires
  `_admin` or `_admin.flowsheet` write. Appointment Types requires `_admin.schedule` or `_admin`
  write, and Group Preference `_admin` write.
- Changing your own password or PIN ends your other sessions and deletes your SOAP tokens and
  OAuth grants: API clients authorized with that account must be authorized again. REST calls
  are refused with HTTP 401 while every login of the authorizing provider is expired or awaiting
  a forced password reset. See [account access revocation](account-access-revocation.md).
- Configured form reports accept only `demographic` and the tables of registered encounter
  forms. A schema-qualified or other table name in a report configuration is refused.
- Dashboards query through the read-only `carlos_report` account, and fail when it is not
  configured. A dashboard query stops at `configured_report.timeout_seconds` (30 seconds) and
  `configured_report.max_rows` (10,000 rows); see [report limits](#report-limits-are-settings).
- The disease registry offers its Excel download only when the list fits
  `configured_report.max_csv_mb` (5 MB by default; narrow the criteria or raise the setting),
  and the download expires 30 minutes after the list was shown (HTTP 410).
- The Rourke 2009 download route returns HTTP 409 for exports made before the upgrade.
  An authorized operator can regenerate a file from the current chart using the legacy
  route. Check the records and recipient again. A regenerated file can differ from the
  original disclosure. The [package XML review](https://github.com/carlos-emr/carlos-forms-rourke/pull/3)
  remains open. Keep the existing route and its access controls until the comparison
  and clinic release requirements of [#7672](https://github.com/carlos-emr/carlos/issues/7672)
  are met.
- Stored HTML documents open in a sandboxed viewer that runs no script. SVG, XML, XSL, MHTML,
  email (`message/rfc822`) and JavaScript documents download as files instead of opening.
- An ExcellerisON upload must be an `HL7Messages` file of one or more non-empty `Message`
  elements, each an ORU^R01 report with one patient and at least one order. Otherwise the whole
  upload is refused, and the reply names the message that could not be imported.

## REST and SOAP hardening (candidate)

Schedule date path parameters now require a complete valid `yyyy-MM-dd` value.
Invalid days/months, trailing characters and date-time strings return HTTP 400
instead of silently selecting another day. The documented `today` day selector
continues to work. Missing appointment IDs return 400; nonexistent appointments
and search configurations return 404 rather than server errors.

REST prevention responses now carry the stored refusal/ineligibility, deletion
and never flags and original creation/update dates. Clients must use these flags
when interpreting immunization records; a refused or ineligible record is not a
completed immunization. Response field names and types are retained.

Optional measurement SOAP date elements accept empty/whitespace text as null.
Nonempty malformed dates remain errors, and the published date-time schema is
unchanged. Active demographic lists use unique patient identifier ordering;
this makes unchanged-table paging deterministic and does not create a snapshot
across concurrent changes.

The complete candidate acceptance and outstanding work is recorded in
`docs/rest-soap-release-hardening-ledger.md`; these corrections alone do not
establish full API or release qualification.

REST uncaught access, directive, validation/conversion and internal exceptions now
return structured JSON errors with `code`, a generic `message`, an optional safe
`details` object and a UTC `timestamp`. Clients should use status and code for
handling errors; raw exception text is not a public contract. Existing explicit
HTTP responses and domain/OAuth-specific mappings retain their statuses and
headers. Successful response representations and the OAuth token exchange
format are unchanged.

Patient-list rows and totals now respect patient-specific read restrictions.
Pagination applies to the permitted active-patient set. SOAP incremental
patient exports omit restricted records; explicit bulk ID reads are refused
before fetching records if any requested patient is denied.

Explicit XML profiles preserve historical MOXy date-only birthdays and Glassfish
numeric characters without guessing from ambiguous values. See
[XML compatibility profiles](rest-soap-xml-profiles.md) for request headers,
response verification and deployment/rollback requirements. Malformed XML
binding values now fail explicitly instead of silently becoming null.

Merge/unmerge now enforce manager-level write permissions for every participant
before locking or writing, and stamp actor/date metadata. Unmerge changes only
current links and returns HTTP 409 when any requested pair has no current link;
repeated requests do not fabricate new unmerge audit events. The historical
lookup method remains available for consumers that need merge history.

Appointment callers can explicitly choose guarded writes or legacy echo-client
compatibility without changing existing token-aware behavior. See
[appointment API write modes](appointment-api-write-modes.md). Unknown modes
fail before mutation, and legacy writes no longer emit a WARN on every request.

OAuth XML configuration factories now parse well-formed XML and reject malformed,
DTD-bearing or ambiguous duplicate/nested fields. Both public configuration APIs
and their distinct roles remain; see [OAuth configuration contracts](oauth-configuration-contracts.md).

SOAP login tokens are now random credentials stored as hashes, with bounded
expiry and an authenticated revocation operation. Existing numeric deterministic
tokens must be discarded at coordinated client/server cutover; password login
and published response schemas remain. See [SOAP token lifecycle](soap-token-lifecycle.md)
for configuration, refresh, multi-node deployment, revocation and recovery gates.

Prescribing rejects any medication whose patient differs from the prescription
patient before creating the header or drugs, including new medications without
a stored source row. Access to both charts does not make a mixed-patient batch
valid.

OAuth JSON date properties now use declared calendar/clock semantics even on the epoch day or at non-midnight times. The session numeric contract remains. Clients requiring historical inference can select the explicit profile in [REST JSON date contracts](rest-json-dates.md). Review the [required production integration configuration](production-integration-overrides.md) before enabling integrations. The [allergy identity decision](allergy-api-identity-decision.md) records the release contract limitation without changing published response shapes.

`DrugTransfer` JSON members remain alphabetical on both REST surfaces. `AppointmentExtTo` retains its restored explicit order. Integrations comparing JSON text should follow the [JSON property-order notice](rest-json-order-notice.md).

Demographic name/attribute SOAP searches and REST search pages/totals now respect per-patient read restrictions. Offsets count permitted patients, and blocked raw pages do not terminate an authorized search. Name/attribute request sizes are retained while internal scans use bounded batches.

Measurement write (`POST /ws/services/measurements/{demographicNo}/new`) and correction (`PUT /ws/services/measurements/{demographicNo}`, `POST /ws/services/measurements/{demographicNo}/{measurementId}/correct`) routes enforce strict JSON parsing (rejecting unknown or duplicate fields and trailing tokens) with a 512 KiB request size cap, verify provider identity before patient lookup, retain UTC offsets for repeated autumn DST local times without blocking clinician corrections, and record a distinct retry audit action (`MeasurementManager.addMeasurementUnlessStored.existing`) when a provider replays a dated write. OAuth 1.0a token exchange binds request and access tokens to the authenticated consumer key and reports scope refusals with `insufficient_scope`.

During a rolling upgrade, route measurement writes, corrections and retries to
upgraded nodes together. Older nodes can misinterpret repeated local times.
Corrections retain the original reading’s `carlos.obsOffset` and `carlos.entryOffset`
in `measurementsExt` under `MeasurementsDeleted.originalId` so a retry can identify
the archived instant. The replacement stores its own offsets under its new ID.

The SOAP measurement feed publishes complete entry seconds. Poll from the
last returned timestamp, including after an empty page. A poll waits for
in-flight REST entries before opening its read snapshot. Keep application
clocks synchronized across nodes.
