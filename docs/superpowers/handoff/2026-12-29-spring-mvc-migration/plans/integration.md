# Module `integration`: sign-in and sign-out, ONE ID, MCEDT, HRM, OLIS, SMART, eReferral, DHDR

What is to be done, with every decision made so far. Beside it stands the table `integration-operations.tsv` (one row per operation: old address, parameter, code, new address, methods, right, callers).
Line numbers are those of 29 December 2026 before the module was divided. How far the work is: the notes `integration.md`. **Done or written:** `@OnlyInProvince`, MCEDT (both interfaces), HRM administration.

## 1. Decisions

General rules of the migration that this module meets most:

- The old address keeps its default operation. If it has none, it goes (404), and `moved-operations.tsv` names the new ones. A parameter that has gone is answered with 400, never with the wrong page.
- Rights stay exactly as they are. Checks that write an audit row, or that refuse in their own form, stay in the handler: `@RequiresSignIn("asks for _x itself and records the refusal")`.
- An operation without a button stays and is listed under "Nothing reaches it"; a branch that nobody sends goes with its tests, and the service method behind it stays and is listed.
- Wrong results, silent refusals and a 500 for bad input are repaired when they stand in code that is changed anyway (test first, about 20 lines at most). The rest goes under "Found, not changed".
- Guards that keep a browser check away from an outside system change in the same commit as the addresses, and a test shows that the new addresses are caught.
- A controller is a feature and never calls another controller. Names of new addresses are those of the table; a change is agreed first.

For this module:

| Subject | Decision |
|---|---|
| Sign-in addresses with GET (`/login`, `/forcepasswordresetSubmit`, `/mfa/loginMfa`) | one small `@GetMapping`, `@PublicPage`, that redirects to `/loginfailed` as today |
| `Login2Action` | keeps its name (another repository names it); three handlers `signIn`, `resetPassword`, `verifyCode`; no code into services in this step |
| Protocol addresses below `/oneId/` and `/smart/`, the sign-in addresses | frozen |
| `/oneId/linkConfirm` | "cancel" gets `/oneId/linkCancel`; the old field `decision` is answered with 400 |
| ONE ID, code that cannot run | only the branches in the controllers go: `OneIdUaoSelectController:254-262,272`, `OneIdDirectChallengeController:217-224,234`; the services stay |
| `/admin/smart/revokeGrants` | four addresses, one for each `scope`; the old address goes |
| SMART buttons that do not exist | `actionMode=deactivate` of `rotateKey` and `actionMode=toggle` of `saveClient` go with their tests; `SmartAdminService.deactivateSigningKey` stays and is listed |
| SMART administration | seven classes of one page become one `SmartAdminController`, first in a commit that only moves code |
| `/hospitalReportManager/hrm` (list, search, save of a category) | stay, save with POST only, listed under #7034 (the traceability matrix of HRM cites the address) |
| Retired statement of HRM (`getConfidentialityStatement`, `saveConfidentialityStatement`) | both go; 400 instead of 410 |
| `/ereferral/downloadPdf` | goes: the same PDF as `/ereferral/printPacket`, and no page calls it |
| `/olis/pdf` | the branch for the parameter `payload` goes (only tests send it); `labNo` stays, listed under #7034 |
| `/dhir/submit` | nothing changes; own finding |
| Texts that exist only in English | stay; found, not changed |
| Addresses that go because they do nothing without an operation | `/hospitalReportManager/Modify`, `/mcedt/download`, `/mcedt/addUpload`, `/securityRecord/mfa`, `/admin/smart/revokeGrants` |
| Pages that exist in Ontario only | `@OnlyInProvince(Province.ONTARIO)` on the class instead of a check in each handler (about 60) |

## 2. Which controller takes which classes

87 of the 100 controllers of the module are still in the older form (`@PageController`): the form is changed first, then the classes are joined. Those marked `*` have operations to divide or need care by hand.

