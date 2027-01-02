<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Spring Security's web part in CARLOS EMR: the design

> Written on 31 December 2026 from the sources of `release/2026.08` at 9b8a4759cbe, nothing built yet. Somebody else read it twice: no critical or important point is open, six small ones are at the end of [spring-security-recording.md](spring-security-recording.md). Read `spring-security.md` first. "Our line" is this branch. `golden` means the recorded answers of today's version; none exist yet, and no step begins before its cases are recorded. Where the design names `found.md`: these points are with the owner and are not needed to build.

## What the builder of each step needs

One page. The reasons and the details are in sections 2 to 7, the licence of each new file in section 10.

- **Before a step**: its golden rows exist, recorded against the unchanged code of our line. They are named by *area: case* of the recorder (one file for each area in `security/golden`) and by the row of `security/record-also.md`. Without them the step does not begin.
- **Pin first** = tests that are written first and are green against the **old** code; they stay unchanged. **Red first** = tests of what is new: they fail until the step is done. The tests that exist and must stay green are in section 7.
- **After a step**: the whole recording once more, not only the rows named here. Nothing may differ but the numbers of 9.1 that the step names.

Paths: `B` = `src/main/java/io/github/carlos_emr/carlos`, `sec*` = `B/app/security`, `auth*` = `B/login/auth`, `oneid*` = `B/integration/oneid/service`.

**Step 1: the chain stands and carries today's filters** (sections 2, 3.1; differences: none)

| | |
|---|---|
| New files | `sec*/WebSecurityConfiguration`, `AddressMatcher`, `ContainerFilterMember`, `CanonicalHttpFirewall`, `RequestRefusal`, `ServletAccess`, `package-info`; `src/test/resources/security/filter-chains.tsv` |
| Changed, deleted | `pom.xml`, `dependencies-lock.json`, `.mvn/checksums/checksums.sha512`; `web.xml` (filters 6 to 30 go), `applicationContext.xml`, `log4j2.xml`. Deleted: `B/app/CanonicalRequestPathFilter` |
| Pin first | `FilterOrderTraceTomcatIntegrationTest` |
| Red first | `SecurityChainMembersUnitTest`, `AddressMatcherTomcatIntegrationTest`, `CanonicalHttpFirewallUnitTest`, `ServletAccessUnitTest`, five more names in `SpringRequestLoggingUnitTest` |
| Golden rows | *paths* (3 cases), *methods*, *forwarded*, *rate limit* (3), *headers* (5), *sessions: what a request without a session is told*, *REST*, *SOAP*, *OAuth 1.0a*, *SMART*, *mobile*; G1 to G3 |

**Step 2: headers** (section 6; differences: none)

| | |
|---|---|
| New files | `sec*/headers/AnswerHeaders`, `ContentSecurityPolicyBaseline`, `CachePolicyHeaderWriter`, `AnswerHeaderGuardFilter` |
| Changed, deleted | `WebSecurityConfiguration`, `RequestRefusal`, `web.xml` (filters 2 and 3 go), `B/app/RateLimitFilter`, `B/mobile/MobileStaff` (constants). Deleted: `CrossOriginOpenerPolicyFilter`, `ResponseDefaultsFilter`, `ResponseDefaultsFilterResponseWrapper` in `B/utility` |
| Pin first | `AnswerHeadersTest`, with the error pages of 6.3 |
| Red first | `AnswerHeaderGuardFilterUnitTest`, `CachePolicyHeaderWriterUnitTest` |
| Golden rows | *headers* (5), *rate limit* (3), the headers of every other case; G4, G5 |

**Step 3: sessions, liveness, sign-out** (sections 3.1, 4; differences 1 and 8)

| | |
|---|---|
| New files | `sec*/SessionUserContextRepository`, `PublicAddresses`, `DeclaredAccess`, `SignInEntryPoint`, `AccountLivenessFilter`, `SessionIdleFilter` |
| Changed, deleted | `WebSecurityConfiguration`; `B/utility/LoggedInUserFilter`; `B/login/LogoutController`: one statement, the call of Spring's `SecurityContextLogoutHandler`; the callers of the lists of `LoginFilter`. Deleted: `B/sec/LoginFilter` |
| Pin first | `AddressAccessMatrixTomcatIntegrationTest`; the order of the sign-out (section 4) in `LogoutControllerUnitTest` |
| Red first | `SessionUserContextRepositoryUnitTest`, `SecurityHolderTomcatIntegrationTest`, `AccountLivenessFilterUnitTest` (with a token manager of the test tree), `SessionIdleFilterUnitTest`; in `LogoutControllerUnitTest`: the holder is empty and everything behind act 4 still happens |
| Golden rows | *sessions* (all), *waiting* (3), *paths*, *headers*, *REST*, *ONE ID: connecting a session, and its end*; B1, B2, C14 to C17, G6 |

**Step 4: forged requests** (section 5; differences 2 to 5 and 8 to 11)

| | |
|---|---|
| New files | `sec*/SingleContentTypeFilter`; `sec*/csrf/SessionCsrfTokenRepository`, `CsrfTokenShape`, `CsrfTokens`, `HeaderOrFieldTokenHandler`, `CsrfProtectedRequests`, `UploadGateFilter`, `UploadLengthFilter`, `CsrfRefusalHandler`, `CsrfScriptController`, `CsrfScriptGate`; `WEB-INF/csrf-token.tld` |
| Changed, deleted | the list in section 7, step 4 (five classes, the taglib line of 31 JSPs, `CsrfGuardScriptInjectionFilter`, `log4j2.xml`, `web.xml`, `pom.xml`, `NOTICE.md`, `check-clinical-policy.py`). Deleted: `CarlosCsrfGuardFilter`, `CsrfGuardScriptSessionGateFilter`, `Owasp.CsrfGuard.properties`, three libraries. **Not touched**: `carlos-csrfguard.js` |
| Pin first | `CsrfDecisionTomcatIntegrationTest`; the recorded text of `/csrfguard` |
| Red first | `SessionCsrfTokenRepositoryUnitTest`, `HeaderOrFieldTokenHandlerUnitTest`, `CsrfTokenShapeUnitTest`, `SingleContentTypeFilterUnitTest`, `UploadGateTomcatIntegrationTest`, `CsrfRefusalHandlerUnitTest`, `CsrfScriptControllerUnitTest` |
| Golden rows | *forged requests* (all), *methods*, *sessions: a person changes the own password and PIN*, *REST*, *OAuth 1.0a*, *mobile*, *SMART*; G7 to G10. For G7 and G10 the release and our line differ already: compare with our line |

**Step 5: sign-in, second factor, ONE ID** (sections 3.2 to 3.7; differences 6 and 7)

| | |
|---|---|
| New files | `auth*/PasswordAndPinToken`, `SecondFactorToken`, `NewPasswordToken`, `OneIdProofToken`, `ProvenSignIn`, `SignInDetails`, `PasswordAndPinProvider`, `SecondFactorProvider`, `NewPasswordProvider`, `SignInRules`, `SignInPolicy`, `SignInSessionStrategy`, `SignInAnswers` and the exceptions of 3.4; `oneid*/OneIdProofProvider` |
| Changed, deleted | `B/login/Login2Action`, `oneid*/OneIdDirectLoginService`, `3rdpartyLogin.jsp`. Nothing is deleted. The classes that must not change are listed in section 7 |
| Pin first | `SignInTransitionTableIntegrationTest` (3.4), `SignInSwitchesIntegrationTest` (3.2), `OneIdProofOrderIntegrationTest` (3.5) |
| Red first | **`OneIdSignInRefusalIntegrationTest`** (no grant is left `PENDING_…` after a refusal inside the transaction), **`SignInRulesUnitTest`** (`fulfilled(grant)` itself demands `DIRECT_LOGIN` and `PENDING_UAO`), `SignInPolicyUnitTest`, `SignInSessionStrategyUnitTest`, one test for each of the four providers, `SignInTokenUnitTest`, `SignInAnswersUnitTest`, `SignInArchitectureUnitTest` |
| Golden rows | *sign-in*, *address lock*, *agreement*, *forced change*, *second factor*, *waiting*, *parallel*, *sessions*, *ONE ID*, *mobile*, *SOAP*, *OAuth 1.0a: the whole way* (all cases of each); A, B, C, D, E, F and R1 to R7. Not recorded, only in the pinned test: rows 6, 11, 12, 16, 20 and 30 |

Base of all statements: the newest release (Struts) at 9b8a4759cb, and our Spring MVC line (`join2`, and `m2` with the release merged in). Where
both differ, the text says so. Spring Security is 7.1.3; statements about it come from its sources and from small programs run on an embedded
Tomcat 11.0.29 (section 11), not from memory. `B` = `src/main/java/io/github/carlos_emr/carlos`.

Words: **chain** = one `SecurityFilterChain`; **member** = a filter inside a chain; **the proxy** = Spring's `FilterChainProxy`, the bean
`springSecurityFilterChain`; **old attributes** = the session attributes that hundreds of classes read (`user`, `providers`, `loggedInSecurity`, ...);
**address** = the path below the context as the container maps it (`ContainerRequestPath.of(request)`).

## 0. The shape on one page

1. `web.xml` keeps three filters in front (the one that replaces error bodies, the one that finds the address of the client, the rate limit), then the proxy for `/*` (dispatchers REQUEST, ERROR, ASYNC), then four
   mappings for forwards only (they change pages on their way out). Everything else that is a filter today becomes a member of a chain, or goes.
2. The proxy holds six chains. They are chosen by dispatcher and address. The last one matches everything, so no request passes without a chain.
   What nobody has declared is refused by an `AuthorizationFilter`, and a servlet that is mapped but not declared stops the start.
3. **One stored state, not two.** The signed-in state stays what it is: the old attributes, written at the one place that writes them today
   (`PrimarySessionCompletionService`). A small `SecurityContextRepository` reads the `Authentication` out of them. There is no second copy that could
   contradict them, and nothing a class sets or removes in the session can leave Spring Security with another opinion.
4. Sign-in stays on its pages and addresses. The controllers build a token, ask one `AuthenticationManager` with four providers of our own, and hand a
   complete result to a `SessionAuthenticationStrategy` that calls `PrimarySessionCompletionService`. This is the form that the reference describes for
   Spring MVC controllers ("Storing the Authentication manually"). An unfinished sign-in never becomes a `SecurityContext`. Which step comes next is decided at one place, from the account, from what is proven and from the
   switches of the clinic (section 3.2).
5. `CsrfFilter` checks with a repository, a request handler and a matcher of ours, each a few lines. Name, shape, places and exemptions of the token
   stay. OWASP CSRFGuard leaves the WAR; its patched client script stays, served by CARLOS.
6. The headers come from `HeaderWriter`s, written **at the start** and guarded, not at commit. Section 6 says why the default loses headers here.
7. Five steps, each shippable. No step changes the database, a stored secret, an address, a cookie or a setting in `carlos.properties`, so the way back
   is always the previous package.

What stays ours, because Spring has nothing that does it: reservation of an attempt before the hash, the liveness check, the immediate end of sessions
and tokens after a change of a credential, the two inactivity rules, the ONE ID grant, the rules about writes by GET, and every outside protocol.

## 1. Inventory: the filters of today

The brief speaks of 31 mappings. Counted in `web.xml`: the release has **33**, `join2` and `m2` have **30**. The three that only the release has are
`struts2-prepare`, `struts2-execute` and `SectionRootCompatibilityFilter`; they went with Struts. The table has the 30 of our line, in their order.

Dispatchers: R request, F forward, E error, A async. "Member" = joins the chain. "Step" = when its final state is reached (step 1 makes every "member"
row a member with its class unchanged).

| # | Filter (class below `B`) | Mapping, dispatchers | What it does, and why at this place | Settings | Future |
|---|---|---|---|---|---|
| 1 | ResponseSanitizationFilter (`utility`) | `/*` R E | Outermost: catches what escapes, and replaces error bodies that show Java internals with a page and an incident number. Must see the final body. | `response.sanitization.enabled`, `response.sanitization.ws.buffer.bytes`, `DISPLAY_ERROR` | **Stays** in `web.xml`, first. Works on bodies; Spring Security has nothing for that. |
| 2 | CrossOriginOpenerPolicyFilter (`utility`) | `/*` R F E A | `Cross-Origin-Opener-Policy`, again after `reset()` | none | **Replaced**, step 2: header writer |
| 3 | ResponseDefaultsFilter (`utility`) | `/*` R E | Encoding, caching, all fixed security headers, base CSP and its intersection with a stricter CSP of a page. Early, so that refusals of later filters have the headers. | init: `setEncoding`, `encoding`, `setNoCache`, `noCacheEndings`, `forceStrongETag`, `warnCharsetCacheChange` | **Replaced**, step 2: header writers and `AnswerHeaderGuardFilter`; the encoding of request and answer stays in the guard |
| 4 | XforwardHeader (`app`) | `/*` R | Client address, scheme, host and port from headers, only from trusted direct peers. Before everything that uses the address. | `WAF_TRUSTED_PROXY_IPS`, `WAF_TRUSTED_PROXY_CIDRS` | **Stays** in `web.xml`, before the proxy: the firewall logs the address of the client (2.1) |
| 5 | RateLimitFilter (`app`) | `/*` R | 429 with `Retry-After`. Needs 4. | `WAF_RATE_LIMIT_*` | **Stays** in `web.xml`, before the proxy: it also limits floods of malformed addresses. From step 2 on it calls the header writers before it answers 429 |
| 6 | CanonicalRequestPath (`app`) | `/*` R | 400 for addresses with two readings. Before every decision by address. | none | **Replaced**, step 1: the rule becomes the `HttpFirewall` of the proxy, which runs before a chain is chosen (section 2.4) |
| 7 | monitoring (`app/CarlosMonitoringFilter`, JavaMelody) | `/*` R A | Measures; `/monitoring` only from loopback without forwarding headers | init of JavaMelody | **Member** |
| 8 | DbConnectionFilter (`utility`) | `/*` R | Releases legacy database connections at the end. Must enclose everything that uses the database. | none | **Member**, before the first member that can use the database |
| 9 | mobileProtocol (`mobile/MobileProtocol`) | `/.well-known/oauth-authorization-server`, `/oauth2/authorize`, `/oauth2/token`, `/mobile/v1/*` R | Answers itself: mobile OAuth 2 with DPoP | `mobile.*` | **Chain of its own** (`mobile`) |
| 10 | fhirSmartProtocol (`integration/smart/web`) | `/fhir/r4/*` R | Answers itself: SMART on FHIR | SMART settings | **Chain of its own** (`fhir`) |
| 11 | RootEntryRedirectFilter (`login`) | `/*` R | The root and `/index` show the sign-in page; 405 for other methods, also on `/forcepasswordreset` and `/logoutPage` | none | **Member** of `pages` |
| 12 | OneIdProtocolBoundaryFilter (`integration/oneid/filter`) | `/*` R (acts on `/oneid/*`, any case) | Takes foreign parameters out, forbids sessions on callbacks, limits bodies. Before 13, because it wraps the request that 13 reads. | ONE ID profile | **Member** of `pages` |
| 13 | CSRFGuard (`app/CarlosCsrfGuardFilter`) | `/*` R | Token check; before that the limits on multipart bodies | `Owasp.CsrfGuard.properties` | **Replaced**, step 4: `SingleContentTypeFilter` (also for `/ws/*`), `UploadGateFilter`, `CsrfFilter`, `UploadLengthFilter` |
| 14 | CsrfGuardScriptInjectionFilter (`app`) | `/*` F | Puts the script tag into forwarded pages. Its capture also keeps large forwarded pages whole. | none | **Stays** in `web.xml` on F (Spring Security does not touch bodies); asks the new token source from step 4 |
| 15 | LogoutBroadcastFilter (`app`) | `/*` R F | Adds the script that tells other windows about a sign-out | init `exclusions` | R: **member** at this place. F: **stays** in `web.xml` |
| 16 | HttpMethodGuardFilter (`app`) | `/*` R | 405 for a write asked for with GET or HEAD | init `allowList` | **Member** of `pages` and `services` |
| 17 | LoginFilter (`sec`) | `/*` R | (a) optional token manager, (b) liveness, (c) signed in or public, (d) inactivity | `INACTIVITY_LIMIT_MINS`, `sec.token.manager` | **Replaced**, step 3: (a, b) `AccountLivenessFilter`, (c) `AuthorizationFilter` with `ExceptionTranslationFilter`, (d) `SessionIdleFilter` |
| 18 | CdsImportMaintenanceFilter (`demographic/cdsimport/web`) | `/*` R F A | 503 while an import blocks clinical work. Behind 17 and before anything that reads clinical data. | CDS settings | R: **member**. F: **stays** in `web.xml` |
| 19 | OneIdGrantEnforcementFilter (`integration/oneid/filter`) | `/*` R | A session that began with ONE ID needs a live grant | ONE ID profile | **Member** |
| 20 | UserActivityFilter (`utility`) | `/*` R | Ends a session that nobody uses, with one audit row | session timeout of `web.xml` | **Member** |
| 21 | LegacyPageRedirectFilter (`app`) | `/*` R | Closed list of old `.jsp` addresses that installed eForms ask for | none | **Member** of `pages` |
| 22 | CarlosRxFilter (`carlosrx`) | `/carlosrx/*` R F | 403 unless the new prescription screen is on; gives it its own view of the session | Rx settings | R: **member** at this place (the switch of a feature; it wraps the session). F: **stays** in `web.xml` |
| 23 | LoggedInUserFilter (`utility`) | `/*` R | Builds `LoggedInInfo` for this request out of the old attributes | none | **Member**; from step 3 it also puts the fresh `LoggedInInfo` into the context of the request |
| 24 | nativeFormAddresses (`form/engine/web/NativeFormAddressFilter`) | `/*` R | Old addresses of paper forms that the form engine shows today | none | **Member** of `pages` |
| 25 | mobileStaff (`mobile/MobileStaff`) | `/oauth2/consent`, `/admin/mobile` R | Two pages that answer themselves; they need a signed-in user and check the token themselves | `mobile.*` | **Member** of `pages`; its token check asks the new token source |
| 26 | fhirSmartAuthorize (`integration/smart/web`) | `/smart/consent` R | The same for SMART | SMART settings | **Member** of `pages`; as 25 |
| 27 | ChartProgramContextFilter (`casemgmt/common`) | `/*` R | Binds a chart request to the program its page was opened with | none | **Member**; needs 23 |
| 28 | WebServiceSessionInvalidatingFilter (`webserv`) | `/ws/*` R | Ends a session that a machine request has created; not for `/ws/rs`, `/ws/oauth`, `/ws/services` | none | **Member** of `services`; goes on asking for its addresses itself |
| 29 | PrivacyStatementAppendingFilter (`commn/printing`) | `/*` R | Privacy statement in HTML that does not come from the page servlet | init `exclusions` | **Member**, the last one; changes content |
| 30 | CsrfGuardScriptSessionGate (`app`) | `/csrfguard` R | No token for somebody who has not begun to sign in | none | **Joined**, step 4: a rule of the page that serves the script |

