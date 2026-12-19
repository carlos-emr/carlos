# Clean-Room Delta Specification — Track 1 Batch 8b2 (`r2.2`): Surgical Remediation of 9 Batch 8b2 Files

- **Track / Batch:** Track 1, Batch `8b2` (`r2.2` Surgical Delta — PR 4)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Spring 7, Struts 7, Hibernate 7, JSTL / CARLOS OWASP Taglib, Vanilla JS)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later`
- **Delta Scope:** Re-implements ONLY the nine Batch 8b2 production files listed below (plus refreshed coupled tests where needed). All other 38 Batch 8b2 `r2.1` files (`BcPrivateBillingStatement2Action`, `BcPrivateBillingStatementRepository`, `BcPayeeAndClinicDisplayResolver`, `BcPrivateBilling*` records, `printPreview.jsp`, `GstReport`, `EReferAttachment*`, `JpaEReferAttachmentDao`, `OceanEReferralAttachmentUtil`, `FormValuePK`, `FormRourke2017Constants`, `FormRourke2020Constants`, `rourke-tag.tld`, and all Cluster 5 hygiene/icon swaps) remain untouched.

---

## Scope & Purpose

This delta specification defines the exact external contracts, behavioral requirements, security invariants, and acceptance criteria for nine targeted Batch 8b2 files:

1. `src/main/webapp/share/javascript/forms/forms-timed-autosave.js` — fixes global timer call, `XMLHttpRequest` event-listener binding, and `history.replaceState` state key (`formId`).
2. `src/main/webapp/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp` & `src/main/webapp/js/bc-private-billing-statements.js` — replaces five zero-caller third-party DOM IDs/CSS classes with fresh semantic CARLOS identifiers.
3. `src/main/java/io/github/carlos_emr/carlos/managers/NoteManager.java` — re-implements CPP note conversion using strictly alphabetical field and extension ordering and a `switch` statement for `NoteExtTo1` mapping.
4. `src/main/java/io/github/carlos_emr/carlos/encounter/oceanEReferal/pageUtil/OceanEReferralAttachment2Action.java` — re-implements the `encounter/eRefer` POST action cleanly using fresh internal local variable names.
5. `src/main/resources/oscar/encounter/oscarMeasurements/flowsheets/diabetesQueensFlowsheet.xml` — preserves Ontario CDM clinical rules and exact golden Drools output while explicitly labeling `DRCO` as `"Drug Coverage"`.
6. `src/main/java/io/github/carlos_emr/carlos/form/pageUtil/tagLib/FormRourkeDiscussionRadioSelect.java` — fixes double-encoding on the `onclick` attribute by applying `SafeEncode.forJavaScriptAttribute(...)` directly without nesting inside `SafeEncode.forHtmlAttribute(...)`.
7. `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingPreferences.jsp` & `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billReceipt.jsp` — re-implements the fully excised BC payee/clinic display table blocks cleanly against untouched `BcPayeeAndClinicDisplayResolver`.

---

## External Contracts

### 1. `share/javascript/forms/forms-timed-autosave.js` (`FormsTimedAutosave`)

- Loaded by untouched `formrourke2017complete.jsp` and `formrourke2020complete.jsp`.
- Global class `FormsTimedAutosave`:
  - Constructor: `new FormsTimedAutosave(formId, autosaveInterval, saveEndpointUrl, validationMethod, validationFailedMessage, messageDivName, promptSaveOnClose = false)`
  - Public methods: `timerIncrement()`, `saveForm()`, `sendRequest()`, `promptSaveBeforeClose(event)`, `setMessageDivs(message)`, `setChangedFalse()`.
- **Runtime Environment Compatibility Contract:**
  - MUST invoke bare global `setInterval(() => this.timerIncrement(), autosaveInterval)` (NOT `window.setInterval(...)`, so minimal sandboxed environments providing `setInterval` without `window` succeed cleanly).
  - MUST attach `XMLHttpRequest` handlers exclusively via `xhr.addEventListener('load', ...)`, `xhr.addEventListener('error', ...)`, `xhr.addEventListener('abort', ...)`, and `xhr.addEventListener('timeout', ...)` (NEVER property assignment `xhr.onload = ...`).
  - Guard `window` references defensively (e.g., `typeof window !== 'undefined'`) before registering `'beforeunload'` or calling `window.history.replaceState(...)`.

### 2. `viewStatement.jsp` & `bc-private-billing-statements.js`

- Rendered by untouched `BcPrivateBillingStatement2Action` (`providers`, `providerId`, `bills`) and `ViewPrivateBillingStatement2Action`, with defense-in-depth `<security:oscarSec objectName="_billing" rights="r" .../>` and message key `admin.admin.PrivateBillingStatement`.
- Preserves external link to `/billing/CA/BC/reprocessBill?showPRIV=show&providerview=ALL&verCode=V03&Submit=Create+Report&xml_vdate=&xml_appointment_date=&demographicNo=<id>&filterPatient=true&submitted=yes`, clean Struts 7 action URLs (`billing/CA/BC/privateBilling/Statements` and `billing/CA/BC/privateBilling/StatementPreview`), and `en_CA` currency formatting.
- **Fresh Semantic CARLOS DOM IDs & Classes (replacing zero-caller third-party IDs):**
  - Provider filter dropdown: `#carlos-bc-provider-filter`
  - Bill-to-clinic toggle checkbox: `#carlos-bc-bill-to-clinic`
  - Print-selected button: `#carlos-bc-print-selected`
  - Select-all master checkbox: `#carlos-bc-select-all`
  - Per-row selection checkboxes: `.carlos-bc-statement-checkbox` (carrying `data-demographic-no` and `data-recipient-id`)

