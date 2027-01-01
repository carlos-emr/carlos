/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.commn.dao.DigitalSignatureDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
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
    void shouldCloseTemporaryInkWhenTheContainerPassivatesTheSession() throws Exception {
        var key = DigitalSignatureUtils.issue(session, "999998", ModuleType.PRESCRIPTION, 42);
        var draft = DigitalSignatureUtils.find(session, "999998", key);
        draft.write(new byte[] {1, 2, 3});
        var owner = (jakarta.servlet.http.HttpSessionActivationListener)
                session.getAttribute(DigitalSignatureUtils.class.getName());
        owner.sessionWillPassivate(new jakarta.servlet.http.HttpSessionEvent(session));
        assertThat(draft.read()).isNull();
        assertThat(DigitalSignatureUtils.find(session, "999998", key)).isNull();
        var persisted = (java.io.Serializable) owner;
        var restored = org.apache.commons.lang3.SerializationUtils.roundtrip(persisted);
        assertThat(restored).isNotSameAs(persisted).isInstanceOf(jakarta.servlet.http.HttpSessionActivationListener.class);
        session.setAttribute(DigitalSignatureUtils.class.getName(), restored);
        var next = DigitalSignatureUtils.issue(session, "999998", ModuleType.PRESCRIPTION, 42);
        assertThat(DigitalSignatureUtils.find(session, "999998", next)).isNotNull();
        assertThat(DigitalSignatureUtils.find(session, "999998", key)).isNull();
        session.invalidate();
    }

    @Test
    void shouldRejectAnIncompleteCaptureContextBeforeOpeningADraft() {
        org.assertj.core.api.Assertions.assertThatIllegalArgumentException().isThrownBy(
                () -> DigitalSignatureUtils.issue(session, "999998", ModuleType.PRESCRIPTION, 0));
        assertThat(session.getAttribute(DigitalSignatureUtils.class.getName())).isNull();
    }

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
        var channel = (java.nio.channels.SeekableByteChannel) ReflectionTestUtils.getField(capture, "channel");
        assertThat(channel.isOpen()).isTrue();
        assertThat(ReflectionTestUtils.getField(capture, "file")).isNull();
        assertThat(ReflectionTestUtils.getField(capture, "directory")).isNull();
        assertThat(capture.beginUpload()).isTrue();
        assertThat(capture.beginUpload()).isFalse();
        capture.endUpload();
        assertThat(capture.read()).containsExactly(1, 2, 3);
        session.invalidate();
        assertThat(channel.isOpen()).isFalse();
        assertThat(capture.read()).isNull();
        assertThat(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY).isEqualTo("signatureRequestId");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {7, 300000})
    void shouldEncryptExactlyOnce_andRemoveTheDraftAfterPersistence(int size) throws Exception {
        var dao = mock(DigitalSignatureDao.class);
        var permissions = createAndRegisterMock(SecurityInfoManager.class);
        var settings = createAndRegisterMock(SystemPreferencesDao.class);
        registerMock(DigitalSignatureManager.class, new DigitalSignatureManagerImpl(dao, settings, permissions));
        var actor = mock(LoggedInInfo.class);
        when(actor.getSession()).thenReturn(session);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        when(settings.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_digital_signatures))
                .thenReturn(true);
        when(permissions.hasPrivilege(actor, "_eform", "w", (String) null)).thenReturn(true);
        when(permissions.hasPrivilege(actor, "_eform", "w", "42")).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        String token = DigitalSignatureUtils.issue(session, "999998", ModuleType.E_FORM, 42);
        var capture = DigitalSignatureUtils.find(session, "999998", token);
        byte[] payload = new byte[size];
        new java.security.SecureRandom().nextBytes(payload);
        capture.write(payload);
        var channel = (java.nio.channels.SeekableByteChannel) ReflectionTestUtils.getField(capture, "channel");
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
            assertThat(channel.isOpen()).isFalse();
            assertThat(DigitalSignatureUtils.storeDigitalSignatureFromTempFileToDB(actor, token, 42)).isNull();
        } finally {
            ReflectionTestUtils.setField(EncryptionUtils.class, "SECRET_KEY_SPEC", savedKey);
            session.invalidate();
        }
    }

    /** A consultation signed long after the form was drawn must still find its capture. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"7200,PT2H", "0,PT12H", "-1,PT12H", "172800,PT12H", "600,PT10M"})
    void shouldKeepCaptureForTheSessionIdleWindow_fromItsLastUse(int sessionSeconds, String expected) {
        var owned = new MockHttpSession();
        owned.setMaxInactiveInterval(sessionSeconds);
        String token = DigitalSignatureUtils.issue(owned, "999998", ModuleType.CONSULTATION, 42);
        @SuppressWarnings("unchecked")
        var live = (com.github.benmanes.caffeine.cache.Cache<String, Object>)
                ReflectionTestUtils.getField(DigitalSignatureUtils.class, "LIVE");
        var expiry = live.policy().expireVariably().orElseThrow();
        java.time.Duration window = java.time.Duration.parse(expected);
        assertThat(expiry.getExpiresAfter(token).orElseThrow())
                .isGreaterThan(window.minusMinutes(1)).isLessThanOrEqualTo(window);
        assertThat(DigitalSignatureUtils.find(owned, "999998", token)).isNotNull();
        assertThat(expiry.getExpiresAfter(token).orElseThrow()).isGreaterThan(window.minusMinutes(1));
        DigitalSignatureUtils.find(owned, "999998", token).discard();
    }
}
