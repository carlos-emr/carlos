<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Rules for the code

For somebody who knows Spring but not this work. How a page is written stands in [`docs/web-pages.md`](../../../web-pages.md): read
it first. This page adds only what matters while the old form and the new one stand side by side, and what has been decided for all
modules. Where texts disagree: the code of `app/mvc` and `docs/web-pages.md` come first, then this page, then
[answers.md](answers.md), then the plan of the module, then its table.

## 1. Two forms side by side

Until the last class is converted, both work. Nothing new uses the older one.

| Older form | Finished form |
|---|---|
| `@PageController`, `extends PageSupport`, a new object for each request | `@Controller`, one object for all requests |
| `@Outcome(name = "x", view = …)` and `return "x"`; `SUCCESS`, `NONE` | `return "admin/page"`, `"redirect:/…"`, `"forward:/…"`, `null` |
| fields and setters, `@FormField`, `@PageAttribute` | arguments of the handler, a `record XxxForm`, `Model` |
| `UploadReceiver`, `UploadedFile` | `MultipartFile` |
| `PageRequestContext`, `SpringUtils.getBean(…)`, `@Autowired` fields | arguments (`LoggedInInfo`, `HttpServletRequest`), constructor |
| `@Outcome(onFailure = true)` | `@ExceptionHandler(PageFault.class)`, see the patch `std-1-page-fault` |

- A finished class has no `execute`, `final transient`, `serialVersionUID`, `SpringUtils`, static look-up of a bean, `@Autowired` member,
  `new XController()`, name `…2Action` or sentence about Struts.
- A class is converted as a whole or not at all. Look at every field, static ones too (`SimpleDateFormat`, collections, caches): one
  object now serves all users at the same time. `ControllerStateUnitTest` stops a `@Controller` with a field that can change.
- `ObjectProvider<T>` is for a bean that may be missing, is made late or is made anew each time (`DemographicExportHelper`,
  `OhipClaimFileService`, `exportQueryHandler`).
- When the last class is converted, these go: `PageSupport`, `@Outcome`, `@PageController`, `@PageAttribute`, `PageRoute`, most of
  `FormInterceptor`, and the test helpers `PageRequests.answer`, `PageRequests.call` and `executeAction`. Two duties of `FormInterceptor` stay, in
  an interceptor of its own: files are offered only to a handler that takes them, and a form that did not arrive whole is refused.
  Then `scripts/lint/check-no-struts.sh` looks for the old names too.

## 2. A controller is a feature

- At most about 15 handlers or 600 lines, handlers in the order in which a user meets the pages. The name says the feature in words of the
  domain: no `Page` or `Pages`, digits, `New`, `Ex`, `Impl`.
- One-page classes join the controller of their feature. The table is `drafts/group/controller-table.tsv`. No bag of unrelated pages. The
  packages `clinical.gate` and `common.gate` disappear.
- The right stands on the class only if all handlers need exactly the same one.
- A handler reads like a recipe: check, get, call the service, answer. About 40 lines at most, and no flag that switches between two
  operations.
- Not more than needed: no interface with one implementation, no helper for one caller.
- Models: `BillingCodeSearchController`, `ThirdPartyAddressController`, `LoginRecordController`. Not as models: `DxResearchController`,
  `RxPharmacyController`; they were finished before these rules.
- A test class for each controller: the rights of all handlers in one parametrised test (`DeclaredRights.assertNeeds`), then the behaviour with
  plain arguments; `PageServletFixture` only where the address, the right or the form is the question.

## 3. Controllers do not call controllers

`PageControllerUsersUnitTest` keeps the list of the uses that are left (`src/test/resources/mvc/controllers-used-by-controllers.txt`).
It only gets shorter: whoever moves a use away deletes its line. The shared part goes into a service, a loader or a resolver:

