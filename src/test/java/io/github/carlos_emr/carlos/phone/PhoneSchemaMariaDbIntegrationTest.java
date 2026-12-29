/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.base.MariaDbTestUrl;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * The phone schema migration {@code V1.0.59.71} on a physical MariaDB server.
 *
 * <p>The adopted-schema cases (narrow, wide, text, MyISAM and missing tables) run against a
 * scratch schema this class creates and drops; the migration is replayed there the way Flyway
 * runs it, honouring its {@code DELIMITER} blocks, under a strict {@code sql_mode} so a value
 * that did not fit would be refused rather than cut. The archive table and the second
 * application are checked on the context's own schema, which Flyway built for the selected
 * province ({@code CARLOS_TEST_MARIADB_PROVINCE}).
 */
@Tag("integration")
@Tag("flyway-schema")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
class PhoneSchemaMariaDbIntegrationTest extends CarlosTestBase {

    private static final String MIGRATION = "db/migration/common/V1.0.59.71__phone_number_columns_and_archive.sql";
    private static final String ADOPTED = "db/migration/common/V1.0.59.71.1__complete_adopted_phone_columns.sql";
    private static final String STRICT = "STRICT_ALL_TABLES,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION";

    /** Every table the migration converts or widens. */
    private static final List<String> TOUCHED = List.of("demographic", "demographicExt", "provider", "property",
            "clinic", "site", "Contact", "professionalSpecialists", "pharmacyInfo", "billingreferral",
            "billing_on_3rdPartyAddress", "Institution", "Facility", "program", "demographicArchive",
            "providerArchive", "formBCINR", "formBPMH", "formConsult", "formCounseling", "formIntakeInfo",
            "formLabReq", "formLabReq07", "formLabReq10", "formMentalHealth", "phone_number_original");

    /** A fixture of contact and form tables as an adopted OSCAR schema may hold them. */
    private static final List<String> FIXTURE = List.of(
            "CREATE TABLE demographic (demographic_no INT NOT NULL AUTO_INCREMENT PRIMARY KEY,"
                    + " phone VARCHAR(20) NULL DEFAULT NULL COMMENT 'home',"
                    + " phone2 VARCHAR(20) CHARACTER SET latin1 COLLATE latin1_swedish_ci NOT NULL DEFAULT '')"
                    + " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci",
            "CREATE TABLE billing_on_3rdPartyAddress (id INT NOT NULL PRIMARY KEY,"
                    + " telephone VARCHAR(15) NOT NULL, fax VARCHAR(15) NOT NULL DEFAULT '',"
                    + " KEY third_party_telephone (telephone))"
                    + " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci",
            "CREATE TABLE provider (provider_no VARCHAR(6) NOT NULL PRIMARY KEY, phone VARCHAR(50) NULL)"
                    + " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci",
            "CREATE TABLE site (site_id INT NOT NULL PRIMARY KEY, phone VARCHAR(50) NULL, fax VARCHAR(50) NULL)"
                    + " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci",
            "CREATE TABLE Contact (id INT NOT NULL PRIMARY KEY, workPhone VARCHAR(30) NULL, fax TEXT NULL,"
                    + " workPhoneExtension VARCHAR(10) NULL)"
                    + " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci",
            "CREATE TABLE Institution (id INT NOT NULL PRIMARY KEY, phone VARCHAR(25) NULL, fax VARCHAR(25) NULL)"
                    + " ENGINE=MyISAM DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci",
            // formLabReq07 is left out, as a province without that form has none.
            "CREATE TABLE formLabReq10 (ID INT NOT NULL PRIMARY KEY, phoneNumber VARCHAR(20) NULL)"
                    + " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci",
            "INSERT INTO demographic (demographic_no, phone, phone2) VALUES (1, '519-555-0101', '519-555-0102')",
            "INSERT INTO billing_on_3rdPartyAddress (id, telephone, fax) VALUES (1, '519-555-0103', '')",
            "INSERT INTO Institution (id, phone, fax) VALUES (1, '519-555-0104', '519-555-0105')");

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;

