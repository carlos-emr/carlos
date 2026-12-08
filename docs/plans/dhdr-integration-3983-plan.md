# Ontario DHDR integration: design and implementation plan (issue #3983)

**Status: proposed, awaiting approval. No code has been written.**

This plan covers the Digital Health Drug Repository (DHDR) viewer for Ontario: searching a
patient's dispensed-drug and pharmacy-service history through the ONE Access Gateway, the five
mandated views, the temporary consent override through the Provincial Consent Override Interface
(PCOI) viewlet, printing, reporting, error handling and audit logging.

It is written against the OntarioMD *EMR DHDR Requirements v3.0 Final* (DHDR01.01 to DHDR15.02,
all Mandatory) and builds on the ONE ID and ONE Access Gateway foundation already on `develop`
(`io.github.carlos_emr.carlos.integration.oneid`). It replaces Phases 2 and 3 of the older plan in
issue #3983, which predates that foundation.

Section 2 lists the decisions I need from you. Section 14 maps every OntarioMD requirement to
the class or screen that meets it.

---

## 1. Scope

**Included**

- DHDR search from the patient's medication screen, with date-range options and defaults.
- Drug Dispense Summary, Comparative and Detailed views; Pharmacy Service Summary and
  Comparative views; filtering, sorting, grouping, patient-identity comparison, disclaimer.
- Consent block detection, the Continue / Refuse / Cancel prompt, context submission to the
  Context Management Service (CMS), the PCOI viewlet, and the automatic re-query.
- Printing (PDF), the temporary-consent-unblock report, the DHDR transaction log.
- Ontario Drug Benefit Formulary and Exceptional Access Program links on the prescribing screen.
- Administrator settings, per-user default search period, error and warning notification.
- A small, reviewed extension of the ONE ID foundation that DHDR cannot work without (section 5).

**Not included** (each is a separate OntarioMD connectivity feature, not a DHDR requirement)

- A general viewlet registry and "contextual launch" list for other provincial services
  (VF01.02, VF03.01, CM01.01). The CMS client and viewlet launch code here are written so that
  work can reuse them.
- The CMS `userLogout` and `OH.Organization-change` events. This plan never leaves a patient in
  context: every override ends with `Patient-close`. Sending `userLogout` needs a hook inside the
  ONE ID logout path, which I recommend doing with the general viewlet work.
- DHIR (#3972), eConsult, and reconciliation of EMR prescriptions against DHDR events (the
  OntarioMD specification puts reconciliation out of scope).

---

## 2. Decisions that need your approval

| # | Decision | Recommendation | Reason |
|---|---|---|---|
| D1 | Extend the ONE ID foundation | Yes, as described in section 5: capture `toolbar`, `authzid` and `contextsessionid` from the token response, store them encrypted on the browser grant, and add three options to the gateway request builder. | The foundation discards these values today, sends every call to one configured origin, and drops error response bodies. DHDR01.02, DHDR09.01, CM01.02, OAG02.01 and DHDR14.01 cannot be met without this. |
| D2 | Default query shape | `MEDICATION_DOCUMENT_BUNDLE` (`GET {FHIR_iss}/Bundle?composition.type=…`), with the older `MEDICATION_DISPENSE` shape selectable by an administrator. | The OntarioMD specification (2023) names the endpoint `MedicationDispense`, but the published Ontario Health implementation guide (v4.0.1 onward, currently v4.0.3) replaced that search with the medication document Bundle search. The endpoint value stays configurable, as DHDR01.02 allows. |
| D3 | Privileges | Clinical use, including the consent decision: `_rx` read, checked against the patient, plus `_oneid.use` (enforced by the gateway). New `_admin.dhdr.config` and `_admin.dhdr.audit` for settings and reports. Saving a personal default: `_pref` write. | Matches how the Rx module is guarded today. The override itself is authorised by Ontario Health inside the PCOI viewlet under the user's own ONE ID. Alternative if you prefer a stricter rule: require `_rx` write to choose Continue. |
| D4 | New packages | `integration.dhdr` (the module) and `integration.cms` (a small Context Management client). | CMS is a separate provincial service with its own logging requirement (CM07.01) and will be needed by DHIR and other viewlets. |
| D5 | Schema | One Ontario migration, `on/V1.0.84`, adding five tables and one column (section 7). | Each table answers a named logging or configuration requirement. |
| D6 | Lazy Spring beans | DHDR and CMS beans are `@Lazy`. | They depend on ONE ID beans that are deliberately lazy so that BC installs and Ontario installs that have not yet migrated still start. Ontario billing forbids `@Lazy`; this is the one deliberate departure from that module's rules. |
| D7 | Viewlet origin allowlist | New server-file property `oneid.viewlet.allowedOrigins`, default `https://pcoi.viewlet.ehealthontario.ca` (the origin shown in the Ontario Health developer guide). Other environments are added from the onboarding packet. | The viewlet URL comes from the token response and is loaded in the user's browser, so it is checked against a list the browser-editable database cannot widen, the same rule the ONE ID foundation applies to its own origins. |
| D8 | Provenance | New code is written from the public OntarioMD and Ontario Health documents and from CARLOS code only. I have not read OSCAR 19 or fork source and do not need to. | You allowed reference to GPL-2.0-or-later OSCAR 19 code. The ONE ID module was built under a sealed clean-room protocol; tell me if you want DHDR run under that same protocol, which adds ceremony but no design change. |
| D9 | Files under `database/` | Approving this plan approves creating the migration, and updating `database/mysql/migration/README.md` and `database/mysql/schema-contract/on.json`. | `CLAUDE.md` lists `database/**` as protected from AI edits. If the tooling refuses the write, I will give you the SQL to place. |
| D10 | Delivery | Seven commits on `claude/nifty-mccarthy-u1extw`, each compiling and passing its tests (section 15). No pull request until you ask. | Roughly 100 small production classes, 5 JSPs, 3 scripts and 50 test classes; slices keep it reviewable. |

---

## 3. Sources, and what is and is not verified

