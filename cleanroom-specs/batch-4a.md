# Clean-Room Specification — Track 1 Batch 4a: eForm Browser PDF Pipeline

## Scope & Purpose

This specification defines the observable external contracts, behavioral requirements, security invariants, and acceptance criteria for **Track 1 Batch 4a** of CARLOS EMR (`release/2026.08`): the loopback browser-based eForm PDF rendering pipeline.

Batch 4a comprises four cohesive components that prepare and serve a saved eForm and its referenced assets/signatures to the headless browser PDF renderer (`EFormBrowserPdfService`) over loopback:

1. **Browser Render Page Servlet (`io.github.carlos_emr.carlos.eform.util.EFormBrowserRenderPageServlet`)** — **Tier B** servlet mapped in `web.xml` to Tier A `<url-pattern>/EFormViewForPdfGenerationServlet</url-pattern>`. Owns HTTP loopback enforcement, render-token redemption or `_eform` session authorization, per-render Content-Security-Policy (CSP), static resource authorization, and HTML response delivery.
2. **eForm PDF Image Asset Servlet** — **Tier C** (must be implemented under a fresh, role-named CARLOS MVC class name in `io.github.carlos_emr.carlos.eform.util` or `io.github.carlos_emr.carlos.eform.web`), mapped in `web.xml` to Tier A `<url-pattern>/EFormImageViewForPdfGenerationServlet</url-pattern>`. Streams shared eForm template assets (images, scripts, stylesheets, HTML/RTL templates, and `vaccine-brands.json`) over loopback to authorized browser-render or authenticated session callers.
3. **eForm PDF Signature Image Servlet** — **Tier C** (must be implemented under a fresh, role-named CARLOS MVC class name), mapped in `web.xml` to Tier A `<url-pattern>/EFormSignatureViewForPdfGenerationServlet</url-pattern>`. Streams PHI-bearing stored digital signature images exclusively over loopback under a live render capability cookie bound to the specific eForm and patient.
4. **eForm PDF HTML Composer (`io.github.carlos_emr.carlos.eform.util.EFormRenderPdfHtmlComposer`)** — **Tier B** static facade whose internal composition, sanitization, URL rewriting, signature splicing, and render-grant scanning MUST be decomposed into focused, clean CARLOS MVC collaborators/services while preserving the required public and package-private entry points.

---

## External Contracts

### Tier A External HTTP Routes (`web.xml`)

| External URL Pattern | HTTP Method | Component | Auth Regime |
|---|---|---|---|
| `/EFormViewForPdfGenerationServlet` | `GET` | `EFormBrowserRenderPageServlet` | Loopback + (render bootstrap token when `browserRender=true`, else authenticated `_eform` READ session) |
| `/EFormImageViewForPdfGenerationServlet` | `GET` | Fresh Tier C Image Asset Servlet | Loopback + (authenticated `_eform` READ session [or `_prevention` READ for `vaccine-brands.json`], OR live render capability cookie with asset grant) |
| `/EFormSignatureViewForPdfGenerationServlet` | `GET` | Fresh Tier C Signature Servlet | Loopback + live render capability cookie ONLY (no session fallback) |

### Tier B Preserved Java API Contracts

1. **`io.github.carlos_emr.carlos.eform.util.EFormBrowserRenderPageServlet`** (`public final class ... extends jakarta.servlet.http.HttpServlet`):
   - Package-private constant: `static final String RENDER_TOKEN_PARAM = "renderToken";` (consumed by `EFormBrowserPdfService`).
   - `public final void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException`
2. **`io.github.carlos_emr.carlos.eform.util.EFormRenderPdfHtmlComposer`** (`public final class`, private constructor):
   - `public static String buildPdfHtmlForFdid(int formDataId, String contextPath, EFormRenderTokenService.RenderToken renderToken)`
   - `public static String normalizePdfSignatureUrl(String rawUrl, String contextPath)`
   - Package-private: `static Set<String> referencedApCacheKeys(String html)` (consumed by `EFormRendererRequestAuthorization` when scanning static JS files for APCache keys).

### Collaborator Contracts (Existing Non-Target CARLOS Services)

