# Notes: appointments, schedule, old schedule router, planners, scratch pad, calendar pop-up

Second half of the module `admin`. Its operations are in the operations table of the module (rows of the old addresses
named below); the plan of the module covers it too. This page says what is done, and what the two do not say.

## State

One patch, `admin-2.patch`, for the state of the last push: the four pages below with their tests and the generated tables. It
applies, and main and test code compile. The code of the four pages is complete, but the patch is **not ready to merge**: four list
tests are red (cause and repair under "Not finished").

| Old address | Now | Controller |
|---|---|---|
| `/Scratch?method=…` | `/Scratch` (GET page, POST save), `/ScratchShowVersion`, `/ScratchListVersions`, `/ScratchDeleteVersion` | `scratch.ScratchController` |
| `/appointment/apptStatusSetting?dispatch=…` | the list there; `…Edit` GET, `…Save`, `…Reset`, `…SetActive` POST | `appt.status.web.AppointmentStatusController` |
| `/appointment/appointmentTypeAction?oper=…` | the list there; `/appointment/appointmentTypeEdit` GET, `…Save`, `…Delete` POST | `appt.web.AppointmentTypeController` |
| `/calendar/oscarCalendarPopup` | same address, no operations | `calendar.CalendarPopupController` (was `calendar.gate.ViewOscarCalendarPopupController`) |

Tests on exactly this base:
- The four pages, 12 classes: 274 passed, 7 failed. All seven were wrong expectations in `AppointmentTypeControllerUnitTest` (5),
  `AppointmentTypeListJspIntegrationTest` (1) and `CalendarPopupJspIntegrationTest` (1). The patch holds the corrected tests; they
  compile, but these three classes were **not run again**.
- The list tests, 16 classes: 638 passed, 4 failed (`MovedOperationsUnitTest` 2, `MutatorActionGetRejectionContractUnitTest` 2).
- The firewall check with the real engine: nothing red, but it ran before the merge with this base.

Answers that changed. The register of changed answers has an entry for each page (admin-2-1 to admin-2-4); the lines for the
comparison with the recordings are not written:

- Scratch pad: a missing or unreadable number or text is still 400, but with the general error page, not JSON. A version that
  does not exist or belongs to somebody else is still 404, now with the error page; an `id` of 0 or less is 404 (was 400). A
  failed save or delete is 500 with the incident number, not JSON; the page shows the same sentence. The list of versions needs
  `offset`, `limit`, `historyDay` (the page always sends them). `providerNo` is no longer read: the pad is always that of the
  signed-in user. The language comes from the answer, not from the browser.
- Statuses: `dispatch=modify` at the old address is 400, a POST to the old address 405.
- Types: an unknown `oper` is 400 (was a message in the list); a missing or unreadable number for edit and delete is 400 (was a
  message); an unknown or unreadable `id` in a save says "Appointment type does not exist". Edit and delete both use `no`. The
  duration is read as a number of the user's language (`1,440` is accepted). The notice appears once, on the list only.
- Calendar: a missing or unreadable `year`, `month` or `delta` is 400 (was 500); a missing `type` means the service date.

## Not finished

1. **Four red list tests.** The causes come from reading the code; the repairs are not made and so not proven:
   - `MovedOperationsUnitTest.shouldRefuseTheParameter_atTheOldAddress`: the list of the statuses excludes `dispatch=modify` only. The
     test wants every moved value excluded: add `dispatch!=changestatus`, `dispatch!=reset` and `dispatch!=update` in
     `AppointmentStatusController.showStatuses`. An unknown value goes on showing the list.
   - `MovedOperationsUnitTest.shouldNameTheOperation_inTheRulesOfTheFirewall`: the row `oper=save` of `moved-operations.tsv` says
     `same`, which asks for rules that name the old address too. Rule 1171 names only the new one. Correct the row or the rule.
   - `MutatorActionGetRejectionContractUnitTest`, two parameterized tests that did not begin: `pageControllersByRoute()` allows one
     handler per address, and `/Scratch` has two (GET and POST) of the same class. Give its `toMap` a merge function.
   Never run on the four pages: the changed browser scripts, checkstyle, the pre-push check, the whole test suite.
