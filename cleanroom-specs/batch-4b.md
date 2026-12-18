# Clean-Room Specification — Track 1 Batch 4b: eForm APCache & Signature Pad JSPs

## Scope & Purpose

This specification defines the observable external contracts, behavioral requirements, security invariants, and acceptance criteria for **Track 1 Batch 4b** of CARLOS EMR (`release/2026.08`): replacing the three `GPL-2.0-only` eForm APCache and signature pad JSPs with 100% scriptlet-free, JSTL/OWASP-encoded CARLOS MVC views while preserving every DOM, JavaScript, CSS, and HTTP contract expected by untouched client libraries (`APCache.js`, `TabletSignature.js`, `TabletSignature.css`, and clinic-authored eForms).

Batch 4b covers:

1. **`/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp`** plus a dedicated clean-room GET/HEAD-only Struts 7 MVC `*2Action` (mapped to Tier A action name `eform/efmformapconfig_lookup` in `struts-eform.xml`, removing the stale `eform/efmformapconfig_lookup` entry from `EFormViewRoutes.java`) and its immutable Java 25 ViewModel record/service.
2. **`/WEB-INF/jsp/library/eforms/signatureControl.jsp`** plus a minimal ViewModel attribute update in non-target `io.github.carlos_emr.carlos.library.eforms.gate.ViewSignatureControl2Action` so the JSP requires zero scriptlets.
3. **`/WEB-INF/jsp/signature_pad/tabletSignature.jsp`** rendered 100% scriptlet-free from the attributes already populated by `io.github.carlos_emr.carlos.signature.gate.ViewTabletSignature2Action`.

All three JSPs MUST contain **zero raw JSP scriptlets** (`<% ... %>` and `<%= ... %>`), enabling removal of `signatureControl.jsp` and `tabletSignature.jsp` from `src/test/resources/policy/jsp-raw-scriptlet-baseline.txt` and keeping `efmformapconfig_lookup.jsp` scriptlet-free.

---

## External Contracts

### Tier A Struts Action Routes & Content Types

| Struts Config | Action Name | Allowed Methods | Required Privilege | View / Content-Type |
|---|---|---|---|---|
| `struts-eform.xml` | `eform/efmformapconfig_lookup` | `GET`, `HEAD` (`405` + `Allow: GET, HEAD` otherwise) | `_eform` READ + patient access via `ApCacheLookupParameterResolver` | `/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp` (HTML `<input type="hidden">` fragment) |
| `struts-integration.xml` | `library/eforms/signatureControl`, `library/eforms/signatureControl.jsp` | `GET`, `HEAD` (`405` + `Allow: GET, HEAD` otherwise) | Authenticated session + `_eform` WRITE | `/WEB-INF/jsp/library/eforms/signatureControl.jsp` (`text/javascript; charset=UTF-8`) |
| `struts-integration.xml` | `signature_pad/tabletSignature` | `GET`, `HEAD` (`405` + `Allow: GET, HEAD` otherwise) | Authenticated session + capture module/patient write privilege | `/WEB-INF/jsp/signature_pad/tabletSignature.jsp` (`text/html; charset=UTF-8`) |

### Client Library Contracts (Untouched External Consumers)

1. **`src/main/webapp/library/eforms/APCache.js`**:
   - Sends `GET` AJAX requests to `efmformapconfig_lookup` carrying `oscarAPCacheLookupType`, one or more `key` parameters, and forwarded viewer query parameters (`fid` or `efmfid` or `fdid`, `demographic_no` or `efmdemographic_no`, optional `appointment`).
   - Parses the HTTP response body directly with `jQuery(response)` and iterates over returned `<input type="hidden">` elements, reading `item.attr("name")` and `item.val()`.
   - Requires a single `<input type="hidden" name="oscarAPCacheLookupType" value="..."/>` whose value echoes the requested lookup type.
   - Treats `<input type="hidden" name="oscarAPCacheLookupFailures" value="..."/>` (present only when one or more keys failed to resolve) as a reserved comma-separated failure list and displays `#carlos-apcache-lookup-failure` alert banner.
   - Stores every other `<input type="hidden" name="<key>" value="<val>"/>` into the client cache.
