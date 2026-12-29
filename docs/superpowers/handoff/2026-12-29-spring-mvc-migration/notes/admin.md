# Patches `admin.patch` and `admin-tables.patch`: preferences of a provider, administration

Two patches on the base of the handover that belong together: the change, and the three generated tables for it (`page-routes.tsv`, `page-data.tsv`, `jsp-raw-scriptlet-baseline.txt`). They apply in either order. The appointment, schedule, planner and scratch pad addresses of the module are in the patch of `admin-2`.
Table of all operations: `admin-operations.tsv`; plan: `admin.md` among the plans; draft of the next portion: `drafts/admin/`.

## State
**Not finished: four tests fail (first point of "Not finished"), and no browser check has run.**

What ran on this state, both patches together: main and test sources compile (0 errors); the Java tests of all portions with the phone, text, firewall and list tests (all of `app/mvc`): 2737 passed, 4 failed; the firewall treats
all 18 moved operations as before (compared with the real engine, 0 differences); `check-clinical-policy.py --self-test` and `check-encoder-null-safety.sh` pass; node tests `playwright-suite-manifest` (74), `waf-exclusion-routes` (14),
`xss-issue-3056-encoding` (10), `chart-script-integrity` (5) and `provider-quick-links` (4) pass.

The patch has eight portions that build on each other. Splitting them into commits when it goes in is possible by the files named here:

| Portion | What it does | Its tests |
|---|---|---|
| 1 Windows for one preference | The 15 operations of `/setProviderStaleDate` and `/setTicklerPreferences` that no other page has, `/setProviderColour` and `/EditPrinter` move into `PreferenceWindowsController` and `LabPreferencesController` (package `provider.web`), each with its own address, method and right; pages, links, firewall rules 1087, 1099, 1169, 1338, browser checks, documents | `PreferenceWindows*`, `LabPreferences*`, `SelectableProviderLoaderUnitTest` |
| 2 Repair | Silent printing can be switched on (`providerPrinter.jsp`: the boxes send `true`) | a case in `PreferenceWindowsJspIntegrationTest`, seen failing first |
| 3 Repair | The document queue window opens with the stored queue selected (`setDocDefaultQueue.jsp`) | the same, seen failing first |
| 4 Repairs | Combined page `providerpreference.jsp`: values without an entry in a list stay, default quantity under its former name, 12 months without a stored age | `ProviderPreferenceSettingsJspIntegrationTest`, one case per setting, eight seen failing first |
| 5 Removal | 18 windows that repeat the combined page, with their classes, texts and tests; the lists for consultation team and workload are on the combined page | the same class |
| 6 Chart summary | `/provider/CppPreferences` only shows, `POST /provider/CppPreferencesSave` saves | `CppPreferences*` |
| 7 Removal | `/provider/UserPreference` with page, two classes, `pref.defaults`, firewall rule 1328, 51 texts in five languages and 16 constants of `UserProperty`; `ProviderPhoneProperties.add` has two arguments now | the phone tests, `RenameSideEffectsRegressionTest` |
| 8 Language | `lang` of three windows comes from the language of the answer | none |

New addresses: `/viewRxProfileView`, `/saveRxProfileView`, `/viewOntarioMDId`, `/saveOntarioMDId`, `/viewDefaultDocumentQueue`, `/saveDefaultDocumentQueue`,
`/createDefaultDocumentQueue`, `/viewTicklerTaskAssignee`, `/saveTicklerTaskAssignee`, `/viewLabRecallPreferences`, `/saveLabRecallPreferences`,
`/deleteLabRecallPreferences`, `/viewLabMacroPreferences`, `/saveLabMacroPreferences`, `/viewHl7LabResultPreferences`, `/saveOfferFileForOthers`,
`/saveAllowOthersFileForYou`, `/provider/CppPreferencesSave`. Creating a queue and deleting the recall settings have addresses of their own, because a
flag and an empty field switched between two operations.

**Addresses that are gone** (address: what it did → where that is done now):
- `/setProviderStaleDate`: showed and saved one preference per value of `method` → `/provider/ViewProviderPreference` (all settings at once) and the addresses above.
- `/setTicklerPreferences`: assignee of new ticklers → `/viewTicklerTaskAssignee`, `/saveTicklerTaskAssignee`.
- `/EditAddress`, `/EditFaxNum`, `/EditPhoneNum`: address, fax and phone for prescriptions → `/provider/ViewProviderPreference`.
- `/provider/ViewProviderColourErr`, `/provider/ViewProviderFaxErr`: pages with one error text → the colour window shows `providerColourErr.jsp` itself; the combined page refuses a wrong fax number.
- `/provider/UserPreference`: a second preference page whose values (`pref.…`) nothing read → `/provider/ViewProviderPreference`; password: `/provider/ViewProviderUpdatePassword`.

The 18 pages, all below `WEB-INF/jsp/provider/`: providerAddress, providerFax, providerPhone, setNoteStaleDate, setGenRxPageSizeProperty, setGenRxDefaultQuantityProperty,
setShowPatientDOB, setCppSingleLine, setLabAckComment, setEncounterWindowSize, setQuickChartSize, setEDocBrowserInDocumentReport, setEDocBrowserInMasterFile, setPatientNameLength,
setDisplayDocumentAs, setAppointmentCardPrefs, setDashboardPrefs, setPreventionPrefs. Also gone: `providerFaxErr.jsp`, `setGenProperty.jsp`.
`ProviderPreferenceSettingsJspIntegrationTest` has one case per setting: the combined page shows it, stores it under the same name and can clear it.

