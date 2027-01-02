<!--
  SPDX-FileCopyrightText: 2026 CARLOS Contributors
  SPDX-License-Identifier: GPL-3.0-or-later
-->

# Tier-1 UI Retirement Merge Handoff (PR #7678)

- **Branch:** `claude/fervent-wozniak-c3t9dk-tier1-cleanup`
- **Base commit:** `b917befaeceeffb5a67e00aa0ac8f5687eb930e8`
- **Scope:** 3 disjoint signed-off commits retiring 3 superseded UI stacks (54 deleted files: 40 main / 8,506 lines + 14 tests / 4,906 lines; 35 edited files; `+208 / -15,042` total).
- **Conflict-free merge discipline:** Zero shared global files, zero forbidden paths, and zero `scripts/coverage/floors/` or `scripts/coverage/evidence/` files are modified on this branch.

## 1. Commits on This Branch

| Commit | Scope | Summary | Stats |
|---|---|---|---|
| `73aa2be7cf6df9fbfc9dd11496dfb4f6ccd76125` | `refactor(rx)` | Retire full-page `WriteScript.jsp` editor (`DEF-206`) | 32 files (`12` deleted, `20` edited), `+54 / -8,821` |
| `eb48caa3cc24978e2cfe83452a3205ecb24eb4b2` | `refactor(billing-bc)` | Retire older BC bill correction UI (`DEF-234` / `#4695`) | 20 files (`18` deleted, `2` edited), `+8 / -3,290` |
| `f56c4312ad8c688eddc838ab95ac809a755318b2` | `refactor(mcedt)` | Retire pre-mailbox MCEDT UI (`DEF-255`) | 37 files (`24` deleted, `13` edited), `+146 / -2,931` |

*(Followed by the commit adding this handoff document.)*

---

## 2. Exact Deleted & Edited Files per Workstream

### Workstream 1 — Rx Full-Page Editor (`DEF-206`, `73aa2be7c`)

**Keep-list preserved:** `RxWriteScriptController.java` is completely untouched (all 6 live `@PostMapping` operations across `/rx/` and `/carlosrx/`, plus `@GetMapping(path = "/rx/writeScript", params = "!parameterValue")` at line 102). `SearchDrug3.jsp`, `carlosrx/SearchDrug.jsp`, `RxInstructionController.java`, `RxStashController.java`, `RxRenewalListController.java`, `RxSavePrescriptionController.java`, and `ClinicalProseWafExclusionRegressionTest.java` are untouched.

**Main files deleted (8 files — 4,467 lines):**
- `src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/LegacySigPreviewService.java` (822)
- `src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxRetiredEditorController.java` (232)
- `src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScriptForm.java` (440)
- `src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScriptViewModel.java` (180)
- `src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScriptViewModelAssembler.java` (344)
- `src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp` (510)
- `src/main/webapp/js/rx/writeScript.js` (1,295)
- `src/main/webapp/share/javascript/rx-legacy-sig.js` (644)

**Test files deleted (4 files — 2,895 lines):**
- `scripts/rx-legacy-editor-form.test.js` (2,555)
- `src/test/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxLegacyUnitParityUnitTest.java` (242)
- `src/test/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScriptFormLogPrivacyUnitTest.java` (34)
- `src/test/java/io/github/carlos_emr/carlos/web/RxAddFavoriteJspRegressionTest.java` (64)

