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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The gateway read timeout the DHDR settings page shows (plan section 13, OAG03.02): the active
 * ONE ID profile's value, bounded as the gateway client bounds it, or nothing when there is no
 * active profile or it cannot be read. The profile loader is a mock; every value is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrGatewayTimeoutResolver")
class DhdrGatewayTimeoutResolverUnitTest {

    private final OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);
    private final DhdrGatewayTimeoutResolver resolver = new DhdrGatewayTimeoutResolver(profileLoader);

    private void activeProfile(int gatewayReadTimeoutSeconds) {
        OneIdRegistrationProfile profile = new OneIdRegistrationProfile();
        profile.setGatewayReadTimeoutSeconds(gatewayReadTimeoutSeconds);
        when(profileLoader.loadActiveProfile()).thenReturn(
                Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(new OneIdProfileConfig(), profile)));
    }

    @Test
    @DisplayName("should give the active profile's read timeout")
    void shouldReturnTimeout_forActiveProfile() {
        activeProfile(60);

        assertThat(resolver.readTimeoutSeconds()).isEqualTo(OptionalInt.of(60));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 30, OneAccessGatewayConfig.MAX_READ_TIMEOUT_SECONDS})
    @DisplayName("should give a timeout within the client's bounds as it is")
    void shouldPassTimeoutThrough_withinBounds(int seconds) {
        activeProfile(seconds);

        assertThat(resolver.readTimeoutSeconds()).isEqualTo(OptionalInt.of(seconds));
    }

    @ParameterizedTest
    @ValueSource(ints = {OneAccessGatewayConfig.MAX_READ_TIMEOUT_SECONDS + 1, 600})
    @DisplayName("should cap a timeout at the client's maximum, as the client does")
    void shouldCapTimeout_atClientMaximum(int seconds) {
        activeProfile(seconds);

        assertThat(resolver.readTimeoutSeconds())
                .isEqualTo(OptionalInt.of(OneAccessGatewayConfig.MAX_READ_TIMEOUT_SECONDS));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -5})
    @DisplayName("should give the client's default for a timeout that is not positive, as the client does")
    void shouldUseClientDefault_forNonPositiveTimeout(int seconds) {
        activeProfile(seconds);

        assertThat(resolver.readTimeoutSeconds())
                .isEqualTo(OptionalInt.of(OneAccessGatewayConfig.DEFAULT_READ_TIMEOUT_SECONDS));
    }

    @Test
    @DisplayName("should give nothing when there is no active ONE ID profile")
    void shouldReturnEmpty_withoutActiveProfile() {
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.empty());

        assertThat(resolver.readTimeoutSeconds()).isEmpty();
    }

    @Test
    @DisplayName("should give nothing, and log only the kind of failure, when the profile cannot be read")
    void shouldReturnEmpty_whenLoaderThrows() {
        when(profileLoader.loadActiveProfile()).thenThrow(new IllegalStateException("FAKE unreadable profile"));

        try (LogCapture capture = LogCapture.forLogger(DhdrGatewayTimeoutResolver.class)) {
            assertThat(resolver.readTimeoutSeconds()).isEmpty();

            assertThat(capture.events()).singleElement().extracting(event -> event.getLevel()).isEqualTo(Level.WARN);
            assertThat(capture.messages()).singleElement().asString()
                    .contains(IllegalStateException.class.getName())
                    .doesNotContain("FAKE unreadable profile");
        }
    }

    @Test
    @DisplayName("should require the profile loader")
    void shouldRequireProfileLoader_forConstruction() {
        assertThatThrownBy(() -> new DhdrGatewayTimeoutResolver(null)).isInstanceOf(NullPointerException.class);
    }
}