## Not finished
1. **Four failing tests.** None of these repairs is made:
   - `MovedOperationsUnitTest.shouldRefuseTheParameter_atTheOldAddress`: an old address that still answers has to refuse the old parameter. The message was cut off before the row, but of the rows that this patch adds only
     `/provider/CppPreferences?method=save` has such an address. Repair: `@GetMapping(value = "/provider/CppPreferences", params = "!method")` in `CppPreferencesController`, and a case in `CppPreferencesControllerUnitTest`: GET with
     `method=save` is 400 and stores nothing.
   - `MessageApostropheUnitTest`, French: a defect of the program. `provider.setDefaultDocumentQueue.msgNotSaved` and `provider.setLabRecall.msgInvalidDelegate` are formatted now, so their apostrophes have to be doubled in
     `oscarResources_fr.properties`; until then a French user reads them without apostrophes.
   - `PhoneFormControlsPolicyUnitTest.shouldMarkEveryFormControl_boundToAContactField`: the test asks `Set.contains` with `null` for a field without a key; it has to ask `field.key() != null` first.
   - `CppPreferencesJspIntegrationTest.shouldLabelTheBoxes_inTheLanguageOfTheBrowser`: the page shows the French label; the test reads the text of a cell that holds the whole table. Use `ownText()`.
2. **Checkstyle** has not run on this state.
3. **Browser checks are changed, not run:** document-queue-identity, provider-document-queue-security, lab-recall-delegate, lab-recall-delegate-delivery, lab-macro-tickler, lab-macro-prefs-editor,
   lab-file-for-others, tickler-mrp-routing, tickler-preferences, delegated-admin-boundaries, page-health-patient-hubs, provider-preferences-cpp-dx, xss-encoding, xss-issue-3056.
4. **What is different for users**, still to be written into `docs/spring-mvc-migration.md` and the list of expected differences:
   lists of providers show active providers only, in the usual order; labels of the drug lists ("Inactive" instead of "Expired"), and their stored text has no blanks at both ends; a failing creation of a
   queue gives the error page; the recall window keeps the form when a value is refused, and Delete works also when the stored colleague has left; saving the recall window without values says "not saved";
   GET with form values only shows (`/EditPrinter`, `/setProviderColour`), and HEAD of `/EditPrinter` is 200; the filing window answers a missing right with the 403 page instead of a redirect;
   the audit row of the chart summary preferences also has the login number.
5. **Awkward, left on purpose:** the field names `x.value` of the preference windows (firewall rules and scripts name them); `setLabMacroPrefs.jsp` and `cpp_preferences.jsp` still have scriptlets, the first asks
   `SpringUtils` for two DAOs; `LabPreferencesController.isJson` has an `ObjectMapper` of its own only to test whether macros can be read.

## Next steps
1. Repair the four tests, then run the browser checks named above.
2. `/Provider/showPersonal` goes: it flips a session value on every GET that no code reads. Class `DisplayPersonalInfoAppointmentController` with test and coverage floor, `scripts/lib/authz-read-routes.js:40`
   with its unit test, `docs/ui-tests/release-2026.08-workflow-coverage-expansion.md:270`. The decision is made; the capital `/Provider` is intended and is not `/provider`.
3. `SelfServiceCredentialService.changePreferencePassword` and the flag `preferences` behind it have no caller but tests since `/provider/UserPreference` is gone: ask whether they go.
4. The settings pages of the administration (billing, chart, labs, help link): the draft in `drafts/admin/src` compiled against portion 1. It holds four controllers, three services, four pages and the
   page tests. What is missing stands in the plan, "Draft of the settings pages".
5. Then feature by feature as in the plan. Controllers that take in one-page classes of the program (`ProviderPreferencesController`, `ProviderSignatureController`, `ScheduleGroupController`, `ClinicNumberController`,
   `LabKeyController`) are written in `group-2.patch`; the operations of this module are added after it.

Traps:
- `params` on a mapping is allowed on a standard `@Controller` only; on the older `@PageController` the page servlet does not start.
- `boolean` arguments are true only for the text `true`: a check box needs `value="true"`.
- `JspRenderServer` answers 404 for a page that is not named with `.jsp(…)`; beans that a page asks `SpringUtils` for must be given with `.bean(…)`.
- When a class goes, its file below `scripts/coverage/floors` goes with it, and tests named in `docs/testing/release-2026.08-verification.json` must exist.
- `pref.fax` stays registered in `PhoneFields` without a page: imported databases have such rows, and the import manifest names the key.
- `providerColourErr.jsp` stays; only its address is gone.

## Found, not changed
- `ProviderSettings` and the combined page are the only places that know `quickChartSize`; `ProviderManager2.java:395` reads the key `quickChartsize`.
- Nothing but the service that writes it reads the default document queue (`ProviderDocumentQueueService.java:92`), and no page links to its window.
- `EFormDao`, `MSPReconcile` and `UserPropertyDAO.getDemographicProperties` have methods that only `/provider/UserPreference` used; not searched one by one.
- `BillingDiagCodeViewModelAssembler` and `ViewSearchRefDocController` allow dots in the names of the opener's fields; the only page that needed them is gone.
