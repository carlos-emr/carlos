# Notes: review rounds 3 to 6, page servlet

## State

Finished, tested and in the base. One commit per group, found by its first line:

| Findings of the reviewer | Commit | Tests |
|---|---|---|
| 5086852758, 5086852778, 5086852783, 5086852792, 5086852804, 5086852864 (uploads) | fix(web): read the header and the names of a form with files strictly | `MultipartBoundaryUnitTest`, `CarlosCsrfGuardFilterMultipartIntegrationTest`, the tests of the two upload servlets |
| 5086852812, 5086852818, 5086852858, 5087280546 (arguments, form objects) | fix(web): read arguments and form fields only as types of a closed list | `FormBindingUnitTest`, `StandardControllerUnitTest` |
| 5086852849, 5086852872, 5086852877, 5086852889, 5086852902, 5086852907 (marks, page names, OPTIONS) | fix(web): check the marks, pages and OPTIONS answers of all page handlers | `PageHandlerMappingUnitTest`, `PageViewResolverUnitTest`, `StandardControllerUnitTest` |
| 5086852770 (own page before the right) | fix(web): end four pages after they have sent the user away; fix(web): show a page for refused input only where its right was asked before | `ReportByTemplateLayoutJspIntegrationTest`, `ErrorListPagesJspIntegrationTest`, `RefusedInputPageUnitTest` |
| 5087721475, 5087915614 (language) | fix(web): use one language for a page, its messages and its numbers; fix(web): leave the thread with the language of the server | `PageLanguageJspIntegrationTest`, `LanguageInterceptorUnitTest`, `FormValuesUnitTest` |
| 5087915575 (values on error pages) | fix(web): keep a controller's values off the general error pages | `PageDispatcherServletUnitTest` |
| 5087915625 (`@ExceptionHandler`) | fix(web): let every method for exceptions answer | `StandardControllerUnitTest` |
| 5087915633 (values around an include) | fix(web): keep the values of a page through an include | `PageServletTomcatIntegrationTest` |
| 5087915644 (status of an include) | fix(provider): answer with the refusal of the included address | `ProviderControlIncludedAnswerJspIntegrationTest`, `PageServletTomcatIntegrationTest` |
| 5087915709 (missing text) | fix(web): give back no value for a text that was not sent | `FormBindingUnitTest` |
| 5086852912 (documents) | docs(web): say how a small JSON answer is written | |

The second finding in the body of round 3 (`ReturnedOutcomesUnitTest`): test(web): find answers of standard controllers that lead nowhere. `PageRouteTableUnitTest`
sends the answers of all controllers and of a planted one through the same check: a page, a file or an address that does not exist, or a name that comes from
the request.

Last runs, both on the merged base: the eight test classes around the other commits, 309 passed; `PageRouteTableUnitTest` and `ReturnedOutcomesUnitTest` with the last
commit, 8 passed. Before that a wide run of 362 classes with the change of the language was stopped before its end: what failed until then were tests that asked for
rights in the old place (repaired on the base since), one test that asked for German pages (repaired) and one that needs a chromedriver. The complete suites on
CI are the first complete run of the last commits.

No change was needed for 5086852829: Struts 7.5.1 also filled a property under its name with a capital first letter (measured: 1,304 of 1,306), so
CARLOS keeps doing it. `CaseNote_note` was one of the two that it did not fill, and is not filled here either.

## Not finished

- **5086852837, 5086852844** (coverage floors under `scripts/coverage`, `docs/testing/release-2026.08-node-cases.json`): both records are out of date
  on purpose. They belong to one exact state of the sources, and every further change of a class or of a script test makes them old again. Make them in
  the last step before the pull request leaves draft. The node record: `node scripts/run-node-release-tests.js --output target/node-ci-results.json`, then
  `python3 scripts/ci/generate-node-case-inventory.py --report target/node-ci-results.json --output docs/testing/release-2026.08-node-cases.json --replace`.
  The floors: a complete JaCoCo run, then `scripts/coverage/manage-coverage-floors.py`. The checks run only for `release/2026.08` and `main`, so they
  stay silent on `release/xray`.
- **Language of the older pages**: about 120 places in Java and 220 JSPs ask `request.getLocale()`, which is the first language of the browser even if CARLOS has no
  texts in it. Replace them by `LocaleUtils.resolveBundleLocale(request)` and `${pageContext.response.locale.language}`, after the modules are merged,
  because the same files change there.

## Next steps

1. When the last `@PageController` is gone, these go with it: `WITHOUT_OUTCOME` and the unused names in `ReturnedOutcomesUnitTest`, the outcome part of
   `PageRouteTableUnitTest.answers`, `PageAttributes` and the lines of `PageDispatcherServlet.doService` that remember and restore its values
   (`renderIncluded` stays: it is for the model of a standard controller).
2. `providercontrol.jsp` includes addresses that are its whole answer. When the schedule page is split, a forward or addresses of their own make the
   question of the status disappear, and `IncludedResponse` can go. Two traps: `providerupdatepreference.jsp` answers 400 with its own page (the reasons for
   a phone number), which must stay; and a script that changes a status gets the bare status, without the error page.
3. An `@ExceptionHandler` returns the name of a page or takes the response. A `void` one with only `@ResponseStatus` stops the start on purpose: the user would
   see an empty page.

## Found, not changed

- `IncludedResponse` remembers a refusal even if the same address sets a good status afterwards. No address does that.
