# Worklist for the 61 native workflows

[Implementation handoff](engine-handoff.md) · [Acceptance protocol](engine-acceptance.md) · [Clinical workbook](https://github.com/carlos-emr/carlos/pull/7414#issuecomment-7917149789) · [Differences](stable-2026-differences.md)

**All entries start pending for the new engine.** The F numbers match the workbook and the order of the [historical migration matrix](matrix.md). Package IDs are data identifiers. Keep the original chart labels and all original registration variants. This file is a planning inventory and must never be loaded into the runtime.

Start only after the JSON-only proof. For every row apply the [common parity tests](engine-acceptance.md#parity-for-every-workflow), [import and recovery checks](engine-acceptance.md#imported-data-and-recovery), all [capability cases](capabilities.md) and the [differences register](stable-2026-differences.md). The right-hand column adds high-risk examples. For every entry locate and document the stock CARLOS, Stable 2026 and **WELL Health OSCAR Pro** counterparts independently. Preserve clinical review status separately from automated tests. Link evidence by F number in the PR.

## Inventory and counting

The [pinned data](engine-handoff.md#start-from-a-reproducible-baseline) yields 61 primary definitions with 15,109 question bindings. Six alternates contribute 745 more bindings. The totals are 67 Questionnaires, 164 top-level page items and 15,854 question bindings. **Pages** below means primary top-level Questionnaire items. **Bindings** means primary child questions. These are not browser-screen counts. A page may have multiple visible states or no controls. Add combined views, presets, modal flows, direct launches, archived variants and every report independently.

| Workflow | Additional resource suffix | Top-level items | Bindings |
|---|---|---:|---:|
| F01 | `-5036` | 1 | 16 |
| F01 | `-unmarked` | 1 | 16 |
| F31 | `-unmarked` | 5 | 63 |
| F49 | `-unmarked` | 1 | 27 |
| F59 | `-unmarked` | 6 | 204 |
| F50 | `-numeric` | 3 | 419 |

Keep past package releases and captured clinical revisions in a separate inventory. The 99 qualification routes do not count the separate F52 pilot or every shortcut. Treat apparent count changes as review items. Extend the expected inventory before changing the denominator.

## Wave A — Prove three distinct storage shapes

3 workflows. Test simple row capture, sparse child flags and page/value storage. Reuse the same lifecycle and browser engine with distinct reviewed mappings. Compare the [2017 guides](rourke-2017.md) and [six 2020 antenatal screens](bc-ar-2020.md) against direct source runs.

| ID | Chart label | Package | Pages | Bindings | Additional acceptance test |
|---|---|---|---:|---:|---|
| F03 | ALPHA | `alpha` | 1 | 42 | Edit one multiline psychosocial response. Leave unrelated checkboxes and both Other text fields intact when clearing one service. Compare browser print. |
| F53 | Rourke2017 | `rourke-2017` | 4 | 1505 | Exercise each guide and combined view, sparse flags, gestation alias, explicit No, unset, Not Discussed, age, graph, two later immunization notes, autosave and supplemental continuation pages. Recheck R06–R07, A05, C01 and C03. |
| F09 | BC-AR 2020 | `bc-ar-2020` | 6 | 1144 | Verify six screens, shared header, page zero, short and long child data, repeated visits, saved hospital, ultrasound age, active risks, attachments and selected-page printing. Ensure chart measurements write once. Recheck B02. |

## Wave B — Resolve historical and regional child health differences

4 workflows. Bring F52 into the ordinary build first. Reuse capabilities from F53 and exercise growth dependencies with F28 and F29 even before their full wave. Include all combined and single-guide paths.

| ID | Chart label | Package | Pages | Bindings | Additional acceptance test |
|---|---|---|---:|---:|---|
| F52 | Rourke2009 | `rourke-2009` | 4 | 1217 | Exercise both provincial schemas, Guide III artwork, four guides and combined form without overlay. Complete all R01–R05 and R08 cases below. |
| F50 | Rourke | `rourke-2000` | 3 | 400 | Preserve the label Rourke. Use verified provenance to choose three-page numeric or p-prefixed history. Test both sets of URLs, overlapping names, labels and browser print. Block an ambiguous write. |
| F51 | Rourke2006 | `rourke-2006` | 4 | 618 | Keep edition-specific flags, reference material and background. Change a group, reset, enter an invalid date and check chart points, introduction, all guides and PDF. |
| F54 | Rourke2020 | `rourke-2020` | 4 | 1551 | Verify all 1,551 controls, bulk choices, simultaneous updates, both notes, hidden values, graph, identity, age boundaries and all 451 marks against print. Complete C02–C03 and P01–P05 with OSCAR Pro. |

## Wave C — Replace study and scoring handlers

18 workflows. Package the study instructions and all allowed missing counts, groupings, scoring weights, ranges and completion rules. Run independent scoring tests and verify historical Study IDs. Recheck S01–S05, A08–A09 and D10–D11.

| ID | Chart label | Package | Pages | Bindings | Additional acceptance test |
|---|---|---|---:|---:|---|
| F01 | 2 Minute Walk | `2minwalk` | 1 | 16 | Distinguish current, known 5036 and unmarked instructions. Verify study ID, balance, pace, chair ranges, times, distance, quotes and sparse values after continuation. |
| F17 | Caregiver | `caregiver` | 3 | 47 | Check birth fragments, relationship, 13 paired responses, health rating and independent strain and SRB scores. Retain each historical value. |
| F18 | Caregiver - SF36 | `caregiver-sf36` | 6 | 204 | Verify caregiver-specific wording and storage, exclusive responses, Q3jYesLot on page 2, final Q12, comments, controls and per-page completion separately from patient SF36. |
| F19 | CESD | `cesd` | 2 | 81 | Test all 80 weights in 20 groups and reverse scoring of items 4, 8, 12 and 16. Compare manual score, missing answers, result after correction and redisplay. |
| F22 | Cost Questionnaire | `cost-questionnaire` | 3 | 59 | Check hours, planned admissions, emergency transport, count boundaries, costs, rounding and missing versus zero. Reload the raw decimal entered. |
| F24 | Falls History | `falls-history` | 1 | 11 | Test Cannot recall separately from No. Change injury, care, admission and activity restriction independently. Contrast partial Save with incomplete Save and Exit. |
| F25 | FDI Disability | `fdi-disability` | 6 | 160 | Exercise 16 activities with separate frequency and limitation responses. Verify actual dialogs, all steps, all applicable visual aids and persisted historical flags. |
| F26 | FDI Function | `fdi-function` | 9 | 200 | Compare all 32 main activities and device responses, instructions including page 9 walking aid, visual aids, page transitions and weighted results. |
| F27 | Grip Strength | `grip-strength` | 1 | 8 | Enter three decimal readings for each hand. Check units, precision, both stored means, blanks and invalid input without changing the opposite hand. |
| F31 | HOME FAST | `home-fast` | 5 | 63 | Check all 25 hazards, permitted N/A versus blank and No, home and night conditions and unmarked instructions. Previous from page 3 must retain both pages without a write. |
| F33 | Intake Information | `intake-information` | 5 | 150 | Preserve birth and contact snapshots when chart demographics change. Test multiple helpers, unknown income, diagnosis, numeric limits, study ID and completion. |
| F34 | Internet Access | `internet-access` | 1 | 12 | Open directly. Verify independent computer and internet pairs, locations, Other text, daily and weekly use limits, decimal and quoted print, retained flags and study ID. |
| F49 | Risk Assessment | `risk-assessment` | 1 | 27 | Test Stable 12-month prompts on new visits, marked one-month history and neutral unknown history, help and diabetes wording. Preserve original DOB and sex. Recheck D10. |
| F55 | Satisfaction Scale | `satisfaction-scale` | 3 | 27 | Test eligibility, OT, PT, both, counts, ratings and all navigation steps. Distinguish partial and complete responses in reopened versions and PDF. |
| F57 | Self Efficacy | `self-efficacy` | 8 | 43 | Check each domain average, input bounds, exact allowed missing count and one beyond it, two-decimal output and storage of missing-score markers. |
| F58 | Self Management | `self-management` | 6 | 49 | Test exercise durations and the activities 2–6 subtotal. Verify cognition, stress, help and communication outputs independently, including missing-score storage. |
| F59 | SF36 | `sf36` | 6 | 204 | Keep patient and caregiver data separate. Test Q3jYesLot, emotional versus physical wording in Q5, unmarked edition, emphasis, multiline print and per-page completion. Never reconstruct a lost historical flag from zero. |
| F60 | Treatment Preference | `treatment-preference` | 1 | 3 | Choose each of the three alternatives in alternating orders including the first option. Verify exactly one visible selection, three stored states and original blanks. |

## Wave D — General records, variants and regulated documents

17 workflows. Exercise single-row, variant and paged forms, specialist and provider contexts, historical signatures and edition-bound statutory print. Respect the restrictions on sensitive records. Recheck D05 and D07.

| ID | Chart label | Package | Pages | Bindings | Additional acceptance test |
|---|---|---|---:|---:|---|
| F02 | ADFv2 | `adfv2` | 1 | 62 | Toggle capacity and dependent controls. Check facility, substitute decision maker, risk entries, assessment and leap-day signature date. |
| F04 | Annual | `annual` | 2 | 184 | Test both exam branches with differing saved and current demographics, occupational history, assessment, plan and the exact saved layout. |
| F05 | Annual V2 | `annual-v2` | 2 | 367 | Keep both expanded examination variants independent. Verify normal and abnormal pairs, immunizations, tasks, prior-edition carry-forward and saved wording. |
| F20 | Chart Checklist | `chart-checklist` | 1 | 325 | Verify 107 initially blank status choices, dates, trimester, risk and description. Exercise completion, recall and reopening with a partial history. |
| F23 | Counseling | `counseling` | 1 | 8 | Open directly. Compare encounter date, clinic address, patient contact, health card, long free text and archived PDF. |
| F32 | ImmunAllergies | `immunallergies` | 1 | 18 | Preserve product, manufacturer, lot, administration and expiry. Change route, Other volume, side, site and discharge instructions independently. |
| F35 | Invoice | `invoice` | 1 | 16 | Open directly. Verify approved table, dates, addressee, reference, amount, long comments, signature and saved PDF. Test refusal on missing or incompatible storage and the supported upgraded schema. |
| F39 | Letterhead | `letterhead` | 1 | 13 | Test optional referral, specialist without number, selected recipient, provider permission, consultation time, signature, line limits and generated letter. Recheck W02. |
| F40 | Mental Health | `mental-health` | 3 | 81 | Follow referral, assessment and outcome chains with role and roster restrictions. Verify provider and date labels, eligibility changes, all three reports and no script error. Recheck W03. |
| F41 | Mental Health Form1 | `mental-health-form1` | 1 | 34 | Verify examination and signing dates, contact, both statutory branches, observations, facts, harm and deterioration, exact signature positions and archived print. |
| F42 | Mental Health Form14 | `mental-health-form14` | 1 | 8 | Test patient and facility details, physician, witness, relationship and date. Separate a blank from a stored signature. Compare authorized statutory paper and historic copy. |
| F43 | Mental Health Form42 | `mental-health-form42` | 1 | 28 | Check examination and order blocks, repeated recipients, harm and deterioration, signatures, dates and read-only historical output. |
| F44 | MMSE | `mmse` | 1 | 21 | Verify naming before repetition in Registration, later recall, diagnosis, medication, item scores, manual historical total and interpretation. |
| F45 | Pall. Care | `pall-care` | 1 | 89 | Exercise four dated symptom columns with signatures and seven guidance controls both configured and unavailable. Compare the complete two-page report. |
| F46 | PeriMenopausal | `perimenopausal` | 1 | 208 | Test risk pairs, separate history and four visits. Edit the fourth therapy and Other values without disturbing earlier dates, measurements or treatment. |
| F47 | Position Hazard | `position-hazard` | 1 | 91 | Verify staff, position and department. Combine chemical, biological and physical exposures, free text and dedicated print. Verify actual regional storage before a write. |
| F56 | Self Assessment | `self-assessment` | 1 | 93 | Open directly. Enter simultaneous education, living situation, mental health, trauma, risk, substance and family history responses. Verify Save and Exit, reopening and access restrictions. |

## Wave E — Finish maternity and newborn workflows

7 workflows. Qualify both older and newer regional schemas. Verify page-level keys, mirrored content, risk and screening rules, gestational age, maternal and infant links, print alignment and role captions.

| ID | Chart label | Package | Pages | Bindings | Additional acceptance test |
|---|---|---|---:|---:|---|
| F06 | BC-AR | `bc-ar` | 3 | 844 | Compare three linked pages, repeated risks, menstrual dating, gestation, conversions and BMI. Verify old regional column aliases, previous page, graph and combined print. |
| F07 | BC-AR 2007 | `bc-ar-2007` | 3 | 930 | Check ultrasound dating, urine culture, age at delivery, EPDS partial zeros, TWEAK No versus missing, risk and action-specific print. Recheck B01. |
| F08 | BC-AR 2012 | `bc-ar-2012` | 3 | 959 | Exercise four ultrasound entries and all date controls including three corrected calendars. Verify leap and partial dates, screening, saved zeros, contact, gestation, risk and report. |
| F10 | BC Birth Sum 2008 | `bc-birth-sum-2008` | 1 | 213 | Check maternal association, analgesia, interventions, presentation, delivery and complications. Ensure no crossover with the earlier summary. |
| F12 | BC-LabourBirth | `bc-labourbirth` | 1 | 205 | Retain historic launch spelling and mother/infant linkage. Switch singleton and twin choices, compare induction, delivery, Apgar and provincial output. |
| F13 | BC-NewBorn | `bc-newborn` | 3 | 456 | Test all three pages, physical exam, prophylaxis, problems, deferred box, discharge and earlier nurse titles. Enter distinct dates, signatures and notes on pages 2 and 3 and compare per-page print. |
| F14 | BC-NewBorn 2008 | `bc-newborn-2008` | 3 | 516 | Verify all six stillbirth pairs independently, blank and conflict states, Apgar at exactly 100, transition wording, signers, screening, feeding and addresses. No chart mutation on open. Recheck N01–N07, A01–A04 and D12 across both editions. |

## Wave F — Clinical services, orders and external effects

12 workflows. Run non-delivering service doubles and isolated real service integrations. Prove exact recipients, correct authorization, no implicit orders and no duplicated effects on retry. Recheck A07, B03, D04, D06 and W01.

| ID | Chart label | Package | Pages | Bindings | Additional acceptance test |
|---|---|---|---:|---:|---|
| F11 | BC-INR | `bc-inr` | 1 | 157 | Use 20 rows, out-of-order dates, same-day results, final and preliminary HL7 and the prior-test boundary. Only an authorized explicit save can commit a suggestion. Check historical guidance is display-only. |
| F15 | BC-WCB | `bc-wcb` | 1 | 59 | Compare direct, 00100 and 19937 history with request off and note present. Review injury, payer, report, fee and permissions. Distinguish Save, close and billing. No unintended claim, fee or change to old history. |
| F16 | BPMH | `bpmh` | 1 | 5 | Check pharmacist and explicit allergy decision, opaque snapshot, reported medicines, row limits, stale and duplicate submission. Preserve read-only history. No active prescription mutation. |
| F21 | CHF | `chf` | 1 | 181 | Verify three visits, NYHA, emergency fields, unit captions, eGFR, changed creatinine, manual override and undo. Keep all three disputed carvedilol choices unresolved pending review. Recheck D04. |
| F28 | Growth 0-36m | `growth-0-36m` | 1 | 126 | Check all 20 infant measurements, curve, age, DOB provenance, units, out-of-range points and chart write count. Reopen after demographic change. |
| F29 | Growth Charts | `growth-charts` | 1 | 256 | Check 42 dated rows, parental heights, conversions, stature, weight, BMI, age, reference selection and independent point coordinates on print. |
| F30 | Health Passport | `health-passport` | 2 | 259 | Check both tabs and full combined print. Retain as-needed directions, missing versus zero dose, long text and separate screening and vaccine types. Review unclassified entries. |
| F36 | Lab Req | `lab-req` | 1 | 48 | Test payer flags, ordering provider, identifiers, free-text tests, existing order, manual edit and both original print paths. |
| F37 | Lab Req 2007 | `lab-req-2007` | 1 | 94 | Exercise the base route and 28 presets on new and saved visits. Check specimen and dose times, client ID, Fatigue, AHEf, PSA funding, Save before Print and failed retry. |
| F38 | Lab Req 2010 | `lab-req-2010` | 1 | 96 | Exercise the base route and 27 presets. Check provider, program, letterhead, DOB, sex marker, timed tests, both disputed shortcuts, PSA and vitamin D declarations and saved order. |
| F48 | Rh Immune Globulin | `rh-immune-globulin` | 3 | 96 | Open directly on the correct pregnancy. Test referral dates, injection roles, refusal, zero dose, prior history, retirement and another pregnancy. Prove prevention and closure happen once. Recheck W01. |
| F61 | Vascular Tracker | `vascular-tracker` | 1 | 122 | Use an enrolled chart, then missing setup. Verify measurement types, eye and foot details, chart and lab links, Update VT versus Save and Exit, drafts, cancel, retry and one observation per intent. |

## Mandatory clinical checkpoints

These checks supplement the per-row tests. Preserve the [clinical review workbook](https://github.com/carlos-emr/carlos/pull/7414#issuecomment-7917149789) as the record of questions to bring to reviewers. All decisions require separate approval. Link each decision to the tested release and rerun affected tests after a correction.

### F52 integration gate

1. Reproduce the detached pilot in [both profiles](../../scripts/native-forms-pilot/README.md) and bring the same cases into the unchanged generic WAR. Move reusable wide-record and history support into the engine, followed by data mappings into `carlos-forms-rourke/rourke-2009`. Require the normal installer, chart and permissions. No overlay or dedicated pilot application in the release. Verify actual table engine and transactional prerequisites before edits.
2. Preserve the 3,681 ON and 2,439 BC original cells in the prior six-row synthetic challenge. On BC use 288 source-only fields with 72 each of SQL NULL, 0, 1 and 7. A birth-note-only Stable edit lost 216 of these values on its new row. Verify every original value remains attributable and accessible through descendants on screen, report and authorized export. Keep the 525 shared columns separate from 702 absent in BC. Never treat the 347 displayed defaults as stored BC answers.
3. Preserve exact raw identifiers and values read-only where meaning is unverified. Reconcile `p1_hemoScreen1w`, `p1_hepatitisVaccine1m`, `p1_hepatitisVaccine1w`, `p1_pkuThyroid1w`, `p2_hepatitisVaccine6m`, `p2_tb6m`, `p3_antiHB9m`, `p3_hemoglobin12m` and `p3_hemoglobin9m` against the licensed edition. Each needs a documented disposition. Do not assign a clinical code from a field name.
4. Test opposite cereal and milk responses at nine months, a deliberate one-month hepatitis vaccine change from OK to No, an earlier conflicting pair after an unrelated edit, saved family history, last guide, chart identity and 48-month growth. Verify the repaired same-edition Guide III background and account for all 414 bindings without direct original placements. Reconcile each with an authorized continuation, visible raw disclosure or documented non-printing control, with clinical approval. Compare the combined editor as well as each guide. A failed direct include URL in Stable is not evidence that the combined form is absent.
5. **Resolve the physical storage constraint before enabling writes.** The 1,227-column Aria/MyISAM layout exceeds the InnoDB column limit. Retain a wide-table-compatible engine, using the BC Aria procedure below where needed. Do not ship the [experimental projection](release-2026.08.md) as-is. Reuse a generic immutable-source and transactional-append design. Keep original physical rows and IDs readable, link descendants to exact source records, allocate new IDs beyond the preserved high-water mark and commit the complete new revision and receipt atomically. Avoid per-form DDL in the runtime. Exercise the three 1,227-column CARLOS ON, CARLOS BC and OSCAR ON shapes and the 813-column OSCAR BC shape. Prove safe single-writer cutover and retention of all original consumers before enabling this mapping.
6. **Reconcile CDS with production.** The [detached CDS rehearsal](../../scripts/native-forms-pilot/CDS.md) used an archive plus a header and four guide tables. The production gate expects a physical table. Replace hard-coded descriptors with independently approved source contracts. Prove a consistent snapshot, one chronological report per revision, no orphan guides, correct ownership and ancestry, preserved encoding and all BC-only values. Validate against the actual production reader and downstream consumers without patches. If a consumer cannot read the combined history, block cutover.
7. Exercise historical print, clock and date boundaries, stale edits, draft rejection, failed commits, XML compatibility, merge, restore and interrupted cutover. Require the same final release evidence as the other 60 rows.

### BC Aria decision and migration

Apply this instruction to **F52 only**. Build it as a deployment operation using a trusted external storage descriptor and reusable migration tooling. No hard-coded clinical table switch in application code. Installing a package cannot initiate DDL.

1. **Inspect the target before choosing the operation.** The [four reference profiles](../../scripts/native-forms-pilot/README.md) have CARLOS ON Aria (1,227 columns), CARLOS BC MyISAM (1,227), OSCAR ON MyISAM (1,227) and OSCAR BC MyISAM (813). Recheck each actual target and its consumers. Preserve distinct profiles for original and upgraded targets. Never alter the source database or flatten the 813-column import to the 1,227-column shape. Verify all BC-only columns remain available even if absent from the target projection.
2. **Decision.** If the CARLOS BC target already uses suitable Aria, verify it and make no change. If an existing engine already satisfies the qualified read, write, export and recovery path, retain it. If BC needs Aria for the wide-table path, provision the new target with Aria or convert the existing BC target to Aria. Demonstrate the need and record the decision. The conditional BC switch is approved in this plan. Apply normal release controls to clinic deployment. Avoid changing unrelated form tables, ledger, application-wide defaults or other sites.
3. **Rehearse before changing a target.** Verify Aria availability and exact row format, key and index limits, disk space for original, copy, temporary files and recovery, replica compatibility and maintenance window. Stop competing writes and exports. Capture a restorable physical or consistent logical backup including triggers, grants, definitions, collation, keys, indexes, row metadata and next ID. A transaction-only dump is insufficient for non-transactional tables. Rehearse an interrupted migration and restore on a disposable copy first.
4. **Preserve the data.** Use a restartable, operator-controlled migration with durable checkpoints, explicit preconditions, a verified shadow copy and a tested cutover or equivalent safe procedure. Keep the authoritative physical name and original ownership. Compare schema apart from the approved engine and physical format, row identities, every value, byte/encoding round trips, NULLs, revision order, timestamps, relationships and next ID. Verify the engine actually selected. Check that a second run is a no-op. Do not rely on DDL rollback. On any discrepancy keep the original authoritative and fail visibly.
5. **Make writes recoverable.** Aria crash recovery does not provide cross-table SQL rollback. Do not simply accept Aria in the transactional allowlist or perform a clinical write and an independent ledger write. Prefer an immutable wide source with a separately committed, linked continuation and receipt. If a physical legacy reader requires a projection, define how it observes only published records, how retries reconcile the exact revision and how to recover after every interruption. Verify consistency for chart, print, XML, CDS, audit, billing and restore. No uncoordinated dual writes. If readers cannot be reconciled, preserve safe read access, record the blocker and keep the old workflow available until qualified.
6. **Verify and reverse safely.** Recheck the [CDS rehearsal](../../scripts/native-forms-pilot/CDS.md), both regional imports, chart reads, new and edited visits, printed answers, audit, restore, failover, backups and all write consumers. Test the old and upgraded BC profiles. Before resuming traffic, test a cutback. After new writes exist, reconcile and preserve every intervening revision before reversal. Do not overwrite a live target with an earlier backup.

### F53 and F54 report and history gate

- **2017.** Recheck the three Guide IV concern keys and two-month formula mark. Exercise each side of four reversed pairs independently. Compare bath safety with pacifier, pointing with recognising a name, self-feeding with walking backwards and eyes with hearing. Account for 54 additional note fields on continuations. Save and clear the two later immunization notes separately, including failure of the second insert. Check hidden, explicit negative, Not Discussed, null, conflicting and unrepresented answers in screen, print and export.
- **2020.** Compare OSCAR Pro's [control, age and report differences](stable-2026-differences.md#rourke-2020-and-the-secondary-oscar-pro-reference) with original CARLOS and paper. Exercise one-month solids, Safe Sleep, six-month hand control, independent second and third rotavirus values, the two late notes, all 184 hidden Guide V values and two other hidden columns. Keep actual missing data distinct from the current chart.
- **Reprints.** Test the [historical print policy](implementation.md#retain-form-wording-and-repair-historical-reprints). For the pinned baseline, 2017 releases 2.0.4, 2.1.0 and 2.2.0 use corrected target 2.2.2. The 2020 release 2.0.0 uses 2.0.2. Previously corrected 2.2.1 and 2.0.1 visits use their own reports. Package any future overrides as explicit, independently reviewed version mappings. Leave old visits and issued PDFs intact. Record the clinical follow-up decision for already issued reports.

### F13 and F14 historical newborn gate

Verify the [prior release chain](implementation.md#retain-the-bc-newborn-release-history). For the baseline, retain 1.2.0 through 1.2.3 alongside 1.2.4 for F13 and 1.2.0 through 1.2.5 alongside 1.2.6 for F14. Exercise marked visits and unmarked imports separately. Never infer a score, signer or rubric from an updated label. Recheck previously issued prints, signer captions, the exact heart-rate boundary, discharge follow-up, and that missing chart doctor or pronoun fields stay unchanged.

### F21, F37 and F38 ordering gate

- The old carvedilol label and submitted dose disagree at three visits. Compare the original strings `6.125mg bid` and `6.25mg bid` solely as evidence of the conflict. **Update, 22 December 2026:** the owner decided to correct clear clinical mistakes and list them for review. New visits offer 6.25 mg twice daily, see [COR-03](corrections-for-review.md). Saved text stays as it is, and the review below is still required. Neither disputed value may be selected automatically. Require a warning, independent manual verification, review of the precise label, strength, frequency and target flag and separate review of historical results. Confirm the eGFR equation, units, age convention, input sex, valid range and manual overrides clinically.
- Test all 55 named lab presets. The earlier comparison identified 209 checkbox selections across 47 shortcuts and 119 text inputs to check. Verify four unresolved mappings separately, Fatigue `o_otherTests1` and AHEf `m_chlamydia` in both editions. Preserve old orders, show the conflict and never infer an investigation. Require explicit funding decisions for PSA in both editions and vitamin D in 2010. Reject contradictory declarations before print.
