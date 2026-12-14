# OAuth clinical API live check

`scripts/oauth-clinical-api-playwright-checks.js` exercises the deployed OAuth 1.0a
workflow and the database-backed clinical API calls an external OAuth client
(for example an AI scribe) relies on. It complements
unit and local-transport tests; those do not prove that OAuth consent, signed
requests, deployed routing, scope enforcement, and persisted writes work
together.

## What it covers

- Out-of-band OAuth request-token, browser consent, access-token exchange, and a
  signed token-identity request.
- Scoped demographic list/detail/basic/summary reads, both search forms,
  create/update/delete, and database-backed read-after-write. The synthetic
  patient is created without a program ID. The check verifies that no legacy
  CAISI admission was created.
- Scoped measurement read and new-measurement write using an owned synthetic BP
  measurement. Two concurrent requests for the same dated reading must return one ID and
  the same whole-second observation time. The check verifies that exactly one row was stored
  and the earlier measurement remains unchanged. Two concurrent corrections of that
  reading must produce one replacement and one conflict. The check verifies both
  measurement tables, the patient audit entry and the history returned by the API.
- Free-text reports of exactly 4,000 characters must survive creation, retry, history,
  correction and archival. Two reports that differ only in case must stay distinct.
  The browser checks the complete report in history and its shortened eChart preview.
  It pages forward and back through 52 readings and verifies each tied timestamp
  is ordered by measurement ID without losing or duplicating a report. History shows
  up to 50 readings per page. Print Page prints the displayed page, including its
  page number when the history spans multiple pages.
  Both views must display embedded markup as text. A 4,001-character submission must
  return HTTP 400 with `INVALID_VALUE` and leave the stored rows unchanged.
- eForm template listing, create, load, update, and persisted read-after-write.
- Saved patient eForm instance create, read, revise, and delete at
  `/ws/services/eform/instance`, with results checked in `eform_data` and `eform_values`.
  The check rejects a disabled option, then removes IV from the template and verifies that
  an unchanged PUT returns 409. The original still shows IV in the provider’s browser.
  The template edit also removes the first selected option (blank) from a multi-select
  and changes the default. After revision, GET must still report a blank first answer
  and the browser must show both remaining selections without the new default.
  With an active consultation response linked to the form, a revision with only
  `eform.write` returns HTTP 403 and leaves the form and attachment unchanged.
  With both `eform.write` and `consultation.write`, two concurrent PUTs send the
  GET response back with an explicit change to PO. One creates a revision and the
  attachment follows it. The other receives HTTP 409. Revising or deleting a retired row
  returns 409, and an unknown `fdid` returns 404. Before an `fdid` is looked for in or
  missing from the patient's eForm list, the page is confirmed to be that
  patient's active list. The same instances are then checked as the
  signed-in provider sees them: the patient's eForm list, the saved form opened
  in the browser (values, cleared fields, template defaults, and submitted
  markup staying text), and the deleted-eForms list.
- HL7 lab message listing and malformed-upload rejection. A valid synthetic
  PATHL7 ORU upload in the case-sensitive `HL7Messages` / `Message` envelope and
  patient-specific read-after-upload are also tested when
  `LAB_UPLOAD_DOCUMENT_STORE` points to the running server's `DOCUMENT_DIR`. The runner reads the deployment's
  `CARLOS_PROPERTIES_FILE` (default `/etc/carlos-emr/carlos.properties`) and verifies that
  the configured directory and the writable archive mount identify the same directory before upload.
- Rx lookup search/details/instruction parsing, patient medication reads and
  writes (the discontinued drug row is checked in `drugs`), prescription
  history, and prescription listing (which must include the prescription the
  run created).
- Scheduling day/status/month/provider-period/patient-history reads, including
  the endpoint used to find the patient's existing appointments. On an otherwise unused
  date the check verifies a closed day, two consecutive open slots and a partial booking.
