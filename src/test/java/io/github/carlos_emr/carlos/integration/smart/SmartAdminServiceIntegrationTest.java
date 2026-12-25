/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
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
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartIdTokenIssuer;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartClientEntryException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.List;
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

    private final SmartKeyEnvelopeService envelopes =
            new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES"));
    private final LoggedInInfo administrator = new LoggedInInfo();
    private Instant now = START;
    private SessionFactory factory;
    private Session session;
    private SmartSigningKeyDao keys;
    private SmartClientDao clients;
    private SmartAdminService service;

    @BeforeEach
    void setUp() {
        factory = new Configuration().addAnnotatedClass(SmartSigningKey.class).addAnnotatedClass(SmartClient.class)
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
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), any(), isNull())).thenReturn(true);
        administrator.setLoggedInProvider(new Provider("999998"));
        InstantSource time = () -> now;
        service = new SmartAdminService(new SmartFeatureAvailability(() -> "ON"), clients, keys, envelopes, null,
                security, null, time.withZone(ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() {
        session.getTransaction().rollback();
        session.close();
        factory.close();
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
        saveClient("FAKE App");

        assertThat(clients.findByClientId("fake-CLIENT")).isEmpty();
        assertThatThrownBy(() -> service.registerClient(administrator, "fake-CLIENT", "FAKE other App",
                SmartClient.AUTH_CLIENT_SECRET_BASIC, "FAKE-other-secret-0123456789", null, null,
                List.of("https://other.example.test/callback"), "launch patient/Patient.rs"))
                .isInstanceOf(SmartClientEntryException.class)
                .extracting("field", "messageKey").containsExactly("clientId", "smart.admin.error.clientIdCase");

        session.clear();
        assertThat(service.listClients(administrator)).extracting(SmartClient::getClientId, SmartClient::getDisplayName)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("FAKE-client", "FAKE App"));
        saveClient("FAKE App renamed");
        assertThat(client().getDisplayName()).isEqualTo("FAKE App renamed");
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
}
