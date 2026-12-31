<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# What the recording must also cover

For whoever records today's behaviour with `scripts/security_recording` (`patches/security-recording.patch`). The reviewer found places where the design said less than the old code does (I1, I2, I4). These are the cases that would show
a difference there. No step of the build begins before its cases are recorded: B1, B2 and C14 to C17 before step 3,
the rest of A to F and R before step 5, G as marked.

**How sure the expected answers are.** They are read from the sources of the release at 9b8a4759cb, not run. The recording is the arbiter: where it shows something else, the row here and the row in [the design](spring-security-design.md) are wrong and are corrected, not the
recording. "?" = I could not settle it by reading.

**Short forms.** R x = 302 to `/loginfailed?errorCode=x`; P x = page `loginfailed.jsp` with the text of x, status 200; S = 302 to the schedule, signed in; CODE = 200, page `mfaHandler` without a picture; SETUP = the same page with the picture of a new secret;
NEWPW = 302 to `/forcepasswordreset`; STATUS x = 303 to `/oneId/status?reason=x` (with `&ref=…` where one was written). L = `login/Login2Action.java`, O = `integration/oneid/service/OneIdDirectLoginService.java`, F = `sec/LoginFilter.java`.

**With every row compare**: status, target, cookies; session number the same, another or none; is the session signed in (`alive`); is the **old** number still signed in (`with_number(old).alive`); rows written in `security` and `log`; the count towards the lock
(three wrong passwords at an address lock it: play the row twice, then one wrong password, then a right one).

**Tokens.** Every address here but `/login` asks for the token of the session that sends it. Where the browser has got a new session in between, fetch the page again first; the old page gives 403 by the token check, and says nothing about the
case itself.

**Accounts** (`p.account(...)`; both PIN flags are set unless the row says otherwise):

| Name | Columns |
|---|---|
| plain | – |
| no-PIN | `b_LocalLockSet=0, b_RemoteLockSet=0` |
| flag | `forcePasswordReset=1` |
| factor | `usingMfa=1, mfaSecret=SECRET` |
| factor-new | `usingMfa=1, mfaSecret=None` |
| flag+factor | `forcePasswordReset=1, usingMfa=1, mfaSecret=SECRET` |
| flag+factor-new | `forcePasswordReset=1, usingMfa=1, mfaSecret=None` |

**Settings files.** The switches are read from the settings at the start, so each needs its own start of the server (`profile.sh` takes a name; the file is `settings-<name>.properties`). To the lines of `settings-extra.properties` add:

| Name | Added lines | Meaning |
|---|---|---|
| default | none | the shipped file has all three switches on |
| reset-off | `mandatory_password_reset=false` | |
| mfa-off | `mfa.enabled=false` | `mfa.legacy.pin.enable=true` stays from the shipped file |
| both-off | `mandatory_password_reset=false`, `mfa.enabled=false` | |
| pin-off | `mfa.legacy.pin.enable=false`, `mandatory_password_reset=FAKE` | the second line is a value that nobody knows: it means **on** (L 1578-1599) |

If five starts are too much: *both-off* and *pin-off* may be left out for ONE ID, not for the password.

## A. New password due, second factor on but not set up (I1)

Settings: default. Account: flag+factor-new.

| # | Before | Request | Expected answer of the old code | Source | State |
|---|---|---|---|---|---|
| A1 | nobody | `/login`, right | **NEWPW**, no picture anywhere; new session number, not signed in; no audit entry; `mfaSecret` stays empty | L 736-762 | new |
| A2 | A1 | `/mfa/loginMfa` with any code | R `…errorSessionExpired`; nothing counted; the waiting new password is still there: A3 still works | L 931-938 | new |
| A3 | A1 | `/forcepasswordresetSubmit`, right old, good new password | **SETUP**; flag cleared and password stored in `security`, `mfaSecret` still empty; audit `forced_password_reset_completed`; another session number; not signed in | L 552-608, then 765-775, 852-895 | new |
| A4 | A3 | wrong code | the same page and the **same** picture, "Invalid MFA Code"; audit `mfa_failed` `mfa`; counted for the lock of the address and for the account | L 1037-1094 | new |
| A5 | A3 | right code of the picture | S; `mfaSecret` stored; audit `mfa_success` `mfa`, then `login` `login`; another number | L 1133-1156 | new |
| A6 | A5, later | `/login` with the new password, then the code | CODE, then S | | new |
| A7 | A3 | sign in again in a second browser with the **new** password, finish the set-up there; one minute later the right code of the first picture in the first browser | second: SETUP, S. First: P `login.errorMfaRegistrationPersistence`; not signed in, the stored secret is that of the second. (Within the same half minute the code counts as used: "Invalid MFA Code") | L 1135-1150; `SecurityManager.enrollMfaSecretIfUnregistered` 109-122 | extends "the first time: a new authenticator" |
| A8 | nobody | the same as A1, A3, A5 for **flag+factor** | CODE, NEWPW (audit `mfa_success` `forced_reset`), S: here the code comes first, and it is not asked for again after the change | L 745-748, 1104-1109, 765 | covered: "with a password that has to be changed"; add "is a second code asked for?" as a note |
| A9 | as A8, after NEWPW | an administrator replaces the secret (`mfaSecret` = another readable one), then the change | R `…errorSessionExpired`; audit `stale_credential_version`; the old password stays | `SecurityEditVersion.forPasswordReset` 93-96 holds the secret, too; L 566-572 | new |

