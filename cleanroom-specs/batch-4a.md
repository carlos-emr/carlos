# Clean-Room Specification — Track 1 Batch 4a: eForm Browser PDF Pipeline

- **Track / Batch:** Track 1, Batch 4a (Clean-Room v2.1 — `r2.1` All-in-One Option B)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, Spring 7, Hibernate 7, Tomcat 11, MariaDB/H2)
- **Architectural Standards:** `docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`

---

## Scope & Purpose

This specification defines the observable external contracts, behavioral requirements, security invariants, and acceptance criteria for **Track 1 Batch 4a** of CARLOS EMR (`release/2026.08`): the loopback browser-based eForm PDF rendering pipeline.

Batch 4a comprises four cohesive components that prepare and serve a saved eForm and its referenced assets and signatures to the headless browser PDF renderer (`EFormBrowserPdfService`) over loopback:

1. **Browser Render Page Servlet (`io.github.carlos_emr.carlos.eform.util.EFormBrowserRenderPageServlet`)** — **Tier B** servlet mapped in `web.xml` to Tier A `<url-pattern>/EFormViewForPdfGenerationServlet</url-pattern>`. Owns IP-literal loopback enforcement, render-token redemption or `_eform` session authorization, per-render Content-Security-Policy (CSP), static resource grant registration, and HTML response delivery.
2. **eForm PDF Image Asset Servlet** — **Tier C** (MUST be implemented under a fresh, role-named CARLOS MVC class name in `io.github.carlos_emr.carlos.eform.util` or `io.github.carlos_emr.carlos.eform.web`), mapped in `web.xml` to Tier A `<url-pattern>/EFormImageViewForPdfGenerationServlet</url-pattern>`. Streams shared eForm template assets (images, scripts, stylesheets, HTML/RTL templates, and `vaccine-brands.json`) over loopback to authorized browser-render or authenticated session callers.
3. **eForm PDF Signature Image Servlet** — **Tier C** (MUST be implemented under a fresh, role-named CARLOS MVC class name), mapped in `web.xml` to Tier A `<url-pattern>/EFormSignatureViewForPdfGenerationServlet</url-pattern>`. Streams PHI-bearing stored digital signature images exclusively over loopback under a live render capability cookie bound to the specific eForm and patient.
4. **eForm PDF HTML Composer (`io.github.carlos_emr.carlos.eform.util.EFormRenderPdfHtmlComposer`)** — **Tier B** static facade whose internal composition, Rich Text Letter hardening, passive view-profile transformation, DOM-scoped URL rewriting, signature splicing, and render-grant scanning MUST be decomposed into focused, clean CARLOS MVC collaborators while preserving only the minimal required external static entry points.

**Option B Sealing Note:** Untouched collaborator files `DisplayImage2Action.java` and `EFormAssetContentType.java` are permitted to be updated and sealed by Role B if needed (for example, to update comments/Javadoc referencing the fresh Tier C image servlet name or coordinate shared eForm asset handling cleanly).

Every newly authored file MUST carry the standard CARLOS `GPL-2.0-or-later` copyright header, follow `docs/architecture/layer-names.md`, and use Java 25 idioms. All new JUnit 5 test methods MUST follow `should<Action>_<preposition><Condition>` BDD naming.

---

## External Contracts

### Tier A External HTTP Routes (`web.xml`)

| External URL Pattern | HTTP Method | Component | Auth Regime |
|---|---|---|---|
| `/EFormViewForPdfGenerationServlet` | `GET` | `EFormBrowserRenderPageServlet` | Loopback + (render bootstrap token when `browserRender=true`, else authenticated non-forwarded `_eform` READ + patient/role session) |
| `/EFormImageViewForPdfGenerationServlet` | `GET` | Fresh Tier C Image Asset Servlet | Loopback + (authenticated non-forwarded `_eform` READ session [or `_prevention` READ for `vaccine-brands.json`], OR live non-forwarded render capability cookie with asset grant) |
| `/EFormSignatureViewForPdfGenerationServlet` | `GET` | Fresh Tier C Signature Servlet | Loopback + live non-forwarded render capability cookie ONLY (no session fallback) |

### Tier B Preserved Java API Contracts (Minimal External ABI)

1. **`io.github.carlos_emr.carlos.eform.util.EFormBrowserRenderPageServlet`** (`public final class ... extends jakarta.servlet.http.HttpServlet`):
   - Package-private constant: `static final String RENDER_TOKEN_PARAM = "renderToken";` (consumed by `EFormBrowserPdfService`).
   - `public EFormBrowserRenderPageServlet()`
   - `public final void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException`
2. **`io.github.carlos_emr.carlos.eform.util.EFormRenderPdfHtmlComposer`** (`public final class`, private constructor):
   - `public static String normalizePdfSignatureUrl(String rawUrl, String contextPath)` (consumed by `AddEForm2Action`).
   - Package-private: `static Set<String> referencedApCacheKeys(String html)` (consumed by `EFormRendererRequestAuthorization` when scanning static JS files for APCache keys).
   - *(All internal HTML composition, Rich Text Letter processing, view-profile transformation, URL rewriting, signature splicing, and grant-scanning classes and methods are internal and freely designed by Role B.)*

### Collaborator Contracts (Existing CARLOS Services)

