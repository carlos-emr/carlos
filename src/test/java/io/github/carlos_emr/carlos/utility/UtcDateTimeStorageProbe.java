/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.utility;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.carlos_emr.carlos.commn.service.FieldNoteDateRange;
import io.github.carlos_emr.carlos.temporal.ClinicZone;
import io.github.carlos_emr.carlos.temporal.UtcDateTime;
import io.github.carlos_emr.carlos.util.persistence.OscarMySQL5Dialect;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Table;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import org.hibernate.SessionFactory;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.cfg.Configuration;
import org.hibernate.type.SqlTypes;

/** Runs inside JdbcConnectorMariaDbIntegrationTest's disposable schema, never the application schema. */
final class UtcDateTimeStorageProbe {
    private UtcDateTimeStorageProbe() { }

    // These are also the independent expected SQL strings. In particular, using
    // a Timestamp/Calendar conversion can shift the proleptic Gregorian dates.
    private static final List<String> UTC = Arrays.asList(
            "1000-01-01T00:00:00.000000Z", "1582-10-04T23:59:59.000001Z",
            "1582-10-10T12:00:00.000000Z", "1582-10-15T00:00:00.000000Z",
            "1969-12-31T23:59:59.999999Z", "2000-02-29T18:00:00.100000Z",
            "2025-03-09T02:30:00.123456Z", "2025-07-01T03:59:59.999999Z",
            "2025-07-01T04:00:00.000000Z", "2025-11-02T05:30:00.123456Z",
            "2025-11-02T06:30:00.123456Z", "2038-01-19T03:14:08.000000Z",
            "2106-02-07T06:28:16.000000Z", "9999-12-31T23:59:59.999999Z", null,
            // IDs 15-18 bracket the 23-hour Toronto day, 19-22 the 25-hour day.
            "2025-03-09T04:59:59.999999Z", "2025-03-09T05:00:00.000000Z",
            "2025-03-10T03:59:59.999999Z", "2025-03-10T04:00:00.000000Z",
            "2025-11-02T03:59:59.999999Z", "2025-11-02T04:00:00.000000Z",
            "2025-11-03T04:59:59.999999Z", "2025-11-03T05:00:00.000000Z");

    public static class Converter implements AttributeConverter<Instant, LocalDateTime> {
        @Override public LocalDateTime convertToDatabaseColumn(Instant value) {
            return value == null ? null : UtcDateTime.encode(value);
        }

        @Override public Instant convertToEntityAttribute(LocalDateTime value) {
            return value == null ? null : UtcDateTime.decode(value);
        }
    }

    @Entity(name = "UtcStorageRow")
    @Table(name = "utc_storage")
    public static class Row {
        @Id int id;

        @Column(name = "occurred_utc")
        @Convert(converter = Converter.class)
        @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
        Instant occurred;

        protected Row() { }

        Row(int id, Instant occurred) {
            this.id = id;
            this.occurred = occurred;
        }
    }

