/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.phone.PhoneStorageCheck.Count;
import io.github.carlos_emr.carlos.phone.PhoneStorageCheck.Result;
import io.github.carlos_emr.carlos.phone.PhoneStorageState.Status;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

@Tag("unit")
@DisplayName("PhoneConversionStateLoader")
@ResourceLock(PhoneStorageStateTestSupport.LOCK)
class PhoneConversionStateLoaderUnitTest {

    @AfterEach
    void resetState() {
        PhoneStorageStateTestSupport.reset();
    }

    /** A check that answers as told and never reads the connection. */
    private record FakeCheck(boolean run, long total, int skipped) implements PhoneConversionStateLoader.Check {

        FakeCheck(boolean run, long total) {
            this(run, total, 0);
        }

        @Override
        public boolean runOnRecord(Connection connection) {
            return run;
        }

        @Override
        public Result notStored(Connection connection) {
            List<Count> waiting = total == 0 ? List.of() : List.of(new Count("demographic", "phone", total));
            List<Count> unchecked = new ArrayList<>();
            for (int i = 0; i < skipped; i++) {
                unchecked.add(new Count("site", "fax" + i, 0));
            }
            return new Result(waiting, unchecked);
        }
    }

    private static DataSource dataSource(Connection connection) throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        return dataSource;
    }

    @Test
    void shouldBeActive_onlyWithARunRecordAndNothingWaiting() throws Exception {
        Connection connection = mock(Connection.class);

        new PhoneConversionStateLoader(dataSource(connection), new FakeCheck(false, 0)).load();
        assertThat(PhoneStorageState.status()).isEqualTo(Status.NO_RUN_RECORD);
        assertThat(PhoneStorageState.active()).isFalse();

        new PhoneConversionStateLoader(dataSource(connection), new FakeCheck(true, 3)).load();
        assertThat(PhoneStorageState.status()).isEqualTo(Status.VALUES_WAITING);
        assertThat(PhoneStorageState.waitingCount()).isEqualTo(3);
        assertThat(PhoneStorageState.active()).isFalse();

        new PhoneConversionStateLoader(dataSource(connection), new FakeCheck(true, 0)).load();
        assertThat(PhoneStorageState.status()).isEqualTo(Status.ACTIVE);
        assertThat(PhoneStorageState.waitingCount()).isZero();
        assertThat(PhoneStorageState.active()).isTrue();

        verify(connection, times(3)).close();
    }

    @Test
    void shouldWait_whenAFieldCouldNotBeChecked() throws Exception {
        Connection connection = mock(Connection.class);
        try (LogCapture log = LogCapture.forLogger(PhoneConversionStateLoader.class)) {
            new PhoneConversionStateLoader(dataSource(connection), new FakeCheck(true, 0, 2)).load();
            assertThat(log.messages()).singleElement().satisfies(message -> {
                assertThat(message).contains("VALUES_WAITING").contains("2 fields not checked");
                assertThat(message).doesNotContain("site").doesNotContain("fax");
            });
        }
        assertThat(PhoneStorageState.status()).isEqualTo(Status.VALUES_WAITING);
        assertThat(PhoneStorageState.waitingCount()).isZero();
        assertThat(PhoneStorageState.active()).isFalse();
    }

    @Test
    void shouldStayPassive_whenTheCheckFails() throws Exception {
        PhoneStorageStateTestSupport.activate();
        DataSource failing = mock(DataSource.class);
        when(failing.getConnection()).thenThrow(new SQLException("no database"));

        try (LogCapture log = LogCapture.forLogger(PhoneConversionStateLoader.class)) {
            assertThatCode(() -> new PhoneConversionStateLoader(failing, new FakeCheck(true, 0)).load())
                    .doesNotThrowAnyException();
            assertThat(log.messages()).isNotEmpty();
        }
        assertThat(PhoneStorageState.status()).isEqualTo(Status.NO_RUN_RECORD);
        assertThat(PhoneStorageState.active()).isFalse();
    }

    @Test
    void shouldLogStatusAndCountOnly_forEveryStart() throws Exception {
        Connection connection = mock(Connection.class);
        try (LogCapture log = LogCapture.forLogger(PhoneConversionStateLoader.class)) {
            new PhoneConversionStateLoader(dataSource(connection), new FakeCheck(true, 1204)).load();
            assertThat(log.messages()).singleElement().satisfies(message -> {
                assertThat(message).contains("VALUES_WAITING").contains("1204");
                assertThat(message).doesNotContain("+1").doesNotContain("555");
            });
        }
    }

    @Test
    void shouldStartPassive_onH2WithoutArchiveTableOrMariaDbSql() throws Exception {
        JdbcDataSource h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:phone_loader_" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        try (Connection keepOpen = h2.getConnection()) {
            assertThatCode(() -> new PhoneConversionStateLoader(h2).load()).doesNotThrowAnyException();
            assertThat(PhoneStorageState.status()).isEqualTo(Status.NO_RUN_RECORD);

            // With a run row, the MariaDB shape check meets H2: whatever H2 makes of it, the start goes on.
            try (Statement statement = keepOpen.createStatement()) {
                statement.execute("CREATE TABLE \"phone_number_original\" (\"kind\" VARCHAR(16))");
                statement.execute("INSERT INTO \"phone_number_original\" VALUES ('run')");
            }
            assertThatCode(() -> new PhoneConversionStateLoader(h2).load()).doesNotThrowAnyException();
            assertThat(PhoneStorageState.status()).isIn(Status.NO_RUN_RECORD, Status.ACTIVE);
        }
    }

    @Test
    void shouldDefaultToPassive_forNewProcess() {
        PhoneStorageStateTestSupport.reset();
        assertThat(PhoneStorageState.status()).isEqualTo(Status.NO_RUN_RECORD);
        assertThat(PhoneStorageState.waitingCount()).isZero();
        assertThat(PhoneStorageState.active()).isFalse();
    }
}
