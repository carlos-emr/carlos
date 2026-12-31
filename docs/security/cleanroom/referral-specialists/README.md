<!-- Copyright (c) 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->

# Referral specialists (#7449)

## Contract and provenance

The implementation uses the issue's functional specification, the release
tests, Struts routes, DAO and model APIs and black-box action responses.
The implementer did not read either retired implementation. For the response
fixtures, the release classes at `4fd5efbe2b` were compiled and invoked via
the Struts servlet context with Spring mock requests and responses. The
service double returned one synthetic specialist (9001) with a fixed update
time of zero milliseconds since the epoch. The test recreates that input.

The release changed consultation access in `da2b007d64` after #7449 was
written. The consultation form posts `id` to `getProfessionalSpecialist`.
Require consultation read (`_con`) and return just firstName, lastName,
streetAddress, annotation (strings or null) and eformId (integer or null).
The form needs the annotation and eForm even for a non-admin clinician.
Never include private phone numbers here.

## Save

Require `_con` write before any DAO call. A null, blank or zero specialty
leaves service assignments alone. Otherwise validate one to nine decimal
digits and require an existing active service before writing. Reject malformed
values with IllegalArgumentException ("Invalid consultation specialty") and
missing or inactive services with "Consultation specialty is not active".
The add-specialist action reports HTTP 400 for either refusal. Insert records
without an ID and merge existing records. In the same transaction add the
(service ID, specialist ID) pair only if absent. Preserve other assignments,
phone handling and caller-visible generated IDs.

## Lookup and search

Keep both existing Struts mappings and their GET and POST parameter handling.
The two golden files in `src/test/resources/referral-specialists/` specify the
complete JSON shapes, including nulls, derived names, contact fields, address
array and numeric lastUpdated in epoch milliseconds. Compare as JSON trees.

- `searchProfessionalSpecialist` requires `_admin` read before inspecting the
  keyword. A non-empty `keyword` (including whitespace) goes unchanged to
  the DAO search with a second `_con` read check. Return the full ordered
  array, including `[]` for no matches. Only this route exposes private fields.
- Both methods return HTTP 200 with no body for absent or empty parameters.
  A missing specialist also yields no body. Non-empty results use UTF-8 JSON.
  Replace the old NumberFormatException for malformed or overflowing IDs
  with HTTP 400. Return Struts NONE after handling the response.
- Deny missing privileges with SecurityException and the message
  `missing required sec object (_con)` or `missing required sec object (_admin)`
  for the standard 403 handling, including at the service boundary.
- Only the two mapped methods are needed. Static .json paths are excluded by
  Struts and the old editor URL is outside this change.
