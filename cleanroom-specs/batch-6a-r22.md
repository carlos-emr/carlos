# Clean-Room Delta Specification — Track 1 Batch 6a (`r2.2`): Split Viewer UI/JS/CSS & `documentUploader.jsp`

- **Track / Batch:** Track 1, Batch `6a` (`r2.2` Surgical Delta — PR 3)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, JSTL / CARLOS OWASP Taglib, Bootstrap 5, jQuery 3.7.1, HTML5 Canvas 2D)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later`
- **Delta Scope:** Re-implements ONLY the four UI/client files below plus fresh unit/JS tests (`ViewSplitViewModelCleanRoomUnitTest.java`, `src/test/javascript/sorter-cleanroom.test.js`). All Batch 6a `r2.1` Java backend classes (`DocumentUpload*`, `StoredDocument*`, `ViewSplit2Action`, `SplitViewerViewModel`, `Splitclose.jsp`, `DocumentUploadCleanRoomUnitTest`, `StoredDocumentPageMutationCleanRoomUnitTest`) remain untouched.

---

## Scope & Purpose

This delta specification defines the exact external contracts, behavioral requirements, security invariants, and acceptance criteria for four Batch 6a frontend files, replacing all internal non-contract DOM IDs and CSS classes with fresh semantic CARLOS identifiers while preserving 100% of external Playwright, Struts, and `CarlosDocumentMutation` interoperability contracts:

1. `src/main/webapp/WEB-INF/jsp/oscarMDS/Split.jsp`
2. `src/main/webapp/share/javascript/sorter.js`
3. `src/main/webapp/share/css/sorter.css`
4. `src/main/webapp/WEB-INF/jsp/documentManager/documentUploader.jsp`

---

## External Contracts

### 1. Untouched Backend ViewModels Consumed (DO NOT MODIFY)

- **`ViewSplit2Action` → `Split.jsp`:** Exposes immutable request attribute `splitViewModel` (`SplitViewerViewModel`) with accessors `documentId()`, `pageCount()`, `splitSourceRevision()`, `queueID()`, and `demoName()`.
- **`ViewDocumentUploader2Action` → `documentUploader.jsp`:** Exposes immutable request attribute `documentUploaderViewModel` (`DocumentUploaderViewModel`) with accessors `providers()`, `defaultProviderNo()`, `queues()`, `defaultQueueId()`, `selectedDestination()`, and `selectedIncomingFolder()`.

### 2. `Split.jsp`, `sorter.js` & `sorter.css` — Preserved Tier A Contracts & Fresh Semantic DOM Structure

- **Preserved External/Playwright-Pinned IDs, Globals & Wire Contracts (MUST be preserved verbatim):**
  - Lists & primary toolbar action IDs: `<ul id="builder">`, `<ul id="picker">`, `#tool_add`, `#tool_remove`, `#tool_rotate`, `#tool_savecontinue`.
  - Revision & mutation status IDs: `<input type="hidden" id="splitSourceRevision" ...>`, `#split-save-status` (`role="status"`, `aria-live="polite"`), `#split-save-cancel` (`type="button"`, `hidden`).
  - Hidden CSRF token input: `<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>`.
  - Page images inside `#picker`: `<img class="page" alt="..." data-document-image-src="<ctx>/documentManager/ManageDocument?method=viewDocPage&doc_no=<urlEncodedDocId>&curPage=<i>"/>`, wrapped by `sorter.js` in selectable `<div rotate="0">` containing `<span class="num">1..N</span>`.
  - Global JS contracts: `ctx` (context path), `window.popup(height, width, url, name)`, `splitSaveController` (exposing `.isLocked()`, `.hide()`, `.show()` via `window.CarlosDocumentMutation.create(...)`), and `selected` (jQuery/array collection of selected page wrappers so `selected[0].querySelector('span.num').textContent` works).
  - Split POST contract: `POST ctx + '/documentManager/SplitDocument'` (`application/x-www-form-urlencoded`, `credentials: 'same-origin'`, `redirect: 'error'`, header `CSRF-TOKEN`) with form fields `method=split`, `document`, `queueID` (default `'1'`), `CSRF-TOKEN`, `sourceRevision`, and repeated `page=<num>,<rotate>` in `#builder` order. Expects `data.newDocNum` as positive 32-bit safe integer (`1..2147483647`), then opens `ctx + '/documentManager/ViewShowDocument?segmentID=' + encodeURIComponent(data.newDocNum) + '&demoName=' + encodeURIComponent(patientName) + '&inWindow=true'` via `window.popup(...)`.
  - Native HTML5 Canvas 2D rotation contract (zero `jquery.rotate.1-1.js`, zero `images/icons/*.png`): swaps `canvas.width`/`canvas.height` on 90°/270° turns, stores cumulative `canvas.angle` (`90`, `180`, `270`, `0`), updates wrapper `rotate` attribute, and transfers blob retention via `window.CarlosDocumentImages.retain(previous, rotated)`.