| Controller | From (without "Controller") |
|---|---|
| `integration.dhdr.web.DhdrHistoryController` | `ViewDhdrHistory`, `PrintDhdrHistory`, `ResumeDhdrSearch`, `ViewDhdrRxLinks`, `SearchDhdr`*, `SaveDhdrSearchDefault`* (`mode` is data) |
| `DhdrConsentController` | `CheckDhdrConsentSession`, `SubmitDhdrConsentContext`, `RecordDhdrConsentDecision`, `RecordDhdrViewletAttempt`, `RecordDhdrViewletOutcome` |
| `DhdrSettingsController`, `DhdrAuditController` | `ViewDhdrSettings`, `SaveDhdrSettings`; `ViewDhdrTransactionLog`, `ViewDhdrConsentReport` |
| `integration.olis.web.OlisSearchController` | `ViewOlisSearch`, `ResumeOlisSearch`, `SearchOlisCodes` |
| `OlisQueryController` | `ExecuteOlisQuery` (alone, 590 lines); its `patientQuery`, used by `RecordOlisConsentDecision:218`, moves out first |
| `OlisReportController` | `ImportOlisResult`, `PrintOlisReport`* |
| `OlisConsentController`, `OlisViewletController` | `RecordOlisConsentDecision`, `SubmitOlisConsentContext`*; `RecordOlisViewletAttempt`, `RecordOlisViewletOutcome` |
| `OlisSettingsController` | `ViewOlisSettings`, `SaveOlisSettings`, `TriggerOlisPoll`, `AcknowledgeOlisAlert`, `UploadOlisNomenclature` |
| `OlisAuditController` | `ViewOlisTransactionLog`, `ViewOlisConsentReport` |
| `integration.ereferral.web.EReferralController` | `ViewEReferralDetail`, `PrintEReferralPacket` |
| `EReferralWorkflowController` | `SendEReferralMessage`, `RevokeEReferralRequest`, `ConvertEConsultToReferral`, `ReconcileEReferralCorrection`* |
| `EReferralWorkqueueController` | `ViewEReferralWorkqueue` (alone) |
| `EReferralAdministrationController` | `ViewEReferralSettings` (its `fillPage` is used by `SaveEReferralSettings:246`), `SaveEReferralSettings`, `RequeueEReferralMessage`, `ViewEReferralAuditLog` |
| `integration.oneid.web.OneIdCallbackController` | `OneIdCallback`, `OneIdCallbackContinue` |
| `OneIdLogoutController`, `OneIdAccountController` | `OneIdDisconnect`, `OneIdBackchannelLogout`, `OneIdLogoutReturn`; `OneIdAccount`, `OneIdConnect`, `OneIdUnlink` |
| `OneIdLinkController`, `OneIdAdminLogController` | `OneIdLinkStart`, `OneIdLinkConfirm`*; `OneIdAdminAudit`, `OneIdAdminGatewayLog` |
| `integration.smart.web.SmartAdminController` | `ViewSmartClients`, `SaveSmartClient`*, `SetSmartClientEnabled`, `RotateSmartSigningKey`*, `WithdrawSmartSigningKey`, `SaveSmartConfig`, `RevokeSmartGrants`* |
| `integration.smart.web.SmartLaunchController` | `CreateSmartLaunch` |
| `integration.launch.web.EConsultLaunchController` | `ResumeEConsultLaunch` with its superclass `EConsultResume` |
| `hospitalReportManager.view.HrmReportController` | `HrmReportDisplay` show, `gate.ViewHRMDocList` showList, `PrintHRMReport` print |

Alone, names as they are: ONE ID `Login`, `Status`, `Jwks`, `UaoSelect`, `DirectChallenge`, `AdminSettings`*, `AdminRecovery`*, `AdminUao`*; `LogoutController`*, `MfaController`*, `UploadLoginText`, `ViewPublicPage`, `ViewForcePasswordReset`,
`OutcomesDashboard`, `SubmitImmunization`, `ValidateSwipeCard`; HRM `HrmBinaryDownload`, `HrmReportModify`*, `HrmInboxListAndCategory`*.

## 3. The operation classes that are left

**HRM.** `HrmReportModifyController`: twelve small POST handlers; all work is in `HrmReportMutationService` (written as a draft, see the notes). `HrmInboxListAndCategoryController`: three handlers, the list of about 450 lines becomes a loader.

**SMART.** Six copies of `redirectToClients` become one method; the operations of `scope` share one private method (count, audit row, 303 with `revoked=n`). To be repaired on the way: `SaveSmartConfigController:109` returns with `configured=1`,
which the page does not know, so nothing confirms the saving; `SetSmartClientEnabledController:75` answers 500 for a blank or unknown application (400 or 404), and a missing `enabled` switches the application off (400);
`WithdrawSmartSigningKeyController` says "withdrawn" for a key that does not exist.

**ONE ID.** `OneIdAdminSettingsController` (523 lines): five POST handlers that show the page again; everything that is not validate, activate, withdrawKey or updateModes saves the draft; reading the draft (:203-522, about 40 names) goes into
`OneIdDraftProfileParser`. `OneIdAdminRecoveryController`: four POST handlers, the reason code :150-153 for two of them. `OneIdAdminUaoController`: `deactivate`, everything else saves; transaction, audit and revocation :197-255 go into a
service that both call. `OneIdLinkConfirmController`: GET shows the question, POST does it.

