<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Browser checks (Playwright): state of 31 December 2026, 22:00 UTC
Commits of this work: `a163a58912f` on cf12827e3ff (#7678) and `446487a3a08` on 03db43009da (#7945).
Only checks, their helpers and Node cases changed.

## How to run a check
1. Build the WAR and run it in Tomcat 11 (JDK 25) with MariaDB 11.8.8. Use the settings that `scripts/deb-docker-validation.sh`
   makes for the packaged server (`stage_fixtures`, `write_suite_env`), time zone America/Toronto, and FAKE demo data.
   Ontario and British Columbia each need a database of their own. DrugRef runs as a second application.
2. Put the packaged nginx with ModSecurity (`debian/assets`) in front, so that the firewall rules are tested as well.
3. Give the server no way out to the internet. Then no check can reach a fax, Teleplan, MCEDT, OLIS or mail service.
4. `node scripts/run-playwright-suite.js --list` shows the checks, and the options at the top of the script select them.
   Server settings such as `multisite` are a `--profile`, one server start each.
On the loaded machine the runner used limits ×4 per check and ×3 per wait. A check took 159 s on average, so a whole suite
needs about 38 hours for Ontario and 24 for British Columbia on one server.

## #7945 (merged into the release on 31 December), server of 7232deae918
Passed, Ontario: rx-fax-pharmacy-phone, report-query-by-example-least-privilege, admin-email-config, email-field-length,
email-compose-send, eform-email-attachment-binding, lab-requisition-links, get-reject-inbox-queue, document-queue-identity,
eform-rtl-attachment-behavior, -pdf, -routes, eform-rtl-signature-stamp, eform-apcache-renderer,
eform-deployed-page-exclusion, double-submit-eform (with 446487a3a08); by hand-made check: "View" at an encrypted e-mail note.
- email-compose-send timed out once waiting for a quiet network after opening Administration, then passed four times. The cause
  is not proven; the machine was short of memory.
Passed, British Columbia: billing-bc-correction-pages, -payment-boundaries, -receive-payment. **The list is complete.**

## #7678 (Spring MVC)
**No complete run exists for any state.** The two lines below come from a3adaed2a34 with the five pages of c5bb0baa7c1, some from earlier ones, so before Ontario billing, MCEDT and all later joins. They have to be repeated.
- Ontario: 118 checks passed there; no failure was traced to the migration. British Columbia: 15 passed.
- Proven and corrected in the checks: chart-context-request-guards, lookup-list-isolation, inbox-file-forward, inbox-pdf-preview,
  rx-fax-pharmacy-phone (the correction came with #7945, not run again), double-submit-eform (passed on #7945 only so far).
- **The evening of 31 December, 42 checks on `6c8d4599427`** (built by hand from the pushed code `e8ea1d6a0a9`, one step earlier): Ontario 27 of 33 passed, British Columbia 6 of 9. Among them login, registration, messenger, fax administration, e-mail, prescriptions and drug search.
  The four Ontario checks `demographic-edit-update`, `appointment-lifecycle`, `echart-print` and `waiting-list` failed **in the same way on the Struts version** (34d7cf4b228), so the migration did not cause it. All but one are repaired and **passed on `33ac321193d`**:
  - `demographic-edit-update`: between 1150 and 1166 pixels "Close" and "Back" of the Master Record were cut off. The stylesheet is repaired.
  - `appointment-lifecycle`, `admin-role-management`, `billing-bc-quick-billing`, `billing-bc-account-report-types`: the check read before the new page was there. It waits now.
  - `waiting-list` (both provinces): the load of `logoutBroadcast.js` is cut off when the small window closes. The check excuses this one script.
  - `echart-print`: all 13 prints were right. The check deleted its draft in the database and left the editor open, so the browser asked whether to leave the chart. It clears the state of the page as well now.
  - `rx-fax-reprint-represcribe`: everything up to the printing passed; the build number on the About page is empty in a build made by hand. Not a fault; repeat it with the packages from GitHub.
**The last version of 31 December** (all finished work joined, with the packaged firewall in front):
- Ontario, 10 of 11 pass: `login`, `echart-note-lifecycle`, `echart-note-signed-edit`, `audit-log-chart-note`, `echart-print`, `eform-print-save`, `eform-render`, `inbox-preview-acknowledge`, `document-viewer-review-actions`, `report-by-template`.
- `echart-lock-lifecycle` fails **in the same way on the Struts version**: after a note is taken over from another window, the chart asks whether to leave the page, and the check does not expect the question. The code asks on purpose (`chartNotes.js`: "force save when exiting chart in case we loaded edited note in other chart"). So the check needs the repair, not the page.
- British Columbia, 4 of 4 pass: `billing-bc-reprocess-bill`, `billing-bc-adjust-bill-code-search`, `billing-bc-invoice-list-bulk-settle`, `billing-bc-wcb-form`.

Failed, cause open:
- `billing-on-7154-claims`: steps A6 and A18, once each, never both. Save was clicked, but no POST reached the server within 60 s,
  with no message on the page. Passed on Struts. Decide first whether the click was lost or the page stopped the form.
- `echart-two-patient-isolation`, `billing-on-reports-inr-eoy`: failed once while the machine was overloaded. Repeat.
- `billing-bc-referral-doctors`: 30 s are not enough for a page of 6.5 MB. Compare with Struts; the page needs paging.
Known before: `authz-write-chart-bill` (finding 200, an expected failure of the suite). British Columbia "Adjust Bill" answered 500 (#7913, a defect of the release). It is repaired. The three checks for it
(billing-bc-correction-pages, -payment-boundaries, -receive-payment) have to run on #7678 as well.

## To run next on #7678, in this order
1. Ontario: `billing-on-hospital-shortcut` (no hospital save has been seen in a browser on the new code yet),
   `mcedt-mailbox-outbox`, `-short-name`, `-plaintext`, then all `billing-on-*`, `gap-billing-*`, `double-submit-billing-on`,
   `boundary-date-billing-claims`, `billing-review-failed-calculation`, `csrf-runtime-form-day-sheet-unbill`.
2. The five open failures above, and the three Adjust Bill checks in British Columbia.
3. Not run yet, Ontario: schedule-workspace, schedule-role-access, login-pin-length, drugref-update, authz-write-role-matrix,
   rx-print-profile, drug-search, rx-fax-record-binding, rx-fax-reprint-represcribe, rx-fax-signature-stamp,
   waf-clinical-text-corpus (and the four rx parts), translated-button-values, xss-poison-billing.
4. With the prescriptions module: `tickler-main-list-lifecycle` from 42437f1ba83 (Enter on a ticked task sends no POST).
5. Profiles, British Columbia: native-pathnet (legacy-lab-display-pathnet, pathnet-status, pathnet-patient-link), a fake Teleplan
   broker (billing-bc-teleplan-send-once). Ontario: multisite (tickler-mrp-routing-multisite, admin-manage-sites,
   billing-on-clinic-nbr), a fax account that cannot send (annotate-document), no-pin, private-consent.
6. The other checks of `scripts/playwright-suite.json`, and each check once on Struts (only billing-on-7154-claims has run there).
Cannot run without a real SRFax account: fax-backbone-loopback, fax-inbox-lifecycle, fax-dedup-no-reimport,
fax-prescription-drugref. `pharmacy-search` exists only in the release; f9da7c7d36e removed it on purpose.

## Traps
- `docs/testing/release-2026.08-node-cases.json`: a163a58912f has the rows of its three files. For #7678 about 75 other hashes are
  out of date and five new test files are missing. Write it anew with `scripts/run-node-release-tests.js` and
  `scripts/ci/generate-node-case-inventory.py --replace` before the merge.
- The Inbox preview says "more results" until it has loaded an empty page. A check has to ask for that page first.
- a163a58912f was tested on the state before the join (Node cases on its own base; `release-plan` and `browser-fixtures` pass).
