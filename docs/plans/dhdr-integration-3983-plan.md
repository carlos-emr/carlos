# Ontario DHDR integration: design and implementation plan (issue #3983)

**Status: approved on 2026-12-08, with decisions D1 to D15 as recommended. A third review pass
after that approval refined D1, D13 and D14; a fourth, made with the first code, refined D1
and D13 again; a fifth refined D1, D5, D12 and D13 and one default behind D11; a sixth
reversed one of the fifth's changes to D1 and refined D5 and D13; and a seventh refined D1,
D11 and D13 (see "Third pass, after approval", "Fourth pass, with the first code", "Fifth
pass, with the ONE ID extension under way", "Sixth pass, with the ONE ID extension built"
and "Seventh pass, after the sixth-pass corrections" below). Implementation follows the
delivery sequence in section 17; steps 1 and 2 are built.**

This plan covers the Digital Health Drug Repository (DHDR) viewer for Ontario: searching a
patient's dispensed-drug and pharmacy-service history through the ONE Access Gateway, the five
mandated views, the temporary consent override through the Provincial Consent Override Interface
(PCOI) viewlet, printing, reporting, error handling and audit logging.

It is written against the OntarioMD *EMR DHDR Requirements v3.0 Final* (DHDR01.01 to DHDR15.02,
all Mandatory) and builds on the ONE ID and ONE Access Gateway foundation already on `develop`
(`io.github.carlos_emr.carlos.integration.oneid`). It replaces Phases 2 and 3 of the older plan in
issue #3983, which predates that foundation.

Section 2 lists the decisions and what was approved. Section 16 maps every OntarioMD
requirement to the class or screen that meets it.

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
| CMS events | The organisation-change event is out of scope; a language change is not mentioned | The guide requires an organisation-change and a language-change event when either differs from what was last sent. Section 8 adds both, and the rule for the practitioner identifier. (The fourth pass, below, removes the organisation-change event again.) |
| CMS message encoding | Not stated | A repository policy test forbids a HAPI JSON encoder outside one DSTU3 class. The message is built with Jackson. |
| Gateway HTTP 500 | A back-end timeout | Also a back-end error or a token the gateway could not validate. Section 12 no longer says "not responding" for it. |
| `authzid` | Assigned by ONE ID | Ontario Health's documents disagree on who creates it. Section 3.3 states both readings and which the plan follows. |
| Search parameters | The oldest query shape sends `patient.birthdate` | That statement spells it `patient.birthDate`; the three published statements differ in names and letter case. Section 5.1 sends each as its statement spells it. |
| Security-object test | The seed contract test checks the DHDR names | It reads only names written out in a call, so it would not see constants. Section 9 adds a DHDR test. |
| Test class names | `*Test` | The build accepts only `*UnitTest` and `*IntegrationTest` for new packages. |
| Files that change together | Complete | Section 14 adds `package.json`, a third encrypted-data test, and the four ONE ID classes of the reconnect path. |
| Default links | All three answered | OntarioMD's Exceptional Access Program address did not answer; the default is the province's current page. |

### Third pass, after approval

Two independent reviews followed your request for another pass. One read every OntarioMD
requirement against the design again. The other looked for breaking changes and for faults
that no application test would show. Each finding was checked against the specification or the
code before the text changed. Three approved decisions were refined as a result (D1, D13 and
D14, marked below); say so if you want any of them as first worded.

| Area | The plan said | What is true, and what the plan now does |
|---|---|---|
| Which ONE ID grant the gateway uses (D1) | Try the step-up grant, then the direct grant, and use the first that passes | A session can hold two live grants for different organisations, so falling back could send a call under the organisation the user had left. The choice now depends only on what the session holds, and one user action is bound to one grant. This adds a fourth gateway request option (sections 6.2 and 7). |
| Web application firewall | No rule is planned | Run through the real engine, six of fourteen sample override reasons were refused, and a DHDR message shaped like a Java or SQL error cut the reply off. Section 10 adds one request rule and narrowly keyed reply rules, each pinned by harness cases. |
| Search request | The query as tabulated | The gateway client refuses a query that holds a raw `\|`, so every search would have failed before it was sent. Values are percent-encoded, and a composed search goes through the real client in a test (section 5.1). |
| Going back a release | A rollback needs the profile re-saved | The previous release cannot open its settings page on a profile that holds the new field. The field is left out while empty, and the operator steps are stated (section 7). |
| Database transactions | Not stated | No transaction is held across a gateway call (section 4.1). |
| Long searches | A deadline with no upper limit | The deadline is 30 to 180 seconds and is kept, so no request reaches the web server's 300-second limit (section 5.1). |
| Viewlet frame | Only the viewlet origins may be framed | The ONE ID origin is allowed too, and a blocked frame is reported, retried and logged (sections 6.4 and 10). |
| Authority picker | The return destination is kept in the session | It is tied to its grant, expires, and is removed by every outcome of a submission (section 7). |
| Consent session (D13) | One at a time, looked up by ONE ID grant | One per user, across grants and browsers, because a reconnect creates a new grant (section 6.2). |
| After the viewlet closes | Two passages disagreed on whether a cancel or an error is followed by a new search | Search again after a reported success or no report, not after a cancel or an error (sections 6.2 and 6.3). (Changed by the fifth pass, below.) |
| Patient with no gender on file | Sent to CMS as `unknown` | `unknown` now stands only for a recorded "undisclosed". A record with no gender at all lacks an item CMS requires, so the consent sequence stops and names it (section 8). |
| Enabled but not set up | The clinical routes answer 404 | The page opens and says what is missing; a search, a consent step or a print answers with the same notice (section 4.1). |
| CMS waits | Not designed | A context response wait of 15 seconds by default, three attempts, and a 60-second budget (section 6.2). (Changed by the fourth pass, below.) |
| Optional items (D14) | Show or hide the prescriber phone and pharmacy columns | Only the columns the specification lets a user hide. Two small optional items were added: a "current prescriptions only" switch on the EMR list, and the sort order on the printout (section 11). |
| Privileges | Named in the text | Section 4.3 lists the privilege every route checks. |
| Schema contract | Regenerate from MariaDB, or leave it for CI | A server could not be started here. The rows were derived from the migration and the derivation was checked against rows already in the contract (section 15). |

### Fourth pass, with the first code

The persistence step (section 17, step 1) was built, and two more independent reviews
followed: one of the plan against the code and the specifications, one of the migration and
the files that change with it. Every finding was checked before anything changed, the first
by measurement in a browser. Decisions D1 and D13 are refined again, and one result of the
third pass (the CMS waits) is replaced; say so if you want any of them as first worded.

| Area | The plan said | What is true, and what the plan now does |
|---|---|---|
| A blocked viewlet frame | Any policy-violation event from the browser means the frame was blocked | The packaged web server adds a report-only policy to every page, and under it the browser raises that event for every viewlet load it allows. The page would have cancelled every good launch. Only an event marked as enforced, for the frame directive, counts (sections 6.4 and 10). |
| A viewlet message with a success and an error | Two rows of the table gave opposite actions | The developer guide's own sample carries both. A success decides: close, clear the context, search again, and show the errors as well (section 6.3). |
| Which grant, outside the gateway (D1) | Only the gateway's choice changes | Logout, disconnect and the ONE ID account page choose in the old order. A reconnected grant would have stayed active after logout, and the account page would have shown another organisation than the one in use. They now end, or show, what the gateway uses (section 7). |
| A picker left unfinished (D1) | Not considered | It would stand in front of a working direct grant. Gateway calls are refused with a link back to the picker, and the direct grant is not used in its place (section 7). |
| A consent session left open (D13) | "Closed on the user's next DHDR action" | No step did that, and doing it would close a session still open in another window. The page now reports a closing window; what is still left is closed when the user agrees at the next override, and lapses after eight hours (section 6.2). |
| Organisation change | An `OH.Organization-change` event when the organisation differs | With the gateway on, a switch always creates a new grant and so a new topic; the event could never be sent. It is removed, the difference from the developer guide is listed for conformance testing, and an open viewlet is closed when a switch starts (sections 3.3, 6.2 and 8). |
| CMS waits | 15 seconds by default, a setting of its own, a 60-second budget | OntarioMD's specification says the gateway defines every CMS timeout. Each attempt waits the gateway timeout period, the setting is gone, and attempts run only while the request's time budget allows (section 6.2). |
| Time limits | "A search never outlasts its deadline"; one gateway call takes 77 seconds at most | A call can also wait for a free slot: 87 seconds at most. The first call always runs, so a deadline bounds when the last call starts. One rule now covers every request (sections 5.1 and 13). |
| Going back a release | Clear the resource-profile field and save | The settings action ignores blank fields, so the field could not be cleared. A submitted empty value now clears that one field (section 7). |
| What the page posts after the viewlet | Not stated | Only the outcome and return codes of a fixed pattern. The viewlet's free text is shown on the page and never sent to CARLOS (section 6.3). |
| Delivery order | All firewall rules in step 5 | A repository test refuses a rule that names a route which does not exist yet. The rules for the two administration pages move to step 6 (section 17). |
| Lists | Four ONE ID classes; some new behaviour without a test | Section 14 names every ONE ID file that section 7 changes, and section 15 adds the missing tests. |
| Page policy | "The application has no enforcing policy of its own" | A few pages set one. The text now says there is no site-wide one (section 10). |
| Migration | No project audit columns; some look-ups without an index | The six tables carry `lastUpdateUser` and `lastUpdateDate`, which the schema guide requires of new tables. Five indexes were added for the log pages' look-ups and one unused index removed (section 9). |

### Fifth pass, with the ONE ID extension under way

Two more independent reviews followed the fourth pass's corrections: one of the plan
against the code and the specifications, one of the persistence code. Every finding was
checked against the code or the specification text before anything changed. Decisions D1,
D5, D12 and D13 are refined, one default behind D11 changes, and one result of the third
pass (when to search again) is replaced; say so if you want any of them as first worded.

| Area | The plan said | What is true, and what the plan now does |
|---|---|---|
| The organisation on a grant (D1) | The organisation selected on the grant is sent to CMS and written to the logs | A user with several organisations could choose one at ONE ID and another in CARLOS's own picker. Every gateway call would then run under the first, which is the one in the token, while CARLOS recorded and sent the second, and CMS would refuse the override. With the gateway on, the organisation the token names is now the grant's organisation, the grant records it, the gateway refuses a grant where the two differ, and a DHDR reconnect asks ONE ID for the organisation the user already had (sections 6.5, 7 and 8). This changes sign-in for such a user: CARLOS no longer shows its own picker when the token already names an organisation. Nothing changes while the gateway is off. |
| A silent context service | An event is sent again after a timeout or a transport failure; an error is an answer | The gateway reports a back end that did not answer as HTTP 500, which was neither, and it does so at the same 60 seconds at which CARLOS itself gives up. Any 5xx on a context event now counts as no acknowledgement and is tried again (sections 6.2 and 12). |
| Closing the patient context (D12) | "The patient context is always closed" | It cannot be closed once the ONE ID token has expired, and the token lasts ten minutes while the viewlet asks for a printed and signed form. The decision, the requirement rows and the risk table now say so. The default minimum token life for starting an override rises from 120 to 300 seconds, and the viewlet window shows the time left (sections 6.2, 6.5, 16 and 18). |
| A consent step that stops before the viewlet | `Patient-close` after every viewlet session | Nothing closed a patient context whose sequence stopped after `Patient-open`. A session now counts as open from the first attempt to send `Patient-open`, and cancelling, leaving the page or starting another search each report a close (section 6.2). |
| After the viewlet closes | Search again after a success or no report only | DHDR11.02 asks for the re-submission wherever a response came back. The search now runs again after every outcome the viewlet returns; a block that still stands is shown like any other (sections 6.2 and 6.3). |
| Two consent windows (D13) | Prevented across grants and browsers | A window in another browser stayed open until its next request, which might never come. A page with a consent step open now asks every 15 seconds whether it is still the current one and closes when it is not. This adds one route (sections 4.3 and 6.2). How OntarioMD reads "prevent" is listed for conformance testing (section 3.3). |
| Taking over a consent session | The order of steps was not stated | Mark the other session superseded, try its `Patient-close` once, then run the new sequence whatever the result (section 6.2). |
| Logout with two grants | Each grant is ended as one is today | The grant in use supplies ONE ID's end-session request, and each grant gets one bounded revocation attempt, so such a logout can take three seconds longer (section 7). |
| Drift between entities and migration | Caught by the schema contract job | That job compares the migration with the contract file, never with the entities. A unit test now compares every DHDR and CMS entity with the migration text (sections 9 and 15). |
| Lists | Complete | Section 14 adds `OneAccessGatewayResponse`, the organisation classes and the launch-parameter classes; section 15 adds the tests for everything above. |

The persistence review also found a defect in the existing ONE ID code, outside DHDR: a
Direct ONE ID user with more than one facility could never finish choosing a facility,
because one update statement named a column the grant does not have. It is fixed, with
tests, in the same commit as the persistence corrections.

### Sixth pass, with the ONE ID extension built

Three more independent reviews followed: one of the plan against the code and the
specifications, one of the ONE ID code, one of the persistence code. They found one
blocker, eight things that should be fixed and seventeen smaller ones. Each was checked
against the code or the specification text first; all held, and all are dealt with here
or in the code. One change made in the fifth pass is reversed, and D5 and D13 are refined;
say so if you want any of them as first worded.

| Area | The plan said | What is true, and what the plan now does |
|---|---|---|
| Who chooses the organisation (D1) | With the gateway on, the organisation the token names is the grant's, and CARLOS's own picker is not shown | That had ONE ID's picker make the choice for a user with several organisations. OntarioMD's SSO03.01 says the EMR must use its own, and that Ontario Health's picker "is not an acceptable implementation"; SSO03.03 requires CARLOS's prompt. Now CARLOS chooses and the token confirms: no request for the gateway's token leaves without naming an organisation, and a grant keeps a gateway token only if the token names that organisation. Two things follow for users. A session opened with ONE ID holds no gateway token until its first "Connect ONE ID", because a sign-in cannot name an organisation. And a connect by a user with several organisations, naming none, makes two trips to ONE ID with CARLOS's picker between them. A registration with the broker as selection source can no longer enable the gateway. Built and tested (sections 3.2, 3.3, 6.5, 7, 12, 16.2 and 18). |
| Time limits while the viewlet is open | "CARLOS sets no time limit of its own" | CARLOS does not time the viewlet, but the user's session still ends for inactivity, and work inside the viewlet is not activity CARLOS can see: fifteen minutes by default for a session opened with ONE ID, sixty for a password session. The viewlet window now says when, with a **Stay signed in** button. The time left on the ONE ID connection, and the minimum needed to start an override, are measured against the earliest of the grant's four limits and no longer the token alone (sections 4.3, 6.4, 6.5, 7 and 12). |
| A reply larger than CARLOS accepts | Shown as "not responding, try again" | Trying again fails the same way every time. DHDR searches now pass the 4 MiB ceiling in place of the 1 MiB default, the gateway client reports an over-size reply with a reason of its own, and the user is told to narrow the period (sections 7, 12 and 13). |
| A 5xx from the context service | "CMS publishes no 5xx reply of its own" | It publishes 500 on every transaction page and in the developer guide. A 5xx is still sent again, because an event is safe to repeat; after the last attempt, one that carries a CMS error is reported as the service's answer, with its code (sections 3.2, 6.2 and 12). |
| Opening a patient over one left open | Confirmed: the new `Patient-open` overwrites the patient | The published rule covers duplicate events only, and the developer guide requires a close first. It is now an open item, and a refused `Patient-open` is followed by one more attempt at the outstanding close, with a new connection as the way out (sections 3.3, 6.2 and 12). |
| The record of an open consent session (D5, D13) | Kept on the context-session row of the ONE ID grant | That row is deleted with its grant a day after the grant expires, so a session nobody came back to lost its only marker and was never recorded as lapsed. The override row, which is never deleted, is now the record. It also lets the database refuse a second open session for one user, and a second decision for one blocked search, which the earlier tables could not (sections 6.2, 8, 9 and 15). |
| A blocked viewlet origin | "Recorded with the attempt" | The attempt had no column for it. It has one now (sections 6.4 and 9). |
| Starting a consent step over | Left open: a prompt could be answered again for the same blocked search | With one decision for one blocked search, the plan now says what a second answer meets. A decision that is finished, or that began under another ONE ID connection, is never continued: the request is answered 409 and the page offers **Search again**, which brings a new block and a new prompt. The values a decision row takes are listed (sections 6.2, 9, 11.3 and 12). |
| Smaller corrections | | The reconnect form's field is `returnDestination`; the account page's own form sent a field nothing read. Firewall reply rules name their two administration pages, the consent report for both methods. Section 3.3 has twelve items, not eight. The access token is cleared at eleven places, not ten. The privilege names have a class, `DhdrPrivileges`, and a test. The round-trip tests do not catch two swapped columns; the contract test now does. |

The ONE ID code review also led to changes outside the organisation choice, all built and
tested (section 7): the gateway client's second look at a grant under its dispatch lock
now gives the same reasons as the first; an unreadable organisation claim in the access
token counts as no organisation, without falling back to the ID token; a malformed
viewlet-origin list allows no origin, without stopping the application; the ONE ID account
page shows a connection only while it can be used, with the organisation's friendly name
and a switch link; three refusals have a message of their own; and the authority
administration page refuses one organisation entered twice in two notations, has a
Deactivate button, and on deactivation ends only that provider's connections, where it
ended every provider's under the organisation.

### Seventh pass, after the sixth-pass corrections

Three independent reviews again: of the plan, of the ONE ID code and of the persistence
code. None found a blocker. They found six things that should be fixed and eight smaller
ones. Each was checked against the code or the specification text first; all held, and all
are dealt with here or in the code. D1, D11 and D13 are refined; say so if you want any of
them as first worded.

| Area | The plan said | What is true, and what the plan now does |
|---|---|---|
| What a sign-in with ONE ID attempts (SSO01.01) | "SSO01 … Not changed here" | It is changed. A sign-in with ONE ID used to ask for the gateway's token and, since the sixth pass, cannot. OntarioMD's SSO01.01 says that once the user has authenticated with ONE ID at login the EMR "MUST attempt authentication to respective EHR Services". The DHDR page of a session that has already been to ONE ID now makes the connect by itself, once, so the user presses nothing. A session that has never been to ONE ID still gets the button, which is the prompt SSO01.04 requires. The matrix row is corrected and the reading is put to OntarioMD (sections 3.3, 6.5, 11.3, 12, 16.2 and 18). |
| The search that waits across a reconnect | Kept in the user's CARLOS session | A session has one such note and a user can have two DHDR windows, so the window that pressed Connect could come back to the other window's patient. The waiting search is now kept by the window itself and written when its own Connect button is pressed, which also covers the buttons a consent step shows. Nothing is kept on the server (sections 4.3, 4.4, 6.5 and 15). |
| Whose consent step a request may continue | Stated only for a new decision | The four routes that name an existing decision checked the patient privilege and not that the decision was the caller's. One rule now covers them: the decision must belong to the signed-in user and to the patient the request was authorised for, or the answer is "not found", before any other rule is applied (sections 4.3, 6.2 and 15). |
| A consent step taken over from another browser | The superseded window may only ask whether it is current | That window can still hold its own live connection and topic, so it can still close its patient. It now sends that one `Patient-close` when it learns it was superseded (sections 6.2, 6.3 and 16). |
| Who forms the groups | The matrix and the test list said the server; sections 5.3 and 11.3 said the page | The page, after filtering, so that a group always shows the most recent event still listed. The server gives each event its group key. `DhdrEventGroup` is gone (sections 4.4, 5.2, 15 and 16.1). |
| Four values left to the implementer | | A blocked search can be answered while its result is still held, which is 15 minutes; after that the answer is **Search again**. A patient gender code CARLOS does not know is sent to the context service as `unknown`. DHDR tables that cannot be read count as DHDR disabled, and the administration pages name the missing migration. The override reason is optional and at most 512 characters (sections 4.1, 6.2, 8, 11.3 and 12). |
| The ONE ID code | | Five corrections, built and tested (section 7). Deactivating one provider's organisation queued every held token in the deployment for revocation, and now queues only that provider's. The access token's audience rule follows what the request asked for. The picker serves a session opened with ONE ID from its sign-in once a later connection has ended. The account page offers Connect ONE ID whenever the session holds no gateway token it can use. A connect that names no organisation names the one the session is using. |
| The persistence code | | Two indexes that no query used are removed from the migration before it is first released. The look-up of an earlier session on the same grant now names the user as well. The wording about when a session counts as open is corrected (section 9). |
| Smaller corrections | | Step 1 of the delivery sequence carries both of the grant's new columns. Section 3.3 has thirteen items. The DHDR page has five scripts, not four. |

One thing the ONE ID review pointed at is left as it is, and is yours to decide. The
foundation ends a session that was opened with ONE ID at the earliest of three times: the
ID token's expiry, the sign-in plus the token response's `expires_in`, and the sign-in
plus the profile's maximum grant lifetime. `expires_in` is the access token's lifetime,
ten minutes in Ontario Health's specification, so such a session ends about ten minutes
after sign-in, whatever the user is doing. The foundation was built that way before this
change and its operator guide describes it. This change does not touch it; sections 6.4,
7 and 18 say what it means for DHDR.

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

## 2. Decisions

All fifteen were approved as recommended on 2026-12-08. The third pass then refined the
wording of D1, D13 and D14, the fourth refined D1 and D13 again, the fifth refined D1,
D5, D12 and D13, the sixth changed D1 once more and refined D5 and D13, and the seventh
refined D1, D11 and D13; the header lists what changed in each.

