# SOAP token lifecycle

SOAP login and `login2` keep their published response types and string token
field. They now issue independent 256-bit random bearer tokens (`ct1.` followed
by URL-safe Base64). Only a namespaced SHA-256 digest is stored in the existing,
indexed `SecurityToken.token` column. The token, password hash and username are
not written to token metadata or issue/revocation audit data. The `soap1:` stored-digest namespace is reserved and excluded from generic token
lookup, including case aliases, so a stored hash cannot itself be replayed as a
credential through another token consumer. Issuance fails if a custom DAO does
not enforce that purpose boundary. Custom token consumers and housekeeping must
reserve this namespace. Other token purposes retain their representation and
lookup API.

The default lifetime is 60 minutes. Set `soap.token.ttl.minutes` to an integer
from 1 through 1440; an invalid setting fails explicitly during service setup.
New settings affect newly issued credentials. Tokens are reusable until expiry
or revocation. Absolute epoch timestamps in metadata determine validity across
JVM timezone differences; the legacy table's display date is not the authority.
Cluster clocks must be synchronized; validation permits up to one minute of
forward issue-time skew and never extends the absolute expiry.

Validation reads shared storage on every request, binds the credential to the
security account, username/provider and current password hash, and checks the
account expiry. A changed binding rejects the old credential. Explicit
revocation removes the account's SOAP token rows, independently of credential
changes, and records the actual removed count. Already authenticated in-flight
requests are not undone; subsequent validation sees committed revocation. No
per-JVM token cache or JVM-start seed is used. Restarting a node retains valid
persisted credentials, and another upgraded node can validate them.

## Account policy

`LoginService` and every SOAP service that checks a WS-Security UsernameToken
share one check (`WsUtils.checkAuthenticationAndSetLoggedInInfo`). A SOAP caller
can send only a password or a token, so SOAP refuses an account whenever the web
login would refuse it or would ask it for something SOAP cannot carry:

- its provider record is missing or inactive (`provider.status = '0'`);
- it has expired: `b_ExpireSet = 1` with a missing or past `date_ExpireDate`, as
  at the web login, or any past `date_ExpireDate`, a stricter rule SOAP has
  always applied;
- a forced password reset is pending (`forcePasswordReset`) while
  `mandatory_password_reset` is on (the default), since a SOAP client cannot
  change the password. With the setting off, the web login admits such an
  account and so does SOAP;
- its web login from the caller's address would demand a second factor: an MFA
  code (`mfa.enabled=true` and the account uses MFA), or the legacy PIN
  (`b_RemoteLockSet = 1` from a WAN address, `b_LocalLockSet = 1` from an address
  matching `login_local_ip`, while `mfa.legacy.pin.enable` is on). The legacy PIN
  defaults to on when MFA is off, and new accounts usually carry
  `b_RemoteLockSet = 1`, so this refuses most ordinary accounts from WAN
  addresses. Setting `soap.auth.allow.second.factor.accounts=true` lifts this
  rule (see **Integration accounts** below);
- a password lockout is active for the caller's address. It is the web login's
  lock list, and a failed SOAP attempt counts toward it. By default
  (`login_lock` unset) failures are counted per address, so an address that
  reaches `login_max_failed_times` is refused for every account. With
  `login_lock=true` they are counted per account and address, so only that
  account is refused, and only from that address.

Every refusal returns the same authorization fault; the reason is logged
server-side only (`SOAP authentication refused: reason=..., securityId=...,
remote=...`), with no user name or credential. Two refusals come first and cost
no BCrypt work: a request with no credential, and an active lockout. Both are
reached the same way whether or not the claimed account exists: a name with no
account is counted under its own lock-list entry. Every other refusal (unknown account,
refused account, wrong password) costs one BCrypt verification, against the
account's hash or a decoy, so the answer time does not reveal whether the
account exists or which account rule refused it. The one exception is a live
token refused by a rule checked after the credential (below): it is recognized
without BCrypt, as an accepted token is, which tells the caller only that the
random 256-bit token it already holds is live.

