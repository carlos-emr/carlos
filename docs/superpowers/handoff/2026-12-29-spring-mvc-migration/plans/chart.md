# Module `chart`: plan for the split of its addresses

Chart notes, case management, encounter, measurements, flowsheets, consultations, ChartSpace. The table `chart-operations.tsv` has every old address and operation, the new address, HTTP methods, right, callers and a remark.
What is finished and what is half done stands in the notes of the branch `chart`; this file is the plan for the rest, and it also describes the parts that are done.
Short paths: `Entry` = `casemgmt/web/CaseManagementEntryController.java`, `View` = `casemgmt/web/CaseManagementViewController.java`, `script` = `src/main/webapp/js/newCaseManagementView.js.jsp`,
`CM/` = `jsp/casemgmt/`, `CR/` = `jsp/encounter/oscarConsultationRequest/`, `OM/` = `jsp/encounter/oscarMeasurements/`, `js/` = `src/main/webapp/js/`. **Line numbers are those of 29 December 2026 before the split began; search for the name when a line does not fit.** Everything here is
from reading unless it says "recorded".

## 1. Decisions
**General, for every module**
- Rights stay exactly as they are, also where they look uneven. A check for ONE patient, an empty answer or a bare status for a script stays in the handler (`@RequiresSignIn("checks _x for the patient")`).
- An old address without its default operation disappears; an address that nothing reaches but that still works stays and is listed; a pair `name`/`name2` of one handler keeps the plain name; two different pages under such names stay. Each address that goes gets its row in the
  list of addresses that go, and each operation that moves a row in `src/test/resources/mvc/moved-operations.tsv` (`x=(any)`: only has to be there; `x=(label)`: there and not empty; `x=`: there and empty; write `headerItems=(any)` and `ids=(any)`).
- A repair of about 20 lines on code that changes anyway is made, with a test that fails before it; everything else is "Found, not changed".
- What an installed eForm or an outside system asks for keeps its address. REST answers keep their text: `RecordUxService:230`, `DecisionSupportSummary:87` with `guidelineAction?method=list|detail`.
- A controller never calls another controller; what two need stands in a service or a small class. A handler reads like a recipe; the same block twice is one method; queries, rules and files belong to a service; divide above about 600 lines or 15 handlers; names in words of the
  domain, without digits, `Ect`, `Page`. No comment about Struts, the move or how it was before.
- Numbers in a form are `Integer` (the binder answers 400), forms are records with the field names of the page. JSON goes out through `JsonResponseWriter`, a PDF through `ReportPdfResponse`. Two writes that belong together stand in one `@Transactional` method of a service.
- Tests call the handler directly for the logic, and `PageServletFixture.with(rights, Type.class, () -> …)` for address, right and form. No new `PageRequests.answer`/`call`, `executeAction`, and no test of a refused HTTP method (`DeclaredMethods.refuse` goes from each file that is touched).

**For this module**
1. **`issueNoteSaveJson`** (Entry:1424-1610) goes with its tests, own line in the pull request: nothing sends it since `js/eyeform.js` went. It settles part (2) of finding 228 (`app-findings-log.md:541`). Three more places name it (search).
2. **Everything that stores a note changes in ONE commit** (addresses, pages, scripts, checks, firewall rules). `chain` and `ajax` only choose the page that answers: they stay values with a closed list, read by one private method. Two traps: after "Save" the answer is a forward to
   `/CaseManagementView` (Entry:259) that keeps the fields of the POST, so a forgotten hidden field `method` would answer 400 AFTER the note was stored; and the script takes a note for saved only when the answer comes from the address it asked (script:4483-4493,
   1979-1980). So the addresses that save refuse the old field themselves, before anything is stored (`params = "!method"`), and the two old addresses refuse every `method`, for every HTTP method. Tests: one for each form of the pages that no field `method` is left, one that the
   script's list of addresses and the handlers agree. `/CaseManagementEntryDiscardDraft` (POST) stores no note: do it first, as a small commit of its own with its names in the rules 1010 and 1099.
3. **The four links "Unlock" go** (`CM/CaseManagementView.jsp:478,569`, `CM/search.jsp:198,278`): they open a window that says 400.
4. `/ArchiveView` is gone (merged).
5. **`/encounter/SaveEncounter2` stays** (removing it is #5599, which has its own conditions; the release notes promise the answer 410, and `echart-two-patient-isolation-playwright-checks.js` asks for it). One POST handler with the rights of today, `btnPressed` a value (only `Exit` is
   not refused); the code behind the 410, its seven fragments and the pages stay.
6. **The classic chart stays** (`encounterLayout.jsp`, `CaseManagementView.jsp`, `CaseManagementEntry.jsp`, `IssueSearch.jsp`, `search.jsp`, tabs), listed for #7034 and #5599. No link leads to it: `jsp/encounter/Index2.jsp:140` turns every session to the new layout. Repair where
   it loses what somebody typed (7, and `note_edit=new` and `cancel` in section 6). ChartSpace and the older chart stay side by side and are never merged.
7. **The classic editor loses the status of issues:** `CM/CaseManagementEntry.jsp:441-468` offers acute, certain, major and resolved, the save writes the stored values back (Entry:2431-2436). Repair, test first: only rows the user may change, matched by
   `renderedIssueIdentity` as the ticks are, never by position alone. `role` is stored nowhere: found, not changed.
