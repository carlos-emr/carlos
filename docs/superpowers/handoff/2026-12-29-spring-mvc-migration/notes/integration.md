# Notes for the module `integration` (sign-in, ONE ID, MCEDT, HRM, OLIS, SMART, eReferral, DHDR)

The plan `integration.md` and the table `integration-operations.tsv` say what every operation becomes. These notes say how far that is.
Two patches for the state of the final push, the second on top of the first: `integration-1-mcedt.patch` and `integration-2-hrm-administration.patch`. "The tables" are `page-routes.tsv`, `page-data.tsv` (`src/test/resources/mvc/`) and `src/test/resources/policy/jsp-raw-scriptlet-baseline.txt`.

## State

1. **In the pushed state, finished: `@OnlyInProvince(Province.ONTARIO | BRITISH_COLUMBIA)`** (`app/mvc/access`) on a controller class. In another province its addresses do not exist: 404 for
   every HTTP method, before the right is asked. `PageHandlerMapping.existsHere` decides, not an interceptor: a wrong method, OPTIONS and a retired parameter have no controller class
   that an interceptor could look at. The route table shows it as `only:ONTARIO`. Green: `PageHandlerMappingUnitTest` (8 cases of region, method, status), `PageServletConfigurationUnitTest`,
   `StandardControllerUnitTest`, `PageDispatcherServletUnitTest`. Described in `docs/web-pages.md`, "Pages of one province".
2. **`integration-1-mcedt.patch`, MCEDT mailbox.** Seven controllers in `integration/mcedt/mailbox` (`Mailbox`, `Password`, `Download`, `SentFiles`, `Upload`, `AutomaticUpload`, `AutomaticDownload`), the state of a
   session in `Inbox`, `MailboxPage`, `AutomaticUpload`, `AutomaticDownload`, eight pages rewritten, 16 rows in `moved-operations.tsv`, firewall rule 1336 on `/mcedt/kaichpassChangePassword`, the
   guard that keeps the browser check away from the Ministry (`scripts/lib/mcedt-service-routes.js`, refuses every unknown address below `/mcedt/`). 
   One test run before the merge with the final state: 533 passed, 14 failed that belong to it (two of them write the tables and fail by design); all were looked at, see "Not finished". Checkstyle, the encoder lint, `scripts/mcedt-service-routes.test.js` (4),
   `scripts/playwright-pin-validation.test.js` (38) and `scripts/deb-server-log-audit.test.js` (38) are green.
3. **The same patch, the older MCEDT interface.** `ResourceController`, `UpdateController`, `UploadController` in `integration/mcedt`, four pages, tests for each. It compiles; **none of its tests has run**.
4. **`integration-2-hrm-administration.patch`, HRM administration.** `HrmConfigController` (5 addresses), `HrmCategoryController` (4), `HrmFetchController` (2), `HrmCategoryService`; ten old controllers and `HrmAdminSupport` are gone;
   the first three classes with `@OnlyInProvince`. It compiles; **none of its tests has run**.

Both patches compile on the final state (main and tests), all tables are written for it, and checkstyle, the encoder lint and the check of the page addresses (1,335, no mistake) are green. **No test of the module has run on the final state**, only the two that write the tables.
Nothing was seen in a browser and nothing was run on a server. The two drafts named below come with these notes in the folder `drafts/integration`.

## Not finished

- **MCEDT mailbox (patch 1), the failures of its one run.** Repaired since, but not run again: `DelegateFactoryUnitTest` (used the deleted `UserController`), `AutomaticUploadControllerUnitTest` (the mock did not answer
  for a file without billing number; and the test of an incomplete outbox now records when the outbox was last filled, without which nothing can be missing), `MailboxPagesIntegrationTest` (its server never started, so
  **the eight pages have never been rendered**; look first at `upload.jsp`, which prints a date through a page import). `McedtResourceIdUnitTest` and `McedtLocalAddressesUnitTest` read the route table, which is right only now.
  `ActionUtilsOutboxTimestampUnitTest.shouldCopyNothing_…` is skipped when the user is root.
- **Older MCEDT interface (patch 1).** Run `integration/mcedt/**`. `UpdateControllerUnitTest` writes its multipart body by hand; whether the receiver accepts it is not proved.
- **HRM administration (patch 2).** Run `integration/hrm/**` and `MutatorActionGetRejectionContractUnitTest`.
- **MCEDT, texts of failures** (decided, not in a commit): the draft `mcedt-final/McedtMessageCreator.java` shows the texts of the Ministry (`Faultexception`) and of
  `McedtNoticeException`, and for everything else one sentence with the incident number, whose details are logged. It needs the key `mcedt.unexpectedFailure` ({0} = incident number) in `MessageResources_mcedt.properties`; the
  three `IllegalStateException`s of `DelegateFactory` become `McedtNoticeException`; `AutomaticDownloadController` calls `reason(messages, e)`; the tests that expect "Synthetic failure" on a page
  (`DownloadController…`, `SentFilesController…`, `AutomaticUploadController…`, `AutomaticDownloadController…UnitTest`, `DelegateFactoryUnitTest`) expect that sentence.
