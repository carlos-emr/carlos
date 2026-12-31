# Texts that still speak of Struts

The work: comments, test names, scripts and documents describe the application as it is with Spring MVC. The page
controllers themselves were left out, because they were being rewritten at the same time.

## State

Already in the base: the comments of the main sources outside the page controllers, of the JSPs and scripts below
`src/main/webapp`, and of the settings (two commits, 462 files).

New commits. All of them compile. On the branch the unfinished commit 4 stands between 2 and 3; it shares no file with the
others, so it can be left out.

1. `docs(web): the guide to pages begins with a page and its tests`. Finished.
   - `docs/web-pages.md` is rewritten: steps to add a page, a complete example, its tests, then the reference. What
     happens before a controller is reached stands in `docs/architecture/mvc.md`.
   - `GEMINI.md`, `docs/test/modern-test-framework-guide.md`, `docs/test/endpoint-testing-guide.md`,
     `docs/native-forms/spec/runtime.md` and `docs/spring-mvc-migration.md` follow it.
   - `src/test/java/.../app/mvc/PageControllerExampleTest.java` is the example of the guide with its tests. It replaces
     `test/examples/Struts2ActionModernTest`. **It compiles, but it has not run yet.** The code in the guide was compiled
     once in a throwaway class.
2. `docs(test): describe tests by what they check`. Finished: 119 files. A program compared each file before and after:
   only comments, display names, assertion messages and names of test methods differ. The tests themselves did not run.
3. `docs(scripts): describe the server as it answers now`. Finished: 117 files (browser checks, firewall and nginx rules,
   packaged README, notes of the scanners, one comment in `pom.xml`). A second small commit, `docs(deb): say what a failed
   page logs and shows`, belongs to it.
   - The two server configuration files differ in comment lines only. `test_nginx_front_door` (56 tests) and
     `test_nginx_kept_limits_zones` (18) pass, and of `test_host_conflicts` the class that reads the packaged README; the
     whole of it takes longer than the 35 seconds it had.
   - 58 Node test files are changed or name a changed file. 57 pass. `playwright-suite-manifest.test.js` was cut off after
     105 seconds on a busy machine, without a result: run it again.
   - The browser checks themselves need an installed server and did not run.
4. `wip: name what a test holds, and drop the tests of one old change`. 27 files, compiled, not run.
   - Variables that hold the source of a controller are called `controller`, not `action`.
   - The package `struts` below `src/test/java` is gone, with three classes `Consolidated3043…`. The same rules are held
     for every controller by `PageControllerConstructionUnitTest`, `PageControllerWiringUnitTest`,
     `ControllerStateUnitTest` and `TwoUsersAtOnceIntegrationTest`, and for the message tag of the schedule by
     `MsgNewMessageTagUnitTest`. Other branches changed the three classes: when a merge asks, delete them.

## Not finished

- **Test run for commits 1, 2 and 4**: `PageControllerExampleTest`, the 24 test classes of commit 4,
  `BillingTestNamingArchitectureTest` (reads the names of billing tests), `FormViewRoutesTest`,
  `ChartProgramContextFilterUnitTest`, `RequestBoundaryFilterOrderIntegrationTest`, `JdomRemovalPolicyUnitTest`,
  `SonarPathTraversalExclusionPolicyUnitTest` (reads `pom.xml`), and the four classes named above.
- **Documents** below `docs/` (outside the guide) that name Struts or a class `…2Action`. Not yet read one by one:
  `cds-export.md` (4 lines), `clinical-program-retirement-checks.md` (4), `native-forms/corrections-evidence.md` (4),
  `native-forms/stable-2026-differences.md`, `upgrade-2026.08-java-api.md` (2), `excelleris-pull.md` (2),
  `annotated-document-copies-design.md` (2), `static-analysis-workflows.md`, `health-tracker.md`,
  `account-access-revocation.md` (names `SelectFacility2Action`, which does not exist), `README.md` of `docs/`.
  `security/oneid-security-traceability.md` named the same class. `chartspace/design.md:95` asks for "a fresh page object"
  for each address: one object serves all requests.
- **Plans and dated reports** (`unused-*.md`, `*-audit*.md`, `fax-showdocument-implementation-plan.md`,
  `pdf-dependency-consolidation-plan.md`, `docs/ui-tests`, `docs/security/cleanroom`, `docs/archive`) are records of their
  time. Leave them.
- **`CLAUDE.md`, `.claude/` and `.github/` are not changed.** Changing them needs the owner's own word. What they need:
  - `CLAUDE.md`, section "Web Pages (Spring MVC)": 106 lines become about 25 rules with a link to `docs/web-pages.md`. The
    example, the GET/HEAD contract and direct responses are in the guide; duplicate submissions are in
    `docs/form-submission-guard.md`. Correct the lists "Page Controller Examples" and "Pages" further down as well.
  - `.github/copilot-instructions.md`, `.github/agents/carlos-backend.agent.md`,
    `.github/instructions/action-security.instructions.md`: a few lines with the link. `carlos-testing.agent.md` asks for
    a test of the wrong HTTP method, which the framework tests now cover.
  - There must be one `ExampleController` in the whole repository, the one of the guide.
