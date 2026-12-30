# Alberta registration, identity and coverage

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

[Comparison guide](README.md) · [Historical registration](registration.md) ·
[Chart transfers](alberta-transfers.md) · [Claims](alberta-claims.md)

A patient can have an Alberta identifier, a valid identity document and **no
current Alberta coverage**. Keep four decisions separate. Which person is
present? What evidence was checked? Is there coverage on the relevant date?
Who should receive a claim? The historical profiles answer parts of these
questions. The proposed checks below test the boundaries between them.

## Identity before registration

| Historical evidence | Provincial evidence | Decision for an independent workflow |
| --- | --- | --- |
| O defaults card and address separately (FR-REG-1, FR-REG-3). | The provincial registration manual distinguishes residence from mail, documented names from aliases and local identifiers from provincial identifiers (R1 §§3.1, 3.5, 3.7, R2 steps 2–4). | Retain distinct addresses, preferred name and documented name. Show the origin of a default and require confirmation before relying on it. A residential change cannot change an issuer. |
| O checks nine untrimmed characters on one form (FR-REG-2). | The provincial client data set specifies nine numeric positions for a ULI (R3 p. 17). Person Directory (PD) supports searches with or without the separator (R5 pp. 7–8). | Preserve zeros. Distinguish search formatting from the underlying identifier. Nine arbitrary characters can pass O. Neither length nor digits establish assignment, a checksum rule or coverage. |
| J and B choose identifiers by source and type (FR-IM-1, FR-IM-2, FR-AH-3). | A unique lifetime identifier (ULI) can identify a visitor. Alberta calls that number a personal health number (PHN) on eligibility for basic Alberta Health Care Insurance Plan (AHCIP) benefits (R4, R5 pp. 36–41, R6). R3 pp. 13, 196–199 distinguish value, type, domain and assigning authority. | Compare the complete identity in context. Preserve an out-of-province PHN alongside a ULI. Do not create a second person when eligibility begins or treat a ULI as an active policy. |
| O and B require a number for the reviewed result match. J can search without one (FR-RT-1, FR-RT-2). A dormant B launch check also accepts whitespace (FR-NC-4). | Provincial registration calls for multiple searches and positive verification, with special procedures for unidentified patients (R1 §§4.2–4.4, 5.6). | A candidate is a lead for review. An ambiguous match, initials, whitespace or a local temporary number cannot authorize chart disclosure. Keep unmatched results visible for resolution. |
| J passes trimmed sex and B can pass a blank. An Ontario export has two codes (FR-BI-6, FR-REG-6). | R1 §3.2 p. 14 lists administrative F, M, U (unknown) and X (neither M nor F or declines disclosure). The shorter Learning Centre summary R2 step 3 describes only M and F. | Surface the discrepancy. Preserve administrative gender separately from other clinical and payer fields. Obtain the receiving contract for permissible codes, omissions and exceptions. Never guess a binary value or silently replace X with U. |

### Search, verification and authority

1. **Find candidates.** Check the relevant registration systems before adding
   a record. R1 §4.2 recommends a name search before relying on the ULI.
   Try documented and alternate names with birth date, then refine with
   additional evidence. PD supports exact, phonetic and prefix name searches,
   a complete birth date or a year. A PHN/ULI query stands alone, as does an
   alternate identifier with its type. Distinguish no match from too many
   matches. Broaden the former and narrow the latter (R5 pp. 6–9, R6, R7).
2. **Confirm with the person or representative.** Ask them to supply details
   before disclosing what is on the record. Reconcile names, date of birth,
   gender, addresses and telephone numbers. Investigate differences. R1
   §§3.1–3.3, 4.3 and R2 step 3 distinguish proof for name and birth-date
   corrections from local administrative gender corrections, for which
   they require no proof. If X cannot be recorded, explain the choices
   and document the request (R1 p. 15). **PD has its own rules.** R6
   requires proof there for name, birth date and gender. R5 pp. 52–55
   locks validated identity fields, protects a separately validated birth
   date and requires a reason for an editable gender change. Refer a
   locked correction to the provincial process.
