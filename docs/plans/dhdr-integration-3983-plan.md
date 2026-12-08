# Ontario DHDR integration: design and implementation plan (issue #3983)

**Status: proposed, revision 2, awaiting approval. No implementation code has been written.**

This plan covers the Digital Health Drug Repository (DHDR) viewer for Ontario: searching a
patient's dispensed-drug and pharmacy-service history through the ONE Access Gateway, the five
mandated views, the temporary consent override through the Provincial Consent Override Interface
(PCOI) viewlet, printing, reporting, error handling and audit logging.

It is written against the OntarioMD *EMR DHDR Requirements v3.0 Final* (DHDR01.01 to DHDR15.02,
all Mandatory) and builds on the ONE ID and ONE Access Gateway foundation already on `develop`
(`io.github.carlos_emr.carlos.integration.oneid`). It replaces Phases 2 and 3 of the older plan in
issue #3983, which predates that foundation.

Section 2 lists the decisions I need from you. Section 16 maps every OntarioMD requirement to
the class or screen that meets it.

## What changed in revision 2

Revision 1 was checked three ways: every repository claim against the code, every protocol claim
against Ontario Health's published documents, and every OntarioMD requirement against the design.
The check found errors and gaps. The ones that would have stopped DHDR from working:

| Area | Revision 1 said | What is true, and what the plan now does |
|---|---|---|
| ONE ID settings | Scopes and gateway products are "administrator configuration, no code change" | The settings screen has no field for gateway scopes, resource profiles or subscribed products, and the gateway refuses any service that is not recorded as subscribed. Nothing could ever be sent. Section 7 adds those fields. |
| Authorisation request | Not mentioned | Ontario Health requires a `_profile` parameter with the scope for profiled resources such as DHDR. The foundation never sends it. Section 7 adds it. |
| Access-token lifetime | Not mentioned | The foundation holds a nominal 10-minute access token and deliberately has no renewal. Section 6.5 designs the reconnect path; decision D11 covers renewal. |
| CMS event address | `POST {hub.url}/{hub.topic}` | `POST {hub.url}` with the topic inside the message, as the guide's sample request and the sequence diagram both show. |
| CMS message layout | Flat `hub.event`, `hub.topic`, `context[]` | Nested under `event`, each context entry a `key` and a `resource`. |
| Hub topic | Use `contextsessionid` when present | The topic always comes from `createHubTopic`. `contextsessionid` is no longer captured. |
| Practitioner identity | From the CARLOS provider record | The viewlet rejects a practitioner whose identifier differs from the ONE ID token's `rid` claim, so the identifier is taken from that claim first. |
| Gateway errors | "Patient not found (404)", timeout is a silent wait | The gateway uses 404 for an unsupported resource and reports a back-end timeout as HTTP 500. Section 12 no longer infers meaning from a status alone. |
| Action order | Availability, privilege, method | The contract test allows only the privilege check before the method check. The order is now privilege, method, availability. |
| Viewlet failures | "Bounded reload attempts" stated, not designed | Section 6.4 designs load confirmation, three attempts, per-attempt logging and what the user sees. |
| Location context | The matrix said sent; the text said omitted | Section 8 defines when it is sent. |
| Field lists | Asserted | Section 5.3 maps every mandated display item to its place in the response. |
| Enforcement files | 13 listed | Section 14 adds the ones that were missed: the CDS export hash chain and table counts, the encrypted-column registry, the Spring bean file, the browser-check manifest, and others. |

Also new in this revision, at your direction: section 11 follows the current CARLOS UI standard
(the shared Bootstrap 5 page head, Font Awesome 6 icons).

### Final recheck of revision 2

Revision 2 was then checked once more, in the same three ways. About 240 of its statements
held. These did not, and are corrected in the text below:

| Area | Revision 2 said | What is true, and what the plan now does |
|---|---|---|
| Reconnecting ONE ID | The existing connect form is enough, and no ONE ID change is needed | A session opened with ONE ID never uses a reconnected grant, the authority picker always ends on the ONE ID account page, and a second window cannot be watched. Sections 6.5 and 7 design a same-window return and three ONE ID changes. DHDR also requires step-up mode. |
| ONE ID settings screen | Three fields are missing | The gateway cannot be switched on from the screen at all: it has no field for the mTLS key alias. Section 7 adds the gateway fields. |
| CMS events | The organisation-change event is out of scope; a language change is not mentioned | The guide requires an organisation-change and a language-change event when either differs from what was last sent. Section 8 adds both, and the rule for the practitioner identifier. |
| CMS message encoding | Not stated | A repository policy test forbids a HAPI JSON encoder outside one DSTU3 class. The message is built with Jackson. |
| Gateway HTTP 500 | A back-end timeout | Also a back-end error or a token the gateway could not validate. Section 12 no longer says "not responding" for it. |
| `authzid` | Assigned by ONE ID | Ontario Health's documents disagree on who creates it. Section 3.3 states both readings and which the plan follows. |
| Search parameters | The oldest query shape sends `patient.birthdate` | That statement spells it `patient.birthDate`; the three published statements differ in names and letter case. Section 5.1 sends each as its statement spells it. |
| Security-object test | The seed contract test checks the DHDR names | It reads only names written out in a call, so it would not see constants. Section 9 adds a DHDR test. |
| Test class names | `*Test` | The build accepts only `*UnitTest` and `*IntegrationTest` for new packages. |
| Files that change together | Complete | Section 14 adds `package.json`, a third encrypted-data test, and the four ONE ID classes of the reconnect path. |
| Default links | All three answered | OntarioMD's Exceptional Access Program address did not answer; the default is the province's current page. |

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
- The extension of the ONE ID foundation that DHDR cannot work without (section 7).

**Not included**

- A general viewlet registry and "contextual launch" list for other provincial services
  (VF01.02, VF03.01, CM01.01). These are Mandatory in the OntarioMD connectivity specification
  but belong to no DHDR requirement. The CMS client and viewlet code here are written so that
  work can reuse them.
- The CMS `userLogout` event (decision D12) and `OH.consentTargetClear`, which no requirement
  or guide rule makes mandatory.
- Access-token renewal in the ONE ID foundation (decision D11).
- DHIR (#3972), eConsult, and reconciliation of EMR prescriptions against DHDR events, which the
  OntarioMD specification puts out of scope.

---

## 2. Decisions that need your approval

| # | Decision | Recommendation | Reason |
|---|---|---|---|
| D1 | Extend the ONE ID foundation | Yes, as section 7 lists: capture `toolbar`, `authzid` and the `rid` claim; store them encrypted on the grant; send `_profile`; add the settings fields the gateway needs (mTLS key alias and password, origin, scopes, resource profiles, subscribed products); add three gateway request options; and make a ONE ID reconnect usable (grant order, a return destination, the authority picker). | Without each of these DHDR either cannot be sent, cannot open the consent viewlet, or stops working ten minutes after sign-in. All but the grant order add to the foundation; that one corrects a defect, and loosens no check. |
| D2 | Default query shape | The current Ontario Health search (`Bundle?composition.patient.identifier=…`, capability statement dated 2025-03-12). Two older published shapes stay selectable by an administrator. | OntarioMD's 2023 text names the endpoint `MedicationDispense`; Ontario Health has since published two newer shapes. The endpoint value has no default: Ontario Health supplies it at onboarding. |
| D3 | Privileges | Clinical use, including the consent decision: `_rx` read, checked against the patient, plus `_oneid.use` (enforced by the gateway). New `_admin.dhdr.config` and `_admin.dhdr.audit`. Saving a personal default: `_pref` write. | Matches how the Rx module is guarded. The override itself is authorised by Ontario Health inside the viewlet under the user's own ONE ID. Stricter alternative: require `_rx` write to choose Continue. |
| D4 | New packages | `integration.dhdr` and `integration.cms`. | CMS is a separate provincial service with its own logging requirement (CM07.01) and will be needed by DHIR and other viewlets. |
| D5 | Schema | One Ontario migration, `on/V1.0.84`, adding six tables and one column (section 9). | Each table answers a named logging or configuration requirement. |
| D6 | Spring wiring | DHDR and CMS beans are `@Lazy` component-scanned services. The new ONE ID resolver is declared in `applicationContextOneId.xml`. | The ONE ID context is lazy so that BC installs still start, and its cipher bean cannot be injected by type. Ontario billing forbids `@Lazy`; this is the one deliberate departure. |
| D7 | Viewlet origin allowlist | New server-file property `oneid.viewlet.allowedOrigins` with **no default**. The consent override reports "not configured" until an administrator sets it from the onboarding packet. | The viewlet address comes from the token response and is loaded in the user's browser. Revision 1 proposed a default; the developer guide shows two different example origins, so neither is safe to assume. |
| D8 | Provenance | New code is written from the public OntarioMD and Ontario Health documents and from CARLOS code only. | I have not read OSCAR 19 or Open-O source. I did read issue #3983 at your direction; it summarises the fork's implementation, including its older query shape. Section 3.4 answers your question about using the fork's code. |
| D9 | Files under `database/` | Approving this plan approves creating the migration and updating `database/mysql/migration/README.md` and `database/mysql/schema-contract/on.json`. | `CLAUDE.md` lists `database/**` as protected. The tool settings contain both an allow rule for new `on/V1.0.*` migration files and a deny rule for writing anything under `database/`, and deny rules win. If a write is refused I will not work around it; I will give you the content to place. |
| D10 | Delivery | Seven commits on `claude/nifty-mccarthy-u1extw`, each compiling and passing its tests (section 17). No pull request until you ask. | About 125 small production classes, 6 JSPs, 4 scripts and 55 test classes. |
| D11 | Access-token lifetime | Ship with a reconnect that returns the user to the pending search (section 6.5). It needs three small ONE ID changes and step-up mode switched on. Decide token renewal separately, as a ONE ID change. | The foundation requests no refresh token by design, and its own plan says any renewal must be built with cross-node locking. OAG01.05 ("refresh tokens when they expire") is therefore not fully met by the foundation today, and I will not claim it is. |
| D12 | CMS `userLogout` | Not in this change. | It needs a hook in the ONE ID logout path, which revokes grants in four places. Neither OntarioMD nor Ontario Health's guide makes it mandatory. Consequence: after a consent override, the organisation and practitioner context stays in CMS after the user leaves; the developer guide says a lost context session is cleared from the CMS cache after 8 hours, when the ONE ID session expires. The patient context is always closed. |
| D13 | Two consent sessions at once | Refuse the second, name the reason, and offer "close the other session and continue here". | CM06.01 requires warning the user when two context-aware windows may be open, and suggests a control that prevents it instead. With the control in place, neither the warning nor the per-user switch in CM06.02 is required. |
| D14 | Optional items | Included: show or hide prescriber phone and pharmacy columns; gender and date of birth sent with the search. Not included: printing a filtered subset or the comparative layout; saving the printed viewlet form to the chart; search by patient name. | Each is a MAY in the specification. The excluded ones add risk or scope without a requirement behind them. |
| D15 | Commit sign-off | **Decided: yes.** Every commit from this revision's follow-up onward carries your `Signed-off-by` line. | The repository's DCO check requires it on pull-request commits. The first two plan commits were pushed before you answered and have none; repository rules do not let me rewrite them. The check accepts a maintainer's confirmation comment on the pull request for such commits. |

---

## 3. Sources, and what is and is not verified

### 3.1 Documents used

| Document | Version | How it was read |
|---|---|---|
| OntarioMD EMR DHDR Requirements, Business View, FHIR mapping workbook | 3.0 Final, 2023-09-18 | In full |
| OntarioMD EMR EHR Connectivity: ONE Access Gateway (2.3), Federation ID and SSO (2.3), Context Management (2.5), Viewlet Framework (2.5) requirements | Final | In full |
| Ontario Health Context Management System HL7 FHIR Implementation Guide | 1.0.1 (and draft consumer guide 1.0.2) | Every transaction, event, rule, response-handling, identifier, use-case and known-issue page (21 pages) and the profile definitions. The glossary, revision history, terminology and download pages were not read. |
| Ontario Health ONE Access Viewlet Framework Developer Guide | 1.7 | In full, including the PCOI appendix |
| Ontario Health viewlet sequence diagram (linked from that guide) | 2.6 | Decoded from the online diagram |
| ONE ID OAuth2 / OpenID Connect Specification | 1.6 | The authorisation request, token response, claims and error sections |
| ONE Access Gateway Transport Specification | 1.0 | In full |
| Ontario Health DHDR HL7 FHIR Implementation Guide (`ca-on-dhdr-r4`) | Profiles 4.0.1 to 4.0.3; consumer capability statement 2025-03-12 | Profiles, capability statements, search parameters, code systems and examples, through the guide's FHIR package. **The guide's narrative pages could not be opened** (the site returns "not found"), so its "HTTP Response Codes" page is unread. |

### 3.2 Confirmed from Ontario Health's own documents

- Toolbar keys `hub.url`, `pcoi_url`, `FHIR_iss`; the toolbar is Base64-encoded JSON in the token
  response, returned when the `toolbar` scope is requested.
- The developer guide and the sequence diagram have the EMR request the `azs` scope and take
  `authzid` from the token response. A client must never send both `azs` and `authzid` (error
  UAO-014). The OIDC specification describes this differently; see item 1 below.
- `_profile` is "mandatory only if the requested resource has a `_profile` associated to it" and
  is sent with the scope in the authorisation request.
- CMS: `POST {hub.url}/createHubTopic` creates the topic and "should always be called first"
  (sequence diagram); the sample request and the diagram send every event to `POST {hub.url}`;
  the event layout; the events and the required context for each; the profile addresses and
  required elements; the error body and code list; the rule that CMS checks the Organization
  against the token's organisation; that CMS ignores a second `OH.userLogin` on a topic.
- The DHDR consent target value
  `http://ehealthontario.ca/fhir/StructureDefinition/ca-on-medications-profile-MedicationDispense`.
- Viewlet launch parameters `launch`, `iss`, `inheritanceID`; the iframe sandbox list; the result
  arrives by `window.postMessage`; the success, error and cancel codes; "if the iframe closes with
  no message, treat it as cancelled and reload".
- DHDR search parameters for all three published shapes; for the current shape, "defaults to 120
  days back if no lower limit is provided", default page size 50 and "Health Number Version is
  not supported"; the response is a `searchset` Bundle of `document`
  Bundles; the reference chain from a dispense to its drug, prescriber, pharmacist and pharmacy;
  the dispense category codes; the consent block and temporary unblock outcomes.
- The gateway headers, its response-code table and its 60-second back-end timeout.

### 3.3 Still unconfirmed, to be settled in Ontario Health conformance testing

Each is isolated behind one class and one fixture set, so a correction is a one-place change.

1. **`authzid`:** Ontario Health's documents disagree. The developer guide and the sequence
   diagram say ONE ID assigns it when the EMR requests `azs`, and that the EMR extracts it from
   the token response. The OIDC specification says the initiating client creates the identifier
   and sends it as `authzid` in its own authorisation request, and lists `authzid` in neither
   its token-response table nor its ID-token claim table. The plan follows the developer guide
   and diagram, which are the documents written for viewlets: it reads a response member of that
   name and, as a defensive measure no document describes, also accepts a claim of that name in
   the validated ID token. If testing shows the other reading, the change is confined to the
   authorisation request (create and send the identifier, do not request `azs`).
2. **Toolbar shape:** the developer guide shows a flat object of addresses; the OIDC
   specification shows a wrapper holding a list of services with no addresses. Both are parsed;
   only the first yields usable values.
3. **CMS details:** whether the Organization identifier value is the UPI alone or `OID:UPI`;
   whether the health-card identifier system is spelled as the guide's profile has it (the
   default here) or as its sample message has it; whether the Practitioner entry is left out
   entirely for an unregulated user, or sent without an identifier as planned;
   how an unneeded Location is cleared on an organisation change; and one sentence in the guide
   that speaks of "POSTing to the hub.topic url" although its sample and the diagram post to
   the hub address.