ONE ID has another order: everything arrives in one form. Settings: default (`show_aua=always`, so `auaAccepted` is always needed). `Person(p, …).linked(boss)` first, then `p.change(person.account, …)`.

| # | Account | Request (`/oneId/directChallenge`) | Expected answer of the old code | Source | State |
|---|---|---|---|---|---|
| A10 | flag+factor-new | GET | 200, asks for old password, new password twice, code; shows the picture; asks for **no** PIN | O 1248-1274, 573-608 | new |
| A11 | same | POST without a GET before | 200, page again, `MFA_ENROLLMENT_REQUIRED`; not counted | O 783-790 | new |
| A12 | same | old password wrong | 200, `INVALID_LOCAL_PASSWORD`; counted | O 728-733 | new |
| A13 | same | old right, **new against the rules**, code right; then the **same code** with a good new password | first 200, `PASSWORD_POLICY_VIOLATION`, not counted, nothing stored; the second is accepted: the code was not used up | O 734-746 | new |
| A14 | same | new password longer than 72 bytes; new = one used before (`password.pastPasswordsToNotUse` set) | 200, `NEW_PASSWORD_TOO_LONG`; 200, `NEW_PASSWORD_USED_BEFORE`; not counted | O 734-746 | new |
| A15 | same | everything right but the code | 200, `INVALID_MFA_CODE`, **not** counted for the lock of the address (only the fifth is); nothing stored, the old password still works | O 795-803, 1154-1185 | new |
| A16 | same | everything right | **STATUS `PASSWORD_UPDATED`, not signed in**; secret and password are both stored, flag cleared. Then "Sign in with ONE ID" again: asks for the code only, S | O 805-855 | new |
| A17 | flag+factor | everything right | the same outcome; the code is of the known secret | O 765-781 | new |
| A18 | factor-new | GET, then password of the account and the code of the picture | asks for the password and the code, not for the PIN; S | O 1262-1270 | new |

## B. The switches of the clinic (I2)

Each cell: what is asked for, in this order, until S. "PIN" = a wrong PIN gives `/index?login=failed`; without "PIN" a wrong and an empty PIN are ignored: **send a wrong PIN first in every cell**, that is the test. `flag` in brackets: is it still set in
`security` afterwards? Source: L 736-775; `LoginCheckLoginBean` 508-518; `MfaManager` 54-82.

| Sign-in by password | default | reset-off | mfa-off | both-off | pin-off |
|---|---|---|---|---|---|
| plain | PIN | PIN | PIN | PIN | nothing |
| flag | PIN, new password | PIN (flag stays) | PIN, new password | PIN (flag stays) | new password |
| factor | code | code | **PIN** | **PIN** | code |
| factor-new | set-up | set-up | PIN | PIN | set-up |
| flag+factor | code, new password | code (flag stays) | PIN, new password | PIN (flag stays) | code, new password |
| flag+factor-new | new password, set-up | set-up (flag stays) | PIN, new password | PIN (flag stays) | new password, set-up |

State: column *default* is covered but for the last row (A); all others new.

| Sign-in with ONE ID (fields of the one form) | default | reset-off | mfa-off | both-off | pin-off |
|---|---|---|---|---|---|
| plain | PIN | PIN | PIN | PIN | password |
| no-PIN | password | password | password | password | password |
| flag | old + new password, PIN → not signed in | PIN | old + new password, PIN → not signed in | PIN | old + new password → not signed in |
| factor | code | code | PIN | PIN | code |
| factor, no-PIN | code | code | password | password | code |
| factor-new | password, set-up | password, set-up | PIN | PIN | password, set-up |
| flag+factor (R6) | A17: old + new password, code → not signed in | code | old + new password, PIN → not signed in | PIN | as A17 |
| flag+factor-new | A16 | password, set-up | old + new password, PIN → not signed in | PIN | A16 |

