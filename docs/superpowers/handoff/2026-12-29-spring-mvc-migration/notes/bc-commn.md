# Contacts and the other pages of `commn`

Read the plan `bc-commn.md` and the table `bc-commn-operations.tsv` first; here stands only the state, and what they do not say. The billing pages of British Columbia, the invoices and the referral doctors have
notes of their own (`bc-2.md`). `web/` = `io/github/carlos_emr/carlos/commn/web/`, `jsp/` = `src/main/webapp/WEB-INF/jsp/`.

## State

**On the branch already, tested:**
- The code lists beside a BC bill: `BillingCodeSearchController` over `BcBillingCodeService` (the example for a joined controller). Tests `BillingCodeSearchIntegrationTest`, `BcBillingCodeServiceUnitTest`.
- The lock of an appointment slot: `POST /PageMonitoringUpdate`, `POST /PageMonitoringCancel`. Tests `AppointmentSlotLockServiceUnitTest`, `PageMonitoringControllerUnitTest`.

  These two do not stand in `docs/spring-mvc-migration.md` yet. It should say:
  - "Update" beside a description took the code from the text of the button, cut to its last three characters (diagnosis) or five (service code), so it erased the description of another code. It saves under the whole code. Clinics find erased
    descriptions with `SELECT diagnostic_code FROM diagnosticcode WHERE description IS NULL`; the list can fill them in again. An unknown code is 404, a request in the old form (`update=Update 1008`) 400.
  - Confirm has addresses of its own below `/billing/CA/BC/`: `BillingDigNewConfirm`, `BillingCodeNewConfirm`, `BillingReferCodeConfirm`. `ViewBillingReferCodeUpdate`, which did only that, is gone. The code goes to the form and field that the
    opening page names; one match used to go to the form of a new bill only.
  - `/PageMonitoringService` is gone: `/PageMonitoringUpdate`, `/PageMonitoringCancel`. A slot without a date or time shows nobody (500 before); giving a slot back answers 204.

**`bc-commn-1-contact-services.patch`: the code is complete; not tested on the pushed state, to which it applies.** `/demographic/Contact` keeps its address and its parameter `method`; only the code behind it is in order:
- Four branches that no page, script or outside system sends are gone: `saveContact` with `postMethod=ajax`; `removeContact` with a list of removals (the window saves those with `saveManage`); `saveProContact` that also linked the saved
  entry to a patient (the team panel does that itself); `editContact` with `demographicContactId`.
- `PatientContactService` holds the rules for the contacts of one patient (both lists, the team, "every change belongs to a contact of this patient"), `ContactDirectoryPersister` saves people and professionals of the shared directory.
- Small differences: a team member that does not exist is refused like one of another patient (was 409); a new member is always active and has consent (the panel sent both); rows without a chosen contact are left out before the
  rows are checked; a referral number that is taken is reported before a phone number.
- Tests: `ContactControllerUnitTest`, `PageDataUnitTest` and `PageControllerUsersUnitTest` ran before the last merge: 239 passed, 1 failed. The failure was a test that called the save without binding a form; it is repaired and has not
  run again. With the pushed state the main and test sources compile (0 errors), but no test has run there. Run once: the three above, `PhoneWriterInventoryUnitTest`, `ProfessionalContactEditorJspIntegrationTest`, `ContactConsentUnitTest`
  and the tests of the lists in `app/mvc`. The addresses, the pages and the firewall rules are the ones of before.

**`bc-commn-2-contact-addresses-draft.patch`: a draft on top of the first patch, not finished.** It divides `ContactController` into three controllers with thirteen addresses. The main sources compile (0 errors), the three scripts parse. **Nothing
of it has run:** no test, no page, no browser. The test sources do not compile with it, because `ContactControllerUnitTest` still tests the class that is gone.
- `PatientContactsController`: `GET /demographic/Contact`, `POST /demographic/ContactSaveList`, `…/ContactSaveTeamMember`, `…/ContactRemove`. `PersonalContactController`: `ContactAdd`, `ContactEdit`, `ContactView`, `ContactSave`.
  `ProfessionalContactController`: `ContactSearchAll`, `ContactAddProfessional`, `ContactEditProfessional`, `ContactEditTeamMember`, `ContactSaveProfessional`.
