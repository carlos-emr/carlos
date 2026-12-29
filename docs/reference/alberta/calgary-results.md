# Calgary laboratory results

> **Clean-room functional specification** · OSCAR Pro, Juno and Spring Boot · O, J and B
>
> Draft for independent implementation. See [scope and conventions](README.md)
> and the [Alberta public documentation comparison](alberta-results.md).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. Scope and interface

Calgary Laboratory Services (CLS) reports contain one or more orders and
observations. A filler number identifies an order at the receiving laboratory.
An accession groups related work. The identifiers can differ between versions.

- **FR-CL-1** Accept `uploadCLS` with text arguments `file_name`, `contents`
  and `oscar_provider_no`. The SOAP result is a string containing JSON.
  On success return numeric `success` 1, empty `message` and `audit` text.
  On import failure return 0, an explanatory message and empty audit.
  O offers a dedicated CLS upload. J and B accept this operation through
  [Alberta Health Services intake](ahs-results.md).
- **FR-CL-2** In O reject an already uploaded file with identical content
  even under another name. Start a new report at a new message header or a
  subsequent patient segment. Reuse the latest header for patients sharing it.
  A report that cannot be read back fails the upload. No guarantee of full
  batch rollback or cross-file clinical deduplication follows.

## 2. Reading a report

### OSCAR Pro, HL7 2.3 observation results

- **FR-CL-3** Use PID-2.1 as health number, PID-2.4 as authority and MSH-4
  as sending facility. For a name supplied together in PID-5.1, take text
  before a comma as family name. With no comma treat the whole value as
  family name. For multiple words after the comma use the final word as
  middle name and the preceding words as given name.
- **FR-CL-4** Take report observation time from the first OBR-7. Retain each
  result's own parent collection time. Prefer ORC-15 for effective time,
  falling back to OBR-14. Prefer ORC-5 for order status, then OBR-25.
  Keep distinct OBR-4 headings, attach each note to its order or observation
  and show the first order’s comments before results in the viewer.
  Printed order comments follow results.
- **FR-CL-5** Present the test description (OBX-3.2), first value (OBX-5),
  units (OBX-6) and reference range (OBX-7). Treat C, H and L in the first
  abnormal flag (OBX-8) as abnormal. Interpret OBX-11 C, F and P separately
  as corrected, final and preliminary regardless of case. Retain unfamiliar
  status codes when reading. Exclude DNS, TDIS and unnamed observations
  from ordinary displayed and printed result rows. Count only final
  observations in the final count.
- **FR-CL-6** For an entirely TX report provide room for narrative output.
  A numeric observation requires structured presentation. Printed results
  retain collection time and status in both modes. Structured printing
  includes flags, ranges and units.
- **FR-CL-7** A Y in ZPD-3.1, ignoring case, shall display a prominent
  explicit-consent warning in the report viewer. The warning alone provides
  no evidence of enforced access restrictions, including print and export.

## 3. Related reports and updates

- **FR-CL-8** For ordinary CLS use OBR-20 as accession and OBR-3 as filler.
  In O find reports with the same nonempty accession. When only the selected
  report matches, also look for the same filler. In the viewer and PDF include
  related reports with filler numbers different from the selected report's.
- **FR-CL-9** In J and B associate an incoming CLS report with the previous
  accession if the filler is unchanged. For matching feed types show the new
  groups and carry forward absent groups with their observations and notes.
  Account for the filler namespace. A report of only TX or ST values without units, ranges or
  abnormality can be presented as narrative.
- **FR-CL-10** For J and B CLS diagnostic imaging, use OBR-3.1 for accession
  and OBR-20 for filler. Present narrative results. When an accession already
  exists for that feed, admit a correction (OBR-25 C) and skip a further
  non-correction.

## 4. Verification

| Case | Fixture or action | Expected result |
| --- | --- | --- |
| V-CL-1 | Submit an accepted file, then a malformed one. | Responses distinguish 1 with audit from 0 with an explanation. |
| V-CL-2 | O file with two patients sharing a header. Resend only under a new name. | Two separate reports on first upload. Second upload fails as duplicate. |
| V-CL-3 | O names `Example,One Two` and `Example` | First has given One and middle Two. Second has no inferred given name. Authority stays separate from number. |
| V-CL-4 | O two orders with different collection times and separate observation notes. Omit ORC-15 and ORC-5. | First collection sets report time. Each result retains its own time and notes. Effective time and order status use the fallback fields. |
| V-CL-5 | O one critical final, one unflagged corrected and one preliminary result. Add DNS and TDIS rows. | Only the first is abnormal and counted as final. The correction is visible. DNS and TDIS rows are suppressed. |
| V-CL-6 | O print all TX, then TX plus numeric with units. | Both show timing and status. Mixed output includes structured units and range. |
| V-CL-7 | O vary consent marker from lowercase y to absent. | Only y triggers this warning. No consent decision is inferred. |
| V-CL-8 | O same accession, two different fillers, then a second version of one filler | Verify companions in both viewer and print without appending the selected filler as a companion. |
| V-CL-9 | J/B initial groups A and B. Update only A under a changed accession with the same filler. | Updated A and prior B with B's notes. Repeat with different namespaces to test separation. |
| V-CL-10 | J/B imaging report, repeat final, then corrected with same accession | First and correction admitted. Repeat final skipped. |

## 5. Clinical review

Use synthetic data and a single patient per version family. Before any live
use, require independent patient and sender checks for joins and confirm
privacy controls on every output. See [patient and recipient matching](routing.md).