### 3. `NoteManager` (Tier B `@Service`)

- Package & Class: `public class io.github.carlos_emr.carlos.managers.NoteManager` (`@Service`)
- Autowired dependencies: `CaseManagementManager`, `CaseManagementNoteDAO`, `IssueDAO`.
- Preserved public methods (consumed by untouched `DemographicService` and `NoteManagerUnitTest`):
  - `public List<NoteTo1> getCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo)`
  - `public List<NoteTo1> getActiveCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo)`
  - `public List<NoteTo1> getActiveCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo, String[] newCppCodes)`
  - `public NoteTo1 convertNote(LoggedInInfo loggedInInfo, CaseManagementNote caseManagementNote)`
  - `public boolean isCppCode(CaseManagementIssue cme)`
  - `public String[] getIssueIds(String[] newCppCodes)`

### 4. `OceanEReferralAttachment2Action` (Struts 7 Route `encounter/eRefer`)

- Package & Class: `public class io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachment2Action extends ActionSupport` (non-`final`, `@Component @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)`).
- Constructor-injected `transient` collaborators: `SecurityInfoManager`, `DocumentAttachmentManager`, `EReferAttachmentDao`, `AttachmentOwnershipService` (plus public no-arg constructor resolving beans via `SpringUtils.getBean(...)` if needed).
- Wired in untouched `struts-encounter.xml` to `<action name="encounter/eRefer">`.
- Consumed via `POST` from untouched `js/custom/ocean/conreq.js` with `method` (`attachOceanEReferralConsult` or `editOceanEReferralConsult`), `demographicNo`, `documents` (pipe-delimited type-prefixed IDs), and (for edit) `requestId`.

### 5. `diabetesQueensFlowsheet.xml`

- Resource path: `src/main/resources/oscar/encounter/oscarMeasurements/flowsheets/diabetesQueensFlowsheet.xml`
- Root: `<flowsheet name="diab3" ds_rules="diab.drl" is_universal="true" display_name="CDM Indicators">`
- Must satisfy untouched `DiabetesFlowsheetNeurologicalExamUnitTest` (`FTLS` and `NRTF`) and `ShippedFlowsheetRuleTextGoldenUnitTest` byte-for-byte (`A1C`, `HYPE`, `BMI`, `LDL`, `TCHD`, `ACR`).

### 6. `FormRourkeDiscussionRadioSelect` (Tier B Custom JSP Tag)

- Package & Class: `public class io.github.carlos_emr.carlos.form.pageUtil.tagLib.FormRourkeDiscussionRadioSelect extends jakarta.servlet.jsp.tagext.TagSupport`
- Declared in untouched `WEB-INF/rourke-tag.tld` with setters `setSectionName(String)`, `setFormProperties(Properties)`, `setShowNoOption(Boolean)`, `setShowNotDiscussedOption(Boolean)`.
- Invoked by untouched `formrourke2017p1..4.jsp` and `formRourke2020p1..4.jsp` which define JS `onCheck(element, sectionName)`.

