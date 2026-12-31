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
package io.github.carlos_emr.carlos.integration.oneid.web;

import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import java.util.Map;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * A connect is for the organisation the form names, or else for the one the session's ONE ID
 * grant already has. Only a session with neither leaves the choice to the launch.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("oneid")
class OneIdAccountConnectUnitTest {

    private static final String ORG_A = "2.16.840.1.113883.3.239.9:100000000001";
    private static final String ORG_B = "2.16.840.1.113883.3.239.9:100000000002";
    private static final String AUTHORIZE_URL = "https://issuer.example.invalid/oidc/authorize?state=fake";

    private final OneIdAuthorizationFlowService flowService = mock(OneIdAuthorizationFlowService.class);
    private final OneIdGrantEnforcementService enforcementService = mock(OneIdGrantEnforcementService.class);

    @BeforeEach
    void setUp() {
        when(flowService.launchAuthorization(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new OneIdAuthorizationFlowService.LaunchOutcome(true, AUTHORIZE_URL, null, null));
        when(enforcementService.findSessionGrantOrganisation(any())).thenReturn(Optional.empty());
    }

    private void connect(OneIdActionScenario scenario, Map<String, String> form) throws Exception {
        scenario.grantOnly(OneIdPrivileges.USE, "r");
        scenario.request.getSession(true);
        scenario.request.setParameters(form);
        scenario.send(OneIdAccountController.class,
                () -> new OneIdAccountController(null, OneIdActionScenario.ontario(), providerOf(flowService),
                        providerOf(enforcementService), providerOf(null)), "/oneId/connect");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ONEID_UNAVAILABLE", "STEP_UP_DISABLED"})
    @DisplayName("should answer 503 when connecting is not in use")
    void shouldAnswerUnavailable_whenConnectingIsNotInUse(String reason) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            when(flowService.launchAuthorization(any(), any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(new OneIdAuthorizationFlowService.LaunchOutcome(false, null, reason, null));

            connect(scenario, Map.of());

            assertThat(scenario.response.getStatus()).isEqualTo(503);
        }
    }

    @Test
    @DisplayName("should name the session's organisation when the form names none")
    void shouldNameSessionOrganisation_whenFormNamesNone() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            when(enforcementService.findSessionGrantOrganisation(any())).thenReturn(Optional.of(ORG_A));
            connect(scenario, Map.of("returnDestination", "DHDR_RESUME"));

            verify(flowService).launchAuthorization(
                    any(), any(),
                    eq(OneIdAuthorizationFlowService.FLOW_UAO_SWITCH),
                    eq(OneIdActionScenario.SECURITY_NO), eq(OneIdActionScenario.PROVIDER_NO),
                    eq(OneIdReturnDestination.DHDR_RESUME), eq(ORG_A), any());
            assertThat(scenario.response.getStatus()).isEqualTo(200);
            assertThat(scenario.response.getContentType()).startsWith("text/html");
            assertThat(scenario.response.getHeader("Content-Security-Policy")).contains("default-src 'none'");
            assertThat(scenario.response.getContentAsString())
                    .contains("http-equiv=\"refresh\"")
                    .contains(io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(AUTHORIZE_URL));
        }
    }

    @Test
    @DisplayName("should use the organisation the form names and not look at the session's")
    void shouldUseNamedOrganisation_whenFormNamesOne() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            when(enforcementService.findSessionGrantOrganisation(any())).thenReturn(Optional.of(ORG_A));
            connect(scenario, Map.of("uao", ORG_B));

            verify(flowService).launchAuthorization(
                    any(), any(), eq(OneIdAuthorizationFlowService.FLOW_UAO_SWITCH),
                    any(), any(), eq(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT), eq(ORG_B), any());
            verify(enforcementService, never()).findSessionGrantOrganisation(any());
        }
    }

    @Test
    @DisplayName("should leave the choice to the launch when neither the form nor the session names an organisation")
    void shouldLeaveChoiceToLaunch_whenNoOrganisationIsKnown() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            connect(scenario, Map.of("uao", "  "));

            verify(flowService).launchAuthorization(
                    any(), any(), eq(OneIdAuthorizationFlowService.FLOW_STEP_UP),
                    any(), any(), eq(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT), isNull(), any());
        }
    }

    @Test
    @DisplayName("should end at the status page when the launch is refused")
    void shouldEndAtStatusPage_whenLaunchIsRefused() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            when(enforcementService.findSessionGrantOrganisation(any())).thenReturn(Optional.of(ORG_A));
            when(flowService.launchAuthorization(any(), any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(new OneIdAuthorizationFlowService.LaunchOutcome(
                            false, null, "UAO_NOT_AUTHORIZED", "fake-ref"));

            connect(scenario, Map.of());

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/oneId/status?reason=UAO_NOT_AUTHORIZED&ref=fake-ref");
        }
    }

    @Test
    @DisplayName("should refuse a GET before anything is launched")
    void shouldRefuseGet_beforeAnythingIsLaunched() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            connect(scenario, Map.of());

            assertThat(scenario.response.getStatus()).isEqualTo(405);
            verifyNoInteractions(flowService, enforcementService);
        }
    }
}
