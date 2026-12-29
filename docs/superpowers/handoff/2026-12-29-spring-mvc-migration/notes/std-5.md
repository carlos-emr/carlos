# Notes: standard form for the controllers that stay alone

A controller in the older form carries `@PageController`, extends `PageSupport` and returns names of outcomes that
`@Outcome` turns into pages. In the standard form it is a `@Controller`, one object for all requests, and the handler
returns the page (`"admin/clinicAdmin"`, `"redirect:/…"`, `"forward:/…"`) or `null` when it has written the answer.
Three groups of classes, and three ways to get there:

| Group | Classes | Way |
|---|---|---|
| have operations behind `?method=` or belong to one of the module plans | `tools/std/by-hand.txt` (401) | by hand, with the module |
| one-page classes that are joined to a controller of their feature | `tools/std/groups.tsv`, `grouped.txt` (325) | by hand, see `tools/std/GROUPING.md` |
| stay alone | `tools/std/pass2-program.tsv` (253) and `pass2-left.tsv` (20) | the program `tools/std/pass2.sh`; the 20 by hand |

## State

Finished before and in the base: every handler declares its right and its HTTP methods (1,214 handlers: 1,052 with
`@RequiresPrivilege`, 146 with `@RequiresSignIn`, 16 public; 661 `@GetOrPostMapping`, 352 `@PostMapping`,
201 `@GetMapping`).

Two patches, the second on top of the first:

**`std-1-page-fault.patch`**, finished, its tests not yet run on the final base. A standard controller can show a page of its own for a failure: an
`@ExceptionHandler(PageFault.class)` names it; status, incident number and log entry stay those of the general error
page. It replaces `@Outcome(onFailure = true)`, which the older form had for it. Described in `docs/web-pages.md`,
"Errors"; tested in `PageExceptionResolverUnitTest`. The test helpers `PageRequests`, `executeAction` and
`JspRenderServer` take standard controllers with it. On the final base main code and tests compile (0 errors). Its tests ran
on an older base only, together with the second patch, see below.

**`std-2-state-free-controllers.patch`**, finished, its tests not yet run on the final base. It removes what kept the program from converting about 40 classes:

- the boxes of the chart (`EctDisplayController` and its 23 subclasses) take the user from an argument, and the base class
  has the page for a failure; loggers and texts are final;
- `ViewAppointmentWriteController` and `ViewEditAppointmentWriteController` are finished `@Controller` classes.
  `/appointment/appointmentaddrecordcard` takes only POST by its declaration; before, its JSP refused GET, with the same 405;
- the pages around the sign-in need no base class, so `BaseLoginPageViewController` is gone;
- in nine classes the handler names its answer itself, where a helper or a second method did.

On the final base main code and tests compile with both patches (0 errors), and both generated tables fit. The tests ran on an
older base only: 32 classes with 914 tests, none failed. Among them are `PageExceptionResolverUnitTest`,
`PageRouteTableUnitTest`, `PageControllerWiringUnitTest`, `ReturnedOutcomesUnitTest`, `ControllerStateUnitTest`,
`StandardControllerUnitTest`, `MutatorActionGetRejectionContractUnitTest` and the tests of the appointment, sign-in, ONE ID,
eForm and dashboard pages. Not run with these patches: the tests of the chart boxes, the complete suite, Checkstyle and a browser.

## Not finished

- **The program has not run on the final base.** It ran on earlier states of the same code; in its last run it converted
  nothing, because it counted the constructor of `PageSupport` as a use of that class. That fault is repaired (`decide()`
  in `Std2.java`); the repair compiles and has not run. So read the first result with care. `pass2.sh` itself is a new
  wrapper for a plain clone with Maven: its syntax and the sources are checked, a whole run is not.
- **The tests of the 253 classes** still expect names of outcomes. `pass2.sh … tests` changes most of them. In an earlier
  run over 184 classes 50 of about 4,300 tests were left; most needed another page name or another argument.
- **The names of the handlers** (`execute`, `unspecified`) are pass 3, `pass2.sh … names`. That program has never run on
  the whole code. It prints a table first; read it by eye.

## Next steps

1. Apply both patches first: the program relies on `PageFault` and on the changed base classes. They meet the other
   patches of the handover in a few lines of `ReturnedOutcomesUnitTest`, `JspRenderServer`,
   `InheritedHandlerLogPrivacyUnitTest`, `docs/web-pages.md` and `DemographicUpdateController`. `page-routes.tsv` and
   `page-data.tsv` are generated: at a conflict take one side and write them again with
   `mvn test -Dtest=PageRouteTableUnitTest,PageDataUnitTest -Dcarlos.updateRouteSnapshot=true` (it fails once by design).