- `ContactForm`, `ProfessionalContactForm` (records). The field names lose `contact.` and `pcontact.` (`lastName`, `workPhone`, `note`, `id` …) in both editors, in `PhoneFields`, `DemographicContactCreator` and the scripts. Links name an entry with `id`.
- `PhoneFormFailures` (`@ControllerAdvice`) answers a phone number that cannot be stored, for every page: a controller calls `phones.requireValid()` and needs no code for the refusal.
- Pages, scripts and Java links are all changed, also those of the chart (`EctDisplayContactsController`, `HealthCareTeamBlockLoader`) and of the consultation (`ConsultationFormRequest.jsp`; the chart branch changes other lines of that page).

All other classes of `commn` have their old form and stand in the plan: Pregnancy, Episode, Demographic, DxresearchReport, ClinicManage, SitesManage, SearchProviderAutoComplete, FlowSheetCustom, FlowSheetDrug, GroupPreference,
ProviderNotification, `clinical.gate`, `common.gate`.

## Not finished (second patch)

1. **Divide `ContactControllerUnitTest`** (2,299 lines) by class and keep its assertions: rules of the lists and the team → a test of `PatientContactsController` over a real `PatientContactService` with mocked DAOs; names in the lists,
   both editors → tests of their controllers. Its cases for GET and HEAD go. New: `ContactEditTeamMember` of a clinic provider is 404; the stored type of a member decides what is saved; a phone number that is refused, through
   `PageServletFixture.with(…, PhoneFormFailures.class)`; the redirect after a person was saved. An H2 test of `PatientContactService` is missing: `findForUpdate` needs the transaction of the service.
2. **Other tests that name the class, the address or the fields:** `ProfessionalContactEditorJspIntegrationTest`, `ProfessionalContactFormJspUnitTest` (it expects request attributes and at least 11 data attributes; now 8),
   `MasterRecordEditPageJspIntegrationTest`, `RecordBlockLoadersUnitTest`, `SpecialistContactEditPersisterIntegrationTest`, `DemographicContactCreatorSpecialistConversionUnitTest`, `PhoneFormControlsPolicyUnitTest`, `PhoneWriterInventoryUnitTest`,
   `ClinicalProseWafExclusionRegressionTest`, two tests of the CDS export (a class name in a comment).
3. **Browser checks and Node tests.** `drafts/bc-commn/contact-callers.txt` lists every place with file and line. Not only the address changes: `contact-editor` waits for `/demographic/Contact` with `method=saveContact` and 200, now it is
   `ContactSave` and 302; `demographic-health-care-team-edit` finds the answer that it drops by a pattern of the address; the selectors `[name="pcontact.…"]`; `#pcontactCpso` is `#cpso`; `contact-shared-directory` presses `input[name="Edit"]` on the
   page that shows a person, now a link. `scripts/health-care-team-editor.test.js`, `contact-editor.test.js`, `professional-contact-parent-fill.test.js` (looks for two functions by their text; the names are kept).
4. **Firewall:** rules 1099 and 1162 (plan, section 8). Without them a note with ordinary text gets 403 on packaged servers.
5. **Records:** `moved-operations.tsv` (with `postMethod=ajax` → `ContactSaveTeamMember` the old address also needs `postMethod!=ajax`), `page-routes.tsv`, `page-data.tsv`, `jsp-raw-scriptlet-baseline.txt` (`viewContact.jsp` leaves it), the coverage floor
   file of `ContactController`, integrity values of the three scripts (`node scripts/sync-master-record-integrity.js --write`; until then the browser refuses the scripts).