| # | Decision | Recommendation | Reason |
|---|---|---|---|
| D1 | Extend the ONE ID foundation | Yes, as section 7 lists: capture `toolbar`, `authzid` and the `rid` claim; store them encrypted on the grant; send `_profile`; add the settings fields the gateway needs (mTLS key alias and password, origin, scopes, resource profiles, subscribed products); add four gateway request options; and make a ONE ID reconnect usable (which grant the gateway uses, with logout, disconnect and the account page following the same grant; a return destination; the authority picker). With the gateway on, CARLOS chooses the organisation and the token must confirm it (sixth pass; the fifth had the token choose). The access token's audience is checked against what each request asked for (seventh pass). | Without each of these DHDR either cannot be sent, cannot open the consent viewlet, stops working ten minutes after sign-in, or can act under one organisation while recording another. All but two add to the foundation. The grant choice and the way a grant's organisation is chosen each correct a defect; neither loosens a check, and the second adds one. |
| D2 | Default query shape | The current Ontario Health search (`Bundle?composition.patient.identifier=…`, capability statement dated 2025-03-12). Two older published shapes stay selectable by an administrator. | OntarioMD's 2023 text names the endpoint `MedicationDispense`; Ontario Health has since published two newer shapes. The endpoint value has no default: Ontario Health supplies it at onboarding. |
| D3 | Privileges | Clinical use, including the consent decision: `_rx` read, checked against the patient, plus `_oneid.use` (enforced by the gateway). New `_admin.dhdr.config` and `_admin.dhdr.audit`. Saving a personal default: `_pref` write. | Matches how the Rx module is guarded. The override itself is authorised by Ontario Health inside the viewlet under the user's own ONE ID. Stricter alternative: require `_rx` write to choose Continue. |
| D4 | New packages | `integration.dhdr` and `integration.cms`. | CMS is a separate provincial service with its own logging requirement (CM07.01) and will be needed by DHIR and other viewlets. |
| D5 | Schema | One Ontario migration, `on/V1.0.84`, adding six tables and two columns on the ONE ID grant (section 9). | Each table answers a named logging or configuration requirement. |
| D6 | Spring wiring | DHDR and CMS beans are `@Lazy` component-scanned services. The new ONE ID resolver is declared in `applicationContextOneId.xml`. | The ONE ID context is lazy so that BC installs still start, and its cipher bean cannot be injected by type. Ontario billing forbids `@Lazy`; this is the one deliberate departure. |
| D7 | Viewlet origin allowlist | New server-file property `oneid.viewlet.allowedOrigins` with **no default**. The consent override reports "not configured" until an administrator sets it from the onboarding packet. | The viewlet address comes from the token response and is loaded in the user's browser. Revision 1 proposed a default; the developer guide shows two different example origins, so neither is safe to assume. |
| D8 | Provenance | New code is written from the public OntarioMD and Ontario Health documents and from CARLOS code only. | I have not read OSCAR 19 or Open-O source. I did read issue #3983 at your direction; it summarises the fork's implementation, including its older query shape. Section 3.4 answers your question about using the fork's code. |
| D9 | Files under `database/` | Approving this plan approves creating the migration and updating `database/mysql/migration/README.md` and `database/mysql/schema-contract/on.json`. | `CLAUDE.md` lists `database/**` as protected. The tool settings contain both an allow rule for new `on/V1.0.*` migration files and a deny rule for writing anything under `database/`, and deny rules win. If a write is refused I will not work around it; I will give you the content to place. |
| D10 | Delivery | Seven commits on `claude/nifty-mccarthy-u1extw`, each compiling and passing its tests (section 17). No pull request until you ask. | About 125 small production classes, 6 JSPs, 5 scripts and 55 test classes. |
| D11 | Access-token lifetime | Ship with a reconnect that returns the user to the pending search (section 6.5). A session that has already been to ONE ID makes it without being asked; one that has not is shown a button (seventh pass). It needs three small ONE ID changes and step-up mode switched on. Decide token renewal separately, as a ONE ID change; section 6.5 says what the ten-minute token costs until then. | The foundation requests no refresh token by design, and its own plan says any renewal must be built with cross-node locking. OAG01.05 ("refresh tokens when they expire") is therefore not fully met by the foundation today, and I will not claim it is. |
| D12 | CMS `userLogout` | Not in this change. | It needs a hook in the ONE ID logout path, which revokes grants in four places. Neither OntarioMD nor Ontario Health's guide makes it mandatory. Consequence: after a consent override, the organisation and practitioner context stays in CMS after the user leaves; the developer guide says a lost context session is cleared from the CMS cache after 8 hours, when the ONE ID session expires. The patient context is closed after every consent session CARLOS can still reach. Section 6.2 lists the cases where it cannot; the commonest is a viewlet session that outlasts the ONE ID token (section 6.5). |
| D13 | Two consent sessions at once | Refuse the second, name the reason, and offer "close the other session and continue here". The open session is looked up by user, not by ONE ID grant, so a reconnect or a second browser cannot open a second one unnoticed. A window that closes with a consent step open reports it, so few sessions are left open; one that is meets the same offer. A window with a consent step open also asks every 15 seconds whether it is still the current one and closes when it is not, so a window in another browser does not stay open. That window sends its own `Patient-close` as it closes, when its connection still can (seventh pass). | CM06.01 requires warning the user when two context-aware windows may be open, and suggests a control that prevents it instead. With the control in place, neither the warning nor the per-user switch in CM06.02 is required; the offer names the other session, so the user is told as well. Section 3.3 lists this reading for conformance testing. |
| D14 | Optional items | Included: show or hide the prescriber phone column on the drug views, and the pharmacy name, pharmacist and pharmacy fax columns on the pharmacy-service views (all shown at first); gender and date of birth sent with the search; a "current prescriptions only" switch on the EMR list of the comparative view; the sort order named on the printout. Not included: printing a filtered subset or the comparative layout; saving the printed viewlet form to the chart; search by patient name; choosing extra EMR prescription fields to display. | Each is a MAY or a SHOULD in the specification. The specification allows hiding only those columns: the dispensing pharmacy and its fax number always show on the drug views. The excluded ones add risk or scope without a requirement behind them. |
| D15 | Commit sign-off | **Decided: yes, on your authority.** Every commit from this revision's follow-up onward carries your `Signed-off-by` line. | The repository's DCO check requires it on pull-request commits. The first two plan commits were pushed before you answered and have none; repository rules do not let me rewrite them. The check accepts a maintainer's confirmation comment on the pull request for such commits. |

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
- The organisation in a token. The access token's `uao` claim is mandatory and holds a
  single value; the ID token's is optional (OIDC specification). The developer guide says
  the organisation "can be retrieved by parsing through the access_token or id_token values
  in the token response".
- Who chooses the organisation. The OIDC specification (section 3.3) gives three rules: a
  `uao` sent with the authorisation request is checked and used; with none sent and one
  organisation, that one is passed on; with none sent and several, "the ONE ID OIDC Service
  will request the user to select one", a picker it offers "when it is not managed by the
  client". The sequence diagram shows both ways: the client's own picker (an identity
  request, the list of organisations, the client's choice, then the request for the access
  token), and one request when the client has settled the organisation ahead of time.
  OntarioMD's Federation ID and SSO requirements decide between them for an EMR: the EMR
  holds each user's organisations with friendly names (SSO03.01, SSO03.02), prompts from
  them itself (SSO03.03) and sends the choice with the request (SSO03.04), and "Leveraging
  the OH UAO Picker is not an acceptable implementation" (SSO03.01).
- CMS processes events in the order they arrive, and "for duplicate events CMS will ALWAYS
  overwrite the resources that were sent", so repeating an event does no harm. Its
  published replies are 200, 204, 400, 404, 405 and 500: the response-handling page lists
  the first five, and the transaction pages and the developer guide add 500. An error reply
  carries a code and a reason. The developer guide requires that a client switching
  patients "must first issue a Patient-close event, followed by a Patient-open event".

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
   whether CMS accepts a new topic with `OH.userLogin` after an organisation switch, where
   the developer guide describes `OH.Organization-change` on the existing topic (section 8
   says why CARLOS cannot send that event); whether CMS accepts a `Patient-open` on a topic
   where an earlier patient's `Patient-close` could not be delivered (only duplicate events
   are published as overwriting; section 6.2 says what CARLOS does if it is refused); and
   one sentence in the guide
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
   whether real documents use contained resources, and provincial or local product numbers
   in place of a DIN, as the profiles allow; and, when a dispense carries two identifiers,
   which one is the current Rx number (the published package names no slice).
7. **Viewlet behaviour:** whether its inherited authorisation survives the expiry of the EMR's
   access token; which origins it navigates through inside the frame (the page's frame policy allows the
   viewlet origins and the ONE ID authorisation origin, and reports any other); whether printing works under the mandated
   sandbox.
8. **Two default links.** OntarioMD's address for the disclaimer form is on a retired site;
   the form now lives at `https://forms.mgcs.gov.on.ca/en/dataset/014-5056-87`, the proposed
   default. OntarioMD's address for the Exceptional Access Program did not answer; the proposed
   default is the province's current page (section 13). Both are settings.
9. **Who chooses the organisation.** What ONE ID and CMS do for a user with several
   organisations has been read, not seen: no test account with two was available. The
   design in section 7 (CARLOS chooses, the token confirms) rests on three things the
   specification says and testing must show. An identity-only request never brings up ONE
   ID's own picker. A second request that names the organisation is answered from the ONE
   ID session already open, without the user signing in again. And the access token of a
   request that named an organisation names that organisation. Where the third fails the
   connection is refused and the user is told so; a clinic would then be unable to use DHDR
   until it is resolved. ONE ID writes an organisation both as `OID:UPI` and as the UPI
   alone; CARLOS treats the two as one organisation everywhere it compares, and testing
   must confirm that ONE ID accepts the notation the administrator entered when it is sent
   as `uao`.
10. **How long a consent override takes in the viewlet.** It decides how often the
   ten-minute token expires first (section 6.5). Also unknown: whether CMS would accept a
   `Patient-close` for an earlier topic under a later token of the same ONE ID session.
   CARLOS does not try, because it keeps a topic to one grant (section 8).
11. **Two consent windows.** Whether OntarioMD accepts the control in section 6.2 as
   preventing two windows, so that the per-user switch of CM06.02 is not required. If it
   does not, the switch and its log entry are a small addition to the user's DHDR
   preferences.
12. **Two readings of SSO03.03 and SSO03.04 in the existing ONE ID code.** Neither is
   changed here, and both are put to OntarioMD. First, a user with no organisation
   assigned: the requirement says the EMR "MUST continue with no assigned UAO value" and
   "MUST NOT attempt to interact with the Authentication Server or the OAG". With the gateway
   on, a connect by such a user is refused before anything is sent to ONE ID, which is that
   rule. A direct
   ONE ID sign-in by such a user is refused by the existing code after the sign-in, and the
   user signs in with the CARLOS password instead; whether "continue" requires the ONE ID
   sign-in itself to succeed is the question. Second, the registration setting
   `FEDERATION_ENTITLEMENT` lists the organisations in the user's ONE ID token in place of
   those an administrator assigned. The default, `LOCAL_AUTHORIZATION`, is what the
   requirement's wording describes ("the configured UAO values in the EMR Offering"), and
   the operator guide says to use it for DHDR.
13. **SSO01.01 after a sign-in with ONE ID.** The requirement says that once the user has
   authenticated with ONE ID at login, the EMR "MUST attempt authentication to respective
   EHR Services that leverage the IDP (i.e., without needing the user to enter EMR
   credentials) and for which the user has access". Before the sixth pass a sign-in with
   ONE ID asked for the gateway's token in the same request. It no longer can, because
   that request cannot name an organisation (SSO03.01, section 7). CARLOS now makes the
   attempt at the first use of a gateway service: the DHDR page of a session that has
   already authenticated with ONE ID sends the connect by itself, naming the session's
   organisation, and while ONE ID still has the user's session the user types nothing and
   presses nothing (section 6.5). The reading put to OntarioMD is that this is the
   attempt the requirement asks for. If OntarioMD wants it made during the sign-in, the
   same request can follow the sign-in once it has settled the organisation; that is a
   change to every path by which a ONE ID sign-in completes, and it is not made here.

Nothing can go live without Ontario Health onboarding, credentials and conformance testing.

### 3.4 Can the open items come from the Open-O fork's code?

They could be read there, but I recommend against it, for four reasons.

- This session's repository access is limited to the `carlos-emr` repositories. The fork is not
  among them.
- The ONE ID module was built under a clean-room protocol whose charter classes the fork's
  sign-on code as material implementers must not read. DHDR extends that module.
- The fork is not authoritative. Issue #3983 shows it used the older `MedicationDispense` search
  that Ontario Health has since replaced.
- Ontario Health's own documents settled all but the thirteen items above, and those are exactly
  the things conformance testing exists to settle.

If you still want it consulted, the route that keeps the clean-room record intact is the existing
`/cleanroom-spec` command, run in a separate session that never writes ONE ID or DHDR code and
produces a written description of those thirteen items only.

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
- **Availability.** The clinical routes (`dhdr/history`, `search`, `resume`, the consent and
  viewlet routes, `print`, `searchDefault`) answer 404 outside Ontario and while DHDR is
  disabled. The administration routes and `dhdr/rxLinks` need only Ontario: the settings page
  must be reachable in order to enable DHDR, and the two coverage links are required whether
  or not DHDR is on.
- **Enabled but not set up.** DHDR is set up when the endpoint value is present and the ONE ID
  gateway and step-up modes are both on (section 6.5). When it is enabled but not set up, the
  DHDR page still opens and says what is missing and that an administrator must fix it; a
  search, a consent step or a print answers with the same notice and sends nothing. The user
  never gets a bare "not found" from a link the page itself offered.
- **Tables that cannot be read.** When the DHDR settings cannot be read from the database,
  which means migration `on/V1.0.84` has not run, DHDR counts as disabled: the clinical
  routes answer 404 and `dhdr/rxLinks` renders an empty fragment, since the addresses of
  its links are settings. The administration pages open with a notice that names the
  migration, and one error line is logged.
- Assemblers hold presentation logic only and never write. View models are immutable records
  whose fields are already formatted. JSPs render from `${model.*}` with `<carlos:encode>` and
  contain no scriptlets and no `SpringUtils.getBean`.
- Loaders are `@Transactional(readOnly = true)`; persisters are `@Transactional`; a DAO touches
  one entity and never calls another DAO.
- **No transaction is held across a gateway call.** `DhdrSearchService`, the consent workflow
  and `ContextManagementService` are not transactional. Each loader or persister call is its
  own short transaction, committed before the next gateway call starts. A gateway call can
  last over a minute and writes its own audit rows in separate transactions. An outer
  transaction would keep a pooled database connection for all that time, and the insert of a
  context-session row would hold a lock on its grant row that the gateway's own handling of
  a rejected token would then have to wait for.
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
  config/      DhdrPrivileges: the two security object names
io.github.carlos_emr.carlos.integration.cms
  service/  dto/  model/  dao/  support/
