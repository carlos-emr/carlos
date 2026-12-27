/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.KeyPair;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollItemDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.sftp.JschHrmSftpClient;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

/**
 * Unit tests for {@link HrmCredentialVaultService} verifying authenticated AES-GCM
 * encryption at rest via {@link EncryptionUtils}, non-secret status projections, fail-closed
 * enablement validation, and RBAC privilege checks.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM Encrypted Credential Vault Service")
class HrmCredentialVaultServiceUnitTest {

    private static final String FAKE_AES_HEX_KEY = "0123456789abcdef0123456789abcdef";
    private static final String FAKE_PASSPHRASE = "FAKE-passphrase-value";
    private static final byte[] FAKE_SERVER_KEY = "FAKE server key".getBytes(StandardCharsets.UTF_8);
    private static String fakeSshPrivateKeyPem;
    private static String fakeEncryptedSshPrivateKeyPem;

    private HrmSftpConfigDao configDao;
    private SecurityInfoManager securityInfoManager;
    private HrmCredentialVaultService service;
    private AtomicReference<HrmSftpConfig> storedConfig;

    @BeforeAll
    static void initCryptoAndKeys() throws Exception {
        String generatedKey = EncryptionUtils.generateSecretKey();
        CarlosProperties.getInstance().setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, generatedKey);
        EncryptionUtils.prepareSecretKeySpec();

        JSch jsch = new JSch();
        KeyPair plainPair = KeyPair.genKeyPair(jsch, KeyPair.RSA, 2048);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            plainPair.writePrivateKey(out);
            fakeSshPrivateKeyPem = out.toString(StandardCharsets.UTF_8);
        } finally {
            plainPair.dispose();
        }

        KeyPair encPair = KeyPair.genKeyPair(jsch, KeyPair.RSA, 2048);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            encPair.writePrivateKey(out, FAKE_PASSPHRASE.getBytes(StandardCharsets.UTF_8));
            fakeEncryptedSshPrivateKeyPem = out.toString(StandardCharsets.UTF_8);
        } finally {
            encPair.dispose();
        }
    }

    @BeforeEach
    void setUp() {
        storedConfig = new AtomicReference<>();
        configDao = mock(HrmSftpConfigDao.class);
        when(configDao.findSingleton()).thenAnswer(inv -> Optional.ofNullable(storedConfig.get()));
        when(configDao.findSingletonForUpdate()).thenAnswer(inv -> Optional.ofNullable(storedConfig.get()));
        when(configDao.saveOrUpdate(any(HrmSftpConfig.class))).thenAnswer(inv -> {
            HrmSftpConfig cfg = inv.getArgument(0);
            storedConfig.set(cfg);
            return cfg;
        });

        securityInfoManager = mock(SecurityInfoManager.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC);
        service = new HrmCredentialVaultService(
                configDao, mock(HrmPollItemDao.class), securityInfoManager, fixedClock);
    }

    @Test
    void shouldEncryptSecretsAtRestAndHidePlaintext_inStatusView() {
        HrmConfigUpdateRequest req = validEnableRequest();
        req.setSshPrivateKeyPem(fakeEncryptedSshPrivateKeyPem);
        req.setSshPassphrase(FAKE_PASSPHRASE);

        HrmVaultStatus status = service.saveConfigInternal(req, "999998");

        HrmSftpConfig persisted = storedConfig.get();
        assertThat(persisted).isNotNull();
        assertThat(persisted.isEnabled()).isTrue();
        assertThat(persisted.getEncryptedSshPrivateKey()).startsWith("{ENC}").doesNotContain("BEGIN");
        assertThat(persisted.getEncryptedSshPassphrase()).startsWith("{ENC}").doesNotContain(FAKE_PASSPHRASE);
        assertThat(persisted.getEncryptedAesDecryptionKey()).startsWith("{ENC}").doesNotContain(FAKE_AES_HEX_KEY);

        assertThat(status.enabled()).isTrue();
        assertThat(status.sshPrivateKeyConfigured()).isTrue();
        assertThat(status.sshPassphraseConfigured()).isTrue();
        assertThat(status.aesDecryptionKeyConfigured()).isTrue();
        assertThat(status.aesKeyChecksumPrefix()).startsWith("sha256:").doesNotContain(FAKE_AES_HEX_KEY);
        assertThat(status.toString()).doesNotContain(FAKE_AES_HEX_KEY).doesNotContain(FAKE_PASSPHRASE);

        try (HrmDecryptedCredentials creds = service.loadDecryptedCredentials()) {
            assertThat(creds.getAesDecryptionKeyHex()).isEqualTo(FAKE_AES_HEX_KEY);
            assertThat(new String(creds.copySshPrivateKeyBytes(), StandardCharsets.UTF_8))
                    .isEqualTo(fakeEncryptedSshPrivateKeyPem.trim());
            assertThat(new String(creds.copySshPassphraseBytes(), StandardCharsets.UTF_8))
                    .isEqualTo(FAKE_PASSPHRASE);
            assertThat(creds.toString()).isEqualTo("HrmDecryptedCredentials[REDACTED]");
        }
    }

    @Test
    void shouldRejectEnabling_whenRequiredHostPinOrKeyIsMissing() {
        HrmConfigUpdateRequest missingPin = validEnableRequest();
        missingPin.setKnownHostsEntry(null);
        missingPin.setHostKeyFingerprint(null);
        assertThatThrownBy(() -> service.saveConfigInternal(missingPin, "999998"))
                .isInstanceOf(HrmCredentialVaultException.class)
                .hasMessageContaining("host-key pin");

        HrmConfigUpdateRequest badAes = validEnableRequest();
        badAes.setAesDecryptionKeyHex("not-a-valid-hex-key");
        assertThatThrownBy(() -> service.saveConfigInternal(badAes, "999998"))
                .isInstanceOf(HrmCredentialVaultException.class)
                .hasMessageContaining("32-character hexadecimal");

        HrmConfigUpdateRequest badSshKey = validEnableRequest();
        badSshKey.setSshPrivateKeyPem("NOT-A-VALID-SSH-KEY");
        assertThatThrownBy(() -> service.saveConfigInternal(badSshKey, "999998"))
                .isInstanceOf(HrmCredentialVaultException.class)
                .hasMessageContaining("JSch");

        HrmConfigUpdateRequest wrongPassphrase = validEnableRequest();
        wrongPassphrase.setSshPrivateKeyPem(fakeEncryptedSshPrivateKeyPem);
        wrongPassphrase.setSshPassphrase("WRONG-PASS");
        assertThatThrownBy(() -> service.saveConfigInternal(wrongPassphrase, "999998"))
                .isInstanceOf(HrmCredentialVaultException.class)
                .hasMessageContaining("passphrase");
    }

    @Test
    void shouldFailClosed_whenStoredSecretIsNotEncrypted() {
        HrmSftpConfig corrupted = new HrmSftpConfig();
        corrupted.setEnabled(true);
        corrupted.setSftpHost("hrm.example.invalid");
        corrupted.setSftpUsername("fakeuser");
        corrupted.setHostKeyFingerprint("SHA256:FAKEFINGERPRINT");
        corrupted.setEncryptedSshPrivateKey(fakeSshPrivateKeyPem); // plaintext corruption!
        corrupted.setEncryptedAesDecryptionKey(FAKE_AES_HEX_KEY);
        storedConfig.set(corrupted);

        assertThatThrownBy(() -> service.loadDecryptedCredentials())
                .isInstanceOf(HrmCredentialVaultException.class)
                .hasMessageContaining("not stored in encrypted form");
    }

    @Test
    void shouldEnforceAdminPrivilegeAndAuditSave_viaLoggedInInfo() {
        LoggedInInfo deniedUser = mock(LoggedInInfo.class);
        when(securityInfoManager.hasPrivilege(eq(deniedUser), eq("_hrm.administrator"), eq("w"), isNull()))
                .thenReturn(false);
        when(securityInfoManager.hasPrivilege(eq(deniedUser), eq("_admin.hrm"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> service.saveConfig(deniedUser, validEnableRequest()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm.administrator)");

        LoggedInInfo adminUser = mock(LoggedInInfo.class);
        when(adminUser.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(eq(adminUser), eq("_hrm.administrator"), eq("w"), isNull()))
                .thenReturn(true);

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            HrmVaultStatus saved = service.saveConfig(adminUser, validEnableRequest());
            assertThat(saved.enabled()).isTrue();
            logAction.verify(() -> LogAction.addLogSynchronous(eq(adminUser), eq("hrm.config.save"), any()));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 29})
    @DisplayName("OntarioMD asks for at least 30 minutes between two polls")
    void shouldRefuseAPollInterval_belowThirtyMinutes(int minutes) {
        HrmConfigUpdateRequest request = validEnableRequest();
        request.setPollIntervalMinutes(minutes);

        assertThatThrownBy(() -> service.saveConfigInternal(request, "999998"))
                .isInstanceOf(HrmCredentialVaultException.class)
                .hasMessageContaining("between 30 and 1440 minutes");
    }

    @Test
    void shouldShowThirtyMinutes_forAShorterStoredPollInterval() {
        service.saveConfigInternal(validEnableRequest(), "999998");
        storedConfig.get().setPollIntervalMinutes(5);

        assertThat(service.getStatus().pollIntervalMinutes()).isEqualTo(30);
    }

    @Test
    @DisplayName("every form of the server's SHA-256 fingerprint is stored as ssh-keygen prints it")
    void shouldStoreOneFingerprintForm_forEveryAcceptedForm() throws Exception {
        String printed = JschHrmSftpClient.computeSha256Fingerprint(FAKE_SERVER_KEY);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(FAKE_SERVER_KEY);
        String hex = HexFormat.of().formatHex(digest);
        String colonHex = HexFormat.ofDelimiter(":").formatHex(digest);

        for (String entered : new String[]{printed, " " + printed + " ", printed + "=", hex,
                hex.toUpperCase(Locale.ROOT), colonHex, "SHA256:" + hex, "sha256:" + colonHex}) {
            HrmConfigUpdateRequest request = validEnableRequest();
            request.setHostKeyFingerprint(entered);

            assertThat(service.saveConfigInternal(request, "999998").hostKeyFingerprint())
                    .as(entered).isEqualTo(printed);
        }
    }

    @Test
    @DisplayName("a fingerprint that no server key can match is refused when it is entered")
    void shouldRefuseAFingerprint_whichIsNotAWholeSha256Digest() throws Exception {
        String printed = JschHrmSftpClient.computeSha256Fingerprint(FAKE_SERVER_KEY);
        String md5 = HexFormat.ofDelimiter(":").formatHex(MessageDigest.getInstance("MD5").digest(FAKE_SERVER_KEY));
        String sha1 = HexFormat.ofDelimiter(":").formatHex(MessageDigest.getInstance("SHA-1").digest(FAKE_SERVER_KEY));

        for (String entered : new String[]{md5, "MD5:" + md5, sha1, printed.substring(0, 13),
                printed.substring(0, printed.length() - 1), printed + "A", "SHA256:", "SHA256:" + md5}) {
            HrmConfigUpdateRequest request = validEnableRequest();
            request.setHostKeyFingerprint(entered);

            assertThatThrownBy(() -> service.saveConfigInternal(request, "999998")).as(entered)
                    .isInstanceOf(HrmCredentialVaultException.class)
                    .hasMessageContaining("fingerprint");
        }
    }

    @Test
    @DisplayName("secrets sealed with another application key are shown as unreadable and stop the enabling")
    void shouldAskForStoredSecretsAgain_whenTheApplicationKeyWasReplaced() {
        HrmConfigUpdateRequest request = validEnableRequest();
        request.setSshPrivateKeyPem(fakeEncryptedSshPrivateKeyPem);
        request.setSshPassphrase(FAKE_PASSPHRASE);
        HrmVaultStatus readable = service.saveConfigInternal(request, "999998");
        assertThat(readable.sshPrivateKeyUnreadable()).isFalse();
        assertThat(readable.sshPassphraseUnreadable()).isFalse();
        assertThat(readable.aesDecryptionKeyUnreadable()).isFalse();

        withAnotherApplicationKey(() -> {
            HrmVaultStatus unreadable = service.getStatus();
            assertThat(unreadable.sshPrivateKeyUnreadable()).isTrue();
            assertThat(unreadable.sshPassphraseUnreadable()).isTrue();
            assertThat(unreadable.aesDecryptionKeyUnreadable()).isTrue();

            HrmConfigUpdateRequest blankSecrets = validEnableRequest();
            blankSecrets.setSshPrivateKeyPem(null);
            blankSecrets.setAesDecryptionKeyHex(null);
            assertThatThrownBy(() -> service.saveConfigInternal(blankSecrets, "999998"))
                    .isInstanceOf(HrmCredentialVaultException.class)
                    .hasMessageContaining("SSH private key, SSH passphrase, AES decryption key")
                    .hasMessageContaining("again");

            blankSecrets.setEnabled(false);
            assertThat(service.saveConfigInternal(blankSecrets, "999998").enabled())
                    .as("polling can still be switched off").isFalse();

            assertThat(service.saveConfigInternal(request, "999998").aesDecryptionKeyUnreadable())
                    .as("entering the secrets again repairs the configuration").isFalse();
        });
    }

    @Test
    void shouldAskForTheAesKeyAgain_whenTheStoredValueIsNoAesKey() throws Exception {
        service.saveConfigInternal(validEnableRequest(), "999998");
        storedConfig.get().setEncryptedAesDecryptionKey(EncryptionUtils.encrypt("FAKE value of another field"));

        assertThat(service.getStatus().aesDecryptionKeyUnreadable()).isTrue();
        assertThat(service.getStatus().sshPrivateKeyUnreadable()).isFalse();
    }

    private static void withAnotherApplicationKey(Runnable checks) {
        CarlosProperties properties = CarlosProperties.getInstance();
        String original = properties.getProperty(EncryptionUtils.SECRET_KEY_ENV_VAR);
        try {
            properties.setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, EncryptionUtils.generateSecretKey());
            EncryptionUtils.prepareSecretKeySpec();
            checks.run();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        } finally {
            properties.setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, original);
            EncryptionUtils.prepareSecretKeySpec();
        }
    }

    private HrmConfigUpdateRequest validEnableRequest() {
        HrmConfigUpdateRequest req = new HrmConfigUpdateRequest();
        req.setEnabled(true);
        req.setSftpHost("sftp.hrm.example.invalid");
        req.setSftpPort(22);
        req.setSftpUsername("FAKE-CLINIC");
        req.setRemoteDirectory("Test");
        req.setHostKeyFingerprint(JschHrmSftpClient.computeSha256Fingerprint(FAKE_SERVER_KEY));
        req.setSshPrivateKeyPem(fakeSshPrivateKeyPem);
        req.setAesDecryptionKeyHex(FAKE_AES_HEX_KEY);
        req.setPollIntervalMinutes(30);
        req.setMaxFileSizeBytes(25 * 1024 * 1024);
        req.setOutageAlertThreshold(3);
        req.setDeleteRemoteAfterCommit(true);
        req.setDemoMatchingMode("FOUR_WAY");
        return req;
    }
}
