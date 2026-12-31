<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Spring Security's web part in CARLOS EMR

**Not begun in code. The design is finished: [spring-security-design.md](spring-security-design.md) (each step on one page at its beginning), and what has to be recorded before: [spring-security-recording.md](spring-security-recording.md).** First record how sign-in, lockouts, sessions, forged requests and headers behave today, on the release and on this branch; then the five steps.

The owner, 31 December 2026: "we should integrate it and validate it now: sign-in, second factor and ONE ID; lockouts and sessions; protection against forged requests (OWASP CSRFGuard); security headers". The risks: a mistake in sign-in locks out a clinic or lets the wrong person in; the current protection works and was tightened today (#7908); saves of installed eForms go through the present protection against forged requests. So: do it, in this pull request, and PROVE it.

## Finished means

1. One `springSecurityFilterChain` (`spring-security-web`, 7.1.3, Java configuration) stands in front of every address of CARLOS. What nobody has declared is refused: also servlets, REST, SOAP, files.
2. **Sign-in** goes through an `AuthenticationManager` with providers of our own for password and PIN, second factor, forced change of the password, ONE ID, and the local bridge. The result is a Spring `Authentication` in the `SecurityContext`; `LoggedInInfo` and the session attributes that hundreds of classes read are filled from it at one place.
3. **Lockouts and sessions**: reservation of an attempt before the hash is computed, release or count afterwards, address and account limits, liveness of the account (30 s), ending of sessions and tokens after a change of a credential (`AccountAccessRevocationService`), several sessions of one user, new session number at sign-in, sign-out with its message to the other windows, timeout. Spring's session management does what it can do itself; ours stays for what it cannot.
4. **Forged requests**: Spring's `CsrfFilter` checks. The published form stays: name `CSRF-TOKEN` as form field and as header, the shape of the token (the firewall pins its alphabet: `debian/assets/modsecurity/crs-overrides.conf`), the address `/csrfguard` of the script, forms that scripts build, forms in inserted HTML, installed OSCAR 19 eForms, `carlosPostForm`, the token bootstrap fragment, multipart forms, the addresses that are exempt today. OWASP CSRFGuard goes from the WAR when nothing needs it; its licence notes with it.
5. **Security headers** come from Spring's header writers with the values of today for each group of addresses (pages, eForm documents, PDF, downloads, installed eForms, errors).
6. Fewer filters: each of the 31 filter mappings in `web.xml` is replaced by Spring Security, joined with the chain, or stays with a reason. None is dropped without one. The order of what remains is declared in one place and tested.
7. Nothing changes for users, administrators, installed eForms and outside programs: same pages, texts, addresses, redirects, status codes, cookies, stored lockouts, passwords, PINs, second factors, ONE ID links, settings in `carlos.properties`, audit entries. No right becomes broader or narrower: rights stay with `SecurityInfoManager` and `@RequiresPrivilege` (docs/access-rights.md). A weakness found on the way is repaired and told to the owner, not written into a public issue.

## Design rules

- Standard means first: use what Spring Security offers in its own form (`AuthenticationProvider`, `AuthenticationSuccessHandler`, `SessionAuthenticationStrategy`, `CsrfTokenRepository`, `CsrfTokenRequestHandler`, `HeaderWriter`, `RequestMatcher`, `ObjectPostProcessor` only if there is no other way). No copy of a Spring class, no own chain beside it.
- Contracts through thin adapters, as everywhere in this work ([DESIGN.md](../DESIGN.md), [SCOPE.md](../SCOPE.md)).
- In steps that each work and are proven alone: (1) the chain stands and carries today's filters unchanged, (2) headers, (3) sessions and sign-out, (4) forged requests, (5) sign-in, second factor, ONE ID, last. After each step the application is as safe as before, and every step can be shipped.
- Protocols of outside programs keep their own checks (SOAP with WS-Security, OAuth 1.0a, mobile OAuth 2 and SMART on FHIR): they get chains of their own that let the existing check decide; no session and no CSRF there where there is none today.
- The page servlet checks the declared right before a form is read (docs/architecture/mvc.md, "How a right is checked"); that stays.
- The release line goes on changing these classes: keep a table "old place -> new place", so that a repair of the release can be carried over.
- A filter rewritten along an old one is derived from it: GPL-3.0-or-later with its notices.

## Also to look at

- Seven commits about sign-in on `develop` have to be compared with how the release behaves. The owner has the list. No code of that line is copied without asking the owner.
- The replay guard for codes (#2494) is newer and stronger on the release (`SecurityDao.recordMfaAttempt`, in the database).
- The design must leave room for a further second factor later (a code by text message or e-mail, passkeys) without changing the chain; none is built now.

## The recorder (`security-recording.patch`)

`scripts/security_recording/` asks a running CARLOS the same questions twice, once on the Struts version and once here, and compares the answers: sign-in, second factor, ONE ID with a stand-in for its server, SMART, mobile, REST and SOAP, sessions, tokens against forged requests, headers. It applies to 9b8a4759cbe of the release and only adds files, so it applies to this branch as well. Four commits were tested on the release; `cases_waiting.py` (sessions that wait for a second step) and the two browser checks `csrf-form-kinds` and `session-two-windows` have never run. No complete recording exists yet. That is the first thing to do.
