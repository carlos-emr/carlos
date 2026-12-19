# Clean-Room Specification — Track 1 Batch 4b: eForm APCache, Client Libraries & Signature Pad Views

- **Document Type:** IEEE 830 Behavioral & Interface Specification (Clean-Room v2.1, Role A)
- **Target Branch:** `release/2026.08` (Java 25, Spring 7, Struts 7, JSTL / CARLOS OWASP Taglib, Vanilla JS / jQuery 3.7.1)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later` (CARLOS standard header)

---

## Scope & Purpose

This specification defines the observable external contracts, behavioral requirements, security invariants, and acceptance criteria for **Track 1 Batch 4b** of CARLOS EMR (`release/2026.08`). Batch 4b delivers seven clean-room components covering eForm AP database-tag caching, eForm client helpers, and tablet signature capture:

1. **`/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp`** plus a dedicated clean-room GET/HEAD-only Struts 7 MVC `*2Action` (mapped to Tier A action name `eform/efmformapconfig_lookup` in `struts-eform.xml`, with the stale `EFormViewRoutes` entry retired in Phase C), its lookup service, and an immutable Java 25 ViewModel record.
2. **`/WEB-INF/jsp/library/eforms/signatureControl.jsp`** — scriptlet-free JavaScript view rendered from the `eformSignatureEnabled` and `bundleLocale` request attributes populated by untouched `io.github.carlos_emr.carlos.library.eforms.gate.ViewSignatureControl2Action`.
3. **`/WEB-INF/jsp/signature_pad/tabletSignature.jsp`** — scriptlet-free HTML5 signature pad view rendered from the request attributes populated by untouched `io.github.carlos_emr.carlos.signature.gate.ViewTabletSignature2Action`.
4. **`src/main/webapp/library/eforms/APCache.js`** — clean-room client library for eForm AP tag AJAX lookups and local mapping composition.
5. **`src/main/webapp/share/css/TabletSignature.css`** — clean-room functional stylesheet for the embedded signature pad view.
6. **`src/main/webapp/library/eforms/imageControl.js`** — clean-room jQuery plugin converting `${oscar_image_path}` image URLs between runtime URLs and template placeholders.
7. **`src/main/webapp/library/eforms/printControl.js`** — clean-room client library injecting PDF/Submit-and-PDF form buttons and posting the server-side `print` / `skipSave` parameters.

**Boundary Rule:** Untouched `io.github.carlos_emr.carlos.eform.ApCacheLookupParameterResolver` MUST remain unmodified. All saved-form role-restriction checks, single-load `EFormData` optimization, positive 32-bit `fid` validation, and `demographicNo` integer canonicalization reside inside Role B's APCache action and service.

All three JSPs MUST contain **zero raw JSP scriptlets** (`<% ... %>` and `<%= ... %>`), enabling removal of `signatureControl.jsp` and `tabletSignature.jsp` from `src/test/resources/policy/jsp-raw-scriptlet-baseline.txt` while keeping `efmformapconfig_lookup.jsp` scriptlet-free.

---

## External Contracts

### 1. Tier A Struts Action Routes & Content Types

| Struts Config | Action Name | Allowed Methods | Required Privilege | View / Content-Type |
|---|---|---|---|---|
| `struts-eform.xml` | `eform/efmformapconfig_lookup` | `GET`, `HEAD` (`405` + `Allow: GET, HEAD` otherwise) | `_eform` READ + `_eform.<roleType>` (on role-restricted saved `fdid`) + patient access | `/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp` (HTML `<input type="hidden">` fragment) |
| `struts-integration.xml` | `library/eforms/signatureControl`, `library/eforms/signatureControl.jsp` | `GET`, `HEAD` (`405` + `Allow: GET, HEAD` otherwise) | Authenticated session + `_eform` WRITE | `/WEB-INF/jsp/library/eforms/signatureControl.jsp` (`text/javascript; charset=UTF-8`) |
| `struts-integration.xml` | `signature_pad/tabletSignature` | `GET`, `HEAD` (`405` + `Allow: GET, HEAD` otherwise) | Authenticated session + capture module/patient write privilege | `/WEB-INF/jsp/signature_pad/tabletSignature.jsp` (`text/html; charset=UTF-8`) |

### 2. Untouched External Consumer Contracts (`CLEAN_BASE`)

1. **APCache Wire & Client Consumers** (`WEB-INF/eform-assets/editControl2.js`, `EFormBrowserPdfService.java`, `EFormApCacheForPdfGenerationServlet.java`, `scripts/fixtures/eform/apcache-renderer-bridge.html`, `scripts/apcache-lookup-query.test.js`, `scripts/lib/apcache-negative-fault-proof.js`, `scripts/rtl-measurement-browser-check.js`):
   - **Global factory & mapping type:** `createCache(options)` returning a cache object exposing `values`, `flushCache`, `put(key, value)`, `get(key)`, `contains(key)`, `isEmpty(key)`, `addMapping(mappingOptions)`, `getMapping(name)`, and `lookup(key, timeoutMillis, handlers)` — **NO `clear()` method** (`APCache.js` has never defined `clear()`). Mapping objects expose `name`, `values`, `onStoreInCache`, and `onCacheResponse`.
   - **HTTP wire contract:** `GET` requests carrying `oscarAPCacheLookupType`, repeated `key` parameters, and either the page query string (plus `demographic_no` when absent from the query string) for interactive `efmformapconfig_lookup` lookups or ONLY the built lookup query when targeting `#carlosEformRendererApCacheUrl`.
   - **Response HTML fragment contract:** Parsed with `jQuery(response)` over `<input type="hidden">` elements:
     - Exactly one `<input type="hidden" name="oscarAPCacheLookupType" value="..."/>` echoing the requested lookup type.
     - Optional `<input type="hidden" name="oscarAPCacheLookupFailures" value="..."/>` (present ONLY when one or more keys failed to resolve), treated as a reserved comma-separated failure list that displays `#carlos-apcache-lookup-failure` (`role="alert"`, class `DoNotPrint`) rather than entering the cache.
     - One `<input type="hidden" name="<key>" value="<val>"/>` per resolved entry.
