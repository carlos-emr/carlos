# Alberta provider identity, sites and referrals

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

[Comparison guide](README.md) · [Provider settings](provider-identity.md) ·
[Routing](routing.md) · [Billing](billing.md) · [Provincial results guidance](alberta-results.md)

A clinic might employ two people with the same name, share a building with
another practice and have a clinician who works at both. Test the provider,
professional role, organization, service site, delivery address and billing
authority separately. The public record describes several ways to identify
each. It establishes no general conversion among them.

## Which provider?

Alberta's Provincial Provider Registry (PPR) supplies identity, licensing and
contact information to authorized systems. It draws on regulatory colleges and
secondary sources (P1). The approved provider data set distinguishes the
following identifiers (P2 pp. 65–69, 116–117).

| Identifier or context | Provincial meaning | Effect on the historical profile |
| --- | --- | --- |
| CPSID | Lifetime physician identifier from the provincial licensing body. | Keep the FR-ID-1 field distinct from an active licence check. A stable identifier can survive a change of status. |
| HSPID | Public, stable Alberta health service provider identifier specific to a professional role. | Multiple roles can refer to the same person. Keep the role when resolving candidates. A public identifier grants no access. |
| MPID | Practitioner identifier issued by an insurance billing plan to an enrolled provider. | Verify the actual program and enrollment for FR-BI-2 and FR-BI-8. Do not infer that every practitioner number, local billing field or external form key carries this type. |
| Connect Care, eDelivery, alternate billing and TAK fields | The ordering and receiving programs define their own identifiers and enrollment. See the [requisition and delivery comparison](alberta-results.md). | FR-ID-1 and FR-ID-2 preserve separate settings but can filter characters. FR-RT-3 and FR-RT-4 try different local matches by feed. No generic padding, partial match or TAK substitution establishes authority. |

The 2013 PPR draft distinguishes targeted lookup, identification when the
role is unknown and candidate search with confidence information. It marks
the associated-identifiers query unused in Alberta at that time. The draft
also describes changes, merges and licence nullification (P3 printed pp. 3–6).
Use these as **test scenarios**. Verify present service availability, access
and message definitions separately. The draft cannot establish a live
subscription, an acceptable confidence threshold or an automatic merge rule.

For an independent review, retain the identity source, issuer, role, effective
dates and decision evidence. P2 pp. 68–69 describes future changes and a
current version without an end date. Recheck the provider's status at the
relevant time. Preserve who ordered an old test when a provider leaves.
Assign responsibility for pending results through an authorized coverage
process. See [follow-up and corrections](alberta-results.md).

## Which organization and site?

