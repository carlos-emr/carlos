/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 * <p>
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeyStatus;
import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeys;
import io.github.carlos_emr.carlos.commn.dao.OscarKeyDao;
import io.github.carlos_emr.carlos.commn.dao.PublicKeyDao;
import io.github.carlos_emr.carlos.commn.model.OscarKey;
import io.github.carlos_emr.carlos.commn.model.PublicKey;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The key pair of a program is stored only once the key pair of CARLOS exists and works, so that a refused attempt
 * leaves the name free for a retry (#6009).
 *
 * @since 2026-11-09
 */
@Tag("unit")
@Tag("fast")
@Tag("lab")
@DisplayName("Key pairs of the programs that upload labs")
class LabKeyPairServiceUnitTest {

    private static final String SERVICE = "fake-lab.client";
    // A real pair: the server's key is tried out before a client key is stored.
    private static String carlosPublicKey;
    private static String carlosPrivateKey;

    private final PublicKeyDao mockPublicKeyDao = mock(PublicKeyDao.class);
    private final OscarKeyDao mockOscarKeyDao = mock(OscarKeyDao.class);
    private final LabKeyPairService keys = new LabKeyPairService(mockOscarKeyDao, mockPublicKeyDao);
    private final LoggedInInfo user = new LoggedInInfo();
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void watchTheAuditLog() {
        audit = mockStatic(LogAction.class);
    }

    @AfterEach
    void releaseTheAuditLog() {
        audit.close();
    }

    @BeforeAll
    static void generateCarlosFixtureKeys() throws NoSuchAlgorithmException {
        KeyPair pair = newKeyPair();
        carlosPublicKey = Base64.getMimeEncoder().encodeToString(pair.getPublic().getEncoded());
        carlosPrivateKey = Base64.getMimeEncoder().encodeToString(pair.getPrivate().getEncoded());
    }

    @Test
    void shouldStoreNothing_whenTheProgramToMatchIsUnknown() {
        assertThat(keys.matchSpecialist(SERVICE, 7)).isFalse();

        verify(mockPublicKeyDao, never()).merge(any());
    }

    private static KeyPair newKeyPair() throws NoSuchAlgorithmException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private static OscarKey carlosKey(String publicKey) {
        OscarKey key = new OscarKey();
        key.setName("oscar");
        key.setPublicKey(publicKey);
        key.setPrivateKey(carlosPrivateKey);
        return key;
    }

    @Test
    @DisplayName("should store nothing and report the missing CARLOS key when it has not been created")
    void shouldStoreNothing_whenCarlosKeyMissing() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(null);

        ClientKeys result;
        try (LogCapture logs = LogCapture.forLogger(LabKeyPairService.class)) {
            result = keys.createClientKeys(user, SERVICE, "CML");
            // An install that has not created its CARLOS key yet is an expected state, not an error.
            assertThat(logs.events()).isEmpty();
        }

        assertThat(result.status()).isEqualTo(ClientKeyStatus.CARLOS_KEY_MISSING);
        assertThat(result.clientPrivateKey()).isNull();
        assertThat(result.carlosPublicKey()).isNull();
        verify(mockPublicKeyDao, never()).persist(any());
    }

    @Test
    @DisplayName("should store the client key and return both keys when the CARLOS key exists")
    void shouldReturnBothKeys_whenCarlosKeyExists() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(carlosPublicKey));

        ClientKeys result = keys.createClientKeys(user, SERVICE, "CML");

        assertThat(result.status()).isEqualTo(ClientKeyStatus.CREATED);
        ArgumentCaptor<PublicKey> stored = ArgumentCaptor.forClass(PublicKey.class);
        verify(mockPublicKeyDao).persist(stored.capture());
        assertThat(stored.getValue().getService()).isEqualTo(SERVICE);
        assertThat(stored.getValue().getType()).isEqualTo("CML");
        assertThat(result.clientPrivateKey()).isNotBlank().isEqualTo(stored.getValue().getBase64EncodedPrivateKey());
        assertThat(Base64.getDecoder().decode(result.carlosPublicKey()))
                .isEqualTo(Base64.getMimeDecoder().decode(carlosPublicKey));
    }

    @Test
    @DisplayName("should create the client key on a retry once the CARLOS key has been created")
    void shouldCreateClientKey_whenRetriedAfterCarlosKeyCreated() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(null, carlosKey(carlosPublicKey));

        ClientKeys refused = keys.createClientKeys(user, SERVICE, "CML");
        verify(mockPublicKeyDao, never()).persist(any());
        ClientKeys retried = keys.createClientKeys(user, SERVICE, "CML");

        assertThat(refused.status()).isEqualTo(ClientKeyStatus.CARLOS_KEY_MISSING);
        assertThat(retried.status()).isEqualTo(ClientKeyStatus.CREATED);
        verify(mockPublicKeyDao).persist(any(PublicKey.class));
    }

    @Test
    void shouldStoreNothing_whenCarlosKeyHalvesComeFromDifferentPairs() throws NoSuchAlgorithmException {
        String otherPublicKey = Base64.getEncoder().encodeToString(newKeyPair().getPublic().getEncoded());
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(otherPublicKey));

        ClientKeys result;
        try (LogCapture logs = LogCapture.forLogger(LabKeyPairService.class)) {
            result = keys.createClientKeys(user, SERVICE, "CML");
            // No key material and no provider detail reaches the log.
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage()).isEqualTo("The stored CARLOS key pair is damaged");
                assertThat(event.getThrown()).isNull();
            });
        }

        assertThat(result.status()).isEqualTo(ClientKeyStatus.CARLOS_KEY_UNUSABLE);
        assertThat(result.clientPrivateKey()).isNull();
        assertThat(result.carlosPublicKey()).isNull();
        verify(mockPublicKeyDao, never()).persist(any());
    }

    /** A failed look-up is no missing key: the page must not ask for a key pair that may exist. */
    @Test
    void shouldFail_whenTheCarlosKeyCannotBeRead() {
        IllegalStateException failure = new IllegalStateException("FAKE database failure");
        when(mockOscarKeyDao.find("oscar")).thenThrow(failure);

        assertThatThrownBy(() -> keys.createClientKeys(user, SERVICE, "CML")).isSameAs(failure);

        verify(mockPublicKeyDao, never()).persist(any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    @DisplayName("should store nothing when the stored CARLOS key has no public key")
    void shouldStoreNothing_whenCarlosPublicKeyBlank(String publicKey) {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(publicKey));

        ClientKeys result;
        try (LogCapture logs = LogCapture.forLogger(LabKeyPairService.class)) {
            result = keys.createClientKeys(user, SERVICE, "CML");
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage())
                        .isEqualTo("The CARLOS key pair is stored without a public key");
            });
        }

        assertThat(result.status()).isEqualTo(ClientKeyStatus.CARLOS_KEY_UNUSABLE);
        assertThat(result.carlosPublicKey()).isNull();
        verify(mockPublicKeyDao, never()).persist(any());
    }

    @Test
    void shouldFail_whenTheClientKeyCannotBeStored() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(carlosPublicKey));
        IllegalStateException failure = new IllegalStateException("FAKE database failure");
        doThrow(failure).when(mockPublicKeyDao).persist(any(PublicKey.class));

        assertThatThrownBy(() -> keys.createClientKeys(user, SERVICE, "CML")).isSameAs(failure);
    }

    @Test
    void shouldKeepTheStoredKey_whenTheNameIsTaken() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(carlosPublicKey));
        when(mockPublicKeyDao.find(SERVICE)).thenReturn(new PublicKey());

        assertThat(keys.createClientKeys(user, SERVICE, "CML").status()).isEqualTo(ClientKeyStatus.NAME_TAKEN);

        verify(mockPublicKeyDao, never()).persist(any());
    }

    @Test
    void shouldCreateTheCarlosKeyPair_onlyOnce() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(null, new OscarKey());

        assertThat(keys.createCarlosKeys(user)).isTrue();
        assertThat(keys.createCarlosKeys(user)).isFalse();

        ArgumentCaptor<OscarKey> stored = ArgumentCaptor.forClass(OscarKey.class);
        verify(mockOscarKeyDao).persist(stored.capture());
        assertThat(stored.getValue().getName()).isEqualTo("oscar");
        assertThat(stored.getValue().getPrivateKey()).isNotBlank();
        assertThat(stored.getValue().getPublicKey()).isNotBlank();
    }

    /** The row names the program and its type, never a key. */
    @Test
    void shouldAuditEachNewPair_withoutAKeyInTheRow() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(null, carlosKey(carlosPublicKey));

        keys.createCarlosKeys(user);
        keys.createClientKeys(user, SERVICE, "CML");

        audit.verify(() -> LogAction.addLogStrict(user, LogConst.ADD, "LabKeyPair.add", null, null, "service=oscar"));
        audit.verify(() -> LogAction.addLogStrict(user, LogConst.ADD, "LabKeyPair.add", null, null, "service=" + SERVICE + " type=CML"));
        audit.verifyNoMoreInteractions();
    }

    @Test
    void shouldAuditNothing_whenNoPairWasStored() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(new OscarKey());
        when(mockPublicKeyDao.find(SERVICE)).thenReturn(new PublicKey());

        keys.createCarlosKeys(user);
        keys.createClientKeys(user, SERVICE, "CML");

        audit.verifyNoInteractions();
    }

    @Test
    void shouldGiveTheStoredPairAgain_forARepeatedForm() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(carlosPublicKey));
        ClientKeys first = keys.createClientKeys(user, SERVICE, "CML");
        ArgumentCaptor<PublicKey> stored = ArgumentCaptor.forClass(PublicKey.class);
        verify(mockPublicKeyDao).persist(stored.capture());
        when(mockPublicKeyDao.find(SERVICE)).thenReturn(stored.getValue());

        assertThat(keys.storedClientKeys(SERVICE)).contains(first);
    }

    @Test
    void shouldGiveNoPair_withoutAWorkingPairOnBothSides() {
        PublicKey program = new PublicKey();
        program.setBase64EncodedPrivateKey("FAKEprivate");
        when(mockPublicKeyDao.find(SERVICE)).thenReturn(program);

        assertThat(keys.storedClientKeys("fake-lab.unknown")).isEmpty();
        assertThat(keys.storedClientKeys(SERVICE)).as("no pair of CARLOS").isEmpty();

        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(null));
        assertThat(keys.storedClientKeys(SERVICE)).as("half a pair of CARLOS").isEmpty();
    }

    /** The minimum of NIST SP 800-131A. */
    @Test
    void shouldGenerateRsaKeys_withAtLeast2048Bits() throws Exception {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(carlosPublicKey));

        keys.createClientKeys(user, SERVICE, "CML");

        ArgumentCaptor<PublicKey> stored = ArgumentCaptor.forClass(PublicKey.class);
        verify(mockPublicKeyDao).persist(stored.capture());
        byte[] encoded = Base64.getDecoder().decode(stored.getValue().getBase64EncodedPublicKey());
        RSAPublicKey key = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(encoded));
        assertThat(key.getModulus().bitLength()).isGreaterThanOrEqualTo(2048);
    }

    @Test
    @DisplayName("should refuse the oscar service name, which names the CARLOS key pair")
    void shouldRefuseOscarName_forClientKeys() {
        assertThatThrownBy(() -> keys.createClientKeys(user, "oscar", "CML"))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(mockOscarKeyDao, mockPublicKeyDao);
    }

    @Test
    @DisplayName("should leave the private key out of the result's string form")
    void shouldOmitPrivateKey_fromToString() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(carlosPublicKey));

        ClientKeys result = keys.createClientKeys(user, SERVICE, "CML");

        assertThat(result.toString()).isEqualTo("ClientKeys[status=CREATED]")
                .doesNotContain(result.clientPrivateKey());
    }

    @Test
    @DisplayName("should refuse a result whose keys do not match its status")
    void shouldRefuseResult_whenKeysDoNotMatchStatus() {
        // A CREATED result without keys would have the page write "null" into the key file.
        assertThatThrownBy(() -> new ClientKeys(ClientKeyStatus.CREATED, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClientKeys(ClientKeyStatus.CREATED, "FAKE-client-private-key", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClientKeys(ClientKeyStatus.CARLOS_KEY_MISSING, "FAKE-client-private-key", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClientKeys(ClientKeyStatus.CARLOS_KEY_UNUSABLE, null, carlosPublicKey))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClientKeys(null, null, null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(new ClientKeys(ClientKeyStatus.CARLOS_KEY_UNUSABLE, null, null).status()).isEqualTo(ClientKeyStatus.CARLOS_KEY_UNUSABLE);
        assertThat(new ClientKeys(ClientKeyStatus.CREATED, "FAKE-client-private-key", carlosPublicKey).carlosPublicKey())
                .isEqualTo(carlosPublicKey);
    }
}