2. **Clinic eForms calling `signatureControl.initialize(options)`**:
   - Expect global `signatureControl` object with `initialize(options)` method (present ONLY when `CarlosProperties.getInstance().isEFormSignatureEnabled()` is `true`).
   - Expects helper behavior matching PR #6263 / #7158 for stored signature validation, `<img>` DOM rendering, dimension bounds, and localized failure notes.
3. **`src/main/webapp/share/javascript/TabletSignature.js` & `TabletSignature.css`**:
   - Reads top-level JS globals defined before/alongside page load: `_in_window` (boolean), `requestIdKey` (string), `previewImageUrl` (string), `storedImageUrl` (string), `contextPath` (string).
   - Queries exact DOM selectors: `canvas` (`#canvas`), `#clear`, `#save`, `#signMessage`, `#signatureForm`, `#signatureImage`, `#signatureForm [name="signatureRequestId"]`.
   - Submits `#signatureForm` via AJAX POST (when `_in_window` is true) or standard form POST to `contextPath + "/signature_pad/SaveSignatureUpload"` carrying hidden inputs: `signatureImage`, `source` (`"IPAD"`), `signatureRequestId`, `demographicNo`, `ModuleType`, `saveToDB`.

### Collaborator Contracts (Existing Non-Target CARLOS Classes)

- **`ApCacheLookupParameterResolver`**: `resolveFid(HttpServletRequest)`, `namesSavedForm(HttpServletRequest)`, `resolveDemographicNo(HttpServletRequest)`, `mayReadPatient(SecurityInfoManager, LoggedInInfo, String)`.
- **`EForm` / `EFormLoader` / `DatabaseAP` / `EFormUtil`**: `EForm(String fid, String demographicNo)`, `EFormLoader.getAP(String)`, `form.parameterizeAllFields(String)`, `DatabaseAP.parserGetNames(String)`, `EFormUtil.getValuesOrNull(ArrayList<String>, ParameterizedSql, Integer)`, `DatabaseAP.renderOutput(String, ArrayList<String>, ArrayList<String>)`.
- **`PreventionDatePrecisionException`**: `io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException`.
- **`BaseEFormView2Action`**: shared GET/HEAD method guard and `_eform` privilege enforcement.
- **`ViewSignatureControl2Action`**: updated to set request attributes `eformSignatureEnabled` (`boolean`) and `bundleLocale` (`Locale` from `LocaleUtils.resolveBundleLocale(request)`).
- **`ViewTabletSignature2Action`**: already sets request attributes `DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY` (`"signatureRequestId"`), `"captureModule"`, and `"capturePatient"`.

---

## Behavioral Requirements

### 1. APCache Lookup MVC Action & Scriptlet-Free `efmformapconfig_lookup.jsp`

1. **Routing & HTTP Method Gate:**
   - Map `eform/efmformapconfig_lookup` in `struts-eform.xml` to a dedicated clean-room Struts 7 `*2Action` (extending `BaseEFormView2Action` or enforcing identical behavior) and remove the dead `eform/efmformapconfig_lookup` entry from `EFormViewRoutes.java`.
   - Allow ONLY `GET` and `HEAD`; reject `POST` and all other methods with `Allow: GET, HEAD` and HTTP `405` (`return NONE`).
2. **Authorization & Non-Oracle Parameter Resolution (Strict Order):**
   - Check `_eform` READ privilege via `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)`. On failure, deny with HTTP `403` (or `SecurityException` mapped to `403` — note: ensure the lookup endpoint returns HTTP `403` with `"Access denied"` for direct error handling consistent with AJAX consumers).
   - Resolve `fid = ApCacheLookupParameterResolver.resolveFid(request)`.
     - If `fid == null`:
       - When `ApCacheLookupParameterResolver.namesSavedForm(request)` is `true` → respond HTTP `403` (`"Access denied"`), matching the refusal for an unauthorized patient so callers cannot probe whether a saved `fdid` exists.
       - Otherwise → respond HTTP `400` (`"Invalid fid"`).
   - Resolve `demographicNo = ApCacheLookupParameterResolver.resolveDemographicNo(request)`.
   - Verify `ApCacheLookupParameterResolver.mayReadPatient(securityInfoManager, loggedInInfo, demographicNo)`; if `false`, respond HTTP `403` (`"Access denied"`).
