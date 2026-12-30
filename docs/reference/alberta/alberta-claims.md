# Alberta physician claims and H-Link

> **Public requirements comparison** · Government of Alberta · Checked 2026-12-29
>
> Draft for independent implementation. See [scope and conventions](README.md).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. What a successful handoff proves

The Juno and Spring Boot [billing workflows](billing.md) cover provider
defaults, a partner eligibility check, an invoice handoff and a reports
view. None of FR-BI-1 through FR-BI-8 establishes receipt of a claim by the
Alberta Health Care Insurance Plan (AHCIP). A clinic needs evidence of
receipt, assessment and settlement even when its accredited submitter does
all the electronic filing. (H, Accreditation benefits. G §§3.2–3.5, 6.1, 6.6.)

This comparison concerns Alberta physician fee-for-service claims. The FR
identifiers describe observed behaviour. Capitalized source keys refer to
the [publications below](#8-government-sources). Proposed checks and
verification cases describe a possible clinic workflow, including checks
that can take place at a partner. They make no claim about any vendor's
capabilities, accreditation or access. The guide is advisory. Confirm the
applicable legislation and amendments before relying on deadlines, payee
rules or retention periods. Only the catalogue records for the regulation
and its 2026 amendment were verified here. (G p. 2, LAW, ORDER.)

| Observed boundary | Public evidence | Proposed check before relying on it |
| --- | --- | --- |
| FR-BI-1 selects the editor by configuration. FR-BI-6 can fall back to the signed-in user. | G pp. 24–26, 43. H, Overview. | Identify who actually provided each service, their eligible business arrangement (BA) and the authorized submitter. A change of editor region grants no authority. |
| FR-BI-2 saves one set of defaults, including a source value. [FR-IM-4](patient-import.md) can replace an invalid imported BA with zero. | G pp. 24–25, 43–46. GEN156 p. 1. | Resolve a real BA per service. Preserve the original identifier and reject an import error placeholder. Never derive the submitter's claim prefix from the two-character source preference. |
| FR-BI-3 searches facilities using the current business date, excludes both boundaries and lists all skills and centres. | F, claim submission requirements and §§I–VII. G pp. 25–26, 45. | Verify the actual site, department, physician skill and service date. A search miss or a listed choice is insufficient evidence. |
| FR-BI-4 and FR-BI-5 distinguish unavailable, fresh and cached coverage. [FR-REG-2](registration.md) checks raw length on entry. | G pp. 31–32, 44. GEN161 p. 1. | Require evidence for this patient and date of service. Preserve when and how the check was made and whether the result was current. |
| For a supplied X, FR-BI-6 sends X in J and a blank in B. | G §§3.12, 5.3. GEN145 p. 2. | Retain the recorded value. If the receiving process needs information it cannot represent, surface it for authorized resolution before filing. Avoid inference or substitution. |
| FR-BI-7 opens filtered or general reports. | H, Accreditation benefits. G pp. 70–77. | Confirm access to batch results, assessments and account statements through the responsible party. Reconcile each separately. |
| FR-BI-8 warns about length and accepts some shorter referral numbers. | G p. 46. NOV rules 4.4.3, 4.4.6, 4.4.8. | Check the referring practitioner's identity, authority and request against the billed service. A unique directory entry cannot establish those facts. |

[FR-ID-1 to FR-ID-5](provider-identity.md) also distinguish Connect Care,
site and delivery identifiers. Keep these in their own contexts. Confirm the
assigned claim identifiers separately. (G pp. 43, 45–46.)

## 2. Who may submit and receive payment

**Registration.** The live forms index distinguishes practitioner or
corporation registration (AHC11234), skill validation (AHC13188), facility
registration (AHC0910A) and opening, amending or ending a BA or membership
(AHC11236). Use the forms index to resolve the inconsistent skill form
numbers in the guide (AHC13188 on p. 25 and AHC11388 on p. 43).
A physician can participate in several BAs and a BA
can have several physicians. Each participating physician needs an actual
link. Every claim needs a BA. The arrangement identifies the payee,
statement destination and authorized submitter. Keep membership, banking
authority and ability to view statements separate. (FORMS, AHCIP business
forms. G §§1.6–1.7, pp. 24–26, 43.)

**Responsibility.** Use the performing physician's practitioner identifier
(PRAC ID). A corporation can be the payee but its identifier cannot replace
the physician's. A locum needs their own BA. Record the applicable locum
arrangement according to payee and submitter. A blank skill can select a
registered primary default. Supply the applicable skill explicitly for a
different skill or an unresolved default. The physician remains responsible
for third-party filings. Update or close the relationship at departure.
When changing submitters the guide recommends a new BA or completing
outstanding processing, including resubmissions, before switching.
Preserve old statement access and claim history in the transition plan.
(G §§1.6, 1.11, pp. 43, 45–46. MED279 p. 1.)

**Submission options.** H-Link normally requires an accredited submitter
attached to the BA. Use that submitter, register the
submitter/client relationship with AHC11236 or apply for the submitter role
with AHC2210. For a submitter using the portal without secure file transfer
protocol (SFTP), H-Link specifies a key fob and administrator and user
forms AHC2208 and AHC2209. A successful connection test completes
accreditation. Compliant vendor software can exempt a submitter from
system testing. The ministry requires compliant files even though it
does not require software approval. The submitter handles data verification,
billing and reconciliation systems. (H, Apply for H-Link through Test your
H-Link connection. G §1.6.4.)

**Locum exception.** The locum needs their own PRAC ID and BA. The
practice's accredited submitter may file without being attached to the
locum's BA. In all four cases the service provider is the locum. The payee
and submitter determine the two arrangement fields (G §1.11, pp. 27–28,
GEN156 pp. 4–5 for the PCPCM examples).

| Payee | Submitter used | BA field | Locum BA field |
| --- | --- | --- | --- |
| Practice | Practice's | Practice | Blank |
| Practice | Locum's | Practice | Locum |
| Locum | Locum's | Locum | Blank |
| Locum | Practice's | Locum | Practice |

**Technical limit.** H names the Electronic Claims Submission Specifications
Manual. This review could verify the public field guidance in G §3.7 but
could not verify a current public copy of that manual. Before direct
submission obtain the current specifications and approved submitter package,
confirm supported transactions, file and batch layouts, encoding, identifier
widths, response correlation, duplicate handling, retry rules and required
testing. For partner filing, document who performs each check and supplies
each receipt. Keep unresolved transmission outcomes pending until the
submitter can confirm what was received.

## 3. Coverage and exceptions at the billing boundary

See [Alberta registration](alberta-registration.md) for identity evidence,
card types and jurisdiction. [FR-REG-4 through FR-REG-6](registration.md)
describe BC correction and Ontario reciprocal exports involving an Alberta
card. They do not supply an Alberta claim layout.

- **Ordinary Alberta claim.** An Alberta personal health number (PHN) is nine
  digits. Verify coverage for the service date regardless of the card format.
  The guide identifies the telephone verification service, Alberta Netcare
  and facility admission or registration records as ways to check. A partner
  timeout with a previous positive leaves the current check unresolved.
  Record the source, effective date, response date and reason for any manual
  decision. (G §§2.1–2.2, pp. 31–32, 44. GEN161 p. 1. GEN145 Appendix A.)
- **Reciprocal physician claim in Alberta.** For an eligible visitor with a
  valid home plan, retain the home registration number and recovery code
  on every claim. Apply the home plan's formatting rules, for example
  omitting the two trailing letters on an Ontario card where present.
  Until assigned an Alberta processing PHN, leave the base PHN blank and
  supply recipient details. Thereafter use that PHN alongside the original
  plan information. Keep it distinct from Alberta eligibility. Review
  exclusions including Quebec, workplace injury, confidential services and
  virtual care. The Quebec professional form and hospital reciprocal forms
  have separate purposes. (G pp. 44, 46, 49, 56–59, 63. FORMS, Reciprocal
  billing. GEN145 Appendix B.)
- **Good faith.** Only consider medically required insured care on the
  documented basis for a likely unregistered resident or a covered visitor
  from a reciprocal plan missing a valid card. Follow the registration and
  verification steps in GEN145 Appendix A, including the patient inquiry
  step if checks fail. Retain the evidence relied on and inform a resident
  how to register. Check the exclusions in Appendix B, including
  unsubstantiated outside coverage. A failed check alone does not establish
  this pathway. Escalate uncertain cases. (GEN145 pp. 1–2, Appendices A–B.)
- **Good faith payload.** Set the good faith indicator to `Y`. Leave both
  recipient unique lifetime identifier (ULI) and registration number empty.
  Include surname, given name, date of birth, gender and complete address with postal code in the person
  data. Follow the address restrictions on punctuation, dashes and
  abbreviations. Use the service facility address for a person without a
  fixed address. Add text only if the service requires it. GEN149 provided
  a limited resubmission exception for specific retroactive coverage
  refusals involving service dates from 2022-04-01 to 2024-02-06. Do not
  extend it to current services. (GEN145 p. 2. GEN149 p. 1.)
- **Alberta newborn without a known PHN.** Supply the birth category and
  newborn's person details. Put the mother's or guardian's PHN in those
  details and leave the base recipient PHN empty. Distinguish unnamed
  multiples with supporting information. Use the newborn's own PHN once
  assigned, without the temporary birth details. G gives conflicting
  multiple-birth values (`MULT` on p. 47 and `MULTI` on p. 62). Confirm
  the current code before encoding this case. (G pp. 44, 47, 49, 62.)
- **Patient confidentiality.** For a request to omit a service from the
  patient's Statement of Benefits Paid, use the confidential indicator
  `Y`. This controls a named statement. Keep clinical record access and
  professional reconciliation independent. (G pp. 47, 63 §5.5.)

## 4. What to check on each service

### Place of service

The facility number identifies an address and remains tied to it. The
functional centre describes the unit where care occurred. Retain the
listing version and facility confirmation applicable to the service. The
October listing shows an effective date of 2026-10-02. It does not establish
the endpoint rules for the date fields in FR-BI-3. (G §1.7. F, introduction
and facility listing header.)

| Situation | Check against the public guidance |
| --- | --- |
| Registered inpatient or outpatient in a publicly funded hospital clinic | Use the hospital number and applicable centre. Surgery illustrates the distinction between `SURG` for admitted patients and `D/N` for outpatients. (F §I.) |
| Private leased office inside that hospital, patient outside the hospital registration | Use the office number. Resolve a missing office registration with the ministry. The guide leaves the centre blank for offices and non-hospital surgical facilities. (F, claim submission requirements. G p. 38.) |
| Nursing home, community mental health clinic, provincial correctional centre or designated mental health facility | For qualifying services, a blank centre can default respectively to `LTC`, `EXRM`, `CLNC` or `PRGR`. The facility number remains required. Certified urgent or advanced ambulatory sites require the applicable centre. (F §§III–VII.) |
| Unregistered location | Omit the facility number. Use `HOME` for the patient's home or `OTHR` elsewhere. A physician working only virtually from home gets no facility number for that home. Check the virtual service rules separately. (G pp. 26, 45, 62–63.) |
| Components at two sites | Retain the service site and the separate originating facility or location. Enter the originating encounter date when an originating facility is present. Confirm contracted service numbers with the facility operator. (G pp. 45, 48.) |

### Information for the submitter

The following are logical inputs from the Physician's Resource Guide.
Apply them to the relevant transaction type. Corrections differ from new
claims as described in section 6.

1. **Base claim (`CIB1`).** For every new claim resolve the practitioner,
   BA, skill, recipient, setting, relevant indicators, payee and service.
   Use the service start date (`YYYYMMDD`) and the applicable health service
   code (HSC) from the Schedule of Medical Benefits (SOMB) procedure list.
   For diagnoses use the specific Alberta ICD-9 code, primary first with
   space for two secondary diagnoses. Validate their relevance to the HSC.
   A patient under 14 cannot be the payee. For by-assessment and unlisted
   procedures supply the requested amount and justification. Avoid mapping
   an unlisted procedure to a merely similar listed service. (G pp. 43–48,
   §3.11. FEES, Fee resources. DX, Resources.)
2. **Visits and quantities.** A separate encounter number can distinguish a
   same-day return for a different or worsened condition. Continuation and
   physician-initiated services keep the encounter number. Use calls for the
   quantity or time units, up to three digits. For services above the
   price-list maximum, supply actual calls and supporting information for
   consideration. The guide warns of automatic reduction without support.
   For HSC `03.03D` record admission and first visit dates, split runs after
   99 consecutive visit days or at an interruption, and preserve the original
   admission date. The April and November procedure notes limit that code to once
   daily per physician and patient, with specialist rates restricted to
   referred visits. (G pp. 44–45, 48. AP and NP, HSC `03.03D` notes 1–3.)
3. **Modifiers.** Check each role and time modifier against the service's
   price list and modifier definitions. Enter applicable explicit modifiers.
   A missing surgical role can imply surgeon. Leave implicit adjustments,
   such as automatic tray fees, to assessment. (G §3.9, pp. 50–51. FEES,
   Schedule of Medical Benefits.) For example, the November price list marks
   `COINPT` as explicit for `03.03D`. Check for complicating multi-system
   disease and at least 20 minutes of daily management. Limit the modifier
   to once per physician and patient each day. The assessment
   system derives anaesthetic time units (`ANU`) from calls with the applicable
   role. (AP and NP, HSC `03.03D` note 4. PRICE pp. 12–13. MOD, COINPT and ANU.)
4. **People (`CPD1`).** Identify the role separately for an unknown-PHN
   newborn, good faith recipient, reciprocal recipient without a processing
   PHN, other payee without a known PHN or qualifying outside referrer.
   Preserve the facts for each person without replacing the patient's
   chart identity. (G pp. 46–50. GEN145 p. 2.)
5. **Evidence (`CST1` and `CTX1`).** Include supporting text only when
   needed for the individual procedure. Up to 14 other claims can refer to
   one claim's text when that text applies to each. Flag any required
   separate paper documentation and link it by claim number at submission.
   Check service-specific text and prior approval rules for gender-restricted
   procedures. FR-BI-6's sex conversion cannot resolve those requirements.
   (G pp. 47, 49, 55.)

### Consultation decisions

For a consultation benefit, document a request from a profession authorized
by rule 4.4.3 and identify any permitted agent. A repeat consultation needs
a further request from the referring side. For an Alberta referrer use a
valid referring PRAC ID. The guide points to the H-Link Practitioner ID
Extract Report. Rule 4.4.8 identifies services requiring referral numbers
and marks prohibitions on self-referral. Apply specific exceptions, such
as no referral required for `X 27D` and self-referral allowed for `X 27F`.
For an Alberta patient referred by an out-of-province physician, omit the Alberta
referral number, set the outside referral indicator and supply the referring
provider's person data. Omit that indicator for a reciprocal claim.
(G pp. 46, 50. APR and NOV, rules 4.4.3, 4.4.6, 4.4.8.)

## 5. Which edition applies

Keep the service date, rule effective date, publication date and assessment
date separately. Link the procedure list, price list, governing rules,
modifier definitions and explanatory codes to their edition. The August
2026 comparison uses the April schedule. Apply later guidance according
to its stated dates, including any explicit retroactive adjustments. (FEES, SOMB archive. APR and NOV, title pages.
MED291 and MED295, supplements.)

| Public change | Consequence for a review |
| --- | --- |
| MED289 p. 1, reversals beginning 2026-02-09 | Review self-referred telephone consultation submissions from February 2024 through January 2025 for `03.01LJ`, `03.01LK` and `03.01LL`. The notice calls for a change with the prescribed explanatory text within 90 days of reassessment only where a valid referring practitioner actually initiated the service. Flag resulting recoveries separately. |
| MED291 p. 1 and attachments A–C, April schedule | Apply the 2026-04-01 changes separately from the targeted changes dated 2025-03-14 and 2025-04-01. Match the skill as well as the HSC where specified. |
| MED294 pp. 1–2, October payment | The 2025–26 fee-for-service lump sum follows each original BA and identifies the physician on the Statement of Account. No individual reassessment or accompanying Statement of Assessment is expected for this payment. |
| MED295 p. 1 and technical supplement pp. 3–6, November schedule | The 2026-11-17 bulletin gives 2026-11-16 as the new schedule date. Retire `03.05JA` and `03.05JC` for that edition. Apply the specific 2025-04-01 procedure combination amendment on p. 3 separately, including its anaesthesia exception. |
| MED295 technical supplement p. 6, `03.01OA` | For the new secure consultation code check nurse practitioner initiation and practice setting, patient awareness, physician advice within 30 days, documentation, daily limit of ten per physician and restrictions on overlapping services. Review the secure video and privacy assessment conditions where applicable. Merely transmitting results is insufficient. |

**August example.** MED295 p. 1 describes retroactive lump sums for
2025-04-01 through 2026-11-15. MED294 covers only the fee-for-service
portion through 2026-03-31 paid in October. An eligible August 2026 service
falls in the later portion starting 2026-04-01. Retain its original April
schedule assessment, track any adjustment separately and reconcile the
actual payment. Neither the October deposit nor November prices establish
its settled amount.

**Conflicting code references.** The April procedure list includes
`03.05JA` and `03.05JC`. MED295 removes them and the November procedure
list omits both. November rule 2.8.1 still mentions `03.05JA`. Do not
derive a payable service solely from an example in a governing rule.
Flag this discrepancy for the submitter and use the dated procedure list
to select a candidate for review. (AP and NP, section 03.05. NOV p. 6.
MED295 technical supplement p. 5.)

**Other compensation routes.** GEN156 pp. 2–5 describes a separate Primary
Care Physician Compensation Model (PCPCM) BA. Distinguish in-basket
encounters with discount explanation `99C`, other services, documented
quarter-hour claims (`PC001`–`PC004`) using a designated non-patient ULI,
and panel payments tied to the Central Patient Attachment Registry. Separate
direct, indirect, weekday evening and weekend or holiday time and validate
the applicable daily limits. Verify current program terms and rates before
use. The locum examples on p. 4 leave exactly 28 days unresolved. Never
associate a program time claim with an invented patient. (GEN156, X, entry 99C.)

**Private care boundary.** Alberta's dual practice guidance requires
approval and restricts qualifying physicians, sites and surgeries. It
excludes urgent, emergency and life-threatening indications and describes
record upload and reporting obligations. The business forms page specifies
AHC15245 for retained written acknowledgement of non-plan service information.
Do not infer a private billing entitlement from failed coverage, a provider
preference or an application. (DUAL, Safeguards for public care, Eligible
procedures and facilities, Application process open. FORMS, AHCIP business
forms.)

**Patient-initiated preventive imaging.** The 31 July 2026 change permits
eligible patients to request selected private imaging at participating
accredited sites. It is separate from practitioner self-referral under
rule 4.4.8. Laboratory services were initially excluded. Confirm eligibility,
clinical appropriateness, consent, attestation and cost disclosure. Preserve
priority for medically necessary testing and do not submit the private
service as an AHCIP benefit. Possible reimbursement after a new cancer
diagnosis is a separate decision. Record the result in the electronic health
record and arrange follow-up, including a direct connection to care for
patients without a regular provider. (GEN162 pp. 1–2, PHT p. 3, SEP pp. 1–3.)

The timing guidance changed. GEN162 p. 2 refers both to availability and to
the testing service. The superseded July FAQ uses availability (JUL p. 3).
The 2 September FAQ specifies **in person at the testing facility within
two hours after the service** (SEP p. 3). Record service, availability
and communication times separately. Escalate a delay before the earlier
deadline. A portal upload or a [result in a clinic inbox](alberta-results.md)
cannot confirm that the conversation happened.

## 6. What happened to a claim

### Submission and time

Capture when staff handed off the claim and when Alberta received it.
The guide measures the ordinary 90-day window to Alberta receipt from
service or applicable hospital discharge. For resubmission the
guide refers both to the last transaction and the last assessment statement
showing the claim. Track both dates, warn at the earlier deadline and
resolve discrepancies with the submitter. Do not automatically extend the
period for vendor delays. Refer exceptional circumstances for ministry
review and retain its instructions. (G §§3.2–3.4, pp. 39–40, 74. LAW, ORDER.)

Outside the initial service window but within the qualifying resubmission
period, include the required prior refusal numbers in supporting text. For
a replacement of a refused reciprocal claim include all prior refusal
numbers regardless of that first window. Check for narrowly scoped contrary
instructions, such as the historical GEN149 case. (G §3.3. GEN149 p. 1.)

The ordinary processing cycle has a Thursday 4:30 pm cutoff with payment
normally the following Friday. Manual assessment can extend it. GEN163
p. 1 illustrates why the payment calendar needs dated overrides. H-Link
continues intake during the 2026-12-24 through 2027-01-01 closure, with
no statements produced then. Claims received and assessed from 2026-12-18
through 2026-12-31 have expected payment on 2027-01-08. No payment is
scheduled for 2027-01-01. (G §3.5. GEN163 pp. 1–2.)

### Assessment and correction

Keep the submitter's claim number, every submission attempt, the batch
result and every later assessment. Distinguish applied amounts from
refusals and pending review. The guide defines the following actions for
Alberta's claim process. (H, Accreditation benefits. G §§3.6, 6.3–6.5,
pp. 42, 72–74.)