- `insufficient_scope` refusals for demographic update, measurement create and correction,
  provider availability, and eForm template and instance operations when the token lacks the
  corresponding scope. The limited `demographic.read measurement.read` token is
  accepted for the measurement read. A token with only `eform.read` can read an
  instance but cannot create, revise or delete one.

eForm templates (`/eform/{id}`) and saved instances (`/eform/instance/{fdid}`)
are separate resources; see [the eForm instance API](../eform-instance-rest-api.md)
for the instance contract.
New patient measurements use `POST /ws/services/measurements/{demographicNo}/new`
with a measurement `type` and `dataField`, plus optional comments, instructions,
and observation timestamp. This records a separate reading and does not edit a
previous measurement, preserving CARLOS EMR's measurement immutability and audit
history. The API accepts up to 4,000 Unicode code points in `dataField`.
The configured `minLength` and `maxLength` rules also count Unicode code points
and can narrow the accepted range. The native entry limit remains 255.
Both `comments` and `measuringInstruction` accept up to 255 characters.
The type must be a configured measurement type. `measuringInstruction` may be
left out only when the type is configured with one instruction. For a type such
as BP or WT, configured per site with several, send the exact configured
instruction (for example `sitting position`), or the request is refused with
`INSTRUCTION_REQUIRED`. The reading is stored under the configured spelling of
the type and instruction. `dateObserved` (epoch milliseconds) defaults to the
time of the request, is stored to the second, and retains the UTC offset for
repeated local times during autumn DST clock changes (internal offset extensions
do not block clinician corrections). A `dateObserved` more than five
minutes ahead of the server clock is refused with `DATE_OBSERVED_IN_FUTURE`,
because the latest reading is shown as the patient's current one. Measurement
create and correction payloads enforce strict JSON parsing (rejecting unknown or
duplicate properties and trailing tokens) and a 512 KiB request size limit.
The same provider repeating a request with the same `dateObserved` and
values returns the matching active reading and records a distinct
`MeasurementManager.addMeasurementUnlessStored.existing` audit entry. If the only exact match is archived, the
server returns HTTP 409 with code `MEASUREMENT_ARCHIVED` and leaves the correction intact.
Reload the patient's measurement history before acting. Validation failures return HTTP 400 with a
JSON body `{"code": ..., "message": ...}` (`UNKNOWN_TYPE`,
`INSTRUCTION_REQUIRED`, `AMBIGUOUS_TYPE`, `VALUE_REJECTED`, `INVALID_*`,
`DATE_OBSERVED_IN_FUTURE`, `UNSUPPORTED_FIELD`). A numeric rule accepts only plain decimals (no exponent,
hex, `NaN` or `Infinity`), and a date rule only `yyyy-MM-dd`. Numeric limits are
inclusive. The API compares the submitted decimal with each configured limit
before any rounding, so `100.000000000000001` exceeds a maximum of `100`.

### Correct a measurement

Send `PUT /ws/services/measurements/{demographicNo}` with the positive integer
`id` of the original reading and a validated replacement value.

```json
{"id":61,"dataField":"123/81"}
```

Clients that put the original ID in the path can send
`POST /ws/services/measurements/{demographicNo}/{measurementId}/correct`.
Include the original `type` and the replacement `dataField` in the body. Omit `id`.
This route returns the original ID as `archivedMeasurementId` alongside `measurement`.
Both routes apply the same write and archive rules.

The caller needs `measurement.write`, access to the patient record and both
write and delete privileges for `_measurement`. The patient and type stay fixed.
An optional `type` must match the original. Omitted or null `comments`,
`measuringInstruction` and `dateObserved` inherit the original values. The
replacement uses the same type configuration and validation rules as creation.
The signed-in provider records the new reading.

HTTP 200 returns `archivedId` (the original reading ID) and `measurement`
(the saved replacement, including its new ID). The transaction archives the
original in `measurementsDeleted`, removes it from active readings, saves the
replacement and records both IDs in a single patient audit entry. A failure
rolls back all four steps. Invalid values and type changes return 400, missing
permissions return 403 and unknown IDs or readings on another chart return
404. A repeated correction of an archived ID returns 409. Readings with
extension data, including lab provenance, also return 409 and must be
corrected at their source. After a conflict, reload the history before acting.

