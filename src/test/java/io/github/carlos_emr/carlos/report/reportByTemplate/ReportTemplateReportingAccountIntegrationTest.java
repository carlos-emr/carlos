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

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLTransientConnectionException;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;

import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.report.data.QueryByExampleAccessDeniedException;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;
import io.github.carlos_emr.carlos.report.data.QueryByExampleValidationException;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("integration")
@Tag("report")
@Tag("security")
class ReportTemplateReportingAccountIntegrationTest extends CarlosUnitTestBase {
    private final String url = "jdbc:h2:mem:" + UUID.randomUUID();
    private final AtomicInteger opens = new AtomicInteger();
    private final Properties properties = new Properties();
    private Connection admin;
    private Connection reporting;
    private DataSource applicationDataSource;

    @BeforeEach
    void createFixtures() throws Exception {
        properties.setProperty("db_name", "carlos");
        admin = DriverManager.getConnection(url, "sa", "");
        try (var sql = admin.createStatement()) {
            sql.execute("CREATE TABLE demographic (id INT, label VARCHAR(40))");
            sql.execute("CREATE TABLE permission_fixture (id INT)");
            sql.execute("CREATE TABLE preventions (demographic_no INT, prevention_date DATE)");
            sql.execute("INSERT INTO preventions VALUES (1, DATE '2019-01-01')");
            sql.execute("INSERT INTO demographic VALUES (1, 'Synthetic row')");
            sql.execute("CREATE USER carlos_report PASSWORD 'fixture'");
            sql.execute("GRANT SELECT ON demographic TO carlos_report");
            sql.execute("GRANT SELECT ON preventions TO carlos_report");
        }
        applicationDataSource = mock(DataSource.class);
        registerMock(DataSource.class, applicationDataSource);
    }

    @AfterEach
    void checkAndCleanFixtures() throws Exception {
        try {
            LegacyJdbcQuery.releaseThreadResources();
            verifyNoInteractions(applicationDataSource);
        } finally {
            admin.close();
        }
    }

    @Test
    void shouldReuseReportingConnection_whenExecutingTwoStatements() throws Exception {
        var service = new ReportTemplateQueryService((ignored, deadlineNanos) -> openReporting(),
                QueryByExampleSqlValidator::validateTemplateStatement, () -> properties);
        try (var run = service.open(10)) {
            try (var rows = run.query("SELECT label FROM demographic WHERE id = ?", new Object[] {1}, 2, deadline())) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isEqualTo("Synthetic row");
                assertThat(rows.next()).isFalse();
            }
            assertThat(reporting.isClosed()).isFalse();
            try (var rows = run.query("SELECT id FROM demographic", new Object[0], 2, deadline())) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt(1)).isOne();
            }
        }
        assertThat(opens.get()).isOne();
        assertThat(reporting.isClosed()).isTrue();
    }

    @Test
    void shouldRenderTheNativeDateAnchor_whenReportingOnPreventionHistory() {
        var templates = mock(ReportTemplatesDao.class);
        var active = new ReportTemplates();
        active.setActive(1);
        when(templates.find(1)).thenReturn(active);
        registerMock(ReportTemplatesDao.class, templates);
        var request = new MockHttpServletRequest();
        request.setParameter("templateId", "1");
        var report = mock(ReportObjectGeneric.class);
        when(report.buildParameterizedSql(request.getParameterMap())).thenReturn(new ParameterizedSql(
                "SELECT prevention_date FROM preventions WHERE demographic_no = ?", List.of(1)));
        var service = new ReportTemplateQueryService((ignored, deadlineNanos) -> openReporting(),
                QueryByExampleSqlValidator::validateTemplateStatement, () -> properties);
        var reporter = new SQLReporter(ReportResultBudget.Limits.defaults(), System::nanoTime, service);

        try (var managers = mockConstruction(ReportManager.class, (manager, context) ->
                when(manager.getReportTemplateNoParam("1")).thenReturn(report))) {
            assertThat(reporter.generateReport(request)).isTrue();
            assertThat(request.getAttribute("csv").toString()).contains("2019-01-01");
        }
    }

    @Test
    void shouldKeepDatabaseGrantsEffective_whenPolicyAllowsTheFixtureStatement() throws Exception {
        var service = new ReportTemplateQueryService((ignored, deadlineNanos) -> openReporting(),
                (sql, ignored) -> LegacyJdbcQuery.trustedReportSelectSql(sql), () -> properties);
        try (var run = service.open(10)) {
            assertThatThrownBy(() -> run.query("SELECT id FROM permission_fixture", new Object[0], 2, deadline()))
                    .isInstanceOf(QueryByExampleAccessDeniedException.class);
        }
        assertThat(reporting.isClosed()).isTrue();
    }

    @Test
    void shouldValidateBeforeConnecting_whenAStatementIsRefused() throws Exception {
        var service = new ReportTemplateQueryService((ignored, deadlineNanos) -> openReporting(),
                QueryByExampleSqlValidator::validateTemplateStatement, () -> properties);
        try (var run = service.open(10)) {
            assertThatThrownBy(() -> run.query("SELECT 1 FROM permission_fixture", new Object[0], 2, deadline()))
                    .isInstanceOf(QueryByExampleValidationException.class);
        }
        assertThat(opens.get()).isZero();
    }

    @Test
    void shouldFindTheRow_whenOneQuotedDateHoldsTwoPlaceholders() throws Exception {
        // Before #6942 the date was bound as "2019-{month}-01": the later placeholder stayed in the text.
        ParameterizedSql bound = new ReportObjectGeneric().parameterizeTemplateSql(
                "SELECT demographic_no FROM preventions WHERE prevention_date >= '{year}-{month}-01'",
                Map.of("year", new String[] {"2019"}, "month", new String[] {"01"}));
        var service = new ReportTemplateQueryService((ignored, deadlineNanos) -> openReporting(),
                QueryByExampleSqlValidator::validateTemplateStatement, () -> properties);

        try (var run = service.open(10);
             var rows = run.query(bound.getSql(), bound.getParamsArray(), 2, deadline())) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getInt(1)).isOne();
            assertThat(rows.next()).isFalse();
        }
    }

    @Test
    void shouldReportBusy_whenReportingAccountReachesItsConnectionLimit() {
        var service = new ReportTemplateQueryService((ignored, deadlineNanos) -> {
            throw new SQLException("Synthetic connection limit", "42000", 1226);
        }, QueryByExampleSqlValidator::validateTemplateStatement, () -> properties);
        try (var run = service.open(10)) {
            assertThatThrownBy(() -> run.query("SELECT 1", new Object[0], 2, deadline()))
                    .isInstanceOf(SQLTransientConnectionException.class)
                    .satisfies(error -> assertThat(ReportTemplateQueryService.refusalMessage((SQLException) error))
                            .isEqualTo("Too many reports are running at the moment. Try again shortly."));
        }
    }

    private Connection openReporting() throws SQLException {
        opens.incrementAndGet();
        reporting = DriverManager.getConnection(url, "carlos_report", "fixture");
        return reporting;
    }

    private static long deadline() {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    }
}