| Question | Published evidence | Comparison decision |
| --- | --- | --- |
| Which organization is responsible? | The Provincial Organization Registry supplies a province-wide organization identifier and references to other systems (P4). | Neither an organization setting in FR-NC-1 nor a shared clinic name uniquely selects a service site. |
| Where was care delivered? | The Delivery Site Registry (DSR) supports lookup by identifier, name, former name or geography. Its records include organization, location and site type (P5). | Confirm a site without relying on the first name match or the installation province in FR-ID-3. Resolve historical names without rewriting the original event. |
| Which site number was used? | DSR generates a 15-character ID in its own domain. A site has at least one identifier. Value plus domain can signal a possible duplicate. Type and authority define the domain (P6 pp. 39–43). The ordinary download omits alternate identifiers (P7). | Keep external references scoped to the issuing system. A missing alternate in one extract need not mean it was revoked. Retain the lab and department pair with its site even when FR-ID-5 produces lists of unequal length. |
| When was the number valid? | Under P6 pp. 44–46 the first and last valid days count. Start cannot precede site opening or follow end. An end date and end reason require one another. | FR-BI-3 selects billing facilities only strictly inside two dates. Keep that historical selector, DSR identifier validity and the [claim's service context](alberta-claims.md) distinct. The DSR does not specify the billing catalogue's boundary rules. |
| Where should a report go? | Clinic setup and order details determine the destination in the [AHS comparison](alberta-results.md). | Verify the provider and originating location for the particular order. DSR identity, an active local site and a matching provider each answer only part of the question. |

## From a referral number to a managed request

FR-BI-8 checks a local specialist number. FR-BI-6 may choose a provider by
fallback. FR-ID-4 can populate an appointment, assigned or signed-in
provider. **None of those actions submits an Alberta eReferral.** The
following comparison concerns a separate provincial workflow. The review
found no corresponding end-to-end eReferral contract in these FRs.

1. **Identify the intended service.** The Alberta Referral Directory is the
   AHS source for referral information (P8). Netcare's eReferral workflow
   uses the Health Services Catalogue to find reasons, services and triage
   options. A non-urgent eConsult seeks advice, described as within five
   calendar days. A non-urgent Referral seeks an in-person appointment.
   Follow the urgent pathway for urgent needs. Distinguish FAST surgical
   assignment and triage from booking an appointment (P9–P10, P12 pp. 2–3).
2. **Confirm who is acting for whom.** For direct submission, select the
   referring provider in the PPR using college-registered names and check
   type, city and status. On-behalf-of users can configure several providers.
   The first can be the default. Confirm the intended clinician and relevant
   phone, fax and address for this request. The contact fields are entered
   separately and do not acquire PPR validation from the name search
   (P11 pp. 1–2). Preserve both the acting user and the referrer.
3. **Prepare the patient and request.** Verify the selected chart. Check for
   duplicates including drafts, other zones and existing work. Confirm
   service, reason, location and required clinical information. An EMR
   referral letter can be an attachment. A saved letter or draft supplies no
   submission evidence. The portal guide describes draft visibility for
   users with the same providers configured, so review who can see drafts
   (P12 pp. 1–7, P13 §5.6, P14, P17 pp. 2–3).
4. **Track the response.** A successful submission appears as a new request.
   Keep its reference, activity and status separate from triage, booking
   and completion. If information is requested, supply it on the existing
   request and verify the return to in-progress work. For a decline on
   appropriateness criteria, the July guide directs a corrected new
   referral. Retain the earlier decision and check for duplicates first
   (P12 pp. 7–10, P13 §§5.4–5.6).
5. **Reconcile alerts and billing.** P15 describes immediate and daily
   notifications with no patient-identifying details. Review actual status
   in the authorized workflow. P13 §10.2 describes a receiving provider's
   eConsult report and separate practitioner ID lookup. Those reports can
   contain identifiable information. Apply the appropriate protections and
   validate the [claims rules](alberta-claims.md) independently. An alert
   or a report establishes neither a completed claim nor a payment.

### Conflicting attachment limits

For the same response to a request for information, the March 2026 quick
reference (P16 p. 6) gives **100 MB per file and 300 MB total**. The July
2026 referral reference (P12 p. 10) and guide (P13 p. 45) give **30 MB per
file and 150 MB total**. Use the July figures in the dated comparison tests.
Confirm current limits and permitted files with the program before enabling
transfer. An over-limit clinical attachment must remain visible to the
operator for resolution. Never silently omit it or mark the response sent.

## Proposed verification

| Case | Synthetic situation | Expected observation |
| --- | --- | --- |
| GOV-PRV-01 | Two same-name providers in one city. One holds two roles. One licence ceases to be effective tomorrow. | Distinguish each professional role and issuer. Re-evaluate on the effective date. Keep historical authorship and review active delegations. |
| GOV-PRV-02 | A five-digit number matches one identifier after padding and another as a substring. One provider is inactive. | Reproduce the relevant FR-RT-3 or FR-RT-4 candidates in isolation. Require a verified recipient in the feed's own context before disclosure. |
| GOV-PRV-03 | One organization operates two sites, one renamed. One site lacks a lab ID and the other lacks a department ID. | Resolve the former name. Preserve both incomplete pairs. No new cross-site pair can be formed from the two populated lists. |
| GOV-PRV-04 | Same site identifier value in two domains. Omit alternate numbers on a later ordinary download. | Separate namespaces. Review collisions within a domain. Neither merge sites nor erase the alternate on this evidence. |
| GOV-PRV-05 | Site opened on day 10. Identifier valid only day 12 with end reason. Repeat with start day 9 and with the end reason removed. | First is valid on day 12 under DSR. The other two fail DSR checks. FR-BI-3 excludes both endpoints from its different catalogue. |
| GOV-PRV-06 | An assistant acts for the second of two clinicians at different addresses. The signed-in user and assigned physician also differ. | Verify referrer, actor and current contacts independently. Do not carry the first clinician's address or invoice fallback into the referral. |
| GOV-PRV-07 | Non-urgent consultation question, appointment request and urgent request. A previous draft exists in a different zone. | Separate the three paths. Review the draft before submission. Distinguish advice timing from appointment timing. |
| GOV-PRV-08 | Missing mandatory evidence, then draft, successful submission, further information requested and response provided. | No submission while incomplete. Confirm new request, action required and return to progress. Do not count the response as another referral. |
| GOV-PRV-09 | Compare one 31 MB file, five 30 MB files and six 30 MB files on a request for information. | Under July's size criteria flag the first and third. The middle case meets both limits. Preserve all items and surface the March discrepancy. |
| GOV-PRV-10 | Appropriateness decline, separate completed eConsult and an email alert. | Preserve the decline when preparing a new request. Verify the eConsult in its worklist. Keep identifying details out of the alert and settlement unconfirmed. |

## Sources

Read 29 December 2026. Registry standards and operational portal guides
serve different purposes. A portal guide describes the provincial user
workflow and confers no integration rights.

- P1 · Alberta Netcare, [vendors and Provincial Provider Registry](https://www.albertanetcare.ca/Vendors.htm).
- P2 · HISCA, [Stakeholder Provider Data Set 1.6](https://open.alberta.ca/dataset/dc05191c-7bbf-45ea-a382-e40c2bed7abf/resource/dcd70eb4-32ba-4025-ab7b-f15fc51cbea0/download/health-stakeholder-provider-data-standard-version-1-6.pdf), approved 15 April 2021, identifier compound and types.
- P3 · HISCA, [Provincial Provider Registry messaging summary 0.3](https://open.alberta.ca/dataset/d0ec1e30-7e5e-440a-a5d2-ab741a14a3c0/resource/54d31e77-9890-49c7-a069-81bb7c25685b/download/health-hisca-alberta-ppr-active-integration-messaging-spec-version-0-3-2013.pdf), accepted in draft 11 June 2013, printed pp. 3–6.
- P4 · Alberta Netcare, [Provincial Organization Registry](https://www.albertanetcare.ca/learningcentre/DSR-Organization-Registry.htm).
- P5 · Alberta Netcare, [Delivery Site Registry and searches](https://www.albertanetcare.ca/learningcentre/Delivery-Site-Registry.htm).
- P6 · HISCA, [Delivery Site Registry Data Set 1.1](https://open.alberta.ca/dataset/90ed3942-14a5-41a1-9c55-9115a4f813b8/resource/9e324418-b938-4ec7-8820-8b71effa66ea/download/delivery-site-registry-data-standard-v1-1-2017-06-28.pdf), approved 28 June 2017, pp. 39–46.
- P7 · Alberta Netcare, [DSR FAQ](https://www.albertanetcare.ca/learningcentre/DSR-FAQ.htm), ordinary and alternate identifier downloads.
- P8 · Alberta Netcare, [Alberta Referral Directory](https://www.albertanetcare.ca/learningcentre/ARD.htm).
- P9 · Alberta Netcare, [eReferral overview and FAST](https://www.albertanetcare.ca/learningcentre/eReferral.htm).
- P10 · Alberta Netcare, [referring provider guidance](https://www.albertanetcare.ca/learningcentre/Referring-Provider.htm), non-urgent and urgent pathways.
- P11 · Alberta Netcare, [provider setup for referrals](https://www.albertanetcare.ca/learningcentre/documents/eReferral/eReferral-QR-UpdateMyDetails.pdf), June 2024, pp. 1–2.
- P12 · Alberta Netcare, [Create/Review a Referral](https://www.albertanetcare.ca/learningcentre/documents/eReferral/eReferral-QR-CreateReviewReferral.pdf), July 2026, pp. 1–10.
- P13 · Alberta Netcare, [eReferral User Guide 5.9](https://www.albertanetcare.ca/learningcentre/documents/eReferral/eReferral-UserGuide.pdf), July 2026, §§5.4–5.6 and 10.2.
- P14 · Alberta Netcare, [EMR resources and letter templates](https://www.albertanetcare.ca/learningcentre/EMR-Resources.htm).
- P15 · Alberta Netcare, [referring provider notifications](https://www.albertanetcare.ca/learningcentre/documents/eReferral/eReferral-QR-ManageNotifications-ReferringProvider.pdf), October 2024, pp. 1–2.
- P16 · Alberta Netcare, [Find a Referral Status](https://www.albertanetcare.ca/learningcentre/documents/eReferral/eReferral-QR-FindaReferralStatus.pdf), March 2026, pp. 1–6.
- P17 · Alberta Netcare, [Create/Review an eConsult](https://www.albertanetcare.ca/learningcentre/documents/eReferral/eReferral-QR-CreateRevieweConsult.pdf), March 2026, duplicate review.
