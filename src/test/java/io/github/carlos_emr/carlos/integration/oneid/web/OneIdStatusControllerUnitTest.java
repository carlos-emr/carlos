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

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.oneid.filter.OneIdProtocolBoundaryFilter;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdErrorCatalog;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkException;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Which message the ONE ID status page shows for a reason code ({@link OneIdStatusController}).
 *
 * <p>The page never echoes what it was sent: a code is turned into a message key from a fixed
 * table, and a support reference is shown only in its exact format. A refusal the user can do
 * nothing about by trying again must not fall through to the generic "try again" message.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID status page message")
class OneIdStatusControllerUnitTest extends CarlosUnitTestBase {

    private static final String TOKEN_MISMATCH = "oneid.status.uaoTokenMismatch";
    private static final String NOT_AUTHORIZED = "oneid.status.uaoNotAuthorized";

    @Test
    @DisplayName("should say ONE ID did not confirm the organisation when the tokens name another, none or two")
    void shouldNameTokenMismatch_whenTokensDoNotConfirmTheOrganisation() {
        assertThat(OneIdStatusController.resolveMessageKey(OneIdUaoService.REASON_TOKEN_CLAIMS_DISAGREE))
                .isEqualTo(TOKEN_MISMATCH);
        assertThat(OneIdStatusController.resolveMessageKey(OneIdUaoService.REASON_TOKEN_NAMES_NO_ORGANISATION))
                .isEqualTo(TOKEN_MISMATCH);
        assertThat(OneIdStatusController.resolveMessageKey("UAO_SWITCH_MISMATCH")).isEqualTo(TOKEN_MISMATCH);
        assertThat(OneIdStatusController.resolveMessageKey("  UAO_TOKEN_CLAIMS_DISAGREE ")).isEqualTo(TOKEN_MISMATCH);
    }

    @Test
    @DisplayName("should say the organisation is not authorised for the account when CARLOS or the entitlements refuse it")
    void shouldNameNotAuthorized_whenOrganisationIsNotTheUsers() {
        for (String code : List.of(
                "UAO_NOT_AUTHORIZED", "FEDERATION_ENTITLEMENT_DENIED", "UAO_OUTSIDE_FEDERATION_ENTITLEMENTS")) {
            assertThat(OneIdStatusController.resolveMessageKey(code)).as(code).isEqualTo(NOT_AUTHORIZED);
        }
        assertThat(OneIdStatusController.resolveMessageKey("NO_ACTIVE_UAO")).isEqualTo("oneid.status.noActiveUao");
    }

    @Test
    @DisplayName("should say that another person must confirm the link, or that its time is over, instead of try again")
    void shouldSayWhatTheLinkStillNeeds_whenLinkingIsRefused() {
        for (String code : List.of("AMBIENT_SSO_VERIFICATION_REQUIRED", "VERIFIED_CONTACT_REQUIRED")) {
            assertThat(OneIdStatusController.resolveMessageKey(code)).as(code)
                    .isEqualTo("oneid.status.linkNeedsOperator");
        }
        assertThat(OneIdStatusController.resolveMessageKey("RECENT_LOCAL_REAUTH_REQUIRED"))
                .isEqualTo("oneid.status.linkExpired");
    }

    @ParameterizedTest
    @EnumSource(
            value = OneIdAccountLinkException.Reason.class,
            mode = EnumSource.Mode.EXCLUDE,
            names = {"LINK_NOT_FOUND", "MANDATORY_REASON_REQUIRED"}) // only an unlink is refused with these
    @DisplayName("should name the reason and the support reference when the link page sends a refusal to the status page")
    void shouldNameTheReason_whenTheLinkPageRefuses(OneIdAccountLinkException.Reason reason) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            OneIdControllerSupport.redirectToStatus(
                    scenario.request, scenario.response, reason.name(), "ONEID-0123456789ABCDEF");

            followThroughTheBoundaryFilter(scenario, scenario.response.getHeader("Location"));