- **Inside the page controllers**: about 1,400 comment lines in 560 files still say "action", "2Action", `NONE`, `SUCCESS`
  or Struts. One list per module, with file, line and text: `leftovers/<module>.tsv` (admin 175 lines, bc-commn 193,
  chart 128, demographic 142, documents 262, integration 122, on-billing 127, rx 249). Line numbers are those of commit 3.
- **Tests of page controllers**: `leftovers/controller-tests.tsv`, 62 lines in 37 files, four of them with a new wording.
  In addition about 400 local variables `action` hold a controller
  (`leftovers/controller-tests-variables-named-action.txt`).

## Next steps

1. Run the tests listed above. If they pass, commit 4 is finished as it stands.
2. The documents. Say what is so now and why. Do not replace "Struts" by "Spring MVC" mechanically: sentences about result
   names, thread safety per request and the binding of parameters to fields are mostly not true any more, so check each
   against the code. If the reason of a comment is gone, the comment goes. Documents that name addresses with `?method=`
   belong to the module that changes the address.
3. The controllers: whoever changes a class clears its comments on the way; the lists only show what is there. Do the tests
   of the controllers last, with one program for the variable `action`, when no other branch has them open.
4. Rename the browser check `consolidated-2action-di` (script, entry in `scripts/playwright-suite.json`, npm script). It
   opens the schedule, ticklers, messages, chart and preventions once, so a name like `core-pages-open` says what it does.
5. In `scripts/playwright-suite.json`, three notes: `clinical-forms-save-reopen-vascular-tracker` calls `SetupForm.do` a
   Struts route (it is the OSCAR 19 address); `admin-message-expiry-calendar` says that its last step fails, which is over
   (the fix is in); `audit-log-session` may keep `Login2Action`.
6. At the very end the patterns of `scripts/lint/check-no-struts.sh`: add the words that the lists above show, once they
   are gone. `src/test/.../HtmlPdfArchitectureUnitTest` forbids imports of Struts as well; that line is then superfluous.

Traps:
- These names are stored or used from outside and stay: `MsgWriteToEncounter2Action`, `ClientImage2Action`,
  `DashboardManager2Action`, `InsideLabUpload2Action` (audit log), `Login2Action` (the tests of `carlos-ctl` open the file by its name),
  the address `/encounter/ConsultationLookup2Action`, `.do` addresses of installed eForms, published migrations, licence
  notices that name their source, the recorded reference in `mvc/form-values.tsv`, and the file lists of the programs below
  `scripts/ci/cleanroom` (records of an earlier release).
- A user's own action, `action` of an HTML form, `ctl` actions of the firewall and the column `action` of the audit log are
  the right word.
- Tests and scripts read other files as text. After a change search `src/test` and `scripts` for the file name.
  `LoginJspMigrationRegressionTest` even reads a comment of `provider/providercontrol.jsp`.
- An apostrophe in a new text breaks a script string in single quotes: run `node --check` on changed scripts.
- `scripts/lib/server-log-baseline.tsv` names controllers with exact line numbers. Moved lines make entries unknown, which
  fails safe. On 31 December 2026 they were corrected from the code, not from a run. Correct them again when the modules
  are joined, and compare them with the first run on an installed server. The two entries for an HL7 file with a DOCTYPE
  (`upload.PhsStarHandler`, and `InsideLabUploadController` at `PhsStarHandler.parse`) no longer match: the log has only
  the type of this failure now, and an entry for that line would also explain any other failed PHS import.

## Found, not changed

- `src/main/webapp/WEB-INF/jsp/common/messages.jsp` is included nowhere and asks for attributes that nothing sets.
- `src/main/webapp/WEB-INF/jsp/casemgmt/messages.jsp` (`/casemgmt/ViewMessages`) has no link to it and can show nothing.
- `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingBC.jsp`, about line 1683: the options of "Clarification Code" have no
  visible text.
- `/select_facility` (`OneIdReturnDestination`) has no handler and no line in `mvc/page-routes.tsv`, so a user who has to
  choose a facility would get a 404 (read in the code, not tried). `PrimarySessionCompletionService.promotePendingFacilityGrant` is called by tests only.
- `calendar/oscarCalendarPopup?type=caisi`: a browser check opens it. No page was found that does.
- `tickler/TicklerData.java`: only its constants are used (`AddTicklerController`). Nothing creates it, so its
  constructors and `listTickler` are dead.
- `scripts/delegated-admin-boundaries-playwright-checks.js` lines 450-451, 472-475 and 574-575 model pages for facility
  messages that the application does not have.
- `pom.xml`, configuration of Checkstyle, about line 2361: four excluded files do not exist.
- `scripts/lint/annotate-improper-unicode.py` line 94 and `scripts/ci/check_gpl2_only_compliance.py` line 7 name classes that
  are gone.
- Names in the code that still speak of actions: `ProviderPropertyAction`, `LoginResourceAction`,
  `FormViewRoutes.resolveActionPath`, `ActionUtils` and `Action2Utils` below `integration/mcedt`.
- `app/mvc/IncidentLog.java` writes "in action <class>" into the log.
