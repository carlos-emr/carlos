# Replace ECJ with the JDK Compiler for Report Templates and Rules (#7430) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove `org.eclipse.jdt:ecj`, `net.sf.jasperreports:jasperreports-jdt` and `org.drools:drools-ecj` from the WAR and compile JasperReports templates and Drools rules with the Java runtime's own compiler (module `jdk.compiler`), with unchanged results, a start-up check that refuses a runtime without the compiler, and build guards that keep ECJ out.

**Architecture:** Today's results are pinned first by a test harness that runs CARLOS code in a child JVM behind a web-application-style class loader (classes in a directory, libraries as jars, neither on `java.class.path`), which reproduces the Tomcat failure a flat test class path hides. Rules then get an explicit KIE build class loader over a classes-only jar written at start into the servlet temporary directory; reports get an application-owned in-memory `javax.tools` compiler selected in `jasperreports.properties`. A servlet listener that runs before Spring installs the rule class path and runs a compiler self-check; only then are the three jars removed, banned in Maven and refused by a WAR check.

**Tech Stack:** Java 25, Tomcat 11, JasperReports 7.1.0, Drools/KIE 10.2.0, `javax.tools`, JUnit 5, AssertJ, Mockito, Maven enforcer 3.6.3, Python 3 `unittest`, `node:test`.

**Spec:** GitHub issue carlos-emr/carlos#7430. Read it in full before starting: `gh api repos/carlos-emr/carlos/issues/7430 --jq .body`. Its findings 1-10 are the evidence, "Recommended work" steps 1-8 are the order, and "Acceptance" is the definition of done. Line numbers below are from `origin/release/2026.08` at `4c13d85459`; the issue's are from `0306afeacb99` and differ in `pom.xml`.

## Decisions this plan takes (owner: change them before execution if you disagree)

1. **Target `release/2026.08`.** The licence work for this train (#7424, `docs/superpowers/plans/2026-12-20-release-2026.08-gpl3-header-relicense.md`) landed there; maintainers forward-merge to `release/2026.12` and `develop`.
2. **Option 1 of the issue:** keep the WAR layout (no `archiveClasses`), a KIE build class loader for rules, an in-memory compiler for reports.
3. **An import of a missing package becomes an error.** It is what the JDK compiler does; ECJ's tolerance hid a dead line. The operator check (Task 7) names such files and the release notes say so.
4. **Source level is the runtime's (Java 25).** The JDT adapter compiled expressions at Java 1.8 (`org.eclipse.jdt.core.compiler.source=1.8` in JasperReports' defaults). The bundled templates are proven by the baseline; a clinic template that uses `_` as an identifier now fails, and the operator check names it.
5. **The operator check is a command-line class in the WAR** (`ClinicCompileCheck`), run against the unpacked new package before upgrading. Rules stored in the database are not read by it (they are built, and a failure logged, at start by `PreventionDSImpl`).
6. **The start-up check stops the context.** It is not advisory like `EFormBrowserRendererStartupValidator`; it runs in a listener registered before `OscarSpringContextLoader`, because `PreventionDSImpl` builds rules in a `@PostConstruct` during Spring refresh.
7. **The start-up probe template and rule are Java text blocks**, not resource files, so the template and rule scanners and the "40 and 40" counts do not change.
8. **Rules keep `drools.dialect.java.compiler=NATIVE` for good.** The package runs on Ubuntu's `libtomcat11-java`, whose Tomcat carries its own ECJ (3.35.0, per the issue) in the common class loader for JSP. Naming the compiler stops Drools from ever choosing ECJ because it can see it; Task 8 tests that case.

## Global Constraints

- Branch: `git fetch origin release/2026.08 && git checkout -b claude/issue-7430-ecj-jdk-compiler origin/release/2026.08`, then bring this file over: `git checkout <plan-branch> -- docs/superpowers/plans/2026-12-21-ecj-to-jdk-compiler.md`. The PR targets `release/2026.08`.
- Versions stay: JasperReports `7.1.0`, Drools/KIE `10.2.0`, Java 25, Tomcat 11.
- No CARLOS class imports `org.eclipse.jdt`, `net.sf.jasperreports.jdt` or `org.drools.ecj`.
- Write the report compiler from the Javadoc of `JRAbstractJavaCompiler` and `javax.tools`; do not copy JasperReports adapter source (`JRJdk13Compiler`, `JRJdtCompiler`).
- `WEB-INF/classes` stays a directory in the WAR. Do not enable `archiveClasses`.
- Exact names and values: jar `carlos-rule-build-classes.jar`; property line `net.sf.jasperreports.compiler.java=io.github.carlos_emr.carlos.compiler.JasperInMemoryJavaCompiler`; KIE property `drools.dialect.java.compiler` = `NATIVE` (permanent, Decision 8); start-up failure text names `jdk.compiler`.
- A baseline digest or count that changes is never re-recorded. Stop, find the cause, and either fix it or explain the difference in the PR (the issue's acceptance asks for every difference to be explained). `carlos.compilerBaseline.update` is used in Task 1 only.
- Baseline facts from the issue, pinned by Task 1: 40 bundled rule files with 456 rules (`tracker.drl` has 0); 154 generated rule documents with 299 rules from `src/test/resources/flowsheet/shipped-rule-text.golden.txt`; the `diabetesQueensFlowsheet.xml A1C target` document colours 9.5 `HIGH`, 5.0 nothing, 1.5 `HIGH`; 40 bundled templates (29 `.jrxml`, 11 `.xml`); 7 need parameters to fill: `oscar/oscarDemographic/SexualHealthClinicLabel.xml`, `label.xml` (root), `label-appt.xml`, and `oscar/oscarBilling/ca/bc/reports/pdf_rep_{account_rec,invoice,rej,wo}.jrxml`; 120 compiles of one template on 8 threads.
- New files carry the short header used by `FormXmlArchiveStartupValidator.java` (`SPDX-License-Identifier: GPL-3.0-or-later`, `Copyright (C) 2026 CARLOS Contributors`); `python3 scripts/legal/relicense_gpl3_headers.py --check` passes.
- No PHI in logs or messages. Compiler messages carry template expressions and file names only; fixtures use `FAKE` values.
- Tests: JUnit 5 + AssertJ, `should<Action>_<context>` names (one underscore), tags `unit` or `integration` plus `compiler`, and `drools`/`jasper` where they apply.
- Every `@SuppressFBWarnings` has an adjacent `//` comment with the same reason.
- Focused test command: `mvn -B -ntp -q test -Dtest='<Classes>' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`.
- Commits: Conventional Commits, `git commit -s`, ending with the session's `Co-Authored-By` and `Claude-Session` lines.

## Review Focus

1. **A clinic template or rule file the JDK compiler rejects** (missing-package import, `_` identifier): the print path and the operator check name the template or file and give the compiler's reason, never a bare stack trace or a blank PDF. Tests: Task 4 `shouldRejectImportOfMissingPackage_withPackageNamedInMessage`, Task 7 `shouldNameFileAndCompilerReason_whenTemplateImportsMissingPackage`.
2. **An expression that compiles to more than one class** (an anonymous class) fills correctly instead of failing with `NoClassDefFoundError` at fill time. Test: Task 4 `shouldLoadEveryGeneratedClass_whenExpressionDeclaresAnonymousClass`.
3. **A JasperReports context of CARLOS's own** (the Rourke reports' `SimpleJasperReportsContext`) still selects the in-memory compiler from `jasperreports.properties`. Test: Task 4 `shouldUseApplicationCompiler_forChildReportContext`.
4. **A deployment where `WEB-INF/classes` is not a directory or the work directory cannot be written** stops start-up with a message naming the path, not a later rule failure. Tests: Task 6 `shouldStopStartup_whenWebInfClassesIsNotADirectory`, `shouldStopStartup_whenWorkDirectoryIsNotWritable`.
5. **Many compiles over a server's life** do not leak file handles and do not leave temporary files. Tests: Task 4 `shouldNotGrowOpenFileCount_whenCompilingRepeatedly`, `shouldWriteNoFile_whenCompiling`; Task 3 `shouldReplaceAndClosePreviousLoader_whenInstalledTwice`.