4. **Authorisation:** the scope names Ontario Health registers; which of the three `_profile`
   spellings for DHDR in the OIDC specification applies, and how several values are separated
   in the request (the specification shows only one); whether `aud` is needed; whether the
   EMR's own request needs a consent scope for the viewlet to inherit; the exact forms of the
   `rid` claim (section 8); whether Ontario Health treats CMS as a product subscribed
   separately from DHDR, and its product version numbers.
5. **DHDR responses:** the HTTP status that accompanies a consent block; whether the block and
   the unblock notice arrive alone or inside the result Bundle; the shape of an empty result;
   the form of the paging link; whether an early explicit lower date is accepted for "all
   available events".
6. **DHDR data:** which element carries the pharmacy service type in real data; whether
   strength and dosage form are populated (Ontario Health's published example carries neither);
   and whether real documents use contained resources, and provincial or local product numbers
   in place of a DIN, as the profiles allow.
7. **Viewlet behaviour:** whether its inherited authorisation survives the expiry of the EMR's
   access token; whether it navigates to the ONE ID sign-in origin inside the frame, which the
   page's frame policy would then need to allow; whether printing works under the mandated
   sandbox.
8. **Two default links.** OntarioMD's address for the disclaimer form is on a retired site;
   the form now lives at `https://forms.mgcs.gov.on.ca/en/dataset/014-5056-87`, the proposed
   default. OntarioMD's address for the Exceptional Access Program did not answer; the proposed
   default is the province's current page (section 13). Both are settings.

Nothing can go live without Ontario Health onboarding, credentials and conformance testing.

### 3.4 Can the open items come from the Open-O fork's code?

They could be read there, but I recommend against it, for four reasons.

- This session's repository access is limited to the `carlos-emr` repositories. The fork is not
  among them.
- The ONE ID module was built under a clean-room protocol whose charter classes the fork's
  sign-on code as material implementers must not read. DHDR extends that module.
- The fork is not authoritative. Issue #3983 shows it used the older `MedicationDispense` search
  that Ontario Health has since replaced.
- Ontario Health's own documents settled all but the eight items above, and those are exactly
  the things conformance testing exists to settle.

If you still want it consulted, the route that keeps the clean-room record intact is the existing
`/cleanroom-spec` command, run in a separate session that never writes ONE ID or DHDR code and
produces a written description of those eight items only.

---

## 4. Architecture

### 4.1 Layering

DHDR follows the Ontario billing module's three layers (`docs/billing-ontario-module.md`,
`docs/architecture/layer-names.md`).

```mermaid
flowchart TB
    subgraph HTTP["HTTP boundary: integration.dhdr.web"]
        A["*2Action<br/>privilege, method gate, availability,<br/>parse to *Command, delegate, return"]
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
    subgraph FND["Foundation"]
        G["OneAccessGatewayClient (existing)"]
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

- Actions are thin and single-purpose: one route, one class, constructor injection, no
  `?method=` dispatch.
- **Order inside every action:** privilege check, HTTP method gate (405 with `Allow`),
  availability gate (404, see below), parse the request into a typed `*Command`, delegate, then either set
  `request.setAttribute("model", viewModel)` and return a result, or write a direct response and
  `return NONE`. The privilege check comes first because the GET-rejection contract test allows
  nothing except `SecurityInfoManager` to be touched before a GET is refused.
- **Two availability levels.** The clinical routes (`dhdr/history`, `search`, `resume`, the
  consent and viewlet routes, `print`, `searchDefault`) need Ontario, DHDR enabled and DHDR
  configured. Configured means the endpoint value is set and the ONE ID gateway and step-up
  modes are both on (section 6.5). The administration routes and `dhdr/rxLinks` need only
  Ontario: the settings page must be reachable in order to enable DHDR, it names whatever is
  missing, and the two coverage links are required whether or not DHDR is on.
- Assemblers hold presentation logic only and never write. View models are immutable records
  whose fields are already formatted. JSPs render from `${model.*}` with `<carlos:encode>` and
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

### 4.3 Routes and actions

All in `struts-integration.xml` (package `integration`); `struts.xml` is not touched.

| Route | Method | Class | Result |
|---|---|---|---|
| `dhdr/history` | GET | `ViewDhdrHistory2Action` | `WEB-INF/jsp/dhdr/history.jsp` |
| `dhdr/search` | POST | `SearchDhdr2Action` | JSON, `NONE` |
| `dhdr/resume` | GET | `ResumeDhdrSearch2Action` | 303 redirect to `dhdr/history`, or `WEB-INF/jsp/dhdr/resume.jsp` when no search is pending |
| `dhdr/consentDecision` | POST | `RecordDhdrConsentDecision2Action` | JSON, `NONE` |
| `dhdr/consentContext` | POST | `SubmitDhdrConsentContext2Action` | JSON, `NONE` |
| `dhdr/viewletAttempt` | POST | `RecordDhdrViewletAttempt2Action` | JSON, `NONE` |
| `dhdr/viewletOutcome` | POST | `RecordDhdrViewletOutcome2Action` | JSON, `NONE` |
| `dhdr/print` | POST | `PrintDhdrHistory2Action` | PDF, `NONE` |
| `dhdr/searchDefault` | POST | `SaveDhdrSearchDefault2Action` | JSON, `NONE` |
| `dhdr/rxLinks` | GET | `ViewDhdrRxLinks2Action` | `WEB-INF/jsp/dhdr/rxLinks.jsp` (fragment) |
| `admin/dhdr/settings` | GET | `ViewDhdrSettings2Action` | `WEB-INF/jsp/admin/dhdr/settings.jsp` |
| `admin/dhdr/settings/save` | POST | `SaveDhdrSettings2Action` | 303 redirect |
| `admin/dhdr/consentReport` | GET, POST | `ViewDhdrConsentReport2Action` | `WEB-INF/jsp/admin/dhdr/consentReport.jsp` |
| `admin/dhdr/transactionLog` | GET | `ViewDhdrTransactionLog2Action` | `WEB-INF/jsp/admin/dhdr/transactionLog.jsp` |

`dhdr/resume` is where ONE ID returns the user after a reconnect (section 6.5). It reads the
pending search from the session and removes it; nothing else is written.
`dhdr/consentContext` is the user-triggered retry that CM05.01 requires, and carries the
"continue here" choice of decision D13. The consent report accepts POST for filtered searches so
a patient's last name never appears in a URL or an access log.

### 4.4 Class inventory

**Presentation**

| Assembler | View model | Rendered by |
|---|---|---|
| `DhdrHistoryViewModelAssembler` | `DhdrHistoryViewModel` | `history.jsp` (page shell: EMR patient identity, default period, disclaimer, labels) |
| `DhdrResumeViewModelAssembler` | `DhdrResumeViewModel` | `resume.jsp` (ONE ID is connected; reopen DHDR from the chart) |
| `DhdrSearchResultViewModelAssembler` | `DhdrSearchResultViewModel` with `DhdrEventRow`, `DhdrEventGroup`, `DhdrIdentityComparison`, `DhdrNotice`, `DhdrFilterOptions`, `EmrMedicationRow` | JSON for the results region |
| `DhdrRxLinksViewModelAssembler` | `DhdrRxLinksViewModel` | `rxLinks.jsp` |
| `DhdrSettingsViewModelAssembler` | `DhdrSettingsViewModel` | `settings.jsp` |
| `DhdrConsentReportViewModelAssembler` | `DhdrConsentReportViewModel` | `consentReport.jsp` |
| `DhdrTransactionLogViewModelAssembler` | `DhdrTransactionLogViewModel` | `transactionLog.jsp` |

**Commands, results and validators**

| Kind | Classes |
|---|---|
| `command/` | `DhdrSearchCommand`, `DhdrConsentDecisionCommand`, `DhdrConsentContextCommand`, `DhdrViewletAttemptCommand`, `DhdrViewletOutcomeCommand`, `DhdrSettingsUpdateCommand`, `DhdrSearchDefaultCommand`, `DhdrConsentReportCommand` |
| `dto/` | `DhdrSettings`, `DhdrSearchPeriod`, `DhdrSearchDefault`, `DhdrPatientIdentity`, `DhdrDispenseEvent` (with `DhdrPrescriber`, `DhdrPharmacy`), `DhdrOutcomeIssue`, `DhdrSearchResult`, `DhdrPendingSearch`, `DhdrGatewayExchange`, `DhdrEndpoint`, `EmrMedicationRecord`, `PcoiViewletLaunch`, `PcoiViewletMessage` |
| `validator/` | `DhdrSearchValidator`, `DhdrConsentDecisionValidator`, `DhdrSettingsValidator` |

**Services (`integration.dhdr.service`)**

| Class | Role |
|---|---|
| `DhdrAvailabilityResolver` | Available, not Ontario, disabled, not configured, or schema not ready. Fails closed. |
| `DhdrSettingsLoader`, `DhdrSettingsPersister` | Read the single settings row; save it with optimistic versioning and an audit entry. |
| `DhdrSearchDefaultResolver`, `DhdrSearchDefaultPersister` | The user's default, then the clinic's, then 120 days; save the user's default. |
| `DhdrPatientIdentityLoader` | Builds the patient identity from `Demographic` and reports missing mandatory data. |
| `DhdrEndpointResolver` | Builds the target from the toolbar issuer and the endpoint value; checks the origin against the server allowlist. |
| `DhdrSearchRequestComposer` | Builds the query for the selected shape and period (section 5.1). |
| `DhdrGatewayService` | Wraps `OneAccessGatewayClient`; the only DHDR class that touches gateway types. |
| `DhdrBundleParser` | Parses search Bundles (HAPI FHIR R4) into `DhdrDispenseEvent` records and the DHDR patient identity (section 5.3). |
| `DhdrOperationOutcomeParser` | Parses and classifies issues: consent block, temporary unblock, errors (section 5.4). |
| `DhdrSearchService` | The search use case end to end (section 5). |
| `DhdrPendingSearchService` | Keeps and takes back the one pending search (`DhdrPendingSearch`: patient number, period, time) held in the HTTP session across a ONE ID reconnect (section 6.5). |
| `DhdrTransactionLogPersister`, `DhdrTransactionLogLoader` | Write a log row in its own transaction; page the log. |
| `DhdrResultCacheService` | Short-lived in-memory results for printing (section 10). |
| `DhdrEmrMedicationLoader` | The patient's EMR prescriptions for the comparative views. |
| `DhdrConsentOverrideService` | The consent workflow end to end (section 6). |
| `DhdrConsentOverridePersister`, `DhdrViewletAttemptPersister`, `DhdrConsentReportLoader` | Record decisions, viewlet attempts and outcomes; load the report. |
| `PcoiViewletLaunchResolver` | Builds and validates the viewlet launch address from the toolbar. |
| `PcoiViewletMessageParser` | Classifies the codes the viewlet reported. |
| `DhdrHistoryPdfComposer` | Builds the print PDF. |

**Support (static, no Spring):** `DhdrFhirSystems`, `DhdrMessages`, `DhdrDisplayDates`,
`DhdrGenders`, `DhdrRegulatoryBodies`, `DhdrLogRedaction`.

**Persistence:** entities `DhdrConfig`, `DhdrTransactionLog`, `DhdrConsentOverride`,
`DhdrViewletAttempt` with one DAO each; in `integration.cms`, `CmsContextSession`,
`CmsContextLog` and their DAOs.

**Views and scripts:** six JSPs (the five pages above and the fragment);
`share/javascript/dhdr/dhdr-history.js`, `dhdr-views.js`, `dhdr-consent-override.js`,
`dhdr-rx-links.js`; `share/css/dhdr.css`.

---

## 5. Search

### 5.1 Request

`DhdrSearchRequestComposer` supports the three shapes Ontario Health has published. The
administrator selects one; the endpoint value (the path after the toolbar's `FHIR_iss`) is entered
from the onboarding packet.

| Setting | Request |
|---|---|
| `DOCUMENT_BUNDLE_2025` (default) | `composition.patient.identifier={system}\|{HCN}`, `composition.patient.birthdate`, `composition.patient.gender`, `composition.type=http://loinc.org\|29550-1`, `composition.medicationdispense.whenprepared`, `_sort=-whenprepared`, `_count` |
| `DOCUMENT_BUNDLE_2023` | `patient.identifier`, `patient.birthDate`, `patient.gender`, `whenprepared`, `composition-type` |
| `MEDICATION_DISPENSE_LEGACY` | `patient.identifier`, `patient.birthDate`, `patient.gender`, `whenprepared` (the 2023-03-10 statement; the 2022 consumer statement lists only the identifier and `whenprepared`) |