### Check provider availability

`GET /ws/services/schedule/2026-08-03/999998/09:00/09:30/checkProvAvali`
requires `schedule.read` and `_appointment` read access. Use the clinic-local
date (`yyyy-MM-dd`), provider number and two 24-hour `HH:mm` times on one day.
The start is inclusive and the end is exclusive. Invalid or empty intervals
return 400. The historical spelling of `checkProvAvali` is part of the path.

The response contains only `{"available":true}` or `{"available":false}`.
The provider must be active and working for the whole interval. Holidays,
missing or closed schedules and overlapping bookings block availability.
Cancelled appointments (`C`, `CS`, `CV`) and no-shows (`N`, `NS`, `NV`) release
the slot. The lowercase custom status `c` still blocks it. An interval spanning
a missing local time during the spring clock change is unavailable. The check does not reserve time.

On the autumn clock change, a repeated local time is offered once, at its later
offset. The appointment table stores a local date and time without an offset and
cannot distinguish two bookings for the repeated time. The later occurrence
keeps consecutive slots through the end of the repeated hour. Visit lengths
use elapsed minutes. In Toronto a two-hour visit starting at 00:30 on the
autumn change date ends at 01:30 standard time.

An existing visit from 23:30 through 00:29 occupies the final 30 minutes of
its start date and the first 30 minutes of the next date. Search, reservation
and the availability check include visits carried over from the previous day.
New SOAP offers still have to fit within one schedule day.

SOAP search and reservation require an active provider and apply the same
cancellation and no-show rules.
Both use the duration configured for the selected provider on the patient's
care team. Search checks every minute of that duration even when optional
filters are absent. A booking from 09:07 through 09:10 blocks a 09:00–09:30
offer on a 15-minute grid. A booking starting at 09:30 leaves that offer open.

Under the provider lock, the start code must still match
the offer and every slot must be working, free and eligible for that appointment
type. A visit can span different codes when the type allows both.

Direct entries from the UI, REST and ScheduleWs take the same provider lock
on insert. Adding repeats takes that lock before locking the original appointment
and its series. Staff can still intentionally enter overlapping appointments.
The reservation check cannot prevent a subsequent override or an import that
writes directly to the database.

### Lab upload verification

When the document-store environment variable is omitted, the check verifies
rejection of a malformed upload and marks successful HL7 import as unverified
to avoid leaving a stored lab file behind.

## Prerequisites and execution

Run only against a **separate, disposable Ontario CARLOS EMR installation**
with synthetic data. Enable `oauth.scope.enforcement.enabled=true` for that
installation, restart it, and do not change the mode of a shared installation.
The OAuth mode setting is server-wide; see
[OAuth access mode validation](oauth-access-mode-validation.md) for the modes.
The check skips unless `CARLOS_DISPOSABLE_HOST=true` is set, the same opt-in
`scripts/run-playwright-suite.js` requires for every live run.

Set `BASE_URL` if the installation is not at
`http://127.0.0.1:8080/carlos`. A `BASE_URL` whose host is not loopback is
refused unless `ALLOW_NON_LOCAL_BASE_URL=true` is also set, and must use
`https`, because the check posts the test login to it. The login defaults to the devcontainer test
account (`carlosdoc` / `carlos2026`, PIN `2026`); override with `TEST_USER`,
`TEST_PASSWORD`, and `TEST_PIN` as appropriate. Set `MYSQL_PASSWORD`; optional
database connection overrides are `MYSQL_HOST`, `MYSQL_USER`, and
`MYSQL_DATABASE`. To test successful HL7 upload, also set
`LAB_UPLOAD_DOCUMENT_STORE` to the server's `DOCUMENT_DIR`, mounted where this
script can remove the uniquely named synthetic upload during cleanup. Database
writes are restricted to a loopback host by default. Do not set
`ALLOW_NON_LOCAL_MYSQL_HOST=true` except for a deliberately isolated,
disposable database.