- **`EFormRenderTokenService`**: `getInstance()`, `RenderToken.fromRequestValue(String)`, `peek(RenderToken)`, `authorizeAssets(RenderToken, Collection<String>)`, `authorizeApKeys(RenderToken, Collection<String>)`.
- **`EFormRendererRequestAuthorization`**: `exchangeBootstrap(HttpServletRequest, RenderToken)`, `setRendererCookie(HttpServletRequest, HttpServletResponse, RenderSession)`, `grantFromCookie(HttpServletRequest)`, `isLoopback(String)`, `authorizeReferencedStaticResources(RenderGrant, String, String, ServletContext)`.
- **`EFormAssetContentType`**: `forFilename(String)` returning `Optional<String>` MIME allowlist shared with `DisplayImage2Action`.
- **`EFormAssetReferences`**: `foldMarkerLeadingSlash(String)`.
- **`DisplayImage2Action`**: `getImageFile(String)` returning a directory-confined `File` inside the eForm image directory.
- **`LegacyMeasurementHistory`**: `embed(String html, EForm eForm, boolean authorized)`.
- **`EForm` / `EFormDataDao` / `EFormValueDao` / `DigitalSignatureManager` / `SecurityInfoManager` / `PathValidationUtils` / `HtmlResponse` / `RequestNegotiation` / `RenderLogRedaction` / `LogSafe` / `SafeEncode` / `CarlosProperties`**.
- **Response-filter skip attribute**: `io.github.carlos_emr.carlos.web.eform.EformViewForPdfGenerationServlet.SKIP_HTML_INJECTION_ATTRIBUTE` (set to `Boolean.TRUE` when `browserRender=true`).
- **DOM diagnostic markers consumed by `EFormBrowserPdfService`**:
  - `<div id="carlos-signature-unrendered" style="display:none"></div>`
  - `<div id="carlos-provider-stamp-missing" style="display:none"></div>`
  - `<body data-carlos-page-margin="<margin>" style='width:640px;'>`
  - `window.__carlosEformPdfRender=true;`
  - Hidden `<input>` elements: `context`, `demographicNo`, `fid`, `fdid`, `#otherFaxInput`, and `carlosEformRendererApCacheUrl`.

---

## Behavioral Requirements

### 1. Browser Render Page Servlet (`/EFormViewForPdfGenerationServlet`)

1. **Loopback Enforcement:** Check `request.getRemoteAddr()` first. Accept ONLY `"127.0.0.1"`, `"0:0:0:0:0:0:0:1"`, or `"::1"`. Any other address MUST receive HTTP `403`.
2. **Browser-Render Flag & HTML Injection Bypass:** Parse `browserRender = "true".equals(request.getParameter("browserRender"))`. When `true`, set request attribute `SKIP_HTML_INJECTION_ATTRIBUTE = Boolean.TRUE` so downstream filters (such as `LogoutBroadcastFilter`) do not alter the captured eForm DOM.
3. **`fdid` Validation:** Require parameter `fdid`.
   - Missing or whitespace-only → HTTP `400` (`"Missing required parameter: fdid"`).
   - Not parseable as a 32-bit `Integer` → HTTP `400` (`"Invalid parameter: fdid must be a valid number"`).
4. **Authorization:**
   - **When `browserRender == true`:**
     - Wrap `request.getParameter(RENDER_TOKEN_PARAM)` using `RenderToken.fromRequestValue(...)`.
     - Redeem bootstrap token via `EFormRendererRequestAuthorization.exchangeBootstrap(request, renderToken)` (which fails closed on reverse-proxy forwarding headers) and retrieve the grant via `EFormRenderTokenService.getInstance().peek(renderToken)`.
     - If `renderSession == null`, `browserGrant == null`, or `browserGrant.fdid() != formDataId`, return HTTP `403` (`"Saved eForm PDF rendering requires a valid render token"`).
     - Issue the renderer capability cookie via `EFormRendererRequestAuthorization.setRendererCookie(request, response, renderSession)`.
   - **When `browserRender == false` (session path):**
     - Read existing session ONLY (`request.getSession(false)` — never create a session).
     - Require non-null `LoggedInInfo` with non-null `loggedInProvider` and `loggedInSecurity`.
     - Load `EFormData` via `EFormDataDao.find(formDataId)`; if absent, refuse with HTTP `403`.
     - Check `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, demographicId)` where `demographicId` is `null` if `eFormData.getDemographicId() == null` else `String.valueOf(...)`. Denial → HTTP `403` (`"Saved eForm PDF rendering requires an authenticated _eform session"`).
     - If request parameter `providerId` is present and non-blank, verify its trimmed value equals `loggedInInfo.getLoggedInProviderNo()`; mismatch → HTTP `403` (`"Renderer request requires a matching provider session"`).
