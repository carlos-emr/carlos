# Alberta identifiers on laboratory orders

> **Clean-room functional specification** · OSCAR Pro · O
>
> Draft for independent implementation. See [scope and conventions](README.md)
> and the [Alberta public documentation comparison](alberta-results.md).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. Purpose and scope

Convert the Alberta portion of a newly constructed electronic order into the identifiers
expected by the receiving laboratory. An Alberta address, Alberta coverage and
an order submitted from Alberta are three different facts. These profiles cover
the first two. They establish neither order acceptance nor service availability
in Alberta.

## 2. External interface

The input is an electronic form with named fields. A previously saved request
can bypass conversion. For Dynacare, include the first copy recipient only with
a nonblank copy provider ID. For Excelleris, select the BC order with
`M_ExcellerisEOrderType=BC`. Omitting the selector defaults to Ontario.
An Alberta address alone cannot select the BC profile. Assume other required fields
are valid. The output under test is the order presented for transmission or a
conversion failure. A health insurance number (HIN) is text. An object identifier
(OID) names a particular identifier system.

## 3. Requirements

### Dynacare

- **FR-DY-1** For each participating address (copy recipient, ordering practitioner,
  patient), require both province and postal fields. A missing field or null value
  shall fail conversion for that party. Trim surrounding whitespace on submitted
  values. An existing empty string remains distinguishable from an absent field.
- **FR-DY-2** Resolve each Canadian address independently. A recognized province
  takes precedence over the postal code. Accept `AB` and `Alberta` without regard
  to case and emit `AB`. When the province is empty or unrecognized, a postal
  code starting with `T` or `t` shall yield `AB`. Failure to resolve both sources
  shall stop conversion. This fallback uses only the initial character.
- **FR-DY-3** For an Alberta patient address, identify the patient's health
  number with abbreviation and type value `CANAB` and type `2`. Keep the
  trimmed number and version separate. Preserve internal spaces and leading
  zeros. Represent each missing number or version as empty at this boundary.
  A practitioner's address shall have no effect on the patient's identifier.
  In the patient entry of `Parties`, the `PartyIdentifiers` entry carries
  `Identification` (HIN), `SubIdentification` (version), `IdentifierAbbreviation`
  and `IdentifierTypeValue` (both `CANAB`), and `IdentifierType` (string `2`).

### Excelleris, British Columbia order with another province paying

- **FR-EX-1** In the other-payer category (`P_billto_other`), recognize the
  trimmed payer selection `Out of Province` in `P_billto_other_text_1`.
  Use the province selection in `P_billto_other_text_2` exactly as supplied.
  Only `AB` selects Alberta. An unrecognized abbreviation shall fail conversion.
  When multiple choices are present the priority is MSP, ICBC, WorkSafeBC,
  self-pay, then other.
- **FR-EX-2** For Alberta coverage, produce an official health identifier with
  system and type coding system `2.16.840.1.113883.3.1772.1.3`, type code and
  text `hc`, and assigner display `AB`. Trim the submitted HIN and remove
  all ordinary spaces, including those separating a version suffix. Keep other
  characters. A missing HIN gives an empty identifier value at conversion.
- **FR-EX-3** Also produce an official payer identifier with system
  `2.16.840.1.113883.3.1772.1.508`. Use `Out of Province` as the type coding
  system and `AB` as the code, value and assigner display. This identifier
  conveys the jurisdiction independently of the patient's number.
- **FR-EX-4** On the corresponding FHIR ServiceRequest, include the extension
  `https://api.excelleris.com/2.0/eorder/servicerequest-payertype` with coding
  system `https://api.excelleris.com/2.0/eorder/ValueSet/payer-type` and code
  `Out of Province`.

## 4. Verification

Use a synthetic form and inspect the outbound representation offline. Vary one
party at a time, keeping unrelated fields valid.

| Case | Input | Expected result |
| --- | --- | --- |
| V-DY-1 | Omit province with postal `T`, then supply an empty province. Repeat for each address. | Missing fails. Empty resolves to AB. Omitting postal even with AB fails. |
| V-DY-2 | Province ` alberTA ` with V prefix, BC with T prefix, unknown with t prefix, unknown with X prefix | AB, BC, AB, failure respectively. |
| V-DY-3 | BC practitioner and AB patient with HIN ` 00 42 ` and version ` Q ` | Patient has CANAB, type 2, number `00 42` and version `Q`. Omit both values and verify two empty values. |
| V-EX-1 | BC resident, other payer, out-of-province selection with `AB`, then `ab` and `AB ` | First selects Alberta. The latter two fail. Selecting MSP as well removes the Alberta selection. |
| V-EX-2 | Alberta payer, HIN ` 00 42 Q `, then absent HIN | Health identifier in the Alberta system has value `0042Q`, then empty. Both identify AB as assigner. |
| V-EX-3 | Same payer, two distinct HINs | Each order also has the same payer identifier ending in .508 with value AB. Neither uses the HIN for this field. |
| V-EX-4 | Generate a BC order with Alberta as the other payer, then omit the BC selector. | First request carries the out-of-province extension. The second follows Ontario rules. |

## 5. Deployment questions

A syntactically convertible order can still contain an empty HIN or conflicting
address and coverage. Confirm current partner rules for these cases, missing
payer details and conflicting selections before enabling delivery. No outcome
here verifies eligibility or authorizes transmission.
