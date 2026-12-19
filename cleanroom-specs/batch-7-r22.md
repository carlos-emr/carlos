# Clean-Room Delta Specification — Track 1 Batch 7 (`r2.2`): `displayHRMReport.jsp` & `hrmActions.js`

- **Track / Batch:** Track 1, Batch `7` (`r2.2` Surgical Delta — PR 3)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, JSTL / CARLOS OWASP Taglib, jQuery 3.7.1, jQuery UI 1.14.2)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later`
- **Delta Scope:** Re-implements ONLY `WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp` and `hospitalReportManager/hrmActions.js` (plus `src/test/javascript/hrm-actions-cleanroom.test.js` and updated `HrmBatch7DisplayAndNavbarCleanRoomUnitTest.java`), replacing all zero-caller pre-CARLOS DOM IDs and JavaScript global function names with fresh semantic CARLOS identifiers while keeping every live Playwright/browser contract intact. All Batch 7 `r2.1` Java backend classes (`EctDisplayHRM2Action`, `ViewHRMDocList2Action`, `HrmReportDisplay*`, `HrmReportModify2Action`, `HrmReportMutation*`, `displayHRMDocList.jsp`, `HrmBatch7ModifyCleanRoomUnitTest`, `HrmBatch7RemoveProviderH2IntegrationTest`, `ViewHRMDocList2ActionUnitTest`) remain untouched.

---

## Scope & Purpose

This delta specification defines the exact external contracts, fresh semantic CARLOS DOM/JS names, behavioral requirements, security invariants, and acceptance criteria for:

1. `src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp`
2. `src/main/webapp/hospitalReportManager/hrmActions.js`

---

## External Contracts

### 1. Untouched Backend ViewModel Consumed (`HrmReportDisplayViewModel` — DO NOT MODIFY)

`HrmReportDisplay2Action` populates request attribute `hrmDisplayViewModel` (`HrmReportDisplayViewModel`) for `displayHRMReport.jsp` (inspect its existing Java record accessors directly in `src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/view/HrmReportDisplayViewModel.java`).

### 2. Preserved Tier A / Playwright-Pinned DOM IDs, Attributes & JS Globals (MUST Keep Verbatim)

- **Root & Layout Attributes:** `<div id="hrmdoc_<id>" data-inbox-inline="<true|false>" data-inbox-window="<true|false>">`
- **Refusal Banner (Server-Side Include):** `<div class="hrm-report-refused" role="alert"><fmt:message key="demographic.demographiceditdemographic.accessDenied"/></div>`
- **Action Buttons:** `#msgBtn_<id>`, `#mainTickler_<id>`, `#mainEchart_<id>`, `#mainMaster_<id>`, `#mainApptHistory_<id>`
- **Content, Description, Comments & Version History Containers:** `#hrmReportContent`, `#descriptionBox`, `#descriptionField_<id>_hrm` (with `data-max-code-points="255"` and `data-too-long-message="<localized dms.error.descriptionTooLong>"`, NO `size` attribute, NO `maxlength` attribute), `#descriptionstatus<id>`, `#commentBox`, `#commentField_<id>_hrm`, `#commentstatus<id>`, `.documentComment`, `#duplicatesMessage` (version history `<table>` with `tbody tr td:first-child a`), `#similarstatus<id>`
- **Patient, Provider, Category & Sign-Off Controls:** `#demostatus<id>`, `#demofind<id>hrm`, `#activeOnly<id>hrm`, `#autocompletedemo<id>hrm`, `#provstatus<id>`, `#assignedProviders<id>`, `#providerList<id>hrm`, `#provfind<id>hrm`, `#autocompleteprov<id>hrm`, `#autocomplete_choicesprov<id>hrm`, `#hrmCategory_<id>`, `#selectedCategory_<id>`, `#showCategory_<id>`, `#categorystatus<id>`, `#save<id>hrm`, `#signoff<id>`, `#signoffstatus<id>`
- **Preserved Global JS Functions & Callbacks (Live External Callers / Playwright Suites):**
  - `contextpath` (servlet context path global)
  - `doSignOff(reportId, isSign)`
  - `removeProvFromHrm(mappingId, reportId)` (exact inline `onclick="removeProvFromHrm('<mappingId>', '<reportId>'); return false;"` required by detached-delete HRM browser tests)
  - `addComment(reportId)`
  - `deleteComment(commentId, reportId)`
  - `setDescription(reportId)`
  - `updateCategory(reportId)`
  - `updateHrmProviderAssignments(reportId, providers)`
  - Invoking untouched `refreshCategoryList()` on legacy `oscarMDS` inbox and `initProviderAutocomplete("#autocompleteprov" + id + "hrm", contextpath, function (providerNo, firstName, lastName, item) { ... })` from `js/carlosAutocomplete.js`.