Parameter names are sent exactly as each statement spells them, including letter case
(`birthdate` in the current shape, `birthDate` in the other two).

Rules common to all three:

- The health card number is sent without its version code (the current statement says the
  version is not supported). Date of birth is always sent: the current statement requires it
  with a health card number and the other two mark it mandatory. Gender is sent only when the
  EMR value maps to a FHIR gender.
- **Days back** sends `ge{today − N}`. **Date range** sends `ge{from}` and `le{to}`. **All
  available events** sends `ge{configured early date}`, because the current statement says the
  service otherwise defaults to 120 days (the older two are silent, and an explicit date is
  harmless there); the page still shows "All available events" as the period.
- The request is `GET`, `Accept: application/fhir+json`, service code `DHDR`, clinical privilege
  `_rx` read with the patient number, a fresh `X-Request-Id` for every call, and the gateway
  profile's own read timeout (60 seconds by default), so the wait matches the gateway's
  (OAG02.03).
- Paging follows the Bundle's `next` link only when it has the same origin and base path, and
  stops at the event limit or the overall deadline. A truncated result is always labelled.

### 5.2 Flow

1. The user clicks **DHDR** in the link bar of the prescribing screen. `ViewDhdrHistory2Action`
   renders the page shell for that one patient.
2. The page posts to `dhdr/search` with the default period. The user can change the period and
   search again; that never changes a default.
3. `SearchDhdr2Action` checks `_rx` read for the patient through the existing
   `RxRequestedPatientAccess`, rejects anything but POST, checks availability, builds a
   `DhdrSearchCommand` and calls `DhdrSearchService`.
4. `DhdrSearchService`:
   1. validates the period;
   2. loads the patient identity; if the Ontario health card number or date of birth is missing
      it stops, sends nothing, and reports what is missing;
   3. obtains the launch context for the user's live ONE ID grant; with no usable grant it
      returns "connect ONE ID" (section 6.5);
   4. resolves the endpoint, composes the request and calls the gateway;
   5. classifies the response, parses the Bundle, and follows paging;
   6. writes one `dhdr_transaction_log` row per gateway call, and one for a search that was
      refused before anything was sent;
   7. caches the result for printing and returns it.
5. `DhdrSearchResultViewModelAssembler` produces the display model: events most recent first,
   drug events and pharmacy-service events separated, groups, filter values, the identity
   comparison, the EMR medication list, totals, the search period and any notices.

### 5.3 Where each displayed item comes from

References inside a document Bundle are `urn:uuid:` addresses, resolved within that document.
The chain, confirmed in Ontario Health's example:
`MedicationDispense.medicationReference` to the Medication;
`authorizingPrescription` to the MedicationRequest, whose `requester` is a PractitionerRole
linking the prescriber; `performer.actor` to a PractitionerRole linking the pharmacist and the
pharmacy Organization. The older shape carries the Medication, Patient, Practitioner,
Organization and MedicationRequest as resources contained in the dispense (`#id` references)
and points at Practitioner and Organization directly. The parser resolves all three forms:
entries in the same document, contained resources, and direct references.

**Drug dispense events** (DHDR04.01 a to p, DHDR06.01 b to h)

| Item | Source, in the order tried |
|---|---|
| a Dispensed date | `MedicationDispense.whenPrepared` |
| b Pickup date | `MedicationDispense.whenHandedOver` |
| c Generic name | `Medication.code.coding` with system `…/ca-drug-gen-name`, `display`; else `Medication.code.text` |
| d Strength | Medication extension `ext-medication-strength-description`, or the older `ca-on-medications-ext-medication-strength` named in OntarioMD's mapping workbook; else `Medication.ingredient.strength`; else `Medication.amount` |
| e Dosage form | `Medication.form.text`; else `Medication.form.coding.display` |
| f Dose | `dosageInstruction.doseAndRate.dose[x]`, value with unit |
| g Frequency | `dosageInstruction.timing`, rendered as "N times per period". The pharmacy's own wording (`dosageInstruction.text`) is shown beside it, because in Ontario Health's example the two disagree. |
| h Days' supply | `daysSupply.value`, with its unit or "days" |
| i Quantity | `quantity.value` and `quantity.unit` |
| j Refills remaining | extension `ca-on-medications-ext-refills-remaining`; else the older `medicationdispense-refillsRemaining` |
| k Quantity remaining | extension `ca-on-medications-ext-quantity-remaining`, value with unit; else the older `…quantityRemaining` |
| l, m Prescriber name | prescriber `Practitioner.name.given`, `.family` |
| n Prescriber phone | prescriber `PractitionerRole.telecom` or `Practitioner.telecom`, system `phone` |
| o Pharmacy | pharmacy `Organization.name` |
| p Pharmacy fax | pharmacy `Organization.telecom`, system `fax` |
| Detail b DIN or PIN | `Medication.code.coding` `code` where the system is `http://hl7.org/fhir/NamingSystem/ca-hc-din` (DIN), or ends in `ca-on-provincial-pin` or `ca-on-local-pin` (PIN). The label says which. |
| Detail c Reason for use | `MedicationRequest.reasonCode.coding.display`, all of them; else `.text` |
| Detail d Current Rx number | `MedicationDispense.identifier.value` |
| Detail e Prescriber ID | prescriber `Practitioner.identifier.value` |
| Detail f Regulatory body | prescriber `Practitioner.identifier.system`, shown as the college's name from a fixed table of the Ontario licence identifier systems (physician, nurse, pharmacist, midwife and the others Ontario Health publishes); an unknown system is shown as it is, so nothing is hidden when the table lacks an entry |
| Detail g Pharmacist | dispenser `Practitioner.name` |
| Detail h Pharmacy phone | pharmacy `Organization.telecom`, system `phone` |

