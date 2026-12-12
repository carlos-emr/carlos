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
  create/update/delete, and database-backed read-after-write.
- Scoped measurement read and new-measurement write using an owned synthetic BP
  measurement plus an owned blank-validation free-text type (`4,000`-character
  multiline value with HTML markup, idempotent retry, case-sensitive retry
  distinction, `4,001`-character `INVALID_VALUE` refusal, and provider browser
  verification in `SetupDisplayHistory` and the eChart Measurements box). Each
  new reading is saved separately. The check corrects the new BP reading, verifies
  the archive, the replacement and the patient audit, and confirms that a
  repeated correction fails without creating another reading.
- eForm template listing, create, load, update, and persisted read-after-write.
- Saved patient eForm instances (`/ws/services/eform/instance`): create, read,
  revise (sending a GET response back with new values) and delete, each checked
  in `eform_data`/`eform_values`; a 409 for revising or deleting a retired row
  and a 404 for an unknown `fdid`. Before an `fdid` is looked for in or
  missing from the patient's eForm list, the page is confirmed to be that
  patient's active list. The same instances are then checked as the
  signed-in provider sees them: the patient's eForm list, the saved form opened
  in the browser (values, cleared fields, template defaults, and submitted
  markup staying text), and the deleted-eForms list.
- HL7 lab message listing and malformed-upload rejection. A valid synthetic
  PATHL7 ORU upload and patient-specific read-after-upload are also tested when
  `LAB_UPLOAD_DOCUMENT_STORE` points to the running server's `DOCUMENT_DIR`.
- Rx lookup search/details/instruction parsing, patient medication reads and
  writes (the discontinued drug row is checked in `drugs`), prescription
  history, and prescription listing (which must include the prescription the
  run created).
- Scheduling day/status/month/provider-period/patient-history reads, including
  the endpoint used to find the patient's existing appointments. The availability
  check verifies a free interval, then inserts an overlapping block and checks
  the same interval again.
