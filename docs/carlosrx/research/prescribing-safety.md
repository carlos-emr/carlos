# Safety evidence for prescribing screens and medication lists
Working paper of the paused CARLOS Rx work, 23 December 2026. It is not legal or clinical advice. The rules below are proposals from the literature, not decisions. Where they differ from [decisions.md](../decisions.md), the [plan](../plan.md) or the design reports, those pages win. Two examples: the mockup opens the search list after three letters, as today, not after five. And the page says "none listed", never "no interactions".

Research date: 22 December 2026.
Use: input for the redesign plan of the CARLOS EMR prescribing (Rx) page.
The fifteen rules that matter most are at the end, in section 25.

## 1. How to read these notes

- Each section says what the sources say. Then it gives rules. Each rule has a test.
- Reading marks: **[R]** I opened the document. **[A]** I read the abstract only. **[F]** I read the abstract and saved the open full text. I read parts of it where the point is not in the abstract. **[I]** This is my own inference. No direct source was found.
- No statement here rests on a search summary alone.
- Canadian sources come first. United States and United Kingdom sources fill the gaps. They are not Canadian law.
- Legal content rules for prescriptions are not covered here. They belong to the [Canadian rules notes](rules-ca.md).
- The NHS Common User Interface (CUI) guidance is old (2007 to 2010) and was written for hospitals. A third-party archive hosts it now. It is still the most detailed public guidance on medication lines and lists, and it was tested with users. Treat it as design evidence, not as a standard in force.
- Source codes look like C1 or I1. Rule codes look like SRCH-1.
- "Rx page" means the familiar layout: search box on top, one card per staged drug, medication list below, allergies and favourites at the side.

## 2. Sources

### Canadian