### 7. `billingPreferences.jsp` & `billReceipt.jsp` (Partial Re-Implementation)

- Reuse untouched `io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.BcPayeeAndClinicDisplayResolver`:
  - `resolvePayeeInfo(BillingPreference preference, String providerNo, boolean doctorPrefix)`
  - `shouldDisplayClinicInfo(String providerNo)`
  - `resolveClinicDisplay(ClinicData clinicData)` → `ClinicDisplayBlock(custom, customText, clinicName, addressLine, phone, fax)`
- `billReceipt.jsp` MUST preserve element IDs `#Phone` and `#Fax` and render `billingViewBean.defaultPayeeInfo` with multi-line whitespace preserved (`white-space: pre-line`).

---

## Behavioral Requirements

### 1. `forms-timed-autosave.js` (`FormsTimedAutosave`)

1. Constructor stores `formElement = document.getElementById(formId)`, `autosaveInterval`, `saveEndpointUrl`, `validationMethod`, `validationFailedMessage`, `messageDivName`, `idleTime = 0`, `changed = false`, `saving = false`, `changeVersion = 0`, `lastSavedTime = ''`; starts bare `setInterval(() => this.timerIncrement(), autosaveInterval)`; binds `'input'`, `'change'`, and `'keydown'` listeners on `formElement` (each setting `this.changeVersion += 1; this.changed = true;`) and `'dataChanged'` listener (resetting `this.idleTime = 0`); when `promptSaveOnClose` is truthy and `typeof window !== 'undefined'`, binds `window.addEventListener('beforeunload', (event) => this.promptSaveBeforeClose(event))`.
2. `promptSaveBeforeClose(event)`: when `this.changed`, calls `event.preventDefault()` and sets `event.returnValue = true`.
3. `timerIncrement()`: increments `this.idleTime += 1`; if `this.idleTime > 1 && this.changed`, calls `this.saveForm()`.
4. `saveForm()`: calls `this.validationMethod()`; if truthy invokes `this.sendRequest()`; otherwise updates message divs via `setMessageDivs` with `this.validationFailedMessage` (noting `lastSavedTime` if non-empty).
5. `sendRequest()`:
   - Single-flight guard: returns immediately if `this.saving` is true; otherwise sets `this.saving = true` and captures `sentVersion = this.changeVersion`.
   - Builds `const formData = new FormData(this.formElement)` and appends `formData.append('submit', 'autosaveAjax')`.
   - Creates `new XMLHttpRequest()`, sets `xhr.timeout = 60000`, opens `'POST'` to `this.saveEndpointUrl`, and binds `'load'`, `'error'`, `'abort'`, and `'timeout'` via `xhr.addEventListener(...)`.
   - Dual encoding: if any value in `formData` is not a `string` (e.g., `File`/`Blob`), sends `formData` directly without setting `Content-Type`; if all values are strings, sets `Content-Type: application/x-www-form-urlencoded;charset=UTF-8` and sends `new URLSearchParams(formData).toString()`.
   - On `'load'`: treats as success ONLY if `xhr.status >= 200 && xhr.status < 300`, JSON parses to a non-null object, `data.success === true`, `Number.isSafeInteger(data.newFormId) && data.newFormId > 0`, `typeof data.newNewUrl === 'string' && data.newNewUrl.trim().length > 0`, and `typeof data.formAutosaveDate === 'string' && data.formAutosaveDate.trim().length > 0`.
   - On success: calls `window.history.replaceState({ formId: data.newFormId }, '', data.newNewUrl)` (when `typeof window !== 'undefined' && window.history`), sets `this.lastSavedTime = data.formAutosaveDate`, `this.changed = (this.changeVersion !== sentVersion)`, `this.saving = false`, and updates message divs with `"Autosaved at " + data.formAutosaveDate` (appending `". New changes are still unsaved."` if `this.changed` remains true).
   - On any non-2xx, invalid JSON/schema, `'error'`, `'abort'`, or `'timeout'`: sets `this.saving = false`, retains `this.changed = true`, never calls `history.replaceState`, never throws, and writes a clear message containing `"still unsaved"` (plus last saved time if present).
