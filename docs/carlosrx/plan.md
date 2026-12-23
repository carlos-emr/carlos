# CARLOS Rx: findings and proposal

> **Paused on 23 December 2026.** This is a proposal. No CARLOS code has changed, and nothing here is approved except the points in [decisions.md](decisions.md). See the [overview](README.md) for what is stored where and how to resume.
>
> Every patient and person in the pictures is FAKE. Health numbers and pharmacies that come from the CARLOS demo data are covered.

## In short

Today's Rx page does its job, but it hides things a prescriber needs to see. A severe allergy looks the same as a mild one. An empty space can mean "checked, nothing found" or "never checked". Entries can disappear when the page reloads.

The plan proposes two things, in this order.

1. **Repair the faults that can harm a patient or put a wrong entry in the record**, on today's page. Small pull requests, each with a test that fails before the change. 128 faults have a [ticket draft](defects/README.md): 4 critical, 28 high, 70 medium and 26 low. None is filed yet.
2. **Build CARLOS Rx, a separate module beside today's Rx.** It looks familiar, but its code, addresses, pages and scripts are its own. In the first release it is switched off. A later release lets each prescriber choose it. After a pilot it becomes the default, and in the end today's Rx is removed. A clinic can hold it back until then.

**What is needed from the owner first:** whether the look is right, whether the repairs may go first, and the answers under ["Before the repairs"](#before-the-repairs). One pharmacist and one prescriber must be named who can approve the clinical rules. The other decisions can wait until the new page is built. Later the work needs ten to twelve prescribers who try it, and two clinics for a pilot.

| Today | Proposed |
| --- | --- |
| ![Today's Rx page for a FAKE patient. The allergies are three names without reaction or severity. The drug list has thirteen columns.](img/main-today.webp) | ![The proposed page for the same patient, in the same order. Each allergy shows its reaction and severity, and the penicillin allergy is marked Severe. Weight and kidney function stand in the bar at the top.](img/main-proposed.webp) |

The [working mockup](mockup/README.md) can be typed in: add drugs, renew, stop and print. It holds one FAKE patient and saves nothing.

## What was found

The Rx code was read, and every Rx screen was used on a CARLOS 2026.08 installed from its own packages. Every kind of control on 22 screens and parts of screens was listed, 1,063 entries in all. These faults are the gravest. Each one was made to happen on the running system.

**An allergy is missed.** This FAKE patient has an amoxicillin allergy on file. Clavulin contains amoxicillin, and the card even lists it as an ingredient. No warning appears.

![Today's card for Clavulin 500 for a patient with a recorded amoxicillin allergy. The card lists amoxicillin as an ingredient and shows no warning.](img/clavulin-today.webp)

In the shipped drug data, the default allergy search offers an ingredient of a combination product on sale in 1,983 cases. In 1,930 of them the card stays silent.

**A major interaction is missed.** Nardil with Demerol shows nothing, although the drug data grades it major. None of the 49 major entries that are written for a class of drugs can ever show. The list is also small: it has no entry for almost nine of ten products on sale, and Rx does not say so.

**A drug prints without its name.** The Search window can lead into an older prescribing screen, which never checks interactions. Saving there also saves what is still open on the main page. That drug is stored and printed with its directions but without its name.

<img src="img/noname-today.webp" width="420" alt="A prescription printed after using the older screen. The second drug has directions, take one capsule daily for 30 days, but no name. The health number is covered.">

**The signature hides the repeats** of the last drug on a signed PDF, or the end of the note when there is one.

<img src="img/signature-today.webp" width="420" alt="A signed prescription PDF from the current page. The last line begins with Qty:30 Rep. The rest, the number of repeats, is hidden under the signature. The health number is covered.">

**A drug without a length ends the day it starts.** From the next day, unless Long Term is on, new drugs are no longer compared with it.

**Discontinue opens on "Adverse reaction"** and keeps the last drug's comment. One quick click records a reaction that never happened.

The rest is in [Repair first](#repair-first) and in the [list of known faults](defects/README.md).

**What is solid stays.** The server keeps patients apart, refuses an outdated draft and saves once when someone clicks twice. CARLOS Rx keeps these rules and their tests.

## The new page

### Main page

This is the picture at the top. Same order, same words, same views. Allergies show the reaction and how severe it was, the worst first. Weight and kidney function stand in the bar at the top. Columns that are rarely used open with "All columns".

### Finding a drug

| Today | Proposed |
| --- | --- |
| ![Today's drug search for amox: a long list of underlined names that runs off the page.](img/search-today.webp) | ![The proposed search for amox: sixteen choices grouped by drug, strength and form, with the patient's page still visible behind.](img/search-proposed.webp) |

Today "amox" gives 47 rows, and products that are no longer sold look like the others. The new list groups by drug, strength and form. What this patient already takes comes first, then the prescriber's favourites. It says when it shows everything. Products no longer sold are one tick away.

### Writing a prescription

| Today | Proposed |
| --- | --- |
| ![Today's card for ciprofloxacin, with a yellow line for the latex allergy, coloured labels for interactions and a kidney dose table.](img/card-today.webp) | ![The proposed card for ciprofloxacin. It names the warfarin interaction and its effect, the kidney result, and says that no allergy matched. Under the directions it shows how they were read, the quantity, the end date and the price.](img/card-proposed.webp) |

Directions are typed as they are now. The card then says in words how it read them, where the quantity came from and when the supply ends. It also says what each check found, so nobody has to interpret an empty space.

### A severe allergy

| Today | Proposed |
| --- | --- |
| ![Today's card for amoxicillin with a recorded severe penicillin allergy: one thin red line without the severity.](img/allergy-today.webp) | ![The proposed card for amoxicillin: a red bar names the allergy, the reaction and Severe, and asks for a reason or to remove the drug.](img/allergy-proposed.webp) |

Today the warning is one thin red line without the severity, and Save goes through. The new card names the allergy, the reaction and the severity, and asks for a short reason before it can be saved.

### The other fields

| Today | Proposed |
| --- | --- |
| ![Today's card after pressing more: a long column of fields.](img/more-today.webp) | ![The proposed card with all fields open, in three groups: how the directions were read, printed for the pharmacy, and kept in the chart.](img/more-proposed.webp) |

Every field on today's card is still there, except the list of code systems with its single entry. They stand in three groups: how the directions were read, what prints for the pharmacy, and what stays in the chart.

### Renewing long-term medications

| Today | Proposed |
| --- | --- |
| ![Today's page after Represcribe Long Term Meds, scrolled to the end. The Save buttons are below the last card.](img/renew-today.webp) | ![The proposed page: six renewals in one row each, with the checks beside them and Save at the top and at the end.](img/renew-proposed.webp) |

Six renewals take one row each, and Save stays at the top. Today Save is more than two screens down. The new page also says which fields came from the last prescription and which did not. For a product that is no longer sold, it offers one that is.

### Discontinue

| Today | Proposed |
| --- | --- |
| ![Today's Discontinue box over the page. It opens with Adverse reaction already chosen.](img/stop-today.webp) | ![The proposed Discontinue panel at the side. The reason is empty until someone chooses one.](img/stop-proposed.webp) |

No reason is chosen in advance, and nothing is carried over from the last drug. After "Entered in Error" the page says what it means: the drug leaves every list and no longer counts as something the patient took.

### Print and fax

| Today | Proposed |
| --- | --- |
| ![Today's print window. The preview is at the left and part of the message at the right is cut off.](img/print-today.webp) | ![The proposed print view: the page as it will print at the left; signature, Print, Fax and the pharmacy at the right.](img/print-proposed.webp) |

One preview with Print, Fax and one tick box for the encounter note. Paper and fax show the same page. The fax adds a line about confidentiality. If Fax is off, the page gives the true reason. Today it can give a wrong one: in this picture it says that the pharmacy has no fax number, and the number stands beside it. In truth the clinic has no fax account. If a fax is refused or fails, the reason stays on the screen.

The proposed picture shows two older choices. With the recommendations below, the date of birth is printed, and in Ontario "My stamp" is off at first.

### Reprint

| Today | Proposed |
| --- | --- |
| ![Today's Reprint list: names and dates. Each name is a link that opens a new print.](img/reprint-today.webp) | ![The proposed Reprint list: each earlier prescription says whether it was printed, faxed, failed or stopped, with View, Reprint and Fax again.](img/reprint-proposed.webp) |

Each prescription written in CARLOS Rx says whether it was printed, faxed, failed or stopped. For one saved on today's page CARLOS cannot know whether it was printed. It treats it as given out and marks every copy as a copy. Looking at one is separate from printing it.

### Allergies

| Today | Proposed |
| --- | --- |
| ![Today's allergy page, which replaces the Rx page.](img/allergies-today.webp) | ![The proposed allergy panel beside the Rx page, with severity, reaction and what each entry is compared with.](img/allergies-proposed.webp) |

Allergies open beside the prescription, so nothing that was typed is lost. Before one is added, the page says what it will be compared with.

### Pharmacy

| Today | Proposed |
| --- | --- |
| ![Today's pharmacy page, a separate page with the clinic's whole list. Seven rows of the demo data are covered.](img/pharmacy-today.webp) | ![The proposed pharmacy panel beside the Rx page. The patient's own pharmacies come first.](img/pharmacy-proposed.webp) |

The patient's own pharmacies come first, then the clinic's list.

### From the new chart

| Today | Proposed |
| --- | --- |
| ![The new chart today. The severe penicillin allergy looks like the others, and there is no way into Rx.](img/chart-today.webp) | ![The new chart with an Rx button at the top and links in the Allergies and Medications boxes. The severe allergy is first and red.](img/chart-proposed.webp) |

The Medications and Allergies boxes get a way into Rx, and a severe allergy looks severe. Both charts update after a save, a stop or a new allergy.

### When something goes wrong

![The proposed page while the drug database does not answer. A red notice says what still works, and every card says Not checked.](img/down-proposed.webp)

If a check cannot run, the card says so in place of the result. If another window changed the draft, the page says so, and Save is off until the prescriber chooses. If the answer to a save is lost, the page says that it does not know. It asks the server what became of the save, and Save stays off until that is clear.

### Turning it on

<img src="img/pref-proposed.webp" width="560" alt="The choice in Preferences: the clinic's choice, CARLOS Rx or legacy Rx.">

A choice in Preferences: what the clinic chose, CARLOS Rx, or legacy Rx. An administrator sets the clinic's choice in Administration, as for the new chart. Both pages link to each other.

Turning it off is also the emergency stop. Pages that are still open then refuse to save, say why, and keep what was typed. The repairs of today's page stay, whatever the setting. If one of them goes wrong, it is taken back with a new release.

## What stays where people expect it

- The drug name box, Search, CustomDrug, Note, Reset, Save And Print and Save, in that order.
- Typing directions the way they are typed now, with the same abbreviations.
- Favourites on the left, one click to add.
- The drug list with Current, All, Active, Expired, Longterm/Acute and Longterm/Acute/Inactive/External. "Current" keeps its wide meaning: everything that was not stopped or deleted.
- ReRx, Del, Discon and the long-term switch on every row.
- Print, Reprint, Represcribe Long Term Meds and Timeline Drug Profile above the list, and in Ontario also ODB Formulary and EAP.
- The colours of the interaction levels.
- The ways in. Every place that opens Rx today still does. Each patient has a window of their own, so Rx no longer replaces another patient's open chart.
- For what did move, the page has a list, "What moved?", with each old name and its new place.

## Who may do what

The owner asked that Reprint and Fax again work without the right to prescribe, for now. It comes with CARLOS Rx. On today's page, Reprint and Fax still need the right to prescribe. If it is wanted there too, it is one more small repair.

| | May prescribe | May open Rx, but not prescribe |
| --- | --- | --- |
| See the drug list and earlier prescriptions | Yes | Yes |
| **Reprint** one that was printed or faxed before | Yes | **Yes** |
| **Fax again** one that was faxed before | With the fax right | **With the fax right** |
| First print of a prescription | Yes | No |
| First fax of a prescription | With the fax right | No |
| Write, renew, stop, delete, sign, change the pharmacy | Yes | No |

![The print view for a person who may not prescribe. Print again and Fax again are available. The paper keeps the prescriber's signature and date, and says that FAKE-Nurse Kim made the copy.](img/helper-proposed.webp)

A copy keeps the prescriber's signature and the original date, and never signs again. The paper and the log name the person who made it. A prescription nobody signed prints with an empty line and cannot be faxed by a helper. If a drug on it was stopped since, the page says so and asks before it prints. If it was faxed already, the page asks before it faxes again. If the fax would go to another pharmacy than before, the page says so.

As shipped, only doctors, locums and psychiatrists can open Rx, and of these only doctors may fax. For this to be of use, a clinic first gives its nurses or reception the right to read prescriptions, and the fax right if they are to fax. The rule stands in one place, so it is easy to narrow later.

## Hidden, stale and dead parts

Each of 439 features has one outcome. The [full table](features.md) lists them all with the reason.

**Useful but hard to find today. They come forward.**

| Today | In CARLOS Rx |
| --- | --- |
| "F" on the card | "Add to Favourites", and it no longer clears the page |
| The red "*" and the "?" beside the directions | "Previous directions" |
| The reaction only under the mouse, the severity not at all | Both shown, worst first |
| The effect and evidence of an interaction, only under the mouse | Written on the card |
| The "Diseases" list, finished but switched off by a wrong rights name | "Disease Registry" at the left |
| The red "*" beside the views | "Change this view", in words |
| The patient's own interaction level, set on the master record | Shown in Rx when it hides something |
| How a taper, an eye drop or a daily limit was read | One "Read as" line |
| "Info" about a drug, only in the Search window, the print window and the details of a saved drug | "Info" on each card |

**Dead today. They can go.**

| What | Why |
| --- | --- |
| The Brand, Ingredient and Natural search buttons | Switched off, or never return anything |
| "OMD Lookup" | It can only produce an error |
| "Save Changes" and "Prior Rx Protocol" on the card | Never shown, or switched off |
| "Dx Quick List" | An empty box |
| "Complete Med Rec" | One hospital's old feature with no way to open it |
| The older interaction page | Nothing opens it |
| Settings nobody uses: watermark, chart number, the old interaction check by drug number, and seven clinic preferences | They change nothing |
| Hidden forms, unused functions and unused drug lookups on every card | No screen uses them |

**Used today, but not carried over.** Each has a better place: the older prescribing screen, the second "Add to Favorites", the up and down arrows (sort by a heading instead) and the choice of code system with its single entry. They stay on today's page until it is removed, except the older prescribing screen: repair 3 closes every way into it.

**One click deeper:** dispense interval, last refill, protocol, treatment type, status, compliance, past medication, outside provider, favourite groups and copying favourites from a colleague.

**To ask clinics first.** Does anyone still use the pickup date and time, the default directions, the "reload the opener" setting, a hidden setting that shows only the most severe allergy match, or old Rx addresses in the forms of a migrated clinic? The full table marks 16 parts like this. Nothing changes there until someone answers.

Nothing stored is deleted. No table and no column goes.

**Ideas from elsewhere.** Public help pages and screen pictures of other prescribing systems were read for ideas, as the owner asked. Nothing was copied. They support these choices: keep the order of the page, write the reaction beside the allergy, show how old a weight is, say which drugs a check could not cover, show when and why a drug was stopped, and show how many drugs each view holds.

## CARLOS Rx as a separate module

| The owner asked for | How it is built | What proves it |
| --- | --- | --- |
| Fully separate from legacy Rx | Its own package `carlosrx`, addresses under `/carlosrx/`, pages, scripts, styles and drafts. It shares the stored records and the services that all of CARLOS uses. Legacy may call new code, never the other way round | A test reads every file of the module and fails on one legacy name |
| Proper MVC, modern Spring, Struts and HTML | One small action for each of 38 addresses. It checks the right, reads the request and calls a service. The rules live in services that know nothing about web pages. Thin actions also make the planned move away from Struts (#7289) a small step | The project's own MVC standard, and tests of the rules without a browser |
| Scripts moved out and hashed for CSP | No script and no style inside a page. About 14 small script files, no jQuery. The page's policy lists the hash of each file and lets nothing else run | One list of scripts, compared with the packaged files. A browser check fails on any refused script. The policy was tried on the real new chart page |
| The project's Bootstrap and icons | Bootstrap 5.3.8 and Font Awesome 6.7.2 as CARLOS ships them | Panels, dialogs, menus and icons work under the strict policy. Tooltips and pop-up bubbles do not, and the page uses none |
| AGPL where the licence allows, else GPL 3 | See [Licence](#licence) | A test reads the licence line of every file |

**The same records.** A prescription saved on one page shows on the other. Unsaved entries stay on the page where they were typed. The link between the two pages says so before anyone switches. If the same new drug is written on both pages, today's page does not notice. CARLOS Rx looks at the list again before it saves.

**The same rules.** Each corrected safety rule is written once, in the new code, and today's page calls it. Both pages find the same allergies and interactions. CARLOS Rx also asks for a reason before it saves over a severe allergy or a major interaction. Today's page shows the warning and still saves.

**One document.** The server makes one PDF for the screen, the paper and the fax. It reads the finished PDF back and refuses a page where a line is missing, cut off or covered. If it refuses, the prescription is still saved, the page names the line, and today's page can print it as long as it exists.

**One new table** keeps what has no place today: the reason given against a warning, what could not be checked, and where a quantity came from.

The details are in the design reports: [data](design/data.md), [rules](design/engine.md), [web layer](design/web.md), [paper and fax](design/paper.md), [replacing legacy](design/exit.md) and [tests](design/tests.md).

## Repair first

Each row is one small pull request to `release/2026.08`. Four of the linked drafts are for the drug service, which has its own repository, `carlos-emr/drugref2026`: allergy-03, drugdata-01, drugdata-09 and drugdata-12. They help everyone at once, including people who never switch. The order is by risk to a patient, with one exception: the rule of repair 6 goes in before repair 4, because every list must first be able to show a drug that has no end date. Each draft names the test that must exist.

| # | What goes wrong today | Repair | Drafts |
| --- | --- | --- | --- |
| 1 | **Allergy warnings are missing** for combination products, for one of the two entries called SULFONAMIDES, and for every entry picked under "Ingredient". Latex or "No Known Drug Allergies" says "Not checked" on every card. | Compare every recorded allergy with every ingredient, in both directions. Show the reaction and severity. Say "Not checked" only when a drug allergy could not be compared, and why. | [allergy-01](defects/allergy-01.md), [allergy-02](defects/allergy-02.md), [allergy-03](defects/allergy-03.md), [allergy-05](defects/allergy-05.md), [allergy-06](defects/allergy-06.md), [allergy-07](defects/allergy-07.md), [allergy-08](defects/allergy-08.md), [allergy-10](defects/allergy-10.md), [allergy-11](defects/allergy-11.md) |
| 2 | **Interactions are missing** for entries written for a class of drugs. Current drugs without a code are skipped, the level "None" switches checks off, and Save does not wait for a check. None of this is said. | Match the class entries, once a pharmacist has looked at them. Say which drugs could not be checked, and when checks are off or still running. | [drugdata-01](defects/drugdata-01.md), [drugdata-04](defects/drugdata-04.md), [drugdata-05](defects/drugdata-05.md), [drugdata-06](defects/drugdata-06.md) |
| 3 | **The older prescribing screen** stores and prints drugs without a name and never checks interactions. After it has saved, Save on the main page says "NOT saved". | Close every way into it. Its address opens the main page. | [drugdata-02](defects/drugdata-02.md), [drugdata-03](defects/drugdata-03.md) |
| 4 | **Wrong end dates.** No length: the drug ends the day it starts. "weeks" in the unit box counts as zero days. A repeat switches Long Term to Yes. | No length means no end date, and the drug stays in the checks. The unit comes from a list. Repeats leave Long Term alone. | [card-02](defects/card-02.md), [card-03](defects/card-03.md), [card-17](defects/card-17.md) |
| 5 | **Directions and quantity.** The question about unclear directions is gone after a reload, and the save goes through without a dose. "x 2 wks" is not read, and the old quantity stays. A new frequency on the line below the directions changes the record, but not the paper. | The server keeps the question and refuses the save itself. The reader learns the missing words. A quantity that no longer fits is marked. The record and the paper always say the same. After #7327. | [card-08](defects/card-08.md), [card-10](defects/card-10.md), [card-11](defects/card-11.md), [card-12](defects/card-12.md) |
| 6 | **Stopped and changed drugs.** Discontinue starts on "Adverse reaction" and keeps the last drug's text. A drug that was stopped because of a reaction comes back through ReRx, a favourite or another maker's product without a question. A new card is filled in from an old prescription, even from a deleted one. Consultations and flowsheets list a changed dose for about a day. | Start empty for each drug. Ask each time a stopped drug comes back, and say why it was stopped. Never fill in a card from a deleted entry. One rule decides what a current drug is, and every list, chart, form and export asks it. | [drugdata-07](defects/drugdata-07.md), [list-01](defects/list-01.md), [list-03](defects/list-03.md), [list-08](defects/list-08.md), [card-07](defects/card-07.md), [list-09](defects/list-09.md), [list-24](defects/list-24.md), [list-25](defects/list-25.md) |
| 7 | **Work is lost or blocked.** "F", Del, a reload and the arrows clear entries. A hidden second card stops every save (#6915). Nothing says that a prescription was saved. Opening Rx from the schedule's search box replaces the open chart of another patient. | Keep entries as they are typed. Add a drug once. Say what was saved, and when. Each patient has a window of their own. | [card-04](defects/card-04.md), [list-21](defects/list-21.md), [card-14](defects/card-14.md), [output-07](defects/output-07.md), [rest-03](defects/rest-03.md) |
| 8 | **Evening saves are refused** when the server runs on UTC, in British Columbia from 5 pm. The page fills in tomorrow's date and then calls it a date in the future. | Take the day from the clinic's own time zone, in both places. If the computer and the server disagree about the day, nothing is saved and the page says why. A new install asks for the zone. A clinic that already runs on UTC keeps it after the upgrade, and its administrator gets a warning. | [card-01](defects/card-01.md) |
| 9 | **The printed page.** The signature covers the repeats. Every prescriber is "Dr." On the PDF of a reprint, "Reprint by" names the prescriber instead of the person who made the copy (#7309). Paper and fax can carry different dates. A renewal can print an old refill line. After the long-term switch, a reprint lists the same drug twice. On half letter a second sheet can have the signature but no patient. | Give the signature its own space. Print the recorded prescriber, the person who really made a copy, and the date the prescription was written. List each drug once. Put patient and prescriber on every sheet. Print "No substitution", the words that Ontario's law names. | [output-01](defects/output-01.md), [output-02](defects/output-02.md), [output-03](defects/output-03.md), [output-04](defects/output-04.md), [output-05](defects/output-05.md), [output-06](defects/output-06.md), [output-18](defects/output-18.md), [output-21](defects/output-21.md), [output-22](defects/output-22.md), [output-23](defects/output-23.md), [output-15](defects/output-15.md) |
| 10 | **"Print & Add to encounter note"** can leave an open chart unable to save its note. After a cancelled print the chart says that it was printed. | Never change a note that is open elsewhere. Write to the chart only what happened. | [output-13](defects/output-13.md), [output-14](defects/output-14.md) |
| 11 | **Fax messages.** The reason for a refused fax disappears. The chart says "faxed" when it is only queued, and a failure does not reach the prescriber. | Keep the reason on the screen. Say "queued", then the result. | [output-08](defects/output-08.md), [output-09](defects/output-09.md), [output-10](defects/output-10.md), [output-11](defects/output-11.md), [output-12](defects/output-12.md) |
| 12 | **The charts stay out of date** after a save, a stop or a new allergy. The new chart shows a severe allergy like a mild one and has no way into Rx. | Tell both charts after every change. Add the way in, and show the severity. | [list-06](defects/list-06.md), [allergy-09](defects/allergy-09.md), [list-07](defects/list-07.md) |
| 13 | **Two shipped roles**, locum and psychiatrist, may prescribe but see no allergies and get only a general notice. | Give both roles the right to read allergies. Say so on the page when someone lacks it. | [allergy-04](defects/allergy-04.md) |
| 14 | **Favourites and preferences store wrong values.** Editing a favourite without a frequency stores "OD". A new dose in a favourite changes neither its printed directions nor its quantity. Saving Preferences once turns the default quantity from 30 into 0. Two prescribers can get each other's default. "F" can turn a generic into a brand. | Leave empty values empty. Do not save a favourite whose dose, directions and quantity disagree. Read the preference of the person who prescribes. Store what stood on the card. | [rest-01](defects/rest-01.md), [rest-02](defects/rest-02.md), [rest-05](defects/rest-05.md), [card-05](defects/card-05.md), [rest-04](defects/rest-04.md) |
| 15 | **The drug list.** Headings sit over the wrong columns. Saving one view preference removes every view link. The printed profile can leave out a second dose of the same drug. A diabetes diagnosis from the registry can be offered and saved as "SMALLPOX". | Correct each one. | [list-02](defects/list-02.md), [list-10](defects/list-10.md), [list-26](defects/list-26.md), [list-29](defects/list-29.md), [list-27](defects/list-27.md) |
| 16 | **Drug search and data.** The name box never offers names that start with APO-, NOVO- or MYLAN-. Products no longer sold are not marked in the search list. The data is from May 2020, and the page hides the year. | Find them, mark them, and show the full date with a notice when the data is old. | [drugdata-08](defects/drugdata-08.md), [drugdata-09](defects/drugdata-09.md), [drugdata-10](defects/drugdata-10.md), [drugdata-11](defects/drugdata-11.md), [drugdata-12](defects/drugdata-12.md), [drugdata-13](defects/drugdata-13.md), [drugdata-14](defects/drugdata-14.md), [drugdata-15](defects/drugdata-15.md), [drugdata-16](defects/drugdata-16.md) |

44 more faults, graded medium or low, have a draft but no repair of their own. CARLOS Rx leaves them behind, and anyone may pick one up before that. 4 drafts are about parts outside Rx, and 3 need a pharmacist first. All are in the [list](defects/README.md).

### What the interaction check cannot do

**The shipped interaction list is small and old.** It has no entry at all for 9,836 of the 11,108 products on sale. After repair 2 it is still about 8,480. Sertraline, atorvastatin, ramipril, metformin and apixaban are among them. Today's page does not say so. The new card says "not checked".

**No list is complete.** 30 well-known dangerous pairs were looked up; the choice of the pairs is the author's. Today 5 of them show. After repair 2 it is 6. With the newer list, which comes with the data update, it is 14. The other 16 are in neither list, for example nitroglycerin with sildenafil. So the page must never say "no interaction", only "none listed". A pharmacist could add a short list of our own.

**Repair 2 changes today's page for everyone.** 516 pairs of drugs will show a major warning, instead of 18. 2,486 will show a moderate one, instead of 220. Many cards will say that the drug could not be checked. The 49 major class entries fall into 14 groups, and some look outdated. More than a third of the new major pairs are a penicillin or a tetracycline with the birth control pill. A pharmacist goes through the 14 groups before this repair is released.

**One gap stays after repair 1.** An allergy recorded as "amoxicillin" will not warn for penicillin V or cloxacillin. Only an entry for the whole class, PENICILLINS, does. Today's page does the same. A pharmacist decides whether that is right.

**What neither page checks.** Pregnancy, breastfeeding, children's doses and maximum doses. CARLOS has no data for this, and it is not part of this plan.

### Do not update the drug data before repairs 1 and 2

An administrator can do it today, with "Update Drugref" in Administration. In a simulation on the shipped data this silently switched off 738 of 2,036 class allergy warnings. For example, a recorded allergy to opiate agonists no longer warned for tramadol. Clinics should be told to wait. Where it was done already, repair 1 is meant to bring these warnings back.

### What people will notice on today's page

The repairs change what people are used to. Each release note must say so.

- More allergy warnings, mainly for combination products.
- More interaction warnings, and many cards that say interactions were not checked.
- Latex and other allergies that are not drugs no longer stand on every card. They stay in the allergy list.
- A drug without a length counts as current until someone stops it: in both charts, in forms and in the checks. A clinic's own report that asks for an end date after today does not find it.
- Discontinue asks for a reason every time.
- Repeats no longer switch Long Term on.
- Save refuses unclear directions until someone answers the question.
- The paper carries the day the prescription was written.
- "Dr." no longer stands before every name. No screen records a title today, so a way to enter one must come first, or a physician's paper loses "Dr." without a word.
- The Search window always returns to the main page.
- Forms and letters that list medications no longer list stopped or finished drugs. Some form fields kept a drug for a week after its end. That week is gone.
- Locums and psychiatrists see allergies, also in clinics that are already installed.
- A clinic that switched the allergy check off with a word other than "true" gets it back.
- A default quantity that had turned into 0 is 30 again.

Drugs saved earlier without a length keep their old end date. The list marks them "length not recorded", and new drugs are still compared with them for twelve months.

### What is already wrong in the record stays

The repairs stop new faults. They do not correct old entries. A drug that was stopped with a reason nobody chose stays marked "Adverse reaction", and nobody can tell it from a real one. CARLOS Rx will ask about it each time the drug is written again. Favourites with a wrong "OD", a diagnosis saved as "SMALLPOX" and drugs stored without a name also stay until someone corrects them. Decision 30 asks for a list that helps to find them.

### Narcotics, controlled drugs and electronic prescribing

CARLOS does not know which drugs are narcotics or controlled. That is so today, and the first version of CARLOS Rx does not change it. Ontario wants the patient's ID number and the kind of ID on these prescriptions. British Columbia wants a numbered form for the strongest ones, and plain paper is not valid. Neither page reminds the prescriber. The plan would add a reminder in a second step, unless the owner wants it in the first version.

Sending prescriptions electronically is not part of this plan. They leave on paper or by fax, as today.

### Clinics with several sites

The paper carries the address of today's visit, or the one the prescriber chooses. CARLOS does not store it, so a copy can show another site. The page shows the address before it prints.

## Known faults are not copied

Each of the 128 drafts has one line in the [list of known faults](defects/README.md): the rule that keeps the fault out of CARLOS Rx, and the test that proves it. Faults that older tickets already describe, such as #6915, count too. A part of CARLOS Rx is finished only when its lines pass. Five rules cover most of them.

1. Every check answers in words. An empty space never means "checked".
2. What the prescriber sees is what is stored, printed and faxed.
3. Nothing is chosen, changed or filled in without a mark on the screen.
4. Every save, stop, print and fax ends in a visible result: done, refused with the reason, or not known with what to do next.
5. One rule decides whether a drug is current, and everything asks it: the Active view, the checks, the charts, the forms and the exports. A drug is current when nobody stopped, deleted or replaced it, and it is long term, has no end date, or its supply has not run out. Only the view called "Current" keeps today's wider meaning.

## The two pull requests already on the way

**Directions reader, #7327.** CARLOS Rx uses its reading and does not guess again in the browser.

This plan was written against its version of 22 December (`bcadd18507`). On 23 December, while this work was being stored, it got a new reader and a merge of the release branch (`b24bb8c9a8`), then more small commits. It merges cleanly again. Its own description says that it is not ready to merge. **Nobody has compared this plan with the new version.** Read it first when the work resumes, with these questions:

- Does "Mitte 7 tablets" still count as a written quantity? The earlier version would have stopped that.
- Which unclear directions stop a save, and does the question survive a reload? On today's release it lives only in the browser. After a reload it is gone, and the save stores no dose, no length and a quantity of 30. Repair 5 moves the question to the server.
- Are "x 2 wks", "x 3 mos" and "every 3 hours" read now?
- The reader still sits inside the legacy package (`prescript.sig`). Moving it to a place of its own before the merge keeps CARLOS Rx free of legacy code.

**New chart, #7318.** It no longer merges cleanly either, mainly in the chart editor script. It does not touch Rx. CARLOS Rx opens from both charts and updates both.

Either can go first. The repairs that touch the same files follow them.

## How it is tested

The rule: CARLOS Rx may not become a clinic's default until it does everything today's page does, or a listed and approved difference explains why not. In the preview a few parts may still lead to today's page, and the page names each.

| Question | Proof |
| --- | --- |
| Is it really separate? | A test fails when the module names legacy code, or reaches it through a shared class. |
| Does it store, show and print the same? | 64 scenarios run on both pages. The stored rows are compared column by column, and the printed text word by word. A difference must be on an approved list. |
| Was something forgotten? | Every control, choice, address, setting and column of today's Rx needs a decision. The list comes from the screens and from the code, because 54 controls never appeared on a screen. |
| Does anything fail without a word? | 63 calls, each tried slow, refused, broken and lost. Each must end in a message that is true. |
| Are the warnings right? | Fixed tables of allergy pairs, interactions, kidney doses and directions, approved by a prescriber or pharmacist. Run on the shipped drug data and after an update. |
| Can people use it safely? | Ten to twelve prescribers do the same tasks on both pages with FAKE patients, including five tasks with a hidden trap. Then a pilot. |

Everything also runs on the packages installed on Ubuntu 26.04 behind the web firewall, for Ontario and British Columbia. Each part must work with the keyboard alone, at 200% zoom, in the small chart window and in all five languages.

Today 7 of 179 browser checks for Rx run on a pull request. Which checks must be green before a merge is for the owner to set (decision 3).

## From beside to default to gone

One clinic setting and one personal choice decide which page opens. The clinic setting has four values: off, each prescriber may choose, CARLOS Rx first, CARLOS Rx only. While it is off, the personal choice does nothing. No data is converted, ever.

A clinic that never touches the setting follows the release. At stage 1 its prescribers can choose CARLOS Rx. At stage 3 it becomes their page. At stage 4 today's page is no longer offered. To wait, an administrator stores the clinic's own choice. The setting leads back up to stage 4. After stage 5 only staying on the older release line does.

| Stage | What a clinic sees | What must be true first |
| --- | --- | --- |
| 1. Preview | Legacy. Where the clinic allows it, a prescriber can choose CARLOS Rx. Five things may still open today's page: the timeline, favourite groups, copying a colleague's favourites, editing the clinic's pharmacy list, and more than one QR code | The repairs are out. The tests above pass. Two rounds with prescribers |
| 2. Clinic default | A clinic makes CARLOS Rx its default. Legacy stays one click away | CARLOS Rx does these five things itself. A pilot: two clinics, four weeks, 1,000 prescriptions, no stop rule met |
| 3. Default for everyone | CARLOS Rx, legacy one click away | Nothing of today's page is left without a decision. Eight weeks of stage 2, and 90% of saves there made in CARLOS Rx |
| 4. Legacy hidden | CARLOS Rx only | One whole release line at stage 3. Under 1% of saves in legacy. Nothing else in CARLOS uses legacy code |
| 5. Legacy deleted | The same | One whole release line at stage 4 |

The rollout stops when a wrong patient, drug, dose or allergy is stored or printed, when something fails without words, or when an entry is lost. The numbers in the table are proposals. CARLOS sends no usage numbers. The 90% and the 1% can only come from the pilot clinics, who count them in their own audit log.

**Removing legacy is a job of its own.** It has 169 files with 61,700 lines, plus 73,400 lines of tests. 69 files in the rest of CARLOS use it: charts, exports, forms, billing, letters, drug history. It was deleted in a private copy to be sure of that list. 20 of the 69 need real work. A list in the build may only get shorter, so nobody adds a new one.

**Old addresses keep answering.** The three that charts, the schedule and bookmarks use lead to the new page. The others say that the page was replaced and that nothing was saved, printed or faxed. Five of them were kept on purpose for forms and bookmarks (#5340). From stage 5 on they show this notice too.

## Order of work

| Step | Pull requests | What a clinic notices | Needs first |
| --- | --- | --- | --- |
| 1. A home for the shared rules, and the tests that keep legacy names out of it | 1 | Nothing | The owner's yes |
| 2. Repairs 1 to 16 | 16 | Right warnings, right paper, no lost entries | Step 1. Repair 5 waits for #7327 |
| 3. The drug data is updated, on a test server first. After that each clinic does it in Administration | None | Newer drugs, and many more interactions | Repairs 1 and 2, and decision 24 |
| 4. #7327 and #7318, with the corrections above | They exist | A better directions reader, a better new chart | |
| 5. Shared code moves out of legacy: dispensing text, letterhead, the link to the drug database, the patient check | 5 | Nothing | #7327 |
| 6. The switch: one place decides which page opens. Shipped as "off" | 1 | Nothing | |
| 7. CARLOS Rx in ten parts: list and allergies, search and card, warnings, save, the printed page, fax, renewing and stopping, favourites and pharmacy, keyboard and lost connections, settings and languages | 10 | Nothing until stage 1 is released | Steps 5 and 6 |
| 8. Charts, chart print, forms and graphs, exports and REST stop using legacy code | 5 | Nothing | Repair 6 |
| 9. Preview, clinic default, default for everyone | 3 | See the stages above | The gate of each stage |
| 10. Legacy goes, on `develop` only | 4 | One page instead of two | Stage 4 for one release line |

About 45 small pull requests, besides the two that exist. Most can be undone on their own. Repairs 4 and 6 cannot: once drugs without an end date are stored, the rule that shows them must stay. Turning CARLOS Rx off does not undo a repair. An upgrade can only be taken back with a backup, and that loses the work done since.

Only a few are open at the same time, because nearly every one touches the same language files and test lists. The pace depends on the time for reviews. This plan gives no dates.

## Decisions for the owner

What was already decided is in [decisions.md](decisions.md). Numbers 25 to 32 were added after the plan was reviewed.

### Before the repairs

| # | Question | Recommendation |
| --- | --- | --- |
| 25 | Who approves the clinical rules? | One pharmacist and one prescriber, named by the owner. The person who writes the code may not approve them. |
| 1 | May the repairs go first, as separate pull requests to `release/2026.08`? | Yes. The first four concern patients today. |
| 2 | The project's rules send new features to `develop`. May CARLOS Rx also go to `release/2026.08`? | Yes, off as shipped, as was done for the new chart. The removal of legacy goes to `develop` only. |
| 3 | Which checks must be green before an Rx pull request can merge? | Now: the Java tests, the database tests, the script tests and the two package checks. Later also nine browser checks that do the same work on both pages; they come with CARLOS Rx. |
| 4 | May the reader of #7327 move out of the legacy package before it merges? | Yes. |
| 5 | The owner asked for AGPL-3.0-or-later on new files. The project's guide says "GPL-3.0-or-later by default". May one sentence in the guide allow it for this module? | Yes. |
| 7 | What end date does a drug without a length get? | None. It stays on the list and in the checks until someone stops it, and the page says "No end date". So a cream or an antibiotic without a length stays there too. Older entries without a length are marked "Length not recorded". |
| 8 | Which date prints? Today it is the Start Date of one drug, and paper and fax can differ. | The date the prescription was written, on both pages. A Start Date only when it is different. |
| 9 | Today repeats switch Long Term on by themselves. May that stop? | Yes. The prescriber decides. |
| 15 | May a clinic switch allergy checks off? Today almost any word in a hidden setting does. | Only the exact word "true", and then every card says so. |
| 29 | May CARLOS carry class names and drug names taken from the shipped drug data? Repairs 1 and 2 need them. | Check the terms first. If they do not allow it, CARLOS uses names of its own. |
| 30 | Should each clinic get a list of entries that are probably wrong, so that someone can look at them? | Yes, a list that changes nothing. |

For the pharmacist and the prescriber, also before the repairs:

| # | Question | Recommendation |
| --- | --- | --- |
| 20 | Are the test tables for allergies, interactions and directions right? | The author prepares them. |
| 21 | How many moderate interactions to show? The corrected check finds about eleven times as many. | Major and moderate shown. Minor ones stay behind one click. |
| 26 | The 49 major class entries fall into 14 groups. Some look outdated, such as a penicillin with the birth control pill. Which ones stay major? | The pharmacist decides, before repair 2. |
| 27 | Should an allergy to one penicillin, such as amoxicillin, warn for the other penicillins? | The draft says no, as today. The pharmacist decides before repair 1. |
| 28 | Should a drug stopped in the last weeks still be compared? This matters for Nardil and fluoxetine. | The draft says not at first, as today. The pharmacist decides before repair 2. |

### Before CARLOS Rx is offered

| # | Question | Recommendation |
| --- | --- | --- |
| 6 | Which warnings ask for a reason before saving? | A severe allergy, an allergy of unknown severity, a major interaction, and a drug that was stopped before because of an allergy or an adverse reaction. The reason comes from a short list of three or four. |
| 10 | What does a renewal copy? | Everything that prints, and Long Term, indication, dispense interval, protocol, past medication, compliance and treatment type. Not comment, pickup, status, last refill or outside provider. Today a renewal also takes over the last four, without showing them. |
| 11 | How may a stored signature picture be used? | Only with name, date and time beside it, and off at first in Ontario. Its pharmacists' college does not accept a pasted picture. The prescriber then signs on the screen before each fax, because an unsigned prescription cannot be faxed. A clinic can switch the stored signature on. This is not legal advice. |
| 12 | Print the date of birth? Today only when a preference is on. | On as shipped. The preference stays. |
| 13 | Reprint and Fax again without the right to prescribe is "for now". When is it looked at again? | Before CARLOS Rx becomes a clinic's default. One point to ask in Ontario: the [pharmacists' college](https://ocpinfo.com/pharmacy-professionals/rules-and-standards-of-the-profession/practice-policies-guidelines/faxed-transmission-of-prescriptions/) wants a fax to start with the prescriber, from a device the prescriber authorised. |
| 14 | May "Del" and "Discontinue" be undone? | Yes, on the same day, by anyone who may stop a drug. |
| 16 | Are the five stages and their numbers right? | Yes. CARLOS Rx becomes the default only with a new release line, never with a correction of an old one. |
| 17 | It needs Firefox 116 (August 2023) or newer, or Safari and iPad 15.6 (July 2022) or newer. Is that acceptable? | Yes. |
| 18 | One filter adds a security script to every page of CARLOS. The strict policy of the new page refuses it. May the filter leave it out when a page asks for that? | Yes, one line. Without it everything works, but the browser logs one refused script each time. |
| 19 | Is the list of what goes right? 58 dead parts are removed. 19 parts that work today are not carried over. See [Hidden, stale and dead parts](#hidden-stale-and-dead-parts). | Yes. They go with legacy, not before. |
| 22 | May CARLOS carry a short list of dangerous pairs that the drug data lacks? | Yes, each with a public source. A pharmacist approves it. |
| 23 | The kidney dose table is from 2006 and covers eight drugs. Which source replaces it? | The pharmacist names a newer source. Until then the page shows the old table and says beside each result that it is from 2006. |
| 31 | In a chart merged from two, the old chart's drugs are listed today but cannot be renewed or stopped. May both count as one patient in Rx? | Yes. The rights are checked on both charts. |
| 32 | Four things wait for the owner's word: the hidden setting that shows only the worst allergy match, the ACE/ARB indicator, the Depression follow-up report and the Usage report. Do they stay? | They stay as they are until it is known who uses them. |

### After repairs 1 and 2

| # | Question | Recommendation |
| --- | --- | --- |
| 24 | May clinics update the drug data from May 2020? It adds the drugs approved since then. It also replaces the interaction list. The newer list knows sertraline, atorvastatin and apixaban, which the old one does not. It also has 14,420 pairs with a major warning instead of 516, and almost none says why. With decision 6, CARLOS Rx would ask for a reason at each of them. | Yes, on a test server first. Before that, a pharmacist says which of the major ones should ask for a reason. |

## Licence

- New files: AGPL-3.0-or-later.
- Code that is reused or moves out of an old file: GPL-3.0-or-later, and it keeps the old file's notice.
- 467 files in scope were checked. None is limited to GPL version 2, so no program file blocks this work.
- CARLOS Rx uses none of the 14 files whose notice is missing or unclear. It also does not load the old helper scripts that today's page takes from other folders, such as the date script and the table sorter.
- Still open: the terms of use of the drug class names, the interaction list, the kidney dose table and the Ontario drug file. They were not checked (decision 29).

## What was not checked

- CARLOS Rx does not exist yet. The mockup shows how it looks and answers. It stores nothing.
- No prescriber has used the mockup yet. No screen reader, real printer, Firefox, Safari or iPad was tried.
- No fax was ever sent. What happens after the Fax button was read in the code.
- An Ontario install was used. British Columbia, the REST service and the exports were read, but not run.
- Everything was tried with FAKE data. There was no copy of a real clinic with its own forms, reports, settings and years of old entries. Merged charts were not tried.
- The project's own test suites were not run. No code has changed, so there is nothing for them to find yet.
- #7327 and #7318 were not built together, and the drug data was not updated. The update was simulated.
- The locum role was tried, not the psychiatrist role. Both lack the same right.
- What the pharmacists' colleges ask comes from their public pages. It is not legal advice.
- No person has reviewed this plan yet, and no clinician has approved a rule in it. "Reviewer" means a separate pass of the AI assistant that wrote these pages ([README](README.md#what-was-done-and-what-was-not)).
- The plan was read against the design reports by two reviewers. A third checked each number and each claim against its source, and the text was corrected. What the two found and what is not yet changed is in [review-remarks.md](review-remarks.md).