"→ not signed in" = STATUS `PASSWORD_UPDATED`. Source: O 1248-1274. Covered: *plain* and *factor* with default. If the answer of ONE ID can carry fresh evidence of a method that phishing cannot reach (`OneIdStepUpService.evaluateFreshAuthEvidence`), play
*no-PIN* with it once: then nothing is asked but the agreement. If the made-up ONE ID cannot say it, note that.

| # | Settings | Also record | Expected | Source |
|---|---|---|---|---|
| B1 | reset-off | somebody with the flag is signed in: next page, heartbeat, REST after 31 s | goes on; the liveness check honours the switch | `security/AccountLivenessResolver` 142-148 |
| B2 | default | the flag is set by SQL while somebody is signed in, next page after 31 s | the session has ended | same |
| B3 | reset-off; mfa-off; default | SOAP `login` for *flag* and for *factor* | reset-off: *flag* accepted. mfa-off: *factor* accepted. default: both refused | `webserv/WsUtils` 306-322 |
| B4 | pin-off | the log at the first sign-in of *flag* | the line "Unrecognized mandatory_password_reset value" | L 1592 |

## C. Signing in on top of a session (I4)

Settings: default (`login_lock` empty and set make no difference here). First person X is signed in and **has opened one page** (the inactivity clock starts with the first page, not with the sign-in); then the same browser sends the request. Y = another account.

| # | Session of X | Request | Expected answer of the old code | X afterwards | Source | State |
|---|---|---|---|---|---|---|
| C1 | alive | `/login`, X with a wrong password | `/index?login=failed`; counted | **still signed in, same number** | L 814-838: no session is touched | new |
| C2 | alive | `/login`, Y with a wrong password; a name that does not exist | the same | still signed in, same number | same | new |
| C3 | alive | `/login`, Y right, but Y's account expired; Y's provider inactive | R `login.errorAccountExpired`, counted; R `login.errorAccountInactive` | still signed in | L 705-717, 794-812 | new |
| C4 | alive | `/login`, Y locked out | R `login.errorAccountLocked` | still signed in | L 638-661 | new |
| C5 | alive | `/login`, Y right, no factor | S as Y | ended, old number dead | `PrimarySessionCompletionService` 208 ff. | covered: "a second account in the same browser" |
| C6 | alive | `/login`, Y right, **factor** | CODE | **ended already now**, before the code; the old number is dead, the new one not signed in | L 404-416, 852-857 | new |
| C7 | alive | as C6, then five wrong codes | P `login.errorUnableToProcess` | stays ended; X must sign in again | L 1081-1092 | new |
| C8 | alive | `/login`, Y right, **factor-new** | SETUP | ended now | same as C6 | new |
| C9 | alive | `/login`, Y right, **flag** | NEWPW | ended now | L 1821-1843 (`stageReset`) | new |
| C10 | alive | `/login`, **X** right, with a factor | CODE | ended now; X has to give the code again | as C6 | new |
| C11 | alive | `/login`, Y right with a factor, after five recent wrong codes of Y | P `login.errorUnableToProcess` | ended: the number changes before the limit is looked at | L 856-861 | new |
| C12 | alive | `/mfa/loginMfa` with a code, `/forcepasswordresetSubmit` with all fields; nothing is waiting | R `…errorSessionExpired` for both | still signed in | L 931 ff., 492-512 | first one covered ("a code when signed in already"); second new |
| C13 | alive | `GET /login`; `/login` with `nextPage=provider`; `/login` with a code | R `login.errorApplicationError`; R `login.errorUnableToProcess` twice | still signed in | L 419-427, 620-636, 480-489 | new |
| C14 | **61 minutes without a click** | `/login`: X wrong, X right, Y right | 302 to `/logoutPage` each time; **the form is not looked at**: nothing counted, no audit entry, nobody signed in | still there until the next step: the page `/logoutPage` signs out by itself, a program that does not run its script stays | F 556-578; `/login` is not in the list of 361-366 | new |
| C15 | the same | `/mfa/loginMfa`, `/forcepasswordresetSubmit` | 302 to `/logoutPage` | same | same | new |
| C16 | 61 minutes, **no page opened since the sign-in** | `/login`, Y right | S as Y: there is no time to compare with | ended | F 560-562 | new |
| C17 | ended by an administrator, the browser still has the number | `/login`, X or Y right | an ordinary sign-in | – | F 508-526 | new |
| C18 | waiting for a code (Y) | `/login`, Y wrong; then the right code on the old page | the wrong password is refused; the code is **still accepted** | – | L 814-838 touches no waiting entry | new |
| C19 | waiting for a code (Y) | `/login`, X right, no factor; then Y's code, with the token of the new session | S as X; then R `…errorSessionExpired`, X stays signed in | – | L 404-416, 931 ff. | new |
| C20 | waiting for a new password (Y) | `/login`, Y right again; then the change, once from the old page and once from the page opened anew | NEWPW with another number; the old page 403 (its token belongs to the ended session); the new one works | – | L 1821-1843 | new |

