# Ontario ONE ID Identity & ONE Access Provider Gateway Registration Profile

> **Jurisdiction & Default State**: Ontario (`billregion=ON`) only. All three independent runtime switches (`directLoginEnabled`, `stepUpEnabled`, `gatewayEnabled`) ship disabled (`false`) by default, and outside Ontario billing regions all ONE ID user controls remain hidden and endpoints return controlled `404` (`Cache-Control: no-store`) with zero database queries or outbound sockets.

**Upgrading to the stateless login form.** After the update, reload any login
tabs left open from the previous version. A fresh page issues a launch token
valid for 15 minutes. Submitting an expired token from the same origin returns
the user to the login page to start again. A pre-upgrade form with only its
old CSRF token also gets this retry if the session has ended and the browser
reports a same-origin submission. Other submissions without a launch token
return HTTP 403.

---

## 1. Server-Owned Trust Roots & Origin Trust Boundary

Security-critical trust boundaries are read **exclusively** from server-owned configuration files outside the web root (`carlos.properties`) and can **never** be expanded from browser-editable database configuration:

| Property | Purpose | Default |
|---|---|---|
| `oneid.deployment.id` | Stable byte-exact deployment identifier bound into `{ONEID1}` AAD and `oneid_*` unique keys | `default` |
| `oneid.trust.allowedOrigins` | Comma-separated HTTPS allowlist for ONE ID OIDC endpoints | `PROD` (`https://login.oneidfederation.ehealthontario.ca`) and `PST` (`https://login.pst.oneidfederation.ehealthontario.ca`) only |
| `oneid.gateway.allowedOrigins` | Comma-separated HTTPS allowlist for ONE Access Provider Gateway endpoints | `PROD` (`https://provider.ontariohealth.ca`) and `PST` (`https://provider.pst.ontariohealth.ca`) only, and their earlier names `https://provider.ehealthontario.ca` and `https://provider.pst.ehealthontario.ca`. A list set here replaces all four |
| `oneid.viewlet.allowedOrigins` | Comma-separated HTTPS allowlist of the origins a provincial viewlet (for example the consent override viewlet DHDR uses) may be loaded from in the user's browser | unset: no viewlet can be opened |
| `oneid.keystore.dir` | Server-owned directory outside the web root containing private signing, JWE decryption, and mTLS keystores (enforced via `PathValidationUtils`) | unset |
| `oneid.keyring.file` / `oneid.keyring.dir` | Optional external numbered AES-256 keyring properties file for `{ONEID1}` envelopes (when omitted, key `1` is derived via HKDF-SHA256 from `encryption.util.secret.key`). It can be set later; see [Moving to a key file](#moving-to-a-key-file) | unset (HKDF fallback) |
| `oneid.public.baseUrl` | Canonical public HTTPS base URL of this CARLOS EMR deployment | unset |
| `oneid.public.dedicatedOriginConfirmed` | Operator attestation confirming CARLOS EMR runs on a dedicated HTTPS origin | `false` (mandatory `true` for `PROD`) |

On a Debian package install the `carlos-emr` service runs with `ProtectSystem=strict` and may write only
to the directories its unit lists in `ReadWritePaths` (Tomcat's work, temp and prefs directories, heap
dumps, the document store, its logs, `/run/carlos-emr`, the outbound email archive keyring and
`/etc/carlos-emr/oneid-keystores`). The package creates `/etc/carlos-emr/oneid-keystores` owned by
`carlos` with mode `0700`, outside the document store and carried by the nightly `files` backup: set
`oneid.keystore.dir=/etc/carlos-emr/oneid-keystores`.

**Installing a key file.** The settings page does not upload key files. Copy each PKCS#12 file to the server
and put it into that directory by hand, for example with
`sudo install -o carlos -g carlos -m 0600 <file> /etc/carlos-emr/oneid-keystores/`, then enter its path, key
alias and passphrase on the page. CARLOS only reads the files, so any other `oneid.keystore.dir` that the
service can read works as well, and needs no entry in `ReadWritePaths`. CARLOS opens the file each time
it needs a key, so a changed file is in use without a restart.

Non-production Ontario Health environments (`PPE :3443`, `QA :2443`, `DEV :1443`) are blocked by default and require explicit server-file opt-in in `oneid.trust.allowedOrigins` (and `oneid.gateway.allowedOrigins` when issued by Ontario Health onboarding).

**When a setting is wrong.** Each entry of the three `allowedOrigins` lists must be a plain `https` origin (scheme, host and optional port; no path, query or wildcard), and `oneid.keyring.file` must be a readable key file inside `oneid.keyring.dir`. CARLOS starts in any case:

- A wrong entry in `oneid.trust.allowedOrigins` or `oneid.gateway.allowedOrigins`, or a key file that cannot be used, makes ONE ID and the services that use it (the provincial gateway, eReferral, OLIS) unavailable. The default origins or the derived key are never used instead. The application log names the property and the kind of mistake, never the value: `ONE ID and the services that use it are unavailable until this is corrected and CARLOS is restarted: oneid.trust.allowedOrigins: URL must use https scheme`. Sign-in with a CARLOS password, password and MFA changes and login administration go on working, and still end the ONE ID connections of the login they change. Tokens that are due for revocation are revoked at ONE ID after the correction.
- A wrong entry in `oneid.viewlet.allowedOrigins` allows no viewlet origin at all and is logged the same way. ONE ID itself keeps working; the features that need a viewlet report that they are not set up.
- Outside Ontario none of these settings is read.

### Moving to a key file

Without `oneid.keyring.file`, the saved keystore passphrases, the gateway credential and the tokens CARLOS holds are encrypted with key `1`, which is derived from `encryption.util.secret.key`. A clinic can move to a key file at any time:

1. Create the file in a directory only the CARLOS service account can read, with `currentKeyId=2` and one line `key.2=` followed by 32 random bytes in Base64 (`openssl rand -base64 32`). Start at number 2: number 1 is the derived key's.
2. Set `oneid.keyring.file` and, unless the file lies in `oneid.keystore.dir`, `oneid.keyring.dir`. Keep `encryption.util.secret.key` as it is, and restart CARLOS.
3. Open the ONE ID settings page and choose **Save Draft** once, without changing anything. That encrypts the saved passphrases with the new key; the active profile goes on working.

CARLOS goes on reading what the derived key encrypted for as long as `encryption.util.secret.key` stays the same, also when the file has a `key.1` of its own. The derived key encrypts nothing once a key file is set. To change the key later, add `key.3`, set `currentKeyId=3` and keep the earlier lines: a line that is removed makes everything encrypted with it unreadable. Back up the key file separately from the database.

Replacing `encryption.util.secret.key` makes what the derived key encrypted unreadable, whether a key file is set or not. Do steps 1 to 3 first. After a replacement that has already happened, see the paragraph on saved passphrases in section 3.2.

### Dedicated Origin Trust Boundary (RFC 6265 §8.5)

Per RFC 6265 §8.5, browser cookies treat the **entire web origin (`scheme://host[:port]`)** as the security trust boundary. Cookie `Path` scoping prevents accidental collisions between trusted sibling context paths, **not** isolation from untrusted web applications hosted on the same origin. Production (`PROD`) ONE ID activation therefore requires dedicating an HTTPS origin to CARLOS EMR and confirming `oneid.public.dedicatedOriginConfirmed=true`.

---

## 2. Official Ontario Health Environment Endpoints

| Environment | OIDC Authorize & Token Endpoints (OIDC Spec §9.7) | Canonical `private_key_jwt` `aud` (OIDC Appendix F) | Provider Gateway Origin (Gateway Spec §8.0) |
|---|---|---|---|
| `PROD` | `https://login.oneidfederation.ehealthontario.ca/oidc/{authorize,access_token}` | `https://login.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaasoidc/access_token` | `https://provider.ontariohealth.ca` |
| `PST` | `https://login.pst.oneidfederation.ehealthontario.ca/oidc/{authorize,access_token}` | `https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc/access_token` | `https://provider.pst.ontariohealth.ca` |
| `PPE` (opt-in) | `https://login.ppe.oneidfederation.ehealthontario.ca:3443/oidc/{authorize,access_token}` | `https://login.ppe.oneidfederation.ehealthontario.ca:3443/sso/oauth2/realms/root/realms/idaasppeoidc/access_token` | Server-file opt-in only |
| `QA` (opt-in) | `https://login.qa.oneidfederation.ehealthontario.ca:2443/oidc/{authorize,access_token}` | `https://login.qa.oneidfederation.ehealthontario.ca:2443/sso/oauth2/realms/root/realms/idaasqaoidc/access_token` | Server-file opt-in only |
| `DEV` (opt-in) | `https://login.dev.oneidfederation.ehealthontario.ca:1443/oidc/{authorize,access_token}` | `https://login.dev.oneidfederation.ehealthontario.ca:1443/sso/oauth2/realms/root/realms/idaasdevoidc/access_token` | Server-file opt-in only |

**Two names of the gateway.** Version 1.1.0 of the Gateway Transport Specification (section 8.0) renamed the gateways from `ehealthontario.ca` to `ontariohealth.ca`. A new draft holds the current name. A profile that holds the earlier one goes on working and can be changed on the settings page. The sample tokens of the ONE ID specification v1.6 still name the gateway by its earlier address, so CARLOS accepts a token that names the profile's gateway by either name, whichever the profile holds.

Default RFC 7009 revocation and §5.4 RP-initiated end-session paths on the broker origin are `/oidc/oauth2/token/revoke` and `/oidc/connect/endSession`.

The issuer (`iss`) of each environment is its Appendix F audience without the final `/access_token`, for example `https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc` for `PST`. It carries the realm path: the bare host is not an issuer, and CARLOS refuses a sign-in whose `iss` differs from the profile's by a single character.

**Changing the environment.** Choosing another environment on the settings page and saving the draft fills in all of that environment's addresses and audiences, and the gateway origin with its token audience. A clinic moving from `PST` to `PROD` then enters the client ID, keys and gateway credentials Ontario Health issued for production, validates the draft, and activates it with the issuer / client ID migration box ticked. A `PROD` profile that holds an address of another environment is refused; saving its draft again corrects the addresses.

---

## 3. Simulator-Verified vs. Ontario Health Onboarding `provisionalFields`

A draft profile cannot transition to `VALIDATED` or `ACTIVE` while any required onboarding confirmation remains in `provisionalFields`. Identity and Gateway onboarding fields are gated separately so a clinic can validate and operate ONE ID Identity (`directLoginEnabled` / `stepUpEnabled`) before subscribing to ONE Access Provider Gateway APIs (`gatewayEnabled`).

### 3.1 Simulator-Verified Controls (Verified in Local Clean-Room Conformance Suite)

- PKCE (`S256`), single-use `state`, `nonce`, and ModSecurity-safe hex correlation cookies
- `private_key_jwt` (RS256, RSA ≥ 2048, `kid`, Appendix F `aud`, `exp = iat + 60s`, 32-byte `jti`)
- JWE (`RSA-OAEP`/`RSA-OAEP-256` + `A256GCM`/`A128CBC-HS256`) and JWS signature/claim validation, JWKS caching/rotation, `at_hash`/`c_hash`, and `DC_GR_10` atomic `jti` replay rejection
- `{ONEID1}` AES-256-GCM contextual authenticated encryption and keyring rotation
- `OneAccessGatewayClient` mTLS transport, Gateway Spec v1.0 headers (`X-Gtwy-Client-Id`, `X-Gtwy-Client-Secret` only when a secret is stored, `X-Request-Id`, `X-Correlation-Id`, `X-GtwyTxId`, `X-LobTxId`), FHIR `OperationOutcome` issue parsing, and query-stripped transaction audit logging

### 3.2 Clinic-Specific Ontario Health Onboarding Confirmations (Identity Activation)

Must be confirmed against the clinic's Ontario Health onboarding packet and cleared from `provisionalFields` before Identity activation:

- `clientId`: Unique per-clinic/per-instance OIDC client identifier (`DC_GR_4`)
- `issuer`: Exact byte-for-byte broker `iss` URI. The settings page shows it: CARLOS fills in the one Ontario Health publishes for the environment, and fills it in again, to be confirmed again, when the environment changes. A draft an earlier release saved with the bare host as issuer is corrected the same way; an active profile keeps its value until the corrected draft is confirmed and activated. **Validate Draft** compares the issuer with the environment's published metadata (`/oidc/.well-known/openid-configuration`) and refuses a draft that differs or could not be compared. The value itself always comes from the registration, never from that document
- `callbackUri` & `postLogoutRedirectUri`: Exact registered redirect URIs matching `oneid.public.baseUrl`
- `revocationAssertionAudience`: Confirmed RFC 7523 `aud` expected by the broker revocation endpoint
- `activeSigningKeyAlias`: Deployed private signing key alias registered via `/oneId/jwks` or static JWK upload
- Optional confirmations when enabled: `activeDecryptionKeyAlias` (when `jweMode=REQUIRED`), `oidcMtlsKeyAlias` (when `oidcMtlsEnabled=true`), `authTimeTrusted` (defaults `false` under OIDC v1.6.0 until broker semantics are confirmed), `permittedAcrValues` / `permittedAmrValues`, and `inboundBackchannelLogoutEnabled` (defaults `false`; see the next paragraph first). The settings page has these last four under **Connection limits and trusted sign-ins**. While both lists are empty, a trusted sign-in time counts only when an account is linked for the first time (section 8) and never replaces the CARLOS password at sign-in

**Logout notices from ONE ID (back-channel logout).** Leave `inboundBackchannelLogoutEnabled` off until Ontario Health has confirmed that ONE ID sends these notices to the clinic's client, and with which `typ` in the header of the logout token. CARLOS accepts only a token whose header says `typ` is `logout+jwt` (or `application/logout+jwt`). OpenID Connect Back-Channel Logout 1.0 recommends that type (section 2.4) but does not require it, and says that services commonly send tokens without it (section 4.1); Ontario Health's ONE ID specification v1.6 does not mention the notices at all. If ONE ID sends tokens without a type, or with `JWT`, CARLOS refuses every one: ONE ID gets a 400, the ONE ID audit shows `ONEID_BACKCHANNEL_LOGOUT_REJECTED` with `TOKEN_TYPE_CONFUSION`, and a user who signs out at ONE ID stays signed in to CARLOS until the time limits in section 5 end the session. Confirm compatibility with both `OneIdTokenValidator.preValidateLogoutTokenStructure` and `verifyLogoutTokenClaims` before enabling notices. CARLOS records receipt of each verified notice in the same transaction as the local revocations and the success audit. If that transaction rolls back, the broker can retry the same notice.

**Validate Draft** and activation open every keystore the profile uses, as a sign-in does, and name the one that cannot be used: a wrong path, alias or passphrase, or an expired certificate. The Gateway mTLS keystore is opened when the Gateway fields are validated, at activation while the Gateway is on, and when it is switched on.

If the saved passphrases can no longer be decrypted, because the ONE ID keyring or `encryption.util.secret.key` was replaced, saving, validating, activating and switching the Gateway on say so and change nothing. Put the earlier key back if you can. If it is lost, type every passphrase and the gateway credential on the settings page again and save the draft: what you type replaces all the saved ones, and the page names each field that was left blank and is no longer stored. Then validate and activate. ONE ID connections that were open when the key was replaced have to be made again. A sign-in that ends for one of these causes leaves `KEY_FILE_UNUSABLE` (with the keystore concerned) or `KEY_PASSPHRASES_UNREADABLE` in the ONE ID audit and one line in the server log.

**What the log keeps.** Saving a draft writes one entry to the CARLOS log (table `log`, action `ONEID_CONFIG_DRAFT_CHANGED`) for each changed field, with the name of the field and its old and new value, in the same transaction as the save. Of a passphrase or the gateway credential it says only that it was entered, replaced or removed. Withdrawing a key (section 6) writes the fields it empties in the same way: those of the active profile as `ONEID_KEY_WITHDRAW`, those of the draft as `ONEID_CONFIG_DRAFT_CHANGED`.

### 3.3 Clinic-Specific Ontario Health Onboarding Confirmations (Provider Gateway Activation)

Must be confirmed and cleared from `provisionalFields` before setting `gatewayEnabled=true`:

- `gatewayBaseOrigin`: Confirmed Provider Gateway HTTPS origin inside `oneid.gateway.allowedOrigins`. The settings page stores it in its plain form (lower case, without `:443` or a closing slash); an address with a path, query or fragment is refused. The audience a gateway token must name follows from it and is not entered separately
- `gatewayClientId`: Clinic-specific Gateway client ID (`X-Gtwy-Client-Id`)
- `gatewayClientSecret` (optional, stored encrypted): Only for a clinic whose registration still includes a client secret (`X-Gtwy-Client-Secret`). Gateway Transport Specification v1.1.0 no longer has one (section 3.0), so leave the field empty otherwise; CARLOS then sends no such header. To drop a stored secret, tick **Remove the saved credential** on the settings page, save the draft and activate it
- `gatewayMtlsKeystorePath` & `gatewayMtlsKeyAlias`: Dedicated mTLS client certificate keystore/alias issued by Ontario Health PKI (distinct from OIDC signing/decryption keystores)
- `approvedGatewayScopes`: Registered LOB scopes (never `offline_access`)
- `gatewaySubscribedProductVersions`: Exact 4-part semantic versions (`<Major>.<minor>.<revision>.<build>`) per subscribed API product (e.g., `DHIR`, `DHDR`, `CMS`)

---

## 4. Organizations (Under Authority Of)

OntarioMD's Federation ID and SSO requirements (SSO03.01 to SSO03.05) make the choice of organization the EMR's own. CARLOS keeps each user's organizations, asks the user when there are several, and never relies on Ontario Health's organization picker.

**Assigning organizations.** Administration > Ontario ONE ID > UAO Assignments (`admin/oneId/uao`, needs `_admin.oneid.config`) holds, for each provider, the organization identifiers the provider may act under and a friendly name for each. A provider may have none, one or several. Use **Deactivate** on a row to withdraw an assignment; saving the same provider and identifier again reactivates it and updates the friendly name. Deactivating an assignment ends that provider's ONE ID connections under that organization at once, including a session the provider opened with ONE ID under it, and queues the tokens of those connections for revocation at ONE ID. Other providers who hold the same organization are not affected: neither their connections nor their tokens are touched.

The page refuses a provider number that no provider has, an identifier of more than 128 characters and a name of more than 255. Every change is written to the ONE ID security audit as `ONEID_UAO_UPDATED`, in the same transaction as the change itself: `actor_security_no` is the administrator, `detail_summary` holds the provider number, the organization and the assignment before and after (active, default, name), and `security_no` is the provider's CARLOS login when the provider has exactly one.

**Two notations, one organization.** Ontario Health writes an organization either as its identifier alone or as the identifier after its OID and a colon (`2.16.840.1.113883.3.239.9:<identifier>`). CARLOS treats the two as the same organization wherever it compares them, and refuses a second row for one provider that differs from an existing row only in notation. The notation entered here is the one sent to ONE ID, so enter the identifier as Ontario Health's onboarding documents give it.

**With the gateway on (`gatewayEnabled=true`), CARLOS chooses and the token confirms.**

- A request for the gateway's token always names the organization. ONE ID shows its own picker only to a request that asks for a health service without naming one, so that picker is never shown.
- **Connect ONE ID** from a password session: a provider with one organization is connected under it. A provider with several, who has not yet chosen, signs in to ONE ID first, chooses in CARLOS, and is then sent to ONE ID a second time for the gateway's token; ONE ID already has the session, so the second trip normally shows nothing. A provider with no organization is refused before ONE ID is contacted. A session that already holds a ONE ID connection, or was opened with ONE ID, is reconnected under the organization it is using, without being asked again.
- A sign-in with ONE ID (Direct ONE ID Login) settles the organization in CARLOS but holds no gateway token: a sign-in cannot name an organization, because the user is not known until ONE ID has answered. The first use of a gateway service asks the user to **Connect ONE ID** once.
- The access token's audience is checked against what was asked for. A request for the gateway's token must come back naming the registered gateway origin, by its current or its earlier name (section 2). A request for identity only (a sign-in, or the first of two trips) may name it or not, because the gateway is ONE ID's default audience. That holds with the gateway off as well: the origin that is accepted is the **Gateway Base Origin** on the settings page, so leave it filled in at a clinic that uses only ONE ID sign-in. Such a token is never kept for use at the gateway. Any other audience is refused. ONE ID's specification does not say which address the token of a client registered for identity only names, so note the audience ONE ID really sends during partner testing.
- A connection is made only if the returned token names the organization CARLOS asked for. If it names another, or none, the user sees "Ontario ONE ID did not confirm the organization that was requested" with a support reference, and no connection is made. Check that the organization identifier in CARLOS is the one Ontario Health registered for that user.
- The provider's ONE ID account page shows the organization in use and, for a provider with several, a **Switch organization** link. Switching does not log the user out. The page offers **Connect ONE ID** whenever the session holds no gateway token it can use, including after a connection's ten-minute token has expired. When a connection made with **Connect ONE ID** has ended, a session opened with ONE ID goes on under its sign-in, and the page and the picker both work from that.

**Registration settings that matter here.**

- `uaoSelectionSource` must be `RP_PICKER` (the default) to enable the gateway. `BROKER`, which leaves the choice to ONE ID, is refused by profile validation when `gatewayEnabled=true`.
- `authorityMode` should stay `LOCAL_AUTHORIZATION` (the default) for gateway services such as DHDR: the organizations offered to a user are then the ones assigned in CARLOS, as OntarioMD's requirement words it. Under `FEDERATION_ENTITLEMENT` the list comes from the user's ONE ID token instead, every first connect takes the two trips described above, and whether that arrangement meets SSO03.03 has not been confirmed with OntarioMD.

---

## 5. Three Distinct Timeout Layers

CARLOS EMR enforces three independent timeout layers and never conflates them:

1. **Local CARLOS Session Inactivity (`INACTIVITY_LIMIT_MINS`)**: Governs the local Tomcat `HttpSession` lifetime across all clinical requests and heartbeats (`SessionHeartbeatController`). Applies uniformly to password, MFA, and Direct ONE ID sessions.
2. **ONE ID Browser Grant Idle & Absolute Lifetime**: Stored on `oneid_browser_grant` (`idle_expires_at`, `absolute_expires_at`), so it holds across nodes. The two kinds of grant follow different rules:
   - A **Direct ONE ID Login** grant is the CARLOS session itself. Its idle limit is `INACTIVITY_LIMIT_MINS`, as for a password session, and moves forward with the user's own requests (it is written at most about once a minute, so that the requests of one page do not compete for it); its absolute end is eight hours after the ONE ID sign-in, and no activity moves it. The life of the sign-in's tokens does not end the session: the Ontario Health specification lets the user go on after the ONE ID session has timed out (`DC_GR_14`). The local proofs that open the session must follow within ten minutes of the ONE ID sign-in.
   - A connection made with **Connect ONE ID** (step-up) is bounded by the profile's `maxIdleSeconds` (900 unless changed) and `maxGrantLifetimeSeconds` (3600 unless changed). Both are set on the settings page, under **Connection limits and trusted sign-ins**, and hold after the draft is activated; the idle limit must be at least 60 seconds and no longer than the longest connection, which must be at least 300. They can only shorten a connection, because the token expiry in layer 3 ends it as well. It gets its idle limit once, when it is made, so a `maxIdleSeconds` under 600 ends such a connection before its ten-minute access token does.
3. **Broker / IdP Token Expiry (`broker_expires_at`, `access_token_expires_at`)**: Derived dynamically from validated broker token timestamps (`exp`, `iat`, `expires_in`) per OIDC Spec Appendix E (nominal reference windows: `5m` authorization code, `10m` access token, `60m` ID token) rather than hardcoded fixed durations. It bounds a connection made with **Connect ONE ID**; on a Direct ONE ID Login grant `broker_expires_at` repeats the absolute end. Effective grant expiry is strictly `min(idle_expires_at, absolute_expires_at, broker_expires_at)`. A gateway call additionally needs an unexpired access token, so a grant can be used for gateway services until the earliest of those three and `access_token_expires_at`.

When a connection ends, its access token is revoked at ONE ID. A logout, a disconnect, an unlink and a change of the user's CARLOS login queue the token at once. Users who change their own CARLOS password or PIN stay signed in, also in a session opened with Direct ONE ID Login; a connection made with **Connect ONE ID** ends, and is made again when a provincial service needs it. The clean-up job, which runs once a minute, queues the tokens of connections that simply ran out, and tries a revocation that failed again. It does not ask ONE ID about an access token that has expired in the meantime: such a token is worth nothing any more, so CARLOS erases it. A logout always asks. ONE ID is asked while no database transaction is open, so an unreachable ONE ID delays nobody's password change or login edit.

The encrypted tokens are kept in `oneid_token_cleanup_queue`. The access token is erased when ONE ID confirms its revocation or when it has expired; the ID token stays until a day after the connection's absolute end, because a logout sends it to ONE ID. A row whose revocation failed for good (`EXHAUSTED`) stays, so that an operator can see it, but its tokens are erased as well a day after that end, when none of them can be valid any more. Rows without such a failure are deleted thirty days after that end.

---

## 6. Key Rotation & Compromised Key Withdrawal

All of this is on the ONE ID settings page (`admin/oneId/settings`, needs `_admin.oneid.config` write).

**When a certificate expires.** **Keys and certificates** lists every key of the active profile, or of the draft while no profile is active, with the days left on its certificate, and marks a key with fewer than thirty days, an expired one and one that cannot be read. CARLOS refuses to use a key whose certificate has expired: with the signing key, every ONE ID sign-in fails from that day. Nothing else warns of the date, so look at the page regularly.

**Changing the signing key.** Keep the former key published until ONE ID has read the new one from `/oneId/jwks`:

1. Add the new key to the signing key file on the server, beside the former one and under an alias of its own (section 1).
2. Enter the new alias as **Active Signing Key Alias** and the former one under **Earlier signing keys that stay published**, one alias per line and at most four. Save, validate and activate the draft. Activation ends the ONE ID connections that are open.
3. Once sign-ins work with the new key, empty that field, save, validate and activate again, and delete the former key from the file.

After activation, check that every CARLOS node publishes the new key. The node handling the change refreshes its local key set after commit. Other nodes may cache the previous set for up to 20 seconds. The public response also allows downstream caches to retain a key set for five minutes. Confirm ONE ID has refreshed its copy before retiring the former key.

If Ontario Health holds a copy of the public key instead of reading `/oneId/jwks`, send them the new one and wait for their confirmation before step 2.

**Changing the decryption key.** Only for a clinic whose sign-in answers Ontario Health encrypts (`jweMode=REQUIRED`). The steps are the same, with **Active Decryption Key Alias** and **Earlier decryption keys**; `/oneId/jwks` publishes signing keys only, so Ontario Health has to be given the new public key. An earlier decryption key whose certificate has expired is passed over and does not stop a sign-in. An earlier key that is no longer in the file does stop it, so take its alias out of the field before you delete the key.

**Withdrawing a stolen key.** Choose the key under **Withdraw a stolen key**, tick the box and confirm. In one step CARLOS takes the alias out of every place in the active profile and in the draft, advances `profile_generation`, ends every ONE ID connection and queues its tokens for revocation. `/oneId/jwks` no longer publishes the key; ONE ID may keep the copy it fetched before, so tell Ontario Health at once. If CARLOS was using the key, the page says so, and ONE ID sign-ins or gateway calls fail until the alias of another key is activated. CARLOS does not change the key file: delete the key from it as well. An alias that is used in several key files is taken out for all of them.

---

## 7. Ontario DHDR

DHDR (issue #3983) is the first gateway service that uses all of this profile. It needs:

- `stepUpEnabled` and `gatewayEnabled` on. DHDR calls carry the user's own access token, and
  only step-up can renew it after its ten minutes; until both are on, the DHDR pages say that
  DHDR is not set up and send nothing.
- The DHDR resource profile in `approvedResourceProfiles`, and entries for `DHDR` and `CMS` in
  `gatewaySubscribedProductVersions`. Once a resource profile has been entered, the previous
  release cannot read the profile: clear the field, save and activate before going back.
- The Context Management origin in `oneid.gateway.allowedOrigins`, and the consent viewlet's
  origin in `oneid.viewlet.allowedOrigins` (section 1).
- A read timeout of at least 60 seconds (**Longest wait for a gateway answer** on the settings page,
  5 to 65): it is the one timeout for DHDR, Context Management and the viewlet load.
- `authorityMode` left at `LOCAL_AUTHORIZATION` (section 4).

Each DHDR action reads the session's grant once and binds every gateway call of that action to
it (`requireGrantId`), so an organisation switch or reconnect in another window cannot change
the organisation in the middle of a search or a consent step. Setup, auditing and the known
limits are in [the DHDR guide](dhdr-integration.md).

---

## 8. Linking an Account for the First Time

A user links their own account from the ONE ID account page: they enter their CARLOS password, sign in at ONE ID, check on **Confirm Ontario ONE ID Account Link** what came back, and finish the link. ONE ID can answer from a session that somebody else left open on the workstation, and CARLOS cannot see when the user signed in there. So the link needs one of two proofs that the ONE ID is the user's own (`OneIdAccountLinkService`):

- **Another person confirms it.** This is the way that works today. The confirmation page shows an eight-character check code. A person with write access to `_admin.oneid.recovery` opens Administration > Ontario ONE ID > Emergency Recovery & Reconcile, finds the user in the list of people who want to link their ONE ID, speaks to them, enters the check code they read out and the e-mail address for security notices, and confirms. The user then chooses **Check again** and finishes the link.
- **A sign-in time that ONE ID vouches for** (`authTimeTrusted`, section 3.2). It stays off until Ontario Health has confirmed what the claim means. With it on, the second person is still needed while the account has no address for security notices.

What a clinic has to arrange:

- No role holds `_admin.oneid.recovery` when CARLOS is installed. Grant it, with write access, to the role of the people who are to confirm links: Administration > Assign Role/Rights to Object. The right also opens Administration for them, where they see this page and whatever their other rights allow.
- Nobody confirms their own request, so a person who holds the right needs a second person who holds it.
- The user has five minutes from entering their CARLOS password until the link is finished, and the confirmation has to come within them. Arrange it before starting. A request that has run out is started again.
- The address for security notices belongs to the account. CARLOS writes to it when a ONE ID is linked or removed. For an account that already has one, the list fills it in. A notice that could not be delivered is tried five times and then listed on the same page (Emergency Recovery & Reconcile), where the person with the recovery right sends it again once the e-mail settings are right.

The confirmation is kept in the encrypted record of that one sign-in and ends with it. It is written to the ONE ID security audit (`ACCOUNT_LINK_CONFIRMED_BY_OPERATOR`, with both people's `security_no`) and to the CARLOS log (`oneid.link.confirm`). A link that is refused when the user finishes it is written to the security audit as `ACCOUNT_LINK_REFUSED` with the reason, and the page that tells the user why shows the support reference of that record.

To end the link of somebody else's account, for example when they lost their ONE ID or left the clinic, use **Emergency Admin Unlink** on the same page. It lists every linked account with the person's name, their login name and the day it was linked. Choose the reason in that row and remove the link.
