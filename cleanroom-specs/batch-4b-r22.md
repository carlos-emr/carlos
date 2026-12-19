# Clean-Room Delta Specification — Track 1 Batch 4b (`r2.2`): `APCache.js`, `printControl.js` & `tabletSignature.jsp`

- **Track / Batch:** Track 1, Batch `4b` (`r2.2` Surgical Delta — PR 2)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, JSTL / CARLOS OWASP Taglib, Vanilla JS / jQuery 3.7.1)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later`
- **Delta Scope:** Re-implements ONLY the three frontend files below plus a clean Node unit test (`scripts/eform-client-libraries.test.js`). All other Batch 4b `r2.1` files (`ApCacheLookup2Action`, `ApCacheLookupService`, `ApCacheLookupViewModel`, `efmformapconfig_lookup.jsp`, `signatureControl.jsp`, `TabletSignature.css`, `imageControl.js`) remain untouched.

---

## Scope & Purpose

This delta specification defines the exact external contracts, behavioral requirements, security invariants, and acceptance criteria for three Batch 4b client/view files:

1. `src/main/webapp/library/eforms/APCache.js` — clean-room client cache for eForm AP database-tag AJAX lookups and Rich Text Letter template composition, eliminating unused globals and dead branches while honoring all `editControl2.js` mapping option contracts.
2. `src/main/webapp/library/eforms/printControl.js` — clean-room PDF / Submit-and-PDF toolbar button injection and form submission helper without redundant no-op attribute removals.
3. `src/main/webapp/WEB-INF/jsp/signature_pad/tabletSignature.jsp` — scriptlet-free HTML5 signature pad view with strictly alphabetical JavaScript globals and form inputs.

---

## External Contracts

### 1. `src/main/webapp/library/eforms/APCache.js`

Consumed by untouched `WEB-INF/eform-assets/editControl2.js`, `scripts/apcache-lookup-query.test.js`, `scripts/eform-letterhead.test.js`, `scripts/rtl-template-autofill.test.js`, and `scripts/fixtures/eform/apcache-renderer-bridge.html`:

- **Public Globals (ONLY these two global functions — do NOT export any unreferenced mapping constructor class):**
  1. `createCache(options)` — returns a cache object exposing ONLY:
     - `values` (plain object map of cached key-value strings)
     - `flushCache` (`boolean`, defaults to `true` unless `options && options.flushCache === false`)
     - `put(key, value)`
     - `get(key)`
     - `contains(key)`
     - `isEmpty(key)`
     - `addMapping(spec)`
     - `getMapping(name)`
     - `lookup(key, timeoutMillis, handlers)`
     *(Do NOT expose a `mappings` array property on the cache object, and do NOT invent a `clear()` method — store registered mappings privately in a closure collection inside `createCache`.)*
  2. `showLookupFailureNotice(failedKeys)` — global helper invoked whenever a server response includes `oscarAPCacheLookupFailures`, allowing test harnesses (such as `scripts/rtl-template-autofill.test.js`) or host pages to intercept failure banners cleanly.
- **Mapping Spec & Returned Mapping Object Contract (`editControl2.js` & `rtl-template-autofill.test.js`):**
  - Callers pass `cache.addMapping(spec)` with:
    - `spec.name` (string identifier of the mapping)
    - `spec.values` (optional array of AP key names; defaults to `[]`; MUST remain mutable on the returned object because `editControl2.js` updates `cache.getMapping("template").values = keys`)
    - `spec.storeInCacheHandler` (optional function `(key, value) => void`; also accept `spec.onStoreInCache` if provided; defaults to no-op)
    - `spec.cacheResponseHandler` (optional function `(lookupType) => void`; defaults to the cache's `defaultCacheResponseHandler`)
  - The object returned by `addMapping(spec)` and `getMapping(name)` MUST expose:
    - `name` (`string`)
    - `values` (`Array<string>`)
    - `onStoreInCache` (`Function` — required because `editControl2.js` directly invokes `mappings[index].onStoreInCache()` after template resolution!)
  - Keep the mapping's response callback under a private closure map or freshly named internal field (NOT a legacy public property name).
- **HTTP Wire & HTML Response Fragment Contract:**
  - Sends AJAX `GET` carrying `oscarAPCacheLookupType=<encodedKey>` and repeated `&key=<encodedEntry>` parameters.
  - When `#carlosEformRendererApCacheUrl` exists with a non-empty value, sends ONLY the compiled lookup query to that element's value (never forwarding `window.location.search`).
  - Otherwise sends to `"efmformapconfig_lookup"` with `window.location.search.substring(1)` appended; if `window.location.search` does not already contain `demographic_no` and global `demographicNo` is defined, extracts `demographicNo.value` when `demographicNo` is an object/DOM element with a `.value` property (otherwise uses `String(demographicNo)`) and appends `&demographic_no=<encodeURIComponent(val)>`.
  - Parses HTML fragment responses via `jQuery(response)` supporting both live jQuery collections and array-like test fixtures with `.filter('[name="..."]')`, treating `oscarAPCacheLookupType` and `oscarAPCacheLookupFailures` as reserved non-cache input names.