    @Test
    void shouldWidenNarrowColumns_keepingNullabilityAndDefault() throws Exception {
        withFixture(connection -> {
            Map<String, String> phone = column(connection, "demographic", "phone");
            Map<String, String> phone2 = column(connection, "demographic", "phone2");
            Map<String, String> telephone = column(connection, "billing_on_3rdPartyAddress", "telephone");
            List<String> indexBefore = indexColumns(connection, "billing_on_3rdPartyAddress", "third_party_telephone");

            applyMigration(connection);

            assertThat(column(connection, "demographic", "phone")).isEqualTo(widened(phone, "varchar(32)"));
            assertThat(column(connection, "demographic", "phone2")).isEqualTo(widened(phone2, "varchar(32)"));
            assertThat(column(connection, "billing_on_3rdPartyAddress", "telephone"))
                    .isEqualTo(widened(telephone, "varchar(32)"));
            assertThat(indexColumns(connection, "billing_on_3rdPartyAddress", "third_party_telephone"))
                    .isEqualTo(indexBefore).containsExactly("telephone");
            assertThat(scalar(connection, "SELECT COUNT(*) FROM demographic WHERE phone = '519-555-0101'"
                    + " AND phone2 = '519-555-0102'")).isEqualTo("1");
        });
    }

    @Test
    void shouldLeaveColumn_whenAlready32OrWider() throws Exception {
        withFixture(connection -> {
            Map<String, String> sitePhone = column(connection, "site", "phone");
            Map<String, String> providerPhone = column(connection, "provider", "phone");
            Map<String, String> contactFax = column(connection, "Contact", "fax");
            String site = showCreate(connection, "site");

            applyMigration(connection);

            assertThat(column(connection, "site", "phone")).isEqualTo(sitePhone).containsEntry("COLUMN_TYPE", "varchar(50)");
            assertThat(column(connection, "provider", "phone")).isEqualTo(providerPhone);
            assertThat(column(connection, "Contact", "fax")).isEqualTo(contactFax).containsEntry("COLUMN_TYPE", "text");
            assertThat(showCreate(connection, "site")).isEqualTo(site);
        });
    }

    @Test
    void shouldNotRebuildInnoDbTable_whenWidening() throws Exception {
        withFixture(connection -> {
            String demographic = tableId(connection, "demographic");
            String thirdParty = tableId(connection, "billing_on_3rdPartyAddress");

            applyMigration(connection);

            assertThat(column(connection, "demographic", "phone")).containsEntry("COLUMN_TYPE", "varchar(32)");
            assertThat(tableId(connection, "demographic")).isEqualTo(demographic);
            assertThat(tableId(connection, "billing_on_3rdPartyAddress")).isEqualTo(thirdParty);
        });
    }

    @Test
    void shouldConvertMyIsamContactTable_toInnoDb() throws Exception {
        withFixture(connection -> {
            assertThat(scalar(connection, "SELECT ENGINE FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'Institution'")).isEqualTo("MyISAM");

            applyMigration(connection);

            assertThat(scalar(connection, "SELECT ENGINE FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'Institution'")).isEqualTo("InnoDB");
            assertThat(column(connection, "Institution", "phone")).containsEntry("COLUMN_TYPE", "varchar(32)");
            assertThat(column(connection, "Institution", "fax")).containsEntry("COLUMN_TYPE", "varchar(32)");
            assertThat(scalar(connection, "SELECT COUNT(*) FROM Institution WHERE phone = '519-555-0104'"
                    + " AND fax = '519-555-0105'")).isEqualTo("1");
        });
    }

    @Test
    void shouldSkipFormTable_whenProvinceDoesNotHaveIt() throws Exception {
        withFixture(connection -> {
            assertThat(scalar(connection, "SELECT COUNT(*) FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'formLabReq07'")).isEqualTo("0");

            applyMigration(connection);

            assertThat(column(connection, "formLabReq10", "phoneNumber")).containsEntry("COLUMN_TYPE", "varchar(40)");
            assertThat(scalar(connection, "SELECT COUNT(*) FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'phone_number_original'")).isEqualTo("1");
        });
    }

    @Test
    void shouldConvertOnlyLegacyEngines_whenAdoptedTablesAreMissingOrAlreadyInnoDb() throws Exception {
        withFixture(connection -> {
            applyMigration(connection);
            try (Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE Institution ENGINE=MyISAM");
            }
            applyMigration(connection, ADOPTED);
            assertThat(scalar(connection, "SELECT ENGINE FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'Institution'")).isEqualTo("InnoDB");
            assertThat(scalar(connection, "SELECT COUNT(*) FROM Institution WHERE phone = '519-555-0104'")).isEqualTo("1");
            Map<String, String> first = showCreateAll(connection);
            applyMigration(connection, ADOPTED);
            assertThat(showCreateAll(connection)).isEqualTo(first);
        });
    }