| Document | Version | Used for |
|---|---|---|
| OntarioMD EMR DHDR Requirements | 3.0 Final, 2023-09-18 | DHDR01.01 to DHDR15.02 |
| OntarioMD EMR EHR Connectivity: ONE Access Gateway, Viewlet Framework, Context Management requirements | 2.3 to 2.5 Final | OAG, VF and CM requirements the DHDR flow depends on |
| Ontario Health DHDR HL7 FHIR Implementation Guide (`ca-on-dhdr-r4`) | 4.0.3 | Search request, response Bundle, OperationOutcome codes, extensions, code systems |
| Ontario Health ONE Access Viewlet Framework Developer Guide | 1.7 | Toolbar keys, scopes, CMS sequence, PCOI launch, viewlet message codes |
| Ontario Health Context Management System HL7 FHIR Implementation Guide | 1.0.1 | Event names and context resources |
| ONE ID OpenID Connect Specification | 1.6 | `toolbar`, `contextsessionid` token-response members |

**Read in full and relied on:** the three OntarioMD requirement tables; the search parameters,
paging rules, response structure and OperationOutcome codes of the DHDR guide; the toolbar keys,
the PCOI launch parameters and the viewlet message codes of the developer guide.

**Not verified word for word, to be confirmed in Ontario Health conformance testing.** Each is
isolated behind one class so a correction is a one-place change:

1. The exact path for posting a CMS context event (assumed `{hub.url}/{hub.topic}`) and the
   required elements of the CMS Organization, Practitioner and Patient profiles.
2. Whether `authzid` arrives as a token-response member or as a token claim. The plan reads the
   member and falls back to the validated ID-token claim.
3. Whether `contextsessionid`, when present, is the hub topic to use. The plan uses it when
   present and otherwise calls `createHubTopic`.
4. Search parameter names for the legacy `MedicationDispense` shape.
5. Which element carries the pharmacy service type under guide v4 (assumed
   `MedicationDispense.type`, falling back to the Medication code).
6. The exact scope names Ontario Health registers for DHDR and PCOI.
7. Whether the provincial information-form URL in the mandated disclaimer is still current.

Nothing can go live without Ontario Health onboarding, credentials and conformance testing.

---

## 4. Architecture

### 4.1 Layering

DHDR follows the Ontario billing module's three layers (`docs/billing-ontario-module.md`,
`docs/architecture/layer-names.md`).

```mermaid
flowchart TB
    subgraph HTTP["HTTP boundary: integration.dhdr.web"]
        A["*2Action<br/>privilege check, method gate,<br/>parse to *Command, delegate, return"]
    end
    subgraph PRES["Presentation: assembler + viewmodel"]
        VA["*ViewModelAssembler<br/>one assemble(...) per page or region"]
        VM["*ViewModel<br/>immutable records, display-ready fields"]
    end
    subgraph DOM["Domain and data: service, validator, dao"]
        S["*Service, *Loader, *Persister,<br/>*Resolver, *Composer, *Parser"]
        V["*Validator"]
        D["*Dao: one entity each"]
    end
    subgraph FND["Foundation (existing)"]
        G["OneAccessGatewayClient"]
        L["OneIdLaunchContextResolver (new)"]
        C["ContextManagementService (integration.cms, new)"]
    end
    A --> V
    A --> S
    A --> VA
    VA --> VM
    VA --> S
    S --> D
    S --> G
    S --> L
    S --> C
    C --> G
```

Rules carried over from Ontario billing:

- Actions are thin and single-purpose: one route, one class, real constructor injection, no
  `?method=` dispatch. Order inside every action: availability gate, privilege check, HTTP method
  gate (405 with `Allow`), parse request into a typed `*Command`, delegate, then either set
  `request.setAttribute("model", viewModel)` and return a result, or write a direct response and
  `return NONE`.
- Assemblers hold presentation logic only and never write. View models are immutable records
  whose fields are already formatted; JSPs render from `${model.*}` with `<carlos:encode>` and
  contain no scriptlets and no `SpringUtils.getBean`.
- Loaders are `@Transactional(readOnly = true)`; persisters are `@Transactional`; a DAO touches
  one entity and never calls another DAO.
- No `*Manager`, `*Helper`, `*Utils`, `*Prep` or compound suffixes. Static utilities use a domain
  noun. Identifiers use `Dhdr`, `Cms`, `Pcoi`.

Where DHDR differs, and why:

- The search result is delivered as JSON to the already-open page, so
  `DhdrSearchResultViewModel` is serialised by Jackson instead of being rendered by a JSP. The
  assembler and view-model roles are unchanged.
- Beans are `@Lazy` (decision D6).

### 4.2 Package map

```
io.github.carlos_emr.carlos.integration.dhdr
  web/         thin *2Action classes, one per route
  assembler/   *ViewModelAssembler, one per page or JSON region
  viewmodel/   immutable records rendered by JSPs or serialised to JSON
  command/     typed inputs for searches, decisions and settings
  dto/         typed results crossing the service boundary
  validator/   pure validation
  service/     loaders, persisters, resolvers, composers, parsers, services
  support/     static utilities (URIs, messages, date formats, redaction)
  model/       JPA entities
  dao/         one DAO per entity
  config/      privilege names
io.github.carlos_emr.carlos.integration.cms
  service/  dto/  model/  dao/  support/
```

### 4.3 Class inventory

**Web (`integration.dhdr.web`)**

| Route | Method | Class | Result |
|---|---|---|---|
| `dhdr/history` | GET | `ViewDhdrHistory2Action` | `WEB-INF/jsp/dhdr/history.jsp` |
| `dhdr/search` | POST | `SearchDhdr2Action` | JSON, `NONE` |
| `dhdr/consentDecision` | POST | `RecordDhdrConsentDecision2Action` | JSON, `NONE` |
| `dhdr/viewletOutcome` | POST | `RecordDhdrViewletOutcome2Action` | JSON, `NONE` |
| `dhdr/print` | POST | `PrintDhdrHistory2Action` | PDF, `NONE` |
| `dhdr/searchDefault` | POST | `SaveDhdrSearchDefault2Action` | JSON, `NONE` |
| `dhdr/rxLinks` | GET | `ViewDhdrRxLinks2Action` | `WEB-INF/jsp/dhdr/rxLinks.jsp` (fragment) |
| `admin/dhdr/settings` | GET | `ViewDhdrSettings2Action` | `WEB-INF/jsp/admin/dhdr/settings.jsp` |
| `admin/dhdr/settings/save` | POST | `SaveDhdrSettings2Action` | 303 redirect |
| `admin/dhdr/consentReport` | GET, POST | `ViewDhdrConsentReport2Action` | `WEB-INF/jsp/admin/dhdr/consentReport.jsp` |
| `admin/dhdr/transactionLog` | GET | `ViewDhdrTransactionLog2Action` | `WEB-INF/jsp/admin/dhdr/transactionLog.jsp` |

