/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import java.io.StringReader;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportingAccountUnavailableException;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("report")
@Tag("security")
class ReportManagerReportingUnitTest extends CarlosUnitTestBase {
    private static final String CHOICES_SQL = "SELECT 1";
    private static final String TEMPLATE = """
            <report title="Owned synthetic template" description="Test">
              <query>SELECT 1</query>
              <param id="p" type="list" description="Choice"><param-query>SELECT 1</param-query></param>
            </report>
            """;

    private ReportTemplatesDao dao;
    private RBTGroupDao groups;
    private SecurityInfoManager security;
    private PlatformTransactionManager transactions;
    private ReportTemplateQueryService queries;
    private ReportTemplateQueryService.Run run;
    private ReportManager manager;

    @BeforeEach
    void configure() {
        dao = mock(ReportTemplatesDao.class);
        groups = mock(RBTGroupDao.class);
        security = mock(SecurityInfoManager.class);
        transactions = mock(PlatformTransactionManager.class);
        var limits = new ReportResultBudget.Limits(2, 30, 1024 * 1024, 10, 1024 * 1024, 1024);
        queries = mock(ReportTemplateQueryService.class);
        run = mock(ReportTemplateQueryService.Run.class);
        when(queries.open(limits.timeoutSeconds())).thenReturn(run);
        manager = new ReportManager(dao, security, () -> groups, () -> transactions, queries, () -> limits);
    }

    @Test
    void shouldRefuseEveryWrite_whenCallerHasOnlyReportWrite() throws Exception {
        var user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(user, "_report", SecurityInfoManager.WRITE, null)).thenReturn(true);