3. **EForm Context Initialization:**
   - Instantiate `EForm form = new EForm(fid, demographicNo)`.
   - Set `form.setProviderNo((String) session.getAttribute("user"))` (reading from existing session).
   - Read request parameter `appointment`; pass to `form.setAppointmentNo(...)` ONLY if non-null and matching `^\d+$`, otherwise pass `null`.
4. **Per-Key Lookup Execution:**
   - Read `String[] keys = request.getParameterValues("key")` (treat null as empty array).
   - Maintain an ordered list of lookup entries `(key, renderedValue)` and an ordered list `unresolvedKeys` of keys that failed to resolve.
   - For each `key` in `keys`:
     - Look up `DatabaseAP ap = EFormLoader.getAP(key)`.
     - **Unconfigured key (`ap == null`):** Log an error naming `LogSafe.sanitize(key)` and `fid`, add `key` to `unresolvedKeys`, and record entry `(key, "")`.
     - **Configured key (`ap != null`):**
       - Read `sql = ap.getApSQL()` and `output = ap.getApOutput()`.
       - If `sql != null`:
         1. Parameterize SQL via `ParameterizedSql query = form.parameterizeAllFields(sql)`.
         2. Extract placeholder names `ArrayList<String> names = DatabaseAP.parserGetNames(output)`.
         3. Execute via `EFormUtil.getValuesOrNull(names, query, demographicNo == null ? null : Integer.valueOf(demographicNo))` (**MUST use `getValuesOrNull`, never `getValues`**, so query errors are distinguishable from empty patient data!).
         4. Evaluate result branches in exact priority order:
            - `values == null`: query failed or was blocked → log error, add `key` to `unresolvedKeys`, set `output = ""`.
            - `names.isEmpty()`: constant literal output with no placeholders → leave `output` untouched (**MUST precede the `values.isEmpty()` check** so constant literals are not blanked!).
            - `values.isEmpty()`: healthy query returning zero rows → set `output = ""`, do **NOT** add `key` to `unresolvedKeys`.
            - `values.size() != names.size()`: unusable result cardinality mismatch → log error, add `key` to `unresolvedKeys`, set `output = ""`.
            - Otherwise: HTML-encode every returned value using `SafeEncode.forHtml(value)` and render via `DatabaseAP.renderOutput(output, names, encodedValues)`.
       - Record entry `(key, output == null ? "" : output)`.
       - **Exception Handling per Key:**
         - Catch `PreventionDatePrecisionException`: add `key` to `unresolvedKeys` and record entry `(key, "Prevention timing requires review")`.
         - Catch any other `Exception`: log error with `LogSafe.sanitize(key)` and `fid`, add `key` to `unresolvedKeys`, and record entry `(key, "")`.
5. **ViewModel & Scriptlet-Free HTML Fragment Rendering:**
   - Expose an immutable ViewModel request attribute (e.g., `apCacheLookupViewModel`) containing:
     - `lookupType`: `request.getParameter("oscarAPCacheLookupType")` coalesced to `""`.
     - `entries`: ordered list of `(name, value)` pairs.
     - `unresolvedKeysCsv`: comma-joined `unresolvedKeys` (empty string when none).
   - `efmformapconfig_lookup.jsp` uses JSTL (`jakarta.tags.core`) and CARLOS encoder (`<%@ taglib uri="carlos" prefix="carlos" %>`) with **zero scriptlets**:
     - Emits `<input type="hidden" name="oscarAPCacheLookupType" value="<carlos:encode value='${viewModel.lookupType}' context='htmlAttribute'/>"/>`
     - For each entry, emits `<input type="hidden" name="<carlos:encode value='${entry.name}' context='htmlAttribute'/>" value="<carlos:encode value='${entry.value}' context='htmlAttribute'/>"/>`
     - When `unresolvedKeysCsv` is non-empty, emits `<input type="hidden" name="oscarAPCacheLookupFailures" value="<carlos:encode value='${viewModel.unresolvedKeysCsv}' context='htmlAttribute'/>"/>`.