```

### 4.3 Routes and actions

All in `struts-integration.xml` (package `integration`); `struts.xml` is not touched.

| Route | Method | Privilege | Class | Result |
|---|---|---|---|---|
| `dhdr/history` | GET | `_rx` read, for the patient | `ViewDhdrHistory2Action` | `WEB-INF/jsp/dhdr/history.jsp` |
| `dhdr/search` | POST | `_rx` read, for the patient | `SearchDhdr2Action` | JSON, `NONE` |
| `dhdr/resume` | GET | `_rx` read | `ResumeDhdrSearch2Action` | `WEB-INF/jsp/dhdr/resume.jsp` |
| `dhdr/consentDecision` | POST | `_rx` read, for the patient | `RecordDhdrConsentDecision2Action` | JSON, `NONE` |
| `dhdr/consentContext` | POST | `_rx` read, for the patient; the decision must be the user's own, for that patient | `SubmitDhdrConsentContext2Action` | JSON, `NONE` |
| `dhdr/viewletAttempt` | POST | `_rx` read, for the patient; the decision must be the user's own, for that patient | `RecordDhdrViewletAttempt2Action` | JSON, `NONE` |
| `dhdr/viewletOutcome` | POST | `_rx` read, for the patient; the decision must be the user's own, for that patient | `RecordDhdrViewletOutcome2Action` | JSON, `NONE` |
| `dhdr/consentSession` | POST | `_rx` read, for the patient; the decision must be the user's own, for that patient | `CheckDhdrConsentSession2Action` | JSON, `NONE` |
| `dhdr/print` | POST | `_rx` read, for the patient | `PrintDhdrHistory2Action` | PDF, `NONE` |
| `dhdr/searchDefault` | POST | `_rx` read and `_pref` write | `SaveDhdrSearchDefault2Action` | JSON, `NONE` |
| `dhdr/rxLinks` | GET | `_rx` read | `ViewDhdrRxLinks2Action` | `WEB-INF/jsp/dhdr/rxLinks.jsp` (fragment) |
| `admin/dhdr/settings` | GET | `_admin.dhdr.config` read | `ViewDhdrSettings2Action` | `WEB-INF/jsp/admin/dhdr/settings.jsp` |
| `admin/dhdr/settings/save` | POST | `_admin.dhdr.config` write | `SaveDhdrSettings2Action` | 303 redirect |
| `admin/dhdr/consentReport` | GET, POST | `_admin.dhdr.audit` read | `ViewDhdrConsentReport2Action` | `WEB-INF/jsp/admin/dhdr/consentReport.jsp` |
| `admin/dhdr/transactionLog` | GET | `_admin.dhdr.audit` read | `ViewDhdrTransactionLog2Action` | `WEB-INF/jsp/admin/dhdr/transactionLog.jsp` |

`dhdr/resume` is where ONE ID returns the user after a reconnect (section 6.5). It renders
one small page and reads nothing about any patient. The search that was waiting is kept by
the window that pressed Connect, in the browser's `sessionStorage`: the patient number, the
period and the time, and nothing else. The page's script reads it and, when it is no more
than 15 minutes old, goes to `dhdr/history` for that patient. There the usual access check
runs, and the page auto-posts the search with the kept period and then discards it. With
nothing kept, the page says that ONE ID is connected and asks the user to reopen DHDR from
the chart. Nothing is kept on the server and nothing is written to the database.
The four routes that continue a consent step name a decision by its number. Each first
requires that decision to be the signed-in user's and to be for the patient the request
was authorised for, and answers "not found" otherwise (section 6.2).
`dhdr/consentContext` is the user-triggered retry that CM05.01 requires, and carries the
"continue here" choice of decision D13. `dhdr/consentSession` answers whether a consent
step is still the user's current one; a page with a consent step open asks every 15 seconds
(section 6.2). It reads one row, writes nothing and sends nothing to the province. It
carries `autoRefresh=true`, the marker both of CARLOS's idle timers use for a page's own
polling, so it never keeps an idle session alive. The same route sent without that marker
is the viewlet window's **Stay signed in** button (section 6.4): a request the user made,
which both timers count. The consent report accepts POST for filtered searches so
a patient's last name never appears in a URL or an access log.

### 4.4 Class inventory

**Presentation**

| Assembler | View model | Rendered by |
|---|---|---|
| `DhdrHistoryViewModelAssembler` | `DhdrHistoryViewModel` | `history.jsp` (page shell: EMR patient identity, the default period, the disclaimer, labels, and what is missing when DHDR is not set up) |
| `DhdrResumeViewModelAssembler` | `DhdrResumeViewModel` | `resume.jsp` (the address of the DHDR page and the two messages: returning to the search, and "ONE ID is connected; reopen DHDR from the chart") |
| `DhdrSearchResultViewModelAssembler` | `DhdrSearchResultViewModel` with `DhdrEventRow` (each with its group key), `DhdrIdentityComparison`, `DhdrNotice`, `DhdrFilterOptions`, `EmrMedicationRow` | JSON for the results region |
| `DhdrRxLinksViewModelAssembler` | `DhdrRxLinksViewModel` | `rxLinks.jsp` |
| `DhdrSettingsViewModelAssembler` | `DhdrSettingsViewModel` | `settings.jsp` |
| `DhdrConsentReportViewModelAssembler` | `DhdrConsentReportViewModel` | `consentReport.jsp` |
| `DhdrTransactionLogViewModelAssembler` | `DhdrTransactionLogViewModel` | `transactionLog.jsp` (two lists: DHDR interactions and Context Management interactions) |

**Commands, results and validators**

| Kind | Classes |
|---|---|
| `command/` | `DhdrSearchCommand`, `DhdrConsentDecisionCommand`, `DhdrConsentContextCommand`, `DhdrViewletAttemptCommand`, `DhdrViewletOutcomeCommand`, `DhdrConsentSessionCommand`, `DhdrPrintCommand`, `DhdrSettingsUpdateCommand`, `DhdrSearchDefaultCommand`, `DhdrConsentReportCommand`, `DhdrTransactionLogCommand` |
| `dto/` | `DhdrSettings`, `DhdrQueryProfile`, `DhdrAvailability`, `DhdrConnection`, `DhdrSearchMode`, `DhdrSearchPeriod`, `DhdrSearchDefault`, `DhdrPatientIdentity`, `DhdrDispenseEvent` (with `DhdrPrescriber`, `DhdrPharmacy`, `DhdrAmount`, `DhdrDosage`, `DhdrFrequency`, `DhdrEventDate`), `DhdrOutcomeIssue`, `DhdrBundlePage`, `DhdrSearchOutcome`, `DhdrSearchResult`, `DhdrGatewayExchange`, `DhdrEndpoint`, `DhdrTimeBudget`, `EmrMedicationRecord`, `PcoiViewletLaunch`, `PcoiViewletMessage` |
| `validator/` | `DhdrSearchValidator`, `DhdrConsentDecisionValidator`, `DhdrSettingsValidator` |

**Services (`integration.dhdr.service`)**

| Class | Role |
|---|---|
| `DhdrAvailabilityResolver` | Available, not set up (with what is missing), disabled, tables not readable, or not Ontario (section 4.1). Fails closed. |
| `DhdrSettingsLoader`, `DhdrSettingsPersister` | Read the single settings row; save it with optimistic versioning and an audit entry. |
| `DhdrSearchDefaultResolver`, `DhdrSearchDefaultPersister` | The user's default, then the clinic's, then 120 days; save the user's default. |
| `DhdrPatientIdentityLoader` | Builds the patient identity from `Demographic` and reports missing mandatory data. |
| `DhdrEndpointResolver` | Builds the target from the toolbar issuer and the endpoint value; checks the origin against the server allowlist. |
| `DhdrSearchRequestComposer` | Builds the query for the selected shape and period (section 5.1). |
| `DhdrGatewayService` | Wraps `OneAccessGatewayClient`; the only DHDR class that touches gateway types. |
| `DhdrBundleParser` | Parses search Bundles (HAPI FHIR R4) into `DhdrDispenseEvent` records and the DHDR patient identity (section 5.3). |
| `DhdrOperationOutcomeParser` | Parses and classifies issues: consent block, temporary unblock, errors (section 5.4). |
| `DhdrSearchService` | The search use case end to end (section 5). |
| `DhdrTransactionLogPersister`, `DhdrTransactionLogLoader` | Write a log row in its own transaction; page the log. |
| `DhdrResultCacheService` | Short-lived in-memory results for printing (section 10). |
| `DhdrEmrMedicationLoader` | The patient's EMR prescriptions for the comparative views. |
| `DhdrConsentOverrideService` | The consent workflow end to end (section 6). |
| `DhdrConsentOverridePersister`, `DhdrConsentOverrideLoader`, `DhdrViewletAttemptPersister`, `DhdrConsentReportLoader` | Record decisions, viewlet attempts and outcomes; read one override for the routes that continue it; load the report. |
| `PcoiViewletLaunchResolver` | Builds and validates the viewlet launch address from the toolbar. |
| `PcoiViewletMessageParser` | Classifies the codes the viewlet reported. |
| `DhdrHistoryPdfComposer` | Builds the print PDF. |

**Support (static, no Spring):** `DhdrFhirSystems`, `DhdrMessages`, `DhdrDisplayDates`,
`DhdrGenders`, `DhdrRegulatoryBodies`, `DhdrLogRedaction`.

**Configuration (static):** `DhdrPrivileges` in `config/`, holding `ADMIN_CONFIG`
(`_admin.dhdr.config`) and `ADMIN_AUDIT` (`_admin.dhdr.audit`), as `OneIdPrivileges` does
for ONE ID. `DhdrPrivilegesUnitTest` checks that each is seeded and granted in the migration
(section 9).

**Persistence:** entities `DhdrConfig`, `DhdrTransactionLog`, `DhdrConsentOverride`,
`DhdrViewletAttempt` with one DAO each; in `integration.cms`, `CmsContextSession`,
`CmsContextLog` and their DAOs.

**Views and scripts:** six JSPs (the five pages above and the fragment);
`share/javascript/dhdr/dhdr-history.js`, `dhdr-views.js`, `dhdr-consent-override.js`,
`dhdr-reconnect.js` (the waiting search and the connect, section 6.5; loaded by the DHDR
page and by `resume.jsp`), `dhdr-rx-links.js`; `share/css/dhdr.css`.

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
  version is not supported). Only an Ontario card is used: the patient's health card type is
  `ON` and the number is ten digits. Any other card counts as "no Ontario health card number"
  and nothing is sent. Date of birth is always sent: the current statement requires it with a
  health card number and the other two mark it mandatory. Gender is sent only when the EMR
  value is male or female.
- **Days back** sends `ge{today − N}`. **Date range** sends `ge{from}` and `le{to}`. **All
  available events** sends `ge{configured early date}`, because the current statement says the
  service otherwise defaults to 120 days (the older two are silent, and an explicit date is
  harmless there); the page still shows "All available events" as the period. The early date
  defaults to 1900-01-01, before any record the repository can hold, so no event is left out
  by it. If Ontario Health's service refuses so early a date, the refusal is shown to the user
  as an error and the administrator moves the date; nothing is cut off silently.
- **Limits on the period.** Days back is a whole number from 1 to 36,500. A range's first
  day is no later than its last, neither is before 1900-01-01, and the last is no later
  than tomorrow; tomorrow is allowed so that a browser whose clock runs a little ahead of
  the server's around midnight is not refused. "Today" is the date in the server's time
  zone, which is the clinic's. A period outside these limits is answered 400 and is not
  logged, because no search was attempted.
- Every parameter value is percent-encoded when the query is built, so the `|` between an
  identifier's system and its value is sent as `%7C`. This is required, not a nicety: the
  gateway client refuses a request whose query holds a raw `|` before it sends anything
  (checked against the client). One composer builds every query, so no caller assembles one
  by hand.
- The request is `GET`, `Accept: application/fhir+json`, service code `DHDR`, clinical privilege
  `_rx` read with the patient number, a fresh `X-Request-Id` for every call, and the gateway
  profile's own read timeout (60 seconds by default), so the wait matches the gateway's
  (OAG02.03). The operation names recorded in the gateway audit are fixed words without
  digits (`dhdr-search`, `dhdr-search-page`): the client refuses a name holding four or more
  digits in a row, so the name of the query-shape setting is never used as one.
- Paging follows the Bundle's `next` link only when it has the same origin and base path. The
  link may be absolute, relative, or a query alone. It is taken apart and its query encoded
  again by the same composer, never passed on as received. A link longer than 4,096
  characters, with more than 64 parameters, or carrying user information or a fragment is
  not followed. Paging stops at the event limit or the overall deadline, and a result that
  stops while a `next` link remains, for any of these reasons, is always labelled partial.
- **Time limits.** One whole gateway call can take the client's wait for a free slot (up to
  the connect timeout), the connect timeout, the read timeout and two seconds more: 72
  seconds with the default timeouts and 87 with the largest the gateway settings accept,
  besides the time to write its log rows. Every request has a time budget of 240 seconds.
  Its first gateway call always runs; any later call starts only while the budget still
  covers one whole call, or two for the first attempt of a context event (section 6.2). A
  search also has a deadline of its own, which the settings page
  accepts from 30 to 180 seconds: another page is requested only while the time left before
  the deadline covers one whole call. A search therefore ends within its deadline, or
  within one call when the deadline is shorter than a call, and no request starts a gateway
  call it could not finish within 240 seconds. A search that follows `Patient-close` in the
  same request has its deadline or what is left of the budget, whichever is less. The
  packaged web server allows a request 300 seconds, so the user gets CARLOS's own answer
  and never the web server's timeout page while the application is still working. No DHDR
  or CMS call passes a timeout of its own; the gateway client reads a timeout of zero as
  "use the profile's", so a shortened wait could silently become a full one.

### 5.2 Flow

1. The user clicks **DHDR** in the link bar of the prescribing screen. `ViewDhdrHistory2Action`
   renders the page shell for that one patient.
2. The user clicks **Search** to post to `dhdr/search` with the selected period (defaulting to
   the default search period), or — straight after a ONE ID reconnect — the page auto-posts with the
   period this window kept (section 6.5). The user can change the period and search again; that
   never changes a default.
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
   drug events and pharmacy-service events separated, each event with its group key, filter
   values, the identity comparison, the EMR medication list, totals, the search period and
   any notices. The page forms the groups (section 5.3).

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
| Product name (not in OntarioMD's lists) | The brand name Ontario's profile makes mandatory: the `display` of the DIN coding, else of the PIN coding, else of the `hc-CCDD` coding or its older name `canadianclinicaldrugdataset`. It is an item of its own and stands in the name column only when there is no generic name; it is never offered as a generic name to filter by, and never groups. |
| Ingredients (not in OntarioMD's lists) | `Medication.ingredient.item`, each with its strength, for a compound |
| d Strength | Medication extension `ext-medication-strength-description`, or the older `ca-on-medications-ext-medication-strength` named in OntarioMD's mapping workbook; else `Medication.ingredient.strength`; else `Medication.amount`. The last two are ratios and are shown with their units, for example "500 mg / 5 mL". |
| e Dosage form | `Medication.form.text`; else `Medication.form.coding.display` |
| f Dose | `dosageInstruction.doseAndRate.dose[x]`, value with unit; a range with one end is worded "up to" or "at least". `maxDosePerPeriod`, with any comparator, follows it as the maximum. |
| g Frequency | `dosageInstruction.timing`, rendered as "N times per period". The pharmacy's own wording (`dosageInstruction.text`) is shown beside it, because in Ontario Health's example the two disagree; `additionalInstruction` follows that wording, unless the wording already says it. "As needed" is added when `asNeeded[x]` says so. |
| Route, patient instruction (not in OntarioMD's lists) | `dosageInstruction.route`; `dosageInstruction.patientInstruction`, when it says something else than the pharmacy's wording |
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
| Detail d Current Rx number | `MedicationDispense.identifier.value`. The profiles allow up to two identifiers and the published package names no slice to tell them apart, so the first is shown as the Rx number and a second, if present, beside it (section 3.3). |
| Detail e Prescriber ID | prescriber `Practitioner.identifier.value` |
| Detail f Regulatory body | prescriber `Practitioner.identifier.system`, shown as the college's name from a fixed table of the Ontario licence identifier systems (physician, nurse, pharmacist, midwife and the others Ontario Health publishes); an unknown system is shown as it is, so nothing is hidden when the table lacks an entry |
| Detail g Pharmacist | dispenser `Practitioner.name` |
| Detail h Pharmacy phone | pharmacy `Organization.telecom`, system `phone` |
| Mark (not in OntarioMD's lists) | `MedicationDispense.status`, and `Composition.status` of its document |

**Reversed events.** Ontario Health's guide gives the dispense two statuses: `completed` for one
that occurred and `entered-in-error` for one the pharmacy reversed. FHIR makes the status a
modifier, so it cannot be left out: a reversed dispense is not a drug the patient received. An
event is marked "Reversed (entered in error)" for `entered-in-error` on the dispense or on its
document, "Not completed" for any other FHIR status except `completed` and `unknown`, and "Status
not given" when DHDR sent none that says anything. The first two are listed and printed, struck
out, but are left out of every count, and a group is shown as its most recent event that counts.

**Pharmacy service events** (DHDR07.01 a to h): a and b as above; c service type is the
`code` of the `MedicationDispense.type` coding and d service description is that coding's
`display`, else `type.text`. When the dispense has no `type`, both come from the referenced
`Medication.code` in the same way (the PIN coding's `code` and `display`, then `code.text`).
e Rx number from `MedicationDispense.identifier.value`; f, g, h pharmacy name, pharmacist name
and pharmacy fax as above. Services group by the service type code, or by the description
when an event has no code (DHDR07.02).

The generic name and the prescriber are read for every event, whatever its category, so the
filters and the sort the specification requires on all four summary and comparative views
work on the service views too. A service event that carries no generic name is listed under
"(none)" in that filter and sorts by its service description.

**When strength and form are absent.** Ontario Health's published example carries neither
element; it carries a product description coding (`hc-CCDD`) whose text includes both. That text
is then shown whole in the strength column and is not parsed. Grouping (DHDR04.02) uses generic
name, strength and dosage form when an event has both; otherwise it uses generic name and the
DIN or PIN, which can never merge two strengths, at the cost of not merging the same drug from
two manufacturers. Each event carries its group key, and the page groups whatever events the
current filter leaves, so a group always shows the most recent event that is still listed and
counts.

**Drug or service.** An event is a pharmacy service when `MedicationDispense.category` has the
code `service`, whichever code-system address accompanies it. Every other event, including the
`device` and `product` categories and an absent category, is listed with the drug dispenses and
labelled with its category when that is not `drug`.

**DHDR patient identity** (DHDR03.02): the `Patient` resource of the most recent event's
document: given and family name, the health-card identifier, gender, birth date.

The comparison with the EMR values: names ignore letter case and surrounding spaces, and the
EMR first name must equal the DHDR given names joined by a space or the first of them; the
health card number is compared as ten digits without the version code; gender compares the
EMR's male or female with FHIR's, and any other pairing with a value on both sides is a
mismatch; the birth date must be the same day. A value missing on either side is shown as
missing and marked.

One search should describe one person, but nothing in a reply guarantees it, so **every event's**
Patient is compared with the EMR patient by the same rules; a value the EMR itself lacks is not
held against an event. An event that differs, or that came without a Patient, stays in the list
and in the count, and carries the DHDR name, health card number, gender and birth date with the
differing ones marked, on the page and on the printout. A group's row says how many of its events
are marked. A different health card number or birth date can mean another person, so it is worded
and coloured more strongly than a name spelling; a notice for each kind says how many there are.

**EMR medications** (DHDR05.02 a to j), from the patient's current and past prescriptions
(`Drug`), most recent first: a written date, else start date; b DIN (`regionalIdentifier`);
c brand name, else generic name, else custom name; d strength (`dosage` with `unit`); e dose
(`takeMin` to `takeMax`, with the dosage form as what is taken; with no numeric amount, the
imported dose text, else the written directions); f frequency (`freqCode`, with
PRN); g duration (`duration` with `durUnit`) and quantity (`quantity` with its dispensing unit,
`unitName`); h repeats; i refill duration (`refillDuration`, in days) and refill quantity
(`refillQuantity`, with the same dispensing unit); j the recorded outside
prescriber, else the provider's name. Archived prescriptions are included and labelled, because a comparison
against a dispensing history needs them; deleted ones are left out; a switch limits the list to
current prescriptions.
Where the views sort by "dispensed date", an EMR record sorts by the date in item a; where
they sort by generic name, it sorts by its generic name when it has one, else by the name
shown in item c.

**Counts** are computed from the parsed events that took place, not taken from the Bundle's
`total`; reversed and uncompleted events are counted apart, in a notice and on the printout. In FHIR
that field counts the resources the search matched, which here are documents; the one published
example cannot show the difference, so the plan does not depend on it.

### 5.4 Classifying the response

| What arrives | Classification |
|---|---|
| An OperationOutcome issue with code `suppressed`, or with detail code `CONSENT_EXISTS` | Consent block (section 6). The description is read from `details.text` and `diagnostics`; Ontario Health's two examples put it in different places. |
| An issue with detail code `CONSENT_TEMP_UNBLOCK` | Temporary unblock in effect: an information notice above the results |
| A successful response with no dispense events, no consent block, no issue of severity `error` or `fatal` and no unreadable record | No records |
| A successful response with no dispense events and an issue of severity `error` or `fatal` that is not a consent block | The service's own error: shown with its code, description and severity, and logged as a failure, never as "no records" |
| A successful response whose body cannot be read as a FHIR Bundle or OperationOutcome | A response CARLOS could not read: the user is told so, with the time and a support reference, and the row is logged as a failure |
| An entry that should have given an event and gave none: one with no resource, a document without a dispense, or another kind of record. Messages, and the supporting resources an older search includes, are not counted | An unreadable record. With no event at all, the response is one CARLOS could not read; otherwise a notice above the results says how many there were |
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
        S->>G: POST hub.url/createHubTopic (once per ONE ID grant)
        S->>G: POST hub.url  OH.userLogin (once per topic)
        S->>G: POST hub.url  Patient-open
        S->>G: POST hub.url  OH.consentTargetChange
        Note over S,G: wait for each acknowledgement, up to 3 attempts when none arrives
        S-->>P: viewlet launch address
        P->>V: open modal iframe
        Note over P,S: while a consent step is open the page asks every 15 s whether it is still the current one
        P->>S: POST dhdr/viewletAttempt (loaded or failed)
        V-->>P: window.postMessage (success, error or cancelled)
        P->>S: POST dhdr/viewletOutcome
        S->>G: POST hub.url  Patient-close
        Note over S,G: search again after every outcome the viewlet returns
        S->>G: DHDR search again (stored period)
        G-->>S: results + temporary unblock notice
        S-->>P: results
    end
```

### 6.2 Rules that matter for correctness

- The decision row is written before anything else happens, so Refuse and Cancel are always
  reported even if a later step fails. A reason is recorded for Continue and Refuse (DHDR09.04).
  The reason is optional: the requirement asks for it "to record additional information
  applicable", and an urgent override must not wait on typing. It is trimmed and may hold
  512 characters, the length of its column; the field on the page accepts no more, and
  `DhdrConsentDecisionValidator` answers a longer one 400 before anything is recorded.
  One blocked search has one decision: the database refuses a second row for the same
  search, so a double click or a re-sent request finds the first and continues it.
  A decision that is finished is never continued. Refuse and Cancel are finished when they
  are recorded, and a Continue is finished when its consent session is closed, however
  that came about. A request that names a finished decision is answered 409 and the page
  offers **Search again**. Starting over therefore always means a new search, which
  returns a new block and a new prompt; the earlier decision stays on the report as it
  ended (section 9 lists the values).
- The decision must reference a blocked search. The server checks that the referenced
  `dhdr_transaction_log` row belongs to this user and patient and recorded a consent block.
  A browser cannot fabricate an override for another patient. For Continue the search
  must also be no more than 15 minutes old, the time its result is held (section 10). The
  prompt can stay open for any length of time, so a Continue that comes later is answered
  409, nothing is recorded, and the page offers **Search again**. Refuse and Cancel are
  recorded whatever the age of the search, since nothing follows them.
- **A consent step is continued only by its owner.** `dhdr/consentContext`,
  `dhdr/viewletAttempt`, `dhdr/viewletOutcome` and `dhdr/consentSession` name a decision
  by its number, and the numbers are sequential. Each of them first requires the decision
  row's user to be the signed-in user and its patient to be the patient the request was
  authorised for. Otherwise the answer is 404, as for a number that does not exist, and
  nothing more is read, written or sent. The rules for a finished decision, another grant
  and a superseded session are applied only after that, so no request can close,
  supersede or add an attempt to another user's consent step.
- The viewlet opens only after CMS has acknowledged every context event (CM05.01). OntarioMD's
  DHDR10.03 note allows not waiting; the stricter connectivity rule is followed.
- **Retries.** An event that receives no acknowledgement is sent again automatically, up to
  three attempts in total, with a new `X-Request-Id` each time and the same event `id` so CMS
  can recognise the repeat. The event `id` is the first attempt's `X-Request-Id`, as the
  developer guide advises. No acknowledgement means a timeout, a transport failure, or any
  HTTP 5xx. The gateway reports a back end that did not answer within 60 seconds as HTTP
  500, and CARLOS itself waits 60 seconds by default, so which of the two a silent CMS
  produces is a matter of milliseconds. CMS also publishes a 500 of its own (section 3.2),
  and the status alone does not tell the two apart, so every 5xx is sent again: an event
  is safe to repeat. What differs is the report after the last attempt. A 5xx whose body
  is a CMS error, with a code and a reason, is the service's answer: the page says the
  provincial context service reported an error and shows the code and reason. A 5xx with
  no such body is reported as no answer. A 4xx is an answer, not silence: it is shown and
  not retried automatically. After any of these the user can retry with one click
  (`dhdr/consentContext`); the decision is not recorded twice.
- **Time limits.** Each attempt waits for the gateway timeout period, which is the gateway
  profile's read timeout. OntarioMD's specification says the gateway defines every CMS
  timeout and that the EMR waits that period for CMS as for any other service (OAG03.02), so
  there is no CMS wait setting. A silent CMS is therefore slow to report: about a minute for
  each attempt, during which the page shows that it is waiting and for how long. The
  request's time budget keeps it finite (section 5.1). After the request's first call, the
  next event starts only while the 240 seconds still cover two whole gateway calls, and a
  repeat only while they cover one, so the budget never stops an event that was sent and not
  acknowledged from being tried again at least once (CM05.01). For an event that is silent
  from the start of a request, all three attempts fit with the default timeouts, and two
  with the largest the gateway settings accept. A call is also refused once the token has
  expired, by the foundation's own check; the minimum token life required to start (section
  6.5) is longer than one whole call, so the first event can always be repeated. The
  sequence stops at the first event that fails or cannot start; the user is told which and
  can retry.
- **One grant for the whole action.** The server reads the ONE ID grant once when a search or
  a consent step begins and binds every gateway call of that action to it (section 7). If the
  session's grant changes part-way, because a reconnect finished in another tab, the next
  call is refused, nothing more is sent, and the user is asked to start that step again. The
  launch context, the hub topic and the audit rows of one action therefore always belong to
  one grant and one organisation.
  A consent session likewise belongs to one grant for its whole life. The decision row
  records the grant when the consent step first begins (`grant_id`). A later request for
  that decision under another grant, which a reconnect or an organisation switch produces,
  does not continue it: the session is closed, its `Patient-close` recorded as not sent
  when a `Patient-open` had been attempted, the request is answered 409, and the page
  offers **Search again**. The new search runs under the new grant.
- Missing context data is reported by name and nothing is submitted (CM08.01).
- **One consent session at a time** per user (decision D13). A session is open from the
  first attempt to send its `Patient-open`, acknowledged or not, until its close is
  recorded. The decision row is the record of it: while the session is open the row
  carries the user in a column of its own, which a unique key allows on one row only, and
  the column is emptied when the close is recorded. The open session is therefore found by
  user, whatever ONE ID grant it ran under, and the database itself refuses a second one,
  so a reconnect, which creates a new grant, or a second browser cannot open a second one
  unnoticed, even when two requests arrive together. If one is already open when the user chooses Continue, the server refuses,
  says when the other was started, and offers to close it and continue here. Nothing else
  closes another window's session: a search never does. The offer names that session, and
  **Take over** sends its decision number back: a take-over closes only the session the user
  was shown. When another session is open by then, the answer offers that one instead.
- **Taking over**, in this order. First the other session is marked superseded, in one
  conditional update, so that of two requests taking over at once only one proceeds. The
  other is answered 409 when it meets the session just superseded, or is offered the
  session the first one opened, which it did not name; when it read before the first had
  opened its patient and found nothing open, the database's unique key refuses its open and
  it is offered the first's session the same way. Then its `Patient-close` is tried once, with no repeat, when
  that session's grant is the one this action is bound to; under any other grant the close
  cannot be sent and is recorded as not sent. Then the new sequence runs, whatever became
  of that close. A close that failed or went unanswered is recorded on the superseded
  session and named in the answer to the user, in the viewlet window when the new step goes
  on to it. Where the two sessions do not share a
  topic, the old topic is out of reach of the new session; the superseded window, which
  still holds it, sends that close itself (below). Where they do,
  the new `Patient-open` arrives at a topic that may still hold the other patient; what
  CMS does with it is not published (section 3.3, item 3), and the next rule says what
  CARLOS does if it is refused. The one attempt is the request's first call, so the time
  budget never refuses it. A retry of the new sequence finds the other session already
  superseded and does not send its close again.
- **A `Patient-open` refused while a patient is still open.** This can follow a take-over
  whose close failed, and any earlier session on the same topic whose close could not be
  delivered. The developer guide requires a `Patient-close` before a `Patient-open` when
  the user changes patient (section 10.2 of the guide). So when a `Patient-open` is
  answered with a 4xx, and the user's latest earlier session under the same grant has a
  close that was not sent or not acknowledged, CARLOS sends that `Patient-close` once
  more and then the `Patient-open` once more, while the time budget covers both calls. A
  close acknowledged this way is recorded on the earlier session. If the second
  `Patient-open` is refused too, or there is no such earlier session, the page shows the
  service's code and reason with two buttons: Try again, and Connect ONE ID. The second
  does not depend on CMS: a new grant has a new topic, which holds no patient.
- **A patient opened by eConsult or OLIS** on the same topic is no DHDR session, so none of
  the rules above finds it. `ContextManagementService` remembers the patient each topic
  holds, and the sequence closes one that another module opened before its own
  `Patient-open`. When that close gets no answer, no patient is opened and the page offers
  Try again.
