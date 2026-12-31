# HRM mutation deployment and validation

The HRM viewer and the addresses `/hospitalReportManager/Modify…` (`HrmReportModifyController`, one address for
each change) are one versioned application contract.
Deploy the WAR's Java classes, JSPs and JavaScript together. They accept POST and
return `application/json` with `success`, `message`, and, for sign-off, `clearedCount`.
The latter counts committed routing-row transitions. Inboxhub counts distinct HRM documents,
so a positive transition removes one HRM from its badge even when duplicate routing rows exist.
Revoking reloads authoritative totals and carries the category selection, active type badge,
acknowledgement toggle and Rapid Review state through that request. The page validates and
restores this display state before fetching the new results.

## Patient access

The module right (`_hrm`) lets a provider work with hospital reports; it does not decide for one
patient. A report filed to a patient is refused whenever that patient's chart would be: a
demographic or chart lock (`_demographic$N` or `_eChart$N` with no rights), no `_demographic` read
for the patient, or no `_hrm` read for the patient. `HRMReportAccess` is the one place that
decision is written, and every HRM route asks it before a report row, file or patient is read:

| Route or reader | When the patient is refused |
|---|---|
| `hospitalReportManager/Display` (and `displayHRMReport.jsp` itself, which the inbox includes) | 403 security page; inside the inbox, one line of text in place of the report |
| `hospitalReportManager/ViewDocList`, `PrintHRMReport`, `HRMDownloadFile` | 403 security page; a print request naming several reports is refused whole |
| `hospitalReportManager/Modify…` | 403 with a JSON failure body; nothing is written. This includes `ModifyRemoveDemographic`, which would otherwise unlink the patient and leave the report readable |
| `hospitalReportManager/hrm` (the report list) and `hrmSaveCategory` | The row is left out of the page (the totals still count it); the category is not changed |
| `HRMUtil.listHRMDocuments` (attachment pickers), `listHRMDocumentsWithUnreadable` (chart HRM panels, `ViewDocList`), `getHRMDocumentById`, `renderHRM`, `HRMPDFCreator` | An empty list, or `SecurityException` |
| `HRMResultsData` (the provider inbox feed) | The row is left out. The inbox never required `_hrm` to list a routed report, so here only the lock and `_demographic` read are applied |

A report filed to no patient is governed by the module right alone, as before, so unmatched
reports can still be opened and matched. Lists evaluate read-only (`listFilter`); opening one
report uses the ordinary privilege check.

## Independent reports

A hospital may use one report number for two different reports of a patient. "Mark as Independent Report"
(`makeIndependent`) sets `HRMDocument.independent` and removes the stored link (`parentReport`). The chart,
the inbox and the version history (`HrmVersionService`) then list the report by itself: its later versions
are found by the stored link, no longer by the report number. A later message with that number is linked to
the one report of the same report date. When the date fits neither or both, the message is listed as a report
of its own, since as a version of the wrong report it would hide that report.

## Versions of a report whose chart staff corrected

A new version from the hospital is filed by the patient details in it (HRM02.05), also when staff took an earlier
version out of that chart. The earlier version stays where staff put it:

- an original that was removed from the chart is not linked to that patient again. It is linked when the hospital
  sends a version with the details of a different patient;
- a version that was moved to another chart is still recognised as the same report when health number, birth date,
  sex and name of the new version equal those stored with it. The new version is linked to it and also goes to the
  providers who hold it.

The report page of the new version says that staff removed or moved another version, and offers to file this one in
the same chart. The other patient is named only to users who may open that chart. The link rows hold just the present
chart, so the first rule and the notice read the audit rows below (`HRMDocumentToDemographicDao.wasTakenOutOfChart`):
keep the `unlink` and `reassign patient` rows of content `hrm` when audit rows are archived.

## Recipients CARLOS does not know

HRM sends one copy of a report for each recipient, and CARLOS stores the report once. When a recipient cannot be
matched to a provider, `HRMDocument.unmatchedProviders` keeps the identifier and name (`HrmUnmatchedProviders`)
and the report gets an unclaimed route (`-1`), also when another recipient already has it. The route stays, whichever
copy came first and whoever else gets the report, until one of these settles it:

- staff assign the report to a provider, on the report page or with Forward in the inbox. Two cases do not settle it,
  because nothing shows that the assignment was meant for that recipient: users who pass on a report of their own
  inbox, and a report with several unknown recipients;
- a provider signs off a report that no other provider holds;
- the same copy arrives again after the provider's college number was entered in CARLOS;
- staff select "No other provider needs it" on the report page (`dismissUnknownRecipients`), which the server refuses
  while no provider holds the report.

Reports of OSCAR 19 can keep a name without an unclaimed route. Those were assigned there and are not listed again.

## Reports without a full date

HRM promises a full event date and time, but its schema also accepts a year, a year and month, or nothing.
`HRMDocument.reportDate` always holds a full date, because the lists sort by it and the inbox searches by it: the first
day of the year or month, or a time of receipt when the hospital gave no date. Never show that column to a reader.
`HrmReportDate` reads the report's own file and answers with the full date, the year or month alone, or
"Unknown date". Without a readable file, only a stored date equal to `timeReceived` can be recognized as unknown.

## Audit

Every change through `Modify`, and the inbox's File and Forward of a hospital report, writes its rows
to the `log` table in the transaction of the change (`HrmReportAudit`, content `hrm`, the report number
as content ID). The row names the user, the patient and the value that was replaced: the earlier chart
(`reassign patient`, `match patient`, `unlink`), the providers and sign-off times before and after, the
earlier description or category. Moving or removing a report also withdraws the routes that the main
provider of the earlier patient was given automatically, with their sign-off; the chart rows then name the
providers before and after too. When the row cannot be written, the change is rolled back and `Modify`
answers 500. `PrintHRMReport` writes a `print` row for each report before it sends the PDF.

## Upgrade and rollback

The Debian package stops the application before replacing its WAR contents and starts it after
installation. Reload already-open Inboxhub, legacy inbox and HRM viewer pages after an upgrade
or rollback; their loaded handlers and acknowledgement bookkeeping belong to the previous version.

For multiple application nodes, drain existing sessions and complete the upgrade on all nodes
before admitting HRM traffic again. Do not route the new viewer to an old `Modify` endpoint or
serve assets from a different application release. Mixed-version rolling deployment of this
endpoint is unsupported: the old endpoint replies with `Success` or `Error encountered` as HTML,
possibly followed by response-decorator scripts, and provides no committed routing count.

The client deliberately does not infer success from arbitrary HTML or execute a response script.
If a successful HTTP reply cannot be parsed as JSON, the mutation may already have committed.
The status directs the clinician to refresh the report and inbox before retrying. Operators should
restore a consistent application version, then reload those pages. Refreshing reads authoritative
state; blindly retrying could add a duplicate comment.

## Validation

- `HRMModifyTransactionIntegrationTest` checks committed duplicate routing transitions, rollback
  after flushed database writes, subclass selection and patient-link replacement.
- `HrmReportAuditIntegrationTest` checks the audit row of each change against a database.
- The tests of the pages (`HrmReportDisplayControllerUnitTest`, `ViewHRMDocListControllerUnitTest`,
  `HrmBinaryDownloadControllerUnitTest`, `PrintHRMReportControllerUnitTest`,
  `HrmInboxListAndCategoryControllerUnitTest`) and `HRMPDFCreatorPatientAccessUnitTest` check the
  permitted, locked and no-patient cases, and `HrmReportMutationServiceUnitTest` checks the changes
  of a report. `scripts/hrm-report-print-download-playwright-checks.js`
  checks the list, print and download refusals on an installed package.
- `node scripts/hrm-report-actions.test.js` and `node scripts/inbox-acknowledge-in-place.test.js`
  check response handling, failure behavior, count reconciliation and revocation.
- `CHROME_BIN=/path/to/chrome node scripts/hrm-window-playwright-checks.js` uses a loopback fixture
  with the real shipped handlers, jQuery, AJAX, BroadcastChannel and browser window lifecycle.
  It covers popup, COOP, direct fallback, iframe, legacy inline, revoke/re-sign and failure flows,
  one browser context at a time. It needs Playwright installed.
- Installed-package validation must additionally exercise the actual viewer through HTTPS,
  CSRFGuard, response filters and the database. Use a disposable synthetic report, including
  duplicate routing rows and a second unsigned report whose badge entry must remain intact.
