/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Kind;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Scope;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.FakeMail;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.FakePortal;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosStaffApprovalService.CodeSyncResult;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.persistence.EntityManagerFactory;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * The code job's own check of the patient's wrong-code limit when a code is submitted (mycarlos#141), on the real
 * myCarlos schema in an in-memory H2 database, so that every default build runs it.
 *
 * <p>The limit is first checked when a code is issued, and a patient past it gets no code. A patient can still
 * have several codes out at once (one per device that asked), and wrong codes typed into one count against the
 * others. So the job checks again when a code comes in: past the limit even the right code is turned away, counted
 * as wrong, and audited as {@code code.right_but_limited}. Without this class only mocks ran that check: forcing it
 * open left every default test passing.
 *
 * <p>Here one patient asks from three FAKE devices. The first request ends after five wrong codes, the other two
 * are both emailed codes while the patient is still under the limit, and then wrong codes typed into them bring
 * the patient to exactly the limit, or to one below it. The right code for the second device is then turned away,
 * or accepted. The clinic-wide cap is checked the same way: with the patient one below their own limit, another
 * FAKE patient's ended code requests (copies of the patient's first, so the schema allows each row) bring the
 * clinic to exactly its cap, or one below it, after the codes were emailed.
 *
 * <p>The schema is the Flyway migrations themselves (V1.0.21/22 for the coordination row, V1.0.85 to V1.0.87),
 * with only what H2 cannot read rewritten: character sets, collations and engines are dropped, {@code BOOLEAN}
 * becomes MariaDB's own {@code TINYINT}, {@code DATE_ADD(x, INTERVAL n SECOND)} becomes H2's {@code DATEADD},
 * the preflight procedures and security-object rows are skipped, and a check constraint whose name another table
 * already uses (MariaDB scopes the names per table, H2 per schema) gets the table's name added. {@code demographic}
 * and {@code property} are reduced to the columns the code reads. The connections remove MariaDB's {@code BINARY}
 * keyword from the SQL they prepare and spell its null-safe {@code <=>} as the standard
 * {@code IS NOT DISTINCT FROM}, and change nothing else: every {@code ?} keeps its position. The audit log is a
 * static mock that records the rows. FAKE patients, keys, codes and addresses only.
 *
 * @since 2026-12-04
 */
@Tag("integration")
@Tag("mycarlos")
@Isolated
class PortalMyCarlosCodeLimitH2IntegrationTest {
    private static final Path MIGRATIONS = Path.of("database/mysql/migration/common");
    private static final List<String> SCHEMA = List.of("V1.0.21__serialize_missing_lab_routing_creation.sql",
            "V1.0.22__add_lab_routing_lock_audit_columns.sql", "V1.0.85__mycarlos_accepted_device_approval.sql",
            "V1.0.86__mycarlos_sender_outbox.sql", "V1.0.87__mycarlos_device_approval_code.sql");
    private static final String SECOND_REQUEST = "4a1b2c3d-5e6f-4a7b-8c9d-0e1f2a3b4c5d";
    private static final String THIRD_REQUEST = "5b2c3d4e-6f7a-4b8c-9d0e-1f2a3b4c5d6e";
    private static final String WRONG_CODES_OF = "SELECT wrong_attempts FROM mycarlos_device_approval_code WHERE request_id=?";
    private static final String REFUSED_AT_OF = "SELECT refused_at FROM mycarlos_device_approval_code WHERE request_id=?";

    private MockedStatic<LogAction> log;
    private final List<OscarLog> audited = new ArrayList<>();