**Result:** 30 mappings become 8 in `web.xml`: numbers 1 (R E), 4 and 5 (R), the proxy (R E A), and behind it, for forwards only and in today's order,
CsrfGuardScriptInjection, LogoutBroadcast, CdsImportMaintenance and CarlosRx.

The rule for a filter that works on requests and on forwards (15, 18, 22): on R it is a member at its old place, on F it keeps a mapping. Both are the
same bean (`DelegatingFilterProxy`; who starts it: 2.7). So no pair of filters changes its order in step 1: 1 to 5 stand in front of the proxy as today, its firewall is number 6, the members are the rest.

**Three facts** that decide much of what follows:

- **Asynchronous requests are impossible today.** Only 2 and 7 are marked `async-supported`; with any other filter in the way Tomcat refuses
  `startAsync()` (tried), and no class of CARLOS calls it. The design keeps it so: the proxy is not marked, and the ASYNC chain refuses.
- **A page is a forward.** Every page comes from the page servlet by a forward to a JSP below `WEB-INF`. The proxy does not run on forwards. Rights are
  asked by the page servlet, which runs again when a handler answers with `forward:/address`; a forward to a JSP asks nothing, today and tomorrow.
- **Sessions do not survive a restart** (`<Manager pathname=""/>`). Nothing that is stored in a session needs to be readable by another version.

## 2. The chains

### 2.1 Where the proxy stands

```
web.xml, outer to inner
  ResponseSanitizationFilter      REQUEST ERROR
  XforwardHeaderFilter            REQUEST                  as today; not Spring's
  RateLimitFilter                 REQUEST                  as today
  springSecurityFilterChain       REQUEST ERROR ASYNC      DelegatingFilterProxy, not async-supported
  CsrfGuardScriptInjectionFilter  FORWARD
  LogoutBroadcastFilter           FORWARD                  bean, also a member on REQUEST
  CdsImportMaintenanceFilter      FORWARD                  bean, also a member on REQUEST
  CarlosRxFilter   /carlosrx/*    FORWARD                  bean, also a member on REQUEST
```

The proxy stands early, not behind the other filters, for three reasons: the answers 400, 403, 413 and 503 of the members need the same headers as every
other answer; the order of all decisions then stands in one Java class instead of half in XML; and the firewall of the proxy has to run before anything
that decides by address.

**Two filters stay in front of it: the client address (4) and the rate limit (5).** The firewall refuses before a chain is chosen. Behind it, both would come too late: the refusal of a malformed address would be logged with the
address of the proxy server where Tomcat has no `RemoteIpValve`, and a flood of malformed addresses, each of which writes a line and draws the error page, would no longer be limited. In front of it the order 4, 5, 6 is exactly that of
today. Both read no parameter (checked), so the encoding of the request is still set in time. Until step 2 the filters 2 and 3 also stay where they are, in front of 4.

The proxy is **not** mapped on FORWARD and INCLUDE. The `SecurityContext` of the outer request is still in the holder during a forward, the checks have
been made for the outer address, and a forward to another *address* passes the page servlet, whose `AccessInterceptor` asks again for the right of that
handler. Mapping it on FORWARD would check each page twice and would refuse `/WEB-INF/jsp/...`, which no list of addresses can declare.

The Spring beans are in the root context (`ContextLoaderListener` of CARLOS), so that REST, SOAP, plain servlets and pages share them. Tried: Java
configuration with `@EnableWebSecurity` starts in a root context without Spring MVC. Its `WebMvcSecurityConfiguration` is a `WebMvcConfigurer` that no
one collects there, because the page servlet lists its resolvers by hand; it must not be imported into the page servlet's context.

### 2.2 The six chains, in the order in which the proxy asks them

| # | Name | Matcher | Session | Token check | Who is let in | Today's filters that never ran here |
|---|---|---|---|---|---|---|
| 1 | `errors` | dispatcher ERROR | reads | no | everybody; it only shows the error page | all but 1, 2, 3 |
| 2 | `async` | dispatcher ASYNC | no | no | nobody (`denyAll`); see 2.6 | |
| 3 | `mobile` | `/.well-known/oauth-authorization-server`, `/oauth2/authorize`, `/oauth2/token`, `/mobile/v1/*` | `/oauth2/authorize` only, by MobileProtocol itself | no | MobileProtocol decides and answers | 10 to 30 |
| 4 | `fhir` | `/fhir/r4/*` | by the filter itself | no | FhirSmartProtocolFilter decides and answers | 11 to 30 |
| 5 | `services` | `/ws/*`: SOAP, REST, OAuth 1.0a | reads; one that a SOAP request has created is ended again (28 asks for its addresses itself, as today) | no; REST with a session has `RestCsrfRequestFilter` in the servlet | the servlet: WS-Security, `AuthenticationInInterceptor`, `OAuthInterceptor` and the authorize resource | none |
| 6 | `pages` | everything | reads, sign-in writes | yes | signed in, or on the list of public addresses, or a render grant | none |

Rules for the matchers:

- One small class `AddressMatcher implements RequestMatcher` compares `ContainerRequestPath.of(request)` with exact addresses and with prefixes, by the
  rules of a servlet mapping: `/x/*` matches `/x` and `/x/…`, not `/xy`. So `/ws` without a slash belongs to `services`: it is not under the token check, a stranger is sent to the sign-in and a user gets 404, all as today. The class is not Spring's `PathPatternRequestMatcher`, because that one reads the path in its own way, and
  the page servlet, `LoginFilter` and the REST servlets already agree on `ContainerRequestPath`. **Two readings of one address is the defect this
  avoids.** A test sends the addresses of section 8, B1, and asserts that the matcher and `getHttpServletMapping()` name the same group.
- The matchers of `mobile` and `fhir` come from the constants that the filters and servlets use for their own routes, not from a second list.
- **One chain for all of `/ws/*`**, not one for each protocol: the protocols decide in their servlets, and their only member of its own (28) already asks for the address.
- A page address below `/ws/` cannot exist (`PageRouteTableUnitTest` gets one more assertion). An unknown address below `/ws/` reaches the page servlet
  and gets 404, as today.

### 2.3 Members of each chain

Final state, in order. *Italic* = a class of Spring Security. Numbers are those of section 1.

| Member | mobile | fhir | services | pages |
|---|---|---|---|---|
| *SecurityContextHolderFilter* with `SessionUserContextRepository` | | | x | x |
| *HeaderWriterFilter* (eager) and AnswerHeaderGuardFilter (2, 3) | x | x | x | x |
| CarlosMonitoringFilter (7) | x | x | x | x |
| DbConnectionFilter (8) | x | x | x | x |
| MobileProtocol (9) / FhirSmartProtocolFilter (10) | last | last | | |
| RootEntryRedirectFilter (11) | | | | x |
| OneIdProtocolBoundaryFilter (12) | | | | x |
| **SingleContentTypeFilter** (first act of 13) | | | **x** | x |
| UploadGateFilter, *CsrfFilter*, UploadLengthFilter (rest of 13) | | | | x |
| LogoutBroadcastFilter (15) | | | x | x |
| HttpMethodGuardFilter (16) | | | x | x |
| AccountLivenessFilter (17 a, b) | | | x | x |
| *AnonymousAuthenticationFilter* | | | x | x |
| *ExceptionTranslationFilter*, *AuthorizationFilter* (17 c) | | | x | x |
| SessionIdleFilter (17 d) | | | x | x |
| CdsImportMaintenanceFilter (18) | | | x | x |
| OneIdGrantEnforcementFilter (19) | | | x | x |
| UserActivityFilter (20) | | | x | x |
| LegacyPageRedirectFilter (21), CarlosRxFilter for `/carlosrx/*` (22) | | | | x |
| LoggedInUserFilter (23) | | | x | x |
| NativeFormAddressFilter (24), MobileStaff (25), FhirSmartAuthorizeFilter (26) | | | | x |
| ChartProgramContextFilter (27) | | | x | x |
| WebServiceSessionInvalidatingFilter (28) | | | x | |
| PrivacyStatementAppendingFilter (29) | | | x | x |

- `errors` has the header members and the *SecurityContextHolderFilter*. `async` has only an *AuthorizationFilter* with `denyAll`.
- Blank cells in `services` are filters, or parts of one, that act on other addresses only. They are left out there only when a test has shown it for the
  class (its address list is closed); in step 1 `services` still carries all of them.
- **`SingleContentTypeFilter`**: several `Content-Type` headers get 400, whatever the address, the method and the user, because the container goes by the first one and a program in front of it perhaps by another. Today this is the first act of
  `CarlosCsrfGuardFilter`, before every question about the address, so it holds for SOAP, REST and OAuth too (on our line; the release does not have this check); from step 4 on it is a member of its own at that place, in `services` and in `pages`. `mobile` and `fhir` do not have it, because
  filter 13 never runs there today; what they answer is recorded, and stays.
- 25 and 26 are mapped on three addresses. They become members through a wrapper that asks `AddressMatcher` first, as is 22.
- `LogoutBroadcast` in `services`: it decorates the HTML consent page of `/ws/oauth/authorize`. Keep.
- `requestCache`, `servletApi`, `formLogin`, `httpBasic`, `rememberMe`, `logout`, `sessionManagement` and `portMapper` of the DSL are switched off by
  name. Each would add behaviour that CARLOS does not have today: a saved request after sign-in, `getRemoteUser`, a second place that ends sessions, a
  `?continue` parameter. A test compares the members of every chain with a file, `src/test/resources/security/filter-chains.tsv`, written by the test as
  the route table is; so a member that a new version of Spring Security adds by default is seen in the diff.

Order was tried (section 11, Exp4): `addFilterBefore`/`addFilterAfter` with the same Spring class keep the order in which they are called.

**The authorization decision stays exactly where `LoginFilter` stands today.** Everything behind it may assume a signed-in user or a public address.
`LegacyPageRedirectFilter`, the native form addresses and `ChartProgramContextFilter` rely on that; Spring's habit to put `AuthorizationFilter` last would
let strangers reach them.

### 2.4 The firewall

`CanonicalHttpFirewall extends StrictHttpFirewall`: `getFirewalledRequest` first asks today's rule (`CanonicalRequestPathFilter.validateRequestPath`,
moved without a change), then `super`. `super` is set to allow what CARLOS allows today. Setting, and what breaks with Spring's default (measured with raw
request lines on Tomcat 11, section 11, Exp1 and Exp5):

