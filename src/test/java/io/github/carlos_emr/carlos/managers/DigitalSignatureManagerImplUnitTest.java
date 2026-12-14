/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.utility.ClinicFacilityFallback;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.mock.web.MockHttpSession;
import io.github.carlos_emr.carlos.commn.dao.DigitalSignatureDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DigitalSignatureManagerImpl#getDigitalSignature(int)} decrypt-failure
 * behavior.
 *
 * <p>Pins the magic-byte fallback: when {@link EncryptionUtils#decrypt(byte[])} fails the entity is
 * never re-encrypted/persisted (the old destructive double-encrypt bug), and the stored bytes are
 * only returned when they really look like a raster image — otherwise the image is nulled so the
 * signature servlet 404s instead of streaming ciphertext as image/jpeg.</p>
 */
@Tag("unit")
@Tag("manager")
@DisplayName("DigitalSignatureManagerImpl signature reads and writes")
class DigitalSignatureManagerImplUnitTest {

    private static final int SIGNATURE_ID = 42;

    // Minimal valid PNG magic prefix (89 50 4E 47) padded past the 4-byte sniff window.
    private static final byte[] PNG_MAGIC =
            {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

    @Test
    @DisplayName("metadata reads require the source-verified owner for imported signatures")
    void shouldUseReadableMetadata_forLegacyCallers() {
        DigitalSignatureDao dao = mock(DigitalSignatureDao.class);
        DigitalSignatureManagerImpl manager = new DigitalSignatureManagerImpl(dao);
        DigitalSignature resolved = new DigitalSignature();
        resolved.setDemographicId(7);
        when(dao.findReadableMetadataById(SIGNATURE_ID)).thenReturn(resolved);

        assertThat(manager.getDigitalSignatureMetadata(SIGNATURE_ID)).isSameAs(resolved);
        verify(dao, never()).findMetadataById(SIGNATURE_ID);
    }

    @Test
    @DisplayName("new signatures still require a real patient after the -1 import migration")
    void shouldRejectNewSignature_whenPatientIsUnassigned() {
        DigitalSignatureDao dao = mock(DigitalSignatureDao.class);
        DigitalSignatureManagerImpl manager = new DigitalSignatureManagerImpl(dao);
        for (Integer patient : new Integer[] {null, -1, 0}) {
            assertThatThrownBy(() -> manager.saveDigitalSignature(
                    1, "999998", patient, PNG_MAGIC, ModuleType.CONSULTATION))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        verify(dao, never()).persist(any());
    }

    @Test
    @DisplayName("should keep stored bytes and never persist when decrypt fails but bytes are image magic")
    void shouldKeepStoredBytes_whenDecryptFailsButBytesAreImageMagic() {
        DigitalSignatureDao dao = mock(DigitalSignatureDao.class);
        DigitalSignature stored = new DigitalSignature();
        stored.setSignatureImage(PNG_MAGIC);
        when(dao.findDetached(SIGNATURE_ID)).thenReturn(stored);

        DigitalSignatureManagerImpl manager = new DigitalSignatureManagerImpl(dao);

        try (MockedStatic<EncryptionUtils> encryption = mockStatic(EncryptionUtils.class)) {
            encryption.when(() -> EncryptionUtils.decrypt(any(byte[].class)))
                    .thenThrow(new RuntimeException("key unavailable"));

            DigitalSignature result = manager.getDigitalSignature(SIGNATURE_ID);

            // Legacy plaintext image: undecryptable, but the bytes look like a real PNG, so return
            // them unchanged rather than nulling a usable signature.
            assertThat(result).isNotNull();
            assertThat(result.getSignatureImage()).isEqualTo(PNG_MAGIC);
        }

        // The record must NOT be re-encrypted/persisted on the decrypt-failure path.
        verify(dao, never()).merge(any());
        verify(dao, never()).persist(any());
        verify(dao, never()).flush();
    }

    @Test
    @DisplayName("should null the image when decrypt fails and bytes are not image magic")
    void shouldNullImage_whenDecryptFailsAndBytesAreNotImageMagic() {
        DigitalSignatureDao dao = mock(DigitalSignatureDao.class);
        DigitalSignature stored = new DigitalSignature();
        // Undecryptable ciphertext that is NOT a known raster-image magic number.
        stored.setSignatureImage(new byte[] {0x01, 0x02, 0x03, 0x04, 0x05, 0x06});
        when(dao.findDetached(SIGNATURE_ID)).thenReturn(stored);

        DigitalSignatureManagerImpl manager = new DigitalSignatureManagerImpl(dao);

        try (MockedStatic<EncryptionUtils> encryption = mockStatic(EncryptionUtils.class)) {
            encryption.when(() -> EncryptionUtils.decrypt(any(byte[].class)))
                    .thenThrow(new RuntimeException("key unavailable"));

            DigitalSignature result = manager.getDigitalSignature(SIGNATURE_ID);

            // Genuinely-encrypted record whose key is unavailable: null the image so the render
            // fails honestly instead of streaming garbage as a valid image.
            assertThat(result).isNotNull();
            assertThat(result.getSignatureImage()).isNull();
        }

        verify(dao, never()).merge(any());
        verify(dao, never()).persist(any());
        verify(dao, never()).flush();
    }

    @Test
    @DisplayName("should return decrypted bytes when decrypt succeeds")
    void shouldReturnDecryptedBytes_whenDecryptSucceeds() {
        DigitalSignatureDao dao = mock(DigitalSignatureDao.class);
        byte[] ciphertext = {(byte) 0xAA, (byte) 0xBB, (byte) 0xCC};
        byte[] plaintext = {0x10, 0x20, 0x30};
        DigitalSignature stored = new DigitalSignature();
        stored.setSignatureImage(ciphertext);
        when(dao.findDetached(SIGNATURE_ID)).thenReturn(stored);

        DigitalSignatureManagerImpl manager = new DigitalSignatureManagerImpl(dao);

        try (MockedStatic<EncryptionUtils> encryption = mockStatic(EncryptionUtils.class)) {
            encryption.when(() -> EncryptionUtils.decrypt(any(byte[].class)))
                    .thenReturn(plaintext);

            DigitalSignature result = manager.getDigitalSignature(SIGNATURE_ID);

            assertThat(result).isNotNull();
            assertThat(result.getSignatureImage()).isEqualTo(plaintext);
        }
    }

    @Test
    @DisplayName("should read a stored value as decrypted, legacy plaintext or unreadable")
    void shouldReadEachStoredForm_throughTheOneDecryptionPath() {
        byte[] ciphertext = {(byte) 0xAA, (byte) 0xBB, (byte) 0xCC};
        byte[] plaintext = {0x10, 0x20, 0x30};
        try (MockedStatic<EncryptionUtils> encryption = mockStatic(EncryptionUtils.class)) {
            encryption.when(() -> EncryptionUtils.decrypt(ciphertext)).thenReturn(plaintext);
            encryption.when(() -> EncryptionUtils.decrypt(PNG_MAGIC))
                    .thenThrow(new RuntimeException("not ciphertext"));
            byte[] opaque = {0x01, 0x02, 0x03, 0x04, 0x05};
            encryption.when(() -> EncryptionUtils.decrypt(opaque))
                    .thenThrow(new RuntimeException("key unavailable"));

            var decrypted = DigitalSignatureManagerImpl.readStoredImage(ciphertext);
            assertThat(decrypted.form()).isEqualTo(DigitalSignatureManagerImpl.StoredImageForm.DECRYPTED);
            assertThat(decrypted.image()).isEqualTo(plaintext);

            var legacy = DigitalSignatureManagerImpl.readStoredImage(PNG_MAGIC);
            assertThat(legacy.form()).isEqualTo(DigitalSignatureManagerImpl.StoredImageForm.LEGACY_PLAINTEXT);
            assertThat(legacy.image()).isEqualTo(PNG_MAGIC);

            var unreadable = DigitalSignatureManagerImpl.readStoredImage(opaque);
            assertThat(unreadable.form()).isEqualTo(DigitalSignatureManagerImpl.StoredImageForm.UNREADABLE);
            assertThat(unreadable.image()).isNull();
            assertThat(unreadable.failure()).hasMessage("key unavailable");
        }
    }

    @Test
    @DisplayName("should decrypt a value the signature key encrypted, as the chart and the export read it")
    void shouldDecryptAStoredSignature_withTheConfiguredKey() throws Exception {
        var props = io.github.carlos_emr.CarlosProperties.getInstance();
        boolean had = props.containsKey(EncryptionUtils.SECRET_KEY_ENV_VAR);
        Object previousKey = props.get(EncryptionUtils.SECRET_KEY_ENV_VAR);
        var specField = EncryptionUtils.class.getDeclaredField("SECRET_KEY_SPEC");
        specField.setAccessible(true);
        Object previousSpec = specField.get(null);
        try {
            props.setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, EncryptionUtils.generateSecretKey());
            EncryptionUtils.prepareSecretKeySpec();
            byte[] stored = EncryptionUtils.encrypt(PNG_MAGIC);

            var read = DigitalSignatureManagerImpl.readStoredImage(stored);

            assertThat(read.form()).isEqualTo(DigitalSignatureManagerImpl.StoredImageForm.DECRYPTED);
            assertThat(read.image()).isEqualTo(PNG_MAGIC);
        } finally {
            if (had) props.put(EncryptionUtils.SECRET_KEY_ENV_VAR, previousKey);
            else props.remove(EncryptionUtils.SECRET_KEY_ENV_VAR);
            specField.set(null, previousSpec);
        }
    }
    @Test
    @DisplayName("should save the pad capture of a request id issued to the session")
    void shouldSavePadCapture_whenRequestIdWasIssuedToSession() throws Exception {
        DigitalSignatureDao dao = mock(DigitalSignatureDao.class);
        MockHttpSession session = new MockHttpSession();
        String requestId = DigitalSignatureUtils.generateSignatureRequestId(session);
        Path capture = Path.of(DigitalSignatureUtils.getTempFilePath(requestId));
        Files.write(capture, PNG_MAGIC);

        try (MockedStatic<EncryptionUtils> encryption = mockStatic(EncryptionUtils.class);
             MockedStatic<SpringUtils> _ = signaturesEnabled();
             MockedStatic<ClinicFacilityFallback> clinic = mockStatic(ClinicFacilityFallback.class)) {
            encryption.when(() -> EncryptionUtils.encrypt(any(byte[].class))).thenReturn(new byte[] {9});
            clinic.when(ClinicFacilityFallback::getDefaultFacilityId).thenReturn(11);

            DigitalSignature saved = new DigitalSignatureManagerImpl(dao)
                    .processAndSaveDigitalSignature(loggedInInfo(session), requestId, 1373, ModuleType.PRESCRIPTION);

            assertThat(saved).isNotNull();
            assertThat(saved.getDemographicId()).isEqualTo(1373);
            assertThat(saved.getProviderNo()).isEqualTo("999998");
            assertThat(saved.getFacilityId()).isEqualTo(11);
            assertThat(saved.getModuleType()).isEqualTo(ModuleType.PRESCRIPTION);
            verify(dao).persist(same(saved));
        } finally {
            Files.deleteIfExists(capture);
        }
    }

    @Test
    @DisplayName("should save nothing for a request id issued to another session")
    void shouldSaveNothing_whenRequestIdBelongsToAnotherSession() throws Exception {
        DigitalSignatureDao dao = mock(DigitalSignatureDao.class);
        String otherSessionsId = DigitalSignatureUtils.generateSignatureRequestId(new MockHttpSession());
        Path capture = Path.of(DigitalSignatureUtils.getTempFilePath(otherSessionsId));
        Files.write(capture, PNG_MAGIC);

        // Signatures are on, so only the session check can be what refuses this capture.
        try (MockedStatic<SpringUtils> _ = signaturesEnabled()) {
            DigitalSignature saved = new DigitalSignatureManagerImpl(dao)
                    .processAndSaveDigitalSignature(loggedInInfo(new MockHttpSession()), otherSessionsId, 1373,
                            ModuleType.PRESCRIPTION);

            assertThat(saved).isNull();
            verify(dao, never()).persist(any());
        } finally {
            Files.deleteIfExists(capture);
        }
    }

    private static LoggedInInfo loggedInInfo(MockHttpSession session) {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(loggedInInfo.getSession()).thenReturn(session);
        return loggedInInfo;
    }

    /** Turns the clinic's digital-signature preference on for the manager; close it after the test. */
    private static MockedStatic<SpringUtils> signaturesEnabled() {
        SystemPreferencesDao preferences = mock(SystemPreferencesDao.class);
        when(preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_digital_signatures))
                .thenReturn(true);
        MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        springUtils.when(() -> SpringUtils.getBean(SystemPreferencesDao.class)).thenReturn(preferences);
        return springUtils;
    }
}