**eReferral.** `ReconcileEReferralCorrectionController`: `decision` accept or keep is one operation with the value as data; without it the older workflow. Two handlers, shared checks of the patient.

**Sign-in.** `MfaController`: one operation, `/securityRecord/mfaReset`; the page takes the word from the class today (`securityupdatesecurity.jsp:233`), and `CdsImportMaintenanceFilter:65` needs the new address on its list, because it stays open
during an import. `LogoutController`: `method=sessionTimeout|failure` run the same `logout()`, and nobody sends them. `Login2Action`: address and parameters have to agree, and each disagreement has its own audit row
(`forced_password_reset_wrong_route`, `reset_route_without_payload`, `mfa_code_wrong_route`, `mfa_route_without_code`, `facility_selection_on_login_rejected`, `invalid_oauth_token`): these stay. `LoginJspMigrationRegressionTest:261` wants
the three addresses in this class.

## 4. Places in pages, scripts and lists

- `src/main/webapp/hospitalReportManager/hrmActions.js`: address :53-55, the operation in the data of thirteen calls (in the draft).
- Buttons with name and value: `jsp/provider/oneIdLinkConfirm.jsp:85,88`, `jsp/integration/ereferral/detail.jsp:131,134`, `jsp/integration/smart/adminClients.jsp` (`scope`, `actionMode`), the pages of the ONE ID administration (`operation`):
  `formaction` or the action of the form.
- `HttpMethodGuardFilter:183-187` (`resetmfa`), `:229`; firewall `REQUEST-900…conf` rules 1099 and 1122 (comment and description of HRM), 1322 (ONE ID settings); `scripts/waf/check-clinical-policy.py`,
  `scripts/waf-exclusion-routes.test.js:1094,1306`, `CredentialFormWafExclusionRegressionTest`, `ClinicalProseWafExclusionRegressionTest`. Everything below `/oneId/` is covered by prefix (firewall, rate limit, monitoring filter).
- Class names as text: `MutatorActionGetRejectionContractUnitTest`, `scripts/coverage/floors/**/<Class>.java.json` (the floor of a class that is gone is deleted), `docs/security/oneid-security-traceability.md`.
- `jsp/olis/search.jsp:402` posts `returnTo`, which nobody reads (`returnDestination` in the line above is the one): goes.

## 5. What needs care

**Uploads:** `UploadOlisNomenclatureController:74,106` (field `nomenclatureFile`, otherwise the first file, or the text `nomenclatureContent`), `UploadLoginTextController:253` (first file whatever its name). A refused file keeps its page.

**Base classes:** `OneIdControllerSupport` (static helpers only) → final class with request and response as arguments; `BaseLoginPageViewController` (two subclasses, one overrides everything) → dissolved; `EConsultResumeController` → section 2.

**Controllers used by others** (the shared part gets a class of its own or moves to the service that owns the value):
- `Login2Action`: `isMandatoryPasswordResetEnabled` by `AuthorizeResource:134`, `WsUtils:315`, `AccountLivenessResolver:146`; `LOGIN_CREDENTIALS_TOKEN_ATTR`, `FORCE_PASSWORD_RESET_ERROR_ATTR`, `hasValidLoginCredentialsToken`,
  `loginFailedRedirectUrl` by `CsrfGuardScriptSessionGateFilter:70`, `LoginCredentialCache:192`, `ViewForcePasswordResetController:75-107`; `resolveLoginFailedErrorCode` by `jsp/login/loginfailed.jsp:52`.
- `OneIdControllerSupport.redirectExternalNavigation` by `LogoutController:330`; `OneIdLinkStartController.SESSION_LOCAL_REAUTH_AT` by `OneIdLinkConfirmController:272,317`.
- `SearchOlisCodesController.MAX_LISTED_CODES` by `ViewOlisSearch:141-157`; `SubmitOlisConsentContextController.SESSION_HUB_TOPIC_ATTR` by `OlisSearchSessionStore:209-244`.

**State between requests** (no controller field holds any): sign-in in the session (`loginCredentialsToken`, `forcePasswordResetError`, `forcePasswordResetOldPasswordAttempts`, the names of `PendingMfaChallenges`) and in the caches
`LoginCredentialCache`, `PendingMfaChallengeCache`; OLIS in `OlisSearchSessionStore` (result handles, consent state, hub topic); ONE ID: attempt and binding of the session, the re-authentication time of the link.