6. **Leftovers:** the page `jsp/demographic/demographiceditdemographic.jsp` only wrapped the answer for the team panel and has no user any more; it goes with the tests that read it (`DemographicEditJspSplitRegressionTest`,
   `MasterDemographicRecordKeysTest`). `DemographicManager.getPersonalEmergencyContactById` has no caller in the program any more (list it). Comments and `docs/cds-export.md` that name `ContactController`.
   `ManageContacts.jsp` still reads the patient from the request instead of the model value `demographic_no`.
7. **Release notes** (what a user or an outside caller notices): a new contact in British Columbia starts with BC instead of Ontario; the page that shows a person shows the stored province (always Ontario before) and 404 for an unknown entry
   (500 before); after a person was saved the editor is opened again by a redirect, so a reload does not add the person twice; saving an entry that is gone shows the editor with the typed values and 409 (an empty 404 before); refusals of the lists
   show the error page (an empty page before); an unreadable patient number is 400 (403 before); the parameter names of the links.

## Next steps

1. Apply both patches, finish the second one, then one commit for it. The chart pages link to these addresses.
2. Then in the order of the plan. Decisions and traps that do not stand there:
   - **Pregnancy, Episode:** the links in `EctDisplayPregnancyController` and `EctDisplayEpisodeController` change in the same commit; the chart has links with the same field names. `episode.id` becomes `id`. Episode must leave the stored notes alone (plan,
     section 7): they are the notes of the pregnancy.
   - **Clinic and sites:** after `PhoneFormFailures` is there, `phones.requireValid()` replaces the last lines of the save that ask `checked.refused()`.
   - **Flowsheets:** the lock for creating one is shared by all requests on purpose; it moves with `createNewFlowSheet`.
   - **Clinical pages:** `HttpMethodGuardFilter`, `LegacyPageRedirectFilter`, `MsgPdfAttachmentResolver`, `scripts/lib/authz-read-routes.js` and `ClinicalRoutesTest` name some of the addresses. `ViewForward` stands in rules 1143 and 1071 and does not change.
3. Before each portion is called finished: the tests of the lists in `app/mvc`, the firewall check, `scripts/lint/check-encoder-null-safety.sh` and the browser checks of the pages.

Traps met on the way:
- A `List<Integer>` in a form keeps an empty text as `null`; a component that was not sent is `null`; primitives other than `boolean` are refused in form records.
- One table holds people and professionals (`ContactDao` finds both). Entries are never deleted, only marked; `ContactDao.mergeActive` throws when somebody else removed the row meanwhile.
- Some stored numbers of contacts have leading zeros (`0123`): compare them as numbers, but the number of a provider is a text.
- `team-editor.js` upper-cases the role of a new member only: the doctor panels of the chart look for the exact stored text.
- The windows of the search hand their choice over through `opener.popUpData(text, onRendered, onError)`; `form/pharmaForms/formBPMH.jsp` has a function of the same name that only reloads the page.
- `record-actions.js` calls functions by name (`data-record-load="setfocus"`, `data-record-click="on-save|close"`): keep `setfocus`, `onSave`, `checkAllFields`.

## Found, not changed

Read in the source, not run.
- `js/demographic/contact-editor.js`: `onSave` always returns true and `checkAllFields` is never called, so a person can be saved without a name.
- `jsp/demographic/contactSearch.jsp:68-71` knows only the English words of its buttons: a search in another language finds nothing. `procontactSearch.jsp` is right.
- `jsp/demographic/procontact.jsp`: a list of providers that is loaded and not used, and a stray `">` in the option of the specialists.
- The search of the correction page of BC (`ViewBillingDigSearch`) looks for the digits of a text among the codes: codes with a letter (V01, E800) are found by their description only.
- `PageMonitor.remoteAddr` has 20 characters: an IPv6 address does not fit. Nobody reads the column. `PageMonitorDao.findByPage` and the branch that calls it are for pages that have no such lock.
- `BillingCorrectionSubmitService`: the bill correction of BC, which nothing opens, cuts a diagnosis to three characters and stores `000` for a shorter one, in the older table `billingdetail` (#4695).
- `CreateBillingReportController`: the rejection report prints the name of the payee as "account".
- Texts only in English: flowsheets, Teleplan, the code pages of BC.
