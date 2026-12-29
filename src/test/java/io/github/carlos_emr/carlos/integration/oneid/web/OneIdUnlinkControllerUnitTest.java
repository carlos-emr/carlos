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

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
 * Pins the OneId self-service unlink action ({@code OneIdUnlinkController}): the privilege it asks
 * for and when, which methods it answers, and what each outcome redirects to.
 *
 * <p>This class pins the action as it is. One thing is worth a reader's eye: the action unlinks
 * the signed-in user's own identity link but asks only for the {@code _oneid.use} <em>read</em>
 * right, and it asks before it looks at the request method (so a user without the privilege who
 * sends a GET gets the refusal, not a 405). Both are pinned as they are.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("OneId self-service unlink action: privilege, method, confirmation and outcome")
class OneIdUnlinkControllerUnitTest {

    private static final String USE = "_oneid.use";

    private final OneIdLogoutService logoutService = mock(OneIdLogoutService.class);

    private OneIdUnlinkController action(OneIdActionScenario scenario) {
        return new OneIdUnlinkController(OneIdActionScenario.ontario(), scenario.securityInfoManager, providerOf(logoutService));
    }

    @Test
    @DisplayName("should refuse naming _oneid.use and unlink nothing when everything but _oneid.use read is granted")
    void shouldRefuseNamingTheObject_whenOnlyOtherPrivilegesAreGranted() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantEverythingBut(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_oneid.use)");
            verifyNoInteractions(logoutService);
        }
    }

    @Test
    @DisplayName("should refuse rather than answer 405 when a user without the privilege sends a GET")
    void shouldRefuseBeforeTheMethodCheck_whenTheUserLacksThePrivilege() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_oneid.use)");
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }

    @Test
    @DisplayName("should refuse naming _oneid.use when the session holds no signed-in user")
    void shouldRefuseNamingTheObject_whenThereIsNoSignedInUser() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.withNoSignedInUser();
            scenario.grantOnly(USE, "r");

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_oneid.use)");
            verifyNoInteractions(logoutService);
        }
    }

    @Test
    @DisplayName("should unlink with only the read right and never ask for write")
    void shouldUnlinkWithOnlyTheReadRight_whenAPostConfirms() throws Exception {
        // Pinned as it is, see body.
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");
            when(logoutService.unlinkSelf(any(), any(), any(), any(), any()))
                    .thenReturn(new UnlinkOutcome(true, null, "REF-1"));

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, USE, "r", null);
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

            DeclaredMethods.refuse(action(scenario), "execute", scenario.request, scenario.response);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            assertThat(scenario.response.getHeader("Cache-Control")).contains("no-store");
            verifyNoInteractions(logoutService);
        }
    }

    @Test
    @DisplayName("should treat a lower-case post as a POST because the method is compared ignoring case")
    void shouldTreatALowerCasePostAsAPost_whenTheMethodIsCompared() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("post")) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");
            when(logoutService.unlinkSelf(any(), any(), any(), any(), any()))
                    .thenReturn(new UnlinkOutcome(true, null, "REF-1"));

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            verify(logoutService).unlinkSelf(any(), any(), any(), any(), any());
        }
    }

    @Test
    @DisplayName("should answer 404 and unlink nothing when the deployment is not in the Ontario billing region")
    void shouldAnswerNotFound_whenTheDeploymentIsNotOntario() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(USE, "r");
            scenario.request.setParameter("confirmUnlink", "true");

            String result = new OneIdUnlinkController(OneIdActionScenario.notOntario(), scenario.securityInfoManager, providerOf(logoutService))
                    .execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            assertThat(scenario.response.getHeader("Cache-Control")).contains("no-store");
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

            action(scenario).execute(scenario.request, scenario.response);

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

            action(scenario).execute(scenario.request, scenario.response);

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

            action(scenario).execute(scenario.request, scenario.response);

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

            action(scenario).execute(scenario.request, scenario.response);

            verify(logoutService).unlinkSelf(scenario.request, scenario.response, "fake-password", null,
                    OneIdActionScenario.REMOTE_ADDR);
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

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.NONE);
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

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/provider/oneIdAccount?error=INVALID_LOCAL_PASSWORD");
        }
    }
}
