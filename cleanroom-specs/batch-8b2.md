# Clean-Room Specification — Batch 8b2 (BC Private Billing & Payee/Clinic Display, Rourke WELL Port, Ocean eReferral Attachment Cluster, Diabetes CDM Flowsheet, and Indivica JSP/CSS Hygiene & Icon Swaps)

- **Batch ID:** `8b2` (PR #4 — `release/2026.08` Option B Clean-Room Re-engineering)
- **Standard:** IEEE 830 Software Requirements Specification (Canadian *Delrina* / *Cinar* / *CCH* AFC Compliant)
- **Target License:** `GPL-2.0-or-later` (standard CARLOS EMR copyright header on all new and rewritten files)

---

## 1. Scope & Purpose

This specification defines the pure behavioral requirements and external interoperability contracts for Batch `8b2`, organized into five cohesive functional clusters:

1. **Cluster 1 — BC Private Billing Workflow, GST Reporting, and Invoice Payee/Clinic Display:**
   - Replace the excised Tier C BC private billing controller, persistence layer, and view model with freshly designed CARLOS Struts 7 MVC action, read-only JPA repository, and immutable Java 25 `record` DTOs under `io.github.carlos_emr.carlos.billings.ca.bc.privateBilling`.
   - Rewrite `WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp` and `WEB-INF/jsp/billing/CA/BC/privateBilling/printPreview.jsp` with zero Java scriptlets, full context-aware OWASP encoding, defense-in-depth privilege checks, and externalized CSP-safe JavaScript.
   - Re-implement Tier B `io.github.carlos_emr.carlos.billings.ca.bc.administration.GstReport`.
   - Restore the excised payee/clinic preview and display blocks inside `WEB-INF/jsp/billing/CA/BC/billingPreferences.jsp` and `WEB-INF/jsp/billing/CA/BC/billReceipt.jsp` via a clean shared BC payee/clinic display resolver, restoring the missing `GPL-2.0-or-later` header on `billingPreferences.jsp`.
2. **Cluster 2 — Rourke Baby Record 2017/2020 Support (6 files):**
   - Re-implement Tier B custom JSP tag `io.github.carlos_emr.carlos.form.pageUtil.tagLib.FormRourkeDiscussionRadioSelect` and Jakarta EE 3.0 tag library descriptor `WEB-INF/rourke-tag.tld`.
   - Re-implement `share/javascript/forms/forms-timed-autosave.js` (`FormsTimedAutosave` browser autosave controller).
   - Re-implement Tier B JPA embeddable primary key `io.github.carlos_emr.carlos.form.model.FormValuePK`.
   - Re-implement Tier B field-name constant tables `FormRourke2017Constants` and `FormRourke2020Constants` mechanically from untouched Rourke 2017/2020 JSP and JRXML templates.
3. **Cluster 3 — Ocean eReferral Attachment Queue & CPP Note Manager (8 files):**
   - Re-implement Tier B JPA entities `EReferAttachment`, `EReferAttachmentData`, and `EReferAttachmentDataCompositeKey` (`io.github.carlos_emr.carlos.commn.model`).
   - Re-implement Tier B repository interface `EReferAttachmentDao` alongside a freshly named Tier C `@Repository` JPA implementation under `io.github.carlos_emr.carlos.commn.dao`.
   - Re-implement Tier B utility `io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachmentUtil`.
   - Create a freshly named Tier C Struts 7 action mapped to route `encounter/eRefer` in `struts-encounter.xml` for Ocean eReferral attachment queueing and consultation attachment editing.
   - Re-implement Tier B `@Service` `io.github.carlos_emr.carlos.managers.NoteManager` for CPP note retrieval and `NoteTo1` transfer-object mapping without PHI logging.
4. **Cluster 4 — Clinical Diabetes CDM Indicators Flowsheet:**
   - Author `src/main/resources/oscar/encounter/oscarMeasurements/flowsheets/diabetesQueensFlowsheet.xml` expressing Ontario Chronic Disease Management (CDM) diabetes measurement types, clinical guidelines, target rules, and OMD DE16.066 foot-exam definitions.
5. **Cluster 5 — Small JSP/CSS Hygiene Blocks & Deleted Binary Asset Caller Swaps:**
   - Restore the `<select name="xml_p_nbr">` clinic-number dropdown block inside `WEB-INF/jsp/admin/provideraddarecordhtm.jsp` and `WEB-INF/jsp/admin/providerupdateprovider.jsp` with OWASP encoding.
   - Restore clean `.multiPage` visual badge CSS rules inside `WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp`, `WEB-INF/jsp/documentManager/incomingDocs.jsp`, and `css/showDocument.css`.
   - Replace excised binary icon/GIF references (`101.png`, `DMSLoader.gif`, `loader.gif`) with clean inline SVG icons or Bootstrap/CSS loading indicators in seven untouched caller files (`FlowsheetManager.jsp`, `FlowsheetEditor.jsp`, `FlowsheetItemEditor.jsp`, `ChartNotes.jsp`, `CoverPage.jsp`, `manageFaxes.js`, `editControl2.js`).

---

## 2. External Contracts

### 2.1 Cluster 1 — BC Private Billing, `GstReport`, and BC Payee/Clinic Display

- **Spring component scan:** `spring_jpa.xml` scans `io.github.carlos_emr.carlos.billings.ca.bc.privateBilling`; new clean-room repository/service/action beans placed in this package are automatically discovered.
- **Preserved untouched view-gate routes (DO NOT modify or break):**
  - `billing/CA/BC/privateBilling/ViewStatement` (`ViewPrivateBillingStatement2Action` → `/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp`), tested by `BcCompatibilityRoutesUnitTest` and `BcBillingProvinceGuardUnitTest`. Returns `SUCCESS` when request attribute `bills` is non-null; otherwise redirects to `/billing/CA/BC/reprocessBill?showPRIV=show[&providerview=...]`.
  - `billing/CA/BC/privateBilling/PrintPreview` (`ViewPrivateBillingPrintPreview2Action` → `/WEB-INF/jsp/billing/CA/BC/privateBilling/printPreview.jsp`), tested by `BcCompatibilityRoutesUnitTest`. Returns `SUCCESS` when request attribute `patientBills` is non-null; otherwise redirects to `/billing/CA/BC/reprocessBill?showPRIV=show[&providerview=...]`.
- **Clean-room Struts 7 action routes (`struts-billing.xml`):**
  - Expose freshly named Struts 7 action routes (for example, `billing/CA/BC/privateBilling/Statements` for the statement list and `billing/CA/BC/privateBilling/StatementPreview` for the print preview, or a unified action route under `billing/CA/BC/privateBilling/` with explicit mode/method dispatch) backed by a freshly named non-`final` prototype Struts 7 `*2Action` class (e.g., `BcPrivateBillingStatement2Action`).
  - Query parameters:
    - Statement list view: optional `providerId` (blank, null, or `"%"` selects all providers).
    - Print preview view: `billIds` (JSON array of objects containing `demographicNumber` and `recipientId`) and optional `billToClinic` (`"true"` / `"false"`).
  - Request attributes populated for JSP rendering:
    - For `viewStatement.jsp`: `providers` (`List<Provider>`), `providerId` (`String`), `bills` (list of clean immutable statement-summary DTOs).
    - For `printPreview.jsp`: `date` (formatted statement date string), `billToClinic` (`boolean`), `billIds` (sanitized/canonical JSON string), `patientBills` (list of clean immutable patient-statement preview DTOs containing patient details, recipient info, clinic details, invoice line items, pre-computed financial totals, and resolved payee/clinic display text).
  - External link from `viewStatement.jsp`: clicking a patient's item count opens `/billing/CA/BC/reprocessBill?showPRIV=show&providerview=ALL&verCode=V03&Submit=Create+Report&xml_vdate=&xml_appointment_date=&demographicNo=<id>&filterPatient=true&submitted=yes`.
  - Message bundle key used by `viewStatement.jsp`: `admin.admin.PrivateBillingStatement`.
- **Database tables (Tier A read-only schema):** `bill_recipients`, `billing`, `billingmaster`, `billing_history`, `billingservice`, `demographic`, `provider`, `clinic`.
- **`GstReport` (Tier B):**
  - Class: `public class io.github.carlos_emr.carlos.billings.ca.bc.administration.GstReport`
  - Public no-argument constructor (required by untouched `WEB-INF/jsp/billing/CA/BC/adjustBill.jsp`).
  - Public methods:
    - `public Vector<Properties> getGST(LoggedInInfo loggedInInfo, String[] providerNos, String startDate, String endDate)`
    - `public String getGstFlag(String code, String date)`
- **BC Payee & Clinic Display (`billingPreferences.jsp`, `billReceipt.jsp`, `printPreview.jsp`):**
  - Reads provider preference via `BillingPreferenceDao`, provider properties via `PropertyDao` (`Property.PROPERTY_KEY.invoice_payee_info` and `Property.PROPERTY_KEY.invoice_payee_display_clinic`), system preferences via `SystemPreferencesDao` (`SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_use_custom_clinic_info` and `invoice_custom_clinic_info`), provider lookup via `ProviderDao`, and clinic contact fields via `ClinicData`.
  - `billReceipt.jsp` preserves element IDs `#Phone` and `#Fax` and renders `billingViewBean.defaultPayeeInfo` with multi-line line breaks preserved.

### 2.2 Cluster 2 — Rourke WELL Port (6 Files)

- **`FormRourkeDiscussionRadioSelect` (Tier B) + `WEB-INF/rourke-tag.tld`:**
  - Class: `public class io.github.carlos_emr.carlos.form.pageUtil.tagLib.FormRourkeDiscussionRadioSelect extends jakarta.servlet.jsp.tagext.TagSupport`
  - TLD (`WEB-INF/rourke-tag.tld`): Jakarta EE 3.0 XML Schema (`version="3.0"`), `<short-name>rourke</short-name>`, tag `<name>discussionRadioSelect</name>`, `<body-content>empty</body-content>`, declaring four attributes:
    - `sectionName` (`java.lang.String`, required, `rtexprvalue=true`)
    - `formProperties` (`java.util.Properties`, required, `rtexprvalue=true`)
    - `showNoOption` (`java.lang.Boolean`, optional, `rtexprvalue=true`, matching `setShowNoOption(Boolean)`)
    - Optional `NotDiscussed` boolean attribute (`java.lang.Boolean`, optional, `rtexprvalue=true`, exact attribute name derived from the Tier B ABI setter `setShowNotDiscussedOption(Boolean)` and untouched Rourke 2017/2020 JSP invocations)
  - Invoked by untouched `formrourke2017p1..4.jsp` and `formRourke2020p1..4.jsp`, which declare `<%@ taglib uri="/WEB-INF/rourke-tag.tld" prefix="rourke" %>` and define client-side JS callback `onCheck(element, sectionName)`.
- **`share/javascript/forms/forms-timed-autosave.js`:**
  - Exposes global class `FormsTimedAutosave` loaded by `formrourke2017complete.jsp` and `formrourke2020complete.jsp`, and verified by `scripts/forms-timed-autosave.test.js`.
  - Constructor signature: `new FormsTimedAutosave(formId, autosaveInterval, saveEndpointUrl, validationMethod, validationFailedMessage, messageDivName, promptSaveOnClose = false)`.
  - Required public methods: `timerIncrement()`, `saveForm()`, `sendRequest()`, `promptSaveBeforeClose(event)`, `setMessageDivs(message)`, `setChangedFalse()`.
- **`FormValuePK` (Tier B):**
  - `@Embeddable public class io.github.carlos_emr.carlos.form.model.FormValuePK implements Serializable`
  - Composite key for `FormBooleanValue` (`form_boolean_value` table), mapping columns `form_name` (`String formName`), `form_id` (`Integer formId`), and `field_name` (`String fieldName`).
  - Constructors: no-arg and `(String formName, Integer formId, String fieldName)`.
  - Getters/setters for all three properties, plus `equals(Object)` and `hashCode()`.
- **`FormRourke2017Constants` & `FormRourke2020Constants` (Tier B):**
  - Package: `io.github.carlos_emr.carlos.form.model`; private constructor.
  - Public static final constants:
    - `BOOLEAN_FIELD_SUFFIXES = {"", "Ok", "OkConcerns", "No", "NotDiscussed"}`
    - `BOOLEAN_FIELD_NAMES` (`String[]`) consumed by untouched `FormRourke2017` and `FormRourke2020` to persist/load boolean fields via `FormBooleanValueDao`.

### 2.3 Cluster 3 — Ocean eReferral Attachment Cluster (8 Files)

- **Tier B JPA Entities (`io.github.carlos_emr.carlos.commn.model`):**
  - `EReferAttachment extends AbstractModel<Integer>` mapped to table `erefer_attachment`:
    - `id` (`@Id @GeneratedValue(strategy = GenerationType.IDENTITY)`, `Integer`)
    - `demographicNo` (`demographic_no`, `Integer`)
    - `created` (`created`, `Date`)
    - `archived` (`archived`, `boolean`, default `false`)
    - `attachments` (`@OneToMany(cascade = CascadeType.PERSIST) @JoinColumn(name = "erefer_attachment_id", referencedColumnName = "id")`, `List<EReferAttachmentData>`)
    - Constructors: no-arg and `(Integer demographicNo)` initializing `created` to current timestamp; standard getters/setters.
  - `EReferAttachmentData extends AbstractModel<EReferAttachmentDataCompositeKey>` mapped to table `erefer_attachment_data` with `@IdClass(EReferAttachmentDataCompositeKey.class)`:
    - Preserves the exact three `@Id` properties declared on the Tier B ABI stub (`EReferAttachmentData` and `EReferAttachmentDataCompositeKey`): the `@ManyToOne @JoinColumn(name = "erefer_attachment_id", referencedColumnName = "id")` parent `EReferAttachment` reference, `labId` (`lab_id`, `Integer`), and `labType` (`lab_type`, `String`), together with standard getters/setters matching `EReferAttachmentDataDaoImpl` JPQL navigation.
    - Constructors: no-arg and 3-arg `(EReferAttachment parent, Integer labId, String labType)`.
    - `getId()` returns `new EReferAttachmentDataCompositeKey(...)` from the three `@Id` fields.
  - `EReferAttachmentDataCompositeKey implements Serializable`:
    - Matches the three `@Id` property names/types of `EReferAttachmentData`; no-arg and 3-arg constructors; null-safe `equals(Object)` and `hashCode()`.
- **Tier B Repository Interface & Fresh Tier C Implementation (`io.github.carlos_emr.carlos.commn.dao`):**
  - Interface `EReferAttachmentDao extends AbstractDao<EReferAttachment>`:
    - `EReferAttachment getRecentByDemographic(Integer demographicNo, Date expiry)`
    - `EReferAttachment lockRecentByDemographic(Integer demographicNo, Date expiry)`
    - `void appendRecent(Integer demographicNo, Date expiry, int documentId, String type)`
  - Freshly named non-`final` `@Repository` implementation (e.g., `JpaEReferAttachmentDao extends AbstractDaoImpl<EReferAttachment> implements EReferAttachmentDao`) discovered by Spring component scanning.
- **Tier B Utility (`io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachmentUtil`):**
  - Private constructor; static methods invoked by untouched `DocumentAttach` and `ConsultationHrmAttachmentPersister`:
    - `public static void attachOceanEReferralConsult(String documentId, Integer demographicNo, String type)`
    - `public static void detachOceanEReferralConsult(String docId, Integer demographicNo, String type)`
- **Struts 7 Route `encounter/eRefer` (`struts-encounter.xml`):**
  - Mapped to a freshly named non-`final` Spring prototype Struts 7 `*2Action` class (e.g., `OceanEReferralAttachment2Action`) under `io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil`.
  - Called via `POST` from untouched `js/custom/ocean/conreq.js` with query/form parameters `method` (`attachOceanEReferralConsult` or `editOceanEReferralConsult`), `demographicNo`, `documents` (pipe-delimited type-prefixed IDs), and (for edit) `requestId`.
  - Returns `ActionSupport.NONE` on all code paths; writes HTTP status codes (`200`, `400`, `403`, `405`) and optional `text/plain; charset=UTF-8` numeric attachment-batch ID directly to `HttpServletResponse`.
- **`NoteManager` (Tier B — `io.github.carlos_emr.carlos.managers.NoteManager`):**
  - `@Service` Spring bean injected into untouched `DemographicService`.
  - Public methods:
    - `public List<NoteTo1> getCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo)`
    - `public List<NoteTo1> getActiveCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo)`
    - `public List<NoteTo1> getActiveCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo, String[] newCppCodes)`
    - `public NoteTo1 convertNote(LoggedInInfo loggedInInfo, CaseManagementNote caseManagementNote)`
    - `public boolean isCppCode(CaseManagementIssue cme)`
    - `public String[] getIssueIds(String[] newCppCodes)`

### 2.4 Cluster 4 — `diabetesQueensFlowsheet.xml`

- **Resource path:** `src/main/resources/oscar/encounter/oscarMeasurements/flowsheets/diabetesQueensFlowsheet.xml` (registered in `applicationContext.xml` and referenced by `EctDisplayMeasurements2Action` via flowsheet name `"diab3"`).
- **Decision-support rule files referenced:** `diab.drl` (flowsheet-level) and `diab-BP.drl` (BP item-level).
- **Test contracts:**
  - `DiabetesFlowsheetNeurologicalExamUnitTest`: validates OMD DE16.066 neurological exam items (`FTLS` and `NRTF`).
  - `ShippedFlowsheetRuleTextGoldenUnitTest`: validates generated Drools target-color rule text for `A1C`, `HYPE`, `BMI`, `LDL`, `TCHD`, and `ACR` against `src/test/resources/flowsheet/shipped-rule-text.golden.txt`.

### 2.5 Cluster 5 — Tiny Hygiene Blocks & 7 Icon/GIF Caller Swaps

- **Clinic NBR dropdown:** Inside `provideraddarecordhtm.jsp` and `providerupdateprovider.jsp` when `rma_enabled` is active, `<select name="xml_p_nbr">` populated from `ClinicNbrDao.findAll()`.
- **`.multiPage` badge styling:** Styled consistently in `MultiPageDocDisplay.jsp`, `incomingDocs.jsp`, and `css/showDocument.css`.
- **Deleted binary asset callers:** Seven untouched files under `src/main/webapp/` must no longer reference deleted `/images/icons/101.png`, `/images/DMSLoader.gif`, or `/images/loader.gif`:
  1. `WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetManager.jsp`
  2. `WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetEditor.jsp`
  3. `WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetItemEditor.jsp`
  4. `WEB-INF/jsp/casemgmt/ChartNotes.jsp`
  5. `WEB-INF/jsp/fax/CoverPage.jsp`
  6. `js/manageFaxes.js`
  7. `WEB-INF/eform-assets/editControl2.js`

---

## 3. Behavioral Requirements

### 3.1 Cluster 1 — BC Private Billing, `GstReport`, and Payee/Clinic Display

1. **BC Private Billing Repository & Service Layer:**
   - Implement a read-only `@Repository @Transactional(readOnly = true)` DAO extending `AbstractJpaDao` using parameterized JPA/native queries (zero string concatenation) against the Tier A BC billing schema:
     - **Statement Summary Query (`providerId`):** Return unpaid private billing summaries grouped by patient (`billing.demographic_no`) and recipient (`bill_recipients.name`), joining `billing` with `billingmaster` (on `billing_no`), `bill_recipients` (left join on `billing_no`), and `billing_history` (on `billingmaster_no`). Restrict to private billing (`billing.billingtype = 'PRI'`), non-archived status (`billing.status != 'A'`), and unpaid/private billingmaster status (`billingmaster.billingstatus = 'P'`). When `providerId` is provided and neither blank nor `"%"`, filter by `billing.provider_no = :providerId`. Aggregate item count, total balance (amount minus payments received), billing status, recipient ID/name, patient demographic number/name, and provider number, ordered by most recent `billing_date` descending.
     - **Statement Line-Items Query (`demographicNo`, `recipientId`):** Return all unpaid private billing line items (`billingtype = 'PRI'`, `billingmaster.billingstatus = 'P'`) for the specified patient and recipient (when `recipientId` is empty/null, match rows without a separate third-party recipient record), joining `billing`, `billingmaster`, `billingservice` (for service code description), and `billing_history` (for payment amounts received), ordered by `billing_date` descending and `billing_no` descending.
     - **Recipient Lookup (`recipientId`):** Retrieve recipient name and mailing address (`address`, `city`, `province`, `postal`) from `bill_recipients` by primary key.
   - Use immutable Java 25 `record` DTOs for statement summary rows, invoice line items, recipient details, financial totals, and patient print-preview payloads. Pre-resolve provider display names, clinic details, and payee display strings in Java before forwarding to JSPs (NEVER invoke `SpringUtils.getBean` inside a JSP!).
2. **BC Private Billing Struts 7 Action:**
   - Enforce `_billing` read (`"r"`) privilege via `SecurityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)` (throwing `SecurityException("missing required sec object (_billing)")` if denied) AND enforce BC province via `BcBillingRequestGuards.requireBcProvince(response)` (returning 404 and `NONE` on non-BC deployments).
   - **List mode:** Normalize `providerId` (defaulting null/blank to `"%"`), load active providers via `ProviderDao`, fetch summary DTOs from the repository, populate request attributes (`providers`, `providerId`, `bills`), and return the result forwarding to `viewStatement.jsp`.
   - **Print preview mode:** Parse `billIds` strictly with Jackson (`ObjectMapper`) into a list of typed `(demographicNumber, recipientId)` pairs; reject missing, malformed, or non-integer inputs with HTTP `400 Bad Request`. Parse `billToClinic` as a boolean. For each requested pair, verify patient-record read access (`SecurityInfoManager.isAllowedAccessToPatientRecord`) if enabled, load demographic record, recipient info (falling back to the patient's own name/address when `recipientId` is blank/absent), clinic contact details, line items, and compute exact `BigDecimal` totals:
     - `subtotal` = sum of `(lineAmount - lineGst)`
     - `totalGst` = sum of `lineGst`
     - `grandTotal` = sum of `lineAmount`
     - `totalPayments` = sum of `lineReceived`
     - `refunds` = `BigDecimal.ZERO`
     - `balance` = `grandTotal - totalPayments`
     Populate `date` (current date formatted `yyyy-MM-dd`), `billToClinic`, canonical JSON `billIds`, and `patientBills`, then return the result forwarding to `printPreview.jsp`.
3. **Clean-Room `viewStatement.jsp` & `printPreview.jsp`:**
   - **Zero scriptlets** (`<% ... %>` completely eliminated); JSTL + EL + `<carlos:encode>` / `${carlos:forHtml(...)}` / `${carlos:forHtmlAttribute(...)}` only.
   - Both pages include `<security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_billing" rights="r" reverse="true"><c:redirect url="/securityError?type=_billing"/></security:oscarSec>` as defense-in-depth.
   - `viewStatement.jsp`:
     - Renders title & heading from `admin.admin.PrivateBillingStatement`.
     - Controls: provider filter dropdown (`#providerList`, including an `"All Providers"` `"%"` option), `"Bill To Clinic"` checkbox (`#cbBillToClinic`), `"Print Selected"` button (`#btnPrintSelected`), master select-all checkbox (`#master`), and per-row `.case` checkboxes storing `data-demographic-no` and `data-recipient-id` attributes.
     - Status rows styled via clean semantic Bootstrap/CSS classes (distinct visual cues for billed `B`, overdue/open `O`, deleted/draft `D`, and default states) without copying third-party color palettes.
     - Displays formatted `en_CA` currency balance, item count link opening `/billing/CA/BC/reprocessBill?...`, and per-row Print button.
     - All click/change event handlers live in a clean external/non-inline `<script>` using `addEventListener`, `URLSearchParams`, and the new clean-room Struts 7 action URLs.
   - `printPreview.jsp`:
     - Non-printing toolbar (`@media print { .no-print { display: none; } }`) with Print (`window.print()`), Go Back (navigating to clean list route), and Bill To Clinic checkbox (reloading clean preview route with toggled `billToClinic` and safely retrieved `billIds` from a `data-bill-ids` HTML attribute via `dataset` — NEVER interpolating raw JSON into a JavaScript string literal!).
     - One printable page per entry in `patientBills` (CSS `page-break-after: always` except last) displaying clinic header, Billing To block, Patient block (name, address, DOB), 9-column invoice line-item table (`Invoice`, `Date`, `Practitioner`, `GST #`, `Service Code`, `Description`, `GST Amount`, `Amount`, `Received`), payee & clinic payment instructions (with `white-space: pre-line`), financial summary (`Subtotal`, `Total GST`, `Total`, `Payments`, `Refunds`, `Balance`), optional printable comment textarea, and confidentiality notice.
4. **`GstReport`:**
   - `getGST(LoggedInInfo loggedInInfo, String[] providerNos, String startDate, String endDate)`:
     - Returns an initialized `Vector<Properties>`.
     - When `providerNos` is null or empty, returns an empty `Vector<Properties>`.
     - Converts `startDate` and `endDate` via `ConversionUtils.fromDateString(...)` into a `DateRange` and queries `BillingDao.findProviderBillingsWithGst(providerNos, dateRange)`.
     - For each `(Billingmaster, Billing)` pair returned, creates a `Properties` instance populated with:
       - `"billNo"`: `String.valueOf(billing.getId())`
       - `"date"`: `ConversionUtils.toDateString(billing.getBillingDate())`
       - `"demographic_no"`: `String.valueOf(billing.getDemographicNo())`
       - `"name"`: `demo.getFirstName() + " " + demo.getLastName()` when `DemographicManager.getDemographic(loggedInInfo, billing.getDemographicNo())` is non-null
       - `"providerName"`: `provider.getFullName()` when `ProviderDao.getProvider(billing.getProviderNo())` is non-null
       - `"total"`: `billingmaster.getBillAmount()`
   - `getGstFlag(String code, String date)`:
     - Queries `BillingServiceDao.findGst(code, ConversionUtils.fromDateString(date))`.
     - If non-empty, returns `ConversionUtils.toBoolString(first.getGstFlag())`; otherwise returns `""`.
5. **Shared BC Invoice Payee & Clinic Display Resolver (`billingPreferences.jsp`, `billReceipt.jsp`, `printPreview.jsp`):**
   - **Payee text resolution for a `BillingPreference` and `providerNo`:**
     - If `BillingPreference` is null or `defaultPayeeNo` equals `"NONE"` → empty string.
     - If `defaultPayeeNo` equals `"CUSTOM"` → first non-null value from `PropertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_info, providerNo)` (empty string if none).
     - Otherwise → look up `Provider` via `ProviderDao.getProvider(defaultPayeeNo)`: if found, return formatted provider name (`firstName + " " + lastName` for preferences preview; `"Dr. " + firstName + " " + lastName` for private-billing statement printouts; `billReceipt.jsp` renders `billingViewBean.defaultPayeeInfo`).
   - **Clinic info display toggle:**
     - Retrieve `PropertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_display_clinic, providerNo)`.
     - Display clinic info beneath the payee block when the property list is empty (default-enabled policy) OR `PropertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.invoice_payee_display_clinic, providerNo)` is `true`.
   - **Custom vs. default clinic text:**
     - Query `SystemPreferencesDao.findPreferenceByName(SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_use_custom_clinic_info)`.
     - When this preference is present and enabled (truthy / `"true"` / non-blank active flag per existing `SystemPreferences.getValueAsBoolean()` semantics — note: check null-safely whether custom clinic info is active), load `SystemPreferencesDao.findPreferenceByName(SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_custom_clinic_info)` and render its HTML-encoded value with CSS `white-space: pre-line` (never crashing if the preference row is null).
     - Otherwise, render default `ClinicData` fields: clinic name, `"address, city, province postal"`, first pipe-delimited (`|`) phone segment (or `clinicPhone`), and first pipe-delimited fax segment (or `clinicFax`).
   - Restore the standard CARLOS `GPL-2.0-or-later` JSP copyright comment at the top of `billingPreferences.jsp`.
   - In `billReceipt.jsp`, define a clean CSS class applying `white-space: pre-line` for multi-line payee/clinic blocks and render all values through `<carlos:encode>` while retaining `#Phone` and `#Fax` IDs.

### 3.2 Cluster 2 — Rourke WELL Port (6 Files)

1. **`FormRourkeDiscussionRadioSelect` & `WEB-INF/rourke-tag.tld`:**
   - `doStartTag()` writes `<td>` cells to `pageContext.getOut()` for Rourke discussion radio groups and returns `SKIP_BODY`:
     - Always writes the `"Ok"` cell and `"OkConcerns"` cell.
     - For `"No"` (`showNoOption`): if `null` → writes `<td>&nbsp;</td>`; if `Boolean.TRUE` → writes the `"No"` radio cell; if `Boolean.FALSE` → writes nothing.
     - For `"NotDiscussed"` (configured via `setShowNotDiscussedOption(Boolean)`): if `null` → writes `<td>&nbsp;</td>`; if `Boolean.TRUE` → writes the `"NotDiscussed"` radio cell; if `Boolean.FALSE` → writes nothing.
   - Each radio cell emits:
     `<td valign="top"><input type="radio" id="<htmlAttr(sectionName)><Suffix>" name="<htmlAttr(sectionName)><Suffix>" onclick="onCheck(this,'<jsAttr(sectionName)>')"[ checked="checked"]></td>`
     using `SafeEncode.forHtmlAttribute(...)` for `id`/`name` and `SafeEncode.forJavaScriptAttribute(...)` for the `onCheck` argument.
   - **Checked-state evaluation (XSS-safe):** Inspect `formProperties.getProperty(sectionName + suffix)` (null-safe). NEVER interpolate the raw property string into HTML! Emit literal ` checked="checked"` if and only if the property value is non-blank and indicates a checked state (contains `"checked"` case-insensitively, or equals `"true"` / `"on"` / `"1"` case-insensitively).
   - Reset both optional Boolean tag attributes (backing `setShowNoOption` and `setShowNotDiscussedOption`) back to `null` safely across tag pooling lifecycles (e.g., in `doEndTag()` or `release()`). Handle `IOException` cleanly without logging PHI.
2. **`share/javascript/forms/forms-timed-autosave.js` (`FormsTimedAutosave`):**
   - **State & Event Wiring in Constructor:**
     - Store `formElement = document.getElementById(formId)`, `autosaveInterval`, `saveEndpointUrl`, `validationMethod`, `validationFailedMessage`, `messageDivName`, `idleTime = 0`, `changed = false`, `saving = false`, `changeVersion = 0`, `lastSavedTime = ''`.
     - Start `window.setInterval(() => this.timerIncrement(), autosaveInterval)`.
     - Attach form listeners on `'input'`, `'change'`, and `'keydown'`: each increments `this.changeVersion += 1` and sets `this.changed = true` (handling keyboard typing, selections, and mouse paste/cut/drop immediately).
     - Attach `'dataChanged'` listener on `formElement` resetting `this.idleTime = 0`.
     - If `promptSaveOnClose` is truthy, bind `window.addEventListener('beforeunload', (event) => this.promptSaveBeforeClose(event))`.
   - **`promptSaveBeforeClose(event)`:** When `this.changed` is true, call `event.preventDefault()` and set `event.returnValue = true`.
   - **`timerIncrement()`:** Increment `this.idleTime += 1`; if `this.idleTime > 1 && this.changed`, invoke `this.saveForm()`.
   - **`saveForm()`:** Call `this.validationMethod()`. If truthy, invoke `this.sendRequest()`. If falsy, call `this.setMessageDivs(...)` with `this.validationFailedMessage` (appending last saved timestamp if `lastSavedTime` is non-empty).
   - **`sendRequest()`:**
     - Single-flight guard: if `this.saving` is true, return immediately without opening a second request.
     - Set `this.saving = true` and snapshot `const sentVersion = this.changeVersion`.
     - Build `const formData = new FormData(this.formElement)` and append `formData.append('submit', 'autosaveAjax')`.
     - Open `POST` `XMLHttpRequest` to `this.saveEndpointUrl` with `xhr.timeout = 60000`.
     - **Dual Payload Encoding:** Inspect all entries of `formData`. If ANY value is not a `string` (such as a `File` or `Blob`), send `formData` directly without manually setting `Content-Type` (so the browser emits `multipart/form-data` with boundary). If ALL values are strings, set `Content-Type: application/x-www-form-urlencoded;charset=UTF-8` and send `new URLSearchParams(formData).toString()` (avoiding servlet multipart part-count limits on 1,400+ Rourke fields while preserving duplicate keys and Unicode).
     - **Strict Response Validation (`load` handler):**
       - Treat as success ONLY when `xhr.status >= 200 && xhr.status < 300`, `xhr.responseText` parses as a non-null JSON object, `data.success === true`, `Number.isSafeInteger(data.newFormId) && data.newFormId > 0`, `typeof data.newNewUrl === 'string' && data.newNewUrl.trim().length > 0`, and `typeof data.formAutosaveDate === 'string' && data.formAutosaveDate.trim().length > 0`.
       - On success: call `window.history.replaceState({ fromId: data.newFormId }, '', data.newNewUrl)`, update `this.lastSavedTime = data.formAutosaveDate`, set `this.changed = (this.changeVersion !== sentVersion)` (so edits made while the request was in flight remain dirty!), clear `this.saving = false`, and update message divs via `setMessageDivs`: `"Autosaved at " + data.formAutosaveDate` (plus `". New changes are still unsaved."` if `this.changed` is still true).
       - On non-2xx status, invalid/HTML response, failed schema check, `error`, `abort`, or `timeout`: clear `this.saving = false`, keep `this.changed = true`, do NOT call `history.replaceState`, never throw uncaught exceptions, and call `setMessageDivs` with a clear status message containing `"still unsaved"` (mentioning last saved time if previously saved).
   - **`setMessageDivs(message)`:** Iterate over `document.getElementsByName(this.messageDivName)` and assign `el.innerText = message` (NEVER `innerHTML`).
   - **`setChangedFalse()`:** Set `this.changed = false` (invoked by explicit Save/Exit handlers in Rourke JSPs).
3. **`FormValuePK`:**
   - `@Embeddable` implementing `Serializable` with explicit `serialVersionUID`.
   - Column annotations: `@Column(name = "form_name") private String formName`, `@Column(name = "form_id") private Integer formId`, `@Column(name = "field_name") private String fieldName`.
   - No-arg and 3-arg constructors, all getters and setters, and null-safe `equals(Object)` / `hashCode()` using `Objects.equals` / `Objects.hash`.
4. **`FormRourke2017Constants` & `FormRourke2020Constants`:**
   - `BOOLEAN_FIELD_SUFFIXES = {"", "Ok", "OkConcerns", "No", "NotDiscussed"}`.
   - Derive `BOOLEAN_FIELD_NAMES` **mechanically** from the untouched templates in the clean workspace:
     - For `FormRourke2017Constants`: scan `WEB-INF/jsp/form/formrourke2017p1.jsp` through `formrourke2017p4.jsp` for every `rourke:discussionRadioSelect` `sectionName="..."` and every `<input>` of type `checkbox` or `radio` `name="..."`.
     - For `FormRourke2020Constants`: scan `WEB-INF/jsp/form/formRourke2020p1.jsp` through `formRourke2020p4.jsp` (same tags/inputs) AND cross-check boolean checkbox/radio `$P{pN_...}` parameters in untouched `oscar/form/rourke2020/page1.jrxml` through `page4.jrxml` so PDF report boolean keys are fully covered.
     - For each extracted name, strip any single trailing suffix in longest-first order (`"OkConcerns"`, `"NotDiscussed"`, `"Ok"`, `"No"`), exclude non-form-field UI control names if any, deduplicate, and sort **strictly alphabetically** (`String::compareTo`).

### 3.3 Cluster 3 — Ocean eReferral Attachment Cluster (8 Files)

1. **JPA Entities (`EReferAttachment`, `EReferAttachmentData`, `EReferAttachmentDataCompositeKey`):**
   - `EReferAttachment`: table `erefer_attachment`; `id` auto-generated `IDENTITY`; `demographicNo` (`demographic_no`); `created` (`created`, initialized to `new Date()` in `(Integer demographicNo)` ctor); `archived` (`archived`, default `false`); `attachments` (`@OneToMany(cascade = CascadeType.PERSIST) @JoinColumn(name = "erefer_attachment_id", referencedColumnName = "id")` `List<EReferAttachmentData>`).
   - `EReferAttachmentData`: table `erefer_attachment_data`; `@IdClass(EReferAttachmentDataCompositeKey.class)`; preserves the three `@Id` fields from the Tier B stub (`@ManyToOne @JoinColumn(name = "erefer_attachment_id", referencedColumnName = "id")` parent `EReferAttachment`, `@Column(name = "lab_id") Integer labId`, `@Column(name = "lab_type") String labType`), 3-arg constructor, standard getters/setters, and `getId()` returning the composite key.
   - `EReferAttachmentDataCompositeKey`: `Serializable` with explicit `serialVersionUID`, matching the three `@Id` properties, no-arg and 3-arg constructors, and null-safe `equals`/`hashCode` via `Objects.equals`/`Objects.hash`.
2. **`EReferAttachmentDao` & Clean-Room JPA Implementation (e.g., `JpaEReferAttachmentDao`):**
   - `getRecentByDemographic(Integer demographicNo, Date expiry)`: query the most recent (`ORDER BY created DESC, id DESC`, `setMaxResults(1)`) unarchived (`archived = false`) `EReferAttachment` for `demographicNo` where `created > expiry`. If found, eagerly initialize its `attachments` collection (`Hibernate.initialize(...)`) before returning; otherwise return `null`.
   - `lockRecentByDemographic(Integer demographicNo, Date expiry)`: identical query executed with `LockModeType.PESSIMISTIC_WRITE` so concurrent Ocean retrieval/consumption serializes cleanly. Eagerly initialize `attachments` if found; otherwise return `null`.
   - `@Transactional void appendRecent(Integer demographicNo, Date expiry, int documentId, String type)`: invoke `lockRecentByDemographic(demographicNo, expiry)`; if `null`, create `new EReferAttachment(demographicNo)` with a mutable `ArrayList<>()` and persist it; construct `new EReferAttachmentData(parent, documentId, type)`, add to parent's attachments list (if not already present), and persist/merge within the transaction.
3. **`OceanEReferralAttachmentUtil`:**
   - `attachOceanEReferralConsult(String documentId, Integer demographicNo, String type)`: compute 1-hour expiry (`Date.from(Instant.now().minus(Duration.ofHours(1)))`), parse `Integer.parseInt(documentId)`, resolve `EReferAttachmentDao` by interface via `SpringUtils.getBean(EReferAttachmentDao.class)`, and call `appendRecent(demographicNo, expiry, parsedDocId, type)`.
   - `detachOceanEReferralConsult(String docId, Integer demographicNo, String type)`: compute 1-hour expiry, resolve `EReferAttachmentDataDao` via `SpringUtils.getBean(EReferAttachmentDataDao.class)`, query `getRecentByDocumentId(Integer.parseInt(docId), type, demographicNo, expiry)` (strictly scoped to `demographicNo` so another patient's queued row can never be removed), and if non-null call `removeFromPendingQueue(data)`.
4. **Clean-Room Struts 7 Action for Route `encounter/eRefer` (e.g., `OceanEReferralAttachment2Action`):**
   - Non-`final` Spring `@Component @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)` extending `ActionSupport` with constructor injection of `transient` collaborators (`SecurityInfoManager`, `DocumentAttachmentManager`, `EReferAttachmentDao`, `AttachmentOwnershipService`).
   - **Strict execution order in `execute()`:**
     1. **HTTP Method Gate:** If `!"POST".equalsIgnoreCase(request.getMethod())`, set header `Allow: POST`, send status `405 Method Not Allowed`, and return `ActionSupport.NONE` BEFORE any privilege check or database access.
     2. **Role-Level Authorization Gate:** Verify `SecurityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, null)`; if false, throw `new SecurityException("missing required sec object (_con)")`.
     3. **Method Dispatch:** Read `method` parameter (case-insensitive): dispatch to attach handler (`"attachOceanEReferralConsult"`) or edit handler (`"editOceanEReferralConsult"`). Always return `ActionSupport.NONE`.
   - **Token Parsing & Validation (`documents` parameter):**
     - Split `documents` on literal pipe `|`, skipping empty segments.
     - Each non-empty token MUST match a single ASCII letter followed by 1 to 10 ASCII digits (`^[A-Za-z]\d{1,10}$`).
     - Map letter case-insensitively to `DocumentType`: `D` → `DOC`, `L` → `LAB`, `E` → `EFORM`, `H` → `HRM`, `F` → `FORM`.
     - Parse the digits strictly as a non-negative 32-bit `Integer` (overflowing `Integer.MAX_VALUE` or negative values MUST be rejected, including on `F` tokens!).
     - Unknown letter codes, malformed tokens, or integer overflow MUST abort with bare `400 Bad Request` (`Content-Length: 0`, `X-Content-Type-Options: nosniff`, empty body).
     - After validation, skip `FORM` (`F`) entries because Ocean eReferral does not accept form PDFs.
   - **Attach Flow (`attachOceanEReferralConsult`):**
     - If `demographicNo` or `documents` parameter is missing or blank, return `NONE` (no-op 200).
     - Parse `demographicNo` as integer (400 if malformed) and parse/validate `documents` tokens (400 if malformed).
     - Enforce patient-scoped authorization: BOTH `SecurityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo)` AND `SecurityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)`; if either fails, throw `new SecurityException("missing required sec object (_con)")`.
     - If no non-form attachments remain after parsing (e.g., only `F` tokens), return `NONE` (no-op 200 without DB writes).
     - Verify ownership via `AttachmentOwnershipService.allBelongToDemographic(attachmentsByType, demographicNo)`. If false, reject the ENTIRE request with bare `403 Forbidden` (`Content-Length: 0`, `X-Content-Type-Options: nosniff`, empty body — never reflecting IDs) and persist nothing.
     - Persist a new `EReferAttachment(demographicNo)` populated with child `EReferAttachmentData` rows via `EReferAttachmentDao.persist(...)`, then write `String.valueOf(saved.getId())` with `Content-Type: text/plain; charset=UTF-8` and `X-Content-Type-Options: nosniff`.
   - **Edit Flow (`editOceanEReferralConsult`):**
     - If `demographicNo`, `requestId`, or `documents` is missing or blank, return `NONE` (no-op 200).
     - Parse `demographicNo`, `requestId`, and `documents` strictly (400 if any malformed).
     - Enforce patient-scoped `_con` write AND `isAllowedAccessToPatientRecord` (throw `SecurityException("missing required sec object (_con)")` if denied).
     - Verify `AttachmentOwnershipService.consultationRequestBelongsToDemographic(requestId, demographicNo)`; if false, return bare `403 Forbidden` (`Content-Length: 0`, `X-Content-Type-Options: nosniff`).
     - Construct an `EnumMap<DocumentType, String[]>` covering `{DOC, LAB, EFORM, HRM}` (mapping each type's IDs to `String[]`, empty array when none) and call `DocumentAttachmentManager.verifyConsultAttachments(loggedInInfo, requestId, demographicNo, idStringsByType)` up-front before any persistence; catch `SecurityException` and respond with bare `403 Forbidden` without writing anything.
     - Invoke `DocumentAttachmentManager.attachToConsult(loggedInInfo, type, ids, providerNo, requestId, demographicNo, Boolean.TRUE)` for each type in `{DOC, LAB, EFORM, HRM}`.
5. **`NoteManager` (`@Service`):**
   - Autowired dependencies: `CaseManagementManager`, `CaseManagementNoteDAO`, `IssueDAO`.
   - `getCppNotes(LoggedInInfo, Integer demographicNo)`: fetch notes via `CaseManagementNoteDAO.findNotesByDemographicAndIssueCode(demographicNo, CppCode.toArray())` and map each via `convertNote`.
   - `getActiveCppNotes(LoggedInInfo, Integer demographicNo)`: delegate to `getActiveCppNotes(loggedInInfo, demographicNo, null)`.
   - `getActiveCppNotes(LoggedInInfo, Integer demographicNo, String[] newCppCodes)`: resolve `String[] issueIds = getIssueIds(newCppCodes)`, fetch via `CaseManagementNoteDAO.getActiveNotesByDemographic(String.valueOf(demographicNo), issueIds)`, and map each via `convertNote`.
   - `convertNote(LoggedInInfo, CaseManagementNote)`:
     - Map all 18 core `NoteTo1` fields: `noteId`, `isSigned`, `revision`, `observationDate`, `updateDate`, `providerName`, `providerNo`, `status`, `programName`, `roleName`, `uuid`, `hasHistory`, `locked`, `note`, `rxAnnotation`, `encounterType`, `position`, `appointmentNo`.
     - Initialize `cpp` to `false`.
     - Load extensions via `CaseManagementManager.getExtByNote(note.getId())` into `NoteExtTo1` (`noteId` + date fields via `getDateValueStr()` for `STARTDATE`, `RESOLUTIONDATE`, `PROCEDUREDATE`; value fields via `getValue()` for `AGEATONSET`, `TREATMENT`, `PROBLEMSTATUS`, `EXPOSUREDETAIL`, `RELATIONSHIP`, `LIFESTAGE`, `HIDECPP`, `PROBLEMDESC`).
     - Iterate `note.getIssues()`: set `cpp = true` if any issue satisfies `isCppCode(issue)`, concatenate issue codes with `", "` into `summaryCode`, and convert issues via `new CaseManagementIssueConverter().getAllAsTransferObjects(loggedInInfo, cmIssues)`.
   - `isCppCode(CaseManagementIssue)`: return `true` if `cme != null && cme.getIssue() != null` and `CppCode.toStringList().contains(cme.getIssue().getCode())` (case-sensitive).
   - `getIssueIds(String[] newCppCodes)`: select `newCppCodes` when non-null and non-empty else `CppCode.toArray()`, query `IssueDAO.findIssueByCode(...)`, and return `String[]` of `String.valueOf(issue.getId())`.

### 3.4 Cluster 4 — `diabetesQueensFlowsheet.xml`

1. **Root Structure & Indicators:**
   - Standard CARLOS `GPL-2.0-or-later` XML header comment (zero third-party or legacy author comments, zero stray quotes or typos).
   - Root element: `<flowsheet name="diab3" ds_rules="diab.drl" is_universal="true" display_name="CDM Indicators">`.
   - Indicators: `<indicator key="HIGH" colour="#800517" />` and `<indicator key="LOW" colour="#800517" />`.
2. **Clinical Headers & Measurement Items (Ontario CDM Diabetes Care):**
   - **Glycemic Control:** `A1C` (target `< 7.0%`, ruleset: `> 7` → `HIGH`, `< 2` → `HIGH`), `AHGM` (Anti-hyperglycemic medication), `INSL` (Insulin), `SMBG` (Self-monitoring blood glucose), `HYPE` (Hypoglycemic episodes, ruleset: `> 0` → `HIGH`), `HYPM` (Hypoglycemia management), `DTYP` (Diabetes type).
   - **Cardiovascular:** `BP` (guideline target `< 130/80` — correcting inverted `>` direction; `ds_rules="diab-BP.drl"`), `WT`, `HT`, `BMI` (target `18.5 - 24.9 kg/m2`, ruleset: `< 18.5` → `LOW`, `> 24.9` → `HIGH`), `WAIS`, `LDL` (target `< 2.0`, ruleset: `> 2` → `HIGH`), `TCHD` (target `< 4.0`, ruleset: `> 4` → `HIGH`), `LMED` (Lipid-lowering medication).
   - **Renal:** `AORA` (ACEi/ARB therapy), `ACR` (target `< 2.0 M : < 2.8 F`, ruleset: `isMale == true` & `> 2.0` → `HIGH`; `isFemale == true` & `> 2.8` → `HIGH`), `EGFR`.
   - **Eyes:** `EYEE` (Dilated eye exam), `RETI` (Retinopathy).
   - **Dental:** `DESM` (Dental exam).
   - **Neuropathy:** `EDGI`, `PANE`, `EDF`.
   - **Feet (OMD DE16.066 — exact pinned attributes):**
     - `FTE` (Foot exam)
     - `FTLS`: exact `display_name="Neurological exam: 10g monofilament"` and `guideline` text MUST NOT mention tuning fork.
     - `NRTF`: exact `display_name="Neurological exam: 128Hz tuning fork D1"`, `value_name="Normal"`, and corresponding `<measurement type="NRTF" typeDisplayName="Neurological exam: 128Hz tuning fork D1" typeDesc="Neurological exam: 128Hz tuning fork D1" measuringInstrc="128Hz tuning fork D1">` carrying a `<validationRule>` child (`Yes/No`).
   - **Psychosocial:** `DEPR`, `FICO`, `DRCO`, `OTCO`.
   - **Lifestyle:** `EDND`, `EDDD`, `EXE`, `SKST`, `POSK`, `MCCS`, `SUAB`, `CGSD`.
3. **Target Ruleset Order & Golden Compatibility:**
   - The six `<ruleset>` target-color definitions MUST appear in the exact clinical section order (`A1C`, `HYPE`, `BMI`, `LDL`, `TCHD`, `ACR`) with the exact numeric thresholds and indication keys above so generated Drools rule text matches `ShippedFlowsheetRuleTextGoldenUnitTest` byte-for-byte.
4. **Measurement Definitions & Validation Rules:**
   - Define `<measurement>` elements with valid `typeDesc` attributes (correcting any spelling defects such as `typeDesck` → `typeDesc`, `Anit-hypoglycemic` → `Anti-hyperglycemic`, `Compeleted` → `Completed`) and clinical `<validationRule>` definitions (`Yes/No` regex, `1|2` for `DTYP`, BP regex `[0-9]{2,3}/{1}[0-9]{2,3}`, and clinically appropriate numeric ranges for `A1C`, `FBS`, `FBPC`, `LDL`, `HDL`, `TCHD`, `TG`, `ACR`, `EGFR`, `SCR`, `AST`, `ALT`, `HYPE`, `HT`, `WT`, `BMI`, `WAIS`, `WHR`, `POSK`, `CRCL`, and `NRTF`).

### 3.5 Cluster 5 — Tiny Hygiene Blocks & 7 Untouched Icon/GIF Caller Swaps

1. **Clinic NBR `<select name="xml_p_nbr">` (`provideraddarecordhtm.jsp`, `providerupdateprovider.jsp`):**
   - Inside the existing `rma_enabled` conditional block, load entries via `ClinicNbrDao.findAll()`.
   - Render `<select name="xml_p_nbr">` with one `<option>` per `ClinicNbr` record:
     - `value` attribute encoded via `SafeEncode.forHtmlAttribute(nbr.getNbrValue())` (or `<carlos:encode ... context="htmlAttribute"/>`).
     - Option body encoded via `SafeEncode.forHtmlContent(nbr.getNbrValue() + " | " + nbr.getNbrString())`.
   - In `providerupdateprovider.jsp`, mark an option `selected="selected"` when the provider's stored `xml_p_nbr` value (extracted via `SxmlMisc.getXmlContent(provider.getComments(), "xml_p_nbr")`, null-coalesced to `""`) starts with a non-empty `nbr.getNbrValue()`.
2. **`.multiPage` Visual Badge Styling (`MultiPageDocDisplay.jsp`, `incomingDocs.jsp`, `showDocument.css`):**
   - Provide clean, readable semantic CSS for `.multiPage` (high-contrast alert badge: e.g., `#dc3545` background, `#fff` text, `font-weight: 600`, clean padding and subtle border-radius) without legacy uppercase color keywords or empty dead `.singlePage {}` stubs.
3. **7 Untouched Icon/GIF Caller Swaps:**
   - `FlowsheetManager.jsp` (1 occurrence), `FlowsheetEditor.jsp` (1 occurrence), `FlowsheetItemEditor.jsp` (2 occurrences): replace `<img src=".../images/icons/101.png">` delete/remove button icons with accessible inline SVG or Bootstrap/FontAwesome remove icons (`aria-hidden="true"` inside links carrying accessible `title`/`aria-label="Remove"`).
   - `ChartNotes.jsp` (1 occurrence inside `#notesLoading`): replace `<img src=".../images/DMSLoader.gif">` with a Bootstrap `.spinner-border.spinner-border-sm` (`role="status"` / `aria-hidden="true"`) alongside `"Loading Notes..."`.
   - `CoverPage.jsp` (1 occurrence in preview image loading style): replace `background-image: url(.../images/loader.gif)` with a clean CSS loading placeholder or Bootstrap `.spinner-border` wrapper cleared on image `load` and `error` events, preserving `#previewStatus` error-degradation behavior.
   - `manageFaxes.js` (1 occurrence in fax modal page image styling): replace `background-image: url(.../images/loader.gif)` with a clean CSS loading background/spinner indicator referencing no external GIF.
   - `editControl2.js` (1 occurrence in `loaderImg(bin)`): replace `<img src="../images/loader.gif">` creation with a clean CSS/DOM loading spinner element (e.g., Bootstrap `.spinner-border` or inline-styled spinner span with `"Loading..."` fallback text) appended to `bin` without requesting any external GIF.

---

## 4. Security & Privacy

1. **Privilege Enforcement & Province Guarding:**
   - BC private billing actions MUST enforce `_billing` `"r"` privilege AND `BcBillingRequestGuards.requireBcProvince(response)` before reading any patient or billing data; JSPs carry defense-in-depth `<security:oscarSec>` tags.
   - Ocean eReferral route `encounter/eRefer` MUST enforce: (a) `POST`-only (`405 Method Not Allowed` with `Allow: POST` before authz/DB), (b) role-level `_con` `"w"`, (c) patient-level `_con` `"w"` AND `isAllowedAccessToPatientRecord`, and (d) strict cross-patient ownership verification (`AttachmentOwnershipService` and `DocumentAttachmentManager.verifyConsultAttachments`) rejecting unauthorized IDs with bare `403 Forbidden` (`Content-Length: 0`, `X-Content-Type-Options: nosniff`, zero ID reflection) and zero partial writes.
   - `OceanEReferralAttachmentUtil.detachOceanEReferralConsult` MUST always scope lookup/deletion to the specified `demographicNo`.
2. **XSS & Injection Prevention:**
   - Zero raw JSP scriptlets in `viewStatement.jsp` and `printPreview.jsp`.
   - All dynamic outputs in `viewStatement.jsp`, `printPreview.jsp`, `billingPreferences.jsp`, `billReceipt.jsp`, `provideraddarecordhtm.jsp`, `providerupdateprovider.jsp`, and `FormRourkeDiscussionRadioSelect` MUST use CARLOS null-safe OWASP encoders (`<carlos:encode>`, `${carlos:forHtml(...)}`, `${carlos:forHtmlAttribute(...)}`, `SafeEncode.forHtmlAttribute`, `SafeEncode.forJavaScriptAttribute`).
   - `printPreview.jsp` MUST pass `billIds` to client-side JS via an HTML-attribute-encoded `data-*` attribute read through `dataset`, NEVER by interpolating raw EL into a JavaScript string literal.
   - `FormsTimedAutosave.setMessageDivs` MUST use `innerText` (NEVER `innerHTML`).
   - All database queries in BC private billing, `GstReport`, and `EReferAttachmentDao` MUST use parameterized queries only.
3. **Zero PHI in Logs & Error Responses:**
   - `NoteManager` MUST NEVER log `CaseManagementNoteExt` values, note bodies, or patient identifiers (eliminating any debug/info dump of clinical extensions).
   - `OceanEReferralAttachment2Action` MUST return empty bodies (`Content-Length: 0`) on `400` and `403` responses without echoing submitted document IDs or demographic numbers.
   - BC private billing error handling MUST log only non-PHI diagnostic context.

---

## 5. Acceptance Criteria

1. **Clean-Room & Static Compliance:**
   - Zero banned Tier C identifiers anywhere in code, XML, JSP, JS, or tests.
   - Zero references to deleted binary assets (`101.png`, `DMSLoader.gif`, `loader.gif`) remain in the seven updated caller files.
   - All new/rewritten Java files include standard CARLOS `GPL-2.0-or-later` headers, full JavaDoc (no `@author`), and clean compilation under Java 25 / Spring 7 / Struts 7.5 / Hibernate 7.2.
   - `scripts/lint/check-encoder-null-safety.sh` passes on all modified/rewritten JSPs.
2. **Existing Tests Pass Without Regression:**
   - `BcCompatibilityRoutesUnitTest` and `BcBillingProvinceGuardUnitTest` pass.
   - `scripts/forms-timed-autosave.test.js` passes 100% (covering `input` dirty-tracking, dual `URLSearchParams` vs `FormData` encoding, single-flight guard, concurrent-edit dirty preservation, strict JSON response schema rejection, and `error`/`abort`/`timeout` handling).
   - `OceanEReferralAttachmentUtilUnitTest` passes.
   - `NoteManagerUnitTest` passes.
   - `DiabetesFlowsheetNeurologicalExamUnitTest` and `ShippedFlowsheetRuleTextGoldenUnitTest` pass byte-for-byte.
3. **New Clean-Room Unit & Integration Tests:**
   - BC Private Billing: unit tests for the new Struts 7 action (privilege denial, non-BC 404, list mode, print-preview malformed JSON 400, financial `BigDecimal` totals, bill-to-clinic flag) and repository query semantics, plus unit tests for `GstReport` (`getGST` empty/populated providers, `getGstFlag` found/not found) and the shared BC payee/clinic display resolver (`NONE`, `CUSTOM`, provider lookup, default-true clinic display, custom vs default clinic info).
   - Rourke: unit tests for `FormRourkeDiscussionRadioSelect` (all 3 states of `setShowNoOption`/`setShowNotDiscussedOption`, XSS attribute/JS encoding, safe checked-state evaluation, tag reuse reset), `FormValuePK` (`equals`/`hashCode` contract), and verification that `FormRourke2017Constants` / `FormRourke2020Constants` cover all boolean stems in the untouched JSP/JRXML templates sorted alphabetically.
   - Ocean eReferral: comprehensive unit tests for the new `encounter/eRefer` Struts 7 action covering `405` non-POST gate, role/patient `_con` authorization, `400` malformed/overflowing token & ID rejection, `F` form-token skipping, `403` cross-patient attachment ownership rejection with zero writes, `200` `text/plain` batch ID output, and `editOceanEReferralConsult` up-front verification; plus unit/persistence tests for `EReferAttachment`, `EReferAttachmentData`, `EReferAttachmentDataCompositeKey` (null-safe `equals`/`hashCode`), and the new `EReferAttachmentDao` implementation (`getRecentByDemographic`, `lockRecentByDemographic`, `appendRecent`).