3. **Complete or defer.** The manual calls for two original supporting
   documents for adults and at least one for children under 18. Verbal
   information may start the process. Confirm proof before concluding it.
   The minimum demographics are first and last names, date of birth, gender
   and a unique identifier. Without positive identification and the required
   data, do not assign a provincial ULI. Where emergency care is needed, use
   the site's temporary identification procedure and reconcile later (R1
   §§4.3–4.4, 5.6). Check with the registration authority how the older proof
   count applies to newer integrated cards.
4. **Resolve duplicates under the right authority.** PD offers different
   viewing, updating and newborn privileges. Recheck candidates returned
   during creation. More than one name may belong to one person. A secondary
   identifier can still find a primary record. PD merge and reversal requests
   undergo ministry review. Keep a local request distinct from confirmation
   and review subsequent result links (R5 pp. 9–10, 15–20, 81, 86–87, R6).
5. **Use the right service.** PD applies the specified search criteria. The
   Alberta Netcare Portal can return broader probabilistic matches (R7).
   Alberta describes identity and eligibility integration through the
   Provincial Client Registry separately from launching the portal (R8).
   Its 2011 draft describes identifier queries and scored demographic
   candidates (R9 p. 7). No score threshold, entitlement or current interface
   follows from that draft.

### Newborn exception

For an Alberta birth, R1 §5.3 describes local registration and PD registration,
with a provincial identifier expected within 24 hours and before discharge.
R5 pp. 21–28, 33, 72 distinguishes a baby born in Alberta aged at most 28 days
from other registrations. Check the parental link, facility and birth order
and count for multiple births. Follow the dedicated instructions for adoption
or surrogacy. The correction window for specified newborn fields extends to
90 days from birth. It does not extend the 28-day creation category. Verify
the baby's own eligibility, including where the parent has other coverage
(R5 pp. 12–15). Keep the child's identity distinct from the parent link.
For a newborn claim without a known PHN, see the separate use of the
mother's or guardian's PHN in [claim details](alberta-claims.md).

## Card changes and eligibility

| Date or context | Published position | Effect on the comparison |
| --- | --- | --- |
| 29 January 2026 | PD withdrew replacement card requests. Direct the patient to the AHCIP Contact Centre. Registration including newborns continues (R10). | Separate replacement from creation, demographic changes and coverage checks. The December 2025 guide predates this change. |
| 2 July 2026, before the August target | GEN 161 accepts undated paper until further notice, dated paper, mobile and integrated licence or identification cards. Paper and mobile require additional identification. R12 and R15 specify valid photo ID. Providers should verify eligibility for each format (R11). | FR-REG-2 tests the number only. Accommodate valid evidence without a printed expiry. An integrated card's expiry is tied to the licence or ID (R12). Do not infer citizenship, scan or retain unrelated document details for a coverage check. |
| Mobile presentation | A facility with the necessary technology can check the QR code. Manual verification is available if scanning fails. Verify photo ID in either case (R12, R13). | Treat a scan as a document check. Do not equate a successful scan with eligibility or require a scanner to register someone. |
| Expiry and revalidation | AHCIP asks patients to revalidate coverage. An expired card may mean charges. Emergency services remain available (R14, R15). | Show document expiry independently of the dated coverage response. A missing date, expired document and confirmed denial are three different observations. |
| 7 December 2026, after the August target | GEN 164 allows eligible children under 14 an optional integrated ID with optional photo and signature. Paper and mobile remain available. People 80 or older with neither a driver's licence nor government-issued ID qualify for ten-year paper renewal (R16). | Test these later conditions separately. A missing child photo alone cannot invalidate this format. Do not generate a ten-year coverage period from age. |

Alberta Netcare identifies PD as the authority for AHCIP coverage (R4). R5
pp. 12–15 distinguishes current status, current start and eligibility history.
A future start can appear in history while the person is ineligible today.
A future termination can coexist with current eligibility. For a past service
date review the appropriate period. Do not backdate a current answer.