### 2. `src/main/webapp/library/eforms/printControl.js`

Consumed by untouched `eformGenerator.jsp`, `visualEformEditor.jsp`, `eform_floating_toolbar.js`, `editControl2.js`, and eForm Playwright checks:

- Public globals: `printControl` (with `initialize()`) and `submitPrintButton(save)`.
- Required DOM selectors & form inputs: `input[name='SubmitButton']`, `input[name='PrintSaveButton']`, injected `input[name='pdfButton']` (`"PDF"`), injected `input[name='pdfSaveButton']` (`"Submit & PDF"`), hidden `#printHolder` (`name="print"`), hidden `#saveHolder` (`name="skipSave"`), `#Letter`, `needToConfirm`, `saveRTL`, `editControlContents('edit')`.

### 3. `src/main/webapp/WEB-INF/jsp/signature_pad/tabletSignature.jsp`

Rendered by untouched `ViewTabletSignature2Action` (setting request attributes `signatureRequestId`, `captureModule`, `capturePatient`) and consumed by untouched `share/javascript/TabletSignature.js` and `scripts/rx-signature-association.test.js`:

- Scriptlet-free HTML5 (`<!DOCTYPE html>`, `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">`, `<fmt:setBundle basename="oscarResources"/>`).
- Required assets: `/images/favicon.ico`, `/share/css/TabletSignature.css`, `/share/javascript/TabletSignature.js`, `/library/jquery/jquery-3.7.1.min.js`, `/library/jquery/jquery.form.js`.
- Required 5 JS globals defined before `TabletSignature.js` loads, declared in **strict alphabetical order**:
  1. `_in_window`
  2. `contextPath`
  3. `previewImageUrl`
  4. `requestIdKey`
  5. `storedImageUrl`
- Required DOM controls: `<canvas id="canvas"></canvas>`, `<span id="signMessage">`, `<button type="button" id="clear">`, `<button type="button" id="save">`, and `<form id="signatureForm" method="POST" action="<htmlAttr(contextPath)>/signature_pad/SaveSignatureUpload">`.
- Required hidden inputs inside `#signatureForm`: explicit OWASP CSRFGuard hidden token input (`<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>`) FIRST, followed by the 6 form inputs in **strict alphabetical order by `name`**:
  1. `ModuleType`
  2. `demographicNo`
  3. `saveToDB`
  4. `signatureImage` (with `id="signatureImage"`, `value=""`)
  5. `signatureRequestId`
  6. `source` (`value="IPAD"`)

---

## Behavioral Requirements

### 1. `APCache.js` Behavior

1. **Options & Cache Storage:**
   - Support missing or empty `options`.
   - Accept BOTH `options.defaultCacheResponseErrorHandler` AND `options.cacheResponseErrorHandler` as the default AJAX error callback (falling back to a concise error alert/notification).
   - `put(key, value)`: when `value == null`, store `""` (or `value`); when string, normalize `\r?\n` to `<br>`, store in `cache.values[key]`, and return the stored value.
   - `get(key)` returns `cache.values[key]`; `contains(key)` returns `Object.prototype.hasOwnProperty.call(cache.values, key) && cache.values[key] !== undefined`; `isEmpty(key)` returns `cache.values[key] == null || cache.values[key] === ""`.
