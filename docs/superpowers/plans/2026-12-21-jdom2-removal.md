# JDOM2 Removal Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

> **Superseded in part (2026-12-22, after execution).** This plan records the work as it was
> carried out. `5e4fb94441` later changed two rules on purpose, so the shipped code no longer
> matches JDOM there. The current contract is [`docs/xml-tree.md`](../../xml-tree.md) and the
> Javadoc of `utility.xml.tree`. Do not restore the old behaviour from this plan:
> - **Escaping switches** (Appendix A rule 10, rows A41 to A49, and the differential-test inputs
>   that use them): the two TrAX instructions are now written verbatim, and escaping is never
>   turned off.
> - **Namespaces** (Appendix B row B25): `XmlNamespace.of` now refuses the prefix `xmlns` with any
>   URI, and any URI holding a character XML 1.0 does not allow.

**Goal:** Remove `org.jdom:jdom2` from CARLOS on `release/2026.08` in one pull request, with every
XML text that CARLOS stores, displays, downloads or transmits unchanged byte for byte, and every
XML read behaving as it does today.

**Architecture:** XML is parsed by the JDK's own SAX parser through one fail-closed factory. The
parser builds a small CARLOS-owned, order-preserving XML tree (`utility.xml.tree`), and one
deterministic writer reproduces JDOM 2.0.6.1's output. Every call site is ported mechanically:
type for type, call for call, with no change to control flow. Equivalence is proven twice: by
tests frozen from the unmodified JDOM code before anything is ported, and by a differential test
that runs both implementations side by side until the commit that deletes the dependency.

**Tech Stack:** Java 25, JDK JAXP (`SAXParserFactory.newDefaultInstance()`, SAX2
`ContentHandler` + `LexicalHandler`), JUnit 5, AssertJ, Mockito 5.23, Maven enforcer and
`dependency-lock-maven-plugin`.

**Spec:**
- The owner's instructions of 2026-12-21: "make a detailed plan to replace jdom2 … best practice,
  complete and correct, and not alter application function after implementation, and is without
  errors or omissions, or breaking changes or silent failures. carlos. pr to release 2026.08";
  "not staged, it all needs to be done on one pr"; "if we can any net new code / files as agpl3+
  as part of this, do so"; "you can use a ubuntu 26.04 container, build and install the app, test,
  playwright, etc".