- **The other window closes.** The page announces a take-over on a `BroadcastChannel`, as
  the logout broadcast does, so another window in the same browser closes its viewlet at
  once. A window in another browser cannot hear that. Every page with a consent step open,
  from Continue until its close is reported, therefore asks the server every 15 seconds
  whether its session is still the current one (`dhdr/consentSession`). Told that it has
  been superseded, it closes the viewlet, tells the user, and reports once to
  `dhdr/viewletOutcome` that it was superseded. That report has one purpose. A take-over
  from another browser runs under another ONE ID grant and cannot send this session's
  `Patient-close`; the superseded window may still hold the grant and the topic the
  session was opened on. The server sends the close, once, when three things hold: the
  superseded row's close is recorded as not sent; the row's grant is the one this request
  runs under and can still be used; and the row is the user's latest session opened
  under that grant, so the topic cannot meanwhile hold a later patient. It records the
  result on the superseded row. Otherwise it changes nothing. A take-over in the same
  browser sends the close itself, so its supersede write records the close as sent and not
  yet answered (`FAILED`) and the take-over then records the result; the superseded
  window, reporting meanwhile, therefore never sends a second close. A report that sends
  the close claims it first, in one conditional write that records it as on its way, so two
  of the window's reports that cross send it once; a claim that ends up sending nothing (no
  time left, the gateway busy or refusing the call) gives the close back as it was, and a
  report that lost its claim reads the row again and, when the claim has already been given
  back, sends the close itself; when the other claim is still on its way it says nothing of
  the close (the developer guide lists the window that leaves). The close of a same-browser
  take-over can still reach Ontario Health before a `Patient-open` the other window's
  request sent at the same moment; the developer guide lists that race under its known
  limits. Any ending the window
  reports is taken as that report, whatever it names: an ending decided before the window
  learned of the take-over can cross it, or be sent again after it. No search follows, and
  an ending's report is the only request a superseded decision still accepts: any other is
  answered 409. (A load record that arrives after the ending is still written before that
  409, as section 6.4 says.) The viewlet's codes in that report are kept on its attempt;
  recording them never stops the close, and no bookkeeping write that fails after a call
  changes the answer. A step taken over while its own context sequence ran (its
  `Patient-open` or consent targets on their way, whether they were then acknowledged,
  refused or left unanswered) is answered by the same rule by that
  request, which holds the grant and the patient its open was just sent with, so no consent
  targets follow and the close is sent once, within that request's own time budget. When it
  could not be sent (no room left in the budget, the gateway busy or refusing the call), the
  answer says only that the step was taken over, and the
  page's report sends the close under a fresh budget. The same holds when one of the
  sequence's own writes finds the step taken over; one that finds the step ended another way
  is answered as finished. A window that cannot reach CARLOS stays as it is until
  it can. A page that learns of the take-over from any answer reports it the same way,
  whether from the session check, a load record or a context request; one learned while a
  request is on its way is reported once that request is answered, unless that answer is
  itself the report (`OUTCOME_RECORDED`), which the page then shows. When the session check
  meets a sign-in page, the window showing the step says the CARLOS session has ended and
  keeps the buttons that can still end the step.
- **A session left open.** The page reports the close whenever it can: after the viewlet's
  message; when the user closes the viewlet; after three loads that fail in a row; when a context
  sequence stops part-way and the user chooses Cancel, or starts another search, instead
  of trying again; and when the window is closed or leaves the page at any moment once
  Continue is answered, whether or not the viewlet has opened. For the last, a `pagehide`
  handler sends the report as a `keepalive` request, which the browser delivers after the
  page has gone. Each report sends `Patient-close` if the session's `Patient-open` was
  sent, acknowledged or not. A step has one ending, the first decided, and only that one is
  reported. A report that goes unanswered, or fails on the server, is offered again with
  **Try again**, and is sent again by itself when the user starts another search; the prompt
  that search brings waits for its answer, so a step is never left behind by the next; a
  prompt still waiting when a newer search starts is dropped, since that search brings its
  own. A
  decision or context request still on its way, either of which can send `Patient-open`, is
  not overtaken by the page: a search or an organisation switch meanwhile is held as the step's
  ending and reported once that answer comes, a prompt that comes meanwhile waits, and no
  session check is sent until then. (A request whose answer was lost may still be running
  on the server when the user ends the step; the developer guide lists that race under its
  known limits.) A decision or context request answered 409 while the step is still open,
  because another request changed the step first (one still running, or a take-over that
  lost to another), ends the step and reports it, and the window says why, unless the report
  finds the step taken over, which is then what it says. What a take-over did with the other
  session's close is said in the window the user sees next: the viewlet window, which keeps
  it through a blocked load or a **Reload** and leaves it to be said again with the step's
  ending, or the page, with the answer to a report that replaced the take-over's answer (a
  take-over answered 409 included). An organisation switch held while a lost Continue is
  sent again, whose answer is lost too, leaves the prompt as it was, as a switch before
  Continue would. When the answer shows that nothing can be open, the
  step simply ends. A Continue whose answer was lost is found by the user's next choice for
  the same block, which is answered 409 with that Continue; the page then reports the step's
  ending. A report CARLOS could not read ends the step on the page instead, since it would be read
  the same way again, and so does a context request CARLOS could not read. What cannot be
  reported, after a crash, a lost connection, a logout, or a window that leaves before its
  Continue is answered, stays recorded as open, and the user meets it as the offer above at
  the next override.
  One case needs no offer: a session opened more than eight hours ago is recorded as
  lapsed, with its close not sent, because Ontario Health has cleared that context by then
  (developer guide, section 13.1). The lapse is written when the user next starts a
  consent step. Until then the consent report shows such a row as lapsed from its opening
  time, so the report is right even if the user never comes back. Nothing here depends on
  the ONE ID grant still existing: grants are deleted a day after they expire, and the
  decision row is never deleted.
- **An organisation switch in another window.** The developer guide requires an open viewlet
  to be closed and relaunched when the user switches organisation. The authority picker
  therefore announces each submission on a `BroadcastChannel`. A DHDR page with a viewlet
  open closes it, reports the close, and tells the user to search again once the switch
  is done; that search, and any consent step it leads to, run under the new organisation,
  which is the relaunch the guide asks for. When the switch starts from a connected session the report
  normally arrives while the earlier grant is still the one in use, so its `Patient-close`
  can be sent; otherwise the close is recorded as not sent. A window in another browser
  belongs to another CARLOS session, whose grant a switch here does not touch.
- The viewlet's result is reported by the browser, because that is how the viewlet framework
  works. The server treats it as a hint. Whatever the viewlet returned (a success, errors,
  a cancel, or nothing at all), the server searches again and that search decides what the
  user sees: the results, or, if access is still blocked, the consent message and prompt
  as after any blocked search, with the viewlet's own outcome shown above them. DHDR11.02
  requires the re-submission wherever a response came back, and the note to DHDR11.01 says
  to assume success where none did. The search is not repeated in four cases: the window
  has gone, so no page is left to show it; the viewlet never loaded (section 6.4), so no
  override can have been made; an organisation switch closed the viewlet, because the
  user must search again under the new organisation; and the step was taken over from
  another window, where it continues. In each case the decision is
  finished, so the page that remains offers **Search again** and no prompt.
- `Patient-close` is sent for every consent session whose `Patient-open` was sent, whatever
  the outcome and whether or not the viewlet was opened (CM06.03), unless eConsult or OLIS has
  since opened another patient on the topic, whom it would clear. The guide requires it to
  carry the Patient resource of the chart being closed, so it is rebuilt from the patient
  number on the decision row; this also covers a take-over and a close that
  happens later. It can only be sent on one of the user's own requests, and only under the
  grant the session was opened with, because the gateway needs that grant's live token. It
  is tried again on silence like any other event, but only while the time budget still
  covers two gateway calls, so the search that follows always has its turn; a close that
  fails is recorded, the user is told, and the search still runs. The close cannot be sent
  at all in three cases: that grant's token has expired, which is what happens when the
  user stays in the viewlet longer than the token lasts (section 6.5); the grant has been
  replaced in the CARLOS session that opened the consent session, by a reconnect or an
  organisation switch; or no page reports, which includes a superseded window in another
  browser that cannot reach CARLOS. The context then stays at
  Ontario Health until it is cleared there (the developer guide says after 8 hours, when
  the ONE ID session expires), and CARLOS records the close as not sent, with the reason.
  This is the limit behind "where possible" in CM06.03.

### 6.3 What the viewlet reports

`PcoiViewletMessageParser` reads the message's `successes` and `errors` lists and its `utility`
object. Each entry's `code` is itself a list, so one message can carry several codes. One
message can also carry successes and errors together: the developer guide says some
downstream calls can fail while others succeed, and its sample message holds a DHDR success,
two errors and the cancel code at once. The rows below are therefore read in order, and the
first that applies decides.

| Reported | Meaning | What CARLOS does |
|---|---|---|
| `PCOI_CONSENT_SUCCESS_02` or `201`, whatever else the message carries | The override reached DHDR | Close, `Patient-close`, re-query. Any errors in the same message are shown as well, with their codes and reasons (VF04.01); a cancel code beside a success is recorded and changes nothing. |
| `PCOI_CONSENT_SUCCESS_01` and no other success | Consent recorded; DHDR not confirmed | Same; the re-query decides |
| Error codes and no success | The override failed | Tell the user, with the codes and reasons (VF04.01); close; `Patient-close`; re-query. A block that still stands is shown again with its prompt, so the user can start again. |
| `PCOI_CONSENT_CANCELLED` and nothing else | The user cancelled in the viewlet | Close, `Patient-close`, show that it was cancelled; re-query, which shows the block again with its prompt |
| The frame closes with no message | Unknown | Close, `Patient-close`, re-query. OntarioMD says assume success; Ontario Health says treat as cancelled. Both end in a reload, so the outcome is logged as "no result reported" and the re-query decides. |
| The window closes or leaves the page with a consent step open | Unknown | The page reports it as it goes (section 6.2); `Patient-close`; no new search, because no page is left to show one |
| The session was superseded from another window, or an organisation switch began | Not an outcome of the override | The viewlet is closed and the user is told why (section 6.2); no new search. A superseded window sends its own `Patient-close` when the take-over could not. |

Messages are accepted only when both the origin and the source window match the iframe.

The page shows the viewlet's reasons straight from the message. What it posts to
`dhdr/viewletOutcome` is how the session ended (a message, the frame closed with none, the
window leaving, a cancel before the viewlet opened, an organisation switch, a take-over
from another window, or failed loads)
and the return codes, kept apart as successes, errors and utility codes. The server applies
the table above; the page does not decide. Each code is checked on the page and again on the
server against one pattern (capital letters, digits and underscores, 64 characters at most),
and anything else is dropped and counted. The viewlet's free text is never sent to CARLOS, so
the request firewall is never given text CARLOS did not write on that route, and none is
stored.

### 6.4 Loading the viewlet, and time limits while it is open (VF04.02, VF05.01, VF06.01)

- The page waits for the frame's `load` event for the gateway timeout period. Each launch is one
  attempt. The first three are recorded in `dhdr_viewlet_attempt` with the time, the viewlet
  address (origin and path only), the user, the status and any return codes; a **Reload**
  after them is not.
- If the frame has not loaded in that time, or the browser reports that the page's own
  enforced frame policy blocked it (section 10), the page reloads it: three attempts in
  total. A blocked origin is recorded with the attempt, in a column of its own (the
  origin only, never a path or a query string), so an administrator can see which origin
  to allow. A report raised under a report-only
  policy, which the packaged web server sends with every page, is not a block and is
  ignored.
- If three loads in a row fail, the user is told the viewlet could not be opened, the
  operation is cancelled, and `Patient-close` is sent. A load that works starts the count
  again, so a **Reload** of a viewlet that has loaded has three loads of its own. The decision is then finished (section 6.2): to
  try again the user searches again. The page reports that ending at once, so the third
  load's record can reach the server after it. It is still written, as one of the three
  attempts, when the decision ended because the viewlet did not load and that load is not
  already recorded; a block that arrives after any other ending is recorded on the attempt
  that loaded. The request is still answered 409, since the decision has finished.
- Once the frame has loaded, CARLOS does not time the viewlet and waits for its result
  (VF04.02). A cross-origin frame cannot be inspected, so "Reload" and "Close" stay
  available to the user throughout. If the viewlet later navigates to an origin the page
  does not allow, the browser reports that block too; it is recorded and shown, and the
  user chooses between the two buttons.
- **CARLOS's inactivity sign-out still applies.** The user's CARLOS session is ended after
  a time without activity, and work inside the viewlet is not activity CARLOS can see: the
  frame belongs to another origin and sends CARLOS nothing, and the page's own polls are
  marked so that they do not count (section 4.3). Two limits apply to every session: the
  general one (`INACTIVITY_LIMIT_MINS`, 60 minutes by default) and the container's session
  timeout behind it. A session opened with ONE ID has a third, the ONE ID profile's idle
  limit, 15 minutes by default. When one passes, the next poll finds the session ended.
  A session opened with ONE ID also has an end that no activity moves. The foundation
  ends it when its sign-in grant reaches its absolute limit or the end of the ONE ID
  session as the foundation reckons it: the earliest of the ID token's expiry, the
  sign-in plus the token response's `expires_in`, and the sign-in plus the profile's
  maximum grant lifetime. `expires_in` is ten minutes in Ontario Health's specification,
  so that end comes about ten minutes after sign-in. The foundation did this before this
  change, and this change leaves it alone (section 7).
  The logout handling then closes the DHDR window and the viewlet with it, `Patient-close`
  is not sent, and the consent session stays recorded as open until the user's next
  override or the eight-hour lapse (section 6.2).
- So that this is not a surprise, the viewlet window shows from the start when the user
  will be signed out for inactivity, with a **Stay signed in** button, and the notice
  becomes a warning two minutes before that time. The server gives the page the shortest
  limit that applies to the session; the page counts from its own last request that was
  the user's, so activity in another CARLOS window can only make the real time later than
  the one shown. The button sends `dhdr/consentSession` without the polling marker, which
  every timer counts, and the count starts again. Nothing extends the session by itself:
  an open viewlet with nobody at the screen must not keep a session alive. For a session
  opened with ONE ID the server also gives the fixed end described above. When that comes
  first the window shows it as the time the session ends, with no button, because **Stay
  signed in** cannot move it.

### 6.5 Access-token lifetime

The foundation holds a nominal 10-minute access token, requests no refresh token, and refuses
gateway calls once the token has expired. A reconnect creates a new grant.

- A search with no usable grant returns "connect ONE ID" and sends nothing. The page then
  either makes the connect itself or shows a **Connect ONE ID** button; the rule on
  connecting without being asked, below, says which.
- **The connect.** A form posted to the existing `oneId/connect` route in the same window.
  Its `returnDestination` field names a new return destination, `DHDR_RESUME`. That is the
  field `OneIdConnect2Action` reads; a destination it does not know, or a field under any
  other name, falls back to the ONE ID account page without an error, so the browser check
  asserts that a reconnect ends on `dhdr/resume`. (The account page's own form sent a
  field called `returnTo`, which nothing read; this change removes it.) The form names no
  organisation. When the session already holds an active ONE ID grant with an
  organisation, `OneIdConnect2Action` names that one itself (section 7), so the new token
  is for the organisation the user already had and nobody is asked again. The foundation
  completes a connect that names an organisation only if the returned token names it.
- **The waiting search belongs to the window.** A user can have DHDR open for two patients
  in two windows, and both share one CARLOS session, so the search that waits for a
  reconnect is not kept on the server. Whenever a connect leaves a DHDR page, the page
  first writes a note into the browser's `sessionStorage`: its own patient number, the
  period on screen and the time. That holds for the connect the page makes itself, for
  the button after a search, and for the buttons a consent step shows (below, and section
  6.2). `sessionStorage` belongs to one window and survives the trip to ONE ID and back.
  The note holds no name, health card number, result or token. `dhdr/resume` reads it:
  when it is no more than 15 minutes old, the window goes back to the DHDR page of its
  own patient, where the usual access check runs, and the page searches the kept period
  and removes the note. With no note, or an older one, the window says ONE ID is
  connected and asks the user to reopen DHDR from the chart. A DHDR page uses a note only
  when it names the page's own patient, and removes whatever note it finds; a patient
  number that is not a whole number is ignored. A window can therefore only come back to
  the patient it left with.
- **Connecting without being asked (SSO01.01).** With the answer "connect ONE ID" the
  server says whether the session already holds an active ONE ID grant with an
  organisation. That is so for a session opened with ONE ID, and for a password session
  that connected earlier and whose token has run out: in both the user has already
  authenticated with ONE ID. The page then sends the connect itself, at once, and shows
  "Connecting to ONE ID" where the button would be. While ONE ID still has the user's
  session the trip shows the user nothing, and the search runs on return. This happens
  once. The window keeps a mark of the attempt in `sessionStorage`, apart from the note,
  and if the search after the return again answers "connect ONE ID", the page shows the
  button and the reason and does not go round again. Any other answer to a search removes
  the mark, and a mark older than 15 minutes is ignored. A session that holds no such
  grant is shown the button, because a user who has not authenticated with ONE ID must be
  prompted before being sent there (SSO01.04). The buttons of a consent step are never
  pressed for the user, because there the page is waiting on the user's own decision.
- **The first connect of a session.** A session opened with a password holds no ONE ID
  grant, and one opened with ONE ID holds no gateway token: a sign-in cannot name an
  organisation, and CARLOS never asks for the gateway's token without naming one (section
  7). Either way the first DHDR search answers "connect ONE ID". A session opened with ONE
  ID already has its organisation, so its connect names it and is one trip to ONE ID,
  where the user is already signed in, and the page makes that trip without being asked.
  In a password session the user presses the button. There, a user with one organisation
  makes one trip. A user with several makes two: the first signs the user in, CARLOS's own
  picker then asks which organisation (SSO03.03), and the second trip names the choice and
  normally shows the user nothing. A user with no organisation in CARLOS is refused before
  anything is sent to ONE ID (SSO03.04); the ONE ID status page says that no organisation
  is assigned and to contact the clinic administrator.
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
- A grant whose token did not name the grant's organisation is refused by the gateway with
  a reason of its own (section 7). The page treats it as any other "connect ONE ID"
  answer; the reconnect then asks for that organisation by name.
