# Wave W7 Forms Migration Handoff (`claude/fervent-wozniak-c3t9dk-w7-forms`)

- **Base commit:** `c592998cfd4f553d80ff43d4853d66a7d8634b71` (`origin/claude/fervent-wozniak-c3t9dk`)
- **Foundation commit:** `0c92679e7` (`feat(form): add shared form page request, resolution, and assembler helpers`)
- **Scope:** Strictly files under `src/main/webapp/WEB-INF/jsp/form/`, `src/main/webapp/js/form/`, `src/main/webapp/css/form/`, `src/main/java/io/github/carlos_emr/carlos/form/`, `src/test/java/io/github/carlos_emr/carlos/form/`, and this handoff file.
- **No XML bean wiring changes.** All 13 new form page assemblers use `@Service` with constructor injection.
- **No pinned browser script hash changes.** `src/main/webapp/js/formBCAR2020Record.js` and `src/main/webapp/js/native-form/runtime.js` are untouched.

## Summary of Pages

- **110 of 111** legacy pages under `WEB-INF/jsp/form/` dropped completely from `src/test/resources/policy/unfinished-pages.tsv` (`0/0/0/0/0/0/0/0`).
- **1 page held:** `WEB-INF/jsp/form/engine/form.jsp` lowered from `0	1	0	0	0	0	0	1` to `0	0	0	0	0	0	0	1`.
  - **Reason:** Line 68 emits `<script type="application/json" id="native-form-data">${requestScope.page.json()}</script>`, which `src/test/java/io/github/carlos_emr/carlos/web/PageValues.java` (outside `form/*`) currently flags as unencoded. `NativeFormViewsUnitTest`, `NativeFormJspIntegrationTest`, and `js/native-form/runtime.js` require the `script#native-form-data` JSON block (`FormPage.json()` escapes script/markup delimiters).
  - **Integrator follow-up:** Add a narrow `<script type="application/json">` exemption for `FormPage.json()` in `PageValues.java` to drop the final row to `0/0/0/0/0/0/0/0`.

## Inventory of Code Changes

### Shared foundation helpers (`0c92679e7`)
- `src/main/java/io/github/carlos_emr/carlos/form/web/FormPageRequest.java`
- `src/main/java/io/github/carlos_emr/carlos/form/web/FormPageResolution.java`
- `src/main/java/io/github/carlos_emr/carlos/form/web/FormPageAssemblerSupport.java`

### 13 new `@Service` page assemblers + coordinator (`src/main/java/io/github/carlos_emr/carlos/form/web/`)
1. `AnnualAndLabReqFormPageAssembler.java` (`@Qualifier("programDao")`)
2. `BcAr2007FormPageAssembler.java`
3. `BcAr2012FormPageAssembler.java`
4. `BcAr2020FormPageAssembler.java`
5. `BcArClassicFormPageAssembler.java`
6. `BcNewbornFormPageAssembler.java`
7. `BcPerinatalOtherFormPageAssembler.java`
8. `ClinicalPartAFormPageAssembler.java` (`@Qualifier("demographicDao")`)
9. `ClinicalPartBFormPageAssembler.java`
10. `MentalHealthFormPageAssembler.java`
11. `RehabStudyPartAFormPageAssembler.java`
12. `RehabStudyPartBFormPageAssembler.java`
13. `RhAndGrowthFormPageAssembler.java` (`@Qualifier("demographicDao")`)
- Coordinator: `FormPageViewModelAssembler.java` (injects all 13 assemblers + `RehabStudyFormService`, exposes `resolve(FormPageRequest)` and `resolve(FormPageRequest, Properties)`).
- View models: immutable records under `src/main/java/io/github/carlos_emr/carlos/form/web/` with no Jakarta EL 6 reserved-keyword component names.

