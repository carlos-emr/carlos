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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSessionLimits;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The time limits the DHDR viewlet window shows: the shortest inactivity limit that applies
 * ({@code INACTIVITY_LIMIT_MINS}, the container's session timeout and, for a ONE ID session, the
 * profile's idle limit), the end of a ONE ID sign-in grant that no activity moves, and how long
 * the page waits for each load of the frame. The grant DAO and profile loader are mocks; the
 * request and session are Spring's servlet mocks; every handle and time is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DHDR viewlet window time limits")
class DhdrSessionLimitResolverUnitTest {

    private static final String HANDLE = "fake-grant-handle-0001";
    private static final Instant ABSOLUTE = Instant.parse("2026-12-08T17:00:00Z");
    private static final Instant BROKER = Instant.parse("2026-12-08T16:30:00Z");
    private static final int DEFAULT_IDLE_SECONDS = DhdrSessionLimitResolver.DEFAULT_INACTIVITY_LIMIT_MINS * 60;

    private final OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
    private final OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private DhdrSessionLimits resolve(String inactivitySetting) {
        return new DhdrSessionLimitResolver(grantDao, profileLoader, () -> inactivitySetting).resolve(request);
    }

    private MockHttpSession session(int maxInactiveSeconds) {
        MockHttpSession session = new MockHttpSession();
        session.setMaxInactiveInterval(maxInactiveSeconds);
        request.setSession(session);
        return session;
    }

    private MockHttpSession oneIdSession(int maxInactiveSeconds) {
        MockHttpSession session = session(maxInactiveSeconds);
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, HANDLE);
        return session;
    }

    private void activeProfile(int maxIdleSeconds, int gatewayReadTimeoutSeconds) {
        OneIdRegistrationProfile profile = new OneIdRegistrationProfile();
        profile.setMaxIdleSeconds(maxIdleSeconds);
        profile.setGatewayReadTimeoutSeconds(gatewayReadTimeoutSeconds);
        when(profileLoader.loadActiveProfile()).thenReturn(
                Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(new OneIdProfileConfig(), profile)));
    }

    private void grant(Instant absoluteExpiresAt, Instant brokerExpiresAt) {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setAbsoluteExpiresAt(absoluteExpiresAt);
        grant.setBrokerExpiresAt(brokerExpiresAt);
        when(grantDao.findByGrantHandleSha256(sha256Hex(HANDLE))).thenReturn(Optional.of(grant));
    }

    /** Lowercase hex SHA-256 of the handle's UTF-8 bytes, computed here independently of the code under test. */
    private static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Nested
    @DisplayName("the general inactivity limit")
    class GeneralLimit {

        @Test
        @DisplayName("should use 60 minutes, no fixed end and the gateway's default wait with nothing configured")
        void shouldUseDefaults_whenNothingConfigured() {
            DhdrSessionLimits limits = resolve(null);

            assertThat(limits.idleSeconds()).isEqualTo(3600).isEqualTo(DEFAULT_IDLE_SECONDS);
            assertThat(limits.fixedEndAt()).isNull();
            assertThat(limits.loadSeconds()).isEqualTo(OneAccessGatewayConfig.DEFAULT_READ_TIMEOUT_SECONDS);
            verifyNoInteractions(grantDao);
        }

        @ParameterizedTest(name = "INACTIVITY_LIMIT_MINS=\"{0}\"")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "sixty", "12.5", "0", "-5"})
        @DisplayName("should use 60 minutes when the setting is unset, not a number or not positive")
        void shouldUseSixtyMinutes_whenSettingUnusable(String setting) {
            assertThat(resolve(setting).idleSeconds()).isEqualTo(DEFAULT_IDLE_SECONDS);
        }

        @Test
        @DisplayName("should read the setting in minutes, ignoring surrounding spaces")
        void shouldReadSetting_inMinutes() {
            assertThat(resolve("  30 ").idleSeconds()).isEqualTo(1800);
        }
    }

    @Nested
    @DisplayName("the container's session timeout")
    class ContainerTimeout {

        @Test
        @DisplayName("should use the container's session timeout when it is shorter")
        void shouldUseContainerTimeout_whenShorter() {
            session(1200);

            assertThat(resolve(null).idleSeconds()).isEqualTo(1200);
        }

        @Test
        @DisplayName("should keep the general limit when the container's session timeout is longer")
        void shouldKeepGeneralLimit_whenContainerLonger() {
            session(7200);

            assertThat(resolve("45").idleSeconds()).isEqualTo(2700);
        }

        @ParameterizedTest(name = "container timeout {0}")
        @ValueSource(ints = {0, -1})
        @DisplayName("should ignore a container session timeout that never expires")
        void shouldIgnoreContainerTimeout_whenNotPositive(int containerSeconds) {
            session(containerSeconds);

            assertThat(resolve(null).idleSeconds()).isEqualTo(DEFAULT_IDLE_SECONDS);
        }
    }

    @Nested
    @DisplayName("the ONE ID profile's idle limit")
    class OneIdIdleLimit {

        @Test
        @DisplayName("should apply the ONE ID idle limit when the session holds a ONE ID grant handle")
        void shouldApplyOneIdIdleLimit_whenSessionHoldsGrantHandle() {
            oneIdSession(1800);
            activeProfile(900, 30);

            assertThat(resolve(null).idleSeconds()).isEqualTo(900);
        }

        @Test
        @DisplayName("should not apply the ONE ID idle limit to a session opened without ONE ID")
        void shouldIgnoreOneIdIdleLimit_withoutGrantHandle() {
            session(1800);
            activeProfile(900, 30);

            DhdrSessionLimits limits = resolve(null);

            assertThat(limits.idleSeconds()).isEqualTo(1800);
            assertThat(limits.fixedEndAt()).isNull();
            verifyNoInteractions(grantDao);
        }

        @Test
        @DisplayName("should not apply the ONE ID idle limit when there is no session at all")
        void shouldIgnoreOneIdIdleLimit_withoutSession() {
            activeProfile(900, 30);

            assertThat(resolve(null).idleSeconds()).isEqualTo(DEFAULT_IDLE_SECONDS);
            verifyNoInteractions(grantDao);
        }

        @Test
        @DisplayName("should treat a blank grant handle as no ONE ID session")
        void shouldIgnoreOneIdIdleLimit_whenHandleBlank() {
            MockHttpSession session = session(1800);
            session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "   ");
            activeProfile(900, 30);

            DhdrSessionLimits limits = resolve(null);

            assertThat(limits.idleSeconds()).isEqualTo(1800);
            assertThat(limits.fixedEndAt()).isNull();
            verifyNoInteractions(grantDao);
        }

        @Test
        @DisplayName("should treat a grant handle attribute that is not text as no ONE ID session")
        void shouldIgnoreOneIdIdleLimit_whenHandleNotText() {
            MockHttpSession session = session(1800);
            session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, 42);
            activeProfile(900, 30);

            DhdrSessionLimits limits = resolve(null);

            assertThat(limits.idleSeconds()).isEqualTo(1800);
            assertThat(limits.fixedEndAt()).isNull();
            verifyNoInteractions(grantDao);
        }

        @Test
        @DisplayName("should keep the shorter limit when the ONE ID idle limit is longer")
        void shouldKeepShorterLimit_whenOneIdIdleLonger() {
            oneIdSession(1800);
            activeProfile(7200, 30);

            assertThat(resolve(null).idleSeconds()).isEqualTo(1800);
        }

        @Test
        @DisplayName("should ignore a ONE ID idle limit that is not positive")
        void shouldIgnoreOneIdIdleLimit_whenNotPositive() {
            oneIdSession(1800);
            activeProfile(0, 30);

            assertThat(resolve(null).idleSeconds()).isEqualTo(1800);
        }

        @Test
        @DisplayName("should keep the other limits of a ONE ID session when no profile is active")
        void shouldKeepOtherLimits_whenNoActiveProfile() {
            oneIdSession(1800);
            grant(ABSOLUTE, BROKER);

            DhdrSessionLimits limits = resolve(null);

            assertThat(limits.idleSeconds()).isEqualTo(1800);
            assertThat(limits.fixedEndAt()).isEqualTo(BROKER);
        }
    }

    @Nested
    @DisplayName("the end of the ONE ID sign-in grant")
    class FixedEnd {

        @Test
        @DisplayName("should end at the broker end when it comes before the grant's absolute limit")
        void shouldEndAtBrokerExpiry_whenEarlier() {
            oneIdSession(1800);
            grant(ABSOLUTE, BROKER);

            assertThat(resolve(null).fixedEndAt()).isEqualTo(BROKER);
        }

        @Test
        @DisplayName("should end at the grant's absolute limit when it comes before the broker end")
        void shouldEndAtAbsoluteLimit_whenEarlier() {
            oneIdSession(1800);
            Instant absolute = Instant.parse("2026-12-08T16:00:00Z");
            grant(absolute, BROKER);

            assertThat(resolve(null).fixedEndAt()).isEqualTo(absolute);
        }

        @Test
        @DisplayName("should end at the absolute limit when both ends are the same moment")
        void shouldEndAtAbsoluteLimit_whenEndsCoincide() {
            oneIdSession(1800);
            grant(ABSOLUTE, ABSOLUTE);

            assertThat(resolve(null).fixedEndAt()).isEqualTo(ABSOLUTE);
        }

        @Test
        @DisplayName("should end at the broker end when the grant has no absolute limit")
        void shouldEndAtBrokerExpiry_whenNoAbsoluteLimit() {
            oneIdSession(1800);
            grant(null, BROKER);

            assertThat(resolve(null).fixedEndAt()).isEqualTo(BROKER);
        }

        @Test
        @DisplayName("should end at the absolute limit when the grant has no broker end")
        void shouldEndAtAbsoluteLimit_whenNoBrokerExpiry() {
            oneIdSession(1800);
            grant(ABSOLUTE, null);

            assertThat(resolve(null).fixedEndAt()).isEqualTo(ABSOLUTE);
        }

        @Test
        @DisplayName("should have no fixed end when the grant records neither end")
        void shouldHaveNoFixedEnd_whenGrantHasNeitherTime() {
            oneIdSession(1800);
            grant(null, null);

            assertThat(resolve(null).fixedEndAt()).isNull();
        }

        @Test
        @DisplayName("should have no fixed end when no grant matches the handle")
        void shouldHaveNoFixedEnd_whenGrantNotFound() {
            oneIdSession(1800);
            when(grantDao.findByGrantHandleSha256(sha256Hex(HANDLE))).thenReturn(Optional.empty());

            DhdrSessionLimits limits = resolve(null);

            assertThat(limits.fixedEndAt()).isNull();
            assertThat(limits.idleSeconds()).isEqualTo(1800);
        }

        @Test
        @DisplayName("should look the grant up by the lowercase hex SHA-256 of the handle, never the handle itself")
        void shouldLookUpGrant_bySha256OfHandle() {
            MockHttpSession session = session(1800);
            session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "abc");

            resolve(null);

            // The published SHA-256 test vector for "abc".
            verify(grantDao).findByGrantHandleSha256(
                    "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        }
    }

    @Nested
    @DisplayName("how long the page waits for the frame to load")
    class LoadWait {

        @Test
        @DisplayName("should wait for the profile's gateway read timeout when it is within the gateway's bound")
        void shouldUseProfileReadTimeout_whenWithinBound() {
            int withinBound = OneAccessGatewayConfig.MAX_READ_TIMEOUT_SECONDS - 5;
            activeProfile(900, withinBound);

            assertThat(resolve(null).loadSeconds()).isEqualTo(withinBound);
        }

        @Test
        @DisplayName("should bound the profile's gateway read timeout as the gateway client does")
        void shouldBoundReadTimeout_byGatewayMaximum() {
            activeProfile(900, OneAccessGatewayConfig.MAX_READ_TIMEOUT_SECONDS + 60);

            assertThat(resolve(null).loadSeconds()).isEqualTo(OneAccessGatewayConfig.MAX_READ_TIMEOUT_SECONDS);
        }

        @ParameterizedTest(name = "read timeout {0}")
        @ValueSource(ints = {0, -3})
        @DisplayName("should wait the gateway's default when the profile's read timeout is not positive")
        void shouldUseGatewayDefault_whenReadTimeoutNotPositive(int readTimeoutSeconds) {
            activeProfile(900, readTimeoutSeconds);

            assertThat(resolve(null).loadSeconds()).isEqualTo(OneAccessGatewayConfig.DEFAULT_READ_TIMEOUT_SECONDS);
        }

        @Test
        @DisplayName("should wait the gateway's default when no profile is active")
        void shouldUseGatewayDefault_withoutProfile() {
            when(profileLoader.loadActiveProfile()).thenReturn(Optional.empty());

            assertThat(resolve(null).loadSeconds()).isEqualTo(OneAccessGatewayConfig.DEFAULT_READ_TIMEOUT_SECONDS);
        }
    }

    @Nested
    @DisplayName("a ONE ID profile that cannot be read")
    class UnreadableProfile {

        @Test
        @DisplayName("should keep the general, container and grant limits and log only the kind of failure")
        void shouldKeepOtherLimits_whenProfileLoaderThrows() {
            oneIdSession(1800);
            grant(ABSOLUTE, BROKER);
            when(profileLoader.loadActiveProfile()).thenThrow(new IllegalStateException("FAKE unreadable profile"));

            try (LogCapture capture = LogCapture.forLogger(DhdrSessionLimitResolver.class)) {
                DhdrSessionLimits limits = resolve("45");

                assertThat(limits.idleSeconds()).isEqualTo(1800);
                assertThat(limits.fixedEndAt()).isEqualTo(BROKER);
                assertThat(limits.loadSeconds()).isEqualTo(OneAccessGatewayConfig.DEFAULT_READ_TIMEOUT_SECONDS);
                assertThat(capture.events()).singleElement()
                        .extracting(event -> event.getLevel()).isEqualTo(Level.WARN);
                assertThat(capture.messages()).singleElement().asString()
                        .contains(IllegalStateException.class.getName())
                        .doesNotContain("FAKE unreadable profile");
            }
        }
    }

    @Nested
    @DisplayName("a ONE ID grant that cannot be read")
    class UnreadableGrant {

        @Test
        @DisplayName("should keep the inactivity limits with no fixed end and log only the kind of failure")
        void shouldKeepOtherLimits_whenGrantLookupThrows() {
            oneIdSession(1800);
            activeProfile(900, 45);
            when(grantDao.findByGrantHandleSha256(sha256Hex(HANDLE)))
                    .thenThrow(new IllegalStateException("FAKE unreadable grant"));

            try (LogCapture capture = LogCapture.forLogger(DhdrSessionLimitResolver.class)) {
                DhdrSessionLimits limits = resolve(null);

                assertThat(limits.idleSeconds()).isEqualTo(900);
                assertThat(limits.fixedEndAt()).isNull();
                assertThat(limits.loadSeconds()).isEqualTo(45);
                assertThat(capture.events()).singleElement()
                        .extracting(event -> event.getLevel()).isEqualTo(Level.WARN);
                assertThat(capture.messages()).singleElement().asString()
                        .contains(IllegalStateException.class.getName())
                        .doesNotContain("FAKE unreadable grant");
            }
        }
    }

    @Nested
    @DisplayName("transactions")
    class Transactions {

        /**
         * A read that fails inside one shared transaction marks the whole transaction for
         * rollback, so its commit would throw after the failure had been caught; each read must
         * run in the DAO's own transaction for the catches above to work.
         */
        @Test
        @DisplayName("should open no transaction of its own, so a caught read failure cannot fail the commit")
        void shouldOpenNoTransaction_forResolve() throws NoSuchMethodException {
            assertThat(DhdrSessionLimitResolver.class
                    .getMethod("resolve", HttpServletRequest.class)
                    .isAnnotationPresent(Transactional.class)).isFalse();
            assertThat(DhdrSessionLimitResolver.class
                    .isAnnotationPresent(Transactional.class)).isFalse();
        }
    }
}
