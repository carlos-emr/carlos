# CARLOS web MVC standard

Use this pattern for new pages and when modernizing a page in place. CARLOS uses **Spring MVC to answer requests, Spring for application objects and transactions, and JSP for rendering**. The Ontario billing review and [ChartSpace](../chartspace/design.md) show how to apply it to a form and an interactive chart. One page servlet serves all pages. Adding another dispatcher would create a second routing system. [Web pages](../web-pages.md) has the technical side: annotations, arguments, answers and tests.

## Decide where a change belongs

| Responsibility | Owner | Boundary |
| --- | --- | --- |
| URL, HTTP verb, permission and JSP | `*Controller`, see [Web pages](../web-pages.md) | Retain existing URLs, parameter names and callers. Declare the verb and the permission on the handler method. Check the session, scope and resource before any protected read or mutation. |
| Request-specific state | Arguments and local variables of the handler | One controller object serves all requests. Inject dependencies through the constructor and keep them in `final` fields. |
| Input | Controller or focused validator | Parse external values once into a form object, IDs or a small command. Give each operation its own URL. Resolve the acting provider from the session. Validate the combination as well as the individual fields. |
| Business rules and writes | Spring service or persister | Keep related changes in a public transactional operation reached through the Spring proxy. Perform resource-specific checks where data is used. Propagate write failures so the transaction can roll back. |
| Storage | Existing DAO or manager | Use the existing domain APIs and parameterized queries. Keep SQL, database objects and lazy traversal out of the JSP. |
| Page data | Read-only assembler and view model | Prepare the authorized display values, flags, links and localized labels. Prefer one immutable page model under a named request attribute. Separate sample and patient inputs. |
| HTML and browser interactions | JSP, CSS and JavaScript | Render with EL and JSTL. Encode values for each output context. Keep UI state and event handling in scripts. The server remains responsible for validation and permissions. |

Name classes by responsibility. The class that answers a page ends in `*Controller`. Avoid `New` and version suffixes. Keep public routes, persisted IDs and any existing session keys stable when renaming implementation classes.

Use the smallest useful subset. A small JSON read needs no assembler and no JSP: its handler [writes the DTO to the response](../web-pages.md#downloads-and-json) with Jackson. A write that only redirects needs no page assembler. Reuse an existing loader or service when it already owns the rule. Follow [layer names](layer-names.md) and [library conventions](library-conventions.md). Moving an entire package or creating one interface per class adds no requirement to this pattern.

## Browser scripts and Content Security Policy

Apply this contract to every new or migrated view, including its shared head, fragments, optional modules, dialogs, result pages and HTML added by filters. The [Master Record](../master-record.md) uses this approach.

1. **Keep code out of the response markup.** Serve JavaScript from same-origin files under `src/main/webapp/js/`. Use real links and buttons, bind events with `addEventListener` and preserve keyboard activation, focus, submit validation and cancellation. Prohibit inline executable blocks, event attributes, `javascript:` URLs, string timers, dynamic code evaluation and handlers assembled as HTML. A nonce or a hash of an inline handler does not meet this rule.
2. **Pass values through the page model.** The controller and assembler supply only the authorized values, feature flags, translated text and routes needed by this view. Encode scalar values for HTML attributes on the relevant element. Read them with `dataset`, explicitly parsing flags and numbers. Serialize structured values with the project JSON library before attribute encoding or use an authorized JSON endpoint. Treat values as data and render text with `textContent`. Recheck permissions and input on the server.
3. **Pin each static dependency.** Link first-party and vendor scripts with Subresource Integrity (SRI). Use `integrity="sha384-…"` with the Base64 SHA-384 digest of the exact served bytes. Keep each digest with its link, including every conditional locale and shared asset. Regenerate it when bytes change and deploy markup and scripts together. Preserve script ordering and initialization timing. The browser refuses to execute a mismatched asset. Do not fall back to unverified code.
4. **Enforce the view policy.** Preserve the [application baseline](../security/content-security-policy.md) and add `script-src 'self'` and `script-src-attr 'none'` or a stricter policy. CSP controls permitted sources and SRI verifies file contents. Do not enable inline scripts or eval. Document any unavoidable per-session linked service such as CSRFGuard, whose response changes with the session and cannot use a fixed build digest. Keep the service same-origin and preserve token handling. A dynamic service is not an exception for page logic.
5. **Test the delivered page.** Check hashes against packaged files in CI. Fail on missing, stale or unknown assets and executable markup. In Playwright observe script load errors, uncaught exceptions and enforced policy violations from initial navigation through interaction. Exercise optional features, locale selection, forms, failed saves, popups and keyboard paths. Verify that browser behavior and persisted values still match the server contract.

Initialize replaced fragments explicitly and bind each control once. Keep patient data and translated messages out of script URLs. Set integrity before inserting lazy-loaded scripts and preserve the page nonce where required. The shared logout filter pins its linked script in Java.

Run `node scripts/chart-script-integrity.js --write` after changing a linked chart asset, then `node --test scripts/chart-script-integrity.test.js`. For Master Record assets run `node scripts/sync-master-record-integrity.js --write`, then run the same command without `--write` to verify. Include new views in these checks. The legacy same-origin endpoints `/csrfguard` and `/js/newCaseManagementView.js.jsp` currently generate request-specific responses. A static digest cannot describe those responses. New code must separate data from static behavior.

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

## Two examples to copy

- **Billing review**. [ViewBillingOnReviewController](../../src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewBillingOnReviewController.java) receives a POST, invokes `BillingOnReviewDiagPersister` for the optional update, then uses `BillingOnReviewViewModelAssembler` for the review. The next save has a separate submission token. See [Ontario billing](../billing-ontario-module.md).
- **ChartSpace**. [ViewChartSpaceController](../../src/main/java/io/github/carlos_emr/carlos/chartspace/ViewChartSpaceController.java) establishes chart context before requesting a page. [ChartSpaceViewModelAssembler](../../src/main/java/io/github/carlos_emr/carlos/chartspace/ChartSpaceViewModelAssembler.java) builds `csPage`. Independent loaders supply boxes after render. The [layout controller](../../src/main/java/io/github/carlos_emr/carlos/chartspace/ChartSpaceLayoutController.java) handles a small protocol and delegates storage to `ChartSpaceLayoutService`. A preview validates the same document without saving it.

## Preserve the contract during a refactor

1. Record the existing routes, verbs, caller parameters, privileges, redirects, JSON fields, preference precedence and legacy entry points. Test these before moving logic.
2. Move one operation at a time. Check failure, empty, denied and partial results separately. Never acknowledge an unsuccessful write. For a create or filing operation, account for a lost response and duplicate submission. See [FormSubmissionGuard](../form-submission-guard.md) for applicable workflows.
3. Switch a controller and its view together. Serialize structured data with the project's JSON library. Encode the serialized value for its enclosing context. An HTML attribute, a JavaScript string and a URL component require different encoders. Use text nodes for clinical values. Keep the stored source independent of display formatting.
4. Test Spring wiring, the real JSP under the target servlet container, JSON consumers, keyboard navigation, stale replies and existing workflows with synthetic records. Keep all supported resource bundles in sync.
5. Compare coverage with the [release floor policy](../testing/coverage-floor-policy.md). Include measured evidence and the release test inventory when affected. Document any intentional contract change and its recovery path.

For a legacy view, [the JSP guide](../JSP-REFACTORING-GUIDE.md) describes intermediate cleanup. The destination is a scriptlet-free view with no service lookup, database access or persistence side effects.