FR-BI-4 and FR-BI-5 describe an issuer and system gate, a ClinicAid request
and a response that can contain a previous result. The reviewed exchange
does not establish a direct PD query or a historical service-date answer.
Record the date being assessed, source, response time and any prior check
date. Keep unavailable, failed, timed out with a prior result, confirmed
eligible and confirmed ineligible distinguishable. Resolve conflicting
answers through an authorized eligibility channel before financial reliance.

## Moves and reciprocal services

- **Moving into Alberta from another province or territory.** For someone
  intending to remain at least 12 months, R17 directs application within
  three months. The ordinary start is the first day of the third month
  after establishing residency. Check prior coverage during the interval.
  A late application's effective date is determined at registration. The
  military family exception can begin on establishment of residency.
  Use verified dates for the individual.
- **An Alberta patient visiting elsewhere in Canada.** R18 describes reciprocal
  insured physician services outside Quebec. A physician may still bill the
  patient. The hospital agreements for insured services include Quebec.
  Identify service type and jurisdiction before selecting a billing route.
  FR-REG-4 through FR-REG-6 cover a BC correction and Ontario records.
  Alberta guidance alone cannot validate those layouts.
- **Orders.** FR-DY-2, FR-DY-3 and FR-EX-1 can yield different identifiers or
  payers for the same person. Check the [order profile](orders.md) against
  the receiving laboratory's agreement. A move, registration default or
  reciprocal physician agreement cannot establish laboratory payer rules.

## Proposed verification

Use a simulated directory, dated responses and fictitious records. These cases
exercise the decisions above separately from historical V cases.

| Case | Input or transition | Expected observation |
| --- | --- | --- |
| GOV-REG-01 | Nine characters including a letter, then nine digits starting with zero, then the same digits in PD's dashed search format. | First can pass O and fails the numeric ULI check. The other two searches retain the same digits. No coverage decision follows. |
| GOV-REG-02 | Visitor has a provincial ULI, another province's PHN and no current AHCIP period. Later basic coverage starts. | One verified person. Retain both identifiers and the dated change. No retroactive Alberta payer. |
| GOV-REG-03 | Prefix search returns two people with the same birth date. One has a former name. Then try a PHN search. | Separate queries, identity evidence requested, no automatic merge or disclosure. Verify the selected record even after a unique number hit. |
| GOV-REG-04 | Emergency arrival without documents, then later identification and a possible duplicate. | Care proceeds under a temporary local identifier. Link only after verification. A pending provincial merge remains pending. |
| GOV-REG-05 | Authorized newborn registration on day 28, new request on day 29 and birth-order correction on day 60. Repeat with view-only access. | First qualifies if born in Alberta. Second follows the appropriate other path. Third is within the correction window. The viewer cannot change records. |
| GOV-REG-06 | Undated paper with photo ID, mobile with photo ID and scanner online then offline, integrated licence, then expired paper. | Support the first three presentations. Flag expiry separately. Seek eligibility in all four cases and preserve emergency access. |
| GOV-REG-07 | Future start tomorrow, future end next month, then timeout with a positive from last year. | First has no current coverage from that period. Second remains current if already started. Last is unknown now with a dated prior value. |
| GOV-REG-08 | Move on 12 July, timely ordinary application, then late application and eligible military family variants. | Ordinary expected start 1 October. Seek actual determination on late filing. Check the residency date for the exception. No automatic change from updating the address. |
| GOV-REG-09 | Alberta visitor receives Quebec physician and public hospital services on the same day. | Evaluate separate routes. Flag possible direct billing for the physician and consider reciprocal hospital coverage. No Ontario export inferred. |
| GOV-REG-10 | Patient supplies X. Export to J and B invoice previews and a two-code destination. | Preserve the source value. Expose the different previews and unresolved destination mapping for review. |
| GOV-REG-11 | After 7 December, child aged 13 presents integrated ID without a photo. Two people aged 80 apply for renewal, only one holds a licence. | Allow the child format. Only the senior without a licence or other government ID meets the stated ten-year condition. Check actual expiry and coverage separately. |
| GOV-REG-12 | Correct administrative gender locally, then try to update a validated PD identity. Repeat with an editable PD record. | Distinguish local documentation from the PD proof rule. Keep locked fields unchanged. Require proof and a reason for the editable PD change. |

