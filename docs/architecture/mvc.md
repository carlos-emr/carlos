# CARLOS web MVC standard

Use this pattern for new pages and when modernizing a page in place. CARLOS uses **Spring MVC to answer requests, Spring for application objects and transactions, and JSP for rendering**. The Ontario billing review and [ChartSpace](../chartspace/design.md) show how to apply it to a form and an interactive chart. One page servlet serves all pages. Adding another dispatcher would create a second routing system. [Web pages](../web-pages.md) has the technical side: annotations, arguments, answers and tests.

## Decide where a change belongs

| Responsibility | Owner | Boundary |
| --- | --- | --- |
| URL, HTTP verb, permission and JSP | `*Controller`, see [Web pages](../web-pages.md) | Retain existing URLs and callers. Retain a parameter name only where a caller outside CARLOS uses it. Declare the verb and the permission on the handler method. Check the session, scope and resource before any protected read or mutation. |
| Request-specific state | Arguments and local variables of the handler | One controller object serves all requests. Inject dependencies through the constructor and keep them in `final` fields. |
| Input | Controller or focused validator | Parse external values once into a form object, IDs or a small command. Give each operation its own URL. Resolve the acting provider from the session. Validate the combination as well as the individual fields. |
| Business rules and writes | Spring service or persister | A controller stores nothing itself, also not through a helper. Keep related changes in one public transactional operation reached through the Spring proxy, as [Writes](../web-pages.md#writes) shows. Perform resource-specific checks where data is used. Propagate write failures so the transaction can roll back. |
| Storage | Existing DAO or manager | Use the existing domain APIs and parameterized queries. Keep SQL, database objects and lazy traversal out of the JSP. |
| Page data | Read-only assembler and view model | Prepare the authorized display values, flags, links and localized labels. Prefer one immutable page model under a named request attribute. Separate sample and patient inputs. |
| HTML and browser interactions | JSP, CSS and JavaScript | Render with EL and JSTL. Encode values for each output context. Keep UI state and event handling in scripts. The server remains responsible for validation and permissions. |

Name classes by responsibility. The class that answers a page ends in `*Controller`. Avoid `New` and version suffixes. Keep public routes, persisted IDs and any existing session keys stable when renaming implementation classes.

Use the smallest useful subset. A small JSON read needs no assembler and no JSP: its handler [writes the DTO to the response](../web-pages.md#downloads-and-json) with `JsonResponseWriter`. A write that only redirects needs no page assembler. Reuse an existing loader or service when it already owns the rule. Follow [layer names](layer-names.md) and [library conventions](library-conventions.md). Moving an entire package or creating one interface per class adds no requirement to this pattern.

## Browser scripts and Content Security Policy

[Pages that only draw](pages.md) is the standard for a page: its model, its tags, how a control finds its function, the policy, the tests and the comparison with the page before a change. This section says why.

Apply this contract to every new or migrated view, including its shared head, fragments, optional modules, dialogs, result pages and HTML added by filters. The [Master Record](../master-record.md) uses this approach.

1. **Keep code out of the response markup.** Serve JavaScript from same-origin files under `src/main/webapp/js/`. Use real links and buttons, bind events [through `carlosPage.on`](pages.md#events) and preserve keyboard activation, focus, submit validation and cancellation. Prohibit inline executable blocks, event attributes, `javascript:` URLs, string timers, dynamic code evaluation and handlers assembled as HTML. A nonce or a hash of an inline handler does not meet this rule.
2. **Pass values through the page model.** The controller and assembler supply only the authorized values, feature flags, translated text and routes needed by this view. Encode scalar values for HTML attributes on the relevant element. Read them with `dataset`, explicitly parsing flags and numbers. Serialize structured values with the project JSON library before attribute encoding or use an authorized JSON endpoint. Treat values as data and render text with `textContent`. Recheck permissions and input on the server.
3. **Pin each static dependency.** Link first-party and vendor scripts with Subresource Integrity (SRI). `<carlos:script>` and `<carlos:stylesheet>` write the link with `integrity="sha384-…"`, the Base64 SHA-384 digest of the exact served bytes. Some views still hold the digest in their markup. There, keep each digest with its link, including every conditional locale and shared asset, and regenerate it when bytes change. Preserve script ordering and initialization timing. The browser refuses to execute a mismatched asset. Do not fall back to unverified code.
4. **Enforce the view policy.** Declare `<carlos:scriptPolicy/>`. It preserves the [application baseline](../security/content-security-policy.md) and adds `script-src 'self'` and `script-src-attr 'none'`. A stricter policy is possible. CSP controls permitted sources and SRI verifies file contents. Do not enable inline scripts or eval. Document any unavoidable per-session linked service such as CSRFGuard, whose response changes with the session and cannot use a fixed build digest. Keep the service same-origin and preserve token handling. A dynamic service is not an exception for page logic.
5. **Test the delivered page.** Check hashes against packaged files in CI. Fail on missing, stale or unknown assets and executable markup. In Playwright observe script load errors, uncaught exceptions and enforced policy violations from initial navigation through interaction. Exercise optional features, locale selection, forms, failed saves, popups and keyboard paths. Verify that browser behavior and persisted values still match the server contract.

Initialize replaced fragments explicitly and bind each control once. Keep patient data and translated messages out of script URLs. Set integrity before inserting lazy-loaded scripts and preserve the page nonce where required. The shared logout filter pins its linked script in Java.

For links that hold their digest in the markup, run `node scripts/chart-script-integrity.js --write` after changing a linked chart asset, then `node --test scripts/chart-script-integrity.test.js`. For Master Record assets run `node scripts/sync-master-record-integrity.js --write`, then run the same command without `--write` to verify. New views use the tags and need no such run. The chart loads `/js/newCaseManagementView.js` as a static file with a SHA-384 digest. The shared fragment `caseManagementScript.jspf` passes request-specific settings and translated messages through `data-*` attributes. The same-origin endpoint `/csrfguard` generates a response for each session, so it cannot use a fixed digest.

## DTOs and caches

Use an immutable record for a fixed response shape. Project only the fields the consumer needs. Preserve wire names, numeric types, null handling and the distinction between a partial read and an empty result. A collection component needs its own immutable snapshot. Avoid logging DTOs with patient data.

Use Caffeine for repeated, measured work with a clear freshness limit. Define a size or weight bound, an expiry policy and the change that makes a value stale. Include every dimension that affects the value in a typed key. Check permissions on every request. Keep mutable entities and request objects out of caches. A failed load should be retryable. Test changes of patient, provider and program as well as expiry and invalidation. See [the ChartSpace examples](../chartspace/design.md#dtos-and-caffeine).

### Choose what can be reused

| Data | Lifetime and owner | Verification |
| --- | --- | --- |
| Patient, merge links, role decisions, provider preferences, programs, encounter context and version tokens | Build fresh DTOs per authorized request. Read again on writes. | Switch patient and provider. Revoke a permission. Check stale submissions and denied reads. |
| Common reference options | A Spring service may cache immutable projections in Caffeine after confirming repeated loads. Document the query, key dimensions, size, expiry and update path. | Count DAO calls across multiple renders. Check mutation isolation, expiry, explicit invalidation, application isolation and retry after a failed load. |
| Mutable or user-specific lists | Keep them on the request unless an owner can guarantee correct isolation, freshness and invalidation across deployments. | Test a change in another session before allowing reuse. |

Use a single cache key only for a query with a single result scope. For a filtered query account for clinic, tenant, locale, role, filter and version wherever they affect the result. Bind the cache to its data source, bound memory and use atomic loading. Return an immutable snapshot in the DTO. Keep current selections, form defaults and rendered HTML out of shared entries. A cache miss must be safe. Never turn a lookup failure into an empty cached result.

For example, the [Master Record country directory](../../src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/MasterRecordCountries.java) serves one immutable list of code and label pairs to both forms. It has one entry per application context for the all-locales reference query. A five-minute expiry bounds staleness after an external reference-table update. Invalidate the entry immediately after a local refresh. The controller resolves the selected option from the same snapshot on each request.

## Choose controls and helpers

Start with the server-rendered form contract. Prefer labelled native controls and the installed Bootstrap utilities for layout, spacing and focus. Use a small linked helper for page behaviour. Reuse the shared phone, date and submission controls where their contracts fit. Keep a single owner for each event and avoid initializing a widget twice when a fragment refreshes.

Before adding a library, identify the task it improves and compare it with the existing keyboard path. Check maintenance, licensing, bundled size, localization, assistive technology support and compatibility with the script policy. Pin and serve approved assets locally. Verify the submitted names, identifiers, disabled state, focus and recovery when loading fails. The [Master Record control choices](../master-record.md#choosing-controls-for-a-dense-record) illustrate the trade-offs for long lists.

## Three examples to copy

- **A form that saves**. [ThirdPartyAddressController](../../src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ThirdPartyAddressController.java) is the address book for third-party bills in Ontario. Opening it, searching it, changing an address and adding one are four handlers with four addresses. A service reads and saves, and an assembler prepares the page. [Its test](../../src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/ThirdPartyAddressControllerUnitTest.java) sends requests through the page servlet.
- **Lists to choose from**. [BillingCodeSearchController](../../src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BillingCodeSearchController.java) shows the diagnoses, service codes and referral doctors beside a bill in British Columbia. It has one service, `@GetMapping` for what only reads, `@PostMapping` for what the user has chosen or changed, and records for the forms.
- **Writes that belong together**. [ReportProviderListService](../../src/main/java/io/github/carlos_emr/carlos/report/service/ReportProviderListService.java) replaces a list in one transaction. [Its test](../../src/test/java/io/github/carlos_emr/carlos/report/service/ReportProviderListDaoTransactionIntegrationTest.java) lets an entry fail and finds the old list, and lets two people save at the same moment.

## How a request reaches a controller

[Web pages](../web-pages.md) says how to write a page. This section is for a change around the pages: a servlet, a filter or the page servlet itself.

### Servlets

`src/main/webapp/WEB-INF/web.xml` divides the addresses between a few servlets:

| Address | Servlet | Answer |
| --- | --- | --- |
| Everything that no other row takes | `pages` at `/`, the class `PageDispatcherServlet` | A page, or 404 if no controller has the address |
| `*.css`, `*.js`, `*.json`, `*.map`, `*.wasm`, `*.html`, `*.htm`, the usual image and font types, and a few single files | `default`, the file servlet of Tomcat | The file |
| `/eform/efmformrtl_templates.jsp`, `/library/eforms/signatureControl.jsp` | `pages` | Installed eForms use these exact addresses. Their servlet mappings take precedence over `*.jsp`. |
| `/loginResource/*`, `/contentRenderingServlet/*` | `pages` | Pictures that are no files of the application, although their names end like one |
| Other `*.jsp`, `*.jspf` | `jsp` | The container draws pages with it. No browser can open a JSP below `WEB-INF` |
| `/ws/…`, `/eform/createpdf`, `/csrfguard` and others | One servlet each | Web services, PDFs of eForms, scripts |

A file of any other type is not sent to browsers. `WebXmlServletMappingUnitTest` fails for such a new file until its type is added to the servlet `default`, or its name to `src/test/resources/mvc/files-not-served.txt` if nobody should read it over the network.

### Filters

The filters of `web.xml` run before the servlet, in the order of their mappings. Before the first of them, `RequestNumberListener` gives the request [its number for the log](../web-pages.md#following-a-request). Pages rely on these filters:

| Filter | What it does for a page |
| --- | --- |
| `ResponseSanitizationFilter` | Replaces an error answer that contains a stack trace |
| `requestTimingFilter` | Counts and times the request for `logs/requests.log`, together with what the filters behind it refuse |
| `RateLimitFilter`, `CanonicalRequestPathFilter` | Refuse too many requests with 429, and with 400 an address written in a way that filters and servlet could understand differently |
| `DbConnectionFilter` | Stands before everything that uses the database, so that it closes old JDBC connections after the controller and the JSP are done (#5305) |
| `RootEntryRedirectFilter` | Answers the root of the application and `/index` with the login page |
| `CarlosCsrfGuardFilter` | Refuses a write without a valid token, see [CSRF protection](../csrf-protection-architecture.md) |
| `CsrfGuardScriptInjectionFilter`, `LogoutBroadcastFilter` | Add their scripts to finished HTML pages |
| `HttpMethodGuardFilter` | Refuses GET where the name of an address says that it writes |
| `LoginFilter` | Sends everybody without a session to the login page, except for the addresses on its public list |
| `UserActivityFilter` | Ends the session of a user who has been idle for too long |
| `LegacyPageRedirectFilter` | Leads the OSCAR 19 `.jsp` addresses on its closed list to their pages |
| `LoggedInUserFilter` | Puts the `LoggedInInfo` of the user into the session |
| `NativeFormAddressFilter` | Leads the addresses of [an installed form](../native-forms/spec/runtime.md#http) to the form engine |
| `ChartProgramContextFilter` | Refuses a request whose chart window belongs to another patient |
| `PrivacyStatementAppendingFilter` | The last one. It adds nothing to what the servlet `pages` answers |

[The lifecycle of response filters](../response-filter-lifecycle.md) has more about those that change an answer. Two rules for a new filter:

- `REQUEST` alone does not see forwards and includes. Map the filter to the dispatcher types it has to cover.
- A filter that decides by the address reads it with `ContainerRequestPath.of(request)`. The page servlet uses the same path. `request.getRequestURI()` can spell the same address in other ways: `/tickler/%41ddTickler` is `/tickler/AddTickler`.

### The page servlet

`PageDispatcherServlet` is the servlet of Spring, set up in the package `app/mvc`. It goes through these steps for each request, and again for each forward or include to another address:

1. It sets UTF-8 and the language of the user. A posted form with files gets a wrapper, but no file is stored yet.
2. It looks for the handler. An address that no handler declares is a 404, and so is one of [another province](../web-pages.md#pages-of-one-province).
3. An address of the BC billing pages is a 404 outside British Columbia.
4. It refuses a request that another web site sent with 403, unless the user followed a plain link.
5. It checks the right that the handler declares: 403.
6. A parameter that [the address no longer takes](../web-pages.md#http-methods-and-operations) is a 400. The steps before this one do not look at the parameters. Then the language changes if a parameter asks for that.
7. It prepares the arguments, form object and files included, and checks [the rules of the form](../web-pages.md#rules-for-the-values). A value that cannot be read or breaks a rule is a 400, unless the handler takes the problems.
8. The handler runs.
9. The JSP draws the page, or the browser is sent to another address.

No handler runs for an HTTP method that the address does not accept, nor for `OPTIONS`, which asks what it accepts. After the steps 3 and 4 the answer is 405, or 200 for `OPTIONS`. Both name the accepted methods in the header `Allow`. This includes the question a browser asks before it sends a request of another web site: no page is open to such requests.

Spring normally dispatches `HEAD` to a `GET` handler. The export protocol requires a 405 for `HEAD` on
`/form/cdsExportSettings` and `/form/exportForms`. Those two `@GetMapping` methods declare `@NoHead`.
The page servlet uses the same set of methods for dispatch and `Allow`, so a refusal runs no export code.
The route table records the exception as `no-head`.

Address and HTTP method choose the handler; parameters, headers and content types do not. Two handlers cannot share both. A wildcard such as `/form/*` answers only for addresses that no other handler declares.

### How a right is checked

`@RequiresPrivilege`, `@RequiresSignIn` and `@PublicPage` each carry a rule of Spring Security, for example `@PreAuthorize("isAuthenticated()")`. An interceptor of the page servlet has Spring Security evaluate it for the user of the CARLOS session. For `@RequiresPrivilege` the rule asks the bean `carlosMethodSecurity`, which asks `SecurityInfoManager`. So the rights stay where administrators manage them.

Spring Security usually puts a proxy around a class for such rules. A proxy is called with the finished arguments, and that is too late here: a user without the right would first get answers about the values of the form. So `@PreAuthorize` itself does nothing on a controller, and the start refuses it.

## Preserve the contract during a refactor

Keep the clinical workflow and the published interface stable while replacing the implementation. A request that reaches a Spring controller can still end in a JSP that saves data. Trace the request through the view, its includes and any callbacks before calling the conversion complete.

| What to preserve | What to compare on the same synthetic case |
|---|---|
| What the user sees | In the same browser, viewport, language and province, compare paired screenshots or print previews alongside the rendered screens, labels, field order, defaults, enabled controls, validation messages and focus. Check keyboard use, back navigation and popups. Compare the printed page or exported file as well as the confirmation. |
| What a submission does | Compare the selected patient, saved values, audit events and what appears on reopening the record. Exercise a rejected submission, rollback and retry. A failed save must preserve the user's input where safe and must never report success. |
| What another system receives | Replay the original eForm, REST, SOAP or other client request against both versions. Compare the URL, verb, input names and encoding, required rights, status, headers, payload, redirects and callback behavior. Check documented failures and downloaded bytes too. |

An HTTP replay cannot establish visual parity or run client scripts. A browser test cannot establish an API contract it never calls. Record the release and candidate revisions, fixture, province and results for each applicable check. Keep untested paths open. For a confirmed defect, add a regression test and an entry in the [migration differences](../spring-mvc-migration.md#differences) explaining the intended result.

### Move the implementation

1. Record the existing routes, verbs, caller parameters, privileges, redirects, JSON fields, preference precedence and legacy entry points. Test these before moving logic.
2. Move one operation at a time. Check failure, empty, denied and partial results separately. Never acknowledge an unsuccessful write. For a create or filing operation, account for a lost response and duplicate submission. See [FormSubmissionGuard](../form-submission-guard.md) for applicable workflows.
3. Switch a controller and its view together. Serialize structured data with the project's JSON library. Encode the serialized value for its enclosing context. An HTML attribute, a JavaScript string and a URL component require different encoders. Use text nodes for clinical values. Keep the stored source independent of display formatting.
4. Test Spring wiring, the real JSP under the target servlet container, JSON consumers, keyboard navigation, stale replies and existing workflows with synthetic records. Keep all supported resource bundles in sync.
5. Compare coverage with the [release floor policy](../testing/coverage-floor-policy.md). Include measured evidence and the release test inventory when affected. Document any intentional contract change and its recovery path.

For a legacy view, [Pages that only draw](pages.md) describes the way and the destination: a view without scriptlets, service lookup, database access or persistence side effects.