### 2. Scriptlet-Free `signatureControl.jsp` & `ViewSignatureControl2Action`

1. **Controller Attributes (`ViewSignatureControl2Action`):**
   - Preserve existing session check, `_eform` WRITE privilege check, and `GET`/`HEAD`-only (`405` + `Allow: GET, HEAD`) gate.
   - Before returning `SUCCESS`, populate request attributes:
     - `eformSignatureEnabled`: `CarlosProperties.getInstance().isEFormSignatureEnabled()`
     - `bundleLocale`: `LocaleUtils.resolveBundleLocale(request)`
2. **Scriptlet-Free JSP Rendering (`signatureControl.jsp`):**
   - Page directive: `contentType="text/javascript; charset=UTF-8" pageEncoding="UTF-8"`.
   - Taglibs: `jakarta.tags.core`, `jakarta.tags.fmt`, `carlos`.
   - Resolve localized messages via `<fmt:setLocale value="${bundleLocale}"/>`, `<fmt:setBundle basename="oscarResources"/>`, `<fmt:message key="tabletSignature.msgSavedSignatureNotShown" var="signatureNotShownNote"/>`, and `<fmt:message key="tabletSignature.msgNewSignatureNotAdded" var="signatureNotAddedNote"/>`.
   - Gate the entire JavaScript body inside `<c:if test="${eformSignatureEnabled}"> ... </c:if>` (emitting no `signatureControl` object when disabled).
   - Emit JS string constants encoded exclusively with `${carlos:forJavaScript(...)}`:
     - `signatureContext = "${carlos:forJavaScript(pageContext.request.contextPath)}"`
     - `signatureNotShownNote = "${carlos:forJavaScript(signatureNotShownNote)}"`
     - `signatureNotAddedNote = "${carlos:forJavaScript(signatureNotAddedNote)}"`