**Edited files (20):**
- Main (2): `StagedSigCalculator.java` (removed `LegacySigPreviewService` / `WriteScript.jsp` Javadoc refs; kept `administrationUnit(String)`), `RxSaveRefusals.java` (trimmed class Javadoc, removed dead `reportLegacyRecovery` and 4 unused imports).
- Java tests (12): `PrescribingPage.java`, `RxRepeatedPatientBindingIntegrationTest.java`, `RxWriteScriptControllerCardCorrectionUnitTest.java`, `StagedSigStateMachineUnitTest.java` (trimmed 10 pure + 5 mixed `LegacySigPreviewService` tests while keeping live `StagedSig`/`StagedSigCalculator`/`StagedSigNoticeFormatter`/`RxUtil` assertions), `RxSaveReceiptCommitIntegrationTest.java`, `RxStashControllerUnitTest.java`, `RxStashWriteIsolationUnitTest.java`, `RxWriteScriptControllerWriteIsolationUnitTest.java`, `RxPatientWriteAuthorizationUnitTest.java`, `RxDoseTextJspRegressionUnitTest.java`, `RxPatientLinkJspRegressionUnitTest.java`, `RxDrugInfoLinkJspRegressionTest.java`.
- Node / Playwright scripts (6): `scripts/renal-dosing-refresh.test.js`, `scripts/rx-drug-info.test.js`, `scripts/rx-limited-use-code-persistence.test.js`, `scripts/xss-issue-3056-encoding.test.js`, `scripts/rx-medication-preservation-playwright-checks.js` (navigates directly to `/rx/writeScript?demographicNo=${patient}`), `scripts/rx-favorites-choose-drug-playwright-checks.js` (asserts HTTP `405` on stale `POST /rx/writeScript`).

---

### Workstream 2 — Older BC Bill Correction UI (`DEF-234` / `#4695`, `eb48caa3c`)

**Keep-list preserved:** `AdjustBillController`, `billings/ca/bc/adjust/**`, `adjustBill.jsp`, `billStatus.jsp`, all `billings/ca/bc/wcb/WcbCorrection*`, `billingTeleplanCorrectionWCB.jsp`, `TeleplanCorrectionFormWCB.java`, Ontario's `billings/ca/on/web/BillingCorrectionReviewController.java`, and `WEB-INF/jsp/billing/CA/ON/billingCorrection*.jsp`. `scripts/lib/bc-billing-mutators.js` had zero references to retired BC correction routes and is untouched.

**Main files deleted (14 files — 2,231 lines):**
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcCorrectionController.java` (225)
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcCorrectionReviewViewModel.java` (162)
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcCorrectionStaging.java` (210)
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcCorrectionValidationService.java` (276)
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcCorrectionViewModel.java` (144)
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcCorrectionViewModelAssembler.java` (285)
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BillingCorrectionSubmitService.java` (198)
- `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingCorrection.jsp` (322)
- `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingCorrectionReview.jsp` (162)
- `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingCorrectionSubmit.jsp` (62)
- `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingCorrectionValid.jsp` (47)
- `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingDataRetrieve.jspf` (35)
- `src/main/webapp/css/billing/CA/BC/billingCorrection.css` (14)
- `src/main/webapp/js/billing/CA/BC/billingCorrection.js` (89)

**Test files deleted (4 files — 972 lines):**
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcBillingCorrectionJspIntegrationTest.java` (104)
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcCorrectionControllerUnitTest.java` (462)
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcCorrectionStagingUnitTest.java` (174)
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BillingCorrectionSubmitServiceUnitTest.java` (232)

**Edited files (2):**
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnCorrectionVersion.java` (line 51 Javadoc now cites `LegacyBillingCorrectionVersion`).
- `scripts/billing-bc-correction-pages-playwright-checks.js` (kept on disk to preserve the live `STEP.adjust` blank-DOB test on `adjustBill.jsp` and keep `scripts/playwright-suite-manifest.test.js` parity without touching `scripts/playwright-suite.json` or `package.json`; removed `STEP.correction`, `STEP.lookup`, `STEP.enter`, and Steps 2–4).

---

### Workstream 3 — Pre-Mailbox MCEDT UI (`DEF-255`, `f56c4312a`)

**Keep-list preserved:** All of `integration/mcedt/mailbox/**` (only `MailboxViewModel.java` edited to adopt `TypeOption` and `DetailItem`), `WEB-INF/jsp/mcedt/mailbox/**` (only `addUpload.jsp:39` repointed to `/WEB-INF/jsp/mcedt/mailbox/head-includes.jsp`), `mcedt/mailbox/css/mcedt.css`, `mcedt/mailbox/img/*`, `js/mcedt/{addUpload,autoDownload,autoUpload,changepass,mailbox,spinner}.js`, all 10 shared root MCEDT Java classes (`ActionUtils`, `DelegateFactory`, `Functions`, `McedtConstants`, `McedtFailures`, `McedtMessageCreator`, `McedtNoticeException`, `McedtResourceIdException`, `ResourceFilterForm`, `ResourcePage`), and `WEB-INF/jsp/mcedt/messages.jsp`.

