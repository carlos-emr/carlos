/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalStateTestSupport.*;
import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Decision;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Refusal;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.hibernate.cfg.Configuration;
import org.hibernate.engine.jdbc.connections.spi.ConnectionProvider;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;

/**
 * The staff approval core against a REAL database: the real JDBC DAOs, a real Hibernate session factory and a real
 * Spring {@link JpaTransactionManager}, real commits and real rollbacks, in one of two modes:
 *
 * <ul>
 * <li><b>H2 (the default; runs in every build).</b> The V1.0.85, V1.0.87 and V1.0.102 DDL with MariaDB-only clauses
 * rewritten for H2 (see {@link #h2Ddl}). Every database is unique and destroyed after the class.</li>
 * <li><b>MariaDB (opt in).</b> Set {@code -Dmycarlos.approval.test.credentials=<file>}, a JSON file with {@code url},
 * {@code username}, {@code password} and {@code schema}. The schema must be a scratch schema whose name contains
 * {@code scratch} or {@code runtime} (the test deletes every approval row in it before each test), already migrated
 * to V1.0.102 or later, with patients 1 and 2 in {@code demographic}. The DDL is then the migration itself, nothing is
 * bridged, and {@code BINARY}, {@code <=>}, {@code FOR UPDATE}, the collations and the CHECKs run under MariaDB.
 * No build runs this mode by itself, so run it after changing the approval storage: H2 accepts JDBC calls that
 * MariaDB Connector/J refuses.</li>
 * </ul>
 *
 * Only the staff identity, the clinic signing key, the property row holding the key inventory, the clock and the
 * portal import boundary are substituted (as in the in-memory state tests).
 *
 * <p><b>This class is the only real-database coverage of the approval core.</b> {@code
 * PortalMyCarlosDeliveryMariaIntegrationTest} and {@code PortalMyCarlosDeliverySyncMariaIntegrationTest} use the binding
 * and accepted-device DAOs and the transaction owner, but not the challenge DAO or the approval outbox DAO, so without
 * the MariaDB mode of this class these MariaDB-only behaviours are <b>unproven</b> for those tables: the
 * {@code BINARY x=BINARY ?} byte comparison (H2 strips it; H2 compares strings case-sensitively, the same result for
 * the columns involved, but does not prove the {@code ascii_bin}/{@code utf8mb4_bin} collations), the {@code <=>}
 * null-safe equality (H2 gets {@code IS NOT DISTINCT FROM}), InnoDB gap, next-key and current-read locking behind
 * {@code FOR UPDATE} (H2's MVCC differs), the deadlock and lock-wait error codes 1213/1205/1020 that drive the owner's
 * retry (never raised here), the CHECK constraints under MariaDB's semantics, the {@code DELIMITER} preflight procedure
 * (dropped here) and the real clinic signing key material (a FAKE fixture key signs). Neither mode is a CI gate by
 * itself: the MariaDB mode is skipped unless the property is set.
 */
@Tag("integration")
class PortalMyCarlosDeviceApprovalDatabaseIntegrationTest {
    /** A JSON file (url, username, password, schema) naming a scratch MariaDB schema; absent means H2. */
    private static final String CREDENTIALS_PROPERTY = "mycarlos.approval.test.credentials";
    private static boolean mariaDb;
    private static String dbUser = "sa";
    private static String dbPassword = "";
    private static String schema;
    /** The operators and messages of the two engines differ in text only; a pattern accepts either's. */
    private static final String UNIQUE_REFUSED = "(?is).*(Unique index|Duplicate entry).*";
    private static final String FOREIGN_KEY_REFUSED = "(?is).*(Referential integrity|foreign key constraint fails).*";
    private static final Path MIGRATION = Path.of(System.getProperty("basedir", "."),
            "database/mysql/migration/common/V1.0.85__mycarlos_accepted_device_approval.sql");
    private static final Path CODE_MIGRATION = Path.of(System.getProperty("basedir", "."),
            "database/mysql/migration/common/V1.0.87__mycarlos_device_approval_code.sql");
    /** Lets a device removed in the portal be recorded (removal_reason 'portal', no provider). */
    private static final Path PORTAL_REMOVAL_MIGRATION = Path.of(System.getProperty("basedir", "."),
            "database/mysql/migration/common/V1.0.102__mycarlos_portal_device_removal.sql");
    private static final int PATIENT = 1;
    private static String url;
    private static EntityManagerFactory factory;
    private static JpaTransactionManager manager;

    // ---- the harness -------------------------------------------------------------------------------------------

