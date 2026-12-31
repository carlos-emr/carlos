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
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService.UnlinkOutcome;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * What the Unlink button of the user's own ONE ID page does: the right it needs, the methods it answers, and where
 * each outcome leads. The button gives up the signed-in user's own link and asks for the {@code _oneid.use}
 * <em>read</em> right only.
 */
@Tag("unit")
@Tag("security")
@DisplayName("OneId self-service unlink action: privilege, method, confirmation and outcome")
class OneIdAccountUnlinkUnitTest {

    private static final String USE = "_oneid.use";

    private final OneIdLogoutService logoutService = mock(OneIdLogoutService.class);

    private String unlink(OneIdActionScenario scenario) throws Exception {
        return scenario.send(OneIdAccountController.class,
                () -> new OneIdAccountController(null, OneIdActionScenario.ontario(), providerOf(null),
                        providerOf(null), providerOf(logoutService)), "/oneId/unlink");
    }

    @Test
    @DisplayName("should refuse and unlink nothing when everything but _oneid.use read is granted")
    void shouldRefuse_whenOnlyOtherPrivilegesAreGranted() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantEverythingBut(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");

            unlink(scenario);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
            verifyNoInteractions(logoutService);
        }
    }

    @Test
    @DisplayName("should refuse when the session holds no signed-in user")
    void shouldRefuse_whenThereIsNoSignedInUser() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.withNoSignedInUser();
            scenario.grantOnly(USE, "r");

            unlink(scenario);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
            verifyNoInteractions(logoutService);
        }
    }

    @Test
    @DisplayName("should unlink with only the read right and never ask for write")
    void shouldUnlinkWithOnlyTheReadRight_whenAPostConfirms() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");
            when(logoutService.unlinkSelf(any(), any(), any(), any(), any()))
                    .thenReturn(new UnlinkOutcome(true, null, "REF-1"));

            unlink(scenario);

            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, USE, "r", null);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            verify(scenario.securityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), anyString(), eq("w"), isNull());
        }
    }

    @ParameterizedTest(name = "a {0} request is answered 405 with Allow POST and unlinks nothing")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("should answer 405 with Allow POST when the request is not a POST")
    void shouldAnswer405WithAllowPost_whenTheRequestIsNotAPost(String method) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");

            unlink(scenario);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(logoutService);
        }
    }

    @Test
    @DisplayName("should answer 404 and unlink nothing when the deployment is not in the Ontario billing region")
    void shouldAnswerNotFound_whenTheDeploymentIsNotOntario() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");

            scenario.region = "BC";

            unlink(scenario);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            verifyNoInteractions(logoutService);
        }
    }

    @ParameterizedTest(name = "confirmUnlink=\"{0}\" redirects back with CONFIRM_REQUIRED and unlinks nothing")
    @ValueSource(strings = {"", "false", "yes", "1", " true", "truee"})
    @DisplayName("should redirect with CONFIRM_REQUIRED and unlink nothing when confirmUnlink is not true")
    void shouldRedirectWithConfirmRequired_whenConfirmUnlinkIsNotTrue(String confirm) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", confirm);

            unlink(scenario);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/provider/oneIdAccount?error=CONFIRM_REQUIRED");
            verifyNoInteractions(logoutService);
        }
    }

    @Test
    @DisplayName("should redirect with CONFIRM_REQUIRED and unlink nothing when confirmUnlink is missing")
    void shouldRedirectWithConfirmRequired_whenConfirmUnlinkIsMissing() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(USE, "r");

            unlink(scenario);

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/provider/oneIdAccount?error=CONFIRM_REQUIRED");
            verifyNoInteractions(logoutService);
        }
    }

    @ParameterizedTest(name = "confirmUnlink=\"{0}\" is a confirmation")
    @ValueSource(strings = {"true", "TRUE", "True"})
    @DisplayName("should unlink when confirmUnlink is true in any case")
    void shouldUnlink_whenConfirmUnlinkIsTrueInAnyCase(String confirm) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", confirm);
            when(logoutService.unlinkSelf(any(), any(), any(), any(), any()))
                    .thenReturn(new UnlinkOutcome(true, null, "REF-1"));

            unlink(scenario);

            verify(logoutService).unlinkSelf(any(), any(), any(), any(), any());
        }
    }

    @Test
    @DisplayName("should hand the service the request, response, typed password, no note and the caller's address")
    void shouldHandTheServiceTheRequestAndPassword_whenUnlinking() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");
            scenario.request.setParameter("localPassword", "fake-password");
            when(logoutService.unlinkSelf(any(), any(), any(), any(), any()))
                    .thenReturn(new UnlinkOutcome(true, null, "REF-1"));

            unlink(scenario);

            verify(logoutService).unlinkSelf(any(), any(), eq("fake-password"), isNull(),
                    eq(OneIdActionScenario.REMOTE_ADDR));
        }
    }

    @Test
    @DisplayName("should redirect to the account page with unlinked=1 when the unlink succeeds")
    void shouldRedirectWithUnlinked_whenTheUnlinkSucceeds() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");
            when(logoutService.unlinkSelf(any(), any(), any(), any(), any()))
                    .thenReturn(new UnlinkOutcome(true, null, "REF-1"));

            unlink(scenario);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(scenario.response.getHeader("Location")).isEqualTo("/carlos/provider/oneIdAccount?unlinked=1");
        }
    }

    @Test
    @DisplayName("should redirect to the account page with the service's reason code when the unlink fails")
    void shouldRedirectWithTheReasonCode_whenTheUnlinkFails() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");
            when(logoutService.unlinkSelf(any(), any(), any(), any(), any()))
                    .thenReturn(new UnlinkOutcome(false, "INVALID_LOCAL_PASSWORD", null));

            unlink(scenario);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/provider/oneIdAccount?error=INVALID_LOCAL_PASSWORD");
        }
    }
}
