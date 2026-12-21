# JDOM2 Removal Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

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
| 30 production files, four JSPs, groups A to D | 30 production files (28 Java, 2 JSP) and 19 test files at `4c13d85459` | Recounted. The issue's inventory omits `flowsheet/Flowsheet2Action.java` and `util/JDBCUtil.java`. |
| Serialization sites: seven | Nine | The issue omits `Flowsheet2Action.saveRule` (rewrites a stored flowsheet) and `OntarioMD.envelope` (a SOAP request). |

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

The exact output, tree and parser behaviour that the new code must reproduce is in Appendices A
to C. Those appendices are normative.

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

- **One pull request**, base `release/2026.08`, head `claude/youthful-brahmagupta-v7xny3`
  (branched from `4c13d85459`). Never rebase, amend, force-push or use `--no-verify`. If the base
  moves, merge it in (`git fetch origin release/2026.08 && git merge --no-edit FETCH_HEAD`).
- **Commits:** Conventional Commits, signed off (`git commit -s`), ending with the attribution
  trailer lines the session supplies. No other model identifier anywhere.
- **No behaviour change.** Golden files created in Task 1 are never edited by a later task. A
  later task that needs a golden to change has found a defect in the new code: fix the code.
- **Mechanical port.** In a ported method, change types, imports and the calls listed in the
  mapping table (Task 3). Do not reorder statements, merge branches, rename variables or "tidy".
  The only deletions allowed are the unused `XMLOutputter outp` local at
  `MeasurementTemplateFlowSheetConfig` line 927 and the two `outp` lines of `EditFlowsheet.jsp`
  (264, 265), whose one use moves inline.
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
  underscore; `@Tag("unit")`; no `@author`; `@since 2026-12-21` on new public types; no PHI in
  logs or fixtures; fixture names start with `FAKE`; never edit `.github/`, `database/`,
  `docs/static/` or the dated audit documents.
- **XML content is never logged.** A parse failure logs what it logs today: exception class,
  line and column.
- **Tree nodes are not thread-safe.** Never store an `XmlDocument`, `XmlElement` or
  `XmlTreeParser` in a static field or in a field of a shared (Spring singleton) object.
- **Toolchain:** `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 PATH=$JAVA_HOME/bin:$PATH`.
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
- Create: `src/test/java/io/github/carlos_emr/carlos/flowsheet/Flowsheet2ActionRuleSaveXmlUnitTest.java`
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

