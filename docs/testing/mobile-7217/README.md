# Reproducing the server pilot

Use an isolated, disposable clinic with synthetic records. The browser check creates one appointment through the SOAP schedule service, enrols a key, withdraws a device and **disables the entire test client**, removing every assignment for that client. Never point it at a real clinic. The test server and callback must both be on loopback. The callback listens only on 127.0.0.1 and does not log requests.

The [sanitized verification report](verification.json) identifies each build, environment, expected result and observation. Consult the PR for later package and CI results.

The release updates in #7199 and #7156 reserved migration versions 1.0.59.74–77. The mobile migration is now **1.0.59.78**. Use a new disposable database for any rerun that previously used the unpublished mobile migration at .74 or .77. Never reuse a database from that draft or repair its Flyway history.

## Set up the fixture

1. Build the release baseline and candidate with JDK 25. Use a separate empty MariaDB database with 32 KiB pages and utf8mb4_general_ci for each province. Run the common and provincial migrations. For upgrade coverage, migrate through the release baseline before applying the candidate. Validate and migrate a second time. Compare the schema with the matching contract. Do not run the fixture against the database used to calculate a fresh schema.
2. In the disposable copy only, provision the synthetic staff login `mobilepilot` on the seeded Security ID 128 and provider 999998. Give the account the required staff, scheduling, demographic and administrative rights. Configure an active membership in facility 1. Use standard CARLOS credential hashing, complete password setup and register a synthetic authenticator through the normal staff workflow. Set up a second, synthetic [SOAP integration account](../../soap-token-lifecycle.md) with its own login ID and permission to book for this provider and patient. Use the existing account policy. Keep MFA on the clinician account. Supply a private file outside the checkout with five lines in this order — the clinician password, PIN, base32 authenticator secret, numeric SOAP security ID and SOAP account password. Disable any real outbound integrations.
3. Run [fixture.sql](fixture.sql) with the MariaDB client. It checks the expected starting database and adds a second facility, two synthetic patients, 99 catalogue entries and 90 appointments. Reserve day +4 for the single SOAP booking. Start every run with a fresh copy of this database. For a different server calendar day set the SQL session variable `@clinic_today` to the Toronto date before sourcing the fixture. Do not cross midnight during a run.
4. Apply the [operator example](../../mobile-oauth.md), including the program rule and example status mapping. Set all three switches and chart-number approval to true for this fixture. Before startup on a fresh UTC host, set both disposable clinics' `CARLOS_TZ=America/Toronto` and `mobile.zone=America/Toronto` (for direct WAR tests, pass `-Duser.timezone=America/Toronto` to the JVM so `verified_clinic()` and the clinic calendar align). Use the external loopback URL for the issuer and `https://localhost:9444/callback` for the sole redirect. Start the WAR, enabling discovery through the trusted proxy. For a packaged clinic, confirm that nginx and the Tomcat connector agree on the exposed HTTPS port. Restrict any Docker-published port to loopback.
5. Provide an isolated localhost TLS certificate with a localhost subject alternative name and the corresponding private key as `test.pem` and `test.key`. Keep both out of evidence. Set `MOBILE_TEST_CA_FILE` to the CA certificate for the clinic when it differs from the receiver certificate. The concurrent HTTPS exchanges verify the chain and hostname. Playwright accepts the lab's self-signed browser certificates.

## Run

Use Python 3.11 or newer with Playwright and cryptography, plus the Chromium executable specified by the committed Playwright lock. Install the XML parser with `python3 -m pip install --require-hashes -r scripts/ci/requirements.txt`. On CPython 3.14 for x86-64 Linux, install all three together with `python3 -m pip install --require-hashes --only-binary=:all: -r scripts/ci/requirements-mobile.txt`. Install the matching Node dependencies with `npm ci` and the browser with `npx playwright install chromium`. Set `MOBILE_TEST_CHROMIUM` to the path returned by `node -p "require('playwright').chromium.executablePath()"`. Set `BASE_URL`, `MOBILE_TEST_CHROMIUM`, `MOBILE_TEST_CREDENTIALS` and `MOBILE_TEST_TLS_DIR`. The example runs in the checkout root. Use a new output directory per profile and invocation.

```sh
export CARLOS_DISPOSABLE_HOST=true
export CARLOS_SUITE_PROVINCE=ON
export BASE_URL=https://localhost:19443/carlos
out=$(mktemp -d)
python3 scripts/ci/run-installed-mobile.py --profile "$CARLOS_SUITE_PROVINCE" --output "$out/mobile-result.json"
```

Repeat for BC on a separate BC clinic. The release matrix entry is `installed-mobile`. Require a zero exit status and both JSON files from the current run. The command refuses optimized Python and mismatched profiles. A missing result, timeout or skipped run is missing evidence. Never upload browser storage, raw HTTP dumps, SQL logs, login files, callback queries, private keys or recordings.

### Tagged qualification

For the tagged workflow, use CPython 3.14 on x86-64 Linux and the hash-pinned packages in `scripts/ci/requirements-mobile.txt`. Seed two independent packaged clinics as above on the disposable qualification host. Use distinct local HTTPS endpoints and distinct installed webapp directories. Keep `CARLOS_DISPOSABLE_HOST=true`, `MOBILE_TEST_TLS_DIR` and `MOBILE_TEST_CHROMIUM` common to the sequential runs. Supply these values for each prefix, `CARLOS_MOBILE_ON_` and `CARLOS_MOBILE_BC_`.

