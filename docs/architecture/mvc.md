# CARLOS web MVC standard

Use this pattern for new Struts pages and when modernizing a page in place. CARLOS uses **Struts for HTTP dispatch, Spring for application objects and transactions, and JSP for rendering**. The Ontario billing review and [ChartSpace](../chartspace/design.md) show how to apply it to a form and an interactive chart. Both use the existing Struts front controller. Adding a Spring MVC dispatcher would create a second routing system.

## Decide where a change belongs

| Responsibility | Owner | Boundary |
| --- | --- | --- |
| URL, HTTP verb, action result and JSP | [Struts mapping](../struts-web-endpoints.md) and `*Action` | Retain existing URLs, parameter names, result names and callers. Check the method, session, scope and resource before any protected read or mutation. |
| Request-specific state | Spring prototype action | Map the Struts action to its Spring bean name and inject dependencies through the constructor. Keep request state local. Verify that Struts can construct the bean before removing a legacy constructor. |
| Input | Action or focused validator | Parse external values once into known operations, IDs or a small command. Resolve the acting provider from the session. Validate the combination as well as the individual fields. |
| Business rules and writes | Spring service or persister | Keep related changes in a public transactional operation reached through the Spring proxy. Perform resource-specific checks where data is used. Propagate write failures so the transaction can roll back. |
| Storage | Existing DAO or manager | Use the existing domain APIs and parameterized queries. Keep SQL, database objects and lazy traversal out of the JSP. |
| Page data | Read-only assembler and view model | Prepare the authorized display values, flags, links and localized labels. Prefer one immutable page model under a named request attribute. Separate sample and patient inputs. |
| HTML and browser interactions | JSP, CSS and JavaScript | Render with EL and JSTL. Encode values for each output context. Keep UI state and event handling in scripts. The server remains responsible for validation and permissions. |

Name classes by responsibility. Existing modules often use `*2Action`. ChartSpace uses `*Action` and keeps generation numbers out of filenames. Avoid `New` and version suffixes. Keep public routes, persisted IDs and any existing session keys stable when renaming implementation classes.

Use the smallest useful subset. A small JSON read can return a DTO directly. A write that only redirects needs no page assembler. Reuse an existing loader or service when it already owns the rule. Follow [layer names](layer-names.md) and [library conventions](library-conventions.md). Moving an entire package or creating one interface per class adds no requirement to this pattern.

## DTOs and caches

Use an immutable record for a fixed response shape. Project only the fields the consumer needs. Preserve wire names, numeric types, null handling and the distinction between a partial read and an empty result. A collection component needs its own immutable snapshot. Avoid logging DTOs with patient data.

Use Caffeine for repeated, measured work with a clear freshness limit. Define a size or weight bound, an expiry policy and the change that makes a value stale. Include every dimension that affects the value in a typed key. Check permissions on every request. Keep mutable entities and request objects out of caches. A failed load should be retryable. Test changes of patient, provider and program as well as expiry and invalidation. See [the ChartSpace examples](../chartspace/design.md#dtos-and-caffeine).

## Browser scripts and Content Security Policy

Keep executable JavaScript in linked files. This applies to pages, included fragments, server filters, HTML built by scripts and content inserted after a request. Use native links or buttons and register listeners in the linked script. Do not emit inline script bodies, event attributes, JavaScript URLs, string timers or code to evaluate from a response.

Pass request data as HTML-attribute-encoded `data-*` values or encoded text nodes. Serialize structured data before encoding and read it with `JSON.parse`. Use an explicit initializer after replacing a fragment. Bind controls once, including when the same fragment is rendered again. Keep patient data and translated messages out of script URLs.

Pin each static script with Subresource Integrity (`integrity="sha384-…"`) over its exact deployed bytes. Set `integrity` before inserting lazy-loaded scripts as well. Preserve the page nonce where required. The browser checks the bytes against the integrity value and separately checks whether CSP permits the script source, nonce or hash. Do not relax the policy to allow inline execution.

Run `node scripts/chart-script-integrity.js --write` after changing a linked chart asset, then `node --test scripts/chart-script-integrity.test.js`. Include new views in the check. The logout filter also pins its linked file in Java. The legacy same-origin endpoints `/csrfguard`, `/casemgmt/ViewNewEncounterLayoutJs` and `/js/newCaseManagementView.js.jsp` currently generate request-specific responses. A static digest cannot describe those responses. New code must separate data from static behavior. Verify both the initial render and subsequent interactions in a browser with script restrictions enabled.

## Two examples to copy

- **Billing review**. [ViewBillingOnReview2Action](../../src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewBillingOnReview2Action.java) receives a POST, invokes `BillingOnReviewDiagPersister` for the optional update, then uses `BillingOnReviewViewModelAssembler` for the review. The next save has a separate submission token. See [Ontario billing](../billing-ontario-module.md).
- **ChartSpace**. [ViewChartSpaceAction](../../src/main/java/io/github/carlos_emr/carlos/chartspace/ViewChartSpaceAction.java) establishes chart context before requesting a page. [ChartSpaceViewModelAssembler](../../src/main/java/io/github/carlos_emr/carlos/chartspace/ChartSpaceViewModelAssembler.java) builds `csPage`. Independent loaders supply boxes after render. The [layout action](../../src/main/java/io/github/carlos_emr/carlos/chartspace/ChartSpaceLayoutAction.java) handles a small protocol and delegates storage to `ChartSpaceLayoutService`. A preview validates the same document without saving it.

## Preserve the contract during a refactor

1. Record the existing routes, verbs, caller parameters, privileges, redirects, JSON fields, preference precedence and legacy entry points. Test these before moving logic.
2. Move one operation at a time. Check failure, empty, denied and partial results separately. Never acknowledge an unsuccessful write. For a create or filing operation, account for a lost response and duplicate submission. See [FormSubmissionGuard](../form-submission-guard.md) for applicable workflows.
3. Switch an action and its view together. Serialize structured data with the project's JSON library. Encode the serialized value for its enclosing context. An HTML attribute, a JavaScript string and a URL component require different encoders. Use text nodes for clinical values. Keep the stored source independent of display formatting.
4. Test Spring wiring, the real JSP under the target servlet container, JSON consumers, keyboard navigation, stale replies and existing workflows with synthetic records. Keep all supported resource bundles in sync.
5. Compare coverage with the [release floor policy](../testing/coverage-floor-policy.md). Include measured evidence and the release test inventory when affected. Document any intentional contract change and its recovery path.

For a legacy view, [the JSP guide](../JSP-REFACTORING-GUIDE.md) describes intermediate cleanup. The destination is a scriptlet-free view with no service lookup, database access or persistence side effects.
