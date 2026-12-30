# Alberta Netcare launch, privacy and patient attachment

> **Provincial comparison** · [Netcare profile B](netcare.md) · [Results routing](routing.md)
>
> Keep chart launch disabled under FR-NC-3. Public guidance supports a
> one-way browser launch. It leaves the live protocol and approval of any
> particular build to the provincial conformance process (N1–N2).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. Which Juno does the province recognize?

The [reviewed Spring Boot revision](README.md#evidence-boundary) has an
organization setting, an optional provider identifier and deployment
configuration. Neither setting enables the control. The launcher and logout
in FR-NC-4 through FR-NC-6 are offline comparison cases. The public lists
identify vendor products, with different reporting periods and columns.

| Published record | Evidence concerning Juno | Limit of comparison |
| --- | --- | --- |
| 18 October 2022 (N3, superseded) | Cloud Practice Inc., Juno EMR 2022-04-12.0, Alberta Netcare Portal entry dated 1 September 2022 | Identifies a product version without a repository revision. |
| 21 April 2026 (N4, superseded) | WELL Health, Juno EMR, date pending. Launcher and combined CII/CPAR entries in progress. | The combined entry cannot resolve individual functions. |
| 19 November 2026 (N5) | WELL Health, Juno EMR, last conformed 13 August 2026. Completion marks for Netcare Portal Launcher and Patient Panels. | Blank cells for other capabilities establish neither completion nor absence of functionality. |

Read the marks against each PDF's visual legend. The November publication
postdates the August release target. Neither CARLOS nor OSCAR Pro appears
under those names in that edition (N5). Netcare’s CII/CPAR overview gives
examples of supporting EMRs without naming Juno (N23). Use the dated,
capability-specific listing for the narrower question of panel conformance.
Primary and Preventative Health Services (PPHS) describes the list as
informational (N2 §1). None of these entries supplies sign-off for this
branch, a fork, a deployed clinic or a specific user.

## 2. Decisions before a live launch

| Decision | Published guidance | Proposed evidence for this project |
| --- | --- | --- |
| Is this product approved for this interface? | PPHS uses vendor intake, engagement and commitment, high-level design approval before development, detailed design approval, internal tests, joint scripted conformance, user and process documentation and sign-off. The Alberta Netcare Portal (ANP) Parameter-Launched Browser (PLB) uses existing site and user access, so the limited production rollout phase does not apply to PLB (N1, N2 §§2.1–2.2, 4). | Record the covered product, interface, version, approval and change history. Treat the FR-NC-2 conformance code as configuration only. Track quarterly first-year check-ins for new vendors, annual check-ins thereafter and targeted reconformance when specifications change (N2 §§1, 2.3). |
| Is this community site ready? | For Alberta community providers, registration involves eHealth Services, an expedited privacy impact assessment (PIA), provincial Organizational Readiness Assessment (pORA), custodian declaration and user registration. The custodian and PPHS security manager sign the reviewed pORA. Approval lasts two years. AHS and Health Shared Services facilities already undergo security verification (N6–N7). | Verify the deployment setting, responsible custodian, site status, declaration and applicable review dates separately from the organization switch. |
| Can this person act here? | The facility's Authorized Approver administers accounts and roles, including disabling departing users. Community remote access uses a SecurID token. Users with multiple sites select the current facility. Access is limited by role and need (N2 §1.3, N6, N10, N13–N14). | Keep authentication and facility choice under provincial control. An FR-NC-1 provider ID or a signed-in EMR session alone supplies insufficient evidence of portal authority. |

### Which privacy assessment changes?

The Office of the Information and Privacy Commissioner of Alberta (OIPC)
explains the Health Information Act (HIA) section 64 requirement for the
custodian to submit a PIA for review and comment before implementing relevant
new or changed systems or practices involving identifying health information
(N8). For a participating clinic moving EMRs, check three files separately.

- **EMR.** Submit a new PIA for the replacement system (N8, Netcare).
- **Community Information Integration (CII) and Central Patient Attachment
  Registry (CPAR).** Submit a new PIA referencing the new EMR. Submit the
  EMR assessment first. If the file number is pending, explain this in
  the CII/CPAR submission (N8, CII/CPAR).
- **Expedited Netcare.** An EMR change alone need not trigger resubmission
  if the relevant organizational practices are unchanged. Adding custodians
  requires an amendment. Replacing the submitting custodian requires a new
  submission and attention to terminating prior access (N8, Netcare).

Registration guidance still refers to PIA acceptance (N6, step 2).
Effective 1 October 2024 the OIPC replaced acceptance decisions with closing
letters that may include recommendations (N8–N9). Confirm current access
evidence with eHealth Services. A closing letter alone cannot establish
access. This comparison uses agency guidance and leaves legal review to the
custodian.

## 3. What crosses the browser boundary?

**Published interface.** The PLB carries the current user and patient
context from the vendor application to a browser in one direction. The
Provincial Client Registry (PCR) has separate identity, demographic import
and insurance eligibility functions. Drug and immunization exchanges are
also distinct integrations (N1, N2 §§1.2–1.3). A successful browser action
therefore gives no evidence of a chart match, a coverage decision under
[FR-BI-4](billing.md), an imported record or a result acknowledgement.

**Patient identification.** ANP's manual search guide describes PHN/ULI,
alternative identifier types, role-dependent demographic searches, possible
multiple matches and mask indicators (N11). FR-NC-4 accepts whitespace.
FR-NC-5 labels the chart's personal health number as an Alberta unique
lifetime identifier. The [import rules](patient-import.md) can retain a PHN
without selecting a ULI. The manual search guide supplies no general rule
permitting that substitution for PLB. Resolve issuer, type, validation and
the response to ambiguous identity against the approved specification.

**Protocol still required.** PPHS makes detailed specifications and
examples available through individually authorized vendor access following
engagement (N2 §§3.1–3.3). Obtain the applicable destinations, transport,
parameter and encoding rules, identity binding, token flow, session reuse
and logout behavior before designing a live interface. The historical
nested browser request and reusable window in FR-NC-5 establish none of
these requirements. Use simulated partners locally. Reserve provincial
sandbox testing for assigned sites, users and test patients (N2 §3.3).

### Privacy during and after access

- **Masking.** A Netcare mask leaves first and last name, birth date, gender
  and PHN visible for identification. It applies within Netcare. A local
  [Calgary consent warning](calgary-results.md) or a confidential document
  flag in FR-RT-5 cannot establish its state. Unmasking requires applicable
  grounds such as consent or clinical necessity and is logged for audit.
  It is specific to the user. Rescinding a mask is a different process
  (N12–N13).
- **Session end.** ANP instructs users to log out and close the browser.
  The inactivity timeout defaults to 30 minutes and can be changed
  (N10). The masking FAQ describes the same user's access continuing through
  an open session and for 20 minutes after logout. Re-entry in that interval
  preserves the unmasked view and the interval restarts at the next logout
  (N12). FR-NC-6 can submit logout without a response. Avoid promises of
  immediate remasking, confirmed remote sign-out or a shared EMR timeout.
- **Evidence of access.** The province audits accesses and individuals can
  request a Netcare audit log (N10, N14–N15). A local launch attempt only
  documents what the EMR attempted. A blocked browser, abandoned login
  or interrupted logout can leave the external outcome unknown (FR-NC-5–6).
- **Suspected disclosure.** Netcare directs suspected breaches through the
  Provincial Reportable Incident Response Process (PRIRP). The 2018 guide
  distinguishes a single inadvertent incorrect entry from provincially
  reportable confidentiality incidents (N16–N17). Escalate for privacy
  review instead of automatically applying that exception. Separately, the
  custodian assesses risk of harm under Health Information Regulation
  section 8.1. When risk exists, HIA guidance calls for written notice as
  soon as practicable to affected individuals, the Commissioner and the
  responsible minister (N18).

## 4. Panel attachment, encounter exchange and routing

CII/CPAR supports two-way data exchange. An **attachment** here means
a confirmed patient–primary provider relationship within a panel (N23).
Keep the following outcomes independent.

1. **CII.** Community encounters can contribute to the Community Encounter
   Digest. Consultation reports can be shared through Netcare. The vendor
   sandbox validates encounters and reports individually and provides
   reasons for failures (N2 §§1.2, 3.3.1).
2. **CPAR.** A panel has its own submission outcome and its patient
   attachments have individual validation outcomes. Panel administrators
   select an authorized panel, include ended relationships explicitly when
   searching history, and distinguish demographic discrepancies, panel
   conflicts and metrics (N2 §3.3.1, N19 pp. 6–10).
3. **Notifications.** eNotifications support primary provider awareness of
   hospitalizations, day surgery or emergency department discharges. The
   sandbox generates admission, discharge and transfer (ADT) notifications
   based on successful CPAR panel submissions (N2 §§1.2, 3.3.1). This
   describes a separate exchange from the PLB.
4. **Results.** AHS eDelivery selects a destination using the provider and
   location in the result. The general default for a missing
   Connect Care location is the provider's primary site (N22). Check
   specific workflow preferences and known care locations first, as
   described in the [AHS routing comparison](alberta-results.md). The
   patient identifier does not choose the delivery site. Local chart
   linkage, recipient matching, prior-version
   recipients and inbox handling are subsequent, distinct decisions
   ([FR-RT-1 through FR-RT-7](routing.md)).

### Reconciling the panel with the displayed provider

The participant FAQ describes monthly EMR uploads by the 21st, extraction
at month end and ANP refresh within days. For actual submissions check the
panel's displayed submission period (N19 p. 22, N20 question 4). Name and
specialty come from the Provider Registry and clinic from the Delivery Site
Registry. ANP users with demographics access can see multiple relationships,
most recently confirmed first. A family physician and a paediatrician may
both be valid (N20 pp. 1–3, N21 pp. 1–3).

For an unexpected display, compare eligibility in the EMR at upload time,
the submitted list, processing details, demographic mismatch and conflict
reports, the relationship in CPAR and the subsequent ANP refresh. Correct
automatically submitted data in the EMR. Distinguish manual panel maintenance.
Escalate unexplained discrepancies to CII Operations (N19 pp. 8–10, 15–22,
N20 questions 5–8). **Proposed routing rule** — never infer a report
recipient or override a restricted document's recipient rules from a panel
position, a portal display or a prior launch.

## 5. Proposed verification before implementation

Use synthetic records and simulated partners. These project checks extend
the historical comparisons. PPHS supplies its own conformance scripts
(N2 §2.2).

| Case | Stimulus | Expected project decision |
| --- | --- | --- |
| GOV-NC-01 | Set both the clinic switch and a provider ID and present the November Juno listing. | Keep FR-NC-3 intact. Require product-specific evidence before any live change (N2, N5). |
| GOV-NC-02 | Review a community site with a pORA more than two years old and an OIPC closing letter. | Flag readiness for review and verify current site evidence. Track the letter separately (N6–N9). |
| GOV-NC-03 | Migrate the EMR at a CII/CPAR clinic, then replace the lead custodian. | Identify new EMR and CII/CPAR submissions for migration. Add expedited Netcare resubmission and prior access review for succession (N8). |
| GOV-NC-04 | Change facility, remove a role or disable a departing user while a launch is pending. | Discard stale context. Require current authorized site and user before retry (N6, N10). |
| GOV-NC-05 | Supply whitespace, an unknown issuer, a non-Alberta card or conflicting PHN and ULI. | Block unverified Alberta context. Preserve valid leading zeros. Never infer eligibility or silently retry by demographics (N2, N11, FR-NC-4–5). |
| GOV-NC-06 | Start for chart A, then switch to B before browser handoff. Repeat with a blocked window. | Cancel stale sends. Show no success or automatic retry. Warn that a previously opened portal may show another chart (N2 §1.3). |
| GOV-NC-07 | Trace a synthetic launch through browser history, referrers, diagnostics and telemetry. | Document residual exposures for privacy review. Exclude raw launch requests, identifiers and credentials from routine diagnostics. Hold release for unresolved disclosures (N8, N14). |
| GOV-NC-08 | Simulate unmasking by user A, then user B on the same workstation and A returning after ten minutes. | Prevent cross-user reuse. Explain possible continued access for A. Keep local consent flags unchanged (N12–N13). |
| GOV-NC-09 | Lose the remote logout response and expire the local session. | Complete local sign-out. Mark remote state unknown and provide portal logout and browser closure guidance (N10, FR-NC-6). |
| GOV-NC-10 | Investigate a suspected wrong-chart launch. | Preserve protected evidence of actor, site, time, chart reference and attempt outcome. Seek portal audit evidence separately. Refer both incident classification and harm review to responsible staff (N14–N18). |
| GOV-NC-11 | Submit records with missing birth, confirmation or last visit dates, confirmation or visit dates before birth or in the future. | Identify affected attachments and reasons. Correct automated submissions in the EMR before resubmission (N19 pp. 20–21). |
| GOV-NC-12 | Submit duplicate attachments, an unresolved ULI and a PCR death indication. | Reconcile duplicate and identity errors. Exclude new deceased attachments and investigate existing ones through demographic mismatch review (N19 pp. 20–21). |
| GOV-NC-13 | Delay processing, then return an ignored earlier submission, record errors in its successor and a separate whole-panel failure. | Recheck pending results in one to two days without blind resubmission. Separate superseded, partial and failed outcomes. Check panel number, provider and window for rejected submissions (N19 pp. 8–10, 21–22). |
| GOV-NC-14 | Accept a panel, reject a consult and deliver a simulated ADT event. | Preserve separate outcomes. Neither panel success nor event receipt acknowledges the consult or marks a local result reviewed (N2 §3.3.1, FR-RT-7). |
| GOV-NC-15 | Reverse two confirmed providers' display order. Simulate an upstream default after checking location preferences for a restricted correction. | Preserve the site selected upstream. Do not reroute locally based on panel order. Recheck local candidates and confidentiality independently of CPAR order, including inherited recipients (N20–N22, FR-RT-4–6). |

## 6. Public sources

Reviewed 29 December 2026. Dates below are publication or revision dates
where shown. Page numbers refer to printed pages. Superseded editions serve
only as historical evidence.

- **N1** [Alberta Netcare vendor integrations](https://www.albertanetcare.ca/Vendors.htm), ANP, PCR, CII/CPAR and Conformance Process.
- **N2** [PPHS conformance overview v1.6](https://open.alberta.ca/dataset/1b21791a-012a-4d02-b11b-2c560827b9a3/resource/1f96d4ce-dbfd-474e-b00f-209860bcc120/download/pphs-conformance-overview-version-1-6.pdf), 31 July 2026, pp. 4–6, 8–11.
- **N3** [Conformed vendors through September 2022](https://open.alberta.ca/dataset/7c9902c5-8b73-4d1a-808c-c1d70beb2042/resource/80167ad1-aeab-4732-9a2f-d1a748219ade/download/health-conformed-vendors-list-2022-09.pdf), 18 October 2022, p. 4.
- **N4** [Conformed vendors, April 2026](https://open.alberta.ca/dataset/7c9902c5-8b73-4d1a-808c-c1d70beb2042/resource/5664d56d-8c10-4c4f-8307-05c08120f064/download/pphs-conformed-vendors-list-2026-04.pdf), 21 April 2026, p. 4.
- **N5** [Conformed vendors, November 2026](https://open.alberta.ca/dataset/7c9902c5-8b73-4d1a-808c-c1d70beb2042/resource/d2d7499e-d265-4687-b389-6fbff24c32a2/download/pphs-conformed-vendors-list-2026-11.pdf), 19 November 2026, pp. 4–5.

- **N6** [Alberta Netcare registration](https://www.albertanetcare.ca/Registration.htm), community facility steps 1–5.
- **N7** [Provincial Organizational Readiness Assessment FAQ](https://www.albertanetcare.ca/documents/pORA_Fact_Sheet.pdf), December 2026, pp. 1–2.
- **N8** [OIPC privacy impact assessment FAQ](https://oipc.ab.ca/resource/privacy-impact-assessments-frequently-asked-questions/), HIA section 64, Netcare, CII/CPAR and changes to the process.
- **N9** [OIPC privacy impact assessment process update](https://oipc.ab.ca/resource/changes-to-privacy-impact-assessment-process-now-in-effect-as-of-october-1-2024/), April 2026, section on process changes.

- **N10** [Alberta Netcare Portal FAQ](https://www.albertanetcare.ca/learningcentre/ANP-FAQ.htm), login, multiple facilities, auditing and Logging Out.
- **N11** [How to locate a patient’s EHR](https://www.albertanetcare.ca/learningcentre/documents/ANP_QR_LocatePatientEHR.pdf), November 2018, pp. 1–2.
- **N12** [Netcare masking FAQ](https://www.albertanetcare.ca/learningcentre/Netcare-Masking.htm), General Questions and Unmasking a Patient Record.
- **N13** [Alberta Netcare privacy and security](https://www.albertanetcare.ca/PrivacySecurity.htm), role-based access and Masking Information in the EHR.
- **N14** [Learning Centre privacy and security](https://www.albertanetcare.ca/learningcentre/Privacy-Security.htm), HIA safeguards and auditing.
- **N15** [OIPC Netcare rights](https://oipc.ab.ca/resource/netcare-know-your-rights/), May 2013, requesting an audit log.

- **N16** [Netcare privacy and security breaches](https://www.albertanetcare.ca/learningcentre/privacy-security-breaches.htm), reporting suspected incidents.
- **N17** [Provincial Reportable Incident Response Process v1.1](https://www.albertanetcare.ca/learningcentre/documents/Guide-PRIRP.pdf), October 2018, pp. 2–3.
- **N18** [Alberta Health Information Act overview](https://www.alberta.ca/health-information-act), Mandatory breach reporting.

- **N19** [CPAR Panel Administrator guide](https://www.albertanetcare.ca/learningcentre/documents/CPAR-Panel-Admin-Guide.pdf), September 2025, pp. 6–10, 15–22.
- **N20** [CPAR primary provider display for participants](https://www.albertanetcare.ca/learningcentre/documents/FAQ-for-CPAR-Participant-CPAR-Primary-Provider-in-ANP.pdf), August 2025, pp. 1–3, questions 1–8.
- **N21** [CPAR primary provider display for ANP users](https://www.albertanetcare.ca/learningcentre/documents/FAQ-for-ANP-Users-Display-of-CPAR-Primary-Provider.pdf), November 2024, pp. 1–3.
- **N22** [AHS eDelivery](https://www.albertahealthservices.ca/info/Page15302.aspx), service description and delivery location.
- **N23** [Netcare CII/CPAR project](https://www.albertanetcare.ca/CII.htm), Overview and Current Status.