- `insufficient_scope` refusals for demographic update, measurement creation
  and correction, schedule availability,
  and eForm template and instance operations when the token lacks the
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
history. `dataField` may be free text of up to 4,000 characters (for example an
OCR'd ECG or echocardiogram report), further limited by the type's configured
validation rule; `comments` and `measuringInstruction` are limited to 255.
The type must be a configured measurement type. `measuringInstruction` may be
left out only when the type is configured with one instruction; for a type such
as BP or WT, configured per site with several, send the exact configured
instruction (for example `sitting position`), or the request is refused with
`INSTRUCTION_REQUIRED`. The reading is stored under the configured spelling of
the type and instruction. `dateObserved` (epoch milliseconds) defaults to the
time of the request and is stored to the second. A `dateObserved` more than five
minutes ahead of the server clock is refused with `DATE_OBSERVED_IN_FUTURE`,
because the latest reading is shown as the patient's current one. Repeating a
request as the same provider with the same `dateObserved` and values returns
the stored reading. A different provider files a separate reading.
Validation refusals are HTTP 400 with a
JSON body `{"code": ..., "message": ...}` (`UNKNOWN_TYPE`,
`INSTRUCTION_REQUIRED`, `AMBIGUOUS_TYPE`, `VALUE_REJECTED`, `INVALID_*`,
`DATE_OBSERVED_IN_FUTURE`, `UNSUPPORTED_FIELD`); authorization, missing-patient,
and unexpected failures return HTTP 403, 404, 409, or 500. A numeric rule accepts only plain decimals (no exponent,
hex, `NaN` or `Infinity`), and a date rule only `yyyy-MM-dd`. A measurement read requires a JSON array of type strings in `types`. An
empty array returns no readings. Invalid filters return HTTP 400.

### Measurement correction

Use `POST /ws/services/measurements/{demographicNo}/{measurementId}/correct`
with the same validated fields as `/new`. A correction must keep the same
measurement type. Send the replacement value, instruction and comments.
An omitted comment becomes empty. An omitted `dateObserved` preserves the
original observation time. The appointment link is retained.

The caller needs `measurement.write`, patient-specific `_measurement` write
and delete rights, and access to the chart. A successful response contains
`archivedMeasurementId` (the original measurement ID) and `measurement` (the new
reading, with its own ID). The original goes to `measurementsDeleted`. Archival,
removal from the active table, the new reading, and a patient audit naming both
IDs commit together. There is no in-place PUT or standalone delete.

A missing ID or a reading belonging to another patient returns 404. A retired
reading returns 409 (`ARCHIVED`). Replaying a dated create after its reading
has been archived also returns 409 when the patient, provider, observation
second and all submitted values match and no identical active reading exists.
Readings with source extensions, such as lab
observations, require their source workflow and return 409 (`SOURCE_LINKED`).
A change of configured type returns 400 (`TYPE_CHANGED`). After a lost response,
read the chart before taking further action.

### Provider availability

`GET /ws/services/schedule/{yyyy-MM-dd}/{provider}/{HH:mm}/{HH:mm}/checkProvAvali`
requires `schedule.read` and appointment read access. Use clinic-local times on
one day. Start is inclusive and end is exclusive. For example, `09:00/09:30`
covers 09:00 through 09:29. The response contains only `{"available":true}`
or `{"available":false}`. An inactive provider, a holiday, a closed or missing
schedule, a gap in the template or an overlapping appointment makes the interval
unavailable. Cancelled appointments and no-shows do not occupy the interval.
This check does not reserve time. Malformed or reversed intervals return 400.

### Lab uploads

When the document-store environment
variable is omitted, the check still verifies rejection of a malformed upload
but marks successful HL7 import as unverified rather than leaving a stored lab
file behind.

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
`TEST_PASSWORD`, and `TEST_PIN` as appropriate. The provider needs a program
assignment. The check admits its synthetic patient to one of that provider's
programs so the provider can open the eChart. Set `MYSQL_PASSWORD` and use
the optional database connection overrides `MYSQL_HOST`, `MYSQL_USER`, and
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
installation and requires `LAB_UPLOAD_DOCUMENT_STORE` to verify the valid HL7 upload.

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
that operation group; the write group also verifies that a token without
`measurement.write` is refused and reads the saved result back to verify
persistence. `eforms` runs both `eforms.templates` and `eforms.instances`. Every focused run still performs OAuth and creates the synthetic
patient and measurement fixture used by the API workflows, then skips the
other endpoint groups. Cleanup removes the temporary patient and its clinical
rows.

A focused run is for development only. Under
`node scripts/run-playwright-suite.js --strict-release`, the runner fails the
`oauth-clinical-api` check without starting it when `OAUTH_CLINICAL_API_ONLY`
selects a subset or `LAB_UPLOAD_DOCUMENT_STORE` is missing or blank. Both the runner and
the child trim the selector and ignore case. The packaged check allows 1,200 seconds,
including the 900-second child timeout, 180 seconds for signal cleanup and time to
record the outcome. An interruption during cleanup is a failed run in the JSON report.

`EXPECT_OAUTH_MODE` is an assertion, not a server configuration mechanism.
The script refuses a non-scoped expectation, and the OAuth consent page must
not show a legacy-mode warning. A run prints an endpoint-by-endpoint table after
cleanup, including HTTP status, persisted read-after-write checks, scope
refusals, `UNVERIFIED` activities not executed, and explicit `GAP` rows for
unsupported operations. Only Rx lookup-details and the drug-list reads are
isolated: their failures are recorded while the run continues. Any other
failure stops the run, so every later group is skipped (its endpoints are
absent from the table). The script exits nonzero if any endpoint check failed.

The Rx lookup details check requires a DrugRef service that supports both
`get_drug_2` and `get_generic_name`; a successful search alone does not verify
that details can be loaded.

The check creates one uniquely marked synthetic demographic, a BP fixture,
a new BP reading and its corrected replacement, a temporary schedule with a
booking, two 4,000-character ECG readings on a temporary text type, one
synthetic medication and prescription, two eForm templates with
the patient's saved instances, and
one temporary OAuth client with issued tokens/nonces. When the `demographics`
group runs, the API soft-deletes the synthetic demographic (the row stays with
`patient_status` `DE`, which the check verifies). Final cleanup removes the
demographic row and verifies/removes any remaining owned clinical rows, OAuth
records, the eForm templates and instances, and (when configured) the imported lab rows, the
new lab routing locks that no other routing uses, and the archived file. Cleanup
compares against the pre-upload lock keys. If the patient creation response
was lost, it polls the run marker for up to five seconds. Run it serially
and never against a shared or production database.

## API capability follow-up

Measurement creation saves a new row and preserves previous readings.
Saved eForm instances follow the same rule: a revision stores a new row and
retires the old one, taking over its attachments and the consultation packets
that carried it. Unlike a browser re-save, which leaves the old row current, the
retired revision then also appears in the patient's deleted-eForms list; the
endpoint table notes when it does.
