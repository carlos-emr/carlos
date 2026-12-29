# Alberta identity and billing fields in chart transfers

> **Clean-room functional specification** · Juno · J and B
>
> Draft for independent implementation. See [scope and conventions](README.md)
> and the [Alberta public documentation comparison](alberta-transfers.md).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. Purpose and scope

Describe the Alberta portion of a chart transfer in the CoPD format. Test the
converted record before any patient merge, billing or external submission.
Address province, health coverage issuer and patient number can differ.

## 2. External interface

Inputs are the source product and an HL7 transfer with patient identifiers
(PID-3), a patient address (PID-11) and optional Alberta billing segments
(ZBA). PHN means personal health number. ULI means unique lifetime identifier.
The output is a candidate patient record and any conversion diagnostics.

## 3. Requirements

- **FR-IM-1** For Mediplan require a family name and given-name information in
  the first patient name. J can count a middle name alone toward this test.
  B requires the first given name. Select the first PID-3 repetition of type ULI
  for Mediplan and of type PHN for other sources. Compare the type in
  component 5 without case sensitivity. Take component 1 as text. Leave the
  number absent if no matching type exists.
- **FR-IM-2** Derive the health card jurisdiction separately from the first PHN
  repetition, including for Mediplan. Read the namespace of the assigning
  authority in component 4. Map `ACP`, `ACPS`, `ADA` and `AREG` to `AB`.
  Other namespaces of at least two characters contribute the first two
  characters unchanged. An absent PHN, absent authority or shorter namespace
  leaves jurisdiction unset. Preserve the province of the first address
  independently.
- **FR-IM-3** For Med Access remove hyphens from practitioner identifiers
  (XCN-1 and ZBA-29). Preserve other characters at this normalization step.
  This requirement does not authorize editing patient numbers or stripping
  punctuation from other sources.
- **FR-IM-4** In each numbered ZBA segment check a supplied business
  arrangement (ZBA-31) for numeric input. Med Access and Wolf trim outer
  whitespace. For an unparseable value the historical conversion substitutes
  zero and records a diagnostic tied to the segment and its set ID (ZBA-1).
  A missing field is distinct from a rejected value.

## 4. Verification

Assume otherwise complete synthetic records.

| Case | Stimulus | Expected result |
| --- | --- | --- |
| V-IM-1 | Supply ULI `001`, phn `002` and PHN `003`. Repeat with no ULI and then with no family name. | Mediplan selects `001`, then no number, then no candidate. Med Access initially selects `002`. With family and middle names only, compare J accepting a candidate with B rejecting it. |
| V-IM-2 | BC address with each named PHN authority. Repeat with `ONX`, `A` and a ULI alone. | Address remains BC. Card jurisdiction is AB for each named authority, then ON, unset, unset. |
| V-IM-3 | Med Access practitioner `00-2-4` and referral `1-23`. Include a hyphen in the patient identifier. | Practitioner becomes `0024`, referral becomes `123`. Patient identifier is unaffected by this rule. |
| V-IM-4 | Wolf segments 1, 2 and 3 have ` 001 `, `bad` and no arrangement. | First keeps `001`. Second produces zero with a diagnostic for 2. Third has no invented arrangement. |

## 5. Limits

A conversion result does not establish a valid Alberta identifier or a paid
claim. A proposed safeguard is to hold records with substituted numbers for
review before financial use. Confirm current transfer specifications and
duplicate-patient policy separately.
