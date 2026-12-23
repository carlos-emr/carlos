# CARLOS Rx: the clinical rules and drug data behind the page
Working paper of the paused CARLOS Rx work, 23 December 2026, checked against `release/2026.08` at `32c5f4f151`. Where it differs from [decisions.md](../decisions.md), that page wins.

data, or with read-only calls to the running drug database. **Assumption** marks what I did not prove.

Short paths: `C/` = `src/main/java/io/github/carlos_emr/carlos/`, `P/` = `C/prescript/`, `W/` = `src/main/webapp/WEB-INF/jsp/`,
`DR/` = `src/main/java/io/github/carlos_emr/drugref2026/` in the repository `drugref2026`.

Words used below. **DrugRef:** the separate drug database service. **DIN:** the number of a product sold in Canada.
**ATC code:** the world drug class code. Its first 3, 4 or 5 characters name a class, all 7 name a drug.
**Base name:** an ingredient's name in capitals, without strength, bracket text and salt words ("AMOXICILLIN (AMOXICILLIN
TRIHYDRATE)" becomes "AMOXICILLIN"). **Ingredient index:** a new data file that CARLOS owns (section 4).

## 1. In short

1. The rules live in one page-free Java package, `carlosrx.clinical`. A test refuses servlet, Struts, session, `SpringUtils` and
   legacy names in it. The rules only report. What stops a save is the page's decision. What charts and exports need as well goes to the
   neutral package `carlos.medication` (section 3).
2. **Both rules, allergy and interaction, can be right from the first day, with DrugRef as shipped (1.0.2).** I proved the calls on
   the running service.
3. An allergy is compared by ingredient. Today it is compared by class code. So an ingredient picked in the default allergy search
   shows nothing in 1,930 of 1,983 pairs with a combination product that contains it. The new rule found every such pair, and
   18,658 of 18,660 for generic names (measured).
4. **The interaction list itself is thin, and no rule can repair that.** 16 of 30 well-known dangerous pairs are in neither the shipped
   list nor the newer one, for example nitroglycerin with sildenafil. The page must say what is not covered.
5. Every check answers in one of a few named states. An empty answer never means "safe".
6. "Current drug" becomes one rule with two answers: "list it as current?" and "compare it in checks?"
7. Legacy calls the new rules through one small class. Today's users gain before the new page exists.
8. Some shared classes still need legacy code. Four small cuts come first (section 3).
9. A pharmacist and a prescriber must approve the tables. The questions are in section 14.

## 2. What does each job today, and what happens to it

"Tied to" says why it cannot be reused as it is. "GPL" is GPL-3.0-or-later. "New" is AGPL-3.0-or-later, written from the
behaviour and its tests.