By script (`ajaxResponse=true`) play C1, C5, C6 and C9 once more: JSON with `login.errorInvalidCredentials`, JSON with `success:true`, the page of the code, the redirect NEWPW.

## D. A failure at the step of the code (I4)

Settings: default; account factor, waiting for the code. In all rows, unless they say otherwise: **not** counted for the lock, the waiting code is gone (the right code sent again gives R `…errorSessionExpired`), not signed in.

| # | How to make it fail | Request | Expected answer of the old code | Source | State |
|---|---|---|---|---|---|
| D1 | table `security` renamed for this one request | the right code | P `login.errorUnableToProcess`; no audit entry | L 954-965 | new |
| D2 | `mfaSecret` = the marker of an encrypted value (`{ENC}`) + `RkFLRQ==` | the right code of the old secret | the same | L 1000-1010 | new; the present case "secret replaced" uses a readable one |
| D3 | `mfaSecret='----'` (readable, but no secret) | any code | the same; reservation released | L 1067-1079, 1235-1246 | new |
| D4 | D3 five times, then the secret put right | password, right code | CODE, S: neither the address nor the account is locked | same | new |
| D5 | password in the old form (`old_digest`), so that a renewal waits; password changed by SQL before the code | right code | R `login.errorAccountInactive`: the check of the account sees it first | L 975-985, 1192-1199 | new |
| D6 | the same, changed between that check and the renewal | right code | R `…errorSessionExpired`; the code is used up | L 1116-1131 | only with a planted wait (`faults.py`); otherwise leave it to the unit test and say so |
| D7 | factor-new; the secret cannot be stored: another login stores one first (A7), or a trigger on `security` that refuses `mfaSecret` | right code of the picture | P `login.errorMfaRegistrationPersistence`; audit `mfa_failed` `mfa_registration_persist` | L 1135-1150 | new |
| D8 | factor-new; the picture cannot be made (`mfa.registration.qrcode.logo.path` does **not** do it: a missing logo is only logged) | `/login`, right | P `login.errorUnableToProcess`; audit `mfa_failed` `mfa_setup_failure` | L 862-878 | only with a planted fault |
| D9 | no factor; the table of `ProviderPreference` renamed for this request, so that the last act fails | `/login`, right | 500 page; one audit entry `login` `login`; not signed in; the old session, if there was one, has ended | L 1396-1412; `PrimarySessionCompletionService` 208 ff., 347-366 | new |
| D10 | table `security` renamed | `/login`, right | R `login.errorUnableToProcess`; **counted**; audit `failed` with `auth_provider_error` | L 681-701, 2018 | new |
| D11 | a code that was right **and used already**, three times, each after a new right password | code | "Invalid MFA Code" each time; **counted**: then `/login` with the right password gives R `login.errorAccountLocked` | L 1037-1065 | the single one is covered; the count is new |

## R. Added after the second review (I2, I4)

Settings: default. The row numbers are those of the table in [the design](spring-security-design.md) 3.4. R6 is the row *flag+factor* in table B.