5. **Security & CSP Headers:** Before writing HTML, set:
   - `X-Content-Type-Options: nosniff`
   - `Cache-Control: no-store`
   - `Pragma: no-cache`
   - `Referrer-Policy: no-referrer`
   - `Content-Security-Policy`:
     - Non-browser (`browserRender == false`):
       `default-src 'self'; script-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; style-src 'self' 'unsafe-inline'; img-src 'self' data:`
     - Browser-render (`browserRender == true`):
       `default-src 'self' data:; script-src 'self' 'unsafe-inline' 'unsafe-eval'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src <connectSource>`
       where `<connectSource>` is constructed strictly when `request != null` and `EFormRendererRequestAuthorization.isLoopback(request.getServerName())` is true, as the ASCII serialization of `new URI(request.getScheme(), null, request.getServerName(), request.getServerPort(), request.getContextPath() + "/EFormApCacheForPdfGenerationServlet", null, null)`. Whenever `request` is null, `serverName` is not loopback, or `URI` construction throws `URISyntaxException`, `<connectSource>` MUST fail closed to `'none'`.
6. **Composition & Static Granting:**
   - Call `EFormRenderPdfHtmlComposer.buildPdfHtmlForFdid(formDataId, request.getContextPath(), renderToken)`.
   - When `browserGrant != null`, call `EFormRendererRequestAuthorization.authorizeReferencedStaticResources(browserGrant, html, request.getContextPath(), getServletConfig() == null ? null : getServletContext())`.
   - Write response via `HtmlResponse.of(HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET, html).writeTo(response)`.
7. **Error Handling:**
   - Catch `IOException` locally (client disconnect), log at debug with `RenderLogRedaction.redactUrls`, and do not rethrow.
   - Catch any other `Exception`, log class name + `RenderLogRedaction.redactUrls` + `RenderLogRedaction.stackSummary(e)` (never attach the raw throwable), and if `!response.isCommitted()`, send HTTP `500` with fixed message `"An internal error occurred. Please try again or contact your system administrator."`.

### 2. eForm PDF Image Asset Servlet (`/EFormImageViewForPdfGenerationServlet`)

1. **Loopback Gate:** Reject non-loopback `remoteAddr` (anything other than `"127.0.0.1"`, `"0:0:0:0:0:0:0:1"`, `"::1"`) with HTTP `403` immediately.
2. **Filename Validation:** Validate parameter `imagefile` via `PathValidationUtils.validatePathComponent(fileName, "imagefile")`. Catch `FileValidationException` and respond with HTTP `400` (client error — NEVER HTTP `403`).
3. **Dual Authorization (No Session Allocation):** Inspect `request.getSession(false)`.
   - **Authenticated Session (`LoggedInInfo != null`):**
     - Require `_eform` READ privilege via `SecurityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)`.
     - Exception for `"vaccine-brands.json"` ONLY: accept EITHER `_eform` READ OR `_prevention` READ.
     - Lack of required privilege → HTTP `403`.
   - **Sessionless Render Browser (`LoggedInInfo == null`):**
     - Obtain render grant via `EFormRendererRequestAuthorization.grantFromCookie(request)`.
     - Missing/expired/forwarded grant → HTTP `401`.
     - Grant present but `!grant.allowsAsset(fileName)` → HTTP `403`.
4. **Existence & Zero-Byte Invariant (CRITICAL):**
   - Resolve `File` via `DisplayImage2Action.getImageFile(fileName)`.
   - If `!file.exists() || !file.isFile() || file.length() == 0`, MUST respond with HTTP `404` and zero streamed payload bytes. A zero-byte asset MUST NEVER return HTTP `200`.