| Module | Left |
|---|---|
| Billing BC | `BillingSaveBilling.rejectExpiredBillingSession`, `ViewReceivePayment.manualPaymentTypes`, `ViewBillingCorrectionValid.invoiceNumber`, `BillingCreateBilling.patientsWcbForm`, `BillingBCSetup.handOver` |
| Billing Ontario | `ViewBillingOnHistory.auditPatientNumber`, `.auditHistoryRead`; `BillingDeleteWithBillNo.deleteBillingByBillNo` (runs inside the transaction of the new bill: write the test for the common rollback first) |
| Chart | `CaseManagementView.resolveLiveRoleCsv`, `EctIncomingEncounter.setEncounterAttributes`, `EctDisplayForm.edited` |
| Documents | `NativeFormSave.receipt`, `FrmSetupForm.requireFormId` |
| Integration | `ViewEReferralSettings.fillPage`, `ExecuteOlisQuery.patientQuery`, `ViewSmartClients.fillPage` |
| Prescriptions | `RxWriteScript.setRenderedCards`, `.stageNewCard` |

## 4. One address for each operation

No parameter chooses an operation (`method`, `action`, `dispatch`, `operation`, `submit`, the name of a button).

- The new address stands in the same directory and is the old name with the operation behind it: `/admin/ManageClinic?method=update` becomes
  `/admin/ManageClinicUpdate`. All names were checked together, so change none alone.
- The old address keeps what it did WITHOUT the parameter, and refuses the parameter with 400 (`params = "!method"`; `method!=x` where other
  values stay). An address without a useful answer of its own disappears (404).
- The plain save takes the old address if the name already says save, update or add and the request without the parameter did nothing.
  Then it is POST only.
- A value that is data (a filter, a sort order, the kind of a report) is no operation and stays a parameter.
- Frozen addresses (`tables/frozen.tsv`: installed eForms, outside systems, stored settings) keep the parameter. One small handler forwards
  to the address of the operation: `@RequiresSignIn("forwards to the address of the operation, which checks the right")`.
- Of two addresses with the same handler, `name` and `name2`, the plain name stays. A single name with a digit (`printPdf2`,
  `ViewPreview2`) stays.
- Chart and ChartSpace, `rx` and `carlosrx`, the old schedule and the new one are no duplicates.
- An address goes for good only by a decision of its own: #7034 with its constraints, `tables/gone.json`, and the table "Addresses that
  go" in `docs/spring-mvc-migration.md`. A function without a button stays and is listed. A branch that nobody can reach goes, with its tests.
- What the release line decided stays: the retired prescription editor, the five `/rx/` addresses of #5340, `/encounter/SaveEncounter2`
  until #5599.

**HTTP methods.** Everything that changes something is `@PostMapping`. Look at every `@GetOrPostMapping` once more when the class is
touched: only links and other GET callers, and no POST handler that forwards to it → `@GetMapping`; only a form with POST →
`@PostMapping`; both, or unclear → it stays and must not write. `/provider/CppPreferences` (save) and `/CaseManagementEntry` (cancel) get a
POST-only address first. `HttpMethodGuardFilter` and `MutatorActionGetRejectionContractUnitTest` go after the last module (`notes/filter-out.md`).

**Rights** stay exactly as they are; only the place changes. A change of a right is a decision of the owner, and what you find about access is told to the owner (known so far: [security-findings.md](security-findings.md)). In the handler the check of a right comes before
`problems.hasErrors()`. A check that writes an audit row or refuses in a form of its own stays in the handler:
`@RequiresSignIn("asks for _x itself and records the refusal")`.

## 5. All callers in the same commit

- Links and redirects; forms with a hidden field or a named button → `action` and `formaction`. If a field is NAMED `action`, use
  `form.setAttribute('action', …)`.
- Scripts: one whole address as text for each operation, never put together from parts. A search has to find it.
- Java: forwards, `LocalAddress`, addresses in e-mails, JSON and PDF. Answers of the REST interface keep their text letter for letter.
- Tests, browser checks, documents, firewall rules.
- Some browser checks keep a test away from an outside system (MCEDT, SRFax, OLIS, Teleplan, e-mail, eReferral) and recognise it by its
  address. Change them in the same commit and prove that they still stop the request.
- Nested field names (`caseNote.note`) become flat together with their page.
- A form with several buttons sends all its fields to each of them, so every one of these addresses needs the same firewall rules.

## 6. Lists that need every new address

`docs/web-pages.md` has the list "Other lists that name addresses". Also look at:

- nginx and `carlos.properties` (`WAF_RATE_LIMIT_PATHS`, `RA_FORWORD`, `TA_FORWARD`);
- `RateLimitFilter`, `UserActivityFilter`, `CdsImportMaintenanceFilter`, `CrossOriginOpenerPolicyFilter`, `ResponseDefaultsFilter`,
  `CarlosCsrfGuardFilter`, `Owasp.CsrfGuard.properties`, and in `web.xml` `LogoutBroadcastFilter` and the privacy filter;
- `UnauthenticatedRejectionResolver`, `carlosrx/RxPageResolver`, `messenger/pageUtil/MsgPdfAttachmentResolver`.

**Firewall.** Exact names in the same rules, no wildcard at the end; an address that is gone leaves the rules. The exact lines for each module are
in `tools/waf/<module>.md`, how to check them in `notes/firewall.md`. A name that is missing gives 403 on packaged servers only, and
the text that somebody typed is lost.

**`src/test/resources/mvc/moved-operations.tsv`** (read by `MovedOperationsUnitTest`): five columns separated by tabs, sorted by the first two:

1. the old address;
2. `parameter=value`; `x=(any)`: the parameter only has to be there; `x=(label)`: there and not empty; `x=`: there and empty;
3. the new address;
4. `kept` if the old form still works, otherwise `-`;
5. firewall: `-` (no rule names the old address), `same` (the same rules name both), the numbers of the rules, or the reason why none is needed.

**Written by a tool, never by hand:**

| File | Command |
|---|---|
| `mvc/page-routes.tsv`, `mvc/page-data.tsv` | `mvn test -Dtest=PageRouteTableUnitTest,PageDataUnitTest -Dcarlos.updateRouteSnapshot=true` (the run that writes fails, the next one passes) |
| `mvc/unfinished-writes.txt`, `mvc/classes-that-fetch-beans.txt` | `mvn test -Dtest=ControllerWritesUnitTest,BeanLookupsUnitTest -Dcarlos.shortenLists=true` (takes off what is done; a new line is repaired in the code). Another name for a class or method: `-Dcarlos.renameInLists=true` (that run fails and prints both, the next one passes), and compare them. Merge: keep the lines that both sides have, then run the test (`docs/web-pages.md`, "Writes") |
| `policy/jsp-raw-scriptlet-baseline.txt` | `mvn test -Dtest=JspOutputEncodingPolicyUnitTest -Dcarlos.jspRawOutput.writeBaseline=true` |
| owners of the database tables | `java scripts/ci/io/github/carlos_emr/carlos/ci/PersistenceOwnership.java --generate` |
| integrity values of scripts | `node scripts/chart-script-integrity.js --write`, `node scripts/sync-master-record-integrity.js --write` |
| `docs/cds-spec-review.json` | read the class, add a sentence to `reviewNotes`, then `tools/push/cds-hash.py <clone> --write` |

Read the difference each time. In files that many branches change (`moved-operations.tsv`, rule 1099, message files) change only your own
lines and keep the order. Never edit `database/mysql/migration/**`.

## 7. How far to repair

- **Repair every proven defect that you find**, also one that is older than the migration or has nothing to do with it (owner, 31 December 2026; [SCOPE.md](SCOPE.md) has the
  limits). Proven means a failing test, a request with a wrong answer or a line that can only be wrong. Do not go looking outside your work. Each repair is a commit of its own, has a test that was seen failing first, and an entry in the list of differences ([differences.md](differences.md)).
- What [SCOPE.md](SCOPE.md) names is done in this pull request, whatever its size, in the step that SCOPE.md gives it.
- A defect in code that somebody else is changing goes to that person with file, line and proof. What may be intended, or needs a closed directory, a broader right or another
  contract, is a question for the owner with a proposal.
- A handler does not write through a DAO, nor through an old helper class that fetches its DAO itself (SCOPE.md, row 11): that class becomes a service first. Each write is a method of a service with `@Transactional`, and writes that belong together are one method.
  `Login2Action` keeps its name until its contract with carlos-ctl has moved.
- Code that you do not touch stays as it is: no reformatting, no renaming on the way.
- **Access:** no check is added for a single patient, and a right for a role is added only after the three questions in [SCOPE.md](SCOPE.md), "Access stays by role". The report names
  every right that a page asks now and did not ask on the release.

## 8. Tests

- As in the guide. No test for a wrong HTTP method: the route table holds the methods, and `WriteAddressUnitTest` asks every POST-only address once
  the patch `filter-out` is in.
