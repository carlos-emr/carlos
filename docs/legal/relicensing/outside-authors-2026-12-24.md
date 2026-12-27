<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Files With Work by Outside Authors: the Project Owner's Answers of 24 December 2026

In December 2026, #7454 and #7470 moved tests and scripts in this repository to AGPL-3.0-or-later.
#7470 and #7481 placed documentation written since February 2026 under CC BY 4.0. Some of these files
hold work by authors outside the project's own team. "Or any later version" in a GPL notice means a
later version of the GPL. It does not cover a move to the AGPL or to CC BY, so that work needs its
author's agreement.

This page records what the project owner answered about these authors, and what was done.

## What the owner confirmed

The project owner was asked, author by author, whether the author had agreed to the new licence or had
done the work for the owner or the owner's company. The owner answered on 24 December 2026:

| Author (name in the git history) | Answer |
|---|---|
| CecilFoubert | yes |
| Mason | yes |
| Peter Hutten-Czapski (also `phc007`) | yes |
| 1984Doc | yes |
| Liam | yes |
| Braedon Hendy | yes |
| nightcityblade | no |
| José Martínez Ríos | no |

**What this record does not show:**

- The question put the two reasons together, so the answer does not say which one applies to which author.
- The owner was asked about the authors and was shown how many of their files were known at that time. The
  file lists below were made afterwards and are longer. For tests and scripts, the question left out files
  with fewer than 10 of an author's lines. For Mason it showed no page under `docs/`, but two pages hold
  more than 10 of the author's lines: `docs/eform-instance-rest-api.md` (24) and
  `docs/ui-tests/oauth-clinical-api.md` (29). For José Martínez Ríos it showed one page and no code; the code files below were found later.
- Not every outside author was in the 24 December question. "Carried-over outside-author files put
  back under GPL-3.0-or-later (26 December 2026)" below names the others that are known and were reverted.
- No written permission from any of these authors has been seen, and this page does not claim one. It is a
  different kind of record from [`phc-gpl2-plus-grant.md`](phc-gpl2-plus-grant.md), which covers six other files.

## Files put back or marked

The question proposed what to do without a yes: code goes back to GPL-3.0-or-later, and documents go back
to their earlier terms.