5. **Content-Type & Security Headers:**
   - Resolve MIME type via `EFormAssetContentType.forFilename(file.getName())`. Unsupported extension → HTTP `400`.
   - Always set `X-Content-Type-Options: nosniff`.
   - If `RequestNegotiation.isHtmlContentType(contentType)` or `"image/svg+xml".equalsIgnoreCase(contentType)`, MUST set `Content-Security-Policy: sandbox`.
   - Set `Content-Type` to the allowlisted MIME type.
   - Set `Content-disposition: inline; filename="<sanitized>"`, removing ASCII/C1 control characters (`[\u0000-\u001F\u007F-\u009F]`), `"`, `;`, and `'`, defaulting to `"image"` if blank after sanitization.
6. **Streaming & Exception Handling:**
   - Stream file bytes to `response.getOutputStream()` using try-with-resources.
   - Rethrow `ServletException` and `IOException`.
   - Map `IllegalArgumentException` → HTTP `400`, `SecurityException` → HTTP `403`, other `Exception` → HTTP `500` (fixed generic message), logging only `LogSafe.exceptionTrace(e)` and guarding `response.isCommitted()`.

### 3. eForm PDF Signature Image Servlet (`/EFormSignatureViewForPdfGenerationServlet`)

1. **Loopback Gate:** Reject non-loopback `remoteAddr` (anything other than `"127.0.0.1"`, `"0:0:0:0:0:0:0:1"`, `"::1"`) with HTTP `403`.
2. **Render-Grant-Only Authorization:**
   - Retrieve grant via `EFormRendererRequestAuthorization.grantFromCookie(request)`.
   - No authenticated `HttpSession` fallback is permitted on this route.
   - Absent, invalid, or forwarded grant → HTTP `401`.
3. **Parameter Validation:**
   - Read `digitalSignatureId`. Must be non-null, match `^\d+$`, and parse via `Integer.parseInt` without overflow; otherwise respond HTTP `400` (`"Invalid digitalSignatureId"`).
4. **Form Reference Pre-Filter:**
   - Query `EFormValueDao.findByFormDataId(grant.fdid())`. A `null` return MUST fail closed (not referenced → HTTP `403`).
   - For each stored `EFormValue` with non-null `varValue`:
     - If `"Letter".equals(value.getVarName())`, apply the single-pass `saveRTL()` entity reversal before matching (`&#39;`→`'`, `&gt;`→`>`, `&lt;`→`<`, `&quot;`→`"`, and `&amp;`→`&` last).
     - Search for `(?:\\?|&(?:amp;)?)digitalSignatureId=(\\d+)`. Note that malformed `?amp;digitalSignatureId=...` MUST NOT match.
   - If no stored value references the exact numeric string `digitalSignatureId`, respond HTTP `403`.
5. **Authoritative Module & Patient Binding:**
   - Load `EFormData renderEform = EFormDataDao.findByFormDataId(grant.fdid())`. If null → HTTP `403`.
   - Load `DigitalSignature metadata = DigitalSignatureManager.getDigitalSignatureMetadata(digitalSignatureId)`. If null → HTTP `404`.
   - Verify `metadata.getModuleType() == ModuleType.E_FORM` AND `renderEform.getDemographicId() != null` AND `renderEform.getDemographicId().equals(metadata.getDemographicId())`. Any failure → HTTP `403`.
6. **Image Retrieval & Zero-Byte Invariant (CRITICAL):**
   - Load `DigitalSignature digitalSignature = DigitalSignatureManager.getDigitalSignature(digitalSignatureId)`.
   - If `digitalSignature == null` → HTTP `404` (`"Signature not found"`).
   - Retrieve `byte[] image = digitalSignature.getSignatureImage()`.
   - If `image == null || image.length == 0` → MUST respond HTTP `404` (`"Signature image data is missing"`). NEVER return HTTP `200` for an empty or null signature blob.