- **`EFormRenderTokenService`**: `getInstance()`, `RenderToken.fromRequestValue(String)`, `peek(RenderToken)`, `authorizeAssets(RenderToken, Collection<String>)`, `authorizeApKeys(RenderToken, Collection<String>)`.
- **`EFormRendererRequestAuthorization`**: `exchangeBootstrap(HttpServletRequest, RenderToken)`, `setRendererCookie(HttpServletRequest, HttpServletResponse, RenderSession)`, `grantFromCookie(HttpServletRequest)`, `wasForwarded(HttpServletRequest)`, `isLoopback(String)`, `authorizeReferencedStaticResources(RenderGrant, String, String, ServletContext)`.
- **`EFormAssetContentType`**: `forFilename(String)` returning `Optional<String>` MIME allowlist shared with `DisplayImage2Action`.
- **`EFormAssetReferences`**: `foldMarkerLeadingSlash(String)`.
- **`DisplayImage2Action`**: `getImageFile(String)` returning a directory-confined `File` inside the eForm image directory.
- **`LegacyMeasurementHistory`**: `embed(String html, EForm eForm, boolean authorized)`.
- **`EForm` / `EFormDataDao` / `EFormValueDao` / `DigitalSignatureManager` / `SecurityInfoManager` / `PathValidationUtils` / `HtmlResponse` / `RequestNegotiation` / `RenderLogRedaction` / `LogSafe` / `SafeEncode` / `CarlosProperties`**.
- **Response-filter skip attribute**: `io.github.carlos_emr.carlos.web.eform.EformViewForPdfGenerationServlet.SKIP_HTML_INJECTION_ATTRIBUTE` (set to `Boolean.TRUE` when `browserRender=true`).

### Verified External DOM & Runtime Contracts (Untouched `EFormBrowserPdfService` & `APCache.js`)

1. **`EFormBrowserPdfService` DOM & Runtime Markers (MUST preserve compatibility with every marker below):**
   - `data-carlos-page-margin` attribute on `<body>`: read by `EFormBrowserPdfService` to emit `@page { margin: <value>; }` for Rich Text Letter PDFs; its value MUST be 1 to 4 space-separated safe non-negative CSS length tokens (`0` or numeric length with standard CSS units such as `cm`, `mm`, `in`, `pt`, `pc`, `px`, `em`, `rem`, `%`) with internal whitespace collapsed to single spaces and no CSS injection characters.
   - `#signatureDisplay img`: queried by `EFormBrowserPdfService` (`document.querySelector('#signatureDisplay img')`) to verify that a signed eForm's signature image actually loaded (`naturalWidth > 0`).
   - `#carlos-signature-unrendered`: hidden element (`id="carlos-signature-unrendered"`, e.g. `style="display:none"`) emitted by the composer when a signed form's `#signatureDisplay` placeholder is missing or could not be spliced, triggering post-layout clinician review instead of shipping an unsigned PDF.
   - `#carlos-provider-stamp-missing`: hidden element (`id="carlos-provider-stamp-missing"`, e.g. `style="display:none"`) emitted by the composer when a form expects a provider signature stamp that is absent on disk.
   - `#carlos-lab-ds-stubbed`: deployer diagnostic marker checked by `EFormBrowserPdfService` (`document.querySelector('#carlos-lab-ds-stubbed')`); the composition pipeline MUST NOT strip or alter this marker if present.
   - `window.__carlosEformTimerCompat`: runtime timer-compatibility hook installed by untouched `/eform/eform-runtime-compat.js` and checked by `EFormBrowserPdfService` (`.installed === true`, `.failed === true`, `.whenIdle(...)`); the composed document MUST load `<effectiveContextPath>/eform/eform-runtime-compat.js`.
   - `#carlos-eform-timer-compat-error`, `#carlos-render-advisory`, `#carlos-apcache-lookup-failure`, and `.carlos-render-nonpage`: diagnostic banner IDs and non-page class print-hidden by `EFormBrowserPdfService`; the composer MUST preserve compatibility with these IDs/classes and never interfere with their hiding behavior.
2. **Browser-Render Flag & Hidden Inputs (`APCache.js` & Clinic eForms):**
   - Browser-render indicator script: `window.__carlosEformPdfRender=true;`.
   - Hidden `<input type="hidden">` controls expected by clinic eForms and `APCache.js`: `context`, `demographicNo`, `fid`, `fdid`, `#otherFaxInput`, and `carlosEformRendererApCacheUrl` (pointing to `<effectiveContextPath>/EFormApCacheForPdfGenerationServlet`).
   - `APCache.js` wire contract (`oscarAPCacheLookupType`, `oscarAPCacheLookupFailures`, `<input type="hidden">` lookup responses): preserve `APCache.js` script elements during interactive script stripping.
3. **Untouched `editControl2.js` Rich Text Letter Entity Encoding Contract:**
   - Untouched `src/main/webapp/WEB-INF/eform-assets/editControl2.js` (`saveRTL()`) escapes `&`, `"`, `<`, `>`, and `'` before storing Rich Text Letter content in `EFormValue` `"Letter"`. Decoding MUST reverse `&#39;`, `&gt;`, `&lt;`, `&quot;`, and decode `&amp;` LAST so double-escaped text such as `&amp;lt;` survives as `&lt;`.

---

## Behavioral Requirements

### Shared Loopback, Context-Path & Error-Response Rules

1. **IP-Literal Loopback Enforcement (All Three Servlets):**
   - Inspect `request.getRemoteAddr()` first using strict IP-literal parsing with **zero hostname DNS lookups**.
   - Accept IPv4 loopback (`127.0.0.1`), IPv6 loopback (`::1` and expanded `0:0:0:0:0:0:0:1`), and IPv4-mapped IPv6 loopback (`::ffff:127.0.0.1` and equivalent canonical forms).
   - Reject null, blank, hostnames, and all non-loopback addresses immediately with HTTP `403`.
