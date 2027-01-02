<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Micro-JS collapse handoff (`claude/fervent-wozniak-c3t9dk-micro-js`)

Branched directly from `origin/claude/fervent-wozniak-c3t9dk` (`b917befaeceeffb5a67e00aa0ac8f5687eb930e8`). All commits are signed off (`git commit -s`), zero forbidden/shared snapshot paths were touched (other than line 31 SRI hashes for `carlosPage.js` in the 5 `rx/`/`carlosrx/` static `.html` files), and `src/test/resources/policy/` is unchanged.

## Phase 1 — Built-in declarative helpers

- `src/main/webapp/js/carlosPage.js`:
  - Click actions added: `confirm-click` (`data-confirm`), `navigate` (`data-href` or `data-url`; strictly same-origin `http:`/`https:` via `new URL(target, window.location.origin)`), `close-and-refresh` (`data-opener-action="reload"` calls `from.location.reload()`, else calls `from.refresh()` if function; then `window.close()`).
  - Submit & change actions added: `confirm-submit` (`data-confirm`), `submit-form` (submits `control.form`; optional `data-require-value="true"`).
  - Starters added: `auto-close` (optional non-negative integer `data-delay-ms` via `^\d+$` and `Number.parseInt(delay, 10)`), `auto-print`, `auto-back`, `auto-close-and-refresh`, `window-focus`.
  - Existing actions/starters (`close-window`, `print-page`, `go-back`, `open-window`, `focus`, `focus-and-select`) and frozen exports are unchanged.
- `src/main/webapp/js/dataTable.js`: guarded `window.jQuery` / `window.jQuery.fn.DataTable` availability and added optional `data-language-url` support alongside DataTables' native `data-*` attributes.
- `src/main/webapp/js/datePicker.js` (`AGPL-3.0-or-later`, new): `data-start="date-picker"` initializing Flatpickr with `data-date-format` (default `'Y-m-d'`) and `data-allow-input` (default `true`; `"false"` disables), guarding `typeof window.flatpickr === 'function'`.
- Static `.html` SHA-384 SRI updates (`sha384-+NpCrBMBL6UwSGksZ+Hi3e9LzNAa+ZgDc8UE8cFZ8u0PrQD/p0GFF2m281uJz33W`, matching `carlosPage.js` byte-for-byte; `../js/rx/closeWindow.js` untouched):
  - `src/main/webapp/rx/{error,close,index}.html` (line 31)
  - `src/main/webapp/carlosrx/{error,close}.html` (line 31)
  - `src/main/webapp/encounter/immunization/{close,error}.html` (line 33; migrated from `carlosImmunizationPopupClose.js`)
- Documentation: updated `## Events` and `### Tables` in `docs/architecture/pages.md` (`## Example` untouched).

## Phase 2 — Deleted boilerplate micro-JS files (30 files, 1,035 lines removed)

Overall Phase 2 diff: `72 files changed, 92 insertions(+), 1142 deletions(-)` (38 JSPs + 2 static HTMLs + 2 module tests updated; zero leftover exact-path references across `src/main/`, `src/test/`, and `scripts/`).

### `admin/` (3 files, 107 lines)
- `src/main/webapp/js/admin/clinicMessages.js` (34 lines) -> `confirm-submit` (`admin/messages/clinicMessageList.jsp`)
- `src/main/webapp/js/admin/groupPreferences.js` (40 lines) -> `submit-form` (`admin/groupPreferences.jsp`)
- `src/main/webapp/js/admin/gstreport.js` (33 lines) -> `js/datePicker.js` `date-picker` (`admin/gstreport.jsp`)

### `appointment/` (1 file, 34 lines)
- `src/main/webapp/js/appointment/appointmentTypeList.js` (34 lines) -> `confirm-submit` (`appointment/appointmentTypeList.jsp`)

### `casemgmt/` (3 files, 44 lines)
- `src/main/webapp/js/casemgmt/closeWithError.js` (7 lines) -> removed empty stub (`casemgmt/closeWithError.jsp`)
- `src/main/webapp/js/casemgmt/groupNoteSelect.js` (21 lines) -> `close-window` + `confirm-submit` (`casemgmt/groupNoteSelect.jsp`)
- `src/main/webapp/js/casemgmt/windowActions.js` (16 lines) -> `close-window` + `print-page` (`casemgmt/{historyview,domain-error,client_history_printPreview}.jsp`)

### `demographic/` (5 files, 184 lines)
- `src/main/webapp/js/demographic/add-alternate-contact.js` (34 lines) -> `confirm-click` (`demographic/AddAlternateContact.jsp`)
- `src/main/webapp/js/demographic/demographic-audit.js` (45 lines) -> `js/dataTable.js` `data-table` + `data-language-url` + `data-length-menu` with `carlos:forJsonAttribute` (`demographic/demographicAudit.jsp`)
- `src/main/webapp/js/demographic/demographicprintdemographic.js` (37 lines) -> `print-page` + `go-back` (`demographic/demographicprintdemographic.jsp`)
- `src/main/webapp/js/demographic/enrollment-history.js` (34 lines) -> `js/dataTable.js` `data-table` (`demographic/EnrollmentHistory.jsp`)
- `src/main/webapp/js/demographic/update-conflict.js` (34 lines) -> `confirm-submit` (`demographic/demographicUpdateConflict.jsp`)

