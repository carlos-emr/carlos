# chart: chart notes, case management, encounter, measurements, flowsheets, consultations, ChartSpace

Form of `differences.md`. "Before" is the Struts version unless something else is said. The further entries `chart-2`, `chart-3`, … come with the code phase (`plans/chart.md`).

- chart-1 Issue search of the classic note editor (`CaseManagementEntry?method=issueAdd` and `method=submitChangeDiagnosis`, page `casemgmt/IssueSearch.jsp`; reviews 5087280504 and 5087721461, branch `issues`).
  - What was wrong: the page sent the places of the ticked rows (`newIssueCheckList[n].checked`), and the server applied them to the results of the last search, which all tabs of a chart window share. After a second search a tick
    on the first page chose another issue, for "add issue" and for "change diagnosis". Only the Spring version had this fault: in the Struts version a tick never arrived, and nothing was saved
    (`runs/on1`, `story-chart`, "issues by the search page": no changed row).
  - What is right now: each box sends the id of its issue (`issueId`), and the server looks the id up in the last results. An id that both lists hold means the same issue and is saved. If one ticked id is not in the
    last results (another search has replaced them, the note was opened again, or the request is made up), nothing changes, in the database or in the session: 409, and the search page says so and asks for another search. It stays
    open for the diagnosis that was to be changed. The old results are not drawn again.
  - Nothing ticked: 400 with the search page and its results, and a sentence. Before, the note editor came back without a word.
  - Change of a diagnosis: the page offers radio buttons (one choice), "add issue" keeps the check boxes. Several ids for one diagnosis are refused before anything is written: 400 with the search page and its results, and a sentence.
    Before, the first in the order of the search was taken without a word.
  - The ticks are no longer kept in the session (`CheckIssueBoxBean.checked` is gone), and the old field name is ignored. The autocomplete field (`makeIssue`) adds its issue as before, but no longer replaces the search results.
  - Code, name and role of a found issue are drawn as text.
  - The search field and the choices in its results had no labels. The search prompt now labels the field, and each issue description labels its own checkbox or radio button. Clicking the description selects the issue.
  - Tests: `IssueSearchSelectionUnitTest` (15 cases; with places sent as the old page did, the case of the first review saved issue 53 for 52 on the old code, and that of the second saved 52 of 52 and 53),
    `ChartIssueIdentityJspIntegrationTest` (the real pages in two tabs, and the two kinds of controls). All 15 and 8 of the 19 page cases failed on the old code. Three tests of `CaseManagementIssueWriteAuthorizationUnitTest` posted places or sparse lists and moved there or went.
  - Recordings: `tables/later/chart.tsv`. The story `chart.txt` posts places in lines 102 and 105 and has to send `issueId=13` and `issueId=16` as well.

- chart-f1 Firewall rules for the reason of a visit (`debian/assets/modsecurity`, rules 1143, 1071 and 1189; repaired in a commit of its own, "fix(waf): let the reason for a visit reach the chart", tested over the whole policy: 4580 of 4580 cases).
  - What was wrong, in the Struts version, in `develop`, `release/2026.08` and `release/2026.12` alike: the chart page asks for its notes by POST (`/CaseManagementEntry`, `method=edit`) and sends the parameters along with which it
    was opened, the reason of the visit too, because a new note begins with it. The rules let the reason pass on the three steps before (1140, 1143, 1144), but not on this one, and not on the way to ChartSpace (`/encounter/chartspace`).
  - Which reasons: with `;` or `&` before one of the everyday words that are also names of commands ("DM2; start insulin", "cough; more tests", "meds; date of last refill?", "rash & sort meds"), with `../`, or with a link to a numeric
    address at the beginning. "Rash & fever", brackets, quotes, `<`, `%` and a link in the middle were never refused. Of 42 reasons as people write them, 21 were refused.
  - What the user saw: the chart with its panels, and in place of the notes and of the box for a new note "The chart or panel could not be loaded. Existing content remains available. Retry loading it. 403". Trying again did not help.
    In ChartSpace the whole page was "403 Forbidden". Nothing was lost or stored wrongly. Only on servers with the packaged firewall, and only when the chart was opened from the appointment: the links elsewhere send a fixed text or none.
  - What is right now: the reason passes on both. As on the steps before, this holds for the field `reason` alone and not for the rules against script; other fields, other methods and `../` in the address are refused as before.
  - Tests: 39 new cases for the real engine in `scripts/waf/check-clinical-policy.py` (13 of them fail with the old rules), the tables in `ClinicalProseWafExclusionRegressionTest` and in `scripts/waf-exclusion-routes.test.js`.
    One old case had held the refusal (`setup-wrong-method-traversal`, POST) and asks with PUT now.
  - When `method=setUpMainEncounter` gets its own address, 1144 and 1071 name that one; 1189 stays as it is, because `method=edit` keeps the old address.