        assertThatThrownBy(() -> manager.addTemplate(null, TEMPLATE, user))
                .isInstanceOf(SecurityException.class).hasMessage(ReportTemplateAuthoring.REFUSAL);
        assertThatThrownBy(() -> manager.updateTemplate(null, "1", TEMPLATE, user))
                .isInstanceOf(SecurityException.class).hasMessage(ReportTemplateAuthoring.REFUSAL);
        assertThatThrownBy(() -> manager.addUpdateTemplate(null, "1", manager.readXml(TEMPLATE), user))
                .isInstanceOf(SecurityException.class).hasMessage(ReportTemplateAuthoring.REFUSAL);
        assertThatThrownBy(() -> manager.deleteTemplate("1", user))
                .isInstanceOf(SecurityException.class).hasMessage(ReportTemplateAuthoring.REFUSAL);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRefuseTheWholeUpload_whenALaterTemplateLacksADescription() {
        var author = new LoggedInInfo();
        when(security.hasPrivilege(author, "_admin", SecurityInfoManager.WRITE, null)).thenReturn(true);
        String upload = """
                <report-list>
                  <report title="First" description="Fixture"><query>SELECT 1</query></report>
                  <report title="Second"><query>SELECT 2</query></report>
                </report-list>
                """;

        assertThat(manager.addTemplate(null, upload, author))
                .isEqualTo("Error: Attribute 'description' missing in <report> tag");
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRefuseMultipleReports_whenAnUploadTargetsOneTemplate() {
        var author = new LoggedInInfo();
        when(security.hasPrivilege(author, "_admin", SecurityInfoManager.WRITE, null)).thenReturn(true);
        String upload = "<report-list>" + TEMPLATE + TEMPLATE + "</report-list>";

        assertThat(manager.updateTemplate(null, "1", upload, author))
                .isEqualTo("Error: An update must contain exactly one report template");
        assertThat(manager.addTemplate("fixture-template-uuid", upload, author))
                .isEqualTo("Error: An update must contain exactly one report template");
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRollBackTheWholeUpload_whenALaterTemplateCannotBeStored() {
        var author = new LoggedInInfo();
        when(security.hasPrivilege(author, "_admin", SecurityInfoManager.WRITE, null)).thenReturn(true);
        var transaction = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenReturn(transaction);
        doNothing().doThrow(new DataIntegrityViolationException("Synthetic constraint"))
                .when(dao).persist(any(ReportTemplates.class));
        String upload = """
                <report-list>
                  <report title="First" description="Fixture"><query>SELECT 1</query></report>
                  <report title="Second" description="Fixture"><query>SELECT 2</query></report>
                </report-list>
                """;

        assertThat(manager.addTemplate(null, upload, author))
                .isEqualTo("Error: The report template could not be saved");
        var order = inOrder(transactions, dao);
        order.verify(transactions).getTransaction(any());
        order.verify(dao, org.mockito.Mockito.times(2)).persist(any(ReportTemplates.class));
        order.verify(transactions).rollback(transaction);
        verify(transactions, never()).commit(any());
    }

    @Test
    void shouldHideAnInactiveTemplate_withoutOpeningItsChoiceQuery() {
        var inactive = template(1, TEMPLATE, "SELECT 1");
        inactive.setActive(0);
        when(dao.find((Object) 1)).thenReturn(inactive);

        var report = manager.getReportTemplate("1");
        assertThat(report.getTitle()).isEqualTo("Template Not Found");
        assertThat(report.getParameters()).isEmpty();
        verifyNoInteractions(queries);
    }

    @ParameterizedTest
    @CsvSource({"3, 10", "2, 1"})
    void shouldRefuseChoiceColumns_beforeReadingAnyRows(int columns, int maxColumns) throws Exception {
        when(dao.find((Object) 1)).thenReturn(template(1, TEMPLATE, "SELECT 1"));
        ResultSet rows = choiceRows(columns);
        when(run.query(eq(CHOICES_SQL), any(Object[].class), anyInt(), anyLong())).thenReturn(rows);
        var limits = new ReportResultBudget.Limits(2, 30, 1024 * 1024, maxColumns, 1024 * 1024, 1024);
        var managerWithLimits = new ReportManager(dao, security, () -> groups, () -> transactions, queries, () -> limits);

        var report = managerWithLimits.getReportTemplate("1");
        assertThat(report.getTitle()).startsWith("Error: The <param-query> of parameter 'p'").contains("column");
        assertThat(report.getParameters()).isEmpty();
        verify(rows, never()).next();
        verify(rows).close();
    }

    @Test
    void shouldFillParameterChoices_whenReportingQueryReturnsOneColumn() throws Exception {
        when(dao.find((Object) 1)).thenReturn(template(1, TEMPLATE, "SELECT 1"));
        ResultSet rows = choiceRows(1);
        when(rows.next()).thenReturn(true, false);
        when(rows.getString(1)).thenReturn("42");
        when(run.query(eq(CHOICES_SQL), any(Object[].class), eq(3), anyLong())).thenReturn(rows);

        var report = manager.getReportTemplate("1");
        assertThat(report.getParameters()).hasSize(1);
        Parameter parameter = (Parameter) report.getParameters().getFirst();
        assertThat(parameter.getParamChoices()).hasSize(1);
        Choice choice = (Choice) parameter.getParamChoices().getFirst();
        assertThat(choice.getChoiceId()).isEqualTo("42");
        assertThat(choice.getChoiceText()).isEqualTo("42");
        verify(rows).close();
        verify(run).close();
    }

    @Test
    void shouldUseChoicePriorityAndFallBackToTheId_whenALabelIsNull() throws Exception {
        String xml = """
                <report title="Owned synthetic template" description="Test">
                  <query>SELECT 1</query>
                  <param id="p" type="list" description="Choice" priority="choice">
                    <param-query>SELECT 1</param-query>
                    <choice>Any provider</choice>
                  </param>
                </report>
                """;
        when(dao.find((Object) 1)).thenReturn(template(1, xml, "SELECT 1"));
        ResultSet rows = choiceRows(2);
        when(rows.next()).thenReturn(true, true, false);
        when(rows.getString(1)).thenReturn("42", "43");
        when(rows.getCharacterStream(2)).thenReturn(new StringReader("On duty"), null);
        when(rows.wasNull()).thenReturn(false, true);
        when(run.query(eq(CHOICES_SQL), any(Object[].class), eq(3), anyLong())).thenReturn(rows);

        var report = manager.getReportTemplate("1");
        assertThat(report.getParameters()).hasSize(1);
        Parameter parameter = (Parameter) report.getParameters().getFirst();
        List<?> choices = parameter.getParamChoices();
        assertThat(choices).extracting("choiceId", "choiceText").containsExactly(
                tuple("Any provider", "Any provider"), tuple("42", "On duty"), tuple("43", "43"));
        verify(rows).close();
        verify(run).close();
    }

    @Test
    void shouldDiscardParameterChoices_whenReportingAccountUnavailable() throws Exception {
        when(dao.find((Object) 1)).thenReturn(template(1, TEMPLATE, "SELECT 1"));
        when(run.query(eq(CHOICES_SQL), any(Object[].class), anyInt(), anyLong()))
                .thenThrow(new ReportingAccountUnavailableException("test configuration"));

        var report = manager.getReportTemplate("1");
        assertThat(report.getTitle()).startsWith("Error: The <param-query> of parameter 'p':")
                .contains("Report by Template is unavailable").doesNotContain("test configuration");
        assertThat(report.getParameters()).isEmpty();
        verify(run).close();
    }

    @Test
    void shouldRejectTheEntireChoiceList_whenTheLimitIsExceeded() throws Exception {
        when(dao.find((Object) 1)).thenReturn(template(1, TEMPLATE, "SELECT 1"));
        ResultSet rows = choiceRows(1);
        when(rows.next()).thenReturn(true, true, true, false);
        when(rows.getString(1)).thenReturn("1", "2", "3");
        when(run.query(eq(CHOICES_SQL), any(Object[].class), eq(3), anyLong())).thenReturn(rows);

        var report = manager.getReportTemplate("1");
        assertThat(report.getTitle()).contains("returns more than 2 choices");
        assertThat(report.getParameters()).isEmpty();
        verify(rows).close();
        verify(run).close();
    }

    @Test
    void shouldFindStoredSqlRefusals_withoutExecutingQueries() {
        String xml = "<report><query>SELECT 1</query></report>";
        when(dao.findActive()).thenReturn(List.of(template(1, xml, "SELECT 1"),
                template(2, xml, "SELECT 1 FROM unclassified_report_fixture"),
                template(3, "<report>", "SELECT 1"), template(4, "", "SELECT 1")));

        assertThat(manager.findRefusedTemplates()).satisfiesExactly(
                invalid -> {
                    assertThat(invalid.templateId()).isEqualTo("2");
                    assertThat(invalid.refusal()).contains("tables the reporting account is granted");
                },
                malformed -> {
                    assertThat(malformed.templateId()).isEqualTo("3");
                    assertThat(malformed.refusal()).isEqualTo("Error: The stored template cannot be read");
                });
        verifyNoInteractions(run);
    }

    @Test
    void shouldValidateStoredSqlColumn_whenTemplateXmlIsNullOrBlank() {
        when(dao.findActive()).thenReturn(List.of(template(11, null, "SELECT 1"),
                template(12, "   ", "SELECT 1"),
                template(13, null, "SELECT 1 FROM unclassified_report_fixture"),
                template(14, "  \n ", "SELECT 1 FROM unclassified_report_fixture")));

        assertThat(manager.findRefusedTemplates()).satisfiesExactly(
                nullXml -> {
                    assertThat(nullXml.templateId()).isEqualTo("13");
                    assertThat(nullXml.refusal()).contains("tables the reporting account is granted");
                },
                blankXml -> {
                    assertThat(blankXml.templateId()).isEqualTo("14");
                    assertThat(blankXml.refusal()).contains("tables the reporting account is granted");
                });
        verifyNoInteractions(run);
    }

    @Test
    void shouldLetTheStoredTypeDecideWhetherAQueryIsNeeded_whenTemplateHasAType() {
        ReportTemplates untyped = template(21, null, null);
        ReportTemplates typedBlank = template(22, "  ", null);
        typedBlank.setType("FAKEKIND");
        ReportTemplates replacesSqlType = template(23, "<report><type>sql</type></report>", null);
        replacesSqlType.setType("FAKEKIND");
        ReportTemplates replacesOtherType = template(24, "<report><type>FAKEKIND</type></report>", null);
        replacesOtherType.setType("sql");
        when(dao.findActive()).thenReturn(List.of(untyped, typedBlank, replacesSqlType, replacesOtherType));

        assertThat(manager.findRefusedTemplates()).satisfiesExactly(
                noType -> {
                    assertThat(noType.templateId()).isEqualTo("21");
                    assertThat(noType.refusal()).contains("SQL query must not be empty");
                },
                sqlType -> {
                    assertThat(sqlType.templateId()).isEqualTo("24");
                    assertThat(sqlType.refusal()).contains("SQL query must not be empty");
                });
    }

    private static ReportTemplates template(int id, String xml, String sql) {
        ReportTemplates template = new ReportTemplates();
        template.setId(id);
        template.setActive(1);
        template.setTemplateTitle("Owned synthetic template");
        template.setTemplateSql(sql);
        template.setTemplateXml(xml);
        return template;
    }

    private static ResultSet choiceRows(int columnCount) throws Exception {
        var rows = mock(ResultSet.class);
        var metadata = mock(ResultSetMetaData.class);
        when(rows.getMetaData()).thenReturn(metadata);
        when(metadata.getColumnType(1)).thenReturn(Types.INTEGER);
        when(metadata.getColumnCount()).thenReturn(columnCount);
        if (columnCount == 2) {
            when(metadata.getColumnType(2)).thenReturn(Types.VARCHAR);
        }
        return rows;
    }
}
