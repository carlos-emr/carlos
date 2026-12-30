# Alberta Health Services result intake and revisions

> **Clean-room functional specification** · Juno · J and B
>
> Draft for independent implementation. See [scope and conventions](README.md)
> and the [Alberta public documentation comparison](alberta-results.md).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. Scope

An authorized sender delivers one or more HL7 reports. The operator needs
to distinguish file acceptance, individual report admission, clinical status
and [inbox delivery](routing.md). See also [Calgary versions](calgary-results.md).
The profiles below are historical compatibility targets. They do not establish
certification by Alberta Health Services (AHS).

## 2. Interface and feed selection

**FR-AH-1** Accept the same three text inputs and success, message and audit
contract as [FR-CL-1](calgary-results.md) under SOAP operations `uploadAHS`,
`uploadCLS` and `uploadCLSDI`. Examine each message independently. A rejected
format yields an import error. A recognized report that fails its admission
rule can be skipped while the file succeeds. A file acknowledgment gives no
count of charts updated.

**FR-AH-2** Classify by event, HL7 version, sending application (MSH-3) and
sending facility (MSH-4). Changing the upload label alone shall not change
the report family. The table lists positive matches. An unmatched combination
must not be assumed to be a Connect Care report. ORU denotes an observation
result, ORM an order message and MDM a document message.

| Feed | Version | Event | Application / facility | Scope |
| --- | --- | --- | --- | --- |
| Calgary and regional observations | 2.3 | ORU R01 | OPEN ENGINE / AITL, CLS, DI, EI, GLS or PROV | J, B |
| Calgary imaging order | 2.3 | ORM 002 | OPEN ENGINE / DI | J, B |
| Connect Care cardiology, endoscopy, imaging | 2.3 | ORU R01 | CCCARDIOLOGY, CCENDO or CCIMAGING / AHS | J, B |
| Connect Care clinical document | 2.3 | MDM T02, T08 or T11 | CCDOC / AHS | J, B |
| Connect Care lab | 2.5.1 | ORU R01 | CCLAB / AHS | J, B |
| Connect Care order cancellation | 2.3 | ORM O01 | CCCARDIOLOGY, CCENDO, CCIMAGING or CCLAB / AHS | J, B |
| Connect Care provider communication | 2.5.1 | MDM T02 | CCCOMM / AHS | B |
| Meditech physician documentation | 2.3 | ORU R01 | PDOC / PHR- prefix | B |
| Rural imaging | 2.3 | ORU R01 | RAD / rural or NLHR- prefix | B |
| Rural lab | 2.3 | ORU R01 | BBK, LAB, MIC or PTH prefix / rural prefix | B |
| SpecimenGate | 2.2 | ORU R01 | SpecimenGate | J, B |
| Sunquest and CoPath | 2.3 | ORU R01 or ORM 002 | OADD / COPATH or SUNQUEST | J, B |

Rural facility prefixes are `AHR-`, `CHR-`, `DTHR-`, `ECHR-`, `PCHR-` and
`PHR-`. In ORM 002 both leading characters of the event are zeros. In ORM
O01 the first character is the letter O. A lab cancellation uses a different
version from its original Connect Care lab report.

## 3. Reading and revising results

- **FR-AH-3** For Connect Care, take the first complete patient identifier
  of type PHN or ULI in message order, ignoring type case. Require value,
  type and assigning authority. Use only the value as the health number.
  Retain other complete identifiers separately. An institutional identifier
  alone cannot supply the number.
- **FR-AH-4** Interpret Connect Care result status P or PA as preliminary,
  A or F as final, C as corrected and CA as cancelled. The compatibility
  fallback for an unmapped status is partial. Document completion codes
  have separate meanings, including PA for pre-authenticated and P for
  partial. A cancellation shall present a cancelled report with the earlier
  version identifiable and no invented measurement or units.
- **FR-AH-5** Preserve procedure and component code and description, service
  time and the Epic order identifier when available. Preserve comparators
  and ranges in structured numeric results. Distinguish text from embedded
  PDFs. For microbiology use ZBR-3 to identify susceptibility groups and each
  group’s OBR-26.3 to label its organism.
- **FR-AH-6** Distinguish a document addition (T02), edit (T08) and cancellation
  (T11). B also recognizes multiple attachments and recipients in a provider
  communication. No corresponding communication edit or cancellation was
  established. Treat imaging as narrative. The reviewed Connect Care imaging
  view suppresses abnormal flags and order and observation comments.
- **FR-AH-7** In B, distinguish rural lab reports by accession (OBR-20),
  health number and collection day (OBR-7). Show the original accession.
  Use message time (MSH-7) for service and collection time for specimen
  information. Keep child observations with their parent even when text
  and structured results coexist.
- **FR-AH-8** For B rural labs, order A means partial, P preliminary, F final
  and X cancelled. At observation level C means correction, D deletion,
  F final and P preliminary. The rural abnormal indicator uses A.
- **FR-AH-9** For B rural imaging and Meditech documents, present narrative
  results using the filler order, observation time and available end time.
  Distinguish imaging versions by procedure information and Meditech versions
  by order result status. The historical display labels X cancelled and
  other statuses final. Meditech identifies the first copy recipient as
  clinician.

## 4. Verification

| Case | Synthetic stimulus | Expected result |
| --- | --- | --- |
| V-AH-1 | Submit one new and one repeated non-corrected Calgary imaging report. Separately submit an unknown format. | First file can succeed with one admission. Unknown format fails. |
| V-AH-2 | Exercise each positive row. Change CCCOMM to version 2.3, then change CCLAB cancellation to 2.5.1. | Only matching profiles apply. J does not gain B's communication profile by using the same upload operation. |
| V-AH-3 | Incomplete PHN, institutional ID, complete ULI, complete PHN. Then omit the last two. | ULI value alone wins first. No health number in the second case. |
| V-AH-4 | Compare PA on ORU and MDM. Follow a final lab with correction and cancellation. | Preliminary versus pre-authenticated. Final, corrected and cancelled remain distinguishable without a zero result on cancellation. |
| V-AH-5 | Two distinct OBR-26.3 organism labels with ZBR-3 links to different panels, a less-than value and a PDF | Each panel stays with its organism. Qualifier retained. PDF available as document content. |
| V-AH-6 | Add, edit and cancel a document. In B send two attachments with CCCOMM. | Three document events retain their distinct meaning. Both communication attachments remain available. |
| V-AH-7 | Reuse one accession on another patient and again a year later. Supply different message and collection times. | Three distinct reports with the same visible accession. Timing and parentage retained. |
| V-AH-8 | Rural order A with corrected observation, then order P with deleted observation | Partial with correction, then preliminary with deletion. Order A alone does not indicate an abnormal observation. |
| V-AH-9 | Compare rural imaging and PDOC with X and F statuses. Change procedure on the imaging report. | Cancelled versus final. Distinct procedure versions and correct Meditech clinician. |

## 5. Clinical and operational questions

Before clinical use, verify current sender profiles, preservation of suppressed
comments, unknown status display, cancellation linkage and handling of malformed
organism references. A proposed safety requirement is a per-message disposition
for mixed files and a review queue for unresolved links. No atomic rollback
or automatic retry guarantee was established.