7. **Binary Streaming & Redacted Errors:**
   - Set `Content-Type: image/jpeg` and `Content-Length: image.length`, write and flush bytes to `response.getOutputStream()`.
   - Rethrow `IOException`; catch any other `Exception`, log class name + `RenderLogRedaction.redactUrls` + `RenderLogRedaction.stackSummary(e)` (never raw throwable or signature ID), and send HTTP `500` if `!response.isCommitted()`.

### 4. eForm PDF HTML Composer (`EFormRenderPdfHtmlComposer`)

`buildPdfHtmlForFdid(int formDataId, String contextPath, RenderToken renderToken)` loads `new EForm(String.valueOf(formDataId))`, fetches `EFormValueDao.findByFormDataId(formDataId)` (coalescing null to empty list), reads `CarlosProperties` `"project_home"` (default `""`), and executes the following **load-bearing ordered pipeline** (catching `IllegalStateException`, logging `"EFORM_PDF_COMPOSITION_FAILED"`, and rethrowing):

1. **Step 1 — Rich Text Letter Whole-Document Replacement:**
   - Locate the first `EFormValue` with `varName == "Letter"`.
   - Reverse `saveRTL()` HTML entities in exact order so `&amp;` decodes LAST: `&#39;` → `'`, `&gt;` → `>`, `&lt;` → `<`, `&quot;` → `"`, `&amp;` → `&` (so literal `&amp;lt;` survives as `&lt;`).
   - Harden the decoded fragment via JSoup body-fragment parsing (HTML syntax, XHTML escape mode, UTF-8, `prettyPrint(false)`):
     - Remove any attribute whose name matches ASCII-only case-insensitive `on.*` (`Pattern.CASE_INSENSITIVE` without `UNICODE_CASE`).
     - Remove any `href`, `src`, or `action` attribute (ASCII case-insensitive) whose value, after stripping whitespace and NUL (`[\s\u0000]`), begins with ASCII case-insensitive `javascript:`.
     - **MUST preserve `<script>` elements** so inline signature initialization geometry and clinic image fixup scripts survive.
   - Replace `/imageRenderingServlet` with `/EFormSignatureViewForPdfGenerationServlet`.
   - Wrap the hardened body in a complete HTML document:
     - `<meta http-equiv="Content-Type" content="text/html; charset=UTF-8">`
     - `<style type="text/css" media="print">* { color: #000000; }.DoNotPrint { display: none; }@page { margin: <margin>; }</style>`
     - `<body data-carlos-page-margin="<margin>" style='width:640px;'>...</body>`
     - `<margin>` is read from property `eform_rtl_letter_page_margin`, defaulting to `"2cm"`. Validated strictly against 1 to 4 space-separated CSS lengths (`0` or `\d{1,3}(\.\d{1,3})?(cm|mm|in|pt|pc|px|em|rem|%)`); any invalid override falls back to `"2cm"`.
2. **Step 2 — Stored HTML Presence Check:**
   - If `eForm.getFormHtml() == null`, throw `IllegalStateException`.
3. **Step 3 — Saved-View Context & Normalization (Strictly AFTER Letter Replacement):**
   - Invoke `eForm.setContextPath(contextPath)`, `eForm.enableRenderNormalization()`, and `eForm.setFdid(eForm.getFdid())`.
4. **Step 4 — Signature Image Splicing:**
   - For each `EFormValue` with `varName == "signatureValue"`:
     - Skip null or blank values (unsigned form).
     - For any non-blank value, locate `signatureControl.initialize({ eform:true, height:<h>, width:<w>, top:<t>, left:<l> })` (allowing flexible whitespace and digit-only geometry values). If missing → **fail closed** with `IllegalStateException`.
     - Canonicalize via `normalizePdfSignatureUrl(storedSignature, contextPath)`:
       - Trim and replace `/imageRenderingServlet` with `/EFormSignatureViewForPdfGenerationServlet`.
       - Reject empty strings or strings containing `"`, `'`, `<`, `>`, `\r`, or `\n`.
       - Parse with `java.net.URI`; reject opaque URIs, schemes, hosts, raw authorities, or fragments.
       - Require URI path to equal either `/EFormSignatureViewForPdfGenerationServlet` or `<normalizedContextPath>/EFormSignatureViewForPdfGenerationServlet` (where blank or `"/"` context path normalizes to `""`, and trailing `"/"` is stripped).
       - Extract the first `digitalSignatureId` query parameter whose value matches `^\d+$`; reject if absent or non-numeric.
       - Return `<matchedPath>?digitalSignatureId=<digits>`.
       - If `normalizePdfSignatureUrl` returns `null` → **fail closed** with `IllegalStateException`.
     - Replace `<div id="signatureDisplay"></div>` with `<div id="signatureDisplay"><img src="<SafeEncode.forHtmlAttribute(url)>" style="position:absolute;left:<left>;top:<top>;width:<width>;height:<height>;" /> </div>`.
     - If the placeholder `<div id="signatureDisplay"></div>` was not found (HTML unchanged), append `<div id="carlos-signature-unrendered" style="display:none"></div>` so post-layout completeness checks require clinician approval rather than silently shipping an unsigned PDF.
