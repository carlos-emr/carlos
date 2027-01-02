# Page servlet package: state and remaining steps

This is about `src/main/java/io/github/carlos_emr/carlos/app/mvc/` ("the package"), `app/MultiReadHttpServletRequest` and
`utility/JsonResponseWriter`. The guide for pages is `docs/web-pages.md`. Two forms of page controller live side by side: the old
form (`@PageController`, `PageSupport`, `@Outcome`) and the standard form (`@Controller`). Steps 1 to 8 can be done now, 9 to 11 only
when the last controller has left the old form.

## State

Finished and in the repository:

- **A page controller uses no other page controller.** `PageControllerUsersUnitTest` now also looks at controllers as users. The 34
  uses that exist are in `src/test/resources/mvc/controllers-used-by-controllers.txt`. The list only gets shorter: whoever moves a use
  away deletes its line. The test fails for a use without a line and for a line without a use. Also deleted: `CurrentRequest`, unused.
- **The unused MockMvc of the tests is gone** (`CarlosWebTestBase`).
- **`JsonResponseWriter` is the one JSON writer**: `write(response, body)` and `write(response, status, body)`. The body becomes text
  before the response is touched, so a body that cannot be written still leads to the error page. `PageDeclaration` refuses
  `ResponseEntity` and `@ResponseBody` when the application starts, and names `JsonResponseWriter` and `ReportPdfResponse` (PDF) instead.

Tests of these three: 12 classes, 270 tests, all passed. Run `PageControllerUsersUnitTest` again after every merge of converted
controllers: each can add or remove a use, and then a line of the list is wrong.

Finished, not yet in the repository, **to be applied first: `frame.patch`** (one file). `PageTarget` states its rules as patterns
instead of loops over the characters. Six million generated texts got the same answers from the old and the new rules, and 400,000
characters do not overflow the stack. Tests on the base of the patch: 13 classes, 424 tests, all passed (`PageViewResolverUnitTest`
holds the cases; `PageRouteTableUnitTest` sends every declared page and forward of the application through the rules).
Proven: the class with its mark compiles in the project, the style check is clean, and its instructions are the same as those of the
class that was tested, which had no mark yet. SpotBugs reported three REDOS findings (nested repetition) on the class without the mark;
every repetition is possessive, so the pattern stays linear, and the class now says so in `@SuppressFBWarnings`.
**Not proven: that SpotBugs is silent with the mark.** That run was stopped before it started. Run it once after applying the patch:
`mvn -DskipTests -Pspotbugs,skip-dependency-lock compile spotbugs:spotbugs` (`docs/static-analysis-workflows.md`). If the three findings are still there, the mark does not reach the static patterns: create them in a method and mark that, as
`CdsClinicalNormalizationService.writtenQuantityPattern()` does. The findings are only reported; no check fails because of them.

## Not finished

- **The JSON writers of the modules.** Three others are still in use and go when their controllers are converted: `form/JSONUtil`
  (27 calls in controllers), `OlisWebReplies.writeJson` (36 calls, 7 controllers), `DhdrWebReplies.writeJson` (8 calls, 4 classes).
  Nothing is lost with them: `ResponseDefaultsFilter` already sets `nosniff`, `Referrer-Policy` and `no-store`. The OLIS and DHDR
  writers also escape `<`, `>` and `&`; no script needs that, they all read `response.json()` and write text nodes. Tests that pin the
  escapes and change with them: `DhdrWebRepliesUnitTest`, `OlisWebActionsUnitTest`. Dates stay numbers in the shared mapper, because
  `RxPharmacyController` and others send entities with a `java.util.Date`.
- **One class for failures** (step 1). `PageFailures`, `PageView`, `PageViewResolver` and `PageFault` exist as drafts (folder
  `drafts/frame`), **never compiled** against the project. Missing: the servlet, the configuration, `PageRoute` and the tests.

## Next steps

Behaviour stays the same, down to status, headers and the text of log lines. Name every difference in the pull request.

**0. Apply `frame.patch`**, run `PageViewResolverUnitTest` and `PageRouteTableUnitTest`, and SpotBugs once (see State).

