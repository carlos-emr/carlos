/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * <p>This software is published under the GNU Affero General Public License. This program is free
 * software; you can redistribute it and/or modify it under the terms of the GNU Affero General Public
 * License as published by the Free Software Foundation; either version 3 of the License, or (at
 * your option) any later version.
 *
 * <p>This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * <p>You should have received a copy of the GNU Affero General Public License along with this program; if
 * not, write to the Free Software Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * <p>CARLOS EMR Project https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.support;

import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.eform.data.EFormApConfig;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.bind.JAXBContext;
import java.sql.SQLException;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.*;

@Tag("unit")
class CdsJdbcAdmissionGuardUnitTest {
    @Test
    void shouldAdmitOnlyTheBoundStatementDeadline_whenTheMaintenanceGuardIsInstalled()
            throws Exception {
        Connection raw = mock(Connection.class);
        var set = mock(java.sql.PreparedStatement.class);
        String deadline = "SET SESSION max_statement_time = ?";
        when(raw.prepareStatement(deadline)).thenReturn(set);
        var guarded = CdsJdbcAdmissionGuard.wrap(raw, new CdsJdbcAdmissionState("fixture"));
        try (var statement = guarded.prepareStatement(deadline)) {
            statement.setDouble(1, 0.05);
            statement.execute();
        }
        verify(set).setDouble(1, 0.05);
        verify(set).execute();
        verify(raw, never()).commit();
        verify(raw, never()).setAutoCommit(anyBoolean());
        for (String sql : new String[] {
                "SET GLOBAL max_statement_time = ?", "SET SESSION autocommit = ?",
                "SET SESSION max_statement_time = (SELECT COUNT(*) FROM demographic)",
                "SET SESSION max_statement_time = ?, autocommit = 1",
                deadline + "; COMMIT", deadline + "; DELETE FROM demographic"}) {
            assertThatThrownBy(() -> guarded.prepareStatement(sql)).as(sql)
                    .isInstanceOf(SQLException.class);
        }
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT CAST(VARIABLE_VALUE AS SIGNED) FROM information_schema.SESSION_STATUS"
                        + " WHERE VARIABLE_NAME = 'MAX_STATEMENT_TIME_EXCEEDED'")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT s.VARIABLE_VALUE FROM information_schema.SESSION_STATUS s"
                        + " JOIN demographic d ON d.demographic_no=1")).isTrue();
    }

    @Test
    void shouldKeepServerBinaryStatementsGuarded_withoutExposingTheDriverConnection()
            throws Exception {
        Connection raw = mock(Connection.class);
        var driver = mock(org.mariadb.jdbc.Connection.class);
        var binary = mock(org.mariadb.jdbc.ServerPreparedStatement.class);
        when(raw.unwrap(org.mariadb.jdbc.Connection.class)).thenReturn(driver);
        String sql = "SELECT takemin FROM drugs WHERE drugid=?";
        when(driver.prepareInternal(eq(sql), eq(Statement.NO_GENERATED_KEYS),
                eq(java.sql.ResultSet.TYPE_FORWARD_ONLY), eq(java.sql.ResultSet.CONCUR_READ_ONLY), eq(true)))
                .thenReturn(binary);
        var parameterMeta = mock(java.sql.ParameterMetaData.class);
        when(binary.getParameterMetaData()).thenReturn(parameterMeta);
        when(parameterMeta.getParameterCount()).thenReturn(1);
        var guarded =
                CdsJdbcAdmissionGuard.wrap(raw, mock(CdsJdbcAdmissionState.class), () -> false);
        try (var statement = CdsJdbcAdmissionGuard.prepareBinaryRead(guarded, sql)) {
            assertThat(statement.getConnection()).isSameAs(guarded);
            statement.setLong(1, 27);
            statement.setQueryTimeout(5);
            // IMP-2: the deadline is kept by the reviewed statement and enforced client side; the
            // driver's own setting is a no-op once the read is server-prepared.
            assertThat(statement.getQueryTimeout()).isEqualTo(5);
            assertThatThrownBy(
                            () -> statement.unwrap(org.mariadb.jdbc.ServerPreparedStatement.class))
                    .isInstanceOf(SQLException.class);
            var statementConnection = statement.getConnection();
            assertThatThrownBy(
                            () ->
                                    statementConnection.unwrap(
                                            org.mariadb.jdbc.Connection.class))
                    .isInstanceOf(SQLException.class);
        }
        verify(binary).setLong(1, 27);
        verify(binary, org.mockito.Mockito.never()).setQueryTimeout(org.mockito.ArgumentMatchers.anyInt());
        verify(binary).close();
        assertThatThrownBy(
                        () ->
                                CdsJdbcAdmissionGuard.prepareBinaryRead(
                                        guarded, "UPDATE drugs SET takemin=1 WHERE drugid=27"))
                .isInstanceOf(SQLException.class);
    }

    @Test
    void shouldApplyThePhysicalMaintenanceGate_beforeExecutingAServerBinaryRead() throws Exception {
        Connection raw = mock(Connection.class);
        var driver = mock(org.mariadb.jdbc.Connection.class);
        var binary = mock(org.mariadb.jdbc.ServerPreparedStatement.class);
        var check = mock(java.sql.PreparedStatement.class);
        var rows = mock(java.sql.ResultSet.class);
        var state = mock(CdsJdbcAdmissionState.class);
        when(state.lockName()).thenReturn("cds-binary-fixture");
        when(raw.unwrap(org.mariadb.jdbc.Connection.class)).thenReturn(driver);
        String sql = "SELECT takemin FROM drugs WHERE drugid=?";
        when(driver.prepareInternal(eq(sql), eq(Statement.NO_GENERATED_KEYS),
                eq(java.sql.ResultSet.TYPE_FORWARD_ONLY), eq(java.sql.ResultSet.CONCUR_READ_ONLY), eq(true)))
                .thenReturn(binary);
        var parameterMeta = mock(java.sql.ParameterMetaData.class);
        when(binary.getParameterMetaData()).thenReturn(parameterMeta);
        when(parameterMeta.getParameterCount()).thenReturn(1);
        when(raw.prepareStatement("SELECT IS_USED_LOCK(?)")).thenReturn(check);
        when(check.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getLong(1)).thenReturn(55L);
        when(rows.wasNull()).thenReturn(false);
        try (var statement =
                CdsJdbcAdmissionGuard.prepareBinaryRead(
                        CdsJdbcAdmissionGuard.wrap(raw, state, () -> false), sql)) {
            statement.setLong(1, 27);
            assertThatThrownBy(statement::executeQuery)
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("CDS maintenance");
        }
        verify(binary, never()).executeQuery();
        verify(check).setString(1, "cds-binary-fixture");
    }


    @Test
    void shouldRefuseUnverifiedDriver_beforeBindingImportMetadata() throws Exception {
        Connection raw = mock(Connection.class);
        Connection guarded = CdsJdbcAdmissionGuard.wrapMetadataOnly(raw);
        assertThatThrownBy(
                        () ->
                                guarded.prepareStatement(
                                        "UPDATE cds_import_run SET operator=? WHERE id=?"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("verified UTF-8 JDBC encoder");
        verify(raw, never()).prepareStatement(anyString());
    }

    private static Connection metadataDriver(String sqlMode, String charset) throws SQLException {
        Connection raw = mock(Connection.class);
        when(raw.isWrapperFor(org.mariadb.jdbc.Connection.class)).thenReturn(true);
        Statement query = mock(Statement.class);
        java.sql.ResultSet rows = mock(java.sql.ResultSet.class);
        when(raw.createStatement()).thenReturn(query);
        when(query.executeQuery(anyString())).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getString(1)).thenReturn(sqlMode);
        when(rows.getString(2)).thenReturn(charset);
        when(rows.getString(3)).thenReturn(charset);
        when(rows.getString(4)).thenReturn(charset);
        return raw;
    }

    @ParameterizedTest
    @ValueSource(strings = {"latin1", "utf8mb3"})
    void shouldRefuseLossySessionCharset_withTheVerifiedUtf8Driver(String charset)
            throws Exception {
        Connection raw = metadataDriver("STRICT_ALL_TABLES", charset);
        Connection guarded = CdsJdbcAdmissionGuard.wrapMetadataOnly(raw);
        assertThatThrownBy(
                        () ->
                                guarded.prepareStatement(
                                        "UPDATE cds_import_run SET operator=? WHERE id=?"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("utf8mb4 session charsets");
        verify(raw, never()).prepareStatement(anyString());
    }

    @Test
    void shouldAllowUtf8mb4Metadata_whenTheShippedDriverAndStrictSessionAreVerified()
            throws Exception {
        Connection raw = metadataDriver("STRICT_ALL_TABLES", "utf8mb4");
        String sql = "UPDATE cds_import_run SET operator=? WHERE id=?";
        var prepared = mock(java.sql.PreparedStatement.class);
        when(raw.prepareStatement(sql)).thenReturn(prepared);
        assertThat(CdsJdbcAdmissionGuard.wrapMetadataOnly(raw).prepareStatement(sql)).isNotNull();
        verify(raw).prepareStatement(sql);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReturnTheOwner_fromStatementAndMetadataBackReferences(boolean pooled)
            throws Exception {
        var raw = mock(Connection.class);
        var lease = mock(Connection.class);
        when(raw.createStatement()).thenReturn(mock(Statement.class));
        when(raw.getMetaData()).thenReturn(mock(java.sql.DatabaseMetaData.class));
        var state = new CdsJdbcAdmissionState("fixture");
        var guarded = pooled ? CdsJdbcAdmissionGuard.wrapPooled(raw, state, lease)
                : CdsJdbcAdmissionGuard.wrap(raw, state);
        try (var statement = guarded.createStatement()) {
            assertThat(statement.getConnection()).isSameAs(pooled ? lease : guarded);
            assertThat(guarded.getMetaData().getConnection()).isSameAs(pooled ? lease : guarded);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "unpooled,false", "explicit,false", "retiring,false",
            "unpooled,true", "explicit,true", "retiring,true"
    })
    void shouldLeaveImplicitRollbackToTheLease_whenRetirementClosesAbandonedStatements(String path, boolean withCursor)
            throws Exception {
        var raw = metadataDriver("STRICT_ALL_TABLES", "utf8mb4");
        when(raw.getAutoCommit()).thenReturn(true, false);
        String sql = "UPDATE cds_import_run SET operator='fixture' WHERE id=1";
        var statement = mock(java.sql.PreparedStatement.class);
        when(raw.prepareStatement(sql)).thenReturn(statement);
        var lease = mock(Connection.class);
        var guard = path.equals("unpooled") ? CdsJdbcAdmissionGuard.wrapMetadataOnly(raw)
                : CdsJdbcAdmissionGuard.wrapPooled(raw, null, lease);
        var pending = guard.prepareStatement(sql);
        boolean retiring = path.equals("retiring");
        when(lease.isClosed()).thenReturn(retiring);
        if (withCursor) {
            var metadata = mock(java.sql.DatabaseMetaData.class);
            var cursor = mock(java.sql.ResultSet.class);
            when(raw.getMetaData()).thenReturn(metadata);
            when(metadata.getCatalogs()).thenReturn(cursor);
            guard.getMetaData().getCatalogs().close();
            verify(cursor).close();
        }
        pending.close();
        guard.close();
        verify(statement).close();
        verify(raw, retiring ? never() : times(1)).commit();
        verify(raw, retiring ? times(1) : never()).rollback();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldDiscardTheOwner_whenImplicitMetadataCommitFails(boolean pooled) throws Exception {
        var raw = metadataDriver("STRICT_ALL_TABLES", "utf8mb4");
        var lease = mock(Connection.class);
        var failure = new SQLException("commit failed", "HY000");
        when(raw.getAutoCommit()).thenReturn(true, false);
        doThrow(failure).when(raw).commit();
        String sql = "UPDATE cds_import_run SET operator='fixture' WHERE id=1";
        when(raw.prepareStatement(sql)).thenReturn(mock(java.sql.PreparedStatement.class));
        var guarded = pooled ? CdsJdbcAdmissionGuard.wrapPooled(raw, null, lease)
                : CdsJdbcAdmissionGuard.wrapMetadataOnly(raw);
        try (var update = guarded.prepareStatement(sql)) {
            assertThatThrownBy(update::executeUpdate).isSameAs(failure);
        }
        verify(raw).rollback();
        verify(raw, never()).setAutoCommit(true);
        verify(raw, pooled ? never() : times(1)).close();
        verify(lease, pooled ? times(1) : never()).abort(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRetireImplicitWriter_whenCommitOrAutoCommitResetThrows(boolean commit) throws Exception {
        var raw = metadataDriver("STRICT_ALL_TABLES", "utf8mb4");
        var lease = mock(Connection.class);
        var failure = new IllegalStateException("driver failure");
        when(raw.getAutoCommit()).thenReturn(true, false);
        if (commit) {
            doThrow(failure).when(raw).commit();
            doThrow(failure).when(raw).rollback();
        } else {
            doThrow(failure).when(raw).setAutoCommit(true);
        }
        var cleanup = new AssertionError("abort failed");
        doThrow(cleanup).when(lease).abort(any());
        String sql = "UPDATE cds_import_run SET operator='fixture' WHERE id=1";
        when(raw.prepareStatement(sql)).thenReturn(mock(java.sql.PreparedStatement.class));
        var guarded = CdsJdbcAdmissionGuard.wrapPooled(raw, null, lease);
        try (var update = guarded.prepareStatement(sql)) {
            assertThatThrownBy(update::executeUpdate).isSameAs(failure).hasSuppressedException(cleanup);
        }
        verify(lease).abort(any());
        if (commit) verify(raw, never()).setAutoCommit(true);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAbortTheOwner_whenSqlModeRestoreFailsAfterCommit(boolean pooled) throws Exception {
        var raw = metadataDriver("", "utf8mb4");
        var lease = mock(Connection.class);
        var mode = mock(java.sql.PreparedStatement.class);
        var failure = new SQLException("restore failed", "HY000");
        when(raw.prepareStatement("SET SESSION sql_mode=?")).thenReturn(mode);
        when(mode.executeUpdate()).thenReturn(0).thenThrow(failure);
        String sql = "UPDATE cds_import_run SET operator='fixture' WHERE id=1";
        when(raw.prepareStatement(sql)).thenReturn(mock(java.sql.PreparedStatement.class));
        var guarded = pooled ? CdsJdbcAdmissionGuard.wrapPooled(raw, null, lease)
                : CdsJdbcAdmissionGuard.wrapMetadataOnly(raw);
        try (var update = guarded.prepareStatement(sql)) {
            update.executeUpdate();
            assertThatThrownBy(guarded::commit)
                    .isInstanceOfSatisfying(SQLException.class,
                            error -> assertThat(error.getSQLState()).isEqualTo("08007"))
                    .hasCause(failure);
        }
        var order = inOrder(mode, raw);
        order.verify(mode).setString(1, "STRICT_ALL_TABLES");
        order.verify(raw).commit();
        order.verify(mode).setString(1, "");
        verify(lease, pooled ? times(1) : never()).abort(any());
        verify(raw, pooled ? never() : times(1)).abort(any());
    }

    @Test
    void shouldDiscardWithoutEnablingAutoCommit_whenAnImplicitRollbackFails() throws Exception {
        var raw = metadataDriver("STRICT_ALL_TABLES", "utf8mb4");
        var lease = mock(Connection.class);
        var statement = mock(java.sql.PreparedStatement.class);
        var failure = new SQLException("write failed");
        var cleanup = new IllegalStateException("rollback failed");
        when(raw.getAutoCommit()).thenReturn(true, false);
        when(statement.executeUpdate()).thenThrow(failure);
        doThrow(cleanup).when(raw).rollback();
        String sql = "UPDATE cds_import_run SET operator='fixture' WHERE id=1";
        when(raw.prepareStatement(sql)).thenReturn(statement);
        var guarded = CdsJdbcAdmissionGuard.wrapPooled(raw, null, lease);
        try (var update = guarded.prepareStatement(sql)) {
            assertThatThrownBy(update::executeUpdate).isSameAs(failure).hasSuppressedException(cleanup);
        }
        verify(lease).abort(any());
        verify(raw, never()).setAutoCommit(true);
    }

    @Test
    void shouldNeverSendRestorationSql_whenAbortFails() throws Exception {
        var raw = metadataDriver("", "utf8mb4");
        var mode = mock(java.sql.PreparedStatement.class);
        when(raw.prepareStatement("SET SESSION sql_mode=?")).thenReturn(mode);
        String sql = "UPDATE cds_import_run SET operator='fixture' WHERE id=1";
        when(raw.prepareStatement(sql)).thenReturn(mock(java.sql.PreparedStatement.class));
        var guarded = CdsJdbcAdmissionGuard.wrapMetadataOnly(raw);
        try (var update = guarded.prepareStatement(sql)) {
            update.executeUpdate();
        }
        var failure = new SQLException("abort failed");
        doThrow(failure).when(raw).abort(any());
        assertThatThrownBy(() -> guarded.abort(Runnable::run)).isSameAs(failure);
        guarded.close();
        verify(mode).executeUpdate();
        verify(mode, never()).setString(1, "");
        verify(raw, never()).rollback();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldDiscardTheLease_whenAnUncheckedFailureInterruptsRestoration(boolean fatal) throws Exception {
        var raw = metadataDriver("", "utf8mb4");
        var lease = mock(Connection.class);
        var mode = mock(java.sql.PreparedStatement.class);
        Throwable failure = fatal ? new AssertionError("driver") : new CdsImportException("CDS_STALL");
        when(raw.prepareStatement("SET SESSION sql_mode=?")).thenReturn(mode);
        when(mode.executeUpdate()).thenReturn(0).thenThrow(failure);
        String sql = "UPDATE cds_import_run SET operator='fixture' WHERE id=1";
        when(raw.prepareStatement(sql)).thenReturn(mock(java.sql.PreparedStatement.class));
        var guarded = CdsJdbcAdmissionGuard.wrapPooled(raw, null, lease);
        try (var update = guarded.prepareStatement(sql)) {
            update.executeUpdate();
            assertThatThrownBy(guarded::commit).isSameAs(failure);
        }
        verify(lease).abort(any());
        verify(mode, times(2)).executeUpdate();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAbortRawDirectly_whenSqlModeRestoreFailsDuringClose(boolean pooled) throws Exception {
        var raw = metadataDriver("", "utf8mb4");
        var lease = mock(Connection.class);
        var mode = mock(java.sql.PreparedStatement.class);
        var failure = new SQLException("restore failed on close", "HY000");
        when(raw.prepareStatement("SET SESSION sql_mode=?")).thenReturn(mode);
        when(mode.executeUpdate()).thenReturn(0).thenThrow(failure);
        String sql = "UPDATE cds_import_run SET operator='fixture' WHERE id=1";
        when(raw.prepareStatement(sql)).thenReturn(mock(java.sql.PreparedStatement.class));
        var guarded = pooled ? CdsJdbcAdmissionGuard.wrapPooled(raw, null, lease)
                : CdsJdbcAdmissionGuard.wrapMetadataOnly(raw);
        try (var update = guarded.prepareStatement(sql)) {
            update.executeUpdate();
        }
        assertThatThrownBy(guarded::close)
                .isInstanceOfSatisfying(SQLException.class,
                        error -> assertThat(error.getSQLState()).isEqualTo("08006"))
                .hasCause(failure);
        verify(raw).abort(any());
        verify(lease, never()).abort(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SELECT VERſION()", "SELECT weeK('2026-10-29') FROM cds_import_run"})
    void shouldRefuseUnicodeLookalikeFunctions_afterTheSqlParserAcceptsTheirOriginalSpelling(
            String sql) throws Exception {
        var parsed = CCJSqlParserUtil.parseStatements(sql).getStatements();
        assertThat(parsed).hasSize(1);
        var expression =
                ((net.sf.jsqlparser.statement.select.Select) parsed.getFirst())
                        .getPlainSelect()
                        .getSelectItems()
                        .getFirst()
                        .getExpression();
        assertThat(expression).isInstanceOf(net.sf.jsqlparser.expression.Function.class);
        assertThat(((net.sf.jsqlparser.expression.Function) expression).getName())
                .containsAnyOf("ſ", "K");
        assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical(sql))
                .isInstanceOf(SQLException.class);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "SELECT * FROM cds_import_checKpoint",
                "SELECT * FROM `cds_import_checKpoint`"
            })
    void shouldKeepUnicodeLookalikeTablesClinical_afterTheSqlParserAcceptsTheirOriginalSpelling(
            String sql) throws Exception {
        var parsed = CCJSqlParserUtil.parseStatements(sql).getStatements();
        assertThat(parsed).hasSize(1);
        assertThat(
                        ((net.sf.jsqlparser.statement.select.Select) parsed.getFirst())
                                .getPlainSelect()
                                .getFromItem()
                                .toString())
                .contains("cds_import_checKpoint");
        assertThat(CdsJdbcAdmissionGuard.clinical(sql)).isTrue();
    }

    @Test
    void shouldClassifyARepeatedStatementAlike_andNeverRememberARefusal() throws Exception {
        String admitted = "select d.demographic_no from demographic d where d.demographic_no = ?";
        for (int i = 0; i < 3; i++) assertThat(CdsJdbcAdmissionGuard.clinical(admitted)).isTrue();
        String ledger = "select r.id from cds_import_run r where r.id = ?";
        for (int i = 0; i < 3; i++) assertThat(CdsJdbcAdmissionGuard.clinical(ledger)).isFalse();
        // A refusal is decided afresh every time; only admitted shapes are remembered.
        String refused = "select my_stored_routine(1) from demographic";
        for (int i = 0; i < 3; i++)
            assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical(refused))
                    .isInstanceOf(SQLException.class);
        // Text with a quoted literal is classified the same way but never kept.
        String literal = "select * from demographic where last_name = 'FAKE-NAME'";
        assertThat(CdsJdbcAdmissionGuard.clinical(literal)).isTrue();
        assertThat(CdsJdbcAdmissionGuard.clinical(literal)).isTrue();
    }

    @Test
    void shouldRetireItsParserWorker_afterBothSuccessfulAndRefusedStatements() throws Exception {
        assertThat(CdsJdbcAdmissionGuard.clinical("select * from demographic")).isTrue();
        assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical("select ( from demographic"))
                .isInstanceOf(SQLException.class);
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(3).toNanos();
        while (Thread.getAllStackTraces().keySet().stream()
                        .anyMatch(
                                thread ->
                                        thread.isAlive()
                                                && thread.getName()
                                                        .equals("cds-admission-sql-parser"))
                && System.nanoTime() < deadline) Thread.sleep(10);
        assertThat(Thread.getAllStackTraces().keySet())
                .noneMatch(
                        thread ->
                                thread.isAlive()
                                        && thread.getName().equals("cds-admission-sql-parser"));
    }

    @Test
    void shouldPreserveAsciiBuiltinAndTableCaseRecognition_withoutPromotingUnknownAsciiNames()
            throws Exception {
        for (String sql :
                new String[] {
                    "select version()",
                    "SELECT VERSION()",
                    "select connection_id()",
                    "SELECT WeEk('2026-10-29') FROM CDS_IMPORT_CHECKPOINT",
                    "select upper(source_namespace) from cDs_ImPoRt_RuN"
                }) assertThat(CdsJdbcAdmissionGuard.clinical(sql)).as(sql).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical("select * from cds_import_checkpoint_extra"))
                .isTrue();
        assertThatThrownBy(
                        () ->
                                CdsJdbcAdmissionGuard.clinical(
                                        "select unknown_ascii_function() from cds_import_run"))
                .isInstanceOf(SQLException.class);
    }

    /** The statements are taken from the report itself, so a changed query is checked again. */
    @Test
    void shouldAdmitTheAntenatalPlannerSchemaReads_whenTheMaintenanceGuardIsInstalled()
            throws Exception {
        var entityManager = mock(jakarta.persistence.EntityManager.class);
        var flags = mock(jakarta.persistence.Query.class);
        var available = mock(jakarta.persistence.Query.class);
        when(entityManager.createNativeQuery(anyString(), eq(String.class))).thenReturn(flags);
        when(entityManager.createNativeQuery(anyString())).thenReturn(available);
        when(available.getSingleResult()).thenReturn(0L);
        var report = new io.github.carlos_emr.carlos.commn.dao.AntenatalReportDao();
        org.springframework.test.util.ReflectionTestUtils.setField(report, "entityManager", entityManager);
        assertThat(report.findPlanner(1, 1)).isNull();
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sql.capture(), eq(String.class));
        verify(entityManager).createNativeQuery(sql.capture());
        assertThat(sql.getAllValues()).hasSize(2);
        for (String read : sql.getAllValues())
            assertThat(CdsJdbcAdmissionGuard.clinical(read)).as(read).isFalse();
    }

    /** The day sheet and the Ontario list of unbilled visits, as the DAO sends them. */
    @Test
    void shouldAdmitTheAppointmentReports_whenTheMaintenanceGuardIsInstalled() throws Exception {
        var entityManager = mock(jakarta.persistence.EntityManager.class);
        var query = mock(jakarta.persistence.Query.class, org.mockito.Answers.RETURNS_SELF);
        doReturn(java.util.List.of()).when(query).getResultList();
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(entityManager.createNativeQuery(anyString(), eq(Object[].class))).thenReturn(query);
        var appointments = new io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDaoImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(appointments, "entityManager", entityManager);
        appointments.findDaySheet("2026-01-15", "2026-01-15", "00:00:00", "24:00:00", "999998", false, "name");
        appointments.findDaySheet("2026-01-15", "2026-01-15", "00:00:00", "24:00:00", null, true, "name");
        appointments.findBillingOnNewReportUnbilledRows("999998", "2026-01-15", "2026-01-15");
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(entityManager, times(2)).createNativeQuery(sql.capture(), eq(Object[].class));
        verify(entityManager).createNativeQuery(sql.capture());
        for (String read : sql.getAllValues())
            assertThat(CdsJdbcAdmissionGuard.clinical(positional(read))).as(read).isTrue();
    }

    /** The patient pickers that search by telephone number, as the DAO sends them. */
    @Test
    void shouldAdmitTheNativePhoneSearches_whenTheMaintenanceGuardIsInstalled() throws Exception {
        var entityManager = mock(jakarta.persistence.EntityManager.class);
        var query = mock(org.hibernate.query.NativeQuery.class, org.mockito.Answers.RETURNS_SELF);
        doReturn(java.util.List.of()).when(query).getResultList();
        doReturn(java.util.List.of()).when(query).list();
        doReturn(query).when(query).unwrap(any());
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(entityManager.createNativeQuery(anyString(), eq(Object[].class))).thenReturn(query);
        var patients = new io.github.carlos_emr.carlos.commn.dao.DemographicDaoImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(patients, "entityManager", entityManager);
        patients.findLabPatientChoices("search_phone", "555-0100", null, 0, 10);
        patients.searchDemographicByExtKeyAndValueLikeAndStatus(
                io.github.carlos_emr.carlos.commn.model.DemographicExt.DemographicProperty.demo_cell,
                "555-0100", null, 10, 0, null, "999998", false);
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sql.capture(), eq(Object[].class));
        verify(entityManager).createNativeQuery(sql.capture());
        for (String read : sql.getAllValues())
            assertThat(CdsJdbcAdmissionGuard.clinical(positional(read).replace("{de.*}", "de.*"))).as(read).isTrue();
    }

    /** The driver receives a bound parameter as a question mark. */
    private static String positional(String sql) {
        return sql.replaceAll(":[A-Za-z]+|\\?[0-9]+", "?");
    }

    /** The Phone review page reads the catalogue and then every contact table through one connection. */
    @Test
    void shouldAdmitThePhoneReviewReads_whenTheMaintenanceGuardIsInstalled() throws Exception {
        Connection database = mock(Connection.class);
        var catalogue = mock(java.sql.PreparedStatement.class);
        var columns = mock(java.sql.ResultSet.class);
        when(columns.next()).thenReturn(true, true, false);
        when(columns.getString(1)).thenReturn("demographic");
        when(columns.getString(2)).thenReturn("demographic_no", "phone");
        when(columns.getString(3)).thenReturn("PRI", "");
        when(catalogue.executeQuery()).thenReturn(columns);
        var reads = mock(java.sql.PreparedStatement.class);
        when(reads.executeQuery()).thenReturn(mock(java.sql.ResultSet.class));
        when(database.prepareStatement(contains("information_schema.COLUMNS"))).thenReturn(catalogue);
        when(database.prepareStatement(contains("`demographic`"))).thenReturn(reads);
        var entityManager = mock(jakarta.persistence.EntityManager.class);
        var session = mock(org.hibernate.Session.class);
        when(entityManager.unwrap(org.hibernate.Session.class)).thenReturn(session);
        when(session.doReturningWork(any())).thenAnswer(
                call -> call.<org.hibernate.jdbc.ReturningWork<?>>getArgument(0).execute(database));
        var review = new io.github.carlos_emr.carlos.phone.review.PhoneReviewDao();
        org.springframework.test.util.ReflectionTestUtils.setField(review, "entityManager", entityManager);
        review.page(new io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Query(
                io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName.toReview,
                1, false, false, false, "demographic", null), false, true, id -> true, null);
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(database, times(2)).prepareStatement(sql.capture());
        assertThat(CdsJdbcAdmissionGuard.clinical(sql.getAllValues().get(0))).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(sql.getAllValues().get(1))).isTrue();
    }

    /** JPQL reaches a database function only through function('name', ...). */
    @Test
    void shouldAdmitEveryDatabaseFunction_thatJpqlOfTheApplicationCalls() throws Exception {
        var call = java.util.regex.Pattern.compile("(?i)\\bfunction\\(\\s*'([a-z0-9_]+)'");
        var names = new java.util.TreeSet<String>();
        try (var sources = java.nio.file.Files.walk(java.nio.file.Path.of("src/main/java"))) {
            for (var source : sources.filter(path -> path.toString().endsWith(".java")).toList())
                call.matcher(java.nio.file.Files.readString(source)).results()
                        .forEach(found -> names.add(found.group(1).toLowerCase(java.util.Locale.ROOT)));
        }
        assertThat(names).contains("regexp_replace");
        for (String name : names)
            assertThatCode(() -> CdsJdbcAdmissionGuard.clinical("select " + name + "(phone) from demographic"))
                    .as(name).doesNotThrowAnyException();
    }

    @Test
    void shouldAdmitClinicalMeasurementHistory_whenTheBundledEFormUsesGroupConcat() throws Exception {
        try (var stream = getClass().getResourceAsStream("/oscar/eform/apconfig.xml")) {
            assertThat(stream).isNotNull();
            var reader = JAXBContext.newInstance(EFormApConfig.class).createUnmarshaller();
            var catalog = (EFormApConfig) reader.unmarshal(XmlUtils.createSecureJaxbSource(stream));
            var history = catalog.getDatabaseAPs().stream()
                    .filter(ap -> "who_measurements".equals(ap.getApName()))
                    .findFirst().orElseThrow();
            String sql = DatabaseAP.parameterizeSql(history.getApSQL(), java.util.Map.of("demographic", "17"))
                    .getSql();
            assertThat(sql).containsIgnoringCase("GROUP_CONCAT(").contains("?");
            assertThat(CdsJdbcAdmissionGuard.clinical(sql)).isTrue();
        }
    }

    @Test
    void shouldIdentifyClinicalReads_whenGroupConcatOrdersByASubquery() throws Exception {
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT group_concat(DISTINCT id ORDER BY id SEPARATOR ',') FROM cds_import_run")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT GROUP_CONCAT(id ORDER BY (SELECT COUNT(*) FROM measurements)) FROM cds_import_run"))
                .isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "clinic.GROUP_CONCAT(id)",
            "`GROUP_CONCAT`(id)",
            "GROUP_CONCAT(my_stored_routine(id))",
            "GROUP_CONCAT(id ORDER BY my_stored_routine(id))",
            "GROUP_CONCAT(id SEPARATOR my_stored_routine(id))",
            "GROUP_CONCAT(id ORDER BY id LIMIT 10)",
            "GROUP_CONCAT(absent(id))" // JSqlParser 5.4 takes absent for a keyword
    })
    void shouldRefuseUnsupportedCalls_whenInspectingGroupConcat(String expression) {
        assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical("SELECT " + expression + " FROM cds_import_run"))
                .isInstanceOf(SQLException.class)
                .hasMessage("Stored or unsupported SQL functions require a reviewed maintenance adapter");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "INSERT INTO oceansetting (id, settings) VALUES (?, ?) ON DUPLICATE KEY UPDATE settings = VALUES(settings)",
            "SELECT MAX(id) FROM casemgmt_note WHERE demographic_no = ? GROUP BY uuid",
            "SELECT map.message_No FROM messagelisttbl map WHERE map.provider_No = ?",
            "SELECT HIGH_PRIORITY COUNT(DISTINCT info.lab_no) as count FROM patientLabRouting info"
    })
    void shouldAdmitCarlosStatements_forNamesJSqlParserReserves(String sql) {
        assertThatCode(() -> CdsJdbcAdmissionGuard.clinical(sql)).doesNotThrowAnyException();
    }

    @Test
    void shouldInspectTheValue_whenAStatementConvertsItsType() throws Exception {
        assertThat(CdsJdbcAdmissionGuard.clinical("SELECT CONVERT(NOW(), CHAR) FROM cds_import_run")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT CONVERT((SELECT COUNT(*) FROM measurements), CHAR) FROM cds_import_run")).isTrue();
        assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical(
                "SELECT CONVERT(my_stored_routine(id), CHAR) FROM cds_import_run"))
                .isInstanceOf(SQLException.class)
                .hasMessage("Stored or unsupported SQL functions require a reviewed maintenance adapter");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT id FROM cds_import_run WHERE %s IS UNKNOWN",
            "SELECT id FROM cds_import_run WHERE state LIKE 'x' ESCAPE %s",
            "SELECT SUBSTRING(state FROM %s) FROM cds_import_run",
            "SELECT SUBSTR(state FROM 1 FOR %s) FROM cds_import_run",
            "SELECT RANK() OVER (PARTITION BY %s) FROM cds_import_run",
            "SELECT JSON_OBJECTAGG(id, %s) FROM cds_import_run",
            "SELECT JSON_ARRAYAGG(id ORDER BY %s) FROM cds_import_run",
            "SELECT HIGH_PRIORITY %s FROM cds_import_run"
    })
    void shouldInspectTheExpression_whereTheLibraryDoesNotLook(String sql) throws Exception {
        assertThat(CdsJdbcAdmissionGuard.clinical(sql.formatted("1"))).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(sql.formatted("(SELECT COUNT(*) FROM measurements)"))).isTrue();
        assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical(sql.formatted("my_stored_routine(id)")))
                .isInstanceOf(SQLException.class)
                .hasMessage("Stored or unsupported SQL functions require a reviewed maintenance adapter");
    }

    @Test
    void shouldAdmitTheRegularExpressionFunctions_withoutWideningQueryByExample() throws Exception {
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "select d.demographic_no from demographic d where regexp_replace(d.phone,'[^0-9]','') like ?")).isTrue();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "select regexp_substr(d.year_of_birth,'^[0-9]+') from demographic d")).isTrue();
        for (String name : new String[] {"char", "regexp_replace", "regexp_substr"})
            assertThat(io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator
                    .isKnownReadOnlyBuiltin(name)).as(name).isFalse();
        assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical(
                "select clinic.regexp_replace(phone,'[^0-9]','') from demographic"))
                .isInstanceOf(SQLException.class);
    }

    @Test
    void shouldAdmitSchemaLikeDatabase_whenNoRoutineOrQualifierIsInvolved() throws Exception {
        // MariaDB documents SCHEMA() as a synonym of DATABASE().
        assertThat(CdsJdbcAdmissionGuard.clinical("select schema() from cds_import_run")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical("select Schema() from demographic")).isTrue();
        assertThatThrownBy(
                        () -> CdsJdbcAdmissionGuard.clinical("select other.schema() from cds_import_run"))
                .isInstanceOf(SQLException.class);
    }

    @Test
    void shouldPreserveUnicodeSqlValuesAndIdentifiers_withoutChangingTheExecutedStatement()
            throws Exception {
        String sql =
                "select upper(source_namespace) from cds_import_run where source_namespace='ı K"
                    + " café 漢字 🩺'";
        assertThat(CCJSqlParserUtil.parseStatements(sql).getStatements()).hasSize(1);
        assertThat(CdsJdbcAdmissionGuard.clinical(sql)).isFalse();
        String clinical = "select * from `患者` where `名字`='Éloïse'";
        assertThat(CCJSqlParserUtil.parseStatements(clinical).getStatements()).hasSize(1);
        assertThat(CdsJdbcAdmissionGuard.clinical(clinical)).isTrue();
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        CdsJdbcAdmissionGuard.wrap(connection, null, () -> false).createStatement().execute(sql);
        verify(statement).execute(sql);
    }

    @Test
    void shouldPreserveDescribeMetadataReads_whenAsciiWhitespaceVaries() throws Exception {
        for (String keyword : new String[] {"DESCRIBE", "desc"}) {
            for (String whitespace : new String[] {" ", "\t", "\n", "\r\n", " \t\r\n "}) {
                assertThat(CdsJdbcAdmissionGuard.clinical(keyword + whitespace + "demographic"))
                        .isFalse();
            }
        }
    }

    @Test
    void shouldPreserveDescribeRefusals_whenCommentsOrStatementBoundariesChange() throws Exception {
        for (String sql :
                new String[] {
                    "DESC demographic\n-- trailing comment",
                    "DESCRIBE demographic /* first\nsecond */"
                }) {
            assertThat(CCJSqlParserUtil.parseStatements(sql).getStatements()).hasSize(1);
            assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical(sql))
                    .isInstanceOf(SQLException.class);
        }
        for (String sql :
                new String[] {"DESC demographic; COMMIT", "DESCRIBE demographic; SELECT 1"}) {
            assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical(sql))
                    .isInstanceOf(SQLException.class);
        }
    }

    @Test
    void shouldBoundDescribeRefusalWork_whenLongWhitespacePrecedesAMultilineComment() {
        String sql = "DESC" + " ".repeat(128 * 1024) + " demographic /* first\nsecond */";
        assertTimeoutPreemptively(
                Duration.ofSeconds(5),
                () -> {
                    assertThat(CCJSqlParserUtil.parseStatements(sql).getStatements()).hasSize(1);
                    assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical(sql))
                            .isInstanceOf(SQLException.class);
                });
    }

    @Test
    void shouldNormalizeSuffixesInLinearTime_whenLongRunsDoNotTerminateTheStatement() {
        String semicolons = "select id from cds_import_admission" + ";".repeat(200000) + " commit";
        String wrongLock =
                "select id from cds_import_admission" + " ".repeat(200000) + "LOCK IN SHARE MODX";
        assertTimeoutPreemptively(
                Duration.ofSeconds(3),
                () -> {
                    assertThat(CdsJdbcAdmissionGuard.stripTerminalSemicolons(semicolons))
                            .isEqualTo(semicolons);
                    assertThat(CdsJdbcAdmissionGuard.normalizeSharedLock(semicolons))
                            .isEqualTo(semicolons);
                    assertThat(CdsJdbcAdmissionGuard.normalizeSharedLock(wrongLock))
                            .isEqualTo(wrongLock);
                });
    }

    @Test
    void shouldRetainExactSuffixSemantics_whenWhitespaceAndCaseVary() throws Exception {
        assertThat(CdsJdbcAdmissionGuard.stripTerminalSemicolons("\u2003select 1;;;\u2003"))
                .isEqualTo("select 1");
        assertThat(CdsJdbcAdmissionGuard.stripTerminalSemicolons("select 1;; ;"))
                .isEqualTo("select 1;; ");
        assertThat(
                        CdsJdbcAdmissionGuard.normalizeSharedLock(
                                "select id from cds_import_admission \tLoCk\tIn\fShArE\rMoDe \n"))
                .isEqualTo("select id from cds_import_admission FOR SHARE");
        for (String suffix :
                new String[] {
                    "LOCK IN SHARE MODEX",
                    "LOCK IN SHARE MOD",
                    "LOCK IN SHARE MODE NOWAIT",
                    "LOCK\u2003IN SHARE MODE",
                    "LOC\u212a IN SHARE MODE",
                    "LOCK INSHARE MODE"
                }) {
            String sql = "select id from cds_import_admission " + suffix;
            assertThat(CdsJdbcAdmissionGuard.normalizeSharedLock(sql)).isEqualTo(sql);
        }
        String prefix = "select id from cds_import_admission";
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                prefix + " ".repeat(200000) + "lock in share mode;;;"))
                .isFalse();
        assertThatThrownBy(
                        () -> CdsJdbcAdmissionGuard.clinical(prefix + ";".repeat(10000) + "commit"))
                .isInstanceOf(SQLException.class);
    }

    @Test
    void shouldExecuteTheOriginalSharedLockSql_whenClassificationNormalizesItsSuffix()
            throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        String original = "select id from cds_import_admission \tLoCk\tIn ShArE MoDe;;;";
        CdsJdbcAdmissionGuard.wrap(connection, null, () -> false)
                .createStatement()
                .execute(original);
        verify(statement).execute(original);
    }

    @Test
    void shouldReadAdministrativeProgramPreferences_whenMaintenanceIsActive() throws Exception {
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select p.program_id from provider_default_program p "
                                        + "where p.provider_no=? order by p.id"))
                .isFalse();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select p.id,p.name from program p join provider_default_program d "
                                        + "on p.id=d.program_id where d.provider_no=?"))
                .isFalse();
    }

    @Test
    void shouldGuardPreferenceWritesAndClinicalProgramGraphs_whenPreferenceReadsAreAllowed()
            throws Exception {
        for (String sql :
                new String[] {
                    "update provider_default_program set program_id=? where provider_no=?",
                    "insert into provider_default_program (provider_no,program_id) values (?,?)",
                    "delete from provider_default_program where provider_no=?",
                    "select d.program_id from provider_default_program d join admission a on"
                        + " a.program_id=d.program_id",
                    "select d.program_id from provider_default_program d join program_queue q on"
                        + " q.program_id=d.program_id",
                    "select d.program_id,(select count(*) from admission a where"
                        + " a.program_id=d.program_id) from provider_default_program d",
                    "select * from provider_default_program d join demographic p on"
                        + " p.provider_no=d.provider_no"
                }) {
            assertThat(CdsJdbcAdmissionGuard.clinical(sql)).as(sql).isTrue();
        }
    }

    @Test
    void shouldGuardClinicalWrites_acrossNativeAndOrmSqlShapes() throws Exception {
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "update demographic set last_name=? where demographic_no=?"))
                .isTrue();
        assertThat(CdsJdbcAdmissionGuard.clinical("insert into drugs (demographic_no) values (?)"))
                .isTrue();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select p.* from preventions p where p.demographic_no=?"))
                .isTrue();
    }

    @Test
    void shouldKeepAdministrativeExemptionsNarrow_whenQueriesJoinClinicalTables() throws Exception {
        assertThat(CdsJdbcAdmissionGuard.clinical("select * from cds_import_run where id=?"))
                .isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical("update cds_import_run set state=? where id=?"))
                .isFalse();
        for (String table :
                new String[] {
                    "cds_import_review", "cds_import_preparation", "cds_import_identity"
                }) {
            assertThat(CdsJdbcAdmissionGuard.clinical("select * from " + table + " where id=?"))
                    .isFalse();
        }
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select * from cds_import_run r join demographic d on"
                                    + " d.demographic_no=r.expected_patients"))
                .isTrue();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "update security set password=(select last_name from demographic"
                                    + " limit 1)"))
                .isTrue();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "insert into cds_import_unreviewed_table values (?)"))
                .isTrue();
    }

    @Test
    void shouldAllowExactExportControlMetadata_withoutExemptingClinicalSourceQueries()
            throws Exception {
        for (String table :
                new String[] {"cds_export_run", "cds_export_event", "cds_export_attempt"}) {
            assertThat(CdsJdbcAdmissionGuard.clinical("select * from " + table + " where id=?"))
                    .isFalse();
            assertThat(CdsJdbcAdmissionGuard.clinical("update " + table + " set id=? where id=?"))
                    .isFalse();
            assertThat(
                            CdsJdbcAdmissionGuard.clinical(
                                    "select r.id from "
                                            + table
                                            + " r join demographic d on d.demographic_no=r.id"))
                    .isTrue();
        }
        assertThat(CdsJdbcAdmissionGuard.clinical("select * from cds_export_run_extra")).isTrue();
        assertThat(CdsJdbcAdmissionGuard.clinical("select * from cds_export_unreviewed")).isTrue();
    }

    @Test
    void shouldAllowOnlyTheExactDatabaseLeaseClock_withoutAdmittingSubqueriesOrMultipleStatements()
            throws Exception {
        assertThat(CdsJdbcAdmissionGuard.clinical("SELECT UNIX_TIMESTAMP(CURRENT_TIMESTAMP(6))"))
                .isFalse();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "SELECT UNIX_TIMESTAMP(CURRENT_TIMESTAMP(6)) FROM demographic"))
                .isTrue();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "SELECT UNIX_TIMESTAMP(CURRENT_TIMESTAMP(6)) UNION SELECT"
                                    + " demographic_no FROM demographic"))
                .isTrue();
        assertThatThrownBy(
                        () ->
                                CdsJdbcAdmissionGuard.clinical(
                                        "SELECT UNIX_TIMESTAMP(CURRENT_TIMESTAMP(6)); COMMIT"))
                .isInstanceOf(SQLException.class);
    }

    @Test
    void shouldClassifyMariaDbSharedLocks_withoutChangingClinicalOrStatementBoundaries()
            throws Exception {
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select c.id from cds_import_admission c where c.id=? lock in share"
                                    + " mode"))
                .isFalse();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select d.demographic_no from demographic d where"
                                    + " d.demographic_no=? LOCK IN SHARE MODE;"))
                .isTrue();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select r.id from cds_import_run r join demographic d on"
                                    + " d.demographic_no=r.expected_patients lock in share mode"))
                .isTrue();
        assertThatThrownBy(
                        () ->
                                CdsJdbcAdmissionGuard.clinical(
                                        "select 1; select id from cds_import_admission lock in"
                                            + " share mode"))
                .isInstanceOf(SQLException.class);
        assertThatThrownBy(
                        () ->
                                CdsJdbcAdmissionGuard.clinical(
                                        "select id from cds_import_admission lock in share mode;"
                                            + " commit"))
                .isInstanceOf(SQLException.class);
    }

    @Test
    void shouldAdmitExactProviderBinaryCasts_withoutExemptingNestedClinicalOrRoutineSql()
            throws Exception {
        for (String sql :
                new String[] {
                    "select provider_no from provider where ohip_no=? and CAST(ohip_no AS"
                        + " BINARY)=CAST(? AS BINARY) order by provider_no limit ?",
                    "select provider_no from provider where practitionerNoType='CPSO' and"
                        + " practitionerNo=? and CAST(practitionerNoType AS BINARY)=CAST('CPSO' AS"
                        + " BINARY) and CAST(practitionerNo AS BINARY)=CAST(? AS BINARY) order by"
                        + " provider_no limit ?",
                    "select provider_no from provider where first_name=CONVERT(? USING utf8mb4)"
                        + " COLLATE utf8mb4_uca1400_ai_ci and last_name=CONVERT(? USING latin1)"
                        + " COLLATE latin1_general_ci and CAST(CONVERT(first_name USING"
                        + " utf8mb4) AS BINARY)=CAST(CONVERT(? USING utf8mb4) AS BINARY) and"
                        + " CAST(CONVERT(last_name USING utf8mb4) AS BINARY)=CAST(CONVERT(? USING"
                        + " utf8mb4) AS BINARY) order by provider_no limit ?"
                }) {
            assertThat(CdsJdbcAdmissionGuard.clinical(sql)).isFalse();
        }
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select CAST((select last_name from demographic limit 1) AS BINARY)"
                                    + " from provider"))
                .isTrue();
        for (String sql :
                new String[] {
                    "select CAST(rewrite_chart() AS BINARY) from provider",
                    "select CAST(clinic.rewrite_chart() AS BINARY) from provider",
                    "select provider_no from provider where CAST(first_name AS BINARY)=CAST(? AS"
                        + " BINARY); commit"
                }) {
            assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical(sql))
                    .isInstanceOf(SQLException.class);
        }
    }

    @Test
    void shouldRefuseImplicitCommitAndRoutineEscapes_whenGuardIsInstalled() {
        for (String sql :
                new String[] {
                    "truncate table demographic",
                    "set autocommit=1",
                    "call rewrite_chart()",
                    "select rewrite_chart() from security",
                    "update demographic set last_name='x'; commit",
                    "show variables; update demographic set last_name='x'",
                    "select 1; commit"
                }) {
            assertThatThrownBy(() -> CdsJdbcAdmissionGuard.clinical(sql), sql)
                    .isInstanceOf(SQLException.class);
        }
    }

    @Test
    void shouldPreserveAuthenticationAndMetadataReads_duringMaintenance() throws Exception {
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select provider_no from security where user_name=?"))
                .isFalse();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select * from ResourceStorage where active=true"))
                .isFalse();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select * from information_schema.tables where"
                                    + " table_schema=database()"))
                .isFalse();
        assertThat(
                        CdsJdbcAdmissionGuard.clinical(
                                "select INFO from information_schema.PROCESSLIST"))
                .isTrue();
        assertThat(CdsJdbcAdmissionGuard.clinical("show full processlist")).isTrue();
    }
    @Test
    void shouldKeepClinicalJoinsBlocked_whenMobileAuthenticationRemainsAvailable() throws Exception {
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "select a.flow_id from mobile_authorization a join mobile_device d on a.jkt=d.jkt")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "delete from mobile_authorization where flow_id=?")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "select a.flow_id from mobile_authorization a join appointment p on p.provider_no=?")).isTrue();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "insert into mobile_proof select * from demographic")).isTrue();
        assertThat(CdsJdbcAdmissionGuard.clinical("select * from mobile_document")).isTrue();
        // A schema-qualified name is classified by its table, as the ledger and login tables are.
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "delete from carlos.mobile_device where security_no=?")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "select * from carlos.mobile_device d join carlos.demographic p on p.provider_no=d.provider_no"))
                .isTrue();
        // Withdrawal and enrolment hold the account row; that is a read of a login table.
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT security_no FROM security WHERE security_no=? FOR UPDATE")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT provider_no FROM provider WHERE provider_no=? FOR UPDATE")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT * FROM mobile_client WHERE client_id=? FOR UPDATE")).isFalse();
    }

    @Test
    void shouldRestrictSmartMaintenanceAllowlist_toAuthAndWriteOnlyAudit() throws Exception {
        // L-5: live grant/launch revocation and write-only audit logging remain operational during maintenance.
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "UPDATE fhir_smart_authorization SET status='REVOKED' WHERE security_no=?")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "UPDATE fhir_smart_launch_context SET consumed_at=? WHERE security_no=?")).isFalse();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "INSERT INTO fhir_smart_audit_log (operation, outcome) VALUES ('REVOKE', 'SUCCESS')")).isFalse();

        // L-5: reading PHI-bearing SMART audit log or mutating/reading config/client/signing-key tables MUST be blocked!
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT demographic_no, actor_provider_no FROM fhir_smart_audit_log")).isTrue();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT fhir_base_url FROM fhir_smart_config WHERE id=1")).isTrue();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT client_id FROM fhir_smart_client WHERE enabled=1")).isTrue();
        assertThat(CdsJdbcAdmissionGuard.clinical(
                "SELECT kid FROM fhir_smart_signing_key WHERE active=1")).isTrue();
    }

    @Test
    void shouldClearGateHeld_whenExplicitTransactionHitsDeadlockTimeoutOrCommitFailure() throws Exception {
        var lockChecks = new java.util.concurrent.atomic.AtomicInteger();
        var raw = mock(java.sql.Connection.class);
        when(raw.getAutoCommit()).thenReturn(false);
        var clinicalStmt = mock(java.sql.Statement.class);
        when(raw.createStatement()).thenReturn(clinicalStmt);
        var batchWithDeadlock = new java.sql.BatchUpdateException("batch failed", "HY000", 0, new int[0]);
        batchWithDeadlock.setNextException(new java.sql.SQLException("Lock wait timeout exceeded", "HY000", 1205));
        var initialRows = mock(java.sql.ResultSet.class);
        var afterDeadlock = mock(java.sql.ResultSet.class);
        var afterTimeout = mock(java.sql.ResultSet.class);
        var afterCommitFailure = mock(java.sql.ResultSet.class);
        when(clinicalStmt.executeQuery("SELECT * FROM demographic"))
                .thenReturn(initialRows)
                .thenThrow(new java.sql.SQLTransactionRollbackException("Deadlock found", "40001", 1213))
                .thenReturn(afterDeadlock)
                .thenThrow(batchWithDeadlock)
                .thenReturn(afterTimeout)
                .thenReturn(afterCommitFailure);
        when(raw.prepareStatement(anyString())).thenAnswer(call -> {
            String sql = call.getArgument(0);
            var ps = mock(java.sql.PreparedStatement.class);
            var rs = mock(java.sql.ResultSet.class);
            when(ps.executeQuery()).thenReturn(rs);
            if (sql.contains("IS_USED_LOCK") && !sql.contains("cds_import_admission")) {
                lockChecks.incrementAndGet();
                when(rs.next()).thenReturn(true);
                when(rs.wasNull()).thenReturn(true);
            } else if (sql.contains("cds_import_admission")) {
                when(rs.next()).thenReturn(true);
                when(rs.getBoolean(1)).thenReturn(false);
                when(rs.getBoolean(6)).thenReturn(false);
            }
            return ps;
        });
        doThrow(new java.sql.SQLException("commit failed", "40001")).when(raw).commit();

        var state = new CdsJdbcAdmissionState("FAKE-deadlock-lock");
        java.sql.Connection guarded = CdsJdbcAdmissionGuard.wrap(raw, state);
        var statement = guarded.createStatement();

        // First clinical query acquires gateHeld (lockChecks == 1).
        statement.executeQuery("SELECT * FROM demographic");
        assertThat(lockChecks).hasValue(1);

        // Deadlock (1213) rolls back server transaction; gateHeld must be cleared without re-admitting during the throw.
        assertThatThrownBy(() -> statement.executeQuery("SELECT * FROM demographic"))
                .isInstanceOf(java.sql.SQLTransactionRollbackException.class);
        assertThat(lockChecks).hasValue(1);
        statement.executeQuery("SELECT * FROM demographic");
        assertThat(lockChecks).hasValue(2);

        // Lock wait timeout (1205) in getNextException() must also clear gateHeld for innodb_rollback_on_timeout=ON.
        assertThatThrownBy(() -> statement.executeQuery("SELECT * FROM demographic"))
                .isInstanceOf(java.sql.BatchUpdateException.class);
        assertThat(lockChecks).hasValue(2);
        statement.executeQuery("SELECT * FROM demographic");
        assertThat(lockChecks).hasValue(3);

        // Failed commit() must also clear gateHeld so the next query re-admits.
        assertThatThrownBy(guarded::commit).isInstanceOf(java.sql.SQLException.class);
        assertThat(lockChecks).hasValue(3);
        statement.executeQuery("SELECT * FROM demographic");
        assertThat(lockChecks).hasValue(4);
    }

    @Test
    void shouldDiscardSession_whenExplicitCommitDuringImplicitTransactionFailsAutoCommitRestore() throws Exception {
        var raw = mock(java.sql.Connection.class);
        when(raw.getAutoCommit()).thenReturn(true);
        doThrow(new java.sql.SQLException("restore failed", "08S01"))
                .when(raw).setAutoCommit(true);
        var clinicalStmt = mock(java.sql.Statement.class);
        when(raw.createStatement()).thenReturn(clinicalStmt);
        var implicitRows = mock(java.sql.ResultSet.class);
        when(clinicalStmt.executeQuery("SELECT * FROM demographic")).thenReturn(implicitRows);
        when(raw.prepareStatement(anyString())).thenAnswer(call -> {
            String sql = call.getArgument(0);
            var ps = mock(java.sql.PreparedStatement.class);
            var rs = mock(java.sql.ResultSet.class);
            when(ps.executeQuery()).thenReturn(rs);
            if (sql.contains("IS_USED_LOCK") && !sql.contains("cds_import_admission")) {
                when(rs.next()).thenReturn(true);
                when(rs.wasNull()).thenReturn(true);
            } else if (sql.contains("cds_import_admission")) {
                when(rs.next()).thenReturn(true);
                when(rs.getBoolean(1)).thenReturn(false);
                when(rs.getBoolean(6)).thenReturn(false);
            }
            return ps;
        });

        var state = new CdsJdbcAdmissionState("FAKE-restore-lock");
        java.sql.Connection guarded = CdsJdbcAdmissionGuard.wrap(raw, state);
        guarded.createStatement().executeQuery("SELECT * FROM demographic");

        // A committed transaction cannot be rolled back, and the session is unsafe for reuse.
        assertThatThrownBy(guarded::commit).isInstanceOf(java.sql.SQLException.class);
        var order = inOrder(raw);
        order.verify(raw).commit();
        order.verify(raw).setAutoCommit(true);
        order.verify(raw).abort(any());
        verify(raw, never()).rollback();
        verify(raw, never()).close();
    }
}
