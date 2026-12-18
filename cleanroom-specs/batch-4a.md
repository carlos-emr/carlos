# Clean-Room Specification — Track 1 Batch 4a: eForm Browser PDF Pipeline

## Scope & Purpose

This specification defines the observable external contracts, behavioral requirements, security invariants, and acceptance criteria for **Track 1 Batch 4a** of CARLOS EMR (`release/2026.08`): the loopback browser-based eForm PDF rendering pipeline.

Batch 4a comprises four cohesive components that prepare and serve a saved eForm and its referenced assets and signatures to the headless browser PDF renderer (`EFormBrowserPdfService`) over loopback:

1. **Browser Render Page Servlet (`io.github.carlos_emr.carlos.eform.util.EFormBrowserRenderPageServlet`)** — **Tier B** servlet mapped in `web.xml` to Tier A `<url-pattern>/EFormViewForPdfGenerationServlet</url-pattern>`. Owns IP-literal loopback enforcement, render-token redemption or `_eform` session authorization, per-render Content-Security-Policy (CSP), static resource authorization, and HTML response delivery.
2. **eForm PDF Image Asset Servlet** — **Tier C** (must be implemented under a fresh, role-named CARLOS MVC class name in `io.github.carlos_emr.carlos.eform.util` or `io.github.carlos_emr.carlos.eform.web`), mapped in `web.xml` to Tier A `<url-pattern>/EFormImageViewForPdfGenerationServlet</url-pattern>`. Streams shared eForm template assets (images, scripts, stylesheets, HTML/RTL templates, and `vaccine-brands.json`) over loopback to authorized browser-render or authenticated session callers.
3. **eForm PDF Signature Image Servlet** — **Tier C** (must be implemented under a fresh, role-named CARLOS MVC class name), mapped in `web.xml` to Tier A `<url-pattern>/EFormSignatureViewForPdfGenerationServlet</url-pattern>`. Streams PHI-bearing stored digital signature images exclusively over loopback under a live render capability cookie bound to the specific eForm and patient.
4. **eForm PDF HTML Composer (`io.github.carlos_emr.carlos.eform.util.EFormRenderPdfHtmlComposer`)** — **Tier B** static facade whose internal composition, Rich Text Letter hardening, passive view-profile transformation, DOM-scoped URL rewriting, signature splicing, and render-grant scanning MUST be decomposed into focused, clean CARLOS MVC collaborators/services while preserving only the minimal required external static entry points.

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
   - `public final void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException`
2. **`io.github.carlos_emr.carlos.eform.util.EFormRenderPdfHtmlComposer`** (`public final class`, private constructor):
   - `public static String normalizePdfSignatureUrl(String rawUrl, String contextPath)` (consumed by `AddEForm2Action`).
   - Package-private: `static Set<String> referencedApCacheKeys(String html)` (consumed by `EFormRendererRequestAuthorization` when scanning static JS files for APCache keys).
   - *(All internal HTML composition, letter processing, view-profile transformation, URL rewriting, signature splicing, and grant-scanning services/methods are internal to Role B and may be named and structured freely using CARLOS MVC conventions.)*

### Collaborator Contracts (Existing Non-Target CARLOS Services)

- **`EFormRenderTokenService`**: `getInstance()`, `RenderToken.fromRequestValue(String)`, `peek(RenderToken)`, `authorizeAssets(RenderToken, Collection<String>)`, `authorizeApKeys(RenderToken, Collection<String>)`.
- **`EFormRendererRequestAuthorization`**: `exchangeBootstrap(HttpServletRequest, RenderToken)`, `setRendererCookie(HttpServletRequest, HttpServletResponse, RenderSession)`, `grantFromCookie(HttpServletRequest)`, `isLoopback(String)`, `authorizeReferencedStaticResources(RenderGrant, String, String, ServletContext)`.
- **`EFormAssetContentType`**: `forFilename(String)` returning `Optional<String>` MIME allowlist shared with `DisplayImage2Action`.
- **`EFormAssetReferences`**: `foldMarkerLeadingSlash(String)`.
- **`DisplayImage2Action`**: `getImageFile(String)` returning a directory-confined `File` inside the eForm image directory.
- **`LegacyMeasurementHistory`**: `embed(String html, EForm eForm, boolean authorized)`.
- **`EForm` / `EFormDataDao` / `EFormValueDao` / `DigitalSignatureManager` / `SecurityInfoManager` / `PathValidationUtils` / `HtmlResponse` / `RequestNegotiation` / `RenderLogRedaction` / `LogSafe` / `SafeEncode` / `CarlosProperties`**.
- **Response-filter skip attribute**: `io.github.carlos_emr.carlos.web.eform.EformViewForPdfGenerationServlet.SKIP_HTML_INJECTION_ATTRIBUTE` (set to `Boolean.TRUE` when `browserRender=true`).
- **DOM diagnostic markers & runtime hooks consumed by `EFormBrowserPdfService` and clinic eForms**:
  - Signature-unrendered marker: `<div id="carlos-signature-unrendered" style="display:none"></div>`
  - Missing-provider-stamp marker: `<div id="carlos-provider-stamp-missing" style="display:none"></div>`
  - Rich Text Letter body attribute: `<body data-carlos-page-margin="<margin>" style='width:640px;'>`
  - Browser render flag script: `window.__carlosEformPdfRender=true;`
  - Hidden `<input>` elements: `context`, `demographicNo`, `fid`, `fdid`, `#otherFaxInput`, and `carlosEformRendererApCacheUrl`.