Routes are declared in `struts-integration.xml` (package `integration`); `struts.xml` is not
touched. The consent report accepts POST for filtered searches so a patient's last name never
appears in a URL or an access log.

**Presentation**

| Assembler | View model | Rendered by |
|---|---|---|
| `DhdrHistoryViewModelAssembler` | `DhdrHistoryViewModel` | `history.jsp` (page shell: EMR patient identity, default period, disclaimer, availability, labels) |
| `DhdrSearchResultViewModelAssembler` | `DhdrSearchResultViewModel` with `DhdrEventRow`, `DhdrEventGroup`, `DhdrIdentityComparison`, `DhdrNotice`, `DhdrFilterOptions`, `EmrMedicationRow` | JSON for the results region |
| `DhdrRxLinksViewModelAssembler` | `DhdrRxLinksViewModel` | `rxLinks.jsp` |
| `DhdrSettingsViewModelAssembler` | `DhdrSettingsViewModel` | `settings.jsp` |
| `DhdrConsentReportViewModelAssembler` | `DhdrConsentReportViewModel` | `consentReport.jsp` |
| `DhdrTransactionLogViewModelAssembler` | `DhdrTransactionLogViewModel` | `transactionLog.jsp` |

**Commands, results and validators**

| Kind | Classes |
|---|---|
| `command/` | `DhdrSearchCommand`, `DhdrConsentDecisionCommand`, `DhdrViewletOutcomeCommand`, `DhdrSettingsUpdateCommand`, `DhdrSearchDefaultCommand`, `DhdrConsentReportCommand` |
| `dto/` | `DhdrSettings`, `DhdrSearchPeriod`, `DhdrPatientIdentity`, `DhdrDispenseEvent` (with `DhdrPrescriber`, `DhdrPharmacy`), `DhdrOutcomeIssue`, `DhdrSearchResult`, `DhdrGatewayExchange`, `DhdrEndpoint`, `EmrMedicationRecord`, `PcoiViewletLaunch`, `PcoiViewletMessage` |
| `validator/` | `DhdrSearchValidator`, `DhdrConsentDecisionValidator`, `DhdrSettingsValidator` |

**Services (`integration.dhdr.service`)**

| Class | Role |
|---|---|
| `DhdrAvailabilityResolver` | Resolves available, not Ontario, disabled or schema not ready. Everything fails closed. |
| `DhdrSettingsLoader`, `DhdrSettingsPersister` | Read the single settings row; save it with optimistic versioning and an audit entry. |
| `DhdrSearchDefaultResolver`, `DhdrSearchDefaultPersister` | User default, then clinic default, then 120 days; save the user's default. |
| `DhdrPatientIdentityLoader` | Builds the patient identity from `Demographic` and reports missing mandatory data. |
| `DhdrEndpointResolver` | Builds the target from the toolbar issuer and the endpoint value; checks the origin against the server allowlist. |
| `DhdrSearchRequestComposer` | Builds the query for the selected query shape and period. |
| `DhdrGatewayService` | Wraps `OneAccessGatewayClient`; the only DHDR class that touches gateway types. |
| `DhdrBundleParser` | Parses search Bundles (HAPI FHIR R4) into `DhdrDispenseEvent` records and the DHDR patient identity. |
| `DhdrOperationOutcomeParser` | Parses and classifies issues: consent block, temporary unblock, no results, errors. |
| `DhdrSearchService` | The search use case end to end (section 4.4). |
| `DhdrTransactionLogPersister`, `DhdrTransactionLogLoader` | Write a log row in its own transaction; page the log for administrators. |
| `DhdrResultCacheService` | Short-lived in-memory results for printing (section 8). |
| `DhdrEmrMedicationLoader` | The patient's EMR medication records for the comparative views. |
| `DhdrConsentOverrideService` | The consent workflow end to end (section 4.5). |
| `DhdrConsentOverridePersister`, `DhdrConsentReportLoader` | Record decisions and outcomes; load the report. |
| `PcoiViewletLaunchResolver` | Builds and validates the viewlet launch URL from the toolbar. |
| `PcoiViewletMessageParser` | Classifies the codes the viewlet reported. |
| `DhdrHistoryPdfComposer` | Builds the print PDF. |

**Support (static, no Spring):** `DhdrFhirSystems`, `DhdrMessages`, `DhdrDisplayDates`,
`DhdrGenders`, `DhdrLogRedaction`.

**Persistence:** entities `DhdrConfig`, `DhdrTransactionLog`, `DhdrConsentOverride` with
`DhdrConfigDao`, `DhdrTransactionLogDao`, `DhdrConsentOverrideDao`; in `integration.cms`,
`CmsContextSession`, `CmsContextLog` and their DAOs.

**Views and scripts:** the five JSPs above; `share/javascript/dhdr/dhdr-history.js`,
`dhdr-consent-override.js`, `dhdr-rx-links.js`; one stylesheet. Plain JavaScript and the
locally served Bootstrap 5; no framework.

### 4.4 Search flow

1. The user clicks **DHDR** in the drug-profile link bar of the prescribing screen
   (`rx/SearchDrug3.jsp`). `ViewDhdrHistory2Action` renders the page shell for that one patient.
2. The page posts to `dhdr/search` with the default period. The user can change the period and
   search again.
3. `SearchDhdr2Action` checks availability, checks `_rx` read for the patient through the
   existing `RxRequestedPatientAccess`, rejects anything but POST, builds a `DhdrSearchCommand`
   and calls `DhdrSearchService`.
