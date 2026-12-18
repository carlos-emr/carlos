# Clean-Room Specification — Track 1 Batch 4b: eForm APCache & Signature Pad JSPs

## Scope & Purpose

This specification defines the observable external contracts, behavioral requirements, security invariants, and acceptance criteria for **Track 1 Batch 4b** of CARLOS EMR (`release/2026.08`): replacing the three `GPL-2.0-only` eForm APCache and signature pad JSPs with fresh, 100% scriptlet-free, JSTL/OWASP-encoded CARLOS MVC views while preserving every DOM, JavaScript, CSS, and HTTP contract expected by untouched client libraries (`APCache.js`, `editControl2.js`, `TabletSignature.js`, `TabletSignature.css`, and clinic-authored eForms).

Batch 4b deliverables generated cleanly in Role B `r2`:

1. **`/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp`** plus a dedicated clean-room GET/HEAD-only Struts 7 MVC `*2Action` (mapped to Tier A action name `eform/efmformapconfig_lookup` in `struts-eform.xml`, removing the stale `eform/efmformapconfig_lookup` entry from `EFormViewRoutes.java` in Phase C), its lookup service, and its immutable Java 25 ViewModel record.
2. **`/WEB-INF/jsp/library/eforms/signatureControl.jsp`** rendered 100% scriptlet-free from the `eformSignatureEnabled` and `bundleLocale` request attributes already populated by non-target `io.github.carlos_emr.carlos.library.eforms.gate.ViewSignatureControl2Action` (pre-updated in Phase C outside Role B seals).
3. **`/WEB-INF/jsp/signature_pad/tabletSignature.jsp`** rendered 100% scriptlet-free from the attributes already populated by non-target `io.github.carlos_emr.carlos.signature.gate.ViewTabletSignature2Action`.

**Boundary Rule:** Non-target `io.github.carlos_emr.carlos.eform.ApCacheLookupParameterResolver` MUST remain **100% untouched**. All saved-form role-restriction checks, single-load `EFormData` optimization, positive 32-bit `fid` validation, and `demographicNo` canonicalization live cleanly inside Role B's own APCache action/service.

All three JSPs MUST contain **zero raw JSP scriptlets** (`<% ... %>` and `<%= ... %>`), enabling removal of `signatureControl.jsp` and `tabletSignature.jsp` from `src/test/resources/policy/jsp-raw-scriptlet-baseline.txt` while keeping `efmformapconfig_lookup.jsp` scriptlet-free.

---

## External Contracts

### Tier A Struts Action Routes & Content Types

| Struts Config | Action Name | Allowed Methods | Required Privilege | View / Content-Type |
|---|---|---|---|---|
| `struts-eform.xml` | `eform/efmformapconfig_lookup` | `GET`, `HEAD` (`405` + `Allow: GET, HEAD` otherwise) | `_eform` READ + `_eform.<roleType>` (on saved `fdid`) + patient access | `/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp` (HTML `<input type="hidden">` fragment) |
| `struts-integration.xml` | `library/eforms/signatureControl`, `library/eforms/signatureControl.jsp` | `GET`, `HEAD` (`405` + `Allow: GET, HEAD` otherwise) | Authenticated session + `_eform` WRITE | `/WEB-INF/jsp/library/eforms/signatureControl.jsp` (`text/javascript; charset=UTF-8`) |
| `struts-integration.xml` | `signature_pad/tabletSignature` | `GET`, `HEAD` (`405` + `Allow: GET, HEAD` otherwise) | Authenticated session + capture module/patient write privilege | `/WEB-INF/jsp/signature_pad/tabletSignature.jsp` (`text/html; charset=UTF-8`) |

### Client Library Contracts (Untouched External Consumers)