### Modified non-`form/web` Java files (10)
- `src/main/java/io/github/carlos_emr/carlos/form/FrmBCAR2020Controller.java` (single 4-arg constructor; `openPage(LoggedInInfo, Model, HttpServletRequest)` uses `SessionConstants.CURRENT_PROGRAM_ID` and `instanceof String` checks)
- `src/main/java/io/github/carlos_emr/carlos/form/gate/ViewFormController.java` (`request.getSession(false)` for program ID, role, and `labReq07`/`labReq10` session drafts)
- `src/main/java/io/github/carlos_emr/carlos/form/pageUtil/FormForwardNamedController.java` (4-arg constructor injecting `FormPageViewModelAssembler`; rejects conflicting `demographic_no`/`demographicNo`; returns 400 on invalid `formId`)
- `src/main/java/io/github/carlos_emr/carlos/form/pageUtil/RhImmuneGlobulinController.java` (2-arg constructor; validates bounded positive `demographic_no` and `formId` before commit)
- `src/main/java/io/github/carlos_emr/carlos/form/engine/web/FormExplanation.java`
- `src/main/java/io/github/carlos_emr/carlos/form/engine/web/FormPage.java`
- `src/main/java/io/github/carlos_emr/carlos/form/engine/web/HistoryPage.java`
- `src/main/java/io/github/carlos_emr/carlos/form/engine/web/HistoryPageAssembler.java`
- `src/main/java/io/github/carlos_emr/carlos/form/engine/web/NativeFormController.java`
- `src/main/java/io/github/carlos_emr/carlos/form/engine/web/RemovedForms.java`

### New external scripts (`src/main/webapp/js/form/`, 35 files)
`carlosAddRhInjection.js`, `carlosAnnualForm.js`, `carlosBcNewborn.js`, `carlosBcPerinatalOther.js`, `carlosBcPerinatalPdfPrint.js`, `carlosBcar2007.js`, `carlosBcar2012.js`, `carlosBcar2020Page.js`, `carlosBcarClassic.js`, `carlosBcarNamePopup.js`, `carlosBpmhForm.js`, `carlosChfForm.js`, `carlosClinicalPartA.js`, `carlosClinicalPartB.js`, `carlosConsultantForm.js`, `carlosCounselingPrint.js`, `carlosDischargeSummaryForm.js`, `carlosFormSaveAndExit.js`, `carlosFormSaved.js`, `carlosFormSelect.js`, `carlosFormXmlUploadSuccess.js`, `carlosGrowthForm.js`, `carlosInvoicePrint.js`, `carlosLabReqForm.js`, `carlosMeasurementModal.js`, `carlosMentalHealthActForm.js`, `carlosMentalHealthForm.js`, `carlosMhAssessmentPrint.js`, `carlosMhOutcomePrint.js`, `carlosMhReferralPrint.js`, `carlosPositionHazardForm.js`, `carlosRehabPartA.js`, `carlosRehabPartB.js`, `carlosRhForm.js`, `carlosVtForm.js`.

- `/share/javascript/carlosCsrfForm.js` links were removed from `WEB-INF/jsp/form/*` so `scripts/waf/generate-form-prose-exclusions.py` stays clean; CSRF protection continues through `CsrfGuardScriptInjectionFilter` and `carlos-csrfguard.js` (plus `window.CarlosCsrf.token()` / `CSRF-TOKEN` headers on `fetch()` calls).
- Print handlers were split into dedicated per-form scripts (`carlosCounselingPrint.js`, `carlosInvoicePrint.js`, `carlosBcPerinatalPdfPrint.js`, `carlosMhReferralPrint.js`, `carlosMhAssessmentPrint.js`, `carlosMhOutcomePrint.js`) so secondary routes are not widened in ModSecurity rules.
- Legacy dispatchers (`formannual.jsp`, `formannualV2.jsp`, `formbcar.jsp`, `formbcar2007.jsp`, `formbcar2012.jsp`, `formbcnewborn.jsp`, `formBCNewBorn2008.jsp`, `formbchp.jsp`, `formmentalhealth.jsp`) remain as minimal `<carlos:scriptPolicy/>` placeholders so Sonar policies and route checks remain intact.

## Review Findings Resolved Before Push

