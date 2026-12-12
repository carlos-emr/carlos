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
  measurement. Each new reading is saved separately; existing measurements
  remain unchanged. A `PUT` correction of a measurement is recorded as a `GAP`
  (HTTP 404/405, see #6136).
- eForm template listing, create, load, update, and persisted read-after-write.
- HL7 lab message listing and malformed-upload rejection. A valid synthetic
  PATHL7 ORU upload and patient-specific read-after-upload are also tested when
  `LAB_UPLOAD_DOCUMENT_STORE` points to the running server's `DOCUMENT_DIR`.
- Rx lookup search/details/instruction parsing, patient medication reads and
  writes (the discontinued drug row is checked in `drugs`), prescription
  history, and prescription listing (which must include the prescription the
  run created).
- Scheduling day/status/month/provider-period/patient-history reads. Each
  schedule GET must also produce a new audit row for the provider with the
  complete request path, including when the URL exceeds 80 characters.
- `insufficient_scope` refusals for demographic update, measurement create,
  and eForm template read/update operations when the token lacks the
  corresponding scope. The limited `demographic.read measurement.read` token is
  accepted for the measurement read. The check submits different values for
  refused updates and verifies the authorized versions are still stored.

The eForm endpoints manage clinic-wide templates. Template HTML can contain
active content. Grant template authorship only to trusted administrators and
their approved clients. The [eForm library privilege](../eform-library-privilege.md)
applies to OAuth clients as well. The save operation does not sanitize template HTML.

## Creating a measurement

For example, a client can submit this reading for a type configured with
the sitting instruction. Reuse the entire body if the response is lost.

```json
{
  "type": "BP",
  "dataField": "122/80",
  "measuringInstruction": "sitting position",
  "dateObserved": 1770000000000
}
```

New patient measurements use `POST /ws/services/measurements/{demographicNo}/new`
with a measurement `type` (1–50 printable characters) and `dataField` (1–255
characters), plus optional `comments` (0–255 characters),
`measuringInstruction` (0–255 characters), and `dateObserved` (epoch
milliseconds). Control characters (`< 0x20`, `0x7F`) and unpaired UTF-16
surrogates are rejected (tab, CR, and LF are permitted only in `comments` and
free-text `dataField` values whose configured validation rule allows them). Each
successful `POST` returns HTTP 200 with an `EmbeddedMeasurementTo1` JSON object
(`id`, `demographicId`, `type`, `providerNo`, `dataField`,
`measuringInstruction`, `comments`, `dateObserved`, `appointmentNo`,
`createDate`, `persistent`), recording a separate reading without modifying
previous measurements to preserve CARLOS EMR's measurement immutability and
audit history.
The `type` must match a configured measurement type. `measuringInstruction` may
be omitted only when the type is configured with a single unambiguous
instruction; for a type configured with several (for example `FEET`:
`pulses (Yes/No)`), send the configured instruction or the request is refused
with `INSTRUCTION_REQUIRED`. The reading is stored under the configured
canonical spelling of the `type` and `measuringInstruction`.
`dateObserved` defaults to the time of the request and is truncated to whole
seconds (`DATETIME(0)`) in the persistence timezone (`AD` years `1000..9999`). A
`dateObserved` more than five minutes ahead of the server clock is refused with
`DATE_OBSERVED_IN_FUTURE`, because the latest reading is shown as the patient's
current one. An omitted or null `dateObserved` creates a new reading on
every call. Repeating a dated request with the same `demographicNo`, canonical
`type`, `dataField`, canonical `measuringInstruction`, exact `comments`
(case- and trailing-space-sensitive), and whole-second `dateObserved` returns
the already-stored reading instead of inserting a duplicate, so a client that
sends `dateObserved` can retry safely. Dated writes require both read and
write privileges for `_measurement` on this patient because a match can
return an existing record. The OAuth creation scope remains `measurement.write`.

During a repeated local hour, the manager records the UTC offset of each
ambiguous timestamp in `measurementsExt` in the same transaction. For example,
the two occurrences of 01:30 in Toronto on November 1, 2026 represent
05:30 and 06:30 UTC. Sending each instant creates a distinct reading.
A retry and a subsequent read preserve the corresponding instant. Older
rows without offset metadata retain the database driver's interpretation.

Validation refusals return HTTP 400 with
a JSON body `{"code": ..., "message": ...}` (`INVALID_PATIENT`,
`INVALID_REQUEST`, `UNSUPPORTED_FIELD`, `INVALID_TYPE`, `INVALID_VALUE`,
`INVALID_COMMENTS`, `INVALID_MEASURINGINSTRUCTION`, `INVALID_DATE_OBSERVED`,
`DATE_OBSERVED_IN_FUTURE`, `UNKNOWN_TYPE`, `INSTRUCTION_REQUIRED`,
`AMBIGUOUS_TYPE`, `VALUE_REJECTED`). Authorization and routing refusals use
their HTTP status codes (`403` for missing `measurement.write` scope,
`_measurement` write privilege, patient write access, or valid `1..6`-character
`providerNo`; `404` for a missing patient; `409` plain text when structured
patient care cannot be projected; `500` for an invalid server validation rule).
A numeric rule accepts only plain decimals (no whitespace padding, dangling
decimal point, exponent, hex, `NaN`, or `Infinity`), a blood pressure rule
requires `systolic/diastolic` form, and a date rule accepts only `yyyy-MM-dd`.
The endpoint creates readings only: it does not correct or replace an existing
measurement (see #6136), and `PUT` to the measurements service is not routed.
Provider availability is not routed (the implementation is commented out),
and is reported as a capability gap. When the document-store environment
variable is omitted, the check still verifies rejection of a malformed upload
but marks successful HL7 import as unverified rather than leaving a stored lab
file behind (`CARLOS_STRICT_RELEASE=true` — set automatically by
`run-playwright-suite.js --strict-release` — and runs with
`LAB_UPLOAD_DOCUMENT_STORE` set fail if any workflow remains `UNVERIFIED`).

## Prerequisites and execution

Run only against a **separate, disposable Ontario CARLOS EMR installation**
with synthetic data. Enable `oauth.scope.enforcement.enabled=true` for that
installation, restart it, and do not change the mode of a shared installation.
The OAuth mode setting is server-wide; see
[OAuth access mode validation](oauth-access-mode-validation.md) for the modes.
The check skips unless `CARLOS_DISPOSABLE_HOST=true`, `EXCLUSIVE=1`, and
`EXPECT_OAUTH_MODE=scoped` are set (`scripts/run-playwright-suite.js` supplies
`EXPECT_OAUTH_MODE=scoped` automatically via `envSet`; pass it explicitly when
invoking the check script directly), because it creates clinic-wide eForm
templates and an OAuth `ServiceClient` and must not run concurrently with other
checks. When running back-to-back OAuth checks through the packaged nginx front
door with `WAF_RATE_LIMIT_ENABLED=true`, wait at least 60 seconds between
handshake bursts so the `/ws/oauth` rate-limit window (`15r/m`) resets.

Set `BASE_URL` if the installation is not at
`http://127.0.0.1:8080/carlos`. A `BASE_URL` whose host is not loopback is
refused unless `ALLOW_NON_LOCAL_BASE_URL=true` is also set, and must use
`https`, because the check posts the test login to it. The login defaults to the devcontainer test
account (`carlosdoc` / `carlos2026`, PIN `2026`); override with `TEST_USER`,
`TEST_PASSWORD`, and `TEST_PIN` as appropriate. Set `MYSQL_PASSWORD`; optional
database connection overrides are `MYSQL_HOST`, `MYSQL_USER`, and
`MYSQL_DATABASE`. To test successful HL7 upload, also set
`LAB_UPLOAD_DOCUMENT_STORE` to the server's `DOCUMENT_DIR`, mounted where this
script can list the directory and remove the uniquely named synthetic upload during cleanup. Database
writes are restricted to a loopback host by default. Do not set
`ALLOW_NON_LOCAL_MYSQL_HOST=true` except for a deliberately isolated,
disposable database.

From the repository root, run:

```sh
EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
# or via the suite runner (injects EXPECT_OAUTH_MODE=scoped from playwright-suite.json):
EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true node scripts/run-playwright-suite.js --only oauth-clinical-api --province ON --residue-audit
```

SIGINT or SIGTERM stops the run before its next request, then the usual
cleanup runs and the process exits 130 or 143.

For focused runs, set `OAUTH_CLINICAL_API_ONLY` to one of (with
`EXCLUSIVE=1`, `CARLOS_DISPOSABLE_HOST=true`, and `EXPECT_OAUTH_MODE=scoped`
also set):

```sh
OAUTH_CLINICAL_API_ONLY=demographics EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=measurements EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=measurements.read EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=measurements.write EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=labs EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=rxlookup EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=rx EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=schedule EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=eforms EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
OAUTH_CLINICAL_API_ONLY=eforms.templates EXCLUSIVE=1 CARLOS_DISPOSABLE_HOST=true EXPECT_OAUTH_MODE=scoped node scripts/oauth-clinical-api-playwright-checks.js
```

`all` or an unset selector runs the full check. `measurements` runs both the
read and new-measurement write checks. The `.read` and `.write` selectors run only
that operation group; the write group also verifies that a token without
`measurement.write` is refused without writing a row, reads the saved result back (including
`measuringInstruction` and truncated `dateObserved`), verifies dated-request retry
idempotency, checks that the patient has one create audit before retrying
and exactly one create and one retry audit afterward, verifies invalid BP
rejection (`400 VALUE_REJECTED`), and probes the unrouted `PUT` update endpoint.
The write check requires a configured BP rule that accepts `122/80` and
rejects `high`, including when an override is supplied. Among compatible
instructions it selects
`sitting position` if present (or the first unambiguous configured instruction),
and supports selecting a specific configured instruction with
`OAUTH_CLINICAL_API_BP_INSTRUCTION`.
`eforms` and `eforms.templates` both run the eForm template checks (including
through the packaged nginx + ModSecurity front door, where rules `1069` and
`1070` scope CRS HTML inspection off `ARGS:json.formHtml` on
`POST /carlos/ws/services/eform/json` and `PUT /carlos/ws/services/eform/{id}/json`). Every focused run still performs OAuth
and creates the synthetic patient and measurement fixture used by the API
workflows, then skips the other endpoint groups. Cleanup removes the temporary
patient and its clinical rows.

`EXPECT_OAUTH_MODE` is an assertion, not a server configuration mechanism.
The script skips when `EXPECT_OAUTH_MODE` is unset, refuses a non-scoped
expectation, and requires the OAuth consent page to show no legacy-mode
warning. A run prints an endpoint-by-endpoint table after
cleanup, including HTTP status, persisted read-after-write checks, scope
refusals, `UNVERIFIED` activities not executed, and explicit `GAP` rows for
unsupported operations. Only Rx lookup-details and the drug-list reads are
isolated: their failures are recorded while the run continues. Any other
failure stops the run, so every later group is skipped (its endpoints are
absent from the table). The script exits nonzero if any endpoint check failed.

The Rx lookup details check requires a DrugRef service that supports both
`get_drug_2` and `get_generic_name`; a successful search alone does not verify
that details can be loaded.

The check creates one `FAKE-PW`-marked synthetic demographic, two BP
measurements (a SQL fixture and, when the measurement-write group runs, the
API reading), one synthetic medication/prescription, one eForm template, and
one temporary OAuth client with issued tokens/nonces. When the `demographics`
group runs, the API soft-deletes the synthetic demographic (the row stays with
`patient_status` `DE`, which the check verifies). Final cleanup removes the
demographic row and verifies/removes any remaining owned clinical rows, OAuth
records, the eForm template, and (when configured) the imported lab rows, the
lab routing lock rows the run created, and the archived file. Run it serially
and never against a shared or production database.

If a patient creation or lab import loses its response, cleanup waits up to
15 seconds for the owned record to appear. A timeout fails the check. Reconcile
a pending patient creation by its unique marker before reusing the host.
If an HL7 upload cannot be reconciled, retire the disposable host, database
and document store together. Do not treat an empty query result as proof that
an in-flight import has finished.

## API capability follow-up

Measurement creation saves a new row and preserves previous readings.
Measurement update (`PUT`) is not implemented; see #6136.
