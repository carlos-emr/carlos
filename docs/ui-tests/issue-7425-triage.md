# #7425 triage on `main` f335a459 (2026-12-20)

## Status: the remaining failures are fixed on `claude/issue-7425-remaining-failures` (2026-12-21)

These checks pass on debs built from that branch (`dpkg-buildpackage` in Ubuntu 26.04) and installed with `scripts/deb-docker-validation.sh up`:

| Check | Fix |
|---|---|
| el-jstl-pages | `addEditProfessionalContact.jsp` compares `phoneContactType eq '3'`, so a non-numeric type no longer throws. The check also reads the keyword from `data-keyword`; #7212 moved it there from an inline script string. |
| session-state-two-window-isolation | `MsgDisplayDemographicMessagesController` answers 404 for a missing or malformed `demographic_no` and logs it at WARN. |
| classic-note-editor-billing-link | The classic editor's "add billing" row is gated on `_billing` read. The 18 other `caisirole:SecurityAccess` blocks are #7448. |
| billing-on-reports-inr-eoy | `BillingMohReportHtmlComposer` transforms ES/OU reports on the server, with the DOCTYPE refused and secure processing on. A file saved with a byte order mark is still read. The browser script is gone. The check's INR-edit step now excuses its self-closing popup's abandoned `logoutBroadcast.js` load. |
| boundary-messaging-text | When a message is sent, the compose page escapes each entity-shaped `&` outside code (`messengerMarkdown.js`), so the viewer shows `&amp;` as typed. The viewer itself transforms nothing, so an eForm's HTML-encoded message body is still shown decoded; the check now pins that case too. |
| billing-on-7154-claims (A14) | The single-click assertion moved to `billing-on-single-click`, which runs under the new `on-billing-single-click` property profile. |

How it was run:
- One run passed all 14 checks with no residue: the six above plus `messenger`, `messenger-demographic-link`, `messenger-attachments`, `messenger-reply-conversation`, `messenger-reply-all-forward`, `contact-external-professional`, `contact-editor` and `echart-note-editor`.
- `--profile on-billing-single-click` passed, and it restored `carlos.properties` afterwards.
- The server-log audit passed. The `addEditProfessionalContact.jsp` ELException and the `MsgDisplayDemographicMessagesController` ERROR no longer appear.

Not fixed here: `billing-on-7154-claims` A11 failed in 2 of 3 runs on the unchanged f335a459 install. The error was a generic browser error, not an assertion. It passed in every run on the branch build.

## How this was validated
- `main` is still at **f335a459**, the commit the issue tested.
- I installed the CI-built packages for that commit into a fresh `scripts/deb-docker-validation.sh up` container (Ubuntu 26.04, ON, demo data). The packages came from the `pr-debs` artifact of the "Debian build and installed smoke" run, id 50535006318: `carlos-emr 2026.09.0~snapshot33` and `carlos-ctl 1.5.2`.
- I ran the 65 checks with `suite --only …` (strict release, residue audit), then ran the server-log audit.
- The issue's run went straight on from a full suite pass. Mine started from a fresh install.

**Result: 64 of 65 still fail. Only `waiting-list` passed.** The residue audit was clean.

The server-log audit found three unexplained signatures:
- `addEditProfessionalContact.jsp` ELException
- `MsgDisplayDemographicMessagesController:163`
- `BillingOnReviewDiagPersister:121`. This one is the intended "addToPatientDx refused" log from `billing-on-7154-setup` step F4, so it needs a baseline entry, not a fix.

Where my run differs from the issue:
- `cml-version-chain` and `echart-issues-filter-heading` **fail when run alone**. The issue said they pass alone.
  - `cml-version-chain` is a race: a popup aborts its own logoutBroadcast.js load before closing.
  - For `echart-issues-filter-heading`, the issue's solo run probably went without the manifest's `ECHART_ISSUES_PIN=heading`. This is an inference, not checked.