2. **Single Effective Context Path Resolution:**
   - Compute a single normalized effective context path once per render and use it uniformly across image servlet URLs, `../share/` rewrites, `eForm.setImagePath(...)`, legacy `displayImage` rewrites, signature URL anchoring, Rich Text Letter signature anchoring, hidden renderer inputs, and CSP `connect-src`:
     - When `contextPath != null`: ROOT deployments (`""` or `"/"` after trimming) MUST normalize to `""` (empty string) — NEVER fall back to `project_home` when `contextPath` is explicitly non-null. Any non-empty context path trims whitespace, strips trailing slashes, and carries a single leading `"/"` (never emitting `"//"`).
     - Fall back to `"/" + stripped(project_home)` ONLY when `contextPath == null` and `CarlosProperties` property `project_home` is non-blank.
3. **Guarded Error Responses:**
   - Whenever sending an HTTP error inside an exception handler, check `!response.isCommitted()` and guard `response.sendError(...)` against a client-disconnect `IOException` so disconnects never escape error handlers.

---

### 1. Browser Render Page Servlet (`/EFormViewForPdfGenerationServlet`)

1. **Loopback Enforcement:** Apply the shared IP-literal loopback check first; non-loopback → HTTP `403`.
2. **Browser-Render Mode & Filter Injection Bypass:** Detect browser-render mode from request parameter `browserRender` equaling `"true"`. When active, set request attribute `SKIP_HTML_INJECTION_ATTRIBUTE = Boolean.TRUE` so downstream response filters (such as `LogoutBroadcastFilter`) do not alter the captured eForm DOM.
3. **`fdid` Validation (Strictly BEFORE Bootstrap Token Exchange):**
   - Validate request parameter `fdid` BEFORE redeeming any single-use bootstrap token so malformed requests never consume a valid token.
   - Missing, blank, or non-32-bit-integer `fdid` → HTTP `400` with a fixed generic non-PHI message.
4. **Authorization:**
   - **Browser-render mode (`browserRender` is `"true"`):**
     - Parse `RENDER_TOKEN_PARAM` via `RenderToken.fromRequestValue(...)`.
     - Redeem the bootstrap token via `EFormRendererRequestAuthorization.exchangeBootstrap(request, renderToken)` (which rejects reverse-proxy forwarding headers) and retrieve the grant via `EFormRenderTokenService.getInstance().peek(renderToken)`.
     - If the redeemed session is absent, the grant is absent, or the grant's `fdid` does not match the parsed `fdid`, respond HTTP `403` with a fixed generic non-PHI message.
     - Issue the renderer capability cookie via `EFormRendererRequestAuthorization.setRendererCookie(request, response, renderSession)`.
   - **Session mode (non-browser-render):**
     - Reject any request carrying reverse-proxy forwarding headers (`EFormRendererRequestAuthorization.wasForwarded(request)`) with HTTP `403`.
     - Inspect existing session ONLY (`request.getSession(false)` — never create a session).
     - Require an authenticated `LoggedInInfo` (non-null provider and security); otherwise HTTP `403`.
     - Load `EFormData` via `EFormDataDao.find(formDataId)`; if absent → HTTP `403`.
     - If `eFormData.getDemographicId() != null`, verify `SecurityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, eFormData.getDemographicId())`; denial → HTTP `403`.
     - Verify `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demographicIdStr)` (passing `null` when `demographicId == null`); denial → HTTP `403`.
     - When `eFormData.getRoleType()` is non-blank and not the literal string `"null"`, verify `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform." + roleType, SecurityInfoManager.READ, null)`; denial → HTTP `403`.
     - If optional request parameter `providerId` is present and non-blank, require its trimmed value to match `loggedInInfo.getLoggedInProviderNo()`; mismatch → HTTP `403`.
5. **Security & CSP Response Headers:** Before writing HTML, emit all required security response headers (header emission order is not a contract):
   - `Cache-Control: no-store`
   - `Pragma: no-cache`
   - `Referrer-Policy: no-referrer`
   - `X-Content-Type-Options: nosniff`
   - `Content-Security-Policy`:
     - Session mode: disallow scripts, objects, base-uri, form-action, frame-ancestors, frames, child frames, and workers (`default-src 'self'; script-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; frame-src 'none'; child-src 'none'; worker-src 'none'; style-src 'self' 'unsafe-inline'; img-src 'self' data:`).
     - Browser-render mode: allow same-origin/inline/eval scripts required by saved eForms while restricting object/base/form/frame/child/worker to `'none'` (`default-src 'self' data:; script-src 'self' 'unsafe-inline' 'unsafe-eval'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; frame-src 'none'; child-src 'none'; worker-src 'none'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src <connectSource>`).
     - Derive `<connectSource>` strictly from the validated loopback local socket (`request.getLocalAddr()` and `request.getLocalPort()`, normalizing IPv4-mapped IPv6 to `127.0.0.1` and bracketing IPv6 `[::1]`) plus `<effectiveContextPath>/EFormApCacheForPdfGenerationServlet` (never emitting `"//"` on ROOT deployments). **MUST NEVER read untrusted `Host` headers / `request.getServerName()` or perform DNS lookups.** Fail closed to `'none'` if the local address is non-loopback, the port is invalid, or URI construction fails.
6. **Composition, Static Resource Granting & Delivery:**
   - Invoke the internal eForm PDF HTML composition pipeline with `(formDataId, request.getContextPath(), renderToken)`.
   - When a browser render grant is active, register referenced passive static webapp resources via `EFormRendererRequestAuthorization.authorizeReferencedStaticResources(...)`.
   - Deliver the composed HTML via `HtmlResponse.of(HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET, html).writeTo(response)`.
7. **Error Handling:**
   - Handle client-disconnect `IOException` locally at debug level using `RenderLogRedaction.redactUrls` (never attaching raw throwables).
   - Catch any other `Exception`, log only the exception type and redacted summary (`RenderLogRedaction.stackSummary(e)` — never raw throwables, tokens, or PHI), and send a guarded HTTP `500` with a fixed generic non-PHI message.

