# Deb Install Validation Runbook

See [modern chart cutover and rollback](../modern-chart-cutover.md) before upgrading
or rolling back a deployment with historical chart data.

This runbook builds the CARLOS Debian packages from source, installs them into a
disposable Ubuntu 26.04 VM with the demo dataset, and drives the full
`scripts/*-playwright-checks.js` suite against the packaged deployment — through
the real front door (nginx + ModSecurity/CRS on `:443`), not the devcontainer's
bare Tomcat.

The 2026-10-15 focused validation for issue #4699, including blocking-WAF
positive/negative controls and pending encounter-issue preservation, is recorded
in [PR #4701 validation](pr4701-validation.md).

The 2026-11-03 focused validation for issue #5166 restored the three email
browser workflows on `develop`: all three passed against source-built snapshot27
packages installed on Ubuntu 26.04 through the packaged front door, with no
fixture residue. See [PR #5598 validation](pr5598-validation.md) for the original
selector failure, current compose contracts, package inputs and test configuration.
The facility-chooser asset fix for #4621 (PR #5615) was validated from `62b8e13`.
Both WARs and the full `2026.09.0~snapshot27` debs were built inside Ubuntu 26.04
with OpenJDK 25.0.4.1 and installed fresh into an Ubuntu 26.04 systemd container
with the Ontario demo dataset. DrugRef used the pinned `0d240f0` revision;
`carlos-ctl` 1.3.0 came from its published release with its SHA-256 verified.
The packaged Chromium revision 1685886 was fetched from the canonical
`storage.googleapis.com` bucket using `CHROMIUM_BASE_URL`, with both pinned
checksums verified. `carlos-ctl check` passed, and the first-login reset completed.
Through `https://127.0.0.1/carlos` with `EXPECT_FRONT_DOOR=true`,
`login-facility-chooser` passed all 18 steps without its expected-failure pin or
asset-error suppression. `facility-selection`, `login` and
`anonymous-access-refused` also passed; `--residue-audit` found no residue.
Restoring the pre-fix `LoginFilter` on the same install made the chooser check
fail on its stylesheet/script MIME errors, again with no residue. Restoring the
fixed filter made all 18 chooser steps pass again and left the service checks clean. The focused
login, facility-selection and forced-reset Java suites passed 217 tests; before
the fix, the filter suite failed exactly its two chooser-asset cases.

Issue #5627 ([PR #5631](https://github.com/carlos-emr/carlos/pull/5631)) was validated
on 2026-11-03 in an Ubuntu 26.04 systemd container with Ontario demonstration data.
CARLOS was compiled and tested with the distribution's JDK 25, and pinned DrugRef
source was built against `debian/drugref-dependencies-lock.json`. The complete
`2026.09.0~snapshot27` debs were built with `dpkg-buildpackage -us -uc -b`, including
Chromium revision 1685886 and chromedriver, both checked against their committed
SHA-256 values. The documented allowed
`CHROMIUM_BASE_URL=https://storage.googleapis.com/chromium-browser-snapshots/Linux_x64`
was used through the session proxy. The pinned `carlos-ctl` 1.3.0 tag was built
with its release changelog stamp in an isolated worktree. The complete packages
were reinstalled before the final run; `carlos-ctl check` passed before and after.

Through nginx/ModSecurity HTTPS with shipped Chromium 154.0.8025.0, all four
`rx-save-failure-retry` new/mixed × Save Only/Save And Print modes pass. Each owned
second-INSERT fault is observed, the complete clinical snapshot is unchanged,
entered cards survive, retry writes exactly one prescription, and the reopened
profile and prescription agree with storage. Save And Print waits for its native
preview to settle before deliberately reloading, retaining strict browser-error
checks. The lost-response controls preserve committed rows without a second
prescription and still report the existing finding 334 warning defect; its two
expected-failure pins remain. After the runbook's dictionary initialization, the
final six-mode run reports **4 passes, 0 failures, 0 skips and 2 known failures**,
no residue and no application restart (`NRestarts` 0 → 0). Finding 333 is fixed
and its four expected-failure pins are removed.

After merging the current release branch, the Ubuntu build passed 2,445 Rx
tests; the review-specific run passed 139
focused cases, including audit-after-commit ordering and real-H2 partial-date
rollback/retry. The H2 check observes a first-card partial-date row before a real
second-drug INSERT fails, verifies that all three tables roll back, and checks
exactly one partial-date row after retry. Both Save And Print modes also pass
again after bounding the best-effort network-settling wait, with no residue or
service restart. Pinned DrugRef passed 74
tests. Locked Node regressions passed 7,082 tests with one existing TODO; the
updated manifest/Rx harness checks passed 71 tests. The CDS crosswalk check and
its 25 Python tests pass with the reviewed reader bytes preserved. Source lints
and `lintian --fail-on error` on the complete debs pass.

Issue #5572 (Browse Notes document Delete), [PR #5586](https://github.com/carlos-emr/carlos/pull/5586),
was validated on 2026-11-03 in an Ubuntu 26.04 systemd container with Ontario demo data.
CARLOS and the pinned DrugRef source were built with Maven inside Ubuntu 26.04;
`dpkg-buildpackage -us -uc -b` built the complete `2026.09.0~snapshot27` packages,
including the checksum-verified pinned Chromium renderer. They were installed with
`carlos-ctl` 1.3.0; `carlos-ctl check` passed. The default Chromium download host was
unavailable in this environment, so `CHROMIUM_BASE_URL` used the configured allowed
`https://storage.googleapis.com/chromium-browser-snapshots/Linux_x64` endpoint,
with the committed revision and SHA-256 checks unchanged.

The original release JSP, substituted into that install, fails
`dialog-confirmations-document` at its exact cancellation step with zero dialogs
and no SQL residue. Restoring the byte-identical packaged fixed JSP passes that
check, `note-browser-documents` and `note-browser-controls`: 3/3 checks, 41 steps,
no skips and no SQL residue, through `:443` with `EXPECT_FRONT_DOOR=true` and
Chromium 154.0.8025.0. Cancel preserves the form and both document rows without a
request; OK deletes only the selected document, and refile/undelete still work.
A focused Polish-browser probe also passed: the confirmation displays `Czy na pewno chcesz usunąć`
with the selected description, and Cancel preserves the document; the final deployment
health check passed. The focused Java regression run passed 219 tests. Locked Node regressions passed
6,983 tests (zero failures, one existing TODO); the final chart-context and JSP
inline-script checks passed 28 and 13 tests respectively.

The 2026-11-10 focused validation for issue #6009 (Key Pair Creation stored a client key
before finding the CARLOS key missing) ran on source-built snapshot27 packages installed
fresh on Ubuntu 26.04 through the packaged front door. `admin-keygen-create-key-retry`
passed on the fixed package and failed with the pre-fix `createKey.jsp` swapped in. A fresh
install has no CARLOS key pair, so it starts in the state the issue describes. See
[PR #6112 validation](pr6112-validation.md) for the before/after screenshots and the
unrelated smoke-tier failures on that install.

It is the procedure that first surfaced the WAF false positives on note-saving
and eForm saves, the add-patient validation regression, the nullable-column
500s on the consultation surfaces, and the empty Consultations inbox on the demo
dataset (the seeded `_site_access_privacy` grant was applied without multisite mode;
`consultation-nullable-fields-playwright-checks.js` now asserts the list has rows). Last validated end-to-end 2026-08-31 with
**41/41 scripts passing** on 2026.09.0~snapshot18. That is the historical
full-suite baseline: the count and the date are that run's, not this release's.
The two checks added since, `echart-print-playwright-checks.js` and
`clinical-freetext-playwright-checks.js`, were run on 2026-09-12 against a
2026.09.0~snapshot22 package built from the #3623 branch (DrugRef and the eForm
renderer skipped) and installed into an Ubuntu 26.04 container: both **PASS**
through the packaged front door, with `EXPECT_FRONT_DOOR=true`. On 2026-09-16, PR #2545 validation ran against an installed snapshot22 package
in an Ubuntu 26.04 VM through nginx/WAF: 76 distinct browser scripts passed
across the broad run and targeted retests, including the isolated login phase.
The first eChart print attempt exposed an initialization race in the harness;
waiting for chart lock initialization to complete fixed it, and two reruns
passed all 15 PDF cases. The external eForm corpus was unavailable; the stored
"Signature trick" template and one unbilled-report link were absent from the
dataset, and the DrugRef database rebuild was deliberately disabled.
Logs also exposed an outstanding DrugRef dependency defect: XML-RPC serialization
of `java.sql.Date` throws from `Date.toInstant()`, so inactive-drug dates can be
silently omitted despite a passing drug-search check. These results are not an
all-clear for that separate dependency.

`messenger-group-admin-playwright-checks.js` (issue #3964) was added on
2026-09-26 and run against a 2026.09.0~snapshot24 package built from the
`release/2026.08` fix branch and installed into an Ubuntu 26.04 container
(`carlos-ctl check` clean, `EXPECT_FRONT_DOOR=true`): **PASS**, alongside
`messenger`, `messenger-inbox-actions`, `surface-audit:messenger-surface` and
`admin-index-links` (`ADMIN_LINKS_ONLY=messenger`). The same check **FAILS**
against the unfixed release head and against each half of the fix swapped back
in isolation (old page: Add Contact enabled before a pick; old action: a
duplicate add answered 200 instead of 409).
`eform-rtl-signature-stamp-playwright-checks.js` (alpha-tester report: Rich
Text Letters signed without the provider's signature after a package upgrade)
was added on 2026-09-28 and run on the **upgrade path** the tester used: the
published 2026.08.0-alpha13 debs installed into an Ubuntu 26.04 container with
the demo dataset (its Rich Text Letter has no `user_ohip_no` input), then
upgraded to a 2026.09.0~snapshot25 package built from the fix branch.
`common/V1.0.41` applied on the upgrade and added the three identity inputs
exactly once; `deb-upgrade-verify.sh` 44/44 and `carlos-ctl check` clean. The
new check **PASS**es 9/9 through `:443` (fixture b), alongside
`eform-rtl-print-pdf` (21/21 with fixture c) and the four
`eform-rtl-attachment-*` checks. With the inputs stripped back out of the
stored form (the tester's pre-fix state) it **FAILS** its input assertions;
against the pre-fix `editControl2.js` it **FAILS** on the false "could not be
filled in automatically: stamp_name" banner every Stamp click raised. A fresh
install of the same packages with demo data also passes 9/9 (V1.0.41 is a
no-op on the empty schema; the demo load adds the inputs once).
`eform-subject-preservation-playwright-checks.js` (issue #4027) was added on
2026-09-30 and run against 2026.09.0~snapshot26 packages built from the
`release/2026.08` fix branch (DrugRef from its pinned ref, carlos-ctl 1.1.1
from its tag) and installed into an Ubuntu 26.04 container with the demo
dataset (`carlos-ctl check` clean, `EXPECT_FRONT_DOOR=true`): **PASS**
through `:443`, alongside the other eForm and Rich Text Letter checks. The
exception was `eform-rtl-attachment-pdf`, 49/51. Its two `[lab]` panel
assertions still expect `Lab #<digits>`, while the Attached Files panel now
shows source-qualified labels (`Lab #HL7:<id>`). They fail identically with
the pre-fix assets restored, so that failure is independent of this change.
The new check seeds its own template with no subject control, so it needs no
fixture. It **FAILS** with the pre-fix subject source restored on both render
pages (the admin preview shows the catalog description as the subject) and
with only the new-form page reverted (a new form is pre-filled with that
description).

The referral-form checks for issues #5272-#5278 were added on 2026-10-29:
`consultation-followup-date`, `consultation-appointment-instructions`,
`consultation-multisite-site`, `consultation-letterhead-title`,
`consultation-status-transitions`, `consultation-referral-journey`,
`consultation-fax-account` and the manual `consultation-fax-account-transport`. They were run
against 2026.09.0~snapshot27 packages built with `dpkg-buildpackage` inside an Ubuntu 26.04
container, first from `release/2026.08` at `e2517398` and then from the fix branch (DrugRef from
its pinned ref, carlos-ctl 1.2.1 from its release), installed with
`scripts/deb-docker-validation.sh up` and the Ontario demo dataset (`carlos-ctl check` clean,
`EXPECT_FRONT_DOOR=true`, `:443`). The egress proxy reset reused connections, so apt ran with
`Pipeline-Depth "0"` from the image passed as `BASE_IMAGE`, and Maven Central answered 429 often
enough that the build was retried until its cache was complete. Results:

- On the unfixed packages `consultation-followup-date` FAILS at clearing the date (the old date stays,
  finding 324), `consultation-referral-journey` at the refused completion (an unreadable follow-up date
  was posted empty and the referral completed, finding 325), `consultation-fax-account` at Submit And Fax
  (the cover page selected another sender, finding 327) and, with `multisites=on`,
  `consultation-multisite-site` at the new referral's default site (finding 326). An ad-hoc probe on the
  same install stored `2026-02-30` as 2026-03-02 and moved a referral saved at SB to the first site on a
  notes-only Update. `consultation-appointment-instructions`, `consultation-letterhead-title` and
  `consultation-status-transitions` pass there.
- On the fixed packages all seven core checks **PASS** (`consultation-multisite-site` 7/7 with
  `multisites=on`, SKIP with it off), and `consultation-fax-account-transport` **PASS**es 2/2 with the
  middleware allowlist set: the stub relay received exactly sender A's call with the job's PDF byte for
  byte, and B's refused send stayed in ERROR without a call as A.
- Consultation responses have no clinician page in this release (finding 328): the journey check
  receives the specialist's reply as a chart document attached to the referral and says so in a NOTE.
- Regression pass on the fixed packages with `--residue-audit`: every other consultation check (and
  `surface-audit:consultations-surface`), `document-viewer-fax`, `eform-toolbar-fax-recipient`,
  `fax-configure` and `admin-lookup-lists`, 56 passed. `admin-lookup-lists` failed at its GET-mutator step,
  as its manifest note says it does on `release/2026.08`, and `echart-navbar-modules` failed on its
  catalogued "Forms" link; that check fails the same way with the unfixed `carlos-emr` package
  reinstalled, so neither failure comes from this change. The audit's `property` and `quickListUser`
  rows came from other checks: the new checks run alone under `--residue-audit` report no residue.
- After review, `consultation-multisite-site` gained its seventh step (a referral saved at a site the
  login is not linked to keeps that site) and `consultation-fax-account-transport` reads the scheduler
  state Configure Fax reports instead of pausing for it. Both were rerun on the fixed packages with
  `--residue-audit`: 7/7 and 2/2, no residue.

`allergy-injected-form-csrf-playwright-checks.js` (issues #3355 and #3488) was
added on 2026-10-08. It was run against 2026.09.0~snapshot26 packages built from the
`release/2026.08` fix branch (DrugRef from its pinned ref, carlos-ctl 1.1.1 from its tag)
and installed fresh into an Ubuntu 26.04 container with the demo dataset
(`carlos-ctl check` clean, `EXPECT_FRONT_DOOR=true`). Result: **PASS** 11/11 steps through
`:443`, three runs in a row. One step uses a fr-CA browser. A probe with es-ES, pl-PL, pt-BR and
en-CA browsers showed each one rendering the dialogue alerts from its own `oscarResources` bundle. `allergy-add-penicillin`, `allergy-custom-lifecycle`,
`allergy-rx-alert`, `csrf-runtime-forms` and `csrf-xhr-token` also passed. In
`double-submit-chart-adds` all five Add Allergy modes passed; its prevention slow-resubmit
mode recorded two preventions, which this change does not touch. Against the unfixed release
head, the new check passed the #3355 reproduction itself (steps 1-3) and then **FAILED**:
the CSRF-refused dialogue request was never announced. On that head a refused save also
replaced the patient's allergy page with `CARLOS Error: 403` and lost the typed reaction,
and `double-submit-chart-adds` recorded the allergy twice on a slow-response re-click.
The save is now an in-page `fetch()`, and the page is already at `/rx/showAllergy` when it
saves. So a check that saves an allergy has to wait for the list to reload, not for that
URL; `allergy-add-penicillin` shows how.

`eform-admin-crud-playwright-checks.js` fixture cleanup (issue #4408) was run on
2026-10-08 against 2026.09.0~snapshot26 packages built from the `release/2026.08`
fix branch (carlos-ctl 1.1.2 built from the pinned commit, because its release
asset was not downloadable) and installed into an Ubuntu 26.04 container with the demo
dataset (`carlos-ctl check` clean, `EXPECT_FRONT_DOOR=true`, `:443`). With
`MYSQL_PASSWORD` set: a passing run **PASS**es and leaves no `Playwright Admin CRUD`
row; a real SIGTERM sent after the form was created exits 143 and removes it; a run
forced to fail after creation keeps the form for diagnosis. A configured cleanup that cannot complete (DB user denied) now makes the run **FAIL**
with exit 1 rather than print PASS over leaked rows, and a Chromium launch failure leaves no
SQL option file in `/tmp`. Without `MYSQL_PASSWORD`
the check still **PASS**es, prints a note, and leaves the restored form. The three
other library forms were untouched in every case.
`form-catalog-smoke-letterhead-restore` (issue #4592, finding 233) lost its expected-failure pin on
2026-10-14. It was run against 2026.09.0~snapshot26 packages built from the `release/2026.08` fix branch
(DrugRef from its pinned ref, carlos-ctl 1.1.2 from its tag, Maven artifact downloads limited with
`-Dmaven.artifact.threads=2` because Maven Central answered 429 to the default parallelism) and installed
fresh into an Ubuntu 26.04 container with the demo dataset (`carlos-ctl check` clean, `:443`). Result:
**PASS**, 7 of 7 Letterhead steps, and the full `form-catalog-smoke` entry still passes. With the pre-fix
`formConsultant.jsp` swapped into the installed webapp the check **FAILS** at "Letterhead: the redisplayed and
the reopened form show every saved value again". A Comments value that itself begins with a line break is
pinned statically by `scripts/letterhead-comments-textarea.test.js`, not by this browser check.
`form-catalog-smoke-adfv2-window` (issue #4598, finding 240) lost its expected-failure pin on
2026-10-15. The same change added `form-adfv2-save-exit-playwright-checks.js`. Both were run against
2026.09.0~snapshot26 packages built from the `release/2026.08` fix branch in an Ubuntu 26.04 container
(DrugRef from its pinned ref, carlos-ctl 1.1.2 from its tag). Two DrugRef test-scope jars that Maven's
transport kept failing to fetch through the egress proxy were seeded into the build's local repository.
The packages were installed fresh with `scripts/deb-docker-validation.sh up` and the demo dataset
(`carlos-ctl check` clean, `:443`). Results:

- Both checks **PASS**. Save redisplays the saved record in the window it was pressed in. Save and
  Exit is confirmed once, answered by `close.jsp` in the form's own window, and that window closes
  with no other window opened.
- With the pre-fix `formadfv2.jsp` installed (its compiled class deleted, then `carlos-ctl restart`),
  both checks **FAIL** at those steps: the record was redisplayed, or the closing page answered, in
  another window.
- The rest of the form catalogue family matched its manifest: `form-catalog-smoke` and
  `-letterhead-restore` pass, the seven pinned entries are known failures, and `--residue-audit`
  reported no residue.

`close.jsp` closes its window while the CSRFGuard script injected into it is still loading. The new
check therefore excuses that one aborted `/csrfguard` script load, proven by `navigatedAway()`, as
`legacy-lab-display` does.
`clinical-forms-save-reopen` failed on this install at "Mental Health Form 14: Print Pdf answers a PDF
carrying the saved prose", on two runs. Its other failing pairs are pinned by its own variants. That
form is not touched here and no finding records the print failure yet. (Fixed in #5161: see the next
paragraph.)
The Mental Health form fixes of #5161 (issues #4595, #4596, #4597, #4600 and #4683, findings 236, 238,
239 and 242) were validated on 2026-10-22. The 2026.09.0~snapshot26 packages were built inside an Ubuntu
26.04 container from the `release/2026.08` fix branch at 57c87cb777: DrugRef came from its pinned ref, and
carlos-ctl from the pin's fallback commit `325482a`, stamped 1.2.0 because that tag is not published yet.
They were installed fresh with `scripts/deb-docker-validation.sh up` into an Ubuntu 26.04 systemd container
with the demo dataset (`carlos-ctl check` clean, `:443`). That host reached the network only through an
egress proxy that resets reused connections. So apt ran with `Acquire::https::Pipeline-Depth "0"` (set in
the image passed as `BASE_IMAGE`) and Maven with `-Daether.connector.http.reuseConnections=false`.
Results:

- `clinical-forms-save-reopen` and its `-form14-42`, `-mental-health-script`,
  `-mental-health-chart-reload`, `-mental-health-reopen` and `-mental-health-print` variants **PASS**, with
  no expected failure left. So do `form-catalog-smoke` and `form-catalog-smoke-rourke2006-reopen`.
- The Mental Health chain carries a Referred By of `Dr "Sam" O'Neil & <Co>` through the three Saves, the
  reopen and the three prints.
- The Form 14 Print Pdf failure recorded above is fixed in the same PR. The physician's name started at
  x=415 and ran off the page, so the PDF lost its end. The new opt-in `fit` print-config column sets such a
  value small enough to stay on its blank.
- `--residue-audit` reports 63 `measurementType` and 44 `validations` rows added on the first run after a
  fresh install. The Vascular Tracker's setup (`FrmSetupForm2Action`, through
  `EctFindMeasurementTypeUtil.checkMeasurmentTypes`) adds its dictionary the first time it opens. A
  second run reports no residue.
- Negative control: the pre-fix pages, servlet and print config were put back into the installed webapp,
  with `touch` so Jasper recompiled them. The five variants and `-rourke2006-reopen` then **FAIL** at
  their steps, and the default entry fails at "Mental Health Form 14: each real date is validated". The
  Mental Health chain stops at "The redisplayed form does not show the saved c_referredBy". Only
  `-mental-health-script` (finding 237, fixed earlier) still passes.
- Rows saved before the fix reopen on the right page through `formmentalhealth` and `formrourke2006`
  (an ad-hoc check, not committed). That covers `c_lastVisited` stored as `referral/`, `assessment/`,
  `outcome/`, `p1/`, `p2/` and `p3/`, and an unknown `../x`, which opens the first page.
- The installer's "NOT ready to use" notice came from nginx's stock site on this IPv6-less container
  (`[::]:80`), as section 2 describes. No `.install-incomplete` marker remained.
- A later refactor of the `fit` branch moved it into the existing print-branch chain, with no output
  change. Its `FrmPDFServlet` class was swapped into the same install, and `clinical-forms-save-reopen`
  and `-form14-42` were run again: both **PASS**.
`chart-entry-appointment-ownership-playwright-checks.js` (issue #4676) was added on 2026-10-22. It was run
against 2026.09.0~snapshot26 packages built inside an Ubuntu 26.04 container from the `release/2026.08` fix
branch: DrugRef from its pinned ref, and carlos-ctl from the pin's fallback commit `325482a`, stamped 1.2.0
because that tag is not published yet. They were installed fresh with `scripts/deb-docker-validation.sh up`
and the Ontario demo dataset (`carlos-ctl check` clean, `:443`). Behind the same connection-resetting egress
proxy, the image's apt trusted the proxy's full CA bundle (`BUILD_CA_BUNDLE=/root/.ccr/ca-bundle.crt`; the
proxy CA alone failed verification) and Maven ran with short request timeouts. Results:

- The new check **PASS**es 4/4 steps and leaves no fixture rows. With the pre-fix
  `EctIncomingEncounter2Action` and `EctSessionBean` classes swapped into the installed webapp, it **FAIL**s
  at "entries naming a visit that is not their patient's are refused": every hostile entry answered 302.
- `echart`, `echart-navbar-modules`, `echart-new-patient-notes`, `echart-note-sign-bill`, `echart-print`,
  `echart-lock-lifecycle`, `echart-forms-latest-item`, `echart-note-verify-appointment-status`,
  `chart-session-state-two-window-isolation`, `pmm-attach-note-two-window-isolation`,
  `gap-provider-messenger-write-to-encounter`, `page-health-master-record`, `anonymous-access-refused`,
  `mutator-get-rejection-live` and `waf-clinical-text-corpus-incoming-encounter-reason` **PASS**.
- `echart-two-patient-isolation` fails at "Vascular Tracker setup and Update in A's window" (native Tab from
  MedR comments did not focus MedA comments) and `echart-note-lifecycle` at "reopened, the signed note is
  read-only"; both fail at the same steps with the pre-fix classes, so neither is this change's.
  `session-state-two-window-isolation` failed once at its year-end statement step and once at its compose
  attachment step, and passed on the next run with the fix and once with the pre-fix classes.
`rx-unique-medication-list-playwright-checks.js` (issue #4420) was added on 2026-10-08 and
run against 2026.09.0~snapshot26 packages built from the `release/2026.08` fix branch
(DrugRef from its pinned ref; carlos-ctl built from the pin's fallback commit because the
`1.1.2` tag was not yet published) and installed fresh into an Ubuntu 26.04 systemd container
with the demo dataset (`carlos-ctl check` clean, `EXPECT_FRONT_DOOR=true`,
`CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true` per section 4). It **PASS**es 4/4 steps through
`:443`, and `export-content-chart-print-sections` passes 9/9, alongside
`echart-navbar-modules`, `echart-print`, `drug-search`, `rx-med-history`,
`double-submit-consultation` and nine other `rx-*` checks. With the pre-fix
`RxPrescriptionData` and `PrescriptionManagerImpl` swapped into the installed webapp, the new
check **FAILS** on the E-Chart panel (a renewal and two overlapping copies each listed twice)
and the chart-print check **FAILS** on the date-only renewal. With only the pre-fix
`PrescriptionManagerImpl` swapped in, the panel and consultation steps pass and the REST
summary step **FAILS**, so each half of the fix is guarded.

`billing-on-ra-payment-date-playwright-checks.js` (issue #4430) was added on 2026-10-08. It
was run against 2026.09.0~snapshot26 packages built from the `release/2026.08` fix branch and
installed fresh into an Ubuntu 26.04 container with the demo dataset (`carlos-ctl check` clean,
`EXPECT_FRONT_DOOR=true`). The WARs were compiled on the host with the `debian/rules` Maven flags
and packaged in an Ubuntu 26.04 container through `CARLOS_WAR`/`DRUGREF_WAR` (DrugRef from its
pinned revision). carlos-ctl 1.1.2 was not yet published, so it was built from the pin's
fallback commit, with a `1.1.2` changelog stanza stamped in the throwaway worktree.
Result: **PASS**, all three steps through `:443`. `billing-on-premium-payment-date`,
`billing-on-ra-import`, `billing-on-payment-status` and `billing-on-ohip-simulation-report`
also passed. With the pre-fix `RaDetailDaoImpl.class` (exclusive `paymentDate < ?2`) swapped
into the installed webapp, the new check **FAILS**: the RA paid on June 30 is missing from the
report. `gap-billing-ra-premium-settle35` failed at its third step, as its manifest entry says it
does on 2026.08. Note for later checks: `billing-on-premium-payment-date` leaves one `raheader`
row behind. Its `<marker>-inactive` filename is 31 characters, `raheader.filename` is
`varchar(30)`, and its cleanup matches the untruncated name.

`allergy-stale-amend-refused-playwright-checks.js` and
`prevention-submit-once-playwright-checks.js` (issue #4410) were added on 2026-10-08. They were
run against 2026.09.0~snapshot26 packages built from the `release/2026.08` fix branch (DrugRef
from its pinned ref; carlos-ctl built from the `debian/carlos-ctl.pin` fallback commit and
stamped 1.1.2 locally, because the 1.1.2 tag the `Depends` floor names was not yet published).
The packages were installed fresh into an Ubuntu 26.04 container with the demo dataset
(`carlos-ctl check` clean, `EXPECT_FRONT_DOOR=true`). Both new checks **PASS** through `:443`,
and so do `concurrency-allergy-amend` and `double-submit-chart-adds`, the two #4410
reproductions:

- A stale amendment is answered 409, keeps the typed entries and shows the alert. Two
  amendments raced at the same moment answered 302 and 409.
- Every prevention mode stores one row. The slow-response re-click sends two POSTs and the
  submission token stores one.
- Every measurement mode now sends one POST. Before the fix, a dblclick sent two, and on the
  first run that stored two readings.

`allergy-injected-form-csrf`, `allergy-add-penicillin`, `allergy-custom-lifecycle`,
`allergy-rx-alert`, `prevention-add-data`, `prevention-lifecycle`, `prevention-brand-picker`,
`echart-prevention-row-links`, `measurement-group-entry` and `csrf-runtime-forms` also pass.
`audit-log-chart-modules` and `audit-log-vitals` still fail, and only on their #4172 items:
prevention and vitals writes leave no audit row, and allergy/prescription rows carry clinical
text or a `Drug` dump. Issue #4410 leaves those to #4172. Precompiled JSPs are not shipped, so
a JSP hot-swapped into an installed webapp keeps serving the class Tomcat already compiled.
Validate JSP changes from a rebuilt package, or delete that class and restart.

The current release-base validation for PR #3995 is recorded in
[PR #3995 prevention validation](pr3995-validation.md). The following is the
earlier port-validation record.

`echart-prevention-row-links-playwright-checks.js` (issue #3975) was run on
2026-09-26 against a 2026.09.0~snapshot24 package built from the
`release/2026.08` port branch (DrugRef built from the pinned revision, pinned
Chromium fetched) and installed into an Ubuntu 26.04 container with the demo
dataset: **PASS** through `:443`, together with `prevention-lifecycle`,
`prevention-add-data`, `prevention-brand-picker`, `echart-navbar-modules`,
`echart-note-editor` and `echart-playwright`. Run with the pre-#3975
`close.jsp` swapped back into the installed webapp, the new check **FAILS**
("Closing the prevention form reloaded the eChart"), so it guards the fix.

That run is also the cautionary tale for this document. A tester found six
defects on the build that produced it — an eForm editor save 403, an eForm
download failure, a false "0 error" banner on a successful delete, a DataTables
warning, a drug search 502, and a document upload 500 — and the suite was green
through all six, because no script drove those surfaces the way an operator
does. Two scripts were added for the surfaces nothing covered
(`drug-search-playwright-checks.js`, `document-upload-playwright-checks.js`) and
`eform-admin-crud-playwright-checks.js` was extended to save from inside the
Administration panel rather than only from the standalone editor page. When
adding a check here, reach the page by clicking the links an operator clicks:
the eForm editor 403 existed **only** on the panel path, and navigating straight
to the JSP exercised the one shape that already worked.

The same lesson has a second half: **what a check types matters as much as where
it clicks.** A later tester hit a 403 saving eChart CPP items that the green
`echart-playwright-checks.js` could not have caught, because the text the script
typed was clean and the text in the tester's chart was not — a pasted link whose
query string contained `&cmd` scored CRS 932110 on the encounter note body, and
that body rides on the CPP save's issue-refresh POST and the draft autosave as
well as on the note save itself. A WAF check that submits only inoffensive prose
measures nothing. Position matters too: CRS 931100 (RFI via an IP-address URL)
is anchored on the start of the argument, so it fired only once the seeded text
*began* with the pasted PACS link — a probe that buried the link mid-sentence
reported the argument clean.

The note route was not special. A per-argument survey of every clinician
free-text field the application posts (consultation requests, ticklers,
prescriptions and allergies, preventions, document and lab comments, HRM,
messenger and patient email, appointment reasons and notes, master-record
notes and alerts, billing comments, fax cover comments, program notes) found
all 67 of them answering 403 on the same three shapes, and a consultation
request save and a tickler add reproduced it in the browser. Exclusions
1100-1142 close them per argument (73 arguments across 43 rules once the
per-route table and the provider template body are counted; the regression
test pins the table). `tickler-crud-playwright-checks.js` now
types that scoring text too. Fields whose parameter names are generated per
row (measurement `comments-<n>`, manual lab `test_<n>.labnotes`, contact
`contact_<n>.note`, waiting-list `waitingListBean[<n>].note`) cannot be literal
`ctl` targets and libmodsecurity 3.0.14 rejects a regex target in a `ctl`
action, but it accepts one in a config-time `SecRuleUpdateTargetByTag`, so
those four are anchored patterns in `RESPONSE-999-EXCLUSION-RULES-AFTER-CRS.conf`.
The trade-off, spelled out in that file, is that a config-time update is not
route-scoped: an argument of exactly that shape is exempt on any route, while a
near-miss name (`xcomments-1`, `comments-1x`) still scores. Measured after
deploying them: every per-row field reaches the application on all six shapes,
the structured neighbours on the same rows (`test_<n>.lab_test_name`,
`contact_<n>.contactId`, `waitingListBean[<n>].demographicNo`) and the
un-indexed names (`comments`, `labnotes`, `note`) still block on the same
shapes, and a measurement saved from the browser with such a comment lands in
the `measurements` table intact.

Everything the survey, the per-row patterns and the form list exempt keeps the
CRS **XSS** family inspected: those rules did not fire on any measured prose
shape at paranoia level 1, and legacy views still render some stored values
raw, so only the six families that misread prose (SQLi, RCE, PHP injection,
protocol, LFI, RFI) are removed. Exclusion 1010 on the note route keeps its
original seven, and the raw sinks a review found behind exempted arguments
(note history, the legacy tickler list, prescription record and reason
comments, the demographic alert and notes boxes) now go through the null-safe
encoder, pinned by `ProseSinkEncodingRegressionTest`.

The encounter forms under `/form/*` are covered by a **generated** file,
`REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf` (ids 1200-1399), written by
`scripts/waf/generate-form-prose-exclusions.py` from the form JSPs: one rule per
save route and, on the shared `/form/formname` route, per `form_class`, listing
that form's `<textarea>` cells and the single-line inputs whose names mark them
as narrative boxes (46 rules, 1,236 cells at the time of writing). The `other`
classifier is token-bounded, so mother identity/measurement fields retain inspection. The
`form_class`-keyed rules run in phase 2, where the POST body is available.
`FormProseWafExclusionRegressionTest` re-derives the same table from the JSPs
and fails when the committed file is stale, so after editing a form run the
generator and commit its output. Measured on the packaged install: config test
85 ms and a normal reload with the file loaded (1,027 rules); Discharge
Summary, Mental Health Form 1, Rourke 2020, BCAR 2020 and Vascular Tracker
cells reach the application on all shapes; a Rourke cell posted under another
form's `form_class`, the same cell with no `form_class`, the same cell on GET,
and the structured fields on every form (`formId`, `demographic_no`,
`form_class`) still block; Mental Health Form 1 and Rourke 2020 saved from the
browser through `:443` with such prose are stored intact.

Two groups of form cells are **deliberate residuals**: they still answer 403
on scored prose, the generator reports each by name as skipped, and both are
security decisions rather than gaps. The policy this deployment holds to is
one route, one argument: an exemption is a `ctl` action chained on the route
(and, on the shared form route, the `form_class`), naming one literal
argument. A config-time `SecRuleUpdateTargetByTag` would accept an anchored
regex for names a `ctl` target cannot carry, but it is not route-scoped and so
exempts that name on **every** route; measured here, and rejected.

- The Vascular Tracker's `value(...)` cells. libmodsecurity 3.0.14 rejects
  `ARGS:value(subjective)` in a `ctl` action quoted, unquoted and
  backslash-escaped (`Expecting an action` at `nginx -t` each time), so there
  is no per-route spelling. A global pattern was tried and withdrawn on the
  policy above. Nothing is lost today: the form cannot submit on this line at
  all (next paragraph), and when it is restored its cells should be given
  names the per-route file can target.
- The growth-chart and chart-checklist per-row cells (`comment_<n>`,
  `descOther<n>`). A global `^comment_[0-9]+$` was also tried and withdrawn:
  `rx/prescribe.jsp` posts the prescription comment as `comment_<rand>`, so
  the pattern would unscore that field and hand a forged POST to any endpoint
  a rule-free generic name. The clean fix is a per-form rename to fixed
  repeated names the 901 file can target by literal `ARGS`, which the save
  action (keyed by row index) must follow — a form migration.

The Rh-injection page under the form directory posts elsewhere
(`/prevention/AddPrevention`, `reason` and `reasonOtherText`) and is covered by
rule 1117; the lab requisition print view posts nothing; the generator reports
both by name rather than as skipped.

The Vascular Tracker form itself cannot be exercised from the browser on
this line, for reasons that have nothing to do with the firewall and are NOT
fixed here. Its Struts 2
migration was never finished: the chart shortcut is stored as the Struts 1
route (`../form/SetupForm.do?formName=VTForm&demographic_no=`), which the
route resolver returns null for (`CARLOS Error: 400`); the setup and submit
actions' configured-form check rejects that same stored row as not their
route (400); the submit action reads its `value(...)` cells from a map that
Struts 2 never fills (`value(x)` is not an accepted parameter name) and
returns raw paths as result names that nothing maps; and the setup action
sets the page's request attributes and then redirects, so the page renders
`null` in every label it reads from them. Each was reproduced on the
packaged install by fixing the one before it. Restoring the form is a form
migration with its own browser verification, not a WAF exclusion, and it
was deliberately not bundled into this change. The one piece kept is the
JAXB binding of `<validationRule>` in `EctMeasurementTypesBean`: a raw
`Vector` gave JAXB no element type, so every definition with a validation
rule unmarshalled to DOM elements and the first cast to `EctValidationsBean`
threw, and the measurement-type import shares that path
(`EctFormPropUnmarshalUnitTest`). Two form-page 500s
found while proving this are fixed alongside it:
the chart's form shortcut now always carries `formId` (0 when the patient has no
record of that form yet, which every form page parses unconditionally), and
Discharge Summary no longer requires a program id in the session. Verified in
the browser: Mental Health Form 14 opens from the shortcut for a patient with
no record, and Discharge Summary opens and saves such prose as a new record.
The form save (`FrmForm2Action`) and the setup check
(`EctFindMeasurementTypeUtil.checkMeasurmentTypes`) also now validate against
the definition file they read rather than `EctFormProp.getMeasurementTypes()`,
a static list refilled by every unmarshal in the JVM, so one provider opening
a form can no longer change the rules another provider's save is checked
against. One nested form page is reported by the generator but exempted
nowhere: `form/pharmaForms/formBPMH.jsp` posts to `/formBPMH`, not a `/form/`
route, so it is outside the generator's scope; and it posts no prose today,
because no page links to it, its fetch path dereferences a handler only the
save path constructs (HTTP 500 measured on the packaged install), and its
prose widgets are `<form:textarea>` tags with no such taglib declared, so
they render as inert text. Repairing it is a form migration of its own, and
its cells then need an exclusion on `/formBPMH`.

Two more defects surfaced while driving the note route and are fixed here,
both verified in the browser through `:443`. Leaving a note with unsaved text
for another note (save-on-switch) rendered an empty view: `ajaxsave()` never
set the `noteTxt` attribute `noteIssueList.jsp` reads, and for a brand-new
note the fragment then threw on `$("nc" + origId)`, because the page renders
the initial note's container as `nc<offset><idx>` (`nc00` for `n0`) while
`newNote()` builds `nc0N`. The action now hands the saved text to the view and
the fragment promotes the container by walking up from the note div it just
renamed. Reopening a saved note for editing (`editNote()`) now HTML-escapes
the decoded text before splicing it into the textarea markup, so a note
holding `</textarea><img onerror=...>` decodes back into the editor as text
rather than closing the element (`CaseManagementCppSaveRegressionTest`). And
the waiting-list page (`waitinglist/DisplayWaitingList.jsp`) now names its row
fields `waitingListBean[<i>].demographicNo/note/onListSince` with their
current values: the plain names left from the Struts 1 `indexed="true"` tags
made `setParameters()` build `waitingListBean[undefined].*` selectors, so
every row update fell through to a reposition and the edit was lost. Verified
on the packaged install: a note holding `& < > 2+2` and a new date persist as
a new `waitingList` row with the old one marked history
(`WLMutation2ActionsUnitTest` pins the page's field names against the action's
selector contract). The action also refuses `update=Y` without a usable
`waitingListId` (missing, non-numeric or non-positive) with a 400: the
legacy null check around the mutation never fired, because the parsed id
defaulted to an empty string, so the reposition and update ran against `""`.
Likewise a row edit whose selectors are present but whose patient number or
date is blank answers 400 instead of falling through to a reposition the
clinician did not ask for. A
quick way to re-survey after a policy change is to POST each field
through `:443` unauthenticated with a value that begins with
`http://10.0.0.5/pacs/study?id=1&cmd=view`: the WAF decides before the
application does, so nginx's own 403 page means blocked and any application
answer (302 to login, its CSRF 403) means the request got through. Scripts driving a free-text clinical field through the front
door should carry text the rule set actually scores (see
`CLINICAL_TEXT_THE_WAF_SCORES` in `scripts/echart-playwright-checks.js`) and
should be confirmed to fail against the previous exclusion file, not merely to
pass against the new one.

The October 2026 coverage expansion (78 new checks) was validated against a
2026.09.0~snapshot26 package built from `release/2026.08` at `93054a6242`, installed into
an Ubuntu 26.04 systemd container with the demo dataset (`carlos-ctl check` clean, every run
through `:443` with `EXPECT_FRONT_DOOR=true`). Its environment notes (a Maven Central mirror
for a rate-limited egress, `login_lock=true`, the extra directory exports) and per-check
results are in
[release-2026.08-workflow-coverage-expansion.md](release-2026.08-workflow-coverage-expansion.md).

`reference-data-cache-playwright-checks.js` (issue #5304) was added on 2026-10-29. That change
moved the appointment-status, measurement-type and lookup-list caches onto copy-on-read. The check
was run against 2026.09.0~snapshot27 packages built in an Ubuntu 26.04 container from the
`release/2026.08` fix branch (prebuilt WAR through `CARLOS_WAR`, DrugRef from its pinned ref,
carlos-ctl 1.2.1 from its tag). Two DrugRef dependencies that Maven could not fetch through the
egress proxy were seeded into `debian/build/m2` before a `dpkg-buildpackage -nc` rebuild. The
packages were installed fresh with `scripts/deb-docker-validation.sh up` and the demo dataset
(`carlos-ctl check` clean, `:443`). Results:

- The check **PASS**es 6/6. A status label, colour and Disable/Enable saved in the status editor,
  and a reasonCode item added and removed through Manage Lookup Lists, each reach the
  add-appointment form on its next load. Repeated loads agree with each other and with the
  database.
- Two mutations of the new copy factories, swapped into the installed webapp, make it **FAIL**.
  A lookup-list copy that drops its items fails at the first step (the form offers no reason
  codes). A status copy that drops its colour fails at the status-editor step.
- `appointment-status-editing`, `schedule-admin-settings`, `measurement-type-group-admin` (with
  `MEASUREMENT_CSS_UPLOAD_DIR` set to the server's styles directory), `measurement-group-entry`,
  `measurement-history`, `measurement-validation`, `cdm-measurement-report`, `flowsheet-admin`,
  `demographic-edit-update`, `consultation-appointment-time` and the smoke tier also pass.
  `tickler-crud` passed on a re-run after one aborted list request.
- `admin-lookup-lists` still fails only at its pinned last step (GET reaches the mutator), and
  `gap-provider-schedule-reason-privacy` only at the tooltip disclosure (finding L329). The
  residue audit was clean. The server-log audit's one unexplained signature is Tomcat's own
  record of the `flowsheet-admin` missing-flowsheet NPE it already lists as known.

## Scope

This validation answers one question:

Does a clinician-facing workflow that passes in the devcontainer still work on a
clean packaged install — schema migrated by Flyway, WAF in blocking mode,
self-signed TLS, services running as their unprivileged accounts?

Testing `http://127.0.0.1:18080/carlos` (Tomcat directly) **bypasses the WAF
and answers a different question**. Every check below goes through `:443`.

## Focused WAF regressions

For issues #4571–#4575, run `python3 scripts/waf/check-clinical-policy.py
--evidence-dir /tmp/waf-evidence` from the checkout (the evidence directory must
be absent or empty). This requires Python 3.10+, Node, nginx, its ModSecurity
module, and CRS; Ubuntu 26.04 supplies them as `python3 nodejs nginx
libnginx-mod-http-modsecurity modsecurity-crs`. The `WAF Policy` workflow runs
the same command and retains the report, policy snapshots, request receipts and
correlated audit logs. It uses ephemeral loopback listeners and a fixture
upstream, preserving the shipped policy's blocking, scores and response MIME
inspection. It checks clinical prose and negative boundaries, including encoded
path traversal, malformed numeric field names, XSS/SQLi and outbound leaks.

Application validation remains the `front-door` tier's
`waf-clinical-text-corpus` check. It now runs all 24 rows without expected-failure
pins for findings 209–213. With the normal suite environment loaded, use
`npm run test:waf-clinical-text-corpus-playwright`; dedicated aliases also exist
for individual rows, including `rx-comment-save` and
`incoming-encounter-reason`. The latter follows both chart redirects and checks
the patient and exact reason at each hop. Rx comment, name and sig rows use the
real page's Save Only and verify stored values. Both JSON response rows require
a complete answer. Keep `EXPECT_FRONT_DOOR=true` and a readable `WAF_AUDIT_LOG`;
these browser checks also need the documented application, DrugRef and fixture
prerequisites. A policy-harness pass does not substitute for these application
checks.

## Host prerequisites

- LXD with a VM-capable storage pool and a NAT bridge (the VM needs outbound
  network for `apt`).
- ~20 GB free disk (16 GiB VM root + the three `.deb` files) and enough RAM to
  give the VM 8 GiB. Do not run heavy Maven builds while VMs are up on a
  memory-constrained host — the build below is done **before** the VM exists.
- Build dependencies satisfied on the host: `dpkg-checkbuilddeps` must be clean
  (OpenJDK 25, Maven, debhelper, tomcat11 packages).

## 1. Build the packages

For a promotion, start from the **promotion candidate** (whose Maven version
and SCM tag are already the release tag), not the correction branch's
`-SNAPSHOT` version. Use an isolated worktree and apply the same release-version
stamping as `.github/workflows/deb-packages.yml` before building:

```bash
git fetch origin
# Set PROMOTION_REF for each promotion. After the candidate branch is deleted,
# use the retained release tag or exact validated commit.
promotion_ref=${PROMOTION_REF:?Set PROMOTION_REF to the reviewed promotion ref or retained release tag/commit}
git worktree add --detach ../carlos-package-validation "$promotion_ref"
cd ../carlos-package-validation
release_tag=2026.08.0-alpha12
deb_version="$(printf '%s' "$release_tag" | sed 's/-/~/g')"
printf 'carlos-emr (%s) resolute; urgency=medium\n\n  * Validation package of release %s.\n\n -- CARLOS Release CI <releases@carlos-emr.invalid>  %s\n' \
  "$deb_version" "$release_tag" "$(date -R)" > debian/changelog
test "$(dpkg-parsechangelog -SVersion)" = "$deb_version"
```

This replaces the snapshot changelog in the **isolated packaging worktree
only**; do not commit that generated stamp. The tracked changelog can start at
`2026.09.0~snapshot21`, which is newer than alpha12, so retaining it below the
release stanza would violate Debian version ordering. Git retains the history.
An unstamped development build is valid for development, but is not an alpha12
release artifact and cannot satisfy the exact About-page assertion below.

Then, from that packaging worktree:

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
export MAVEN_OPTS="-Xmx3g"
env -u DRUGREF_WAR -u DRUGREF_SRC -u DRUGREF_REF dpkg-buildpackage -us -uc -b
```

This compiles the CARLOS WAR, fetches and builds DrugRef at the ref pinned in
`debian/drugref.pin`, and downloads the Chromium revision pinned in
`debian/chromium.pin`. The three `.deb` files land in the parent directory.

For iterative rebuilds, optionally reuse Chromium downloaded by this build
while `debian/chromium.pin` is unchanged. Refresh that cache whenever the pin
changes. Keep DrugRef on the default pinned-source build for promotion
validation:

```bash
mkdir -p ../build-cache
cp -a debian/build/chromium     ../build-cache/chromium
# later rebuilds:
CHROMIUM_DIST=$PWD/../build-cache/chromium \
env -u DRUGREF_WAR -u DRUGREF_SRC -u DRUGREF_REF dpkg-buildpackage -us -uc -b
```

The local `DRUGREF_WAR` and `DRUGREF_SRC` overrides in
[`debian/rules`](../../debian/rules) bypass the pinned-source fetch. A prebuilt
WAR's filename or package version does not establish that it contains the
revision in `debian/drugref.pin`; an old unversioned cache can silently omit
DrugRef fixes even when the CARLOS build is current. Do not use an unverified
DrugRef WAR as evidence for a promotion. The commands above clear those
overrides, including `DRUGREF_REF`, so DrugRef is built from the repository pin.

## 2. Create the test VM

> **Without LXD (Docker, systemd as PID 1).** The packages need systemd, and
> the systemd in Ubuntu 26.04 no longer boots on a cgroup-v1 host. On such a
> host run a `--privileged` container whose entrypoint unmounts
> `/sys/fs/cgroup`, mounts `cgroup2` there and then execs `/sbin/init`. Remove
> the image's `/usr/sbin/policy-rc.d` **before** `apt-get install`, or the
> maintainer scripts cannot start MariaDB and nginx and the install stops
> half-provisioned (recover with `carlos-ctl finish-install` and
> `dpkg-reconfigure carlos-emr-drugref`). On a host without IPv6, nginx's stock
> `default` site (`listen [::]:80`) fails `nginx -t` until the package replaces
> it; the CARLOS site itself emits `[::]` listeners only when IPv6 exists.
>
> **`scripts/deb-docker-validation.sh` does all of the Docker variant.** It
> builds the systemd image, boots it (binding the host's unified cgroup2
> hierarchy on a hybrid cgroup host), installs the three `.deb` files with the
> section 3 preseed, refuses to continue unless `carlos-ctl check` reports
> "All checks passed" and no `.install-incomplete` marker remains, stages the
> section 4 fixtures, performs the section 6 first-login reset, writes
> `/root/suite-env.sh`, initializes shared E-Chart measurement definitions and creates the Vascular Tracker measurement dictionary
> (`scripts/vascular-dictionary-initialize.js`; the VT checks refuse to start
> without it so these one-off creations stay out of a run's residue window). Then it runs the suite and the server-log audit inside
> the container, where the MariaDB socket is:
>
> ```bash
> export CARLOS_DISPOSABLE_HOST=true DEBS_DIR=/path/to/debs CARLOS_PROVINCE=on
> # Optional, behind an egress proxy that only tunnels HTTPS:
> #   BUILD_PROXY=http://127.0.0.1:3128 BUILD_CA_BUNDLE=/path/ca.pem APT_FORCE_HTTPS=true
> scripts/deb-docker-validation.sh up
> scripts/deb-docker-validation.sh suite --tier smoke      # strict qualification; --skip/--dry-run refused
> scripts/deb-docker-validation.sh audit                   # scripts/deb-server-log-audit.sh
> scripts/deb-docker-validation.sh down
> ```
>
> `suite` always adds `--strict-release --residue-audit`. Missing prerequisites,
> SKIP, known-fail and unexpected-pass results fail qualification; `--skip` and
> `--dry-run` are refused. It runs through the installed-error fault adapter,
> which performs two extra restarts and a temporary `web.xml` change, then
> restores the descriptor. The wrapper compares `NRestarts` before/after except
> for managed profiles, whose configuration changes require restarts. Use only
> the disposable installation. For a diagnostic run with ordinary skip handling,
> enter it with `scripts/deb-docker-validation.sh shell`, source
> `/root/suite-env.sh`, and invoke `node scripts/run-playwright-suite.js` directly.
> Diagnostic results do not qualify a release.
>
> It uses host networking (the front door must be on `:443`), so validate one
> province at a time. Logs, the install transcript and JUnit reports land in
> `LOG_DIR` (default `target/deb-docker-validation`, which git ignores).

```bash
lxc launch ubuntu:26.04 carlos-test --vm \
    -c limits.cpu=2 -c limits.memory=8GiB -d root,size=16GiB
lxc exec carlos-test -- cloud-init status --wait

# Mount the repo read-only: the checks read fixtures and src/** paths,
# and script edits on the host are live in the VM with no re-push.
lxc config device add carlos-test carlosrepo disk \
    source=$PWD path=/root/carlos readonly=true
```

## 3. Install the packages (non-interactive)

Preseed debconf so the install runs unattended. Release validation deliberately
keeps `reset-seed-admin=true`, the package's secure default: it proves that a
fresh install replaces the source-published seed password/PIN, creates the
root-only handoff file, and enforces the first-login password reset. The suite
consumes that credential once in section 6 and then uses the reset password.

The preseed below answers the province question with `on`. To validate the
`other` alias instead, substitute `carlos-emr/province select other` and assert
after the install that the env file records the answer while the rendered
properties still name the Ontario billing region. The two files are written by
different code and do not share a format, so match each as it is actually
written:

```bash
# set_env_key writes env values quoted and unspaced
lxc exec carlos-test -- grep '^CARLOS_PROVINCE=' /etc/carlos-emr/carlos-emr.env
# expect CARLOS_PROVINCE="other"
# prop_set rewrites properties with spaces around the '='
lxc exec carlos-test -- grep -E '^billregion[[:space:]]*=' /etc/carlos-emr/carlos.properties
# expect billregion = ON
```

`other` applies the Ontario migrations, so every other step in this runbook is
unchanged.

```bash
cat > /tmp/carlos-preseed.txt <<'EOF'
carlos-emr carlos-emr/server-name string localhost
carlos-emr carlos-emr/bind-ip string 0.0.0.0
carlos-emr carlos-emr/province select on
carlos-emr carlos-emr/tls-mode select selfsigned
carlos-emr carlos-emr/acme-email string
carlos-emr carlos-emr/java-heap string 2g
carlos-emr carlos-emr/reset-seed-admin boolean true
carlos-emr carlos-emr/install-demo-data boolean true
EOF
lxc file push /tmp/carlos-preseed.txt carlos-test/root/
# From 2026.08.0-alpha14 carlos-emr is _amd64 (it carries the eForm renderer);
# earlier builds were carlos-emr_*_all.deb + carlos-emr-eform-renderer_*_amd64.deb.
# alpha14 through alpha17 also shipped an empty carlos-emr-eform-renderer_*_all.deb
# transitional package, which is no longer built. carlos-ctl is the release
# debian/carlos-ctl.pin names (debian/fetch-carlos-ctl.sh fetches it).
lxc file push ../carlos-emr_*_amd64.deb ../carlos-emr-drugref_*_all.deb \
              ../carlos-ctl_*_all.deb carlos-test/root/

lxc exec carlos-test -- bash -c '
  export DEBIAN_FRONTEND=noninteractive
  apt-get update -y
  debconf-set-selections /root/carlos-preseed.txt
  apt-get install -y --no-remove /root/carlos-emr_*_amd64.deb \
                     /root/carlos-emr-drugref_*_all.deb \
                     /root/carlos-ctl_*_all.deb'
```

Then verify the deployment before anything else:

```bash
lxc exec carlos-test -- carlos-ctl check
```

Every line must be `OK` (services, loopback-only Tomcat/MariaDB, WAF blocking a
probe SQLi with 403, live DrugRef lookup, renderer service, Flyway history).
Do not continue on a failing check — every later step assumes this baseline.

## 4. Demo dataset and test fixtures

`install-demo-data=true` in the preseed above makes the installer load the
package's own demonstration dataset (`carlos-ctl demo-data`): the additive
per-province patient snapshot, the referral-specialist and provider-link
seeds, the name sanitization, the Rich Text Letter chain including the
attachment-route fix, and the synthetic Administration fixtures
(`admin_test_data.sql`: the `Local Test -` rows behind the data-backed
Administration screens; the devcontainer-only `locktest` login is not
shipped). Being additive (`INSERT IGNORE` only), it never touches
the Flyway-seeded rows, so the V1.0.17 digital-signatures default survives.
(The devcontainer counterpart is `.devcontainer/db/scripts/populate_db.sh`;
if the two ever disagree about the RTL chain, that script and
`carlos_ctl/dbops.py` in carlos-emr/carlos-ctl are the authorities.)

`carlos-ctl demo-data` also copies the demo document FILES (the PDFs the
dump's document rows reference, plus the fictitious HRM report that
`demo-hrm-report.sql` points one demographic-1 `HRMDocument` row at) into
`/var/lib/carlos-emr/CarlosDocument/carlos/document/` as `carlos:carlos 0640`.
Confirm they arrived before running the attachment checks; without them every
attachment render fails "could not be converted into a PDF" and the attach
popups list no HRM documents:

```bash
lxc exec carlos-test -- ls -la /var/lib/carlos-emr/CarlosDocument/carlos/document/
# expect six *_LabReport.pdf and demo-hrm-diagnostic-imaging.xml
```

Three fixtures the dataset alone does not provide remain. Do not clear
`forcePasswordReset` in SQL: section 6 exercises the package's real first-login
handoff before the suite runs.

```bash
# a) (Demo document files: seeded by carlos-ctl demo-data, see above. On a
#    store provisioned by an older package, push them by hand:)
#    for f in .devcontainer/db/db_data/documents/*.pdf .devcontainer/db/db_data/hrm/*.xml; do
#      lxc file push "$f" carlos-test/var/lib/carlos-emr/CarlosDocument/carlos/document/
#    done
#    then chown carlos:carlos and chmod 0640 the pushed files.

# b) Provider stamp for the consultation-signature checks and
#    eform-rtl-signature-stamp-playwright-checks.js: any small PNG,
#    named consult_sig_<providerNo>.png in the eForm image directory.
#    (Any PNG will do, e.g.: convert -size 240x80 xc:white consult_sig_999998.png,
#    or reuse a repo image such as release/4422-84v9-1.png renamed.)
lxc file push consult_sig_999998.png \
  carlos-test/var/lib/carlos-emr/CarlosDocument/carlos/eform/images/
lxc exec carlos-test -- bash -c \
  'chown carlos:carlos /var/lib/carlos-emr/CarlosDocument/carlos/eform/images/consult_sig_999998.png
   chmod 0640          /var/lib/carlos-emr/CarlosDocument/carlos/eform/images/consult_sig_999998.png'

# c) OPTIONAL. eform-rtl-print-pdf-playwright-checks.js proves a clinic .rtl
#    template loads into the editor unsandboxed using clinic_letter.rtl, which the
#    application seeds into the eForm image directory on every install, so it needs
#    no fixture. Stage a clinic-UPLOADED template only to cover that case too, and
#    then export RTL_TEMPLATE_NAME=MissedAppointment.rtl (section 6). With the
#    variable set and the file absent the check tests the seeded template instead
#    and ends SKIP (exit 2) naming this fixture.
#    The repo ships one.
lxc file push release/Document/carlos/eform/images/MissedAppointment.rtl \
  carlos-test/var/lib/carlos-emr/CarlosDocument/carlos/eform/images/
lxc exec carlos-test -- bash -c \
  'chown carlos:carlos /var/lib/carlos-emr/CarlosDocument/carlos/eform/images/MissedAppointment.rtl
   chmod 0640          /var/lib/carlos-emr/CarlosDocument/carlos/eform/images/MissedAppointment.rtl'

# d) OPTIONAL. The three LOCAL_SEED_OBEC_REPORT appointments that
#    patient-list-by-appointment-export-playwright-checks.js asserts on. With the
#    section 6 MYSQL_* variables the check inserts and removes them itself; insert
#    them by hand only for a run without database access, and then export
#    PATIENT_LIST_FIXTURE_PROFILE=local-seed-obec-report-v1 so the check uses
#    these rows read-only (see that script's header). Do not do both: the
#    self-seeding run SKIPs when it finds rows already in its date window.
lxc exec carlos-test -- mariadb -u root carlos -e "
INSERT INTO appointment (provider_no, appointment_date, start_time, end_time,
    name, demographic_no, notes, reason, location, resources, type, style,
    billing, status, createdatetime, creator)
VALUES
 ('9','2026-08-07','09:00:00','09:15:00','LOCAL_SEED_OBEC_REPORT_1',714,'','','','',NULL,'','','t',NOW(),'carlosdoc'),
 ('999998','2026-08-08','10:00:00','10:15:00','LOCAL_SEED_OBEC_REPORT_2',71,'','','','',NULL,'','','t',NOW(),'carlosdoc'),
 ('999998','2026-08-10','11:00:00','11:15:00','LOCAL_SEED_OBEC_REPORT_3',81,'','','','',NULL,'','','t',NOW(),'carlosdoc');"
```

`episode-lifecycle-playwright-checks.js` needs both Episode module gates, `_episode`
and `_newCasemgmt.episode`. The seeded `doctor` role holds `o` on both. The check
uses `grantEpisodeModule` to grant the test login's provider number access for the
run and restores or removes each provider row during cleanup. No manual role-wide
grant is needed; see `scripts/lib/episode-module-access.js`.

`cds-export-lab-documents-playwright-checks.js` (#3946) needs one more
fixture, and it deliberately does **not** relax the package's
`demographic.export.encryptedOnly=true` default: it gives the install a PGP
recipient instead. A fresh install has no PGP (`PGP_BIN` names a nonexistent
`/usr/bin/pgpgpg`), so without this the export page warns, the action refuses
every export, and the check SKIPs naming this fixture. `PGPEncrypt` runs
`PGP_BIN PGP_CMD FILE PGP_KEY` with only `PGP_ENV` in the environment and
expects `FILE.pgp` (the PGP 2 convention); the wrapper below maps that onto
GnuPG. The key is a throwaway validation key, never an operator's.

```bash
lxc exec carlos-test -- bash -c '
  set -e
  apt-get install -y gnupg libxml2-utils
  G=/var/lib/carlos-emr/export-gnupg
  install -d -o carlos -g carlos -m 0700 "$G"
  runuser -u carlos -- gpg --homedir "$G" --batch --passphrase "" \
      --quick-gen-key "CARLOS Export Validation <export-validation@carlos.invalid>" default default never
  printf "%s\n" "#!/bin/sh" \
    "# PGP 2-style front end for GnuPG: carlos-export-pgp -e FILE RECIPIENT -> FILE.pgp" \
    "[ \"\$1\" = -e ] && [ -n \"\$2\" ] && [ -n \"\$3\" ] || exit 2" \
    "exec /usr/bin/gpg --batch --yes --trust-model always --output \"\$2.pgp\" --recipient \"\$3\" --encrypt \"\$2\"" \
    > /usr/local/bin/carlos-export-pgp
  chmod 0755 /usr/local/bin/carlos-export-pgp
  sed -i "s#^PGP_BIN: .*#PGP_BIN: /usr/local/bin/carlos-export-pgp#;
          s#^PGP_KEY: .*#PGP_KEY: export-validation@carlos.invalid#;
          s#^PGP_ENV: .*#PGP_ENV: GNUPGHOME=$G#" /etc/carlos-emr/carlos.properties'
```

The keyring sits under `/var/lib/carlos-emr`, the only tree the hardened
`carlos-emr.service` may write (gpg writes its trust database and lock files
there). Export `CDS_EXPORT_GNUPGHOME=/var/lib/carlos-emr/export-gnupg` for the
suite; the check runs as root and decrypts the `.pgp` download with it.

`rx-unique-medication-list-playwright-checks.js` (#4420) reads a new
consultation's Current Medications, which the form fills from the chart only
when `CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true`. The package ships `false`,
and the form's "Import active medications" button takes a different path
(`getActiveMedications`), so turn the property on for the suite. Issue #5211
was a missing prerequisite in the validation setup, rather than a form defect.
`scripts/deb-docker-validation.sh up` now sets it on its disposable install
before restarting. For a manual install:

```bash
lxc exec carlos-test -- sed -i \
    's/^CONSULTATION_AUTO_INCLUDE_MEDICATIONS=false/CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true/' \
    /etc/carlos-emr/carlos.properties
```

After restarting, export `CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true` in the
**suite process** to confirm that the running application has this setting.
The variable confirms the operator setup; it does not change the application.
Without confirmation, `rx-unique-medication-list` reports SKIP with setup
instructions before creating fixtures. With confirmation, an empty or incorrect
medication list remains a FAIL. The Docker helper writes this export to
`/root/suite-env.sh`. Keep the package default off; on an existing manual
validation install, restore the original property value and restart when done.

Restart once after loading so nothing serves from a pre-load cache:

```bash
lxc exec carlos-test -- carlos-ctl restart
```

### Checks that need their own fixture

In direct diagnostic mode, a check that cannot run for want of a fixture reports
**SKIP** (exit 2, #3313) with the reason on its own output. The runner repeats
the check's `fixtures` note from `scripts/playwright-suite.json` in its summary.
The strict wrapper `suite` command turns that SKIP into FAIL; it cannot qualify
an unexercised path. The table describes individual-check classifications, not
strict qualification outcomes. Issue #4412 found four checks that failed on a
fresh install instead; they now behave as follows.

| Check | What it needs | On a fresh install with the section 6 environment |
|---|---|---|
| `eform-rtl-print-pdf` | Nothing: its template step uses `clinic_letter.rtl`, which the application seeds on every install. `RTL_TEMPLATE_NAME` names a clinic-uploaded template instead (fixture c). | Runs. With `RTL_TEMPLATE_NAME` set and that file not staged, the template step falls back to `clinic_letter.rtl` and an otherwise passing run ends SKIP naming fixture c. |
| `patient-list-by-appointment-export` | The demo dataset, and either `MYSQL_*` (it inserts and removes its own three appointments, marked per run) or fixture d plus `PATIENT_LIST_FIXTURE_PROFILE`. | Runs, self-seeding. SKIPs when it has neither route, when the database is not the demo dataset, or when its date windows (2026-08-07..10, 2026-09-01..02) already hold appointments. |
| `rx-fax-record-binding` | `rx_fax_enabled=true`, the provider stamp (fixture b), `RX_FAX_DOCUMENT_DIR` readable by the run (root), Poppler. | Runs. The `[login] pageerror: Error` #4412 reported was the check's own stub, fixed in #4407; a finding now carries the throwing frame (`... at fn (/carlos/path.jsp:line:col)`: no message, query string or session id, record-id path segments shown as `:id`), so a bare `Error` is no longer the whole diagnosis. SKIPs only without Poppler. |
| `o19-migrated-smoke` (tier `extended`) | A database produced by `carlos-ctl import-o19`, and its break-glass credentials at `O19_STATE_DIR/admin-credentials.txt`. | SKIP naming the credentials file. To run it, import an OSCAR 19 dump into a rehearsal copy and drive `scripts/migration/o19/rehearsal/ui-smoke.sh`; never point it at a post-go-live database (it resets passwords and restores them). |
| `consultation-multisite-site` | `multisites=on` in `/etc/carlos-emr/carlos.properties`, then `carlos-ctl restart` (and back afterwards). Run the other consultation checks with it off: with it on, the clinic Consultations list shows the installer's administrator (who holds `_site_access_privacy`) only the referrals at its own sites, and those checks seed referrals without a site. | SKIP naming `multisites`. |
| `consultation-fax-account-transport` (manual) | `-Dcarlos.fax.middleware.allowedHosts=127.0.0.1` in `CARLOS_JAVA_OPTS` (`/etc/carlos-emr/carlos-emr.env`), `carlos-ctl restart`, `FAX_TRANSPORT_STUB=on`, no other active fax sender account, Poppler and a readable document store (`CONSULT_FAX_DOCUMENT_STORE`). The check runs its own relay stub on 127.0.0.1:18096. Remove the option and restart afterwards. | Runs only when named with `--only`; SKIP without `FAX_TRANSPORT_STUB=on`. |

Validated on 2026-10-08 against `release/2026.08` at `9784de27`: 2026.09.0~snapshot26
debs (`dpkg-buildpackage` in `ubuntu:26.04`, carlos-ctl 1.1.2 built from the pin's
fallback commit) installed with the section 3 preseed into a privileged `ubuntu:26.04`
systemd container, `carlos-ctl check` all OK, section 6 environment, fixtures c and d
**not** staged. On the unmodified tree `eform-rtl-print-pdf` (with
`RTL_TEMPLATE_NAME=MissedAppointment.rtl`), `o19-migrated-smoke` and
`patient-list-by-appointment-export` failed exactly as #4412 reported. With this change:
`eform-rtl-print-pdf` 26/26 PASS on the seeded template, SKIP (26/26) with the unstaged
name, 26/26 PASS once fixture c was staged, and FAIL (23/24, no timeout) with
`clinic_letter.rtl` removed; `patient-list-by-appointment-export` PASS self-seeding and
left no rows, PASS read-only on hand-inserted fixture d with the profile, SKIP in seed
mode with fixture d present and without `MYSQL_*`, and on SIGTERM after seeding removed
its rows and exited 143; `o19-migrated-smoke` SKIP. `rx-fax-record-binding` passed 3 of 3
runs on the unmodified tree and 3 of 3 on this change: the `[login] pageerror` was fixed
by #4407.

## 5. Install the Playwright harness in the VM

The Docker wrapper installs these same pinned dependencies. `accessibility-smoke`
requires axe-core; if it is absent, the check reports SKIP before creating fixtures.
On a fresh install, `annotate-document` reports SKIP when the Save and fax handoff
finds no active fax account available to the test provider, provided no earlier
annotation findings were collected and fixture cleanup succeeds. Earlier findings,
browser/server errors and cleanup failures still report FAIL. Supply an owned UI-only
fax account to exercise that handoff. `demographic-cds-import` and
`audit-log-demographic-import` report SKIP when the import feature or approved
source/profile is unavailable; see [CDS import configuration](../cds-import-configuration.md)
to configure an approved synthetic source. These are the direct runner
classifications and leave those paths unvalidated. The Docker wrapper
`suite` command always enables strict qualification and converts every such SKIP to FAIL. Stage the prerequisites
before qualification; use the direct runner for diagnostics.

The wrapper already exports `EXCLUSIVE=1` and `CARLOS_DISPOSABLE_VM=true` for its
single-session disposable install. Outside the wrapper, `session-heartbeat-timeout`
reports SKIP unless both are set. Schedule Setting owns and removes a throwaway
provider and its schedule rows; leave `TEST_SCHEDULE_PROVIDER` unset.
Its picker can wait up to five and a half minutes for the active-provider cache
to expire after SQL creates the fixture. It fails if the owned provider never
appears, and never falls back to editing a shared provider's schedule.
Use a schedule administrator allowed to select other providers; a login restricted
by `_admin.schedule.curprovider_only` cannot operate on this owned fixture.

```bash
lxc exec carlos-test -- bash -c '
  export DEBIAN_FRONTEND=noninteractive
  apt-get install -y nodejs npm poppler-utils fonts-liberation
  cd /root && npm init -y && npm install --save-exact playwright@1.60.0 axe-core@4.14.0 entities@4.5.0
  /usr/lib/carlos-emr/chromium/chrome --version'
```

Do not run `playwright install` on Ubuntu 26.04 with Playwright 1.60.0: that
Playwright release does not recognise the `ubuntu26.04-x64` host platform. The
`carlos-emr` package already supplies the release-pinned Chromium and its
runtime dependencies (before 2026.08.0-alpha14 the separate
`carlos-emr-eform-renderer` package did). Using it also makes the suite exercise the exact
browser shipped to operators instead of a second downloaded browser.

`annotate-document-playwright-checks.js` requires Liberation Sans from
`fonts-liberation` on the machine running the browser. Its late-font scenarios
use that face while the annotation font is delayed; a fallback face makes the
check fail. The Docker validation image installs this prerequisite too.

The scripts run from `/root/carlos` (the repo mount) so their relative fixture
paths resolve; Node still finds Playwright via `/root/node_modules`.

`eform-render-playwright-checks.js` requires `pdftotext` from `poppler-utils`.
It checks both authored PDF pages, content beyond a narrower page container,
and the coordinates of a percentage-positioned field. A PDF header alone
cannot establish that the clinical content was retained. The corpus soak also
records the application's explicit completeness refusal and its issue report;
it does not approve omitted content to obtain a PDF.

## 6. Run the suite

The nullable-consultation check stages a specialist whose ID differs from the
request ID, then verifies contact details in the form, extracted PDF text, and
REST response. It also checks missing-request HTTP 404 and a request with no
specialist. Run it with health-care-team mode both enabled and disabled when
validating changes to consultation associations; restart the application after
changing that property. The script restores the request and removes its owned
specialist and any unreferenced health-care-team contact it created, including on
cancellation. A referenced contact is retained and causes cleanup to fail visibly.
The health-care-team run also covers installations without an `other` specialty
entry; the form must render with an unspecified role instead of failing.

`email-recovery-playwright-checks.js` creates two synthetic email logs for demo
patient 1 (`EMAIL_RECOVERY_DEMO_NO` overrides this) and a personal email footer for
the test user; it refuses to start if that user already has one. It checks the
in-flight-send recovery guard, stale-delivery warning and resolution, fresh compose
passphrases, and server-acknowledged cancellation. On Resend it requires the user's
own footer, cleaned, rather than the footer kept on the log, and a read-only clinic
footer. It does not send email and removes only its owned logs and footer. With no
sender or no clinic footer configured, it also requires an explicit warning and a
disabled Send button. Without a usable sender or recipient the page locks the whole
form, the footer editor included; the check then verifies the lock, and its editing
checks run only on an install that has both (its PASS line says which). Both checks
require a disposable local database and reject non-loopback `MYSQL_HOST` values.
Email recovery also requires a loopback `BASE_URL`, even when the shared remote-target
opt-in is set, because its fixtures belong to the local database.

The clinic email footer is mandatory, so the checks that press Send
(`eform-email-two-windows`, `eform-email-attachment-binding`, `admin-email-config`) save an
owned FAKE clinic footer when none is saved and remove it afterwards; a saved clinic footer is
used as it is (`scripts/lib/clinic-email-footer-fixture.js`).

For a 6 GiB validation guest, set `CARLOS_JAVA_XMS="2g"` and
`CARLOS_JAVA_XMX="2g"` in the VM environment file before starting the browser
suite, then restart the application. Monitor guest available memory as well as
host memory; a 4 GiB fixed heap leaves too little room for MariaDB and Chromium
in that guest. Stop the VM before compiling on the host.

Before staging fixtures, verify that `MYSQL_DATABASE` matches `CARLOS_DB_NAME`
in `/etc/carlos-emr/carlos-emr.env` and the generated application's `db_name`
property. A browser session against one database cannot validate fixtures staged
in another. Install all three matching package versions together; upgrading only
the main package can remove older DrugRef and renderer packages because their
dependencies require an exact version match.

> **Use the manifest runner for validation.**
> `scripts/run-playwright-suite.js` reads `scripts/playwright-suite.json`, selects
> checks by tier or name, writes a JUnit report and distinguishes an individual
> check's missing-fixture SKIP (exit 2) from a failure. It also guards the target
> of database-mutating checks. Packaged deployment runs, including the three email
> workflows in [PR #5598](pr5598-validation.md), validate this procedure through
> the nginx/ModSecurity front door. Load the environment contract below first;
> select the installed province and record the exact checks and any skips:
>
> ```bash
> node scripts/run-playwright-suite.js --tier core --tier front-door --province "$suite_province" --residue-audit --junit /tmp/playwright.xml
> ```
>
> See [playwright-coverage-plan-2026.08.md §0](playwright-coverage-plan-2026.08.md).
>
> Add `--residue-audit` to any run to check that it left the install as it found it
> (needs the `MYSQL_*` variables of the environment contract below). The runner takes a
> baseline of `fax_config`, the `encounterForm` registrations and the `property` rows that
> the selected checks' manifest `mutates` names before the first check, and after the last
> it counts marker-named (`FAKE-PW...`) fixture rows left in `demographic`, `provider`,
> `security`, `tickler`, `casemgmt_note`, `billing_on_cheader1`, `billingmaster`,
> `eform_data` and `document`, and the roles a check makes for itself (`secRole` and
> `secObjPrivilege` rows named `FAKEPW...`). It also takes an exact row count of every base table
> before the first check and reports each table that has more rows after the last (`rows added`,
> which is how a table with no marker column such as `form_boolean_value`, `formRourke2020`,
> `providerLabRoutingLock`, `patientLabRouting` or `measurementsExt` is covered) and each that has
> fewer (`rows removed`: a check deleted rows it did not own). Only tables that grow on every run by
> design (`log`, `hash_audit`, listed with their reasons in `scripts/lib/residue-audit.js`) are exempt
> from `rows added`, and the audit says how many rows they gained; nothing is exempt from `rows
> removed`. The count is net, so a delete and an insert in one table cancel out. It prints
> `residue: <table> <count>` (never a row; `<count> (rows added)` or `<count> (rows removed)` for the
> row-count diff) and exits non-zero, or `residue audit: no residue`. A run that cannot take its
> baseline stops before any check starts. **The install must be used by the audited run alone**: another
> session driving the application meanwhile adds and removes rows that the audit reads as the run's
> residue.

Environment contract (one block, exported before every script):

```bash
cd /root/carlos
export BASE_URL=https://127.0.0.1/carlos
export EXPECT_FRONT_DOOR=true
export DOCUMENT_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/document
export CARLOS_DISPOSABLE_VM=true EXCLUSIVE=1
# Confirm section 4 enabled the application property and restarted CARLOS.
export CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true
export CHROME_PATH=/usr/lib/carlos-emr/chromium/chrome
# A secure fresh install randomises both secrets. Read the root-only handoff file,
# then perform the mandatory first-login reset once before any suite loop.
if [ ! -r /etc/carlos-emr/initial-admin.txt ]; then
  echo "FAIL initial administrator handoff file is not readable"
  exit 1
fi
export TEST_USER="$(sed -n 's/^ *user: *//p' /etc/carlos-emr/initial-admin.txt)"
export TEST_PASSWORD="$(sed -n 's/^ *password: *//p' /etc/carlos-emr/initial-admin.txt)"
export TEST_PIN="$(sed -n 's/^ *PIN: *//p' /etc/carlos-emr/initial-admin.txt)"
if [ -z "$TEST_USER" ] || [ -z "$TEST_PASSWORD" ] \
    || ! printf '%s' "$TEST_PIN" | grep -Eq '^[0-9]{4}$'; then
  echo "FAIL initial administrator handoff credentials are incomplete or invalid"
  exit 1
fi
if ! RESET_PASSWORD='Carlos2026!Verify' DRUGREF_UPDATE_REQUIRE_STATUS=true \
    node scripts/drugref-update-playwright-checks.js; then
  echo "FAIL mandatory first-login password reset"
  exit 1
fi
export TEST_PASSWORD='Carlos2026!Verify'
# DB-backed checks: root over the MariaDB unix socket (the password value is
# ignored by unix_socket auth but the scripts require it to be set).
export MYSQL_HOST=localhost MYSQL_USER=root MYSQL_PASSWORD=dummy MYSQL_DATABASE=carlos
# Remove this run's unreferenced signature/image and uniquely named uploaded PDF,
# using explicit local database access and the mounted server document directory.
export PRESCRIPTION_SIGNATURE_CLEANUP=true
export EDOC_NAV_DOCUMENT_STORE=/var/lib/carlos-emr/CarlosDocument/carlos/document
# Both lab-upload workflows delete their own archived LabUpload.lab-upload-probe-* files here.
# Configure CML_UPLOAD_KEY on this isolated server and export the same value for full legacy CML coverage.
# The extended lab-upload-rollback and lab-upload-signed-feed checks also need CREATE/DROP TRIGGER
# privileges in the test DB; lab-upload-signed-feed finds its decrypted copies here by content.
export LAB_UPLOAD_DOCUMENT_STORE=/var/lib/carlos-emr/CarlosDocument/carlos/document
# With the journal unit named, those two checks also read the server log for their injected failure and
# assert it shows the database's own error at ERROR and no Hibernate HHH000099 (#4436). Unset,
# both fault checks require server-log proof. Needs a user who can read the
# journal (root in the VM).
export LAB_UPLOAD_JOURNAL_UNIT=carlos-emr
install -d -m 700 /tmp/carlos-lab-rollback-faults
export LAB_ROLLBACK_FAULT_ARTIFACT_DIR=/tmp/carlos-lab-rollback-faults
```

Keep rollback fault receipts private and retain them when fault removal cannot be
proved. The helper skips when `LAB_ROLLBACK_FAULT_ARTIFACT_DIR` is unset.

Since #4793, `AbandonOldChart` is forced to `true` in the application, whether the
property is absent or explicitly set to `false`. Devcontainer and Debian installs
therefore both use the modern chart and do not mirror modern notes/CPP into `eChart`.
Existing legacy records are retained as historical snapshots. Non-Exit legacy editor
save requests return HTTP 410 before changing clinical data or layout; Exit retains
its layout-only behavior. Authorized report readers can open the historical chart at
`/report/ViewReportecharthistory?demographic_no=<id>` (the modern chart header no longer links it)
and view or print patient-owned historical revisions. These
prints are labeled historical and do not include subsequent modern notes or CPP;
use the modern chart print workflow for current care. Messaging offers historical
encounter PDFs only when a retained row contains clinical text. A loaded `false`,
`no` or `off` value is reported once at startup as ignored (`AbandonOldChart=... is
ignored` at WARN) before the cutover appends `AbandonOldChart=true` to the external
configuration. Permanent removal
of the legacy routes and further migration decisions are tracked in #5599.
The manual `legacy-encounter-editor-isolation` check's legacy-content expectations
are historical and cannot be qualified on this forced-modern release. Its entrypoint
reports SKIP before database/browser setup, including on CAISI-enabled deployments.

The CAISI-only `encounter-legacy-note-soft-wrap` check was removed from the suite,
npm commands and its wrapper at the maintainer's request (#5368). Its prerequisite
was a legacy chart deployment with `AbandonOldChart=false`, `ModuleNames=Caisi`
and `caisi=true`. Legacy CAISI soft wrapping remains unverified; the modern
`echart-note-soft-wrap` check remains available. No CAISI-enabled run is required.

```bash
# Browser diagnostics omit raw clinical content. eDoc screenshots are disabled by
# default; set EDOC_NAV_SCREENSHOT_DIR only for an explicitly approved test-data capture.
# login-playwright-checks mutates and restores this account; give it the hash of
# the password that the forced-reset step above actually installed.
export TEST_PASSWORD_HASH="$(mariadb -u root carlos -Nse \
  "SELECT password FROM security WHERE user_name='${TEST_USER}' LIMIT 1")"
if [ -z "$TEST_PASSWORD_HASH" ]; then
  echo "FAIL could not read the reset administrator password hash"
  exit 1
fi
# Record pointers into the demo dataset:
export PRESCRIPTION_SCRIPT_ID=45 PRESCRIPTION_DEMOGRAPHIC_NO=1
export CONSULT_DEMO_NO=1 CONSULT_SERVICE_ID=1 CONSULT_REQUEST_ID=1
export CONSULT_STAMP_PROVIDER_NO=999998
export CONSULT_APPLICATION_TEMP_DIR=/var/lib/carlos-emr/catalina/temp/carlos-temp
# patient-list-by-appointment-export seeds its own appointments through MYSQL_*; set
# PATIENT_LIST_FIXTURE_PROFILE=local-seed-obec-report-v1 only if fixture d was inserted by hand.
# Ontario 3rd-Party / Bonus-Codes bill entry (billing-on-third-party-playwright-checks.js).
# Read-only: it opens the Ontario bill form for this appointment and switches the bill
# type, but never submits a bill, so it seeds nothing and cleans nothing up. It asserts
# billRegion travels on every self-navigation, which is what #3588 pinned -- an install
# that has the `billregion` property set still routes correctly with the parameter
# missing, so a status-only assertion would pass on a re-broken page.
export BILLING_APPOINTMENT_NO=11 BILLING_DEMOGRAPHIC_NO=1 BILLING_PROVIDER_NO=999998
export BILLING_APPOINTMENT_DATE=2024-04-16 BILLING_START_TIME=12:00:00
# Rich Text Letter print/PDF check. Its template step uses the seeded clinic_letter.rtl;
# name a clinic-uploaded template only after staging it (optional fixture c above):
# export RTL_TEMPLATE_NAME=MissedAppointment.rtl
# Rx signature-stamp fax check (rx-fax-signature-stamp-playwright-checks.js). It writes and then
# deletes its own prescription (and every other row it creates: drugs, DigitalSignature, faxes,
# FaxClientLog, fax_config), so it needs no fixture script id. It cannot remove FILES: each run
# leaves one prescription_<providerNo><millis>.pdf under DOCUMENT_DIR plus the .pdf/.txt pair in
# the fax spool (fax_file_location) that the fax scheduler consumes. Harmless on a throwaway VM. Two prerequisites, both
# operator-staged like the consultation stamp checks:
#   1. rx_fax_enabled=true in /etc/carlos-emr/carlos.properties (rx_signature_enabled is already
#      true by default), then `carlos-ctl restart`. Without rx_fax the Fax buttons never render.
#   2. the same provider stamp PNG the consultation checks stage, consult_sig_999998.png, in the
#      eForm image dir (CarlosDocument/eform/images and .../carlos/eform/images).
# It also points EVERY pharmacy the Rx page lists for the patient (each one behind an active
# link, including one marked deleted) at a per-run unroutable 555 number (NPA 555 is never
# assigned in the NANP) and restores each original exactly on cleanup -- including a pharmacy
# that already has a fax: the demo patient's pharmacies carry a real-looking Toronto number
# (4164000305), and the Fax click queues a real job to whatever number the pharmacy holds.
# The three Rx fax checks (this one, reprint/re-prescribe and record-binding) share one database
# advisory lock for that fixture, so run them one after another: a second one started while
# another holds the lock stops before writing anything. Each journals the original numbers to
# ~/.cache/carlos-playwright/rx-fax-pharmacy/ (RX_FAX_JOURNAL_DIR overrides it) before the
# first write; if a run is killed outright (SIGKILL, `timeout -s KILL`, a container restart) the
# next Rx fax check restores them from that journal before it stages its own. A plain `timeout`
# sends SIGTERM, which the three checks handle by cleaning up first. See the Rx fax pharmacy
# fixture note under "Notes on the contract" below for a leftover with no journal.
export RX_FAX_PROVIDER_NO=999998 RX_FAX_DEMOGRAPHIC_NO=1
# Rx reprint / re-prescribe check (rx-fax-reprint-represcribe-playwright-checks.js). Same two
# prerequisites as the fax check above, and it reuses RX_FAX_PROVIDER_NO / RX_FAX_DEMOGRAPHIC_NO.
# It creates one prescription through the UI and removes it (with its drugs row and stored
# signature) in a finally; it reprints and re-prescribes only that row, so no pre-existing patient
# record is touched, and the only file it writes is the pharmacy fixture's crash journal. Like the
# fax check it points every pharmacy the Rx page lists for the patient at its own 555 number (an
# existing fax included) and restores them, under the same lock and journal, and it stages (and removes) its own active fax gateway
# account (fax_config) on a per-run 416 number: ViewScript2 folds `hasFaxNumber` into the Fax button
# and only offers a destination through an active sender account, so without both the pad
# assertions would not isolate the stamp. Its only operator prerequisites are therefore the two
# above (rx_fax_enabled=true and the stamp PNG).
# It reaches the reprint list the way an operator does: the "Reprint" link in the drug-profile
# section head reveals a cell that starts hidden, and that link only renders with `_rx` write
# access. It tolerates one known pre-existing page error (issue #3578, expandPreview writing into
# the preview iframe before it has parsed) and fails on any other.
# Required for a release gate: RX_EXPECTED_BUILD_TAG makes the About-page assertion exact.
# Set it to the tag the packaged WAR should carry, which is
# "<pom version> (carlos-emr-deb <debian/changelog version>)", e.g.
#   export RX_EXPECTED_BUILD_TAG='2026.08.0-alpha12 (carlos-emr-deb 2026.08.0~alpha12)'
# Never leave it unset for promotion validation: that can accept a stale WAR/package pair.
export RX_EXPECTED_BUILD_TAG='2026.08.0-alpha12 (carlos-emr-deb 2026.08.0~alpha12)'
# Rx fax record-binding check (rx-fax-record-binding-playwright-checks.js). Pins the
# guarantees of PR #3606: a forged patient identity, prescription date, clinic block, reprint
# annotation or satellite-clinic block on the fax POST never reaches the faxed PDF (the
# prescription record's own values do), a standalone one-character direction line survives,
# a note typed immediately before Fax is on the fax (the save is deliberately delayed so the race
# is deterministic), and the clinic header is submitted as separate lines with the clinic name
# rendered as its own line (the glued-letter-n defect collapsed it to one line). Same
# prerequisites and the same seed-then-delete fixtures as the two Rx checks above; it asserts on
# the PDF the servlet writes, so it must be able to READ DOCUMENT_DIR
# -- run it as root on the VM, and point RX_FAX_DOCUMENT_DIR at the install's DOCUMENT_DIR as this
# process sees it. It leaves two prescription_<pdfId>.pdf files there per run (one from the Fax
# button, one from the forged POST) plus their fax-spool pairs; nothing from a PDF is printed.
export RX_FAX_DOCUMENT_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/document
# Straight after `carlos-ctl restart`, Tomcat compiles the Rx JSPs on first hit and one Fax
# click can take longer than the check's default 45 s round-trip allowance; raise it for a
# cold server rather than reading the timeout as a fax failure.
export RX_FAX_ROUND_TRIP_TIMEOUT_MS=180000
# Rx fax pharmacy-phone check (rx-fax-pharmacy-phone-playwright-checks.js, issue #3974). Faxes
# three prescriptions through Fax & Paste -- the pharmacy with both phone numbers (one carrying
# quote, double-quote and backslash characters), with phone2 only, and with none -- and asserts the
# "[Rx faxed to ...]" line sent to /rx/WriteToEncounter and stored in casemgmt_note reads
# "Fax#: <fax> Tel: <phones> prescribed by" (no Tel:, no "null" and no double space when none is
# on file), and that a paste retry after the server's explicit not-written answer resends the
# identical text. It creates its own patient, pharmacy, sender and clinical records, and removes
# those owned records and artifacts in cleanup. RX_FAX_PROVIDER_NO, if supplied, must match
# the test login. RX_FAX_DEMOGRAPHIC_NO is not used by this check.
# Both directories must be the install's actual local artifact directories:
# Default when fax_file_location is unset; use that property instead when configured.
export RX_FAX_SPOOL_DIR=/var/lib/carlos-emr/catalina/temp
# Administration > Update Drugref (drugref-update-playwright-checks.js). Read-only by default:
# it opens the page from the Administration panel and asserts the status panel and the status
# relay answer. DRUGREF_UPDATE_TRIGGER=true also clicks the button and follows the rebuild to
# its end (SUCCEEDED, date moved forward, drug search still answers). That rebuilds the DrugRef
# database from DPD_BASE_URL in /etc/carlos-emr/drugref2.properties -- Health Canada's site
# unless you point it at a mirror -- and takes 15-60 minutes, so run it last and only on a
# throwaway VM. DRUGREF_UPDATE_REQUIRE_STATUS=true rejects a DrugRef build without
# getUpdateStatus (the packaged one must have it).
# TRIGGER stays false in this exported block: the suite loop below runs every script under
# `timeout 300`, and a triggered rebuild takes 15-60 minutes, so the loop would SIGTERM it
# mid-rebuild -- skipping the script's cleanup and leaving the remaining drug-dependent
# checks running against a half-rebuilt database. Run the triggered mode on its own, after
# the loop finishes, with a timeout longer than DRUGREF_UPDATE_TIMEOUT_SEC:
#
#   DRUGREF_UPDATE_TRIGGER=true DRUGREF_UPDATE_REQUIRE_STATUS=true \
#     DRUGREF_UPDATE_TIMEOUT_SEC=3600 \
#     timeout 3900 node scripts/drugref-update-playwright-checks.js
export DRUGREF_UPDATE_TRIGGER=false DRUGREF_UPDATE_REQUIRE_STATUS=true
# First Nations stored-XSS check (first-nations-encoding-playwright-checks.js). It seeds an
# attribute-breaking payload into this patient's demographicExt First Nations fields, asserts the
# rendered inputs carry it back whole with no markup, and restores the original rows byte for byte
# (via HEX/UNHEX, so a stored tab, newline, backslash, empty string or SQL NULL survives). The
# restore runs from the finally AND from SIGINT/SIGTERM/SIGHUP handlers, because the loop below
# runs every check under `timeout --foreground` and a hard timeout would otherwise strand the
# payload in the record; a restore that cannot complete fails the run rather than warning, and
# names the demographic to repair by hand. MYSQL_HOST goes through the usual loopback guard, so a
# non-loopback target needs ALLOW_NON_LOCAL_MYSQL_HOST=true.
# Defaults to the lowest demographic_no in the database, so the export is only needed to pin a
# different patient. The check always asserts the gate route
# (/demographic/ViewManageFirstNationsModule); it additionally asserts the patient master record
# when FIRST_NATIONS_MODULE=true in /etc/carlos-emr/carlos.properties (then `carlos-ctl restart`),
# which is the path a clinician actually sees -- set it if you want that half covered, since the
# property ships false and the module is simply absent from the master record without it.
# The community <option> half is skipped, and says so in its PASS line, on an install that
# already has a firstNationCommunity lookup list (the DAO caches it) or that runs
# showBandNumberOnly=true (the control is not rendered at all). Because the fixture deletes its
# seeded list with direct SQL, it cannot fire the DAO's @CacheEvict: a running CARLOS can keep
# serving that deleted list until a lookup-list write or cache expiry, so run the community half
# at most once per application start and `carlos-ctl restart` before repeating it.
export FIRST_NATIONS_DEMOGRAPHIC_NO=1
# A browser failure may be the first symptom of the JVM being killed and
# restarted. Record the service counter so the suite cannot finish green after
# silently testing two different application processes.
service_restarts_before="$(systemctl show carlos-emr -p NRestarts --value)"
suite_failed=0
# Alpha-11 tester coverage scripts (docs/ui-tests/alpha-11-tester-coverage.md). They default to
# demographic 1 / provider 999998 and clean up after themselves; the few knobs they take:
#   (echart-note-sign-bill creates its own FAKE patient; NOTE_DEMOGRAPHIC_NO is no longer read)
#   BILLING_SUBMIT_DATE=2024-05-06 BILLING_OHIP_CODE=A007A BILLING_BONUS_CODE=Q040A (billing-on-submit)
#   GROUP_DISK_SERVICE_DATE=2003-02-03 GROUP_DISK_PAID_CODE=A007A
#                                (billing-on-group-disk-zero-total, issue #3942: selects only owned
#                                ZERO/PAID/EMPTY providers, verifies zero-value export and regeneration,
#                                and removes its owned rows/files including backups. OHIP_DISK_DIR
#                                must name the install's local HOME_DIR; optional legacy fields are NULL.)
#   BILLING_CODE_EXISTING=A007A BILLING_CODE_NEW=X987Z   (billing-service-code-admin)
#   PREVENTION_BRAND_QUERY=Tdap  (prevention-brand-picker)
#   MACRO_LAB_NO=<lab_no>        (lab-macro-tickler; defaults to the first HL7 lab with a patient)
# consultation-request-create and specialist-add-cpso need at least one active consultationServices
# row. Migration V1.0.23 (on) reactivates the seeded rows on a pristine demo/dev database (see
# "Ontario consultation catalogue repair" below and the coverage page, finding 21), which the demo
# install here is, so a package carrying it needs nothing; on an older package, or a configured
# clinical install, activate one by hand first.
# Clinical-workflow coverage scripts (docs/ui-tests/clinical-workflow-browser-checks.md). Each one
# reaches its surface by clicking the links an operator clicks, seeds only what it needs and restores
# it in a finally, and defaults to demographic 1 / provider 999998. Their knobs:
#   APPOINTMENT_PROVIDER_NO=999998 APPOINTMENT_DEMOGRAPHIC_NO=1 APPOINTMENT_DAYS_AHEAD=400
#                                (appointment-lifecycle; DAYS_AHEAD puts the booking on a far-future
#                                day sheet so it cannot collide with a seeded appointment)
#   MESSENGER_PROVIDER_NO=999998 (messenger-inbox-actions; enrols the provider as a local contact
#                                through the Administration page when it is not already one, because a
#                                hand-inserted groupMembers_tbl row does not make a recipient appear)
#   LAB_PROVIDER_NO=999998 LAB_SEGMENT_ID=<hl7 lab_no>  (lab-acknowledge; LAB_SEGMENT_ID is only the
#                                TEMPLATE: the check copies that demo lab into a lab of its own and
#                                acknowledges the copy, never the demo lab. It must be linked to a
#                                patient and be the NEWEST lab of its accession -- the copy reviews
#                                the latest report, and the check separately verifies that an older
#                                Inbox row opens its own version while an explicit showLatest request
#                                opens the latest. Left unset the check picks a qualifying lab itself.)
#                                (prevention-recall-report takes no knob: the screening type is fixed
#                                to Flu because the check seeds a saved demographic query naming one
#                                65+ patient with no flu shot and asserts the report classifies them
#                                "No Info". Without a patientSet the report returns its empty form
#                                unchanged, so the fixture is what makes it run at all. The saved
#                                query is the only row written and a finally removes it.)
#   MEASUREMENT_DEMOGRAPHIC_NO=1 MEASUREMENT_GROUP=Anthropometrics MEASUREMENT_TYPE=WT
#                                (measurement-validation)
#   NEXT_APPT_DEMOGRAPHIC_NO=1 NEXT_APPT_PROVIDER_NO=999998
#                                (next-appointment-lookup, issue #2651: the patient search's next
#                                appointment column. ONE PREREQUISITE the dataset does not provide --
#                                the field is rendered only when workflow_enhance is true, which the
#                                package ships false, so set it in /etc/carlos-emr/carlos.properties
#                                and `carlos-ctl restart` before the suite; the check reports SKIP (exit 2)
#                                with that instruction when it is off. The manifest runner records SKIP as non-failing;
#                                require PASS for this check to confirm the column was exercised. It seeds one
#                                appointment for tomorrow and deletes it in a finally.)
installed_province="$(sed -n 's/^CARLOS_PROVINCE=//p' /etc/carlos-emr/carlos-emr.env | tr -d '\"')"
case "$installed_province" in
  bc|BC) suite_province=BC ;;
  on|ON|other|OTHER) suite_province=ON ;;
  *) echo "FAIL installed province is unavailable"; exit 1 ;;
esac
if ! node scripts/run-playwright-suite.js --tier core --tier front-door \
    --province "$suite_province" --residue-audit --junit /tmp/playwright.xml; then
  suite_failed=1
fi
service_restarts_after="$(systemctl show carlos-emr -p NRestarts --value)"
if [ "$service_restarts_after" != "$service_restarts_before" ]; then
  echo "FAIL carlos-emr restarted during suite ($service_restarts_before -> $service_restarts_after)"
  suite_failed=1
fi
if [ "$suite_failed" -ne 0 ]; then
  echo "FAIL positive Playwright suite; refusing to mask it with the isolated login phase"
  exit 1
fi

# This security check deliberately submits two bad passwords. Run it after the
# positive suite against a freshly started process so a prior harness mistake
# cannot supply the third failure that locks the shared test account, and leave
# it last so its own negative probes cannot affect another check.
if ! systemctl restart carlos-emr; then
  echo "FAIL could not restart carlos-emr before the isolated login phase"
  exit 1
fi
login_phase_ready=0
for attempt in $(seq 1 90); do
  if curl -skf --max-time 5 -o /dev/null https://127.0.0.1/carlos/; then
    login_phase_ready=1
    break
  fi
  sleep 2
done
if [ "$login_phase_ready" -ne 1 ]; then
  echo "FAIL carlos-emr did not become ready for the isolated login phase"
  exit 1
fi
if timeout 300 node scripts/login-playwright-checks.js; then
  echo "PASS isolated login Playwright phase"
else
  rc=$?
  echo "FAIL ($rc) isolated login Playwright phase"
  exit 1
fi
```

Notes on the contract:

- **`BASE_URL` uses `127.0.0.1`, deliberately.** The scripts set
  `ignoreHTTPSErrors`, and Chromium is lenient about loopback certificates, so
  every script works against the self-signed cert. A direct loopback/private
  client with no forwarding headers is deliberately exempted from CRS rule
  **920350**; seeing 920350 for this suite is a regression. The exemption must
  disappear when `Forwarded`, `X-Forwarded-*`, `X-Real-IP`, or `Via` is present,
  because a proxied/public numeric-host request still requires CRS inspection.
- **`PRESCRIPTION_SCRIPT_ID` must point at a prescription that has `drugs`
  rows.** The demo dump contains drugless `prescription` rows (46+); a
  drugless script renders no preview and the check times out. Script 45 has
  drugs; verify with
  `SELECT p.script_no FROM prescription p JOIN drugs d ON d.script_no=p.script_no`.
- **`rx-med-history-playwright-checks.js` needs a patient with an existing
  prescription, not a script id.** It reads `RX_MED_HISTORY_DEMOGRAPHIC_NO`,
  falling back to `PRESCRIPTION_DEMOGRAPHIC_NO` and then `1`, and stages
  whichever drug the profile lists first by ticking its ReRx box — so the
  "Rx Examples" window it opens is asked for a drug that HAS history. A
  patient with no drug profile fails the check at staging rather than
  silently measuring the empty state. It stages in memory only: nothing is
  saved, so it seeds and cleans up nothing.
- **The three Rx fax checks share one pharmacy fax fixture**
  (`scripts/rx-fax-pharmacy-fax-fixture.js`, issue #3607):
  `rx-fax-signature-stamp`, `rx-fax-reprint-represcribe` and
  `rx-fax-record-binding`. For the run, every pharmacy the Rx page lists for
  `RX_FAX_DEMOGRAPHIC_NO` -- each one behind an active `demographicPharmacy`
  link, including one marked deleted, which the page still offers -- holds a
  per-run `555xxxxxxx` number, a pharmacy that already has a fax included. Each
  original is restored exactly (NULL and `''` kept distinct, `addDate` left
  untouched) and only while the column still holds that run's number, so an
  edit made during the run is never overwritten. A failure is printed as a fixed
  code after the error class:

  | Code | Meaning |
  |------|---------|
  | `RX_FAX_FIXTURE_LOCKED` | Another Rx fax check holds the fixture lock on this database (or the `mysql` client could not connect). Run the checks one after another. |
  | `RX_FAX_FIXTURE_VALUE` | A pharmacy fax holds something other than digits, letters, spaces and `.()+-` (at most 32). The check refuses to rewrite a value it could not restore; nothing was changed. |
  | `RX_FAX_FIXTURE_CHANGED` | A pharmacy fax changed between the snapshot and the rewrite; the edit was kept and the run stopped. |
  | `RX_FAX_FIXTURE_SEEDED`, `_NOT_LOCKED` | A programming error in a check: it staged the fixture twice without restoring, or before taking the lock. Nothing further was written. |
  | `RX_FAX_FIXTURE_JOURNAL` | A crash journal is malformed. Nothing is replayed from it; inspect it, repair the pharmacies it names if needed, then remove it by hand. |
  | `RX_FAX_FIXTURE_JOURNAL_DIR` | The journal directory is group- or world-writable or owned by another user. Fix its ownership and mode (`chmod 700`) rather than deleting it or switching `RX_FAX_JOURNAL_DIR`: journals already in it would no longer be replayed. |
  | `RX_FAX_FIXTURE_DATABASE` | The server's identity (`@@hostname`, `@@port`, `DATABASE()`) could not be read, so the journal key is unknown. Check the `MYSQL_*` settings. |
  | `RX_FAX_FIXTURE_RECOVERY`, `_RESTORE` | A restore statement failed. The journal is kept and the next Rx fax check retries it. |

  A run killed outright (SIGKILL, `timeout -s KILL`, a container restart)
  skips its cleanup, but the originals were journalled under
  `~/.cache/carlos-playwright/rx-fax-pharmacy/` before the first write and the
  next Rx fax check on the same database restores them before staging its own
  (it reports a `pharmacy-fax-recovery` entry). Journals are keyed by the
  server's `@@hostname`, `@@port` and `DATABASE()`, so a database container
  recreated with a new hostname no longer finds its old journal: restore from it
  by hand with the SQL below. A journal that restores nothing on replay -- its
  rows were already repaired, or it belongs to another database with the same
  key -- is kept rather than deleted (`pharmacy-fax-recovery` reports it as
  `kept`); remove it once you have checked it. A leftover with **no** journal --
  a run from before the journal existed, or a journal directory that was wiped
  -- cannot be restored automatically because the original is not in the
  database any more. Find it with

  ```sql
  SELECT p.recordID, p.name, p.fax FROM pharmacyInfo p
    JOIN demographicPharmacy dp ON dp.pharmacyID = p.recordID
   WHERE dp.demographic_no = 1 AND dp.status = '1' AND p.fax REGEXP '^555[0-9]{7}$';
  ```

  and put back the dataset's value. On the packaged demo dataset patient 1's
  active pharmacies are 3 and 6 (`4164000305`) and 10 (`7896541230`):

  ```sql
  UPDATE pharmacyInfo SET fax = '4164000305', addDate = addDate WHERE recordID IN (3, 6) AND fax REGEXP '^555[0-9]{7}$';
  UPDATE pharmacyInfo SET fax = '7896541230', addDate = addDate WHERE recordID = 10 AND fax REGEXP '^555[0-9]{7}$';
  ```

  (`addDate = addDate` keeps the column's `ON UPDATE current_timestamp()` from
  restamping the pharmacy.)

  A stranded `555` number is harmless (no fax can reach it) and a later run
  simply restores it unchanged; the repair is for the dataset's fidelity.
- **Consultation signature submission owns its test requests.** Its missing-stamp
  create scenario supplies the unsigned request for update and preview. Cleanup
  removes uniquely marked requests, dependent rows and their linked signatures;
  existing consultations are untouched. Set `CONSULT_APPLICATION_TEMP_DIR` to
  the installed JVM's `java.io.tmpdir/carlos-temp` to clean generated preview
  PDFs by exact returned content and recorded file identity. It preserves
  preexisting files and rejects files changed after capture.
- **Inbox acknowledgement checks restore their review state.** Preview,
  boundary-resync and rapid-review checks restore the original routing rows for
  the acknowledged lab and older versions, verify status/comment/timestamp,
  and remove only routes inserted by the test. They require `MYSQL_*` access
  and results assigned to a real provider; unassigned provider-zero sources
  are skipped before mutation because acknowledgement archives/deletes them.
- `eform-consultation-acceptance` skips its stored image-layer template probe
  (with a `[skip]` note) unless `LIBRARY_EFORM_NAME` names a form that exists
  in the library; the main acceptance workflow runs regardless. The default is
  `Signature trick`. For a different genuine imported form, such as
  `Regional Community Pain - Self Referral` from the original corpus ZIP,
  set its exact stored name. The check uses Chromium's DOMParser to read the
  manager editor's decoded template and derive the literal `${oscar_image_path}`
  filenames of its unique `BGImage1` and `BGImage2` elements. Both runtime images
  must match those exact filenames on the local `displayImage` endpoint, decode
  at more than 100 pixels in each dimension, and have successful image responses.
  Missing, duplicate, substituted or broken backgrounds fail; renaming assets
  to match a different library's filenames is unnecessary. Import original ZIPs
  through the production eForm import UI, preserving their HTML and images.
- `eform-corpus-soak-playwright-checks.js` additionally needs a corpus
  directory (see `docs/eform-corpus-soak-method.md`) and is not part of the
  standard pass.
- **DrugRef refreshes can remove legacy AHFS names.** The allergy browser check uses
  `AMOXICILLIN` (typed) and `CLARITHROMYCIN` (free text), which are present in both
  the demo reference and the current DPD extract. It requires both recording paths
  to produce confirmed warnings; it no longer substitutes an arbitrary search
  result or skips the typed warning. Also run with
  `ALLERGY_CUSTOM_ALLERGEN=PWUNKNOWNALRG ALLERGY_EXPECT_UNCHECKED=true` to require
  an explicit `Not checked` notice for an unresolved allergy. Service failures and
  malformed responses must remain visibly incomplete, never look like a negative check.
  The check also opens another patient in the same browser session and rechecks the
  original tab. `ALLERGY_OTHER_DEMOGRAPHIC_NO` defaults to patient 1 (patient 2 when
  the primary fixture is patient 1); it must name a different existing demo patient.

- **The HRM PDF marker belongs to a specific report.**
  `eform-rtl-attachment-pdf-playwright-checks.js` defaults to `RTL_HRM_DOCUMENT_NO=1`
  and `RTL_HRM_TEXT_MARKER=SEED-HRM-ATTACHMENT-MARKER`. Override both together for
  another fixture; the first listed report can change when missing demo files are restored.

- **`allergy-rx-alert-playwright-checks.js` cleans up both allergies it records.**
  Each run uses cryptographically unique reaction markers and, in `finally`,
  inactivates every active row carrying one of those exact markers through the
  product's supported UI path. Rows remain archived because that is the allergy
  list's normal audit-preserving semantics, but repeat runs do not accumulate
  active clinical data. SIGINT/SIGTERM sent to the Node runner PID stop new
  fixture writes, allow the current submit to settle, and run that same cleanup
  before closing Chromium, exiting with code 130/143. The loop uses
  `timeout --foreground` to target the runner; signalling the browser or its
  process group directly can prevent browser-based cleanup. Shutdown has a
  three-minute grace deadline; a hung request,
  cleanup failure, SIGKILL, or host panic can still leave a row. A timeout does
  not prove that the server abandoned a pending write. In these cases,
  clear only those generated markers on a disposable demo box with
  `UPDATE allergies SET archived=1 WHERE archived=0 AND (reaction LIKE 'Rash typed check %' OR reaction LIKE 'Rash free-text check %');`
  Run it on a **loopback** `BASE_URL`: like `billing-on-third-party`, it relaxes
  certificate verification only for loopback, so a host opted in with
  `ALLOW_NON_LOCAL_BASE_URL` must present a certificate the browser trusts.
  It is also the one script whose failure can mean the OTHER package is stale:
  the alert half runs through DrugRef, so a build whose `debian/drugref.pin`
  predates the free-text (typeCode 0) allergy branch fails part 3 with an empty
  warnings array while CARLOS itself is correct.
- **`eform-rtl-print-pdf-playwright-checks.js` must be run through `:443`** too. It
  drives the Rich Text Letter the way a clinician does (Preventions, Download,
  the form's PDF and "Submit & PDF" buttons — the latter must auto-close the window
  after the download — toolbar Print, "Submit & Print", a clinic template) and
  verifies real PDF bytes come back from the render browser. One of the defects
  it pins exists only behind the WAF: CRS 932100 scored the letter's own prose
  in `ARGS:Letter` and answered the save with a 403 (package exclusion 1045).
- **`eform-admin-crud-playwright-checks.js` must be run through `:443`.** It
  covers the eForm administration create/edit/delete round trip, and one of the
  three defects it pins (the CRS block on the editor's `ARGS:formHtml`, rule
  1050) exists *only* behind the WAF — against bare Tomcat the check still
  passes on the CSRF and persistence assertions while silently no longer
  covering the failure it was written for. It warns on stdout when `BASE_URL`
  is not HTTPS. It creates its own timestamped probe eForm and deletes only
  that one; a failing run leaves the probe behind on purpose, so clear strays
  with `UPDATE eform SET status=0 WHERE form_name LIKE 'Playwright Admin CRUD %';`.
- **`echart-print-playwright-checks.js` must be run through `:443`.** It is the
  guard for package exclusion 1010, and like 1045/1050 the defect it pins exists
  *only* behind the WAF: the chart print POSTs the whole encounter form, so CRS
  scored the clinician's own note prose in `ARGS:caseNote_note` and answered
  every print with a 403 — "the chart print button gives a 403 no matter what
  you choose to print" on 2026.08.0-alpha11. Each of its eight note bodies is a
  phrase measured to trip a different CRS family, the pasted-PACS-link body
  included now that 1010 also unhooks attack-rfi; against bare Tomcat they are
  just ordinary notes and the check degrades to covering the print path itself.
  It types into the open encounter note but never saves it as a note; the
  chart's own 5-second draft autosave still posts what it typed as the
  patient's draft, so before it opens the chart it applies the same
  synthetic-patient gate as the free-text check (`FAKE-`/`PLAYWRIGHT-` name
  prefix on the patient), and it reads the note before its first print and, when
  the prints are done, puts that text back and either writes it back over the
  draft (a clinician's restored draft) or deletes the draft through the page's
  cancel path (a fresh note). The patient is a FAKE one the check creates and
  removes by key (`lib/owned-patient.js`); it used to be demo patient 1, whose own
  stored draft was taken for "a fresh note" and deleted on every run, and
  `ECHART_DEMOGRAPHIC_NO` and `ECHART_ALLOW_NON_SYNTHETIC_PATIENT` no longer exist.
  Because of that write, its `BASE_URL` guard is
  the same as the free-text check's: loopback only unless
  `ALLOW_NON_LOCAL_BASE_URL=true`, a non-loopback target must be HTTPS, and
  like `billing-on-third-party` it relaxes certificate verification only for
  loopback, so an opted-in host must present a certificate the browser trusts.
  The two dimensions run in sequence rather than as a matrix -- each body once,
  then each selection with the worst-case body, 15 prints in all -- because the
  403 rides on the note in the serialized form, not on any print checkbox.
  Every draft autosave must succeed, including after earlier prints. A 409
  indicates a lost note lock and fails the check, as does a 403. Restoring an
  existing draft during cleanup must also succeed. Each print
  must come back as a download whose bytes start with `%PDF-` and run to at
  least 1 KB: the action sets `application/pdf` before it generates, so the
  Content-Type alone would pass a truncated body. It also waits, per note
  body, for the chart's draft autosave carrying that body, so its `ARGS:note`
  coverage is a POST it observed rather than a timer it assumed; and like
  `echart-playwright-checks.js` it flags whether any response carried the
  nginx `Server` header, warning when none did and failing when
  `EXPECT_FRONT_DOOR=true` is set, so a run against bare Tomcat cannot be
  mistaken for a WAF result. Two things it found on the package are worth
  knowing when reading its output. Printing used to stop the chart's draft
  autosave (the print's form submit fires page-hide, which released the note
  lock; every later autosave answered 409): the chart now holds the lock across
  a print, and the check's per-body autosave status shows 200 throughout on a
  fixed build. And a run that aborts mid-way (a 502, a crash) leaves this
  provider's note lock behind, so the next open of the chart raises the
  "edit this note in another window ... continue?" prompt; the check accepts it
  as a clinician would and lists it under `Notices` rather than failing, so a
  rerun needs no manual `casemgmt_note_lock` cleanup.
- **`clinical-freetext-playwright-checks.js` must be run through `:443`.** It is
  the browser guard for the survey block (exclusions 1100-1199, the clinician
  free text OUTSIDE the eChart), driven through the two rules with the most
  prose: 1100, the consultation request, and 1131, the demographic master
  record. It opens each page, serialises the real form (hidden fields and the
  injected CSRF token included), and replays that body once per prose phrase
  with only the free-text fields swapped — clicking through each form's own
  required-field JS seven times would measure that validation rather than the
  WAF. Its corpus deliberately carries no HTML markup: the survey block keeps
  the CRS XSS family on (pinned by `ClinicalProseWafExclusionRegressionTest`),
  so a `<span>` pasted into a referral is expected to 403 there, and a phrase
  that carried one would fail the check against a correct rule set.
  Both replays are real saves, and the check treats that as its own problem to
  contain rather than the operator's. Its `BASE_URL` guard admits only loopback
  and refuses anything else — a private LAN address, `host.docker.internal` and
  the compose name `carlos` included — unless `ALLOW_NON_LOCAL_BASE_URL=true` is
  set deliberately, and even then a plain-http target is refused because the
  login would send credentials in cleartext; but loopback bounds the host, not
  the data, and a local
  install can hold real patient records. So before its first write it opens the
  master record of the patient and refuses to run unless the first or last name
  carries the synthetic-data prefix the demo dataset writes on every person name
  (`FAKE-`, see `.devcontainer/db/scripts/demo-name-sanitization.sql`) or the
  `PLAYWRIGHT-` prefix the fixture-owning checks use; the patient is a FAKE one
  the check creates (`lib/owned-patient.js`, last name a `FAKE-PW` run marker), so
  it always carries one. `CLINICAL_DEMOGRAPHIC_NO` and
  `CLINICAL_ALLOW_NON_SYNTHETIC_PATIENT` no longer exist: the check used to run on
  demo patient 1, and a Master Record save is not a round trip (it also rewrites
  the record's province and newsletter codes and files a `demographicArchive`
  row), so putting the Alert and Notes back could never put that record back. It
  writes the corpus, each phrase stamped `(Playwright clinical-freetext run
  <epoch>)`, into the patient's Alert/Notes and replays the original body at the
  end. **The two workflows write different things, measured on a packaged
  install:** the demographic save runs in place (a seven-phrase run leaves eight
  `demographicArchive` rows for the patient, the replays plus the restore),
  while the consultation replay **files a new request per phrase** -- seven
  `consultationRequests` rows for the patient per run, each with the phrase
  and the run stamp in its `reason` -- and the check requires the application's
  confirmation redirect back for every one of them. A 200 on that route is the
  form re-rendered with its error alert, which is how the blank-consultant save
  defect fixed in #3623 presented (the front door accepted the prose; the
  application then threw and stored nothing), so the check reports it as a
  failure and points at the application log. There is no delete route for a
  consultation request, so the check deletes them with the rest of the patient's
  rows (their extension, document and signature rows included) by the owned
  patient's key and asserts them gone; the stamp-keyed cleanup SQL this paragraph
  used to carry is no longer needed. A patient that was never saved through the
  Master Record form has no `demographicExt` rows, so the form carries empty
  extension ids and every replay of the same stale body would INSERT them again
  (HTTP 500, the `uk_demo_ext_single_value` defect `concurrency-demographic-ext-insert`
  pins); the check therefore saves the owned patient once, unchanged, and
  re-opens the form before it captures the body.
  After each workflow's replays it re-opens that page and requires
  its free-text control to render again, because a session that lapsed mid-run
  would answer every replay with an opaque redirect indistinguishable from a
  save. Like
  `echart-print`, it relaxes certificate verification only for loopback, so such
  a target must present a certificate the browser trusts.
  `CLINICAL_CONSULT_SERVICE_ID` (default `1`) names the other record it
  assumes; override it if the install's `consultationServices` table does not
  start at 1. Against bare
  Tomcat the phrases are ordinary notes and the check degrades to guarding the
  two save paths. It flags the packaged front door the same way as the
  eChart checks (nginx `Server` header; warning when absent, failure with
  `EXPECT_FRONT_DOOR=true`), so a loopback run against bare Tomcat is never
  mistaken for coverage of 1100/1131.
- **`login-failure-host-header-playwright-checks.js` must be run through `:443`.**
  It fetches `/loginfailed` twice over a raw socket, once with the real `Host`
  and once with an attacker-controlled one, and requires the two bodies to be
  byte-identical; it then parses the page in the browser and requires no
  `<base>` element, `document.baseURI` still equal to the page's own URL, the
  favicon and `global.js` resolved under the servlet context path, and the
  `errormsg` still rendered HTML-encoded. Going straight to Tomcat on
  `127.0.0.1:18080` skips nginx, so it cannot see a front-door rewrite
  re-introducing a Host-derived `<base href>` — the construct this pins. Its
  default `BASE_URL` is bare Tomcat, so it says which layer it actually covered
  rather than letting a standalone run read as full coverage: no nginx `Server`
  header on the response prints a WARNING and stamps the PASS line accordingly,
  and `EXPECT_FRONT_DOOR=true` makes that absence a failure — the same signal
  and spelling as the eChart and clinical-freetext checks. Like `echart-print`,
  it relaxes certificate verification only for loopback, so a non-loopback
  target opted in through `ALLOW_NON_LOCAL_BASE_URL` must present a certificate
  the runtime trusts, and a plain-`http` non-loopback `BASE_URL` is refused
  outright — over cleartext there is no certificate for either bound to act on.
  Without those an on-path attacker would supply both halves of its
  byte-for-byte comparison and every assertion would pass vacuously. It is pre-auth and read-only (every request is a GET; no login, no
  fixture, no database access), so it needs no credentials and leaves nothing
  behind. A front door that answers 400/421 to the spoofed `Host` is reported on
  stdout and treated as a pass: the bad value never reached the application, and
  the DOM assertions still run against the legitimate `Host`. That excuse is
  narrow on purpose — it needs the nginx `Server` header **on that same spoofed
  response** *and* one of those two statuses, since nginx may serve the
  legitimate request while the spoofed one reaches a different upstream that
  answers 400/421 itself. Any other difference between the two responses, an
  application-generated 404 or 500 included, is the application answering
  differently because of the `Host` header, which is the defect under test, so
  the check asserts on it (status first, then the bodies) instead of excusing
  it.
- **`forwarded-port-base-href-playwright-checks.js` must be run through `:443`.**
  It stands in for a clinic that publishes the front door through a router
  port-forward (2026.08.0-beta10: an external `:8497` mapped to the host's
  `:443`). nginx then forwards its own `X-Forwarded-Port`, so Tomcat's idea of
  the origin names `:443` while the browser is on `:8497`, and a `<base href>`
  built from the request's scheme, host and port is refused by CSP
  `base-uri 'self'`; every relative link then resolved against the page's own
  directory (Customize Measurements' View Mapping opened
  `/carlos/encounter/oscarMeasurements/encounter/oscarMeasurements/ViewViewMeasurementMap`,
  a 404). The check puts an opaque TCP relay on an ephemeral loopback port in
  front of `BASE_URL`, signs in through it, opens every Customize Measurements
  link and a sample of other formerly affected view pages, and requires each to
  answer 200 with `document.baseURI` on the relay's origin and no base-uri
  violation in the console. The OAuth endpoints (Administration > API clients)
  and the lab upload URL (key manager) must be shown on the relay's origin
  too: they are addresses to copy into another system. Through bare Tomcat the browser's `Host` already
  carries the relay's port, so the check fails rather than passing vacuously
  when no response carries the nginx `Server` header. It is read-only (GETs of
  view pages, no fixture). `JspBaseHrefPolicyUnitTest` is the source-level guard
  for the same rule: no page builds a URL from the request's scheme, host or
  port.
- **`echart-playwright-checks.js` allows 90 seconds for note pagination to settle.**
  The chart loads 20 entries per one-second poll, including eForms and other
  chart entries as well as encounter notes. A populated fixture can legitimately
  need more than 30 seconds. `ECHART_NOTES_POLL_TIMEOUT_MS` accepts 5000–240000
  milliseconds for an intentionally larger fixture; the check still requires
  four quiet seconds and a cleared loading indicator, and fails continuous
  pagination at the configured deadline. The fixture is the check's own: a FAKE
  patient seeded with 45 signed notes (two older batches page in above the reader's
  note) and removed by key, with a zero-count assertion on every chart table. The
  check no longer opens a demo patient, and `ECHART_DEMOGRAPHIC_NO` and
  `ECHART_SEARCH_TERM` are gone; its env is `ECHART_NOTES_POLL_TIMEOUT_MS`,
  `ECHART_SCREENSHOT_DIR` and `EXPECT_FRONT_DOOR`.
- **`echart-new-patient-notes-playwright-checks.js` builds its own fixture** —
  it creates a `PLAYWRIGHT-EC-<timestamp>` patient, books an appointment for
  them, and opens the eChart from that appointment, which is the path the
  notes-pagination loop was reported on. It deletes the patient, the
  appointment and the note lock in its `finally`, including after a failure, so
  repeat runs stay clean. A run killed mid-flight (SIGINT/SIGKILL) skips that
  `finally`; identify and remove any stray with

  ```sql
  SELECT demographic_no, last_name FROM demographic WHERE last_name LIKE 'PLAYWRIGHT-EC-%';
  DELETE a, l, adm, arch, d
    FROM demographic d
    LEFT JOIN appointment a        ON a.demographic_no   = d.demographic_no
    LEFT JOIN casemgmt_note_lock l ON l.demographic_no   = d.demographic_no
    LEFT JOIN admission adm        ON adm.client_id      = d.demographic_no
    LEFT JOIN demographicArchive arch ON arch.demographic_no = d.demographic_no
   WHERE d.last_name LIKE 'PLAYWRIGHT-EC-%';
  ```

  It shrinks the notes wrapper in the browser before watching the poll: the
  pagination only fires when that pane overflows and sits at the top, which a
  tall headless window never reproduces on its own.
- **`error-sanitization-playwright-checks.js` validates the former error probes as
  controlled 400 responses**, through `:443`. Missing/malformed satellite-clinic
  addresses and invalid schedule-count dates must return 400 without reflecting
  input, leaking stack traces, or producing a download. A redirect, 401/403, or
  sanitized 500 is a failure. These routes no longer provide reliable 5xx probes.
  Deterministic 5xx replacement is covered by
  `ResponseSanitizationFilterTomcatIntegrationTest` using test-only servlets under
  real embedded Tomcat: HTML exceptions/stack traces, clean partial JSON/XML
  `/ws` errors, exact success/400 controls, and disabled-filter negative controls.
  These fixtures are not packaged in the application. Run the Java test alongside
  the browser smoke check; a browser pass alone does not prove 5xx replacement.

### Missing validation prerequisites

The validation image pins `axe-core@4.14.0` with Playwright. Without axe the
accessibility check skips before SQL/browser setup. The wrapper exports
`CARLOS_DISPOSABLE_VM=true EXCLUSIVE=1` for its disposable single-session run;
without those gates the clinic-wide heartbeat check skips before fixture writes.
Schedule Setting owns its provider fixture and requires no `TEST_SCHEDULE_PROVIDER`.

Annotation's fax handoff requires an active account available to the provider;
without one it reports SKIP, never PASS. Earlier annotation failures and cleanup
failures remain fatal. Prepare an owned UI-only account to exercise that handoff;
the check does not send a fax. CDS import checks similarly report SKIP when the
approved import feature/source is not registered (or `xmllint` is absent), while
transport, import, schema-validation and cleanup errors remain failures. A full
coverage run must provide these prerequisites; SKIP is not runtime acceptance.

### TLS verification for the browser checks (issue #3598)

Every browser context in `scripts/` takes its certificate policy from
`shouldIgnoreHttpsErrors()` in `scripts/lib/playwright-harness.js`. Certificate
errors are ignored only when `BASE_URL` is loopback or RFC1918 (the installer's
self-signed certificate). `ALLOW_NON_LOCAL_BASE_URL=true` lets a check *reach* a
remote host but does **not** relax certificate verification. To run against a
remote host that presents a self-signed certificate, also set
`ALLOW_UNVERIFIED_TLS=true`; `TEST_USER`, `TEST_PASSWORD` and `TEST_PIN` are then
sent to a host whose identity the browser did not verify. Without it, a
certificate failure stops with a message naming that variable.
`scripts/tls-verification-policy.test.js` fails the build if a check hardcodes
`ignoreHTTPSErrors: true`.

### Server-log audit

A check can pass while the server threw behind it: an AJAX fragment that failed
inside a catch, a 500 on a request no assertion read, an include of a JSP that
no longer exists. Note the time before the suite starts, then run the audit
after it, as root on the VM:

```bash
SUITE_START="$(date -u '+%Y-%m-%d %H:%M:%S UTC')"   # before the first check
# ... run the suite ...
scripts/deb-server-log-audit.sh --since "$SUITE_START"
```

`deb-docker-validation.sh` writes the same value as `CARLOS_LOG_AUDIT_SINCE`, which
the audit uses when `--since` is not given.

It reduces every ERROR, FATAL and SEVERE event in the `carlos-emr` journal and
Tomcat's catalina log to a signature (logger, source location, first CARLOS
stack frame, exception classes, and the request path where one is logged) and
fails on any signature `scripts/lib/server-log-baseline.tsv` does not explain.
A request path keeps no query string, and every all-digit segment reads `{n}`.
Message text is never printed unless `--show-messages` is given, because log
messages can carry patient data. The baseline explains three kinds of event,
each entry citing the check, the issue or the findings-log row behind it:

- errors the suite provokes on purpose (the malformed lab uploads, the refusal and rollback probes, the tokenless CSRF
  replays);
- the validation environment (no internet, a page closed mid-download, a fixture
  patient deleted while the chart is still loading, a service restart);
- recorded defects (findings 137, 138, 139, 141, 142 and 144), so that a new
  error stands out from the ones already recorded.

The initial inbound fax outage ERROR from `FaxImporter.recordPollFailure` is deliberately
absent from the baseline: it signals a real provider or client-setup failure. The
`fax-configure` check restores its unreachable `fax_config` account about a second after
the save (`scripts/lib/fax-config-state.js`). One initial-outage ERROR within seconds of
that check can be the narrow race with the scheduler's first cycle (3 s after the save
that starts it); verify its account and timing before explaining it. Repeated ERRORs
mean distinct outage streaks or unexpected failures, not the normal retry cadence.
Inbound polling backs off from one minute to one hour; after reaching the cap, failed
hourly retries log WARN with the consecutive failure count. Use `--include-warn` when
checking persistent outages. Recovery logs one WARN. `--residue-audit` checks whether the
fixture account was restored. Finding 180 records the original missing-backoff defect;
#6016 tracks the later outage-visibility regression.

An entry that names neither a stack frame nor an exception is pinned to its exact
source line, because one class can log many different failures by name alone.
Catalina's own SEVERE lines are never explained wholesale: a JSP include failure the
page swallows is recorded only there.

CSRFGuard logs no request path and sees every CARLOS user as anonymous, so the
audit cannot tell a deliberate CSRF probe from a page that lost its token; that
shows up as the check that drives the page failing. Every baseline entry must
match a signature in `scripts/fixtures/server-log-signatures-2026.08.txt` (the
signatures the 2026.08.0~alpha19 run printed, plus any added later and marked "Added with"
in the file: one, for the path-in-name Delete Selected refusal that `mcedt-mailbox-outbox`
provokes on the same alpha19 install), and the test also pins that the defects still
unexplained on that run stay unexplained. Never add a baseline entry to make an
audit pass: an unexplained ERROR is a finding first.

### Server-log PHI scan

The audit reads only ERROR, FATAL and SEVERE events and never prints message text, so
patient data written at INFO, WARN or DEBUG is invisible to it (findings 141 and 144
were caught by luck). `scripts/deb-server-log-phi-scan.sh` looks for the data the suite
plants, at every level, over the same window:

```bash
scripts/deb-server-log-phi-scan.sh --since "$SUITE_START" \
    --hin "$PHI_FIXTURE_HIN" --marker 'a-short-unique-token'
```

It searches the `carlos-emr` journal (all priorities) and Tomcat's `catalina.*.log` for
the harness markers (`FAKE-PW<hex>` and the throwaway logins `FAKEPW<hex>`, built in),
for each `--hin` (also as `NNNN NNN NNN` and `NNNN-NNN-NNN`; or
`$CARLOS_LOG_PHI_SCAN_HINS`) and for each `--marker` (or `$CARLOS_LOG_PHI_SCAN_MARKERS`).
`--only-given` drops the built-in prefixes, for a check that scans just its own fixture
(`phi-in-error-pages` does this over its own window).

It prints the source, level, logger or class, the needle class (`marker` or `hin`) and
two counts per hit, never the needle or the line, and exits 1 on any match, 2 on a usage
error, a `journalctl` failure, or when the journal gave no line in the window (a wrong unit
reads nothing, and Tomcat's logs alone do not make a scan). Only a known log level and a
dotted Java name count as an event header; a message line that merely looks like one is
treated as a continuation, so no word of a log line is ever printed. A matching stack-trace line is attributed to the event above it, so
the logger named is the one that logged the exception. Not scanned: the nginx and
ModSecurity logs (the WAF audit log keeps blocked bodies by design) and Tomcat's access
log (path only, no query string).

It finds only what a check planted, and the HIN is chosen by the check: pass the same
value to the check (`PHI_FIXTURE_HIN`, 10 digits) and to `--hin`. A defect that logs only
short text, such as finding 144 (an instruction shorter than six characters), needs a
check that types a unique short token and a `--marker` for it (4 characters or more); the
Rx favourite flow logs `null` there, not the instruction, so the scan reports nothing for
144 today. Findings 141 (`log.LogAction`) and 204 (`dispatcher.Dispatcher`) are reported.

## 7. Exercise the upgrade path

Re-installing the same (or a newer) package pair over the live install is the
upgrade path — schema migrates before the service restarts:

```bash
lxc exec carlos-test -- bash -c '
  export DEBIAN_FRONTEND=noninteractive
  apt-get install -y --reinstall --no-remove /root/carlos-emr_*_amd64.deb \
      /root/carlos-emr-drugref_*_all.deb \
      /root/carlos-ctl_*_all.deb'
lxc exec carlos-test -- carlos-ctl check   # expect the same all-OK, with any
                                           # new migrations counted in flyway_schema_history
```

Two things a same-day rebuild does NOT do for you, both met while validating
#3623. First, `apt-get install --reinstall` of the same version replaces the
files but, with `policy-rc.d` denying starts in the container, leaves the
already-running JVM alone: run `carlos-ctl restart` (or check
`systemctl show carlos-emr -p ExecMainStartTimestamp`) before believing that
what you are exercising is the build you just installed. Second, the package is
built reproducibly, so every shipped file carries the changelog entry's date
as its mtime; Tomcat decides whether to recompile a JSP by comparing that mtime
with the one it recorded at the last compile, and two builds from the same
changelog entry carry the same date, so an edited JSP keeps serving its
previous compiled form. `touch` the JSPs you changed under
`/usr/share/carlos-emr/webapp/carlos/WEB-INF/jsp/` (or clear
`/var/lib/carlos-emr/catalina/work/Catalina/localhost/carlos/`) and Tomcat
recompiles them on the next request. Neither applies to a real upgrade, whose
changelog entry carries a new date.

## Diagnosing failures

**Fax recovery safety.** A lost response or a database commit-acknowledgement
error is an unknown fax outcome, not proof that transmission failed. The page
disables resend and encounter paste and retains captured text for verification.
Once persistence has been attempted, prepared fax files are retained because a
committed job may already be using them. Check the fax outbox and have an
administrator reconcile the job/audit record before sending again or removing
any retained files. Only failures proven to occur before persistence clean up
their owned files automatically. A historical reprint must remain ineligible
for ordinary Print and Paste after any signature event or recovery.

**A "timed-out" save with a clean application log usually means the WAF ate the
request.** A ModSecurity block returns nginx's 403 page and the request **never
reaches Tomcat**, so it appears in `/var/log/nginx/access.log` and in
`/var/log/carlos-emr/modsec/modsec_audit.log` (JSON, one transaction per line —
the matched rule ids, the argument, and the matched bytes are all in
`messages[].details`) but not in Tomcat's access log. `carlos-ctl waf tail`
prints the same signal live. Package-shipped exclusions live in
`debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`
(ids 1000–1999); site exclusions belong in the operator-owned
`local-exclusions-*.conf` files (ids 5000–5999).

**Schema is validated at boot — do not hand-apply migrations the deployed WAR
does not ship.** The package configures `carlos.flyway.onBoot=validate`: a
database *ahead* of the WAR fails validation and the application refuses to
start on its next restart. Land the migration in the tree, rebuild the
packages, and let the reinstall apply it.

**Hot-validating a one-file fix without a full package rebuild.** JSPs can be
pushed straight into the exploded webapp
(`/usr/share/carlos-emr/webapp/carlos/…`) — Tomcat recompiles them on the next
request. A single Java class can be compiled against the exploded WAR and
dropped in, followed by `carlos-ctl restart`:

```bash
W=target/carlos-*-SNAPSHOT/WEB-INF
javac -nowarn -cp "$W/classes:$W/lib/*:/usr/share/java/tomcat11-servlet-api.jar:/usr/share/java/tomcat11-el-api.jar:/usr/share/java/tomcat11-jsp-api.jar:$HOME/.m2/repository/com/github/spotbugs/spotbugs-annotations/4.10.2/spotbugs-annotations-4.10.2.jar" \
      -d /tmp/classout path/to/The2Action.java
lxc file push /tmp/classout/.../The2Action.class \
  carlos-test/usr/share/carlos-emr/webapp/carlos/WEB-INF/classes/.../The2Action.class
lxc exec carlos-test -- carlos-ctl restart
```

This is a validation shortcut only — the fix is not real until it survives a
full `dpkg-buildpackage` + reinstall cycle.

**Caches can make direct-SQL fixtures invisible.** `getActiveProviders()` is
`@Cacheable` (`ACTIVE_PROVIDERS`, 5-minute TTL) and only
`saveProvider()`/`updateProvider()` evict it — a provider INSERTed behind the
app's back stays missing from admin dropdowns until the TTL expires. Prefer
driving the app's own UI (as `add-login-account-playwright-checks.js` does) or
restart after seeding.

**Known demo-data sharp edges** (handled by the steps above, listed for when a
check fails anyway): the filtered demo snapshot carries `casemgmt_note_link`
rows whose TICKLER target no longer exists (new ticklers reuse those ids and
"inherit" orphaned notes — `tickler-note-dialog` skips any fixture tickler whose
id already has a note link older than the run, and the tickler cleanup never
deletes those inherited links, #4409); the HRM
parser logs `FileNotFoundException` for lab files the dump references but does
not ship (cosmetic); the Rich Text Letter page logs a 404 + MIME-refusal
console error for `displayImage.do?imagefile=stamps.js` only on an install with
no `stamps.js` in the eForm images directory (`EFormAssetDeployer` seeds a
comment-only placeholder once and never overwrites a clinic's own, so this
means the placeholder was removed; the editor works without it); and
`consultationRequests.providerNo`/`urgency`/`status` are nullable in the
SCHEMA but always populated in the dump — regressions on the null path have
been 500s in the past, so exercise it by nulling a row explicitly
(`UPDATE consultationRequests SET providerNo=NULL, urgency=NULL WHERE
requestId=<id>;`) rather than assuming the dump provides one.

### Demo HRM report files

The demo package includes synthetic HRM XML for all 41 report filenames in the
snapshot, plus `demo-hrm-diagnostic-imaging.xml` for the attachment PDF check.
The legacy `.xml.<timestamp>` filenames are intentional: existing demo installs
can rerun `carlos-ctl demo-data` to bootstrap missing files even when the SQL
completion marker already exists. Both Debian and devcontainer bootstraps leave
existing documents untouched. These files contain invented, explicitly labelled
reports for the FAKE patients; they do not reproduce the old reports' content.

### Upgrade path: alpha11 packages -> alpha12 packages

Reviewed and exercised on 2026-09-13: a controlled in-place `apt-get install` of
the three `2026.09.0~snapshot22` packages over a `2026.09.0~snapshot19` install
(Ubuntu 26.04 container, demo dataset, first-login reset already done so the
operator's own password was in place). Two repo scripts make it repeatable:
`scripts/deb-upgrade-baseline.sh` (a key=value snapshot: package versions,
Flyway history, clinical row counts, config/TLS hashes, sentinels, the admin
hash, build tag) taken before and after, and `scripts/deb-upgrade-verify.sh`,
which diffs the two and asserts the contract below. Both are counts, hashes and
flags only; no PHI leaves the host.

For current installations, select the actual database and administrator with
`DB_NAME` and `ADMIN_USER` (defaults: `carlos` and `carlosdoc`). `MYSQL_SOCKET`
optionally selects a nondefault local socket. Queries ignore MariaDB client
option files and explicitly use the local socket, so an inherited `force`
option cannot hide SQL errors. Database names must start with an
ASCII letter or underscore and contain only letters, digits and underscores,
up to 64 characters. Administrator names are encoded as UTF-8 SQL hex literals;
quotes and backslashes do not become SQL syntax. SQL failures and absent or
ambiguous administrator rows abort the snapshot, and the verifier rejects an
incomplete snapshot, failed health check, or nonzero `UPGRADE_RC` recorded in
the upgrade log. PRE and POST must be different files. The split matrix stops
when snapshot capture or verification fails, including errors before any
assertions can be printed.
For a genuinely fresh split-matrix install, supply `PRESPLIT_DRUGREF` and
`SPLIT_DRUGREF` with the matching DrugRef package paths when the main package
depends on them; the paths are included in the corresponding apt transactions.
`TRANSITIONAL_PRESPLIT` and `TRANSITIONAL_SPLIT` independently select the matching
renderer packages. Each variable accepts one archive path, including spaces.

```bash
umask 077
export DB_NAME=clinic_on ADMIN_USER=operator
# export MYSQL_SOCKET=/run/mysqld/mysqld.sock
bash scripts/deb-upgrade-baseline.sh > /root/baseline-before.txt
# Perform the intended package upgrade, retaining its log.
PRE=/root/baseline-before.txt POST=/root/baseline-after.txt \
  EXPECT_FLYWAY=32 EXPECT_NEW='1.0.40' \
  EXPECT_TAG='build.number=2026.08.0~alpha16' \
  UPGRADE_LOG=/root/upgrade.log bash scripts/deb-upgrade-verify.sh
```

Set the expected count, migration delta and build stamp for the actual package
pair and province. The verifier's historical defaults still describe the
alpha11-to-alpha12 run below. For a same-package reinstall, capture a fresh
baseline immediately beforehand, set `EXPECT_NEW=''` and use the existing
successful Flyway count; this proves reconfiguration preserves state, not a
new migration. `FRONT_URL` defaults to `https://127.0.0.1/carlos/` and all HTTP
probes have timeouts. Alternate fixtures may override `CARLOS_ETC_DIR`,
`CARLOS_STATE_DIR` and `CARLOS_SHARE_DIR` without changing production defaults.
For an application configured with a custom `DOCUMENT_DIR`, set `DOC_DIR` to
that existing absolute directory; its default is
`$CARLOS_STATE_DIR/CarlosDocument/carlos/document`. Snapshot file counts and
missing-document checks both use this selected directory.
Legacy HTML/link documents may store their body in `document.docxml` without a
physical file. Verification accepts that fallback only when it is nonempty
under the application's Java `String.trim()` rules; it queries only a boolean
eligibility flag and never exports the stored HTML body. Documents with neither
a file nor a usable inline body still fail verification.

Current snapshots identify themselves as `baseline.format=2`. The existing
`admin.hash` and `admin.pin` keys now contain SHA-256 digests of their credential
fields, not the password authentication hash or a PIN prefix, and credential
fields are excluded from printed diffs. Capture both snapshots with the current
helper: the verifier rejects legacy snapshots rather than comparing different
representations or exposing old credential fields. Keep snapshots root-private.

What the review established, from the maintainer scripts and the run:

- **Migrations.** The a11 package ships 23 Flyway migration *files*, a12 ships 27.
  Files and applied rows are different numbers and it is worth keeping them apart:
  the BC-only files never apply to an Ontario install, so this ON host went from
  **19 applied rows to 23**, which is what `EXPECT_FLYWAY` in
  `deb-upgrade-verify.sh` counts. The delta is exactly `V1.0.20`, `V1.0.21`,
  `V1.0.22` (common) and `V1.0.23` (on);
  nothing was removed and every shared file is byte-identical, so `validate`
  passes and `carlos-ctl db-migrate` applies the four (`applied 4 migration(s);
  schema is at 1.0.23`). `V1.0.23` is demo-guarded: it activated the 257 seeded
  consultation services here because every demographic is a FAKE- patient; on a
  configured clinical install it leaves the catalogue for an administrator.
- **Credentials.** `carlos-ctl bootstrap-admin` runs on every configure but only
  resets an account still carrying the *published* seeded hash, so the upgrade
  logged `nothing to reset` and the operator's password hash, PIN and
  `forcePasswordReset` were unchanged.
- **Configuration.** `carlos-emr.env`, `carlos.properties`, `backup.env`, the
  self-signed certificate, province, timezone and DB name were byte-identical
  before and after (`FRESH_ENV=0` on an upgrade; the sentinel-guarded one-time
  migrations had already run on a11). `prerm` is a no-op on `upgrade`, and every
  destructive `postrm` action is gated to `purge`, which still keeps the clinical
  record.
- **Data.** Every clinical table's row count was preserved and every stored
  document's file is still present. The store *grew* from 21 to 62 files: a12
  ships the synthetic HRM report files that end the `HRMReportParser: File Not
  Found` errors, and `carlos-ctl demo-data` is additive. One consequence to
  know: `demo-data` detects an already-loaded dataset and leaves it alone, so a
  seed-data correction in a12 (the prescription `digital_signature_id` fix)
  reaches **fresh** a12 installs only; an upgraded demo/dev install keeps its
  a11 rows. Production holds no demo rows, so this is a dev/demo note.
- **Service.** The unit came back `active` with `NRestarts=0`, `carlos-ctl
  check` reported all checks passed, and the About page carries the new build
  tag `2026.08.0-alpha12-SNAPSHOT (carlos-emr-deb 2026.09.0~snapshot22)` — the
  packaged WAR is stamped even when supplied prebuilt via `CARLOS_WAR=`.
- **Compiled JSPs.** The a12 launcher (`/usr/lib/carlos-emr/carlos-emr-tomcat`)
  runs `clear_jsp_cache` on every start, deleting compiled `org/apache/jsp`
  classes under the Tomcat work directory, so the upgrade restart cannot serve
  a11-compiled pages against a12 classes (the class of failure a truncated or
  stale work directory produced during this validation). Do not try to verify
  this from class-file timestamps: Jasper back-dates each compiled class to its
  JSP source's mtime, and the package clamps source mtimes for reproducible
  builds, so every class looks older than the upgrade regardless. Verify it
  functionally — no `JasperException` in the journal after the restart, and the
  changed pages rendering — or by comparing a changed JSP's mtime with its
  compiled class's (equal means compiled from the deployed source).
- **Harness prerequisite, not a package one.** a12's
  `eform-render-playwright-checks.js` inspects the rendered PDF with
  `pdftotext -bbox`, so `poppler-utils` (already in the harness install step
  above) is required on the test host; the package correctly declares no
  dependency on it. A host prepared with only `nodejs` fails that one check
  with `spawnSync pdftotext ENOENT`.

Result: `deb-upgrade-verify.sh` 30/30 (a transient `allergies 17 -> 19` seen
once was the live suite's own `allergy-add-penicillin` fixture mid-run, deleted
in its `finally`). The full browser suite was then run against the upgraded
install: **73/76, 0 JVM restarts**. The three non-passes are the opt-in
`eform-corpus-soak`, `eform-render` on a host missing `poppler-utils` (green
once installed — see the harness note above), and `prescription-signature`,
whose fixture reads as signed on an upgraded demo install for the `demo-data`
reason above; all three pass on a fresh a12 install with the prerequisite in
place. `lab-acknowledge` passed on the upgraded install and its
`labDisplay_jsp.class` carries the deployed a12 source's exact mtime — compiled
from the a12 page after the upgrade restart.

### Ontario consultation catalogue repair

Migration `V1.0.23` activates the accidentally disabled reference catalogue only
when all 257 entries still match the shipped Ontario seed and there are no
non-FAKE patients. It preserves custom catalogues and clinical databases because
`02` is also the administrator's deliberate-disable value. On a configured
clinical installation, an administrator must review the existing service IDs and
explicitly reactivate the intended rows (`active='1'`) through database
maintenance to retain their IDs and specialist assignments. The current
consultation settings offer Add/Delete, without a re-enable control. Automatic
repair cannot infer which existing inactive services were deliberately disabled.
Published migration checksums remain unchanged.

### PR #3666 install recovery regression validation (2026-09-13)

The published `2026.08.0-alpha12` DEBs were checksum-verified and tested in an
Ubuntu 26.04 VM with 2 vCPUs, 8 GiB RAM and no guest swap. With MariaDB
unavailable, a real apt reinstall returned success while both clinical and
DrugRef schemas had zero tables and no recovery marker; reboot did not repair
that state. The same packages installed successfully when MariaDB was available.
This reproduces the packaging failure, but does not establish the original
Desktop tester's cause or implicate the 8 GiB allocation.

The follow-up fixes were tested with the published main/DrugRef application
payloads, PR Python tooling, maintainer-script source and systemd units. The
maintainer script retained the published package's generated debhelper section;
the new provisioner was explicitly enabled. This was a source overlay on an
existing disposable VM with new test schemas, not a newly built snapshot23 DEB
or a clean Ubuntu Desktop installation. The original site configuration and
dependencies were retained and backed up for restoration; this follow-up kept
the site's pre-existing 2 GiB maximum Java heap. The earlier published-package
positive control also passed with a 4 GiB heap on the same 8 GiB VM.

| Regression | Observed fixed behavior |
| --- | --- |
| Configure while MariaDB is unavailable | `dpkg-reconfigure` exits 0, records the reason and requested options, and displays the incomplete-install error |
| Reboot after that outage | Creates the clinical schema with 23 migrations, replaces the seeded administrator credential, clears the marker and starts the EMR |
| Requested demo-data load blocked by its real file lock | `finish-install` exits 1, keeps the marker and leaves the demo completion table absent |
| Same demo failure in the maintainer script | Configure exits 0 but keeps the incomplete marker and displays the error |
| Manual migration of a nonempty fixture schema without Flyway history | Exits 1, keeps the marker, leaves the fixture unchanged and does not start the stopped EMR |
| Retry after removing the demo lock | Loads the requested dataset, records its completion, clears the install marker and starts the service |
| Injected credential replacement failure with real systemd | Verifies the service is stopped and disabled; both guards remain; a manual start is blocked |
| Reboot with the credential guard and disabled service | Verifies the already-replaced credential, re-enables the service, removes the guard and queues the EMR start |
| Two marker-free boot invocations | No-op; generated administrator credential file remains unchanged |
| Real DrugRef dataset with its marker temporarily renamed | Warns about a potentially incomplete/older seed, preserves data and requests backup/administrator review |

Automated coverage comprises 592 passing Node script tests, including the
recovery harness's 31 Python behavioral tests. Fault injection covers required
step return codes and exceptions, marker write/delete failures, credential
containment and re-enablement, failed service starts, and DrugRef query failures.
It also covers the cases a concurrent or gated repair creates: a second
finish-install refused while one holds the lock, a boot-time recovery that
yields to whoever holds it, a masked unit when the
credential guard cannot be written and its unmasking once the credential is
replaced, a unit left merely disabled with no sentinel to key recovery from,
and an OSCAR 19 import in progress (refused by hand, left pending at boot,
with a missing guard failing closed).
Shell syntax, Python compilation and manpage checks pass. Systemd verifies the
CARLOS units; Ubuntu emits unrelated deprecation warnings for its XFS units.

Final `carlos-ctl check` passes with 431 clinical tables and 18 DrugRef tables.
Playwright passes generated login/first-password reset, prescribing search
(`amox`: 47 results, HTTP 200), eChart writes/autosave and application-health
routes through nginx/ModSecurity. No automatic JVM restart or kernel OOM kill
was observed; the VM had no swap. These checks use existing backup/drill history
and do not claim a new backup/restore drill. An initial missing-DrugRef failure
was traced to the test overlay hiding the companion webapp; the overlay was
corrected with the published DrugRef payload before the passing final checks.

### PR #3666 existing-schema note regression validation (2026-09-13)

The Debian Flyway launcher now summarizes successful guarded statements that
find an existing index (1061) or column (1060). Published migration SQL and
checksums are unchanged. Only those exact JDBC messages from Flyway's SQL-warning
logger are counted; other warnings, error logs and migration failures retain
their existing handling. A Flyway logger/message-format change leaves the
unrecognized warnings visible. The package build tests this behavior against
the WAR's actual Flyway API, including its logging-configuration resets.

Real JDBC tests on MariaDB 11.8 verify all of these boundaries:

| Fixture | Result |
| --- | --- |
| Guarded existing index and column | Exit 0; one informational summary counts both |
| Duplicate-data and truncation warnings in the same successful migration | 1062 and 1265 warning messages remain visible |
| Unguarded duplicate index | Exit 1; 1061 failure remains visible |
| Unguarded duplicate column | Exit 1; 1060 failure remains visible |
| Duplicate-data insert | Exit 1; 1062 failure remains visible |
| Invalid SQL | Exit 1; 1064 failure remains visible |

The fresh Ontario demo schema was created through a real `dpkg-reconfigure` in
the same Ubuntu 26.04 VM, with 8 GiB RAM, 2 vCPUs, no swap and a 4 GiB Java heap.
It applied all 23 migrations, validated the schema and loaded the demonstration
dataset. The seven duplicate-index and 21 duplicate-column warning lines were
replaced with:

```text
schema setup: 7 index(es) and 21 column(s) were already present; kept their existing definitions.
```

This uses the checksum-verified published alpha12 main/DrugRef payloads, the PR's
installer source overlay and the newly compiled launcher, with a new test
schema on an existing VM. It is not a newly built or published DEB. MariaDB
version/deprecation warnings remain visible. The launcher build/test, 18
install-recovery tests, five packaging regressions and both province migration
version checks pass.

The host subsequently crashed during application deployment. The saved log
confirms migration validation and demo loading, but the configure command's
final result and browser acceptance were interrupted and are not recorded as
passes. The host reboot cleared the RAM-backed test payload. No persistent
kernel panic/OOM record was found in the previous boot's journal, so these
results do not establish the crash's cause. Further VM work must run without
concurrent compilation and with host memory pressure monitored.

After recovering the same published payload to persistent storage, the 8 GiB
VM resumed without concurrent compilation. MariaDB recovered the new schema
with 23 successful migrations, 3,000 demo patients, 431 clinical tables and the
demo completion marker; DrugRef retained 18 tables. `carlos-ctl check` and
Playwright passed generated login/password reset, prescribing (`amox`: 47
results, HTTP 200), eChart writes/autosave and application-health routes. At
completion, the EMR was active with zero automatic restarts and about 4.0 GiB
service memory; the guest kernel check found no OOM kill. Existing backup/drill
history was checked; no new backup/restore drill was performed.

The host was subsequently restarted after a second reported OOM crash. The
five-second host monitor's last persisted samples showed approximately 10.6
GiB available, zero swap use and zero memory PSI. The previous-boot journal
again contained no persistent OOM/panic event. These readings do not establish
which virtualization layer exhausted memory. The application acceptance tests
completed before this interruption, but the overall host/VM environment cannot
be declared stable from this run. Compilation and VM operation must remain
separate, and nested-VM checks are paused pending the outer memory budget.

### Encounter chart header i18n validation (2026-09-20)

Validation of the phc007 report on the chart header (findings 41-43 in
[app-findings-log.md](app-findings-log.md)), run against a packaged install
rather than the devcontainer, because the report was made against a package.

**Environment deviations from the runbook above.** The host had no LXD, so the
target was an Ubuntu 26.04 **container** running systemd (`--privileged`, the
host's cgroup2 hierarchy bind-mounted at `/sys/fs/cgroup`; Ubuntu 26.04's
systemd refuses to boot on a cgroup v1 hierarchy). `carlos-emr` was built with
`SKIP_DRUGREF=1 SKIP_EFORM_RENDERER=1` and installed alone, so `carlos-ctl
check` reports `NOTE carlos-emr-drugref is not installed` — prescribing lookups
were not exercised and are not claimed. Everything else in that check passed,
including the WAF blocking a probe SQLi and the 23 Flyway migrations. nginx and
MariaDB are not started by `apt` inside a container, so the postinst ended with
the package's own `install-incomplete` marker (`reason=nginx did not bind the
configured front-door listeners`); `carlos-ctl finish-install` completed the
install exactly as the marker instructs. That is a container artefact, not a
packaging defect: the same postinst starts them on a VM.

The browser walked the front door on `https://127.0.0.1/carlos` — the **default
port**, forwarded to the container, not a published high port. On a high port
the application's own absolute URLs (`https://127.0.0.1/carlos/...`) point back
at 443 and every subresource fails with `ERR_CONNECTION_REFUSED`, which looks
like a broken page and is only the test setup.

**Historical container results (original revision, superseded by the review follow-up below).**
Before and after were measured on the same install. The pre-fix WAR (the commit
before the change) and the fixed WAR were each exploded over
`/usr/share/carlos-emr/webapp/carlos` and the service restarted, and the chart
header was read with an `en-CA` browser and an `fr-CA` browser:

| | pre-fix `en-CA` | pre-fix `fr-CA` | fixed `en-CA` | fixed `fr-CA` |
|---|---|---|---|---|
| identity labels | Sex, DOB, Age, Next Appt., MRP | **identical to English** | Sex, DOB, Age, Next Appt., MRP | Sexe, DDN, Âge, Prochain rendez-vous, MRP |
| calculators controls | **2** | **2** | 1 | 1 |
| calculators label | calculators | calculatrices | calculators | calculatrices |
| template search legend | Template Search | **Template Search** | Template Search | Recherche de modèles |
| template name placeholder | template name | **template name** | template name | nom du modèle |

The pre-fix French column is the report: the JSP half of the header translated
and the Java half did not.

**Historical checks run against the original fixed package** (`EXPECT_FRONT_DOOR=true`):
`encounter-header-i18n` PASS, `clinical-calculators` PASS, `echart` PASS,
`master-record-tabs` PASS (17 items opened, 1 skipped by policy).
`encounter-header-i18n` was also run against the pre-fix package as a negative
control and FAILED on the duplicate calculators control, so the check detects
the defect rather than merely agreeing with the fix.
`demographic-edit-update` was not run: it needs `MYSQL_PASSWORD` and a search
term that lands on its configured demographic, neither of which this
container's demo dataset provided, and it does not touch the changed code.


**2026-09-22 review follow-up:** The table above records the original container run.
The revised release PR follows `I18N-CONVERSION-CHECKLIST.md`: its four new
non-English keys now carry English values and immediate `# TODO: translate`
markers pending verified translations. Existing localized identity and roster
labels are retained. The browser check verifies the configured placeholders
alongside the localized identity labels, including unsupported-language fallback.

### Provider Linking Rules validation (2026-09-26)

Validation of issue #3971, the Administration → Labs/Inbox → Provider Linking Rules switch, on
a package built from the PR branch. The branch was based on `release/2026.08` at `6ab26ca8b1`,
and the validated head was `9405b5d01d`.

**Environment deviations from the runbook above.** The host had no LXD, so the target was an
Ubuntu 26.04 **container** running systemd, with `--privileged` and host networking. That host
exposed only a cgroup v1 hierarchy, so a cgroup2 hierarchy was mounted on the host
(`mount -t cgroup2 none <dir>`) and bind-mounted at the container's `/sys/fs/cgroup`. Only
`hugetlb` was delegated, which was enough for systemd to boot.

The three packages were built with `dpkg-buildpackage -us -uc -b` inside an `ubuntu:26.04`
build container, with DrugRef built from the pinned source and the pinned Chromium.
`lintian --fail-on error` reported no errors. They were installed with the preseed in section 3:
Ontario, self-signed TLS, `reset-seed-admin=true`, demo data. The first `nginx` start in the
container failed, and the package's own retry started it before the postinst finished; no
`finish-install` was needed. `carlos-ctl check`: **All checks passed**, including 29 Flyway
migrations, the WAF blocking a probe SQLi and a live DrugRef lookup. The mandatory first-login
reset ran once, through `drugref-update-playwright-checks.js` as section 6 describes.

**Results** (`EXPECT_FRONT_DOOR=true`, `https://127.0.0.1/carlos`):

| Check | Result |
|---|---|
| `provider-linking-rules` (new) | PASS. The switch was saved off and on through the Administration panel, with audit entries. A CML lab uploaded through HL7 Lab Upload reached only the ordering provider with the switch off, and the ordering provider plus the MRP with it on. Patient Match from the popup routed a matched lab to the MRP and dropped its unassigned row. The HRM (remove) link unlinked the report; assigning it through the autocomplete routed it to the MRP, cleared the `-1` row and reloaded the viewer. GET on the save route got 405, and a POST without a token was refused. All fixture rows were restored |
| `mutator-get-rejection-live` | PASS. 88 probes across 44 routes, including the new `admin/saveProviderLinkingRules` and the now POST-only `oscarMDS/PatientMatch` |
| `admin-index-links` | PASS. 104 items opened, including the new Labs/Inbox entry |
| `lab-acknowledge`, `inbox-preview-acknowledge`, `anonymous-access-refused`, `pr-hardening`, `csrf-xhr-token`, `hrm-window` | PASS |
| `inboxhub-filters` | FAIL, **pre-existing**. See finding 52 in [app-findings-log.md](app-findings-log.md). It fails identically with the unmodified `release/2026.08` WAR exploded over the same install |

The first run on the package found two real problems, both fixed on the branch before the final
build:

- **An HRM flush failure** (finding 51). Removing rows the report lock had loaded made every
  assign-provider-to-unclaimed, unlink and re-link roll back. This reproduces on
  `release/2026.08`.
- **An audit entry written for a routing that rolled back.** Audit entries are now written only
  after commit.

The browser check also now sends `MSH-9 = ORU^R01`. A bare `ORU` made HAPI fall back to the
default handler and store nothing.

### Tickler validation-message fix validation (2026-09-26, issue #3957)

For the current alpha16 PR head, see [PR #3994 Ubuntu 26.04 VM validation](pr3994-validation.md). The chroot run below records the earlier port validation.

Validation of the port of the tickler add/edit validation-message fix
(issue #3957; reference openo-beta/Open-O PR #2410) against a package built
from the fix branch off `release/2026.08`, run before the PR was opened.

**Environment deviations from the runbook above.** The host offered neither
LXD nor a Docker daemon, so the target was an Ubuntu 26.04 **root filesystem
in a chroot** (`ubuntu-base-26.04-base-amd64.tar.gz`, apt from the `resolute`
archive) with **no init system**. Two consequences, both container artefacts:

- `apt-get install` of the three packages ended, as documented above for
  containers, with the package's `install-incomplete` marker
  (`reason=MariaDB was not reachable while the package was configured`).
  MariaDB and nginx were then started by hand and `carlos-ctl finish-install`
  completed the install exactly as the marker instructs: 29 Flyway migrations
  applied, the seeded `carlosdoc` credential replaced, the demo dataset loaded.
  `dpkg-reconfigure carlos-emr-drugref` loaded the drug reference afterwards
  for the same reason (its postinst needs the database up).
- `carlos-ctl finish-install`, `carlos-ctl check` and the maintainer scripts
  call `systemctl` directly, so a validation-only `systemctl` stand-in on
  `/usr/local/sbin` answered them by starting the same processes the package's
  units start — `mariadbd` as `mysql`, `nginx`, `/usr/lib/carlos-emr/carlos-emr-tomcat run`
  as `carlos` with the unit's `EnvironmentFile` and the renderer drop-in,
  `chromedriver` as `carlos-render` — and by answering `is-active`,
  `is-enabled`, `show -p MainPID --value` and friends from those processes.
  The `deb-systemd-invoke` paths were untouched: with no `/run/systemd/system`
  the postinst skips them as designed. Nothing in `debian/` was changed for
  this run.

**Build.** `dpkg-buildpackage -us -uc -b` inside the chroot with OpenJDK 25,
Maven from the archive and `tomcat11` as a build dependency (removed again
before the install: `carlos-emr` conflicts with the `tomcat11` service package,
and `apt-get install --no-remove` correctly refused to proceed while it was
present). The CARLOS WAR compiled from the branch tree (the `buildnumber`
plugin needs the `.git` directory alongside the sources); DrugRef was built
from the ref in `debian/drugref.pin` and Chromium fetched from the pinned
snapshot. Maven's parallel downloads tripped the sandbox proxy's concurrency
limit (HTTP 429, seen as an endless wagon back-off), fixed with
`MAVEN_ARGS=-Dmaven.artifact.threads=1`; that is a property of this sandbox,
not of the build. Output: `carlos-emr_2026.09.0~snapshot24_amd64.deb`,
`carlos-emr-drugref_2026.09.0~snapshot24_all.deb`,
`carlos-emr-eform-renderer_2026.09.0~snapshot24_all.deb`.
`lintian --fail-on error` passed with the one pre-existing
`possible-bashism-in-maintainer-script` warning.

**Install and check.** Preseed as in section 3 (`bind-ip 127.0.0.1`, province
`on`, self-signed TLS, `reset-seed-admin=true`, `install-demo-data=true`).
After `finish-install`, a MariaDB restart for its rendered drop-in (the
`time_zone` warning `finish-install` prints in a container), and an EMR restart
that also deployed the `/drugref2` context, `carlos-ctl check` reported every
service, database, front-door, WAF and DrugRef probe `OK` ("All checks passed.", 27 `OK` lines, no
`FAIL`); the remaining lines were the container notes (no AppArmor on this
kernel) and the fresh-install backup notes.

**Suite runs** (host-side Playwright 1.60.0 with the sandbox's Chromium 141
against `https://127.0.0.1/carlos`, `EXPECT_FRONT_DOOR=true`; the first-login
reset done once through the harness `login()` with `RESET_PASSWORD`; the
database-asserting checks reached MariaDB through the chroot's `mariadb`
client over the unix socket as root):

| Check | Deployed pages | Result |
|---|---|---|
| `tickler-validation-messages` (new) | fixed | **PASS** (add popup and edit popup steps) |
| `tickler-crud` | fixed | **PASS** |
| `tickler-note-dialog` | fixed | **PASS** |
| `tickler-validation-messages` | **pre-fix** `release/2026.08` JSPs deployed over the package, EMR restarted | **FAIL** — `add popup first failed save: the message text is present but rendered as 0 message line(s), not 1 (bare text in the alert is the pre-fix append path)` |
| `tickler-validation-messages` | fixed pages restored, EMR restarted | **PASS** |

A probe that clears the service date and clicks Save three times on the add
popup measured the defect directly: **1, 2, 3 copies** of "Missing service
date, please verify!" in the alert on the pre-fix pages, **1, 1, 1** copies
(each as one `.tickler-validation-message` line) on the fixed pages. The
negative control therefore shows the check detects the defect rather than
merely agreeing with the fix.

One trap worth recording for the next JSP swap: editing a JSP under
`/usr/share/carlos-emr/webapp/carlos/WEB-INF/jsp/` and `touch`ing it was
picked up by Jasper on the first swap but **not** on a second swap made about
thirty seconds after the previous recompile — a run against the "pre-fix"
pages passed because Tomcat was still serving the fixed compilation. Restart
the EMR (`carlos-ctl restart`) after swapping pages and confirm what is served
(the probe above greps the page for `showValidationMessage` versus
`insertAdjacentText`) before trusting a before/after comparison.
### Issue #3942 group OHIP disk $0-total validation (2026-09-26)

Validation of the `BillingOnDiskService` fix (a group member whose claims total
$0 was left off the group OHIP disk), run against freshly built packages
(`2026.09.0~snapshot24`: `carlos-emr_…_amd64`, `carlos-emr-drugref_…_all`,
`carlos-emr-eform-renderer_…_all`, built with `dpkg-buildpackage -us -uc -b`
from the branch; lintian `--fail-on error` clean) installed with the section 3
preseed on a fresh Ubuntu 26.04 container.

**Environment deviations from the runbook above.** No LXD: the target was an
Ubuntu 26.04 **container** running systemd (`--privileged`, host network,
cgroup2 mounted over `/sys/fs/cgroup` before `/sbin/init`). Two container
artefacts were worked around before `apt install`, neither a packaging defect:
the image's `/usr/sbin/policy-rc.d` (which blocks every service start, so
MariaDB never came up) was removed, and because the kernel had no IPv6 the
stock nginx `default` site's `listen [::]` lines were dropped (CARLOS's own
rendered site already omits `[::]` without an IPv6 stack). The WAR was built
once with `mvn package` and handed to the packaging as `CARLOS_WAR` because
Maven Central rate-limited (HTTP 429) the repeated clean-cache downloads. With
that, the install finished with `INSTALL_RC=0` and `carlos-ctl check` reported
**All checks passed** (front door, WAF blocking, live DrugRef lookup, 432 tables,
29 Flyway migrations).

**Results.** After the first-login reset (section 6),
`billing-on-group-disk-zero-total-playwright-checks.js` (with
`OHIP_DISK_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/billing/download`):

| Build under test | Result |
|---|---|
| fixed package | **PASS** — $0 member and paid member submitted, empty member omitted (2 batches, 3 items) |
| pre-fix `BillingOnDiskService` classes swapped into the same install, service restarted | **FAIL** — `issue #3942: the $0-total member's batch … is missing from the group disk` |
| fixed classes restored | **PASS**, also through `run-playwright-suite.js --only billing-on-group-disk-zero-total` |

Every run left no fixture rows (providers, `providersite`, claims, disks,
batch headers) and, with `OHIP_DISK_DIR` set, no disk files.
`billing-on-submit`, `application-health` and `billing-payment-types` also
passed on the same install. Changed-line coverage of the Java fix from the
focused unit tests (`scripts/coverage/changed_line_audit.py`): 2/2 executable
lines covered.

In multisite mode, fixture providers must share a site with an operator who
holds `_site_access_privacy`, including the seeded administrator. In a
single-site clinic, the OHIP Simulation and Generate OHIP File pages show
eligible providers and their disk history even without site assignments.
The `billing-on-single-site-visibility` check exercises that configuration.
The historical run above worked around NULL optional claim fields;
PR #3999 now fixes that exporter defect (#4032), and the fixture deliberately
uses NULL for the optional referral, facility, laboratory, review, and location
fields.

The current fixture selects its own providers individually, checks that ZERO
never bills the unselected PAID member, then regenerates ZERO through the real
R button with legacy empty-member metadata. It requires a local `OHIP_DISK_DIR`
and cleans only rows matched by its unique marker, provider IDs and disk
membership (#4033). It also removes owned numeric OHIP backups and preview
rollback copies. Unit tests cover combined group batches, partial setup failures,
unknown transaction outcomes, staged regeneration metadata, rollback failures and unrelated-file preservation
(#4034). The earlier all-provider cleanup described above is superseded.

### Alpha15 report: chart header English on first open (2026-09-26)

Attempted reproduction of finding 44 in [app-findings-log.md](app-findings-log.md)
against a package built from the alpha15 promotion commit, on an Ubuntu 26.04
container. Deviations from the runbook: no LXD on the host, so the target was a
Docker container running systemd (`--privileged`, host networking, a cgroup2
hierarchy mounted at `/sys/fs/cgroup`; Ubuntu 26.04's systemd refuses a cgroup
v1 hierarchy); `carlos-emr` built with `CARLOS_WAR=` (a JDK 25 Maven build of the
same tree) plus `SKIP_DRUGREF=1 SKIP_EFORM_RENDERER=1`, so `carlos-ctl check`
notes DrugRef and the renderer as absent; `policy-rc.d` kept `apt` from starting
MariaDB and nginx, so the postinst ended with the `install-incomplete` marker and
`carlos-ctl finish-install` completed the install (schema, reset seed credential,
demo dataset), exactly as documented for the earlier container run.

| variant | first open | after F5 | after second F5 | new popup, warm session |
|---|---|---|---|---|
| Chromium 141, Master Record, `fr-CA,fr;q=0.9,en-US;q=0.8,en;q=0.7` | Sexe, DDN, Âge, Prochain rendez-vous; calculatrices | identical | identical | identical |
| Chromium 141, schedule `E` link (appointment 11) | identical to above | identical | identical | identical |
| Chromium 141, `Accept-Language: fr-CA` and `fr` | French | French | French | French |
| Chromium 141, `encounter_open_in_tab=yes`, both entry points | French | French | French | French |
| Firefox 150, `fr-CA`, both entry points | French | French | French | French |

`encounter-header-i18n` PASS on the same install (`EXPECT_FRONT_DOOR=true`).
The report is not reproduced; the check now pins first open == reload and reads
the negotiated language the page states, so a reproduction on the reporter's
setup will name the language the server chose.

**Container-only trap when re-installing a package over a running instance.**
`policy-rc.d` in a container also suppresses the `carlos-emr-restart` trigger's
`restart`, so the rebuilt package's JSPs landed on disk under a JVM that kept
running. Reproducible-build timestamps clamp every packaged file to the
changelog date, so the replaced JSP had exactly the mtime Jasper had recorded
for its compiled class, and Jasper (which compares for equality) kept serving
the old class: the extended check failed with empty `lang` attributes until
`systemctl restart carlos-emr` ran the launcher's `clear_jsp_cache`. On a VM
the preinst stop and the trigger restart make this moot; in a container,
restart explicitly after any re-install before reading results.
### PR #3985 final review follow-up (2026-09-26)

Built and installed all three `2026.08.0~alpha16~pr3985.11` DEBs on the local
Ubuntu 26.04 VM after the Sonar and CodeRabbit follow-ups. All 6,675 tested
class/resource/web-file hashes matched both the package and installed payload.
The focused DAO, REST endpoint and merge-action suite passed 73 tests; all 1,062
script tests passed, all 982 JSPs compiled, and WAR/Javadoc packaging passed.
The prior full Java and broader appointment/receipt validation remains recorded
in the PR review evidence; this follow-up changes only labels, a scoped query
analysis suppression and rejection of zero-sized REST pages.

The installed REST/search privacy browser check passed all 10 normal-mode steps
and all 12 restricted-Caisi steps, including label associations and label-click
activation, HTTP 400 for zero-sized pages, POST-only patient-term navigation,
merged-result ordering/paging, unmerge return navigation, and program-domain
filtering. A DAO regression verifies hostile-looking keywords across every
merge search mode and hostile-looking provider IDs remain bound data; a stored
literal containing SQL syntax still matches only its own patient.

Original properties were restored byte-for-byte, owned fixtures removed, final
package health passed, and the VM stopped. Compilation ran with the VM stopped;
all local build and installed-test tasks ran serially.


### OAuth REST surfaces validation (2026-10-08)

Validation of issue #3446: the CXF JAX-RS servers at `/ws/oauth` (OAuth 1.0a handshake) and
`/ws/services` (the OAuth data API) answered 404 on every packaged install. The defects behind it
are findings 131 to 135 in [app-findings-log.md](app-findings-log.md).

**Environment deviations from the runbook above.** There was no LXD. The target was a
`--privileged` Ubuntu 26.04 **container** running systemd, with host networking, on a cgroup v1
host. Its entrypoint replaced `/sys/fs/cgroup` with a `cgroup2` mount and exec'd `/sbin/init`.
The image masked `systemd-networkd`, `systemd-resolved`, `systemd-timesyncd`, udev and the
gettys so that systemd could not touch the host network, and removed `/usr/sbin/policy-rc.d`.
Packages were built with `dpkg-buildpackage -us -uc -b` in an `ubuntu:26.04` build container,
with DrugRef from `debian/drugref.pin`, the pinned Chromium and carlos-ctl 1.1.1 from its
release. The preseed was the one in section 3, except `bind-ip 127.0.0.1` and
`reset-seed-admin false`. The first-login reset still ran once, to `Carlos2026!Verify`. On both
installs the postinst's first nginx reload failed: the stock site's `[::]:80` fails on a host
without IPv6. `carlos-ctl finish-install` then completed and `carlos-ctl check` passed in full.

Two lessons from the rebuilds:

- A rebuild with `-nc` reuses `debian/debhelper-build-stamp`, so `dh` skips `dh_auto_build` and
  packages the previous WAR. Delete `debian/.debhelper`, `debian/debhelper-build-stamp`,
  `debian/files` and the staging directories (keep `debian/build/m2` if you like), then confirm
  the change in the packaged classes before installing.
- The unfixed install still held the `ModuleNames=REST` experiment until the JVM restarted.
  Restart after any `carlos.properties` change before probing.

**Reproduction** on `carlos-emr 2026.09.0~snapshot26`, unfixed `release/2026.08` at
`17c363e3`, through `https://localhost/carlos`:

| Probe | Unfixed | `ModuleNames=REST` added | Fixed (no `ModuleNames` change) |
|---|---|---|---|
| `POST /ws/oauth/initiate` (no OAuth parameters) | 404 `No service was found.` | 400 `invalid_oauth_parameters` | 400 `invalid_oauth_parameters` |
| `GET /ws/oauth/authorize` (no token) | 404 | 400 | 400 |
| `GET /ws/services/oauth/info` (anonymous) | 404 | 401 | 401 |
| `GET /ws/rs/status/checkIfAuthed` (anonymous) | 401 | 401 | 401 |
| `GET /ws/LoginService?wsdl` | 200 | 200 | 200 |
| `/ws/rs/demographics/1` `patientStatusDate` (session) | `1690243200000` | `"2023-07-25"` | `1690243200000` |

**Results** (`EXPECT_FRONT_DOOR=true`, `https://127.0.0.1/carlos`):

| Check | Upgrade (`snapshot26` → fix, in place) | Fresh install (`2026.09.0~snapshot26+issue3446.4`) |
|---|---|---|
| `oauth-rest-surfaces` (new) | PASS | PASS. FAILS on the same container downgraded to the unfixed `snapshot26` (CXF 404 on `/ws/oauth/initiate`) |
| `application-health`, `browser-surface`, `schedule-links`, `echart`, `error-sanitization`, `mutator-get-rejection-live`, `drug-search`, `document-upload`, `tickler-crud`, `appointment-lifecycle`, `eform-render`, `eform-admin-crud`, `prevention-lifecycle`, `anonymous-access-refused`, `login` | PASS | PASS |
| `demographic-edit-update` | FAIL: the default `FAKE-` search did not return patient 2 (precondition) | PASS with `DEMOGRAPHIC_EDIT_SEARCH` set to patient 2's surname |
| `admin-jobs` | FAIL, **pre-existing** | FAIL, **pre-existing**: the DataTables `jobTypeTable` "Cannot reinitialise" alert the check's own header reports for the Job Type editor. It fails identically on the same container downgraded to the unfixed `snapshot26` |

The upgrade column ran on the `+issue3446.3` package. `AuthorizeResource` and
`AbstractServiceImpl` were then hot-replaced from the branch (findings 133 and 134 were found on
that install), which is the code the fresh-install `.4` package carries.

### PR #4055 annotation capacity and session validation

Annotation validation exercises a newly filed multipage document so cached page images cannot
hide excessive rendering demand. Each viewer limits combined image/text work to four requests
and keeps its budget through response decoding and zoom changes. The server keeps its global
PDF-worker limit and admits queued work fairly, with at most twice as many waiting requests as
workers and a 30-second admission wait. Parsing/rendering retains its separate execution deadline.

When admission remains full, an explicit 503 makes the viewer wait with capped exponential
backoff and jitter until capacity returns. The waiting status preserves marks and is announced
accessibly. Scrolling, changing tools or zooming drops obsolete queued demand; leaving the viewer
cancels retry timers. Ordinary image/authentication/corruption failures remain terminal. Annotation
opening retries only its safe GET. Saving retries only a parsed 503 response explicitly declaring
`success=false` and `retryable=true` (nothing accepted); unknown network/JSON outcomes and uncertain
filing never trigger automatic POST retries. Browser regressions hold capacity unavailable for
more than three attempts and verify automatic recovery and preserved marks.

For installed multi-provider coverage, set `ANNOTATION_SECOND_USER_FIXTURE` to a private JSON
fixture containing `user`, `password`, `pin`, `providerNo`, `allowedDocumentId`,
`deniedDocumentId`, and `deniedDemographicNo`. Use two owned multipage document copies and a
provider-specific deny on the denied patient's chart. `ANNOTATION_SESSION_COUNT` selects two
through eight separately authenticated contexts in one browser (default two), alternating the two
providers. The check scrolls viewers concurrently, verifies four requests per viewer and distinct
session cookies, and verifies five direct patient-access refusals: warmed image cache, text boxes,
annotation viewer, Split viewer and fax handoff. Provide an active UI-only fax account available
to the cloned provider roles; otherwise the earlier no-account refusal cannot exercise the fax
patient guard. Unsaved marks stay isolated. This subcheck never saves or sends documents, and its
fax request must stop at HTTP 403 before staging. Its navigation/render waits are bounded at
120 seconds for queued work. Keep credentials out of logs and remove owned fixture rows/files
through their recorded cleanup journal.

Legacy inbox, document pagination and Split previews use the same capacity-aware GET policy.
Each window admits at most four image requests through response-body consumption and decoding;
initial preview markup does not dispatch native image requests outside that budget. Explicit
rendering 503 responses wait with capped exponential backoff and jitter, while authentication,
corrupt-image and other server failures remain visible. Changing pages or removing a patient
fragment cancels obsolete queued waits without freeing accepted server work early. Decoded
resources remain available to Split zoom/rotation and are released after their last connected
owner disappears. Mutation POSTs are never retried. The `document-pagination` check exercises
five consecutive capacity responses followed by recovery, Split rotation/zoom, and an intercepted
Split POST while waiting; no document is filed by that subcheck. These additions require the
next installed validation run before their behavior is reported as verified.

### Logout redirect checks with the installed service journal

The Debian service writes application logs to journald. Run the browser check inside the
installed validation guest with `CARLOS_LOG_JOURNAL_UNIT=carlos-emr.service` and the usual
private browser environment:

```bash
CARLOS_LOG_JOURNAL_UNIT=carlos-emr.service npm run test:logout-redirect-playwright
```

Use an account that can read that service's system journal. Set exactly one of
`CARLOS_LOG_JOURNAL_UNIT` and the existing `CARLOS_LOG_FILE` option; the latter retains its
file-based behavior. The journal option requires an explicit `.service` unit and observes
that unit in the current boot. It captures journal cursors before and after the browser
journey, verifies both boundaries still exist, and scans only messages between them with
the same response-commit and affected-action exception checks. An unchanged valid cursor
means there were no new records and is a successful empty scan.

Each journal command has a ten-second timeout and a 2 MiB output limit; the interval allows
at most 10,000 new records. Access warnings, failed commands, malformed data, missing or
vacuumed boundaries, and exceeded limits fail the check. Findings contain signal names and
counts, without journal messages or command stderr. The result records `source: "journal"`
and `checked: true` after a successful scan. If neither log option is configured, it records
`source: "none"` and `checked: false`; that run supplies browser assertions only.

Incoming queue concurrency checks now include page-count admission and filing admission.
Run `incoming-pdf-extraction-playwright-checks.js` against the installed package with
`INCOMINGDOCUMENT_DIR` and `RX_FAX_DOCUMENT_DIR` (or `DOCUMENT_DIR`) pointing to its
actual incoming queue and document store. The workflow owns its synthetic patient
and PDFs. It verifies that an ambiguous filing response preserves the entered
patient and description without retrying, then injects five explicit pre-acceptance
capacity refusals before allowing one real installed filing. Frozen form values,
patient linkage, page count, stored PDF content and fixture cleanup are checked.

The browser retries a filing POST only when the response explicitly says
`accepted:false`, `retryable:true` and `success:false` with HTTP 503. Other failures
stay visible; uncertain saves require checking the patient's documents. Page-count
waiting uses a validated GET back to the same queue, never a replay of a previous
page-edit POST. Incoming edits and filing share a fair per-source admission lease,
so another session cannot recreate an already-filed source. Failed moves preserve
the queued original. Patient-specific document write permission and queue access
are rechecked before filing.

### eForm attachment preview capacity recovery

Attachment previews retain the renderer's fair two-slot, 30-second admission limit. An explicit
pre-render capacity refusal returns HTTP 503 with `errorCode=eform_render_busy`, `retryable=true`
and a bounded retry delay. The attachment dialog shows a cancellable waiting notice and sends
one request at a time, adding jitter between attempts. Changing attachments, closing the dialog,
or leaving the page cancels client retries. Other HTTP failures and uncertain network outcomes
do not trigger automatic POST retries.

When a clinician already approved exact omissions, a capacity response rotates that consumed
ticket once. The replacement retains the original session, provider, requested form, patient,
operation, issue digests and expiry. Waiting never extends consent. If consent expired while
waiting, the next attempt runs without it and must obtain fresh approval for current omissions.
Repeated omission prompts replace the approval parameter rather than appending stale tokens.

Run `node --test scripts/document-preview-retry.test.js` for controller behavior and include
`EFormRenderApprovalCapacityUnitTest`, `EFormRenderApprovalServiceUnitTest` and
`DocumentPreview2ActionUnitTest` in the Java unit checks. The installed
`scripts/eform-saved-render-playwright-checks.js` workflow now opens the actual attachment dialog,
injects two explicit busy responses, then requires a genuine renderer PDF for its owned saved
form. It also checks cancellation and refusal to retry an untyped 503. Those injected responses
validate browser recovery; they are separate from a real concurrent-render capacity test.

This recovery path applies to attachment previews. Saved-form download, eDoc archive and fax
preparation are separate workflows and require their own continuation checks; the original
`AddEForm` clinical save must never be replayed to retry a render.

### Transitional renderer package removal (2026-09-29)

Validation that `release/2026.08` builds and installs correctly without the empty
transitional `carlos-emr-eform-renderer` package. The branch tree was built in an
`ubuntu:26.04` container the way `deb-packages.yml` does it: the changelog was
stamped as `2026.08.0~alpha18`, `CARLOS_WAR` was set to the published
2026.08.0-alpha17 WAR, DrugRef was built from `debian/drugref.pin` and Chromium
was fetched from `debian/chromium.pin`. `dpkg-buildpackage -us -uc -b` produced
exactly `carlos-emr_…_amd64` and `carlos-emr-drugref_…_all`. The workflow's
`.changes`-versus-`debian/control` cross-check passed. Lintian reported only the
pre-existing `possible-bashism-in-maintainer-script` warning. The built
`carlos-emr` still declares `Breaks: carlos-emr-eform-renderer (<< 2026.08.0~alpha14~)`
and `Replaces: carlos-emr-eform-renderer (<< 2026.08.0~alpha18)`.

Each scenario ran in a fresh privileged `ubuntu:26.04` container with systemd
as PID 1, using the section 3 preseed (with `install-demo-data=false`) and
`carlos-ctl_1.1.0_all.deb`:

| Scenario | Result |
|---|---|
| Fresh install, `--no-remove` | PASS: `carlos-ctl check` reports "All checks passed" and the render browser is active. `deb-upgrade-baseline.sh` records `pkg.renderer=` (empty) instead of failing. |
| alpha13 (`_all` EMR + `_amd64` renderer) → new, `--no-remove` | Refused as expected (`E: Packages need to be removed but remove is disabled`). alpha13 is left installed and running. |
| alpha13 → new, without `--no-remove` | PASS: apt removes only `carlos-emr-eform-renderer`. The render token (`CARLOS_RENDER_URL_BASE`) moves unchanged to `renderer.env`, and `render-browser.env` and `carlos-emr-chromedriver` are gone. The check passes. Flyway goes from 23 to 32 applied migrations. A later `apt purge carlos-emr-eform-renderer` leaves the check passing. |
| alpha17 as published (with transitional) → new, `--no-remove` | PASS: no removal is proposed, the transitional package stays installed (alpha17), `renderer.env` is unchanged and the check passes. Removing and then purging the leftover transitional package leaves the EMR and render browser active and the check passing. |

The pinned carlos-ctl 1.1.0 suite ran against this tree (`CARLOS_SRC`): 1468
tests OK. `debian/assets/tests` and `scripts/migration/o19/tests` also passed.

`scripts/deb-split-matrix.sh` was also run against the same build, with
`CTL_A=carlos-ctl_1.1.0` and a `CTL_B` repacked as `1.1.1~test1`:

- **From 2026.08.0-alpha15 (with its transitional package):** all 102
  assertions pass across cases 0-7, with `EXPECT_NEW="1.0.36 1.0.39 1.0.40"`.
  Cases 6 and 7 remove and purge the leftover transitional package through the
  new `renderer_pkgs` helper.
- **From 2026.08.0-alpha13 (real `_amd64` renderer, no `TRANSITIONAL_SPLIT`):**
  the matrix detects the old renderer and runs cases 2 and 1 without
  `--no-remove`. Case 2 is still refused for the missing `carlos-ctl`, and in
  case 1 apt removes only the renderer. With the verifier fix below, all 101
  assertions pass across cases 0-7 (`EXPECT_FLYWAY=32`, nine new migrations).

  The first alpha13 run exposed a false failure in `deb-upgrade-verify.sh`
  that predates this change. It rejected the upgrade because `carlos.properties`
  was no longer byte-identical, yet every active setting was unchanged. The old
  renderer's `postrm` runs `carlos-ctl init-config` while no browser is present,
  which comments out `eform_pdf_browser_service_url` and
  `eform_pdf_browser_chromium_path`. The new `carlos-emr` postinst's
  `init-config` then re-appends both with the same values. The baseline now also
  records `cfg.carlos.properties.active.sha`, a digest of the active settings
  that ignores layout. The verifier accepts a byte change only when that digest
  is unchanged, so any changed, added or removed setting still fails. The two
  leftover commented lines in the operator's file are cosmetic. Removing them
  means `carlos-ctl`'s `prop_set` reactivating a commented key in place, which
  belongs to the carlos-ctl repository.

### Note-role repair isolation

`admin-role-management` requires `EXCLUSIVE=1` on a disposable deployment with no other checks running. Launch it with `EXCLUSIVE=1 npm run test:admin-role-management-playwright` or `EXCLUSIVE=1 node scripts/run-playwright-suite.js --only admin-role-management`. The workflow refuses to seed or submit the global repair if any pre-existing note has `reporter_caisi_role='0'`; it verifies that empty, nonnumeric and other existing roles remain unchanged. Set the same variable when including this check in `--tier core`.

### eChart notes pagination retry (2026-10-08, issue #3609)

`echart-notes-pagination-retry-playwright-checks.js` was added for issue #3609 (one
pagination fetch that rendered nothing ended loading older notes for the rest of the
chart session) and run against a `2026.09.0~snapshot26` package built from the
`release/2026.08` fix branch. The build ran in an `ubuntu:26.04` container the way
`deb-packages.yml` does it: `CARLOS_WAR` set to the WAR `mvn package` produced from the
branch (JDK 25), DrugRef built from `debian/drugref.pin`, Chromium from the
`debian/chromium.pin` revision (prefetched and passed as `CHROMIUM_DIST`), and
`carlos-ctl_1.1.1_all.deb` from the release `debian/carlos-ctl.pin` names.
`dpkg-buildpackage -us -uc -b` produced `carlos-emr_…_amd64` and
`carlos-emr-drugref_…_all`; lintian reported only the pre-existing
`possible-bashism-in-maintainer-script` warning.

The three packages were installed with the section 3 preseed
(`install-demo-data=true`) into a fresh privileged `ubuntu:26.04` container with
systemd as PID 1 on a cgroup-v1 Docker host (the entrypoint remounts `/sys/fs/cgroup`
as cgroup2, as the section 2 note describes). `carlos-ctl check` reported every line
`OK` (43 Flyway migrations, WAF blocking, live DrugRef lookup, render browser active).
With the section 6 environment contract (`EXPECT_FRONT_DOOR=true`, the first-login
reset consumed once through `drugref-update-playwright-checks.js`), all through `:443`:

| Check | Result |
|---|---|
| `echart-notes-pagination-retry` | **PASS** 6/6: a 401 on the second page shows the "Older notes could not be loaded" indicator with Retry, inserts nothing, rolls the offset back and leaves the poll armed; the next scroll to the top retries the same batch and paging reaches all 45 notes; a persistent 500 is retried exactly three times and then the poll stops with nothing inserted; Retry re-arms the poll and paging completes; a failed Load All Notes can be clicked again. |
| `gap-clinical-chart-notes-pagination` | **PASS** 5/5 (paging, Load All, Collapse/Expand, `maxNcId` after the final empty batch). |
| `echart` | **PASS** (notes rendered, pagination stopped at the end of the chart, Social History, draft autosave, Unresolved Issues). |

With the pre-fix `newCaseManagementView.js.jsp` and `ChartNotes.jsp` from
`release/2026.08` swapped into the installed webapp (`carlos-ctl restart` so Jasper
recompiles them; a swap alone keeps serving the cached compilation), the new check
**FAILS** at its second step: "The "notes could not be loaded" indicator did not appear
after the failed pagination fetch". Restoring the fixed files and restarting returns it
to 6/6.

A second defect surfaced while reading the same code and was reproduced on this
install before it was fixed on the same branch: the pagination state lives in the page
script, and every fragment reload (a note save; the filter and Full/Quick chart paths
share it) re-rendered `ChartNotes.jsp` without starting it over. Driven live: page to
40 notes (`notesOffset` 20), reload the fragment, page again, and the pane ends with
25 notes, NOTE45 to NOTE41 and NOTE20 to NOTE01: the second batch is never shown again.
With `notesLoadFirstPage()` hot-swapped into the installed webapp (JS and fragment,
then `carlos-ctl restart`), the check's added seventh step, which pages to 40, saves a
note through `#saveImg` and pages again, finds all 45 once each: **PASS** 7/7.

A 200 response that is not the fragment (`expired.jsp`, `domain-error.jsp`) used to be
inserted above the notes by the updater and stay there. The loader now records the
pane's first child before the insert and, when no fragment script ran, removes what was
inserted ahead of it. The check gained a step that answers one page fetch with a 200
"Your session has expired" page: the text does not remain in the pane, the fetch counts
as a failure with the indicator up, and paging continues to all 45 (**PASS**).

The pinned carlos-ctl 1.1.1 suite ran against the branch under Python 3.14
(`CARLOS_SRC`): 249 tests OK; `debian/assets/tests` (45) and the o19 manifest tests
also passed. The full `mvn test` on the branch in the same `ubuntu:26.04` JDK 25
container: 19157 tests, with 38 failures confined to the label/receipt/letter PDF and
image classes, all `UnsatisfiedLinkError: libharfbuzz.so.0` from the headless JDK;
those nine classes pass (92 tests) once `libharfbuzz0b`, `libfreetype6`, `fontconfig`
and `fonts-dejavu-core` are installed in the build container.

### Dashboard Assign Tickler date and time (2026-10-08, issue #4423)

`dashboard-display-playwright-checks.js` now asserts, in the Assign Tickler modal, that the Service Date and
Time pickers start (`.flatpickr-input`), that a date the server refuses (`31/12/2030`, set directly so the picker
cannot normalize it) raises an alert saying "Nothing was saved" and naming the service date, and that the picker's
`2030-12-31` is stored as entered. Run against a `2026.08.0~alpha19` package built from the fix branch (WAR
without DrugRef or the eForm renderer) and installed fresh into an Ubuntu 26.04 container with the demo dataset
(`carlos-ctl finish-install` was needed, as in the Docker note above; `carlos-ctl check` clean): **PASS** through
`:443`. With the pre-fix `drilldownDisplayController.js` swapped into the installed webapp the check **FAILS**
("pickers did not start"). Tomcat caches static files for longer than a few seconds, so wait before re-running
after replacing one.

### Rx fax pharmacy fixture validation (2026-10-08, issue #3607)

`release/2026.08` at `17c363e3` was packaged in an `ubuntu:26.04` container
(`dpkg-buildpackage -us -uc -b`, DrugRef from `debian/drugref.pin`, Chromium from
`debian/chromium.pin`, `carlos-ctl_1.1.1_all.deb` from `debian/carlos-ctl.pin`) and
installed with the section 3 preseed, demo data included, in a privileged
`ubuntu:26.04` container with systemd as PID 1. The container had no IPv6, so the
first nginx start failed on the stock `listen [::]:80` site exactly as section 2
describes; once the package had replaced it, `carlos-ctl finish-install` completed
and `carlos-ctl check` reported "All checks passed". The checks ran from the repo
mount with the section 6 environment.

On that install demo patient 1's active pharmacies are 3 and 6 (`4164000305`) and
10 (`7896541230`); none is blank. A watcher polled their fax column every 0.5 s
during each run:

| Run | Result |
|---|---|
| `rx-fax-reprint-represcribe`, unmodified `release/2026.08` | PASS, but `pharmacy-fax` reported `active: 3, seeded: []`: the real-looking numbers stayed in place for the whole run while ViewScript2 rendered them as the fax destination. |
| The three Rx fax checks with the shared fixture | PASS each; `active: 3, seeded: 3`; all three pharmacies held the run's `555…` number and were restored to the values above, `addDate` was unchanged across the three runs, and the journal directory was left empty. |
| `rx-fax-signature-stamp` killed with SIGKILL once staged | All three pharmacies stranded on its `555…` number (the state #3607 reported); a 0600 journal held the originals; the advisory lock was already free. The next `rx-fax-reprint-represcribe` reported `pharmacy-fax-recovery: journals 1, restored 3`, snapshotted the true originals and passed; the final values matched the table above. |
| `rx-fax-reprint-represcribe` started while `rx-fax-record-binding` held the fixture | Stopped with `pharmacy-fixture: Error (RX_FAX_FIXTURE_LOCKED)` before writing any row; the first run passed. |
| `rx-fax-record-binding` killed with SIGKILL once staged, then `rx-fax-signature-stamp` | Same recovery from the other direction: `journals 1, restored 3, kept 0`, then PASS. |
| `scripts/rx-fax-pharmacy-fax-fixture-integration-check.js` | 5/5 PASS against MariaDB 11.8 (own marked pharmacies: NULL, `''`, a trailing-space and a punctuated value, a deleted-but-linked pharmacy that must be covered and an inactive link that must not; `addDate` asserted unchanged after seeding, restoring and recovery). With the `addDate = addDate` clause removed it fails on "seeding must not restamp addDate". |

`rx-fax-record-binding` failed on the unmodified branch with one
`[login] pageerror: Error`: its own "inaccessible" fax-confirmation stub threw for
every `getElementById` id, and the dispatched load event also runs `setComment()`.
With the stub limited to the fax-result reads it passes, and the "inaccessible"
case still reports `passed: true`.

Wider runs on the same install: the `smoke` tier 12/12 (`login` rerun on its own
once `TEST_PASSWORD_HASH` from section 6 was exported), and the Rx and pharmacy checks plus the four
checks whose paired waits were settled 21/22. The exception,
`rx-interactions-renal-luc` ("No major interaction marker is shown ... for
ciprofloxacin + theophylline"), fails identically with the unmodified
`release/2026.08` script and is unrelated to this change.

### Promotion validation 2026.08.0-alpha19 (2026-10-08)

Validation of `release/2026.08` before its promotion to `main`: a local merge of
`release/2026.08` (9784de2710) into `main` (bef663c9a4), built and packaged as
`carlos-emr` and `carlos-emr-drugref` 2026.08.0~alpha19 with `carlos-ctl` 1.1.2, then
installed into an Ubuntu 26.04 systemd container for Ontario and for British Columbia,
both with the demo dataset. The defects it found are findings 136 to 147 in
[app-findings-log.md](app-findings-log.md).

**Environment.** The Ontario container was assembled by hand as in the OAuth record above
(privileged, host networking, cgroup2 bind on a hybrid host, `policy-rc.d` removed). The
British Columbia container was brought up by `scripts/deb-docker-validation.sh up`, which
now does those steps, stages the section 4 fixtures, performs the first-login reset and
writes `/root/suite-env.sh`. Three environment gaps cost reruns on Ontario and are now
written by the script:

- `login_lock=true`. With the default address-keyed lockout every check shares
  127.0.0.1, so `account-lockout-unlock` locked out every later check.
- The store exports (`DOCUMENT_DIR`, `INCOMINGDOCUMENT_DIR`, `OHIP_DISK_DIR`,
  `LETTER_DOCUMENT_DIR` and the rest), without which about 30 checks stop on a
  precondition.
- `STORED_DOCUMENT_EXPECT_CONTENT_UPDATES=true` (the package ships
  `ALLOW_UPDATE_DOCUMENT_CONTENT=true`) and `CARLOS_DISPOSABLE_VM=true`.

`SCREENSHOT_DIR` unset failed about 37 checks inside their failure handlers; the harness
now takes no screenshot when it is unset.

**Ontario, full suite** (489 checks, `EXPECT_FRONT_DOOR=true`): 370 PASS, 94 FAIL, 25 SKIP.

| Failures | Cause |
|---|---|
| 65 | Documented in their manifest notes as failing on 2026.08 (`get-reject-*`, `double-submit-*`, `boundary-*`, `authz-read-*`, `audit-log-*`, `concurrency-*`, `xss-poison-*` and others) |
| 10 | The environment gaps above. Eight passed when rerun with the variable set (`account-lockout-unlock`, `billing-on-group-disk-zero-total`, `consultation-list-filters`, `demographic-edit-update`, `document-pagination`, `incoming-pdf-extraction`, `patient-letters-envelopes`, `session-heartbeat-timeout`); `admin-role-management` needs `EXCLUSIVE=1`; `stored-document-mutations` passed its steps on rerun but its cleanup refused a fixture with an acquired note reference |
| 6 | Existing findings or failures known before this run: 54 (`report-daysheet-labs`), 103 (`clinical-forms-save-reopen`), `gap-provider-schedule-reason-privacy`, `contact-lifecycle`, `admin-jobs`, and `eform-groups`, which now fails on the 302 that #4130's POST/redirect/GET returns rather than on the 405/403 its note describes |
| 5 | Seed and demo-data differences from the devcontainer database: `episode-lifecycle` and `record-access` (`_newCasemgmt.episode` is `o` for doctor in the Flyway seed, `x` in `development.sql`), `form-print-pdf` (Lab Req 2007 is not in the Forms menu), `popup-opener-master-record` (the fixture patient has no postal code, so Update Record is refused), `tickler-note-dialog` (finding 143) |
| 3 | Fixtures this historical run lacked: `eform-corpus-soak`, `o19-migrated-smoke`, `encounter-legacy-note-soft-wrap` (CAISI; removed from the current suite per #5368) |
| 3 | Browser and front door: `double-submit-eform` (the check armed its unsaved-changes prompt with a `beforeunload` handler that removes itself while it runs, `{ once: true }`, and Chromium 154 shows no prompt for such a handler and logs a missing user gesture although the page had one; fixed in the check, which now disarms the handler from a timer), `export-content-eform-export-zip` (under the POSIX locale of the container, `LANG` unset, Chromium cannot map a UTF-8 name to the locale charset and names any download whose `filename*=` holds a non-ASCII letter "download" although `Content-Disposition` is valid; the old assertion depended on the runner's locale, and the check now asserts the header), `gap-provider-messenger-write-to-encounter` (the WAF answers 403 for `msgId=2147483648`) |
| 1 | Stale against the delta, fixed here: `gap-clinical-calculators-coronary` (#4398 refuses ages outside 30 to 75 instead of clamping); it passes |
| 1 | Not analysed: `boundary-demographic-search` (the sort form's keyword field timed out) |

The new `eform-email-two-windows` check fails at its third step (finding 140), as it
should until the defect is fixed.

**British Columbia** (`up`, then `suite`): `carlos-ctl check` clean. Smoke 9 of 12: `browser-surface`,
`document-upload` and `echart` time out because the eligibility menu covers the master
record's navigation links at their centre (finding 146). `billing-bc-associations` and
`billing-bc-simulation-encoding` PASS. `billing-bc-reprocess-bill` (new) passes Invoice List,
then fails on the adjust page's TypeError (finding 147); run past it, the GET refusal and
Settle steps pass and the note step fails on finding 145.

**Server-log audit.** Over the Ontario suite window, 596 ERROR or SEVERE events reduced to 66
signatures. After triage the baseline explains 53 of them (deliberate probes, the
environment, and findings 137 to 144); 13 stay unexplained, among them the stale-form
`uk_demo_ext` violation, the flowsheet `getMessages` state error, the `addEForm` NPE and
catalina's copies of JSP include failures.
The British Columbia window passed with 6 known signatures.

**Code review.** The 80 production commits in `main..release/2026.08` were read in seven
domain groups against the code as released, each finding traced in the source and, where
cheap, reproduced on the BC install. It found findings 148 to 170, eight of medium
severity: 148 and 149 (stored data rendered as HTML in the note revision popup and the lab
Row Display tooltips), 150 (OAuth scopes unenforced on the newly published API), 151
(prescription lists showing every dated copy), 152 (measurements saved with tomorrow's date
in the evening), 153 (a BC bill's provider blanked on save), 154 (Dashboard tickler dates
refused) and 168 (a failure after an eForm is stored reported as a duplicate submission).
The other fifteen are low. `xss-poison-note-history` covers 148 and fails as it should.

### Harness damage found by the shrink-aware residue audit (2026-10-09)

`--residue-audit` now reports a table that has FEWER rows after a run as well as one that has more (`rows removed`), and a
comparison of the demo artifact (`demo-additive-on.sql.gz`, loaded into a scratch schema) with the live database found the
damage below on the Ontario validation install. It is damage the Playwright harness did to a disposable install, not an
application finding; each item was repaired from the artifact or by owned key, and the check that caused it was fixed.

| What was wrong | Cause | Repair |
|---|---|---|
| The demo's `providerLabRouting` row for HL7 lab 22 (id 24, provider `0`, status `N`, comment "Lab unlinked from incorrect demographic number: 1", timestamp 2023-09-01 21:19:22) was gone: 171 HL7 routing rows against the artifact's 172. A `table_modification` row (type `delete`) recorded it, and the demo has none. | `lab-acknowledge` acknowledged demo lab 22 (48 acknowledge rows in 16 runs, 2026-10-08 20:03 to 23:14); the application deletes the provider-0 routing rows of a lab on acknowledge (`CommonLabResultData:619-629`) and the check restored only the row it had added. | The row re-inserted exactly as the artifact has it (all 176 routing rows now equal the artifact's, compared column by column); the `table_modification` row removed and its counter reset. `lab-acknowledge` now copies the demo lab into a lab of its own and acknowledges the copy, removing it and everything the review wrote for it. |
| 9 `providerLabRoutingLock` rows on lab numbers 22, 24, 29, 31, 33, 35, 54, 63 and 82 (and 3 more, 94, 97 and 125, made by this round's audit runs before the checks were fixed). The demo artifact has no lock rows, and every timestamp is after the install's first `log` row (2026-10-08 12:12:25). | The lock is keyed by the number alone. Checks that route an owned document write it for the document's number, which the demo's HL7 labs also use (document numbers 22 and up, labs 1 to 172); lab 22's is the acknowledge above. | Removed by key. `detached-delete-forward-favourites`, `document-upload`, `inbox-file-forward`, `audit-log-document-read` and the stored-document mutation fixture (`stored-document-mutations`) now remove the lock rows written after a mark taken before the check wrote anything (`scripts/lib/document-residue.js`). |
| 4 chart notes "Document ... created at ... by doctor ..." (provider -1) with their `casemgmt_note_link` rows, 6 `queue_document_link` rows for documents that no longer exist (the artifact has 2) and 9 `carlos-upload-probe-*.pdf` files in `DOCUMENT_DIR`. | Uploading a document through the UI files the note, its link and the Inbox queue link; `document-upload` and `audit-log-document-read` deleted the document rows and nothing else. | Removed by key and by file name. The two checks now remove them (and `document-upload` its uploaded files). |
| 15 `patientLabRouting` rows (`DOC`, document numbers 65 to 80, patients that no longer exist, created 2026-10-08 20:04 to 23:14) and 3 `ctl_document` rows for documents 4953 to 4955 (module `providers` 999998 and `demographic` 2147483647, the harness's missing-patient number). None is in the artifact and no document with those numbers exists. | Left by earlier runs of document checks whose cleanup missed them; each of the 36 document-related checks audited this round now leaves nothing of the kind, so the source is a version of a check that has since changed. | Removed by key (id above the artifact's highest, document numbers that do not exist). |
| 1 `DigitalSignature` row (the provider's signature image, 235 KB) and 2 more "Document ... created" notes with their links. | `consult-attachment-ownership` (saving a consultation stores the signature; deleting the request keeps it) and `boundary-document-text` (UI uploads). | Removed by key; both checks now remove them. |

The claim that stood here until the next round, that every other differing table "differs because the demo's name sanitization and date shifts
are applied after the artifact loads", had not been checked table by table, and it was wrong. The record below replaces it.

### Demo records the harness changed, found by comparing the artifact table by table (2026-10-09)

The shrink-aware audit only sees a table whose row count moved during one run. A check that rewrites a demo row in place (a Master
Record save, an allergy added, a note signed) moves no count, and a later run does not see that the earlier one did it. The only
witness is the demo dataset itself, so this round compared the whole installed database with the artifact the install was loaded from.

**Method.** The artifact (`demo-additive-on.sql.gz`) and the companion pieces `carlos-ctl demo-data` applies after it were loaded into a
scratch schema (each table cloned from the live one with `CREATE TABLE LIKE`; Flyway-seeded rows win on a key collision, as in the real
load, because the artifact is `INSERT IGNORE`). For every table, the full rows were compared both ways with `SELECT <columns> EXCEPT
SELECT <columns>`, leaving out the `ON UPDATE CURRENT_TIMESTAMP` columns, which both sides stamp at load time. A table the artifact
does not carry is Flyway data and was not compared. The difference was then attributed to a check by running the 91 checks that touch the
chart, the schedule, documents, prescriptions, forms or consultations one at a time under `--residue-audit` with a `CHECKSUM TABLE` of
every table before and after each run. The scratch schema was dropped at the end.

| What was wrong (live against the artifact) | Check | Repair |
|---|---|---|
| Demo patient 1's chart: 2 archived Social History notes (594, 655) with their `casemgmt_issue_notes` rows (593 notes against the artifact's 591; 147 links against 145), `casemgmt_cpp` row 1's `socialHistory` and `update_date`, the `update_date` of notes 27 and 28, the encounter-note draft `casemgmt_tmpsave` 280278 missing (a chart open consumes it), and 2 `eChart` rows (the artifact ships none) | `echart` (archived instead of removed; `cancel` posted over the demo draft), `echart-print` (deleted the draft) | Notes, links, extension and lock rows removed; the columns restored from the artifact; 280278 re-inserted from it; the eChart rows removed. Patient 1's `casemgmt_note`, `casemgmt_issue_notes` and `casemgmt_tmpsave` were then compared with the artifact and are equal, row for row |
| Allergy 1, the demo's "No Known Drug Allergies" (`archived` and `lastUpdateDate`), and 2 allergy rows on demo patient 2 | `allergy-add-penicillin` (the application archives the "No Known Drug Allergies" row when an allergy is added), `allergy-rx-alert` | Row 1 restored; rows above the artifact's highest id removed |
| Demo patient 1's `demographic` row (`province`, `newsletter`, `residentialProvince`, `lastUpdateDate`), 20 `demographicExt` rows (`date_time`), 100 `demographicExtArchive` rows and the `demographicArchive` rows | `clinical-freetext` (saved the Master Record twice a run), `browser-surface` | Restored from the artifact; the archive rows above the artifact's highest id removed |
| 2,767 `EFormDocs` rows of the demo with `deleted` flipped, 2 `eform_data` instances, their `eform_values` and 3 `eform` templates left soft-deleted (the application only marks a template or an instance removed) | `eform-render`, `eform-saved-render`, `eform-test-pattern`, `eform-apcache-renderer`, `eform-consultation-acceptance`, the `eform-rtl-*` checks. The demo ships attachment rows for instance numbers 247 to 1063 that no `eform_data` row owns; an instance saved at one of those numbers inherits them, and removing the instance marks them deleted | `deleted` restored from the artifact; instances, values and templates removed by key |
| 24 `demographiccust` and 82 `eChart` rows for owned patients that no longer exist | `runWorkflow`'s default cleanup omits both tables | Removed (a follow-up: add them to the default cleanup) |
| `DigitalSignature` rows (the provider's signature image, a foreign key to `demographic`) and `consultationRequestExt`, `consultationRequestExtArchive` and `consultationRequestsArchive` rows whose request was deleted | `consultation-print-preview`, `consultation-request-create` and `consultation-signature-submit` (the request was deleted and nothing else) | Removed |
| `appointmentArchive` (4), `casemgmt_issue` (1), `form_boolean_value` (434), the `dates_reprinted` and `lastUpdateDate` of two demo prescriptions, the `addDate` of the demo's pharmacy links | `echart-note-sign-bill`, `schedule-quick-search-appointment`, `cpp-note-extension-archive`, `form-rourke2017`, `prescription-signature`, `rx-preview-pharmacy` | Removed or restored from the artifact |
| The `pronoun` of 109 demo patients (124 by the end of the round) and the `gender` of 2, NULL in the artifact and `''` live, `lastUpdateDate` unchanged | not a check's write: the application (finding 266). Opening a patient's Master Record or finding one in the schedule's Search flushes `NULL` to `''` | Restored from the artifact. Pinned by `demographic-open-writes-nothing` |

The first comparison, made before any check was run again, found the patient 1 chart, allergy 1, the patient 1 demographic row, the
eForm, `demographiccust` and `eChart` differences and the `pronoun` rewrites. The allergy rows of demo patient 2, the consultation
rows, the `appointmentArchive`, `casemgmt_issue`, `form_boolean_value`, prescription and pharmacy differences and 40 more archive rows appeared
only when the sweep ran the check that writes them once more, which is the evidence for naming it; they were repaired the same way.

**What is left, and why it is not damage.** After the repair the tables that still differ from the artifact are `hash_audit` and
`log` (they grow on every run), and rows whose differences were read one by one: the Flyway seed wins over the artifact on a key
collision (`INSERT IGNORE`), so `provider` (the seeded test provider has an empty `team` where the artifact has "Doctors"),
`program`, `program_provider`, `serviceSpecialists`, `issue`, `PreventionsLotNrs`, `mygroup` (the seeded "IT Support" group),
`ProviderPreference` and 3 `appointment` rows are the seed's; and the test provider's quick list (`quickListUser.lastUsed`)
is stamped by the Echart navbar checks. The earlier sentence, that these differences are explained by name sanitization and date
shifts, was wrong: they have the causes just listed.

**What changed in the harness.** Checks that wrote a demo record now create a FAKE patient of their own (`lib/owned-patient.js`: last
name = a `FAKE-PW` run marker; deleted by the patient's key, then asserted gone): `echart` (seeds 45 notes for pagination),
`echart-print`, `echart-note-sign-bill`, `cpp-note-extension-archive`, `allergy-add-penicillin`, `allergy-rx-alert`,
`clinical-freetext`, `browser-surface`, `demographic-edit-update`, `consultation-print-preview`, `consultation-request-create`,
`consultation-signature-submit`, `eform-render`, `eform-saved-render`,
`eform-test-pattern`, `eform-apcache-renderer`, `eform-consultation-acceptance`, `eform-rtl-attachment-routes`,
`eform-rtl-print-pdf`, `form-rourke2017` and `schedule-quick-search-appointment`. Two checks keep demo patient 1 on purpose, because they assert
that patient's attachments, and remove what they saved by number (`lib/eform-instance-residue.js`): `eform-rtl-attachment-pdf` and
`eform-rtl-attachment-types`. Two keep the demo prescription and pharmacy links the install is documented to use and write the audit
columns the application stamped back exactly (`lib/demo-timestamp-restore.js`): `prescription-signature` and `rx-preview-pharmacy`.
`lab-acknowledge`'s copy of the demo lab moved into `lib/owned-lab.js`, which has a unit test of its SQL shapes. `document-residue.js`
deletes the `casemgmt_note_ext` rows of a "Document ... created" note only for provider `-1` and that note text, and
`audit-log-document-read` and `boundary-document-text` register the stored file for removal before they remove the document rows.

**Checks that still write to demo patients 1 and 2 (not converted).** Twenty checks were left on a demo patient. They add rows
keyed to demo patient 1 or 2 (a tickler, an appointment, a measurement, a prescription, a message), and remove or restore them by the
keys below. They were not moved to an owned patient, and what holds them to "no residue" is the residue audit plus a `CHECKSUM TABLE`
of every table, equal before and after one run of each on 2026-10-09. That is evidence from one run, not an enforced property: the
audit counts rows, so a leftover or a removed row shows, and an in-place rewrite of a demo row does not (that is what the artifact
comparison above is for). A regression in one of them would show only in the next artifact comparison.

| Check | Demo patient it writes against | What it removes or restores, and the key |
|---|---|---|
| `appointment-lifecycle` | 1 | `appointment` and `appointmentArchive` rows, by the run marker in `reason` or `notes` |
| `next-appointment-lookup` | 1 | `appointment` rows, by the run stamp in `notes` |
| `consultation-lab-attachment-rows` | 1 | `consultdocs` by `requestId`, then the request by `requestId` and its stamped `reason` |
| `document-upload` | 1 | the uploaded `document`, `ctl_document` and `providerLabRouting` rows by document number, and the note, link, queue and lock rows the upload filed above a mark (`lib/document-residue.js`), plus the stored files |
| `echart-note-editor` | 2 | its stamped encounter-note draft (`casemgmt_tmpsave`, by provider, patient and the run stamp in the note text), and its note lock by session id |
| `echart-vitals-bmi` | 1 | `measurements` rows, by `id` |
| `measurement-validation` | 1 | `measurements` rows, by `id` |
| `eform-rtl-attachment-behavior` | 1 | the instances it saves: `EFormDocs`, `eform_values`, `eform_data`, by `fdid` |
| `eform-subject-preservation` | 1 | its template and instances: `EFormDocs`, `eform_values` by `fdid`, `eform_data` by `fid`, `eform` by `fid` and form name |
| `form-labreq-practitioner-no` | 1 | the `formLabReq07` row, by `ID` |
| `lab-requisition-links` | 1 | `labRequestReportLink` rows, by the link it created |
| `messenger` | 1 | `msgDemoMap` and `messagelisttbl` rows by the ids it created, the message by `messageid`, and the `groupMembers_tbl` row it staged |
| `patient-messenger-context` | 1 and 2 | `msgDemoMap` and `messagetbl` rows, by message id |
| `prevention-brand-picker` | 1 | `preventions` and `preventionsExt` by id; the `CVCMedication`, `CVCMapping` and `CVCImmunization` rows it staged, by SNOMED code |
| `rx-fax-record-binding` | 1 | `drugs`, `prescription` by `script_no`, its `DigitalSignature` by id, `FaxClientLog` and `faxes` by fax id and fax line, and the sender `fax_config` row it added, by id |
| `rx-fax-reprint-represcribe` | 1 | `drugs` and `prescription` by `script_no`, `DigitalSignature` by id |
| `rx-fax-signature-stamp` | 1 | `drugs`, `prescription` by `script_no`, `DigitalSignature` by id, `FaxClientLog`, `faxes` and the sender `fax_config` row, as `rx-fax-record-binding` |
| `tickler-attachments` | 1 | the ticklers it makes: `ticklerdocs`, `tickler_comments`, `tickler_update`, `tickler`, by tickler number; it also stages a `secObjPrivilege` value and moves a lab routing row to the patient, and puts both back |
| `tickler-crud` | 1 | the stamped tickler, its notes and links, by patient and stamp (`lib/tickler-fixture-cleanup.js`) |
| `tickler-note-dialog` | 1 | the stamped ticklers, notes and links, by patient and stamp (`lib/tickler-fixture-cleanup.js`) |

Three details cost a rerun each when the checks moved to an owned patient. The schedule's quick search lists only patients admitted to
one of the login's programs (`PROGRAM_DOMAIN_RESTRICTION`), so `schedule-quick-search-appointment` admits its patient; the Master Record
refuses a blank Canadian postal code, so `browser-surface` stores one; and `lib/owned-patient.js` finds a consultation request's
extension and archive rows through the request, so the removal has to run before a check deletes the request itself.


### Re-validation on the 2026.09.0~snapshot26 package (2026-10-09, after merging `release/2026.08`)

`release/2026.08` had moved from the alpha19 candidate to `0c43d2f862` (11 commits, among them fixes for findings 140, 150, 152, 173,
176 and 214). The head was packaged unstamped (`dpkg-buildpackage -us -uc -b -nc` in the `carlos-builder` image, the DrugRef WAR built for the alpha19
package, since `debian/drugref.pin` did not change, `carlos-ctl` 1.1.2 from `debian/carlos-ctl.pin`) as `2026.09.0~snapshot26`, and
installed over the running alpha19 with `dpkg -i` so the container, its database and the demo dataset were kept. Flyway applied no
migration; `carlos-ctl check` reported "All checks passed". The checks ran from the merged PR tree copied into the container.

| Entry | Before (alpha19) | On snapshot26 | Finding |
|---|---|---|---|
| `eform-email-two-windows` | known-fail | **passes** | 140, fixed by #4444 |
| `billing-on-premium-payment-date` | known-fail | **passes** | 173, fixed by #4442 |
| `flowsheet-patient-customization` | known-fail | **passes** | 176, fixed by #4459 |
| `form-rourke2020-growth-measure-date` | known-fail | **passes** | 152, fixed by #4443 |
| `oauth-rest-surfaces` (the pinned scope step, from the pre-merge script) | known-fail | **passes** | 150, fixed by #4461 |
| `oauth-rest-surfaces-scope-list` (the pinned `%20` step, from the pre-merge script) | known-fail | **passes** | 214, fixed by #4461 |
| `allergy-add-penicillin`, `allergy-add-penicillin-shortcut-id` | known-fail | still known-fail | 178, 215 (#4446 and #4455 did not fix them) |
| `admin-api-keygen`, `patient-photo-upload`, `lab-manual-entry-cumulative`, `double-submit-eform`, `audit-log-chart-read` | known-fail | still known-fail | 163, 156, 149, 168, 141 |
| `pathnet-status` | known-fail on BC | skipped: this is the Ontario install | 165, not re-run |
| `rx-unique-medication-list` (new in the release, for #4420 / finding 151) | not present | fails at its precondition | needs `CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true` in carlos.properties, which the install does not set |

The five fixed findings' pins and the OAuth `scope-list` entry were removed from the manifest, and their log rows are now `fixed`. The
release's own `oauth-rest-surfaces` replaced the pre-merge script (it covers the access modes and scope enforcement of #4461), so the
`OAUTH_PIN` mechanism and its `package.json` script are gone. The `%20` scope list is exercised by that script in its `scoped` mode only.

**Harness defects the residue audit found in this round** (not application defects; repaired and re-run to "no residue"):

- `billing-on-premium-payment-date` left two `raheader` and two `radetail` rows per run. Its finding-173 section keyed its cleanup on
  the premium fixtures' filename list, which the base's merged change had narrowed; the two RA fixtures are no longer in it. They now
  have their own ownership key and a filename-length assertion. The four rows two earlier runs left were removed by key.
- `lab-upload`, `lab-upload-rollback` (which reuses the upload workflow) and `lab-upload-signed-feed` left one `providerLabRoutingLock`
  row per filed lab: the upload path writes it and no cleanup removed it. The cleanups now delete it by lab number; the four orphan rows
  were removed.

Re-run after the fixes, each alone under `--residue-audit`: "no residue" for all four checks.

Two more harness notes from the review round that followed, both on the same snapshot26 install:

- `get-reject-rourke-form` left 434 `form_boolean_value` rows per save (the Rourke form writes its ticked boxes there, keyed by the
  record's id, and the check deleted only the `formRourke2017` row). The cleanup now removes them first; the 868 orphans two runs had
  left were removed, and a re-run reports "no residue".
- `clinical-forms-save-reopen-vascular-tracker-script` reports `failed-elsewhere` on about one run in four instead of `known-fail`:
  a console error "Failed to load resource ... 400" from the Save that finding 254 refuses sometimes lands inside the window in
  which the check reads the page's problems. It does so with the old wait and with the wait for the Save navigation that
  CodeRabbit asked for (4 runs each, 1 of 4 failed elsewhere in each), so it predates that change. It is not fixed here.

### Legacy MDS lab display validation (2026-10-14, issue #4567)

`release/2026.08` at `e9ce38de` plus the #4654 fix branch was packaged unstamped as `2026.09.0~snapshot26`. The CARLOS WAR was
compiled on the host with the `debian/rules` Maven flags, and `dpkg-buildpackage -us -uc -b` ran in an `ubuntu:26.04` builder
with `CARLOS_WAR`. DrugRef was built on the host from the commit `debian/drugref.pin` names (`1941e14`) and passed as
`DRUGREF_WAR`, because Maven Central answered 429 to the builder container. carlos-ctl was 1.1.2 from its release. The packages
were installed fresh with `scripts/deb-docker-validation.sh up` (demo dataset, Ontario; `carlos-ctl check` reported "All checks
passed"). Behind an egress proxy that dropped some parallel apt downloads, `BASE_IMAGE` named an `ubuntu:26.04` derivative whose
only change is `Acquire::Retries "8"` with `Acquire::Queue-Mode "access"` and pipelining off.

| Run | `legacy-lab-display-mds` |
|---|---|
| fixed packages | display (two results with their own values, the note, no `#mdsLoadFailed` banner), acknowledge and the picker pass; stops at Forward: `known-fail` on finding 184 |
| pre-fix MDS classes and `SegmentDisplay.jsp` swapped into the installed webapp | fails at the display step with the error page (finding 194, as reported) |
| only `MdsOBXDaoImpl` put back to an entity query | fails at the display step: "shows 2 result rows for the seeded test … Glucose, expected 1" |

`legacy-lab-display` (CML) was unchanged: `known-fail` on finding 184. `legacy-lab-display-pathnet` SKIPs on Ontario. The smoke tier
passed 12/12. After the fixed classes were restored, the journal held no MDS error; the server-log audit's remaining unexplained
signature was `getMatchingCMLLabs (ClassCastException)`, raised by the CML check's page (finding 197).

The swaps used `cp` and `touch` on the installed JSP and a `carlos-ctl restart`. After a restart, Jasper recompiles a JSP whose
source is newer than its compiled class, so Tomcat's work directory does not need clearing.

A follow-up covered a report with versions whose older version cannot be read. Two FAKE versions of one accession were seeded
(`1988000001`, `1988000002`, removed after); the older one had two `mdsPV1` rows, so its load failed with "Duplicate row was found".
Opening the newer one showed only its own routing status, and the older version's status lines were silently missing. With the
per-version warning in `SegmentDisplay.jsp`, the page shows "Version: v1 — Part of this lab report could not be loaded…" in their place.

### Patient photo bound to the posted patient (2026-10-14, issue #4546)

`ClientImage2Action` now acts on the `demographicNo` that each form of the Client Image Manager posts, never on the
session-wide `clientId`, and checks `_demographic` w for that patient plus `isAllowedAccessToPatientRecord` first
(finding 156). Run against a `2026.09.0~snapshot26` package built from the fix branch and installed fresh into an
Ubuntu 26.04 container with the demo dataset (`carlos-ctl check` clean; the installer's transient "NOT ready to use"
came from an nginx reload in a sandbox without IPv6 and left no marker): `patient-photo-upload` **PASS**, all 15
steps, including the finding-156 step, Upload in the first of two open managers, a CSRF-valid Clear Photo POST that
names no patient, and a doctor login locked out of the second patient (refused 403, photo kept; the unlocked control
clears). Through the suite runner it is a plain PASS with no expected-failure pin, and the smoke tier passed 12 of
12. With the pre-fix `ClientImage2Action.class` and `uploadimage.jsp` swapped into the installed webapp (Tomcat's
compiled JSP removed, service restarted) the check **FAILS** at "Clear Photo does not post the patient the manager
was opened for"; a scratch copy that read the patient from the popup's URL and kept going showed the old behaviour
itself: Clear Photo in the first manager deleted the second patient's photo, Upload went to the second patient, the
patient-less POST was answered as a success and the locked login was served (HTTP 200).

### Schedule group Delete and View groups Save/Delete (2026-10-15, issue #4515)

Finding 80. Administration ▸ Schedule Management ▸ Search/Edit/Delete Groups ▸ Delete answered HTTP 500 because
`adminnewgroup.jsp` read the CSRFGuard token as a group member. Preferences ▸ View groups ▸ Save and Delete left a blank
`/provider/providercontrol` page because they ran inside that page's server-side include, which ignores a redirect.
`release/2026.08` at 244556ad plus the fix branch was packaged as `2026.09.0~snapshot26`, the same way as the MDS run above.
The CARLOS WAR was compiled on the host with JDK 25 and the `debian/rules` Maven flags. DrugRef was built on the host from
`1941e14`. `dpkg-buildpackage -us -uc -b` ran in an `ubuntu:26.04` builder with `CARLOS_WAR` and `DRUGREF_WAR`, and
`lintian --fail-on error` passed. carlos-ctl was 1.1.2 from its release. The packages were installed fresh with
`scripts/deb-docker-validation.sh up` (Ontario, demo dataset, the retrying `BASE_IMAGE`). `carlos-ctl check` reported "All
checks passed"; the installer's transient "NOT ready to use" left no marker.

| Run | `my-groups` | `get-reject-provider-groups` |
|---|---|---|
| fixed packages | PASS, all 8 steps. The admin Delete posts its CSRF token, answers 200 with the notice and removes the ticked row. View groups Save and Delete land on the group list. | PASS. `DeleteMyGroupMembers` and `SaveMyGroup` answer 405 to GET and HEAD; the retired include routes write nothing. |
| pre-fix `adminnewgroup.jsp` swapped in | FAILS: "Search/Edit/Delete Groups ▸ Delete answered HTTP 500" | not run |
| pre-fix `providernewgroup.jsp`, `providersavemygroup.jsp` and `providercontrol.jsp` swapped in | FAILS: "Save did not return to the group list (left on /carlos/provider/providercontrol)" | not run |

The first fixed run also surfaced a latent error on the deletion notice, which the 500 had kept anyone from reaching:
`setfocus()` focused a group-name field the notice does not render. It is guarded in the same change.

The other checks that touch group routes also ran on the fixed packages:
- `browser-surface`, `schedule-setting`, `appointment-group-copy-cut`, `report-age-sex-visit` and
  `csrf-runtime-form-month-view-group` pass.
- `xss-poison-admin-detail` is `known-fail` on finding 122.
- `report-daysheet-labs` fails on finding 54, as its suite notes expect; its group day-sheet step passes.
- `admin-role-management` refuses to run without an exclusive-deployment opt-in.
- `appointment-group-paste-restriction` SKIPs on a missing fixture.

The smoke tier passed 11 of 12. `echart` fails at "a Social History item and an encounter-note draft carrying WAF-scored text
save and refresh", timing out on `encounter/displayIssues`. Unmodified `release/2026.08` (244556ad) was packaged and installed
the same way, and the same `echart` script fails there at the same step, so this change did not cause it.

### Allergy class shortcuts validation (2026-10-15, issue #4576)

`release/2026.08` at `378db4ed` plus the #4576 fix branch was packaged unstamped as `2026.09.0~snapshot26`.
`dpkg-buildpackage -us -uc -b` ran in an `ubuntu:26.04` builder. DrugRef was built from a checkout of the commit
`debian/drugref.pin` names (`1941e14`, passed as `DRUGREF_SRC`). carlos-ctl was built from its `1.1.2` tag, with a `1.1.2`
changelog stanza stamped in the throwaway worktree the way its release workflow stamps it, because the tag's own stanza
reads `1.1.2~dev1`. The packages were installed fresh with `scripts/deb-docker-validation.sh up` (demo dataset, Ontario;
`carlos-ctl check` reported "All checks passed"). The same proxy workaround as the MDS validation above applied, and the
validation image was built with `DOCKER_BUILDKIT=0`, because BuildKit's metadata lookup of `ubuntu:26.04` hit Docker Hub's
rate limit.

The packaged DrugRef holds 44452 and 44159, the ids the shortcuts used to post, as a multivitamin brand (category 12) and a
fluoxetine product (category 11). It still carries AHFS (PENICILLINS `08:12.16`, SULFONAMIDES `08:12.20` and `52:04.08`).
It has no ATC class named PENICILLINS, and its ATC class named SULFONAMIDES is `G01AE`.

| Run | Result |
|---|---|
| fixed packages | `allergy-class-shortcut-alert` (new) passes all 7 steps: Amoxil (J01CA04) and Septra (J01EE01) as the issue asks, HP-PAC (A02BD07) and BLEPHAMIDE (S01CA02) through DrugRef's AHFS class, and Biaxin (J01FA09) clear. `allergy-add-penicillin` and `allergy-add-penicillin-shortcut-id` pass with their expectedFailure entries removed. |
| pre-fix `RxDrugData` classes swapped into the installed webapp | `allergy-class-shortcut-alert` fails at the Amoxil step: only the old shortcut's row warns, matched by DrugRef's AHFS name |
| pre-fix `RxDrugData`, `RxAddAllergy2Action`, `RxAddReaction2Action` and the three allergy pages swapped in | `allergy-class-shortcut-alert` fails at its first step; `allergy-add-penicillin-shortcut-id` fails on the type code |
| the fix's first version of `RxDrugData` (ATC prefix only for a new shortcut allergy) swapped in | `allergy-class-shortcut-alert` fails at the HP-PAC step: only the old shortcut's row warns |

The first three rows ran on packages of the fix's first commit. Review then found that a new shortcut allergy was decided by
its ATC prefix alone, and the fix now also asks DrugRef about it under both class names. The last row and the first row's 7
steps ran on packages rebuilt from that commit and reinstalled over the first ones (`apt-get install --reinstall`;
`carlos-ctl check` clean). On this extract the products the AHFS classes reach outside J01C and J01E are A02BD07, A07EC01,
D10AB52, G01AE10, J01RA02 and S01CA02.

With the fixed files restored, the following also passed: `allergy-save-retry`, `allergy-rx-alert`, `allergy-custom-lifecycle`,
`allergy-injected-form-csrf` (its Sulfa step now expects the ATC class row, and the NKDA entry is still archived),
`allergy-stale-amend-refused`, `concurrency-allergy-amend`, `double-submit-chart-adds`, `drug-search`, `csrf-runtime-forms`,
`demographic-cds-import`, `cds-export-lab-documents` and `export-content-chart-print-sections`.
The smoke tier passed 12/12, and `scripts/deb-server-log-audit.sh` found no unexplained signature (8 known, all provoked on
purpose by the checks that ran; no `RxAddAllergy2Action` or allergy-check error).

On the rebuilt packages the same allergy, CSRF, CDS and export checks passed again, with the smoke tier at 12/12 and the
server-log audit clean. One run of `csrf-runtime-forms` failed at its eForm Groups step. The modal's Delete link was replaced
while it was being clicked ("element was detached from the DOM"), and the check passed when run again. That step does not
reach the allergy code.

### Write-integrity guards and stale Master Record edits (2026-10-15, issue #4225)

The six #4225 workflows still failing on `release/2026.08` were `double-submit-appointment`, `double-submit-billing-on`,
`double-submit-demographic-add`, `double-submit-admin-adds`, `concurrency-demographic-edit` and
`concurrency-demographic-ext-insert`. `release/2026.08` at `c793fb04` plus the fix branch was packaged unstamped as
`2026.09.0~snapshot26+issue4225.N`. The CARLOS WAR was compiled on the host with JDK 25 and the `debian/rules` Maven flags.
DrugRef was built on the host from the commit `debian/drugref.pin` names (`1941e14`). `dpkg-buildpackage -us -uc -b` ran in an
`ubuntu:26.04` builder with `CARLOS_WAR` and `DRUGREF_WAR`. carlos-ctl was 1.1.2 from its release. Each build was installed
fresh with `scripts/deb-docker-validation.sh up` (Ontario, demo dataset, `BUILD_CA_BUNDLE` for the egress proxy's CA);
`carlos-ctl check` reported "all checks passed", and the installer's transient "NOT ready to use" left no marker.

Build `.1` packaged the fix's first commits. Build `.2` added the review fixes (per-patient `_demographic` check before
the conflict page, transactions the claim observes on Add Demographic and Add Service). The two later commits, the
Name Used version and `LogSafe` on the update warnings, change `DemographicEditVersion` and `DemographicUpdate2Action`
only. Their compiled classes were copied into the build `.2` webapp and the service restarted, so the second run tested
the branch head.

| Check | build `.1` | build `.2` + head classes | `release/2026.08` classes and JSPs swapped in |
|---|---|---|---|
| `double-submit-appointment` | PASS | PASS | FAILS: the slow-response re-click booked 2 appointments |
| `double-submit-billing-on` | PASS | PASS | FAILS: double Enter and the slow re-click each wrote 2 headers and 2 item sets |
| `double-submit-demographic-add` | PASS | PASS | FAILS: reloading the result page registered a second patient |
| `double-submit-admin-adds` | PASS | PASS | FAILS: back-to-back clicks, the slow re-click and the reload each added the service twice |
| `double-submit-intentional-adds` (new) | PASS | PASS | FAILS: "Reloading the confirmation added the service again" |
| `concurrency-demographic-edit` | PASS | PASS | FAILS: the stale save reverted the other session's phone number to blank |
| `concurrency-demographic-ext-insert` | PASS | PASS | FAILS: HTTP 500 (`uk_demo_ext`), the whole save rolled back |
| `demographic-stale-edit-recovery` (new) | PASS | PASS | FAILS: "A stale Update Record answered HTTP 500, expected the 409 conflict page" |

The swap used the classes compiled from `c793fb04` against the packaged WAR's libraries and that commit's five form JSPs,
then `carlos-ctl restart`. After the fixed files were restored, the target checks passed again.

On build `.2` with the head classes, these demographic, Add Service and replay regressions passed: `demographic-add`,
`demographic-edit-update`, `demographic-master-crud-smoke`, `master-record-tabs`, `demographic-gates`,
`gap-records-demographic-add-fields`, `gap-records-demographic-edit-clinical`, `consultation-services-admin`,
`get-reject-consult-config`, `clinical-freetext`, `echart-print` and `echart-new-patient-notes`.
`xss-poison-master-record` is `known-fail` on finding 117. Four failed in ways their manifest notes or the diff
account for:
- `waiting-list` fails at its first step, as its notes expect, because `edit.jsp` renders the list read-only.
- `boundary-demographic-text` fails at its last step on the silently truncated `pref_name`, pronoun and gender, as
  its notes expect.
- `phi-in-error-pages` misses two cells in code this change does not touch: `demographic/printDemoLabelAction`
  answers 500 instead of 400, and `admin/DemographicMergeRecord` answers 200. The guarded routes answered as provoked.
- `waf-clinical-text-corpus` fails at its prevention row with the harness error "Invalid URL". Its appointment add
  and update rows, through the guarded `AddRecord`, pass.

On build `.1` the billing and appointment regressions passed: `billing-on-submit`, `billing-on-group-disk-zero-total`,
`billing-review-failed-calculation`, the five `gap-billing-*` form checks, `appointment-patient-typeahead`,
`schedule-quick-search-appointment`, the three `gap-provider-appointment-*` booking checks, `popup-opener-day-sheet`
and `echart-note-verify-appointment-status-billing`. `csrf-negative-matrix` passed its appointment, demographic and
Ontario bill families with the new tokens dropped from the replay. Four others did not pass:
- `audit-log-billing-on` fails at its last step on the missing audit row, as its notes describe.
- `authz-write-role-matrix-billing` is the pinned `known-fail` on finding 199.
- `authz-write-role-matrix` stops at its allergy family, and `csrf-negative-matrix` at its prevention family. Both
  replay a token an earlier guard already spent: the allergy `saveToken` (#4390) and `carlosPreventionSubmission`
  (#4455). Those families need a freshly rendered token, as the eForm family has; neither action is in this change.

After the swap was undone, `double-submit-appointment`, `double-submit-demographic-add`,
`concurrency-demographic-ext-insert` and `demographic-stale-edit-recovery` passed again, and the smoke tier passed 11 of 12.
`echart` failed at "a Social History item and an encounter-note draft carrying WAF-scored text save and refresh", the step
the #4515 validation above saw fail the same way on unmodified `release/2026.08`. The server-log audit over that window
found no unexplained signature (6 known). Over the whole session the audit's unexplained signatures were
`DemographicLabelPdf` (the `phi-in-error-pages` probe of `printDemoLabelAction`), a `ClientAbortException` from a provider
signature image, and two `uk_demo_ext_single_value` violations logged during the deliberate pre-fix run.

After the CodeRabbit review (0f9d1f9f: the Add Service id check and unconfirmed repeat, the Add Demographic post-commit
error log, and the neutral refusal-page title and conflict wording in all five bundles), the build `.2` install was set
up fresh again. The head's `DemographicEditVersion`, `DemographicUpdate2Action`, `DemographicAddRecord2Action` and
`EctConAddService2Action` classes and the five `oscarResources_*.properties` bundles were copied in. All eight #4225
checks above passed, together with `demographic-add`, `demographic-edit-update`, `gap-records-demographic-add-fields`,
`consultation-services-admin` and `get-reject-consult-config`. The session's container restarted once during this run;
the stopped validation container was started again with its copied files intact, and the remaining checks were run then.

### Billing History Unbill decides from the stored status (2026-10-15, issue #4538)

The #4538 fix branch, cut from `release/2026.08` at `378db4ed`, was packaged unstamped as `2026.09.0~snapshot26`. The CARLOS WAR
was compiled on the host with the `debian/rules` Maven flags (JDK 25), and `dpkg-buildpackage -us -uc -b` ran in an
`ubuntu:26.04` builder with `CARLOS_WAR` and `DRUGREF_WAR`. DrugRef was built from the commit `debian/drugref.pin` names
(`1941e14`). carlos-ctl was built from the pin's fallback commit (`9ad4938`) and stamped 1.1.2, because the release asset was not
available on the host. The packages were installed fresh with `scripts/deb-docker-validation.sh up` (demo dataset, Ontario;
`carlos-ctl check` reported all checks passed), behind an egress proxy that only tunnels HTTPS (`BUILD_PROXY`,
`BUILD_CA_BUNDLE`, `APT_FORCE_HTTPS=true`).

| Run | `billing-on-correction-delete` |
|---|---|
| fixed packages | PASS, 7 of 7 steps, including the forged-`billCode` step |
| pre-fix `BillingDeleteNoAppt2Action` and `billingONHistory.jsp` swapped into the installed webapp | FAIL at that step: "Unbilling the billed bill with billCode=O was not refused with the cannot-delete page" |

The step posts `billCode` O, W, D, empty and absent for an owned bill in status B and one in status S, and asserts the
cannot-delete page, an unchanged header and items, and no `billing_on_proc` row. The last step also asserts that the real Unbill
click posts `billing_no` and no `billCode`.

On the fixed packages these also passed: `billing-on-invoice-third-party`, `billing-on-submit`, `billing-on-third-party`,
`billing-on-payment-status`, `csrf-runtime-forms`, `csrf-runtime-form-day-sheet-unbill`, `gap-billing-correction-admin-actions` and
`xss-poison-billing`. `authz-write-role-matrix-billing` was `known-fail` (finding 199). `double-submit-billing-on` ("second click
500 ms later while the response is slow" saved two bills) and `audit-log-billing-on` (no audit row for the OHIP save or for opening
Billing History) failed, and they fail identically with the four changed classes and the JSP swapped back to their
`release/2026.08` versions, so neither depends on this change. The log PHI scan found no match. The server-log audit's
unexplained signatures (a `CaseManagementView` `ConfigurationException`, two `ApplicationDispatcher.invoke` SEVERE events and a
`BillingONSave` `SecurityException`) match the time and actions of the `authz-write-role-matrix-billing` run.

The swaps used `docker cp` on the installed classes and JSP and a `systemctl restart carlos-emr`.

### Lab Forward from the lab pages and the patient lab list (2026-10-16, issue #4558)

The #4558 fix branch, cut from `release/2026.08` at `3c52e90e`, was packaged unstamped as `2026.09.0~snapshot26`. The CARLOS
WAR was compiled on the host with the `debian/rules` Maven flags (JDK 25), and `dpkg-buildpackage -us -uc -b` ran in an
`ubuntu:26.04` builder with `CARLOS_WAR` and `DRUGREF_WAR`. DrugRef was built on the host from the commit `debian/drugref.pin`
names (`1941e14`); carlos-ctl was 1.1.2 from its release (checksum verified by `debian/fetch-carlos-ctl.sh`). The packages were
installed fresh with `scripts/deb-docker-validation.sh up` (demo dataset, Ontario; `carlos-ctl check` reported all checks
passed), behind an egress proxy that only tunnels HTTPS (`BUILD_PROXY`, `BUILD_CA_BUNDLE`, `APT_FORCE_HTTPS=true`). The proxy
broke apt's pipelined downloads at the same file on every attempt, so `BASE_IMAGE` named an `ubuntu:26.04` derivative whose only
change is `Acquire::Retries "20"`, `Acquire::Queue-Mode "access"` and pipelining off, as in the #4567 run above. Later edits to
the branch (the action's test constructor, the picker's message wording, its form lookup) were copied into the installed webapp
with `carlos-ctl restart`, and every file was compared by checksum with the branch.

| Run | `legacy-lab-display` (CML) | `legacy-lab-display-mds` | `lab-forward-picker` (new) |
|---|---|---|---|
| packages as built | PASS, 5 of 5 | PASS, 5 of 5 | (not yet written) |
| branch head copied in | PASS, 5 of 5 | PASS, 5 of 5 | PASS, 6 of 6 |
| pre-fix `ReportReassign2Action` and JSPs copied in | FAIL at "CML forward routes the lab to the chosen provider": the picker has no control that sends the chosen provider back | not run | FAIL at its first browser step: no Forward button |
| new JSPs, pre-fix action | FAIL at the same step: "sent to `/carlos/lab/CA/ON/Forward&providerNo=999998&searchProviderNo=&status=&segmentID=<id>%3ACML`" | not run | FAIL at the bare-id step: answered 302 to that path, not 400 |
| head, pre-fix `DemographicLab.jsp` only | not run | not run | FAIL at the patient lab list step: the checkbox carries no lab type |

Both legacy checks run with their finding-184 `expectedFailure` removed. Their Forward step now also asserts the posted
contract (`flaggedLabs` `{"files":["<id>:<TYPE>"]}`, exactly the recipient, a favourites list), that the lab page's redirect
lands on its own display for the same lab (keyed on the redirected navigation, not the URL, which is already the display's
before the post), and that the sender's forwarding favourites are unchanged. `legacy-lab-display-pathnet` SKIPs on Ontario.

`lab-forward-picker` holds what a successful Forward cannot show: the picker as a popup has Forward and the same page as the
Inbox dialog requests it does not; Forward with no lab page behind the picker, or with an empty Forward List, raises its alert,
stays open and sends nothing; the lab page's own `reassignForm` posted as it was before the fix is answered 400 and writes
nothing; and Forward from the patient lab list without a `demographicNo` routes a ticked HL7 lab and returns to the list. That
list shows labs filed under demographic 0 (an uploaded lab unlinked from its patient; an unmatched upload gets no
`patientLabRouting` row and is not listed), so the check uploads a synthetic lab matched to the owned patient and files it there.

On the head these passed as well: `inbox-file-forward` (10 of 10, including the GET/HEAD replay refusal and unchanged
favourites), `detached-delete-forward-favourites`, `document-upload`, `lab-forwarding-rules`, `inbox-document-forwarding-scope`
and `gap-records-autocomplete-labels`, and the smoke tier, 12 of 12.

The packages were then rebuilt from the pushed branch head (`ee56cc84`) and installed fresh again (`carlos-ctl check`: all checks
passed), with no files copied in; the installed picker, list and bundle files matched the branch by checksum. On that install
`legacy-lab-display`, `legacy-lab-display-mds`, `lab-forward-picker`, `inbox-file-forward`, `detached-delete-forward-favourites`,
`document-upload`, `lab-forwarding-rules`, `inbox-document-forwarding-scope` and `gap-records-autocomplete-labels` passed,
`legacy-lab-display-pathnet` SKIPped, and the smoke tier passed 12 of 12. The server-log audit's one unexplained signature was
`MDSResultsData.java:610`, the CML version-chain `ClassCastException` (finding 197, #4568) the CML pages raise on every open; no
`ReportReassign2Action` entry appeared. After review, the action saves the favourites only once routing has succeeded, outside the
routing error path, and both legacy checks and `lab-forward-picker` seed a forwarding favourite before taking their baseline.
With that class copied in, the three checks, `inbox-file-forward` and `detached-delete-forward-favourites` passed again.

### Slot lock for bookers without the admin right (2026-10-18, issue #4917)

`/PageMonitoringService` demanded `_admin` r, so every lock refresh and release from a receptionist, doctor or nurse answered 403:
the Add Appointment notice stayed at "Viewers: N/A", a second booker was not stopped, and patient Search stayed disabled after any
date, time or duration change. The endpoint now requires `_appointment` w (the Add Appointment page's own right), replies with
only `locked`, `self` and `providerName` (the old reply carried every overlapping viewer's session id, address and provider
number), and accepts only `POST`.

`appointment-slot-lock-booker-playwright-checks.js` was added for it. It needs `appointment_locking_timeout>0` (the package
default is 0; set it in `/etc/carlos-emr/carlos.properties` and restart `carlos-emr`) and SKIPs under
`allowMultipleSameDayGroupAppt=no`, which renders no Add, Repeat or Group button. Two throwaway logins: an admin+doctor owner
holds a slot, a doctor-only booker (no `_admin` row for any of its roles, asserted in the database) opens an overlapping slot.

Run against `carlos-emr` and `carlos-emr-drugref` built from the `release/2026.08` fix branch (`5be04445`) in an Ubuntu 26.04
container with `carlos-ctl` 1.1.2 and the demo dataset (`scripts/deb-docker-validation.sh up`, `carlos-ctl check` clean, `:443`).
The classes of the later commits were compiled and copied into the installed webapp rather than rebuilding the packages:

| Installed `PageMonitoring2Action` | Result |
|---|---|
| original (`_admin` gate) | FAIL at the booker step: "lock refresh returned HTTP 403" |
| fix branch head | PASS, 7 of 7: booker gets 200 and `Viewers:1 (locked)`, Add/Repeat/Group hidden, Search back after a duration change, the lock and the buttons on a non-overlapping time, a GET answers 405 and changes nothing, `cancelPageLock()` removes the monitor, nothing booked, page locks removed and verified |

`appointment-group-paste-restriction` (with `allowMultipleSameDayGroupAppt=no` and locking on, so it exercises the changed reply)
and `gap-provider-appointment-do-not-book` passed with the head class. `do-not-book` times out clicking its Do Not Book control under
`allowMultipleSameDayGroupAppt=no`; that was not investigated. It also leaves its throwaway providers' `PageMonitor` rows behind when
locking is on (two rows, deleted by hand). The server-log audit had no unexplained signature.

A `systemctl restart carlos-emr` repeated within a few minutes trips the unit's start-rate limit and the next one fails with "start of
the service was attempted too often"; run `systemctl reset-failed carlos-emr` first and wait for `:443` to answer before the suite.

### Contacts: a professional contact added from the External search (2026-10-18, issue #4987)

Master Record ▸ Contacts ▸ Add (professional contact) ▸ External ▸ Search ▸ "Add/Edit Professional Contact" opened the form as a
professional specialist whichever type the row asked for, so the contact was saved as a `professionalSpecialists` row, the row was not
filled and the External search never listed it. `release/2026.08` at `cae31c74` plus the fix branch was packaged unstamped as
`2026.09.0~snapshot26`. The CARLOS WAR was compiled on the host with JDK 25 and the `debian/rules` Maven flags, DrugRef was built on the
host from `1941e14`, `dpkg-buildpackage -us -uc -b` ran in an `ubuntu:26.04` builder with `CARLOS_WAR` and `DRUGREF_WAR`, and carlos-ctl was
1.1.2 from its release. The packages were installed fresh with `scripts/deb-docker-validation.sh up` (demo dataset, Ontario; `carlos-ctl
check`: all checks passed; `BUILD_CA_BUNDLE` named the egress proxy's CA for the image's npm install).

| Run | `contact-external-professional` |
|---|---|
| fixed packages | **PASS**, 6 steps through `:443`: the External row's Add link asks for `contactType=2` (and the Health Care Team's for 3, also for a missing, `0`, `2x` or `99` type); the Add saves one `Contact` row of type `ProfessionalContact`, no `professionalSpecialists` row and no association, fills the row and closes; Contacts Save links `2\|professional\|<id>`; the External search lists the contact and selects it; a row whose type was changed while the form was open is left unfilled; the Health Care Team panel still adds a new external contact as a professional specialist on the team |
| pre-fix `procontactSearch.jsp`, `ManageContacts.jsp` and `addEditProfessionalContact.jsp` swapped into the installed webapp | **FAILS** at step 1: "External row's Add link asks for contactType=3" |

`contact-lifecycle`, `health-care-team`, `health-care-team-heading` and `gap-records-health-care-team-panel` passed, and the check left no
`FAKE-PW` rows behind. The smoke tier passed 11 of 12: `browser-surface` timed out waiting for the Tickler popup from the patient page,
identically with the pre-fix JSPs restored, so it is not from this change. The server-log audit reported no unexplained signature.

The WAF answers 403 to a `contactType` value carrying `"` and `=` before the page sees it, so the check's tampered values are plain text.

### Manage Flowsheets opens read-only for `_admin.flowsheet` read (2026-10-19, issue #4623)

Finding 267. The seeded doctor holds `_admin.flowsheet` read only; the Administration nav and `manageFlowsheets.jsp` admitted it
while `ManageFlowsheets2Action` required write for every request, so the link answered 403. `release/2026.08` at `fefceecc62` plus
the fix branch was packaged unstamped as `2026.09.0~snapshot26`: the CARLOS WAR was compiled in an `ubuntu:26.04` container with
JDK 25 and the `debian/rules` Maven flags (`-Dmaven.artifact.threads=2` and short `aether.connector.http` timeouts, because the
egress proxy stalled a parallel Maven run), DrugRef was built from the commit `debian/drugref.pin` names (`1941e14`), and
`dpkg-buildpackage -us -uc -b` ran with `CARLOS_WAR`, `DRUGREF_WAR` and `CHROMIUM_DIST`. carlos-ctl was 1.1.2 from its release.
The packages were installed fresh with `scripts/deb-docker-validation.sh up` (Ontario, demo data, `carlos-ctl check` clean) and the
suite ran with `EXCLUSIVE=1` appended to `/root/suite-env.sh`.

| Run | `manage-flowsheets-access` |
|---|---|
| fixed packages (fresh install of the final head) | PASS, 5 of 5 steps |
| original `ManageFlowsheets2Action.class` and `manageFlowsheets.jsp` swapped into the installed webapp | FAILS at "a read-only doctor opens Manage Flowsheets from the Administration nav…": the page answers 403 |
| fixed action with the first commit's page (its combined `oscarSec` tag over `_admin`, `_admin.misc`, `_admin.flowsheet`) | FAILS at "an explicit no-rights row on _admin.misc beside the doctor's read…": the reader is redirected to `/securityError` |

`admin-role-management` passes on the fixed packages (16 of 16), `flowsheet-admin` and `gap-provider-flowsheet-upload` pass (an
administrator still lists, uploads, disables and enables), and `authz-read-role-matrix` pins 16 refused routes for the doctor
instead of 17 (`admin/ManageFlowsheets` is served now); it still ends at its known last step, 2 `oscarResearch` routes answering
500 instead of 403. Those two ran on the first install (first-commit packages with the second commit's page swapped in; the second
commit changed only comments in the action). The smoke tier passed 11 of 12 on the final install; `browser-surface` timed out
waiting for a patient popup, the same failure recorded for earlier unrelated validations. `authz-read-admin-objects` stopped at
its control step for a field-note eForm route that the full-privilege login was not served, which this change does not touch.
The server-log audit's unexplained signatures were BC billing and dxresearch errors; the check's refusals are logged as
`Authorization refused` WARN lines.

**The seeded doctor has no Administration link on the day sheet on this install.** The link's tag names 13 objects, and
`OscarRoleObjectPrivilege.getPrivilegeProp()` keeps one privilege per role across them: the doctor's `_admin.reporting` `o` row
(`on/V1.0.6`) is returned after `_admin.flowsheet` `r`, overwrites it, and the link is not rendered. So `admin-role-management`'s
doctor-panel step is skipped by its own `#admin-panel` guard and says nothing about this fix on such an install, and
`manage-flowsheets-access` opens the shell by its address (`/administration`, which the link opens) instead. The same limit is
why the page no longer repeats the access check in its own combined tag.

### Saved checkbox ticks on the legacy questionnaires (2026-10-19, issue #4466, finding 231)

Nineteen `Frm*Record` classes decided whether a column was a checkbox with `getColumnTypeName(i).equalsIgnoreCase("TINY")`. MySQL
Connector/J reports `BIT` for `tinyint(1)` and `TINYINT` for other widths, never `TINY`, so a saved tick came back as the raw value `1`,
the page wrote `1=""` into the tag, the box showed unticked, and the next Save filed a version with every box unticked. They now call
the public `FrmRecordHelp.isBooleanColumnType`. `form-catalog-smoke-checkbox-restore` lost its expected-failure pin, and the new
`form-checkbox-reopen-playwright-checks.js` covers the four classes the catalogue does not reach (2 Minute Walk, Internet Access, Rh
Immune Globulin, Satisfaction Scale): it seeds one saved record each for the owned patient and asserts that the boxes stored as 1 are
ticked, the ones stored as 0 or NULL are not, and no checkbox carries an attribute named by a digit. It adds nothing to the Forms menu, so
it needs no `EXCLUSIVE=1`.

`release/2026.08` at `fefceecc` plus the fix was packaged unstamped as `2026.09.0~snapshot26`. The CARLOS WAR was compiled on the host
with JDK 25 and the `debian/rules` Maven flags, `dpkg-buildpackage -us -uc -b` ran in an `ubuntu:26.04` builder with `CARLOS_WAR`,
DrugRef and the Chromium payload were built from their pins (`1941e14`, revision 1685886), and `carlos-ctl` was 1.1.2 from its release. The
packages were installed fresh with `scripts/deb-docker-validation.sh up` (demo dataset, Ontario; `carlos-ctl check`: all checks passed;
`:443`). The egress proxy reset a connection during the image's 469-package `apt` install on two attempts, each time on a different
package; building the image `FROM` a base with `Acquire::Retries "10"` (`BASE_IMAGE=`) got through. On a host without IPv6 the first nginx
start inside the install failed on `listen [::]:80`; the install finished with no `.install-incomplete` marker and nginx active.

| Installed `Frm*Record` classes | `form-catalog-smoke-checkbox-restore` | `form-checkbox-reopen` |
|---|---|---|
| fix | **PASS**: the restore pair of all 13 forms asserted | **PASS**, 4 of 4 |
| the 19 pre-fix classes, compiled from the base branch, swapped into the installed webapp, then `carlos-ctl restart` | **FAILS** at "CESD: the redisplayed and the reopened form show every saved value again"; all 13 forms show their ticks unticked, on the redisplayed and the reopened form | **FAILS** at "2 Minute Walk: Q1tried was saved ticked and is shown unticked" |

The whole form-catalogue family (`form-catalog-smoke` and its nine variants) plus `form-checkbox-reopen` gave 7 passes, 0 failures and
4 known failures at their own pinned steps (findings 230, 232, 235, 236), with no unexpected pass. The server-log audit reported five
signatures, all from the ALPHA (`/form/formalpha`, HTTP 500, finding 230) and Rourke 2006 (`/form/formrourke2006`, HTTP 500, finding
236) pins; none involved a form this change touches. The seven `scripts/dependency-security.test.js` cases that need the Docusaurus
dependencies fail with `MODULE_NOT_FOUND` where those packages are not installed; they do not read this change.

### CML report-version chain validation (2026-10-15, issue #4568)

`release/2026.08` at `244556ad` plus the #4568 branch at `9d1cd46f` was packaged unstamped as `2026.09.0~snapshot26`. The CARLOS WAR
was compiled on the host with the `debian/rules` Maven flags, and `dpkg-buildpackage -us -uc -b` ran in an `ubuntu:26.04` builder
with `CARLOS_WAR` and `DRUGREF_WAR` (DrugRef built on the host from the commit `debian/drugref.pin` names, `1941e14`). carlos-ctl
was 1.1.2 from its release. The packages were installed fresh with `scripts/deb-docker-validation.sh up` (demo dataset, Ontario;
`carlos-ctl check` reported "All checks passed"). Behind the egress proxy one apt download in the image build ended in a
"Broken pipe"; the repeat built the image. The installed classes were checked to be the fixed ones before any check ran
(`MDSResultsData$CmlChain` present; the `ORDER BY tr.printDate, tr.printTime, lpp.id` and `TRIM(lpp2.accessionNum)` text in the
DAO class).

`cml-version-chain` (`npm run test:cml-version-chain-playwright`) seeds three reports of one accession (two versions two days
apart, and a third that recycled the number two years earlier) and three more, unmatched, for the match step, then drives the real
CML pages through the front door.

| Run | `cml-version-chain` |
|---|---|
| fixed packages, fresh install | all five steps pass: seed, the newest version lists the older one as a `Version:` link (and not the recycled report), the older version opens from its link and links back, acknowledging the newest files the older one and leaves the recycled report alone, matching one unmatched version to the owned patient links every version of it and not the recycled report |
| the two `release/2026.08` classes (`MDSResultsData`, `LabPatientPhysicianInfoDaoImpl`, byte-for-byte what `244556ad` compiles to) put back into the installed webapp | fails at the display step: "The final report page shows 0 "Version:" rows, expected 1"; the journal logs `ERROR data.MDSResultsData (MDSResultsData.java:610) - exception in getMatchingCMLLabs (ClassCastException)`, the line the issue quotes |
| the same, seed and match steps only (a scratch wrapper that is not in the repository) | choosing the patient makes `oscarMDS/PatientMatch` answer HTTP 500, expected 200; the journal shows `IllegalStateException: Lab version lookup failed` caused by `ClassCastException: class java.lang.String cannot be cast to class java.util.Date`, the strict lookup that `PatientMatch` uses |
| fixed classes restored and the service restarted | all five steps pass again |

On the fixed install, built before #4558 landed, `legacy-lab-display` and `legacy-lab-display-mds` were unchanged: `known-fail` at Forward on finding 184 (fixed since, by #4558).
`legacy-lab-display-pathnet` SKIPs on Ontario. The residue audit reported no residue. Until the classes were swapped the journal
held no `getMatchingCMLLabs` error, and the server-log audit's only signatures were the two that the matching popup writes for a
CML report (`Factory.getHandler` finding no HL7 text message under the lab's number, then the empty-message fallback), which is
finding 313; both are now in `scripts/lib/server-log-baseline.tsv` with that citation, and the audit passes.

The smoke tier passed 11 of 12. `echart` failed at "a Social History item and an encounter-note draft carrying WAF-scored text save
and refresh" (`page.waitForResponse` timed out waiting for the `encounter/displayIssues?cmd=unresolvedIssues` refresh), twice in a
row, and the same way with the two `release/2026.08` classes put back, so this change does not cause it. #4641 (`cbe3c561`)
changed the CPP save to a POST that redirects and did not touch `scripts/echart-playwright-checks.js`, which still waits for that
refresh; that is the likely cause, and it is not pursued here.

The swaps used `docker cp` of the compiled classes and a `carlos-ctl restart`; Tomcat takes about a minute to be ready after it,
and an HTTP 200 from the front door before then is nginx's, not the application's.

### PR #4670 follow-up validation (2026-10-19)

The follow-up includes `release/2026.08` through `da14420497750b5109914d461598899570270ace`.
This is a local WAR deployment on Tomcat 11/JDK 25 and MariaDB 11.8.8, using the Ontario
migration set and development fixtures with `CML_LABS=yes`. It is not a repeat of the older
Debian/nginx packaged-install validation above.

- All 1,703 lab-tagged Java tests pass with no failures, errors or skips. The suite includes the
  real H2 candidate query, source identity conflicts, differently routed valid versions, missing or malformed
  print headers, exact four-month DST boundaries in Havana and Santiago, month-end clamping,
  and injected later-version failures proving Forward/File rollback.
- Another 36 HTTP mutation and document-authorization tests pass. A failed acknowledgement
  returns HTTP 500 instead of success, and successful/audited outcomes retain their behavior.
- All 88 JavaScript cleanup, log-audit and browser-manifest checks pass; BDD naming and encoder
  null-safety lint pass. The 25 cleanup/log-audit checks also pass after the final fixture cleanup edit.
- `mvn -B -DskipTests package` passes, including dependency-lock verification, compilation,
  Checkstyle and Javadoc. Maven emits existing documentation/deprecation warnings.
- The seven-step `cml-version-chain` workflow passes: seed; display; older-version navigation;
  acknowledge final/file older; forward both versions through the picker; match both unmatched
  versions; display an explicit warning without sibling links for conflicting source identities.
  Recycled accessions remain untouched, and fixture cleanup is verified.
- The browser-window server log contains no ERROR or SEVERE entries and one expected,
  identifier-free warning from the deliberate ambiguous-identity fixture. This is checked on
  the running application's raw log, without the removed missing-HL7 baseline exception.

The first browser pass revealed another cross-source lookup in the patient list's service-date
loader. Both copies of that loader now query the HL7 factory only for HL7 reports, with tests
covering overlapping numeric IDs. The patient-search popup has the same source guard. The chart and patient lab list also use
source-qualified version grouping, retaining the newest visible report when a later version
is outside the current result set. Tests cover CML/HL7 numeric-ID collisions and the browser
checks actual list collapsing when CML lists are enabled. The warning
message is present in every shipped locale bundle.

Source patient identities establish CML membership; current chart assignments do not. An HIN
match needs matching DOB or full name, and absent HINs require matching DOB plus full name.
Conflicting HINs or insufficient source evidence block chain-wide mutations and require source
review, including corrections that change all corroborating identity fields. The resolver does
not silently omit an uncertain sibling. Other lab sources retain their existing membership rules.

### Writes named by a parameter other than `method` (2026-10-22, issue #3394)

Finding 315. `release/2026.08` at 3b86a51e57 plus the fix branch was packaged as `2026.09.0~snapshot26` with
`dpkg-buildpackage -us -uc -b` in an `ubuntu:26.04` builder (OpenJDK 25), the CARLOS WAR compiled from source with
the `debian/rules` Maven flags and DrugRef built from the `debian/drugref.pin` ref (`1941e14`). `lintian --fail-on
error` passed and carlos-ctl was 1.1.2 from its release. The packages were installed fresh with
`scripts/deb-docker-validation.sh up` (Ontario, demo dataset) and `carlos-ctl check` reported "All checks passed".
The first run used the branch's first commit; the final run rebuilt and reinstalled from its head (`5038ddbd81`).

| Run | `get-reject-dispatch-params` |
|---|---|
| fixed packages | PASS, all 5 steps. Each real POST writes (a privilege row's Update, a role's Add and Update, a message's Delete, a code description's Modify) and carries its CSRF token; all 9 GET and HEAD replays answer 405 with the application's header and change nothing. |
| pre-fix `ProviderPrivilege2Action`, `ProviderRole2Action`, `MsgHandleMessages2Action`, `DxresearchReport2Action` and `HttpMethodGuardFilter` swapped in | FAILS at the last step: 6 of 9 replays answer 200, and the GETs rewrite privilege row B, change the throwaway provider's role, delete message B and rewrite the owned ICD-9 description. |

The other checks that drive these routes ran on the final packages:
- The smoke tier passes 12 of 12.
- `assign-role`, `admin-role-management` (with `EXCLUSIVE=1`), `select-forms-panel`, `rh-form-workflow`
  (`form/AddRHWorkFlow`), `form-adfv2-save-exit`, `form-checkbox-reopen`, `echart-forms-latest-item`,
  `mutator-get-rejection-live`, `get-reject-provider-groups`, `get-reject-measurement-groups`,
  `messenger-reply-conversation`, `messenger-reply-all-forward`, `messenger-demographic-link` and
  `export-content-dx-registry-xlsx` pass. The `form/formname` saves in `clinical-forms-save-reopen` (twelve forms,
  each redirected through `/form/forwardname` and redisplayed) and the Save and reopen steps of `bpmh-form` pass.
- Five checks fail at the same step with the pre-fix classes and `struts-form.xml` swapped back in, so none comes from
  this change: `clinical-forms-save-reopen` at "Mental Health Form 14: Print Pdf answers a PDF carrying the saved
  prose", `bpmh-form` at "Print answers a PDF of the saved form", `authz-read-role-matrix` (`oscarResearch/dxresearch/
  setupDxResearch` and `dxResearchLoadQuickList` answer 500 to a login with no sec object), `authz-read-admin-objects`
  (its full-privilege control is not served `eform/fieldNoteReport/fieldnotereportdetail`) and
  `messenger-reply-send-archive` at "Send and Archive archives exactly the message replied to".
- `session-state-two-window-isolation` failed at its year-end statement step only when it ran after the twenty
  checks above; alone it passes, three times on the fixed packages and once on the pre-fix ones.

Review follow-up (CodeRabbit): `StrutsFormNestedForwardUnitTest` compared locations with action names only, so it
missed `form/formname`'s `printAllJasperReport` result, `/form/formPdfJasperReport`, which the `form/*` wildcard
serves. That is a nested action FORWARD to a view that does not exist. The test now matches wildcard actions and
honours `struts.action.excludePattern`, and the result prints through `/form/createpdf` like `printAll`. Checked on
the same install with only `struts-form.xml` changed:
- A Lab Req 2007 Print post rewritten to `submit=printAllJasperReport` answers 404 (HTML) with the old location and
  a 46 KB `application/pdf` with the new one. Rourke 2020's own Print, which writes its PDF in `Frm2Action`, still
  passes in `form-rourke2020-growth`.
- `select-forms-panel`, `rh-form-workflow`, `form-adfv2-save-exit`, `form-checkbox-reopen` and
  `echart-forms-latest-item` pass.
- `form-rourke2020-growth` fails with the old base-branch `struts-form.xml`, with the PR's previous head and with
  this change. Growth 0-36m and Growth Chart never open from the Forms menu, and the Rourke 2020 save step varies
  from run to run (two rows for one request, or Tomcat closing the `form/formname` connection so nginx answers
  502). It is not caused by this change.
- `form-print-pdf` cannot start on this install: the Forms menu lists no Lab Req 2007 for the admin login.

### Query by Example reporting account (2026-10-22, issue #3372)

Query by Example now runs every query as the read-only `carlos_report` account that carlos-ctl 1.2.0 provisions from the grant list
the WAR ships (`WEB-INF/classes/db/reporting/carlos_report_grants.sql`); see `docs/query-by-example-least-privilege.md`. The branch
(`claude/issue-3372-20261022`, WAR from `89f982f8`) was packaged unstamped as `2026.09.0~snapshot26`: the CARLOS WAR compiled on the host
with JDK 25, DrugRef from `debian/drugref.pin`, `dpkg-buildpackage -us -uc -b` in an `ubuntu:26.04` builder with `CARLOS_WAR` and
`DRUGREF_WAR`. carlos-ctl was built from its PR branch (carlos-emr/carlos-ctl#10) as `1.2.0`. Docker Hub rate-limited the `ubuntu:26.04`
pull, so `BASE_IMAGE` named a local image built from it earlier the same day.

**Fresh install** (Ontario, demo dataset, `scripts/deb-docker-validation.sh up`): `carlos-ctl check` passed, including "Query by Example
runs as carlos_report: SELECT on 409 reportable table(s), nothing else". `SHOW GRANTS` lists `casemgmt_note` and `DigitalSignature`
column by column, without `password` and `signatureImage`, and no restricted table.

| Run | Result |
|---|---|
| `report-query-by-example-least-privilege` (new), `report-query-by-example`, `report-query-by-example-front-door` | **PASS**, 3 of 3 through `:443`: a reportable table answers; a table created after provisioning (with a planted secret) is refused by MariaDB in the outer query and in a subquery, the secret never reaches the page and no history row is written; every hidden column is refused by name and through `SELECT *` while the other columns answer; in MariaDB the account holds SELECT only, no table with hidden columns as a whole, no schema, global or role privilege |
| `--tier smoke` | **PASS**, 12 of 12 |
| server-log audit | **PASS**, no unexplained signature (6 known) |

Drift, introduced by hand on the running install and then repaired (`/root/qbe-drift-scenarios.sh`, 22 assertions, all pass with the
final carlos-ctl):

| Drift | `carlos-ctl check` | Repair |
|---|---|---|
| table-wide `SELECT` on `DigitalSignature` | FAIL: "DigitalSignature (every column, hidden ones included)" | `db-users` |
| `SELECT (password)` on `casemgmt_note` | FAIL: "casemgmt_note.password" | `db-users` |
| `SELECT` on `security` | FAIL: "security (restricted)" | `db-users` |
| `PROXY ON ''@'%'` | FAIL: privileges beyond SELECT (proxy) | `db-users` revokes the PROXY grant |
| `appointment` revoked on `127.0.0.1` only | FAIL: "1 reportable table(s) are not granted to carlos_report@127.0.0.1" | `db-users` |
| `casemgmt_note.note` revoked on `localhost` only | FAIL: "casemgmt_note.note for localhost" | `db-users` |
| an extra `carlos_report@'%'` login | FAIL: "also exists for host(s) %" | `DROP USER` |
| the account's password changed in MariaDB | FAIL: the recorded password "does not log in as carlos_report@localhost" | `db-users` |
| a `PUBLIC` grant on the schema plus a stale `SELECT, INSERT` on `security` | FAIL: PUBLIC holds privileges | `db-users` reports the refused list; the refused run had already revoked the stale grant; revoke from PUBLIC, `db-users` |

With the table-wide `DigitalSignature` grant in place, the application refused the account before running anything: the
`report-query-by-example` check failed at its first query, as intended, and the log read "Query-by-Example refused the reporting
account: it holds a privilege other than SELECT on reportable tables of carlos". MariaDB prints a table grant and a column grant on
one table as a single `GRANT SELECT, SELECT (...)` line, which the audit refuses as unrecognised; `carlos-ctl check` names the
table. After `db-users` both checks passed again.

One defect was found and fixed here: when the grant list refused to run, `db-users` warned with the first 400 characters of the
client's stderr, which the client fills with the echoed `BEGIN NOT ATOMIC` block, so MariaDB's message was cut off. carlos-ctl now
reports the last `ERROR` line (carlos-ctl `b98c931`).

**Upgrade from `2026.08.0~alpha20`** (carlos-ctl 1.1.2, no reporting account) to the same packages: `deb-upgrade-baseline.sh`, then
`apt-get install` of `carlos-ctl_1.2.0`, `carlos-emr` and `carlos-emr-drugref`. The transaction created `carlos_report` on both hosts
and granted 409 tables; Flyway applied exactly `1.0.58` (45 in all); `carlos-ctl check` passed. `deb-upgrade-verify.sh` first scored
44 of 45: `carlos.properties` changed, because provisioning records `db_reporting_username` and `db_reporting_password`. The baseline
now snapshots those two keys (the password as a digest only) apart from its other digests, and the verifier accepts exactly that
addition. Re-run against the same PRE snapshot (alpha20 had neither key, so its digests are identical under both script versions):
**46 passed, 0 failed**. On the upgraded install the three Query by Example checks pass 3 of 3, `--tier smoke` passes 12 of 12 and the
server-log audit reports no unexplained signature; the install also came back healthy after its container was restarted mid-run.

A review of carlos-ctl#10 then found the login probe ignoring `CARLOS_DB_PORT` and calling any failed login a wrong password. With
carlos-ctl `607c24e` installed on the upgraded container, `check` still passed; changing the account's password on `127.0.0.1` alone
was reported as "does not log in as carlos_report@127.0.0.1", and `db-users` repaired it. A second review found `check` printing its
OK line beside a login it could not try (a busy account, or MariaDB not answering on the port). With carlos-ctl `325482a` installed
(OK only after a login that worked), `check` still passed on the same container. The 22 drift assertions passed again, and so did the
three Query by Example checks (3 of 3).

The installer printed "NOT ready to use" during both the fresh `snapshot26` and the `alpha20` transactions (an nginx reload while
`carlos-emr` configures); no marker remained and `check` passed, so it predates this change.

### Administration navigation gates (2026-10-22, PR #4328, issues #4238 and #4623)

`release/2026.08` at `9982baba3e` merged into the PR branch, packaged unstamped as `2026.09.0~snapshot26` in an `ubuntu:26.04`
container (JDK 25, `dpkg-buildpackage -us -uc -b`; DrugRef from its pin, the pinned Chromium; Maven Central through a mirror because
`repo1` answered 429), with carlos-ctl built from the `debian/carlos-ctl.pin` fallback commit `325482a2` re-versioned
`1.2.0+pr4328test1` locally, because `1.2.0` is unpublished and `1.2.0~dev1` sorts below the `Depends` floor. Installed fresh with
`scripts/deb-docker-validation.sh up` (Ontario, demo data, `carlos-ctl check` clean; the IPv6 nginx reload note above recurred).
The six changed JSP files were compared byte for byte with the commit. Checks ran with `EXCLUSIVE=1`.

| Run | Result |
|---|---|
| `manage-flowsheets-access`, 6 runs after the harness fix | PASS every run, 5 of 5 steps |
| `admin-role-management`, 6 runs after the harness fix | PASS 29 of 29 in 4; 2 failed at the Access Control step on a deleted throwaway provider (cached list, fixed in the check) |
| `admin-role-management` and `manage-flowsheets-access` back to back, twice, after the Access Control fix | PASS, PASS |
| `admin-index-links`, `flowsheet-admin`, `get-reject-dispatch-params`, `gap-provider-flowsheet-upload` | PASS |
| smoke tier | PASS, 12 of 12; `carlos-emr` did not restart |

Before the harness fix, both checks failed on their own teardown: closing a context logs it out, LogoutBroadcastFilter sends every
open page to the login page 500 ms later, and the close aborted those loads. With the `release/2026.08` pages compiled (the package
runs Jasper with `development=false`, so a swapped JSP needs a restart), the same probe recorded the aborts in 2 of 4 runs with the
previous harness and in 0 of 4 with the fixed one.

Day-sheet gate, same install: a throwaway role holding `_admin.flowsheet r` plus an `o` row on a second day-sheet object. With the
`release/2026.08` day sheet compiled, the link was hidden in exactly the three cases where the database returned the `o` row last
(`_admin.reporting`, `_admin.misc`, `_admin.schedule`) and shown for `_admin.billing` and `_admin.fax`; `/administration`
answered 200 in all five. With this PR's `administration-menu-gate.jspf` all five offer the link. With the `release/2026.08`
Administration pages compiled, this PR's `admin-role-management` fails at "the granted throwaway opens Add A Role…": a login with
`_admin.userAdmin` read was offered the Assign Role/Rights to Object card on the home page.

### Rx Info: an unknown DIN is an empty DrugRef lookup (2026-10-22, issue #5006, finding 311)

`release/2026.08` at `7a0aa6afa9` plus the PR commits, packaged unstamped as `2026.09.0~snapshot26` in an `ubuntu:26.04` container
(JDK 25, `dpkg-buildpackage -us -uc -b`, lintian `--fail-on error` clean). DrugRef was fetched by `debian/fetch-drugref.sh` at the new
pin `0d240f07` (carlos-emr/drugref2026#17) and its WAR built from that checkout with the `debian/rules` flags, then passed as
`DRUGREF_WAR` because Maven's transfers through the egress proxy kept failing inside the package build; the WAR's `TablesDao` carries
`findDrugIdFromDIN`. That override skips the default handoff, so it was then exercised on its own: a second
`dpkg-buildpackage -nc -us -uc -b` from a fresh checkout of the same commit, with `DRUGREF_WAR`, `DRUGREF_SRC` and `DRUGREF_REF`
unset and only the DrugRef build's Maven repository seeded under `debian/build/m2`, read the pin, fetched `0d240f07` through
`debian/fetch-drugref.sh` and built DrugRef itself. Its `carlos-emr-drugref` deb carries DrugRef classes byte-identical to the
installed one's. carlos-ctl was built from the `debian/carlos-ctl.pin` fallback commit `325482a2` re-versioned
`1.2.0+validation1` locally, as in the section above. Installed fresh with `scripts/deb-docker-validation.sh up` (Ontario, demo
data, `carlos-ctl check` clean; the IPv6 nginx reload note recurred). `LAB_UPLOAD_JOURNAL_UNIT=carlos-emr` was set so the check reads
the journal.

| Installed DrugRef classes | `gap-encounter-rx-drug-info-on-host` |
|---|---|
| packaged (new pin) | PASS, 5 of 5, two runs; "missing DIN fallback does not log a DrugRef server exception" passes |
| `TablesDao` and `Drugref` from the previous pin `1941e14`, swapped into the installed webapp | FAIL at that step: "An unknown DIN logged 2 DrugRef exception event(s) in journal unit carlos-emr: ERROR util.SimpleXmlRpcServer; ERROR util.SimpleXmlRpcServer"; the four steps before it, including the name-search fallback, pass |
| packaged classes restored (`dpkg -V carlos-emr-drugref` clean) | PASS, 5 of 5 |

The first run on the fresh install reported residue in `measurementType` (63 rows) and `validations` (44 rows):
`MeasurementTemplateFlowSheetConfig` imports the flowsheet measurement types the first time an E-Chart opens after install. Later runs
have no residue.

Every manifest check whose name names Rx, a drug, DrugRef, an allergy or a prescription (113) then ran on the new pin: 108 pass.
`inactive-drug-status` passes with `INACTIVE_DRUG_DIN=02303027` and `INACTIVE_DRUG_DATE=2018-06-12` from the installed dataset,
`fax-prescription-drugref` with `scripts/e2e/fax/fixtures.sql` loaded, and `rx-unique-medication-list` with
`CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true` (restored afterwards). The rest are known and not DrugRef's:
`allergy-partial-start-date` fails at its last step as its manifest note says it does on `release/2026.08` (#4807),
`rx-quantity-delete-race` and `rx-instructions-delete-race` are known failures (finding 312), `rx-preview-visit-site-isolation`
skips without multisites, and `allergy-add-penicillin` is below. The smoke tier passes, 12 of 12, with no `carlos-emr` restart. The
server-log audit has no DrugRef signature in any window that ran the packaged classes: its only `TablesDao.getDrugIdFromDIN`
`NoResultException` events (four) were logged by the Tomcat process that ran the previous pin's classes for the failing run above,
two by each of the check's two unknown-DIN requests. From the restore on, the audit's only unexplained signatures are finding 312's
three `RxWriteScript2Action` errors (the discarded-card NullPointerException).

`allergy-add-penicillin` fails at its control step ("the added allergy and its amendment are stored, and this run's window of the
server journal is read") with "the server journal holds nothing in this run's window" on a server that has already served a few
requests: the step needs some line from `carlos-emr.service` during the check's ten seconds, and the app logged none. This is not the
DrugRef change. With the previous pin's classes swapped in, it passes on the first run after a restart (startup warnings
fill its window) and fails the same way on the next run.

### Ontario hospital (shortcut) billing (2026-10-22, issue #5055)

`release/2026.08` at `7a0aa6afa9` plus this change, packaged unstamped as `2026.09.0~snapshot26` in an `ubuntu:26.04`
container (JDK 25, `dpkg-buildpackage -us -uc -b`; DrugRef built from its pin, the pinned Chromium; Maven Central through
the Google mirror because `repo.maven.apache.org` answered 429), with carlos-ctl built from the `debian/carlos-ctl.pin`
fallback commit `325482a2` re-versioned `1.2.0+pr5055test1` locally (`1.2.0` is unpublished). Each package was installed
fresh with `scripts/deb-docker-validation.sh up` (Ontario, demo data, `carlos-ctl check` clean; the IPv6 nginx reload
note above recurred). Findings 317 to 320 of `app-findings-log.md` record what each round found. The PR-head package
installed fresh also passed `--tier smoke` (12 of 12) and `billing-on-hospital-shortcut`, `master-record-tabs`,
`page-health-master-record`, `billing-on-submit`, `billing-on-third-party`, `demographic-master-crud-smoke` and
`gap-billing-inr-calendar-popup`.

| Package, or file swapped into the installed webapp | `billing-on-hospital-shortcut` |
|---|---|
| Package at `42ba5b7222` (before the fr-CA step was added), 4 runs | PASS, 9 of 9 steps, no residue |
| Package at `42ba5b7222` with the release `demographic/edit.jsp` compiled | FAIL at "the Master Record offers Hospital Billing for this patient" |
| Link only (`74e7c46485`): the release `calendar-setup.js` | FAIL at "the service-date calendar records the picked date"; page errors `trimEnd` and "Maximum call stack size exceeded" |
| Link only, with the fixed `calendar-setup.js` (the release `BillingShortcutPg2Service`) | FAIL at "Save writes one claim for this patient and closes the window": the claim was written, page 1 reloaded |
| PR head (`a681b3f12f`, base merged), fresh install, with the release `billingShortcutPg1.jsp` compiled | FAIL at the fr-CA step: "The French Next did not price the Confirmation" |
| The same with the fixed `billingShortcutPg1.jsp` compiled, 2 runs | PASS, 10 of 10 steps, no residue |
| Final PR head (`810fe2e9c6`), packaged and installed fresh | PASS, 10 of 10 steps; with it `master-record-tabs`, `page-health-master-record`, `billing-on-submit`, `billing-on-third-party`, `demographic-master-crud-smoke`, `gap-billing-inr-calendar-popup` and `--tier smoke` (12 of 12) |

On the final package: `--tier smoke` 12 of 12; `master-record-tabs` and `page-health-master-record` (with Hospital Billing
added to its patient-scope list) open and judge the new link; `billing-on-submit`, `billing-on-third-party`,
`billing-on-correction-delete`, `billing-on-correction-save-another`, `billing-on-invoice-third-party`,
`demographic-master-crud-smoke`, `tickler-crud` and `gap-billing-inr-calendar-popup` pass. `authz-read-role-matrix`
refused `billingShortcutPg1View` with 403 to a login without `_billing`. Three checks fail identically with the release
file swapped back, so they predate this change: `calendar-keyboard` (Ontario bill form Service Date: "the calendar button
is not a named button or link") and `allergy-partial-start-date` (partial dates saved as full) with the release
`calendar-setup.js`, `popup-opener-master-record` (Update Record did not navigate) with the release `edit.jsp`. Two fail
on routes this change does not touch: `authz-read-role-matrix` (two `oscarResearch` routes answer 500) and
`authz-read-patient-lock` (the routes it lists, none of them the shortcut pages). The server-log audit's
unexplained signatures are BC billing routes probed on this Ontario install and those two research routes; every log
line naming the shortcut routes is the check's deliberate GET (405) or that 403.

### BC forms and billing (2026-10-22, issues #5090, #5062, #5051, #5050 and #4439)

Branch `claude/bc-forms-5090-5062-5051-5050-4439` (PR #5167), merged with `release/2026.08` at `eacd3d9230`, packaged
unstamped as `2026.09.0~snapshot26`: the CARLOS WAR compiled from source in an `ubuntu:26.04` builder (OpenJDK 25),
DrugRef from `debian/drugref.pin` (`1941e14`), carlos-ctl `1.2.0` built from its pin's fallback commit (`325482a`),
`dpkg-buildpackage -us -uc -b` with `CARLOS_WAR` and `DRUGREF_WAR`. Every run below used a fresh install made with
`CARLOS_PROVINCE=bc scripts/deb-docker-validation.sh up` (BC preseed, BC demo data); `carlos-ctl check` passed each time.
Checks that need the Teleplan output directory ran with `HOME_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/billing/download`.

| Run | Result |
|---|---|
| New and changed checks: `form-bc-saved-value-encoding`, `form-bc-add-form-defaults`, `form-bc-epds-wording`, `get-reject-bc-billing`, `authz-bc-billing`, `billing-bc-teleplan-file`, `billing-bc-codes-admin`, `billing-bc-settle-paid-claims` | **PASS**, 8 of 8 |
| The 44 BC-only checks of the default profile, `--residue-audit` | 42 **PASS** and 2 known failures (findings 145 and 153, pinned), no residue. `billing-bc-wcb-links` runs alone after `carlos-ctl restart`: the simulation lists the active providers cached at the first login after startup, and `up` has already signed in once |
| `profile legacy-teleplan`, then `suite --profile legacy-teleplan --residue-audit`, then `profile default` | `billing-bc-remittance-upload` **PASS**, all 9 steps, no residue |
| `--tier smoke` (final packages) | **PASS**, 12 of 12 |
| `--tier core --province BC --residue-audit` (final packages) | 473 **PASS**, 74 FAIL, 30 SKIP (fixtures or settings a BC install lacks), 23 known failures, 1 unexpected pass (`xss-poison-eform`, finding 121), 1 failed elsewhere (`audit-log-chart-read`). None of the 74 is a BC form or BC billing check; see below |
| server-log audit (after the core run) | 16 unexplained signatures, none in code this PR changes. The largest are `PreventionDisplayConfig` NPE (108) and the Flu Billing report's 500 (14, below). The base install, after only its 66-check run, logged three of the same signatures (Flu Billing, a constraint violation, a client abort) |

**The 74 core failures are not this PR's.** They were rerun one by one with `EXCLUSIVE=1` after `carlos-ctl restart`. 8 passed: they need an exclusive run or failed on run order. The other 66 were run the same way on a fresh BC install of the unmodified base (`release/2026.08` at `eacd3d9230`, the commit the tested packages were merged with). 65 fail there too, and `appointment-waiting-list-prompt` is flaky on both: it fails 2 of 4 base runs with the same aborted login-page requests. None of the 66 is a BC form or BC billing check. They are: `admin-email-config`, `admin-index-links`, `admin-jobs`, `admin-lookup-lists`, `allergy-partial-start-date`, `annotate-document`, `appointment-waiting-list-prompt`, `audit-log-appointment`, `audit-log-billing-on`, `audit-log-chart-modules`, `audit-log-chart-note`, `audit-log-demographic-import`, `audit-log-document-read`, `audit-log-locked-patient`, `audit-log-report-tools`, `audit-log-session`, `audit-log-vitals`, `boundary-appointment-text`, `boundary-chart-note-text`, `boundary-demographic-search`, `boundary-demographic-text`, `boundary-document-text`, `boundary-messaging-text`, `boundary-rbt-group-label`, `bpmh-form`, `clinical-freetext`, `concurrency-appointment-edit`, `concurrency-chart-note-takeover`, `concurrency-security-record`, `concurrency-tickler-edit`, `concurrency-tickler-list-status`, `cpp-copy-position`, `demographic-cds-import`, `demographic-paper-chart-country`, `demographic-patient-consents`, `demographic-report-favourites`, `document-description-templates`, `double-submit-chart-note`, `double-submit-messenger`, `echart-note-lifecycle`, `echart-two-patient-isolation`, `gap-clinical-cpp-boxes`, `gap-encounter-eform-edoc-approval`, `gap-provider-schedule-reason-privacy`, `gap-records-hrm-inbox-null-hin`, `gap-records-hrm-report-actions`, `gap-records-usage-report`, `get-reject-chart-notes`, `get-reject-eform-editor`, `hrm-retired-statement`, `hrm-tickler`, `lab-recall-delegate`, `messenger-reply-send-archive`, `page-health-admin-panel:1of2`, `page-health-patient-hubs`, `password-change-preferences`, `patient-list-by-appointment-export`, `popup-opener-colour-picker`, `pregnancy-lifecycle`, `prevention-partial-date`, `prevention-print`, `prevention-print-selection`, `rx-unique-medication-list`, `schedule-period-delete`, `scratchpad-workflow`, `xss-poison-echart`. #4439 task 11 asks for each to be classified (an Ontario-only route gets `provinces: ["ON"]`, a BC defect a finding row); that classification is not part of this record. One is plainly BC-specific: `admin-index-links` fails because Administration offers the Flu Billing Report on BC, and the report queries the Ontario-only `billing_on_cheader1` table (HTTP 500).

**Negative control.** The pre-fix `GenerateTeleplanFile2Action`, the six BC billing writes, `EditServiceCodeAssoc2Action`
and `HttpMethodGuardFilter`, compiled against the installed classpath, and the pre-fix `TeleplanSubmission.jsp`,
`leftNav.jspf`, `admin.jsp`, `manageSVCDXAssoc.jsp`, `billingBC.jsp` and `struts-billing.xml` were swapped into the
install, then the fixed files put back byte for byte:
- `billing-bc-teleplan-file` fails at "opening the Teleplan file item from the menu writes no batch of its own": the
  menu's GET wrote 1 batch (#4439 D3).
- `billing-bc-codes-admin` fails at its last step: Create New Association does not open an editor (#4439 D14).
- `get-reject-bc-billing` still passes: `HttpMethodGuardFilter`'s route-name rules (the `save`, `add` and `delete`
  prefixes and `billingaddcode`) already refused all 13 GETs. The actions' own guards (D12) are defense in depth.

**Defects found and fixed during the run.**
- `billing-bc-two-window-isolation` failed at "Update Invoice on a two-line private receipt": the private bill's
  Save & Print Receipt answered 403. The ModSecurity audit log showed CRS rule 932115 (Windows command injection)
  matching `& Print Receipt` in `ARGS:submit` on `billing/CA/BC/SaveBilling`, so no private-bill receipt could be
  saved through the packaged front door. The button now reads "Save and Print Receipt", and `BillingSaveBilling2Action`
  accepts both values; the check passes.
- The residue audit found 9 `property`, 3 `providerArchive`, 3 `providerbillcenter` and 1 `PrintResourceLog` rows.
  `billing-bc-simulation-encoding` and `billing-bc-two-window-isolation` add physicians through Add Provider, which
  also writes those provider rows; `form-bc-antenatal-record` kept the print record of its own FAKE patient. All three
  cleanups now remove them, and the rerun reported no residue.
- `billing-bc-report-center` failed at its first step: a `target=_blank` tab reports an empty address until its first
  navigation commits, and the check read it at once. It now waits for the centre's address.
- `billing-bc-wcb-links` fails at its simulation step when an earlier login has already filled the active-provider
  cache; after a restart it passes. This is a property of the check's fixture (documented in its header), not a defect.
- `bpmh-form` fails at "Print answers a PDF of the saved form", as recorded for #3394 above with the pre-fix classes;
  it is not caused by this change.

**Final packages (`69ffc538`).** The review fixes after the runs above (Chart Checklist descriptions, BC-NewBorn page
dates, the BC-AR 2007 doula boxes, BC-AR 2012's EPDS restore and substance-use "No" box, BC-NewBorn 2008's saved page,
the PRI default) were packaged from `69ffc538` with `dpkg-buildpackage -us -uc -b`, the WAR compiled by `debian/rules`
(lintian clean). Before installing, every one of the package's 1,045 `WEB-INF/jsp` files was compared with the commit
and matched. An earlier rebuild with `-nc` had kept the previous build's WAR: debhelper's build stamp skips
`dh_auto_build`, so the package carried code from before these fixes, and the comparison found 6 pages that differ.
The runs below are on a fresh `CARLOS_PROVINCE=bc` install of the checked packages (`carlos-ctl check` passed).

| Run | Result |
|---|---|
| `--tier smoke` | **PASS**, 12 of 12 |
| `billing-bc-wcb-links`, after `carlos-ctl restart` | **PASS** |
| The other 44 BC-only checks of the default profile, `--residue-audit` | 42 **PASS** and 2 known failures (findings 145 and 153), no residue. `form-bc-legacy-field-restore` passes all 5 steps and `form-bc-epds-wording` all 8 |
| The 25 province-neutral checks whose scripts use `scripts/lib/get-reject-probe.js`, which this PR changed (`expect405`, off by default), `--residue-audit` | 13 **PASS**, 10 known failures (findings 263 and 264), 2 FAIL: `get-reject-chart-notes` and `get-reject-eform-editor`, both among the 66 that fail on the base above. Their routes answer GET with 200 or 302 and write; `expect405` changes only how a 403 is read, and neither check sets it. The residue audit found 434 `form_boolean_value` rows: `rourke-measurement` deletes its `formRourke2017` row but not the checkbox rows the form keeps for it, the gap `form-rourke2017` closed for itself. Neither check is changed here |
| `profile legacy-teleplan`, `suite --profile legacy-teleplan --residue-audit`, `profile default` | `billing-bc-remittance-upload` **PASS**, no residue |
| server-log audit | 2 unexplained signatures, `Misc.areaCode` and `Misc.phoneNumber` (`StringIndexOutOfBoundsException`), both from `billing-bc-wcb-links`: `TeleplanCorrectionActionWCB2Action` (lines 195 and 196) splits the patient's second phone number, which here is 1 character, into area code and number. Neither the action nor the check is changed here |

**Negative control (form fixes).** Each pre-fix page was swapped into the install, with a Tomcat restart, and the fixed
page put back byte for byte:
- `formbcar2007pg2.jsp` and `formbcar2012pg2.jsp`: `form-bc-legacy-field-restore` fails at the BC-AR 2007 doula step
  ("formbcar2007pg2 offers no doula box"), and `form-bc-epds-wording` fails at the BC-AR 2012 reopen: no EPDS answer is
  ticked (every position `-1`).
- `formbcar2012pg1.jsp`: the substance-use "No" box reopens unticked.
- `formBCNewBorn2008pg2.jsp`: the record stores `c_lastVisited` `pg1` and reopens on page 1.
- `formbcclientchartchecklist.jsp`: the description comes back as `FAKE desc `, cut at its first `'`.
- BC-NewBorn page 2's date: on the package that kept the earlier WAR, the reopened page 2 shows "23/10/2026", page 1's
  date, instead of the 05/03/2025 saved for it.

**Defects found and fixed after the first runs.**
- BC-AR 2007 pages 2 and 3 left the doula's `<td` unclosed, so the browser read the box as the cell's attributes:
  the saved doula was never shown and never posted again.
- BC-AR 2012 page 2 defined its EPDS restore but never called it: a reopened record showed no answer ticked, and the
  next Save stored the answers as empty. The DOM-ready handler now restores them before the dirty check records the form.
- BC-AR 2012 page 1 printed the substance-use "No" box's saved state as text after the box, so it never showed ticked
  and the next Save cleared it.
- BC-NewBorn 2008 pages 2 and 3 saved themselves as page 1, so a record always reopened on page 1.
- BC-NewBorn pages 2 and 3 showed page 1's date in their own date boxes, so the next Save stored it over theirs
  (CodeRabbit).
- The Chart Checklist built its 17 free-text description boxes as Java strings with the saved value unencoded: a `'`
  ended the attribute, and `<` or `&` did not come back as typed (CodeRabbit).
- A configured PRI default billed privately even when the PRI form was not installed and another form was chosen in
  its place (CodeRabbit). The private billing type now follows the chosen form.

### Messenger Inbox locator after #5250 (2026-10-29, issue #5349)

`messenger-demographic-link` failed at its last step with a bare 20 s `page.waitForResponse` timeout and nothing
recorded. The step starts on the Archived box, after Unarchive, and goes back to the Inbox. #5250 changed the box
page's Inbox tab from a bare `DisplayMessages` href to `DisplayMessages?boxType=0` with the box's search and sort, and
the check's locator excluded every link carrying `boxType` or `orderby`, so it clicked nothing. The checks now share
one `INBOX_LINK` locator, and `clickAndLoad` names a locator that matches nothing instead of timing out.
`scripts/messenger-inbox-link.test.js` pins the locator to the mailbox JSPs offline.

Packages: `release/2026.08` at `e2517398` and the fix branch (`88f4892e`), each built as `2026.09.0~snapshot27` with
`dpkg-buildpackage -us -uc -b` in an `ubuntu:26.04` container (DrugRef from `debian/drugref.pin`, carlos-ctl 1.2.1
from its release), installed fresh with `CARLOS_PROVINCE=on scripts/deb-docker-validation.sh up`; `carlos-ctl check`
passed both times.

| Run | Result |
|---|---|
| `messenger-demographic-link`, unfixed check | **FAIL** at its last step: `page.waitForResponse: Timeout 20000ms exceeded`, no request, console issue or dialog recorded (as #5349 reported) |
| The same with only the new `clickAndLoad` guard | **FAIL** naming the locator: `No visible control to open /messenger/DisplayMessages` |
| `messenger-demographic-link`, fixed | **PASS**, 8 of 8, five runs across both installs, four with `--residue-audit`. Search Patient lists and picks the patient and Link to Patient writes the `msgDemoMap` row: the defects its manifest note named are fixed (#4149, #4130) |
| `messenger-attachments` | **PASS**, 11 of 11 through the front door, before and after the change (its Inbox hops start from pages with the Inbox button) |
| `--tier smoke` (fix-branch packages) | **PASS**, 12 of 12 |
| The 17 messenger checks, `--residue-audit` (fix-branch packages) | 13 **PASS**. `double-submit-messenger`, `search-sort-messenger-inbox` and `messenger-reply-send-archive` fail at the same steps with the unfixed scripts. `messenger-group-admin` is intermittent on both script trees ("Clicking the checkbox did not change its state": 4 of 6 runs of the unfixed tree failed). The audit reported one `messengerMembershipLock` row: the permanent lock key `GroupMembersDaoImpl.lockMembershipChanges()` inserts on the first membership change after install |

### Shared date formatters (2026-10-29, issue #5301)

The Population Report, `DateTimeFormatUtils`, Prevention's immunization expiry date and the FHIR
CommunicationRequest upload handler now format with immutable `DateTimeFormatter`s instead of
request-shared `SimpleDateFormat`s. `admin-caisi-population-report` gained a step: sixteen concurrent
requests for the report all show the same `dd/MM/yyyy` date and short Canadian time, within the hour
before MariaDB's `NOW()`. The packaged service keeps the JVM and MariaDB in the clinic's zone, so a
report rendered in another zone is hours off and fails.

The 2026.09.0~snapshot27 `carlos-emr` package was built from the `release/2026.08` fix branch at
`6dc91cdd` inside an Ubuntu 26.04 container with `dpkg-buildpackage -us -uc -b` (`CARLOS_WAR` from the
same commit, lintian clean). `carlos-emr-drugref` came from an earlier build of the same branch at its
pinned ref, and carlos-ctl 1.2.1 from its release asset. The packages were installed fresh with
`scripts/deb-docker-validation.sh up` and the Ontario demo dataset (`carlos-ctl check` clean, `:443`).

| Run | Result |
|---|---|
| The smoke tier, `demographic-add`, `lab-upload`, the 22 prevention and immunization checks and the two `admin-caisi-*` entries (default profile, `Etc/UTC`) | 34 **PASS**, 2 FAIL, 2 SKIP (below) |
| `CARLOS_TZ=America/Toronto` (`carlos-ctl init-config`, `db-apply-settings`), `caisi=on` with `ModuleNames=Caisi`: `admin-caisi-population-report` and `admin-caisi-activity-report`, twice | **PASS**, all steps |
| server-log audit | **PASS**, no unexplained signature |

- `tickler-crud` fails intermittently on "[tickler-list] xhr request failed (net::ERR_ABORTED)". With the four
  pre-fix classes compiled from the base commit and swapped into the install, it failed the same way in 3 of
  4 runs. No tickler code uses the changed classes.
- `prevention-partial-date` fails at "changing only the comment of a year-only prevention saves it and keeps
  the date year-only", as its manifest notes record (pending finding 302, #4814).
- The two `admin-caisi-*` entries skip on the default profile (`caisi=off`).
- The shipped `#ModuleNames=Caisi,HRM` sample does not start: `applicationContextHRM.xml` no longer exists.
  Use `ModuleNames=Caisi`.
- With `caisi=on` the patient search goes to `PMmodule/ClientSearch2`, which answers 403 to the test login,
  so the prevention checks run with `caisi=off`.

**Negative control.** A `DateTimeFormatUtils` that formats in UTC was swapped into the Toronto install. The
new step then **FAIL**s: "The report shows 29/10/2026 5:02 a.m., -240 minutes from the clinic's time
29/10/2026 01:02". The race itself is reproduced by the unit tests (eight threads, distinct synthetic dates),
not by this check: every request formats the same cached instant.

### Harness coverage PR #5456 (1 November 2026)

The local Ubuntu 26.04 package provenance, per-ticket runtime results, profile
runs and published-beta2 upgrade validation are recorded in
[harness-coverage-5456.md](harness-coverage-5456.md). That record distinguishes
passing workflows from product findings and unavailable fixture prerequisites.

### eForm post-save failure and consumed-token replay (2026-11-03, issue #4424)

The application fix already merged in #5042 was revalidated from `release/2026.08`
at `eba0178bdd2`, with the browser-check extension in `87c3de1486e`. No application
code, version metadata or migrations changed in this follow-up.

CARLOS and the DrugRef revision in `debian/drugref.pin` (`0d240f07ee5c`) were compiled
from source with OpenJDK 25 in an Ubuntu 26.04 container. Their WARs were packaged
with `dpkg-buildpackage -us -uc -b -nc` through the supported `CARLOS_WAR` and
`DRUGREF_WAR` inputs. The resulting `carlos-emr` and `carlos-emr-drugref`
`2026.09.0~snapshot27` debs were installed with the pinned, checksum-verified
`carlos-ctl` 1.3.0 in a fresh Ubuntu 26.04.1 systemd container, using bridge
networking and the Ontario demonstration dataset. The renderer was included:
Chromium revision 1685886 and its driver passed the committed SHA-256 checks.
`CHROMIUM_BASE_URL=https://storage.googleapis.com/chromium-browser-snapshots/Linux_x64`
selected the permitted official storage endpoint; the default hostname was denied
by the environment's egress policy. TLS verification remained enabled.

- `lintian --fail-on error`: passed, with no findings. `carlos-ctl check`: all
  checks passed. The harness completed the mandatory first-login reset.
- Focused Java action, submission guard, transaction and resource-bundle tests:
  **186 passed**, no failures, errors or skips. Node manifest/findings checks:
  **76 passed**.
- Installed `double-submit-eform`: **PASS** through nginx/ModSecurity on `:443`,
  including every rapid-submit mode, the post-save document refusal and a direct
  replay of that failed POST as the same restricted login. The first 409 names
  Add to Documents; the second 409 is the replay refusal. Both retain "patient's"
  and return `no-store`, `nosniff`, UTF-8 plain text. Exactly one eForm and note
  field remain, with no document filed. The PDF-rendering prerequisite passed.
- Related installed checks: **6 passed, none failed or skipped**:
  `application-health`, `eform-toolbar-fax-recipient` (no active fax account),
  `eform-email-two-windows`, `eform-template-outputs`, `eform-template-consult` and
  `eform-template-document-provider`. Both suite runs reported `no residue`.
- The installed log contained the confirmed-save `ADD_TO_DOCUMENTS` failure and
  stack frames, without the permission exception's message or synthetic PHI.

The first installed runs exposed two harness issues. The deliberately restricted
login cannot open the schedule reached after sign-in; the check now uses
`signIn(..., { allowForbiddenSchedule: true })`, which proves that exact 403 is
an authenticated application refusal. A deliberate POST reload also intermittently
aborted the result page's spinner image (#5217). The check now waits for that
image to decode before reloading; missing or broken images still fail. The failed
attempts also reported no fixture residue. These corrections change the browser
harness only; none of the application's failure responses were suppressed.