4. `DhdrSearchService`:
   1. validates the period;
   2. loads the patient identity; if the Ontario health card number or date of birth is missing
      it stops, sends nothing, and reports what is missing;
   3. obtains the launch context for the user's live ONE ID grant; with no grant it returns
      "connect ONE ID" guidance;
   4. resolves the endpoint and composes the request;
   5. calls the gateway (service code `DHDR`, clinical privilege `_rx` read, the patient number,
      a generated `X-Request-Id`);
   6. classifies the response, parses the Bundle, and follows `next` links within fixed limits;
   7. writes one `dhdr_transaction_log` row per gateway call, whatever the outcome;
   8. caches the result for printing and returns it.
5. `DhdrSearchResultViewModelAssembler` produces the display model: events in descending date
   order, drug events and pharmacy-service events separated by dispense category, groups, filter
   values, the EMR-versus-DHDR identity comparison, the EMR medication list, totals, the search
   period and any notices.
6. The page renders the views from that model.

### 4.5 Consent override flow

```mermaid
sequenceDiagram
    actor U as Clinician
    participant P as DHDR page
    participant S as CARLOS server
    participant G as ONE Access Gateway
    participant V as PCOI viewlet (iframe)
    P->>S: POST dhdr/search
    S->>G: DHDR search
    G-->>S: 200, OperationOutcome CONSENT_EXISTS
    S-->>P: consent blocked + mandated message
    U->>P: Continue, Refuse or Cancel (+ reason)
    P->>S: POST dhdr/consentDecision
    Note over S: decision recorded first, always
    alt Refuse or Cancel
        S-->>P: mandated message, shown briefly
    else Continue
        S->>G: CMS createHubTopic (if no topic yet)
        S->>G: CMS OH.userLogin (once per ONE ID session)
        S->>G: CMS Patient-open
        S->>G: CMS OH.consentTargetChange
        Note over S,G: wait for each acknowledgement, at most 3 attempts on no response
        S-->>P: viewlet launch URL
        P->>V: open modal iframe
        V-->>P: window.postMessage (success, error or cancelled)
        P->>S: POST dhdr/viewletOutcome
        S->>G: CMS Patient-close
        S->>G: DHDR search again (stored period)
        G-->>S: results + CONSENT_TEMP_UNBLOCK notice
        S-->>P: results
    end
```

Points that matter for correctness:

- The decision row is written before anything else happens, so Refuse and Cancel are always
  reported even if a later step fails.
- The decision must reference a blocked search. The server checks that the referenced
  `dhdr_transaction_log` row belongs to this user and patient, recorded a consent block, and is
  recent. A browser cannot fabricate an override for another patient.
- The viewlet launches only after CMS acknowledges every context event (CM05.01). On no response
  the server retries automatically, three attempts in total, then stops and offers the user a
  manual retry (CM05.01, CM08.02). Missing context data is reported by name and nothing is
  submitted (CM08.01).
- The viewlet outcome is reported by the browser, because that is how the viewlet framework
  works. The server treats it as a hint. The re-query is the authority: if access is still
  blocked, the consent message and prompt appear again.
- If the viewlet is closed or no message arrives in the wait period, the server re-queries, as
  the DHDR11.01 note and the developer guide direct.
- One patient context at a time per ONE ID session. A second override for a different patient
  is refused while one is in progress, which removes the multiple-window risk in CM06.01. A
  stale context is closed after 15 minutes.

### 4.6 Print flow

`PrintDhdrHistory2Action` takes the result token from the last search, builds the PDF in memory,
confirms the bytes start with `%PDF-`, then sets headers and writes. If the cached result has
expired, or the request landed on another node, the action answers 409 and the page silently
re-runs the search and prints.

---

## 5. ONE ID foundation extension

All changes are additive. Existing constructors and call sites keep compiling through
compatibility constructors.

| Change | Detail |
|---|---|
| Capture launch parameters | `OneIdTokenExchangeClient` reads `toolbar`, `authzid` and `contextsessionid` from the token response into a new record `OneIdLaunchParameters`, whose `toString` is redacted. `TokenExchangeResult` and `OneIdVerifiedTokens` gain one component each. |
| Store them | New nullable column `oneid_browser_grant.encrypted_launch_context`, sealed with the existing `{ONEID1}` cipher and bound to the grant. Written at the two places a grant is created (direct login and step-up), only when the gateway is enabled. Cleared wherever the access token is cleared: the entity setter enforces it, and the seven bulk update statements in the grant DAO are extended. The value therefore never outlives the access token. |
| Read them | New `OneIdLaunchContextResolver`: for a verified live grant, returns the decoded toolbar map, `authzid` and context session id. Toolbar lookup is by configured key, case-insensitive, because the OntarioMD text writes `PCOI_url` and the developer guide writes `pcoi_url`. |
| Gateway request options | `targetOrigin(String)`: send to this origin instead of the profile's base origin, accepted only if it is in the server-owned `oneid.gateway.allowedOrigins`; the audit row records the origin used. `retainErrorBody(boolean)`: keep the body of a non-2xx response for the caller, which today is discarded. `maxResponseBytesOverride(int)`: raise the 1 MiB default, never past the existing 4 MiB hard ceiling. |
| Readiness | `OneIdSchemaReadinessVerifier` requires the new column, so a missing migration is reported clearly instead of surfacing as a SQL error. |
| Viewlet allowlist | `OneIdDeploymentTrustRoots` reads `oneid.viewlet.allowedOrigins` (decision D7). |

What does not change: the authorisation flow, token validation, grant verification, the bearer
token's custody, mTLS, the PHI-free gateway audit, and the rule that the browser-editable
database can never widen a trust boundary. The clean-room attestation workflow watches only
`docs/security/cleanroom/oneid-6440/**`, which this work does not touch.

The scopes `toolbar`, `azs`, `user/Context.read`, `user/Context.write` and the DHDR scope are
administrator configuration in the existing ONE ID settings; no code change is needed for them.

---

## 6. Context Management client (`integration.cms`)

| Class | Role |
|---|---|
| `CmsEndpointResolver` | Resolves the CMS base from the toolbar key (default `hub.url`); checks the origin against the gateway allowlist. Never hard-coded (CM01.02). |
| `CmsEventComposer` | Builds the event envelope (`id` equal to the `X-Request-Id`, UTC timestamp, `hub.event`, `hub.topic`, `context[]`) and the FHIR R4 Organization, Practitioner, Patient and Parameters resources. |
| `ContextManagementService` | `ensureHubTopic`, `userLogin`, `patientOpen`, `consentTargetChange`, `patientClose`. Bounded retries. Every attempt logged. |
| `CmsContextLogPersister` | Writes `cms_context_log` in its own transaction. |
| `CmsEvents`, `CmsIdentifierSystems` | Event names; identifier system URIs. |