**Public pages** stand in one central list in `LoginFilter`, and only these take `@PublicPage`: `/login`, `/index`, `/logout`, `/logoutPage`, `/loginfailed`, `/forcepasswordreset`, `/forcepasswordresetSubmit`, `/mfa/loginMfa` and nine below
`/oneId/` (login, callback, callbackContinue, directChallenge, uaoSelect, jwks, status, logoutReturn, backchannelLogout). `ViewPublicPageController` also serves `/securityError`, `/errorpage`, `/failure`, `/closenreload`, which are not on
the list: `@RequiresSignIn`, whatever the class is called. `RootEntryRedirectFilter:76` forwards the root address straight to the sign-in page.

**Handlers with an unusual form:**
- `/oneId/callback` reads no parameter before `handleCallback`: no argument, no form, no `params=` condition. It and `/oneId/callbackContinue` answer GET but not HEAD, while `@GetMapping` answers both: the check in the
  handler and its test stay. The ONE ID classes carry `@BarePage` or `@PublicPage` on some handlers only.
- A GET that carries submitted values is refused by hand in seven classes. `OneIdLinkConfirm:107`, `OneIdDirectChallenge:133`, `OneIdUaoSelect:130`, `UploadLoginText:100` go on sharing one address for GET and POST: the refusal stays, as
  `params="!…"` with the same names. `OneIdAdminSettings:105`, `OneIdAdminRecovery:131`, `OneIdAdminUao:139` have addresses of their own for every change afterwards: the page refuses only `operation`. `ValidateSwipeCard:94` (400) and
  `CreateSmartLaunch:96` (403) stay as they are.
- Five eReferral handlers write an audit row when the right is missing (`EReferralAccessAudit.noRight`): the check stays in the handler. So does the one of `/hospitalReportManager/Display`, which the inbox includes
  (`jsp/oscarMDS/Page.jsp:224`): a declared right would throw inside the include and break the whole inbox page.
- Rights asked only for the patient (`@RequiresSignIn("checks … for the patient")`): nine DHDR addresses (`_rx`) and the clinical OLIS addresses (`_lab` and `_olis`). `/olis/codes`, `/olis/resume` and `/dhdr/searchDefault` need two rights at
  once. eReferral, DHIR and `/smart/launch` ask globally first: declared, and the check for the patient stays in the handler.
- Pages with their own policy and nonce (`cspNonce`): DHDR, OLIS. JSON answers with their own error form: `DhdrWebReplies`, `OlisWebReplies`. Their two methods `writeJson` are the same: `JsonResponseWriter` takes their place.

## 6. Clean-up that belongs to these classes

- `Login2Action:1315` `startBcAlertTimerIfConfigured` has no caller (its living twin is `PrimarySessionCompletionService:651`); the comments :167-173 and :1294-1305 belong to nothing. Values nobody reads: `propname`, `loginType`
  (`jsp/login/index.jsp:771`, `:150,770`), `mfaRegistrationFlow` (`mfa_otp_handler.jsp:94`), session value `fullSite`; `nameId` (`Login2Action:811-814`) has no sender.
- `debian/carlos-emr.README.Debian:277-280` says that a PIN has exactly four digits; `PinCredentials:38` accepts four to six since #6993.
- Comments that still say Struts, action or 2Action go in the classes that are touched.
- `/closenreload` has no caller; `/WEB-INF/jsp/common/closenreload.jsp` is used as a page name by other handlers. `/errorpage` and `/securityError` are used (`ticklerEdit.jsp:127,132`, `DisplayDemographicMessages.jsp:150`, `DbTicklerAddController:149`).

## 7. Tests

Per portion: the tests of its classes and, when an address, a class name or a page changed, `PageRouteTableUnitTest`, `PageDataUnitTest`, `MovedOperationsUnitTest`, `DeclaredRightsUnitTest`, `ControllerStateUnitTest`,
`PageControllerConstructionUnitTest`, `PageControllerWiringUnitTest`, `ReturnedOutcomesUnitTest`, `HttpMethodGuardFilterUnitTest`, `JspOutputEncodingPolicyUnitTest`, and `scripts/waf-exclusion-routes.test.js` for a firewall rule. A new test
calls the constructor and the handler for the logic, and `PageServletFixture` for the address, the right and the form. A change of data has a case with a user who may only read: 403, and nothing is stored.

Nobody has looked yet at the outside callers of HRM, OLIS, SMART applications and MCEDT beyond the documents of the repository, nor compared the order of refusals on the OLIS and DHDR addresses with the old version.