5. **Step 5 — Passive Renderer View Profile:**
   - Strip literal `${oscar_signature_code}`.
   - Parse with JSoup (HTML syntax, XHTML escape mode, UTF-8, `prettyPrint(false)`).
   - Remove interactive-only `<script src="...">` elements whose resolved filename (`imagefile=` param if present, else last path segment stripped of query/fragment/path-params, lowercased with `Locale.ROOT`) is in `{editcontrol2.js, editcontrol.js, printcontrol.js, faxcontrol.js, imagecontrol.js, signaturecontrol.js, signaturecontrol.jsp, signaturecontrol, eform_floating_toolbar.js, eform_floating_toolbar}`. **MUST preserve `APCache.js`**.
   - Remove literal `insertEditControl()` calls from inline `<script>` elements without discarding surrounding clinic logic.
   - Remove DOM elements matching `#edit-controllers, .edit-controllers, #eform_floating_toolbar`.
   - Inject a guarded stripped-editor JS shim immediately after `script[src*=APCache.js]` (or at end of `<head>` if no `APCache.js` script exists):
     - If `window.cache` is undefined: construct real `createCache({ defaultCacheResponseHandler: ..., cacheResponseErrorHandler: ... })` when `typeof createCache === 'function'`, else provide `{ addMapping, put, isEmpty: () => true, clear }` (**deliberately NO `get` stub** so missing data never fabricates blank fields silently).
     - Provide guarded (`w.fn = w.fn || ...`) no-op fallbacks for `Start`, `insertEditControl`, `parseTemplate`, `editControlContents` (`""`), `seteditControlContents`, `doHtml`, `printKey`, `checkKeyResponse` (`false`), `getMeasures`, `updateAttached`, `fetchAttached`, `consultantSearch`, `saveRTL`, `maximize`, `viewsource`, `usecss`, `collapseFooter`.
   - Insert runtime dependencies into `<head>` immediately after leading `<meta>` and `<title>` children:
     - When `eform_pdf_browser_saved_view_profile_enabled` is unset or `"true"`, prepend `jquery-ui-1.14.2.min.css`, `jquery-3.7.1.min.js`, `jquery-ui-1.14.2.min.js`, and `bootstrap.bundle.min.js` under `contextPath` (**MUST OMIT Bootstrap CSS** so legacy form typography/margins match the interactive screen).
     - Always insert inline `<script>window.__carlosEformPdfRender=true;</script>`, `<script src="<ctx>/eform/eform-runtime-compat.js">`, and inline `<script>` setting `window.signatureControl.initialize` no-op and `window.AddOtherFax` no-op (`return false`).
   - Append missing hidden `<input>` elements (`type="hidden"`, `name`, `id`, `value`) in `<body>` for `context`, `demographicNo`, `fid`, `fdid`, and (when saved-view profile is enabled) `carlosEformRendererApCacheUrl` = `contextPath + "/EFormApCacheForPdfGenerationServlet"`. Ensure `#otherFaxInput` hidden input exists (inside first `<form>` if present, else `<body>`).