### `email/` (1 file, 27 lines)
- `src/main/webapp/js/email/emailCancelled.js` (27 lines) -> `auto-close` (`email/emailCancelled.jsp`)

### `encounter/` (6 files, 267 lines)
- `src/main/webapp/js/encounter/carlosEchartHistoryPrint.js` (37 lines) -> removed no-op starter (`encounter/echarthistoryprint.jsp`)
- `src/main/webapp/js/encounter/carlosEncounterError.js` (37 lines) -> removed no-op starter (`encounter/error.jsp`)
- `src/main/webapp/js/encounter/carlosEncounterPrint.js` (37 lines) -> `window-focus` (`encounter/encounterPrint.jsp`)
- `src/main/webapp/js/encounter/carlosFormList.js` (53 lines) -> `window-focus` + `open-window` `960x700` without `rel="noopener"` (`encounter/formlist.jsp`)
- `src/main/webapp/js/encounter/carlosGuidelineDetail.js` (51 lines) -> `navigate` (`encounter/decisionSupport/guidelineDetail.jsp`)
- `src/main/webapp/js/encounter/carlosImmunizationPopupClose.js` (52 lines) -> SRI-pinned `carlosPage.js` `auto-close` + `close-window` (`encounter/immunization/{close,error}.html`)

### `episode/` (1 file, 32 lines)
- `src/main/webapp/js/episode/episodeList.js` (32 lines) -> `js/dataTable.js` `data-table` (`episode/episodeList.jsp`)

### `messenger/` (1 file, 38 lines)
- `src/main/webapp/js/messenger/displayDemographicMessages.js` (38 lines) -> `window-focus` + native `type="submit"` (`messenger/DisplayDemographicMessages.jsp`)

### `prevention/` (1 file, 39 lines)
- `src/main/webapp/js/prevention/review.js` (39 lines) -> `navigate` (`prevention/review.jsp`)

### `programs/` (1 file, 35 lines)
- `src/main/webapp/js/programs/programWaitlist.js` (35 lines) -> `confirm-submit` (`programs/programWaitlist.jsp`)

### `provider/` (2 files, 74 lines)
- `src/main/webapp/js/provider/providerEncounterPrint.js` (37 lines) -> `window-focus` (`provider/providerencounterprint.jsp`)
- `src/main/webapp/js/provider/providerUpdatePassword.js` (37 lines) -> `auto-close` (`provider/providerupdatepassword.jsp`)

### `report/` (3 files, 74 lines)
- `src/main/webapp/js/report/reportPopup.js` (11 lines) -> `window-focus` (`report/{reportFormCaption,reportFormOrder,reportResult,reportFilter,reportecharthistory,reportFormDemoConfig,reportFormRecord,reportFormConfig}.jsp`)
- `src/main/webapp/js/report/reportTemplateView.js` (27 lines) -> `navigate` (`oscarReport/reportByTemplate/viewTemplate.jsp`)
- `src/main/webapp/js/report/reportonbilledvisitprovider.js` (36 lines) -> `window-focus` (`report/reportonbilledvisitprovider.jsp`)

### `schedule/` (1 file, 46 lines)
- `src/main/webapp/js/schedule/scheduledatefinal.js` (46 lines) -> `window-focus` + `navigate` (`schedule/scheduledatefinal.jsp`)

### `waitinglist/` (1 file, 34 lines)
- `src/main/webapp/js/waitinglist/removeFromWaitingListResult.js` (34 lines) -> `auto-close-and-refresh` with `data-opener-action="reload"` (`waitinglist/removeFromWaitingListResult.jsp`)

## Tests added / updated

- `scripts/carlos-page.test.js`: appended unit tests for `confirm-click`, `confirm-submit`, `navigate` (positive + negative `javascript:`, `data:`, `//`, cross-origin, malformed, and empty tests), `submit-form`, `close-and-refresh`, `auto-close-and-refresh`, `auto-close`, `auto-print`, `auto-back`, `window-focus`, `dataTable.js` (`data-language-url` + missing jQuery/DataTable guards), and `datePicker.js` (default, custom, and missing Flatpickr guard).
- `scripts/email-unconfirmed-copy.test.js`: updated cancelled-email test to execute `carlosPage.js` `auto-close` (9/9 pass).
- `src/test/java/io/github/carlos_emr/carlos/eform/util/DhirReviewJspBrowserIntegrationTest.java`: removed deleted `js/prevention/review.js` from copied static fixture list.

## Deferred candidates for follow-up post-merge

### Out-of-scope directories (`<= 45` code-line JS files, 89 total)
- `billing/`: 54 files
- `rx/`: 13 files
- `mcedt/`: 9 files
- `mds/`: 5 files
- `inboxhub/`: 3 files
- Root (`form*` / `billing*` / `export-forms.js`): 3 files
- `carlosrx/`: 1 file
- `form/`: 1 file

