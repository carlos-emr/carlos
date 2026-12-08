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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdPickerReturn;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Where the organisation picker ({@code OneIdUaoSelect2Action}) sends the user when it finishes,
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
class OneIdUaoSelect2ActionUnitTest {

    private static final String DEPLOYMENT = "fake-deployment";
    private static final String STEP_UP_HANDLE = "fake-step-up-handle";
    private static final String DIRECT_HANDLE = "fake-pending-direct-handle";
    private static final String ORG_A = "2.16.840.1.113883.3.239.9:100000000001";
    private static final String ACCOUNT_PAGE = "/carlos/provider/oneIdAccount";

    private final OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
    private final OneIdUaoAuthorityDao uaoAuthorityDao = mock(OneIdUaoAuthorityDao.class);
    private final OneIdUaoService uaoService = mock(OneIdUaoService.class);
    private final OneIdDirectLoginService directLoginService = mock(OneIdDirectLoginService.class);
    private final OneIdStepUpService stepUpService = mock(OneIdStepUpService.class);
    private final OneIdAuthorizationFlowService flowService = mock(OneIdAuthorizationFlowService.class);
    private final PrimarySessionCompletionService completionService = mock(PrimarySessionCompletionService.class);

    private OneIdProfileConfig config;
    private OneIdRegistrationProfile profile;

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
        OneIdUaoAuthority authority = new OneIdUaoAuthority();
        authority.setProviderNo(OneIdActionScenario.PROVIDER_NO);
        authority.setUaoUpiFromString(ORG_A);
        authority.setFriendlyName("Fake Clinic A");
        authority.setActive(true);
        when(uaoAuthorityDao.findActiveByProviderNo(OneIdActionScenario.PROVIDER_NO)).thenReturn(List.of(authority));
    }

    private OneIdUaoSelect2Action action(OneIdActionScenario scenario) {
        OneIdUaoSelect2Action action = new OneIdUaoSelect2Action(
                scenario.securityInfoManager, OneIdActionScenario.ontario(), profileLoader, grantDao,
                uaoAuthorityDao, uaoService, directLoginService, stepUpService, flowService, completionService);
        action.setSelectedUaoUpi(ORG_A);
        return action;
    }

    /** A step-up grant waiting at the picker, found through the session's step-up handle. */
    private OneIdBrowserGrant pendingStepUpGrant(OneIdActionScenario scenario) {
        OneIdBrowserGrant grant = grant(STEP_UP_HANDLE, OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
        scenario.request.getSession(true).setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);
        when(grantDao.findByGrantHandleSha256(grant.getGrantHandleSha256())).thenReturn(Optional.of(grant));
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

            String result = action(scenario).execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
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

            action(scenario).execute();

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

            action(scenario).execute();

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

            action(scenario).execute();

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

            action(scenario).execute();

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/oneId/status?code=UAO_NOT_AUTHORIZED");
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

            action(scenario).execute();

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/oneId/status?code=CONCURRENT_GRANT_TRANSITION");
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

            assertThatThrownBy(() -> action(scenario).execute())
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

            action(scenario).execute();

            assertThat(scenario.response.getHeader("Location"))
                    .isEqualTo("/carlos/oneId/status?code=NO_ACTIVE_ONEID_GRANT");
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

            action(scenario).execute();

            assertThat(scenario.response.getHeader("Location")).isEqualTo("https://fake-oneid.example/authorize?x=1");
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

            String result = action(scenario).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            // Showing the picker, or reloading it, uses nothing up.
            assertThat(OneIdPickerReturn.resolve(session, sha(STEP_UP_HANDLE), Instant.now()))
                    .isEqualTo(OneIdReturnDestination.DHDR_RESUME);
        }
    }

    // ---- the announcement to the user's other windows ----

    @Test
    @DisplayName("should tell the page to announce the change when the picker is shown to a signed-in user")
    void shouldAnnounceTheSwitch_whenTheUserIsSignedIn() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            pendingStepUpGrant(scenario);

            action(scenario).execute();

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
            when(grantDao.findByGrantHandleSha256(pendingDirect.getGrantHandleSha256()))
                    .thenReturn(Optional.of(pendingDirect));

            String result = action(scenario).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdAnnounceSwitch")).isEqualTo(Boolean.FALSE);
            // The privilege is not asked of a user who is not signed in yet.
            verify(scenario.securityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), any());
        }
    }
}