2. **Signature Control Consumers** (`WEB-INF/jsp/eform/eformGenerator.jsp`, `WEB-INF/eform-assets/editControl2.js`, `WEB-INF/jsp/rx/ViewScript2.jsp`, `WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp`, `scripts/tablet-signature-browser-check.js`):
   - Public globals when `eformSignatureEnabled` is `true`:
     - `signatureControl.initialize(options)` (accepting eForm options `{ eform, height, width, top, left, right, bottom, demographicNo }` and non-eForm options `{ sigHTML, demographicNo, signatureInput, signatureDisplay, signatureValue, refreshImage, signatureHandler }`)
     - `storedSignatureUrl(raw)` (called directly by `editControl2.js`)
   - DOM selectors: `#signatureDisplay` (and `#signatureHolder` positioning compatibility where present), `#signatureInput` (fallback container inside `.DoNotPrint`), `#signatureValue`, and mounted iframe `#signatureFrame` (`500` × `132` embed container matching `ViewScript2.jsp` and `ConsultationFormRequest.jsp`).
3. **Tablet Signature Pad Consumers** (`share/javascript/TabletSignature.js`, `scripts/rx-signature-association.test.js`, `scripts/tablet-signature-browser-check.js`):
   - Top-level JS globals defined before `TabletSignature.js` load: `contextPath` (string), `_in_window` (boolean), `requestIdKey` (string), `previewImageUrl` (string), `storedImageUrl` (string).
   - Callbacks/hooks owned by `TabletSignature.js` & parent window: `OnSignEvent`, `parent.signatureHandler`.
   - Required DOM elements: `<canvas id="canvas">` (sized `500` × `100` by `TabletSignature.js`), `#clear`, `#save`, `#signMessage`, `#signatureForm`, `#signatureImage`, `#signatureForm [name="signatureRequestId"]`, explicit CSRF token input, and hidden form inputs `source` (`"IPAD"`), `demographicNo`, `ModuleType`, `saveToDB`.
   - Save endpoint response fragment parsed by `TabletSignature.js`: `<input type="hidden" name="signatureId" value="..."/>` (with optional `X-Carlos-Next-Signature` header rotating `signatureRequestId`).
4. **Image Control Consumer** (`WEB-INF/eform-assets/editControl2.js`):
   - jQuery plugin methods on `jQuery.fn`: `convertImageNodes()`, `convertImagePaths(htmlValue, imageBasePath)`, `restoreImagePaths(htmlValue)`.
   - Reads global `cfg_isrc` when an explicit base path is not supplied; uses attribute `template` on `<img>` elements to round-trip `${oscar_image_path}` (literal or percent-encoded `$%7Boscar_image_path%7D`).
5. **Print Control Consumers** (`WEB-INF/jsp/eform/eformGenerator.jsp`, `WEB-INF/jsp/eform/visualEformEditor.jsp`, `eform/eformFloatingToolbar/eform_floating_toolbar.js`, `WEB-INF/eform-assets/editControl2.js`, `AddEForm2ActionPrintAliasUnitTest.java`, `AddEForm2ActionTemplateWriteUnitTest.java`, `scripts/rtl-measurement-browser-check.js`, `scripts/eform-toolbar-browser-check.js`, `scripts/eform-rtl-attachment-pdf-playwright-checks.js`):
   - Global object `printControl` with `initialize()` (run on DOM ready) and global function `submitPrintButton(save)`.
   - Injects `input[name='pdfButton']` (`"PDF"`) and `input[name='pdfSaveButton']` (`"Submit & PDF"`) beside `input[name='SubmitButton']`, and sets `input[name='PrintSaveButton']` value to `"Submit & Print"` when present.
   - Manages hidden form inputs `#printHolder` (`name="print"`) and `#saveHolder` (`name="skipSave"`), interoperates with `needToConfirm`, `#Letter`, `saveRTL()`, and `editControlContents('edit')`, and posts to `AddEForm2Action` where `print=true` triggers PDF download (`skipSave=true` = preview with no template write and no auto-close; `skipSave=false` = submission with template write and `isSuccess_Autoclose="true"`).