3. **Client-Side Security & Behavioral Contract:**
   - Alert if `typeof jQuery == "undefined"`.
   - `signatureUrl(raw, path)`: rejects non-strings/blank, non-HTTP(S) protocols, cross-origin URLs, URLs carrying username/password/hash, or pathnames other than `signatureContext + path` or `path`; normalizes pathname to `signatureContext + path`.
   - `unescapedSignatureAddress(raw)`: unescapes ONLY the exact legacy HTML-escaped stored-signature shape `^([^&]*\?source=signature_stored)&amp;(digitalSignatureId=[0-9]+)(?:&amp;(r=[0-9]+))?$`, leaving all other strings untouched.
   - `storedSignatureUrl(raw)`: parses `unescapedSignatureAddress(raw)` against `"/imageRenderingServlet"`, requires `source === "signature_stored"` and exactly one `digitalSignatureId` parameter matching `^[1-9][0-9]*$`, canonicalizes query to `source=signature_stored&digitalSignatureId=<id>&r=<Date.now()>`, and returns `pathname + search`.
   - `signatureImageSize(option)`: accepts `^[0-9]+%$` or whole integers `1..4096`; returns `null` for `0`, negative, `> 4096`, or non-numeric strings.
   - `signatureControl.initialize(options)`:
     - **eForm mode** (`options == null || options.eform`):
       - Defaults `sigHTML = signatureContext + "/signature_pad/tabletSignature?inWindow=true&saveToDB=true"`, `signatureDisplay = "#signatureDisplay"`, `signatureInput = "#signatureInput"`, `signatureValue = "#signatureValue"`, and resolves `demographicNo` from `options.demographicNo`, `[name='efmdemographic_no']` value, or `window.location.href` query `demographic_no`.
       - Ensures `#signatureInput` exists (if absent and `.DoNotPrint` exists, creates `<div id="signatureInput">` inside `.DoNotPrint`; otherwise alerts and returns).
       - Applies optional `left`, `right`, `top`, `bottom` absolute CSS positioning on `#signatureDisplay`.
       - `refreshImage(event)`: validates `storedSignatureUrl(event.storedImageUrl)`, constructs a DOM `<img>` element (`src = url`, `alt = "signature"`, optional validated `width`/`height` attributes — NEVER string HTML concatenation or `innerHTML`!), calls `display.replaceChildren(image)`, updates `jQuery(element.signatureValue).val(url)`, returns `true` (or `false` on invalid URL / missing display).
       - On initialization, if `#signatureValue` has a non-empty value and `refreshImage` returns `false`, appends a plain-text `<span>` with `signatureNotShownNote` (`textContent`) to `#signatureDisplay` without clearing `#signatureValue`.
       - On pad save (`isSave === true`), validates `storedSignatureUrl(e.storedImageUrl)`; if valid calls `refreshImage(...)`, otherwise appends `signatureNotAddedNote` leaving previous signature and input value intact.
     - **Non-eForm mode** (`options.eform` falsy):
       - Alerts and returns if `options.sigHTML == null` or `options.demographicNo == null`.
       - Initializes `isSignatureDirty = false`, `isSignatureSaved = false`, and default `refreshImage` that validates `storedSignatureUrl` and sets `attr("src", ...)`.
     - **Window Hook & IFrame Mounting:**
       - Installs `window.signatureHandler` (or `options.signatureHandler`).
       - Validates `element.sigHTML` against `"/signature_pad/tabletSignature"`. If `demographicNo` matches `^[1-9][0-9]*$`, sets query param `demographicNo`; otherwise requires `signatureRequestId` already in query params (else returns `element` without mounting).
       - Mounts `<iframe id="signatureFrame" title="Signature" width="500" height="132" src="...">` preceded by `"Signature:"` text node and `<br>` via `target.replaceChildren(...)`.

### 3. Scriptlet-Free `tabletSignature.jsp`

1. **Controller-Owned Preconditions:** `ViewTabletSignature2Action` already gates session, HTTP method (`GET`/`HEAD`), authorization, and sets request attributes `signatureRequestId`, `captureModule`, and `capturePatient`. The JSP MUST NOT embed raw session-redirect scriptlets.
2. **Scriptlet-Free Assets & Localization:**
   - HTML5 `<!DOCTYPE html>` with `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">` and `<fmt:setBundle basename="oscarResources"/>`.
   - Loads `${pageContext.request.contextPath}/images/favicon.ico`, `/share/css/TabletSignature.css`, `/share/javascript/TabletSignature.js`, `/library/jquery/jquery-3.7.1.min.js`, and `/library/jquery/jquery.form.js`.
3. **JS Global Contract for `TabletSignature.js`:**
   - Computes URLs using JSTL/EL + CARLOS URI/JS encoding (zero scriptlets):
     - `var _in_window = ${param.inWindow eq 'true'};` (emits literal boolean `true` or `false`)
     - `var requestIdKey = "${carlos:forJavaScriptBlock(requestScope.signatureRequestId)}";`
     - `var previewImageUrl = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}/imageRenderingServlet?source=signature_preview&signatureRequestId=${carlos:forJavaScriptBlock(carlos:forUriComponent(requestScope.signatureRequestId))}";`
     - `var storedImageUrl = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}/imageRenderingServlet?source=signature_stored&digitalSignatureId=";`
     - `var contextPath = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}";`
4. **DOM & Form Contract:**
   - `.verticalCenterDiv` → `.centerDiv` → `<canvas id="canvas"></canvas>`
   - Status & buttons: `<span id="signMessage">` (`tabletSignature.msgSignAbove`), `<button id="clear" style="display:none">` (`tabletSignature.btnClear`), `<button id="save" style="display:none;">` (`tabletSignature.btnSave`).
   - `<form id="signatureForm" method="POST" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/signature_pad/SaveSignatureUpload">` containing hidden inputs:
     - `id="signatureImage" name="signatureImage" value=""`
     - `name="source" value="IPAD"`
     - `name="signatureRequestId" value="${carlos:forHtmlAttribute(requestScope.signatureRequestId)}"`
     - `name="demographicNo" value="${carlos:forHtmlAttribute(requestScope.capturePatient)}"`
     - `name="ModuleType" value="${carlos:forHtmlAttribute(requestScope.captureModule)}"`
     - `name="saveToDB" value="${param.saveToDB eq 'true'}"`