| # | Row | Set-up and request | Expected answer of the old code | Source | State |
|---|---|---|---|---|---|
| R1 | 17 | *factor*, waiting for the code; an administrator saves **this login** with a new PIN (`save_login`, not SQL); then the right code | R `…errorSessionExpired`; not signed in; **no** `mfa_success`, no `login` `login`; not counted. The save throws the waiting code away. (The review expected `login.errorAccountInactive` and `mfa_success` here; that is R7) | `AccountAccessRevocationService` 408-412; `PendingMfaChallengeCache` 105-118; L 943-951 | new |
| R2 | 19 | *factor*, waiting for the code; three wrong passwords for this account from a second browser at the **same** address; then the right code in the first | P `login.errorAccountLocked`; audit `mfa_locked` `login_lockout`; the waiting code is gone | L 1013-1032 | new |
| R3 | 22 | *factor*, waiting for the code; the **account** reaches its limit meanwhile: `mfa_failure_count=5` and `mfa_last_failure_ms`=now (clock of the server) by SQL, or wrong codes from three windows at three addresses, two at most at each; then the **right** code | P `login.errorUnableToProcess`; audit `mfa_failed` `mfa`, then `mfa_locked` `mfa`; **not** counted for the address | L 1037-1094; `SecurityDaoImpl` 165-193 | new |
| R4 | 29 | *flag*, at the page for the new password; a trigger on `security` refuses the new password (as in D7); then the change | R `login.errorResetPersistence`; audit `forced_password_reset_failed` `persistence_failure`; the page cannot be used again, the old password stays | L 566-584 | new |
| R5 | 3.5, "On top of a running session" | "Sign in with ONE ID" begun as nobody, up to the page of ONE ID; in a second window of the same browser X signs in by password; then the first window comes back. Once ONE ID names the same person, once another | the session of X has ended **before** the proof is asked for; the form asks for the proof of the ONE ID person; the old number is dead | O 534-546 | new |
| R7 | 32 | Two logins of **one** provider: a second account whose `provider_no` is set to that of the first (`p.change(second, provider_no=first.provider)`). The first, *factor*, waits for its code; an administrator saves the **second** login with a new PIN; then the right code of the first | R `login.errorAccountInactive`; not signed in, both sessions ended; `mfa_success` `mfa` is written, `login` `login` is **not**: the revocation is known by the number of the provider, but only the waiting codes of the second login are thrown away | `AccountAccessRevocationService` 183-197, 410-411, 678-686; L 1155, 1396 ff.; `PrimarySessionCompletionService` 319-327 | new |

For ONE ID, F2 is the case of R1. Play R7 there too, between the proof and the choice of the organization: STATUS `REAUTH_REQUIRED`, grant `REVOKED` (O 966-971).

## E. The waiting mobile request (I4)

Settings: extra. `app.authorize()` leaves the browser at `/?mobileRequest=<handle>`; the form of the sign-in page then carries the field `mobileRequest`. "Gone" = after a later right sign-in **without** the field, `/oauth2/consent?request=<handle>` shows no request.
Accounts here have a factor that is set up, unless the row says otherwise. Source: L 387-401; `mobile/MobileBrowser` 86-134.

| # | Request, with the field | Expected answer of the old code | The waiting request | State |
|---|---|---|---|---|
| E1 | `/login`, wrong password | `/index?login=failed` | **gone**; a right sign-in afterwards leads to the schedule | new |
| E2 | `/login`, locked out; account inactive; `nextPage=x`; `GET /login` | the refusals of today | gone in each case | new |
| E3 | `/login`, right; page of the code | CODE | kept, under the new number | covered in "the whole way" |
| E4 | then a wrong code below the limit, then the right one | the page again; then 302 to `/oauth2/consent?request=…` | kept, then handed over | new |
| E5 | five wrong codes | P `login.errorUnableToProcess` | gone | new |
| E6 | `/login`, right, **flag** | NEWPW | **all** waiting requests of this browser are gone, those of other windows too; after the change: schedule, no consent page | partly covered ("a password to change"); add the second window and the end |
| E7 | two windows with a request each; a wrong password in the first | | only that of the first is gone; the second still works | new |
| E8 | `/login`, right as **another** person | CODE, then the consent page | handed over; the consent page refuses the device of somebody else | covered ("another person") |
| E9 | the field together with `oauth_token`; the field twice; a handle of another browser | the ordinary answers | not touched: it counts only if there is exactly one, it is known to this session, and there is no `oauth_token` | new |
| E10 | wrong password **without** the field | | kept | new |

## F. ONE ID: between the proof and the organization (I2)

`Person(p, …).linked(boss, organizations=2)`, all proofs given, now at `/oneId/uaoSelect`. In all refusals: no session is signed in and the grant is not `ACTIVE`; after a final one the form cannot be used again.