**Integration accounts.** Give each integration its own account with an active
provider, no MFA and its PIN flags cleared (`b_RemoteLockSet = 0`, and
`b_LocalLockSet = 0` if it calls from a local address). An operator who must let
second-factor accounts use SOAP with the password alone can set
`soap.auth.allow.second.factor.accounts=true`; that skips only the second-factor
rule, never the others, and makes the password the only factor for those
accounts over SOAP.

**Lockout.** A failed SOAP password counts toward the same lockout as a failed
web login (`login_max_failed_times` within `login_max_duration`), recorded under
the account's user name at the caller's address (`request.getRemoteAddr()`, as
resolved by `XforwardHeaderFilter`). So SOAP failures can lock that account's
web login from the same address, and web failures can lock its SOAP password
use. With the default IP-based lockout (`login_lock` unset) the whole address
is locked, as for the web login. SOAP counts the attempts the web login counts:
an unknown account, a wrong password, an account the web login treats as expired
(`b_ExpireSet = 1`) and an account whose network needs a PIN count whatever was
presented. For accounts refused because of a pending reset, inactive provider,
MFA enrolment, liveness check or past expiry with `b_ExpireSet` off, SOAP checks
a decoy and counts retries in a separate SOAP refusal window. A retry cannot
lock other web users at the clinic or reveal whether the supplied password
was right.

WS-Security password requests across data services share a budget of 30
failures per minute per address (IPv6 /64). A password check reserves a slot
and releases it on success. Bearer tokens bypass this password budget.
Unknown numeric security IDs share the invalid-name bucket. With
`login_lock=true`, one address may track up to 128 names. Attempts for
additional names receive a busy refusal until a slot opens.

The packaged nginx also limits every SOAP service
per address. `LoginService` and the OAuth token legs share the `carlos_wsauth`
request zone (10 requests a second, burst 20) and the `carlos_wsauth_conn`
connection zone (12 connections). The other SOAP services share the
`carlos_wssoap` request zone (20 a second, burst 40, the same zone name and rate
as the carlos-podman WAF) and the `carlos_wssoap_conn` connection zone (24
connections, which only the Debian package sets). An integration's ordinary
calls therefore cannot use up the budget another integration at the same address
needs to obtain a token.

These budgets count per client address, because nginx applies them before CARLOS
reads the credential: it cannot tell two integrations at one address apart, or a
live token from a guess. Integrations that share an address (one interface
engine running several feeds, or agents behind one NAT address) therefore share
the data-service budget. A long `LabUploadService` batch holds connections that
the other services' calls cannot then use, and a burst from one integration can
make nginx answer another with 429. The budget stays on by default: the request
rate caps how fast one address can try passwords, and the connection limit caps
how many Tomcat workers one address can hold with slow request bodies. When
integrations share an address and nginx refuses their calls (429 in the access
log; `limiting requests` or `limiting connections` by zone `carlos_wssoap` or
`carlos_wssoap_conn` in the error log), give them separate addresses. Otherwise,
raise the limit that refuses them. `burst` (40) absorbs only short spikes;
traffic that stays above 20 requests a second needs a higher rate on the
`carlos_wssoap` zone (`rate=20r/s` in
`/etc/nginx/conf.d/carlos-emr-limits.conf`). That rate applies to every address,
so raising it also lets each address try passwords faster. `burst` and the
connection limit (`limit_conn`, 24) are on the data-service location in
`/etc/nginx/sites-available/carlos-emr`. Both files are conffiles: dpkg keeps
your edit on upgrade and asks before replacing it. Keep the connection value
well below Tomcat's 200 worker threads: the packaged nginx does not buffer
request bodies, so each held connection can occupy a worker.

## Revocation

An authenticated browser session can send:

```http
DELETE /carlos/ws/rs/soapTokens
X-Carlos-Token-Action: revoke
```