---

## File Structure

| File | Responsibility | Task |
|---|---|---|
| `pom.xml` | `build-classpath` execution for the harness; later the removal, exclusion and ban | 1, 8 |
| `src/test/java/io/github/carlos_emr/carlos/compiler/webapp/WebappClassLoaderHarness.java` | Forks the child JVM, parses its report and class-load log | 1 |
| `src/test/java/io/github/carlos_emr/carlos/compiler/webapp/WebappLauncher.java` | Child `main`: builds the `webapp` `URLClassLoader` and runs a probe inside it | 1 |
| `src/test/java/io/github/carlos_emr/carlos/compiler/webapp/CompileBaselineProbe.java` | Runs inside the child: rules, generated rules, A1C, templates, concurrency | 1, 3, 6 |
| `src/test/java/io/github/carlos_emr/carlos/compiler/webapp/FilledPageDigest.java` | Canonical digest of a `JasperPrint`, clock-dependent text masked | 1 |
| `src/test/java/io/github/carlos_emr/carlos/compiler/WebappCompileBaselineIntegrationTest.java` | Asserts the child's results against the committed baseline | 1, 3, 4, 8 |
| `src/test/resources/compiler/template-fill-fixtures.json` | The 40 template paths, and typed FAKE parameters for the 7 | 1 |
| `src/test/resources/compiler/webapp-compile-baseline.json` | Today's results, written once in Task 1 | 1 |
| `src/test/java/io/github/carlos_emr/carlos/commn/printing/BundledJasperTemplateImportUnitTest.java` | Every template import resolves under the JDK compiler | 2 |
| `src/main/java/io/github/carlos_emr/carlos/drools/RuleBuildClassPath.java` | Writes the classes-only jar and holds the build class loader | 3 |
| `src/main/java/io/github/carlos_emr/carlos/drools/DroolsHelper.java` | Uses the build class loader when one is installed | 3, 8 |
| `src/main/java/io/github/carlos_emr/carlos/compiler/JasperInMemoryJavaCompiler.java` | JasperReports Java compiler over `javax.tools`, in memory | 4 |
| `src/main/java/io/github/carlos_emr/carlos/compiler/package-info.java` | Package ownership and why it exists | 4 |
| `src/main/resources/jasperreports.properties` | Selects the compiler | 4 |
| `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/MSP/CreateBillingReport2Action.java` | Loses the compile-class-path block | 5 |
| `src/main/java/io/github/carlos_emr/carlos/compiler/RuntimeCompilerProbe.java` | Fact and template hook for the self-check | 6 |
| `src/main/java/io/github/carlos_emr/carlos/compiler/RuntimeCompilerStartupValidator.java` | Compiler present; probe rule fires; probe template fills | 6 |
| `src/main/java/io/github/carlos_emr/carlos/compiler/RuntimeCompilerStartupListener.java` | Installs the rule class path, runs the validator, closes on stop | 6 |
| `src/main/webapp/WEB-INF/web.xml` | Registers the listener after `login.Startup`, before `OscarSpringContextLoader` | 6 |
| `debian/assets/bin/carlos-emr-tomcat` | Refuses a Java 25 runtime without `jdk.compiler` | 6 |
| `src/main/java/io/github/carlos_emr/carlos/compiler/ClinicCompileCheck.java` | Operator command: compile clinic templates and rule files | 7 |
| `debian/check-war-no-eclipse-compiler.py`, `debian/rules` | Refuses a WAR with ECJ classes or the three jars | 8 |
| `docs/runtime-java-compiler.md` and the documents of Task 9 | Operator and developer documentation | 9 |

---

### Task 1: Pin today's results behind a web-application class loader

**Files:**
- Modify: `pom.xml` (the `maven-dependency-plugin` 3.11.0 declaration at line 2180 gets an execution)
- Create: the four `compiler/webapp/*` test classes, `WebappCompileBaselineIntegrationTest.java`, `template-fill-fixtures.json`, `webapp-compile-baseline.json` (see File Structure)

**Interfaces:**
- Produces:
  - `record WebappClassLoaderHarness.Options(boolean excludeEcj, List<Path> extraCommonJars, List<String> extraJvmArgs, String probeClass)`; `static ProbeRun run(Options options)`; `record ProbeRun(int exitCode, JsonNode report, List<String> loadedClassNames, String stderr)`.
  - Child command line: `<java.home>/bin/java -Xlog:class+load=info:file=<run>/classload.log -Djava.io.tmpdir=<run>/tmp -Duser.timezone=UTC -Duser.language=en -Duser.country=CA -Djava.awt.headless=true <extraJvmArgs> -cp <run>/bootstrap.jar io.github.carlos_emr.carlos.compiler.webapp.WebappLauncher --common target/webapp-provided-classpath.txt [--common-jar <jar>]... --classes target/classes --classes target/test-classes --libs target/webapp-runtime-classpath.txt [--exclude-ecj] --work <run>/work --report <run>/report.json --probe <probeClass>`. `bootstrap.jar` holds only `WebappLauncher.class`, copied from `target/test-classes`.
  - `WebappLauncher` builds two loaders, as Tomcat does: `new URLClassLoader("common", <provided jars and --common-jar jars>, ClassLoader.getPlatformClassLoader())`, then `new URLClassLoader("webapp", <the two directories and the listed jars>, common)` (with `--exclude-ecj`, it drops file names matching `^(ecj|jasperreports-jdt|drools-ecj)-.*\.jar$` from the webapp list). It sets the webapp loader as the thread context loader and calls the probe's `public static void run(Path work, Path report)` reflectively; any throwable prints to stderr and exits 3. Every probe class of this plan has that signature.
  - Report JSON keys: `javaClassPath`; `ruleFiles` (path → `{"rules": n}` or `{"error": "..."}`); `generatedDocuments` (document name → `{"rules": n}` or `{"error"}`); `a1c` (`"9.5"`, `"5.0"`, `"1.5"` → colour or `null`); `templates` (path → `{"pages", "masked", "digest", "compilerClass"}` or `{"error"}`); `concurrency` (`{"attempts", "succeeded", "leftoverTempFiles"}`).

