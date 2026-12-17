/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Kind;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Scope;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.FakeMail;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.FakePortal;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import jakarta.persistence.EntityManagerFactory;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * Re-enrolment (issue #6475 item 7.4) against a real MariaDB schema: a patient whose only device was removed gets
 * a new one by emailed code on the same binding, and the two SQL reads that decide it run for real
 * ({@link PortalMyCarlosReenrolmentDao#currentKeyIdsForUpdate}, with its {@code FOR UPDATE}, and the 30-day
 * {@link PortalMyCarlosReenrolmentDao#codeReenrolmentsSince} join).
 *
 * <p>It shares the owned scratch schema, the Spring context and the FAKE portal and mail of
 * {@link PortalMyCarlosDeviceCodeSyncMariaIntegrationTest}, and like it is skipped unless
 * {@code -Dmycarlos.code.test.credentials} names that schema's credentials (CI does not set it). Both classes
 * empty the same tables, so this one runs alone. Every patient, address and key is FAKE.
 *
 * @since 2026-12-03
 */
@Tag("integration")
@Isolated
// One instance per class, so start() and close() are instance methods that the H2 subclass overrides: JUnit runs
// a superclass's static @BeforeAll even when a subclass declares one with the same signature.
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PortalMyCarlosReenrolmentMariaIntegrationTest {
    private static final Calendar UTC = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
    private static final String SECOND_REQUEST = "8b3f4e5d-6c7b-4a8a-9f9e-2d3c4b5a6f7e";
    private static final String THIRD_REQUEST = "9c4a5f6e-7d8c-4b9b-8a0f-3e4d5c6b7a8f";
    private static final String FOURTH_REQUEST = "0d5b6a7f-8e9d-4cac-9b1a-4f5e6d7c8b9a";

    @BeforeAll void start() throws Exception {
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.start();
    }

    @AfterAll void close() {
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.close();
    }

    /** These cases are a clinic that allowed code-only re-enrolment; the default is the test that turns it off. */
    private org.mockito.MockedStatic<PatientPortalSettings> codeOnly;

    /** The audit rows the code job and the staff approval write through {@link LogAction#addLogSynchronous}. */
    private final List<OscarLog> audited = new ArrayList<>();
    private org.mockito.MockedStatic<LogAction> log;

    @BeforeEach void reset() throws Exception {
        new PortalMyCarlosDeviceCodeSyncMariaIntegrationTest().reset();
        allowCodeOnly("true");
        audited.clear();
        log = org.mockito.Mockito.mockStatic(LogAction.class);
        log.when(() -> LogAction.addLogSynchronous(org.mockito.ArgumentMatchers.any(OscarLog.class)))
                .thenAnswer(call -> audited.add(call.getArgument(0)));
    }

    /** The one {@code @AfterEach}, as the analyzer asks: the audit mock is closed even if closing the setting fails. */
    @AfterEach void closeMocks() {
        try {
            closeSetting();
        } finally {
            if (log != null) log.close();
            log = null;
        }
    }

    private void closeSetting() {
        if (codeOnly != null) codeOnly.close();
        codeOnly = null;
    }

    /** The audit rows of one event of the device approval job, in the order they were written. */
    private List<OscarLog> auditedAs(String event) {
        String action = PortalJob.DEVICE_APPROVAL_SYNC.logAction(event);
        return audited.stream().filter(row -> action.equals(row.getAction())).toList();
    }

    /** A FAKE staff login with every right (the service's security mock grants them). */
    private static io.github.carlos_emr.carlos.utility.LoggedInInfo staffInfo() {
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        var identity = new io.github.carlos_emr.carlos.commn.model.Security();
        identity.setSecurityNo(7);
        return new io.github.carlos_emr.carlos.utility.LoggedInInfo(null, null, provider, identity, java.util.Locale.ENGLISH);
    }

    /** A re-enrolment whose emailed code matched under the staff step: what staff see on the patient's Portal page. */
    private record Waiting(FakePortal portal, PortalMyCarlosStaffApprovalService job, String challengeId, String hash,
            String fingerprint) {}

    /**
     * The first device accepted by code and then removed, a new phone asked for, its code emailed and typed
     * right. By default that is not enough: it waits for staff on the existing binding.
     */
    private Waiting reenrolmentWaitingForStaff() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        acceptByCode(job, portal, mail, firstRequest(), "first");
        allowCodeOnly(null);
        removeCurrentDevices();
        later(60);
        portal.laterIntents.add(newDeviceIntent("candidate", THIRD_REQUEST));
        assertEquals(1, job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail).emailed());
        portal.send(UUID.fromString(THIRD_REQUEST), openChallengeFor("candidate"),
                mail.sent.getLast().replace(" ", "").substring(0, 6));
        later(30);
        assertEquals(0, job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail).accepted());
        var pending = job.read(staffInfo(), 1).pending();
        assertEquals(1, pending.size());
        return new Waiting(portal, job, pending.getFirst().challengeId(), pending.getFirst().challengeSha256(),
                HexFormat.of().formatHex(PortalMyCarlosDeviceApprovalCodec.exact32(keyId("candidate"))));
    }

    /** Answers mycarlos.reenrolment.allow_code_only with {@code value} on this thread; other settings read as usual. */
    private void allowCodeOnly(String value) {
        closeSetting();
        codeOnly = org.mockito.Mockito.mockStatic(PatientPortalSettings.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        codeOnly.when(() -> PatientPortalSettings.rawProperty(PortalMyCarlosReenrolmentLimit.ALLOW_CODE_ONLY_PROPERTY))
                .thenReturn(value);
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

    /** The code job over the real schema, wired as in the code-sync test (its own copy: that one is private). */
    static PortalMyCarlosStaffApprovalService service(FakePortal portal) {
        var context = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context;
        var data = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data;
        Scope scope = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.scope;
        var transactions = context.getBean(PortalMyCarlosDeviceApprovalTransactions.class);
        var factory = context.getBean(EntityManagerFactory.class);
        var settings = PatientPortalSettings.fromProperties(settingsMap());
        var current = PortalMyCarlosDeviceApprovalService.Current.fromValidated(settings, scope.canonicalPublicBase(), true, true);
        var security = mock(SecurityInfoManager.class);
        org.mockito.Mockito.when(security.hasPrivilege(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString())).thenReturn(true);
        org.mockito.Mockito.when(security.isAllowedAccessToPatientRecord(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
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

    static PatientPortalService portalService() {
        var settings = PatientPortalSettings.fromProperties(settingsMap());
        return new PatientPortalService(settings, request -> {
            throw new AssertionError("no real HTTP in this test");
        }, PortalStaffAssertionSigner.from(settings.staffAssertionPrivateKey()), () -> true);
    }

    static FakePortal portal() {
        var portal = new FakePortal();
        portal.intent = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data.path("flows").path("first").path("intent")
                .path("compact").asText();
        return portal;
    }

    static long now() {
        return PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.NOW.get();
    }

    static void later(long seconds) {
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.NOW.addAndGet(seconds);
    }

    static String sql(String query) throws Exception {
        try (var c = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source.getConnection(); var q = c.createStatement();
                var r = q.executeQuery(query)) {
            if (!r.next()) return null;
            Object value = r.getObject(1);
            return value == null ? null : String.valueOf(value);
        }
    }

    static String keyId(String device) {
        return PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data.path("keys").path(device).path("device_key_id").asText();
    }

    /** A FAKE first-device request (no predecessor) for patient 1 from another of the fixture's FAKE devices, signed now. */
    static String newDeviceIntent(String device, String requestId) throws Exception {
        var data = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data;
        var claims = PortalMyCarlosDeviceApprovalStateTestSupport.claims(
                data.path("flows").path("first").path("intent").path("claims"));
        var key = data.path("keys").path(device);
        claims.put("candidate_device_key_id", key.path("device_key_id").asText());
        claims.put("candidate_ed25519_public_key", key.path("ed25519_public_key").asText());
        claims.put("candidate_x25519_public_key", key.path("x25519_public_key").asText());
        claims.put("request_id", requestId);
        claims.put("iat", now());
        claims.put("exp", now() + 590);
        return PortalMyCarlosDeviceApprovalCrypto.sign(Kind.INTENT, claims, PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.scope,
                PortalMyCarlosDeviceApprovalStateTestSupport.privateKey(key, "FAKE_ed25519_private_pkcs8_b64url", "Ed25519"));
    }

    /** Marks every current device removed by FAKE staff, leaving the row as the staff removal path does. */
    static void removeCurrentDevices() throws Exception {
        removeDevices(null);
    }

    /**
     * Marks current devices removed by FAKE staff: the one with this device key id, or every one when it is null.
     * Each row gets its own random removal id (unique in the schema), bound as a parameter so the same SQL runs on
     * MariaDB and H2.
     */
    static void removeDevices(String deviceKeyId) throws Exception {
        var ids = new java.util.ArrayList<Long>();
        try (var c = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source.getConnection();
                var q = c.prepareStatement("SELECT id FROM mycarlos_accepted_device WHERE removed_at IS NULL AND (? IS NULL OR device_key_id=?)")) {
            q.setString(1, deviceKeyId);
            q.setString(2, deviceKeyId);
            try (var r = q.executeQuery()) {
                while (r.next()) ids.add(r.getLong(1));
            }
        }
        assertFalse(ids.isEmpty(), "no current device to remove");
        for (long id : ids) {
            // A version 4 UUID, as the staff removal path writes: the staff panel's history read refuses any other
            // 16 bytes, and these tests read that panel after the removal.
            var removalId = UUID.randomUUID();
            byte[] removal = java.nio.ByteBuffer.allocate(16).putLong(removalId.getMostSignificantBits())
                    .putLong(removalId.getLeastSignificantBits()).array();
            try (var c = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source.getConnection();
                    var q = c.prepareStatement("UPDATE mycarlos_accepted_device SET removed_at=?, removal_id=?, removal_reason='staff', removed_by_provider_no='999998', version=version+1 WHERE id=? AND removed_at IS NULL")) {
                q.setTimestamp(1, Timestamp.from(Instant.ofEpochSecond(now())), UTC);
                q.setBytes(2, removal);
                q.setLong(3, id);
                assertEquals(1, q.executeUpdate());
            }
        }
    }

    /** The one open challenge for the device with this FAKE key, base64url. */
    static String openChallengeFor(String device) throws Exception {
        try (var c = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source.getConnection();
                var q = c.prepareStatement("SELECT challenge_id FROM mycarlos_device_approval_challenge WHERE BINARY candidate_device_key_id=BINARY ? AND consumed_at IS NULL AND cancelled_at IS NULL")) {
            q.setString(1, keyId(device));
            try (var r = q.executeQuery()) {
                assertTrue(r.next(), "no open challenge for " + device);
                String id = PortalMyCarlosDeviceApprovalCodec.base64(r.getBytes(1));
                assertFalse(r.next());
                return id;
            }
        }
    }

    /** How many challenges were made for the device with this FAKE key. */
    static long challengesFor(String device) throws Exception {
        try (var c = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source.getConnection();
                var q = c.prepareStatement("SELECT COUNT(*) FROM mycarlos_device_approval_challenge WHERE BINARY candidate_device_key_id=BINARY ?")) {
            q.setString(1, keyId(device));
            try (var r = q.executeQuery()) {
                assertTrue(r.next());
                return r.getLong(1);
            }
        }
    }

    /** Runs a re-enrolment read as the service does: inside the approval-owned transaction. */
    static <T> T inApprovalTransaction(Function<PortalMyCarlosReenrolmentDao, T> read) {
        var context = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context;
        var dao = new PortalMyCarlosReenrolmentDao(context.getBean(EntityManagerFactory.class));
        return context.getBean(PortalMyCarlosDeviceApprovalTransactions.class).withApprovalState(() -> read.apply(dao));
    }

    /** Emails and accepts by code the device that last asked; the code is the last one emailed. */
    static void acceptByCode(PortalMyCarlosStaffApprovalService job, FakePortal portal, FakeMail mail, UUID request,
            String device) throws Exception {
        portal.send(request, openChallengeFor(device), mail.sent.getLast().replace(" ", "").substring(0, 6));
        later(30);
        assertEquals(1, job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail).accepted());
    }

    static UUID firstRequest() {
        return UUID.fromString(PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data.path("flows").path("first").path("intent")
                .path("claims").path("request_id").asText());
    }

    @Test
    void shouldReenrolByCodeOnTheSameBinding_afterTheOnlyDeviceWasRemoved() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        acceptByCode(job, portal, mail, firstRequest(), "first");
        String binding = sql("SELECT id FROM mycarlos_patient_binding");
        String root = sql("SELECT root_device_key_id FROM mycarlos_patient_binding");
        assertEquals(keyId("first"), root);

        // While the first device can still receive, a new phone with no predecessor gets no challenge.
        later(60);
        portal.laterIntents.add(newDeviceIntent("candidate", SECOND_REQUEST));
        assertEquals(0, job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail).challenged());
        assertEquals(0, challengesFor("candidate"));
        assertEquals(List.of(keyId("first")), inApprovalTransaction(dao -> dao.currentKeyIdsForUpdate(Long.parseLong(binding))));

        // The first device is removed; the same phone asks again and is offered a code on the existing binding.
        removeCurrentDevices();
        assertEquals(List.of(), inApprovalTransaction(dao -> dao.currentKeyIdsForUpdate(Long.parseLong(binding))));
        later(60);
        portal.laterIntents.add(newDeviceIntent("candidate", THIRD_REQUEST));
        var run = job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        assertEquals(1, run.challenged());
        assertEquals(1, run.emailed());
        assertEquals(2, mail.sent.size());
        assertEquals(binding, sql("SELECT binding_id FROM mycarlos_device_approval_challenge WHERE consumed_at IS NULL AND cancelled_at IS NULL"));
        assertEquals("code", sql("SELECT approval_kind FROM mycarlos_device_approval_challenge WHERE consumed_at IS NULL AND cancelled_at IS NULL"));

        acceptByCode(job, portal, mail, UUID.fromString(THIRD_REQUEST), "candidate");
        assertEquals("1", sql("SELECT COUNT(*) FROM mycarlos_patient_binding"));
        assertEquals(root, sql("SELECT root_device_key_id FROM mycarlos_patient_binding"));
        assertEquals("2", sql("SELECT COUNT(*) FROM mycarlos_accepted_device"));
        assertEquals(List.of(keyId("candidate")), inApprovalTransaction(dao -> dao.currentKeyIdsForUpdate(Long.parseLong(binding))));
        assertEquals("accepted", portal.decisions.getLast().path("status").asText());

        // The 30-day count sees the re-enrolment, not the binding's first (root) device, and nothing after now.
        String clinic = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.scope.clinicId();
        Instant start = Instant.ofEpochSecond(now()).minus(PortalMyCarlosReenrolmentLimit.WINDOW);
        // Typed locals: the generic helper boxes the DAO's long, which makes assertEquals(long, Long) ambiguous.
        long inWindow = inApprovalTransaction(dao -> dao.codeReenrolmentsSince(clinic, 1, start));
        long afterNow = inApprovalTransaction(dao -> dao.codeReenrolmentsSince(clinic, 1, Instant.ofEpochSecond(now())));
        long otherPatient = inApprovalTransaction(dao -> dao.codeReenrolmentsSince(clinic, 2, start));
        assertEquals(1L, inWindow);
        assertEquals(0L, afterNow);
        assertEquals(0L, otherPatient);
    }

    @Test
    void shouldLeaveAMatchedReenrolmentCodeForStaff_byDefault() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        acceptByCode(job, portal, mail, firstRequest(), "first");
        allowCodeOnly(null);

        removeCurrentDevices();
        later(60);
        portal.laterIntents.add(newDeviceIntent("candidate", THIRD_REQUEST));
        assertEquals(1, job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail).emailed());
        // The first device's code kept the clinic's policy; the re-enrolment's needs staff too.
        assertEquals("code_and_staff", sql("SELECT c.policy FROM mycarlos_device_approval_code c"
                + " JOIN mycarlos_device_approval_challenge h ON h.challenge_id = c.challenge_id"
                + " WHERE h.consumed_at IS NULL AND h.cancelled_at IS NULL"));

        portal.send(UUID.fromString(THIRD_REQUEST), openChallengeFor("candidate"), mail.sent.getLast().replace(" ", "").substring(0, 6));
        later(30);
        assertEquals(0, job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail).accepted());
        assertEquals("1", sql("SELECT COUNT(*) FROM mycarlos_accepted_device"));
        assertNotNull(sql("SELECT matched_at FROM mycarlos_device_approval_code c"
                + " JOIN mycarlos_device_approval_challenge h ON h.challenge_id = c.challenge_id"
                + " WHERE h.consumed_at IS NULL AND h.cancelled_at IS NULL"));
    }

    @Test
    void shouldLeaveASecondCodeReenrolmentForStaff_untilThirtyDaysHavePassed() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        acceptByCode(job, portal, mail, firstRequest(), "first");
        removeCurrentDevices();
        later(60);
        portal.laterIntents.add(newDeviceIntent("candidate", SECOND_REQUEST));
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        acceptByCode(job, portal, mail, UUID.fromString(SECOND_REQUEST), "candidate");
        assertEquals(List.of(), auditedAs(PortalMyCarlosReenrolmentLimit.AUDIT_LIMITED));

        // Lost again within the month: the next phone is left for staff, with no email and no challenge.
        removeCurrentDevices();
        later(60);
        int emailed = mail.sent.size();
        portal.laterIntents.add(newDeviceIntent("rogue", THIRD_REQUEST));
        try (var capture = LogCapture.forLogger(PortalMyCarlosStaffApprovalService.class)) {
            var run = job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
            assertEquals(0, run.challenged());
            assertTrue(capture.messages().contains("myCarlos device approval goes to staff: " + PortalMyCarlosReenrolmentLimit.REASON),
                    String.valueOf(capture.messages()));
        }
        assertEquals(emailed, mail.sent.size());
        assertEquals(0, challengesFor("rogue"));
        // The limit leaves one audit row for the request it turned away: the system provider, the patient and the
        // portal's request sequence number (the rogue request is the third one the portal listed), nothing else.
        var limited = auditedAs(PortalMyCarlosReenrolmentLimit.AUDIT_LIMITED);
        assertEquals(1, limited.size());
        assertEquals("-1", limited.getFirst().getProviderNo());
        assertEquals(1, limited.getFirst().getDemographicId());
        assertEquals("3", limited.getFirst().getContentId());

        // Past 30 days from the re-enrolment, a new request is offered a code again.
        later(PortalMyCarlosReenrolmentLimit.WINDOW.getSeconds() + 1);
        portal.laterIntents.add(newDeviceIntent("predecessor", FOURTH_REQUEST));
        var run = job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        assertEquals(1, run.challenged());
        assertEquals(emailed + 1, mail.sent.size());
        assertEquals(1, challengesFor("predecessor"));
        // A request the limit no longer turns away adds no row.
        assertEquals(1, auditedAs(PortalMyCarlosReenrolmentLimit.AUDIT_LIMITED).size());
    }

    @Test
    void shouldAuditACodeReenrolmentOnce_asReenrolledAndNotAsAccepted() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        acceptByCode(job, portal, mail, firstRequest(), "first");
        // The binding's first device is an ordinary acceptance.
        assertEquals(1, auditedAs("code.accepted").size());
        assertEquals(firstRequest().toString(), auditedAs("code.accepted").getFirst().getContentId());
        assertEquals(List.of(), auditedAs(PortalMyCarlosReenrolmentLimit.AUDIT_REENROLLED));

        removeCurrentDevices();
        later(60);
        portal.laterIntents.add(newDeviceIntent("candidate", THIRD_REQUEST));
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        acceptByCode(job, portal, mail, UUID.fromString(THIRD_REQUEST), "candidate");

        // The replacement has its own row, with the request and the patient, and the first device's row is as it was.
        var reenrolled = auditedAs(PortalMyCarlosReenrolmentLimit.AUDIT_REENROLLED);
        assertEquals(1, reenrolled.size());
        assertEquals("-1", reenrolled.getFirst().getProviderNo());
        assertEquals(THIRD_REQUEST, reenrolled.getFirst().getContentId());
        assertEquals(1, reenrolled.getFirst().getDemographicId());
        assertEquals(1, auditedAs("code.accepted").size());

        // Another pass over a request that was already accepted writes nothing more.
        later(30);
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        assertEquals(1, auditedAs(PortalMyCarlosReenrolmentLimit.AUDIT_REENROLLED).size());
        assertEquals(1, auditedAs("code.accepted").size());
    }

    @Test
    void shouldAuditAStaffReenrolmentOnce_withTheApprovingProvider() throws Exception {
        var waiting = reenrolmentWaitingForStaff();
        // Waiting for staff leaves no re-enrolment row yet.
        assertEquals(List.of(), auditedAs(PortalMyCarlosReenrolmentLimit.AUDIT_STAFF_REENROLLED));
        int decisions = waiting.portal().decisions.size();
        var decisionsWhenAudited = new ArrayList<Integer>();
        String staffAction = PortalJob.DEVICE_APPROVAL_SYNC.logAction(PortalMyCarlosReenrolmentLimit.AUDIT_STAFF_REENROLLED);
        log.when(() -> LogAction.addLogSynchronous(org.mockito.ArgumentMatchers.any(OscarLog.class))).thenAnswer(call -> {
            OscarLog row = call.getArgument(0);
            if (staffAction.equals(row.getAction())) decisionsWhenAudited.add(waiting.portal().decisions.size());
            return audited.add(row);
        });

        waiting.job().approveFirst(staffInfo(), 1, waiting.challengeId(), waiting.hash(), waiting.fingerprint(),
                portalService());

        // The decision had already reached the portal when the row was written.
        assertEquals(List.of(decisions + 1), decisionsWhenAudited);
        assertEquals("2", sql("SELECT COUNT(*) FROM mycarlos_accepted_device"));
        var rows = auditedAs(PortalMyCarlosReenrolmentLimit.AUDIT_STAFF_REENROLLED);
        assertEquals(1, rows.size());
        assertEquals("999998", rows.getFirst().getProviderNo());
        assertEquals(THIRD_REQUEST, rows.getFirst().getContentId());
        assertEquals(1, rows.getFirst().getDemographicId());
        assertEquals("staff: in-person device comparison", rows.getFirst().getContent());
        // The code route's row is not written for the staff route's acceptance.
        assertEquals(List.of(), auditedAs(PortalMyCarlosReenrolmentLimit.AUDIT_REENROLLED));
        assertEquals(decisions + 1, waiting.portal().decisions.size());
        assertEquals("accepted", waiting.portal().decisions.getLast().path("status").asText());
    }

    @Test
    void shouldPublishTheDecision_whenTheStaffReenrolmentAuditCannotBeWritten() throws Exception {
        var waiting = reenrolmentWaitingForStaff();
        int decisions = waiting.portal().decisions.size();
        String staffAction = PortalJob.DEVICE_APPROVAL_SYNC.logAction(PortalMyCarlosReenrolmentLimit.AUDIT_STAFF_REENROLLED);
        log.when(() -> LogAction.addLogSynchronous(org.mockito.ArgumentMatchers.any(OscarLog.class))).thenAnswer(call -> {
            OscarLog row = call.getArgument(0);
            if (staffAction.equals(row.getAction())) throw new IllegalStateException("FAKE log store is down");
            return audited.add(row);
        });

        try (var capture = LogCapture.forLogger(PortalMyCarlosStaffApprovalService.class)) {
            assertDoesNotThrow(() -> waiting.job().approveFirst(staffInfo(), 1, waiting.challengeId(), waiting.hash(),
                    waiting.fingerprint(), portalService()));
            // Fixed text and the class only: the failure's own message is not logged.
            assertTrue(capture.messages().contains("myCarlos staff re-enrolment audit row was not written;"
                    + " exceptionClass=java.lang.IllegalStateException"), String.valueOf(capture.messages()));
            assertTrue(capture.messages().stream().noneMatch(message -> message.contains("FAKE log store")));
        }

        // The acceptance committed and the patient's app got its answer, though no audit row was written.
        assertEquals("2", sql("SELECT COUNT(*) FROM mycarlos_accepted_device"));
        assertEquals(decisions + 1, waiting.portal().decisions.size());
        assertEquals("accepted", waiting.portal().decisions.getLast().path("status").asText());
        assertEquals(List.of(), auditedAs(PortalMyCarlosReenrolmentLimit.AUDIT_STAFF_REENROLLED));
    }
}