---

### 2. eForm PDF Image Asset Servlet (`/EFormImageViewForPdfGenerationServlet`)

Security checks MUST execute in this exact strict order:

1. **Step 1 — Loopback Gate (HTTP `403`):** Apply the shared IP-literal loopback check on `request.getRemoteAddr()`. Non-loopback → HTTP `403`.
2. **Step 2 — Authentication Presence & Anti-Proxy Gate (HTTP `401`, No Session Allocation):**
   - Reject requests carrying reverse-proxy forwarding headers (`EFormRendererRequestAuthorization.wasForwarded(request)`) on BOTH session and render-cookie paths before validating parameters.
   - Inspect existing session ONLY (`request.getSession(false)` — never create a session) for an authenticated `LoggedInInfo` (non-null provider and security).
   - If no authenticated session is present, obtain a render grant via `EFormRendererRequestAuthorization.grantFromCookie(request)`.
   - If neither an authenticated non-forwarded session nor a valid non-forwarded render cookie grant is present, respond immediately with HTTP `401` (BEFORE validating `imagefile` so unauthenticated probes receive `401`, never `400`).
3. **Step 3 — Filename Validation (HTTP `400`, Direct Sanitization Assignment):**
   - Validate request parameter `imagefile` as a single path component via `PathValidationUtils.validatePathComponent(...)` assigning the validated result directly to the variable passed to file resolution (satisfying static taint analysis and Sonar/Semgrep path-traversal rules).
   - Missing, blank, or invalid filename (`FileValidationException` / `IllegalArgumentException`) → HTTP `400` (NEVER HTTP `403`).
4. **Step 4 — Resource Authorization (HTTP `403`):**
   - **Authenticated Session Mode:** Require `_eform` READ privilege via `SecurityInfoManager`. Exception for `"vaccine-brands.json"` ONLY: accept EITHER `_eform` READ OR `_prevention` READ. Denial → HTTP `403`.
   - **Render Capability Cookie Mode:** Require `grant.allowsAsset(fileName)`. Denial → HTTP `403`.
5. **Step 5 — Existence, Zero-Byte Invariant (HTTP `404`), Direct File Sink & Security Headers:**
   - Resolve the confined file via `DisplayImage2Action.getImageFile(fileName)` and retain a direct file-open sink (`Files.newInputStream` or `FileInputStream`) in the same class alongside the `PathValidationUtils` validation call (Sonar `S2083` / Semgrep compliance).
   - If the resolved file does not exist, is not a regular file, or has byte length `0`, MUST respond HTTP `404` with zero payload bytes (a zero-byte asset MUST NEVER return HTTP `200`).
   - Resolve MIME type via `EFormAssetContentType.forFilename(file.getName())`. Unsupported extension → HTTP `400`.
   - Emit `X-Content-Type-Options: nosniff`, `Content-Type` set to the allowlisted MIME type, and an inline `Content-Disposition` header (`inline; filename="<sanitized>"`) with ASCII/C1 control characters, quotes (`"`, `'`), and semicolons (`;`) stripped and a safe non-empty fallback filename when blank after sanitization.
   - When `RequestNegotiation.isHtmlContentType(contentType)` is true OR the MIME type is SVG (`image/svg+xml`, case-insensitive), MUST also emit `Content-Security-Policy: sandbox`.
6. **Step 6 — Streaming & Guarded Exception Handling:**
   - Stream file bytes to `response.getOutputStream()` using try-with-resources.
   - Rethrow `ServletException` and `IOException`; map `IllegalArgumentException` → HTTP `400`, `SecurityException` → HTTP `403`, other `Exception` → guarded HTTP `500` with a fixed generic message, logging only `LogSafe.exceptionTrace(e)`.

---

### 3. eForm PDF Signature Image Servlet (`/EFormSignatureViewForPdfGenerationServlet`)

1. **Loopback Gate (HTTP `403`):** Apply the shared IP-literal loopback check first; non-loopback → HTTP `403`.
2. **Render-Grant-Only Authorization (HTTP `401`):**
   - Retrieve grant via `EFormRendererRequestAuthorization.grantFromCookie(request)`.
   - NO authenticated `HttpSession` fallback is permitted on this route.
   - Absent, invalid, or forwarded grant → HTTP `401`.
3. **Parameter Validation (HTTP `400`):**
   - Read `digitalSignatureId`; require a non-null ASCII digits-only string parseable as a 32-bit signed integer without overflow; otherwise respond HTTP `400` with a fixed generic non-PHI message.
4. **Form Reference Pre-Filter (HTTP `403`):**
   - Load stored values via `EFormValueDao.findByFormDataId(grant.fdid())`; a `null` return fails closed with HTTP `403`.
   - For each stored `EFormValue` with non-null `varValue`:
     - If `varName` is `"Letter"`, reverse `saveRTL()` HTML entities (`&#39;`, `&gt;`, `&lt;`, `&quot;`, then `&amp;` last) before checking.
     - Check whether the value contains query parameter `digitalSignatureId=<exactDigits>` preceded by `?`, `&`, or `&amp;` (rejecting malformed `?amp;digitalSignatureId=...`).
   - If no stored value references the exact requested numeric `digitalSignatureId`, respond HTTP `403`.
5. **Authoritative Module & Patient Binding (HTTP `403` / `404`):**
   - Load `EFormData` via `EFormDataDao.findByFormDataId(grant.fdid())`; if null → HTTP `403`.
   - Load signature metadata via `DigitalSignatureManager.getDigitalSignatureMetadata(digitalSignatureId)`; if null → HTTP `404`.
   - Require `metadata.getModuleType() == ModuleType.E_FORM`, non-null `eFormData.getDemographicId()`, and `eFormData.getDemographicId().equals(metadata.getDemographicId())`; any failure → HTTP `403`.
