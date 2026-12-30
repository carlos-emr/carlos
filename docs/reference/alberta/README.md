# Alberta feature specifications

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

**Draft for independent implementation · CARLOS release/2026.08**

Start with the historical workflow below, then check the
[Alberta public documentation comparison](#alberta-public-documentation-comparison).
The letters in the table identify comparison profiles when products
differ. A dash means the behavior was
outside the reviewed evidence for that snapshot. It makes no assertion about
other releases or private deployments.

| Workflow | O · OSCAR Pro | J · Juno | B · Juno Spring Boot |
| --- | --- | --- | --- |
| [Registration and reciprocal billing](registration.md) | Card entry, residence, BC correction, Ontario claim | Ontario reciprocal handling also present | Ontario reciprocal handling also present |
| [Chart transfer](patient-import.md) | — | PHN, ULI and Alberta billing fields | Same core rules |
| [Provider and site identifiers](provider-identity.md) | — | Delivery and electronic form settings | Same roles, different editor |
| [Billing and eligibility](billing.md) | — | Dated catalogs, referral checks and ClinicAid | Also filters sex on invoice handoff |
| [Laboratory orders](orders.md) | Dynacare address and Excelleris payer rules | — | — |
| [Calgary laboratory results](calgary-results.md) | Dedicated CLS reports and consent warning | Related panels and imaging corrections | Related panels and imaging corrections |
| [Alberta Health Services results](ahs-results.md) | — | Regional feeds and Connect Care | Adds rural feeds, Meditech and provider communications |
| [Chart matching and delivery](routing.md) | Existing chart and responsible provider | Missing-number search possible | Number required, changed provider matching |
| [Netcare](netcare.md) | — | — | Configurable, chart launch disabled |

## Alberta public documentation comparison

**Reviewed 29 December 2026.** Read the historical workflow above alongside
the corresponding public evidence below. Each comparison links to the
publication, form or bulletin behind a decision and identifies proposed
checks with a GOV prefix. The 84 GOV cases are proposed tests for independent implementation.
They do not extend the 63 historical requirements or establish approval.

| Comparison | Historical reference | Main decisions to review | Cases |
| --- | --- | --- | --- |
| [Registration and coverage](alberta-registration.md) | REG, IM, BI, RT, AH, NC, DY, EX | Verify identity, evidence and coverage separately. Account for newborns, new cards, moves and reciprocal services. | GOV-REG-01 through GOV-REG-12 |
| [Chart transfer and retention](alberta-transfers.md) | IM, AH | Preserve identifier domains. Reconcile patient ownership, omissions, attachments, archived records and follow-up. | GOV-TR-01 through GOV-TR-08 |
| [Provider, site and referral](alberta-providers.md) | ID, RT, BI, NC | Resolve the person, role, site and delivery address. Confirm who made a referral and whether the service received it. | GOV-PRV-01 through GOV-PRV-10 |
| [Claims and H-Link](alberta-claims.md) | BI, REG, IM, ID | Check business arrangements, service-date rules, exceptional coverage, assessments, resubmission and payment. | GOV-CLM-01 through GOV-CLM-23 |
| [Orders, results and follow-up](alberta-results.md) | DY, EX, CL, AH, RT, ID | Verify the ordering site and feed, interpret message status by profile and confirm delivery and clinical responsibility. | GOV-RES-01 through GOV-RES-16 |
| [Netcare, privacy and panel attachment](alberta-netcare.md) | NC, RT | Separate product conformance, clinic readiness, user rights, chart context and panel updates. | GOV-NC-01 through GOV-NC-15 |

### Where outcomes differ

| Observation | Risk and decision | Check |
| --- | --- | --- |
| Nine characters accepted and a previous eligibility check was positive | An invalid identifier or stale result becomes evidence for a claim. Verify person, issuer and service period. | GOV-REG-01, GOV-REG-07, GOV-CLM-04 |
| Imported and original chart totals agree | A report attached to the wrong chart can pass both counts. Compare ownership, content and continued access. | GOV-TR-05, GOV-TR-07 |
| An appointment provider and facility default are available | The wrong person can be credited, or payment sent under the wrong arrangement. Verify authorizer, actual location, performing physician and submitter. | GOV-RES-01, GOV-PRV-06, GOV-CLM-21 |
| The order status is `A` | The historical Connect Care profile treats this as final. The published Laboratory Test Result Delivery 3.6 profile means only some results are available. | GOV-RES-10 |
| The clinic received a corrected report | A former recipient or the first provider on a panel might see restricted information. Recheck the routing context, confidentiality and responsibility for action. | GOV-RES-08, GOV-NC-15, GOV-RES-13 |
| A public list names Juno | A product-level listing might be mistaken for authorization of a source revision, a different interface or a site. Keep FR-NC-3 disabled. | GOV-NC-01, GOV-RES-04 |

### Which date controls?

The release name supplies an August 2026 comparison point. Keep the date of
service or event, publication date, effective period and review date distinct.
An undated web page describes what was available when consulted. It cannot
by itself reconstruct August policy.

- **By August.** Review the 2024–25 routing changes, January 2026 withdrawal
  of card replacement in Person Directory, April medical schedule, June ECG
  delivery, July card options and private preventive imaging rules. Check the
  specific service against the relevant edition and any exceptions.
- **After August.** Compare September's revised imaging guidance, October's
  eDelivery product list and retroactive payments, November's Netcare list
  and 16 November medical schedule, and December's card changes. A later
  publication can describe an earlier event. A retroactive adjustment may
  affect an August service without changing the original claim's procedure.
- **Still unresolved.** Obtain the applicable H-Link technical manual, active
  vendor and site agreements, current supported feed and launch profiles,
  and transfer mappings. Confirm ambiguous billing or clinical obligations
  with the responsible program. Do not derive production behavior from a
  historical example, a draft standard or a blank vendor-list cell.

### Public research method

Reviewers searched the Alberta Open Government catalogue, provincial
standards index, AHCIP bulletin series and fee schedule archive. They followed
Alberta Netcare's vendor and Learning Centre materials, Alberta Health
Services (AHS) and Alberta Precision Laboratories forms, routing notices,
clinic and vendor guidance. Searches included PHN, ULI, registration,
CoPD, ToPD, practitioner and delivery site registries, eReferral, H-Link,
business arrangements, Connect Care, eDelivery, Netcare launcher and
CII/CPAR. Separate reviews compared source dates, definitions and exceptions
across workflows.

Each comparison uses its own source keys and section or page references.
Read a dated correction alongside the earlier source it updates. Within a
program, prefer the applicable edition for the event in question. Keep
approved standards, draft specifications, operational instructions and
training examples distinct. The physician regulator (CPSA) and the privacy
commissioner (OIPC) are identified separately from government program
guidance. Catalogue entries support publication details only. The public
review cannot establish the contents of restricted packages or every
historical deployment. The handoff links to external materials without
redistributing them.

## How to use the specifications

These are source-informed, black-box descriptions for the specification phase
of a clean-room effort. The research team examined upstream implementations
and tests. This handoff contains independently written behavior, external
field names and synthetic acceptance cases. No implementation or isolated
implementation run has been performed. No sealed provenance, legal clearance
or provincial conformance is claimed.

Give an independent implementation team this directory and approved external
standards. Keep research checkouts, the separate source collection and
review notes outside that team's workspace and context. Refer questions back
to reviewers as cases with inputs and expected outcomes.

- A requirement marked **FR** defines compatibility with the named historical
  profile. Its **V** case has the same suffix. Use the profile in the title
  unless a narrower scope is stated. “Shall” and direct instructions describe
  the expected result for that comparison.
- External code values, wire fields and field positions are interoperability
  constraints. Other descriptions leave the implementation open.
- Proposals and open questions are separate from historical behavior. Resolve
  unsafe outcomes before deployment, especially identity ambiguity, consent,
  disclosure of results and stale coverage information.
- Use simulated partners and synthetic records only. A passed case verifies
  one behavior. It cannot establish live delivery, coverage or acceptance.

## Cross-workflow acceptance scenarios

1. **Different residence and coverage.** A BC resident has an Alberta card.
   Keep BC as residence. In O, a Dynacare patient's identifier follows the
   address while an Excelleris BC order with Alberta explicitly paying uses
   Alberta coverage. In J and B the ClinicAid eligibility decision uses the
   card issuer and instance province. Check V-REG-1, V-DY-3, V-EX-1 and V-BI-4.
2. **Correction after reassignment.** Start with a Calgary imaging report,
   reassign it, repeat the final and then send a correction. The duplicate
   may be skipped despite a successful upload. Compare recipients on the
   correction with those of the preceding version. Check V-AH-1, V-CL-10
   and V-RT-6 before evaluating the separate disclosure safeguards.
3. **Missing health number.** Import a Mediplan record with only a PHN.
   No ULI is selected, even when the PHN issuer maps to AB. In B a result
   without a number remains unlinked despite a matched provider. Chart
   launch stays disabled. Check V-IM-1, V-IM-2, V-RT-2 and V-NC-3.

## Evidence boundary

| Profile | Public snapshot | Revision |
| --- | --- | --- |
| O | oscaremr/oscarpro, master (Bitbucket) | `b8950a3b4d7704002933d229eca58af7064e47bc` |
| J | junoemr/junoemr, juno (GitHub) | `27f985436f2f210c293587e4666e759ace6bd539` |
| B | junoemr/junoemr, spring-boot (GitHub) | `4bf9d63f804db885b88a1ccbeac16b680db3f017` |

This initial survey used static inspection. Reviewers examined Alberta-specific
paths, province codes, feed identifiers, shared workflows, configuration and
test expectations. They checked the grants on individual files separately
from the project-wide GPLv2 notices. Version-2-only and unresolved material
contributed behavioral evidence only. No upstream code, fixtures, provincial
catalogs or live configuration are part of this specification.

The snapshots support reference lookups and partner handoffs. The public
comparisons identify decisions for submission, reconciliation,
clinical follow-up and access. Native H-Link support, current deployment
status and provincial certification remain unverified for these revisions.
