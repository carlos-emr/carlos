# Analyser findings: SonarCloud, SpotBugs, Semgrep, CodeQL

Drafts that belong to this note (folder `sonar`): `mvc-left.md` (findings left in `app/mvc`, with proposals), nine `*.tsv` (rows of
SonarCloud by module), `findings.py` and `compare.py` (read SpotBugs results), `behaviour-changes.md` (SONAR-1 to 15: what a user sees
differently, for the text of the pull request, with the table of changed translations), `doubled-message-keys.txt`,
`portuguese-neighbour-texts.txt`.

## State

SonarCloud last analysed commit acb97c9b6b. It named 94 bugs and 6 vulnerabilities, because the renamed files count as new code.

- 34 bugs S2259 came from one method: `SessionCreationForbiddenRequestWrapper.getSession()` returned null. It throws `IllegalStateException` now
  (`fix(oneid)`; tests `OneIdBoundaryAndGrantEnforcementUnitTest`, `OneIdLogoutReturnJspIntegrationTest`).
- The other 66 rows: 52 repaired, 10 marked with a reason, 4 are assertions in tests (S5841). The nine `*.tsv` list 52 of them; **all rows
  in them are done** (repaired or marked), they only help when a class is converted and the finding must not come back.
  Tests at that time: 97 test classes that name a changed class, 2151 passed, 8 did not (7 in a contract test about
  classes that were not touched, green since; 1 skipped because the tests ran as root); 13 of the new cases fail on the old code, as they should.
- SpotBugs in `app/mvc`: 28 findings before, 6 now, none of high priority (`mvc-left.md`). The framework tests ran on the merged state with that
  commit: 1062, 551 and 1728 tests. Red were 5 in `MovedOperationsUnitTest`, because the header line of `moved-operations.tsv` had been sorted
  into its rows (repaired since: "moved addresses in order"), and `TransactionApiPackagingUnitTest`, only because of the scratch set-up.
- SpotBugs over all classes for the state shortly before the last merges of modules: 11,333 findings against 13,490 in the last CI run. No new
  one of the category SECURITY. New ones of priority 1: only the four useless conditions under "Found".
- `test(billing): give the test of BC's error pages the rights its page asks for` is finished: `BillingOntarioReviewFindingsArchitectureTest` was red before
  (one case) and is green now, together with `MovedOperationsUnitTest` (16 passed on the merged state of 29 December, 18:43).

## How the results are read and repeated

**SonarCloud** (`sonarcloud.yml`, project `carlos-emr_carlos`). Runs only in CI; there is no way to repeat it locally, the proof of a repair is the next push.
- The job waits for the quality gate. It is red for ANY open vulnerability and for any open bug above MINOR in new code.
- Lists without an account: `https://sonarcloud.io/api/issues/search?componentKeys=carlos-emr_carlos&pullRequest=7678&resolved=false&types=BUG&ps=500&p=1`
  (the same with `types=VULNERABILITY`), the gate: `https://sonarcloud.io/api/qualitygates/project_status?projectKey=carlos-emr_carlos&pullRequest=7678`.
- Line numbers belong to the analysed commit: `git show <commit>:<file>`, then look for the same statement in the present file.
- The issue's `flows` name the place the null or the unclosed stream comes from. Many findings with one source are one repair.

**SpotBugs with Find Security Bugs** (`spotbugs.yml`). Never fails a pull request; it uploads only the category SECURITY (priority 1 = error, 2 = warning,
3 = note). The full list is the artifact with `spotbugs-result.xml`.
- Locally: `mvn -DskipTests -Pspotbugs,skip-dependency-lock compile spotbugs:spotbugs` (all classes: 2 GB, about half an hour on a busy machine).
- `python3 -I compare.py <old.xml>[,<old.xml>] <new.xml>` shows what is new: priority 1, SECURITY, CORRECTNESS. It knows a finding by type, class and
  method, so a renamed or split class shows its old findings as new: compare with the old class before you call something new.

**Semgrep** (`semgrep.yml`). Without a token three steps can be repeated: `semgrep --test --config .semgrep/path-traversal-carlos.yml src/test/semgrep/path-traversal-carlos.java`,
`semgrep scan --error --max-target-bytes 0 --config .semgrep/reflective-diagnostics-carlos.yml src/main` (this one blocks), and
`semgrep scan --strict --timeout 30 --config .semgrep/ --sarif --output out.sarif`. The cloud rules (`…-deepsemgrep`) run only in CI; their findings
appear as annotations of the check run and as code scanning alerts.

**CodeQL**: GitHub's default setup, no workflow file, not repeatable here. Its results are annotations of the check run on the pull request. The list of
alerts needs a right that the session's token did not have (403). It reports an old finding again when lines near it change.

## House rules for suppressions