6. **Image Retrieval & Zero-Byte Invariant (HTTP `404`):**
   - Load full `DigitalSignature` via `DigitalSignatureManager.getDigitalSignature(digitalSignatureId)`; if null → HTTP `404` (`"Signature not found"`).
   - If `signatureImage` bytes are null or empty (`length == 0`) → MUST respond HTTP `404` with a fixed generic non-PHI message (NEVER HTTP `200`).
7. **Magic-Byte MIME Detection, Security Headers & Binary Streaming:**
   - Detect MIME type from leading image magic bytes: PNG → `image/png`, JPEG → `image/jpeg`, GIF87a/GIF89a → `image/gif`, defaulting to `image/jpeg` if unrecognized.
   - Set security response headers (`Cache-Control: no-store`, `Pragma: no-cache`, `Referrer-Policy: no-referrer`, `X-Content-Type-Options: nosniff`; header order is not a contract), `Content-Type`, and `Content-Length`, then write and flush bytes to `response.getOutputStream()`.
   - Rethrow `IOException`; catch any other `Exception`, log only the exception class name and redacted summary (never raw throwables, PHI, or signature ID), and send a guarded HTTP `500`.

---

### 4. eForm PDF HTML Composition Pipeline (`EFormRenderPdfHtmlComposer` & Collaborators)

The composition pipeline loads the saved `EForm` by `formDataId`, retrieves stored `EFormValue` rows via `EFormValueDao.findByFormDataId(formDataId)` (coalescing `null` to empty), resolves the single `effectiveContextPath`, and applies the following load-bearing behavioral stages (logging composition failures cleanly without PHI and rethrowing `IllegalStateException` on fail-closed errors):

1. **Stage 1 — Rich Text Letter Whole-Document Replacement & Hardening:**
   - When a stored `EFormValue` with `varName == "Letter"` exists:
     - Reverse `saveRTL()` HTML entities (`&#39;`, `&gt;`, `&lt;`, `&quot;`, with `&amp;` decoded LAST so literal `&amp;lt;` survives as `&lt;`).
     - Handle null, empty, or whitespace-only decoded content cleanly without throwing or skipping document wrapping.
     - Harden the decoded body fragment using JSoup body-fragment parsing (HTML syntax, XHTML escape mode, UTF-8, `prettyPrint(false)`):
       - Remove every inline event handler attribute (`on*`, ASCII case-insensitive).
       - Sanitize URL-bearing attributes (ASCII case-insensitive: `action`, `data`, `formaction`, `href`, `poster`, `src`, `xlink:href`): strip ASCII C0 control characters (`\u0000`–`\u0020`) and internal ASCII whitespace before scheme inspection, permitting only relative same-origin paths, `http:`, `https:`, and non-active raster `data:image/*` (rejecting `javascript:`, `vbscript:`, `data:image/svg+xml`, `data:text/html`, etc.).
       - Remove active embedded/navigation elements: `<base>`, `<embed>`, `<iframe srcdoc>` (and iframes with unsafe/`data:` `src`), `<meta http-equiv="refresh">`, `<object>`, and SVG `<animate>` / `<set>`.
       - **Preserve `<script>` elements** so inline signature initialization geometry and clinic image fixup scripts survive.
     - Anchor bare `/imageRenderingServlet` references onto `<effectiveContextPath>/EFormSignatureViewForPdfGenerationServlet` without double-prefixing and **without widening** to accept foreign context prefixes (e.g., `/otherapp/imageRenderingServlet` on `/carlos`).
     - Wrap the hardened body in a complete HTML document with UTF-8 `<meta>`, print stylesheet (`* { color: #000000; }`, `.DoNotPrint { display: none; }`, `@page { margin: <margin>; }`), and `<body data-carlos-page-margin="<margin>">...</body>`.
     - Validate any configured or default letter page margin so it contains 1 to 4 space-separated non-negative CSS length tokens (`0` or positive numeric values with standard CSS length/percentage units recognized by `EFormBrowserPdfService`), collapsing internal runs of whitespace to single spaces and falling back to a safe positive default page margin (such as a standard print margin in cm or in) when absent or invalid.
2. **Stage 2 — Stored HTML Presence Check:**
   - If the `EForm` HTML is `null`, fail closed with `IllegalStateException`.
3. **Stage 3 — Saved-View Context & Normalization (Strictly AFTER Letter Replacement):**
   - Configure the `EForm` with `effectiveContextPath`, enable render normalization (`enableRenderNormalization()`), and set its `fdid`.