Context content (CM02.01, CM02.02):

- **Organization:** the UAO selected on the ONE ID grant, always sent, even when the user has
  only one.
- **Location:** omitted, because CARLOS records one clinic address, which is the organisation's.
- **Practitioner:** the logged-in provider's name and, where the provider's licence type maps to
  a supported regulatory college, the licence number. The developer guide says to omit the
  identifier otherwise.
- **Patient:** health card number, given and family name, gender, date of birth. Sent only from
  the single-patient DHDR page and only immediately before the viewlet launch (CM02.03).
- **Parameters:** `appLanguage` from the user's CARLOS language (VF02.02); for the consent
  event, `consentTarget` naming the DHDR MedicationDispense profile.

---

## 7. Data model and migration

One Ontario-only, idempotent migration: `database/mysql/migration/on/V1.0.84__dhdr_integration.sql`.

| Table | Purpose | Main columns |
|---|---|---|
| `dhdr_config` | Single settings row | `enabled` (default 0), `service_label`, `query_profile`, `endpoint_value`, `fhir_issuer_toolbar_key`, `pcoi_toolbar_key`, `cms_toolbar_key`, `default_search_days` (120), `page_size`, `max_events`, `response_timeout_seconds`, `disclaimer_info_url`, `odb_formulary_url`, `eap_url`, `version`, `updated_by`, `updated_at` |
| `dhdr_transaction_log` | DHDR15.01 | `started_at`, `completed_at`, `ehr_service`, `emr_transaction_id` (`X-Request-Id`), `ehr_transaction_id` (`X-LobTxId`), `gateway_transaction_id`, `correlation_id`, `provider_no`, `demographic_no`, `transaction_type`, `status`, `http_status`, `outcome`, `return_code`, `return_message`, `search_mode`, `search_from`, `search_to`, `result_count`, `bundle_id`, `dispense_ids`, `uao`, `support_ref` |
| `dhdr_consent_override` | DHDR09.04, DHDR13.02, DHDR15.02, VF06.01 | `created_at`, `provider_no`, `demographic_no`, `decision`, `reason`, `search_transaction_id`, `search_mode`, `search_from`, `search_to`, `hub_topic`, `viewlet_origin`, `viewlet_launched_at`, `viewlet_status`, `viewlet_codes`, `viewlet_completed_at`, `resubmit_transaction_id`, `resubmit_outcome` |
| `cms_context_session` | One hub topic per ONE ID grant | `grant_id` (unique), `provider_no`, `hub_topic`, `hub_topic_source`, `user_login_at`, `open_demographic_no`, `patient_opened_at` |
| `cms_context_log` | CM07.01 | `created_at`, `provider_no`, `service_name`, `action`, `hub_topic`, `status`, `http_status`, `error_codes`, `message`, `x_request_id`, `x_lob_tx_id`, `demographic_no`, `support_ref` |

Plus `ALTER TABLE oneid_browser_grant ADD COLUMN encrypted_launch_context`, and the security
objects `_admin.dhdr.config` and `_admin.dhdr.audit`, granted to the `admin` role.

What these tables deliberately do not hold: patient names, health card numbers, dates of birth,
request query strings, FHIR bodies, tokens or secrets. The report joins names and health card
numbers from `demographic` when it is displayed. Messages returned by DHDR or CMS are length
bounded and have long digit runs removed before storage. The one free-text field is the user's
override reason, which is shown only on the report.

Paged queries order by a timestamp and then the identifier, as the generic DAO paging rule
requires.

---

## 8. Security and privacy

- **Authorisation.** Every action checks privileges before anything else, with the required
  message form `missing required sec object (_rx)`. Patient-scoped routes use
  `RxRequestedPatientAccess`, which also applies the patient-record access rule. The gateway
  repeats the `_rx` check and requires `_oneid.use` and a live ONE ID grant.
- **Ontario only, off by default.** Outside Ontario, or when disabled, DHDR routes answer 404
  with no database or network activity, and no DHDR control is rendered.
- **Requests that change state or carry patient data are POST** with a CSRF token. `fetch` calls
  send the `CSRF-TOKEN` and `X-Requested-With` headers explicitly, and the page includes
  `csrf-token.jspf`. All POST routes are registered in `HttpMethodGuardFilter` and in
  `MutatorActionGetRejectionContractUnitTest`.
- **Endpoints are never hard-coded and never taken from the browser.** The DHDR, CMS and PCOI
  locations come from the ONE ID token response and must match server-file allowlists. The
  `next` paging link returned by DHDR is followed only if it has the same origin and base path.
- **The viewlet.** Loaded in a modal iframe with
  `sandbox="allow-forms allow-scripts allow-same-origin allow-modals"`, as the developer guide
  specifies; `allow-modals` is what lets the viewlet print (DHDR10.04). The page's
  Content-Security-Policy limits `frame-src` to the allowlisted viewlet origins. Messages are
  accepted only when both the origin and the source window match the iframe.
- **Output encoding.** JSPs use `<carlos:encode>`. Scripts build the result tables with
  `textContent`, never `innerHTML`. Labels reach scripts as Jackson-serialised JSON in an
  HTML-attribute-encoded data attribute.
- **Error bodies.** Raw DHDR or CMS bodies are never forwarded. The server parses the
  OperationOutcome and passes on only the code, description and severity.
- **Result cache.** In memory only, 15 minutes, bounded size, keyed by a random token bound to
  the provider and the patient. Nothing is written to disk.
- **Logging.** No patient data, tokens or toolbar values in application logs; identifiers go
  through `LogSafe`. A test asserts this with `LogCapture`. Each DHDR view also writes a standard
  `LogAction` audit entry for the patient.
- **Responses** carry `Cache-Control: no-store`.

---

## 9. Screen design

**Entry points.** A **DHDR** link beside "Timeline Drug Profile" on the prescribing screen opens
the DHDR page for that patient in a popup, the way the drug profile opens today. The ODB
Formulary and Exceptional Access Program links appear on the same screen. They are loaded as a
small fragment, inside an Ontario-only block, so BC installs make no request. The two coverage
links show on every Ontario install; the DHDR link shows only when DHDR is enabled.