1. **`src/main/webapp/library/eforms/APCache.js`**:
   - Sends `GET` AJAX requests to `efmformapconfig_lookup` carrying `oscarAPCacheLookupType`, one or more `key` parameters, and forwarded viewer query parameters (`fid` or `efmfid` or `fdid`, `demographic_no` or `efmdemographic_no`, optional `appointment`).
   - Parses the HTTP response body directly with `jQuery(response)` and iterates over returned `<input type="hidden">` elements, reading `item.attr("name")` and `item.val()`.
   - Requires a single `<input type="hidden" name="oscarAPCacheLookupType" value="..."/>` whose value echoes the requested lookup type.
   - Treats `<input type="hidden" name="oscarAPCacheLookupFailures" value="..."/>` (present only when one or more keys failed to resolve) as a reserved comma-separated failure list and displays `#carlos-apcache-lookup-failure`.
   - Stores every other `<input type="hidden" name="<key>" value="<val>"/>` into the client cache.
2. **Clinic eForms & `WEB-INF/eform-assets/editControl2.js:1029`**:
   - Expect ONLY two public global entry points when `eformSignatureEnabled` is `true`:
     - `signatureControl.initialize(options)`
     - `storedSignatureUrl(raw)` (called directly by `editControl2.js`)
   - All internal helper functions, JSTL variables, and local constants inside `signatureControl.jsp` are private to Role B and may be named freely.
3. **`src/main/webapp/share/javascript/TabletSignature.js` & `TabletSignature.css`**:
   - Reads top-level JS globals defined before/alongside page load: `_in_window` (boolean), `requestIdKey` (string), `previewImageUrl` (string), `storedImageUrl` (string), `contextPath` (string).
   - Queries exact DOM selectors: `canvas` (`#canvas`), `#clear`, `#save`, `#signMessage`, `#signatureForm`, `#signatureImage`, `#signatureForm [name="signatureRequestId"]`.
   - Submits `#signatureForm` via AJAX POST (when `_in_window` is true) or standard form POST to `contextPath + "/signature_pad/SaveSignatureUpload"` carrying hidden inputs: `signatureImage`, `source` (`"IPAD"`), `signatureRequestId`, `demographicNo`, `ModuleType`, `saveToDB`.

### Collaborator Contracts (Existing Non-Target CARLOS Classes — DO NOT MODIFY)

- **`ApCacheLookupParameterResolver`** *(untouched non-target)*: `resolveFid(HttpServletRequest)`, `namesSavedForm(HttpServletRequest)`, `resolveDemographicNo(HttpServletRequest)`, `mayReadPatient(SecurityInfoManager, LoggedInInfo, String)`.
- **`EForm` / `EFormLoader` / `DatabaseAP` / `EFormUtil`**: `EFormLoader.getInstance()`, `EFormLoader.getAP(String)`, `new EForm(String fid, String demographicNo)`, `form.parameterizeAllFields(String)`, `DatabaseAP.isJsonOutput()`, `DatabaseAP.parserGetNames(String)`, `EFormUtil.getValuesOrNull(ArrayList<String>, ParameterizedSql, Integer)`, `EFormUtil.getJsonValuesOrNull(ArrayList<String>, ParameterizedSql, Integer)`, `DatabaseAP.renderOutput(String, ArrayList<String>, ArrayList<String>)`.
- **`EFormDataDao` / `EFormData` / `SecurityInfoManager` / `LogAction` / `LogConst` / `SafeEncode` / `LogSafe` / `PreventionDatePrecisionException`**.
- **`ViewSignatureControl2Action`**: sets request attributes `eformSignatureEnabled` (`boolean`) and `bundleLocale` (`Locale`).
- **`ViewTabletSignature2Action`**: sets request attributes `DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY` (`"signatureRequestId"`), `"captureModule"`, and `"capturePatient"`.

---

## Behavioral Requirements

### 1. APCache Lookup MVC Action, Service & Scriptlet-Free `efmformapconfig_lookup.jsp`