### 3. Existing Non-Target Server Collaborators (DO NOT MODIFY)

- **`ApCacheLookupParameterResolver`**: `resolveFid(HttpServletRequest)`, `namesSavedForm(HttpServletRequest)`, `resolveDemographicNo(HttpServletRequest)`, `mayReadPatient(SecurityInfoManager, LoggedInInfo, String)`.
- **`EForm` / `EFormLoader` / `DatabaseAP` / `EFormUtil`**: `EFormLoader.getInstance()`, `EFormLoader.getAP(String)`, `new EForm(String fid, String demographicNo)`, `form.parameterizeAllFields(String)`, `DatabaseAP.isJsonOutput()`, `DatabaseAP.parserGetNames(String)`, `EFormUtil.getValuesOrNull(ArrayList<String>, ParameterizedSql, Integer)`, `EFormUtil.getJsonValuesOrNull(ArrayList<String>, ParameterizedSql, Integer)`, `DatabaseAP.renderOutput(String, ArrayList<String>, ArrayList<String>)`.
- **`EFormDataDao` / `EFormData` / `SecurityInfoManager` / `LogAction` / `LogConst` / `SafeEncode` / `LogSafe` / `PreventionDatePrecisionException`**.
- **`ViewSignatureControl2Action`**: sets request attributes `eformSignatureEnabled` (`boolean`) and `bundleLocale` (`Locale`).
- **`ViewTabletSignature2Action`**: sets request attributes `DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY` (`"signatureRequestId"`), `"captureModule"`, and `"capturePatient"`.

---

## Behavioral Requirements

### BR-4B-01: APCache Lookup Action, Service & Scriptlet-Free `efmformapconfig_lookup.jsp`