- **How long a connection can still be used.** The gateway refuses a grant at the earliest
  of four limits: the access token's expiry, the grant's idle limit, its absolute limit
  and the end of the ONE ID session. The launch context therefore carries that earliest
  time (`usableUntil`, section 7), and DHDR uses it wherever it speaks of time left. The
  token's expiry is normally the earliest, but a step-up grant's idle limit is fixed when
  the grant is created (the ONE ID profile's idle limit, 15 minutes by default), so with
  that setting under ten minutes the grant ends before its token does.
- Before starting the consent sequence the server requires a minimum of remaining usable
  time (the setting "minimum token life": 90 to 480 seconds, 300 by default). Below that it
  asks the user to reconnect first. The lower limit is longer than one whole gateway call (section 5.1).
- **The viewlet can outlast the token.** The token lasts ten minutes from the moment ONE ID
  issues it, and the viewlet asks for a consent form that may be printed and signed. An
  override that starts at the default minimum has five minutes in the viewlet, less the
  time the context events took; one that starts straight after a reconnect has nearly
  ten. When the user is still in the viewlet as the token expires nothing is interrupted
  (VF04.02), but two things follow. The session's `Patient-close` can no longer be sent
  and is recorded as not sent, so that patient stays in the user's context at Ontario
  Health until it is cleared there. And the search that follows answers "connect ONE ID":
  after the reconnect it runs under the new grant, and because the reconnect asks for the
  same organisation, and the temporary unblock belongs to the organisation at DHDR, it
  shows the results. So that neither is a surprise, the viewlet window shows the time left
  on the ONE ID connection, counted to `usableUntil`, and, once it has run out, says that
  seeing the results will need a reconnect. This is a second count beside the inactivity
  one (section 6.4), and **Stay signed in** does not move it: nothing renews a token. How
  often a real override takes longer than the token is not known
  (section 3.3). It is the main cost of having no token renewal (decision D11), and an
  administrator who meets it often can raise the minimum to 480 seconds.
- A new grant has no hub topic; the next override creates one.

---

## 7. ONE ID foundation extension

Every change but two adds to the foundation. The exceptions are which grant the gateway uses
and how a grant's organisation is chosen; each corrects a defect. Everything in the table is
built and tested except the one row marked "with the DHDR pages", which is built with the
page that uses it.

| Change | Detail |
|---|---|
| Gateway grant choice | `OneIdGrantEnforcementService.verifyActiveGrantForGateway` looks only at the Direct ONE ID Login grant when the session has one. Once that grant's token expires, a reconnect stores a new step-up grant that is never used, so the gateway stays closed until the user signs out. The change: the session's step-up grant is used whenever the session holds one, and the direct grant only when it holds none, which is the order `OneIdStepUpService` already uses. The choice depends on what the session holds, never on which grant happens to pass. A session can hold two live grants for different organisations (a direct sign-in followed by a step-up or an organisation switch), so "try one, then the other" would let a call go out under the organisation the user had switched away from as soon as the newer grant expired or was rejected. If the chosen grant fails any existing check, the answer is "connect ONE ID". That includes a step-up grant still waiting at the authority picker, whose handle the foundation puts in the session before the picker is shown: gateway calls are refused with a reason of their own and a link back to the picker, and the direct grant is not used in its place, because the user may already have left its organisation. Finishing the picker, or starting a new reconnect, ends that state. The gateway client gains one check as well: the grant it verifies again under its dispatch lock must be the grant it verified first, or the call is refused. Today it would send the second grant's token and record the first in the audit row. That second look applies the same rules as the first and gives the same reasons: a grant that has meanwhile gone back to the picker, or whose organisation is unconfirmed, is refused with its own reason, and only the second asks the user to connect again. No check is loosened. |
| The same order outside the gateway | Three other places choose the direct grant first: the ONE ID account page (`OneIdAccount2Action`), disconnect (`OneIdLogoutService.disconnect`) and logout (`Logout2Action`, which hands one grant to `OneIdLogoutService`). Left as they are, a user who signed in with ONE ID and reconnected once would see the first grant's organisation on the account page while the gateway used the second's, and logout or disconnect would end only the first grant. The grant in use would stay active, with its sealed token and launch context, until the expiry sweep. The change: the account page shows the grant the gateway would use, and only while that grant can still be used (a step-up grant past any of its limits is not shown as a connection; a session opened with ONE ID then shows its own grant). Logout and disconnect end every grant the session holds, each in the way one grant is ended today (status, sealed token cleared, tokens queued for revocation, handle refused from then on). At logout the grant in use, which is the step-up grant when the session holds one, supplies the ID token for ONE ID's end-session request (SSO04.01); the other grant is ended in the store first. Each grant gets the one bounded revocation attempt a logout makes today, three seconds at most, so a logout that holds two grants can take three seconds longer than before. |
| The organisation: CARLOS chooses, the token confirms | OntarioMD makes the choice of organisation the EMR's own (SSO03.01, SSO03.03): where a user has several, CARLOS must ask, from the organisations CARLOS holds for that user, and Ontario Health's picker "is not an acceptable implementation". ONE ID shows its picker to a request that asks for a health service and names no organisation. The foundation sent exactly that request with the gateway on, and its own picker could afterwards bind a different organisation to the grant than the token named, so the gateway would act under one organisation while CARLOS recorded another. With the gateway on: (1) **No request for the gateway's token leaves without naming an organisation.** A connect settles the organisation before the user leaves for ONE ID: the one the form names, which must be one of the user's, or else the user's only one. A user with none, or naming one that is not theirs, is refused before ONE ID is contacted (SSO03.04). A user with several who named none is sent to ONE ID for identity only (no gateway scopes and no `_profile`), is asked by CARLOS's picker on return, and is then sent a second time, naming the choice. Under `FEDERATION_ENTITLEMENT` the list of organisations arrives with the tokens, so every connect that names none takes the two trips. The grant of the first trip settles the organisation only: its access token is not kept and is queued for revocation at once. (2) **A sign-in with ONE ID never asks for the gateway's token**, because the user is not known until ONE ID has answered. CARLOS settles the session's organisation as it does with the gateway off (the only one, or the picker), whatever the tokens say, and the session holds no gateway token until its first connect, which names that organisation. A connect form need not carry it: when the form names none, `OneIdConnect2Action` names the organisation of the grant the session already holds (`findSessionGrantOrganisation`, which answers only with the gateway on), so a user with several organisations who reconnects is not sent back to the picker and stays under the organisation in use. (3) **The token confirms.** A grant that keeps a gateway token is created only if its tokens name an organisation the user holds, and a request that named one is completed only if the token names the same one. The access token's `uao` claim is read first, because the specification makes it mandatory and the access token is what the gateway receives; the ID token's optional claim is the fallback; Ontario Health's "Not Authorized" placeholder counts as none; a claim that is present and unreadable (a list, or empty text) counts as none without the fallback; two different names are refused. The grant records the token's organisation in a new column, `token_uao_upi`. (4) **The gateway refuses** a grant whose selected organisation is not the recorded one, after every other check, with the reason `ONEID_ORGANISATION_UNCONFIRMED` and a signal to connect again. (5) The picker refuses a choice that differs from a recorded token organisation, and an organisation switch is checked against the same rule. The picker's list of choices comes from one method, `OneIdUaoService.eligibleOptions`, which the account page uses too. (6) A profile that registers the broker as the selection source cannot enable the gateway; the validator says why. With the gateway off nothing changes, and the grant records no token organisation. The two published notations of an organisation (the bare identifier, and the identifier after its OID and a colon) are compared as one, and the request carries the notation the administrator entered. Section 3.3, item 12, lists what this leaves open. |
| Return to DHDR | `OneIdReturnDestination` gains `DHDR_RESUME` (`/dhdr/resume`). The list stays closed, so the return address is still never taken from the request. |
| Return after the authority picker | With the gateway off, a user with more than one authority is sent to the picker, and `OneIdUaoSelect2Action` then always redirects to the ONE ID account page. The change: when the callback sends the user to the picker it keeps the attempt's destination name in the session, together with the pending grant's handle hash and a 15-minute expiry. The picker's last redirect uses it only for that grant and within that time, and otherwise goes to the account page. Every outcome of a picker submission removes it, including those that go elsewhere (an error, or a fresh sign-in for an organisation switch), and an exception on the way removes it in a `finally` block. Showing the picker does not remove it, since the user has yet to choose. A later, unrelated use of the picker cannot be sent to DHDR by an abandoned reconnect: by then the kept destination names another grant, or has expired. |
| Capture launch parameters | `OneIdTokenExchangeClient` reads `toolbar` and `authzid` from the token response; `OneIdTokenValidator` keeps the validated ID token's `rid` values. A new static `OneIdToolbarParser` reads both published toolbar layouts and bounds what it keeps (64 entries, 2,048 characters a value, 32 `rid` values); an entry it cannot use is dropped, and nothing in these values can fail a sign-in. They travel in a new record `OneIdLaunchParameters` whose `toString` is redacted. `TokenExchangeResult` gains one component and `OneIdVerifiedTokens` three (the launch parameters, the access token's organisation, and whether that claim was present but unreadable), with compatibility constructors; `OneIdVerifiedTokens` has none today and seven call sites. |
| Store them | New nullable column `oneid_browser_grant.encrypted_launch_context`, sealed with the existing `{ONEID1}` cipher and bound to the grant. Written by a new static `OneIdSealedLaunchContext` at the two places a grant is created, only when the gateway is enabled and only beside an access token; a value too large for the column is not stored, with a warning. Cleared wherever the access token is cleared: the entity setter (a plain assignment today, called with null at eleven places) also clears it, and the seven bulk update statements in the grant DAO are extended. |
| Read them | New `OneIdLaunchContextResolver`: for a verified live grant, returns a `OneIdLaunchContext` holding the grant's id, its organisation and organisation name, the toolbar values, `authzid`, the `rid` values, the token's expiry and `usableUntil`: the earliest of the token's expiry and the grant's idle, absolute and ONE ID session limits, which is when the gateway stops accepting the grant (section 6.5). A stored value that cannot be opened gives no context and one error line, never a partial one. Toolbar lookup is by configured key, case-insensitive, because OntarioMD writes `PCOI_url` and the developer guide writes `pcoi_url`. Declared in `applicationContextOneId.xml` with explicit references. |
| Send `_profile` | New registration-profile field `approvedResourceProfiles`. `OneIdAuthorizationFlowService` adds `_profile` under the same condition as the gateway scopes. DHDR needs one value. The specification shows only a single value in the request, so if several are ever configured the separator (a space, as for scopes) must be confirmed first. `aud` is not sent; the specification makes the gateway the default. |
| Access token audience | `OneIdTokenValidator` took one yes-or-no for the gateway: with it, the access token's `aud` had to name the registered gateway origin; without it, a token naming that origin was refused. Under the organisation rule a deployment with the gateway on also makes requests for identity only (a sign-in, and the first of two trips), and ONE ID may name the gateway on those tokens too, because the gateway is its default audience. The rule now follows what the request asked for (`GatewayAudience`): **required** when the request asked for the gateway's token, **permitted** when the request asked for identity only, with the gateway on or off. (A first version refused such a token while the gateway was off, which locked out a clinic that uses only ONE ID sign-in.) Every other audience check is unchanged. |
| Settings screen | `admin/oneId/settings` cannot switch the gateway on today: enabling it requires the gateway mTLS key alias, and the page has no field for it. The action already reads `gatewayMtlsKeyAlias`, `gatewayMtlsKeystorePassword`, `gatewayBaseOrigin` and `registeredGatewayScopes`; the page sends none of them. This change adds those four fields, plus resource profiles and subscribed gateway products with their four-part versions. The validator checks each. The action leaves a field unchanged when it is submitted blank; the resource-profile field is the one exception, where a submitted empty value clears it, because the step for going back a release (below) depends on being able to clear it. The identity fields the page also omits are filled from the chosen environment and are left alone. |
| Gateway request options | `targetOrigin(String)`: send to this origin instead of the profile's, accepted only if it is in the server-owned `oneid.gateway.allowedOrigins`; the audit row records the origin used. `retainErrorBody(boolean)`: keep the body of a response that is not 200, 201 or 204, at both places it is discarded today (the client and `OneAccessGatewayResponse`); the body is still withheld when the call's audit row could not be completed, so nothing received is handed on unaudited. `maxResponseBytesOverride(Integer)`: this call's response limit in place of the configured one (1 MiB by default), whether higher or lower, never past the existing 4 MiB ceiling. A reply over the limit in force used to be reported as a transport failure like any other; it now carries the reason `RESPONSE_TOO_LARGE`, with the body discarded as before, so a caller can tell the user to ask for less instead of to try again. `requireGrantId(Long)`: send only under this grant; when the session's grant is a different one the call is refused before dispatch with `GATEWAY_GRANT_CHANGED`, and when the grant changes between the first check and the dispatch lock, with `GRANT_CHANGED_BEFORE_DISPATCH`; nothing is sent in either case. DHDR and CMS read the grant once at the start of a user action and bind every call of that action to it. |
| Viewlet allowlist | `OneIdDeploymentTrustRoots` reads `oneid.viewlet.allowedOrigins`. Its one public constructor has six call sites; a compatibility constructor keeps them compiling. A list with an entry that is not a plain `https` origin allows no viewlet origin at all and logs one error naming the property, never the value. It does not stop the application: the trust roots are read at start-up by parts that have nothing to do with viewlets. |
| Account page | With the gateway on, the ONE ID account page is where a user sees and changes the organisation in use (SSO03.02, SSO03.05). It now shows the organisation's friendly name beside its identifier; a "Switch organization" link to CARLOS's picker, only for a user with more than one organisation; a notice with a link to the picker while a connection is waiting for that choice; and Connect ONE ID for a session that holds no gateway token it can use: one opened with ONE ID that has not connected yet, and one whose connection's token has expired. The switch link is not shown while a connection is waiting at the picker, where the notice already leads. The picker follows the same order as the page: a session opened with ONE ID whose later connection has ended, or was abandoned at the picker and is past its limits, is served from the sign-in's own grant (`OneIdStepUpService.verifyPrimaryGrant`, the checks a grant passes anywhere else) instead of being refused, so the link the page shows always works. |
| Status messages | `oneId/status` gave its generic message for three refusals the organisation rules produce. A token that did not confirm the organisation asked for (`UAO_SWITCH_MISMATCH`, `UAO_TOKEN_CLAIMS_DISAGREE`) now says so and asks the user to try again; `UAO_OUTSIDE_FEDERATION_ENTITLEMENTS` says the organisation is not authorised for the account. |
| Authority administration page | `admin/oneId/uao` is where the organisations of SSO03.01 are kept. Two gaps are closed. It accepted the same organisation twice for one user, once in each notation, which showed the user a picker with two entries for one organisation; a second row in the other notation is now refused, naming the stored one. And an assignment could be deactivated only by re-typing it with a hidden operation; each active row now has a Deactivate button. With that button in reach, a third: deactivating one provider's assignment revoked the ONE ID grants of every provider under that organisation, which signed out colleagues who had signed in with ONE ID. It now revokes that provider's grants only. The same action also moved every token the deployment was holding for an active grant into the revocation queue, so colleagues' tokens were revoked at ONE ID while their grants still read as active; it now queues only the tokens of the grants it has just revoked (`transitionHeldToPendingByRevokedProviderAndUao`). |
| Limits of a session opened with ONE ID (with the DHDR pages) | `OneIdGrantEnforcementService` gains a read-only method that gives, for the current session, the two limits ONE ID enforcement applies to it: the idle limit, and the time at which the sign-in grant ends whatever the user does (the earlier of its absolute limit and its ONE ID session limit). It gives nothing for a session opened with a password. The DHDR page uses both for the sign-out notice of section 6.4. No limit and no check changes. |
| The longest one gateway call can take (with the search core) | `OneAccessGatewayConfig` gains a read-only method that gives the longest one call can last under a profile: the wait for a free slot, the connect timeout, the read timeout and the client's two-second margin, which becomes a named constant in place of a number written out in the client. DHDR's time budget (section 5.1) uses it, so the figure the budget relies on cannot drift from the one the client applies. No timeout changes. |
| Picker announcement | The authority picker page, which has no script today, loads one small same-origin script. When the form is submitted it posts a fixed word on a `BroadcastChannel`, so that a page with a provincial viewlet open can close it (section 6.2). The message carries no data, and the picker works unchanged where the browser has no such channel. |
| Readiness and inventory | `OneIdSchemaReadinessVerifier` requires both new columns. `EncryptedDataCountLoader` gains a probe for the encrypted one. |

What does not change: token validation, the checks a grant must already pass (one is added,
none removed), the bearer token's custody, mTLS, the PHI-free gateway audit, and the rule
that the browser-editable database can never widen a trust boundary.

Four things to know:

- **A session opened with ONE ID ends about ten minutes after sign-in.** This is the
  foundation's behaviour before this change, and this change does not alter it. The
  foundation records on the sign-in grant the end of the ONE ID session as the earliest
  of the ID token's expiry, the sign-in plus the token response's `expires_in`, and the
  sign-in plus the profile's maximum grant lifetime, and it ends the CARLOS session when
  that time passes. `expires_in` is the lifetime of the access token, ten minutes in
  Ontario Health's specification, where the ID token lasts sixty. A user who signs in
  with ONE ID is therefore signed out of CARLOS about ten minutes later, in the middle
  of whatever they are doing, DHDR included. A session opened with a password is not
  affected, and its ONE ID connection can be renewed with a reconnect as often as
  needed. Whether the access token's lifetime should bound the whole session is a
  question about the foundation's design; the operator guide describes the present rule
  as intended. It is listed in section 18 for your decision and is not changed here.
- The registration profile is stored as JSON and read strictly: one unknown field makes the
  whole profile unreadable. The one new field, `approvedResourceProfiles`, is therefore left
  out of the JSON while it is empty, so a profile that does not use it stays readable by the
  previous release. Once a resource profile has been entered, the previous release cannot
  read the profile: its settings page fails before it renders, so the profile cannot be
  re-saved there, and its Direct ONE ID sessions are ended as a store error. Going back to
  the previous release therefore means clearing that field on the settings page, saving and
  activating before the downgrade, or editing the two profile columns in the database
  afterwards. The operator guide says so.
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
  there already. On 2026-12-08 you said this is allowed under the clean-room rules. I have
  taken that to cover this change to the ONE ID code and commits signed with this session's
  own key; the verifier checks that key against the repository's allowed list only when it
  runs on `develop`. The fork's code has still not been read (section 3.4).

---

## 8. Context Management client (`integration.cms`)

| Class | Role |
|---|---|
| `CmsEndpointResolver` | Reads the CMS address from the toolbar key (default `hub.url`); keeps its base path; requires its origin in `oneid.gateway.allowedOrigins`. Never hard-coded (CM01.02). The published example address is on a different host from the gateway, so the administrator must list both. |
| `CmsUserContextLoader` | Builds the organisation, location, practitioner and language for the signed-in user. |
| `CmsEventComposer` | Builds the message: `timestamp` (UTC, sub-second), `id`, and `event` holding `hub.topic`, `hub.event` and `context`, each context entry a `key` and a FHIR R4 `resource`. Every resource carries `meta.profile` in the form the guide's usage notes and samples give, `http://ehealthontario.ca/fhir/StructureDefinition/ca-on-cms-profile-<Resource>\|1.0.0`. The whole message, resources included, is built as a Jackson tree with no HAPI encoder: the resources are small and fixed, and `FhirJsonEncodingPolicyUnitTest` allows a HAPI encoder in one class only, a DSTU3 adapter that does not fit R4. |
| `CmsResponseParser` | Reads the CMS reply: success, or `status`, `code`, `reason` and `errorCodes`. A reply may have no body. |
| `CmsRealIdentityParser` | Reads the ONE ID `rid` values into a licence system and number, "not a regulated provider", or "absent". |
| `ContextManagementService` | `ensureHubTopic`, `userLogin`, `languageChange`, `patientOpen`, `consentTargetChange`, `patientClose`. Bounded retries. Every attempt logged. |
| `CmsContextSessionPersister`, `CmsContextSessionLoader` | Write and read the topic of each grant and what was last sent on it. A row older than its grant is treated as stale and updated in place, never deleted and inserted again, which the unique key on the grant would refuse within one transaction. Which patient is open is not kept here: that is the caller's record (for DHDR, the consent decision row, section 9). |
| `CmsContextLogPersister`, `CmsContextLogLoader` | The log, written in its own transaction; paged reading for the administration page. |
| `dto/`: `CmsUserContext`, `CmsPatientContext`, `CmsEventResult`, `CmsRealIdentity` | The values an event is built from, and what CMS answered. |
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
| `OH.languageChange` | Only when the user's language differs from the one last sent on the topic | Parameters with `appLanguage` only |
| `Patient-open` | Every consent sequence | Patient |
| `OH.consentTargetChange` | Every consent sequence | Parameters with `consentTarget` only; the guide says unchanged parameters "shall not be included" |
| `Patient-close` | After every viewlet session | The same Patient, which the guide requires |

`cms_context_session` records the language last sent, so the language event is sent exactly
when needed. It also records the organisation sent, as a record only. `Patient-close` is
sent for every session whose `Patient-open` was sent, whether or not the viewlet opened
(section 6.2).

**No `OH.Organization-change`.** For an organisation switch the developer guide describes a
new authorisation followed by this event on the existing topic. CARLOS never sends it. With
the gateway on, the foundation makes a switch a new authorisation and so a new grant, and a
topic belongs to one grant and is never carried to another: CARLOS cannot tell whether a new
authorisation belongs to the same ONE ID session as the last, and a stale topic must never
be reused. The organisation on a topic therefore never changes. After a switch, the next
consent override creates a new topic and sends `OH.userLogin` with the new organisation,
which is what the guide describes for a new session, and the earlier topic is left to lapse
at Ontario Health. Section 3.3 lists this for conformance testing. A viewlet that is open
when a switch starts is closed (section 6.2), as the guide requires.

**Context content** (CM02.01, CM02.02, DHDR10.01):

- **Organization:** the organisation of the ONE ID grant, always sent, even when the user has
  only one. The gateway accepts a grant only when its selected organisation is the one its
  token names (section 7), so this is the organisation in the token that travels with the
  event, which is what CMS checks it against. The identifier is the UPI; the name is the
  organisation name from the grant.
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
  identifier list (`https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn`). Gender
  comes from the EMR value: male, female, `other` for intersex, transgender or other, and
  `unknown` for undisclosed and for any other code the record holds: the field is free
  text and older data holds codes this release does not know, and such a patient does
  have a gender on record. A patient record with no gender at all is missing a mandatory
  item. A missing
  name, gender, birth date or Ontario health card number stops the sequence with a message
  naming it, and nothing is submitted (CM08.01).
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
| `dhdr_config` | Single settings row | `enabled` (default 0), `service_label`, `query_profile`, `endpoint_value`, `fhir_issuer_toolbar_key`, `pcoi_toolbar_key`, `cms_toolbar_key`, `consent_target`, `default_search_mode`, `default_search_days` (120), `default_range_from_days_ago`, `default_range_to_days_ago`, `all_events_from_date`, `page_size`, `max_events`, `search_deadline_seconds`, `min_token_seconds_for_override`, `disclaimer_info_url`, `odb_formulary_url`, `eap_url`, `version` |
| `dhdr_transaction_log` | DHDR15.01, OAG04.02 | `started_at`, `completed_at`, `ehr_service`, `emr_transaction_id` (`X-Request-Id` sent), `gateway_transaction_id` (`X-Request-Id` returned), `correlation_id` (`X-Correlation-Id`), `ehr_transaction_id` (`X-LobTxId`), `gateway_client_id`, `provider_no`, `demographic_no`, `transaction_type`, `status`, `http_status`, `outcome`, `issues` (every returned code, severity and redacted text), `emr_message`, `search_mode`, `search_from`, `search_to`, `result_count`, `bundle_id`, `document_ids`, `dispense_refs`, `uao`, `support_ref` |
| `dhdr_consent_override` | DHDR09.04, DHDR13.02, DHDR15.02 | `created_at`, `provider_no`, `demographic_no`, `decision`, `reason`, `search_transaction_id`, `search_mode`, `search_from`, `search_to`, `state`, `hub_topic`, `grant_id`, `patient_opened_at`, `open_provider_no`, `patient_close_status`, `final_outcome`, `completed_at`, `resubmit_transaction_id`, `resubmit_outcome`, `version` |
| `dhdr_viewlet_attempt` | VF05.01, VF06.01 | `override_id`, `attempt_no`, `started_at`, `viewlet_endpoint`, `provider_no`, `status`, `return_codes`, `blocked_origin`, `completed_at` |
| `cms_context_session` | One hub topic per ONE ID grant | `grant_id` (unique), `provider_no`, `hub_topic`, `created_at`, `user_login_at`, `sent_uao_upi`, `sent_app_language`, `version` |
| `cms_context_log` | CM07.01 | `created_at`, `provider_no`, `service_name`, `action`, `attempt_no`, `hub_topic`, `status`, `http_status`, `error_codes`, `cms_message`, `emr_message`, `x_request_id`, `x_correlation_id`, `x_lob_tx_id`, `gateway_client_id`, `demographic_no`, `support_ref` |

Every table also carries the project's two audit columns, `lastUpdateUser` and
`lastUpdateDate`, which the schema guide requires of a new table: the provider number of the
user whose request last wrote the row, and when. On the settings row the user is empty until
someone first saves it. All times in these tables are instants stored in UTC.

Seeded defaults of the single `dhdr_config` row: disabled; service label "DHDR EHR Service";
query shape `DOCUMENT_BUNDLE_2025`; no endpoint value; toolbar keys `FHIR_iss`, `PCOI_url` and
`hub.url`; the DHDR consent target of section 3.2; search
mode "days back" with 120 days and no range; early date 1900-01-01; page size 50; event limit
1,000; search deadline 120 seconds; minimum token life for an override 300 seconds; and the
three links of section 13.

**Keys the design relies on.** Four unique keys carry rules that a read followed by an
insert could not, because two requests can read at the same moment:

- `dhdr_consent_override.search_transaction_id`: one decision for one blocked search.
- `dhdr_consent_override.open_provider_no`: one open consent session for one user. The
  column holds the user's provider number while the session is open and is null before
  and after, and a unique key admits any number of nulls.
- `dhdr_viewlet_attempt (override_id, attempt_no)`: attempt numbers do not repeat.
- `cms_context_session.grant_id`: one topic for one grant.

Each is declared on its entity as well, so the H2 test schema has it and the refusal is
tested; a persister answers a refused insert by reading the row that won.

**Values of the search log row.** `transaction_type` is `RETRIEVAL`, or
`RETRIEVAL_AFTER_OVERRIDE` for the search that follows a viewlet session. `status` is
`SUCCESS` when the service answered the search (results, no records, or a consent block),
`FAILURE` when the search was sent and failed, and `NOT_SENT` when nothing left CARLOS;
DHDR15.01 asks for success or failure, and the third value keeps a search that was never
sent from being counted as either. `outcome` is the classification of sections 5.4 and
12 as a fixed code (`DhdrSearchOutcome`): `RESULTS`, `NO_RECORDS`, `CONSENT_BLOCKED`;
`SERVICE_REPORTED_ERROR`, `UNREADABLE_RESPONSE`, `NOT_RESPONDING`, `RESPONSE_TOO_LARGE`,
`SERVICE_ERROR`, `REQUEST_REJECTED`, `UNAUTHORIZED`, `PATIENT_NOT_FOUND`, `NOT_AVAILABLE`,
`UNEXPECTED_STATUS`;
and, with nothing sent, `CONNECT_REQUIRED`, `AUTHORITY_PENDING`, `CONNECTION_CHANGED`,
`MISSING_PATIENT_DATA`, `NOT_SET_UP`, `BUSY`, `REFUSED_LOCALLY` and `OUT_OF_TIME`.

**Values of the decision row.** Each is a fixed code, never free text, and the consent
report shows them in words.