| Observed situation | Permitted follow-up in the guide |
| --- | --- |
| New service or corrected refusal (`RFSE`) | Add (`A`) with a new number and complete applicable data. Link prior refusals for review. |
| Manual review (`HOLD`) | Await the later statement. Suppress resubmission while held. |
| Applied (`APLY`) at full, reduced or zero amount, ordinary data error | Change (`C`) on the same number with the complete corrected data. A blank can change a previous value. New supporting text is appended. |
| Applied at reduced or zero amount, facts correct | Request reassessment (`R`) on the same number with additional justification and no data changes. The base segment is optional. |
| Applied in error or wrong PHN, performing PRAC ID, BA or locum BA | Delete (`D`) on the same number. If replacement is warranted, add the corrected claim with a new number. A pay-to-patient claim cannot be deleted. Escalate that case. |

**Action while held.** For an unlisted procedure under section 99.09,
track the Claim Summary and required supporting documents against the
claim number. Include the comparable service, justification, work, time
and amount. The guide gives 90 days from submission while held, with
refusal for missing information. Keep this deadline active even when a
duplicate filing is suppressed. Check for overlapping paid services
before treating an adjustment as additional revenue. (G §3.11, pp. 51–52.)

### Statements, payment and review

- Reconcile weekly Statements of Assessment by BA, statement number,
  sequence, date, practitioner and claim number. Check gaps, claimed and
  assessed amounts, results and explanatory codes. `45AA` concerns
  referrer identification, `80G` timeliness and `99C` the PCPCM discount.
  Keep reasons separate from results. `RVRSL` signals a changed amount on
  reassessment. Retain previous amounts for comparison. (G §§6.1, 6.3–6.5.
  X, entries 45AA, 80G, 99C.)