From the repository root, run:

```sh
CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
# or: CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped npm run test:oauth-clinical-api-playwright
```

The Ontario release verification check runs all operation groups on the scoped
installation and sets `REQUIRE_LAB_UPLOAD_VERIFICATION=true` alongside
`LAB_UPLOAD_DOCUMENT_STORE`, requiring a successful upload and patient readback. A selector that omits labs cannot satisfy this requirement. If a connection drops during an upload, cleanup waits for its committed receipt. When the outcome is still unknown, it retains the marked patient and archive and fails the check.

If patient creation times out or returns a server error, cleanup polls the run marker for up to
60 seconds. It verifies ownership before deleting a late commit. If the outcome stays unknown,
the run fails and reports the synthetic marker for reconciliation.

SIGINT or SIGTERM stops the run before its next request, then the usual
cleanup runs and the process exits 130 or 143.

For focused runs, set `OAUTH_CLINICAL_API_ONLY` to one of (with
`CARLOS_DISPOSABLE_HOST=true` also set):

```sh
OAUTH_CLINICAL_API_ONLY=demographics EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=measurements EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=measurements.read EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=measurements.write EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=labs EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=rxlookup EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=rx EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=schedule EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=eforms EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=eforms.templates EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=eforms.instances EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
```

`all` or an unset selector runs the full check. `measurements` runs both the
read and write checks, including correction. The `.read` and `.write` selectors run only
that operation group. The write group also verifies that a token without
`measurement.write` is refused and reads the saved result back to verify
persistence. `eforms` runs both `eforms.templates` and `eforms.instances`. Every focused run still performs OAuth and creates the synthetic
patient and measurement fixture used by the API workflows, then skips the
other endpoint groups. Cleanup removes the temporary patient and its clinical
rows.

`EXPECT_OAUTH_MODE` is an assertion, not a server configuration mechanism.
The script refuses a non-scoped expectation, and the OAuth consent page must
not show a legacy-mode warning. A run prints an endpoint-by-endpoint table after
cleanup, including HTTP status, persisted read-after-write checks, scope
refusals and `UNVERIFIED` activities that were skipped. Any remaining
capability gap fails the run. Only Rx lookup-details and the drug-list reads are
isolated: their failures are recorded while the run continues. Any other
failure stops the run, so every later group is skipped (its endpoints are
absent from the table). The script exits nonzero if any endpoint check failed.

The Rx lookup details check requires a DrugRef service that supports both
`get_drug_2` and `get_generic_name`; a successful search alone does not verify
that details can be loaded.

The check creates one uniquely marked synthetic demographic, a BP fixture,
an API reading and its correction, a temporary free-text type and its reports,
a temporary schedule template, one day
of provider hours, an overlapping appointment, one synthetic
medication/prescription, two eForm templates with
the patient's saved instances, and
one temporary OAuth client with issued tokens/nonces. When the `demographics`
group runs, the API soft-deletes the synthetic demographic (the row stays with
`patient_status` `DE`, which the check verifies). Final cleanup removes the
demographic row, active and archived test measurements, the schedule fixtures,
any remaining owned clinical rows, OAuth
records, the eForm templates and instances, and (when configured) the imported lab rows, the
lab routing lock rows the run created, and the archived file. Run it serially
and never against a shared or production database.

## API capability follow-up

Measurement creation saves a new row and preserves previous readings.
Saved eForm instances follow the same rule: a revision stores a new row and
retires the old one, taking over its attachments and the consultation packets
that carried it. Unlike a browser re-save, which leaves the old row current, the
retired revision remains readable in the patient's deleted-eForms list without
a Restore action. The test restores the API-deleted successor through the
browser and checks both stored statuses. It then deletes the restored form from
the patient list and verifies that the predecessor still points to its successor.