            String messageKey = (String) scenario.request.getAttribute("oneIdStatusMessageKey");
            assertThat(messageKey).isNotEqualTo(OneIdErrorCatalog.GENERIC_ERROR_KEY);
            for (String language : List.of("en", "fr", "es", "pl", "pt-BR")) {
                assertThat(ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language))
                        .getString(messageKey)).as(language).isNotBlank();
            }
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isEqualTo("ONEID-0123456789ABCDEF");
        }
    }

    @Test
    @DisplayName("should ask to try again when the local proof was not checked, as native sign-in does")
    void shouldAskToTryAgain_whenTheProofWasNotChecked() {
        assertThat(OneIdStatusController.resolveMessageKey("SIGN_IN_BUSY")).isEqualTo("login.errorSignInBusy");
    }

    @Test
    @DisplayName("should ask for a new sign-in after a forced password reset, as native sign-in does")
    void shouldAskForNewSignIn_whenForcedPasswordResetWasSaved() {
        assertThat(OneIdStatusController.resolveMessageKey("PASSWORD_UPDATED"))
                .isEqualTo("login.passwordUpdatedLoginAgain");
    }

    @Test
    @DisplayName("should fall back to the generic message for a missing, unknown or hostile code")
    void shouldFallBackToGenericMessage_forUnknownCode() {
        for (String code : new String[] {null, "", "   ", "NOT_A_CODE", "<script>alert(1)</script>",
                "uao_token_claims_disagree"}) {
            assertThat(OneIdStatusController.resolveMessageKey(code)).as(String.valueOf(code))
                    .isEqualTo(OneIdErrorCatalog.GENERIC_ERROR_KEY);
        }
    }

    @Test
    @DisplayName("should publish the message key and a well-formed support reference, and drop any other reference")
    void shouldPublishMessageKeyAndReference_forGetRequest() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            OneIdStatusController action = new OneIdStatusController(
                    OneIdActionScenario.ontario(), scenario.securityInfoManager);
            scenario.request.setParameter("reason", "UAO_TOKEN_CLAIMS_DISAGREE");
            scenario.request.setParameter("ref", "ONEID-0123456789ABCDEF");

            assertThat(action.execute(scenario.request, scenario.response)).isEqualTo(PageSupport.SUCCESS);

            assertThat(scenario.request.getAttribute("oneIdStatusMessageKey")).isEqualTo(TOKEN_MISMATCH);
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isEqualTo("ONEID-0123456789ABCDEF");
            assertThat(scenario.response.getHeader("Cache-Control")).contains("no-store");
        }
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            OneIdStatusController action = new OneIdStatusController(
                    OneIdActionScenario.ontario(), scenario.securityInfoManager);
            scenario.request.setParameter("reason", "UAO_TOKEN_CLAIMS_DISAGREE");
            scenario.request.setParameter("ref", "ONEID-<b>injected</b>");

            action.execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isNull();
        }
    }

    @ParameterizedTest(name = "with the right to use ONE ID: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should offer the ONE ID account page only to a signed-in user who may open it")
    void shouldOfferTheAccountPage_onlyWithTheOneIdRight(boolean allowed) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            if (allowed) {
                scenario.grantOnly("_oneid.use", "r");
            }

            new OneIdStatusController(OneIdActionScenario.ontario(), scenario.securityInfoManager).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdSessionOpen")).isEqualTo(true);
            assertThat(scenario.request.getAttribute("oneIdAccountPageAllowed")).isEqualTo(allowed);
        }
    }

    @Test
    @DisplayName("should say that no session is open, without asking for rights, when nobody is signed in")
    void shouldSayThatNoSessionIsOpen_whenNobodyIsSignedIn() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.withNoSignedInUser();

            new OneIdStatusController(OneIdActionScenario.ontario(), scenario.securityInfoManager).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdSessionOpen")).isEqualTo(false);
            assertThat(scenario.request.getAttribute("oneIdAccountPageAllowed")).isEqualTo(false);
            verifyNoInteractions(scenario.securityInfoManager);
        }
    }

    @Test
    @DisplayName("should refuse a POST with 405 and publish nothing")
    void shouldRefusePost_withMethodNotAllowed() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            OneIdStatusController action = new OneIdStatusController(
                    OneIdActionScenario.ontario(), scenario.securityInfoManager);
            scenario.request.setParameter("reason", "UAO_TOKEN_CLAIMS_DISAGREE");

            DeclaredMethods.refuse(action, "execute", scenario.request, scenario.response);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("GET, HEAD");
            assertThat(scenario.request.getAttribute("oneIdStatusMessageKey")).isNull();
        }
    }

    @Test
    @DisplayName("should answer as unavailable and publish nothing outside Ontario")
    void shouldAnswerUnavailable_whenDeploymentIsNotOntario() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            OneIdStatusController action = new OneIdStatusController(
                    OneIdActionScenario.notOntario(), scenario.securityInfoManager);
            scenario.request.setParameter("reason", "UAO_TOKEN_CLAIMS_DISAGREE");

            assertThat(action.execute(scenario.request, scenario.response)).isEqualTo(PageSupport.NONE);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            assertThat(scenario.request.getAttribute("oneIdStatusMessageKey")).isNull();
        }
    }

    @Test
    @DisplayName("should zero the keystore password buffer after loading PKCS#12 on both success and failure")
    void shouldZeroKeystorePasswordBuffer_whenServingOrFailingJwks() throws Exception {
        var profile = io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile.defaultDraft(
                "FAKE-clinic", io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment.PST);
        profile.setPublishClientJwks(true);
        profile.setSigningKeystorePath("keys.p12");
        profile.setActiveSigningKeyAlias("sign-1");
        var cfg = new io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig();
        var loader = org.mockito.Mockito.mock(
                io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.class);
        org.mockito.Mockito.when(loader.loadActiveProfile()).thenReturn(java.util.Optional.of(
                new io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.LoadedProfile(cfg, profile)));
        org.mockito.Mockito.when(loader.decryptSecrets(cfg)).thenReturn(
                new io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.ProfileSecrets(
                        "FAKE-passphrase", null, null, null, null, null, null));

        java.util.concurrent.atomic.AtomicReference<char[]> capturedPass = new java.util.concurrent.atomic.AtomicReference<>();
        var trustRoots = org.mockito.Mockito.mock(
                io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots.class);
        var keystoreAccess = org.mockito.Mockito.spy(
                new io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess(
                        trustRoots, java.time.Clock.systemUTC()));
        org.mockito.Mockito.doAnswer(inv -> {
            capturedPass.set(inv.getArgument(1));
            throw new IllegalStateException("FAKE keystore failure");
        }).when(keystoreAccess).loadPkcs12(org.mockito.ArgumentMatchers.eq("keys.p12"),
                org.mockito.ArgumentMatchers.any(char[].class));

        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            OneIdJwksController action = new OneIdJwksController(
                    OneIdActionScenario.ontario(), providerOf(loader), providerOf(keystoreAccess),
                    providerOf(new io.github.carlos_emr.carlos.integration.oneid.service.OneIdRateLimiter()));
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute(scenario.request, scenario.response))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("FAKE keystore failure");
        }

        assertThat(capturedPass.get()).isNotNull();
        assertThat(new String(capturedPass.get())).isEqualTo("\0".repeat("FAKE-passphrase".length()));
    }

    /** Opens the address as the browser does: the filter wraps the request before the action reads it. */
    private static void followThroughTheBoundaryFilter(OneIdActionScenario scenario, String location)
            throws Exception {
        UriComponents address = UriComponentsBuilder.fromUriString(location).build();
        MockHttpServletRequest request = scenario.request;
        request.setRequestURI(address.getPath());
        address.getQueryParams().toSingleValueMap().forEach(request::setParameter);
        new OneIdProtocolBoundaryFilter().doFilter(request, new MockHttpServletResponse(), (wrapped, response) -> {
            try {
                assertThat(new OneIdStatusController(
                    OneIdActionScenario.ontario(), scenario.securityInfoManager).execute((HttpServletRequest) wrapped, scenario.response))
                        .isEqualTo(PageSupport.SUCCESS);
            } catch (Exception e) {
                throw new AssertionError("the status page failed", e);
            }
        });
    }
}