1. **Routing, Constructors & HTTP Method Gate:**
   - Map `eform/efmformapconfig_lookup` in `struts-eform.xml` to a fresh Role B Struts 7 `*2Action` extending `ActionSupport` (or `BaseEFormView2Action`).
   - Provide BOTH an `@Autowired` DI constructor (if Spring-injected) AND a **public no-arg constructor** (falling back to `SpringUtils.getBean(...)` for non-target CARLOS beans such as `SecurityInfoManager` and `EFormDataDao`, and wiring Role B's own internal lookup service directly) so black-box Struts harnesses instantiate it via `getConstructor().newInstance()`.
   - Allow ONLY `GET` and `HEAD`; reject `POST` and all other methods with header `Allow: GET, HEAD`, HTTP status `405`, and return `NONE`.
2. **Authorization, Single Saved-Form Load & Non-Oracle Parameter Resolution (Strict Order):**
   - Require `_eform` READ privilege via `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)`. On failure, respond HTTP `403` (`"Access denied"`) and return `NONE`.
   - Branch on `ApCacheLookupParameterResolver.namesSavedForm(request)` (leaving `ApCacheLookupParameterResolver.java` untouched):
     - **Saved-form branch (`namesSavedForm == true`):**
       - Parse `request.getParameter("fdid")` as a 32-bit `Integer` (catching `NumberFormatException` → HTTP `403` `"Access denied"`).
       - Load `EFormData` **once** via `EFormDataDao.find(Integer.valueOf(fdid))` (eliminating duplicate DB lookups).
       - Verify the loaded `EFormData` is non-null AND its `formId` is non-null; if missing, respond HTTP `403` (`"Access denied"`).
       - **Form role-type restriction:** If `saved.getRoleType()` is non-blank and not the literal string `"null"`, require `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform." + roleType.trim(), SecurityInfoManager.READ, null)`. Denial → HTTP `403` (`"Access denied"`).
       - Take `fid` from `String.valueOf(saved.getFormId())` and `demographicNo` from `saved.getDemographicId() == null ? null : String.valueOf(saved.getDemographicId())` (the saved row's own patient, never a query-parameter patient).
       - Verify `ApCacheLookupParameterResolver.mayReadPatient(SecurityInfoManager, loggedInInfo, demographicNo)`. Denial → HTTP `403` (`"Access denied"`).
       - Every refusal on this branch MUST return the **identical HTTP `403` (`"Access denied"`)** response so callers cannot probe whether a saved `fdid` exists or is role-restricted.
     - **Direct-form branch (`namesSavedForm == false`):**
       - Resolve `fid = ApCacheLookupParameterResolver.resolveFid(request)`.
       - Validate that `fid` is non-null and parses as a **positive 32-bit integer** (`> 0`, catching `NumberFormatException` on overflow such as `99999999999999999999`). On missing, non-positive, or overflowing `fid`, respond HTTP `400` (`"Invalid fid"`) and return `NONE`.
       - Resolve `demographicNo = ApCacheLookupParameterResolver.resolveDemographicNo(request)`.
       - Verify `ApCacheLookupParameterResolver.mayReadPatient(SecurityInfoManager, loggedInInfo, demographicNo)`. Denial → HTTP `403` (`"Access denied"`) and return `NONE`.
   - **Demographic Number Canonicalization (`+5` → `"5"`):**
     - After `mayReadPatient` passes, if `demographicNo` is non-null, non-blank, and not the literal string `"null"`, parse it defensively as an `int` (catching `NumberFormatException` → HTTP `403` `"Access denied"`) and canonicalize to `Integer.toString(parsedInt)` so leading-`+` inputs like `"+5"` normalize to `"5"` cleanly before creating `EForm` or running queries.
     - Defensively guard `demographicNo` parsing inside the lookup service as well so direct service calls cannot throw unhandled `NumberFormatException` on blank/`"null"`/non-numeric strings.
3. **Cold-Start Loader & EForm Context Initialization:**
   - **Cold-start initialization (CRITICAL):** Invoke `EFormLoader.getInstance()` before looking up any AP keys so `apconfig.xml` definitions are guaranteed to be loaded on a cold Tomcat start.
   - Instantiate `new EForm(fid, canonicalDemographicNo)`, set provider number from the existing session's `"user"` attribute (never allocating a new session), and pass request parameter `appointment` to `form.setAppointmentNo(...)` ONLY when non-null and strictly ASCII digits (otherwise `null`).
4. **Per-Key Lookup Execution:**
   - Read all requested `key` parameter values (treating null as empty) and iterate in request order, accumulating ordered `(key, renderedValue)` entries and an ordered list of unresolved key names.
   - For each requested key:
     - Fetch its `DatabaseAP` definition via `EFormLoader.getAP(key)`.
     - **Unconfigured key (`null`):** Log an error recording ONLY `LogSafe.sanitize(key)` and `fid` (zero PHI), mark the key unresolved, and emit an empty string value.
     - **Static / Blank-SQL AP (`ap.getApSQL() == null || ap.getApSQL().isBlank()`):** Treat as a static literal AP and emit `ap.getApOutput()` (coalescing null to `""`) directly without running SQL parameterization or database execution.
     - **SQL-backed AP (`ap.getApSQL()` is non-blank):**
       1. Parameterize SQL via `form.parameterizeAllFields(sql)`.
       2. Extract placeholder names via `DatabaseAP.parserGetNames(outputTemplate)`.
       3. Execute against the canonical `Integer` demographic ID (or `null` when no patient is bound), branching on **`ap.isJsonOutput()`**:
          - When `ap.isJsonOutput()` is `true`: execute via `EFormUtil.getJsonValuesOrNull(...)`.
          - When `ap.isJsonOutput()` is `false`: execute via `EFormUtil.getValuesOrNull(...)`.
          - *(Always use the `*OrNull` variants so database/blocked-query failures are distinguishable from healthy zero-row results.)*
       4. Evaluate the returned list in exact priority order:
          - `null` (query failed or was blocked): log error with `LogSafe.sanitize(key)` and `fid` only, mark key unresolved, emit `""`.
          - Empty placeholder list (`placeholderNames.isEmpty()`): constant literal output with no placeholders — preserve the literal `outputTemplate` untouched (**MUST precede the empty-values check** so static output templates are never blanked).
          - Empty result list (`values.isEmpty()`): healthy query returning zero rows — emit `""` and do **NOT** mark the key unresolved.
          - Size mismatch (`values.size() != placeholderNames.size()`): unusable cardinality mismatch — log error, mark key unresolved, emit `""`.
          - Valid values:
            - When `ap.isJsonOutput()` is `true`: **skip `SafeEncode.forHtml`** and render via `DatabaseAP.renderOutput(outputTemplate, placeholderNames, values)` so JSON payloads remain valid JSON.
            - When `ap.isJsonOutput()` is `false`: **HTML-encode every returned value with `SafeEncode.forHtml(val)`** before calling `DatabaseAP.renderOutput(...)` (mandatory Rich Text Letter stored-XSS protection).
     - **Per-key exception isolation:**
       - Catch `PreventionDatePrecisionException`: mark key unresolved and emit `"Prevention timing requires review"`.
       - Catch any other `Exception`: log error with `LogSafe.sanitize(key)` and `fid` only (zero PHI), mark key unresolved, and emit `""`.
5. **PHI-Safe Read Audit (`LogAction`):**
   - When a lookup executes for a positive canonical patient ID (`demographicNo`), emit a PHI-safe `LogAction` read audit entry recording the logged-in provider, demographic ID, and form ID (`fid`) — NEVER logging returned AP clinical values or SQL text.
6. **Immutable ViewModel & Scriptlet-Free `efmformapconfig_lookup.jsp`:**
   - Expose an immutable Java 25 ViewModel record as a request attribute carrying the requested lookup type (`oscarAPCacheLookupType`, coalesced to `""`), the ordered lookup entries, and the comma-joined unresolved key list (empty when all keys succeeded).
   - `efmformapconfig_lookup.jsp` uses JSTL (`jakarta.tags.core`) and CARLOS encoder (`<%@ taglib uri="carlos" prefix="carlos" %>`) with **zero raw scriptlets**:
     - Emits `<input type="hidden" name="oscarAPCacheLookupType" value="..."/>` (attribute-encoded via `<carlos:encode ... context="htmlAttribute"/>`).
     - Emits one `<input type="hidden" name="..." value="..."/>` per entry (both name and value encoded via `htmlAttribute`).
     - When unresolved keys exist, emits `<input type="hidden" name="oscarAPCacheLookupFailures" value="..."/>` (attribute-encoded).

### 2. Scriptlet-Free `signatureControl.jsp`

1. **Page Directives, Localization & Feature Gate:**
   - Content type `text/javascript; charset=UTF-8`, `pageEncoding="UTF-8"`, using JSTL (`jakarta.tags.core`, `jakarta.tags.fmt`) and CARLOS encoder (`carlos`) with **zero raw scriptlets**.
   - Configure JSTL localization from request attribute `bundleLocale` and bundle `"oscarResources"`, reading message keys `tabletSignature.msgSavedSignatureNotShown` and `tabletSignature.msgNewSignatureNotAdded`.
   - Gate the entire emitted JavaScript inside `<c:if test="${eformSignatureEnabled}"> ... </c:if>` so no `signatureControl` global is defined when eForm signatures are disabled.
   - Encode `pageContext.request.contextPath` and both localized message strings exclusively with `${carlos:forJavaScript(...)}`.
2. **Public Client-Side API & Security Contract:**
   - Expose ONLY the two required public globals: **`storedSignatureUrl(raw)`** and **`signatureControl.initialize(options)`** (keep all helper functions private/scoped inside the script or cleanly named).
   - Alert if `typeof jQuery == "undefined"`.
   - **Same-Origin URL Validation & Context Normalization (Private Behavior):**
     - Reject non-strings, blanks, non-HTTP(S) protocols, cross-origin URLs, URLs carrying username/password/hash fragments, or pathnames other than `<contextPath><expectedPath>` or bare `<expectedPath>` (**do NOT widen** to accept foreign context prefixes such as `/oscar/imageRenderingServlet` on a `/carlos` deployment!). Normalize accepted paths onto `<contextPath><expectedPath>`.
   - **Public `storedSignatureUrl(raw)`:**
     - Before URL parsing, reverse ONLY the exact legacy HTML-escaped stored-signature query shape (`?source=signature_stored&amp;digitalSignatureId=<digits>` with optional `&amp;r=<digits>`), leaving all other strings untouched.
     - Validate against expected path `"/imageRenderingServlet"`, require `source === "signature_stored"` and exactly one `digitalSignatureId` query parameter matching a positive integer (`^[1-9][0-9]*$`), canonicalize the query string to `source=signature_stored&digitalSignatureId=<id>&r=<Date.now()>`, and return `<normalizedPathname><canonicalSearch>` (or `null` on any validation failure).
   - **Dimension Bounds (Private Behavior):** Accept image `width`/`height` options matching either a non-negative integer percentage (`<digits>%`) or whole integers `1..4096`; ignore `0`, negative, `> 4096`, or non-numeric values.
   - **Public `signatureControl.initialize(options)`:**
     - **eForm mode (`options == null || options.eform`):**
       - **LOCK security-sensitive settings in `eform: true` mode:** ALWAYS enforce the canonical tablet-signature URL `<contextPath>/signature_pad/tabletSignature?inWindow=true&saveToDB=true`, fixed selectors `#signatureDisplay`, `#signatureInput`, `#signatureValue`, and the built-in safe DOM `refreshImage` implementation — **MUST NOT allow caller `options` (such as legacy `options.sigHTML` pointing to `tabletSignature.jsp` or custom `options.refreshImage`) to override them in eForm mode!**
       - Resolve `demographicNo` from `options.demographicNo`, `[name='efmdemographic_no']` value, or `window.location.href` query `demographic_no`.
       - Ensure `#signatureInput` exists (if absent and `.DoNotPrint` exists, create `<div id="signatureInput">` inside `.DoNotPrint`; otherwise alert and return).
       - Apply optional `left`, `right`, `top`, `bottom` absolute CSS positioning on `#signatureDisplay`.
       - Built-in safe image rendering constructs a DOM `<img>` element (`src = validatedUrl`, `alt = "signature"`, optional bounded `width`/`height` attributes — NEVER string HTML concatenation or `innerHTML`), calls `display.replaceChildren(image)`, updates `#signatureValue` to the validated URL, and returns `true` (or `false` on invalid URL / missing display).
       - On initial load when `#signatureValue` is non-empty: pre-validate through `storedSignatureUrl(...)` before rendering; on rejection, append a plain-text `<span>` (`textContent` only) displaying `tabletSignature.msgSavedSignatureNotShown` to `#signatureDisplay` without clearing `#signatureValue`.
       - On pad save (`isSave === true`): pre-validate `storedSignatureUrl(e.storedImageUrl)` first; if valid render the image, otherwise append `tabletSignature.msgNewSignatureNotAdded` via `textContent` leaving the previous signature and input value intact.
     - **Non-eForm mode (`options.eform` falsy):**
       - Alert and return if `options.sigHTML == null` or `options.demographicNo == null`.
       - When validating `options.sigHTML`, normalize a legacy `.jsp` suffix (`/signature_pad/tabletSignature.jsp` → `/signature_pad/tabletSignature`) while enforcing the strict same-origin path check.
       - Initialize `isSignatureDirty = false`, `isSignatureSaved = false`, and a safe default `refreshImage` that sets `attr("src", validatedUrl)`.
       - **Mandatory pre-validation before custom `options.refreshImage`:** In `window.signatureHandler`, ALWAYS validate and canonicalize `storedImageUrl` via `storedSignatureUrl(...)` **BEFORE** invoking `refreshImage(...)` (even when the caller supplied a custom `options.refreshImage` callback such as `editControl2.js`); on rejection, abort without calling `refreshImage` and surface the failure notice.
     - **Window Hook & IFrame Mounting:**
       - Install `window.signatureHandler` (or caller-provided handler in non-eForm mode).
       - Validate the target iframe URL against `"/signature_pad/tabletSignature"`. When `demographicNo` is a positive integer, set query parameter `demographicNo`; otherwise require `signatureRequestId` already in the query string (returning without mounting if neither is present).
       - Mount `<iframe id="signatureFrame" title="Signature" width="500" height="132" src="...">` preceded by a `"Signature:"` text node and `<br>` via `target.replaceChildren(...)`.

### 3. Scriptlet-Free `tabletSignature.jsp`

1. **Controller-Owned Preconditions:** `ViewTabletSignature2Action` already gates session, HTTP method (`GET`/`HEAD`), authorization, and populates request attributes `signatureRequestId`, `captureModule`, and `capturePatient`. The JSP MUST contain zero raw scriptlets or session-redirect logic.
2. **HTML5 Structure & Localization:**
   - Emit `<!DOCTYPE html>` with `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">` and `<fmt:setBundle basename="oscarResources"/>`.
   - Load `${pageContext.request.contextPath}/images/favicon.ico`, `/share/css/TabletSignature.css`, `/share/javascript/TabletSignature.js`, `/library/jquery/jquery-3.7.1.min.js`, and `/library/jquery/jquery.form.js`.
3. **JS Globals Contract for `TabletSignature.js`:**
   - Define the exact 5 globals consumed by `TabletSignature.js` using JSTL/EL and CARLOS null-safe OWASP encoders (`forJavaScriptBlock` and `forUriComponent`, zero scriptlets):
     - `_in_window`: boolean literal `true` or `false` derived from `param.inWindow eq 'true'`.
     - `requestIdKey`: JS-block-encoded `requestScope.signatureRequestId`.
     - `previewImageUrl`: `<contextPath>/imageRenderingServlet?source=signature_preview&signatureRequestId=<uri-encoded signatureRequestId>` (JS-block-encoded).
     - `storedImageUrl`: `<contextPath>/imageRenderingServlet?source=signature_stored&digitalSignatureId=` (JS-block-encoded).
     - `contextPath`: JS-block-encoded `pageContext.request.contextPath`.
4. **DOM & Form Contract:**
   - `.verticalCenterDiv` → `.centerDiv` → `<canvas id="canvas"></canvas>`
   - Status & buttons: `<span id="signMessage">` (`tabletSignature.msgSignAbove`), `<button id="clear" style="display:none">` (`tabletSignature.btnClear`), `<button id="save" style="display:none;">` (`tabletSignature.btnSave`).
   - `<form id="signatureForm" method="POST" action="<html-attr-encoded contextPath>/signature_pad/SaveSignatureUpload">` with hidden inputs:
     - `id="signatureImage" name="signatureImage" value=""`
     - `name="source" value="IPAD"`
     - `name="signatureRequestId"` (attribute-encoded `requestScope.signatureRequestId`)
     - `name="demographicNo"` (attribute-encoded `requestScope.capturePatient`)
     - `name="ModuleType"` (attribute-encoded `requestScope.captureModule`)
     - `name="saveToDB"` (`true`/`false` from `param.saveToDB eq 'true'`)

---

## Security & Privacy

- **Zero Raw Scriptlets & Context-Aware OWASP Encoding:** All three JSPs use exclusively JSTL/EL and CARLOS null-safe OWASP encoders (`htmlAttribute`, `javaScript`, `javaScriptBlock`, `uriComponent`). No `<% ... %>`, `<%= ... %>`, `<c:out>`, or `e:for*` tags are permitted.
- **Anti-IDOR, Role-Restriction & Anti-Oracle Lookup Protection:** `eform/efmformapconfig_lookup` enforces `_eform` READ, `_eform.<roleType>` on role-restricted saved forms, and patient-level access via `ApCacheLookupParameterResolver.mayReadPatient`, returning identical HTTP `403` (`"Access denied"`) across missing `fdid`, role denial, and patient lockout so saved-form existence is never disclosed.
- **Stored-XSS Defense in Both APCache & Signature Pad:** Non-JSON APCache values MUST remain HTML-encoded via `SafeEncode.forHtml` (only `ap.isJsonOutput()` skips HTML encoding); `signatureControl.jsp` locks all eForm-mode targets/callbacks, pre-validates `storedSignatureUrl` before any `refreshImage` call in both modes, rejects foreign context prefixes, and constructs DOM `<img>` and `textContent` nodes exclusively (never `innerHTML`).
- **SQL Injection Prevention & Bounds Safety:** `appointment` is restricted to ASCII digits only; `fid` requires positive 32-bit integer bounds; `demographicNo` is canonicalized cleanly (`+5` → `"5"`); SQL APs execute exclusively through `ParameterizedSql`.
- **No PHI in Logs & Complete Read Auditing:** APCache error logs record sanitized key names (`LogSafe.sanitize`) and `fid` only — never patient data, AP values, or raw SQL results. Authorized patient-scoped APCache lookups emit PHI-safe `LogAction` read audit entries.

---

## Acceptance Criteria

1. All three target JSPs are freshly generated and 100% scriptlet-free (verified by `check-jsp-directives.py`, `mvn -o compile -Pjspc`, and baseline removal), while `ApCacheLookupParameterResolver.java` remains 100% untouched.
2. `eform/efmformapconfig_lookup` is wired to a fresh GET/HEAD-only Struts 7 `*2Action` (with public no-arg constructor + `@Autowired` DI constructor) enforcing HTTP `405` + `Allow: GET, HEAD` on POST, `_eform` READ, single-query `EFormDataDao.find(Integer.valueOf(fdid))` + `_eform.<roleType>` + non-oracle HTTP `403`, positive 32-bit `fid` validation (`400` on overflow/invalid), `+5` → `"5"` canonicalization, and PHI-safe `LogAction` read auditing.
3. APCache lookups call `EFormLoader.getInstance()` for cold-start safety, handle blank/null SQL as static literal APs, branch on `ap.isJsonOutput()` (`getJsonValuesOrNull` without `SafeEncode.forHtml` for JSON; `getValuesOrNull` with mandatory `SafeEncode.forHtml` for non-JSON), preserve constant-output APs when placeholder names are empty, distinguish query errors from zero-row results, and return `"Prevention timing requires review"` + unresolved tracking on `PreventionDatePrecisionException`.
4. `signatureControl.jsp` exposes ONLY public `signatureControl.initialize` and `storedSignatureUrl`, locks `sigHTML`/`signatureDisplay`/`signatureInput`/`signatureValue`/built-in `refreshImage` in `eform: true` mode, normalizes legacy `tabletSignature.jsp` in `eform: false` mode, pre-validates `storedSignatureUrl` before custom `options.refreshImage` in both modes, rejects foreign context prefixes, and emits valid scriptlet-free JavaScript.
5. `tabletSignature.jsp` renders valid scriptlet-free HTML5 preserving all 5 JS globals and exact DOM selectors/form fields required by `TabletSignature.js`.
6. All new JUnit 5 tests follow strict BDD method naming (`should<Action>_<preposition><Condition>`), `Batch4bCharacterizationTest` and fresh Role B unit suites pass offline (`mvn -o test`), and in Phase C all Node/Playwright gates pass cleanly.