**Main files deleted (18 files — 1,808 lines):**
- `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/McedtIndexViewModel.java` (168)
- `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/McedtInfoViewModel.java` (129)
- `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/McedtUpdateUploadViewModel.java` (39)
- `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/McedtUpdateViewModel.java` (84)
- `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/McedtUploadsViewModel.java` (78)
- `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/ResourceController.java` (187)
- `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/UpdateController.java` (236)
- `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/UploadController.java` (121)
- `src/main/webapp/WEB-INF/jsp/mcedt/head-includes.jsp` (35)
- `src/main/webapp/WEB-INF/jsp/mcedt/index.jsp` (185)
- `src/main/webapp/WEB-INF/jsp/mcedt/info.jsp` (98)
- `src/main/webapp/WEB-INF/jsp/mcedt/update.jsp` (89)
- `src/main/webapp/WEB-INF/jsp/mcedt/updateUpload.jsp` (75)
- `src/main/webapp/WEB-INF/jsp/mcedt/uploads.jsp` (110)
- `src/main/webapp/js/mcedt/index.js` (52)
- `src/main/webapp/js/mcedt/info.js` (40)
- `src/main/webapp/js/mcedt/update.js` (41)
- `src/main/webapp/js/mcedt/uploads.js` (41)

**Test files deleted (6 files — 1,039 lines):**
- `src/test/java/io/github/carlos_emr/carlos/integration/mcedt/McedtOlderUploadJspIntegrationTest.java` (167)
- `src/test/java/io/github/carlos_emr/carlos/integration/mcedt/McedtPagesIntegrationTest.java` (147)
- `src/test/java/io/github/carlos_emr/carlos/integration/mcedt/McedtResourceSelectionUnitTest.java` (119)
- `src/test/java/io/github/carlos_emr/carlos/integration/mcedt/ResourceControllerUnitTest.java` (182)
- `src/test/java/io/github/carlos_emr/carlos/integration/mcedt/UpdateControllerUnitTest.java` (345)
- `src/test/java/io/github/carlos_emr/carlos/integration/mcedt/UploadControllerUnitTest.java` (79)

**Edited files (13):**
- Main (6): `MailboxViewModel.java` (moved `TypeOption` and `DetailItem` with defensive `Date` copying and `itemsOf(Detail)`), `WEB-INF/jsp/mcedt/mailbox/addUpload.jsp` (line 39 include repointed), `WEB-INF/jsp/admin/admin.jsp` (line 159 link -> `/mcedt/kaimcedt` + `admin.admin.mcedt.mailbox`), `WEB-INF/jsp/administration/leftNav.jspf` (lines 162–167 unconditional `/mcedt/kaimcedt` link), `AdministrationIndexViewModel.java` (dropped `mcedtMailboxEnabled`), `AdministrationIndexViewModelAssembler.java` (dropped `mcedt.mailbox.enabled` read).
- Java tests (6): `McedtViewModelsUnitTest.java` (kept live mailbox VM tests, added `shouldCopyDefensiveDatesAndBuildTypeOptions_forMailboxNestedRecords`), `McedtResourceIdUnitTest.java` (kept 4 live mailbox routes), `McedtBaseHrefUnitTest.java` (kept `mcedt/mailbox/autoDownload.jsp`), `UploadActionBindingSecurityUnitTest.java` (removed root `UploadController.java`), `PageExceptionResolverUnitTest.java` (lines 334, 348 -> `/mcedt/resourceInfo`), `AdministrationNavigationRegressionTest.java` (added `shouldLinkOnlyMcedtMailbox_inAdministrationNavigation`).
- Node tests (1): `scripts/mcedt-service-routes.test.js` (removed `'/mcedt/mcedt'`, kept 11 live mailbox routes).