---

## Security & Privacy

- **Zero Raw Scriptlets & Context-Aware OWASP Encoding:** All three JSPs use exclusively JSTL/EL and CARLOS null-safe OWASP encoders (`htmlAttribute`, `javaScript`, `javaScriptBlock`, `uriComponent`). No `<% ... %>`, `<%= ... %>`, `<c:out>`, or `e:for*` tags are permitted.
- **Anti-IDOR & Anti-Oracle Lookup Protection:** `eform/efmformapconfig_lookup` enforces `_eform` READ + patient-level access via `ApCacheLookupParameterResolver.mayReadPatient`, and returns identical HTTP `403` responses for missing saved `fdid`s and unauthorized patients so saved-form existence is never disclosed.
- **SQL Injection Prevention:** `appointment` parameter is validated digits-only (`^\d+$`) before binding; all AP SQL queries are executed through `ParameterizedSql` (`form.parameterizeAllFields`).
- **Stored-XSS Prevention on Saved Signatures:** `signatureControl.jsp` NEVER injects saved signature URLs as raw HTML (`innerHTML`/`.html()`); it validates same-origin `/imageRenderingServlet?source=signature_stored&digitalSignatureId=<positive-int>` and constructs DOM `<img>` nodes with `textContent`-only error notes and bounded `1..4096` / percentage dimensions.
- **No PHI in Logs:** APCache error logs record sanitized key names (`LogSafe.sanitize`) and `fid` only — never patient data, returned AP values, or raw SQL results.

---

## Acceptance Criteria

1. All three target JSPs are 100% scriptlet-free (verified by `check-jsp-directives.py`, `mvn -o compile -Pjspc`, and removal from `jsp-raw-scriptlet-baseline.txt`).
2. `eform/efmformapconfig_lookup` is wired to a dedicated clean-room GET/HEAD-only Struts 7 `*2Action` in `struts-eform.xml` (and removed from `EFormViewRoutes.java`), enforcing HTTP `405` + `Allow: GET, HEAD` on POST, `_eform` READ, non-oracle HTTP `403` on missing `fdid`, HTTP `400` on missing/non-numeric `fid`, and HTTP `403` on unauthorized patient access.
3. APCache lookups preserve the exact HTML `<input type="hidden">` fragment contract (`oscarAPCacheLookupType`, per-key inputs, optional `oscarAPCacheLookupFailures`), distinguish `EFormUtil.getValuesOrNull` errors (`null` / cardinality mismatch / exception) from empty patient rows, preserve constant-output APs with `names.isEmpty()`, and return `"Prevention timing requires review"` + unresolved-key tracking on `PreventionDatePrecisionException`.
4. `ViewSignatureControl2Action` populates `eformSignatureEnabled` and `bundleLocale`; `signatureControl.jsp` renders valid JavaScript with zero scriptlets and passes all URL-validation, image-only rendering, dimension-bound, and localized note checks.
5. `tabletSignature.jsp` renders with zero scriptlets while preserving all JS globals (`_in_window`, `requestIdKey`, `previewImageUrl`, `storedImageUrl`, `contextPath`) and DOM IDs/inputs consumed by `TabletSignature.js`.
6. `Batch4bCharacterizationTest` and fresh Role B JUnit 5 BDD unit suites pass offline, and in Phase C all Node/Playwright gates (`apcache-lookup-query`, `apcache-negative-fault-proof`, `tablet-signature-browser-check`, `eform-saved-signature-image`, `eform-apcache-renderer`, `prescription-signature`, `consultation-signature`) pass cleanly.
