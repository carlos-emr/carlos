# REST prescription failure and recovery

An active medication's renewal draft retains its source ID. If the source has already
been archived, the renewal endpoint returns HTTP 409 before constructing a draft.
Review the archived prescription in history. If treatment should restart, create a
new prescription and confirm its directions and dispensing fields.

## Exact medication details

The query parameter `includeMedicationDetails` accepts `true` or `false`, ignoring
letter case. Other values return HTTP 400. Add `includeMedicationDetails=true` to medication and favourite reads
(`/rx/drugs*`, `/rx/history`, `/rx/favorites`) or drug-returning writes
(`/rx/new`, `/rx/update`, `/rx/drug/{drugId}`, `/rx/prescribe`) to receive
`medicationDetails` in the endpoint's existing format. Drug lists return JSON.
`/rx/history` and `/rx/favorites` also support XML. The record carries `quantityText`,
`dispenseUnit`, `dosageText` and the ordered `components` with each component's
name, strength text and unit. `componentDataComplete` describes the stored
component list. A malformed stored list sets `componentDataInvalid` on that medication.
When one ingredient and the product state different numeric amounts in the same unit,
a detailed read preserves both values, reports `componentDataComplete=false` and
sets `requiresReconciliation=true`. The response includes the other medications
and the affected row’s original dosage text. Older records can carry exact dosage
text and an incomplete component list. The read uses the medication record and
works during a catalogue outage.

A detailed write with a conflicting pair returns HTTP 400 before the prescription
is written. Spaces around the slash in a concentration such as `mg / 5 mL` do
not change the comparison. When the numeric amounts agree, the write accepts the
original spelling, including trailing zeros. Detailed reads return that spelling.

`GET /rxlookup/details` accepts the same query parameter. With `includeMedicationDetails=true`,
the JSON response includes each ingredient’s recorded `rawStrength` and the product’s
`componentDataComplete` when known. Omitting the parameter or sending `false`
returns the released lookup format. An invalid value returns HTTP 400 before the
catalogue lookup. The `/rxlookup/search` summary uses its existing format.
On `/rx/favorites`, the opt-in also returns `providerIdentifier` when recorded,
including leading zeros. The default response retains the numeric `providerNo`.

`POST /rxlookup/parse` returns whole courses in `drug.duration` as an integer, including
when the input uses `2.0 weeks`. For a fractional course such as `1.5 weeks`, the
response leaves `drug.duration` empty and returns `drug.durationText="1.5"` and
`drug.durationUnit="W"` in both JSON and XML.

Detailed favourite reads return the stored course in the top-level `durationText` field.
For example, a course of 1.5 weeks returns `durationText="1.5"` and `durationUnit="W"`.
The legacy integer `duration` is empty for this course. A detailed POST accepts up to
1,024 characters of course text. If `duration` and `durationText` disagree, the server
returns HTTP 400 (`VALIDATION_ERROR`) before saving the favourite.

To rename a copy with a legacy client, return the original favourite ID and change only
`favoriteName` from the GET response. CARLOS copies the owned favourite’s recorded course,
quantity and dispensing unit, including fractional or textual values such as a quantity of
2.5 mL. If a change leaves the intended course or quantity ambiguous, the server returns
HTTP 400 (`VALIDATION_ERROR`) before saving. For an explicit course edit, send
`durationText` and `durationUnit`. For a quantity edit, send `medicationDetails.quantityText`
and `medicationDetails.dispenseUnit` in the full details object.

For a write with `medicationDetails`, supply the full details object. A null
member clears that exact value. On a same-product medication update with unchanged
dosage text, omitting `components` preserves the original ingredient list exactly,
including unreadable historical text. After a product or dosage change, supply the
ingredients for the new regimen. Explicit `"components": null` or `"components": []`
clears the list. XML clients can send `<components/>` to clear it. A legacy integer quantity or strength echoed
alongside exact values must agree with the legacy projection. A write that
omits the object retains the legacy contract. Clients can keep using the
existing fields. A fractional quantity has an empty legacy integer projection. Quantity text accepts up to
1,024 characters and the dispensing unit accepts up to 50. Dosage text and the serialized
component list must fit the database's UTF-8 `MEDIUMTEXT` capacity. Overlong input is
refused before a write. In JSON and XML, an omitted refill count preserves the stored count and an
explicit zero records no refills. On a native medication, a default read can represent
an unknown dose bound as zero. A default edit of the same product preserves the
underlying null when the client returns that zero. A detailed read of a native
medication represents an unrecorded top-level `takeMin` or `takeMax` as JSON
`null` or an omitted XML element. Omitting either top-level bound or sending
`null` preserves its stored value on a same-product update. A new prescription
or a product change stores an omitted bound as unrecorded. A write with
`medicationDetails` can explicitly set the bound to zero.

