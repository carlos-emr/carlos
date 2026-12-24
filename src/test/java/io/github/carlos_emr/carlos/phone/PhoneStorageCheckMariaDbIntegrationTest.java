/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.phone.PhoneStorageCheck.Count;
import io.github.carlos_emr.carlos.phone.PhoneStorageCheck.Result;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.base.MariaDbTestUrl;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * The shape check at start, {@link PhoneStorageCheck}, on a physical MariaDB server.
 *
 * <p>Each test runs in a scratch schema this class creates and drops: every contact table, and
 * the archive table, is copied with {@code CREATE TABLE ... LIKE} from the context's own schema,
 * which Flyway built for the selected province ({@code CARLOS_TEST_MARIADB_PROVINCE}), so the
 * columns carry their real types and collations. The copies start empty, so every count is the
 * fixture's own. Fixture numbers are fictitious (555-01XX).
 */
@Tag("integration")
@Tag("flyway-schema")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
class PhoneStorageCheckMariaDbIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;

    @Test
    void shouldCountByBytes_notByCollation() throws Exception {
        withScratch((connection, schema) -> {
            insertPhones(connection, "+16045551234 ", "+16045551234;EXT=22", "+16045551234;ext=22", "", null, "   ",
                    "\t", "+16045551234\n", "+16045551234\r");
            // PCRE2's $ also matches before a final LF; the check anchors at the absolute end.
            insertExt(connection, 1, "demo_cell", "+16045551234\n");
            insertExt(connection, 2, "demo_cell", "+16045551234\r");
            insertExt(connection, 3, "demo_cell", "+16045551234");
            insertExt(connection, 1, "hPhoneExt", "22\n");
            insertExt(connection, 2, "hPhoneExt", "22");
            insertExt(connection, 3, "hPhoneExt", "\t");

            Result result = PhoneStorageCheck.notStored(connection, null);

            assertThat(result.notStored()).containsExactlyInAnyOrder(
                    new Count("demographic", "phone", 4),
                    new Count("demographicExt", "demo_cell", 2),
                    new Count("demographicExt", "hPhoneExt", 1));
            assertThat(result.total()).isEqualTo(7);
        });
    }

    @Test
    void shouldCountKeysTagsAndListEntries_perField() throws Exception {
        withScratch((connection, schema) -> {
            execute(connection, "INSERT INTO demographicExt (demographic_no, key_val, value) VALUES"
                    + " (1, 'demo_cell', '604-555-0101'),"
                    + " (1, 'phone_preference', 'home'),"
                    + " (1, 'hPhoneExt', '22'),"
                    + " (2, 'demo_cell', '+16045550102')");
            execute(connection, "INSERT INTO property (name, value, provider_no) VALUES"
                    + " ('rxPhone', '604-555-0103', '999901'), ('faxnumber', '+16045550104', '999901')");
            execute(connection, "INSERT INTO provider (provider_no, last_name, first_name, comments) VALUES"
                    + " ('999901', 'FAKE-Test', 'FAKE-Test', '<xml_p_cell>+16045550105</xml_p_cell>"
                    + "<xml_p_fax>604-555-0106</xml_p_fax><xml_p_specialty_code></xml_p_specialty_code>')");
            execute(connection, "INSERT INTO clinic (clinic_name, clinic_delim_phone, clinic_delim_fax) VALUES"
                    + " ('FAKE-Clinic', '+16045550107|604-555-0108', '+16045550109|')");

            Result result = PhoneStorageCheck.notStored(connection, null);

            assertThat(result.notStored()).containsExactlyInAnyOrder(
                    new Count("demographicExt", "demo_cell", 1),
                    new Count("property", "rxPhone", 1),
                    new Count("provider", "xml_p_fax", 1),
                    new Count("clinic", "clinic_delim_phone", 1));
            assertThat(result.notStored()).extracting(Count::field).doesNotContain("phone_preference", "hPhoneExt");
            assertThat(result.total()).isEqualTo(4);
        });
    }

    @Test
    void shouldReportMissingColumn_asSkipped() throws Exception {
        withScratch((connection, schema) -> {
            execute(connection, "ALTER TABLE site DROP COLUMN fax");
            execute(connection, "INSERT INTO site (name, short_name, phone) VALUES ('FAKE-Site', 'FS', '604-555-0110')");
            insertPhones(connection, "604-555-0111");

            // Named explicitly, from a connection whose current schema is the context's.
            Result result;
            try (Connection other = connect(contextSchema())) {
                result = PhoneStorageCheck.notStored(other, schema);
            }

            assertThat(result.skipped()).contains(new Count("site", "fax", 0));
            assertThat(result.skipped()).extracting(Count::table).doesNotContain("demographic");
            assertThat(result.notStored()).containsExactlyInAnyOrder(
                    new Count("site", "phone", 1),
                    new Count("demographic", "phone", 1));
        });
    }

    @Test
    void shouldCheckEveryContactField_onTheFlywaySchema() throws Exception {
        try (Connection connection = connect(contextSchema())) {
            assertThat(PhoneStorageCheck.notStored(connection, null).skipped()).isEmpty();
        }
    }

    @Test
    void shouldFindRunRecord_onlyForARowOfKindRun() throws Exception {
        withScratch((connection, schema) -> {
            assertThat(PhoneStorageCheck.runOnRecord(connection)).isFalse();

            execute(connection, "INSERT INTO phone_number_original (route, kind, table_name, field_name, row_key,"
                    + " created_at) VALUES ('migration', 'converted', 'demographic', 'phone', '1', NOW())");
            assertThat(PhoneStorageCheck.runOnRecord(connection)).isFalse();

            // The kind is compared on bytes, as keys are.
            execute(connection, "INSERT INTO phone_number_original (route, kind, table_name, field_name, row_key,"
                    + " created_at) VALUES ('migration', 'RUN', '*', '*', '*', NOW())");
            assertThat(PhoneStorageCheck.runOnRecord(connection)).isFalse();

            execute(connection, "INSERT INTO phone_number_original (route, kind, table_name, field_name, row_key,"
                    + " created_at) VALUES ('migration', 'run', '*', '*', '*', NOW())");
            assertThat(PhoneStorageCheck.runOnRecord(connection)).isFalse();
            execute(connection, "UPDATE phone_number_original SET detail='{}' WHERE BINARY kind='run'");
            assertThat(PhoneStorageCheck.runOnRecord(connection)).isTrue();

            execute(connection, "DROP TABLE phone_number_original");
            assertThat(PhoneStorageCheck.runOnRecord(connection)).isFalse();
        });
    }

    // ---- scratch schema ----

    @FunctionalInterface
    private interface SchemaCheck {
        void run(Connection connection, String schema) throws Exception;
    }

    private String contextSchema() {
        return (String) em.createNativeQuery("SELECT DATABASE()").getSingleResult();
    }

    /** Copies every contact table and the archive table into a scratch schema, runs {@code check} there, drops it. */
    private void withScratch(SchemaCheck check) throws Exception {
        String source = contextSchema();
        String scratch = "carlos_test_phonecheck_" + UUID.randomUUID().toString().replace("-", "");
        Set<String> tables = new LinkedHashSet<>();
        PhoneFields.contact().forEach(field -> tables.add(field.table()));
        tables.add("phone_number_original");
        try (Connection server = DriverManager.getConnection(serverUrl(), credentials());
             Statement statement = server.createStatement()) {
            statement.executeUpdate("CREATE DATABASE `" + scratch + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
        }
        try {
            try (Connection connection = connect(scratch)) {
                for (String table : tables) {
                    if (tableExists(connection, source, table)) {
                        execute(connection, "CREATE TABLE `" + table + "` LIKE `" + source + "`.`" + table + "`");
                    }
                }
                check.run(connection, scratch);
            }
        } finally {
            try (Connection server = DriverManager.getConnection(serverUrl(), credentials());
                 Statement statement = server.createStatement()) {
                statement.executeUpdate("DROP DATABASE IF EXISTS `" + scratch + "`");
            }
        }
    }

    /** A connection whose session is not strict, so a fixture row may leave required columns to their implicit defaults. */
    private static Connection connect(String database) throws SQLException {
        Connection connection = DriverManager.getConnection(serverUrl() + database
                + "?connectionCollation=utf8mb4_general_ci", credentials());
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET SESSION sql_mode = 'NO_ENGINE_SUBSTITUTION'");
        }
        return connection;
    }

    private static String serverUrl() {
        return MariaDbTestUrl.toNativeUrl(MariaDbTestUrl.requireServerUrl(System.getenv("CARLOS_TEST_MARIADB_URL")));
    }

    private static Properties credentials() {
        Properties credentials = new Properties();
        credentials.setProperty("user", System.getenv().getOrDefault("CARLOS_TEST_MARIADB_USER", "root"));
        credentials.setProperty("password", System.getenv().getOrDefault("CARLOS_TEST_MARIADB_PASSWORD", ""));
        return credentials;
    }

    private static boolean tableExists(Connection connection, String schema, String table) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("SELECT COUNT(*) FROM information_schema.TABLES"
                + " WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?")) {
            query.setString(1, schema);
            query.setString(2, table);
            try (ResultSet row = query.executeQuery()) {
                return row.next() && row.getInt(1) == 1;
            }
        }
    }

    /** One demographic row per value of {@code demographic.phone}; {@code phone2} stays NULL. */
    private static void insertPhones(Connection connection, String... phones) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO demographic (last_name, first_name, phone) VALUES ('FAKE-Test', 'FAKE-Test', ?)")) {
            for (String phone : phones) {
                insert.setString(1, phone);
                insert.executeUpdate();
            }
        }
    }

    private static void insertExt(Connection connection, int demographicNo, String key, String value)
            throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO demographicExt (demographic_no, key_val, value) VALUES (?, ?, ?)")) {
            insert.setInt(1, demographicNo);
            insert.setString(2, key);
            insert.setString(3, value);
            insert.executeUpdate();
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
