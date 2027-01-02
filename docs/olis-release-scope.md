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

### Which health card a search needs

CARLOS asks OLIS for the Ontario health card number of the chart. A chart whose card type names another province or an
American state is refused before anything is sent, because OLIS would find nothing for that number. A chart with a blank
card type, or with `OT` (other), can be searched, because old charts hold many Ontario numbers that way. The consent
step is stricter: it needs `ON` as the card type.

### Which chart and inbox a report goes to

- A report goes into a chart on its own only when health number, birth date, sex and the letters of the last name agree
  (OLIS04.09). When both the chart and report identify the card issuer, it must also agree. A merged chart leads to the
  remaining chart only if its health number, issuer, birth date and sex do not contradict the report. Any other report
  waits for staff, and the lab page says what differs or is missing.
- An import into an open chart leaves out a report with another health number, birth date or sex. When only the last name
  differs, or a detail is missing, the page asks first. If the open chart was merged into another one, the
  results go into the remaining chart and the page names it. The user needs access to both.
- A practitioner is found by licence number, profession and province. A provider record without a licence type counts as
  a physician of Ontario; the OLIS settings page lists these records, so that an administrator can complete them.
- As with reports from a laboratory's own connection, the lab forwarding rules of each clinician apply, and somebody has
  to open the inbox. A report whose clinicians have all left goes to the patient's doctor, or to the unclaimed inbox.
  Whoever imports a report by hand gets it unread, whatever the own rule says.
- A correction inherits an earlier OLIS report's label and goes to its recipients only when the patient and
  placer group number match. If both reports name the organization that assigned the number, it must also match.
  If two laboratories have used the number for this patient, a copy that omits the laboratory stays separate
  from both. These checks also apply to replacing chart measurements and continue to apply after a chart merge.

### A report that arrives twice

A copy of a stored report is not stored again. It goes to the inbox of whoever asked for it, once, and the audit log
records it with the fields of OLIS06.03. If the stored report omitted the health card issuer, CARLOS keeps the first
copy that names it as a new version. This keeps a correction from a different province from replacing that result.

The same holds for a report that a laboratory also sends over its own connection, whichever comes first (OLIS04.04).
The two are the same report when they belong to one patient, have the same collection date and report number, and agree
in every value, unit, reference range, abnormal flag and result status. Unit case matters because `mIU/mL` and `MIU/mL`
have different scales. Charts that were merged count as one patient. A comment that only the second one has makes it
another report. OLIS puts characters before or after the number of some
laboratories, so the laboratory's number has to be a part of the OLIS number.

Every test name must match after CARLOS accounts for capitalization, spacing and known equivalents such as
“WBC” and “leukocytes”. The tests can appear in different orders. When a test has multiple readings, both copies
must give a distinct observation time for each reading and agree on the result at each time.

What stays apart, and is shown twice, because a result that nobody sees does more harm than one that is shown twice:

- a report whose copies write a unit, a range, a flag or a text differently (`H` and `HH`), or name a single test
  differently;
- a report with an attached file, a blocked result or an unfinished result;
- a report that is in no chart yet, or in the charts of different patients;
- a correction that only one of the two has. The other copy keeps its values and measurements until its own correction
  arrives;
- the next version of a report (a correction, or the final report after a preliminary one) from OLIS or from the
  laboratory when an earlier version from the same source is stored. It is stored even if the other source has already
  sent the same, because only this version replaces the earlier one and its measurements;
- a correction from GDML or MDS, because CARLOS reads the status "corrected" of these laboratories differently or not at
  all;
- a report from MDS that was received on another day than it was collected, because CARLOS stores the day of receipt.

A copy that OLIS released before a correction which is already stored is not stored again when the laboratory's copy
says the same. The correction stays the current version.

## Not offered

- The HL7/SOAP connection.
- Automatic and manual polling, which runs on that connection only.

The HL7 client implements the message formats in Ontario Health’s
[OLIS Interface Specification R01.33](https://www.ontariohealth.ca/digital/standards/data/lab/olis-hl7-v2-standard-r01-33).
It signs HL7 v2.3.1 `SPQ^Znn^SPQ_Q08` queries with PKCS#7 and sends them in `SignedRequest`/`SignedData` inside a
`HIALRequest`. It expects `ERP^Z99` or `TBR^Z98` replies in `SignedResponse`/`SignedData`.

Earlier tests compared messages with examples and schemas from the specification. The current tests use synthetic
queries and replies for the profiles and fields in §§10.2.4–10.2.5, including the fixed Z50 columns in Table 88.
A local HTTPS stand-in captures the SOAP request and returns signed test replies. The tests check the structure of
the envelopes and signed messages used in these scenarios (§§11.7.1, 11.7.2.2 and 11.7.7.2). They do not perform
general XSD validation or establish conformance. The connection stays disabled pending testing with Ontario Health.

Before an answer is read, its signature and the certificate of its signer are checked against the trusted certificates
of the OLIS settings, and it has to belong to the query. An answer that fails is refused with a category in the
transaction log: `REPLY_NOT_SIGNED`, `REPLY_ALTERED`, `REPLY_SIGNER_UNKNOWN`, `REPLY_SIGNER_EXPIRED` or
`REPLY_TRANSACTION_MISMATCH`. CARLOS does not look up whether a certificate was revoked, which the specification
recommends. The rows of a `TBR^Z98` answer (candidates for a patient's identity) are not shown anywhere yet.

## How it is closed

`OlisFeatureAvailability.isHl7TransportOffered()` is a constant `false`. No property or setting opens it.

| Place | What happens |
| --- | --- |
| Server start | The polling scheduler does not start and reads no table. |
| `admin/olis/settings` | Leaves the HL7 and polling fields out and says that both are not part of this release. |
| `admin/olis/settings/save` | Stores the HL7 switch as off and keeps the other stored HL7 and polling values. A polling target is not needed. |
| `admin/olis/pollNow` | Runs nothing and says so. |
| `admin/olis/alert/acknowledge` | Answers with status 404. The settings page lists no polling alerts. |
| `olis/search` | Offers FHIR only, and says so when FHIR is switched off. |
| `olis/query` | Refuses every transport but FHIR before anything is sent or logged. |
| `olis/consentDecision` | Records a refusal, and sends OLIS no withdrawal of an override over HL7. |
| `OlisCredentialVaultService` | Does not hand out the SOAP credentials. |

The HL7, SOAP and polling classes, their tests, the tables and the stored values stay for the project that tries the
connection against the provincial test system.

## Rows of the matrix that read differently

| Row | In release 2026.08 |
| --- | --- |
| Governing standards | The interface specification is `R01.33` with the format above, not `R01.32` with HL7 v2.5.1 and WS-Security. The code follows it, without a trial by Ontario Health. |
| OLIS01 | HL7 uses mTLS and a PKCS#7 message signature, not WS-Security, and is closed. ONE ID and the gateway for FHIR R4 are in use. |
| OLIS02 | Search over FHIR R4 only. The `Z01` to `Z50` query builders are closed. |
| OLIS03 | Not offered. |
| OLIS04 | Consent override over FHIR only. The HL7 inline override is closed. |
| OLIS05 | HL7 answers have the form `ERP^Z99`, not `RSP^K11`, and cannot arrive while the connection is closed. Results from FHIR and stored HL7 results are read as described. |
| Conformance fixtures | The `RSP^K11` fixtures under `src/test/resources/olis/conformance/` cover a different message format. The synthetic R01.33 scenarios live under `src/test/resources/olis/synthetic/`. |