- Match the Statement of Account to the included assessments, other
  payments, recoveries and actual deposit. Separate pay-to-patient items.
  A manual adjustment may lack a linked assessment. AHC0002 is the statement
  request route. Replacement copies can be restricted and suppressed
  assessments may be unavailable for reprint. (G pp. 70, 75, 77. FORMS,
  AHCIP business forms. MED294 pp. 1–2.)
- Keep supporting clinical records, schedules and billing rationale available
  for authorized review. Record the response date specified in the request,
  usually 30 calendar days from the written request, and any extension.
  Later discovery of an error can still require disclosure or repayment.
  The guide cites six years for billing information alongside reconciliation
  and tax considerations. Verify current retention requirements before
  disposing of records. (AUDIT, Compliance review process, Evidence and
  timelines, Voluntary self-disclosure. G pp. 48, 70, 75. LAW.)

## 7. Proposed verification cases

Use fictitious patients, providers, identifiers, statements and a simulated
submitter. These cases test the independent workflow. They do not exercise
a provincial service or replace submitter testing.

| Case | Exercise | Expected evidence |
| --- | --- | --- |
| GOV-CLM-01 | Appointment provider A, treating physician B, signed-in C. Import a rejected BA as zero. | Keep A's defaults available for comparison. Hold filing until B, the applicable BA and an authorized filing route are confirmed. (G pp. 24, 27–28, 43, H.) |
| GOV-CLM-02 | Switch submitters while the former BA has a held claim. Then end the physician's membership. | Retain the original claim and follow-up route. Block new unauthorized use. Do not retransmit the held claim. (G pp. 26, 73, MED279.) |
| GOV-CLM-03 | A vendor reports system testing exemption. Launch a partner invoice and reports page without a receipt. | Record no direct connection accreditation and no evidence of Alberta receipt or assessment from these events. (H.) |
| GOV-CLM-04 | Nine letters pass registration length. A prior positive times out. Then present a number assigned to a reciprocal visitor. | None establishes current Alberta eligibility. Keep the visitor's original plan intact. (G pp. 31–32, 44.) |
| GOV-CLM-05 | Eligible Ontario visitor with two trailing card letters. Repeat after receipt of a processing PHN, then try virtual care. | First claim omits letters and needs recipient details. Subsequent claim uses the processing PHN plus home number and recovery code. Route virtual care out of reciprocal billing. (G pp. 56–58, 63.) |
| GOV-CLM-06 | Eligible good faith case with documented checks and no fixed address. Repeat with insufficient evidence. | Use the facility address, complete person data and empty recipient identifiers in the first case. Hold the second for coverage review. (GEN145, GEN149.) |
| GOV-CLM-07 | Unnamed twins without PHNs, then a statement assigns one baby a number. | Keep both identities separate, put guardian details in the correct role, flag the code conflict and update only the confirmed child. (G pp. 47, 62.) |
| GOV-CLM-08 | Same building, inpatient surgery, outpatient surgery and private leased office visit. | Compare different hospital centres and a separate office number. Block accidental carryover of the hospital centre. (F §I, G p. 38.) |
| GOV-CLM-09 | Leave the centre blank for a registered nursing home, then a certified urgent care site. Record an interpretation originating at another facility. | Recognize the nursing home default only. Require the urgent care centre and retain the two sites and date for the split service. (F §§III, VI, G pp. 45, 48.) |
| GOV-CLM-10 | A return for a worsened condition follows a continuation on the same day. One procedure exceeds its call limit. | Use one encounter for the continuation and another for the return. Keep the actual call count and request supporting detail. (G pp. 44–45.) |
| GOV-CLM-11 | Process 100 consecutive qualifying hospital visit days and an interruption followed by one visit. | Expect 99, 1 and 1 calls in separate runs with the original admission date. Check daily eligibility individually. (G pp. 44, 48, NP §03.03D.) |
| GOV-CLM-12 | Under the November definitions for a qualifying complex inpatient otherwise meeting all conditions, compare 19 and 20 minutes of management and a second same-day modifier request. | The first misses the threshold for `COINPT`. Only the second can qualify. Reject duplicate use for the same physician and patient that day. (NP §03.03D, PRICE pp. 12–13, MOD §COINPT.) |
| GOV-CLM-13 | Try a self-referral for `03.01LJ`, a hypothetical repeated consultation without a fresh request, and an outside physician referral of an Alberta patient. | Flag both unsupported consultations. In the last case keep the outside referral distinct from reciprocal coverage. (NOV rule 4.4, G p. 46, MED289.) |
| GOV-CLM-14 | Use `03.05JA` and `03.01OA` on 2026-11-15 and 2026-11-16. Try an eleventh `03.01OA` that day and advice 31 days after request. | Select the proper edition, surface the obsolete rule reference and exclude the latter two attempts. (AP, NP, NOV rule 2.8.1, MED295.) |
| GOV-CLM-15 | Send to a partner at day 89. Simulate ministry receipt at day 90 or 91. Then vary discharge and last transaction dates. | Use the applicable starting event and actual receipt. Day 91 exceeds the ordinary window. Preserve both resubmission anchors and escalate inconsistent dates. (G pp. 39–40.) |
| GOV-CLM-16 | Import `HOLD` then `APLY` at zero. In a separate case import `RFSE` at zero. | No retry while held. Offer same-number correction or justified reassessment for applied zero. Require a new number on corrected refusal. (G pp. 42, 73–74.) |
| GOV-CLM-17 | Change one ordinary field, then try changing a BA, then deleting a pay-to-patient claim. | Send complete corrected data for the first. Require delete and new add for the second when allowed. Prevent the last deletion. (G p. 42.) |
| GOV-CLM-18 | Replay a statement, skip a sequence, then receive a reversal and an October lump sum for two BAs. Include an August 2026 service. | Count each transaction once, flag the gap, preserve original and revised values and reconcile each BA's manual payment without inventing assessments. Track the August adjustment separately. (G pp. 70–77, MED294, MED295.) |
| GOV-CLM-19 | Receive and assess a claim 2026-12-21. Continue submitting during closure. | Forecast 2027-01-08. Expect no closure-period statements. Wait for actual payment evidence. (GEN163 p. 1.) |
| GOV-CLM-20 | Enter documented PCPCM indirect care without a same-day visit and an ordinary patient visit. | Separate time and encounter identifiers, BA selection and payment components. Keep panel calculations separate. (GEN156 pp. 2–4.) |
| GOV-CLM-21 | Locum receives payment through the host practice's submitter. Switch only the payee to the practice. | Keep the locum PRAC ID. First use the locum BA and practice BA in that order. Then use the practice BA and leave Locum BA blank. (G §1.11.) |
| GOV-CLM-22 | An unlisted service is held with supporting documents outstanding. Compare delivery before day 90 with nothing received by the deadline. | Track the evidence separately. The first case awaits assessment. Expect refusal for missing information in the second. No duplicate filing while held. (G §3.11.) |
| GOV-CLM-23 | In September a private preventive imaging service ends at 10:00. Results become available at 11:30. An unattached patient sees them online at 12:15. | Under SEP p. 3 in-person communication was due by 12:00. Flag the missed action and ensure follow-up. No ordinary insured claim or automatic reimbursement. |

