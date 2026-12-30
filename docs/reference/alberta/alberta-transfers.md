# Alberta chart transfers and reconciliation

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

[Comparison guide](README.md) · [Juno conversion profiles](patient-import.md) ·
[Registration](alberta-registration.md) · [Provider identity](alberta-providers.md)

The historical J and B cases select a **candidate** from a CoPD transfer.
Alberta's public documents address three different outcomes. The patient
summary should support continuing care, the migration should account for
what changed, and the custodian should retain an accessible record. Test
each outcome independently.

## Which standard answers which question?

| Source and status | Scope of evidence | Consequence for FR-IM-1 through FR-IM-4 |
| --- | --- | --- |
| HISCA medical summary, 2005, accepted in draft (T1 pp. 9–10) | A summary for use when the full chart is unavailable. Includes structured diagnoses, medications, allergies, test results, procedures, encounters and demographics alongside notes, care plans, journal entries and messages. Defers file format and excludes transmission, full conversion and archive access. | Identify the information needed for continuity. This publication cannot validate a particular HL7 repetition, local segment or vendor conversion rule. |
| HISCA primary care EMR minimum data set, 2013, accepted in draft (T2 pp. 14–16) | Reporting an identifier entails the corresponding type and assigning authority. | A candidate value alone loses context even if the number is correct. A minimum content draft supplies no vendor import contract. |
| HISCA stakeholder client standard, 2013, approved (T3 pp. 2, 13–17, 196–199) | Identity includes value, type, domain and assigning authority. Its revision history and tables distinguish terminology changes from provincial domains. | Check the sender's version and preserve all supplied components before reconciling individuals. |
| Alberta Netcare educational handbook and contracting checklist, 2015 (T4 §§5–7, T5 pp. 1–2) | Describe Transfer of Patient Data (ToPD), sample validation, retention and vendor responsibilities. Separate the referring practitioner list, billing and scheduling from summary migration. | Agree the scope of the extract, exceptions and archive. Validate any supplemental administrative exchange separately. |