6. **Step 6 — `.do`-First Legacy URL & Image Marker Rewrites:**
   - Compute `imageViewServletBase(projectHome, contextPath)`: prefer normalized `contextPath`; fall back to `"/" + stripSlashes(projectHome.trim())` ONLY when `contextPath` is empty; NEVER emit a leading `"//"` protocol-relative URL; append `"/EFormImageViewForPdfGenerationServlet"`.
   - Replace `"../eform/displayImage.do"` BEFORE `"../eform/displayImage"` with `imageViewServletBase`.
   - Replace `"../share/"` with `contextPath + "/share/"`.
   - Invoke `EFormAssetReferences.foldMarkerLeadingSlash(html)`.
   - Replace `${oscar_image_path}` and `$%7Boscar_image_path%7D` **ONLY inside HTML element attribute values** (never inside `<script>` bodies!). When neither marker is present, skip JSoup parsing. When present, ensure `<!DOCTYPE html>` if absent, replace markers with `imageViewServletBase + "?imagefile="`, and percent-encode URL-hostile filename characters `"[]{}|\\^ ()"` in each filename following the prefix (for whole-value attributes like `src`, spaces and `)` are encoded; for embedded references like CSS `style="background-image:url(...)"`, stop encoding at `'`, `)`, or whitespace so CSS syntax is preserved).
   - Hide print-suppressed blocks: replace `<div class="DoNotPrint" style="` with `<div class="DoNotPrint" style="display:none;`.
   - Apply `eForm.setFormHtml(html); eForm.setImagePath(contextPath); html = eForm.getFormHtml();`.
   - Replace `contextPath + "/eform/displayImage.do"` BEFORE `contextPath + "/eform/displayImage"`, and `"/eform/displayImage.do"` BEFORE `"/eform/displayImage"`, with `contextPath + "/EFormImageViewForPdfGenerationServlet"`.
   - Optional `stamps.js` pruning: if HTML contains `"stamps.js"` (case-insensitive) and `DisplayImage2Action.getImageFile("stamps.js").isFile()` is `false`, remove `<script src>` elements targeting `stamps.js`. If checking the directory throws an exception, leave HTML untouched.
7. **Step 7 — Legacy Measurement History Embedding:**
   - Peek `renderGrant` for `renderToken`. Call `LegacyMeasurementHistory.embed(html, eForm, renderGrant != null && renderGrant.allowsMeasurementHistory())`. MUST NOT add measurement AP keys to the render grant.