**Pharmacy service events** (DHDR07.01 a to h): a and b as above; c and d service type and
description from `MedicationDispense.type` when present, otherwise from the referenced
`Medication.code` (the PIN coding's `display`, then `code.text`); e Rx number from
`MedicationDispense.identifier.value`; f, g, h pharmacy name, pharmacist name and pharmacy fax as
above.

**When strength and form are absent.** Ontario Health's published example carries neither
element; it carries a product description coding (`hc-CCDD`) whose text includes both. That text
is then shown whole in the strength column and is not parsed. Grouping (DHDR04.02) uses generic
name, strength and dosage form when an event has both; otherwise it uses generic name and the
DIN or PIN, which can never merge two strengths, at the cost of not merging the same drug from
two manufacturers.

**Drug or service.** An event is a pharmacy service when `MedicationDispense.category` has the
code `service`, whichever code-system address accompanies it. Every other event, including the
`device` and `product` categories and an absent category, is listed with the drug dispenses and
labelled with its category when that is not `drug`.

**DHDR patient identity** (DHDR03.02): the document's `Patient` resource: given and family name,
the health-card identifier, gender, birth date.

**EMR medications** (DHDR05.02 a to j), from the patient's current and past prescriptions
(`Drug`), most recent first: a written date, else start date; b DIN (`regionalIdentifier`);
c brand name, else generic name, else custom name; d strength (`dosage` with `unit`); e dose
(`takeMin` to `takeMax`, with the dosage form as what is taken); f frequency (`freqCode`, with
PRN); g duration (`duration` with `durUnit`) and quantity (`quantity` with its dispensing unit,
`unitName`); h repeats; i refill duration and quantity; j prescriber name, or the recorded
outside prescriber. Archived prescriptions are included and labelled, because a comparison
against a dispensing history needs them. Where the views sort by "dispensed date", an EMR record
sorts by the date in item a.

**Counts** are computed from the parsed events, not taken from the Bundle's `total`. In FHIR
that field counts the resources the search matched, which here are documents; the one published
example cannot show the difference, so the plan does not depend on it.

### 5.4 Classifying the response

| What arrives | Classification |
|---|---|
| An OperationOutcome issue with code `suppressed`, or with detail code `CONSENT_EXISTS` | Consent block (section 6). The description is read from `details.text` and `diagnostics`; Ontario Health's two examples put it in different places. |
| An issue with detail code `CONSENT_TEMP_UNBLOCK` | Temporary unblock in effect: an information notice above the results |
| A successful response with no dispense events and no consent block | No records |
| Any other issue | Shown with its code, description and severity |

An OperationOutcome is looked for both as the whole response and as an entry inside the result
Bundle.

---

## 6. Consent override

### 6.1 Sequence

```mermaid
sequenceDiagram
    actor U as Clinician
    participant P as DHDR page
    participant S as CARLOS server
    participant G as ONE Access Gateway
    participant V as PCOI viewlet (iframe)
    P->>S: POST dhdr/search
    S->>G: DHDR search
    G-->>S: consent block
    S-->>P: mandated message + prompt
    U->>P: Continue, Refuse or Cancel (+ reason)
    P->>S: POST dhdr/consentDecision
    Note over S: decision recorded first, always
    alt Refuse or Cancel
        S-->>P: mandated message, shown briefly
    else Continue
        S->>G: POST hub.url/createHubTopic (once per ONE ID session)
        S->>G: POST hub.url  OH.userLogin (once per topic)
        S->>G: POST hub.url  Patient-open
        S->>G: POST hub.url  OH.consentTargetChange
        Note over S,G: wait for each acknowledgement, 3 attempts when none arrives
        S-->>P: viewlet launch address
        P->>V: open modal iframe
        P->>S: POST dhdr/viewletAttempt (loaded or failed)
        V-->>P: window.postMessage (success, error or cancelled)
        P->>S: POST dhdr/viewletOutcome
        S->>G: POST hub.url  Patient-close
        S->>G: DHDR search again (stored period)
        G-->>S: results + temporary unblock notice
        S-->>P: results
    end
```

### 6.2 Rules that matter for correctness

- The decision row is written before anything else happens, so Refuse and Cancel are always
  reported even if a later step fails. A reason is recorded for Continue and Refuse (DHDR09.04).
- The decision must reference a blocked search. The server checks that the referenced
  `dhdr_transaction_log` row belongs to this user and patient, recorded a consent block, and is
  recent. A browser cannot fabricate an override for another patient.
- The viewlet opens only after CMS has acknowledged every context event (CM05.01). OntarioMD's
  DHDR10.03 note allows not waiting; the stricter connectivity rule is followed.
- **Retries.** An event that receives no acknowledgement (timeout or transport failure) is sent
  again automatically, three attempts in total, with a new `X-Request-Id` each time and the same
  event `id` so CMS can recognise the repeat. The event `id` is the first attempt's
  `X-Request-Id`, as the developer guide advises. An explicit error from CMS is an answer, not
  silence: it is shown and not retried automatically. After either, the user can retry with one
  click (`dhdr/consentContext`); the decision is not recorded twice.
- Missing context data is reported by name and nothing is submitted (CM08.01).
- **One consent session at a time** per ONE ID session (decision D13). If one is already open in
  another window, the server refuses, says so, and offers to close the other and continue here.
  Taking over sends `Patient-close` for the other session, marks it superseded, and tells the
  other window to close its viewlet. A window in another browser learns of it on its next
  request.
- The viewlet's result is reported by the browser, because that is how the viewlet framework
  works. The server treats it as a hint. The re-query decides what the user sees: if access is
  still blocked, the consent message and prompt appear again.
- `Patient-close` is sent after every viewlet session, whatever the outcome (CM06.03). The guide
  requires it to carry the Patient resource of the chart being closed, so it is rebuilt from the
  patient number recorded on the context session; this also covers a take-over and a close that
  happens later. It can only be sent on one of the user's own requests, because the gateway
  needs the live session. If the user closes the browser instead, the context stays until the
  next DHDR action by that user, or until Ontario Health clears the context session (the
  developer guide says after 8 hours, when the ONE ID session expires). This is the limit behind
  "where possible" in CM06.03.

### 6.3 What the viewlet reports

`PcoiViewletMessageParser` reads the message's `successes` and `errors` lists and its `utility`
object. Each entry's `code` is itself a list, so one message can carry several codes.

| Reported | Meaning | What CARLOS does |
|---|---|---|
| `PCOI_CONSENT_SUCCESS_02` or `201` | The override reached DHDR | Close, `Patient-close`, re-query |
| `PCOI_CONSENT_SUCCESS_01` alone | Consent recorded; DHDR not confirmed | Same; the re-query decides |
| `PCOI_CONSENT_CANCELLED` | The user cancelled in the viewlet | Close, `Patient-close`, show that it was cancelled; the block remains |
| Any error code | The override failed | Tell the user, with the codes and reasons (VF04.01); close; `Patient-close`; the block remains and the user can start again |
| The frame closes with no message | Unknown | Close, `Patient-close`, re-query. OntarioMD says assume success; Ontario Health says treat as cancelled. Both end in a reload, so the outcome is logged as "no result reported" and the re-query decides. |

Messages are accepted only when both the origin and the source window match the iframe.

### 6.4 When the viewlet does not load (VF05.01, VF06.01)

- The page waits for the frame's `load` event for the gateway timeout period. Each launch is one
  attempt, recorded in `dhdr_viewlet_attempt` with the time, the viewlet address (origin and
  path only), the user, the status and any return codes.
- If the frame has not loaded in that time, the page reloads it: three attempts in total.
- If all three fail, the user is told the viewlet could not be opened, the operation is
  cancelled, and `Patient-close` is sent.
- Once the frame has loaded, CARLOS sets no time limit of its own (VF04.02). A cross-origin
  frame cannot be inspected, so "Reload" and "Close" stay available to the user throughout.

### 6.5 Access-token lifetime

The foundation holds a nominal 10-minute access token, requests no refresh token, and refuses
gateway calls once the token has expired. A reconnect creates a new grant.

- A search with no usable grant returns "connect ONE ID" with a button, and the server keeps a
  note of the pending search (patient number and period only) in the user's HTTP session for 15
  minutes.
- The button posts the existing `oneId/connect` form in the same window, naming a new return
  destination, `DHDR_RESUME`. When ONE ID sends the user back, `dhdr/resume` checks the user's
  access to that patient again and reopens the DHDR page with the saved period, where the
  search runs as on any open. With no note left, it says ONE ID is connected and asks the user
  to reopen DHDR from the chart.
- The same window is used on purpose. CARLOS pages are served with
  `Cross-Origin-Opener-Policy: same-origin` (one unrelated page excepted), so a page cannot
  watch a second window that has been to ONE ID and back, and the ONE ID account page sends no
  signal. After a reconnect the
  DHDR window is no longer tied to the chart window that opened it; nothing on the page depends
  on that tie.
- The foundation needs three changes for this to work, all found by reading its code (section
  7): the new return destination; the authority picker, which today always ends on the ONE ID
  account page; and the gateway's choice of grant, which today never tries a reconnected grant
  in a session that was opened with ONE ID.
- "Connect ONE ID" is the foundation's step-up mode, and `oneId/connect` is refused when that
  mode is off. DHDR therefore counts as configured only when the gateway and step-up modes are
  both on (section 4.1).
- Before starting the consent sequence the server requires a minimum of remaining token life
  (configurable, 120 seconds by default). Below that it asks the user to reconnect first.
- The user may spend longer in the viewlet than the token lasts. If so, the re-query answers
  "connect ONE ID"; after reconnecting, the search runs under the new grant. The temporary
  unblock belongs to the organisation at DHDR, so the new token sees the results. The old
  session's `Patient-close` cannot be sent and is recorded as not sent.
- A new grant has no hub topic; the next override creates one.

---

## 7. ONE ID foundation extension

Every change but one adds to the foundation. The exception is the order in which the gateway
looks for a grant, which corrects a defect.

| Change | Detail |
|---|---|
| Gateway grant order | `OneIdGrantEnforcementService.verifyActiveGrantForGateway` looks only at the Direct ONE ID Login grant when the session has one. Once that grant's token expires, a reconnect stores a new step-up grant that is never tried, so the gateway stays closed until the user signs out. The change: try the step-up grant first when the session holds one, then the direct grant, and use the first that passes every existing check. `OneIdStepUpService` already looks them up in that order. No check is loosened. |
| Return to DHDR | `OneIdReturnDestination` gains `DHDR_RESUME` (`/dhdr/resume`). The list stays closed, so the return address is still never taken from the request. |
| Return after the authority picker | A user with more than one authority is sent to the picker, and `OneIdUaoSelect2Action` then always redirects to the ONE ID account page. The change: when the callback sends the user to the picker it keeps the attempt's destination name in the session, and the picker's last redirect uses and removes it, falling back to the account page. |
| Capture launch parameters | `OneIdTokenExchangeClient` reads `toolbar` and `authzid` from the token response; `OneIdTokenValidator` keeps the validated ID token's `rid` values. They travel in a new record `OneIdLaunchParameters` whose `toString` is redacted. `TokenExchangeResult` and `OneIdVerifiedTokens` each gain one component and a compatibility constructor; `OneIdVerifiedTokens` has none today and seven call sites. |
| Store them | New nullable column `oneid_browser_grant.encrypted_launch_context`, sealed with the existing `{ONEID1}` cipher and bound to the grant. Written at the two places a grant is created, only when the gateway is enabled. Cleared wherever the access token is cleared: the entity setter (a plain assignment today, called with null at ten places) also clears it, and the seven bulk update statements in the grant DAO are extended. |
| Read them | New `OneIdLaunchContextResolver`: for a verified live grant, returns the toolbar values, `authzid`, the `rid` values and the token's remaining life. Toolbar lookup is by configured key, case-insensitive, because OntarioMD writes `PCOI_url` and the developer guide writes `pcoi_url`. Declared in `applicationContextOneId.xml` with explicit references. |
| Send `_profile` | New registration-profile field `approvedResourceProfiles`. `OneIdAuthorizationFlowService` adds `_profile` under the same condition as the gateway scopes. DHDR needs one value. The specification shows only a single value in the request, so if several are ever configured the separator (a space, as for scopes) must be confirmed first. `aud` is not sent; the specification makes the gateway the default. |
| Settings screen | `admin/oneId/settings` cannot switch the gateway on today: enabling it requires the gateway mTLS key alias, and the page has no field for it. The action already reads `gatewayMtlsKeyAlias`, `gatewayMtlsKeystorePassword`, `gatewayBaseOrigin` and `registeredGatewayScopes`; the page sends none of them. This change adds those four fields, plus resource profiles and subscribed gateway products with their four-part versions. The validator checks each. The identity fields the page also omits are filled from the chosen environment and are left alone. |
| Gateway request options | `targetOrigin(String)`: send to this origin instead of the profile's, accepted only if it is in the server-owned `oneid.gateway.allowedOrigins`; the audit row records the origin used. `retainErrorBody(boolean)`: keep the body of a response that is not 200, 201 or 204, at both places it is discarded today. `maxResponseBytesOverride(int)`: raise the 1 MiB default, never past the existing 4 MiB ceiling. |
| Viewlet allowlist | `OneIdDeploymentTrustRoots` reads `oneid.viewlet.allowedOrigins`. Its one public constructor has six call sites; a compatibility constructor keeps them compiling. |
| Readiness and inventory | `OneIdSchemaReadinessVerifier` requires the new column. `EncryptedDataCountLoader` gains a probe for it. |

What does not change: token validation, every check a grant must pass, the bearer token's
custody, mTLS, the PHI-free gateway audit, and the rule that the browser-editable database can
never widen a trust boundary.

Three things to know:

- The registration profile is stored as JSON and read strictly, so a WAR older than this change
  cannot read a profile saved by this one. A rollback needs the profile re-saved.
- The readiness verifier runs when a profile is validated or activated, not at sign-in. An
  install that somehow runs this WAR without the migration would fail on grant reads. Packaged
  upgrades run migrations before the application starts.
- The clean-room verifier seals each ONE ID slice at its own recorded commit, so editing ONE ID
  code afterwards does not break a seal. For every commit after its recorded base it requires a
  sign-off (decision D15) and a signature that verifies against the repository's allowed
  signers or GitHub's own key. It also requires the licence header on new files under `src/`,
  `database/` and `scripts/`. Its workflow runs only on pushes to `develop`, `main` and release
  branches that touch the clean-room files, so it does not run on this branch. I did not run
  it; ten commits on `develop` since its base have no sign-off, which is enough for it to fail
  there already. This session's commits are signed with the session's own key; whether the
  verifier's allowed list includes that key is for you to confirm before a merge.

---

## 8. Context Management client (`integration.cms`)

| Class | Role |
|---|---|
| `CmsEndpointResolver` | Reads the CMS address from the toolbar key (default `hub.url`); keeps its base path; requires its origin in `oneid.gateway.allowedOrigins`. Never hard-coded (CM01.02). The published example address is on a different host from the gateway, so the administrator must list both. |
| `CmsUserContextLoader` | Builds the organisation, location, practitioner and language for the signed-in user. |
| `CmsEventComposer` | Builds the message: `timestamp` (UTC, sub-second), `id`, and `event` holding `hub.topic`, `hub.event` and `context`, each context entry a `key` and a FHIR R4 `resource`. Every resource carries `meta.profile` in the form the guide's usage notes and samples give, `http://ehealthontario.ca/fhir/StructureDefinition/ca-on-cms-profile-<Resource>\|1.0.0`. The whole message, resources included, is built as a Jackson tree with no HAPI encoder: the resources are small and fixed, and `FhirJsonEncodingPolicyUnitTest` allows a HAPI encoder in one class only, a DSTU3 adapter that does not fit R4. |
| `CmsResponseParser` | Reads the CMS reply: success, or `status`, `code`, `reason` and `errorCodes`. A reply may have no body. |
| `CmsRealIdentityParser` | Reads the ONE ID `rid` values into a licence system and number, "not a regulated provider", or "absent". |
| `ContextManagementService` | `ensureHubTopic`, `userLogin`, `organizationChange`, `languageChange`, `patientOpen`, `consentTargetChange`, `patientClose`. Bounded retries. Every attempt logged. |
| `CmsContextSessionPersister`, `CmsContextLogPersister` | The topic for each grant; the log, written in its own transaction. |
| `CmsEvents`, `CmsIdentifierSystems`, `CmsProfiles` | Event names, identifier systems, profile addresses. |

Calls go through `OneAccessGatewayClient` with service code `CMS`, `Content-Type:
application/json`, and the gateway's headers. `integration.cms` knows nothing about DHDR: the
caller passes the patient and the consent target.

**Which event, when.** All of this happens just before a viewlet is opened, never at ONE ID
sign-in. CM02.02 allows either moment, and this way no clinic context is sent for users who
never open a viewlet.

| Event | Sent | Carries |
|---|---|---|
| `createHubTopic` | Once per ONE ID grant, before anything else | Nothing |
| `OH.userLogin` | Once per topic. CMS ignores a second one, so it is never repeated. | Organization, Practitioner, Location when the rule below applies, Parameters with `appLanguage` only |
| `OH.Organization-change` | Only when the organisation selected on the grant differs from the one last sent on the topic. The foundation allows a switch inside one grant in some configurations. | Organization, and Location when the rule applies |
| `OH.languageChange` | Only when the user's language differs from the one last sent on the topic | Parameters with `appLanguage` only |
| `Patient-open` | Every consent sequence | Patient |
| `OH.consentTargetChange` | Every consent sequence | Parameters with `consentTarget` only; the guide says unchanged parameters "shall not be included" |
| `Patient-close` | After every viewlet session | The same Patient, which the guide requires |

`cms_context_session` records the organisation and language last sent, so the two change events
are sent exactly when needed.

**Context content** (CM02.01, CM02.02, DHDR10.01):

- **Organization:** the organisation selected on the ONE ID grant, always sent, even when the
  user has only one. The identifier is the UPI; the name is the organisation name from the grant.
- **Location:** sent only when the multisite feature is on, the user is assigned to exactly one
  active site, and that site's address differs from the clinic's. Otherwise it is left out, as
  both specifications direct when the location is the organisation's address. With several
  assigned sites CARLOS cannot know where the user is, so it is left out; this limit is stated in
  the documentation.
- **Practitioner:** the provider's given and family name, and an identifier chosen by this rule,
  because the viewlet rejects a practitioner whose identifier differs from the token's `rid`
  (`PCOI_CORE_VALIDATION_01`) and the profile says not to populate one for unregulated staff:
  1. `rid` names a licence: that system and number. The specification shows three spellings,
     `<system address>|<number>`, `<AUTHORITY>:<number>` (for example `CPSO:12345`) and
     `UPI:<value>`, each optionally followed by `:<status>`. All are parsed.
  2. `rid` is `URP` (not a regulated provider): no identifier, whatever the provider record says.
  3. No `rid` at all: the provider record's licence type (`CPSO`, `OCP`, `CNORNP`, `CNORN`,
     `CNORPN`, `CMO`) and number when both are present; otherwise no identifier.