---

## 3. Required Shared-File Follow-Ups for Primary at Merge Time

None of these files were committed on this branch; apply them together when merging:

1. **`src/test/resources/mvc/page-routes.tsv`** — remove **22 rows** (regenerate with `mvn test -Dtest=PageRouteTableUnitTest,PageDataUnitTest -Dcarlos.updateRouteSnapshot=true`):
   - **Rx (3):** `/rx/editStashCard`, `POST /rx/writeScript` (`RxRetiredEditorController#answerForm`), `/rx/writeScriptPreviewQuantity`. (Keep `GET /rx/writeScript` on `RxWriteScriptController#showPrescribingPage`.)
   - **BC (4):** `/billing/CA/BC/BillingCorrectionSubmit`, `/billing/CA/BC/ViewBillingCorrection`, `/billing/CA/BC/ViewBillingCorrectionReview`, `/billing/CA/BC/ViewBillingCorrectionValid`.
   - **MCEDT (15):** `/mcedt/info`, `/mcedt/mcedt`, `/mcedt/mcedtChangeDisplay`, `/mcedt/mcedtDelete`, `/mcedt/mcedtDownload`, `/mcedt/mcedtSubmit`, `/mcedt/openUpdateUpload`, `/mcedt/update`, `/mcedt/updateAddRequest`, `/mcedt/updateCancel`, `/mcedt/updateSend`, `/mcedt/uploads`, `/mcedt/uploadsCancel`, `/mcedt/uploadsRemoveSelected`, `/mcedt/uploadsSendToMcedt`.
2. **`src/test/resources/mvc/page-data.tsv`** — remove **3 rows** via the same `-Dcarlos.updateRouteSnapshot=true` run:
   - `BcCorrectionController` (line 44)
   - `ResourceController` (line 266)
   - `UpdateController` (line 267)
3. **`src/test/resources/mvc/moved-operations.tsv`** — remove **14 rows**:
   - **Rx (2):** line `723` (`/rx/stash action=edit /rx/editStashCard`), line `730` (`/rx/writeScript parameterValue=previewLegacyQuantity /rx/writeScriptPreviewQuantity`).
   - **MCEDT (12):** lines `531–535` (`/mcedt/mcedt`), `538–540` (`/mcedt/update`), `543–546` (`/mcedt/uploads`).
   - **CRITICAL COUPLING:** When deleting Rx row `730`, also drop `params = "!parameterValue"` on `RxWriteScriptController.java:102` (changing it to `@GetMapping("/rx/writeScript")`), otherwise `MovedOperationsUnitTest#shouldListTheOperation_forEachRefusedParameter` fails on `/rx/writeScript !parameterValue`.
4. **`debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`** — remove rule **`1107`** (lines `1480–1496`, `POST /carlos/rx/writeScript` excluding `special` and `customName`) and update the comment on lines `1497–1498`.
   - **Coupled test:** In the same commit, remove line `162` (`Arguments.of("1107", "/carlos/rx/writeScript", "POST", ...)`) from `src/test/java/io/github/carlos_emr/carlos/app/ClinicalProseWafExclusionRegressionTest.java`.
5. **`scripts/waf-exclusion-routes.test.js`** — remove lines `971–972` (`rx/WriteScript.jsp` entry and comment) and line `1102` (`'rx/writeScript'` from `known` routes when rule `1107` is removed).
6. **`src/main/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilter.java`** — remove line `327` (`"billingcorrection.jsp",` from `DUAL_PURPOSE_JSP_NAMES`). **KEEP line `328` (`"billingcorrectionsubmit.jsp",`)** for Ontario's `WEB-INF/jsp/billing/CA/ON/billingCorrectionSubmit.jsp`.
7. **`src/main/java/io/github/carlos_emr/carlos/utility/FormSubmissionGuard.java`** — remove unused `Scope.BILLING_BC_CORRECTION` and its Javadoc (lines `120–124`).
8. **`docs/testing/release-2026.08-verification.json`** — prune stale entries:
   - `src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp` (line `15355`, citing `scripts/rx-legacy-editor-form.test.js` at lines `15360`, `15376`, `15392`) and line `23896` (`scripts/rx-legacy-editor-form.test.js`).
   - `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/UpdateController.java` (line `21243`, citing `UpdateControllerUnitTest.java` at line `21246`) and `UpdateControllerUnitTest.java` reference at line `22179`.
