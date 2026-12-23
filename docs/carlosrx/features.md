# Every feature of today's Rx, and what becomes of it

> Part of the paused [CARLOS Rx proposal](README.md). Read on `release/2026.08` at `32c5f4f151`, December 2026. Nothing here is approved.

439 features: every control on the screens, every address, setting and service, and every other place in CARLOS that shows or uses prescriptions. Each has one outcome.

| Outcome | Features | What it means |
| --- | --- | --- |
| Keep | 269 | It works as today, with the known faults corrected. |
| Easier to find | 50 | It exists today, but hidden or hard to use. It comes forward. |
| One click deeper | 27 | Rarely used. It stays, behind one click. |
| Not carried over | 19 | It works today, but has a better place. It stays on today's page until that is removed. |
| Dead today: remove | 58 | It does nothing or cannot be reached. It goes together with today's page. |
| Decide first | 16 | Somebody may use it. The owner or the clinics are asked first. |

Jump to: [Main page](#main-page), [Prescription card](#prescription-card), [Drug list](#drug-list), [Print, sign and fax](#print-sign-and-fax), [Checks and drug data](#checks-and-drug-data), [Older screens and settings](#older-screens-and-settings), [Other parts of CARLOS](#other-parts-of-carlos), [The two open pull requests](#the-two-open-pull-requests), [Tests and project rules](#tests-and-project-rules)

## Main page

| Feature | Outcome | In CARLOS Rx | Why |
| --- | --- | --- | --- |
| Page name | Keep | Top left of the page, as today. | Users look for it first. |
| Patient name and birth date | Keep | Top bar, beside Rx. | It shows whose prescription you are writing. |
| Age | Easier to find | Top bar, beside the birth date, with the sex. | Doses depend on age, and today it shows only under the mouse pointer. |
| Pharmacy list | Keep | In the top bar beside 'Pharmacy:', and 'Change' in the print view. | The chosen pharmacy goes with the save, the print and the fax. |
| Pharmacy link | Keep | Top bar, the word Pharmacy, which opens a panel beside your prescriptions. | Needed, and a panel keeps what you typed. |
| Pharmacy card | Easier to find | In the Pharmacy panel: address, phone, fax and notes of the pharmacy in use. | Today it opens in the wrong place, and not at all when the patient has one pharmacy. |
| Drug reference status | Easier to find | Under the search row when the data is old, and always in the last line of the page, with the full date. | Old data must be seen, and today the year is missing. |
| Drug service warnings | Keep | A message under the search box when the drug database does not answer. | A check that did not run must be visible. |
| Session messages | Keep | The message line under the search box, where saved and refused messages appear. | It is the only way some errors reach the user. |
| Allergy names | Easier to find | Left column, worst first, each with its reaction and severity. | Today long names are cut, and the reaction shows only under the mouse pointer. |
| Diseases | Easier to find | Left column, under the name Disease Registry. | It helps to choose and check a drug, and today it never appears. |
| Medical history | Keep | Left column, as today. | Prescribers read it while they choose a drug. |
| Favourite groups | One click deeper | In the favourites panel, which opens with Edit. | It is a setup task, not needed while prescribing. |
| Edit and copy favourites | Keep | 'Edit' in the heading of Favourites. Copying from a colleague and groups are behind it. | The same place as today. |
| Favourites | Keep | Left column, one click on the full name. | It is the fastest way to write a common prescription. |
| Recovery notice | Keep | The message line under the search box, with the same two choices as today. | It prevents writing the same prescription twice. |
| Interaction message | Keep | The line under the search box, and the line of checks on each card. | A check that is pending or failed must be visible. |
| Staged cards | Keep | Under the search box, so the box and the Save buttons stay in place. | They are the core of the page. |
| Stage notices | Keep | The message line under the search box, with the name of the drug that is already there. | It tells why nothing was added. |
| Drug search box | Keep | Top of the work area, and it no longer moves down when you add drugs. | It is the main way to add a drug. |
| No-match row | Keep | In the list under the box, with an offer to add the drug by hand. | It gives a clear answer and a way to go on. |
| Inactive mark in the search list | Easier to find | In the search list, where products no longer sold are marked and hidden until you ask for them. | Today they look like products that are still sold. |
| All, Brand, Ingredient, Natural | Dead today: remove | One search finds everything. The list groups by drug, strength and form. | Only All works today. Brand, Ingredient and Natural are switched off or never return anything. |
| Search type Natural | Dead today: remove | Nothing replaces it. | It never returned anything. |
| Exact and Any | One click deeper | In the search list, as a choice between starts with and contains. | Few people change it, but it shortens a long list. |
| Search window | One click deeper | The Search button opens the same list on the page, not a second window. | The new list already shows ingredients and brands. |
| Custom drug | Keep | The same button, and also in the empty search result. | Needed for products the list does not have. |
| Custom note | Keep | The same button, beside CustomDrug. | Needed for devices and free text. |
| Clear all cards | Keep | The same button, now with Undo. | Useful, and a wrong click no longer loses everything. |
| OMD Lookup | Dead today: remove | Nothing replaces it on this page. | It can only produce an error here. |
| Save and print | Keep | The same button, always in sight at the top. | It is the main action. |
| Save only | Keep | The same button, followed by a message that says what was saved. | Needed, and today it gives no answer. |
| Long-term answer required | Keep | On the card, beside Long Term, when the clinic asks for an answer. | Some clinics may use it, and today it looks only at the last card. |
| Unstaged ReRx question | Keep | A question at Save when a ticked medication was not staged. | It prevents a forgotten renewal. |
| Print profile | Keep | Above the medication list, as today. | It is used, also to print only the ticked drugs. |
| Reprint list | Keep | The same Reprint link over the drug list. It opens a panel that says what happened to each prescription. | It is the way back to every earlier prescription. |
| Print history | One click deeper | On each row of the reprint panel, with the dates. | It answers a rare question and needs no window of its own. |
| Re-prescribe long-term drugs | Keep | Above the medication list, with the number of drugs. | It saves the most time of all actions here. |
| Timeline | Keep | The same link over the drug list, in its own window. | It works and has its own window. |
| Ontario links | Keep | Above the medication list, as today, in Ontario. | Prescribers in Ontario use them. |
| Change profile view | Easier to find | The words 'Change this view' beside the views, and a line in Preferences. | Today it is a red star that nobody can guess. |
| Views Current, All, Active, Expired | Keep | The same tabs above the list, each with its number of drugs. | Core of the page, and the chosen tab is now marked. |
| Combined views | Keep | The last two views, as today. | Users know them, and each provider can hide a view. |
| Medication list | Keep | Below the tabs, as today. | It is the core of the page. |
| Column sorting | Keep | On the headings of the list, as today. | Useful in a long list. |
| Colour legend | Keep | Below the drug list, in words; and in words on the rows themselves. | Colour alone does not reach everyone. |
| Up and down arrows | Not carried over | Sort by a heading instead. The stored order stays, because the printed profile and reprints use it. | Today a click clears unsaved prescriptions and usually moves nothing. |
| Other medications | Keep | Below the medication list, when the chart holds such notes. | It may hold clinic data. |
| ReRx tick and confirm box | Keep | On each row, with a bar under the list that names the ticked drugs and has the same two buttons. | A known step, and the bar no longer covers the page. |
| Discontinue panel | Keep | The same 'Discon' on each row opens a panel. The reason starts empty. | It is a core action, and no reason is chosen for you. |
| Delete | Keep | Del on each row, as today. | Needed to correct mistakes. |
| Long-term switch | Keep | On each row, as today, with Yes or No in words. | It is changed often from the list. |
| Preview window | Keep | Opens over the page, wide enough for every button. | It is where you print, fax and sign. |
| Previous instructions | Easier to find | On the card, as the words Previous directions. | Useful, and today it is only a red star. |
| Add to favourites | Easier to find | On the card, as the words Add to Favourites. | Useful, and today it is one letter that clears other entries. |
| Renal, limited-use and price lookups | Keep | On the card, as the kidney line, LU Code and the price. | They support safe and covered prescribing. |
| Paper size call | Keep | No change. | It looks unused, but the print window needs it. |
| Favourite by address | Keep | No change. | The allergy and favourites pages use it to add a favourite. |
| Long-term by address | Dead today: remove | Represcribe Long Term Meds does the same on the page. | No page, link or script uses it. |
| All drugs by address | Dead today: remove | Nothing replaces it. | No link uses it, and it would renew every old prescription. |
| Refresh opener and close | Decide first | Not built. Both charts update by themselves. | A clinic that came from an older system may have it switched on. Ask first. |
| Hidden old forms | Dead today: remove | Nothing replaces them. | Nothing on the page uses them. |
| Dead elements | Dead today: remove | The new list of previous directions replaces the only one in use. | Nothing reads the others. |
| Dead functions | Dead today: remove | Nothing replaces them. | Nothing calls them. |
| Unused script files | Dead today: remove | Nothing replaces them, and sorting stays. | This page never uses them. |
| Copies of the left column and header | Not carried over | One left column and one header. | Today each copy must be repaired separately. |
| Clinic setting that hides Del (rx.delete_drug.hide) | Keep | The same setting is obeyed. | A clinic that uses it expects no Del button. |
| Clinic setting that hides the two long views (rx.profile_legend.hide) | Keep | The same setting is obeyed. | A clinic that uses it expects the shorter row of views. |

## Prescription card

| Feature | Outcome | In CARLOS Rx | Why |
| --- | --- | --- | --- |
| Remove card (X) | Keep | Top right of the card, as the word Remove, with Undo. | Needed, and the picture had no name. |
| Second Add to Favorites link | Not carried over | Add to Favourites at the top of the card. | It is a second button for the same thing. |
| more / less | Keep | At the end of the last line of the card, with the same words. | It keeps rare fields out of the way. |
| Drug name | Keep | The heading of the card, in full. | Core field that prints, and it must stay possible to change it. |
| ATC code tooltip | One click deeper | Behind Info on the card. | Rarely needed while prescribing. |
| Hidden atcCode field | Dead today: remove | Nothing replaces it. | The save never reads it. |
| Drug status text | Keep | In the line of checks on the card. | It warns when a product is no longer sold. |
| Calculation status line | Keep | On the card, in the line that says how the directions were read. | It stops a save before the numbers are confirmed. |
| Dose notation hint | Keep | On the card, under the directions box. | It prevents reading .5 as 5. |
| Allergy matches | Keep | First line on the card, with reaction and severity; an allergy that cannot be checked is named in the left column. | It is the most important warning on the page. |
| Discontinued check | Keep | On the card, with the date and the reason it was stopped. | It prevents restarting a drug that caused harm. |
| Draft and calculation tokens | Keep | No control, but Save stops and says what to do when another window changed the draft. | It protects against saving an old version. |
| Indication | Easier to find | First link in the last line of the card, with the reason in words. | Useful in the chart, and today a renewal does not show it. |
| Coding system list | Not carried over | No choice is shown, and the code is stored as today. | The list has only one choice. |
| Directions | Keep | On the card, now with its name, Instructions. | Core field that prints and sets the dose. |
| Special instructions | Keep | Its own link on the card, with the clinic's phrases offered while typing. | It is used, and it prints. |
| Instructions Field Reference | Not carried over | Previous directions shows the same list. | It is a second button for the same list. |
| Directions suggestions | Keep | Under the directions box while you type, as today. | They save typing. |
| Interaction markers | Easier to find | On the card, worst first, with the effect and the evidence in words. | Today the details show only under the mouse pointer. |
| Quantity | Keep | On the card, beside the directions. | Core field that prints. |
| Price estimate | Keep | Under the directions, with the date of the price list. | It helps to choose an affordable product. |
| Repeats | Keep | On the card, beside the quantity. | Core field that prints. |
| Long Term | Keep | Top of the card, with the same three answers. | It keeps a drug on the active list. |
| Short Term | One click deeper | No control, because it follows from the answer No to Long Term. | The drug record and the export read it. |
| Ingredient | Easier to find | On the card of a brand or a combination product: what it contains. | Combination products hide what they contain. |
| Structured dose line | Easier to find | The 'Read as' sentence under the directions. The boxes are one click away. | It shows at once whether the directions were understood. |
| Duration Unit | Keep | Behind more, as a list of days, weeks and months. | Any other word is misread today. |
| Second Qty/Mitte text and unit | Not carried over | The unit stands beside the quantity box. | It only repeats the quantity. |
| PRN | Easier to find | Behind more, as a tick, and in words in the Read as sentence. | Today it can be struck out but not switched on. |
| Save Changes | Dead today: remove | Nothing replaces it. | It is never shown. |
| Pre-fill from the last prescription | Easier to find | On the card, as the words Filled in from your prescription, with the date. | Today nothing says where the values came from. |
| Default quantity | Keep | In the quantity box, with the words that it is your default. | It is used when nothing can be calculated. |
| Favourite end date | Keep | On the card, as the question how long the drug stays active. | The same question now helps for every drug without a length. |
| Limited-use codes | Keep | On the card, behind LU Code. | Needed for coverage in Ontario. |
| Dispense Interval | One click deeper | Behind more, in the group that prints for the pharmacy. | British Columbia asks for it on the paper. Elsewhere it is rare. |
| Prescribed by Outside Provider | One click deeper | Behind more, as a tick with the name and number. | Rare, but it changes who is shown as the prescriber. |
| Past Medication | One click deeper | Behind more, with the same three answers. | Rare, and exports use it. |
| Patient Compliance | One click deeper | Behind more, with the same three answers. | Rare, and exports use it. |
| Non-Authoritative | One click deeper | Behind more, as a tick. | Rare, and exports use it. |
| Substitution Not Allowed | Easier to find | A tick in the last line of the card. | It prints and changes what the pharmacy may do. |
| Start Date | Easier to find | In the last line of the card, with the date or the word today. | It sets the end date and the active list. |
| Start date Unknown | One click deeper | Behind more, beside Start Date. | Rare, but needed for old medications. |
| Last Refill Date | One click deeper | Behind more. | Almost nothing reads it, but stored values stay. |
| Written Date | Keep | Behind more, with the other dates. | The record and the exports use it. |
| Protocol Reference | One click deeper | Behind more. | Rare, and exports use it. |
| Prior Rx Protocol | Dead today: remove | No control, and stored values stay. | The control is already switched off. |
| Pickup date and time | Decide first | Behind more, as today. | It never reaches the pharmacy, so ask clinics whether they use it. |
| Comment | Keep | Behind more on the card, and in words on the row of the drug list. | Today it shows only when the mouse rests on the drug. |
| eTreatment Type | One click deeper | Behind more, named Treatment Type. | Rare, and exports use it. |
| Prescription status | One click deeper | Behind more, now with a name. | Rare, and exports use it. |
| Drug Form | Easier to find | With the drug name, and as a list behind more when a product has several forms. | It belongs to the drug, and today it is hidden. |
| Preferred pharmacy on each drug | Keep | Goes with each drug as today, and is shown beside each prescription in Reprint. | The drug record shows it. |
| Unsafe abbreviation policy | Easier to find | A setting for administrators, and the card then names the abbreviation. | A useful safety list that no screen mentions. |
| Default directions | Decide first | No control, because a clinic setting fills in the text. | Ask clinics whether anyone uses it. |
| Change drug form of a saved drug | Keep | Under More on the row, in All details. | It works, and it corrects a drug that is already saved. |
| Hidden resources page | Dead today: remove | Nothing replaces it. | Nothing reads what it sets. |
| Columns with no control | Dead today: remove | No control. Stored values stay and are still exported. | They are left over from removed features. |
| Clinic setting "repeats mean long term" (rx_select_long_term_when_repeat) | Not carried over | Repeats leave Long Term alone. The prescriber answers. | Off as shipped, yet typing in Repeats still changes the answer today. |
| Weight and creatinine links on the kidney panel | Easier to find | The kidney line says what is missing, and 'Enter it' opens the right measurement. | Today the links open a window without any field. |

## Drug list

| Feature | Outcome | In CARLOS Rx | Why |
| --- | --- | --- | --- |
| Hide from CPP | One click deeper | Under More on the row, and in All columns. | Rarely changed; a drug hidden from the chart should carry a mark in the list. |
| Entered Date | One click deeper | Under More on the row, and in All columns. | Seldom needed while prescribing. |
| Start Date | Keep | The first column of the list. | The list is sorted by it. |
| Days to Exp | Keep | The second column of the list, now in words such as Ended 37 days ago. | Today the number 0 stands for three different things. |
| Reason column (indication) | Easier to find | In words on the row when a reason is recorded; under More and in All columns to add one. | Three letters or a plus sign tell the reader nothing. |
| Location Prescribed | Keep | A mark on the row with the name of the outside provider, and in All columns. | The name matters. The word 'local' on every other row does not. |
| Imported source fields | One click deeper | One line over the list, for imported patients only. | Today the same notes are repeated over every table. |
| Note rows | Keep | A row of its own in the list, marked as a note. | Clinics may hold such notes. |
| History page | Keep | Click the drug name, or choose Drug history under More. | It is the best place for the story of one drug. |
| Detail Results window | Easier to find | All details, under More on the row. | Today it can be reached only through the history page. |
| Print page | Keep | Opens from the Print link over the list. | Needed; it must print every dose of a drug and mark what has ended. |
| Indication window: Patient Dx Registry | Easier to find | In the Reason panel, with full names; the same diagnoses stand at the left of the page. | Today the names are cut to 6 letters. |
| Indication window: Dx Quick List | Dead today: remove | Nothing replaces it; the list is always empty. | Nothing in the program fills it. |
| Indication window: form and Current Indications | Keep | Reason, under More on the row; it opens the form and the reasons already recorded. | It is the only way to add a reason after a drug was saved. |
| Medication reconciliation complete | Dead today: remove | Nothing replaces it; marks that were saved stay in the measurements. | No page can start it, and a saved mark can be read as another measurement. |
| AddRxComment.jsp | Dead today: remove | Nothing replaces it; notes to the pharmacy are typed in the print panel. | The page never runs; the save behind it stays. |
| Delete without a method (list of ids) | Dead today: remove | Nothing replaces it; Del removes one drug at a time. | Only an unused function sends it. |
| drugs.hide_from_drug_profile | Keep | No control. The stored value stays and is obeyed. | No screen sets it, but stored values are still honoured and exported. |

## Print, sign and fax

| Feature | Outcome | In CARLOS Rx | Why |
| --- | --- | --- | --- |
| Write to the chart note | Keep | No change | It writes the note behind the tick box. |
| Address choice | Keep | Print page, under 'Where it goes', only for clinics with more than one address. | It decides which clinic address the pharmacy sees. |
| Print & Add to encounter note | Keep | Print page: the tick box 'Add to encounter note', then 'Print'. | One tick box replaces two extra buttons. |
| REST print and record-print calls | Keep | No change | Outside programs use these calls. |
| QR code | Keep | A preference of the prescriber, off as shipped. | It works for one drug only today; that is reported as a fault. |
| Clinic digital signature switch | Keep | Clinic settings, as today, and the print page says when it is off. | Without it no signature can be stored. |
| Provider contact preferences | Keep | Preferences, Contact Information, as today. | It is the letterhead of the prescriber. |
| Preferred pharmacy order | Keep | Pharmacy panel: the patient's own list, with a way to put one first. | The first pharmacy on the list is the one that is used. |
| Remove from List | Keep | Pharmacy panel: 'Remove' beside each pharmacy of the patient. | Patients change pharmacy. |
| View More | Keep | Pharmacy panel: a click on a pharmacy shows all its details, also its notes. | People who may only read need it too. |
| Pick from clinic list | Keep | Pharmacy panel: type in the search box, then pick a result. | It is the same step as today. |
| Pharmacy filters | Keep | Pharmacy panel: one search box for name, address, city, postal code, phone and fax. | One box can replace six if it looks in all six fields. |
| Add a pharmacy | Keep | Pharmacy panel: 'Add a pharmacy', and the new pharmacy is used at once. | Today it must be found again after it was added. |
| Edit a pharmacy | Keep | Pharmacy panel: 'Edit' on a pharmacy, only for people who may change the clinic's list. | A fax number changes and must be corrected. |
| Delete a pharmacy | One click deeper | Inside 'Edit' of a pharmacy, only for people who may change the clinic's list. | It is rare, and it affects every patient. |
| Return to RX | Keep | 'Close' on the Pharmacy panel goes back to the prescription, which stayed open behind it. | Going back must not lose what was typed. |
| Pharmacy fields | Keep | The form behind 'Add a pharmacy' and 'Edit', with a label on every field. | Prints, faxes and exports read these fields. |
| Service Location Identifier | One click deeper | The pharmacy form, near the end. | Few clinics need it, but exports read it. |
| Consent to contact a pharmacy | Keep | No change | Only an export reads it. |
| Page size | Keep | Print page: 'Page size', with your usual size already chosen. | It must act on paper as well as on the fax. |
| Print | Keep | Print page: 'Print'. | It is a main action. |
| From Fax Number | One click deeper | Print page, 'Where it goes': plain text with one fax line, a list with more than one. | A clinic with one line has nothing to choose. |
| Fax | Keep | Print page: 'Fax', with the pharmacy and its number in view. | It is a main action. |
| Fax extension warning | Keep | Print page, beside the fax number. | It prevents a fax that never arrives. |
| Fax disabled warning | Keep | Print page, above the buttons, with the true reason and what to do. | Today it can name the wrong reason. |
| Unknown fax result notice | Keep | Print page: an amber notice that asks for the result, and Fax stays off until then. | It prevents a second fax. |
| Retry adding to encounter note | Keep | Print page: a notice with the text and a button that repeats only the note. | The fax must not be sent twice. |
| Wrong or loading preview notice | Keep | Print page: a notice in place of the prescription, with 'Print' and 'Fax' switched off. | It stops an action on the wrong prescription. |
| Create New Prescription | Keep | Print page, at the bottom: 'Create New Prescription'. | It is the normal next step. |
| Close Window | Keep | Print page, at the bottom: 'Close Window'. | It is the normal end of the work. |
| Notes to the pharmacy | Keep | Print page: the notes box, which saves by itself. | It carries a message to the pharmacist. |
| Additional Rx Notes button | Not carried over | The word 'Saved' beside the notes box replaces the button. | The button repeats a save that already happened. |
| Reload current form | Keep | Print page: a notice beside the notes box when someone else changed the notes. | It protects the other person's text. |
| Signature pad | Keep | Print page, under 'Signature': the pad. | A fax needs a signature. |
| Leave warning | Keep | A question when you leave the print page with a signature that was not printed or faxed. | It prevents a prescription that never reaches the pharmacy. |
| Signature stamp on save | Easier to find | Print page, under 'Signature': it says when your stamp signs, and you can sign on the screen instead. | Today the page does not say that the stamp was used. |
| Drug Information links | Easier to find | 'Info' on each card, 'Drug Information' under More in the drug list, and in the print view. | It helps most at the moment of prescribing. |
| Remove Pharmacy Info | Keep | Print page: the tick box 'Remove Pharmacy Info from the page'. | It does the same as the link today. |
| A4 paper hint | Not carried over | Nothing replaces it, because the pharmacy has its own place on every page size. | The hint was only needed because the pharmacy did not fit. |
| Half-letter PDF | Easier to find | Print page, 'Page size': 'Half letter'. | Today it hides behind the logo on the page. |
| Text signature | Keep | Preferences, 'Edit Text Signature', as today. | It is the name that prints. |
| Practitioner number | Keep | On the printed page with the prescriber's name, with one label on paper and fax. | The pharmacy needs it to identify the prescriber. |
| Date of birth on Rx | Easier to find | Preferences, Prescriptions: 'Show Patient DOB on Rx', and the print page shows the effect. | Today only a preference prints it. The owner chooses the default (decision 12 of the [plan](plan.md)). |
| Health number on Rx | Keep | The clinic's setting decides. | Some clinics hide it. |
| Band number | Keep | On the printed page, for clinics that switch it on. | Some clinics need it. |
| Clinic footer and promo text | Keep | The clinic footer prints at the bottom of the page. The promo text never printed and goes. | Few clinics set it, and the second text can never print. |
| Clinic fax line | Keep | On the printed page, under the clinic's telephone number. | The pharmacy can answer by fax. |
| Confidentiality line | Keep | At the bottom of every faxed page, in its own space. | A fax that reaches the wrong place needs it. |
| Reprint lines | Keep | At the bottom of a reprinted page: who, the first date and how many times. | The pharmacy must see that it is a copy. |
| Quantity and repeats line | Keep | On the printed page, last line of each drug. | Renewals and exports read the same line. |
| Rx Page Size preference | Keep | Preferences panel: 'Page size', now with Letter and Half letter. | It saves a choice on every print. |
| Signature Stamp setup | Keep | Preferences, 'Signature Stamp', as today. | Consultations and eForms use the same stamp. |
| Print dates of a script | Keep | No change | Old records and outside programs read these dates. |
| Fax state of a script | Easier to find | Print page and Reprint list: in the queue, delivered, failed or not known. | Today no prescribing page shows it. |
| Star lines in the chart note | One click deeper | No change | Only clinics that set it see it. |
| Watermark settings | Dead today: remove | Nothing replaces them, because they never showed on any page. | Nothing reads the settings. |
| Chart number on Rx | Dead today: remove | Nothing replaces it, because it never printed. | Nothing reads the setting. |
| Hidden field bandNumber | Dead today: remove | Nothing a user can see changes. | The program that receives it ignores it. |
| Infirmary address branch | Dead today: remove | Nothing a user can see changes. | Nothing fills it any more. |
| rx_enhance block in the preview | Dead today: remove | Nothing a user can see changes. | It prepares two texts that nobody uses. |
| Note paste into encForm and noteEditor&lt;n> | Dead today: remove | The tick box 'Add to encounter note' writes to the chart. | No page has these two targets any more. |
| Search to Re-prescribe | Dead today: remove | Nothing replaces it, because it could never show. | Its condition is never true. |
| Print Preview patient chooser | Dead today: remove | No link leads there today, and the address keeps answering in this release. | No page uses it. |
| rx/managePharmacy2 | Dead today: remove | The address keeps answering in this release. | It is a second name for the same thing. |
| Old pharmacy methods | Decide first | No change in this release. | An outside program may use them. |
| rx/addFavoriteStaticScript | Decide first | No change in this release. | An outside program may use it. |
| Unused code in the preview | Dead today: remove | Nothing a user can see changes. | Nothing calls it. |
| Unused labels | Dead today: remove | Nothing a user can see changes. | No page uses the words. |
| Fax switch for prescriptions (rx_fax_enabled) | Keep | The clinic setting, as today. The print page says when fax is off. | A clinic decides whether prescriptions may be faxed. |
| Stars around text added to the note (rx_paste_asterisk) | Keep | The same setting is obeyed when the note is written. | Some clinics may find prescriptions in a long note by these stars. |
| Address chosen from the booked visit | Keep | Print page: the site of the booked visit is chosen first, as today. | In a clinic with several sites a wrong address would print. |

## Checks and drug data

| Feature | Outcome | In CARLOS Rx | Why |
| --- | --- | --- | --- |
| DHDR | Keep | Heading of the drug profile, beside 'ODB Formulary', for clinics that switched it on. | It is a current provincial service. |
| Patient interaction level | Easier to find | It stays in the master record, and the card says when it switches warnings off. | Today it hides warnings without a word. |
| Clinic interaction level | Keep | Administration, clinic address page, as today. | It is the default for the whole clinic. |
| "Highest only" allergy setting (rx_show_highest_allergy_warning) | Decide first | If a clinic has it on, the card says '2 more matches' and opens them. | A hidden setting that drops allergy matches needs the owner's word. |
| Update Drugref | Keep | Administration, Integration, as today. | It is the only way to newer drug data. |
| Allergy search box | Keep | Allergies panel: 'Find a drug, class or ingredient'. | It is the main way to add an allergy. |
| "Limited Use" choice in that list | Dead today: remove | Nothing a user can see changes. | It is switched off in the page, and nothing handles it. |
| Provider interaction level | Keep | Preferences panel: 'Rx Interaction Warning Level'. | Prescribers use it. |
| rx.disable_allergy_warnings | Keep | Obeyed only when it says exactly 'true', and then every card says that the check is off. | Today any word except false switches the check off. |
| RX_ALLERGY_CHECKING | Not carried over | It goes with the older editor, the only screen that reads it. | The main page never reads it. |
| Active / All / Inactive | Keep | Allergies panel, above the list. | Old entries must stay readable. |
| Allergy table (13 columns) | Keep | Allergies panel: the list shows the main fields, and the others open with the allergy. | Other pages and exports read all fields. |
| Severity colours and legend | Keep | Allergies panel: the word 'Severe', 'Moderate' or 'Mild' beside each allergy, with its colour. | Words make the colour key unnecessary. |
| Inactivate / Reactivate | Keep | Allergies panel: 'Inactivate' on each allergy, and 'Reactivate' in the inactive list. | Entries are never deleted. |
| Modify | Keep | Allergies panel: 'Modify' on each allergy. | An entry must be correctable. |
| "Step 1 Search For Drug" link | Not carried over | 'Close' on the panel goes back to the prescription. | A panel needs no way back, and the words mislead. |
| NKDA | Keep | Allergies panel: 'NKDA', and the left column then says 'No known allergies' with the date. | It is a state, not an allergy. |
| Penicillin, Sulfa | Keep | Allergies panel: 'Penicillin' and 'Sulfa'. | They are the fastest and best checked entries. |
| Drug Classes, Ingredients, Generic Names, Brand Names, All | One click deeper | Allergies panel: the box searches everything, and the results can be narrowed by type. | Starting with one type hides matches. |
| Result groups | Keep | Allergies panel, results: one list that names the type of each result. | The type decides how the entry is checked. |
| Orange class links beside a brand | Keep | Allergies panel, results: the drug class beside a brand. | A class protects better than one brand. |
| "Search returned no results..." | Keep | Allergies panel, results, with another text when the drug database does not answer. | 'No results' must not mean 'not working'. |
| Custom Allergy | Keep | Allergies panel: 'Custom Allergy', with the words that it is not checked. | Foods and other substances need it. |
| "Comment:" | Keep | Allergy form, first field, called 'Reaction'. | It is what the next prescriber reads. |
| Start Date, Age Of Onset, Life Stage | One click deeper | Allergy form, below the main fields. | They are rarely needed, and stored values stay. |
| Severity Of Reaction, Onset Of Reaction | Keep | Allergy form: severity beside the reaction, then the speed of onset. | Severity decides how strong the warning is. |
| Non Drug Indicator | Keep | Allergy form, for entries typed by hand: not a drug, or a reaction to a drug. | It keeps latex out of drug warnings. |
| Remove "No Known Drug Allergies" from list? | Keep | Allergies panel: adding an allergy removes 'No known allergies' and says so. | Both together make no sense. |
| Saved without identifiers notice | Keep | Allergies panel, notice above the list. | It says that an entry cannot be checked. |
| Retry and conflict handling | Keep | Allergy form: a notice when the entry was changed elsewhere or the answer was lost. | It prevents double and lost entries. |
| Older full-page allergy results | Decide first | No change in this release. | No page opens it alone, but an old bookmark could. |
| "ODB lookup" | Not carried over | 'ODB Formulary' in the heading of the drug profile replaces it. | It belongs to the older editor and opens an old address. |
| Older interaction page (rx/ViewInteractionDisplay, RxInteractionData, RxInteractionWorker) | Dead today: remove | The checks on the card replace it, and the address keeps answering. | Its only call is switched off. |
| Background lookups while staging | Dead today: remove | Nothing a user can see changes. | Nobody reads the answers. |
| DrugrefUtil with RX_INTERACTION_LOCAL_DRUGREF_REGIONAL_IDENTIFIER and drug_allergy_interaction_warnings | Dead today: remove | Nothing a user can see changes. | Nothing calls it. |
| 13 DrugRef methods nothing calls (atc, atcFromDIN, atcFromBrand, atc2text, interaction, drug2atclist, druglist2atclist, interaction_by_drugnames, getDrugInfoPage, getAISameByDrugCode, getProductData, getGenericNamefromId, getDrugRefURL) | Dead today: remove | Nothing a user can see changes. | Nothing calls them. |
| 7 DrugRef methods reached only from unused code (interactionByRegionalIdentifier, getAllergyClasses, suggestAlias, getFormFromDrugCode, getDistinctForms, getRouteFromDrugCode, getStrengths) | Dead today: remove | Nothing a user can see changes. | Only unused code calls them. |
| DrugMonograph fields for contraindications, pregnancy, breastfeeding, kidney and liver | Dead today: remove | A click on the line under the search row says which checks do not exist. | The fields are never filled. |
| Allergy order (method=reorder) | Dead today: remove | Nothing a user can see changes, and the stored order stays. | No link or button uses it. |
| allergies.flat_results | Dead today: remove | Nothing a user can see changes. | It cannot work. |
| notification/create | Dead today: remove | Nothing a user can see changes. | It is left from a removed service. |
| goDOC | Dead today: remove | Nothing a user can see changes. | Nothing calls it. |
| prescript.drugofchoice.hide | Dead today: remove | Nothing a user can see changes. | Nothing reads it. |
| reLoadLookupInformation | Dead today: remove | Nothing a user can see changes. | Only tests call it. |
| REST currentLuCodesVersion | Decide first | No change in this release. | An outside program may use it. |
| Old allergy code columns (HICL_SEQNO, HIC_SEQNO, AGCSP, AGCCS) | Keep | No change | Imported clinics may hold values. |
| Allergy search settings (allergies.include_ahfs_class_in_results, allergies.search_right_wildcard_only) | Not carried over | The search always looks at every kind of entry and anywhere in the name. | Both are hidden settings that make matches disappear. |

## Older screens and settings

| Feature | Outcome | In CARLOS Rx | Why |
| --- | --- | --- | --- |
| Dispensing-unit box and "&lt;&lt;" | Not carried over | The unit stands beside the quantity, and the quantity is worked out. | The card does it by itself. |
| Seven other clinic Rx preferences | Dead today: remove | Nothing a user can see changes, and stored values stay. | Nothing reads them. |
| Older pop-ups for page size, default quantity and date of birth | Dead today: remove | The Preferences panel has these settings. | No page opens them any more. |
| Second preferences page, Rx part | Dead today: remove | Nothing a user can see changes. | Rx never reads what it saves. |
| "copy" link | One click deeper | Behind 'Edit' in the Favourites box, as 'Copy from a colleague'. | It is rarely needed. |
| Favourite name box | Keep | A small box beside 'Add to Favourites' that asks for the name and the groups. | A favourite needs a name. |
| "Favorite Name:" | Keep | Favourites page, edit form, first field. | A favourite needs a name. |
| "Brand Name:", "Generic Name:" | Keep | Favourites page, edit form, read only above the fields. | It says which drug the favourite is for. |
| "Custom Drug Name:" | Keep | Favourites page, edit form, only for drugs typed by hand. | A drug typed by hand has no other name. |
| "Take: … to …" | Keep | Favourites page, edit form, under 'Change how this was read' as on the card. | The dose feeds the end date and exports. |
| Frequency list | Keep | Favourites page, edit form, under 'Change how this was read', with a blank choice. | Today a blank turns into once daily. |
| "Duration:" and unit | Keep | Favourites page, edit form, under 'Change how this was read', with a blank unit. | It feeds the end date. |
| "Quantity:", "Repeats:" | Keep | Favourites page, edit form, beside the directions. | The pharmacy needs both. |
| "No Subs:", "PRN:" | Keep | Favourites page, edit form, with the words of the card. | The same words must mean the same everywhere. |
| "Special Instructions:" | Keep | Favourites page, edit form, called 'Instructions' as on the card. | It is the text that prints. |
| "Custom Instructions:" | One click deeper | Favourites page, edit form, under 'Change how this was read'. | It is a technical mark. |
| "Save Changes" | Keep | Favourites page: 'Save Changes', with a warning before unsaved changes are lost. | Today edits can be lost without a word. |
| "Delete Favorite" | Keep | Favourites page: 'Delete Favourite', with a question. | Old favourites must be removable. |
| Hidden favourite fields | Easier to find | Favourites page and list: strength, form and route beside the name, read only. | Two strengths look alike today. |
| "Share my favorites" | Keep | Favourites page: the tick box that lets colleagues copy your favourites. | Sharing must stay a choice. |
| "Choose a provider who shares favorites" | Keep | Favourites page: 'Copy from a colleague', then choose a colleague. | It is the only way to see a colleague's list. |
| "Copy to my Favorites" | Keep | Favourites page: 'Copy from a colleague', tick the favourites, then copy. | It saves new prescribers much typing. |
| Create, rename, move and delete a group | Keep | Favourites page: 'Favourite groups'. | Groups keep a long list short. |
| "Assign favourites to groups", "Save groups" | Keep | Favourites page: 'Favourite groups', with one 'Save' for all ticks. | Today each favourite has its own button. |
| "Generic Name" and "Brand Name" lists | Easier to find | Drug list: a heading per ingredient, with the brands behind each strength. | It is useful, and hidden in a second window today. |
| Drug class list | Easier to find | Drug list, under its own heading. | It is useful and hidden today. |
| "Custom Drug", "I can't find the drug I'm looking for..." | Not carried over | 'CustomDrug' in the search row, and in the list when nothing matches, replaces it. | The main page has the same button. |
| Route tick boxes | Not carried over | Each choice in the search list names its form. | Off as shipped, but a clinic that came from an older system may use them. |
| Legacy editor "Step 3 Write the Prescription" | Not carried over | The card does everything it did. | It never checks interactions and can print a drug without its name. |
| "RD" (Redraw) | Not carried over | The 'Read as' line follows the text by itself. | The card works from the text. |
| Old formulary link | Dead today: remove | 'ODB Formulary' in the heading of the drug profile replaces it. | It is a dead link. |
| Frequency list (20) | Keep | No change | An entry of your own might not be understood when directions are read. |
| Health number, band number, footer and clinic fax on paper | Keep | The clinic settings for the printed page are obeyed. | Clinics choose what prints. |
| Two allergy switches | Keep | One switch: the one the main page reads. | Two switches for one thing confuse. |
| dispenseInternal | Keep | No control. Stored values stay, because exports read them. | Exports read it. |
| Table prescribe | Keep | The stored rows stay. No screen reads them. | They may hold old prescription text. |

## Other parts of CARLOS

| Feature | Outcome | In CARLOS Rx | Why |
| --- | --- | --- | --- |
| REST drug search | Keep | No change | Other programs use the same drug search. |
| Legacy chart Medications heading and '+' | Keep | The same Medications heading and plus sign in the legacy chart. | It is the way in that users of the legacy chart know. |
| Legacy chart medication rows | Keep | No change in the legacy chart, except that the list updates after a change in Rx. | People know it. |
| Legacy chart Allergies heading and '+' | Keep | The same Allergies heading and plus sign in the legacy chart. | It is the known way from the chart to the allergies. |
| Chartspace Medications box | Easier to find | Open Rx, in the heading of the Medications box of the new chart. | The box has no way into Rx today; the plan shows a picture of the link. |
| Chartspace Allergies box | Easier to find | Open, in the heading of the Allergies box of the new chart; a severe allergy is marked at once. | Today severity shows only after the box is opened; the plan shows a picture. |
| Chartspace header links | Easier to find | An Rx button in the top bar of the new chart. | A layout can leave the Medications box out, and then no way into Rx is left. |
| Chartspace switch | Keep | The same choice in Preferences. | The choice of Rx page follows the same pattern. |
| Box refresh | Easier to find | No control: both charts update by themselves after every change in Rx. | Today they keep the old list until someone reloads them. |
| Medication text in chart boxes | Keep | The same choice in Preferences. | It decides whether the chart box shows dates. |
| Schedule Rx link | Keep | The same Rx link on the schedule; it opens the page you chose. | It is the main way into Rx. |
| Quick search badge | Keep | The same small Rx badge in the schedule search box. | Useful, but it must not replace a window with an open chart. |
| Patient search link | Keep | The same Rx link in the patient search results. | It works as it should. |
| Master record link | Keep | The same Prescriptions link on the master record. | A known way into Rx; show it only to people who may open Rx. |
| Messenger patient link | Keep | The same Rx link on a message about a patient. | A known way into Rx; show it only to people who may open Rx. |
| Note link to a prescription | Keep | The same View link in the chart note; it opens the history of that drug. | Old notes depend on this link. |
| CAISI Prescriptions link and tab | Not carried over | Nothing replaces it; it goes away together with the old chart it belongs to. | That chart is already being removed. |
| REST record menu, first Rx item | Keep | No change | It opens Rx through the same door as every other link. |
| REST record menu, second Rx item | Decide first | No change | No page here uses it, but an outside program might; ask before removing it. |
| Old Rx addresses | Decide first | Added only when a real form needs one. | Forms of a migrated clinic may still use them. Today they get a page that says not found. |
| Chart print Rx toggle | Keep | The same Rx choice in the print window of the chart. | It already uses a correct rule for current drugs. |
| Chart print Allergies toggle | Keep | The same Allergies choice in the print window of the chart. | It works as it should. |
| REST and direct chart print | Keep | No change | It prints the same lists in a second layout. |
| Consult prefill | Keep | The same two boxes on a new consultation. | It must follow the same rule for a current drug as the Rx list. |
| Consult 'Import' menu | Keep | The same Import menu on the consultation. | It must stop leaving out long-term drugs whose last supply has ended. |
| BC antenatal record imports | Keep | The same import buttons on the antenatal record. | It uses the same import as consultations. |
| Messenger attachment | Keep | The same choice, Current Prescriptions, when you attach something to a message. | It sends the printed drug profile to a colleague. |
| Messenger document transfer | Decide first | It stays where it is; it belongs to messages, not to Rx. | No link opens it, but two browser checks still do. |
| eForm medication tags | Keep | No change | Clinic forms ask for these fields by name. |
| eForm allergy tags | Keep | No change | Clinic forms ask for these fields by name. |
| Tag druglist_trade | Easier to find | In the list of fields for forms, now with a value. | The program offers it today but never fills it, so a form stays blank. |
| Ontario perinatal eForm (optional) | Keep | The same form. | Its third page gets its medications once the missing field works. |
| Discharge summary form | Keep | The same field on the discharge summary form. | It must follow the same rule for a current drug as the Rx list. |
| BC health passport pages | Keep | The same fields on the health passport form. | It must follow the same rule for a current drug as the Rx list. |
| Medication history form (BPMH) | Keep | The same table on the medication history form. | A medication history needs the full list. |
| VT form setup | Keep | The same drug list on the VT form. | It works; it also lists drugs that were stopped. |
| Flowsheet medication list | Keep | The same medication list on the flowsheet. | A click links a drug to the flowsheet; the names need their full length. |
| Flowsheet allergy list | Keep | The same allergy list on the flowsheet. | It needs full names, reaction and severity. |
| Flowsheet linked-drug sections | Keep | The same sections on the flowsheet and its print. | They must mark stopped and deleted prescriptions. |
| Associated Rx History | Keep | The same box on the diabetes and heart failure flowsheets. | It must mark stopped prescriptions. |
| Lab graph medications | Keep | The same button under a lab graph. | It shows drugs and results together. |
| Decision support | Keep | The same alerts in the chart. | They already use a correct rule for active drugs. |
| ACE/ARB indicator | Decide first | It stays in Clinical Reports until the owner decides. | It counts stopped drugs and misses long-term ones; ask who uses it. |
| Depression follow-up report | Decide first | It stays in Reports until the owner decides. | It reads prescriptions; ask who uses it. |
| Usage report | Decide first | It stays in Administration until the owner decides. | It counts patients per prescriber; ask who uses it. |
| BC panel dashboards (optional) | Keep | The same dashboards on the schedule menu. | It must follow the same rule for a current drug as the Rx list. |
| Clinic SQL reports | Keep | No change | Clinics wrote these reports, so nothing they read may be renamed. |
| REST allergies and pharmacies | Keep | No change | Other programs share the allergies and the pharmacy list with Rx. |
| REST patient details | Keep | No change | It must follow the same rule for a current drug as the Rx list. |
| REST consultations | Keep | No change | A new consultation takes its medications and allergies from here. |
| REST chart summary | Decide first | No change | No page here calls it; ask the people who use the interface. |
| SOAP prescriptions and allergies | Keep | No change | Other systems copy prescriptions and allergies through it. |
| Older patient export | Keep | The same export pages. | It still reads the rarely used fields of the card. |
| CDS export and import | Keep | The same export and import pages. | They read and fill every stored field of a prescription. |
| Electronic referral questionnaire | Decide first | No change | It is unfinished; nothing fills its places for medications and allergies. |
| Fax queue type | Keep | The same fax queue in Administration. | It knows a prescription by the name of its file, so that name must not change. |
| Fax recipient search | Keep | The same search on the fax cover page and in forms. | It finds the pharmacies that were entered in Rx. |
| Phone numbers to review | Keep | The same list in Administration. | It checks the pharmacy phone numbers that were entered in Rx. |
| Provider Rx settings | Keep | The same place, Preferences: Prescriptions, now with the choice of Rx page. | It is the natural place for the new choice. |
| Schedule navigation | Keep | The same choice in Preferences. | The new page must work in a popup, in a tab and in the same tab. |
| encounter-rx-allergies.jspf | Dead today: remove | Nothing replaces it; the chart shows both lists in their own boxes. | No page shows it, yet the chart still loads its data. |
| ProviderDao intake_* SQL | Dead today: remove | Nothing replaces it. | Nothing uses it. |
| LogConst.CON_DRUGS | Dead today: remove | Nothing replaces it. | Nothing uses it. |
| Pregnancy2Action getMeds and getAllergies | Dead today: remove | Nothing replaces them. | Nothing can reach these two functions. |
| PdfRecordPrinter.printRx | Dead today: remove | Nothing replaces it; other parts already print medications. | Nothing calls it. |
| DemographicExportHelper and its callback | Dead today: remove | Nothing replaces it; the export pages do not use it. | Nothing calls it. |
| AllergyManager.getAllergyDTOs, AllergyListItemDTO | Dead today: remove | Nothing replaces it. | Only tests call it; the two that check rights go with it. |
| PrescriptDrug.java | Dead today: remove | Nothing replaces it. | It is named only in a line that is switched off. |
| Prescribe entity, table prescribe | Dead today: remove | Only the unused class goes. The stored rows stay. | Nothing reads or writes it. |
| Dispensing stock, table DrugProduct | Dead today: remove | Nothing replaces it; the stored rows stay. | No screen uses it; only reports and the migration tool still know its rows. |
| release/run_rxquery.sh | Dead today: remove | Nothing replaces it. | It is never installed, and nothing calls it. |
| release/drugrefUpdate.cron | Dead today: remove | The Update Drugref page does this work. | It is never installed and calls addresses that no longer exist. |

## The two open pull requests

| Feature | Outcome | In CARLOS Rx | Why |
| --- | --- | --- | --- |
| 4. Quantity notice (new in #7327) | Keep | On the card, in the Read as line. | It says where the quantity came from. |
| 5. Question that blocks Save | Easier to find | On the card, above the directions, with a button for each answer. | Today it is a browser message, and it is lost after a reload. |
| 7. Taper steps | Easier to find | The Read as line lists every step. | Today the card shows only the first step. |
| 8. Exact total and rounding | Easier to find | In the Read as line, beside the quantity. | It explains a rounded number. |
| 9. Eyes counted (x2) | Easier to find | In the Read as line, as the words both eyes. | It explains why the quantity is doubled. |
| 10. Treatment days in a cycle | Easier to find | In the Read as line, as the number of treatment days. | It explains the quantity of a course with days off. |
| 12. Written or estimated length | Easier to find | The card says No end date and asks how long. | Today an estimate sets the end date without a word. |
| 13. "The user typed this number" flag (new) | Keep | The typed number stays, and the calculated one is offered beside it. | A typed number must never change by itself. |
| 14. Written dispensing count check | Keep | On the card, as a question when the two numbers differ. | It stops two different quantities on one prescription. |
| 15. Daily limit | Easier to find | In the Read as line, as the most per day. | Today the quantity stays empty without the reason. |
| 16. Directions over 8,000 characters | Keep | On the card, with the words that the text is saved but not read. | Rare, but it must not be silent. |
| 25. "Open legacy eChart" | Keep | No change. | It is the way back to the old chart. |
| 27. "Expand ChartSpace Boxes on Hover" | Keep | No change. | It does not touch Rx. |
| 30. Reload when the popup closes | Keep | No change. | Other windows use it. |
| 33. "More boxes" | Keep | No change, except that Allergies always stays in view. | Empty boxes may wait there, but allergies may not. |
| 34. Row detail card | Keep | No change. | It shows long directions in full. |
| 37. Box states | Keep | In Rx, as the same answers for none, no access and could not load. | An empty list must say why it is empty. |

## Tests and project rules

| Feature | Outcome | In CARLOS Rx | Why |
| --- | --- | --- | --- |
| Full Java suite on H2 | Keep | The new page passes every test in the suite before it can merge. | It is the widest safety net for the server side. |
| MariaDB classes | Keep | A save test for the new page joins the list that runs on the real database. | Some faults show only on the real database. |
| JSP compile | Keep | The pages of the new Rx are built in this check too. | Otherwise a broken page is found by the first user who opens it. |
| Encoder, exception text and Struts DTD lints | Keep | The new page writes every value safely and uses the agreed words for a missing right. | It stops typed text from running as a script. |
| JSP output policy | Keep | The new page adds nothing to the recorded count. When code leaves an old page, the count is corrected. | The recorded count must match exactly. |
| GET refusal contract | Easier to find | Every new address that saves something refuses a plain link, and Rx joins the automatic search. | Rx is not searched today, so a new address could be missed. |
| Method filter | Keep | New addresses that save are named so that this filter recognises them. | It is a second net behind the check above. |
| Session state source test | Keep | The new page keeps what belongs to a patient with that patient, never with the login. | It stops two open patients from being mixed up. |
| Node tests and case list | Keep | The recorded list of cases is renewed whenever a script test changes. | It shows when a test has disappeared. |
| Browser manifest rules | Keep | Each new browser check is registered in the list. | A check that is not registered never runs. |
| Inline-script and integrity tests | Easier to find | The new page joins this check from the first day and has no script inside the page. | Script in its own file can be tested and checked for changes. |
| View script policy | Easier to find | The new page sends a rule that lets only its own script files run. | The rules of the project ask for it on new pages. |
| CSRF token | Keep | Every save from the new page carries the security token. | Without it the save is refused. |
| Double-save protection | Keep | The new page uses the same receipt, so a double click saves once. | It prevents a second prescription. |
| Struts mapping check | Keep | Every new address points to a real page. | A wrong one gives an error page. |
| Translation checks | Keep | Every new word exists in all five languages. | A missing word would show on the screen. |
| Installed package smoke | Easier to find | The main checks of the new page join the run on the installed packages. | This run meets the real web firewall. |
| Release qualification | Keep | New checks pass three times in a row in both provinces and leave no data behind. | It decides whether a release is ready. |
| Release plan paths | Keep | None of the 47 Rx tests that the release plan names is renamed or deleted. | A missing one stops the release. |
| Coverage records | Keep | Every new or changed server file gets a fresh record, and no record goes down. | It shows code that no test runs. |
| Firewall exclusions | Easier to find | New addresses get two narrow firewall rules of their own, tested with clinical text. The old rules stay for the legacy page. | Without them ordinary directions and every signature would be refused. |
| Licence and clean-room check | Keep | Every new file carries one licence line, and a test reads it. | New work is AGPL-3.0-or-later; reused work is GPL-3.0-or-later. |
| Static analysis | Keep | The new code adds no serious finding. | It finds common security faults. |
| Test names, DCO, PR text | Keep | Test names, sign-off and pictures follow the rules of the project. | Reviewers expect them. |
| CDS change trigger | Keep | Moving shared code starts the export and import tests, so they run with each such change. | A change there starts a long set of checks. |
| Database rules | Keep | The choice of page is a preference. The one new table follows the rules for new tables. | A new table must be registered in five places. |
| Accessibility check | Easier to find | It runs with a card, a panel and the print view open, and a serious finding fails the build. | Today it sees only an empty Rx page and never fails. |
| Screen size and language walks | Keep | The main controls of the new page join both walks. | It finds a button that cannot be clicked on a small screen. |
| Role refusals | Keep | Every new address is tried with roles that have no right to it. | It proves that reception cannot read prescriptions. |
| Merge rules | Keep | Every part of the work has time for a review. | All changes go through a reviewed pull request. |
| Tests: find and stage a drug | Keep | The same steps run on both pages: find a drug, pick it, add a custom drug or a note. | It protects finding the right product. |
| Tests: card fields | Keep | The same steps run on both pages, and every field is compared with the stored prescription. | It protects what a card stores. |
| Tests: directions, quantity, price | Keep | The same directions give the same dose, quantity and price on both pages. | It protects dose text and quantity. |
| Tests: save, double save, lost reply | Keep | The same double clicks and lost answers are tried on both pages. | It protects one saved prescription for each save. |
| Tests: one patient per window | Keep | Two patients are open at once, on the new page and on one page of each kind. | It stops a drug from reaching the wrong chart. |
| Tests: renewal | Keep | The same renewals run on both pages, and in British Columbia too. | It protects what a renewal copies and what it clears. |
| Tests: profile, discontinue, delete, order, hide from CPP | Keep | The same steps run on both pages; the check of the arrows stays with the legacy page. | It protects the medication list and its history. |
| Tests: indication from the profile | Keep | The same steps run on both pages: add a reason and archive it. | It protects the recorded reasons. |
| Tests: favourites | Keep | The same steps run on both pages: add, edit, group and use a favourite. | It protects saved favourites and their doses. |
| Tests: allergy list and entry | Keep | The same steps run in the new Allergies panel and on the legacy page. | It protects allergy records. |
| Tests: allergy, interaction, renal and Limited Use warnings | Keep | The same pairs of drugs and allergies give the same warnings on both pages, on every pull request. | These are safety alerts, and none of them runs on a pull request today. |
| Tests: pharmacy | Keep | The same steps run in the new Pharmacy panel and on the legacy page. | It protects where a prescription is sent. |
| Tests: preview and print | Keep | The printed text of both pages is read and compared. | It protects what the pharmacy reads. |
| Tests: fax and signature | Keep | The same fax steps run on both pages, against a stand-in fax service. | It protects the recipient, the notes and the signature. |
| Tests: who may see and do what | Keep | It runs unchanged, with the new addresses added. | It protects who may see and do what. |
| Tests: clinical prose through the firewall | Keep | It runs on the new page too, on an installed server. | Only these checks find text that the web firewall refuses. |
| Tests: older full-page editor | Keep | The tests stay with that screen until it is removed. | The check follows the screen it protects. |
| 'Unknown' for Long Term, Past Medication and Patient Compliance | Keep | A third choice beside Yes and No for Long Term, Past Medication and Patient Compliance. | It takes back an answer that was given by mistake. |
| Entry action | Keep | Every link into Rx asks one place which page to open. | One place decides, after the patient check. |
| Five public gates | Keep | No change | The project decided that these old addresses keep answering. |
| Other Rx routes with little or no browser check | Keep | No change | Four are used by the pages of today; two of these are opened by a check, the other two need one. The rest stay until the owner retires them. |