- Read the code first. A real fault is repaired with a test that fails on the old code; a mark is only for what is understood and no fault.
- SonarCloud: `// NOSONAR java:Sxxxx -- reason` at the END of the line that SonarCloud names. Where the line itself should stay untouched (CodeQL would
  report it again): `@SuppressWarnings("java:Sxxxx") // reason` on the method. Used for S5542 and S4790 in `LabUploadController` (the format of outside
  senders, issue #3413) and S2077 in `MsgViewMessageByPositionController`.
- SonarCloud path rules (`javasecurity:S2083`, S6549, S6096) take no mark: one exclusion per FILE in `pom.xml` with a comment that names the source and the
  check; `SonarPathTraversalExclusionPolicyUnitTest` guards the form. When code moves to another class, the exclusion has to follow.
- SpotBugs: `@SuppressFBWarnings(value = "…", justification = "…")` on the method AND a `//` comment beside it with the same reason. Only findings in
  generated JSP classes go into `.github/spotbugs/spotbugs-exclude.xml`.
- Semgrep: `nosemgrep: <full rule id>`, never without the rule id. CodeQL: comments do nothing; dismiss the alert on GitHub with a reason.
- Every changed line counts as new code for all of them: do not reformat and do not move what works.

## Not finished

- **First SonarCloud result after the push**, look at these before anything else:
  1. `eform/EFormImageFolder` and `documentManager/DocumentPageCache`: their code came out of `DisplayImageController` and `ManageDocumentController`, which
     are excluded in `pom.xml` for S2083; the two new classes are not. If S2083 or S6549 appears there: check that every path goes through
     `PathValidationUtils`, then add an exclusion for that file in the usual form.
  2. Are the ten marks accepted? S5542 (twice) and S4790 in `LabUploadController`, S2077 in `MsgViewMessageByPositionController`, S2245 and S2259 in
     `SubmitLabByFormController`, S2583 in `ProviderSignatureStampController`, S2441 in `EctSetupDisplayMeasurementTypesController`, `mcedt/UpdateController`,
     `WLSetupDisplayWaitingListController`. If one with an annotation comes back, use `NOSONAR` at the end of the named line.
  3. Are the 34 rows of the ONE ID wrapper gone?
  4. Controllers that were split since: their findings can come back under the new class name.
- **S5841**, an assertion about all elements that also holds for an empty list. MINOR, does not touch the gate. One of the four rows is repaired; open are
  `FaxControllerCancelUnitTest:278` (`logs.events()`), `OneIdAdminSettingsControllerUnitTest:822` (`getProvisionalFields()`) and
  `RemovedJspReferenceRegressionTest:171` (`PageRoutes.all()`).
- **SpotBugs in `app/mvc`**: six findings, see `mvc-left.md`.
- **SpotBugs over all classes after the last merges** was prepared but not run.
- **Coverage floors.** `scripts/coverage/floors` stores a hash of each source file; `release-verification.yml` checks them, pull requests do not. They no longer
  fit for `SessionCreationForbiddenRequestWrapper` and, among others, `BcBillingAdminPageAccess`, `BillingThirdPartyService`,
  `OnThirdPartyAddressEditViewModel`, `CheckIssueBoxBean`, `EDoc`, `EFormUtil`, `EctViewConsultationRequestsUtil`, `JsonReply`, `HrmReportDisplayRequest`,
  `HrmAdminSupport`, `PreventionManager`, `PreventionManagerImpl`, `ScheduleViewRoute`. Renew them once, when the conversion is complete.

## Next steps

1. After the push read gate, bugs and vulnerabilities; work through the four points above.
2. Three `isNotEmpty()` for S5841. For the fax test first find out whether a log entry is expected at all; if not, say that instead.
3. Run SpotBugs over all classes and compare with the artifact of the last CI run.
4. When a module converts a class that stands in one of the `*.tsv`, keep the repair: hits of a search go to the page as a value of the request, not into the
   session; what has to stay in the session is `Serializable`.
5. Decide about the message files (see the last two points below).

## Found, not changed

- Conditions that can never change since the HTTP method is declared on the handler (SpotBugs, priority 1, harmless): `DashboardManagerController:93`,
  `EchartDisplaySettingsController:108`, `LabDisplaySettingsController:92`, `ManageTemplatesController:110`. They go when these classes are converted.
- `CaseManagementEntryController.addIssues` (old, was `issueAdd`): 3474 uses `sessionFrm` although it may be null (a request without an open note ends with
  500); the stream of `caisi_issues_dx.properties` (3483) is never closed.
- `RptInitializePatientsInAbnormalRangeCDMReportController`: the line for all measuring instructions counts values, the others count patients; a share can
  exceed 100 %. `RptCheckGuideline.getValidation` has a loop that runs once.
- `FlowsheetController`, operation `getFlowsheet`: a flowsheet without a stored definition answers without `items`, and the editor page stops.
- `MsgDisplayMessagesBean.getOrderBy("")` fails for an empty `orderBy`.
- Message files: 2,309 keys stand more than once; users see the last definition. A later English text hides a translation at 17 French keys (`billing.*`) and 51
  Spanish ones (`form.bcnewborn.*`). A program could remove the definitions that never win and prove that the loaded texts stay the same.
- About 85 Portuguese keys carry the text of the key next to them, some of them misleading. `billing.batchbilling.noServicecodeErr` in Spanish speaks of the
  diagnosis code. No native speaker has read the translations changed in this pull request.
