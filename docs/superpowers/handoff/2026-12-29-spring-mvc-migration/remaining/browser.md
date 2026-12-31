<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Browser checks (Playwright): state of 31 December 2026, 21:00 UTC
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
**Nothing has run on the pushed head with Ontario billing and MCEDT joined.** The results below come from the state before
(a3adaed2a34 with the five pages of c5bb0baa7c1, some from earlier ones). So all Ontario billing and MCEDT results have to be repeated.
- Ontario: 118 checks passed there; no failure was traced to the migration. British Columbia: 15 passed.
- Proven and corrected in the checks: chart-context-request-guards, lookup-list-isolation, inbox-file-forward, inbox-pdf-preview,
  rx-fax-pharmacy-phone (the correction came with #7945, not run again), double-submit-eform (passed on #7945 only so far).
- A selection of 42 checks for the pages joined on the evening of 31 December runs on `6c8d4599427`. Of the first 30 for Ontario, 24 passed, among them
  login, registration, messenger, fax administration, e-mail, prescriptions and drug search. The six others:
  - `demographic-edit-update`: between 1150 and 1166 pixels "Close" and "Back" of the Master Record were cut off. The stylesheet is the same as on the release. Repaired.
  - `appointment-lifecycle`, `admin-role-management` and, in British Columbia, `billing-bc-quick-billing`: the check read before the new page was there. The checks wait properly now; not run again yet.
  - `rx-fax-reprint-represcribe`: everything up to the printing passed; the build number on the About page is empty in a build made by hand.
  - `echart-print`: all 13 prints were right, but at the end the browser asked whether to leave the chart. Open: compare with Struts.
  - `waiting-list`: the load of `logoutBroadcast.js` is cut off when the window closes, for the second time. Open: compare with Struts.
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
