# Ontario DHDR integration (issue #3983)

CARLOS EMR reads a patient's dispensed drugs and pharmacy services from Ontario's Digital
Health Drug Repository (DHDR) through ONE Access Provider Gateway, and handles the consent
override the province requires when a patient has blocked access. This guide is for the
administrator who sets it up and for the developer who changes it. The design and its
reasoning are in [the plan](plans/dhdr-integration-3983-plan.md); section numbers below refer
to it.

- [Before you start](#before-you-start)
- [Setting it up](#setting-it-up)
- [Using it](#using-it)
- [Auditing](#auditing)
- [Conformance checklist](#conformance-checklist)
- [Developer notes](#developer-notes)
- [Known limits](#known-limits)

## Before you start

DHDR exists only on Ontario installs (`billregion=ON`). Elsewhere every DHDR route answers
404, the administration menu has no DHDR group and the prescribing screen has no DHDR links.

| Needed | Where | Notes |
|---|---|---|
| Database migration `on/V1.0.84__dhdr_integration.sql` | Applied by Flyway with the release | Until it has run, DHDR counts as switched off: the clinical routes answer 404, the prescribing-screen links are hidden and the administration pages say which migration is missing. |
| ONE ID identity with **step-up** on | Administration > ONE ID | DHDR is called with the user's own ONE ID access token. Without step-up nobody can reconnect after the ten-minute token ends, and a password session can never connect. |
| ONE ID **gateway** on, with the DHDR scopes and resource profile | Administration > ONE ID | The gateway origin, the mTLS key alias, and the scopes Ontario Health registered for the clinic (`toolbar`, `azs`, the context scopes and the DHDR scope). |
| Subscribed product versions `DHDR` and `CMS` | ONE ID profile, `gatewaySubscribedProductVersions` | One entry for each, four numbers (`<major>.<minor>.<revision>.<build>`), as onboarding gives them. The gateway client refuses a service code with no entry. |
| The Context Management origin | `carlos.properties`, add to `oneid.gateway.allowedOrigins` | The consent step sends its context events there. |
| The consent viewlet origin | `carlos.properties`, `oneid.viewlet.allowedOrigins` | Plain `https` origins, comma separated. Unset, no consent viewlet can open; one malformed entry disables them all (see [ONE ID guide](oneid-identity-profile.md)). |
| A ONE ID read timeout of at least 60 seconds | ONE ID profile | The one timeout for DHDR, Context Management and the viewlet load (OAG03.02). The DHDR settings page warns while it is lower. |

Rights, all through CARLOS's security objects:

| Who | Security object | What it opens |
|---|---|---|
| Clinicians | `_rx` read, for the patient | The DHDR page, search, print and the consent override |
| Clinicians | `_pref` write | **Save as my default** on the DHDR page |
| Administrators | `_admin.dhdr.config` (read, write) | Administration > Ontario DHDR > Settings |
| Privacy officers | `_admin.dhdr.audit` (read) | The consent unblock report and the transaction log |

The migration grants both administration objects to the `admin` role.

## Setting it up

1. Set the two `carlos.properties` entries above and restart.
2. Finish the ONE ID profile: step-up and gateway on, scopes, the DHDR resource profile, and
   the `DHDR` and `CMS` product versions. Validate and activate it.
3. Open **Administration > Ontario DHDR > Settings**:
   - **Service label**: the name users see, "DHDR" unless you prefer another.
   - **Query shape** and **endpoint value**, as Ontario Health gives them at onboarding.
     DHDR cannot be switched on while the endpoint value is blank.
   - The three **toolbar keys** (FHIR issuer, consent viewlet, Context Management) and the
     **consent targets**, one per line.
   - The clinic **default search period**: days back, a range given as "from N days ago to M
     days ago" (so it never goes stale), or all available events from the **early date**.
   - **Page size**, **event limit** and **search deadline** (30 to 180 seconds). Reaching the
     limit or the deadline is always shown as partial results. Only the default query profile
     asks DHDR for the most recent events first; on the 2023 and legacy profiles a partial result
     also says that the events not shown may include recent ones.
   - **Minimum token life for an override** (90 to 480 seconds): a consent override is not
     started with less ONE ID token left than this.
   - The **disclaimer**, **ODB Formulary** and **Exceptional Access Program** links, each
     `https`. The defaults were checked on 2026-12-08: `https://forms.mgcs.gov.on.ca/en/dataset/014-5056-87`,
     `https://www.ontario.ca/check-medication-coverage/` and `https://www.ontario.ca/SADIE`.
   - **Enabled**, last. Every saved change is written to the audit log with the old and new
     value of each field.
4. While DHDR is switched on but something is missing, the settings page and the DHDR page
   both list what (endpoint value, query shape, ONE ID profile, gateway, step-up) and nothing
   is sent.

**Packaged installs (nginx and ModSecurity).** The shipped exclusions already cover DHDR:
rule 1187 lets the override reason through the six prose rule families (cross-site scripting
is still inspected), and rules 1076 to 1079 and 1081 to 1083 let the DHDR replies and the two
audit pages repeat a provincial message that reads like a Java, SQL or web-server error. Each
is keyed to one route, one method, status 200 and one content type. If you keep your own copy
of `REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`, merge these rules into it, then run
`python3 scripts/waf/check-clinical-policy.py`.

**Going back to the previous release** after a resource profile has been entered on the ONE ID
profile: the previous release cannot read that profile. Before the downgrade, clear the
resource-profile field on the ONE ID settings page, save and activate; or edit the profile's
two JSON columns in the database afterwards (plan section 7).

## Using it

- **Where it opens.** On the prescribing screen, beside "Timeline Drug Profile": **DHDR**
  (shown whenever DHDR is switched on, so a missing setting is explained on the page it
  opens), **ODB Formulary** and **EAP (SADIE)** (shown on every Ontario install). DHDR opens in
  its own window for that patient; the coverage links open in a new window without a referrer.
- **Connecting.** The first search of a session asks for a ONE ID access token. A session that
  already holds a ONE ID grant connects without asking, once; otherwise the page shows
  **Connect ONE ID**. The search waiting for the connection is kept by the browser window and
  runs when the window comes back. A user with several organisations chooses in CARLOS.
- **Results.** Drug dispenses and pharmacy services, each as a summary and a comparative view,
  with filters, sort, the patient identity compared with CARLOS's (differences are marked,
  CARLOS's record is never changed) and the mandated disclaimer above the results. An event
  DHDR marks as reversed ("entered in error") or not completed stays in the list, marked and
  struck out: it is not counted, a group is never shown as it while another of its events
  counts, and a notice says how many there are. A notice also says how many of the records DHDR
  returned could not be read; when none could be, the search is reported as failed, not as "no
  records". Every event's patient is compared with the chart: one that differs, or that came
  without a patient, stays in the list with the details DHDR sent and the differing ones marked,
  and a health card number or date of birth that is not this patient's is worded more strongly
  than the spelling of a name. The product name DHDR sends is shown with the generic name, and in its place, marked
  as such, when there is none. **Print**
  produces a PDF of what is on screen.
- **Consent override.** When the patient has blocked access, the page shows the mandated
  message with **Continue**, **Refuse** and **Cancel**, and an optional reason of up to 512
  characters. Records DHDR returns with the block are listed below it, and a notice says that
  the list is partial. Continue opens the provincial consent viewlet in a dialog; when it closes, the
  search runs again and its answer decides what is shown. Only one consent session per user
  is open at a time: a second offers to close the first.

## Auditing

- **Consent unblock report** (`_admin.dhdr.audit`): every Continue, Refuse and Cancel, with
  the user, the patient, the reason, the outcome, whether the patient context was closed and
  the search the decision unblocked. Filter by patient last name or number and by date. The
  last name also finds decisions recorded on a chart that was merged into another since; they
  stay under the number of the chart they were recorded on. A decision whose context was left
  open and has since lapsed (eight hours) is marked.
- **Transaction log** (`_admin.dhdr.audit`): every DHDR search and every Context Management
  event, with status, HTTP status, the gateway, correlation and EHR transaction IDs and the
  support reference to quote to Ontario Health. Filters travel in the page address, as for any
  GET page.
- Opening the DHDR page, each search, each print and each consent decision also go to the
  CARLOS audit log (`LogConst.CON_DHDR`). No clinical content is logged, and no patient name
  or health card number.

## Conformance checklist

What to show Ontario Health's conformance testers, by requirement group. The full matrix,
requirement by requirement, is plan section 16.

| Group | Shown by |
|---|---|
| Search and period (DHDR01, DHDR02) | Days back, a date range and all events; the period printed beside the results; the clinic and the user default |
| Display (DHDR03 to DHDR08) | Summary and comparative views for dispenses and services, the identity comparison, the disclaimer, filters and sort, the event detail |
| Consent (DHDR09, DHDR13, DHDR15) | The prompt with the mandated text, the reason, the viewlet, the re-query, the consent unblock report |
| Print (DHDR10) | **Print** on the DHDR page |
| Coverage links (DHDR12) | ODB Formulary and EAP (SADIE) on the prescribing screen |
| Errors and warnings (DHDR14, OAG03) | Every DHDR issue shown with its code, severity, time and support reference; the timeout warning on the settings page |
| Context Management (CM) | `Patient-open` and `Patient-close` around the viewlet, the single-session control (CM06) |
| Sign-in (SSO) | The organisation chosen in CARLOS, the token's organisation confirmed, step-up reconnect |

Items still to be settled with Ontario Health during testing are listed in plan section 3.3.

## Developer notes

The code follows CARLOS's MVC layering (plan section 4.1), as the Ontario billing module does:

| Package (`io.github.carlos_emr.carlos.integration...`) | Holds |
|---|---|
| `dhdr.web` | `*Controller` classes: rights and HTTP method (405 with `Allow`) first, then availability (404), then a validator, a service and a view model |
| `dhdr.validator`, `dhdr.command` | Request parsing into typed commands; nothing is read from the request after this |
| `dhdr.service` | Loaders (`@Transactional(readOnly = true)`), persisters (`@Transactional`), the search and consent services, the FHIR readers |
| `dhdr.assembler`, `dhdr.viewmodel` | Presentation only: immutable records whose text is already formatted and translated |
| `dhdr.dao`, `dhdr.model` | One entity per DAO; no DAO calls another |
| `cms` | The Context Management client used by the consent step |

Rules that are easy to break:

- **Order in every handler.** The rights come before anything else, because
  `MutatorActionGetRejectionContractUnitTest` allows nothing but `SecurityInfoManager` to be
  touched before a GET is refused. Administration routes declare their right. Clinical routes
  check `_rx` for the named patient through `RxRequestedPatientAccess.require` as their first
  step and declare `@RequiresSignIn` with this reason: a right that is only checked for a
  patient must not be declared (see [Who may use a page](web-pages.md#who-may-use-a-page)).
  Read gates that accept POST (the consent report) are listed in that test's `NON_MUTATOR_GATES`.
- **Availability.** The clinical routes need DHDR switched on; the administration routes and
  `dhdr/rxLinks` need only Ontario. Keep `DhdrAvailabilityResolver` the only place that decides.
- **Text from the province is data.** It reaches the page through JSON and `textContent`, or
  through `<carlos:encode>`. The mandated wording lives once in `DhdrMessages` and stays in
  English in every bundle.
- **No PHI in logs.** Exceptions are logged by class name; audit entries carry identifiers only.
- **The prescribing screen** (`rx/SearchDrug3.jsp`) gains one taglib line, one Ontario-only
  placeholder and one deferred script (`share/javascript/dhdr/dhdr-rx-links.js`), with no
  scriptlet expression; its pinned policy counts must not move. The script rebuilds the
  fragment's links rather than inserting its markup, and accepts only this patient's DHDR
  address and `https` coverage addresses.
- **New WAF exclusions** follow the existing per-route rules and are pinned three ways:
  `ClinicalProseWafExclusionRegressionTest`, `scripts/waf-exclusion-routes.test.js` and the
  real-engine `scripts/waf/check-clinical-policy.py`.
- **New tables** need a row in `src/main/resources/db/reporting/carlos_report_grants.sql`.

Tests: `mvn test -Dgroups=dhdr` runs the unit tests; the page scripts have node tests under
`scripts/` (`node --test scripts/dhdr-rx-links.test.js`). `npm run test:dhdr-playwright`
(`scripts/dhdr-playwright-checks.js`, standalone tier) is the browser check. It needs no
Tomcat, database or provincial connection: it renders `history.jsp` and `resume.jsp` from
their source with the English bundle, serves the shipped scripts under the policy
`DhdrWebReplies` sets, and answers the DHDR routes with fixtures built from the Java reply
records, so a field renamed on either side fails it. Three loopback servers stand for CARLOS,
the viewlet, and an origin outside the frame policy (also ONE ID on the reconnect trip). What
only the installed application can show, such as the logout broadcast, the real CSRFGuard
client and the routes' privileges, is left to the Java tests and the installed-application
checks. `DhdrWebRepliesUnitTest` runs the real `LogoutBroadcastFilter` over a page under the
DHDR policy and checks that its inline script carries the page's nonce: without it the browser
drops the script and the window stays open after logout.

Page rules the browser check found and now pins:

- Bootstrap ignores `hide()` on a modal that is still opening and `show()` on one that is
  closing. `dhdr-consent-override.js` therefore keeps a request made during a transition and
  carries it out when the transition ends (`modalControl`). Without that, a step that ends
  while the viewlet window opens (three blocked loads, a take-over) leaves it open.
- Deferred scripts run before `DOMContentLoaded`, which is when `csrf-token.jspf` starts
  fetching the token. `dhdr-history.js` waits for it (`pageReady`) before any request, so the
  search that waited during the trip to ONE ID is sent on return.
- An element the scripts hide with the `hidden` attribute must not carry a Bootstrap `d-*`
  utility: those are `!important` and win over it.
- A consent step stays the page's until its ending is answered. A report that went
  unanswered is sent again, by **Try again** or by itself when another search starts, and
  the prompt that search brings waits for the answer. An answer that comes late, for a step
  the page has moved past, changes nothing. A request CARLOS could not read (`INVALID`)
  ends the step, since sending it again would be read the same way.
- A decision or context request on its way keeps the step too, since its answer can open a
  session. A search or an organisation switch meanwhile is held as the step's ending and
  reported once that answer comes, so the report never overtakes the `Patient-open` the
  request sends; when the answer shows that nothing can be open, the step simply ends. A
  prompt that comes meanwhile waits and opens once the step has ended, unless a newer search
  has started since, which brings its own. No session check is sent until the answer is in,
  and one already on its way that says the step was taken over is held until then too.
  An organisation switch held while a lost Continue is sent again, whose answer is lost
  too, leaves the prompt as it was.
- A Continue whose answer was lost is found by the user's next choice: the server answers
  `CONFLICT` with the Continue it recorded, and the page ends that step and reports it, so a
  session it opened is closed. A take-over whose answer was lost is announced to the other
  windows all the same, since it may have taken their session over. **Take over** names the
  session the page was offered (`takeOverRef`); when another is open by then, the server
  offers that one instead and closes nothing.
- A decision or context request answered `CONFLICT` while the step is still open ends the
  step and reports it, and the window that shows it says why. Another request changed the
  step first: one still running on the server (a Continue or a context request sent again)
  may open a session, which the report closes, and a take-over may have lost to another. When
  the report finds the step taken over meanwhile, that is what the page says instead.
- A take-over is reported the same way whichever answer shows it: the session check, a load
  record, or a context request. An answer that is itself the step's report (`OUTCOME_RECORDED`)
  is not reported again; the page shows what it says. A session check that meets a sign-in
  page says so in the window that shows the step, and the prompt keeps its buttons, since it
  has no other way out.
- What a take-over did with the other session's `Patient-close` is said in the window the
  user sees next. A take-over that goes on to the viewlet says it there, keeps saying it
  when a blocked load or a **Reload** replaces the window's other notices, and says it again
  with the step's ending, since the window can close before it is read. One whose answer is
  replaced by a report (the step taken over in turn, or ended meanwhile, a take-over answered
  with a conflict included) says it with the report's answer.
- A third failed load that reaches the server after the step ended is still recorded as an
  attempt, when the decision ended because the viewlet did not load.
- While an ending is reported, the window that shows the step (the prompt, the viewlet, or the
  page) says so, with no buttons to press. A search the user starts while an ending is offered
  again is the one left on the page; the search that follows the report is not shown over it.
- The consent outcome and the search that follows it are said in one announcement; said
  apart, the second replaced the first before a screen reader read it. Work under way
  (recording a decision, closing a session) is said only when nothing follows it within that
  moment, so a quick answer is not read after news already out of date. A danger notice is
  an alert, read as it appears, and is not announced a second time. A notice's lines on what
  became of a `Patient-close` are said with it, in the order shown.

## Known limits

- **ONE ID session length.** A session opened with ONE ID follows the CARLOS inactivity limit
  and ends eight hours after sign-in at the latest. A password session has no such end.
- **Ten-minute access token.** Searches reconnect, without asking when ONE ID still has the
  user's session. A consent override needs the minimum token life you set; the viewlet window
  shows the time left.
- **Patient context left open.** If the window crashes or the ONE ID token ends while the
  viewlet is open, `Patient-close` cannot be sent; the context lapses at Ontario Health within
  eight hours, and the user is offered to close it at their next override. Both are recorded.
- **eConsult and OLIS share the topic.** Ontario Health keeps one patient per ONE ID connection.
  `ContextManagementService` remembers which patient eConsult, OLIS or DHDR opened last, and each
  closes another module's patient before it opens its own. A viewlet that was still open for the
  earlier patient stays on the screen; its late `Patient-close` is not sent, because it would clear
  the new patient, and is recorded as acknowledged. This memory is lost when CARLOS restarts.
- **The viewlet's report is a hint.** What the viewlet posts back is recorded, but the search
  that follows decides what the user sees.
- **Location.** Not sent for a user who works at several sites, as the specifications allow
  when it matches the organisation.
- **Page size and event limit bounds** were chosen for CARLOS; OntarioMD does not specify them.
- **Authority abbreviations** other than CPSO, used to label prescribers, are best guesses
  until conformance testing.
- **Transaction log filters**, the patient number included, travel in the page address.
- **Closes that cross another request.** These races are left to Ontario Health and to the
  next session:
  - A window that leaves while a context request's `Patient-open` is on its way reports the
    ending at once. That may close the session and send its `Patient-close` before the open
    arrives; the consent targets are then not sent. (A search or an organisation switch waits
    for the answer instead.)
  - A request whose answer was lost may still be running on the server when the user ends
    the step: **Cancel** after a Continue or a context request that went unanswered, or a
    search or switch held for an answer that never came. Its `Patient-open` can then arrive
    after the close the ending sent.
  - A take-over in the same browser sends the other session's close at once. It can reach
    Ontario Health before a `Patient-open` that the other window's request sent at the same
    moment.
  - A window that leaves while its Continue is on its way does not yet know the step and
    reports nothing. The session lapses, or is offered for closing at the user's next
    override.
  - A third window that starts a step while a take-over's one `Patient-close` is on its way
    may, if its own `Patient-open` is refused, send that close a second time.
  - Two reports from a superseded window that cross: when the one holding the close's claim
    sends nothing and gives the claim back after the other read it as on its way, neither
    sends the close.

  In each case, a later `Patient-open` that is refused sends the earlier session's close once
  more before trying again. A take-over's close and a superseded window's close are each
  recorded as on their way before they are sent, so two reports from one window never send
  the same close twice.
- **Viewlet reloads.** The first three loads of a viewlet are recorded as its attempts; a
  **Reload** after them is not. Three loads that fail in a row end the session, and a load
  that works starts the count again.
- Everything still open with Ontario Health is in plan section 3.3; risks are in section 18.