| # | What happens before the choice | Expected answer of the old code | Source | State |
|---|---|---|---|---|
| F1 | nothing | S; not asked for PIN, password or code a second time | O 898-947 | covered |
| F2 | an administrator saves the login (`save_login`), or resets the password | STATUS `NO_ACTIVE_ONEID_GRANT`: the page itself already looks for grant, link and sequence. If the change falls between that look and the end: `ACCOUNT_EPOCH_CHANGED` or `REAUTH_REQUIRED` | O 1318-1342, 927-937, 966-971 | new |
| F3 | provider set inactive by SQL; account expired by SQL; the link taken away; the right `_oneid.use` taken from the role | STATUS `PROVIDER_INACTIVE`; `ACCOUNT_EXPIRED`; `NO_ACTIVE_ONEID_GRANT`; `MISSING_ONEID_PRIVILEGE` | O 1190-1246, 1329-1335 | new |
| F4 | the flag is set, or the factor switched on, by SQL | **S in both cases.** Asked are link, account number, expiry, lock, provider, roles and the right, then the sequence of revocations; neither the flag nor the factor is looked at, and SQL does not move the sequence. Afterwards: with the flag the session ends at the next page after at most 30 s (B2), with the factor it goes on. The new code does the same | O 898-947, 1190-1246 | new |
| F5 | the server is started again | the session is gone: the form gives 403 (no session, no token); the page itself STATUS `NO_ACTIVE_ONEID_GRANT` | `OneIdUaoSelect2Action` 154-158 | new |
| F6 | the choice is sent twice, one after the other, and twice at the same moment | one after the other: S, then 403 (the page belongs to the ended session). At the same moment: one S; the other STATUS `NO_ACTIVE_ONEID_GRANT` or `CONCURRENT_GRANT_TRANSITION`, or 403. Never two signed-in sessions | same; O 1010 ff. | new |
| F7 | the choice is sent **before** the proof (grant in `PENDING_LOCAL_PROOF`) | STATUS `NO_ACTIVE_ONEID_GRANT`; the proof is still asked for | same | new |
| F8 | the choice is sent from another browser; without a choice; with one that is not offered | 403 (no session, no token); STATUS `UAO_NOT_AUTHORIZED` twice | same, 245-251 | last one covered |
| F9 | the proof is older than 10 minutes | as F5 | O 1350 ff. | new |
| F10 | account factor, `mfaSecret` made unreadable as in D2, before the callback; between callback and form; between GET and POST of the form | STATUS `MFA_SECRET_UNREADABLE`; no new set-up is offered | O 443-450, 586-589, 713-718 | new |
| F11 | a wrong PIN twice, then a wrong code of a *factor* account four times: is the address locked for the usual sign-in? | wrong PINs count there, wrong codes only with the fifth | O 1154-1185 | PIN covered ("guesser"), code new |

## G. From the other findings

| # | Before step | Set-up and request | Expected answer of the old code | Source | State |
|---|---|---|---|---|---|
| G1 | 1 | `log4j2` at debug (`LOG_VERBOSITY=debug`): one request of each kind with a made-up name in the query string; search all log files | which lines hold it today. After step 1 there may be no more of them | `log4j2.xml` | new |
| G2 | 1 | `POST /ws`, `GET /ws`, `/ws/`, each as nobody and signed in, as a form and as multipart | `/ws`: nobody gets the sign-in, a multipart POST 403; **signed in 404, also a POST without a token**: `/ws/*` in the list of CSRFGuard covers `/ws` too, so there is no token check. `/ws/`: 404 for everybody, because it is on the public list and no servlet answers there (?) | `Owasp.CsrfGuard.properties` 213, `CsrfValidator` 102-105; `CarlosCsrfGuardFilter` 125 ff., 376; F 244, 528 ff. | new |
| G3 | 1 | malformed addresses until the limit for all addresses together is reached (3000 a minute; a settings file with `WAF_RATE_LIMIT_DEFAULT_REQUESTS=60` makes it short); `X-Forwarded-For` set | 400, then 429 with `Retry-After`; address in the log line is that of the client; headers of both | `RateLimitFilter`, `CanonicalRequestPathFilter` | extends "rate limit" |
| G4 | 2 | errors after a page that sets its own policy: a document that is missing (`/doc/…pdf` and an address without an ending), the page of an eForm that fails, `/oauth2/consent` with a wrong request; and 404 for `/x.js`, `/x.css`, `/x.pdf`, `/x` | on the error page: **one** `Content-Security-Policy`, the base; `no-store`; `X-Frame-Options` `DENY` if the page had set it, else `SAMEORIGIN` | `ResponseDefaultsFilter` | extends "answers to mistakes" |
| G5 | 2 | 429 for a page, for `/mobile/v1/me`, `/fhir/r4/Patient`, `/oneId/backchannelLogout` (same settings file): all headers | JSON with its own `no-store` for the last three, the error page for the first | `RateLimitFilter` 410-448 | extends "rate limit" |
| G6 | 3 | sign-out of a ONE ID session: all `Set-Cookie` lines with path and attributes; sign-out without a session; twice; the text of the page that is shown | ONE ID cookies expired at `/carlos` and `/carlos/oneId` also without a session; the page says that the sign-out is done and does not post again | `Logout2Action` 255-325 | extends "signing out" |
| G7 | 4 | two `Content-Type` headers, both orders, on `/ws/services/…`, `/ws/rs/tickler/add`, `/ws/oauth/token`, `/mobile/v1/me`, `/oauth2/token`, `/fhir/r4/Patient`, `/login`, a page | **the release has no check for this**: record what it answers. Our line answers 400 everywhere but on the mobile and FHIR addresses. This is a difference that exists already, so record it against our line, too, before step 4; the design keeps the 400 | `CarlosCsrfGuardFilter.statesSeveralContentTypes` of our line, 148-152 | "two types of content" covers one page only |
| G8 | 4 | after each refusal for a missing or wrong token: `logs/csrf.log` | one line "CSRF violation: (user:…, ip:…, method:…, error:…)", none with the token | `log4j2.xml` 19-20, 41-42; `Owasp.CsrfGuard.properties` 270-271 | new |
| G9 | 4 | multipart, length not announced, more than 50 MB, token missing, wrong, in the last part, in the header | 413 where the body was read, 403 where the header was judged | `CarlosCsrfGuardFilter` | extends "bodies that are too large" |
| G10 | 4 | `POST /login` with `Sec-Fetch-Site` = `cross-site`, `same-site`, none; with a foreign `Origin` | record the release and our line; they differ. See `found.md` 1, and keep the reason out of the texts of the case | `BrowserPolicyInterceptor` of our line | new |

