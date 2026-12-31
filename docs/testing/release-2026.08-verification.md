# Release 2026.08 verification

The [40-workstream matrix](release-2026.08-verification.json) is the executable
version of the reviewed plan. It records the cases, existing test sources,
required checks, profiles, prerequisites and repetition counts. The
[outcome ledger](release-2026.08-known-outcomes.json) retains every current browser
expected-failure pin and records the disposition of former Node TODOs.

**Release qualification remains incomplete.** Passing the tooling workflow or
the ordinary Maven/Node commands does not certify this release. Coverage
ratchets, unchanged-client contracts, main-only migrations,
installed package operations, vendor staging and crash/load qualifications remain
required. Checks marked `external` produce `BLOCKED`; there is no manual `PASS`
switch. Their dedicated acceptance adapters or reviewed contract dispositions
must be committed before they can become passing evidence.

## Stable release decision for 2026.08.0

Keep [#7897](https://github.com/carlos-emr/carlos/issues/7897) open until the release
manager links evidence for each item below. After Tracks 1–5 merge, freeze the
candidate and record its commit, ON and BC package versions and SHA-256 digests,
the CLI version and the workflow runs. Repeat affected checks if the candidate
changes. Follow the [release process](../release-process.md#preparing-and-publishing-a-release)
for the separate promotion and tag.

- [ ] **Promotion parity (#7556 P1-93).** Run `python3 scripts/ci/check_main_changes.py`
  with full history. Check the [record](release-2026.08-main-changes.json) against
  the chart retry, CPP lock, issue refusal and fax tests.
- [ ] **Master Record (#6544).** Run `xss-poison-master-record` alone on the isolated
  installed FAKE fixture under `--strict-release`. Require PASS and verified cleanup
  on both provinces. Keep finding 118 out of the active expectations.
- [ ] **Licensing (#7449, #7556 L-2).** Review the specialist rewrite and provenance.
  The maintainer must reconcile the AGPL notices in About, License, README,
  CONTRIBUTING, COPYING.md, pom.xml and debian/copyright, preserve third-party
  notices and open the linked texts in the installed application.
- [ ] **CLI (#6998, #7521 P3-108).** Verify carlos-ctl#11 against a populated encrypted
  database before signing and publishing the CLI. Check the tag, commit, asset
  and attestation against `debian/carlos-ctl.pin`, the package dependency and
  lifecycle baseline on each participating branch. A source fallback cannot
  qualify publication. Attach a packaged OSCAR 19 import with exact medication
  comparisons (#6420, carlos-ctl#32) to #6998.
- [ ] **Lab filing (#6121).** Record the clinical decision and its evidence. If
  keeping the current filter, verify the #6122 disclosure and locale documentation.
  If changing it, rebase and review #7215, test whole-value and labelled results,
  verify the stock-only upgrade migration and include the release note.
- [ ] **Installed qualification (#5700).** Refresh the published predecessor pins
  and provenance (#5839, #4492 task 17) and run the [upgrade matrix](release-2026.08-package-lifecycle.md).
  Verify all five fresh-install workflows and the existing `caisi=on` upgrade
  (#7238) with one warning, unchanged configuration and CAISI disabled.
  Attach all seven ON and BC groups (#7275, #7276), the 80 fracture cases
  (#7277), and a disposition for `login-mfa` (#7322).
- [ ] **Rollout (#5700).** Attach the installed response-filter lifecycle (#5487)
  and imported medication rehearsal (#6408). Record the single-host decision
  (#5720). Keep EBS and SRFax explicitly **BLOCKED**.

## Comparison boundaries

| Scope | Pinned commit |
| --- | --- |
| Older workspace main | `27b660c00fa7c6f53317ed0ffeeccb0aebaf50cf` |
| Earlier tooling-plan main baseline (`baselines.currentMain`) | `e53e6cb555125a942bbb28e52097972a24c88ad1` |
| Main used in the subsequent #5830 review (beta7) | `d40d2939afd` |
| Release used in #5830 | `9004536dc83` |
| Release/main merge base | `b4c0dfc94e677514e6f64dd271358f0295270739` |
| Implementation base, including the facility chooser fix | `37a48abf47fa3f4561885e58baa3358e2aa746af` |

`release-scope-audit.py` reads complete NUL-delimited Git diffs. It retains
deleted, binary and renamed-as-delete/add paths and has a regression above the
GitHub compare API's 300-file limit. Candidate test names are labelled as
discovery aids. An explicit path binding must name real sources/tests, checks,
workstreams and a rationale. Missing path-to-test mappings are currently advisory
and tracked in CARLOS #6336.
Tagged qualification uses `--migration-integrity-only`, which records the full
missing-path inventory and `ownershipRequired: false`. Its required assertions
cover main-only migration dispositions and published migration byte integrity.
The default manual audit still requires complete path ownership, and
`--inventory-only` generates review material. Test-only packaging paths remain
in the inventory with `production: false`. [Ownership follow-up](https://github.com/carlos-emr/carlos/issues/6336)

The ownership inventory also treats scripts invoked by `debian/rules`, the
OSCAR 19 manifest generator, and the DEB build and release publication workflows
as production inputs. Their missing mappings remain in the same follow-up
inventory as runtime source changes. Adapter tests reconcile the scripts named in
`debian/rules`; adding a build script without classifying it fails that check.

Main-only migration inventory depends on the selected main and release refs.
The committed plan has no `mainOnlyMigrationDispositions`: the earlier tooling
baseline yields zero main-only migrations, while the beta7 comparison exposes
one: `database/mysql/migration/common/V1.0.59.33__audit_imported_billing_filenames.sql`.
`release-scope-audit.py` reads `baselines.currentMain` from its `--plan` JSON;
changing a local Git branch does not update that pin. To inventory another main,
use a separate plan copy with the intended baseline SHA and retain the resulting
paths and content hashes. Each discovered main-only migration requires a disposition
containing its exact `sha256` and a nonempty `reason`. Inventory is not a
disposition, a backport or a verified exclusion. Preserve published migrations
and the branch version/SCM metadata.

## Implemented regressions and gates

* Native selection now explicitly includes Rx rollback, BCAR version saves,
  consultation projections and patient merge transactions. Generated, ON Flyway
  and BC Flyway lanes require their report families and execute with the
  packaged 32 KiB InnoDB page setting.
* Rx tests use a scoped server trigger to force the intended second INSERT
  failure under non-strict MariaDB SQL modes. They verify the preceding write
  happened, rollback restored database/workspace identities, no audit survived,
  and retry succeeds.
* BCAR tests exercise 0/1/49/50/51/101 ordinary and long Unicode text fields,
  source preservation and missing/foreign source refusal. The text mapping now
  matches the shipped `TEXT` column instead of generating `VARCHAR(255)`.
* Patient merges/unmerges are transactional, lock participant rows in a stable
  order, retain a single link for duplicate inputs and persist strict audits in the same transaction.
  Native faults prove late insert/update rollback; contending connections prove
  one winner without cycles or duplicate links. The tests also exposed and fix
  reversed parent/child bindings in the unmerge DAO. A scalar locking query
  avoids locking eager relationship gaps. The DAO's default method preserves
  compatibility for extension implementations. Separate-connection assertions
  require committed merge/unmerge audit rows after return; second-audit faults
  prove that every patient link and preceding audit rolls back together.
* Document first/additional reviews derive the actor from the session. Extra
  review preserves the stored first reviewer and time. Forged hidden reviewer
  fields have active regressions.
* The webapp excludes the retired Framingham/UKPDS calculator. The source checks
  verify its absence and the menu and URL restrictions. Installed checks require
  HTTP 403 for both bookmarked pages and their shared script. These checks
  replace the four HDL input cases for the removed pages.
* The nginx configuration check requires a nonempty server selection.
  Installed HTTP throttling remains a separate check.
* Strict browser mode rejects missing structured results, required skips,
  known failures, unexpected passes, incomplete selections, cleanup failures
  and missing/changed deployment identity. Province matching handles `ON` and
  `on` consistently. Ordinary diagnostic mode retains its classifications.
  Qualification summaries retain the names of failed runner residue, deployment
  identity and navigation-fixture checks. Their diagnostic messages stay in the
  retained `browser.xml`; incomplete or duplicate selections still fail closed.
* Node and Python adapters use engine events/results rather than parsing stdout
  as evidence. They retain skips, TODOs, expected failures, unexpected successes,
  cancellation, subtest failures and both primary/cleanup errors. Node identities
  include engine numbers and parent containers so table-driven equal labels do
  not collapse distinct executions. Empty discovery never passes. Python checks
  reuse the verifier's interpreter and its pinned virtual-environment dependencies
  even when that environment is not in `PATH`.
* Prescription QR fixtures own a HAPI context with an in-memory ID generator.
  They no longer create or share the library's default counter file in the
  source checkout, and the context closes after each test.
* JUnit evidence validates filenames, owning suites, counters, actual cases,
  duplicates and first-attempt/flaky/rerun failures. It handles Surefire's real
  parenthesized lane suffixes and JUnit display-name containers. Surefire 3.5.6
  can undercount a header when nested containers share method names: only that
  exact observable collision is accepted, every case is checked, and the
  discrepancy is recorded explicitly. Unexplained counter drift still fails.
* Java discovery reconciles concrete annotated source families with reports.
  The audit found two CDS classes whose `@BeforeAll` assumptions produce zero
  tests and zero reported skips. They remain missing until their native lane
  executes. A family with only skipped cases cannot satisfy global readiness.
* JaCoCo agent data and reports are separated per lane; direct `surefire:test`
  CI invocations attach the agent. CI writes and checks each report inside the
  build container to preserve its output ownership. The diff audit reports instructions,
  branches, partially covered lines and unmapped sources, with independent
  instruction/branch gates. Proposed 90/85 floors were replaced by the required
  baseline/ratchet review.
* Real restic tests verify the shipped exclusion globs, exact restore bytes,
  retention and failure exits. Removing credential exclusions is a negative
  control that exposes canaries. A real `find -P` traversal checks the shipped
  purge predicate against nested credentials, retained ledgers and outside
  symlinks. Full installed backup/recovery qualification remains required.
  T36 follows `debian/carlos-emr.README.Debian` section 7: named staging,
  TLS and bootstrap paths are excluded; operational configuration needed for
  recovery is intentionally retained under restic encryption. Verify that the
  application account cannot read backup credentials or repository storage,
  and that recovery preserves the encryption key. A blanket assertion that
  every credential must be absent from encrypted snapshots is an invalid oracle.
  Keep its failed diagnostic attempt visible when correcting that scope.
* Chromium runs the unchanged calculator HTML/JS and exports source hashes and
  V8 execution ranges. This is explicitly an isolated fixture, separate from
  installed navigation, authorization and persistence acceptance.

## Producing evidence

Use the supported qualification tools: Java 25, Node 22, npm 10.9.9, the locked
Playwright browser, physical MariaDB 11.8.8 and the target packaging tools.
Install the hash-pinned Python parser and the system prerequisites used by the
selected checks (`xmllint`, restic, nginx/ModSecurity/CRS, and so on).

For `node-all`, set `CARLOS_CTL_SRC` to a separate checkout of the CLI release
named by `debian/carlos-ctl.pin`. The Node suite exercises
that CLI's installation and proxy contracts; omitting its source skips four
cases and cannot produce passing release evidence. Use the published tag, with
the pin's fallback commit only when that tag is unavailable, as CI does.

```sh
python3 -m venv /tmp/carlos-release-verification-venv
/tmp/carlos-release-verification-venv/bin/pip install --require-hashes -r scripts/ci/requirements.txt
python=/tmp/carlos-release-verification-venv/bin/python
"$python" scripts/ci/verify-release-evidence.py validate-plan
"$python" scripts/ci/verify-release-evidence.py list
```

Commit changes before collecting receipts. Each run gets a private UUID
directory, fresh reports, a source commit/tree identity, plan hash, runtime
versions, profile and iteration. Source/plan changes during a check invalidate
it. Raw logs and Surefire properties are private; publish only metadata that
has been reviewed for synthetic-data safety.

Build from a fresh local clone to avoid retaining removed classes/dependencies.
Set the package version that will stamp the candidate, and reuse the resulting
WAR as `CARLOS_WAR` when building the disposable validation package:

```sh
export CARLOS_RELEASE_DEB_VERSION="$(dpkg-parsechangelog -SVersion)"
"$python" scripts/ci/verify-release-evidence.py run \
  --check build --evidence /tmp/carlos-release-evidence
```

The build receipt identifies `/tmp/carlos-release-evidence/<runId>/carlos.war`.
The build does not delete earlier evidence with `mvn clean`; it uses an isolated
checkout and publishes the candidate without replacement.

```sh
"$python" scripts/ci/verify-release-evidence.py run \
  --check node-all --evidence /tmp/carlos-release-evidence
"$python" scripts/ci/verify-release-evidence.py run \
  --check java-native-flyway --evidence /tmp/carlos-release-evidence
```

The generated and Flyway schema checks require an explicitly selected disposable server URL ending
in `/`, without a database, query or embedded credentials. Credentials use the
separate native-test environment variables. Each test harness creates and drops
only its randomly named schema. Shipped Flyway schemas are not repaired by
test-only DDL.

### Native form storage

The tests of the native form store and of the chart loaders need a complete Ontario or BC schema. The
ordinary H2 run skips them. `java-native-form-store-on` and `java-native-form-store-bc` run them:

```sh
export CARLOS_TEST_MARIADB_URL=jdbc:mariadb://127.0.0.1:3306/
"$python" scripts/ci/native-form-databases.py run on /tmp/native-forms-on
"$python" scripts/ci/native-form-databases.py run bc /tmp/native-forms-bc
```

The command needs the `mariadb` client, JDK 25, Maven and a disposable MariaDB 11.8 server with 32 KB pages. It
creates a randomly named database with the packaged migrations and drops it at the end.

The routed skips of `java-all` are the only list of these classes and cases. The command reads it, runs those
classes and requires that every case passed. After adding a test, add its route there and nowhere else. The H2 gate
refuses a skipped case without a route.

### Installed native forms

The ordinary H2 run needs no form packages or additional database. The release
plan routes 55 skipped templates and methods to 110 exact invocations in
`java-native-forms`. The nine selected classes also run ten unconditional
cases, for a minimum of 120 passes. The 15 catalogue checks cover the
three bundled routes, their active release pins and Walk records with no
verified source. All 26 rehabilitation workflow cases
must pass, including both integer overflow inputs and all three invalid
decimal inputs. The installed BC-AR tests must show that conflicting imported choices
remain visible and survive unrelated edits. Set `CARLOS_FORMS_TEST_ROOT` to the absolute path of the qualified
`carlos-forms` checkout, with each package immediately beneath it.

`java-native-rourke` separately runs four checks against the licensed 2017
package. Set `CARLOS_RBR_TEST_ROOT` to the absolute path of the
`carlos-forms-rourke` checkout. Package selection uses format-1
`authoring/grants.json` installed into a generation `policy.json` (superseding
the retired format-2 qualification catalogue). Keep both package roots and the
private evidence directory separate. Neither package content nor reports belong
in CI uploads.

Use a fresh, isolated MariaDB 11.8 instance on loopback port 3306. Apply the
Ontario CARLOS Flyway migrations to an empty `cds_export_test` reference
schema. Create a separate, empty `utf8mb4` database named `rbrqa` followed
by six random lowercase hexadecimal digits. Give the identically named test
account only SELECT, INSERT and UPDATE on this new database. Set
`CARLOS_RBR_QA_DATABASE` to its name and supply `CARLOS_RBR_QA_PASSWORD`
through the private test environment. Only the Rourke lane maps these to
the JUnit fixture's `RBR_QA_*` variables. Leave those variables unset outside
the lane.

As the disposable fixture owner, select the new, empty `rbrqa…` database
and run this synthetic seed once. It copies only table definitions from
the reference schema. The trigger exercises rollback when the note batch fails.

```sql
CREATE TABLE demographic (demographic_no INT PRIMARY KEY) ENGINE=InnoDB;
INSERT INTO demographic VALUES (555005), (42);
CREATE TABLE formRourke2017 LIKE cds_export_test.formRourke2017;
CREATE TABLE formRourke2020 LIKE cds_export_test.formRourke2020;
CREATE TABLE form_boolean_value LIKE cds_export_test.form_boolean_value;
CREATE TABLE native_form_note LIKE cds_export_test.native_form_note;
INSERT INTO formRourke2017
    (ID, demographic_no, provider_no, formCreated, formEdited, c_pName, c_birthDate)
VALUES (1, 555005, '999998', '2026-12-19', '2026-12-19 08:00:00', 'DEMO, Sam', '2026-01-16');
INSERT INTO form_boolean_value (form_name, form_id, field_name, value) VALUES
    ('formRourke2017', 1, 'UnmappedRaw', 7),
    ('formRourke2017', 1, 'Archived_null', NULL),
    ('formRourke2017', 1, 'ArchivedFalse', 0),
    ('formRourke2017', 1, 'ArchivedTrue', 1),
    ('formRourke2009', 1, 'wrong_discriminator', 1);
DELIMITER $$
CREATE TRIGGER reject_note BEFORE INSERT ON native_form_note FOR EACH ROW
BEGIN
    IF NEW.note_key = 'p4_immunization' AND NEW.note_text = 'FAIL_TEST' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Synthetic note failure';
    END IF;
END$$
DELIMITER ;
```

```sh
"$python" scripts/ci/verify-release-evidence.py run \
  --check java-native-forms --evidence /tmp/carlos-release-evidence
"$python" scripts/ci/verify-release-evidence.py run \
  --check java-native-rourke --evidence /tmp/carlos-release-evidence
```

Dispose of the fixture instance and its credentials after the run. The
separate `java-cds-transfer-export` lane verifies that supplemental notes
stay with the correct patient and saved revision. Both new lanes require
fresh class identities and JaCoCo coverage.

### Installed application

Run packaged checks **inside the disposable installed package**, beside the
loopback `BASE_URL`. The verifier compares every installed application file
under `/usr/share/carlos-emr/webapp/carlos` with the candidate WAR before and
after the command, rejecting missing/changed/extra files and symlink escapes.
Use the installation harness's synthetic fixture environment and exclusive
installation ownership. Execute global/property-profile checks serially.

```sh
"$python" scripts/ci/verify-release-evidence.py run \
  --check packaged-full --profile ON --iteration 1 \
  --artifact /path/to/candidate/carlos.war --evidence /tmp/carlos-release-evidence
```

Complete iterations 1–3 for each full-suite province. The #5566 matrix requires
iterations 1–50 of `packaged-repeat-5566`, specifically `messenger-group-admin`.
Every property profile is a separate required execution. A failed attempt is
not erased by a later successful retry: duplicate execution identities are
refused, and a qualification series must retain its failure disposition.

Java cases that are inapplicable in H2 have exact container/name routes to a
required native, browser-PDF, legacy-compatibility or CLI lane. The H2 receipt
retains them as routed skips. Global verification requires the exact passing
case in that destination; a routing declaration alone supplies no coverage.
New or unmatched skips remain failures. A disabled parameterized template names
every required native invocation explicitly; each destination must pass, and
empty or duplicate destination lists are refused.

```sh
"$python" scripts/ci/verify-release-evidence.py verify \
  --artifact /path/to/candidate/carlos.war --evidence /tmp/carlos-release-evidence \
  --output /tmp/carlos-release-readiness.json
```

Missing, blocked, cancelled, stale, duplicated, skipped or failed required
evidence yields a nonzero exit. The source, plan, candidate, installed-byte
binding, underlying results, case discovery, profiles and repetition counts
must agree. A metadata-only dry inventory is never release acceptance.

## Review and remaining qualification

The scope inventory and coverage baselines deliberately expose open work.
The older-main Java audit measured 27,832 of 33,760 changed executable lines
covered (82.4%), 158,875/201,110 instructions and 17,196/24,947 branches in the
H2 lane. Native coverage is retained separately. Eight unmapped paths are
package metadata or JRXML resources; their appropriate compilation/render
coverage and exclusions require review. Percentages do not replace named
security, transaction and unchanged-client assertions.

Required `external` contracts are listed in the matrix with their precise
reason, including installed restarts/ciphertext, client compatibility, EBS
vendor/CXF-cache acceptance, CDS large/crash qualification, .deb install/upgrade,
backup recovery, image overwrite policy, interruption recovery and load/privacy
budgets. Dispositions for any main-only migrations
discovered against the qualification refs remain required; the plan currently
contains no migration dispositions. The installed expected-failure pins the
outcome ledger lists
under `browserExpectedFailures` are not passing workflows; each needs a fresh
retake and disposition. Its `retiredBrowserExpectations` are pins whose source
fix has landed; each still needs a fresh installed PASS.

The workflow named **Release Verification Tooling** validates the adapters and
matrix. The existing Java/native, Node, WAF and Debian workflows exercise their
respective layers. Its green status certifies the tooling checks only. The
final release verdict is the `verify` command above, with every required result.

## Workstream index

The full case/acceptance text and required checks are in the JSON matrix.

| ID | Area |
| --- | --- |
| T01 | Comparison and traceability |
| T02 | Strict outcome accounting |
| T03 | Executable coverage and discovery |
| T04 | Native MariaDB lane completeness |
| T05 | Prescription batch atomicity and ambiguous saves |
| T06 | BCAR 2020 version saves |
| T07 | Encryption key durability and startup |
| T08 | REST XML, JSON and content negotiation |
| T09 | Schedule editing compatibility and concurrency |
| T10 | Bulk schedule names and consultation projections |
| T11 | Consultation hidden attachment preservation |
| T12 | Queue IDs and linked writes |
| T13 | E-Chart save barriers, session and logout races |
| T14 | Lab provenance, timestamps and clinical visibility |
| T15 | Inbound fax backoff and resource lifecycle |
| T16 | BC typed DAO and transaction parity |
| T17 | CSV and XLSX export contracts |
| T18 | PDF engines, fonts and print/fax layouts |
| T19 | EBS transport and WS-Security qualification |
| T20 | CDS XML and provider replacement |
| T21 | Dependency removals and shared utility compatibility |
| T22 | Response reset, filter ordering and failure privacy |
| T23 | Authorization, CSRF, patient and identity boundaries |
| T24 | Document/image lifecycle and concurrency |
| T25 | Imports, migrations and main-only omissions |
| T26 | Debian installation, reinstall and dependency locks |
| T27 | Forms, eForms and secondary-operation truthfulness |
| T28 | Clinical rules, preventions and measurement UI |
| T29 | Messaging, email and report/account privacy |
| T30 | Profile, locale, dialogs and browser matrix |
| T31 | Harness interruption and fixture cleanup |
| T32 | Known findings and truthful completion |
| T33 | Observability, load and lifecycle budgets |
| T34 | Older-main feature regression sweep |
| T35 | Clinical WAF policy |
| T36 | Backup, restore and purge |
| T37 | Authentication and token contracts |
| T38 | Cache publication and invalidation |
| T39 | Patient merge and refusal contracts |
| T40 | Production JSP and executed JavaScript |

The required `fixture-ci-browser` check compares every browser fixture command
in `script-regressions.yml` with a source-hashed contract. It requires
qualified Python/Node/npm, checkout-local locked Playwright, `CARLOS_FIXTURE_CHROMIUM`
pointing to the locked executable, and `PLAYWRIGHT_BROWSERS_PATH` pointing to its
installed cache. The cache must also contain the default headless executable
used by `job-types-datatable-browser-check.js`.

Run it through `verify-release-evidence.py run --check fixture-ci-browser` with the
same `--evidence` root as the other checks. Each run creates a fresh UUID directory
under that root, outside the checkout or under `target/`. Both the configured
Chromium executable and Playwright's selected default headless executable are
hashed before the run and checked for changes afterward.
The observer verifies that each browser uses the locked Chromium version
and disconnects after the check. The [fixture contract](release-2026.08-ci-browser-fixtures.json)
defines 30 fixtures whose `minimumAssertions` sum to 11,636. Recompute these totals from the contract
when updating the workflow. The navigation, facility-disable, job-save,
classic inbox, document-split keyboard and native-form fixtures require
6, 4, 16, 27, 9 and 416 exact Node engine cases, respectively, with no skips,
TODOs or cancellations. The observer delegates original
assertions and browser calls, preserving arguments, results and failures. Missing
commands, changed fixture sources, zero-assertion success and incomplete browser
cleanup fail. These isolated source fixtures complement installed-page acceptance.

### Installed backup core

`installed-backup-core` is required independently on ON and BC. Run it as root
inside the exclusive disposable installed package, with the exact candidate WAR,
`--profile ON` or `--profile BC` matching the installed billing region,
`BASE_URL` set to its loopback URL, `CARLOS_DISPOSABLE_HOST=true` and `EXCLUSIVE=1`.
The installed backup script and effective service units must match the checkout;
service drop-ins fail. Use a fresh local repository and an empty installer-created
restore database. Existing backup history is refused before fixture creation.
Keep the evidence directory private and outside the source checkout.

The adapter starts the shipped backup and verification services, independently
compares all cells and DDL in eleven clinical tables, the migration ledger and a
Unicode/binary/high-precision canary, restores document bytes and metadata,
checks eighteen named exclusions and two allowed import controls, and restores
operational configuration and its encryption key. Encryption and access refusals
have positive controls. A controlled repository disappearance must produce the
specific refusal in fresh journal records, leave snapshot history and freshness
markers unchanged, and recover the original directory inode. Cleanup waits for
owned workers, checks fixture ownership and restores prior timer states. An
unexpected replacement repository is retained for reconciliation.

Private recovery archives include encrypted repository bytes and credential/key
escrow; publish only receipt hashes. The separate `backup-retention-purge` check
still requires retention, interruption and terminal purge qualification. This core
does not claim those phases or complete issue 5700 by itself.

### BC route compatibility decisions (PR #6097)

The application and the local eForm corpus at `b4fe05452d459ba1a64325cdcb792ad5e7778c28` were rechecked for the four exact candidates in #5325, #5327 and #5328. The corpus scan covered 10,944 tracked files, 929 distinct ZIP contents and their extracted documents, with no matching candidate reference and no skipped entries. Duplicate archive contents were scanned once. This is static evidence; installed custom forms, bookmarks and production request counts remain unknown.

| Candidate | Disposition and supported behavior |
| --- | --- |
| `billing/CA/BC/associateCodesAction` | Retain and repair as the association editor's POST writer. It shares the live writer's code validation, preserves typed `svcAssoc` clients and their no-diagnosis no-op, and uses the protected editor for validation refusal. `saveAssocAction` remains available. |
| `billing/CA/BC/privateBilling/ViewStatement` | Retain the gated URL. An internal dispatch with an assembled `bills` model keeps its protected view. A standalone bookmark redirects to the supported Billing Status private-invoice list, preserving the provider filter. |
| `billing/CA/BC/privateBilling/PrintPreview` | Retain the gated URL and prepared-model dispatch. A standalone request, which cannot supply the view's required `patientBills` attribute, returns to the supported private-invoice list for invoice selection. It does not activate the unmapped legacy servlet. |
| `billing/CA/BC/support/BillingCodes` | Retain the all-code picker, linked from the association editor. Missing or invalid opener form/field identifiers return 400 before its lookup. The existing search picker remains available. |

All four routes remain behind the BC province guard and their existing billing privileges. Shared views, DAOs, association helpers and persisted records are retained. No generic `.do`/`.jsp` aliases or public JSP paths are introduced.

Legacy BC Teleplan group generation requires both the existing reporting read privilege
(`_report`, `_admin.reporting` or `_admin`) and `_billing w`. Generation publishes files
and marks claims as billed; report-only operators can continue viewing activities but
need an administrator to grant billing write access before generating a batch.
