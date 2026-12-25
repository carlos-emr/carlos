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

import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.xml.XmlGoldens;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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

    @BeforeEach
    void templates() {
        dao = mock(ReportTemplatesDao.class);
        var security = mock(SecurityInfoManager.class);
        registerMock(ReportTemplatesDao.class, dao);
        registerMock(SecurityInfoManager.class, security);
        var transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        registerMock(PlatformTransactionManager.class, transactions);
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

    /** Uploads through the same two calls the upload action makes and returns the stored text. */
    private String saveAndCapture(String xml) throws Exception {
        return saveAndCapture(xml, document -> { });
    }

    private String saveAndCapture(String xml, java.util.function.Consumer<io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument> adjust) throws Exception {
        var manager = new ReportManager();
        var document = manager.readXml(xml);
        adjust.accept(document);
        assertThat(manager.addUpdateTemplate(null, null, document, info)).isEqualTo("Saved Successfully");
        assertThat(stored.get()).isNotNull();
        return stored.get().getTemplateXml();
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
     * The upload reader escapes {@code <![CDATA[} before parsing, so CDATA cannot arrive through
     * uploaded text; a template document built in code is the only way to freeze how it is written.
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
        var manager = new ReportManager();
        var document = manager.readXml("<report title='FAKE elements' description='d'><type>SQL</type>"
                + "<query>select '{pick}' from demographic</query><param id='pick' type='list' description='Pick'>"
                + "<param-query>select last_name from demographic</param-query></param></report>");
        document.getRootElement().getDescendants(element).getFirst()
                .addContent(new io.github.carlos_emr.carlos.utility.xml.tree.XmlElement("b").setText("FAKE"));

        assertThat(manager.addUpdateTemplate(null, null, document, info))
                .startsWith("Error: The <" + element + ">").contains("tags");
        assertThat(stored.get()).isNull();
    }

    private static String report(String sql) {
        return "<report title='FAKE statement' description='d' active='1'><type>SQL</type><query>" + sql + "</query></report>";
    }

    /** Presses Save twice on the text the editor shows; neither the statement nor that text may change. */
    private void assertSavingUnchangedKeeps(String sql, String xml) {
        String id = String.valueOf(stored.get().getId());
        for (int save = 0; save < 2; save++) {
            assertThat(new ReportManager().updateTemplate(null, id, stored.get().getTemplateXml(), info))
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
        new ReportManager(queries, () -> new ReportResultBudget.Limits(2, 30, 1024 * 1024, 10, 1024 * 1024, 1024))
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

        var refused = new ReportManager().findRefusedTemplates();

        assertThat(refused).hasSize(1);
        assertThat(refused.getFirst().refusal()).isEqualTo("Error: The stored template cannot be read");
    }
}