2. **Planners: a draft, not in the tree** (`drafts/admin-2`: `planners.patch` for the Java part, its new files as text, and the two
   antenatal editor pages). The Java part applies on top of `admin-2.patch`. It compiled before the merge with this base; nothing of it has run. The patch removes `ViewDecisionController`, `AnnualReviewEditorController` with its two
   savers and `SaveAntenatalRiskConfigController`, and adds `decision.AnnualReviewController`, `decision.AntenatalPlannerController`,
   `AnnualReviewListForm` and `AntenatalChecklistConfigService`. Missing: the four planner and print pages, the tests, the browser
   check, the coverage floors of the old classes, the lists.
3. **Not started**: schedule templates, codes, holidays, dates and periods; adding, updating, cancelling, cutting, deleting and
   searching appointments; group and repeat bookings; the old schedule router.

## Next steps

**1. Finish the four pages**: repair the three causes above, run the three corrected classes and the list tests again, then what never ran.

**2. Planners.** Apply the draft, then:
- Pages `annualreviewplanner.jsp`, `antenatalplanner.jsp` and the two print pages: take `demographicNo` and `formId` from the model
  (numbers, so no encoder question), drop the save scriptlets, `curUser_no`, `query_name` and the unused imports. The form's `action`
  is `…plannerSave` with the hidden fields `demographic_no` and `formId`; "Save and Exit" gets a `formaction`. No button is called
  `submit` any more. The scriptlets that read and draw the plan stay.
- "Save" redirects to the planner (it answered 200 with the page); "Save and Exit" forwards to `/close.html`. Both need an entry.
- The checklist editor `obarchecklistedit_99_12.jsp` answers 500 always: it asks for the property `file_separator`, which no
  configuration has. Write the test and see it fail first. The draft stores the list through the writer of the risk list and refuses
  a list whose `<week>` has no whole number, because `Integer.parseInt` in the drawing class would stop every planner page.
- "Saved" is told with `?saved=true` after the redirect (was a one-time session flag for the risk list).
- To change with it: `ViewDecisionControllerTest`, `SaveAntenatalRiskConfigControllerUnitTest`, `JspJavaScriptEncodingRegressionTest`
  (two source scans of `obarriskedit_99_12.jsp`), `RetiredObarProviderRoutesUnitTest`, `scripts/xss-issue-3056-encoding.test.js`,
  `scripts/antenatal-annual-review-planner-playwright-checks.js` (its GET probe goes to the save address), the contract test entries.
- Planners are opened by `formannual{female,femaleV2,male,maleV2}.jsp`, `formadfv2.jsp` and `form/engine/operation/Links.java`.

**3. Schedule**: `schedule.web.ScheduleTemplateController` (TemplateSetting, DisplayTemplate, EditTemplate, TemplateCodeSetting),
`ScheduleDateController` (DatePopup, DateSave), `SchedulePeriodController` (DateFinal, TemplateApplying, CreateDate),
`ScheduleHolidayController`. These names are agreed; the classes with one page each go into them. The writes are Java code in the pages
(`scheduleedittemplate.jsp:71`, `scheduleholidaysetting.jsp:84`, `scheduletemplateapplying.jsp:193`, `schedulecreatedate.jsp:114`):
move each unchanged into a service in a commit of its own, then divide. Deleting a period has no transaction today; its two writes
belong into one service method with `@Transactional`. `schedulecreatedate.jsp:234` is called from its opener. Repairs decided, test
first: `scheduletemplatecodesetting.jsp:206` marks all four radio buttons (right: "No"); Enter in `scheduleholidaysetting.jsp:287`
posts nothing. The five controllers of `schedule.workspace` stay; the new schedule is never merged with the old one.

