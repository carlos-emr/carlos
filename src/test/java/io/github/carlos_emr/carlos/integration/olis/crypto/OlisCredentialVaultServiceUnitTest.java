/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisHl7AndSoapUnitTest;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link OlisCredentialVaultService} verifying RBAC enforcement, AES-GCM
 * encryption at rest, constant-time secret verification, fail-closed activation checks,
 * and memory zeroing on {@link OlisDecryptedSoapCredentials#close()}.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("OLIS Encrypted Credential Vault Service")
class OlisCredentialVaultServiceUnitTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-20T16:00:00Z");

    private OlisConfigDao configDao;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo adminUser;
    private AtomicReference<OlisConfig> storedConfig;

    @BeforeAll
    static void initEncryptionKey() throws Exception {
        String aesKey = EncryptionUtils.generateSecretKey();
        CarlosProperties.getInstance().setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, aesKey);
        EncryptionUtils.prepareSecretKeySpec();
    }

    @BeforeEach
    void setUp() {
        configDao = mock(OlisConfigDao.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        adminUser = mock(LoggedInInfo.class);
        when(adminUser.getLoggedInProviderNo()).thenReturn("999998");
        storedConfig = new AtomicReference<>(new OlisConfig());

        when(configDao.findSingleton()).thenAnswer(inv -> Optional.ofNullable(storedConfig.get()));
        when(configDao.findSingletonForUpdate()).thenAnswer(inv -> Optional.ofNullable(storedConfig.get()));
        when(configDao.saveOrUpdate(any(OlisConfig.class))).thenAnswer(inv -> {
            OlisConfig saved = inv.getArgument(0);
            storedConfig.set(saved);
            return saved;
        });
    }

    @Test
    void shouldEnforceAdminOlisPrivileges_onReadAndWrite() {
        when(securityInfoManager.hasPrivilege(eq(adminUser), eq("_admin.olis"), eq("r"), eq(null))).thenReturn(false);
        when(securityInfoManager.hasPrivilege(eq(adminUser), eq("_admin.olis"), eq("w"), eq(null))).thenReturn(false);

        OlisCredentialVaultService vault = new OlisCredentialVaultService(
                configDao, securityInfoManager, () -> true, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> vault.getStatus(adminUser))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.olis)");

        assertThatThrownBy(() -> vault.saveConfig(adminUser, new OlisConfigUpdateRequest()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.olis)");
    }

    @Test
    void shouldEncryptKeystoresPasswordsAndSecretAtRest_andReturnNonSecretMetadataOnly() throws Exception {
        OlisHl7AndSoapUnitTest.TestKeyMaterial km = OlisHl7AndSoapUnitTest.generateEphemeralTestMaterial();
        String ksBase64 = Base64.getEncoder().encodeToString(km.pkcs12Bytes());

        OlisCredentialVaultService vault = new OlisCredentialVaultService(
                configDao, securityInfoManager, () -> true, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        OlisConfigUpdateRequest req = new OlisConfigUpdateRequest();
        req.setEnabled(true);
        req.setFhirEnabled(true);
        req.setHl7SoapEnabled(true);
        req.setSoapEndpointUrl("https://olis.pst.ehealthontario.ca/HIAL/OLIS");
        req.setMtlsKeystoreBase64(ksBase64);
        req.setMtlsPassword(km.password());
        req.setWssKeystoreBase64(ksBase64);
        req.setWssPassword(km.password());
        req.setCustomClientSecret("FAKE-OLIS-CUSTOM-SECRET");
        req.setTruststorePem(km.certPem());

        OlisVaultStatus status = vault.saveConfigInternal(req, "999998");

        assertThat(status.enabled()).isTrue();
        assertThat(status.mtlsKeystoreConfigured()).isTrue();
        assertThat(status.wssKeystoreConfigured()).isTrue();
        assertThat(status.truststoreConfigured()).isTrue();
        assertThat(status.customClientSecretConfigured()).isTrue();
        assertThat(status.mtlsCertSubject()).contains("FAKE-OLIS-TEST");
        assertThat(status.mtlsCertExpiresAt()).isNotNull();
        assertThat(status.toString()).doesNotContain(km.password()).doesNotContain("FAKE-OLIS-CUSTOM-SECRET");

        OlisConfig persisted = storedConfig.get();
        assertThat(persisted.getEncryptedMtlsKeystore()).startsWith("{ENC}");
        assertThat(persisted.getEncryptedMtlsPassword()).startsWith("{ENC}");
        assertThat(persisted.getEncryptedWssKeystore()).startsWith("{ENC}");
        assertThat(persisted.getEncryptedWssPassword()).startsWith("{ENC}");
        assertThat(persisted.getEncryptedClientSecret()).startsWith("{ENC}");

        assertThat(vault.verifyCustomClientSecret("FAKE-OLIS-CUSTOM-SECRET")).isTrue();
        assertThat(vault.verifyCustomClientSecret("FAKE-WRONG-SECRET")).isFalse();

        OlisDecryptedSoapCredentials decrypted = vault.loadDecryptedSoapCredentials();
        assertThat(decrypted.getMtlsKeystoreBytes()).isEqualTo(km.pkcs12Bytes());
        assertThat(decrypted.getMtlsPassword()).isEqualTo(km.password().toCharArray());
        decrypted.close();
        assertThat(decrypted.getMtlsPassword()).containsOnly('\0');
    }

    @Test
    void shouldFailClosedBeforeEnabling_whenOneIdProfileUnavailableForFhirOrSoapCertsMissing() {
        OlisCredentialVaultService noOneIdVault = new OlisCredentialVaultService(
                configDao, securityInfoManager, () -> false, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        OlisConfigUpdateRequest fhirReq = new OlisConfigUpdateRequest();
        fhirReq.setEnabled(true);
        fhirReq.setFhirEnabled(true);
        fhirReq.setHl7SoapEnabled(false);

        assertThatThrownBy(() -> noOneIdVault.saveConfigInternal(fhirReq, "999998"))
                .isInstanceOf(OlisCredentialVaultException.class)
                .hasMessageContaining("ONE ID");

        OlisConfigUpdateRequest soapReq = new OlisConfigUpdateRequest();
        soapReq.setEnabled(true);
        soapReq.setFhirEnabled(false);
        soapReq.setHl7SoapEnabled(true);
        soapReq.setSoapEndpointUrl("https://olis.pst.ehealthontario.ca/HIAL/OLIS");

        assertThatThrownBy(() -> noOneIdVault.saveConfigInternal(soapReq, "999998"))
                .isInstanceOf(OlisCredentialVaultException.class)
                .hasMessageContaining("mTLS");
    }
}