- **Wire API (`POST contextpath + "/hospitalReportManager/Modify"`):**
  - Sends exact Tier A `method` parameter values accepted by untouched `HrmReportModify2Action`: `addComment`, `deleteComment`, `signOff`, `makeIndependent`, `assignDemographic`, `removeDemographic`, `assignProvider`, `removeProvider`, `makeActiveSubClass`, `setDescription`, `updateCategory`.

### 3. Fresh Semantic CARLOS DOM IDs & JS Globals (Replacing All Zero-Caller Pre-CARLOS Names)

- **Deleted Empty Wrapper:** Do **NOT** render any empty duplicate/similar wrapper `<div>`.
- **Fresh Semantic DOM IDs in `displayHRMReport.jsp` & `hrmActions.js`:**
  - Top patient-action toolbar: `#carlos-hrm-action-bar`
  - Report header block: `#carlos-hrm-header`
  - Version / status notice banner: `#carlos-hrm-notice`
  - Related/similar reports box: `#carlos-hrm-similar-notice<id>`
  - Clinical info sidebar panel: `#carlos-hrm-info-panel`
  - Subclass update status line: `#carlos-hrm-subclass-status<id>`
  - Category picker wrapper (initially `style="display:none;"` when a category is shown): `#carlos-hrm-category-picker_<id>`
  - Technical metadata panel: `#carlos-hrm-metadata-panel`
- **Fresh Semantic JS Globals in `hrmActions.js` (and invoked from `displayHRMReport.jsp`):**
  - `carlosHrmLinkPatient(reportId)` — posts `method: "assignDemographic"`
  - `carlosHrmUnlinkPatient(reportId)` — posts `method: "removeDemographic"`
  - `carlosHrmAssignProvider(reportId, providerNo)` — posts `method: "assignProvider"`
  - `carlosHrmActivateSubClass(reportId, subClassId)` — posts `method: "makeActiveSubClass"`
  - `carlosHrmDetachReport(reportId)` — posts `method: "makeIndependent"`
  - `carlosHrmPrintReport(hrmReportId)` — navigates to `contextpath + "/hospitalReportManager/PrintHRMReport?segmentId=" + encodeURIComponent(hrmReportId) + "&hrmReportId=" + encodeURIComponent(hrmReportId)`
  - `carlosHrmOpenCategoryPicker(reportId)` — reveals `#carlos-hrm-category-picker_<id>` and hides `#showCategory_<id>`
  - `carlosHrmInitPatientSearch(docId)` — initializes jQuery UI `.autocomplete` (`minLength: 2`) on `#autocompletedemo<docId>hrm`
  - Bind `#signoff<id>` directly to `doSignOff('<id>', false)` (when signed off) or `doSignOff('<id>', true)` (when not signed off) — do NOT export separate redundant sign-off/revoke wrapper globals.
  - Keep the 5-button enable/disable toggle (`#msgBtn_<id>`, `#mainTickler_<id>`, `#mainEchart_<id>`, `#mainMaster_<id>`, `#mainApptHistory_<id>`) as a **private closure helper** inside `hrmActions.js`'s IIFE (do NOT export it on `window`).

---

## Behavioral Requirements

### 1. `displayHRMReport.jsp` (Scriptlet-Free, Multi-Card Safe)