| Job | Class today | Tied to | Notice | Decision |
| --- | --- | --- | --- | --- |
| Calls to DrugRef | `P/util/RxDrugRef.java`, `SimpleXmlRpcClient.java` | Address from a static setting; an error becomes "nothing" (:788-803); waits 30 + 30 s (`SimpleXmlRpcClient:70, 111`) | GPL | **New** `DrugReferenceService`, neutral package: three files outside Rx need it too ([exit.md](exit.md) 2.2) |
| Drug search | `P/pageUtil/RxSearchDrug2Action.java`, `RxDrugRef:583-592` | Request, JSON | GPL | **New** `DrugSearchService` |
| Drug details | `P/data/RxDrugData.java:92-360, 680-721`; the card is built in `P/pageUtil/RxWriteScript2Action.java:1094-1255` | `new` everywhere, session object | GPL | **New** `DrugProductResolver` |
| Allergy check | `RxDrugData:925-1003`; `P/data/AllergyAtcClass.java` | Allergy entity, static calls | GPL | **New** `AllergyCheckService`. The member lists for penicillins and sulfa are carried over, in a data file under GPL |
| Interaction check | `P/util/RxInteractionWarningService.java:195-264` | Clean, but takes codes only | GPL | **New** `InteractionCheckService` |
| Interaction level | `P/util/RxInteractionWarningLevelResolver.java:91-122` | Clean | GPL | **New**, same order: clinic, prescriber, patient |
| Kidney doses | `W/rx/RenalDosing.jsp`; `P/util/RenalDosingFactory.java`, `RenalDosingInput.java`; `resources/oscar/oscarRx/RenalDosing.xml` | All steps are inside the page | GPL; the table (2006) has none | **New** `KidneyDoseService`. Table only after approval |
| Same ingredient twice | Only "same brand on the page" (`P/util/RxUtil.java:4798-4841`) | Session object | GPL | **New** `DuplicateIngredientValidator` |
| Limited use, price | `P/util/LimitedUseLookup.java:67-167`, `DrugPriceLookup.java:77-220` | Static; the first can be changed by any caller and hides errors | GPL | **New** `FormularyService`, one reader for one file |
| Clinic phrases | `C/managers/RxManagerImpl.java:746-755` over a shared DAO | Not tied | GPL | **Use the DAO** |
| Earlier directions | `RxUtil:4533` (this patient, this prescriber) | Legacy types | GPL | **New** `DirectionSuggestionService` |
| Favourites | `C/managers/RxFavoriteGroupService.java` (groups); `P/data/RxPrescriptionData.java:293-425, 3113-3129` (content) | First clean, second tangled | GPL | **Use** the first, **new** `RxFavouriteService` for the second |
| Reading directions | PR #7327, `prescript.sig`: Java library calls only | Not tied | AGPL | **Use as is**, behind `DirectionsReadingService` |
| Current drug | `Prescription.isCurrent` (`RxPrescriptionData:1579`), `Drug.isCurrent` (`C/commn/model/Drug.java:1311-1327`) and nine more rules | Mixed | GPL | **New** `MedicationStatus`, one rule, in the neutral package |
| End date | `RxPrescriptionData:1625-1657`, `RxUtil:711-722` | Static calls | GPL | **New** `SupplyEndDateCalculator` |
| Quantity | `RxWriteScript2Action:1404-1455`; default kept in a server-wide static (`RxUtil:61, 487-493`) | Session object, static | GPL | **New** `QuantityCalculator` |

Two parts of PR #7327 stay in legacy packages: the unsafe abbreviation list (`RxInstructionPolicy`, active only when a clinic sets the property
`rx.policy`) and the quantity decision of the card (`RxCardQuantityResolver`). Both are written new.

## 3. Shared classes that still need legacy code

| Shared class | What it takes from legacy | First step |
| --- | --- | --- |
| `Drug` | Seven text functions of `RxUtil` (:249, 254, 777, 811, 813, 831, 923); a constructor (:388) that only tests call | Move the functions; remove the constructor |
| `Drug` (through `MedicationDetails`), `FavoriteDaoImpl:198-210` | `DrugStrength` | Move the class |
| `DrugDao:164`, `DrugDaoImpl:789`, `PrescriptionManagerImpl:410` | `DrugListItemDTO` | Remove it with its query. Nothing calls it |
| `PrescriptionManagerImpl:144` | `UniqueMedicationList` | Move the class |

They go to the neutral package `carlos.medication`, as [data.md](data.md) 3 and [exit.md](exit.md) 2.2 propose too. They keep their GPL notice, and legacy imports them
from there. New in that package: `MedicationStatus` (the shared `Drug` calls it), `CurrentMedicationLoader` and `DrugReferenceService`. It never imports
`carlosrx`. [exit.md](exit.md) 2.2 counts 35 text functions that files outside Rx use; the list is kept with the private evidence. The parser should also leave `prescript` before legacy
is deleted. The cheapest moment is PR #7327 itself.

## 4. The allergy rule

**Step 1, the drug.** Look it up by DIN and take **all** components and the ATC code. Without a DIN, or when DrugRef does not answer, take the stored
ingredients (`drugs.medication_components`). Otherwise the product is "unknown". Never read the `name` field: for a generic
combination `get_drug_2` puts only the last ingredient there (measured: amoxicillin with clavulanate gives "CLAVULANIC ACID").

**Step 2, the list.** These states come before any comparison: no `_allergy` right, switched off, nothing recorded, no known
drug allergies. Archived entries are left out.

**Step 3, each allergy.** Every clue on the row counts, and the results are added together:

| Clue | Becomes |
| --- | --- |
| A DIN (eight digits, not the old search number) | The ingredients of that product |
| An ATC code | That class. A full code (7 characters) also gives the ingredients sold under it |
| Name, types 11, 12, 14 (generic, combination, ingredient) | Base names, read from the text. Right for 14,185 of 14,187 names (measured). No call |
| Name, type 8 (ATC name, the default search) | Its code, from the ingredient index, then as above. 4,470 of 4,470 pairs found, today 436 (measured) |
| Name, type 10 (older class name) | From the index: the ingredients and drug codes of the class. One name can mean two classes: both count |
| Name, type 13 (brand) | Exact brand name in DrugRef. 109 brand names stand for more than one mixture (measured): all count |
| Typed text (0) | Word list (ASA, sulfa, penicillin, old brands such as KEFLEX), then class, then ingredient, then brand: what all products share whose name begins with these words. TYLENOL gives acetaminophen. 57 of 70 common brands resolve this way, 44 by the exact name (measured, my choice of brands). Nothing shared, or no match: "not compared" |

No clue may cancel another. The demo data shows why: rows named PENICILLINS carry the DIN of one amoxicillin product. An imported
allergy with a DIN is stored as typed text (`C/demographic/cdsimport/service/CdsAllergyPersister.java:97-99`), and today's check ignores that DIN.

"Not a drug" entries are compared too when their text names a drug. The test install holds METFORMIN marked as "not a drug".
Only the rest stay quiet: they are listed once, not on every card.

