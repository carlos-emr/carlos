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
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.commn.dao.DigitalSignatureDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("security")
class DigitalSignatureUtilsUnitTest extends CarlosUnitTestBase {
    private final MockHttpSession session = new MockHttpSession();

    @Test
    void shouldIsolateDrafts_bySessionAndProviderAndCleanUpOnLogout() throws Exception {
        String token = DigitalSignatureUtils.issue(session, "999998", ModuleType.PRESCRIPTION, 42);
        assertThat(token).matches("[0-9a-f]{32}").isNotEqualTo(
                DigitalSignatureUtils.issue(session, "999998", ModuleType.PRESCRIPTION, 42));
        assertThat(DigitalSignatureUtils.find(session, "999997", token)).isNull();
        assertThat(DigitalSignatureUtils.find(new MockHttpSession(), "999998", token)).isNull();
        var capture = DigitalSignatureUtils.find(session, "999998", token);
        assertThat(capture.read()).isNull();
        capture.write(new byte[]{1, 2, 3});
        Path path = (Path) ReflectionTestUtils.getField(capture, "file");
        assertThat(Files.getPosixFilePermissions(path.getParent())).isEqualTo(PosixFilePermissions.fromString("rwx------"));
        assertThat(Files.getPosixFilePermissions(path)).isEqualTo(PosixFilePermissions.fromString("rw-------"));
        assertThat(capture.read()).containsExactly(1, 2, 3);
        session.invalidate();
        assertThat(path).doesNotExist();
        assertThat(path.getParent()).doesNotExist();
        assertThat(capture.read()).isNull();
        assertThat(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY).isEqualTo("signatureRequestId");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {7, 300000})
    void shouldEncryptExactlyOnce_andRemoveTheDraftAfterPersistence(int size) throws Exception {
        var dao = mock(DigitalSignatureDao.class);
        registerMock(DigitalSignatureManager.class, new DigitalSignatureManagerImpl(dao));
        var permissions = createAndRegisterMock(SecurityInfoManager.class);
        var actor = mock(LoggedInInfo.class);
        when(actor.getSession()).thenReturn(session);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        var facility = mock(Facility.class);
        when(actor.getCurrentFacility()).thenReturn(facility);
        when(facility.isEnableDigitalSignatures()).thenReturn(true);
        when(permissions.hasPrivilege(actor, "_eform", "w", (String) null)).thenReturn(true);
        when(permissions.hasPrivilege(actor, "_eform", "w", "42")).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        String token = DigitalSignatureUtils.issue(session, "999998", ModuleType.E_FORM, 42);
        var capture = DigitalSignatureUtils.find(session, "999998", token);
        byte[] payload = new byte[size];
        new java.security.SecureRandom().nextBytes(payload);
        capture.write(payload);
        Path path = (Path) ReflectionTestUtils.getField(capture, "file");
        var savedKey = ReflectionTestUtils.getField(EncryptionUtils.class, "SECRET_KEY_SPEC");
        try {
            var key = javax.crypto.KeyGenerator.getInstance("AES").generateKey();
            ReflectionTestUtils.setField(EncryptionUtils.class, "SECRET_KEY_SPEC",
                    new javax.crypto.spec.SecretKeySpec(key.getEncoded(), "AES"));
            DigitalSignature saved = DigitalSignatureUtils.storeDigitalSignatureFromTempFileToDB(actor, token, 42);
            assertThat(saved.getSignatureImage()).isNotEqualTo(payload);
            assertThat(EncryptionUtils.decrypt(saved.getSignatureImage())).isEqualTo(payload);
            assertThat(saved.getModuleType()).isEqualTo(ModuleType.E_FORM);
            verify(dao).persist(saved);
            assertThat(path).doesNotExist();
            assertThat(DigitalSignatureUtils.storeDigitalSignatureFromTempFileToDB(actor, token, 42)).isNull();
        } finally {
            ReflectionTestUtils.setField(EncryptionUtils.class, "SECRET_KEY_SPEC", savedKey);
            session.invalidate();
        }
    }
}
