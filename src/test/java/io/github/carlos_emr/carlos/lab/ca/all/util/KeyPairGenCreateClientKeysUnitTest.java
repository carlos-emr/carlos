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
package io.github.carlos_emr.carlos.lab.ca.all.util;

import io.github.carlos_emr.carlos.commn.dao.OscarKeyDao;
import io.github.carlos_emr.carlos.commn.dao.PublicKeyDao;
import io.github.carlos_emr.carlos.commn.model.OscarKey;
import io.github.carlos_emr.carlos.commn.model.PublicKey;
import io.github.carlos_emr.carlos.lab.ca.all.util.KeyPairGen.ClientKeyStatus;
import io.github.carlos_emr.carlos.lab.ca.all.util.KeyPairGen.ClientKeys;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link KeyPairGen#createClientKeys(String, String)}: a client key pair is stored
 * only once the CARLOS ("oscar") key pair exists, so a refused attempt leaves the service name
 * free for a retry (issue #6009).
 *
 * <p>Kept apart from {@code KeyPairGenUnitTest}, which covers key size and {@code getPublic()}.</p>
 *
 * @since 2026-11-09
 */
@Tag("unit")
@Tag("fast")
@Tag("lab")
@DisplayName("KeyPairGen.createClientKeys")
class KeyPairGenCreateClientKeysUnitTest extends CarlosUnitTestBase {

    private static final String SERVICE = "fake-lab.client";
    // A real pair: the server's key is tried out before a client key is stored.
    private static String carlosPublicKey;
    private static String carlosPrivateKey;

    @Mock
    private PublicKeyDao mockPublicKeyDao;

    @Mock
    private OscarKeyDao mockOscarKeyDao;

    @BeforeAll
    static void generateCarlosFixtureKeys() throws NoSuchAlgorithmException {
        KeyPair pair = newKeyPair();
        carlosPublicKey = Base64.getMimeEncoder().encodeToString(pair.getPublic().getEncoded());
        carlosPrivateKey = Base64.getMimeEncoder().encodeToString(pair.getPrivate().getEncoded());
    }

    private static KeyPair newKeyPair() throws NoSuchAlgorithmException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        registerMock(PublicKeyDao.class, mockPublicKeyDao);
        registerMock(OscarKeyDao.class, mockOscarKeyDao);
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
        try (LogCapture logs = LogCapture.forLogger(KeyPairGen.class)) {
            result = KeyPairGen.createClientKeys(SERVICE, "CML");
            // An install that has not created its CARLOS key yet is an expected state, not an error.
            assertThat(logs.events()).isEmpty();
        }

        assertThat(result.status()).isEqualTo(ClientKeyStatus.CARLOS_KEY_MISSING);
        assertThat(result.clientPrivateKey()).isNull();
        assertThat(result.carlosPublicKey()).isNull();
        verifyNoInteractions(mockPublicKeyDao);
    }

    @Test
    @DisplayName("should store the client key and return both keys when the CARLOS key exists")
    void shouldReturnBothKeys_whenCarlosKeyExists() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(carlosPublicKey));

        ClientKeys result = KeyPairGen.createClientKeys(SERVICE, "CML");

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

        ClientKeys refused = KeyPairGen.createClientKeys(SERVICE, "CML");
        verifyNoInteractions(mockPublicKeyDao);
        ClientKeys retried = KeyPairGen.createClientKeys(SERVICE, "CML");

        assertThat(refused.status()).isEqualTo(ClientKeyStatus.CARLOS_KEY_MISSING);
        assertThat(retried.status()).isEqualTo(ClientKeyStatus.CREATED);
        verify(mockPublicKeyDao).persist(any(PublicKey.class));
    }

    @Test
    void shouldStoreNothing_whenCarlosKeyHalvesComeFromDifferentPairs() throws NoSuchAlgorithmException {
        String otherPublicKey = Base64.getEncoder().encodeToString(newKeyPair().getPublic().getEncoded());
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(otherPublicKey));

        ClientKeys result;
        try (LogCapture logs = LogCapture.forLogger(KeyPairGen.class)) {
            result = KeyPairGen.createClientKeys(SERVICE, "CML");
            // No key material and no provider detail reaches the log.
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage()).isEqualTo("The stored CARLOS key pair is damaged");
                assertThat(event.getThrown()).isNull();
            });
        }

        assertThat(result.status()).isEqualTo(ClientKeyStatus.FAILED);
        assertThat(result.clientPrivateKey()).isNull();
        assertThat(result.carlosPublicKey()).isNull();
        verifyNoInteractions(mockPublicKeyDao);
    }

    @Test
    @DisplayName("should report a failure, not a missing key, when the CARLOS key cannot be read")
    void shouldReportFailure_whenCarlosKeyLookupFails() {
        IllegalStateException failure = new IllegalStateException("Synthetic database failure");
        when(mockOscarKeyDao.find("oscar")).thenThrow(failure);

        ClientKeys result;
        try (LogCapture logs = LogCapture.forLogger(KeyPairGen.class)) {
            result = KeyPairGen.createClientKeys(SERVICE, "CML");
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage()).isEqualTo("Could not read the CARLOS key pair");
                assertThat(event.getThrown()).isSameAs(failure);
            });
        }

        assertThat(result.status()).isEqualTo(ClientKeyStatus.FAILED);
        verifyNoInteractions(mockPublicKeyDao);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    @DisplayName("should store nothing when the stored CARLOS key has no public key")
    void shouldStoreNothing_whenCarlosPublicKeyBlank(String publicKey) {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(publicKey));

        ClientKeys result;
        try (LogCapture logs = LogCapture.forLogger(KeyPairGen.class)) {
            result = KeyPairGen.createClientKeys(SERVICE, "CML");
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage())
                        .isEqualTo("The CARLOS key pair is stored without a public key");
            });
        }

        assertThat(result.status()).isEqualTo(ClientKeyStatus.FAILED);
        assertThat(result.carlosPublicKey()).isNull();
        verifyNoInteractions(mockPublicKeyDao);
    }

    @Test
    @DisplayName("should report a failure without keys when the client key cannot be stored")
    void shouldReportFailure_whenClientKeyNotStored() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(carlosPublicKey));
        doThrow(new IllegalStateException("Synthetic duplicate service")).when(mockPublicKeyDao).persist(any(PublicKey.class));

        ClientKeys result = KeyPairGen.createClientKeys(SERVICE, "CML");

        assertThat(result.status()).isEqualTo(ClientKeyStatus.FAILED);
        assertThat(result.clientPrivateKey()).isNull();
        assertThat(result.carlosPublicKey()).isNull();
    }

    @Test
    @DisplayName("should refuse the oscar service name, which names the CARLOS key pair")
    void shouldRefuseOscarName_forClientKeys() {
        assertThatThrownBy(() -> KeyPairGen.createClientKeys("oscar", "CML"))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(mockOscarKeyDao, mockPublicKeyDao);
    }

    @Test
    @DisplayName("should leave the private key out of the result's string form")
    void shouldOmitPrivateKey_fromToString() {
        when(mockOscarKeyDao.find("oscar")).thenReturn(carlosKey(carlosPublicKey));

        ClientKeys result = KeyPairGen.createClientKeys(SERVICE, "CML");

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
        assertThatThrownBy(() -> new ClientKeys(ClientKeyStatus.FAILED, null, carlosPublicKey))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClientKeys(null, null, null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(new ClientKeys(ClientKeyStatus.FAILED, null, null).status()).isEqualTo(ClientKeyStatus.FAILED);
        assertThat(new ClientKeys(ClientKeyStatus.CREATED, "FAKE-client-private-key", carlosPublicKey).carlosPublicKey())
                .isEqualTo(carlosPublicKey);
    }
}