The [provincial standards catalogue](https://www.alberta.ca/hisca-standards)
includes drafts. The document covers identify their status. This review
found no public provincial mapping that makes the observed CoPD variants
interchangeable with ToPD or establishes the cited ZBA behavior. Request
the applicable sender and receiver profiles before treating those conversions
as an exchange agreement.

## Where information can be lost

| Historical decision | Comparison with Alberta evidence | Proposed handling before use |
| --- | --- | --- |
| FR-IM-1 accepts different Mediplan names in J and B. | The [provincial registration comparison](alberta-registration.md) calls for verification of a documented identity. A middle name passing one input test cannot settle identity. | Preserve the supplied name components and aliases. Send unresolved or conflicting identity to review without silently dropping the chart. |
| FR-IM-1 selects the first ULI for Mediplan, otherwise the first PHN. FR-AH-3 uses another rule for a result. | In T3's revision history PHN was removed as an identifier **type** in 2012. ABPHN and ABULI still appear as **domains**. Alberta's use of PHN for an eligible person's ULI does not turn every sender's PHN into a ULI. | Retain every repetition with its source. Compare identifiers under the relevant version. If two values disagree, hold the patient link and any dependent result. Never invent the missing repetition. |
| FR-IM-2 derives the province from a different repetition and collapses several namespaces to AB. | T1 pp. 93–96, 319, 323 distinguish authority and domain. In T3 p. 198 ABH identifies the health authority for ULI and PHN. ACP denotes a professional college in that table. Its appearance in a sender's PHN namespace cannot by itself establish Alberta insurance. | Preserve the literal authority even if a prefix happens to produce AB. Obtain explicit mappings for ACP, ACPS, ADA, AREG and unfamiliar namespaces in each sender version. Keep the first address separate from the coverage decision. |
| FR-IM-3 removes hyphens for one sender's practitioner numbers. | T4 p. 7 places the referring physician practitioner ID outside the summary. It describes a separate address book or an H-Link list. | Retain original and converted values for review. Resolve the practitioner against the agreed source. Flag collisions and leading-zero changes. Do not apply the same conversion to a patient ID. |
| FR-IM-4 can turn a malformed business arrangement into zero. | Billing lies outside the handbook's described clinical migration (T4 p. 7). The [claims comparison](alberta-claims.md) requires separate evidence for a practitioner and arrangement. | Distinguish omitted, rejected, substituted and independently verified values. Preserve the segment reference and reason. Prevent an invented value from becoming a claim default. A clinical import may still be reviewed independently. |

## Proposed migration acceptance procedure

The handbook suggests sampling ten patients per physician, comparing
record counts and verifying attachments. The procedure below turns those
suggestions into testable checks and adds safeguards for corrections and
repeated attempts. It is a design proposal. Use fictional records for tests.

1. **Agree the scope.** Identify the custodian and responsible reviewers,
   outgoing and incoming systems and versions, transfer dates and the
   interval of edits between rehearsal and final extraction. List the
   clinical categories to move, those available only in the archive,
   supplementary files and who handles unresolved billing. Record how
   clinicians retrieve omitted history during the change (T4 pp. 7–8, T5).
2. **Establish a baseline.** Count charts and each included category at the
   source. For the sample record expected identity, key clinical facts,
   attachment count, type and owner. Include similar names, prior numbers,
   multiple identifiers, corrections and a patient without current coverage.
   Use all records in a smaller synthetic practice. Keep a separate account
   of the complete retention set.
3. **Review a trial import.** Follow each sampled item from source to extract
   to rendered destination. Confirm patient, field, date, author, units,
   status, document readability and whether searchable data became a
   document. Verify corrections and outstanding work with a clinician. A
   category omitted by agreement needs an accessible alternative. Obtain
   review before the full load (T4 pp. 8–9).
4. **Reconcile the final load.** Account once for each source item as
   transferred, explicitly excluded from active use, or outstanding.
   Explain splits, combinations and duplicates against the source references.
   Compare source, extract, accepted and exception totals for the same
   scope. Check archive counts separately. Test edits made after the trial,
   reprocessing and partial failures. A retry must not duplicate an accepted
   item or erase the earlier rejection.
5. **Resolve and record.** For every unexplained loss, wrong patient or
   unresolved clinical change, identify the affected scope, reviewer,
   corrective action and repeat check before accepting it. Retain the
   outgoing vendor's extraction description, incoming vendor's import
   description, comparisons, exceptions and clinical decision with the
   responsible practice (T4 p. 9).
6. **Prove continued access.** Retrieve a complete example and its audit
   history after disabling ordinary access to the old product. Check
   authorization, identity linkage, readability and retrieval for a
   successor custodian. A readable summary alone cannot satisfy this check.

### Retention discrepancy

T4 p. 8 discusses printable exports including audit logs, a database export
and continued read-only access. Its p. 9 validation example specifically
checks PDF completeness. T5 also discusses exports and service terms.
Confirm the chosen method, duration, retrieval support and exit obligations
with the custodian.

The Netcare overview (T6) uses **last visit** and a shortened description
for young patients. The College of Physicians & Surgeons of Alberta (CPSA)
uses **last record entry** in its standard for regulated members (T7).
For adults it specifies at least ten years after that entry. For minors take
the later of ten years after that entry and two years after the patient
reaches or would have reached 18. Check applicability, custody, agreements,
privacy impact assessment and any additional holds before a transition.
Reaching a minimum date does not authorize destruction. See the
[privacy comparison](alberta-netcare.md).

## Proposed verification

| Case | Synthetic situation | Expected observation |
| --- | --- | --- |
| GOV-TR-01 | Mediplan includes only a PHN. A second source includes a ULI and a PHN from a different issuer. | Show each historical selection. Retain the unmatched identifier and prevent cross-issuer pairing without confirmation. |
| GOV-TR-02 | Same digits in two domains and again under a former identifier for one person. | No merge by digits alone. Review the former identifier against the correct domain and retain the decision. |
| GOV-TR-03 | PHN authorities ACP, ABH and an unknown namespace beginning AB, all with a BC address. | All can yield AB under FR-IM-2. The underlying authorities remain different. No automated entitlement or address rewrite. |
| GOV-TR-04 | Two practitioner strings differ only by hyphens. A business arrangement is invalid in one segment and absent in the next. | Review the collision. Preserve the two arrangement outcomes and segment references. No referral or claim sent from these values. |
| GOV-TR-05 | Ten charts per clinician. Two reports of the same type are exchanged between patients. | Counts balance. Ownership comparison fails. Correct and repeat the affected checks before acceptance. |
| GOV-TR-06 | An amended lab value arrives after rehearsal. The final import stops partway and is repeated. | One clinical history with the amendment distinguishable, correct units and unresolved follow-up visible. Reconcile accepted and outstanding items across attempts. |
| GOV-TR-07 | Demographics are migrated, narrative and attachments remain in the archive. One archived file cannot open. | Report the agreed exclusion separately from the failed retrieval. Require restored access and repeat review. |
| GOV-TR-08 | Adult last seen in 2020 has an entry in 2022. Two minors have last entries on their fifth and seventeenth birthdays. | Under T7 the adult minimum runs to the corresponding date in 2032. The minors' later dates fall at ages 20 and 27 respectively. No deletion action. |

## Sources

Read 29 December 2026. Page references use printed numbers.

- T1 · HISCA, [Medical Summary for Transfer of Patient Data 0.1](https://open.alberta.ca/dataset/62241a6f-2377-4f88-9655-588837628c50/resource/59b0609f-667f-4553-919e-06fe0be015ca/download/health-hisca-posp-transfer-patient-data-version-0-1-2005.pdf), accepted in draft 19 October 2005, objective, scope and stakeholder fields.
- T2 · HISCA, [Primary Health Care EMR Content Standard Minimum Dataset 0.2](https://open.alberta.ca/dataset/4dd067c9-de06-4a42-95d6-ccce4c6de143/resource/fbcf393d-782d-4868-a4ec-a77c11f133de/download/health-hisca-phc-emr-content-standard-version-0-2-2013.pdf), accepted in draft 10 September 2013, A1–A3.
- T3 · HISCA, [Stakeholder Client Data Set 1.4.2](https://open.alberta.ca/dataset/c153e038-52cb-4b22-945b-526dcd1d7a46/resource/12f3c06e-22f2-485f-99a9-71af96c5f476/download/stakeholder-client-v1-4-2-2013-09-18.pdf), 18 September 2013, stakeholder identification and code tables.
- T4 · Alberta Netcare, [Data Management Handbook](https://www.albertanetcare.ca/learningcentre/documents/EMR-Data-Management-Handbook.pdf), January 2015, educational guidance, printed pp. 7–9.
- T5 · Alberta Netcare, [Data Management Contracting Terms](https://www.albertanetcare.ca/learningcentre/documents/EMR-Data-Mgmt-Contracting-Terms.pdf), January 2015, export, transition and retention considerations.
- T6 · Alberta Netcare, [EMR data management](https://www.albertanetcare.ca/learningcentre/EMR-Data.htm), record retention overview.
- T7 · CPSA, [Patient Record Retention](https://cpsa.ca/physicians/standards-of-practice/patient-record-retention/), reissued January 2016, custody, continuity and minimum retention. This is the physician regulator's standard.