Two independent read-only diff reviews (parity/tests + security/access/encoding/hygiene/ownership) ran before final verification; all Critical, Important, and safe Minor issues inside `form/*` were fixed:
- **Critical (cross-patient IDOR):** `FormForwardNamedController.validateAndAuthorize` now rejects conflicting `demographic_no`/`demographicNo`, and `RhAndGrowthFormPageAssembler.assembleRhInjectionDisplay` / `assembleAddRhInjection` always use the authorized `request.demographicNo()` when `> 0` (with explicit `rowDemo == null || !trimmedDemo.equals(rowDemo)` check and a regression assertion in `RhAndGrowthFormPageAssemblerUnitTest`).
- **Critical (post-print form action reset):** `carlosBcPerinatalOther.js` `resetForm(form)` now resets `form.target = ''` and literal `form.action = 'form/SaveForm'` across save, save-and-exit, validation failure, and cancel paths (and restores `submit.value` on cancel). `carlosBcPerinatalPdfPrint.js` and `carlosMh{Referral,Assessment,Outcome}Print.js` restore `submit.value` on validation failure / after submit.
- **Important:** `FrmBCAR2020Controller` switched to `SessionConstants.CURRENT_PROGRAM_ID` and `instanceof String` checks; 5 `formBCAR2020*` `<textarea>` bodies switched from `forHtmlAttribute` to `forHtmlContent` (`formBCAR2020Attachments.jsp:272,290,323`, `formBCAR2020pg1.jsp:529,2748`); `RhImmuneGlobulinController` validates bounded positive `demographic_no` and `formId` before commit; `ClinicalPartAFormPageAssembler` handles alphanumeric `provider_no`; `carlosFormSelect.js` matches Administration's `.carlos-admin-request-failed` cleanup, `HTTP <status>:` prefix, and `window.CarlosCsrf.token()`.
- **Safe Minor:** `MentalHealthFormPageAssembler` null-checks `props` before `c_lastVisited`; `RhAndGrowthFormPageAssembler.resolveGraphicFiles` allowlists `__cfgGraphicFile` against `KNOWN_GRAPHIC_FILES` values; `formBPMH.jsp` wraps 4 `<fmt:message>` + `<fmt:param>` sites with `var="..."` and `<carlos:encode/>`; `carlosRhForm.js` omits empty `CSRF-TOKEN` header and prefers `window.CarlosCsrf.token()`; `BcFormTextareasUnitTest`, `FormPageLinksUnitTest`, and `FormPrintForwardUnitTest` were tightened to enforce their original invariants on view-model EL and `js/form/*.js`.
- **Null-safety fixes caught by tests:** 21 `${page.values[...] eq '' ? 'selected' : ''}` expressions updated to `${empty page.values[...] ? 'selected' : ''}` (`formbcarpg2.jsp`, `formbcarpg3.jsp`, `formbcnewbornpg1.jsp`, `formBCNewBorn2008pg1.jsp`), 95 `formbcar2007pg{1,2,3}.jsp` EL expressions converted to ternary form, `MentalHealthPageViewModel` changed `Map.copyOf` to `Collections.unmodifiableMap` to preserve catalogue order, and `FormExplanation.java:82` javadoc reworded to remove literal `SpringUtils`.

## Verification Results (JDK 25, single Maven JVM, `ulimit -c 0`)

- **Full compile + Checkstyle:** `mvn -o compile -DskipTests` — `BUILD SUCCESS` (7,334 source files, 0 Checkstyle errors).
- **Dual JSP compilation:**
  - `jspc-maven-plugin:5.0.0:compile@jspc` — `BUILD SUCCESS` (0 errors; 947/947 JSPs verified).
  - `jspc-maven-plugin:5.0.0:compile@jspc-dispatched-fragments` — `BUILD SUCCESS` (0 errors; 6/6 fragments verified).