- Issue [#5482](https://github.com/carlos-emr/carlos/issues/5482): inventory, behaviour
  differences, acceptance criteria. Read it before starting.
- Issue [#7426](https://github.com/carlos-emr/carlos/issues/7426): `db/ResultSetBuilder.java`
  carries the JDOM licence; option 2 (clean replacement, delete the file) is done here.

## Where this plan departs from #5482, and why

| #5482 says | This plan does | Reason |
|---|---|---|
| Five stages, several PRs, target `develop`; "`release/2026.08` keeps JDOM2" | One PR to `release/2026.08` | The owner's instruction, which is later than the issue. |
| Replace JDOM with the JDK DOM (`org.w3c.dom`) | Replace it with a CARLOS-owned ordered tree fed by the JDK SAX parser | Measured on JDK 25.0.5: the JDK DOM returns attributes sorted by name, both when parsed and when built (`name display_name zeta alpha` comes back as `alpha display_name name zeta`), and writes `xmlns` among them. JDOM keeps document order. See "Evidence". |
| 30 production files, four JSPs, groups A to D | 30 production files (28 Java, 2 JSP) and 19 test files at `4c13d85459` (17 name `org.jdom`; `Flowsheet2ActionTest` and `OntarioMDUnitTest` call `createSecureSAXBuilder()` through `var`) | Recounted. The issue's inventory omits `flowsheet/Flowsheet2Action.java` and `util/JDBCUtil.java`. |
| Serialization sites: seven | Ten outputter calls in eight files: `FlowSheetCustom2Action` 404 and 548, `ArchiveDeletedRecords` 77, `MeasurementTemplateFlowSheetConfig` 1408, `ExportMeasurementType` 118, `Flowsheet2Action` 1177, `ReportManager` 340 and 445, `OntarioMD` 89, `EditFlowsheet.jsp` 831 | The issue omits `Flowsheet2Action.saveRule` (rewrites a stored flowsheet) and `OntarioMD.envelope` (a SOAP request). |

## Evidence (measured 2026-12-21, JDOM 2.0.6.1 on OpenJDK 25.0.5; scripts are not committed)

1. **Attribute order.** JDK DOM, namespace-aware or not, parsed or built: attributes sorted by
   name, `xmlns` declarations mixed in. JDK SAX: document order. JDOM: document order, namespace
   declarations first. The JDK `Transformer` and `LSSerializer` write the sorted order, `<a/>`
   and a different declaration.
2. **A silent failure a DOM port would cause.** `Flowsheet2Action.saveRule` stores
   `new XMLOutputter().outputString(document)`. `MeasurementTemplateFlowSheetConfig` (lines 1282,
   1334) later strips the namespace with the exact text
   `<flowsheet xmlns="flowsheets.oscarehr.org"`. With sorted attributes that text no longer
   occurs, the namespace stays, the no-namespace lookups find nothing and the clinic's flowsheet
   loads empty with no error.
3. **Attribute order is behaviour, not only text.** `DSGuidelineFactory` creates one condition
   per attribute of `<condition>`, in attribute order.
4. **Same parser before and after.** No jar on the classpath registers a SAX or DOM provider, so
   JDOM's `SAXParserFactory.newInstance()` already resolves to the JDK parser
   (`JdkXmlProviderUnitTest` pins this). The JDK limits (200 attributes per element, depth 100)
   apply today and stay.
5. **Name rules.** `org.jdom2.Verifier.checkElementName` and the JDK DOM's `createElement` accept
   exactly the same names for every BMP character in both positions (0 differences in 131,072
   probes): 34,515 valid first characters, 35,121 valid later characters.
6. **Upstream.** JDOM 2.0.6.1 (December 2021) is still the latest release; no advisory is open
   against it. This is maintenance work, not an emergency fix.
7. **JDOM's own rules sit on top of the parser.** A plain JDK SAX parse into a tree would differ
   from JDOM in three ways, and the plan reproduces each one:
   - **It would accept well-formed XML that JDOM refuses** with unchecked exceptions: namespace
     URIs that begin with a digit, `$`, `-` or white space, a processing-instruction target
     with a colon, and an XML 1.1 prefix undeclaration (Appendix C, rows C7 to C9).
   - **It would build different nodes around CDATA.** JDOM turns text that comes just before an
     empty CDATA section into CDATA. So `<i>x<![CDATA[]]>y</i>` is written back as
     `<i><![CDATA[x]]>y</i>`, and `<e>]]&gt;<![CDATA[]]></e>` is refused (Appendix D; rule in
     Task 2 step 6, checked on 50,000 random documents).
   - **It would read a null name as nothing.** JDOM reads it as "any name" (B30).

   JDOM's `xml`/`xmlns` prefix checks are case-sensitive, although its messages say "any case"
   (B25).

The exact output, tree and parser behaviour that the new code must reproduce is in Appendices A
to D. Those appendices are normative.

## Alternatives rejected

- **`org.w3c.dom` everywhere** (the issue's proposal): cannot keep attribute order (Evidence 1 to 3).
- **DOM for readers, ordered tree only for writers:** two idioms for 30 files, and
  `DSGuidelineFactory` is a reader that needs order. One model is simpler to review.
- **Another tree library (dom4j, XOM), or XMLBeans or Saxon trees already in the WAR:** #5482
  forbids a new XML tree library; the ones present do not write JDOM's format.
- **jsoup's XML parser:** lenient, accepts malformed XML without an error.
- **StAX event rewriting without a tree:** `ReportManager.parseTemplateXml` splices parsed
  fragments into content by index; that is tree work.

## Global Constraints

- **One pull request**, base `release/2026.08`, from the JDOM2 removal PR branch
  (branched from `4c13d85459`). Never rebase, amend, force-push or use `--no-verify`. If the base
  moves, merge it in (`git fetch origin release/2026.08 && git merge --no-edit FETCH_HEAD`).
- **Commits:** Conventional Commits, signed off (`git commit -s`), ending with the attribution
  trailer lines the session supplies. No other model identifier anywhere.
- **No behaviour change.** Golden files created in Task 1 are never edited by a later task. A
  later task that needs a golden to change has found a defect in the new code: fix the code.
- **The only outputs allowed to differ**, both stated in the release note (Task 7 step 5):
  1. Server log lines that print an exception from a failed parse or a refused value. They name
     `SAXParseException` where they named `JDOMParseException`, and `IllegalArgumentException`
     where they named JDOM's `IllegalNameException`, `IllegalDataException`,
     `IllegalTargetException` or `IllegalAddException`. They show JDK stack frames, and their
     message lacks JDOM's `Error on line N: ` prefix. This covers about 70 catch blocks in 15 of
     the files, all server-side.
     Checked at `4c13d85459`:
     - No page, download or HTTP response carries an exception class or message from these paths.
     - No script, configuration or document outside `docs/static/` names a JDOM exception class.
  2. The CDS ruleset fingerprint, because the JDOM jar was part of it.

  Also: the `org.jdom2.output.LineSeparator` system property, which JDOM read, no longer has an
  effect. No CARLOS configuration sets it.
- **Mechanical port.** In a ported method, change types, imports and the calls listed in the
  mapping table (Task 3). Do not reorder statements, merge branches, rename variables or "tidy".
  The only deletions allowed are the outputter set-up lines whose output call the table
  replaces: the unused `XMLOutputter outp` local at `MeasurementTemplateFlowSheetConfig` line
  927; `outp` at its line 1400 (used once, at 1408); `FlowSheetCustom2Action` lines 399 and 400,
  and 543 and 544; `ExportMeasurementType` lines 115 and 116; `EditFlowsheet.jsp` lines 264 and
  265. Each remaining use moves inline. In `ReportManager` lines 415, 418 and 419 become one
  line, `XmlFormat xmlFormat = XmlFormat.raw().withLiteralSupplementaryCharacters();`, below
  the two comment lines, and line 445 calls `report.toXml(xmlFormat)`. Task 6 step 1 replaces
  the body of `ArchiveDeletedRecords.getStringXmlFromResultSet` whole.
- **Comments that name JDOM.** In the task that ports the file, a comment or Javadoc that names
  JDOM or JDOM2 as the tree, the writer or its exception is reworded to name the CARLOS type or
  plain "XML"; nothing else in it changes. The sites at `4c13d85459`, from
  `git grep -n -i jdom -- 'src/*.java' 'src/*.jsp'` less imports and code:
  `MeasurementTemplateFlowSheetConfig` 1494, 1502, 1551, 1568, 1679, 1681; `Recommendation`
  150, 195, 351, 359; `TargetColour` 122, 188, 203; `DSPreventionDrools` 60, 156;
  `ReportManager` 416 ("The writer still validates…"); `UtilXML` 336;
  `exportMeasurement.jsp` 54 (Task 4); `SxmlMisc` 63 (Task 6; drop "or libraries like JDOM or
  XOM"); tests `DSPreventionDroolsUnitTest` 73, `RecommendationUnitTest` 68 and 239,
  `TargetColourUnitTest` 60 and 184. `XmlUtils` 100 and 119 go with the method Task 7 deletes,
  and `db/ResultSetBuilder.java` is deleted.
- **No new dependency. No JDOM source.** Do not open JDOM's source code or decompile its jar.
  Implement from XML 1.0 (Fourth Edition), Namespaces in XML 1.0 and the appendices here. Whoever
  implements Task 6 step 1 must not open `db/ResultSetBuilder.java` (#7426 option 2).
- **Licence.** Every new `.java` file starts with exactly:
  ```java
  /*
   * SPDX-License-Identifier: AGPL-3.0-or-later
   * Copyright (C) 2026 CARLOS Contributors
   */
  ```
  New Markdown and golden files carry no header. Existing files keep their notices untouched.
  `python3 scripts/legal/relicense_gpl3_headers.py --check` must pass.
- **Repository rules** (CLAUDE.md): test methods `should<Action>_<context>` with exactly one
  underscore; `@Tag("unit")` (`@Tag("integration")` for the one test that extends
  `CarlosWebTestBase`); no `@author`; `@since 2026-12-21` on new public types; no PHI in
  logs or fixtures; fixture names start with `FAKE`; never edit `.github/`, `database/`,
  `docs/static/` or the dated audit documents.
- **XML content is never logged.** A parse failure logs what it logs today: exception class,
  line and column.
- **Tree nodes are not thread-safe.** Never store an `XmlDocument`, `XmlElement` or
  `XmlTreeParser` in a static field or in a field of a shared (Spring singleton) object.
- **Toolchain:** `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64`, then
  `export PATH="$JAVA_HOME/bin:$PATH"` (two commands: in one `export`, `$JAVA_HOME` would expand
  before it is set).
  Baseline `mvn -B -ntp -DskipTests test-compile` passes at `4c13d85459`.

## Review Focus

Each line names a condition no ordinary feature test exercises, what a clinic expects, and the
task that pins it.

1. **A user-created flowsheet whose stored XML carries `xmlns="flowsheets.oscarehr.org"` gets a
   new rule saved.** It must still open with all its items. Pinned: Task 1 step 2
   (`shouldKeepNamespaceTextTheLoaderStrips_afterRuleSave`).
2. **A report template is opened and saved without edits.** The stored text must not change:
   attribute order, `<x />`, CRLF, the `>=` unescape bridge, characters above U+FFFF. Pinned:
   Task 1 step 3 (`shouldStoreIdenticalText_whenTemplateIsSavedTwice`).
3. **A request supplies no value, or a control character, for a rule attribute.** Today a null
   attribute value is a `NullPointerException` and an illegal character or name is an
   `IllegalArgumentException` (which `saveRule` answers with HTTP 400). Both must stay. Pinned:
   Task 2 step 3 (`XmlElementUnitTest`) and Task 1 step 2.
4. **Hostile, malformed or oversized XML arrives** (OntarioMD response, uploaded template, a
   clinic's edited `message_config.xml`). It is refused before any entity is resolved, nothing is
   printed to `stderr`, the JDK limits still apply and the caller takes the same catch path.
   Pinned: Task 2 step 7 (`XmlTreeParserSecurityUnitTest`).
5. **A clinic's own configuration file is not UTF-8, or starts with a byte-order mark**
   (`PREVENTION_ITEMS`, `phs_star.program_file`, `odb_formulary_file`). It reads as it does today.
   Pinned: Task 2 step 6 (`shouldHonourDeclaredEncodingAndByteOrderMark_forByteInput`).

Two more are operator-facing and are covered by documentation in Task 7: a site-local JSP that
imports `org.jdom2` no longer compiles, and the CDS ruleset fingerprint changes.

## File Structure

**New production files** (`src/main/java/io/github/carlos_emr/carlos/utility/xml/tree/`):

| File | Responsibility |
|---|---|
| `package-info.java` | What the package is for, the output contract, the threading rule, "do not add features callers do not use". |
| `XmlCharacters.java` | Static tables and checks: XML 1.0 (4th ed.) name characters, legal character data. |
| `XmlNamespace.java` | Immutable prefix and URI pair; `NONE`, `XML`. |
| `XmlContent.java` | Sealed interface for the five node kinds. |
| `XmlText.java`, `XmlCdata.java`, `XmlComment.java`, `XmlProcessingInstruction.java` | Immutable validated leaf nodes (records). |
| `XmlAttribute.java` | Immutable name, namespace, value. |
| `XmlElement.java` | Mutable ordered element: attributes, namespace declarations, content, parent link. |
| `XmlDocument.java` | Ordered top-level content with at most one root element. |
| `XmlFormat.java` | Immutable output options. |
| `XmlTreeWriter.java` | Package-private. The only code that turns a tree into text. |
| `XmlTreeParser.java` | Hardened JDK SAX parse into a tree. |

**Deleted:** `db/ResultSetBuilder.java`, `src/test/.../utility/Jdom2SecurityUnitTest.java`, and
(in Task 7) the temporary `XmlTreeJdomParityUnitTest.java`.

**Modified production files:** the other 29 files of the inventory (Tasks 3 to 6),
`demographic/cdsimport/service/CdsRulesetFingerprint.java`, `pom.xml`,
`dependencies-lock.json`, `.gitattributes`.

**New test files:** listed in each task. Golden files live in
`src/test/resources/xml/tree-parity/`.

**Documentation:** `docs/xml-tree.md` (new), `docs/jdom2-maintenance.md`, `docs/README.md`,
`docs/architecture/library-conventions.md`, `docs/cds-xml-providers.md`,
`docs/release-notes-2026.08.md`, `docs/upgrade-2026.08-java-api.md`, `CLAUDE.md`.

## Commit order inside the one PR

1. `test:` characterization tests and goldens, passing on unmodified code (Task 1).
2. `feat:` the tree package, its tests, the differential test against JDOM (Task 2).
3. `refactor:` ports, one commit per task (Tasks 3 to 6). Every commit compiles and passes.
4. `build:` dependency removed, banned and unlocked; documentation (Task 7).
5. Verification evidence goes in the PR description, not in a commit (Task 8).

---

### Task 1: Freeze today's behaviour before touching it

Everything here runs against the unmodified JDOM code. The tests assert on strings and public
results, so they survive the port; where a JDOM type is unavoidable it is confined to one private
adapter method that Tasks 4 to 6 change.

**Files:**
- Modify: `.gitattributes`
- Create: `src/test/java/io/github/carlos_emr/carlos/test/xml/XmlGoldens.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/flowsheet/Flowsheet2ActionRuleSaveXmlIntegrationTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/report/reportByTemplate/ReportTemplateStoredXmlUnitTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/FlowsheetXmlTextUnitTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/db/ArchiveDeletedRecordsXmlUnitTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/decisionSupport/model/DSGuidelineFactoryXmlOrderUnitTest.java`
- Modify: `src/test/java/io/github/carlos_emr/carlos/utility/OntarioMDUnitTest.java`
- Modify: `src/test/java/io/github/carlos_emr/carlos/util/JDBCUtilUnitTest.java`
- Create: `src/test/resources/xml/tree-parity/*.xml` (generated in step 9)

**Interfaces:**
- Produces: `XmlGoldens.assertMatches(String goldenName, String actual)`; golden files that no
  later task may edit.

- [ ] **Step 1: Keep CRLF in goldens and add the golden helper**

  Append to `.gitattributes`:
  ```
  # XML text frozen from JDOM output, byte for byte, including CRLF (#5482).
  src/test/resources/xml/tree-parity/** -text
  ```
  `XmlGoldens` (final, static only): `assertMatches(name, actual)` reads
  `/xml/tree-parity/<name>` from the classpath as UTF-8 bytes and asserts
  `assertThat(actual).isEqualTo(expected)`. With `-Dcarlos.xmlGolden.write=true` it instead
  writes `actual` as UTF-8 to `src/test/resources/xml/tree-parity/<name>` and then fails the test
  with "golden written; rerun without the flag", so a write run can never pass. A missing golden
  without the flag fails with the same instruction.

- [ ] **Step 2: Rule saves into a stored flowsheet (`Flowsheet2ActionRuleSaveXmlIntegrationTest`)**

  Reuse the harness of `Flowsheet2ActionTest`: extend `CarlosWebTestBase`, `@Tag("integration")`
  (Spring and H2, as that class). Stored fixture (one Java string, `\n` line ends):
  ```xml
  <?xml version="1.0" encoding="UTF-8"?>
  <!-- FAKE clinic flowsheet -->
  <flowsheet xmlns="flowsheets.oscarehr.org" name="FAKE1" display_name="FAKE one" zeta="1" alpha="2">
    <item measurement_type="A1C" display_name="A1C &gt;= 7" value_name="A1C" graphable="yes"><rules/></item>
    <item value_name="BP" measurement_type="BP" display_name="BP"/>
  </flowsheet>
  ```
  Capture the string passed to `flowsheet.setXmlContent` (mock `flowsheetUserCreatedDao`).
  ```java
  @Test void shouldKeepNamespaceTextTheLoaderStrips_afterRuleSave()   // saveFlowsheetItemWarning on A1C
      assertThat(saved).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n<!-- FAKE clinic flowsheet -->"
              + "<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"FAKE1\" display_name=\"FAKE one\" zeta=\"1\" alpha=\"2\">");
      assertThat(saved).endsWith("</flowsheet>\r\n");
      XmlGoldens.assertMatches("flowsheet-warning-saved.xml", saved);
  @Test void shouldAddTargetUnderExistingIndicator_whenTargetIsSavedTwice()   // saveFlowsheetItemTarget on BP (creates <ruleset><rule>), same indicator, second call on the text the first one stored
      XmlGoldens.assertMatches("flowsheet-target-saved-twice.xml", savedSecond);
  @Test void shouldLoadEveryItem_whenSavedFlowsheetIsReadBack()
      // the literal below is the one at MeasurementTemplateFlowSheetConfig lines 1282 and 1334; config is set up as in FlowsheetCopyRuleRetentionUnitTest
      String stripped = saved.replaceAll("<flowsheet xmlns=\"flowsheets.oscarehr.org\"", "<flowsheet");
      assertThat(stripped).doesNotContain("xmlns");
      assertThat(config.validateFlowsheet(saved)).isNull();            // still namespaced: isNamedFlowsheet refuses a root in a namespace
      MeasurementFlowSheet loaded = config.validateFlowsheet(stripped);
      assertThat(loaded.getMeasurementList()).containsExactly("A1C", "BP");
      assertThat(loaded.getDSElements("A1C")).hasSize(1);
  @Test void shouldAnswerBadRequest_whenRuleValueHoldsAControlCharacter()   // value = "1\u0001"
      assertThat(response.getStatus()).isEqualTo(400); verify(flowsheetUserCreatedDao, never()).merge(any());
  @Test void shouldAnswerBadRequest_whenStoredXmlIsMalformed()   // xmlContent = "<flowsheet>"
      assertThat(response.getStatus()).isEqualTo(400);
  ```
  If `FlowsheetRuleValidator` already refuses the control character, keep the test: it then pins
  that a 400 is still the answer. If `validateFlowsheet` refuses the fixture on unmodified code
  for a reason other than the namespace, simplify the fixture until it is accepted; do not weaken
  an assertion.

- [ ] **Step 3: Stored report template text (`ReportTemplateStoredXmlUnitTest`)**

  Reuse the harness of `ReportTemplateEmptyParameterUnitTest` (its `dao.persist` answer keeps each stored `ReportTemplates` row in `stored` and `rows`).
  Upload through `manager.readXml(xml)` then `manager.addUpdateTemplate(null, null, doc, info)`.
  Fixtures, each a separate test with its own golden:

  | Test | Template content that matters | Golden |
  |---|---|---|
  | `shouldKeepAttributeOrderAndEmptyElementForm_forPlainTemplate` | `<report title="FAKE" description="d" active="1" zeta="z" alpha="a">`, a `<param id=… type=… description=…>` with two `<choice>`, `<empty/>`, `<blank></blank>` | `report-plain.xml` |
  | `shouldKeepSqlOperators_forQueryWithComparisons` | `<query>` text containing `a >= 1 and b <= 2 and c <> 3 && d` over three lines | `report-operators.xml` |
  | `shouldKeepCdataCommentsAndInstructions_forAnnotatedTemplate` | a `<![CDATA[select 1 < 2]]>` query, `<!-- note -->`, `<?keep me?>` | `report-annotated.xml` |
  | `shouldWriteSupplementaryCharactersLiterally_forEmojiInDescription` | description and text containing U+1F600 | `report-supplementary.xml` |
  | `shouldRepairEmptyParameter_forParamWrittenInsideText` | the empty-`<param …/>`-in-text shape that `parseTemplateXml` repairs, plus one inside a comment | `report-repaired-param.xml` |
  | `shouldKeepPrefixedNamespaces_forNamespacedReportList` | `<report-list xmlns:p="urn:p" xmlns:q="urn:q"><p:report title="FAKE ns" description="d">` with no-namespace `type`, `query` and a repaired param | `report-namespaced.xml` |

  Every fixture must return `Saved Successfully` on unmodified code: a refused upload stores
  nothing and pins nothing, so adjust the fixture (take working shapes from
  `ReportTemplateEmptyParameterUnitTest`), never the assertion.

  And the re-save test (the admin opens a stored template and saves it unchanged):
  ```java
  @Test void shouldStoreIdenticalText_whenTemplateIsSavedTwice()
      String first = saveAndCapture(OPERATORS); String second = saveAndCapture(first);
      XmlGoldens.assertMatches("report-operators-resaved.xml", second);
      assertThat(second).isEqualTo(first);
  ```
  The equality is expected but has not been measured. If it fails on unmodified code, keep the
  golden, delete the equality line, rename the test `shouldStoreSameText_whenTemplateIsSavedAgain`
  and report the difference in the PR description as existing behaviour.
  Plus `shouldReportStoredTemplateUnreadable_whenStoredXmlIsMalformed`:
  `findRefusedTemplates()` returns one entry with refusal
  `"Error: The stored template cannot be read"` for stored text `<report><query>`.

- [ ] **Step 4: Flowsheet and measurement XML text (`FlowsheetXmlTextUnitTest`)**

  One private adapter, the only JDOM line in the file:
  `private static String pretty(Object element)` (today:
  `new XMLOutputter(Format.getPrettyFormat()).outputString((org.jdom2.Element) element)`).

  | Test | Produces | Golden |
  |---|---|---|
  | `shouldExportMeasurementType_asIndentedXml` | `new ExportMeasurementType().export(bean)`. The bean sets `type`, `typeDesc`, `typeDisplayName` and `measuringInstrc` (a null one throws today) and `validationName`; the validation comes from a `registerMock(ValidationsDao.class, …)` whose `findByName` returns one `Validations` with every field set (full) or an empty list (minimal) | `measurement-export-full.xml`, `measurement-export-minimal.xml` |
  | `shouldWriteItemPayload_asIndentedXml` | `pretty(config.getItemFromObject(item))` for an item with a recommendation (two conditions) and a target colour rule | `flowsheet-item-payload.xml` |
  | `shouldExportBundledFlowsheet_asIndentedXml` | `pretty(config.getExportFlowsheet(fs))` for each bundled flowsheet resource the config loads (one golden per flowsheet name) | `flowsheet-export-<name>.xml` |
  | `shouldReadItemBack_fromStoredPayload` | `config.getItemFromString(payload)` then `pretty(config.getItemFromObject(...))` equals `payload` | no golden; equality |
  | `shouldReturnNull_whenStoredPayloadIsMalformed` | `config.getItemFromString("<item")` | `isNull()` |
  | `shouldReportLineAndColumn_whenFlowsheetXmlIsMalformed` | `config.validateFlowsheet("<flowsheet>\n<item></flowsheet>")`; assert its return value, and with `LogCapture` that the message names line 2 | none |
  | `shouldThrowNullPointer_whenConditionTypeIsNull` | `new RecommendationCondition().getFlowsheetXML()` and `new TargetCondition().getFlowsheetXML()` | `isInstanceOf(NullPointerException.class)` |
  | `shouldFindConditions_whenRuleElementIsNamespaced` | parse `<rule xmlns="flowsheets.oscarehr.org" indicationColor="HIGH"><condition type="getDataAsDouble" value="&gt;7"/></rule>`, `new TargetColour(root)` | one condition, type `getDataAsDouble` |

- [ ] **Step 5: Archive XML (`ArchiveDeletedRecordsXmlUnitTest`)**

  Extend `CarlosUnitTestBase`, register a mock `TableModificationDao`, call
  `recordRowsToBeDeleted(List.of(record), "999998", "providerLabRouting")`, capture
  `TableModification.getResultSet()`. Leave the record's `timestamp` null.
  `Textualizer.toMap` writes a `Date` with `Date.toString()`, in the JVM's default time zone, so
  a set timestamp would make the golden depend on the machine. Do not change the default time
  zone in a test: Surefire runs tests in parallel. The element names are the `@Column` names in
  `TreeMap` order.
  ```java
  @Test void shouldWriteOneEntryPerProperty_inPropertyNameOrder()
      assertThat(xml).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n<result><entry>").endsWith("</entry></result>\r\n");
      XmlGoldens.assertMatches("archive-provider-lab-routing.xml", xml);
  @Test void shouldWriteEmptyElement_whenPropertyIsNullOrEmpty()   // a null and a "" property
      assertThat(xml).contains("<comment />");   // use the model's real nullable property name
  @Test void shouldEscapeMarkup_whenPropertyHoldsXmlCharacters()   // value "a<b>&\"c"
      assertThat(xml).contains(">a&lt;b&gt;&amp;\"c<");
  @Test void shouldReturnMinusOne_whenPersistenceFails()   // dao.persist throws
  ```

- [ ] **Step 6: Guideline attribute order (`DSGuidelineFactoryXmlOrderUnitTest`)**

  ```java
  @Test void shouldCreateConditionsInAttributeOrder_forOneConditionElement()
      // <guideline title="FAKE"><conditions><condition type="dxcodes" not="icd9:250" any="icd9:401" all="icd9:272"/></conditions>
      //   <consequence><warning>FAKE</warning></consequence></guideline>
      assertThat(guideline.getConditions()).extracting(c -> c.getListOperator().name()).containsExactly("not", "any", "all");
  @Test void shouldWrapParseFailure_whenGuidelineXmlIsMalformed()
      assertThatThrownBy(() -> factory.createGuidelineFromXml("<guideline>")).isInstanceOf(DecisionSupportParseException.class)
          .hasMessage("Failed to read the xml string for parsing");
  ```
  Take the condition `type` value from the enum the factory resolves it against.

- [ ] **Step 7: OntarioMD request and response (`OntarioMDUnitTest`)**

  Add, unless an equivalent assertion already exists (then leave the file alone):
  ```java
  @Test void shouldWriteSoapEnvelope_withEscapedCredentials()
      assertThat(OntarioMD.envelope("u&<", "p", "r")).isEqualTo(
          "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body>"
          + "<ns1:getSession xmlns:ns1=\"urn:OMDAutomatedAuthentication\"><username>u&amp;&lt;</username><password>p</password>"
          + "<incomingRequestor>r</incomingRequestor></ns1:getSession></soap:Body></soap:Envelope>\r\n");
  @Test void shouldReadTokens_whenResponseElementsAreNamespaced()
      // body: <s:Envelope xmlns:s="urn:s"><s:Body><n:r xmlns:n="urn:n"><n:returnCode>0</n:returnCode>
      //        <n:ptLoginToken>FAKE<b>T</b></n:ptLoginToken><jsessionID>FAKEJ</jsessionID></n:r></s:Body></s:Envelope>
      assertThat(result).containsEntry("returnCode", "0").containsEntry("ptLoginToken", "FAKET").containsEntry("jsessionID", "FAKEJ");
  @Test void shouldReturnNull_whenResponseCarriesADoctype()
  @Test void shouldReturnNull_whenUsernameHoldsAControlCharacter()   // "u\u0001": no request is sent
  ```

- [ ] **Step 8: Form column names (`JDBCUtilUnitTest`)**

  `requiresColumnWrapper` is private; call it by reflection.
  ```java
  @Test void shouldClassifyEveryBmpCharacter_asTodayForColumnNames()
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      for (int c = 0; c <= 0xFFFF; c++) {
          boolean first = !wrapper(String.valueOf((char) c)), later = !wrapper("a" + (char) c);
          md.update((byte) ((first ? 1 : 0) | (later ? 2 : 0)));
      }
      assertThat(HexFormat.of().formatHex(md.digest()))
          .isEqualTo("786261546e331ffadf6606fb83c371af34d016cb6e6fd929c9cef1c71338af5f");
  ```

- [ ] **Step 9: Generate the goldens, then prove they are stable**

  ```bash
  T='Flowsheet2ActionRuleSaveXmlIntegrationTest,ReportTemplateStoredXmlUnitTest,FlowsheetXmlTextUnitTest,ArchiveDeletedRecordsXmlUnitTest,DSGuidelineFactoryXmlOrderUnitTest,OntarioMDUnitTest,JDBCUtilUnitTest'
  mvn -B -ntp test -Dtest="$T" -Dcarlos.xmlGolden.write=true   # expected: golden tests FAIL with "golden written"
  mvn -B -ntp test -Dtest="$T"                                  # expected: BUILD SUCCESS
  mvn -B -ntp test -Dtest="$T"                                  # again: BUILD SUCCESS, `git status` shows no golden changed
  grep -c $'\r' src/test/resources/xml/tree-parity/flowsheet-warning-saved.xml   # expected: 5 (declaration, root start tag, two items, end tag; measured)
  ```
  Read every golden once. Each must be the text a person would expect from Appendix A; a golden
  that looks wrong is a finding to report in the PR, not something to "correct".

- [ ] **Step 10: Commit**

  ```bash
  git add .gitattributes src/test
  git commit -s -m "test: freeze XML text and read behaviour ahead of JDOM2 removal (#5482)"
  ```

---

### Task 2: The `utility.xml.tree` package

**Files:**
- Create: the 14 production files of "File Structure"
- Modify: `src/main/java/io/github/carlos_emr/carlos/utility/XmlUtils.java` (add one method)
- Test (permanent): `src/test/java/io/github/carlos_emr/carlos/utility/xml/tree/XmlCharactersUnitTest.java`,
  `XmlElementUnitTest.java`, `XmlDocumentUnitTest.java`, `XmlTreeWriterUnitTest.java`,
  `XmlTreeParserUnitTest.java`, `XmlTreeParserSecurityUnitTest.java`
- Test (temporary, deleted in Task 7): `XmlTreeJdomParityUnitTest.java` in the same test package

**Interfaces:**
- Produces (all `public`, package `io.github.carlos_emr.carlos.utility.xml.tree`):

```java
public final class XmlCharacters {
    public static boolean isNameStart(char c);          // XML 1.0 4th ed. Letter | '_'
    public static boolean isNamePart(char c);           // Letter | Digit | '.' | '-' | '_' | CombiningChar | Extender
    public static boolean isNcName(String name);        // non-null, non-empty, start then parts; ':' never allowed
    public static boolean isLegalText(String text);     // every char legal (Appendix B10), surrogates paired
}
public record XmlNamespace(String prefix, String uri) {  // equality: prefix and URI (B29); validated by `of` (B25)
    public static final XmlNamespace NONE;               // ("", "")
    public static final XmlNamespace XML;                // ("xml", "http://www.w3.org/XML/1998/namespace")
    public static XmlNamespace of(String prefix, String uri);   // null means "", for both
    public static XmlNamespace of(String uri);                  // default namespace
}
public sealed interface XmlContent permits XmlElement, XmlText, XmlCdata, XmlComment, XmlProcessingInstruction {
    String getValue();
}
public record XmlText(String text) implements XmlContent {}                       // null means "" (B28)
public record XmlCdata(String text) implements XmlContent {}                      // null means ""; refuses "]]>"
public record XmlComment(String text) implements XmlContent {}                    // refuses null, "--" and a trailing '-'
public record XmlProcessingInstruction(String target, String data) implements XmlContent {}   // Appendix B21a
public final class XmlAttribute {
    public XmlAttribute(String name, String value);
    public XmlAttribute(String name, String value, XmlNamespace namespace);
    public String getName(); public String getValue(); public XmlNamespace getNamespace(); public String getQualifiedName();
}
public final class XmlElement implements XmlContent {
    public XmlElement(String name);
    public XmlElement(String name, XmlNamespace namespace);
    public XmlElement(String name, String prefix, String uri);
    public String getName(); public String getQualifiedName();
    public XmlNamespace getNamespace(); public String getNamespaceURI();
    public XmlElement setNamespace(XmlNamespace namespace);                       // null means NONE
    public boolean addNamespaceDeclaration(XmlNamespace namespace);
    public List<XmlNamespace> getNamespacesInScope();
    public List<XmlAttribute> getAttributes();
    public XmlAttribute getAttribute(String name);
    public String getAttributeValue(String name);
    public String getAttributeValue(String name, String defaultValue);
    public XmlElement setAttribute(String name, String value);
    public XmlElement setAttribute(XmlAttribute attribute);
    public boolean removeAttribute(String name);
    public List<XmlContent> getContent(); public int getContentSize(); public XmlContent getContent(int index);
    public XmlElement addContent(XmlContent child);
    public XmlElement addContent(int index, Collection<? extends XmlContent> children);
    public XmlContent removeContent(int index);
    public XmlElement setContent(XmlContent child);
    public boolean removeChildren(String name);
    public XmlElement detach();
    public List<XmlElement> getChildren();
    public List<XmlElement> getChildren(String name);
    public List<XmlElement> getChildren(String name, XmlNamespace namespace);
    public XmlElement getChild(String name); public XmlElement getChild(String name, XmlNamespace namespace);
    public List<XmlElement> getDescendants(String name);
    public List<XmlElement> getDescendants(String name, XmlNamespace namespace);
    public String getText(); public String getTextTrim(); public XmlElement setText(String text);
    public String getChildText(String name); public String getChildTextTrim(String name);
    public String toXml(XmlFormat format);
}
public final class XmlDocument {
    public XmlDocument(); public XmlDocument(XmlElement root);
    public XmlElement getRootElement(); public XmlDocument setRootElement(XmlElement root); public XmlElement detachRootElement();
    public List<XmlContent> getContent(); public XmlDocument addContent(XmlContent content); public List<XmlContent> removeContent();
    public String toXml(XmlFormat format);
}
public record XmlFormat(boolean indented, boolean expandEmptyElements, boolean literalSupplementaryCharacters) {
    public static XmlFormat raw(); public static XmlFormat pretty();
    public XmlFormat withExpandedEmptyElements(); public XmlFormat withLiteralSupplementaryCharacters();
}
public class XmlTreeParser {                              // not final: tests spy and mock it
    public XmlTreeParser();                               // IllegalStateException when a protection cannot be applied
    public XmlDocument parse(InputStream input) throws IOException, SAXException;
    public XmlDocument parse(Reader input) throws IOException, SAXException;
}
// in utility/XmlUtils.java
public static XmlTreeParser createSecureXmlTreeParser();  // returns new XmlTreeParser()
```

Every list returned is an unmodifiable snapshot in document order. Semantics: Appendix B.
Content is located by index or by identity (`==`), never by `equals`, `indexOf(Object)` or
`remove(Object)`. Leaf nodes are records, so two `XmlText("a")` are equal; JDOM compared
identity. No caller looks content up by equality (checked).

- [ ] **Step 1: `XmlCharactersUnitTest`, failing**

  ```java
  @Test void shouldMatchFrozenClassification_forEveryBmpCharacter()   // same loop as Task 1 step 8 over isNcName
      assertThat(hex).isEqualTo("786261546e331ffadf6606fb83c371af34d016cb6e6fd929c9cef1c71338af5f");
      assertThat(validFirst).isEqualTo(34515); assertThat(validLater).isEqualTo(35121);
  @Test void shouldAgreeWithJdkDom_forEveryBmpCharacter()
      // isNcName(s) == (c != ':' && createElement(s) does not throw), for s = "" + c and s = "a" + c
  @ParameterizedTest @CsvSource({"xml,true","XML,true","_a,true","a-b,true","a.b,true","\u00e9,true","a\u00b7,true","a:b,false","'',false","a b,false","-a,false","1a,false"})
  void shouldClassifyName_forSample(String name, boolean valid)
  @Test void shouldRejectOnlyIllegalCharacters_inText()
      // illegal single chars are exactly U+0000-0008, 000B-000C, 000E-001F, D800-DFFF (unpaired), FFFE-FFFF: 2,079 of 65,536
      assertThat(XmlCharacters.isLegalText("\uD83D\uDE00")).isTrue();
      assertThat(XmlCharacters.isLegalText("\uDE00\uD83D")).isFalse();
      assertThat(XmlCharacters.isLegalText("\uD83D")).isFalse();
  ```
  Run `mvn -B -ntp test -Dtest=XmlCharactersUnitTest`. Expected: compilation failure.

- [ ] **Step 2: Implement `XmlCharacters`**

  Transcribe productions [84] to [89] of XML 1.0 (Fourth Edition) Appendix B into two
  `static final boolean[65536]` tables built once from range arrays. Run the test. Expected: PASS.

- [ ] **Step 3: `XmlElementUnitTest` and `XmlDocumentUnitTest`, failing, then implement the tree**

  One test per row of Appendix B, named for the row, asserting exactly the listed result. The ones Review Focus 3 depends on:
  ```java
  @Test void shouldThrowNullPointer_whenAttributeValueIsNull()
      assertThatThrownBy(() -> new XmlElement("x").setAttribute("a", null)).isInstanceOf(NullPointerException.class);
  @ParameterizedTest @MethodSource("illegal")   // setAttribute("a","bad\u0001"), setAttribute("1a","v"), setAttribute("a:b","v"),
  void shouldThrowIllegalArgument_forIllegalNameOrData(ThrowingCallable call)   // setAttribute("xmlns","v"), setText("bad\u0001"),
      assertThatThrownBy(call).isInstanceOf(IllegalArgumentException.class);      // new XmlElement("1x"), setAttribute("a","\uD83D"),
                                                                                  // new XmlComment("a--b"), new XmlCdata("a]]>b")
  @Test void shouldRefuseSecondParent_untilDetached()
  @Test void shouldMatchFrozenNamespaceUriRule_forEveryFirstCharacter()   // B25: for c in 0..0xFFFF, of("p", (char) c + "x") accepted or not
      assertThat(hex).isEqualTo("de8862b8c833a9d989d185b99fd758b32e9724f37bfdd71994eec3f449e86463"); assertThat(refused).isEqualTo(376);
  @ParameterizedTest @MethodSource("namespaceCases")   // every accepted and refused pair listed in B25
  void shouldValidateNamespace_asListedInB25(String prefix, String uri, boolean accepted)
  @Test void shouldReplaceAttributeByLocalNameAndUri_whenPrefixDiffers()   // B26
  @ParameterizedTest @MethodSource("collisions")   // B27, each refused case
  void shouldThrowIllegalArgument_whenPrefixWouldBeBoundTwice(ThrowingCallable call)
  @Test void shouldHoldEmptyText_whenTextOrCdataIsNull()   // B28
  @Test void shouldMatchAnyName_whenNameIsNull()   // B30, each case listed there
  ```
  Implementation notes that the signatures do not settle: attributes and content are
  `ArrayList`s; an element holds its parent (element or document) so `detach()` works and a
  second `addContent` of the same element throws `IllegalArgumentException`; leaf nodes are
  immutable and hold no parent. `XmlElement.toXml` and `XmlDocument.toXml` delegate to
  `XmlTreeWriter`.

- [ ] **Step 4: `XmlTreeWriterUnitTest`, failing**

  One parameterized case per row of Appendix A (A1 to A40): build or parse the input as the row
  says, call `toXml` with the row's format, `isEqualTo` the row's expected string. Write expected
  strings with Java escapes exactly as the appendix prints them.

- [ ] **Step 5: Implement `XmlTreeWriter`** to the rules of Appendix A. Run step 4. Expected: PASS.

- [ ] **Step 6: `XmlTreeParserUnitTest`, failing, then implement `XmlTreeParser`**

  ```java
  @Test void shouldKeepDocumentOrder_forAttributesAndContent()                 // Appendix A2 input: structure then raw output
  @Test void shouldKeepCdataCommentsAndInstructions_asSeparateNodes()          // content kinds of A7 input: Text, Cdata, Text, Comment, PI, Element, Element, Element
  @Test void shouldMergeAdjacentCharacters_intoOneTextNode()                   // "<r>a&amp;b&#65;c</r>" has one XmlText "a&bAc"
  @Test void shouldHonourDeclaredEncodingAndByteOrderMark_forByteInput()       // UTF-8 BOM + "<a/>"; UTF-16LE BOM + "<a/>"; ISO-8859-1 declared bytes with 0xE9 read as "\u00e9"
  @Test void shouldThrowMalformedUrl_whenInputIsNull()                         // both overloads: java.net.MalformedURLException, as JDOM; the parser does not check for null
  @Test void shouldPassUnsupportedEncodingThrough_whenDeclaredEncodingIsUnknown()   // encoding='FAKE-ENC': java.io.UnsupportedEncodingException, not wrapped
  @Test void shouldThrowSaxParseExceptionWithPosition_whenXmlIsMalformed()     // "<a><b></a>": SAXParseException, line 1, column 9
  @ParameterizedTest void shouldRefuse_whenXmlIsNotWellFormed(String xml)      // "", "<a:b/>", "<a>&nbsp;</a>", "<a/><b/>", "<a>&#1;</a>", bytes C3 28 (invalid UTF-8)
  @Test void shouldThrowIllegalArgument_whenXml11DocumentHoldsAControlCharacter()   // "<?xml version='1.1'?><a>&#1;</a>": unchecked, as JDOM did
  @ParameterizedTest void shouldThrowIllegalArgument_whereTheOldReaderRefusedWellFormedXml(String xml)   // Appendix C, rows C7 to C9
  @ParameterizedTest void shouldBuildTextAndCdataNodes_asTheOldReaderDid(String xml, String nodes)       // every row of Appendix D
  @Test void shouldPrintNothingToStandardError_whenParsingFails()              // swap System.err, parse "<a", assert no bytes written
  @Test void shouldParseEveryBundledResource_theOldReaderAccepted()            // the resource list of Jdom2SecurityUnitTest's last test
  ```
  Parser configuration, all applied in the constructor, any failure wrapped in
  `IllegalStateException("Failed to configure secure XML parsing", cause)`. The constructor
  also creates one `SAXParser` and sets the lexical-handler property on its reader, as a probe
  (today's builder parses `<root/>` for the same reason), so every configuration failure
  surfaces there; `parse` wraps a `ParserConfigurationException` from `newSAXParser()` in the
  same `IllegalStateException`:

  | Setting | Value |
  |---|---|
  | factory | `SAXParserFactory.newDefaultInstance()` |
  | `setNamespaceAware` / `setValidating` / `setXIncludeAware` | `true` / `false` / `false` |
  | `XMLConstants.FEATURE_SECURE_PROCESSING` | `true` |
  | `http://apache.org/xml/features/disallow-doctype-decl` | `true` |
  | `http://xml.org/sax/features/external-general-entities` | `false` |
  | `http://xml.org/sax/features/external-parameter-entities` | `false` |
  | `http://apache.org/xml/features/nonvalidating/load-external-dtd` | `false` |

  Per parse: a new `SAXParser`; on its `XMLReader` set the content handler, the
  `http://xml.org/sax/properties/lexical-handler` property (comments, CDATA boundaries), an
  `ErrorHandler` that ignores warnings and rethrows `error` and `fatalError`, and an
  `EntityResolver` that always throws `SAXException("External entities are not permitted")`.
  Namespace declarations come from `startPrefixMapping`; qualified names from `qName`. Every
  namespace the parser meets is built with `XmlNamespace.of`, so B25's refusals apply while
  parsing: element and attribute namespaces, and every declaration, used or not. A declaration
  that matches the element's own namespace (same prefix and URI) is not added as a declaration.
  Text and CDATA follow this rule, measured against JDOM on 50,000 random documents with 0
  differences:
  1. Character data goes into one buffer. A `characters` call of length zero changes nothing.
  2. Characters outside a CDATA section are text.
  3. When a CDATA section's first characters arrive and the buffer holds text, that text is
     emitted first as one `XmlText`.
  4. At the end of every CDATA section, the whole buffer is emitted as one `XmlCdata`. This
     happens even when the buffer is empty, and even when it holds only text that came before an
     empty section.
  5. Any other event (element start or end, comment, processing instruction) first emits
     buffered text as one `XmlText`.

  So `<i>x<![CDATA[]]>y</i>` gives `XmlCdata("x")`, `XmlText("y")`, and `<i>]]&gt;<![CDATA[]]></i>`
  throws `IllegalArgumentException`, because the CDATA would hold `]]>`. Appendix D lists the
  measured cases. Comments and processing instructions before and after the root go into the
  document. Pass the input to `new InputSource(input)` exactly as received: no null check, no
  system id. `IOException` and `SAXException` pass through unwrapped, and so does
  `IllegalArgumentException` from building a node or namespace. The JDK parser does not wrap
  runtime exceptions thrown by a handler (measured).

- [ ] **Step 7: `XmlTreeParserSecurityUnitTest` (re-homes `Jdom2SecurityUnitTest`)**

  Today's eight methods: five move here under the names below; the bundled-resource case moves
  to step 6 (`shouldParseEveryBundledResource_theOldReaderAccepted`);
  `shouldReuseValidatedReader_untilBuilderConfigurationChanges` and
  `shouldRejectUnsupportedFeature_whenRebuildingEngine` test JDOM's engine cache and its
  `setFeature`, which `XmlTreeParser` does not have (a new `SAXParser` per parse, no setters);
  the reuse case below covers what they protected.

  ```java
  @Test void shouldFailCreation_whenAProtectionCannotBeApplied()                // mockStatic SAXParserFactory.newDefaultInstance to a factory whose setFeature throws
      assertThatThrownBy(XmlTreeParser::new).isInstanceOf(IllegalStateException.class).hasMessage("Failed to configure secure XML parsing");
  @ParameterizedTest void shouldRejectDoctype_beforeResolvingAnyEntity(String xml)   // today's six documents, with 127.0.0.1:9 replaced by HostileHl7Xml.start().baseUrl(), plus its externalFileEntity, externalHttpEntity, externalParameterEntity, externalFileParameterEntity, externalDtd and internalEntityExpansion(3)
      assertThatThrownBy(() -> parser.parse(new StringReader(xml))).isInstanceOf(SAXException.class).hasMessageContaining("DOCTYPE");
      assertThat(hostile.requestCount()).isZero();                                  // loopback observer and synthetic marker file only; close it after use
  @Test void shouldLeaveXIncludeUnexpanded_withExternalHref()                    // one child named "include", href kept
  @Test void shouldKeepProtections_whenParserIsReusedAfterSuccessAndFailure()
  @Test void shouldEnforceJdkLimits_forAttributeCountAndDepth()                  // 201 attributes; depth 101: SAXParseException naming JAXP00010002 / JAXP00010006
  @Test void shouldEnforceJdkLimits_forEntityReferences()                        // 100,000 "&amp;" in one element accepted; 100,001: SAXParseException naming JAXP00010003
  @Test void shouldAcceptLargeText_asTheOldReaderDid()                           // 10 MB of text and 100,001 character references: accepted
  @Test void shouldPreserveNamespacesCdataUnicodeAndEscapes_whenXmlIsRoundTripped()   // same document and assertions as today; getChildText(name, ns) becomes getChild(name, ns).getText()
  @Test void shouldUseTheJdkParser_notADiscoveredProvider()
  ```
  Never contact a public host. Run all Task 2 unit tests. Expected: PASS.

- [ ] **Step 8: `XmlTreeJdomParityUnitTest` (temporary, the differential proof)**

  It imports `org.jdom2`. The JDOM side parses with `XmlUtils.createSecureSAXBuilder()`, which
  the production code uses today (it also sets `setExpandEntities(false)`). Every probe behind
  this plan that parses either used that configuration or was rerun with it, with the same
  results. For each case compare, for the document and for its root element, in all eight
  formats (`raw` and `pretty`, each with and without `expandEmpty` and `literalSupplementary`):
  the new `toXml` against `XMLOutputter.outputString` with the matching `Format`
  (`Format.getRawFormat()` or `Format.getPrettyFormat()`, then `setExpandEmptyElements(true)`
  and `setEscapeStrategy(c -> false)` as the format asks); plus a structural dump of both
  trees (kind, qualified name, namespace URI, attributes in order, declared namespaces sorted,
  text). Where parsing fails, compare outcomes instead:
  - `JDOMParseException` matches a `SAXParseException` with the same line and column.
  - JDOM's `Illegal*Exception` matches `IllegalArgumentException`.
  - Any other exception matches the same class.

  | Corpus | Cases |
  |---|---|
  | `shouldMatchJdom_forEveryXmlFileInTheSourceTree` | every `*.xml` under `src/main/resources` (94) and `src/main/webapp` (34). A file the JDOM secure builder refuses must be refused by `XmlTreeParser` too; 20 are refused by both: 19 carry a `DOCTYPE` and `src/main/webapp/WEB-INF/struts-config.xml` is empty (0 bytes, "Premature end of file"). Assert at least 100 files were compared, so an empty walk cannot pass. |
  | `shouldMatchJdom_forGeneratedTrees` | 3,000 trees from `new Random(seed)` for seeds 1 to 3,000, built through both APIs from one operation list: depth up to 6; names from `a b item rule x-y _z`; no, default and prefixed namespaces, re-declarations and `xmlns=""`; 0 to 5 attributes in random order, some prefixed; text from an alphabet of ``< > & " ' \n \r \t`` space, U+00A0, U+0085, U+2028, U+1F600, `é`; whitespace-only text; CDATA, including empty and whitespace-only CDATA; comments; processing instructions; `xml:space` set to `preserve`, `default`, `PRESERVE` and `foo`, and a no-namespace `space="preserve"`; `setText("")`, `setText(null)`, `XmlText(null)`, `XmlCdata(null)`; attribute replace (also through `setAttribute(XmlAttribute)` with another prefix for the same URI) and remove; the TrAX `disable-output-escaping` and `enable-output-escaping` processing instructions (Appendix A rule 10). Measured: 1,821 of the 3,000 trees carry a switch, 5,836 switches in all. |
  | `shouldMatchJdom_afterReparsingGeneratedTrees` | each generated tree written by JDOM raw, parsed by both parsers, compared again. Text, attribute values and namespace URIs written after a disable switch are not escaped, so some documents are not well-formed: 438 are refused by both, at the same place with the same message. |
  | `shouldMatchJdom_forGeneratedDocumentsWithEscapingSwitches` | **Historical: this test ran before the switches were dropped (see the note at the top).** 20,000 documents from `new Random(seed)`, seeds 1 to 20,000, with the two TrAX switches (Appendix A rule 10) before, inside and after the root, among text, CDATA, comments, other instructions, attribute values and namespace URIs that need escaping, and `xml:space`: 140,745 switches in all. 249 are refused by both with an unchecked exception (text ending in `]]>` followed by an empty CDATA section, Appendix D); every other document is accepted. |
  | `shouldMatchJdom_forGeneratedTextAndCdataDocuments` | 50,000 documents from `new Random(seed)`, seeds 1 to 50,000. Each element `e<depth>` (depth up to 3) has 0 to 6 parts, each one of: text from `a`, space, two spaces, `&amp;`, `&#65;`, `&#x1F600;`, LF, CRLF, `]]&gt;`, `é`, `xyz`; a CDATA section holding one of `""`, space, `b`, LF, `]]`, `x y`, CRLF, `<&>`; an empty CDATA section; `<!--c-->` or `<?p d?>`; a child element. Measured on 2026-12-21: rule (Task 2 step 6) and JDOM agree on all 50,000; with the committed generator 1,085 are refused by both with an unchecked exception. The count depends on the generator; the requirement is zero differences. |
  | `shouldMatchJdom_forListedEdgeDocuments` | every parse input in Appendices A, C and D. Also: `<a xmlnsfoo='1' b='2'/>`, `<a xmlns-x='1'/>`, `<a xmlns:xmlnsx='urn:x' xmlnsx:y='1'/>`, `<a xml='1' xmlfoo='2'/>`, `<a xml:lang='en' xml:space='default'/>`, `<xmlns/>`, `<a xmlns:XML='urn:x'/>`, `<a xmlns:Xmlns='urn:x'/>`, `<a xmlns='x y'/>`, `<xmlfoo:a xmlns:xmlfoo='urn:x'/>`, `<a><?xml-stylesheet href='x'?></a>`, and XML 1.1 documents holding `&#x85;` and U+2028; byte inputs, a null stream, a failing stream and ISO-8859-1 bytes (130 inputs in all). |
  | `shouldMatchJdom_forDocumentLevelContent` | a null root, content without a root, and text outside the root, built through both APIs. |
  | `shouldThrowLikeJdom_forIllegalInput` | for each call in step 3's illegal list, every pair of B25, every case of B27, plus 500 random names and strings: both throw `IllegalArgumentException`, or both `NullPointerException`, or both accept. |

  Where a case differs, JDOM is right: fix the tree or writer, add the case to
  `XmlTreeWriterUnitTest` or `XmlElementUnitTest`, and correct the appendix row in this plan.
  Run `mvn -B -ntp test -Dtest='Xml*UnitTest'`. Expected: PASS; record the compared-file and
  generated-tree counts for the PR description.

- [ ] **Step 9: Commit**

  ```bash
  git add src/main/java/io/github/carlos_emr/carlos/utility src/test/java/io/github/carlos_emr/carlos/utility/xml/tree
  git commit -s -m "feat: add an order-preserving XML tree over the JDK SAX parser (#5482)"
  ```

---

### Task 3: Port the read-only readers

**Files (modify):** `decisionSupport/model/DSGuidelineFactory.java`,
`decisionSupport/prevention/DSPreventionDrools.java`,
`integration/hl7/handlers/PhsStarHandler.java`, `lab/ca/all/parsers/Factory.java`,
`lab/ca/all/upload/HandlerClassFactory.java`, `prescript/util/DrugPriceLookup.java`,
`prescript/util/LimitedUseLookup.java`, `prescript/util/RenalDosingFactory.java`,
`prevention/PreventionDisplayConfig.java`, `report/ClinicalReports/ClinicalReportManager.java`,
`src/main/webapp/WEB-INF/jsp/lab/CumulativeLabValues3.jsp`; tests
`prescript/util/RenalDosingFactoryUnitTest.java`, `lab/ca/all/parsers/FactoryUnitTest.java`,
`util/QuickTest.java`, `util/PreventionItemsXmlUnitTest.java`,
`decisionSupport/prevention/DSPreventionDroolsUnitTest.java` (comment only).

**Interfaces:**
- Consumes: Task 2's API.
- Produces: `Factory.BundledMappings.resolve(InputStream, String) throws IOException, SAXException`.

The mapping table, used by Tasks 3 to 6:

| JDOM | Replacement |
|---|---|
| `XmlUtils.createSecureSAXBuilder()` | `XmlUtils.createSecureXmlTreeParser()` |
| `SAXBuilder` / `.build(x)` | `XmlTreeParser` / `.parse(x)`; `.build(File)` (tests only) becomes `.parse(Files.newInputStream(path))` in try-with-resources |
| `JDOMException` in `catch` or `throws` | `org.xml.sax.SAXException` |
| `JDOMParseException` | `org.xml.sax.SAXParseException` (`getLineNumber()`, `getColumnNumber()` unchanged) |
| `Document`, `Element`, `Attribute`, `Content`, `org.jdom2.Text` | `XmlDocument`, `XmlElement`, `XmlAttribute`, `XmlContent`, `XmlText` |
| `new org.jdom2.Text(s)` (`ReportManager` lines 372, 379) | `new XmlText(s)` |
| `Namespace.getNamespace(p, u)` | `XmlNamespace.of(p, u)` |
| `content.getCType() != Content.CType.Text` | `!(content instanceof XmlText)` |
| `new XMLOutputter().outputString(x)` | `x.toXml(XmlFormat.raw())` |
| `new XMLOutputter(Format.getPrettyFormat())` or `setFormat(Format.getPrettyFormat())`, then `outputString(x)` | `x.toXml(XmlFormat.pretty())` |
| `Format.getRawFormat().setExpandEmptyElements(true)` | `XmlFormat.raw().withExpandedEmptyElements()` |
| `Format.getRawFormat()` with `setEscapeStrategy(c -> false)` | `XmlFormat.raw().withLiteralSupplementaryCharacters()` |
| `outp.output(element, stream)` | `stream.write(element.toXml(XmlFormat.raw()).getBytes(StandardCharsets.UTF_8))` |
| `e.getDescendants(new ElementFilter(n))` | `e.getDescendants(n)` (a `List`; `.iterator()` where an `Iterator` is declared) |
| `e.getDescendants(Filters.element(n, ns))` / `Filters.element(n)` | `e.getDescendants(n, ns)` / `e.getDescendants(n, XmlNamespace.NONE)` |
| raw `List` + cast `(Element)`, `(Attribute)` | keep the raw list and change only the cast type |
| every other method (`getChild`, `getChildren`, `getAttributeValue`, `getText`, `setAttribute`, `addContent`, …) | same name, same arguments |

- [ ] **Step 1: Port the ten Java readers by the table.** Catch-site specifics:
  `DSGuidelineFactory` keeps two catch blocks (`SAXException`, `IOException`) with their
  messages; `DrugPriceLookup` `catch (SAXException | IOException e)`; `Factory` three `throws`
  clauses; the others catch or declare `Exception` and do not change. `LimitedUseLookup.makeLUNote` and
  `getVal` take `XmlElement`.
- [ ] **Step 2: Port `CumulativeLabValues3.jsp`.** Replace the two page imports
  `org.jdom2.*` and `org.jdom2.input.*` with one
  `io.github.carlos_emr.carlos.utility.xml.tree.*`; in lines 102 to 110 change, by the table,
  `SAXBuilder saxParser = …createSecureSAXBuilder();` to
  `XmlTreeParser saxParser = …createSecureXmlTreeParser();`, `saxParser.build(is)` to
  `saxParser.parse(is)`, and the types `Document` and `Element`. Nothing else.
- [ ] **Step 3: Port the tests.** `RenalDosingFactoryUnitTest`: `mock(XmlTreeParser.class)`,
  `when(parser.parse(any(InputStream.class)))`, stub
  `XmlUtils::createSecureXmlTreeParser`, `verify(parser, times(2)).parse(any(InputStream.class))`.
  `FactoryUnitTest`: `spy(XmlUtils.createSecureXmlTreeParser())`, the same stubbing, every
  `verify(builder…).build(…)` becomes `.parse(…)` with the same counts, and both
  `isInstanceOf(org.jdom2.JDOMException.class)` become `isInstanceOf(org.xml.sax.SAXException.class)`.
  `QuickTest` and `PreventionItemsXmlUnitTest`: `new SAXBuilder()` becomes
  `XmlUtils.createSecureXmlTreeParser()`. Four tests in all build a plain `new SAXBuilder()`
  (these two, `HealthTrackerFlowsheetDefinitionUnitTest` and `ReportTemplateSqlValidatorUnitTest`
  in Tasks 4 and 5); none of their inputs carries a `DOCTYPE` (checked), so the secure parser
  reads them. `DSPreventionDroolsUnitTest`: reword the comment.
- [ ] **Step 4: Verify.**
  ```bash
  mvn -B -ntp test -Dtest='RenalDosingFactoryUnitTest,FactoryUnitTest,QuickTest,PreventionItemsXmlUnitTest,DSPreventionDrools*,DSGuidelineFactoryXmlOrderUnitTest,Xml*UnitTest' -Dgroups=
  mvn -B -ntp test -Dgroups="drools"
  ```
  Expected: BUILD SUCCESS. `git diff --stat src/test/resources/xml/tree-parity` prints nothing.
- [ ] **Step 5: Commit** `refactor: read bundled and clinic XML through the CARLOS XML tree (#5482)`.

---

### Task 4: Port the flowsheet cluster

**Files (modify):** `encounter/oscarMeasurements/MeasurementTemplateFlowSheetConfig.java`,
`encounter/oscarMeasurements/util/{Recommendation,RecommendationCondition,TargetColour,TargetCondition}.java`,
`encounter/oscarMeasurements/data/{ExportMeasurementType,ImportMeasurementTypes}.java`,
`commn/web/FlowSheetCustom2Action.java`, `flowsheet/Flowsheet2Action.java`,
`src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp`,
`src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/exportMeasurement.jsp` (comment at line
54 only); tests `flowsheet/Flowsheet2ActionTest.java` (lines 148 and 175 call
`createSecureSAXBuilder()` through `var`), `commn/web/FlowSheetCustomTemplateUnitTest.java`,
`encounter/oscarMeasurements/{AsthmaActionPlanDropdownRegressionTest,DiabetesFlowsheetNeurologicalExamUnitTest,DiabetesQueensFlowsheetCleanRoomUnitTest,FlowsheetCopyRuleRetentionUnitTest,ShippedFlowsheetRuleTextGoldenUnitTest,FlowsheetXmlTextUnitTest}.java`,
`encounter/oscarMeasurements/healthtracker/HealthTrackerFlowsheetDefinitionUnitTest.java`,
`encounter/oscarMeasurements/util/{RecommendationUnitTest,TargetColourUnitTest}.java`,
`cleanroom/Batch8b2CharacterizationTest.java`.

**Interfaces:**
- Consumes: Task 2's API, Task 3's table.
- Produces (signature changes only): `Recommendation(XmlElement)`,
  `Recommendation(XmlElement, String, String)`, `TargetColour(XmlElement)`,
  `XmlElement getFlowsheetXML()` on the four rule classes,
  `XmlElement ExportMeasurementType.exportElement(...)`,
  `ImportMeasurementTypes.importMeasurements(XmlElement)`,
  `XmlElement MeasurementTemplateFlowSheetConfig.getItemFromObject(FlowSheetItem)`,
  `XmlElement MeasurementTemplateFlowSheetConfig.getExportFlowsheet(MeasurementFlowSheet)`.

- [ ] **Step 1: Port the nine Java files by the table.** Specifics:
  `validateFlowsheet` catches `SAXParseException` where it caught `JDOMParseException` and logs
  the same two numbers; `isNamedFlowsheet` keeps `root.getNamespaceURI().isEmpty()`;
  `makeNewFlowsheet` writes `va.toXml(XmlFormat.raw())` as UTF-8 bytes into the same
  `ByteArrayOutputStream`; `Flowsheet2Action.saveRule` catches `SAXException | IOException`,
  keeps its `IllegalArgumentException` catch, and stores `document.toXml(XmlFormat.raw())`.
  In `MeasurementTemplateFlowSheetConfig`, the Javadoc of `addAttributeifValueNotNull` (line
  1679) says a null value would throw a `NullPointerException` (B11; JDOM 2.0.6.1 throws that
  too, measured, so today's `IllegalDataException` wording was already wrong). Do not touch
  the two `replaceAll("<flowsheet xmlns=…")` lines.
- [ ] **Step 2: Port `EditFlowsheet.jsp`.** Page import: replace `org.jdom2.Element`,
  `org.jdom2.output.Format`, `org.jdom2.output.XMLOutputter` with
  `io.github.carlos_emr.carlos.utility.xml.tree.XmlElement` and `…tree.XmlFormat`. Delete lines
  264 and 265. Line 525: `XmlElement va = …`. Line 831: `va.toXml(XmlFormat.pretty())` inside the
  same `<carlos:encode … context="html"/>`.
- [ ] **Step 3: Port the tests by the table.** In `FlowsheetXmlTextUnitTest` change only the
  `pretty` adapter to `((XmlElement) element).toXml(XmlFormat.pretty())`.
  `FlowSheetCustomTemplateUnitTest` returns `new XmlElement("measurement")`.
- [ ] **Step 4: Verify.**
  ```bash
  mvn -B -ntp test -Dtest='Flowsheet*,FlowSheet*,*Flowsheet*,AsthmaActionPlanDropdownRegressionTest,RecommendationUnitTest,TargetColourUnitTest,DrlLiteralUnitTest,DrlGeneratorManifestUnitTest,RuleBaseCreatorUnitTest,TuningForkReminderUnitTest,Batch8b2CharacterizationTest,Xml*UnitTest'
  git diff --stat src/test/resources/xml/tree-parity     # expected: no output
  ```
- [ ] **Step 5: Commit** `refactor: build and read flowsheet XML with the CARLOS XML tree (#5482)`.

---

### Task 5: Port Report by Template

**Files (modify):** `report/reportByTemplate/ReportManager.java`,
`report/reportByTemplate/ReportTemplateSqlValidator.java`; tests
`report/reportByTemplate/{ReportTemplateEmptyParameterUnitTest,ReportTemplateSqlValidatorUnitTest,ReportManagerReportingUnitTest,ReportTemplateStoredXmlUnitTest}.java`.

**Interfaces:**
- Produces: `XmlDocument ReportManager.readXml(String) throws Exception`;
  `String addUpdateTemplate(String, String, XmlDocument, LoggedInInfo)`;
  `ReportTemplateSqlValidator.validateReport(XmlElement)` and `(XmlElement, Properties)`.

- [ ] **Step 1: Port both classes by the table, statement for statement.** `parseTemplateXml`
  keeps its loop, its index arithmetic, its regular expression, its `UtilXML.escapeXML` input and
  its wrapper construction: `new XmlElement("report", report.getNamespace())`, one
  `addNamespaceDeclaration` per `report.getNamespacesInScope()`, written with
  `XmlFormat.raw().withExpandedEmptyElements()`, closing tag from `getQualifiedName()`. The
  fragment parse catches `SAXException`. `addUpdateTemplate` writes each report with
  `XmlFormat.raw().withLiteralSupplementaryCharacters()` and keeps
  `UtilXML.unescapeXML(… .trim())`. `findRefusedTemplates` catches
  `SAXException | IOException | RuntimeException`. `readXml` keeps its four statements
  (`detachRootElement`, `setContent`, `removeContent`, `setRootElement`).
- [ ] **Step 2: Port the tests.** `ReportTemplateEmptyParameterUnitTest` line 269 asserts
  `isInstanceOf(org.xml.sax.SAXException.class)`.
- [ ] **Step 3: Verify.**
  ```bash
  mvn -B -ntp test -Dtest='ReportTemplate*,ReportManager*,Xml*UnitTest'
  git diff --stat src/test/resources/xml/tree-parity     # expected: no output
  ```
- [ ] **Step 4: Commit** `refactor: parse and store report templates with the CARLOS XML tree (#5482)`.

---

### Task 6: Archive rewrite, OntarioMD, form columns, CDS import

**Files:** delete `db/ResultSetBuilder.java`; modify `db/ArchiveDeletedRecords.java`,
`utility/OntarioMD.java`, `util/JDBCUtil.java`,
`demographic/cdsimport/service/{CdsImmunizationPersister,CdsRuntimeIdentity,CdsRulesetFingerprint}.java`,
`util/UtilXML.java` (comment at line 336 only), `SxmlMisc.java` (comment at line 63 only);
tests `utility/OntarioMDUnitTest.java` (line 28 calls `createSecureSAXBuilder()` through `var`,
so it names no JDOM type but stops compiling when Task 7 deletes the method; port it by the
table).

- [ ] **Step 1: Replace the archive builder (closes #7426). Do not open `ResultSetBuilder.java`.**
  In `ArchiveDeletedRecords.getStringXmlFromResultSet(ProviderLabRoutingModel record)`:
  build a document whose root is `result` with one child `entry`; for each entry of
  `new Textualizer().toMap(record)` in map order add a child element named by the key, with
  `setText(value)` when the value is neither `null` nor empty and no content otherwise; return
  `document.toXml(XmlFormat.raw())`. The method still declares `throws Exception`. Then
  `git rm src/main/java/io/github/carlos_emr/carlos/db/ResultSetBuilder.java`. The contract above
  was written from the old class's observable output; the golden of Task 1 step 5 is the proof.
  Give this step to a context that has not read the deleted file.
- [ ] **Step 2: Port `OntarioMD`.** `envelope` builds the same five elements with
  `XmlNamespace.of("soap", …)` and `new XmlElement("getSession", "ns1", "urn:OMDAutomatedAuthentication")`
  and returns `new XmlDocument(root).toXml(XmlFormat.raw())`. `authenticate` reads
  `root.getDescendants(key)`, takes `getFirst().getValue()` when the list is not empty, and
  catches `IOException | SAXException | IllegalArgumentException`.
- [ ] **Step 3: Port `JDBCUtil.requiresColumnWrapper`** to
  `return name.indexOf(':') >= 0 || !XmlCharacters.isNcName(name);`. Keep the colon test even
  though `isNcName` refuses a colon too: it keeps the `NullPointerException` a null name throws
  today. The digest of Task 1 step 8 was recomputed from today's method
  (`indexOf(':') >= 0 || Verifier.checkElementName(name) != null`) and is the one in Task 2
  step 1.
- [ ] **Step 4: Port the CDS import.** `CdsImmunizationPersister`: parser call by the table,
  catch `IOException | org.xml.sax.SAXException`, the comment says "the secure parser".
  `CdsRuntimeIdentity.dependencies()`: delete the line `org.jdom2.input.SAXBuilder.class,` (the
  comment above it stays true: the JDK XML implementation is covered by the module image).
  `CdsRulesetFingerprint.NATIVE`: directly after `"utility/XmlUtils",` add one entry per class of
  the new package, in this order: `"utility/xml/tree/XmlAttribute"`, `XmlCdata`, `XmlCharacters`,
  `XmlComment`, `XmlContent`, `XmlDocument`, `XmlElement`, `XmlFormat`, `XmlNamespace`,
  `XmlProcessingInstruction`, `XmlText`, `XmlTreeParser`, `XmlTreeWriter`.
- [ ] **Step 5: Verify.**
  ```bash
  mvn -B -ntp test -Dtest='ArchiveDeletedRecordsXmlUnitTest,OntarioMD*,JDBCUtil*,FormXmlArchiveUnitTest,Cds*UnitTest,Xml*UnitTest'
  git diff --stat src/test/resources/xml/tree-parity     # expected: no output
  git grep -n "org\.jdom" -- src/main                     # expected: utility/XmlUtils.java only
  ```
- [ ] **Step 6: Commit** `refactor: replace the JDOM-licensed archive builder and port the last JDOM readers (#5482, #7426)`.

---

### Task 7: Remove JDOM, ban it, document it

**Files:** modify `utility/XmlUtils.java`, `pom.xml`, `dependencies-lock.json`, the
documentation listed in "File Structure"; delete `utility/Jdom2SecurityUnitTest.java` and
`utility/xml/tree/XmlTreeJdomParityUnitTest.java`; create
`src/test/java/io/github/carlos_emr/carlos/utility/xml/tree/JdomRemovalPolicyUnitTest.java` and
`docs/xml-tree.md`.

- [ ] **Step 1: Run the differential test one last time** and keep its summary line for the PR:
  `mvn -B -ntp test -Dtest=XmlTreeJdomParityUnitTest`. Expected: PASS.
- [ ] **Step 2: Write the policy test, failing.**
  ```java
  @Test void shouldFindNoJdomReference_inSourcesPagesOrBuild()
      // walk src/main/java, src/main/webapp, src/test/java (skip this file): no file contains "org.jdom"
      // pom.xml contains no "<artifactId>jdom2</artifactId>"; dependencies-lock.json contains no "jdom"
  @Test void shouldHoldNoXmlTreeNode_inAField()
      // no line of src/main/java outside utility/xml/tree matches
      //   ^\s*(private|protected|public|static)[^(=]*\bXml(Element|Document|TreeParser)\b\s+\w+\s*(=|;)
      // (no `final`: it would match final locals. A package-private field is not caught; the reviewer checks.
      //  The same pattern over Element|Document|SAXBuilder|XMLOutputter finds no line in the JDOM files today.)
  ```
  Run it. Expected: FAIL, naming `XmlUtils.java`, the two tests step 3 deletes, `pom.xml` and
  `dependencies-lock.json`.
- [ ] **Step 3: Remove.** Delete `createSecureSAXBuilder()` and its two imports from
  `XmlUtils`; `git rm` the two tests. In `pom.xml` delete the `org.jdom:jdom2` dependency and its
  comment; in the `ban-obsolete-jdom` execution replace the third exclude with
  `<exclude>org.jdom:jdom2</exclude>` and the message with "CARLOS no longer ships JDOM. Parse
  with XmlUtils.createSecureXmlTreeParser() and see docs/xml-tree.md (#5482)." Then
  `mvn -B -ntp se.vandmo:dependency-lock-maven-plugin:lock`.
- [ ] **Step 4: Verify the removal.**
  ```bash
  mvn -B -ntp validate                                     # enforcer passes
  mvn -B -ntp -DskipTests test-compile                     # compiles without the jar
  git diff --numstat dependencies-lock.json                # "0	8	dependencies-lock.json": the jdom2 entry (lines 2028 to 2034) and one "}, {"
  mvn -B -ntp dependency:tree -Dincludes=org.jdom,jdom     # no match
  mvn -B -ntp test -Dtest='JdomRemovalPolicyUnitTest,Xml*UnitTest'   # PASS
  ```
- [ ] **Step 5: Documentation.**
  - `docs/xml-tree.md`: when to use the tree and when the existing DOM helpers; the output
    contract (Appendix A as prose and table); the parser's protections; the threading rule; how
    the equivalence was proven and where the goldens live; "never add JDOM back".
  - `docs/jdom2-maintenance.md`: replace the body with a ten-line record: removed in 2026.08 by
    this PR, why an ordered tree and not the DOM, link to `xml-tree.md` and #5482.
  - `docs/README.md` line 19, `docs/architecture/library-conventions.md` line 50,
    `docs/cds-xml-providers.md` lines 70 to 76: name `XmlUtils.createSecureXmlTreeParser()`; drop
    the JDOM wording.
  - `docs/release-notes-2026.08.md`, after the "Each library family now ships at one version"
    paragraph: JDOM is no longer in the WAR; stored and exported XML text is unchanged; a
    site-local JSP, eForm scriptlet or plugin that imports `org.jdom2` must be changed before
    upgrading; `db.ResultSetBuilder` is gone; "The JDOM jar was part of the CDS ruleset
    fingerprint, so finish or cancel CDS imports before upgrading, as for any upgrade." Then the
    log difference of Global Constraints, in one sentence. For example: "Server log lines about
    unreadable XML now name `SAXParseException` or `IllegalArgumentException` instead of JDOM's
    exception classes; log searches for `JDOMParseException` should look for `SAXParseException`."
    And: "The `org.jdom2.output.LineSeparator` system property no longer has an effect."
  - `docs/upgrade-2026.08-java-api.md`, under "Subsequent removals and dependency changes": one
    row per changed signature (the "Produces" lists of Tasks 3 to 5), the removed
    `XmlUtils.createSecureSAXBuilder()` and `db.ResultSetBuilder`.
  - `CLAUDE.md`: a short "XML Trees" section in the style of its neighbours: parse through
    `XmlUtils.createSecureXmlTreeParser()`; the writer's output is a stored-data contract pinned
    by `XmlTreeWriterUnitTest` and the goldens; nodes are never cached; no JDOM, enforced by the
    enforcer rule and `JdomRemovalPolicyUnitTest`; see `docs/xml-tree.md`.
- [ ] **Step 6: Commit** `build: remove JDOM2 and ban it from the dependency graph (#5482)` and
  `docs: record the JDOM2 removal and the XML tree contract (#5482)`.

---

### Task 8: Whole-change verification

No step here changes code. A failure goes back to the task that owns the code.

- [ ] **Step 1: Static checks.**
  ```bash
  python3 scripts/legal/relicense_gpl3_headers.py --check
  bash scripts/lint/check-encoder-null-safety.sh
  T=src/test/java/io/github/carlos_emr/carlos
  bash scripts/lint/check-bdd-test-naming.sh $T/billing/CA $T/billings/ca $T/commn/dao $T/commn/model $T/demographic/cdsimport $T/documentManager/htmlpdf $(git diff --name-only --diff-filter=A origin/release/2026.08 -- 'src/test/*.java')   # the script's six default roots plus the added tests: its default roots do not include these packages, and it fails below 100 scanned files
  git grep -n "org\.jdom" -- src dependencies-lock.json   # only JdomRemovalPolicyUnitTest
  git grep -n -i "jdom" -- pom.xml                         # only the ban-obsolete-jdom enforcer execution
  git grep -n -i "jdom" -- 'src/*.java' 'src/*.jsp'         # only JdomRemovalPolicyUnitTest and provenance notes saying the output contract was frozen from JDOM 2.0.6.1: utility/xml/tree package-info and XmlTreeWriter, XmlGoldens, ArchiveDeletedRecordsXmlUnitTest, XmlCharactersUnitTest, XmlDocumentUnitTest, XmlElementUnitTest, XmlTreeParserSecurityUnitTest, XmlTreeParserUnitTest, XmlTreeWriterUnitTest
  for f in $(git diff --name-only --diff-filter=A origin/release/2026.08 -- '*.java'); do sed -n 2p "$f" | grep -q "AGPL-3.0-or-later" || echo "MISSING AGPL: $f"; done   # no output
  git diff --stat origin/release/2026.08 -- .github database docs/static   # no output
  ```
- [ ] **Step 2: Full Java suite and WAR on JDK 25.**
  ```bash
  mvn -B -ntp test                                       # all unit and integration tests
  mvn -B -ntp -T 1C -DskipTests clean package war:exploded
  ls target/*/WEB-INF/lib | grep -i jdom                 # no output
  python3 scripts/check-war-container-apis.py target/*.war
  mvn -B -ntp -DskipTests package -Pjspc                 # every JSP compiles, including the two ported ones
  ```
- [ ] **Step 3: Before-and-after stored text, from the two WARs.** Build the base WAR from
  `4c13d85459` in a second worktree. In the devcontainer stack (`.devcontainer/docker-compose.yml`,
  MariaDB 11.8 and Tomcat 11, demo data, login `carlosdoc`) run each WAR against a fresh copy of
  the same database and perform the same actions: create a flowsheet in the editor with the
  display name `FAKE before-after flowsheet`, add a warning
  and a target to one item, customize an item for one patient, upload the fixture report template,
  open and save it unchanged, unlink a lab (archives a routing row). Note
  `SELECT MAX(id) FROM FlowSheetUserCreated` before the actions. Then compare.
  `Flowsheet2Action.addNewFlowsheet()` names a new flowsheet with the first four characters of
  a random UUID, and `create2()` writes that name into the root element's `name` attribute in
  `xmlContent`, so the same action stores a different name on each run. The query masks that one
  attribute and nothing else: inside the root start tag only (from `<flowsheet ` to its first
  `>`; the display name above holds no `>`), it replaces ` name="<the row's name>"`, which cannot
  match `display_name` or a prefixed attribute. `root_name` says whether the root carries the
  row's own name.
  ```sql
  SELECT id, name, SHA2(xmlContent,256) AS plain,
         LOCATE(CONCAT(' name="', name, '"'), root) > 0 AS root_name,
         SHA2(IF(start > 0, CONCAT(SUBSTRING(xmlContent, 1, start - 1),
                                   REPLACE(root, CONCAT(' name="', name, '"'), ' name="@NAME@"'),
                                   SUBSTRING(xmlContent, start + CHAR_LENGTH(root))),
                 xmlContent),256) AS masked
  FROM (SELECT id, name, xmlContent, LOCATE('<flowsheet ', xmlContent) AS start,
               SUBSTRING_INDEX(SUBSTRING(xmlContent, GREATEST(LOCATE('<flowsheet ', xmlContent), 1)), '>', 1) AS root
        FROM FlowSheetUserCreated) t ORDER BY id;
  SELECT id, SHA2(payload,256) FROM flowsheet_customization ORDER BY id;
  SELECT templateid, SHA2(templatexml,256) FROM reportTemplates ORDER BY templateid;
  SELECT id, SHA2(resultSet,256) FROM table_modification ORDER BY id;
  ```
  The names are those of the V1 baseline schema. Expected, for the two WARs: the same ids in
  every result; for a flowsheet row that existed before the actions, the same `name` and
  `plain`; for a row the actions created, `root_name` = 1 in both databases and the same
  `masked`; every other hash the same. Where any of these compared values differs, select that
  row's full text from both databases and diff it; the step fails. Save both result sets, and any diff,
  for the PR description.
- [ ] **Step 4: Browser checks against the new WAR** (Tomcat running, dev database):
  ```bash
  for s in login flowsheet-admin flowsheet-customized-rules flowsheet-patient-customization \
           flowsheet-editor-height flowsheet-prevention-print flowsheet-print-out-of-range \
           flowsheet-measurement-delete flowsheet-scope-lock flowsheet-dx-drug-links \
           diagnosis-flowsheet lab-to-flowsheet omd-flowsheet-conformance manage-flowsheets-access \
           gap-provider-flowsheet-upload gap-clinical-flowsheet-scopes cdm-measurement-report report-cdm \
           report-by-template report-by-template-groups report-by-template-tabs \
           report-by-template-editor-front-door report-by-template-least-privilege \
           export-content-rbt-columns boundary-rbt-group-label; do
    node scripts/$s-playwright-checks.js || echo "FAILED $s"
  done
  ```
  Each script documents the environment variables it needs at its top; `login` needs the four
  named in CLAUDE.md. Run the same list against the base WAR first: a script that fails there
  too is reported as pre-existing, not counted against this change.
  Then by hand with Playwright, a screenshot each: the cumulative lab page for a patient with
  labs (`CumulativeLabValues3.jsp`), the Edit Flowsheet page showing the XML text area, the
  measurement type export download, a prescription for a drug with renal dosing and a limited-use
  code, the prevention page, and a lab upload through `message_config.xml`. Expected: no
  `FAILED`, no HTTP 500, no JSP compilation error in `server log`.
- [ ] **Step 5: Packaged install on Ubuntu 26.04.** Follow
  `.github/workflows/package-smoke.yml` in a local `ubuntu:26.04` container (the digest pinned
  there): `dpkg-buildpackage -us -uc -b`, install the packages, `carlos-ctl finish-install`, run
  `node scripts/deb-login-playwright-checks.js`, then repeat step 4's flowsheet and report
  checks against the installed service, for Ontario and for British Columbia. Expected: the
  smoke passes for both provinces; `dpkg -L carlos-emr | grep -i jdom` prints nothing.
- [ ] **Step 6: CDS.** `mvn -B -ntp test -Dtest='Cds*'` and the CDS import and export native
  tiers that `scripts/ci/select-cds-tests.py` selects for this diff. Expected: PASS; the ruleset
  fingerprint differs from the base build (stated in the release note).
- [ ] **Step 7: Pull request description.** Mirror `.github/PULL_REQUEST_TEMPLATE.md`. State:
  why `release/2026.08` and not `develop`; the departure from #5482's DOM proposal with Evidence
  1 to 3; differential test counts (Task 7 step 1); the before-and-after hashes; the commands of
  steps 1 to 6 with results; anything not run and why; "Fixes #7426", "Related to #5482" (the
  owner decides whether `develop` still needs its own port); the CDS fingerprint and site-local
  JSP notes.

---

## Appendix A: Output contract (normative; measured from JDOM 2.0.6.1)

Rules:

1. **Document:** `<?xml version="1.0" encoding="UTF-8"?>` then CRLF, always, whatever the source
   declared. Then each top-level node. `raw`: no separator between them, one CRLF at the end.
   `pretty`: CRLF after each.
2. **Element alone:** no declaration, no trailing line break.
3. **Start tag:** `<`, qualified name, namespace declarations, attributes. Declarations: the
   element's own namespace first, unless that prefix is already bound to that URI in scope
   (`xmlns=""` is written only when a non-empty default namespace is in scope); then every other
   binding the element declares or its attributes need that is not already in scope, ordered by
   prefix (`String.compareTo`). The `xml` prefix is never declared. Attributes in list order.
4. **Empty element** (no content nodes): `<a />`; with `expandEmptyElements`, `<a></a>`. An
   element whose only content is an empty text node is `<a></a>` in `raw` and `<a />` in `pretty`.
5. **Text:** `<` `&lt;`, `>` `&gt;`, `&` `&amp;`, LF becomes CRLF, CR becomes `&#xD;`. Quotes,
   apostrophes, tabs and every other BMP character are written as they are.
6. **Attribute value:** as text, plus `"` `&quot;`, LF `&#xA;`, CR `&#xD;`, TAB `&#x9;`.
7. **Characters above U+FFFF:** `&#x` + `Integer.toHexString(codePoint)` + `;` (lower case), in
   text and attributes; written literally when `literalSupplementaryCharacters` is set.
8. **CDATA, comment, processing instruction:** `<![CDATA[` text `]]>`, `<!--` text `-->`,
   `<?target data?>` or `<?target?>`; content verbatim, no escaping, no line-end conversion.
9. **`pretty`:** indent two spaces per level; the line break is CRLF.
   - **Runs.** Consecutive text and CDATA nodes form a run. A run is trimmed of XML white space
     (space, TAB, CR, LF) at its two ends only:
     - Nodes at either end that hold only white space, or nothing, are not written.
     - The first node written loses its leading white space, and the last its trailing white
       space.
     - Every node between them is written unchanged, even when empty (A35).
     - A run with nothing left is dropped.
   - **Layout.** An element with no remaining content is empty (rule 4). If its remaining content
     is a single run, that run is written on one line between the tags. Otherwise every run and
     every other node (element, comment, processing instruction) goes on its own line, one level
     deeper, and the end tag goes on its own line. A lone comment, processing instruction or child
     element is therefore on its own line (A32).
   - **`xml:space`.** The `space` attribute in the `xml` namespace controls the content of the
     element that carries it, and of its descendants:
     - Exactly `preserve`: the content is written as in `raw`.
     - Exactly `default`: back to `pretty`.
     - Any other value, another letter case (`PRESERVE`), or a `space` attribute in no namespace:
       no change (A34).
10. **Historical, no longer the contract.** This rule and rows A41 to A49 record what JDOM
    2.0.6.1 did, and what the new writer did until `5e4fb94441`. The writer now writes both
    instructions verbatim and always escapes: see rule 9 of
    [`docs/xml-tree.md`](../../xml-tree.md).
    **TrAX output-escaping switches** (`javax.xml.transform.Result.PI_DISABLE_OUTPUT_ESCAPING`
    and `PI_ENABLE_OUTPUT_ESCAPING`). JDOM's outputter honours them by default, so the old writer
    did. In rows A41 to A49, `D` and `E` are processing instructions with these two targets and
    empty data, `r[...]` is a built element `r` with that content in order, and a quoted string
    is a text node.
    - A processing instruction whose target is exactly `javax.xml.transform.disable-output-escaping`
      or `javax.xml.transform.enable-output-escaping` (letter case matters; any data) is never
      written. It turns escaping off or on. Any other target, `Disable-output-escaping` included,
      is an ordinary instruction (A41).
    - While escaping is off, text, attribute values and namespace declaration URIs are written
      exactly as stored: no entities, no character references, no line-end conversion, and
      characters above U+FFFF literal whatever the format (rules 5 to 7 do not apply). The output
      need not be well-formed. Names, CDATA, comments and other instructions are unaffected (A42).
    - Escaping is on at the start of every `toXml` call, an element written alone included. The
      state flows through the document's top-level nodes into the root. An element's start tag
      and content are written in the state in force where the element starts, and that state is
      restored after its end tag: a switch inside an element reaches its descendants but not its
      later siblings (A43, A44).
    - An element whose content is only switches is not empty: `<r></r>` in `raw`, with or without
      `expandEmptyElements` (A45).
    - **`pretty`.** A switch is an "other node" of rule 9: never part of a run, so content holding
      one is never on one line, and it gets its own line (line break and indentation, then
      nothing). When the switch changed the state (a disable while escaping is on, an enable while
      it is off), a run that comes right after it is written on that same line. After a switch
      that changed nothing, or after any other node, the next node starts its own line (A46, A47).
      Runs are trimmed and dropped as in rule 9. At document level a switch is followed by CRLF
      like any top-level node, which leaves an empty line (A44). Content under
      `xml:space="preserve"` is written as in `raw`, switches applied and not written (A48).
    - The parser keeps both as ordinary processing instructions, as JDOM's builder does (A49).

| Row | Input | Format | Expected |
|---|---|---|---|
| A1 | parse `<r a="1"/>`, document | raw | `<?xml version="1.0" encoding="UTF-8"?>\r\n<r a="1" />\r\n` |
| A2 | parse `<flowsheet xmlns="flowsheets.oscarehr.org" name="n" display_name="d" zeta="1" alpha="2" xmlns:x="urn:x" x:b="3"><item value_name="v" measurement_type="A1C" display_name="dd"/></flowsheet>`, root | raw | `<flowsheet xmlns="flowsheets.oscarehr.org" xmlns:x="urn:x" name="n" display_name="d" zeta="1" alpha="2" x:b="3"><item value_name="v" measurement_type="A1C" display_name="dd" /></flowsheet>` |
| A3 | same, document | pretty | `<?xml version="1.0" encoding="UTF-8"?>\r\n<flowsheet xmlns="flowsheets.oscarehr.org" xmlns:x="urn:x" name="n" display_name="d" zeta="1" alpha="2" x:b="3">\r\n  <item value_name="v" measurement_type="A1C" display_name="dd" />\r\n</flowsheet>\r\n` |
| A4 | element `t`, text `a<b>c&d"e'f\ng\rh\ti\u00A0j\u0085k\u2028l\uD83D\uDE00m\u00E9` | raw, and pretty | `<t>a&lt;b&gt;c&amp;d"e'f\r\ng&#xD;h\ti\u00A0j\u0085k\u2028l&#x1f600;m\u00E9</t>` |
| A5 | same | raw + literal | `<t>a&lt;b&gt;c&amp;d"e'f\r\ng&#xD;h\ti\u00A0j\u0085k\u2028l\uD83D\uDE00m\u00E9</t>` |
| A6 | element `t`, attribute `v` with the A4 text | raw / raw + literal | `<t v="a&lt;b&gt;c&amp;d&quot;e'f&#xA;g&#xD;h&#x9;i\u00A0j\u0085k\u2028l&#x1f600;m\u00E9" />` / the same with `\uD83D\uDE00` in place of `&#x1f600;` |
| A7 | parse `<r>line1\nline2\r\nline3 &lt; &amp; &gt; &quot; &apos; &#65; &#x1F600; <![CDATA[<raw> & ]]>tail<!--c--><?pi data?><e/><e></e><e> </e></r>`, document | raw | `<?xml version="1.0" encoding="UTF-8"?>\r\n<r>line1\r\nline2\r\nline3 &lt; &amp; &gt; " ' A &#x1f600; <![CDATA[<raw> & ]]>tail<!--c--><?pi data?><e /><e /><e> </e></r>\r\n` |
| A8 | same, document | pretty | `<?xml version="1.0" encoding="UTF-8"?>\r\n<r>\r\n  line1\r\nline2\r\nline3 &lt; &amp; &gt; " ' A &#x1f600; <![CDATA[<raw> & ]]>tail\r\n  <!--c-->\r\n  <?pi data?>\r\n  <e />\r\n  <e />\r\n  <e />\r\n</r>\r\n` |
| A9 | same, root | raw + expand | `<r>line1\r\nline2\r\nline3 &lt; &amp; &gt; " ' A &#x1f600; <![CDATA[<raw> & ]]>tail<!--c--><?pi data?><e></e><e></e><e> </e></r>` |
| A10 | parse `<a>\n  <b>  text  </b>\n  <c>one<d/>two</c>\n  <e>   </e>\n  <f xml:space="preserve">  keep <g/> </f>\n  <h><![CDATA[  cd  ]]></h><i>x<!--cm-->y</i><j><k><l>deep</l></k></j>\n</a>`, document | pretty | `<?xml version="1.0" encoding="UTF-8"?>\r\n<a>\r\n  <b>text</b>\r\n  <c>\r\n    one\r\n    <d />\r\n    two\r\n  </c>\r\n  <e />\r\n  <f xml:space="preserve">  keep <g /> </f>\r\n  <h><![CDATA[cd]]></h>\r\n  <i>\r\n    x\r\n    <!--cm-->\r\n    y\r\n  </i>\r\n  <j>\r\n    <k>\r\n      <l>deep</l>\r\n    </k>\r\n  </j>\r\n</a>\r\n` |
| A11 | same, document | raw | `<?xml version="1.0" encoding="UTF-8"?>\r\n<a>\r\n  <b>  text  </b>\r\n  <c>one<d />two</c>\r\n  <e>   </e>\r\n  <f xml:space="preserve">  keep <g /> </f>\r\n  <h><![CDATA[  cd  ]]></h><i>x<!--cm-->y</i><j><k><l>deep</l></k></j>\r\n</a>\r\n` |
| A12 | parse `<?xml version="1.0" encoding="ISO-8859-1" standalone="yes"?><!--before--><?pi x?><r a="1"/><!--after-->`, document | raw | `<?xml version="1.0" encoding="UTF-8"?>\r\n<!--before--><?pi x?><r a="1" /><!--after-->\r\n` |
| A13 | same | pretty | `<?xml version="1.0" encoding="UTF-8"?>\r\n<!--before-->\r\n<?pi x?>\r\n<r a="1" />\r\n<!--after-->\r\n` |
| A14 | the SOAP envelope of Task 1 step 7 | raw | the string asserted there |
| A15 | `flowsheet` in default namespace `flowsheets.oscarehr.org` with children `item` (no namespace, `a="1"`) and `item` (same namespace, `a="2"`) | raw | `<flowsheet xmlns="flowsheets.oscarehr.org"><item xmlns="" a="1" /><item a="2" /></flowsheet>` |
| A16 | `x` with children `y` (no content) and `z` (`setText("")`) | raw / pretty / raw + expand / pretty + expand | `<x><y /><z></z></x>` / `<x>\r\n  <y />\r\n  <z />\r\n</x>` / `<x><y></y><z></z></x>` / `<x>\r\n  <y></y>\r\n  <z></z>\r\n</x>` |
| A17 | `e` in `b=urn:b`; declare `a=urn:a`; attribute `p="1"` in `c=urn:c`; attribute `q="2"`; declare `z=urn:z` then `y=urn:y` | raw | `<b:e xmlns:b="urn:b" xmlns:a="urn:a" xmlns:c="urn:c" xmlns:y="urn:y" xmlns:z="urn:z" c:p="1" q="2" />` |
| A18 | parse `<b:e xmlns:z='urn:z' xmlns:b='urn:b' xmlns:a='urn:a' c:p='1' xmlns:c='urn:c' q='2'><b:k xmlns:b='urn:b' a:r='1'/><k xmlns:b='urn:other'><b:m/></k><n xmlns='urn:d'><o/></n></b:e>`, root | raw | `<b:e xmlns:b="urn:b" xmlns:a="urn:a" xmlns:c="urn:c" xmlns:z="urn:z" c:p="1" q="2"><b:k a:r="1" /><k xmlns:b="urn:other"><b:m /></k><n xmlns="urn:d"><o /></n></b:e>` |
| A19 | from A18: detach `b:k`, add it to a new `host` | raw | `<host><b:k xmlns:b="urn:b" xmlns:a="urn:a" a:r="1" /></host>` |
| A20 | parse `<r a=" x\ty\nz " b='q"q'><c xmlns="u1"><d xmlns=""/><e xmlns="u1"/></c></r>`, root | raw | `<r a=" x y z " b="q&quot;q"><c xmlns="u1"><d xmlns="" /><e /></c></r>` |
| A21 | `c` with `XmlCdata("a]]")` then `XmlText("x]]>y")` | raw | `<c><![CDATA[a]]]]>x]]&gt;y</c>` |
| A22 | `q`, text `  select *\n  from x\n  where a >= 1  ` | pretty / raw | `<q>select *\r\n  from x\r\n  where a &gt;= 1</q>` / `<q>  select *\r\n  from x\r\n  where a &gt;= 1  </q>` |
| A23 | `p` with `q` (text ` a `) and `q2` (text `\n`) | pretty | `<p>\r\n  <q>a</q>\r\n  <q2 />\r\n</p>` |
| A24 | parse `<r><![CDATA[l1\nl2\r\nl3 \t]]><?p?><?q  d  ?><!-- c\nd --></r>`, root | raw / pretty | `<r><![CDATA[l1\nl2\nl3 \t]]><?p?><?q d  ?><!-- c\nd --></r>` / `<r>\r\n  <![CDATA[l1\nl2\nl3]]>\r\n  <?p?>\r\n  <?q d  ?>\r\n  <!-- c\nd -->\r\n</r>` |
| A25 | parse `<r>  <![CDATA[ x ]]>  </r>`; parse `<r><a/><![CDATA[   ]]><b/></r>` | pretty | `<r><![CDATA[x]]></r>`; `<r>\r\n  <a />\r\n  <b />\r\n</r>` |
| A26 | parse `<r><a/> t1 <b/>\n\n<c/></r>` | pretty | `<r>\r\n  <a />\r\n  t1\r\n  <b />\r\n  <c />\r\n</r>` |
| A27 | parse `<r xml:space='preserve'> <a xml:space='default'> <b/> </a> </r>` | pretty | `<r xml:space="preserve"> <a xml:space="default">\r\n    <b />\r\n  </a> </r>` |
| A28 | `o`: `setAttribute("a","1")`, `("b","2")`, `("a","3")`; then `removeAttribute("a")`, `setAttribute("a","4")` | raw | `<o a="3" b="2" />`; then `<o b="2" a="4" />` |
| A29 | `i`: attributes `z="1"`, `a="2"`, text `x\ty`; `i` with text `\u00A0` | pretty | `<i z="1" a="2">x\ty</i>`; `<i>\u00A0</i>` |
| A30 | wrapper (Appendix B21) for the report in each of: `<report a='1'/>`; `<report xmlns='urn:d'/>`; `<l xmlns='urn:d' xmlns:p='urn:p'><p:report/></l>`; `<l xmlns:p='urn:p' xmlns:q='urn:q'><p:report/></l>`; `<l xmlns:q='urn:q'><report/></l>` | raw + expand | `<report></report>`; `<report xmlns="urn:d"></report>`; `<p:report xmlns:p="urn:p" xmlns="urn:d"></p:report>`; `<p:report xmlns:p="urn:p" xmlns:q="urn:q"></p:report>`; `<report xmlns:q="urn:q"></report>` |
| A31 | parse `<report>t1<a/>t2</report>`; `removeContent(0)`; `addContent(0, [XmlText("x"), XmlElement("param"), XmlText("y")])` | raw | `<report>x<param />y<a />t2</report>`, content size 5, `getText()` is `xyt2` |
| A32 | parse, each a root: `<i><!--c--></i>`; `<i><?p d?></i>`; `<i><e/></i>`; `<i>  <!--c-->  </i>`; `<i><!--a--><!--b--></i>` | pretty | `<i>\r\n  <!--c-->\r\n</i>`; `<i>\r\n  <?p d?>\r\n</i>`; `<i>\r\n  <e />\r\n</i>`; `<i>\r\n  <!--c-->\r\n</i>`; `<i>\r\n  <!--a-->\r\n  <!--b-->\r\n</i>`. With `pretty + expand` the third is `<i>\r\n  <e></e>\r\n</i>` and the rest are unchanged |
| A33 | parse, each a root: `<i>a<![CDATA[b]]>c</i>`; `<i><![CDATA[ ]]></i>`; `<i>\n</i>`; `<i>a<!--c-->b</i>`; `<i> a <e/></i>`; `<i><e/> a </i>` | pretty | `<i>a<![CDATA[b]]>c</i>`; `<i />`; `<i />`; `<i>\r\n  a\r\n  <!--c-->\r\n  b\r\n</i>`; `<i>\r\n  a\r\n  <e />\r\n</i>`; `<i>\r\n  <e />\r\n  a\r\n</i>`. With `pretty + expand`, `<i></i>` for the second and third and `<e></e>` for the last two |
| A34 | parse, each a root: `<r xml:space='preserve'><a><b/> </a></r>`; `<r><a xml:space='preserve'><b> <c/> </b></a></r>`; `<r xml:space='PRESERVE'> <a/> </r>`; `<r><a xml:space='preserve'/><b/></r>`; `<r xml:space='preserve'><a xml:space='foo'> <b/> </a></r>`; `<r><a space='preserve'> <b/> </a></r>` | pretty | `<r xml:space="preserve"><a><b /> </a></r>`; `<r>\r\n  <a xml:space="preserve"><b> <c /> </b></a>\r\n</r>`; `<r xml:space="PRESERVE">\r\n  <a />\r\n</r>`; `<r>\r\n  <a xml:space="preserve" />\r\n  <b />\r\n</r>`; `<r xml:space="preserve"><a xml:space="foo"> <b /> </a></r>`; `<r>\r\n  <a space="preserve">\r\n    <b />\r\n  </a>\r\n</r>` |
| A35 | built `i` with content, each a separate element: `XmlText("x"), XmlCdata(""), XmlText("y")`; `XmlText("x"), XmlCdata("")`; `XmlCdata(""), XmlText("y")`; `XmlText("  a  "), XmlCdata("  b  "), XmlText("  c  ")`; `XmlText(" "), XmlCdata(" a ")`; `XmlText("a\n"), XmlCdata("b"), XmlText("\nc")`; `XmlCdata(""), XmlCdata("")`; `XmlText("x"), XmlCdata(""), XmlElement("e")` | pretty | `<i>x<![CDATA[]]>y</i>`; `<i>x</i>`; `<i>y</i>`; `<i>a  <![CDATA[  b  ]]>  c</i>`; `<i><![CDATA[a]]></i>`; `<i>a\r\n<![CDATA[b]]>\r\nc</i>`; `<i />`; `<i>\r\n  x\r\n  <e />\r\n</i>` |
| A36 | the same eight elements as A35 | raw | `<i>x<![CDATA[]]>y</i>`; `<i>x<![CDATA[]]></i>`; `<i><![CDATA[]]>y</i>`; `<i>  a  <![CDATA[  b  ]]>  c  </i>`; `<i> <![CDATA[ a ]]></i>`; `<i>a\r\n<![CDATA[b]]>\r\nc</i>`; `<i><![CDATA[]]><![CDATA[]]></i>`; `<i>x<![CDATA[]]><e /></i>` |
| A37 | built `x`: `setText(null)`; `setText("a")` then `setText(null)`; `addContent(new XmlText(null))`; `addContent(new XmlCdata(null))` | raw / pretty | `<x />`, content size 0; `<x />`, size 0; `<x></x>`, size 1; `<x><![CDATA[]]></x>` / `<x />` |
| A38 | parse, each a root: `<i>x<![CDATA[]]>y</i>`; `<i><![CDATA[]]>y</i>`; `<i>  <![CDATA[]]>  </i>` | raw / pretty | `<i><![CDATA[x]]>y</i>` / the same; `<i><![CDATA[]]>y</i>` / `<i>y</i>`; `<i><![CDATA[  ]]>  </i>` / `<i />` (the trees are those of Appendix D) |
| A39 | parse, each a root: `<a xmlns:xml='http://www.w3.org/XML/1998/namespace'><b xml:lang='en'/></a>`; `<a xmlns:p='urn:p'><p:b xmlns:p='urn:p'/><c xmlns:p='urn:p' p:x='1'/></a>`; `<a xmlns='urn:d'><b xmlns='urn:d'/><c xmlns=''><d xmlns=''/></c></a>` | raw | `<a><b xml:lang="en" /></a>`; `<a xmlns:p="urn:p"><p:b /><c p:x="1" /></a>`; `<a xmlns="urn:d"><b /><c xmlns=""><d /></c></a>` |
| A40 | built `s`: `addNamespaceDeclaration(of("p","u"))` then `(of("q","u"))`, both `true`; built `q`: declare `p=u1`, attribute `x="1"` in `p=u1`, then `setAttribute(new XmlAttribute("x","2", of("q","u1")))` | raw | `<s xmlns:p="u" xmlns:q="u" />`; `<q xmlns:p="u1" xmlns:q="u1" q:x="2" />` |
| A41 | built `r[D, "<a>"]`; `r[disable target with data "x y", "<a>"]`; `r[instruction "javax.xml.transform.Disable-output-escaping", "<a>"]`; `r[E, "<a>"]` | raw | `<r><a></r>`; `<r><a></r>`; `<r><?javax.xml.transform.Disable-output-escaping?>&lt;a&gt;</r>`; `<r>&lt;a&gt;</r>` |
| A42 | built `r` with attribute `v="<"` and content: `D`; text T; `k` with attribute `v` = T; `m` in `p=urn:a&b<"c`; `n` in default namespace `urn:d&"`; `E`; `"<b>"`; `k` with attribute `v="<"`. T is `<&"'\t\r\n\uD83D\uDE00x` | raw, and raw + literal / pretty | `<r v="&lt;"><&"'\t\r\n\uD83D\uDE00x<k v="<&"'\t\r\n\uD83D\uDE00x" /><p:m xmlns:p="urn:a&b<"c" /><n xmlns="urn:d&"" />&lt;b&gt;<k v="&lt;" /></r>` / `<r v="&lt;">\r\n  <&"'\t\r\n\uD83D\uDE00x\r\n  <k v="<&"'\t\r\n\uD83D\uDE00x" />\r\n  <p:m xmlns:p="urn:a&b<"c" />\r\n  <n xmlns="urn:d&"" />\r\n  &lt;b&gt;\r\n  <k v="&lt;" />\r\n</r>` |
| A43 | built `r[k[D, "<k>"], "<a>"]`; `r[D, k[E, "<k>"], "<a>"]`; `r[D, k["<k>"], "<a>"]` | raw | `<r><k><k></k>&lt;a&gt;</r>`; `<r><k>&lt;k&gt;</k><a></r>`; `<r><k><k></k><a></r>` |
| A44 | parse `<?javax.xml.transform.disable-output-escaping?><z a='&lt;'>&lt;z&gt;</z>`; parse `<z/><?javax.xml.transform.disable-output-escaping?><!--m-->` | raw / pretty; the first root alone, raw | `<?xml version="1.0" encoding="UTF-8"?>\r\n<z a="<"><z></z>\r\n` and `<?xml version="1.0" encoding="UTF-8"?>\r\n<z /><!--m-->\r\n` / `<?xml version="1.0" encoding="UTF-8"?>\r\n\r\n<z a="<"><z></z>\r\n` and `<?xml version="1.0" encoding="UTF-8"?>\r\n<z />\r\n\r\n<!--m-->\r\n`; `<z a="&lt;">&lt;z&gt;</z>` |
| A45 | built `r[D]`; `r[D, E]` | raw and raw + expand / pretty and pretty + expand | `<r></r>`; `<r></r>` / `<r>\r\n  \r\n</r>`; `<r>\r\n  \r\n  \r\n</r>` |
| A46 | built `r[D, "<a>"]`; `r[E, "<a>"]`; `r[D, D, "<a>"]`; `r[D, E, "<a>"]`; `r[D, "<a>", E, "<b>"]`; `r["a", D]`; `r[D, " ", k]`; `r[D, comment "m", "<a>"]`; `r[D, CDATA "c", "<a>"]`; `r[D, "  a\nb\r\nc\rd  "]` | pretty | `<r>\r\n  <a>\r\n</r>`; `<r>\r\n  \r\n  &lt;a&gt;\r\n</r>`; `<r>\r\n  \r\n  \r\n  <a>\r\n</r>`; `<r>\r\n  \r\n  &lt;a&gt;\r\n</r>`; `<r>\r\n  <a>\r\n  &lt;b&gt;\r\n</r>`; `<r>\r\n  a\r\n  \r\n</r>`; `<r>\r\n  \r\n  <k />\r\n</r>`; `<r>\r\n  \r\n  <!--m-->\r\n  <a>\r\n</r>`; `<r>\r\n  <![CDATA[c]]><a>\r\n</r>`; `<r>\r\n  a\nb\r\nc\rd\r\n</r>` |
| A47 | built `r[D, k["<k>"], "<a>"]`; `r[k[D, "<k>"], "<a>"]`; `r[D, k[D, "<k>"]]`; `r[D, k[E, "<k>"], "<a>"]` | pretty | `<r>\r\n  \r\n  <k><k></k>\r\n  <a>\r\n</r>`; `<r>\r\n  <k>\r\n    <k>\r\n  </k>\r\n  &lt;a&gt;\r\n</r>`; `<r>\r\n  \r\n  <k>\r\n    \r\n    <k>\r\n  </k>\r\n</r>`; `<r>\r\n  \r\n  <k>\r\n    &lt;k&gt;\r\n  </k>\r\n  <a>\r\n</r>` |
| A48 | parse `<r xml:space='preserve'><?javax.xml.transform.disable-output-escaping?> &lt;a&gt; <k> &lt;b&gt; </k><?javax.xml.transform.enable-output-escaping?> &lt;c&gt; </r>`, root | pretty | `<r xml:space="preserve"> <a> <k> <b> </k> &lt;c&gt; </r>` |
| A49 | parse `<r><?javax.xml.transform.disable-output-escaping?>&lt;p&gt;<?javax.xml.transform.enable-output-escaping x?>&lt;q&gt;</r>`, root | raw / pretty | `<r><p>&lt;q&gt;</r>` / `<r>\r\n  <p>\r\n  &lt;q&gt;\r\n</r>`; the content is the disable instruction (data `""`), `"<p>"`, the enable instruction (data `x`), `"<q>"` |

## Appendix B: Tree semantics (normative)

| Row | Operation | Result |
|---|---|---|
| B1 | `getChild(n)`, `getChildren(n)`, `removeChildren(n)`, `getChildText(n)` | direct children only, name `n` in **no** namespace; `getChild` is the first or `null` |
| B2 | `getChild(n, ns)`, `getChildren(n, ns)` | direct children with that name and that namespace URI |
| B3 | `getChildren()` | all direct child elements, any namespace |
| B4 | `getDescendants(n)` | every descendant element named `n` in any namespace, document order, not the element itself |
| B5 | `getDescendants(n, ns)` | descendants with that name and namespace URI |
| B6 | `getAttributeValue(n)` | value of the attribute `n` in no namespace; `null` when absent; `""` when present and empty. A prefixed attribute (`c:p`, `xml:space`) is not found by its local name |
| B7 | `getAttributeValue(n, d)` | `d` when absent |
| B8 | `getAttributes()` | attributes in order; namespace declarations are never attributes |
| B9 | `setAttribute(n, v)` | replaces in place when `n` exists, else appends; returns `this` |
| B10 | legal character data | U+0009, U+000A, U+000D, U+0020 to U+D7FF, U+E000 to U+FFFD, and well-formed surrogate pairs; anything else throws `IllegalArgumentException` in every constructor and setter that takes text |
| B11 | `setAttribute(n, null)`; an attribute with a `null` name | `NullPointerException` (an element with a `null` name is `IllegalArgumentException`). The name is checked before the value: a `null` name, then an illegal name (B12), then a `null` value, so `setAttribute("1a", null)` and `new XmlAttribute("xmlns", null)` throw `IllegalArgumentException`, and `new XmlAttribute("a", null, of("u"))` throws `NullPointerException` |
| B12 | illegal element or attribute name (not an NCName; attribute named `xmlns`) | `IllegalArgumentException` |
| B13 | `removeAttribute(n)`, `removeChildren(n)` | `true` when something was removed |
| B14 | `getText()` | concatenation of direct `XmlText` and `XmlCdata` children; `""` when none |
| B15 | `getTextTrim()`, `getChildTextTrim(n)` | `getText().trim()`; `getChildText*` is `null` when the child is absent and `""` when it is empty |
| B16 | `getValue()` | element: text of all descendant text and CDATA nodes in order (`<m>a<b>B</b>c</m>` is `aBc`); leaf: its text or data |
| B17 | `setText(s)` | removes all content; adds one `XmlText(s)` unless `s` is `null` |
| B18 | `addContent(element that has a parent)` | `IllegalArgumentException`; allowed after `detach()` |
| B19 | `detach()` | removes the element from its parent element or document; returns it |
| B20 | `setNamespace(null)` | `NONE`; `getNamespaceURI()` is `""` for no namespace |
| B21 | `addNamespaceDeclaration(ns)` | records the binding and returns `true`, including for the element's own namespace, `NONE` on a no-namespace element, and `XML` (the writer decides what is written); returns `false` when that exact binding (same prefix and same URI) was already added, so `p=u` then `q=u` are both recorded (A40); throws `IllegalArgumentException` when the prefix is bound to another URI by the element's own namespace (so `NONE` on an element in a default namespace throws), by an earlier declaration or by one of its attributes |
| B21a | `new XmlComment(s)`, `new XmlProcessingInstruction(target, data)` | refused: a `null` comment; a comment containing `--` or ending in `-`; a `null` target, or one that is not an NCName (so `a:b`, `a b` and `""` are refused) or equals `xml` in any letter case (`xml-stylesheet` and `xmlfoo` are allowed); `null` data, or data containing `?>`; any illegal character (B10). Empty comment and empty data are allowed. All `IllegalArgumentException`. The parser builds instructions through this constructor, so `<a><?a:b d?></a>` throws while parsing (Appendix C) |
| B22 | `getNamespacesInScope()` | the element's own namespace first, then every other binding in scope ordered by prefix, including `""` to `""` when no default namespace is bound, and `xml`. For `<r xmlns:a='urn:a'><b:e xmlns:b='urn:b' xmlns:z='urn:z'/><f xmlns='urn:d'/></r>`: `b:e` gives `b`, `""`, `a`, `xml`, `z`; `f` gives `""` (to `urn:d`), `a`, `xml` |
| B23 | `XmlDocument.getRootElement()` and `getContent()` with no root | `IllegalStateException("Root element not set")`, for `getContent()` even when the document holds comments or processing instructions (after `detachRootElement()` or `removeContent()` too); `toXml`, `detachRootElement()` (`null`) and `removeContent()` still work. `new XmlDocument(null)` is a document with no root. Adding a second root throws `IllegalArgumentException` |
| B23a | text outside the root | `XmlDocument.addContent(XmlText)` accepts text made only of space, TAB, CR and LF (the empty string included; `XmlText(null)` holds `""`), before or after the root; other text (`x`, U+00A0, U+0085, U+2028) and every `XmlCdata` throw `IllegalArgumentException`. Raw output writes it verbatim, with no escaping and no line-break conversion (`<r/>` then `" "` is `<?xml …?>\r\n<r /> \r\n`; `" \r"` before the root is `<?xml …?>\r\n \r<r />\r\n`), and the closing CRLF follows any content, so a document holding only `""` is `<?xml …?>\r\n\r\n`. Pretty output leaves it out, line break and all. The parser never builds it |
| B24 | `detachRootElement()`, `removeContent()`, `setRootElement(e)` | as named; `removeContent()` returns what it removed |
| B25 | `XmlNamespace.of(prefix, uri)` (`null` means `""` for both) | **Superseded in part by `5e4fb94441`:** the prefix `xmlns` is now refused with any URI, and so is a URI holding a character XML 1.0 does not allow, such as `x\u0000y`. As measured from JDOM: `("", "")` is `NONE`, `("xml", XML URI)` is `XML`, `("xmlns", "http://www.w3.org/2000/xmlns/")` is accepted. Otherwise `IllegalArgumentException` when any of these holds: (1) the URI is empty and the prefix is not; (2) the URI's first `char` is a digit by `Character.isDigit(char)` in any script (`\u0660x` is refused), `$`, `-`, space, TAB, CR or LF; no later position is checked (`x y`, `#x`, `.x` and `x\u0000y` are accepted); (3) the URI is the XML namespace URI and the prefix is not exactly `xml`; (4) the URI is `http://www.w3.org/2000/xmlns/` and the prefix is not exactly `xmlns`; (5) the prefix is exactly `xml` or exactly `xmlns` and the URI is not its own: the test is case-sensitive, so `XML`, `Xml`, `XMLNS`, `Xmlns`, `xmlfoo` and `XMLfoo` are ordinary prefixes; (6) the prefix is not an NCName (`1p`, `p:q`). Measured: 376 of the 65,536 first characters are refused. The parser builds every namespace through `of` (Task 2 step 6) |
| B26 | `setAttribute(XmlAttribute a)` | replaces, in place, the attribute with the same local name and the same namespace URI, whatever its prefix (A40); else appends; B27 applies first |
| B27 | prefix collisions (`IllegalArgumentException`) | `setNamespace(ns)` when `ns`'s prefix is bound to another URI by an earlier declaration or by an attribute; `addNamespaceDeclaration(ns)` as in B21; `setAttribute(XmlAttribute)` when the attribute's prefix is bound to another URI by the element's namespace, a declaration or any attribute, the one it would replace included; an attribute in a non-empty namespace with an empty prefix. Allowed: `setNamespace(of("u1"))` on an element with no-namespace attributes (`<e xmlns="u1" x="1" />`); `setNamespace(of("p","u2"))` on an element whose child is in `p=u1` (`<p:e xmlns:p="u2"><p:c xmlns:p="u1" /></p:e>`); a child in `p=u2` under a parent in `p=u1` (`<p:e xmlns:p="u1"><p:c xmlns:p="u2" /></p:e>`); `setAttribute("x","2")` when `p:x` exists appends (`<e xmlns:p="u1" p:x="1" x="2" />`); `removeAttribute("x")` when only `p:x` exists returns `false` |
| B28 | `new XmlText(null)`, `new XmlCdata(null)` | hold `""` (A37). `XmlText` and `XmlCdata` text is checked against B10; `XmlCdata` also refuses `]]>` |
| B29 | `XmlNamespace` equality | a record: equal when prefix and URI are both equal. JDOM's `Namespace` compared URIs only; no caller compares namespaces (checked at `4c13d85459`). Every lookup in this API compares the namespace URI and never the prefix (B2, B5, B26) |
| B30 | `null` arguments (as JDOM; every caller passes a literal name, checked) | a `null` name in `getChild`, `getChildren`, `getChildText`, `getChildTextTrim` and `removeChildren` matches every name in no namespace, or in the given namespace's URI for the two-argument forms (`getChildren(null)` lists the no-namespace children; `removeChildren(null)` removes them); `getDescendants(null)` lists every descendant element and `getDescendants(null, ns)` every one in that URI; a `null` namespace argument means `NONE`; `getAttribute(null)` and `getAttributeValue(null)` are `null`, `getAttributeValue(null, d)` is `d`, `removeAttribute(null)` is `false`. None throws |

## Appendix C: Parse failures (normative)

Measured on 2026-12-21 with JDOM 2.0.6.1 and with a JDK SAX parser configured as in Task 2
step 6. A `JDOMParseException`'s message is `Error on line N: ` followed by the message of its
`SAXParseException` cause. The new parser throws that cause's equivalent: the same class, line,
column and message, without the prefix.

| Row | Input | JDOM today | New parser |
|---|---|---|---|
| C1 | not well formed, undeclared prefix, undefined entity, two roots, illegal character reference, empty | `JDOMParseException` (cause `SAXParseException`), line and column. Measured: `<a><b></a>` line 1 column 9; `<flowsheet>\n<item></flowsheet>` line 2 column 9; empty input line 1 column 1 | `SAXParseException`, same line and column |
| C2 | any `<!DOCTYPE` | `JDOMParseException`, message contains "DOCTYPE" | `SAXParseException`, message contains "DOCTYPE" |
| C3 | more than 200 attributes; depth over 100 (200 and 100 are accepted) | `JDOMParseException` naming `JAXP00010002` / `JAXP00010006` | `SAXParseException`, same |
| C4 | 100,001 `&amp;` in one document (100,000 are accepted) | `JDOMParseException`, line 1 column 500,009, naming `JAXP00010003` | `SAXParseException`, same |
| C5 | bytes `<a>` `C3 28` `</a>` (invalid UTF-8); bytes `<a>` `E2 82` (truncated); declared `UTF-16` with UTF-8 bytes | `JDOMParseException`: line 1 column 1 "Invalid byte 2 of 2-byte UTF-8 sequence."; line 1 column 1 "Expected byte 3 of 3-byte UTF-8 sequence."; line 1 column 40 "Content is not allowed in prolog." | `SAXParseException`, same |
| C6 | declared encoding the JDK does not know (`FAKE-ENC`) | `java.io.UnsupportedEncodingException`, not wrapped | the same |
| C7 | a namespace B25 refuses: `<a xmlns='1abc'/>`, `<a xmlns='$x'/>`, `<a xmlns='-x'/>`, `<a xmlns=' x'/>`, `<p:a xmlns:p='1x'/>`, an unused declaration `<a xmlns:q='1x'/>`, and the XML 1.1 undeclaration `<?xml version='1.1'?><p:a xmlns:p='urn:x'><b xmlns:p=''/></p:a>` | unchecked `IllegalNameException` | unchecked `IllegalArgumentException` |
| C8 | a processing instruction target with a colon: `<a><?a:b d?></a>` | unchecked `IllegalTargetException` | unchecked `IllegalArgumentException` |
| C9 | XML 1.1 document with a C0 control reference; text holding `]]>` before an empty CDATA section (`<e>]]&gt;<![CDATA[]]></e>`, Appendix D) | unchecked `IllegalDataException` | unchecked `IllegalArgumentException` |
| C10 | `null` stream or reader | `java.net.MalformedURLException` (an `IOException`): `Cannot invoke "String.length()" because "spec" is null` | the same, from the JDK parser; `XmlTreeParser` does not check for null |
| C11 | I/O error while reading | `IOException` | `IOException` |

Accepted by both: a UTF-8 or UTF-16LE byte-order mark; `<a xmlns='x y'/>`; the prefixes
`xmlfoo`, `XMLa`, `XML`, `Xmlns`; `<?xml-stylesheet href='x'?>`; XML 1.1 `&#x85;` and U+2028;
10 MB of text; 100,001 character references. Refused by the JDK parser in both, as row C1:
`<a xmlns='http://www.w3.org/XML/1998/namespace'/>` (column 48) and
`<a xmlns:x='http://www.w3.org/2000/xmlns/'/>` (column 43).

## Appendix D: Text and CDATA nodes from parsing (normative; measured from JDOM 2.0.6.1)

The rule is in Task 2 step 6. Each input is a whole document; the result is the root's content.

| Input | Content |
|---|---|
| `<i>x<![CDATA[]]>y</i>` | `XmlCdata("x")`, `XmlText("y")` |
| `<i>x<![CDATA[]]></i>` | `XmlCdata("x")` |
| `<i><![CDATA[]]>y</i>` | `XmlCdata("")`, `XmlText("y")` |
| `<i><![CDATA[]]></i>` | `XmlCdata("")` |
| `<i><![CDATA[a]]><![CDATA[b]]></i>` | `XmlCdata("a")`, `XmlCdata("b")` |
| `<i><![CDATA[a]]><![CDATA[]]>b</i>` | `XmlCdata("a")`, `XmlCdata("")`, `XmlText("b")` |
| `<i>a<![CDATA[b]]>c</i>` | `XmlText("a")`, `XmlCdata("b")`, `XmlText("c")` |
| `<i><![CDATA[a]]>b<![CDATA[c]]></i>` | `XmlCdata("a")`, `XmlText("b")`, `XmlCdata("c")` |
| `<i>a<![CDATA[]]><![CDATA[b]]>c</i>` | `XmlCdata("a")`, `XmlCdata("b")`, `XmlText("c")` |
| `<i>x<![CDATA[]]><e/>y</i>` | `XmlCdata("x")`, element `e`, `XmlText("y")` |
| `<i>x<![CDATA[]]><!--c-->y</i>` | `XmlCdata("x")`, comment, `XmlText("y")` |
| `<i>a&amp;<![CDATA[]]>&lt;b</i>` | `XmlCdata("a&")`, `XmlText("<b")` |
| `<i><![CDATA[a]]>&amp;</i>` | `XmlCdata("a")`, `XmlText("&")` |
| `<i>x<![CDATA[ ]]>y</i>` | `XmlText("x")`, `XmlCdata(" ")`, `XmlText("y")` |
| `<i>  <![CDATA[]]>  </i>` | `XmlCdata("  ")`, `XmlText("  ")` |
| `<i>a<![CDATA[]]>b<![CDATA[]]>c</i>` | `XmlCdata("a")`, `XmlCdata("b")`, `XmlText("c")` |
| `<i>a\r\nb<![CDATA[c\r\nd]]></i>` | `XmlText("a\nb")`, `XmlCdata("c\nd")` |
| `<e>]]&gt;<![CDATA[]]></e>` | `IllegalArgumentException` (row C9); `<e>]]&gt;<![CDATA[x]]></e>` and `<e>]]&gt;</e>` are accepted |
| `<i>x<!---->y</i>` | `XmlText("x")`, `XmlText("y")`: an empty comment ends the text before it and is dropped, inside and outside the root |
| `<i>x<!----><![CDATA[]]>y</i>` | `XmlText("x")`, `XmlCdata("")`, `XmlText("y")`; likewise `<e>]]&gt;<!----><![CDATA[]]></e>` is accepted |

## Self-review record

- **Spec coverage.** One PR to `release/2026.08`: Global Constraints, commit order. No function
  change: Tasks 1 and 2 (goldens, differential), mechanical-port rule, Task 8 step 3. No silent
  failure: Evidence 2, Review Focus 1 to 5, policy test. AGPL for new files: Global Constraints,
  Task 8 step 1. Container build, install, Playwright: Task 8 steps 3 to 5. #5482 acceptance
  criteria: no `org.jdom2` (Task 7 steps 2 to 4), lock entry gone (step 4), enforcer bans all
  JDOM (step 3), fixtures prove stored XML loads (Task 1 steps 2 to 4), fail-closed protections
  tested (Task 2 step 7), CDS fingerprint stated (Task 7 step 5), no new tree library (Global
  Constraints). #7426: Task 6 step 1.
- **Checked while writing.** Every row of Appendix A, and rows B14, B16, B21, B21a, B22 and the
  Appendix C positions, were run through JDOM 2.0.6.1 on JDK 25.0.5 on 2026-12-21 and matched.
  Class, method, script and document names in the tasks were checked against `4c13d85459`.
- **Verification pass (2026-12-21, after the first draft).** Rechecked against JDOM 2.0.6.1, the
  JDK parser and `4c13d85459`:
  - **The PR so far.** It changes only this document. The one failing check, "Evidence adapters
    and reviewed matrix", also fails on the base commit and on `release/2026.08`.
  - **Dependencies.** No jar on the runtime classpath (324) needs JDOM 2. FreeMarker's optional
    adapter references JDOM 1, which is already banned and absent. `dependency:tree -Dverbose`
    shows `jdom2` only as a direct dependency.
  - **Calls.** Every JDOM method the 47 Java files of the inventory call, overloads included, maps to Task 2's API or
    the Task 3 table, except `getChildText(name, namespace)` in `Jdom2SecurityUnitTest`, which
    Task 2 step 7 rewrites. No caller modifies a returned list, compares namespaces, or locates
    content by equality. Every name argument is a literal.
  - **Exception paths.** No user-visible message carries JDOM text. What changes in server logs
    is listed in Global Constraints.
  - **Parse parity.** Null input, encodings, byte-order marks and JDK limits behave the same
    (Appendix C).
  - **New rules.** These came out of the pass and are now normative:
    - the namespace validation (B25), the PI target colon (B21a), and the text and CDATA rule
      (Appendix D);
    - null handling (B28, B30), attribute replacement and prefix collisions (B26, B27);
    - the refined `pretty` rule 9 with rows A32 to A40, and the null-input row C10.
    The first draft would have missed each of them.
  - **Re-derived values.** The column-name digest, recomputed from `JDBCUtil`'s current
    method, is the same. Task 6 step 3 keeps the colon test, so a null name still throws
    `NullPointerException`.
  - **The archive golden.** It no longer depends on the machine's time zone (Task 1 step 5).
  - **The field policy.** Its regex no longer matches `final` locals.
- **Fact-check pass (2026-12-21, before execution).** Every path, line number, class, method,
  count, script and cross-reference was checked against `4c13d85459` by a separate reader, and
  each finding was confirmed against the code before the plan changed. Corrected:
  - `OntarioMDUnitTest` and `Flowsheet2ActionTest` reach the old builder through `var`; both
    are now ported by name, where `OntarioMDUnitTest` would have stopped compiling in Task 7.
  - The deletion rule now lists every outputter set-up line the table removes.
  - Comments and Javadoc that name JDOM each have an owning task, and Task 8 checks for them.
  - The `addAttributeifValueNotNull` Javadoc names `NullPointerException` (measured).
  - The rule-save golden holds 5 lines with a carriage return, not 2 (measured).
  - The rule-save test is an integration test, because its harness is.
  - The measurement-export fixture mocks `ValidationsDao` and sets the four measurement
    fields, which have no null guard.
  - The security test's mapping of today's eight cases, `HostileHl7Xml.requestCount()`, and
    the parser's construction-time probe.
  - The BDD lint is given the new files; Task 4 runs every test of the rule classes.
  - The SQL names come from the V1 baseline schema.
- **Known limits of this plan.** The appendix covers the cases probed, not every case; the
  differential test of Task 2 step 8 is the arbiter and says what to do when it disagrees.
  No implementation
  step has been run: the tests of Task 1 are described, not yet written or passing.