6. `setMessageDivs(message)`: iterates `document.getElementsByName(this.messageDivName)` setting `el.innerText = message` (never `innerHTML`). `setChangedFalse()` sets `this.changed = false`.

### 2. `viewStatement.jsp` & `bc-private-billing-statements.js`

- `viewStatement.jsp`: 0 raw scriptlets, JSTL/EL + `<carlos:encode>` / `${carlos:for*}`, `<security:oscarSec objectName="_billing" rights="r" .../>`, renders `#carlos-bc-provider-filter` (`"%"` All Providers + active providers), `#carlos-bc-bill-to-clinic`, `#carlos-bc-print-selected`, `#carlos-bc-select-all`, `.carlos-bc-statement-checkbox` rows with `data-demographic-no` and `data-recipient-id`, semantic status styling, `en_CA` currency balance, item count link to `/billing/CA/BC/reprocessBill?...`, per-row Print button, and loads `js/bc-private-billing-statements.js`.
- `bc-private-billing-statements.js`: externalized CSP-safe JS using `addEventListener` and `URLSearchParams` wired to the five `#carlos-bc-*` / `.carlos-bc-statement-checkbox` controls and the clean Struts 7 routes.

### 3. `NoteManager` (Strict Alphabetical Field/Key Mapping & `switch`)

- `getCppNotes(loggedInInfo, demographicNo)`: loads via `CaseManagementNoteDAO.findNotesByDemographicAndIssueCode(demographicNo, CppCode.toArray())` and converts each via `convertNote`.
- `getActiveCppNotes(loggedInInfo, demographicNo)` delegates to `getActiveCppNotes(loggedInInfo, demographicNo, null)`; the 3-arg overload resolves `getIssueIds(newCppCodes)`, loads via `CaseManagementNoteDAO.getActiveNotesByDemographic(String.valueOf(demographicNo), issueIds)`, and converts each via `convertNote`.
- `convertNote(loggedInInfo, caseManagementNote)`:
  - Maps all 18 core `NoteTo1` fields (listed strictly alphabetically):
    1. `appointmentNo`
    2. `encounterType`
    3. `hasHistory`
    4. `isSigned`
    5. `locked`
    6. `note`
    7. `noteId`
    8. `observationDate`
    9. `position`
    10. `programName`
    11. `providerName`
    12. `providerNo`
    13. `revision`
    14. `roleName`
    15. `rxAnnotation`
    16. `status`
    17. `updateDate`
    18. `uuid`
  - Sets `cpp = false` initially.
  - Queries `CaseManagementManager.getExtByNote(note.getId())` and maps all 11 `CaseManagementNoteExt` keys into `NoteExtTo1` (with `noteId` set) using a **`switch` statement** over key constants (listed strictly alphabetically):
    1. `AGEATONSET` → `getValue()`
    2. `EXPOSUREDETAIL` → `getValue()`
    3. `HIDECPP` → `getValue()`
    4. `LIFESTAGE` → `getValue()`
    5. `PROBLEMDESC` → `getValue()`
    6. `PROBLEMSTATUS` → `getValue()`
    7. `PROCEDUREDATE` → `getDateValueStr()`
    8. `RELATIONSHIP` → `getValue()`
    9. `RESOLUTIONDATE` → `getDateValueStr()`
    10. `STARTDATE` → `getDateValueStr()`
    11. `TREATMENT` → `getValue()`
  - Iterates `note.getIssues()`: sets `cpp = true` if any issue satisfies `isCppCode(issue)`, joins issue codes with `", "` into `summaryCode`, and converts issues via `new CaseManagementIssueConverter().getAllAsTransferObjects(loggedInInfo, cmIssues)`.
  - **Zero PHI Logging:** Never log extension values, note text, or patient identifiers.
- `isCppCode(CaseManagementIssue cme)`: returns `true` iff `cme != null && cme.getIssue() != null && CppCode.toStringList().contains(cme.getIssue().getCode())`.
- `getIssueIds(String[] newCppCodes)`: uses `newCppCodes` when non-null and non-empty else `CppCode.toArray()`, queries `IssueDAO.findIssueByCode(...)`, and returns `String[]` of `String.valueOf(issue.getId())`.

### 4. `OceanEReferralAttachment2Action`