1. **Standalone vs Inline Mode:**
   - When `not hrmDisplayViewModel.inboxInline`: emit `<!DOCTYPE html>`, `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">`, load `Oscar.js`, `demographicProviderAutocomplete.js`, `carlosAutocomplete.js`, jQuery, jQuery UI, and `hospitalReportManager/hrmActions.js`, and render the `<form method="post" action="<ctx>/hospitalReportManager/PrintHRMReport">` with explicit CSRF hidden input and report ID inputs.
   - When `hrmDisplayViewModel.inboxInline`: omit `<!DOCTYPE html>`, `<html>`, `<head>`, `<body>`, AND omit `<form>` completely (preventing illegal nested `<form>` inside `oscarMDS/Index.jsp`'s `#lab_form`), rendering `<input type="button" onclick="carlosHrmPrintReport('<jsAttrId>')" .../>`.
2. **HRM-Namespaced Popups & Live `#demofind<id>hrm` Lookup (Zero Global Clobbering):**
   - NEVER define or overwrite `window.popupPatient`, `window.popupPatientTickler`, or `window.popupPage`.
   - Use HRM-namespaced popup helper(s) calling `popup2(...)`. On patient action clicks (`#msgBtn_<id>`, `#mainTickler_<id>`, `#mainEchart_<id>`, `#mainMaster_<id>`, `#mainApptHistory_<id>`), read the live linked patient ID from `#demofind<id>hrm` first; if `#demofind<id>hrm` exists in the DOM and is blank/`"-1"`/`"null"`, return `false` without opening a popup. Fall back to the rendered demographic ID only when `#demofind<id>hrm` is absent.
   - Exact 5 target routes:
     1. `#msgBtn_<id>` → `<ctx>/messenger/SendDemoMessage?demographic_no=<demoNo>`
     2. `#mainTickler_<id>` → `<ctx>/tickler/ForwardDemographicTickler?docType=HRM&docId=<id>&demographic_no=<demoNo>`
     3. `#mainEchart_<id>` → `<ctx>/encounter/IncomingEncounter?updateParent=false&reason=<URI-encoded oscarMDS.segmentDisplay.labResults>&curDate=<yyyy-MM-dd>&appointmentNo=&appointmentDate=&startTime=&status=&demographicNo=<demoNo>`
     4. `#mainMaster_<id>` → `<ctx>/demographic/DemographicEdit?demographic_no=<demoNo>`
     5. `#mainApptHistory_<id>` → `<ctx>/demographic/DemographicApptHistory?orderby=appttime&dboperation=appt_history&limit1=0&limit2=25&demographic_no=<demoNo>`
   - Disable all 5 buttons when no patient is linked.
3. **Report Body, Binary Preview, Related Reports & Version History:**
   - Render `#carlos-hrm-header`, `#carlos-hrm-notice` (including clear "not the most current version" notice when viewing an older version), `#carlos-hrm-similar-notice<id>` + `#similarstatus<id>` (current report entry non-clickable; sibling links to `/hospitalReportManager/Display?id=<relId>`; detach action invoking `carlosHrmDetachReport('<id>')`).
   - Binary previews: `<img>` for raster images, **same-origin `<iframe>` with `&disposition=inline` for PDF (never `<object>`/`<embed>`)**, download link using stored `document.reportHash` (`/hospitalReportManager/HRMDownloadFile?hash=...`). Text reports rendered HTML-encoded preserving line breaks cleanly.
   - Version history `#duplicatesMessage`: `<table>` (`tbody tr td:first-child a`) carrying `id`, `segmentId`, optional `providerNo`/`status`/`demographicNo`, opened via an HRM-namespaced popup helper preserving `window.opener === window`, showing `"Unknown date"` on missing dates and `<div role="alert"><fmt:message key="hrm.version.unavailable"/></div>` when incomplete.
4. **Sidebar Controls, Description & Comments:**
   - `#carlos-hrm-info-panel`: Report Date, Demographic Info, Report Class, Subclass / Accompanying Subclass (`#carlos-hrm-subclass-status<id>`, activate action invoking `carlosHrmActivateSubClass('<id>', '<subClassId>')`), Source Authors, Linked Demographic (`#demostatus<id>`, `#demofind<id>hrm`, `#activeOnly<id>hrm` with `onclick="carlosHrmInitPatientSearch('<id>')"`, `#autocompletedemo<id>hrm`), Assigned Providers (`#provstatus<id>`, `#assignedProviders<id>` with `removeProvFromHrm('<mappingId>', '<id>')`, `#autocompleteprov<id>hrm` wired to `initProviderAutocomplete` 4-arg callback calling `carlosHrmAssignProvider('<id>', providerNo)`), Categorization (`#carlos-hrm-category-picker_<id>`, `#selectedCategory_<id>` onchange `updateCategory('<id>')`, `#showCategory_<id>` with `carlosHrmOpenCategoryPicker('<id>')`, `#hrmCategory_<id>`, and `#categorystatus<id>` outside both picker and display wrappers), and `#signoff<id>` (`doSignOff('<id>', true/false)`) + `#signoffstatus<id>`.
   - `#descriptionBox`: `<label for="descriptionField_<id>_hrm">`, `<input type="text" id="descriptionField_<id>_hrm" data-max-code-points="255" data-too-long-message="<localized dms.error.descriptionTooLong>" .../>`, `Set Description` button (`setDescription('<id>')`), `#descriptionstatus<id>`.
   - `#commentBox`: `Displaying <N> comment(s)` header (`0 comments`, `1 comment`, `2 comments`), `#commentField_<id>_hrm`, `Add Comment` button (`addComment('<id>')`), `#commentstatus<id>`, `.documentComment` list with `(Delete this comment)` (`deleteComment(commentId, reportId)`).
   - `#carlos-hrm-metadata-panel`: technical report metadata.

### 2. `hrmActions.js` (Re-Inclusion Safe IIFE)

- Guard cleanly so multiple inline HRM cards loading `hrmActions.js` never clobber per-report state (such as description attempt counters).
- Every AJAX mutation posts to `contextpath + "/hospitalReportManager/Modify"` via `jQuery.ajax({ type: "POST", ..., dataType: "json" })`.
- **`doSignOff(reportId, isSign)`:**
  - Posts `method=signOff&signedOff=<1|0>&reportId=<encodedId>`.
  - On failure: writes `result.message` to `#signoffstatus<id>` via `textContent` (no broadcast, no close).
  - On success: clears `#signoffstatus<id>`; toggles `#signoff<id>` `value` (`"Revoke Sign-Off"` vs `"Sign-Off"`) and rebinds `.onclick` as a JS function invoking `doSignOff(reportId, !isSign)` (never inline `javascript:`); notifies inbox via `BroadcastChannel('inboxhub-refresh')` (`{action: 'refresh', segmentID, labType: 'HRM', clearedCount}` preserving `0` vs `undefined`, or `{action: 'hrm-revoked', segmentID, labType: 'HRM'}`) + direct window fallback (`self.opener`, `window.parent`, or `window`) without double-notifying a broadcast-reached Inboxhub, reloading an older Inboxhub lacking `refreshInboxhubAfterHrmRevoke` on revoke, and calling `refreshCategoryList()` (never bare-id `removeReport`) on legacy `oscarMDS`; on sign-off ONLY (never revoke): hides `.document-card.card` when framed (`window.frameElement`), calls `window.close()` when `#hrmdoc_<id>` has `data-inbox-window="true"` (even with COOP-nulled `opener`), hides `#hrmdoc_<id>` when `data-inbox-inline="true"`, and leaves ordinary standalone pages open.
- **`carlosHrmLinkPatient(reportId)` / `carlosHrmUnlinkPatient(reportId)`:**
  - Link: posts `method: "assignDemographic"`, updates `#demostatus<id>` strictly via DOM text/anchor nodes (`result.message`, patient name before `'('`, clickable `(remove)` calling `carlosHrmUnlinkPatient(reportId)`), hides `#autocompletedemo<id>hrm`, enables the 5 buttons via private helper, and updates `#assignedProviders<id>` via `updateHrmProviderAssignments` if `Array.isArray(result.providers)` (else reloads standalone or appends MRP notice if `result.mrpRouted === true`).
  - Unlink: on failure preserves existing patient name & `(remove)` link while showing `result.message` in `.hrm-demo-status`; on success replaces `#demostatus<id>` with `result.message` + `Not currently linked`, clears & shows `#autocompletedemo<id>hrm`, clears `#demofind<id>hrm`, disables the 5 buttons via private helper, and updates providers if returned.
- **`updateHrmProviderAssignments(reportId, providers)`:** Rebuilds `#assignedProviders<id>` exclusively via `createTextNode`/`createElement` (showing `No providers currently assigned` when empty; each row displays name, optional `<abbr title="...">(Signed-Off ...)</abbr>`, and `(remove)` calling `removeProvFromHrm(provider.id, reportId)`).
- **`carlosHrmAssignProvider`, `removeProvFromHrm`, `carlosHrmActivateSubClass`, `carlosHrmDetachReport`, `addComment`, `deleteComment`, `setDescription`, `carlosHrmOpenCategoryPicker`, `updateCategory`, `carlosHrmPrintReport`, `carlosHrmInitPatientSearch`:**
  - Preserve all status-element updates (`textContent` only), `carlosHrmActivateSubClass` reloads ONLY on `result.success === true`, `carlosHrmDetachReport` clears `#similarstatus<id>` & `#carlos-hrm-similar-notice<id>` only on success, `setDescription` counts Unicode code points (`Array.from(desc).length`) against `data-max-code-points` with per-report monotonic attempt guarding, `updateCategory` updates ONLY `#hrmCategory_<id>.textContent` and toggles `#carlos-hrm-category-picker_<id>` / `#showCategory_<id>` without disabling patient buttons, and shared AJAX `error` handler surfaces a clear reconciliation warning on `status === 'parsererror'` for `2xx` replies without closing or broadcasting.

---

## Security & Privacy

1. **Zero Raw Scriptlets & Context-Aware OWASP Encoding:** `displayHRMReport.jsp` has 0 raw scriptlets and encodes every dynamic value with `<carlos:encode>` / `${carlos:for*}`.
2. **Zero `innerHTML` & Zero Global Clobbering:** `hrmActions.js` uses `textContent`/`createTextNode`/`createElement` exclusively; `displayHRMReport.jsp` never defines `window.popupPatient`, `window.popupPatientTickler`, or `window.popupPage`, and omits `<form>` when `inboxInline` is true.
3. **CSP Compliance:** Binary PDF previews render strictly via same-origin `<iframe>`.

---

## Acceptance Criteria

1. `displayHRMReport.jsp` compiles cleanly under `mvn -B -ntp -o compile -Pjspc`, passes `check-jsp-directives.py`, `check-encoder-null-safety.sh`, and `JspOutputEncodingPolicyUnitTest`, with zero raw scriptlets, zero nested inline `<form>`, and zero occurrences of any replaced pre-CARLOS DOM IDs or JS globals.
2. `Batch7CharacterizationTest`, `HrmBatch7ModifyCleanRoomUnitTest`, `HrmBatch7RemoveProviderH2IntegrationTest`, `ViewHRMDocList2ActionUnitTest`, and updated `HrmBatch7DisplayAndNavbarCleanRoomUnitTest` pass 100% offline.
3. Fresh `src/test/javascript/hrm-actions-cleanroom.test.js` passes 100%, verifying all preserved + fresh `carlosHrm*` handlers, private button-bar toggling (not exposed on `window`), `BroadcastChannel` + fallback sign-off/revoke semantics, `parsererror` 2xx warning, Unicode code-point counting + monotonic attempt counter, failure-preserving unlink/detach, `textContent`-only DOM updates, and `#carlos-hrm-category-picker_<id>` toggling.
