/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.temporal.ClinicZone;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.zone.ZoneRules;
import java.time.zone.ZoneRulesProvider;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Read-only preflight on the actual borrowed connection. Never changes a
 * session, closes a caller's connection or substitutes the current offset.
 * These probes can detect divergent rules, not prove full tzdb equivalence.
 */
public final class TemporalSessionValidator {
    private static final DateTimeFormatter CLOCK =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT);
    // Keep the probes within the portable MariaDB 11.4 epoch range. Include
    // both sides of a spring gap and a fall overlap, plus winter and summer.
    private static final List<Instant> SAMPLES = List.of(
            Instant.parse("2006-03-20T12:00:00Z"),
            Instant.parse("2025-03-09T06:59:59Z"), Instant.parse("2025-03-09T07:00:00Z"),
            Instant.parse("2025-11-02T05:30:00Z"), Instant.parse("2025-11-02T06:30:00Z"),
            Instant.parse("2030-01-15T12:00:00Z"), Instant.parse("2030-07-15T12:00:00Z"));
    private static final String SQL = """
            SELECT @@session.time_zone,
                   DATE_FORMAT(FROM_UNIXTIME(?), '%Y-%m-%d %H:%i:%s'),
                   DATE_FORMAT(FROM_UNIXTIME(?), '%Y-%m-%d %H:%i:%s'),
                   DATE_FORMAT(FROM_UNIXTIME(?), '%Y-%m-%d %H:%i:%s'),
                   DATE_FORMAT(FROM_UNIXTIME(?), '%Y-%m-%d %H:%i:%s'),
                   DATE_FORMAT(FROM_UNIXTIME(?), '%Y-%m-%d %H:%i:%s'),
                   DATE_FORMAT(FROM_UNIXTIME(?), '%Y-%m-%d %H:%i:%s'),
                   DATE_FORMAT(FROM_UNIXTIME(?), '%Y-%m-%d %H:%i:%s')
            """;

    private TemporalSessionValidator() { }

    /**
     * Opt-in preflight for a restricted pilot connection, including every reborrow.
     * Compare the independently approved site and revision with the connected database.
     * Call inside the borrower's try-with-resources block, before doing pilot work.
     * The pilot configuration table is currently provisioned only by isolated tests.
     *
     * @param connection caller-owned clinical connection, left open
     * @param clinic approved clinic zone, independent of the restore host
     * @param revision expected positive site configuration revision
     * @param originalLauncherZone configured CARLOS_TZ before launcher fallback
     * @param settings effective CDS import and export settings
     * @throws IllegalArgumentException if the supplied revision is invalid
     * @throws IllegalStateException if the original or effective settings disagree
     * @throws SQLException if site metadata or session clocks cannot be verified
     */
    public static void verifySite(Connection connection, ClinicZone clinic, long revision,
                                  String originalLauncherZone, Properties settings) throws SQLException {
        if (revision <= 0) throw new IllegalArgumentException("A positive site revision is required");
        clinic.verifySettings(originalLauncherZone, ZoneId.systemDefault(),
                settings.getProperty("cds.import.clinicalZone"), settings.getProperty("cds.export.clinicalZone"));
        verifyClinical(connection, clinic);
        String id = clinic.zone().getId();
        String rules = ZoneRulesProvider.getVersions(id).lastKey();
        try (var query = connection.prepareStatement(
                "SELECT zone_id, revision, tzdb_version FROM temporal_configuration LIMIT 2")) {
            query.setQueryTimeout(5);
            try (var row = query.executeQuery()) {
                if (!row.next() || !id.equals(row.getString(1)) || !Long.toString(revision).equals(row.getString(2))
                        || !rules.equals(row.getString(3))) {
                    throw new SQLException("Temporal site configuration is missing or mismatched");
                }
                if (row.getWarnings() != null || row.next() || query.getWarnings() != null) {
                    throw new SQLException("Inconclusive temporal site configuration");
                }
            }
        }
    }

    /**
     * Check a borrowed clinical session against independently reviewed pilot clocks.
     * This operation leaves the connection open and does not change session settings.
     * @param connection caller-owned MariaDB connection
     * @param clinic verified site zone for the current database
     * @throws SQLException for missing evidence, a mismatch, a warning or a failed query
     */
    public static void verifyClinical(Connection connection, ClinicZone clinic) throws SQLException {
        ZoneId zone = clinic.zone();
        verifyRules(zone.getId(), zone.getRules());
        verify(connection, zone.getId(), zone);
    }

    // Literal UTC offsets in sample order, reviewed against IANA tzdb 2026f.
    // Vancouver stays at -07 after March 2026. Never derive these from the JVM or database.
    static void verifyRules(String id, ZoneRules rules) throws SQLException {
        List<Integer> offsets = switch (id) {
            case "America/Toronto" -> List.of(-5, -5, -4, -4, -5, -5, -4);
            case "America/Vancouver" -> List.of(-8, -8, -8, -7, -7, -7, -7);
            case "America/Dawson_Creek" -> java.util.Collections.nCopies(SAMPLES.size(), -7);
            case "America/Regina" -> java.util.Collections.nCopies(SAMPLES.size(), -6);
            default -> throw new SQLException("No reviewed time zone evidence for this clinic");
        };
        for (int i = 0; i < SAMPLES.size(); i++) {
            if (!ZoneOffset.ofHours(offsets.get(i)).equals(rules.getOffset(SAMPLES.get(i)))) {
                throw new SQLException("JVM disagrees with reviewed time zone rules");
            }
        }
    }

    /**
     * Require a dedicated +00:00 comparison or conversion session without changing it.
     * @param connection caller-owned MariaDB connection, left open
     * @throws SQLException for a wrong zone, clock mismatch, warning or failed query
     */
    public static void verifyUtc(Connection connection) throws SQLException {
        verify(connection, "+00:00", ZoneOffset.UTC);
    }

    private static void verify(Connection connection, String sessionName, ZoneId zone) throws SQLException {
        try (var statement = connection.prepareStatement(SQL)) {
            statement.setQueryTimeout(5);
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
                if (row.getWarnings() != null || row.next() || statement.getWarnings() != null) {
                    throw new SQLException("Inconclusive temporal session check");
                }
            }
        }
    }
}
