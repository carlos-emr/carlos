# Alberta orders, eDelivery and result follow-up

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

**Public documentation comparison · 29 December 2026** · [Historical profiles](README.md)

The [three snapshots](README.md#evidence-boundary) cover parts of the
workflow from requisition to inbox.
Alberta's guidance separates **who ordered the test**, **where the report
should go**, **which chart it belongs to** and **who must act**. A successful
file upload answers none of those questions by itself.

This comparison uses Alberta Health Services (AHS), Alberta Precision
Laboratories (APL) and Government of Alberta publications. The physician
regulator's standard is identified separately. Dates below describe source
revisions or announced changes. The September 2026 laboratory form and
October 2026 vendor list postdate the August release target. [R03](#requisitions-and-identifiers), [R08](#enrollment-and-transfer)
The proposed checks are design targets for a simulated environment. They
carry no assertion of product approval. Source keys resolve in the
[reading list](#sources).

## 1. What the public record establishes

| Existing specification | Finding | Consequence for independent implementation |
| --- | --- | --- |
| [Provider settings](provider-identity.md), FR-ID-1 through FR-ID-5 | J and B can populate several roles. APL requires the **authorizing** provider and the site where the order originated. AHS imaging forms distinguish the department from the lab submitter. [R01](#requisitions-and-identifiers)–[R05](#requisitions-and-identifiers) | Confirm the selected person and site together on the actual form. The signed-in user, a default clinic pair or two independently populated lists cannot establish the correct combination. |
| [Orders](orders.md), FR-DY and FR-EX | The O workflows describe addresses and other-province coverage in two partner orders. Alberta lab and imaging orders require additional ordering, location, clinical and contact information. [R01](#requisitions-and-identifiers)–[R05](#requisitions-and-identifiers) | Neither an Alberta address nor an Alberta payer identifier establishes a valid APL or AHS requisition. Preserve separate order profiles. |
| [AHS intake](ahs-results.md), FR-AH-1 and FR-AH-2, [Calgary reports](calgary-results.md), FR-CL-1 | Separate arrangements govern product testing, site enrollment, scheduled delivery to a clinic and pickup by its EMR. [R06](#enrollment-and-transfer)–[R09](#enrollment-and-transfer) | Keep the legacy upload response separate from upstream delivery, receipt, display validation and clinical review. |
| [Matching](routing.md), FR-RT-1 through FR-RT-4 | AHS uses provider and location information to select the destination. Patient information plays no part in this eDelivery decision. [R06](#enrollment-and-transfer) | Resolve the intended site and recipient separately from local chart linkage. An exact patient match cannot repair a wrong delivery destination. |
| [Routing and revisions](routing.md), FR-RT-5 through FR-RT-8 | Earlier recipients, document authors and copy recipients can have different rights and duties on a later message. [R10](#routing-changes)–[R16](#routing-changes), [R22](#message-standards-and-clinical-responsibility) | Treat old assignments as history. Evaluate every incoming report in its own delivery context before exposing it. |
| [Netcare](netcare.md), FR-NC-1 through FR-NC-3 | eDelivery pushes selected feeds to a clinic. Netcare permits a user to look up available information under that user's access rights. [R06](#enrollment-and-transfer), [R15](#routing-changes) | An unavailable portal launch does not prevent a configured feed from arriving. A report visible in the portal does not prove that a local inbox received it. |

## 2. Requisition and enrollment boundaries

### Provider, location and recipient

**Community laboratory.** Use the Connect Care provider ID of the clinician
authorizing the order. The person keeps that ID across practices. Select the
Connect Care submitter ID for the actual clinic and include clinic identity,
contact details and the authorizing provider's full name. Preserve the
distinction between copies requested by that provider and additional
clinicians who ordered the same test. Include pertinent clinical
information. The general laboratory form includes
two copy destinations, each with contact and clinic details. [R01](#requisitions-and-identifiers)–[R03](#requisitions-and-identifiers), [R10](#routing-changes)

**Patient and specimen.** On the general laboratory form distinguish the
legal and preferred names, birth date, health number, alternate identifier
and expiry where applicable for other-province coverage. Keep the requisition
date distinct from collection date, time, location and collector. The form
supports gender choices beyond male and female. The historical invoice
conversion in [FR-BI-6](billing.md) supplies no rule for collapsing these
choices on a requisition. [R02](#requisitions-and-identifiers)–[R03](#requisitions-and-identifiers)

**Diagnostic imaging (DI).** The reviewed CT and X-ray forms ask for the
ordering provider ID and department ID, a contact for critical results,
locum and primary-provider details when relevant, the requested procedure,
reason and clinical question. They can distinguish a personal health number
(PHN), unique lifetime identifier (ULI) and medical record number (MRN).
The CT instructions call for faxing to DI and direct radiologist consultation
for urgent or emergent requests. The X-ray instructions distinguish sending a completed
request with the patient from faxing fluoroscopy or bone densitometry
requests. Printing alone cannot satisfy every pathway. [R04](#requisitions-and-identifiers)–[R05](#requisitions-and-identifiers)

**Conflicting or dated guidance.** The provider setup guide uses submitter ID
wording for all requisitions, while the discipline-specific guidance and the
DI forms explicitly ask for department ID. The older laboratory completion
aid also shows a legacy ID field absent from the September 2026 general lab
form. Use the current destination-specific form and verify any local legacy
requirement. Do not silently substitute one identifier for another or assume
that a Juno field labelled lab ID has been verified as the submitter ID.
Check customized and saved forms as well as new ones. [R01](#requisitions-and-identifiers)–[R05](#requisitions-and-identifiers), [R09](#enrollment-and-transfer), [R17](#site-setup-and-preferences)

### What is needed beyond a functioning parser

1. **Product and feed.** AHS requires conformance testing per EMR and feed. The
   vendor renders supplied test messages and returns display evidence for
   review and correction. The 20 October 2026 AHS list marks Well Health
   Technologies Juno for the six Connect Care categories covering labs, DI, cardiology,
   endoscopy, documentation and provider communications. It does not identify
   a source revision. It lists neither CARLOS nor OSCAR Pro under those
   names. Its Juno row does not mark the separate community imaging feeds.
   This leaves conformance unproven for J, B, a derived product or a different
   feed. In particular, only B in the comparison has the communication
   profile. [R07](#enrollment-and-transfer)–[R08](#enrollment-and-transfer)
2. **Location and enrollment.** A physical clinic has its own transfer
   account even on a shared EMR server. Moving location requires a new setup.
   AHS describes privacy impact assessment submission, clinic and vendor
   participation and provider setup. Form 21762 requests a go-live date
   allowing at least ten business days for new service or vendor change,
   identifies mandatory provincial Connect Care feeds and separately addresses
   private community imaging. Community DI is marked required for conformed
   systems. Changes to provider, location, locum status or
   delivery preference require corresponding maintenance. Local edits alone
   cannot update central delivery. [R06](#enrollment-and-transfer)–[R09](#enrollment-and-transfer), [R17](#site-setup-and-preferences)
3. **Pickup.** Both AHS FAQs schedule Connect Care and Canada Diagnostic
   Centres processing at five minutes past each hour, seven days a week.
   Both recommend scheduling EMR pickup at least 30 minutes after processing.
   The clinic FAQ also groups community DI text and transcribed reports
   with those hourly feeds. The vendor FAQ leaves them in the remaining
   schedule of 00:15, 08:15, 12:15 and 16:15. Confirm that feed's actual
   schedule before alerting on a missed window. These times do not define a
   clinical response deadline. [R06](#enrollment-and-transfer)–[R07](#enrollment-and-transfer)
4. **Parallel delivery.** Verify receipt, processing, display against paper or
   fax and access for each affected provider before requesting suppression.
   Form 21568 covers all providers at the clinic for results configured for
   electronic delivery. Some paper and fax traffic can continue. [R18](#site-setup-and-preferences)

## 3. Routing changes that affect the historical assumptions

These are **upstream** distribution rules. They constrain what a community
EMR can expect to receive. They do not grant the EMR permission to reconstruct
distribution from patient demographics, provider substrings or past copies.

| Date | Published change | Comparison and impact |
| --- | --- | --- |
| 22 July 2024 | APL can combine duplicate or overlapping requests at collection. A second ordering clinician becomes a coordination-of-care recipient on the surviving order. [R10](#routing-changes) | FR-CL-9 concerns versions of an existing result. This is a different event. A single-test orderer can receive the full panel. APL cancels the superseded order without sending a cancellation notice. Preserve the ordering responsibility of both clinicians. |
| 25 August 2024 | AHS introduced address-specific routing for more documents. It projected 23 September 2024 for labs. The January 2025 FAQ still excluded labs from its duplication changes. The November 2025 FAQ confirms the new lab routing behavior. [R11](#routing-changes), [R12](#routing-changes), [R15](#routing-changes) | A provider may have several sites and delivery methods. FR-ID-3 and FR-ID-5 alone cannot identify the intended one for a copy. |
| 27 January 2025 | AHS reduced duplicate deliveries and expanded letter delivery. The change excluded labs, ECGs, community DI and selected notifications at that time. [R12](#routing-changes) | Avoid assuming that every expected item appears in both the Connect Care In Basket and the community EMR. Do not generalize that rollout to every data source. |
| 11 September 2025 | Most inpatient notes stopped going to authors automatically. Authors can designate recipients, including themselves. Operative reports still go to their authors at their preferred destination. [R13](#routing-changes)–[R14](#routing-changes) | FR-RT-5's author exception for emergency notes is too narrow to predict upstream delivery. A received author name is insufficient evidence of a local recipient. |
| 25 November 2025 | Updated lab routing takes account of the provider, address and method. A copy without a specified location generally goes to the preferred destination. Cancellation notifications go to the authorizing provider at the preferred location and method. Copy recipients do not get them. [R15](#routing-changes) | FR-RT-6 carry-forward would be unsafe as a blanket distribution rule. A missing cancellation in a copy recipient's EMR is not, by itself, a delivery failure. |
| 23 June 2026 | ECG interpretations can go electronically to ordering and copy providers with that delivery preference. Tracings stay on the separate fax and Netcare paths. [R16](#routing-changes) | Validate a text-only report independently from a waveform. FR-AH-2 cardiology support does not prove that tracings will arrive or that all fax copies can be stopped. |

**Letters and amended notes.** The January 2025 FAQ extends eDelivery to
all letter templates. A primary care provider receives a letter when named.
The sender can override a location or method. The FAQ describes a fax or
mail fallback for EMRs without letter support. Neither a letter nor a
summative note sent electronically has a parallel paper copy under this
policy. An amended or re-signed note can generate another version. Compare
FR-AH-6 in B, where letter additions and documentation edits are distinct.
Do not reject an update simply because its predecessor was delivered.
[R12](#routing-changes), p. 3

**Multiple sites.** For a community lab order with a specified submitter,
expect the ordering location. In the general routing guidance, an explicit
workflow selection takes priority. For a primary care provider recorded on
the patient's care team, the known care location may be used. Otherwise the
primary address is the fallback when location is unavailable. A provider
working both inside and outside Connect Care still needs to monitor tasks
available only in the In Basket. The prescriber manual describes copied
results going to In Basket broadly. For unspecified-location lab copies
prefer the later, specific guidance in the November 2025 FAQ and confirm
the configuration with the program. [R15](#routing-changes), [R19](#site-setup-and-preferences)–[R20](#site-setup-and-preferences)

**Merges and critical results.** The AHS guidance for APL distinguishes a
coordination-of-care recipient from an ordinary copy. Both ordering clinicians
remain responsible and both should receive critical-result calls. Standing
orders survive for later collections. Most microbiology, pathology, cytology
and some specially routed orders were exceptions to merging at the time of
the FAQ. Preserve independent requests unless the source provides evidence
of consolidation. The EMR report may identify the other responsible
clinician in a comment. Netcare can likewise show that role in text. Losing a
comment or treating all named individuals as routine copies risks losing a
follow-up obligation. Confirm the roles before assigning local tasks.
[R10](#routing-changes), pp. 2–4, [R20](#site-setup-and-preferences)

**Sensitive documentation.** The September 2025 notice describes six groups
of summaries still going to the primary care provider, including emergency
notes and discharge summaries. It also permits deliberate routing of additional
material, including sensitive notes. It does not define TXA-18 codes or
authorize a local fallback to a previous recipient. The version-specific
confidentiality behavior in FR-RT-5 needs testing against the actual feed and
local access policy, including printable output and attachments. [R13](#routing-changes)–[R14](#routing-changes)

## 4. Compare message profiles before accepting data

AHS asks vendors to comply with Health Information Standards Committee for
Alberta (HISCA) standards and complete feed-specific testing. Two public
specifications illustrate why matching only the message family is insufficient.
Neither supplies a current Connect Care conformance package. [R07](#enrollment-and-transfer), [R21](#message-standards-and-clinical-responsibility), [R23](#message-standards-and-clinical-responsibility)

### Laboratory Test Result Delivery (LTRD) 3.6

| Point of comparison | Published profile [R21](#message-standards-and-clinical-responsibility) | Gap or test implication |
| --- | --- | --- |
| Envelope | The sender profile uses HL7 2.4, ORU R01, a message control ID and a required conformance statement identifier in MSH-21 (pp. 10–13). | FR-AH-2 includes 2.3 regional and 2.5.1 Connect Care lab results. Neither establishes 2.4 support. Check profile, version and sender together. |
| Patient | PID-3 repeats one to ten times. Each entry requires a value and identifier type. The assigning authority may be empty even though the profile describes the value and authority together as the identity. The type vocabulary includes an associated Alberta ULI (pp. 13, 44). | O's PID-2 convention and FR-AH-3's first complete PHN or ULI address different feeds. Preserve repetitions, authority and type. Do not promote an associated identifier to a confirmed PHN. |
| Linkage and copies | OBR-20 can carry an accession. Child susceptibilities reference their parent through OBR-26 and OBR-29. OBR-28 can repeat for copies (pp. 26–29). | FR-AH-5's ZBR linkage cannot be required for this profile. Keep parent result, specimen, order and recipients distinct across revisions. |
| Status | OBR-25 A means some results available, X a cancelled order. OBX-11 X indicates that the individual result is unavailable. OBX-11 C is a correction, while C in the abnormality vocabulary denotes criticality (pp. 38–41). | FR-AH-8 agrees on rural order A and X, but FR-AH-4 treats A as final for Connect Care. Applying that mapping here could close an incomplete order. A corrected result may still be critical. |
| Presentation | The annexed **draft** rendering guide calls for two matching elements, identifiable patients and clinicians, clear order and result status, contextual values, comments, corrections and interpretable flags. It distinguishes microbiology and narrative pathology (guide pp. 2–5). | FR-CL-4 through FR-CL-7 and FR-RT-8 do not establish full screen and print equivalence. Verify each rendering with current program examples. The draft guide is a comparison aid. |

The draft guide permits supplementary screen evidence if a printout omits
details during validation. For CARLOS, assess both the channels in use and
the potential harm from omitting a field. In FR-CL-4 and FR-CL-5, O moves
some comments and filters certain results. FR-CL-7 shows a consent warning.
Verify that every retained result, status, correction and note stays attached
to the right order and that each output respects the applicable access
decision. A viewer warning alone cannot establish this. [R21](#message-standards-and-clinical-responsibility), guide pp. 2–5

The public package includes Clinical Document Architecture (CDA) material.
The approved summary excludes CDA from the updated scope (footnote 1),
and the v2 profile marks the CDA attachment example as unsupported in 3.6
(pp. 30–32, 55). Treat CDA and embedded PDF support as separate questions.
A file acknowledgment, a valid profile and a usable result are three distinct
observations. [R21](#message-standards-and-clinical-responsibility)

### Diagnostic imaging text and other transcribed reports (DITR) 0.5

The public document is **accepted in draft**, dated 28 April 2011. Its HL7
2.3 transactions include MDM T02 and ORU R01. That does not establish support
for Juno's Connect Care document edits, cancellations or 2.5.1 provider
communications. [R23](#message-standards-and-clinical-responsibility), pp. 1, 24–25

- **Identity.** PID-2 can carry the external ULI or PHN, PID-3 a facility
  identifier and PID-4 an alternate identifier. Do not reuse LTRD's patient
  field assumptions. [R23](#message-standards-and-clinical-responsibility), pp. 34, 47
- **Revisions.** The ORU report identity combines OBR-3's identifier and
  namespace. OBR-20 is sender-defined. MDM provides document and parent
  numbers in TXA-12 and TXA-13. FR-CL-8 and FR-CL-10 cannot serve as general
  rules for merging every imaging report. [R23](#message-standards-and-clinical-responsibility), pp. 39–41, 52–53
- **Confidentiality.** The draft crosswalk marks TXA-18 unsupported. A
  missing code in this profile cannot establish unrestricted disclosure.
  Check FR-RT-5's separate Connect Care restrictions only for an applicable
  sender and version. [R23](#message-standards-and-clinical-responsibility), p. 23
- **Recipients and content.** Keep OBR-28 and TXA-23 copies distinct from
  ordering or author roles. Preserve the sequence of text sections and
  distinguish encapsulated content from formatted text. The draft's crosswalk
  maps cancelled documentation to X, while its ORU result-status vocabulary
  lists C, F and P. Confirm the sender's cancellation convention before
  applying a terminal status. [R23](#message-standards-and-clinical-responsibility), pp. 24, 39–43, 52–55, 57, 67

## 5. Result review is a separate clinical process

The College of Physicians & Surgeons of Alberta (CPSA) requires its regulated
members to explain and document why they order an investigation and what
it means. They must track missing expected results for patients at risk of
clinically significant findings, arrange timely review and follow-up, and document
patient contact attempts, including failed attempts. Copying another provider
leaves responsibility with the ordering professional unless the other party
formally accepts it and handover occurs. Misdirected results require timely
notification to the laboratory or imaging facility. Critical results need
after-hours coverage. These are professional obligations. They inform the
proposed software checks below without prescribing a particular interface.
[R22](#message-standards-and-clinical-responsibility), clauses 1–7

FR-RT-7 distinguishes provider handling status from chart linkage. A future
workflow should also distinguish receipt, review, acceptance of responsibility,
patient contact and completion. Preserve an outstanding item through an
absence, failed contact, refused handoff or correction after initial review.
Clinical urgency and response intervals require local clinical governance.
AHS describes separate critical-result calls, independent of electronic
delivery windows. [R10](#routing-changes), [R20](#site-setup-and-preferences), [R22](#message-standards-and-clinical-responsibility)

## 6. Proposed verification cases

Use synthetic orders, simulated deliveries and locally approved role
assignments. These are proposed CARLOS checks. Confirm ambiguous upstream
behavior with the operator of each feed.

| Case | Stimulus | Observable acceptance target | Basis |
| --- | --- | --- | --- |
| GOV-RES-01 | Same physician at two sites. Generate lab and CT orders while a different user signs in. | Authorizer ID stays constant. Lab submitter and imaging department change with the actual site. A missing department is flagged before issue. | [R01](#requisitions-and-identifiers)–[R05](#requisitions-and-identifiers) |
| GOV-RES-02 | Load a custom lab form with only a legacy identifier and a stale clinic address. | Operator can identify the obsolete template and correct provider and location before printing. No positional join of site lists occurs. | [R01](#requisitions-and-identifiers)–[R03](#requisitions-and-identifiers), [R17](#site-setup-and-preferences) |
| GOV-RES-03 | Share one EMR between sites A and B. Move A and retire its former provider mapping. | Accounts remain site-specific. Results for the former location enter restricted review without appearing at B or following the provider automatically. | [R06](#enrollment-and-transfer)–[R09](#enrollment-and-transfer) |
| GOV-RES-04 | A clinic has lab conformance evidence only. Request activation of DI and communications. | Missing feed-specific evidence remains visible. Juno's product listing cannot satisfy CARLOS activation. | [R07](#enrollment-and-transfer)–[R09](#enrollment-and-transfer) |
| GOV-RES-05 | Simulate successful pickup with one skipped report, one invalid message and one unlinked result. | Operator can reconcile all three outcomes by clinic, source and message, without inferring clinical review from batch success. | [R06](#enrollment-and-transfer)–[R07](#enrollment-and-transfer), FR-AH-1 |
| GOV-RES-06 | Overlapping single test and panel ordered by different clinicians are merged at collection. A standing order exists. | Both clinicians retain follow-up tasks after confirming the role described in the comment. The surviving panel explains the fulfilled single test. Future collections remain active. No invented cancellation notice. | [R10](#routing-changes) |
| GOV-RES-07 | Cancel a separate test with a prior copy recipient. Change the authorizer's primary site. | The simulation directs the notice to the authorizer's preferred destination. No copy arises solely from earlier delivery or reassignment history. | [R15](#routing-changes) |
| GOV-RES-08 | Compare an ordinary inpatient note, an operative report and a sensitive note addressed to an explicit recipient. | Authorship alone creates no general local entitlement. The operative author's destination and explicit sensitive recipient are evaluated independently. Recheck print access. | [R13](#routing-changes)–[R14](#routing-changes) |
| GOV-RES-09 | An electronic ECG interpretation arrives before a fax with tracing. | The interpretation remains reviewable and identified as text only. The distinct tracing is not discarded as a duplicate. | [R16](#routing-changes), [R18](#site-setup-and-preferences) |
| GOV-RES-10 | Submit a lab order with status A in LTRD 3.6, then in the historical Connect Care profile. | Partial in LTRD, final in FR-AH-4. An unrecognized profile remains unresolved. | [R21](#message-standards-and-clinical-responsibility) |
| GOV-RES-11 | Supply two susceptibility groups, several patient identifiers and a corrected critical result. | Each group retains the right parent. Ambiguous identifiers block automatic chart attachment. Correction and criticality both survive display and printing. | [R21](#message-standards-and-clinical-responsibility) |
| GOV-RES-12 | Repeat a DITR filler number under two namespaces, then add a child report to just one. | Separate report histories. The new child relates only to its identified parent. No cross-patient merge based on accession. | [R23](#message-standards-and-clinical-responsibility) |
| GOV-RES-13 | A clinically significant result is overdue during leave. The covering provider has yet to accept transfer. Patient contact fails. | The responsible team can see the outstanding review, coverage gap, failed contact and next action. A copy or read receipt cannot close it. | [R20](#site-setup-and-preferences), [R22](#message-standards-and-clinical-responsibility) |
| GOV-RES-14 | A result arrives for the wrong clinician, whose name resembles the intended recipient. | Record a restricted exception, prompt timely notice to the originating facility and track resolution separately from patient matching. | [R06](#enrollment-and-transfer), [R22](#message-standards-and-clinical-responsibility) |
| GOV-RES-15 | Simulate an after-hours critical call before scheduled EMR pickup. | Reach the responsible provider or delegate using the coverage plan, then reconcile receipt without clearing the task merely because a file arrived. | [R10](#routing-changes), [R20](#site-setup-and-preferences), [R22](#message-standards-and-clinical-responsibility) |
| GOV-RES-16 | One provider lacks result access and a print view loses a correction flag. | Both discrepancies remain visible before paper suppression. Fix and recheck both. Preserve the remaining non-suppressible delivery paths. | [R18](#site-setup-and-preferences), [R21](#message-standards-and-clinical-responsibility) |

## 7. Evidence still needed

Request the applicable feed packages and conformance decisions from EMR
Business Integration Services before adopting sender values, version
fallbacks, confidentiality codes, critical flags, document handling or
cancellation rules. Confirm site-specific delivery windows, retry and
retention behavior, handling of wrong-site files and reconciliation after a
partial failure. The public material reviewed here supplies no evidence of
CARLOS approval or successful end-to-end transport.

## Sources

All links were retrieved on 29 December 2026. Web pages without a stated
revision below are identified by section. Dates on forms refer to the
downloaded revision. Recheck mutable links before using a document in
production. The cited standards, forms and test materials are not bundled.

### Requisitions and identifiers

- **R01** [AHS community provider checklist for laboratory and imaging results](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-l7-take-action-lab-DI-delivery.pdf) — p. 1, rollout of 5 November 2023, requisition fields.
- **R02** [APL Requisition Completion Aid](https://www.albertahealthservices.ca/assets/wf/lab/wf-lab-qa08-103-requisition-completion-aid.pdf) — QMS08-01.008 revision 1.01, 17 August 2023, p. 1, patient, provider and copy fields.
- **R03** [APL General Laboratory Requisition](https://www.albertahealthservices.ca/frm-21302.pdf) — 21302, September 2026, p. 1, order header and collection fields.
- **R04** [AHS Computed Tomography Request](https://www.albertahealthservices.ca/frm-00033.pdf) — 00033, August 2022, p. 1, urgent requests, clinical information and provider details.
- **R05** [AHS X-Ray/Fluoroscopy Request](https://www.albertahealthservices.ca/frm-00040.pdf) — 00040, August 2022, p. 1, delivery instructions and provider details.

### Enrollment and transfer

- **R06** [AHS eDelivery for clinics](https://www.albertahealthservices.ca/info/Page15306.aspx) — how delivery works, Netcare, prerequisites, data sources and scheduled delivery windows.
- **R07** [AHS eDelivery for vendors](https://www.albertahealthservices.ca/info/Page15307.aspx) — moving, shared servers, conformance, adding data sources, HISCA and scheduled delivery windows.
- **R08** [AHS eDelivery conformed EMR vendors](https://www.albertahealthservices.ca/assets/info/hp/edelivery/if-hp-edelivery-conformed-emr-vendors-list.pdf) — version and last review 20 October 2026, p. 1, Well Health Technologies Juno.
- **R09** [AHS Request for Provider Set-Up in Health Information Systems](https://www.albertahealthservices.ca/frm-21762.pdf) — 21762, July 2026, pp. 1–2, provider, clinic and eDelivery sections.

### Routing changes

- **R10** [AHS coordination of care and merging lab requisitions FAQ](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-lab-merge-coc-external.pdf) — change of 22 July 2024, pp. 1–4, overlapping tests, exclusions, standing orders and responsibilities.
- **R11** [AHS address-level delivery method FAQ](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-address-level-delivery-FAQ.pdf) — change of 25 August 2024, pp. 1–6, delivery by address and exceptions.
- **R12** [AHS reduced duplication and improved electronic delivery FAQ](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-results-routing-edelivery-optimization-faq.pdf) — change of 27 January 2025, pp. 1–3, included and excluded reports, letters and amended notes.
- **R13** [AHS changes to summative document delivery](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-results-routing-upcoming-changes-summative-document-delivery.pdf) — change of 11 September 2025, p. 1, automatic and selected recipients.
- **R14** [AHS operative reports routed to note authors](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-results-routing-changes-author-notes.pdf) — pp. 1–2, exception to the 11 September 2025 change.
- **R15** [AHS lab routing optimization FAQ](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-lab-optimization-faq.pdf) — 27 November 2025, describing the 25 November change, pp. 1–8, especially pp. 5 and 7 on copies, cancellation and location.
- **R16** [AHS ECG written reports via eDelivery](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-ecg-textual-reports-edelivery.pdf) — 10 June 2026, p. 1, change of 23 June 2026.

### Site setup and preferences

- **R17** [AHS provider setup form FAQ](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-completion-guide-ahs-request-for-provider-setup-his-form.pdf) — 2 February 2026, pp. 1–4, requisitions and identifiers. See also [AHS results delivery to community providers](https://www.albertahealthservices.ca/cis/Page17671.aspx), ordering and eDelivery, and [APL healthcare provider setup](https://www.albertaprecisionlabs.ca/hp/Page13842.aspx), when to use the form.
- **R18** [AHS eDelivery paper suppression](https://www.albertahealthservices.ca/frm-21568.pdf) — 21568, July 2024, p. 1, scope and exceptions. See also [AHS suppression instructions](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-info-request-paper-suppression-from-ahs.pdf), p. 1, reconciliation and provider access.
- **R19** [AHS primary delivery location for providers at multiple sites](https://www.albertahealthservices.ca/assets/info/cis/if-cis-cc-choosing-primary-delivery-location.pdf) — 15 December 2025, pp. 1–2, location selection and In Basket responsibilities.
- **R20** [Connect Care Manual, Results Management](https://manual.connect-care.ca/workflows/results-routing) — copied results, coordination of care recipients and critical results.

### Message standards and clinical responsibility

- **R21** [Government of Alberta, HISCA Laboratory Test Result Delivery 3.6 (ZIP)](https://open.alberta.ca/dataset/7c762843-de51-4dcb-b0e0-fdc48a194135/resource/9948de95-76b4-4eb2-b721-431c7ec44318/download/ltrd-3.6.zip) — issued 4 December 2018. See the HL7v2 Specification folder, message profile dated 10 October 2018, pp. 10–13, 26–32, 38–41, 44 and 55. See also Rendering Guide – DRAFT, Laboratory Result Consumer System Validation Criteria, pp. 2–5. The [HISCA messaging summary](https://open.alberta.ca/dataset/7c762843-de51-4dcb-b0e0-fdc48a194135/resource/add0b49d-bf40-452e-8823-1c7ad6ef1626/download/alberta-lab-test-results-delivery-hl7-messaging-summary-3.6.pdf) records approval on 10 October 2018 and identifies the CDA scope change on numbered p. 2, footnote 1.
- **R22** [CPSA Continuity of Care](https://cpsa.ca/physicians/standards-of-practice/continuity-of-care/) — physician regulator standard, reissued 1 April 2022, marked under review at retrieval, clauses 1–7.
- **R23** [Government of Alberta, HISCA Diagnostic Imaging Text and Other Transcribed Reports 0.5](https://open.alberta.ca/dataset/2a987df6-4088-4ae8-a4a9-8e7e3a2f94d2/resource/9182e878-66f1-44fc-a71c-a74321fb241f/download/health-hisca-alberta-diagnostic-imaging-and-transcribed-reports-message-specification-version-0-.pdf) — accepted in draft on 28 April 2011, pp. 1, 23–25, 34, 39–43, 47, 52–55, 57 and 67.