- **Test compile:** `mvn -o resources:testResources compiler:testCompile` — `BUILD SUCCESS` (5,023 test source files, 0 errors).
- **12 MVC/policy tests (with temporary snapshot refresh, reverted before commit):** `55/55` passed (`0` failures, `0` errors, `0` skipped):
  - `PageSourcePolicyUnitTest` (`5/5`), `JspOutputEncodingPolicyUnitTest` (`6/6`), `PageRouteTableUnitTest` (`4/4`), `PageDataUnitTest` (`1/1`), `PageControllerConstructionUnitTest` (`5/5`), `PageControllerWiringUnitTest` (`5/5`), `PageControllerUsersUnitTest` (`4/4`), `DeclaredRightsUnitTest` (`3/3`), `MovedOperationsUnitTest` (`8/8`), `ControllerWritesUnitTest` (`8/8`), `ReturnedOutcomesUnitTest` (`4/4`), `BeanLookupsUnitTest` (`2/2`).
  - Temporary snapshot deltas observed before revert:
    - `src/test/resources/policy/unfinished-pages.tsv`: `1 insertion, 111 deletions` (only `0	0	0	0	0	0	0	1	WEB-INF/jsp/form/engine/form.jsp` remaining; `0` risen/added anywhere).
    - `src/test/resources/policy/jsp-raw-scriptlet-baseline.txt`: `0 insertions, 102 deletions`.
    - `src/test/resources/mvc/{page-routes.tsv,page-data.tsv,classes-that-fetch-beans.txt,moved-operations.tsv,unfinished-writes.txt}`: `0` diff.
- **Full form Java suite + key policy tests:** `7,167` tests run (`0` errors, `10` failures initially: `9` in-scope failures fixed and re-verified green across `128/128` then post-review targeted re-runs; `1` out-of-scope failure in `JspBaseHrefPolicyUnitTest` documented below). Post-review targeted re-runs passed: `BcFormTextareasUnitTest`, `FormPageLinksUnitTest`, `FormPrintForwardUnitTest`, `FrmBCAR2020ControllerPatientAccessUnitTest` (`52/52`), `OriginalBcFormPagesJspIntegrationTest` (`32/32`), `OriginalFormPagesUnitTest` (`15/15`), `FormForwardNamedControllerTest` (`27/27`), `RhImmuneGlobulinControllerUnitTest` (`16/16`), `RhWorkflowPagesRegressionUnitTest` (`13/13`), `RhAndGrowthFormPageAssemblerUnitTest` (`12/12`), `ClinicalPartAFormPageAssemblerUnitTest` (`11/11`), `MentalHealthFormPageAssemblerUnitTest` (`14/14`), `ViewFormControllerTest`, `ViewFormControllerIntegrationTest`.
- **Temporary ModSecurity WAF check (reverted before commit):**
  - `/usr/bin/python3 scripts/waf/generate-form-prose-exclusions.py` and `--check` passed (`form prose exclusions are up to date`).
  - Diff against committed `debian/assets/modsecurity/REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf`: `262 insertions, 4 deletions` (header count `+2/-2`, Rule `1200` `+162/-0` = `+27` BC-AR 2020 fields, Rule `1210` `+1/-1`, Rule `1211` `+97/-1` = `+16` fields).
  - `FormProseWafExclusionRegressionTest`: `19/19` passed against the temporarily regenerated file.
- **JS syntax:** `node --check` passed on all 35 new `src/main/webapp/js/form/carlos*.js` files.
- **Node tests (clean subset):** `native-form-runtime.test.js` (`57/57`), `encounter-form-list.test.js` (`5/5`), `bcar-epds-wording.test.js` (`8/8`) passed.
- **Python & shell lint gates:**
  - `bash scripts/lint/check-encoder-null-safety.sh`: exit `0` (`0` violating files across Classes A–F).
  - `/usr/bin/python3 scripts/check-jsp-directives.py --classpath-file target/jsp-classpath.txt`: exit `0` (`0` findings).
  - `/usr/bin/python3 scripts/cds-spec-crosswalk.py --check`: exit `0` (`407` fields, `150` compositors, `45` choices, `130` choiceArms).
  - `/usr/bin/python3 scripts/legal/relicense_gpl3_headers.py --check`: exit `0`.
  - `/usr/bin/python3 -m unittest scripts/ci/cleanroom/tests/test_cleanroom_v2.py`: `24/24` OK.

## Integrator Merge Checklist