- [ ] **Step 1: Add the class-path files.** In `pom.xml` give `maven-dependency-plugin` two executions of goal `build-classpath` in phase `generate-test-resources`: `webapp-runtime-classpath` (`includeScope=runtime`, `outputFile=${project.build.directory}/webapp-runtime-classpath.txt`, the WAR's `WEB-INF/lib`) and `webapp-provided-classpath` (`includeScope=provided`, `outputFile=${project.build.directory}/webapp-provided-classpath.txt`, what Tomcat's own `lib/` supplies). Run `mvn -B -ntp -q generate-test-resources` and check the runtime file lists `ecj-3.21.0.jar`, `jasperreports-jdt-7.1.0.jar`, `drools-ecj-10.2.0.jar` and no `junit` jar, and the provided file lists the servlet API jar. Run `mvn se.vandmo:dependency-lock-maven-plugin:check`: expected PASS (a plugin execution does not change the lock).

- [ ] **Step 2: Write the fixture.** `template-fill-fixtures.json` lists the 40 template resource paths (the 29 `.jrxml` under `src/main/resources` and the 11 `.xml` files whose root is `<jasperReport`) and, for the 7 of Global Constraints, a parameter map: name → `{"type": ..., "value": ...}` with types `string`, `integer`, `bigdecimal`, `date` (ISO), `boolean`, `jasperReport` (a resource path to compile and pass, as `PatientEndYearStatementService` passes `SUBREPORT`). Read each template's `<parameter>` declarations and its Java call site for the values a real print passes; use FAKE names and numbers.

- [ ] **Step 3: Write the probe and the digest.** `CompileBaselineProbe.run` does, in the child:
  - Rule files: every `*.drl` under `target/classes` (40), text read as UTF-8, built with `DroolsHelper.createKieBaseFromDrl`; rule count = sum of `getRules().size()` over `getKiePackages()`.
  - Generated rules: split the golden file on `## ` headers, group sections by header with the trailing ` <n>` removed (154 groups), and build each group with `new RuleBaseCreator().getRuleBase(groupName, sectionTexts)`; record rule counts.
  - A1C: insert one `MeasurementDSHelper` fact per value into a session of the `diabetesQueensFlowsheet.xml A1C target` group, fire, record the indication colour. Build the fact the way `DrlCompilationIntegrationTest#shouldFlagBloodPressureAboveBothTargets_asHighOne` does.
  - Templates: for each fixture path, `JRXmlLoader.load` the resource into a `JasperDesign`, collect the UUIDs of text fields whose expression is clock-dependent, `JasperCompileManager.compileReport(design)`, fill with the fixture parameters and `new JREmptyDataSource()`, and record `report.getCompilerClass()` and `FilledPageDigest.of(print, clockUuids)`. An expression is clock-dependent if it matches `new\s+(java\.util\.)?Date\s*\(\s*\)|Calendar\.getInstance|System\.currentTimeMillis|\bnow\s*\(` or refers (`$V{x}`, `$P{x}`) to a variable or parameter whose own expression is clock-dependent (repeat until nothing changes).
  - `FilledPageDigest.of(JasperPrint, Set<UUID>)`: SHA-256 over lines `pages=<n>`, then per page and element in order `<simple class name>|x|y|width|height|<text>`, where `<text>` is `JRPrintText.getFullText()` or `<masked>` when the element's `getUUID()` is in the set; `masked` = number of masked elements.
  - Concurrency: compile `oscar/oscarDemographic/Addresslabel.xml` 120 times on a fixed pool of 8 threads; record successes and the number of entries left in `java.io.tmpdir`.

- [ ] **Step 4: Write the tests.** `WebappCompileBaselineIntegrationTest` (`@Tag("integration") @Tag("compiler")`) runs the child once per class (`excludeEcj=false`, probe `CompileBaselineProbe`) and asserts:
  - `shouldRunChildBehindWebappClassLoader_withoutCarlosClassesOnJavaClassPath`: exit 0; `javaClassPath` has one entry, `bootstrap.jar`.
  - `shouldBuildEveryBundledRuleFile_withBaselineRuleCounts`: 40 entries, none with `error`, per-file counts equal the baseline, total 456.
  - `shouldBuildEveryGeneratedRuleDocument_withBaselineRuleCounts`: 154 entries, no error, total 299.
  - `shouldColourA1cSamples_asBaseline`: `{"9.5": "HIGH", "5.0": null, "1.5": "HIGH"}`.
  - `shouldFillEveryBundledTemplate_withBaselineDigests`: 40 entries, no error; `pages`, `masked` and `digest` equal the baseline for each.
  - `shouldCompileOneTemplateFromManyThreads_withoutFailureOrTempFiles`: `{"attempts": 120, "succeeded": 120, "leftoverTempFiles": 0}`.
  When the system property `carlos.compilerBaseline.update=true` is set, the class writes `webapp-compile-baseline.json` from the run instead of comparing (the same switch style as `carlos.golden.update` in `ShippedFlowsheetRuleTextGoldenUnitTest`). This switch is used in this task only.

- [ ] **Step 5: Record and check the baseline.** Run the class once with `-Dcarlos.compilerBaseline.update=true`, then again without it. Expected: PASS, and the baseline holds 40 rule files (456 rules), 154 documents (299 rules) and 40 templates. Run it a third time with `-Duser.timezone` changed in `extraJvmArgs` to `Pacific/Kiritimati`: expected PASS (masked clock fields make the digests time-independent).

- [ ] **Step 6: Prove the harness reproduces Tomcat.** Run the probe once with `excludeEcj=true` (a throwaway call, not a committed test). Expected, as in finding 3: 1 rule file built (`tracker.drl`), 39 failing with "package ... does not exist", 0 templates compiled. Put the three numbers in the commit message. If the numbers differ, stop: the harness is not reproducing Tomcat.

- [ ] **Step 7: Commit.** `git add pom.xml src/test/java/io/github/carlos_emr/carlos/compiler src/test/resources/compiler && git commit -s -m "test(compiler): pin rule and template results behind a webapp class loader (#7430)"`

### Task 2: Remove the stale `net.sf.jasperreports.engine.images` import

**Files:**
- Modify: `src/main/resources/oscar/oscarBilling/ca/on/reports/end_year_statement_report.jrxml` (line 10), `src/test/resources/jasper-5692-baseline/end_year_statement_report.jrxml` (line 10)
- Create: `src/test/java/io/github/carlos_emr/carlos/commn/printing/BundledJasperTemplateImportUnitTest.java`

