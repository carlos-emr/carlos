# eForm Instance REST API

Saved eForm instances (`eform_data` rows, identified by `fdid`) can be read, created, revised and
deleted through the OAuth REST surface at `/ws/services/eform/instance`, which needs a signed
OAuth access token. The same endpoints answer a signed-in browser session at
`/ws/rs/eform/instance`. Templates (`eform` rows, `fid`) keep their existing endpoints under
`/eform` on both routes. Paths below are relative to either route.

Code: `EFormService` (REST) → `EFormInstanceService` (transactional rules).

## Endpoints

| Method | Path | Body | Returns |
|--------|------|------|---------|
| `GET` | `/eform/instance/{fdid}` | none | the instance, its `formHtml` and stored `values` |
| `POST` | `/eform/instance` | `fid`, `demographicNo`, optional `subject`, `values` | the new instance (no HTML) |
| `PUT` | `/eform/instance/{fdid}` | `values` (**required**), optional `subject` | the **new** revision (no HTML) |
| `DELETE` | `/eform/instance/{fdid}` | none | the retired `fdid` |

```json
POST /ws/services/eform/instance
{ "fid": 3, "demographicNo": 42, "subject": "Follow-up",
  "values": { "bp_systolic": "120", "notes": "", "smoker": null } }
```

In `values`, a string sets the field, `""` clears the template default (a checkbox included), and
`null` (or leaving the field out) keeps the default. Field names are at most 30 characters (the
width of `eform_values.var_name`) and the subject at most 255; longer ones are refused rather than
cut, since a cut name could not be read back or sent back.

Each name must be a text-like input (`text`, `search`, `tel`, `email`, `url` or no type), a hidden
input, a `number`, `range`, `date`, `time`, `datetime-local`, `week` or `month` input, a checkbox, a
radio group, a textarea or a select owned by the submitted form. Disabled controls are excluded,
including controls disabled by their fieldset.
Text-like inputs reject carriage returns and line feeds.
Use a textarea for multiline content. Browsers would silently remove the breaks in a text input.

The other inputs show a value only in their own HTML format, so any other value is refused
(`EFormInputValue`). An empty string clears each of them except a slider.

| Input | Accepted value |
|-------|----------------|
| `number` | a decimal number such as `72.5`, `-1` or `1e3`; no comma, unit, spaces or leading `+` |
| `range` | a number from the slider's `min` (0 when absent) to its `max` (100 when absent), on one of the steps counted from its `min`; never `""`, because a slider always shows a position |
| `date` | a real calendar date, `yyyy-MM-dd` |
| `time` | `HH:mm`, optionally with seconds and up to three decimals |
| `datetime-local` | `yyyy-MM-ddTHH:mm`, with seconds only when they are not zero |
| `week` | `yyyy-Www`, a week the ISO year has, such as `2026-W53` |
| `month` | `yyyy-MM` |
| `email`, `url` | text without blanks at either end; whether it is a valid address is not checked |