## What may be left out, and who covers it then

- **Rows 6 and 20 of [the design](spring-security-design.md) 3.4** ("busy") are a question of timing; **rows 11, 12, 16 and 30** (no security row, password changed while it is checked, staging fails, clean-up of the session fails) need a fault in one exact moment. A running server cannot be made to
  show them reliably. The table test of step 5 plays them with stand-ins, first against the unchanged class.
- Changing a switch of the clinic while a sign-in waits ([the design](spring-security-design.md) section 8, C17) cannot be recorded: the switches are read at the start of the server.
- D6, D8 and the exact moment in F6 need planted faults. If `faults.py` does not get them, the tests of step 5 play them with stand-ins, first against the unchanged class. Say in `RECORDING.md` that they are missing.
- `sec.token.manager` has no class in the repository, so there is nothing to record on a running server; step 3 brings a class of the test tree and plays it against the old `LoginFilter` first.
- Render servlets from another machine are in the attacks ([the design](spring-security-design.md) section 8, B11), in the package test.

# Six small points that the reader of the design left open

L = `login/Login2Action.java`, O = `integration/oneid/service/OneIdDirectLoginService.java`. All are in step 5 or in the recording; a sentence or a row settles each.

- **N1 (step 5, 3.5 act 11). What the strategy throws inside the ONE ID transaction.** 3.5 says for the *provider* that its refusal is caught inside the transaction. For the *strategy* it says only "as 32". Today a revocation or a missing provider comes back
  as an **outcome**, not as an exception, and the transaction commits (O 1045-1067). In future `DisabledException` and `AccountRecordMissingException` come out of the strategy; one that leaves `submitLocalProof` or `completeAfterUaoSelection`
  rolls back: the grant is again `PENDING_…` instead of `REVOKED`, and its tokens stay held instead of going to the clean-up. Nobody gets in (the session has ended), but the state is another one. Also "as 32" would be the wrong answer: ONE ID answers STATUS
  `REAUTH_REQUIRED`, `MISSING_PROVIDER` or `PROVIDER_INACTIVE`, not `/loginfailed`. And if the *gate* refuses, the completion service has not run, so its failure callback does not revoke the grant.
  *Say instead:* the service catches the exceptions of the strategy inside the transaction as well, turns them into today's outcomes, and revokes the grant if the gate refused. `ConcurrentGrantTransitionException` keeps its own answer. Test: grant row and clean-up queue after each.
- **N2 (step 5, 3.5 choice of the organization). "Only act 10 writes that state" is not right.** `OneIdStepUpService` 317-319 also creates grants in `PENDING_UAO`, for a user who is signed in and has given no local proof in this way. What tells them apart is the flow
  mode (`DIRECT_LOGIN`, not `STEP_UP_SUPPLEMENT`), which `resolvePendingGrant` checks (O 1373), and the handle in the session. There is no hole as long as that check stays, but the reason given is the one on which somebody would leave it out.
  *Say instead:* the evidence is `DIRECT_LOGIN` **and** `PENDING_UAO`; `SignInRules.fulfilled(grant)` itself refuses anything else. Test with a step-up grant.