| Column | Values |
|---|---|
| `decision` | `CONTINUE`, `REFUSE`, `CANCEL`: what the user chose at the prompt |
| `state` | `RECORDED`: the decision is written and nothing has been sent; final for Refuse and Cancel. `CONTEXT_PENDING`: context events are being sent, or one failed and can be tried again. `VIEWLET_READY`: every event was acknowledged and the launch address was issued. `VIEWLET_OPEN`: the page reported that the frame loaded. `CLOSED`: finished. |
| `final_outcome` | Set when the decision is finished. `REFUSED`, `CANCELLED`: at the prompt. `OVERRIDE_REPORTED`: the viewlet returned a success. `VIEWLET_ERROR`, `VIEWLET_CANCELLED`, `NO_RESULT_REPORTED`: the other viewlet outcomes of section 6.3. `VIEWLET_NOT_LOADED`: three failed loads. `CONTEXT_ABANDONED`: the context sequence stopped and the user cancelled or searched again. `WINDOW_LEFT`: the page reported that it was leaving. `SUPERSEDED`: closed from another window. `ORGANISATION_SWITCH`: closed because the organisation was being changed. `CONNECTION_CHANGED`: a request arrived under another ONE ID grant. `NOT_STARTED`: Continue was chosen and no context could be sent (no usable connection, too little time left, or missing patient data). `LAPSED`: left open for more than eight hours. |
| `patient_close_status` | `NOT_NEEDED`: no `Patient-open` was attempted. `ACKNOWLEDGED`: the close was sent and acknowledged. `FAILED`: it was sent and refused or not answered. `NOT_SENT`: it could not be sent (the token had expired, the grant was no longer the one in use, the page never reported, or the session lapsed). |
| `resubmit_outcome` | The outcome of the search that followed the viewlet, in the words of `dhdr_transaction_log.outcome`; empty when no search followed |

A session is open exactly while `open_provider_no` holds a value: from the write that
precedes the first `Patient-open`, which also sets `patient_opened_at`, until the write
that records the close, which empties the column and sets `state` to `CLOSED`. That
column, not `state`, is the record of an open session. `CONTEXT_PENDING` begins earlier,
with the first context event, and a sequence that stops at `createHubTopic` or
`OH.userLogin` leaves a row in that state that was never open: it blocks no other consent
step, and its close is recorded as not needed.

`dhdr_consent_override.grant_id` records the ONE ID grant a consent session ran under, so
that an earlier session on the same topic can be found (section 6.2). It is a plain
number with no foreign key, because the decision row outlives the grant.

`cms_context_session` rows are removed with their ONE ID grant (a foreign key with cascading
delete), because the foundation purges expired grants and a stale topic must never be reused.
The entity maps `grant_id` as a plain column, as the ONE ID account link does for its own
cascading key, so the cascade exists in MariaDB only. H2 builds its schema from the entities
and has no such key; no test depends on it, and the loader's check that a row is not older
than its grant (section 8) holds in both.

Plus two columns on the ONE ID grant, each added with `ADD COLUMN IF NOT EXISTS`:
`encrypted_launch_context` and `token_uao_upi` (the organisation the grant's token names, null
on a grant made with the gateway off or from a token that named none; section 7); the
single `dhdr_config` row, seeded as above; and the security objects
`_admin.dhdr.config` and `_admin.dhdr.audit`, granted to the `admin` role in the same way the
ONE ID migration grants its own (configuration with full rights, audit read-only). The names in
code are constants in `DhdrPrivileges`, as ONE ID's are in `OneIdPrivileges`.
`SecurityObjectSeedContractUnitTest` reads only names written out inside a `hasPrivilege(`
call, so it would not see them; `DhdrPrivilegesUnitTest` therefore checks that each constant
is seeded and granted in this migration. Writing the names out
instead would fail that contract test for British Columbia, where these objects are rightly
not seeded.

Notes:

- **DHDR15.01 item j.** The current search returns no MessageHeader, and in Ontario Health's
  example no resource inside a document has an `id`. The log therefore keeps the result Bundle's
  id, each document's id and identifier, and each dispense's `id` when present or its entry
  address otherwise. There is one log row per gateway call, so a row holds one page of
  results, and every identifier in that page is kept; none is dropped.
- **DHDR15.02 items d to f** come from the linked search row: its transaction id, its type and
  its returned status.
- **The per-user default** is stored in the existing provider property store (`property` table),
  not in a new table.
- What these tables deliberately do not hold: patient names, health card numbers, dates of
  birth, request query strings, FHIR bodies, tokens or secrets. The report joins names and
  health card numbers from `demographic`, and the user's name from `provider`, when it is
  displayed. Messages returned by DHDR or CMS are length-bounded, and before storage every
  run of six or more digits is removed, spaces and hyphens between the digits included,
  so that a health card number repeated in a message is never kept; control characters
  are removed as well. The one free-text field is the user's override reason, which is shown
  only on the report.
- **What the persisters must do**, because the tables cannot do it for them. Text that
  arrives from outside (a hub topic, the gateway's and CMS's header identifiers, the
  gateway client identifier, returned messages and issue lists) is cut to its column's
  length before it is stored; production MariaDB would truncate it silently, while the
  strict mode of development and CI would lose the whole audit row. The settings persister
  compares the version the form posted with the version it loaded, since Hibernate checks
  only the latter. No transaction is held across a gateway call: inserting a context
  session takes a shared lock on its grant row, which the gateway's own 401 handling
  updates. The consent report reads the search rows of one page in a single query, and a
  last-name filter that matches more than 500 patients asks for a narrower name instead
  of building a longer list.
- Paged queries order by a timestamp and then the identifier, as the generic DAO paging rule
  requires. Each look-up the two log pages make has an index: by time, by user, by patient,
  and by reference (a request identifier, the identifier the gateway returned, or a support
  reference). The consent report is searched by time and by patient, and has those two.
  No table carries an index that no query uses.
- H2 builds the test schema from the entities, not from this migration. Drift between the two
  is caught by `DhdrEntitySchemaContractUnitTest`, which reads the migration text and
  compares every DHDR and CMS entity with it: one entity per table, every column mapped
  once and named after its field, type, length, nullability, defaults, the unique keys and
  the seed row. The schema contract job, which
  needs a MariaDB server, compares the migration with the contract file and never looks at
  the entities (section 15).
- The WAR needs the migration. The grant's two new columns are read on every grant load, so
  an Ontario install with ONE ID in use must run `on/V1.0.84` before the new WAR serves
  requests. Packaged upgrades already do; the release note for this change says so for
  anyone deploying a WAR by hand.

---

## 10. Security and privacy

- **Authorisation.** Every action checks privileges first, with the required message form
  `missing required sec object (_rx)`. Patient-scoped routes use `RxRequestedPatientAccess`,
  which also applies the patient-record access rule. The gateway repeats the `_rx` check and
  requires `_oneid.use` and a live ONE ID grant.
- **Ontario only, off by default.** Outside Ontario every DHDR route answers 404 and nothing is
  rendered. In Ontario with DHDR disabled, the clinical routes answer 404 and no DHDR control is
  rendered; the administration pages and the two coverage links remain. Enabled but not set
  up, the page opens and names what is missing (section 4.1).
- **Requests that change state or carry patient data are POST** with a CSRF token. `fetch` calls
  send the `CSRF-TOKEN` and `X-Requested-With` headers explicitly, with a form-encoded body
  like the rest of CARLOS, so Struts binds the parameters and the firewall sees each one
  under its own name. The page includes `csrf-token.jspf`. Every POST-only route refuses GET itself; the slash-named ones are also
  added to the explicit list in `HttpMethodGuardFilter`, which has no registry and would
  otherwise not recognise them.
- **Endpoints are never hard-coded and never taken from the browser.** The DHDR, CMS and PCOI
  addresses come from the ONE ID token response and must match server-file allowlists.
- **The viewlet.** Loaded in a modal iframe with
  `sandbox="allow-forms allow-scripts allow-same-origin allow-modals"`, exactly as the developer
  guide specifies. `allow-modals` is what lets the framed page open the browser's print dialog
  (DHDR10.04). The list has no `allow-popups`, so a print that opened a new window would be
  blocked; whether the viewlet prints that way can only be seen in conformance testing
  (section 3.3). The page sets its own Content-Security-Policy:
  `script-src 'self' 'nonce-…'; frame-src <allowlisted viewlet origins and the ONE ID
  authorisation origin>; object-src 'none'; base-uri 'self'`. The ONE ID origin, taken from
  the active profile, is listed because the developer guide says the viewlet signs in to ONE
  ID itself, re-using the browser's ONE ID session. If it does that by navigating the frame,
  a policy without that origin would leave the frame blank with only a console message. The
  page also listens for the browser's `securitypolicyviolation` event and treats a blocked
  frame as a failed load attempt (section 6.4), recording the blocked origin, so an
  administrator can see which origin to add to `oneid.viewlet.allowedOrigins`. It acts only
  on an event whose disposition is `enforce` and whose directive is `frame-src`. That
  matters on every packaged install: the web server adds a report-only policy with no
  `frame-src` to every page, and under it the browser raises the same event, with
  disposition `report`, for a viewlet load that is allowed. Measured here in Chromium with
  the packaged header: an allowed frame raised only `report` events; a frame from an origin
  not listed, a redirect to one, and a navigation the framed page started itself each
  raised `enforce`. The nonce covers the two inline blocks CARLOS itself injects (the CSRF token
  bootstrap and the logout broadcast). There is deliberately no `default-src`, so styles, fonts
  and images load as on any other page. The shared page head loads external same-origin scripts
  only, so it works under this policy; no existing page combines the two yet, so the browser
  check asserts it. The action sets the header and publishes the nonce, so the JSP stays free of
  scriptlets. The application sets no site-wide enforcing policy (a few pages set their own),
  and the packaged web server keeps the application's header.
- **Output encoding.** JSPs use `<carlos:encode>`. Scripts build the result tables with
  `textContent`, never `innerHTML`. Labels reach scripts as Jackson-serialised JSON in an
  HTML-attribute-encoded data attribute. No inline event handlers.
- **Error bodies.** Raw DHDR or CMS bodies are never forwarded. The server parses them and passes
  on only the code, description and severity. JSON replies are written with `<`, `>` and `&`
  escaped.
- **Result cache.** In memory only, 15 minutes, bounded size, keyed by a random token bound to
  the provider and the patient. Nothing is written to disk.
- **Browser storage.** The one thing DHDR keeps in the browser is the note of section 6.5,
  in `sessionStorage`: a patient number, a search period, the time, and whether the
  window has already tried to connect by itself. It is removed when it is used, ignored
  after 15 minutes, and gone when the window closes. No name, health card number, result
  or token is stored in the browser, and the server trusts none of it: the page it leads
  to makes its own access check.
- **Logging.** No patient data, tokens or toolbar values in application logs; identifiers go
  through `LogSafe`. A test asserts this with `LogCapture`. Each DHDR view also writes a standard
  `LogAction` audit entry for the patient.
- **Caching.** The existing response filter already sends `Cache-Control: no-store` on these
  routes.