2. **Mapping Registration & Lookup Query Compilation:**
   - Store mappings in a private closure structure keyed by `name` (e.g., `Object.create(null)` or `Map`).
   - In `lookup(key, timeoutMillis, handlers)`:
     - When `cache.flushCache` is truthy, reset `cache.values = {}` BEFORE checking `cache.contains(key)` (Wait: note `rtl-template-autofill.test.js` line 100 — `editControl2.js` skips calling `lookup` when cached, whereas calling `lookup` directly flushes `cache.values` only when `cache.flushCache` is true; if `!cache.flushCache && cache.contains(key)`, return `cache.get(key)` synchronously without sending AJAX; and if `cache.contains(key)` after checking `flushCache`, return `cache.get(key)` synchronously!).
     - Look up `activeMapping = getMapping(key)`.
     - Build query: `oscarAPCacheLookupType=<encodeURIComponent(key)>`. If `activeMapping` exists and has a non-empty `values` array, append `&key=<encodeURIComponent(v)>` for each entry in `activeMapping.values`; otherwise append `&key=<encodeURIComponent(key)>`. **Do NOT emit any redundant/dead `activeMapping.name !== key` branch.**
     - Append `window.location.search` and optional `demographic_no` ONLY when `#carlosEformRendererApCacheUrl` is absent/empty.
     - Pass `timeout: timeoutMillis` in the `jQuery.ajax` options object **ONLY** when `typeof timeoutMillis === "number"` so unspecified lookups inherit `jQuery.ajaxSettings.timeout`.
3. **Response Validation, Stale Guard, Mapping Callbacks & Failure Banner:**
   - Inside AJAX `success(response)`:
     - If `handlers && typeof handlers.isCurrent === "function" && !handlers.isCurrent()`: invoke `handlers.onStale()` if provided and return immediately with zero cache mutations.
     - Wrap response in `const elements = jQuery(response)`.
     - When `handlers && typeof handlers.onResponse === "function"`: validate that `elements.filter('[name="oscarAPCacheLookupType"]')` has `length === 1` and `.val() === key` **BEFORE** mutating `cache.values`; if invalid, invoke `handlers.onError(null, "parsererror", new Error(...))` (if provided) and return without mutating cache.
     - Iterate through the hidden input elements (handling both Array-like test fixtures and jQuery DOM collections cleanly via `elements.length` loop using `jQuery(elements[i]).attr("name")` and `jQuery(elements[i]).val()`):
       - Skip `oscarAPCacheLookupType`.
       - When `name === "oscarAPCacheLookupFailures"`: if non-empty, call `showLookupFailureNotice(val)` and do NOT store in `cache.values`.
       - For every other non-empty `name`: store `const stored = cache.put(name, val)`.
         - Check if a registered mapping exists for `name` (`const itemMapping = getMapping(name)`): if present and `typeof itemMapping.onStoreInCache === "function"`, invoke `itemMapping.onStoreInCache(name, stored)` (this triggers self-mappings such as `sex` during template lookups in `rtl-template-autofill.test.js`!).
         - If `activeMapping` exists and `activeMapping !== itemMapping` and `typeof activeMapping.onStoreInCache === "function"`, invoke `activeMapping.onStoreInCache(name, stored)` (this triggers composite mappings such as `letterhead` during direct lookups!).
     - After storing all entries, dispatch completion callback in priority order:
       1. `handlers.onResponse(key)` if `handlers && typeof handlers.onResponse === "function"`
       2. `activeMapping`'s internal response callback if `activeMapping` exists
       3. `defaultCacheResponseHandler(key)`
     - Catch any synchronous error during response parsing/handling: if `handlers && typeof handlers.onError === "function"`, invoke `handlers.onError(null, "parsererror", err)`; otherwise rethrow.
   - Inside AJAX `error(xhr, status, err)`: route to `handlers.onError` if provided, else the cache's error handler.
