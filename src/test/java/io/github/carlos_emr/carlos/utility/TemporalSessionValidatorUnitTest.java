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
import java.time.ZoneOffset;
import java.time.zone.ZoneRulesProvider;
import java.util.Properties;
import java.util.TimeZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

@Tag("unit")
class TemporalSessionValidatorUnitTest {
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
        TemporalSessionValidator.verifyClinical(connection, clinic);
        verify(statement).executeQuery();
        verify(row).close();
        verify(statement).close();
        verify(connection, never()).close();
    }

    @Test
    @ResourceLock("java.util.TimeZone")
    void shouldRequireOneMatchingSite_whenValidatingARestoredDatabase() throws SQLException {
        var previous = TimeZone.getDefault();
        String name = clinic.zone().getId();
        var settings = new Properties();
        settings.setProperty("cds.import.clinicalZone", name);
        settings.setProperty("cds.export.clinicalZone", name);
        var query = mock(PreparedStatement.class);
        var site = mock(ResultSet.class);
        when(connection.prepareStatement(startsWith("SELECT zone_id"))).thenReturn(query);
        when(query.executeQuery()).thenReturn(site);
        clocks(name, "2006-03-20 07:00:00", "2025-03-09 01:59:59", "2025-03-09 03:00:00",
                "2025-11-02 01:30:00", "2025-11-02 01:30:00", "2030-01-15 07:00:00", "2030-07-15 08:00:00");
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(clinic.zone()));
            assertThrows(IllegalArgumentException.class,
                    () -> TemporalSessionValidator.verifySite(connection, clinic, 0, name, settings));
            assertThrows(IllegalStateException.class,
                    () -> TemporalSessionValidator.verifySite(connection, clinic, 2, null, settings));
            verify(statement, never()).executeQuery();

            String rules = ZoneRulesProvider.getVersions(name).lastKey();
            when(site.next()).thenReturn(true, false);
            when(site.getString(1)).thenReturn(name);
            when(site.getString(2)).thenReturn("2");
            when(site.getString(3)).thenReturn(rules);
            TemporalSessionValidator.verifySite(connection, clinic, 2, name, settings);
            verify(site).close();
            verify(query).close();

            when(site.next()).thenReturn(false);
            assertSiteRefused(settings, "Temporal site configuration is missing or mismatched");
            when(site.next()).thenReturn(true);
            when(site.getString(1)).thenReturn("America/Vancouver", name);
            assertSiteRefused(settings, "Temporal site configuration is missing or mismatched");
            when(site.getString(2)).thenReturn(null, "2");
            assertSiteRefused(settings, "Temporal site configuration is missing or mismatched");
            when(site.getString(3)).thenReturn("stale", rules);
            assertSiteRefused(settings, "Temporal site configuration is missing or mismatched");
            assertSiteRefused(settings, "Inconclusive temporal site configuration");
            when(site.next()).thenReturn(true, false);
            when(query.getWarnings()).thenReturn(new SQLWarning());
            assertSiteRefused(settings, "Inconclusive temporal site configuration");
            when(site.next()).thenReturn(true, false);
            when(site.getWarnings()).thenReturn(new SQLWarning());
            assertSiteRefused(settings, "Inconclusive temporal site configuration");
            verify(connection, never()).close();
        } finally {
            TimeZone.setDefault(previous);
        }
    }

    private void assertSiteRefused(Properties settings, String reason) throws SQLException {
        when(row.next()).thenReturn(true, false);
        String name = clinic.zone().getId();
        var failure = assertThrows(SQLException.class, () -> TemporalSessionValidator.verifySite(
                connection, clinic, 2, name, settings));
        assertEquals(reason, failure.getMessage());
    }

    @Test
    void shouldCheckIndependentRules_beforeTrustingDatabaseAgreement() throws SQLException {
        for (String id : new String[]{"America/Toronto", "America/Regina", "America/Dawson_Creek",
                "America/Vancouver"}) {
            TemporalSessionValidator.verifyRules(id, ZoneId.of(id).getRules());
        }
        // Los Angeles still falls back in November 2026. Older Vancouver rules did too.
        var seasonal = ZoneId.of("America/Los_Angeles").getRules();
        var fixed = ZoneOffset.ofHours(-5).getRules();
        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyRules("America/Vancouver", seasonal));
        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyRules("America/Toronto", fixed));
        var unknown = new ClinicZone(ZoneId.of("America/Halifax"));
        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyClinical(connection, unknown));
        verify(statement, never()).executeQuery();
    }

    @Test
    void shouldRejectRowWarnings_beforeAdvancingTheCursor() throws SQLException {
        utc();
        when(row.getWarnings()).thenReturn(new SQLWarning("clock conversion"));
        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyUtc(connection));
        verify(row).next();
        verify(row).close();
    }

    @Test
    void shouldRejectAReusedUtcConnection_whenBorrowedForClinicalQueries() throws SQLException {
        utc();
        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyClinical(connection, clinic));
        verify(statement).close();
    }

    @Test
    void shouldRejectStaleOrMissingRules_evenWhenTheZoneNameMatches() throws SQLException {
        clocks("America/Toronto", "2006-03-20 07:00:00", "2025-03-09 01:59:59", "2025-03-09 02:00:00");
        SQLException stale = assertThrows(SQLException.class,
                () -> TemporalSessionValidator.verifyClinical(connection, clinic));
        assertEquals("Database and JVM time zone rules disagree", stale.getMessage());
        when(row.next()).thenReturn(true, false);
        when(row.getString(4)).thenReturn(null);
        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyClinical(connection, clinic));
    }

    @Test
    void shouldCheckUtc_againAfterReborrow() throws SQLException {
        utc();
        TemporalSessionValidator.verifyUtc(connection);
        when(row.next()).thenReturn(true, false);
        when(row.getString(1)).thenReturn("SYSTEM");
        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyUtc(connection));
    }

    @Test
    void shouldRejectMissingOrDuplicateResults_andWarnings() throws SQLException {
        utc();
        when(row.next()).thenReturn(false);
        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyUtc(connection));
        when(row.next()).thenReturn(true, true);
        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyUtc(connection));
        when(row.next()).thenReturn(true, false);
        when(statement.getWarnings()).thenReturn(new SQLWarning("invalid conversion"));
        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyUtc(connection));
    }
}