- **Web application firewall.** The packaged install puts nginx, ModSecurity and the OWASP core
  rule set in front of CARLOS. The shipped policy was run here in the project's own
  real-engine harness (`scripts/waf/check-clinical-policy.py`; its 545 existing cases pass)
  against DHDR-shaped requests and replies. Two things would have failed with nothing to show
  for it in any application test, and both are now designed for:
  - *The override reason.* Six of fourteen sample reasons were answered 403 before reaching
    CARLOS, among them "Patient unconscious in emergency; unable to obtain consent. Family
    contacted; select medications reviewed." and "Consent given verbally; find details in
    the encounter note from today." The decision could then not be recorded at all. A rule
    for the `reason` argument of `dhdr/consentDecision`, POST only, takes the six prose rule
    families off that one argument and keeps script-injection inspection on it, as the
    existing rule for the lab unlink reason does. Every other argument and route stays
    fully inspected.
  - *Replies that repeat text CARLOS did not write.* The firewall also reads JSON and HTML
    replies for leaked error text. A DHDR, CMS or gateway message shaped like a Java or SQL
    error (FHIR allows an issue's diagnostics to be exactly that) cut the reply off in every
    form tested: the search reply, the same reply with escaping, and the encoded
    administration page. The user would get no message, and one such stored row would make
    the transaction log unreadable whenever it was listed. Rules keyed to route, method,
    status 200 and content type lift the Java, SQL and web-server error-text checks from the
    JSON replies of `dhdr/search`, `dhdr/consentDecision`, `dhdr/consentContext` and
    `dhdr/viewletOutcome`, and from the two administration pages that show such text:
    `admin/dhdr/transactionLog` (GET) and `admin/dhdr/consentReport`, for GET and for POST,
    because a filtered report is a POST. Each existing rule of this kind is keyed to one
    route and one method, so the report gets one for each method. `admin/dhdr/settings`
    shows only what an administrator entered and gets none. The rules follow the existing
    ones for the measurements and tickler replies. Error statuses and every other route
    keep those checks, so a real CARLOS fault is still caught. A `<?` in a message needs no
    rule: escaped in JSON and encoded in a page, it passed.

  New harness cases pin each rule and its edges, one case for each route and method named
  above: the wrong route, method, status or content type stays blocked, and script
  injection in the reason stays blocked. The engine here is
  core rule set 3.3.5; CI runs the same harness on the release's own packages.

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
  Ontario install; the DHDR link shows whenever DHDR is enabled, whether or not it is fully
  set up, because the page it opens is where a missing setting is explained.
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
| Patient identity | `card` with a compact `table table-sm` | EMR values in one row, DHDR values in the next: first name, last name, health card number, gender, date of birth with age. A cell that differs gets `table-warning`, `fa-not-equal` and the words "does not match". EMR data is never updated from DHDR. An event sent for a patient who differs from the EMR's has a row under it with that patient's details, always open. |
| Search | `card`; `btn-check` toggle group; `form-control-sm`; flatpickr; `fa-magnifying-glass`, `fa-calendar-days`, `fa-floppy-disk` | Last N days, a date range, or all available events; **Search**; a separate **Save as my default**, shown only to users who may change their own preferences. The period searched is printed beside the results. |
| Disclaimer | `alert alert-warning`, not dismissible; `fa-triangle-exclamation`; link with `fa-up-right-from-square` | The mandated text with a working link, above the results. It never overlays them and never needs closing. |
| Notices | `alert-danger` with `fa-circle-xmark`, `alert-warning` with `fa-triangle-exclamation`, `alert-info` with `fa-circle-info` | Each message from DHDR with code, description, severity, date and time, a support reference, and what to do next |
| Views | `nav nav-tabs`, each tab with a `badge` count | Drug dispenses: Summary (default) and Comparative. Pharmacy services: Summary and Comparative. |
| Toolbar | `form-select-sm` filters; active filters as `badge` chips with a close button; `btn-group-sm` sort buttons; `fa-filter`, `fa-arrow-down-wide-short`, `fa-arrow-up-wide-short`, `fa-angles-down`, `fa-angles-up`, `fa-eye`, `fa-eye-slash`, `fa-print` | Filter by generic name, dispensed date and prescriber, filled with the values returned; sort by generic name or dispensed date, either direction, with the active sort marked and announced through `aria-sort`; expand all and collapse all; show or hide the columns decision D14 lists; show or hide the DHDR side; print. Each tab's badge is the total returned without the reversed or uncompleted events; while a filter is active the list also says "N of TOTAL shown", with the number not counted beside it. |
| Tables | `table table-sm table-hover align-middle` in `table-responsive` | See below |

**Summary views.** Events most recent first. The server gives every event a group key
(section 5.3: generic name, strength and dosage form, with the stated fallback; services: the
service type) and the page forms the groups from the events the current filter leaves. Two
or more events that share a key form a group, shown as its most
recent event that counts on a `table-light` row with `fa-layer-group`, a count badge, a second
badge for events not counted and a chevron button
(`fa-chevron-right`, `fa-chevron-down`, with `aria-expanded`). Groups start collapsed. Expanding
one lists its events most recent first. Groups are ordered by their most recent event, or by
generic name when that sort is chosen. A filter removes events first and groups what is left,
so a group's row, its count and its order always describe the events still listed.

**Comparative views.** Two cards side by side, stacking on a narrow screen: "EMR medications"
with `fa-file-prescription` and "DHDR" with `fa-prescription-bottle-medical`, each labelled in
words as well as colour. The DHDR side is the full ungrouped list with the same columns as
the matching summary view (DHDR04.01 or DHDR07.01). Filters apply to the DHDR list; sorting
applies to both lists; the EMR list has its own "current prescriptions only" switch.

**Detailed view.** Choosing any drug dispense in a summary or comparative view expands it in
place (`collapse`) to show every summary item (a to p, including any column that is hidden
in the table) and every detail item (b to h). OntarioMD accepts this in place of a separate
screen.

**Connecting.** When a search answers "connect ONE ID" the notices region shows one of two
things (section 6.5): "Connecting to ONE ID" with a spinner, while the page makes the
connect itself; or the reason with a **Connect ONE ID** button (`fa-plug`). Either way the
window keeps the search that was waiting and runs it on return.

**Consent prompt.** A Bootstrap `modal` with a static backdrop; `fa-lock`; the mandated message;
an optional reason field that accepts 512 characters; **Continue** (`btn-primary`), **Refuse** (`btn-outline-danger`), **Cancel**
(`btn-outline-secondary`). The refused and cancelled messages appear in a `toast` that closes by
itself. After **Continue** the modal shows that the provincial context is being submitted,
with the time elapsed, until the viewlet opens or a failure is shown with **Try again** and
**Cancel**; Cancel closes the patient context if it was opened (section 6.2).
When another consent step of the same user is still open, it shows when that one was
started and offers **Close it and continue here**.
A prompt is answered once. When its decision is finished (section 6.2) the modal closes
and the consent message that stays on the page carries **Search again**, which runs the
same period and, if access is still blocked, brings a new prompt.

**Viewlet.** A large `modal` with a static backdrop, titled "Provincial Consent Override"
from the language bundle; a spinner until the frame loads; **Reload** (`fa-arrows-rotate`)
and **Close**. Its header shows when the user will be signed out (section 6.4) and the time
left on the ONE ID connection (`fa-clock`), counted down from the expiry the server gave
with the launch address. When it runs out the count
becomes a notice, in words, that the viewlet can still be finished and that seeing the
results will then need a ONE ID reconnect (section 6.5); the notice is announced to
assistive technology once, not on every tick.

**Accessibility.** Colour is never the only signal; every control is reachable by keyboard;
result counts are announced through a polite live region; modals manage focus through Bootstrap.

All dates use one format on every view and on the printout: `yyyy-MM-dd`, with the time where
the source has one.

### 11.4 Printout

A PDF built with the bundled fonts (`PdfFonts`). Every page carries the EMR patient details, the
DHDR patient details (name, health card number, date of birth, gender and age in both, each
marked "does not match" or "missing" as on the page), the print date and time, the disclaimer,
the confidentiality statement and "Page X of Y". Details too long for the header are shortened
with "…", so the disclaimer is always printed in full. The body
lists every event, ungrouped, most recent first, drug dispenses then pharmacy services, with all
summary and detail fields, then the record count and, apart from it, the number of reversed or
uncompleted events, each marked and struck out. It states the period, that no filter is
applied, and that the order is by dispensed date, most recent first. When the clinic has not configured a confidentiality statement, a standard one from the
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
- **Transaction log.** Two lists: one row per DHDR interaction and one row per Context
  Management interaction, each with its transaction identifiers (OAG04.01).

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
| Consent block | The mandated message and the prompt. Records that DHDR returns with the block are listed, beside the CARLOS prescriptions, under a second notice that says the list is partial because the patient has blocked some records; the event limit and the following pages apply as in any search |
| Temporary unblock in effect | An information notice above the results |
| No answer within the timeout, or a transport failure | "The DHDR EHR Service is not responding", with the time, a support reference and "try again" |
| A reply larger than CARLOS accepts (4 MiB for DHDR, section 13) | "The DHDR EHR Service returned more than CARLOS can read at once. Narrow the search period and search again." No "try again": the same search would fail the same way. The reply is discarded and the log row says why. An administrator who sees this often can lower the page size. |
| Gateway HTTP 500 with no DHDR content | "The DHDR EHR Service could not complete the request", with the time, a support reference and "try again". The gateway uses 500 for a back-end error, a back-end timeout and a token it could not validate, so if it repeats the message also offers reconnecting ONE ID. |
| The session holds no gateway token it can use: never connected, or the connection has run out | Nothing is sent to DHDR. A session that already holds an active ONE ID grant with an organisation (opened with ONE ID, or connected earlier) is connected without being asked, once: "Connecting to ONE ID", then the results. Any other session, and a second such answer straight after that attempt, gets the reason and the **Connect ONE ID** button. A user with several organisations who has not yet chosen is asked which by CARLOS's picker on the way (section 6.5). |
| The user has no organisation in CARLOS | The connect is refused before anything is sent to ONE ID; the ONE ID status page says that no organisation is assigned and to contact the clinic administrator (SSO03.04) |
| The ONE ID token does not confirm the organisation CARLOS asked for: it names another, names none, or the two tokens disagree | The connect ends on the ONE ID status page: ONE ID did not confirm the organisation, try again, and give the support reference to the administrator if it repeats. No connection is made. |
| A grant whose recorded token organisation is not the one selected | As the row for a session with no gateway token; the connect asks for that organisation by name. Nothing is sent. |
| HTTP 401 | "Connect ONE ID", as the row for a session with no gateway token. If it repeats straight after reconnecting, the message says the clinic's ONE ID registration needs an administrator: the gateway also answers 401 for a missing scope, profile or client. |
| A successful response CARLOS cannot read as a FHIR result | "The DHDR EHR Service returned a response CARLOS could not read", with the time, a support reference and "try again" |
| The DHDR tables cannot be read (migration `on/V1.0.84` not applied) | Clinical users see no DHDR control, and the clinical routes answer 404. The administration pages show a notice that names the migration. |
| HTTP 400 | The returned code and description when present; otherwise that the request was rejected and that the clinic's CARLOS administrator should be told, with the support reference. The gateway also uses 400 for token problems, so reconnecting is offered. |
| HTTP 404 on the first page, with an issue of severity error or fatal and code `not-found` | "DHDR could not find this patient": the health card number is not in the provincial registry. Check the number in the patient's record; if it is correct, give the support reference to the administrator |
| HTTP 403, 405, or any other 404 | DHDR is not available with the current settings; the status and support reference; contact the administrator. The gateway also uses 404 for an unsupported resource, so the status alone does not mean an unknown patient |
| Any other status | The status, any returned code and description, and a support reference. 422 and 429 reach DHDR code in the same category as a transport failure, so the status is read, not the category. |
| The service is busy (gateway concurrency limit) | Try again shortly |
| Missing health card number or date of birth | What is missing; nothing is sent |
| Missing patient name, gender, date of birth or Ontario health card number when starting a consent override | What is missing; no context is submitted and the viewlet is not opened |
| DHDR is enabled but not set up, or a toolbar value, allowed origin or subscribed product is missing | A message naming the missing item and saying that an administrator must fix it; nothing is sent |
| More events than the configured limit, or the deadline passed | A visible "partial results" warning with the totals, and advice to narrow the period |
| A CMS event is answered with a 4xx | The CMS code and reason, and **Try again** or **Cancel** |
| `Patient-open` is answered with a 4xx while an earlier patient may still be open on the topic | CARLOS first sends the outstanding `Patient-close` once more and the `Patient-open` again (section 6.2). If that is refused too: the CMS code and reason, with **Try again**, **Connect ONE ID** (a new connection has a new topic) and **Cancel** |
| CMS answers an event with a 5xx and an error of its own, after the automatic attempts | "The provincial context service reported an error", with the CMS code and reason, the time, a support reference and **Try again** or **Cancel** |
| CMS does not acknowledge an event: a timeout, a transport failure, or a 5xx with no CMS error in it, after the automatic attempts | "The provincial context service is not responding", with the time, a support reference and **Try again** or **Cancel**. Cancel, like leaving the page, closes the patient context if it was opened. |
| The ONE ID connection ran out while the viewlet was open | Shown in the viewlet window as it happens. Afterwards: "connect ONE ID" to see the results, and a note that the patient context could not be closed at Ontario Health and will lapse there |
| The user is about to be signed out of CARLOS for inactivity while the viewlet is open | The viewlet window shows the time and **Stay signed in** from the start, and a warning two minutes before (section 6.4) |
| A session opened with ONE ID is about to reach the end the foundation sets for it (about ten minutes after sign-in, section 7) while the viewlet is open | The viewlet window shows that time from the start, with no button, and a warning two minutes before |
| The user was signed out for inactivity while the viewlet was open | The window goes to the sign-in page, as every CARLOS window does. At the user's next consent override: when the earlier step was started, and **Close it and continue here**; nothing is offered once eight hours have passed. |
| This window's consent step was closed from another window | The viewlet is closed; the user is told that the step was continued elsewhere. The window sends its own `Patient-close` when the other window could not (section 6.2). |
| Another consent step of this user is still open | When it was started, and **Close it and continue here** |
| A ONE ID organisation choice was started and not finished | That the choice must be finished first, with a link to the picker; nothing is sent |
| The ONE ID organisation is being changed in another window while the viewlet is open | The viewlet is closed; the user is told to search again after the change |
| A request names a consent decision that is already finished, or one that began under another ONE ID connection; or Continue is chosen for a blocked search more than 15 minutes old | "This consent step has ended." with **Search again** (answered 409; section 6.2). Nothing is sent. |
| A request names a consent decision that is not the user's own, or is for another patient | Answered 404, as for a decision that does not exist; nothing more is read, written or sent (section 6.2). The page never makes such a request. |
| An override reason longer than 512 characters | The field accepts no more. One posted anyway is answered 400 and nothing is recorded. |
| The viewlet fails, or cannot be opened | Section 6 |

No administrator role is needed to see any of these. CARLOS's own JSON routes answer 200 with
the classification in the body for any handled outcome (including "not set up"), 400 for an
invalid request, 404 when disabled and for a consent decision that is not the caller's, 405
for the wrong method, 409 for a stale or superseded request, and 503 for an
unexpected internal failure. The page treats any reply that is not JSON, such as a sign-in page
or a privilege error page, as a notice to the user and never as silence.

---

## 13. Configuration and operation

**Administrator settings (`_admin.dhdr.config`):** enabled; service label; query shape and
endpoint value; the three toolbar keys; the consent target list; the clinic default search period
(days back, or a range given as "from N days ago to M days ago" so it never goes stale); the
early date used for "all available events"; page size, event limit and search deadline (30 to
180 seconds, section 5.1); the minimum token life for an override (90 to 480 seconds, section
6.5); the disclaimer, formulary and Exceptional Access Program links. DHDR cannot be enabled while the endpoint value is blank. Every change is audited.

Default links, each checked from here on 2026-12-08:

- Formulary: `https://www.ontario.ca/check-medication-coverage/`, the address OntarioMD gives.
- Exceptional Access Program: `https://www.ontario.ca/SADIE`, which resolves to the province's
  SADIE page. OntarioMD's reference list gives an older ministry address
  (`http://www.health.gov.on.ca/en/pro/programs/sadie/`) that did not answer.
- Disclaimer form: `https://forms.mgcs.gov.on.ca/en/dataset/014-5056-87`. OntarioMD's address for
  form 014-5056-87 is on a retired forms site.

**Per-user default (`_pref` write):** the same period choice, saved from the DHDR page. A
range is saved as "from N days ago to M days ago", worked out from the dates on the page when
it is saved, so it too never goes stale.

**Server file (`carlos.properties`):** `oneid.viewlet.allowedOrigins`; and the CMS origin added
to the existing `oneid.gateway.allowedOrigins`.

**ONE ID settings:** the gateway and step-up modes switched on; the gateway origin, mTLS key
alias and keystore password; the gateway scopes Ontario Health registered for the clinic (`toolbar`,
`azs`, the context scopes and the DHDR scope), the DHDR resource profile, and one product entry
for each service code this change uses, `DHDR` and `CMS`, with the version Ontario Health gives
at onboarding. CARLOS's gateway client refuses a service code with no entry, and its validator
wants a version of four numbers. Ontario Health's transport specification does not say whether
CMS is subscribed as its own product, so that entry may simply repeat what onboarding provides.

**Response size:** every DHDR search passes the gateway client's 4 MiB ceiling as its limit
(`maxResponseBytesOverride`, section 7), in place of the 1 MiB default, because one page of
fifty dispense records can be large. There is no setting: 4 MiB is the most the client
accepts. A page larger than that is reported as in section 12, and the page size setting is
the remedy. CMS calls keep the default.

**Timeouts:** the gateway profile's read timeout is the one timeout for DHDR calls, CMS calls
and the viewlet load wait (OAG03.02); DHDR has no timeout setting of its own. The settings
page shows a warning while that timeout is under 60 seconds, the period Ontario Health's
gateway specification gives. A search stops asking for pages at its deadline, a request
stops starting gateway calls at 240 seconds, and neither reaches the packaged web server's
300-second limit (sections 5.1 and 6.2).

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
| `database/mysql/schema-contract/on.json` | Six tables and two columns added. The file is normally regenerated with `scripts/schema-contract.py` from a MariaDB server; here its new rows were derived from the migration (section 15) |
| `src/main/resources/cds-export/source-catalogue.json` | Six tables, `OPERATIONAL`, and the recomputed hash of `on.json` |
| `src/main/resources/cds-export/source-schema/clinical_source_catalogue.json` | The recomputed hash of the catalogue (`verify-cds-export-source-catalogue.py --refresh-contract-hashes`) |
| `CdsExportSourceCatalogueUnitTest` | Its fixed table counts |
| `src/main/resources/db/reporting/carlos_report_grants.sql` | Six tables, `restricted` |
| `QueryByExampleSqlValidator` and its unit test | Six tables added to the sensitive list |
| `src/main/resources/spring_jpa.xml` | The two entity packages. There is no test `persistence.xml`; the test context scans the whole tree. |
| `src/main/resources/applicationContextOneId.xml` | The launch-context resolver bean |
| `OneIdGrantEnforcementService`, `OneIdReturnDestination`, `OneIdAuthorizationFlowService`, `OneIdUaoSelect2Action` | The reconnect path (section 7): grant choice, the new return destination, and the destination kept across the authority picker |
| `OneIdAccount2Action`, `WEB-INF/jsp/provider/oneIdAccount.jsp`, `OneIdLogoutService`, `Logout2Action` | The same grant order outside the gateway: the account page shows the grant in use while it can be used, with the organisation's friendly name, the switch link and Connect ONE ID; logout and disconnect end every grant the session holds |
| `OneAccessGatewayClient`, `OneAccessGatewayRequest`, `OneAccessGatewayResponse` | The four request options (the response class is the second place an error body is discarded today), the check that the grant verified under the dispatch lock is the one verified first, the refusal reasons that second look gives, the refusal reason for a grant whose token did not confirm its organisation, and `RESPONSE_TOO_LARGE` |
| `OneIdTokenExchangeClient`, `OneIdTokenValidator`, `OneIdVerifiedTokens`, new `OneIdLaunchParameters`, new `OneIdToolbarParser` | Launch parameters captured from the token response and the validated ID token, the access token's organisation, and whether that claim was unreadable |
| `OneIdUaoService`, `OneIdGrantEnforcementService`, `OneIdStepUpService`, `OneIdDirectLoginService`, `OneIdAuthorizationFlowService`, `OneIdConnect2Action`, `OneIdUaoSelect2Action`, `OneIdTokenValidator`, `OneIdRegistrationProfileValidator` | The organisation (section 7): settled before a connect leaves for ONE ID, a connect that names the session's organisation when its form names none, the identity-only first trip and the second trip from the picker, the audience rule that follows what the request asked for, the token's confirmation, the grant's `token_uao_upi`, the gateway's refusal, the picker's refusal, its one list of choices and its return to the sign-in's grant, the switch check, and the broker selection source refused with the gateway |
| `OneIdAdminUao2Action`, `WEB-INF/jsp/admin/oneid/uao.jsp`, `OneIdBrowserGrantDao`, `OneIdTokenCleanupQueueDao` and their implementations, `OneIdStatus2Action` | One organisation refused in a second notation, the Deactivate button, a deactivation that revokes one provider's grants and queues only their tokens, and the three status messages |
| `OneIdBrowserGrant`, `OneIdBrowserGrantDaoImpl` (done in step 1), `OneIdStepUpService`, `OneIdDirectLoginService`, new `OneIdSealedLaunchContext`, new `OneIdLaunchContextResolver` and `OneIdLaunchContext` | The sealed launch context: cleared with the access token, written at the two places a grant is created, and read for a verified live grant, with the time until which the grant can be used |
| `OneIdRegistrationProfile`, `OneIdRegistrationProfileValidator` | The resource-profile field, left out of the stored JSON while empty |
| `OneIdDeploymentTrustRoots` | `oneid.viewlet.allowedOrigins`, allowing no origin when the list is malformed |
| `OneAccessGatewayConfig`, `OneAccessGatewayClient` (step 3) | The longest one gateway call can take, given by the configuration, with the client's two-second margin as a named constant |
| `WEB-INF/jsp/provider/oneIdUaoSelect.jsp` and a small script beside it | The picker announces a submission to other windows (section 6.2) |
| `struts-integration.xml` | Fifteen routes |
| `HttpMethodGuardFilter` | The slash-named POST-only DHDR routes |
| `debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf` | One request rule for the override reason and the reply rules of section 10. `scripts/waf-exclusion-routes.test.js` requires every route a rule names to be a Struts action |
| `scripts/waf/check-clinical-policy.py`, `ClinicalProseWafExclusionRegressionTest` | Harness cases for the new rules, and the request rule entered in the test's table of prose exclusions |
| `MutatorActionGetRejectionContractUnitTest` | The DHDR package added to its scope, each action classified, and construction support for injected actions |
| `OneIdSchemaReadinessVerifier` and its test's table definition | The two new columns |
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
- Request composition for all three query shapes and all three period modes, every value
  percent-encoded; endpoint resolution including hostile toolbar values and origins outside
  the allowlist; paging limits, `next`-link validation and re-encoding, and the deadline
  kept. A composed search is also sent through the real gateway client in the loopback
  conformance test, because a composer-only test cannot see what the client refuses.
- Search service: every outcome writes exactly one log row per gateway call; no patient data in
  logs.
- Assemblers: ordering, filter values, identity mismatches, totals, mandated wording.
  Parser: each event's group key, with strength and form, with the DIN or PIN fallback,
  and for a service with and without a type code. Grouping and group counts are the
  page's and are asserted by the browser check.
- The search period: days back from 1 to 36,500; a range in order, not before 1900-01-01
  and ending no later than tomorrow; anything else answered 400 and not logged.
- The response classified: a success with no events and an error issue logged as a
  failure and never shown as "no records"; a success that cannot be read as a FHIR result;
  a `next` link in each accepted form, and the forms that are not followed leaving the
  result labelled partial.
- Availability: every state, with unreadable tables giving 404 on the clinical routes, an
  empty links fragment and the administration notice.
- Consent workflow: decision always recorded; CMS event order; an event sent again after a
  timeout, a transport failure and any 5xx, and not after a 4xx; after the last attempt, a
  5xx with a CMS error in its body reported as the service's answer with its code and
  reason, and a 5xx without one as no answer; missing context, including a patient with
  no gender; each viewlet outcome, including one message that carries a success, errors
  and the cancel code together; attempts logged; the minimum-time check measured against
  the earliest of the grant's four limits, not the token alone; the re-query after a success, errors, a
  cancel and no report, and none after the window leaving, failed loads or an organisation
  switch; forged or stale search references refused; return codes outside the pattern
  dropped; `Patient-close` recorded as not sent, with the reason, when the session's grant
  is not the one in use and when its token has expired; a session older than eight hours
  recorded as lapsed with no offer; a superseded window answered 409; a request that
  names a finished decision, or one that began under another grant, answered 409 with
  nothing sent, the second closing the session with its close recorded as not sent.
- Whose decision: each of the four routes that continue a consent step answering 404,
  with nothing written or sent, for a decision of another user and for one of the same
  user for another patient, and doing so before the finished, other-grant and superseded
  rules. A Continue for a blocked search older than 15 minutes answered 409 with nothing
  recorded; a Refuse and a Cancel for the same search recorded. A reason of 512
  characters and no reason accepted; 513 refused with nothing recorded.
- A superseded window's report: the close sent and recorded when it was recorded as not
  sent, the row's grant is the request's own and usable, and no later session was opened
  under that grant; nothing sent or changed when any of the three does not hold; no
  search after it; a second report changing nothing; another ending reported after the
  take-over answered the same way; the viewlet's codes kept, and the close still sent when
  they cannot be recorded. Two of the window's reports that cross sending the close once;
  a claim that sent nothing giving the close back as it was; a claim lost to one given back
  read again and the close sent; a claim lost to one still on its way claimed once, with
  nothing sent and nothing said of the close; a claim that keeps losing while the row still
  owes the close tried a bounded number of times; a close result that cannot be recorded leaving the answer unchanged. Of
  two take-overs at once, the second answered
  409, or offered the session the first opened, with nothing sent. A step taken over while
  its `Patient-open` or consent targets were on their way: no consent targets, its close
  sent once under that request's own time budget and with the patient its open carried,
  also when one more call still fits but two do not; with no time left, answered as taken
  over with nothing claimed; consent targets left unanswered after the take-over answered
  the same way, and a `Patient-open` refused after the page ended the step answered as
  finished; a write of the sequence
  that finds the step taken over sending the close the same way, and one that finds it
  ended answered as finished. A write that loses its race to a take-over answered with the
  take-over, so the page reports it.
- A sequence that stops part-way: a session open from the first attempt at `Patient-open`,
  acknowledged or not; `Patient-close` sent on Cancel, on another search and on the page
  leaving before the viewlet opened; none sent when `Patient-open` was never attempted.
- Take-over: the other session marked superseded before anything is sent; its close tried
  once when acknowledged, refused, unanswered and under another grant, the new sequence
  running in each case; two take-overs at once, one answered 409; a take-over naming a
  session other than the one open closing nothing and offering the open one; a retry not
  sending the old close again. A block reported after the viewlet's ending still recorded
  on the attempt that loaded. A third failed or blocked load arriving after the decision
  ended as not loaded recorded once, not again when already recorded, not at all after any
  other ending, and the answer unchanged when that write fails. A search after an override
  shown even when linking it to the decision fails. `dhdr/consentSession`: current, superseded and closed sessions,
  another user's session refused; the request with the polling marker not counted as user
  activity by any of the three timers, and the same request without it counted by each.
- A `Patient-open` refused with a 4xx: with an earlier session under the same grant whose
  close was not sent or not acknowledged, that close sent once more and the open once
  more, and the earlier session's record corrected when the close is acknowledged; with no
  such session, or when refused again, the code and reason shown with Try again and
  Connect ONE ID; nothing repeated, and nothing claimed, when the time budget does not
  cover both calls (one more call fitting is not enough); the earlier close recorded as on
  its way while it is sent, and given back as it was when nothing was sent.
- Reply size: every DHDR search passing the 4 MiB limit; a reply over it shown as "narrow
  the search period" with no "try again", and logged with its reason.
- `DhdrPrivilegesUnitTest`: each constant seeded and granted in the migration.
- Time budget: the first call always runs; a later event starts only with two whole calls
  left and a repeat with one; `Patient-close` is not repeated when that would leave no
  time for the search; no call is given a timeout of its own; the longest call as the
  gateway configuration gives it equal to what the client applies.
- CMS client: a gender code CARLOS does not know sent as `unknown`, and a record with no
  gender reported as missing; message layout and resources against the profile's required elements; the
  language-change event sent only when the language has changed; a new grant given a new
  topic and `OH.userLogin`; every form of `rid`; replies with and without a body; logging.
- DHDR settings: a deadline outside 30 to 180 seconds and a minimum token life outside 90 to
  480 refused; enabling refused while the endpoint value is blank; the warning while the
  gateway read timeout is under 60 seconds.
- PDF: starts with `%PDF-`; header and footer text on every page; page count; record count; a
  missing confidentiality statement.
- Every action: privilege refusal, 405 on GET for POST routes with nothing else touched, 404
  outside Ontario, 404 when disabled for the clinical routes, patient-scope refusal, response
  shape, `NONE` after a direct response.
- Reconnect: the search answer saying whether the session holds an active ONE ID grant
  with an organisation, for a session opened with ONE ID, one that connected earlier, one
  that never did and one whose grant has ended; `dhdr/resume` rendering its page and
  reading nothing about a patient; a session opened with ONE ID using its reconnected
  grant once the first token has expired; the authority picker forwarding to the kept destination and to the account page
  when none is kept; DHDR reporting "not set up" while step-up mode is off.
- Consent session scope: a second session refused for the same user under a new grant and
  from a second browser session, including when the database refuses the second of two
  simultaneous requests; a second decision for one blocked search answered with the
  first; a session whose grant has been deleted still found, offered and, after eight
  hours, recorded as lapsed; the report showing an unvisited lapsed session as lapsed; a
  stale context-session row updated in place; the sequence stopping at its time budget.
- ONE ID extension: launch parameters parsed in both toolbar shapes and sealed, cleared with the
  access token at every site, `_profile` sent only with the gateway scopes, the new settings
  fields validated, `targetOrigin` refused outside the allowlist, error body retained only on
  request, `maxResponseBytesOverride` raising the limit and never past the ceiling, a reply
  over the limit carrying `RESPONSE_TOO_LARGE` and no body; `usableUntil` as the earliest
  of the grant's four limits; a viewlet-origin list with a malformed entry allowing no
  origin and logging the property's name, never its value; the
  existing loopback mTLS gateway conformance test is extended. The settings page is rendered
  and checked for the four gateway fields, because a binding test passes without them. A
  submitted empty resource-profile value clears the field, the stored JSON then has no such
  member, and the previous profile shape reads it.
- The organisation, with the gateway on: a connect naming the user's only organisation
  without asking; a connect naming the one the form asks for, in either notation, and
  refused before ONE ID is contacted when it is not the user's or the user has none; a
  user with several sent for identity only, with no gateway scopes and no `_profile`,
  then asked by CARLOS's picker, then sent again naming the choice, ending at the
  destination the connect asked for; the first trip's access token not kept; a sign-in
  with ONE ID never asking for the gateway's token, settling the organisation in CARLOS
  whatever the tokens say, and leaving the gateway closed until a connect; a profile with
  the broker as selection source refused when the gateway is enabled.
- The token's confirmation: the access token's claim first, the ID token's as fallback,
  the placeholder as none, a claim that is a list or empty text as none with no fallback,
  two different names refused; a token naming another organisation than the one asked
  for, or none, refused with a message of its own on the status page; a grant whose
  recorded token organisation is not the one selected refused by the gateway with its
  own reason and a signal to connect again, at the first check and again under the
  dispatch lock; the picker refusing another choice; step-up recording the token's
  organisation and the sealed launch context with the gateway on, and neither with it
  off; a connect whose form names no organisation naming the session's, a named one
  taking precedence, and no organisation named with the gateway off.
- The audience rule: a gateway-token request refused unless the access token names the
  gateway origin; an identity-only request with the gateway on accepted with and without
  it; a token naming it refused with the gateway off.
- Account, status and authority pages: the account page showing the grant in use only
  while it can be used, the friendly name, Connect ONE ID for a session opened with ONE
  ID that has no gateway token and for a connection whose token has expired, the notice
  while a choice is pending with no switch link beside it, and the switch link only for
  a user with several organisations; the picker serving the sign-in's grant when a
  later connection has ended or was abandoned past its limits, and no grant in a
  password session; the three status messages; a second authority row for the same
  organisation in the other notation refused, the Deactivate button, and a deactivation
  revoking that provider's grants, queuing only their tokens for revocation, and leaving
  a colleague's grant and held token for the same organisation as they were.
- Grant choice: a session holding a direct and a step-up grant for different organisations
  uses the step-up grant and never falls back to the other; a call is refused when the grant
  changes under the dispatch lock, without asking the user to connect again; `requireGrantId` refuses another grant; the picker's kept
  destination is used only for its own grant, expires, survives showing the picker, and is
  removed by every outcome of a submission and by an exception; the new
  profile field is absent from the JSON while empty and the previous profile shape still
  parses. A step-up grant waiting at the picker refuses gateway calls with its own reason
  while a live direct grant is present. With two grants in the session, logout and
  disconnect each end both, and the account page shows the step-up grant.

**Integration tests** (`@Tag("integration")`, H2): the four DHDR DAOs and two CMS DAOs,
including paged ordering where two rows share a timestamp. Each stores every mapped column
with a value of its own and reads it back. That alone would not catch two columns of one
type mapped to each other's fields, because the value returns through the same mapping. A
unit test, `DhdrEntitySchemaContractUnitTest`, therefore compares every entity with the
migration text (section 9): the set of columns, each type, length, nullability and default,
the unique keys, and the rule that every column is named after its field, which is what
rules a swap out. The DAO tests also store a second row against each unique key and expect
the refusal, and a unit test checks that the production persistence unit lists the package
of every DHDR, CMS and ONE ID entity, which the test context, scanning the whole tree, would
never notice. In CI the DAO tests also run on a MariaDB server, on a schema built from the entities;
that lane picks them up by name. The lane that runs DAO tests on the schema Flyway builds
takes its classes from a list in a workflow file, which this change does not edit (section
14), so the new DAO tests are not in it until a maintainer adds them.

**Firewall harness** (real nginx, ModSecurity and core rule set, no application): the prose
corpus and sample reasons accepted in the override reason; script injection in it refused;
other arguments of that route and other methods still inspected; replies carrying Java, SQL
and web-server error text delivered on the named routes at status 200 and blocked on any
other route, method, status or content type.

**Browser check:** `scripts/dhdr-playwright-checks.js`, in the style of the fax and login
checks. It intercepts the DHDR routes with fixture responses, so it needs no provincial
connection and no test hook in production code. It asserts the views, grouping, filter chips,
sort markers, a group's row, count and order under a filter, the consent prompt, the
self-closing refused and cancelled messages, the iframe
sandbox attributes, origin-checked message handling, the reload attempts, the
Content-Security-Policy header with its nonce, that the page closes on logout, and a console
free of errors other than the report-only policy notices the existing checks already filter.
One case serves the page with the packaged web server's report-only header and asserts that
the viewlet stays open; another frames an origin outside the policy and asserts the
attempt is counted as blocked. It also asserts the close reported when the window leaves
the page, with the viewlet open and before it has opened; the viewlet closed on the
picker's announcement and on a "superseded" answer to the 15-second check; the time left
on the ONE ID connection shown in the viewlet window; the inactivity notice, its warning
and **Stay signed in** sending a request without the polling marker; the fixed end of a
session opened with ONE ID shown with no button; and a superseded window reporting once.
It also asserts that a context request answered with a conflict while the step is open
ends and reports the step and says why, as does a second Continue answered with a
conflict, and that a report finding the step taken over says that instead; that a take-over
going on to the viewlet shows and says there what became of the other session's close,
keeps it through a blocked load, and says it again with the step's ending; that a take-over
answered with a conflict, whose report finds the step taken over, still says it; that a
take-over answered as taken over in turn says it with its report's answer; that a take-over
answered with another offer is still announced to the other windows; and that a take-over
held for an answer that was itself the report is not reported again.
For the reconnect it asserts the form carrying `returnDestination` and no organisation;
the note written by the page's own connect and by every Connect button, a consent step's
included; a trip to another origin and back ending on `dhdr/resume` and then on the
window's own patient with the kept period, with a second window open on another patient;
an old note, a missing one and a patient number that is not a whole number each ending
on the resume message; the connect made without being asked exactly once, the button
shown when the next search answers the same, and the record removed by any other answer;
and the button, never the automatic connect, in a session with no ONE ID grant and at a
consent step.

**Build and policy checks I will run before reporting anything as done:** compile and the unit
and integration suites for the touched packages; the encoder lint; the i18n parity check; the
Struts action validation script; the JSP policy tests; the reporting classification test; the
CDS export catalogue verifier; the Flyway order test; the security-object seed contract test;
the Surefire naming test; the FHIR JSON encoding policy test; the Playwright suite manifest
test; the encrypted-data inventory tests.

**Limits of what can be verified here.**

- This container ships JDK 21 and the project needs JDK 25. A Temurin JDK 25 is installed for
  the session, its checksum verified. With it the project compiles, and the 299 existing ONE ID
  unit tests pass before any change.
- Regenerating the schema contract needs a disposable MariaDB server. No container runtime is
  running here, and starting a MariaDB server installed inside this session was refused by the
  session's permission rules, twice; I did not work around that. The six tables and the two
  columns were instead added to `on.json` by a script that derives the rows from the
  migration's plain DDL. The script was checked by having it reproduce exactly the 298 rows
  the contract already holds for the twelve ONE ID tables of the previous migration. The
  result passes the contract tool's file check (migration digest and collation policy) and
  the export catalogue verifier, and the two dependent hashes were refreshed with the
  project's own tool. It has not been compared with a live database. CI's schema job does
  that; if it reports a difference, the file is regenerated from that job's database.
- The OSCAR 19 manifest integrity test needs the pinned `carlos-ctl` package. I will fetch it
  from its repository and run the test, and say so if that fails.
- Nothing here can exercise Ontario Health's systems. The firewall policy was exercised with
  the real engine (section 10), using the core rule set packaged for this container's
  distribution (3.3.5), not the release's own packages; CI runs the same harness on those.

---

## 16. Traceability to the OntarioMD requirements

### 16.1 DHDR requirements (all Mandatory)

| ID | Requirement | How it is met | Where |
|---|---|---|---|
| DHDR01.01 | Interface with DHDR using FHIR per the implementation guide | FHIR R4 search through the gateway; HAPI R4 parsing | `DhdrSearchService`, `DhdrBundleParser` |
| DHDR01.02 | Build the endpoint from the toolbar FHIR issuer and the DHDR endpoint; restrict who can change it | Issuer from the ONE ID launch context; endpoint value in settings; `_admin.dhdr.config` | `DhdrEndpointResolver`, `SaveDhdrSettings2Action` |
| DHDR02.01 | Search from the patient chart | Link in the medication module | `SearchDrug3.jsp`, `ViewDhdrHistory2Action` |
| DHDR02.02 | Populate search parameters from EMR data; never typed; never sent when mandatory data is missing; single-patient screen only | Ontario health card number and date of birth from `Demographic`; no input fields for them; refusal listing what is missing | `DhdrPatientIdentityLoader`, `DhdrSearchService` |
| DHDR02.03 | Search by days back (default 120), by range, or all; defaults for days and range changeable per clinic or user; a search never changes a default | Three period modes; clinic and user defaults covering both; separate save control | `DhdrSearchCommand`, `DhdrSearchDefaultResolver`, `SaveDhdrSearchDefault2Action` |
| DHDR02.04 | Tell the user when no records are returned | The suggested wording, also for an empty result with no outcome | `DhdrSearchService`, `DhdrMessages` |
| DHDR02.05 | Show the search period with the results | Period text in the result model, also with zero results; "All available events" shown as such | `DhdrSearchResultViewModelAssembler` |
| DHDR03.01 | Five views; total count on each; most recent first | Tabs with counts; in-place detail; server-side ordering | `history.jsp`, `dhdr-views.js` |
| DHDR03.02 | Identify the patient from both EMR and DHDR; flag differences; never update the EMR; no navigating away | Two-row identity card with markers on the same page; each event of a patient who differs is marked with that patient's details | `DhdrIdentityComparison`, `DhdrEventPatient` |
| DHDR03.03 | Disclaimer on summary and comparative views with a working link; never overlaying | Static banner above the views | `history.jsp` |
| DHDR03.04 | Filter by generic name, dispensed date, prescriber in all summary and comparative views; show and remove active filters; values pre-filled | Filter controls and chips on every tab | `DhdrFilterOptions`, `dhdr-views.js` |
| DHDR03.05 | Sort DHDR events and EMR records by generic name and dispensed date, both directions; show the active sort | Sort controls on both lists | `dhdr-views.js` |
| DHDR03.06 | One date format on all views | Single formatter | `DhdrDisplayDates` |
| DHDR04.01 | Summary view fields a to p, units, descending order, total | Section 5.3; only the prescriber phone column can be hidden | `DhdrDispenseEvent`, `DhdrEventRow` |
| DHDR04.02 | Group by generic name, strength and form; group shown as its most recent event; ordering; marker; count | Group key computed on the server; grouping, ordering, marker and count by the page, after filtering (section 5.3) | `DhdrBundleParser`, `dhdr-views.js` |
| DHDR04.03 | Groups collapsed by default; expand and collapse one or all | Page controls | `dhdr-views.js` |
| DHDR05.01 | Comparative view: EMR records beside DHDR events, distinguished, ungrouped, total | Two labelled cards; the DHDR side has the summary view's columns | `history.jsp` |
| DHDR05.02 | EMR medication fields a to j, most recent first | Section 5.3 | `DhdrEmrMedicationLoader`, `EmrMedicationRow` |
| DHDR05.03 | Show or hide DHDR events in the comparative view | Toggle | `dhdr-views.js` |
| DHDR06.01 | Detailed view fields a to h, from summary and comparative | In-place detail with every summary item and every detail item | `DhdrEventRow`, `dhdr-views.js` |
| DHDR07.01 | Pharmacy service summary fields a to h, descending order, total | Section 5.3; pharmacy name, pharmacist and fax can be hidden | `DhdrBundleParser`, `history.jsp` |
| DHDR07.02 | Group services by service type; marker; count | Group key computed on the server; grouping, marker and count by the page, after filtering | `DhdrBundleParser`, `dhdr-views.js` |
| DHDR07.03 | Collapsed by default; expand and collapse one or all | Page controls | `dhdr-views.js` |
| DHDR08.01 | Pharmacy service comparative view, distinguished, ungrouped | Two labelled cards; the DHDR side has the service summary view's columns | `history.jsp` |
| DHDR08.02 | Show or hide service events in the comparative view | Toggle | `dhdr-views.js` |
| DHDR09.01 | Take the PCOI endpoint from the toolbar by a configurable, restricted key; never hard-coded | Key in settings (default `PCOI_url`, matched case-insensitively) | `PcoiViewletLaunchResolver` |
| DHDR09.02 | Recognise a consent block | Section 5.4 | `DhdrOperationOutcomeParser` |
| DHDR09.03 | Show the mandated consent block message | Verbatim | `DhdrMessages` |
| DHDR09.04 | Offer Continue, Refuse, Cancel; record the reason | Prompt; an optional reason of up to 512 characters, recorded for Continue and Refuse | `RecordDhdrConsentDecision2Action`, `DhdrConsentOverrideService` |
| DHDR09.05 | Mandated refused and cancelled messages, shown briefly, closing on their own | Self-closing toast | `dhdr-consent-override.js` |
| DHDR10.01 | Send Organization, Location, Practitioner and Patient to CMS before the viewlet | Section 8; Location under the stated rule | `ContextManagementService` |
| DHDR10.02 | Send the consent change event before the viewlet | `OH.consentTargetChange` | `ContextManagementService` |
| DHDR10.03 | Present the PCOI viewlet | Modal iframe | `dhdr-consent-override.js` |
| DHDR10.04 | Support printing from the viewlet | The mandated sandbox, whose `allow-modals` permits the print dialog (section 10); to be confirmed in testing (section 3.3) | `history.jsp` |
| DHDR11.01 | Handle success and failure from the viewlet; no timely response | Section 6.3 | `PcoiViewletMessageParser`, `RecordDhdrViewletOutcome2Action` |
| DHDR11.02 | Re-submit the search automatically after the override | Stored period re-run on the server after every outcome the viewlet returns, and when it returns none. When the ONE ID token ran out while the viewlet was open, the re-run follows the user's reconnect (section 6.5). | `DhdrConsentOverrideService` |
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
| OAG01.02, OAG01.03 | Met by the ONE ID foundation, checked in its code: the client ID has no default, and a profile cannot be validated or activated without it or without a signing key alias; the settings need `_admin.oneid.config`; every save, validation and activation is audited. Not changed here. |
| OAG01.04 | The foundation takes Ontario Health's signing keys from a pinned key-set address, not a stored key field. Whether that satisfies the wording is a ONE ID conformance question, not changed here. |
| OAG01.05 | Partly met: expiry is detected and an expired token is never used. Renewal is absent by design (decision D11). |
| OAG02.01 | Completed here: toolbar values are captured and used; no endpoint is hard-coded. |
| OAG02.02 | Service label and endpoint value in `dhdr_config`, restricted to `_admin.dhdr.config`. |
| OAG02.03, OAG03.02 | The gateway profile's timeout is the wait for DHDR calls, CMS calls and the viewlet load; a warning when no response arrives. |
| OAG03.01 | Gateway response codes identified and reported (section 12). |
| OAG04.01 | A new `X-Request-Id` for every call, logged, and visible on the transaction log page for both DHDR and CMS calls. The foundation's own gateway log page lists them too. |
| OAG04.02 | The foundation's gateway log has every item except the client ID (item c). `dhdr_transaction_log` and `cms_context_log` record it for the calls this change makes. |
| SSO01.01 | Changed here. A sign-in with ONE ID no longer asks for the gateway's token, because a sign-in cannot name an organisation (SSO03.01, section 7). The attempt to authenticate to the EHR service is made at the first use of DHDR: the page of a session that has already authenticated with ONE ID connects without being asked, naming the session's organisation, and the user enters nothing (section 6.5). Section 3.3, item 13, gives the reading put to OntarioMD. |
| SSO01.04 | A user signed in with the CARLOS password can open DHDR as any other user can. Such a session is shown **Connect ONE ID** and goes to ONE ID only when the user presses it, without being logged out (section 6.5). |
| SSO01.02, SSO01.03, SSO01.05 to SSO01.07, SSO02, SSO05, SSO06 | The foundation's subject: sign-in, linking an account, errors and logging. Not changed here, except that three refusals now have a message of their own on the status page (SSO05.01, section 7). |
| SSO03.01 | Organisations and their friendly names are kept on `admin/oneId/uao`, restricted to `_admin.oneid.config`. Corrected here: one organisation can no longer be entered twice for a user in the two notations, and a row can be deactivated from the page. Ontario Health's picker is never used: no request for a health service leaves CARLOS without naming the organisation (section 7). |
| SSO03.02 | None, one or several organisations for each user, on the same page. |
| SSO03.03 | Changed here (section 7). With one organisation it is taken without a prompt. With several, CARLOS's picker asks, showing the friendly name and the identifier; before this change, with the gateway on, ONE ID's picker would have asked. With none, nothing is preselected; section 3.3, item 12, gives the reading put to OntarioMD. |
| SSO03.04 | Changed here. Every request for the gateway's token names the user's organisation, and the token must confirm it before the gateway is used. A user with none is refused before ONE ID or the gateway is contacted. The gateway scopes are sent with that request. |
| SSO03.05 | Changed here. The ONE ID account page shows the organisation in use with its friendly name and, only for a user with several, a link to CARLOS's picker. A switch is a new request to ONE ID naming the choice; the user is not logged out. |
| SSO04.01 | Changed here: logout ends every ONE ID grant the session holds and uses the grant in use for ONE ID's end-session request (section 7). |
| SSO04.02 | The foundation's logout broadcast closes CARLOS windows; the DHDR page and its viewlet close with them (VF03.02). Not changed here. |
| VF01.01, VF01.03 | The PCOI viewlet is used; its address comes from the toolbar. |
| VF02.01, VF02.02 | Rendered in the browser; `appLanguage` set from the user's current language, and updated with `OH.languageChange` when it has changed since it was last sent; English when the viewlet does not support the language. |
| VF03.02 | The viewlet lives inside a CARLOS page, which the existing logout broadcast closes. The browser check asserts this. |
| VF04.01, VF04.02 | Success and failure identified; failure shown to the user. CARLOS waits for the viewlet's result and does not time the viewlet. The user's CARLOS session can still end for inactivity while it is open; the window says when, with a button to stay signed in (section 6.4). |
| VF05.01 | Load confirmation, three attempts, then the user is told and the operation is cancelled (section 6.4). |
| VF06.01 | `dhdr_viewlet_attempt`, one row per attempt. |
| CM01.02 | CMS endpoint from the toolbar. |
| CM02.01 to CM02.03, CM03.01 | Section 8: what each event carries, when it is sent, and that the organisation is always included. |
| CM04.01 | The topic is created by `createHubTopic` before any context is set. |
| CM05.01, CM08.01, CM08.02 | Wait for acknowledgement for the gateway timeout period; an event that gets no answer or a 5xx is tried again, up to three attempts in total, and a 5xx carrying a CMS error is then reported as the service's answer; manual retry; missing data named and nothing submitted. |
| CM06.01, CM06.02 | A control, with a notice: one consent session per user, across grants and browsers (decision D13). A second cannot start until the user has been told that another is open and has chosen to close it; the other window then closes at once in the same browser and within 15 seconds in another, unless it cannot reach CARLOS. On that reading the switch of CM06.02 is not required; section 3.3 lists the reading for conformance testing. |
| CM06.03 | `Patient-close` for every consent session whose `Patient-open` was sent, also when the sequence stops before the viewlet opens, when the window is closed, and, by the superseded window itself, after a take-over from another browser. Not possible, and recorded as not sent, when the ONE ID token has expired (a viewlet session longer than the token's remaining life, section 6.5), when the grant has been replaced in the session that opened the consent session, or when no page reports (section 6.2). |
| CM07.01 | `cms_context_log`, including messages CARLOS itself issued. |
| VF01.02, VF03.01, CM01.01 | Mandatory in the connectivity specification; not in this change (section 1). |

---

## 17. Delivery sequence

Each step is one commit that compiles and passes its own tests.

1. **Persistence:** migration, entities, DAOs, DAO tests, and every file in section 14 that
   concerns the schema. This comes first because the one migration also adds the grant's two
   new columns, so both new fields of the grant, the readiness check and the encrypted-data
   probe go here.
2. **ONE ID extension:** the rest of section 7, with its tests.
3. **Search core:** settings, availability, endpoint, request composition, parsers, gateway
   wrapper, search service, transaction log.
4. **Search presentation:** assemblers, view models, the page, the search action, the views,
   notices, print.
5. **Consent override:** `integration.cms`, PCOI launch and message handling, the consent and
   viewlet actions, the page script, and the firewall rules for the clinical routes with
   their harness cases.
6. **Administration and prescribing screen:** settings, consent report, transaction log, admin
   menu, per-user default, coverage links, language bundles, and the firewall reply rules
   for the transaction log and the consent report (GET and POST). A repository test refuses a firewall rule that names
   a route which is not yet an action, so each rule arrives with its route.
7. **Documentation and browser check**, then the full verification run.

I will push to `claude/nifty-mccarthy-u1extw` and open no pull request unless you ask for one.

---

## 18. Risks and limits

| Risk or limit | Mitigation |
|---|---|
| A protocol detail in section 3.3 differs in Ontario Health's test environment | Each is confined to one class and one fixture set. |
| The ONE ID extension touches security-critical code | No check a token or grant must pass is removed or loosened, and one is added. Two defects are corrected, in which grant the gateway uses and in how a grant's organisation is chosen, with tests for both sign-in types, for a session holding two grants and for a user with two organisations; the stored values share the access token's lifetime; conformance tests extended. |
| A 10-minute token means frequent reconnects | The reconnect returns the user to the pending search in the same window (section 6.5). A session that has already been to ONE ID makes it without being asked, so while ONE ID still has the user's session the search simply takes a moment longer; otherwise the user signs in to ONE ID again. Renewal is decision D11. |
| A session opened with ONE ID ends about ten minutes after sign-in | The foundation's rule before this change, not altered here (section 7): the session ends at the earliest of the ID token's expiry, the sign-in plus `expires_in` and the sign-in plus the maximum grant lifetime, and `expires_in` is the ten-minute life of the access token. Such a user is signed out in the middle of work, DHDR included; the viewlet window shows the time (section 6.4). A session opened with a password is not affected. Changing what bounds a ONE ID session is a decision about the foundation, and yours. |
| The waiting search is kept by the browser window | A patient number, a period and the time, in `sessionStorage`; nothing else, and the server trusts none of it (section 10). If a browser does not keep it across the trip to ONE ID, the user sees "ONE ID is connected; reopen DHDR from the chart" and nothing is lost but a click. The browser check asserts that it is kept. |
| DHDR depends on ONE ID step-up mode | Without it nobody can reconnect, and a password session can never connect. Until it is on, the DHDR page and the settings page both say that DHDR is not set up and why. |
| The viewlet reports its outcome through the browser | Treated as a hint; the re-query decides. |
| Patient context can outlive the consent step | Two causes. A viewlet session longer than the ONE ID token's remaining life: the close cannot be sent, and the context stays at Ontario Health until it is cleared there, eight hours at most. The default minimum token life leaves five minutes, the window shows the time left, and how often real overrides take longer is to be measured in conformance testing; token renewal (decision D11) is the remedy if it is often. And a page that never reports, after a crash, a lost connection or a logout: the context stays until the user agrees to close it at the next consent override, or lapses the same way. Both are recorded and stated in the documentation. |
| With the gateway on, connecting changes for every user | A session opened with ONE ID no longer holds a gateway token from sign-in: the first use of DHDR needs one more trip to ONE ID, which the DHDR page makes without being asked and which shows the user nothing while ONE ID still has their session. Any other gateway service would need its own "Connect ONE ID". A user with several organisations is asked by CARLOS's picker and makes two trips to ONE ID on a connect that names none. Both follow from SSO03.01: the choice must be made in CARLOS, and a sign-in cannot name an organisation. A reconnect names the organisation already in use and is one trip. Unchanged with the gateway off. |
| A registration that used the broker as the selection source cannot enable the gateway | The validator refuses it and says why. The default is CARLOS's own picker, and the settings page offers no other. |
| The user is signed out for inactivity while filling in the viewlet | Fifteen minutes by default for a session opened with ONE ID, sixty for a password session. The viewlet window shows the time and a **Stay signed in** button from the start, and warns two minutes before (section 6.4). If it happens the override may still have reached DHDR; the patient context is left open and is offered for closing at the next override, or lapses in eight hours. |
| A page with a consent step open polls every 15 seconds | One indexed read per poll, only while a step is open; the request is marked as the page's own, so it does not keep an idle session alive. A session that has gone idle is ended on the next poll, as on any request. |
| Location cannot be determined for a user at several sites | Left out, as the specifications allow when it matches the organisation; stated in the documentation. |
| Large histories | Page size, event limit and deadline are bounded and configurable, and reaching the event limit or the deadline is always shown as partial results. One page of the reply is accepted up to 4 MiB, the most the gateway client allows; a larger page is refused with its own message and the advice to narrow the period, and a smaller page size is the administrator's remedy (sections 12 and 13). |
| The legacy prescribing page is fragile | One placeholder and one script; no change to its existing logic; its policy counts do not move. |
| The schema contract's new rows were derived, not exported from a database | The derivation reproduces the existing ONE ID rows exactly; CI's schema job compares the file with a real database (section 15). |
| The firewall refuses or cuts off DHDR traffic on a packaged install | Measured with the real engine; one request rule and narrowly keyed reply rules, each pinned by harness cases (section 10). |
| The viewlet navigates the frame through an origin the page does not allow | The ONE ID origin is allowed by default; a blocked frame is reported, counted as a failed attempt and recorded with its origin (sections 6.4, 9 and 10). |
| A silent context service makes the user wait | Each attempt waits the gateway timeout period, as OntarioMD requires, so a silent CMS takes minutes to report. The page shows the wait, the request is bounded at 240 seconds, and the user can retry (section 6.2). |
| After an organisation switch CARLOS starts a new context topic where the developer guide describes an organisation-change event | Listed for conformance testing (section 3.3). If Ontario Health requires the event, a topic would have to be carried from one grant to the next, which is a ONE ID foundation change. |
| Going back to the previous release after DHDR is configured | The previous release cannot read a profile that names a resource profile; the operator guide gives the steps (section 7). |