This revokes the session account's SOAP tokens and returns 204, including when
there were none. A `securityId` query parameter targets another account only
with the existing `_admin w` or `_admin.userAdmin w` permission. The manager
checks this policy before deletion. This resource keeps server registration parity, but the OAuth
policy explicitly blocks this route in every access mode; no grantable OAuth
scope opens it. It requires explicit non-form intent and rejects a
browser `Origin` values other than the trusted `soap.token.revoke.origin` setting, because the existing `/ws/*` CSRF exemption also
covers session REST. No token or secret belongs in the URL or request body.

Issue and revocation use a transaction with strict audit persistence. If storage
or audit fails, the operation raises an error; it must not return a successful
credential or revocation response. Duplicate digest rows and malformed stored
metadata are explicit storage errors, rather than arbitrary successful matches.
Expired rows contain no usable bearer secret. A qualified bounded maintenance script is described below; the deployed schedule and
installed multi-node qualification remain acceptance items in the PR ledger.

## Cutover and recovery

All nodes handling a SOAP client must be upgraded together, or traffic must
switch to an upgraded pool after every node in that pool is ready. Old nodes do
not understand these tokens. Do not mix old and new validators behind a random
load balancer. There is no deterministic-token fallback: clients must discard
previous tokens, authenticate again with their supported username/password
flow, and handle the existing authorization fault by refreshing credentials.
The published WSDLs do not change. Password authentication remains supported.

A token-only client must have a tested credential-refresh path before cutover.
Qualify its polling and failure handling before release. Keep the security
fix when recovering application/database state: restoring older authentication
data can restore old credential bindings and previously revoked rows. Revoke
SOAP tokens after a security-state restore, isolate old application nodes, and
re-authenticate clients. Rolling back to the deterministic validator restores
the vulnerability and is not a supported recovery for this change.

Set `soap.token.revoke.origin` to the browser deployment origin, for example `https://clinic.example`, without a path, user info, query or fragment. This trusted configuration is independent of request Host and forwarding headers. An invalid nonempty value fails resource setup; when unset, any request carrying Origin is refused. Non-browser session requests without Origin still require explicit revocation intent and manager authorization. Configure the public origin when terminating TLS at a proxy; no forwarded header grants trust.

## Expired-row housekeeping

The release includes `scripts/sql/purge-expired-soap-tokens.sql`, qualified on
MariaDB 11.8.8 with generated and Ontario/BC Flyway schemas. Run it on a
dedicated connection to the selected application database, with a maintenance
account allowed to SELECT and DELETE `SecurityToken`. Keep client credentials
in an operator-owned protected option file, rather than command-line secrets:

```sh
mariadb --defaults-extra-file=/etc/carlos/token-maintenance.cnf \
  --database=carlos --batch --skip-column-names \
  < scripts/sql/purge-expired-soap-tokens.sql
```

Use the script from the deployed release and verify its package/source identity.
Schedule it through the deployment's database-maintenance mechanism. Each
invocation deletes at most 500 rows and reports the actual removed count;
repeat successful full batches until the count is below 500. Bound the number
of batches in a maintenance window and monitor both exit status and remaining
backlog. A failed invocation must stop the loop and alert operations.

Only the reserved SOAP namespace is considered. The cutoff uses database epoch
seconds, independent of session time zones, and retains rows at least 24 hours
after their authoritative metadata expiry. The display `expiry` column never
authorizes deletion. Unexpired/recent rows, other token purposes and audit logs
are preserved. Synchronize database/application clocks as required for validation.

Corrupt SOAP metadata, invalid lifetime/owner values, a non-InnoDB table or an
already active caller transaction cause an explicit refusal. Deletion failures
roll back that batch; earlier successful batches remain committed. No token,
metadata or patient record is printed by the script. Investigate corrupt storage
rather than weakening validation or deleting unrelated token purposes. The
application does not install an operator's maintenance schedule automatically;
record that schedule and monitoring in the deployment qualification.