- **N3 (3.5, table, row "Agreement").** "`SignInPolicy` has the step AGREEMENT for ONE ID only": 3.2 has no such step any more; it is one of the missing proofs, act 2. Correct the sentence.
- **N4 (3.4, rows 2, 3, 17, 26: "any").** `/mfa/loginMfa` and `/forcepasswordresetSubmit` are under the token check, which comes first: without a session or with a token of an ended one the answer is 403, and the row is not reached. Only record-also says so. One sentence in front of
  the table, otherwise the test "for each session before" expects a redirect for "nobody".
- **N5 (step 5, 3.4 / 3.5). ONE ID on top of a signed-in session is not described.** `/oneId/login` refuses it (`ALREADY_AUTHENTICATED`; recorded: "signing in again while signed in"). But a ONE ID sign-in that was begun *before* somebody signed in by password in another window comes back later, and
  `stageDirectLoginChallenge` then ends the signed-in session **before** the local proof (O 534-546), as 13 does for the password. The old code stays where it is, so nothing changes by itself; the sentence and the recorded case are missing.
- **N6 (record-also G2).** "`/ws` … signed in … POST without a token 403" contradicts 2.2 and number 11 of 9.1 ("not under the token check"). By reading, the design is right: CSRFGuard's `/ws/*` also matches `/ws` (`CsrfValidator` 102-105), in both lines. The recording decides; correct the row
  so that nobody takes the 404 for a fault.

# Six more cases to record

**I1: yes** (A1 to A18). **I2: yes, but for one row. I4: no, five cases are missing**, among them the one that proves the strategy's own refusal (row 32) for the password. With these it is complete:

| # | For | Case | Expected, by reading |
|---|---|---|---|
| R1 | I4, row 32 | *factor*, waiting for the code; an administrator saves the login with a new **PIN** (`save_login`, not SQL: only the page moves the revocation sequence); then the right code | R `login.errorAccountInactive`, not signed in, both sessions ended; `mfa_success` `mfa` is written, `login` `login` is **not**. (The check of the account does not see it, because password and factor are the same; the completion service does) |
| R2 | I4, row 19 | *factor*, waiting for the code; three wrong passwords for this account from a second browser at the **same** address; then the right code in the first | P `login.errorAccountLocked`; audit `mfa_locked` `login_lockout`; the challenge is gone (L 1013-1032) |
| R3 | I4, row 22, second half | *factor*, waiting for the code; the *account* reaches its limit meanwhile (`mfa_failure_count=5`, `mfa_last_failure_ms`=now by SQL, or wrong codes from three windows at three addresses, two at most at each); then the **right** code | P `login.errorUnableToProcess`; audit `mfa_failed` `mfa`, then `mfa_locked` `mfa`; **not** counted for the address (L 1051-1094; `SecurityDaoImpl` 165-193) |
| R4 | I4, row 29 | *flag*; a trigger on `security` refuses the new password (as in D7) | R `login.errorResetPersistence`; audit `persistence_failure`; the handle is gone, the old password stays (L 573-584) |
| R5 | I4, N5 | "Sign in with ONE ID" begun as nobody; in a second window of the same browser X signs in by password; then the first window comes back from ONE ID. Once with the same person, once with another | X's session has ended before the proof is asked for; the form asks for the proof of the ONE ID person |
| R6 | I2, table B, ONE ID | *flag+factor* with the other settings (the table has only A17, default) | reset-off: code · mfa-off: old + new password, PIN → not signed in · both-off: PIN · pin-off: as A17 |

- **F4 needs no "(?)":** by reading the answer is S. `completeAfterUaoSelection` checks link, account number, expiry, lock, provider, roles and the right (O 1190-1246), then the revocation sequence; neither the flag nor the factor is looked at, and SQL does not move the
  sequence. With the flag the session ends at the next page after at most 30 s (B2); with the factor it goes on. `fulfilled(grant)` behaves the same.
- **"What may be left out" should also name** rows 6 and 20 (busy: a question of timing), 11, 12, 16 and 30. A running server cannot be made to show them reliably; the tests of step 5 play them with stand-ins, first against the unchanged class. Changing a switch while a sign-in
  waits (C17) cannot be recorded either, because the switches are read at the start.
- Covered already by existing cases: row 18 ("the account ends …"), 22 first half, 26 to 28, A8, F1.