---

## Behavioral Requirements

### Shared Loopback & Context-Path Rules

1. **IP-Literal Loopback Enforcement (All Three Servlets):**
   - Inspect `request.getRemoteAddr()` first using strict IP-literal parsing with **zero hostname DNS lookups**.
   - Accept IPv4 loopback (`127.0.0.1`), IPv6 loopback (`::1` and full `0:0:0:0:0:0:0:1`), and IPv4-mapped IPv6 loopback (`::ffff:127.0.0.1` and equivalent canonical hex/full forms).
   - Reject null, blank, hostnames, and all non-loopback addresses immediately with HTTP `403`.
2. **Single Effective Context Path Resolution:**
   - Compute a single normalized effective context path once per render and use it uniformly across image servlet base URLs, `../share/` rewrites, `eForm.setImagePath(...)`, legacy displayImage rewrites, signature URL anchoring, Rich Text Letter signature anchoring, hidden renderer inputs, and CSP `connect-src`:
     - When `contextPath != null`: ROOT deployments (`""` or `"/"`, after trimming) MUST normalize to `""` (empty string) — NEVER fall back to `project_home` when `contextPath` is explicitly non-null. Any non-empty context path trims whitespace, strips trailing slashes, and carries a single leading `"/"` (never emitting a leading `"//"`).
     - Fall back to `"/" + stripped(project_home)` ONLY when `contextPath == null` and `CarlosProperties` property `project_home` is non-blank.
3. **Guarded Error Responses:**
   - Whenever sending an error status inside an exception handler, check `!response.isCommitted()` and wrap `response.sendError(...)` in a local `IOException` catch so a client disconnect never escapes the error handler.

### 1. Browser Render Page Servlet (`/EFormViewForPdfGenerationServlet`)

1. **Loopback Enforcement:** Apply the shared IP-literal loopback check first; non-loopback → HTTP `403`.
2. **Browser-Render Flag & HTML Injection Bypass:** Parse `browserRender = "true".equals(request.getParameter("browserRender"))`. When `true`, set request attribute `SKIP_HTML_INJECTION_ATTRIBUTE = Boolean.TRUE` so downstream filters (such as `LogoutBroadcastFilter`) do not alter the captured eForm DOM.
3. **`fdid` Validation (Strictly BEFORE Bootstrap Exchange):**
   - Read parameter `fdid` and validate it BEFORE redeeming any single-use bootstrap token so malformed requests never consume a valid token.
   - Missing or whitespace-only → HTTP `400` (`"Missing required parameter: fdid"`).
   - Not parseable as a 32-bit integer → HTTP `400` (`"Invalid parameter: fdid must be a valid number"`).
4. **Authorization:**
   - **When `browserRender == true`:**
     - Wrap `request.getParameter(RENDER_TOKEN_PARAM)` using `RenderToken.fromRequestValue(...)`.
     - Redeem the bootstrap token via `EFormRendererRequestAuthorization.exchangeBootstrap(request, renderToken)` (which fails closed on reverse-proxy forwarding headers) and retrieve the render grant via `EFormRenderTokenService.getInstance().peek(renderToken)`.
     - If the redeemed session is null, the grant is null, or the grant's `fdid` does not equal the parsed `fdid`, return HTTP `403` (`"Saved eForm PDF rendering requires a valid render token"`).
     - Issue the renderer capability cookie via `EFormRendererRequestAuthorization.setRendererCookie(request, response, renderSession)`.
   - **When `browserRender == false` (session path):**
     - Reject reverse-proxied/forwarded requests carrying proxy forwarding headers (`X-Forwarded-For`, `Forwarded`, `X-Real-IP`, `X-Forwarded-Host`, `X-Forwarded-Proto`) with HTTP `403`.
     - Read existing session ONLY (`request.getSession(false)` — never create a session).
     - Require non-null `LoggedInInfo` with non-null `loggedInProvider` and `loggedInSecurity`; otherwise return HTTP `403`.
     - Load `EFormData` via `EFormDataDao.find(formDataId)`; if absent, refuse with HTTP `403`.
     - When `eFormData.getDemographicId() != null`, verify `SecurityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, eFormData.getDemographicId())`; denial → HTTP `403`.
     - Check `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demographicIdStr)` (passing `null` when `eFormData.getDemographicId() == null`). Denial → HTTP `403` (`"Saved eForm PDF rendering requires an authenticated _eform session"`).
     - When `eFormData.getRoleType()` is non-blank and not the literal string `"null"`, enforce role-restricted access via `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform." + roleType, SecurityInfoManager.READ, null)`. Denial → HTTP `403`.
     - If request parameter `providerId` is present and non-blank, verify its trimmed value equals `loggedInInfo.getLoggedInProviderNo()`; mismatch → HTTP `403` (`"Renderer request requires a matching provider session"`).