    /** Builds the H2 schema and the code-sync suite's Spring context over it, in that suite's shared fields. */
    @BeforeAll
    static void start() throws Exception {
        String url = "jdbc:h2:mem:code_limit_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;NON_KEYWORDS=VALUE,KEY;DB_CLOSE_DELAY=-1";
        var h2 = new WithoutBinaryKeyword(url);
        try (var c = h2.getConnection(); var q = c.createStatement()) {
            q.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)");
            q.execute("INSERT INTO demographic (demographic_no) VALUES (1), (2)");
            q.execute("CREATE TABLE property (id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, name VARCHAR(255) NOT NULL DEFAULT '',"
                    + " value VARCHAR(2000) DEFAULT NULL, provider_no VARCHAR(6) DEFAULT '')");
            for (String file : SCHEMA) load(q, Files.readString(MIGRATIONS.resolve(file)));
        }
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source = h2;
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context =
                new AnnotationConfigApplicationContext(PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.TestContext.class);
        var data = PortalMyCarlosDeviceApprovalStateTestSupport.fixture();
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data = data;
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.scope = new Scope(data.path("clinic_id").asText(),
                data.path("recipient_id").asText(), data.path("public_portal_base_url").asText());
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.clinicKey = PortalMyCarlosDeviceApprovalStateTestSupport.privateKey(
                data.path("keys").path("clinic"), "FAKE_private_pkcs8_b64url", "EC");
    }

    /** Closes the context, drops the database and clears the shared fields. */
    @AfterAll
    static void close() {
        var context = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context;
        var source = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source;
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context = null;
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source = null;
        if (context != null) context.close();
        if (source != null) {
            try (var c = source.getConnection(); var q = c.createStatement()) {
                q.execute("DROP ALL OBJECTS");
            } catch (SQLException e) {
                throw new IllegalStateException("could not drop the in-memory H2 database", e);
            }
        }
    }

    /** Empty approval rows and the fixture's published clinic key, as in the code-sync suite; audit rows recorded. */
    @BeforeEach
    void reset() throws Exception {
        new PortalMyCarlosDeviceCodeSyncMariaIntegrationTest().reset();
        audited.clear();
        log = Mockito.mockStatic(LogAction.class);
        log.when(() -> LogAction.addLogSynchronous(ArgumentMatchers.any(OscarLog.class)))
                .thenAnswer(call -> audited.add(call.getArgument(0)));
    }

    @AfterEach
    void closeLog() {
        if (log != null) log.close();
        log = null;
    }

    @Test
    void shouldTurnAwayTheRightCode_whenWrongCodesForTheSamePatientReachTheLimit() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        String right = twoMoreCodesOut(job, portal, mail, 1);

        assertTurnedAway(submitRight(job, portal, mail, right));
    }

    @Test
    void shouldAcceptTheRightCode_whenTheSamePatientIsOneWrongCodeBelowTheLimit() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        String right = twoMoreCodesOut(job, portal, mail, 0);

        assertAccepted(submitRight(job, portal, mail, right));
    }

    @Test
    void shouldTurnAwayTheRightCode_whenOtherPatientsWrongCodesBringTheClinicToItsCap() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        // Patient 1 stays one below their own limit, so only the clinic-wide cap can turn the code away.
        String right = twoMoreCodesOut(job, portal, mail, 0);
        otherPatientsWrongCodes(clinicCap() - (PortalMyCarlosCodeGuessLimit.MAX_WRONG_CODES - 1));
        assertEquals(Integer.toString(clinicCap()), sql("SELECT SUM(wrong_attempts) FROM mycarlos_device_approval_code"));

        assertTurnedAway(submitRight(job, portal, mail, right));
    }

    @Test
    void shouldAcceptTheRightCode_whenTheClinicIsOneWrongCodeBelowItsCap() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        String right = twoMoreCodesOut(job, portal, mail, 0);
        otherPatientsWrongCodes(clinicCap() - PortalMyCarlosCodeGuessLimit.MAX_WRONG_CODES);
        assertEquals(Integer.toString(clinicCap() - 1), sql("SELECT SUM(wrong_attempts) FROM mycarlos_device_approval_code"));

        assertAccepted(submitRight(job, portal, mail, right));
    }

    /** The candidate device's right code, sent and settled. */
    private static CodeSyncResult submitRight(PortalMyCarlosStaffApprovalService job, FakePortal portal, FakeMail mail,
            String right) throws Exception {
        portal.send(UUID.fromString(SECOND_REQUEST), openChallengeFor("candidate"), right);
        later(30);
        return sync(job, mail);
    }

    private void assertTurnedAway(CodeSyncResult settled) throws Exception {
        // Counted as the second request's fifth wrong code, which also ends it; no device is accepted.
        assertEquals(0, settled.matched());
        assertEquals(1, settled.wrong());
        assertEquals(0, settled.accepted());
        assertEquals(5, wrongCodesOf(SECOND_REQUEST));
        assertNotNull(refusedAtOf(SECOND_REQUEST));
        assertEquals("0", sql("SELECT COUNT(*) FROM mycarlos_accepted_device"));
        // One row saying a right code was turned away, for this request only (no code, device or address in it).
        var limited = rightButLimited();
        assertEquals(1, limited.size());
        assertEquals(SECOND_REQUEST, limited.getFirst().getContentId());
        assertEquals(Integer.valueOf(1), limited.getFirst().getDemographicId());
    }

    private void assertAccepted(CodeSyncResult settled) throws Exception {
        assertEquals(1, settled.matched());
        assertEquals(0, settled.wrong());
        assertEquals(1, settled.accepted());
        assertEquals(4, wrongCodesOf(SECOND_REQUEST));
        assertNull(refusedAtOf(SECOND_REQUEST));
        assertEquals(keyId("candidate"), sql("SELECT device_key_id FROM mycarlos_accepted_device"));
        assertTrue(rightButLimited().isEmpty());
    }

    /**
     * The first device's request ends after five wrong codes; the candidate and rogue devices then both get codes
     * (five wrong is under the limit), and four wrong codes go to the candidate's and {@code thirdWrong} to the
     * rogue's, leaving the patient at {@code 9 + thirdWrong} wrong codes in the window.
     *
     * @return the candidate device's right code, still unused
     */
    private String twoMoreCodesOut(PortalMyCarlosStaffApprovalService job, FakePortal portal, FakeMail mail, int thirdWrong)
            throws Exception {
        sync(job, mail);
        UUID first = UUID.fromString(PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data.path("flows").path("first")
                .path("intent").path("claims").path("request_id").asText());
        String firstChallenge = openChallengeFor("first");
        for (int i = 0; i < PortalMyCarlosDeviceApprovalCode.MAX_WRONG; i++) {
            portal.send(first, firstChallenge, wrongFor(mail.sent.get(0)));
        }
        later(30);
        assertEquals(PortalMyCarlosDeviceApprovalCode.MAX_WRONG, sync(job, mail).wrong());
        assertNotNull(refusedAtOf(first.toString()));

        later(60);
        portal.laterIntents.add(newDeviceIntent("candidate", SECOND_REQUEST));
        portal.laterIntents.add(newDeviceIntent("rogue", THIRD_REQUEST));
        var issued = sync(job, mail);
        assertEquals(2, issued.challenged());
        assertEquals(3, mail.sent.size());
        // Emailed in the order the requests came: the candidate's code, then the rogue's.
        String candidateCode = mail.sent.get(1);
        String rogueCode = mail.sent.get(2);

        String candidateChallenge = openChallengeFor("candidate");
        for (int i = 0; i < PortalMyCarlosDeviceApprovalCode.MAX_WRONG - 1; i++) {
            portal.send(UUID.fromString(SECOND_REQUEST), candidateChallenge, wrongFor(candidateCode));
        }
        String rogueChallenge = openChallengeFor("rogue");
        for (int i = 0; i < thirdWrong; i++) {
            portal.send(UUID.fromString(THIRD_REQUEST), rogueChallenge, wrongFor(rogueCode));
        }
        later(30);
        assertEquals(PortalMyCarlosDeviceApprovalCode.MAX_WRONG - 1 + thirdWrong, sync(job, mail).wrong());
        assertEquals(PortalMyCarlosCodeGuessLimit.MAX_WRONG_CODES - 1 + thirdWrong,
                PortalMyCarlosDeviceApprovalCode.MAX_WRONG + wrongCodesOf(SECOND_REQUEST) + wrongCodesOf(THIRD_REQUEST));
        return candidateCode.replace(" ", "").substring(0, 6);
    }

    /** The clinic-wide cap the job reads (the default here: the test properties do not set it). */
    private static int clinicCap() {
        return PortalMyCarlosCodeGuessLimit.clinicCapFromCarlosProperties();
    }

    /**
     * Ended code requests of FAKE patient 2 in the window, {@code total} wrong codes in all: copies of patient 1's
     * first request (its challenge and its code, five wrong), with new ids, so every row is one the schema allows.
     * The last copy carries the remainder and is still open, as a code with fewer than five wrong is.
     */
    private static void otherPatientsWrongCodes(int total) throws Exception {
        assertTrue(total > 0);
        try (var c = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source.getConnection(); var q = c.createStatement()) {
            q.execute("CREATE LOCAL TEMPORARY TABLE seed_challenge AS SELECT * FROM mycarlos_device_approval_challenge"
                    + " WHERE challenge_id IN (SELECT challenge_id FROM mycarlos_device_approval_code WHERE refused_at IS NOT NULL)");
            q.execute("CREATE LOCAL TEMPORARY TABLE seed_code AS SELECT * FROM mycarlos_device_approval_code WHERE refused_at IS NOT NULL");
            assertEquals("1", one(c, "SELECT COUNT(*) FROM seed_code"));
            var random = new SecureRandom();
            for (int left = total; left > 0; left -= PortalMyCarlosDeviceApprovalCode.MAX_WRONG) {
                int wrong = Math.min(left, PortalMyCarlosDeviceApprovalCode.MAX_WRONG);
                byte[] challenge = new byte[32];
                random.nextBytes(challenge);
                byte[] request = PortalMyCarlosDeviceApprovalService.Jdbc.uuid(UUID.randomUUID());
                try (var s = c.prepareStatement("UPDATE seed_challenge SET challenge_id=?, request_id=?, demographic_no=2")) {
                    s.setBytes(1, challenge);
                    s.setBytes(2, request);
                    assertEquals(1, s.executeUpdate());
                }
                try (var s = c.prepareStatement("UPDATE seed_code SET challenge_id=?, request_id=?, wrong_attempts=?")) {
                    s.setBytes(1, challenge);
                    s.setBytes(2, request);
                    s.setInt(3, wrong);
                    assertEquals(1, s.executeUpdate());
                }
                q.executeUpdate("UPDATE seed_code SET refused_at=NULL WHERE wrong_attempts<5");
                assertEquals(1, q.executeUpdate("INSERT INTO mycarlos_device_approval_challenge SELECT * FROM seed_challenge"));
                assertEquals(1, q.executeUpdate("INSERT INTO mycarlos_device_approval_code SELECT * FROM seed_code"));
            }
            q.execute("DROP TABLE seed_challenge");
            q.execute("DROP TABLE seed_code");
        }
    }

    private static String one(Connection c, String query) throws SQLException {
        try (var q = c.prepareStatement(query); var r = q.executeQuery()) {
            assertTrue(r.next());
            return r.getString(1);
        }
    }

    private static CodeSyncResult sync(PortalMyCarlosStaffApprovalService job, FakeMail mail) {
        return job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
    }

    /** A six-digit code that is not the emailed one. */
    private static String wrongFor(String emailed) {
        return emailed.replace(" ", "").startsWith("000000") ? "000001" : "000000";
    }

    private List<OscarLog> rightButLimited() {
        String action = PortalJob.DEVICE_APPROVAL_SYNC.logAction(PortalMyCarlosCodeGuessLimit.AUDIT_RIGHT_BUT_LIMITED);
        return audited.stream().filter(row -> action.equals(row.getAction())).toList();
    }

    private static int wrongCodesOf(String requestId) throws Exception {
        return Integer.parseInt(String.valueOf(byRequest(WRONG_CODES_OF, requestId)));
    }

    private static Object refusedAtOf(String requestId) throws Exception {
        return byRequest(REFUSED_AT_OF, requestId);
    }

    private static Object byRequest(String query, String requestId) throws Exception {
        try (var c = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source.getConnection(); var q = c.prepareStatement(query)) {
            q.setBytes(1, PortalMyCarlosDeviceApprovalService.Jdbc.uuid(UUID.fromString(requestId)));
            try (var r = q.executeQuery()) {
                assertTrue(r.next(), "no code row for the request");
                Object value = r.getObject(1);
                assertFalse(r.next());
                return value;
            }
        }
    }

    private static String sql(String query) throws Exception {
        try (var c = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source.getConnection(); var q = c.prepareStatement(query);
                var r = q.executeQuery()) {
            if (!r.next()) return null;
            Object value = r.getObject(1);
            return value == null ? null : String.valueOf(value);
        }
    }

    private static void later(long seconds) {
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.NOW.addAndGet(seconds);
    }

    private static String keyId(String device) {
        return PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data.path("keys").path(device).path("device_key_id").asText();
    }

    private static String openChallengeFor(String device) throws Exception {
        try (var c = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source.getConnection();
                var q = c.prepareStatement("SELECT challenge_id FROM mycarlos_device_approval_challenge WHERE candidate_device_key_id=?"
                        + " AND consumed_at IS NULL AND cancelled_at IS NULL")) {
            q.setString(1, keyId(device));
            try (var r = q.executeQuery()) {
                assertTrue(r.next(), "no open challenge for " + device);
                String id = PortalMyCarlosDeviceApprovalCodec.base64(r.getBytes(1));
                assertFalse(r.next());
                return id;
            }
        }
    }

    /** A FAKE first-device request (no predecessor) for patient 1 from another of the fixture's FAKE devices, signed now. */
    private static String newDeviceIntent(String device, String requestId) throws Exception {
        var data = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data;
        long now = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.NOW.get();
        var claims = PortalMyCarlosDeviceApprovalStateTestSupport.claims(
                data.path("flows").path("first").path("intent").path("claims"));
        var key = data.path("keys").path(device);
        claims.put("candidate_device_key_id", key.path("device_key_id").asText());
        claims.put("candidate_ed25519_public_key", key.path("ed25519_public_key").asText());
        claims.put("candidate_x25519_public_key", key.path("x25519_public_key").asText());
        claims.put("request_id", requestId);
        claims.put("iat", now);
        claims.put("exp", now + 590);
        return PortalMyCarlosDeviceApprovalCrypto.sign(Kind.INTENT, claims, PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.scope,
                PortalMyCarlosDeviceApprovalStateTestSupport.privateKey(key, "FAKE_ed25519_private_pkcs8_b64url", "Ed25519"));
    }

    private static FakePortal portal() {
        var portal = new FakePortal();
        portal.intent = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data.path("flows").path("first").path("intent")
                .path("compact").asText();
        return portal;
    }

    private static Map<String, String> settingsMap() {
        return Map.of(
                PatientPortalSettings.BASE_URL_KEY, "https://localhost:8455",
                PatientPortalSettings.CLINIC_ID_KEY, PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.scope.clinicId(),
                PatientPortalSettings.SERVICE_TOKEN_KEY, "FAKE-service-token-only-00000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY,
                PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "FAKE-staff-key",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN);
    }

    private static PatientPortalService portalService() {
        var settings = PatientPortalSettings.fromProperties(settingsMap());
        return new PatientPortalService(settings, request -> {
            throw new AssertionError("no real HTTP in this test");
        }, PortalStaffAssertionSigner.from(settings.staffAssertionPrivateKey()), () -> true);
    }

    /** The code job over the H2 schema, wired as in the code-sync suite (its own copy: that one is private). */
    private static PortalMyCarlosStaffApprovalService service(FakePortal portal) {
        var context = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context;
        var data = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data;
        Scope scope = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.scope;
        var transactions = context.getBean(PortalMyCarlosDeviceApprovalTransactions.class);
        var factory = context.getBean(EntityManagerFactory.class);
        var settings = PatientPortalSettings.fromProperties(settingsMap());
        var current = PortalMyCarlosDeviceApprovalService.Current.fromValidated(settings, scope.canonicalPublicBase(), true, true);
        var security = mock(SecurityInfoManager.class);
        Mockito.when(security.hasPrivilege(ArgumentMatchers.any(), ArgumentMatchers.anyString(), ArgumentMatchers.anyString(),
                ArgumentMatchers.anyString())).thenReturn(true);
        Mockito.when(security.isAllowedAccessToPatientRecord(ArgumentMatchers.any(), ArgumentMatchers.anyInt())).thenReturn(true);
        var key = data.path("keys").path("clinic");
        var clinicKey = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.clinicKey;
        var signer = new PortalMyCarlosDeviceApprovalService.Signer() {
            public PortalMyCarlosDeviceApprovalService.SigningIdentity currentIdentity() {
                return new PortalMyCarlosDeviceApprovalService.SigningIdentity(key.path("kid").asText(), key.path("spki").asText());
            }
            public String sign(Kind kind, Map<String, Object> claims, Scope signedScope,
                    PortalMyCarlosDeviceApprovalService.SigningIdentity identity) {
                return PortalMyCarlosDeviceApprovalCrypto.sign(kind, claims, signedScope, clinicKey);
            }
        };
        var random = new SecureRandom();
        return new PortalMyCarlosStaffApprovalService(transactions, factory, security, context.getBean(PropertyDao.class),
                () -> current,
                (sourceAuthorization, transactional) -> new PortalMyCarlosDeviceApprovalService(transactions,
                        new PortalMyCarlosPatientBindingDao(factory), new PortalMyCarlosDeviceApprovalChallengeDao(factory),
                        new PortalMyCarlosAcceptedDeviceDao(factory), new PortalMyCarlosDeviceApprovalOutboxDao(factory),
                        security, transactional, sourceAuthorization, signer, () -> {
                            byte[] id = new byte[32];
                            random.nextBytes(id);
                            return new Bytes(id);
                        }, UUID::randomUUID, PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.CLOCK, audit -> {}),
                ignored -> new PortalMyCarlosApprovalClient(portal::call), PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.CLOCK);
    }

    /** Runs one migration's statements, with only what H2 cannot read rewritten (see the class comment). */
    // java:S8786: the only input is this repository's own migration files, so backtracking cost is not a risk.
    @SuppressWarnings("java:S8786")
    private static void load(java.sql.Statement q, String migration) throws SQLException {
        String text = migration.replaceAll("(?s)DELIMITER //.*?DELIMITER ;", "").replaceAll("(?m)^--.*$", "");
        for (String statement : text.split(";\\s*\\n")) {
            String ddl = statement.strip();
            if (ddl.isEmpty() || ddl.matches("(?is)INSERT INTO secObj.*")) continue;
            ddl = ddl.replaceAll("(?i)\\s+CHARACTER SET\\s+[a-z0-9_]+", "")
                    .replaceAll("(?i)DATE_ADD\\(\\s*([a-z_]+)\\s*,\\s*INTERVAL\\s+(\\d+)\\s+SECOND\\s*\\)", "DATEADD(SECOND, $2, $1)")
                    .replaceAll("(?i)\\bBOOLEAN\\b", "TINYINT")
                    .replaceAll("(?i)\\s+COLLATE[= ]\\s*[a-z0-9_]+", "")
                    .replaceAll("(?i)\\s+(DEFAULT\\s+)?CHARSET[= ]\\s*[a-z0-9_]+", "")
                    .replaceAll("(?i)\\s+ENGINE\\s*=\\s*[a-z]+", "");
            try {
                q.execute(ddl);
            } catch (SQLException taken) {
                var name = Pattern.compile("Constraint \"([a-z0-9_]+)\" already exists").matcher(String.valueOf(taken.getMessage()));
                var table = Pattern.compile("(?i)^CREATE TABLE\\s+(?:IF NOT EXISTS\\s+)?([a-z0-9_]+)").matcher(ddl);
                if (!name.find() || !table.find()) throw taken;
                q.execute(ddl.replaceAll("\\b" + name.group(1) + "\\b", table.group(1) + "_" + name.group(1)));
            }
        }
    }

    /**
     * H2 connections that make two spellings in the SQL they prepare H2's, and change nothing else: MariaDB's
     * {@code BINARY} keyword is removed, and its null-safe {@code <=>} becomes the standard
     * {@code IS NOT DISTINCT FROM}, which means the same.
     */
    static final class WithoutBinaryKeyword extends DriverManagerDataSource {
        WithoutBinaryKeyword(String url) {
            super(url);
        }

        @Override
        protected Connection getConnectionFromDriver(Properties properties) throws SQLException {
            Connection target = super.getConnectionFromDriver(properties);
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[] {Connection.class},
                    (proxy, method, args) -> {
                        if (method.getName().equals("prepareStatement") && args != null && args[0] instanceof String text) {
                            args = args.clone();
                            args[0] = text.replaceAll("\\bBINARY\\s+(?!\\()", "").replace("<=>", " IS NOT DISTINCT FROM ");
                        }
                        try {
                            return method.invoke(target, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }
    }
}