    static void verify(String databaseUrl, Properties credentials, boolean legacy) throws SQLException {
        // Bulk execution may use the binary protocol even with useServerPrepStmts=false.
        // Disable it for the protocol comparison and check actual session counters below.
        String url = (legacy ? databaseUrl.replace("jdbc:mariadb:", "jdbc:mysql:") : databaseUrl)
                + "?connectionTimeZone=America/Toronto&zeroDateTimeBehavior=round&useBulkStmts=false&useServerPrepStmts=";
        var config = new Configuration().addAnnotatedClass(Row.class)
                .setProperty("hibernate.dialect", OscarMySQL5Dialect.class.getName())
                .setProperty("hibernate.boot.allow_jdbc_metadata_access", "false");
        try (var factory = config.buildSessionFactory();
             var independent = DriverManager.getConnection(databaseUrl, credentials);
             var statement = independent.createStatement()) {
            statement.execute("SET SESSION time_zone='+00:00'");
            TemporalSessionValidator.verifyUtc(independent);
            var clinic = new ClinicZone(ZoneId.of("America/Toronto"));
            assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyClinical(independent, clinic));
            statement.execute("CREATE TABLE utc_storage (id INT PRIMARY KEY, occurred_utc DATETIME(6) NULL,"
                    + " INDEX occurred_order(occurred_utc, id)) ENGINE=InnoDB");
            for (boolean prepared : List.of(false, true)) {
                for (String mode : List.of("", "STRICT_ALL_TABLES,NO_ZERO_DATE,NO_ZERO_IN_DATE")) {
                    statement.executeUpdate("TRUNCATE TABLE utc_storage");
                    try (var writer = new MariaDbCompatibilityDriver().connect(url + prepared, credentials)) {
                        configure(writer, mode);
                        TemporalSessionValidator.verifyClinical(writer, clinic);
                        assertThrows(SQLException.class, () -> TemporalSessionValidator.verifyUtc(writer));
                        write(factory, writer, prepared);
                        verifyRejectedWrites(factory, writer);
                    }
                    verifyPhysicalRows(independent);
                    try (var reader = new MariaDbCompatibilityDriver().connect(url + prepared, credentials)) {
                        configure(reader, mode);
                        TemporalSessionValidator.verifyClinical(reader, clinic);
                        // Same stored rows, different calendar views. ID 7 is the last
                        // Toronto microsecond in June. IDs 9 and 10 both show 01:30.
                        verifyDay(reader, clinic.zone(), "2025-07-01", 8);
                        verifyDay(reader, ZoneId.of("America/Vancouver"), "2025-06-30", 7, 8);
                        verifyDay(reader, clinic.zone(), "2025-03-09", 16, 17);
                        verifyDay(reader, clinic.zone(), "2025-11-02", 20, 9, 10, 21);
                        try (var session = factory.withOptions().connection(reader).openSession()) {
                            for (int i = 0; i < UTC.size() * 2; i++) {
                                assertEquals(instant(i), session.find(Row.class, i).occurred, "ORM row " + i);
                            }
                        }
                    }
                }
            }
        }
    }

    private static void verifyDay(Connection connection, ZoneId zone, String day, int... expected) throws SQLException {
        var range = FieldNoteDateRange.parse(day, day, zone);
        try (var query = connection.prepareStatement("SELECT id FROM utc_storage "
                + "WHERE occurred_utc >= ? AND occurred_utc < ? ORDER BY occurred_utc, id")) {
            query.setObject(1, UtcDateTime.encode(range.start()));
            query.setObject(2, UtcDateTime.encode(range.endExclusive()));
            try (var rows = query.executeQuery()) {
                for (int id : expected) {
                    // The ORM and batch copies are tied on time. Break ties by stable key.
                    assertTrue(rows.next(), "Missing ORM row for " + day);
                    assertEquals(id, rows.getInt(1));
                    assertTrue(rows.next(), "Missing JDBC row for " + day);
                    assertEquals(id + UTC.size(), rows.getInt(1));
                }
                assertFalse(rows.next(), "Unexpected row for " + day);
                assertNull(query.getWarnings());
            }
        }
    }

    private static void configure(Connection connection, String mode) throws SQLException {
        try (var settings = connection.prepareStatement(
                "SET SESSION time_zone='America/Toronto', SESSION sql_mode=?")) {
            settings.setString(1, mode);
            settings.execute();
            assertNull(settings.getWarnings());
        }
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT @@session.time_zone, @@session.sql_mode")) {
            assertTrue(rows.next());
            assertEquals("America/Toronto", rows.getString(1));
            assertEquals(java.util.Set.of(mode.split(",")), java.util.Set.of(rows.getString(2).split(",")));
            assertFalse(rows.next());
        }
    }

    private static long executions(Connection connection) throws SQLException {
        try (var status = connection.createStatement();
             var rows = status.executeQuery("SHOW SESSION STATUS WHERE Variable_name='Com_stmt_execute'")) {
            assertTrue(rows.next());
            long count = rows.getLong(2);
            assertFalse(rows.wasNull());
            assertFalse(rows.next());
            return count;
        }
    }

    private static Instant instant(int id) {
        String value = UTC.get(id % UTC.size());
        return value == null ? null : Instant.parse(value);
    }

    private static void write(SessionFactory factory, Connection connection, boolean prepared) throws SQLException {
        try (var session = factory.withOptions().connection(connection).openSession()) {
            var tx = session.beginTransaction();
            try {
                long before = executions(connection);
                for (int i = 0; i < UTC.size(); i++) {
                    session.persist(new Row(i, instant(i)));
                }
                session.flush();
                assertNull(connection.getWarnings());
                long afterFlush = executions(connection);
                int expectedExecutions = prepared ? UTC.size() : 0;
                assertEquals(expectedExecutions, afterFlush - before, "ORM write protocol");
                try (var batch = connection.prepareStatement("INSERT INTO utc_storage VALUES (?, ?)")) {
                    var converter = new Converter();
                    for (int i = 0; i < UTC.size(); i++) {
                        batch.setInt(1, i + UTC.size());
                        batch.setObject(2, converter.convertToDatabaseColumn(instant(i)));
                        batch.addBatch();
                    }
                    int[] expected = new int[UTC.size()];
                    Arrays.fill(expected, 1);
                    assertArrayEquals(expected, batch.executeBatch());
                    assertNull(batch.getWarnings());
                }
                assertEquals(expectedExecutions, executions(connection) - afterFlush, "JDBC batch protocol");
                tx.commit();
            } catch (RuntimeException | SQLException | AssertionError ex) {
                if (tx.isActive()) tx.rollback();
                throw ex;
            }
        }
    }

    private static void verifyRejectedWrites(SessionFactory factory, Connection connection) {
        for (String rejected : List.of("0999-12-31T23:59:59Z", "+10000-01-01T00:00:00Z",
                "2025-01-01T00:00:00.1234567Z")) {
            try (var session = factory.withOptions().connection(connection).openSession()) {
                var tx = session.beginTransaction();
                try {
                    var failure = assertThrows(PersistenceException.class, () -> {
                        session.persist(new Row(-1, Instant.parse(rejected)));
                        session.flush();
                    });
                    // The converter must refuse precision or range loss before SQL coercion.
                    assertInstanceOf(IllegalArgumentException.class, failure.getCause());
                } finally {
                    tx.rollback();
                }
            }
        }
    }

    private static void verifyPhysicalRows(Connection connection) throws SQLException {
        // Never use a JDBC temporal getter as the sole oracle for JDBC writes.
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT @@session.time_zone, id, "
                     + "DATE_FORMAT(occurred_utc,'%Y-%m-%dT%H:%i:%s.%fZ') FROM utc_storage ORDER BY id")) {
            for (int i = 0; i < UTC.size() * 2; i++) {
                assertTrue(rows.next(), "Missing row " + i);
                assertEquals("+00:00", rows.getString(1));
                assertEquals(i, rows.getInt(2));
                assertEquals(UTC.get(i % UTC.size()), rows.getString(3), "Stored row " + i);
            }
            assertFalse(rows.next());
            assertNull(statement.getWarnings());
        }
    }
}