5. **Security & CSP Headers:** Before writing HTML, set:
   - `X-Content-Type-Options: nosniff`
   - `Cache-Control: no-store`
   - `Pragma: no-cache`
   - `Referrer-Policy: no-referrer`
   - `Content-Security-Policy`:
     - Non-browser (`browserRender == false`):
       `default-src 'self'; script-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; frame-src 'none'; child-src 'none'; worker-src 'none'; style-src 'self' 'unsafe-inline'; img-src 'self' data:`
     - Browser-render (`browserRender == true`):
       `default-src 'self' data:; script-src 'self' 'unsafe-inline' 'unsafe-eval'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; frame-src 'none'; child-src 'none'; worker-src 'none'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src <connectSource>`
       where `<connectSource>` narrows APCache XHR access to `<scheme>://<loopbackHost>:<localPort><effectiveContextPath>/EFormApCacheForPdfGenerationServlet` derived strictly from a validated IP-literal loopback local socket address (`request.getLocalAddr()` / `request.getLocalPort()` normalized so IPv4-mapped IPv6 maps to `127.0.0.1` and IPv6 loopback is bracketed `[::1]`) and the normalized `effectiveContextPath` (never emitting a leading `//` when `contextPath` is `"/"`). **MUST NEVER reflect untrusted `Host` header / `request.getServerName()` values or perform DNS lookups.** Whenever the request is null, the local address is not loopback, the port is invalid, or URI construction fails, `<connectSource>` MUST fail closed to `'none'`.
6. **Composition & Static Granting:**
   - Invoke Role B's internal eForm PDF HTML composition pipeline with `(formDataId, request.getContextPath(), renderToken)`.
   - When a browser render grant is active, call `EFormRendererRequestAuthorization.authorizeReferencedStaticResources(browserGrant, html, effectiveContextPath, getServletConfig() == null ? null : getServletContext())`.
   - Write the HTML response via `HtmlResponse.of(HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET, html).writeTo(response)`.
7. **Error Handling:**
   - Catch `IOException` locally (client disconnect), log at debug with `RenderLogRedaction.redactUrls` and no raw throwable, and do not rethrow.
   - Catch any other `Exception`, log only the exception class name plus redacted summary (`RenderLogRedaction.stackSummary(e)` — never attach raw throwables or unsanitized messages carrying PHI/CRLF), and send a guarded HTTP `500` with fixed message `"An internal error occurred. Please try again or contact your system administrator."`.

### 2. eForm PDF Image Asset Servlet (`/EFormImageViewForPdfGenerationServlet`)

Checks MUST execute in the exact strict order below:

1. **Step 1 — Loopback Gate (HTTP `403`):** Apply the shared IP-literal loopback check on `request.getRemoteAddr()`. Reject any non-loopback address with HTTP `403` immediately.
2. **Step 2 — Authentication Presence & Anti-Proxy Gate (HTTP `401`, No Session Allocation):**
   - Reject requests carrying reverse-proxy forwarding headers (`X-Forwarded-For`, `Forwarded`, `X-Real-IP`, `X-Forwarded-Host`, `X-Forwarded-Proto`) on BOTH session and render-cookie paths with HTTP `401` (or fail closed before validating parameters).
   - Inspect existing session ONLY via `request.getSession(false)` (never create a session). Check for a valid authenticated `LoggedInInfo` (non-null provider and security).
   - If no authenticated session is present, obtain a render grant via `EFormRendererRequestAuthorization.grantFromCookie(request)`.
   - If neither an authenticated non-forwarded session nor a valid non-forwarded render cookie grant is present, respond immediately with HTTP `401` (BEFORE validating `imagefile` so unauthenticated probes receive `401`, never `400`).
3. **Step 3 — Filename Validation (HTTP `400`, Direct Sanitization Assignment):**
   - Read parameter `imagefile` and validate as a single path component by assigning directly: `String fileName = PathValidationUtils.validatePathComponent(rawFileName, "imagefile");` (retaining the validated return assignment directly into the variable passed to file resolution for static taint analysis and Semgrep compliance).
   - On null/blank input or `FileValidationException`, respond with HTTP `400` (client error — NEVER HTTP `403`).
4. **Step 4 — Resource Authorization (HTTP `403`):**
   - **Authenticated Session Mode:** Require `_eform` READ privilege via `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)`. Exception for `"vaccine-brands.json"` ONLY: accept EITHER `_eform` READ OR `_prevention` READ. Lack of required privilege → HTTP `403`.
   - **Render Capability Cookie Mode:** Require `grant.allowsAsset(fileName)`. Denial → HTTP `403`.
5. **Step 5 — Existence, Zero-Byte Invariant (HTTP `404`), Direct File Sink & Security Headers:**
   - Resolve the confined `File` via `DisplayImage2Action.getImageFile(fileName)` and retain a direct file-open sink (`Files.newInputStream` or `FileInputStream`) inside the servlet class alongside the `PathValidationUtils` validation call (maintaining Semgrep and Sonar `S2083` policy compliance).
   - If the resolved file does not exist, is not a regular file, or has length `0`, MUST respond with HTTP `404` and zero streamed payload bytes. A zero-byte asset MUST NEVER return HTTP `200`.
   - Resolve MIME type via `EFormAssetContentType.forFilename(file.getName())`. Unsupported extension → HTTP `400`.
   - Always set `X-Content-Type-Options: nosniff`.
   - If `RequestNegotiation.isHtmlContentType(contentType)` or `"image/svg+xml".equalsIgnoreCase(contentType)` (with narrow `@SuppressFBWarnings("IMPROPER_UNICODE")` where appropriate), MUST set `Content-Security-Policy: sandbox`.
   - Set `Content-Type` to the allowlisted MIME type.
   - Set `Content-disposition: inline; filename="<sanitized>"`, removing ASCII/C1 control characters, quotes (`"`, `'`), and semicolons (`;`), defaulting to `"image"` if blank after sanitization.