1. Strict execution order in `execute()`:
   - Non-POST → `Allow: POST`, HTTP `405`, `NONE` BEFORE authz/DB.
   - `_con` write privilege check (`SecurityException("missing required sec object (_con)")` on denial).
   - Case-insensitive (`Locale.ROOT`) dispatch on `method`: `attachOceanEReferralConsult` or `editOceanEReferralConsult`; returns `ActionSupport.NONE` on all paths.
2. Token parsing (`documents` split on `|`, skipping empty segments): each token matches `^[A-Za-z]\d{1,10}$`, maps `D`→`DOC`, `L`→`LAB`, `E`→`EFORM`, `H`→`HRM`, `F`→`FORM` (`Locale.ROOT`), parses non-negative 32-bit `Integer` (rejecting overflow/unknown letters/malformed tokens including `F` tokens with bare `400`, `Content-Length: 0`, `X-Content-Type-Options: nosniff`), then skips `FORM`.
3. `attachOceanEReferralConsult`: blank `demographicNo` or `documents` → no-op `NONE`; validates integer `demographicNo` and tokens (`400`); enforces patient-scoped `_con` write AND `isAllowedAccessToPatientRecord` (`SecurityException`); if no non-form attachments remain → no-op `NONE`; verifies `AttachmentOwnershipService.allBelongToDemographic(...)` (bare `403`, `Content-Length: 0`, `X-Content-Type-Options: nosniff`, zero writes on failure); persists `EReferAttachment` + child `EReferAttachmentData` rows and writes `String.valueOf(saved.getId())` (`text/plain; charset=UTF-8`, `X-Content-Type-Options: nosniff`).
4. `editOceanEReferralConsult`: blank `demographicNo`/`requestId`/`documents` → no-op `NONE`; validates integers and tokens (`400`); enforces patient-scoped `_con` write AND `isAllowedAccessToPatientRecord`; checks `AttachmentOwnershipService.consultationRequestBelongsToDemographic(requestId, demographicNo)` (bare `403` on failure); constructs an `EnumMap<DocumentType, String[]>` (using a fresh local variable name such as `attachmentIdsByType`) covering `{DOC, LAB, EFORM, HRM}` and calls `DocumentAttachmentManager.verifyConsultAttachments(loggedInInfo, requestId, demographicNo, attachmentIdsByType)` up-front (catching `SecurityException` → bare `403` with zero writes); then calls `DocumentAttachmentManager.attachToConsult(...)` for each of `{DOC, LAB, EFORM, HRM}`.

### 5. `diabetesQueensFlowsheet.xml`

- Standard CARLOS `GPL-2.0-or-later` XML header comment; root `<flowsheet name="diab3" ds_rules="diab.drl" is_universal="true" display_name="CDM Indicators">`; `<indicator key="HIGH" colour="#800517" />` and `<indicator key="LOW" colour="#800517" />`.
- Preserves all Ontario CDM clinical groups (`Glycemic Control`, `Cardiovascular`, `Renal`, `Eyes`, `Dental`, `Neuropathy`, `Feet` [exact OMD DE16.066 `FTLS` & `NRTF`], `Psychosocial`, `Lifestyle`), exact ruleset order (`A1C`, `HYPE`, `BMI`, `LDL`, `TCHD`, `ACR`) matching `ShippedFlowsheetRuleTextGoldenUnitTest` byte-for-byte, and explicitly labels Psychosocial item `DRCO` as `"Drug Coverage"` (with matching `typeDisplayName="Drug Coverage"` and `typeDesc="Drug Coverage"`).

### 6. `FormRourkeDiscussionRadioSelect`

- Renders `Ok` and `OkConcerns` cells, plus `No` (from `showNoOption`: `null` → `<td>&nbsp;</td>`, `TRUE` → radio cell, `FALSE` → omitted) and `NotDiscussed` (from `setShowNotDiscussedOption(Boolean)`: same tri-state).
- **Single-Encoded `onclick` (Fix Double-Encoding):** For each radio cell, encode `id` and `name` with `SafeEncode.forHtmlAttribute(safeSection)` and encode the `onCheck` JS string argument directly with **`SafeEncode.forJavaScriptAttribute(safeSection)`** (NEVER nesting `SafeEncode.forJavaScriptAttribute` inside `SafeEncode.forHtmlAttribute`, because `forJavaScriptAttribute` already produces HTML-attribute-safe output!).
- XSS-safe checked-state evaluation (emit literal ` checked="checked"` only when property indicates checked/`true`/`on`/`1` case-insensitively — never interpolating raw property values). Reset optional Boolean attributes to `null` across tag reuse.