| File | Author | What applies now |
|---|---|---|
| `scripts/logout-redirect-playwright-checks.js` | nightcityblade | GPL-3.0-or-later again. It was contributed under GPL-2.0-or-later (#2722). |
| `scripts/chartspace-allergies.test.js` | José Martínez Ríos | GPL-3.0-or-later again. The author's part was contributed under GPL-2.0-or-later (#4627). |
| `scripts/chartspace-fake-dom.js` | José Martínez Ríos | GPL-3.0-or-later again. The author's part was contributed under GPL-2.0-or-later (#4627). |
| `scripts/chartspace-layout.test.js` | José Martínez Ríos | GPL-3.0-or-later again. The author's part was contributed under GPL-2.0-or-later (#4627). |
| `scripts/chartspace-medications.test.js` | José Martínez Ríos | GPL-3.0-or-later again. It repeats parts of the author's `chartspace-allergies.test.js` (#4627). |
| `scripts/chartspace-ocean.test.js` | José Martínez Ríos | GPL-3.0-or-later again. It repeats parts of the author's `chartspace-allergies.test.js` (#4627). |
| `scripts/chartspace-playwright-checks.js` | José Martínez Ríos | GPL-3.0-or-later again. The author's part was contributed under GPL-2.0-or-later (#4627). |
| `scripts/chartspace-preventions.test.js` | José Martínez Ríos | GPL-3.0-or-later again. It repeats parts of the author's `chartspace-allergies.test.js` (#4627). |
| `scripts/chartspace-rows.test.js` | José Martínez Ríos | GPL-3.0-or-later again. It repeats parts of the author's `chartspace-allergies.test.js` (#4627). |
| `scripts/chartspace-shell.test.js` | José Martínez Ríos | GPL-3.0-or-later again. The author's part was contributed under GPL-2.0-or-later (#4627). |
| `src/test/java/io/github/carlos_emr/carlos/chartspace/AllergyBlockLoaderUnitTest.java` | José Martínez Ríos | GPL-3.0-or-later again. The author's part was contributed under GPL-2.0-or-later (#4627). |
| `src/test/java/io/github/carlos_emr/carlos/chartspace/ChartSpaceParamsUnitTest.java` | José Martínez Ríos | GPL-3.0-or-later again. The author's part was contributed under GPL-2.0-or-later (#4627). |
| `scripts/playwright-suite.json` | José Martínez Ríos | The original `chartspace` entry from #4627 was excluded from relicensing. #7327 removed it and registered the browser test anew from its command and fixture requirements. The separate browser script remains under GPL-3.0-or-later. |
| `docs/oauth-o19-compatibility.md` | José Martínez Ríos | No longer listed as CC BY 4.0. It has no licence line of its own, as when it was contributed (#5395). |
| `docs/o19-import-deb.md` | José Martínez Ríos | The page stays under CC BY 4.0, except 9 lines from #5395. |
| `docs/oscar19-to-carlos-migration-plan.md` | José Martínez Ríos | The page stays under CC BY 4.0, except 9 lines from #5395. |
| `scripts/migration/o19/generate_manifests.py` | José Martínez Ríos | AGPL-3.0-or-later, except 7 lines from #5395, which stay under AGPL-3.0-only. |
| `scripts/migration/o19/overrides_schema.py` | José Martínez Ríos | AGPL-3.0-or-later, except 10 lines from #5395, which stay under AGPL-3.0-only. |
| `scripts/migration/o19/tests/test_manifest_integrity.py` | José Martínez Ríos | AGPL-3.0-or-later, except 12 lines from #5395, which stay under AGPL-3.0-only. |

`git blame -w` shows the excepted lines of the last five files: they come from commit `9b0c96b0e0`, and
each file names them at the top. Before the replacement in #7327, `scripts/REUSE.toml`
named the exception for the ChartSpace registration. The two pages and
`playwright-suite.json` had no licence line when the author's part was contributed; `CONTRIBUTING.md`
then said that CARLOS as a project is licensed under GPL-2.0.

For the ChartSpace files `git blame` names a maintainer instead of the author: #4627 was carried over in
#5143, taken out in #5157 and brought back in #7156. The layout and shell tests hold less of the author's
work than the others from #4627, but blame cannot point to those lines, so all seven files went back whole.
The medications, ocean, preventions and rows tests were written later by others. They repeat 11 to 35 lines
of the author's allergies test, among them its `withDom` function, and went back whole for the same reason.

`scripts/ci/test_outside_author_licences.py` checks this table, because a change that relabels a whole
directory does not see who wrote a file.

## Carried-over outside-author files put back under GPL-3.0-or-later (26 December 2026)

These files also hold work by outside authors and were moved to AGPL-3.0-or-later in the same way. A
maintainer brought the work in from the author's pull request or from another branch, so `git blame`
shows the maintainer. On 26 December 2026 the project owner confirmed that these authors are outside
contributors without AGPL agreement, so all 14 files below — along with
`DynamicWSS4JInInterceptorUnitTest.java` (adapted from Open-O tests by Deval Italiya) — were put back
under `GPL-3.0-or-later` and added to `scripts/ci/test_outside_author_licences.py`.

"Share" is the part of the file's lines that are the same in the author's own version. It is
approximate, because short lines such as a closing brace can match by chance.

| File | Author (name in the git history) | Pull request, brought in by | Share | Notice then |
|---|---|---|---:|---|
| `src/test/java/io/github/carlos_emr/carlos/admin/JobTypesJspRegressionTest.java` | Floze | #3406, #5646 | 100% | GPL-2.0-or-later |
| `scripts/job-types-datatable-browser-check.js` | Floze | #3406, #5646 | 60% | GPL-2.0-or-later |
| `scripts/popup-link.test.js` | Pranav Praveen | #3567, #4350 | 70% | "Licensed under the repository LICENSE" |
| `src/test/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/EpsilonFixtureCoverageUnitTest.java` | Lakshmidevi Thirupathi | #4125, #4385 | 50% | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/integration/mcedt/McedtBaseHrefUnitTest.java` | Jay | #5799, #6167 | 100% | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/utility/AppointmentUtilUnitTest.java` | wipheg | #2762, #3668 | 10% | none |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/exceptionMapping/AccessDeniedExceptionMapperUnitTest.java` | brndntru | #3305, #6098 | 80% | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/exceptionMapping/ConversionExceptionMapperUnitTest.java` | brndntru | #3305, #6098 | 90% | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/exceptionMapping/ErrorResponseUnitTest.java` | brndntru | #3305, #6098 | 90% | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/exceptionMapping/ExceptionMapperIntegrationTest.java` | brndntru | #3305, #6098 | 90% | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/exceptionMapping/GeneralExceptionMapperUnitTest.java` | brndntru | #3305, #6098 | 30% | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/exceptionMapping/IllegalArgumentExceptionMapperUnitTest.java` | brndntru | #3305, #6098 | 40% | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/exceptionMapping/PatientDirectiveExceptionMapperUnitTest.java` | brndntru | #3305, #6098 | 90% | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/exceptionMapping/SecurityExceptionMapperUnitTest.java` | brndntru | #3305, #6098 | 90% | GPL-2.0-or-later |

- Maintainers added commits to #3406 before it was carried over, so the shares of the two job type files
  can include their work. #5646 credits a maintainer's follow-up with the regression coverage.
- `src/test/java/io/github/carlos_emr/carlos/integration/ebs/client/ng/DynamicWSS4JInInterceptorUnitTest.java`
  was adapted from tests by Deval Italiya in Open-O according to its first commit (`c74a0137ea`).
  The SOAP test update removed this file in `cba445ecbba`. If restored, the adaptation must retain
  its `GPL-3.0-or-later` notice.
- Other tests came with fixes that were adapted from Open-O. The commits that added them do not say that
  the tests were taken over, and they were not compared either.
- This list was made from the names in commit messages and from the pull request commits that were at
  hand. It can miss work that was carried over without naming its author.

## Files the answer "yes" covers

These files keep the licence they have now. They were found with `git blame -w` at commit `b2a365c5d6`.
"Lines" counts the author's lines that were still in the file. "Notice then" is the licence notice the
file carried in the author's own commits. Work that somebody else moved or copied into a file shows
under that person's name, so this list cannot include it. "Liam" is the author of #5123 and #5124, not
Liam Stanziani, whose name stands in commits that adapt fixes from Open-O.

### Tests and scripts, now AGPL-3.0-or-later (92 files)

| File | Author | Lines | Notice then |
|---|---|---:|---|
| `scripts/add-login-account-playwright-checks.js` | CecilFoubert | 7 | GPL-2.0-or-later |
| `scripts/audit-i18n-coverage.sh` | Peter Hutten-Czapski | 288 | none |
| `scripts/browser-surface-playwright-checks.js` | CecilFoubert | 4 | none |
| `scripts/check-i18n-properties.sh` | Peter Hutten-Czapski | 292 | none |
| `scripts/echart-issues-filter.test.js` | Mason | 1 | GPL-2.0-or-later |
| `scripts/echart-note-save-signed-out.test.js` | Mason | 148 | GPL-2.0-or-later |
| `scripts/eform-admin-playwright-checks.js` | CecilFoubert | 154 | none, then GPL-2.0-or-later |
| `scripts/eform-admin-schedule-navigation-cleanup.js` | CecilFoubert | 1 | none |
| `scripts/eform-admin-schedule-navigation-cleanup.test.js` | CecilFoubert | 1 | none |
| `scripts/eform-admin-schedule-navigation-playwright-checks.js` | CecilFoubert | 210 | GPL, no version named |
| `scripts/eform-consultation-acceptance-playwright-checks.js` | CecilFoubert | 588 | GPL-2.0-or-later |
| `scripts/eform-local-playwright-utils.js` | CecilFoubert | 121 | GPL-2.0-or-later |
| `scripts/eform-render-playwright-checks.js` | CecilFoubert | 418 | GPL-2.0-or-later |
| `scripts/eform-rtl-attachment-behavior-playwright-checks.js` | CecilFoubert | 105 | GPL-2.0-or-later |
| `scripts/eform-rtl-attachment-routes-playwright-checks.js` | CecilFoubert | 86 | GPL-2.0-or-later |
| `scripts/eform-rtl-attachment-types-playwright-checks.js` | CecilFoubert | 121 | GPL-2.0-or-later |
| `scripts/eform-saved-render-playwright-checks.js` | CecilFoubert | 411 | GPL-2.0-or-later |
| `scripts/eform-show-latest-only-playwright-checks.js` | Mason | 7 | GPL-2.0-or-later |
| `scripts/encounter-header-i18n-playwright-checks.js` | 1984Doc | 38 | GPL-2.0-or-later |
| `scripts/encounter-templates-playwright-checks.js` | 1984Doc | 1 | GPL-2.0-or-later |
| `scripts/form-catalog-smoke-playwright-checks.js` | Liam | 2 | GPL-2.0-or-later |
| `scripts/form-claims.test.js` | Liam | 31 | GPL-2.0-or-later |
| `scripts/form-completion.test.js` | Mason | 83 | GPL-2.0-or-later |
| `scripts/lib/playwright-harness.js` | Mason | 5 | GPL-2.0-or-later |
| `scripts/multiple-session-playwright-checks.js` | CecilFoubert | 161 | GPL-2.0-or-later |
| `scripts/oauth-clinical-api-playwright-checks.js` | Mason | 360 | GPL-2.0-or-later |
| `scripts/oauth-clinical-api.test.js` | Mason | 244 | GPL-2.0-or-later |
| `scripts/playwright-harness.test.js` | Mason | 26 | GPL-2.0-or-later |
| `scripts/playwright-suite-manifest.test.js` | Mason | 47 | GPL-2.0-or-later |
| `scripts/referral-label-checklist.test.js` | Mason | 106 | GPL-2.0-or-later |
| `scripts/report-demographic-navigation-playwright-checks.js` | CecilFoubert | 604 | GPL-2.0-or-later |
| `scripts/rtl-signature-stamp.test.js` | Peter Hutten-Czapski | 2 | GPL-2.0-or-later |
| `scripts/run-playwright-suite.js` | Mason | 26 | GPL-2.0-or-later |
| `scripts/rx-fax-notes-lock.test.js` | Mason | 2 | GPL-2.0-or-later |
| `scripts/tickler-note-dialog-playwright-checks.js` | CecilFoubert | 375 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/admin/AdminSecuritySeedRegressionTest.java` | CecilFoubert | 30 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/app/security/UploadActionBindingSecurityUnitTest.java` | CecilFoubert | 3 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/SupServiceCodeAssoc2ActionUnitTest.java` | Mason | 9 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnSave2ActionUnitTest.java` | Peter Hutten-Czapski | 21 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewBillingOnMri2ActionUnitTest.java` | Peter Hutten-Czapski | 162 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementEmptyStateRegressionTest.java` | CecilFoubert | 116 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementEntry2ActionSanitizationUnitTest.java` | CecilFoubert | 71 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/commn/dao/ConsultationListCorrectionsIntegrationTest.java` | Mason | 6 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/commn/dao/OceanSettingDaoIntegrationTest.java` | 1984Doc | 179 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/commn/dao/ServerTablePagingIntegrationTest.java` | Mason | 44 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/commn/dao/ServerTrayPagingIntegrationTest.java` | Mason | 2 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/commn/web/BillingreferralEdit2ActionUnitTest.java` | Mason | 101 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/commn/web/ReferralLabelUnitTest.java` | Mason | 21 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/documentManager/DocumentAttachLabUnitTest.java` | Mason | 4 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/documentManager/DocumentAttachUnavailableConsultUnitTest.java` | Mason | 31 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/documentManager/gate/ViewDocumentRead2ActionTest.java` | Peter Hutten-Czapski | 122 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/documentManager/gate/ViewDocumentReportRead2ActionTest.java` | Peter Hutten-Czapski | 257 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/eform/EFormFloatingToolbarAssetRegressionTest.java` | CecilFoubert | 128 | GPL, no version named |
| `src/test/java/io/github/carlos_emr/carlos/eform/actions/AddEForm2ActionExecuteEformLinkTest.java` | CecilFoubert | 26 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/eform/actions/DelEForm2ActionTest.java` | CecilFoubert | 145 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/eform/data/EFormBackgroundImagePreservationUnitTest.java` | CecilFoubert | 45 | GPL, no version named |
| `src/test/java/io/github/carlos_emr/carlos/eform/gate/ViewEFormPage2ActionTest.java` | CecilFoubert | 35 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/eform/util/EFormRenderApprovalServiceUnitTest.java` | CecilFoubert | 173 | GPL, no version named |
| `src/test/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationHrmAttachmentPersisterIntegrationTest.java` | Mason | 22 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationHrmAttachmentPersisterUnitTest.java` | Mason | 13 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationHrmDetach2ActionUnitTest.java` | Mason | 136 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/pageUtil/EctSetupDisplayHistory2ActionUnitTest.java` | Mason | 10 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayMeasurements2ActionPreviewUnitTest.java` | Mason | 81 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/fax/action/Fax2ActionIncompleteRenderUnitTest.java` | CecilFoubert | 179 | GPL, no version named |
| `src/test/java/io/github/carlos_emr/carlos/form/FormXmlUploadJspMigrationRegressionTest.java` | CecilFoubert | 75 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/form/gate/FormViewRoutesTest.java` | CecilFoubert | 9 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/i18n/EncounterChartHeaderI18nUnitTest.java` | 1984Doc | 62 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/login/OscarSessionListenerMfaCleanupUnitTest.java` | CecilFoubert | 26 | GPL, no version named |
| `src/test/java/io/github/carlos_emr/carlos/managers/DrugLookUpManagerUnitTest.java` | Mason | 44 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/managers/UserSessionManagerImplUnitTest.java` | CecilFoubert | 119 | GPL, no version named |
| `src/test/java/io/github/carlos_emr/carlos/measurements/DefaultMeasurementGroupSeedRegressionTest.java` | CecilFoubert | 98 | GPL, no version named |
| `src/test/java/io/github/carlos_emr/carlos/messenger/MessengerJspRouteMigrationTest.java` | Peter Hutten-Czapski | 105 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/prescript/RxAllergyCsrfJspRegressionTest.java` | CecilFoubert | 127 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/provider/web/ProviderPreferenceSignatureStampRegressionTest.java` | CecilFoubert | 54 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/provider/web/ScheduleNavigationAssetRegressionTest.java` | CecilFoubert | 93 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/provider/web/ScheduleNavigationAssetRegressionTest.java` | Peter Hutten-Czapski | 10 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/provider/web/SignatureStampJspRegressionTest.java` | CecilFoubert | 76 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/sec/LoginFilterUnitTest.java` | CecilFoubert | 14 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/status/action/SessionHeartbeat2ActionUnitTest.java` | Mason | 105 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/tickler/pageUtil/DbTicklerMain2ActionTest.java` | CecilFoubert | 89 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/utility/ErrorPageLoggerUnitTest.java` | Peter Hutten-Czapski | 58 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/utility/NavPathUnitTest.java` | CecilFoubert | 184 | GPL, no version named |
| `src/test/java/io/github/carlos_emr/carlos/utility/PasswordPolicyUnitTest.java` | Braedon Hendy | 38 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/utility/ResponseDefaultsFilterUnitTest.java` | Mason | 31 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/utility/SpecialistContactAddressUnitTest.java` | Mason | 17 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/utility/SpecialistContactEditPersisterUnitTest.java` | Mason | 4 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/web/AdministrationNavigationRegressionTest.java` | CecilFoubert | 24 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/web/JspJavaScriptEncodingRegressionTest.java` | Peter Hutten-Czapski | 19 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/web/OscarSessionListenerLoggingUnitTest.java` | CecilFoubert | 1 | GPL, no version named |
| `src/test/java/io/github/carlos_emr/carlos/webserv/oauth/OAuthScopesUnitTest.java` | Mason | 2 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/oauth/util/OAuthInterceptorScopeEnforcementUnitTest.java` | 1984Doc | 25 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/oauth/util/OAuthInterceptorScopeEnforcementUnitTest.java` | Mason | 14 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/EFormServiceEndpointTest.java` | Mason | 33 | GPL-2.0-or-later |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/OceanServiceEndpointTest.java` | 1984Doc | 135 | GPL-2.0-or-later |

[`scripts/REUSE.toml`](../../../scripts/REUSE.toml) gives the same licence to files that cannot hold a
notice. Of these, `scripts/playwright-suite.json` holds 12 lines by Mason, Liam and 1984Doc, and 33
generated coverage records under `scripts/coverage/` hold lines by Mason. These 34 files had no notice
and are not among the 92. This permission did not cover the former ChartSpace registration by José Martínez Ríos.
The table above records its removal.

### Files under `docs/`, now CC BY 4.0 (12 files)

| File | Author | Lines | Notice then |
|---|---|---:|---|
| `docs/I18N-CONVERSION-CHECKLIST.md` | Peter Hutten-Czapski | 297 | none |
| `docs/I18N-STANDARDS.md` | Peter Hutten-Czapski | 465 | none |
| `docs/eform-instance-rest-api.md` | Mason | 24 | none |
| `docs/health-tracker.md` | Mason | 4 | none |
| `docs/i18n-coverage-baseline-report.md` | Peter Hutten-Czapski | 297 | none |
| `docs/rich-text-letter-eform.md` | Peter Hutten-Czapski | 5 | none |
| `docs/superpowers/plans/2026-06-10-hardcoded-credential-false-positives.md` | CecilFoubert | 406 | none |
| `docs/superpowers/specs/2026-06-10-hardcoded-credential-false-positives-design.md` | CecilFoubert | 98 | none |
| `docs/testing/release-2026.08-node-cases.json` | Mason | 8 | none |
| `docs/ui-tests/app-findings-log.md` | Liam | 2 | none |
| `docs/ui-tests/eform-pdf-render-smoke-test.md` | CecilFoubert | 210 | none |
| `docs/ui-tests/oauth-clinical-api.md` | Mason | 29 | none |