**4. Appointments**: `AppointmentController` (add, edit, update, cancel, no show, cut, delete), `AppointmentSearchController`.
`buttoncancel` becomes `/appointment/CancelRecord` and `/appointment/NoShowRecord`; the forms post all texts there, so the two names
belong into firewall rule 1126 and into the list of rule 1099. Traps:
- `FormSubmissionGuard`, `AppointmentEditConflict`, `AppointmentTextBounds` and `AppointmentGroupSubmission` return old outcome names;
  other modules use the first one too. A handler has to name its pages literally, so let helpers return a yes or no.
- Cancel and No Show change only the status and the last user. A stale version answers 409, unless the same change is stored already.
- `appointment_no` is not trimmed on purpose; keep 400, 404, 403 and 409 as they are.
- `appointmentgrouprecords.jsp` and `appointmentaddrecordprint.jsp` refuse everything but POST themselves although their handlers allow
  GET: declare `@PostMapping` and remove the check from the page (same 405).
- `openTypePopup()` in `addappointment.jsp:564` and `editappointment.jsp:683` is dead and names the old types address.

**5. Group and repeat bookings**: `AppointmentGroupController`, `RepeatBookingController`, a new `AppointmentGroupService`.
Keep the transaction borders: adding to a group commits each booking on its own; update, cancel and delete of a group are ONE
transaction that locks the providers before the appointments and stops at the first row that wrote nothing.
`AppointmentGroupSubmission.storageStarted` comes before the first write. `appointmentrepeatbooking` is dead and goes, with firewall
rule 1156. The pages copy all parameters except a list of names: keep the old names in that list. Repair decided: after update,
cancel and delete the page says "Addition" (`appointmentgrouprecords.jsp:390`).

**6. Old schedule router** (`/provider/providercontrol`), last. It is the page after sign-in. First tests that hold today's answers
(day, month, group, an address without a date, the refusals). Then the controller chooses from a closed list and answers with a page
name or `forward:/…`; `providercontrol.jsp`, `app/mvc/IncludedResponse`, its paragraph in `docs/web-pages.md` and entry in the list of differences D97 go.
`displaymode=day` and `=month` keep working in links and bookmarks. `addstatus` and `updatepreference` get the addresses that exist
(`/provider/AddStatus`, `/provider/ViewProviderUpdatePreference`). Prove with a real Tomcat and the real filter that a forward to the two
pages is complete. Nothing sets the session flag `archiveView` to true: remove its readers (`ViewProviderControlController`,
`appointmentprovideradminday.jsp:490,1446`); the methods with `archiveView` in their name elsewhere are something else.
`ProviderScheduleController` takes the router's handler; it belongs to the work that joins the one-page classes.

**For every portion**: firewall rules for schedule and appointments are 1126, 1130, 1156, 1157, 1177, 1179, 1180 and the list in 1099,
with `ClinicalProseWafExclusionRegressionTest` and `scripts/waf/check-clinical-policy.py`. `HttpMethodGuardFilter` still refuses a GET on
names that begin with add, save, delete or update.

## Found, not changed

- `appointmentstatussetting.jsp` (last sentence), `appointmentsearch.jsp`, `RecurringAppointmentService`, the planner editors: texts in
  English only.
- The planner editors post XML with links; no firewall exclusion names their addresses. Try a save behind the packaged firewall.
- `scheduletemplateapplying.jsp:701`: the message about overlapping periods can never appear.
- `provideraddstatus.jsp` redirects to `/logout.htm`, which does not exist.
- An antenatal list of the clinic that is not UTF-8 cannot be opened in its editor (500).
- Nothing in CARLOS leads to: the antenatal planner (5 addresses), `/appointment/appointmentaddrecordcard`,
  `/appointment/appointmentaddrecordprint`, `/calendar/oscarCalendarPopup`, `/provider/ViewAppointmentAdminDay`, `…Month`.
