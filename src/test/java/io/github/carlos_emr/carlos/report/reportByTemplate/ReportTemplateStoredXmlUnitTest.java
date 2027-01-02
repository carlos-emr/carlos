/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.xml.XmlGoldens;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Freezes the template text that Report by Template stores when an administrator uploads or saves
 * a report (#5482): attribute order, {@code <x />} for empty elements, CRLF, the {@code >=}
 * unescape bridge, literal supplementary characters, prefixed namespaces and repaired parameters.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("report")
class ReportTemplateStoredXmlUnitTest extends CarlosUnitTestBase {

    private static final String OPERATORS = "<report title='FAKE operators' description='FAKE d' active='1'>"
            + "<type>SQL</type><query>select demographic_no\n"
            + "from demographic\n"
            + "where a >= 1 and b <= 2 and c <> 3 && d</query></report>";

    private final AtomicReference<ReportTemplates> stored = new AtomicReference<>();
    private final Map<Integer, ReportTemplates> rows = new HashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(17);
    private final LoggedInInfo info = new LoggedInInfo();
    private ReportTemplatesDao dao;
    private RBTGroupDao groups;
    private SecurityInfoManager security;
    private PlatformTransactionManager transactions;

    @BeforeEach
    void templates() {
        dao = mock(ReportTemplatesDao.class);
        groups = mock(RBTGroupDao.class);
        security = mock(SecurityInfoManager.class);
        transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(dao.find(anyInt())).thenAnswer(call -> rows.get((Integer) call.getArgument(0)));
        when(dao.find(any(Object.class))).thenAnswer(call -> rows.get((Integer) call.getArgument(0)));
        doAnswer(call -> {
            ReportTemplates row = call.getArgument(0);
            row.setId(nextId.getAndIncrement());
            stored.set(row);
            rows.put(row.getId(), row);
            return null;
        }).when(dao).persist(any(ReportTemplates.class));
    }

    private ReportManager newManager() {
        return new ReportManager(dao, groups, security, transactions);
    }

    /** Saves through the same two calls the editor makes and returns the stored text. */
    private String saveAndCapture(String xml) throws Exception {
        return saveAndCapture(xml, document -> { });
    }

    private String saveAndCapture(String xml, java.util.function.Consumer<io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument> adjust) throws Exception {
        var manager = newManager();
        var document = manager.readXml(xml);
        adjust.accept(document);
        assertThat(manager.addUpdateTemplate(null, null, document, info)).isEqualTo("Saved Successfully");
        assertThat(stored.get()).isNotNull();
        return stored.get().getTemplateXml();
    }

    // Wiki examples at 89ffc6a41aa8, with the local title from #7838.
    @ParameterizedTest
    @CsvSource({"office0.xml, Office example", "desk-pair-local.xml, Desk pair - local numbers"})
    void shouldStoreOneReportAndReopenItsXml_whenUploadingTrainingExample(String filename, String title) throws Exception {
        try (var stream = getClass().getResourceAsStream("/report-by-template/" + filename)) {
            assertThat(stream).isNotNull();
            String xml = new String(stream.readAllBytes(), StandardCharsets.UTF_8).strip();

            assertThat(upload(xml)).isEqualTo("Saved Successfully");
            assertThat(rows).hasSize(1);
            assertThat(stored.get().getTemplateTitle()).isEqualTo(title);
            String reopened = newManager().getTemplateXml(stored.get().getId().toString());
            assertThat(reopened).isEqualToNormalizingNewlines(xml);
        }
    }

    @Test
    void shouldKeepAttributeOrderAndEmptyElementForm_forPlainTemplate() throws Exception {
        String xml = "<report title='FAKE' description='d' active='1' zeta='z' alpha='a'>"
                + "<type>SQL</type><query>select demographic_no from demographic</query>"
                + "<param id='pick' type='list' description='Pick one'>"
                + "<choice id='a'>Alpha</choice><choice id='b'>Beta</choice></param>"
                + "<empty/><blank></blank></report>";

        XmlGoldens.assertMatches("report-plain.xml", saveAndCapture(xml));
    }

    @Test
    void shouldKeepSqlOperators_forQueryWithComparisons() throws Exception {
        XmlGoldens.assertMatches("report-operators.xml", saveAndCapture(OPERATORS));
    }

    @Test
    void shouldKeepCdataCommentsAndInstructions_forAnnotatedTemplate() throws Exception {
        String xml = "<report title='FAKE annotated' description='d'><type>SQL</type>"
                + "<query>select demographic_no from demographic</query><!-- note --><?keep me?></report>";

        XmlGoldens.assertMatches("report-annotated.xml", saveAndCapture(xml, ReportTemplateStoredXmlUnitTest::useCdataQuery));
    }

    /**
     * The reader keeps {@code <![CDATA[} as text and an upload replaces a section by its content, so CDATA
     * cannot arrive through submitted text; a document built in code is the only way to freeze how it is written.
     * This is the one place the file builds CDATA.
     */
    private static void useCdataQuery(io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument document) {
        document.getRootElement().getChild("report").getChild("query")
                .setContent(new io.github.carlos_emr.carlos.utility.xml.tree.XmlCdata("select demographic_no from demographic where 1 < 2"));
    }

    @Test
    void shouldWriteSupplementaryCharactersLiterally_forEmojiInDescription() throws Exception {
        String xml = "<report title='FAKE emoji' description='FAKE \uD83D\uDE00 grin'><type>SQL</type>"
                + "<query>select demographic_no from demographic</query><notes>text \uD83D\uDE00 end</notes></report>";

        XmlGoldens.assertMatches("report-supplementary.xml", saveAndCapture(xml));
    }

    @Test
    void shouldRepairEmptyParameter_forParamWrittenInsideText() throws Exception {
        String xml = "<report title='FAKE repaired' description='d'><type>SQL</type>"
                + "<query>select '{pick}' from demographic</query>"
                + "<param id='pick' type='text' description='Choice'/>"
                + "<!-- <param id='fake' type='text' description='Fake'/> --></report>";

        XmlGoldens.assertMatches("report-repaired-param.xml", saveAndCapture(xml));
    }

    @Test
    void shouldKeepPrefixedNamespaces_forNamespacedReportList() throws Exception {
        String xml = "<report-list xmlns:p=\"urn:p\" xmlns:q=\"urn:q\">"
                + "<p:report title=\"FAKE ns\" description=\"d\"><type>SQL</type>"
                + "<query>select '{pick}' from demographic</query>"
                + "<param id=\"pick\" type=\"text\" description=\"Choice\"/></p:report></report-list>";

        XmlGoldens.assertMatches("report-namespaced.xml", saveAndCapture(xml));
    }

    @Test
    void shouldStoreIdenticalText_whenTemplateIsSavedTwice() throws Exception {
        String first = saveAndCapture(OPERATORS);
        String second = saveAndCapture(first);

        XmlGoldens.assertMatches("report-operators-resaved.xml", second);
        assertThat(second).isEqualTo(first);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "select concat('<b>',last_name,'</b>') from demographic",
            "select last_name from demographic where last_name <> '<b>' and patient_status = 'AC' and first_name <> '</b>'",
            "select replace(last_name,'<b>x</b>','') from demographic",
            "select '<param id=\"FAKE\">', '</param>' from demographic",
            "select 'a]]>b', '<br>', '<br/>' from demographic where demographic_no < 3"})
    void shouldStoreTheWholeQuery_whenItHoldsTags(String sql) throws Exception {
        String xml = saveAndCapture(report(sql));

        assertThat(stored.get().getTemplateSql()).isEqualTo(sql);
        assertSavingUnchangedKeeps(sql, xml);
    }

    @Test
    void shouldRunTheWholeParameterQuery_whenItHoldsAPairOfTags() throws Exception {
        String sql = "select concat('<b>',last_name,'</b>') from demographic where patient_status = 'AC'";
        saveAndCapture("<report title='FAKE tags' description='d'><type>SQL</type>"
                + "<query>select '{pick}' from demographic</query><param id='pick' type='list' description='Pick'>"
                + "<param-query>" + sql + "</param-query></param></report>");

        assertThat(parameterQueryRun()).isEqualTo(sql);
    }

    @ParameterizedTest
    @ValueSource(strings = {"query", "param-query"})
    void shouldRefuseTheTemplate_whenAStatementStillHoldsElements(String element) throws Exception {
        var manager = newManager();
        var document = manager.readXml("<report title='FAKE elements' description='d'><type>SQL</type>"
                + "<query>select '{pick}' from demographic</query><param id='pick' type='list' description='Pick'>"
                + "<param-query>select last_name from demographic</param-query></param></report>");
        document.getRootElement().getDescendants(element).getFirst()
                .addContent(new io.github.carlos_emr.carlos.utility.xml.tree.XmlElement("b").setText("FAKE"));

        assertThat(manager.addUpdateTemplate(null, null, document, info))
                .startsWith("Error: The <" + element + ">").contains("tags");
        assertThat(stored.get()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "select replace(replace(last_name,'&lt;','<'),'&gt;','>') from demographic",
            "select last_name from demographic where last_name like '%&lt;%'",
            "select concat(last_name,'&lt;/b&gt;') from demographic",
            "select concat('&lt;b&gt;',last_name,'&lt;/b&gt;') from demographic",
            "select '&quot;', '&apos;', '&amp;', '&amp;lt;' from demographic",
            "select concat(\"it's \",last_name) from demographic where demographic_no >= 1 && demographic_no <> 3"})
    void shouldKeepCharacterCodesInTheQuery_whenTheTemplateIsSavedUnchanged(String sql) throws Exception {
        String xml = saveAndCapture(report(sql));

        assertThat(stored.get().getTemplateSql()).isEqualTo(sql);
        assertSavingUnchangedKeeps(sql, xml);
    }

    @Test
    void shouldRunTheParameterQueryAsWritten_whenItHoldsCharacterCodes() throws Exception {
        String sql = "select last_name from demographic where last_name <> '&lt;' and first_name <> '&quot;'";
        saveAndCapture("<report title='FAKE codes' description='d'><type>SQL</type>"
                + "<query>select '{pick}' from demographic</query><param id='pick' type='list' description='Pick'>"
                + "<param-query>" + sql + "</param-query></param></report>");

        assertThat(parameterQueryRun()).isEqualTo(sql);
    }

    /** The usual double-quoted form with codes, the single-quoted form without, and both with an empty parameter. */
    @ParameterizedTest
    @ValueSource(strings = {
            "<report title=\"say &quot;hi&quot;\" description=\"FAKE &quot;q&quot;, it&apos;s\"><type>SQL</type>"
                    + "<query>select '{pick}' from demographic</query>"
                    + "<param id=\"pick\" type=\"list\" description=\"The &quot;first&quot; one\">"
                    + "<choice id=\"Plan &quot;B&quot;\">Plan \"B\"</choice></param></report>",
            "<report title='say \"hi\"' description='FAKE \"q\", it&apos;s'><type>SQL</type>"
                    + "<query>select '{pick}' from demographic</query>"
                    + "<param id='pick' type='list' description='The \"first\" one'>"
                    + "<choice id='Plan \"B\"'>Plan \"B\"</choice></param></report>"})
    void shouldKeepQuotes_inTitlesPromptsAndChoiceValues(String template) throws Exception {
        String xml = saveAndCapture(template);
        String id = String.valueOf(stored.get().getId());

        for (int save = 0; save < 3; save++) {
            assertThat(stored.get().getTemplateTitle()).isEqualTo("say \"hi\"");
            assertThat(stored.get().getTemplateDescription()).isEqualTo("FAKE \"q\", it's");
            assertThat(stored.get().getTemplateXml()).isEqualTo(xml);
            var parameter = (Parameter) newManager().getReportTemplate(id).getParameters().getFirst();
            assertThat(parameter.getParamDescription()).isEqualTo("The \"first\" one");
            var choice = (Choice) parameter.getParamChoices().getFirst();
            assertThat(choice.getChoiceId()).isEqualTo("Plan \"B\"");
            assertThat(choice.getChoiceText()).isEqualTo("Plan \"B\"");
            assertThat(newManager().updateTemplate(null, id, stored.get().getTemplateXml(), info))
                    .isEqualTo("Saved Successfully");
        }
    }

    /** The page submits the value of a choice, so a code left in it would match nothing in the database. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "Age &lt; 18 or &gt; 65 | Age < 18 or > 65",
            "&lt;18 | <18",
            "&gt;=65 | >=65",
            "&lt;All&gt; | <All>",
            "&lt;b&gt;FAKE&lt;/b&gt; | <b>FAKE</b>",
            "FAKE &lt;/choice&gt; | FAKE </choice>",
            "FAKE &lt;query&gt; | FAKE <query>",
            "FAKE ]]&gt; | FAKE ]]>",
            "A &amp; B | A & B",
            "&amp;lt; | &lt;",
            "&quot;B&quot;, it&apos;s | \"B\", it's",
            "FAK&#201; F&#xe9;e&#9;3 | FAK\u00c9 F\u00e9e\t3",
            "A & B, &nbsp; &#0; &#x110000; &#99999999999; | A & B, &nbsp; &#0; &#x110000; &#99999999999;"})
    void shouldReadCharacterCodes_inTitlesPromptsAndChoicesOfTheEditor(String written, String meant) throws Exception {
        String xml = saveAndCapture("<report title=\"" + written + "\" description=\"" + written + "\"><type>SQL</type>"
                + "<query>select '{pick}' from demographic</query>"
                + "<param id=\"pick\" type=\"list\" description=\"" + written + "\">"
                + "<choice id=\"" + written + "\">" + written + "</choice></param></report>");
        String id = String.valueOf(stored.get().getId());

        for (int save = 0; save < 3; save++) {
            assertThat(stored.get().getTemplateXml()).isEqualTo(xml);
            assertThat(stored.get().getTemplateTitle()).isEqualTo(meant);
            assertThat(stored.get().getTemplateDescription()).isEqualTo(meant);
            var parameter = (Parameter) newManager().getReportTemplate(id).getParameters().getFirst();
            assertThat(parameter.getParamDescription()).isEqualTo(meant);
            var choice = (Choice) parameter.getParamChoices().getFirst();
            assertThat(choice.getChoiceId()).isEqualTo(meant);
            assertThat(choice.getChoiceText()).isEqualTo(meant);
            assertThat(newManager().updateTemplate(null, id, stored.get().getTemplateXml(), info))
                    .isEqualTo("Saved Successfully");
        }
    }

    /** Rows saved before hold plain signs in their labels; opening and saving one must not rewrite it. */
    @Test
    void shouldKeepTheStoredSpelling_whenLabelsHoldPlainSigns() throws Exception {
        String xml = "<report title=\"FAKE < 18 & > 3\" description=\"d\"><type>SQL</type>"
                + "<query>select '{pick}' from demographic where demographic_no < 3</query>"
                + "<param id=\"pick\" type=\"list\" description=\"Age < 18\"><choice id=\"<18\">Under 18 (< 18)</choice>"
                + "<choice id=\"<All>\"><All></choice></param></report>";

        assertThat(saveAndCapture(xml)).isEqualTo(xml);

        var parameter = (Parameter) newManager().getReportTemplate(String.valueOf(stored.get().getId()))
                .getParameters().getFirst();
        assertThat(((Choice) parameter.getParamChoices().get(0)).getChoiceId()).isEqualTo("<18");
        assertThat(((Choice) parameter.getParamChoices().get(1)).getChoiceText()).isEqualTo("<All>");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "The &quot;first&quot; one | The \"first\" one", "Age &lt; 18 | Age < 18"})
    void shouldReadCharacterCodes_inThePromptOfAnEmptyParameter(String written, String meant) throws Exception {
        saveAndCapture("<report title='FAKE prompt' description='d'><type>SQL</type>"
                + "<query>select '{pick}' from demographic</query>"
                + "<param id=\"pick\" type=\"text\" description=\"" + written + "\"/></report>");

        var parameter = (Parameter) newManager().getReportTemplate(String.valueOf(stored.get().getId()))
                .getParameters().getFirst();
        assertThat(parameter.getParamDescription()).isEqualTo(meant);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "demographic_no &lt; 3 and last_name = 'A &amp; B' | demographic_no < 3 and last_name = 'A & B'",
            "demographic_no &gt;= 3 and last_name = &quot;O&apos;Fake&quot; | demographic_no >= 3 and last_name = \"O'Fake\"",
            "demographic_no &lt;&gt; 3 and last_name &lt;&gt; '&lt;b&gt;FAKE&lt;/b&gt;' | demographic_no <> 3 and last_name <> '<b>FAKE</b>'",
            "demographic_no &lt; 3 and last_name = '&amp;lt;' | demographic_no < 3 and last_name = '&lt;'",
            "demographic_no &#60; 3 and last_name <![CDATA[<> '<b>&amp;</b>']]> | demographic_no < 3 and last_name <> '<b>&amp;</b>'"})
    void shouldReadCharacterCodes_inTheQueryOfAnUploadedFile(String written, String meant) {
        String select = "select last_name from demographic where ";

        assertThat(upload(report(select + written))).isEqualTo("Saved Successfully");

        assertThat(stored.get().getTemplateSql()).isEqualTo(select + meant);
        assertThat(stored.get().getTemplateXml()).contains("<query>" + select + meant + "</query>");
        assertSavingUnchangedKeeps(select + meant, stored.get().getTemplateXml());
    }

    @Test
    void shouldReadCdataSections_aroundEachStatement() throws Exception {
        String query = "select concat('<b>',last_name,'</b>') from demographic where demographic_no < 3 && last_name <> '{pick}'";
        String parameterQuery = "select last_name from demographic where demographic_no < 9";

        assertThat(upload("<report title='FAKE cdata' description='d'><type>SQL</type>"
                + "<query>\n<![CDATA[" + query + "]]>\n</query><param id='pick' type='list' description='Pick'>"
                + "<param-query><![CDATA[" + parameterQuery + "]]></param-query></param></report>"))
                .isEqualTo("Saved Successfully");

        assertThat(stored.get().getTemplateSql()).isEqualTo("\n" + query + "\n");
        assertThat(parameterQueryRun()).isEqualTo(parameterQuery);
        assertSavingUnchangedKeeps("\n" + query + "\n", stored.get().getTemplateXml());
    }

    /** XML writers put a carriage return as a code, which the stored copy would show as text. */
    @Test
    void shouldReadLineEnds_writtenAsCodes() {
        assertThat(upload(report("select last_name&#13;\nfrom demographic&#xD;&#xA;where demographic_no &lt; 3")))
                .isEqualTo("Saved Successfully");

        assertSavingUnchangedKeeps("select last_name\nfrom demographic\nwhere demographic_no < 3",
                stored.get().getTemplateXml());
    }

    @Test
    void shouldReadCharacterCodes_inTheLabelsOfAnUploadedFile() {
        assertThat(upload("<report title=\"FAKE A &amp; B\" description=\"Age &lt; 18, &lt;b&gt;\"><type>SQL</type>"
                + "<query>select '{pick}' from demographic</query>"
                + "<param id=\"pick\" type=\"list\" description=\"A &amp; B\">"
                + "<choice id=\"A &amp; B\">Age &gt;= 18</choice><choice id=\"tag\">&lt;/b&gt;</choice></param></report>"))
                .isEqualTo("Saved Successfully");

        String id = String.valueOf(stored.get().getId());
        for (int save = 0; save < 2; save++) {
            assertThat(stored.get().getTemplateTitle()).isEqualTo("FAKE A & B");
            assertThat(stored.get().getTemplateDescription()).isEqualTo("Age < 18, <b>");
            var parameter = (Parameter) newManager().getReportTemplate(id).getParameters().getFirst();
            assertThat(parameter.getParamDescription()).isEqualTo("A & B");
            assertThat(((Choice) parameter.getParamChoices().get(0)).getChoiceId()).isEqualTo("A & B");
            assertThat(((Choice) parameter.getParamChoices().get(0)).getChoiceText()).isEqualTo("Age >= 18");
            assertThat(((Choice) parameter.getParamChoices().get(1)).getChoiceText()).isEqualTo("</b>");
            assertThat(newManager().updateTemplate(null, id, stored.get().getTemplateXml(), info))
                    .isEqualTo("Saved Successfully");
        }
    }

    /** Inside quotes the author may mean the code, as a file copied from the editor does. */
    @ParameterizedTest
    @ValueSource(strings = {
            "select last_name from demographic where last_name = 'A &amp; B'",
            "select replace(last_name,'&lt;','<') from demographic where demographic_no < 3"})
    void shouldKeepAndMentionTheCode_whenAnUploadedQueryHoldsItInsideQuotesOnly(String sql) {
        assertThat(upload(report(sql))).startsWith("Saved Successfully").contains("exactly as written");

        assertThat(stored.get().getTemplateSql()).isEqualTo(sql);
        assertSavingUnchangedKeeps(sql, stored.get().getTemplateXml());
    }

    @Test
    void shouldSayHowToWriteTheCharacter_whenACodeMakesTheQueryInvalid() {
        String coded = report("select last_name from demographic where demographic_no &lt; 3");
        String mixed = report("select last_name from demographic where demographic_no &lt; 3 and last_name < 'B'");

        assertThat(newManager().addTemplate(null, coded, info)).startsWith("Error").contains("as they are");
        assertThat(upload(mixed)).startsWith("Error").contains("as they are");
        assertThat(newManager().addTemplate(null, report("<![CDATA[select last_name from demographic]]>"), info))
                .startsWith("Error").contains("without CDATA");
        // Refused for its table; the code inside quotes is right as it is.
        assertThat(upload(report("select replace(user_name,'&lt;','<') from security")))
                .startsWith("Error").doesNotContain("as they are");
        assertThat(stored.get()).isNull();
    }

    @Test
    void shouldRefuseTheUpload_whenAStatementHoldsItsOwnClosingTag() {
        assertThat(upload(report("select '&lt;/query&gt;' from demographic where demographic_no &lt; 3")))
                .startsWith("Error: The <query> was refused").contains("</query>");
        assertThat(stored.get()).isNull();
    }

    private String upload(String xml) {
        return newManager().saveUploadedTemplate(null, xml, info);
    }

    private static String report(String sql) {
        return "<report title='FAKE statement' description='d' active='1'><type>SQL</type><query>" + sql + "</query></report>";
    }

    /** Presses Save twice on the text the editor shows; neither the statement nor that text may change. */
    private void assertSavingUnchangedKeeps(String sql, String xml) {
        String id = String.valueOf(stored.get().getId());
        for (int save = 0; save < 2; save++) {
            assertThat(newManager().updateTemplate(null, id, stored.get().getTemplateXml(), info))
                    .isEqualTo("Saved Successfully");
            assertThat(stored.get().getTemplateSql()).isEqualTo(sql);
            assertThat(stored.get().getTemplateXml()).isEqualTo(xml);
        }
    }

    /** Opens the stored template to run it and returns the SQL its parameter list was read with. */
    private String parameterQueryRun() throws Exception {
        var queries = mock(ReportTemplateQueryService.class);
        var run = mock(ReportTemplateQueryService.Run.class);
        when(queries.open(anyInt())).thenReturn(run);
        var sql = ArgumentCaptor.forClass(String.class);
        when(run.query(sql.capture(), any(), anyInt(), anyLong())).thenThrow(new SQLException("FAKE stop"));
        new ReportManager(dao, security, () -> groups, () -> transactions, queries,
                () -> new ReportResultBudget.Limits(2, 30, 1024 * 1024, 10, 1024 * 1024, 1024))
                .getReportTemplate(String.valueOf(stored.get().getId()));
        return sql.getValue();
    }

    @Test
    void shouldReportStoredTemplateUnreadable_whenStoredXmlIsMalformed() {
        var template = new ReportTemplates();
        template.setId(5);
        template.setTemplateTitle("FAKE broken");
        template.setTemplateXml("<report><query>");
        when(dao.findActive()).thenReturn(List.of(template));

        var refused = newManager().findRefusedTemplates();

        assertThat(refused).hasSize(1);
        assertThat(refused.getFirst().refusal()).isEqualTo("Error: The stored template cannot be read");
    }
}