| Code | Source | Date | Read |
| --- | --- | --- | --- |
| C1 | ISMP Canada, "Do Not Use" list, 2025 update. [Bulletin 25(5)](https://ismpcanada.ca/wp-content/uploads/ISMPCSB2025-i5-Do-Not-Use.pdf), [page](https://ismpcanada.ca/resource/do-not-use-list/), [one-page list](https://ismpcanada.ca/wp-content/uploads/ISMPCanadaDoNotUseList-2025-8X11.pdf) | 29 May 2025 | R |
| C2 | ISMP Canada, [Opportunities to Improve Electronic Presentation of Medication Information](https://ismpcanada.ca/wp-content/uploads/ISMPCSB2025-i5-supp1-Electronic-Med-Info.pdf), 25(5) Supplement 1 | 29 May 2025 | R |
| C3 | ISMP Canada, [Electronic prescribing incidents in community pharmacy](https://ismpcanada.ca/wp-content/uploads/ISMPCSB2024-i5-ePrescribing.pdf), 24(5) | 29 May 2024 | R |
| C4 | ISMP Canada, [Electronic Prescribing in Primary Care](https://ismpcanada.ca/wp-content/uploads/ISMPCSB2018-i10-ePrescribing.pdf), 18(10) | 18 Dec 2018 | R |
| C5 | ISMP Canada, [Midodrine and Midamor mix-ups](https://ismpcanada.ca/bulletin/midodrine-midamor/), 25(2) | 20 Feb 2025 | R |
| C6 | ISMP Canada, [Bisoprolol and bisacodyl mix-ups](https://ismpcanada.ca/wp-content/uploads/ISMPCSB2012-09-ConcernedReporting-BisoprololandBisacodylMixups.pdf), 12(9) | 30 Aug 2012 | R |
| C7 | ISMP Canada, [Low-dose methotrexate](https://ismpcanada.ca/wp-content/uploads/ISMPCSB2015-09_Methotrexate.pdf), 15(9) | 30 Sep 2015 | R |
| C8 | ISMP Canada, [Changes to a stabilised regimen](https://ismpcanada.ca/wp-content/uploads/ISMPCSB2021-i4-medication-changes.pdf), 21(4) | 22 Apr 2021 | R |
| C9 | ISMP Canada, [Gaps in interconnectivity](https://ismpcanada.ca/wp-content/uploads/ISMPCSB2019-i2-GapsSystemInterconnectivity.pdf), 19(2) | 21 Feb 2019 | R |
| C10 | ISMP Canada, [TALLman lettering list](https://www.ismp-canada.org/download/TALLman/TALLman_lettering.pdf) and [principles](https://www.ismp-canada.org/download/TALLman/PrinciplesApplication-TALLmanLettering-Mar2016.pdf); [current page](https://ismpcanada.ca/resource/tallman-lettering/) | 2015; Mar 2016 | R |
| C11 | ISMP Canada, [Good catches in community pharmacies](https://ismpcanada.ca/bulletin/good-catches-in-community-pharmacies-a-multi-incident-analysis/), 24(7) | 30 Jul 2024 | R |
| C12 | ISMP Canada and Health Quality Ontario, [Primary Care Medication Reconciliation Guide](https://www.ismp-canada.org/download/PrimaryCareMedRecGuide_EN.pdf) | 2015 | R |
| C13 | Health Canada and Canada Health Infoway, [Canadian Clinical Drug Data Set Editorial Guidelines](https://health-products.canada.ca/ccdd/editorial_guidelines) | 14 Nov 2023 | R |
| C14 | Canada Health Infoway, [User Interface Design Guidelines](https://infoscribe.infoway-inforoute.ca/download/attachments/93258174/User_Interface_Design_Guidelines_PDFUAFINAL.pdf?api=v2) (primary care EMR coding; medicines excluded) | 2012, rev. Sep 2016 | R |
| C15 | Choosing Wisely Canada, [PPI toolkit v1.3](https://choosingwiselycanada.org/download/1367) and [benzodiazepine toolkit v1.2](https://choosingwiselycanada.org/download/1371) | May 2019; Apr 2023 | R |
| C16 | deprescribing.org, [Guidelines and algorithms](https://deprescribing.org/resources/deprescribing-guidelines-algorithms/) | undated page | R |
| C17 | ISMP Canada, [Virtual care and medication safety](https://ismpcanada.ca/wp-content/uploads/ISMPCSB2022-i10-Virtual-Care.pdf), 22(10) | 21 Sep 2022 | R (parts) |
| C18 | University of Calgary, [Renal drug dosing, part 1](https://cumming.ucalgary.ca/sites/default/files/teams/127/Renal%20Drug%20Dosing%20Part%201%20Jan%202025.pdf) (teaching sheet, not a guideline) | Jan 2025 | R |
| C19 | ISMP Canada, [Acceptable abbreviations for prescription product labels](https://www.ismp-canada.org/download/Acceptable-Abbreviations-Canada.pdf) | 2017 | R |

### International

| Code | Source | Date | Read |
| --- | --- | --- | --- |
| I1 | ISMP (US), [Guidelines for Safe Electronic Communication of Medication Information](https://online.ecri.org/hubfs/ISMP/Resources/ISMP_Electronic_Guidelines.pdf) (39 statements) | 2025 | R |
| I2 | ISMP (US), [List of Error-Prone Abbreviations](https://online.ecri.org/hubfs/ISMP/Resources/ISMP_ErrorProneAbbreviation_List.pdf) | 2024 | R |
| I3 | ISMP (US), [Call to action on drug name search logic](https://home.ecri.org/blogs/guidance-insights-tools/call-to-action-standardization-and-smarter-logic-needed-to-prevent-drug-name-selection-errors), 29(11) | 2024 | R |
| I4 | ISMP (US), [Strategies for look-alike names](https://home.ecri.org/blogs/guidance-insights-tools/adopt-strategies-to-manage-look-alike-and-or-sound-alike-medication-name-mix-ups), 27(11) | 2022 | R (parts) |
| W1 | WHO, [Medication safety for look-alike, sound-alike medicines](https://iris.who.int/server/api/core/bitstreams/5a2f5a2c-e95c-45b8-ad44-f15c9351f9f1/content) | 2023 | R |
| N1 | NHS England, [Penicillin allergy recorded as penicillamine](https://www.england.nhs.uk/wp-content/uploads/2025/11/national-patient-safety-alert-penicillamine-allergy-recording.pdf), NatPSA/2025/006 | 20 Nov 2025 | R |
| N2 | NHS CUI, [Medication line](https://pacharanero.github.io/nhs-cui/guidance/medications-management/medline/) (rules MEDi), [PDF](https://pacharanero.github.io/nhs-cui/pdfs/medications-management/medline.pdf) | Nov 2008 | R |
| N3 | NHS CUI, [Medications list](https://pacharanero.github.io/nhs-cui/guidance/medications-management/medlist/) (rules MEDv), [PDF](https://pacharanero.github.io/nhs-cui/pdfs/medications-management/medlist.pdf) | archive ©2013 | R |
| N4 | NHS CUI, [Search and prescribe](https://pacharanero.github.io/nhs-cui/guidance/medications-management/searchpres/) (rules MSP), [PDF](https://pacharanero.github.io/nhs-cui/pdfs/medications-management/searchpres.pdf) | baseline Aug 2008, studies 2009 | R |
| N5 | NHS CUI, [Decision support capability](https://pacharanero.github.io/nhs-cui/guidance/decision-support/decsupport/) (rated "initial guidance") | Mar 2007 | R |
| N6 | NHS CUI, [Adverse drug reaction risks](https://pacharanero.github.io/nhs-cui/guidance/clinical-noting-and-terminology/advdrugrisks/) (rules ADR) | Jan 2009 | R (parts) |
| N7 | UK Faculty of Clinical Informatics, [Rendering of a consolidated medications record v2.0](https://www.bcs.org/media/aepjpxlw/professional-consolidated-medication-record-rendering-guidance-v20-sep-23.pdf) | Sep 2023 | R |
| N8 | MHRA, [Prescribing in renal impairment](https://www.gov.uk/drug-safety-update/prescribing-medicines-in-renal-impairment-using-the-appropriate-estimate-of-renal-function-to-avoid-the-risk-of-adverse-drug-reactions) | 18 Oct 2019 | R |
| S1 | ONC (US), [SAFER Guide: Computerized Provider Order Entry with Decision Support](https://healthit.gov/wp-content/uploads/2025/06/SAFER-Guide-3.-CPOE-Final.pdf) | 2025 edition, dated Aug 2024 | R |
| S2 | ONC (US), [SAFER Guide: Patient Identification](https://healthit.gov/wp-content/uploads/2025/01/Safer-Guide-6.-Patient-Identification-Final.pdf) | 2025 edition, dated Aug 2024 | R |
| F1 | HL7 FHIR, medication request status [R4](https://hl7.org/fhir/R4/valueset-medicationrequest-status.html) and [R5](https://hl7.org/fhir/R5/valueset-medicationrequest-status.html); [reasons](https://hl7.org/fhir/R5/valueset-medicationrequest-status-reason.html); [allergy](https://hl7.org/fhir/R5/allergyintolerance.html) | R5: Mar 2023 | R |
| K1 | KDIGO 2024 CKD guideline, [summary](https://kdigo.org/wp-content/uploads/2026/05/KDIGO-2024-CKD-Guideline-Summary-Recommendations-and-Practice-Points.pdf) | 2024 | R |
| K2 | National Kidney Foundation (US), [eGFR for medication decisions, questions and answers](https://www.kidney.org/professionals/ckdintercept/race-agnostic-egfr-medication-related-decisions/faq) | undated page | R (parts) |
| P1 | AHRQ PSNet, [Medication mix-up: from bad to worse](https://psnet.ahrq.gov/web-mm/medication-mix-bad-worse) | 2015 | R |
| P2 | Australian Prescriber, [The safety of computerised prescribing in hospitals](https://australianprescriber.tg.org.au/articles/the-safety-of-computerised-prescribing-in-hospitals.html) | 1 Aug 2019 | R |

Published studies are linked where they are used. Section 24 lists the main ones.

## 3. Drug names and the medication line

**What the sources say**

- In menus and results, name, strength and form must be visible together. No sideways scroll and no hover (I1 #15).
- CUI order for a line: generic name, brand, strength, form, dose, route, frequency (N2 MEDi-051). The drug name always comes first (MEDi-052).
- The Canadian drug data set builds a generic name as ingredient, strength, dose form. A brand product is BRAND (generic line) COMPANY (C13).
- ISMP: generic in lower case, brand with a first capital and not all capitals (I1 #1, #3). CUI wants brand in upper case (MEDi-003). The Canadian data usually has brand names in capitals (C13).
- Cut-off names have led to wrong choices. Give enough room for the full name. Show a "Show more" sign when more exists (C2).
- ISMP: keep the whole drug name on one line, and never let the dose wrap away from the name and strength (I1 #4, #19). Leave clear space between items (I1 #20).
- CUI: when a line is too long, wrap it. Never cut it (MEDi-012, MEDi-025). Do not split a label from its value or break an attribute across lines (MEDi-008, MEDi-010).
- "Propranolol20mg" was read as "propranolol 120 mg" and caused an overdose (C2). Names that end in "l" are a special risk (I2).
- Show the generic name wherever the brand appears, as in "amiloride [Midamor]" (C5).
- Do not let a dose be only a number of tablets or a volume. Exceptions include vaccines, eye and ear drops and creams (I1 #23a).
- Release type matters. About three quarters of label abbreviation incidents involved the product name, and over 90% of those were release codes such as SR or XR (C19). On Canadian product labels the accepted codes are CR, EC, LA, SR and XR. "XL" can be read as "extra large" and "ER" as "emergency" (C19).
- Ten order entry systems named drugs in different ways, sometimes on the same screen. Some needed the user to know the first ingredient of a combination product ([Quist 2017](https://europepmc.org/article/MED/28336760)) [A].

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| NAME-1 | One shared component writes the medication line on the card, the list, the review, the print and the fax. Order: generic (brand), strength, form, dose, route, frequency, duration, quantity, repeats, indication. | Render 30 sample prescriptions on every surface. The text and order match. |
| NAME-2 | Never cut text. Names, strengths and directions wrap. Nothing important is only in a tooltip. | Use the 50 longest product names at 1024 px and at 200% zoom. No ellipsis, no clipped text. |
| NAME-3 | Put a space between name and strength, and between number and unit. Keep a number and its unit on one line. | Pattern check on rendered text: no letter touches a strength digit, no digit touches "mg". Narrow the window: "20 mg" never splits. |
| NAME-4 | Show the dose as an amount and as units when the strength is known: "2 tablets (10 mg)". | Change the strength. The mg amount changes and is highlighted. |
| NAME-5 | Show generic and brand together when a brand was picked. | Pick a brand. Both names show on the row, card, list and print. |
| NAME-6 | Show the release type next to the name, and in words at least once. | Search bupropion. SR and XL rows differ in more than one letter. |

## 4. Abbreviations and dose designations

**What the sources say**

ISMP Canada's 2025 list replaces the 2006 list. It is based on 12,411 incident reports from July 2019 to June 2024 (C1).

| Do not use | Write instead (C1 unless noted) |
| --- | --- |
| Short drug names (MSO4, MTX) | Full name. US list adds HCT, HCTZ, PTU, PNV and T3 (I2). |
| U | units |
| IU | International units (US list says "units", I2) |
| ug, µg | mcg or microgram |
| cc | mL or millilitre |
| OD, QD | daily. OD can be read as right eye or as 00. QD can be read as four times a day. |
| QOD, EOD | every other day |
| D, d | days, or doses |
| x/7, y/52 | x days, y weeks |
| AS, AD, AU | left ear, right ear, both ears |
| OS, OD, OU | left eye, right eye, both eyes |
| < and > | less than, greater than |
| @ | at |
| D/C | discharge, or stop |
| Roman numerals | 1, 2, 3 or words |
| 5.0 mg | 5 mg |
| .5 mg | 0.5 mg |

- New in 2025: ear terms, Roman numerals, fractions for time, and "d".
- ISMP Canada asks organisations to improve their systems so that short forms are not needed, and to consider flagging their use (C1).
- The US list covers order entry screens too. It adds: write "half tablet" in words, SUBQ not SC or SQ, "as directed" not UD, "intranasal" not IN (I2).
- BID, TID and QID are not on the Canadian list, and the US guideline accepts them (I1 #12). Plain words still suit patients better. [I]
- Quick codes need user testing. The code "AAA" did not expand. It printed as the only direction (C2).
- WHO lists "as directed" as an unclear instruction (W1).
- Canadian drug data: no trailing zero, a leading zero, "mcg", no comma or space in thousands, because English and French differ (C13). The US list says commas are for the United States only (I2).

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| ABB-1 | Users may type short forms. The page never stores or prints them. Plain words show under the box at once. | Type "1 tab od x7d". The card reads "Take 1 tablet once daily for 7 days". The print has no short form. |
| ABB-2 | An unknown short form gets a "Not recognised" mark. It cannot be the only direction. | Type "AAA". The mark shows. Save asks for real directions. |
| ABB-3 | Listed items in free text are flagged as typed, with a one-click fix. | Feed all C1 items into each free-text box. Each is flagged. |
| ABB-4 | "od" is never guessed for eye products. Ask "once daily" or "right eye". [I, from C1] | Pick an eye drop. Type "1 gtt od". The page asks. |
| ABB-5 | "5.0 mg" becomes "5 mg" and ".5 mg" becomes "0.5 mg". The change is shown. | Enter both. Check the card, list and print. |
| ABB-6 | A final check scans the text just before print or fax. | Automated test: 500 sample prescriptions, zero listed items in the output. |
| ABB-7 | "Half a tablet" prints in words. | Enter 0.5 tab. The output says "half a tablet". |

## 5. Look-alike and sound-alike names

**What the sources say**

- The Canadian TALLman list has 32 lines (C10). Examples: amLODIPine / amiodarone, HYDROmorphone / morphine, quiNIDine / quiNINE, hydroxyzine / hydroxyUREA.
- Some names on it stay in plain letters in Canada, such as amiodarone, azithromycin, diazepam, epinephrine, fentanyl, hydroxyzine and sitagliptin.
- US forms such as metFORMIN and hydrALAZINE are not on the Canadian list.
- Use it only for high-risk pairs. Overuse may weaken it. Do not use it for combination products or salts. Be consistent (C10).
- The page still points to the 2015 list. I found no newer one.
- **Reuse terms.** The list says it may be reproduced for internal communications with attribution. Shipping it inside a product is a different use. Ask ISMP Canada first, or let the clinic load its own table. [I]
- The evidence is mixed. WHO calls it "marginally effective" (W1). The CUI work found no conclusive benefit in pick lists (N4).
- Better tools: show brand and generic together, keep confusable names from appearing one after the other, and show form, strength and indication (C10, W1, P1).
- CUI: draw attention to names that are often picked by mistake, with a short text warning on the row (MSP-0700, MSP-0720).
- Canadian cases: midodrine and Midamor (21 reports, harm including death, C5); bisoprolol and bisacodyl (32 incidents, same first three letters, next to each other in menus, C6); levofloxacin and levetiracetam, guaifenesin and guanfacine (near misses, C11).
- Of 278 look-alike pairs, 59% share no indication and 21% share some ([Cheng 2018](https://europepmc.org/article/MED/29800453)) [A]. So an indication can expose most mix-ups.

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| LASA-1 | TALLman forms come from a data table based on the Canadian list, with source and date. | The table matches C10. Metformin shows in plain letters. |
| LASA-2 | A known pair shows a short caution in words on the row: "Not midodrine". | Search "midod" and "midam". Each row has the caution. A screen reader reads it. |
| LASA-3 | Results group under a clear drug-name heading. Two different drugs never look like one list of strengths. | Search a stem shared by two drugs. Two headings, visible gap. |
| LASA-4 | Capital letters are for the eye only. Screen readers get the normal name. [I] | Check the accessible name of ten TALLman rows. |
| LASA-5 | TALLman is never the only defence. A pair also needs LASA-2, or an indication. | Each pair in the table has a caution text. |

## 6. Search and selection

**What the sources say**

- **Letters needed.** ISMP Canada: at least five letters before options drop down. Typing "m-e-t" led to metformin instead of metronidazole (C2). It names EMR modules that open a menu after three letters as a contributing factor in the midodrine mix-ups (C5).
- ISMP (US) prefers a dynamic search that needs just enough letters to leave one drug name. If that is not possible, use five (I1 #13). It calls five "a valuable interim strategy" (I3).
- In test lists of 100 to 500 drug names, the longest shared start of two names ran from 4 to 29 letters. The most common value was 14. Often fewer than five letters are enough. Sometimes many more are needed ([Flynn 2024](https://europepmc.org/article/MED/38400784)) [A].
- CUI only asks for two letters (MSP-0390). This is older and less strict.
- **Matching.** Match generic and brand (I1 #14, MSP-0500). Match the start of words only (MSP-0510). Allow several word parts (MSP-0520). Do not complete the text in the box (MSP-0320).
- **Results.** Say what is being searched (MSP-0290). Say how many are shown out of how many (MSP-0440). Say when there is no match (MSP-0410, C14). Show that a search is running (C14). List strengths in number order, never 1, 10, 2, 20 (I1 #16).
- **Menus.** Wrong choices from menus were 43% of system-related prescribing errors in two hospitals. They were four times more common in the system with more menus. Wrong strength made up 22.5% of system-related errors ([Westbrook 2013](https://europepmc.org/article/MED/23721982)) [F].
- One experiment used a list that mixed name, dose and form. Its errors came more from dose and form than from look-alike names (tall-man report cited in N4). So the parts need to be easy to tell apart. [I]
- Limit dose choices to sensible ones. Put common items first (P2). Offer only fitting routes and frequencies, such as a fentanyl patch every 48 or 72 hours (I1 #31, #32).
- Do not put strength and dose boxes side by side (MSP-2100).
- **Not finding a product** was a key factor in wrong entry in Canadian reports (C3).

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| SRCH-1 | No drug rows open before five letters. Exception: the letters already leave only one drug name. Before that, show a hint: "14 drug names match. Keep typing." | "met" opens no rows. "metro" opens rows. A stem that fits one drug opens at once. |
| SRCH-2 | Short names work with Enter. With fewer than five letters, Enter lists only whole-word matches. [I; I3 names short names as a known problem] | "ASA" and Enter lists ASA. "met" and Enter does not list metformin. |
| SRCH-3 | Match word starts in generic, brand and every ingredient of a combination. | "clavul" finds amoxicillin-clavulanate. "hydrochlorothiazide" finds combinations where it is second. |
| SRCH-4 | Nothing is preselected and nothing is completed in the box. | Type a name and press Enter. No drug is staged when more than one name matches. |
| SRCH-5 | Group rows by drug name. Under it show form and strength, in number order, in full. | Warfarin strengths list from 1 to 10 in order. |
| SRCH-6 | Show "Showing 20 of 63" and a way to see all. | Search a common drug. The count is right. |
| SRCH-7 | "No match", "Still searching" and "Search is not working" are three different messages. | Stop the drug service. The page never says "No match". |
| SRCH-8 | Favourites and past prescriptions sit in their own labelled groups with the full line. [I; C14 says favourites first] | Check that a favourite never appears among product rows. |
| SRCH-9 | The result list never covers the patient banner or the allergies (MSP-0010). | Open the longest list at 1366 x 768. Both stay visible. |
| SRCH-10 | Rows do not move under the pointer when late results arrive. [I] | Delay the service. Rows already shown keep their place. |
| SRCH-11 | A strength that does not fit the dose is flagged. [I, from Westbrook 2013] | Dose 12 mg with a 5 mg tablet shows a flag. |

## 7. Directions, free text and quantity

**What the sources say**

- Require designated fields and limit free text (I1 #24). Free text does not trigger interaction checks (S1 1.1).
- Support tapers in a clear order with all steps (I1 #26). One order should not have a dose range, several frequencies or several routes (I1 #23b).
- Canadian incidents (C3): 87 analysed. Wrong quantity was the top error (24), then dose or frequency (19). Example: dexamethasone 4 mg tablets, 8 mg daily for 2 weeks. Quantity 14 was sent. 28 was needed.
- Use a cancel function to stop a drug, not the notes box (C3).
- 16.1% of 2,914 prescriptions with free text contradicted themselves. 83.8% of those could cause harm ([Palchuk 2010](https://europepmc.org/article/MED/20595316)) [A].
- About 1% of 55,992 computer prescriptions were inconsistent ([Singh 2009](https://europepmc.org/article/MED/19468092)) [A].
- 66.1% of 26,341 pharmacy notes had content that belonged elsewhere. 19.0% of those conflicted with the directions. 9.6% were stop requests ([Dhavle 2016](https://europepmc.org/article/MED/26954486)) [A].
- There were 832 ways to say "Take 1 tablet by mouth once daily" ([Yang 2018](https://europepmc.org/article/MED/29345553)) [F].
- A pop-up against free text helped only a little (83% versus 90%). Most free-text prescriptions came from users' own saved lists ([Rabbani 2023](https://europepmc.org/article/MED/37015344)) [A].
- A patient did not know a taper went on past the first fill (C17).

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| DIR-1 | Every prescription has a structured dose, unit, route, frequency, and duration or end. Typing one line is still allowed. The page fills the parts from it and shows them. | Run a set of 200 typed lines. The parts shown match the expected parts. |
| DIR-2 | If the text is not understood, say so, keep the words and do not calculate a quantity. | Type nonsense. "Not understood" shows. Quantity stays empty. |
| DIR-3 | Free text is for extra instructions only. Flag a second dose, a second frequency, or words such as stop and cancel. | Field "once daily" with note "take twice daily" shows a conflict. |
| DIR-4 | Check quantity against dose, frequency and duration. Show the sum. | The dexamethasone case shows "14 entered, 28 needed". |
| DIR-5 | Tapers are steps with dates and one total. They print as steps. | A five-step prednisone taper prints five lines and the right total. |
| DIR-6 | "As directed" alone gets a warning. | Save with only "as directed". The warning shows. |
| DIR-7 | A stop request in a note offers the Stop action for that drug. | Type "stop bupropion 150". The page offers to stop it. |
| DIR-8 | Check favourites as well. List those with only free text, a listed abbreviation or no route. | An admin report lists them. |

## 8. Indication on the prescription

**What the sources say**

- Give a purpose field for all medications, and treat it as a minimum part of the order (I1 #22, #23).
- ISMP Canada: include the indication on every prescription. One prescriber saved it in the EMR favourites (C5). It repeats this advice in 2024 (C11).
- Quebec family doctors recorded indications well: sensitivity 98.5%, positive predictive value 97.0% ([Eguale 2010](https://europepmc.org/article/MED/20553057)) [A].
- Off-label use without strong evidence had more adverse events (hazard ratio 1.54), in 46,021 Quebec patients ([Eguale 2016](https://europepmc.org/article/MED/26523731)) [A].
- Indication pop-ups caught 1.4 name mix-ups per 1,000 alerts ([Galanter 2014](https://europepmc.org/article/MED/25025346)) [F]. That is a low yield for a pop-up.
- A prototype that starts from the indication was faster (1.78 minutes versus 2.93 and 3.37) and took fewer clicks ([Garabedian 2019](https://europepmc.org/article/MED/30924903)) [F].

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| IND-1 | Each card has a "For" field. It offers the patient's problems and the last reason used. | Prescribe for a patient with hypertension. The problem is offered. |
| IND-2 | The reason is saved in favourites and carried by a repeat prescription. | Save, reload and reuse a favourite. The reason stays. |
| IND-3 | It prints in plain words: "For high blood pressure". | Check print and fax. |
| IND-4 | An empty reason does not block, but it is shown as missing. It is required for daily oral methotrexate and for listed look-alike pairs. [I; C7 supports methotrexate] | Leave it empty for each case. |
| IND-5 | One tick keeps the reason off the printed copy when the patient asks. [I] | Tick it. The print has no reason. The chart keeps it. |

## 9. Right patient, and facts needed beside the dose

**What the sources say**

- Show at least two identifiers in a fixed, prominent place, whatever the scroll position (I1 #37). Show name, preferred name, date of birth with age, sex, record number and a recent photo (S2 1.3 and 2.5).
- Allow input on one patient at a time, with a deliberate step to switch (I1 #38).
- An "is this the right patient" check cut wrong-patient orders: odds ratio 0.84 for a confirm box and 0.60 for retyping identifiers ([Adelman 2013](https://europepmc.org/article/MED/22753810)) [A].
- A 2.5-second check cut them by 30%, but it cost 1.5 hours of doctor time per error prevented ([Green 2015](https://europepmc.org/article/MED/25534652)) [A].
- A photo in the banner went with fewer errors: adjusted odds ratio 0.57 ([Salmasian 2020](https://europepmc.org/article/MED/33175173)) [A]. It interrupts nobody.
- Limiting users to one open chart did not reduce errors compared with up to four ([Adelman 2019](https://europepmc.org/article/MED/31087021)) [A].
- Show age, weight, allergies and pregnancy status during ordering (S1 2.3). Weight in kg and height in cm only, with the date (I1 #35).

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| PT-1 | Name, date of birth, age, sex and record number stay fixed on the page, the review and every dialog. | Scroll to the end and open each dialog. The banner is visible. |
| PT-2 | Each Rx page is tied to one patient. If the session has moved to another patient, the save is refused with both names shown. | Open patient A, then B in a second tab. Save in the first tab. It saves for A or refuses. It never saves for B. |
| PT-3 | The patient's name shows next to the Save button. [I, low cost form of S2 2.5] | Read the button area. |
| PT-4 | A photo shows when the chart has one. | Chart with and without a photo. |
| PT-5 | A strip shows age, weight with date, kidney function with date, and pregnancy or breastfeeding status. Missing or old values say so. | Remove the weight. The strip says "Weight not recorded". |

## 10. Allergies

**What the sources say**

- Record allergies with the reaction before ordering. Note and confirm "no known allergy" (I1 #33). Show them in one steady place before and during ordering. Alerts do not replace seeing the list (I1 #34).
- Keep three states apart: allergies listed, none known and checked, not checked. "No known" needs a date and an author. "Risk status unknown" was misread less often than "No recorded reactions". Never leave the box blank and never write just "None" (N6 ADR-0051 to 0054).
- HL7 makes the same split between "no known allergy" and "not asked" (F1).
- If a listed allergy will not trigger a check, say so next to its name (N6 ADR-0055 to 0057).
- England found 315 reports about penicillin allergies recorded as penicillamine, from 2021 to 2023. One patient died. A search for "penicill" showed only penicillamine, because penicillin is a group and not a drug name. In other systems penicillamine came first in the alphabet (N1).
- The same alert asks practices to run a report of charts with a penicillamine allergy and to check each one (N1).
- When a new allergy is added, check all current drugs (S1 2.1).

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| ALG-1 | Show one of three states: a list, "No known allergies (checked by, date)" or "Allergies not recorded". | Try all three charts. No blank box and no bare "None". |
| ALG-2 | Ask for the allergy status before the first prescription when it is not recorded. | New chart, stage a drug. The prompt shows once. |
| ALG-3 | An allergy typed as free text is marked "Not checked by the software". | Add a custom allergy. The mark shows beside it and on the card check line. |
| ALG-4 | Allergy search lists drug groups first. Penicillamine carries a caution: "Not penicillin". | Search "penicill". The group "penicillins" is first. |
| ALG-5 | Adding an allergy runs a check against current drugs. | Add a sulfa allergy with a sulfa drug on the list. A result shows. |
| ALG-6 | A one-time report lists charts with a penicillamine allergy, for review. | Seed one such chart. The report finds it. |

## 11. Alerts

**What the sources say**

- Use pop-ups only for the most critical warnings. Tier alerts by severity. State the next action. Let the user act from the alert (S1 2.1, strong).
- Overrides run from 46% to 96% ([Poly 2020](https://europepmc.org/article/MED/32706721)) [F]. In outpatients 52.6% were overridden, and 53% of those were judged right ([Nanji 2014](https://europepmc.org/article/MED/24166725)) [A].
- Tiers: doctors followed 29% of alerts with tiers and 10% without ([Paterno 2009](https://europepmc.org/article/MED/18952941)) [A]. This was observational.
- A trial with 1,963 clinicians found that forcing an answer worked no better than a passive message ([Strom 2010](https://europepmc.org/article/MED/20595308)) [A].
- A 2025 controlled study in five hospitals switched on only the most severe interaction alerts, not tailored to the patient. Potential interactions fell. Clinically relevant interactions and harm did not ([Baysari 2025](https://europepmc.org/article/MED/40350265)) [A].
- A review of 23 studies covered 32 interruptive alerts. 53% helped prescribing, 34% did nothing and 6% did harm ([Page 2017](https://europepmc.org/article/MED/28750908)) [A].
- A quarter of drug alerts in primary care repeated for the same patient within a year. Acceptance fell with repeats ([Ancker 2017](https://europepmc.org/article/MED/28395667)) [F].
- 33 low-priority interaction classes need not interrupt. They were 36% of those shown at one site ([Phansalkar 2013](https://europepmc.org/article/MED/23011124)) [A].
- A button to run checks on demand is almost never used. Quebec doctors using it saw 0.9% of problems, against 10.3% when the computer showed them ([Tamblyn 2008](https://europepmc.org/article/MED/18436904)) [A].
- In Quebec primary care, a full dispensed list plus alerts naming the problem, the result and an alternative cut new unsuitable prescriptions (relative risk 0.82) ([Tamblyn 2003](https://europepmc.org/article/MED/12975221)) [A].
- Quieter designs can be missed. Users found side messages less annoying but less visible ([Blecker 2019](https://europepmc.org/article/MED/30994460)) [A]. In one emergency department, sensitivity was 24% with a pop-up and 14% with a passive message ([Pevnick 2013](https://europepmc.org/article/MED/24454583)) [A].
- **Override reasons.** Three categories cover 78%: "will monitor", "not significant", "benefit outweighs risk". Lists are often too long or do not fit the alert. When text is forced, users type a space ([Wright 2019](https://europepmc.org/article/MED/31329891)) [F].
- "Will monitor" is often not done: only 35.5% were monitored as promised ([Slight 2013](https://europepmc.org/article/MED/24386447)) [F].
- Stopping a drug can also cause harm. A clozapine patient's fluvoxamine was stopped and no software warned (C8).

**What a good alert contains** (from Wright 2019 and S1): both drug names; what could happen, in one short sentence; the patient's own relevant values with dates; what to do, with buttons that do it; a short list of reasons that fit this alert; a link to more detail.

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| ALR-1 | Three levels. Critical: a dialog that must be answered. Important: open message on the card. Minor: one collapsed line with a count. | One sample of each level. Only the critical one opens a dialog. |
| ALR-2 | Checks run by themselves when a drug is staged. No button is needed. | Stage two interacting drugs. The message shows on both cards. |
| ALR-3 | Show the message before saving, next to the drug it is about. | It is visible without scrolling from the card. |
| ALR-4 | Do not repeat an answered alert unless the drug, dose, list, allergy or lab changed. The answer stays visible. | Renew an unchanged pair. No dialog. Change the dose. It returns. |
| ALR-5 | Ask for a reason only at the critical level. Offer three to six reasons that fit. | Count the reasons per alert type. |
| ALR-6 | "Will monitor" offers a reminder with a date and the test. | Pick it. A reminder form opens, already filled. |
| ALR-7 | Stopping a drug checks for interactions the other doses depend on. | Stop fluvoxamine with clozapine on the list. A message shows. |
| ALR-8 | Count shown, changed and overridden alerts by type, without patient data. | The admin report shows counts by type. |

## 12. Showing when a check could not run

**What the sources say**

- Show at a glance whether decision support is fully working. Use a neutral look when it is, and an attention colour with an icon when it is not. On a change, say what stopped and when. Give a detail list per service (N5).
- When clinicians expect alerts and none comes, "they may assume that a medication is not a risk, even if they see it in the list" (N6, section 3.3.9). So say where checks do not apply.
- 93% of surveyed informatics leaders had seen at least one decision support failure ([Wright 2016](https://europepmc.org/article/MED/27026616)) [F]. Most of 68 failures were found by users, not by monitoring. Users report false alerts far more often than missing ones ([Wright 2018](https://europepmc.org/article/MED/29045651)) [F]. So a missing alert can stay hidden.
- One tested system had all its alerts off for months after an upgrade. Nobody knew until the researchers tested it ([Schiff 2015](https://europepmc.org/article/MED/25595599)) [F].
- People lean on the software. Correct support cut missed errors by 38% to 47%. Wrong support raised them by 25% to 33% ([Lyell 2017](https://europepmc.org/article/MED/28302112)) [A].
- Test checks before go-live, in production and after every upgrade. Watch the alert log for sudden changes (S1 3.1, strong).

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| CHK-1 | Every card has one check line. It says: "Checked, nothing found", "Checked, 2 messages" or "Not checked" with the reason. | Force each state. The words are right. |
| CHK-2 | Reasons for "Not checked": service not answering, drug has no code, allergy has no code, missing weight or lab, still running. | One test for each reason. |
| CHK-3 | List each check on its own: allergy, interaction, duplicate, dose, kidney. One can fail while others work. | Break only the interaction source. The allergy check still says checked. |
| CHK-4 | When a service is down, a bar at the top says what is off and since when. It stays until the service is back. | Stop the drug service. The bar shows within 10 seconds and stays. [I: the time limit] |
| CHK-5 | The page never says "No interactions" unless the check finished for all current drugs. | Add one uncoded drug. The text says "1 drug could not be checked". |
| CHK-6 | Saving is still allowed. The record keeps that the check did not run. [I] | Save while the service is off. The saved record shows it. |
| CHK-7 | A small set of known pairs runs after each upgrade and each drug data update. | The self-test fails when the data is empty. |
| CHK-8 | Show the date of the drug data. [I] | It shows on the page or in the detail list. |

## 13. Kidney function

**What the sources say**

- Consider kidney function when dosing drugs the kidney clears (K1 4.2.1). A validated creatinine eGFR suits most people (4.2.2). Use a better measure when precision matters (4.2.3). Use eGFR that is not indexed to body surface at extremes of weight (4.2.4). Be careful when kidney function is changing (4.2.5).
- UK: use Cockcroft-Gault creatinine clearance for direct oral anticoagulants, for people aged 75 and over, at BMI under 18 or over 40, for drugs harmful to the kidney, and for narrow-index drugs such as digoxin (N8).
- In 80 UK practices, for eight drugs, the dose was too high for kidney function in up to 40% of people aged 65 and over and up to 80% of those aged 85 and over (cited in N8).
- Calgary teaching sheet: labs in Canada report eGFR but not creatinine clearance. Use the measure the dosing table was built on. The two disagree on the dose in 10% to 48% of cases (C18).
- The US kidney foundation goes the other way. It backs eGFR adjusted for body size in place of Cockcroft-Gault (K2).
- A trial of kidney alerts raised correct dosing from 5.7% to 17%. Advice at the time of prescribing worked far better (55.6%) than later messages (10.3%) ([Awdishu 2016](https://europepmc.org/article/MED/26615182)) [A].
- A 2026 review found better dosing overall (relative risk 1.76). Results varied so much that benefit in a new setting is not assured ([Ismail 2026](https://europepmc.org/article/MED/42760898)) [A]. An older review found no effect on patient outcomes ([Mirpanahi 2023](https://europepmc.org/article/MED/37068105)) [A].

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| REN-1 | Show the latest eGFR, its date and the trend next to the dose. | Lab from 14 months ago shows its date and "over 12 months old". |
| REN-2 | For drugs dosed by creatinine clearance, show it with the formula, the weight used and the weight date. | Remove the weight. The page says "Cannot calculate: no weight". |
| REN-3 | Name the measure in every dose message. Never swap one for the other in silence. | The apixaban message names creatinine clearance. |
| REN-4 | Give the dose advice while the drug is being staged. | The message shows on the card before saving. |
| REN-5 | When a new lab crosses a limit for a current drug, flag it once in the list. | Load a new lab. One flag, not a pop-up. |

The "over 12 months" limit is only an example. [I] The clinic should be able to set it.

## 14. Defaults for dose, quantity and duration

**What the sources say**

- Defaults steer people. Each extra tablet in an opioid default added 0.19 tablets to what was prescribed ([Montoy 2020](https://europepmc.org/article/MED/31961377)) [A]. A generic default raised generic prescribing from 39.7% to 95.9% ([Malhotra 2016](https://europepmc.org/article/MED/26911828)) [A].
- They do not fix everything. Default antibiotic lengths had no overall effect in a cluster trial. They were used in 29.4% of visits ([Broussard 2025](https://europepmc.org/article/MED/39665614)) [A]. Removing a 10-day default did not change the average length ([Wrenn 2024](https://europepmc.org/article/MED/38347810)) [A].
- Fill fields only when at least drug and route are known (MSP-2020). Highlight fields that changed by themselves (MSP-2050). Clear values that no longer fit (MSP-1990).
- Oral methotrexate: default to weekly. Daily use needs a hard stop, or a reason and a duration. Name the day of the week, but not Monday. Limit the supply to four weeks (C7).
- A dose marked "unchanged" when it had changed led to a morphine overdose (C9).

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| DEF-1 | No dose, frequency or quantity is filled before drug and route are known. | Stage a drug with no route. The fields are empty. |
| DEF-2 | Each filled value says where it came from: favourite, last prescription with its date, or clinic default. | Check all three. |
| DEF-3 | A value changed by the system is highlighted until the user has seen it. | Change the frequency. The new quantity is highlighted. |
| DEF-4 | Oral methotrexate defaults to once a week with a named day. Daily needs a reason and an end date. | Try to save daily. It is refused until both are filled. |
| DEF-5 | The clinic sets quantity defaults for opioids and other high-risk drugs. Start small. | Change the clinic value. New cards use it. |
| DEF-6 | A repeat shows "Copied from 3 March 2026", runs every check again and highlights what the user changes. [I] | Repeat an old drug. All checks run. |

## 15. The medication list

**What the sources say**

- Every item has a status and it is never blank (MEDv-162). The current list opens first (MEDv-062). Current and past look clearly different (MEDv-025).
- Items on hold stay in the current list and stand out (MEDv-024, MEDv-172).
- Show a note about recently stopped items with a count and the time window (MEDv-074, 075, 077).
- When a filter is on, say so and describe it (MEDv-069 to 071). Show when items are out of view (MEDv-177).
- No sideways scrolling (MEDv-160). Say something when the list is empty (MEDv-146).
- Newest start date first for current items, newest end date first for past items (MEDv-099, 100).
- UK rendering guide: each line shows name and the original dose text. It should show form, route, status, long-term or short course, start and stop dates and prescriber. Depots, implants and biologics can drop out of "current" lists but still matter (N7).
- An incomplete on-screen list often contributed to errors ([Brown 2017](https://europepmc.org/article/MED/27582471)) [A].
- The Ontario guide cites three warnings. 41% of patients had an inactive drug on their EMR list. In one Canadian family health team only 1 of 86 EMR lists was accurate. 31% of patients had not filled a prescription nine months after it was written (C12). So "prescribed" is not the same as "taken".

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| LIST-1 | Every row has a status word: Active, On hold, Stopped, Completed or Cancelled. | No row has an empty status. |
| LIST-2 | Current is the default view. Past looks different and is one click away. | Load a chart. Check both. |
| LIST-3 | A line above the list says "3 stopped or ended in the last 90 days". | Stop a drug. The count goes up. |
| LIST-4 | When a filter is on: "Showing 8 of 23, long-term only. Clear." | Apply each filter. The numbers are right. |
| LIST-5 | Each row shows its source: prescribed here, outside prescriber, hospital, or reported by the patient. | One of each. |
| LIST-6 | A drug whose supply has run out does not vanish. It asks "Still taking?" [I] | Set an end date in the past for a long-term drug. It stays with the question. |
| LIST-7 | Injections and implants given in clinic stay visible with the date last given. | Add a three-month depot. It shows for the whole period. |
| LIST-8 | "No medicines recorded" and "Takes no medicines (checked by, date)" are different texts. [I, from F1 and N6] | Try both charts. |
| LIST-9 | If part of the list did not load, the page says so. [I] | Break one source. A message shows. |

## 16. Stop, hold and entered in error

These are different events. Do not merge them into one "discontinue" button.

| Action | Meaning | List | Pharmacy | HL7 status (F1) |
| --- | --- | --- | --- | --- |
| **Not yet prescribed** | Staged only. | Card is marked. The list does not count it. | Nothing sent. | draft |
| **Stop** | The patient should no longer take it. | Moves to Past with date, person and reason. | Needs a stop message. The page says if one was sent. | stopped (R5 also: ended) |
| **Hold** | Not now, but may restart. | Stays in Current, marked, with reason and restart date or condition. | Needs a message if repeats remain. | on-hold |
| **Completed** | The course ended as planned. | Moves to Past. | Nothing. | completed |
| **Cancelled** | Withdrawn before any was given. | Past: "Never started". | Needs a cancel message if sent. | cancelled |
| **Entered in error** | It should never have been recorded: wrong patient, wrong drug, wrong dose. | Leaves the normal list. Stays in the audit view with reason. | If sent, tell the pharmacy at once and ask if it was given out. | entered-in-error |
| **Dose change** | Old entry stops and a new one starts. The two are linked. | One line with "was 5 mg until 3 Dec 2026". | The new prescription says it replaces the old one. | stopped, plus a new one |

**What the sources say**

- "Stopped" should not be used if the order was entered in error (F1, R4). A wrong entry may still have been dispensed and partly taken, so decision support should take it into account (F1, R4).
- Hold needs conditions, an expected end and a rule for restarting (I1 #27). When drugs are stopped in acute illness, write a clear restart plan. Not restarting may cause harm (K1 4.3.2, 4.3.3).
- Stopping in the EMR does not reach the pharmacy by itself. 1.5% of 83,902 stopped drugs were still dispensed. 12% of the high-risk ones could cause harm ([Allen 2012](https://europepmc.org/article/MED/23165661)) [A]. Electronic cancellation cut this from 8.0% to 1.4% ([Pitts 2023](https://europepmc.org/article/MED/37669071)) [A].
- ISMP Canada repeats the 1.5% figure as a primary care risk (C4).
- Quebec doctors' stop reasons: not working 30.8%, dose tuning 25.1%, side effect 21.9% ([Eguale 2008](https://europepmc.org/article/MED/18840020)) [A].

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| STOP-1 | Stop, Hold and Entered in error are three separate actions with their own words. | Each writes a different status. |
| STOP-2 | Stop asks for a short reason and a date. "Side effect" offers to add it to the allergy list. [second part I] | Pick "side effect". The offer shows. |
| STOP-3 | After Stop, the page says "The pharmacy has not been told" and offers a stop notice to print or fax. | Stop a drug that has repeats left. |
| STOP-4 | Hold asks for a restart date or condition and makes a reminder. | Hold without either. The page asks. |
| STOP-5 | Entered in error needs a reason. It asks if the prescription was already sent. Nothing is deleted. | The audit view still shows it. |
| STOP-6 | A dose change links old and new. The old dose never stays active beside the new one. | Change a dose. One active row remains. |

## 17. Reconciliation and the best possible medication history

**What the sources say**

- Four steps: collect, compare, correct, communicate (C12).
- The best possible medication history is what the patient really takes. It comes from an interview and at least one other source. It includes non-prescription, vitamin, herbal, traditional and as-needed products, with name, dose, route and frequency (C12).
- Mark clearly when use differs from what was prescribed. Ask at every visit. Record "no change" too. Give the patient the new list. Aim for 14 days after a hospital discharge (C12).
- A screen that groups the two lists into same, similar and different was 18% faster than two plain columns. Serious errors were 12 versus 31 ([Plaisant 2015](https://europepmc.org/article/MED/25665706)) [A].
- Sending doctors messages about list errors did not lead to corrections ([Staroselsky 2008](https://europepmc.org/article/MED/17434337)) [A].

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| REC-1 | The list shows "Last reviewed 4 Nov 2026 by Dr A". One button records "Reviewed, no change". | Press it. The date changes and nothing else does. |
| REC-2 | Each row can record actual use: as prescribed, differently (how), or not taking. The prescribed line stays as it was. | Record "takes half". Both show. |
| REC-3 | Non-prescription and natural products go in the same list with a clear source. They are checked where the data allows. | Add St. John's wort. It shows, with its check state. |
| REC-4 | A compare view groups Same, Changed, New and Missing. | Load a discharge list. Each drug falls in one group. |
| REC-5 | The patient copy marks what is new, changed and stopped (I1 #39), with the reason (C9). | Print after one of each. |

## 18. Deprescribing

**What the sources say**

- Canadian-led guidelines and algorithms exist for proton pump inhibitors, benzodiazepines and similar drugs, antipsychotics, glucose-lowering drugs, dementia drugs and statins (C16).
- A Toronto family health team used EMR messages before check-ups. 43 of 46 patients were reviewed. 11 of them (26%) had the drug deprescribed (cited in C15).
- The same toolkit says a reminder should turn itself off once it is acted on (C15).
- A patient leaflet helped in a Montreal trial of 303 patients: 27% stopped their sedative, against 5% without it (cited in C15).
- Primary care trial, 2026: a message that asks the doctor to start the talk, plus a second reminder, raised deprescribing from 26.8% to 36.8% ([Lauffenburger 2026](https://europepmc.org/article/MED/41609788)) [A].
- Prompts at chart opening did better than prompts at order entry in a secondary analysis ([Lauffenburger 2025](https://europepmc.org/article/MED/40614073)) [A].
- Canadian hospitals: 29.8% to 55.4%, with no change in adverse drug events ([McDonald 2022](https://europepmc.org/article/MED/35040926)) [F]. New Brunswick care homes: 12.7% to 36.4% ([McDonald 2025](https://europepmc.org/article/MED/40445620)) [A].
- Alerts at prescribing had little effect on stopping old drugs in Quebec ([Tamblyn 2003](https://europepmc.org/article/MED/12975221)) [A].

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| DEP-1 | Show "Worth reviewing" on the list when the chart or list opens. Do not show it while a new drug is being staged. | Stage a drug. No deprescribing prompt appears. |
| DEP-2 | Say why, for this patient: "On pantoprazole 14 months. No reason recorded." | The text has the drug, the time and the reason. |
| DEP-3 | Offer actions: start a taper, print a patient leaflet, set a date, or keep with a reason. | "Keep" hides it for a set time. |
| DEP-4 | At most three prompts per patient. [I] | A chart with ten candidates shows three and a count. |

## 19. Review, sign and what happens after

**What the sources say**

- In a CUI study 6 of 12 clinicians found the status of the item being built slightly unclear, or thought others would. It could look prescribed when it was not (N4, Study 69). HL7 calls a draft "not yet actionable" (F1).
- When a user can move away before finishing, show clearly that a prescription is unfinished (MSP-0040). Do not lose what was entered (MSP-0030). Keep the current medicines in view while prescribing (MSP-0020). Show every value in the review (MSP-2190). Require it when details do not fit on one screen (MSP-2220).
- Clinicians were divided on a review that is always required. Some said it would be ignored. Others said it would make people check (N4, Study 67). So keep it short, and require it only when something is out of view or a message is open. [I]
- Sign button at the bottom right, never focused by default, not usable until required fields are complete (MSP-2290, 2300, 2310).
- Prescriptions sometimes never reached the pharmacy (C17). Give the patient a copy and send one patient's prescriptions as one bundle (C3, C4, C11).

**Rules**

| ID | Rule | Test |
| --- | --- | --- |
| SIGN-1 | Staged cards say "Not yet prescribed". | Show the page to ten users. All can say what is prescribed. |
| SIGN-2 | Staged cards survive a look at another page. Closing the Rx page with staged cards names them and asks. [second part I, from MSP-0040] | Open the labs and come back: the cards are there. Close the page: the names show. |
| SIGN-3 | The review shows exactly what will print, with patient, allergies and check state. | Compare review text and PDF text. |
| SIGN-4 | Save is never focused by default. Enter in a field never saves. An incomplete prescription cannot be saved, and the page says what is missing. | Press Enter in every field. Nothing is saved. |
| SIGN-5 | After saving, each drug says what happened: saved, printed, fax waiting, fax sent or fax failed. | Break the fax. "Fax failed" shows on that drug. |
| SIGN-6 | One document per patient and visit: "Page 1 of 2, 5 medicines". | Print five drugs. |

A note on SIGN-4: some accessibility advice prefers an active button that lists the errors. Either way passes if nothing incomplete can be saved.

## 20. Keeping it familiar, and measuring it

- The time just after a system change is risky (P2). So move few things and add states instead.
- Test search changes with real users first and collect feedback afterwards (I3).
- Usability problems are closely tied to certain prescribing errors ([Kushniruk 2005](https://europepmc.org/article/MED/16043081), 10 doctors) [A].

**Rules**

| ID | Rule |
| --- | --- |
| EVAL-1 | Keep the search box, cards, list and side panel where they are. |
| EVAL-2 | Test with 8 to 12 prescribers before release. [I] Tasks: metronidazole, a steroid taper, six renewals, a stop with reason, a hold, a penicillin allergy, a patient switch, and a day when checks are off. |
| EVAL-3 | Measure wrong picks, time, clicks and the answer to "what is prescribed now?" |
| EVAL-4 | Track in use, without patient data: orders withdrawn and soon re-entered for another patient or a similar drug (the first part is from Adelman 2013), share with an indication, share with only free text, overrides by type, "not checked" events, lists reviewed in the last year. |

## 21. Where the sources disagree

| Topic | Positions | Suggested choice |
| --- | --- | --- |
| Letters before results | ISMP Canada: 5. ISMP US: just enough, else 5. CUI: 2. | Five, with early results when one name is left (rules SRCH-1 and SRCH-2). This changes a habit, so the maintainer should decide. |
| Result rows | ISMP: name, strength, form together. CUI: name first, then the rest. | Group by name and show all parts (rule SRCH-5). It meets both. |
| IU | ISMP Canada: International units. US and Canadian drug data: units. | "International units" in directions. Show product strength as the data has it. |
| Thousands | US and CUI: comma. Canadian drug data: none. US list says commas are for the US only. | No comma in strengths. For very large doses, add words. Decide once for English and French. |
| Brand case | ISMP: first capital. CUI and Canadian data: capitals. | Generic first and bold. Brand in brackets. Keep brand case as supplied unless a safe converter exists. |
| TALLman | ISMP recommends it. WHO and CUI find weak evidence. | Use the Canadian list, never alone. |
| Pop-up or passive | Interruptive support is noticed more. Forced answers add little. | Automatic inline messages, pop-ups only for the critical few. |
| One open chart | ISMP wants one chart open for entry, plus one to view. A large trial found no gain from one chart. | Tie each page to its patient and check on save. |
| Review step | CUI requires it only when details are out of view. Its users were divided on doing it every time. | Required when a card is out of view or a message is open. Optional otherwise. |
| Name on one line | ISMP: always. CUI: wrap when needed. | Make rows wide enough for the name. Wrap the rest. Never cut. |
| Kidney measure | UK: Cockcroft-Gault for some drugs. US foundation: eGFR adjusted for body size. | Show both with names and dates. Follow the measure in the drug's own label. |
| Default durations | Strong effect for opioid quantity and generics. Weak for antibiotics. | Use defaults, but do not count on them. |

## 22. What the evidence does not support

- More pop-ups. Untailored severe interaction alerts did not reduce harm (Baysari 2025).
- A "check interactions" button that the user must press (Tamblyn 2008).
- TALLman lettering as the only protection (W1, C10).
- Long lists of override reasons, or forced free text (Wright 2019).
- Limiting users to one open chart as the way to stop wrong-patient errors (Adelman 2019).
- Messages to doctors about list errors, with no action attached (Staroselsky 2008).

## 23. Access problems and gaps

**Access**

- PubMed, PubMed Central and JMIR pages could not be opened. The public Europe PMC service was used. Papers that are not open there were read as abstracts only.
- No answer or an error: the Australian national guideline for on-screen display of medicines; the 2010 UK on-screen display guide; the FDA white paper on order entry safety; the ONC report on pick lists; one ISMP Canada reconciliation web page; one Infoway naming page.
- The CUI pages come from a third-party archive.

**Gaps**

- No newer Canadian TALLman list than 2015 was found. Its reuse terms cover internal communications only, so product use needs a question to ISMP Canada.
- No Canadian guideline was found on which kidney measure an EMR should show. C18 is only a teaching sheet.
- No study was found on the best number of search results, or on the mouse wheel changing a closed menu by accident.
- Payne 2015 names seven parts of an interaction alert. The abstract does not list them, and I could not check them.
- Evidence for tiers is observational and from hospitals.
- Few usability studies are from Canadian family practice after 2012.
- No study was found on "entered in error" labels in prescribing pages. That part rests on HL7 text and inference.

## 24. Studies used

All links go to the Europe PMC record.

| Study | Setting | Used for |
| --- | --- | --- |
| [Adelman 2013](https://europepmc.org/article/MED/22753810) | US hospital trial | Patient check |
| [Adelman 2019](https://europepmc.org/article/MED/31087021) | US trial, 3,356 clinicians | Number of open charts |
| [Allen 2012](https://europepmc.org/article/MED/23165661) | US ambulatory | Dispensed after stop |
| [Amato 2017](https://europepmc.org/article/MED/27678459) | US error reports | Order entry errors: 51.9% of 2,522 reports related to order entry |
| [Ancker 2017](https://europepmc.org/article/MED/28395667) | US primary care, 112 clinicians | Repeated alerts |
| [Awdishu 2016](https://europepmc.org/article/MED/26615182) | US cluster trial | Kidney alerts |
| [Barnes 2026](https://europepmc.org/article/MED/43056715) | US health system | One targeted anticoagulant alert: 28.9% led to a change within 7 days |
| [Baysari 2025](https://europepmc.org/article/MED/40350265) | Five Australian hospitals | Interaction alerts and harm |
| [Blecker 2019](https://europepmc.org/article/MED/30994460) | US, 12 users | Pop-up versus side message |
| [Brown 2017](https://europepmc.org/article/MED/27582471) | Review, 34 studies | Error causes |
| [Chaparro 2022](https://europepmc.org/article/MED/35613913) | Review | Looking after alerts |
| [Dhavle 2016](https://europepmc.org/article/MED/26954486) | US ambulatory | Notes to the pharmacist |
| [Eguale 2008](https://europepmc.org/article/MED/18840020), [2010](https://europepmc.org/article/MED/20553057), [2016](https://europepmc.org/article/MED/26523731) | Quebec primary care | Stop reasons, indication, off-label use |
| [Garabedian 2019](https://europepmc.org/article/MED/30924903) | US simulation | Starting from the indication |
| [Hussain 2019](https://europepmc.org/article/MED/31206159) | Review, 39 papers | Only sending alerts to the right role clearly raised acceptance |
| [Lauffenburger 2025](https://europepmc.org/article/MED/40614073), [2026](https://europepmc.org/article/MED/41609788) | US primary care trials | Deprescribing prompts |
| [Lyell 2017](https://europepmc.org/article/MED/28302112) | 120 medical students, simulation | Leaning on the software |
| [McDonald 2022](https://europepmc.org/article/MED/35040926), [2025](https://europepmc.org/article/MED/40445620) | Canadian hospitals and care homes | Deprescribing |
| [Payne 2015](https://europepmc.org/article/MED/25829460) | Expert consensus | Names seven parts of a good interaction alert. The abstract does not list them, so no rule here rests on it. |
| [Schiff 2015](https://europepmc.org/article/MED/25595599), [Slight 2016](https://europepmc.org/article/MED/26568606) | 13 systems, US and Canada | Test orders that systems let through |
| [Tamblyn 2003](https://europepmc.org/article/MED/12975221), [2008](https://europepmc.org/article/MED/18436904), [2012](https://europepmc.org/article/MED/22246963) | Quebec primary care trials | Alerts and patient-specific risk |
| [Westbrook 2013](https://europepmc.org/article/MED/23721982) | Two Australian hospitals | Errors made by the system itself |
| [Wright 2016](https://europepmc.org/article/MED/27026616), [2018](https://europepmc.org/article/MED/29045651), [2019](https://europepmc.org/article/MED/31329891) | US hospitals | Failures and override reasons |
| [Yang 2018](https://europepmc.org/article/MED/29345553) | US, 25,000 e-prescriptions | Wording of directions |

## 25. The fifteen rules that matter most

| # | Rule | How to check it | Sources |
| --- | --- | --- | --- |
| 1 | **Right patient, always visible.** Name, date of birth and record number stay fixed on the page, review and dialogs. A page tied to one patient can never save to another. | Scroll, open every dialog, and save from an old tab. | I1 #37, #38; S2 1.3; MSP-0010; Adelman 2013, 2019 |
| 2 | **Allergies in three clear states.** A list with reactions, "No known allergies (who, when)", or "Not recorded". The search guards penicillin against penicillamine. | Three test charts and the search "penicill". | I1 #33, #34; N6 ADR-0051 to 0054; N1; F1 |
| 3 | **No drug rows before five letters**, unless one name is left. No auto-complete and nothing preselected. | "met" shows no rows. Enter never picks for the user. | C2; C5; I1 #13; I3; MSP-0320 |
| 4 | **Full rows.** Generic and brand, strength and form, never cut, strengths in number order, with "Showing X of Y". | The 50 longest names at 200% zoom. | I1 #14 to #16; C2; MEDi-025; MSP-0440 |
| 5 | **Look-alike pairs get a caution in words** on the row. TALLman follows the Canadian list only (check its reuse terms) and is never the only defence. | Search midodrine, bisoprolol and hydroxyzine. | C5; C6; C10; W1; MSP-0700, 0720 |
| 6 | **One medication line everywhere.** Same order and words on card, list, review, print and fax. Space between name, number and unit. | Compare the text of all five. | MEDi-051, 052, 041; I1 #4, #19, #20; C2; C13 |
| 7 | **No dangerous abbreviations out.** Short forms may be typed. Plain words show at once and are what is stored and printed. "od" is never guessed for eyes. | Feed every item on the 2025 list. The output has none. | C1; C2; I2 |
| 8 | **Structured directions, with a quantity check.** Free text only adds. Conflicts and wrong sums are shown. Tapers are steps. | The dexamethasone case: 14 entered, 28 needed. | I1 #23 to #26; S1 1.1; C3; Palchuk 2010; Dhavle 2016 |
| 9 | **An indication on every card**, kept in favourites and repeats, and printed in plain words. | Reuse a favourite. The reason prints. | I1 #22, #23; C5; C11; Eguale 2010; Cheng 2018 |
| 10 | **Staged is not prescribed.** Cards say so. Leaving warns by name. Save is never the default, and nothing incomplete saves. | Ten users say what is prescribed. Enter never saves. | N4 Study 69; MSP-0040, 2190, 2300, 2310; F1 |
| 11 | **Defaults are specific, visible and labelled.** Changed values are highlighted. Oral methotrexate is weekly by default, and daily needs a reason and an end date. | Try to save daily methotrexate. | MSP-2020, 2050; C7; Montoy 2020 |
| 12 | **Pop-ups only for the critical few.** Other messages appear by themselves on the card, in levels, with the drugs, the result and an action. An answered alert does not repeat until something changes. | One sample per level. Renew an unchanged pair. | S1 2.1; Strom 2010; Baysari 2025; Ancker 2017; Tamblyn 2008; Wright 2019 |
| 13 | **Say when a check did not run.** Each card says checked, found or not checked, and why. "No interactions" is shown only when the check finished for every drug. | Stop the service. Add an uncoded drug and an uncoded allergy. | N5; N6 ADR-0055; S1 3.1; Schiff 2015; Wright 2016, 2018; Lyell 2017 |
| 14 | **Stop, hold and entered in error are separate**, each with a reason. Every row has a status. The page says whether the pharmacy was told. The list shows when it was last reviewed. | Do all three. Read the status, the notice and the audit view. | F1; I1 #27, #30; MEDv-162, 024; Allen 2012; Pitts 2023; C3; C4; C12; K1 4.3.2 |
| 15 | **The facts for the dose sit beside the dose.** Age, weight in kg, kidney function and pregnancy status, each with its date. The kidney measure is named. Missing or old values say so. | Remove the weight. Use an old lab. | S1 2.3; I1 #35; K1 4.2; N8; C18; Awdishu 2016 |

Close behind, outside the fifteen: deprescribing prompts at chart opening (section 18), a patient copy with changes marked (section 17), and one document per visit with the fax result shown (section 19).