- chart-2 Immunization schedule, `/encounter/immunization/saveSchedule` and `/saveConfig`: both ask for `_prevention` w besides `_demographic` w. The page that leads there needed `_prevention` w already, so only a request made by hand is refused
  that was stored before. Test: none for the difference. Recordings: not seen.

## Found, not changed

Read in the source, not run, unless an entry says so.

- `issueSearch` without a note editor in the session fails (500; recorded in `desk-post`). With chart-1 the page can ask for a new search in this case: the search then gives the error page. Planned as a refusal with a reason in the split
  (`plans/chart.md`).
- The classic editor draws the box of a stored tick empty (`CaseManagementEntry.jsp:432`). The tick counts all the same (comment in the controller, "The legacy form has additive existing selections"), so an issue just added
  is saved with the note although its box looks empty. `develop` draws it (`CaseManagementEntry.jsp:619`).
- `develop` has rewritten `submitChangeDiagnosis` (`resolveTargetIssue`, `recodeIssue`) and still takes the first tick from the list in the session (`firstCheckedIssue(getNewIssueCheckList())`). At the next merge `tickedIssues`, the refusal of several ids and the radio buttons have to stay.
- `/casemgmt/ViewIssueSearch` by GET without a chart gives 500 (recorded, before and after).
- To repair in the code phase: `CaseManagementEntry?method=cancel` with an unreadable patient number deletes nothing, and the window closes as after a real cancel
  (review 5086852829, point 2; the same in the Struts version).

### Other places that take a place on the page for the thing

All ways of the chart where a page sends a list were read. None of them has the fault of chart-1:

- Issue rows of the classic editor and of the modern chart (`issueCheckList[n]`): `save` and `ajaxsave` compare `renderedIssueIdentity` with the list in the session and refuse a difference.
- `issueDelete`, `issueChange`, `changeDiagnosis`, `ajaxChangeDiagnosis`, `issueNoteSave`: ids of stored rows (`position` there is the place in the box on purpose).
- Notes and histories (`notes2print`, `issueIds`, `noteId`), filters (`checked_issues`), attached documents (`docNo`, `labNo`, `hrmNo`, `eFormNo`, `formNo`): ids. Group notes: only patients the page offered, otherwise 409.
- Immunization schedule (`tblSet` is a place, `scheduleVersion` refuses an older page with 409), measurements (`inputType-n` travels with its row), flowsheet editors (the numbers only join the fields of rows that are sent whole).

## Addresses that go

For good (rule 13). #7034 with its comments, the comments of #2250 and the list of #5700 were searched: none names one of these four.

| Address | What it did | Why it goes | Where its work is done |
|---|---|---|---|
| `/ArchiveView` (+ `method=cmm`) | set a flag in the session for a second list of patients in the appointment screen | function that is gone: CARLOS does not have the list, nobody asks for the address | nowhere; the two readers of the flag go with `admin` |

## Entries of the last part

Dnew-chart-49. The three history windows of the chart have addresses of their own (`/CaseManagementEntryNoteHistory`, `/CaseManagementEntryHistory`, `/CaseManagementEntryIssueHistory`) and answer GET only. A missing or unreadable number of the patient or of the note is a 400 also where it was a 403 before. A refusal and a failed log entry show the page for it instead of an empty window. The heading is in the language of the user instead of that of the server. A number of an issue that no longer exists is left out of the heading; it was a 500. `CaseManagementNoteHistoryAccessUnitTest`, `CaseManagementNoteHistoryAuditUnitTest`, `CaseManagementIssueHistoryAccessUnitTest`, `CaseManagementGroupNoteHistoryUnitTest`.

Dnew-chart-50. The print of selected notes and their preview in the note browser have addresses of their own (`/CaseManagementEntryPrint`, `/CaseManagementEntryDisplayNotes`). A refusal, a wrong number of a note and a date that cannot be read show the page for it; before, the browser got an empty answer or the page of the container. The PDF is sent only when it is complete: a failure in the middle is the error page and no longer a damaged file with the status 200. In the preview, the line of a locked note and an unknown date are in the language of the user. `ChartPrintReadAccessUnitTest`, `CaseManagementPrintVisibilityIntegrationTest`, `gap-clinical-print.test.js`, `echart-print-diagnostics.test.js`.

Dnew-chart-51. The note of a tickler is read at `/CaseManagementEntryTicklerNote`, by GET only, also from the Tickler Manager, which sent a POST. A refusal, an unknown tickler and an unreadable number show the page for it instead of a bare status; the window for the note shows the same message as before, because it reads only the status. `TicklerNoteControllerUnitTest`, `tickler-note-save.test.js`, `note-history-link.test.js`.

