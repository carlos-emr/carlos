<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# From Struts to Spring MVC

The pages of CARLOS used to run on Apache Struts, last on version 7.5.1. Now they run on Spring MVC, and Struts is gone.
Spring already did everything behind the pages, so there is one framework less to keep secure. This page records what
changed, for those who run CARLOS and those who maintain it. How to write a page is in [Web pages](web-pages.md).

- **Users** should see the same screens, follow the same steps and get the same printed results. The
  [differences](#clinic-users) describe intentional corrections.
- **Administrators** update as usual. A clinic with settings or programs of its own reads
  [what to check](#what-an-administrator-has-to-check).
- **Developers** find the address, the rights and the code of a page together in one Java class.
  [Where things are now](#where-things-are-now) leads from the old parts to the new ones.

## What an administrator has to check

Nothing, if the clinic uses the packages as they are. Otherwise:

- **Your own logging configuration.** A file named by the Java property `log4j.override.configuration` replaces the one of
  CARLOS completely. Copy into it the five lines that keep Spring at the level `warn`. They are in
  `WEB-INF/classes/log4j2.xml` of the application. Without them, a finer level writes the address of every request to the
  log, patient numbers and names included. For [the number of the request](web-pages.md#following-a-request) in each line,
  copy the pattern of the appender `Console`. For `requests.log`, copy the appender `RequestsFile` and the logger
  `RequestTimings`.
- **Programs that read the log.** The lines of Struts no longer exist. [The new lines](#administrators-and-packagers) have
  one form for all pages. The first line of whatever a request writes ends with ` [request …]`. A program that compares
  a line up to its end has to allow for this. Everything before it is where it was.
- **Links and programs that open a page with a parameter such as `method=`.** Compare them with
  [the list of moved operations](../src/test/resources/mvc/moved-operations.tsv).
- **Your own firewall or proxy rules.** The same table shows which addresses to look for. The rules in the packages are
  adapted already.
- **The setting `TA_FORWARD` in `carlos.properties` (British Columbia).** It has no effect any more and can be removed. A
  remittance of MSP is imported directly after its upload.
- **Your own JSPs or Java classes.** What uses the tags or classes of Struts no longer works. The
  [guide for local customizations](upgrade-2026.08-java-api.md#subsequent-removals-and-dependency-changes) says what to
  change.

## What did not change

- **The screens and forms.** Keep the layout, controls, validation feedback and print layouts familiar. Installed
  eForms and form packages must keep working with their original requests and callbacks.
- **Signing in, sessions and the protection against forged requests (CSRF).** This is CARLOS's own code, as before. Spring
  Security evaluates [the right a page asks for](web-pages.md#who-may-use-a-page), but it does not sign anybody in.
- **REST and SOAP clients below `/ws`.** Preserve their methods, input names, response formats and error behavior
  except for [documented corrections](#differences), such as the eForm image list in difference 65.
- **The database, `carlos.properties` and `carlos-ctl`.** There is no migration and no new setting. One setting is no longer read
  (difference Dnew-on-billing-14).
- **The way CARLOS is built and started.** It is one WAR on Tomcat 11, and services and data access objects are still
  defined in the XML files of the root context. Only the controllers have a context of their own, written in Java.

Each of these would be a change with its own risks, and none was needed to replace Struts.

## Addresses

Internal page operations can move to clearer controller addresses when their callers move with them. Keep published
addresses used by eForms, APIs and outside systems, including historical names ending in `.jsp` or `.do`.
For example, Spring accepts `/library/eforms/signatureControl.jsp` for installed forms. The JSP itself stays under
`WEB-INF`. The [compatibility checks](architecture/mvc.md#preserve-the-contract-during-a-refactor) cover the
rendered page, saved data and client response separately.

These cases in the address list are worth noting.

| Address | Before | Now |
|---|---|---|
| `/administration/` | 404 | The administration page, as at `/administration` |
| `/Download`, `/report/reportDownload` | Listed in `web.xml`, but answered 404 because Struts came first | No longer listed, still 404. Without a session the login page comes, no longer a 401. `/servlet/BackupDownload` works as before |
| `/encounter/Measurements2`, `/encounter/oscarMeasurements/DeleteData2` | Second names of the addresses that save and delete measurements | 404. Use `/encounter/Measurements` and `/encounter/oscarMeasurements/DeleteData` |
| `/encounter/ConsultationLookup2Action` | The lists of the consultation form, chosen by `method` | 404. The lists are `/encounter/ConsultationLookupServices`, `…Specialists` and `…AllSpecialists` |

### Operations with an address of their own

A parameter such as `method=update` used to select an operation. Moving it to an address of its own lets the
controller declare the HTTP method and right for that operation. The
[list of moved operations](../src/test/resources/mvc/moved-operations.tsv) has them all. A test compares it with the
addresses that CARLOS answers, so there is no copy of it here. Its columns are:

1. the old address,
2. the parameter with the value that selected the operation,
3. the address of the operation now,
4. `kept` if the old form still works. Where it says `-`, the old address refuses the parameter with 400. It answers 405
   if it no longer takes the HTTP method of the request, and 404 if it is gone,
5. the firewall rules that name the address: `-` for none, `same` if they are the same for both addresses, or a remark.

One operation has no single successor: `/messenger?method=update` replaced all members of a group at once. Members are now
added and removed one at a time, at `/messenger/AddMember` and `/messenger/RemoveGroupMember`.

`method=edit` of `/CaseManagementEntry` opened the note editor. The address without the parameter does so now. The values
`exit` and `issueNoteSaveJson` and the parameter `change_diagnosis=true` of `method=issueAdd` are gone; the last one is
`/CaseManagementEntryChangeDiagnosisSave`.

The [route table](../src/test/resources/mvc/page-routes.tsv) lists the methods and rights of each page.

Use the new address for internal callers. Test any retained external entry point with the original parameters.
Reload pages that were open during an upgrade before submitting a form.

### Addresses that go

These answer 404 now. No page of CARLOS led to them, or it uses the other address.

| Address | Use instead |
|---|---|
| `/ArchiveView` | `/provider/providercontrol`, where it led after it had set a mark in the session |
| `/oscarResearch/dxresearch/dxResearchUpdate` | `/oscarResearch/oscarDxResearch/dxResearchUpdate`, which does the same |
| `/rx/managePharmacy2` | `/rx/managePharmacy`, the same page. Its operations stand in the list of moved operations |
| `/carlosrx/managePharmacy2` | `/carlosrx/managePharmacy`, in the same way |
| `/provider/UserPreference` | `/provider/ViewProviderPreference`. Nothing read what the old page stored |
| `/Provider/showPersonal` | `/provider/ViewProviderPreference`. The mark that it set in the session was read by nothing |
| `/EditAddress` | `/provider/ViewProviderPreference`, which shows and stores the address |
| `/EditFaxNum` | `/provider/ViewProviderPreference`, which shows and stores the fax number |
| `/EditPhoneNum` | `/provider/ViewProviderPreference`, which shows and stores the telephone number |
| `/provider/ViewProviderFaxErr` | `/provider/ViewProviderPreference`, which says itself that a fax number is refused |
| `/provider/ViewProviderColourErr` | `/setProviderColour`, which says itself that a colour is refused |
| `/provider/providerSignatureStamp?method=check` | `/provider/ViewProviderPreference`, which shows the stored signature image. The other operations of this address stand in the list of moved operations |
| `/setProviderStaleDate`, alone and with `method` = `view`, `save`, `remove` or the `view…` and `save…` of one setting of the main preference page, for example `viewDefaultSex`, `saveRxPageSize` or `viewPatientNameLength` | `/provider/ViewProviderPreference`, which shows and stores all these settings. The operations with a window of their own stand in the list of moved operations |
| `/servlet/OscarDownload` | The address of the page that lists the file: `/billing/CA/ON/OhipFileDownload` for claim files of Ontario, `/billing/CA/BC/DownloadBilling` for those of British Columbia, `/oscarReport/ObecDownload` for an eligibility file |
| `/servlet/io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.ScatterPlotChartServlet` | `/encounter/GraphMeasurements`, which draws the chart of a measurement |

An address whose operations have all moved can be gone as well. Then it stands in the list of moved operations only.

## Differences

The same request gets the same answer as before, except for the operations with a new address, the addresses that go
and what these tables say. Almost every entry corrects a fault that the work brought to light. Numbers of addresses
refer to the 1,284 of the old version.

### Clinic users

| No. | Before | Now |
|---|---|---|
| 1 | On 43 addresses, a number that CARLOS could not read, or two different numbers for the same field, led to "page not found" or to the error page. On an English page `12,5` was taken as 125 | The page names the field, or the request is refused with 400. `12,5` is not a number in English, and `1E3` is none in any language. In French, any kind of space may separate the thousands |
| 2 | An eForm that sends its data as `multipart/form-data` stored every value twice | Every value is stored once |
| 3 | When a file was refused while an MCEDT upload was being changed, the user saw "page not found" | The page comes back with the reason |
| 4 | Some reasons for a refused upload were only in English, and one showed the characters `{0}` | CARLOS has its own texts for them in all five languages |
| 5 | On a server without a UTF-8 locale, a file with an accent in its name led to the error page | The file is accepted |
| 6 | A patient photo or signature image that came without an image type led to the error page | The file is refused with the reason |
| 7 | When a download failed, the browser saved a file with the error page in it or at its end | The error page is shown. If a part of the file has left already, the connection is cut and the browser reports a failed download |
| 8 | A page that refused the user only while it was drawn showed the error page, with status 500 | The refusal page, with status 403 |
| 9 | When a session ended during a request, for example because the user signed out in another tab, the error page came on 578 addresses | The login page, as on the others. A script gets 401 |
| 10 | On 706 addresses the error page had no incident number | It always has one, and the log has the same number |
| 11 | After signing in with ONE ID, a user with the role "Patient Intake" came to a page that does not exist | The user comes to the start page, like everybody else |
| 12 | When several users opened a chart just after a start, a panel of the chart could stay missing until the next start | The panels are always complete |
| 13 | The PDF import of the eForm editor could not load its fonts and its files for text recognition. It always said "Text recognition unavailable. Review the fields manually." | It can load them |
| 14 | In the classic note editor, the search for an issue showed the results of the search before it, and nothing the first time. An issue that was ticked there was not saved | It shows its own results and saves the ticked issues. To change a diagnosis, only one issue can be chosen. If a later search, for example in a second tab, has replaced the list and a ticked issue is not in the new one, nothing is saved and the page says so |
| 37 | When an operation of the schedule failed, such as a change of a group or of the preferences, a page of Tomcat with technical details came. A refusal had status 200, and sometimes an empty page | The error page of CARLOS comes. A refusal has its own status, such as 403 or 405, and a page |
| 38 | The address of a dashboard that does not exist led to the error page, with status 500 | "Page not found", with status 404 |
| 48 | A form with files that did not arrive whole was handled with the fields that had arrived, or with none, on every page that takes no files | It is refused, with the reason, and nothing is saved |
| 49 | When the name or the size of a new immunization set was missing, the error page came | The form comes back with the reasons |
| 50 | A patient photo or signature image was refused if the browser wrote its type differently, for example `image/JPEG` | It is accepted |
| 54 | After an MCEDT upload was cancelled or sent, the page that came next did not say so | It says so |
| 55 | About 20 pages wrote the messages of an action as they were, so HTML in what a user had typed became part of the page. Others showed `<li>` or `<br/>` in the text | Every page encodes the messages, and their texts have no HTML |
| 56 | The tab "Ticklers" of the older case management view wrote the text of a tickler as it was, HTML included | It shows the text as it was typed |
| 59 | A page, its messages and its numbers could have different languages: when the first language of the browser was one that CARLOS has no texts in, or after `request_locale` had chosen one | They have the same one: the chosen one, otherwise the first of the browser's languages that CARLOS has texts in, otherwise English |
| 60 | A user without the right for a page got the refusal in different forms: a JSON text, an empty page, a second address or, on the pages of the waiting list, the error page | It is the same page everywhere, with status 403 |
| 61 | In the contacts panel of the chart, a click on a provider of the clinic opened the record of the contact above it, or did nothing. This happened only where the health care team is switched off (`DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM=false`) | An administrator gets the record of the provider. Everybody else reads "Cannot Edit" |
| 62 | A flowsheet whose creator is not known could not be opened in the editor, and one of them could make the whole list fail | Both work, and the name stays empty |
| Dnew-chart-6 | In the editor for the flowsheets of a clinic, Remove and Edit did nothing for a prevention, and one damaged entry could empty a whole list. Where a measurement and a prevention have one name (PSA), Remove took both | Both work, each row removes its own item, and the list shows the other entries |
| Dnew-chart-20 | A reload of the page after immunization sets were added to the schedule of a patient added them again, and after a new set of the clinic it stored a second one | A reload only shows the schedule or the list again |
| 63 | When the server could not delete a claim file of the MCEDT mailbox, the file stayed in the list without a word | The page names the files that could not be deleted |
| 68 | The message after a new measurement type or a new measuring instruction ended with the characters `{0}` | It ends as intended |
| 69 | A blood pressure that was typed wrongly was answered with the word `error.bloodPressure`, on the older page for measurements and in two reports on chronic diseases | The page says what is wrong |
| 70 | On eleven addresses an unreadable number was refused although nothing reads that field, for example on the page for a WCB claim and on the setting for the fax number | It is ignored |
| 71 | When the fee mark for an assistant or an anaesthetist could not be read in the import of the schedule of benefits, the page came back without a word | It says so |
| 72 | When a new immunization set was refused, the messages in Polish and French named another field, or something that has nothing to do with it | Each message names its field |
| 73 | In the antenatal psychosocial form the heading about the partner and the question about the parents shared one text, so one of them was wrong in every language. The same was true of the two places about prenatal education | Each has its own text |
| 74 | About 40 texts in French, Spanish, Polish and Portuguese said something else than the English ones. In the French chart, the question before a note that is not saved yet said that OK goes on without saving, but OK saves the note | They say the same as the English ones |
| 75 | When Ontario billing could not load its data, the page could say that the claim file was not written and the batch not submitted, also after a report that only reads | It names the failure itself |
| 80 | When a site of the clinic was changed, a new address or city was not saved | It is saved |
| 81 | Saving an episode of a patient erased its notes. A pregnancy is such an episode, and only its own page shows the notes | The notes stay |
| 41 | After somebody had opened a health tracker or printed certain flowsheets, the page "Add Decision Support" could offer fewer choices for a while | It always offers all of them |
| 84 | When a file of diagnosis associations was uploaded with "Replace" and could not be read, the stored list was emptied | The stored list stays, and the page says why the file was refused |
| 85 | "Add" on a quick list of diagnoses took `%` or `25_` for a pattern and stored some other code | The code is looked up letter for letter |
| 86 | In French, Spanish, Polish and Portuguese, the window that picks a person as a contact found nobody | It finds the same persons in every language |
| 87 | The button "Dashboard Manager" on a dashboard led to an error page | It opens the entry of this dashboard |
| 88 | In French, Spanish, Polish and Portuguese, "Delete" on the page of a patient set marked the ticked patients as not eligible | It takes them out of the set, as in English |
| 89 | The page with the sets of a patient listed the sets that the patient had been taken out of | It lists the sets that the patient is in |
| 90 | In French, Spanish, Polish and Portuguese, the button for the CSV file of a configured report showed the page instead | It gives the file in every language |
| 91 | After the filters of a configured report had been changed, running it from a page opened before showed an error page | The page says that the filters have changed and asks to open them again |
| 93 | In the spreadsheet of a clinical report, a phone number lost the zeros or the plus sign at its beginning | It is written as it is in the chart |
| 94 | In the chronic disease reports, a patient with several blood pressures or answers entered at the same time was counted several times | Each patient counts once |
| 95 | In the demographic report, "Load Query" asked for a ticked field first, and the Enter key loaded the first saved query over the form | A saved query loads without a ticked field; the Enter key runs the report |
| 96 | A demographic or prevention report that failed said "0 Results", as if no patient met the conditions | It shows the error page with an incident number |
| 97 | A patient set could not be saved from the demographic report if the ticked fields did not begin with the number of the patient | The number is found in any place |
| 98 | In the demographic report, an age limit such as "18m" meant 18 years in most choices, an empty form counted the age by calendar year without saying so, and ordering by last name failed as soon as "Provider Name" was ticked | "18m" is 18 completed months everywhere, "Exact" is ticked at first, and the order works |
| Dnew-demographic-1 | When two users had the form of the same clinical program open, the later save undid the change of the other one, and a lead who had just been taken out of the program came back | The later save is refused with a message and nothing is stored. Open the program again and repeat the change |
| Dnew-demographic-2 | In the chronic disease reports, one blood pressure that is not two whole numbers, for example from an imported chart, ended the whole report on the error page | The report is shown. Decimals are read; a patient whose reading cannot be read counts among the patients, but does not meet the guideline |
| Dnew-demographic-3 | The chronic disease reports left out laboratory results and other readings with a time of day if they were taken on the last day of the period. With the suggested period this is today | They count the whole last day |
| Dnew-demographic-4 | In the chronic disease reports, a laboratory result such as `>90` or `negative` was taken for 0: an eGFR of `>90` counted as below 60 | `>90` counts as above 60 and never as below. A text without a number meets no guideline and no range |
| Dnew-demographic-5 | In the chronic disease reports, the reading that had been entered last decided for a patient. An older result that was typed in later, or an imported chart, took the place of the newer one | The reading that was observed last in the period decides |
| Dnew-demographic-6 | When the file of a report template was refused, the author saw only the message | The page also shows the text of the file, to be put right and saved |
| Dnew-demographic-7 | The page for the names of waiting lists said "created successfully" to a user without a schedule group, although nothing was stored. After an empty or a too long name it said nothing, or only that something went wrong | It says why nothing was stored, and keeps the name that was typed |
| Dnew-demographic-8 | When a patient's place on a waiting list could not be stored with the master record, an error page came, although the rest of the record had been saved | Nothing is saved then, and the form can be sent again |
| Dnew-demographic-9 | A date of the patient's status that is no day, such as `2026-02-31`, was stored as today's date when the patient was registered | The form comes back and says so |
| Dnew-demographic-10 | An appointment that was changed with a day or a time that cannot be read was stored without it and was on no day sheet any more | Nothing is stored, and the page for a bad request says so. After the update, close windows of appointments that are still open: their buttons Cancel and No Show answer the same |
| Dnew-bc-commn-77 | British Columbia: the write-off, invoice and rejection reports cut a long name of a patient or payee off after the first line | The whole name is printed |
| Dnew-bc-commn-78 | British Columbia: quick billing. A reload of the page after "add" added the line again. A name typed over a chosen patient was shown, but the bill went to the patient chosen before. A first line without a physician, a place or a real day ended in an error or in a bill that could never be saved | A reload repeats nothing. A bill can only be added for a patient who was chosen from the list for the name that is shown. A line that cannot be added stays in the fields, with the reason above it |
| Dnew-bc-commn-79 | British Columbia: "Go Back" to the bill form where the private form is the clinic's own billing form. The form said "Private" and showed the prices of MSP | It shows the private prices. The bill was always stored with them |
| Dnew-bc-commn-80 | British Columbia: the correction of a claim to WorkSafeBC. A text longer than its place in the report was cut off without a word, and a refused correction only showed an error number | The boxes take no more than fits, a longer text is refused, and the refusal says in the language of the user what to change |
| Dnew-bc-commn-81 | British Columbia: Adjust Bill and Bill Status. A reload after a save sent the bill again, Enter in a field of a settled claim sent the claim to MSP again, and some refusals showed only an error number | A reload repeats nothing, Enter does nothing in a settled claim, and a refusal says in the language of the user what to change. On Bill Status, a claim that cannot be read is named |
| Dnew-bc-commn-1 | In the lists of diagnoses, service codes and referral doctors beside a BC bill, "Update" cut the code to its last three or five characters. So it erased the description of another code. The chosen code went to the form of a new bill, whichever page had opened the list | "Update" saves under the whole code, and the choice goes to the page that opened the list. An erased description does not come back by itself: `SELECT diagnostic_code FROM diagnosticcode WHERE description IS NULL` finds them, and the list can fill them in again |
| Dnew-bc-commn-2 | When an appointment page asked who else is booking a slot and the slot had no date or time, the answer was a failure, and the Search button stayed disabled | Nobody is shown, and the button works |
| Dnew-bc-commn-3 | A new contact started with the province Ontario in every clinic, and the page that shows a contact always said Ontario | A new contact starts with the province of the installation. The page shows the stored province |
| Dnew-bc-commn-4 | After a contact was saved, reloading the page saved it again, as a second contact | Reloading only shows the contact |
| Dnew-bc-commn-5 | When somebody else had removed a contact in the meantime, saving it gave an empty page and the typed values were lost | The form comes back with the typed values and says so |
| Dnew-bc-commn-6 | When the lists of a patient's contacts could not be saved, the window was empty | The error page comes, with an incident number |
| Dnew-bc-commn-8 | On the Teleplan page, one line of the fee list that could not be read ended the update in the middle. Some service codes had their new price, the others the old one | Nothing is saved, and the page says so |
| Dnew-bc-commn-9 | The update of the diagnostic codes from Teleplan also stored lines of the list that are no diagnoses, for example its closing line | They are left out. What an earlier update stored stays |
| Dnew-bc-commn-10 | After an update of billing codes or diagnostic codes the Teleplan page came back without a word, also when no code was chosen | The page says how many codes are new and how many prices changed, or that nothing was chosen |
| Dnew-bc-commn-11 | Without a data centre number of five characters, "Fetch sequence number" did nothing and did not say why | The page says that the number is missing and who can set it |
| Dnew-bc-commn-12 | A sign such as `<` or `&` in Teleplan's fee list could spoil the page on which the codes are chosen, and the text that was saved | The page shows and saves the text as Teleplan sent it |
| Dnew-bc-commn-19 | A reload after saving the clinic or a site sent the save again | The page is opened anew after a save, so a reload only shows it |
| Dnew-bc-commn-20 | The clinic page stayed blank if the clinic of the link, or of the form, was not the one in use | The error page comes, and nothing is saved |
| Dnew-bc-commn-22 | The default billing form of a provider group could be changed but never taken away: a removed tick changed nothing, and the page said "Preference has been saved" | Without its tick, the group has no default form any more |
| Dnew-bc-commn-24 | In the report on the disease registry, a Search after "Download Excel" downloaded the file again until the page was opened anew | Search always searches |
| Dnew-bc-commn-26 | A clinic that uses SNOMED could not add a code of it to the report on the disease registry: the code was dropped without a word | It is added |
| Dnew-bc-commn-27 | A reload after a change in the flowsheet editor sent the change again: a measurement was added twice | The editor is opened anew after a change, so a reload only shows it |
| Dnew-bc-commn-32 | A measurement that was hidden in a flowsheet for the whole clinic could not be shown again: "Cannot restore measurement: blocked at clinic level" | It can |
| Dnew-bc-commn-29 | A person could be saved in the directory of contacts without a last or a first name | The page says which name is missing, and nothing is saved |
| Dnew-bc-commn-30 | In the search for a contact person, the buttons for the next and the last page found nobody, unless the page was in English | They work in every language |
| Dnew-td-1 | When a report was moved to another chart just after somebody had acknowledged it, the audit log named the patient of that chart | It names the patient whose report was reviewed |
| Dnew-td-2 | On the page of a document with several pages, Acknowledge did not work after a comment had been refused: it sent a comment, and the document stayed in the inbox | It acknowledges the document |
| Dnew-td-3 | When two users, or two windows, replaced the diagnosis of the same issue in a chart, the later one won without a word. Saving a note that was open meanwhile brought the old diagnosis and the old status back. Two issues of a patient could also get the same diagnosis | The later change is refused, nothing is saved, and the page says so. The modern chart also loads the list of issues again. The same holds for deleting an issue and changing its status if its diagnosis has been replaced since. A saved note leaves the diagnosis as it is and writes only the status that its own user has changed. If another user has deleted a ticked issue meanwhile, the note keeps it, and the chart has it again |
| Dnew-td-4 | When one of several ticked issues could not be added to a chart, the others were added, but the open note did not list them. An issue that another user had just added was not ticked, and the note was saved without it | All are added or none. The issue of the other user is listed and ticked, and open again if it was resolved |
| Dnew-td-5 | When a user assigned an issue that the open note listed already, the next save of the note set it to chronic, uncertain and not major | Acute, certain and major stay as they were. A resolved issue is open again after the save, as before |
| Dnew-waf-1 | With the packaged firewall, "Print" of the Mental Health forms, of the British Columbia antenatal, birth and newborn records and of the Invoice got the page "403 Forbidden" when a text held a semicolon or `&` before certain everyday words, `../`, a link to a numeric address at its beginning, or a line that ends in "post op". Saving the same text worked. The same happened with "Print" and the macros of a laboratory report after a comment or a label was typed on it, and with the macros of a document that has such a comment | Such a text is treated in the same way when a form is saved and when it is printed |
| Dnew-waf-2 | "Print Pdf" of the Position Hazard form put all answers into the address of the new window | It sends them in the body, like the other forms |
| Dnew-on-billing-1 | On the page for the OHIP service codes, "Save" and "Add Service Code" saved nothing when CARLOS was shown in French, Spanish, Polish or Portuguese | They save in every language |
| Dnew-on-billing-2 | When a private service code had been removed in the meantime, a change or a deletion of it was confirmed as done | The page says that the code was not found |
| Dnew-on-billing-3 | In a new billing favourite the share `100` was stored as `1000`, diagnoses were lost if the first box was empty, and two users could add two favourites with one name | The share is stored as typed and every diagnosis is kept. A name that somebody else has added since the search is refused; only two users who save at the same moment can still add it twice |
| Dnew-on-billing-4 | In the window that finds the bill-to address of a third-party invoice, "Previous Page" and "Next Page" did not lead to the other results | They do |
| Dnew-on-billing-5 | When one service of a third-party invoice had a fee that is no number, the payments window was a failure page. A payment for a service that somebody had removed in the meantime was dropped, and the rest was recorded without a word | The window opens and marks that row with "Amount unreadable". The payment is refused, says why, and nothing is recorded |
| Dnew-on-billing-6 | In batch billing a service date that could not be read led to a failure page, and the ticks were lost. The date `2026-02-30` was billed as 2 March | The page comes back with the reason and with the ticks. A date that does not exist is refused |
| Dnew-on-billing-7 | A user who may bill but has no right to the disease registry got an empty page instead of the review of an Ontario bill, and could not save it. The shipped receptionist is such a user | The review comes without the boxes of the registry, and the bill can be saved |
| Dnew-on-billing-8 | A double click on "Save" of the Ontario hospital bill stored its claims twice | They are stored once |
| Dnew-on-billing-9 | A new billing location without a number or a name was dropped without a word, and one that was too long led to a failure page. The same list said "Unable to load" when it was empty | The page says what is wrong and keeps what was typed. An empty list says so |
| Dnew-on-billing-10 | When an appointment had several bills of the older kind, taking them back took back only the last one | All of them are taken back |
| Dnew-on-billing-11 | In Ontario billing a referral doctor whose name has `&`, `#` or `+` could not be found from the billing page and from the consultation form. A new specialty was missing in the suggestions until the next restart | Both are found |
| Dnew-on-billing-12 | In the report of rejected claims the picture of a record had plus signs and codes such as `%20` instead of its text | It shows the record |
| Dnew-on-billing-13 | A remittance advice whose file name has `%` or `+` could not be imported from the list of Ministry files | It is imported |
| Dnew-page-1 | The window that forwards a lab or a document did not open when one of the favourites named a provider whose record is gone | It opens without this favourite |
| Dnew-page-5 | A message could show fields, buttons and style sheets that its writer had put into it | It shows only text, lists, tables, links and pictures |
| Dnew-admin-1 | After a change in the administration, the settings of the schedule or the preferences, a reload of the page often sent the change again | The page is opened anew after a change, so a reload only shows it |
| Dnew-admin-1 | After a change of quick links, clinic messages, issues, roles, access to a schedule, flowsheets, appointment types or a list of a planner, a reload of the page often sent the change again | The page is opened anew after such a change, so a reload only shows it. Windows that say "saved" themselves, such as those for one preference, still send the same values again |
| Dnew-admin-2 | On the page of the preferences, a stored value that its list does not offer was replaced by the first entry of the list when anything else was saved. This concerned the province of the health card, the consultation team, the billing forms and the favourite group of eForms | The stored value has an entry of its own and stays |
| Dnew-admin-3 | In the preferences, a default quantity for prescriptions that was cleared came back | It stays cleared |
| Dnew-admin-4 | The boxes for printing without asking, in the window for the printers, could be ticked but were never stored | They are stored |
| Dnew-admin-5 | The window for the default document queue always opened with "None". Pressing "Submit" without a choice removed the stored queue | It opens with the stored queue |
| Dnew-admin-6 | In the window for recalls after a laboratory result, a refused form lost what was typed, and the settings could not be deleted once the chosen colleague had left | The form keeps the values, and Delete always works |
| Dnew-admin-7 | The lists of colleagues in the windows for laboratory recalls and for tasks of ticklers also offered providers who have left | They offer active providers only |
| Dnew-admin-8 | When the picture of a signature could not be deleted, the page said that it was deleted, and the picture stayed in use | The page says that the deletion failed |
| Dnew-admin-9 | A quick link of the appointment screen that was stored without a name could not be removed | It can |
| Dnew-admin-10 | A new template code of the schedule started with the booking limit "On-Call Urgent", although nobody had chosen it | It starts without a limit |
| Dnew-admin-11 | "Edit" in the window for day templates of the schedule led to an error page if there was no template to choose | The empty form comes |
| Dnew-admin-12 | In the window for day templates, the list of steps showed the usual step, whatever the opened template had | It shows the step of the template |
| Dnew-admin-13 | After a change, a cancellation or a deletion for a group of appointments the window said that an appointment was added. In Portuguese, a successful booking said that a deletion had failed | It says what was done |
| Dnew-admin-14 | "Group Cancel" led to an error page and cancelled nothing if one of the ticked providers had no appointment at that time. "Group Delete" removed nothing if this was the first one | The appointments of the others are cancelled or removed |
| Dnew-admin-15 | Booking for a group or in repeats led to an error page if the appointment had no reason code, or if the user had no program | The appointment is stored without it |
| Dnew-admin-16 | In the windows for holidays and one date of a schedule, the Enter key was refused or did not save. In the window for repeats it led to an error page | It presses "Save". In the window for repeats it does nothing, as in the ones for groups, day templates, template codes and text templates of the chart |
| Dnew-admin-17 | A group whose name has `&` or `%` could not be chosen on the month sheet of the schedule | It can |
| Dnew-admin-18 | A user who may see appointments but not the sheet of the day got a blank page | The page that says so comes |
| Dnew-admin-19 | When "Access Control" could not store one of the restrictions of a schedule, the schedule was left open to everyone | All are stored or none. "Save" appears once a schedule has been chosen |
| Dnew-admin-20 | The editor for the checklist of the pregnancy planner always led to an error page | It opens and saves, and the audit log records a change |
| Dnew-admin-23 | "Unlock Account" was offered to administrators who may only look, and pressing it was refused | Only those who may unlock see it |
| Dnew-admin-24 | Pressing "Save" twice for a new clinic message stored it twice, and the schedule showed it twice | It is stored once |
| Dnew-admin-25 | Pressing "Save" twice for a new issue said that the code already exists, although the issue had just been stored | The list with the new issue comes |
| Dnew-admin-26 | An administrator whose role has an entry for `_admin.*` saw no lookup lists | Every administrator sees them |
| Dnew-admin-27 | When the primary role of a provider was deleted, the same role could become the primary role again | The next stored role becomes the primary one |
| Dnew-admin-28 | Pressing "Add" twice for the role of a provider stored it twice. After one deletion the provider still had its rights | It is stored once. The page says that the provider holds the role already |
| Dnew-admin-42 | "Update" could change one role of a provider into another that the provider held already. After one deletion the provider still had its rights | Nothing is changed, and the page says why |
| Dnew-admin-43 | Pressing "Add" twice for an entry of a lookup list stored it twice | It is stored once |
| Dnew-admin-44 | A second click on "Create Key Pair" could make the browser drop the key file of a lab program and say that the pair exists. The name could not be used again | The same file comes again. After the download the button is off, and "Create another key pair" opens the next form |
| Dnew-admin-30 | When a flowsheet could not be switched on or off, the list came back as after a success | The list says that something went wrong |
| Dnew-admin-48 | When a part of the Preferences page could not be stored, the parts before it were stored all the same | All of it is stored or nothing, and a second window that saves at the same moment waits |
| Dnew-documents-1 | "Copy" in "Manage Emails", for an email that may still be sending or that is no longer there, filled the new window with program text | The window says so in the language of the user and can be closed |
| Dnew-documents-3 | "Restart Scheduler" in "Configure Fax" said nothing when the server could not restart it | The page says that the restart failed |
| Dnew-rx-1 | After "Reprint", the footer of a prescription with several drugs showed one print too few until it was opened again. Of two reprints at the same moment, one could be missing from the list of prints | The footer counts the new print, and both are in the list |
| Dnew-rx-2 | When a quantity, a dose or a frequency gave a course that ends after the year 9999, the prescription was stored without an end date and nobody was told | The card says so, and it is not saved until that is corrected |
| Dnew-rx-3 | Several drugs that were ticked and renewed together came without the question whether a drug that was discontinued, for example because of an adverse reaction, shall be prescribed again | Each of them asks, as when it is renewed alone |
| Dnew-documents-7 | A fax that was refused, for example because no account is active or the eForm has another patient now, ended with the general failure page without a reason. A kind of fax that does not exist was a 500 | The page says why nothing was faxed. A kind that does not exist is a 400 |
| Dnew-rx-4 | After a favourite was deleted or copied, a reload of the window offered to send the change again | The window shows the list |
| Dnew-rx-5 | After Archive, Mark as read, Mark as unread or Unlink, opening the window of the messages again showed an error (405) | The window shows the list |
| Dnew-chart-53 | "New Note" in the classic chart removed the draft of an earlier note. "Show Resolved Issues" and "Hide Resolved Issues" lost what was typed | A draft that waits opens first. The typed text stays |
| Dnew-chart-54 | The classic editor did not store what was chosen for an issue: acute, certain, major, resolved | It is stored with the note, for the issues that the user may change |
| Dnew-chart-55 | If two users worked on the issues of one patient at the same time, saving a note could undo what the other one had stored | What the other one has stored stays |
| Dnew-chart-56 | A resolved issue that was assigned again to a note became resolved again after a click on another of its marks | It stays open |
| Dnew-chart-57 | After a diagnosis was replaced in the chart, the ongoing concerns still showed the old one | They show the new one |
| Dnew-chart-59 | If a patient had two diagnoses with the same code, the wrong one could be ticked in a note that was opened | The one of the note is ticked |
| Dnew-chart-60 | "Cancel" in one editor could remove the draft of another editor of the same patient | It removes only its own draft |
| Dnew-chart-61 | "Sign, Save & Bill" opened the bill without the status of the appointment | The bill gets it |
| Dnew-chart-63 | The role of an issue was a text field that nothing stored. Enter in it deleted an issue | It is text |

### Administrators and packagers

| No. | Before | Now |
|---|---|---|
| 15 | On 706 addresses the text of an exception went to the log. Such a text can contain anything, a patient's name included | The log has only the lines shown below |
| 16 | The log named the files that were refused as patient photo or signature | It has only the reason |
| 17 | An upload that broke off left its temporary files behind, with the default permissions of the system | The files are deleted when the request ends, and only the account of CARLOS can read them |
| 18 | A download that the user cancelled left an error in the log | It leaves none |
| 19 | An address with a space, an accent or another character that no address of CARLOS has showed the login page with status 200 | 404 |
| 20 | `/administration/` was a 404 | It shows the administration page |
| 21 | On about half of the addresses the HTTP method `OPTIONS` ran the page | The answer is the list of allowed methods. Nothing runs. As for every other method, a page of BC billing is a 404 outside British Columbia, and a request from another web site a 403 |
| 22 | On some addresses `PUT`, `DELETE` and `PATCH` ran the page too | 405 on every page, with the general error page, also where JSON came before. The header `Allow` names the methods that the address accepts |
| 23 | 31 addresses that accept GET refused HEAD with 405 | GET also accepts HEAD by default. The export protocol requires 405 for HEAD on `/form/cdsExportSettings` and `/form/exportForms`, and a HEAD at `/oneId/callback` or `/oneId/callbackContinue` would use up the ticket of a sign-in. These four answer 405 and omit HEAD from `Allow` |
| 24 | On the pages that need no session, a parameter that cannot be decoded, such as `x=%zz`, led to the error page with status 500 | 400, as on all other pages |
| 53 | `Content-Language` named the first language of the browser, whatever the language of the answer was | It names the language of the answer |
| 25 | Every answer had the header `Content-Language` | It is missing where a filter answers instead of a page, such as the consent page of a mobile device |
| 42 | An administrator who may only read could store a flowsheet definition, by adding an empty file to the upload | Nothing of a refused upload is stored |
| 43 | A form with files of more than 50 MB that did not announce its length was handled as if it had no values | The answer is 413, as for one that announces its length |
| 51 | In a form with files, a text field could have 4,096 characters | All text fields together can have 16 MiB |
| 52 | The files of a form were stored, and the form of some upload pages came back with the reason of a refusal, before the right of the user was checked | The right comes first |
| 57 | The `Content-Type` of a form with files could be written loosely | It must follow the rules to the letter, as browsers and the usual programs write it. Otherwise the answer is 400. The same holds for a field or file name with a NUL character or with a code that cannot be read |
| 44 | When another web site sent a request to one of eight prescription addresses, the log had a line about missing instructions before the refusal | The request is refused before its values are looked at |
| 46 | When one page passed a request on to another, the lines of the second one named the address that was asked for | They name the address that answered |
| 47 | An unknown address below `/mfa/` answered 404 without a session | The sign-in page comes, as for every other unknown address |
| 64 | About 80 addresses answered a wrong HTTP method with a text of their own, with nothing, or without the header `Allow` | All answer alike: 405, the header `Allow` and the general error page |
| 65 | The REST list of the images for eForms answered 500 when their directory could not be read | It is empty, and the log has a warning |
| Dnew-on-billing-14 | The setting `RA_FORWORD` in `carlos.properties` named the page that came after the upload of a remittance advice and behind the entry "Billing Reconciliation" | CARLOS no longer reads it. The page is always `/billing/CA/ON/ViewGenRA`, which was the value in the packages |
| Dnew-on-billing-15 | A claim file was downloaded from `/servlet/OscarDownload`, and a remittance advice was sent to `/servlet/io.github.carlos_emr.DocumentUploadServlet` | The addresses are `/billing/CA/ON/OhipFileDownload` and `/billing/CA/ON/RaUpload`. A rule of your own firewall or proxy that names the old ones has to be changed |
| Dnew-page-6 | Behind the packaged nginx a browser kept some of the scripts and style sheets of CARLOS, and loaded the others again with every page | It keeps all of them until the next update. So never replace one by hand on the server, see [Build identity](build-identity.md#the-v-token-of-scripts-and-styles) |
| Dnew-admin-21 | With the packaged firewall, no list of the pregnancy planner or the annual review planner could be saved, not even an unchanged one | They can be saved. Script elements and addresses of other servers in a list are still refused |
| Dnew-admin-22 | A planner list in another encoding than UTF-8 lost its accents when it was saved in the editor, or could not be opened there | The editor shows it without "Save" and says that the file has to be converted first. The planners read it as before |
| Dnew-admin-31 | "Database/Document Download" led to an error page if `backup_path` was not set or its directory was empty | The page says which of the two it is, or that the directory does not exist |
| Dnew-admin-32 | A backup with a space or an accent in its name was listed but could not be downloaded | It can |
| Dnew-admin-45 | Two administrators who saved at the same moment could store the same code for two issues, or the same name for two REST clients | The second one is told that it is in use |
| Dnew-admin-46 | The audit log had no row for a new REST client, a new key pair of a lab program, a change of who may open a schedule, and "Fix Roles in Notes". The row of a downloaded backup did not name the file | It has all of them, without any key |
| Dnew-admin-49 | Opening the schedule for the first time stored a row in `ProviderPreference` for the provider | The defaults are shown. The first save adds the row |
| Dnew-admin-38 | The window for a group showed a provider as free who had an appointment that began later in the same time, such as 09:05 to 09:20 for a booking from 09:00 to 09:14 | It lists every appointment that takes a part of the time |
| Dnew-admin-39 | A day template of the schedule could be saved without a name | It is refused with a message, and the form keeps what was typed |
| Dnew-admin-40 | In a schedule that alternates weekly, week A and week B changed places at some New Years, next at the one of 2028 to 2029 | The weeks are counted from the start of the schedule. Days that are stored already do not change. A period that began before 2023 follows the new count when it is saved again |
| Dnew-admin-41 | The month sheet of the schedule led to an error page when its address had no date | It shows the current month |
| 92 | A configured report, with its columns of patients, left no entry in the audit log | Page and file leave one each, with the number of the report and of its rows |
| Dnew-chart-52 | The operations of the note editor were chosen by the parameter `method` of `/CaseManagementEntry`, and the firewall rules named that address | Each has an address of its own, which the rules name. `method` is refused with 400. A chart that was open during the upgrade has to be reloaded before the note is saved |
| Dnew-chart-58 | An issue of a chart that is not known, or an issue search after the session had lost the open note, gave the error page with an incident number | 400 or 409, and nothing is stored. The page gives the typed text back |
| Dnew-chart-62 | A summary box item with an unreadable number gave the error page with an incident number | 400, and nothing is stored |

Every failure of a page has one line in the log, followed by the stack trace if it is a fault. The text of the exception is
left out everywhere. The number after `incident` is also on the page that the user sees:

```text
ERROR … Unhandled java.lang.NullPointerException [incident 1b9d6bcd-…] in action io.github.carlos_emr.carlos.commn.web.ClinicManageController (POST) provider=999998 [request 1b9d6bcd-…]
WARN  … Authorization refused [incident 9b2f0c1e-…] java.lang.SecurityException in action … (GET) provider=999998: missing required sec object (_admin) [request 9b2f0c1e-…]
WARN  … Handled … [incident 7c4a8d09-…] in action … (GET) provider=999998 [request 7c4a8d09-…]
WARN  … A file of a form was refused: upload.refused.emptyFile [request 3f1c55aa-…]
WARN  … A form with files was refused: upload.refused.tooLarge [request 60d2e7b4-…]
```

`Handled` stands for a failure that a module shows on a page of its own. The user sees no number for a refused upload.

The number after `request` ends the first line of whatever a request writes to the log. An error page shows it too when no
exception was the cause, for example for an address that does not exist. `grep -A 40` with the number from the page finds
everything that CARLOS logged for the request, with the lines below, such as a stack trace.

The new file `requests.log`, beside `csrf.log`, has the number of requests, errors and the times of each address for every
hour. It contains no address with its values, no patient and no user. Seven older files are kept, about a year in a
normal clinic.

### Developers

| No. | Before | Now |
|---|---|---|
| 26 | From the names in a request Struts also filled in list positions, nested names, beans, dates and files. 290 such names existed, and no page sends them | Only the fields of [the form object](web-pages.md#form-objects) can be filled in |
| 27 | On three addresses a value of the request was used as the name of the answer: `ajaxview` in the chart, `quickListName` in the disease registry report and `transactionType` when a fax is cancelled | A constant of the program names the answer. An unknown part of the chart and an unknown type of fax get 400 |
| 28 | `/ClientImage` took the file and its name also from the text fields `clientImage` and `clientImageFileName`. The first of them discarded the uploaded file | These text fields have no effect |
| 29 | The 303 redirect after a selection of group notes had a body | It has none |
| 30 | The name of an answer that the configuration did not know gave 404 on 706 addresses, and 28 answers in the configuration led nowhere | There is no such configuration. A handler that ends without an answer gives 500 |
| 31 | Struts tags drew the lists of messages in a page | `<carlos:messages>` draws them. The texts are the same. The white space around them is different, and quotes and accents stand in the page as they are, not as entities |
| 32 | `request_locale` took any text for a language | A language that CARLOS has no texts in is ignored |
| 33 | `/form/` without the name of a form always gave 404 | If the request names a patient, a user without the right `_form` gets 403 |
| 34 | When a handler failed after it had opened the stream for a file, the error page failed too, and the log showed only the second failure | The container sends the error page, with the status of the first failure, and the log shows that one |
| 35 | An exception for which Ontario billing or MCEDT has an answer of its own led to the general error page if another exception wrapped it | The causes of an exception count as well |
| 36 | Some addresses that take only POST answered a GET with 403 if the user did not have the right | 405. The HTTP method comes before the right |
| 39 | If an upload of a report template had two files under different names, a hash table decided which one was used | The file that was sent first is used |
| 45 | The values of a sign-in form sent as `multipart/form-data` during a session were lost. No page sends that | They are read |
| 58 | The CSRF token was also found in a multipart body that is no form, such as `multipart/mixed` | Only `multipart/form-data` has fields. Any other body needs the token in the header |
| 66 | About 30 addresses looked at the values of a request before they asked for the right, so a user without the right could get 400 or 404 | 403. The right comes first |
| 67 | `/BillingInvoice` with `method=sendListEmail` returned the PDF of one invoice and recorded it as printed. No page sends this value | It is refused, like `sendEmail` |
| 76 | An empty archive in the import of eForms was answered with the import form, also for a user without a right to it | A general page says why the file was refused, with status 400 |
| 77 | Outside Ontario, `/oscarReport/obec` with a number that cannot be read showed the form of that report | 404, as without the number |
| 78 | After "Cancel", the page for MCEDT downloads got the name of a service that nothing asked for. The page for a new message wrote an empty patient number, or the word `null`, back into its form | Neither happens |
| 79 | With the packaged firewall, a chart opened from an appointment came without its notes when the reason for the visit held a semicolon or `&` before certain everyday words ("DM2; start insulin"), `../`, or a link to a numeric address at its beginning. ChartSpace did not open at all | Both open, with the notes |
| 40 | On a few refused requests and unknown addresses, `Vary`, `Content-Language` or `Cross-Origin-Embedder-Policy-Report-Only` was missing from the answer | On a few others. Nothing reads these headers there |
| Dnew-admin-33 | About 100 operations of the administration, the preferences, the schedule and the planners were chosen by a parameter such as `method`, `dboperation` or the text of a button, and many ran on GET as well | Each has an address of its own, which answers POST only if it changes something. The old address shows the page. It refuses the parameter with 400, and a POST with 405 if the page is only read. A number or a date that cannot be read is a 400, often a 500 before |
| Dnew-admin-34 | `/appointment/appointmentviewrecordcard` with a number that no appointment has was a 500 | 404. A patient number that is no number is a 400 at `/appointment/editappointment` and `/appointment/appointmentaddrecordprint` |
| Dnew-admin-35 | `/provider/providercontrol` with `displaymode=addstatus` or `updatepreference` stored a value | 400. The addresses are `POST /provider/AddStatus` and `POST /provider/ViewProviderUpdatePreference` |
| Dnew-admin-36 | `/admin/UpdateDemographicProvider?update=UpdateMrp` and three more values, with field names that began with this word | `POST /admin/UpdateDemographicProviderMrp`, `…Nurse`, `…Midwife` and `…Resident`, all with the fields `oldcust` and `newcust` |
| Dnew-admin-37 | `dboperation=demographic_search_merged` at `/admin/DemographicMergeRecord` listed the merged records | `mergedOnly=true` does. The former parameter has no effect |
| Dnew-admin-47 | Eleven pages of the administration that only read, such as `/admin/ViewAdmin` and `/admin/ViewJobs`, answered POST as well. An unreadable number of a site or a specialist, an unknown lab program, or an update of a provider without `sites` in a clinic with several sites was a 500 or stored something | GET only. 400, 404 for the lab program. Nothing is stored |
| Dnew-bc-commn-7 | On the pages for contacts, an unreadable patient number gave 403, an unknown contact or contact type 500 | 400 for a number or type that cannot be read, 404 for an unknown contact |
| Dnew-bc-commn-13 | The eligibility check of BC billing signed on to Teleplan before it noticed that a patient does not exist, and ended with 500 | 404, and Teleplan is not asked. A patient number that cannot be read is a 400 |
| Dnew-bc-commn-14 | The simulation of a Teleplan claim file read a date from `curDate`, which no page of British Columbia sends, and had two more addresses, `ViewBillingSim` and `ViewGenSimulation`, which nothing opens | The parameter has no effect, and the two addresses are gone |
| Dnew-bc-commn-15 | The simulation and the download of a Teleplan claim file took POST as well as GET, though nothing sends one | A POST is a 405 |
| Dnew-bc-commn-17 | A pregnancy or an episode with a number such as `0` or `-1` was a 400 | 404, like any other number that no record has. A number that cannot be read stays a 400 |
| Dnew-bc-commn-21 | `/admin/ManageClinic?method=update` and `/admin/ManageSites?method=add`, `edit`, `update` and `save`, with fields such as `clinic.clinicName` and `site.name` | `/admin/ManageClinicUpdate`, `/admin/ManageSitesNew`, `/admin/ManageSitesEdit` and `/admin/ManageSitesSave`, with the plain names `clinicName` and `name`. The old parameter is a 400, and a number that cannot be read as well |
| Dnew-bc-commn-23 | `/demographicSupport` with `method=getCountryAndProvinceCodes`, `getAddressAndPhoneHistoryAsJson` and `checkForDuplicates` | `GET /demographic/CountryAndProvinceCodes`, `GET /demographic/PhoneAndAddressHistory` and `POST /demographic/CheckForDuplicates`. The old address is gone. An unknown country is a 404 instead of a 500, and a patient number that is missing or cannot be read is a 400 |
| Dnew-bc-commn-25 | `/report/DxresearchReport` with nine values of `method`; the choice of patients was `patientRegistedAll` and four more | `GET /report/DxresearchReportSearch?SearchBy=ALL` (or `DISTINCT`, `ACTIVE`, `DELETED`, `RESOLVED`), and `POST` to `…Download`, `…AddCode`, `…ClearCodes` and `…EditDescription`. A provider number or a code that cannot be one is a 400 instead of a general page with status 200, and the description of an unknown code a 404 instead of a 500 |
| Dnew-bc-commn-28 | `/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomAction` with seven values of `method`, and `/encounter/oscarMeasurements/FlowSheetDrugAction` with `method=save` and `dxSave` | `POST` to `…/adminFlowsheet/FlowSheetCustomAddMeasurement`, `…UpdateMeasurement`, `…HideMeasurement`, `…RestoreMeasurement`, `…RevertMeasurement` and `…RemoveChange`, to `…/adminFlowsheet/CreateFlowsheet`, and to `/encounter/oscarMeasurements/FlowSheetLinkDrug` and `FlowSheetLinkDiagnosis`. A change leads to `ViewEditFlowsheet`. A number that cannot be read, or a position that the flowsheet does not have, is a 400 instead of a 500 |
| Dnew-bc-commn-33 | `/provider/SearchProvider?method=labSearch&term=`, the list of providers for the fields of a lab | `GET /provider/SearchProviderForLab?term=`. Without words both searches answer 400 instead of 500, and so does `/notification/create` for a type or a number that is missing or longer than its column |
| Dnew-bc-commn-35 | 64 addresses `/casemgmt/View…` and `/encounter/…/View…` that showed a page of another address without its data, a part of a page, or a page of a removed feature. Nothing in CARLOS opened them | Gone (404). The page has the address of the operation that prepares it, for example `/encounter/immunization/initSchedule` for `/encounter/immunization/ViewSchedule`. `/casemgmt/ViewChartNotes` stays |
| Dnew-bc-commn-36 | `/encounter/oscarMeasurements/ViewAddMeasurementMap2`, the link "map" of a laboratory code | `/encounter/oscarMeasurements/ViewAddMeasurementMap`. What that address showed before is the page of `/encounter/oscarMeasurements/AddMeasurementMap` |
| Dnew-bc-commn-37 | `/billing/CA/BC/billingEditCode` (Edit of a service code, British Columbia) with two values of `method`, `/billing/CA/BC/billingAddCode?whereTo=private`, and `/billing/CA/BC/ViewBillingEditCode?code=&desc=&value=` | `POST /billing/CA/BC/billingEditCodeSave` for one fee and `POST /billing/CA/BC/billingAddPrivateCode` for a private code; the Back button opens the list. `ViewBillingEditCode?codeId=` alone names the fee, and the page shows the code and the text that are stored for it. A number that cannot be read is a 400 and an unknown one a 404, instead of a 500 or an empty page |
| Dnew-bc-commn-38 | Service codes of British Columbia: adding a code, and the page with its fees | Only exactly this code counts. "A1" can be added beside "A10", and its page lists no fees of "A10". Without a code the Add pages ask for one |
| Dnew-bc-commn-39 | `POST /billing/CA/BC/billingEditCodeSave` with a day that cannot be read | 400, and nothing is stored. Such a day was stored as no date or as another day |
| Dnew-bc-commn-40 | `POST /billing/CA/BC/ManageTeleplanCommitBillingCodes` (fees of MSP) with a code that the clinic has | The code gets a further fee from today on, and the earlier one stays for bills of earlier days. A code has one fee for each day on which one begins: taking a list over again on the same day changes the fee of that day. All chosen codes are stored or none; before, the page failed at the first known code |
| Dnew-bc-commn-41 | Add pages of the service codes of British Columbia after a refused code or price, and the tray fees after a refused code | The typed values stay in the fields |
| Dnew-bc-commn-42 | `/billing/CA/BC/supServiceCodeAssocAction` (tray fees) with two values of `actionMode`, and the list of the diagnoses of the service codes under POST | `POST /billing/CA/BC/supServiceCodeAssocSave` and `…Delete`; the old address shows the list. `showServiceCodeAssocs` and `editServiceCodeAssocAction` take GET only, as their links send it, and Remove answers with a redirect to the list. `associateCodesAction` (with the names `svcAssoc.serviceCode` and `svcAssoc.dxCodes`) and `saveAssocAction` stay as they are |
| Dnew-bc-commn-43 | `ViewBillingAddReferralDoc` and `AddReferralDoc` of British Columbia with an `id` that is no number, or of a doctor who is not there | 400 and 404. Before, the save answered 500, or showed the list as if it had saved, and the page opened an empty form for a new doctor |
| Dnew-bc-commn-44 | `POST /billing/CA/BC/AddReferralDoc` with the billing number of another doctor | The form shows what was typed. Before, it came back empty for a new doctor and with the stored values for a known one |
| Dnew-bc-commn-45 | "Settle Paid Claims" of British Columbia settled the claims through `POST /billing/CA/BC/ViewSettleBG?settled=false`, and the same address with `settled=true` said that the adjustment was completed, whatever had happened | `POST /billing/CA/BC/SettleBG` settles them, and only its own answer reports a result. The claims are settled one at a time, each completely or not at all, and a claim that a remittance settles at the same moment is not adjusted a second time |
| Dnew-bc-commn-46 | `/billing/CA/BC/ViewGenTAS00`, `ViewGenTAS01` and `ViewGenTAS22` without `rano`, `ViewGenTAS00ByOfficeNo` without `officeNo`, `ViewWcbForms` without `demographicNo` and `ViewBillingCalendarPopup` with a year that is no number were a 500 | 400 |
| Dnew-bc-commn-47 | A remittance of MSP was uploaded to `/servlet/oscar.DocumentTeleplanReportUploadServlet`, which passed it on to the address in the setting `TA_FORWARD` | `POST /billing/CA/BC/TeleplanReportUpload`, which imports it itself. The old address and `/billing/CA/BC/ViewGenTA` are gone, and `TA_FORWARD` has no effect. An empty file is refused with the page that all uploads have |
| Dnew-bc-commn-48 | An empty line in a remittance of MSP stopped its import with a 500 | It is read over. A line that is too short for a record still stops the import, and nothing of the file is stored |
| Dnew-bc-commn-49 | `/billing/CA/BC/ViewBillingDigSearch` divided a diagnosis with a letter: for V01 it listed the codes that begin with 01 | It lists the codes that begin with V01. Without such a code it looks for the text in the descriptions |
| Dnew-bc-commn-50 | The rejection report of British Columbia printed the name of the payee behind "Account" | It prints the name of the provider whose account was chosen |
| Dnew-bc-commn-51 | `/BillingInvoicePrint` and `/BillingInvoiceListPrint` without a number, or with one that cannot be read, were a 500; from "FAKE 12-3" the first one printed the invoice 123 | 400 |
| Dnew-bc-commn-52 | `/admin/ManageBillingReferral` had two more searches, `method=searchByNo` and `method=searchBySpecialty`, and `/printReferralLabelAction` took a list of numbers in `ids`; no page used them. With `useCheckList=true` it printed the list of labels | The first three are gone. The search is `/admin/ManageBillingReferralSearch`, which finds by number, name, specialty and address, and `/printReferralLabelChecklist` prints the list |
| Dnew-bc-commn-53 | `/BillingONReview?method=getClinic` gave the record of the clinic as JSON; no page asked for it | 400. The address gives the record of a patient, as before |
| Dnew-bc-commn-54 | "Apply premium" on a remittance advice stored the premiums one by one; an unknown provider beside the second one stopped it after the first was stored | All are stored or none |
| Dnew-bc-commn-55 | `/DemographicExtService` without a readable patient number was a 500 | 400 |
| Dnew-bc-commn-56 | Saving the billing preferences without a readable referral type was a 500; a POST to `/billing/CA/BC/viewBillingPreferencesAction` showed the page | 400; the page is only read |
| Dnew-bc-commn-57 | "Receive Payment" could be opened with POST; the line, the bill and its status were checked once before the bill was locked and again after that | It is opened with GET, as the receipt does. The checks are made once, while the bill is locked; the messages are the same |
| Dnew-bc-commn-58 | The bill-to editor of British Columbia took `submit=Search`, `submit=Save` with `action=edit<name>` or `action=add<name>` | `/billing/CA/BC/OnAddEdit3rdAddrSearch`, `...Save` and `...Add`, as in Ontario. The old address opens the editor and refuses these parameters |
| Dnew-bc-commn-59 | When the Teleplan password could not be encrypted, "Set Teleplan Password" reported success all the same | The user gets the error page, and user name and password stay as they were. User name and password are stored together or not at all |
| Dnew-bc-commn-60 | The printed statements of private bills (`/billing/CA/BC/privateBilling/StatementPreview`) answered GET as well, with the patients in the address | The page sends its selection by POST, as before; GET gets 405. The former addresses `ViewStatement` and `PrintPreview` lead to the private bills on every request |
| Dnew-bc-commn-61 | "Billing Correction" of British Columbia answered a number that no bill has with a 404 | The page is shown again with the number, so that the user can correct it. The later steps refuse it as before |
| Dnew-bc-commn-62 | Unbilling (`BillingDeleteNoAppt`, `BillingDeleteWithoutNo`) without a readable number showed "Unable to delete billing record." with status 200 | 400, as in Ontario |
| Dnew-bc-commn-63 | `/billing/CA/BC/ViewBillingCorrectionReview` answered POST as well | The page is only read, with GET; a POST gets 405 |
| Dnew-bc-commn-64 | `/billing/CA/BC/billingView` showed the bill, or with `receipt=yes` the receipt, on GET and POST | The receipt has the address `/billing/CA/BC/billingViewReceipt`. Both are only read. The old address refuses `receipt=yes` |
| Dnew-bc-commn-65 | "Update Invoice" of a private receipt took a payee (`billingProvider`) that no page sent, and stored a missing field as empty | A payee is not taken. A missing field is a 400 and what is stored stays |
| Dnew-bc-commn-66 | A stored bill could not be opened (500) once the fee list had an unreadable percentage for one of its services | It is shown with the amounts it was stored with |
| Dnew-bc-commn-67 | The bill showed only the day of the month as the date of birth | The whole date |
| Dnew-bc-commn-68 | In the report of flu shots, the number of every other bill led to an address that does not exist (404) | It opens the bill |
| Dnew-bc-commn-69 | The receipt, the bill status, the transactions of a bill and the message after a payment of British Columbia showed amounts in the format of the server's language, on a server without a country as "¤25.50" | Always as in Canada: "$25.50" |
| Dnew-bc-commn-70 | Fee of a service of British Columbia: bill form, "Continue", quick billing, Adjust Bill, correction of a bill. They took the newest fee, also one that begins later, or the price of another code that starts with the same characters ("A10" for "A1"); a private bill could show the private price and be stored with the price of MSP | One rule at all places: the fee of exactly this code with the latest start day that is not after the day of the service; if none had begun, the earliest one. A private bill takes the private fee ("A" and the code) whenever there is one. The bill is stored with the price that the form shows, and the form loads its prices again when the day of the service or private/not private changes |
| Dnew-bc-commn-71 | `/billing/CA/BC/ViewBillingGetPriceCode` | Gone: no page called it |
| Dnew-bc-commn-72 | "Create New Association" of service codes when a diagnosis without a service code is stored | Opens empty again; it does not look for a code that was not typed |
| Dnew-bc-commn-73 | A change in the flowsheet editor | Leads to `GET /encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomEditor`, which asks for the rights of the change and no others. After a change for the clinic it shows the flowsheet of the clinic, also when the request named a patient. "Already added at a higher level" now looks for added measurements and not for hidden ones |
| Dnew-messenger-1 | A message with a recipient that cannot be read ended in the error page | It goes to the others, and the page after sending says that not everybody got it |
| Dnew-messenger-2 | Items of a chart in a message: an item that was not ticked went out as well when the number of a ticked one ended with its number, item 1 with item 11 | Only the ticked items go out |
| Dnew-messenger-3 | The page for a new message led to the sign-in page when nothing else of the messenger had been opened since signing in | It opens |
| Dnew-bc-commn-74 | Requests that no page sends: `/admin/ManageClinic?expectedClinicId=` with something else than a number, `/printReferralLabelAction?billingreferralNo=0` or negative, a negative link number in `ContactSaveList` | 404, 400 and 400, nothing stored |
| Dnew-bc-commn-75 | Windows of the ticklers: missing or unreadable `tickler_no`; `POST` on a window or on the list, which only show something; a day of the list that cannot be read | 400 (was 403); 405; 400. The names of the states in the list are in the language of the page |
| Dnew-bc-commn-76 | `POST /tickler/AddTickler` and the other ways to make a tickler | A tickler for several patients is stored for all of them or for none. An unreadable day or patient is 400. If the save fails, the general page with an incident number appears |
| Dnew-documents-2 | `/email/emailSendAction` with three values of `method` and `/admin/ManageEmails` with `fetchEmails`, `resendEmail` and `setResolved`. The browser said which kind of email it was | `POST /email/SendEmail`, `/email/CancelEmail`, `/admin/ManageEmailsSearch`, `…Resend` and `…Resolve`. The server knows the kind from the window it opened. A status or a patient of the search that cannot be read is a 400, before it was an empty list |
| Dnew-documents-4 | `/admin/ManageFax` with `configure`, `testConnection`, `restartFaxScheduler`, `getFaxSchedularStatus` and `getPendingIncomingFaxes`. A failure while several accounts were saved left the first ones changed | `POST /admin/ConfigureFax`, `/admin/TestFaxConnection`, `/admin/RestartFaxScheduler`, `GET /admin/FaxSchedulerStatus`, `/admin/PendingIncomingFaxes`. All accounts of a form are saved or none |
| Dnew-documents-5 | `/admin/ManageFaxes` with `fetchFaxStatus`, `viewFax`, `getPageCount`, `CancelFax`, `ResendFax`, `SetCompleted` and `VerifyDelivery` | `POST /admin/ManageFaxesSearch`, `GET /admin/ManageFaxesView`, `GET /admin/ManageFaxesPageCount`, `POST /admin/ManageFaxesCancel`, `…CancelLocally` (a fax on the line of a retired account), `…Resend`, `…Resolve` and `…VerifyDelivery` |
| Dnew-documents-6 | `/fax/faxAction` with `prepareFax`, `queue`, `cancel`, `cancelStagedEFormFax`, `getPreview` and `getPageCount` | `POST /fax/PrepareFax`, `/fax/QueueFax`, `/fax/CancelFax`, `/fax/CancelStagedEFormFax`, `GET /fax/PreviewFax`, `/fax/PreviewFaxPage` and `/fax/FaxPageCount` |
| Dnew-documents-8 | `/documentManager/ManageDocument` with fourteen values of `method`, and `/documentManager/PatientName` as one of them (`getDemoNameAjax`) | Each has an address of its own that begins with `/documentManager/ManageDocument`, for example `GET …ViewPage` and `POST …Update`. `ManageDocument?method=display` stays. A missing number is a 400 and a page that the document does not have a 404, both were a 500 |
| Dnew-documents-9 | `/documentManager/ViewIncomingDocs` turned, deleted and extracted pages when `pdfAction` said so | `POST /documentManager/IncomingDocsRotatePage`, `…RotateAllPages`, `…DeletePage`, `…DeletePdf` and `…ExtractPages` |
| Dnew-documents-10 | `/previewDocs` with nine values of `method` | `/chooseConsultationAttachments`, `/chooseEFormAttachments` and `/chooseTicklerAttachments` for the windows, `/previewStoredDocument`, `/previewEForm`, `/previewEncounterForm`, `/previewHrmReport`, `/previewLabReport` and `/previewPreparedPdf` for one record |
| Dnew-eform-1 | An eForm that was uploaded with a subject lost it. When its name was already in the library, the page came back empty without a reason | The subject is stored, and the page says what was wrong |
| Dnew-eform-2 | Saving an eForm in the editor after somebody else had removed it from the database led to an error page, and the typed HTML was lost | The editor says that the form no longer exists and keeps the HTML |
| Dnew-eform-3 | The import of eForms led to an error page when no file was chosen or when the description of a form in the archive could not be read | The page says so |
| Dnew-eform-4 | When one entry of an eForm template could not be written into the chart, the entries before it stayed there | All entries of the template are written, or none. The page says that the form is saved and that the chart entries are missing |
| Dnew-eform-5 | Some refusals of a new eForm showed "No Such Form in Database" | The answer is the reason; the form can be sent again from the page before |

## Where things are now

| With Struts | With Spring |
|---|---|
| `struts.xml` and 18 files `struts-….xml` | The address stands on the handler method. [The route table](web-pages.md#the-route-table) lists them all |
| `…2Action extends ActionSupport`, a new object for each request | `…Controller` with `@Controller`, one object for all requests |
| `SpringUtils.getBean` in the action | The constructor |
| `ServletActionContext.getRequest()` and `getResponse()` | [Arguments of the handler](web-pages.md#what-a-handler-can-take) |
| `execute()` that reads the parameter `method` | One handler for each operation |
| `"success"` and its `<result>` | [The name of the page](web-pages.md#what-a-handler-answers), `redirect:` or `forward:` |
| `return NONE` | `return null`, or a `void` handler |
| Setters with `@StrutsParameter`, filled in by OGNL | [A form object](web-pages.md#form-objects) or `@RequestParam` |
| Getters of the action that the JSP reads | Values in the `Model` |
| `addActionError`, `addFieldError`, `getText` | [`PageMessages`](web-pages.md#messages) |
| Struts tags such as `<s:actionerror/>` and `<s:if>` | `<carlos:messages>` and JSTL |
| `UploadedFilesAware` | [`MultipartFile`](web-pages.md#uploads) |
| `hasPrivilege` as the first thing in `execute()` | [`@RequiresPrivilege`](web-pages.md#who-may-use-a-page), checked before the handler runs |
| A hand-written check for POST | [`@PostMapping`](web-pages.md#http-methods-and-operations) |
| `<exception-mapping>` and `CarlosExceptionMappingInterceptor` | [`@ExceptionHandler`](web-pages.md#errors) and `PageExceptionResolver` |
| The interceptor stack `carlosDefaultStack` | The interceptors in `PageServletConfiguration` |
| The filters `struts2-prepare` and `struts2-execute` | The servlet `pages`, see [How a request reaches a controller](architecture/mvc.md#how-a-request-reaches-a-controller) |
| `SectionRootCompatibilityFilter` | An address like any other |
| `scripts/validate_struts_actions.sh` | `scripts/validate_page_routes.py`, which checks the route table |
| `scripts/lint/check-struts-dtd.sh` | `scripts/lint/check-no-struts.sh`, which refuses Struts anywhere in the application |

The libraries `struts2-core`, `struts2-spring-plugin`, `ognl`, `freemarker`, `javassist` and `webjars-locator-lite` have
left the WAR. The enforcer execution `ban-struts` in `pom.xml` fails the build if a dependency brings Struts or OGNL back.
Commons FileUpload, which came with Struts, is a dependency of its own now.

### Class names

`Xyz2Action` is now `XyzController`. Page classes that ended in `Action` without the 2 follow the same rule, for example
those of ChartSpace, and the first letter is always a capital: `dxResearch2Action` is `DxResearchController`. Tests were
renamed with their class. These classes have a name that the rule does not give:

| Before | Now |
|---|---|
| `dxCodeSearchJSON2Action` | `DxCodeSearchJsonController` |
| `EctDisplayLabAction22Action` | `EctDisplayLabController` |
| `MeasurementGraphAction22Action` | `MeasurementGraphController` |
| `MfaActions2Action` | `MfaController` |
| `OneIdActionSupport` | `OneIdWebReplies` |
| `TeleplanCorrectionActionWCB2Action` | `TeleplanCorrectionWcbController` |
| `ViewPreferenceAction2Action` | `ProviderPreferencesController` |
| `WCBAction22Action` | `WcbFormController` |
| `FrmPDFServlet` | `FormPrintController` |
| `FrmCustomedPDFServlet`, `PrescriptionPdfServlet` | `RxPrescriptionPdfController` |
| `ContentRenderingServlet` | `RxPrescriptionQrController` |
| `ImageRenderingServlet` | `ImageController` |
| `TeleplanCorrectionActionWCB2Action` | `WcbCorrectionController` |
| `ViewPreferenceAction2Action` | `ViewPreferenceController` |
| `WCBAction22Action` | `WcbReportController` |

Some old names stay, because something outside the code knows them:

| Name | Who knows it |
|---|---|
| `Login2Action` and its test | The tests of `carlos-ctl` open the file by its name |
| Names in stored records, such as `TicklerList2Action` and `ContentRenderingServlet` in the audit log and `InsideLabUpload2Action` in imported laboratory results | Older records have the same text, so a search finds both |
| Names in the comments of Flyway migrations | A published migration is never edited |

Seven classes that no address reached were removed: `EctDisplayDxAction`, `LookupCodeEdit2Action`, `LookupCodeList2Action`,
`LookupList2Action`, `LookupTableList2Action`, `RptShowConsult2Action` and `ViewAuthenticatedPage2Action`.

### Changes from a branch with Struts

A fix for an older version still names the old classes. Git follows the renames when it merges, and
`git log --follow` shows the history of a class across them. What a merge cannot do:

- An entry in a `struts-….xml` file has no counterpart. Write its address, HTTP methods and page onto the handler.
- A new action has to become a controller. [Web pages](web-pages.md) describes one; the table above says where each part
  goes.
- A new address goes into [the route table](web-pages.md#the-route-table) and
  [the other lists that name addresses](web-pages.md#other-lists-that-name-addresses).

## Legacy form retirement milestone (`claude/fervent-wozniak-c3t9dk`)

After the `w7-encounter` merge landed at `b917befae` (`b917befaeceeffb5a67e00aa0ac8f5687eb930e8`; all 92 `encounter/*` pages migrated onto Spring MVC views), the owner overrode the earlier legacy-form parity hold and retired covered hardcoded legacy JSP forms onto `form/engine` plus external `carlos-forms` / `carlos-forms-rourke` packages (`carlos-ctl forms install`):

- **Removed in this retirement wave:** **99** covered legacy form JSPs under `src/main/webapp/WEB-INF/jsp/form/`, **17** orphaned CSS/JS assets (`13` under `src/main/webapp/form/`, `3` under `src/main/webapp/js/`, and `share/javascript/forms/completed-age.js`), and **50** retired Java classes under `io.github.carlos_emr.carlos.form` (including `FormPrintController` listed in the historical Struts table above, `FrmFormController`, `FrmSetupFormController`, `MeasurementFormSaveService`, `RhImmuneGlobulinController`, `SetupFormPageService`, `BpmhFormRetrieveController`, `FormPageViewModel`, `FormPageViewModelAssembler`, and 20 `Frm*Record` classes).
- **Kept under `WEB-INF/jsp/form/` (14 files):** the **3 uncovered clinical forms** (`formDischargeSummary.jsp` and `formDischargeSummaryPrint.jsp`, `formcounsellorassessment.jsp`, `formreceptionassessment.jsp`), the 4 support JSPs (`formSaved.jsp`, `formselect.jsp`, `formXmlUpload.jsp`, `formXmlUploadSuccess.jsp`), and the 6 `form/engine/**` files (`export-forms.jsp`, `form.jsp`, `handlers.jsp`, `history.jsp`, `printed-end.jspf`, `unavailable.jsp`).
- **Kept shared stylesheet:** `form/bcArStyle.css` stays because `admin/securityupdatesecurity.jsp` still loads it.
- **Uninstalled and retired addresses/POSTs:** `RemovedForms` answers requests for uninstalled or retired legacy forms and retired save/workflow/print POST actions with an **HTTP 503** explanation, audited via `FormAudit.Event.UNAVAILABLE`, without reflecting PHI or raw caller input. `ClassicChartViewModelAssembler` routes retired legacy form dropdown entries via `FormViewRoutes.resolveRetiredActionPath` to that explanation instead of raw `.jsp`/`.do` 404s.
- **Pure-JPA storage classes pending CI cleanup:** seven storage service/type classes (`BCAR2020FormSaveService`, `Growth0To36FormService`, `Growth0To36FormValues`, `RehabStudyFormService`, `RehabStudyForms`, `RehabStudyFormType`, `RehabStudyFormValues`) stay until an owner patch drops the three pinned legacy-writer MariaDB tests from `.github/workflows/maven-project.yml` and `scripts/ci/verify-mariadb-dao-reports.py`. `FormBPMHDaoPersistenceIntegrationTest` stays because it covers the kept `FormBPMH` entity and DAO.
- **QA holds kept unchanged:** Classic Chart (`CaseManagementView.jsp`), Legacy Rx (`rx/*`), Legacy Schedule (`provider/*` / `schedule/*`), BC `billing` table (`Billing`/`BillingDao`), InboxHub plus the 13 shared `oscarMDS/` pages and shared `mds/` infrastructure, and `mcedt/mailbox/` remain kept.
- **Regenerated snapshots:** `unfinished-pages.tsv` `137 -> 39` (`-98`: `13` kept `form/*`, `7` `login/*` & `mfa/*`, `19` other non-login), `jsp-raw-scriptlet-baseline.txt` `105 -> 8` (`-97`), `page-routes.tsv` `1,871 -> 1,859` data rows, `page-data.tsv` `418 -> 415` data rows (`-3`), `classes-that-fetch-beans.txt` `145 -> 138` (`-7`), and `unfinished-writes.txt` stays `0`.

## Tier-1 UI retirements (`DEF-206`, `DEF-234`, `DEF-255`)

Merged from `claude/fervent-wozniak-c3t9dk-tier1-cleanup` (`2ad51a862a`; 40 main files / 8,506 lines and 14 test files / 4,906 lines deleted; 35 files edited):

- **Rx full-page `WriteScript.jsp` editor (`DEF-206`):** deleted `RxRetiredEditorController`, `RxWriteScriptForm`, `RxWriteScriptViewModel*`, `LegacySigPreviewService`, `WEB-INF/jsp/rx/WriteScript.jsp`, `js/rx/writeScript.js`, `share/javascript/rx-legacy-sig.js`, and 4 dedicated tests (incl. `scripts/rx-legacy-editor-form.test.js`). Dropped ModSecurity rule `1107` and `params = "!parameterValue"` on `RxWriteScriptController.java:102` (keeping `RxWriteScriptController` live for `/rx/` and `/carlosrx/`). Refreshed `docs/cds-spec-review.json` / `docs/cds-spec-crosswalk.json` (`407` fields).
- **Older BC bill correction UI (`DEF-234` / `#4695`):** deleted 7 `billings/ca/bc/pageUtil/` classes (`BcCorrection*`, `BillingCorrectionSubmitService`), 5 `WEB-INF/jsp/billing/CA/BC/billingCorrection*.jsp` / `billingDataRetrieve.jspf` files, `css/billing/CA/BC/billingCorrection.css`, `js/billing/CA/BC/billingCorrection.js`, and 4 dedicated tests. Removed `"billingcorrection.jsp"` from `HttpMethodGuardFilter` (keeping `"billingcorrectionsubmit.jsp"` for Ontario) and `Scope.BILLING_BC_CORRECTION` from `FormSubmissionGuard`. Kept `AdjustBill*`, `BillStatus*`, BC `WcbCorrection*`, and Ontario `billingCorrection*` intact.
- **Pre-mailbox MCEDT UI (`DEF-255`):** deleted 8 root `integration/mcedt/` classes (`ResourceController`, `UpdateController`, `UploadController`, `Mcedt{Index,Info,Update,UpdateUpload,Uploads}ViewModel`), 6 `WEB-INF/jsp/mcedt/*.jsp` files, 4 `js/mcedt/*.js` files, and 6 dedicated tests. Moved `TypeOption`/`DetailItem` into `MailboxViewModel`, repointed `mcedt/mailbox/addUpload.jsp` to `mailbox/head-includes.jsp`, linked `admin/admin.jsp` and `administration/leftNav.jspf` unconditionally to `/mcedt/kaimcedt`, and kept all `mcedt/mailbox/**` and live `/mcedt/openAddUploadMailbox` intact.
- **Coverage floors:** converted the 7 deleted source floors under `scripts/coverage/floors/` to `kind: "remove"` tombstones.

## Ontario `isNewONbilling=false` and classic-inbox shell retirements

Merged from `claude/fervent-wozniak-c3t9dk-onbilling-inbox` (`478d334fd`):

- **Ontario `isNewONbilling=false` retired:** removed legacy `billing`-table fallback branches across Ontario billing assemblers/services/controllers, deleted `POST /billing/CA/ON/ViewInrGenINRbilling`, `InrBillPersister`, `billings/OHIP/ExtractBean`, `VisitReportData`, dead `BillingCorrectionRecordService.updateBillingClaimHeader(...)`, and 4 obsolete tests. Switched `GenerateRaSummaryViewModelAssembler` to `BillingONCHeader1Dao.findWithItems(...)`. Added fail-fast `OntarioBillingModeStartupValidator` rejecting explicit `isNewONbilling=false` on Ontario deployments. Reclassified `isNewONbilling` as `dropped-flag` in `overrides_props.py`, `o19map_props.json`, and `o19_preflight.json`. Kept BC `Billing`/`BillingDao` intact. Note: `POST /billing/CA/ON/ViewGenRASummary` and `ViewGenRASummaryDetail` remain linked only to each other and may be retired separately.
- **Classic inbox list shell retired:** deleted `WEB-INF/jsp/oscarMDS/{Index,Page,Splitclose}.jsp`, `js/mds/{inboxIndex,inboxPage}.js`, `DocumentInboxController`, 7 `documentManager/inbox/` classes, `<carlos:inboxItem>`, and 3 classic-only Java tests. Extracted `inboxhub/display/InboxListFlagsLoader` from `InboxViewModelAssembler`, and repointed `oscarMDS/Search.jsp` to `POST /web/inboxhub/Inboxhub` with `LegacyLabSearchParams` mapping in `InboxhubController`. Kept InboxHub, all 13 shared `WEB-INF/jsp/oscarMDS/` dialogs/viewers, `mds/data/GroupedReports.java`, `QueuedDocuments*`, `InboxPatientLinkController`, `oscarMDSIndex.js`, `inboxContext.js`, `closeWindow.js`, and `search.js` intact.
- **CI browser fixture & coverage floors:** kept `.github/` untouched and repurposed `scripts/inbox-classic-list-browser-checks.js` to verify in Chromium that the retired classic-inbox files stay absent and `oscarMDS/Search.jsp` submits to `/web/inboxhub/Inboxhub` (`release-2026.08-ci-browser-fixtures.json` updated, count remains `30`); kept all 7 `kind: "remove"` coverage floor tombstones from Helper B.

## Declarative JS helpers and micro-JS consolidation

Merged from `claude/fervent-wozniak-c3t9dk-micro-js` (`4e3cb027f`; 83 files changed, `+589 / -1,149`):

- Extended `js/carlosPage.js` (`confirm-click`, `navigate` with trimmed same-origin `http:`/`https:` validation rejecting `//`, `close-and-refresh`, `confirm-submit`, `submit-form`, `auto-close`, `auto-print`, `auto-back`, `auto-close-and-refresh`, `window-focus`), hardened `js/dataTable.js` (availability guard + `data-language-url`), added `js/datePicker.js` (`AGPL-3.0-or-later`), documented them in `docs/architecture/pages.md`, and refreshed SHA-384 SRI hashes across all 7 static `.html` files loading `carlosPage.js`.
- Collapsed **30** pure-boilerplate micro-JS files (`1,035` lines deleted) across owned directories onto those declarative helpers. `remaining/handoff-micro-js.md` tracks the 89 deferred `<= 45`-line candidates (`billing/`, `rx/`, `mcedt/`, `mds/`, `inboxhub/`, `form/`) and 6 test-pinned owned candidates for post-merge cleanup.

## Wave C domain DI conversions and unused tag removals (Helper D)

Merged from `claude/fervent-wozniak-c3t9dk-wavec-domains` (`dc4a4e89e`; `38/39` target classes drained, `0` conflicts, `0` `test-context-full.xml` edits):

- Deleted 10 dead zero-caller classes (+ 4 orphan unit tests) and 8 unused JSP custom tags (+ `SecurityAccess`, `WEB-INF/caisirole-tag.tld`, 4 orphan tag tests). Kept `WEB-INF/oscar-tag.tld` with `filledScratch`, `oscarPropertiesCheck`, `nameage`, and `customInterface`. Converted all 19 deleted source coverage floors under `scripts/coverage/floors/` to `kind: "remove"` tombstones.
- Converted 9 consultation/measurement/chart/lab helpers (`MeasurementMapConfig`, `GroupNoteCopies`, `NoteDisplayLocal`, `EctConsultationFormRequestUtil` via `@Service ConsultationRequestDetailsFactory`, `EctViewConsultationRequestsUtil`, `EctMeasurementTypeBeanHandler`, `EctMeasurementTypesBeanHandler`, `EctValidationsBeanHandler`, `LabServiceDateCache`) and 11 dxResearch/waitinglist/report/messenger/SMART helpers (`dxQuickListBeanHandler`, `dxQuickListItemsHandler`, `dxResearchBean`, `waitinglist.WaitingList`, `report.data.DemographicSets`, `ReportCohortAccessResolver`, `ReportManager`, `ProviderServiceReportUIBean`, `MsgGenerate`, `MsgDisplayMessagesBean`, `SmartSessionBinding` via `@Component SmartSessionRevocationRegistrar`).
- Deferred `hospitalReportManager/HRMUtil.java` (1/39) to post-release-sync Wave C; full caller list and recipe recorded in `remaining/integration.md`.