- **Fresh Semantic CARLOS Layout & Metadata Structure (replacing all non-contract internal layout IDs/hidden inputs):**
  - Root container `<main id="carlos-split-workspace" data-document-id="<htmlAttr(documentId)>" data-queue-id="<htmlAttr(queueID)>" data-patient-name="<htmlAttr(demoName)>">` (reading document ID, queue ID, and patient name in `sorter.js` via `workspace.dataset.documentId`, `workspace.dataset.queueId`, and `workspace.dataset.patientName` instead of extra hidden inputs).
  - Target pane `<section id="carlos-split-target-pane">` containing heading, scrollable viewport `<div id="carlos-split-target-viewport"><ul id="builder"></ul></div>`, and bottom toolbar `<div id="carlos-split-toolbar">` (nested inside `#carlos-split-target-pane`) containing `<ul id="carlos-split-toolbar-list">` with `#tool_add`, `#tool_remove`, `#tool_rotate`, `#tool_savecontinue`, and `<li id="carlos-split-close">`, plus `#split-save-status` and `#split-save-cancel` appended inside `#carlos-split-toolbar`.
  - Source pane `<section id="carlos-split-source-pane">` containing heading and scrollable viewport `<div id="carlos-split-source-viewport"><ul id="picker">...</ul></div>`.
  - Per-page action overlay `<div class="carlos-split-page-controls">` holding three accessible inline-SVG buttons (move earlier, move later, rotate +90° clockwise).

### 3. `documentUploader.jsp` — Preserved Tier A Contracts & Fresh Semantic Form-Group IDs

- **Preserved External/Playwright-Pinned IDs, Names & Wire Contracts (MUST be preserved verbatim):**
  - Form `<form id="fileupload" action="<ctx>/documentManager/documentUpload?method=executeUpload" method="POST" enctype="multipart/form-data">` with hidden inputs `#destination` (`name="destination"`), `#destFolder` (`name="destFolder"`), `#provider` (`name="provider"`), and `#queue` (`name="queue"`).
  - Selectors: `#destinationDrop` (`name="destinationDrop"`), `#providerDrop` (`name="providerDrop"`), `.fileupload-buttonbar`, `#drop-area`, `#fileInput` (`name="filedata"`, `multiple`, `accept=".pdf,application/pdf"`), `#fileList`, `#btnUpload`, `#btnReset`, `#globalProgress`, `#msg`, `#msgU`, and per-file remove button class `.btn-remove` (verified by untouched `DocumentUploadCleanRoomUnitTest`).
  - Preference POST endpoints: `POST <ctx>/documentManager/documentUpload` with `method=setUploadDestination&destination=...` and `method=setUploadIncomingDocumentFolder&destFolder=...`.
  - Required assets: `library/bootstrap/5.3.8/css/bootstrap.min.css`, `share/css/global.css`, `share/css/OscarStandardLayout.css`, `css/fontawesome-all.min.css`.