Dnew-chart-52. Every operation of the note editor has an address of its own: 24 of them, with the old form of each in the list of moved operations. `/CaseManagementEntry` alone opens the editor, so `method=edit` just goes away. All of these addresses refuse the parameter `method` with 400 before they store anything, because the answer to "Save" passes the fields of the form on to `/CaseManagementView`. The ones that store answer POST only. Two operations are gone: `method=issueNoteSaveJson`, which nothing in CARLOS sent, and `method=exit`, whose button is gone. `makeIssue`, `issueList`, `restore` and `cleanup` keep their work under the names `IssueAssign`, `IssueList`, `RestoreDraft` and `ReleaseEditor`. `ChartNoteAddressesUnitTest`, `MovedOperationsUnitTest`, `chart-note-addresses.test.js`.

Dnew-chart-53. (DEF-113) "New Note" of the classic chart was a link that removed the draft of an earlier note. It sends a POST, and a draft that waits opens first. A link with `note_edit=new` is a 405. "Show Resolved Issues" and "Hide Resolved Issues" of the classic editor lost what was typed; the text is kept as a draft first, and if that fails, the note stays open. `CaseManagementStaleDraftUnitTest`, `ChartNoteAddressesUnitTest`, `echart-autosave-status.test.js`.

Dnew-chart-54. The classic editor shows the marks of an issue (acute, certain, major, resolved) as choices, and saving the note forgot them. They are stored with the note, for the issues that the user may change and only if the page was made from the list that the session has. A mark that the user has not touched keeps what another user has stored meanwhile. `CaseManagementCompactSaveTransactionIntegrationTest`.

Dnew-chart-55. When a note was saved while another user changed the issues of the same patient, the save wrote the rows back as it had read them. It locks the rows in the order of their numbers, reads them and then writes. So the diagnosis, the marks and the deletion of the other user stay, and a replaced diagnosis does not take over the marks that were meant for the one before it. If two rows of the list had one diagnosis, a deleted issue is stored again only once and never on the row of the other one. `CaseManagementCompactSaveTransactionIntegrationTest`, `ChartIssueTwoEditorsIntegrationTest`. **Needs MariaDB with two connections**: H2 does not show what a read without the lock would return.

Dnew-chart-56. An issue that was assigned again opens a resolved one. A click on another mark before the note was saved resolved it again; the click stores its own mark only. `ChartIssueTwoEditorsIntegrationTest`.

Dnew-chart-57. (DEF-294) When the modern chart replaced a diagnosis, the ongoing concerns kept the name of the old one. They get the new name, as from the classic editor. `ChartIssueTwoEditorsIntegrationTest`, `CaseManagementIssueWriteAuthorizationUnitTest`.

Dnew-chart-58. (DEF-295) Assigning an issue whose number is unknown or unreadable, or without an open note, was a 500. It is a 400, and nothing is stored. The search for an issue and "add new issue" without an open note were a 500 as well. They are a 409: the search page says that the issues have changed, and "add new issue" gives the typed text back. `ChartIssueTwoEditorsIntegrationTest`, `IssueSearchSelectionUnitTest`.

Dnew-chart-59. When a note was opened, its issues were ticked by their code. If the patient had two diagnoses with one code from different systems, the wrong one could be ticked. They are ticked by the number of the diagnosis. `CaseManagementEntryRequestIsolationUnitTest`.

Dnew-chart-60. (DEF-114) "Cancel" of an editor that had no draft of its own could remove the draft of another editor of this patient, if the page did not name a draft. It removes only the draft that it names. `CaseManagementEntryRequestIsolationUnitTest`.

Dnew-chart-61. (DEF-120) The address of the bill after "Sign, Save & Bill" had `&amp;status=t` in it, so the billing page did not get the status. `CaseManagementNoteRevisionConflictUnitTest`.

Dnew-chart-62. An item of the summary boxes with an unreadable number of the note or position, or without the field that says whether its issues have changed, was a 500. It is a 400, and nothing is stored. `CaseManagementNoteRevisionConflictUnitTest`.

Dnew-chart-63. (DEF-137) The role of an issue was a text field, in both editors. What was typed there was never stored, and Enter in it pressed the first "Delete". It is text. `ChartIssueIdentityJspIntegrationTest`.

Dnew-chart-64. The consultation page gave Ocean's toolbar the address `/encounter/eRefer` in the attribute `data-erefer-endpoint`, and that address is gone (Dnew-chart-13). The attribute is gone as well. `OscarToolbar.js`, as Ocean served it on 31 December 2026, does not name it. The toolbar calls the function `eRefer` of the page. **Needs a referral with a real Ocean site.** `chartspace-ocean.test.js`.