9. **`docs/testing/release-2026.08-node-cases.json`** — prune stale entries:
   - `scripts/rx-legacy-editor-form.test.js` hash line `651` and `102` test-case rows (lines `10679–10780`; `103` total lines matching `rx-legacy-editor-form.test.js`).
   - `scripts/renal-dosing-refresh.test.js` `legacy WriteScript distinguishes no guidance and unavailable responses` (line `10048`).
   - `scripts/rx-drug-info.test.js` `WriteScript.jsp` rows (lines `10395–10399`).
   - `scripts/rx-limited-use-code-persistence.test.js` `WriteScript.jsp` row (line `10783`).
10. **Checked shared files confirmed CLEAN (0 stale hits):**
    - `src/test/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilterUnitTest.java`
    - `src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java`
    - `scripts/jsp-inline-scripts.test.js`
    - `.github/spotbugs/spotbugs-exclude.xml`
    - `src/test/resources/mvc/classes-that-fetch-beans.txt` and `src/test/resources/policy/unfinished-pages.tsv` (confirmed `0` diff after regeneration).
11. **Harmlessly unused config / metadata / optional follow-ups:**
    - `src/main/resources/carlos.properties:1241` & `debian/assets/o19-manifest/o19map_props.json:300`: `mcedt.mailbox.enabled=true` is now unused (safe to leave or remove in a separate config pass; `scripts/migration/o19/fixtures/properties/oscar_mcmaster.properties:1263` also carries it).
    - `debian/copyright`: lines `531`, `542`, `560`, `567`, `595`, `614` reference deleted Rx files.
    - `NOTICE.md`: line `110` still names `rx-legacy-sig.js`.
    - `scripts/playwright-suite.json`: prose notes at lines `4692` (`billing-bc-correction-pages`), `13642` (`mcedt.mailbox.enabled=true` / `/mcedt/mcedt`), `17751` (`WriteScript.jsp`).
    - `scripts/coverage/floors/`: 7 deleted sources (`LegacySigPreviewService.java.json`, `RxWriteScriptForm.java.json`, `BcCorrectionStaging.java.json`, `BillingCorrectionSubmitService.java.json`, `ResourceController.java.json`, `UpdateController.java.json`, `UploadController.java.json`) plus 2 Javadoc-edited sources (`StagedSigCalculator.java.json`, `BillingOnCorrectionVersion.java.json`) need floor-check handling when coverage floors are updated.
    - Minor review wording follow-ups: `scripts/rx-medication-preservation-playwright-checks.js:214,225-226` (stale "retired editor" / "restored card" step text) and `scripts/mcedt-mailbox-outbox-playwright-checks.js:7,14` (stale comments).
    - Optional BC dead-code follow-ups: 4 root `src/main/java/io/github/carlos_emr/Billing*Bean.java` classes (no remaining callers after `DEF-234`) and `DEF-221` `ViewBillingDigSearch` / `billingDigSearch.jsp` / `billingDigSearch.js`.
    - Pre-existing unrelated finding: `RxDrugInfoLinkJspRegressionTest.shouldOpenDrugInfo_fromRealUrl` failed on the 3 untouched JSPs (`StaticScript2.jsp`, `ViewScript2.jsp`, `ChooseDrug.jsp`) because Wave W6 (`c9486f2e4`) already migrated them from inline `ShowDrugInfo` calls to `<c:url>` + `data-on-click`.

---

## 4. Verification Results

All builds and tests ran sequentially (OpenJDK `25.0.5.1`, Node `v22.23.5`, Python `3.12.3`, max 1 Maven JVM at a time, never Node beside Maven):