- **Fresh Semantic CARLOS Wrapper/Select IDs (replacing non-contract internal IDs):**
  - Provider dropdown container: `<div id="carlos-upload-provider-group">` wrapping `#providerDrop`.
  - Incoming folder dropdown container: `<div id="carlos-upload-folder-group">` wrapping `<select id="carlos-upload-folder-select" name="incomingFolderSelect">` (`"Fax"`, `"Mail"`, `"File"`, `"Refile"`).
  - Queue dropdown: `<select id="carlos-upload-queue-select" name="queueSelect">`.

---

## Behavioral Requirements

### 1. `Split.jsp` (Scriptlet-Free HTML5)

- **Zero raw JSP scriptlets** (`<%`, `<%=`, `<%!`). Uses JSTL (`jakarta.tags.core`, `jakarta.tags.fmt`), `<carlos:encode>` / `${carlos:for*}`, `<csrf:tokenname/>` / `<csrf:tokenvalue/>`, and `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">`.
- Loads `jquery-ui.theme-1.14.2.min.css`, `share/css/sorter.css`, `jquery-3.7.1.min.js`, `jquery-compat.js`, `jquery-ui-1.14.2.min.js`, `/WEB-INF/jsp/documentManager/documentMutationScripts.jspf`, `share/javascript/sorter.js`, and `js/documentImageLoader.js`.
- **Zero** references to `jquery.rotate.1-1.js` or `images/icons/*.png`. All toolbar icons use inline `<svg aria-hidden="true">` with localized or clean English labels.
- When `splitViewModel.splitSourceRevision` is empty, renders `<p role="alert"><fmt:message key="documentMutation.sourceUnavailable"/></p>`.

### 2. `sorter.js` & `sorter.css`

- Reads `documentId`, `queueId`, and `patientName` from `#carlos-split-workspace` `dataset` attributes.
- Appends `#split-save-status` (`role="status"`, `aria-live="polite"`) and `#split-save-cancel` (`type="button"`, `hidden`) inside `#carlos-split-toolbar`.
- Wraps each `#picker img.page` in `<div rotate="0">` containing `<span class="num">i</span>` and `.carlos-split-page-controls` (three inline-SVG controls: move earlier in `#builder`, move later in `#builder`, rotate +90° clockwise).
- Single-click selects one page (`.selected`); Shift-click extends multi-selection; `#tool_add` moves selected items to `#builder`; `#tool_remove` moves selected `#builder` items back to `#picker`; double-click opens a modal jQuery UI `.dialog(...)` zoom preview preserving rotated `<canvas>` pixels and calling `window.CarlosDocumentImages.retain(...)`, destroying the clone on close.
- Rotation (`#tool_rotate` or per-page rotate button) uses pure HTML5 Canvas 2D (`translate`/`rotate`/`drawImage`) swapping `width`/`height` on 90°/270° turns, setting `canvas.angle`, updating `rotate` attribute, and calling `window.CarlosDocumentImages.retain(previous, rotated)`.
- `#tool_savecontinue` delegates to `window.CarlosDocumentMutation.create(...)` and `window.CarlosDocumentMutationMessages`: ignores clicks while locked or when `#builder` is empty; pins CSRF token and 64-hex `#splitSourceRevision` before sending and verifies both in `beforeSend`; marks `#carlos-split-toolbar-list li:not(#carlos-split-close)` with `aria-disabled="true"` and blocks mutations while locked; sets `#builder` `aria-busy="true"` while pending/waiting; reveals `#split-save-cancel` only while waiting; switches `#split-save-status` to `role="alert"` on failure/uncertain outcomes; preserves `#builder` on non-success; clears `#builder` and selection and invokes `window.popup(...)` for `ViewShowDocument` on valid positive 32-bit `data.newDocNum`.
- Registers `pagehide`/`pageshow` (`splitSaveController.hide()`/`show()`) and `beforeunload` confirmation while locked; `#carlos-split-close` confirms cleanly before `window.close()`.
- `sorter.css` styles the two-column flex workspace (`#carlos-split-workspace`, `#carlos-split-target-pane`, `#carlos-split-target-viewport`, `#carlos-split-source-pane`, `#carlos-split-source-viewport`, `#carlos-split-toolbar`, `#carlos-split-toolbar-list`, `.carlos-split-page-controls`), responsive `img`/`canvas` containment (`max-width: 100%; height: auto`, zero overlap), disabled toolbar state (`[aria-disabled="true"]`), `#split-save-status`, `.selected` highlight, `span.num`, and `.ui-dialog` zoom views using clean modern CSS.