**Step 4, compare.** It is a match when the allergy and the drug share a base name, or a code of the drug (its own or an ingredient's) starts
with the allergy's class code, or an ingredient is on the member list of the class. Both sides are sets of ingredients, so both directions work: CLAVULIN
recorded and amoxicillin prescribed, or the reverse.

**Step 5, say what was not compared.** "No match" needs a fully known drug and a fully known allergy. Otherwise the card says "Not compared",
with the reason: unknown product, unknown text, ingredient newer than the index, service down. Fillers are a reason of their own.
DrugRef holds active ingredients only, yet it answers "compared, no match" for LACTOSE, PEANUT OIL, BENZYL ALCOHOL and CASTOR OIL (measured).

**Step 6, when.** For each new drug against the allergies. For a new allergy against all current drugs and the drafts on the page. Again on
save, with the list as it is at that moment. A match shows ingredient, recorded words, reaction and severity, worst first. The setting that shows
only the worst one today (`RxShowAllergy2Action:259-266`) folds the others and counts them.

**The ingredient index.** DrugRef loses its older class names at every "Update Drugref", and no call names the drugs in its interaction
list. So a tool builds one data file, once, from the shipped data:

| Part | Size (measured) | Why |
| --- | --- | --- |
| ATC names with their codes | 2,065 | The default allergy search stores only the name. 35 full codes are mixtures without a common ingredient; those are never "clear" |
| Older class names with their ingredients | 380 names, 3,357 pairs | Sub-classes must count: without them PENICILLINS holds 2 ingredients instead of 12 |
| Older class names with the drug codes filed under them today | 2,832 pairs | With them, none of the 18,571 product and class pairs that warn today is lost. With ingredients alone, 4,951 would be |
| Every ingredient known on that day, with all its codes | 1,525 on sale | A newer one is "not compared", never "clear" |
| Codes and drug names of the interaction list | 1,032 | Section 5 |
| Member lists for penicillins and sulfa, from `AllergyAtcClass:95-150` | 2 | The shipped class SULFONAMIDES lacks trimethoprim, sulfacetamide and silver sulfadiazine |

The pharmacist strikes out wrong entries: today ANTITUSSIVES warns for plain acetaminophen (measured). The approved exceptions stay (#4576,
#4680): trimethoprim warns for sulfa, hydrochlorothiazide never does.

## 5. The interaction rule

1. **Who:** the new drugs, the other drafts, and every drug that section 8 marks "compare".
2. **Codes of a drug:** its own code; every code under which each of its ingredients is sold or listed, from the index; and the first 5, 4
   and 3 characters of these.
3. **Tablets and creams.** A cream or eye drop never uses the codes of tablets. A tablet also uses the full codes of its local forms, because
   the newer list files metronidazole only as a vaginal form and moxifloxacin only as eye drops.
4. **Ask** `fetch("interactions_byATC", codes)`. One call takes 128 codes (`DR/plugin/Holbrook.java:136`). Send groups of 64, each
   group once with each other group. "Too many drugs" then cannot happen.
5. **Map back.** A row counts for two *different* drugs, at least one of them new. Rows marked "no effect" are dropped.
6. **One warning per pair:** the grade of the most severe row, the words of the best described row. A class row says so: "listed
   for narcotic analgesics".
7. **Level.** Show from the chosen level up, and say how many are hidden. "None" says "switched off". An unknown grade always shows.
8. **Not compared:** name each drug without a code, current ones too. Today they vanish (`RxInteractionWarningService:210`).
   Also name each drug about which the list has no row at all. The index knows both lists; one probe pair tells which one is loaded.
9. The answer carries the date of the drug data. It says "none listed", never "no interaction".

Measured on the 1,441 drug codes and 11,108 products on sale (major / moderate / minor pairs):

| | Shipped list | List loaded by "Update Drugref" |
| --- | --- | --- |
| Pairs that show, today: own code only | 18 / 220 / 430 | 4,919 / 214 / 429 |
| Pairs that show, new rule | 516 / 2,486 / 6,036 | 14,420 / 2,387 / 5,957 |
| Products the list knows nothing about, today and new rule | 9,836 and about 8,480 | 5,213 and 3,636 |
| 30 well-known pairs (my choice) shown as moderate or major, today and new rule | 5 and 6 | 12 and 14 |

No pair is lost or graded lower. Live proof: NARDIL with DEMEROL gives nothing today and two major rows with class codes. Losartan with
hydrochlorothiazide, plus lithium, gives nothing today and four moderate rows. In the newer list, warfarin with metronidazole tablets and
methotrexate with co-trimoxazole show only with the new rule.

Three limits stay, because they are in the data:

| Limit | Facts (measured) | What we do |
| --- | --- | --- |
| Missing pairs | In neither list: nitrates with sildenafil; sertraline with phenelzine, linezolid or tramadol; oxycodone with lorazepam; digoxin with amiodarone; ramipril with spironolactone or lithium | Say what is not covered. Ask the owner about a list of our own (section 14) |
| Doubtful rows | The 49 major class rows are only 14 groups. One group, penicillins with oral contraceptives, makes 189 of the 498 new major pairs. I believe current guidance no longer supports it (assumption) | The pharmacist judges each group before the rule goes live |
| Rows without a reason | 4,901 of the 4,919 major pairs in the newer list have no text | Mark "no reason given in the data" |

## 6. DrugRef: calls used, and what should change there

All calls exist in 1.0.2 and are on its list of permitted calls.

| Call | For | Measured |
| --- | --- | --- |
| `get_drug_by_DIN`, `get_drug` | Product, all ingredients, ATC code | 4 to 22 ms |
| `list_search_element3` | Drug search | 101 to 173 ms |
| `list_search_element_select_categories` | Second search; brands (13), compared again in CARLOS. Never its `_right` form (fault below) | 6 to 116 ms |
| `fetch("interactions_byATC")` | Interactions | 3 to 9 ms |
| `get_inactive_date`, `getLastUpdateTime` | Still sold; data date | 2 to 4 ms |

None of the faults below blocks the start. A repair needs a DrugRef release and a new `debian/drugref.pin`.

| Fault | Where | Until then, in CARLOS |
| --- | --- | --- |
| Allergy names carry the strength of an unrelated product. "AMOXICILLIN 5MG" got its 5 mg from PRINIVIL. 5,836 of 14,187 names | `DR/ca/dpd/fetch/DPDImport.java:581-640` | Strip it when showing, storing and reading |
| 668 products on sale (APO-, NOVO-, MYLAN-) are left out. "apo-ramipril" answers "None found" | `DR/ca/dpd/TablesDao.java` | Ask the second search as well when the text names a maker or nothing is found |
| A generic is called inactive because of one old product. METFORMIN 500 mg tablet is marked so | `TablesDao:903-915` | Ignore the mark on generics; check the chosen DIN |
| Only 60 rows, no "there are more" | `TablesDao` | Say "first 60, type more letters" |
| The list of cancelled drugs is read once and never again | `TablesDao:99, 964-965` | As for the inactive mark |
| Search and `get_drug` read half-filled tables during the 15 to 60 minute update (code, not run) | `DR/util/RxUpdateDBWorker.java` | Trust such an answer only if the data date was the same before and after |
| A generic row cannot list its brands | `TablesDao:1453` | None |
| `list_search_element_select_categories_right` wants every word at the start of the name. A name of two words is never found: "ACETYLSALICYLIC ACID", "FOLIC ACID" (measured) | `TablesDao` | Use the form without `_right`. In legacy only the allergy search is hit, and only when a clinic sets `allergies.search_right_wildcard_only` (`RxSearchAllergy2Action:137-139`) |

## 7. How legacy calls the corrected rules

One new class in the legacy package, `SharedRxRules`, holds the only `SpringUtils` calls. It is deleted with legacy.

| Legacy method | Its new body | Stays the same for callers |
| --- | --- | --- |
| `RxDrugData.getAllergyWarnings` :925 (:887 and :916 pass on to it) | `AllergyCheckService` | Matches in the order given, the rest in `missing`, an exception when DrugRef fails |
| `RxInteractionWarningService.check` :195, called by `RxInteractionWarnings2Action` | `InteractionCheckService`, now given the DIN and every drug marked "compare" | The JSON and its states. One new list names current drugs not compared; the page needs one line for it. `too_many_codes` is never sent again |
| `Prescription.isCurrent` :1579, `Drug.isCurrent` :1311 | `MedicationStatus` | True or false |
| `RxPrescriptionData.getActivePrescriptionsByPatient` :609 (decision support) | The same filter through `MedicationStatus` | Type and order |
| `UniqueMedicationList.isActive` :116, `DhdrEmrMedicationLoader.current` :136, `RxUtil.activeMedicationEvent` :4712 | `MedicationStatus` | True or false |
| `LimitedUseLookup.getLUInfoForDin` :76, `DrugPriceLookup.getPriceInfoForDin` :100 | `FormularyService` | Types |
| `RenalDosingFactory.getDosingInformation` :62 | The approved kidney table | Type |
| `calcEndDate` :1625 | **Not changed.** Row 9 of section 8 already brings such drugs back into the checks | Everything |

Existing tests stay green, except where an approved answer changes.

**Do not carry over, delete:** each added drug starts two background checks (`RxSessionBean:273-274, 412-436`) whose answers no page shows. Their readers are
`RxSessionBean.getAllergyWarnings` (:498, tests only) and `getInteractions` (:562, only `InteractionDisplay.jsp`, which no page opens). With them go
`getPrescriptionsByPatientHideDeleted` (:595), `getCurrentATCCodesByPatient` (:624) and `getCurrentRegionalIdentifiersCodesByPatient` (:638).

## 8. One rule for "current drug"

`MedicationStatus` takes plain values, not an entity, and never asks a database. "Today" is passed in: the server's day in the clinic's time zone
(`CARLOS_TZ`, `debian/assets/bin/carlos-emr-tomcat:187-203`; [card-01](../defects/card-01.md) shows what a server on UTC does). The first row that fits wins.

| # | Row | Status | List as current? | Compare in checks? |
| --- | --- | --- | --- | --- |
| 1 | Archived for any reason: stopped, deleted, entered in error, re-prescribed | Stopped | No | No |
| 2 | Imported, the file said current | Current | Yes | Yes |
| 3 | Imported, historical | Ended | No | No |
| 4 | Imported, new, suspended or unknown | Unclear | No, dimmed, as today | Yes |
| 5 | Long term | Current | Yes | Yes |
| 6 | Start date in the future, end date empty or not passed | "Starts on ..." | Yes, with these words | Yes |
| 7 | End date empty | "No end date" | Yes, until stopped | Yes |
| 8 | End date today or later | Current, all day | Yes | Yes |
| 9 | No length and end date equal to start date (older rows), or the database's year 1 | "Length not recorded" | No, as today | Yes, when started in the last 12 months |
| 10 | End date passed | Ended | No, dimmed | No |

An unknown start date changes only the words. Hiding a drug from the chart summary never changes its status. On the test install 50 of 96 rows
have no length: 35 are archived, 9 are long term, and 6 are left for rows 8 and 9.

| Place | Decides today by | Change |
| --- | --- | --- |
| Both charts (`EctDisplayRx2Action:74-96, 229-231`, `MedicationBlockLoader:83-118`), lab graph and timeline (`labValuesGraph.jsp:255-268`, `chartDrugProfile.jsp:193-205`) | Unique list, not archived; ended ones dimmed | Status from the rule |
| Chart print (`CaseManagementPrintPdf:503`, `OscarChartPrinter:770`, `PdfRecordPrinter:564`), decision support (`DSDemographicAccess:331`), interaction check (`RxInteractionWarnings2Action:119`) | Not archived and `isCurrent` | Rule; the check uses "compare" |
| Flowsheet (`TemplateFlowSheetPage.jspf`), consultation text and REST (`RxInformation:49`, `ConsultationWebService`, `RxManagerImpl:197-198`) | `isCurrent` alone; a stopped drug stays for a day or longer | Rule |
| Consultation "Import" (`ConsultationClinicalData2Action:363`), one decision support test (`DSDemographicAccess:150-163`) | End date only; loses long-term drugs | Rule |
| Printed profile (`PrintDrugProfile2.jsp:205`), message attachment (`MsgPdfAttachmentResolver:172-176`), CAISI tab | Not archived, one row per product code (`DrugDaoImpl:373-405`) | Rule; ended drugs under their own heading |
| Forms: discharge summary (`FrmDischargeSummaryRecord:172`), BC passport (`formbchppg1.jsp:82-101`), medication history (`BpmhForm2Handler:517`); eForm tag `druglist` (`apconfig.xml:1473`) | Not archived; ended drugs listed | Rule |
| eForm tags `druglist_generic`, `druglist_line` (`apconfig.xml:1480-1499`), ACE/ARB report (`ClinicalReports.xml:89`) | End date in SQL; stopped drugs listed. The tags also keep a drug for a week after its end | The SQL twin. The extra week goes; say so in the release notes |
| eForm tags `current_rx`, `current_rx_lt` (`apconfig.xml:1441-1464`) | Nothing; stopped drugs listed | The SQL twin |
| Provincial medication history (`DhdrEmrMedicationLoader:136-143`), pregnancy page (`Pregnancy2Action:469`) | No end date counts as **current**, the opposite of `isCurrent` | Rule |
| REST list and summary (`RxManagerImpl:133`, `RxSummary:102`), BC dashboard (`release/DoBC_dashboard.sql:61-82`) | Three more mixtures | Rule, or the SQL twin |

**The SQL twin**, for readers that are plain SQL:
`archived=0 AND (cds_currentness='CURRENT' OR (cds_currentness IS NULL AND (long_term=1 OR end_date IS NULL OR end_date>=CURDATE())))`.
I compared both forms on all 3,888 combinations of the columns: no difference (measured). The build repeats this, so they cannot drift apart unseen.

**Order matters.** Row 7 is only safe after the readers use the rule. Today `isCurrent` answers "no" for an empty end date, and two pages fail
on it (`labValuesGraph.jsp:266`, `chartDrugProfile.jsp:203`). [data.md](data.md) 2.4 names four more files. Repeats force "Long Term" today, and that hides the fault.
Change these together.

## 9. End date, quantity, directions

**End date.** With a length: start date + length × (1 + repeats), rounded up, as today (`RxPrescriptionData:1635-1657`). When the prescriber gave a refill
length, the repeats use it. Without a length but with "Mitte 3 months": use that. Without either: **no end date**, never "ends today".
Units: day 1, week 7, month 30. Any other unit asks. "Long term" is chosen, never forced by repeats.

**Quantity.** First that applies: typed by the prescriber, calculated by the parser, the prescriber's own default, empty. Typed text is never
replaced without words. Empty stays empty, and never prints "Qty:0". Each number carries its source, so the card can say "calculated" or "your
default".

**Directions.** `DirectionsReadingService` wraps `SigParser.DEFAULT.parse(text, product)` and returns one record: read, please answer (with
question code), or could not read (with reason). Save refuses on the same record the card shows. Directions copied from an earlier prescription are not
read again on opening. PR #7327 must first take over the fixes of the release branch and learn "wk", "mos" and "yr".

## 10. The smaller rules

- **Same ingredient twice:** each new drug against drugs marked "compare" and the other drafts, by base name, whole body with whole body. The drug
  being renewed is left out. It is a note, never a stop.
- **Kidney:** by ingredient, not by product code. Today 31 of 63 metformin products and 2 of 8 spironolactone products get nothing (measured). There is always
  one line: advice, no entry, value missing, or outside the table. Weight and creatinine show their dates. The spironolactone row contradicts its own note,
  so the table waits for the pharmacist.
- **Limited use and price:** Ontario only. The date of the file is shown. Rows without a code are notes, not codes.
- **Search:** each answer carries the data date. If it changed before the prescriber picks a row, the page says "The drug list was renewed. Search again."
  Row numbers are rebuilt at each update.
- **No longer sold:** an unknown or empty DIN answers "active" today (measured). The rule asks for the product first.
- **Favourites:** the stored DIN is looked up again at each use.
- **A generic pick stores one brand's DIN** ([data.md](data.md) 2.2 asks when it may stay empty). The new checks do not need it. Three readers still do: limited
  use and price (`W/rx/LimitedUseCode.jsp:53`, `DrugPrice.jsp:57`) and legacy's allergy request, which sends only code and DIN
  (`RxShowAllergy2Action:257-258`). Keep storing it until these three can work with ingredients.

## 11. Slow, down, stored, tested

**Time limits.** 2 seconds to connect, 5 for the answer, with Apache HttpClient 5 (`docs/architecture/library-conventions.md:28`).

| Kept in Caffeine (bounded memory store) | Key | At most | For |
| --- | --- | --- | --- |
| Product | Data date + DIN or row number | 5,000 | 12 hours |
| Data date | One | 1 | 60 seconds |
| Formulary | File identity | 1 | Until a new file is loaded |

No patient data, no search text and no failure is stored. After an update, old entries are out of use within a minute.

| When | The page shows |
| --- | --- |
| Search fails | "Drug search is not available" with Retry. Favourites, renewals and typed drugs still work |
| A check fails or is slow | "Not checked" with the reason and Retry, on that card. Other checks still show. Allergies are still compared with stored ingredients |
| Update running | "Drug data is being renewed" |
| Data older than one year | The date. The shipped data is from 28 May 2020 (measured) |

**Self test.** On the first use of each day, kept 24 hours (5 minutes after a failure). On failure every check shows a banner, and the administration page
names the step.

| Question | Expected |
| --- | --- |
| DIN 00510645 | Two ingredients, J01EE01 |
| Warfarin (B01AA03) with ibuprofen (M01AE01) | At least moderate. It is moderate in the shipped list and major in the newer one |
| Warfarin with amiodarone (C01BD01) | Nothing means the shipped list, major means the newer one. Not a failure: it tells which list is loaded |
| NARDIL (N06AF03) with DEMEROL (N02AB02) | Major, from a class row. It is in both lists |
| Amoxicillin recorded, CLAVULIN DIN 02238829 | Match |

## 12. Services and records

| Service | Methods |
| --- | --- |
| `DrugReferenceService` | `productByDin(din)`, `productByRow(row, dataDate)`, `search(text)`, `brands(text)`, `interactions(codes)`, `inactiveSince(din)`, `dataDate()`; each returns `Answer<T>` |
| `DrugSearchService` | `drugs(text)`, `allergens(text)` |
| `DrugProductResolver` | `resolve(din, storedIngredients)` |
| `AllergenResolver`; `IngredientIndex` (the data file) | `resolve(recordedAllergy)`; `codes(baseName)`, `members(className)`, `covered(codes)` |
| `AllergyCheckService` | `check(drugs, allergies)` |
| `InteractionCheckService`; `InteractionLevelResolver` | `check(newDrugs, currentDrugs, level)`; `resolve(provider, patient)` |
| `DuplicateIngredientValidator` | `check(newDrugs, currentDrugs)` |
| `KidneyDoseService`; `CreatinineClearanceCalculator` | `advise(drug, patientValues)` |
| `PrescribingCheckService` | `check(patient, drafts)`: the one door for page and save |
| `FormularyService` | `entry(din)` |
| `DirectionsReadingService`; `DirectionSuggestionService` | `read(text, product)`; `suggest(patient, prescriber, product, text)` |
| `RxFavouriteService` | `list`, `add`, `edit`, `remove`, `copy` |
| `MedicationStatus`; `CurrentMedicationLoader` | `of(values, today)`; `load(patient)` |
| `SupplyEndDateCalculator`; `QuantityCalculator` | `endDate(supply)`; `quantity(reading, typed, ownDefault)` |
| `ClinicalCheckSelfTestService` | `today()` |

```java
record Answer<T>(State state, T value) {}            // FOUND, NOT_FOUND, UPDATING, UNAVAILABLE
record DrugProduct(String din, String brand, List<Ingredient> ingredients, Set<String> atcCodes, String form, boolean complete) {}
record Ingredient(String name, String baseName, String strength, String unit) {}
record AllergyCheckResult(State state, List<Match> matches, List<NotCompared> notCompared) {}
                                                     // CHECKED, NO_RIGHT, SWITCHED_OFF, NOTHING_RECORDED, NONE_KNOWN, UNAVAILABLE
record InteractionCheckResult(State state, int level, List<Warning> warnings, List<NotCompared> notCompared, int hidden, LocalDate dataDate) {}
                                                     // CHECKED, ONE_DRUG_ONLY, SWITCHED_OFF, UNAVAILABLE
record KidneyAdvice(State state, String text, Integer clearance, List<DatedValue> values, String source) {}
record PrescribingChecks(List<CardChecks> cards, LocalDate dataDate, SelfTestResult selfTest) {}
```

Each match, warning and "not compared" has a fixed key: kind, card, allergy or other drug, grade. The page sends back the keys it showed. So the save can tell
"seen" from "new or worse" ([data.md](data.md) 5.1).

## 13. Order of work

1. The four cuts of section 3. Nothing changes on screen.
2. `DrugReferenceService` and the self test.
3. `MedicationStatus`, the readers of section 8, then the empty end date.
4. The ingredient index and the allergy rule. Legacy switches over.
5. The interaction rule. Legacy switches over. From now on "Update Drugref" no longer costs allergy warnings. Try it on a test server first: it
   adds the products approved since 2020 and the newer list with its many major pairs.
6. Search, formulary, kidney, duplicates and favourites, with the new page.

Steps 1 to 5 help today's users and need no new page. A test repeats the replays of sections 4 and 5 on a frozen copy of the products on sale: every
combination product, and every pair that warns today. Another test compares the index with the list inside the pinned DrugRef.

## 14. Questions for the owner

| Question | Who | My proposal |
| --- | --- | --- |
| 16 of 30 dangerous pairs are in no list. May CARLOS carry a short list of its own, each row with a public source? | Owner, pharmacist | Yes, written as classes, before the new page becomes a clinic's default |
| The 14 groups of major class rows: keep, lower or strike out each | Pharmacist | Judge them before step 5 |
| How many moderate, class, and cream or eye drop warnings to show | Pharmacist | Major and moderate shown, minor folded |
| May a clinic switch the allergy check off? Today `rx.disable_allergy_warnings` does so for any value except "false" (`RxShowAllergy2Action:246`) | Owner | Only the exact word "true", and every card says so |
| Amoxicillin recorded, cloxacillin prescribed: warn? | Pharmacist | No, as today |
| Class lists: wrong entries, and 24 ATC codes that stand for more than two ingredients ("various") | Pharmacist | Strike out by hand, each with a reason |
| Compare a drug that was stopped in the last weeks (MAO inhibitors, fluoxetine)? | Pharmacist | No at first, as today |
| Rows 4, 7 and 9 of section 8 | Prescriber | As in the table |
| New kidney table with a source and a date | Pharmacist | Old table hidden in the new page until then |
| Move the parser in PR #7327 | Owner | Yes |
| The older class names and the names in the interaction list come from other bodies. May CARLOS keep them? | Owner | Check the terms first; otherwise use our own names |

## 15. Decided against

| Idea | Why not |
| --- | --- |
| Moving the legacy classes into the new module | They carry static state and swallowed errors. The rules are small once written down |
| Fixing the rules inside DrugRef first | It would tie every CARLOS repair to a second release |
| Keeping the class lists in DrugRef | An update deletes them |
| Asking DrugRef for the codes of each ingredient | It cannot name the codes that only the interaction list uses, so a file is needed anyway |
| Calling `get_allergy_warnings` as a second opinion | It compares codes, so it can say "clear" where the ingredient rule says "unknown" |
| Guessing spellings in typed allergies | A wrong guess looks like a check. The page offers "choose the drug" instead |
| A timer for the self test | A first-use check needs no extra thread and runs before the first prescription |
| Storing interaction answers | A call takes 3 to 9 ms |

## 16. What I did not check

A real "Update Drugref" run: the numbers for the newer list use the products of 2020. For 93 ingredients the newer list has rows only under
another code than those products carry (gabapentin, leflunomide, many cancer drugs). An update may repair some; matching by name covers them either way. The parser: I read it, I did not run it. Load with many users. The terms of use of the class names, the kidney table and the Ontario
file. Three of the review reports (kept with the private evidence): searched, not read in full. Whether real clinics hold rows without an end date: count them on a copy first. The word
lists (salts, aliases, local or whole body) and the 30 pairs are mine and need a pharmacist. No build and no product test was run. All work files are kept
with the private evidence.