- **Patient:** health card number, given and family name, gender, date of birth; the profile
  requires name, gender and birth date. Sent only from the single-patient DHDR page and only
  immediately before the viewlet opens (CM02.03). One Ontario health card number only; CMS
  rejects more. The identifier system defaults to the spelling in the CMS Patient profile and
  identifier list (`https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn`). Gender is
  always present for CMS: male or female when the EMR value says so, `unknown` when the EMR has
  none, `other` for any other value. A missing name or birth date stops the sequence with a
  message naming it (CM08.01).
- **`appLanguage`:** a language coding (`urn:ietf:bcp:47`), `fr` when the user's CARLOS language
  is French and `en` otherwise, because the viewlet accepts only those two (VF02.02 allows a
  default).
- **`consentTarget`:** a comma-separated list, as the guide defines it. The administrator's
  setting holds the list, by default the one DHDR value, so a later line of business is a
  settings change and not a code change.

---

## 9. Data model and migration

One Ontario-only migration: `database/mysql/migration/on/V1.0.84__dhdr_integration.sql`. Every
statement is safe to run twice (`CREATE TABLE IF NOT EXISTS`, `ADD COLUMN IF NOT EXISTS`, guarded
inserts), because the devcontainer re-runs migrations that touch the security tables.

| Table | Purpose | Main columns |
|---|---|---|
| `dhdr_config` | Single settings row | `enabled` (default 0), `service_label`, `query_profile`, `endpoint_value`, `fhir_issuer_toolbar_key`, `pcoi_toolbar_key`, `cms_toolbar_key`, `consent_target`, `default_search_mode`, `default_search_days` (120), `default_range_from_days_ago`, `default_range_to_days_ago`, `all_events_from_date`, `page_size`, `max_events`, `search_deadline_seconds`, `min_token_seconds_for_override`, `disclaimer_info_url`, `odb_formulary_url`, `eap_url`, `version`, `updated_by`, `updated_at` |
| `dhdr_transaction_log` | DHDR15.01, OAG04.02 | `started_at`, `completed_at`, `ehr_service`, `emr_transaction_id` (`X-Request-Id` sent), `gateway_transaction_id` (`X-Request-Id` returned), `correlation_id` (`X-Correlation-Id`), `ehr_transaction_id` (`X-LobTxId`), `gateway_client_id`, `provider_no`, `demographic_no`, `transaction_type`, `status`, `http_status`, `outcome`, `issues` (every returned code, severity and redacted text), `emr_message`, `search_mode`, `search_from`, `search_to`, `result_count`, `bundle_id`, `document_ids`, `dispense_refs`, `uao`, `support_ref` |
| `dhdr_consent_override` | DHDR09.04, DHDR13.02, DHDR15.02 | `created_at`, `provider_no`, `demographic_no`, `decision`, `reason`, `search_transaction_id`, `search_mode`, `search_from`, `search_to`, `state`, `hub_topic`, `patient_close_status`, `final_outcome`, `completed_at`, `resubmit_transaction_id`, `resubmit_outcome`, `version` |
| `dhdr_viewlet_attempt` | VF05.01, VF06.01 | `override_id`, `attempt_no`, `started_at`, `viewlet_endpoint`, `provider_no`, `status`, `return_codes`, `completed_at` |
| `cms_context_session` | One hub topic per ONE ID grant | `grant_id` (unique), `provider_no`, `hub_topic`, `created_at`, `user_login_at`, `sent_uao_upi`, `sent_app_language`, `open_demographic_no`, `open_override_id`, `patient_opened_at`, `version` |
| `cms_context_log` | CM07.01 | `created_at`, `provider_no`, `service_name`, `action`, `attempt_no`, `hub_topic`, `status`, `http_status`, `error_codes`, `cms_message`, `emr_message`, `x_request_id`, `x_correlation_id`, `x_lob_tx_id`, `gateway_client_id`, `demographic_no`, `support_ref` |

Plus `ALTER TABLE oneid_browser_grant ADD COLUMN IF NOT EXISTS encrypted_launch_context`; the
single `dhdr_config` row, seeded disabled with the defaults above; and the security objects
`_admin.dhdr.config` and `_admin.dhdr.audit`, granted to the `admin` role in the same way the
ONE ID migration grants its own (configuration with full rights, audit read-only). The names in
code are constants, as ONE ID's are. `SecurityObjectSeedContractUnitTest` reads only names
written out inside a `hasPrivilege(` call, so it would not see them; a DHDR unit test therefore
checks that each constant is seeded and granted in this migration. Writing the names out
instead would fail that contract test for British Columbia, where these objects are rightly
not seeded.

Notes:

- **DHDR15.01 item j.** The current search returns no MessageHeader, and in Ontario Health's
  example no resource inside a document has an `id`. The log therefore keeps the result Bundle's
  id, each document's id and identifier, and each dispense's `id` when present or its entry
  address otherwise, up to a fixed number.
- **DHDR15.02 items d to f** come from the linked search row: its transaction id, its type and
  its returned status.
- **The per-user default** is stored in the existing provider property store (`property` table),
  not in a new table.
- What these tables deliberately do not hold: patient names, health card numbers, dates of
  birth, request query strings, FHIR bodies, tokens or secrets. The report joins names and
  health card numbers from `demographic`, and the user's name from `provider`, when it is
  displayed. Messages returned by DHDR or CMS are length-bounded and have long digit runs
  removed before storage. The one free-text field is the user's override reason, which is shown
  only on the report.
- Paged queries order by a timestamp and then the identifier, as the generic DAO paging rule
  requires.
- H2 builds the test schema from the entities, not from this migration. Drift between the two is
  caught by the schema contract job, which needs a MariaDB server (section 15).

---

## 10. Security and privacy

