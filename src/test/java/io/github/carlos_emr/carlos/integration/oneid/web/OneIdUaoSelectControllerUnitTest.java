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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.web.utils.UserRoleUtils;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdRateLimiter;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdTokenCleanupService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdPickerReturn;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Where the organisation picker ({@code OneIdUaoSelectController}) sends the user when it finishes,
 * and whether its page announces the change to the user's other windows.
 *
 * <p>A "Connect ONE ID" started from another feature names where it wants to end. When the user
 * must first choose an organisation, the callback keeps that destination for the picker
 * ({@link OneIdPickerReturn}). These tests pin that the picker uses it only for the grant it was
 * kept for, discards it on every outcome of a submission, and otherwise ends on the ONE ID
 * account page exactly as before.</p>
 *
 * <p>FAKE data only.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID organisation picker: final destination and the announcement to other windows")
class OneIdUaoSelectControllerUnitTest {

    private static final String DEPLOYMENT = "fake-deployment";
    private static final String STEP_UP_HANDLE = "fake-step-up-handle";
    private static final String DIRECT_HANDLE = "fake-pending-direct-handle";
    private static final String ORG_A = "2.16.840.1.113883.3.239.9:100000000001";
    private static final String ACCOUNT_PAGE = "/carlos/provider/oneIdAccount";

    private final OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
    private final OneIdUaoService uaoService = mock(OneIdUaoService.class);
    private final OneIdDirectLoginService directLoginService = mock(OneIdDirectLoginService.class);
    private final OneIdStepUpService stepUpService = mock(OneIdStepUpService.class);
    private final OneIdAuthorizationFlowService flowService = mock(OneIdAuthorizationFlowService.class);
    private final PrimarySessionCompletionService completionService = mock(PrimarySessionCompletionService.class);

    private OneIdProfileConfig config;
    private OneIdRegistrationProfile profile;
    /** The form of the controller that was made last. */
    private String selectedUaoUpi;