    @Test
    void shouldConvertLowercaseMyIsamContactTable_andSkipViewsWhenApplyingMigration() throws Exception {
        withFixture(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("DROP TABLE Contact");
                statement.execute("CREATE TABLE contact (id INT NOT NULL PRIMARY KEY,"
                        + " residencePhone VARCHAR(20) NULL, cellPhone VARCHAR(20) NULL,"
                        + " workPhone VARCHAR(20) NULL, fax VARCHAR(20) NULL, workPhoneExtension VARCHAR(5) NULL)"
                        + " ENGINE=MyISAM DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci");
                statement.execute("INSERT INTO contact (id, residencePhone, cellPhone, workPhone, fax, workPhoneExtension)"
                        + " VALUES (1, '519-555-0101', '519-555-0102', '519-555-0106', '519-555-0107', '123')");
                statement.execute("CREATE VIEW Facility AS SELECT 1 AS id, '519-555-0108' AS contactPhone");
            }

            applyMigration(connection);

            assertThat(scalar(connection, "SELECT ENGINE FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'contact'"
                    + " AND TABLE_TYPE = 'BASE TABLE'")).isEqualTo("InnoDB");
            assertThat(column(connection, "contact", "workPhone")).containsEntry("COLUMN_TYPE", "varchar(32)");
            assertThat(column(connection, "contact", "fax")).containsEntry("COLUMN_TYPE", "varchar(32)");
            assertThat(scalar(connection, "SELECT TABLE_TYPE FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'facility'")).isEqualTo("VIEW");

            applyMigration(connection, ADOPTED);

            assertThat(column(connection, "contact", "residencePhone")).containsEntry("COLUMN_TYPE", "varchar(32)");
            assertThat(column(connection, "contact", "cellPhone")).containsEntry("COLUMN_TYPE", "varchar(32)");
            assertThat(column(connection, "contact", "workPhoneExtension")).containsEntry("COLUMN_TYPE", "varchar(10)");
            assertThat(scalar(connection, "SELECT COUNT(*) FROM contact WHERE workPhone = '519-555-0106'"
                    + " AND fax = '519-555-0107' AND workPhoneExtension = '123'")).isEqualTo("1");
            assertThat(scalar(connection, "SELECT TABLE_TYPE FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'facility'")).isEqualTo("VIEW");
        });
    }

    @Test
    void shouldWidenAdoptedProgramFax_whenApplyingAdoptedColumnsMigration() throws Exception {
        withFixture(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE program (id INT NOT NULL PRIMARY KEY,"
                        + " phone VARCHAR(20) NULL, fax VARCHAR(20) NULL)"
                        + " ENGINE=MyISAM DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci");
                statement.execute("INSERT INTO program (id, phone, fax) VALUES (1, '519-555-0108', '519-555-0109')");
            }

            applyMigration(connection);
            applyMigration(connection, ADOPTED);

            assertThat(scalar(connection, "SELECT ENGINE FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'program'"
                    + " AND TABLE_TYPE = 'BASE TABLE'")).isEqualTo("InnoDB");
            assertThat(column(connection, "program", "phone")).containsEntry("COLUMN_TYPE", "varchar(32)");
            assertThat(column(connection, "program", "fax")).containsEntry("COLUMN_TYPE", "varchar(32)");
            assertThat(scalar(connection, "SELECT COUNT(*) FROM program WHERE phone = '519-555-0108'"
                    + " AND fax = '519-555-0109'")).isEqualTo("1");
        });
    }

    @Test
    void shouldChangeNothing_whenAppliedTwice() throws Exception {
        // The context's schema: Flyway has applied the migration once to the province's tables.
        String database = (String) em.createNativeQuery("SELECT DATABASE()").getSingleResult();
        try (Connection connection = connect(database)) {
            Map<String, String> first = showCreateAll(connection);
            assertThat(first).containsKeys("demographic", "provider", "Contact", "phone_number_original");

            applyMigration(connection);

            assertThat(showCreateAll(connection)).isEqualTo(first);
            assertThat(scalar(connection, "SELECT COUNT(*) FROM information_schema.ROUTINES"
                    + " WHERE ROUTINE_SCHEMA = DATABASE() AND ROUTINE_NAME = 'carlos_widen_phone_71'")).isEqualTo("0");
        }
        // The adopted fixture: a first and a second replay.
        withFixture(connection -> {
            applyMigration(connection);
            Map<String, String> first = showCreateAll(connection);

            applyMigration(connection);

            assertThat(showCreateAll(connection)).isEqualTo(first);
        });
    }

    @Test
    void shouldCreateArchiveTable_withContractColumns() throws Exception {
        String database = (String) em.createNativeQuery("SELECT DATABASE()").getSingleResult();
        try (Connection connection = connect(database)) {
            assertThat(rows(connection, "SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE FROM information_schema.COLUMNS"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'phone_number_original'"
                    + " ORDER BY ORDINAL_POSITION")).containsExactly(
                    "id | bigint(20) | NO",
                    "run_id | bigint(20) | YES",
                    "route | varchar(20) | NO",
                    "kind | varchar(16) | NO",
                    "table_name | varchar(64) | NO",
                    "field_name | varchar(64) | NO",
                    "row_key | varchar(191) | NO",
                    "value_before | mediumtext | YES",
                    "value_after | mediumtext | YES",
                    "fix | char(1) | YES",
                    "detail | longtext | YES",
                    "created_at | datetime | NO");
            assertThat(scalar(connection, "SELECT EXTRA FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()"
                    + " AND TABLE_NAME = 'phone_number_original' AND COLUMN_NAME = 'id'")).isEqualTo("auto_increment");
            assertThat(rows(connection, "SELECT ENGINE, TABLE_COLLATION FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'phone_number_original'"))
                    .containsExactly("InnoDB | utf8mb4_general_ci");
            assertThat(rows(connection, "SELECT INDEX_NAME, GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX)"
                    + " FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE()"
                    + " AND TABLE_NAME = 'phone_number_original' GROUP BY INDEX_NAME"))
                    .containsExactlyInAnyOrder(
                            "PRIMARY | id",
                            "phone_number_original_field | table_name,field_name,row_key,id",
                            "phone_number_original_kind | kind,id",
                            "phone_number_original_run | run_id,table_name,field_name,row_key");
        }
    }

    @Test
    void shouldCollateLegacyPreferenceSpelling_onThePublishedUniqueIndex() throws Exception {
        String database = (String) em.createNativeQuery("SELECT DATABASE()").getSingleResult();
        try (Connection connection = connect(database); Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            try {
                statement.executeUpdate("INSERT INTO demographicExt (demographic_no, key_val, value)"
                        + " VALUES (1934837923, 'PHONE_PREFERENCE', 'legacy data')");
                assertThat(rows(connection, "SELECT key_val, value FROM demographicExt"
                        + " WHERE demographic_no=1934837923 AND key_val='phone_preference'"))
                        .containsExactly("PHONE_PREFERENCE | legacy data");
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> statement.executeUpdate(
                        "INSERT INTO demographicExt (demographic_no, key_val, value)"
                                + " VALUES (1934837923, 'phone_preference', 'work')"))
                        .isInstanceOf(java.sql.SQLIntegrityConstraintViolationException.class)
                        .hasMessageContaining("uk_demo_ext_single_value");
            } finally {
                connection.rollback();
            }
        }
    }

    // ---- scratch schema and replay ----

    @FunctionalInterface
    private interface SchemaCheck {
        void run(Connection connection) throws Exception;
    }

    /** Creates a scratch schema holding {@link #FIXTURE}, runs {@code check} in it and drops it. */
    private static void withFixture(SchemaCheck check) throws Exception {
        String database = "carlos_test_phone71_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection server = DriverManager.getConnection(serverUrl(), credentials());
             Statement statement = server.createStatement()) {
            statement.executeUpdate("CREATE DATABASE " + database + " CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
        }
        try {
            try (Connection connection = connect(database)) {
                try (Statement statement = connection.createStatement()) {
                    for (String sql : FIXTURE) {
                        statement.execute(sql);
                    }
                }
                check.run(connection);
            }
        } finally {
            try (Connection server = DriverManager.getConnection(serverUrl(), credentials());
                 Statement statement = server.createStatement()) {
                statement.executeUpdate("DROP DATABASE IF EXISTS " + database);
            }
        }
    }

    private static Connection connect(String database) throws SQLException {
        Connection connection = DriverManager.getConnection(serverUrl() + database
                + "?connectionCollation=utf8mb4_general_ci", credentials());
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET SESSION sql_mode = '" + STRICT + "'");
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

    /** Runs the migration's statements as Flyway does, honouring its DELIMITER blocks. */
    private static void applyMigration(Connection connection) throws SQLException, IOException {
        applyMigration(connection, MIGRATION);
    }

    private static void applyMigration(Connection connection, String resource) throws SQLException, IOException {
        String sql;
        try (InputStream in = PhoneSchemaMariaDbIntegrationTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("migration %s on the classpath", resource).isNotNull();
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        String delimiter = ";";
        StringBuilder statement = new StringBuilder();
        for (String line : sql.split("\n", -1)) {
            String trimmed = line.strip();
            if (trimmed.startsWith("DELIMITER ")) {
                delimiter = trimmed.substring("DELIMITER ".length()).strip();
                continue;
            }
            statement.append(line).append('\n');
            String text = statement.toString().strip();
            if (text.endsWith(delimiter)) {
                String executable = text.substring(0, text.length() - delimiter.length()).strip();
                statement.setLength(0);
                if (executable.isEmpty() || executable.lines().allMatch(part -> part.strip().startsWith("--"))) {
                    continue;
                }
                try (Statement query = connection.createStatement()) {
                    query.execute(executable);
                    if (executable.startsWith("CALL carlos_contact_engine_711(")) {
                        assertThat((Throwable) query.getWarnings()).as("engine lookup should be quiet").isNull();
                    }
                }
            }
        }
        assertThat(statement.toString().strip()).as("trailing statement without a delimiter").isEmpty();
    }

    // ---- reading the schema ----

    private static Map<String, String> column(Connection connection, String table, String column) throws SQLException {
        Map<String, String> definition = new LinkedHashMap<>();
        try (PreparedStatement query = connection.prepareStatement("SELECT COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT,"
                + " CHARACTER_SET_NAME, COLLATION_NAME, COLUMN_COMMENT, EXTRA FROM information_schema.COLUMNS"
                + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?")) {
            query.setString(1, table);
            query.setString(2, column);
            try (ResultSet row = query.executeQuery()) {
                assertThat(row.next()).as("column %s.%s", table, column).isTrue();
                for (int i = 1; i <= row.getMetaData().getColumnCount(); i++) {
                    definition.put(row.getMetaData().getColumnLabel(i), row.getString(i));
                }
            }
        }
        return definition;
    }

    private static Map<String, String> widened(Map<String, String> before, String type) {
        Map<String, String> expected = new LinkedHashMap<>(before);
        expected.put("COLUMN_TYPE", type);
        return expected;
    }

    private static List<String> indexColumns(Connection connection, String table, String index) throws SQLException {
        List<String> columns = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement("SELECT COLUMN_NAME FROM information_schema.STATISTICS"
                + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ? ORDER BY SEQ_IN_INDEX")) {
            query.setString(1, table);
            query.setString(2, index);
            try (ResultSet row = query.executeQuery()) {
                while (row.next()) {
                    columns.add(row.getString(1));
                }
            }
        }
        return columns;
    }

    private static String tableId(Connection connection, String table) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT TABLE_ID FROM information_schema.INNODB_SYS_TABLES WHERE NAME = CONCAT(DATABASE(), '/', ?)")) {
            query.setString(1, table);
            try (ResultSet row = query.executeQuery()) {
                assertThat(row.next()).as("InnoDB table %s", table).isTrue();
                return row.getString(1);
            }
        }
    }

    private static String showCreate(Connection connection, String table) throws SQLException {
        try (Statement query = connection.createStatement();
             ResultSet row = query.executeQuery("SHOW CREATE TABLE `" + table + "`")) {
            assertThat(row.next()).isTrue();
            return row.getString(2);
        }
    }

    /** {@code SHOW CREATE TABLE} of every touched table present in the schema. */
    private static Map<String, String> showCreateAll(Connection connection) throws SQLException {
        Map<String, String> definitions = new LinkedHashMap<>();
        for (String table : TOUCHED) {
            if ("1".equals(scalarOf(connection, "SELECT COUNT(*) FROM information_schema.TABLES"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?", table))) {
                definitions.put(table, showCreate(connection, table));
            }
        }
        return definitions;
    }

    private static String scalar(Connection connection, String sql) throws SQLException {
        try (Statement query = connection.createStatement(); ResultSet row = query.executeQuery(sql)) {
            assertThat(row.next()).isTrue();
            return row.getString(1);
        }
    }

    private static String scalarOf(Connection connection, String sql, String parameter) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(sql)) {
            query.setString(1, parameter);
            try (ResultSet row = query.executeQuery()) {
                assertThat(row.next()).isTrue();
                return row.getString(1);
            }
        }
    }

    private static List<String> rows(Connection connection, String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Statement query = connection.createStatement(); ResultSet row = query.executeQuery(sql)) {
            int width = row.getMetaData().getColumnCount();
            while (row.next()) {
                List<String> cells = new ArrayList<>();
                for (int i = 1; i <= width; i++) {
                    cells.add(row.getString(i));
                }
                rows.add(String.join(" | ", cells));
            }
        }
        return rows;
    }
}