8. **Step 8 — Render Grant Population (Assets, Signature Stamps, APCache Keys):**
   - Extract referenced asset filenames from `/EFormImageViewForPdfGenerationServlet?` URLs (`imagefile` param, URL-decoded, validated with `PathValidationUtils.validatePathComponent`; malformed names skipped silently).
   - **Runtime signature stamp synthesis (`consult_sig_<digits>.png`):**
     - Trigger ONLY when HTML contains `"consult_sig_"` AND no filename in `referencedImageFiles(html)` already starts with `"consult_sig_"` (prevents overriding another provider's literal stamp in an RTL letter).
     - Resolve provider number from stored `EFormValue` `"current_user_id"`, falling back to `eForm.getProviderNo()`. Require non-blank ASCII digits only.
     - Verify existence via `DisplayImage2Action.getImageFile(fileName)` requiring `isFile() && length() > 0` (fail-open to present on lookup exception).
     - Add existing stamps to `authorizedAssets`. If stamps were expected (`!stampFiles.isEmpty()`) and none exist (`presentStamps.isEmpty()`), remove `#StampSignature` elements and append `<div id="carlos-provider-stamp-missing" style="display:none"></div>`.
   - Call `EFormRenderTokenService.getInstance().authorizeAssets(renderToken, authorizedAssets)`.
   - Extract `referencedApCacheKeys(html)` matching `.lookup('<key>')` / `.lookup("<key>")` and `values: ['<k1>', ...]` (keys matching `[A-Za-z0-9_$.-]{1,128}`, capped at 128 keys).
   - Also scan clinic `<script src=".../EFormImageViewForPdfGenerationServlet?...">` files (excluding `APCache.js`, filename matching `[A-Za-z0-9_.-]{1,255}`, file size `<= 1_048_576` bytes [1 MiB]) via `referencedApCacheKeys`.
   - Call `EFormRenderTokenService.getInstance().authorizeApKeys(renderToken, apKeys)`.
9. **Step 9 — Finalization:**
   - Call `eForm.setFormHtml(html); eForm.setNowDateTime(); return eForm.getFormHtml();`.

---

## Security & Privacy

- **Zero PHI & Zero Capability Leakage in Logs:** Never log render tokens, capability cookies, stored eForm field values, patient names, or signature IDs. Always redact URLs and stack traces via `RenderLogRedaction.redactUrls`, `RenderLogRedaction.stackSummary`, or `LogSafe.exceptionTrace` — never pass raw throwables to `logger.error` on token-bearing routes.
- **Loopback + Anti-Proxy Defense:** All three servlet routes verify `remoteAddr` is loopback first AND rely on `EFormRendererRequestAuthorization` (which rejects `X-Forwarded-For`, `Forwarded`, `X-Real-IP`, `X-Forwarded-Host`, `X-Forwarded-Proto`) so reverse-proxied requests cannot redeem bootstrap tokens or capability cookies.
- **No Session Creation on Render Routes:** Never call `request.getSession()` or `request.getSession(true)` on loopback render routes.
- **Path Traversal & MIME Safety:** Every asset filename is validated as a single path component via `PathValidationUtils.validatePathComponent` and confined via `DisplayImage2Action.getImageFile`; every asset response carries `X-Content-Type-Options: nosniff`; HTML and SVG assets carry `Content-Security-Policy: sandbox`.
- **Fail-Closed Signed Document Integrity:** A signed eForm whose signature geometry or URL is invalid MUST fail closed (`IllegalStateException` + `EFORM_PDF_COMPOSITION_FAILED`), never silently render unsigned; a missing signature placeholder emits `carlos-signature-unrendered`; zero-byte images or signatures MUST return HTTP `404`.
- **Cross-Patient Signature Isolation:** `/EFormSignatureViewForPdfGenerationServlet` enforces BOTH form-value reference pre-filtering AND authoritative `DigitalSignature.moduleType == E_FORM` + `DigitalSignature.demographicId == EFormData.demographicId` equality before streaming bytes.

---

## Acceptance Criteria

1. All 4 components are cleanly implemented under `GPL-2.0-or-later` using Java 25 and CARLOS MVC conventions, with fresh CARLOS MVC class names for the two Tier C servlets mapped to `/EFormImageViewForPdfGenerationServlet` and `/EFormSignatureViewForPdfGenerationServlet` in `web.xml`.
2. Non-loopback requests to all three routes return HTTP `403`.
3. Missing/invalid/replayed/forwarded render tokens or capability cookies return HTTP `403` (render page) or HTTP `401` (image/signature servlets); unauthorized asset or cross-patient/non-E_FORM signature requests return HTTP `403`.
4. Zero-byte asset files on `/EFormImageViewForPdfGenerationServlet` and null/zero-byte signature blobs on `/EFormSignatureViewForPdfGenerationServlet` deterministically return HTTP `404`.
5. `text/html` and `image/svg+xml` assets carry `Content-Security-Policy: sandbox` and `X-Content-Type-Options: nosniff`; malformed `imagefile` returns HTTP `400`; `vaccine-brands.json` permits `_prevention` READ in session mode while other files require `_eform` READ.
6. `EFormBrowserRenderPageServlet` emits the exact non-browser and browser-render CSP headers, narrowing `connect-src` to the loopback `/EFormApCacheForPdfGenerationServlet` endpoint and failing closed to `'none'` otherwise.
7. `EFormRenderPdfHtmlComposer` preserves the exact pipeline ordering, `.do`-first rewrites, attribute-only `${oscar_image_path}` substitution with URL-hostile filename encoding, RTL letter entity decoding/hardening/margin wrapping, fail-closed signature splicing, `PROVIDER_STAMP_MISSING_MARKER` vs `SIGNATURE_UNRENDERED_MARKER`, Bootstrap CSS omission, `APCache.js` preservation, 1 MiB clinic script scan cap, and `referencedApCacheKeys(String)` contract.
8. `Batch4aCharacterizationTest` and fresh Role B JUnit 5 BDD unit suites pass offline (`mvn -o test`), Checkstyle/SpotBugs/PMD pass, and Playwright eForm PDF suites pass in Phase C.