4. **Stage 4 — Signature Image Splicing & `EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl`:**
   - For each stored `EFormValue` with `varName == "signatureValue"` whose value is non-null and non-blank:
     - Locate the `signatureControl.initialize({ ... })` geometry (`eform: true`, numeric `height`, `width`, `top`, `left` in flexible whitespace/property order) using **linear-time $O(N)$ bounded scanning** (NEVER catastrophic-backtracking regexes). If geometry is missing → **fail closed** with `IllegalStateException`.
     - Canonicalize the stored signature URL via `EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(rawUrl, effectiveContextPath)`:
       - Trim input; reject null/empty strings or strings containing HTML/header-injection characters (angle brackets `<`/`>`, carriage return/line feed `\r`/`\n`, or single/double quotes `'`/`"`).
       - Normalize `&amp;` query separators to `&` so legacy HTML-escaped URLs canonicalize cleanly.
       - Map `/imageRenderingServlet` to `/EFormSignatureViewForPdfGenerationServlet`.
       - Parse with `java.net.URI` and reject opaque URIs, absolute/authority/host-bearing URIs, and fragment-bearing URIs.
       - Accept ONLY URI paths matching `/EFormSignatureViewForPdfGenerationServlet` or `<effectiveContextPath>/EFormSignatureViewForPdfGenerationServlet` (**never widening** to accept arbitrary foreign context prefixes).
       - Extract the first `digitalSignatureId` query parameter whose value is ASCII digits only; return `null` if absent or non-numeric.
       - Anchor the canonical output onto `<effectiveContextPath>/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=<digits>` (handling ROOT `""`/`"/"` cleanly without leading `"//"`).
       - If `normalizePdfSignatureUrl` returns `null` → **fail closed** with `IllegalStateException`.
     - Replace the empty `<div id="signatureDisplay"></div>` placeholder with `<div id="signatureDisplay"><img src="<SafeEncode.forHtmlAttribute(url)>" style="position:absolute;left:<left>px;top:<top>px;width:<width>px;height:<height>px;"/></div>` using explicit `px` CSS coordinate units so Standards Mode renders geometry accurately.
     - If `<div id="signatureDisplay"></div>` was not found, append `<div id="carlos-signature-unrendered" style="display:none"></div>` so `EFormBrowserPdfService` requires clinician review rather than shipping an unsigned PDF.
5. **Stage 5 — DOM-Scoped Legacy URL & Image Marker Rewrites (Preserving DOCTYPE & Quirks Mode):**
   - **Preserve DOCTYPE:** Do **NOT** synthesize or inject `<!DOCTYPE html>` onto documents that omit a DOCTYPE. Historical Quirks-Mode clinic eForms depend on Quirks Mode for unitless CSS lengths, hashless hex colors, and box sizing.
   - Compute `<imageServletBase>` as `<effectiveContextPath>/EFormImageViewForPdfGenerationServlet` (never emitting `"//"`).
   - Rewrite legacy relative paths (`../eform/displayImage.do` before `../eform/displayImage`) to `<imageServletBase>`, rewrite `../share/` to `<effectiveContextPath>/share/`, and fold leading slashes via `EFormAssetReferences.foldMarkerLeadingSlash(...)`.
   - Parse with JSoup (HTML syntax, XHTML escape mode, UTF-8, `prettyPrint(false)`) and apply **strictly context-scoped rewrites**:
     - **Inside HTML element resource attributes** (`background`, `href`, `src`, `style`, etc.): rewrite BOTH `${oscar_image_path}` and `$%7Boscar_image_path%7D` to `<imageServletBase>?imagefile=`, and rewrite legacy `/eform/displayImage(.do)` paths (including `<effectiveContextPath>/eform/displayImage(.do)` and single-segment legacy context prefixes without producing double-context paths) to `<imageServletBase>`.
     - Percent-encode URL/CSS-hostile filename characters (including `'+'`, spaces, brackets, braces, pipes, backslashes, carets, parentheses, and quotes as appropriate) following `?imagefile=` — handling whole-URL `src`/`href` values and embedded CSS `url(...)` references (stopping at matching closing quote/`&`/`#` for quoted `url(...)`, or quote/`)`/whitespace for unquoted `url(...)`) consistently with query decoding so literal `'+'` in filenames round-trips without corruption.
     - **Inside `<script>` and `<style>` DataNodes:** rewrite ONLY literal `${oscar_image_path}` and `/eform/displayImage(.do)` references (needed by dynamic provider stamps and CSS `url(...)`), and **NEVER rewrite `$%7Boscar_image_path%7D` inside `<script>` DataNodes** (clinic eForms contain JS string-replacement calls on that literal token).
     - **NEVER rewrite clinical text nodes, `<textarea>` bodies, or `<input value>` clinical fields** in a way that injects image servlet URLs into render grants. Coordinate `eForm.setImagePath(effectiveContextPath)` cleanly so clinical user text cannot widen asset render grants.
   - Ensure print-suppressed `.DoNotPrint` elements are hidden for PDF capture cleanly (not limited solely to elements already carrying an inline `style` attribute).
   - Optional `stamps.js` pruning: if the HTML references `stamps.js` (case-insensitive) and `DisplayImage2Action.getImageFile("stamps.js").isFile()` is `false`, remove `<script src>` elements targeting `stamps.js` (leaving HTML untouched if directory lookup fails).