### Owned-directory candidates deferred due to shared tests, custom behavior, or missing built-in
- `src/main/webapp/js/eform/gplClose.js`: sole caller `src/main/webapp/gpl.htm` uses a pinned SRI hash; replacing it with `carlosPage.js` would couple `gpl.htm` to `carlosPage.js` hash updates and touches compliance/cleanroom-referenced `gpl.htm`.
- `src/main/webapp/js/lab/pathNetSearchReports.js`: pinned by shared cross-module test `scripts/typed-text-request-encoding.test.js` (`lab.pathNetSearch.openReport` / `data-report-url`).
- `src/main/webapp/js/appointment/refreshScheduleAndClose.js`: pinned by `FormSubmissionGuardWiringRegressionTest` and `AppointmentRepeatAndGroupJspIntegrationTest`; callers also carry `data-start` ordering constraints (plus `appointmentGroupResult.jsp` is a fragment without `carlosPage.js`).
- `src/main/webapp/js/report/ageSexReport.js` and `src/main/webapp/js/report/dxRegistryReport.js`: cross-bucket `oscarReport/` callers with custom behavior (`data-calendar-url` / `window.ctx` + DataTable `{responsive: true}`).
- `src/main/webapp/js/integration/ereferral-ui.js`: UMD module read directly by `OtnEconsultAndOceanCleanRoomUnitTest` and `SmartAdminPageJspIntegrationTest`.
- Potential tiny built-ins if desired later: `reload-page` on click (`email/emailComposeError.js`, `fax/eformFaxError.js`) and `opener.focus()` after reload (`documentManager/closeWindow.js`).

## Independent review notes (Minor, non-blocking)
- `navigate` (resolved in follow-up hardening commit): trims whitespace-only `target` and explicitly rejects all protocol-relative (`//...`) targets before `new URL(...)`; negative tests added.
- `auto-close`: clamp or reject `data-delay-ms` values above `2147483647` (32-bit `setTimeout` max).
- `DisplayDemographicMessages.jsp`: switching `Unlink Messages` to `type="submit"` enables implicit Enter-key submission on checkboxes in that form.
- `submit-form`: `control.form.submit()` bypasses `submit` listeners (matches original `groupPreferences.js` behavior).
- `demographicAudit.jsp`: `pageContext.request.contextPath` in `data-language-url` matches sibling `EnrollmentHistory.jsp` and `episodeList.jsp` (unwrapped).

## Verification results

- `mvn -B compile test-compile` (via Maven Central mirror): `BUILD SUCCESS` (JDK `25.0.5.1`).
- Dual `jspc` (`@jspc` + `@jspc-dispatched-fragments`) + `rm -rf target/classes/jsp target/classes/org/apache/jsp`: `BUILD SUCCESS`.
- `python3 scripts/check-jsp-directives.py --classpath-file target/jsp-classpath.txt`: `JSP directive audit: 0 findings` (exit 0).
- Affected + policy Java tests (58 classes): `1,918` run, `1` pre-existing failure unrelated to this branch (`ReportTemplateLibraryControllerUnitTest.shouldPassTheUploadedDocument_whenAddingAndEditingTemplates:327`, last touched in `c9486f2e4` before branch base), `0` errors, `1` skipped (`DhirReviewJspBrowserIntegrationTest`: browser driver not configured). `PagePartsUnitTest`, `PageSourcePolicyUnitTest` (all 5 checks, `git diff src/test/resources/policy/` empty), and `JspOutputEncodingPolicyUnitTest` passed.
- `node --check` on `carlosPage.js`, `dataTable.js`, `datePicker.js`: OK.
- Targeted Node tests (`carlos-page`, `enter-key-forms`, `jsp-action-controls`, `finish-page`, `popup-link`, `jsp-inline-scripts`, `email-unconfirmed-copy`): `113/113` pass (0 fail/skip).
- Full `node scripts/run-node-release-tests.js`: `11,707` passed, `20` failed (`19` due to `pdftotext` / `poppler-utils` absent in this environment, `1` timing race in `scripts/carlos-page.test.js` `auto-close-and-refresh` fixed with deterministic window sentinel), `7` skipped (Poppler / `carlos-ctl` / Debian CSP environment guards).
- SRI check on all 7 static `.html` files loading `carlosPage.js`: exact SHA-384 match (`7/7`).
- Asset reference audit on modified JSP/HTML files: `89/89` valid, `0` broken.
- Deleted `.js` reference audit across `src/main/`, `src/test/`, `scripts/`: `0` leftover references (`30/30`).
- `scripts/lint/check-encoder-null-safety.sh`: `PASS` (0 violating files, exit 0).
- `python3 scripts/legal/relicense_gpl3_headers.py --check`: exit 0.
- Independent read-only diff review: 0 Critical, 0 Important, 5 remaining Minor notes recorded above (`navigate` hardening applied and tested).