6. **Step 6 — Streaming & Guarded Exception Handling:**
   - Stream file bytes to `response.getOutputStream()` using try-with-resources.
   - Rethrow `ServletException` and `IOException`.
   - Map `IllegalArgumentException` → HTTP `400`, `SecurityException` → HTTP `403`, other `Exception` → HTTP `500` (fixed generic message), logging only `LogSafe.exceptionTrace(e)` and guarding `response.sendError(...)` against committed responses and disconnect `IOException`s.

### 3. eForm PDF Signature Image Servlet (`/EFormSignatureViewForPdfGenerationServlet`)

1. **Loopback Gate (HTTP `403`):** Apply the shared IP-literal loopback check first; non-loopback → HTTP `403`.
2. **Render-Grant-Only Authorization (HTTP `401`):**
   - Retrieve grant via `EFormRendererRequestAuthorization.grantFromCookie(request)`.
   - No authenticated `HttpSession` fallback is permitted on this route.
   - Absent, invalid, or forwarded grant → HTTP `401`.
3. **Parameter Validation (HTTP `400`):**
   - Read `digitalSignatureId`. Require a non-null ASCII digits-only string parseable as a 32-bit integer without overflow; otherwise respond HTTP `400` (`"Invalid digitalSignatureId"`).
4. **Form Reference Pre-Filter (HTTP `403`):**
   - Query `EFormValueDao.findByFormDataId(grant.fdid())`. A `null` return MUST fail closed (HTTP `403`).
   - For each stored `EFormValue` with non-null `varValue`:
     - If `"Letter".equals(value.getVarName())`, apply the single-pass `saveRTL()` HTML-entity reversal (decoding `&#39;`, `&gt;`, `&lt;`, `&quot;`, and `&amp;` last) before matching.
     - Verify whether the stored value contains a query parameter `digitalSignatureId=<exactDigits>` preceded by `?`, `&`, or `&amp;`. A malformed `?amp;digitalSignatureId=...` sequence MUST NOT match.
   - If no stored value references the exact requested numeric `digitalSignatureId`, respond HTTP `403`.
5. **Authoritative Module & Patient Binding (HTTP `403` / `404`):**
   - Load `EFormData` via `EFormDataDao.findByFormDataId(grant.fdid())`. If null → HTTP `403`.
   - Load metadata via `DigitalSignatureManager.getDigitalSignatureMetadata(digitalSignatureId)`. If null → HTTP `404`.
   - Verify `metadata.getModuleType() == ModuleType.E_FORM`, `eFormData.getDemographicId() != null`, and `eFormData.getDemographicId().equals(metadata.getDemographicId())`. Any failure → HTTP `403`.
6. **Image Retrieval & Zero-Byte Invariant (HTTP `404`):**
   - Load the full `DigitalSignature` via `DigitalSignatureManager.getDigitalSignature(digitalSignatureId)`.
   - If null → HTTP `404` (`"Signature not found"`).
   - Retrieve `signatureImage` bytes; if null or empty (`length == 0`) → MUST respond HTTP `404` (`"Signature image data is missing"`). NEVER return HTTP `200` for empty or null bytes.
7. **Magic-Byte MIME Detection, Security Headers & Binary Streaming:**
   - Detect the actual image MIME type from leading magic bytes: PNG signature bytes → `image/png`, JPEG SOI bytes → `image/jpeg`, GIF87a/GIF89a header bytes → `image/gif`, defaulting to `image/jpeg` if unrecognized.
   - Always set `X-Content-Type-Options: nosniff`, `Cache-Control: no-store`, `Pragma: no-cache`, and `Referrer-Policy: no-referrer`.
   - Set `Content-Type` to the detected MIME type and `Content-Length` to the byte length, write and flush bytes to `response.getOutputStream()` (with narrowly scoped Semgrep/SpotBugs justification if needed for binary output streaming).
   - Rethrow `IOException`; catch any other `Exception`, log only the exception class name and redacted summary (never raw throwable, PHI, or signature ID), and send a guarded HTTP `500`.

### 4. eForm PDF HTML Composition Pipeline (`EFormRenderPdfHtmlComposer` & Collaborators)

The internal composition pipeline loads `new EForm(String.valueOf(formDataId))`, fetches `EFormValueDao.findByFormDataId(formDataId)` (coalescing null to an empty list), resolves the single `effectiveContextPath` (using `CarlosProperties` `"project_home"` ONLY when `contextPath == null`), and executes the following **load-bearing ordered pipeline** (logging `"EFORM_PDF_COMPOSITION_FAILED"` once on `IllegalStateException` and rethrowing):

