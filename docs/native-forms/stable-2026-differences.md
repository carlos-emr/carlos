<!-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved. SPDX-License-Identifier: AGPL-3.0-only -->

# Native forms compared with OSCAR 19 Stable 2026

**Review status** — CARLOS is under test. The reference is [OSCAR 19 Stable 2026, build 5040](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/). The [reference server](release-2026.08.md#stable-2026-reference-server) uses the matching source and published resources. The published WAR lacked the application classes and included an empty library. Results from 19.5036 alone cannot establish a Stable 2026 defect. Only native forms are in scope.

Use the same edition, province, patient, revision, entry point, locale and date when comparing. Start with the stored value. Check the screen and the printed result independently. Keep explicit negatives, zero, SQL null, empty text, unrecognized codes and absent fields distinct. A checkbox on a screen does not establish that a value was stored.

* **Correction** requires evidence of a contradiction, such as a mark under the opposite answer, a value loaded from the wrong field, or a saved answer missing on reopen. The tables identify the supporting evidence and the check to repeat.
* **Alignment** restores working Stable behaviour in CARLOS. An original CARLOS defect is insufficient evidence of an OSCAR defect.
* **Review** covers uncertain wording, workflow differences, missing sources and test limitations. The visual inventory also includes unexplained differences. A pixel difference alone establishes no defect.

Keep the IDs stable. For every new intentional exception, record the edition, original observation, evidence for the correction, effect on old data, and regression check in this file. Link the entry from the relevant package or release note. Update the evidence when the application, package or reference changes. Preserve the result before the correction. Keep charts and clinical screenshots out of the public repository.

Corrections that still need a reviewer's decision, and the open questions, are listed in [corrections for clinical review](corrections-for-review.md).

## Corrections to behaviour found in Stable

### Rourke

| ID and scope | Stable observation | CARLOS correction and reason | Verification |
| --- | --- | --- | --- |
| R01 · 2009 Guide III | The two nine-month milk controls read the cereal fields. | Use `p3_introCowMilk9mOk` and `p3_introCowMilk9mOkConcerns`. Cereal answers cannot establish milk intake. Reject an ambiguous post from an older window. | Set opposite answers, edit a note, then inspect both rows and independent PDF marks. [Guide checks](release-2026.08.md#rourke-answer-preservation) |
| R02 · 2009 Guide I | The one-month hepatitis vaccine No control targets the wrong group. OK can remain selected. | Enforce one new choice. Preserve an existing conflict on unrelated edits. Only the clinician can resolve it. | Select OK then No, post a contradiction, preserve a historic contradiction, then correct it explicitly. [History tests](../../src/test/java/io/github/carlos_emr/carlos/form/Rourke2009ChoiceHistoryIntegrationTest.java) |
| R03 · 2009 combined editor | The combined page has no controls for `c_famHistory` or `c_lastVisited`. Some flags are absent from the submitted page. | Carry forward unposted values from the exact parent. Submission of an unrelated note gives no authority to clear a value or confirm a default. | Compare every column, including whitespace and nulls. The earlier CARLOS replay checked 104,295 prior cells over 85 prior-row comparisons across eight revisions. [History tests](../../src/test/java/io/github/carlos_emr/carlos/form/Rourke2009ChoiceHistoryIntegrationTest.java) |
| R04 · 2009 history and charts | The record reader can replace saved identity fields with present chart values. The graph reader uses an ID alone and omits four-year height and weight. | Read identity from the saved visit in history. Bind graph reads to patient and revision and include the available 48-month measurements. A later chart change cannot describe a prior visit. | [Editor](../../src/test/java/io/github/carlos_emr/carlos/form/FrmRourke2009EditorUnitTest.java), [graph data](../../src/test/java/io/github/carlos_emr/carlos/commn/dao/forms/Rourke2009GraphReadUnitTest.java) and [plot tests](../../src/test/java/io/github/carlos_emr/carlos/form/FrmRourke2009GraphUnitTest.java) |
| R05 · 2009 BC, isolated pilot | The BC table lacks the 347 default fields submitted and displayed on both original saves. Ontario stored them. Requesting the four JSP fragments directly returned 500 in both profiles. The combined editor opened. | Direct fragment access is a routing limitation. The pilot serves each guide and preserves the exact provincial source. Never treat a displayed default as a recorded choice. Keep the nine uncertain BC mappings available without guessing their meaning. | Reopen all four guides and the combined visit in each profile. Compare all 813 BC and 1,227 Ontario columns per visit. [Pilot scope](../../scripts/native-forms-pilot/README.md) |
| R06 · 2017 choices | A SQL null in one stored choice caused HTTP 500. | Keep the visit readable. Preserve nulls, missing children, explicit negatives and unknown codes through unrelated edits. A null is insufficient evidence to write Not Discussed. | [Read and append contract](rourke-2017.md#read-and-append-contract). Compare the parent and child rows after manual save, autosave and stale submission. |
| R07 · 2017 report | Both original Jasper templates used three misspelled concern keys on Guide IV. The two-month formula mark and two supplemental notes also lacked independent coverage. | Use the submitted keys at the original coordinates and give each additional answer its own placement. A recorded concern must reach the correct printed mark. | [Print coverage](rourke-2017.md#print-coverage-for-204). Of 565 original placements, 562 are unchanged. Three retain their positions with corrected names. Verify print warnings for answers lacking a symbol. Rechecking all four paper guides found four more reversed pairs. Test each side independently, including bath safety versus pacifier, pointing versus recognising a name, self-feeding versus walking backwards and eyes versus hearing. Reprint archived editions with 2.2.1. Verify all 54 previously unplaced visit notes on continuations of the selected guides. |
| R08 · 2009 BC, mixed imported answers | In a separate Stable 2026 trial an edit to birth remarks returned HTTP 200 and wrote zero to all 288 BC-only fields in the new row. It lost 72 nulls, 72 ones and 72 sevens. The other 72 values were already zero. | The screen supplies no controls for these columns. A note edit cannot establish 288 negative answers. Preserve the exact source values, including unfamiliar codes, across each appended visit. The BC replacement is an isolated pilot. | Seed four equal groups on a copy, change only birth remarks and compare every cell of the new and prior rows. All 2,439 cells in the three earlier Stable rows survived. The isolated CARLOS replay kept the 288 original states in source history through a birth-only append. Compare the six displays and three PDFs with all 72 examples of each state. Keep the nine unresolved identifiers visible without assigning a clinical label. [Procedure](release-2026.08.md#rourke-answer-preservation) |

The standalone Guide III PDF in Stable is damaged. A separate pilot check uses the intact same-edition guide from the combined copy with matching drawing instructions and 214 retained positions. Verify the additional 414 placements independently before approval. Keep the original asset available.

The [2009 pilot](../../scripts/native-forms-pilot/README.md) is separate from the shipping fallback and the 60-workflow catalogue. The Stable source directly demonstrates the binding errors in R01–R04. A source inspection and a live reproduction are different evidence. The first two BC visits only had zeros in the BC-specific fields. R08 uses a separate mixed-value visit on the Stable 2026 application and schema. The earlier 19.5036 experiment is historical only.

In a separate Ontario trial, a birth-note edit in Stable 2026 also cleared family history and the last guide. A subsequent vaccine No selection left both OK and No selected. The original rows remained intact. The isolated CARLOS 2.0.0 pilot kept all 3,681 original cells through both appends, preserved unposted text and kept cereal and milk independent. Only the selected vaccine answer changed on the second save. Compare the ten screen views and four reports separately from this data check.

For the same pilot, restoring to an empty MariaDB instance under the original database name preserved all 6,228 Ontario and 5,400 BC physical cells and all 6,135 projected cells per province. A renamed database changed the qualifiers in the view definition and failed the digest check. Use the original database name on a separate instance and verify the view and read-only triggers. These observations apply to the 2.0.0 pilot. The v1 profile release needs its own replay.

### BC Newborn

| ID and scope | Stable observation | CARLOS correction and reason | Verification |
| --- | --- | --- | --- |
| N01 · 2008, page 1, section 7 | The original report maps six Yes and No pairs to opposite columns. | Exchange only the twelve horizontal positions. The printed headings and the corresponding control IDs establish the intended sides. Leave stored values, blanks and dual marks untouched. | [Print regression](../../src/test/java/io/github/carlos_emr/carlos/form/structured/row/NativeNewbornUnitTest.java). Test both copies with single, empty and dual answers. Check for changes outside the mark areas. |
| N02 · original, page 1, section 3 | Both editors say “MEG. BELOW CORDS”. | Use “MEC. BELOW CORDS”. The original paper caption says MEC. The later edition independently names the corresponding control `SuctionMecBelowCords`. Keep the original `pg1_ResMegCord` field. | Original JSP at Stable line 1070, printed section 3 and the [checkbox regression](../../scripts/native-form-integrity.test.js). Reopen an explicit check and the prior visit. |
| N03 · 2008, page 1, section 2 | The electronic row heading says “Resp. Effect”. | Use “Resp. Effort” as printed. The earlier edition also says Effort. No numerical score is inferred. | Stable JSP line 623 and the printed 2008 Apgar table. Verify the three text entries at 1, 5 and 10 minutes independently. |
| N04 · original, sections 7 and 8 | The original writes “descibe”, “umblical” and “GESTATIONAL AGE FROM BY EXAM”. | Correct the two spelling errors and remove the extra FROM. The printed form distinguishes examination from antenatal history. | Compare both fields with the printed section and [caption tests](../../scripts/native-form-integrity.test.js). Check both values on reopen. |
| N05 · original, page 3 report | The original page 3 print map requests 28 page 2 fields. The two sheets use a common background but have independent dates, a signature and 13 note/date pairs. | Use the corresponding page 3 name at each existing position. Copying one page over the other can misattribute a signature or a note. | Compare the published `bcnb2PrintCfgPg2.txt` to the page 3 input names and [rendered report test](../../src/test/java/io/github/carlos_emr/carlos/form/structured/row/NativeNewbornUnitTest.java). Use distinct synthetic text on each sheet. |
| N06 · 2008, three reports | All three original placement maps omitted the city and placed the province and postal code on its row. | Restore `c_city` on the city line. Use the labelled positions on the next line for province and postal code. Leave the saved address intact. | Compare the three original `bcNB2008PrintCfgPg` maps with the printed backgrounds and verify each PDF with three different address components. |
| N07 · original, pages 2 and 3 | Both original print maps assign the same key first to an X and then to the word DEFERRED. The second entry replaces the X. The box and caption exist only as printable annotations on the original scan. | A second caption cannot show whether the box is checked. Include the existing outline and caption in the page content so both renderers keep them. Use one placement for the X. Do not change the stored flag or the alias on page 3. | Compare the two original maps at lines 10 and 11. Test both renderers for a single caption and the selected mark on each page. Check a missing value and a cleared value separately. [Renderer tests](../../src/test/java/io/github/carlos_emr/carlos/form/structured/row/NativeNewbornUnitTest.java) |

The published Stable WAR supplies the maps for N01, N05, N06 and N07. For N01 the **Stable 2026 server** printed two opposite sequences of six answers in the wrong columns. Both Print requests returned PDF responses, and neither inserted a Newborn row. For N07 the original maps and the two CARLOS renderers establish the defect. The Stable 2026 print requests were for N01 only.

### Other forms

| ID and scope | Stable observation | CARLOS correction and reason | Verification |
| --- | --- | --- | --- |
| B01 · BC-AR 2007 and 2012 | With two explicit zero EPDS responses and eight unanswered items, Save on page 1 returned 500. | Keep unanswered values distinct from zero. An incomplete score cannot be supplied by filling in zeros. | Compare both pages and the parent after saving an unrelated field. The [Stable trials](release-2026.08.md#stable-2026-clinical-checks) used supplemental menu and schema declarations. |
| B02 · BC-AR 2020 | A stored hospital reopened blank on page 2. The printed ultrasound dates omitted the age that was displayed and saved. | Read the actual hospital and print the recorded age alongside the two dates. Losing a referral or dating value misrepresents the visit. | [Populated BC-AR trial](bc-ar-2020.md). Verify “20w/3d” in the database, reopened visit and report. A stale “20w/4d” draft must remain separate. |
| B03 · BC WCB | The probe sent a checked request but the row contained zero and a note. Direct and 00100 views collapsed the note. Code 19937 showed it. | Preserve both values independently. Keep the original opening layout. Provide a keyboard-accessible way to reveal and print the saved details. The note supplies no evidence of a billing request. | [Three entry paths](bc-wcb.md). Check the flag, note and print before and after expansion. Confirm historical views create no claim or revision. |
| S01 · rehabilitation forms | Saved positive checks reopened unchecked on multiple forms. The Walk and Internet forms also cut off text after quotes. | Read the stored values using the original field types and encode text for the displayed context. A checked item in SQL cannot be displayed as a negative because of its representation. | [JSP regressions](../../src/test/java/io/github/carlos_emr/carlos/form/NativeQuestionnaireJspRegressionUnitTest.java) and [import trials](release-2026.08.md#evidence-from-the-stable-2026-imports). See individual counts below. |
| S02 · patient and caregiver SF-36 | The page 2 question `Q3jYesLot` was submitted under a different name. A checked item was already zero in the original record. | Post and read the same key. Keep the historical zero. The earlier click cannot be recovered from the imported record. | Verify an original zero after an unrelated save, then a fresh check on a separate revision. [JSP regression](../../src/test/java/io/github/carlos_emr/carlos/form/NativeQuestionnaireJspRegressionUnitTest.java) |
| S03 · Walk, CES-D and Internet | The Walk and Internet printouts truncated quoted text. The captured CES-D history print showed the first page without the score. Both CES-D inserts committed before the redirect to formCDSD.jsp returned 404. | Include the stored values. Confirm the new record before indicating completion so an error page cannot prompt an unnecessary duplicate submission. | Compare `Q3Cmt`, the stored score and `internetOtherTx` with the rendered reports. Check the row count and saved identifier before any retry. |
| S04 · FDI Disability and Function | Two revisions per workflow stored 74 positive flags. Disability saved 1 then 32. Function saved 1 then 40. None of the tested positives reappeared checked. | Bind the controls to the saved revision. A successful write alone does not establish a readable answer. | Check each selected field after reopening and use the complete chart path when a parent page has no controls. [Release checks](release-2026.08.md#release-candidate-checks) |
| S05 · HOME FAST | The Previous button on page 3 failed on both original visits. | Connect page 3 to the existing page 2 handler. Failing to navigate prevents review of prior answers. | Go from page 3 to page 2 and back without writing a row. Check both sets of controls. [Navigation test](../../src/test/java/io/github/carlos_emr/carlos/form/NativeQuestionnaireJspRegressionUnitTest.java) |
| W01 · Rh Immune Globulin | A blank referral date produced HTTP 200 without an inserted form. A separate workflow remained unlinked. A dated sample saved. | Verify that the workflow belongs to the chart and confirm the actual linked revision before reporting success. Do not infer a saved injection from the response status. | Compare original form IDs, workflow links, prior prevention rows and the saved revision. [Rh guidance](implementation.md) |
| W03 · Mental Health | The three Stable opening pages reference the misspelled variable `docuemtn`. Each raised a JavaScript error. | Use the document object. The error interrupts the affected script. A successful original save shows that it did not prevent every submission. | Open Referral, Assessment and Outcome with JavaScript error collection enabled. Check [all three button chains](../../scripts/mental-health-chain-handlers.test.js) and compare the saved row. |
| W02 · Letterhead | Missing referral context or a specialist without a number could cause HTTP 500. A fully configured referral worked. | Preserve an absent optional referral and apply a specialist only when selected. A missing optional value must not prevent access to the saved letter. | [Letterhead trials](release-2026.08.md#release-candidate-checks). Compare all 13 controls, the prior row, and the report. |


## Where CARLOS returns to the Stable behaviour

| ID | What differed in CARLOS | Evidence and expected behaviour |
| --- | --- | --- |
| A01 · 2008 Newborn, Apgar and pulse recovery | “ABOVE 100” leaves exactly 100 uncovered. “TIME TO HR > 100” measures a different event. | Stable 5040 `formBCNewBorn2008pg1.jsp` lines 616–617 and 708 and the printed edition agree on “< 100”, “≥ 100” and “Time to HR ≥100”. Keep the original edition's own limits. Never recalculate a score or time. |
| A02 · 2008 Newborn, Apgar descriptions | CARLOS used the earlier “SLOW IRREG.” and “COUGH OR SNEEZE”. | Stable lines 625 and 644 and the 2008 paper use “Weak Cry Hypoventilation” for respiratory effort score 1 and “Active Withdrawal” for response to stimulus score 2. N03 addresses the separate heading typo. |
| A03 · 2008 Newborn, transition period | CARLOS carried the earlier resuscitation heading and two MD/RM labels into the 2008 form. | Stable lines 670 and 718–719, the printed section and `Section3SigRMRN1` and `Section3SigRMRN2` agree. Use “Transition to One Hour of Age” and RM/RN for these two positions. Retain MD on the third. Keep MD/RM on the discharge pages. No change to signer identity. |
| A04 · 2008 Newborn, other prompts | CARLOS duplicated a preposition and parentheses, lost the section 5 number and disagreed between the two Public Health Nurse referrals. | Compare the printed prompts and Stable with [both discharge pages](release-2026.08.md#bc-newborn-2008-123). Keep Community Health Nurse on the earlier edition. Check the two 2008 answers and dates independently. |
| A05 · Rourke 2017, explicit answers | The original primitive-ID lookup missed saved child rows, making No and Ok look like defaults. | Both selections reopened in Stable. Check both DAO overloads and the matching form discriminator. Do not manufacture a child row on read. See R06 for a separate null handling error. |
| A06 · Rourke, numeric layouts | Missing translation keys obscured prompts. | Restore 83 labels using the original English available in Stable and CARLOS. Keep the display name **Rourke**. The 2000 identifier is a package directory convention. |
| A07 · lab requisitions | Stock CARLOS missed 209 default selections across 47 of 55 Ontario shortcuts. | Stable selected 107 on the 2007 routes and 102 on the 2010 routes. Check the 119 text fields separately. Preserve previous orders. Require an explicit decision on ambiguous mappings and payment declarations. [Clinical checks](release-2026.08.md#stable-2026-clinical-checks) |
| A08 · patient SF-36 | The patient form repeated the physical-health question instead of distinguishing emotional problems in question 5. | Use the Stable prompt on new visits. A record with uncertain wording keeps all 204 bindings and identifies that uncertainty. Do not infer a past question from its answers. The caregiver form remains separate. [Edition selection](implementation.md#select-a-historical-layout) |
| A09 · Caregiver SF-36 | A CSS class name replaced “well” in the introduction. | Stable uses the word “well” when asking about usual activities. Restore it in the text, retain the separate caregiver questions and verify the first page and printed instructions. |

**History rule for N02–N04 and A01–A04.** Keep every prior BC Newborn manifest and its exact assets. A revision with a recorded manifest opens against that package. A missing referenced package must produce a visible failure. An unmarked import uses the active edition. Its caption cannot establish which wording the original author saw. Neither case authorizes a new value. The original edition has 456 fields and the 2008 edition has 516. The [edition checks](../../scripts/native-form-integrity.test.js) cover all five fallback message bundles. Verify both the actual package and the fallback in the browser.

## Differences requiring separate treatment

| ID and scope | Evidence and disposition |
| --- | --- |
| D01 · concurrent edits and browser errors | The mounted editor uses a confirmed revision before navigating. A stale draft stays available for comparison. The earlier CARLOS Vascular Tracker path lost the unsaved Plan after Back even though the server rejected the stale update. This is a CARLOS regression. [Integration tests](../../src/test/java/io/github/carlos_emr/carlos/form/pageUtil/FrmVtSaveIntegrityIntegrationTest.java) and [browser checks](../../scripts/native-vascular-submission.test.js) cover the response contract. A failed chart refresh cannot trigger a duplicate insert. |
| D02 · imported records | The module uses the existing tables and a separate revision ledger. Consent, chart authorization, patient identity, revision, package identity and supported schema must agree. Unavailable packages, contradictory identifiers and unrepresentable edits need an explicit error. This is an integrity guarantee, independent of the original browser behaviour. |
| D03 · long or unmapped answers | A report that silently omits text is unsafe to rely on. Use supported continuation pages, visible omission warnings or a refusal according to the approved form. Preserve the complete stored answer. Do not silently assign a paper symbol. Check the selected edition, including [Rourke 2017](rourke-2017.md) and [BC-AR 2020](bc-ar-2020.md). |
| D04 · calculations | Original CARLOS assigned F during the CHF calculation. Preserve the chart and saved sex. Test invalid values, manual overrides, undo and historical doses. The intercepted Stable dose probes establish request content only. [Calculation tests](../../scripts/native-chf-egfr.test.js) |
| D05 · original form wording | MMSE Registration, Annual V2, Mental Health labels, Health Passport headings and Rh injection labels need edition-specific review. Track wording and field identity separately. Preserve prior answers and avoid silently changing which question a visit records. The duplicate MMSE registration instruction is confirmed. Version 1.2.1 restores naming the three objects before repeating them without changing the score or prior answers. The other captions remain under review. |
| D06 · entry conditions | Vascular Tracker needed an enrolled chart for a successful Stable update. BPMH needed an explicit allergy decision. Some chart and billing actions depend on local services. A failed direct launch alone cannot establish a source defect. Check both the original entry point and the chart route. |
| D07 · schema and sample data | The packaged Stable database lacked the old BC-AR tables and optional invoice storage used by these tests. Record supplemental declarations and seeded rows separately. An imported SQL fixture cannot prove that the original UI could create that visit. The [import procedure](import-validation.md) keeps the source and destination distinct. |
| D08 · Rourke 2020 | No native Stable implementation was found in the matching menu, schema, classes or resources. Use original CARLOS for this edition. No Stable equivalence claim applies. See the separate OSCAR Pro source comparison below. Its save and reopen defects must not be imported. |
| D09 · presentation | Calendar implementations, active focus, visible validation and layout differences require separate visual checks. On FDI Function page 9 the module exposes the walking-aid instruction hidden by the original CARLOS script. Verify the aid branch and tab order. On BC-AR 2012 page 3 verify all three ultrasound calendar actions. White text on the original blue selected tabs and red allergy labels needs contrast review. Retaining the original colours alone cannot establish accessibility. |
| D10 · Risk Assessment | Stable asks about hospital and physician visits over 12 months. CARLOS asks about one month. Stable asks about diabetes over 12 months and help from a friend, relative or neighbour. CARLOS asks about current diabetes and care by a relative. Preserve the source wording with its provenance for review. No answer can establish which recall period was intended. Version 1.2.2 uses the Stable prompts for new visits, retains the one-month edition for marked visits and uses neutral wording for unmarked history. Test all three and confirm a missing history package fails explicitly. |
| D11 · study instructions | The original Walk balance, walking and chair prompts differ. Stable defines the home setting and mentions nighttime conditions in HOME FAST. CARLOS shortens this introduction. The Internet Other prompt and SF-36 emphasis differ in punctuation and style. Verify the edition, instructions and answer together. Version 1.2.2 restores the Walk instructions, HOME FAST setting and night lighting criteria, and the Internet Access location prompt. Preserve unidentified instructions separately. The SF-36 styling question remains open. |
| D12 · opening the 2008 BC Newborn record | In the direct print exercise, opening the unsaved form in Stable changed three null demographic fields to empty strings. Login and the two subsequent Print requests made no further changes. Verify the demographic row separately from form history, including family_doctor, gender and pronoun. An empty text value cannot establish that the user cleared a field. The cause of the changes on opening remains under review. |
| D13 · size of a page printed from the browser | Stable's `form/print.css` begins with a rule that has no selector, so browsers drop it and print in the size of the screen. CARLOS repaired the rule: everything prints in 8 points. ALPHA takes three pages in Stable and two in CARLOS, with the same words. Follow CARLOS. Compare the printed words and their order, not the number of pages or the position of a line. |
| D14 · text longer than its column | Stable puts no limit on some one-line boxes although the column does. The four “Other” boxes of ALPHA are `varchar(30)`. In ALPHA original CARLOS accepts only as many characters as can be stored; elsewhere, for example in the laboratory requisition, it has no limit either and the database cuts the end without a message. The new forms follow neither: a person must see that a text does not fit, and nothing is cut without a word. A value that is already stored is shown completely. See COR-89. |
| D15 · heart failure, calendar of the two vaccine dates | The page asks the calendars of the influenza and the pneumococcal vaccine to open at last November, the season of the shots (`formchf.jsp`, Stable lines 1571–1588, original CARLOS 1655–1682). Its own comment says that this needs a patched `calendar-setup.js`. Stable 5040 has no such patch: line 161 of that file replaces the start date with the date in the box, or with today. The `calendar-setup.js` of original CARLOS does not read a start date at all. By the source both therefore open at the current month, and the new form does the same. No date is lost or changed. Not seen in a browser. |
| D16 · BC-AR 2020, attachments page | The paper prints the text about medications, allergies and additional information only when the box beside it is ticked (`BCAR2020_pg6.jrxml`, Stable lines 124, 153 and 182, original CARLOS 79, 97 and 115). This can be intended, so it is no correction. The new form keeps it, and lists a text without a tick on the last page, because no recorded answer may be missing on paper without a word. |

### Legacy CARLOS corrections

These findings concern CARLOS. The comparison identifies the affected path for each edition.

| ID | Observed behaviour | Correction and evidence to retain |
|---|---|---|
| C01 · Rourke 2017 notes | Guides III and IV post immunization text, but the legacy parent entity has neither column and the two textareas reopen empty. | Store both fields on the exact new revision in the existing supplemental note table. Reload from the same patient and visit. Confirm the two values independently through manual and timed saves, print and export. Test cached blank submissions, intentional clears, missing storage and a failed second insert. Preserve the original visit on failure. |
| C02 · 2020 exported identity | An imported visit without a package ledger entry used the current chart name, date of birth and postal area in a clinical export. Gestation could change when the chart was corrected. | Use the saved identity and birth information for both report paths. Blank historical fields remain blank. Compare the chart and the exported PDF before and after a change in demographics. |
| C03 · 2017 and 2020 report marks | The original Jasper templates test whether a parameter exists. A stored false or null could produce an empty parameter that selected the positive mark or hid a concern. | Supply only selected mark parameters. Preserve the original value and all text fields. Exercise empty, null, positive and concern states in rendered PDFs. Unsupported captured flags must stop the affected print and leave the raw export available. |

## Rourke 2020 and the secondary OSCAR Pro reference

Stable 2026 has no native 2020 equivalent. Compare the four clinical guides against [stock CARLOS](https://github.com/carlos-emr/carlos/tree/d09ece3dacb5cb3c127aa31cbb79ed88452aeb0c) and use the [public OSCAR Pro source](https://bitbucket.org/oscaremr/oscarpro/src/b8950a3b4d7704002933d229eca58af7064e47bc/) as a secondary reference. The Pro check traced source bindings and replayed extracted functions. It did not use a running Pro database. The following entries distinguish CARLOS corrections from differences in Pro alone.

| ID | Evidence and reason | Required behaviour and check |
|---|---|---|
| P01 · choice and note storage | Both versions declare 361, 354, 388 and 448 controls. Of 1,551 controls, 1,542 have Pro save routes and 1,541 bind back to their own keys. Four one-month solids choices, three Safe Sleep choices and both later immunization notes lack Pro storage routes. The six-month closed-fist answer reads a different key and can appear as Not Discussed. | Preserve all 1,551 CARLOS routes. Exercise each choice independently. Check both notes and the six-month answer after save, timed save and reopen. A missing Pro field cannot establish a negative answer. |
| P02 · age and date entry | Legacy age arithmetic can turn 31 December to 1 January into one year. Elapsed milliseconds can also miss a day at daylight saving time. The Pro gestation field permits only seven characters for a ten-character date. | Use completed civil days, weeks, months and years. Test year boundaries, leap days, invalid dates, time changes and each age toggle. Keep the complete CARLOS date. |
| P03 · archived columns | The old 2020 property projection takes the third rotavirus injection from the second. Rebuilding an edit from only the visible fields can discard the 184 Guide V values and two other hidden columns. | Copy unrendered values from the locked source, preserve SQL nulls and reject forged replacements. Check distinct second and third values, an empty third value, an explicit visible note clear, a stale edit and a separate new visit. |
| P04 · print placement | Package 2.0.0 reversed four pairs, put six marks on unrelated rows, omitted the two-month formula and four-month heart/lungs/abdomen positions, and displaced 60 marks. The wrong rows included Safe Sleep in the margin and a six-month heart/lungs/abdomen concern by the fontanelle. | Version 2.0.1 retains 375 positions, corrects 74 and adds two. Test all 451 checks and crosses in each renderer. Contrast night waking with crying, fatigue with making ends meet, iron with allergenic foods and vegetarian diet with self-feeding. Check all six physical examination captions and both later immunization notes. Review previously issued prints against saved values. |
| P05 · clinical help | Pro contains linked guidance where CARLOS has plain text. The reference sources do not establish that all linked material is current or approved for redistribution. | Keep the difference open for editorial review. Do not substitute a different edition or replace the licensed guide artwork. |

For the reprint policy and previous versions see [installation and recovery](implementation.md#retain-form-wording-and-repair-historical-reprints). Neither successful symbol placement nor a matching field name proves end-to-end equivalence.

## Screen inventory

The [comparison set](release-2026.08.md#evidence-from-the-stable-2026-imports) used CARLOS `a4822e65a0` and Stable 2026 build 5040. It predates the later Newborn wording changes. The results apply to those captures only. The ten study workflows, Rourke 2009, Rourke 2017 and BC-AR 2020 used separate trials. Of 102 comparable openings, 36 matched every pixel, 49 had changes at the same size and 17 differed in dimensions. The five Rourke 2020 screens lack a Stable comparator. Seven of the 107 captured parent views had no visible controls. Five of those had no controls at all. The Letterhead and Vascular Tracker comparisons included configured reopenings. Matching a blank form cannot verify an imported answer, a calculation or a report.

Each numbered column counts opening screens. “Size” counts a dimension mismatch separately from a pixel difference. A dash means the form was outside this set. A row without a correction ID may still need visual or clinical review. The last column also records positive checks missed on first reopening the two historical study rows where observed. These are 283 observations across 280 distinct workflow and field pairs. The numbers exclude the two truncated text values and two stored SF-36 zeros. The two SF-36 workflows have separate source tables. The package ID rourke-2000 is displayed as Rourke.


| Workflow | Exact | Pixels changed | Size | Trial or register entries |
| --- | ---: | ---: | ---: | --- |
| 2minwalk | — | — | — | Separate trial · S01, S03, D11 · 4 unchecked |
| adfv2 | 0 | 1 | 0 | No specific finding recorded |
| alpha | 1 | 0 | 0 | No specific finding recorded |
| annual | 0 | 2 | 0 | No specific finding recorded |
| annual-v2 | 0 | 2 | 0 | D05 |
| bc-ar | 0 | 3 | 0 | D07 |
| bc-ar-2007 | 0 | 0 | 3 | B01, D07 |
| bc-ar-2012 | 0 | 0 | 3 | B01, D07, D09 |
| bc-ar-2020 | — | — | — | Separate trial · B02, D09, D16 |
| bc-birth-sum-2008 | 0 | 1 | 0 | No specific finding recorded |
| bc-inr | 1 | 0 | 0 | No specific finding recorded |
| bc-labourbirth | 0 | 0 | 1 | No specific finding recorded |
| bc-newborn | 0 | 3 | 0 | N02, N04, N05, N07 |
| bc-newborn-2008 | 0 | 1 | 2 | N01, N03, N06, A01–A04, D12 |
| bc-wcb | 0 | 1 | 0 | B03 |
| bpmh | 0 | 0 | 1 | D06 |
| caregiver | 3 | 0 | 0 | No specific finding recorded |
| caregiver-sf36 | — | — | — | Separate trial · S01, S02, A09 · 73 unchecked |
| cesd | — | — | — | Separate trial · S01, S03 · 40 unchecked |
| chart-checklist | 0 | 1 | 0 | No specific finding recorded |
| chf | 0 | 1 | 0 | D04, D15 |
| cost-questionnaire | 0 | 3 | 0 | No specific finding recorded |
| counseling | 0 | 1 | 0 | No specific finding recorded |
| falls-history | — | — | — | Separate trial · S01 · 7 unchecked |
| fdi-disability | 4 | 2 | 0 | S04 |
| fdi-function | 0 | 9 | 0 | S04 |
| grip-strength | 1 | 0 | 0 | No specific finding recorded |
| growth-0-36m | 1 | 0 | 0 | No specific finding recorded |
| growth-charts | 1 | 0 | 0 | No specific finding recorded |
| health-passport | 0 | 2 | 0 | D05 |
| home-fast | — | — | — | Separate trial · S01, S05, D11 · 50 unchecked |
| immunallergies | 0 | 1 | 0 | No specific finding recorded |
| intake-information | 1 | 4 | 0 | No specific finding recorded |
| internet-access | — | — | — | Separate trial · S01, S03, D11 · 10 unchecked |
| invoice | 0 | 1 | 0 | D07 |
| lab-req | 0 | 1 | 0 | No specific finding recorded |
| lab-req-2007 | 0 | 1 | 0 | A07 |
| lab-req-2010 | 0 | 1 | 0 | A07 |
| letterhead | 0 | 1 | 0 | W02 |
| mental-health | 0 | 3 | 0 | W03, D05 |
| mental-health-form1 | 1 | 0 | 0 | No specific finding recorded |
| mental-health-form14 | 1 | 0 | 0 | No specific finding recorded |
| mental-health-form42 | 1 | 0 | 0 | No specific finding recorded |
| mmse | 0 | 1 | 0 | D05 |
| pall-care | 1 | 0 | 0 | No specific finding recorded |
| perimenopausal | 1 | 0 | 0 | No specific finding recorded |
| position-hazard | 1 | 0 | 0 | No specific finding recorded |
| rh-immune-globulin | 2 | 1 | 0 | W01, D05 |
| risk-assessment | — | — | — | Separate trial · S01, D10 · 18 unchecked |
| rourke-2000 | 0 | 0 | 3 | A06 |
| rourke-2006 | 0 | 0 | 4 | No specific finding recorded |
| rourke-2009 | — | — | — | Separate trial · R01–R05, R08 |
| rourke-2017 | — | — | — | Separate trial · R06, R07, C01, C03, A05, D03, D09 |
| rourke-2020 | — | — | — | D08, D09, C02, C03, P01–P05 · No Stable native equivalent |
| satisfaction-scale | — | — | — | Separate trial · S01 · 6 unchecked |
| self-assessment | 1 | 0 | 0 | No specific finding recorded |
| self-efficacy | 8 | 0 | 0 | No specific finding recorded |
| self-management | 6 | 0 | 0 | No specific finding recorded |
| sf36 | — | — | — | Separate trial · S01, S02, A08, D11 · 73 unchecked |
| treatment-preference | — | — | — | Separate trial · S01 · 2 unchecked |
| vascular-tracker | 0 | 1 | 0 | D01, D06 |
