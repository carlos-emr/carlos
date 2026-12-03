/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalStateTestSupport.*;
import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Decision;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Refusal;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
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
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;

/**
 * The staff approval core against a REAL database: the committed V1.0.83 DDL (with the MariaDB-only clauses
 * rewritten for H2, see {@link #h2Ddl}), the real JDBC DAOs, a real Hibernate session factory and a real
 * Spring {@link JpaTransactionManager}, real commits and real rollbacks. Every database is unique and destroyed
 * after the class. Only the staff identity, the clinic signing key, the property row holding the key inventory,
 * the clock and the portal import boundary are substituted (as in the in-memory state tests).
 *
 * <p>What H2 does NOT prove (MariaDB-only, still needs the opt-in MariaDB tier): the {@code BINARY x=BINARY ?}
 * byte comparison operator (a connection bridge strips it; H2 compares strings case-sensitively, the same result
 * for the columns involved, but H2 does not prove the {@code ascii_bin}/{@code utf8mb4_bin} collations),
 * InnoDB gap/next-key and current-read locking (H2's MVCC differs), the deadlock and lock-wait error codes
 * 1213/1205/1020 that drive the owner's retry, the {@code DELIMITER} preflight procedure, and the real clinic
 * signing key material (a FAKE fixture key signs here).
 */
@Tag("integration")
class PortalMyCarlosDeviceApprovalH2IntegrationTest {
    private static final Path MIGRATION = Path.of(System.getProperty("basedir", "."),
            "database/mysql/migration/common/V1.0.83__mycarlos_accepted_device_approval.sql");
    private static final int PATIENT = 1;
    private static String url;
    private static EntityManagerFactory factory;
    private static JpaTransactionManager manager;

    // ---- the harness -------------------------------------------------------------------------------------------

    /**
     * Wraps every H2 connection so the one MariaDB-only operator the DAOs use, {@code BINARY expr}, reaches H2 as
     * {@code expr}. Nothing else in a statement is changed.
     */
    public static final class MariaDbBridge implements ConnectionProvider {
        @Override
        public Connection getConnection() throws SQLException {
            Connection real = DriverManager.getConnection(url, "sa", "");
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
        url = "jdbc:h2:mem:mycarlos_approval_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000";
        // Demographic has an association to Provider, so both are mapped (the pattern of PregnancyTransactionIntegrationTest).
        factory = new Configuration().addAnnotatedClass(Demographic.class).addAnnotatedClass(Provider.class)
                .setProperty("hibernate.connection.provider_class", MariaDbBridge.class.getName())
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .setProperty("hibernate.show_sql", "false")
                // What Spring's HibernateJpaVendorAdapter sets so a custom isolation level can be applied to the held connection.
                .setProperty("hibernate.connection.handling_mode", "DELAYED_ACQUISITION_AND_HOLD")
                .buildSessionFactory();
        manager = new JpaTransactionManager(factory);
        // The owner asks for REPEATABLE_READ, which Spring's default JPA dialect refuses; production gets the Hibernate dialect
        // from its vendor adapter (spring_jpa.xml), so the test sets the same one.
        manager.setJpaDialect(new org.springframework.orm.jpa.vendor.HibernateJpaDialect());
    }

    @AfterAll
    static void closeDatabase() throws Exception {
        if (factory != null) factory.close();
        try (Connection c = DriverManager.getConnection(url, "sa", ""); Statement s = c.createStatement()) {
            s.execute("DROP ALL OBJECTS");
            s.execute("SHUTDOWN");
        }
    }

