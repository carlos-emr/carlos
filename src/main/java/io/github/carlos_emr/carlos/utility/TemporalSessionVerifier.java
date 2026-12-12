/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.temporal.ClinicZone;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Read-only preflight on the actual borrowed connection. Never changes a
 * session, closes a caller's connection or substitutes the current offset.
 * These probes can detect divergent rules, not prove full tzdb equivalence.
 */
public final class TemporalSessionVerifier {
    private static final DateTimeFormatter CLOCK =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT);
    // Keep the probes within the portable MariaDB 11.4 epoch range. Include
    // both sides of a spring gap and a fall overlap, plus winter and summer.
    private static final List<Instant> SAMPLES = List.of(
            Instant.parse("2006-03-20T12:00:00Z"),
            Instant.parse("2025-03-09T06:59:59Z"), Instant.parse("2025-03-09T07:00:00Z"),
            Instant.parse("2025-11-02T05:30:00Z"), Instant.parse("2025-11-02T06:30:00Z"),
            Instant.parse("2030-01-15T12:00:00Z"), Instant.parse("2030-07-15T12:00:00Z"));
    private static final String SQL = "SELECT @@session.time_zone"
            + ", DATE_FORMAT(FROM_UNIXTIME(?), '%Y-%m-%d %H:%i:%s')".repeat(SAMPLES.size());

    private TemporalSessionVerifier() { }

    public static void verifyClinical(Connection connection, ClinicZone clinic) throws SQLException {
        verify(connection, clinic.zone().getId(), clinic.zone());
    }

    /** Deliberate UTC comparison and conversion sessions must be explicitly pinned. */
    public static void verifyUtc(Connection connection) throws SQLException {
        verify(connection, "+00:00", ZoneOffset.UTC);
    }

    private static void verify(Connection connection, String sessionName, ZoneId zone) throws SQLException {
        try (var statement = connection.prepareStatement(SQL)) {
            for (int i = 0; i < SAMPLES.size(); i++) {
                statement.setLong(i + 1, SAMPLES.get(i).getEpochSecond());
            }
            try (var row = statement.executeQuery()) {
                if (!row.next() || !sessionName.equals(row.getString(1))) {
                    throw new SQLException("Unexpected temporal session zone");
                }
                for (int i = 0; i < SAMPLES.size(); i++) {
                    String expected = CLOCK.format(SAMPLES.get(i).atZone(zone));
                    if (!expected.equals(row.getString(i + 2))) {
                        throw new SQLException("Database and JVM time zone rules disagree");
                    }
                }
                if (row.next() || statement.getWarnings() != null) {
                    throw new SQLException("Inconclusive temporal session check");
                }
            }
        }
    }
}
