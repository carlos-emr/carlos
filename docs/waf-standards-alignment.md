# WAF Standards Alignment — CARLOS EMR

This document maps each WAF component in CARLOS EMR to the security standards and controls it addresses.

## WAF Architecture Overview

The WAF layer consists of servlet filters that run before all application logic. Today it has two filters. `XforwardHeaderFilter` runs first and takes the client address from `X-Forwarded-For`, and the protocol, host and port the client used from `X-Forwarded-Proto`, `X-Forwarded-Host` and `X-Forwarded-Port`, only when the immediate peer is a trusted proxy (`WAF_TRUSTED_PROXY_IPS` / `WAF_TRUSTED_PROXY_CIDRS`); otherwise the client is the peer itself and the request is what Tomcat received. The packaged setup leaves both properties empty: there Tomcat's `RemoteIpValve` reads the headers first. `RateLimitFilter` then counts requests against that address, and rate limiting is **enforced by default**. `GeoIpFilter` and `WafFilter` below are planned and **not yet implemented**: no setting turns them on, and the `WAF_GEOIP_ENABLED` and `WAF_ENABLED` keys named in the tables below have no effect yet.

```
Filter Chain Order (first to last):
1. XforwardHeaderFilter — client address, protocol, host and port: X-Forwarded-* from a trusted proxy only
2. RateLimitFilter      — per-IP rate limiting with path tiers
3. GeoIpFilter          — GeoIP country filtering (not yet implemented)
4. WafFilter            — request inspection: SQLi, XSS, traversal, bots (not yet implemented)
5. [Application filters: CSRF, LoginFilter, session management, etc.]
```

`XforwardHeaderFilter` comes first so that a client behind the reverse proxy is limited by its own address rather than the proxy's, and so that a client talking to Tomcat directly cannot pick its address with a forged header. Rate limiting comes next because it is the cheapest check (a counter increment) and rejects abusive traffic before more expensive processing.

Multipart upload size enforcement is currently handled by `CarlosCsrfGuardFilter`
and `MultiReadHttpServletRequest`, which reject multipart request bodies larger
than 50 MB before upload handlers execute.

---

## NIST SP 800-53 Mapping

| Control | Name | CARLOS Implementation |
|---------|------|-----------------------|
| **SC-5** | Denial-of-Service Protection | `RateLimitFilter` — per-IP fixed-window rate limiting with configurable path tiers. Controlled by `WAF_RATE_LIMIT_ENABLED` in `carlos.properties`. |
| **SC-7** | Boundary Protection | `GeoIpFilter` — GeoIP country filtering. Controlled by `WAF_GEOIP_ENABLED`. *(Not yet implemented)* |
| **SC-8** | Transmission Confidentiality | HTTPS enforced via Tomcat connector configuration. |
| **SC-28** | Protection of Information at Rest | PHI encryption at the application layer (`EncryptionUtils`). |
| **SI-3** | Malicious Code Protection | `WafFilter` — request inspection for SQLi, XSS, path traversal, and bot signatures. Controlled by `WAF_ENABLED`. *(Not yet implemented)* |
| **SI-4** | System Monitoring | Detect mode in all WAF filters. Setting `WAF_RATE_LIMIT_MODE=detect` logs violations without blocking, enabling dry-run observation before enforcement. |
| **SI-10** | Information Input Validation | OWASP Encoder (`Encode.forHtml()`) on all JSP outputs; parameterized queries throughout DAO layer; `WafFilter` for request-level validation. |

---

## OWASP Top 10 (2021) Mapping

