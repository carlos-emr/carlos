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

import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdResponseMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdUaoSelectionSource;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeException;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAuthAttemptDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.filter.SessionCreationForbiddenRequestWrapper;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAuthAttempt;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeyFileFixture;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenExchangeClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdAssuranceCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdCorrelationCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for Slice D cookies, pre-flush login bootstrap, OIDC authorization launch/callback,
 * zero-session {@code form_post} continuation, RFC 9207 {@code iss}/{@code client_id}, and UAO
 * resolution/switching rules.
 *
 * @since 2026-12-05
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID authorization flows, cookies, and UAO")
class OneIdAuthorizationAndSessionFlowsUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-05T06:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String DEPLOY_ID = "carlos-on-clinic-1";
    private static final Pattern INDEPENDENT_CORR_NAME = Pattern.compile("^CARLOS_ONEID_CORR_[0-9a-f]{16}_[0-9a-f]{8}$");
    private static final Pattern INDEPENDENT_CORR_VALUE = Pattern.compile("^[0-9a-f]{64}\\.[0-9a-f]{64}$");
    private static final Pattern INDEPENDENT_ASSURANCE_NAME = Pattern.compile("^CARLOS_ONEID_ASSURANCE_[0-9a-f]{16}$");
    private static final Pattern INDEPENDENT_HEX64 = Pattern.compile("^[0-9a-f]{64}$");

    private OneIdEnvelopeCipher cipher;
    private OneIdProfileRuntimeLoader profileLoader;
    private OneIdAuthAttemptDao authAttemptDao;
    private OneIdRateLimiter rateLimiter;
    private OneIdKeystoreAccess keystoreAccess;
    private OneIdTokenExchangeClient tokenExchangeClient;
    private OneIdTokenValidator tokenValidator;
    private OneIdTokenCleanupService tokenCleanupService;
    private OneIdDirectLoginService directLoginService;
    private OneIdStepUpService stepUpService;
    private OneIdSecurityAuditService auditService;
    private OneIdAuthorizationFlowService flowService;

    @BeforeEach
    void setUp() {
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) (i + 11);
        }
        cipher = new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key)));
        profileLoader = mock(OneIdProfileRuntimeLoader.class);
        authAttemptDao = mock(OneIdAuthAttemptDao.class);
        rateLimiter = new OneIdRateLimiter();
        keystoreAccess = mock(OneIdKeystoreAccess.class);
        tokenExchangeClient = mock(OneIdTokenExchangeClient.class);
        tokenValidator = mock(OneIdTokenValidator.class);
        tokenCleanupService = mock(OneIdTokenCleanupService.class);
        directLoginService = mock(OneIdDirectLoginService.class);
        stepUpService = mock(OneIdStepUpService.class);
        auditService = mock(OneIdSecurityAuditService.class);
        when(auditService.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("ONEID-0123456789ABCDEF");

        flowService = newFlowService();
    }

    private OneIdAuthorizationFlowService newFlowService() {
        return new OneIdAuthorizationFlowService(
                profileLoader,
                authAttemptDao,
                rateLimiter,
                cipher,
                keystoreAccess,
                tokenExchangeClient,
                tokenValidator,
                tokenCleanupService,
                directLoginService,
                stepUpService,
                auditService,
                CLOCK);
    }

    @Test
    @DisplayName("should emit ModSecurity-safe hex correlation and assurance cookies matching exact regexes and rejecting malformed values")
    void shouldEmitHexCorrelationAndAssuranceCookies_matchingExactRegexAndSameSiteContracts() {
        MockHttpServletResponse resp = new MockHttpServletResponse();
        String attemptHex8 = OneIdCorrelationCookie.mintAttemptHex8();
        String corrValue = OneIdCorrelationCookie.mintValue();
        String corrName = OneIdCorrelationCookie.cookieName(DEPLOY_ID, attemptHex8);

        assertThat(INDEPENDENT_CORR_NAME.matcher(corrName).matches()).isTrue();
        assertThat(INDEPENDENT_CORR_VALUE.matcher(corrValue).matches()).isTrue();
        assertThat(OneIdCorrelationCookie.NAME_PATTERN.matcher(corrName).matches()).isTrue();
        assertThat(OneIdCorrelationCookie.VALUE_PATTERN.matcher(corrValue).matches()).isTrue();
        // Malformed names/values MUST be rejected by cookie validators.
        assertThat(OneIdCorrelationCookie.NAME_PATTERN.matcher("CARLOS_ONEID_CORR_ZZZZ_1234").matches()).isFalse();
        assertThat(OneIdCorrelationCookie.VALUE_PATTERN.matcher("not-hex-value!").matches()).isFalse();
        assertThat(OneIdCorrelationCookie.VALUE_PATTERN.matcher("A".repeat(64)).matches()).isFalse();
        assertThat(OneIdCorrelationCookie.VALUE_PATTERN.matcher("a".repeat(63)).matches()).isFalse();

        MockHttpServletRequest badCorrReq = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
        badCorrReq.setCookies(new Cookie(corrName, "UPPERCASE_AND_INVALID"));
        assertThat(OneIdCorrelationCookie.extractSingleValidValue(badCorrReq, DEPLOY_ID, attemptHex8)).isEmpty();

        OneIdCorrelationCookie.emit(resp, "/carlos", DEPLOY_ID, attemptHex8, corrValue, OneIdResponseMode.QUERY);
        String queryHeader = resp.getHeader("Set-Cookie");
        assertThat(queryHeader)
                .contains(corrName + "=" + corrValue)
                .contains("Path=/carlos/oneId")
                .contains("Max-Age=300")
                .contains("Secure")
                .contains("HttpOnly")
                .contains("SameSite=Lax");

        MockHttpServletResponse formResp = new MockHttpServletResponse();
        OneIdCorrelationCookie.emit(formResp, "/carlos", DEPLOY_ID, attemptHex8, corrValue, OneIdResponseMode.FORM_POST);
        assertThat(formResp.getHeader("Set-Cookie")).contains("SameSite=None");

        MockHttpServletResponse assResp = new MockHttpServletResponse();
        String assValue = OneIdAssuranceCookie.mintValue();
        String assName = OneIdAssuranceCookie.cookieName(DEPLOY_ID);
        assertThat(INDEPENDENT_ASSURANCE_NAME.matcher(assName).matches()).isTrue();
        assertThat(INDEPENDENT_HEX64.matcher(assValue).matches()).isTrue();
        assertThat(OneIdAssuranceCookie.NAME_PATTERN.matcher(assName).matches()).isTrue();
        assertThat(OneIdAssuranceCookie.VALUE_PATTERN.matcher(assValue).matches()).isTrue();
        assertThat(OneIdAssuranceCookie.VALUE_PATTERN.matcher("bad;cookie=val").matches()).isFalse();
        MockHttpServletRequest badAssReq = new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect");
        badAssReq.setCookies(new Cookie(assName, "zz".repeat(32)));
        assertThat(OneIdAssuranceCookie.extractSingleValidValue(badAssReq, DEPLOY_ID)).isEmpty();

        OneIdAssuranceCookie.emit(assResp, "/carlos", DEPLOY_ID, assValue);
        assertThat(assResp.getHeader("Set-Cookie"))
                .contains(assName + "=" + assValue)
                .contains("Path=/carlos")
                .contains("Secure")
                .contains("HttpOnly")
                .contains("SameSite=Lax");
    }

    @Test
    @DisplayName("should reject duplicate security cookies directly inside handleCallback before token exchange")
    void shouldRejectDuplicateSecurityCookies_whenMultipleHeadersPresent() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        OneIdProfileConfig config = activeConfig(true, true, false);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
        req.setContextPath("/carlos");
        req.setQueryString("code=abc&state=state-dup");
        String attemptHex8 = "deadbeef";
        String corrName = OneIdCorrelationCookie.cookieName(DEPLOY_ID, attemptHex8);
        String val1 = OneIdCorrelationCookie.mintValue();
        String val2 = OneIdCorrelationCookie.mintValue();
        req.setCookies(new Cookie(corrName, val1), new Cookie(corrName, val2));

        assertThat(OneIdCorrelationCookie.hasDuplicateSecurityCookies(req)).isTrue();
        assertThat(OneIdCorrelationCookie.extractSingleValidValue(req, DEPLOY_ID, attemptHex8)).isEmpty();

        OneIdAuthorizationFlowService.CallbackOutcome outcome =
                flowService.handleCallback(req, new MockHttpServletResponse(), "127.0.0.1");
        assertThat(outcome.success()).isFalse();
        assertThat(outcome.reasonCode()).isEqualTo("DUPLICATE_SECURITY_COOKIE");
        verifyNoInteractions(tokenExchangeClient);
        verifyNoInteractions(authAttemptDao);
    }

    @Test
    @DisplayName("should create zero session and execute zero SQL on index.jsp bootstrap when non-Ontario or disabled")
    void shouldCreateZeroSessionAndRunZeroSql_whenDirectOneIdBootstrapIsInactive() {
        OneIdProfileConfigDao configDao = mock(OneIdProfileConfigDao.class);
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOY_ID);

        // Non-Ontario (BC): zero SQL, zero session
        MockHttpServletRequest bcReq = new MockHttpServletRequest("GET", "/carlos/index");
        OneIdLoginPageBootstrap.State bcState = OneIdLoginPageBootstrap.prepareWithDependencies(
                bcReq, new OneIdFeatureAvailability(() -> "BC"), roots, configDao);
        assertThat(bcState.directLoginEnabled()).isFalse();
        assertThat(bcReq.getSession(false)).isNull();
        verifyNoInteractions(configDao);

        // Ontario but directLoginEnabled=false: zero session
        OneIdLoginPageBootstrap.invalidateCache();
        MockHttpServletRequest onOffReq = new MockHttpServletRequest("GET", "/carlos/index");
        OneIdProfileConfig offConfig = activeConfig(false, false, false);
        when(configDao.findByDeploymentId(any())).thenReturn(Optional.of(offConfig));
        OneIdLoginPageBootstrap.State onOffState = OneIdLoginPageBootstrap.prepareWithDependencies(
                onOffReq, new OneIdFeatureAvailability(() -> "ON"), roots, configDao);
        assertThat(onOffState.directLoginEnabled()).isFalse();
        assertThat(onOffReq.getSession(false)).isNull();

        // Ontario with directLoginEnabled=true: zero HttpSession, stateless HMAC launch nonce, and cached DB lookup
        OneIdLoginPageBootstrap.invalidateCache();
        byte[] rawKey = new byte[32];
        for (int i = 0; i < rawKey.length; i++) {
            rawKey[i] = (byte) (i + 7);
        }
        OneIdKeyring testKeyring = new OneIdKeyring(1, Map.of(1, rawKey));
        OneIdProfileConfig onConfig = activeConfig(true, false, false);
        when(configDao.findByDeploymentId(any())).thenReturn(Optional.of(onConfig));
        MockHttpServletRequest onReq1 = new MockHttpServletRequest("GET", "/carlos/index");
        OneIdLoginPageBootstrap.State onState1 = OneIdLoginPageBootstrap.prepareWithDependencies(
                onReq1, new OneIdFeatureAvailability(() -> "ON"), roots, configDao, testKeyring, CLOCK);
        assertThat(onState1.directLoginEnabled()).isTrue();
        assertThat(onReq1.getSession(false)).isNull();
        assertThat(onState1.csrfTokenName()).isEqualTo(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM);
        assertThat(testKeyring.verifyLaunchNonce(
                DEPLOY_ID, onState1.csrfTokenValue(), NOW, OneIdLoginPageBootstrap.LAUNCH_TOKEN_TTL)).isTrue();

        // Second anonymous GET uses cached enabled state without repeating the DB query
        MockHttpServletRequest onReq2 = new MockHttpServletRequest("GET", "/carlos/index");
        OneIdLoginPageBootstrap.State onState2 = OneIdLoginPageBootstrap.prepareWithDependencies(
                onReq2, new OneIdFeatureAvailability(() -> "ON"), roots, configDao, testKeyring, CLOCK);
        assertThat(onState2.directLoginEnabled()).isTrue();
        assertThat(onReq2.getSession(false)).isNull();
        verify(configDao, org.mockito.Mockito.times(2)).findByDeploymentId(any());
        OneIdLoginPageBootstrap.invalidateCache();
    }

    @Test
    void shouldReloadDirectLoginVisibility_whenAProfileCommitsDuringTheFirstRead() {
        var roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOY_ID);
        var dao = mock(OneIdProfileConfigDao.class);
        var ontario = new OneIdFeatureAvailability(() -> "ON");
        var keyring = OneIdKeyring.generate(1, new java.security.SecureRandom());
        var previous = activeConfig(false, false, false);
        when(dao.findByDeploymentId(any())).thenAnswer(call -> {
            // The administrator enables the button after the query reads the old row.
            OneIdLoginPageBootstrap.invalidateCache();
            return Optional.of(previous);
        }).thenReturn(Optional.of(activeConfig(true, false, false)));

        OneIdLoginPageBootstrap.invalidateCache();
        try {
            for (boolean expected : List.of(false, true, true)) {
                var request = new MockHttpServletRequest("GET", "/carlos/index");
                var state = OneIdLoginPageBootstrap.prepareWithDependencies(request, ontario, roots, dao, keyring, CLOCK);
                assertThat(state.directLoginEnabled()).isEqualTo(expected);
                assertThat(request.getSession(false)).isNull();
            }
            verify(dao, org.mockito.Mockito.times(2)).findByDeploymentId(any());
        } finally {
            OneIdLoginPageBootstrap.invalidateCache();
        }
    }

    @Test
    @DisplayName("should launch PKCE S256 redirect with verified challenge matching decrypted verifier and excluding offline_access")
    void shouldLaunchPkceS256_excludingOfflineAccessAndGatingGatewayScopes() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        profile.setApprovedIdentityScopes(List.of("openid", "profile", "offline_access"));
        profile.setApprovedGatewayScopes(List.of("user/Patient.read"));
        OneIdProfileConfig configNoGateway = activeConfig(true, true, false);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(configNoGateway, profile)));

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/login");
        req.setContextPath("/carlos");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        OneIdAuthorizationFlowService.LaunchOutcome out = flowService.launchAuthorization(
                req, resp, OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN,
                null, null, OneIdReturnDestination.ONEID_DIRECT_CHALLENGE, null, "127.0.0.1");

        assertThat(out.launched()).isTrue();
        assertThat(out.authorizeRedirectUrl())
                .startsWith(profile.getAuthorizeUrl())
                .contains("code_challenge_method=S256")
                .contains("scope=openid+profile")
                .doesNotContain("offline_access")
                .doesNotContain("Patient.read");
        assertThat(resp.getHeader("Set-Cookie")).contains("CARLOS_ONEID_CORR_");

        ArgumentCaptor<OneIdAuthAttempt> captor = ArgumentCaptor.forClass(OneIdAuthAttempt.class);
        verify(authAttemptDao).persist(captor.capture());
        OneIdAuthAttempt persisted = captor.getValue();
        assertThat(persisted.getEncryptedPkceVerifier()).startsWith("{ONEID1}");
        assertThat(persisted.getEncryptedNonce()).startsWith("{ONEID1}");
        assertThat(persisted.getRequestedScopes()).isEqualTo("openid profile");

        // Decrypt persisted PKCE verifier and independently verify S256 code_challenge in authorize URL.
        String decryptedVerifier = cipher.open(
                new OneIdCryptoContext(
                        DEPLOY_ID,
                        "oneid_auth_attempt",
                        "encrypted_pkce_verifier",
                        persisted.getStateSha256(),
                        "pkce_verifier"),
                persisted.getEncryptedPkceVerifier());
        String expectedChallenge = OneIdAuthorizationFlowService.computeS256CodeChallenge(decryptedVerifier);
        Map<String, String> queryMap = parseUrlQuery(out.authorizeRedirectUrl());
        assertThat(queryMap.get("code_challenge")).isEqualTo(expectedChallenge);
        assertThat(queryMap.get("code_challenge_method")).isEqualTo("S256");
    }

    @Test
    @DisplayName("should send the approved resource profiles as one _profile parameter when the request names the organisation")
    void shouldSendResourceProfiles_whenRequestNamesTheOrganisation() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        profile.setApprovedGatewayScopes(List.of("user/MedicationDispense.read"));
        profile.setApprovedResourceProfiles(List.of(
                "http://ehealthontario.ca/StructureDefinition/ca-on-dhdr-profile-MedicationDispense",
                " http://ehealthontario.ca/StructureDefinition/ca-on-dhir-profile-Immunization ",
                "http://ehealthontario.ca/StructureDefinition/ca-on-dhdr-profile-MedicationDispense"));

        String url = launchFor(profile, true, OneIdAuthorizationFlowService.FLOW_STEP_UP, named(ORGANISATION));

        // One parameter; the profiles in order, each once, separated by a space as the scopes are.
        assertThat(url.split("[?&]_profile=", -1)).hasSize(2);
        assertThat(parseUrlQuery(url).get("_profile")).isEqualTo(
                "http://ehealthontario.ca/StructureDefinition/ca-on-dhdr-profile-MedicationDispense"
                        + " http://ehealthontario.ca/StructureDefinition/ca-on-dhir-profile-Immunization");
        // Percent-encoded on the wire: no raw space, colon or slash inside the value.
        String rawValue = url.substring(url.indexOf("_profile=") + "_profile=".length());
        assertThat(rawValue).doesNotContain(" ").doesNotContain("://");
    }

    @Test
    @DisplayName("should send the resource profiles on an organisation switch as well")
    void shouldSendResourceProfiles_whenSwitchingOrganisation() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        profile.setApprovedResourceProfiles(List.of("http://ehealthontario.ca/StructureDefinition/a"));

        String url = launchFor(profile, true, OneIdAuthorizationFlowService.FLOW_UAO_SWITCH, named(ORGANISATION));

        assertThat(parseUrlQuery(url).get("_profile")).isEqualTo("http://ehealthontario.ca/StructureDefinition/a");
    }

    @Test
    @DisplayName("should send no _profile parameter when the gateway is off")
    void shouldSendNoResourceProfiles_whenGatewayIsOff() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        profile.setApprovedResourceProfiles(List.of("http://ehealthontario.ca/StructureDefinition/a"));

        assertThat(launchFor(profile, false, OneIdAuthorizationFlowService.FLOW_STEP_UP, null))
                .doesNotContain("_profile");
        // With the gateway off the registered selection source decides, as it always has.
        verify(stepUpService, never()).settleLaunchOrganisation(any(), any(), any());
    }

    @Test
    @DisplayName("should send no _profile parameter when linking an account, which asks for no gateway access")
    void shouldSendNoResourceProfiles_whenLinkingAnAccount() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        profile.setApprovedResourceProfiles(List.of("http://ehealthontario.ca/StructureDefinition/a"));

        assertThat(launchFor(profile, true, OneIdAuthorizationFlowService.FLOW_LINK, null)).doesNotContain("_profile");
        verify(stepUpService, never()).settleLaunchOrganisation(any(), any(), any());
    }

    @Test
    @DisplayName("should send no _profile parameter when none is registered")
    void shouldSendNoResourceProfiles_whenNoneIsRegistered() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        // A profile stored before the field existed, and one with only blank entries.
        assertThat(launchFor(profile, true, OneIdAuthorizationFlowService.FLOW_STEP_UP, named(ORGANISATION)))
                .doesNotContain("_profile");

        profile.setApprovedResourceProfiles(java.util.Arrays.asList(" ", "", null));
        assertThat(launchFor(profile, true, OneIdAuthorizationFlowService.FLOW_STEP_UP, named(ORGANISATION)))
                .doesNotContain("_profile");
    }

    @Test
    @DisplayName("should turn a connect that names no organisation into a request naming the user's only one")
    void shouldNameSettledOrganisation_whenConnectAsksForNone() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        profile.setApprovedGatewayScopes(List.of("user/MedicationDispense.read"));
        profile.setApprovedResourceProfiles(List.of("http://ehealthontario.ca/StructureDefinition/a"));

        String url = launchFor(profile, true, OneIdAuthorizationFlowService.FLOW_STEP_UP, named(ORGANISATION));

        Map<String, String> query = parseUrlQuery(url);
        assertThat(query.get("uao")).isEqualTo(ORGANISATION);
        assertThat(query.get("scope")).contains("openid").contains("user/MedicationDispense.read");
        assertThat(query.get("_profile")).isEqualTo("http://ehealthontario.ca/StructureDefinition/a");
        verify(stepUpService).settleLaunchOrganisation(profile, "999998", null);

        OneIdAuthAttempt attempt = persistedAttempt();
        assertThat(attempt.getFlowType()).isEqualTo(OneIdAuthorizationFlowService.FLOW_UAO_SWITCH);
        assertThat(attempt.getRequestedUaoUpi()).isEqualTo(ORGANISATION);
        assertThat(attempt.getRequestedScopes()).contains("user/MedicationDispense.read");
    }

    @Test
    @DisplayName("should send the stored notation of the organisation the connect asked for")
    void shouldSendStoredNotation_whenConnectNamesTheOrganisation() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(
                new OneIdProfileRuntimeLoader.LoadedProfile(activeConfig(true, true, true), profile)));
        when(stepUpService.settleLaunchOrganisation(profile, "999998", "100000000002"))
                .thenReturn(named(ORGANISATION));
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/connect");
        req.setContextPath("/carlos");

        // Surrounding white space is dropped before CARLOS looks the organisation up.
        OneIdAuthorizationFlowService.LaunchOutcome out = flowService.launchAuthorization(
                req, new MockHttpServletResponse(), OneIdAuthorizationFlowService.FLOW_UAO_SWITCH,
                202, "999998", OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT, " 100000000002 ", "127.0.0.1");

        assertThat(out.launched()).isTrue();
        assertThat(parseUrlQuery(out.authorizeRedirectUrl()).get("uao")).isEqualTo(ORGANISATION);
        assertThat(persistedAttempt().getRequestedUaoUpi()).isEqualTo(ORGANISATION);
    }

    @Test
    @DisplayName("should ask for identity only when the organisation is chosen in CARLOS after sign-in")
    void shouldAskForIdentityOnly_whenOrganisationIsChosenAfterSignIn() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        profile.setApprovedGatewayScopes(List.of("user/MedicationDispense.read"));
        profile.setApprovedResourceProfiles(List.of("http://ehealthontario.ca/StructureDefinition/a"));

        String url = launchFor(profile, true, OneIdAuthorizationFlowService.FLOW_STEP_UP,
                new OneIdUaoService.LaunchOrganisation(
                        OneIdUaoService.LaunchOrganisationStatus.ASK_AFTER_SIGN_IN, null));

        // A request that asks for a health service without naming the organisation is the one
        // ONE ID answers with its own picker, which OntarioMD does not accept (SSO03.01).
        Map<String, String> query = parseUrlQuery(url);
        assertThat(query).doesNotContainKey("uao").doesNotContainKey("_profile");
        assertThat(query.get("scope")).doesNotContain("MedicationDispense");

        OneIdAuthAttempt attempt = persistedAttempt();
        assertThat(attempt.getFlowType()).isEqualTo(OneIdAuthorizationFlowService.FLOW_STEP_UP);
        assertThat(attempt.getRequestedUaoUpi()).isNull();
        assertThat(attempt.getRequestedScopes()).doesNotContain("MedicationDispense");
    }

    @Test
    @DisplayName("should ask for identity only on an organisation switch that names none and the user has several")
    void shouldAskForIdentityOnly_whenSwitchNamesNoneAndUserHasSeveral() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        profile.setApprovedGatewayScopes(List.of("user/MedicationDispense.read"));
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(
                new OneIdProfileRuntimeLoader.LoadedProfile(activeConfig(true, true, true), profile)));
        when(stepUpService.settleLaunchOrganisation(profile, "999998", null))
                .thenReturn(new OneIdUaoService.LaunchOrganisation(
                        OneIdUaoService.LaunchOrganisationStatus.ASK_AFTER_SIGN_IN, null));
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/connect");
        req.setContextPath("/carlos");

        OneIdAuthorizationFlowService.LaunchOutcome out = flowService.launchAuthorization(
                req, new MockHttpServletResponse(), OneIdAuthorizationFlowService.FLOW_UAO_SWITCH,
                202, "999998", OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT, "  ", "127.0.0.1");

        assertThat(out.launched()).isTrue();
        assertThat(parseUrlQuery(out.authorizeRedirectUrl())).doesNotContainKey("uao");
        assertThat(persistedAttempt().getFlowType()).isEqualTo(OneIdAuthorizationFlowService.FLOW_STEP_UP);
    }

    @Test
    @DisplayName("should refuse the launch before ONE ID is contacted when the user has no organisation")
    void shouldRefuseLaunch_whenUserHasNoOrganisation() {
        OneIdAuthorizationFlowService.LaunchOutcome out = refusedLaunch(
                new OneIdUaoService.LaunchOrganisation(
                        OneIdUaoService.LaunchOrganisationStatus.NONE_ASSIGNED, null), null);

        assertThat(out.launched()).isFalse();
        assertThat(out.authorizeRedirectUrl()).isNull();
        assertThat(out.reasonCode()).isEqualTo("NO_ACTIVE_UAO");
        assertThat(out.supportRef()).isEqualTo("ONEID-0123456789ABCDEF");
        verify(authAttemptDao, never()).persist(any());
        verify(auditService).record(eq(DEPLOY_ID), eq("ONEID_LAUNCH_DENIED"), eq("DENIED"), eq("NO_ACTIVE_UAO"),
                eq(202), eq(202), any(), eq("127.0.0.1"), any(), any());
    }

    @Test
    @DisplayName("should refuse the launch when the organisation asked for is not one of the user's")
    void shouldRefuseLaunch_whenAskedOrganisationIsNotTheUsers() {
        OneIdAuthorizationFlowService.LaunchOutcome out = refusedLaunch(
                new OneIdUaoService.LaunchOrganisation(
                        OneIdUaoService.LaunchOrganisationStatus.NOT_ASSIGNED, null), "100000000009");

        assertThat(out.launched()).isFalse();
        assertThat(out.reasonCode()).isEqualTo("UAO_NOT_AUTHORIZED");
        verify(authAttemptDao, never()).persist(any());
        verify(auditService).record(eq(DEPLOY_ID), eq("ONEID_LAUNCH_DENIED"), eq("DENIED"),
                eq("UAO_NOT_AUTHORIZED"), eq(202), eq(202), any(), eq("127.0.0.1"), any(), any());
    }

    @Test
    @DisplayName("should ask for identity only on a direct sign-in, with the gateway on or off")
    void shouldAskForIdentityOnly_whenSigningInDirectly() {
        for (boolean gatewayEnabled : new boolean[] {true, false}) {
            OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
            profile.setApprovedGatewayScopes(List.of("user/MedicationDispense.read"));
            profile.setApprovedResourceProfiles(List.of("http://ehealthontario.ca/StructureDefinition/a"));
            when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(
                    new OneIdProfileRuntimeLoader.LoadedProfile(activeConfig(true, true, gatewayEnabled), profile)));
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/login");
            req.setContextPath("/carlos");

            OneIdAuthorizationFlowService.LaunchOutcome out = flowService.launchAuthorization(
                    req, new MockHttpServletResponse(), OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN,
                    null, null, OneIdReturnDestination.ONEID_DIRECT_CHALLENGE, null, "127.0.0.1");

            assertThat(out.launched()).isTrue();
            Map<String, String> query = parseUrlQuery(out.authorizeRedirectUrl());
            assertThat(query).doesNotContainKey("uao").doesNotContainKey("_profile");
            assertThat(query.get("scope")).doesNotContain("MedicationDispense");
        }
        verify(stepUpService, never()).settleLaunchOrganisation(any(), any(), any());
    }

    @Test
    @DisplayName("should ask for the gateway's token only when the gateway is on and the request names the organisation")
    void shouldAskForGatewayToken_onlyWhenGatewayOnAndOrganisationNamed() {
        OneIdProfileConfig on = activeConfig(true, true, true);
        OneIdProfileConfig off = activeConfig(true, true, false);

        assertThat(OneIdAuthorizationFlowService.asksForGatewayToken(
                on, OneIdAuthorizationFlowService.FLOW_UAO_SWITCH, ORGANISATION)).isTrue();
        assertThat(OneIdAuthorizationFlowService.asksForGatewayToken(
                off, OneIdAuthorizationFlowService.FLOW_UAO_SWITCH, ORGANISATION)).isFalse();
        assertThat(OneIdAuthorizationFlowService.asksForGatewayToken(
                on, OneIdAuthorizationFlowService.FLOW_UAO_SWITCH, null)).isFalse();
        assertThat(OneIdAuthorizationFlowService.asksForGatewayToken(
                on, OneIdAuthorizationFlowService.FLOW_UAO_SWITCH, "  ")).isFalse();
        assertThat(OneIdAuthorizationFlowService.asksForGatewayToken(
                on, OneIdAuthorizationFlowService.FLOW_STEP_UP, ORGANISATION)).isFalse();
        assertThat(OneIdAuthorizationFlowService.asksForGatewayToken(
                on, OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN, ORGANISATION)).isFalse();
        assertThat(OneIdAuthorizationFlowService.asksForGatewayToken(
                on, OneIdAuthorizationFlowService.FLOW_LINK, ORGANISATION)).isFalse();
    }

    @Test
    @DisplayName("should permit the gateway audience on an identity-only token and require it on the gateway's")
    void shouldPermitGatewayAudience_whenRequestAskedForIdentityOnly() {
        // CARLOS sends no aud and the specification makes the gateway the default audience, so
        // the token of a sign-in or of a connect's first trip may name it. That does not depend
        // on whether this clinic uses the gateway.
        assertThat(OneIdAuthorizationFlowService.gatewayAudience(false))
                .isEqualTo(OneIdTokenValidator.GatewayAudience.PERMITTED);
        assertThat(OneIdAuthorizationFlowService.gatewayAudience(true))
                .isEqualTo(OneIdTokenValidator.GatewayAudience.REQUIRED);
    }

    private static final String ORGANISATION = "2.16.840.1.113883.3.239.9:100000000002";

    private static OneIdUaoService.LaunchOrganisation named(String organisation) {
        return new OneIdUaoService.LaunchOrganisation(OneIdUaoService.LaunchOrganisationStatus.NAMED, organisation);
    }

    /** The one attempt the launch stored. */
    private OneIdAuthAttempt persistedAttempt() {
        ArgumentCaptor<OneIdAuthAttempt> captor = ArgumentCaptor.forClass(OneIdAuthAttempt.class);
        verify(authAttemptDao).persist(captor.capture());
        return captor.getValue();
    }

    /**
     * Launches one authorization for a signed-in user and returns the address the browser is sent to.
     *
     * @param settled what CARLOS settles about the organisation before the user leaves; {@code null}
     *                for a launch that never asks
     */
    private String launchFor(OneIdRegistrationProfile profile, boolean gatewayEnabled, String flowType,
            OneIdUaoService.LaunchOrganisation settled) {
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(
                new OneIdProfileRuntimeLoader.LoadedProfile(activeConfig(true, true, gatewayEnabled), profile)));
        if (settled != null) {
            when(stepUpService.settleLaunchOrganisation(any(), any(), any())).thenReturn(settled);
        }
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/connect");
        req.setContextPath("/carlos");
        String requestedUao = OneIdAuthorizationFlowService.FLOW_UAO_SWITCH.equals(flowType) ? ORGANISATION : null;
        OneIdAuthorizationFlowService.LaunchOutcome out = flowService.launchAuthorization(
                req, new MockHttpServletResponse(), flowType,
                202, "999998", OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT, requestedUao, "127.0.0.1");
        assertThat(out.launched()).as("launch reason %s", out.reasonCode()).isTrue();
        return out.authorizeRedirectUrl();
    }

    /** Launches a connect with the gateway on that CARLOS refuses before ONE ID is contacted. */
    private OneIdAuthorizationFlowService.LaunchOutcome refusedLaunch(
            OneIdUaoService.LaunchOrganisation settled, String requestedUao) {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(
                new OneIdProfileRuntimeLoader.LoadedProfile(activeConfig(true, true, true), profile)));
        when(stepUpService.settleLaunchOrganisation(profile, "999998", requestedUao)).thenReturn(settled);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/connect");
        req.setContextPath("/carlos");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        OneIdAuthorizationFlowService.LaunchOutcome out = flowService.launchAuthorization(
                req, resp, OneIdAuthorizationFlowService.FLOW_STEP_UP,
                202, "999998", OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT, requestedUao, "127.0.0.1");
        // No correlation cookie either: nothing was started.
        assertThat(resp.getHeader("Set-Cookie")).isNull();
        return out;
    }

    @Test
    @DisplayName("should reject duplicate known callback keys while ignoring unknown extension parameters")
    void shouldRejectDuplicateKnownKeysAndIgnoreUnknownParams_onCallbackParse() {
        Map<String, String> ok = OneIdAuthorizationFlowService.parseStrictFormEncoded(
                "code=abc123&state=xyz&custom_ext=ignored&custom_ext=also_ignored".getBytes(StandardCharsets.UTF_8));
        assertThat(ok).containsEntry("code", "abc123").containsEntry("state", "xyz");
        assertThat(ok).doesNotContainKey("custom_ext");

        assertThatThrownBy(() -> OneIdAuthorizationFlowService.parseStrictFormEncoded(
                "code=abc&code=def&state=xyz".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate known callback parameter");

        byte[] invalidUtf8 = new byte[]{(byte) 0xFF, (byte) 0xFE, '=', 'a'};
        assertThatThrownBy(() -> OneIdAuthorizationFlowService.parseStrictFormEncoded(invalidUtf8))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("UTF-8");

        byte[] oversized = new byte[OneIdAuthorizationFlowService.MAX_CALLBACK_BYTES + 1];
        assertThatThrownBy(() -> OneIdAuthorizationFlowService.parseStrictFormEncoded(oversized))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should stage form_post callback with zero HttpSession creation and redirect to /oneId/callbackContinue")
    void shouldStageFormPostWithoutSession_andRedirectToCallbackContinue() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.FORM_POST);
        OneIdProfileConfig config = activeConfig(true, true, false);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));

        String state = "state-token-001";
        String attemptHex8 = "cafebabe";
        String corrVal = OneIdCorrelationCookie.mintValue();
        OneIdAuthAttempt attempt = new OneIdAuthAttempt();
        attempt.setId(42L);
        attempt.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID));
        attempt.setAttemptHex8(attemptHex8);
        attempt.setFlowType(OneIdAuthorizationFlowService.FLOW_STEP_UP);
        attempt.setStatus(OneIdAuthorizationFlowService.STATUS_LAUNCHED);
        attempt.setStateSha256(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(state)));
        attempt.setCorrelationCookieSha256(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(corrVal)));
        attempt.setProfileGeneration(1L);
        attempt.setExpectedIssuerExact(OneIdExactBytes.toUtf8Bytes(profile.getIssuer()));
        attempt.setExpectedClientId(profile.getClientId());
        attempt.setExpiresAt(NOW.plusSeconds(200));

        when(authAttemptDao.findByStateSha256(attempt.getStateSha256())).thenReturn(Optional.of(attempt));
        when(authAttemptDao.claimAtomically(eq(42L), eq("LAUNCHED"), eq("STAGED_FORM_POST"), eq(NOW))).thenReturn(1);

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/callback");
        req.setContextPath("/carlos");
        req.addHeader("Origin", "https://login.pst.oneidfederation.ehealthontario.ca");
        req.addHeader("Sec-Fetch-Mode", "navigate");
        req.addHeader("Sec-Fetch-Dest", "document");
        req.setContentType("application/x-www-form-urlencoded");
        req.setContent(("code=authcode99&state=" + state
                + "&iss=https%3A%2F%2Flogin.pst.oneidfederation.ehealthontario.ca"
                + "%2Fsso%2Foauth2%2Frealms%2Froot%2Frealms%2Fidaaspstoidc&client_id=carlos-pst-client")
                .getBytes(StandardCharsets.UTF_8));
        req.setCookies(new Cookie(OneIdCorrelationCookie.cookieName(DEPLOY_ID, attemptHex8), corrVal));

        MockHttpServletResponse resp = new MockHttpServletResponse();
        // As the boundary filter hands it on: whoever asks this request for a session gets an exception.
        OneIdAuthorizationFlowService.CallbackOutcome out = flowService.handleCallback(
                new SessionCreationForbiddenRequestWrapper(req), resp, "127.0.0.1");

        assertThat(out.success()).isTrue();
        assertThat(out.redirectPath()).startsWith("/carlos/oneId/callbackContinue?ct=");
        assertThat(req.getSession(false)).isNull();
        verify(authAttemptDao).merge(attempt);
        assertThat(attempt.getEncryptedStagedPayload()).startsWith("{ONEID1}");
        verifyNoInteractions(tokenExchangeClient);
    }

    @Test
    @DisplayName("should erase a staged link from the locked row, which another person may be confirming")
    void shouldEraseTheStagedLink_fromTheLockedRow() {
        OneIdAuthAttempt attempt = new OneIdAuthAttempt();
        attempt.setId(43L);
        attempt.setStatus(OneIdAuthorizationFlowService.STATUS_PENDING_LINK_CONFIRM);
        attempt.setEncryptedStagedPayload("{ONEID1}FAKE");
        when(authAttemptDao.findForUpdate(43L)).thenReturn(Optional.of(attempt));

        flowService.eraseStagedLinkAttempt(43L, false);

        verify(authAttemptDao).merge(attempt);
        assertThat(attempt.getStatus()).isEqualTo(OneIdAuthorizationFlowService.STATUS_FAILED);
        assertThat(attempt.getEncryptedStagedPayload()).isNull();
    }

    @Test
    @DisplayName("should answer with the failure page, a reference and an audit row, and log the cause, when the key file cannot be opened")
    void shouldAnswerWithTheFailurePage_whenTheKeyFileCannotBeOpened() {
        when(profileLoader.decryptSecrets(any())).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);
        when(keystoreAccess.loadValidatedRsaKey(any(), any(), any(), any())).thenThrow(new IllegalStateException(
                "Key alias 'fake-alias' is unusable", new IOException("fake-path.p12: keystore password was incorrect")));

        try (LogCapture log = LogCapture.forLogger(OneIdAuthorizationFlowService.class)) {
            assertRefusedReturnFromOneId("KEY_FILE_UNUSABLE", "configured key file could not be opened: signing keystore");

            assertThat(log.messages()).singleElement().asString()
                    .contains("signing keystore", "IllegalStateException", "IOException")
                    .doesNotContain("fake-alias", "fake-path");
        }
    }

    @Test
    @DisplayName("should tell unreadable saved passphrases from a key file that cannot be opened")
    void shouldNameTheSavedPassphrases_whenTheyCannotBeDecrypted() {
        when(profileLoader.decryptSecrets(any())).thenThrow(new OneIdEnvelopeException(
                OneIdEnvelopeException.Reason.AUTHENTICATION_FAILED, "ONE ID envelope failed AES-GCM authentication"));

        try (LogCapture log = LogCapture.forLogger(OneIdAuthorizationFlowService.class)) {
            assertRefusedReturnFromOneId("KEY_PASSPHRASES_UNREADABLE", "saved key file passphrases could not be decrypted");

            assertThat(log.messages()).singleElement().asString()
                    .contains("passphrases", "OneIdEnvelopeException", "AUTHENTICATION_FAILED");
        }
        verifyNoInteractions(keystoreAccess);
    }

    @Test
    @DisplayName("should go on to the token exchange when only an earlier decryption key has an expired certificate")
    void shouldExchangeTheCode_whenAnEarlierDecryptionKeyHasExpired(@TempDir Path keyFolder) throws Exception {
        OneIdKeyFileFixture.addKey(keyFolder.resolve("keys.p12"), "new", "-validity", "30");
        OneIdKeyFileFixture.addExpiredKey(keyFolder.resolve("keys.p12"), "old");
        String password = OneIdKeyFileFixture.STORE_PASSWORD;
        when(profileLoader.decryptSecrets(any())).thenReturn(new OneIdProfileRuntimeLoader.ProfileSecrets(
                password, null, password, null, null, null, null));
        when(tokenExchangeClient.exchangeCode(any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenThrow(new IllegalStateException("FAKE: the exchange was reached"));
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        profile.setSigningKeystorePath("keys.p12");
        profile.setActiveSigningKeyAlias("new");
        profile.setJweMode(OneIdJweMode.REQUIRED);
        profile.setDecryptionKeystorePath("keys.p12");
        profile.setActiveDecryptionKeyAlias("new");
        profile.setPreviousDecryptionKeyAliases(List.of("old"));
        keystoreAccess = new OneIdKeystoreAccess(new OneIdDeploymentTrustRoots(DEPLOY_ID, null, null, keyFolder,
                null, null, "https://emr.example/carlos", true), Clock.systemUTC());

        OneIdAuthorizationFlowService.CallbackOutcome outcome = returnFromOneId(newFlowService(), profile);

        assertThat(outcome.reasonCode()).isEqualTo("UNKNOWN_REMOTE_OUTCOME");
        verify(tokenExchangeClient).exchangeCode(any(), any(), eq("authcode77"), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("should audit each claimed Direct sign-in when two exchanges time out at the same clinic address")
    void shouldAuditEachDirectSignIn_whenTwoExchangesTimeOutAtTheSameAddress() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        when(profileLoader.decryptSecrets(any())).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);
        when(keystoreAccess.loadValidatedRsaKey(any(), any(), any(), any())).thenReturn(
                new OneIdKeystoreAccess.LoadedRsaKeyEntry("rp-sign-1", mock(RSAPrivateKey.class), null, null));
        when(tokenExchangeClient.exchangeCode(any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(new OneIdTokenExchangeClient.TokenExchangeResult(
                        OneIdTokenExchangeClient.ExchangeStatus.EXCHANGE_UNKNOWN,
                        null, null, null, null, null, 0L, Set.of(), "UNKNOWN_REMOTE_OUTCOME:TIMEOUT", null, null));
        String firstRef = "ONEID-1111111111111111";
        String secondRef = "ONEID-2222222222222222";
        when(auditService.record(eq(DEPLOY_ID), eq("ONEID_CALLBACK_REJECTED"), eq("DENIED"),
                eq("UNKNOWN_REMOTE_OUTCOME"), any(), any(), any(), eq("127.0.0.1"), any(), any()))
                .thenReturn(firstRef, secondRef);

        var first = returnFromOneId(flowService, profile, 77L);
        assertThat(persistedAttempt().getStatus()).isEqualTo(OneIdAuthorizationFlowService.STATUS_EXCHANGE_UNKNOWN);
        clearInvocations(authAttemptDao);
        var second = returnFromOneId(flowService, profile, 78L);
        assertThat(persistedAttempt().getStatus()).isEqualTo(OneIdAuthorizationFlowService.STATUS_EXCHANGE_UNKNOWN);

        assertThat(first.supportRef()).isEqualTo(firstRef);
        assertThat(first.redirectPath()).contains("&ref=" + firstRef);
        assertThat(second.supportRef()).isEqualTo(secondRef);
        assertThat(second.redirectPath()).contains("&ref=" + secondRef);
        verify(auditService, times(2)).record(eq(DEPLOY_ID), eq("ONEID_CALLBACK_REJECTED"), eq("DENIED"),
                eq("UNKNOWN_REMOTE_OUTCOME"), any(), any(), any(), eq("127.0.0.1"), any(),
                eq("ambiguous socket timeout during token exchange"));
    }

    @Test
    @DisplayName("should quarantine live raw broker tokens when token validation throws after code exchange succeeded")
    void shouldQuarantineRawBrokerTokens_whenTokenValidationFailsAfterCodeExchange(@TempDir Path keyFolder) throws Exception {
        OneIdKeyFileFixture.addKey(keyFolder.resolve("keys.p12"), "new", "-validity", "30");
        String password = OneIdKeyFileFixture.STORE_PASSWORD;
        when(profileLoader.decryptSecrets(any())).thenReturn(new OneIdProfileRuntimeLoader.ProfileSecrets(
                password, null, null, null, null, null, null));
        OneIdTokenExchangeClient.TokenExchangeResult exchanged = new OneIdTokenExchangeClient.TokenExchangeResult(
                OneIdTokenExchangeClient.ExchangeStatus.SUCCESS,
                200, null, "FAKE-id-token", "FAKE-raw-access-token", "FAKE-raw-refresh-token",
                600L, Set.of("openid"), null, null, null);
        when(tokenExchangeClient.exchangeCode(any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(exchanged);

        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        profile.setSigningKeystorePath("keys.p12");
        profile.setActiveSigningKeyAlias("new");
        keystoreAccess = new OneIdKeystoreAccess(new OneIdDeploymentTrustRoots(DEPLOY_ID, null, null, keyFolder,
                null, null, "https://emr.example/carlos", true), Clock.systemUTC());

        // Case 1: OneIdTokenValidationException
        when(tokenValidator.validateTokenPair(any(), org.mockito.ArgumentMatchers.anyLong(), any(), any(), any(),
                any(OneIdTokenValidator.GatewayAudience.class), any(), any()))
                .thenThrow(new io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidationException(
                        io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidationException.Reason.CLAIM_NONCE_MISMATCH,
                        "FAKE nonce mismatch"));
        OneIdAuthorizationFlowService.CallbackOutcome validationFail = returnFromOneId(newFlowService(), profile);
        assertThat(validationFail.success()).isFalse();
        assertThat(validationFail.reasonCode()).isEqualTo("CLAIM_NONCE_MISMATCH");
        verify(tokenCleanupService).quarantineRejectedRawTokens(
                eq(DEPLOY_ID), any(), eq(1L), eq(profile),
                eq("FAKE-raw-access-token"), eq("FAKE-raw-refresh-token"), any());

        // Case 2: unexpected RuntimeException
        org.mockito.Mockito.clearInvocations(authAttemptDao, tokenCleanupService);
        when(tokenValidator.validateTokenPair(any(), org.mockito.ArgumentMatchers.anyLong(), any(), any(), any(),
                any(OneIdTokenValidator.GatewayAudience.class), any(), any()))
                .thenThrow(new IllegalStateException("FAKE unexpected parser crash"));
        OneIdAuthorizationFlowService.CallbackOutcome runtimeFail = returnFromOneId(newFlowService(), profile);
        assertThat(runtimeFail.success()).isFalse();
        assertThat(runtimeFail.reasonCode()).isEqualTo("UNKNOWN_REMOTE_OUTCOME");
        verify(tokenCleanupService).quarantineRejectedRawTokens(
                eq(DEPLOY_ID), any(), eq(1L), eq(profile),
                eq("FAKE-raw-access-token"), eq("FAKE-raw-refresh-token"), any());
    }

    /** Sends a user to ONE ID and back, and expects the failure page with a reference and one audit row. */
    private void assertRefusedReturnFromOneId(String reasonCode, String auditDetail) {
        OneIdAuthorizationFlowService.CallbackOutcome outcome =
                returnFromOneId(flowService, sampleProfile(OneIdResponseMode.QUERY));

        assertThat(outcome.success()).isFalse();
        assertThat(outcome.reasonCode()).isEqualTo(reasonCode);
        assertThat(outcome.redirectPath()).startsWith("/carlos/oneId/status?")
                .contains("=" + reasonCode).contains("ref=ONEID-");
        assertThat(persistedAttempt().getStatus()).isEqualTo(OneIdAuthorizationFlowService.STATUS_FAILED);
        verify(auditService).record(eq(DEPLOY_ID), eq("ONEID_CALLBACK_REJECTED"), eq("DENIED"),
                eq(reasonCode), any(), any(), any(), eq("127.0.0.1"), any(), eq(auditDetail));
        verifyNoInteractions(tokenExchangeClient);
    }

    /** Sends a user to ONE ID and back with a code. */
    private OneIdAuthorizationFlowService.CallbackOutcome returnFromOneId(
            OneIdAuthorizationFlowService flowService, OneIdRegistrationProfile profile) {
        return returnFromOneId(flowService, profile, 77L);
    }

    private OneIdAuthorizationFlowService.CallbackOutcome returnFromOneId(
            OneIdAuthorizationFlowService flowService, OneIdRegistrationProfile profile, long attemptId) {
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(
                new OneIdProfileRuntimeLoader.LoadedProfile(activeConfig(true, true, false), profile)));
        MockHttpServletRequest launch = new MockHttpServletRequest("POST", "/carlos/oneId/login");
        launch.setContextPath("/carlos");
        MockHttpServletResponse launched = new MockHttpServletResponse();
        OneIdAuthorizationFlowService.LaunchOutcome sentToOneId = flowService.launchAuthorization(
                launch, launched, OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN, null, null,
                OneIdReturnDestination.ONEID_DIRECT_CHALLENGE, null, "127.0.0.1");
        assertThat(sentToOneId.launched()).as("launch reason %s", sentToOneId.reasonCode()).isTrue();
        OneIdAuthAttempt attempt = persistedAttempt();
        attempt.setId(attemptId);
        when(authAttemptDao.findByStateSha256(attempt.getStateSha256())).thenReturn(Optional.of(attempt));
        when(authAttemptDao.claimAtomically(eq(attemptId), any(), eq("CLAIMED"), any())).thenReturn(1);

        MockHttpServletRequest back = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
        back.setContextPath("/carlos");
        back.setQueryString("code=authcode" + attemptId + "&" + parameter(sentToOneId.authorizeRedirectUrl(), "state")
                + "&iss=" + URLEncoder.encode(profile.getIssuer(), StandardCharsets.UTF_8));
        String[] cookie = launched.getHeader("Set-Cookie").split(";", 2)[0].split("=", 2);
        back.setCookies(new Cookie(cookie[0], cookie[1]));

        return flowService.handleCallback(back, new MockHttpServletResponse(), "127.0.0.1");
    }

    /** One {@code name=value} pair of an address, still encoded. */
    private static String parameter(String address, String name) {
        return Arrays.stream(address.substring(address.indexOf('?') + 1).split("&"))
                .filter(pair -> pair.startsWith(name + "=")).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("should reject RFC 9207 iss mismatch prior to token exchange")
    void shouldRejectRfc9207IssMismatch_priorToTokenExchange() {
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        OneIdProfileConfig config = activeConfig(true, true, false);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));

        String state = "state-iss-check";
        String attemptHex8 = "11223344";
        String corrVal = OneIdCorrelationCookie.mintValue();
        OneIdAuthAttempt attempt = new OneIdAuthAttempt();
        attempt.setId(55L);
        attempt.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID));
        attempt.setAttemptHex8(attemptHex8);
        attempt.setStatus(OneIdAuthorizationFlowService.STATUS_LAUNCHED);
        attempt.setStateSha256(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(state)));
        attempt.setCorrelationCookieSha256(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(corrVal)));
        attempt.setProfileGeneration(1L);
        attempt.setExpectedIssuerExact(OneIdExactBytes.toUtf8Bytes(profile.getIssuer()));
        attempt.setExpectedClientId(profile.getClientId());
        attempt.setExpiresAt(NOW.plusSeconds(200));
        when(authAttemptDao.findByStateSha256(attempt.getStateSha256())).thenReturn(Optional.of(attempt));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
        req.setContextPath("/carlos");
        req.setQueryString("code=abc&state=" + state + "&iss=https%3A%2F%2Fevil.invalid");
        req.setCookies(new Cookie(OneIdCorrelationCookie.cookieName(DEPLOY_ID, attemptHex8), corrVal));

        OneIdAuthorizationFlowService.CallbackOutcome out =
                flowService.handleCallback(req, new MockHttpServletResponse(), "127.0.0.1");

        assertThat(out.success()).isFalse();
        assertThat(out.reasonCode()).isEqualTo("ISS_MISMATCH");
        verifyNoInteractions(tokenExchangeClient);
    }

    @Test
    @DisplayName("should enforce UAO DC_GR_16 local authorization, zero-UAO RP_PICKER denial, federation Base64 parsing, and mid-session re-auth rule")
    void shouldEnforceUaoPolicies_forLocalFederationAndMidSessionReauth() {
        OneIdUaoAuthorityDao uaoDao = mock(OneIdUaoAuthorityDao.class);
        OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
        OneIdUaoService uaoService = new OneIdUaoService(uaoDao, grantDao, cipher, auditService, CLOCK);

        OneIdRegistrationProfile localProfile = sampleProfile(OneIdResponseMode.QUERY);
        localProfile.setAuthorityMode(OneIdAuthorityMode.LOCAL_AUTHORIZATION);
        localProfile.setUaoSelectionSource(OneIdUaoSelectionSource.RP_PICKER);

        OneIdVerifiedTokens tokensWithNotAuthorized = new OneIdVerifiedTokens(
                OneIdExactBytes.toUtf8Bytes(localProfile.getIssuer()),
                OneIdExactBytes.toUtf8Bytes("sub-1"),
                "fp1", null, "oneid", null, List.of(), NOW, NOW,
                NOW.plusSeconds(600), NOW.plusSeconds(600), NOW.plusSeconds(600),
                "jti-1", "Not Authorized", "Not Authorized", "idtok", "acctok", null, Set.of("openid"));

        // 0 active UAOs under RP_PICKER MUST deny (never fall through with null UAO).
        when(uaoDao.findActiveByProviderNo("999998")).thenReturn(Collections.emptyList());
        OneIdUaoService.ResolutionResult zeroDenied =
                uaoService.resolveInitialUao(localProfile, tokensWithNotAuthorized, "999998");
        assertThat(zeroDenied.status()).isEqualTo(OneIdUaoService.ResolutionStatus.DENIED);
        assertThat(zeroDenied.reasonCode()).isEqualTo("NO_ACTIVE_UAO");

        // 1 active local UAO succeeds while ignoring Ontario's literal "Not Authorized" placeholder.
        OneIdUaoAuthority row = new OneIdUaoAuthority();
        row.setProviderNo("999998");
        row.setUaoUpiFromString("2.16.840.1.113883.3.239.18.100:CLINIC-A");
        row.setFriendlyName("Clinic A");
        row.setActive(true);
        when(uaoDao.findActiveByProviderNo("999998")).thenReturn(List.of(row));
        OneIdUaoService.ResolutionResult resolved =
                uaoService.resolveInitialUao(localProfile, tokensWithNotAuthorized, "999998");
        assertThat(resolved.status()).isEqualTo(OneIdUaoService.ResolutionStatus.RESOLVED);
        assertThat(resolved.selectedUao().uaoUpi()).isEqualTo("2.16.840.1.113883.3.239.18.100:CLINIC-A");

        // FEDERATION_ENTITLEMENT rejects "Not Authorized" and accepts strict Base64 {"UAO":[...]}.
        OneIdRegistrationProfile fedProfile = sampleProfile(OneIdResponseMode.QUERY);
        fedProfile.setAuthorityMode(OneIdAuthorityMode.FEDERATION_ENTITLEMENT);
        assertThat(uaoService.resolveInitialUao(fedProfile, tokensWithNotAuthorized, "999998").status())
                .isEqualTo(OneIdUaoService.ResolutionStatus.DENIED);

        String validEntJson = "{\"UAO\":[{\"type\":\"UAO\",\"id\":\"2.16.840.1:HOSP1\",\"friendName\":\"Hospital One\"}]}";
        String validEntB64 = Base64.getEncoder().encodeToString(validEntJson.getBytes(StandardCharsets.UTF_8));
        OneIdVerifiedTokens fedTokens = new OneIdVerifiedTokens(
                OneIdExactBytes.toUtf8Bytes(fedProfile.getIssuer()),
                OneIdExactBytes.toUtf8Bytes("sub-1"),
                "fp1", null, "oneid", null, List.of(), NOW, NOW,
                NOW.plusSeconds(600), NOW.plusSeconds(600), NOW.plusSeconds(600),
                "jti-2", validEntB64, "2.16.840.1:HOSP1", "idtok", "acctok", null, Set.of("openid"));
        OneIdUaoService.ResolutionResult fedResolved = uaoService.resolveInitialUao(fedProfile, fedTokens, "999998");
        assertThat(fedResolved.status()).isEqualTo(OneIdUaoService.ResolutionStatus.RESOLVED);
        assertThat(fedResolved.selectedUao().friendlyName()).isEqualTo("Hospital One");

        // Mid-session UAO switch rule: gatewayEnabled=true forces fresh OIDC auth (never in-place mutation).
        OneIdProfileConfig gatewayOnConfig = activeConfig(true, true, true);
        assertThat(uaoService.requiresReauthForMidSessionUaoSwitch(localProfile, gatewayOnConfig)).isTrue();
        OneIdBrowserGrant activeGrant = new OneIdBrowserGrant();
        activeGrant.setStatus("ACTIVE");
        assertThatThrownBy(() -> uaoService.bindSelectedUao(
                activeGrant, localProfile, gatewayOnConfig, "2.16.840.1:CLINIC-B", "999998", true, "127.0.0.1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("fresh OIDC authorization");

        // LOCAL_AUTHORIZATION + BROKER MUST deny when 0 active local UAOs exist (never synthesize broker option).
        OneIdRegistrationProfile brokerLocalProfile = sampleProfile(OneIdResponseMode.QUERY);
        brokerLocalProfile.setAuthorityMode(OneIdAuthorityMode.LOCAL_AUTHORIZATION);
        brokerLocalProfile.setUaoSelectionSource(OneIdUaoSelectionSource.BROKER);
        when(uaoDao.findActiveByProviderNo("999999")).thenReturn(Collections.emptyList());
        OneIdVerifiedTokens brokerSuppliedUaoTokens = new OneIdVerifiedTokens(
                OneIdExactBytes.toUtf8Bytes(brokerLocalProfile.getIssuer()),
                OneIdExactBytes.toUtf8Bytes("sub-broker"),
                "fp-broker", null, "oneid", null, List.of(), NOW, NOW,
                NOW.plusSeconds(600), NOW.plusSeconds(600), NOW.plusSeconds(600),
                "jti-broker", "Not Authorized", "2.16.840.1:UNAPPROVED", "idtok", "acctok", null, Set.of("openid"));
        OneIdUaoService.ResolutionResult brokerDenied =
                uaoService.resolveInitialUao(brokerLocalProfile, brokerSuppliedUaoTokens, "999999");
        assertThat(brokerDenied.status()).isEqualTo(OneIdUaoService.ResolutionStatus.DENIED);
        assertThat(brokerDenied.reasonCode()).isEqualTo("NO_ACTIVE_UAO");

        // Malformed UTF-8 bytes inside Base64 serviceEntitlements MUST be rejected (not replaced).
        byte[] badUtf8Json = new byte[]{'[', '{', '"', 'i', 'd', '"', ':', '"', (byte) 0xFF, (byte) 0xFE, '"', '}', ']'};
        String badUtf8B64 = Base64.getEncoder().encodeToString(badUtf8Json);
        assertThatThrownBy(() -> uaoService.parseFederationEntitlements(badUtf8B64))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("UTF-8");
    }

    @Test
    @DisplayName("should reject unknown flowType, cross-deployment state, and read pre-captured FORM_POST body")
    void shouldRejectUnknownFlowTypeAndCrossDeploymentState_andHonorPreCapturedFormPostBody() {
        OneIdAuthorizationFlowService.LaunchOutcome badFlow = flowService.launchAuthorization(
                new MockHttpServletRequest("POST", "/carlos/oneId/login"),
                new MockHttpServletResponse(),
                "UNKNOWN_TYPO_FLOW",
                null, null, OneIdReturnDestination.PROVIDER_HOME, null, "127.0.0.1");
        assertThat(badFlow.launched()).isFalse();
        assertThat(badFlow.reasonCode()).isEqualTo("UNSUPPORTED_FLOW_TYPE");
        verifyNoInteractions(authAttemptDao);

        // Cross-deployment attempt must be treated as UNKNOWN_STATE.
        OneIdRegistrationProfile profile = sampleProfile(OneIdResponseMode.QUERY);
        OneIdProfileConfig config = activeConfig(true, true, false);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));

        String state = "cross-tenant-state";
        String stateSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(state));
        OneIdAuthAttempt otherTenantAttempt = new OneIdAuthAttempt();
        otherTenantAttempt.setId(99L);
        otherTenantAttempt.setDeploymentId(OneIdExactBytes.toUtf8Bytes("other-clinic-deployment"));
        otherTenantAttempt.setStateSha256(stateSha);
        otherTenantAttempt.setStatus(OneIdAuthorizationFlowService.STATUS_LAUNCHED);
        otherTenantAttempt.setExpiresAt(NOW.plusSeconds(120));
        when(authAttemptDao.findByStateSha256(stateSha)).thenReturn(Optional.of(otherTenantAttempt));

        MockHttpServletRequest crossReq = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
        crossReq.setContextPath("/carlos");
        crossReq.setQueryString("code=abc&state=" + state);
        OneIdAuthorizationFlowService.CallbackOutcome crossOut =
                flowService.handleCallback(crossReq, new MockHttpServletResponse(), "127.0.0.1");
        assertThat(crossOut.success()).isFalse();
        assertThat(crossOut.reasonCode()).isEqualTo("UNKNOWN_STATE");

        // Pre-captured FORM_POST body attribute must be parsed even if servlet input stream is empty.
        OneIdRegistrationProfile formProfile = sampleProfile(OneIdResponseMode.FORM_POST);
        MockHttpServletRequest formReq = new MockHttpServletRequest("POST", "/carlos/oneId/callback");
        formReq.setContentType("application/x-www-form-urlencoded");
        formReq.addHeader("Origin", URI.create(formProfile.getIssuer()).getScheme() + "://"
                + URI.create(formProfile.getIssuer()).getAuthority());
        formReq.setAttribute(
                OneIdAuthorizationFlowService.ATTR_CAPTURED_FORM_POST_BODY,
                "code=pre-captured-code&state=pre-captured-state".getBytes(StandardCharsets.UTF_8));
        Map<String, String> parsed =
                OneIdAuthorizationFlowService.parseAndValidateFormPostCallback(formReq, formProfile);
        assertThat(parsed)
                .containsEntry("code", "pre-captured-code")
                .containsEntry("state", "pre-captured-state");
    }

    private static Map<String, String> parseUrlQuery(String url) {
        String rawQuery = URI.create(url).getRawQuery();
        Map<String, String> map = new LinkedHashMap<>();
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                map.put(
                        URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8));
            }
        }
        return map;
    }

    private static OneIdProfileConfig activeConfig(boolean direct, boolean stepUp, boolean gateway) {
        OneIdProfileConfig cfg = new OneIdProfileConfig();
        cfg.setDeploymentIdFromString(DEPLOY_ID);
        cfg.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        cfg.setActiveProfileJson("{\"clientId\":\"carlos-pst-client\"}");
        cfg.setProfileGeneration(1L);
        cfg.setDirectLoginEnabled(direct);
        cfg.setStepUpEnabled(stepUp);
        cfg.setGatewayEnabled(gateway);
        return cfg;
    }

    private static OneIdRegistrationProfile sampleProfile(OneIdResponseMode mode) {
        OneIdRegistrationProfile p = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        p.setClientId("carlos-pst-client");
        p.setCallbackUri("https://emr.example/carlos/oneId/callback");
        p.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        p.setResponseMode(mode);
        return p;
    }
}