- Adapt an old test, never weaken it. One reason to fail for each test. Shared builders instead of copies.
- For each portion run its own tests and these:
  `PageRouteTableUnitTest PageDataUnitTest PageControllerWiringUnitTest PageControllerConstructionUnitTest PageControllerUsersUnitTest
  MovedOperationsUnitTest ReturnedOutcomesUnitTest ControllerStateUnitTest ControllerWritesUnitTest TransactionDemandsUnitTest BeanLookupsUnitTest DeclaredRightsUnitTest PageRoutesUnitTest
  MutatorActionGetRejectionContractUnitTest HttpMethodGuardFilterUnitTest JspOutputEncodingPolicyUnitTest JspMessageListEncodingPolicyUnitTest`,
  Checkstyle, and the Node tests that name a changed file.
- **A portion that changes a page, a form or a script runs its Playwright checks against a server** (`scripts/playwright-suite.json` names them). `node --check` proves only the
  syntax. Look for every selector, field name, button and function that you change in `scripts/`, not only for the address.
- The comparison with the version before (`notes/golden.md`) needs a line for every deliberate difference in `tables/later/<module>.tsv`. The line names
  what differs. A line that allows anything in the body hides mistakes.

## 9. Details

- JSON only through `JsonResponseWriter`, PDF only through `ReportPdfResponse`.
- A number in a form record is an `Integer`; if it is missing or unreadable it is `null`. A number that is required is a `@RequestParam int`: then
  the answer is 400.
- A flag is true only for the text `true`: a box to tick needs `value="true"`.
- A handler names its fields. `Map`, `MultiValueMap` and `HttpSession` are no arguments; `PageDeclaration` refuses them at the start. Fixed names go into a
  form record (`ReportProvidersForm`). Numbered names that a page really needs are read by one small static method of a record, which names its pattern and
  is tested (`BillingFormServiceCodeInput.read`). See `docs/web-pages.md`, "A handler names its fields".
- A form of a CARLOS page changes its field names together with its page. Old names are kept only for a proven caller outside, with its contract test.
- A page that replaces a stored list also sends one empty value of that name. A save without that field is refused with 400, and what is stored stays. A
  single box that is missing still means "off", and for a caller outside CARLOS a missing field keeps the meaning that it has today.
- `@RequestParam List<…>` is `null` when nothing is sent: `required = false` and a check for `null`. A `List<String>` or `String[]` divides a single value
  at its commas; where a value may have one, use `request.getParameterValues`.
- Take the language from the argument `Locale`, not from `LocaleContextHolder`.
- `AbstractDao` has `find(Object)` and `find(int)`. A mock has to stub the one that the code calls.
- While `HttpMethodGuardFilter` is there, a page that is opened with GET must not have a name that begins with add, save, delete, remove, update, submit,
  cancel or close.
- Marks for the analysers (`NOSONAR`, `@SuppressFBWarnings`, exclusions in `pom.xml` by file) move with their code. Frequent findings: S2441, S2095,
  S2259, S5145, S3752, S1751.
- A comment gives the reason, not the history: nothing about Struts, no "now" or "no longer". The Javadoc of a class has one to three sentences.
- A new file: `AGPL-3.0-or-later`. A file with moved code keeps the notices of its source and `GPL-3.0-or-later`. Never change a file that
  is GPL-2.0-only.
- A commit does one thing and says why. `Signed-off-by` on every one.

## 10. Before the pull request leaves draft

1. All rows of [SCOPE.md](SCOPE.md) proven, all modules merged, the older form removed, `HttpMethodGuardFilter` removed.
2. Numbers of the rows in `docs/spring-mvc-migration.md` set once, in one go.
3. The lower limits `PageControllers.AT_LEAST` and `PageRoutes.AT_LEAST` in the tests adjusted to the new numbers.
4. Comments and documents that describe something that is gone (`notes/words.md`).
5. One way to build a controller and to send a request in tests.
6. Coverage floors and the inventory of the Node tests written anew (`notes/join.md`).
7. The final comparison of both versions (`notes/golden.md`), the browser checks and the packages (`notes/packages.md`).
8. A review against sections 2, 3 and 9 of this page. Renames in the framework last, in a commit of their own (`notes/frame.md`).
