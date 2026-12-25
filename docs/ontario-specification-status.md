<!--
Copyright (c) 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Ontario specifications in release 2026.08: corrections to the traceability matrices

The traceability matrices for HRM, OLIS and eReferral are part of sealed provenance packages, which are not edited
after they are merged. This page lists the rows that read differently in release 2026.08. Where a matrix and this page
differ, this page is right.

None of these features has been certified. A passing automated test shows what CARLOS does with the test data; it is not
evidence that OntarioMD or Ontario Health has accepted it.

## Hospital Report Manager (HRM)

Matrix: [`hrm-v4.3-traceability-matrix.md`](security/cleanroom/track2-hrm/hrm-v4.3-traceability-matrix.md)

| Row | In release 2026.08 |
| --- | --- |
| HRM02, character sets | A report that is not valid UTF-8 is read as windows-1252 when a byte from 0x80 to 0x9F occurs, otherwise as ISO-8859-1. A UTF-8 byte order mark is accepted. |
| HRM04, practitioner matching | The college in the address counts even when `OMD_match_using_OLIS_identifier_type` is off. A provider record without a licence type stays eligible in that case. Active records come before inactive ones. If several still fit, the report stays unassigned. |
| HRM05, status banners | `S` is signed and has no banner. `C` is cancelled ("null and void" in HRM 4.3, data element 77). `P` is preliminary. `D` and any other code get a neutral notice to check with the sender, because HRM 4.3 does not define them. HRM has no code for an amended report: a changed report arrives as a new version with status `S`. The words and codes `X`, `A` and `F` do not occur in HRM messages and are read only for rows from other sources. |
| Fixture `fake-hrm-version-amended.xml` | A changed and signed (`S`) later version with the same facility report number. |
| Fixture `fake-hrm-version-cancelled.xml` | A cancelled (`C`) later version with the same facility report number. |

## Ontario Laboratories Information System (OLIS)

Matrix: [`olis-v4.4-traceability-matrix.md`](security/cleanroom/track2-olis/olis-v4.4-traceability-matrix.md)

[OLIS in release 2026.08](olis-release-scope.md) says what is offered and corrects the rows on transport, search and
polling. These rows differ as well:

| Row | In release 2026.08 |
| --- | --- |
| OLIS04, patient consent | In a message from OLIS the consent marks are `ZPD.3` and `ZBR.1`; `ZBX` has no block indicator. Such results stay readable and are marked. The warnings 320 and 920 are read from every repetition of `ERR.1`. They are notices: OLIS has already left out what it withholds, so what it returns beside them stays readable. An override is read only from the `ZCO` segment of a CARLOS copy, or from a copy in the earlier layout. |
| OLIS05, provincial segments | They are read at the published positions. `OlisHl7Layout` recognises the two layouts that CARLOS wrote itself. The organism on sensitivity panels, the collector's comment and the test method are read and shown. |
| Fixtures `hl7-rsp-k11-dsc.hl7` and `hl7-earlier-copy-consent-block.hl7` | These use the earlier CARLOS layout, not the published one. The published layout is tested with the `hl7-published-*.hl7` files, and stored CARLOS copies with the `hl7-stored-copy-*.hl7` files. |
| Fixtures `hl7-consent-block-320.hl7` and `hl7-consent-block-920.hl7` | The published answer (`ERP^Z99`, HL7 2.3.1) to a query whose results OLIS withholds: the code is in `ERR.1.4.1` and no report follows. |

## eReferral and eConsult

Matrix: [`ereferral-econsult-smart-traceability-matrix.md`](security/cleanroom/track2-ereferral/ereferral-econsult-smart-traceability-matrix.md)

| Row | In release 2026.08 |
| --- | --- |
| Outbound PCCG and direct partner transport | CARLOS sends only to an HTTPS address of the partner, with the credential entered in the eReferral settings. Sending through the provincial gateway (PCCG) is not available, and the settings refuse such a path. |
| FHIR R4 Direct Messaging | The answer that a patient needs to be seen is read under the published addresses of the Ontario guide 0.11 and the pan-Canadian guide 1.0.0-TU. It is stored, and shown on the referral and in the workqueue. |
| Mandatory revocation | Revocation also erases `appointments_json`, the appointments that a partner sent. |
| Ontario Flyway migration | `on/V1.0.59.116__store_ereferral_appointments.sql` belongs to this feature as well. |
