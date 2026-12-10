# Test failures on `main` 9b295748: findings and verification handoff

**Status:** analysis only; no product code was changed. Every failure has a probable cause. Each needs
independent confirmation before a fix or a test change lands.
**Commit tested:** `9b295748` (Merge pull request #7151), Ontario suite.
**Purpose of this folder:** give another agent, or a maintainer, everything needed to rebuild the
environment, re-run each failing check, and confirm or overturn each classification below.

Contents:

| File | What it is |
|---|---|
| `README.md` | Findings (section A), environment rebuild (B), per-check verification recipes (C), open questions (D). |
| `still-failing-60.txt` | The 60 Playwright checks still failing at the end (one id per line, for `--only`). |
| `rerun-set-164.txt` | The 164 checks that failed in the first pass and were re-run. The 104 not in the 60 passed on re-run, once the environment was fixed. |
| `tools/trace-preload.js` | Diagnostic tracer, loaded with `NODE_OPTIONS=--require`. It logs page open/close/navigation, dialogs, downloads, console errors, POST and non-2xx responses (paths only, no bodies), failed requests, schedule state and document frames. Opt-in switches: `TRACE_INPUTVALUE=1` (textarea reads), `TRACE_SENDFAX=1` (Rx fax state before `sendFax`), `TRACE_AUTOSAVE=1` (chart autosave guards before `autoSave()`). |
| `tools/bpmh-capture-preload.js` | Captures the posted `form.note` for `/formBPMH` and the stored `formBPMH.note` the moment the response arrives, before the check's cleanup runs. Output file: `BPMH_CAPTURE_OUT`. |
| `tools/chrome-unload-ok.sh` | Wrapper that turns off Chromium's `DeprecateUnload`, so the browser's own unload console error does not fail master-record/eChart checks. It was needed only on Chromium 158 in the first pass. |
| `tools/run-mariadb-lanes.sh`, `tools/lanes.json` | Runs the four MariaDB integration lanes as CI does. `lanes.json` maps line numbers in `.github/workflows/maven-project.yml` (425/438/452/464) to each lane's `-Dtest` list. |

---

## A. Findings

### First pass (summary)
- **Maven:**
  - Full H2 suite: 52,851 tests, 1 failure, 0 errors, 555 skipped.
  - MariaDB 11.8.8 lanes, all clean: generated schema 3,594 tests, Flyway ON 634, Flyway BC 522, legacy JDBC URL 51.
  - About 310 of the skips need an installed Debian-package CDS environment and were not run.
  - `PrescriptionQrCodeUIBeanUnitTest` (via `NioFileManagerImpl`) leaves an untracked `id_file` in the repo root, which is not gitignored.
- **Playwright, Ontario** (1,042 checks):
  - First pass: 794 pass, 164 fail, 84 skip, after the environment fixes in section B.
  - All 164 were re-run (list in `rerun-set-164.txt`): 101 passed, 63 failed.
  - Raising Tomcat's `maxParameterCount` fixed 3 more, leaving **60** (`still-failing-60.txt`).
- On MariaDB 10.11 the generated-schema lane showed 13 problems that do not occur on 11.8.8 (CI's version). This is a server-version effect, not a defect.


This follows up the earlier run report (first-pass run report: summarised in "First pass" below). Each failure still open there was re-run and traced to a cause. No repository code was changed.

How the failures were traced:
- Each check was re-run alone with a request, dialog and download tracer (Playwright 1.61.1, Chrome for Testing 149).
- The tracer logged page state at the step that failed.
- Database rows were read at the moment each request was answered.

## Summary

The earlier report left 164 failing Ontario checks.
- Re-runs after fixing the environment brought that down to 63.
- Raising Tomcat's parameter limit brought it to 60.
- All 60 are classified below.

| Category | Checks |
|---|---|
| **CARLOS defects** (confirmed in code and traced) | 11 |
| **Minor header defect, hidden by the packaged nginx front door** | 10 |
| **Stale or defective test** (CARLOS changed on purpose, or the check was wrong) | 30 |
| **Known defect, documented in the suite manifest** | 3 |
| **Environment** (needs the packaged install, WAF or nginx, or Flyway history) | 6 |
| Unresolved | 0 |

Maven: the 1 failure is a **test-order leak** between two integration tests, not a product defect (see the end of this report).

---

## 1. CARLOS defects

### 1.1 Visual eForm Editor builds its base URL with a hard-coded `https://` (5 checks)
- **Where:** `src/main/webapp/WEB-INF/jsp/eform/visualEformEditor.jsp:495`: `vPath = ("https://" + location.host + "/" + firstElement + "/")`.
- **Effect:** on any plain-HTTP origin (direct Tomcat, a dev box, or a forwarded port), the measurements XHR fails with `ERR_SSL_PROTOCOL_ERROR`, and the editor raises a console error. Behind TLS it works only because the scheme happens to match.
- **Fix:** use `location.protocol` or a context-relative URL.
- **Checks:** `admin-index-links`, `eform-visual-editor-default-edit`, `gap-encounter-visual-eform-editor`, `page-health-admin-panel:2of2`, `xss-poison-admin-users-billing`.

### 1.2 Stored XSS in legacy encounter forms (`xss-poison-echart`)
These forms write the patient name without encoding (`<%= props.getProperty(...) %>`). All paths are under `src/main/webapp/WEB-INF/jsp/form/`:
- `formannualfemale.jsp:288` and `formannualmale.jsp:290`, plus the V2 copies (`formannualfemaleV2.jsp:304`, `formannualmaleV2.jsp` around line 299): `pName` inside a `value="..."` attribute.
- `formmmse.jsp:146-147` and `formperimenopausal.jsp:319-320`: `pName` in a hidden input and in body text.
- `formimmunallergy.jsp:339-346`: `c_surname` and `c_givenName`.

A patient name that contains markup runs as script when one of these forms opens.
- **Fix:** use `<carlos:encode>`, with the `htmlAttribute` context for attributes.

A lower-severity finding from the same check: the prevention comment appears double-encoded. The visible span at `prevention/index.jsp:1037` encodes it once. The likely source is the tooltip at line 1026, which uses `SafeEncode.forTooltipText`, i.e. `forHtmlAttribute(forHtmlContent(v))`. This is a display defect only, and not fully confirmed.

### 1.3 ON MOH ES/OU reports render nothing in current Chrome (`billing-on-reports-inr-eoy`)
- **Where:** `src/main/webapp/js/billing-moh-report.js:19` transforms the report in the browser with `XSLTProcessor`.
- **Cause:** Chrome for Testing 149 (full build) no longer has `XSLTProcessor` (`typeof XSLTProcessor === 'undefined'`). The headless shell still has it, so a CI run on the shell would miss this. The stylesheets `/billing/CA/ON/ES.xsl` and `OU.xsl` are served correctly.
- **Fix:** run the transform on the server (`BillingLegacyReport2Action` / `billingLreport.jsp`).

### 1.4 Schedule week view: jumping a month forward and back loses the week (`schedule-quick-search-appointment`). Regression from #7019 (b86cb9dd, Dec 9)
- **Where:** `src/main/webapp/WEB-INF/jsp/provider/schedulePage.js.jsp`, `getLocation`. It now jumps from `#scheduleCurrentDate`, which in week view is the week's start, not the selected day.
- **Traced** with an appointment on Dec 11:
  - The week view shows Dec 6.
  - Month forward goes to Jan 6, which displays the week of Jan 3.
  - Month back goes to Dec 3, which displays the week of Nov 29.
- The original week is never shown again, so the appointment's status link is missing and the click times out.

### 1.5 Busy-render 503 loses its `Cache-Control` (`stored-document-mutations`)
- **Where:** `ManageDocument2Action.sendRenderBusy:932` sets `Retry-After: 1` and `Cache-Control: no-store`, then calls `sendError(503)`.
- **Cause:** `ResponseDefaultsFilter` is mapped on the ERROR dispatcher too (`web.xml:75-78`). Its `setCaching` runs again on the error dispatch and overwrites the header with `no-store, no-cache, must-revalidate`.
- **Reproduced** by sending 80 concurrent page renders: 26 answered 503 with that rewritten header.
- The packaged nginx hides this.
- Also seen: page numbers beyond the end of a document answer 500, not a 4xx.

### 1.6 Rx: an "until &lt;date&gt;" instruction inherits the previous quantity and a derived duration (`rx-strength-quantity`). Probable defect; needs a maintainer decision
- **Where:** `RxWriteScript2Action.java:1349-1356` (#6424, f493bf71).
- **Cause:** when parsing yields quantity 0, the code keeps the previous quantity and calls `deriveDurationFromQuantity(...)`. "Take 1 tab po daily until 11/12" then gets duration 60 and quantity 60; the check, which came in the same commit, expects 0.
- Either the code or the check is wrong. The prescriber-safe reading is that a date-bounded instruction should not invent a quantity.

### 1.7 Binary responses are sent with `;charset=UTF-8` (`echart-two-patient-isolation`)
- **Where:** `ResponseDefaultsFilter.java:326` always calls `setCharacterEncoding("UTF-8")`, so PNGs go out as `image/png;charset=UTF-8`.
- **Effect:** Playwright's `response.body()` text-decodes the bytes (74,220 bytes of `efbfbd…` instead of a 41,038-byte PNG), and the check fails. The image itself is valid when fetched directly, and browsers display it.
- The quirk is in the app; the failure is a test artifact.

## 2. Minor header defect, hidden by the packaged front door (10 checks)

`ResponseDefaultsFilter.setCaching` skips the context root `/`, because its last path segment is empty. So `/carlos/` has no `Cache-Control` when Tomcat is reached directly. In the packaged install nginx adds the header, so the issue appears only without nginx.

Related findings, not tied to a failing check:
- `/form/formPositionHazard` sends only `Cache-Control: no-cache`.
- `ViewBillingOnStatus2Action.java:113-127` calls `applyNoCacheHeaders` → `setHeader` four times, so only `max-stale=0` survives.

**Checks:** `page-health-admin-panel:1of2`, `page-health-footer-links`, `page-health-inbox-edoc`, `page-health-master-record`, `page-health-patient-hubs`, `page-health-preferences-referrals`, `page-health-report-index`, `page-health-schedule-topbar`, `page-health-tickler-msg-consult`, `i18n-locale-walk`. Two more checks hit this header issue too but have a further cause: `page-health-admin-panel:2of2` (counted in §1.1) and `page-health-echart-navbar` (counted in §3).

## 3. Stale or defective tests (30 checks)

In each of these, CARLOS behaves as its own later commit intends, or the check was wrong when it was written.

| Check | Cause |
|---|---|
| `upstream-small-fixes` | Expects sort column 6; `documentReport.jsp:435` sorts on `[[5,'desc']]` (#6182). |
| `login-oauth-session` | Greps for `public synchronized boolean isBlockAndReserve(`, changed by #7008. |
| `eform-library-privilege` | The expected CSP lacks `form-action 'self'`, added in #6891. |
| `prevention-add-data` | Flu now defaults to Inf (#6987). |
| `dashboard-display` | `Oscar.js popup2` reuses its named window, so no new page event fires. |
| `admin-audit-log` | The flatpickr calendar covers the Purge button. |
| `gap-billing-ra-premium-settle35`, `csrf-runtime-forms` | Look for RA rows as `a[onclick]`; fbb6ff83 made them `<button>`s. |
| `get-reject-consult-config-update-institution-doctor` | Expects a 302; 92400219 (#6833) answers 403 in place. |
| `gap-encounter-rx-add-favourite` | `WriteScript.jsp:1868` now raises `alert('Changes saved!')` (f493bf71). |
| `rx-legacy-null-fields` | `RxPrescriptionData.addToFavorites:3123` keeps a NULL repeat (#6424); the check expects 0. |
| `authz-read-chart-note-history`, `group-note-selection`, `chart-context-request-guards` | Snapshot `casemgmt_note_lock.lock_acquired`, which open editors now renew every minute (#7014, 3cfafa1c). |
| `echart-navbar-modules`, `page-health-echart-navbar` | The Mental Health alert is the legacy "only rostered patients" prompt (`formmhreferral.jsp:94-95`), and the patient's roster status is blank. The detached links come from the crawler racing a forms list that re-renders. |
| `pmm-attach-note-two-window-isolation` | `attachClient.jsp` now sorts on the server (`button[name=tableSortChange]`, 7bcbb57d); the check expects `a.table-sort`. |
| `rx-card-input-validation` | `updatePropertyLocked` requires `draftRevision` and `calculationAck` (#6424); the check's direct POST sends neither and gets 409 `STALE_RX_STASH`. |
| `rx-custom-name-edit`, `waf-clinical-text-corpus-rx-custom-drug-name` | `prescribe.jsp:290` saves the custom name on `onchange`, not `onkeyup` (f493bf71); the check types without blurring the field. |
| `billing-on-admin-config`, `xss-poison-billing` | Opening the dx search now searches the claim's current code (#7019, `ViewBillingDiagSearch2Action.java:68-73`, as OSCAR 19 did). A single match auto-selects and closes the popup within 0.1 s, before the check can use it. (UX note: a claim that already has a dx cannot browse the search until the box is cleared.) |
| `echart-issues-filter-note-editor` | Reads the editor textarea before the note text arrives. Since bf7f6b67 (Dec 7), Edit loads the note asynchronously over JSON (`fetchNote` → `CaseManagementView?method=viewNote&format=json`). |
| `rx-print-profile` | Waits for a `/CaseManagementEntry` POST with `method=edit`. Since bf7f6b67, Edit no longer sends that POST: it loads the note over JSON, then asks for the lock (traced: JSON read → lock request → confirm "edit in another window" → no `method=edit`). |
| `eform-template-document-provider` | Since #6878/#6970 (92400219), stored HTML renders in a sandboxed `srcdoc` iframe (`ManageDocument2Action.java:1371-1385`); the check reads the outer page, which has no text. |
| `delegated-admin-installed` | The check's "unlock reader" holds `doctor` plus a role granting `_admin.unlockAccount r`. The standard seed gives `doctor` `_admin.unlockAccount o` (`V1.0.2__on_data.sql:36045`). The #6955 rule makes a same-priority role-level `o` win (`OscarRoleObjectPrivilege.evaluateSingleObject`, step 6). The 403 is therefore correct. The check and the rule came in the same commit, so this check cannot pass against the standard seed. |
| `note-browser-controls`, `page-script-repairs` | The note print works (a `%PDF` attachment is downloaded). But the download event fires on the note-browser page, not on the `popup1` window the checks watch: this happened with both the full build and the headless shell. `popup()` in `noteBrowser.jsp` is unchanged, so this is Playwright/Chromium event attribution. The checks should listen on the context or the opener. |
| `rx-preview-loading-notes` | The check adds its fake fax option only when the `<select>` is empty. This DB has two active `fax_config` senders, but the Rx patient has no pharmacy. `FaxDestination.forQueue` therefore rejects the blank destination (`ViewScript2.jsp:1057-1077`), both options render `disabled`, and `selectedIndex` is -1. `sendFax` then returns at its `selectedIndex < 0` guard, before the warning it is meant to show. The page is right; the check depends on there being no fax config. |
| `waf-clinical-text-corpus` (BPMH row) | Byte-level capture: the note posted to `/formBPMH` and the stored row are identical (385 bytes). Browsers submit textarea newlines as CRLF (HTML form encoding), and BPMH stores them exactly. The check compares against its own LF-joined text, so this row cannot pass. |

## 4. Known, documented defects (3 checks)

The suite manifest notes say these fail on purpose, but each entry's `expectedFailure` is `null`, so the runner reports them as failures:
- `prevention-partial-date` (finding 356)
- `boundary-messaging-text` (finding 359)
- `search-sort-billing-dx-search` (`&#146;` in descriptions; `billingDigSearch.jsp:44` reads `self.opener`)

Setting `expectedFailure` on these three entries would stop them showing as new failures.

## 5. Environment (6 checks)

| Check | What it needs |
|---|---|
| `clinic-demo-name` | Flyway history in the database (this dev DB has none). |
| `forwarded-port-base-href`, `front-door-context-isolation` | The nginx front door (direct Tomcat answers `GET /` with 200, not 302). |
| `rx-renal-waf-privacy`, `error-sanitization` | The WAF and an installed package descriptor. |
| `popup-opener-echart-forms` | The packaged front door. |

## 6. Devcontainer defect found along the way

`.devcontainer/development/config/tomcat/conf/server.xml` does not set `maxParameterCount`, so Tomcat's default of 1,000 applies. The packaged `debian/assets/tomcat/server.xml:92` sets 10,000. Large forms then lose fields in the devcontainer only. Raising the limit here fixed `form-rourke2020-growth`, `form-rourke2020-growth-storage` and `rx-fax-reprint-represcribe`.

## 7. Maven: the 1 failure is a test-order leak

- **Failing test:** `ProviderLabRoutingDaoIntegrationTest$FindByLabNo.shouldReturnSingleResult_whenLabNoMatches` hard-codes `lab_no` 30.
- **Leak:** `GenericLabVersionFilingIntegrationTest.removeFixtures` (lines 136-158) never deletes the `ProviderLabRoutingModel` rows. Those rows are written through `MrpRoutingService.matchPatientLab` → `ProviderLabRouting.reconcileMrpRouting` (a provider `"0"` row).
- **Why it is order-dependent:** it fails only when the leaked lab id happens to be 30. It passes alone (16/16), and an ordered pair run also passed (14/14 and 12/12).
- **Fix:** add `delete from ProviderLabRoutingModel p where p.labNo in ?1` to that cleanup, and stop hard-coding `lab_no` 30 in the DAO test.

## Suggested priorities

1. **Stored XSS in the legacy forms** (§1.2): security.
2. **Week-view month navigation** (§1.4): a fresh regression in daily scheduling.
3. **MOH ES/OU reports** (§1.3): blank in current Chrome.
4. **Visual eForm Editor `https://`** (§1.1).
5. **Rx "until date" duration** (§1.6): decide which is right, the code or the check.
6. **`ResponseDefaultsFilter`** header issues (§1.5, §1.7, §2): low impact behind nginx.
7. **Test maintenance:**
   - the 30 stale checks
   - `expectedFailure` for the 3 known defects
   - the devcontainer `maxParameterCount`
   - the Maven cleanup

---

## B. Rebuilding the environment

The investigation ran in a disposable cloud container: JDK 25, Tomcat 11.0.29, MariaDB 11.8.8, and the
demo ON database from `.devcontainer/db/scripts/development.sql`. **Use a disposable database only**;
many checks mutate rows and some delete what they own.

1. **Build and deploy.**
   - Run `mvn -o -B -ntp package -DskipTests` with `JAVA_HOME` set to a JDK 25. (Maven fails with "release version 25 not supported" under an older JDK.)
   - Deploy the WAR as `/usr/local/tomcat/webapps/carlos`.
2. **Tomcat** (direct; no nginx or WAF in front):
   - `CATALINA_OPTS="--add-opens java.base/java.net=ALL-UNNAMED -Djava.awt.headless=true -Dcarlos_override_properties=<props> -Xmx3g"`, with `LANG=LC_ALL=C.UTF-8`.
   - Add `maxParameterCount="10000"` to the 8080 connector, to match `debian/assets/tomcat/server.xml:92`. **Without it, the Rourke 2020 and Rx fax re-represcribe checks fail** (section 6 of the findings).
3. **Properties:** the run used a package-style properties file (`/root/carlos-pkg.properties`). It changed these from the template:
   - `login_lock=true`
   - `CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true`
   - `PGP_BIN=/usr/local/bin/carlos-export-pgp`
   - `PGP_KEY=export-validation@carlos.invalid`
   - `PGP_ENV=GNUPGHOME=/var/lib/carlos-export-gnupg`

   Also, the devcontainer `/root/carlos.properties` was moved aside, so the package file is the only override.
4. **DrugRef** must be running. Without it every drug search answers 503, which failed many Rx checks in the first pass.
5. **Server-side browser renderer** (PDF, print, download and graph endpoints): needs a real Chromium path and a matching chromedriver, or those endpoints answer 503.
6. **Node:**
   - Playwright **1.61.1** (`/opt/pw161`), `PLAYWRIGHT_BROWSERS_PATH=/opt/pw161/browsers`.
   - `CHROME_PATH` pointing at the **full** Chrome for Testing 149.0.7827.55 build (`chromium-1228/chrome-linux64/chrome`).
   - Extra modules: `pngjs`, `entities`.
   - Note that the full build lacks `XSLTProcessor` while the headless shell still has it (finding 1.3).
7. **Suite environment.** The run used the same variables as `scripts/deb-docker-validation.sh` (`write_suite_env`), mapped to the host. The ones that mattered:

   ```sh
   BASE_URL=http://127.0.0.1:8080/carlos  TEST_USER=carlosdoc  # TEST_PASSWORD/TEST_PIN/TEST_PASSWORD_HASH: see CLAUDE.md (dev-only)
   MYSQL_HOST=127.0.0.1 MYSQL_USER=root MYSQL_DATABASE=carlos   # MYSQL_PASSWORD: .devcontainer/development/config/shared/local.env
   CARLOS_SUITE_PROVINCE=ON EXCLUSIVE=1 CARLOS_DISPOSABLE_VM=true CARLOS_DISPOSABLE_HOST=true
   CARLOS_PROPERTIES_FILE=<props> CARLOS_INSTALLED_PROPERTIES_FILE=<props> CARLOS_INSTALLED_WEBAPP_DIR=/usr/local/tomcat/webapps/carlos
   DOCUMENT_DIR=/var/lib/CarlosDocument/carlos/document/ BASE_DOCUMENT_DIR=/var/lib/CarlosDocument  (plus the other *_DIR paths under it)
   RX_EXPECTED_BUILD_TAG=2026.08.0-beta11 EXPECTED_BUILD_VERSION=2026.08.0-beta11   # must match the built WAR, or rx-fax-reprint-represcribe fails
   LAB_UPLOAD_SERVER_LOG=<path of the Tomcat stdout log>
   FAX_TRANSPORT_STUB=off STORED_DOCUMENT_EXPECT_CONTENT_UPDATES=true LOGIN_AGREEMENT_EXPECT=hidden
   NOTE_DEMOGRAPHIC_NO=2 PREVENTION_BRAND_QUERY=Tdap APPOINTMENT_DAYS_AHEAD=400 (fixture ids: see write_suite_env)
   ```

8. **Run one check:**

   ```sh
   node scripts/run-playwright-suite.js --province ON --only <check-id> [--only <id> ...] --junit
   # with the tracer:
   NODE_OPTIONS="--require $PWD/docs/investigations/2026-12-10-main-9b295748-test-failures/tools/trace-preload.js" \
     node scripts/run-playwright-suite.js --province ON --only <check-id> 2> trace.log
   ```

   Run checks **serially**. A burst of parallel renders can trigger the busy 503 (finding 1.5) in unrelated checks.

**Environment state left behind** that can skew a re-run:
- `fax_config` has two active sender rows (ids 1 and 17), which affects `rx-preview-loading-notes`.
- The `display_document_as` property row was deleted.
- The DB has no Flyway history, which affects `clinic-demo-name`.

---

## C. Verification recipes (per finding)

Each recipe says how to confirm the classification. The bracketed tag is the category from section A.

### Confirmed defects
- **1.1 Visual eForm Editor `https://`** [defect]:
  - Open `/eform/visualEformEditor` (the Administration > eForms Visual Editor link) over plain HTTP.
  - The trace shows `REQFAIL ... ERR_SSL_PROTOCOL_ERROR` for the measurements XHR.
  - Read `src/main/webapp/WEB-INF/jsp/eform/visualEformEditor.jsp:495`.
  - Confirmed if changing the scheme to `location.protocol` clears all 5 checks.
- **1.2 Legacy form XSS** [defect, security]:
  - Give a synthetic patient a surname of `"><img src=x onerror=alert(1)>`.
  - Open each listed form (`formannualfemale.jsp`, `formannualmale.jsp`, both V2s, `formmmse.jsp`, `formperimenopausal.jsp`, `formimmunallergy.jsp`) from that patient's eChart.
  - Confirmed if a dialog fires or the DOM has an injected element.
  - Grep: `grep -n 'getProperty("pName"\|c_surname\|c_givenName' src/main/webapp/WEB-INF/jsp/form/*.jsp`.
  - For the prevention double-encoding: compare the text of the comment span with its `title`, using a comment that contains `&` or `<`.
- **1.3 MOH ES/OU** [defect]:
  - In the full Chrome build, `typeof XSLTProcessor` is `'undefined'`; in `chromium.launch()` (headless shell) it is `'function'`.
  - Open the ON billing report ES or OU: blank in the full build.
  - Stylesheets: `GET /billing/CA/ON/ES.xsl` answers 200 `application/xml`.
- **1.4 Week-view drift** [defect, regression #7019]:
  - In week view with a date mid-week (e.g. Thu Dec 11), press month forward, then month back.
  - The week shown should contain Dec 11, but it is the week of Nov 29.
  - With `trace-preload.js`, the `SCHED` lines show `q=` and `shown=` per load.
  - Read `getLocation` in `src/main/webapp/WEB-INF/jsp/provider/schedulePage.js.jsp`, and `git show b86cb9dd -- src/main/webapp/WEB-INF/jsp/provider/schedulePage.js.jsp`.
- **1.5 503 Cache-Control** [defect, minor]:
  - Fire about 80 concurrent `ManageDocument` page renders at one stored PDF.
  - Some answer 503, with `Retry-After: 1` but `Cache-Control: no-store, no-cache, must-revalidate`.
  - Compare `ManageDocument2Action.sendRenderBusy` (around line 932) with `web.xml:75-78` (ERROR dispatcher) and `ResponseDefaultsFilter.setCaching` (around line 272).
- **1.6 Rx "until" duration** [probable defect]:
  - In Rx, enter "Take 1 tab po daily until 11/12" after a quantity was set.
  - Observe duration 60 and quantity 60.
  - Read `RxWriteScript2Action.java:1349-1356` and `deriveDurationFromQuantity`. Decide against the expectation in the check `rx-strength-quantity`.
- **1.7 PNG charset** [defect, minor]:
  - Run `curl -sI` on a measurement graph PNG endpoint: it shows `Content-Type: image/png;charset=UTF-8`.
  - Code: `ResponseDefaultsFilter.java:326`.
- **2 Context-root Cache-Control** [minor]: `curl -sI http://127.0.0.1:8080/carlos/` has no `Cache-Control`. Through the packaged nginx it is present.

### Stale or defective tests
Confirm each by reading the cited commit and the check line, then patch the check locally. Each should pass without a product change.
- **Lock snapshots** (`authz-read-chart-note-history`, `group-note-selection`, `chart-context-request-guards`):
  - Exclude `lock_acquired` from the snapshot. For example, `scripts/lib/chart-modern-conflict-checks.js:14-15` has `LOCK_COLUMNS`, and `scripts/lib/print-program-visibility-checks.js:232-238` and `:371` snapshot it too.
  - Background: `CasemgmtNoteLockDaoImpl.renewForSession:97` and #7014.
- **`rx-print-profile`, `echart-issues-filter-note-editor`:**
  - `TRACE_AUTOSAVE=1` shows the first autosave guard state, which is clean.
  - Then the Edit click produces `POST CaseManagementView (json)` → `POST CaseManagementEntry (json)` → confirm dialog → `POST CaseManagementView (html)`, with no `method=edit`.
  - The check should wait for `noteId` to change and for `caseNote_note` to hold the loaded text (see `fetchNote` in `src/main/webapp/js/newCaseManagementView.js.jsp:2723`).
- **`note-browser-controls`, `page-script-repairs`:**
  - The trace shows `P5 DOWNLOAD Encounter-<ts>.pdf` on the note-browser page, then `P6 OPEN` with a blank URL for the popup.
  - The same happens with the headless shell.
  - Change `popup.waitForEvent('download')` to `context.waitForEvent('download')` (in `note-browser-controls` around line 243, and in `page-script-repairs` around line 366).
  - **Open question:** confirm whether CI's Playwright version attributes the download differently. `.github/workflows/cds-export-installed.yml` pins `playwright@1.56.1`. Is this suite run in CI, and with which version?
- **`rx-preview-loading-notes`:**
  - Use `TRACE_SENDFAX=1`: `opts:2`, all flags false, `warningHidden:true`, result `warning:false`.
  - Run `SELECT id,active,providerType FROM fax_config`: two active rows with a blank `providerType`, which maps to MIDDLEWARE.
  - The Rx patient has no preferred pharmacy, so `FaxDestination.forQueue(null, MIDDLEWARE)` throws, every `<option>` is `disabled`, and `selectedIndex` is -1.
  - To confirm: deactivate both rows, or give the patient a pharmacy with a 10-digit fax, and the check should pass.
- **`waf-clinical-text-corpus` (BPMH row):**
  - `WAF_CORPUS_ONLY=bpmh-medication-history` reproduces it alone in about 6 s.
  - With `tools/bpmh-capture-preload.js`, the sent and stored notes are identical: 385 bytes, with `\r\n` line breaks.
  - The comparison at `scripts/waf-clinical-text-corpus-playwright-checks.js:783` uses the LF-joined corpus.
  - Normalise CRLF before comparing, or decide whether `/formBPMH` should normalise line endings.
- **`delegated-admin-installed`:**
  - Run `SELECT roleUserGroup,privilege,priority FROM secObjPrivilege WHERE objectName='_admin.unlockAccount'`: `admin x 0` and `doctor o 0`.
  - The check gives the reader `doctor` plus `FAKEunlk… r 0` (`scripts/delegated-admin-installed-playwright-checks.js:87-102`).
  - `OscarRoleObjectPrivilege.evaluateSingleObject` step 6 lets a bare same-priority role `o` win.
  - Fix the check by not giving the reader `doctor` (or by using a copied role without that row), **or** decide the seed's `doctor o` row is wrong.
- **`billing-on-admin-config`, `xss-poison-billing`:**
  - The trace shows the dx-search popup open and close within 0.1 s, via `billingDigSearch.jsp` autoSelect → `CodeAttach` → `self.close`.
  - The cause is `ViewBillingDiagSearch2Action.java:68-73` (#7019).
  - The checks should clear the dx box first, or expect auto-selection.
- **`eform-template-document-provider`:** the trace `DOC` line shows `{len:0, frames:1}`. Read the `srcdoc` iframe instead (`ManageDocument2Action.java:1371-1385`, 92400219).
- **The rest** (`upstream-small-fixes`, `login-oauth-session`, `eform-library-privilege`, `prevention-add-data`, `dashboard-display`, `admin-audit-log`, RA row locators, `get-reject-consult-config-update-institution-doctor`, `gap-encounter-rx-add-favourite`, `rx-legacy-null-fields`, `echart-navbar-modules`, `page-health-echart-navbar`, `pmm-attach-note-two-window-isolation`, `rx-card-input-validation`, `rx-custom-name-edit`, `waf-clinical-text-corpus-rx-custom-drug-name`): the cited file and line is the evidence. Diff the check's expectation against it.

### Known documented / environment
- `prevention-partial-date`, `boundary-messaging-text`, `search-sort-billing-dx-search`: the manifest notes in `scripts/playwright-suite.json` say they fail on purpose, but `expectedFailure` is `null`.
- `clinic-demo-name`, `forwarded-port-base-href`, `front-door-context-isolation`, `rx-renal-waf-privacy`, `error-sanitization`, `popup-opener-echart-forms`: re-run them in the packaged Debian install with nginx and the WAF (`scripts/deb-docker-validation.sh`). They are expected to pass there; confirm that.

### Maven test-order leak
```sh
JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o -B -ntp test -Dcheckstyle.skip=true -Djacoco.skip=true \
  -Dtest='GenericLabVersionFilingIntegrationTest,ProviderLabRoutingDaoIntegrationTest*' \
  -Dsurefire.runOrder=reversealphabetical -Dtest.forkCount=1
```
- This ordered run passed, because the leaked lab id was not 30.
- To force the failure, insert a `providerLabRouting` row for `lab_no=30` before `ProviderLabRoutingDaoIntegrationTest$FindByLabNo`. Or loop the full suite until the id collides.
- The leak itself: `GenericLabVersionFilingIntegrationTest.removeFixtures` (lines 136-158) never deletes `ProviderLabRoutingModel` rows.

---

## D. Open questions for the next investigator
1. Is `scripts/run-playwright-suite.js` run in CI, and with which Playwright and Chromium? That decides whether the XSLT (1.3) and download-attribution findings also show up in CI.
2. 1.6: is a date-bounded Rx instruction meant to keep the previous quantity?
3. `delegated-admin-installed`: is the seeded `doctor` `_admin.unlockAccount o` row intentional, given that #6955 makes it override any delegated read grant?
4. BPMH: should clinical notes be stored with CRLF as the browser submits them, or normalised to LF as some other paths do (e.g. `BpmhDrug` instructions)?
5. The prevention tooltip double-encoding (1.2): confirm with a comment that contains `&`.
