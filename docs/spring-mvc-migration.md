<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->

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
  log, patient numbers and names included.
- **Programs that read the log.** The lines of Struts no longer exist. [The new lines](#administrators-and-packagers) have
  one form for all pages.
- **Links and programs that open a page with a parameter such as `method=`.** Compare them with
  [the list of moved operations](../src/test/resources/mvc/moved-operations.tsv).
- **Your own firewall or proxy rules.** The same table shows which addresses to look for. The rules in the packages are
  adapted already.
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
- **The database, `carlos.properties` and `carlos-ctl`.** There is no migration and no new setting.
- **The way CARLOS is built and started.** It is one WAR on Tomcat 11, and services and data access objects are still
  defined in the XML files of the root context. Only the controllers have a context of their own, written in Java.

Each of these would be a change with its own risks, and none was needed to replace Struts.

## Addresses

Internal page operations can move to clearer controller addresses when their callers move with them. Keep published
addresses used by eForms, APIs and outside systems, including historical names ending in `.jsp` or `.do`.
For example, Spring accepts `/library/eforms/signatureControl.jsp` for installed forms. The JSP itself stays under
`WEB-INF`. The [compatibility checks](architecture/mvc.md#preserve-the-contract-during-a-refactor) cover the
rendered page, saved data and client response separately.

Two special cases in the address list are worth noting.

| Address | Before | Now |
|---|---|---|
| `/administration/` | 404 | The administration page, as at `/administration` |
| `/Download`, `/report/reportDownload` | Listed in `web.xml`, but answered 404 because Struts came first | No longer listed, still 404. Without a session the login page comes, no longer a 401. `/servlet/OscarDownload` and `/servlet/BackupDownload` work as before |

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
| Dnew-td-1 | When a report was moved to another chart just after somebody had acknowledged it, the audit log named the patient of that chart | It names the patient whose report was reviewed |
| Dnew-td-2 | On the page of a document with several pages, Acknowledge did not work after a comment had been refused: it sent a comment, and the document stayed in the inbox | It acknowledges the document |
