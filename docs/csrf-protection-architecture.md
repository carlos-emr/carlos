# CSRF Protection Architecture — CSRFGuard 4.5

> **Version**: OWASP CSRFGuard 4.5.0
> **Migrated from**: CSRFGuard 3.1.0 (February 2026)
> **Configuration**: `src/main/webapp/WEB-INF/Owasp.CsrfGuard.properties`

## Overview

CARLOS EMR uses [OWASP CSRFGuard 4.5](https://github.com/OWASP/www-project-csrfguard) for
Cross-Site Request Forgery protection. The implementation uses the **Synchronizer Token Pattern**
with session-scoped tokens, validated server-side on every state-changing request.

CSRF tokens are **automatically injected** into standard forms and legacy XMLHttpRequest helpers
that the CSRFGuard script can instrument. Developers do **not** need to manually add CSRF tokens to
plain JSP forms, but manual `fetch()` calls and custom AJAX helpers must send the CSRF token header
explicitly.

---

## Filter Chain Architecture

Four components work together: two custom filters and one servlet registered in `web.xml`,
plus one request wrapper instantiated internally by the validation filter.

### 1. `CsrfGuardScriptInjectionFilter` (mapped to `/*` for JSP forwards)

**Class**: `io.github.carlos_emr.carlos.app.CsrfGuardScriptInjectionFilter`

Auto-injects `<script src="contextPath/csrfguard"></script>` into HTML JSP responses before
`</head>` (or `</body>` when the page has no `</head>`). The filter mapping is intentionally limited to `FORWARD` dispatches so injection
happens at the JSP render layer without wrapping the top-level `REQUEST` response of the page servlet.
Do not re-add `REQUEST` dispatch unless the interaction of the wrappers with the page servlet and
JSP has been retested; double-wrapping has previously produced blank schedule pages even when the
controller itself completed successfully.

**How it works:**
- Wraps the `HttpServletResponse` with a `CaptureResponseWrapper` that captures `PrintWriter`
  output into a `CharArrayWriter`
- Binary responses (PDFs, images) using `getOutputStream()` pass through untouched
- After the filter chain completes, injects the script tag and writes the modified HTML

**Injection is skipped when:**
- Content-Type is not `text/html`
- The filter is explicitly remapped to top-level `REQUEST` dispatch and the request is AJAX
  (`X-Requested-With: XMLHttpRequest`). The deployed `FORWARD`-only mapping does not see
  top-level AJAX requests; it runs only while JSP views are rendered.
- CSRFGuard is disabled
- The response already contains a `/csrfguard` script reference (idempotency)
- The response used `getOutputStream()` instead of `getWriter()`
- The response was committed by `sendRedirect()` or `sendError()` during downstream processing
- The response contains neither `</head>` nor `</body>` and is treated as a fragment.

A JSP opened as its own document in a popup, tab or Administration iframe must render
`<html><head>…</head><body>…</body>`, or bootstrap its token explicitly inside the form.
Otherwise its classic POST has no client-populated token and is refused with HTTP 403.
The Issue Editor repair for #6078 uses the full document pattern from #6116.
`CaisicoreJspCsrfTokenRegressionUnitTest` checks the CAISI POST forms through the real filter;
`admin-issue-editor-save` verifies native Save and Edit and continued refusal of token-less POSTs.

**Operational invariant:** CSRF validation still runs on protected POST requests to pages through
`CarlosCsrfGuardFilter`. The `FORWARD`-only script-injection mapping changes where the client
script is added, not whether incoming mutating requests are validated.

If `CsrfGuard.getInstance()` fails inside `CsrfGuardScriptInjectionFilter`, the filter fails
closed with HTTP 503. Serving HTML without the script tag creates pages whose POSTs fail later
with harder-to-debug CSRF errors, so pass-through is not an acceptable degraded mode.

### 2. `CarlosCsrfGuardFilter` (mapped to `/*`)

**Class**: `io.github.carlos_emr.carlos.app.CarlosCsrfGuardFilter`

Validates CSRF tokens on incoming requests. Operates in **blocking mode** — requests that
fail validation are rejected, and configured actions (Log + Redirect) handle the response.

**Why a custom filter?** The stock `org.owasp.csrfguard.CsrfGuardFilter` does not wrap
`multipart/form-data` requests. When CSRFGuard extracts the CSRF token from a multipart
request body, it consumes the input stream, breaking downstream file upload processing.

**Multipart handling:**
- Detects multipart requests by a `multipart/` content type
- Wraps protected multipart requests with `MultiReadHttpServletRequest` so
  `CsrfValidator` and downstream servlets can both read the body.

**Multipart requests before login.** The filter runs before `LoginFilter`.
Outside `/ws/*`, a multipart POST, PUT, DELETE or PATCH requires a signed-in
session even on CSRF-exempt routes such as `/login` and `/logout`. A missing
or blank session user, or a sign-in that is still being completed, results in
**403** before the filter reads the body.
Login, password reset and MFA forms use URL encoding.

For protected multipart requests the filter also checks the RFC 2046 boundary
before buffering. The `Content-Type` must name exactly one, with 1 to 70 permitted
characters and no space at its end. `MultipartBoundary` reads the header by the letter:
a type, then `; name=value` for each parameter, with no space beside the equals sign. A
value without quotes has only the characters of a token, and one with quotes holds
neither a backslash nor a semicolon. A firewall in front of CARLOS therefore finds the
same boundary. Otherwise the answer is **400**. Browsers and the usual HTTP clients write
the header this way; `MultipartBoundaryUnitTest` lists what they send. A boundary that
itself contains `boundary=` is refused too: a simple reader would take the rest of it for
the boundary. So is every request, with or without a body, that has more than one
`Content-Type` header, because Tomcat goes by the first and another program perhaps by the
last. The packaged firewall refuses both as well (rules 200002 and 10090). A declared body
over the 50 MiB limit results in **413**. If no length is announced, the wrapper stops
at the limit while it reads the form, and the answer is the same. The form is read when
the token is looked for in it, or after the token in the header has proved valid.

Only `multipart/form-data` has fields. A token in the body of any other multipart type is
not found, so such a request needs the header.

A form that did not arrive whole, or that breaks a limit, has no fields at all, and
therefore no token. If the request has no token in a header either, the filter answers
**400** with the reason instead of a refusal that says nothing about the form. A script
sends its token in a header. If that one is missing or wrong, the answer is **403** and
the body is not read.

Exempt requests that pass the session check, unprotected safe methods and
exempt `/ws/*` requests continue with the original request object. The SOAP
transport separately rejects multipart bodies, including MTOM, with **415**.
`CarlosCsrfGuardFilterMultipartIntegrationTest` covers the filter behaviour
with the shipped configuration.

### 3. `MultiReadHttpServletRequest`

**Class**: `io.github.carlos_emr.carlos.app.MultiReadHttpServletRequest`

`HttpServletRequestWrapper` that caches the request body in a `ByteArrayOutputStream` on first
read and returns a new `ByteArrayInputStream` on subsequent reads. Used exclusively by
`CarlosCsrfGuardFilter` for multipart request dual-read support.

Behind `getParameter()`, which is how `CsrfValidator` reads a body token, stand the text fields that
`FormTexts` (package `app.mvc.upload`) reads from the cached body. The page servlet takes the same
object, and it finds the files of the form with the same walker, `MultipartParts`. There is no
second parser, so a body cannot show the filters one form and the page another.

The walker is Apache Commons FileUpload with limits of its own:

| What | Limit |
|---|---|
| Body | 50 MiB (`MAX_BODY_BYTES`) |
| Text fields | 256, with 16 MiB of text in all (`FormTexts.MAX_BYTES`) |
| Files | 256 |
| Headers of one part | 10 KiB |
| Boundary | exactly one, valid by RFC 2046 (above) |

Each part names its field, and perhaps its file, in one `Content-Disposition` header. `PartNames`
reads it by the letter, as `MultipartBoundary` does with the `Content-Type`, because the firewall
decides by the name of a field which rules its text has to pass. A part with two such headers, with a
parameter that comes twice, with a name in pieces (`name*0`, `filename*0`) or with a field name in
code (`name*`, or `=?UTF-8?B?…?=`) has no single name, and the form is refused. So is one with a
control character in the name of a field. Every other field name is taken as it was sent: ` method`
with a blank is another field than `method`, for the firewall and in a form without files too. Only a
field whose name is nothing but blanks is passed over. A file name may be in code. Where the plain `filename` comes with `filename*`, the plain one counts, as for
the firewall.

One difference between the two readers is left. In a field name the firewall drops a backslash before
a quote or another backslash, and CARLOS keeps it, because browsers send a backslash as a part of the
name. For the firewall such a name still has a quote or a backslash, and none of its rules for forms
names a field with one.
`FormTextsUnitTest` and `MultipartRequestUnitTest` list what is refused and what browsers and the
usual programs send.

A body that breaks a limit, ends early or cannot be read is refused as a whole. None of its fields
is used, neither by a filter nor by a page, and the log says why in one line without a field name
or a value. The page servlet then answers 400 with the reason, see [Web pages](web-pages.md#uploads).
The two upload servlets outside of it take their files from `getParts()`. Behind it stands the same
walker (`PostedParts`), so they get the parts that the filters have seen. `getParts()` fails for a
refused form, so no file of it is stored. The files lie in the temporary directory of the
application, readable by the account of CARLOS alone, and are deleted when the request ends.

### 4. CSRFGuard JavascriptServlet (mapped to `/csrfguard`)

**Class**: `org.owasp.csrfguard.servlet.JavaScriptServlet` (provided by CSRFGuard library)

Serves the dynamically generated `csrfguard.js` script that handles all client-side token
injection. Configured in `web.xml` as the `CsrfServlet` servlet.

The template it renders is **CARLOS's patched copy**,
`src/main/resources/csrfguard/carlos-csrfguard.js`, selected by
`JavascriptServlet.sourceFile = classpath:csrfguard/carlos-csrfguard.js`. See
[CARLOS patches to the client template](#carlos-patches-to-the-client-template).

**Session gate.** The servlet creates a session, and a master token in it, for any caller.
`CsrfGuardScriptSessionGateFilter` (mapped to `/csrfguard`, REQUEST only) therefore passes the
request on only when the caller's existing session holds login state: a logged-in `user`, the
forced-reset `loginCredentialsToken`, or a pending MFA challenge. Anyone else gets `200
text/javascript` with an inert comment body and `Cache-Control: no-store`, and no session is
created. An anonymous page that fetches the token (`csrfTokenFetch.js`, `carlosCsrfForm.js`)
finds none and refuses its POST, which is correct: every CSRF-protected route needs a session. The
public login and error pages (`loginfailed`, `errorpage`, `failure`, `securityError`,
`closenreload`) declare `session="false"` for the same reason.

---

## Client-Side Token Injection

The `csrfguard.js` script (served by the JavascriptServlet) automatically handles:

| Feature | Config Property | Current Value |
|---------|----------------|---------------|
| Hidden field injection into `<form>` elements | `injectIntoForms` | `true` |
| Token appended to form `action` URL | `injectFormAttributes` | `false` (redundant with hidden field; leaks token in URLs) |
| XHR/XMLHttpRequest header injection | controlled by `org.owasp.csrfguard.Ajax` | `true` |
| Dynamic DOM node token injection | `injectIntoDynamicNodes` | `true` (MutationObserver) |
| GET form injection | `injectGetForms` | `false` (GET is unprotected) |
| Link/attribute (`href`/`src`) injection | `injectIntoAttributes` | `false` (prevents token leakage via Referer) |
| Unprotected static file extensions | `UnprotectedExtensions` | `css,js,png,jpg,gif,svg,ico,woff,woff2,ttf,eot` |

**What this means for developers:**
- POST forms automatically get a hidden `CSRF-TOKEN` field injected by JavaScript
- `XMLHttpRequest` calls automatically get the token in a custom header
- Dynamically created DOM nodes (via AJAX page loads, JavaScript DOM manipulation) are
  automatically scanned and injected via `MutationObserver`, including forms nested inside an
  inserted fragment (CARLOS patch 2)
- A form built in script and submitted at once (`createElement('form')` … `form.submit()`)
  gets the token at submission time (CARLOS patch 3). Do not hand-roll token copying for new
  code; set `method="post"` and a real same-origin `action`.
- **Never disable a form's hidden inputs.** A page that makes a form read-only by setting
  `disabled` on every `form.elements` entry also disables the injected `CSRF-TOKEN` field, and a
  disabled control is not submitted. CSRFGuard only refreshes an existing token field's value, it
  never enables the field, so the POST is refused with 403 ("Required Token is missing from the
  Request") — this is what broke Delete on a saved flowsheet reading (issue #4715,
  `AddMeasurementData.jsp`). Disable only the visible controls (skip `type="hidden"`), and skip
  `<fieldset>`: disabling one disables every control nested in it. Do not rely on the token field
  being absent or present when your script runs; the `MutationObserver` can add it as soon as any
  script after the form has run.
- **No manual token handling is needed for `<form>` submissions or `XMLHttpRequest` calls**
- **`fetch()` calls require manual CSRF token inclusion** — CSRFGuard (as of 4.5) does
  **not** auto-intercept `fetch()`. New and finished pages send with
  [`carlosPage.send`](architecture/pages.md#requests-from-a-script), which adds the token. Older pages
  also use `getCsrfToken()` or the `postForm()` wrapper of
  `src/main/webapp/share/javascript/oscarMDSIndex.js`.

### CARLOS patches to the client template

CARLOS serves CSRFGuard 4.5.0's unminified client template with four marked patches
(issue #4130). The first three each fix a way the upstream script let a POST leave without a
token, which `CarlosCsrfGuardFilter` then rejected with a 403 the user never saw; the fourth
removes upstream's `unload` listeners:

| # | Upstream defect | Symptom | Patch |
|---|-----------------|---------|-------|
| 1 | `injectTokenForm()` found existing token fields with `Object.keys(form.elements)` and `form.elements[key].name` | A form with numerically named controls (dx code search results) threw `TypeError … reading 'name'`, and no later form on the page got a token | Walk `form.elements` by position; isolate each form's injection in `try`/`catch` |
| 2 | The dynamic-node `MutationObserver` only injected into added nodes that are themselves `<form>` | Forms inside HTML inserted with jQuery `.load()`/`.html()` (the Administration panel) had no token | Also inject into every `<form>` nested inside each added node |
| 3 | Injection runs at load and in a `MutationObserver` callback | A form built in script and submitted in the same task was posted before any callback ran (Unbill, Delete Template, eForm restore, RA settle, Messenger link …) | Wrap `HTMLFormElement.prototype.submit` and add a capture-phase `submit` listener; each injects the token just before submission |
| 4 | Two `unload` listeners: an `EventCache` flush (an old Internet Explorer leak workaround) and an unbound `MutationObserver.disconnect` | The disconnect threw `Illegal invocation` on every page exit; on desktop Chrome any `unload` listener keeps the page out of the back/forward cache, and Chrome is retiring the event | Register neither, and drop `EventCache`: only that flush emptied it, and it held every `XMLHttpRequest` the page sent. The listeners are not moved to `pagehide`: the flush would strip the token listeners from a page later restored from that cache |

Patch 3 adds the token only when the effective method is `post` and the effective action, resolved
against the document base, has exactly the page's own origin (scheme, host and port). That is
stricter than the upstream `isValidUrl()`, which compares the hostname alone, and a cross-origin
`<base href>` cannot make a relative action count as local. Both method and action honour a submit
button's `formmethod`/`formaction`. A missing or empty action counts as the current page.

Patch 3 also closes the reverse leak. The upstream load-time scan still fills forms that have no
`method` attribute, because pages read the token back with `new FormData(form)`. A submission
that is a GET, or that leaves the origin (for example through a submit button's `formaction`), is
sent without any token already in the form. The token fields are disabled only while the browser
builds the form data set, then enabled again, so scripts that read the form later still find the
token. A submit event that the page cancels, to post the form itself, keeps the token.

**Upgrading CSRFGuard:** diff the new jar's `META-INF/csrfguard.js` against the unmarked parts
of the CARLOS copy and re-apply the `CARLOS patch` blocks. Three checks guard the copy:
- `CsrfGuardConfigurationRegressionTest` fails when the upstream template gains a placeholder
  the copy lacks.
- `scripts/csrfguard-client-patch.test.js` (vm, part of `npm run test:scripts`) pins the patch
  behaviour.
- `npm run test:csrfguard-client-browser` runs the rendered template in Chromium. Point
  `CSRFGUARD_TEMPLATE` at the upstream file to watch it fail.

### Runtime-built and injected forms (`carlosCsrfForm.js`)

The client patches above fix these patterns for every page. `carlosCsrfForm.js` is the
explicit helper the converted call sites use on top of them: it fetches a token when the page
has none yet and fails closed with an alert instead of sending a POST that would be refused.
The upstream defects it was written for, each ending in a token-less POST that
`CarlosCsrfGuardFilter` answers with 403 (issue #4130):

1. **A form built and submitted in one handler.** `document.createElement('form')`,
   `appendChild`, `form.submit()` all run in one task. CSRFGuard's observer callback runs
   after that task, so the form has already left without a token.
2. **Forms nested in inserted HTML.** The observer injects only when the *added node* is
   a `<form>`. `$("#dynamic-content").load(...)` (the Administration shell, the report
   catchment shell) inserts containers whose descendants are the forms, and those forms
   are never tokenised.

A third, related failure: CSRFGuard's `injectTokenForm` enumerates `form.elements` by
key, so a form with a control named with a bare number (the dx code search used
`name="250"`) makes it throw. The page-load pass stops at that form, so it and every later
form are left without a token. Don't name controls with bare numbers.

Use `share/javascript/carlosCsrfForm.js` for both:

```jsp
<script src="${pageContext.request.contextPath}/share/javascript/carlosCsrfForm.js"></script>
```

```js
// Build, tokenise and submit in one call. For a popup, open it first, inside
// the click handler, so the popup blocker sees the user gesture.
window.open('', 'unbill_popup', 'width=720,height=700');
carlosPostForm(ctx + '/billing/CA/ON/BillingDeleteNoAppt',
    {billing_no: billingNo, demographic_no: patientNo, dboperation: 'delete_bill'}, {target: 'unbill_popup'});

// Or tokenise and submit a form you built yourself:
carlosSubmitForm(form);
```

Loading the script also tokenises, by itself, every same-origin POST form that is left
without a token: one pass after the page is parsed, then every form inside any
subtree inserted later. That covers `.load()` shells with no per-call code. The token
is taken from a populated `CSRF-TOKEN` input on the page, then from the pending
`csrf-token.jspf` bootstrap (`window.csrfTokenReady`), then from the CSRFGuard servlet.
If none of these yields a token, the form is **not** submitted and the user is told:
a POST that would only be refused is never sent. Cross-origin, `javascript:` and GET
forms are never touched. Unit tests are in `scripts/carlos-csrf-form.test.js`; the live
browser check is `scripts/csrf-runtime-forms-playwright-checks.js`.

A form that arrives in an AJAX fragment can also carry its own token. The Rx allergy
dialogue (`rx/AddReaction2.jsp`, issue #3355) renders
`<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>` inside the
fragment, so the form is tokenised before any client code sees it; the patches above then
keep that one field current instead of adding a second. `share/javascript/rx-allergy-dialog.js`
saves that form with `fetch()` and a url-encoded copy of the form's own data set, with no
`X-Requested-With` header, so the token is validated as a body parameter exactly as for the
classic post. A refusal is shown in the dialogue with the entered values kept (#3488).
`scripts/allergy-injected-form-csrf-playwright-checks.js` strips the token from the dialogue
request's header and from the save's body and asserts the live server answers 403 and writes
nothing.

### `X-Requested-With` is a LIST, not a single value

CSRFGuard's client script sets `X-Requested-With` to the value of
`org.owasp.csrfguard.JavascriptServlet.xRequestedWith` in `Owasp.CsrfGuard.properties`
(currently `OWASP CSRFGuard Project`) from inside its `XMLHttpRequest.send()` hijack. jQuery has already
called `setRequestHeader("X-Requested-With", "XMLHttpRequest")` by then, and the XHR
specification says a repeated `setRequestHeader` **combines** values with `", "` rather than
replacing them. So a plain `jQuery.ajax()` POST arrives at the server as:

```
X-Requested-With: XMLHttpRequest, OWASP CSRFGuard Project
```

`carlos-ajax.js` deliberately leaves the header to CSRFGuard (setting it itself would
duplicate `CSRF-TOKEN` the same way and fail validation), so its requests carry only the
marker.

**Never compare this header with `equals`.** Use
`io.github.carlos_emr.carlos.utility.RequestNegotiation.isAjax(request)`, which splits the
header and accepts either marker. An exact-match check classifies essentially every browser XHR
in CARLOS as a browser page request; `LogoutBroadcastFilter` then appends its heartbeat
`<script>` block to `text/html` AJAX replies, and any caller that renders the response body
shows that JavaScript to the user as text. That is exactly how the HRM report viewer came to
print JavaScript beside its comment box.

Every server-side reader of this header in CARLOS goes through `RequestNegotiation.isAjax`:

| Caller | What the misclassification cost |
|--------|--------------------------------|
| `LogoutBroadcastFilter` | appended its heartbeat `<script>` to `text/html` AJAX replies |
| `CsrfGuardScriptInjectionFilter` | injected the CSRFGuard `<script>` tag into AJAX replies |
| `PrivacyStatementAppendingFilter` | appended the confidentiality statement into AJAX reply bodies |
| `EctDisplayController.finalizeForward` | took `forward()` instead of `include()`, so Tomcat 11 truncated the encounter panel at the 8KB buffer boundary |
| `CppBoxController.list` | same truncation, for one CPP box of the chart |
| `ProviderScheduleController.changeStatus` | left the appointment-status reply as `text/html` instead of `text/plain`, so the decorating filters appended their script blocks to it |
| `efmformmanager.jsp` / `efmimagemanager.jsp` | would have re-emitted the jQuery `<script>` tags into an AJAX fragment (these two already split the header; they now share the one implementation) |

JSPs call it fully qualified in a scriptlet:
`io.github.carlos_emr.carlos.utility.RequestNegotiation.isAjax(request)`.

`PrivacyStatementAppendingFilter.HTTP_HEADER_NAME_AJAX_REQUESTED_WITH` and
`...HTTP_HEADER_VALUE_AJAX_REQUESTED_WITH` remain as deprecated public constants; they name the
header and the jQuery value correctly, but comparing a raw header against them is the mistake.

### Property Key Gotchas

CSRFGuard 4.5 has inconsistent property key naming. Several keys differ from what the
documentation or upstream examples suggest. Using the wrong key causes silent fallback to
defaults with no error logged. The correct keys (verified against the 4.5.0 JAR bytecode):

| Property | Correct Key | Common Wrong Key |
|----------|-------------|-----------------|
| Dynamic node injection | `...JavascriptServlet.injectIntoDynamicNodes` | `...injectIntoDynamicallyCreatedNodes` |
| Unprotected extensions | `...JavascriptServlet.UnprotectedExtensions` (capital U) | `...unprotectedExtensions` |
| Force synchronous AJAX | `org.owasp.csrfguard.forceSynchronousAjax` (no `JavascriptServlet.` prefix) | `...JavascriptServlet.forceSynchronousAjax` |
| XHR injection | `org.owasp.csrfguard.Ajax` | `...JavascriptServlet.injectIntoXhr` (does not exist) |

**To verify correct rendering**: Fetch the generated JavaScript from `/carlos/csrfguard` and
check that the substituted values match your configuration. Wrong property keys result in
default values being rendered silently.

---

## Token Configuration

| Property | Value | Purpose |
|----------|-------|---------|
| `TokenName` | `CSRF-TOKEN` | HTTP parameter name for the token |
| `SessionKey` | `CSRF-SESSION-KEY` | HttpSession attribute key for token storage |
| `TokenLength` | `32` | Characters in the generated token |
| `PRNG` | `DRBG` | Java standard deterministic random bit generator algorithm |
| `PRNG.Provider` | not set | Avoids pinning token generation to the Sun-specific provider |
| `TokenPerPage` | `false` | Single session-scoped token (not per-page) |
| `Rotate` | not set (default: `false`) | Token rotation disabled (see below) |

---

## Protected vs Unprotected

### Protected HTTP Methods

```properties
org.owasp.csrfguard.ProtectedMethods=POST,PUT,DELETE,PATCH
```

GET requests are unprotected by design — they should be idempotent/read-only per HTTP
specification. All state-changing operations must use POST/PUT/DELETE/PATCH.

### Unprotected Pages

```properties
org.owasp.csrfguard.unprotected.Soap=%servletContext%/ws/*
org.owasp.csrfguard.unprotected.Login=%servletContext%/index
org.owasp.csrfguard.unprotected.LoginDo=%servletContext%/login
org.owasp.csrfguard.unprotected.Logout=%servletContext%/logoutPage
org.owasp.csrfguard.unprotected.Rest=%servletContext%/ws/rs/*
org.owasp.csrfguard.unprotected.IconFiles=*.ico
```

Login, logout, SOAP/REST web service endpoints, and static icon files are excluded from
CSRF validation. SOAP/REST endpoints use their own authentication (OAuth 1.0a).

`POST /oneId/login` uses its own CSRF protection. `OneIdLoginPageBootstrap` puts a signed
`oneIdLaunchToken` in the login form without opening an anonymous session. The token is valid
for 15 minutes. `OneIdLoginController` checks the browser's origin information and verifies the token
using the shared ONE ID keyring. A same-origin submission with an expired token receives a
`303` redirect to `/index?login=oneIdExpired`, where the user can start again. The same
redirect applies to a pre-upgrade form with `CSRF-TOKEN` and no launch token when the
session has ended and `Sec-Fetch-Site` is `same-origin`. Neither redirect starts a sign-in.
Other missing or invalid tokens and failed origin checks receive `403`.

---

## Violation Handling

When a CSRF violation is detected:

1. **Log action** records the violation:
   ```
   CSRF violation: (user:%user%, ip:%remote_ip%, method:%request_method%, uri:%request_uri%, error:%exception_message%)
   ```
2. **Redirect action** sends the user to `/errorpage`

The `CarlosCsrfGuardFilter` logs a WARN and returns (the configured actions have already
executed by the time `CsrfValidator.isValid()` returns `false`).

---

## Referer Header Validation

CSRFGuard's JavascriptServlet supports Referer header checking as a defense-in-depth measure
against JavaScript Hijacking attacks that attempt to steal CSRF tokens from the dynamically
generated JavaScript file.

### Current Configuration

```properties
# Domain-based matching (ENABLED) — validates that the Referer header's domain matches
# the request's domain before serving csrfguard.js. If no Referer header is present
# (e.g., proxy strips it), the request is allowed through (no failure).
org.owasp.csrfguard.JavascriptServlet.refererMatchDomain = true

# Regex-based matching — evaluated ONLY when refererMatchDomain is false.
# When refererMatchDomain is true (as configured above), this pattern is NOT evaluated.
org.owasp.csrfguard.JavascriptServlet.refererPattern = .*
```

### When to Change These Settings

**`refererMatchDomain = true`** (current, recommended):
- Automatically compares the Referer header's host against the request's `Host` header
- Works correctly across all deployment domains without configuration changes
- Allows requests with no Referer header (common with proxies, privacy settings)
- **This is the recommended setting for most deployments**

**When to switch to `refererPattern` instead:**
- Set `refererMatchDomain = false` and configure `refererPattern` **only if** you need
  to restrict the JavascriptServlet to specific URL patterns beyond domain matching
- Example: multi-tenant deployment where you want to restrict by subdomain or path
- The pattern is a Java regex matched against the full Referer URL

**`refererPattern` examples:**
```properties
# Allow only HTTPS from a specific domain:
org.owasp.csrfguard.JavascriptServlet.refererPattern = https://emr\.example\.com/.*

# Allow HTTP or HTTPS from a specific domain:
org.owasp.csrfguard.JavascriptServlet.refererPattern = https?://emr\.example\.com/.*

# Allow any subdomain of example.com:
org.owasp.csrfguard.JavascriptServlet.refererPattern = https?://[a-z]+\.example\.com/.*
```

**Important**: When `refererMatchDomain = true`, the `refererPattern` value is irrelevant —
it is not evaluated. Change `refererPattern` only if you also set `refererMatchDomain = false`.

---

## Token Rotation — Intentionally Disabled

Token rotation (`org.owasp.csrfguard.Rotate`) is **intentionally disabled** and must not be
enabled without significant engineering work.

### Why rotation is disabled

1. **Multi-tab breakage**: CSRFGuard's `TokenHolder` is per-session. When `Rotate=true`, a
   successful POST from Tab A rotates the token, instantly invalidating the token held by
   Tab B's JavaScript. EMR users routinely have 5-10 tabs open (patient charts, scheduling,
   billing). The next action in Tab B fails with a CSRF violation.

2. **AJAX race conditions**: With `org.owasp.csrfguard.Ajax=true`, concurrent AJAX requests (auto-save,
   lab polling, messaging) race to use the pre-rotation token. Only the first succeeds.

3. **Clinical data loss**: A CSRF validation failure during prescription save or clinical
   note submission means lost work in a healthcare context.

4. **OWASP alignment**: The [OWASP CSRF Prevention Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html)
   recommends the Synchronizer Token Pattern without requiring per-request rotation.
   Per-session tokens with HTTPS are considered sufficient. CSRFGuard ships with
   `Rotate=false` as the default.

### What enabling rotation would require

Beyond setting `Rotate=true`, you would need:
- A `BroadcastChannel` or `localStorage`-based mechanism to propagate new tokens to all
  open tabs after each rotation
- Retry logic for AJAX requests that fail during token propagation lag
- Extensive testing across all multi-tab clinical workflows
- This is high-effort, high-risk, low-value given that session tokens already prevent CSRF
  when combined with HTTPS and SameSite cookies

### Rotate property vs Rotate action

CSRFGuard has two independent "rotate" concepts:
- **`org.owasp.csrfguard.Rotate`** (boolean property) — rotates token after every *successful*
  validation. This is what's discussed above.
- **`org.owasp.csrfguard.action.Rotate`** (action class) — rotates token on *validation failure*
  as a defensive measure. This is not configured in CARLOS because it would compound the
  multi-tab problems described above.

---

## SLF4J Logging Bridge

CSRFGuard 4.x uses SLF4J 2.x natively. The `log4j-slf4j2-impl` bridge dependency routes
SLF4J calls to the application's Log4j2 backend:

```xml
<dependency>
    <groupId>org.apache.logging.log4j</groupId>
    <artifactId>log4j-slf4j2-impl</artifactId>
    <version>${log4j2.version}</version>
</dependency>
```

Without this bridge, CSRFGuard logging silently falls back to SLF4J's NOP logger and all
CSRF-related log messages (including violation warnings) are lost.

**Logger name**: `org.owasp.csrfguard` — configure level in `log4j2.xml`.

---

## Troubleshooting

### CSRF validation failures after login

**Symptom**: First POST after login fails with CSRF violation, then works after redirect.

**Cause**: Session does not yet have tokens generated. The `CarlosCsrfGuardFilter` generates
tokens via `TokenService.generateTokensIfAbsent()` on each request, but if the first request
to a protected page is a POST, no token exists yet.

**Fix**: Ensure `index` and `login` are in the unprotected pages list (they are).
The login flow creates the session and generates tokens on the first GET to a protected page.

### Forms not submitting (403 or redirect to error page)

**Check**:
1. View page source — confirm `<script src="/carlos/csrfguard"></script>` is present in `<head>`
2. Browser dev tools (Network tab) — confirm the `csrfguard` script loaded successfully
3. Browser dev tools (Elements tab) — confirm forms have a hidden `CSRF-TOKEN` input, and that it
   is not `disabled` (a read-only form that disables every control omits the token from the POST)
4. If the script tag is missing, check `CsrfGuardScriptInjectionFilter` is mapped in `web.xml`
5. If the hidden input is missing, check browser console for JavaScript errors
6. If the form is built in JavaScript or arrives inside `.load()`-injected HTML, submit it
   through `carlosPostForm` / `carlosSubmitForm` and load `carlosCsrfForm.js` (see
   "Runtime-built and injected forms" above)
7. For a form built in script, confirm the request payload (Network tab) carries `CSRF-TOKEN`.
   If it does not, check that the form's method is `post` and its action is same-origin: the
   submit-time patch deliberately skips anything else

### AJAX requests failing with CSRF violation

**Check**:
1. Confirm `org.owasp.csrfguard.Ajax=true` in `Owasp.CsrfGuard.properties`
2. Confirm the AJAX request is using `XMLHttpRequest` (not `fetch` without interception)
3. CSRFGuard's `csrfguard.js` patches `XMLHttpRequest.prototype.open` and `send` — if a
   library replaces these after the script loads, injection breaks
4. For `fetch()` API calls: CSRFGuard 4.5 does **not** auto-intercept `fetch()`. Use
   `carlosPage.send`, which includes the token (see [Requests from a script](architecture/pages.md#requests-from-a-script))
5. A 403 can also mean that the session has ended: the token goes with it. The first request after the end is
   sent to `/logoutPage` instead

### No CSRF log messages appearing

**Check**:
1. Confirm `log4j-slf4j2-impl` is in the deployed WAR (`WEB-INF/lib/log4j-slf4j2-impl-*.jar`)
2. If missing, SLF4J falls back to NOP logger. Check Tomcat startup logs for:
   `SLF4J(W): No SLF4J providers were found`
3. Configure logger level in `log4j2.xml`: `<Logger name="org.owasp.csrfguard" level="debug"/>`

### Large pages not getting CSRF script injected

The `CsrfGuardScriptInjectionFilter` captures writer-based HTML output in memory with a
`CharArrayWriter` and then injects the CSRF script before writing the final response. It does not
increase the servlet response buffer, because Tomcat 11 forwards can reject late `setBufferSize()`
calls after a JSP has obtained its writer. If injection is missing, check for early direct writes to
the underlying response, `ServletOutputStream` use, committed-response redirects/errors, or a
non-HTML `Content-Type` that forced passthrough.

---

## Configuration Source of Truth

### Single Source of Truth: `Owasp.CsrfGuard.properties`

**All functional CSRFGuard configuration must live in `Owasp.CsrfGuard.properties`.** This is the
CSRFGuard 4.x design intent — the properties file is authoritative for every setting that controls
CSRF behaviour.

`web.xml` is intentionally minimal. It contains **only the bootstrap wiring** that the servlet
container requires:

| What | Why it must be in web.xml |
|------|--------------------------|
| `Owasp.CsrfGuard.Config` context-param | Tells the `CsrfGuardServletContextListener` where to find the properties file |
| `CsrfGuardServletContextListener` | Loads CSRFGuard at application startup |
| `CsrfGuardHttpSessionListener` | Cleans up tokens when sessions are destroyed |
| `CarlosCsrfGuardFilter` + mapping | Registers the custom validation filter |
| `CsrfServlet` + mapping (`/csrfguard`) | Registers the servlet that serves `csrfguard.js` |
| `CsrfGuardScriptSessionGate` + mapping (`/csrfguard`) | Keeps the servlet from creating sessions for callers that have not started to log in |

Nothing else should be in `web.xml` for CSRFGuard. Adding functional configuration there creates
a dual-source-of-truth problem: a developer reading only the properties file would not see the
override, and removing the `web.xml` override (thinking the properties file is authoritative)
silently changes behavior.

### Environment-Specific Overrides: The Overlay File

For settings that legitimately differ between environments (development vs production), use the
**CSRFGuard overlay file** rather than `web.xml` context-params.

The overlay file is picked up automatically because `Owasp.CsrfGuard.properties` configures
`ConfigurationAutodetectProviderFactory` with this hierarchy:

```properties
org.owasp.csrfguard.configOverlay.hierarchy = \
    classpath:Owasp.CsrfGuard.properties, \
    classpath:Owasp.CsrfGuard.overlay.properties
```

Files on the right override files on the left. `Owasp.CsrfGuard.overlay.properties` is resolved
from the runtime classpath, which in Tomcat includes `WEB-INF/classes/`. If the file does not
exist, the factory silently falls back to the base properties with no error.

#### Creating a Development Overlay

Create `src/main/resources/Owasp.CsrfGuard.overlay.properties` (this ends up in
`WEB-INF/classes/` in the WAR):

```properties
# Owasp.CsrfGuard.overlay.properties — DEVELOPMENT OVERRIDES ONLY
# Do NOT commit this file to production deployments.
# This file is automatically applied on top of Owasp.CsrfGuard.properties
# by ConfigurationAutodetectProviderFactory.

# Enable config dump at startup (useful for debugging token/property issues)
org.owasp.csrfguard.Config.Print = true

# Drop to debug logging (also requires log4j2.xml change: set org.owasp.csrfguard to debug)
# org.owasp.csrfguard.Enabled = true
```

**Important**: Add `Owasp.CsrfGuard.overlay.properties` to `.gitignore` or production deployment
manifests. It should never be committed for production — its absence is the production state.

#### Why Not Use `web.xml` Context-Params for Overrides?

The `web.xml` context-param mechanism (`<context-param>Owasp.CsrfGuard.Config.Print</context-param>`)
is supported by CSRFGuard as a deployment-time escape hatch. It has two problems as a regular
configuration mechanism:

1. **Hidden override**: The properties file appears to be the authoritative source, but the
   `web.xml` param silently wins. Developers reading the properties file see misleading values.
2. **Not scalable**: Each environment-specific value requires a separate `web.xml` edit, which is
   part of the WAR and affects all environments. The overlay file approach is WAR-independent.

The overlay file approach matches how other CARLOS subsystems handle environment variation
(Spring's `over_ride_config.properties` pattern).

### CSRFGuard Configuration Quick Reference

| Setting | Where it lives | Notes |
|---------|---------------|-------|
| Token name, length, PRNG | `Owasp.CsrfGuard.properties` | Always in properties |
| Protected HTTP methods | `Owasp.CsrfGuard.properties` | Always in properties |
| Unprotected pages/URLs | `Owasp.CsrfGuard.properties` | Always in properties |
| JavaScript injection settings | `Owasp.CsrfGuard.properties` | Always in properties |
| Config.Print (production) | `Owasp.CsrfGuard.properties` → `false` | Must be `false` in properties |
| Config.Print (development) | `Owasp.CsrfGuard.overlay.properties` → `true` | Override in overlay only |
| Config file path pointer | `web.xml` | Must stay in web.xml |
| Listeners | `web.xml` | Must stay in web.xml |
| Filter + Servlet registration | `web.xml` | Must stay in web.xml |

---

## File Reference

| File | Purpose |
|------|---------|
| `src/main/java/.../app/CarlosCsrfGuardFilter.java` | CSRF token validation filter |
| `src/main/java/.../app/CsrfGuardScriptInjectionFilter.java` | Auto-injects csrfguard script tag |
| `src/main/java/.../app/MultiReadHttpServletRequest.java` | Multipart request dual-read wrapper |
| `src/main/webapp/WEB-INF/Owasp.CsrfGuard.properties` | CSRFGuard configuration |
| `src/main/webapp/WEB-INF/web.xml` | Filter chain and servlet mappings |
| `pom.xml` | CSRFGuard 4.5.0 + SLF4J bridge dependencies |
| `src/main/webapp/js/carlosPage.js` | `send`, `get` and `load`: the requests of the scripts of a page, see [Requests from a script](architecture/pages.md#requests-from-a-script) |
| `src/main/webapp/share/javascript/carlosCsrfForm.js` | Knows the token of the session; forms that a script builds |

---

## Migration History

- **February 2026**: Migrated from CSRFGuard 3.1.0 to 4.5.0
  - Replaced `OscarCsrfGuardFilter` (CSRFGuard 3.x API) with `CarlosCsrfGuardFilter`
  - Added `CsrfGuardScriptInjectionFilter` for automatic `<script>` tag injection (new — eliminates manual script tags in JSPs)
  - Removed manual `<script src="csrfguard">` tags from ~51 JSPs (now auto-injected)
  - Removed dead `${_csrf.parameterName}`/`${_csrf.token}` Spring Security EL expressions from ~12 JSPs
  - Added `log4j-slf4j2-impl` bridge for SLF4J 2.x logging
  - Added `PATCH` to protected methods
  - Enabled `refererMatchDomain` for JavaScript Hijacking defense
  - Switched from `DOMNodeInserted` event to `MutationObserver` for dynamic DOM injection
  - Disabled `injectFormAttributes` (redundant with hidden field injection; leaked tokens in URLs)
  - Fixed three silent property key mismatches (see Property Key Gotchas section above):
    - `injectIntoDynamicallyCreatedNodes` → `injectIntoDynamicNodes` (MutationObserver was silently disabled)
    - `unprotectedExtensions` → `UnprotectedExtensions` (static asset list was silently empty)
    - `JavascriptServlet.forceSynchronousAjax` → `forceSynchronousAjax` (wrong prefix, moot with TokenPerPage=false)
  - Added defensive 403 fallback in `CarlosCsrfGuardFilter` for uncommitted invalid responses
  - Added `RollingFile` appender for CSRF logging (10 MB size limit, 7-day retention) with dedicated `org.owasp.csrfguard` logger
