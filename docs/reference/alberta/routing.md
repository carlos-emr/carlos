# Alberta report matching and inbox delivery

> **Clean-room functional specification** · OSCAR Pro, Juno and Spring Boot · O, J and B
>
> Draft for independent implementation. See [scope and conventions](README.md)
> and the [Alberta public documentation comparison](alberta-results.md).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. Purpose and assumptions

Determine which chart, if any, matches a report and which providers can be
considered as recipients. The two decisions are independent. Assume ordinary
routing with no custom destination, no automatic chart creation and no
alternate identifier overrides except where stated. Use [provider settings](provider-identity.md)
and the identifiers supplied by [Calgary](calgary-results.md) or
[Connect Care](ahs-results.md).

## 2. Patient linkage

- **FR-RT-1** For O, require a nonblank health number to match an existing
  chart. Consider available date of birth, sex and, when configured, name
  initials. Multiple matching charts shall not select one automatically.
  Follow a merged chart to its surviving record. Site preferences can
  separately allow creation for unmatched reports or only for missing numbers.
- **FR-RT-2** In J a missing health number can still allow a search using
  available initials, sex and date of birth, subject to a unique match.
  In B a blank health number prevents automatic matching. A provider match
  alone shall not establish a patient match.

## 3. Recipient candidates

**FR-RT-3** In O consider the first ordering provider on the first order
(OBR-16) and copy recipients (OBR-28). Deduplicate matching providers.
An unmatched five-digit provider ID can be retried with a leading zero.
Configuration can add the patient's responsible provider or alternate ID
matching. An unresolved report without a fallback goes to the general inbox.

**FR-RT-4** For ordinary Juno routing compare each incoming routing number
against the following local identifiers. HSO denotes the alternate provider
billing number. The columns describe candidate discovery, including differences
that need review before use.

| Report | J | B |
| --- | --- | --- |
| Calgary imaging | HSO | HSO |
| Calgary laboratory | HSO or eDelivery | HSO or eDelivery |
| Connect Care | Billing number, Connect Care provider ID or eDelivery | Connect Care provider ID or eDelivery |
| Rural and Meditech | Outside reviewed profile | eDelivery |

J matches an individual eDelivery ID in a comma-separated list. B allows a
substring match and can return multiple or inactive candidates. B combines
current matches by provider without duplicates. TAK alone does not establish
a recipient for these profiles.

**FR-RT-5** In B consider the ordering provider, result copies and applicable
primary care recipient for ordinary Connect Care results. For documents
distinguish these roles:

- Author in TXA-5 for ordinary documentation, or TXA-9 for provider
  communications. Omit the author role for `ED Prov Note` in TXA-2.
- Explicit copies in TXA-23 remain candidates even on restricted documents.
- Implicit primary care recipients in PD1-4 are omitted for restricted and
  very restricted documents. TXA-18 carries RE or VR in 2.3 and R or V in
  2.5.1. Exclusion by role does not exclude a person explicitly named
  in a different role.

## 4. Revisions, fallback and display

- **FR-RT-6** In J and B consider recipients assigned to the immediately
  preceding related HL7 report in addition to current matches, even where
  prior handling status differs. Forcing all reports to the unclaimed inbox
  bypasses this carry-forward. When ordinary routing has no recipient, use
  the unclaimed destination and attempt delivery to the matched patient's
  provider when available.
- **FR-RT-7** Distinguish provider-specific status, comment and time from
  patient linkage. Preserve the distinction between patient-linked and
  unmatched HL7 inbox counts for a provider.
- **FR-RT-8** In J and B an abnormal result has priority in the inbox.
  Otherwise show unknown for non-document cytopathology with a stored
  message of type AHS, CLS or CLSDI. Without the message, or for another
  discipline, this rule supplies no label.

## 5. Verification

| Case | Stimulus | Expected result |
| --- | --- | --- |
| V-RT-1 | O two matching patients, then a single merged chart with valid surviving record | First unresolved, second linked to survivor. |
| V-RT-2 | One matching birth date, initials and sex, no health number, known recipient | J can find a candidate. B remains unlinked despite provider match. |
| V-RT-3 | O same recipient in ordering and copy fields. Repeat with unresolved provider and no fallback. | One recipient, then general inbox. |
| V-RT-4 | Only stored eDelivery list is `11,42,314`. Try 42 and 4 for CLS and imaging. | CLS finds 42 in both and 4 only in B. Imaging finds neither via this list. |
| V-RT-5 | B restricted ED note with three distinct providers as author, explicit copy and primary care. Disable fallback and use no prior version. | Only explicit copy remains from these roles. Repeat with an ordinary unrestricted note to include all three. |
| V-RT-6 | Prior recipients A and B with different statuses. New version names C. Repeat with forced unclaimed. | Ordinary candidates include A, B and C. Forced routing does not inherit A and B. |
| V-RT-7 | Two reports for one provider, one linked and one unlinked. Change the provider's handling status. | Linkage remains distinct. Status alone does not attach a patient. |
| V-RT-8 | Unflagged CLS cytopathology, then abnormal, then unflagged document | Unknown, abnormal, then no cytopathology label. |

## 6. Proposed safeguards for an independent implementation

These are safety proposals, outside the historical comparison. Match complete
nonempty identifiers. Require a unique patient match and review ambiguous
recipients. Check active status and authorization for **every** destination,
including prior recipients, explicit copies and fallbacks. A restricted
revision can otherwise reach an earlier recipient through inheritance.
Test a newly restricted revision with a former recipient who has lost access.
That recipient should receive no disclosure, and the operator should see a
review task. Keep clinical content and patient identifiers out of diagnostics.