- [ ] **Step 2: Rule saves into a stored flowsheet (`Flowsheet2ActionRuleSaveXmlUnitTest`)**

  Reuse the harness of `Flowsheet2ActionTest`. Stored fixture (one Java string, `\n` line ends):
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
      assertThat(config.validateFlowsheet(saved)).isNull();            // still namespaced: the loader refuses it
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

  Reuse the harness of `ReportTemplateEmptyParameterUnitTest` (it captures `setTemplateXml`).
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
  | `shouldExportMeasurementType_asIndentedXml` | `new ExportMeasurementType().export(bean)` for a bean with every validation field set, and one with all optional fields null | `measurement-export-full.xml`, `measurement-export-minimal.xml` |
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
  `TableModification.getResultSet()`.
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
  T='Flowsheet2ActionRuleSaveXmlUnitTest,ReportTemplateStoredXmlUnitTest,FlowsheetXmlTextUnitTest,ArchiveDeletedRecordsXmlUnitTest,DSGuidelineFactoryXmlOrderUnitTest,OntarioMDUnitTest,JDBCUtilUnitTest'
  mvn -B -ntp test -Dtest="$T" -Dcarlos.xmlGolden.write=true   # expected: golden tests FAIL with "golden written"
  mvn -B -ntp test -Dtest="$T"                                  # expected: BUILD SUCCESS
  mvn -B -ntp test -Dtest="$T"                                  # again: BUILD SUCCESS, `git status` shows no golden changed
  grep -c $'\r' src/test/resources/xml/tree-parity/flowsheet-warning-saved.xml   # expected: 2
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
public record XmlNamespace(String prefix, String uri) {
    public static final XmlNamespace NONE;               // ("", "")
    public static final XmlNamespace XML;                // ("xml", "http://www.w3.org/XML/1998/namespace")
    public static XmlNamespace of(String prefix, String uri);   // null means ""
    public static XmlNamespace of(String uri);                  // default namespace
}
public sealed interface XmlContent permits XmlElement, XmlText, XmlCdata, XmlComment, XmlProcessingInstruction {
    String getValue();
}
public record XmlText(String text) implements XmlContent {}
public record XmlCdata(String text) implements XmlContent {}                      // refuses "]]>"
public record XmlComment(String text) implements XmlContent {}                    // refuses "--" and a trailing '-'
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
  ```
  Implementation notes that the signatures do not settle: attributes and content are
  `ArrayList`s; an element holds its parent (element or document) so `detach()` works and a
  second `addContent` of the same element throws `IllegalArgumentException`; leaf nodes are
  immutable and hold no parent. `XmlElement.toXml` and `XmlDocument.toXml` delegate to
  `XmlTreeWriter`.

- [ ] **Step 4: `XmlTreeWriterUnitTest`, failing**

  One parameterized case per row of Appendix A (A1 to A31): build or parse the input as the row
  says, call `toXml` with the row's format, `isEqualTo` the row's expected string. Write expected
  strings with Java escapes exactly as the appendix prints them.

- [ ] **Step 5: Implement `XmlTreeWriter`** to the rules of Appendix A. Run step 4. Expected: PASS.

- [ ] **Step 6: `XmlTreeParserUnitTest`, failing, then implement `XmlTreeParser`**

  ```java
  @Test void shouldKeepDocumentOrder_forAttributesAndContent()                 // Appendix A2 input: structure then raw output
  @Test void shouldKeepCdataCommentsAndInstructions_asSeparateNodes()          // content kinds of A5 input: Text, Cdata, Text, Comment, PI, Element, Element, Element
  @Test void shouldMergeAdjacentCharacters_intoOneTextNode()                   // "<r>a&amp;b&#65;c</r>" has one XmlText "a&bAc"
  @Test void shouldHonourDeclaredEncodingAndByteOrderMark_forByteInput()       // UTF-8 BOM + "<a/>"; ISO-8859-1 declared bytes with 0xE9 read as "\u00e9"
  @Test void shouldThrowIoException_whenInputIsNull()                          // both overloads
  @Test void shouldThrowSaxParseExceptionWithPosition_whenXmlIsMalformed()     // "<a><b></a>": SAXParseException, line 1, column 9
  @ParameterizedTest void shouldRefuse_whenXmlIsNotWellFormed(String xml)      // "", "<a:b/>", "<a>&nbsp;</a>", "<a/><b/>", "<a>&#1;</a>"
  @Test void shouldThrowIllegalArgument_whenXml11DocumentHoldsAControlCharacter()   // "<?xml version='1.1'?><a>&#1;</a>": unchecked, as JDOM did
  @Test void shouldPrintNothingToStandardError_whenParsingFails()              // swap System.err, parse "<a", assert no bytes written
  @Test void shouldParseEveryBundledResource_theOldReaderAccepted()            // the resource list of Jdom2SecurityUnitTest's last test
  ```
  Parser configuration, all applied in the constructor, any failure wrapped in
  `IllegalStateException("Failed to configure secure XML parsing", cause)`:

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
  Namespace declarations come from `startPrefixMapping`; qualified names from `qName`. Text is
  buffered and flushed as one `XmlText` at the next non-text event; characters between
  `startCDATA` and `endCDATA` become one `XmlCdata`. Comments and processing instructions before
  and after the root go into the document. `IOException` and `SAXException` pass through
  unwrapped. `IllegalArgumentException` from node construction is not caught.

- [ ] **Step 7: `XmlTreeParserSecurityUnitTest` (re-homes the eight cases of `Jdom2SecurityUnitTest`)**

  ```java
  @Test void shouldFailCreation_whenAProtectionCannotBeApplied()                // mockStatic SAXParserFactory.newDefaultInstance to a factory whose setFeature throws
      assertThatThrownBy(XmlTreeParser::new).isInstanceOf(IllegalStateException.class).hasMessage("Failed to configure secure XML parsing");
  @ParameterizedTest void shouldRejectDoctype_beforeResolvingAnyEntity(String xml)   // the same documents as today, built with HostileHl7Xml-style
      assertThatThrownBy(() -> parser.parse(new StringReader(xml))).isInstanceOf(SAXException.class).hasMessageContaining("DOCTYPE");
      assertThat(observer.connections()).isZero(); assertThat(markerRead).isFalse();   // loopback observer and synthetic marker file only
  @Test void shouldLeaveXIncludeUnexpanded_withExternalHref()                    // one child named "include", href kept
  @Test void shouldKeepProtections_whenParserIsReusedAfterSuccessAndFailure()
  @Test void shouldEnforceJdkLimits_forAttributeCountAndDepth()                  // 201 attributes; depth 101: SAXParseException naming JAXP00010002 / JAXP00010006
  @Test void shouldPreserveNamespacesCdataUnicodeAndEscapes_whenXmlIsRoundTripped()   // same document and assertions as today
  @Test void shouldUseTheJdkParser_notADiscoveredProvider()
  ```
  Never contact a public host. Run all Task 2 unit tests. Expected: PASS.

- [ ] **Step 8: `XmlTreeJdomParityUnitTest` (temporary, the differential proof)**

  It imports `org.jdom2`. For each case compare, for the document and for its root element, in
  `raw`, `raw+expandEmpty`, `raw+literalSupplementary` and `pretty`: the new `toXml` against
  `XMLOutputter.outputString` with the matching `Format` (`setExpandEmptyElements(true)`,
  `setEscapeStrategy(c -> false)`, `Format.getPrettyFormat()`); plus a structural dump of both
  trees (kind, qualified name, namespace URI, attributes in order, declared namespaces sorted,
  text).

  | Corpus | Cases |
  |---|---|
  | `shouldMatchJdom_forEveryXmlFileInTheSourceTree` | every `*.xml` under `src/main/resources` (94) and `src/main/webapp` (34). A file the JDOM secure builder refuses must be refused by `XmlTreeParser` too; 19 carry a `DOCTYPE` and are refused by both. Assert at least 100 files were compared, so an empty walk cannot pass. |
  | `shouldMatchJdom_forGeneratedTrees` | 3,000 trees from `new Random(seed)` for seeds 1 to 3,000, built through both APIs from one operation list: depth up to 6; names from `a b item rule x-y _z`; no, default and prefixed namespaces, re-declarations and `xmlns=""`; 0 to 5 attributes in random order, some prefixed; text from an alphabet of ``< > & " ' \n \r \t`` space, U+00A0, U+0085, U+2028, U+1F600, `é`; whitespace-only text; CDATA; comments; processing instructions; `xml:space="preserve"` and `"default"`; `setText("")`; attribute replace and remove. |
  | `shouldMatchJdom_afterReparsingGeneratedTrees` | each generated tree written by JDOM raw, parsed by both parsers, compared again. |
  | `shouldThrowLikeJdom_forIllegalInput` | for each call in step 3's illegal list plus 500 random names and strings: both throw `IllegalArgumentException`, or both `NullPointerException`, or both accept. |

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
  clauses; the others catch `Exception` and do not change. `LimitedUseLookup.makeLUNote` and
  `getVal` take `XmlElement`.
- [ ] **Step 2: Port `CumulativeLabValues3.jsp`.** Replace the two page imports
  `org.jdom2.*` and `org.jdom2.input.*` with one
  `io.github.carlos_emr.carlos.utility.xml.tree.*`; change the three types in lines 102 to 110 by
  the table. Nothing else.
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
`src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp`;
tests `flowsheet/Flowsheet2ActionTest.java`, `commn/web/FlowSheetCustomTemplateUnitTest.java`,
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
  keeps its `IllegalArgumentException` catch, and stores `document.toXml(XmlFormat.raw())`; the
  Javadoc at line 1679 names `IllegalArgumentException` instead of the JDOM type. Do not touch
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
  mvn -B -ntp test -Dtest='Flowsheet*,FlowSheet*,*Flowsheet*,RecommendationUnitTest,TargetColourUnitTest,Batch8b2CharacterizationTest,Xml*UnitTest'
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
`util/UtilXML.java` (comment at line 336 only); tests `utility/OntarioMDUnitTest.java` if it
names a JDOM type.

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
  `return !XmlCharacters.isNcName(name);`.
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
      //   ^\s*(private|protected|public|static|final)[^(=]*\bXml(Element|Document|TreeParser)\b\s+\w+\s*(=|;)
      // (zero matches for the JDOM equivalents today, apart from the deleted ResultSetBuilder)
  ```
  Run it. Expected: FAIL, naming `XmlUtils.java`, the two deleted tests and `pom.xml`.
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
  git diff --stat dependencies-lock.json                   # exactly the 8-line jdom2 entry removed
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
    fingerprint, so finish or cancel CDS imports before upgrading, as for any upgrade."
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
  bash scripts/lint/check-bdd-test-naming.sh
  git grep -n "org\.jdom" -- src dependencies-lock.json   # only JdomRemovalPolicyUnitTest
  git grep -n -i "jdom" -- pom.xml                         # only the ban-obsolete-jdom enforcer execution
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
  the same database and perform the same actions: create a flowsheet in the editor, add a warning
  and a target to one item, customize an item for one patient, upload the fixture report template,
  open and save it unchanged, unlink a lab (archives a routing row). Then compare:
  ```sql
  SELECT id, SHA2(xml_content,256) FROM FlowSheetUserCreated ORDER BY id;
  SELECT id, SHA2(payload,256) FROM FlowSheetCustomization ORDER BY id;
  SELECT templateid, SHA2(templatexml,256) FROM reportTemplates ORDER BY templateid;
  SELECT id, SHA2(resultSet,256) FROM table_modification ORDER BY id;
  ```
  Take the real table and column names from the entities. Expected: identical hashes for the two
  WARs. Save both result sets for the PR description.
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
9. **`pretty`:** indent two spaces per level, line break CRLF. Consecutive text and CDATA nodes
   form a run; a run is trimmed of XML white space (space, TAB, CR, LF) at its two ends and
   dropped when nothing remains. An element with no remaining content is empty (rule 4); with
   exactly one run it is written on one line; otherwise each run or node goes on its own line one
   level deeper and the end tag on its own line. `xml:space="preserve"` switches to `raw` for that
   element's content; `xml:space="default"` switches back.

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
| B11 | `setAttribute(n, null)` | `NullPointerException` |
| B12 | illegal element or attribute name (not an NCName; attribute named `xmlns`) | `IllegalArgumentException` |
| B13 | `removeAttribute(n)`, `removeChildren(n)` | `true` when something was removed |
| B14 | `getText()` | concatenation of direct `XmlText` and `XmlCdata` children; `""` when none |
| B15 | `getTextTrim()`, `getChildTextTrim(n)` | `getText().trim()`; `getChildText*` is `null` when the child is absent and `""` when it is empty |
| B16 | `getValue()` | element: text of all descendant text and CDATA nodes in order (`<m>a<b>B</b>c</m>` is `aBc`); leaf: its text or data |
| B17 | `setText(s)` | removes all content; adds one `XmlText(s)` unless `s` is `null` |
| B18 | `addContent(element that has a parent)` | `IllegalArgumentException`; allowed after `detach()` |
| B19 | `detach()` | removes the element from its parent element or document; returns it |
| B20 | `setNamespace(null)` | `NONE`; `getNamespaceURI()` is `""` for no namespace |
| B21 | `addNamespaceDeclaration(ns)` | records the binding and returns `true`, including for the element's own namespace, `NONE` on a no-namespace element, and `XML` (the writer decides what is written); returns `false` when that exact binding was already added; throws `IllegalArgumentException` when the prefix is bound to another URI by the element's own namespace (so `NONE` on an element in a default namespace throws), by an earlier declaration or by one of its attributes |
| B21a | `new XmlComment(s)`, `new XmlProcessingInstruction(target, data)` | a comment containing `--` or ending in `-` is refused; a target that is not an NCName or equals `xml` in any letter case is refused; data containing `?>` is refused; empty data is allowed; all `IllegalArgumentException` |
| B22 | `getNamespacesInScope()` | the element's own namespace first, then every other binding in scope ordered by prefix, including `""` to `""` when no default namespace is bound, and `xml`. For `<r xmlns:a='urn:a'><b:e xmlns:b='urn:b' xmlns:z='urn:z'/><f xmlns='urn:d'/></r>`: `b:e` gives `b`, `""`, `a`, `xml`, `z`; `f` gives `""` (to `urn:d`), `a`, `xml` |
| B23 | `XmlDocument.getRootElement()` with no root | `IllegalStateException("Root element not set")`; adding a second root throws `IllegalArgumentException` |
| B24 | `detachRootElement()`, `removeContent()`, `setRootElement(e)` | as named; `removeContent()` returns what it removed |

