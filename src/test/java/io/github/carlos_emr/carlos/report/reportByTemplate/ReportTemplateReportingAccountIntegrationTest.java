/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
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
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.report.data.QueryByExampleAccessDeniedException;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;
import io.github.carlos_emr.carlos.report.data.QueryByExampleValidationException;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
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
            sql.execute("INSERT INTO demographic VALUES (1, 'Synthetic row')");
            sql.execute("CREATE USER carlos_report PASSWORD 'fixture'");
            sql.execute("GRANT SELECT ON demographic TO carlos_report");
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