**1. One class decides and sends the answer to a failure.** Today `PageExceptionResolver` decides and `PageDispatcherServlet` sends.
- Goes: `PageExceptionResolver`, `DispatchView`, `OutcomeView`, `renderIncluded` and the sending of failures in the servlet.
- Comes: `PageFailures.answer(request, response, handler, failure)`, a plain class. It is no `HandlerExceptionResolver`, because it has
  to throw: a closed connection and a half-sent file leave as exceptions. The servlet calls it from `render` and from
  `processHandlerException`, where `BrowserPolicyInterceptor.reportOnly` stays before it (Spring calls no `postHandle` after a failure).
- Order of the decision: session ended, malformed parameters, the controller's `@ExceptionHandler`, refused upload (400 with reasons),
  a status that Spring knows or an unreadable request (`sendError` without the text), refusal (403), busy report server (503), fault
  (500). The files of the form are withheld before an `@ExceptionHandler` is asked: Spring looks among them for each argument and would
  meet the refused file again. A failure whose causes run in a circle is not shown to Spring, which would never come to the end.
- Sending: inside an include in place; if nothing has left, the response is emptied together with the headers of the file, and the page
  is shown, or `sendError` if the stream is already open; if a part of an HTML page has left, the error page is added to it; if a part
  of a file has left, the connection is cut. The failure is logged once, before the response is emptied.
- `PageView extends InternalResourceView` puts the values of the outer page back after an include. It must name its content type:
  Spring's default for an include is ISO-8859-1, and `FormTransportContainer` reads the character set.
- `PageRoute` becomes `(handler, Map<String, View> outcomes, String failurePage)`. The bean `handlerExceptionResolver` becomes Spring's
  `ExceptionHandlerExceptionResolver`. The `FlashMapManager` of our own, which only refuses, becomes Spring's
  `SessionFlashMapManager`; that one creates no session for reading.
- `PageFault` with `@ExceptionHandler(PageFault.class)` gives a standard controller its own page for a fault. Look first whether the
  class is already there; another line of work has it too.
- Open: the drafts ask `WebUtils.isIncludeRequest` (address), the present code `PagePath.isIncluded` (servlet path). Tomcat sets both;
  `PageDispatcherServletUnitTest.shouldIncludePage_whenRequestIsIncluded` sets only the servlet path and has to set the address too.
- Restoring values by hand can become Spring's `cleanupAfterInclude` only when the start page is chosen by its controller:
  `providercontrol.jsp` still reads values that its include has set.
- Must follow: `scripts/consult-config-native-callers.test.js:52` (reads the source of the old class), `package-info.java:23`,
  `docs/spring-mvc-migration.md:220`, the comments in `errorpage.jsp`, `securityError.jsp`, `uploadRejected.jsp`,
  `billingFileWriteError.jsp`, `billingValidationError.jsp`. `scripts/lib/server-log-baseline.tsv:57` names the frame
  `DispatchView.render`; it becomes the first CARLOS frame of a real trace, with a line in
  `scripts/fixtures/server-log-signatures-2026.08.txt` (`scripts/deb-server-log-audit.test.js` compares the two).
- Tests: `FailedAnswersIntegrationTest`, `PageExceptionResolverUnitTest` (gets the new name), `PageDispatcherServletUnitTest`,
  `PageServletTomcatIntegrationTest`, `NestedForwardIntegrationTest`, `RefusedInputPageUnitTest`, `PageServletConfigurationUnitTest`.

**2. All start-up checks in `PageDeclaration`.** The checks of the marks move there from `AccessInterceptor`, with the same messages;
`AccessInterceptor.mark` stays. The check of `@ExceptionHandler` methods moves from the loop over bean names in the configuration to
`PageHandlerMapping.processCandidateBean`. New: an argument may carry only `@RequestParam`, `@PathVariable` or `@ModelAttribute`.
Anything else, `@Valid` above all, is refused, because nothing would act on it. `MethodSecurityConfig` **stays**: without it a
`@PreAuthorize` on a service would do nothing and nobody would notice. Tests: `AccessInterceptorUnitTest`, `StandardControllerUnitTest`,
`PageHandlerMappingUnitTest`.

**3. One type for a refused upload.** `MultipartParts.RefusedBodyException` goes into `UploadRefusedException`, with its cause. Keep the
arguments `Serializable`, the list copied and no field `transient` (`MultipartRequestUnitTest`), and the log text of `FormTexts`.

**4. Small ones.** `IncidentLog`: one private method for the incident number and one for "in action X (GET) provider=N"; the four lines
stay letter for letter, because scripts read them (`scripts/lib/installed-fault-events.js`, the log audit). `BarePage` is asked from the
handler method, directly on it as today; then `BrowserPolicyInterceptor` and `LanguageInterceptor` need no mapping.