1. **Routing, Constructors & HTTP Method Gate:**
   - Map `eform/efmformapconfig_lookup` in `struts-eform.xml` to a fresh Struts 7 `*2Action` extending `ActionSupport` (or `BaseEFormView2Action`).
   - Provide BOTH an `@Autowired` DI constructor AND a **public no-arg constructor** (resolving non-target CARLOS beans via `SpringUtils.getBean(...)` and wiring Role B's internal lookup service directly) so black-box Struts harnesses instantiate it via `getConstructor().newInstance()`.
   - Allow ONLY `GET` and `HEAD`; reject `POST` and all other HTTP methods with header `Allow: GET, HEAD`, HTTP status `405`, and return `NONE`.
2. **Authorization, Single Saved-Form Load & Non-Oracle Parameter Resolution:**
   - Require `_eform` READ privilege via `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)`. On denial, respond HTTP `403` (`"Access denied"`) and return `NONE`.
   - Branch on `ApCacheLookupParameterResolver.namesSavedForm(request)`:
     - **Saved-form branch (`namesSavedForm == true`):**
       - Parse `request.getParameter("fdid")` as a 32-bit `Integer` (denying non-integer/overflow inputs).
       - Load `EFormData` **once** via `EFormDataDao.find(Integer.valueOf(fdid))`.
       - Verify `EFormData` is non-null AND its `formId` is non-null.
       - **Form role-type restriction:** If `saved.getRoleType()` is non-blank and not `"null"`, require `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform." + roleType.trim(), SecurityInfoManager.READ, null)`.
       - Derive `fid` from `saved.getFormId()` and `demographicNo` from `saved.getDemographicId()` (never from query parameters).
       - Verify `ApCacheLookupParameterResolver.mayReadPatient(SecurityInfoManager, loggedInInfo, demographicNo)`.
       - Every refusal on this branch MUST return the **identical HTTP `403` (`"Access denied"`)** response so callers cannot probe whether a saved `fdid` exists or is role-restricted.
     - **Direct-form branch (`namesSavedForm == false`):**
       - Resolve `fid = ApCacheLookupParameterResolver.resolveFid(request)` and validate it parses as a **positive 32-bit integer** (`> 0`, catching `NumberFormatException` on overflow). Respond HTTP `400` (`"Invalid fid"`) and return `NONE` when invalid.
       - Resolve `demographicNo = ApCacheLookupParameterResolver.resolveDemographicNo(request)` and verify `ApCacheLookupParameterResolver.mayReadPatient(...)` (HTTP `403` `"Access denied"` on refusal).
   - **Demographic Number Canonicalization:** After patient-access authorization succeeds, whenever `demographicNo` is present and not blank or literal `"null"`, parse it defensively as an integer (returning HTTP `403` `"Access denied"` on malformed input) and canonicalize via `Integer.toString(parsed)` so inputs with a leading `+` (e.g., `"+5"`) normalize cleanly to `"5"`. Guard parsing defensively inside the lookup service as well.
3. **Cold-Start Loader & EForm Context Initialization:**
   - Invoke `EFormLoader.getInstance()` before looking up any AP keys so `apconfig.xml` is loaded on cold start.
   - Instantiate `new EForm(fid, canonicalDemographicNo)`, set provider number from the existing session's `"user"` attribute (never creating a new HTTP session), and set `appointmentNo` ONLY when request parameter `appointment` consists solely of ASCII digits (otherwise `null`).
4. **Per-Key Lookup Execution:**
   - Read all requested `key` parameter values in request order (treating null as empty) and produce ordered `(key, renderedValue)` entries plus an ordered list of unresolved key names.
   - For each key:
     - Look up its `DatabaseAP` via `EFormLoader.getAP(key)`.
     - **Unconfigured key (`null`):** Log an error containing ONLY `LogSafe.sanitize(key)` and `fid` (zero PHI), record the key as unresolved, and emit `""`.
     - **Blank or null SQL (`ap.getApSQL() == null || ap.getApSQL().isBlank()`):** Treat as a static literal AP and emit `ap.getApOutput()` (coalesced to `""`) without executing SQL.
     - **SQL-backed AP:**
       1. Parameterize via `form.parameterizeAllFields(sql)` and extract output placeholder names via `DatabaseAP.parserGetNames(outputTemplate)`.
       2. Execute against the canonical `Integer` patient ID (or `null` when unbound) using `EFormUtil.getJsonValuesOrNull(...)` when `ap.isJsonOutput()` is `true` and `EFormUtil.getValuesOrNull(...)` when `false` so query failures remain distinguishable from healthy zero-row results.
       3. Evaluate the returned list in strict priority order:
          - `null` (query error or blocked query): log error with sanitized key and `fid` only, mark unresolved, emit `""`.
          - Empty placeholder list (`placeholderNames.isEmpty()`): constant output template with no placeholders — preserve `outputTemplate` untouched (**must precede** empty-results handling).
          - Empty result list (`values.isEmpty()`): healthy zero-row result — emit `""` and do **NOT** mark unresolved.
          - Size mismatch (`values.size() != placeholderNames.size()`): log error, mark unresolved, emit `""`.
          - Valid values: when `ap.isJsonOutput()` is `true`, render raw JSON values via `DatabaseAP.renderOutput(...)` without HTML-encoding so JSON syntax stays valid; when `ap.isJsonOutput()` is `false`, HTML-encode every returned value using CARLOS's null-safe OWASP HTML encoder before substituting into `DatabaseAP.renderOutput(...)` (mandatory stored-XSS defense for Rich Text Letters and eForms).
     - **Per-key exception isolation:**
       - Catch `PreventionDatePrecisionException`: mark key unresolved and emit `"Prevention timing requires review"`.
       - Catch any other `Exception`: log error with sanitized key and `fid` only (zero PHI), mark key unresolved, and emit `""`.
5. **PHI-Safe Read Audit:** When a lookup runs for a positive canonical patient ID, emit a PHI-safe `LogAction` read audit entry recording the provider, patient ID, and `fid` (never returned clinical values or SQL text).
6. **Immutable ViewModel & Scriptlet-Free `efmformapconfig_lookup.jsp`:**
   - Expose an immutable Java 25 ViewModel record carrying `lookupType` (coalesced to `""`), ordered lookup entries, and comma-joined unresolved keys.
   - `efmformapconfig_lookup.jsp` uses JSTL (`jakarta.tags.core`) and CARLOS encoder (`carlos`) with zero raw scriptlets to emit `<input type="hidden" name="oscarAPCacheLookupType" value="..."/>`, each `<input type="hidden" name="..." value="..."/>`, and (only when unresolved keys are non-empty) `<input type="hidden" name="oscarAPCacheLookupFailures" value="..."/>`, encoding every attribute via `htmlAttribute`.

### BR-4B-02: Scriptlet-Free `signatureControl.jsp`

1. **Page Directives, Localization & Feature Gate:**
   - Emit `text/javascript; charset=UTF-8` with `pageEncoding="UTF-8"`, JSTL (`jakarta.tags.core`, `jakarta.tags.fmt`), CARLOS encoder (`carlos`), and zero raw scriptlets.
   - Configure JSTL locale from `bundleLocale` and bundle `"oscarResources"`, reading message keys `tabletSignature.msgSavedSignatureNotShown` and `tabletSignature.msgNewSignatureNotAdded`.
   - Wrap the entire emitted script in `<c:if test="${eformSignatureEnabled}"> ... </c:if>` so no `signatureControl` global is defined when disabled.
   - Encode `pageContext.request.contextPath` and both localized message strings exclusively via `${carlos:forJavaScript(...)}`.
2. **Public Client API & Same-Origin URL Validation:**
   - Expose ONLY the two required public globals: `storedSignatureUrl(raw)` and `signatureControl.initialize(options)`. Keep all helpers private/scoped.
   - Notify the user cleanly and abort initialization if jQuery is not loaded.
   - **Same-origin & context-path enforcement:** Reject non-strings, blanks, non-HTTP(S) schemes, cross-origin URLs, URLs with username/password or hash fragments, and pathnames other than `<contextPath><expectedPath>` or bare `<expectedPath>` (strictly rejecting foreign context prefixes such as `/oscar/imageRenderingServlet` on a `/carlos` deployment, while handling percent-encoded or special-character deployed context paths cleanly). Normalize accepted paths to `<contextPath><expectedPath>`.
   - **`storedSignatureUrl(raw)`:**
     - Reverse ONLY the exact legacy HTML-escaped stored-signature query shape (`?source=signature_stored&amp;digitalSignatureId=<digits>` with optional `&amp;r=<digits>`, or `&amp;r=<digits>` after an unescaped `digitalSignatureId`), leaving all malformed or mixed-escape payloads untouched so validation rejects them.
     - Validate pathname against `"/imageRenderingServlet"`, require `source === "signature_stored"` and a single positive-integer `digitalSignatureId` (`^[1-9][0-9]*$`), and return canonical `<normalizedPathname>?source=signature_stored&digitalSignatureId=<id>&r=<timestamp>` (or `null` on failure).
   - **Dimension validation:** Accept optional image `width`/`height` values matching either a positive integer pixel dimension within reasonable bounded limits or a non-negative integer percentage (`<digits>%`); ignore zero, negative, oversized, or non-numeric values.
3. **`signatureControl.initialize(options)` Modes & IFrame Mounting:**
   - **eForm mode (`options == null || options.eform`):**
     - **Lock security-sensitive configuration:** Unconditionally enforce canonical pad URL `<contextPath>/signature_pad/tabletSignature?inWindow=true&saveToDB=true`, fixed selectors `#signatureDisplay`, `#signatureInput`, `#signatureValue`, and the built-in DOM-only `refreshImage` renderer — NEVER allow caller options to override them in eForm mode.
     - Resolve `demographicNo` from `options.demographicNo`, `[name='efmdemographic_no']` value, or `window.location.href` query `demographic_no`.
     - Ensure `#signatureInput` exists (if absent and `.DoNotPrint` exists, append a new `<div id="signatureInput">` inside `.DoNotPrint`; otherwise notify and return).
     - Apply optional `left`, `right`, `top`, `bottom` absolute positioning on `#signatureDisplay` (compatible with `#signatureHolder` / `#signatureDisplay` layouts generated by `eformGenerator.jsp`).
     - Render signature images exclusively via DOM `<img>` element creation (`src = validatedUrl`, accessible `alt` attribute, optional validated `width`/`height` attributes — NEVER string HTML concatenation or `innerHTML`), replacing children of `#signatureDisplay` and updating `#signatureValue` to the canonical validated URL.
     - On initial load with a non-empty `#signatureValue`: pre-validate through `storedSignatureUrl(...)`; on rejection, display `tabletSignature.msgSavedSignatureNotShown` in a plain-text element (`textContent` only) inside `#signatureDisplay` without modifying `#signatureValue`.
     - On pad save (`isSave === true`): pre-validate `storedSignatureUrl(e.storedImageUrl)`; render on success, or display `tabletSignature.msgNewSignatureNotAdded` via `textContent` on failure leaving any earlier signature and `#signatureValue` untouched.
   - **Non-eForm mode (`options.eform` falsy):**
     - Require non-null `options.sigHTML` and `options.demographicNo` (notify and return if missing).
     - Normalize a legacy `.jsp` suffix (`/signature_pad/tabletSignature.jsp` → `/signature_pad/tabletSignature`) while enforcing the strict same-origin path check.
     - Maintain signature dirty/saved state and ALWAYS validate & canonicalize `e.storedImageUrl` via `storedSignatureUrl(...)` **BEFORE** calling either the default or any caller-supplied `options.refreshImage` callback; abort without calling `refreshImage` on validation failure.
   - **Window hook & iframe mount:**
     - Register `window.signatureHandler` (or caller-provided handler in non-eForm mode).
     - Validate target pad URL against `"/signature_pad/tabletSignature"`. Append `demographicNo` when it is a positive integer; otherwise require an existing `signatureRequestId` query parameter (returning without mounting if neither is present).
     - Mount `<iframe id="signatureFrame" width="500" height="132" src="...">` with a descriptive accessible `title` attribute inside the target input container using safe DOM node APIs (`replaceChildren`), never `innerHTML`.

### BR-4B-03: Scriptlet-Free `tabletSignature.jsp` & `TabletSignature.css`

1. **`tabletSignature.jsp` Structure & Preconditions:**
   - Rely on `ViewTabletSignature2Action` for session, HTTP method (`GET`/`HEAD`), authorization, and request attributes `signatureRequestId`, `captureModule`, and `capturePatient`. Contain zero raw scriptlets or session-redirect code.
   - Emit valid HTML5 (`<!DOCTYPE html>`, `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">`, `<fmt:setBundle basename="oscarResources"/>`).
   - Load `/images/favicon.ico`, `/share/css/TabletSignature.css`, `/share/javascript/TabletSignature.js`, `/library/jquery/jquery-3.7.1.min.js`, and `/library/jquery/jquery.form.js`.
2. **JS Globals Contract for `TabletSignature.js`:**
   - Define the exact 5 top-level JS globals using JSTL/EL and CARLOS null-safe encoders (`forJavaScriptBlock`, `forUriComponent`):
     - `_in_window`: boolean literal derived from `param.inWindow eq 'true'`
     - `requestIdKey`: JS-block-encoded `requestScope.signatureRequestId`
     - `previewImageUrl`: `<contextPath>/imageRenderingServlet?source=signature_preview&signatureRequestId=<uri-encoded signatureRequestId>` (JS-block-encoded)
     - `storedImageUrl`: `<contextPath>/imageRenderingServlet?source=signature_stored&digitalSignatureId=` (JS-block-encoded)
     - `contextPath`: JS-block-encoded `pageContext.request.contextPath`
3. **DOM & CSRF-Protected Form Contract:**
   - Render `<canvas id="canvas"></canvas>` (drawing surface sized `500` × `100` by `TabletSignature.js`), status `<span id="signMessage">` (`tabletSignature.msgSignAbove`), and hidden-by-default action buttons `<button type="button" id="clear">` (`tabletSignature.btnClear`) and `<button type="button" id="save">` (`tabletSignature.btnSave`) (without legacy empty wrapper classes or inconsistent inline-style syntax).
   - Render `<form id="signatureForm" method="POST" action="<html-attr-encoded contextPath>/signature_pad/SaveSignatureUpload">` containing:
     - Explicit OWASP CSRFGuard hidden token input (`<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>`).
     - Hidden inputs: `id="signatureImage" name="signatureImage" value=""`, `name="source" value="IPAD"`, `name="signatureRequestId"` (attribute-encoded `requestScope.signatureRequestId`), `name="demographicNo"` (attribute-encoded `requestScope.capturePatient`), `name="ModuleType"` (attribute-encoded `requestScope.captureModule`), `name="saveToDB"` (`true`/`false` from `param.saveToDB eq 'true'`).
4. **Functional Stylesheet (`TabletSignature.css`):**
   - Provide clean, modern, standard CSS fitting `#canvas` (`500` × `100`), `#signMessage`, `#clear`, `#save`, and `#signatureForm` neatly inside the `500` × `132` iframe with zero scrollbars (`margin: 0`, `overflow: hidden`), touch-callout/tap-highlight suppression, crosshair cursor and subtle border on `canvas`, and compact button styling.
   - Omit empty no-op rules and obsolete vendor-prefixed gradients.

### BR-4B-04: Clean-Room `APCache.js`

1. **Factory & Cache Operations:**
   - Export global `createCache(options)` (accepting missing or `{}` options) and `CacheMapping(options)`.
   - Initialize `flushCache` (`true` unless explicitly set `false`), `values` (`{}`), `mappings` (`[]`), `defaultCacheResponseHandler` (defaults to no-op), and error handler accepting BOTH `options.defaultCacheResponseErrorHandler` AND `options.cacheResponseErrorHandler` (defaulting to a concise error notification).
   - `put(key, value)`: coerces null/undefined safely or converts strings normalizing `\r?\n` to `<br>`, stores in `values[key]`, and returns the stored value.
   - `get(key)`, `contains(key)` (`values[key] !== undefined`), `isEmpty(key)` (`values[key] == null || values[key] === ""`).
   - `addMapping(opts)` & `getMapping(name)`: register and retrieve `CacheMapping` instances whose `values` defaults to `[]`, `onStoreInCache` defaults to no-op, and `onCacheResponse` defaults to the cache's `defaultCacheResponseHandler`.
   - Do **NOT** invent a `clear()` method on the cache object.
2. **AJAX Lookup, Stale-Request Protection & Renderer Bridge:**
   - `lookup(key, timeoutMillis, handlers)`:
     - Clears `this.values = {}` when `this.flushCache` is truthy.
     - Returns `this.get(key)` synchronously when `this.contains(key)` is already true.
     - Compiles query `oscarAPCacheLookupType=<key>` plus `&key=<entry>` for each value of a matching mapping (and `&key=<mapping.name>` if `mapping.name !== key`), or `&key=<key>` when unmapped.
     - **Patient parameter forwarding:** When `window.location.search` does not already contain `demographic_no` and global `demographicNo` is defined, extract `demographicNo.value` if it is a DOM element/object carrying a `value` property (avoiding `[object HTMLInputElement]`) and append `&demographic_no=<encodeURIComponent(val)>`.
     - **Capability-scoped PDF renderer override:** Read `#carlosEformRendererApCacheUrl`. When present and non-empty, send AJAX `GET` to that URL with ONLY the compiled `query` (never forwarding `window.location.search`). Otherwise send to `"efmformapconfig_lookup"` appending `window.location.search.substring(1)`.
     - **Timeout preservation:** Set `timeout` on `jQuery.ajax` ONLY when `typeof timeoutMillis === "number"` so unspecified calls preserve global `jQuery.ajaxSettings.timeout`.
     - **Response validation & stale suppression:**
       - If `handlers && handlers.isCurrent && !handlers.isCurrent()`, call `handlers.onStale()` (if provided) and abort without mutating `values`.
       - Parse HTML fragment via `jQuery(response)`.
       - When `handlers && handlers.onResponse` is supplied, require **exactly one** `[name="oscarAPCacheLookupType"]` element whose value strictly equals `key` BEFORE mutating `values`; otherwise reject through `handlers.onError(null, "parsererror", err)`.
       - Populate cache entries while handling `oscarAPCacheLookupType` and `oscarAPCacheLookupFailures` as reserved non-cache names.
       - On `oscarAPCacheLookupFailures`, display a dismissible non-blocking top banner `#carlos-apcache-lookup-failure` (`role="alert"`, class `DoNotPrint`) inserting the failed key names strictly via `textContent` (never `innerHTML`).
       - Invoke mapping `onStoreInCache` hooks and dispatch `handlers.onResponse`, `mapping.onCacheResponse`, or `defaultCacheResponseHandler`.
       - Route parse/validation errors to `handlers.onError` when present (otherwise rethrow), and AJAX transport errors to `handlers.onError` or the cache's error handler.

### BR-4B-05: Clean-Room `imageControl.js`

1. Extend `jQuery.fn` inside an IIFE `(function ($) { ... })(jQuery)` using strict mode and properly scoped `var`/`const` declarations (zero leaked globals).
2. **`$.fn.convertImageNodes(basePath)`:** Matches `${oscar_image_path}` in both literal and percent-encoded (`$%7Boscar_image_path%7D`) forms on each element's `src` attribute; when matched, saves the original `src` in attribute `template` and replaces the placeholder with `basePath` (or global `cfg_isrc` when omitted).
3. **`$.fn.convertImagePaths(htmlValue, basePath)`:** Wraps `htmlValue` in a detached container, runs `convertImageNodes(basePath)` on descendant `<img>` elements, and returns the resulting HTML string.
4. **`$.fn.restoreImagePaths(htmlValue)`:** Wraps `htmlValue` in a detached container, restores every descendant `<img>` with a non-empty `template` attribute back to `src = template` while removing the `template` attribute, and returns the resulting HTML string.

### BR-4B-06: Clean-Room `printControl.js`

1. Guard cleanly when jQuery is unavailable; auto-initialize via `jQuery(document).ready(...)`.
2. **`printControl.initialize()`:**
   - Finds `input[name='SubmitButton']` and inserts two `<input type="button">` controls immediately after it: `name="pdfButton"` (`value="PDF"`, click → `submitPrintButton(false)`) and `name="pdfSaveButton"` (`value="Submit & PDF"`, click → `submitPrintButton(true)`), removing any stale inline `onclick` handlers before attaching click listeners.
   - If `input[name='PrintSaveButton']` exists, sets its value to `"Submit & Print"`.
3. **`submitPrintButton(save)`:**
   - Checks `jQuery("#printHolder").length === 0` before appending `<input id="printHolder" type="hidden" name="print" value="true">` to the form, and sets `#printHolder` to `"true"`.
   - Checks `jQuery("#saveHolder").length === 0` before appending `<input id="saveHolder" type="hidden" name="skipSave" value="...">` to the form, and sets `#saveHolder` to `String(!save)`.
   - Sets `needToConfirm = false`.
   - If `#Letter` exists: calls `saveRTL()` when `typeof saveRTL === "function"`, otherwise sets `#Letter` value to `editControlContents("edit")`.
   - Submits the form (`jQuery("form")[0].submit()`) WITHOUT scheduling any fixed `setTimeout(window.close)` timer (the server download view manages auto-close via `isSuccess_Autoclose` for `skipSave=false` and leaves preview windows open for `skipSave=true`).
   - In a `finally` block (so both successful submissions and aborted/throwing `saveRTL()` calls leave no stale flags), resets `#printHolder` and `#saveHolder` values to `"false"`.

---

## Security & Privacy

- **Zero Raw Scriptlets & Context-Aware OWASP Encoding:** All three JSPs use exclusively JSTL/EL and CARLOS null-safe OWASP encoders (`htmlAttribute`, `javaScript`, `javaScriptBlock`, `uriComponent`). No `<% ... %>`, `<%= ... %>`, `<c:out>`, or `e:for*` tags are permitted.
- **CSRF Protection:** `tabletSignature.jsp`'s `#signatureForm` includes an explicit OWASP CSRFGuard hidden token input (`<csrf:tokenname/>`/`<csrf:tokenvalue/>`) rather than relying solely on filter script injection.
- **Anti-IDOR, Role-Restriction & Anti-Oracle Lookup Protection:** `eform/efmformapconfig_lookup` enforces `_eform` READ, `_eform.<roleType>` on role-restricted saved forms, and patient-level access via `ApCacheLookupParameterResolver.mayReadPatient`, returning identical HTTP `403` (`"Access denied"`) across missing `fdid`, role denial, and patient lockout.
- **Stored-XSS & DOM-XSS Prevention:** Non-JSON APCache values remain HTML-encoded via CARLOS's null-safe OWASP encoder before template substitution; `APCache.js` renders `#carlos-apcache-lookup-failure` exclusively with `textContent` and never forwards browser query parameters when `#carlosEformRendererApCacheUrl` is active; `signatureControl.jsp` locks all eForm-mode targets/callbacks, pre-validates `storedSignatureUrl` before any `refreshImage` call in both modes, rejects foreign context prefixes, and builds DOM nodes exclusively without `innerHTML`.
- **SQL Injection & Bounds Safety:** `appointment` is restricted to ASCII digits; `fid` requires positive 32-bit integer bounds; `demographicNo` canonicalizes cleanly; SQL APs execute exclusively through `ParameterizedSql`.
- **No PHI in Logs & Complete Read Auditing:** APCache error logs record sanitized key names (`LogSafe.sanitize`) and `fid` only; authorized patient-scoped APCache lookups emit PHI-safe `LogAction` read audit entries.

---

## Acceptance Criteria

1. All three JSPs (`efmformapconfig_lookup.jsp`, `signatureControl.jsp`, `tabletSignature.jsp`) are freshly generated and 100% scriptlet-free (verified by `check-jsp-directives.py` and `mvn -o compile -Pjspc`), while `ApCacheLookupParameterResolver.java` remains untouched.
2. `eform/efmformapconfig_lookup` maps to a fresh GET/HEAD-only Struts 7 `*2Action` (public no-arg + `@Autowired` constructors) enforcing HTTP `405` + `Allow: GET, HEAD` on POST, `_eform` READ, single-query `EFormDataDao.find` + `_eform.<roleType>` + uniform non-oracle `403`, positive 32-bit `fid` validation (`400` on invalid/overflow), canonical integer `demographicNo` normalization, `EFormLoader.getInstance()` cold-start safety, static/JSON/HTML-encoded/constant-output/zero-row/precision-exception AP lookup semantics, and PHI-safe `LogAction` read auditing.
3. `signatureControl.jsp` exposes ONLY `signatureControl.initialize` and `storedSignatureUrl`, locks eForm-mode targets/callbacks, normalizes legacy `tabletSignature.jsp` in non-eForm mode, pre-validates `storedSignatureUrl` before custom `options.refreshImage`, rejects foreign context prefixes, and constructs DOM nodes without `innerHTML`.
4. `tabletSignature.jsp` and fresh `TabletSignature.css` render valid scriptlet-free HTML5/CSS preserving all 5 JS globals, explicit CSRF token input, and exact DOM selectors/form fields required by `TabletSignature.js` inside the `500` × `132` embed container without empty no-op CSS rules.
5. Clean-room `APCache.js` implements `createCache`/`CacheMapping` (with no invented `clear()` method), supports both `defaultCacheResponseErrorHandler` and `cacheResponseErrorHandler`, preserves global jQuery timeout when unspecified, extracts `.value` from DOM-element `demographicNo`, enforces `#carlosEformRendererApCacheUrl` query isolation, validates single matching `oscarAPCacheLookupType` before mutating cache when `handlers.onResponse` is supplied, honors `isCurrent`/`onStale`, and renders `#carlos-apcache-lookup-failure` via `textContent`.
6. Clean-room `imageControl.js` implements `$.fn.convertImageNodes`, `$.fn.convertImagePaths`, and `$.fn.restoreImagePaths` with zero leaked globals, and clean-room `printControl.js` implements `printControl.initialize` and `submitPrintButton(save)` with `#printHolder`/`#saveHolder` length checks, `saveRTL()` integration, `finally` flag reset, and zero fixed close timers.
7. All new JUnit 5 tests follow strict BDD naming (`should<Action>_<preposition><Condition>`), `Batch4bCharacterizationTest` passes offline (`mvn -o test`), and all Node/Playwright checks (`apcache-lookup-query.test.js`, `apcache-negative-fault-proof.test.js`, `rtl-measurement-browser-check.js`, `eform-toolbar-browser-check.js`, `tablet-signature-browser-check.js`, `eform-saved-signature-image.test.js`, `rx-signature-association.test.js`, `eform-apcache-renderer-playwright-checks.js`, `eform-rtl-attachment-pdf-playwright-checks.js`) pass cleanly.
