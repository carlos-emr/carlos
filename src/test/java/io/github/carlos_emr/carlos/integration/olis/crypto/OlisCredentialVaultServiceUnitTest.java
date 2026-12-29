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
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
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
                configDao, securityInfoManager, hl7Offered(), () -> true, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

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
                configDao, securityInfoManager, hl7Offered(), () -> true, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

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
                configDao, securityInfoManager, hl7Offered(), () -> false, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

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

    @Test
    void shouldSaveFhirOnlyAndKeepStoredHl7Values_whenTheReleaseDoesNotOfferHl7() {
        OlisConfig older = storedConfig.get();
        older.setHl7SoapEnabled(true);
        older.setSoapEndpointUrl("https://olis.example.invalid/HIAL/OLIS");
        older.setSendingApplication("FAKE-APP");
        older.setSendingFacility("FAKE-FACILITY");
        older.setHicId("FAKE-HIC");
        older.setHicName("FAKE HIC NAME");
        older.setPollIntervalMinutes(45);
        older.setMaxResponseBytes(1_000_000);
        older.setOutageAlertThreshold(7);
        older.setEncryptedMtlsKeystore("{ENC}FAKE-MTLS");
        older.setTruststorePem("FAKE-PEM");
        OlisConfigUpdateRequest posted = new OlisConfigUpdateRequest();
        posted.setEnabled(true);
        posted.setFhirEnabled(true);
        posted.setHl7SoapEnabled(true);
        posted.setConnectTimeoutSeconds(12);
        posted.setReadTimeoutSeconds(34);
        posted.setMtlsKeystoreBase64("not a keystore");
        posted.setTruststorePem("not a certificate");

        OlisVaultStatus status = releaseVault().saveConfigInternal(posted, "999998");

        assertThat(status.enabled()).isTrue();
        assertThat(status.fhirEnabled()).isTrue();
        assertThat(status.hl7SoapEnabled()).isFalse();
        OlisConfig saved = storedConfig.get();
        assertThat(saved.isHl7SoapEnabled()).isFalse();
        assertThat(saved.getConnectTimeoutSeconds()).isEqualTo(12);
        assertThat(saved.getReadTimeoutSeconds()).isEqualTo(34);
        assertThat(saved.getSoapEndpointUrl()).isEqualTo("https://olis.example.invalid/HIAL/OLIS");
        assertThat(saved.getSendingApplication()).isEqualTo("FAKE-APP");
        assertThat(saved.getSendingFacility()).isEqualTo("FAKE-FACILITY");
        assertThat(saved.getHicId()).isEqualTo("FAKE-HIC");
        assertThat(saved.getHicName()).isEqualTo("FAKE HIC NAME");
        assertThat(saved.getPollIntervalMinutes()).isEqualTo(45);
        assertThat(saved.getMaxResponseBytes()).isEqualTo(1_000_000);
        assertThat(saved.getOutageAlertThreshold()).isEqualTo(7);
        assertThat(saved.getEncryptedMtlsKeystore()).isEqualTo("{ENC}FAKE-MTLS");
        assertThat(saved.getTruststorePem()).isEqualTo("FAKE-PEM");
    }

    @Test
    void shouldRefuseToEnableOlis_whenOnlyTheHl7SwitchIsPosted() {
        OlisConfigUpdateRequest posted = new OlisConfigUpdateRequest();
        posted.setEnabled(true);
        posted.setHl7SoapEnabled(true);

        assertThatThrownBy(() -> releaseVault().saveConfigInternal(posted, "999998"))
                .isInstanceOf(OlisCredentialVaultException.class)
                .hasMessageContaining("FHIR R4");
        assertThat(storedConfig.get().isEnabled()).isFalse();
    }

    @Test
    void shouldTreatAStoredHl7SwitchAsOff_whenTheReleaseDoesNotOfferHl7() throws Exception {
        OlisHl7AndSoapUnitTest.TestKeyMaterial km = OlisHl7AndSoapUnitTest.generateEphemeralTestMaterial();
        String ksBase64 = Base64.getEncoder().encodeToString(km.pkcs12Bytes());
        OlisConfigUpdateRequest complete = new OlisConfigUpdateRequest();
        complete.setEnabled(true);
        complete.setHl7SoapEnabled(true);
        complete.setSoapEndpointUrl("https://olis.pst.ehealthontario.ca/HIAL/OLIS");
        complete.setMtlsKeystoreBase64(ksBase64);
        complete.setMtlsPassword(km.password());
        complete.setWssKeystoreBase64(ksBase64);
        complete.setWssPassword(km.password());
        complete.setTruststorePem(km.certPem());
        new OlisCredentialVaultService(configDao, securityInfoManager, hl7Offered(), () -> true,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)).saveConfigInternal(complete, "999998");
        assertThat(storedConfig.get().isHl7SoapEnabled()).isTrue();

        assertThat(releaseVault().getStatus().hl7SoapEnabled()).isFalse();
        assertThatThrownBy(() -> releaseVault().loadDecryptedSoapCredentials())
                .isInstanceOf(OlisCredentialVaultException.class)
                .hasMessageContaining("not offered");
    }

    /** The vault as the application wires it on an Ontario site. */
    private OlisCredentialVaultService releaseVault() {
        return new OlisCredentialVaultService(
                configDao, securityInfoManager, new OlisFeatureAvailability(() -> "ON"), () -> true,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    /** Opens the closed HL7 transport, so that the code kept behind it stays tested. */
    private static OlisFeatureAvailability hl7Offered() {
        return new OlisFeatureAvailability(() -> "ON") {
            @Override
            public boolean isHl7TransportOffered() {
                return true;
            }
        };
    }
}