**DHDR page layout, top to bottom**

1. Patient identity: EMR values beside DHDR values for first name, last name, health card
   number, gender and date of birth with age. Any field that differs is marked. EMR data is
   never updated from DHDR.
2. Search period: last N days, a from and to date, or all available events; a Search button; a
   separate "Save as my default" control. Changing the period for a search never changes a
   default.
3. The mandated disclaimer with a working link, as a static banner above the results. It never
   overlays results and never needs closing.
4. Notices: errors, warnings and information from DHDR, each with code, description, severity,
   date and time, a support reference, and what to do next.
5. Tabs, each showing its total count:
   - **Drug dispenses: Summary** (default). Grouped by generic name, strength and dosage form;
     groups collapsed, marked as groups, with a count; expand or collapse one or all.
   - **Drug dispenses: Comparative.** EMR medications on the left, the full ungrouped DHDR list
     on the right, clearly labelled; show or hide the DHDR side.
   - **Pharmacy services: Summary.** Grouped by service type, same behaviour.
   - **Pharmacy services: Comparative.** EMR medications beside the ungrouped service list;
     show or hide the DHDR side.
   - **Detail.** Selecting any event in a summary or comparative view opens its full detail
     in place.
6. Filters for generic name, dispensed date and prescriber, filled with the distinct values
   returned, shown as removable chips when active. Sorting by generic name or dispensed date in
   either direction, with the active sort marked.
7. Print.

All dates use one format on every view and on the printout: `yyyy-MM-dd`, with time where the
source has one.

**Printout.** Every page carries the EMR patient details, the DHDR patient details, the print
date and time, the disclaimer, the CARLOS confidentiality statement and "Page X of Y". The body
lists every event, ungrouped, most recent first, drug dispenses then pharmacy services, with all
summary and detail fields and the record count. Printing a filtered subset and printing the
comparative layout are optional in the specification and are not included.

**Administration** (Ontario only, under a new "Ontario DHDR" group in the admin menu): settings,
the temporary consent unblock report (searchable by patient last name, patient number and date),
and the DHDR transaction log.

**Mandated wording** is stored once and used verbatim on screen and in print: the disclaimer
(DHDR03.03), the no-records message (DHDR02.04), the consent block message (DHDR09.03), and the
refused and cancelled messages (DHDR09.05). These five strings stay in English in all five
language bundles because the province publishes no translations; ordinary labels are translated.

---

## 10. Error and warning handling (DHDR14.01, OAG03.01, OAG03.02)

| Situation | What the user sees |
|---|---|
| DHDR returns an OperationOutcome, on success or failure | Each issue with code, description, severity, date and time |
| No matching records (information, `not-found`) | "No records found for the specified search date period." with the period |
| Patient not found (HTTP 404) | A warning to check the health card number and date of birth against the card |
| Consent block | The mandated message and the Continue / Refuse / Cancel prompt |
| Temporary unblock in effect | An information notice above the results |
| No response within the gateway timeout, or a transport failure | "The DHDR EHR Service is not responding", with the time and a support reference |
| HTTP 401, or no ONE ID grant | Guidance to connect ONE ID again, with a link to the ONE ID account page |
| HTTP 400, 403, 405, 422, 429, 500, 502, 504 | The status, the returned code and description when present, and who to contact |
| Missing health card number or date of birth | What is missing; nothing is sent |
| Toolbar or endpoint missing or not allowlisted | A message naming the missing item, for the administrator to fix |
| More events than the configured limit | A visible "partial results" warning with the totals, and advice to narrow the period |

No administrator role is needed to see any of these.

---

## 11. Configuration and operation

**Administrator settings (`_admin.dhdr.config`):** enabled; service label; query shape and
endpoint value; the three toolbar keys; clinic default search days; page size and event limit;
response timeout; the disclaimer, formulary and EAP URLs. Every change is audited.

**Server file (`carlos.properties`):** `oneid.viewlet.allowedOrigins`, alongside the existing
`oneid.gateway.allowedOrigins`.

**ONE ID settings (existing screen):** add the scopes named in section 5 and subscribe the `DHDR`
and `CMS` gateway products.

**Documentation:** a new `docs/dhdr-integration.md` (operator setup, conformance checklist,
developer notes, the traceability matrix), a short DHDR section in `CLAUDE.md`, and an update to
`docs/oneid-identity-profile.md`.

---

## 12. Files that must change together

| File | Change |
|---|---|
| `database/mysql/migration/on/V1.0.84__dhdr_integration.sql` | New |
| `database/mysql/migration/README.md`, `scripts/flyway-merge-order.txt` | New high-water mark |
| `database/mysql/schema-contract/on.json` | Regenerated with `scripts/schema-contract.py` |
| `src/main/resources/db/reporting/carlos_report_grants.sql` | Five tables, `restricted` |
| `QueryByExampleSqlValidator` and its unit test | Five tables added to the sensitive list |
| `src/main/resources/cds-export/source-catalogue.json` | Five tables, `OPERATIONAL` |
| `src/main/resources/spring_jpa.xml`, test `persistence.xml` | Entity packages |
| `struts-integration.xml` | Eleven routes |
| `HttpMethodGuardFilter`, `MutatorActionGetRejectionContractUnitTest` | POST-only routes and action classification |
| `OneIdSchemaReadinessVerifier` and its test | New column |
| `WEB-INF/jsp/rx/SearchDrug3.jsp` | One Ontario-only placeholder and script include |
| `WEB-INF/jsp/administration/leftNav.jspf` | Ontario DHDR admin group |
| `oscarResources_{en,es,fr,pl,pt_BR}.properties` | New keys, kept in parity |

No workflow under `.github/` and no dependency in `pom.xml` changes: HAPI FHIR R4 structures,
Jackson, Caffeine and OpenPDF are already present.

---

## 13. Tests and verification

**Unit tests** (`@Tag("unit")`, BDD names, synthetic FAKE data written for CARLOS and shaped to
the published profiles; no provincial example file is copied):

- Parsers: nested document Bundles, the older contained shape, both extension families, missing
  optional elements, unresolved references, drug versus service categories, oversized and
  malformed input, every OperationOutcome classification.