### 3. `documentUploader.jsp` (Scriptlet-Free HTML5 + Bootstrap 5)

- **Zero raw JSP scriptlets**. Uses JSTL/EL, CARLOS OWASP encoders, `<html lang>`, Bootstrap 5, and FontAwesome/inline SVG icons (zero `images/icons/*.png` or GIF loaders).
- Initializes `#destinationDrop`, `#providerDrop`, `#carlos-upload-folder-select`, and `#carlos-upload-queue-select` from `documentUploaderViewModel`, toggling `#carlos-upload-provider-group` vs `#carlos-upload-folder-group` based on `pendingDocs` vs `incomingDocs`.
- Changing `#destinationDrop` syncs `#destination`, toggles groups, and POSTs `method=setUploadDestination&destination=...` via `XMLHttpRequest`.
- Changing `#carlos-upload-folder-select` syncs `#destFolder` and POSTs `method=setUploadIncomingDocumentFolder&destFolder=...` via `XMLHttpRequest`.
- Changing `#providerDrop` / `#carlos-upload-queue-select` syncs `#provider` / `#queue`.
- Drag-and-drop onto `#drop-area` or selecting files in `#fileInput` queues `.pdf` files into `#fileList` (rejecting non-`.pdf` files with localized `dms.documentUpload.onlyPdf`) with `.btn-remove` icon buttons (`title`/`aria-label` from `REMOVE`).
- Sequential `XMLHttpRequest` multipart upload (`FormData` keys `filedata`, `destination`, `destFolder`, `provider`, `queue`) parses the 1-element JSON array response, renders filenames and messages strictly via `textContent` (zero `innerHTML`), updates `#globalProgress`, disables `#btnUpload` while transferring, and surfaces non-2xx or malformed responses with localized `eform.errors.upload.failed`.

---

## Security & Privacy

1. **Zero Raw Scriptlets & Context-Aware Encoding:** Both `Split.jsp` and `documentUploader.jsp` contain zero raw scriptlets and encode every dynamic value with `<carlos:encode>` / `${carlos:for*}`.
2. **Zero `innerHTML` with Dynamic Data:** Both `sorter.js` and `documentUploader.jsp` inline script construct DOM nodes strictly with `createElement`/`createElementNS`/`textContent`.
3. **CSRF & Revision Pinning:** `Split.jsp` includes an explicit CSRF hidden input and `sorter.js` pins CSRF + `sourceRevision` before sending; `documentUploader.jsp` sends XHR POSTs compatible with CSRFGuard auto-injection.

---

## Acceptance Criteria

1. `Split.jsp` and `documentUploader.jsp` compile cleanly under `mvn -B -ntp -o compile -Pjspc`, pass `check-jsp-directives.py` and `check-encoder-null-safety.sh`, and contain zero raw scriptlets and zero references to `jquery.rotate.1-1.js`, `images/icons/*.png`, or GIF loaders.
2. `Batch6aCharacterizationTest`, `DocumentUploadCleanRoomUnitTest`, and `StoredDocumentPageMutationCleanRoomUnitTest` pass 100% offline.
3. Fresh `ViewSplitViewModelCleanRoomUnitTest.java` and `src/test/javascript/sorter-cleanroom.test.js` pass 100%, verifying the fresh semantic `#carlos-split-*` workspace/toolbar/page-controls layout, `dataset` metadata reading, native Canvas 2D rotation (`canvas.angle`, `CarlosDocumentImages.retain`), zoom dialog, `CarlosDocumentMutation` locking/CSRF/revision pinning, and `#builder`/`#picker` movement.