- **Authorisation.** Every action checks privileges first, with the required message form
  `missing required sec object (_rx)`. Patient-scoped routes use `RxRequestedPatientAccess`,
  which also applies the patient-record access rule. The gateway repeats the `_rx` check and
  requires `_oneid.use` and a live ONE ID grant.
- **Ontario only, off by default.** Outside Ontario every DHDR route answers 404 and nothing is
  rendered. In Ontario with DHDR disabled, the clinical routes answer 404 and no DHDR control is
  rendered; the administration pages and the two coverage links remain (section 4.1).
- **Requests that change state or carry patient data are POST** with a CSRF token. `fetch` calls
  send the `CSRF-TOKEN` and `X-Requested-With` headers explicitly, and the page includes
  `csrf-token.jspf`. Every POST-only route refuses GET itself; the slash-named ones are also
  added to the explicit list in `HttpMethodGuardFilter`, which has no registry and would
  otherwise not recognise them.
- **Endpoints are never hard-coded and never taken from the browser.** The DHDR, CMS and PCOI
  addresses come from the ONE ID token response and must match server-file allowlists.
- **The viewlet.** Loaded in a modal iframe with
  `sandbox="allow-forms allow-scripts allow-same-origin allow-modals"`, exactly as the developer
  guide specifies. The page sets its own Content-Security-Policy:
  `script-src 'self' 'nonce-…'; frame-src <allowlisted viewlet origins>; object-src 'none';
  base-uri 'self'`. The nonce covers the two inline blocks CARLOS itself injects (the CSRF token
  bootstrap and the logout broadcast). There is deliberately no `default-src`, so styles, fonts
  and images load as on any other page. The shared page head loads external same-origin scripts
  only, so it works under this policy; no existing page combines the two yet, so the browser
  check asserts it. The action sets the header and publishes the nonce, so the JSP stays free of
  scriptlets. The application has no enforcing policy of its own today, and the packaged web
  server keeps the application's header.
- **Output encoding.** JSPs use `<carlos:encode>`. Scripts build the result tables with
  `textContent`, never `innerHTML`. Labels reach scripts as Jackson-serialised JSON in an
  HTML-attribute-encoded data attribute. No inline event handlers.
- **Error bodies.** Raw DHDR or CMS bodies are never forwarded. The server parses them and passes
  on only the code, description and severity.
- **Result cache.** In memory only, 15 minutes, bounded size, keyed by a random token bound to
  the provider and the patient. Nothing is written to disk.
- **Logging.** No patient data, tokens or toolbar values in application logs; identifiers go
  through `LogSafe`. A test asserts this with `LogCapture`. Each DHDR view also writes a standard
  `LogAction` audit entry for the patient.
- **Caching.** The existing response filter already sends `Cache-Control: no-store` on these
  routes.
- **Web application firewall.** The new POST routes are inspected like any other. No exclusion is
  planned. A free-text override reason that resembles an attack pattern would be refused by the
  firewall; whether real reasons trigger it can only be seen on a packaged install.

---

## 11. User interface

### 11.1 Standard followed

The new pages follow the current CARLOS page standard
(`docs/oscar-to-carlos-bootstrap-conversion.md`, `docs/I18N-STANDARDS.md`):

- `<!DOCTYPE html>`, `<html lang="${pageContext.request.locale.language}">`, and the shared
  head include `/WEB-INF/jsp/includes/global-head.jspf`. That include supplies Bootstrap 5.3.8
  (served locally), Font Awesome 6.7.2, the CARLOS design tokens in `share/css/global.css`, and
  the CSRF client.
- **Icons are Font Awesome 6 solid** (`fa-solid fa-…`), the project's icon set. Every icon is
  `aria-hidden="true"` and sits beside visible text or carries an `aria-label`. Each icon named
  below was checked against the bundled stylesheet.
- Bootstrap components instead of custom widgets: `nav-tabs`, `card`, `table`, `badge`, `alert`,
  `modal`, `toast`, `collapse`, `btn-group`, `pagination`. Small form controls
  (`form-control-sm`, `form-select-sm`, `btn-sm`), as the standard specifies.
- Date inputs use the bundled flatpickr with its language file, as the tickler pages do.
- One `<fmt:setBundle basename="oscarResources"/>` per page; keys named
  `dhdr.<page>.<element>` with the standard prefixes (`title`, `label`, `btn`, `msg`).
- Plain JavaScript in external files, loaded with `defer`. No inline handlers, which the page's
  script policy would block anyway.
- `share/css/dhdr.css` holds only what Bootstrap utilities cannot express: the sticky table
  header and the mismatch marker.

### 11.2 Entry points

- A **DHDR** link beside "Timeline Drug Profile" in the link bar of the prescribing screen
  (`rx/SearchDrug3.jsp`), with the ODB Formulary and Exceptional Access Program links. They are
  loaded as a small fragment inside an Ontario-only block. The two coverage links show on every
  Ontario install; the DHDR link shows only when DHDR is enabled.
- These three are plain text links matching their neighbours. That page is a legacy layout that
  does not load Font Awesome, and the conversion guide says not to convert a page as a side
  effect. The change adds one taglib line, one placeholder element and one script include, with
  no scriptlet expression and no `javascript:` address, so the page's pinned policy counts do
  not move.
- The DHDR link opens the DHDR page for that patient in a window, as the drug profile does.
- Administration: a new "Ontario DHDR" group in the admin menu, written with the expression
  form of the privilege tag so that the menu's pinned count does not move either.

### 11.3 The DHDR page, top to bottom

| Region | Built with | Content |
|---|---|---|
| Header | `page-header-bar`; `fa-prescription-bottle-medical` | "DHDR" and the patient's name; the ONE ID organisation; a connection badge with `fa-plug` |
| Alert banner | the standard `jsAlertBanner` | Page-level failures |
| Patient identity | `card` with a compact `table table-sm` | EMR values in one row, DHDR values in the next: first name, last name, health card number, gender, date of birth with age. A cell that differs gets `table-warning`, `fa-not-equal` and the words "does not match". EMR data is never updated from DHDR. |
| Search | `card`; `btn-check` toggle group; `form-control-sm`; flatpickr; `fa-magnifying-glass`, `fa-calendar-days`, `fa-floppy-disk` | Last N days, a date range, or all available events; **Search**; a separate **Save as my default**, shown only to users who may change their own preferences. The period searched is printed beside the results. |
| Disclaimer | `alert alert-warning`, not dismissible; `fa-triangle-exclamation`; link with `fa-up-right-from-square` | The mandated text with a working link, above the results. It never overlays them and never needs closing. |
| Notices | `alert-danger` with `fa-circle-xmark`, `alert-warning` with `fa-triangle-exclamation`, `alert-info` with `fa-circle-info` | Each message from DHDR with code, description, severity, date and time, a support reference, and what to do next |
| Views | `nav nav-tabs`, each tab with a `badge` count | Drug dispenses: Summary (default) and Comparative. Pharmacy services: Summary and Comparative. |
| Toolbar | `form-select-sm` filters; active filters as `badge` chips with a close button; `btn-group-sm` sort buttons; `fa-filter`, `fa-arrow-down-wide-short`, `fa-arrow-up-wide-short`, `fa-angles-down`, `fa-angles-up`, `fa-eye`, `fa-eye-slash`, `fa-print` | Filter by generic name, dispensed date and prescriber, filled with the values returned; sort by generic name or dispensed date, either direction, with the active sort marked and announced through `aria-sort`; expand all and collapse all; show or hide optional columns; show or hide the DHDR side; print |
| Tables | `table table-sm table-hover align-middle` in `table-responsive` | See below |

**Summary views.** Events most recent first. Two or more events that share generic name,
strength and dosage form (services: the same service type) form a group, shown as its most
recent event on a `table-light` row with `fa-layer-group`, a count badge and a chevron button
(`fa-chevron-right`, `fa-chevron-down`, with `aria-expanded`). Groups start collapsed. Expanding
one lists its events most recent first. Groups are ordered by their most recent event.

**Comparative views.** Two cards side by side, stacking on a narrow screen: "EMR medications"
with `fa-file-prescription` and "DHDR" with `fa-prescription-bottle-medical`, each labelled in
words as well as colour. The DHDR side is the full ungrouped list. Filters apply to the DHDR
list; sorting applies to both lists.

**Detailed view.** Choosing any drug dispense in a summary or comparative view expands it in
place (`collapse`) to show every detail field. OntarioMD accepts this in place of a separate
screen.

**Consent prompt.** A Bootstrap `modal` with a static backdrop; `fa-lock`; the mandated message;
a reason field; **Continue** (`btn-primary`), **Refuse** (`btn-outline-danger`), **Cancel**
(`btn-outline-secondary`). The refused and cancelled messages appear in a `toast` that closes by
itself.

**Viewlet.** A large `modal` with a static backdrop, titled with the viewlet's name; a spinner
until the frame loads; **Reload** (`fa-arrows-rotate`) and **Close**.

**Accessibility.** Colour is never the only signal; every control is reachable by keyboard;
result counts are announced through a polite live region; modals manage focus through Bootstrap.

All dates use one format on every view and on the printout: `yyyy-MM-dd`, with the time where
the source has one.

### 11.4 Printout

A PDF built with the bundled fonts (`PdfFonts`). Every page carries the EMR patient details, the
DHDR patient details (name, health card number, date of birth, gender and age in both), the
print date and time, the disclaimer, the confidentiality statement and "Page X of Y". The body
lists every event, ungrouped, most recent first, drug dispenses then pharmacy services, with all
summary and detail fields, then the record count. It states the period and that no filter is
applied. When the clinic has not configured a confidentiality statement, a standard one from the
language bundle is printed, because the requirement is unconditional.

If the cached result has expired, or the request landed on another node, the action answers 409
and the page re-runs the search and prints.

### 11.5 Administration pages

Full pages loaded in the Administration frame, using the same head include, `card` sections and
small form controls:

- **Settings.** Every field of `dhdr_config`, grouped; a version field for safe concurrent
  editing; a success or failure `alert` after saving.
- **Temporary consent unblock report.** Date and time, the user's name, the patient's number,
  name and health card number, and the choice made. Searchable by patient last name, patient
  number and date.
- **Transaction log.** One row per interaction, with the transaction identifiers.

The two lists are paged on the server with Bootstrap `pagination`. DataTables is not used for
them because it would page in the browser over logs that can be large.

### 11.6 Mandated wording

Stored once in `DhdrMessages` and used verbatim on screen and in print:

- DHDR03.03, the disclaimer: "Warning: Limited to Drug and Pharmacy Service Information
  available in the Digital Health Drug Repository (DHDR) EHR Service. To ensure a Best Possible
  Medication History, please review this information with the patient/family and use other
  available sources of medication information in addition to the DHDR EHR Service. For more
  details on the information available in the DHDR EHR Service, please click [URL]." The
  configured address takes the place of "[URL]" as a working link.
- DHDR09.03: "Access to Drug and Pharmacy Service information has been blocked by the patient."
- DHDR09.05: "Access to Drug and Pharmacy Service Information has been refused." and "Access to
  Drug and Pharmacy Service Information has been cancelled."
- DHDR02.04, which OntarioMD offers as suggested wording: "No records found for the specified
  search date period."

These stay in English in all five language bundles because the province publishes no
translations; ordinary labels are translated. Bundles are ASCII with `\uXXXX` escapes, as the
bundle check requires.

---

## 12. Error and warning handling (DHDR14.01, OAG03.01, OAG03.02)

Meaning is taken from the gateway's outcome category, the HTTP status, and any OperationOutcome,
never from a status alone.

