<!--
Copyright (c) 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# CARLOS 2026.08: corrections from the review

The parts of CARLOS that were rewritten for 2026.08 were reviewed against their specifications, the behaviour of the
earlier version and the project's own rules. This page lists what the corrections change for clinics. The number of each
fault is the one in [#7483](https://github.com/carlos-emr/carlos/issues/7483), which describes it: P0 and P1 are serious,
P2 is medium, P3 is minor. A fault without an effect that a user could see is not listed.

Steps for the upgrade are in the
[release notes](release-notes-2026.08.md#after-the-corrections-from-the-review).

## Chart notes and chart pages

- Charts that hold a group note load again, and everyone who may open the chart can read its group notes. (P1-126)
- If a colleague changed a note while you had unsaved text for it, your chart now opens on the newest version and shows
  your text beside it to copy or discard. In clinics that work with programs or facility filtering, unsaved text for an
  older version of a note stays until you discard it. (P1-127)
- The chart's note filter no longer offers a role, because choosing one hid the newer notes. (P1-128)
- After you delete an unused issue while editing a note, you can go on writing, saving and signing in the same window.
  (P1-129)
- Imported eConsult reports now appear in the chart, in an eConsult box next to Consultations. Box titles in the classic
  chart can now also be read by users who may not add to the box. The audit log names the patient when documents of a
  chart are read. (P1-130)
- Clicking in a chart note no longer removes `<` and `>` signs or the text between them; only real template choices
  such as `<a|b>` are replaced. (P1-131)
- Billing opened from the classic note form gets the visit's time on the 24-hour clock. (P2-439)
- A minus sign or divider typed under a list item in a chart note is shown again. (P2-440)
- A note started from a visit without a reason no longer begins with the word "null". (P2-441)
- Opening a note only to read it no longer locks it for others. (P2-442)
- In Medical History, Ongoing Concerns and the other chart boxes, CARLOS now says when it cannot read a date instead
  of leaving it out, and a date can be removed by emptying its box. (P2-443)
- When a group note is changed or signed after it was entered in other charts, CARLOS asks whether to show the new
  version there, and a chart with an earlier version says so. (P2-444)
- The group note window again lists every patient who has the note, and a wrong patient can be removed. (P2-445)
- Programs that read chart items through the REST service get start, resolution and procedure dates as they were
  entered. (P2-447)
- The chart now says when a note filter is in use and names it, and the button that applies the filter is called
  "Apply filter". (P2-448)
- Pressing Enter in the box for medical, social and other history now saves the item; it used to copy its text into
  the encounter note. (P2-449)
- New Note works while a chart's notes are still loading or after they failed to load: the note starts empty, its
  draft is saved, and it is no longer joined with a second note. (P2-450)
- When the date, encounter type and issues of a chart note fail to load, the page says so, loads them again and goes on
  saving drafts. (P2-543)
- Clicking Sign & Save twice no longer says that the note was not saved. The note is stored once, and the chart closes
  or billing opens. (P1-16)
- After a prescription was pasted into a note, a reload of the chart opens the newest version of that note, or your
  unsaved text. (P2-556)
- The chart shows a patient's measurements on MariaDB 11.4 to 11.6 again. (P1-139)

## Patient record

- When Preferences was saved without a health card type or sex, new patients again start with the clinic's own
  province and sex. (P1-132)
- In a clinic that hides the clinic status or rostering section, saving the Master Record no longer erases the
  provider, care team, referral doctor or roster values behind it. (P1-133)
- Saving a change to a patient record no longer replaces a title, official language, health card type, country,
  newsletter choice or termination reason that is not in its list, and no longer erases the PCN indicator or the
  values of a section the clinic has turned off. (P1-134)
- A spoken language that is not in the list is kept when a patient record is saved, and 'Bokmål, Norwegian' is spelled
  correctly. (P1-135)
- An empty health card type stays empty when a patient record is saved, and an OHIP claim for a patient whose card
  type is 'Other' is left out of the claim file with a message that says why. (P1-136)
- A date box no longer turns a typed date it cannot read into another date: the text stays, is marked with a message
  that shows how to write the date, and the form is not saved until it is corrected. A third-party payment can no longer
  be saved with a date that does not exist, such as 31 February. (P1-137)
- The Add Patient page no longer offers consent types that the clinic has switched off. (P2-451)
- The Master Record now refuses a health number that another patient already has, also when that patient's card has no
  version code. (P2-452)
- Saving a Master Record no longer empties the public health unit and three other stored values that the form does not
  show; a unit that was switched off in the list is kept and marked inactive. (P2-453)
- The audit page of a patient now shows who changed a consent, and the old and the new choice. (P2-454)
- Updating a row of an outdated waiting-list page no longer puts a removed patient back on the list; the page says so
  and shows the typed note. (P2-455)
- A waiting-list change with an unreadable date is now refused with a message, and the patient keeps their place on
  the list. (P2-456)
- The SOAP operation `getConsentedDemographicIdsAfter` now returns only patients who agreed, no longer patients who
  refused. (P2-457)
- Registering a patient from an unmatched MDS or OLIS report now starts on the province of the report. (P2-458)
- Receptionists and other staff without the patient-search right no longer see a security error inside Add Patient and
  the Master Record. (P2-459)
- Edit in Health Care Team opens for every professional contact, whatever the role, and saving no longer changes the
  specialist's specialty in the clinic's directory unless that was the value shown. (P2-460)
- When a new patient cannot be registered, for example because the health card number is already in use, the form
  stays filled in and says why. (P2-461)
- The optional Program Admissions section of the patient form, which saved nothing, is gone. (P2-462)
- The patient record says in the user's language whether consent was given or refused. (P2-463)
- The patient record, patient search, day sheet and appointment pages name the patient's doctor also when the doctor
  has left ("Inactive") or was added after login. (P2-464)
- Health Care Team lists only professionals; family stays in Manage Contacts. (P2-465)
- Search for outside providers in Health Care Team works in every language. (P2-466)
- Update in a waiting list saves the row it stands in and asks before other changes are lost. (P2-467)
- Moving through an empty Status Number field no longer changes the First Nation answer. (P2-468)
- The REST answer about a patient lists doctors, nurses and midwives each in their own list. (P2-539)
- When two people save the same record at the same moment on MariaDB before 11.6.2, for example 11.4, the later save no
  longer puts back values the other one has just changed. This was shown for a
  patient's health number; appointments, faxes, documents and login records were read in the same way. (P2-557)

## Prescriptions, allergies and preventions

- An allergy start date that does not exist, such as 30 February, is now refused with a message instead of being saved
  as another date; a new age of onset must be a number. (P2-402)
- When the chart note for a discontinued medication cannot be saved, the medication now stays active and can be
  discontinued again; nothing is half saved. (P2-403)
- Choosing a favourite for a drug that is already in the draft now shows a message instead of doing nothing. (P2-404)
- New prescription cards start at quantity 30 again for prescribers who saved Preferences with an empty default
  quantity. (P2-405)
- If the configured Ontario formulary file is missing, limited use codes and drug prices now come from the stored or
  bundled formulary, and a warning is logged. (P2-406)
- A new prescription card no longer picks up another prescriber's default quantity when both add a drug at the same
  moment. (P2-407)
- Adding a drug that is also being re-prescribed now shows both cards, and Save is no longer refused because of a
  hidden card. (P2-408)
- When a prevention dated only to its year or month is edited, the form shows the recorded date and adds a note to the
  comments that the exact day is unknown. (P2-410)
- The Rx profile view preference saves the ticked views again; providers whose prescription page had lost its filter
  links see all of them again. (P2-411)
- Text stored in a pharmacy name, a drug's dispense interval, a drug indication or the clinic header is always shown
  as plain text on the prescription pages. (P2-412)
- Reordering the medication list no longer discards prescriptions you have not saved, and the arrows appear only where
  they move the drug. (P2-413)
- The outside provider's name and the reasons in the medication list are always shown as plain text. (P2-414)
- When the clinic requires the long-term question, every prescription must have an answer before you can save.
  (P2-415)
- Deleting an immunization set works in every language; in French, Spanish, Polish and Portuguese it did nothing
  before. (P2-446)

## Labs and inbox

- The classic inbox no longer leaves out hospital reports when you scroll down. (P1-03)
- An Alpha report no longer shows single results that its formatted result replaces, and no longer hides the row of a
  named result. (P1-04)
- Alpha and CDL lab reports are read in every HL7 version. (P1-06)
- Alpha lab results that carry several abnormal flags, such as normal and very high, are again marked abnormal in the
  report, the inbox and the chart. (P1-18)
- Lab messages in an HL7 version that the laboratory's own reader does not know now show all their results, and a lab
  file whose results cannot be read is refused instead of being filed as an empty report. (P1-106)
- A lab file that cannot be read under the chosen lab type is now refused, so it can be uploaded again under the right
  type, and "Already uploaded" now names the lab type and date of the first upload. (P1-107)
- The PDF of a lab report made only of text now prints every result, also when a section has only one, and a long
  report starts on the first page instead of leaving it empty. (P1-108)
- When a laboratory sends one text result in several lines, all lines are now shown on screen, in the PDF and in the
  lab history, not only the first. (P1-109)
- Lab results that arrive with several abnormal flags (for example N and HH) are now marked abnormal in the inbox, on
  the report and in the chart for MEDITECH, Interior Health, CDL, TRUENORTH, Spire, BioTest and MDS labs. (P1-110)
- Comments of CDL and Alpha lab results are now shown in full, also when the laboratory sends them in several lines or
  with a `^` or & in the text. (P1-111)
- Excelleris Ontario results are now filed in the chart under the date the specimen was collected, lab times with a
  time-zone offset or fractions of a second are read for all laboratories, and no lab upload dates a result by the
  moment of the upload any more. (P1-112)
- Manually entered lab results, units and notes keep the characters `^` `|` `~` and &, for example 10^5 CFU or
  x10^9/L. (P1-113)
- A manually entered lab keeps its results when the note has several lines. If CARLOS cannot read a lab back, it is
  not saved and the form stays open. (P1-114)
- Alpha and CDL reports show and keep a date that has only a year, a month or an hour, and such CDL reports are no
  longer refused. (P2-346)
- A CDL, Alpha or Epsilon report whose birth date is partial, differs from the chart or cannot be read is no longer
  filed to that chart by the health number alone, and the report shows the birth date as it was sent. (P2-347)
- A lab label can be removed with its own "Remove label" button. (P2-348)
- The OLIS notice that results are blocked, or were released under a consent override, now appears in the inbox
  preview and on the printed lab report. (P2-349)
- The classic inbox no longer freezes the browser. (P2-350)
- The classic inbox says when it could not be loaded and offers a retry. (P2-351)
- The classic inbox loads all results, also when the first ones fit in the window or may not be shown to the user, and
  Inbox Hub no longer stops at a page of hospital reports that the user may not see. (P2-352)
- A stored electronic referral no longer opens another patient's consultation: it opens in the lab viewer, which shows
  the patient but may not show the text of the referral, and one item that cannot be shown no longer empties the inbox
  preview. (P2-353)
- Appointments from a PHS/STAR hospital feed are now read in HL7 versions 2.3, 2.3.1, 2.5, 2.5.1 and 2.6. (P2-354)
- The page for splitting a document can be used with the keyboard. (P2-355)
- The number of hospital reports beside the inbox now matches the list, and each report shows the date the inbox
  searches by. (P2-356)
- Deleted documents no longer count as new in the inbox. (P2-357)
- When the inbox searches by the date received, it now lists documents that arrived during the last day of the search.
  (P2-358)
- A lab file is no longer refused when a patient's birth date has only a year, or a year and a month. (P2-359)
- A hospital (PHS/STAR) update no longer erases the address parts, phone or sex it leaves out, and no longer makes a
  deceased or inactive patient active. (P2-360)
- The temporary hospital number in a PHS/STAR update is now stored, so later messages with that number find the
  patient. (P2-361)
- The lab upload page now says when a hospital file changed nothing, for example because the patient is not on file,
  and the file can be sent again. (P2-362)
- All of an Alpha laboratory's notes about the patient are shown. (P2-363)
- New CDL reports are dated by their collection time and linked to their corrected versions. (P2-364)
- Excelleris reports show when they last changed, also when one of their times is missing or unusual. (P2-365)
- Dynacare reports show the text of the notes about the patient. (P2-367)
- A lab section that is interrupted by another section is shown and printed once. (P2-368)
- A BioTest, CDL, Spire or TrueNorth report that is sent again unchanged is not filed twice. (P2-369)
- XML lab files with escaped line ends are filed. (P2-370)
- A manual Dynacare lab without a flag is no longer shown as normal. (P2-371)
- Key Pair Creation checks the server's own key pair before it hands out a key file. (P2-372)
- Accents and signs in lab files that are not in UTF-8 are kept, and such labs are linked to patients with accented
  names. (P2-373)
- PathNet uploads now store results for doctors who are not in CARLOS as unclaimed, and deliver a result to every
  current account of the doctor. (P2-374)
- The PathNet lab page shows the report again, and no longer offers Acknowledge when the report has no patient record.
  (P2-376)
- Clinics that have turned on CML, MDS or PathNet labs now see them in the Inbox and in its totals. (P2-377)
- A patient's lab list no longer stops at an MDS lab whose stored message is missing; it shows that lab as
  unavailable. (P2-378)
- In BC, Excelleris files sent through the SOAP upload service are stored and matched to the patient like files from
  the upload page. (P2-379)
- A laboratory's remark about the patient now appears in the inbox preview and on the printed lab report. Printing a
  BC pathology report that was sent as rich text works again. (P2-380)
- A lab result that arrives with a test code but no test name is now shown in the lab viewer, the inbox preview and the
  printed report, under its code, instead of being left out. The printed report of a MEDITECH lab now also contains the
  results and comments of an order that came without a name. Results that come without a test code show their names in
  the viewer and the inbox preview too, and an Excelleris BC result without a code is no longer left out when it is the
  only one of its order. (P2-381)
- In the preview of the classic inbox, Comment opens with your stored comment, and the preview shows the new comment
  after you save it. (P2-382)
- The preview of the classic inbox marks results whose disclosure the patient has blocked, as the full lab viewer
  does. (P2-383)
- On the HL7 Lab Upload page, the lab type typed under "Other" is now used, and a type CARLOS does not know is refused
  before the file is stored. (P2-384)
- On a corrected BC PathNet report, the version links open the other version of the same report instead of an HL7 lab
  that happens to have the same number. (P2-385)
- After results are filed, the classic inbox no longer skips unread results further down. (P2-386)
- Birth dates and other values of lab reports are no longer written to the server log. When a lab file cannot be read or
  stored, CARLOS no longer repeats its text in the server log. (P2-530)
- The patient export names the provider who acknowledged a lab as its reviewer. Before, it could name any provider the
  lab was sent to. (P2-531)
- Text reports from MEDITECH and Interior Health labs, such as radiology and pathology, now show in the inbox preview,
  and in the full viewer also when the lab sent no name for the order. Measured results in such reports keep their
  name, flag, reference range and units. A comment below a line of text is printed.
  ([#7348](https://github.com/carlos-emr/carlos/issues/7348),
  [#7374](https://github.com/carlos-emr/carlos/issues/7374)) (P2-533)
- A document that belongs to several patients now appears in the inbox for each of them. (P3-01)
- When filing or forwarding is blocked because the session ended, the inbox asks to refresh instead of saying that
  access is missing. (P3-17)
- Older CDL reports that showed no date now show their collection date, and their corrected versions are linked.
  (P2-542)
- The chart's list of BC PathNet reports now always shows the patient's own reports. (P2-546)
- Lab reports of BioTest, GDML, MDS, TrueNorth, Interior Health, CML, CLS, Spire, Excelleris Ontario and HHSEMR show the
  birth date as it was sent, also when it is not complete, and are no longer filed in a chart with another birth date.
  (P2-548)

## Hospital reports (HRM)

- Hospital reports that start with a byte order mark can be opened again. A report CARLOS cannot read is now listed as
  unreadable in the chart and the Inbox instead of missing. (P1-07)
- CARLOS now records in its audit log who moved, changed, signed, forwarded or printed a hospital report, who rotated,
  split or shortened a document, and which records were queued for an Ocean referral. (P1-08)
- A hospital report that is sent again with the patient corrected is now linked to the original report. (P1-30)
- CARLOS warns about each hospital report that is too large or has a file name it cannot use, and fetches large ones
  after the maximum size is raised. (P1-31)
- Accents, dashes and symbols in hospital reports that are not sent in UTF-8 are kept, and CARLOS says when it
  converted a report. (P1-32)
- Hospital reports go to the active provider of the addressed college when a licence number occurs more than once, and
  stay unassigned when it is unclear who is meant. (P1-67)
- When a hospital sends a new version of a report, the original keeps the record of who signed it and when, and the
  new version goes unsigned to everyone who held an earlier one. (P1-68)
- In the Inbox, only the newest version of a hospital report is listed, and filing it no longer brings an older or
  cancelled version back as new. The chart, the report list and the attachment pickers also show only the newest version
  when copies for different recipients arrived. (P1-69)
- Downloading the attachment of a hospital report is now recorded under the patient in the audit log, even if the
  connection breaks. (P2-06)
- The text of a hospital report's description no longer reaches the server log when its preview fails. (P2-07)
- Fetching hospital reports no longer stops after a server crash with a wrong clock, and administrators are alerted
  when downloads are skipped repeatedly. (P2-29)
- A category and display name set for one hospital's reports is no longer used for reports from other hospitals.
  (P2-32)
- The HRM settings page refuses server fingerprints that can never match and accepts all common forms of a SHA-256
  fingerprint. (P2-33)
- Hospital reports about two different patients are no longer shown as versions of one report. (P2-34)
- The HRM settings page shows when a stored key can no longer be read and has to be entered again. (P2-35)
- Stored hospital reports of up to 64 MB open and are exported again; a larger one is listed as "Too large to open".
  (P2-58)
- The "HRM Documents" heading in the chart opens the patient's list of hospital reports again. (P2-105)
- Unread hospital reports in the chart are marked with asterisks, like unread lab results. (P2-106)
- The chart's quick-open box lists every hospital report with its date. (P2-107)
- Printed hospital reports show the report time in the clinic's time zone, as on the screen. (P2-108)
- The hospital report page warns about an outdated version by the date of the hospital's message, as the inbox does.
  (P2-109)
- CARLOS checks the OntarioMD hospital report server at most every 30 minutes; shorter intervals already set count as
  30 minutes. (P2-110)
- Hospital reports sent in other encodings keep the patient's name and are linked to the patient. (P2-111)
- A corrected hospital report sent under the same file name is received also when files are left on the server.
  (P2-112)
- A received hospital report is safely on disk before the copy on the hospital's server is deleted. (P2-113)
- A hospital report is no longer lost when the database connection drops while it is being saved. (P2-114)
- A hospital report that is also addressed to someone CARLOS does not know now stays on the unclaimed list until staff
  settle it. (P2-115)
- A hospital report that staff removed from a chart no longer returns there when the hospital sends a new version.
  (P2-116)
- When staff moved a hospital report to another chart, a later amended or cancelled version is now connected with it.
  (P2-117)
- Imaging and cardio-respiratory hospital reports now arrive in the category that your clinic mapped to them. (P2-118)
- Automatic download of hospital reports keeps running when the clock of the server is set back. (P2-119)
- Everyone who may read hospital reports can now fetch them at once from the Inbox and is told whether it worked.
  (P2-120)
- A hospital report download that breaks off is now shown as failed and counts towards the outage alert. (P2-121)
- New hospital reports arrive even when the hospital server does not let CARLOS delete the ones already fetched, and a
  report that failed once is tried again even if another file keeps breaking off the download. (P2-122)
- HRM administrators get one alert for each outage and see the number of open alerts in the Administration menu and in
  the Inbox. (P2-123)
- A hospital report with only a year, a month or no date now shows exactly that, instead of a made-up full date.
  (P2-124)
- Hospital images print whichever way the sender wrote the file type, and files that CARLOS cannot print offer the
  download instead of an error page. (P2-126)
- Printed hospital text reports show the patient's name, date of birth, health number and page number on every page.
  (P2-127)
- Printed hospital text reports carry the clinic's confidentiality statement on every page. (P2-128)
- A cancelled hospital report is shown as cancelled even when the hospital sent no message date; if CARLOS cannot tell
  which version is newer, the row says "A version was cancelled". A report that is sent again after it was cancelled is
  shown as current again. (P2-130)
- Searching the inbox by patient name or health number now also finds hospital reports that are not yet filed to a
  chart. (P2-131)
- "Mark as Independent Report" now keeps the two reports apart in the chart and the inbox; reports separated before
  this update must be marked once more. (P2-132)
- A search for all providers in the classic inbox now lists hospital reports that are routed to a provider. (P2-134)
- CARLOS says when a hospital file holds more than one report and that it shows only the first. (P3-35)

## Ontario laboratory results (OLIS)

- Importing from the OLIS search leaves out reports of another patient, and asks first when the name differs or a
  detail is missing. (P0-04)
- One patient's consent block no longer hides the OLIS results of other patients in the same stored message. (P0-05)
- OLIS results imported over FHIR now appear on flowsheets and graphs under the date the specimen was collected, not
  the date of the import. (P1-34)
- OLIS results now show collection and report times in the clinic's local time. (P1-35)
- Results that OLIS returned for a test request with a consent block are now shown and marked as sensitive, instead of
  being hidden. (P1-36)
- OLIS reports no longer show the time of the download as the collection time when OLIS sent none. (P1-38)
- OLIS reports no longer take a hospital record number for a health number, and they keep the province of the health
  number. (P1-39)
- OLIS results imported while a merged chart is open now go into the chart that remains, and the page names it.
  (P1-40)
- Printing or importing an OLIS report, a refused import or print, and opening the OLIS consent and transaction
  reports are now recorded in the audit log. (P1-41)
- If an OLIS result is already in CARLOS, importing it again now puts it in your inbox and in the chosen chart, and
  the page tells you that it was already stored. (P1-62)
- Each antibiotic sensitivity panel in an OLIS report now names the organism it belongs to, or says that the organism
  is unknown. (P1-63)
- OLIS reports now show the specimen collector's comment and the test method, and list tests and results in the order
  the laboratory intended. (P1-64)
- OLIS search results now show the collection date, status, practitioners and patient, with the newest first, and can
  be sorted and filtered. (P1-65)
- After the Ontario Health consent window, the OLIS search now continues with the override, and says when the consent
  was cancelled or failed. (P1-66)
- The label of a lab report is no longer copied to another patient's OLIS report. (P2-38)
- Repeated OLIS reports without a health number are recognised, and a correction returns to the doctor who reviewed
  the earlier report. (P2-44)
- The OSCAR 19 import guide now says that stored OLIS reports are kept and that searching OLIS needs a new setup.
  (P2-72)
- The consent report now lists every decision to override an OLIS consent block, also when the provincial consent step
  could not start. (P2-73)
- OLIS searches no longer fail when the answer contains a warning in the form that the provincial guide prints.
  (P2-75)
- A report that OLIS sends again in another answer is no longer stored a second time. (P2-77)
- Clicking Import twice no longer stores an OLIS result twice. (P2-78)
- A lab report that arrives both from the laboratory and through OLIS is filed once when both copies say the same.
  (P2-79)
- OLIS reports find their clinician by licence number, profession and province. Fill in the licence type of the
  providers listed on the OLIS settings page. (P2-80)
- Information that came with an OLIS order is shown apart from the laboratory's results. (P2-81)
- The OLIS transaction log names the practitioner for whom results were requested, and shows the transaction numbers
  of OLIS. (P2-82)
- OLIS reports read over FHIR keep the version code of the health card. (P2-83)
- OLIS sensitivities stay with the organism they belong to. (P2-84)
- Stored OLIS reports now show the version code of the patient's health card. (P2-85)
- When OLIS says that it left out results for lack of patient consent, the stored report now shows that notice.
  (P2-86)
- OLIS times from a laboratory in another time zone are now shown in the clinic's own time. (P2-87)
- An OLIS report with only some of its results is now called partial and no longer corrected. (P2-88)
- An OLIS search by date now covers whole days at the clinic, including results from the evening. (P2-96)
- Ontario Health's OLIS code lists can be uploaded as CSV UTF-8 as they are; CARLOS finds the columns by name, shows
  how many codes were loaded and refuses a file that is not a code list. (P2-99)
- On the OLIS search page, test request and result codes can be found by typing part of their name or code, and the
  page says when a list is shortened. (P2-100)
- The Ontario Health consent window on the OLIS search page can print the consent form. (P2-102)
- OLIS results can be sorted and filtered by result name, value, units, flag and result status. (P2-103)
- A new OLIS search now clears the earlier results first, says so when it fails or gets no answer, and marks an
  incomplete result list on the page and on the print. (P2-104)
- A report from OLIS now follows the lab forwarding rules. A report for a clinician who has left goes to the patient's
  doctor or to the unclaimed inbox. (P2-536)
- Print PDF on the OLIS search page now prints every report of the search with its attached documents, and every page
  of a longer report names the patient and the report. (P3-42)

## Provincial drug history (DHDR) and context service

- In the DHDR history, dispenses that a pharmacy reversed or did not complete are now marked and struck out, on screen
  and in print, and are no longer counted. (P1-26)
- The CARLOS side of the DHDR comparison leaves out deleted prescriptions and shows doses that were recorded only in
  words. (P1-27)
- When a patient has blocked part of their provincial drug history, CARLOS now lists the records DHDR did return and
  says that some are blocked. (P1-28)
- DHDR dispenses show "as needed", the route and the instruction for the patient. (P2-26)
- The DHDR printout marks patient details that do not match CARLOS, and its warning is always printed in full. (P2-27)
- The DHDR consent report finds decisions recorded on a chart that was merged later when you filter by last name.
  (P2-28)
- DHDR events sent for a different patient, or without a patient, are marked with the patient details DHDR sent, on
  the page and on the printout. (P2-135)
- When DHDR returns records CARLOS cannot read, the page says so and no longer reports that no records were found.
  (P2-136)
- The CARLOS side of the DHDR comparison names the outside prescriber of a prescription instead of the user who
  recorded it. (P2-137)
- When DHDR does not know a patient's health card number, the page now asks the user to check the number instead of
  saying that DHDR is not available. (P2-138)
- eConsult and the OLIS consent step no longer send a health card number from another province, or one without a card
  type, as an Ontario number; the page says what is missing in the chart. An OLIS search says when the health card is
  from another province, instead of reporting that nothing was found. (P2-139)
- The registration form for SMART apps now says that a patient chart can open only the app whose address is entered in
  the eReferral and eConsult settings. (P2-140)
- When eConsult is opened for several patients before ONE ID is connected, each window now goes on with its own
  patient and shows the patient's name first. (P2-141)

## Documents

- Splitting a scanned document into a new one works again; the new document is dated today. (P0-01)
- A hospital report that the sender cancelled now says so when you open it; it was shown as a corrected version.
  (P1-29)
- An uploaded document or received fax without a patient can again be assigned to a patient from the inbox. (P1-115)
- When you change the patient in Incoming Documents, the previous patient's doctor is taken off the list and no longer
  receives the document. (P1-116)
- The hospital report viewer shows the attachment of the report on screen, also when the same file was stored twice or
  without a checksum. (P2-05)
- A hospital report opened through Related Reports from the inbox closes after sign-off and stays with the same
  patient. (P2-125)
- A document split from another one lists the creator of the original document as responsible provider, not the user
  who split it. (P2-387)
- The upload page sends every chosen file, also when a row is removed or a file is added while others are being sent.
  (P2-388)
- The upload page offers only the queues you may use and shows the reason when a file is refused. (P2-389)
- In the window that splits a document, a page rotated before its preview has loaded no longer stays blank. (P2-390)
- The window that splits a document asks before it closes when arranged pages have not been saved. (P2-391)
- Two documents uploaded under the same file name can both be refiled to one queue; copies that were already waiting
  in a Refile folder before the upgrade are no longer marked as refiled. (P2-392)
- A document's observation date that does not exist, such as 30 February, is refused with a message instead of being
  saved as a day in the next month. (P2-393)
- The audit log names the patient when the pages of a document are viewed one by one. (P2-394)
- Incoming Documents accepts an observation date typed with slashes or dashes, and no longer files a document without
  its date. (P2-395)
- The audit log names the patient when an incoming fax or scan is filed. (P2-396)
- The document viewer always shows the names of linked providers, also straight after signing in and for providers who
  have left. (P2-397)
- On the older page for uploading several documents, a refused file no longer stops the files after it. (P2-398)
- On the older upload page, choosing "None" as provider files the document under Unassigned. (P2-399)
- A document without a patient now says "Not assigned" instead of showing your own name. (P2-400)
- Saving a change to a document keeps its type when the clinic no longer offers that type. (P2-401)
- On Pending Docs, a document that is moved to another patient now shows that patient at once. Before, its chart,
  tickler and message buttons still opened the former patient's record. (P2-532)

## Forms, flowsheets and measurements

- On the CDM Indicators flowsheet, depression, retinopathy and the related rows name the finding again, so a recorded
  Yes no longer reads as a completed check. (P1-119)
- Printing a Rourke 2017 or 2020 record now saves what is on the page first, so the PDF always shows today's entries.
  (P1-120)
- The printed BC Antenatal Record 2020 no longer cuts long entries: text shrinks to fit its box, and very long entries
  are repeated in full on an extra page. The gestational age by ultrasound (GA by US) on page 1 now prints. (P1-121)
- Printed Rourke 2017 and 2020 records show each mark beside the question that was answered. (P1-122)
- Printed Rourke Baby Records (2017 and 2020) now show every check and X beside the item it belongs to; some were
  missing or stood beside another item. Reprint a record if the earlier print is being relied on. (P1-123)
- BC Antenatal Record 2020: the referral hospital on page 2 now stays on the form after saving, and a new form no
  longer shows the word "null" there. (P1-124)
- GAD-7 scores can be entered on new installs in Ontario and British Columbia. (P2-265)
- The CDM Indicators flowsheet shows kg and cm beside weight, height and waist again, on screen and in print. (P2-416)
- A flowsheet item can no longer be saved without a measurement, and a flowsheet that holds such an item opens again.
  (P2-417)
- The Periodic Health Visit flowsheet no longer shows or prints reminders its rules hide for the patient's sex or age.
  (P2-418)
- Flowsheet reminders for vaccines and Pap tests now follow the Preventions records and no longer say "has never been
  reviewed" beside a recorded dose. (P2-419)
- A custom flowsheet made for one patient or provider is offered only there, and a custom flowsheet that is switched
  off no longer opens in place of the built-in one. (P2-420)
- Custom flowsheets now open from the chart with the measurements that were added to them. (P2-421)
- A custom flowsheet made from a template now holds all of the template's items, and an empty one no longer breaks the
  built-in flowsheet. (P2-422)
- In the flowsheet item editor, a changed validation is now saved with its own limits, and the page says so when
  saving fails. (P2-423)
- The growth charts of the original Rourke form now show the head circumference at birth and the measurements at one
  week. (P2-424)
- The measurement dialog of the Rourke and BC antenatal 2020 forms now refuses values the measurement type does not
  allow and missing, unreadable or future dates, and says why; the other measurement entry pages and the Vascular
  Tracker also refuse dates in the future. (P2-425)
- Custom Print of a flowsheet now prints the Last Only or Out of Range view that was chosen and says so on the sheet,
  Last Only shows one prevention and one prescription, and Select All reaches every item. (P2-427)
- Update Flowsheet keeps rules that hide an item by age, sex or a Yes/No answer, accepts values such as -1, `>=` and
  `<=`, and no longer switches off the marking of high blood pressures and INR values. (P2-429)
- Picking an earlier reading in the measurement dialog and changing its date now adds the reading to the chart.
  (P2-431)
- The Discharge Summary form and its printout show the clinic's own name, phone and fax. (P2-432)
- On the Rourke 2017 and 2020 records the start of pregnancy can be typed as a whole date, and a date that cannot be
  right is refused with a message. (P2-433)
- Six British Columbia forms show the red Synchronize link and the "VIEW PAGE" label again. (P2-436)
- Rourke records and the measurement history show a child's age in completed days, weeks, months or years. (P2-437)
- In British Columbia, Add Patient now starts with British Columbia in both address lists and no longer puts 905- in
  the phone field. (P2-469)
- The CDM Indicators flowsheet again colours a blood pressure when both numbers are above target. (P2-541)
- The Periodic Health Visit flowsheet lists Shingrix and Zostavax on their own lines and no longer files a shingles
  vaccine as chickenpox vaccine. Its Adacel line lists and records the adult vaccine (Tdap) instead of the one for
  children. Doses that were already filed under the wrong type have to be corrected by hand. (P2-547)

## eForms, letters, consultations and fax

- Opening a saved Rich Text Letter can no longer run hidden script that someone put into it, and it no longer changes
  brackets in the text that follows a picture. (P1-09)
- Forms whose scripts write pictures into the page work again on screen and in the PDF. (P1-11)
- A form that names the same script twice runs it once in the PDF, so such forms print again. (P1-12)
- eForms and letters that were signed in OSCAR 19, or before the clinic changed its application path, show their
  signature again on screen and in the PDF, fax and attachment; if a signature cannot be loaded, the form says so.
  (P1-19)
- Pictures, style sheets and scripts of an imported eForm can stay in their own subfolder; they load on the page and
  in the PDF. (P1-20)
- A checkbox that starts ticked, or a list with default choices, now stays empty in the saved eForm after you clear
  it. (P1-95)
- When several checkboxes of an eForm share a name, the saved form now shows the ones you ticked; the Ontario lab and
  Rourke forms have separate names for boxes that shared one. (P1-96)
- Numbers, dates, times and similar entries in eForms are now saved and shown as typed. (P1-97)
- Import, Active Medications and Long Term Medications on a consultation request now include long-term drugs whose end
  date has passed or is empty, as the chart does. (P1-98)
- The consultation page now shows the status of the latest fax to the specialist, with its date and time. (P1-99)
- An email sent with the chart-note option now stores its note when programs are off, and the page says so if a note
  could not be stored. (P1-100)
- eForms made with "Strict User Signatures" now stamp the signature of the signed-in user; forms made earlier must be
  generated again. (P1-101)
- Visual eForms with "Include Set Tickler" now create the promised tickler for the patient's main provider, and say so
  when they cannot. (P1-102)
- Changing the default fax number of a form in the Visual eForm Editor that already had one now saves the new number
  instead of keeping the old one. (P1-103)
- Opening a second form in the Visual eForm Editor no longer carries over the previous form's default fax number or
  "Set Tickler" option into the newly opened form. (P1-104)
- Saving a change to an existing consultation request no longer replaces its referring practitioner with the signed-in
  user when the form does not show the practitioner list. (P1-105)
- Times of day in daylight saving time are stored as entered: specialist appointments on consultation requests, visits
  booked by other programs, and the saved time of eForms and messages; clinics should check existing records with the
  queries in [Stored times of day](stored-times-of-day.md). (P1-138)
- A clinic's own scripts whose names resemble the library's (`faxControlTotals.js`, `drstamps.js`) run in the PDF
  again. (P2-09)
- A PDF of an eForm or letter is held back when its signature would not be visible in print, also when it is only
  invisible or transparent. (P2-268)
- A form that shows a page of the eForm image folder in a frame prints that page in the PDF. (P2-269)
- Pictures chosen from a list, or whose address a form keeps in a hidden field or an SVG drawing, appear in the PDF.
  (P2-270)
- Pictures whose address in a form writes a space as a plus sign appear in the PDF and fax again. (P2-271)
- Forms stored without a document type, as many OSCAR 19 forms are, can be laid out differently in the PDF than on
  screen; the eForm compatibility page explains it. (P2-272)
- Imported forms with a comment or an XML line before the document type print with the same layout as on screen.
  (P2-273)
- A letter keeps an embedded SVG picture in its PDF, and CARLOS asks first when something of a letter cannot be
  printed. (P2-274)
- A consultation letter lists under CC only the people chosen for this letter, no longer recipients of earlier faxes.
  (P2-275)
- CMYK TIFF files and very large scans attached to a consultation now print and fax; a JPEG 2000 image is refused with
  a message that names the attachment and its format. (P2-276)
- The specialist lists of the consultation form no longer offer specialists marked "hide from search" or services that
  are no longer in use. (P2-278)
- The list of a patient's eForms now shows every form, also imported ones without a date or time. (P2-279)
- Doctors without administrator rights now see a specialist's referral instructions, address and linked eForm on the
  consultation form. (P2-280)
- eForm field names of up to 255 characters are now stored whole, so a later form can read those answers; a form or
  report that asks for a name cut at 30 characters must be changed to the full name, and an older table of the eForm
  report tool must be removed and added again to get a column for each long name. (P2-281)
- A chart note from an eForm is now saved also in a clinic that renamed or removed the role "doctor". (P2-282)
- Forms marked as patient-independent show and count the values of their earlier copies again. (P2-283)
- Forms whose text areas end in upper case or have no end tag open again. (P2-284)
- CARLOS warns before it hands out a PDF in which a visible picture is broken or a stored signature failed. (P2-287)
- When a form's layout file is missing, CARLOS names the file instead of printing a PDF without values. (P2-288)
- Pictures that a form names by the short address `displayImage?imagefile=` appear in the PDF. (P2-289)
- A signed eForm prints its signature also when the signature box was never drawn in the eForm Generator. (P2-290)
- A signature whose position is a decimal or negative number, or has a unit, prints in the PDF where the screen shows
  it. (P2-291)
- A signature or stamp that was cut and pasted in a letter is printed in the PDF. (P2-292)
- After a failed send the email form comes back with the text, the attachments and the encryption choices. (P2-293)
- An unconfirmed email can be marked as resolved or copied 15 minutes after it was sent, with a warning that the
  patient may already have it. (P2-294)
- When the mail service does not confirm an email, CARLOS says that delivery is unconfirmed and asks staff to check
  first, instead of calling it not sent. (P2-295)
- Mail account passwords are stored encrypted, and Manage Emails no longer shows the passwords of protected emails.
  (P2-296)
- After a department or institution is updated, CARLOS goes back to the list, and an entry without a name is refused.
  (P2-297)
- A specialist entry that is too long for its field, such as a long referral number, is now refused with a message and
  your entries are kept, instead of being cut short. (P2-298)
- Updating a specialist keeps the stored institution and department, also when the institution no longer lists that
  department. (P2-299)
- Delete and Save buttons on the staff role, schedule, consultation directory and report field pages now work in every
  language, including Polish. (P2-300)
- When an attached document or eForm is missing or cannot be printed, the consultation page, print, preview and fax
  now say so, and the consultation can still be opened and saved. (P2-301)
- Pressing Enter twice on Submit, or reloading the page after Submit And Fax, no longer stores a second identical
  consultation. (P2-302)
- A consultation appointment date that was stored without a time is shown and kept when the consultation is saved
  again. (P2-303)
- A received fax that cannot be fetched now shows as one error row with the number of attempts, instead of a new row
  every minute. (P2-304)
- Manage Faxes shows received faxes again when you filter by fax account. (P2-305)
- Received faxes from SRFax are dated by when they arrived, not by when CARLOS fetched them. (P2-306)
- CARLOS tells you when fax cover page comments are too long, instead of cutting off the end. (P2-307)
- On printed prescriptions a long patient heading no longer runs into the first drug. (P2-308)
- The REST search for consultations returns the appointment date also when no time is set, with the new field
  `appointmentTimeSet`, and follows the sort direction when no sort field is given. (P2-309)
- Encrypted emails get a random password, which you give to the patient by phone or in person; an eForm that sends an
  encrypted email by itself waits for you unless it brings its own password. (P2-310)
- The proposed email password no longer contains "null" when a patient has no health number. (P2-311)
- CARLOS no longer sends an email to a patient who refused email, and shows implied consent as implied. (P2-312)
- A program that reads a stored consultation request now gets the provider who referred the patient. (P2-314)
- A consultation response needs a known referring doctor; older responses without one can be read and searched again.
  (P2-315)
- The eForm tag `current_user_fname_lname_credentials` now fills in the user's name, with the credential when the
  College Type gives one. (P2-316)
- After sending, CARLOS says that the mail server accepted the email; Manage Emails names every state in the user's
  language. (P2-317)
- When an eForm cannot be prepared for faxing, CARLOS now says that the form is saved and that no fax was sent.
  (P2-318)
- When the signature stamp picture is missing, a letter no longer shows a broken picture; CARLOS says that the stamp
  was left out. (P2-319)
- Letters, the supplied missed appointment letter included, name the signer with the signer's own credential (MD, NP,
  RN, RPN or RM) from the College Type in the provider record; physicians without a College Type get their name alone
  until it is chosen. (P2-320)
- The addressee box of the Rich Text Letter finds consultants again, also for doctors without administration rights.
  (P2-321)
- Manage Faxes lists faxed documents as DOCUMENT, and a resent fax keeps its type. (P2-322)
- Reset on the Manage Emails page also forgets the patient of the last search. (P2-323)
- Image names from imported eForm packages are shown as plain text in the eForm image list and in the eForm Generator.
  (P2-324)
- The automatic tickler of an eForm made with the eForm Generator is now due on the intended day, and its text names
  the right order date in the evening too. (P2-325)
- An eForm with an automatic tickler can be saved again, printed and downloaded; if the tickler cannot be created,
  CARLOS says so and still saves the form, and saving a form again does not create a second tickler. (P2-326)
- The eForm Generator now says correctly whose signature stamp a form uses. (P2-327)
- Save in the eForm Generator now keeps layouts of any usual size on this computer, confirms the save, and says so
  when saving or restoring fails. (P2-328)
- With the health care team shown on consultation requests, a request to a specialist outside the patient's team opens
  again. (P2-330)
- Changing the letterhead of a consultation request back to the clinic now brings the clinic's own address, phone and
  fax. (P2-331)
- New Consultation opens for patients without a provider on the chart, also when your OSCAR 19 settings refer in the
  chart provider's name. (P2-332)
- When a clinic locks the referral date, updating a consultation request no longer moves the date to today. (P2-333)
- Updating a consultation request no longer clears a team, an appointment instruction or "patient will book" that the
  form does not offer. (P2-334)
- A consultation request keeps the letterhead of a provider who has left or a program that has closed. (P2-335)
- New Consultation opens when a team name has an apostrophe or an ampersand, and so do tickler attachments with such
  names. (P2-336)
- A specialist can no longer be saved without a last name. (P2-337)
- A fax cover page no longer stays covered by the waiting picture when a copy recipient has a name but no fax number.
  (P2-338)
- In Manage Faxes, clearing or changing the patient box now searches the faxes of all patients again instead of the
  patient chosen before. (P2-339)
- Manage Faxes now says so when a search fails, and when it cannot confirm that a fax was sent again or resolved; it
  then reloads the list, so that a fax is not sent twice by mistake. (P2-340)
- Clinic-made eForms that place the signature with other CSS positions, use their own signature handler, or check
  whether a signature is saved work again. (P3-09)
- Installed eForms that bring their own old copy of Prototype.js can be saved again. (P2-538)
- CARLOS notices that lie over an open eForm are no longer printed on the form, and the notice about a failed form
  script can be closed. (P2-545)
- When a field that is not shown on the page stops an eForm from being saved, CARLOS now opens its section or names the
  field.
- The chart keeps showing a patient's eForm when a newer copy was saved after the form was made patient independent.
  (P2-555)

## eReferral, eConsult, SMART and Ocean

- CARLOS now closes the previous patient in Ontario Health's context service before it opens eConsult for another, and
  tells you why when eConsult cannot be opened for this patient. (P0-02)
- On servers with MariaDB 11.8, partner applications (SMART on FHIR, Ontario) can now get access after a clinician
  opens them; before, every attempt failed. (P0-06)
- The first eConsult after connecting ONE ID now opens with the clinician and the patient; when Ontario Health's
  context service is not set up or the clinician's record lacks a name, the page says what is missing. (P0-07)
- Clinics that use Ocean see the Ocean toolbar in the chart and the Refer and Edit On Ocean buttons on the
  consultation form again, attachments chosen on the form go with the referral, and CARLOS says so when an attachment
  cannot be sent to Ocean. (P1-13)
- A SMART app no longer keeps access when a clinician's password is changed or the login is switched off while the app
  is renewing its access. (P1-42)
- A SMART app can no longer read documents or referrals that its user has no right to open, in general or for one
  patient. (P1-43)
- A slow or failing server of a partner application can no longer hold up the rest of CARLOS. (P1-44)
- A referral from a partner is now filed only on the chart with the same health card number, and refused when there is
  none. (P1-45)
- Administrators can now enter the credential of the eReferral messaging partner, and each message shows whether it is
  queued, sent, failed or not sent. (P1-46)
- The eReferral settings no longer accept an address CARLOS cannot send to, and say which field is wrong and why.
  (P1-47)
- An eConsult imported from OTNhub now opens as its PDF and is included in a CDS export, also one imported before the
  upgrade; new imports show their description as it was written. (P1-51)
- SMART-on-FHIR can only be switched on with the clinic's own https address and refuses apps until one is entered.
  HTTPS now closes the connection for host names that are not configured; a clinic that uses a second name lists it in
  `/etc/carlos-emr/nginx/https-names.conf` before the upgrade. (P1-52)
- The audit log now shows who opened, printed or answered an eReferral or eConsult, and who was refused. (P1-53)
- CARLOS now records whose chart a SMART app or partner system opened, and every request it refused. (P1-54)
- Ontario: an eReferral message that was cancelled by a revocation while it was being sent stays cancelled, and
  messages are no longer sent twice when two servers work on a long queue. (P1-55)
- When a specialist answers an eConsult that the patient needs to be seen, CARLOS now shows it on the referral and in
  the workqueue. It stays on the open list until the specialist reports again without that answer or the requester
  completes it. Accepting a waiting correction, such as a new phone number, no longer takes it off the list. (P1-81)
- Converting an eConsult to an eReferral now tells the partner that the patient needs to be seen in person. (P1-82)
- The reason, requested service, priority and notes of a referral are now shown on its page and in its PDFs. (P1-83)
- The eReferral workqueue now lists every open referral, page by page, and can also show completed and revoked ones.
  (P1-84)
- The eReferral settings page now says how long a partner system can report back after a clinician has opened its
  application. (P1-85)
- The eReferral workqueue, the referral's details and the question before revoking now show the patient's name, date
  of birth and chart number. (P1-86)
- When you revoke an eReferral and CARLOS cannot tell the other side, the page now says so, and the notice waits for
  an administrator. (P2-51)
- Connected applications now see an appointment for a referral only when a partner really sent one, with its time and
  status. (P2-52)
- SMART apps now find every patient of a common family name, and can search for several values separated by commas.
  (P2-53)
- A SMART app that once asks for fewer rights when it renews its access keeps the rights the clinician approved.
  (P2-54)
- The eConsult links in the top menu and on the schedule, and the setting `hide_eConsult_link`, are gone; eConsult
  opens from the eConsult box in the patient's eChart. (P2-181)
- The eReferral settings no longer offer waitlist analytics, which were never sent anywhere. (P2-182)
- Client IDs of SMART applications are now told apart by upper and lower case; an application that signs in with its
  ID in other letters than registered is refused. (P2-183)
- SMART apps now receive a patient's health number under the province that issued it, with the version code of Ontario
  cards. (P2-184)
- SMART apps now see the content of a referral: who sent it, to whom, and why. (P2-186)
- The status of a referral is now always the one its sender gave it, and what the specialist reported is shown as the
  Task status. (P2-187)
- Ontario: messages to an eReferral or eConsult partner now use the event codes of the provincial guide, so that the
  partner's system can recognise them. (P2-188)
- Ontario: status messages to an eReferral or eConsult partner now carry the task codes of the provincial guide.
  (P2-189)
- Ontario: when you convert an eConsult into a referral, the partner that sent the consult now gets the referral back
  with its patient and requester, and CARLOS accepts status messages that name the referral only in the way the guide
  requires. (P2-190)
- Ontario: sending of eReferral messages and the ONE ID clean-up no longer stop until the next restart after an
  internal error. (P2-191)
- eReferral messages of different partners are no longer mistaken for repeats of each other. (P2-192)
- A late status report no longer puts an older eReferral status back, and a cancelled one no longer marks the referral
  as revoked. (P2-193)
- Changes that a partner sends to an eReferral now wait until a clinician accepts them or keeps the current values, and
  a message about another patient is refused. While a change waits, the PDF packet says so and connected applications
  see the referral as on hold. CARLOS warns before an older change replaces newer values. (P2-194)
- When a partner amends a message, the earlier text stays visible. (P2-195)
- Ontario eReferrals for patients without an Ontario health card number are accepted when the chart can be confirmed.
  (P2-196)
- Revoking an eReferral a second time no longer changes the date of the first revocation or sends the partner a second
  notice. (P2-197)
- CARLOS now refuses an incoming eReferral whose id its pages could not open, so that the sender learns of it.
  (P2-198)
- The audit log now shows the old and the new value of each changed eReferral setting and of each changed field of the
  ONE ID configuration draft. (P2-199)
- On an eReferral, CARLOS now says when it cannot send a message to the other side, and marks such messages as kept
  only in CARLOS. (P2-200)
- The details page of an eReferral now shows the questions and answers of the attached form, not only the PDF, and
  says when an answer is a file that CARLOS cannot show. (P2-201)
- Partner applications that check the sign-in with a "nonce" can now be opened from CARLOS. (P2-202)
- Switching on SMART-on-FHIR now also creates the signing key, and the administration page warns when there is none.
  (P2-203)
- When CARLOS tells a partner application who the clinician is, it now signs this with the type (RS256) that
  applications expect by default; a clinic that already has a signing key can change to it on the page SMART-on-FHIR
  Clients & Keys. (P2-204)
- Partner applications that start the sign-in with a form instead of a link can now be opened from CARLOS. (P2-205)
- When CARLOS refuses a SMART app's request, the clinician returns to the app, and the app is told the reason.
  (P2-206)
- Saving a SMART app with fewer permissions, or with a changed secret, keys, sign-in method or return addresses, ends
  the access it already has; a new button ends the access of one app. (P2-207)
- SMART apps that ask only for the standard OpenID sign-in now receive the identity token. (P2-208)
- When a SMART app cannot open, CARLOS says why, for example that multi-factor authentication is missing, and the
  message stays until the clinician returns to the app. (P2-209)
- SMART apps can fetch the OpenID configuration from CARLOS to check who the clinician is. (P2-210)
- When an administrator ends the access of SMART apps, the log records who did it, for whom and how many were ended.
  (P2-211)
- eConsult is switched on under Administration > Ontario SMART & eReferral > eReferral / eConsult Settings; the
  setting `frontendEconsultUrl` is no longer used, and `backendEconsultUrl` is still needed for DHIR immunization
  submissions. (P2-212)
- "Revoke All ONE ID-Backed SMART Grants" now asks first, and the SMART and eReferral settings pages say what the last
  button did. (P2-213)
- The page that asks to allow a SMART application now names the patient, says in plain words what the application may
  do and for how long, and warns when it may use the charts of every patient. (P2-214)
- When the Ocean toolbar cannot be shown, the chart now says so and why. (P2-215)
- The notice about fields that an eForm could not fill in no longer moves the form, says again that the fields are
  blank and should be checked before saving, and is not printed. (P2-216)
- Labs can be attached to an Ocean referral when their number also exists in another lab system. (P2-217)
- When an attachment of an Ocean referral cannot be used, CARLOS says why and saves nothing, instead of saving a part
  and showing an error. (P2-218)
- A message from an eReferral partner to the clinician is now filed with the referral it names. When the message held
  two referrals, it could go to the wrong one. A part that names an unknown referral is refused. (P2-534)
- A referral that its sender withdrew before it arrived is no longer filed. (P3-50)
- Connected applications now get the forms of an eReferral under the right CARLOS patient instead of the partner's own
  patient number. (P2-540)
- A single message of a referral partner can no longer keep the server busy for hours. (P2-550)
- A partner's referral message that holds more than one patient is filed with the patient the referral is about, or
  refused. (P2-551)

## ONE ID, sign-in and security

- When CARLOS cannot confirm that Ontario ONE ID has signed you out as well, the logout page now says so and tells you
  what to do. (P1-22)
- The ONE ID security audit page opens again; it showed an error as soon as one event had been recorded. (P1-23)
- Changing a password or a login no longer waits while CARLOS revokes ONE ID tokens, and the tokens of ONE ID
  connections that simply ran out are now revoked too. (P1-24)
- With ONE ID sign-in, CARLOS now shows and accepts the choice of organisation only after the CARLOS password and code
  were checked. (P1-25)
- The ONE ID settings page now fills in, shows and lets you correct the issuer of the chosen environment, so ONE ID
  sign-ins are no longer refused; a clinic that already saved a ONE ID draft must confirm and activate the corrected
  issuer. (P1-74)
- A CARLOS session opened with ONE ID now follows the normal inactivity limit and lasts up to eight hours after
  sign-in instead of ending after about ten minutes. (P1-75)
- A user can now link their own ONE ID: another person with the ONE ID recovery right confirms it on the recovery
  page, which that right now opens through Administration, and both pages say what is still missing. (P1-76)
- A session opened with ONE ID is no longer ended when a page sends several requests at the same time (MariaDB 11.6
  and later). (P1-77)
- Choosing PROD on the ONE ID settings page now switches every sign-in address to Ontario Health's production system;
  a clinic that activated PROD earlier must save, validate and activate the profile again. (P1-78)
- Connected applications now receive only the number, name and type of the provider who approved them and of a
  patient's providers; billing numbers, addresses and phone numbers are no longer included. (P1-79)
- A connected application that searches for a patient in a way CARLOS cannot read now gets an error instead of the
  records of the patient whose chart is open. (P1-80)
- If CARLOS can no longer read a user's authenticator, ONE ID sign-in now says to ask the administrator for a reset,
  instead of offering a set-up that fails. (P2-16)
- Wrong passwords on the pages that add or remove a ONE ID link are now recorded in the ONE ID audit. (P2-18)
- A mistake in the ONE ID settings no longer keeps CARLOS from starting; ONE ID stays off and the server log names the
  wrong setting. (P2-22)
- The ONE ID audit records a link, an unlink or a settings change as done only when it was really stored. (P2-145)
- CARLOS accepts and prefills Ontario Health's current gateway addresses (provider.ontariohealth.ca); the earlier ones
  still work. (P2-146)
- The ONE ID settings page now has fields for both connection limits, the gateway wait, logout notices and the trusted
  sign-in levels. (P2-147)
- The ONE Access gateway can be switched on without a client secret, and a saved one can be removed on the settings
  page. (P2-148)
- A clinic can move its ONE ID settings to a key file without losing the saved passphrases. If the old key is lost,
  the settings page says which passphrases to type again. (P2-149)
- When ONE ID reports that a user has logged out, CARLOS now also ends a sign-in that was not finished yet. (P2-150)
- When ONE ID's keys cannot be fetched for a moment, users who sign in at the same time now get an answer within
  seconds. (P2-152)
- Signing in with ONE ID now also works when the provincial gateway is switched off in the settings. (P2-154)
- CARLOS now erases stored ONE ID tokens once they can no longer be used. (P2-155)
- A user with two-factor sign-in can now save a new password after a reset when signing in with ONE ID. (P2-156)
- Setting up two-factor sign-in during a Direct ONE ID sign-in is now saved. (P2-157)
- Many password attempts sent at the same moment to the ONE ID pages now count one by one towards the lock. (P2-158)
- A short database failure no longer signs out users who signed in with ONE ID. (P2-159)
- Administrators can see ONE ID security notices that could not be e-mailed, and send them again. (P2-160)
- Checking or activating the ONE ID settings now tells you which key file cannot be used. (P2-161)
- Pressing the ONE ID button on a login page that stood open for a long time now opens a fresh login page with an
  explanation instead of an error page. (P2-162)
- The ONE ID gateway log marks a filter it cannot read instead of ignoring it, and shows whose call each line is.
  (P2-163)
- An administrator can again cut a colleague's ONE ID link on the recovery page. (P2-164)
- The ONE ID organization page refuses unknown provider numbers and values that are too long with a clear message.
  (P2-165)
- A refused ONE ID account link is recorded in the security audit, and the user gets a support reference. (P2-166)
- The ONE ID status page now says why a sign-in or link was refused. (P2-167)
- Changing your own password or PIN no longer signs you out when you signed in with ONE ID. (P2-168)
- A mail server that does not answer no longer stops the regular ONE ID clean-up; CARLOS gives up after 30 seconds and
  tries again later. (P2-169)
- The ONE ID security audit page now shows all events page by page, names the account and the person who acted, and
  can be filtered by account. (P2-170)
- The ONE ID recovery page lists every linked account by name with its own button to remove the link, and says what a
  reconciliation has ended. (P2-171)
- After a failed ONE ID link or connection, signed-in users are told that their CARLOS session is still open and get
  buttons back to their ONE ID account and the schedule. (P2-172)
- This release cannot send immunizations to DHIR, also after a ONE ID sign-in; keep `dhir.enabled` at false, its
  default. (P2-173)
- On servers not installed from the package, behind a trusted proxy that ends HTTPS, signed API calls and pages that
  save through the REST interface work again. (P2-174)
- A forced password change now also refuses passwords that were used recently, when the clinic has set that rule.
  (P2-175)
- Refused and completed forced password changes now appear in the audit log under the right provider, with the login
  name and the address of the computer. (P2-176)
- A sign-in that fails because CARLOS could not check it is now recorded in the audit log. (P2-177)
- CARLOS now refuses to start, and names the file, when its settings file exists but cannot be read. Before, it could
  start with default settings and a new encryption key. (P2-178)
- CARLOS no longer replaces a missing encryption key when the database holds data encrypted with it. It refuses to
  start and explains how to restore the key. (P2-179)
- When the inactivity limit is reached, all open CARLOS windows now close or return to the sign-in page within about a
  minute. (P2-180)
- ONE ID keys can be changed with an overlap and withdrawn on the settings page, which also shows how many days each
  certificate has left. (P3-18)
- The ONE ID audit now names the administrator who changed a login. (P3-20)
- A gateway address typed with capitals, :443 or a closing slash no longer makes gateway sign-ins fail. (P3-22)
- Signing in or out while another CARLOS window loads a page no longer turns that page into an error page. It happened
  rarely, mostly to the sign-in page. (P2-558, #6897)

## Schedule and appointments

- Clinic holidays can no longer be changed by following a link, whatever the language of the browser. (P2-341)
- A provider's name is shown as plain text in the schedule's title and in the week view's provider list. (P2-342)
- Saving a public schedule template under an existing name replaces it, Delete works without typing "P:", and a public
  name longer than 18 characters is refused with a message. (P2-343)
- Schedule template names and summaries are shown as plain text; a template with a double quote in its name can be
  edited. (P2-344)
- The provider availability page (Flip View) now always names the provider whose times it shows, and booking into a
  full time opens the form with that time's own length. (P2-345)
- The Schedule Workspace says when prevention warnings are hidden because of your access rights. (P2-514)
- In a clinic with several sites, the Schedule Workspace asks before it moves a visit to a day on which the provider
  works at another site, and shows the site of the day above each column. (P2-515)
- When your session has ended for inactivity, every open CARLOS window that finds out, the Schedule Workspace
  included, leaves the patient's data and goes to the sign-in page. (P2-517)
- In the Schedule Workspace, clicking a second patient's link before the first has opened now opens only the second
  patient's page, and a small sign shows which link is opening. (P2-518)
- In the Schedule Workspace a dragged appointment goes to the provider or day under the pointer, and the question and
  the message afterwards name the provider, the day and the time. (P2-519)
- In the Schedule Workspace a longer appointment whose links do not all fit now ends in "…", which shows the rest.
  (P2-520)
- The Appt button of the quick search no longer offers days on which the provider is away, or same-day and same-week
  slots too far ahead. (P2-521)
- A visit booked by another program without a length takes one slot of the provider's schedule instead of blocking the
  rest of the day. (P2-522)
- A computer left with the old day or week schedule open is now signed out after the inactivity limit. (P2-523)
- The day and week schedule opens again for a user who may not open one of the day's patients; that visit is shown as
  occupied time. (P2-524)
- The day and week schedule opens again when a patient's stored birth date is not a date; the visit is shown without
  an age. (P2-525)
- The schedule opens again on a day with a booking that another program made without a name, and that booking can be
  opened and edited. (P2-526)
- The schedule's quick search finds a patient by the ten-digit health number, also with spaces, province or version
  code. (P2-527)
- A visit that runs past midnight now counts as taken time in Flip View, in the double booking notice and in the
  search for the next free slot. (P2-528)
- Both schedules now say in the column's heading when a provider has visits before or after the hours you show, such
  as "1 visit before 08:00". (P2-529)
- An appointment card printed on saving always carries the name of the patient of that visit, also when another patient
  has the same time. (P2-537)

## Billing

- Ontario: the MOH outside-use and enrolment summary ("L") reports are shown again in current Chrome and Edge. (P1-17)
- WorkSafeBC reports typed on several lines or with accented names are now sent with spaces and plain letters instead
  of question marks. (P1-87)
- Ontario hospital billing now refuses a ticked percentage premium that would be billed at 0.00 and explains how to
  price it. (P1-88)
- BC claims for patients with surnames such as O'Neil or D'Arcy now carry the apostrophe in the name check instead of
  a backslash. (P1-89)
- A BC patient name with an accent or a typographic apostrophe no longer stops the Teleplan file, and if one claim
  cannot be sent the page names its invoice. (P1-90)
- BC: a bill without a referring practitioner is no longer sent as "referred to", and opening Billing Preferences no
  longer changes a setting. (P1-91)
- BC private statements now print every unpaid bill once, also when a bill has no recipient, a blank one or two of
  them. (P2-12, P2-219)
- BC private statements no longer show an empty GST number and a GST amount of 0.00; they say that amounts include GST
  where applicable. (P2-220)
- The BC remittance list now has a link to the claims that MSP paid as billed. (P2-221)
- BC chronic disease billing reminders stay in place while they are right, instead of being deleted and made again at
  every check. (P2-222)
- The BC reminder job no longer deletes staff ticklers that begin like a reminder, and it does not repeat a reminder
  for a year after you completed it. (P2-223)
- The Teleplan simulation now names the invoice, the local ID and the patient of every claim it leaves out. (P2-224)
- A BC bill with several services now shows each service on its own line. (P2-226)
- The review and the receipt of a private BC bill now say that GST is included where it applies. (P2-227)
- BC service codes can only be saved with a valid price, and billing a code without one now names the code instead of
  ending in an error. (P2-228)
- Adjusting a BC claim no longer erases the health number of a patient whose chart has no health card type. (P2-229)
- BC billing adjustments of 1,000 dollars or more keep their cents; clinics should check debits with cents entered
  earlier, because the lost cents cannot be restored automatically. (P2-230)
- BC claims for patients from other provinces now carry the whole postal code. (P2-231)
- Changing Bill To on a BC private receipt with several service lines now applies to all of them. (P2-232)
- In BC, Get Remittance on the Manage Teleplan page now needs write access to the billing administration right, as the
  import does, so a remittance is no longer downloaded and then refused. (P2-233)
- Administrators with the billing administration right can open Manage Teleplan in BC, and the Administration menu
  shows billing pages only to accounts that can open them. (P2-234)
- In BC, Update Explanatory Codes now shows the codes it saved instead of an error page, and MSP's wrapped texts keep
  the spaces between words. (P2-235)
- When Teleplan refuses a remittance, a code list or the log on, the Manage Teleplan page now shows Teleplan's reason,
  and it says so when the Teleplan password has expired. (P2-236)
- Saving the Teleplan user name or password with an empty box no longer erases the stored password, and a successful
  save is confirmed on the page. (P2-237)
- When the two new Teleplan passwords differ, the page now says so and that nothing was changed, instead of showing an
  error page. (P2-238)
- A BC private statement now holds only the bills of the provider the list was filtered to; without a filter, each
  payee gets a separate statement. (P2-239)
- In BC quick billing, one bill that cannot be saved no longer stops the others, and patients without a health card
  type are billed with their own health number. (P2-240)
- The MOH Files page now says when a folder cannot be read, instead of showing it as empty. (P2-241)
- The OHIP simulation for clinics with several sites now fails for claims with errors, like the one for a single site.
  (P2-242)
- Claims for patients with a Quebec, US or unknown health card type are left out of the OHIP file and named on the
  report, because the ministry refuses them. (P2-243)
- The BC billing report shows each invoice's status and insurer in words, says that sent and settled invoices are not
  in the list, and offers the list of sent invoices again. (P2-244)
- The depression continuity report no longer counts deleted Ontario bills. (P2-245)
- The Episode form suggests diagnosis codes to every user who can open it, also for ICHPPC, and a patient with such an
  episode can be exported again. (P2-246)
- "Download new files" for MCEDT no longer passes over files when the list of one billing number fails or has more
  than one page, and it says which list failed. (P2-247)
- An MCEDT download no longer replaces a different inbox file of the same name; the new file gets a numbered name and
  the page says so. (P2-248)
- When the Ministry's service cannot check a health card, CARLOS says so instead of calling the card invalid. (P2-249)
- Envelopes, labels, invoices, statements, prescriptions and consultation requests print the province as BC or ON, not
  CA-BC or CA-ON. (P2-250)
- The BC remittance summary PDF lists every adjustment, also those for the clinic or for a practitioner who is not in
  its table. (P2-251)
- The postal code of the payer of a BC private bill can be typed with its space, and a code that is too long is
  refused instead of being cut. (P2-252)
- BC private receipts and statements show the clinic's adjustments and take them off the balance, as the Bill Status
  page does. (P2-254)
- On the BC bill form, unticking a favourite service code no longer removes another code. (P2-255)
- A BC WCB bill without a WCB form now returns to the bill form and says that a form must be selected, instead of
  being refused at Save with an unclear message. (P2-256)
- BC bills and the Ontario INR batch no longer add the word "null" to the health number of a patient whose card has no
  version code. Older WorkSafeBC claims that wait with "nu" after the health number are sent without a correction by
  hand. (P2-257)
- The WorkSafeBC correction page shows which details come from the patient chart or the bill, and links to where they
  are changed. (P2-258)
- Saving a WorkSafeBC correction no longer fills in answers that were left blank. (P2-259)
- BC quick billing no longer puts patient details in the page address. (P2-260)
- BC reconciliation and remittance pages show negative amounts as negative dollar amounts. (P2-261)
- The automatic MCEDT download shows its errors instead of saying that there are no new documents. (P2-262)
- Private statements for any number of BC bills can be previewed at once. (P2-263)
- The BC private billing statement page opens again and is in the Administration menu for accounts with billing
  rights. (P3-15)
- BC bills whose billing date was typed in another form, such as 2026/1/5, appear again in the bill list and the reports
  of their period, and CARLOS asks for a valid date before it sends such a bill again. The invoice, receivables,
  rejection, write-off and payment PDFs print such bills instead of failing. (P2-544)
- A reprocessed BC claim for a patient insured in another province keeps the health number it was billed with, and
  CARLOS says so instead of sending the claim when there is no number. (P2-549)
- BC: an ICBC claim that is resubmitted goes out in the next Teleplan file. Before, a corrected or resubmitted ICBC
  claim was set aside without a message and never sent. Bill Status marks such older claims as UNSENT under Not
  Submitted. (P2-552)
- BC: a WorkSafeBC claim that is resubmitted stays with WorkSafeBC. Before, it was sent to MSP. A claim without a
  matching WCB form or a valid health number is refused with a message. (P2-553)
- BC: the MVA choice on the bill correction page is saved and sent to Teleplan. (P2-554)

## Disease registry, reports and messages

- The cancer screening reports, with and without the bonus, now count tests done outside the clinic; import the report
  templates again. (P2-470)
- The log report says when it could not be loaded, instead of showing an empty table. (P2-471)
- The Age-Sex Report counts every patient once, even when two people refresh it together. (P2-472)
- The Age-Sex Report counts patients without a roster status or a date joined, and says how many a date range leaves
  out. (P2-473)
- A tickler that a colleague has just changed or completed is no longer changed over their work without a word.
  (P2-474)
- The Disease Registry report works for provider groups with any name. (P2-475)
- The patient's audit page also shows changes to diagnoses, lab prints and lab macros. (P2-476)
- Resolving a diagnosis keeps an approximate start date. (P2-477)
- A diagnosis start date that does not exist is refused with a message instead of being stored as another day.
  (P2-478)
- The Sent and Deleted message lists show each message once, so the oldest messages can be reached again. (P2-479)
- When a message attachment could not be converted to a PDF, CARLOS now says so instead of downloading an empty or
  broken file. (P2-480)
- Report templates whose query prints HTML tags now keep the whole query. If a report was saved with such a query
  before, open the template and save it once. (P2-481)
- Queries of an uploaded report template can now be written as standard XML, with `&lt;` or CDATA. (P2-482)
- Saving a report template no longer changes codes such as `&lt;` in its query, and quotes and signs such as `<` in
  titles, prompts and choices show as characters. A title saved earlier with `&quot;` in it is corrected when the
  template is saved once more. (P2-483)
- In the cancer screening bonus reports, excluded patients no longer lower the coverage rate; import the report
  templates again. (P2-485)
- The cancer screening bonus lists now show the most recent test, whatever its kind and whenever it was entered;
  import the report templates again. (P2-486)
- The preventive care bonus reports ignore codes on deleted claims; import the report templates again. (P2-487)
- The breast and cervical bonus reports now recognize an exclusion code billed for a patient without a test; import
  the report templates again. (P2-488)
- The cancer screening bonus lists show patients screened after March 31 as 'Done' instead of 'No Test'; import the
  report templates again. (P2-489)
- The flu and childhood vaccine bonus reports now recognize the current vaccine names, flu shots given in January and
  vaccines given elsewhere, and the childhood report covers ages 30 to 42 months; import the report templates again.
  (P2-490)
- In the Disease Registry, resolved diagnoses now stand under the right headings, with their coding system. (P2-491)
- Clinical reports and the Rh workflow list no longer break off when the user may not open one of the patients; they
  leave that patient out and say so. (P2-492)

## CDS export and import

- Laboratory results that a patient blocked in OLIS are marked as blocked in a CDS export, including results sent as a
  document. (P1-57)
- CARLOS now starts when the CDS import maintenance guard is switched on. (P1-70)
- CDS export now works on databases that were imported from OSCAR 19. (P1-71)
- Vaccines imported from another EMR now show their name on the prevention page, in the edit form and on the printout,
  including those imported earlier. (P1-72)
- Cancelling a CDS import that stopped before saving anything now opens CARLOS again for everyone, and the import page
  says whether CARLOS is closed and what opens it. (P1-73)
- An eReferral in a CDS export carries the clinic's local date and time. (P2-57)
- On MariaDB 11.4 the CDS import page shows the state of an import, and an import can match providers by name.
  (P2-142)
- While CDS import is switched on, searching by telephone number, Phone review, the day sheet, the prevention report
  and the Ontario list of unbilled visits work. (P2-143)
- Every vaccination in a CDS export has a name. (P2-144)

## Administration and general pages

- The "Email Demographic" box on the Edit Tickler page and the `tickler_email_*` settings are gone; they never sent
  anything. (P2-493)
- French messages show correct apostrophes and values, and two chronic disease reports open again in Polish. (P2-494)
- The Security Log Report with the choice "Admin" and the Audit Information page of a patient now show every entry.
  (P2-495)
- eForm database fields may use line-break codes such as `\n` in quoted text again. (P2-496)
- Lab macros that are too long to store are refused with a message instead of being cut. (P2-497)
- The British Columbia chronic disease billing reminders are made again, for the codes set in `CDM_ALERTS`; a reminder
  stays in place until the service is billed or the reminder is out of date. (P2-498)
- An emptied default diagnostic code, group or window size on the Preferences page is now saved. (P2-499)
- The audit log of REST requests now records the identifiers of the request and, where the request says so, the
  patient whose record was opened. (P2-500)
- The Purge Audit Log page and its `log.purge.*` settings were removed; audit entries can no longer be deleted from
  CARLOS. (P2-501)
- Rights ticked on several pages of the object table are now all saved. (P2-502)
- Setting a provider's primary role is now confirmed on the page and written to the audit log. (P2-503)
- Adding or changing a second role no longer replaces a provider's primary role. (P2-504)
- Sending the Add Provider form twice no longer adds the provider twice or reports a failure. (P2-505)
- A provider's birth date is chosen in a date field, and a date that does not exist or has a two-digit year is refused
  instead of being stored wrongly. (P2-506)
- The audit log shows a provider update only when one was saved, and names the new provider when one is added.
  (P2-507)
- Update Provider keeps a provider type that is not in its list. (P2-508)
- Doctors and nurses without administrator rights can open the episode form; front-desk staff without chart rights can
  no longer list or change episodes. (P2-509)
- A quick link or text signature that is too long is refused with a message instead of being cut. (P2-510)
- Preferences no longer shortens a default diagnostic code without a message: the field takes four characters and a
  longer code is refused with a reason. In British Columbia, where no bill uses this setting, the field is no longer
  shown. (P2-511)
- In Manage Contacts, the search for an internal provider now lists only providers; schedule groups, which changed
  your own schedule when clicked, are gone from that list. (P2-512)

## Package, database and web firewall

- The firewall log no longer keeps patient searches by connected apps or ONE ID sign-in codes. (P1-59)
- The packaged firewall now accepts standard Ontario eReferral messages, including clinical wording in notes, allergic
  reactions, dosages, form answers and attachment titles, and attached PDF files. (P1-60)
- The packaged firewall now accepts eReferral messages whose content type names the FHIR version. (P1-92)
- Upgrading an Ontario database whose login table is still in the old MyISAM format no longer stops at the ONE ID
  migration. (P1-94)
- Keys, certificates and passwords can be saved on the OLIS and hospital report settings whatever characters they
  contain. (P2-60)
- An OSCAR 19 import that was staged on beta 11 or beta 12 can be resumed after the upgrade. (P2-61)
- The open ONE ID addresses refuse large requests. (P2-62)
- Requests to the http address are logged without the part of the address that can name a patient. (P2-63)
- The package installs on Ubuntu 26.04 without the two extra ModSecurity files. (P2-264)
- Requests refused for being too frequent are no longer written with a health card number or sign-in code to nginx's
  error log. (P2-266)
- An upgrade keeps working when the clinic keeps its own `carlos-emr-site-http.conf`; a change to the
  Content-Security-Policy map must be made again in `carlos-emr-smart-http.conf`. (P2-267)
- For people who build their own package: a new build always gives changed scripts a new address, so no hard reload is
  needed. (P2-513)
- The firewall of the package no longer refuses a password because it looks like an attack. About one random password
  in a hundred was refused on the sign-in page and on the pages that set passwords. (P2-535)
