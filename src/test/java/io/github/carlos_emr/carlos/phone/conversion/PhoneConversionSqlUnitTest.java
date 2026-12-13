/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.phone.conversion.PhoneNumberConversion.Mode;
import io.github.carlos_emr.carlos.phone.conversion.PhoneNumberConversion.Options;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Verifies that {@link ConversionSchema} and {@link PhoneNumberConversion} use standard
 * {@code CAST(... AS BINARY)} comparisons rather than the deprecated {@code BINARY expr} operator.
 */
@Tag("unit")
@DisplayName("Phone conversion SQL syntax")
class PhoneConversionSqlUnitTest {

    private static final Pattern DEPRECATED_BINARY_OPERATOR = Pattern.compile("(?i)\\bBINARY\\s+");

    @Test
    void shouldUseCastAsBinary_whenReadingConversionSchema() throws SQLException {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet rows = mock(ResultSet.class);
        List<String> executedSql = new ArrayList<>();
        when(rows.next()).thenReturn(false);
        when(statement.executeQuery()).thenReturn(rows);
        when(connection.prepareStatement(anyString())).thenAnswer(invocation -> {
            executedSql.add(invocation.getArgument(0, String.class));
            return statement;
        });

        ConversionSchema.read(connection, null);

        assertThat(executedSql).singleElement().satisfies(sql -> {
            assertThat(sql).contains("CAST(c.TABLE_NAME AS BINARY)=CAST(t.TABLE_NAME AS BINARY)");
            assertThat(sql).contains("t.TABLE_TYPE='BASE TABLE'");
            assertThat(DEPRECATED_BINARY_OPERATOR.matcher(sql).find()).isFalse();
        });
    }

    @Test
    void shouldUseCastAsBinary_whenRunningConversionQueries() throws SQLException {
        Connection connection = mock(Connection.class);
        List<String> executedSql = new ArrayList<>();
        when(connection.getAutoCommit()).thenReturn(false);
        when(connection.prepareStatement(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0, String.class);
            executedSql.add(sql);
            return preparedStatementFor(sql);
        });
        when(connection.prepareStatement(anyString(), anyInt())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0, String.class);
            executedSql.add(sql);
            assertThat(invocation.getArgument(1, Integer.class)).isEqualTo(Statement.RETURN_GENERATED_KEYS);
            PreparedStatement insertRun = mock(PreparedStatement.class);
            ResultSet keys = mock(ResultSet.class);
            when(insertRun.executeUpdate()).thenReturn(1);
            when(insertRun.getGeneratedKeys()).thenReturn(keys);
            when(keys.next()).thenReturn(true, false);
            when(keys.getLong(1)).thenReturn(7L);
            return insertRun;
        });

        PhoneNumberConversion.run(connection, new Options(Mode.CONVERT, "import", "604", null, List.of("clinic")));

        assertThat(executedSql)
                .anySatisfy(sql -> assertThat(sql)
                        .contains("DELETE original FROM phone_number_original")
                        .contains("CAST(original.table_name AS BINARY)=CAST(? AS BINARY)"))
                .anySatisfy(sql -> assertThat(sql)
                        .contains("UPDATE `clinic`")
                        .contains("CAST(`clinic_phone` AS BINARY)<=>CAST(? AS BINARY)"))
                .anySatisfy(sql -> assertThat(sql)
                        .contains("SELECT value_after FROM phone_number_original")
                        .contains("CAST(row_key AS BINARY)=CAST(? AS BINARY)"))
                .allSatisfy(sql -> assertThat(DEPRECATED_BINARY_OPERATOR.matcher(sql).find())
                        .as("SQL should not use deprecated BINARY expr syntax: %s", sql)
                        .isFalse());
    }

    private static PreparedStatement preparedStatementFor(String sql) throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        if (sql.contains("information_schema.COLUMNS")) {
            ResultSet rows = schemaRows();
            when(statement.executeQuery()).thenReturn(rows);
        } else if (sql.startsWith("SELECT `clinic_no`")) {
            ResultSet rows = clinicPageRows();
            when(statement.executeQuery()).thenReturn(rows);
        } else if (sql.startsWith("SELECT `clinic_phone` FROM `clinic`")) {
            ResultSet readback = mock(ResultSet.class);
            when(readback.next()).thenReturn(true, false);
            when(readback.getString(1)).thenReturn("+16045550123");
            when(statement.executeQuery()).thenReturn(readback);
        } else if (sql.startsWith("UPDATE ") || sql.startsWith("INSERT ")) {
            when(statement.executeUpdate()).thenReturn(1);
        } else if (sql.startsWith("DELETE ")) {
            when(statement.executeUpdate()).thenReturn(0);
        } else {
            ResultSet empty = mock(ResultSet.class);
            when(empty.next()).thenReturn(false);
            when(statement.executeQuery()).thenReturn(empty);
        }
        return statement;
    }

    private static ResultSet schemaRows() throws SQLException {
        List<Object[]> rows = List.of(
                new Object[] {"phone_number_original", "id", 0L, 0L, null, "PRI", "auto_increment", "InnoDB"},
                new Object[] {"clinic", "clinic_no", 0L, 0L, null, "PRI", "auto_increment", "InnoDB"},
                new Object[] {"clinic", "clinic_phone", 32L, 128L, "utf8mb4", "", "", "InnoDB"},
                new Object[] {"clinic", "clinic_fax", 10L, 40L, "utf8mb4", "", "", "InnoDB"});
        AtomicInteger index = new AtomicInteger(-1);
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenAnswer(ignored -> index.incrementAndGet() < rows.size());
        when(rs.getString(anyInt())).thenAnswer(inv -> (String) rows.get(index.get())[inv.getArgument(0, Integer.class) - 1]);
        when(rs.getLong(anyInt())).thenAnswer(inv -> (Long) rows.get(index.get())[inv.getArgument(0, Integer.class) - 1]);
        return rs;
    }

    private static ResultSet clinicPageRows() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, false);
        when(rs.getString(1)).thenReturn("1");
        when(rs.getString(2)).thenReturn("604-555-0123");
        when(rs.getString(3)).thenReturn("604-555-0124");
        return rs;
    }
}