- Request composition for both query shapes and all three period modes; endpoint resolution
  including hostile toolbar values and origins outside the allowlist; paging limits and
  `next`-link validation.
- Search service: every outcome writes exactly one log row per gateway call; no patient data in
  logs.
- Assemblers: ordering, grouping, group counts, filter values, identity mismatches, totals,
  mandated wording.
- Consent workflow: decision always recorded; CMS event order; retry bound; missing context;
  each viewlet outcome; the re-query; forged or stale search references refused.
- CMS client: event envelopes and resources; retries; logging.
- PDF: starts with `%PDF-`; header and footer text on every page; page count; record count.
- Every action: privilege refusal, 404 outside Ontario and when disabled, 405 on GET for POST
  routes, patient-scope refusal, response shape, `NONE` after a direct response.
- ONE ID extension: launch parameters parsed and sealed, cleared with the access token,
  `targetOrigin` refused outside the allowlist, error body retained only on request; the existing
  loopback mTLS gateway conformance test is extended.

**Integration tests** (`@Tag("integration")`, H2): the three DHDR DAOs and two CMS DAOs,
including paged ordering.

**Browser check:** `scripts/dhdr-playwright-checks.js`, in the style of the fax and login
checks. It intercepts the DHDR routes with fixture responses, so it needs no provincial
connection and no test hook in production code. It asserts the five views, grouping, filter
chips, sort markers, the consent prompt, the brief refused and cancelled messages, the iframe
sandbox attributes, origin-checked message handling, the Content-Security-Policy header, and a
clean console.

**Build and policy checks I will run before reporting anything as done:** compile and the unit
and integration suites for the touched packages; the encoder lint; the i18n parity check; the
Struts action validation script; the schema contract generator; the reporting classification
test; the JSP output-encoding policy test.

**Limits of what can be verified here.** This container ships JDK 21 and the project needs
JDK 25; I will install a JDK 25 for the session and tell you plainly if that fails. Nothing here
can exercise Ontario Health's real systems: conformance testing against their test environment
remains necessary, and the items in section 3 are the first things to confirm there.

---

## 14. Traceability to the OntarioMD requirements

### 14.1 DHDR requirements (all Mandatory)

| ID | Requirement | How it is met | Where |
|---|---|---|---|
| DHDR01.01 | Interface with DHDR using FHIR per the implementation guide | FHIR R4 search through the gateway; HAPI R4 parsing | `DhdrSearchService`, `DhdrBundleParser` |
| DHDR01.02 | Build the endpoint from the toolbar FHIR issuer and the DHDR endpoint; restrict who can change it | Issuer from the ONE ID launch context; endpoint value in settings; `_admin.dhdr.config` | `DhdrEndpointResolver`, `SaveDhdrSettings2Action` |
| DHDR02.01 | Search from the patient chart | Link in the medication module | `SearchDrug3.jsp`, `ViewDhdrHistory2Action` |
| DHDR02.02 | Populate search parameters from EMR data; never typed; never sent when mandatory data is missing; single-patient screen only | Health card number and date of birth taken from `Demographic`; no input fields for them; refusal with the missing items listed | `DhdrPatientIdentityLoader`, `DhdrSearchValidator` |
| DHDR02.03 | Search by days back (default 120), by range, or all; defaults changeable per clinic or user; a search never changes a default | Three period modes; clinic and user defaults; separate save control | `DhdrSearchCommand`, `DhdrSearchDefaultResolver`, `SaveDhdrSearchDefault2Action` |
| DHDR02.04 | Tell the user when no records are returned | Mandated wording | `DhdrOperationOutcomeParser`, `DhdrMessages` |
| DHDR02.05 | Show the search period with the results | Period text in the result model, also when zero results | `DhdrSearchResultViewModelAssembler` |
| DHDR03.01 | Five views; total count on each; most recent first | Tabs with counts; server-side ordering | `history.jsp`, `dhdr-history.js` |
| DHDR03.02 | Identify the patient from both EMR and DHDR; flag differences; never update the EMR; no navigating away | Side-by-side identity with markers on the same page | `DhdrIdentityComparison` |
| DHDR03.03 | Disclaimer on summary and comparative views with a working link; never overlaying | Static banner | `history.jsp` |
| DHDR03.04 | Filter by generic name, dispensed date, prescriber; show and remove active filters; values pre-filled from results | Filter controls and chips | `DhdrFilterOptions`, `dhdr-history.js` |
| DHDR03.05 | Sort by generic name and dispensed date, both directions; show the active sort | Sort controls on DHDR and EMR lists | `dhdr-history.js` |
| DHDR03.06 | One date format on all views | Single formatter | `DhdrDisplayDates` |
| DHDR04.01 | Summary view fields (a to p), units, descending order, total | All fields parsed and shown; prescriber phone and pharmacy details shown | `DhdrDispenseEvent`, `DhdrEventRow` |
| DHDR04.02 | Group by generic name, strength and form; ordering; group marker; group count | Server-computed groups | `DhdrEventGroup` |
| DHDR04.03 | Groups collapsed by default; expand and collapse one or all | Page controls | `dhdr-history.js` |
| DHDR05.01 | Comparative view: EMR records beside DHDR events, distinguished, ungrouped, total | Two labelled panes | `history.jsp` |
| DHDR05.02 | EMR medication fields (a to j), most recent first | Loaded from the patient's EMR prescriptions | `DhdrEmrMedicationLoader`, `EmrMedicationRow` |
| DHDR05.03 | Show or hide DHDR events in the comparative view | Toggle | `dhdr-history.js` |
| DHDR06.01 | Detailed view fields (a to h), reachable from summary and comparative | In-place detail panel | `DhdrEventRow`, `dhdr-history.js` |
| DHDR07.01 | Pharmacy service summary fields (a to h), descending order, total | Service events selected by dispense category | `DhdrBundleParser`, `history.jsp` |
| DHDR07.02 | Group services by service type; marker; count | Server-computed groups | `DhdrEventGroup` |
| DHDR07.03 | Collapsed by default; expand and collapse one or all | Page controls | `dhdr-history.js` |
| DHDR08.01 | Pharmacy service comparative view, distinguished, ungrouped | Two labelled panes | `history.jsp` |
| DHDR08.02 | Show or hide service events in the comparative view | Toggle | `dhdr-history.js` |
| DHDR09.01 | Take the PCOI endpoint from the toolbar by a configurable, restricted key; never hard-coded | Key in settings (default `PCOI_url`, matched case-insensitively) | `PcoiViewletLaunchResolver` |
| DHDR09.02 | Recognise a consent block | OperationOutcome `suppressed` with `CONSENT_EXISTS` | `DhdrOperationOutcomeParser` |
| DHDR09.03 | Show the mandated consent block message | Verbatim | `DhdrMessages` |
| DHDR09.04 | Offer Continue, Refuse, Cancel; record the reason | Prompt; reason required for Continue and Refuse | `RecordDhdrConsentDecision2Action`, `DhdrConsentOverrideService` |
| DHDR09.05 | Mandated refused and cancelled messages, shown briefly, closing on their own | Timed notice | `dhdr-consent-override.js` |
| DHDR10.01 | Send Organization, Location, Practitioner and Patient to CMS before the viewlet | Section 6 | `ContextManagementService` |
| DHDR10.02 | Send the consent change event before the viewlet | `OH.consentTargetChange` | `ContextManagementService` |
| DHDR10.03 | Present the PCOI viewlet | Modal iframe | `dhdr-consent-override.js` |
| DHDR10.04 | Support printing from the viewlet | `allow-modals` in the sandbox | `history.jsp` |
| DHDR11.01 | Handle success and failure from the viewlet; assume success when no timely response | Message classification; re-query on success or silence | `PcoiViewletMessageParser`, `RecordDhdrViewletOutcome2Action` |
| DHDR11.02 | Re-submit the search automatically after the override | Stored period re-run on the server | `DhdrConsentOverrideService` |
| DHDR12.01 | ODB Formulary link on the prescribing screen | Configurable link, opens in a new window | `rxLinks.jsp` |
| DHDR12.02 | EAP (SADIE) link on the prescribing screen | Configurable link | `rxLinks.jsp` |
| DHDR13.01 | Print all events, expanded, most recent first, with items a to h on every page | Section 9 | `DhdrHistoryPdfComposer`, `PrintDhdrHistory2Action` |
| DHDR13.02 | Report of temporary consent unblock requests, searchable by last name and patient ID | Admin report | `ViewDhdrConsentReport2Action`, `DhdrConsentReportLoader` |
| DHDR14.01 | Notify the user of errors, warnings and information, including no response; code, description, severity, date and time; no admin role needed | Section 10 | `DhdrNotice`, `history.jsp` |
| DHDR15.01 | Log every interaction, success or failure, items a to j | `dhdr_transaction_log`. Item j: the guide's current search returns no MessageHeader, so the search Bundle id is logged with the MedicationDispense ids. | `DhdrTransactionLogPersister` |
| DHDR15.02 | Log every consent override request | `dhdr_consent_override` linked to the search transaction and its response status | `DhdrConsentOverridePersister` |

