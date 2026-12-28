/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart;

import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.OctetSequenceKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartIdTokenIssuer;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuthorization;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartClientEntryException;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * SMART signing keys and applications in a real database: how long a replaced key stays trusted, and what
 * withdrawing a key or switching an application off leaves behind.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@DisplayName("SMART administration service")
class SmartAdminServiceIntegrationTest {

    private static final Instant START = Instant.parse("2026-12-24T12:00:00Z");
    private static final String BASE = "https://emr.example.test/carlos/fhir/r4";
    private static final String SECRET = "FAKE-secret-0123456789";
    private static final String ADDRESS = "https://partner.example.test/callback";
    private static final String SCOPES = "launch offline_access patient/Patient.rs patient/ServiceRequest.rs";

    private final SmartKeyEnvelopeService envelopes =
            new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES"));
    private final LoggedInInfo administrator = new LoggedInInfo();
    private Instant now = START;
    private SessionFactory factory;
    private Session session;
    private SmartSigningKeyDao keys;
    private SmartClientDao clients;
    private final SmartAuthorizationDao authorizations = new SmartAuthorizationDao();
    private final SmartAuditService audit = mock(SmartAuditService.class);
    private SmartAdminService service;

    @BeforeEach
    void setUp() {
        factory = new Configuration().addAnnotatedClass(SmartSigningKey.class).addAnnotatedClass(SmartClient.class)
                .addAnnotatedClass(SmartAuthorization.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:smartAdmin;MODE=MySQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
        session = factory.openSession();
        session.beginTransaction();
        keys = new SmartSigningKeyDao();
        clients = new SmartClientDao();
        ReflectionTestUtils.setField(keys, "entityManager", session);
        ReflectionTestUtils.setField(clients, "entityManager", session);
        ReflectionTestUtils.setField(authorizations, "entityManager", session);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), any(), isNull())).thenReturn(true);
        administrator.setLoggedInProvider(new Provider("999998"));
        InstantSource time = () -> now;
        SmartFeatureAvailability ontario = new SmartFeatureAvailability(() -> "ON");
        service = new SmartAdminService(
                configuration(),
                clients, keys, envelopes, null, security, audit, time.withZone(ZoneOffset.UTC));
        service.setRevocationCollaborator(new SmartGrantRevocationCollaborator(ontario, authorizations, mock(SmartLaunchContextDao.class),
                        time.withZone(ZoneOffset.UTC)));
    }

    @AfterEach
    void tearDown() {
        session.getTransaction().rollback();
        session.close();
        factory.close();
    }

    @Test
    void shouldKeepPublishedKeys_whenAKeyIdentifierIsInvalid() {
        String kid = rotate();
        assertThatThrownBy(() -> service.deactivateSigningKey(administrator, "invalid key id"))
                .isInstanceOf(SmartProtocolException.class).hasMessage("Invalid signing key id");
        assertThat(service.listActiveSigningKeys(administrator)).extracting(SmartSigningKey::getKid).containsExactly(kid);
    }

    @Test
    @DisplayName("should keep the chosen key when a delayed initial key arrives after rotation")
    void shouldKeepRotatedKey_whenInitialKeyArrivesLate() throws Exception {
        assertThat(service.idTokenSigningAlgorithm()).containsExactly(SmartKeyEnvelopeService.DEFAULT_SIGNING_ALGORITHM);
        SmartSigningKey pending = service.generateFirstSigningKey("999998");
        String inUse = rotate();

        service.storeFirstSigningKey(pending);
        after(Duration.ofSeconds(1));

        assertThat(keys.findByKid(pending.getKid())).isEmpty();
        assertThat(service.listActiveSigningKeys(administrator)).extracting(SmartSigningKey::getKid).containsExactly(inUse);
        assertThat(service.idTokenSigningAlgorithm()).containsExactly("ES384");
        assertThat(signedWith()).isEqualTo(inUse);
    }

    @Test
    @DisplayName("should publish a replaced key only until the last token signed with it has expired")
    void shouldStopPublishingReplacedKey_whenItsTokensHaveExpired() throws Exception {
        String first = rotate();
        after(Duration.ofDays(30));
        String second = rotate();

        assertThat(published()).as("right after the change").containsExactly(second, first);
        assertThat(signedWith()).isEqualTo(second);
        after(Duration.ofMinutes(60));
        assertThat(published()).as("while a token of one hour can still be valid").containsExactly(second, first);
        after(Duration.ofMinutes(6));
        assertThat(published()).containsExactly(second);
        after(Duration.ofDays(400));
        assertThat(published()).as("the key in use, however old it is").containsExactly(second);
    }

    @Test
    void shouldKeepRotatedKey_whenDeactivationIdIsInvalid() {
        String active = rotate();
        for (String invalid : List.of(" ", "bad id", "a".repeat(65))) {
            assertThatThrownBy(() -> service.deactivateSigningKey(administrator, invalid))
                    .isInstanceOfSatisfying(SmartProtocolException.class, error -> assertThat(error.getHttpStatus()).isEqualTo(400))
                    .hasMessage("Invalid signing key id");
        }
        assertThat(service.listActiveSigningKeys(administrator)).extracting(SmartSigningKey::getKid).containsExactly(active);
    }

    @Test
    void shouldRejectInvalidInlineKeySets_beforeStoringAClient() {
        for (String json : List.of("{", "{\"keys\":[]}", "x".repeat(256 * 1024 + 1))) {
            assertThatThrownBy(() -> service.registerClient(administrator, "FAKE-client", "FAKE App",
                    SmartClient.AUTH_PRIVATE_KEY_JWT, null, null, json, List.of(ADDRESS), SCOPES))
                    .isInstanceOfSatisfying(SmartProtocolException.class, error -> assertThat(error.getHttpStatus()).isEqualTo(400));
        }
        assertThat(clients.findByClientId("FAKE-client")).isEmpty();
    }

    @Test
    @DisplayName("should stop publishing keys that were replaced before CARLOS noted when")
    void shouldStopPublishingOldKeys_withoutRetirementDate() throws Exception {
        String oldest = store(START.minus(Duration.ofDays(9)));
        String replacedNow = store(START.minus(Duration.ofDays(5)));
        String inUse = store(START.minus(Duration.ofMinutes(10)));

        assertThat(published()).contains(inUse, replacedNow).doesNotContain(oldest);
        assertThat(signedWith()).isEqualTo(inUse);
        after(Duration.ofHours(1));
        assertThat(published()).containsExactly(inUse);
    }

    @Test
    @DisplayName("should not publish a key longer again because the key in use is replaced after it")
    void shouldKeepEarlierReplacementDates_whenKeyInUseIsReplaced() throws Exception {
        checkEarlierReplacementDates(false);
    }

    @Test
    @DisplayName("should not publish a key longer again because the key in use is withdrawn after it")
    void shouldKeepEarlierReplacementDates_whenKeyInUseIsWithdrawn() throws Exception {
        checkEarlierReplacementDates(true);
    }

    private void checkEarlierReplacementDates(boolean withdrawn) throws Exception {
        String longReplaced = store(START.minus(Duration.ofDays(9)));
        String justReplaced = store(START.minus(Duration.ofDays(5)));
        String inUse = store(START.minus(Duration.ofMinutes(30)));
        assertThat(published()).as("before the change").containsExactly(inUse, justReplaced);

        if (withdrawn) {
            service.withdrawSigningKey(administrator, inUse);
        } else {
            rotate();
        }

        after(Duration.ofMinutes(1));
        List<String> stillTrusted = withdrawn ? List.of(signedWith()) : List.of(signedWith(), inUse);
        assertThat(published()).as("after the change").doesNotContain(longReplaced)
                .containsAll(stillTrusted).contains(justReplaced).hasSize(stillTrusted.size() + 1);
        after(Duration.ofMinutes(35));
        assertThat(published()).as("66 minutes after the second key was replaced")
                .containsExactlyElementsOf(stillTrusted);
        assertThat(keys.findByKid(longReplaced).orElseThrow().getRetiredAt())
                .isEqualTo(START.minus(Duration.ofDays(5)));
    }

    @Test
    @DisplayName("should keep publishing the key in use when a newer key was replaced before it")
    void shouldKeepPublishingKeyInUse_whenNewerKeyIsReplaced() throws Exception {
        String inUse = store(START);
        String newer = store(START.plusMillis(4));
        keys.findByKid(newer).orElseThrow().setRetiredAt(START.plusMillis(9));
        after(Duration.ofMinutes(1));
        assertThat(signedWith()).isEqualTo(inUse);

        after(Duration.ofDays(2));

        assertThat(published()).containsExactly(inUse);
    }

    @Test
    @DisplayName("should trust a withdrawn key no longer and sign with a new one at once")
    void shouldReplaceKeyAtOnce_whenKeyInUseIsWithdrawn() throws Exception {
        String old = store(START.minus(Duration.ofDays(5)));
        String leaked = store(START.minus(Duration.ofDays(1)));

        service.withdrawSigningKey(administrator, leaked);

        String replacement = signedWith();
        assertThat(replacement).isNotIn(old, leaked);
        assertThat(published()).contains(replacement).doesNotContain(leaked);
        SmartSigningKey withdrawn = keys.findByKid(leaked).orElseThrow();
        session.refresh(withdrawn);
        assertThat(withdrawn.isActive()).isFalse();
        assertThat(withdrawn.getRetiredAt()).isEqualTo(START);
        assertThat(withdrawn.getLastUpdateUser()).isEqualTo("999998");

        service.withdrawSigningKey(administrator, leaked);
        assertThat(signedWith()).as("a second click changes nothing").isEqualTo(replacement);
    }

    @Test
    @DisplayName("should keep signing with the key in use when an older one is withdrawn")
    void shouldKeepKeyInUse_whenReplacedKeyIsWithdrawn() throws Exception {
        String replaced = rotate();
        after(Duration.ofMinutes(5));
        String inUse = rotate();

        service.withdrawSigningKey(administrator, replaced);

        assertThat(published()).containsExactly(inUse);
        assertThat(signedWith()).isEqualTo(inUse);
    }

    @Test
    @DisplayName("should keep an application switched off when its entry is saved again")
    void shouldKeepClientSwitchedOff_whenItIsSavedAgain() {
        saveClient("FAKE App");
        assertThat(client().isEnabled()).as("a new application").isTrue();

        service.setClientEnabled(administrator, "FAKE-client", false);
        assertThat(client().isEnabled()).isFalse();
        saveClient("FAKE App renamed");

        assertThat(client().getDisplayName()).isEqualTo("FAKE App renamed");
        assertThat(client().isEnabled()).isFalse();
        service.setClientEnabled(administrator, "FAKE-client", true);
        assertThat(client().isEnabled()).isTrue();
    }

    @Test
    @DisplayName("should tell application ids apart that differ in upper and lower case only")
    void shouldKeepRegisteredClient_whenAnIdDiffersInCaseOnly() {
        // The packaged MariaDB compares this column without regard to case, unlike H2.
        session.createNativeMutationQuery(
                "ALTER TABLE fhir_smart_client ALTER COLUMN client_id VARCHAR_IGNORECASE(128) NOT NULL").executeUpdate();
        session.createNativeMutationQuery(
                "ALTER TABLE fhir_smart_authorization ALTER COLUMN client_id VARCHAR_IGNORECASE(128) NOT NULL").executeUpdate();
        saveClient("FAKE App");
        String activeGrant = grantOf("FAKE-client", SmartAuthorization.STATUS_ACTIVE);

        assertThat(clients.findByClientId("fake-CLIENT")).isEmpty();
        assertThat(clients.setEnabled("fake-CLIENT", false, "999998", START)).isFalse();
        assertThat(authorizations.revokeByClientId("fake-CLIENT", "ADMIN", START)).isZero();
        assertThatThrownBy(() -> service.registerClient(administrator, "fake-CLIENT", "FAKE other App",
                SmartClient.AUTH_CLIENT_SECRET_BASIC, "FAKE-other-secret-0123456789", null, null,
                List.of("https://other.example.test/callback"), "launch patient/Patient.rs"))
                .isInstanceOf(SmartClientEntryException.class)
                .extracting("field", "messageKey").containsExactly("clientId", "smart.admin.error.clientIdCase");

        session.clear();
        assertThat(client().isEnabled()).isTrue();
        assertThat(grant(activeGrant).getStatus()).isEqualTo(SmartAuthorization.STATUS_ACTIVE);
        assertThat(service.listClients(administrator)).extracting(SmartClient::getClientId, SmartClient::getDisplayName)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("FAKE-client", "FAKE App"));
        saveClient("FAKE App renamed");
        assertThat(client().getDisplayName()).isEqualTo("FAKE App renamed");

        assertThat(clients.setEnabled("FAKE-client", false, "999998", START)).isTrue();
        assertThat(authorizations.revokeByClientId("FAKE-client", "ADMIN", START)).isEqualTo(1);
        session.clear();
        assertThat(client().isEnabled()).isFalse();
        assertThat(grant(activeGrant).getStatus()).isEqualTo(SmartAuthorization.STATUS_REVOKED);

        service.setClientEnabled(administrator, "fake-CLIENT", true);
        assertThat(client().isEnabled()).isTrue();
        String renewedGrant = grantOf("FAKE-client", SmartAuthorization.STATUS_ACTIVE);
        service.setClientEnabled(administrator, "fake-CLIENT", false);
        assertThat(client().isEnabled()).isFalse();
        assertThat(grant(renewedGrant).getStatus()).isEqualTo(SmartAuthorization.STATUS_REVOKED);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("changesThatEndAccess")
    @DisplayName("should end the access of an application when its entry is saved with less or with other credentials")
    void shouldEndAccess_whenSavedEntryTakesSomethingAway(String change, String method, String secret, String keyAddress,
            String address, String scopes) {
        if ("another key set".equals(change)) {
            saveConnected("FAKE App", SmartClient.AUTH_PRIVATE_KEY_JWT, null,
                    "https://partner.example.test/original-keys", ADDRESS, SCOPES);
        } else {
            saveConnected("FAKE App", SmartClient.AUTH_CLIENT_SECRET_BASIC, SECRET, null, ADDRESS, SCOPES);
        }
        String code = grantOf("FAKE-client", SmartAuthorization.STATUS_CODE_ISSUED);
        String connected = grantOf("FAKE-client", SmartAuthorization.STATUS_ACTIVE);
        String usedUp = grantOf("FAKE-client", SmartAuthorization.STATUS_ROTATED);
        String other = grantOf("FAKE-other", SmartAuthorization.STATUS_ACTIVE);

        saveConnected("FAKE App", method, secret, keyAddress, address, scopes);

        session.clear();
        assertThat(List.of(grant(code), grant(connected))).as(change)
                .allSatisfy(ended -> {
                    assertThat(ended.getStatus()).isEqualTo(SmartAuthorization.STATUS_REVOKED);
                    assertThat(ended.getRevocationReason()).isEqualTo("CLIENT_CONFIG_CHANGED");
                    assertThat(ended.getRevokedAt()).isEqualTo(START);
                });
        assertThat(grant(usedUp).getStatus()).isEqualTo(SmartAuthorization.STATUS_ROTATED);
        assertThat(grant(other).getStatus()).isEqualTo(SmartAuthorization.STATUS_ACTIVE);
        verify(audit).recordSuccess("999998", null, "SMART_CLIENT_GRANTS_REVOKED", "ADMIN", "FAKE-client", null, null);
    }

    static List<Arguments> changesThatEndAccess() {
        String basic = SmartClient.AUTH_CLIENT_SECRET_BASIC;
        return List.of(
                Arguments.of("a scope less", basic, SECRET, null, ADDRESS, "launch offline_access patient/Patient.rs"),
                Arguments.of("a narrower scope", basic, SECRET, null, ADDRESS,
                        "launch offline_access patient/Patient.r patient/ServiceRequest.rs"),
                Arguments.of("another secret", basic, "FAKE-new-secret-0123456789", null, ADDRESS, SCOPES),
                Arguments.of("another method", SmartClient.AUTH_PRIVATE_KEY_JWT, null,
                        "https://partner.example.test/jwks", ADDRESS, SCOPES),
                Arguments.of("another key set", SmartClient.AUTH_PRIVATE_KEY_JWT, null, "https://partner.example.test/jwks", ADDRESS, SCOPES),
                Arguments.of("another redirect address", basic, SECRET, null, "https://partner.example.test/new", SCOPES));
    }

    @ParameterizedTest
    @ValueSource(strings = {SCOPES, SCOPES + " user/ServiceRequest.cruds"})
    @DisplayName("should not interrupt an application whose entry is saved with the same or more")
    void shouldKeepAccess_whenSavedEntryTakesNothingAway(String scopes) {
        saveConnected("FAKE App", SmartClient.AUTH_CLIENT_SECRET_BASIC, SECRET, null, ADDRESS, SCOPES);
        String connected = grantOf("FAKE-client", SmartAuthorization.STATUS_ACTIVE);

        saveConnected("FAKE App renamed", SmartClient.AUTH_CLIENT_SECRET_BASIC, SECRET, null, ADDRESS, scopes);

        session.clear();
        assertThat(grant(connected).getStatus()).isEqualTo(SmartAuthorization.STATUS_ACTIVE);
        verify(audit, never()).recordSuccess(any(), any(), eq("SMART_CLIENT_GRANTS_REVOKED"), any(), any(), any(), any());
    }

    private void saveConnected(
            String name, String method, String secret, String keyAddress, String address, String scopes) {
        service.registerClient(administrator, "FAKE-client", name, method, secret, keyAddress, null,
                List.of(address), scopes);
        session.flush();
    }

    private String grantOf(String clientId, String status) {
        SmartAuthorization grant = new SmartAuthorization();
        grant.setGrantId(UUID.randomUUID().toString());
        grant.setClientId(clientId);
        grant.setProviderNo("999997");
        grant.setSecurityNo(128);
        grant.setDemographicNo(1001);
        grant.setAuthMethod("NATIVE_MFA");
        grant.setRedirectUri(ADDRESS);
        grant.setGrantedScopes(SCOPES);
        grant.setCodeChallenge("FAKE-challenge");
        grant.setStatus(status);
        grant.setExpiresAt(START.plus(Duration.ofHours(8)));
        grant.setCreatedAt(START);
        grant.setLastUpdateUser("999997");
        grant.setLastUpdateDate(START);
        authorizations.persist(grant);
        session.flush();
        return grant.getGrantId();
    }

    private SmartAuthorization grant(String grantId) {
        return authorizations.findByGrantId(grantId).orElseThrow();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("secretKeyMaterial")
    @DisplayName("should not store key material that only the application may know")
    void shouldRefuseKeySet_withPrivateOrSharedKey(String authMethod, String pasted, String secretPart) {
        assertThatThrownBy(() -> service.registerClient(administrator, "FAKE-client", "FAKE App", authMethod,
                "FAKE-secret-0123456789", "https://partner.example.test/jwks", pasted,
                List.of("https://partner.example.test/callback"), "launch patient/Patient.rs"))
                .isInstanceOf(SmartClientEntryException.class)
                .extracting("field", "messageKey").containsExactly("jwksJson", "smart.admin.error.privateKey");
        assertThat(clients.findByClientId("FAKE-client")).isEmpty();
        assertThatThrownBy(() -> service.registerClient(administrator, "FAKE-client", "FAKE App", authMethod,
                "FAKE-secret-0123456789", null, pasted,
                List.of("https://partner.example.test/callback"), "launch patient/Patient.rs"))
                .message().doesNotContain(secretPart);
    }

    static List<Arguments> secretKeyMaterial() throws Exception {
        RSAKey rsa = new RSAKeyGenerator(2048).keyID("FAKE-rsa").generate();
        ECKey ec = new ECKeyGenerator(Curve.P_384).keyID("FAKE-ec").generate();
        OctetSequenceKey shared = new OctetSequenceKeyGenerator(256).keyID("FAKE-shared").generate();
        String keyMethod = SmartClient.AUTH_PRIVATE_KEY_JWT;
        return List.of(
                Arguments.of(keyMethod, new JWKSet(rsa).toString(false), rsa.getPrivateExponent().toString()),
                Arguments.of(keyMethod, new JWKSet(List.of(rsa.toPublicJWK(), ec)).toString(false), ec.getD().toString()),
                Arguments.of(keyMethod, new JWKSet(shared).toString(false), shared.getKeyValue().toString()),
                Arguments.of(keyMethod, ec.toJSONString(), ec.getD().toString()),
                Arguments.of(keyMethod, "{\"keys\":[{\"kty\":\"FAKE\",\"d\":\"FAKE-private\"}]}", "FAKE-private"),
                Arguments.of(keyMethod, "-----BEGIN PRIVATE KEY-----\nFAKE-private\n-----END PRIVATE KEY-----", "FAKE-private"),
                Arguments.of(SmartClient.AUTH_CLIENT_SECRET_BASIC, new JWKSet(rsa).toString(false),
                        rsa.getPrivateExponent().toString()));
    }

    @Test
    void shouldLeaveClientUnregistered_whenTheInlineKeySetIsInvalid() {
        for (String keys : List.of("{", "{\"keys\":[]}", "x".repeat(256 * 1024 + 1))) {
            assertThatThrownBy(() -> service.registerClient(administrator, "FAKE-client", "FAKE App",
                    SmartClient.AUTH_PRIVATE_KEY_JWT, null, null, keys,
                    List.of("https://partner.example.test/callback"), "launch patient/Patient.rs"))
                    .isInstanceOfSatisfying(SmartProtocolException.class, failure -> {
                        assertThat(failure.getHttpStatus()).isEqualTo(400);
                        assertThat(failure.getErrorCode()).isEqualTo("invalid_request");
                    });
            assertThat(clients.findByClientId("FAKE-client")).isEmpty();
        }
    }

    @Test
    void shouldKeepClientEnabled_whenAnotherIdentifierIsMissingOrUnknown() {
        saveClient("FAKE App");
        assertThatThrownBy(() -> service.setClientEnabled(administrator, " ", false))
                .isInstanceOf(SmartProtocolException.class).hasMessage("client_id is required");
        assertThatThrownBy(() -> service.setClientEnabled(administrator, "FAKE-missing", false))
                .isInstanceOf(SmartProtocolException.class).hasMessage("Unknown SMART client");
        assertThat(client().isEnabled()).isTrue();
    }

    @Test
    @DisplayName("should store the public key set an application sends")
    void shouldStoreKeySet_withPublicKeysOnly() throws Exception {
        String publicSet = new JWKSet(new ECKeyGenerator(Curve.P_384).keyID("FAKE-ec").generate()).toString(true);

        service.registerClient(administrator, "FAKE-client", "FAKE App", SmartClient.AUTH_PRIVATE_KEY_JWT, null, null,
                publicSet, List.of("https://partner.example.test/callback"), "launch patient/Patient.rs");

        assertThat(client().getJwksJson()).isEqualTo(publicSet);
    }

    private String rotate() {
        return service.rotateSigningKey(administrator, "ES384").getKid();
    }

    private String store(Instant created) {
        SmartSigningKey key = envelopes.generateSigningKey("ES384", "999997", created);
        keys.persist(key);
        return key.getKid();
    }

    private void saveClient(String name) {
        service.registerClient(administrator, "FAKE-client", name, SmartClient.AUTH_CLIENT_SECRET_BASIC,
                "FAKE-secret-0123456789", null, null, List.of("https://partner.example.test/callback"),
                "launch patient/Patient.rs");
    }

    private SmartClient client() {
        session.flush();
        session.clear();
        return clients.findByClientId("FAKE-client").orElseThrow();
    }

    /** Lets time pass and starts from the database again, as the next request does. */
    private void after(Duration time) {
        now = now.plus(time);
        session.flush();
        session.clear();
    }

    private List<String> published() throws Exception {
        return JWKSet.parse(service.exportPublicJwks()).getKeys().stream().map(JWK::getKeyID).toList();
    }

    private String signedWith() throws Exception {
        return SignedJWT.parse(new SmartIdTokenIssuer(keys, envelopes)
                .issueIdToken(BASE, "FAKE-client", "999998", true, null, now, now.plusSeconds(900))).getHeader().getKeyID();
    }

    private static SmartPlatformConfigDao configuration() {
        SmartPlatformConfigDao configs = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig config = new SmartPlatformConfig();
        config.setId(1);
        config.setSmartEnabled(true);
        config.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        when(configs.findSingleton()).thenReturn(java.util.Optional.of(config));
        when(configs.findSingletonForUpdate()).thenReturn(java.util.Optional.of(config));
        return configs;
    }
}