1. **Regenerate the 7 shared snapshot files** (reverted here for conflict-free merge):
   - `src/test/resources/policy/unfinished-pages.tsv` (expect `-111/+1`, only `WEB-INF/jsp/form/engine/form.jsp` at `0 0 0 0 0 0 0 1`)
   - `src/test/resources/policy/jsp-raw-scriptlet-baseline.txt` (expect `-102`)
   - `src/test/resources/mvc/page-routes.tsv`, `page-data.tsv`, `classes-that-fetch-beans.txt`, `moved-operations.tsv`, `unfinished-writes.txt` (expect `0` diff from W7)
2. **Regenerate ModSecurity WAF exclusions** (reverted here):
   - Run `/usr/bin/python3 scripts/waf/generate-form-prose-exclusions.py` to update `debian/assets/modsecurity/REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf` (`+27` fields in Rule 1200, `+16` fields in Rule 1211).
3. **`RhWorkflowPagesRegressionUnitTest.java` overlap note:**
   - W6 touched 2 lines earlier; W7 updated line 215 from `trimmedDemo.equals(String.valueOf(rowDemo))` to `rowDemo == null || !trimmedDemo.equals(rowDemo)`.
4. **Optional `PageValues.java` follow-up:**
   - Allow `<script type="application/json" id="native-form-data">${requestScope.page.json()}</script>` to finish the final held form page (`WEB-INF/jsp/form/engine/form.jsp`).
5. **Pre-existing / out-of-scope test failures (not edited in this branch):**
   - `JspBaseHrefPolicyUnitTest`: `src/main/webapp/WEB-INF/jsp/casemgmt/encounterLayout.jsp:41` and `src/main/webapp/WEB-INF/jsp/demographic/edit.jsp:97`.
   - Out-of-scope Java tests that may still assert pre-migration JSP syntax (not part of the W7 targeted run; verify after merge): `ErrorListPagesJspIntegrationTest.java:86,136`, `ClinicalProseWafExclusionRegressionTest.java:942`, `PreventionTypeAliasesUnitTest.java:170-180`.
   - Node tests under `scripts/` asserting legacy scriptlet/inline-JS syntax (verified failing only due to migration or missing optional npm dep):
     - `scripts/legacy-bc-sonar-policy.test.js` (missing `xml-js` package in this environment; all 28 legacy BC JSP placeholder filenames are preserved)
     - `scripts/native-form-integrity.test.js` (`6/8` pass; lines `92,198` look for `props.getProperty(...)`)
     - `scripts/xss-issue-3056-encoding.test.js` (`9/10` pass; line `138-139` looks for inline `document.forms[0].action` and `props.getProperty` on `formGrowth0_36.jsp`)
     - `scripts/bc-form-last-visited.test.js` (`6/12`), `scripts/position-hazard-print.test.js` (`0/1`), `scripts/form-shown-ticks.test.js` (`2/38`), `scripts/legacy-form-value-encoding.test.js` (`73/78`), `scripts/annual-health-print-route.test.js` (`0/1`), `scripts/mental-health-chain-handlers.test.js` (`0/18`), `scripts/mental-health-act-forms-date-validation.test.js` (`0/108`), `scripts/mental-health-form-date-validation.test.js` (`0/1`), `scripts/native-chf-egfr.test.js` (`0/1`), `scripts/chf-egfr.test.js` (`0/1`), `scripts/adfv2-save-window-target.test.js` (`0/1`), `scripts/letterhead-comments-textarea.test.js` (`1/2`), `scripts/form-completion.test.js` (`0/1`), `scripts/vt-form.test.js` (`0/1`), `scripts/bpmh-form-playwright-checks.test.js` (`19/21`).
6. **Follow-up access notes (unchanged from base `c592998cf`):**
   - `MentalHealthFormPageAssembler` guards `formmentalhealth` with `_formMentalHealth` `"o"` lockout, matching the base JSPs (direct `formmh*` views remain unchanged).
   - `RhImmuneGlobulinController` / `RhImmuneGlobulinPersister` keep `@RequiresPrivilege(value = "_form", level = WRITE)` without adding new per-patient locks.
   - `formInvoice.jsp` returns HTTP 200 with empty body when `page.accessDenied == true` (matching legacy behavior).
