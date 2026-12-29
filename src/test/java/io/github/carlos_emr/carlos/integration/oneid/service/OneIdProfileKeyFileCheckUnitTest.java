/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSchemaReadinessVerifier;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedLogoutToken;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeyFileFixture;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService.ConfigActionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.ProfileSecrets;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The key files named on the ONE ID settings page are opened when a draft is validated, when it is
 * activated and when the gateway is switched on, so a wrong path, key name or password or an expired
 * certificate is told to the administrator and not to the clinicians who come back from ONE ID.
 * Real PKCS#12 files made by the JDK of the test run; nothing in them is secret.
 */
@Tag("unit")
@Tag("oneid")
@Tag("security")
@DisplayName("ONE ID settings: the key files are opened before a profile is used")
class OneIdProfileKeyFileCheckUnitTest extends CarlosUnitTestBase {

    private static final String DEPLOY_ID = "carlos-on-clinic-1";
    private static final String STORE_PASSWORD = OneIdKeyFileFixture.STORE_PASSWORD;
    private static final String ERROR = "oneid.admin.settings.error.";
    private static final String SIGNING = ERROR + "signingKeyFile";
    private static final String DECRYPTION = ERROR + "decryptionKeyFile";
    private static final String OIDC_MTLS = ERROR + "oidcMtlsKeyFile";
    private static final String GATEWAY_MTLS = ERROR + "gatewayMtlsKeyFile";
    private static final String SAVED_SECRETS = ERROR + "savedSecrets";

    @TempDir
    private static Path folder;
    private static Path keyFolder;

    private final OneIdProfileConfigDao configDao = mock(OneIdProfileConfigDao.class);
    private OneIdDeploymentTrustRoots trustRoots;
    private OneIdProfileRuntimeLoader loader;
    private OneIdProfileConfigService service;
    private OneIdProfileConfig stored;

    @BeforeAll
    static void makeKeyFiles() throws Exception {
        keyFolder = Files.createDirectory(folder.resolve("keys"));
        OneIdKeyFileFixture.addKey(keyFolder.resolve("good.p12"), "key-2026", "-validity", "30");
        OneIdKeyFileFixture.addExpiredKey(keyFolder.resolve("expired.p12"), "key-2026");
        OneIdKeyFileFixture.addKey(keyFolder.resolve("rotated.p12"), "key-2026", "-validity", "30");
        OneIdKeyFileFixture.addKey(keyFolder.resolve("rotated.p12"), "key-2025", "-validity", "30");
        OneIdKeyFileFixture.addExpiredKey(keyFolder.resolve("rotated.p12"), "key-2020");
        Files.copy(keyFolder.resolve("good.p12"), folder.resolve("elsewhere.p12"));
    }