| Situation | What the user sees |
|---|---|
| DHDR returns issues, on success or failure | Each issue with code, description, severity, date and time |
| No records | "No records found for the specified search date period." with the period |
| Consent block | The mandated message and the prompt |
| Temporary unblock in effect | An information notice above the results |
| No answer within the timeout, or a transport failure | "The DHDR EHR Service is not responding", with the time, a support reference and "try again" |
| Gateway HTTP 500 with no DHDR content | "The DHDR EHR Service could not complete the request", with the time, a support reference and "try again". The gateway uses 500 for a back-end error, a back-end timeout and a token it could not validate, so if it repeats the message also offers reconnecting ONE ID. |
| No usable ONE ID grant, or HTTP 401 | "Connect ONE ID" with the button. If it repeats straight after reconnecting, the message says the clinic's ONE ID registration needs an administrator: the gateway also answers 401 for a missing scope, profile or client. |
| HTTP 400 | The returned code and description when present; otherwise that the request was rejected, and who to contact. The gateway also uses 400 for token problems, so reconnecting is offered. |
| HTTP 403, 404, 405 | DHDR is not available with the current settings; the status and support reference; contact the administrator |
| Any other status | The status, any returned code and description, and a support reference. 422 and 429 reach DHDR code in the same category as a transport failure, so the status is read, not the category. |
| The service is busy (gateway concurrency limit) | Try again shortly |
| Missing health card number or date of birth | What is missing; nothing is sent |
| Missing patient name or date of birth when starting a consent override | What is missing; no context is submitted and the viewlet is not opened |
| A toolbar value, endpoint, origin or subscribed product is missing | A message naming the missing item, for the administrator |
| More events than the configured limit, or the deadline passed | A visible "partial results" warning with the totals, and advice to narrow the period |
| A CMS event fails | The CMS code and reason, and **Try again** |
| The viewlet fails, or cannot be opened | Section 6 |

No administrator role is needed to see any of these. CARLOS's own JSON routes answer 200 with
the classification in the body for any handled outcome, 400 for an invalid request, 404 when
disabled, 405 for the wrong method, 409 for a stale or superseded request, and 503 for an
unexpected internal failure. The page treats any reply that is not JSON, such as a sign-in page
or a privilege error page, as a notice to the user and never as silence.

---

## 13. Configuration and operation

**Administrator settings (`_admin.dhdr.config`):** enabled; service label; query shape and
endpoint value; the three toolbar keys; the consent target list; the clinic default search period
(days back, or a range given as "from N days ago to M days ago" so it never goes stale); the
early date used for "all available events"; page size, event limit and search deadline; the
minimum token life for an override; the disclaimer, formulary and Exceptional Access Program
links. DHDR cannot be enabled while the endpoint value is blank. Every change is audited.

Default links, each checked from here on 2026-12-08:

- Formulary: `https://www.ontario.ca/check-medication-coverage/`, the address OntarioMD gives.
- Exceptional Access Program: `https://www.ontario.ca/SADIE`, which resolves to the province's
  SADIE page. OntarioMD's reference list gives an older ministry address
  (`http://www.health.gov.on.ca/en/pro/programs/sadie/`) that did not answer.
- Disclaimer form: `https://forms.mgcs.gov.on.ca/en/dataset/014-5056-87`. OntarioMD's address for
  form 014-5056-87 is on a retired forms site.

**Per-user default (`_pref` write):** the same period choice, saved from the DHDR page.

**Server file (`carlos.properties`):** `oneid.viewlet.allowedOrigins`; and the CMS origin added
to the existing `oneid.gateway.allowedOrigins`.

**ONE ID settings:** the gateway and step-up modes switched on; the gateway origin, mTLS key
alias and keystore password; the gateway scopes Ontario Health registered for the clinic (`toolbar`,
`azs`, the context scopes and the DHDR scope), the DHDR resource profile, and one product entry
for each service code this change uses, `DHDR` and `CMS`, with the version Ontario Health gives
at onboarding. CARLOS's gateway client refuses a service code with no entry, and its validator
wants a version of four numbers. Ontario Health's transport specification does not say whether
CMS is subscribed as its own product, so that entry may simply repeat what onboarding provides.

**Timeouts:** the gateway profile's read timeout is the single value used for DHDR calls, CMS
calls and the viewlet load wait.

**Documentation:** a new `docs/dhdr-integration.md` (operator setup, conformance checklist,
developer notes, the traceability matrix, the known limits), a short DHDR section in
`CLAUDE.md`, and an update to `docs/oneid-identity-profile.md`.

---

## 14. Files that must change together

| File | Change |
|---|---|
| `database/mysql/migration/on/V1.0.84__dhdr_integration.sql` | New, with the project licence header. Plain `CREATE TABLE IF NOT EXISTS`, `ADD COLUMN IF NOT EXISTS` and guarded inserts only, with no dynamic SQL, because the OSCAR 19 manifest generator parses every migration. The ONE ID migration added twelve tables this way without changing the committed manifests; `test_manifest_integrity.py` confirms it, and needs the pinned `carlos-ctl` package to run. |
| `database/mysql/migration/README.md` | New high-water mark |
| `scripts/flyway-merge-order.txt` | Migration appended at the end; a test refuses one that is not listed |
| `database/mysql/schema-contract/on.json` | Regenerated with `scripts/schema-contract.py`, which needs a MariaDB server |
| `src/main/resources/cds-export/source-catalogue.json` | Six tables, `OPERATIONAL`, and the recomputed hash of `on.json` |
| `src/main/resources/cds-export/source-schema/clinical_source_catalogue.json` | The recomputed hash of the catalogue (`verify-cds-export-source-catalogue.py --refresh-contract-hashes`) |
| `CdsExportSourceCatalogueUnitTest` | Its fixed table counts |
| `src/main/resources/db/reporting/carlos_report_grants.sql` | Six tables, `restricted` |
| `QueryByExampleSqlValidator` and its unit test | Six tables added to the sensitive list |
| `src/main/resources/spring_jpa.xml` | The two entity packages. There is no test `persistence.xml`; the test context scans the whole tree. |
| `src/main/resources/applicationContextOneId.xml` | The launch-context resolver bean |
| `OneIdGrantEnforcementService`, `OneIdReturnDestination`, `OneIdAuthorizationFlowService`, `OneIdUaoSelect2Action` | The reconnect path (section 7): grant order, the new return destination, and the destination kept across the authority picker |
| `struts-integration.xml` | Fourteen routes |
| `HttpMethodGuardFilter` | The slash-named POST-only DHDR routes |
| `MutatorActionGetRejectionContractUnitTest` | The DHDR package added to its scope, each action classified, and construction support for injected actions |
| `OneIdSchemaReadinessVerifier` and its test's table definition | New column |
| `EncryptedDataCountLoader`, the table definitions in `EncryptedDataTestDatabase` and `EncryptedDataCountLoaderOneIdUnitTest`, and the two exact log-line assertions in `EncryptedDataCountLoaderUnitTest` | Probe for the new encrypted column |
| `WEB-INF/jsp/admin/oneid/settings.jsp`, `OneIdAdminSettings2Action` | Gateway origin, mTLS key alias, mTLS keystore password, scopes, resource profiles and products |
| `WEB-INF/jsp/rx/SearchDrug3.jsp` | One taglib line, one Ontario-only placeholder, one script include |
| `WEB-INF/jsp/administration/leftNav.jspf` | Ontario DHDR admin group |
| `oscarResources_{en,es,fr,pl,pt_BR}.properties` | New keys, kept in parity |
| `scripts/playwright-suite.json`, `package.json` | An entry for the new browser check, and the `test:dhdr-playwright` script that the suite's manifest test requires for every check |

Not changed: any workflow under `.github/`, any dependency in `pom.xml` (HAPI FHIR R4, Jackson,
Caffeine and OpenPDF are already present), and the raw-scriptlet baseline file.

Every new source file carries the CARLOS licence header. New test classes end in `UnitTest`
or `IntegrationTest`: `SurefireIncludeCoverageUnitTest` fails the build for a plain `*Test`
class outside a few legacy packages.
New JSPs must pass the existing JSP policy tests (taglib declarations, context-path form,
encoding, no `javascript:` addresses).

---

## 15. Tests and verification

**Unit tests** (`@Tag("unit")`, BDD names, synthetic FAKE data written for CARLOS and shaped to
the published profiles; no provincial example file is copied):

- Parsers: nested document Bundles, the older direct-reference shape, both extension families,
  missing optional elements, unresolved references, every category, oversized and malformed
  input, every OperationOutcome classification in both positions.
- Request composition for all three query shapes and all three period modes; endpoint resolution
  including hostile toolbar values and origins outside the allowlist; paging limits and
  `next`-link validation.
- Search service: every outcome writes exactly one log row per gateway call; no patient data in
  logs.
- Assemblers: ordering, grouping, group counts, filter values, identity mismatches, totals,
  mandated wording.
- Consent workflow: decision always recorded; CMS event order; retry only on silence; missing
  context; each viewlet outcome; attempts logged; take-over; the token-life check; the re-query;
  forged or stale search references refused.
- CMS client: message layout and resources against the profile's required elements; the
  organisation-change and language-change events sent only when the value has changed; every
  form of `rid`; replies with and without a body; logging.
- PDF: starts with `%PDF-`; header and footer text on every page; page count; record count; a
  missing confidentiality statement.
- Every action: privilege refusal, 405 on GET for POST routes with nothing else touched, 404
  outside Ontario, 404 when disabled for the clinical routes, patient-scope refusal, response
  shape, `NONE` after a direct response.
- Reconnect: the pending search kept, taken once and expired; `dhdr/resume` re-checking patient
  access; a session opened with ONE ID using its reconnected grant once the first token has
  expired; the authority picker forwarding to the kept destination and to the account page
  when none is kept; DHDR unavailable while step-up mode is off.
- ONE ID extension: launch parameters parsed in both toolbar shapes and sealed, cleared with the
  access token at every site, `_profile` sent only with the gateway scopes, the new settings
  fields validated, `targetOrigin` refused outside the allowlist, error body retained only on
  request; the existing loopback mTLS gateway conformance test is extended.

**Integration tests** (`@Tag("integration")`, H2): the four DHDR DAOs and two CMS DAOs,
including paged ordering.

**Browser check:** `scripts/dhdr-playwright-checks.js`, in the style of the fax and login
checks. It intercepts the DHDR routes with fixture responses, so it needs no provincial
connection and no test hook in production code. It asserts the views, grouping, filter chips,
sort markers, the consent prompt, the self-closing refused and cancelled messages, the iframe
sandbox attributes, origin-checked message handling, the reload attempts, the
Content-Security-Policy header with its nonce, that the page closes on logout, and a console
free of errors other than the report-only policy notices the existing checks already filter.

**Build and policy checks I will run before reporting anything as done:** compile and the unit
and integration suites for the touched packages; the encoder lint; the i18n parity check; the
Struts action validation script; the JSP policy tests; the reporting classification test; the
CDS export catalogue verifier; the Flyway order test; the security-object seed contract test;
the Surefire naming test; the FHIR JSON encoding policy test; the Playwright suite manifest
test; the encrypted-data inventory tests.

**Limits of what can be verified here.**

- This container ships JDK 21 and the project needs JDK 25. I will install a JDK 25 for the
  session and tell you plainly if that fails.
- Regenerating the schema contract needs a disposable MariaDB server. No container runtime is
  running here, so I will try a MariaDB installed inside this session. If that fails, I will say
  so and leave that file, and the two hashes that depend on it, for you or CI, and name exactly
  what is outstanding.
- The OSCAR 19 manifest integrity test needs the pinned `carlos-ctl` package. I will fetch it
  from its repository and run the test, and say so if that fails.
- Nothing here can exercise Ontario Health's systems or the packaged firewall.

---

## 16. Traceability to the OntarioMD requirements

### 16.1 DHDR requirements (all Mandatory)

