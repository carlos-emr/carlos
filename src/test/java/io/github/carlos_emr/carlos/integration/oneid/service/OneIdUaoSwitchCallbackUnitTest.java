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
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdResponseMode;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAuthAttemptDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAuthAttempt;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenExchangeClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdCorrelationCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdPickerReturn;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The organisation check on the callback of an organisation switch or a reconnect for a named
 * organisation ({@code FLOW_UAO_SWITCH} in {@link OneIdAuthorizationFlowService}).
 *
 * <p>The user asked ONE ID for one organisation; the tokens must name that organisation or the
 * new grant is not created. With the gateway off the ID token's claim is the one compared, as
 * before. With it on, the organisation the token pair names is compared, the access token's
 * claim first, because the ONE ID specification makes only that claim mandatory: a switch must
 * not fail because the ID token left its optional claim out.</p>
 *
 * <p>ONE ID writes one organisation two ways, with and without the UPI namespace. The requested
 * and the returned organisation match when they differ only in that. And when the callback has
 * to send the user to the organisation picker, it keeps the attempt's return destination for the
 * picker; when it does not, nothing kept earlier survives.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID organisation switch callback")
class OneIdUaoSwitchCallbackUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String DEPLOY_ID = "carlos-on-clinic-1";
    private static final String STATE = "state-switch-1";
    private static final String ATTEMPT_HEX8 = "0a1b2c3d";
    private static final String REQUESTED = "2.16.840.1.113883.3.239.9:100000000002";
    private static final String OTHER = "2.16.840.1.113883.3.239.9:100000000001";
    private static final String REQUESTED_BARE = "100000000002";
    private static final String OTHER_BARE = "100000000001";
    private static final String STEP_UP_HANDLE = "step-up-handle-synthetic-1";
    private static final int SECURITY_NO = 202;
    private static final String PROVIDER = "999998";

    private OneIdEnvelopeCipher cipher;
    private OneIdProfileRuntimeLoader profileLoader;
    private OneIdAuthAttemptDao authAttemptDao;
    private OneIdTokenExchangeClient tokenExchangeClient;
    private OneIdTokenValidator tokenValidator;
    private OneIdTokenCleanupService tokenCleanupService;
    private OneIdStepUpService stepUpService;
    private OneIdAuthorizationFlowService flowService;
    private OneIdRegistrationProfile profile;
    private String correlationValue;

    @BeforeEach
    void setUp() {
        byte[] key = new byte[OneIdKeyring.KEY_BYTES];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) (i + 19);
        }
        cipher = new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key)));
        profileLoader = mock(OneIdProfileRuntimeLoader.class);
        authAttemptDao = mock(OneIdAuthAttemptDao.class);
        OneIdKeystoreAccess keystoreAccess = mock(OneIdKeystoreAccess.class);
        tokenExchangeClient = mock(OneIdTokenExchangeClient.class);
        tokenValidator = mock(OneIdTokenValidator.class);
        tokenCleanupService = mock(OneIdTokenCleanupService.class);
        stepUpService = mock(OneIdStepUpService.class);
        OneIdSecurityAuditService auditService = mock(OneIdSecurityAuditService.class);
        when(auditService.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("ONEID-0123456789ABCDEF");

        profile = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        profile.setClientId("carlos-pst-client");
        profile.setCallbackUri("https://emr.example/carlos/oneId/callback");
        profile.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        profile.setResponseMode(OneIdResponseMode.QUERY);

        when(profileLoader.decryptSecrets(any())).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);
        when(keystoreAccess.loadValidatedRsaKey(any(), any(), any(), any())).thenReturn(
                new OneIdKeystoreAccess.LoadedRsaKeyEntry("rp-sign-1", mock(RSAPrivateKey.class), null, null));
        when(tokenExchangeClient.exchangeCode(any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(
                new OneIdTokenExchangeClient.TokenExchangeResult(
                        OneIdTokenExchangeClient.ExchangeStatus.SUCCESS, 200, null,
                        "id-token", "access-token", null, 600L, Set.of("openid"), "OK"));
        when(stepUpService.completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(
                new OneIdStepUpService.StepUpCompletionOutcome(true, false, 501L, null, "ONEID-0123456789ABCDEF"));
        when(authAttemptDao.claimAtomically(eq(42L), eq("LAUNCHED"), eq("CLAIMED"), eq(NOW))).thenReturn(1);

        flowService = new OneIdAuthorizationFlowService(
                profileLoader, authAttemptDao, new OneIdRateLimiter(), cipher, keystoreAccess,
                tokenExchangeClient, tokenValidator, tokenCleanupService,
                mock(OneIdDirectLoginService.class), stepUpService, auditService, CLOCK);
        correlationValue = OneIdCorrelationCookie.mintValue();
    }

    @Test
    @DisplayName("should complete the switch when the gateway is on and only the access token names the requested organisation")
    void shouldCompleteSwitch_whenGatewayOnAndOnlyAccessTokenNamesRequestedOrganisation() {
        OneIdAuthorizationFlowService.CallbackOutcome outcome = callback(true, tokens(null, REQUESTED));

        assertThat(outcome.success()).isTrue();
        assertThat(outcome.redirectPath())
                .isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.resolvePath("/carlos"));
        // A request that named its organisation with the gateway on asked for the gateway's token.
        verify(stepUpService).completeStepUp(any(), any(), any(), eq(profile), any(), eq(true), eq("127.0.0.1"));
        verify(tokenExchangeClient).exchangeCode(any(), any(), any(), any(), any(), eq(true), any());
        verify(tokenCleanupService, never()).quarantineTokens(
                any(), any(), any(), anyLong(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("should complete the switch when the gateway is on and both tokens name the requested organisation")
    void shouldCompleteSwitch_whenGatewayOnAndBothTokensNameRequestedOrganisation() {
        assertThat(callback(true, tokens(REQUESTED, REQUESTED)).success()).isTrue();
        verify(stepUpService).completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("should refuse the switch and queue the tokens for revocation when the gateway is on and the access token names another organisation")
    void shouldRefuseSwitch_whenGatewayOnAndAccessTokenNamesAnotherOrganisation() {
        assertSwitchRefused(callback(true, tokens(null, OTHER)));
    }

    @Test
    @DisplayName("should refuse the switch when the gateway is on and the two tokens name different organisations, even if one is the requested one")
    void shouldRefuseSwitch_whenGatewayOnAndTokensDisagree() {
        assertSwitchRefused(callback(true, tokens(REQUESTED, OTHER)));
    }

    @Test
    @DisplayName("should refuse the switch when the gateway is on and neither token names an organisation")
    void shouldRefuseSwitch_whenGatewayOnAndTokensNameNoOrganisation() {
        assertSwitchRefused(callback(true, tokens(null, null)));
    }

    @Test
    @DisplayName("should go by the ID token alone, as before, when the gateway is off")
    void shouldGoByIdTokenAlone_whenGatewayOff() {
        // Unchanged behaviour: with the gateway off the access token's claim is not looked at.
        assertThat(callback(false, tokens(REQUESTED, OTHER)).success()).isTrue();
        verify(stepUpService).completeStepUp(any(), any(), any(), any(), any(), eq(false), any());
        verify(tokenExchangeClient).exchangeCode(any(), any(), any(), any(), any(), eq(false), any());
    }

    @Test
    @DisplayName("should refuse the switch, as before, when the gateway is off and the ID token names no organisation")
    void shouldRefuseSwitch_whenGatewayOffAndIdTokenNamesNoOrganisation() {
        assertSwitchRefused(callback(false, tokens(null, REQUESTED)));
    }

    @Test
    @DisplayName("should complete the switch when the request named the bare UPI and the token writes it with the namespace")
    void shouldCompleteSwitch_whenRequestIsBareAndTokenIsPrefixed() {
        assertThat(callback(true, OneIdAuthorizationFlowService.FLOW_UAO_SWITCH, REQUESTED_BARE,
                OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT, null, tokens(null, REQUESTED)).success()).isTrue();
        verify(stepUpService).completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("should complete the switch when the request named the namespace and the tokens write the bare UPI")
    void shouldCompleteSwitch_whenRequestIsPrefixedAndTokensAreBare() {
        assertThat(callback(true, tokens(REQUESTED_BARE, REQUESTED_BARE)).success()).isTrue();
        verify(stepUpService).completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("should complete the switch when the two tokens write the requested organisation in different notations")
    void shouldCompleteSwitch_whenTokensDifferOnlyInNotation() {
        assertThat(callback(true, tokens(REQUESTED_BARE, REQUESTED)).success()).isTrue();
        verify(stepUpService).completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("should go by the ID token in either notation when the gateway is off")
    void shouldAcceptEitherNotation_whenGatewayOff() {
        assertThat(callback(false, tokens(REQUESTED_BARE, null)).success()).isTrue();
        verify(stepUpService).completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("should refuse the switch when the token names another organisation in the other notation")
    void shouldRefuseSwitch_whenTokenNamesAnotherOrganisationInOtherNotation() {
        assertSwitchRefused(callback(true, tokens(null, OTHER_BARE)));
    }

    @Test
    @DisplayName("should keep the reconnect's destination for the picker when the user must still choose an organisation")
    void shouldKeepDestinationForPicker_whenPickerIsRequired() {
        when(stepUpService.completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(
                new OneIdStepUpService.StepUpCompletionOutcome(true, true, 501L, null, "ONEID-0123456789ABCDEF"));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);

        OneIdAuthorizationFlowService.CallbackOutcome outcome = callback(
                true, OneIdAuthorizationFlowService.FLOW_STEP_UP, null,
                OneIdReturnDestination.DHDR_RESUME, session, tokens(null, null));

        assertThat(outcome.success()).isTrue();
        assertThat(outcome.redirectPath())
                .isEqualTo(OneIdReturnDestination.ONEID_UAO_SELECT.resolvePath("/carlos"));
        String grantSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(STEP_UP_HANDLE));
        assertThat(OneIdPickerReturn.resolve(session, grantSha, NOW.plusSeconds(30)))
                .isEqualTo(OneIdReturnDestination.DHDR_RESUME);
        // Kept for that grant only.
        assertThat(OneIdPickerReturn.resolve(session, "0".repeat(64), NOW.plusSeconds(30)))
                .isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
    }

    @Test
    @DisplayName("should go straight to the reconnect's destination and keep nothing when no picker is needed")
    void shouldGoStraightToDestination_whenNoPickerIsNeeded() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);
        String grantSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(STEP_UP_HANDLE));
        // Left behind by an earlier reconnect that was abandoned at the picker.
        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, grantSha, NOW);

        OneIdAuthorizationFlowService.CallbackOutcome outcome = callback(
                true, OneIdAuthorizationFlowService.FLOW_UAO_SWITCH, REQUESTED,
                OneIdReturnDestination.DHDR_RESUME, session, tokens(null, REQUESTED));

        assertThat(outcome.success()).isTrue();
        assertThat(outcome.redirectPath()).isEqualTo("/carlos/dhdr/resume");
        assertThat(OneIdPickerReturn.resolve(session, grantSha, NOW.plusSeconds(30)))
                .isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
    }

    @Test
    @DisplayName("should keep nothing for the picker when the reconnect asked for the account page")
    void shouldKeepNothingForPicker_whenDestinationIsAccountPage() {
        when(stepUpService.completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(
                new OneIdStepUpService.StepUpCompletionOutcome(true, true, 501L, null, "ONEID-0123456789ABCDEF"));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);
        String grantSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(STEP_UP_HANDLE));
        OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, grantSha, NOW);

        OneIdAuthorizationFlowService.CallbackOutcome outcome = callback(
                true, OneIdAuthorizationFlowService.FLOW_STEP_UP, null,
                OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT, session, tokens(null, null));

        assertThat(outcome.redirectPath())
                .isEqualTo(OneIdReturnDestination.ONEID_UAO_SELECT.resolvePath("/carlos"));
        assertThat(OneIdPickerReturn.resolve(session, grantSha, NOW.plusSeconds(30)))
                .isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
    }

    // ---- a connect that could not name its organisation at the start (gateway on) ----

    @Test
    @DisplayName("should ask ONE ID for the gateway's token, naming the organisation, once a connect that named none has settled it")
    void shouldAskForGatewayToken_whenIdentityOnlyConnectSettledTheOrganisation() {
        when(stepUpService.completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(
                new OneIdStepUpService.StepUpCompletionOutcome(
                        true, false, 501L, REQUESTED, null, "ONEID-0123456789ABCDEF"));
        when(stepUpService.settleLaunchOrganisation(profile, PROVIDER, REQUESTED)).thenReturn(
                new OneIdUaoService.LaunchOrganisation(OneIdUaoService.LaunchOrganisationStatus.NAMED, REQUESTED));
        profile.setApprovedGatewayScopes(List.of("user/MedicationDispense.read"));
        profile.setApprovedResourceProfiles(List.of("http://ehealthontario.ca/StructureDefinition/ca-on-dhdr-profile-MedicationDispense"));
        MockHttpSession session = signedInSession();

        OneIdAuthorizationFlowService.CallbackOutcome outcome = callback(
                true, OneIdAuthorizationFlowService.FLOW_STEP_UP, null,
                OneIdReturnDestination.DHDR_RESUME, session, tokens(OTHER, OTHER));

        // The first round trip asked for identity only, and its tokens were treated that way.
        verify(tokenExchangeClient).exchangeCode(any(), any(), any(), any(), any(), eq(false), any());
        verify(stepUpService).completeStepUp(any(), any(), any(), eq(profile), any(), eq(false), eq("127.0.0.1"));
        // The second names the organisation and asks for the gateway's scopes and profiles.
        assertThat(outcome.success()).isTrue();
        assertThat(outcome.redirectPath())
                .startsWith(profile.getAuthorizeUrl())
                .contains("uao=" + java.net.URLEncoder.encode(REQUESTED, java.nio.charset.StandardCharsets.UTF_8))
                .contains("user%2FMedicationDispense.read")
                .contains("_profile=");
        org.mockito.ArgumentCaptor<OneIdAuthAttempt> launched = org.mockito.ArgumentCaptor.forClass(OneIdAuthAttempt.class);
        verify(authAttemptDao).persist(launched.capture());
        assertThat(launched.getValue().getFlowType()).isEqualTo(OneIdAuthorizationFlowService.FLOW_UAO_SWITCH);
        assertThat(launched.getValue().getRequestedUaoUpi()).isEqualTo(REQUESTED);
        assertThat(launched.getValue().getReturnDestination()).isEqualTo(OneIdReturnDestination.DHDR_RESUME.name());
        assertThat(launched.getValue().getIntendedSecurityNo()).isEqualTo(SECURITY_NO);
        assertThat(launched.getValue().getIntendedProviderNo()).isEqualTo(PROVIDER);
    }

    @Test
    @DisplayName("should end at the status page, not at the destination, when the request for the gateway's token cannot be sent")
    void shouldEndAtStatusPage_whenGatewayTokenRequestIsRefused() {
        when(stepUpService.completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(
                new OneIdStepUpService.StepUpCompletionOutcome(
                        true, false, 501L, REQUESTED, null, "ONEID-0123456789ABCDEF"));
        // The organisation was withdrawn between the sign-in and the second request.
        when(stepUpService.settleLaunchOrganisation(profile, PROVIDER, REQUESTED)).thenReturn(
                new OneIdUaoService.LaunchOrganisation(OneIdUaoService.LaunchOrganisationStatus.NOT_ASSIGNED, null));

        OneIdAuthorizationFlowService.CallbackOutcome outcome = callback(
                true, OneIdAuthorizationFlowService.FLOW_STEP_UP, null,
                OneIdReturnDestination.DHDR_RESUME, signedInSession(), tokens(null, null));

        assertThat(outcome.success()).isFalse();
        assertThat(outcome.reasonCode()).isEqualTo("UAO_NOT_AUTHORIZED");
        assertThat(outcome.redirectPath()).startsWith("/carlos/oneId/status?reason=UAO_NOT_AUTHORIZED");
        verify(authAttemptDao, never()).persist(any());
    }

    @Test
    @DisplayName("should omit the step-up success reference when no gateway launch audit exists")
    void shouldOmitStepUpReference_whenGatewayLaunchHasNoAudit() {
        when(stepUpService.completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(
                new OneIdStepUpService.StepUpCompletionOutcome(
                        true, false, 501L, null, null, "ONEID-0123456789ABCDEF"));

        OneIdAuthorizationFlowService.CallbackOutcome outcome = callback(
                true, OneIdAuthorizationFlowService.FLOW_STEP_UP, null,
                OneIdReturnDestination.DHDR_RESUME, signedInSession(), tokens(null, null));

        assertThat(outcome.reasonCode()).isEqualTo("NO_ACTIVE_UAO");
        assertThat(outcome.supportRef()).isNull();
        assertThat(outcome.redirectPath()).doesNotContain("ref=");
    }

    @Test
    @DisplayName("should not ask for the gateway's token in anyone's name when the session no longer holds a signed-in user")
    void shouldNotAskForGatewayToken_whenSessionHoldsNoUser() {
        when(stepUpService.completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(
                new OneIdStepUpService.StepUpCompletionOutcome(
                        true, false, 501L, REQUESTED, null, "ONEID-0123456789ABCDEF"));

        OneIdAuthorizationFlowService.CallbackOutcome outcome = callback(
                true, OneIdAuthorizationFlowService.FLOW_STEP_UP, null,
                OneIdReturnDestination.DHDR_RESUME, new MockHttpSession(), tokens(null, null));

        assertThat(outcome.success()).isFalse();
        assertThat(outcome.reasonCode()).isEqualTo("SESSION_NOT_READY");
        assertThat(outcome.supportRef()).isNull();
        assertThat(outcome.redirectPath()).doesNotContain("ref=");
        verify(stepUpService, never()).settleLaunchOrganisation(any(), any(), any());
        verify(authAttemptDao, never()).persist(any());
    }

    @Test
    @DisplayName("should go straight to the destination after a connect that named no organisation when the gateway is off")
    void shouldGoStraightToDestination_whenGatewayOffAndConnectNamedNone() {
        when(stepUpService.completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(
                new OneIdStepUpService.StepUpCompletionOutcome(
                        true, false, 501L, REQUESTED, null, "ONEID-0123456789ABCDEF"));

        OneIdAuthorizationFlowService.CallbackOutcome outcome = callback(
                false, OneIdAuthorizationFlowService.FLOW_STEP_UP, null,
                OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT, signedInSession(), tokens(null, null));

        assertThat(outcome.success()).isTrue();
        assertThat(outcome.redirectPath())
                .isEqualTo(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.resolvePath("/carlos"));
        verify(stepUpService).completeStepUp(any(), any(), any(), any(), any(), eq(false), any());
        verify(authAttemptDao, never()).persist(any());
    }

    private static MockHttpSession signedInSession() {
        MockHttpSession session = new MockHttpSession();
        Security security = new Security();
        security.setSecurityNo(SECURITY_NO);
        security.setProviderNo(PROVIDER);
        session.setAttribute("user", PROVIDER);
        session.setAttribute(SessionConstants.LOGGED_IN_SECURITY, security);
        return session;
    }

    private void assertSwitchRefused(OneIdAuthorizationFlowService.CallbackOutcome outcome) {
        assertThat(outcome.success()).isFalse();
        assertThat(outcome.reasonCode()).isEqualTo("UAO_SWITCH_MISMATCH");
        verify(stepUpService, never()).completeStepUp(any(), any(), any(), any(), any(), anyBoolean(), any());
        // The tokens of the refused sign-in are handed to cleanup, attached to no grant.
        verify(tokenCleanupService).quarantineTokens(
                eq(DEPLOY_ID), eq(null), eq(202), eq(1L), eq(profile), any(), eq(false), any());
    }

    /** Runs a switch callback for {@link #REQUESTED} with the validator returning the given tokens. */
    private OneIdAuthorizationFlowService.CallbackOutcome callback(boolean gatewayEnabled, OneIdVerifiedTokens tokens) {
        return callback(gatewayEnabled, OneIdAuthorizationFlowService.FLOW_UAO_SWITCH, REQUESTED,
                OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT, null, tokens);
    }

    /**
     * Runs a callback of the given flow with the validator returning the given tokens.
     *
     * @param requestedUao the organisation the attempt asked ONE ID for, or {@code null} for none
     * @param destination  where the attempt asked to end
     * @param session      the browser's session, or {@code null} for a request without one
     */
    private OneIdAuthorizationFlowService.CallbackOutcome callback(
            boolean gatewayEnabled, String flowType, String requestedUao,
            OneIdReturnDestination destination, MockHttpSession session, OneIdVerifiedTokens tokens) {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOY_ID);
        config.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        config.setProfileGeneration(1L);
        config.setStepUpEnabled(true);
        config.setGatewayEnabled(gatewayEnabled);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));
        // Only a request that named its organisation, with the gateway on, asked for the
        // gateway's token; the validator must be told exactly that, or it returns nothing here.
        boolean gatewayToken = gatewayEnabled
                && OneIdAuthorizationFlowService.FLOW_UAO_SWITCH.equals(flowType)
                && requestedUao != null;
        // A request for identity only may still be answered with a token that names the gateway,
        // so the validator is told to permit it and not to require it.
        OneIdTokenValidator.GatewayAudience gatewayAudience = gatewayToken
                ? OneIdTokenValidator.GatewayAudience.REQUIRED
                : OneIdTokenValidator.GatewayAudience.PERMITTED;
        when(tokenValidator.validateTokenPair(
                any(), anyLong(), any(), any(), any(), eq(gatewayAudience), any(), any()))
                .thenReturn(tokens);

        String stateSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(STATE));
        OneIdAuthAttempt attempt = new OneIdAuthAttempt();
        attempt.setId(42L);
        attempt.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID));
        attempt.setAttemptHex8(ATTEMPT_HEX8);
        attempt.setFlowType(flowType);
        attempt.setStatus(OneIdAuthorizationFlowService.STATUS_LAUNCHED);
        attempt.setStateSha256(stateSha);
        attempt.setCorrelationCookieSha256(
                OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(correlationValue)));
        attempt.setProfileGeneration(1L);
        attempt.setExpectedIssuerExact(OneIdExactBytes.toUtf8Bytes(profile.getIssuer()));
        attempt.setExpectedClientId(profile.getClientId());
        attempt.setExpiresAt(NOW.plusSeconds(200));
        attempt.setIntendedSecurityNo(202);
        attempt.setRequestedUaoUpi(requestedUao);
        attempt.setRequestedScopes("openid");
        attempt.setReturnDestination(destination.name());
        attempt.setEncryptedPkceVerifier(cipher.seal(new OneIdCryptoContext(
                DEPLOY_ID, "oneid_auth_attempt", "encrypted_pkce_verifier", stateSha, "pkce_verifier"),
                "pkce-verifier-synthetic-0123456789"));
        attempt.setEncryptedNonce(cipher.seal(new OneIdCryptoContext(
                DEPLOY_ID, "oneid_auth_attempt", "encrypted_nonce", stateSha, "oidc_nonce"), "nonce-1"));
        when(authAttemptDao.findByStateSha256(stateSha)).thenReturn(Optional.of(attempt));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
        request.setContextPath("/carlos");
        request.setQueryString("code=abc&state=" + STATE);
        request.setCookies(new Cookie(OneIdCorrelationCookie.cookieName(DEPLOY_ID, ATTEMPT_HEX8), correlationValue));
        if (session != null) {
            request.setSession(session);
        }
        return flowService.handleCallback(request, new MockHttpServletResponse(), "127.0.0.1");
    }

    private OneIdVerifiedTokens tokens(String idTokenUao, String accessTokenUao) {
        return new OneIdVerifiedTokens(
                OneIdExactBytes.toUtf8Bytes(profile.getIssuer()),
                OneIdExactBytes.toUtf8Bytes("sub-1"),
                "fp-1", null, "oneid", null, List.of(), NOW, NOW,
                NOW.plusSeconds(600), NOW.plusSeconds(600), NOW.plusSeconds(600),
                "jti-1", "Not Authorized", idTokenUao, "id-token", "access-token", null, Set.of("openid"),
                accessTokenUao, OneIdLaunchParameters.EMPTY);
    }
}