6. **Stage 6 — Passive Renderer View Profile & Interactive Script Stripping (AFTER Marker/URL Rewrites):**
   - Strip literal `${oscar_signature_code}`.
   - Remove interactive-only `<script src="...">` elements **after** URL/marker rewrites (also recognizing any remaining `${oscar_image_path}` / `$%7Boscar_image_path%7D` prefix), extracting `imagefile=` case-insensitively (supporting both `&` and `&amp;`) or the final path segment (lowercased with `Locale.ROOT`), stripping interactive editor, floating-toolbar, and control scripts (`editControl*`, `eform_floating_toolbar*`, `faxControl*`, `imageControl*`, `printControl*`, `signatureControl*`) while **always preserving `APCache.js`**.
   - Remove `insertEditControl()` calls from inline `<script>` elements while **preserving any trailing `;`** so control-flow statements (`if (cond) insertEditControl(); else init();`) remain syntactically valid.
   - Remove interactive editor toolbar DOM elements (`#edit-controllers, .edit-controllers, #eform_floating_toolbar`).
   - Inject a guarded stripped-editor compatibility shim so inline event handlers and clinic scripts previously backed by stripped editor scripts do not throw `ReferenceError` during passive PDF capture:
     - Initialize `window.cache` when undefined using real `createCache(...)` if `typeof createCache === 'function'`, else provide a minimal non-fabricating fallback cache supporting `addMapping`, `put`, and `isEmpty` (returning `true`) — **deliberately NO `get` method** (so missing data never fabricates blank fields) and **NO nonexistent `clear` method** (`APCache.js` defines no `clear()`).
     - Provide guarded (`window.fn = window.fn || ...`) no-op fallbacks for interactive editor/control globals referenced by clinic eForms and untouched `editControl2.js` / RTL templates (listed strictly alphabetically; declaration order is not a contract): `checkKeyResponse` (returning `false`), `collapseFooter`, `consultantSearch`, `doHtml`, `editControlContents` (returning `""`), `fetchAttached`, `getMeasures`, `insertEditControl`, `maximize`, `parseTemplate`, `printKey`, `saveRTL`, `seteditControlContents`, `Start`, `updateAttached`, `usecss`, `viewsource`.
   - Support disabling the saved-view dependency profile via `CarlosProperties.getInstance().getBooleanProperty("eform_pdf_browser_saved_view_profile_enabled", "true")`.
   - Insert runtime dependencies early in `<head>` (after document charset/title metadata):
     - When the saved-view profile is enabled, include `jquery-ui-1.14.2.min.css`, `jquery-3.7.1.min.js`, `jquery-ui-1.14.2.min.js`, and `bootstrap.bundle.min.js` under `effectiveContextPath` (**MUST OMIT Bootstrap CSS** so clinic eForm typography and margins match the interactive screen).
     - Always include `<script>window.__carlosEformPdfRender=true;</script>`, `<script src="<effectiveContextPath>/eform/eform-runtime-compat.js">`, a no-op `window.signatureControl.initialize`, and a **guarded** `window.AddOtherFax = window.AddOtherFax || function(){return false;}` (never unconditionally clobbering an eForm's own `AddOtherFax`).
   - Append missing hidden `<input type="hidden">` controls in `<body>` for `context` (`effectiveContextPath`), `demographicNo`, `fid`, `fdid`, and (when saved-view profile is enabled) `carlosEformRendererApCacheUrl` (`<effectiveContextPath>/EFormApCacheForPdfGenerationServlet`), plus `#otherFaxInput` inside the first `<form>` (or `<body>` if no form exists). Detect existing controls by inspecting actual form controls (`input[name=...]`, `select[name=...]`, `textarea[name=...]`) rather than non-input elements sharing an `id`.
7. **Stage 7 — Legacy Measurement History Embedding:**
   - Peek the render grant for `renderToken` and invoke `LegacyMeasurementHistory.embed(html, eForm, renderGrant != null && renderGrant.allowsMeasurementHistory())`. MUST NOT add measurement AP keys to the render grant.
8. **Stage 8 — Render Grant Population (Assets, Provider Stamps, APCache Keys):**
   - Extract referenced asset filenames strictly from parsed DOM resource attributes and `<script>`/`<style>` DataNodes targeting `/EFormImageViewForPdfGenerationServlet?` (accepting optional leading `/`, decoding `imagefile` consistently with `+` handling, validating via `PathValidationUtils.validatePathComponent`; silently skipping malformed names).
   - **Conditional Provider Signature Stamp Synthesis (`consult_sig_<digits>.png`):**
     - Trigger ONLY when the HTML references `"consult_sig_"` and no already-referenced asset filename starts with `"consult_sig_"` (preserving explicit provider stamps already referenced in RTL letters).
     - Resolve the provider number from stored `EFormValue` `"current_user_id"`, falling back to `eForm.getProviderNo()`, requiring non-blank ASCII digits only.
     - Verify stamp file existence via `DisplayImage2Action.getImageFile(fileName)` requiring `isFile() && length() > 0`. **Fail CLOSED on `SecurityException` or path-validation failure** (never authorizing an unvalidated asset).
     - Authorize existing stamps; if expected stamps are absent, remove `#StampSignature` elements and append `<div id="carlos-provider-stamp-missing" style="display:none"></div>`.
   - Authorize collected asset filenames via `EFormRenderTokenService.getInstance().authorizeAssets(renderToken, ...)`.
   - **APCache Key Extraction (`EFormRenderPdfHtmlComposer.referencedApCacheKeys(String)`):**
     - Implement with **linear-time $O(N)$ bounded scanning** (zero catastrophic backtracking / ReDoS).
     - Match both single-argument and multi-argument `.lookup('<key>' ...)` / `.lookup("<key>" ...)` calls (accepting `,` or `)` after the first key argument, requiring matching quotes) AND case-insensitive `values: ['<k1>', ...]` arrays (bounded per-block scan, matching quote pairs, valid AP key characters, bounded key length and total key count).
   - **Clinic Script APCache Scanning:**
     - Scan referenced `<script src=".../EFormImageViewForPdfGenerationServlet?...">` files (excluding `APCache.js`) ONLY when the validated filename has a `.js` extension and resolves to a regular, non-symlink file.
     - Deduplicate scanned filenames and enforce safe resource caps on single-file size, total files scanned, and cumulative bytes read before extracting keys via `referencedApCacheKeys`.
   - Authorize collected AP keys via `EFormRenderTokenService.getInstance().authorizeApKeys(renderToken, ...)`.
9. **Stage 9 — Finalization:**
   - Persist the composed HTML onto the `EForm`, stamp its current date/time (`setNowDateTime()`), and return the finalized HTML string.

---

## Security & Privacy

- **Zero PHI & Zero Capability Leakage in Logs:** Never log render tokens, capability cookies, stored eForm field values, patient names, or signature IDs. Always redact URLs and stack traces via `RenderLogRedaction.redactUrls`, `RenderLogRedaction.stackSummary`, or `LogSafe.exceptionTrace` — never pass raw throwables or unsanitized exception messages to loggers on token-bearing routes.
- **IP-Literal Loopback + Anti-Proxy Defense:** All three servlet routes verify `remoteAddr` via IP-literal loopback parsing (no DNS) first AND reject reverse-proxy forwarding headers (`EFormRendererRequestAuthorization.wasForwarded`) across BOTH render-cookie and session branches.
- **No Session Creation on Render Routes:** Never call `request.getSession()` or `request.getSession(true)` on loopback render routes.
- **Strict 401-Before-400 & Path Traversal Safety:** `/EFormImageViewForPdfGenerationServlet` enforces loopback (`403`) → auth presence (`401`) → `PathValidationUtils.validatePathComponent(...)` (`400`) → resource authorization (`403`), retains a direct file-open sink for Sonar `S2083` / Semgrep compliance, emits `X-Content-Type-Options: nosniff`, and applies `Content-Security-Policy: sandbox` on HTML and SVG assets.
- **Defense-in-Depth CSP & RTL Hardening:** Both render-page CSP policies enforce `frame-src 'none'`, `child-src 'none'`, and `worker-src 'none'` without reflecting untrusted `Host` headers; Rich Text Letter hardening strips `on*` handlers, C0 controls, dangerous URL schemes across all URL-bearing attributes, and active elements (`<base>`, `<embed>`, `<iframe srcdoc>`, `<meta http-equiv="refresh">`, `<object>`, SVG `<animate>`/`<set>`).
- **Linear-Time Scanning & Bounded Resource Reads:** Signature geometry extraction and APCache key extraction execute in linear $O(N)$ time (zero ReDoS); clinic script scanning reads only deduplicated regular non-symlink `.js` files under bounded per-file, file-count, and cumulative byte limits.
- **Fail-Closed Signed Document Integrity & Cross-Patient Isolation:** Invalid signature geometry or URLs fail closed (`IllegalStateException`); missing placeholders emit `#carlos-signature-unrendered`; zero-byte assets or signatures return HTTP `404`; `/EFormSignatureViewForPdfGenerationServlet` enforces form-value reference pre-filtering, `ModuleType.E_FORM`, and `demographicId` equality before streaming magic-byte-typed bytes with `nosniff`, `no-store`, `no-cache`, and `no-referrer`.

---

## Acceptance Criteria

1. All 4 components are cleanly implemented under `GPL-2.0-or-later` using Java 25 and CARLOS MVC conventions, with fresh CARLOS MVC class names for the two Tier C servlets mapped to `/EFormImageViewForPdfGenerationServlet` and `/EFormSignatureViewForPdfGenerationServlet` in `web.xml`, and with strictly minimal Tier B ABI (`EFormBrowserRenderPageServlet.RENDER_TOKEN_PARAM`/`doGet` and `EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl`/`referencedApCacheKeys` only).
2. Non-loopback requests to all three routes return HTTP `403`; IP-literal loopback (`127.0.0.1`, `::1`, `0:0:0:0:0:0:0:1`, `::ffff:127.0.0.1`) is accepted without DNS lookups.
3. `/EFormImageViewForPdfGenerationServlet` enforces the exact check order `403` loopback → `401` auth presence (non-forwarded session or render cookie) → `400` `PathValidationUtils.validatePathComponent` → `403` resource authorization (`_eform` READ or `_prevention` READ for `vaccine-brands.json`; `grant.allowsAsset` in cookie mode), returns HTTP `404` on zero-byte files, and emits `nosniff` + `sandbox` CSP on HTML/SVG.
4. `/EFormViewForPdfGenerationServlet` validates `fdid` before bootstrap exchange, enforces `isAllowedAccessToPatientRecord`, `_eform.<roleType>`, and anti-proxy checks on the session branch, emits restrictive CSP (`frame-src 'none'`, `child-src 'none'`, `worker-src 'none'`) without untrusted `Host` reflection in `connect-src`, and handles ROOT (`""`/`"/"`) cleanly.
5. `/EFormSignatureViewForPdfGenerationServlet` detects PNG/JPEG/GIF magic bytes, emits `nosniff`, `Cache-Control: no-store`, `Pragma: no-cache`, and `Referrer-Policy: no-referrer`, rejects null/zero-byte signatures with HTTP `404`, and enforces form-reference + `ModuleType.E_FORM` + patient binding.
6. The HTML composition pipeline preserves Quirks Mode vs Standards Mode DOCTYPEs, uses a single `effectiveContextPath`, preserves compatibility with all `EFormBrowserPdfService` DOM/runtime markers (`data-carlos-page-margin`, `#signatureDisplay img`, `#carlos-signature-unrendered`, `#carlos-provider-stamp-missing`, `#carlos-lab-ds-stubbed`, `window.__carlosEformTimerCompat`, `#carlos-eform-timer-compat-error`, `#carlos-render-advisory`, `#carlos-apcache-lookup-failure`, `.carlos-render-nonpage`), rewrites both `${oscar_image_path}` and `$%7Boscar_image_path%7D` in DOM attributes while rewriting ONLY literal `${oscar_image_path}` + `/eform/displayImage(.do)` inside `<script>`/`<style>` DataNodes, handles `'+'` consistently, runs linear-time $O(N)$ bounded scanning, strips interactive scripts after rewrites while preserving `APCache.js` (and emitting a non-fabricating fallback cache without `get` or `clear`), emits explicit `px` signature coordinates anchored onto `effectiveContextPath` without widening foreign contexts, hardens RTL letters against C0/URL/active-container attacks, and preserves `current_user_id` → `eForm.getProviderNo()` stamp resolution with fail-closed validation.
7. All new JUnit 5 tests follow strict BDD method naming (`should<Action>_<preposition><Condition>`), `Batch4aCharacterizationTest` and fresh Role B unit suites pass offline (`mvn -o test`), Checkstyle/SpotBugs/Semgrep/PMD pass, and Playwright eForm PDF suites pass in Phase C.
