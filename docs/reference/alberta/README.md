# Alberta feature specifications

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

**Draft for independent implementation · CARLOS release/2026.08**

Start with the workflow below. The letters in the table identify comparison
profiles when products differ. A dash means the behavior was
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

The evidence supports reference lookups and partner handoffs. It does not
establish native Alberta H-Link submission, remittance reconciliation, Netcare
certification, or an approved current clinical workflow. Those remain separate
research questions.