| ID | Requirement | How it is met | Where |
|---|---|---|---|
| DHDR01.01 | Interface with DHDR using FHIR per the implementation guide | FHIR R4 search through the gateway; HAPI R4 parsing | `DhdrSearchService`, `DhdrBundleParser` |
| DHDR01.02 | Build the endpoint from the toolbar FHIR issuer and the DHDR endpoint; restrict who can change it | Issuer from the ONE ID launch context; endpoint value in settings; `_admin.dhdr.config` | `DhdrEndpointResolver`, `SaveDhdrSettings2Action` |
| DHDR02.01 | Search from the patient chart | Link in the medication module | `SearchDrug3.jsp`, `ViewDhdrHistory2Action` |
| DHDR02.02 | Populate search parameters from EMR data; never typed; never sent when mandatory data is missing; single-patient screen only | Health card number and date of birth from `Demographic`; no input fields for them; refusal listing what is missing | `DhdrPatientIdentityLoader`, `DhdrSearchValidator` |
| DHDR02.03 | Search by days back (default 120), by range, or all; defaults for days and range changeable per clinic or user; a search never changes a default | Three period modes; clinic and user defaults covering both; separate save control | `DhdrSearchCommand`, `DhdrSearchDefaultResolver`, `SaveDhdrSearchDefault2Action` |
| DHDR02.04 | Tell the user when no records are returned | The suggested wording, also for an empty result with no outcome | `DhdrSearchService`, `DhdrMessages` |
| DHDR02.05 | Show the search period with the results | Period text in the result model, also with zero results; "All available events" shown as such | `DhdrSearchResultViewModelAssembler` |
| DHDR03.01 | Five views; total count on each; most recent first | Tabs with counts; in-place detail; server-side ordering | `history.jsp`, `dhdr-views.js` |
| DHDR03.02 | Identify the patient from both EMR and DHDR; flag differences; never update the EMR; no navigating away | Two-row identity card with markers on the same page | `DhdrIdentityComparison` |
| DHDR03.03 | Disclaimer on summary and comparative views with a working link; never overlaying | Static banner above the views | `history.jsp` |
| DHDR03.04 | Filter by generic name, dispensed date, prescriber in all summary and comparative views; show and remove active filters; values pre-filled | Filter controls and chips on every tab | `DhdrFilterOptions`, `dhdr-views.js` |
| DHDR03.05 | Sort DHDR events and EMR records by generic name and dispensed date, both directions; show the active sort | Sort controls on both lists | `dhdr-views.js` |
| DHDR03.06 | One date format on all views | Single formatter | `DhdrDisplayDates` |
| DHDR04.01 | Summary view fields a to p, units, descending order, total | Section 5.3; optional columns can be hidden | `DhdrDispenseEvent`, `DhdrEventRow` |
| DHDR04.02 | Group by generic name, strength and form; group shown as its most recent event; ordering; marker; count | Server-computed groups | `DhdrEventGroup` |
| DHDR04.03 | Groups collapsed by default; expand and collapse one or all | Page controls | `dhdr-views.js` |
| DHDR05.01 | Comparative view: EMR records beside DHDR events, distinguished, ungrouped, total | Two labelled cards | `history.jsp` |
| DHDR05.02 | EMR medication fields a to j, most recent first | Section 5.3 | `DhdrEmrMedicationLoader`, `EmrMedicationRow` |
| DHDR05.03 | Show or hide DHDR events in the comparative view | Toggle | `dhdr-views.js` |
| DHDR06.01 | Detailed view fields a to h, from summary and comparative | In-place detail | `DhdrEventRow`, `dhdr-views.js` |
| DHDR07.01 | Pharmacy service summary fields a to h, descending order, total | Section 5.3 | `DhdrBundleParser`, `history.jsp` |
| DHDR07.02 | Group services by service type; marker; count | Server-computed groups | `DhdrEventGroup` |
| DHDR07.03 | Collapsed by default; expand and collapse one or all | Page controls | `dhdr-views.js` |
| DHDR08.01 | Pharmacy service comparative view, distinguished, ungrouped | Two labelled cards | `history.jsp` |
| DHDR08.02 | Show or hide service events in the comparative view | Toggle | `dhdr-views.js` |
| DHDR09.01 | Take the PCOI endpoint from the toolbar by a configurable, restricted key; never hard-coded | Key in settings (default `PCOI_url`, matched case-insensitively) | `PcoiViewletLaunchResolver` |
| DHDR09.02 | Recognise a consent block | Section 5.4 | `DhdrOperationOutcomeParser` |
| DHDR09.03 | Show the mandated consent block message | Verbatim | `DhdrMessages` |
| DHDR09.04 | Offer Continue, Refuse, Cancel; record the reason | Prompt; reason recorded for Continue and Refuse | `RecordDhdrConsentDecision2Action`, `DhdrConsentOverrideService` |
| DHDR09.05 | Mandated refused and cancelled messages, shown briefly, closing on their own | Self-closing toast | `dhdr-consent-override.js` |
| DHDR10.01 | Send Organization, Location, Practitioner and Patient to CMS before the viewlet | Section 8; Location under the stated rule | `ContextManagementService` |
| DHDR10.02 | Send the consent change event before the viewlet | `OH.consentTargetChange` | `ContextManagementService` |
| DHDR10.03 | Present the PCOI viewlet | Modal iframe | `dhdr-consent-override.js` |
| DHDR10.04 | Support printing from the viewlet | The mandated sandbox, which permits the print dialog; to be confirmed in testing (section 3.3) | `history.jsp` |
| DHDR11.01 | Handle success and failure from the viewlet; no timely response | Section 6.3 | `PcoiViewletMessageParser`, `RecordDhdrViewletOutcome2Action` |
| DHDR11.02 | Re-submit the search automatically after the override | Stored period re-run on the server | `DhdrConsentOverrideService` |
| DHDR12.01 | ODB Formulary link on the prescribing screen | Configurable link, opens in a new window | `rxLinks.jsp` |
| DHDR12.02 | EAP (SADIE) link on the prescribing screen | Configurable link | `rxLinks.jsp` |
| DHDR13.01 | Print all events, expanded, most recent first; both identities, print time, disclaimer, confidentiality statement and page numbers on every page; all fields; record count | Section 11.4 | `DhdrHistoryPdfComposer`, `PrintDhdrHistory2Action` |
| DHDR13.02 | Report of temporary consent unblock requests, items a to f, searchable by last name and patient ID | Admin report | `ViewDhdrConsentReport2Action`, `DhdrConsentReportLoader` |
| DHDR14.01 | Notify the user of errors, warnings and information, including no response; code, description, severity, date and time; direction to resolve; no admin role needed | Section 12 | `DhdrNotice`, `history.jsp` |
| DHDR15.01 | Log every interaction, success or failure, items a to j | `dhdr_transaction_log`; item j as section 9 explains | `DhdrTransactionLogPersister` |
| DHDR15.02 | Log every consent override request, items a to f | `dhdr_consent_override` linked to the search row | `DhdrConsentOverridePersister` |

### 16.2 Connectivity requirements this change relies on or completes

| ID | Status |
|---|---|
| OAG01.01 | Retired in the specification. |
| OAG01.02, OAG01.03 | Met by the ONE ID foundation's settings (client ID, keys, restricted and audited). Not changed here. |
| OAG01.04 | The foundation takes Ontario Health's signing keys from a pinned key-set address, not a stored key field. Whether that satisfies the wording is a ONE ID conformance question, not changed here. |
| OAG01.05 | Partly met: expiry is detected and an expired token is never used. Renewal is absent by design (decision D11). |
| OAG02.01 | Completed here: toolbar values are captured and used; no endpoint is hard-coded. |
| OAG02.02 | Service label and endpoint value in `dhdr_config`, restricted to `_admin.dhdr.config`. |
| OAG02.03, OAG03.02 | The gateway profile's timeout is used for every wait; a warning when no response arrives. |
| OAG03.01 | Gateway response codes identified and reported (section 12). |
| OAG04.01 | A new `X-Request-Id` for every call, logged and visible in the transaction log. |
| OAG04.02 | The foundation's gateway log has every item except the client ID (item c). `dhdr_transaction_log` and `cms_context_log` record it for the calls this change makes. |
| Federation ID and SSO | The foundation's subject. Not changed here. |
| VF01.01, VF01.03 | The PCOI viewlet is used; its address comes from the toolbar. |
| VF02.01, VF02.02 | Rendered in the browser; `appLanguage` set from the user's current language, and updated with `OH.languageChange` when it has changed since it was last sent; English when the viewlet does not support the language. |
| VF03.02 | The viewlet lives inside a CARLOS page, which the existing logout broadcast closes. The browser check asserts this. |
| VF04.01, VF04.02 | Success and failure identified; failure shown to the user; no time limit once loaded. |
| VF05.01 | Load confirmation, three attempts, then the user is told and the operation is cancelled (section 6.4). |
| VF06.01 | `dhdr_viewlet_attempt`, one row per attempt. |
| CM01.02 | CMS endpoint from the toolbar. |
| CM02.01 to CM02.03, CM03.01 | Section 8: what each event carries, when it is sent, and that the organisation is always included. |
| CM04.01 | The topic is created by `createHubTopic` before any context is set. |
| CM05.01, CM08.01, CM08.02 | Wait for acknowledgement; three automatic attempts on silence; manual retry; missing data named. |
| CM06.01, CM06.02 | Prevented: one consent session per ONE ID session (decision D13), so the warning switch is not required. |
| CM06.03 | `Patient-close` after every viewlet session, within the limit section 6.2 states. |
| CM07.01 | `cms_context_log`, including messages CARLOS itself issued. |
| VF01.02, VF03.01, CM01.01 | Mandatory in the connectivity specification; not in this change (section 1). |

---

## 17. Delivery sequence

Each step is one commit that compiles and passes its own tests.

1. **ONE ID extension** (section 7) with its tests.
2. **Persistence:** migration, entities, DAOs, DAO tests, and every file in section 14 that
   concerns the schema.
3. **Search core:** settings, availability, endpoint, request composition, parsers, gateway
   wrapper, search service, transaction log.
4. **Search presentation:** assemblers, view models, the page, the search action, the views,
   notices, print.
5. **Consent override:** `integration.cms`, PCOI launch and message handling, the consent and
   viewlet actions, the page script.
6. **Administration and prescribing screen:** settings, consent report, transaction log, admin
   menu, per-user default, coverage links, language bundles.
7. **Documentation and browser check**, then the full verification run.

I will push to `claude/nifty-mccarthy-u1extw` and open no pull request unless you ask for one.

---

## 18. Risks and limits

| Risk or limit | Mitigation |
|---|---|
| A protocol detail in section 3.3 differs in Ontario Health's test environment | Each is confined to one class and one fixture set. |
| The ONE ID extension touches security-critical code | Every check a token or grant must pass is unchanged. One defect in which grant the gateway tries is corrected, with tests for both sign-in types; the stored values share the access token's lifetime; conformance tests extended. |
| A 10-minute token means frequent reconnects | The reconnect returns the user to the pending search in the same window (section 6.5). When ONE ID still has the user's session this is one click; otherwise the user signs in to ONE ID again. Renewal is decision D11. |
| DHDR depends on ONE ID step-up mode | Without it nobody can reconnect, and a password session can never connect. DHDR is unavailable until it is on, and the settings page says so. |
| The viewlet reports its outcome through the browser | Treated as a hint; the re-query decides. |
| Patient context can outlive a closed browser | Closed on the user's next DHDR action; otherwise it lasts until Ontario Health clears the context session. Stated in the documentation. |
| Location cannot be determined for a user at several sites | Left out, as the specifications allow when it matches the organisation; stated in the documentation. |
| Large histories | Page size, event limit, response-size ceiling and deadline are bounded and configurable; truncation is always shown. |
| The legacy prescribing page is fragile | One placeholder and one script; no change to its existing logic; its policy counts do not move. |
| The schema contract cannot be regenerated without MariaDB | Stated before and after; nothing is reported as done that was not run. |