A provider can copy a historical favourite with one recorded dose bound.
Read it with `GET /rx/favorites`, change `favoriteName`, and
post the returned object to `/rx/favorites`, including its original ID. Both the
default and detailed reads support this copy. The saved copy retains the original
missing bound and any ingredient information omitted from the default response.
If the original belongs to another provider, the returned fields have changed, or
two positive bounds are reversed, the request returns HTTP 400 with
`INVALID_RX_DOSE_RANGE`. To change the regimen, supply reviewed dose bounds.
The detailed response computes `componentDataComplete` and `componentDataInvalid`
from the stored ingredient list. A client can omit these flags when copying a
favourite. Changes to an ingredient name, strength or unit require reviewed dose bounds.

Adding a saved prescription or a staged card to favourites returns HTTP 409 when
the written instructions specify refills and the structured refill count is
missing. Confirm the count, including zero, before saving the favourite. A missing
count can remain missing when the directions contain no refill count.

## Saving one medication

For `POST /rx/new`, a storage or commit failure can produce HTTP 500 with a medication response containing `success=false`. The database may already have committed the medication. Review the patient’s current medications and history before retrying.

## Issuing a prescription

`Repeats:3.` and `Repeats:3!` each specify three refills. When the recorded count
agrees, the issued prescription prints the count once and keeps any substitution
restriction, limited-use code and pharmacy notes. A labelled numeric value such
as `Repeats:3?`, `Repeats:3 or 4` or `Repeats:3.5` requires reconciliation
before issue. Medication history preserves the original wording for review.

`POST /rx/prescribe?demographicNo=...` retains its existing response shape. The prescription header, earlier medication replacements and source-medication archive changes now share the manager's transaction. Every input and stored source must belong to the prescription patient. A mixed-patient batch is refused before the header is created.

A medication field that exceeds storage capacity returns HTTP 400 with `RX_FIELD_TOO_LONG`. A non-finite dose or a recorded minimum above the recorded maximum returns HTTP 400 with `INVALID_RX_DOSE_RANGE`. Correct the submitted fields before retrying. The response omits the submitted prescription text.

A successful response includes the prescription and medication IDs after the manager transaction has committed. Existing validation refusals retain `success: false`. When unchanged historical directions cannot be reconciled with a proposed quantity or repeat change, the update and batch endpoints return `success: false` with a reconciliation message. A newly written dispensing line must agree with the proposed quantity and repeats, including when a client edits both the directions and structured dispensing fields. An explicit written refill count requires a structured count on issue. A client may still omit repeats when there is no written count. A copied quantity-and-repeat pair can be updated alongside a change to the directions. A new prescription or edit that introduces contradictory dispensing fields returns HTTP 400 with `CONFLICTING_RX_DISPENSING_FIELDS`. Either refusal occurs before a prescription is issued or the source is archived. A null write result after writes have begun throws `PrescriptionWriteException` across the transaction proxy; only after rollback does the resource translate it to the legacy failed response. This is distinct from a normal return that could commit earlier writes.

Changing the Long Term checkbox on a CDS-imported prescription updates the existing chart row and records the old and new flags in the audit history. Its original import receipt still establishes the dispensing unit. An older copy with no matching receipt continues to require review.

A favourite carries its original refill count when it is saved, edited, or used for a new prescription. An unrecorded count stays blank through the editor and REST. An explicitly recorded zero means no refills.

For `POST /rx/prescribe`, unexpected storage or commit exceptions propagate through the REST error handler. Clients receive an error response. A 5xx response, timeout, disconnected response, or response-conversion failure can mean the outcome is unknown. A commit acknowledgement can be lost after the database commits; even an attempted rollback cannot undo that committed work. Exception class alone cannot tell a remote client whether the write exists.

Do not automatically retry an uncertain prescription save. The legacy operation has no durable idempotency key, and retrying may create a second prescription and medication set. Retain the patient, provider, submission time and submitted medication details for reconciliation. An authorized caller can inspect `GET /rx/prescriptions?demographicNo=...` and the patient's current medication/history views. Compare the returned prescription/medication IDs and contents before deciding whether another write is necessary. If concurrent or similar prescriptions make the outcome ambiguous, require clinical reconciliation; absence in an incomplete/stale list is not proof of rollback. Never reconcile through logs containing clinical text or by granting another patient's access.

Known validation/authorization refusal permits correction of that request; a confirmed rolled-back write can be submitted as a new attempt. Rebuild the transfer objects from fresh chart data rather than reusing mutable in-process objects from the failed transaction. Do not advertise exactly-once delivery or infer idempotency from transaction atomicity.