**5. One upload parser, in a package of its own.** `getParts()` in `MultiReadHttpServletRequest` uses Tomcat's internal parser and reads
the form a second time; it is to use `MultipartParts`. The reader then gets a package outside `app.mvc`, which ends the circle between
`app` and `app.mvc.upload` (`CarlosCsrfGuardFilter`, `MultiReadHttpServletRequest`, `MultipartRequest`). The callers are
`DocumentUploadServlet` and `DocumentTeleplanReportUploadServlet`; they stay servlets, and the second looks for `UploadRefusedException`
as root cause. Keep the limits (50 MiB, 256 files, 256 fields, 10 KiB of headers) and that temporary files are deleted when a request
fails. First write a test of both uploads in a real container (`PageTomcat`).

**6. Features leave the general package.** `@OnlyInProvince` is done; `BcBillingProvinceInterceptor` goes when its pages carry it.
- ONE ID: `OneIdProviderChangeInterceptor` and `@ChangesProvider` move to their module, the interceptor as a `MappedInterceptor` bean.
  It must send its notice **after** the page has run, because the pages write the provider, and also when the page fails. So it stays an
  `afterCompletion`; an advice or `postHandle` would lose that. Today it is last in the list, so its `afterCompletion` comes first; as a
  mapped interceptor it is first, its `afterCompletion` comes last, and it also runs for requests refused before their controller. Both
  are harmless today: no other interceptor has an `afterCompletion`, and a refused request has scheduled nothing. Pin both in a test.
  `PageServletConfigurationUnitTest` holds the list of interceptors.
- Busy report server: a `@ControllerAdvice` in `report`. Same answer: its log line, `ReportBusyNotice.ATTRIBUTE`, the failure page of
  the handler, status 503.

**7. True reasons in the comments.** Wrong or old: `PageViewResolver` (Spring adds no model for a `redirect:` name),
`PageDispatcherServlet` (view names and a model exist), `form/package-info.java`, `upload/package-info.java`, `LocalAddress`,
`PageHandlerMapping` on OPTIONS (with Spring's CORS chain off, a pre-flight request would run the real handler), `MethodSecurityConfig`
and `applicationContext.xml` (see 2). Missing: why no `@EnableWebMvc` (it can only add argument resolvers, the list here is closed); why
uploads are wrapped in `service()` and not by a `MultipartResolver` (it is asked only when `doService` already has the request); why
`PageServletFixture` does not use MockMvc (it always makes a dispatcher servlet of its own).

**8. Test helpers.** `ReturnedNames` must fail on what it cannot follow: `PageRouteTableUnitTest` ignores `computed()`. `form/Forms` and
`form/FormFields` become one class. `PageRoutes.Route` builds and calls controllers; new tests call the constructor and the handler, or
use `PageServletFixture.with(rights, Type.class, supplier)` for address, right and form. About 165 test methods only ask
`DeclaredMethods.refuse`. They can go as soon as `WriteAddressUnitTest`, which asks every POST-only address, is there. Other tests call
it as well (212 calls in 166 files), so look at each.

**9. When the old form is gone.** `PageSupport`, `@Outcome`, `PageRoute`, `PageRequests`, `getHandler` in the servlet and most of
`FormInterceptor` go. **Two duties of `FormInterceptor` must stay**, in an interceptor of its own: files are offered only to a handler
that takes them, also after a forward; and a form that did not arrive whole is refused for every handler, also one without files, which
would take the missing fields for empty ones. It runs after the right was asked.

**10.** `/form/*` (`ViewFormController`) is the only address with a wildcard. The rules for wildcards in `PageHandlerMapping` go once
every form has an address of its own.

**11. Last, one commit that only renames:** the package gets subpackages and plain names. Nothing else in it, or nobody can review it.

Decided against: removing the two report-only headers (`docs/security/content-security-policy.md` describes them as a first stage).
Undecided, for the owner: the choice of language that no page offers (`LanguageInterceptor`). It stays until then.

## Found, not changed

- `app/MultiReadHttpServletRequest.java:266`: `getParts()` reads every form with files twice (step 5).
- `form/JSONUtil.java`: closes the writer itself and only logs an `IOException`.
- `WEB-INF/jsp/provider/providercontrol.jsp:160`: display modes that name deleted pages (known, #4541).
