<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# GPL Notices That Named No Version: 53 Files, 28 December 2026

On `release/2026.08`, 53 files said "This software is published under the GPL GNU General Public
License." and named no version of it. They now carry the full notice for GPL version 3 or any later
version, with the SPDX identifier `GPL-3.0-or-later` on a line of its own so that REUSE tools can read
it. Only lines in the header comment were added. No copyright line was changed or removed.

`scripts/legal/relicense_gpl3_headers.py` had left these files alone, because it only changes notices
that name version 2. The files are listed below as they stood at commit `d4e6f6c45`.

## Why version 3 or later is open to them

- **The licence says so.** Section 9 of GPL version 2 ([`COPYING.md`](../../../COPYING.md)) reads: "If the
  Program does not specify a version number of this License, you may choose any version ever published
  by the Free Software Foundation."
- **The sentence is the first line of a longer notice.** The project's header template
  ([`copyright-header-carlos.md`](../../copyright-header-carlos.md)) has the same sentence. From its first version
  (`ebde00d64f`, 2 February 2026) until 20 December 2026 it went on to say "either version 2 of the License, or (at
  your option) any later version". Since then it has said version 3 or any later version.
- **The inherited files came from "version 2 or any later version" notices.** See the table below.
- **No version was dropped from these files.** In the history of each path, no commit has a header that
  names a GPL version. None of the files says that it was taken from GPL-2.0-only code, and
  `scripts/ci/check_gpl2_only_compliance.py` reports none.

One statement pointed the other way. Until 20 December 2026 (`1b6d715451`), `README.md` said that the
project was licensed under "GPL v2" and `CONTRIBUTING.md` said "GPL-2.0", neither with "or later".
`CONTRIBUTING.md` also told readers to refer to the individual file headers for licence information.

## What this does not cover

This is a choice among versions of the GPL. It is not permission to move a file to the AGPL, which
needs the agreement of everyone whose work is in it. The five inherited files below hold work by McMaster
University, OSCARservice and later OSCAR contributors, who have no such agreement on record.

Two of the 53 files were tests with work by outside authors who have none either. That work was
deleted instead of being kept under separate terms:

| File | What was deleted |
|---|---|
| `src/test/java/io/github/carlos_emr/carlos/provider/web/DisplayPersonalInfoAppointment2ActionUnitTest.java` | The whole file, written by FancyF0x (#2979). |
| `src/test/java/io/github/carlos_emr/carlos/login/OscarOAuthDataProviderUnitTest.java` | The five tests by José Martínez Ríos (#5395) and their helper. The author's answer in [`outside-authors-2026-12-24.md`](outside-authors-2026-12-24.md) is "no". The other tests stay. |

In the second file, `git blame` still names José Martínez Ríos for four import lines and two string constants
that the other tests use. The `mintFixture` helper, added later by a maintainer, repeats 12 set-up lines of
the deleted helper.

Lines were traced with `git blame -w` at `d4e6f6c45`. Work that somebody else moved or copied into a
file shows under that person's name, so this can miss an author.

`src/main/webapp/GPL-pt_BR.txt` also mentions the GPL without a version. It is a translation of the licence
text, not a notice, and was not changed.

## Inherited files (5)

These carry the copyright notice of McMaster University or OSCARservice. The full notice was put back
from the file each one was made from, with version 3 in place of version 2.

| File | Made from |
|---|---|
| `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingCannotDelete.jsp` | The "cannot delete" message of the BC pages `billingDeleteNoAppt.jsp` and `billingDeleteWithoutNo.jsp` in `src/main/webapp/billing/CA/BC/` (`6866da406a`) |
| `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingCorrectionSubmit.jsp` | `src/main/webapp/billing/CA/BC/billingCorrectionSubmit.jsp` (`6866da406a`) |
| `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingDeleteNoAppt.jsp` | `src/main/webapp/billing/CA/BC/billingDeleteNoAppt.jsp` (`6866da406a`) |
| `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingDeleteWithoutNo.jsp` | `src/main/webapp/billing/CA/BC/billingDeleteWithoutNo.jsp` (`6866da406a`) |
| `src/main/webapp/demographic/demographiceditdemographic.css` | `demographiceditdemographic.jsp` in the same directory (`ed59a113c4`, 2015) |

`billingDeleteWithoutNo.jsp` named only OSCARservice from its creation on 8 April 2026 (`6866da406a`),
although the BC page it was made from named only McMaster University. The Ontario page of the same name carried the
OSCARservice notice, so its header was probably copied by mistake. The McMaster copyright line and the "This
software was written for the Department of Family Medicine" lines were put back. The OSCARservice line was
kept: the markup that remains was the same in both old pages, so it does not show which one it came from.

## Files written for CARLOS in 2026 (48)

- `src/main/java/io/github/carlos_emr/carlos/appt/AppointmentClipboardValidationException.java`
- `src/main/java/io/github/carlos_emr/carlos/documentManager/PdfPreviewCapabilityService.java`
- `src/main/java/io/github/carlos_emr/carlos/eform/EFormSqlSafety.java`
- `src/main/java/io/github/carlos_emr/carlos/eform/util/EFormApCacheForPdfGenerationServlet.java`
- `src/main/java/io/github/carlos_emr/carlos/eform/util/EFormRenderApproval.java`
- `src/main/java/io/github/carlos_emr/carlos/eform/util/EFormRenderApprovalService.java`
- `src/main/java/io/github/carlos_emr/carlos/eform/util/EFormRenderCompletenessReport.java`
- `src/main/java/io/github/carlos_emr/carlos/eform/util/EFormRendererRequestAuthorization.java`
- `src/main/java/io/github/carlos_emr/carlos/login/PendingMfaChallengeCache.java`
- `src/main/java/io/github/carlos_emr/carlos/login/PendingMfaChallenges.java`
- `src/main/java/io/github/carlos_emr/carlos/managers/FilePromotionException.java`
- `src/main/java/io/github/carlos_emr/carlos/prescript/util/RxSettings.java`
- `src/main/java/io/github/carlos_emr/carlos/providers/gate/ProviderAppointmentReadGate.java`
- `src/main/java/io/github/carlos_emr/carlos/utility/NavPath.java`
- `src/main/java/io/github/carlos_emr/carlos/utility/RequestNegotiation.java`
- `src/main/java/io/github/carlos_emr/carlos/utility/ScheduleNav.java`
- `src/main/java/io/github/carlos_emr/carlos/webserv/oauth/OAuthAuthorizationSessionState.java`
- `src/main/webapp/WEB-INF/jsp/appointment/appointmentEditConflict.jsp`
- `src/main/webapp/WEB-INF/jsp/appointment/appointmentGroupSaved.jsp`
- `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingCorrectionRefused.jsp`
- `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingCorrectionSaved.jsp`
- `src/main/webapp/WEB-INF/jsp/common/formSubmissionRefused.jsp`
- `src/main/webapp/WEB-INF/jsp/common/uploadRejected.jsp`
- `src/main/webapp/WEB-INF/jsp/demographic/demographicUpdateConflict.jsp`
- `src/main/webapp/WEB-INF/jsp/documentManager/uploadInput.jsp`
- `src/main/webapp/WEB-INF/jsp/documentManager/uploadRejected.jsp`
- `src/main/webapp/WEB-INF/jsp/eform/efmNotice.jsp`
- `src/main/webapp/WEB-INF/jsp/email/emailComposeError.jsp`
- `src/main/webapp/WEB-INF/jsp/fax/EFormFaxError.jsp`
- `src/main/webapp/WEB-INF/jsp/form/formXmlUploadSuccess.jsp`
- `src/main/webapp/WEB-INF/jsp/oscarReport/reportByTemplate/resultUnavailable.jsp`
- `src/main/webapp/WEB-INF/jsp/tickler/ticklerStaleSelection.jspf`
- `src/test/java/io/github/carlos_emr/carlos/billing/web/DbManageBillingformService2ActionUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/ManageTeleplan2ActionUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnMriViewModelAssemblerTest.java`
- `src/test/java/io/github/carlos_emr/carlos/commn/dao/SecObjPrivilegeDaoIntegrationTest.java`
- `src/test/java/io/github/carlos_emr/carlos/db/LegacyJdbcQueryUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServletUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/lab/ca/all/pageUtil/UnlinkDemographic2ActionUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/login/OscarOAuthDataProviderUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/login/gate/ViewForcePasswordReset2ActionUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/managers/RBTGroupManagerUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/prescript/gate/ViewAddRxComment2ActionUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/provider/web/DisplayPersonalInfoAppointment2ActionUnitTest.java` (since deleted, see above)
- `src/test/java/io/github/carlos_emr/carlos/provider/web/DocumentDescriptionTemplate2ActionUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/providers/gate/ProviderLandingViewGateUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/utility/JsonUtilUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/web/PrescriptionQrCodeUIBeanUnitTest.java`
