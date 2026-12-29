/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.phone.PhoneConversionStateLoader;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneStorageState;
import io.github.carlos_emr.carlos.phone.PhoneStorageStateTestSupport;
import io.github.carlos_emr.carlos.phone.PhoneStorageCheck;
import io.github.carlos_emr.carlos.phone.conversion.PhoneNumberConversion.Mode;
import io.github.carlos_emr.carlos.phone.conversion.PhoneNumberConversion.Options;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.Map;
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
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Tag("integration")
@Tag("flyway-schema")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
class PhoneNumberConversionMariaDbIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;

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
        String scratch = "carlos_test_convert_" + UUID.randomUUID().toString().replace("-", "");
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

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private static String scalar(Connection db, String sql) throws SQLException {
        try (var query = db.prepareStatement(sql); var rows = query.executeQuery()) {
            assertThat(rows.next()).isTrue();
            return rows.getString(1);
        }
    }

    private static JsonNode convert(Connection db, Mode mode) throws Exception {
        return JSON.readTree(PhoneNumberConversion.run(db, new Options(mode, "operator-command", "604",
                null, List.of())).toJson());
    }

    @Test
    @ResourceLock(PhoneStorageStateTestSupport.LOCK)
    void shouldActivatePhoneStorage_afterAFlywayUpgradeAndRestart() throws Exception {
        withScratch((db, schema) -> {
            execute(db, "INSERT INTO demographic(demographic_no, phone) VALUES(11, '416-555-0100 x0022')");
            var login = credentials();
            var source = new DriverManagerDataSource(serverUrl() + schema, login);
            var previous = PhoneStorageState.status();
            long waiting = PhoneStorageState.waitingCount();
            String archiveSize = null;
            try {
                for (int pass = 0; pass < 2; pass++) {
                    // The copied tables already have the .71.1 layout. Require Flyway to discover
                    // the Java migration from the same common location used by the installer.
                    var result = Flyway.configure().dataSource(source).locations("classpath:db/migration/common")
                            .failOnMissingLocations(true).baselineOnMigrate(true).baselineVersion("1.0.59.71.1")
                            .target("1.0.59.72").load().migrate();
                    assertThat(result.migrationsExecuted).isEqualTo(1 - pass);
                    PhoneStorageStateTestSupport.reset();
                    new PhoneConversionStateLoader(source).load();
                    assertThat(PhoneStorageState.status()).isEqualTo(PhoneStorageState.Status.ACTIVE);
                    assertThat(scalar(db, "SELECT phone FROM demographic WHERE demographic_no=11"))
                            .isEqualTo("+14165550100;ext=0022");
                    assertThat(scalar(db, "SELECT count(*) FROM phone_number_original WHERE kind='run'"
                            + " AND route='migration' AND detail IS NOT NULL")).isEqualTo("1");
                    assertThat(scalar(db, "SELECT count(*) FROM phone_number_original WHERE table_name='demographic'"
                            + " AND field_name='phone' AND row_key='11' AND BINARY value_before='416-555-0100 x0022'"
                            + " AND BINARY value_after='+14165550100;ext=0022'")).isEqualTo("1");
                    String count = scalar(db, "SELECT count(*) FROM phone_number_original");
                    if (pass == 0) archiveSize = count;
                    else assertThat(count).isEqualTo(archiveSize);
                }
            } finally {
                PhoneStorageStateTestSupport.set(previous, waiting);
            }
        });
    }

    @Test
    void rollbackRepeatOriginalsAndPatientHistory() throws Exception {
        withScratch((db, schema) -> {
            execute(db, """
                    INSERT INTO demographic(demographic_no, phone, phone2) VALUES
                    (11, '604=555-0123', '555-0124'),(12, '604-555-0125*',NULL),
                    (13,'604-555-0126*','604-555-0127*'),(14,'+2505551234','+6045551234'),
                    (15,'604-555-0128 x22',''), (16,'+16045550129;EXT=22','+16045550129 ')
                    """);
            // A pre-constraint OSCAR history can contain several physical rows per key.
            execute(db, "ALTER TABLE demographicExt DROP INDEX uk_demo_ext_single_value");
            execute(db, """
                    INSERT INTO demographicExt(demographic_no, key_val, value, date_time) VALUES
                    (11,'demo_cell','604-555-0130*','2020-01-01'),(11,'demo_cell','unlisted','2020-01-01'),
                    (11,'phonecomment','evenings','2020-01-01'),(15,'hPhoneExt','x201','2020-01-01'),
                    (15,'wPhoneExt','after 5pm','2020-01-01')
                    """);
            db.setAutoCommit(false);
            var dry = convert(db, Mode.DRY_RUN);
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original")).isEqualTo("0");
            assertThat(convert(db, Mode.CHECK).path("notStored").asInt()).isPositive();
            var report = convert(db, Mode.CONVERT);
            assertThat(dry.toString()).doesNotContain("unlisted", "555-012", "evenings", "after 5pm");
            for (String key : List.of("changed","byKind","byField","byFix","addedRows","emptied","sevenDigit","notStored")) {
                assertThat(report.path(key)).as(key).isEqualTo(dry.path(key));
            }
            assertThat(report.at("/byKind/completed").asInt()).isOne();
            assertThat(report.at("/byKind/left").asInt()).isOne();
            assertThat(report.at("/addedRows/demographicExt.phone_preference").asInt()).isOne();
            assertThat(report.at("/addedRows/demographicExt.phoneComment").asInt()).isOne();
            assertThat(scalar(db, "SELECT value FROM demographicExt WHERE BINARY key_val='phonecomment'"))
                    .isEqualTo("evenings\nHome phone as received: 604=555-0123\nWork phone as received: 555-0124"
                            + "\nCell phone as received: unlisted");
            assertThat(scalar(db, "SELECT value FROM demographicExt WHERE demographic_no=15 AND key_val='phoneComment'"))
                    .isEqualTo("Work phone extension: after 5pm");
            assertThat(scalar(db, "SELECT value FROM demographicExt WHERE key_val='phone_preference' AND demographic_no=12"))
                    .isEqualTo("home");
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original WHERE detail LIKE '%extensionDiffers%'"))
                    .isEqualTo("1");
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original WHERE detail LIKE '%multipleMarked%'"))
                    .isEqualTo("2");
            assertThat(scalar(db, "SELECT count(*) FROM demographic WHERE phone2 IS NULL")).isEqualTo("1");
            assertThat(PhoneStorageCheck.notStored(db, null).total()).isZero();
            db.rollback();
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original")).isEqualTo("0");
            assertThat(scalar(db, "SELECT phone FROM demographic WHERE demographic_no=11")).isEqualTo("604=555-0123");
            convert(db, Mode.CONVERT);
            db.commit();
            String total = scalar(db, "SELECT count(*) FROM phone_number_original WHERE kind<>'run'");
            var again = convert(db, Mode.CONVERT);
            assertThat(again.path("changed").asInt()).isZero();
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original WHERE kind<>'run'")).isEqualTo(total);
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original WHERE kind='run'")).isEqualTo("2");
            db.rollback();
        });
    }

    @Test
    void keepCompoundColumnsIntactAndOnlyUseExactDirectoryKeys() throws Exception {
        withScratch((db, schema) -> {
            execute(db, """
                    INSERT INTO provider(provider_no,comments) VALUES('99',
                    '<r a="1"><xml_p_cell>604=555-0123</xml_p_cell>  <xml_p_fax>N/A</xml_p_fax></r>')
                    """);
            execute(db, """
                    INSERT INTO clinic(clinic_delim_phone,clinic_delim_fax) VALUES
                    ('604-555-0123|N/A|(604) 555-0124|','555-0123|')
                    """);
            execute(db, """
                    INSERT INTO Contact(residencePhone,cellPhone,note,updateDate)
                    VALUES('604-555-0123 (mom)','unlisted','unchanged','2012-01-02 03:04:05')
                    """);
            execute(db, "INSERT INTO property(name,value) VALUES('rxPhone','604-555-0123'),('rxphone','604-555-0124')");
            var referral = PublicSourceCorrections.load().entries().stream()
                    .filter(e -> "billingreferral".equals(e.table())).findFirst().orElseThrow();
            try (var insert = db.prepareStatement("INSERT INTO billingreferral(referral_no,phone) VALUES(?,?),(?,?)")) {
                insert.setString(1, referral.key());
                insert.setString(2, referral.stored());
                insert.setString(3, "12345");
                insert.setString(4, referral.stored());
                insert.executeUpdate();
            }
            db.setAutoCommit(false);
            var result = convert(db, Mode.CONVERT);
            assertThat(result.at("/byKind/corrected").asInt()).isOne();
            assertThat(scalar(db, "SELECT phone FROM billingreferral WHERE referral_no='05788'"))
                    .isEqualTo(referral.correction().corrected());
            assertThat(scalar(db, "SELECT comments FROM provider")).isEqualTo(
                    "<r a=\"1\"><xml_p_cell>+16045550123</xml_p_cell>  <xml_p_fax></xml_p_fax></r>");
            assertThat(scalar(db, "SELECT clinic_delim_phone FROM clinic")).isEqualTo("+16045550123||+16045550124|");
            assertThat(scalar(db, "SELECT clinic_delim_fax FROM clinic")).isEqualTo("|");
            assertThat(scalar(db, "SELECT value FROM property WHERE BINARY name='rxphone'")).isEqualTo("604-555-0124");
            assertThat(scalar(db, "SELECT note FROM Contact")).isEqualTo("unchanged\nResidence phone: mom\nCell phone: unlisted");
            assertThat(scalar(db, "SELECT updateDate FROM Contact")).startsWith("2012-01-02 03:04:05");
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original WHERE field_name='comments'")).isEqualTo("1");
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original WHERE kind='note-added'")).isEqualTo("1");
            assertThat(scalar(db, """
                    SELECT count(*) FROM (SELECT 1 FROM phone_number_original GROUP BY run_id,table_name,field_name,row_key
                    HAVING count(*)>1) duplicates
                    """)).isEqualTo("0");
            db.rollback();
        });
    }

    @Test
    void refuseNonTransactionalWritesAndNeverTruncateOnANonStrictConnection() throws Exception {
        withScratch((db, schema) -> {
            execute(db, "ALTER TABLE site MODIFY phone VARCHAR(10)");
            execute(db, "INSERT INTO site(phone) VALUES('6045550123')");
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> convert(db, Mode.CONVERT))
                    .isInstanceOf(SQLException.class);
            db.setAutoCommit(false);
            var report = convert(db, Mode.CONVERT);
            assertThat(report.at("/byKind/left").asInt()).isOne();
            assertThat(report.path("notStored").asInt()).isOne();
            assertThat(scalar(db, "SELECT phone FROM site")).isEqualTo("6045550123");
            assertThat(scalar(db, "SELECT detail FROM phone_number_original WHERE kind='left'")).contains("too long");
            db.rollback();
            execute(db, "ALTER TABLE site ENGINE=MyISAM");
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> convert(db, Mode.CONVERT))
                    .isInstanceOf(SQLException.class);
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original")).isEqualTo("0");
        });
    }

    @Test
    void cliRollsBackStaleCleanupAndOnlyRemovesRunOriginalsOnTheFirstImport() throws Exception {
        withScratch((db, schema) -> {
            execute(db, "INSERT INTO clinic(clinic_phone) VALUES('604-555-0123')");
            db.setAutoCommit(false);
            convert(db, Mode.CONVERT);
            db.commit();
            execute(db, "UPDATE clinic SET clinic_phone='604-555-0124'");
            execute(db, """
                    INSERT INTO phone_number_original(route,kind,table_name,field_name,row_key,created_at)
                    VALUES('form','typo-fixed','clinic','clinic_phone','1',NOW())
                    """);
            execute(db, """
                    CREATE TRIGGER fail_phone BEFORE UPDATE ON clinic FOR EACH ROW
                    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='604-555-0124 private'
                    """);
            var creds = credentials();
            if (!creds.getProperty("password").isEmpty()) {
                verifyImportRollback(db, schema, creds.getProperty("user"), creds.getProperty("password"));
                return;
            }
            // CI starts MariaDB with an empty root password. The installed CLI requires a password.
            // Use a short-lived account scoped to this generated scratch schema for the CLI calls.
            String user = "phone" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
            String password = UUID.randomUUID().toString();
            String account = "'" + user + "'@'%'";
            try (var create = db.prepareStatement("CREATE USER " + account + " IDENTIFIED BY ?")) {
                create.setString(1, password);
                create.execute();
            }
            try {
                String literalSchema = schema.replace("_", "\\_");
                execute(db, "GRANT SELECT, INSERT, UPDATE, DELETE ON `" + literalSchema + "`.* TO " + account);
                verifyImportRollback(db, schema, user, password);
            } finally {
                execute(db, "DROP USER " + account);
            }
        });
    }

    private static void verifyImportRollback(Connection db, String schema, String user, String password)
            throws Exception {
        var env = Map.of("FLYWAY_URL", serverUrl().replace("jdbc:mariadb:", "jdbc:mysql:") + schema,
                "FLYWAY_USER", user, "FLYWAY_PASSWORD", password);
        var output = new ByteArrayOutputStream();
        var errors = new ByteArrayOutputStream();
        String[] args = "convert --route import --stale-archive-tables clinic".split(" ");
        assertThat(PhoneNumberConversionCli.execute(args, env, new PrintStream(output), new PrintStream(errors)))
                .isEqualTo(1);
        assertThat(output.size()).isZero();
        assertThat(errors.toString()).doesNotContain("private", "604-555", env.get("FLYWAY_URL"));
        assertThat(scalar(db, "SELECT count(*) FROM phone_number_original")).isEqualTo("3");
        execute(db, "DROP TRIGGER fail_phone");
        db.setAutoCommit(true);
        for (int i = 0; i < 2; i++) {
            output.reset();
            assertThat(PhoneNumberConversionCli.execute(args, env, new PrintStream(output), new PrintStream(errors)))
                    .isZero();
            assertThat(output.toString().lines()).hasSize(1);
            assertThat(JSON.readTree(output.toString()).path("changed").asInt()).isEqualTo(1 - i);
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original WHERE kind<>'run'")).isEqualTo("2");
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original WHERE route='form'")).isEqualTo("1");
        }
    }

    @Test
    void failBeforeWritingWhenPhysicalIdentifiersWouldPointToAnotherChart() throws Exception {
        withScratch((db, schema) -> {
            execute(db, "DROP TABLE demographic");
            execute(db, "CREATE TABLE demographic(id INT PRIMARY KEY, demographic_no INT UNIQUE, phone VARCHAR(32))");
            execute(db, "INSERT INTO demographic VALUES(1,2,'604-555-0123*'),(2,1,NULL)");
            db.setAutoCommit(false);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> convert(db, Mode.CONVERT))
                    .isInstanceOf(SQLException.class).hasMessageContaining("primary key");
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original")).isEqualTo("0");
            assertThat(scalar(db, "SELECT count(*) FROM demographicExt")).isEqualTo("0");
            db.rollback();
        });
    }

    @Test
    void refuseAfterImageSubstitutionEvenWhenTheUpdateReportedSuccess() throws Exception {
        withScratch((db, schema) -> {
            execute(db, "INSERT INTO clinic(clinic_phone) VALUES('604-555-0123')");
            execute(db, "CREATE TRIGGER substitute BEFORE UPDATE ON clinic FOR EACH ROW SET NEW.clinic_phone='000'");
            db.setAutoCommit(false);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> convert(db, Mode.CONVERT))
                    .isInstanceOf(SQLException.class).hasMessageContaining("changed during update");
            db.rollback();
            assertThat(scalar(db, "SELECT clinic_phone FROM clinic")).isEqualTo("604-555-0123");
            assertThat(scalar(db, "SELECT count(*) FROM phone_number_original")).isEqualTo("0");
        });
    }

    @Test
    void preflightCountsAnnotatedLocalNumbersAndMigratesUnicodeSpaces() throws Exception {
        withScratch((db, schema) -> {
            execute(db, "INSERT INTO demographic(phone,phone2) VALUES('555-0124 (mom)','mom 555-0124'),"
                    + "('555-0124 or family','\u2003'),('310-1234','+5550124')");
            execute(db, "INSERT INTO clinic(clinic_delim_phone) VALUES('\u2003|')");
            execute(db, "INSERT INTO demographicExt(demographic_no,key_val,value) VALUES(1,'hPhoneExt','\u2003')");
            db.setAutoCommit(false);
            var preview = JSON.readTree(PhoneNumberConversion.run(db,
                    new Options(Mode.DRY_RUN, "import", null, null, List.of())).toJson());
            assertThat(preview.path("sevenDigit").asInt()).isEqualTo(3);
            var result = convert(db, Mode.CONVERT);
            assertThat(result.path("sevenDigit").asInt()).isEqualTo(3);
            assertThat(result.path("notStored").asInt()).isZero();
            assertThat(PhoneStorageCheck.notStored(db, null).total()).isZero();
            db.rollback();
        });
    }
}
