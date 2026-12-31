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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService.DisconnectOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** What the Disconnect button of the user's own ONE ID page does. */
@Tag("unit")
@Tag("oneid")
@DisplayName("ONE ID account page: disconnect")
class OneIdAccountDisconnectUnitTest {

    private final OneIdLogoutService endings = mock(OneIdLogoutService.class);

    @ParameterizedTest(name = "the CARLOS session ends: {0}")
    @CsvSource({"false,/carlos/provider/oneIdAccount?disconnected=1", "true,/carlos/index"})
    @DisplayName("should lead back to the page, or to the sign-in page when the session ended with the connection")
    void shouldLeadOn_afterDisconnecting(boolean sessionEnds, String target) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly("_oneid.use", "r");
            DisconnectOutcome outcome = mock(DisconnectOutcome.class);
            when(outcome.localSessionInvalidated()).thenReturn(sessionEnds);
            when(endings.disconnect(any(), any(), eq(OneIdActionScenario.REMOTE_ADDR))).thenReturn(outcome);

            disconnect(scenario);

            assertThat(scenario.response.getStatus()).isEqualTo(303);
            assertThat(scenario.response.getHeader("Location")).isEqualTo(target);
            assertThat(scenario.response.getHeader("Cache-Control")).contains("no-store");
        }
    }

    @ParameterizedTest(name = "{0}, region {1}, right granted: {2} -> {3}")
    @CsvSource({"GET,ON,true,405", "HEAD,ON,true,405", "POST,ON,false,403", "POST,BC,true,404"})
    @DisplayName("should disconnect nothing for a link, without the right, or outside Ontario")
    void shouldDisconnectNothing_whenItMayNot(String method, String region, boolean granted, int status)
            throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.region = region;
            if (granted) {
                scenario.grantOnly("_oneid.use", "r");
            } else {
                scenario.grantEverythingBut("_oneid.use", "r");
            }

            disconnect(scenario);

            assertThat(scenario.response.getStatus()).isEqualTo(status);
            verifyNoInteractions(endings);
        }
    }

    private void disconnect(OneIdActionScenario scenario) throws Exception {
        scenario.send(OneIdAccountController.class,
                () -> new OneIdAccountController(null, OneIdActionScenario.ontario(), providerOf(null),
                        providerOf(null), providerOf(endings)), "/oneId/disconnect");
    }
}