1. **Step 1 — Rich Text Letter Whole-Document Replacement & Hardening:**
   - Locate the first `EFormValue` with `varName == "Letter"`.
   - Reverse `saveRTL()` HTML entities in exact order so `&amp;` decodes LAST (`&#39;` → `'`, `&gt;` → `>`, `&lt;` → `<`, `&quot;` → `"`, then `&amp;` → `&`, ensuring literal `&amp;lt;` survives as `&lt;`).
   - Guard null, empty, or whitespace-only decoded letter bodies safely without throwing or skipping document wrapping.
   - Harden the decoded fragment via JSoup body-fragment parsing (HTML syntax, XHTML escape mode, UTF-8, `prettyPrint(false)`):
     - Strip every attribute whose name starts with ASCII case-insensitive `on` (inline event handlers).
     - Inspect all URL-bearing attributes (`href`, `src`, `action`, `formaction`, `xlink:href`, `poster`, `data`, ASCII case-insensitive): strip all ASCII C0 control characters (`\u0000`–`\u0020`) and internal ASCII whitespace/tab/CR/LF before scheme parsing, and enforce a safe URL scheme allowlist (relative same-origin paths, `http:`, `https:`, and non-active `data:image/*` where required — rejecting `javascript:`, `vbscript:`, active `data:`, etc.).
     - Remove active embedded/navigation elements: `<iframe srcdoc>` (and iframes with `data:` or unsafe `src`), `<meta http-equiv="refresh">`, `<base>`, `<object>`, `<embed>`, and SVG `<animate>` / `<set>` elements.
     - **MUST preserve `<script>` elements** so inline signature initialization geometry and clinic image fixup scripts survive.
   - Anchor bare `/imageRenderingServlet` references onto `<effectiveContextPath>/EFormSignatureViewForPdfGenerationServlet` without double-prefixing already-prefixed paths (and **do NOT widen** to accept foreign context prefixes such as `/oscar/imageRenderingServlet` on `/carlos`).
   - Wrap the hardened body in a complete HTML document containing UTF-8 `<meta>`, print `<style>` (`* { color: #000000; }.DoNotPrint { display: none; }@page { margin: <margin>; }`), and `<body data-carlos-page-margin="<margin>" style='width:640px;'>...</body>`.
   - Resolve `<margin>` from property `eform_rtl_letter_page_margin` (default `"2cm"`): trim and **collapse internal runs of whitespace to a single ASCII space**, validate 1 to 4 space-separated CSS lengths (`0` or up to 3 integer digits with optional decimal point and up to 3 fractional digits followed by `cm`, `mm`, `in`, `pt`, `pc`, `px`, `em`, `rem`, or `%`), and fall back to `"2cm"` if invalid.
2. **Step 2 — Stored HTML Presence Check:**
   - If `eForm.getFormHtml() == null`, throw `IllegalStateException`.
3. **Step 3 — Saved-View Context & Normalization (Strictly AFTER Letter Replacement):**
   - Invoke `eForm.setContextPath(effectiveContextPath)`, `eForm.enableRenderNormalization()`, and `eForm.setFdid(eForm.getFdid())`.
4. **Step 4 — Signature Image Splicing (`EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl`):**
   - For each `EFormValue` with `varName == "signatureValue"`:
     - Skip null or blank values (unsigned form).
     - Locate `signatureControl.initialize({ eform:true, height:<h>, width:<w>, top:<t>, left:<l> })` (allowing flexible whitespace and digit-only geometry values) using **linear-time $O(N)$ bounded scanning** (NEVER unbounded backtracking regexes that exhibit $O(N^2)$ ReDoS on repeated unmatched openings). If missing → **fail closed** with `IllegalStateException`.
     - Canonicalize via `EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(storedSignature, effectiveContextPath)`:
       - Trim input; reject null/empty strings or strings containing `"`, `'`, `<`, `>`, `\r`, or `\n`.
       - Accept `&amp;` query separators alongside `&` (so legacy HTML-escaped stored signature URLs normalize cleanly).
       - Replace `/imageRenderingServlet` with `/EFormSignatureViewForPdfGenerationServlet`.
       - Parse via `java.net.URI`; reject opaque URIs, schemes, hosts, raw authorities, or fragments.
       - Accept ONLY URI paths equal to `/EFormSignatureViewForPdfGenerationServlet` or `<effectiveContextPath>/EFormSignatureViewForPdfGenerationServlet` (**do NOT widen** to accept arbitrary foreign `/<segment>/imageRenderingServlet` paths such as `/oscar/imageRenderingServlet` on a `/carlos` deployment).
       - Extract the first `digitalSignatureId` query parameter whose value is ASCII digits only; return `null` if absent or non-numeric.
       - Always anchor the returned URL onto `<effectiveContextPath>/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=<digits>` (so under a non-root context path such as `/clinic`, bare `/imageRenderingServlet?source=signature_stored&digitalSignatureId=42` returns `/clinic/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42`, while on ROOT `""`/`"/"`, it returns `/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42`).
       - If `normalizePdfSignatureUrl` returns `null` → **fail closed** with `IllegalStateException`.
     - Replace `<div id="signatureDisplay"></div>` with `<div id="signatureDisplay"><img src="<SafeEncode.forHtmlAttribute(url)>" style="position:absolute;left:<left>px;top:<top>px;width:<width>px;height:<height>px;" /> </div>` — **MUST emit explicit `px` CSS coordinate units** so Standards Mode renders geometry accurately.
     - If `<div id="signatureDisplay"></div>` was not found (HTML unchanged), append `<div id="carlos-signature-unrendered" style="display:none"></div>` so post-layout completeness checks require clinician review rather than silently shipping an unsigned PDF.