8. **Dividing the two large classes: yes**, after everything else, one commit for each group, code unchanged (marks such as `@SuppressFBWarnings` move with it), names as in section 2.
9. `issueSearch` without an open editor answers a refusal (409 with the search page, as `issueAdd`) instead of a 500; test first.
10. Branches that go with their tests: `PEAttach` (a note copied into another chart; popup gone since #7238, a review in #5599 had called it supported), `demographicSearch` and `splitchart` of IncomingEncounter; `viewNotes`, `save`, `saveAndExit` of View; `json=true` of the panels
    and of `listNotes`; section "cme" of `CustomInterfaceTag`.
11. The links of `EctDisplayContactsController:104,105,188,197` follow the new contact addresses (`/demographic/Contact`, `…ContactEditHealthCareTeam`, `…ContactEditProfessional`) when these are in; they were still being written.
12. Joined controllers of this module: `ConsultationInstitutionController` (draft exists), `MeasurementGroupController` (`EctSetupGroupList` list, `EctSetupStyleSheetList` showNewGroup, `EctSetupAddMeasurementGroup` showTypes, `EctSetupEditMeasurementGroup` showEditForm,
    `EctDefineNewMeasurementGroup` define, `EctAddMeasurementGroup` addTypes, `EctEditMeasurementGroup` edit, `EctSelectMeasurementGroup` choose, `EctMeasurementGroupDecisionSupport` saveDecisionSupport), `ImmunizationScheduleController` (`EctImmLoadSchedule` show,
    `EctImmLoadConfig` showSetChoice, `EctImmSaveConfig` addSets, `EctImmInitSchedule` goes: alias, `EctImmSaveSchedule` save, `EctImmDeleteImmSchedule` delete and restore), `ImmunizationSetController` (`EctImmInitConfig` list, `EctImmImmunizationSetDisplay` show,
    `EctImmCreateImmunizationSetInit` showNewSet, `EctImmCreateImmunizationSetConfig` create, `EctImmInitConfigDeleteImmuSet` delete). `MeasurementTypeController`, `MeasurementStyleSheetController`, `ConsultationServiceController`, `ConsultationController` are joined with the standard classes, outside this plan.
13. Out of their controllers: `CaseManagementView.resolveLiveRoleCsv` (the note search of ChartSpace uses it), `EctIncomingEncounter.setEncounterAttributes`, `EctDisplayForm.edited`.

## 2. The operation classes
**`CaseManagementEntryController`** (5,436 lines, 33 values). `execute()` :268-297 and `dispatchRequest()` :480-552 compare exactly, also a request attribute `method` that nobody sets; anything else opens the editor.
- Before the operation, in this order: `releaseNoteLock` wants POST; lock operations `requireNoteLockAccess()`; no sign-in; `_demographic r`; five note operations `requireNoteWriteAccess()` (405, 400, 403 without a page); six issue operations `requireIssueWriteAccess()`
  (403 page); then `restoreFromSession()` :4985 (patient or 400, empty note, the two lists of issues). Afterwards: `_demographic:r` declared on the class, then each handler calls the steps of its group. Refusals without a page stay: script and beacon read only the
  status. `tickedIssues()` belongs to `issueAdd` and `submitChangeDiagnosis` (repair of the issue search, merged); the line numbers here are those before it.
- `edit` :606 (389 lines) has three uses that stay one handler: classic page (`view`), notes part of the chart (`chain=list`), issue fields (`ajax=true`). By GET it takes no lock on a stored note.

| Class afterwards | Operations | Private methods only this group uses | Session values it needs |
|---|---|---|---|
| `CaseManagementEntry`, about 2,000 lines | setUpMainEncounter 574, edit 606, restore 4100, cleanup 4124, cancel 3208, autosave 4077, save 2545, ajaxsave 2686, saveAndExit 3039, issueDelete 3685 | page of the editor 1024-1226, 1381-1419, 2057-2118, 4400-4464; `noteSave` 2127-2404 with 2423-2543, 2887-2907, 4848-4911; leaving 3080-3206, 4130-4155 | session form: made by edit and restore, changed by the saves; lock, drafts, filter values |
| `ChartNoteLockController` | isNoteEdited 1239, updateNoteLock 1274, renewNoteLock 1357, releaseNoteLock 2956 | 351-373 | the cached lock; of the form only its key |
| `ChartIssueController` | issueList 3280, addNewIssue 3257, issueSearch 3303, makeIssue 3363, issueAdd 3407, changeDiagnosis 3549, submitChangeDiagnosis 3565, ajaxChangeDiagnosis 3632, issueChange 3802 | 471-478, 3398-3403, 3621-3628, 3863, 4913-4917, 4940-4951 | session form, all but issueList |
| `CppItemController` | issueNoteSave 1625 (388 lines) | 221-232, 2015-2038, 4485-4487, 4504-4549 | session form, `CPPIssues`, cached lock |
| `ChartNoteHistoryController` | notehistory 3867, issuehistory 3994, history 4046 | 3874-3992 | none |
| `ChartNotePrintController` | print 4225, displayNotes 4167 | 4173-4221, 4320-4370 | none |
| `TicklerNoteController` | ticklerSaveNote 4597, ticklerGetNote 4715 | 4576-4594, 4621-4711, 4758-4782 | none |

- Steps of several groups move first, unchanged: `ChartNoteAccessValidator` (write 300-334, lock 337-348, reading 997-1017), `ChartIssueAccessValidator` (376-455), `NoteTimesParser` (2590-2597, 2613-2681); into the existing `EncounterDraftService`: hasNoteLock 2920,
  compactNoteReference 2875, removeCachedNoteLockIfCurrent 2865, refreshAfterRelease 2995 with its static lock, newestHeldNoteLock 3029. Small ones on both sides: prepareCaseIssue 4920, resolveReporterProgramTeamId 1138, resolveNoteAppointmentNo 2041,
  parseExistingNoteId 4559, getDemographicNo 4786, name/age/birth date 4803-4825.
- `issueDelete` is the bridge: it needs `noteSave` and the issue checks, so it stays with the saves. `saveAndExit` releases the lock with the same code as `releaseNoteLock`.
- The session form (`CaseManagementEntryFormBean`, key `ChartProgramContext.formKey`) is shared with `GroupNoteSelectController`. The fields `caseNote`, `issueCheckList`, `newIssueCheckList` become one object for each request that the steps hand on: `noteSave` puts the
  stored note there (:2390), `leaveSavedChart` takes the diagnoses of the bill from it.
- Locks stay exactly as `docs/chart-note-locks.md` says. The renewal keeps `autoRefresh=true` in its address (script:5357), otherwise an open chart never times out (`UserActivityFilter:266`).
- Unused, go: `exit` :3252, getRefNo, getCPPIssues, haveIssue, inCheckList, removeSignature, setCPPMedicalHistory, getIssueIds, getDemoSex, getTrimmedNoteText (4157-4983, 5357) and 18 of 29 bound fields.

**`CaseManagementViewController`** (2,356 lines, 15 values). `execute()` :199-243 sets three values for every operation; only the chart page needs them (`CM/navigation.jsp:395,418`). Every operation checks the right for the patient itself.

| Class afterwards | Operations | Private methods only this group uses | Session values it needs |
|---|---|---|---|
| `CaseManagementView` | view 359, patientCPPSave 279, patientCppPrintPreview 314, search 1539, addToDx 1685 | 558-700, 821-846, 852-905, 971-1009, 1577-1664, 2301-2308 | layout (`newCaseManagement`), `userrole`, filter values once |
| `ChartNotesPageController` | viewNotesOpt 1910, viewNote 1023 | 1089-1094, 1106-1124, 1514-1537, 2008-2034 | filter values of the open chart |
| `CppBoxController` | listNotes 1141, listNotesBatch 1288 | 1471-1512 and `CppBatchPanelSupport` | none |

- Shared by the first two: hasRole 948/1641, groupNoteOwnerLocation 962, isGroupNotesEnabled 1096, mayReadGroupNote 1130 → `ChartNoteAccessValidator`. Shared by all: patient or 400 (2331-2343), user 2345.
- `patientCPPSave` binds `cpp.…` to the entity: a form with the ten texts of `CM/client_history.jsp` and `CM/reminders.jsp`, flat names. `listNotes` answers a script by an include instead of a forward (Tomcat cuts at 8 KB): stays.
- With `viewNotes` go 707-815, 867-873, 907-946 and `BillingONCHeader1Dao`. Unused copies of the methods of `CaseManagementViewAction` go: getNoteColour to getNoteExt 1724-1908, getCPPIssues 1669, hasPrivilege 1719, `imageFile`.
- The static block :169-178 registers three history codes in `CppUtils`: it moves there, otherwise the codes are missing until somebody opens a chart.

**The other classes**
- `EctConsultationFormRequestController` (2,017): the text of the button (`submission`) chooses, all in `execute()` :664-1071. Eight addresses: create and update, each alone, with print preview or with fax, and the preview. One private `create(…)` and `update(…)` with
  the follow-up as argument; :454-643 (what is stored) goes into a service; the preview (:1121-1354) becomes `ConsultationPrintPreviewController`. The fax right is asked before anything is stored; both guards (409) stay.
- `FlowsheetController` (1,478): 22 handlers in one class, POST only for `MUTATING_METHODS`. The block that writes the XML stands there seven times (:379-402 and the like) → one private method. `formatter` :129 is not safe for two users.
- `EctIncomingEncounterController` (732): one operation remains. The call of `setEncounterAttributes` (:354) goes: at every opening of a chart it loads allergies and prescriptions for values that `jsp/encounter/Index2.jsp` (checks, audits, redirects) does not read, and
  it asks no right that :189 and :200 have not asked. The method :514-613 moves unchanged into `EctSaveEncounterController` (:401, then its only caller; comments `Index2.jsp:36`, `EncounterIncludeFragmentsJspIntegrationTest:58,276`). `usableProgramId` :668,
  `getIssueIdSet` :684 and five collaborators (:131-135) have no caller: go.
- `MeasurementGraphController`: three pictures; with the four dead kinds go three private methods and `MeasurementsExtDao`. `MeasurementDataController`: two operations remain; only a test calls `getMeasurementsGroupByDate`; the recorded 500s are the default, which goes.
- `EctMeasurementsController` (451): one POST handler after `Measurements2` has gone (section 5); `ajax=true` chooses JSON or the page and stays a value.
- **All others:** one handler for each row of the table, common steps in one private method (`ChartSpaceLayoutController`: one each for provider and clinic). The add forms of the consultation directory post a correction to `Update…`.
- **23 panel addresses `/encounter/display…`** (`EctDisplayController`, 683 lines, base class with the hooks `getInfo`, `getCmd`, `isLeftOutWhenUnused`): one object for each request (request, response, user, role names; today fields :101-103) is handed to the hooks.

Order: helper classes that others use (section 4) → measurements and flowsheets → consultation directory → consultations → ChartSpace → panels → View → Entry, saves last → the division.

## 3. Pages and scripts that build an address or a parameter from parts
| Where | What | Afterwards |
|---|---|---|
| script:4190-4212, 3868, 4002, 4746, 5151, 5819 | set `form.method.value`; without the hidden field this is ignored silently, because `form.method` is then the word "post" | one list of whole addresses at the top of the script; `form.action` is set from it; all places in one step |
| script:4702-4800, 4433, 4686; `CM/noteIssueList.jsp:300,384`; `data-issue-method` | the operation is an argument that is also compared | the word stays a key of that list |
| script:484-5361 | 14 texts `"method=…"` in the body or the query, `/CaseManagementView?hc=…&method=listNotes` (913-948, 1557-1561) | whole addresses |
| View:1208, 1336 → `CM/viewNotes.jsp:112,209,218` → `CM/newEncounterLayout.jsp:412` (`reloadUrl`) → Entry:2011 → script:1980 | the address of a history box travels through the page and comes back in the redirect after the save | all five in one step; `reloadUrl` carries only the query |
| `CppBatchPanelSupport.java:117`, `CustomInterfaceTag.java:172`, `EctDisplayIssuesController.java:76`, `EctDisplayResolvedIssuesController.java:72` | address or script text made in Java | whole addresses |
| `CM/newEncounterLayout.jsp:225-229`, `js/encounterLayout.js:83-91` | the parameters of the chart window are sent again with `method=edit` | without it |
| `js/chartspace/chartspace-notes.js:49` | recognises the pages of the chart by the end of the address | also the new names (`CaseManagementEntry[A-Za-z]*$`) |
| `CM/noteBrowser.jsp:178-183,342,503` | `?method=` + operation | two whole addresses |
| `CR/ConsultationFormRequest.jsp:1237,1295,1396-1410` | operation = first part of the id of the button | whole address in a data attribute |
| `CR/ConsultationFormRequest.jsp:1893-1983`, 2447-2451, 2654, 2923-2950 | seven buttons call `checkForm('Submit And Fax', …)`, which tests the text with `/^(Submit\|Update)/` | each button gives kind of save and address; `form.action` |
| `jsp/form/formBCAR2020Attachments.jsp:125-130,170-207,405-461`, `js/formBCAR2020Record.js:307-309` | the same with `\|` in the id | data attributes |
| `js/custom/ocean/global.js:173-206`, `conreq.js:105,155,202` | `methodName` | two addresses; the unused `data-erefer-endpoint` (:235) goes |
| `js/chartspace/chartspace-editor.js:74,195-208,1496`, `chartspace-block-fetch.js:53,173,186-188` | method and scope in the body, `?list=`, `ids`, `headerItems` | six, two, two addresses |
| `jsp/encounter/immunization/Schedule.jsp:310,313,464-486`, `jsp/encounter/decisionSupport/guidelineList.jsp:127-128` | `submitScheduleMutation(method, index)`, `c:param` | whole addresses |
| `OM/` SelectMeasurementGroup, EditMeasurementGroup, AddMeasurementGroup, AddMeasurementData.jsp:433,437; `CR/config/` AddSpecialist, AddInstitution, AddDepartment | `set(target)`, `saveAction`, `whichType` | `formaction`, or the address of the form |
| `js/measurementMapPopup.js:36-53`, `OM/remapMeasurementMap.jsp:70`, `ScheduleConfig.jsp:162` | addresses without directory: a search does not find the callers | full addresses |

- **Browser checks:** 123 files in `scripts/` name `/CaseManagementEntry` or `/CaseManagementView`, many with `endsWith`; those that intercept with a `*` behind the name go on matching, but look for `method` inside. Thirteen files name `/encounter/RequestConsultation`:
  two post to it (consultation-signature:288, consultation-signature-submit:213), nine compare it, two name it in a comment. **One of them stays green when it is forgotten:** `consultation-appointment-clear-will-book-playwright-checks.js:115` proves that nothing was
  posted to the old address. `patient-photo-upload-playwright-checks.js:352,374` intercept `/ClientImage`, its `postedPatient` :64 finds the two forms of `CM/uploadimage.jsp:152-154,173-175` by the hidden `method`; `chartspace-ocean.test.js:298,424` name
  `/encounter/eRefer`. Scripts with an integrity value: `js/chartNotes.js`, `encounterLayout.js`, `measurementMapPopup.js`, all of `js/chartspace/` (the editor in `data-editor-integrity`, `chartSpace.jsp:568`); `chart-script-integrity.js --write` knows them all.
- **Pages of other modules that I change** (only my addresses): `jsp/fax/CoverPage.jsp` (`documents` changes it first and leaves the two consultation lines to me), `jsp/launch/econsultResume.jsp` with `econsult-resume.js:141-152` (`integration`), `ticklerMain.jsp`,
  `ticklerDemoMain.jsp`, `js/ticklerNoteDialog.js`, `rx-timeline-graphs.jspf` (`rx`), `demographicMeasurementModal.jsp`, `labValuesGraph.jsp`, `prevention/index.jsp`, `GenerateLetters.jsp`. **Lines of mine that others change:** `documents`: `DocumentBlockLoader:127`,
  `EconsultBlockLoader:54`, `EctDisplayDocsController:181`, `EctDisplayEconsultController:127`, `CM/noteBrowser.jsp:302`, `CR/ConsultationFormRequest.jsp:2742,2753,4029`, `CM/ChartNotesAjax.jsp:648`; `bc-commn`: `CR/ConsultationFormRequest.jsp:3152,3911`,
  `HealthCareTeamBlockLoader:139,146` and, in its table but not in its plan, `EctDisplayEpisodeController:73,74,96` and `EctDisplayPregnancyController:72,79,101` (put together from `root`: `links.py` misses them). Its form classes get flat names: then `episode.id`
  (Episode:96) and `pcontact.id` (`EctDisplayContactsController:197`, `HealthCareTeamBlockLoader:146`) change in these links too.
- **`links.py`** (dry run with this table): 104 plain links in 45 files, 71 operations without one (the table above). It does not know `kept`: with `-w` it also rewrites the REST answers `RecordUxService:230` and `DecisionSupportSummary:87`, which keep the old form →
  put back. Behind View:1208,1336, `CR/ConsultationFormRequest.jsp:1009` and `RecordBlockLoadersUnitTest:454` the next `&` becomes `?`.
- **Values that only name the default** (`edit`, `view`, `setViewType`, `setPrescriptViewType`, `setHideActiveIssues`, `Configure`, `delete`, `whichType=1`) answer 400 afterwards, and no test finds a forgotten one, because `MovedOperationsUnitTest` knows only operations
  that moved: search both chart addresses for `method`, also in `scripts/` (nine files) and `docs/`.
- **Firewall** (`REQUEST-900-…BEFORE-CRS.conf`). **Rule 1010 (:160, its comment :81-158) lets the text of a note through** (POST; `value`, `caseNote_note`, `note`, `noteTxt`, six boxes of the history items, `reloadUrl`). Without the new names a note with a pasted link
  answers 403 on a packaged server and is not stored; without the firewall no browser check shows it. It gets the 14 addresses of `/CaseManagementEntry` marked `same`, and so does 1099 (:1282; names eight of my addresses). 1144 (:2363; its two links on `ARGS:method` go)
  and 1071 (:3080) are for GET and name `CaseManagementEntrySetUpMainEncounter` INSTEAD of the old address. 1100 (:1348): the seven consultation addresses; 1101-1103 (:1396-1426): `Update…`; 1116 (:1700): `MeasurementDataSave`; 1161 (:2716): the two fax addresses; 1072
  (:3111) names only the plain `Measurements` and then holds for the flowsheet window too (comment `RESPONSE-999-…:42`). Unchanged: 1096, 1097, 1140.
- **They stand also in** `ClinicalProseWafExclusionRegressionTest:76,147-152,171,218,242,276,527` (1099 equals the other rules), `CaseManagementCppSaveRegressionTest:141` (the text of 1010),
  `scripts/waf/check-clinical-policy.py:77,79,803,809,909-983,1085,1152,1176,1534`, `lib/waf-corpus-rows.js:162`. No nginx rule names an operation; the only filter that does is `HttpMethodGuardFilter` (section 4).
- **Two tests contradict each other:** `same` in `MovedOperationsUnitTest` wants a rule that still names the OLD address; `scripts/waf-exclusion-routes.test.js` refuses a rule for an address that is gone. 48 rows of six tables, ten of
  mine (RequestConsultation, MeasurementData, ConsultationFormFax). Decided: for an address that is gone the first test asks only that a rule names the new one.

## 4. What the programs cannot do here
- **Uploads → `MultipartFile`:** `ClientImageController:77-80` ( the text field `clientImageFileName` goes), `ChartSpacePhotoController:90` (its session key :80 stays), `EctAddMeasurementStyleSheetController:204,206`.
- **Note editor:** 29 bound fields (Entry:5019-5084, 5297), of which 11 are read: `caseNote_note`, `caseNote.encounter_type`, `observation_date`, `noteId`, `searString`, `demographicNo`, `appointmentNo`, `appointmentDate`, `start_time`, `billRegion`, `apptProvider`.
  `setCaseNote_note` (:5263) writes into `caseNote`, which exists only when a `caseNote.…` field was posted; without one the text is lost with a WARN line. Both editors send `caseNote.program_no` (`CM/ChartNotes.jsp:549`, `CM/CaseManagementEntry.jsp:352`), and
  `js/chartNotes.js:85` reads it from the form, so it stays on the page. In the form class `caseNote_note` is a field of its own, with a test that posts it alone. Raw reads stay: `issueCheckList[n].checked` :2486, `issue_id` :1791 (the search page sends `issueId` since the repair of the issue search: an argument),
  `renderedIssueIdentity` :2440.
- **Other counted names stay raw reads:** `inputValue-N` … (`EctMeasurements`); `headingNDn`, `immunizationNDn`, `yearAgeNDn` (`EctImmCreateImmunizationSetConfig`). **Form classes** exist, except for Entry and View (24 fields). **Entities:** `cpp.…` (section
  2); `ectWin.…` (View:2056-2058), filled by `CM/ChartNotes.jsp:236-237` and script:2185-2259, is read by nobody and goes.
- **Base classes with hooks:** `EctDisplayController` (section 2; includes its page for scripts because Tomcat cuts a forward at 8 KB; some sub-classes change `cmd` and `menuId` for each request). `AbstractNoteBrowserDocumentMutationController` (request state :53,54,
  eight hooks, three sub-classes) → one controller with three POST handlers.
- **Controllers that other code uses by name** → first a small class of its own, code unchanged:

| Method of the controller | Used by |
|---|---|
| `View.canReadIssueCode` → `casemgmt.service.ChartIssueAccess` exists (:58) | `ConsultationClinicalDataController:103`, `EChartPrintController:224,284`, `ChartSpaceRoleChecks:92` |
| `EctDisplayController` canReadModuleObject; validHeadingColour | `ChartSpaceRoleChecks:86`; `LeftNavBarDisplay.jsp:319` |
| `EctDisplayEconsultController` canReadReports, newestFirst, reportTitle, reportDate, listsReports; `EctDisplayDocsController` sortByDate, observationDate | `EconsultBlockLoader:46-53`, `DocumentBlockLoader:96,97,103`, `EctDisplayDocsController:85`, `PhotoWidgetType:137` |
| `EctDisplayPreventionController` hasUncertainTiming, newestPrevention, preventionDate, parseHiddenPreventionNames | `PreventionBlockLoader:137,145,146,242` |
| `EctDisplayRxController` stablePartitionActiveFirst, preferenceDates; `EctDisplayConsultController.buildReferralLabel`; `EctDisplayFormController.edited`; `EctDisplayHRMController.earlierVersionsParameter`; `EctDisplayEFormController.filterRoles` | `MedicationBlockLoader:111,151`; `ConsultationBlockLoader:112`; `FormExistsController:90`; `HrmBlockLoader:112`; `EFormBlockLoader:135` |
| `EctDisplayLabController.ServiceDateLoader` and its copy in `EctDisplayLabAction2` → one class, the rest of the old class goes | `LabBlockLoader:187`; `jsp/lab/DemographicLab.jsp:39,360` (page of `documents`); comment `LabServiceDateCache:37` |
| `View.resolveLiveRoleCsv`; `CaseManagementViewAction.getCppAdditionalData`; `GroupNoteSelectController.Member`; `FlowsheetController.MUTATING_METHODS` (goes with the operations) | `ChartSpaceNoteSearchController:102`; `CppNoteBlockLoader:171`; `CM/groupNoteSelect.jsp:31`; `HttpMethodGuardFilter:256` |

- **Undeclared answers** (`ReturnedOutcomesUnitTest:44,63,64,104`): `CreateInitImmunization` `input` (done); `NewMeasurementMap` `continue` (`EctAddMeasurementMapController:93-99,124`) and `RemoveMeasurementMap`
  `failedcheck` (`EctRemoveMeasurementMapController:81-87,156`): solved by the split; `chain` of Entry → closed list.
- **State one object must not have:** `FlowsheetController:129` (`SimpleDateFormat`), `ChartSpaceBlockController:84,86`, `GroupNoteSelectController:66-70`, `EctConAddSpecialistController:287-288`, `EctConShowAllServicesController:116-118`, Entry:4784, 5027-5029,
  5079-5082, `measurementsData` with its `@PageAttribute` getter in `EctSetupHistoryIndexController` and `EctSetupDisplayHistoryController`. `ConsultationLookupController:87` `objectMapper` → static final.
- **Checks that stay in the handler :** the 23 panels (`EctDisplayController:376-382`: an EMPTY answer 200 when the right of the box is missing, after `_eChart:r` for the patient); bare 403 in `OceanEReferralAttachmentController:222,298,441` and
  `EConsultController:149,216`; 401 in `ChartSpaceNoteSearchController:99` and `ConsultantSearchController:93`; `ViewChartSpaceController:114,122`; View `listNotes` :1169,1192 and batch :1366,1393,1433; `EctMeasurementsController:232`; the write access of Entry.
- **GET or POST, second look.** Asked by POST alone, so `@PostMapping`: `…ClientHistoryPrintPreview`, `…Search`, `…ViewNote`, `…ListNotesBatch`, `…NotesPage`, `MeasurementDataByType`, the five `consultationClinicalData…`, the three
  `SelectMeasurementGroup…`, `showAllSets`. Two checks ask by GET and change with them (`chart-session-state-two-window-isolation-playwright-checks.js:292-317`, `lib/print-program-visibility-checks.js:367`);
  what the recorded requests of the comparison with the old version ask by GET is a deliberate difference there. Both stay: the two chart addresses, `…Print` (editor, note browser), `…ListNotes` (target of the redirect Entry:2011), `InsertTemplate` (caller unknown).
- **Rights** (the table has them for each address): all of View, the panels, the ChartSpace page with its blocks, photo and note search, chart print, group notes, note browser, the measurement history pages and FormExists ask only for the patient → sign-in declared,
  check in the handler. The texts "Access Denied!" of six classes of the measurement administration disappear with the declaration.
- **Nine values kept in the session** by 13 classes of the measurement administration (eight `EctSetup…`, EctAddMeasurementGroup, EctAddMeasuringInstruction, EctDefineNewMeasurementGroup, EctEditMeasurementStyle, EctSelectMeasurementGroup): only the page drawn next
  reads them (the `View…` addresses of these pages go with `bc-commn`) → model, and their `nosemgrep` marks go. Three answers live on what an earlier request left there and must load it themselves: EctAddMeasurementType (`validations`), EctAddMeasuringInstruction after
  a refusal (`typeDisplayNames`, `validations`), EctEditMeasurementGroup (`groupName`, which its form posts; today a second window with another group changes the group of the first). Six pages and four tests read `groupName` there.
- **Tests that look at the construction:** `ViewChartSpaceControllerIntegrationTest:87-141`, `JsonResponseHeaderRegressionTest:82-122`, `FormSubmissionGuardWiringRegressionTest:100`, `DocumentAttachmentManagerImplLabsNotIncludedUnitTest:175`,
  `MutatorActionGetRejectionContractUnitTest:147,1250`, `HttpMethodGuardFilterUnitTest:1240-1300,1375,1384,1632,1647-1672`, `ControllerStateUnitTest`. **Tests that read a source as text** and look in the wrong file after a division:
  `CaseManagementCppSaveRegressionTest:287,323`, `ProseSinkEncodingRegressionTest:61`, `AppointmentArchiveBeforeStatusWriteRegressionTest:81` (Entry), `ChartSessionCarrierSourceUnitTest:186` (View), `RenameSideEffectsRegressionTest:84`,
  `EctDisplayStoredTitleEncodingUnitTest:545-565`. **Private methods called by name:** bindNoteAppointment, prepareBillingUrl, hasNoteLock, addGroupNotes, isGroupNotesEnabled, viewCurrentIssuesTab_…, collectionDay, generatePDFResponse.
- **Reviewed for CDS:** `docs/cds-spec-review.json:4547` holds the checksum of `EctDisplayRxController` and names it as reader of four medication groups (:3127,3377,3566,3650). The class that gets `preferenceDates` becomes a reader there too, with a review note (as
  `SetupFormPageService`, :4416); then the checksums. **Exact counts** of 103 of my pages stand in `jsp-raw-scriptlet-baseline.txt`: write it again.
- **Other places that name addresses of this module:** `HttpMethodGuardFilter:128-129,141-143,150,185-186,244-246,256,300,306` (none of my new GET addresses begins with one of its words, compared by a script), `ResponseDefaultsFilter:382` (`/encounter/chartspace` exact; test
  :426-430), `LegacyPageRedirectFilter:53-54`, `web.xml:736,850,905`, `login/Startup.java:205`, `.github/spotbugs/spotbugs-exclude.xml:699,1010`, `docs/spring-mvc-migration.md:157`, `scripts/fixtures/server-log-signatures-2026.08.txt:26`,
  `scripts/lib/mutation-families.js:483,827,895`; coverage floors `scripts/coverage/floors/src/main/java/…/<Class>.java.json` (divided and new classes need records, `docs/testing/coverage-floor-policy.md`).

## 5. Duplicate addresses, and addresses nothing reaches
**Addresses that go for good** . #7034 with its comments, 31 comments of #2250 and the list of #5700 were searched: none names one of these four.

| Address | What it did | Why it goes | Where its work is done |
|---|---|---|---|
| `/encounter/immunization/initSchedule` | the immunization schedule of a patient | alias: same code, right and page; asked by `jsp/prevention/index.jsp:819`, `CM/navigation.jsp:325,331` | `/encounter/immunization/loadSchedule` |
| `/encounter/oscarMeasurements/DeleteData2` | deletes readings | second name of the same code, nine callers change. Today the plain name only forwards to an empty `SetupDisplayHistory`, and nobody asks it | `/encounter/oscarMeasurements/DeleteData` |
| `/encounter/Measurements2` | stores readings | second name, only the answer page differed (below) | `/encounter/Measurements` |
| `/ArchiveView` (+ `method=cmm`) | a flag for a list that CARLOS does not have | function that is gone (decision 4) | nowhere |

- **Fourteen more are only divided** (`gone.json`; new addresses in the table). #7034 names one of them, `/admin/Flowsheet` (item 399; a comment wants the older editor kept): every operation its pages send stays, only `getTemplateNames` (:1371) goes: nobody sends it.
- **`/encounter/Measurements` goes on showing** `ProcessMeasurementsSubmission.jsp` (closes itself, or shows the errors with "Back"), not `close.jsp` of `Measurements2` (:146-153), which reloads the window behind it, perhaps the chart with a note being typed;
  `close.jsp` stays for `DeleteData`. Both windows post by script with `?ajax=true` and read JSON (`OM/Measurements.jsp:190`, `OM/AddMeasurementData.jsp:208`), the flowsheet window reloads its opener itself (:224). Only Enter in the date field of a reading with a list
  of values sends the form without the script (from reading): the form (:487) gets `onsubmit="return doSubmit()"` when it saves.
- **Nothing reaches it, stays :** `/oscarMeasurement/AddShortMeasurement` (#7034 item 437); `/OscarChartPrint` (#5332; `docs/pdf-font-policy.md:174`); `/encounter/oscarConsultationRequest/printPdf2` (OSCAR's `web/consults/consultRequestController.js:308` opened
  it); `/casemgmt/ExtPrintRegistry` (only `addPrintOption`, `js/encounterLayout.js:241-247`, which no page calls); `/admin/FlowsheetReload` (only `scripts/gap-provider-flowsheet-upload-playwright-checks.js:22,76`); `/encounter/SaveEncounter2` (decision 5); the older
  flowsheet editor (item 399); the classic chart (decision 6) with ten new addresses: `/CaseManagementEntry` + AddNewIssue, IssueSearch, IssueAdd, ChangeDiagnosis, ChangeDiagnosisSave, History, `/CaseManagementView` + ClientHistorySave, ClientHistoryPrintPreview,
  Search, AddToDiseaseRegistry.

## 6. Defects
For each one: a test that shows it, the repair, a line in the list of differences. Class names here without `Ect…` and `Controller`. The parts of the measurements, the flowsheets and the specialists of the directory are done on the branch.

**500 today; right is 400 (unreadable or missing), 403 (no right), 404 (unknown) or 409** (recorded, except `*` = only read)
- Entry: editor without a patient (:649 parses before :671 answers `CM/noDemo.jsp`) → 400 with that page; `addNewIssue` :3267, `issueSearch` :3349, `makeIssue` :3374-3375 without the session form or an issue → 400 (`issueAdd`: done, 409 with the search page); `issueDelete` :3770 of an issue that
  a stored note uses (foreign key 1451) → 409 before anything is stored.
- View: `search` :1556-1565 with only the patient; notes page without `offset` (`CM/ChartNotesAjax.jsp:210`) → 400. Chart page of the new layout for a user without `_demographic` (`CM/newEncounterHeader.jsp:100` throws inside the page) → 403 before the page.
  `CaseManagementManagerImpl:393,442` throw a plain RuntimeException for the same user (issue notes of ConsultationClinicalData) → SecurityException.
- IncomingEncounter :263,275,289,300 → 400; `/encounter/chartspace` with the patient twice → 400; guideline `detail`: :141 unreadable, :144,152 unknown, and :136-138 answers a missing one with 200 and a bare English text.
- Consultation directory: EditDepartments :97,100, EditInstitutions :109-118, EditSpecialists :115-124, DeleteServices :87, DisplayInstitution :84, DisplayService :89, AddSpecialist :131*, 276-277*, AddDepartment :89*, AddInstitution :91*; a text that is too long (1406)
  in AddService :121-128 → message.
- Flowsheet with an unknown flowsheet or item: getFlowsheet :1274-1279, addMeasurement :485-488, addPrevention :504-506, getFlowsheetItem :1244-1248 with findItem :1361-1368, getWarnings :759-761*, getTargets :997-999*. getMeasurementTypes :558-560: one missing
  validation row breaks the list; so does, in `list` :1442-1449* and getFlowsheet :1279*, an author, provider or patient that is gone (`FlowSheetCustomController:836` stores no author) → empty.
- EditMeasurementStyle :113, DeleteMeasurementTypes :99; ImmunizationSetDisplay :74 with its page :132-137 (no or unknown set → 404); CreateImmunizationSetConfig :142,165* (gap in the numbers; text too long). Solved by the split: NewMeasurementMap without values,
  RemoveMeasurementMap with all four values, MeasurementData without an action, RequestConsultation without `submission` (says "created", saves nothing), eRefer and ConsultationLookup with an unknown value.

**A refusal or failure without a word**
- The reason of the visit is sent again by POST at every opening of a chart: the firewall rules for it are in the pushed state (rule 1189 new, `encounter/chartspace` in 1143 and 1071). When `setUpMainEncounter` gets its own address, 1144 and 1071 name it; 1189 stays while
  the editor keeps `/CaseManagementEntry`.
- EditInstitutions :94-101 and EditSpecialists :97-107 only log an unreadable ticked number and answer as if deleted, EditDepartments :90* stops in the middle → read all numbers before the first deletion, 400.
- ConsultationClinicalData :313-323 (missing or unknown issueType: empty 200 → 400, D26); its IOException is logged as "Authentication error" (:242,299,361,389).
- Flowsheet: the private addMeasurement :342-407 and addPrevention :409-460 only log an unreadable flowsheet; removeItem :673-736, removeWarning :793-859, removeTarget :861-934 answer `success:true` for an unknown one. `FlowsheetEditor.jsp:117-119` tests `!== undefined`
  while the answer carries `null` (:1325-1326), so Remove and Edit of a prevention do nothing.

**A wrong result**
- **`/OscarChartPrint` breaks off** for a user who may read ticklers of this patient but not in general (recorded): `EChartPrintController:214` asks for the patient, `TicklerManagerImpl.getTicklers` (:218-222, from `OscarChartPrinter:833`) in general, after the first
  bytes (:180-183). Right: finish the PDF before the headers, leave the section out when the manager would refuse. About 10 lines, no right changes.
- **Contacts in the chart** with `DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM=false`: DisplayContacts:198 asks for `TYPE_CONTACT` a second time, meant is `TYPE_PROVIDER`, and `url` (:110) lives longer than one row: a provider in the list opens the contact that stands before
  him.
- The status of issues (decision 7).
- **Typed text is lost in the classic chart**: the links "New Note" (`CM/CaseManagementView.jsp:383,618,646`) and the button "Show Resolved Issues" (`CM/CaseManagementEntry.jsp:505`) begin with an empty note → they post, as "a link only looks" (`docs/chart-note-locks.md:51`),
  and the button opens the note again that is open, as its counterpart :500 does. The new layout posts and does not change.
- `cancel` :3237-3241: both senders always send `encounterDraftId`, so the branch without one goes; the patient comes from `EncounterPatientContext.requireDemographicNo`.
- RemoveMeasurementMap :142-161: a remap that lacks identifier, name, type or loinc_code removes the mapping and reports success → remove(id) and remap(all four required).
- DisplayInstitution :84-91 and DisplayService :89-96 delete the old links first; an unreadable number then answers 500 and the links are lost → read all first, one transaction.
- Flowsheet: removeItem :706 (two matches leave a `null` behind), removeTarget :886-901 (ascending loops skip the next one), :1329 shows "graphable" as true also for "no" (:1247 is right), :1297 joins diagnoses with `<br/>`, shown as text.
- MeasurementData :395-400: an empty `appointmentNo` is normal (`formBCAR2020pg1.jsp:76`, `demographicMeasurementModal.jsp:263`) but writes an ERROR with a stack trace → no log line; another unreadable text → 400.
- `noteBody` (`Index2.jsp:173-174`, `CM/ChartNotesAjax.jsp:913-916,929-931`): sent by nobody → goes. Comments out of date: `LegacyMeasurementHistory.java:47-52,133`, `eform-runtime-compat.js:501-504`, View:1686-1688.

**Analysers.** Marks (`NOSONAR`, `nosemgrep`, `@SuppressFBWarnings`) move with their code; one that has lost its reason goes. Look afterwards that DisplayContacts:198 and FlowsheetController:1279 (both above) were repaired, not only silenced; the three objects in the session go with the model.

### Found, not changed
- Older flowsheet editor: the arrows only `alert("sort …")` (`FlowsheetEditor.jsp:98-100`), guideline "todo" (`FlowsheetController:365`): P3-153 of #7521, waits for #7034 item 399.
- 483 collected eForms have 2133 links `../oscarEncounter/oscarMeasurements/SetupDisplayHistory.do?type=X`. The `.do` address itself is served by nobody (404), and the link names no patient. Proposal, own issue: serve the `.do` form and let `eform-runtime-compat.js` add
  the patient (the synchronous reads are answered already: `LegacyMeasurementHistory.embed`, `eform-runtime-compat.js:519`).
- Boxes `role` (`CM/CaseManagementEntry.jsp:468`, `CM/noteIssueList.jsp:339,422`) are stored nowhere and always empty; Enter in the classic one presses "Delete" (:474). The chosen view is forgotten because nobody sets
  `caseManagementViewForm` (`CM/CaseManagementView.jsp:350-362`, `prescriptions.jsp:116,120`, `current_issues.jsp:147,153`). Entry:3174: the redirect to the bill contains `&amp;status=t` literally (test it first).
- Small: `DecisionSupportSummary.java:87` address ends with `&parentAjaxId='); return false;`; ViewConsultationRequests:135 shows the list without a date that it cannot read, and does not say so; EChartPrint:97 mutable static array; static `getBean` in `CaseManagementViewAction`, `GroupNoteAction`.
- #5599 can remove `EctSaveEncounterController`, the seven fragments, `encounter.js`, `TimeOut.jsp`, `concurrencyError.jsp`, `setEncounterAttributes`, `EChartRevisionPersister`, `AbandonOldChart`, their texts, tests and checks.

## 7. What I did not look at
- Nothing was run. Classes without operations: only constructor, fields, handler, answers. Browser checks: searched for addresses and guards, not read as a whole; `docs/superpowers` ignored.
- Only by name: CdsImportMaintenanceFilter, UnauthenticatedRejectionResolver, MsgPdfAttachmentResolver, the mapping of the privacy filter; the lines with `/encounter/`, `CaseManagement…` or `econsult` in `src/main/resources` (`carlos.properties`,
  `applicationContext.xml`, `healthTracker.xml`, `cds-export/source-catalogue.json`) and in the properties of the devcontainer. Not known: bookmarks (request logs of a clinic).

## 8. Firewall rules, exact names
In `debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`, proven with the real engine (line numbers before the split began). 1010 also takes the script rules from the note, so it names only the operations that send the whole note form; the four of the
note lock, `IssueSearch`, `IssueAdd`, `ChangeDiagnosisSave` and `ReleaseEditor` stay out and must not send the note form. 1101 with `UpdateSpecialist` and 1116 with `MeasurementDataSave` are done on the branch. `scripts/waf/check-clinical-policy.py` checks the rules without the engine.


**1010** (line 160; caseNote_note, exposuredetail, note, noteTxt, problemdescription ...)
```
SecRule REQUEST_URI "@rx ^/carlos/(?:CaseManagementEntry|CaseManagementEntryIssueNoteSave|CaseManagementEntrySave|CaseManagementEntrySaveBeforeSwitch|CaseManagementEntrySaveAndExit|CaseManagementEntrySaveDraft|CaseManagementEntryDiscardDraft|CaseManagementEntryAddNewIssue|CaseManagementEntryIssueAssign|CaseManagementEntryIssueReplace|CaseManagementEntryChangeDiagnosis|CaseManagementEntryIssueDelete|CaseManagementEntryIssueChange|CaseManagementEntryPrint|CaseManagementEntryTicklerNoteSave)(?:[;?]|$)" \
```

**1100** (line 1348; address, allergies, appointmentNotes, clinicalInformation, concurrentProblems ...)
```
SecRule REQUEST_URI "@rx ^/carlos/encounter/(?:RequestConsultationCreate|RequestConsultationCreateAndPrintPreview|RequestConsultationCreateAndFax|RequestConsultationUpdate|RequestConsultationUpdateAndPrintPreview|RequestConsultationUpdateAndFax|RequestConsultationPrintPreview)(?:[;?]|$)" \
```

**1101** (line 1396; address, annotation)
```
SecRule REQUEST_URI "@rx ^/carlos/encounter/(?:AddSpecialist|UpdateSpecialist)(?:[;?]|$)" \
```

**1102** (line 1414; annotation)
```
SecRule REQUEST_URI "@rx ^/carlos/encounter/(?:AddInstitution|UpdateInstitution)(?:[;?]|$)" \
```

**1103** (line 1426; annotation)
```
SecRule REQUEST_URI "@rx ^/carlos/encounter/(?:AddDepartment|UpdateDepartment)(?:[;?]|$)" \
```

**1116** (line 1700; instruction)
```
SecRule REQUEST_URI "@rx ^/carlos/encounter/MeasurementDataSave(?:[;?]|$)" \
```

**1144** (line 2363; reason); the conditions on `method` go, the address says it now
```
SecRule REQUEST_URI "@rx ^/carlos/CaseManagementEntrySetUpMainEncounter(?:[;?]|$)" \
    "id:1144,phase:1,pass,nolog,chain"
    SecRule REQUEST_METHOD "@streq GET" \
        (the ctl actions stay)
```

**1161** (line 2716; comments)
```
SecRule REQUEST_URI "@rx ^/carlos/encounter/oscarConsultationRequest/(?:ConsultationFormFaxQueue|ConsultationFormFaxCancel)(?:[;?]|$)" \
```

**1071** (line 3080; )
```
SecRule REQUEST_URI "@rx ^/carlos/(?:encounter/IncomingEncounter|tickler/ListTicklers|casemgmt/ViewForward|CaseManagementEntry|CaseManagementEntrySetUpMainEncounter)(?:[;?]|$)" \
```

**1099** (line 1282, one flat list for all POST routes with prose; only names, no groups inside):
add
```
CaseManagementEntryIssueNoteSave|CaseManagementEntrySave|CaseManagementEntrySaveBeforeSwitch|CaseManagementEntrySaveAndExit|CaseManagementEntrySaveDraft|CaseManagementEntryDiscardDraft|CaseManagementEntryAddNewIssue|CaseManagementEntryIssueAssign|CaseManagementEntryIssueReplace|CaseManagementEntryChangeDiagnosis|CaseManagementEntryIssueDelete|CaseManagementEntryIssueChange|CaseManagementEntryPrint|CaseManagementEntryTicklerNoteSave|encounter/RequestConsultationCreate|encounter/RequestConsultationCreateAndPrintPreview|encounter/RequestConsultationCreateAndFax|encounter/RequestConsultationUpdate|encounter/RequestConsultationUpdateAndPrintPreview|encounter/RequestConsultationUpdateAndFax|encounter/RequestConsultationPrintPreview|encounter/UpdateSpecialist|encounter/UpdateInstitution|encounter/UpdateDepartment|encounter/MeasurementDataSave|encounter/oscarConsultationRequest/ConsultationFormFaxQueue|encounter/oscarConsultationRequest/ConsultationFormFaxCancel
```
take out
```
encounter/RequestConsultation|encounter/MeasurementData|encounter/oscarConsultationRequest/ConsultationFormFax
```