## 8. Government sources

All links were checked on 2026-12-29. Dates on schedules denote applicability.
Dates on bulletins denote publication. For web pages without a revision date,
use the named sections and review date. PDF pages refer to the document's
numbering where present and file order otherwise.

- **G** [Alberta Health Physician’s Resource Guide, 2024-03-14](https://open.alberta.ca/dataset/d79fa4a5-f134-464f-8f49-6787c6408a75/resource/70f56882-e5df-4a80-9035-1d90108c8978/download/hlth-physicians-resource-guide-2024.pdf)
- **H** [H-Link electronic claims system](https://www.alberta.ca/h-link-electronic-claims-system)
- **FORMS** [Health professional business forms](https://www.alberta.ca/health-professional-business-forms)
- **AUDIT** [Health professionals audit and compliance assurance](https://www.alberta.ca/health-professionals-audit-and-compliance-assurance)
- **DUAL** [Dual practice](https://www.alberta.ca/dual-practice)
- **LAW** [Claims for Benefits Regulation, catalogue updated 2026-07-31](https://open.alberta.ca/publications/2006_081)
- **ORDER** [Ministerial Order 22/2026, catalogue entry for Alberta Regulation 192/2026, 2026-07-14](https://open.alberta.ca/publications/pphs-22-2026)
- **FEES** [Fees information for health professionals, SOMB editions and archive](https://www.alberta.ca/fees-health-professionals)
- **DX** [Diagnostic Code Supplement, January 2018 resource listing](https://open.alberta.ca/publications/alberta-health-diagnostic-codes)
- **F** [Facility and functional centre definitions and facility listing, 2026-10-07](https://open.alberta.ca/dataset/a18c14dc-c816-481a-a8c0-f1cd2496e25d/resource/ba46338a-0ee0-463e-a6db-efd4d9c875ed/download/pphs-ahcip-facility-listing-2026-10.pdf)
- **APR** [Medical governing rules, 2026-04-01](https://open.alberta.ca/dataset/1f1d0cc4-cbaa-4793-9b4e-25a4d6f07cac/resource/e74a5e51-5f34-4f7d-acea-1f337c637b98/download/pphs-somb-medical-governing-rules-2026-04.pdf)
- **AP** [Medical procedure list, 2026-04-01](https://open.alberta.ca/dataset/1f1d0cc4-cbaa-4793-9b4e-25a4d6f07cac/resource/7768a642-91ac-44b9-9f92-c13f23fc069d/download/pphs-somb-medical-procedure-list-2026-04.pdf)
- **NOV** [Medical governing rules, 2026-11-16](https://open.alberta.ca/dataset/0750b9e9-ea2c-4409-8fc3-b5fd638605e0/resource/3c363f92-a13c-4728-a3e6-42b5ad1e2d9f/download/pphs-somb-medical-governing-rules-2026-11.pdf)
- **NP** [Medical procedure list, 2026-11-16](https://open.alberta.ca/dataset/0750b9e9-ea2c-4409-8fc3-b5fd638605e0/resource/9c0baab5-286e-4b62-a253-3f94da178af8/download/pphs-somb-medical-procedure-list-2026-11.pdf)
- **PRICE** [Medical price list, 2026-11-16](https://open.alberta.ca/dataset/0750b9e9-ea2c-4409-8fc3-b5fd638605e0/resource/a7b52ffe-6576-4332-9495-22d4531df6b6/download/pphs-somb-medical-price-list-2026-11.pdf)
- **MOD** [Fee modifier definitions, 2026-11-16](https://open.alberta.ca/dataset/0750b9e9-ea2c-4409-8fc3-b5fd638605e0/resource/9dec0a5f-631d-46c7-bdec-319b04ba5965/download/pphs-somb-medical-fee-modifiers-2026-11.pdf)
- **X** [Explanatory codes, 2026-11-16](https://open.alberta.ca/dataset/0750b9e9-ea2c-4409-8fc3-b5fd638605e0/resource/784695f3-f922-4da9-856f-0d684dde3f79/download/pphs-somb-medical-explanatory-codes-2026-11.pdf)
- **GEN145** [GEN 145, Good faith claims, 2024-02-06](https://open.alberta.ca/dataset/ab28f50c-3fae-42c4-9460-86cd547f1043/resource/94f31b45-5195-473f-835d-8713c0743e86/download/hlth-ahcip-bulletin-gen-145-2024-02-06.pdf)
- **GEN149** [GEN 149, Retroactive eligibility and good faith claims, 2024-07-15](https://open.alberta.ca/dataset/ab28f50c-3fae-42c4-9460-86cd547f1043/resource/ac1b2fdc-c15a-4727-b112-1dee81da96d5/download/hlth-ahcip-bulletin-gen-149-2024-07-15.pdf)
- **GEN156** [GEN 156, PCPCM billing, 2025-04-09](https://open.alberta.ca/dataset/0cdbbbe0-c5f2-48cd-aab1-8d567e025466/resource/abc75081-9255-497a-9c84-4c789dd4e327/download/hlth-ahcip-bulletin-gen-156-2025-04-09.pdf)
- **GEN161** [GEN 161, Personal health cards, 2026-07-02](https://open.alberta.ca/dataset/0cdbbbe0-c5f2-48cd-aab1-8d567e025466/resource/6a6cc8d4-79d4-4252-bb85-d2037fe4db50/download/pphs-ahcip-bulletin-gen-161-2026-07.pdf)
- **GEN162** [GEN 162, patient choice and self-referral, 2026-07-31](https://open.alberta.ca/dataset/0cdbbbe0-c5f2-48cd-aab1-8d567e025466/resource/8ca612ec-dc34-4d33-b8b7-c816f8181bd1/download/pphs-ahcip-bulletin-gen-162-2026-07.pdf)
- **PHT** [Preventative health testing service guidance, 2026-07-31](https://open.alberta.ca/dataset/2e1968b3-cb17-4349-a8ec-042e216d7d5a/resource/399e1042-51f1-4c06-a32f-5fbf026217fe/download/pphs-pht-service-guidance-healthcare-professionals-2026.pdf)
- **JUL** [Provider FAQ, 2026-07-30, superseded](https://open.alberta.ca/dataset/dd636cda-97cd-4a5b-a6e2-5c52857324c0/resource/79463329-e6cc-4af4-9d5a-d86031fd6c5c/download/pphs-pht-services-patient-choice-self-referral-faq-regulated-health-practitioners-2026.pdf)
- **SEP** [Provider FAQ, 2026-09-02](https://open.alberta.ca/dataset/dd636cda-97cd-4a5b-a6e2-5c52857324c0/resource/f3ebab52-5639-4f03-9aa2-4f546e110e13/download/pphs-pht-services-patient-choice-self-referral-faq-regulated-health-practitioners-2026-09.pdf)
- **GEN163** [GEN 163, Holiday processing and payments, 2026-12-04](https://open.alberta.ca/dataset/0cdbbbe0-c5f2-48cd-aab1-8d567e025466/resource/b9b7d87c-59bf-4842-a7bc-f37ffff34800/download/pphs-ahcip-bulletin-gen-163-2026-12-04.pdf)
- **MED279** [MED 279, Closing business arrangements, 2025-01-31](https://open.alberta.ca/dataset/58a224a2-0fed-4b1e-b8d5-9f6cf70450c6/resource/6fa306ba-179c-4a75-8f0c-4af23f29b3c4/download/hlth-ahcip-bulletin-med-279-2025-01-31.pdf)
- **MED289** [MED 289, Telephone consultations and invalid practitioner IDs, 2026-02-02](https://open.alberta.ca/dataset/58a224a2-0fed-4b1e-b8d5-9f6cf70450c6/resource/9ef1d8c6-7159-4cb9-bdfa-9d05095be621/download/pphs-ahcip-bulletin-med-289-2026-02-02.pdf)
- **MED291** [MED 291, Market rate amendments, 2026-02-09](https://open.alberta.ca/dataset/58a224a2-0fed-4b1e-b8d5-9f6cf70450c6/resource/9d7378c0-b55b-440a-99c4-44684c9df564/download/pphs-ahcip-bulletin-med-291-2026-02-09.pdf)
- **MED294** [MED 294, Retroactive fee-for-service payments, 2026-10-28](https://open.alberta.ca/dataset/58a224a2-0fed-4b1e-b8d5-9f6cf70450c6/resource/d9ac2a80-07ac-47f9-b5f5-012bf78b1c9b/download/pphs-ahcip-bulletin-med-294-2026-10-28.pdf)
- **MED295** [MED 295, November amendments and technical supplement, 2026-11-17](https://open.alberta.ca/dataset/58a224a2-0fed-4b1e-b8d5-9f6cf70450c6/resource/5d6a6711-fd8b-47fd-a716-a7834b3ef9f3/download/pphs-ahcip-bulletin-med-295-2026-11-17.pdf)
