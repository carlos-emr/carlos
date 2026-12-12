/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.utility;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.temporal.ClinicZone;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLWarning;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class TemporalSessionVerifierUnitTest {
    private final Connection connection = mock(Connection.class);
    private final PreparedStatement statement = mock(PreparedStatement.class);
    private final ResultSet row = mock(ResultSet.class);
    private final ClinicZone clinic = new ClinicZone(ZoneId.of("America/Toronto"));

    @BeforeEach
    void setup() throws SQLException {
        when(connection.prepareStatement(startsWith("SELECT @@session.time_zone"))).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(row);
        when(row.next()).thenReturn(true, false);
    }

    private void clocks(String... values) throws SQLException {
        for (int i = 0; i < values.length; i++) {
            when(row.getString(i + 1)).thenReturn(values[i]);
        }
    }

    private void utc() throws SQLException {
        clocks("+00:00", "2006-03-20 12:00:00", "2025-03-09 06:59:59", "2025-03-09 07:00:00",
                "2025-11-02 05:30:00", "2025-11-02 06:30:00", "2030-01-15 12:00:00", "2030-07-15 12:00:00");
    }

    @Test
    void shouldRequireTheNamedZoneAndRules_onTheBorrowedClinicalConnection() throws SQLException {
        clocks("America/Toronto", "2006-03-20 07:00:00", "2025-03-09 01:59:59", "2025-03-09 03:00:00",
                "2025-11-02 01:30:00", "2025-11-02 01:30:00", "2030-01-15 07:00:00", "2030-07-15 08:00:00");
        TemporalSessionVerifier.verifyClinical(connection, clinic);
        verify(statement).executeQuery();
        verify(row).close();
        verify(statement).close();
        verify(connection, never()).close();
    }

    @Test
    void shouldRejectAReusedUtcConnection_whenBorrowedForClinicalQueries() throws SQLException {
        utc();
        assertThrows(SQLException.class, () -> TemporalSessionVerifier.verifyClinical(connection, clinic));
        verify(statement).close();
    }

    @Test
    void shouldRejectStaleOrMissingRules_evenWhenTheZoneNameMatches() throws SQLException {
        clocks("America/Toronto", "2006-03-20 07:00:00", "2025-03-09 01:59:59", "2025-03-09 02:00:00");
        SQLException stale = assertThrows(SQLException.class,
                () -> TemporalSessionVerifier.verifyClinical(connection, clinic));
        assertEquals("Database and JVM time zone rules disagree", stale.getMessage());
        when(row.next()).thenReturn(true, false);
        when(row.getString(4)).thenReturn(null);
        assertThrows(SQLException.class, () -> TemporalSessionVerifier.verifyClinical(connection, clinic));
    }

    @Test
    void shouldCheckUtc_againAfterReborrow() throws SQLException {
        utc();
        TemporalSessionVerifier.verifyUtc(connection);
        when(row.next()).thenReturn(true, false);
        when(row.getString(1)).thenReturn("SYSTEM");
        assertThrows(SQLException.class, () -> TemporalSessionVerifier.verifyUtc(connection));
    }

    @Test
    void shouldRejectMissingOrDuplicateResults_andWarnings() throws SQLException {
        utc();
        when(row.next()).thenReturn(false);
        assertThrows(SQLException.class, () -> TemporalSessionVerifier.verifyUtc(connection));
        when(row.next()).thenReturn(true, true);
        assertThrows(SQLException.class, () -> TemporalSessionVerifier.verifyUtc(connection));
        when(row.next()).thenReturn(true, false);
        when(statement.getWarnings()).thenReturn(new SQLWarning("invalid conversion"));
        assertThrows(SQLException.class, () -> TemporalSessionVerifier.verifyUtc(connection));
    }
}