| Request that CARLOS answers today | Who sends it | Spring's default | Setting |
|---|---|---|---|
| Two slashes inside a path: `/eform//displayImage.do`, `/eform/displayImage//NDDS_6month.png`, `/ws/rs//x` | installed eForms that join a folder ending in `/` with a name beginning with `/` | 400 | `setAllowUrlEncodedDoubleSlash(true)` (the setting covers both spellings; `%2F%2F` stays refused by `%2F` and by CARLOS's rule) |
| `;jsessionid=…` at the end: `/index;jsessionid=…`, `/eform/displayImage.do;jsessionid=…` | saved links and eForms written in the time of sessions in the address | 400 | `setAllowSemicolon(true)`; CARLOS's rule still refuses every other `;` |
| A parameter **name** with a line break or another control character | author-named fields of installed eForms; also a blank name | exception when a page asks for the names | `setAllowedParameterNames(name -> true)` |
| A header value with a control character that Tomcat lets through | proxies, old browsers | exception when read | `setAllowedHeaderNames(any)`, `setAllowedHeaderValues(any)` |
| Methods outside GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS | nobody known; today 405 from the servlet | 400 | `setUnsafeAllowAnyHttpMethod(true)`; the servlets answer 405 as today |
| `%E2%80%A8`, `%E2%80%A9` (line and paragraph separator) in a path | a file name copied from a word processor | 400 | `setAllowUrlEncodedLineSeparator(true)`, `setAllowUrlEncodedParagraphSeparator(true)` |

Refused before and after, by both rules: a leading `//`, `\`, `%2F`, `%5C`, `%2E%2E`, `%25`, `%00` to `%1F`, `%3B`, `/./`, `/../`, `..;`, a wrong context path.
Accepted by both: blanks, accents, `+`, `~`, brackets in names, `"` in names, `%69ndex`, names that begin with a dot, names with three dots.
With these settings the refusals are those of CARLOS's rule and no others; Exp5 shows it for 36 addresses.

- `getFirewalledResponse` returns the response unchanged. Spring's wrapper throws when a header value has a line break; Tomcat replaces the line break by
  a blank, so there is no splitting either way, and a page that answers today must not become a 500.
- `RequestRejectedHandler`: writes the log line of today (`LogSafe`), the headers of section 6, then `sendError(400, "Invalid request path")`. It runs
  before a chain is chosen, so it calls the header writers itself (from step 2; in step 1 filters 2 and 3 have already run).
- The rate limit counts malformed addresses and answers 429 for them as today, because it stands in front.

### 2.5 What refuses undeclared addresses

Two lists, both closed, both checked at the start:

1. **Page servlet**: a handler without a declared right stops the start (exists). An address without a handler is 404 (exists). The addresses that need no
   sign-in are `@PublicPage` and must equal the list of `LoginFilter` (exists; the list moves into `PublicAddresses`).
2. **All other servlets**: new class `ServletAccess`, a closed map *servlet name -> who may call it, with the reason in words*. At the start CARLOS
   compares it with `ServletContext.getServletRegistrations()`: a mapped servlet that is not in the map, or an entry without a servlet, stops the start
   with its name. (Mappings that Tomcat adds itself are in the registrations too: `default` and `jsp`.)

| Servlet | Access | Who checks |
|---|---|---|
| `pages` | signed in, or `PublicAddresses`; then the declared right | chain, then AccessInterceptor |
| `default` (static files by extension) | signed in, or `PublicAddresses`, or render grant | chain |
| `jsp` (`*.jsp`, `*.jspf`) | signed in | chain; only two JSPs are outside `WEB-INF` |
| `CsrfServlet` until step 4 | public | the session gate |
| `LoginResourceAction` | public | shows only the two pictures of the sign-in page |
| `soap`, `jaxrServer`, `oauthEndpoints`, `restServices` | own check | the servlet; section 2.2 |
| `FhirSmartTerminalServlet` | own check | chain `fhir` |
| four `EForm…ForPdfGenerationServlet` | own check | loopback, and token, cookie or grant |
| `pdfCreator`, `pdfCustomedCreator`, `pdfCreatorEform`, `OscarDownload`, `BackupDownload`, `UploadTeleplanServlet`, `ScatterPlotChartServlet`, `DocumentUploadServlet`, `PatientListByAppt`, `ImageRenderingServlet`, `ContentRenderingServlet` | signed in | chain, then the servlet asks for its right as today |
| `reportDownload` | nobody from outside (no mapping, named dispatch only) | |

"Own check" is a declared value with a named class, not an absence: the map entry carries the class that decides, and a test calls each of these servlets
without credentials and expects its refusal.

Two rules of the **container** stay in `web.xml` and run before every filter: `/encounter/calculators/riskcalc/*` is closed for everybody, and `/monitoring` asks for HTTP Basic, the role `monitoring` and a confidential
transport (which is why `/monitoring` is the one address of CARLOS that knows HTTP Basic). They are not moved into Spring Security: they must hold even if the application's own filters fail.

At run time an `AuthorizationManager<RequestAuthorizationContext>` (`DeclaredAccess`) decides in this order, which is that of `LoginFilter`:

```
address is public                       -> granted
SessionUserContextRepository.isSignedIn -> granted      (asked of the session now; the finer right is asked by the page servlet or the servlet)
render grant permits this static file   -> granted      (EFormRendererRequestAuthorization.permitsStaticRequest)
servlet's entry is "own check"          -> granted
otherwise                               -> denied
```

Denied requests go to the entry point `SignInEntryPoint` (`AuthenticationEntryPoint`): a render browser outside its grant gets 403, everybody else what
`UnauthenticatedRejectionResolver` answers today (401 JSON or text for the listed kinds of request, otherwise the redirect to `/logoutPage` or `/index`).
The class stays; only its caller changes.

`ExceptionTranslationFilter` must not change the answers of pages: it also sees an `AccessDeniedException` that a servlet lets out. Inside the page servlet
that never happens (its resolvers answer first). For the other servlets, today an escaped `AccessDeniedException` is an uncaught exception: 500 page. The
access-denied handler answers it with `sendError(403)`. That is more correct, it is a difference, and section 9 lists it. `SecurityException`,
which CARLOS throws for a missing right, is not a Spring type and is treated as today.

**One access-denied handler for each chain.** The DSL gives the same handler to `CsrfFilter` and to `ExceptionTranslationFilter`. It is Spring's `DelegatingAccessDeniedHandler`: a `CsrfException` goes to `CsrfRefusalHandler` (5.6), everything else to
`sendError(403)`. Until step 4 there is no `CsrfFilter`, and only the second half exists.

### 2.6 Forwards, includes, errors, async

- **Forward, include**: no chain. A thread that serves a forward keeps the context of its request. Test: a handler that forwards to an address with
  another right is refused by the second right (exists for the page servlet; add the case "public page forwards to a protected address").
- **Error**: Tomcat dispatches after the first pass has ended and its context is cleared, so the chain `errors` loads the context again (tried, Exp3). The
  page `errorpage.jsp` is one for all codes. `HeaderWriterFilter` skips error dispatches by design; the guard writes there (section 6).
- **Async**: `startAsync()` is refused by the container, because neither the proxy nor the other filters are `async-supported`. Chain 2 refuses in case
  somebody marks them one day. An architecture test forbids `startAsync`, `Callable`, `DeferredResult`, `ResponseBodyEmitter` and `StreamingResponseBody`
  as answers in controllers and names this section. Whoever needs asynchronous requests one day decides then about 18, 7, the context and the wrappers.
- **Other threads**: `SecurityContextHolder` stays with `MODE_THREADLOCAL`. Never `MODE_INHERITABLETHREADLOCAL`: pools of CARLOS would keep a stranger's
  context. Background work passes `LoggedInInfo` as an argument, as today. A test asserts the mode at start.

### 2.7 The configuration class

One class, `app/security/WebSecurityConfiguration` (`@Configuration(proxyBeanMethods = false)`, `@EnableWebSecurity`), six `@Bean @Order(n)
SecurityFilterChain` methods and one private method that puts the common members into an `HttpSecurity`. Members with settings from `web.xml` get them
from the constructor; in step 1 an adapter `ContainerFilterMember` hands unchanged classes the `FilterConfig` that `web.xml` gave them. No `Filter` is a bean
of its own unless `web.xml` names it: Spring Boot is not used here, so nothing registers beans as filters, but a filter bean that is also in `web.xml` would
run twice; a test compares the lists.

**Who starts the three filters that are used twice** (15, 18, 22: member on REQUEST, `web.xml` on FORWARD). They are beans with unchanged classes. The `@Bean` method makes the filter and calls `init` **once**, with the
`FilterConfig` of `ContainerFilterMember`: servlet context, name, and for `LogoutBroadcastFilter` its `exclusions` (the list and its reasons move there from `web.xml`). The bean's `destroy` runs with the end of the context. `DelegatingFilterProxy`
keeps its default `targetFilterLifecycle=false`, so the container does not call `init` a second time without the settings. A test asserts that both places hold the same object, that `init` ran once, and that the exclusions work on a request and on a forward.

**The log.** At DEBUG Spring Security writes the whole address with its query string for each request (`FilterChainProxy`, `CsrfFilter`) and user names with a stack trace (`ProviderManager`). Those lines would carry names, health numbers, `demographic_no`,
`code` and `state` of ONE ID and tokens. So `log4j2.xml` holds `org.springframework.security` and `io.github.carlos_emr.carlos.app.security` at WARN, whatever `LOG_VERBOSITY` says, beside the four other entries that exist for the same reason (#4570), from the
first step on. Spring logs in the name of the class that extends its own, so each class of ours that does so stays in `app.security`, which is held as a whole; its own lines are WARN or ERROR. The note there for clinics with their own log configuration names the new entries, too.

Package `io.github.carlos_emr.carlos.app.security`, dependency rule: may use `app`, `utility`, `managers`, `login`, `sec`; nothing outside `app` may use it
except through `SignedInUser` and `CsrfTokens` (architecture test). Names of adapters end with the name of the Spring interface they implement
(`SessionCsrfTokenRepository`, `SignInEntryPoint`, …); `docs/architecture/layer-names.md` gets one row for that.

## 3. Sign-in as a state machine

### 3.1 What is stored, and what is derived

**Stored in the session** (unchanged; written only by `PrimarySessionCompletionService.completePrimarySession`): `user`, `userfirstname`, `userlastname`,
`userrole`, `oscar_context_path`, `expired_days`, `fullSite` or `mobileOptimized`, `starthour`, `endhour`, `everymin`, `groupno`, `provider`, the keys
`LOGGED_IN_PROVIDER_PREFERENCE`, `LOGGED_IN_PROVIDER`, `LOGGED_IN_SECURITY`, `ONEID_PRIMARY_GRANT_HANDLE`, the `LoggedInInfo`, and
`PENDING_PRIMARY_COMPLETION` while the service runs. `UserSessionManager.registerUserSession` adds `UserSecurityCode`.

**Nothing new is stored.** No attribute `SPRING_SECURITY_CONTEXT`.

`SessionUserContextRepository implements SecurityContextRepository`:

| Method | What it does |
|---|---|
| `isSignedIn(session)` | **the one rule**, moved from `LoginFilter.hasAuthenticatedUser` without a change: false with `PENDING_PRIMARY_COMPLETION` or without a nonblank `user`, whatever else is in the session. `DeclaredAccess` (2.5) decides by this rule, asked at that moment, not by the type of the `Authentication` |
| `loadDeferredContext(request)` | when asked for the first time: if `isSignedIn`, then `SignedInUser.of(request)` (it becomes public), made from the `LoggedInInfo` of the existing session; otherwise an empty context. It never creates a session. No member in front of `AccountLivenessFilter` may ask for the context, because the plug-in point below can still sign somebody in there (a test asserts it) |
| `containsContext(request)` | the same question, as yes or no |
| `saveContext(context, request, response)` | does **not** write. It accepts two things: a context whose `Authentication` is the one that the session already gives, and an **empty** context when the session gives nobody (Spring's `SecurityContextLogoutHandler` ends with that call, after it has ended the session; tried by the reviewer: a repository that throws there breaks the sign-out half way). For anything else it throws `IllegalStateException`. So nobody can sign in a session by saving a context, and nobody can sign one out by saving an empty one. |

Consequences, which are the reason for this form:

- **Old code that sets or removes the attributes keeps working.** Checked in the sources: outside the completion service nobody sets or removes `user`,
  `provider`, `userrole` or the `LOGGED_IN_*` keys; `LOGGED_IN_PROVIDER_PREFERENCE` is rewritten by the preference pages, `last_request_time` by the
  idle rule, `ONEID_PRIMARY_GRANT_HANDLE` removed by `OneIdLogoutService`. If a class removes `user` one day, the next request is signed out in both views.
- **`session.invalidate()` anywhere signs out**, without a second step. There are many such places (liveness, revocation, admin pages, ONE ID).
- `SignedInUser` stays the only type for which `isAuthenticated()` is true. Its constructor stays private, and `of(request)` the only way to it, for the
  page servlet and for the chain. `AccessInterceptor` is not changed: it goes on asking `SignedInUser.of(request)`, not the holder, so a session that dies
  during a request is seen there as today. Test: for each recorded request both answers are equal.
- Its authorities stay empty. **A right is never a Spring authority**; every question goes to `SecurityInfoManager`. An architecture test forbids
  `hasRole`, `hasAuthority`, `@Secured` and `getAuthorities()` outside the sign-in package.
- **The plug-in point `sec.token.manager` stays and works as today** (owner's word is open, `carlos.properties` leaves it empty, this repository has no such class). A class named there gets a
  request with the parameter `token` or `request_token=true` before every other rule, except for writing requests to the OAuth addresses (`isOAuthWrite`, without which the lookup of a parameter would use
  up the body of the consent form); it can put `user` into the session. All of this moves into `AccountLivenessFilter` as it stands: the call, a refusal with its audit entry, the mark
  `TOKEN_AUTH_SESSION_ATTR`, the liveness by provider number. Directly behind a successful call the filter builds the `LoggedInInfo` with `LoggedInUserFilter.generateLoggedInInfoFromSession`, which today
  happens a few filters later in the same request, and stores it if there is one. So the decision, the holder and the page servlet see the user in the first request. If the class has set `user` without the provider
  and the login, there is no `LoggedInInfo`: files and plain servlets are open and the page servlet refuses, both as today. Test with a class of its own in the test tree.
- Freshness: `LoggedInUserFilter` rebuilds `LoggedInInfo` on every request and puts it into the session; it then also replaces the `Authentication` in the
  holder, so a class that reads the holder sees the address, language and program of this request.

### 3.2 The parts

```
Login2Action                 OneIdDirectLoginService.submitLocalProof (called by the two ONE ID controllers; owns the transaction)
        |  build a token from the form
        v
SignInAuthenticationManager = ProviderManager( PasswordAndPinProvider, SecondFactorProvider, NewPasswordProvider, OneIdProofProvider )
        |  a ProvenSignIn (never "authenticated"), or an AuthenticationException
        v
SignInPolicy.nextStep(account, proven, rules)  ->  SECOND_FACTOR | NEW_PASSWORD | ENROL_SECOND_FACTOR | NONE      sign-in by password: one step after the other
SignInPolicy.missing(proven, rules)            ->  the proofs that are still missing, or nothing                 ONE ID: everything arrives in one form
        |  NONE, or nothing missing
        v
SignInSessionStrategy (SessionAuthenticationStrategy)  ->  PrimarySessionCompletionService  ->  a new session with the old attributes
        v
SignInAnswers     the only class that turns a result or an exception into a page, a redirect or JSON
```

| Class (new, package `login.auth`) | Task | Takes over from |
|---|---|---|
| `PasswordAndPinToken`, `SecondFactorToken`, `NewPasswordToken`, `OneIdProofToken` | what the form sent, plus remote address; credentials erased after use (`CredentialsContainer`) | local variables of `Login2Action` |
| `ProvenSignIn` | security number, provider number, names, roles text, days to expiry, the stored password it was checked against, revocation epoch at the start, set of proven factors. `isAuthenticated()` is always false | `String[] strAuth`, `verifiedHash`, `authStartEpoch` |
| `PasswordAndPinProvider` | a **new** `LoginCheckLogin` for each call (it holds the reservation and the checked hash in fields, a provider is one object for all requests); reservation, `LoginCheckLoginBean.authenticate`, counting, provider and row checks, concurrent change | `Login2Action.authenticateCredentials` |
| `SecondFactorProvider` | the pending challenge, reservation (also a new `LoginCheckLogin`), code, replay guard, enrolment, deferred hash upgrade | `Login2Action.validateMfaAndCompleteLogin` |
| `NewPasswordProvider` | the credential handle, old password, rules, persistence | the forced change in `Login2Action.executeLogin` |
| `OneIdProofProvider` | the checks of the one form for an account that ONE ID has named, in the order of 3.5; stores nothing. Not transactional itself | the middle part of `OneIdDirectLoginService.submitLocalProof` |
| `SignInRules` | what the clinic and the way of signing in demand; read anew for each request. `forPassword()`: the switches `mandatory_password_reset` and `mfa.enabled`. `forOneId(ProofRequirements)`: the result of `computeProofRequirements`, which stays where it is. `fulfilled(grant)`: 3.5, choice of the organization | the settings read in `authenticateCredentials`; the record `ProofRequirements` |
| `SignInPolicy` | which steps are still needed: from the account (as this request has read it, never from the request or from the staged entry), from what is proven, and from the rules. Table below | the `if` chain in `authenticateCredentials` |
| `SignInSessionStrategy` | **the final gate**: asks `SignInPolicy` once more, with the account and the rules of this request, and refuses unless nothing is missing; then the completion service. The gate catches a caller who forgets a step. If it ever refuses, it ends the session as the completion service does; the answer is that of transition 32, for ONE ID that of 3.5, act 11. It does not read the account a second time: a change by an administrator between the check and the gate is caught as today by the revocation sequence (`wasRevokedSince`), which the completion service asks after the new session is registered, and which also covers the time after the gate. It refuses with `DisabledException` (revoked, or a step is missing) or `AccountRecordMissingException`, both `AuthenticationException`s. It is not a transactional bean, for the reason given for the provider in 3.5. What the completion service needs besides (address, mobile view, audit recorder, commit of the ONE ID grant) comes as `SignInDetails`, the `details` of `ProvenSignIn`, which afterwards holds the outcome | `populateAuthenticatedSession`; the call in `activateDirectPrimarySession` |
| `SignInAnswers` | messages, redirects, status, JSON | all `loginFailedRedirectUrl`, `loginFailureResult`, `ObjectNode` places |

**The order, in words:** *the code of a second factor that is set up → the new password → the set-up of a second factor → nothing more.* A second factor that is switched on but **not set up yet** is never
asked before the forced change: otherwise an authenticator could be set up with nothing but the temporary password, and `isPendingMfaAccountEligible`, which moves unchanged, refuses such a challenge ("account
inactive", each time). This is the ordinary case of a new account at a clinic that requires both.

`nextStep` for a sign-in by password. The first line that fits is the answer. *New password due* = `mandatory_password_reset` is not switched off, the account carries the flag, and the new password is not proven.
*Factor on* = `mfa.enabled` is on and the account uses it. *Set up* = `!isMfaRegistrationNeeded()`.

| # | New password due | Factor on | Set up | Code proven | Answer |
|---|---|---|---|---|---|
| 1 | yes | yes | yes | no | SECOND_FACTOR (row 13 of 3.4) |
| 2 | yes | any | any | any | NEW_PASSWORD (15, 23) |
| 3 | no | yes | yes | no | SECOND_FACTOR (13) |
| 4 | no | yes | no | no | ENROL_SECOND_FACTOR (13b, 31) |
| 5 | no | – | – | – | NONE (33) |

- `mandatory_password_reset`: only `false`, `no`, `off` and `0` switch it off; missing, empty and unknown values mean on (`Login2Action.isMandatoryPasswordResetEnabled` stays and is called).
- `mfa.enabled`: a missing key means off; of the values only the same four switch it off (`MfaManager.isOscarMfaEnabled`). `mfa.legacy.pin.enable`: a missing key means the opposite of `mfa.enabled`. The shipped file has all three switched on.
  The steps of a sign-in ask these methods through `SignInRules` only. The liveness check, SOAP (`WsUtils`), the mobile app (`MobileIdentity`) and the pages that link an account ask the same methods as today.
- *Code proven* after a forced change: only if the code was right **before** the change for the same stored secret (`LoginCredentials.verifiedMfaFor`).
- The PIN is no step: it belongs to the first check, and `LoginCheckLoginBean.isPinRequired` keeps deciding by `mfa.legacy.pin.enable`, `mfa.enabled`, the account and the address; for ONE ID `NativeLocalAuthBridge.requiresPin`.
- ONE ID has another order, because everything arrives in one form: 3.5.

Rules:

1. **An unfinished sign-in never gets into a `SecurityContext`.** Spring 7's own model stores a context with a part of the factors and asks for the rest at
   each address. CARLOS has hundreds of classes that take "there is a user in the session" for "signed in"; so a half-finished sign-in stays outside, in
   the two caches behind an opaque handle, as today. `ProvenSignIn` is a type that the repository refuses.
2. `ProviderManager` is built with exactly these four providers and no parent, and is the only `AuthenticationManager` bean. So neither a
   `DaoAuthenticationProvider` nor a generated user can appear (Spring creates one only if no manager or `UserDetailsService` is defined; a test asserts
   that no `InMemoryUserDetailsManager` and no `UserDetailsService` is in the context).
3. `ProviderManager` tries the next provider after a `BadCredentialsException` if it supports the token. Each token class is supported by one provider
   only; a test counts that.
4. The audit entries stay where the decision is made and stay synchronous where they are today (`addLogSynchronous` for a wrong password). No listener on
   Spring's authentication events: the entries differ by reason, and an event that nobody handles would lose one silently.
5. `Login2Action` becomes a controller of about 200 lines. It keeps its name and its place, so that repairs of the release go on to fit.
6. **Credentials do not outlive the request.** `ProviderManager` erases only a result; an exception carries the token with password, PIN and code (`setAuthenticationRequest`). So the callers erase the token in
   `finally`, whatever came out, and nobody logs a token or an exception with its request: `SignInAnswers` logs the kind of the exception and today's texts. `toString()` of the four tokens names no value (test).

### 3.3 States

| State | Where it is held | Lifetime | Ends by |
|---|---|---|---|
| A signed out | nothing, or a session with a token for the sign-in page | session | |
| B second factor asked | session (new number): `pendingMfaAuthentication`, `pendingMfaProviderNo`, `pendingMfaChallengeToken`, `pendingMfaFailedAttempts`; content only in `PendingMfaChallengeCache` | 300 s session, 5 min cache, at most 3 live per account, 10 000 in all | code, 5 wrong codes, expiry, sign-out, change of the account |
| B' as B, with the set-up of a factor | the same, the fresh secret in the cache entry; never with a waiting new password | same | same |
| C new password asked | session: `loginCredentialsToken`; content only in `LoginCredentialCache` | 300 s | new password, 5 wrong old passwords, expiry, sign-out |
| D ONE ID under way | row `oneid_auth_attempt`, cookies | 300 s | callback |
| E local proof for ONE ID asked | session about 10 min: `SESSION_PENDING_DIRECT_HANDLE`, `…_ATTEMPTS`, `SESSION_PENDING_MFA_ENROLL_SECRET`, `oneIdDirectAuthStartEpoch`; row `oneid_browser_grant` in `PENDING_LOCAL_PROOF` | 10 min | proof, 5 failures, expiry |
| F organization asked | as E, grant `PENDING_UAO` | as E | choice |
| G signed in | section 3.1 | 120 min unused, 60 min without a click, and the grant for ONE ID | section 4 |

There are no trusted devices and no "remember me", today or in this design.

### 3.4 Transitions

"R x" = redirect 302 to `/loginfailed?errorCode=x`; "P x" = page `loginfailed.jsp` with the text x as the answer to the POST, status 200; "J x" = JSON
`{"success":false,"error":"<text of x>"}`, status 200. "counted" = the reserved attempt becomes a failure; where the word is missing, nothing is counted. "Script today" is today's answer to a request with
`ajaxResponse=true` where it differs from the answer for pages; "= page" marks the places where a script gets a redirect or a page today (3.6).

"Session before": A none or not signed in, B, B', C as in 3.3, **G signed in, as the same or as another person**: `/login` answers in every state. "Session after": *kept* = the session of the request is not touched, so in G
the person who was signed in stays signed in, and a waiting B or C goes on; *ended* = it is ended and there is none; *new* = the old one is ended and there is another number.

**The token check comes first.** `/login` is exempt from it, `/mfa/loginMfa` and `/forcepasswordresetSubmit` are not. A POST to those two without a session, or with the token of a session that has ended, gets 403 and reaches no row of the table. "any" in the
rows 2, 3, 17 and 26 therefore means: any session whose own token the request carries.

| # | Session before | Event | Answer for a page | Script today | Session after | Audit entry (action, content, data) | Class in future |
|---|---|---|---|---|---|---|---|
| 1 | any | `/login`, `/mfa/loginMfa` or `/forcepasswordresetSubmit`, not POST | R `login.errorApplicationError` | = page | kept | none | controller |
| 2 | any | reset form on a wrong address, or `/forcepasswordresetSubmit` without its fields | R `login.errorUnableToProcess` | = page | kept | login, login, `forced_password_reset_wrong_route` / `reset_route_without_payload` | controller |
| 3 | any | code on a wrong address, or `/mfa/loginMfa` without a code | R `login.errorUnableToProcess` | = page | kept | login, login, `mfa_code_wrong_route` / `mfa_route_without_code` | controller |
| 4 | any | `/login`, parameter `nextPage` not empty | R `login.errorUnableToProcess` | = page | kept | login, login, user name, `facility_selection_on_login_rejected` | controller |
| 5 | any | `/login`, locked out | R `login.errorAccountLocked` | J | kept | none | PasswordAndPinProvider: `LockedException` |
| 6 | any | `/login`, no free attempt within 10 s, or list full | R `login.errorSignInBusy` | J | kept | none | same: `SignInBusyException` |
| 7 | any | `/login`, unknown name, wrong PIN or password; also a wrong password of an expired account | `/index?login=failed`, `&nameId=` kept; counted | J `login.errorInvalidCredentials` | **kept: a wrong password never signs anybody out** | `""`, failed, login, user name; synchronous | same: `BadCredentialsException`, one text for all |
| 8 | any | `/login`, right password, account expired | R `login.errorAccountExpired`; counted | J | kept | the "failed" entry of today | same: `AccountExpiredException` |
| 9 | any | `/login`, the check itself fails | R `login.errorUnableToProcess`; counted | J | kept | login failed, `auth_provider_error` | same: `AuthenticationServiceException` |
| 10 | any | `/login`, right password, provider inactive or missing | R `login.errorAccountInactive` | = page | kept | provider, login, failed, user name, `inactive` | same: `DisabledException` |
| 11 | any | `/login`, right password, no security row | R `login.errorSecurityRecordMissing` | = page | kept | none | same: `AccountRecordMissingException` |
| 12 | any | `/login`, password changed while it was checked | R `provider.providerchangepassword.errorSessionExpired` | = page | kept | none | same: `CredentialsExpiredException` |
| 13 | any | `/login`, right; second factor on **and set up**; also when a new password is due | B: page `mfaHandler` | the page | **new**, 300 s: in G the first person's session ends **here**, before the code | none | policy; provider stages the challenge |
| 13b | any | `/login`, right; second factor on, **not set up**, no new password due | B': page `mfaHandler` with the picture | the page | new, 300 s | none | same |
| 14 | any | as 13 or 13b, but too many recent wrong codes, or the challenge cannot be staged, or the picture cannot be made | P `login.errorUnableToProcess` | = page | ended | the last case only: provider, login, `mfa_failed`, `mfa_setup_failure` | SecondFactorProvider.stage |
| 15 | any | `/login`, right; new password due, and no second factor **or one that is not set up** | C: redirect `/forcepasswordreset` | = page | new, 300 s | none | policy |
| 16 | any | as 15 (or 13 with a new password due), staging fails | R `login.errorResetStaging` | = page | what the failing act has left, as today | none | NewPasswordProvider.stage |
| 17 | any | `/mfa/loginMfa`: no challenge, an expired one, one that is used already, or one that a revocation has thrown away (an administrator has changed this login on its page: `AccountAccessRevocationService` clears both caches for it) | R `…errorSessionExpired` | = page | kept, waiting entries removed | none | SecondFactorProvider |
| 18 | B, B' | account changed, expired or inactive meanwhile, without a revocation (row 17) | R `login.errorAccountInactive`; no row: R `login.errorSecurityRecordMissing` | = page | kept, challenge ended | none | same |
| 18b | B, B' | the account cannot be loaded (database) | P `login.errorUnableToProcess` | = page | kept, challenge ended | none | same: `AuthenticationServiceException` |
| 18c | B | the stored secret cannot be read | P `login.errorUnableToProcess` | = page | kept, challenge ended | none | same |
| 19 | B, B' | locked out | P `login.errorAccountLocked` | = page | kept, challenge ended | provider, login, `mfa_locked`, `login_lockout` | same |
| 20 | B, B' | busy | page `mfaHandler` with `login.errorSignInBusy` | the page | kept, challenge stays | none | same |
| 21 | B, B' | wrong code, **or one whose time step this account has used already**, below 5 | page `mfaHandler` with "Invalid MFA Code"; counted, both kinds | the page | kept, challenge stays | provider, login, `mfa_failed`, `mfa` | same |
| 21b | B, B' | an exception while the code is checked (damaged secret, database) | P `login.errorUnableToProcess`; reservation released, **not** counted | = page | kept, challenge ended | none | same: `AuthenticationServiceException` |
| 22 | B, B' | 5th wrong code (counted), or account blocked in the database (counted only if the code was wrong or used) | P `login.errorUnableToProcess` | = page | kept, challenge ended | `mfa_failed` `mfa`, then `mfa_locked` `mfa` | same |
| 23 | B | right code, new password due | C: redirect `/forcepasswordreset` | = page | new, 300 s | provider, login, `mfa_success`, `forced_reset` | same, then policy |
| 23b | B, B' | right code, but the password changed before its waiting hash upgrade | R `…errorSessionExpired`; **the code is used up** | = page | kept, challenge ended | none | same: `CredentialsExpiredException` |
| 24 | B' | right code, the secret cannot be stored | P `login.errorMfaRegistrationPersistence` | = page | kept, challenge ended | `mfa_failed`, `mfa_registration_persist` | same |
| 25 | B, B' | right code | G, row 33 | JSON of 33 | new | provider, login, `mfa_success`, `mfa` | same, then strategy |
| 26 | any | `/forcepasswordresetSubmit`: handle missing, expired, used, thrown away by a revocation, or credentials of another version | R `…errorSessionExpired` | = page | kept, handle removed | `forced_password_reset_failed`, `stale_credential_version` for the last case | NewPasswordProvider |
| 27 | C | old password wrong, below 5; or another rule not met | `forcePasswordResetError` in the session, redirect `/forcepasswordreset` | = page | kept, C goes on | `forced_password_reset_failed` with the reason | same |
| 28 | C | 5th wrong old password | R `…errorSessionExpired` | = page | kept, handle removed | same, `old_password_mismatch_limit` | same |
| 29 | C | storing fails | R `login.errorResetPersistence` | = page | kept, handle removed | same, `persistence_failure` | same |
| 30 | C | stored, clean-up of the session fails | R `login.passwordUpdatedLoginAgain` | = page | ended | `forced_password_reset_completed`, `cleanup_failure_relogin` | same |
| 31 | C | stored | name, new password and PIN are checked again without a new reservation; then **7 to 14 or G** (not 15). So a second factor that is not set up is set up now: **B'** (13b). One that is set up counts as proven if its code was right before the change for the same secret; otherwise B (13) | as those rows | as those rows | `forced_password_reset_completed` | same, then policy |
| 32 | A, B, B', C, G | all steps done, but the account was revoked meanwhile; or the gate finds a missing step. After a code this needs a revocation in the last moment, or one by the number of the provider (another login of the same provider is changed): one of this login has thrown the challenge away already (17) | R `login.errorAccountInactive`; provider gone: P `login.errorUnableToProcess` | = page | ended, the old one and the new one | as today | strategy: `DisabledException`, `AccountRecordMissingException` |
| 32b | the same | all steps done, but the session cannot be completed (database) | the 500 page | = page | ended | provider, login, login, `""`, once | strategy; the exception goes on |
| 33 | the same | all steps done | G. Redirect to the schedule, or to `/oauth2/consent?request=…` when this request names a waiting mobile request | J `{"success":true,"providerName":…,"providerNo":…}` | new: in G without a second factor the first person's session ends **here**, in the completion service | provider, login, login, `""` or the data of today; a malformed `oauth_token`: `invalid_oauth_token` and the plain answer | strategy, answers |

**In front of all of them** stands the rule about inactivity. A session G that is past `INACTIVITY_LIMIT_MINS` gets `/logoutPage` for each of the three addresses, with the right and with the wrong password: `/login` is not
among the exempt addresses, the form is not looked at, nothing is counted, and the session stays until its next step. B and C have no user, so the rule does not reach them.

**The waiting mobile request.** A request to the three addresses that names a live handle (`mobileRequest`) loses it with **every** outcome except two: the page `mfaHandler` (13, 13b, 20, 21), which keeps it for the
next try, and a completed sign-in (33), which hands it to the consent page. Handles of other windows stay. `Login2Action.execute` does this in a `finally` around everything, exceptions included; that block stays in the
controller as it is. It does not hold for 15 and 23: `stageReset` ends the session without copying anything, so there **all** waiting handles are gone, as today.

The recording (`security/RECORDING.md`, by another agent) is the arbiter where this table and the running release differ.

Details that must not be lost on the way:

- **Order of the checks in 7**: unknown name, PIN, expiry, password, each with the decoy hash that makes the times equal. `LoginCheckLoginBean` is not
  rewritten; the provider calls it.
- **PIN**: asked by address (`login_local_ip`, `bRemotelockset`, `bLocallockset`); not when a second factor is on; `PinCredentials` upgrades an old PIN only
  after everything else was right, and a failed upgrade is P `login.errorUnableToProcess`.
- **Reservation**: taken before the first hash, released in `finally` of the *provider* (password, second factor); for ONE ID it stays with the controller. Today it is released after the new session exists. Between the
  right password and the release nothing is counted, so the earlier release only lets a waiting second attempt go on sooner.
- **Codes**: offsets 0, -1, +1; `SecurityDao.recordMfaAttempt` and `recordMfaAttemptBeforeForcedReset` accept a time step once per account, in the
  database; the lock on the challenge object and `consume` stay in this order.
- **Hash upgrade**: with a second factor only after the right code (`upgradePasswordHashIfUnchanged`), else before completion.
- **`UAgentInfo`, `submit=full`, `fullSite`**: read by the controller, handed to the strategy as details.
- **Session number**: 13 and 13b rotate (`rotateStaffSession`), 15 and 23 end the old session and begin a new one (`stageReset`), 33 the same in the completion service. No provider may touch the session before the
  password **and** the provider record are right (rows 5 to 12), and none may leave the old one alive after that. Values that survive 13, 13b and 33 on purpose: the nonces of OAuth 1.0a (`OAuthAuthorizationSessionState`) and
  the waiting mobile requests (`MobileBrowser`), both read under the session's mutex. 15 and 23 copy nothing. Nothing else may be copied anywhere; Spring's `ChangeSessionIdAuthenticationStrategy`, which copies everything, is therefore not used.

### 3.5 The other ways in

| Way | Today | In future |
|---|---|---|
| Agreement | Password sign-in: part of the sign-in page if `show_aua` and the text exist. ONE ID: part of the local proof (`AUA_REQUIRED`) | the same. For ONE ID it is one of the proofs that `SignInPolicy.missing` names (act 2 below); `nextStep` has no such step |
| Several sessions | allowed; `UserSessionManager` lists them; the admin page shows them | the same (section 4) |
| Direct ONE ID | `/oneId/login` (POST, nonce, same origin) → provider → `/oneId/callback` (303) → `/oneId/callbackContinue` → `/oneId/directChallenge` → proof → perhaps `/oneId/uaoSelect` → G | addresses, pages, cookies and rows unchanged; its order, its boundary and the choice of the organization below this table |
| Linking an account, step-up, change of organization | need a signed-in user; ask local proof through `NativeLocalAuthBridge` | unchanged. `NativeLocalAuthBridge` stays a thin static front of the same parts. It gets **no** provider, although the assignment names one: it confirms a person who is signed in already and never signs anybody in, so an `Authentication` as its result would be one that nobody may use |
| Ended grant | OneIdGrantEnforcementFilter | unchanged, behind the authorization decision |
| SOAP `login` | `LoginWs` → `WsUtils`: shares lockout and hash with the web, refuses accounts with a second factor unless `soap.auth.allow.second.factor.accounts=true`, returns a `ct1.` token, never a session | unchanged. Not through the `AuthenticationManager`: another protocol with other rules, and nothing would be shared that is not shared already |
| REST with OAuth 1.0a, mobile OAuth 2, SMART | own checks, `LoggedInInfo` as request attribute | unchanged; the holder stays empty for them, and a test asserts that no page address is served for such a request |
| Consent page of OAuth 1.0a (`3rdpartyLogin.jsp`) | posts to `/login` and `/mfa/loginMfa` with `ajaxResponse=true` | the same; 3.6 |
| Mobile app | its consent page `/oauth2/consent` sends a signed-out user through the normal sign-in (33); needs the mark `MobileBrowser.recordMfa` | the same mark at the same place |
| `sec.token.manager` | plug-in point without an implementation in this repository | stays and works as today, first act of `AccountLivenessFilter` (3.1) |

**Direct ONE ID in detail.** `submitLocalProof` stays the boundary: one transaction (READ_COMMITTED) with eligibility, proof, storing, grant and session. The controllers keep the reservation around it until the answer is
made. The order is that of today and is a rule, because each line can end the request:

| # | Act | Where | A refusal is |
|---|---|---|---|
| 1 | waiting grant there and in `PENDING_LOCAL_PROOF`; reservation busy or locked; link, epoch, roles, right `_oneid.use`; `computeProofRequirements` once; stored secret unreadable | service | final (busy: the grant stays) |
| 2 | agreement accepted, if it is asked for | provider | can be repeated, not counted: `AUA_REQUIRED` |
| 3 | new password due: old password | provider | counted: `INVALID_LOCAL_PASSWORD` |
| 4 | new password due: the rules for the **new** one (length, repetition and policy, used before) | provider | can be repeated, **not counted**, and **before** PIN and code, so that a code is not used up for a password that is refused: `NEW_PASSWORD_TOO_LONG`, `PASSWORD_POLICY_VIOLATION`, `NEW_PASSWORD_USED_BEFORE` |
| 5 | no new password due: password of the account, where it is demanded | provider | counted |
| 6 | PIN, where it is demanded | provider | counted: `INVALID_PIN` |
| 7 | code of the factor that is set up, or first code of the one that is being set up | provider | `INVALID_MFA_CODE`: counted for the account, the session and the limiter of ONE ID, **but for the lock of the address only when it is the one that ends the proof**; blocked: final; no secret waiting: `MFA_ENROLLMENT_REQUIRED`, can be repeated, not counted |
| 8 | store the set-up; then the new password; clear the failures | service | final: `MFA_ENROLLMENT_FAILED`, stale version |
| 9 | a new password was stored: the grant ends, outcome `PASSWORD_UPDATED`, **no session**; the person signs in again | service | |
| 10 | no organization chosen yet: grant to `PENDING_UAO`, the sequence of revocations at the start of the proof into the session (`oneIdDirectAuthStartEpoch`), outcome `UAO_PICKER_REQUIRED` | service | |
| 11 | session, with the commit of the grant | `SignInSessionStrategy` at the place where the completion service is called now | final, and an **outcome**, never an exception that leaves the service: see "Act 11" below |

- So here the set-up of a factor comes **before** the new password, not after it as in 3.2. That is right here: ONE ID has proven the person, the old password is in the same form, and both changes are one transaction.
- `OneIdProofProvider` is acts 2 to 7, asked once through the `AuthenticationManager`. It returns a `ProvenSignIn` with the proofs and, as details, the secret that is to be stored and the version of the credentials that the old password
  was checked against. A refusal comes back as an exception with today's reason code and is caught **inside** the transaction, because the failed attempt and its audit row must be committed. The provider must not be a transactional
  bean: an exception through a second transactional proxy would mark the transaction for rollback.
- **Act 11: a refusal is caught inside the transaction, too.** Today the completion service *returns* "revoked" and "provider missing", and the transaction commits with the grant `REVOKED` and its tokens handed to the clean-up. In future the strategy
  *throws*. If its exception left `submitLocalProof` or `completeAfterUaoSelection`, everything would be rolled back: the grant would be `PENDING_…` again and its tokens would stay held. So the service catches it around the call and makes today's outcomes
  of it, never `/loginfailed`:

  | From the strategy | Outcome (STATUS) | Grant and clean-up queue after the commit |
  |---|---|---|
  | `DisabledException`, the account was revoked meanwhile | `REAUTH_REQUIRED`, audit `ONEID_DIRECT_LOGIN_REVOKED` | `REVOKED`, tokens handed over: the failure callback of the completion service has done it |
  | `DisabledException`, the gate found a missing step | the same | the completion service has not run, so nobody has touched the grant: **the service calls `revokePendingGrant`** |
  | `AccountRecordMissingException` | `MISSING_PROVIDER`, audit `ONEID_DIRECT_MISSING_PROVIDER` | `REVOKED`, tokens handed over, by the callback |
  | `ConcurrentGrantTransitionException` | `CONCURRENT_GRANT_TRANSITION`, as today | untouched: it belongs to the request that has won |
  | any other exception (database) | goes on, 500, everything rolled back, as today | as before the request |

  The checks of the service in front of the strategy (`REAUTH_REQUIRED`, `PROVIDER_INACTIVE`) stay where they are. The rule for the code: after a caught refusal the service asks for the state of the grant and revokes it unless it is `REVOKED` already.
- The gate does not work out the demands a second time: `SignInRules.forOneId` carries the result of act 1. A second calculation could ask for more, because evidence of the provider ages (`evaluateFreshAuthEvidence`), and
  reading the account again inside the transaction gives the same managed object anyway.
- **Choice of the organization** (`/oneId/uaoSelect`, a second request). The proofs are stored nowhere. The evidence is a grant with the flow mode `DIRECT_LOGIN` **and** the state `PENDING_UAO`: only act 10
  writes both. The state alone says nothing: `OneIdStepUpService` makes grants in `PENDING_UAO`, too, with the mode `STEP_UP_SUPPLEMENT`, for a user who is signed in and has given no local proof here. `resolvePendingGrant` asks for the mode today and goes on
  doing so, and **`SignInRules.fulfilled(grant)` itself demands both** and throws for every other grant, so it does not depend on its caller. One place turns the evidence into a `ProvenSignIn`:
  `completeAfterUaoSelection`, after it has checked the grant of this session, its state, the stored sequence of revocations (missing, or ahead of the present one: `REAUTH_REQUIRED`), and link, epoch, roles and right once more. It hands
  `SignInRules.fulfilled(grant)` to the gate, which then finds nothing missing. The change `PENDING_UAO` → `ACTIVE` stays one conditional update, so two choices at once open one session. An architecture test allows only this caller of `fulfilled`.
- **On top of a running session.** `/oneId/login` refuses to begin while somebody is signed in (`ALREADY_AUTHENTICATED`). But a ONE ID sign-in that was begun before may come back after somebody has signed in by password in another window of the same browser. Then
  `stageDirectLoginChallenge` ends that session **before** the local proof, as row 13 of 3.4 does for the password, and the form asks for the proof of the ONE ID person. `stageDirectLoginChallenge` is not changed, so this stays.

### 3.6 One answer place for scripts

The refusals marked "= page" answer a script (`ajaxResponse=true`) with a redirect or a page. The consent page of OAuth then shows "Please sign in
again." without the reason. `SignInAnswers` gives `{"success":false,"error":"<the text of the page>"}` for **every** refusal; the page `mfaHandler` stays the
answer where a code is asked for (the script reads its form), and a needed change of the password (15, 23) stays a redirect, because the consent page has no
form for it. The rows with J keep their text letter for letter. In the same change `3rdpartyLogin.jsp` returns to its sign-in form on each JSON refusal: today
it keeps the code form open then, which was right only while no refusal of a code came as JSON. This is the one real gap that the comparison with the other
line has shown (section 12), and a difference (section 9).

### 3.7 Room for another second factor

None is built now, and no abstraction for it either: the code has **one** class for the second factor, `SecondFactorProvider`, with the time-based code inside. A code by text message or e-mail, or a passkey, will need later:

- a second provider with its own token class beside it (rule 3: one provider for each token), its own storage, and a fragment of the page `mfaHandler`;
- the name of the method in the waiting challenge, and in `SignInPolicy` the question "is one of the account's methods proven" in place of "is the code proven";
- the same reservation, counting and lockout as `SecondFactorProvider`; they belong to the step, not to the method.

What does **not** change then: the chains, their matchers, the addresses `/mfa/loginMfa` and `/index`, the token check, the session, the gate. That is the room that was asked for. Spring's classes for one-time tokens and passkeys can stand
behind such a provider, but none of their filters or addresses.

### 3.8 Sessions during an update

An update replaces the package and restarts Tomcat. All sessions end, as with every update today, because CARLOS stores none across restarts. What people see:

- the heartbeat of an open window gets `{"valid":false}` and shows the sign-in page as today; the next click leads to `/logoutPage` or `/index`;
- a form that was open and is sent after the restart is refused with 403 as today, because it has no session (the browser keeps what was typed);
- a sign-in that waits for a code or a new password begins again at `/index`;
- SOAP tokens, OAuth and mobile grants, ONE ID grants and links are in the database and stay valid. Lockouts are in memory and are lost, as today.

There is no mixed state: old and new code never see the same session.

## 4. Lockouts, liveness, revocation, timeout, sign-out

| Behaviour | Today | In future | Why not Spring's part |
|---|---|---|---|
| Limits | `login_lock` (address, or account and address), `login_max_failed_times` 3, `login_max_duration` 10 min, `login_local_ip` exempt; IPv6 by /64; folded user names; 10 s wait; capacity limits; admin page "Unlock" | `LoginCheckLogin`, `LoginList`, `LoginInfoBean`, `UnLockController` unchanged; callers are the providers | Spring has events after an attempt, no reservation before it. Counting afterwards lets many attempts run at once |
| Lockouts are stored | in memory only | the same | |
| Liveness | `AccountLivenessResolver`, 30 s cache; dead → session ended; lookup fails → 503 and the session kept, except on `/logout`, `/logoutPage`, `/index`, `/loginfailed` | `AccountLivenessFilter` calls it at the same place. After ending the session it clears the holder. The plug-in point `sec.token.manager` stands in front of it as today (3.1) | Spring keeps the user it once loaded; it has no such check |
| End of sessions after a change of credentials | `AccountAccessRevocationService`: epoch, grants in the transaction, sessions ended at once after the commit, caches cleared, own session goes on with a new number | unchanged. The new number (`request.changeSessionId()`) keeps attributes, so the user stays signed in and, new, the token stays valid (section 5) | `SessionRegistry` marks a session; it ends with its next request. CARLOS ends it at once and releases note locks and previews |
| Several sessions of one user | no limit; list on the admin page from `UserSessionManager` | the same. `maximumSessions` is not used | it would add a limit and a second list |
| Session number at sign-in | old session ended, new one made | `SignInSessionStrategy` → completion service. Spring's `SessionManagementFilter` is off | Spring's strategies copy all attributes |
| Session ends unused | 120 min, `UserActivityFilter` writes one audit row and leads to `/logoutPage?autoLogout=true&…` | unchanged member | |
| Session ends without a click | `INACTIVITY_LIMIT_MINS` (60), `last_request_time`, with its exemptions (heartbeat, `autoRefresh=true`, page files, schedule polls, frames of the sign-in page) | `SessionIdleFilter`: the block (d) of `LoginFilter`, moved without a change, exemption lists included | Spring has no timer |
| ONE ID grant | own filter | unchanged | |
| Cookies | `JSESSIONID`: HttpOnly, SameSite=Lax, path of the context, **Secure not forced** because some clinics run without TLS inside their network | unchanged: `web.xml` | |
| Note locks | `NoteLockSessionHandoff` when the number changes; `OscarSessionListener` when a session ends | unchanged. An architecture test asserts that nothing but the revocation service calls `changeSessionId` | |

**`LoginFilter` splits in step 3** into `AccountLivenessFilter` (a, b), `DeclaredAccess` with `SignInEntryPoint` (c) and `SessionIdleFilter` (d). Two traps:

- *Order.* The idle block runs for signed-in sessions also on **public** addresses (with its exemptions), and after the decision (c). It stays behind the
  `AuthorizationFilter`, not before it.
- *Failure.* The idle block ends the session and leads to `/logoutPage` when its own calculation fails; malformed parameters answer 400. Both `catch` blocks
  move with it.

**What `FhirSmartProtocolFilter.authorize` reads** (`last_request_time`, `LAST_USER_ACTIVITY`) keeps its names; its chain has no idle members, as today.

**Sign-out.** `LogoutController` keeps the address (`POST /logout`, public), the token rule (exempt today, stays exempt), its method and its order. **No handler class of our own; `LogoutController` calls Spring's handler (decided)**: one statement changes, `session.invalidate()` becomes the call of
Spring's `SecurityContextLogoutHandler`, which ends the session and clears the holder. A chain of handlers would have to pass the two ONE ID handles and the number of the login from one to the next through request attributes, and a repair of the release
would no longer fit. The order, which a test states:

| # | Act | Note |
|---|---|---|
| 1 | Is there a session? If not, go on with 6 | none is created |
| 2 | Take out of the session: user, the ONE ID handles (step-up first, then the primary one), the number of the login | |
| 3 | Clear a waiting code and waiting credentials | `PendingMfaChallenges`, `LoginCredentialCache` |
| 4 | **`SecurityContextLogoutHandler.logout`**: the session ends, the holder is cleared | before everything that can fail or wait. The handler ends with `saveContext(empty)`; it gets `SessionUserContextRepository`, which accepts that because the session gives nobody now (3.1). Test: with a ONE ID session, everything behind this line still happens |
| 5 | Audit entry "logout", if there was a user | a failure of the entry is swallowed: the sign-out goes on |
| 6 | `OneIdGrantEnforcementService.clearDeploymentOneIdCookies(request, response)` | on **every** sign-out, also without a session: the assurance and correlation cookies, at the exact paths where they were set |
| 7 | Each cookie of the request expires at the context path and at `/`, except those two kinds | |
| 8 | Request attribute `logoutCompleted` = true | `logout.jsp` shows the notice and does not post `/logout` once more |
| 9 | If there was a ONE ID handle: sign-out at the broker, or the page `brokerLogoutDeferred`; else `/index` | |

Spring's `LogoutFilter` is off: it would answer `/logout` before the method guard and the liveness check, and would leave the page servlet out.
`CsrfLogoutHandler` is not needed: the token lives in the ended session.

**Message to other windows.** `LogoutBroadcastFilter`, `/status/SessionHeartbeat`, `BroadcastChannel` `carlos_logout`, `localStorage` `carlos_logout_signal` and
`/logoutPage` stay untouched. They look at `user` in the session, which stays.

## 5. Forged requests

### 5.1 The parts

| Part (package `app.security.csrf`) | Implements | What it does |
|---|---|---|
| `CsrfTokenShape` | | name `CSRF-TOKEN`, alphabet A–Z and 0–9, eight groups of four with `-`, `SecureRandom`. The one place that the firewall rule is compared with |
| `SessionCsrfTokenRepository` | `CsrfTokenRepository` | token in one session attribute; get-or-create under `WebUtils.getSessionMutex(session)`; never creates a session |
| `HeaderOrFieldTokenHandler` | `CsrfTokenRequestHandler` (extends `CsrfTokenRequestAttributeHandler`) | where the token is read (5.3); no masking (5.4) |
| `CsrfProtectedRequests` | `RequestMatcher` | which requests are checked (5.5) |
| `CsrfRefusalHandler` | `AccessDeniedHandler` | the answers (5.6); reached through the one access-denied handler of the chain (2.5) |
| `SingleContentTypeFilter` | member of `services` and `pages`, before all the others here | several `Content-Type` headers: 400 (2.3) |
| `UploadGateFilter`, `UploadLengthFilter` | member before and after `CsrfFilter` | limits on multipart bodies (5.2) |
| `CsrfTokens` | | `current(request)`: name and value for Java and JSP; the only class that other packages use |
| `CsrfScriptController` | page `/csrfguard` | the client script (5.7) |

`CsrfFilter` itself is Spring's and is not changed: it loads the token, asks the matcher, compares in constant time, calls the handler for refusals.

### 5.2 Order of today's rules on the new parts

| Today, in `CarlosCsrfGuardFilter` | In future |
|---|---|
| Not initialised: 500. Switched off: let through | gone. There is nothing to initialise, and no switch |
| Several `Content-Type` headers: 400, **for every address**, also `/ws/*` (our line; the release has no such check) | SingleContentTypeFilter |
| Multipart body on an address that is checked (or any body method outside `/ws/`) and nobody signed in: 403 before the body is read | UploadGateFilter |
| Multipart without a usable boundary: 400; announced length over 50 MiB: 413 | UploadGateFilter |
| The request is wrapped (`MultiReadHttpServletRequest`); its parts are deleted in the end | UploadGateFilter; the wrapper class is unchanged |
| Token check | `CsrfFilter`. The token in a **header** is compared before the body is read; this order is a rule with two tests of today (`shouldReadNothing_whenTokenInHeaderIsWrong`, `shouldReadNothing_ofOtherMultipartBody`) |
| Parameters that cannot be read: `MalformedRequestParameters.refuse` | the handler catches it in `resolveCsrfTokenValue`, puts it into a request attribute and returns no token; `CsrfRefusalHandler` finds it and answers as today |
| Token right, length not announced: read the texts, over the limit: 413 | UploadLengthFilter, directly behind `CsrfFilter` |
| Token wrong or missing, and the body, read for the token, is over the limit: 413, not 403 | `CsrfRefusalHandler` asks this first (5.6) |
| Token right, but the tokens cannot be made: 503 | if the random source fails, `SessionCsrfTokenRepository` throws `CsrfTokenUnavailableException`; `UploadGateFilter` (it encloses `CsrfFilter`) answers 503 |
| Session gone while the token is made: go on | the repository returns a token that is not stored |

### 5.3 Where the token is read

As today:

- If one of the values of `X-Requested-With` (split at commas, trimmed) is `XMLHttpRequest`: **only** from the header `CSRF-TOKEN`.
- Otherwise: **only** from the field `CSRF-TOKEN` of the form (urlencoded or multipart). A value in the query string is no field: if the query string names
  `CSRF-TOKEN`, the token counts as missing (no page of CARLOS sends it there; section 9).

This is not Spring's rule (it takes the header if there is one, else the parameter). The difference matters: `fetch` calls that set the header without
`X-Requested-With` are refused today and stay refused, so no page can come to depend on a rule that an older package would not accept (way back).

`RequestNegotiation.isAjax` keeps the reading of the list, because the patched client adds a second value `OWASP CSRFGuard Project`. That text stays, too: installed
pages and tests know it.

### 5.4 The token

- **Made** when somebody first needs it: the script `/csrfguard`, the injected tag, a JSP tag, `CsrfTokens.current`. Today it is made with the first request
  of a session. Nobody can see the difference, because each reader gets the same token.
- **One per session**, never changed while the session lives. A sign-in makes a new session and so a new token.
- **Atomic.** Spring's `generateToken` and `saveToken` are two steps. Tried with six parallel first requests of one session: three different tokens, of which
  two are refused later (Exp3). So the repository does both under the session's mutex: `loadDeferredToken` returns a token that calls get-or-create.
  `saveToken(null, …)` removes the attribute; `generateToken` alone is used only without a session and gives a token that is never stored.
- **After `changeSessionId`** (own change of the password) the token stays, because it is in the session. Today other open windows of that session have a
  token that no longer counts, and their next save is refused.
- **No masking** (Spring's `XorCsrfTokenRequestAttributeHandler` is not used). Masking changes the token in each answer against BREACH, an attack on compressed
  answers that contain a secret and text of the attacker. Reasons: (1) nginx does not compress dynamic pages of CARLOS, which is the condition of the
  attack; a packaging test gets that assertion; (2) a masked token is Base64 of twice the length and does not fit the shape that the web application
  firewall lets through (rule 10150 for ten thousands of forms), nor `masterTokenValue`; (3) scripts keep the token of a page for hours and compare it.
  The reference names `CsrfTokenRequestAttributeHandler` as the documented way to do without masking.

### 5.5 Which requests are checked

Methods POST, PUT, DELETE, PATCH, in the chain `pages` only, except these exact addresses:

| Exempt today | In future | Reason |
|---|---|---|
| `/ws/*`, `/ws/rs/*` | no token check in the chain `services` | SOAP and OAuth have no cookie to abuse; REST with a session has `RestCsrfRequestFilter` |
| `/index` | exempt | the sign-in page answers GET only (405 otherwise) |
| `/login` | exempt | the sign-in page makes no session, so there is no token. `BrowserPolicyInterceptor` goes on judging the browser's own statement (`Sec-Fetch-Site`), unchanged. Outside programs, which send no such header, and the OAuth consent page post here, too |
| `/logoutPage`, `/logout` | exempt | a sign-out must work when the session is gone |
| `/oneId/callback` | exempt | comes from the ONE ID provider; protected by `state`, correlation cookie, `iss` |
| `/oneId/backchannelLogout` | exempt | server to server, signed token, `jti` used once |
| `/oneId/login` | exempt | launch nonce and same origin, so that the sign-in page needs no session |
| `/csrfguard` | not exempt | it answers GET only, and GET is not checked |
| `*.ico` | **not** exempt | the exemption was for GET, which is not checked anyway |

`/mfa/loginMfa`, `/forcepasswordresetSubmit`, `/oneId/directChallenge`, `/oneId/uaoSelect` are checked, as today: they have a session.
`/oauth2/consent`, `/admin/mobile` and `/smart/consent` are checked in the chain, as today, and once more by themselves; the second check now asks
`CsrfTokens` (its codes 503 and 403 with their own error names stay).

The list stands in `CsrfProtectedRequests` with the reason beside each entry. A test takes every POST, PUT, DELETE and PATCH address of `page-routes.tsv` and
asserts 403 without a token, except for this list. The matcher compares `ContainerRequestPath`, so `/%6Cogin` and `/login` are the same address.

`carlosFormSubmission`, `demographicVersion` and the like are not touched; they are no protection against forged requests.

### 5.6 Answers

| Case | Today | In future |
|---|---|---|
| Token wrong or missing, page or script | `sendError(403)` → error page with 403 | the same |
| A form that says itself what to answer (`refusalIfRead()`): upload refused | 400, `RefusalNotice` with `upload.refused.form` | the same |
| Too large | 413 | the same |
| Several content types, no boundary | 400 | the same |
| No session at all | 403 (`ValidateWhenNoSessionExists`) | the same; no session is created by the refusal (tried) |
| REST with a session | 403 JSON `CSRF_FORBIDDEN` | the same class |
| Answer header `CSRF-TOKEN` on requests by script, which CSRFGuard sends today | the token | not sent. The client script goes on without it (`carlos-csrfguard.js`, tolerates its absence), because the token of a session never changes; no other script reads it |
| Redirects | CSRFGuard's wrapper takes line breaks and `%0D`, `%0A` out of the target | the wrapper goes. Tomcat replaces a raw line break in a header by a blank, so nobody can add a header; an encoded one stays encoded in the address |
| Expired page of ONE ID sign-in | 303 to `/index?login=oneIdExpired`, only reached when an overlay had put `/oneId/login` under the check | gone with the overlay; the controller answers this case itself today |

`CsrfRefusalHandler` asks in this order, which is that of today: parameters that cannot be read (their own answer) → body too large (413) → a form that says itself what to answer (400) → 403. If "token missing" came before "too large", a large upload
without an announced length would get 403 in place of 413.

It also writes the log line that the CSRFGuard action writes today, `CSRF violation: (user:…, ip:…, method:…, error:…)` at level ERROR, through `LogSafe`, because administrators search for it; only the words behind `error:` become ours. **The line goes on going to `logs/csrf.log`**, the file that the packages rotate and
the manual names: `log4j2.xml` binds the appender `CsrfFile` to the logger `org.owasp.csrfguard` today; step 4 binds it to the logger of `CsrfRefusalHandler` with the same level, the same format and `additivity="false"`, so the line also stays on the console. The
handler never logs the exception: the text of Spring's `InvalidCsrfTokenException` contains the token that was sent. Test: a refused request leaves one line in that appender, without a token and without a query string.

### 5.7 The script and its injection

- `CsrfScriptController`: `@GetMapping("/csrfguard") @PublicPage`, bare answer. It takes over the session gate (filter 30): without `Sec-Fetch-Site` absent
  or `same-origin` **and** a session that has begun to sign in (`user`, `loginCredentialsToken`, a pending second factor, pending ONE ID proof) it answers
  the comment line of today with 200. It never creates a session.
- With a session: `carlos-csrfguard.js` with its placeholders filled. The template stays where it is, with its BSD notice, its patches and its name. Values
  that `Owasp.CsrfGuard.properties` gave (`INJECT_FORMS` true, `INJECT_GET_FORMS` false, `INJECT_FORM_ATTRIBUTES` false, `INJECT_ATTRIBUTES` false,
  `INJECT_XHR` true, `INJECT_DYNAMIC_NODES` true, `TOKENS_PER_PAGE` false, `DOMAIN_STRICT` true, `ASYNC_XHR` true, `UNPROTECTED_EXTENSIONS`, `X_REQUESTED_WITH`)
  become constants of the class. Name, token, context path and origin are filled per request, **as JavaScript string content** (they are safe today by
  alphabet; the encoder makes it a rule).
- The line `var masterTokenValue = '…';` is a contract: `csrfTokenFetch.js` reads it by regular expression.
- Headers as today: `text/javascript; charset=utf-8`, `Cache-Control: private, no-cache, no-store`, `Cross-Origin-Resource-Policy: same-origin`; 403 when the
  `Referer` names another host. No ETag (useless with `no-store`).
- Test: for a fixed token, host and context the answer equals, byte for byte, the answer of CSRFGuard's servlet, recorded before step 4.
- `CsrfGuardScriptInjectionFilter` keeps its name and its place; only "is CSRFGuard there" goes, and the 503 follows
  `CsrfTokenUnavailableException`. Its places, its limit of 512 K characters and its exclusions stay.

### 5.8 What reads the token today, and what changes there

| Reader | Change |
|---|---|
| 31 JSPs with `<csrf:tokenname/>` and `<csrf:tokenvalue/>` | only the `taglib` line: own `WEB-INF/csrf-token.tld`, uri `carlos-csrf`, the same two tag names, over `CsrfTokens`. Values pass `SafeEncode` |
| `csrf-token.jspf`, `csrfTokenFetch.js`, `csrfTokenReady.js`, `carlosCsrfForm.js`, `carlos-ajax.js`, `sorter.js`, `oscarMDSIndex.js` and about 60 other scripts | none |
| `RestCsrfRequestFilter`, `MobileStaff`, `FhirSmartAuthorizeFilter`, `DemographicPhonePostback` | `CsrfGuard.getInstance()…` → `CsrfTokens` |
| `RequestNegotiation` and about 17 classes that only know the name | constant `CsrfTokenShape.NAME`, or left as they are |
| `web.xml` listeners `CsrfGuardServletContextListener`, `CsrfGuardHttpSessionListener`, servlet `CsrfServlet`, parameter `Owasp.CsrfGuard.Config` | removed |

**Installed eForms** (fixtures `scripts/fixtures/eform/`): they know nothing of the token. The injected script adds it when a form is submitted, also by `form.submit()`
in old Prototype code, in inserted HTML and with controls that have numbers as names; `XMLHttpRequest` gets the header. They post to `eform/addEForm(.do)`,
`efmPrintPDF.do`, `efmOpenEformByName.do`, `/ws/rs/tickler/add`. Because script, name, shape and places stay, nothing changes for them. The proof is the set of
browser checks in step 4, run with those fixtures, not this sentence.

### 5.9 Settings and the firewall

- `WEB-INF/Owasp.CsrfGuard.properties` goes. Its values are constants with reasons (5.5, 5.7). An own `Owasp.CsrfGuard.overlay.properties` on the class path
  has no effect any more; if one exists at the start, CARLOS logs one warning that names the file. It is not a documented setting of CARLOS and
  `carlos.properties` has no key for it.
- Rules 10150 and 10151 stay letter for letter; so `carlos-podman`, which ships the same rules, needs no change. `scripts/waf/check-clinical-policy.py` reads `TokenLength` out of the
  properties file today; it then reads the pattern from `CsrfTokenShape.java`, and `CsrfTokenShapeUnitTest` compares both with the text of the rule and
  1000 made tokens.
- Libraries out: `csrfguard`, `csrfguard-extension-session`, `csrfguard-jsp-tags` 4.5.0-jakarta; in: `spring-security-web` (already in step 1). Then
  `NOTICE.md`, the licence list, `dependencies-lock.json`, `.mvn/checksums/checksums.sha512`, the generated SBOM. A test (`banned dependency` in the enforcer, as for
  JDOM) keeps CSRFGuard out. The BSD notice of the client template stays in `NOTICE.md`, because the script stays.

## 6. Headers

### 6.1 Values

"Page" = what the browser gets from Tomcat. In the packages nginx removes some of them and sets its own (6.4).

| Addresses | Header | Value today | Writer |
|---|---|---|---|
| all | `Content-Security-Policy` | `frame-ancestors 'self'; base-uri 'self'; object-src 'none'; form-action 'self'` | `ContentSecurityPolicyBaseline` (own `HeaderWriter`; `ContentSecurityPolicyHeaderWriter` can hold one text for all addresses only) |
| `/oauth2/consent`, `/smart/consent` | same | `frame-ancestors 'none'; base-uri 'self'; object-src 'none'; form-action 'self'`; on GET the page itself may widen `form-action` to the registered origin | same, with a table address → base |
| `/common/OntarioMDRedirect` | same | base with `form-action 'self' https://www.ontariomd.ca` | same |
| `/ws/oauth/authorize` GET, HEAD | same | base; `form-action` set by `AuthorizeResource` for the registered callback | same |
| all | `X-Frame-Options` | `SAMEORIGIN`; a page's `DENY` stays | Spring `XFrameOptionsHeaderWriter(SAMEORIGIN)` |
| all | `X-Content-Type-Options` | `nosniff` | Spring `XContentTypeOptionsHeaderWriter` |
| all | `Referrer-Policy` | `same-origin`; a page's `no-referrer` stays | Spring `ReferrerPolicyHeaderWriter(SAME_ORIGIN)` |
| all | `Permissions-Policy` | `camera=(), microphone=(), geolocation=()` | Spring `PermissionsPolicyHeaderWriter`, behind `DelegatingRequestMatcherHeaderWriter` |
| `/encounter/chartspace` GET | same | `camera=(self), microphone=(), geolocation=()` | same, second writer |
| all | `X-Permitted-Cross-Domain-Policies` | `none` | Spring `StaticHeadersWriter` (7.1.3 has no writer of its own for this header) |
| all | `Cross-Origin-Resource-Policy` | `same-origin` | Spring `CrossOriginResourcePolicyHeaderWriter(SAME_ORIGIN)` |
| all | `Cross-Origin-Opener-Policy` | `same-origin` | Spring `CrossOriginOpenerPolicyHeaderWriter(SAME_ORIGIN)`, behind a matcher |
| `/web/dashboard/display/sharedOutcomesDashboard` | same | `same-origin-allow-popups` | same, second writer |
| endings `.jsp`, `.jsf`, `.json`, and addresses without an ending | `Cache-Control` | `no-store, no-cache, must-revalidate` | `CachePolicyHeaderWriter` (own; Spring's `CacheControlHeadersWriter` has another text and knows no groups) |
| `.js`, `.css` outside `/library/`, unless `?v=` is this build | `Cache-Control` | `no-cache` | same |
| the same with `?v=` of this build | `X-Carlos-Asset-Build` | `current` | same |
| all | `Strict-Transport-Security`, `X-XSS-Protection` | not sent by Tomcat | not configured (Spring's defaults are switched off with `headers.defaultsDisabled()`); HSTS belongs to nginx |
| `/logout` | `Clear-Site-Data` | not sent | not added |

Headers that belong to one view stay with the view: the policies of eForms, of the form engine, of documents (`sandbox`), of reports for Ontario, the
nonce policies of `annotateDocument.jsp`, `mainMenu.jsp`, `documentsInQueues.jsp`, the pages of ONE ID, `BrowserPolicyInterceptor` with `Vary`,
`Cross-Origin-Embedder-Policy-Report-Only` and the reporting policy. They describe the content of one page, not a group of addresses.

### 6.2 Three rules of today that a header writer alone cannot keep

1. **Intersection.** When a page sets its own policy, the base is sent as well, as a second header, so that the page can only be stricter. On the addresses
   with their own base the page's value replaces the base if it begins with the fixed part of it, followed by `; form-action `, or equals the base.
2. **After `reset()`.** `response.reset()` removes headers; today the wrappers set the security headers and the base policy again, but **not** `Cache-Control`
   and `X-Carlos-Asset-Build`. So the writers form two groups: security (again after `reset()`) and caching (once).
3. **After the page**, if nothing is committed: `X-Frame-Options` other than `DENY` and `Referrer-Policy` other than `no-referrer` go back to the value of
   the table, and so do the other fixed headers, whatever a page has set. If no policy is there, the base is set. **This rule is code of the guard**, moved from `setFixedSecurityHeaders`; running Spring's writers a second time
   cannot do it: `XFrameOptionsHeaderWriter` always overwrites, so it would turn a page's `DENY` into `SAMEORIGIN`, and the others never overwrite, so a value that a page has weakened would stay.

Spring's `HeaderWriterFilter` writes when the response is committed, and its writers, except the one for `X-Frame-Options`, do not overwrite an existing header. Tried on Tomcat 11 (Exp2):

| Way | Plain page | Page by forward, `suspendWrappedResponseAfterForward=true` (Tomcat's default) | the same with `false` (CARLOS's `context.xml`) | `reset()`, then `sendError` | Policy set by a page |
|---|---|---|---|---|---|
| Spring's default (at commit) | all | **none** | all | lost after an include | base missing |
| `shouldWriteHeadersEagerly = true` | all | all | all | **lost** | base missing |
| eager, with a guard | all | all | all | all | both |

So: `HeaderWriterFilter` with eager writing, and directly behind it **`AnswerHeaderGuardFilter`**, which keeps the three rules: its
response wrapper adds the base to a policy that a page sets, ignores a blank policy, and runs the security writers again after `reset()`; behind the
chain it does rule 3. This is `ResponseDefaultsFilter` with its wrapper, without its own list of headers. It also sets the encoding of request and answer and strips the weak mark of ETags where `web.xml` asks for it
today. The class is derived from `ResponseDefaultsFilter` (licence: section 10).

The result does not depend on `suspendWrappedResponseAfterForward`. Clinics that kept an old Tomcat file get the headers, too.

### 6.3 Error pages and refusals

`sendError` and an uncaught exception lead to a second pass, the dispatch ERROR, which shows `errorpage.jsp`. Today `ResponseDefaultsFilter` runs there again and **sets**; it does not only add. **The headers of the error page win**, and that stays:

| Header | On the error page, today and tomorrow |
|---|---|
| `Content-Security-Policy` | the **base alone**. What the failed page had set goes: no `sandbox` of a document and no nonce policy may be left over, or the error page is drawn under it |
| `X-Frame-Options`, `Referrer-Policy` | a page's `DENY` and `no-referrer` stay; everything else is the value of the table |
| `Cache-Control` | `no-store, no-cache, must-revalidate`, judged by the page that is shown (`/WEB-INF/jsp/error/errorpage.jsp`), not by the address that failed. So a failed `/doc/FAKE.pdf` is not stored either |
| `Cross-Origin-Opener-Policy` | judged by the address that failed (`ERROR_REQUEST_URI`) |
| the other fixed headers | the value of the table |

So `AnswerHeaderGuardFilter` runs in the chain `errors` as in the others, and there it first **sets** the base and the caching group (`setHeader`), then lets the page be shown, then does rule 3. `HeaderWriterFilter` does not run on error dispatches
(`OncePerRequestFilter`); it is not needed there. The table was tried by the reviewer with today's class. Recorded for addresses with and without an ending, after a page that has set `sandbox` and `DENY`.

Refusals **in front of the chains** call `AnswerHeaders.write(request, response)` themselves, before they answer: `RequestRejectedHandler` of the firewall (400) and `RateLimitFilter` (429; for the addresses of the mobile app, of SMART on FHIR and for `/oneId/backchannelLogout` it writes JSON itself, and
no error page follows that could bring the headers). Its own `Cache-Control: no-store` and `Retry-After` come after that and win, as today.

### 6.4 nginx

`debian/assets/nginx/proxy-params.conf` hides `X-Frame-Options`, `X-Content-Type-Options`, `Referrer-Policy`, `Cross-Origin-Resource-Policy`, `Permissions-Policy`,
the reporting policy, `Cache-Control`, `Pragma`, `X-Carlos-Asset-Build` and HSTS from Tomcat and sets its own (`snippets/carlos-emr-headers.conf`). It does **not**
hide `Content-Security-Policy` and `Cross-Origin-Opener-Policy`: both arrive, and the browser applies all policies together. Nothing changes there. The two
layers are tested apart: recording at Tomcat's port, and one run through nginx in the package test.

### 6.5 How equality is shown

The recording has the headers of each request, names in any case, values exact, **repeated headers in order** (two policies are not one with a comma).
Step 2 is ready when the comparison shows no difference on every recorded request, and the static table above is a test (`AnswerHeadersTest`: address group
× method × kind of answer (page, forward, redirect, `sendError`, exception, `reset()`, file, firewall refusal)).

## 7. The five steps

Rules for all steps:

- **No step begins before the recording exists.** The recording of today's behaviour (`security/RECORDING.md`, its programs in `security/bin`, its result in `security/golden`) is
  complete for the part that the step touches, with the cases of `security/record-also.md`, and green against the unchanged code of our line. **After** it: the same run, no difference except those of
  section 9, each named in the register of differences.
- Each step is one series of commits that builds, passes and could be shipped alone.
- No step has a database migration, changes a stored secret or value, or reads a new key of `carlos.properties`. A clinic goes back by installing the
  previous package on the same database. (If the same release carries migrations of other work, their rules apply; nothing here adds one.) There is no
  switch "old sign-in / new sign-in" in the product: two ways into a clinical system are twice the surface, and one of them would never be tested.
- No class is renamed. Lists that name classes go with the step that deletes the class: `scripts/coverage/floors/` (one file for each class), `scripts/playwright-suite.json`,
  `pom.xml` exclusions, `docs/`.
- An independent reviewer signs each step off with the attacks of section 8 that belong to it.

### Step 1: the chain stands and carries today's filters

| | |
|---|---|
| Add | `spring-security-web` in `pom.xml` (version from the property that the other three modules use; the resolver's checksum list and the lock file after it). Package `app/security`: `WebSecurityConfiguration`, `AddressMatcher`, `ContainerFilterMember`, `CanonicalHttpFirewall`, `RequestRefusal` (`RequestRejectedHandler`), `ServletAccess` with its check at the start, `package-info`. `log4j2.xml`: `org.springframework.security` and `app.security` at WARN beside the entries for Spring's other packages, and the note for clinics with an own log configuration (2.7) |
| Change | `web.xml`: filters 1 to 5 stay; then the proxy; then the four mappings for forwards; every other filter and mapping goes. The two security constraints (`riskcalc`, `/monitoring`) stay. `applicationContext.xml`: the configuration class. Filters 15, 18, 22 are beans, because they are used in both places; their `@Bean` methods call `init` once (2.7) |
| Delete | `CanonicalRequestPathFilter` as a filter (its rule moves into the firewall, with its test) |
| Chains | all six, by matcher. `mobile` and `fhir` in their final form (today nothing behind 9 and 10 runs there). `services` and `pages` carry 7, 8, 11 to 13, 15 to 30 unchanged and in today's order. No Spring member but the empty context; `LoginFilter` still decides |
| Tests before | `WebXmlRequestBoundaryOrderUnitTest`, `RequestBoundaryFilterOrderIntegrationTest`, `WebXmlSecurityConfigUnitTest`, `CanonicalRequestPathFilterUnitTest`, `EncodedPathGuardIntegrationTest`, `CarlosMonitoringFilter*Test`: they state the order today. New: `FilterOrderTraceTomcatIntegrationTest` starts the shipped `web.xml` with recording filters and writes down, for 40 addresses and each dispatcher, which filters ran in which order |
| Tests after | the same statements, read from the chains instead of `web.xml` (`SecurityChainMembersUnitTest` with `filter-chains.tsv`); the trace test equal in every row; `SpringRequestLoggingUnitTest` with `FilterChainProxy`, `CsrfFilter`, `ProviderManager`, `StrictHttpFirewall` and one class of `app.security` added to its list; `CanonicalHttpFirewallUnitTest`: the 36 addresses of Exp5 and those of `CanonicalRequestPathFilterUnitTest`; `ServletAccessUnitTest`: start refused for an undeclared servlet; `AddressMatcherTomcatIntegrationTest`: B1 to B3 |
| Risk | JavaMelody's filter expects to be started by the container. If it does not run as a member, it stays in `web.xml` before the proxy, behind 4 and 5; that costs nothing but one line in the table. Second: a filter that is started twice or never (`init`, `destroy`). The adapter owns both, and the trace test shows it |
| Noticed by | start of the server; package test; every browser check |

### Step 2: headers

| | |
|---|---|
| Add | `ContentSecurityPolicyBaseline`, `CachePolicyHeaderWriter`, `AnswerHeaders` (the table of section 6 as a list of writers), `AnswerHeaderGuardFilter` |
| Change | `WebSecurityConfiguration`: headers with `defaultsDisabled()`, eager, guard behind them; chain `errors`, where the guard **sets** (6.3). `web.xml`: 2 and 3 go. `RequestRefusal` and `RateLimitFilter` call `AnswerHeaders.write` before they answer. Constants that other classes read from `ResponseDefaultsFilter` (`MobileStaff` does) move with them |
| Delete | `CrossOriginOpenerPolicyFilter`, `ResponseDefaultsFilter`, `ResponseDefaultsFilterResponseWrapper` |
| Tests before | `CrossOriginOpenerPolicyFilter{Unit,Integration}Test`, `ResponseDefaultsFilterUnitTest`, `ResponseFilterLifecycleIntegrationTest`; new `AnswerHeadersTest` (6.5), first against the old filters, with the rows of 6.3: an error at an address with and without an ending, after a page that has set `sandbox` and `DENY`; 429 and 400 from in front of the chains |
| Tests after | `AnswerHeadersTest` unchanged and green, with both values of `suspendWrappedResponseAfterForward`; `AnswerHeaderGuardFilterUnitTest`, `CachePolicyHeaderWriterUnitTest`; header recording; package test through nginx |
| Risk | a header lost on one kind of answer (forward, `reset`, `sendError`, 304, `HEAD`, files); a policy that got weaker because two became one; encoding of posted forms (the guard sets it before anybody reads a parameter; of the filters in front only 4 and 5 see the request, and they read none: checked) |
| Noticed by | the test; browser console in the browser checks (`csp` violations are collected there); accents in posted text (`PostedFormTomcatIntegrationTest`, `CsrfGuardForwardCharsetTomcatIntegrationTest`) |

### Step 3: sessions, liveness, sign-out

| | |
|---|---|
| Add | `SessionUserContextRepository`, `PublicAddresses`, `DeclaredAccess`, `SignInEntryPoint`, `AccountLivenessFilter` (with the plug-in point as it works today), `SessionIdleFilter` |
| Change | chains get *SecurityContextHolderFilter* with the repository, *AnonymousAuthenticationFilter*, *ExceptionTranslationFilter*, *AuthorizationFilter* at the place of `LoginFilter`; `LoggedInUserFilter` refreshes the holder; `LogoutController` ends the session through Spring's `SecurityContextLogoutHandler`, one statement; nothing else in it changes (section 4). Classes that ask `LoginFilter` for its lists (`OneId…`, `CsrfGuardScript…`, tests, the check of `@PublicPage` at the start) ask `PublicAddresses` and `SessionIdleFilter` |
| Delete | `LoginFilter` |
| Tests before | `LoginFilterUnitTest`, `SecurityTokenManagerUnitTest`, `UserActivityFilterUnitTest`, `LoggedInUserFilterUnitTest`, `LogoutControllerUnitTest`, `LogoutBroadcastFilter*UnitTest`, `WebServiceSessionInvalidatingFilterUnitTest`, `OneIdBoundaryAndGrantEnforcementUnitTest`, `MalformedRequestParametersTomcatIntegrationTest`, `AnonymousLocaleNoSessionIntegrationTest`. New: "the matrix", `AddressAccessMatrixTomcatIntegrationTest`: every address of `page-routes.tsv` and every servlet × (nobody, pending sign-in, signed in, dead account, lookup fails, idle, renderer inside and outside its grant) × (page, script, REST) → status and target, first against `LoginFilter` |
| Tests after | the matrix, unchanged. New (`SessionUserContextRepositoryUnitTest`, `SecurityHolderTomcatIntegrationTest`, `AccountLivenessFilterUnitTest`, `SessionIdleFilterUnitTest`, further cases in `LogoutControllerUnitTest`): holder and session agree for every row; no session is created for a stranger; the holder is empty after each request; the order of the sign-out (section 4), also when the audit entry fails and when a ONE ID session ends: cookies expired, notice shown; the repository accepts an empty context after the end of a session and refuses it before; a token manager of the test tree signs somebody in within the first request, and the body of the OAuth consent form can still be read; two windows |
| Browser checks | session-heartbeat-timeout, multiple-session, session-state-two-window-isolation, chart-session-state-two-window, session-clinical-recovery, logout-broadcast, logout-redirect, logout-session-invalidation, audit-log-session, ws-rest-auth-csrf-path-hardening |
| Risk | **a page open to strangers** or a clinic that is thrown out. The first is covered twice: by the matrix, and by the page servlet, which asks for the right itself. Plain servlets have only the chain and their own check, so the matrix has each of them |
| Noticed by | the matrix; `ServletAccess` at the start |

### Step 4: forged requests

| | |
|---|---|
| Add | package `app/security/csrf` (5.1), `SingleContentTypeFilter` in `services` and `pages`, `WEB-INF/csrf-token.tld`; Spring's `DelegatingAccessDeniedHandler` as the one access-denied handler (2.5) |
| Change | `RestCsrfRequestFilter`, `MobileStaff`, `FhirSmartAuthorizeFilter`, `DemographicPhonePostback`, `RequestNegotiation`; the taglib line of 31 JSPs; `CsrfGuardScriptInjectionFilter`; `log4j2.xml`: the logger of `CsrfRefusalHandler` writes `logs/csrf.log` in place of `org.owasp.csrfguard` (5.6); `web.xml`: two listeners, servlet, session gate, parameter go; `scripts/waf/check-clinical-policy.py`; test helpers `CsrfGuardFixture`, `JspRenderServer`; `docs/csrf-protection-architecture.md`; `NOTICE.md`, lock file, checksum list, enforcer rule |
| Delete | `CarlosCsrfGuardFilter`, `CsrfGuardScriptSessionGateFilter`, `Owasp.CsrfGuard.properties`, three libraries |
| Tests before | `CarlosCsrfGuardFilter{Multipart,ValidationFailure}IntegrationTest`, `CsrfGuardConfigurationRegressionTest`, `CsrfGuardContainerPath*IntegrationTest`, `CsrfGuardScriptSessionGateFilterUnitTest`, `CsrfGuardScriptInjectionFilterUnitTest`, `Alpha20MutationCsrfIntegrationTest`, `ExpiredOneIdLoginPageIntegrationTest`, `NativeFormCrossSiteIntegrationTest`, `RestCsrfRequestFilterUnitTest`, `CredentialFormWafExclusionRegressionTest`; recorded text of `/csrfguard` for a fixed token. New: `CsrfDecisionTomcatIntegrationTest`, the table "address × method × (no token, wrong, other session's, in header with and without the mark, in field, in the address) × (form, multipart, script) → answer", first against the old filter |
| Tests after | the same, unchanged except for the token in the address. New: `SessionCsrfTokenRepositoryUnitTest`: parallel first requests get one token; `HeaderOrFieldTokenHandlerUnitTest`; `CsrfTokenShapeUnitTest`: the shape against the firewall rule; `SingleContentTypeFilterUnitTest` and Tomcat: two `Content-Type` headers on `/ws/services`, `/ws/rs`, `/ws/oauth` and a page: 400; `UploadGateTomcatIntegrationTest`: a body over the limit without an announced length and without a token in the header: 413; `CsrfRefusalHandlerUnitTest`: each refusal leaves one line in `csrf.log`, without a token; `CsrfScriptControllerUnitTest`: the script letter for letter |
| Browser checks | csrf-negative-matrix, csrf-runtime-forms (all three), csrf-xhr-token, csrfguard-client-browser-check, allergy-injected-form-csrf, typed-percent-keeps-session; all eForm checks with the fixtures `old-prototype-imitation.js`, `apcache-renderer-bridge.html`, `test-pattern.html`; uploads of 1 KB, 49 MB and 51 MB; firewall check (`check-clinical-policy.py`) with a real token of the new source |
| Risk | **saves that are refused**, noticed by users as lost work. Old eForms are the most exposed. Therefore the client script is not touched in this step, and its text is proven equal |
| Noticed by | the log line "CSRF violation" in `logs/csrf.log` (same file, same beginning) |

### Step 5: sign-in, second factor, ONE ID

| | |
|---|---|
| Add | package `login/auth` (3.2) |
| Change | `Login2Action` keeps its name and calls the parts; `OneIdDirectLoginService`: acts 2 to 7 of 3.5 go to `OneIdProofProvider`, the call of the completion service to `SignInSessionStrategy`, which is then its only caller; `completeAfterUaoSelection` hands the gate `SignInRules.fulfilled`; `3rdpartyLogin.jsp` (3.6) |
| Unchanged | `LoginCheckLogin`, `LoginCheckLoginBean`, `LoginList`, `LoginCredentialCache`, `PendingMfaChallengeCache`, `PendingMfaChallenges`, `PinCredentials`, `TotpGenerator`, `SecurityDao`, `AccountAccessRevocationService`, `AccountLivenessResolver`, `NativeLocalAuthBridge`, `OneIdLocalProofReservation`, `WsUtils`, `AuthorizeResource`, all ONE ID controllers, all pages |
| Order inside | first `SignInAnswers` (answers only), then the providers one by one (password, new password, second factor, ONE ID), each with its tests, last the strategy |
| Tests before | `Login2ActionForcedPasswordResetUnitTest`, `LoginCheckLogin*`, `LoginLockoutConcurrencyUnitTest`, `LoginPasswordWhitespaceUnitTest`, `PendingMfaChallengeCacheUnitTest`, `TotpGeneratorUnitTest`, `OscarSessionListenerMfaCleanupUnitTest`, `PrimarySessionCompletionServiceUnitTest`, `LoginJspMigrationRegressionTest`, the ONE ID tests. New, all first against the unchanged code: **the transition table 3.4 as a test** (`SignInTransitionTableIntegrationTest`), every row **for each session before** (nobody, B, C, signed in as the same and as another person, signed in but past the idle limit) with status, target, session attributes, session kept, ended or new, counted or not, audit row, waiting mobile request kept or gone; for pages and for scripts. The rows 6, 11, 12, 16, 20 and 30 are only here, with stand-ins: a running server cannot be made to show them reliably. **The switches as a second test** (`SignInSwitchesIntegrationTest`): `mandatory_password_reset`, `mfa.enabled` and `mfa.legacy.pin.enable`, each on and off, × account (flag, no factor, factor set up, factor not set up, PIN demanded at this address) × sign-in by password and by ONE ID → the steps that are asked for, in their order. **The order of 3.5 as a third** (`OneIdProofOrderIntegrationTest`): each act refused, with what is stored, counted and used up |
| Tests after | the three, unchanged except the column for scripts. New: `SignInPolicyUnitTest`: the five lines of 3.2. `SignInSessionStrategyUnitTest`: a sign-in with an open step is refused; the repository refuses `ProvenSignIn`. One test for each of the four providers. `SignInTokenUnitTest`: one provider for each token; no token keeps its credentials after the request, also after an exception; none shows them in `toString()`. `SignInAnswersUnitTest`: a script gets JSON for every refusal. `SignInArchitectureUnitTest`: one caller each of the completion service and of `fulfilled` |
| **Two tests by name** | **`OneIdSignInRefusalIntegrationTest.shouldLeaveNoPendingGrant_whenRefusedInsideTransaction`** (MariaDB, real commit): the account revoked, the provider record gone, the gate refuses, each inside act 11, by the first form and by the choice of the organization. Afterwards the row in `oneid_browser_grant` is `REVOKED` and not `PENDING_…`, its tokens are handed to the clean-up, the outcome is that of 3.5. The first two are green against the old code, the third is red until the strategy exists.<br>**`SignInRulesUnitTest.shouldRefuseFulfilled_unlessDirectLoginAwaitsOrganization`**: `fulfilled(grant)` throws for a step-up grant in `PENDING_UAO`, for a `DIRECT_LOGIN` grant in every other state, and for none |
| Browser checks | login-playwright, login-mfa, login-no-pin, login-pin-length, login-oauth-session, login-legacy-intake, login-failure-host-header, login-agreement-display, oneid, deb-login |
| Risk | **a clinic locked out, or somebody let in without the second factor.** Against the first: tables and stored secrets are not touched, so the previous package works at once with every account. Against the second: `SignInPolicy` is asked twice, by two callers, from the stored account and the same rules of the clinic; for the steps of a sign-in no other class reads the switches |
| Noticed by | the sign-in audit entries (their number and kinds per day must not change); support |

After step 5: `docs/web-pages.md`, `docs/csrf-protection-architecture.md`, `docs/session-management-and-logout-broadcast.md`, `docs/response-filter-lifecycle.md`,
`docs/Password_System.md`, a new `docs/web-security.md` with sections 1 to 6 as they were built.

For the owner (closed to us): `CLAUDE.md` (sections on CSRF, filters, `LoginFilter`), `.github/spotbugs/spotbugs-exclude.xml` and `.github/agents/*` name classes that
go; the texts for these changes are delivered with the step that needs them.

## 8. Attacks to try

Each line is a test case. "Expect" is what today's release does, unless section 9 says otherwise. Where: U unit, T embedded Tomcat with the shipped chain, B browser, P
installed package.

**A. Sessions**

| # | Attack | Expect | Where |
|---|---|---|---|
| A1 | Give the victim a session number, let them sign in, use the number | the old number is dead; the new one was never known | T |
| A2 | The same at the step to the second factor and at the forced change | new number at each | T |
| A3 | Put attributes into the session before the sign-in (preferences, prescriptions) and look for them after it | only the two that are copied on purpose | T |
| A4 | Use a session with a waiting second factor, or waiting new password, for each protected address and servlet | as a stranger | T, matrix |
| A5 | Stop the thread between "user is set" and "completion ends" and send a second request with the new session | as a stranger (`PENDING_PRIMARY_COMPLETION`) | T |
| A6 | Revoke the account while its sign-in runs, at each step | refused, no session left, audit entry | T |
| A7 | `saveContext` with another person's `SignedInUser`, with a `UsernamePasswordAuthenticationToken`, with `ProvenSignIn` | exception, session unchanged | U |
| A8 | Read `SecurityContextHolder` in a pool thread after a request, and in the next request of the same thread, also after an exception, a `sendError`, a firewall refusal | empty | T |
| A9 | `;jsessionid=<number>` in the address without the cookie | ignored (cookies only) | T |
| A10 | Sign out in one window, act in the other; browser back after the sign-out | signed out; nothing from the cache | B |
| A11 | Two sessions of one user; change the password in one | the other ends at once, the own one stays with a new number, note locks move | T |
| A12 | Database away during the liveness check | 503, session kept; `/logout` works | T |
| A13 | Let the heartbeat run for more than 60 minutes without a click | session ends | T with a clock |
| A14 | One workstation, two persons: while the first is signed in, send `/login` with a wrong password of the first, of the second, of an unknown name | the first stays signed in each time | T, record |
| A15 | The same with the right password of the second, without and with a second factor that is set up, with one that is not, and with a new password due | the session of the first is dead at once in all four cases, in the last three before the second has finished; the old number opens nothing | T, record |
| A16 | `/login` with right and wrong password on top of a session past the idle limit | `/logoutPage`; the form is not looked at, nothing is counted, no new session | T with a clock, record |
| A17 | `saveContext` with an empty context while somebody is signed in, and after the session has ended | exception and session unchanged; accepted | U |
| A18 | Sign out of a ONE ID session, also with the audit log failing: look at the cookies, the notice, the grant | all ONE ID cookies expired at their own paths, notice shown once, grant ended | T |
| A19 | `sec.token.manager` with a class of the test tree: right token, wrong token, `request_token=true`, parameter `token` in the body of the OAuth consent form, a revoked provider | signed in within the same request; refused with an audit entry; answered by the class; the form still reaches the consent page; refused | T |

**B. Addresses**

| # | Attack | Expect | Where |
|---|---|---|---|
| B1 | For 60 protected and 20 public addresses: `%`-encoded letters, upper case, `//` inside, leading `//`, `/./`, `/../`, `;x`, `;jsessionid=x`, trailing `/`, `.do`, `%2e`, `%2f`, `%5c`, `%00`, `%0a`, overlong UTF-8, `..;/` | the same chain, the same decision and the same servlet as for the plain form, or 400 | T, raw socket |
| B2 | Matcher against container: for all addresses of B1 `AddressMatcher` and `getHttpServletMapping()` name the same group | equal | T |
| B3 | `/login/../provider/…`, `/index/;/…`, `/ws/rs/../services/…`, public prefix + protected rest (`/css/../`, `/loginResource/..;/`) | 400 | T |
| B4 | `Host`, `X-Forwarded-Host`, `X-Forwarded-For`, `X-Original-URL`, `X-Rewrite-URL`, absolute form of the request line | no influence on chain, redirect or lockout, except from trusted proxies | T |
| B5 | Undeclared servlet in `web.xml`; page handler without a right; page route below `/ws/` | the start stops | U |
| B6 | `/WEB-INF/jsp/…`, `/web.xml`, `*.jsp` directly | 404 | T |
| B7 | Handler that forwards or includes to an address with another right; public page to a protected one | the second right is asked | T |
| B8 | A request that ends in the error page: does it run handlers, does it need a sign-in, does it show the user of another request | no | T |
| B9 | `startAsync` in a test servlet | refused | T |
| B10 | 10 000 malformed addresses in a minute from one client, direct and through a proxy | 400, then 429; the log names the client, not the proxy | T |
| B11 | The four servlets for the render browser, and pages with a render grant, from another machine; from this machine with `X-Forwarded-For`, `Forwarded`, `X-Real-IP: 127.0.0.1` through a trusted and through an unknown proxy; with a used grant and one for another form | refused, as today | T, P |

**C. Sign-in**

| # | Attack | Expect | Where |
|---|---|---|---|
| C1 | Unknown name, known name; wrong PIN, wrong password; inactive or expired account with a wrong password: text, status, headers, cookies, length, time (median of 200) | no difference | T |
| C2 | 50 wrong passwords at the same moment for one account; the same mixed with right ones; with changing addresses; IPv6 addresses of one /64 | no more than 3 checks; the lock stands | T |
| C3 | Fill the lockout list with 100 000 addresses and names | limits hold; a real lock is not pushed out | U |
| C4 | One code twice, in two sessions, at the same moment; a code of the step before; a code at another address (`/login`) | accepted once | T with MariaDB |
| C5 | Fetch a challenge for account A, send it with the session of account B | refused | T |
| C6 | Skip a step: `/forcepasswordresetSubmit` without the code, `/mfa/loginMfa` for an account whose factor was switched off, password change with the handle of another session | refused | T |
| C7 | Switch the second factor on while a sign-in without it is under way | refused, sign in again (row 32, through the sequence of revocations); never signed in without the factor | T |
| C8 | Any exception in a provider, at each line (error injected) | refused, reservation released, nothing in the holder or session | U |
| C9 | A token type that no provider or two providers support | refused; test for the second | U |
| C10 | Parameters twice (`username=a&username=b`), very long, with control characters, as multipart, as JSON | refused as today | T |
| C11 | Password with leading, trailing and inner blanks, 72 bytes and more, not ASCII; old PIN formats | as recorded | T |
| C12 | `nextPage`, `oauth_token`, `nameId`, `errorCode` with foreign addresses, script text, line breaks | no redirect outside, encoded | T |
| C13 | ONE ID: callback without, with a foreign and with a used `state`; two callbacks at once; `callbackContinue` in another browser; organization changed in the form; replayed logout token | refused as today | T, `oneid` browser check |
| C14 | SOAP `login` for an account with a second factor; SOAP token after a password change | refused | T |
| C15 | A generated Spring user (`user`), HTTP Basic, `/login?logout`, `/default-ui.css`, `/login/ott`, `/webauthn/*` | nothing of the kind exists. HTTP Basic has an effect at `/monitoring` only, where the container asks for it (2.5), and signs nobody in to CARLOS | T |
| C16 | A new account: new password due **and** a second factor that is on but not set up. Try to get the picture of the secret before the new password is stored: `/login`, `/index`, `/mfa/loginMfa` with a code | first the new password, then the set-up, then signed in; no picture and no set-up with the temporary password alone | T, record |
| C17 | Each switch off (`mandatory_password_reset`, `mfa.enabled`, `mfa.legacy.pin.enable`) with an account that carries the flag, a factor, a PIN; by password and by ONE ID; change a switch while a sign-in waits | exactly the steps of 3.2 and 3.5; the gate refuses nobody who has done them | T |
| C18 | Database or stored secret fails at the step of the code, five times and more | "cannot process", challenge ended; nobody is locked by it | T |
| C19 | A mobile request waits: sign in wrongly, rightly as somebody else, with a forced change; open the consent page then | the request is gone after each outcome but the page that asks for the code, and after a forced change; it is never shown to somebody who did not complete the sign-in that names it | T |
| C20 | ONE ID: `/oneId/uaoSelect` with a grant that has not passed the proof, one of another session, after the account was revoked, twice at once; a new password that breaks the rules together with a right code, then the same code again | refused; one session; the code is still good | T |
| C21 | An error is thrown in each provider and each exception is printed | no password, PIN, code or token in the text or the log | U |
| C22 | ONE ID, all proofs right: revoke the account, delete the provider, or let the gate refuse, each inside act 11; by the first form and by the choice of the organization | the answers of act 11; nobody signed in; **no grant is left in `PENDING_…`**, its tokens are with the clean-up | T with MariaDB |
| C23 | `SignInRules.fulfilled` with a step-up grant in `PENDING_UAO`, with a `DIRECT_LOGIN` grant in each other state, with none; `/oneId/uaoSelect` with the handle of a step-up grant in the place of the direct one | refused each time; nobody signed in | U, T |
| C24 | Begin with ONE ID as nobody, sign in by password in a second window, then come back from ONE ID, as the same and as another person | the session of the password has ended before the proof is asked for; the proof is that of the ONE ID person | T, record |
| C25 | Two logins of one provider: one waits for its code, an administrator changes the other; then the right code | refused (row 32); the two sessions have ended; no audit entry "login" | T, record |

**D. Forged requests**

| # | Attack | Expect | Where |
|---|---|---|---|
| D1 | Each POST, PUT, PATCH and DELETE address without token, with an old one, with that of another session, with one from before the sign-in, with other letter case, with blanks around, empty, twice | 403 | T, from the route table |
| D2 | Token in the header without `X-Requested-With`; mark present but token only in the field; `X-Requested-With: a, XMLHttpRequest` | 403, 403, header counts | T |
| D3 | Method override: `_method`, `X-HTTP-Method-Override`; methods in lower case, `POST ` with other letters, unknown methods | no override exists; 405 | T |
| D4 | GET and HEAD with writing parameters | 405 (HttpMethodGuardFilter) | T, exists |
| D5 | From another origin: form, `fetch` with and without CORS, picture, script tag at `/csrfguard`, `<iframe>`; from a sibling host of the same site | no token readable, no write | B |
| D6 | `/csrfguard` without a session, with a session that has not begun to sign in, with `Sec-Fetch-Site: same-site` and `cross-site` | comment line | T |
| D7 | Multipart: token in the 2nd part, after a 60 MB part, no boundary, two boundaries, name in quotes, name with line break, length not announced | refused before the body is stored; limit holds | T |
| D8 | Ten windows open their first page at once; each saves | all accepted | B, T |
| D9 | Save after the own change of the password in another window | accepted (new, section 9) | B |
| D10 | An eForm of a clinic that has a field with the name `CSRF-TOKEN`, or script that sets `form.submit` | as today | B |
| D11 | Two `Content-Type` headers in both orders, one of them multipart, on `/ws/services`, `/ws/rs`, `/ws/oauth`, a page, with and without a session | 400 | T, raw socket |
| D12 | `/login` from another site and from a sibling host, by form and by `fetch`, over TLS and over plain HTTP | as recorded, no answer wider than that | B |
| D13 | Multipart body over the limit, length not announced, token missing, wrong, in the header, in the last part | 413 when the body had to be read, 403 when the header was judged | T |

**E. Answers**

| # | Attack | Expect | Where |
|---|---|---|---|
| E1 | Each kind of refusal (400 firewall, 400 parameters, 403 token, 403 right, 405, 413, 429, 503) has all headers of section 6, no stack trace, no name of a class | yes | T |
| E2 | A page that sets a weaker policy, a blank one, two; `X-Frame-Options: ALLOWALL` | base still there; value of the table | U |
| E3 | Sign-in page and data in the browser cache after the sign-out | none | B |
| E4 | A line break in a file name of a download, and in the target of a redirect (raw and as `%0D%0A`) | no second header | T |
| E5 | A document with `sandbox` and `DENY` that fails before its first byte; the same at an address with an ending | the error page has the base policy alone, `DENY`, `no-store` | T |
| E6 | `LOG_VERBOSITY=debug`: one request of each kind (page with a name in the query string, sign-in, code, ONE ID callback, refused token, malformed address, REST, SOAP, an error) | no query string, no name, no password, code, `state` or token in any log file | T |

**F. Operation**

| # | Attack | Expect | Where |
|---|---|---|---|
| F1 | Update with open windows, an open form, a waiting second factor, a running SOAP client; then back to the previous package | section 3.8; the previous package starts and lets everybody in | P |
| F2 | 200 users sign in within a minute after the restart | no "busy" for right passwords, memory flat | P |
| F3 | Audit rows of one recorded day of FAKE work before and after | equal in number, action and content | P |

## 9. Differences that remain, and decisions

### 9.1 Differences

| # | Difference | Who notices it | Step |
|---|---|---|---|
| 1 | A plain servlet or JSP that lets Spring's `AccessDeniedException` out answers 403 instead of 500 | a user without the right sees the page "no access" instead of "error" | 3 |
| 2 | The token of a session stays valid when the user changes the own password | users with several windows: the next save in the other windows works (today it is refused) | 4 |
| 3 | When no token can be made the answer is 503 in every case (today 500 in one of them); a wrong configuration of CSRFGuard cannot occur any more | nobody | 4 |
| 4 | An own file `Owasp.CsrfGuard.overlay.properties` has no effect; a warning at the start names it | a clinic that put one on the class path by hand; none is known, it is not documented | 4 |
| 5 | A token in the address of a request does not count | nobody: no page of CARLOS and no fixture of an eForm sends it there | 4 |
| 6 | A refused sign-in by script always gets JSON with the text | the OAuth consent page shows the reason instead of "Please sign in again."; outside programs that sign in with `ajaxResponse=true` get JSON where they got a redirect | 5 |
| 7 | A waiting attempt for the same account goes on some milliseconds earlier | nobody | 5 |
| 8 | Names of classes in the log (`LoginFilter`, `CarlosCsrfGuardFilter`, `org.owasp.csrfguard…`) change; the texts stay. In `logs/csrf.log`: same file, same line, other words behind `error:` | administrators who search the log by class | 3, 4 |
| 9 | Answers to requests by script carry no header `CSRF-TOKEN` any more | nobody: only the client script of CSRFGuard reads it, and it goes on without | 4 |
| 10 | `%0D` and `%0A` in the target of a redirect stay as they are (CSRFGuard's wrapper cut them out); a raw line break becomes a blank (Tomcat) | nobody: no redirect of CARLOS carries one | 4 |
| 11 | A multipart POST to `/ws` itself, without a slash and signed out, is sent to the sign-in (today 403); all other requests to `/ws` as today | nobody: `/ws` is no address | 4 |

No page, text, address, redirect, cookie, stored value, setting or audit entry changes otherwise.

### 9.2 For the owner

| # | Question | Proposal |
|---|---|---|
| 1 | Number 6 changes an answer that outside programs may read. Do it? | **Yes.** They ask for JSON by name; today they get HTML of a redirect for some refusals. The other line has done the same for one of the cases |
| 2 | Steps 1 to 5 in one release, or spread? | **One pull request, five separate series of commits**, as decided. If a step is not proven when the release closes, the release takes the steps before it: each stands alone |

Everything else is decided in this text. `found.md` has points that need the owner's word for another reason; they do not change the design.

## 10. Old place → new place

For repairs that the release still makes, and for the licence of the new file. "GPL" = GPL-3.0-or-later, original notice kept, with a notice of
modification; "AGPL" = AGPL-3.0-or-later. A new class that is written from a published interface of Spring without the text of an old CARLOS file is AGPL;
a class that takes over blocks of an old file has the licence of that file. In doubt: derived. `licences.py` in the tools of this work checks it.

All paths below `B`; `sec*` = the new package `app/security`.

| Old place | New place | Step | Licence of the new place |
|---|---|---|---|
| `web.xml`, filters 6 to 30 | `sec*/WebSecurityConfiguration` | 1 | AGPL; the list of `exclusions` with its reasons moves along |
| `app/CanonicalRequestPathFilter.validateRequestPath` | `sec*/CanonicalHttpFirewall` | 1 | GPL |
| – (init parameters of filters) | `sec*/ContainerFilterMember` | 1 | AGPL |
| – (servlets without a declaration) | `sec*/ServletAccess`, `AddressMatcher`, `RequestRefusal` | 1 | AGPL |
| `utility/ResponseDefaultsFilter`: policies, `permissionsPolicyFor` | `sec*/headers/AnswerHeaders`, `ContentSecurityPolicyBaseline` | 2 | GPL |
| same: `setCaching`, build of assets | `sec*/headers/CachePolicyHeaderWriter` | 2 | GPL |
| same: encoding, second pass; `ResponseDefaultsFilterResponseWrapper` | `sec*/headers/AnswerHeaderGuardFilter` | 2 | GPL |
| `utility/CrossOriginOpenerPolicyFilter` | `sec*/headers/AnswerHeaders` | 2 | GPL |
| `app/XforwardHeaderFilter`, `app/RateLimitFilter` | stay, in `web.xml` too | | |
| `sec/LoginFilter`: `EXEMPT_URLS`, `isPublic`, `normalizeUri` | `sec*/PublicAddresses` | 3 | GPL |
| same: `hasAuthenticatedUser` | `sec*/SessionUserContextRepository.isSignedIn` | 3 | GPL |
| same: token manager, `isOAuthWrite`, `TOKEN_AUTH_SESSION_ATTR`, `checkLoginLiveness`, `auditRejectedTokenAuthentication` | `sec*/AccountLivenessFilter` | 3 | GPL |
| same: "session == null or no user" | `sec*/DeclaredAccess`, `SignInEntryPoint` | 3 | GPL |
| same: idle block, `EXEMPT_URLS_FOR_REQUEST_TIMEOUT*`, `isExemptFromInactivityTimer`, `isSignInFrameAsset`, `STARTS_INACTIVITY_TIMER` | `sec*/SessionIdleFilter` | 3 | GPL |
| `sec/UnauthenticatedRejectionResolver` | stays; caller is `SignInEntryPoint` | 3 | |
| `login/LogoutController` | stays; one statement calls Spring's `SecurityContextLogoutHandler` | 3 | |
| – (attributes to `Authentication`) | `sec*/SessionUserContextRepository`; `app/mvc/access/SignedInUser` stays | 3 | GPL, because of `isSignedIn` |
| `WEB-INF/Owasp.CsrfGuard.properties`: exempt addresses | `sec*/csrf/CsrfProtectedRequests` | 4 | GPL: the reasons are taken over |
| same: values for the script | `sec*/csrf/CsrfScriptController` | 4 | AGPL |
| `app/CarlosCsrfGuardFilter.statesSeveralContentTypes` | `sec*/SingleContentTypeFilter` | 4 | GPL |
| `app/CarlosCsrfGuardFilter`: limits, multipart | `sec*/csrf/UploadGateFilter`, `UploadLengthFilter` | 4 | GPL |
| same: refusals | `sec*/csrf/CsrfRefusalHandler` | 4 | GPL |
| same: where the token is read; libraries of CSRFGuard | `sec*/csrf/HeaderOrFieldTokenHandler`, `SessionCsrfTokenRepository`, `CsrfTokenShape`, `CsrfTokens` | 4 | AGPL (written from Spring's interfaces and the shape, not from the source of CSRFGuard) |
| `app/CsrfGuardScriptSessionGateFilter` | `sec*/csrf/CsrfScriptController` (the gate as a class of its own, `CsrfScriptGate`) | 4 | GPL for the gate |
| `app/CsrfGuardScriptInjectionFilter` | stays | 4 | |
| `src/main/resources/csrfguard/carlos-csrfguard.js` | stays | | BSD notice stays |
| `login/Login2Action`: `execute` with its `finally` (mobile request), routes, parameters, `rotateStaffSession`, `stageReset`, `isMandatoryPasswordResetEnabled` | stay there | 5 | |
| same: forced change, `errorHandling`, `persistNewPassword`, staging | `login/auth/NewPasswordProvider` | 5 | GPL |
| `Login2Action.authenticateCredentials` | `login/auth/PasswordAndPinProvider`, `SignInPolicy`, `SignInRules` | 5 | GPL |
| `Login2Action.beginPendingMfaChallenge`, `validateMfaAndCompleteLogin`, `mfaRetryResult`, `isPendingMfaAccountEligible`, `matchingTotpStep` | `login/auth/SecondFactorProvider` | 5 | GPL |
| `Login2Action.loginFailedRedirectUrl`, `loginFailureResult`, `buildPostAuthenticationResponse`, JSON blocks | `login/auth/SignInAnswers` | 5 | GPL |
| `Login2Action.populateAuthenticatedSession`, `auditSignIn` | `login/auth/SignInSessionStrategy` | 5 | GPL |
| `OneIdDirectLoginService.submitLocalProof`: acts 2 to 7 of 3.5 | `integration/oneid/service/OneIdProofProvider` | 5 | AGPL |
| `OneIdDirectLoginService`: `computeProofRequirements`, storing, `completeAfterUaoSelection`, `activateDirectPrimarySession` | stay there | 5 | |
| `PrimarySessionCompletionService` | stays | | |

A repair of the release in one of the old places is carried to the new one by this table until the release line has the chain itself; each carried repair gets
a line in the register with both places.

## 11. What was tried

Small programs on embedded Tomcat 11.0.29 with Spring Security 7.1.3, below `tool/secdesign/x` in the work folder. They are trials for this text, not tests of the
product; the tests of section 7 replace them.

| Trial | Question | Result |
|---|---|---|
| Exp1 | Which addresses does `StrictHttpFirewall` refuse with its defaults? | Newly refused against CARLOS's rule: `//` inside, `;jsessionid=` at the end, parameter names with control characters (at the time of reading) |
| Exp5 | And with the settings of 2.4? 36 addresses, raw request lines | Nothing that CARLOS's rule accepts is refused by Spring any more (a first run without the last two settings still refused line and paragraph separators). What only CARLOS refuses (`..;/`, a leading `//`) stays with its rule, which runs first. `%C0%AE` and `%FF` are refused by Tomcat itself |
| Exp2 | Do headers survive forwards, includes, `reset()`, `sendError`, exceptions? Both values of `suspendWrappedResponseAfterForward` | Only eager writing with a guard keeps all of them in every case (6.2) |
| Exp3 | Context from session attributes; own token classes; decision by servlet name; error dispatch; thread reuse | Works. A stranger gets no session by GET or by a refused POST; an undeclared address is 404 for a user and the sign-in for a stranger; the error dispatch sees the user again; 30 requests on the same threads leave no context; `startAsync` refused; six parallel first requests got three tokens with Spring's two steps and one with the atomic repository |
| Exp4 | Order of members built with the DSL; start in a root context without Spring MVC | Order as called; starts |
| Rev1 (by the reviewer) | CARLOS's real path rule with the settings of 2.4; `SecurityContextLogoutHandler` with a repository that refuses every save | Refusals as in 2.4, the error page passes the firewall. The handler throws after the session has ended; therefore 3.1, `saveContext` |
| Rev2 (by the reviewer) | Error page after a page with its own policy, with today's filter and with Spring's writers alone | The table of 6.3 is today's result. With writers that only add, the page's `sandbox` stays, `DENY` becomes `SAMEORIGIN` and `no-store` is missing for an address with an ending |

Not tried, therefore first acts of the steps: JavaMelody's filter as a member (step 1); the output of `/csrfguard` byte for byte (step 4); the transaction of ONE ID
with the manager inside (step 5).

## 12. Seven sign-in commits of the line `develop`

Compared was the behaviour, not the text; nothing was copied.

| Commit | What it does there | The release at 9b8a4759cb | Consequence |
|---|---|---|---|
| `14b845e2a4` | a failure of the check itself is counted and audited | the same (`auth_provider_error`) | row 9 of 3.4 |
| `6184428c39` | PINs are hashed, old ones moved | the same or stronger (`PinCredentials`, upgrade only after everything else was right) | none |
| `e67725acf2` | no page without a token when the token cannot be made | the same: 503 after the check and at the injection. One case is 500 (library not initialised) | that case disappears; 503 everywhere (5.2) |
| `3221f33b08` | session cookie always `Secure`; an internal request over a safe transport | `Secure` is deliberately not forced, for clinics without TLS inside their network; the internal request does not exist on the release (the PDF writer reads files only) | none; cookie stays as it is |
| `c0e2577d0c` | scheme, host and port from trusted proxies | the same (`XforwardHeaderFilter`) | none |
| `bbcb4b55e2` | a ONE ID sign-in is refused if the account was revoked after the proof | the same (epoch asked at the start and in the completion) | attack A6 |
| `24abe6b759` | a sign-in by script that is revoked at the last moment gets JSON | **gap**: a redirect | 3.6, for every refusal, not this one only |

The messages and e-mails of that line are for patients; nothing of them is useful for sign-in, and no telephone number of a provider is verified there. What a
second factor by message or e-mail would need is in 3.7.