- **HRM report changes** (`/hospitalReportManager/Modify`, twelve operations): complete as a draft, `hrm-report-changes/src/…` (controller, `HrmReportMutationOutcome`, `hrmActions.js`, two test classes). It compiled
  against the tree; no test has run. To put it in:
  - `HrmBatch7ModifyCleanRoomUnitTest` is replaced by the draft `service/HrmReportMutationServiceUnitTest`; `cleanroom/Batch7CharacterizationTest` loses its nine Modify tests (the draft has their cases);
  - the address or class name stands in `MutatorActionGetRejectionContractUnitTest`, `HttpMethodGuardFilterUnitTest`, `LogoutBroadcastFilterUnitTest`, `ClinicalProseWafExclusionRegressionTest`,
    `src/test/javascript/hrm-actions-cleanroom.test.js`, `scripts/hrm-chart-correction.test.js`, `scripts/hrm-unknown-recipient.test.js`, `scripts/hrm-window-playwright-checks.js` (address and `method`), the head comments of
    `scripts/detached-delete-hrm-…` and `scripts/gap-records-hrm-report-actions-playwright-checks.js`, `docs/hrm-mutation-deployment.md`, `docs/provider-linking-rules.md`;
  - firewall: rule 1122 becomes `^/carlos/hospitalReportManager/(?:ModifyAddComment|ModifySetDescription)(?:[;?]|$)`; in rule 1099 the same two names take the place of `hospitalReportManager/Modify`;
    the cases in `scripts/waf/check-clinical-policy.py` follow. Both forms were reported green with the real engine; that was not repeated on this tree.

## Next steps

1. Apply both patches, run `integration/mcedt/**`, `integration/hrm/**` and the list tests of the plan, repair, and run `scripts/waf-exclusion-routes.test.js`. If an address or a page changes, write the tables again
   (`mvn test -Dtest=PageRouteTableUnitTest,PageDataUnitTest -Dcarlos.updateRouteSnapshot=true`; it fails once by design).
2. The two drafts above, each as a commit of its own.
3. HRM: `HrmInboxListAndCategoryController` (739 lines): three handlers stay, `/hospitalReportManager/hrm` (list), `hrmSearchCategory`, `hrmSaveCategory` (POST only; it answers `{}` with 200 for everything it cannot change, on
   purpose). The list code moves unchanged into a loader first, in its own commit. The two operations of the retired statement go: 400, in `scripts/hrm-retired-statement-playwright-checks.js` and two unit tests as well.
   The save writes a second audit row beside the one of the service: one is enough. Then `HrmReportController` = display, list and print of a report.
4. SMART: first a commit that only moves the seven administration classes into one `SmartAdminController`, then the operations. After that ONE ID, eReferral, DHDR, OLIS, sign-in, in the order of the plan.
5. Classes that look at the province themselves (OLIS, DHDR, eReferral, SMART) take `@OnlyInProvince` when they are touched; the BC billing classes take it from the billing module, and `BcBillingProvinceInterceptor`
   goes when all of them have it. `BcBillingProvinceInterceptorUnitTest` run alone fails with 500 in 84 cases (it registers no rights); it goes with the interceptor.
6. For the comparison with the old version, differences that are right: MCEDT and HRM changes answer 302 to a page address or show the page, no longer 303; `Pragma: no-cache` is gone from pages that set it
   themselves; an unreadable number, outcome or status is 400; a missing `alertId` or `mappingId` is 400; `retrySkipped` at `/admin/TriggerHrmPoll` is 400; an HRM bean that cannot be created is the 500 page with an
   incident number (was 503 or a sentence on the page); HRM administration outside Ontario is 404 for everybody (a user without the right got 403).

Traps:
- `scripts/mcedt-mailbox-outbox-playwright-checks.js` must never reach the Ministry. A new address below `/mcedt/` that stays in the house is added to `scripts/fixtures/mcedt-local-addresses.json`;
  `McedtLocalAddressesUnitTest` compares the list with the route table. Look for guards of this kind also in the checks of OLIS, eReferral, HRM and DHDR before their addresses change: that was not done yet.
- Firewall rule 1322 (`/admin/oneId/settingsSaveDraft`) and 1336 take all core rules from the secrets. A button of the ONE ID settings form that gets its own address with `formaction` sends the secrets as well
  and has to stand in 1322.
- A forward keeps the parameters of the request, so a left-over `method` becomes a 400 at an address that refuses it. A button without `type` beside a script that submits the form submits it twice.
- `AbstractDao.find(Object)` and `find(int)` are two methods: a mock set up with `find(11)` does not answer a service that passes an `Integer`.
- `HrmPageNoticeLoader` keeps its public constructor: `ViewAdministrationIndexController` and `ManageInboxhubController` build it themselves.
- `UploadActionBindingSecurityUnitTest` has a new map `NAME_CHECKED_IN` for controllers whose upload is checked in the class that stores it (`OutboxFile`).

Question for the owner: the menu offers the MCEDT pages only where `billregion` is ON, but they answer in every province. May they take `@OnlyInProvince(Province.ONTARIO)`? Proposal: yes, as a small step of its own.

## Found, not changed

- `integration/mcedt/UploadController`: nothing can fill the upload list of the older interface (`mcedtUploads`), so "remove selected" and "send" have nothing to work on. Retire the older interface?
- `integration/mcedt/mailbox/UploadController`, `OutboxFile`: claim files get the same names every year. A manual upload does not replace the file of last year in ONEDT_SENT: it is sent, stays in the outbox, and the user is told
  not to send it again. The automatic upload replaces it.
- `mcedt/mailbox/*.jsp`, `integration/hrm/web`: texts that exist only in English, as before.
- `/mcedt/openAutoUpload` (`AutomaticUploadController:63`): nothing leads to it. `categoryId` of `/admin/SaveHrmCategory`: no page sends it.
- `integration/dhir` `SubmitImmunizationController:129-133`: the session values it needs are set by nothing, so every submission ends as "not submitted".