- [ ] **Step 1: Write the failing test.** `shouldResolveEveryImport_inBundledTemplates` (`@Tag("unit") @Tag("jasper")`): for every template under `src/main/resources` and `src/test/resources/jasper-5692-baseline`, compile one source `import <value>; final class ImportProbe {}` per `<import>` value with `ToolProvider.getSystemJavaCompiler()` and the test JVM's class path. Assert no ERROR diagnostic; the failure message lists `file: import`.
- [ ] **Step 2: Run it.** Expected: FAIL with the two `end_year_statement_report.jrxml` files and `net.sf.jasperreports.engine.images.*`.
- [ ] **Step 3: Delete line 10 in both files.**
- [ ] **Step 4: Run it and the end-of-year tests.** `-Dtest='BundledJasperTemplateImportUnitTest,PatientEndYearStatement*Test,WebappCompileBaselineIntegrationTest'`. Expected: PASS, baseline digests unchanged.
- [ ] **Step 5: Commit.** `fix(reports): drop the import of a package JasperReports 7 no longer has (#7430)`

### Task 3: Rules: an explicit KIE build class loader

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/drools/RuleBuildClassPath.java`, `src/test/java/io/github/carlos_emr/carlos/drools/RuleBuildClassPathUnitTest.java`
- Modify: `src/main/java/io/github/carlos_emr/carlos/drools/DroolsHelper.java` (`createKieBaseFromDrl`, lines 245-301), `CompileBaselineProbe.java`, `WebappCompileBaselineIntegrationTest.java`

**Interfaces:**
- Produces:
  - `public static synchronized Path RuleBuildClassPath.install(Path classesDirectory, Path workDirectory, ClassLoader parent) throws IOException`: writes every `*.class` under `classesDirectory`, with a directory entry for every parent folder, to `workDirectory/carlos-rule-build-classes.jar` (written to a temporary name, then moved over the old one), creates `new URLClassLoader("carlos-rule-build", new URL[] {jar}, parent)`, closes any previous loader, logs file count, size and milliseconds at INFO, returns the jar path.
  - `public static Optional<ClassLoader> RuleBuildClassPath.buildClassLoader()`: empty until installed and after `close()`.
  - `public static synchronized void RuleBuildClassPath.close()`: closes the loader, deletes the jar; idempotent.
  - `DroolsHelper.createKieBaseFromDrl` keeps its signature. When a loader is installed it calls `ks.newKieBuilder(kfs, loader)` and `ks.newKieContainer(releaseId, loader)`; otherwise today's calls. It always writes a kmodule with `ks.newKieModuleModel().setConfigurationProperty("drools.dialect.java.compiler", "NATIVE")` via `kfs.writeKModuleXML(...)`.

- [ ] **Step 1: Write the failing unit tests** in `RuleBuildClassPathUnitTest` (`@Tag("unit") @Tag("drools") @Tag("compiler")`), each with `@TempDir` and `RuleBuildClassPath.close()` in `@AfterEach`:
  - `shouldWriteEveryClassWithDirectoryEntries_whenInstalled`: classes dir holds `a/b/C.class` and `a/b/notes.txt`; the jar's entries are exactly `a/`, `a/b/`, `a/b/C.class`.
  - `shouldDefineApplicationClassesInParent_whenLoadedThroughBuildLoader`: copy `RuleBuildClassPath.class` into the classes dir under its package path, install with the test class's loader as parent; `buildClassLoader().get().loadClass(RuleBuildClassPath.class.getName()).getClassLoader()` is the parent.
  - `shouldReplaceAndClosePreviousLoader_whenInstalledTwice`: install twice; the first loader's `getResource("a/b/C.class")` is `null` after the second install; one jar remains in the work dir.
  - `shouldFailInstall_whenWorkDirectoryIsAFile`: `IOException`, and `buildClassLoader()` stays empty.
  - `shouldReturnEmpty_whenClosed`.
- [ ] **Step 2: Run them.** Expected: compile FAIL (no `RuleBuildClassPath`).
- [ ] **Step 3: Implement `RuleBuildClassPath` and the `DroolsHelper` change.** Writes use `PathValidationUtils.validateExistingPath` for each source file against `classesDirectory`; suppress SpotBugs path warnings per-site only with the comment convention.
- [ ] **Step 4: Make the probe deploy like the server.** `CompileBaselineProbe.run` first calls `RuleBuildClassPath.install(Path.of("target/classes"), work, Thread.currentThread().getContextClassLoader())` (replaced by the listener's entry point in Task 6).
- [ ] **Step 5: Add the no-ECJ rule tests.** In `WebappCompileBaselineIntegrationTest`, run the child a second time with `excludeEcj=true` and add:
  - `shouldBuildEveryBundledRuleFile_withoutEcjJars`, `shouldBuildEveryGeneratedRuleDocument_withoutEcjJars`, `shouldColourA1cSamples_withoutEcjJars`: the same baseline assertions on the second run.
  - `shouldLoadNoDroolsEcjClass_whenEcjJarsPresent`: on the first run, no loaded class name starts with `org.drools.ecj.`.
- [ ] **Step 6: Run** `-Dtest='RuleBuildClassPathUnitTest,DroolsHelperUnitTest,DrlCompilationIntegrationTest,RuleBaseCreatorUnitTest,WebappCompileBaselineIntegrationTest'` and every `@Tag("drools")` test (`mvn -B -ntp -q test -Dgroups=drools`). Expected: PASS, except the template tests of the no-ECJ run, which do not exist yet. If `shouldLoadNoDroolsEcjClass_whenEcjJarsPresent` fails, KIE did not honour the kmodule property: set the system property `drools.dialect.java.compiler=NATIVE` in `RuleBuildClassPath.install` instead, note it in the commit message, and rerun.
- [ ] **Step 7: Commit.** `feat(drools): build rules with the JDK compiler through a classes-only build class path (#7430)`

### Task 4: Reports: an application-owned in-memory compiler

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/compiler/JasperInMemoryJavaCompiler.java`, `.../compiler/package-info.java`, `src/test/java/io/github/carlos_emr/carlos/compiler/JasperInMemoryJavaCompilerUnitTest.java`
- Modify: `src/main/resources/jasperreports.properties`, `WebappCompileBaselineIntegrationTest.java`

**Interfaces:**
- Produces: `public class JasperInMemoryJavaCompiler extends net.sf.jasperreports.engine.design.JRAbstractJavaCompiler`:
  - `public JasperInMemoryJavaCompiler(JasperReportsContext context)` calls `super(context, false)` (no source files). JasperReports instantiates this by reflection, also when it loads a compiled report whose `getCompilerClass()` names it.
  - `JasperInMemoryJavaCompiler(JasperReportsContext context, Supplier<JavaCompiler> systemCompiler)` (package-private, for tests).
  - `protected String compileUnits(JRCompilationUnit[] units, String classpath, File tempDirFile) throws JRException`: ignores both `classpath` and `tempDirFile`; compiles every unit's `getSourceCode()` as a source named after `getCompileName()` in one `javax.tools` task with `-proc:none -encoding UTF-8 -nowarn -g`, class path `compileClassPath(JasperInMemoryJavaCompiler.class.getClassLoader())`, output captured in memory; sets each unit's compile data to `new CompiledClasses(map)` holding the unit's class and its nested classes (`<name>$...`); returns `null`, or one line per ERROR diagnostic `<source name> line <n>: <message>`. Closes the file manager in `finally`. A `null` system compiler throws `JRException` with "the Java compiler (module jdk.compiler) is not available in this Java runtime".
  - `protected void checkLanguage(String language)`: accepts `java` only.
  - `protected JRCompilationSourceCode generateSourceCode(JRSourceCompileTask task)`: `JRClassGenerator.generateClass(task)`.
  - `protected String getSourceFileName(String unitName)`: `unitName + ".java"`.
  - `static List<Path> compileClassPath(ClassLoader loader)`: `file:` URLs of every `URLClassLoader` from `loader` up its parents, then the entries of `java.class.path`, de-duplicated, in that order.

- [ ] **Step 1: Write the failing unit tests** (`@Tag("unit") @Tag("jasper") @Tag("compiler")`), each on a small inline JRXML whose text field calls a public static method of the test class, filled with `new JREmptyDataSource()`:
  - `shouldBeSelectedForJava_byBundledJasperReportsProperties`: `JasperCompileManager.compileReport(...).getCompilerClass()` equals `JasperInMemoryJavaCompiler.class.getName()`.
  - `shouldFillTextFromApplicationClass_whenCompiledInMemory`: the printed text equals the method's return value.
  - `shouldUseApplicationCompiler_forChildReportContext`: the same through `JasperCompileManager.getInstance(new SimpleJasperReportsContext())`.
  - `shouldNameTemplateAndCompilerMessage_whenExpressionDoesNotCompile`: report name `FAKE_BrokenTemplate`, expression `undefinedSymbol`; the `JRException` message contains `FAKE_BrokenTemplate` and `cannot find symbol`.
  - `shouldRejectImportOfMissingPackage_withPackageNamedInMessage`: `<import>net.sf.jasperreports.engine.images.*</import>`; the message contains `net.sf.jasperreports.engine.images` and `does not exist`.
  - `shouldLoadEveryGeneratedClass_whenExpressionDeclaresAnonymousClass`: expression `new java.util.function.Supplier<String>() { public String get() { return "FAKE-ANON"; } }.get()` prints `FAKE-ANON`.
  - `shouldWriteNoFile_whenCompiling`: a `SimpleJasperReportsContext` with `net.sf.jasperreports.compiler.temp.dir` set to an empty `@TempDir` (leave `net.sf.jasperreports.compiler.keep.java.file` unset: when it is `true`, `JRAbstractCompiler` itself writes the source there); the directory is still empty after a compile. JasperReports' stock JDK adapter fails this test, because it writes sources to that directory, by default the process's working directory. The child run's `leftoverTempFiles` covers `java.io.tmpdir`.
  - `shouldCompileOneTemplateFromManyThreads_withoutFailure`: 120 compiles on 8 threads, 120 succeed.
  - `shouldNotGrowOpenFileCount_whenCompilingRepeatedly`: assume `/proc/self/fd` exists; after 50 compiles the entry count is at most 10 above the count before.
  - `shouldNameJdkCompilerModule_whenSystemCompilerMissing`: the package-private constructor with `() -> null`; the message contains `jdk.compiler`.
  - `shouldListUrlClassLoaderEntriesThenJavaClassPath_withoutDuplicates`: a `URLClassLoader` over two temp jars, one also on a stubbed `java.class.path` (restore it in `finally`); the result is the two jars once, loader entries first.
- [ ] **Step 2: Run them.** Expected: compile FAIL.
- [ ] **Step 3: Implement the class and `package-info.java`**, and add to `jasperreports.properties` a comment (why: ECJ licence, #7430; in memory; class path from the web application class loader; `jasper.reports.compile.class.path` and `net.sf.jasperreports.compiler.classpath` are ignored) and the property line of Global Constraints.
- [ ] **Step 4: Run the unit tests.** Expected: PASS.
- [ ] **Step 5: Add the no-ECJ template tests** to `WebappCompileBaselineIntegrationTest`: `shouldFillEveryBundledTemplate_withoutEcjJars` and `shouldCompileOneTemplateFromManyThreads_withoutEcjJars` (baseline assertions on the second run, and every `compilerClass` is `JasperInMemoryJavaCompiler`), and `shouldLoadNoEclipseCompilerClass_whenEcjJarsPresent` (first run: no loaded class starts with `org.eclipse.jdt.`, `net.sf.jasperreports.jdt.` or `org.drools.ecj.`).
- [ ] **Step 6: Run** the baseline class and every Jasper test: `-Dtest='JasperInMemoryJavaCompilerUnitTest,WebappCompileBaselineIntegrationTest,*Jasper*Test,*Template*Test,*Label*Test,ClinicalFormJasperRenderingUnitTest,BcPdfTemplatesUnitTest,PatientEndYearStatement*Test,PayRefSummaryUnitTest,BcRemittancePdfMalformedAmountUnitTest,AppointmentReceiptTemplateUnitTest,ReferralLabelUnitTest'`, then `bash scripts/check-report-fonts.sh`. Expected: PASS; baseline digests unchanged.
- [ ] **Step 7: Commit.** `feat(reports): compile report expressions in memory with the JDK compiler (#7430)`

### Task 5: Remove the legacy compile-class-path block from the BC billing report

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/MSP/CreateBillingReport2Action.java` (lines 104-109: the `jasper.reports.compile.class.path` block)
- Create: `src/test/java/io/github/carlos_emr/carlos/compiler/JasperCompileClassPathPropertyUnitTest.java`

- [ ] **Step 1: Write the failing test.** `shouldNotSetLegacyJasperCompileClassPath_inAnyMainSource` (`@Tag("unit") @Tag("compiler")`): no file under `src/main/java` contains the string `jasper.reports.compile.class.path`; the message names each file. The class Javadoc says why: JasperReports reads the property once per JVM, so whichever report ran first decided every later compile (finding 3), and the in-memory compiler ignores it.
- [ ] **Step 2: Run it.** Expected: FAIL naming `CreateBillingReport2Action.java`.
- [ ] **Step 3: Delete the block** (keep the `java.awt.headless` lines and the `getServletContextName()` call only if something reads its result; it does not, so delete that line too).
- [ ] **Step 4: Run** `-Dtest='JasperCompileClassPathPropertyUnitTest,LabAndReceiptPatientUnitTest,BcPdfTemplatesUnitTest,BcRemittancePdfMalformedAmountUnitTest'`. Expected: PASS.
- [ ] **Step 5: Commit** on its own: `refactor(billing-bc): stop setting the JVM-wide Jasper compile class path (#7430)`

### Task 6: Start-up check and launcher module check

**Files:**
- Create: `RuntimeCompilerProbe.java`, `RuntimeCompilerStartupValidator.java`, `RuntimeCompilerStartupListener.java` (all in `src/main/java/io/github/carlos_emr/carlos/compiler/`); tests `RuntimeCompilerStartupValidatorUnitTest.java`, `RuntimeCompilerStartupListenerUnitTest.java`, `RuntimeCompilerStartupIntegrationTest.java`, `RuntimeCompilerWebXmlUnitTest.java` (all in `src/test/java/io/github/carlos_emr/carlos/compiler/`)
- Modify: `src/main/webapp/WEB-INF/web.xml` (after the `login.Startup` listener at line 498), `CompileBaselineProbe.java`, `debian/assets/bin/carlos-emr-tomcat` (lines 44-72), `scripts/debian-build.test.js` (fixtures at lines 90, 303, 385, 426, and a new test), `debian/assets/tests/test_catalina_base_boundaries.py` (fixture at line 859)

**Interfaces:**
- Consumes: `RuleBuildClassPath.install/close` (Task 3); `JasperInMemoryJavaCompiler` through `jasperreports.properties` (Task 4).
- Produces:
  - `public final class RuntimeCompilerProbe` with `public static final String TEMPLATE_TEXT = "CARLOS runtime compiler probe"`, `public static String templateText()`, and a mutable `int stage` with `getStage()`/`setStage(int)`.
  - `public static void RuntimeCompilerStartupValidator.verify()` and package-private `static void verify(Supplier<JavaCompiler> systemCompiler)`: the system compiler is non-null; a text-block DRL importing `RuntimeCompilerProbe` (`when p : RuntimeCompilerProbe(stage == 0) then p.setStage(1)`) built by `DroolsHelper.createKieBaseFromDrl` fires and leaves `stage == 1`; a text-block JRXML whose text field is `io.github.carlos_emr.carlos.compiler.RuntimeCompilerProbe.templateText()` compiles with `JasperCompileManager.compileReport` and fills to `TEMPLATE_TEXT`. Any failure throws `IllegalStateException` whose message starts `CARLOS cannot compile report templates and decision-support rules:` and, when the compiler is missing, says: `this Java runtime does not include the module jdk.compiler. Run CARLOS on a full Java 25 runtime (openjdk-25-jre-headless or a JDK).`
  - `public class RuntimeCompilerStartupListener implements ServletContextListener`: `contextInitialized` resolves `getRealPath("/WEB-INF/classes")` and the `ServletContext.TEMPDIR` attribute, calls `start(classes, work, servletContext.getClassLoader())`, logs the message at ERROR and rethrows on failure; `contextDestroyed` calls `RuleBuildClassPath.close()`. `static void start(Path classesDirectory, Path workDirectory, ClassLoader webappClassLoader)` checks both paths (not a directory → `IllegalStateException` naming `WEB-INF/classes` and saying the WAR must be deployed unpacked; work directory not writable → naming it), installs the rule class path, and calls `RuntimeCompilerStartupValidator.verify()`.

- [ ] **Step 1: Write the failing Java tests.**
  - `RuntimeCompilerStartupValidatorUnitTest` (`unit`, `compiler`): `shouldPass_whenCompilerAndProbesWork`; `shouldNameJdkCompilerModule_whenSystemCompilerMissing` (message contains `jdk.compiler`).
  - `RuntimeCompilerStartupListenerUnitTest` (`unit`, `compiler`, Mockito `ServletContext`): `shouldStopStartup_whenWebInfClassesIsNotADirectory` (`getRealPath` returns `null`; message contains `WEB-INF/classes` and `unpacked`); `shouldStopStartup_whenWorkDirectoryIsNotWritable` (`TEMPDIR` is a regular file; message contains its path); `shouldCloseRuleBuildClassPath_whenContextDestroyed`.
  - `RuntimeCompilerWebXmlUnitTest` (`unit`, `compiler`): `shouldRegisterRuntimeCompilerListener_beforeSpringContextLoader`: in `web.xml` listener order, the new listener comes after `io.github.carlos_emr.carlos.login.Startup` and before `io.github.carlos_emr.carlos.commn.web.OscarSpringContextLoader`.
  - `RuntimeCompilerStartupIntegrationTest` (`integration`, `compiler`), using the Task 1 harness with a probe class `StartupProbe` (in `compiler/webapp`) that calls `RuntimeCompilerStartupListener.start(target/classes, work, contextLoader)`: `shouldPassStartupCheck_behindWebappClassLoader` (exit 0); `shouldRefuseToStart_whenRuntimeLacksJdkCompiler` (`extraJvmArgs` = `--limit-modules` with every system module whose transitive `requires` does not reach `jdk.compiler`, computed with `ModuleFinder.ofSystem()`; exit 3 and stderr contains `jdk.compiler`).
- [ ] **Step 2: Run them.** Expected: compile FAIL.
- [ ] **Step 3: Implement** the three classes and register the listener in `web.xml` with a comment: before Spring, because `PreventionDSImpl` builds rules in `@PostConstruct`. Change `CompileBaselineProbe` to call `RuntimeCompilerStartupListener.start(...)` instead of `RuleBuildClassPath.install(...)`.
- [ ] **Step 4: Run** the four classes and `WebappCompileBaselineIntegrationTest`. Expected: PASS.
- [ ] **Step 5: Write the failing launcher test.** In `scripts/debian-build.test.js` add `launcher refuses a Java 25 runtime without the jdk.compiler module`: the fixture of the first test with `jdk/release` = `JAVA_VERSION="25"\nMODULES="java.base java.sql"\n`; expect exit 1 and stderr containing `jdk.compiler`. Change the other fixtures (lines 90, 303, 385, 426, and `test_catalina_base_boundaries.py:859`) to include `MODULES="java.base jdk.compiler"`. Run `node --test scripts/debian-build.test.js`: expected FAIL on the new test only.
- [ ] **Step 6: Implement the launcher check.** Add `has_jdk_compiler() { grep -q '^MODULES=.*\bjdk\.compiler\b' "$1/release" 2>/dev/null; }`; a candidate qualifies only if `is_java_25` and `has_jdk_compiler`. For `JAVA_HOME` that is Java 25 without the module print `carlos-emr: JAVA_HOME (${JAVA_HOME}) has no jdk.compiler module, which CARLOS needs to compile report templates and rules; ignoring it`; when nothing qualifies print `carlos-emr: no Java 25 runtime with the jdk.compiler module found. Install openjdk-25-jre-headless.`
- [ ] **Step 7: Run** `node --test scripts/debian-build.test.js` and `(cd debian/assets && python3 -m unittest tests.test_catalina_base_boundaries)`. Expected: PASS.
- [ ] **Step 8: Commit.** `feat(startup): refuse to start without the Java compiler module (#7430)`

### Task 7: Operator check for clinic templates and rule files

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/compiler/ClinicCompileCheck.java`, `src/test/java/io/github/carlos_emr/carlos/compiler/ClinicCompileCheckUnitTest.java`

**Interfaces:**
- Consumes: `DroolsHelper.createKieBaseFromDrl`, `JasperCompileManager.compileReport(InputStream)` (which selects the Task 4 compiler).
- Produces: `public static void main(String[] args)` → `System.exit(run(List.of(args), System.out, System.err))`; `static int run(List<String> paths, PrintStream out, PrintStream err)`: each argument is a file or a directory walked recursively in sorted order, resolved with `PathValidationUtils.resolveTrustedPath`; `*.drl` builds as a rule file; `*.jrxml`, and `*.xml` whose root element is `jasperReport`, compile as templates; anything else is skipped. Prints `OK <path>` or `FAILED <path>: <reason>` (reason lines indented by two spaces), then `<n> compiled, <m> failed, <k> skipped`. Exit 0 when nothing failed, 1 when something failed, 2 for no arguments or a missing path (message on `err`).

- [ ] **Step 1: Write the failing tests** (`unit`, `compiler`, FAKE files in `@TempDir`): `shouldReportOk_forValidTemplateAndRuleFile` (exit 0, two `OK` lines, `2 compiled, 0 failed, 0 skipped`); `shouldNameFileAndCompilerReason_whenTemplateImportsMissingPackage` (exit 1; the `FAILED` line names the file and contains `does not exist`); `shouldNameFileAndReason_whenRuleFileDoesNotCompile` (exit 1); `shouldSkipXmlThatIsNotATemplate_whenWalkingDirectory` (`0 compiled, 0 failed, 1 skipped`); `shouldExitTwo_whenPathIsMissing`.
- [ ] **Step 2: Run them.** Expected: compile FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run them.** Expected: PASS.
- [ ] **Step 5: Try it on the unpacked WAR.** `mvn -B -ntp -q -DskipTests package`, unzip the WAR to a scratch directory, and run `java -cp '<dir>/WEB-INF/classes:<dir>/WEB-INF/lib/*' io.github.carlos_emr.carlos.compiler.ClinicCompileCheck src/main/resources`. Expected: exit 0, `80 compiled, 0 failed` (40 templates, 40 rule files) plus skipped files.
- [ ] **Step 6: Commit.** `feat(compiler): add an operator check for clinic templates and rule files (#7430)`

### Task 8: Remove the three jars and guard against their return

**Files:**
- Modify: `pom.xml` (comment line 1282; `jasperreports-jdt` at 1290-1294; `drools-compiler` at 1933-1937; the `ecj` exclude and its comment text in `requireUpperBoundDeps` at 2830-2839; a new enforcer execution), `dependencies-lock.json`, `DroolsHelper.java`, `debian/rules` (after line 149), `WebappCompileBaselineIntegrationTest.java`
- Create: `debian/check-war-no-eclipse-compiler.py`, `debian/assets/tests/test_war_no_eclipse_compiler.py`

- [ ] **Step 1: Add the ban first.** New enforcer execution `ban-eclipse-java-compiler` with one `bannedDependencies` rule, `searchTransitive` true, excludes `net.sf.jasperreports:jasperreports-jdt`, `org.drools:drools-ecj`, `org.eclipse.jdt:*:*:*:compile`, `org.eclipse.jdt:*:*:*:runtime`, `org.eclipse.jdt:*:*:*:provided`, and the message `ECJ (EPL-2.0 without the Secondary License notice) must not ship in the WAR. Reports and rules compile with the JDK compiler; see docs/runtime-java-compiler.md (#7430). The test-scope ECJ of tomcat-embed-jasper is allowed.` Run `mvn -B -ntp -q validate`. Expected: FAIL with that message (proves the rule on today's pom).
- [ ] **Step 2: Remove.** Delete the `jasperreports-jdt` dependency and the comment at 1282; add an `<exclusion>` of `org.drools:drools-ecj` to `drools-compiler`; delete `<exclude>org.eclipse.jdt:ecj</exclude>` and the ECJ clause of the comment above it. Run `mvn -B -ntp -q validate`. Expected: PASS (all `require-converged-dependencies` rules included). Run `mvn -B -ntp dependency:tree -Dincludes=org.eclipse.jdt,net.sf.jasperreports:jasperreports-jdt,org.drools:drools-ecj`. Expected: only `org.eclipse.jdt:ecj:3.46.100:test` under `tomcat-embed-jasper`.
- [ ] **Step 3: Regenerate the lock.** `mvn se.vandmo:dependency-lock-maven-plugin:lock`, then `git diff dependencies-lock.json`. Expected: `jasperreports-jdt` and `drools-ecj` gone; `ecj` gone from compile scope; any remaining `ecj` entry is test scope.
- [ ] **Step 4: Keep the NATIVE property** (Decision 8) and rewrite its comment in `DroolsHelper` (or `RuleBuildClassPath`, if Task 3 fell back to the system property): ECJ is no longer in the WAR, but Ubuntu's Tomcat puts its own ECJ in the common class loader, and naming the compiler keeps Drools from choosing it.
- [ ] **Step 5: Write the failing WAR-check tests.** `test_war_no_eclipse_compiler.py` in the style of `test_war_jaxb.py` (`unittest`, synthetic WARs, `gate.main([war])`): a clean WAR returns 0; return 1 for `WEB-INF/lib/ecj-3.21.0.jar`, `WEB-INF/lib/jasperreports-jdt-7.1.0.jar`, `WEB-INF/lib/drools-ecj-10.2.0.jar`, a jar of another name holding `org/eclipse/jdt/internal/compiler/Compiler.class`, the same under `META-INF/versions/25/`, and `WEB-INF/classes/org/eclipse/jdt/X.class`; return 2 for a corrupt jar; and `debian/rules` contains `\tpython3 $(CURDIR)/debian/check-war-no-eclipse-compiler.py $(BUILDDIR)/carlos.war`. Run `(cd debian/assets && python3 -m unittest tests.test_war_no_eclipse_compiler)`. Expected: FAIL (no script).
- [ ] **Step 6: Implement the check** on the pattern of `debian/check-war-commons-logging.py` (only `WEB-INF/lib/*.jar` and `WEB-INF/classes` are read; jars streamed; exit 0/1/2; messages name the jar and the first offending entry), and add the line to `debian/rules` after `check-war-jaxb.py` with a comment pointing to #7430. Run the tests. Expected: PASS.
- [ ] **Step 7: Pin the resolved class path and the Ubuntu Tomcat case.** Add a third `build-classpath` execution, `tomcat-ecj-classpath` (`includeScope=test`, `includeArtifactIds=ecj`, `outputFile=${project.build.directory}/tomcat-ecj-classpath.txt`). Add to `WebappCompileBaselineIntegrationTest`:
  - `shouldResolveNoEclipseCompilerJar_forWebappRuntimeClassPath`: no line of `target/webapp-runtime-classpath.txt` names `ecj-`, `jasperreports-jdt-` or `drools-ecj-`.
  - A third child run with the jar of `tomcat-ecj-classpath.txt` in `extraCommonJars` (ECJ visible from Tomcat's common loader, as on Ubuntu), and `shouldBuildEveryBundledRuleFile_withEcjOnlyInCommonLoader`, `shouldFillEveryBundledTemplate_withEcjOnlyInCommonLoader`: the baseline assertions on that run, and no loaded class starts with `org.eclipse.jdt.`.
- [ ] **Step 8: Run everything.** `mvn -B -ntp test` (all tests, including every test of Tasks 1-7 unchanged), then `mvn -B -ntp -q -DskipTests package` and `python3 debian/check-war-no-eclipse-compiler.py target/carlos-*.war` (expected exit 0), `python3 scripts/check-war-container-apis.py target/carlos-*.war` and `python3 debian/check-war-commons-logging.py target/carlos-*.war` (expected PASS). Also run the new check on a WAR built from `origin/release/2026.08`: expected exit 1 naming `ecj-3.21.0.jar`.
- [ ] **Step 9: Commit.** `build(deps): remove ECJ and its JasperReports and Drools adapters (#7430)`

### Task 9: Documents, coverage floors and installed verification

**Files:**
- Create: `docs/runtime-java-compiler.md`
- Modify: `pom.xml` comments (already in Task 8; re-read), `docs/dependency-convergence.md` (row at line 50), `docs/patient-letter-templates.md` (item 3 at line 150), `docs/drools-decision-support-system.md` (a "Rule compiler" subsection under "Architecture"), `docs/release-notes-2026.08.md`, `CLAUDE.md`, `scripts/coverage/floors/**`

- [ ] **Step 1: Write the documents.**
  - `docs/runtime-java-compiler.md`: why (the EPL-2.0 reading of #7430, as an engineering reading); what compiles what (rules: KIE native compiler with the `carlos-rule-build-classes.jar` build class path written at start into the servlet temporary directory, because Drools' JDK path does not read class directories; reports: `JasperInMemoryJavaCompiler`); the start-up check and its message; the launcher check; behaviour that changed (missing-package imports, Java 25 source level, `_`); the operator check with the Debian command `dpkg-deb -x carlos-emr_<version>_all.deb <dir>` and `java -cp '<dir>/usr/share/carlos-emr/webapp/carlos/WEB-INF/classes:<dir>/usr/share/carlos-emr/webapp/carlos/WEB-INF/lib/*' io.github.carlos_emr.carlos.compiler.ClinicCompileCheck <paths>`, and which properties name clinic template and rule locations (read them from the eight call sites listed in finding 1 and from `MEASUREMENT_DS_DIRECTORY`, `PREVENTION_FILE`, `WORKFLOW_DS_DIRECTORY`); the harness, the baseline, and how a template added later joins `template-fill-fixtures.json`.
  - `dependency-convergence.md`: delete the `org.eclipse.jdt:ecj` row.
  - `patient-letter-templates.md` item 3: `jasper.reports.compile.class.path` does not restrict application class visibility: CARLOS compiles report expressions with `JasperInMemoryJavaCompiler`, which takes its class path from the web application class loader and ignores that property (#7430).
  - Release notes: ECJ and the two adapters removed; the runtime must include `jdk.compiler` (the package's `openjdk-25-jre-headless` does); start-up and the launcher refuse a runtime without it; a template importing a missing package or using syntax Java 25 rejects now fails, and how to check clinic files before upgrading.
  - `CLAUDE.md`: a five-line section "Report and Rule Compilation" pointing to `docs/runtime-java-compiler.md`, naming the ban, the WAR check and the harness test.
- [ ] **Step 2: Check the documents.** `grep -rn "ecj\|JDT compiler\|jasperreports-jdt" docs CLAUDE.md pom.xml` returns only historical mentions in `docs/superpowers/**` and the new page; every relative link in the changed documents resolves.
- [ ] **Step 3: Record coverage floors** for every changed or new file under `src/main/java`, following the procedure of Task 51 in `docs/superpowers/plans/2026-12-10-ontario-billing-inherited-defect-fixes.md` (focused JaCoCo run over this plan's tests, `manage-coverage-floors.py --import-from`, then `check-coverage-floors.py --freshness-only --base origin/release/2026.08`). Expected: freshness PASS. Code run only in the child JVM is not measured, which is why each new class has in-process unit tests.
- [ ] **Step 4: Verify on the installed package and the container image.** Build the Debian package and install it in an Ubuntu 26.04 container; build the container image with the new WAR (carlos-podman). Load the FAKE demo data (`carlos-ctl demo-data` on the package) and, in each, log in as a provider and check: a flowsheet shows its target colours and recommendations; a patient label, a Rourke 2020 page and a BC or ON billing report print as PDFs; the log shows the start-up check line and no rule-build or `JRException` error. Copy the `RuleBuildClassPath` log line (classes, jar size, milliseconds) into the PR: the issue did not measure it for the full application.
- [ ] **Step 5: Verify the refusal on a runtime without the module.** Make a runtime without `jdk.compiler` with `jlink` from a full JDK 25 (Debian: `openjdk-25-jdk-headless` with `openjdk-25-jmods`): `--add-modules` every module of `java --list-modules` except `jdk.compiler` and the modules that require it (`jlink` names each one it cannot resolve; drop those too), `--output <scratch>/jre-no-javac`. Expected: with `JAVA_HOME` set to it, the launcher prints the "has no jdk.compiler module" line and refuses to start when no other runtime qualifies; started directly with that runtime (bypassing the launcher), Tomcat logs the `jdk.compiler` message from the listener and the `/carlos` context does not start. Record both in the PR.
- [ ] **Step 6: Final checks.** In the devcontainer, `make install --run-tests` (the issue's acceptance command); elsewhere `mvn -B -ntp test`. Then `python3 scripts/legal/relicense_gpl3_headers.py --check`, `bash scripts/lint/check-encoder-null-safety.sh`, `node --test scripts/debian-build.test.js`, `(cd debian/assets && python3 -m unittest discover -s tests -t .)`. Expected: all PASS.
- [ ] **Step 7: Commit.** `docs(compiler): document the JDK compiler for reports and rules (#7430)`

---

## Acceptance mapping (issue → task)

| Acceptance item | Task |
|---|---|
| Step 1 tests merged first, pass unchanged after removal | 1, re-run in 8 |
| No `org/eclipse/jdt/` class or the three jars in the WAR; WAR check and `bannedDependencies`; only test-scope `ecj` left | 8 |
| 40 rule files, same rule count per file (456) behind a webapp class loader | 1, 3 |
| Generated rules of the golden file, same counts, sample fires the same | 1, 3 |
| 40 templates compile; filled output compared with real parameters for the 7 | 1, 4 |
| Concurrent compiles succeed, no temporary file | 1, 4 |
| No `jdk.compiler` → CARLOS refuses to start, log names the module | 6, 9 |
| Rejected clinic file → file name and compiler reason; release notes | 4, 7, 9 |
| Installed package and container: colours, recommendations, label, Rourke, billing report | 9 |
| Full test run, lock regenerated, documents updated | 8, 9 |