    @BeforeEach
    void setUp() {
        config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOYMENT);
        profile = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        profile.setAuthorityMode(OneIdAuthorityMode.LOCAL_AUTHORIZATION);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));
        // No already-active grant passes the dual-proof check unless a test says so.
        when(stepUpService.verifyDualProofGrant(any(), any(), any(), anyBoolean())).thenReturn(Optional.empty());
        when(grantDao.transitionStatusConditionally(anyLong(), anyString(), anyString(), any())).thenReturn(1);
        when(uaoService.eligibleOptions(any(), any()))
                .thenReturn(List.of(new OneIdUaoService.UaoOption(ORG_A, "Fake Clinic A", "LOCAL", false)));
    }

    private OneIdUaoSelectController action(OneIdActionScenario scenario) {
        return action(scenario, directLoginService);
    }

    private OneIdUaoSelectController action(OneIdActionScenario scenario, OneIdDirectLoginService directLoginService) {
        OneIdUaoSelectController action = new OneIdUaoSelectController(
                scenario.securityInfoManager, OneIdActionScenario.ontario(), providerOf(profileLoader), providerOf(grantDao),
                providerOf(uaoService), providerOf(directLoginService), providerOf(stepUpService), providerOf(flowService), providerOf(completionService));
        selectedUaoUpi = ORG_A;
        return action;
    }

    /** A step-up grant waiting at the picker, found through the session's step-up handle. */
    private OneIdBrowserGrant pendingStepUpGrant(OneIdActionScenario scenario) {
        OneIdBrowserGrant grant = grant(STEP_UP_HANDLE, OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
        scenario.request.getSession(true).setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);
        when(grantDao.findByGrantHandleSha256(grant.getGrantHandleSha256())).thenReturn(Optional.of(grant));
        when(stepUpService.verifyPendingUaoGrant(scenario.request, config, profile)).thenAnswer(inv -> {
            Instant now = Instant.now();
            boolean insideLimits = (grant.getIdleExpiresAt() == null || now.isBefore(grant.getIdleExpiresAt()))
                    && (grant.getAbsoluteExpiresAt() == null || now.isBefore(grant.getAbsoluteExpiresAt()))
                    && (grant.getBrokerExpiresAt() == null || now.isBefore(grant.getBrokerExpiresAt()));
            return insideLimits ? Optional.of(grant) : Optional.empty();
        });
        return grant;
    }

    private static OneIdBrowserGrant grant(String rawHandle, String status) {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(77L);
        grant.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOYMENT));
        grant.setGrantHandleSha256(sha(rawHandle));
        grant.setSecurityNo(OneIdActionScenario.SECURITY_NO);
        grant.setExpectedProviderNo(OneIdActionScenario.PROVIDER_NO);
        grant.setStatus(status);
        // Inside its limits: a grant waiting at the picker is served only while it is.
        grant.setIdleExpiresAt(Instant.now().plusSeconds(600));
        grant.setAbsoluteExpiresAt(Instant.now().plusSeconds(3600));
        return grant;
    }

    private static String sha(String rawHandle) {
        return OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
    }

    private static Object kept(HttpSession session) {
        return session.getAttribute("oneIdPickerReturn");
    }

    // ---- the final redirect ----

    @Test
    @DisplayName("should end where the reconnect asked to end when the callback kept that for this grant")
    void shouldEndAtKeptDestination_whenKeptForThisGrant() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            OneIdBrowserGrant grant = pendingStepUpGrant(scenario);
            HttpSession session = scenario.request.getSession(false);
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, sha(STEP_UP_HANDLE), Instant.now());

            String result = action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(scenario.response.getHeader("Location")).isEqualTo("/carlos/dhdr/resume");
            verify(uaoService).bindSelectedUao(eq(grant), eq(profile), eq(config), eq(ORG_A),
                    eq(OneIdActionScenario.PROVIDER_NO), eq(false), anyString());
            verify(grantDao).transitionStatusConditionally(eq(77L),
                    eq(OneIdStepUpService.GRANT_STATUS_PENDING_UAO),
                    eq(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE), any());
            // Used once.
            assertThat(kept(session)).isNull();
        }
    }

    @Test
    @DisplayName("should end on the ONE ID account page, as before, when nothing was kept")
    void shouldEndAtAccountPage_whenNothingWasKept() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            pendingStepUpGrant(scenario);

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(scenario.response.getHeader("Location")).isEqualTo(ACCOUNT_PAGE);
        }
    }

    @Test
    @DisplayName("should end on the account page and discard the kept destination when it was kept for another grant")
    void shouldEndAtAccountPage_whenKeptForAnotherGrant() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            pendingStepUpGrant(scenario);
            HttpSession session = scenario.request.getSession(false);
            // Left by a reconnect that was abandoned at the picker; this is a later, unrelated grant.
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, sha("an-earlier-handle"), Instant.now());

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getHeader("Location")).isEqualTo(ACCOUNT_PAGE);
            assertThat(kept(session)).isNull();
        }
    }

    @Test
    @DisplayName("should end on the account page when the kept destination is older than its lifetime")
    void shouldEndAtAccountPage_whenKeptDestinationHasExpired() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            pendingStepUpGrant(scenario);
            HttpSession session = scenario.request.getSession(false);
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, sha(STEP_UP_HANDLE),
                    Instant.now().minusSeconds(16 * 60));

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getHeader("Location")).isEqualTo(ACCOUNT_PAGE);
            assertThat(kept(session)).isNull();
        }
    }

    // ---- every outcome of a submission discards what was kept ----

    @Test
    @DisplayName("should discard the kept destination when the choice is refused")
    void shouldDiscardKeptDestination_whenTheChoiceIsRefused() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            pendingStepUpGrant(scenario);
            HttpSession session = scenario.request.getSession(false);
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, sha(STEP_UP_HANDLE), Instant.now());
            when(uaoService.bindSelectedUao(any(), any(), any(), any(), any(), anyBoolean(), any()))
                    .thenThrow(new IllegalArgumentException("not authorised"));

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/oneId/status?reason=UAO_NOT_AUTHORIZED");
            assertThat(kept(session)).isNull();
            verify(grantDao, never()).transitionStatusConditionally(anyLong(), anyString(), anyString(), any());
        }
    }

    @Test
    @DisplayName("should discard the kept destination when another request completed the grant first")
    void shouldDiscardKeptDestination_whenTheGrantWasCompletedConcurrently() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            pendingStepUpGrant(scenario);
            HttpSession session = scenario.request.getSession(false);
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, sha(STEP_UP_HANDLE), Instant.now());
            when(grantDao.transitionStatusConditionally(anyLong(), anyString(), anyString(), any())).thenReturn(0);

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/oneId/status?reason=CONCURRENT_GRANT_TRANSITION");
            assertThat(kept(session)).isNull();
        }
    }

    @Test
    @DisplayName("should discard the kept destination when the user lacks the ONE ID privilege")
    void shouldDiscardKeptDestination_whenThePrivilegeIsMissing() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantEverythingBut(OneIdPrivileges.USE, "r");
            pendingStepUpGrant(scenario);
            HttpSession session = scenario.request.getSession(false);
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, sha(STEP_UP_HANDLE), Instant.now());

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_oneid.use)");
            assertThat(kept(session)).isNull();
            verify(uaoService, never()).bindSelectedUao(any(), any(), any(), any(), any(), anyBoolean(), any());
        }
    }

    @Test
    @DisplayName("should discard the kept destination when the session holds no grant for the picker")
    void shouldDiscardKeptDestination_whenThereIsNoGrant() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            HttpSession session = scenario.request.getSession(true);
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, sha(STEP_UP_HANDLE), Instant.now());

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/oneId/status?reason=NO_ACTIVE_ONEID_GRANT");
            assertThat(kept(session)).isNull();
        }
    }

    @Test
    @DisplayName("should discard the kept destination when a switch for a signed-in user goes back to ONE ID")
    void shouldDiscardKeptDestination_whenASwitchNeedsAFreshSignIn() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            OneIdBrowserGrant active = grant(STEP_UP_HANDLE, PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
            HttpSession session = scenario.request.getSession(true);
            when(stepUpService.verifyDualProofGrant(any(), any(), any(), anyBoolean()))
                    .thenReturn(Optional.of(new OneIdStepUpService.VerifiedStepUpGrant(active, false)));
            when(uaoService.requiresReauthForMidSessionUaoSwitch(profile, config)).thenReturn(true);
            when(flowService.launchAuthorization(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(
                    new OneIdAuthorizationFlowService.LaunchOutcome(true, "https://fake-oneid.example/authorize?x=1", null, null));
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, sha(STEP_UP_HANDLE), Instant.now());

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getStatus()).isEqualTo(200);
            assertThat(scenario.response.getContentAsString())
                    .contains("http-equiv=\"refresh\"")
                    .contains("https://fake-oneid.example/authorize?x=1");
            // The switch started here asks for the account page; nothing kept earlier follows it.
            verify(flowService).launchAuthorization(any(), any(), eq(OneIdAuthorizationFlowService.FLOW_UAO_SWITCH),
                    eq(OneIdActionScenario.SECURITY_NO), eq(OneIdActionScenario.PROVIDER_NO),
                    eq(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT), eq(ORG_A), anyString());
            assertThat(kept(session)).isNull();
        }
    }

    @Test
    @DisplayName("should leave the kept destination alone when the picker is only shown")
    void shouldLeaveKeptDestination_whenThePickerIsOnlyShown() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            pendingStepUpGrant(scenario);
            HttpSession session = scenario.request.getSession(false);
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, sha(STEP_UP_HANDLE), Instant.now());

            String result = action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            // Showing the picker, or reloading it, uses nothing up.
            assertThat(OneIdPickerReturn.resolve(session, sha(STEP_UP_HANDLE), Instant.now()))
                    .isEqualTo(OneIdReturnDestination.DHDR_RESUME);
        }
    }

    // ---- with the gateway on, the picker's choice is followed by a request for the gateway's token ----

    /** Makes the mocked bind do what the real one does to the grant. */
    private void bindRecordsTheChoice() {
        when(uaoService.bindSelectedUao(any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenAnswer(call -> {
                    OneIdBrowserGrant bound = call.getArgument(0);
                    String chosen = call.getArgument(3);
                    bound.setSelectedUaoUpi(chosen);
                    return new OneIdUaoService.UaoOption(chosen, "Fake Clinic A", "LOCAL", false);
                });
    }

    @Test
    @DisplayName("should ask ONE ID for the gateway's token, naming the organisation just chosen, when the gateway is on")
    void shouldAskForGatewayToken_whenThePickerSettledTheOrganisation() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            config.setGatewayEnabled(true);
            pendingStepUpGrant(scenario);
            bindRecordsTheChoice();
            HttpSession session = scenario.request.getSession(false);
            OneIdPickerReturn.keep(session, OneIdReturnDestination.DHDR_RESUME, sha(STEP_UP_HANDLE), Instant.now());
            when(flowService.launchGatewayTokenRequest(any(), any(), any(), any(), any(), any(), any())).thenReturn(
                    new OneIdAuthorizationFlowService.LaunchOutcome(
                            true, "https://fake-oneid.example/authorize?uao=x", null, null));

            String result = action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(scenario.response.getContentAsString())
                    .contains("http-equiv=\"refresh\"")
                    .contains("https://fake-oneid.example/authorize?uao=x");
            // The grant is settled first; the request names its organisation and ends where the
            // connect asked to end.
            verify(grantDao).transitionStatusConditionally(eq(77L),
                    eq(OneIdStepUpService.GRANT_STATUS_PENDING_UAO),
                    eq(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE), any());
            verify(flowService).launchGatewayTokenRequest(any(), any(), eq(OneIdActionScenario.SECURITY_NO),
                    eq(OneIdActionScenario.PROVIDER_NO), eq(OneIdReturnDestination.DHDR_RESUME), eq(ORG_A),
                    eq(OneIdActionScenario.REMOTE_ADDR));
            assertThat(kept(session)).isNull();
        }
    }

    @Test
    @DisplayName("should ask for the gateway's token with the account page as the end when nothing was kept")
    void shouldAskForGatewayTokenEndingAtAccountPage_whenNothingWasKept() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            config.setGatewayEnabled(true);
            pendingStepUpGrant(scenario);
            bindRecordsTheChoice();
            when(flowService.launchGatewayTokenRequest(any(), any(), any(), any(), any(), any(), any())).thenReturn(
                    new OneIdAuthorizationFlowService.LaunchOutcome(
                            true, "https://fake-oneid.example/authorize?uao=x", null, null));

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            verify(flowService).launchGatewayTokenRequest(any(), any(), eq(OneIdActionScenario.SECURITY_NO),
                    eq(OneIdActionScenario.PROVIDER_NO), eq(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT),
                    eq(ORG_A), anyString());
        }
    }

    @Test
    @DisplayName("should end on the status page when the request for the gateway's token cannot be started")
    void shouldEndAtStatusPage_whenTheGatewayTokenRequestIsRefused() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            config.setGatewayEnabled(true);
            OneIdBrowserGrant grant = pendingStepUpGrant(scenario);
            bindRecordsTheChoice();
            when(flowService.launchGatewayTokenRequest(any(), any(), any(), any(), any(), any(), any())).thenReturn(
                    new OneIdAuthorizationFlowService.LaunchOutcome(false, null, "RATE_LIMITED", "ONEID-FAKE0001"));

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/oneId/status?reason=RATE_LIMITED&ref=ONEID-FAKE0001");
            // The choice stands: a later connect names it.
            assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
            assertThat(grant.getSelectedUaoUpi()).isEqualTo(ORG_A);
        }
    }

    @Test
    @DisplayName("should not go back to ONE ID after the picker when the gateway is off")
    void shouldNotAskForGatewayToken_whenTheGatewayIsOff() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            pendingStepUpGrant(scenario);
            bindRecordsTheChoice();

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getHeader("Location")).isEqualTo(ACCOUNT_PAGE);
            verify(flowService, never()).launchGatewayTokenRequest(any(), any(), any(), any(), any(), any(), any());
        }
    }

    @Test
    @DisplayName("should not ask for the gateway's token when the picker completes a pending ONE ID sign-in")
    void shouldNotAskForGatewayToken_whenThePickerCompletesASignIn() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.withNoSignedInUser();
            config.setGatewayEnabled(true);
            OneIdBrowserGrant pendingDirect = grant(DIRECT_HANDLE, "PENDING_UAO");
            scenario.request.getSession(true)
                    .setAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE, DIRECT_HANDLE);
            when(directLoginService.findGrantAwaitingOrganisation(scenario.request, config))
                    .thenReturn(Optional.of(pendingDirect));
            bindRecordsTheChoice();
            when(directLoginService.completeAfterUaoSelection(any(), any(), any(), anyBoolean(), any(), any()))
                    .thenReturn(new OneIdDirectLoginService.DirectLoginOutcome(
                            OneIdDirectLoginService.OutcomeStatus.PENDING_FACILITY, null, null, null));

            String result = action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            // The sign-in finishes; the gateway's token is asked for by the first connect that needs it.
            assertThat(result).isEqualTo(PageSupport.NONE);
            verify(completionService).deliverPostCommitRedirect(
                    any(), eq("/carlos/select_facility?nextPage=provider"), any());
            verify(flowService, never()).launchGatewayTokenRequest(any(), any(), any(), any(), any(), any(), any());
            verify(flowService, never()).launchAuthorization(any(), any(), any(), any(), any(), any(), any(), any());
        }
    }

    /** CARLOS no longer has the page on which the role "Patient Intake" used to start; its address is a 404. */
    @ParameterizedTest
    @ValueSource(strings = {"doctor", "Patient Intake", "receptionist,Patient Intake"})
    @DisplayName("should open the schedule when the picker completes a ONE ID sign-in, whatever roles the user has")
    void shouldOpenTheSchedule_whenThePickerCompletesASignIn(String roles) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.withNoSignedInUser();
            HttpSession session = scenario.request.getSession(true);
            session.setAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE, DIRECT_HANDLE);
            session.setAttribute(UserRoleUtils.USER_ROLE_SESSION_KEY, roles);
            when(directLoginService.findGrantAwaitingOrganisation(scenario.request, config))
                    .thenReturn(Optional.of(grant(DIRECT_HANDLE, "PENDING_UAO")));
            bindRecordsTheChoice();
            when(directLoginService.completeAfterUaoSelection(any(), any(), any(), anyBoolean(), any(), any()))
                    .thenReturn(new OneIdDirectLoginService.DirectLoginOutcome(
                            OneIdDirectLoginService.OutcomeStatus.COMPLETED,
                            PrimarySessionCompletionOutcome.completed(session, new Provider(), null, "provider", "", null),
                            null, null));

            String result = action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(result).isEqualTo(PageSupport.NONE);
            verify(completionService).deliverPostCommitRedirect(
                    any(), startsWith("/carlos/provider/providercontrol?"), any());
        }
    }

    /** Sign-ins that must not reach the picker: everything but a current one with its local proof done. */
    enum NotWaitingForAnOrganisation {
        LOCAL_PROOF_MISSING(grant -> grant.setStatus("PENDING_LOCAL_PROOF")),
        REVOKED(grant -> grant.setStatus("REVOKED")),
        EXPIRED(grant -> grant.setStatus("EXPIRED")),
        PAST_THE_IDLE_LIMIT(grant -> grant.setIdleExpiresAt(Instant.now().minusSeconds(1))),
        TEN_MINUTES_OLD(grant -> grant.setCreatedAt(Instant.now().minusSeconds(601))),
        OF_ANOTHER_DEPLOYMENT(grant -> grant.setDeploymentId(OneIdExactBytes.toUtf8Bytes("fake-other"))),
        FROM_BEFORE_A_NEW_PROFILE(grant -> grant.setProfileGeneration(grant.getProfileGeneration() + 1));

        private final Consumer<OneIdBrowserGrant> change;

        NotWaitingForAnOrganisation(Consumer<OneIdBrowserGrant> change) {
            this.change = change;
        }
    }

    @ParameterizedTest
    @EnumSource(NotWaitingForAnOrganisation.class)
    @DisplayName("should neither show nor take an organisation unless the pending sign-in waits for one")
    void shouldServeNoOrganisation_whenThePendingSignInDoesNotWaitForOne(NotWaitingForAnOrganisation state)
            throws Exception {
        for (String method : List.of("GET", "POST")) {
            try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
                scenario.withNoSignedInUser();
                state.change.accept(pendingDirectGrant(scenario));

                String result = action(scenario, realDirectLoginService()).execute(scenario.request, scenario.response, selectedUaoUpi);

                assertThat(result).as(method).isEqualTo(PageSupport.NONE);
                assertThat(scenario.response.getHeader("Location"))
                        .isEqualTo("/carlos/oneId/status?reason=NO_ACTIVE_ONEID_GRANT");
                assertThat(scenario.request.getAttribute("oneIdUaoOptions")).isNull();
            }
        }
        verify(uaoService, never()).bindSelectedUao(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("should show the organisations when the pending sign-in waits for one")
    void shouldShowTheOrganisations_whenThePendingSignInWaitsForOne() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.withNoSignedInUser();
            pendingDirectGrant(scenario);

            assertThat(action(scenario, realDirectLoginService()).execute(scenario.request, scenario.response, selectedUaoUpi)).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdUaoOptions")).asInstanceOf(LIST).hasSize(1);
        }
    }

    /** A ONE ID sign-in whose local proof is done, found through the handle in the session. */
    private OneIdBrowserGrant pendingDirectGrant(OneIdActionScenario scenario) {
        config.setDirectLoginEnabled(true);
        OneIdBrowserGrant grant = grant(DIRECT_HANDLE, "PENDING_UAO");
        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        grant.setProfileGeneration(config.getProfileGeneration());
        grant.setModeGeneration(config.getDirectModeGeneration());
        grant.setAccountGeneration(1L);
        grant.setCreatedAt(Instant.now().minusSeconds(60));
        grant.setBrokerExpiresAt(Instant.now().plusSeconds(3600));
        scenario.request.getSession(true)
                .setAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE, DIRECT_HANDLE);
        when(grantDao.findByGrantHandleSha256(grant.getGrantHandleSha256())).thenReturn(Optional.of(grant));
        return grant;
    }

    /** The service that decides which pending sign-in may go on, over the mocked grants of this test. */
    private OneIdDirectLoginService realDirectLoginService() {
        OneIdAccountLinkDao linkDao = mock(OneIdAccountLinkDao.class);
        io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink link =
                new io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink();
        link.setExpectedProviderNo(OneIdActionScenario.PROVIDER_NO);
        link.setLinkGeneration(0L);
        when(linkDao.findByDeploymentAndSecurityNo(config.getDeploymentId(), OneIdActionScenario.SECURITY_NO))
                .thenReturn(Optional.of(link));
        return new OneIdDirectLoginService(
                linkDao, mock(OneIdSecurityEpochDao.class), grantDao,
                mock(OneIdTokenCleanupQueueDao.class), mock(OneIdTokenCleanupService.class), uaoService,
                new OneIdRateLimiter(), mock(OneIdSecurityAuditService.class), mock(SecurityDao.class),
                mock(ProviderDao.class), mock(SecUserRoleDao.class), mock(SecurityManager.class),
                mock(SecurityInfoManager.class), mock(MfaManager.class), completionService,
                mock(AccountAccessRevocationService.class), Clock.systemUTC());
    }

    @Test
    @DisplayName("should refuse a switch for a signed-in user that names no organisation")
    void shouldRefuseTheSwitch_whenNoOrganisationWasChosen() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            config.setGatewayEnabled(true);
            OneIdBrowserGrant active = grant(STEP_UP_HANDLE, PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
            scenario.request.getSession(true);
            when(stepUpService.verifyDualProofGrant(any(), any(), any(), anyBoolean()))
                    .thenReturn(Optional.of(new OneIdStepUpService.VerifiedStepUpGrant(active, false)));
            when(uaoService.requiresReauthForMidSessionUaoSwitch(profile, config)).thenReturn(true);
            OneIdUaoSelectController action = action(scenario);
            selectedUaoUpi = "  ";

            action.execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/oneId/status?reason=UAO_NOT_AUTHORIZED");
            // A launch without an organisation would be treated as a connect, not a switch.
            verify(flowService, never()).launchAuthorization(any(), any(), any(), any(), any(), any(), any(), any());
        }
    }

    // ---- the grant the picker serves ----

    @Test
    @DisplayName("should serve the Direct ONE ID grant when the session's step-up grant has ended")
    void shouldServeDirectGrant_whenStepUpGrantHasEnded() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            // The session keeps the handle of a step-up grant that was revoked without a
            // disconnect; the account page then shows the Direct grant and the way here.
            OneIdBrowserGrant ended = grant(STEP_UP_HANDLE, "REVOKED");
            scenario.request.getSession(true)
                    .setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);
            when(grantDao.findByGrantHandleSha256(ended.getGrantHandleSha256())).thenReturn(Optional.of(ended));
            OneIdBrowserGrant direct = grant(DIRECT_HANDLE, PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
            direct.setId(78L);
            direct.setSelectedUaoUpi(ORG_A);
            when(stepUpService.verifyPrimaryGrant(any(), any(), any(), anyBoolean()))
                    .thenReturn(Optional.of(new OneIdStepUpService.VerifiedStepUpGrant(direct, false)));

            String result = action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(uaoService).eligibleOptions(profile, direct);
            assertThat(scenario.request.getAttribute("oneIdCurrentUaoUpi")).isEqualTo(ORG_A);
        }
    }

    @Test
    @DisplayName("should serve the Direct ONE ID grant when the step-up grant waiting at the picker is past a limit")
    void shouldServeDirectGrant_whenWaitingStepUpGrantIsPastItsLimit() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            OneIdBrowserGrant abandoned = pendingStepUpGrant(scenario);
            abandoned.setIdleExpiresAt(Instant.now().minusSeconds(1));
            OneIdBrowserGrant direct = grant(DIRECT_HANDLE, PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
            direct.setId(78L);
            when(stepUpService.verifyPrimaryGrant(any(), any(), any(), anyBoolean()))
                    .thenReturn(Optional.of(new OneIdStepUpService.VerifiedStepUpGrant(direct, false)));

            String result = action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(uaoService).eligibleOptions(profile, direct);
            verify(uaoService, never()).eligibleOptions(profile, abandoned);
        }
    }

    @Test
    @DisplayName("should serve no grant when the step-up grant has ended and the session was not opened with ONE ID")
    void shouldServeNoGrant_whenStepUpGrantHasEndedInPasswordSession() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            OneIdBrowserGrant ended = grant(STEP_UP_HANDLE, "REVOKED");
            scenario.request.getSession(true)
                    .setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);
            when(grantDao.findByGrantHandleSha256(ended.getGrantHandleSha256())).thenReturn(Optional.of(ended));
            when(stepUpService.verifyPrimaryGrant(any(), any(), any(), anyBoolean())).thenReturn(Optional.empty());

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/oneId/status?reason=NO_ACTIVE_ONEID_GRANT");
        }
    }

    @Test
    @DisplayName("should serve the step-up grant waiting at the picker and not look at the Direct grant")
    void shouldServeWaitingStepUpGrant_whenItIsInsideItsLimits() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            OneIdBrowserGrant waiting = pendingStepUpGrant(scenario);

            String result = action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(uaoService).eligibleOptions(profile, waiting);
            verify(stepUpService, never()).verifyPrimaryGrant(any(), any(), any(), anyBoolean());
        }
    }

    // ---- the announcement to the user's other windows ----

    @Test
    @DisplayName("should tell the page to announce the change when the picker is shown to a signed-in user")
    void shouldAnnounceTheSwitch_whenTheUserIsSignedIn() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            pendingStepUpGrant(scenario);

            action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(scenario.request.getAttribute("oneIdAnnounceSwitch")).isEqualTo(Boolean.TRUE);
        }
    }

    @Test
    @DisplayName("should not announce anything while a ONE ID sign-in is still pending, when no other window can exist")
    void shouldNotAnnounceTheSwitch_whenTheSignInIsPending() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.withNoSignedInUser();
            OneIdBrowserGrant pendingDirect = grant(DIRECT_HANDLE, "PENDING_UAO");
            scenario.request.getSession(true)
                    .setAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE, DIRECT_HANDLE);
            when(directLoginService.findGrantAwaitingOrganisation(scenario.request, config))
                    .thenReturn(Optional.of(pendingDirect));

            String result = action(scenario).execute(scenario.request, scenario.response, selectedUaoUpi);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdAnnounceSwitch")).isEqualTo(Boolean.FALSE);
            // The privilege is not asked of a user who is not signed in yet.
            verify(scenario.securityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), any());
        }
    }
}
