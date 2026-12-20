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
package io.github.carlos_emr.carlos.integration.oneid.gateway;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The longest a gateway call can take, as a caller plans its time before the call is made:
 * the connection timeout twice (DNS and connect), the read timeout and a fixed margin, with
 * the same bounds the client applies to the profile's values.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("oneid")
class OneAccessGatewayConfigLongestCallUnitTest {

    private static OneIdRegistrationProfile profile(int connectSeconds, int readSeconds) {
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft("dep-fake", OneIdEnvironment.PST);
        profile.setGatewayConnectTimeoutSeconds(connectSeconds);
        profile.setGatewayReadTimeoutSeconds(readSeconds);
        return profile;
    }

    @Test
    @DisplayName("should add twice the connection timeout, the read timeout and the margin")
    void shouldComputeLongestCall_fromProfile() {
        assertThat(OneAccessGatewayConfig.longestCall(profile(5, 60))).isEqualTo(Duration.ofSeconds(72));
        assertThat(OneAccessGatewayConfig.WALL_CLOCK_MARGIN).isEqualTo(Duration.ofSeconds(2));
    }

    @Test
    @DisplayName("should use the defaults for unset values and the limits for values past them")
    void shouldBoundTimeouts_likeTheClient() {
        assertThat(OneAccessGatewayConfig.longestCall(profile(0, 0))).isEqualTo(Duration.ofSeconds(
                2L * OneAccessGatewayConfig.DEFAULT_CONNECT_TIMEOUT_SECONDS
                        + OneAccessGatewayConfig.DEFAULT_READ_TIMEOUT_SECONDS + 2));
        assertThat(OneAccessGatewayConfig.longestCall(profile(999, 999))).isEqualTo(Duration.ofSeconds(
                2L * OneAccessGatewayConfig.MAX_CONNECT_TIMEOUT_SECONDS
                        + OneAccessGatewayConfig.MAX_READ_TIMEOUT_SECONDS + 2));
    }
}