2. Run `tools/std/pass2.sh <clone> main`. It takes about ten minutes and commits nothing. It leaves out every class of
   `by-hand.txt` and `grouped.txt`, and every class that is `@Controller` already. `run/p2/stays.tsv` says what it left
   and why; compare with `pass2-left.tsv`. A class that somebody has begun to change on a branch: add its full name to
   `by-hand.txt` before the run. On 29 December only `demographic.patch` (`DxSetupResearchController`,
   `DemographicUpdateController`, `DemographicExportController`, `ViewSharedOutcomesDashboardController`) and the contact
   addresses (`EctDisplayContactsController`) changed classes that the program converts: apply these patches first.
3. Read at least 60 of the changed classes. Look for a handler that got a parameter `String page` although it serves one
   address, for comments that speak of outcomes, and for a `return null` behind an answer that is not written.
4. `pass2.sh <clone> tests`. Then run the list tests: `PageRouteTableUnitTest`, `PageDataUnitTest`,
   `PageControllerWiringUnitTest`, `ReturnedOutcomesUnitTest`, `StandardControllerUnitTest`, `ControllerStateUnitTest`,
   `PageControllerUsersUnitTest`, `MutatorActionGetRejectionContractUnitTest`. The last column of `page-routes.tsv` before
   and after must name the same pages; `pages.py <old routes> <old names.tsv> <new routes> <new names.tsv>` compares them
   from the class files (`Names.java` writes the second and fourth file).
5. Run the tests of the changed classes with `rt/RunT.java` (first argument a file with test paths, second the table of
   failures) and give that table to `pass2.sh <clone> failed <table>`. It changes an expected name only to a page that
   the converted handler can return. What is left, by hand.
6. The 20 classes of `pass2-left.tsv` by hand; its last column says how. Nine of them have a page of their own for a
   refused upload: `@ExceptionHandler String refused(UploadRefusedException refused, PageMessages messages)`. It is only
   allowed on a handler with `@RequiresPrivilege`, because the right has to be checked before a page of the feature is shown.
7. `hand2/bases.py <clone>` removes `BaseProviderViewGateController` and `AbstractPreventionGateController`. Run it only
   when no class of the group "joined" extends them any more (31 on the final base): it simply cuts the `extends`, and a
   class in the older form would lose `SUCCESS` and the messages with it.
8. `pass2.sh <clone> names`, then `names write`. `names3.tsv` holds the decided names. Names stand as text in
   `ReturnedOutcomesUnitTest`, `DemographicExportExecuteUnitTestBase`, `AddEFormControllerExecuteEformLinkTest` and
   `FaxControllerMethodGateUnitTest`.

Decisions already made, and traps:

- A class that keeps something of a request stays `@PageController` as a whole until it is repaired; never half.
  `ControllerStateUnitTest` stops a `@Controller` with a field that can change.
- A right that is only checked for one patient is not declared with `@RequiresPrivilege`; the check stays in the handler.
- A page that a forward or an include leads to must take GET, HEAD and POST (`@GetOrPostMapping`).
- Texts for class comments are in `hand2/classdoc_texts.py`, for comments inside in `hand2/inner_texts.py`; two of them
  find no place any more (`MsgViewPDFAttachment`, `MsgPreviewPDF`): place them by hand or drop them.
- `AppointmentEditConflict.refuse`, `PhoneFormErrors.refuse` and `EFormSavedRenderResponse` return names of outcomes, because
  classes of two groups use them. They become `void` with their last user in the older form.
- Tests: call the constructor and the handler for logic, `PageServletFixture.with(rights, Type.class, () -> …)` for address,
  right and form. Tests that only call `DeclaredMethods.refuse` go: `page-routes.tsv` holds the same.
- Coverage floors under `scripts/coverage/floors` carry the path of a class: delete the floor with the class.

## Found, not changed

- `integration/oneid/session/PrimarySessionCompletionService.java:602`: `resolveLandingTarget` is private and has no caller.
- `integration/oneid/session/PrimarySessionCompletionOutcome.java:109`: `pendingFacility` has no caller. So every branch for
  `PENDING_FACILITY` is dead, and the landing target is always `"provider"` (also in `login/Login2Action.java:1446`).
- `prescript/pageUtil/RxChoosePatientController.java:105`: `"error.html"` is the start value of the answer, and no outcome has
  that name. Eight other places of the prescription module redirect to `rx/error.html`, which exists.
- Comments that no longer fit: `encounter/oscarMeasurements/pageUtil/EctMeasurementsController.java:155` ("Comparison of the
  HTTP method"), the class comments of `security/CarlosMethodSecurity`, `providers/gate/ViewProviderControlController` and
  `providers/gate/BaseProviderEncounterGateController`.
- `page-routes.tsv` shows `on-failure:error on-failure` for the 23 boxes of the chart after the second patch: the new handler
  in `EctDisplayController` and the old `@Outcome` stand side by side until the program has removed the outcomes. Both lead
  to the same page.