| Risk | Name | CARLOS Implementation |
|------|------|-----------------------|
| **A01** | Broken Access Control | Every page [declares who may use it](web-pages.md#who-may-use-a-page), and `SecurityInfoManager` decides; `PathValidationUtils` for file path operations. |
| **A02** | Cryptographic Failures | Bouncy Castle / Spring Security Crypto for password hashing; PHI encryption. |
| **A03** | Injection | Parameterized queries throughout; `WafFilter` SQLi rule group 942xxx. *(WafFilter not yet implemented)* |
| **A05** | Security Misconfiguration | Rate limiting enforced by default; the other WAF components are opt-in via `carlos.properties`. |
| **A07** | Identification and Authentication Failures | `RateLimitFilter` brute-force protection, enforced by default, on `/login` (30 req/60s), `/mfa/` (30 req/60s), the forced password reset (10 req/60s) and the SOAP and OAuth login routes; MFA enabled by default. |

---

## OWASP CRS (Core Rule Set) Mapping

| Rule Group | Description | CARLOS Implementation |
|------------|-------------|-----------------------|
| **912xxx** | DoS Protection | `RateLimitFilter` — fixed-window counter per IP with configurable path tiers. |
| **941xxx** | XSS | `WafFilter` XSS rule group. *(Not yet implemented)* |
| **942xxx** | SQL Injection | `WafFilter` SQLi rule group. *(Not yet implemented)* |

---

## OWASP ASVS 4.0 Mapping

| Section | Requirement | CARLOS Implementation |
|---------|-------------|-----------------------|
| **§11.1.4** | Rate limiting on authentication endpoints | `RateLimitFilter` enforces the login, MFA, password reset and ONE ID tiers listed below by default. |

---

## RateLimitFilter Configuration Reference

All configuration via `carlos.properties`. See also `src/main/webapp/WEB-INF/waf-rules.properties`.

Rate limiting is enforced by default, so a deployment with no WAF in front of Tomcat still
throttles credential guessing on the pre-authentication routes. Counters are kept per IPv4 `/32`
address (with IPv4-mapped IPv6 literals unwrapped to IPv4) and per IPv6 network prefix
(`WAF_RATE_LIMIT_IPV6_PREFIX_LENGTH`, default `/64`) so hosts sharing an IPv6 prefix share one
counter bucket. Behind a reverse proxy on another host, set `WAF_TRUSTED_PROXY_IPS` or
`WAF_TRUSTED_PROXY_CIDRS` so `XforwardHeaderFilter` restores the client address; otherwise every
user shares the proxy's counter. For a same-host proxy, configure Tomcat's `RemoteIpValve`
or explicitly trust the proxy address. When a request carries a forwarding header,
CARLOS honours an exact exemption for the resolved client. A loopback or trusted proxy
address that remains visible as the peer still counts against its own limits.
To observe before blocking, set `WAF_RATE_LIMIT_MODE=detect`.

| Property | Default | Description |
|----------|---------|-------------|
| `WAF_RATE_LIMIT_ENABLED` | `true` | Master toggle. `true`, `yes`, or `on` enables it. |
| `WAF_RATE_LIMIT_MODE` | `enforce` | `enforce` = block with HTTP 429; `detect` = log only. |
| `WAF_RATE_LIMIT_DEFAULT_REQUESTS` | `3000` | Global max requests per window for every path, static assets included. A request that also matches a path tier must pass both counters, unless that tier is listed in `WAF_RATE_LIMIT_INDEPENDENT_PATHS`. A flood backstop sized for a clinic sharing one NAT address, not a per-user limit. |
| `WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS` | `60` | Global window duration in seconds. |
| `WAF_RATE_LIMIT_PATHS` | *(see below)* | Comma-separated path tiers: `path=requests/windowSeconds`. |
| `WAF_RATE_LIMIT_INDEPENDENT_PATHS` | `/ws/rs/soapTokens` | Comma-separated tiers, each written exactly as in `WAF_RATE_LIMIT_PATHS`, counted on their own counter alone: a request on one takes nothing from the global allowance and is not refused when that allowance is used up. An entry that is not a tier is skipped with a warning, and its requests keep the global counter. A missing key lists none. |
| `WAF_RATE_LIMIT_EXEMPT_IPS` | `127.0.0.1,::1,0:0:0:0:0:0:0:1` | Exact-host IPs exempt from rate limiting (never prefix-masked). |
| `WAF_RATE_LIMIT_IPV6_PREFIX_LENGTH` | `64` | IPv6 prefix length (`1`–`128`) used to aggregate client counters so all hosts within that prefix share one bucket. IPv4 addresses (including IPv4-mapped IPv6 literals) always remain `/32`. The default `64` matches the packaged nginx `/64` zones. |
| `WAF_RATE_LIMIT_MAX_COUNTERS` | `50000` | Maximum retained counters in the bounded Caffeine cache (W-TinyLFU eviction + idle access expiry). |
| `WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS` | `300` | Periodic Caffeine cache maintenance interval in seconds. |

**Default path tiers (`WAF_RATE_LIMIT_PATHS`):**

```
/login=30/60                     — password guessing (shared by staff behind one NAT)
/logout=120/60                   — sign-out
/logoutPage=120/60               — sign-out page
/oneId/=60/60                    — shared tier for other ONE ID routes
/oneId/login=30/60               — launches
/oneId/callback=45/60            — callbacks
/oneId/callbackContinue=45/60    — continuations
/oneId/uaoSelect=60/60           — organization picker views and submissions
/oneId/directChallenge=30/60     — separate allowances for views (GET and HEAD) and proofs (POST)
/oneId/jwks=60/60                — published keys
/oneId/backchannelLogout=60/60   — back-channel logout
/mfa/=30/60                      — MFA code guessing
/forcepasswordreset=10/60        — forced reset page
/forcepasswordresetSubmit=10/60  — forced reset submit abuse
/ws/LoginService=30/60           — SOAP password login
/ws/oauth/=60/60                 — OAuth 1.0a token endpoints
/lab/CMLlabUpload=30/60          — external lab integration
/lab/newLabUpload=30/60          — external lab integration
/ws/rs/soapTokens=30/60          — SOAP token revocation (independent of the global counter)
/ws/=1200/60                     — REST and SOAP API traffic
/.well-known/oauth-authorization-server=60/60  — OAuth discovery
/oauth2/=60/60                   — mobile OAuth endpoints
/mobile/v1/=1200/60              — mobile resources
/fhir/r4/.well-known/smart-configuration=60/60 — SMART discovery
/fhir/r4/smart=60/60             — SMART protocol endpoints
/fhir/r4=600/60                  — FHIR base and resource requests
/smart/launch=60/60              — launch handles
/smart/consent=60/60             — consent decisions
```

The ONE ID service also limits callbacks and continuations to 45 combined per address per minute.
A form POST followed by a continuation consumes two of those permits. Sites overriding
`WAF_RATE_LIMIT_PATHS` should include the individual ONE ID tiers so a clinic sharing one
address does not spend the same allowance at every step of a sign-in.

`/ws/rs/soapTokens` has its own counter, and is listed in `WAF_RATE_LIMIT_INDEPENDENT_PATHS`, so
that an administrator can still revoke a SOAP token while other traffic from the same address has
used up that address's allowances. A stolen token flooding `/ws/` from inside a clinic network uses
up the address's `/ws/` tier, and it can use up the global counter too, alone or together with the
clinic's own pages and static assets. A revocation request is counted on neither: its own tier,
30 a minute, is the only limit it meets in this filter. The front doors keep the same
separation: the Debian nginx site and the carlos-podman WAF give `/carlos/ws/rs/soapTokens` its own
`limit_req` zone (`carlos_wsrevoke`), apart from the `carlos_wsrest` zone the rest of `/ws/rs`
shares. Otherwise the edge would answer the revocation with 429 before this filter saw it.

Both limits are counted per address and before authentication. Neither the edge nor this filter can
tell an authorized responder from an anonymous caller: an attacker can rotate any key that would
separate them, such as a session cookie. So a flood aimed at the revocation route itself, from the
administrator's own address, can still exhaust it. The fallback does not use that route. Changing
the account's password invalidates every SOAP token it holds for good, because `SoapTokenService`
binds each token to the stored password hash, provider and user name. Setting the account's expiry
date to today or earlier stops every token at once, because the service refuses an account whose
expiry date has arrived, but it is only a block: the tokens are not deleted, and they work again if
the date is cleared or moved later while they are still live. Change the password or revoke the
tokens before restoring the date. A future expiry date stops nothing until it arrives. Tokens live
at most 24 hours.

The fallback page is not on an independent tier: the global counter counts it, so a flood that has
used up the address's global allowance refuses it too. An independent tier would not help, for the
reason above: a flood aimed at it from the same address could exhaust it as well. Use the page from
an address the flood is not coming from. As a last resort, set `WAF_RATE_LIMIT_MODE=detect` and
restart: this filter then refuses no address until it is set back to `enforce`, while the front
door's limits and the login lockout stay.

Tiers are matched on the container-decoded path, so an encoded alias such as `/%6cogin` counts
against `/login`.

### Deployment Notes

- **Reverse proxy:** If CARLOS is behind a reverse proxy (nginx, Apache) on another host, list it in `WAF_TRUSTED_PROXY_IPS` or `WAF_TRUSTED_PROXY_CIDRS`. `XforwardHeaderFilter`, mapped before `RateLimitFilter` in `web.xml`, then counts the real client IP rather than the proxy's, which would otherwise throttle every user together.
- **Proxy that ends HTTPS (not the Debian package):** list it the same way, a proxy on the same host as `127.0.0.1` or `::1`, and let it set `X-Forwarded-Proto`, `X-Forwarded-Host` and, for a public port other than 443, `X-Forwarded-Port`, replacing what the client sent. Without them CARLOS takes every request for plain HTTP: OAuth-signed API calls fail with an invalid signature, and pages that save through the REST interface are refused with `CSRF_FORBIDDEN`. The `Secure` flag of the session cookie still needs Tomcat itself to know the protocol (`RemoteIpValve`, or `scheme` and `secure` on the connector); see the session settings in `web.xml`.
- **Shared hosting:** If multiple CARLOS instances share a reverse proxy, per-IP rate limiting is applied independently per instance (no shared state).
- **Monitoring probes:** Add monitoring probe IPs to `WAF_RATE_LIMIT_EXEMPT_IPS` to prevent false positives.