| Suffix | Value |
| --- | --- |
| `PROPERTIES` | Absolute path to the installed override file for that clinic. Its single `billregion` must match before and after execution. |
| `PROVINCE` | Province used to migrate and seed that database, ON or BC |
| `BASE_URL` | Loopback HTTPS clinic URL, for example `https://localhost:19443/carlos` for ON and `https://localhost:19445/carlos` for BC |
| `WEBAPP` | Absolute path to that clinic’s installed, expanded CARLOS webapp |
| `CREDENTIALS` | Path to that clinic’s synthetic login fixture |
| `CA_FILE` | Path to the CA file for that clinic’s HTTPS endpoint |

The qualification runner verifies the selected installation against the WAR before and after each browser run. It rejects a mismatched province or a shared clinic. The direct single-clinic command above still uses the unprefixed variables.

For the two-facility regression, start with a separate copy of the same fixture. Grant the synthetic provider active staff membership in facility 2 as well as 1. Keep device approval limited to facility 1. Repeat the command with `--test-facility-selection`. The browser must return an exact denial with the original state and issuer after choosing facility 2. A fresh attempt with facility 1 must reach consent and pass the full suite. The option fails if the selection page never appears. Returning to the app after a mismatched login or facility goes through a local denial page so the staff forms keep their same-origin policy.

The three native release checks require `MobilePersistenceIntegrationTest`. Each uses the existing `CARLOS_TEST_MARIADB_URL` server and credentials to create and remove its own disposable `mobile_test_*` database. The test verifies MariaDB and all five InnoDB tables before checking concurrent renewal, busy rows and expiry. The ordinary Java run retains H2 coverage.

For a separate manual persistence test use an **empty, disposable** local MariaDB schema whose name matches `mobile_test_[0-9]+`. Set `MOBILE_TEST_USER` and `MOBILE_TEST_PASSWORD` privately in the process environment. The test executes the migration twice, then exercises concurrent exchange, rehydration, withdrawal, rollback and audit redelivery. It also races a pending exchange against withdrawal of one login, checks the other login still has access and then withdraws both through their shared provider. Without the URL the normal test suite uses H2 in MariaDB mode.

```sh
mvn -B -ntp test -Dtest=MobilePersistenceIntegrationTest \
  -Dmobile.test.url=jdbc:mariadb://127.0.0.1:3306/mobile_test_7217
python3 scripts/ci/release_verification.py validate-plan
python3 scripts/schema-contract.py --verify-files --verify-war target/carlos-*.war
```

## What to check

| Assertion | Required observation |
| --- | --- |
| locked-chromium | The browser version captured after launch matches the project lock. The release verifier checks the underlying state file again. |
| initiating-tab | Two signed-out tabs share a browser context and the first reaches consent for its own handle. |
| facility-mode | The regular run confirms single-facility sign-in. The separate multiple-facility run requires selection and rejects an unapproved choice. The state file records the mode and the completed denial. |
| metadata | The external discovery path returns the configured issuer, code and token endpoints and issuer response support. |
| mfa-and-consent | Staff enrolment and fresh login complete through MFA. Approval requires a prompt. An unregistered redirect fails locally. |
| single-use-code | Two independent HTTPS POSTs race on one code. Exactly one returns 200 and one returns 400. |
| exchange-and-proof | Missing proof, wrong verifier, unbound bearer, browser-only access and reused proof are rejected. The profile contains only the documented keys. |
| authorized-clinical-pages | The profile must supply nonblank staff and facility names, a future expiry, the Toronto time zone and exactly the approved features on each grant. The browser uses this verified zone for schedule dates. The French legend includes all four mapped codes, including the active row after the first hundred. The schedule returns 25 booked visits and one arrived visit with 26 distinct references, the expected ordered quarter-hour slots and no final cursor. The clinician sees the correct name, local times and statuses on the day, card and both history pages. After the empty-day check, a separate SOAP account calls `ScheduleService.addAppointment` with program 10001 and the same mobile grant sees exactly one 13:30 booking lasting 15 minutes. The test distinguishes missing facility assignments, unmapped status codes, a fresh CDS import with an empty local status, and an import reconciled by the clinic. Other facilities, providers and excluded statuses stay hidden. Outages differ from an empty day. |
| logout-and-session | Logout returns 204. Reuse returns 401 while browser administration remains available. |
| denial-and-issuer | Denial returns the exact state and issuer with access_denied. |
| scope-narrowing | Profile-only access cannot read a schedule. Removing basic access removes names and cards. Removing history access leaves the approved card only. |
| withdrawal | The last narrowed token works immediately before device withdrawal and fails immediately after. Re-enrolment and client-wide withdrawal both work. |

## Supply chain and compatibility

The [CycloneDX inventory](cyclonedx.json) covers the runtime dependency tree. The [tree diff](dependency-tree.diff) shows a single runtime addition: `com.nimbusds:nimbus-jose-jwt:10.9.1` (Apache-2.0) for ES256 JWK thumbprints and RFC 9449 DPoP proof verification. No Spring Security OAuth2 Authorization Server, Resource Server, or Jackson 3 transitive dependencies are pulled into the WAR. The Maven lock records SHA-512 values and no previous lock entry was replaced.

The API is off by default. Retain the existing Ontario OAuth 1.0a verification and run the legacy release suite. A passing mobile suite alone does not establish compatibility for other protocols or an older binary. The database requires additive forward migration. Keep the release branch exception and any unverified release checks open in the PR.
