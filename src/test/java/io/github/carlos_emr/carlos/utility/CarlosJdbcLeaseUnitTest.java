/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** One pool slot forces the next borrower to reuse the returned session. */
@Tag("unit")
@Isolated
class CarlosJdbcLeaseUnitTest extends CarlosUnitTestBase {
    enum Guard { NONE, METADATA, ADMISSION }
    enum Write { ORDINARY, LARGE, LARGE_BATCH, PREPARED_LARGE, UNWRAPPED }

    private static CarlosDataSource pool(Guard guard) {
        var pool = new CarlosDataSource();
        pool.setUrl("jdbc:h2:mem:lease_" + UUID.randomUUID());
        pool.setMaxTotal(1);
        pool.setMinIdle(1);
        switch (guard) {
            case NONE -> { }
            case METADATA -> pool.enableCdsMetadataGuard();
            case ADMISSION -> pool.installCdsAdmissionState(new CdsJdbcAdmissionState("fixture"));
        }
        return pool;
    }

    private static Stream<Arguments> manualTransactions() {
        return Arrays.stream(Guard.values()).flatMap(guard -> Arrays.stream(Write.values())
                .filter(write -> guard != Guard.ADMISSION || write != Write.UNWRAPPED)
                .flatMap(write -> Stream.of(Arguments.of(guard, write, true), Arguments.of(guard, write, false))));
    }

    @ParameterizedTest
    @MethodSource("manualTransactions")
    void shouldRollbackUncommittedWork_whenLeaseCloses(Guard guard, Write write, boolean defaultAutoCommit)
            throws SQLException {
        try (var pool = pool(guard);
             var observer = DriverManager.getConnection(pool.getUrl());
             var query = observer.createStatement()) {
            pool.setDefaultAutoCommit(defaultAutoCommit);
            // The admission guard allows this administrative table without MariaDB's clinical lock.
            query.execute("CREATE TABLE mobile_client (id INT)");
            try (var first = pool.getConnection()) {
                if (defaultAutoCommit) first.setAutoCommit(false);
                assertThat(first.getAutoCommit()).isFalse();
                // Additional SQL on this lease could mark the transaction dirty and hide the bug.
                insert(first, write);
            }
            try (var next = pool.getConnection()) {
                assertThat(next.getAutoCommit()).isEqualTo(defaultAutoCommit);
                if (!defaultAutoCommit) next.commit();
            }
            try (var rows = query.executeQuery("SELECT COUNT(*) FROM mobile_client")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt(1)).isZero();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRestoreAutoCommit_whenVendorHandleChangesTheSession(boolean cacheAutoCommit) throws SQLException {
        try (var pool = pool(Guard.NONE);
             var observer = DriverManager.getConnection(pool.getUrl());
             var query = observer.createStatement()) {
            pool.setDefaultAutoCommit(true);
            query.execute("CREATE TABLE mobile_client (id INT)");
            try (var first = pool.getConnection()) {
                if (cacheAutoCommit) first.setAutoCommit(true);
                var physical = first.unwrap(org.h2.jdbc.JdbcConnection.class);
                physical.setAutoCommit(false);
                insert(physical, Write.ORDINARY);
            }
            try (var next = pool.getConnection()) {
                assertThat(next.getAutoCommit()).isTrue();
            }
            try (var rows = query.executeQuery("SELECT COUNT(*) FROM mobile_client")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt(1)).isZero();
            }
        }
    }

    private static void insert(Connection loan, Write write) throws SQLException {
        String sql = "INSERT INTO mobile_client VALUES (1)";
        switch (write) {
            case PREPARED_LARGE -> {
                try (var statement = loan.prepareStatement(sql)) {
                    assertThat(statement.executeLargeUpdate()).isOne();
                }
            }
            case UNWRAPPED -> {
                try (var statement = loan.unwrap(org.h2.jdbc.JdbcConnection.class).createStatement()) {
                    assertThat(statement.executeUpdate(sql)).isOne();
                }
            }
            case ORDINARY, LARGE, LARGE_BATCH -> {
                try (var statement = loan.createStatement()) {
                    if (write == Write.ORDINARY) {
                        assertThat(statement.executeUpdate(sql)).isOne();
                    } else if (write == Write.LARGE) {
                        assertThat(statement.executeLargeUpdate(sql)).isOne();
                    } else {
                        statement.addBatch(sql);
                        assertThat(statement.executeLargeBatch()).containsExactly(1L);
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Guard.class)
    void shouldRetireMetadataAndCursors_whenTheSessionIsReused(Guard guard) throws SQLException {
        try (var pool = pool(guard);
             var first = pool.getConnection();
             var statement = first.prepareStatement("SELECT 1");
             var results = statement.executeQuery();
             var tables = first.getMetaData().getTables(null, null, "%", null)) {
            DatabaseMetaData metadata = first.getMetaData();
            assertThat(metadata.unwrap(DatabaseMetaData.class)).isSameAs(metadata);
            assertThat(tables.unwrap(ResultSet.class)).isSameAs(tables);
            assertThat(results.getStatement()).isSameAs(statement);
            if (guard == Guard.ADMISSION) {
                assertThatThrownBy(() -> metadata.unwrap(org.h2.jdbc.JdbcDatabaseMetaData.class))
                        .isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> tables.unwrap(org.h2.jdbc.JdbcResultSet.class))
                        .isInstanceOf(SQLException.class);
            }
            first.close();
            try (var next = pool.getConnection()) {
                assertThatThrownBy(first::beginRequest).isInstanceOf(SQLException.class);
                assertThatThrownBy(first::endRequest).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> first.setShardingKey(null)).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> first.setShardingKey(null, null)).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> first.setShardingKeyIfValid(null, 1)).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> first.setShardingKeyIfValid(null, null, 1)).isInstanceOf(SQLException.class);
                assertThat(metadata.getConnection()).isSameAs(first);
                assertThat(metadata.getConnection().isClosed()).isTrue();
                assertThatThrownBy(() -> metadata.getTables(null, null, "%", null))
                        .isInstanceOfSatisfying(SQLException.class,
                                failure -> assertThat(failure.getSQLState()).isEqualTo("08003"));
                assertThat(statement.isClosed()).isTrue();
                assertThatThrownBy(statement::executeQuery).isInstanceOf(SQLException.class);
                for (var rows : new ResultSet[]{results, tables}) {
                    assertThat(rows.isClosed()).isTrue();
                    assertThatThrownBy(rows::next).isInstanceOfSatisfying(SQLException.class,
                            failure -> assertThat(failure.getSQLState()).isEqualTo("08003"));
                    assertThatThrownBy(rows::getStatement).isInstanceOf(SQLException.class);
                    rows.close();
                }
                assertThat(next.isValid(1)).isTrue();
            }
        }
    }
}