5. **Step 5 — DOM-Scoped Legacy URL & Image Marker Rewrites (Preserving DOCTYPE & Quirks Mode):**
   - **Preserve DOCTYPE (NO Forced `<!DOCTYPE html>`):** Do **NOT** synthesize or inject `<!DOCTYPE html>` onto documents that omit a DOCTYPE. Historical OSCAR19 Quirks-Mode eForms depend on Quirks Mode for unitless CSS lengths, hashless hex colors, and box sizing.
   - Let `<imageServletBase>` be `<effectiveContextPath>/EFormImageViewForPdfGenerationServlet` (using the single resolved `effectiveContextPath`, never emitting `"//"`).
   - Rewrite `.do`-first legacy relative paths (`../eform/displayImage.do` before `../eform/displayImage`) to `<imageServletBase>`, rewrite `../share/` to `<effectiveContextPath>/share/`, and invoke `EFormAssetReferences.foldMarkerLeadingSlash(...)`.
   - Parse with JSoup (HTML syntax, XHTML escape mode, UTF-8, `prettyPrint(false)`) and apply **strictly context-scoped rewrites**:
     - **Inside HTML element resource attributes** (e.g., `src`, `href`, `style`, `background`, etc.): rewrite **BOTH** `${oscar_image_path}` and `$%7Boscar_image_path%7D` to `<imageServletBase>?imagefile=`, and rewrite legacy `/eform/displayImage.do` / `/eform/displayImage` (including `<effectiveContextPath>/eform/displayImage(.do)` and single-segment legacy context prefixes like `/oscar/eform/displayImage(.do)` without producing double-context paths like `/oscar/carlos/...`) to `<imageServletBase>`.
     - Percent-encode URL-hostile filename characters — **including `'+'`** alongside `"[]{}|\\^ ()"` — following `?imagefile=`: treat leading-trimmed `src`/`href` attribute values beginning with the image servlet prefix as whole-URL values; for embedded references such as CSS `style="background-image:url(...)"`, stop encoding at the matching closing quote (`'` or `"`), `&`, or `#` for quoted `url('...')` / `url("...")`, or at `'`, `"`, `)`, or whitespace for unquoted `url(...)`. Ensure URL encoding and query decoding handle literal `'+'` consistently (do NOT pre-replace `'+'` with `"%2B"` inconsistently before `URLDecoder.decode`).
     - **Inside `<script>` and `<style>` DataNodes:** rewrite **ONLY literal `${oscar_image_path}`** and `/eform/displayImage(.do)` references (required for dynamic provider stamps and CSS `url(...)`), and **NEVER rewrite `$%7Boscar_image_path%7D` inside `<script>` DataNodes** (corpus eForms contain `src.replace("$%7Boscar_image_path%7D","")`; rewriting that literal blanks the printed PDF).
     - **NEVER rewrite clinical text nodes, `<textarea>` contents, or `<input value>` clinical fields** in a way that injects image servlet references into render grants. Coordinate `eForm.setImagePath(effectiveContextPath)` cleanly so saved clinical text cannot widen asset render grants.
   - Hide print-suppressed blocks (`<div class="DoNotPrint" style="...">` → prepend `display:none;`).
   - Optional `stamps.js` pruning: if HTML references `stamps.js` (case-insensitive) and `DisplayImage2Action.getImageFile("stamps.js").isFile()` is `false`, remove `<script src>` elements targeting `stamps.js` (leaving HTML untouched if directory lookup throws).
