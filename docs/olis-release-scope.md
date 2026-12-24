<!--
Copyright (c) 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# OLIS in release 2026.08: what is offered

This page corrects the
[OLIS traceability matrix](security/cleanroom/track2-olis/olis-v4.4-traceability-matrix.md) for release 2026.08. The
matrix is part of a sealed provenance package, which is not edited after it is merged. Where the two differ, this page
is right.

## Offered

The manual patient search over FHIR R4, with consent override, import into the inbox, PDF and nomenclature upload.

OLIS does not send the discipline of a test. The result list takes it from the test request nomenclature, so it reads
"Not stated" until an administrator has uploaded that list.

## Not offered

- The HL7/SOAP connection.
- Automatic and manual polling, which runs on that connection only.

The code builds HL7 v2.5.1 `QBP^Znn^QBP_Q11` messages in a WS-Security envelope of its own. The Ontario Health *OLIS
Interface Specification* (`R01.33`) defines neither. It asks for HL7 v2.3.1 `SPQ^Znn^SPQ_Q08` queries, signed with
PKCS#7 and carried as `SignedRequest`/`SignedData` in a `HIALRequest`. A reply in the published signed form
(`ERP^Z99` in `SignedResponse`/`SignedData`) cannot be opened, so no result can arrive this way.

## How it is closed

`OlisFeatureAvailability.isHl7TransportOffered()` is a constant `false`. No property or setting opens it.

| Place | What happens |
| --- | --- |
| Server start | The polling scheduler does not start and reads no table. |
| `admin/olis/settings` | Leaves the HL7 and polling fields out and says that both are not part of this release. |
| `admin/olis/settings/save` | Stores the HL7 switch as off and keeps the other stored HL7 and polling values. A polling target is not needed. |
| `admin/olis/pollNow` | Runs nothing and says so. |
| `olis/search` | Offers FHIR only, and says so when FHIR is switched off. |
| `olis/query` | Refuses every transport but FHIR before anything is sent or logged. |
| `OlisCredentialVaultService` | Does not hand out the SOAP credentials. |

The HL7, SOAP and polling classes, their tests, the tables and the stored values stay for the project that builds the
published format against the provincial test system.

## Rows of the matrix that read differently

| Row | In release 2026.08 |
| --- | --- |
| Governing standards | The interface specification is `R01.33` with the format above, not `R01.32` with HL7 v2.5.1 and WS-Security. It is not met. |
| OLIS01 | mTLS and WS-Security for HL7 are closed. ONE ID and the gateway for FHIR R4 are in use. |
| OLIS02 | Search over FHIR R4 only. The `Z01` to `Z50` query builders are closed. |
| OLIS03 | Not offered. |
| OLIS04 | Consent override over FHIR only. The HL7 inline override is closed. |
| OLIS05 | `RSP^K11` replies cannot arrive. Results from FHIR and stored HL7 results are read as described. |
| Conformance fixtures | The `RSP^K11` and SOAP fixtures are synthetic and do not follow the published format. A passing test of a closed class is not evidence of conformance. |