Native qualification uses the actual Rx manager transaction annotations and production prescription/medication DAOs on generated, Ontario and BC MariaDB schemas. The legacy prescription text-header renderer and audit sink are isolated in these transaction fixtures and retain their separate tests. The cases check successful commit, rollback of a header/replacement/source archive after a late write refusal, and independently injected acknowledgement failures before and after the physical JDBC commit. The two commit-failure cases deliberately have the same outward exception while observing opposite durable outcomes. The manager never retries the non-idempotent write automatically.

## Imported dispensing units and historical prescriptions

The dispensing unit describes the quantity supplied. The administration unit describes a dose. Earlier CDS importers sometimes copied the administration unit into both fields. CARLOS keeps the original prescription row, its wording and the import receipt exactly as recorded.

Native CARLOS and OSCAR 19 prescriptions use the authored dispensing unit. A missing unit stays absent. Orders without a plausible archived CDS ancestor need no import-ledger query. A native copy of an imported prescription uses its history. Competing plausible source prescriptions leave the unit unconfirmed, even if an independent prescription was issued between them. For CDS imports with a recorded dispensing unit, CARLOS reads the patient's finalized medication receipts in one query. This includes rows whose administration unit changed after import. An independently supplied dispensing unit stays available. A sealed preparation can confirm the sender supplied a dispensing unit. An authenticated baseline can distinguish a subsequent change. A proven historical copy has no effective dispensing unit. Missing, damaged, duplicated or contradictory evidence leaves the unit unconfirmed.

A detailed REST renewal of an eligible imported medication keeps the source drug ID and uses today as its start and written date.
CARLOS applies the recorded treatment duration in days, weeks, calendar months or calendar years.
Each repeat uses its recorded refill duration in days when supplied, or the original course otherwise.

When the course cannot establish a calendar end date, the draft leaves `endDate` open, sets `medicationDetails.endDateRequired` to `true`, and prompts the prescriber to choose a date.
Return the draft with its exact details and the selected `endDate`.
Submitting the marked draft without an end date to `/rx/prescribe`, `/rx/update` or `/rx/new` returns `success=false` and the same prompt before writing.
On `/rx/prescribe` and `/rx/update`, an older client can omit the prompt field. When it submits both issue dates and leaves the end date open, the server checks the imported source and refuses the write if its end date does not cover the submitted start.
The server rechecks the patient, source version, currentness, authority, dose and dispensing evidence before replacing the active row.
The archived source retains its wording and the new order is native.

The renewal draft carries the recorded dispensing interval, quantity per refill and refill duration through reissue.
Omitting one on a detailed same-product edit keeps its source value.
An explicit count of zero is preserved.
A verified historical copy can be renewed without adding the administration unit to the new prescription quantity.
An unconfirmed unit returns HTTP 409 with the header `X-Carlos-Rx-Review: dispensing`.
Review the original wording and reconcile the order before prescribing.

BPMH omits an unconfirmed unit from the chart quantity and flags it for review.
Saving that drug as a favourite also requires reconciliation.
A verified replay of the same import checkpoint preserves the original unit decision.
Distinct or conflicting receipts still require review.

The CDS 4 whole-chart export continues to refuse charts with retained source fields that it cannot carry.
Use CDS 5.2 for a complete export of those charts.
An eligible CDS 4 archive omits a verified copy from the standard quantity and archive dispensing unit.
An unconfirmed original is carried separately in `ArchiveRegimen.unconfirmedDispenseUnit`.

An eligible CDS 4 archive carries the ordered ingredient names, individual strengths and units.
Reimport checks the medication identity and standard strength before restoring the list.
When only a standard strength is available, its amount and unit must agree with the first recorded ingredient.
If either differs, or if the archived list conflicts with other source evidence, CARLOS withholds the ingredient list from the imported prescription and flags the medication for reconciliation.
The original archive remains available for review, including any unreadable ingredient text.
A clinician also needs to review original notes moved out of the standard Notes field to fit a long medication name.

Detailed REST lists can include imported chart rows. Their `medicationDetails` include the original `cdsCurrentness` and `cdsDoseText` and indicate whether reconciliation is needed. A source-backed list links to the protected original medication fields in `cdsSourceFields`. Imported calendar anchor dates are omitted. A dose the legacy numeric fields cannot represent retains the existing CDS compatibility refusal. Ordinary legacy list and replacement protections continue to apply.

A CDS 5.2 current-source carrier can explicitly record the dispensing unit as absent when only the administration unit changed. An original-source carrier must match the original dose to claim a historical copy.