- `billing-on-7154-claims`: A11 passed and only A14 failed.
- `waf-clinical-text-corpus` failed 4 rows. The extra one is a 409 on the Ontario bill correction.
- History correction: `el-jstl-pages` was introduced by **07fca47e14a (#7174)**, not 6ad0f0b0. The shallow clone made 6ad0f0b0 look like the file's origin.

## Application defects (5)

| Check | Cause | Introduced | Fix |
|---|---|---|---|
| el-jstl-pages | `addEditProfessionalContact.jsp:225` evaluates `phoneContactType eq 3`, and `phoneContactType` is the raw request parameter (line 118). A non-numeric value makes EL throw `ELException` and the page answers HTTP 500. | 07fca47e14a #7174 (2026-12-12) | Compare `eq '3'`, or validate the type on the server and answer a 4xx |
| session-state-two-window-isolation | A request without `demographic_no` hits `return "error"` (`MsgDisplayDemographicMessagesController.java:162-164`). The struts `error` result goes to `errorpage.jsp`, which answers HTTP 500. Before #7271, `canReadChart` returned 404 for this request. | 19ba7a2f01c #7271 (2026-12-14) | `sendError(404); return NONE;` |
| classic-note-editor-billing-link | The "add billing" button (`CaseManagementEntry.jsp:541-553`) sits inside `caisirole:SecurityAccess`. With programs forced off, `getAccessRight` returns `List.of()` (`CaseManagementManagerImpl.java:1021`), so **nobody sees the button**. | 18acd0d6528 #7199 (2026-12-12) | Gate the button on a normal `_billing` privilege, or retire the button and its check |
| billing-on-reports-inr-eoy | `js/billing-moh-report.js:19` builds the ES/OU MOH report with `new XSLTProcessor()`. In the packaged Chromium 161.0.8214.0, `typeof XSLTProcessor === 'undefined'` (I checked this in the container), so the page always shows the error. It probably breaks current Chrome and Edge too; that is an inference. | Surfaced when the Chromium pin moved 154 to 161 (df757244fc4 #7194). The code is older (4d5e97c55ec #4221). | Transform on the server with JAXP (secure processing, no DTD) and send HTML |
| boundary-messaging-text | Typed `&amp;` displays as `&`. `ViewMessage.jsp:724-729` passes the stored markdown to the Toast UI viewer, which decodes the entity. Known as finding 359. **The manifest has no `expectedFailure` pin**, so strict mode counts it as a plain failure. | 2d9fdddfdb #354 | Escape entity-like `&` as `\&` when saving or before display; pin it meanwhile |

Minor issues found along the way, not causes of these failures:
- `calendar/oscarCalendarPopup` answers 500 when `year`, `month` or `type` is missing.
- `demographicaddarecord.jsp:55` includes `record-actions.js` a second time (#7271).
- On a page whose session ends before the load, `logoutBroadcast.js` is redirected to `/logoutPage`, which triggers an SRI digest error and a MIME error. This is console noise only.
- `DisplayHistory.jsp:289` borrows the Female Annual key `btnPrintPage`.
- On the audit purge page, the flatpickr calendar covers the Purge button.

Open policy question, not a cause of these failures: the prevention save action still stores a
`YYYY` or `YYYY-MM` `prevDate` posted directly (`PreventionData.setPreventionDate`), and
`echart-prevention-row-links` asserts that it keeps `YYYY-MM`. Only the browser's date box enforces
the full-date rule.

## Harness, fixture or environment (1)
- **billing-on-7154-claims (A14):** the check requires `onBillingSingleClick=yes` in `carlos.properties`. Nothing sets it: not `stage_fixtures`, not the package default, not a profile. The manifest says "the installation enables" it. Introduced by e4ffd7c628b #7175. Fix: set it in `stage_fixtures`, or make the check follow whichever setting is configured.

## Stale checks (58): the app changed on purpose and the check did not follow

| Check(s) | App change | Commit | Check fix |
|---|---|---|---|
| password-spaces, csrf-runtime-forms, billing-on-admin-config, messenger-attachments, messenger-pdf-attachments-server-render, legacy-lab-display, cml-version-chain | `LogoutBroadcastFilter` now injects an external `<script src=logoutBroadcast.js integrity=…>` instead of an inline script. A popup that closes itself abandons that load, and nginx logs 499. I instrumented the harness and confirmed `navigatedAway()` is true at assert time, with no CSP, SRI or HTTP failure involved. The checks excuse only `/csrfguard`, or nothing. | 05274114a0e #7156 | Call `h.excuseAbandonedScriptLoads(recorder, since, label)` after the close (added in #7415, not yet used here). Or have `assertStrictPage` drop proven-abandoned script aborts. |
| appointment-create-new-patient | The `DemographicAddRecord` hand-off page loads `record-actions.js` twice and submits `addappt` at once, so the second load aborts before the next page commits. | c5b529a6660 #7212 + 19ba7a2f01c #7271 | Excuse as above; remove the duplicate include on line 55 |
| appointment-card-preferences, gap-provider-preferences-save-all, specialist-add-cpso, specialist-contact-conflict | Phones are now stored in E.164 (`+16135550171`) and displayed as `613-555-0171`. The specialist-contact-conflict update is saved, just in E.164. | 07fca47e14a #7174 | Compare stored values in E.164 |
| master-record-tabs, gap-records-demographic-add-fields | `response.headers()` joins the app's two CSPs and nginx's one with ", ", so `/script-src-attr 'none'(?:;\|$)/` fails behind nginx. The duplicate baseline comes from the app (`ResponseDefaultsFilter.java:79-81`), not from nginx. | df214105a3 #6903 | Use `headersArray()` and split per policy |
| eform-library-privilege | `RENDERED_FORM` gained `form-action 'self'`; the check's constant lacks it. It would fail on bare Tomcat too. | df214105a3 #6903 | Update the constant |
| ws-rest-auth-csrf-path-hardening | ModSecurity rule 200002 (REQBODY_ERROR) answers 400 to malformed XML on purpose. `h.isWafPage` only knows 403. | WAF hardening #6678/#6891 | Accept the front-door 400 |
| accessibility-smoke | The master record sends `script-src 'self'` (`record-policy.jspf:4`), and `addScriptTag({path})` injects inline. | c5b529a666 #7212 | Inject axe with `page.evaluate(source)`, not `bypassCSP` |
| login-oauth-session | `isBlockAndReserve` dropped method-level `synchronized` in favour of the static `LOCK_LIST_MONITOR`; it is still atomic. | 48e0ce678a #7008 | Assert `synchronized (LOCK_LIST_MONITOR)` |
| forwarded-port-base-href | `newMeasurementMap.jsp` no longer uses `<base href>`. | 05274114a0 #7156 | Drop it from SAMPLE_PAGES |
| fax-configure | The provider select and its "direct API" note were removed. | 6e0d0419a5 #7213 | Drop the assertion |
| lab-to-flowsheet (+ -fraction, -long-value, -observed-time, -upload-time) | A1C still exists. The flowsheet tooltip moved from `title=` to `data-boxover=` (`TemplateFlowSheetPage.jspf:786`). | 19ba7a2f01 #7271 | Read `data-boxover` (check lines 160 and 427) |
| measurement-plot-semantics | The history button is now "Print Page" (paging was added). | d9095af7e9 #6337 | Expect "Print Page" |
| about-licence | Calculator menu items use `data-url` / `data-note-action` instead of `onclick`. | 05274114a0 #7156 | Change the selector to `[data-url*="ViewGeneralCalculators"]` |
| report-query-by-example-least-privilege | `import_archived_` is a reserved column **prefix** in the grants file, not a column name. The app handles it correctly. | f335a459 #7368 | Treat it as a prefix in the check |
| xss-encoding | `parentAjaxId` moved inside a `DOMContentLoaded` handler (`closenreload.jsp`). | 164ab0bb50 #7276 | Stub `window.opener` and assert the argument |
| xss-issue-3056 | demographicswipe's Confirm now uses `data-confirm-card` and `card-confirm.js`, not an inline onclick. | c5b529a666 #7212 | Assert the new markup |
| password-change-preferences | A wrong current password is still refused, but now with one generic "Credentials unchanged…" message. | 19ba7a2f01 #7271 | Expect the new message |
| billing-on-7154-setup (D8) | An excluded patient's drill-down Status is now `Ineligible`. | ac53d625886 (via #7200) | Expect Ineligible |
| xss-poison-billing | The dx popup now searches the opener's value (`250`), auto-selects the single match and closes itself, so the check reads a closed page. | b86cb9dda9a #7019 | Fill a value that matches both seeded codes first |
| gap-records-label-print-setting | Label copies now step by `height+gap`, not `height+gap/2`. | 164ab0bb50e #7276 | Use `i*(height+gap)` |
| direct-response-contract | MOH download moved to `moveMOHFiles?download=`; BackupDownload serves only `backup_path`. | 19ba7a2f01c #7271 | Test the new route |
| waf-clinical-text-corpus (BPMH) | The note is stored with CRLF, as browsers send it; the check compares against LF. | f493bf71d6 #6424 | Normalise line endings |
| waf-clinical-text-corpus-rx-custom-drug-name | The name now saves on `onchange`. The check "renames" the drug to the name it already has, so no change event fires. | f493bf71d6 #6424 | Stage the drug under a different name (verified PASS) |
| waf-clinical-text-corpus-measurement-comment, csrf-negative-matrix | The measurement duplicate-submission guard returns 409. `measurementSave.aim()` (`scripts/lib/mutation-families.js:918-922`) does not drop `carlosFormSubmission`. **The CSRF refusal itself works**: the tokenless replay got 403 from CSRFGuard. | 18acd0d6528 #7199 | Add `carlosFormSubmission: null` (verified PASS) |
| waf-clinical-text-corpus (ON bill correction, my run only) | Replaying a stale `correctionVersion` gets 409. | e4ffd7c628 #7175 | Reload the form before replaying |
| rx-strength-quantity | A drop count written at the end of a taper is now read as the whole-course total; "(6 drops total)" ≠ 34, so the quantity stays empty. | 0329612123 (via #7228) | Use "(34 drops total)" |
| oauth-rest-epoch-dates | Legacy-restricted OAuth now refuses clinical `includes[]` (`restricted_endpoint`). | 19ba7a2f01c #7271 | Request without includes, or use a scoped mode with `measurement.read` |
| delegated-admin-installed | The seeded `doctor` role's bare `o` on `_admin.unlockAccount` wins at equal priority 0. This step has never passed. | 894462db573 #6958 | Insert the fixture grant at priority 1 (verified PASS) |
| get-reject-consult-config-update-institution-doctor | `ShowAllInstitutions` now refuses inside the action (403) instead of the JSP redirecting. | 92400219f8a #6970 | Accept a 403 |
| authz-read-role-matrix | `/location` and `casemgmt/ViewAttachClient` were deleted with CAISI. | e795043c7f4 #7238 | New control route; drop the dead route (verified PASS) |
| add-login-account | Programs are off, so no `program_provider` row is written (and the program is named CARLOS). | 18acd0d6528 #7199 | Expect no row when program=off |
| group-note-selection, authz-read-chart-note-history, echart-issues-filter-heading | Programs forced off: chart context is always program 0, reporter role is "0", and nothing is filtered by role. authz-read-chart-note-history also uses a 2-field token where it is now `patient:program:nonce` (#7276). | 18acd0d6528 #7199 | Rewrite for the program-0 model, or retire |
| echart-print, rx-print-profile | Leaving the editor now sends a second `method=cleanup` beacon as well as `releaseNoteLock`. | fbda1e1fa64 (via #7301) | Claim the owned cleanup beacon |
| session-clinical-recovery | The eForm prose carrier moves the spaced value into `carlos-eform-prose`, so the request selector never matches. Observed: it timed out waiting for the expected native clinical/session request. | c305d00099d #7232 | Resolve the carrier reference |
| eform-select-prefill | Same prose carrier: `FormData.get('NbspPick')` returns the carrier reference. | c305d00099d #7232 | Resolve through `carlos-eform-prose` |
| eform-rtl-attachment-pdf | The lab label is now `URINALYSIS (HL7:162)`. | f335a459 #7368 | Strip the `(type:id)` suffix |
| eform-template-document-provider | Stored HTML now renders in a sandboxed `iframe srcdoc`, so the outer page body is empty. | 92400219f8a #6970 | Read the text inside the iframe |
| consultation-signature-submit | Update requires `consultationVersion`, or answers 409 (nginx log confirms the 409). | 18acd0d6528 #7199 | Post the version |
| admin-audit-log | The flatpickr calendar overlays Purge; this code path was not reachable before. | c50477da993 #6133 | Close the calendar first |
| demographic-health-care-team-edit | The check's own `route.abort()` trips the strict gate. It is unrelated to the el-jstl defect. | 1fb17605ea8 (via #7228) | Remove its own failure entries, or use `route.fulfill` |
| prevention-partial-date | CARLOS does not take year-only prevention dates from the web form. The edit form's required `<input type="date">` (`AddPreventionData.jsp:846-849`) opens empty for a year-only record and refuses the save until a full date is typed; the check expected the year-only date to survive the save. First listed here as an application defect (finding 356, #4814); reclassified after the owners confirmed the policy. | old | Assert the refusal, then that a full date saves without a `partial_date` row |

## Common threads
- **#7199 / #7238 (programs off, CAISI removed): 10 checks.** add-login-account, group-note-selection, authz-read-chart-note-history, echart-issues-filter-heading, authz-read-role-matrix, consultation-signature-submit, csrf-negative-matrix, the measurement-comment corpus row, rx-print-profile (partly), and the classic-note-editor billing regression.
- **#7156 (external logoutBroadcast.js): 8 checks** fail their strict gate on abandoned loads.
- **#7271: 7 checks.**
- **#7174 (E.164 phones): 5 checks**, including el-jstl-pages.
- **#7232 (prose carrier): 2 checks.**

Evidence is under `/home/user/val-logs/`: `run65.log`, the per-check logs in `per-check/`, the instrumented reruns in `diag/`, and `audit.log`.