## Sources

Read 29 December 2026. The registration manual and published data set supply
context for the Learning Centre summaries. A newer, dated program change
takes precedence for that particular operation.

- R1 · Alberta Health and AHS, [Provincial Registration Standards and Practices Manual 4.0](https://open.alberta.ca/dataset/ee7ec79b-9d1a-4151-ae79-784b7489b772/resource/4328fa96-7a27-4163-9ce8-06f4953e01e6/download/health-provincial-registration-standards-and-practices-manual-version-4.pdf), December 2020, §§3–5.
- R2 · Alberta Netcare, [registration steps and supporting documents](https://www.albertanetcare.ca/learningcentre/PRSP.htm).
- R3 · HISCA, [Stakeholder Client Data Set 1.4.2](https://open.alberta.ca/dataset/c153e038-52cb-4b22-945b-526dcd1d7a46/resource/12f3c06e-22f2-485f-99a9-71af96c5f476/download/stakeholder-client-v1-4-2-2013-09-18.pdf), 18 September 2013, pp. 13, 17 and identifier tables.
- R4 · Alberta Netcare, [Person Directory and glossary](https://www.albertanetcare.ca/learningcentre/Person-Directory.htm).
- R5 · Alberta Netcare, [Person Directory User Guide 6.0](https://www.albertanetcare.ca/learningcentre/documents/PDUserGuide.pdf), December 2025, viewing and registering.
- R6 · Alberta Netcare, [Person Directory FAQ](https://www.albertanetcare.ca/learningcentre/PD-FAQ.htm), access, search and multiple numbers.
- R7 · Alberta Netcare, [How to Search in Person Directory](https://www.albertanetcare.ca/learningcentre/documents/PD_QR_SearchPD.pdf), December 2018, PD and portal comparison.
- R8 · Alberta Netcare, [vendor integration options](https://www.albertanetcare.ca/Vendors.htm), Provincial Client Registry.
- R9 · HISCA, [Provincial Client Registry messaging summary 2.0](https://open.alberta.ca/dataset/88a74169-71e0-4c1d-b7e7-fcd5a2e7fa88/resource/913e338d-42c1-40ad-b701-3de79abf3a5f/download/health-hisca-alberta-pcr-active-integration-messaging-version-2-0.pdf), accepted in draft, 17 May 2011.
- R10 · Alberta Netcare, [withdrawal of personal health card requests in PD](https://www.albertanetcare.ca/learningcentre/documents/PD-QR-Removal-of-Alberta-Personal-Health-Card-Requests.pdf), effective 29 January 2026.
- R11 · AHCIP, [GEN 161](https://open.alberta.ca/dataset/0cdbbbe0-c5f2-48cd-aab1-8d567e025466/resource/6a6cc8d4-79d4-4252-bb85-d2037fe4db50/download/pphs-ahcip-bulletin-gen-161-2026-07.pdf), 2 July 2026, p. 1.
- R12 · Alberta, [health cards and expiry](https://www.alberta.ca/health-cards).
- R13 · Alberta, [using a mobile health card](https://www.alberta.ca/mobile-health-card).
- R14 · Alberta, [AHCIP eligibility and revalidation](https://www.alberta.ca/ahcip-eligibility).
- R15 · Alberta, [standalone cards and emergency services](https://www.alberta.ca/standalone-alberta-personal-health-card).
- R16 · AHCIP, [GEN 164](https://open.alberta.ca/dataset/0cdbbbe0-c5f2-48cd-aab1-8d567e025466/resource/023af7f4-b8ba-464e-93f3-303539111b63/download/pphs-ahcip-bulletin-gen-164-2026-12-07.pdf), 7 December 2026, p. 1.
- R17 · Alberta, [moving to Alberta](https://www.alberta.ca/ahcip-moving-to-alberta), interprovincial moves and military families.
- R18 · Alberta, [AHCIP coverage in Canada](https://www.alberta.ca/ahcip-coverage-in-canada), physician and hospital services.