### 14.2 Connectivity requirements this change relies on or completes

| ID | Status |
|---|---|
| OAG01.01 to OAG01.05, OAG04.01, OAG04.02 | Already met by the ONE ID foundation; DHDR uses it unchanged. |
| OAG02.01 | Completed here: toolbar values are captured and used; no endpoint is hard-coded. |
| OAG02.02 | Service label and endpoint value in `dhdr_config`, restricted to `_admin.dhdr.config`. |
| OAG02.03, OAG03.02 | Configurable response timeout aligned to the gateway's; a warning when no response arrives. |
| OAG03.01 | Gateway response codes identified and reported (section 10). |
| VF01.01, VF01.03 | The PCOI viewlet is used; its location comes from the toolbar. |
| VF02.01, VF02.02 | Rendered in the browser; `appLanguage` set from the user's language. |
| VF03.02 | The viewlet lives inside a CARLOS page, which the existing logout broadcast closes. The browser check asserts this. |
| VF04.01, VF04.02, VF05.01 | Success and failure identified; the page waits for the result; bounded reload attempts, then the user is told and the operation is cancelled. |
| VF06.01 | Viewlet attempt recorded on `dhdr_consent_override`. |
| CM01.02 | CMS endpoint from the toolbar. |
| CM02.01 to CM02.03, CM03.01, CM04.01 | Section 6; hub topic exists before any context is set. |
| CM05.01, CM08.01, CM08.02 | Wait for acknowledgement; three automatic attempts; manual retry; missing data named. |
| CM06.01 | Prevented: one patient context per session. CM06.02 therefore does not apply. |
| CM06.03 | `Patient-close` after every viewlet session. |
| CM07.01 | `cms_context_log`. |
| VF01.02, VF03.01, CM01.01 | Not in this change (section 1). |

---

## 15. Delivery sequence

Each step is one commit that compiles and passes its own tests.

1. **ONE ID extension** (section 5) with its tests.
2. **Persistence:** migration, entities, DAOs, DAO tests, and every file in section 12 that
   concerns the schema.
3. **Search core:** settings, availability, endpoint, request composition, parsers, gateway
   wrapper, search service, transaction log.
4. **Search presentation:** assemblers, view models, the page, search action, the five views,
   notices, print.
5. **Consent override:** `integration.cms`, PCOI launch and message handling, the decision and
   outcome actions, the page script.
6. **Administration and prescribing screen:** settings, consent report, transaction log, admin
   menu, per-user default, coverage links, language bundles.
7. **Documentation and browser check**, then the full verification run.

I will push to `claude/nifty-mccarthy-u1extw` and open no pull request unless you ask for one.

---

## 16. Risks

| Risk | Mitigation |
|---|---|
| A protocol detail in section 3 differs in Ontario Health's test environment | Each is confined to one class and one test fixture set. |
| The ONE ID extension touches security-critical code | Additive only; the token and grant checks are unchanged; lifetime tied to the access token; covered by extended conformance tests. |
| Large histories | Page size, event limit, response-size ceiling and timeout are all bounded and configurable; truncation is always shown. |
| The viewlet reports its outcome through the browser | Treated as a hint; the re-query decides what the user sees. |
| The legacy prescribing page is fragile | One placeholder element and one script; no change to its existing logic. |