6. **Step 6 — Passive Renderer View Profile & Interactive Script Stripping (AFTER Marker/URL Rewrites):**
   - Strip literal `${oscar_signature_code}`.
   - Remove interactive-only `<script src="...">` elements **after** `${oscar_image_path}` and legacy URL rewrites (and also handling any remaining leading `${oscar_image_path}`/`$%7Boscar_image_path%7D` prefix), extracting `imagefile=` **case-insensitively** (supporting both `&` and `&amp;`) or the final path segment (lowercased with `Locale.ROOT`), and stripping scripts matching: `editcontrol2.js`, `editcontrol.js`, `printcontrol.js`, `faxcontrol.js`, `imagecontrol.js`, `signaturecontrol.js`, `signaturecontrol.jsp`, `signaturecontrol.do`, `signaturecontrol`, `eform_floating_toolbar.js`, and `eform_floating_toolbar`. **MUST preserve `APCache.js`**.
   - Remove `insertEditControl()` calls from inline `<script>` elements while **preserving any trailing `;`** (so control-flow statements such as `if (cond) insertEditControl(); else init();` remain syntactically valid JavaScript).
   - Remove DOM elements matching `#edit-controllers, .edit-controllers, #eform_floating_toolbar`.
   - Inject a guarded stripped-editor JS shim immediately after `script[src*=APCache.js]` (or at the end of `<head>` if absent):
     - When `window.cache` is undefined, initialize via real `createCache({ defaultCacheResponseHandler: ..., cacheResponseErrorHandler: ... })` if `typeof createCache === 'function'`, else provide `{ addMapping, put, isEmpty: () => true, clear }` (**deliberately NO `get` stub** so missing data never fabricates blank fields).
     - Provide guarded (`window.fn = window.fn || ...`) no-op fallbacks for `Start`, `insertEditControl`, `parseTemplate`, `editControlContents` (`""`), `seteditControlContents`, `doHtml`, `printKey`, `checkKeyResponse` (`false`), `getMeasures`, `updateAttached`, `fetchAttached`, `consultantSearch`, `saveRTL`, `maximize`, `viewsource`, `usecss`, `collapseFooter`.
   - Check whether the saved-view profile is enabled by delegating to `CarlosProperties.getInstance().getBooleanProperty("eform_pdf_browser_saved_view_profile_enabled", "true")` (so `"true"`, `"yes"`, `"on"` are all honored consistently).
   - Insert runtime dependencies into `<head>` immediately after leading `<meta>` and `<title>` children:
     - When saved-view profile is enabled, prepend `jquery-ui-1.14.2.min.css`, `jquery-3.7.1.min.js`, `jquery-ui-1.14.2.min.js`, and `bootstrap.bundle.min.js` under `effectiveContextPath` (**MUST OMIT Bootstrap CSS** so legacy form typography and margins match the interactive screen).
     - Always insert `<script>window.__carlosEformPdfRender=true;</script>`, `<script src="<effectiveContextPath>/eform/eform-runtime-compat.js">`, and an inline `<script>` setting a no-op `window.signatureControl.initialize` AND a **guarded** `window.AddOtherFax = window.AddOtherFax || function(){return false;}` (never unconditionally clobbering an eForm's own `AddOtherFax` function).
   - Append missing hidden `<input type="hidden">` elements in `<body>` for `context` (`effectiveContextPath`), `demographicNo`, `fid`, `fdid`, and (when saved-view profile is enabled) `carlosEformRendererApCacheUrl` (`effectiveContextPath + "/EFormApCacheForPdfGenerationServlet"`), plus `#otherFaxInput` inside the first `<form>` (or `<body>` if no form exists). When checking whether a named field already exists, inspect actual form controls (`input[name=...]`, `select[name=...]`, `textarea[name=...]`) rather than skipping because a non-input element shares the same `id` or missing an existing `<select name=...>`.
7. **Step 7 — Legacy Measurement History Embedding:**
   - Peek the render grant for `renderToken`. Invoke `LegacyMeasurementHistory.embed(html, eForm, renderGrant != null && renderGrant.allowsMeasurementHistory())`. MUST NOT add measurement AP keys to the render grant.
8. **Step 8 — Render Grant Population (Assets, Signature Stamps, APCache Keys):**
   - Extract referenced asset filenames strictly from parsed DOM resource attributes and `<script>`/`<style>` DataNodes referencing `/EFormImageViewForPdfGenerationServlet?` (accepting with or without a leading `/`, decoding `imagefile` with consistent `+` handling, validating via `PathValidationUtils.validatePathComponent`; malformed names skipped silently).
   - **Runtime provider signature stamp synthesis (`consult_sig_<digits>.png`):**
     - Trigger ONLY when the HTML references `"consult_sig_"` and no already-referenced asset filename starts with `"consult_sig_"` (preventing overriding another provider's literal stamp in an RTL letter).
     - Resolve the provider number from stored `EFormValue` `"current_user_id"`, falling back to `eForm.getProviderNo()`, requiring non-blank ASCII digits only.
     - Verify stamp existence via `DisplayImage2Action.getImageFile(fileName)` requiring `isFile() && length() > 0`. **Fail CLOSED on `SecurityException` or path-validation exceptions** (never authorize an asset on validation failure).
     - Authorize existing stamps; if expected stamps are absent, remove `#StampSignature` elements and append `<div id="carlos-provider-stamp-missing" style="display:none"></div>`.
   - Call `EFormRenderTokenService.getInstance().authorizeAssets(renderToken, ...)`.
   - **APCache key extraction (`EFormRenderPdfHtmlComposer.referencedApCacheKeys(String)`):**
     - Implement with **linear-time $O(N)$ bounded scanning** (no unbounded backtracking regexes).
     - Match **multi-argument** `.lookup('<key>' ...)` / `.lookup("<key>" ...)` calls (accepting `,` or `)` after the first key argument, requiring matched quote pairs) AND case-insensitive `values: ['<k1>', ...]` arrays (bounded per-block scan, matched quote pairs, keys of 1–128 characters from `[A-Za-z0-9_$.-]`, capped at 128 keys total).
   - **Clinic script APCache scanning:** Scan referenced `<script src=".../EFormImageViewForPdfGenerationServlet?...">` files (excluding `APCache.js`) ONLY when the validated filename has a `.js` extension and resolves to a regular, non-symlink file. **Deduplicate** scanned filenames and enforce strict caps on single-file size (`<= 1_048_576` bytes), total files scanned, and cumulative bytes read before extracting keys via `referencedApCacheKeys`.
   - Call `EFormRenderTokenService.getInstance().authorizeApKeys(renderToken, ...)`.
9. **Step 9 — Finalization:**
   - Call `eForm.setFormHtml(html); eForm.setNowDateTime(); return eForm.getFormHtml();`.

---

## Security & Privacy

- **Zero PHI & Zero Capability Leakage in Logs:** Never log render tokens, capability cookies, stored eForm field values, patient names, or signature IDs. Always redact URLs and stack traces via `RenderLogRedaction.redactUrls`, `RenderLogRedaction.stackSummary`, or `LogSafe.exceptionTrace` — never pass raw throwables or unsanitized exception messages to loggers on token-bearing routes.
- **IP-Literal Loopback + Anti-Proxy Defense:** All three servlet routes verify `remoteAddr` via IP-literal loopback parsing (no DNS) first AND reject reverse-proxy forwarding headers (`X-Forwarded-For`, `Forwarded`, `X-Real-IP`, `X-Forwarded-Host`, `X-Forwarded-Proto`) across BOTH render-cookie and session branches.
- **No Session Creation on Render Routes:** Never call `request.getSession()` or `request.getSession(true)` on loopback render routes.
- **Strict 401-Before-400 & Path Traversal Safety:** `/EFormImageViewForPdfGenerationServlet` enforces loopback (`403`) → auth presence (`401`) → `fileName = PathValidationUtils.validatePathComponent(...)` (`400`) → resource authz (`403`), retains a direct file-open sink for Semgrep & Sonar `S2083` policy verification, sets `X-Content-Type-Options: nosniff`, and applies `Content-Security-Policy: sandbox` on HTML/SVG assets.
- **Defense-in-Depth CSP & RTL Hardening:** Both render-page CSP policies enforce `frame-src 'none'; child-src 'none'; worker-src 'none'` without reflecting untrusted `Host` headers; Rich Text Letter hardening strips C0 controls, dangerous URL schemes across `href`/`src`/`action`/`formaction`/`xlink:href`/`poster`/`data`, and active containers (`<iframe srcdoc>`, `<meta http-equiv="refresh">`, `<base>`, `<object>`, `<embed>`, SVG `<animate>`/`<set>`).
- **Linear-Time Scanning & Bounded Resource Reads:** Signature geometry extraction and APCache key extraction run in linear $O(N)$ time (zero ReDoS); clinic script scanning reads only deduplicated regular non-symlink `.js` files under bounded file/byte caps.
- **Fail-Closed Signed Document Integrity & Cross-Patient Isolation:** Invalid signature geometry or URLs fail closed (`IllegalStateException`); missing placeholders emit `<div id="carlos-signature-unrendered" style="display:none"></div>`; zero-byte assets or signatures return HTTP `404`; `/EFormSignatureViewForPdfGenerationServlet` enforces form-value reference pre-filtering, `ModuleType.E_FORM`, and `demographicId` equality before streaming magic-byte-typed bytes with `nosniff`/`no-store`/`no-referrer`.

---

## Acceptance Criteria

1. All 4 components are cleanly implemented under `GPL-2.0-or-later` using Java 25 and CARLOS MVC conventions, with fresh CARLOS MVC class names for the two Tier C servlets mapped to `/EFormImageViewForPdfGenerationServlet` and `/EFormSignatureViewForPdfGenerationServlet` in `web.xml`, and with strictly minimal Tier B ABI (`EFormBrowserRenderPageServlet.RENDER_TOKEN_PARAM`/`doGet` and `EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl`/`referencedApCacheKeys` only).
2. Non-loopback requests to all three routes return HTTP `403`; IP-literal loopback (`127.0.0.1`, `::1`, `0:0:0:0:0:0:0:1`, `::ffff:127.0.0.1`) is accepted without DNS lookups.
3. `/EFormImageViewForPdfGenerationServlet` enforces the exact check order `403` loopback → `401` auth presence (non-forwarded session or render cookie) → `400` `PathValidationUtils.validatePathComponent` → `403` resource authorization (`_eform` READ or `_prevention` READ for `vaccine-brands.json`; `grant.allowsAsset` in cookie mode), and returns HTTP `404` on zero-byte files.
4. `/EFormViewForPdfGenerationServlet` validates `fdid` before bootstrap exchange, enforces `isAllowedAccessToPatientRecord`, `_eform.<roleType>`, and anti-proxy checks on the session branch, emits `frame-src 'none'; child-src 'none'; worker-src 'none'` without untrusted `Host` reflection in `connect-src`, and handles ROOT (`""`/`"/"`) cleanly.
5. `/EFormSignatureViewForPdfGenerationServlet` detects PNG/JPEG/GIF magic bytes, emits `nosniff`, `Cache-Control: no-store`, and `Referrer-Policy: no-referrer`, rejects null/zero-byte signatures with HTTP `404`, and enforces form-reference + `ModuleType.E_FORM` + patient binding.
6. The HTML composition pipeline preserves Quirks Mode vs Standards Mode DOCTYPEs, uses a single `effectiveContextPath`, rewrites both `${oscar_image_path}` and `$%7Boscar_image_path%7D` in DOM attributes while rewriting ONLY literal `${oscar_image_path}` + `/eform/displayImage(.do)` inside `<script>`/`<style>` DataNodes, handles `'+'` consistently, runs linear-time $O(N)$ scanning, strips interactive scripts after rewrites, emits explicit `px` signature coordinates anchored onto `effectiveContextPath` without widening foreign contexts, hardens RTL letters against C0/URL/active-container attacks, and preserves `current_user_id` → `eForm.getProviderNo()` stamp resolution with fail-closed validation.
7. All new JUnit 5 tests follow strict BDD method naming (`should<Action>_<preposition><Condition>`), `Batch4aCharacterizationTest` and fresh Role B unit suites pass offline (`mvn -o test`), Checkstyle/SpotBugs/Semgrep/PMD pass, and Playwright eForm PDF suites pass in Phase C.