    /** One parameterized statement on its own connection (committed at once); byte[], Instant and plain values are bound. */
    private static void exec(String sql, Object... parameters) {
        try (Connection c = DriverManager.getConnection(url, "sa", ""); PreparedStatement statement = c.prepareStatement(sql)) {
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
        try (Connection c = DriverManager.getConnection(url, "sa", ""); PreparedStatement statement = c.prepareStatement(sql)) {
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
        // A new schema per test: the tables are dropped (circular foreign keys need CASCADE) and rebuilt from the real migration.
        exec("DROP TABLE IF EXISTS mycarlos_device_approval_outbox CASCADE");
        exec("DROP TABLE IF EXISTS mycarlos_accepted_device CASCADE");
        exec("DROP TABLE IF EXISTS mycarlos_device_approval_challenge CASCADE");
        exec("DROP TABLE IF EXISTS mycarlos_patient_binding CASCADE");
        exec("DROP TABLE IF EXISTS providerLabRoutingLock");
        for (String statement : h2Ddl(Files.readString(MIGRATION, StandardCharsets.UTF_8))) exec(statement);
        exec("CREATE TABLE providerLabRoutingLock (lab_no INT NOT NULL PRIMARY KEY)");
        exec("DELETE FROM demographic");
        for (int patient = 1; patient <= 2; patient++) {
            exec("""
                    INSERT INTO demographic (demographic_no,first_name,last_name,sex,year_of_birth,month_of_birth,date_of_birth,patient_status)
                    VALUES (?, ?, 'Approval fixture', 'F', '1980', '01', '02', 'AC')
                    """, patient, "FAKE Synthetic " + patient);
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
        for (JsonNode vector : fixture().path("state_cases")) {
            tests.add(DynamicTest.dynamicTest(vector.path("id").asText(), () -> {
                freshSchemaAndService();
                replay(vector);
            }));
        }
        assertThat(tests).hasSize(18);
        return tests;
    }

    private void replay(JsonNode vector) throws Exception {
        String id = vector.path("id").asText();
        boolean laterFlow = vector.path("flow").asText().equals("later");
        JsonNode state = vector.path("local_state");
        // Not representable against the real schema or boundary: said out loud, never silently passed.
        assumeTrue(!id.equals("first_csrf_denied"), "an HTTP/CSRF boundary case, not a core state (the in-memory test says the same)");
        assumeTrue(!id.equals("later_portal_active_pending_is_not_local_acceptance"),
                "the state (a challenge pointing at a predecessor with no accepted row) is refused by the foreign key fk_mycarlos_challenge_predecessor");
        assumeTrue(!id.equals("later_candidate_kid_other_binding"), "needs a second patient binding with the candidate device: not built here");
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
            service.removeFromStaff(session, PATIENT, row.candidateKid());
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

        var removed = service.removeFromStaff(session, PATIENT, kid);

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
        var again = service.removeFromStaff(session, PATIENT, kid);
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
        service.removeFromStaff(session, PATIENT, row.candidateKid());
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
                """, root.candidateKid())).hasMessageContaining("Unique index");
    }

    @Test
    void shouldRollBackEveryRow_whenSigningFailsInsideTheTransaction() throws Exception {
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
        // The audit consumer runs after the commit (the product says so): its failure must not leave a half-applied approval.
        var failingAudit = newService(event -> { throw new IllegalStateException("FAKE audit sink down"); });

        assertThatThrownBy(() -> failingAudit.acceptFirstFromStaff(session, PATIENT, challenge.challengeId(), challenge.challengeHash(), fingerprint(challenge)))
                .isInstanceOf(RuntimeException.class);

        // Whatever the audit failure did, the database holds either the whole approval or none of it.
        assertThat(count("mycarlos_patient_binding")).isEqualTo(count("mycarlos_accepted_device"));
    }

    // ---- the real schema's own guards -----------------------------------------------------------------------------

    @Test
    void shouldCreateTheRealMigrationsFourTablesAndTheirConstraintsInH2() throws Exception {
        assertThat(h2Ddl(Files.readString(MIGRATION, StandardCharsets.UTF_8))).as("the four CREATE TABLEs and the one ALTER TABLE, nothing else").hasSize(5);
        for (String table : List.of("mycarlos_patient_binding", "mycarlos_device_approval_challenge", "mycarlos_accepted_device", "mycarlos_device_approval_outbox")) {
            assertThat(count(table)).isZero();
        }
        // Spot-check that the CHECK constraints really exist in H2 (they are the migration's, not re-written here).
        assertThat(((Number) row("SELECT COUNT(*) AS n FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS WHERE CONSTRAINT_NAME LIKE 'CHK_MYCARLOS_%'").get("n")).longValue())
                .as("the migration's CHECK constraints").isGreaterThanOrEqualTo(15L);
    }

    @Test
    void shouldRefuseABindingForAPatientWhoDoesNotExist_becauseOfTheForeignKey() {
        assertThatThrownBy(() -> exec("""
                INSERT INTO mycarlos_patient_binding (clinic_id,demographic_no,recipient_id,public_portal_base_url,internal_portal_origin,
                    config_binding_sha256,root_device_key_id,created_at,version)
                VALUES (?, ?, ?, 'https://localhost', 'https://x', ?, ?, CURRENT_TIMESTAMP, 0)
                """, "c", 99, "r", new byte[32], "k")).hasMessageContaining("Referential integrity");
    }

    @Test
    void shouldRefuseAChallengeWhoseExpiryIsBeyondTenMinutes_becauseOfTheCheckConstraint() {
        assertThatThrownBy(() -> exec("""
                INSERT INTO mycarlos_device_approval_challenge (challenge_id,request_id,binding_id,clinic_id,demographic_no,recipient_id,
                    public_portal_base_url,config_binding_sha256,candidate_device_key_id,candidate_x25519_public_key,candidate_ed25519_public_key,
                    candidate_intent,candidate_intent_sha256,signed_challenge,challenge_sha256,approval_kind,issued_at,expires_at)
                VALUES (?, ?, NULL, 'c', 1, 'r', 'https://localhost', ?, 'k', ?, ?, ?, ?, ?, ?, 'staff_first', ?, ?)
                """, new byte[32], new byte[16], new byte[32], new byte[32], new byte[32], new byte[] {0}, new byte[32], new byte[] {0}, new byte[32],
                Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-01T00:10:01Z"))).hasMessageContaining("CHK_MYCARLOS_CHALLENGE_TIME");
    }
}