    /** A new connection to the database under test (autocommit, as every helper here wants it). */
    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(url, dbUser, dbPassword);
    }

    /**
     * Wraps every H2 connection so the one MariaDB-only operator the DAOs use, {@code BINARY expr}, reaches H2 as
     * {@code expr}. Nothing else in a statement is changed.
     */
    public static final class MariaDbBridge implements ConnectionProvider {
        @Override
        public Connection getConnection() throws SQLException {
            Connection real = connect();
            return (Connection) Proxy.newProxyInstance(MariaDbBridge.class.getClassLoader(), new Class<?>[] {Connection.class},
                    (proxy, method, args) -> {
                        try {
                            if ("prepareStatement".equals(method.getName()) && args != null && args[0] instanceof String sql) {
                                args = args.clone();
                                // BINARY x is MariaDB-only; <=> (null-safe equals) is MariaDB-only too, H2 spells it IS NOT DISTINCT FROM.
                                args[0] = sql.replaceAll("(?i)\\bBINARY\\s+(?=[A-Za-z_?'])", "")
                                        .replace("<=>", "IS NOT DISTINCT FROM");
                            }
                            return method.invoke(real, args);
                        } catch (InvocationTargetException failure) {
                            throw failure.getCause();
                        }
                    });
        }
        @Override public void closeConnection(Connection connection) throws SQLException { connection.close(); }
        @Override public boolean supportsAggressiveRelease() { return false; }
        @Override public boolean isUnwrappableAs(Class<?> type) { return false; }
        @Override public <T> T unwrap(Class<T> type) { throw new UnsupportedOperationException(); }
    }

    /** The committed migration with only the MariaDB-only constructs rewritten or dropped; every table and CHECK stays. */
    static List<String> h2Ddl(String migration) {
        String sql = migration.replaceAll("(?s)DELIMITER //.*?DELIMITER ;", "")        // the preflight procedure
                .replaceAll("(?m)^\\s*--.*$", "")
                .replace("CHARACTER SET ascii COLLATE ascii_bin", "")
                .replace("COLLATE utf8mb4_bin", "")
                .replace("ENGINE=InnoDB DEFAULT CHARSET=utf8mb4", "")
                .replace("DATE_ADD(issued_at,INTERVAL 600 SECOND)", "DATEADD('SECOND',600,issued_at)");
        List<String> statements = new ArrayList<>();
        for (String piece : sql.split(";")) {
            String statement = piece.strip();
            // The permission seed rows target the security tables, which are not part of this schema.
            if (statement.isEmpty() || statement.startsWith("INSERT INTO sec")) continue;
            statements.add(statement);
        }
        return statements;
    }

    @BeforeAll
    static void openDatabase() throws Exception {
        String credentials = System.getProperty(CREDENTIALS_PROPERTY);
        mariaDb = credentials != null;
        // The same options in both modes: what Spring's HibernateJpaVendorAdapter sets so a custom isolation level can be applied
        // to the held connection. Demographic has an association to Provider, so both are mapped (the pattern of
        // PregnancyTransactionIntegrationTest); on MariaDB they are only metadata, no table is created or dropped.
        // OscarLog too: the real audit trail writes its entry through OscarLogDao on this factory (on H2 its table is
        // created here; on MariaDB the migrated schema has it).
        var configuration = new Configuration().addAnnotatedClass(Demographic.class).addAnnotatedClass(Provider.class)
                .addAnnotatedClass(OscarLog.class)
                .setProperty("hibernate.show_sql", "false")
                .setProperty("hibernate.connection.handling_mode", "DELAYED_ACQUISITION_AND_HOLD");
        if (mariaDb) {
            JsonNode settings = JSON.readTree(Files.readAllBytes(Path.of(credentials)));
            url = settings.path("url").asText();
            dbUser = settings.path("username").asText();
            dbPassword = settings.path("password").asText();
            schema = settings.path("schema").asText();
            // The test deletes every approval row in the schema: only a schema that says it is a scratch one is accepted.
            if (!(schema.matches("[a-z0-9_]+") && (schema.contains("scratch") || schema.contains("runtime")))) {
                throw new IllegalStateException("the MariaDB schema for this test must be a scratch schema (its name contains scratch or runtime)");
            }
            try (Connection c = connect(); Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT DATABASE()")) {
                if (!r.next() || !schema.equals(r.getString(1))) throw new IllegalStateException("the credentials do not select the named schema");
            }
            configuration.setProperty("hibernate.connection.url", url).setProperty("hibernate.connection.username", dbUser)
                    .setProperty("hibernate.connection.password", dbPassword)
                    .setProperty("hibernate.connection.driver_class", "org.mariadb.jdbc.Driver")
                    .setProperty("hibernate.hbm2ddl.auto", "none");
        } else {
            // NON_KEYWORDS=VALUE: a first-device request for a patient who has a binding now reads the device-removal
            // fence (SELECT value FROM property ... FOR UPDATE), and VALUE is a keyword to H2, not to MariaDB.
            url = "jdbc:h2:mem:mycarlos_approval_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000;NON_KEYWORDS=VALUE";
            configuration.setProperty("hibernate.connection.provider_class", MariaDbBridge.class.getName())
                    .setProperty("hibernate.hbm2ddl.auto", "create-drop");
        }
        factory = configuration.buildSessionFactory();
        manager = new JpaTransactionManager(factory);
        // The owner asks for REPEATABLE_READ, which Spring's default JPA dialect refuses; production gets the Hibernate dialect
        // from its vendor adapter (spring_jpa.xml), so the test sets the same one.
        manager.setJpaDialect(new org.springframework.orm.jpa.vendor.HibernateJpaDialect());
    }

    @AfterAll
    static void closeDatabase() throws Exception {
        if (factory != null) factory.close();
        if (mariaDb) return;   // the scratch schema is left as it is; the next run empties it
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("DROP ALL OBJECTS");
            s.execute("SHUTDOWN");
        }
    }

    /** The statements that empty a MariaDB scratch schema's approval tables (constants, never request data). */
    private static final List<String> EMPTY_STATEMENTS = List.of(
            "DELETE FROM mycarlos_device_approval_code",
            "DELETE FROM mycarlos_device_approval_outbox",
            "DELETE FROM mycarlos_accepted_device",
            "DELETE FROM mycarlos_device_approval_challenge",
            "DELETE FROM mycarlos_patient_binding",
            "DELETE FROM providerLabRoutingLock",
            // The cases name the first binding and device as id 1, which H2 gives them because its tables are rebuilt.
            "ALTER TABLE mycarlos_patient_binding AUTO_INCREMENT = 1",
            "ALTER TABLE mycarlos_accepted_device AUTO_INCREMENT = 1");

    /**
     * Every approval row of a MariaDB scratch schema removed, on one connection so that the foreign-key checks that
     * the circular keys (binding, challenge, accepted device) would trip can be switched off for the deletes.
     */
    private static void emptyMariaDbTables() throws SQLException {
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("SET FOREIGN_KEY_CHECKS=0");
            for (String statement : EMPTY_STATEMENTS) s.execute(statement);
            s.execute("SET FOREIGN_KEY_CHECKS=1");
        }
        // The migration was applied to the schema ahead of the run, and the two patients must exist for the foreign keys.
        long patients = ((Number) row("SELECT COUNT(*) AS n FROM demographic WHERE demographic_no IN (1, 2)").get("n")).longValue();
        if (patients != 2) throw new IllegalStateException("the scratch schema needs demographic rows 1 and 2");
    }

    /** One parameterized statement on its own connection (committed at once); byte[], Instant and plain values are bound. */
    private static void exec(String sql, Object... parameters) {
        try (Connection c = connect(); PreparedStatement statement = c.prepareStatement(sql)) {
            bind(statement, parameters);
            statement.execute();
        } catch (SQLException failure) {
            throw new IllegalStateException(failure.getMessage(), failure);
        }
    }

    private static void bind(PreparedStatement statement, Object[] parameters) throws SQLException {
        for (int i = 0; i < parameters.length; i++) {
            Object value = parameters[i];
            if (value instanceof byte[] bytes) statement.setBytes(i + 1, bytes);
            else if (value instanceof Instant instant) statement.setTimestamp(i + 1, Timestamp.from(instant));
            else statement.setObject(i + 1, value);
        }
    }

    /** The row count of one of the four approval tables or the coordination table: the SQL is a constant, never built. */
    private static long count(String table) {
        String sql = switch (table) {
            case "mycarlos_patient_binding" -> "SELECT COUNT(*) FROM mycarlos_patient_binding";
            case "mycarlos_device_approval_challenge" -> "SELECT COUNT(*) FROM mycarlos_device_approval_challenge";
            case "mycarlos_accepted_device" -> "SELECT COUNT(*) FROM mycarlos_accepted_device";
            case "mycarlos_device_approval_outbox" -> "SELECT COUNT(*) FROM mycarlos_device_approval_outbox";
            case "providerLabRoutingLock" -> "SELECT COUNT(*) FROM providerLabRoutingLock";
            default -> throw new IllegalArgumentException(table);
        };
        return ((Number) row(sql).values().iterator().next()).longValue();
    }

    private static Map<String, Object> row(String sql, Object... parameters) {
        try (Connection c = connect(); PreparedStatement statement = c.prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) return Map.of();
                var result = new LinkedHashMap<String, Object>();
                for (int i = 1; i <= rows.getMetaData().getColumnCount(); i++) {
                    result.put(rows.getMetaData().getColumnLabel(i).toLowerCase(Locale.ROOT), rows.getObject(i));
                }
                return result;
            }
        } catch (SQLException failure) {
            throw new IllegalStateException(failure);
        }
    }

    // ---- the per-test state ------------------------------------------------------------------------------------

    private JsonNode data;
    private JsonNode first;
    private JsonNode later;
    private Scope scope;
    private MutableClock clock;
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final PropertyDao properties = mock(PropertyDao.class);
    private final ProviderLabRoutingDao coordination = mock(ProviderLabRoutingDao.class);
    private final List<PortalMyCarlosDeviceApprovalService.Audit> audits = new ArrayList<>();
    private final SecureRandom random = new SecureRandom();
    private PortalMyCarlosDeviceApprovalTransactions approval;
    private PortalMyCarlosPatientBindingDao bindings;
    private PortalMyCarlosDeviceApprovalChallengeDao challenges;
    private PortalMyCarlosAcceptedDeviceDao devices;
    private PortalMyCarlosDeviceApprovalOutboxDao outbox;
    private PortalMyCarlosDeviceApprovalService service;
    private PortalMyCarlosDeviceApprovalService.Current current;
    private LoggedInInfo session;
    private boolean write = true;
    private boolean patientAccess = true;
    private RuntimeException signerFailure;
    private Bytes nextChallenge;

    @BeforeEach
    void freshSchemaAndService() throws Exception {
        if (mariaDb) {
            emptyMariaDbTables();
        } else {
            // A new schema per test: the tables are dropped (circular foreign keys need CASCADE) and rebuilt from the real migration.
            exec("DROP TABLE IF EXISTS mycarlos_device_approval_code CASCADE");
            exec("DROP TABLE IF EXISTS mycarlos_device_approval_outbox CASCADE");
            exec("DROP TABLE IF EXISTS mycarlos_accepted_device CASCADE");
            exec("DROP TABLE IF EXISTS mycarlos_device_approval_challenge CASCADE");
            exec("DROP TABLE IF EXISTS mycarlos_patient_binding CASCADE");
            exec("DROP TABLE IF EXISTS providerLabRoutingLock");
            exec("DROP TABLE IF EXISTS property");
            for (String statement : h2Ddl(Files.readString(MIGRATION, StandardCharsets.UTF_8))) exec(statement);
            for (String statement : h2Ddl(Files.readString(CODE_MIGRATION, StandardCharsets.UTF_8))) exec(statement);
            for (String statement : h2Ddl(Files.readString(PORTAL_REMOVAL_MIGRATION, StandardCharsets.UTF_8))) exec(statement);
            exec("CREATE TABLE providerLabRoutingLock (lab_no INT NOT NULL PRIMARY KEY)");
            // The baseline's property table, empty: a request for a patient who has a binding reads the device-removal
            // fence there (PortalMyCarlosDeliveryOutboxDao.deviceFenced); no row means the device was not removed in the portal.
            exec("CREATE TABLE property (name VARCHAR(255) NOT NULL DEFAULT '', value VARCHAR(2000) DEFAULT NULL,"
                    + " id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, provider_no VARCHAR(6) DEFAULT '')");
            exec("DELETE FROM demographic");
            for (int patient = 1; patient <= 2; patient++) {
                exec("""
                        INSERT INTO demographic (demographic_no,first_name,last_name,sex,year_of_birth,month_of_birth,date_of_birth,patient_status)
                        VALUES (?, ?, 'Approval fixture', 'F', '1980', '01', '02', 'AC')
                        """, patient, "FAKE Synthetic " + patient);
            }
        }
        audits.clear();
        write = true;
        patientAccess = true;
        signerFailure = null;
        data = fixture();
        first = data.path("flows").path("first");
        later = data.path("flows").path("later");
        scope = new Scope(data.path("clinic_id").asText(), data.path("recipient_id").asText(), data.path("public_portal_base_url").asText());
        clock = new MutableClock(Instant.ofEpochSecond(data.path("now").longValue()));
        nextChallenge = bytes(first.path("challenge").path("claims").path("challenge_id").asText());
        var configured = mock(PatientPortalSettings.class);
        when(configured.clinicId()).thenReturn(scope.clinicId());
        when(configured.baseUrl()).thenReturn("https://internal.example.invalid");
        current = PortalMyCarlosDeviceApprovalService.Current.fromValidated(configured, scope.canonicalPublicBase(), true, true);
        var provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("123");
        var identity = new Security();
        identity.setSecurityNo(7);
        session = new LoggedInInfo(null, null, provider, identity, Locale.ENGLISH);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString()))
                .thenAnswer(call -> !call.getArgument(2).equals(SecurityInfoManager.WRITE) || write);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenAnswer(call -> patientAccess);
        when(properties.findByNameForUpdate(PortalMyCarlosKeyInventoryService.PROPERTY_NAME)).thenAnswer(call -> {
            var key = data.path("keys").path("clinic");
            var inventory = PortalMyCarlosKeyInventory.create(scope.clinicId(), List.of(new PatientPortalClinicKeysPublishRequest.Key(
                    key.path("kid").asText(), key.path("spki").asText(), "active", null, null)));
            var root = JSON.createObjectNode();
            root.put("schema_version", 1);
            root.set("catalogue", JSON.readTree(inventory.toStoredJson()));
            root.putNull("publication");
            var property = new Property(PortalMyCarlosKeyInventoryService.PROPERTY_NAME);
            property.setValue(root.toString());
            return List.of(property);
        });
        // The coordination lock is the product's own statement, run for real against the real table inside the owning transaction.
        doAnswer(call -> {
            EntityManager em = EntityManagerFactoryUtils.getTransactionalEntityManager(factory);
            em.createNativeQuery("INSERT INTO providerLabRoutingLock (lab_no) VALUES (?1) ON DUPLICATE KEY UPDATE lab_no=VALUES(lab_no)")
                    .setParameter(1, call.getArgument(0)).executeUpdate();
            return null;
        }).when(coordination).lockRoutingReport(anyInt());
        var owner = new PortalMyCarlosInventoryTransactions(manager, factory, coordination);
        approval = new PortalMyCarlosDeviceApprovalTransactions(owner, new PortalMyCarlosKeyInventoryWorker(properties));
        bindings = new PortalMyCarlosPatientBindingDao(factory);
        challenges = new PortalMyCarlosDeviceApprovalChallengeDao(factory);
        devices = new PortalMyCarlosAcceptedDeviceDao(factory);
        outbox = new PortalMyCarlosDeviceApprovalOutboxDao(factory);
        service = newService(event -> audits.add(event));
    }

    private PortalMyCarlosDeviceApprovalService newService(java.util.function.Consumer<PortalMyCarlosDeviceApprovalService.Audit> audit)
            throws Exception {
        var privateKey = privateKey(data.path("keys").path("clinic"), "FAKE_private_pkcs8_b64url", "EC");
        var signer = new PortalMyCarlosDeviceApprovalService.Signer() {
            @Override public PortalMyCarlosDeviceApprovalService.SigningIdentity currentIdentity() {
                var key = data.path("keys").path("clinic");
                return new PortalMyCarlosDeviceApprovalService.SigningIdentity(key.path("kid").asText(), key.path("spki").asText());
            }
            @Override public String sign(Kind kind, Map<String, Object> claims, Scope signScope,
                    PortalMyCarlosDeviceApprovalService.SigningIdentity expected) {
                if (signerFailure != null) throw signerFailure;
                return PortalMyCarlosDeviceApprovalCrypto.sign(kind, claims, signScope, privateKey);
            }
        };
        return new PortalMyCarlosDeviceApprovalService(approval, bindings, challenges, devices, outbox, security,
                () -> current, patient -> { }, signer, () -> nextChallenge, UUID::randomUUID, clock, audit);
    }

    // ---- building blocks ---------------------------------------------------------------------------------------

    private <T> T inApprovalTransaction(Supplier<T> work) {
        return approval.withApprovalState(work);
    }

    private PortalMyCarlosDeviceApprovalChallenge install(JsonNode flow, boolean laterFlow) {
        var c = flow.path("challenge").path("claims");
        var row = new PortalMyCarlosDeviceApprovalChallenge(bytes(c.path("challenge_id").asText()), UUID.fromString(c.path("request_id").asText()),
                laterFlow ? 1L : null, scope.clinicId(), PATIENT, scope.recipientId(), scope.canonicalPublicBase(), current.hash(),
                c.path("candidate_device_key_id").asText(), bytes(c.path("candidate_x25519_public_key").asText()),
                bytes(c.path("candidate_ed25519_public_key").asText()), compact(flow, "intent"),
                PortalMyCarlosDeviceApprovalService.Checks.hash(compact(flow, "intent")), compact(flow, "challenge"),
                PortalMyCarlosDeviceApprovalService.Checks.hash(compact(flow, "challenge")), laterFlow ? "accepted_device" : "staff_first",
                laterFlow ? 1L : null, laterFlow ? c.path("predecessor_device_key_id").asText() : null,
                laterFlow ? Long.parseLong(c.path("predecessor_version").asText()) : null,
                Instant.ofEpochSecond(c.path("issued_at").longValue()), Instant.ofEpochSecond(c.path("expires_at").longValue()),
                null, null, null, null, null, null);
        return inApprovalTransaction(() -> challenges.insert(row));
    }

    /** A signed intent of one of the fixture's FAKE device key sets, issued at the given time. */
    private String mintIntent(String keySet, UUID request, String predecessorKid, Instant now) throws Exception {
        var key = data.path("keys").path(keySet);
        var values = claims(first.path("intent").path("claims"));
        values.put("request_id", request.toString());
        values.put("candidate_device_key_id", key.path("device_key_id").asText());
        values.put("candidate_x25519_public_key", key.path("x25519_public_key").asText());
        values.put("candidate_ed25519_public_key", key.path("ed25519_public_key").asText());
        values.put("predecessor_device_key_id", predecessorKid);
        if (now != null) {
            values.put("iat", now.getEpochSecond() - 10);
            values.put("exp", now.getEpochSecond() + 590);
        }
        return PortalMyCarlosDeviceApprovalCrypto.sign(Kind.INTENT, values, scope, privateKey(key, "FAKE_ed25519_private_pkcs8_b64url", "Ed25519"));
    }

    private String mintIntent(String keySet, UUID request, String predecessorKid) throws Exception {
        return mintIntent(keySet, request, predecessorKid, null);
    }

    private Bytes freshChallengeId() {
        byte[] id = new byte[32];
        random.nextBytes(id);
        return new Bytes(id);
    }

    private static String fingerprint(PortalMyCarlosDeviceApprovalChallenge row) {
        return HexFormat.of().formatHex(PortalMyCarlosDeviceApprovalCodec.exact32(row.candidateKid()));
    }

    private Decision acceptFirst(PortalMyCarlosDeviceApprovalChallenge row) {
        return service.acceptFirstFromStaff(session, PATIENT, row.challengeId(), row.challengeHash(), fingerprint(row));
    }

    /** The product core's own first approval of the fixture's predecessor key: the root of the later flow. */
    private PortalMyCarlosDeviceApprovalChallenge seedPredecessorRoot() throws Exception {
        nextChallenge = new Bytes("R".repeat(32).getBytes(StandardCharsets.US_ASCII));
        var challenge = service.createOrReadExactChallenge(PATIENT, mintIntent("predecessor", UUID.fromString("bb1954ee-579e-4dd3-9c7c-0c6f05dd8acf"), null));
        acceptFirst(challenge);
        audits.clear();
        return challenge;
    }

    private String outcome(Supplier<Decision> action) {
        try {
            Decision decision = action.get();
            return decision.historical() ? decision.device().current() ? "idempotent" : "removed_historical" : "accepted";
        } catch (SecurityException denied) {
            return "forbidden";
        } catch (Refusal refused) {
            return refused.code;
        }
    }

    private static long outboxMessages(String kind) {
        return ((Number) row("SELECT COUNT(*) AS n FROM mycarlos_device_approval_outbox WHERE message_kind=?", kind).get("n")).longValue();
    }

    // ---- the frozen state cases of the shared contract, replayed on the real database ----------------------------

    @TestFactory
    List<DynamicTest> replaysTheFrozenStateCasesThatTheRealSchemaCanRepresent() throws Exception {
        var tests = new ArrayList<DynamicTest>();
        var leftToTheWebLayer = new ArrayList<String>();
        for (JsonNode vector : fixture().path("state_cases")) {
            String id = vector.path("id").asText();
            // An HTTP/CSRF boundary case, not a core state (the in-memory test says the same). It is left out
            // here by name rather than reported as a skipped test: the build accepts only registered skips.
            if (id.equals("first_csrf_denied")) {
                leftToTheWebLayer.add(id);
                continue;
            }
            tests.add(DynamicTest.dynamicTest(id, () -> {
                freshSchemaAndService();
                replay(vector);
            }));
        }
        assertThat(leftToTheWebLayer).containsExactly("first_csrf_denied");
        assertThat(tests).hasSize(17);
        return tests;
    }

    private void replay(JsonNode vector) throws Exception {
        String id = vector.path("id").asText();
        boolean laterFlow = vector.path("flow").asText().equals("later");
        JsonNode state = vector.path("local_state");
        // These two cannot be set up as a hand-installed row (the foreign key refuses a challenge that points at a predecessor
        // with no accepted row; a second patient's binding must come from the product), so each is built by the product's own flow.
        if (id.equals("later_portal_active_pending_is_not_local_acceptance")) {
            replayPredecessorNeverAcceptedLocally(vector);
            return;
        }
        if (id.equals("later_candidate_kid_other_binding")) {
            replayCandidateBoundToAnotherPatient(vector);
            return;
        }
        if (laterFlow || state.path("root_ever_existed").asBoolean()) seedPredecessorRoot();
        var row = install(laterFlow ? later : first, laterFlow);
        String proof = compact(later, "approval");
        String predecessorKid = data.path("keys").path("predecessor").path("device_key_id").asText();
        if (state.path("consumed").asBoolean()) service.acceptFromCurrentPredecessor(PATIENT, row.challengeId(), proof);
        write = state.path("staff_write").asBoolean(true);
        patientAccess = state.path("patient_access").asBoolean(true);
        if (state.has("now")) clock.value = Instant.ofEpochSecond(state.path("now").longValue());
        if (state.path("predecessor_removed").asBoolean()) {
            inApprovalTransaction(() -> {
                var device = devices.findByKidForUpdate(predecessorKid).orElseThrow();
                devices.markRemoved(device, device.removed(UUID.fromString("fa758d81-aeea-4af1-8a28-627168f61c29"), "123", clock.instant()));
                return null;
            });
        }
        if (state.has("predecessor_version")) {
            exec("UPDATE mycarlos_accepted_device SET version=? WHERE device_key_id=?", Long.parseLong(state.path("predecessor_version").asText()), predecessorKid);
        }
        Bytes target = state.path("unknown_challenge").asBoolean() ? freshChallengeId() : row.challengeId();
        if (state.path("binding_changed").asBoolean()) {
            var configured = mock(PatientPortalSettings.class);
            when(configured.clinicId()).thenReturn(scope.clinicId());
            when(configured.baseUrl()).thenReturn("https://changed.example.invalid");
            current = PortalMyCarlosDeviceApprovalService.Current.fromValidated(configured, scope.canonicalPublicBase(), true, true);
        }
        if (state.path("candidate_removed").asBoolean()) {
            // The real staff removal of the accepted candidate (it also records the removal in the outbox).
            service.removeFromStaff(session, PATIENT, row.candidateKid(), "in_person");
        }
        String actualProof = state.has("same_original_proof") && !state.path("same_original_proof").asBoolean() ? proof + "x" : proof;
        long acceptedBefore = count("mycarlos_accepted_device");
        long bindingsBefore = count("mycarlos_patient_binding");
        String actual;
        if (laterFlow) actual = outcome(() -> service.acceptFromCurrentPredecessor(PATIENT, target, actualProof));
        else if (state.has("full_fingerprint_confirmed") && !state.path("full_fingerprint_confirmed").asBoolean()) {
            actual = outcome(() -> service.acceptFirstFromStaff(session, PATIENT, target, row.challengeHash(), "not-the-full-fingerprint"));
        } else actual = outcome(() -> service.acceptFirstFromStaff(session, PATIENT, target, row.challengeHash(), fingerprint(row)));
        assertThat(actual).as(id).isEqualTo(vector.path("expected").asText());
        if (!actual.equals("accepted")) {
            assertThat(count("mycarlos_accepted_device")).as("a refusal or retry commits no new acceptance").isEqualTo(acceptedBefore);
            assertThat(count("mycarlos_patient_binding")).as("a refusal or retry commits no new binding").isEqualTo(bindingsBefore);
        }
    }

    /**
     * The portal says a predecessor is accepted, CARLOS never accepted it: the refusal is at creation (a stored challenge naming
     * such a predecessor cannot exist), nothing is stored, and the one root device already accepted is untouched.
     */
    private void replayPredecessorNeverAcceptedLocally(JsonNode vector) throws Exception {
        seedPredecessorRoot();
        String neverAccepted = data.path("keys").path("rogue").path("device_key_id").asText();
        nextChallenge = freshChallengeId();
        String intent = mintIntent("candidate", UUID.randomUUID(), neverAccepted);
        long challengesBefore = count("mycarlos_device_approval_challenge");
        long devicesBefore = count("mycarlos_accepted_device");

        assertThatThrownBy(() -> service.createOrReadExactChallenge(PATIENT, intent)).isInstanceOfSatisfying(Refusal.class,
                refused -> assertThat(refused.code).as(vector.path("id").asText()).isEqualTo(vector.path("expected").asText()));

        assertThat(count("mycarlos_device_approval_challenge")).as("the refused request is not stored").isEqualTo(challengesBefore);
        assertThat(count("mycarlos_accepted_device")).isEqualTo(devicesBefore);
    }

    /**
     * A candidate key that is already an accepted device of ANOTHER patient cannot be taken by this patient: patient 2 is
     * approved with the key through the product's own flow, then a challenge for the same key (installed for patient 1, as one
     * made before patient 2's approval would be) must be refused as the contract says, with no device added for patient 1.
     */
    private void replayCandidateBoundToAnotherPatient(JsonNode vector) throws Exception {
        seedPredecessorRoot();   // patient 1's binding is id 1 and its root device is accepted device 1
        var other = new Scope(scope.clinicId(), "other-recipient-for-patient-2", data.path("public_portal_base_url").asText());
        var values = claims(first.path("intent").path("claims"));
        var candidate = data.path("keys").path("candidate");
        values.put("request_id", UUID.randomUUID().toString());
        values.put("recipient_id", other.recipientId());
        values.put("candidate_device_key_id", candidate.path("device_key_id").asText());
        values.put("candidate_x25519_public_key", candidate.path("x25519_public_key").asText());
        values.put("candidate_ed25519_public_key", candidate.path("ed25519_public_key").asText());
        values.put("predecessor_device_key_id", null);
        String intentForPatientTwo = PortalMyCarlosDeviceApprovalCrypto.sign(Kind.INTENT, values, other,
                privateKey(candidate, "FAKE_ed25519_private_pkcs8_b64url", "Ed25519"));
        nextChallenge = freshChallengeId();
        var forPatientTwo = service.createOrReadExactChallenge(2, intentForPatientTwo);
        service.acceptFirstFromStaff(session, 2, forPatientTwo.challengeId(), forPatientTwo.challengeHash(), fingerprint(forPatientTwo));
        assertThat(row("SELECT demographic_no FROM mycarlos_patient_binding WHERE demographic_no=2")).as("patient 2 is bound").isNotEmpty();
        long devicesBefore = count("mycarlos_accepted_device");
        var mine = install(later, true);   // patient 1's challenge for the same key, made before patient 2's approval

        String actual = outcome(() -> service.acceptFromCurrentPredecessor(PATIENT, mine.challengeId(), compact(later, "approval")));

        assertThat(actual).as(vector.path("id").asText()).isEqualTo(vector.path("expected").asText());
        assertThat(count("mycarlos_accepted_device")).as("no device was added for patient 1").isEqualTo(devicesBefore);
        assertThat(row("SELECT consumed_at FROM mycarlos_device_approval_challenge WHERE challenge_id=?", mine.challengeId().copy()))
                .as("the challenge stays unconsumed").containsEntry("consumed_at", null);
    }

    // ---- explicit row-level scenarios ----------------------------------------------------------------------------

    @Test
    void shouldCommitBindingDeviceDecisionAndAudit_whenStaffApproveTheFirstDevice() throws Exception {
        var challenge = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        assertThat(challenge.kind()).isEqualTo("staff_first");
        assertThat(count("mycarlos_patient_binding")).as("a challenge alone binds nothing").isZero();
        assertThat(row("SELECT message_kind FROM mycarlos_device_approval_outbox").get("message_kind")).isEqualTo("challenge");

        var decision = acceptFirst(challenge);

        assertThat(decision.historical()).isFalse();
        var binding = row("SELECT clinic_id,demographic_no,recipient_id,root_device_key_id,version FROM mycarlos_patient_binding");
        assertThat(binding).containsEntry("clinic_id", scope.clinicId()).containsEntry("demographic_no", PATIENT)
                .containsEntry("recipient_id", scope.recipientId()).containsEntry("root_device_key_id", challenge.candidateKid());
        var device = row("""
                SELECT device_key_id,approval_kind,approved_by_provider_no,approved_by_security_no,staff_verification_method,removed_at,version
                FROM mycarlos_accepted_device
                """);
        assertThat(device).containsEntry("device_key_id", challenge.candidateKid()).containsEntry("approval_kind", "staff_first")
                .containsEntry("approved_by_provider_no", "123").containsEntry("approved_by_security_no", 7)
                .containsEntry("staff_verification_method", "in_person_device_comparison").containsEntry("removed_at", null);
        assertThat(row("SELECT consumed_at FROM mycarlos_device_approval_challenge").get("consumed_at")).as("the challenge is consumed").isNotNull();
        assertThat(count("mycarlos_device_approval_outbox")).as("one challenge and one decision message").isEqualTo(2);
        assertThat(outboxMessages("decision")).isEqualTo(1L);
        assertThat(audits).hasSize(1);
        assertThat(audits.getFirst().operation()).isEqualTo("accepted");
        assertThat(audits.getFirst().provider()).isEqualTo("123");
        var history = service.readCurrentAndRetainedHistory(session, PATIENT, 0, 50);
        assertThat(history.devices()).hasSize(1);
        assertThat(history.devices().getFirst().current()).isTrue();
    }

    @Test
    void shouldReturnTheSavedDecisionAndAddNoRow_whenTheSameStaffApprovalIsRepeated() throws Exception {
        var challenge = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(challenge);
        long rows = count("mycarlos_accepted_device") + count("mycarlos_device_approval_outbox");

        var again = acceptFirst(challenge);

        assertThat(again.historical()).isTrue();
        assertThat(again.device().current()).isTrue();
        assertThat(count("mycarlos_accepted_device") + count("mycarlos_device_approval_outbox")).isEqualTo(rows);
        assertThat(audits).as("a repeat is not a second decision").hasSize(1);
    }

    @Test
    void shouldRefuseStaffRequired_whenASecondFirstDeviceIsApprovedAfterTheBindingExists() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        nextChallenge = freshChallengeId();
        var two = service.createOrReadExactChallenge(PATIENT, mintIntent("rogue", UUID.randomUUID(), null));
        assertThat(two.kind()).isEqualTo("staff_first");
        acceptFirst(one);
        long devicesBefore = count("mycarlos_accepted_device");

        assertThatThrownBy(() -> acceptFirst(two)).isInstanceOfSatisfying(Refusal.class, refused -> assertThat(refused.code).isEqualTo("staff_required"));

        assertThat(count("mycarlos_accepted_device")).as("the rogue candidate is not accepted").isEqualTo(devicesBefore);
        assertThat(count("mycarlos_patient_binding")).isEqualTo(1);
    }

    @Test
    void shouldRefuseStaffRequiredAtCreation_whenABindingExistsAndTheIntentNamesNoPredecessor() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(one);
        nextChallenge = freshChallengeId();
        String rogue = mintIntent("rogue", UUID.randomUUID(), null);

        assertThatThrownBy(() -> service.createOrReadExactChallenge(PATIENT, rogue))
                .isInstanceOfSatisfying(Refusal.class, refused -> assertThat(refused.code).isEqualTo("staff_required"));

        assertThat(count("mycarlos_device_approval_challenge")).isEqualTo(1);
    }

    @Test
    void shouldRequireStaffByDefault_whenTheCodeJobPollsAfterRemoval() throws Exception {
        var firstCode = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"), true);
        var original = service.acceptFromCode(PATIENT, firstCode.challengeId(), row -> true).device();
        service.removeFromStaff(session, PATIENT, original.kid(), "in_person");
        nextChallenge = freshChallengeId();
        String intent = mintIntent("rogue", UUID.randomUUID(), null);

        var fresh = service.createOrReadExactChallenge(PATIENT, intent, true);

        assertThat(fresh.kind()).isEqualTo("code");
        try (var settings = mockStatic(PatientPortalSettings.class)) {
            settings.when(() -> PatientPortalSettings.rawProperty(PortalMyCarlosReenrolmentLimit.ALLOW_CODE_ONLY_PROPERTY))
                    .thenReturn(null);
            assertThatThrownBy(() -> service.acceptFromCode(PATIENT, fresh.challengeId(), row -> true))
                    .isInstanceOfSatisfying(Refusal.class, refused -> assertThat(refused.code).isEqualTo("staff_required"));
        }
        assertThat(service.createOrReadExactChallenge(PATIENT, intent)).isEqualTo(fresh);
        assertThatThrownBy(() -> acceptFirst(fresh)).as("staff must wait for a matching code")
                .isInstanceOfSatisfying(Refusal.class, refused -> assertThat(refused.code).isEqualTo("staff_required"));
        var approved = service.acceptFirstFromStaff(session, PATIENT, fresh.challengeId(), fresh.challengeHash(),
                fingerprint(fresh), row -> true);
        assertThat(approved.reenrolled()).isTrue();
        assertThat(approved.device().bindingId()).isEqualTo(original.bindingId());
        assertThat(service.acceptFirstFromStaff(session, PATIENT, fresh.challengeId(), fresh.challengeHash(),
                fingerprint(fresh), row -> true).historical()).isTrue();
        var previous = service.acceptFromCode(PATIENT, firstCode.challengeId(), row -> true);
        assertThat(previous.historical()).isTrue();
        assertThat(previous.device().current()).isFalse();
    }

    @Test
    void shouldLetStaffApproveAFreshFirstDeviceOnTheSameBinding_whenEveryEarlierDeviceIsRemoved() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(one);
        long binding = ((Number) row("SELECT id FROM mycarlos_patient_binding").get("id")).longValue();
        service.removeFromStaff(session, PATIENT, one.candidateKid(), "chart_phone_callback");
        nextChallenge = freshChallengeId();

        var fresh = service.createOrReadExactChallenge(PATIENT, mintIntent("rogue", UUID.randomUUID(), null));

        assertThat(fresh.kind()).as("no device vouches for it, so staff approve it as a first device").isEqualTo("staff_first");
        assertThat(fresh.bindingId()).as("made on the existing binding").isEqualTo(binding);
        var decision = acceptFirst(fresh);
        assertThat(decision.historical()).isFalse();
        assertThat(decision.device().current()).isTrue();
        assertThat(decision.device().bindingId()).isEqualTo(binding);
        assertThat(count("mycarlos_patient_binding")).as("the same binding, not a second one").isEqualTo(1);
        assertThat(row("SELECT root_device_key_id FROM mycarlos_patient_binding").get("root_device_key_id"))
                .as("the binding's root is never rewritten").isEqualTo(one.candidateKid());
        assertThat(row("SELECT approval_kind,staff_verification_method,removed_at FROM mycarlos_accepted_device WHERE device_key_id=?", fresh.candidateKid()))
                .containsEntry("approval_kind", "staff_first").containsEntry("staff_verification_method", "in_person_device_comparison")
                .containsEntry("removed_at", null);
        assertThat(audits).extracting(PortalMyCarlosDeviceApprovalService.Audit::operation).containsExactly("accepted", "removed", "reenrolled");
        assertThat(audits.get(1).detail()).isEqualTo("identity=chart_phone_callback");
        // A repeat of the same approval is the saved decision, although this device is not the binding's root.
        var again = acceptFirst(fresh);
        assertThat(again.historical()).isTrue();
        assertThat(again.device().current()).isTrue();
        assertThat(audits).hasSize(3);
        // With a current device again, a further device with no predecessor goes back to needing that device.
        nextChallenge = freshChallengeId();
        assertThatThrownBy(() -> service.createOrReadExactChallenge(PATIENT, mintIntent("candidate", UUID.randomUUID(), null)))
                .isInstanceOfSatisfying(Refusal.class, refused -> assertThat(refused.code).isEqualTo("staff_required"));
    }

    /** What the delivery sync applies for a device_removed event: the same DAO call, with no staff actor. */
    private PortalMyCarlosAcceptedDevice removeInPortal(String kid, Instant at) {
        return inApprovalTransaction(() -> {
            var device = devices.findByKidForUpdate(kid).orElseThrow();
            var removed = device.removed(PortalMyCarlosAcceptedDevice.portalRemovalId(scope.clinicId(), 1L), null, at);
            devices.markRemoved(device, removed);
            return removed;
        });
    }

    @Test
    void shouldRecordAPortalRemovalWithNoProvider_andLetStaffApproveAFreshFirstDevice() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(one);
        audits.clear();

        removeInPortal(one.candidateKid(), clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));

        assertThat(row("SELECT removal_reason,removed_by_provider_no,version FROM mycarlos_accepted_device"))
                .containsEntry("removal_reason", "portal").containsEntry("removed_by_provider_no", null);
        // Staff removing it afterwards change nothing and send nothing: the portal already removed it.
        var again = service.removeFromStaff(session, PATIENT, one.candidateKid(), "in_person");
        assertThat(again.removalReason()).isEqualTo("portal");
        assertThat(again.removalId()).isEqualTo(PortalMyCarlosAcceptedDevice.portalRemovalId(scope.clinicId(), 1L));
        assertThat(outboxMessages("removal")).isZero();
        assertThat(audits).isEmpty();
        nextChallenge = freshChallengeId();
        var fresh = service.createOrReadExactChallenge(PATIENT, mintIntent("rogue", UUID.randomUUID(), null));
        assertThat(fresh.kind()).isEqualTo("staff_first");
        assertThat(acceptFirst(fresh).device().current()).isTrue();
    }

    @Test
    void shouldRefuseAPortalRemovalRowThatNamesAProvider_atTheDatabase() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(one);
        removeInPortal(one.candidateKid(), clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));

        // H2 names the constraint in upper case, MariaDB as written.
        String removalCheck = "(?is).*chk_mycarlos_accepted_removal.*";
        assertThatThrownBy(() -> exec("UPDATE mycarlos_accepted_device SET removed_by_provider_no='123'"))
                .as("a portal removal never names a provider").hasMessageMatching(removalCheck);
        assertThatThrownBy(() -> exec("UPDATE mycarlos_accepted_device SET removal_reason='patient'"))
                .as("only the two known reasons").hasMessageMatching(removalCheck);
        assertThat(row("SELECT removal_reason,removed_by_provider_no FROM mycarlos_accepted_device"))
                .containsEntry("removal_reason", "portal").containsEntry("removed_by_provider_no", null);
    }

    @Test
    void shouldStillRefuseAFirstDeviceChallengeMadeBeforeTheRemoval_whenStaffApproveItAfterwards() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        nextChallenge = freshChallengeId();
        var early = service.createOrReadExactChallenge(PATIENT, mintIntent("rogue", UUID.randomUUID(), null));
        acceptFirst(one);
        service.removeFromStaff(session, PATIENT, one.candidateKid(), "in_person");
        long devicesBefore = count("mycarlos_accepted_device");

        assertThatThrownBy(() -> acceptFirst(early)).as("made before the binding existed: the patient asks again")
                .isInstanceOfSatisfying(Refusal.class, refused -> assertThat(refused.code).isEqualTo("staff_required"));

        assertThat(count("mycarlos_accepted_device")).isEqualTo(devicesBefore);
        assertThat(row("SELECT consumed_at FROM mycarlos_device_approval_challenge WHERE challenge_id=?", early.challengeId().copy()))
                .containsEntry("consumed_at", null);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseAFirstDeviceChallengeOlderThanTheLatestRemoval_whenADeviceWasApprovedAndRemovedSinceItWasMade(boolean byCode)
            throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(one);
        service.removeFromStaff(session, PATIENT, one.candidateKid(), "in_person");
        // Made on the binding while no device is current, then left open.
        clock.value = clock.value.plusSeconds(5);
        nextChallenge = freshChallengeId();
        var waiting = service.createOrReadExactChallenge(PATIENT, mintIntent("rogue", UUID.randomUUID(), null, clock.instant()), byCode);
        assertThat(waiting.kind()).isEqualTo(byCode ? "code" : "staff_first");
        // Another device is approved and removed again; the waiting request names neither, so it stays open.
        clock.value = clock.value.plusSeconds(5);
        nextChallenge = freshChallengeId();
        var two = service.createOrReadExactChallenge(PATIENT, mintIntent("candidate", UUID.randomUUID(), null, clock.instant()));
        acceptFirst(two);
        clock.value = clock.value.plusSeconds(5);
        service.removeFromStaff(session, PATIENT, two.candidateKid(), "chart_phone_callback");
        long devicesBefore = count("mycarlos_accepted_device");

        try (var settings = mockStatic(PatientPortalSettings.class)) {
            settings.when(() -> PatientPortalSettings.rawProperty(PortalMyCarlosReenrolmentLimit.ALLOW_CODE_ONLY_PROPERTY))
                    .thenReturn("true");
            assertThatThrownBy(() -> {
                if (byCode) service.acceptFromCode(PATIENT, waiting.challengeId(), row -> true);
                else acceptFirst(waiting);
            }).as("made before the latest removal: the patient asks again")
                    .isInstanceOfSatisfying(Refusal.class, refused -> assertThat(refused.code).isEqualTo("staff_required"));
        }

        assertThat(count("mycarlos_accepted_device")).isEqualTo(devicesBefore);
        assertThat(row("SELECT consumed_at FROM mycarlos_device_approval_challenge WHERE challenge_id=?", waiting.challengeId().copy()))
                .containsEntry("consumed_at", null);
        // A request made after that removal is approved as a first device.
        clock.value = clock.value.plusSeconds(5);
        nextChallenge = freshChallengeId();
        var fresh = service.createOrReadExactChallenge(PATIENT, mintIntent("predecessor", UUID.randomUUID(), null, clock.instant()));
        assertThat(acceptFirst(fresh).device().current()).isTrue();
    }

    @Test
    void shouldRefuseARemovalAndChangeNothing_whenStaffGiveNoKnownIdentityCheck() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(one);
        audits.clear();

        for (String check : java.util.Arrays.asList(null, "", "phone", "IN_PERSON")) {
            assertThatThrownBy(() -> service.removeFromStaff(session, PATIENT, one.candidateKid(), check))
                    .as(String.valueOf(check)).isInstanceOf(SecurityException.class);
        }

        assertThat(row("SELECT removed_at,version FROM mycarlos_accepted_device").get("removed_at")).isNull();
        assertThat(outboxMessages("removal")).isZero();
        assertThat(audits).isEmpty();
    }

    @Test
    void shouldSaveTheRemovalForThePortalsStaffRouteForThatDevice_whenStaffRemoveIt() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(one);

        service.removeFromStaff(session, PATIENT, one.candidateKid(), "in_person");

        assertThat(row("SELECT target_uri,published_at FROM mycarlos_device_approval_outbox WHERE message_kind='removal'"))
                .containsEntry("target_uri", "https://internal.example.invalid/internal/carlos/patients/" + PATIENT
                        + "/mycarlos/devices/" + one.candidateKid() + "/remove")
                .containsEntry("published_at", null);
    }

    /** The staff page's service over this database, with the approval core above and a portal client that answers. */
    private PortalMyCarlosStaffApprovalService staffService() {
        return new PortalMyCarlosStaffApprovalService(approval, factory, security, properties, () -> current,
                (source, transactionalSource) -> service, ignored -> null);
    }

    private PatientPortalService portalFor(String kid) {
        var portal = mock(PatientPortalService.class);
        when(portal.myCarlosDeviceRemovalTarget(PATIENT, kid)).thenReturn(java.net.URI.create(
                "https://internal.example.invalid/internal/carlos/patients/" + PATIENT + "/mycarlos/devices/" + kid + "/remove"));
        return portal;
    }

    @Test
    void shouldRemoveInCarlosAndHaveThePortalConfirm_whenStaffRemoveACurrentDevice() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(one);
        var portal = portalFor(one.candidateKid());

        var state = staffService().remove(session, PATIENT, one.candidateKid(), "in_person", portal);

        verify(portal).removeMyCarlosDevice(eq(PATIENT), eq(one.candidateKid()), any());
        assertThat(row("SELECT published_at FROM mycarlos_device_approval_outbox WHERE message_kind='removal'").get("published_at"))
                .isNotNull();
        assertThat(state.devices()).singleElement().satisfies(device -> {
            assertThat(device.removedAt()).isNotNull();
            assertThat(device.removalConfirmed()).isTrue();
        });
    }

    @Test
    void shouldShowTheDeviceRemovedAndSendNothing_whenStaffRemoveADeviceThePortalAlreadyRemoved() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(one);
        // The patient removed the phone in the portal and the delivery sync recorded it; then staff click Remove.
        removeInPortal(one.candidateKid(), clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        var portal = portalFor(one.candidateKid());
        var staff = staffService();

        for (int attempt = 0; attempt < 2; attempt++) {
            var state = staff.remove(session, PATIENT, one.candidateKid(), "in_person", portal);
            assertThat(state.devices()).as("attempt " + attempt).singleElement().satisfies(device -> {
                assertThat(device.removedAt()).isNotNull();
                assertThat(device.removalConfirmed()).isTrue();
            });
        }

        verify(portal, never()).removeMyCarlosDevice(anyInt(), anyString(), any());
        assertThat(outboxMessages("removal")).isZero();
        assertThat(row("SELECT removal_reason,removed_by_provider_no FROM mycarlos_accepted_device"))
                .containsEntry("removal_reason", "portal").containsEntry("removed_by_provider_no", null);
    }

    @Test
    void shouldRefuseBindingChanged_andLeaveTheChallengePending_whenTheConfigurationChangesBeforeApproval() throws Exception {
        var challenge = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        var configured = mock(PatientPortalSettings.class);
        when(configured.clinicId()).thenReturn(scope.clinicId());
        when(configured.baseUrl()).thenReturn("https://repointed.example.invalid");
        current = PortalMyCarlosDeviceApprovalService.Current.fromValidated(configured, scope.canonicalPublicBase(), true, true);

        assertThatThrownBy(() -> acceptFirst(challenge)).isInstanceOfSatisfying(Refusal.class,
                refused -> assertThat(refused.code).isEqualTo("binding_changed"));

        assertThat(count("mycarlos_accepted_device")).isZero();
        assertThat(count("mycarlos_patient_binding")).isZero();
        assertThat(row("SELECT consumed_at, cancelled_at FROM mycarlos_device_approval_challenge")).containsEntry("consumed_at", null)
                .containsEntry("cancelled_at", null);
    }

    @Test
    void shouldAllowAtMostThreeLiveChallenges_andFreeASlotWhenOneExpires() throws Exception {
        String[] candidates = {"candidate", "first", "predecessor", "rogue"};
        for (int i = 0; i < 3; i++) {
            nextChallenge = freshChallengeId();
            service.createOrReadExactChallenge(PATIENT, mintIntent(candidates[i], UUID.randomUUID(), null));
        }
        assertThat(count("mycarlos_device_approval_challenge")).isEqualTo(3);
        nextChallenge = freshChallengeId();
        String fourth = mintIntent(candidates[3], UUID.randomUUID(), null);

        assertThatThrownBy(() -> service.createOrReadExactChallenge(PATIENT, fourth)).isInstanceOfSatisfying(Refusal.class,
                refused -> assertThat(refused.code).isEqualTo("approval_unavailable"));
        assertThat(count("mycarlos_device_approval_challenge")).as("the refused fourth is not stored").isEqualTo(3);

        // 601 s later the first three have expired: they are cancelled (a durable, explicit decision) and the slot is free.
        clock.value = clock.value.plusSeconds(601);
        nextChallenge = freshChallengeId();
        service.createOrReadExactChallenge(PATIENT, mintIntent(candidates[3], UUID.randomUUID(), null, clock.value));
        assertThat(count("mycarlos_device_approval_challenge")).isEqualTo(4);
        assertThat(row("SELECT COUNT(*) AS n FROM mycarlos_device_approval_challenge WHERE cancellation_reason=?", "challenge_expired").get("n"))
                .isEqualTo(3L);
    }

    @Test
    void shouldRetainTheRemovedDeviceAndCancelItsPendingChallenges_whenStaffRemoveIt() throws Exception {
        seedPredecessorRoot();
        var pending = install(later, true);
        String kid = data.path("keys").path("predecessor").path("device_key_id").asText();

        var removed = service.removeFromStaff(session, PATIENT, kid, "in_person");

        assertThat(removed.current()).isFalse();
        var device = row("SELECT removed_at,removal_reason,removed_by_provider_no,version FROM mycarlos_accepted_device WHERE device_key_id=?", kid);
        assertThat(device.get("removed_at")).isNotNull();
        assertThat(device).containsEntry("removal_reason", "staff").containsEntry("removed_by_provider_no", "123").containsEntry("version", 1L);
        assertThat(count("mycarlos_accepted_device")).as("history is retained, never deleted").isEqualTo(1);
        assertThat(outboxMessages("removal")).isEqualTo(1L);
        assertThat(row("SELECT cancellation_reason FROM mycarlos_device_approval_challenge WHERE challenge_id=?", pending.challengeId().copy()))
                .containsEntry("cancellation_reason", "predecessor_removed");
        assertThat(audits).extracting(PortalMyCarlosDeviceApprovalService.Audit::operation).containsExactly("removed");
        // A repeat of the same removal is the same saved result, not a second removal.
        var again = service.removeFromStaff(session, PATIENT, kid, "in_person");
        assertThat(again.current()).isFalse();
        assertThat(outboxMessages("removal")).isEqualTo(1L);
        assertThat(audits).hasSize(1);
    }

    @Test
    void shouldNeverAcceptADeadKeyIdAgain_whetherByAReplayedApprovalOrANewChallenge() throws Exception {
        // The candidate device is accepted through the later flow, then removed by staff.
        var root = seedPredecessorRoot();
        var row = install(later, true);
        service.acceptFromCurrentPredecessor(PATIENT, row.challengeId(), compact(later, "approval"));
        service.removeFromStaff(session, PATIENT, row.candidateKid(), "in_person");
        long devicesBefore = count("mycarlos_accepted_device");

        // 1. replaying the approval proof: the saved, removed decision comes back; nothing is revived.
        var replay = service.acceptFromCurrentPredecessor(PATIENT, row.challengeId(), compact(later, "approval"));
        assertThat(replay.historical()).isTrue();
        assertThat(replay.device().current()).isFalse();

        // 2. a brand new request for the same dead key, naming the still-live root as predecessor: refused as a conflict.
        nextChallenge = freshChallengeId();
        String again = mintIntent("candidate", UUID.randomUUID(), root.candidateKid());
        assertThatThrownBy(() -> service.createOrReadExactChallenge(PATIENT, again)).isInstanceOfSatisfying(Refusal.class,
                refused -> assertThat(refused.code).isEqualTo("approval_conflict"));

        assertThat(count("mycarlos_accepted_device")).isEqualTo(devicesBefore);
        assertThat(row("SELECT removed_at FROM mycarlos_accepted_device WHERE device_key_id=?", row.candidateKid()).get("removed_at")).isNotNull();
        // 3. the database itself refuses a second row for the same key id (unique uq_mycarlos_accepted_kid).
        assertThatThrownBy(() -> exec("""
                INSERT INTO mycarlos_accepted_device (binding_id,device_key_id,x25519_public_key,ed25519_public_key,approval_kind,approval_challenge_id,
                    approved_by_provider_no,approved_by_security_no,staff_verification_method,clinic_acceptance,clinic_acceptance_sha256,accepted_at,version)
                SELECT binding_id,device_key_id,x25519_public_key,ed25519_public_key,approval_kind,approval_challenge_id,
                    approved_by_provider_no,approved_by_security_no,staff_verification_method,clinic_acceptance,clinic_acceptance_sha256,accepted_at,version
                FROM mycarlos_accepted_device WHERE device_key_id=?
                """, root.candidateKid())).hasMessageMatching(UNIQUE_REFUSED);
    }

    @Test
    void shouldRollBackTheCoordinationLock_andLeaveNoHalfState_whenSigningFailsInsideTheTransaction() throws Exception {
        // Signing happens before the challenge and outbox rows are written, so only the coordination lock row (written first) is a
        // real rollback here; shouldRollBackEveryRowOfAnApproval_whenItsLastWriteFails fails after real writes.
        signerFailure = new IllegalStateException("FAKE signing unavailable");

        assertThatThrownBy(() -> service.createOrReadExactChallenge(PATIENT, compact(first, "intent")))
                .isInstanceOf(IllegalStateException.class);

        assertThat(count("mycarlos_device_approval_challenge")).as("nothing was committed").isZero();
        assertThat(count("mycarlos_device_approval_outbox")).isZero();
        assertThat(count("providerLabRoutingLock")).as("not even the coordination lock row survives a rollback").isZero();
        // and the same request succeeds once signing works again (no half state blocks it)
        signerFailure = null;
        assertThat(service.createOrReadExactChallenge(PATIENT, compact(first, "intent")).kind()).isEqualTo("staff_first");
        assertThat(count("mycarlos_device_approval_challenge")).isEqualTo(1);
    }

    @Test
    void shouldNeverLeaveAHalfApproval_whenTheAuditSinkFails() throws Exception {
        var challenge = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        long messagesBefore = count("mycarlos_device_approval_outbox");
        // The audit entry is written in the approval's own transaction: when it cannot be written, nothing of the approval
        // is kept, so asking again makes the whole approval, entry included (an entry after the commit could be lost).
        var failingAudit = newService(event -> { throw new IllegalStateException("FAKE audit sink down"); });

        assertThatThrownBy(() -> failingAudit.acceptFirstFromStaff(session, PATIENT, challenge.challengeId(), challenge.challengeHash(), fingerprint(challenge)))
                .isInstanceOf(PortalMyCarlosDecisionNotRecordedException.class);

        // Read back on other connections (each helper opens its own, so only committed rows are seen).
        assertThat(count("mycarlos_patient_binding")).as("the binding was rolled back").isZero();
        assertThat(count("mycarlos_accepted_device")).as("the device was rolled back").isZero();
        assertThat(row("SELECT consumed_at FROM mycarlos_device_approval_challenge").get("consumed_at")).as("the challenge is still open").isNull();
        assertThat(count("mycarlos_device_approval_outbox")).as("no decision was queued").isEqualTo(messagesBefore);
        // Asking again, with the sink working, makes the approval once and writes its entry.
        var again = acceptFirst(challenge);
        assertThat(again.historical()).isFalse();
        assertThat(again.device().current()).isTrue();
        assertThat(count("mycarlos_accepted_device")).isEqualTo(1);
        assertThat(outboxMessages("decision")).isEqualTo(1L);
        assertThat(audits).extracting(PortalMyCarlosDeviceApprovalService.Audit::operation).containsExactly("accepted");
    }

    @Test
    void shouldKeepTheDeviceCurrent_whenTheRemovalsAuditEntryCannotBeWritten() throws Exception {
        var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        acceptFirst(one);
        audits.clear();
        var failingAudit = newService(event -> { throw new IllegalStateException("FAKE audit sink down"); });

        assertThatThrownBy(() -> failingAudit.removeFromStaff(session, PATIENT, one.candidateKid(), "in_person"))
                .as("a type the staff page answers with \"nothing changed, try again\"")
                .isInstanceOf(PortalMyCarlosDecisionNotRecordedException.class);

        assertThat(row("SELECT removed_at FROM mycarlos_accepted_device").get("removed_at")).as("the removal was rolled back").isNull();
        assertThat(outboxMessages("removal")).as("nothing is sent to the portal").isZero();
        assertThat(staffService().read(session, PATIENT).devices()).as("the staff page still shows the device active")
                .singleElement().satisfies(device -> assertThat(device.removedAt()).isNull());
        // Asking again, with the sink working, removes it once and writes its entry.
        var removed = service.removeFromStaff(session, PATIENT, one.candidateKid(), "in_person");
        assertThat(removed.current()).isFalse();
        assertThat(outboxMessages("removal")).isEqualTo(1L);
        assertThat(audits).extracting(PortalMyCarlosDeviceApprovalService.Audit::operation).containsExactly("removed");
    }

    /**
     * The real audit trail, not a stand-in: {@code PortalMyCarlosAuditTrail} to {@code LogAction.addLogStrict} to
     * {@code OscarLogDaoImpl.persist}, the DAO holding a shared EntityManager on this factory, which is what
     * {@code @PersistenceContext} gives it in production. The entry is written in the decision's own transaction: it
     * commits with the decision and is rolled back with it.
     */
    @Test
    void shouldWriteTheRealAuditEntryInTheDecisionsTransaction_andRollItBackWithTheDecision() throws Exception {
        EntityManager shared = SharedEntityManagerCreator.createSharedEntityManager(factory);
        OscarLogDao realDao = new OscarLogDaoImpl() {
            {
                entityManager = shared;
            }
        };
        Field cached = LogAction.class.getDeclaredField("oscarLogDao");
        cached.setAccessible(true);
        Object previous = cached.get(null);
        cached.set(null, realDao);
        try {
            var real = newService(PortalMyCarlosAuditTrail::deviceDecision);
            var one = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
            long approvedBefore = logEntries(PortalMyCarlosAuditTrail.DEVICE_APPROVED);
            real.acceptFirstFromStaff(session, PATIENT, one.challengeId(), one.challengeHash(), fingerprint(one));
            assertThat(logEntries(PortalMyCarlosAuditTrail.DEVICE_APPROVED)).as("committed with the approval")
                    .isEqualTo(approvedBefore + 1);

            // The entry is written, then something later in the same transaction fails: the entry goes with it.
            long removedBefore = logEntries(PortalMyCarlosAuditTrail.DEVICE_REMOVED);
            long[] seenInside = {-1};
            var failsAfterTheEntry = newService(event -> {
                PortalMyCarlosAuditTrail.deviceDecision(event);
                seenInside[0] = shared.createQuery("select count(o) from OscarLog o where o.content = :content", Long.class)
                        .setParameter("content", PortalMyCarlosAuditTrail.DEVICE_REMOVED).getSingleResult();
                throw new IllegalStateException("FAKE failure after the audit entry was written");
            });
            assertThatThrownBy(() -> failsAfterTheEntry.removeFromStaff(session, PATIENT, one.candidateKid(), "in_person"))
                    .isInstanceOf(PortalMyCarlosDecisionNotRecordedException.class);
            assertThat(seenInside[0]).as("the entry was written inside the removal's transaction").isEqualTo(removedBefore + 1);
            assertThat(logEntries(PortalMyCarlosAuditTrail.DEVICE_REMOVED)).as("and rolled back with it").isEqualTo(removedBefore);
            assertThat(row("SELECT removed_at FROM mycarlos_accepted_device").get("removed_at")).as("the device is still current").isNull();

            real.removeFromStaff(session, PATIENT, one.candidateKid(), "in_person");
            assertThat(logEntries(PortalMyCarlosAuditTrail.DEVICE_REMOVED)).as("committed with the removal")
                    .isEqualTo(removedBefore + 1);
        } finally {
            cached.set(null, previous);
        }
    }

    /** Audit-log rows with this content word, read on another connection (so only committed rows count). */
    private static long logEntries(String content) {
        return ((Number) row("SELECT COUNT(*) AS n FROM log WHERE content=?", content).get("n")).longValue();
    }

    @Test
    void shouldRollBackEveryRowOfAnApproval_whenItsLastWriteFails() throws Exception {
        var challenge = service.createOrReadExactChallenge(PATIENT, compact(first, "intent"));
        long messagesBefore = count("mycarlos_device_approval_outbox");
        // The coordination lock row is kept once any approval has taken it (creating the challenge did): rolling back the failing one
        // must leave exactly what was there, not remove it and not add another.
        long locksBefore = count("providerLabRoutingLock");
        // The approval writes, in order: the binding, the challenge's consumption, the accepted device and, last, the decision
        // message. A constraint that refuses only a decision message makes the LAST write fail after three real writes, so every
        // one of them must be undone (a signing failure fails before any of them is written).
        exec("ALTER TABLE mycarlos_device_approval_outbox ADD CONSTRAINT zz_block_decision CHECK (message_kind <> 'decision')");
        try {
            assertThatThrownBy(() -> acceptFirst(challenge)).isInstanceOf(RuntimeException.class);

            assertThat(count("mycarlos_patient_binding")).as("the binding insert was rolled back").isZero();
            assertThat(count("mycarlos_accepted_device")).as("the device insert was rolled back").isZero();
            assertThat(row("SELECT consumed_at FROM mycarlos_device_approval_challenge").get("consumed_at"))
                    .as("the challenge's consumption was rolled back").isNull();
            assertThat(count("mycarlos_device_approval_outbox")).as("no message was added").isEqualTo(messagesBefore);
            assertThat(count("providerLabRoutingLock")).as("the coordination lock rows are as they were").isEqualTo(locksBefore);
            assertThat(audits).as("no audit for an approval that did not commit").isEmpty();
        } finally {
            exec("ALTER TABLE mycarlos_device_approval_outbox DROP CONSTRAINT zz_block_decision");
        }
        // Nothing half-done blocks the approval once the write can succeed.
        assertThat(acceptFirst(challenge).historical()).isFalse();
        assertThat(count("mycarlos_patient_binding")).isEqualTo(1);
        assertThat(count("mycarlos_accepted_device")).isEqualTo(1);
        assertThat(outboxMessages("decision")).isEqualTo(1L);
    }

    // ---- the real schema's own guards -----------------------------------------------------------------------------

    @Test
    void shouldHaveTheRealMigrationsFourTablesAndTheirConstraints() throws Exception {
        assertThat(h2Ddl(Files.readString(MIGRATION, StandardCharsets.UTF_8))).as("the four CREATE TABLEs and the one ALTER TABLE, nothing else").hasSize(5);
        for (String table : List.of("mycarlos_patient_binding", "mycarlos_device_approval_challenge", "mycarlos_accepted_device", "mycarlos_device_approval_outbox")) {
            assertThat(count(table)).isZero();
        }
        // Spot-check that the CHECK constraints really exist (they are the migration's, not re-written here). MariaDB lists them
        // in lower case and by schema; H2 in upper case.
        String checks = mariaDb
                ? "SELECT COUNT(*) AS n FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS WHERE UPPER(CONSTRAINT_NAME) LIKE 'CHK_MYCARLOS_%' AND CONSTRAINT_SCHEMA=DATABASE()"
                : "SELECT COUNT(*) AS n FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS WHERE CONSTRAINT_NAME LIKE 'CHK_MYCARLOS_%'";
        assertThat(((Number) row(checks).get("n")).longValue()).as("the migration's CHECK constraints").isGreaterThanOrEqualTo(15L);
    }

    @Test
    void shouldRefuseABindingForAPatientWhoDoesNotExist_becauseOfTheForeignKey() {
        assertThatThrownBy(() -> exec("""
                INSERT INTO mycarlos_patient_binding (clinic_id,demographic_no,recipient_id,public_portal_base_url,internal_portal_origin,
                    config_binding_sha256,root_device_key_id,created_at,version)
                VALUES (?, ?, ?, 'https://localhost', 'https://x', ?, ?, CURRENT_TIMESTAMP, 0)
                """, "c", 99, "r", new byte[32], "k")).hasMessageMatching(FOREIGN_KEY_REFUSED);
    }

    @Test
    void shouldRefuseAChallengeWhoseExpiryIsBeyondTenMinutes_becauseOfTheCheckConstraint() {
        assertThatThrownBy(() -> exec("""
                INSERT INTO mycarlos_device_approval_challenge (challenge_id,request_id,binding_id,clinic_id,demographic_no,recipient_id,
                    public_portal_base_url,config_binding_sha256,candidate_device_key_id,candidate_x25519_public_key,candidate_ed25519_public_key,
                    candidate_intent,candidate_intent_sha256,signed_challenge,challenge_sha256,approval_kind,issued_at,expires_at)
                VALUES (?, ?, NULL, 'c', 1, 'r', 'https://localhost', ?, 'k', ?, ?, ?, ?, ?, ?, 'staff_first', ?, ?)
                """, new byte[32], new byte[16], new byte[32], new byte[32], new byte[32], new byte[] {0}, new byte[32], new byte[] {0}, new byte[32],
                Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-01T00:10:01Z"))).hasMessageMatching("(?is).*chk_mycarlos_challenge_time.*");
    }
}