## Appendix C: Parse failures (normative)

| Input | JDOM today | New parser |
|---|---|---|
| not well formed, undeclared prefix, undefined entity, two roots, illegal character reference, empty | `JDOMParseException` (cause `SAXParseException`), line and column. Measured: `<a><b></a>` line 1 column 9; `<flowsheet>\n<item></flowsheet>` line 2 column 9; empty input line 1 column 1 | `SAXParseException`, same line and column |
| any `<!DOCTYPE` | `JDOMParseException`, message contains "DOCTYPE" | `SAXParseException`, message contains "DOCTYPE" |
| more than 200 attributes; depth over 100 | `JDOMParseException` naming `JAXP00010002` / `JAXP00010006` | `SAXParseException`, same |
| `null` stream or reader | `java.net.MalformedURLException` (an `IOException`) | `IOException("XML input is unavailable")` |
| XML 1.1 document with a C0 control reference | unchecked `IllegalDataException` (an `IllegalArgumentException`) | unchecked `IllegalArgumentException` |
| I/O error while reading | `IOException` | `IOException` |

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
- **Known limits of this plan.** The appendix covers the cases probed, not every case; the
  differential test of Task 2 step 8 is the arbiter and says what to do when it disagrees.
  Table and column names in Task 8 step 3 are to be read from the entities. No implementation
  step has been run: the tests of Task 1 are described, not yet written or passing.
