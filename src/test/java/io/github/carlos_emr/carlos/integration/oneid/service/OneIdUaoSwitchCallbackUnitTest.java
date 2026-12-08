/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.service;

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
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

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

    private OneIdEnvelopeCipher cipher;
    private OneIdProfileRuntimeLoader profileLoader;
    private OneIdAuthAttemptDao authAttemptDao;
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
        OneIdTokenExchangeClient tokenExchangeClient = mock(OneIdTokenExchangeClient.class);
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
        when(stepUpService.completeStepUp(any(), any(), any(), any(), any(), any())).thenReturn(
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
        verify(stepUpService).completeStepUp(any(), any(), any(), eq(profile), any(), eq("127.0.0.1"));
        verify(tokenCleanupService, never()).quarantineTokens(
                any(), any(), any(), anyLong(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("should complete the switch when the gateway is on and both tokens name the requested organisation")
    void shouldCompleteSwitch_whenGatewayOnAndBothTokensNameRequestedOrganisation() {
        assertThat(callback(true, tokens(REQUESTED, REQUESTED)).success()).isTrue();
        verify(stepUpService).completeStepUp(any(), any(), any(), any(), any(), any());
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
        verify(stepUpService).completeStepUp(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("should refuse the switch, as before, when the gateway is off and the ID token names no organisation")
    void shouldRefuseSwitch_whenGatewayOffAndIdTokenNamesNoOrganisation() {
        assertSwitchRefused(callback(false, tokens(null, REQUESTED)));
    }

    private void assertSwitchRefused(OneIdAuthorizationFlowService.CallbackOutcome outcome) {
        assertThat(outcome.success()).isFalse();
        assertThat(outcome.reasonCode()).isEqualTo("UAO_SWITCH_MISMATCH");
        verify(stepUpService, never()).completeStepUp(any(), any(), any(), any(), any(), any());
        // The tokens of the refused sign-in are handed to cleanup, attached to no grant.
        verify(tokenCleanupService).quarantineTokens(
                eq(DEPLOY_ID), eq(null), eq(202), eq(1L), eq(profile), any(), eq(false), any());
    }

    /** Runs a switch callback for {@link #REQUESTED} with the validator returning the given tokens. */
    private OneIdAuthorizationFlowService.CallbackOutcome callback(boolean gatewayEnabled, OneIdVerifiedTokens tokens) {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOY_ID);
        config.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        config.setProfileGeneration(1L);
        config.setStepUpEnabled(true);
        config.setGatewayEnabled(gatewayEnabled);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));
        when(tokenValidator.validateTokenPair(any(), anyLong(), any(), any(), any(), eq(gatewayEnabled), any(), any()))
                .thenReturn(tokens);

        String stateSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(STATE));
        OneIdAuthAttempt attempt = new OneIdAuthAttempt();
        attempt.setId(42L);
        attempt.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID));
        attempt.setAttemptHex8(ATTEMPT_HEX8);
        attempt.setFlowType(OneIdAuthorizationFlowService.FLOW_UAO_SWITCH);
        attempt.setStatus(OneIdAuthorizationFlowService.STATUS_LAUNCHED);
        attempt.setStateSha256(stateSha);
        attempt.setCorrelationCookieSha256(
                OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(correlationValue)));
        attempt.setProfileGeneration(1L);
        attempt.setExpectedIssuerExact(OneIdExactBytes.toUtf8Bytes(profile.getIssuer()));
        attempt.setExpectedClientId(profile.getClientId());
        attempt.setExpiresAt(NOW.plusSeconds(200));
        attempt.setIntendedSecurityNo(202);
        attempt.setRequestedUaoUpi(REQUESTED);
        attempt.setRequestedScopes("openid");
        attempt.setReturnDestination(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.name());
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