### 7. `billingPreferences.jsp` & `billReceipt.jsp`

- `billingPreferences.jsp`: preserve standard CARLOS `GPL-2.0-or-later` header; inside the excised `<table class="table-sm" style="border:thin solid grey;">`, render a clean payee preview header (`Please Make Cheque Payable To:`), resolve payee text via `BcPayeeAndClinicDisplayResolver.resolvePayeeInfo(billingPreference, providerNo, false)`, and when `shouldDisplayClinicInfo(providerNo)` is true, render either `clinicBlock.customText()` (with `white-space: pre-line`) or default `clinicName`, `addressLine`, `Telephone: ...`, and `Fax: ...` via `<carlos:encode context="html"/>`.
- `billReceipt.jsp`: define clean CSS applying `white-space: pre-line` for multi-line payee/clinic blocks; inside the excised payee/clinic table rows, render `Please Make Cheque Payable To:`, HTML-encoded `billingViewBean.defaultPayeeInfo`, and when `BcPayeeAndClinicDisplayResolver.shouldDisplayClinicInfo(...)` is true, render custom or default clinic details preserving `#Phone` and `#Fax` element IDs and `<carlos:encode context="html"/>`.

---

## Security & Privacy

1. **Context-Aware Encoding Without Double-Encoding:** `FormRourkeDiscussionRadioSelect` uses `SafeEncode.forJavaScriptAttribute` directly for `onclick` and `SafeEncode.forHtmlAttribute` for `id`/`name`; `viewStatement.jsp`, `billingPreferences.jsp`, and `billReceipt.jsp` encode every dynamic output via `<carlos:encode>` / `${carlos:for*}`.
2. **Zero PHI in Logs & Bare Error Bodies:** `NoteManager` logs zero clinical extension/note content; `OceanEReferralAttachment2Action` emits bare `Content-Length: 0` + `X-Content-Type-Options: nosniff` on `400`/`403` refusals.
3. **DOM-XSS Prevention:** `FormsTimedAutosave.setMessageDivs` uses `innerText` exclusively; `bc-private-billing-statements.js` uses `addEventListener` and `URLSearchParams`.

---

## Acceptance Criteria

1. All Java files compile cleanly on Java 25 (`mvn -B -ntp -o test-compile`) and all JSPs compile cleanly under `mvn -B -ntp -o compile -Pjspc` with zero Checkstyle/SpotBugs/encoder-null-safety findings.
2. Untouched suites pass 100% offline:
   - `Batch8b2CharacterizationTest`
   - `NoteManagerUnitTest`
   - `DiabetesFlowsheetNeurologicalExamUnitTest`
   - `ShippedFlowsheetRuleTextGoldenUnitTest`
   - `BcCompatibilityRoutesUnitTest` & `BcBillingProvinceGuardUnitTest`
   - `OceanEReferralAttachmentUtilUnitTest`
3. Refreshed clean-room test suites pass 100%:
   - `src/test/javascript/forms-timed-autosave-cleanroom.test.js` (explicitly testing a minimal Node VM context **without `window`** where bare `setInterval` and `xhr.addEventListener('load'|'error'|'abort'|'timeout', ...)` are exercised, plus `{ formId: data.newFormId }`, dual `URLSearchParams` vs `FormData` encoding, single-flight guard, concurrent-edit dirty preservation, and strict JSON schema rejection!)
   - `BcPrivateBillingCleanRoomUnitTest` (updated for `#carlos-bc-provider-filter`, `#carlos-bc-bill-to-clinic`, `#carlos-bc-print-selected`, `#carlos-bc-select-all`, `.carlos-bc-statement-checkbox`, and rendering `billingPreferences.jsp` / `billReceipt.jsp`!)
   - `OceanEReferralAndNoteManagerCleanRoomUnitTest`, `DiabetesQueensFlowsheetCleanRoomUnitTest` (explicitly asserting `DRCO` → `"Drug Coverage"`), and `RourkeBatch8b2CleanRoomUnitTest` (explicitly verifying single-encoded `forJavaScriptAttribute` on apostrophe/quote section names in `FormRourkeDiscussionRadioSelect`!).