4. **`showLookupFailureNotice(failedKeys)`:**
   - Create or update a dismissible non-blocking top banner `<div id="carlos-apcache-lookup-failure" role="alert" class="DoNotPrint">` inserting the failed key summary strictly via `textContent` (never `innerHTML`).

### 2. `printControl.js` Behavior

1. Guard cleanly when `jQuery` is absent; auto-initialize on `jQuery(document).ready(...)`.
2. `printControl.initialize()`:
   - Locate `input[name='SubmitButton']`; create fresh `<input type="button">` elements for `name="pdfButton"` (`value="PDF"`) and `name="pdfSaveButton"` (`value="Submit & PDF"`), bind click listeners invoking `submitPrintButton(false)` and `submitPrintButton(true)` directly (with **ZERO** dead `.removeAttr("onclick")` calls on newly created elements), and insert them immediately after `input[name='SubmitButton']`.
   - If `input[name='PrintSaveButton']` exists, update its value to `"Submit & Print"`.
3. `submitPrintButton(save)`:
   - Ensure `#printHolder` (`name="print"`) exists (appending only when `jQuery("#printHolder").length === 0`) and set its value to `"true"`.
   - Ensure `#saveHolder` (`name="skipSave"`) exists (appending only when `jQuery("#saveHolder").length === 0`) and set its value to `String(!save)`.
   - Set `needToConfirm = false`.
   - When `#Letter` exists: invoke `saveRTL()` if `typeof saveRTL === "function"`, else set `#Letter` value to `editControlContents("edit")`.
   - Submit the form (`jQuery("form")[0].submit()`) without any fixed `setTimeout(window.close)` timer.
   - In a `finally` block, reset `#printHolder` and `#saveHolder` values to `"false"`.

### 3. `tabletSignature.jsp` Behavior

- Zero raw JSP scriptlets (`<% ... %>`, `<%= ... %>`, `<%! ... %>`).
- Encode all 5 alphabetical JS globals using `${carlos:forJavaScriptBlock(...)}` (with `${carlos:forUriComponent(requestScope.signatureRequestId)}` inside `previewImageUrl`).
- Encode all dynamic HTML attributes using `${carlos:forHtmlAttribute(...)}` and localized button/status labels via `<fmt:message>`.
- Keep `#clear` and `#save` buttons hidden by default so `TabletSignature.js` reveals them on stroke capture.

---

## Security & Privacy

1. **Zero Raw Scriptlets & Strict OWASP Encoding:** `tabletSignature.jsp` uses JSTL/EL and CARLOS null-safe OWASP encoders only (`htmlAttribute`, `javaScriptBlock`, `uriComponent`), plus an explicit CSRF hidden input on `#signatureForm`.
2. **DOM-XSS Prevention:** `showLookupFailureNotice` renders failure keys exclusively via `textContent` (zero `innerHTML`).
3. **Renderer Capability Isolation:** When `#carlosEformRendererApCacheUrl` is set, `APCache.js` never appends `window.location.search` or page-global `demographicNo`.

---

## Acceptance Criteria

1. `tabletSignature.jsp` compiles cleanly under `mvn -B -ntp -o compile -Pjspc`, passes `check-jsp-directives.py` and `check-encoder-null-safety.sh`, contains zero raw scriptlets, declares its 5 JS globals in strict alphabetical order, and declares its 6 hidden form inputs after the CSRF token in strict alphabetical order.
2. ALL untouched Node test suites pass 100% offline:
   - `node --test scripts/apcache-lookup-query.test.js`
   - `node --test scripts/apcache-negative-fault-proof.test.js`
   - `node --test scripts/eform-letterhead.test.js`
   - `node --test scripts/rtl-template-autofill.test.js`
3. Fresh `scripts/eform-client-libraries.test.js` passes 100%, verifying `APCache.js` (`storeInCacheHandler`, `cacheResponseHandler`, `onStoreInCache` exposure, private mappings closure, `showLookupFailureNotice` `textContent` rendering, stale-request suppression, renderer capability URL isolation, timeout preservation, no `clear()` method) and `printControl.js` (`#printHolder`/`#saveHolder`, `saveRTL`, `finally` reset, no fixed close timer).
4. `Batch4bCharacterizationTest` passes 100% offline.
