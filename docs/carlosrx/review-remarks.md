# CARLOS Rx: review findings

Part of the original [CARLOS Rx proposal](README.md), 23 December 2026. Two reviewers (separate passes of the AI assistant, [not people](README.md#what-was-done-and-what-was-not)) read the plan, the pictures and the mockup against the design reports: one for agreement and omissions, one from the point of view of a busy clinician. They left 75 remarks. A third checked every number of the plan against its source. What was wrong or missing in the text is corrected in the [plan](plan.md). What is left is here.

## Changes made to the preview

The table records the original findings. All twelve changes are in the [interactive preview](mockup/README.md) and covered by its behaviour checks. The original comparison pictures in the plan predate these corrections.

| Where | Original preview | The plan | Change |
| --- | --- | --- | --- |
| Scene "May only read", Reprint list and print view | A helper can print a prescription that was never printed or faxed | A first print needs the right to prescribe | No Print button there, and the words "This prescription was never printed or faxed. Only a person who may prescribe can do that." |
| Print view | "My stamp" is chosen for an Ontario clinic, and the paper has no date of birth | In Ontario the prescriber signs on the screen, and the date of birth prints (decisions 11 and 12 of the [plan](plan.md#before-carlos-rx-is-offered)) | Choose "Sign on the screen", print the date of birth, and tick "Show Patient DOB on Rx" in Preferences |
| "More" on a card | Start Date and Dispense Interval stand under "Kept in the chart, not printed" | A Start Date prints when it is different. British Columbia asks for the interval between refills | Move both to "Printed for the pharmacy"; under Start Date "Prints only when it is not the day of writing". |
| Renewal rows and the sentence for screen readers | "No warnings found", "No interaction found." | Never "no interaction", only "none listed" | "No allergy match, no interaction listed"; "No interaction listed." In `rx-mockup.js`, parts `card` and `draw`. The cards already say "none listed" |
| Kidney result on a renewal row | "Kidney: Clcr 45: give 25% of dose", without the age of the table. A card already says "Dose table from 2006" | Say beside each result that it is from 2006 | Add "(table from 2006)" to the label, function `rnHtml` in part `card` |
| Discontinue | Typing "En" for "Entered in Error" picks "New scientific evidence", because the panel is drawn again while someone types | A wrong reason must not be easy | Do not draw the panel again while someone types in a list |
| Reprint of a stopped drug | Asks "Print it anyway" and says in green "Sent to the printer" at the same time, although nothing was printed | Every result on the screen is true | "Last printed on ..." until a new copy was printed |
| A tick on ReRx | While the mockup's own buttons stand above the page, the bar with "Stage Medication" is below the visible part. With `bare=1` it is in view | Every action has a visible result | Goes away with the repair in the next row |
| Buttons of the mockup itself | They fill 306 of 768 pixels on a laptop and the whole first screen on a phone | | One closed menu, "Show a scene"; "May only read" and "A copy by a helper" in a group "Who may do what" |
| "Not known if saved" | The person is told to check the drug profile, and has two buttons | The page asks the server what became of the save. Save stays off until that is clear | Show that the page is asking, then the answer: saved, or not saved |
| "Fax again" after the pharmacy was changed | Asks only "This was already faxed at 10:44. The pharmacy may dispense it twice." | The page says so when the fax goes to another pharmacy than before | Add "The first fax went to FAKE-Corner Pharmacy. This one goes to FAKE-Harbour Pharmacy." |
| "Print" above the list, with a tick on ReRx | The paper lists only the ticked drugs under "Takes now". Only the panel beside it says so | The paper itself says that it is a selection (draft [list-26](defects/list-26.md)) | Print "Selected drugs only: 1 of 8" on the paper, part `print` |

## Pictures to take again

- "Print and fax": today's picture shows one drug with Fax off, the proposed one two drugs with Fax on. Use the same situation on both sides, and a drawn FAKE signature today.
- "The other fields" compares amoxicillin with ciprofloxacin, "Discontinue" compares Ventolin with ramipril. Use the same drug on both sides.
- Today's Reprint list shows nine of its ten drugs under one test date.
- Three pictures have a grey bar over demo data. Taken again with FAKE pharmacies and a health number that fails the check digit, they need none.
- The proposed pictures of the card and of the other fields are older than the mockup. They say "Not in the dose table", the mockup now says "Not in the dose table from 2006".
- How to take the proposed pictures: run `shoot.js` at 1366x768, scale the picture to 1400 pixels wide, cut it to the part that matters, and save it as WebP under the same name. The proposed chart is not a scene of the mockup. Its source and the exact cuts of all pictures are with the private evidence.

## Smaller questions

- "Entered in Error" is one of 16 reasons in one alphabetical list. Should it stand apart?
- Two counts stand for nearly one thing. 126 of 316 (drugdata-01, by class entry) are penicillins and tetracyclines with the birth control pill. 189 of 498 ([design/engine.md](design/engine.md), by new major pair) are penicillins only; with tetracyclines it is 210. The plan says "more than a third". Use one count everywhere.
- The tables of [features.md](features.md) and the lists in the plan were compared once. Compare them again after any change.
- The plan says how many products the shipped interaction list does not know. With the newer list, which comes with the data update, it is still 3,636 of 11,108 ([design/engine.md](design/engine.md)).
- Prices and Limited Use codes are Ontario's, like ODB Formulary and EAP, and should show only there. The plan does not say so yet.
- Decision 3 of the plan: before the package checks can be required, their workflow needs a small change ([design/tests.md](design/tests.md), section 8).

## Not finished

- Six readers tried to disprove the [ticket drafts](defects/README.md) and corrected the texts. A seventh compared the drafts with each other and wrote the eight later ones. They had not finished when the work was paused. Two pairs may belong together: card-06 with output-22, and card-04 with rest-03.