- `mvn -B compile`: **PASS** (`7,460` main source files, `release 25`).
- Checkstyle (`target/checkstyle-result.xml`): **0 errors** across all 6 modified main Java files (`0` repo-wide).
- Dual `jspc` (`@jspc` + `@jspc-dispatched-fragments`, then removed `target/classes/jsp` and `target/classes/org/apache/jsp`): **PASS** (`935 + 6` JSPs, `0` errors).
- `scripts/check-jsp-directives.py --classpath-file target/jsp-classpath.txt`: **PASS** (`0` findings).
- `mvn -B test-compile`: **PASS**.
- Surefire wiring & cross-cutting (`PageControllerWiringUnitTest`, `PageExceptionResolverUnitTest`, `UploadActionBindingSecurityUnitTest#shouldKeepUploadActionsConsistent_withPathValidationUtilsPattern`): **48/48 PASS**.
- Surefire Rx + `carlosrx`: **9,049/9,052 PASS** (`0` errors, `0` skips). The 3 failures are strictly pre-existing in `RxDrugInfoLinkJspRegressionTest` on untouched `StaticScript2.jsp`, `ViewScript2.jsp`, and `ChooseDrug.jsp`.
- Surefire BC AdjustBill/BillStatus/WCB + ON BillingCorrection: **1,607/1,607 PASS** (`0` fail/err/skip).
- Surefire MCEDT root + mailbox + Admin: **336/336 PASS** (`0` fail/err/skip).
- Temporary snapshot regeneration (`PageRouteTableUnitTest,PageDataUnitTest -Dcarlos.updateRouteSnapshot=true`, `BeanLookupsUnitTest -Dcarlos.shortenLists=true`, `PageSourcePolicyUnitTest -Dcarlos.pages.writeList=true`): removed strictly the **22 retired routes** (`page-routes.tsv`) and **3 retired controllers** (`page-data.tsv`), `0` diff in `classes-that-fetch-beans.txt` and `unfinished-pages.tsv`; `UploadActionBindingSecurityUnitTest` and `scripts/validate_page_routes.py` passed with the refreshed snapshots; all shared files under `src/test/resources/mvc/` and `src/test/resources/policy/` were immediately reverted via `git checkout --`.
- `scripts/lint/check-encoder-null-safety.sh`: **PASS** (`0` across Classes A–F).
- `/usr/bin/python3 scripts/legal/relicense_gpl3_headers.py --check`: **PASS** (exit `0`).
- `/usr/bin/python3 scripts/cds-spec-crosswalk.py --check`: could not execute (`defusedxml` not installed in container Python 3.12); confirmed `0` `cds*` files were touched in this branch.
- Node syntax checks (`node --check` on the 3 edited Playwright scripts) and affected Node unit tests (`rx-*`, `carlosrx-*`, `renal-*`, `prescription-*`, `xss-issue-3056-encoding`, `bc-adjust-bill-date`, `bc-wcb-correction-answers`, `billing-bc-wcb-links`, `billing-bc-province-guard`, `ontario-billing-correction-regressions`, `playwright-suite-manifest`, `jsp-action-controls`, `jsp-inline-scripts`, `mcedt-service-routes`, `mcedt-local-state`, `enter-key-sends-no-claims`, `admin-panel-request-failure`, `carlos-csrf-form`, `playwright-pin-validation`): initial run `1,218/1,224` (all 6 failures were `MODULE_NOT_FOUND` for `entities`/`playwright`/`acorn` before installing `node_modules`). After `npm ci --ignore-scripts` (`package.json` and `package-lock.json` unchanged), re-running the 3 affected files (`jsp-action-controls.test.js`, `playwright-pin-validation.test.js`, `playwright-suite-manifest.test.js`) passed **`120/120`** (`0` fail/err/skip).
- Independent read-only diff review (`origin/claude/fervent-wozniak-c3t9dk..f56c4312a`): **PASS** (`0` Critical, `0` Important, `2` Minor wording items noted above; zero forbidden/shared files, zero record-pattern deconstruction, zero lingering references, all keep-list items intact, all commits DCO signed-off and disjoint).
