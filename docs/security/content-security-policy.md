# Content Security Policy (CSP) Architecture & Transition Plan

This document tracks the enforcing Content Security Policy baseline across standalone CARLOS EMR deployments and the packaged Debian Nginx front door, its view-specific policies, the staged transition toward an enforcing nonce-based `script-src` policy, and the legacy eForm inline-script exceptions (issues #6642 and #6891).

## 1. Enforcing Baseline Policy

Both the application layer (`io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter`, mapped to `/*` on `REQUEST` and `ERROR` dispatches ahead of the page servlet) and the packaged Nginx front door (`debian/assets/nginx/snippets/carlos-emr-headers.conf` with `$carlos_enforcing_csp` in `debian/assets/nginx/conf.d/carlos-emr-site-http.conf`) enforce the same baseline header:

```http
Content-Security-Policy: frame-ancestors 'self'; base-uri 'self'; object-src 'none'; form-action 'self'
```

This baseline covers:
- Pages, and downloads and PDFs written by controllers (`@BarePage` handlers included)
- Other servlets (`/ws/*`, `/loginResource/*`, `/form/createpdf`, `/eform/*`, `/patientlistbyappt`, etc.)
- Static resources and Tomcat error dispatches
- Both standalone Tomcat deployments and packaged Nginx deployments

`ResponseDefaultsFilterResponseWrapper` ensures downstream `setHeader("Content-Security-Policy", ...)` calls cannot blank out or weaken the baseline (retaining the invariant baseline alongside stricter view policies even when a streaming handler commits the response) and restores headers if a downstream handler calls `response.reset()`.

### Exact-Origin `form-action` Exceptions

Only two documented workflows legitimately submit or redirect a browser form to an external origin:

1. **`/ws/oauth/authorize`** (`AuthorizeResource.java` -> `/WEB-INF/jsp/login/3rdpartyLogin.jsp`):
   - Chromium enforces `form-action` across `303 See Other` redirects triggered by a form POST.
   - On `GET`/`HEAD`, when the server-persisted OAuth 1.0a request token has a registered HTTP/HTTPS hostname or IPv4 web callback URI, `AuthorizeResource.showConsent` emits `frame-ancestors 'self'; base-uri 'self'; object-src 'none'; form-action 'self' <exact callback origin>` (lowercase host, optional non-default port `1..65535` — never wildcards, port `0`, paths, or query strings). Bracketed IPv6-literal callbacks are not valid CSP3 `host-source` tokens, so they retain `form-action 'self'` on consent and complete via a same-origin `no-store` HTML meta-refresh response on `POST` approval.
   - Out-of-band (`oob`) tokens, `POST` responses, and 4xx error responses keep `form-action 'self'` as invariant.
   - Packaged Nginx omits `form-action` on this exact route while retaining `frame-ancestors 'self'; base-uri 'self'; object-src 'none'`, so the application's exact-origin policy applies without intersection conflict.
2. **`/common/OntarioMDRedirect`** (`ViewOntarioMDRedirectController` -> `/WEB-INF/jsp/common/OntarioMDRedirect.jsp`):
   - Auto-submits an SSO handoff form to `https://www.ontariomd.ca/AutoAuthentication/redirect.jsp`.
   - Both `ResponseDefaultsFilter` and packaged Nginx (`$carlos_enforcing_csp` in `carlos-emr-smart-http.conf`) directly enforce `frame-ancestors 'self'; base-uri 'self'; object-src 'none'; form-action 'self' https://www.ontariomd.ca`.

## 2. Stricter Per-View Enforcing Policies

Views that render untrusted attachments, clinic-authored documents, or modernized pages enforce additional restrictions that browsers intersect with the baseline:

| Surface | Policy Owner | Effective Restrictions |
|---------|-------------|------------------------|
| Pages with `<carlos:scriptPolicy/>` | `ScriptPolicyTag` | `script-src 'self'; script-src-attr 'none'` |
| Document annotation viewer | `WEB-INF/jsp/documentManager/annotateDocument.jsp` | Enforcing nonce-based `script-src 'self' 'nonce-<per-response>'`, `style-src 'self'`, `default-src 'self'`, `img-src 'self' data: blob:`, `object-src 'none'`, `base-uri 'none'`, `form-action 'self'`, `frame-ancestors 'self'` |
| eForm stored editor documents | `EFormContentSecurityPolicy.STORED_EDITOR_DOCUMENT` (`DisplayImageController`) | `default-src 'none'; script-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'self'` |
| Rendered clinical eForms | `EFormContentSecurityPolicy.RENDERED_FORM` (`efmformadd_data.jsp`, `efmshowform_data.jsp`) | `default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; connect-src 'self'; object-src 'none'; frame-src 'self' blob:; base-uri 'none'; form-action 'self'; frame-ancestors 'self'` |
| Headless eForm PDF render bridge | `EFormBrowserRenderPageServlet` | Legacy: `script-src 'none'`, `base-uri 'none'`, `form-action 'none'`, `frame-ancestors 'none'`; browser-render: loopback-only `connect-src` to `EFormApCacheForPdfGenerationServlet` with `base-uri 'none'`, `form-action 'none'`, `frame-ancestors 'none'` |
| Embedded HL7 lab PDFs | `AbstractEmbeddedLabDocumentController` | `default-src 'none'; frame-ancestors 'self'; sandbox` |
| Patient letter downloads | `DownloadPatientLettersController` | `sandbox; default-src 'none'` |
| Raw image / CDS downloads | `DisplayImageController`, `EFormImageViewForPdfGenerationServlet`, `CdsSourceFieldContentController`, `CdsImportReportController` | `sandbox` (intersected with `ResponseDefaultsFilter` baseline) |

## 3. Staged Transition to Enforcing Nonce-Based `script-src`

A page whose scripts are all files declares `<carlos:scriptPolicy/>`. It adds the header `script-src 'self'; script-src-attr 'none'`, which browsers intersect with the baseline. No nonce is needed. [Pages that only draw](../architecture/pages.md) says how a page gets there, and `src/test/resources/policy/unfinished-pages.tsv` lists the pages that have not. New pages declare the policy from the beginning. The nonce pattern below supports legacy bootstrap code until then.

Enabling an enforcing nonce-based `script-src` globally today would break legacy OSCAR-lineage JSP views that still contain inline `<script>` blocks and inline `on*` event attributes. The transition is therefore staged per view:

1. **Report-only telemetry**:
   - `BrowserPolicyInterceptor` sends a nonce-based `Content-Security-Policy-Report-Only` with every page of a signed-in session on standalone deployments, except the addresses marked `@BarePage`.
   - Packaged Nginx strips downstream `Content-Security-Policy-Report-Only` (`proxy-params.conf`) and emits a single front-door report-only policy (`carlos-emr-headers.conf`) for site-level violation inventory.
2. **Per-view nonce adoption pattern** (established by `annotateDocument.jsp` + `WEB-INF/jspf/csrf-token.jspf` + `LogoutBroadcastFilter`):
   - Move page JavaScript to external static files under `src/main/webapp/js/`.
   - Remove inline `on*` HTML event handlers in favour of `addEventListener`.
   - Generate a per-response 128-bit `SecureRandom` nonce (`request.setAttribute("cspNonce", nonce)`) so both `csrf-token.jspf` and `LogoutBroadcastFilter` emit matching `nonce="..."` attributes on their injected bootstrap scripts.
   - Emit an enforcing view-level `Content-Security-Policy` with `script-src 'self' 'nonce-<per-response>'` and verify zero `securitypolicyviolation` events in Playwright before expanding to the next module.
3. **eForm inline-script exceptions**:
   - Clinic-authored eForms rendered by `efmformadd_data.jsp`, `efmshowform_data.jsp`, and the headless Chromium render path of `EFormBrowserRenderPageServlet` legitimately embed inline `<script>` blocks (signature pads, form calculators, legacy helper scripts) that cannot carry server-generated nonces without breaking existing clinic form libraries.
   - These views remain explicitly tracked under `EFormContentSecurityPolicy.RENDERED_FORM` (with `connect-src 'self'`, `object-src 'none'`, `base-uri 'none'`, `form-action 'self'`, `frame-ancestors 'self'`) paired with `_eform` write-privilege gating (`docs/eform-library-privilege.md`), while stored editor HTML previews stay strictly script-disabled (`STORED_EDITOR_DOCUMENT`, `script-src 'none'`).