Names shared by several enabled controls are writable only for radio and checkbox groups. A radio
or select value must match one of its choices. A new nonblank select value must match an enabled
option outside any disabled option group. A single `<select>`
accepts `""` when one of its options has an empty value. An unselected single-select listbox
contributes no chart value. For a `<select multiple>`, `""` clears all selections except when echoing a blank first choice as described below. A checked
checkbox or radio submits its `value` attribute, or `"on"` when the attribute is absent.
An empty value unchecks every box of that name. A new nonempty value needs a unique checkbox
name. A revision can also echo a stored group selection as described below. Any other value (a name
not on the template, a button, a password box, a checkbox value other than the box's own) is refused with
`"EForm field is not on the template or cannot be set through the API"`, rather than stored as a
value the form never shows.

`values` holds one value per field. A `<select multiple>` is stored, as in the browser save, with
its first choice as its value. An unchanged PUT restores the enabled selections from the saved
form if the control still allows multiple choices. A changed value selects just that choice.
If the first of several selected choices has an empty value, GET returns `""`.
Echoing that value retains the other choices. To clear that particular combination, use the chart.
An empty selection remains empty if an old option reappears. PUT returns **409** if duplicate
values make the prior choice ambiguous, reordering would change the first submitted value,
or a removed first choice would cause the chart to record a different one. With no chart actions,
the historical value and surviving selections remain available after a removal.
This includes a blank first option that was removed or disabled. GET still returns
`""` and subsequent unchanged revisions keep the remaining selections. Moving a
selected blank ahead of a saved nonblank answer returns **409** before any write.
If the template now allows only one choice, the submitted value takes precedence.

A GET returns each stored value, and `""` for each field the instance cleared from a nonblank
template default (a radio group whose checked choice has a blank value and a single `<select>` whose
implicit first enabled option is nonblank included), so sending the
`values` back keeps those fields as they were. For an ordinary revision, send the GET values back in the PUT. A
stored value the current template has no control or choice for (a field removed from the template, or
a password box, whose value a browser save also stores) is carried forward to the new revision
unchanged, whether it is sent back or left out. It cannot be changed through the API; a different
value for such a field is refused. A stored value that does not fit the format of its input, such as
`2 mg` when a text field has become a `number` input, cannot be carried: the PUT is refused with
`UNSUPPORTED_FIELD`, and the form has to be revised in the chart. When
the field's control is still on the template, the revision shows the carried value the way a browser
re-save of the same instance shows it: a radio value that is no longer one of the choices (the
template was edited) leaves every choice unchecked. The revision checks authored checkbox IDs even for a unique value.
Anonymous boxes with duplicate values require a matching group in the same order. Removing the checked box cannot transfer its check to another box with the same value.
If the saved group is unchecked or absent, echoing a historical value keeps the group unchecked
even if a later template restores that choice as a default. When the only checked box disagrees
with the stored value, the API refuses the echo with **409**.

PUT returns **409** when the checked boxes can no longer be identified, when reordering them
would change the first submitted answer, or when the current template would display a different
nonblank answer for a carried value. For example, a template that now has two fields named `dose`
with a default of `1` cannot replace a saved dose of `2`. This check also applies to removed
dropdown options and to values the caller omits. The source stays current and no chart entry is written.
Review the form in the chart or explicitly submit an available choice.

## What a save does

A save through the API does what the browser save does, apart from the handoffs listed at the end:

- **Prefill (POST).** Fields the template fills from the database (`oscarDB=`, such as the
  patient's name or the provider) get those values for every field the caller leaves out, as the
  new-form page shows them before the clinician submits. Only enabled controls belonging to the
  saved form get value rows, including external controls associated through the `form` attribute. A value the caller sends replaces the prefill. Appointment-based prefills are blank: the
  API has no appointment. A PUT does not refresh them, as a browser re-save does not; GET returns
  them as stored values to send back.
- **Chart writes.** Every POST and PUT runs the template's chart writes, exactly once: encounter and
  CPP notes, documents, preventions, messages, ticklers and consultation requests declared in the
  template's `<template>` section, with the same nonblank values the browser save passes. They run
  in the save's transaction, so a failure stores neither the form nor part of its chart entries.
  Before filing the form or any chart entries, the API checks write access for every
  directive the template declares. Documents, preventions and messages require `_edoc`,
  `_prevention` and `_msg` respectively. Preventions also require patient-scoped write access.
  Consultation requests and changes to attached consultation requests or responses require
  `_con` write access for the patient. In scoped OAuth mode the client also needs
  `consultation.write` for a template that creates a referral or a revision that moves
  active consultation request or response attachments. Missing that grant returns
  HTTP 403 with `insufficient_scope` before the form or any links change.
  Ticklers require `_tickler` both globally and for the patient. Encounter and CPP notes
  require `_eChart` and `_casemgmt.notes` for the patient. CPP notes also require
  `_casemgmt.issues` for the patient.
  A template may name another provider for a prevention or referral. Provider numbers
  derived from submitted fields must match the signed-in provider.
  Notes use the same program as the chart editor. With Programs off, that is CARLOS (program 0).
  Each note links to the form at the application's base URL.
  The API rejects invalid prevention and referral dates, unknown prevention statuses or results,
  and prevention or referral providers that cannot be found. Empty prevention, message, tickler and
  consultation directives also abort the save, as do messages with a recipient who is not an
  active provider. The send checks the recipients again and writes nothing unless every one of
  them receives the message, so a provider deactivated while the form is being saved also aborts
  the save. The browser save instead sends the message to the recipients who can receive it.
- **Attachments (PUT).** The revision takes the old row's place in the chart: the old row's
  attachments (documents, labs, forms, eForms, HRM reports) are copied to the revision, and the
  patient's consultation packets and other current eForms that attached the old row
  follow the revision. Links from retired forms, missing owners or other patients
  keep their existing document IDs. The old row keeps its own
  attachments as history. Without this, a consultation packet would list the
  retired eForm as unavailable and leave it out. Lab attachments are validated by `EFormDocsDao`
  against `patientLabRouting` for the owning patient, matching the browser save: if a lab attached
  to the old row was re-matched to another patient or has an unresolved/ambiguous source, the
  revision is refused with `ATTACHMENT_UNAVAILABLE` and rolled back so the form can be revised in
  the chart instead of carrying an invalid lab link. Non-lab attachment links are copied as the old
  row has them.
- Not part of this API: new attachments, fax, e-mail, PDF and eDoc handoffs.

### Database upgrade

Apply the common Flyway migration `V1.0.59.73` before running this version. It adds a nullable
`eform_data.replaced_by_fdid` column. The migration can retry if the column was already added
before an interruption. PUT records the successor there within the revision
transaction. Existing rows retain a null value because a historical deletion alone cannot
establish that a successor exists. The REST response shape is unchanged.

## A saved instance is never rewritten

The web UI never updates a saved eForm. Re-saving an opened form stores a new row. The API keeps
that rule:

- **PUT stores a new revision and retires the old row** (`current=false`), in one transaction. The
  response's `fdid` is the new one; keep it. The old `fdid` stays readable as history; a second
  PUT or a DELETE on it answers **409**. The patient's deleted list keeps the predecessor
  readable without offering Restore. A stale browser delete or Restore request returns **409**
  and leaves the successor link intact. An ordinary DELETE
  remains reversible. Attachment edits on a retired parent and new links to retired instances are
  refused, so a stale picker cannot undo the handoff.
- **`values` is required on PUT.** A body without it is refused, so a client cannot reset the form by
  sending only a subject. Send `{}` to save the template defaults on purpose.
- **A 409 does not say what replaced the row.** A GET on a retired `fdid` returns that row itself
  (`current=false`), never its replacement, and this API has no lookup from an `fdid` to its
  successor or listing of a patient's instances. A row retired by a PUT has a successor, the `fdid`
  that PUT returned; a row retired by a DELETE has none. A client that no longer has the newer
  `fdid` cannot find it through this API: the current revision has to be found in the patient's
  eForm list in the chart.
- **A browser re-save is not visible as a retirement.** The browser stores a new row and leaves the
  opened one current, so a PUT built from an older read can still succeed and replace a clinician's
  later edit. The API returns **409** for a superseded latest-only copy or if a revision
  would hide a newer copy from the eChart eForms box. The flags on the saved copies govern
  this check. A template edit only changes the flag applied to future saves.
  The chart compares form date, form time and then `fdid`. Missing dates and times sort before
  known ones. When both copies stay visible, re-read the chart before revising a form another
  clinician may be editing.
- The revision is rebuilt from the template **as it is now** plus the submitted `values`, the same
  way a browser re-save works. PUT replaces all values the current template can show: leaving such a
  field out gives it the template default, not its earlier value (stored values the current template
  cannot show — such as a removed option or a removed field — are carried forward unchanged
  even when left out). To change one field, GET the instance and send back all of its `values` with
  the change. `fid` and `demographicNo` cannot be changed; server-set fields in the body are
  ignored, so a GET response can be sent back as is.
- **DELETE only retires the row**, the same as the eForm list's delete button. It can be restored
  from the deleted-eForms list. If an attached eForm was revised while the owner was deleted,
  Restore follows the recorded revisions to the last successor for that patient. A separate
  ordinary deletion of an attached eForm remains reversible. Missing targets, cycles and links
  to another patient prevent Restore and leave the owner and all its links unchanged.

## Content and safety

Callers send values, never HTML. The server fills the stored template with the same `EForm.setValues`
path the browser save uses. Values are escaped, so they cannot add markup to the chart. Only
nonblank values get `eform_values` rows, the contract that measurement and chart readers rely on.

**Signed forms and Rich Text Letters.** Revise a signed form in the chart. PUT returns **409**
when the source contains a stored signature, so a changed form cannot inherit an old attestation
or silently lose it. PUT also returns **409** when it would discard an omitted nonblank `Letter`
field. The packaged WAF can refuse an echoed rich-text or image value before the request reaches CARLOS.
In each case the original stays current.

## Status codes

The authentication layer and the instance service can return these HTTP errors.

| Status | When |
|--------|------|
| **401** | authentication is missing or invalid |
| **403** | the OAuth client lacks the required scope (`insufficient_scope`) or the endpoint requires scoped mode (`restricted_endpoint`) |
| **404** | no instance has the `fdid`, or the caller may not see it (its patient, patient record or role) |
| **409** | the instance was already deleted or revised, or a PUT would displace a latest-only copy, or a signature, letter, ambiguous checkbox group or conflicting field value requires revision in the chart |

The instance service also returns HTTP **200** with `"status": "ERROR"` and a message for
`"Access Denied"`, a missing `fid` or `demographicNo` on POST, and the reasons
`TEMPLATE_UNAVAILABLE`, `PATIENT_NOT_FOUND`, `INVALID_FIELD_NAME`, `INVALID_SUBJECT`,
`UNSUPPORTED_FIELD`, `VALUES_REQUIRED`, `CHART_WRITE_FAILED` and `ATTACHMENT_UNAVAILABLE` (their messages are in
`EFormInstanceService.EFormInstanceException.Reason`). Check `status`, not only the HTTP status.

## Authorization

| Operation | OAuth scope | `_eform` right | Also requires |
|-----------|-------------|----------------|---------------|
| GET | `eform.read` | `r` | patient-scoped `_eform r`, patient-record access |
| POST | `eform.write` | `w` | template active, patient-scoped `_eform w`, patient-record access, patient exists |
| PUT | `eform.write` | `w` (as the browser re-save) | patient-scoped `_eform w`, patient-record access |
| DELETE | `eform.write` | `w` (as the browser delete button) | patient-scoped `_eform w`, patient-record access |

In the default legacy-restricted OAuth mode, every instance call is refused with
`restricted_endpoint`; the endpoints need scoped mode. `eform.write` also covers template
authoring (`/eform/json`), so a client that should only file forms still holds the right to change
templates; a separate instance scope is a possible follow-up.

Patient-record access is `SecurityInfoManager.isAllowedAccessToPatientRecord` for the instance's
patient (or, on POST, the requested one). A template or instance with a `roleType` also needs
`_eform.<roleType>`. A caller without the `_eform` right itself gets the service's usual `200` with
`"Access Denied"`. On GET, PUT and DELETE, an instance the caller may not see (its patient, patient
record or role) gets **404**, exactly as a missing instance does, so a caller cannot learn which
`fdid`s exist. The one exception is a PUT whose template has since been given a `roleType` the caller
lacks: the instance itself is visible to that caller, so the PUT gets `"Access Denied"` instead. An instance already retired gets **409**, but only after those checks pass. On
POST, a patient the caller may not write to is answered exactly as a patient that does not exist,
and those checks run before the patient is looked up. Every operation writes an audit row (`eform`
content, with the patient).

## Tests

`EFormInstanceServiceUnitTest`, `EFormInstanceServiceIntegrationTest`, `EFormServiceEndpointTest`,
`OAuthScopesUnitTest`, `RestPrivilegeGuardContractUnitTest`,
`RestTransferObjectDateShapeContractUnitTest`, `JaxbImplementationCompatibilityUnitTest`. Against a
deployed, scoped-OAuth server,
`OAUTH_CLINICAL_API_ONLY=eforms.instances node scripts/oauth-clinical-api-playwright-checks.js` (manifest entry
`oauth-clinical-api`) checks the endpoints end to end and how their results look to a provider in
the browser (see `docs/ui-tests/oauth-clinical-api.md`).