    @BeforeEach
    void setUp() {
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, (byte) 7);
        trustRoots = new OneIdDeploymentTrustRoots(
                DEPLOY_ID,
                Set.of("https://login.pst.oneidfederation.ehealthontario.ca"),
                Set.of("https://provider.pst.ontariohealth.ca"),
                keyFolder, null, null, "https://emr.example/carlos", true);
        loader = new OneIdProfileRuntimeLoader(configDao, trustRoots, mock(OneIdFeatureAvailability.class),
                new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key))), null);
        OneIdSchemaReadinessVerifier schema = mock(OneIdSchemaReadinessVerifier.class);
        when(schema.verify()).thenReturn(new OneIdSchemaReadinessVerifier.ReadinessReport(true, List.of()));
        service = new OneIdProfileConfigService(
                configDao, mock(OneIdBrowserGrantDao.class), mock(OneIdTokenCleanupQueueDao.class),
                mock(OneIdAccountLinkDao.class), loader, new OneIdRegistrationProfileValidator(), schema,
                new OneIdKeystoreAccess(trustRoots, Clock.systemUTC()), mock(OneIdSecurityAuditService.class),
                (provider, action, content, id, ip, data) -> { }, Clock.systemUTC());
        stored = new OneIdProfileConfig();
        stored.setDeploymentIdFromString(DEPLOY_ID);
        stored.setProfileStatus(OneIdProfileStatus.DRAFT.name());
        stored.setConfigVersion(1L);
        when(configDao.findByDeploymentId(any())).thenReturn(Optional.of(stored));
        when(configDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(stored));
    }

    @Test
    @DisplayName("should validate, activate and switch the gateway on when every key file can be opened")
    void shouldAcceptTheProfile_whenEveryKeyFileOpens() {
        OneIdRegistrationProfile draft = draft();
        draft.setJweMode(OneIdJweMode.REQUIRED);
        draft.setDecryptionKeystorePath("good.p12");
        draft.setActiveDecryptionKeyAlias("key-2026");
        draft.setOidcMtlsEnabled(true);
        draft.setOidcMtlsKeystorePath("good.p12");
        draft.setOidcMtlsKeyAlias("key-2026");
        store(draft, secrets(STORE_PASSWORD, STORE_PASSWORD));

        assertThat(service.validateDraft(true, 1, "127.0.0.1").errors()).isEmpty();
        assertThat(service.activateDraft(false, 1, "900901", "127.0.0.1").errors()).isEmpty();
        assertThat(service.updateModeSwitches(true, true, true, 1, "900901", "127.0.0.1").errors()).isEmpty();
        assertThat(stored.isGatewayEnabled()).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(textBlock = """
            wrong password,           good.p12,         key-2026, FAKE-other
            no password,              good.p12,         key-2026,
            wrong key name,           good.p12,         key-2025, FAKE-store
            missing file,             gone.p12,         key-2026, FAKE-store
            expired certificate,      expired.p12,      key-2026, FAKE-store
            outside the key folder,   ../elsewhere.p12, key-2026, FAKE-store
            no path,                  '',               key-2026, FAKE-store
            """)
    @DisplayName("should refuse to validate and to activate, naming the signing key file, when it cannot be used")
    void shouldNameTheSigningKeyFile_whenItCannotBeUsed(String problem, String path, String alias, String password) {
        OneIdRegistrationProfile draft = draft();
        draft.setSigningKeystorePath(path);
        draft.setActiveSigningKeyAlias(alias);
        store(draft, secrets(password, STORE_PASSWORD));

        assertThat(service.validateDraft(false, 1, "127.0.0.1").errors()).containsExactly(SIGNING);
        assertThat(stored.getProfileStatus()).isEqualTo(OneIdProfileStatus.DRAFT.name());
        assertThat(service.activateDraft(false, 1, "900901", "127.0.0.1").errors()).containsExactly(SIGNING);
        assertThat(stored.getProfileStatus()).isEqualTo(OneIdProfileStatus.DRAFT.name());
        assertThat(stored.getActiveProfileJson()).isNull();
    }

    @Test
    @DisplayName("should name each of the other key files that cannot be used")
    void shouldNameEachKeyFile_whenSeveralCannotBeUsed() {
        OneIdRegistrationProfile draft = draft();
        draft.setJweMode(OneIdJweMode.REQUIRED);
        draft.setDecryptionKeystorePath("good.p12");
        draft.setActiveDecryptionKeyAlias("key-2026");
        draft.setPreviousDecryptionKeyAliases(List.of("key-2025"));
        draft.setOidcMtlsEnabled(true);
        draft.setOidcMtlsKeystorePath("expired.p12");
        draft.setOidcMtlsKeyAlias("key-2026");
        draft.setGatewayMtlsKeystorePath("gone.p12");
        store(draft, secrets(STORE_PASSWORD, STORE_PASSWORD));

        assertThat(service.validateDraft(true, 1, "127.0.0.1").errors())
                .containsExactly(DECRYPTION, OIDC_MTLS, GATEWAY_MTLS);
    }

    @Test
    @DisplayName("should pass over an earlier decryption key whose certificate has expired, when validating, activating and reading a logout notice")
    void shouldPassOverAnEarlierDecryptionKey_whenItsCertificateHasExpired() {
        OneIdRegistrationProfile draft = draft();
        draft.setJweMode(OneIdJweMode.REQUIRED);
        draft.setDecryptionKeystorePath("rotated.p12");
        draft.setActiveDecryptionKeyAlias("key-2026");
        draft.setPreviousDecryptionKeyAliases(List.of("key-2020", "key-2025"));
        draft.setInboundBackchannelLogoutEnabled(true);
        store(draft, secrets(STORE_PASSWORD, STORE_PASSWORD));

        assertThat(service.validateDraft(false, 1, "127.0.0.1").errors()).isEmpty();
        assertThat(service.activateDraft(false, 1, "900901", "127.0.0.1").errors()).isEmpty();

        OneIdProfileRuntimeLoader active = mock(OneIdProfileRuntimeLoader.class);
        when(active.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(stored,
                OneIdProfileRuntimeLoader.parseProfileJson(stored.getActiveProfileJson()))));
        when(active.decryptSecrets(stored)).thenReturn(loader.decryptSecrets(stored));
        OneIdTokenValidator validator = mock(OneIdTokenValidator.class);
        when(validator.verifyLogoutTokenClaims(any(), anyLong(), any(), any(), any())).thenReturn(
                new OneIdVerifiedLogoutToken(new byte[0], null, null, "FAKE-jti", Instant.now(), Instant.now()));
        String syntheticJweNotice = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"RSA-OAEP-256\",\"enc\":\"A256GCM\",\"cty\":\"JWT\",\"kid\":\"key-2026\"}"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                + ".ZWs.aXY.Y3Q.dGc";
        new OneIdLogoutService(active, mock(OneIdBrowserGrantDao.class), mock(OneIdTokenCleanupQueueDao.class),
                mock(OneIdTokenCleanupService.class), mock(OneIdAccountLinkService.class), validator,
                new OneIdKeystoreAccess(trustRoots, Clock.systemUTC()), new OneIdFederatedDenyLatch(),
                mock(OneIdSecurityAuditService.class), mock(SecurityDao.class), mock(SecurityManager.class), null,
                Clock.systemUTC()).handleBackchannelLogout(syntheticJweNotice, "127.0.0.1");
        verify(validator).verifyLogoutTokenClaims(any(), anyLong(), eq(syntheticJweNotice),
                argThat(keys -> keys.keySet().equals(Set.of("key-2026", "key-2025"))), any());

        // The key in use is not passed over.
        draft.setActiveDecryptionKeyAlias("key-2020");
        draft.setPreviousDecryptionKeyAliases(List.of("key-2025"));
        store(draft, secrets(STORE_PASSWORD, STORE_PASSWORD));
        assertThat(service.validateDraft(false, 1, "127.0.0.1").errors()).containsExactly(DECRYPTION);
    }

    @Test
    @DisplayName("should look at the gateway key file only when the gateway is checked or on")
    void shouldLookAtTheGatewayKeyFile_onlyForTheGateway() {
        OneIdRegistrationProfile draft = draft();
        draft.setGatewayMtlsKeystorePath("gone.p12");
        store(draft, secrets(STORE_PASSWORD, STORE_PASSWORD));

        assertThat(service.validateDraft(false, 1, "127.0.0.1").errors()).isEmpty();
        assertThat(service.activateDraft(false, 1, "900901", "127.0.0.1").errors()).isEmpty();
        ConfigActionOutcome switched = service.updateModeSwitches(true, true, true, 1, "900901", "127.0.0.1");
        assertThat(switched.errors()).containsExactly(GATEWAY_MTLS);
        assertThat(stored.isGatewayEnabled()).isFalse();
        assertThat(stored.isDirectLoginEnabled()).isFalse();

        stored.setGatewayEnabled(true);
        assertThat(service.activateDraft(false, 1, "900901", "127.0.0.1").errors()).containsExactly(GATEWAY_MTLS);
        // With the gateway on already, its file does not stand in the way of the other two switches.
        assertThat(service.updateModeSwitches(false, true, true, 1, "900901", "127.0.0.1").errors()).isEmpty();
        assertThat(stored.isStepUpEnabled()).isTrue();
    }

    @Test
    @DisplayName("should look for the earlier public keys only when ONE ID reads the public keys from CARLOS")
    void shouldLookForTheEarlierPublicKeys_onlyWhenCarlosPublishesThem() {
        OneIdRegistrationProfile draft = draft();
        draft.setPublishClientJwks(false);
        draft.setPreviousPublicKeyAliases(List.of("key-2025"));
        store(draft, secrets(STORE_PASSWORD, STORE_PASSWORD));
        assertThat(service.validateDraft(false, 1, "127.0.0.1").errors()).isEmpty();

        draft.setPublishClientJwks(true);
        store(draft, secrets(STORE_PASSWORD, STORE_PASSWORD));
        assertThat(service.validateDraft(false, 1, "127.0.0.1").errors()).containsExactly(SIGNING);
    }

    @Test
    @DisplayName("should say that the saved passphrases cannot be read, and change nothing, until they are typed again")
    void shouldNameTheSavedPassphrases_whenTheEncryptionKeyWasReplaced() {
        OneIdRegistrationProfile draft = draft();
        store(draft, secrets(STORE_PASSWORD, STORE_PASSWORD));
        assertThat(service.validateDraft(true, 1, "127.0.0.1").errors()).isEmpty();
        assertThat(service.activateDraft(false, 1, "900901", "127.0.0.1").errors()).isEmpty();
        String unreadable = sealedWithAnotherKey();
        stored.setEncryptedSecretsJson(unreadable);
        long version = stored.getConfigVersion();

        assertThat(service.validateDraft(true, 1, "127.0.0.1").errors()).containsExactly(SAVED_SECRETS);
        assertThat(service.activateDraft(false, 1, "900901", "127.0.0.1").errors()).containsExactly(SAVED_SECRETS);
        assertThat(service.updateModeSwitches(true, true, true, 1, "900901", "127.0.0.1").errors())
                .containsExactly(SAVED_SECRETS);
        String mask = OneIdProfileConfigService.MASKED_SECRET_SENTINEL;
        for (ProfileSecrets nothingTyped : List.of(ProfileSecrets.EMPTY,
                new ProfileSecrets("", " ", null, null, null, mask, mask))) {
            assertThat(service.saveDraft(version, draft, nothingTyped, 1, "900901", "127.0.0.1").errors())
                    .containsExactly(SAVED_SECRETS);
        }
        assertThat(stored.getEncryptedSecretsJson()).as("kept for when the key is back").isEqualTo(unreadable);
        assertThat(stored.getConfigVersion()).isEqualTo(version);
        assertThat(stored.isDirectLoginEnabled()).isFalse();
        // Switching ONE ID off needs none of them.
        assertThat(service.updateModeSwitches(false, false, false, 1, "900901", "127.0.0.1").errors()).isEmpty();
    }

    @Test
    @DisplayName("should replace the unreadable passphrases with those typed again and name the ones left blank")
    void shouldReplaceTheUnreadablePassphrases_whenTheyAreTypedAgain() {
        OneIdRegistrationProfile draft = draft();
        store(draft, secrets(STORE_PASSWORD, STORE_PASSWORD));
        assertThat(service.validateDraft(true, 1, "127.0.0.1").errors()).isEmpty();
        assertThat(service.activateDraft(false, 1, "900901", "127.0.0.1").errors()).isEmpty();
        stored.setEncryptedSecretsJson(sealedWithAnotherKey());
        ProfileSecrets typed = new ProfileSecrets(STORE_PASSWORD, null, null, null, null, STORE_PASSWORD, null);

        ConfigActionOutcome saved = service.saveDraft(
                stored.getConfigVersion(), draft, typed, 1, "900901", "127.0.0.1");

        assertThat(saved.success()).isTrue();
        assertThat(saved.errors()).containsExactly(ERROR + "savedSecretsReplaced", ERROR + "savedSecretsMissing",
                "oneid.admin.settings.gatewayClientCredential", "oneid.admin.settings.decryptionStoreUnlockLabel");
        assertThat(loader.decryptDraftSecrets(stored)).isEqualTo(typed);
        assertThat(loader.decryptSecrets(stored)).as("only an activation changes what sign-ins use")
                .isEqualTo(ProfileSecrets.EMPTY);
        assertThat(service.validateDraft(false, 1, "127.0.0.1").errors()).isEmpty();
        assertThat(service.activateDraft(false, 1, "900901", "127.0.0.1").errors()).isEmpty();
        assertThat(loader.decryptSecrets(stored)).isEqualTo(typed);

        // With readable passphrases a save says nothing of the kind.
        assertThat(service.saveDraft(stored.getConfigVersion(), draft, ProfileSecrets.EMPTY, 1, "900901", "127.0.0.1")
                .errors()).isEmpty();
        assertThat(loader.decryptDraftSecrets(stored)).isEqualTo(typed);
    }

    private String sealedWithAnotherKey() {
        byte[] earlierKey = new byte[32];
        java.util.Arrays.fill(earlierKey, (byte) 9);
        return new OneIdProfileRuntimeLoader(configDao, trustRoots, mock(OneIdFeatureAvailability.class),
                new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, earlierKey))), null)
                .encryptSecrets(DEPLOY_ID, secrets(STORE_PASSWORD, STORE_PASSWORD));
    }

    private void store(OneIdRegistrationProfile draft, ProfileSecrets secrets) {
        stored.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(draft));
        stored.setEncryptedSecretsJson(loader.encryptSecrets(DEPLOY_ID, secrets));
    }

    private static ProfileSecrets secrets(String signingPassword, String gatewayPassword) {
        return new ProfileSecrets(signingPassword, null, STORE_PASSWORD, null, STORE_PASSWORD, gatewayPassword,
                "FAKE-gateway-secret");
    }

    /** A complete draft, gateway fields included, that names a usable key file everywhere. */
    private static OneIdRegistrationProfile draft() {
        OneIdRegistrationProfile draft = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        draft.setClientId("carlos-pst-client");
        draft.setCallbackUri("https://emr.example/carlos/oneId/callback");
        draft.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        draft.setSigningKeystorePath("good.p12");
        draft.setActiveSigningKeyAlias("key-2026");
        draft.setGatewayClientId("gtwy-client-01");
        draft.setGatewayMtlsKeystorePath("good.p12");
        draft.setGatewayMtlsKeyAlias("key-2026");
        draft.setGatewaySubscribedProductVersions(Map.of("DHIR", "1.0.0.1", "DHDR", "2.1.0.0"));
        draft.setProvisionalFields(Set.of());
        return draft;
    }
}
