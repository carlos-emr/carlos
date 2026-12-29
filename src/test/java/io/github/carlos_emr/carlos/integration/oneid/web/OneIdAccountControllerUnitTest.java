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

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoService;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * What the ONE ID account page shows as the session's connection and which controls it offers
 * ({@link OneIdAccountController}).
 *
 * <p>The page names the grant's flow and organisation. It must name a grant the session can
 * still use: the step-up grant while it is active and inside its limits, the Direct ONE ID grant
 * otherwise. A session keeps the handle of a step-up grant that ended without a disconnect; the
 * page must not show that grant as the session's and must leave the user a way to connect
 * again. Switching organisation is offered only when there is more than one to switch among
 * (OntarioMD SSO03.05).</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID account page grant")
class OneIdAccountControllerUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String DEPLOYMENT = "carlos-on-clinic-1";
    private static final String DIRECT_HANDLE = "direct-grant-handle";
    private static final String STEP_UP_HANDLE = "step-up-grant-handle";
    private static final String ORG_A = "2.16.840.1.113883.3.239.9:100000000001";
    private static final String ORG_B = "2.16.840.1.113883.3.239.9:100000000002";

    private OneIdProfileRuntimeLoader profileLoader;
    private OneIdAccountLinkDao accountLinkDao;
    private OneIdBrowserGrantDao browserGrantDao;
    private OneIdUaoService uaoService;
    private OneIdProfileConfig config;
    private OneIdBrowserGrant directGrant;
    private OneIdBrowserGrant stepUpGrant;

    @BeforeEach
    void setUp() {
        profileLoader = mock(OneIdProfileRuntimeLoader.class);
        OneIdDeploymentTrustRoots trustRoots = mock(OneIdDeploymentTrustRoots.class);
        when(trustRoots.getDeploymentId()).thenReturn(DEPLOYMENT);
        when(profileLoader.getTrustRoots()).thenReturn(trustRoots);
        config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOYMENT);
        config.setStepUpEnabled(true);
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(
                config, OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST))));

        accountLinkDao = mock(OneIdAccountLinkDao.class);
        when(accountLinkDao.findByDeploymentAndSecurityNo(any(), any()))
                .thenReturn(Optional.of(new OneIdAccountLink()));

        uaoService = mock(OneIdUaoService.class);
        when(uaoService.eligibleOptions(any(), any())).thenReturn(List.of(option(ORG_A)));

        browserGrantDao = mock(OneIdBrowserGrantDao.class);
        directGrant = liveGrant(55L, ORG_A);
        stepUpGrant = liveGrant(77L, ORG_B);
        when(browserGrantDao.findByGrantHandleSha256(sha(DIRECT_HANDLE))).thenReturn(Optional.of(directGrant));
        when(browserGrantDao.findByGrantHandleSha256(sha(STEP_UP_HANDLE))).thenReturn(Optional.of(stepUpGrant));
    }

    @Test
    @DisplayName("should show the step-up grant when the session holds a direct and a step-up grant")
    void shouldShowStepUpGrant_whenSessionHoldsBothGrants() throws Exception {
        try (OneIdActionScenario scenario = signedIn(DIRECT_HANDLE, STEP_UP_HANDLE)) {
            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(stepUpGrant);
            assertThat(scenario.request.getAttribute("oneIdAwaitingOrganization")).isEqualTo(Boolean.FALSE);
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.FALSE);
            // The session is still a Direct ONE ID session for the page's other decisions.
            assertThat(scenario.request.getAttribute("oneIdIsDirectPrimary")).isEqualTo(Boolean.TRUE);
        }
    }

    @Test
    @DisplayName("should show the direct grant when the session holds no step-up grant")
    void shouldShowDirectGrant_whenSessionHoldsNoStepUpGrant() throws Exception {
        try (OneIdActionScenario scenario = signedIn(DIRECT_HANDLE, null)) {
            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(directGrant);
            // With the gateway off a session opened with ONE ID has no use for a second grant.
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.FALSE);
        }
    }

    @Test
    @DisplayName("should offer Connect beside the direct grant when the gateway is on, because a connect is what asks for the gateway's token")
    void shouldOfferConnect_whenDirectSessionHasNoStepUpGrantAndGatewayIsOn() throws Exception {
        config.setGatewayEnabled(true);
        try (OneIdActionScenario scenario = signedIn(DIRECT_HANDLE, null)) {
            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(directGrant);
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.TRUE);
        }
    }

    @Test
    @DisplayName("should show no grant and offer Connect when the session holds neither handle")
    void shouldShowNoGrant_whenSessionHoldsNoHandle() throws Exception {
        try (OneIdActionScenario scenario = signedIn(null, null)) {
            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isNull();
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.TRUE);
            assertThat(scenario.request.getAttribute("oneIdCanSwitchOrganization")).isEqualTo(Boolean.FALSE);
            verifyNoInteractions(browserGrantDao);
            verifyNoInteractions(uaoService);
        }
    }

    @Test
    @DisplayName("should fall back to the direct grant, and offer Connect only with the gateway on, when the step-up grant has ended")
    void shouldShowDirectGrant_whenStepUpGrantOfDirectSessionHasEnded() throws Exception {
        stepUpGrant.setStatus("REVOKED");
        try (OneIdActionScenario scenario = signedIn(DIRECT_HANDLE, STEP_UP_HANDLE)) {
            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(directGrant);
            assertThat(scenario.request.getAttribute("oneIdAwaitingOrganization")).isEqualTo(Boolean.FALSE);
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.FALSE);
        }
        config.setGatewayEnabled(true);
        try (OneIdActionScenario scenario = signedIn(DIRECT_HANDLE, STEP_UP_HANDLE)) {
            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(directGrant);
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.TRUE);
        }
    }

    @Test
    @DisplayName("should show no grant and offer Connect when a password session's step-up grant is past a limit, whatever its status says")
    void shouldOfferConnect_whenStepUpGrantOfPasswordSessionIsPastLimit() throws Exception {
        for (String limit : List.of("idle", "absolute", "broker", "revoked")) {
            OneIdBrowserGrant ended = liveGrant(77L, ORG_B);
            switch (limit) {
                case "idle" -> ended.setIdleExpiresAt(NOW);
                case "absolute" -> ended.setAbsoluteExpiresAt(NOW.minusSeconds(1));
                case "broker" -> ended.setBrokerExpiresAt(NOW.minusSeconds(1));
                default -> ended.setStatus("REVOKED");
            }
            when(browserGrantDao.findByGrantHandleSha256(sha(STEP_UP_HANDLE))).thenReturn(Optional.of(ended));
            try (OneIdActionScenario scenario = signedIn(null, STEP_UP_HANDLE)) {
                action(scenario).execute(scenario.request, scenario.response);

                assertThat(scenario.request.getAttribute("oneIdActiveGrant")).as(limit).isNull();
                assertThat(scenario.request.getAttribute("oneIdCanConnect")).as(limit).isEqualTo(Boolean.TRUE);
                assertThat(scenario.request.getAttribute("oneIdCanSwitchOrganization")).as(limit)
                        .isEqualTo(Boolean.FALSE);
            }
        }
    }

    @Test
    @DisplayName("should show a step-up grant that waits at the picker as waiting, with no Connect")
    void shouldShowWaiting_whenStepUpGrantAwaitsOrganisationChoice() throws Exception {
        stepUpGrant.setStatus(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
        try (OneIdActionScenario scenario = signedIn(null, STEP_UP_HANDLE)) {
            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isNull();
            assertThat(scenario.request.getAttribute("oneIdAwaitingOrganization")).isEqualTo(Boolean.TRUE);
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.FALSE);
            assertThat(scenario.request.getAttribute("oneIdCanSwitchOrganization")).isEqualTo(Boolean.FALSE);
        }
    }

    @Test
    @DisplayName("should not offer Connect when step-up is off or the account is not linked")
    void shouldNotOfferConnect_whenStepUpIsOffOrAccountIsNotLinked() throws Exception {
        config.setStepUpEnabled(false);
        try (OneIdActionScenario scenario = signedIn(null, null)) {
            action(scenario).execute(scenario.request, scenario.response);
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.FALSE);
        }
        config.setStepUpEnabled(true);
        when(accountLinkDao.findByDeploymentAndSecurityNo(any(), any())).thenReturn(Optional.empty());
        try (OneIdActionScenario scenario = signedIn(null, null)) {
            action(scenario).execute(scenario.request, scenario.response);
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.FALSE);
        }
    }

    @Test
    @DisplayName("should offer a switch only when the grant's user has more than one organisation to switch among")
    void shouldOfferSwitch_onlyWhenUserHasSeveralOrganisations() throws Exception {
        try (OneIdActionScenario scenario = signedIn(null, STEP_UP_HANDLE)) {
            action(scenario).execute(scenario.request, scenario.response);
            assertThat(scenario.request.getAttribute("oneIdCanSwitchOrganization")).isEqualTo(Boolean.FALSE);
        }
        when(uaoService.eligibleOptions(any(), any())).thenReturn(List.of(option(ORG_A), option(ORG_B)));
        try (OneIdActionScenario scenario = signedIn(null, STEP_UP_HANDLE)) {
            action(scenario).execute(scenario.request, scenario.response);
            assertThat(scenario.request.getAttribute("oneIdCanSwitchOrganization")).isEqualTo(Boolean.TRUE);
            // The organisations are those of the grant the page shows, in both renderings above.
            verify(uaoService, org.mockito.Mockito.times(2))
                    .eligibleOptions(any(), org.mockito.ArgumentMatchers.same(stepUpGrant));
            verify(uaoService, never()).eligibleOptions(any(), org.mockito.ArgumentMatchers.same(directGrant));
        }
        // Stored organisations that cannot be read: no switch, and the page still renders.
        when(uaoService.eligibleOptions(any(), any())).thenThrow(new IllegalStateException("unreadable"));
        try (OneIdActionScenario scenario = signedIn(null, STEP_UP_HANDLE)) {
            assertThat(action(scenario).execute(scenario.request, scenario.response)).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdCanSwitchOrganization")).isEqualTo(Boolean.FALSE);
        }
    }

    @Test
    @DisplayName("should offer the switch for the direct grant shown after the session's step-up grant has ended")
    void shouldOfferSwitch_whenDirectGrantIsShownAfterStepUpGrantEnded() throws Exception {
        stepUpGrant.setStatus("REVOKED");
        when(uaoService.eligibleOptions(any(), any())).thenReturn(List.of(option(ORG_A), option(ORG_B)));
        try (OneIdActionScenario scenario = signedIn(DIRECT_HANDLE, STEP_UP_HANDLE)) {
            action(scenario).execute(scenario.request, scenario.response);

            // The picker serves this same grant in this state (OneIdUaoSelectController).
            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(directGrant);
            assertThat(scenario.request.getAttribute("oneIdCanSwitchOrganization")).isEqualTo(Boolean.TRUE);
            verify(uaoService).eligibleOptions(any(), org.mockito.ArgumentMatchers.same(directGrant));
        }
    }

    @Test
    @DisplayName("should not offer the switch while a connection waits at the picker, whose notice already leads there")
    void shouldNotOfferSwitch_whileConnectionAwaitsOrganisationChoice() throws Exception {
        stepUpGrant.setStatus(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
        when(uaoService.eligibleOptions(any(), any())).thenReturn(List.of(option(ORG_A), option(ORG_B)));
        try (OneIdActionScenario scenario = signedIn(DIRECT_HANDLE, STEP_UP_HANDLE)) {
            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(directGrant);
            assertThat(scenario.request.getAttribute("oneIdAwaitingOrganization")).isEqualTo(Boolean.TRUE);
            assertThat(scenario.request.getAttribute("oneIdCanSwitchOrganization")).isEqualTo(Boolean.FALSE);
        }
    }

    @Test
    @DisplayName("should offer Connect with the gateway on while the step-up grant holds no gateway token that is still good")
    void shouldOfferConnect_whenGatewayOnAndStepUpGrantHoldsNoLiveToken() throws Exception {
        config.setGatewayEnabled(true);
        // No token: the gateway answered 401, a connect's second trip was abandoned, or the
        // gateway was switched off and on. The gateway refuses this session until it connects.
        try (OneIdActionScenario scenario = signedIn(DIRECT_HANDLE, STEP_UP_HANDLE)) {
            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(stepUpGrant);
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.TRUE);
        }
        // A token that has expired is no better.
        stepUpGrant.setEncryptedAccessToken("{ONEID1}sealed-token");
        stepUpGrant.setAccessTokenExpiresAt(NOW);
        try (OneIdActionScenario scenario = signedIn(null, STEP_UP_HANDLE)) {
            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.TRUE);
        }
        // A token that is still good: the session has what a connect would give it.
        stepUpGrant.setAccessTokenExpiresAt(NOW.plusSeconds(300));
        try (OneIdActionScenario scenario = signedIn(null, STEP_UP_HANDLE)) {
            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(stepUpGrant);
            assertThat(scenario.request.getAttribute("oneIdCanConnect")).isEqualTo(Boolean.FALSE);
        }
    }

    @Test
    @DisplayName("should refuse naming the ONE ID use object and read no grant when the read right is missing")
    void shouldRefuseNamingTheObject_whenTheReadRightIsMissing() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantEverythingBut(OneIdPrivileges.USE, "r");
            scenario.request.getSession(true)
                    .setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (" + OneIdPrivileges.USE + ")");
            verifyNoInteractions(browserGrantDao);
        }
    }

    /** A GET by a user with the ONE ID right whose session holds the given handles. */
    private static OneIdActionScenario signedIn(String directHandle, String stepUpHandle) {
        OneIdActionScenario scenario = new OneIdActionScenario("GET");
        scenario.grantOnly(OneIdPrivileges.USE, "r");
        scenario.request.getSession(true);
        if (directHandle != null) {
            scenario.request.getSession(false)
                    .setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, directHandle);
        }
        if (stepUpHandle != null) {
            scenario.request.getSession(false)
                    .setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, stepUpHandle);
        }
        return scenario;
    }

    private OneIdAccountController action(OneIdActionScenario scenario) {
        return new OneIdAccountController(
                OneIdActionScenario.ontario(), scenario.securityInfoManager, providerOf(profileLoader),
                providerOf(accountLinkDao), providerOf(browserGrantDao), providerOf(uaoService), CLOCK);
    }

    /** An active grant inside every limit. */
    private static OneIdBrowserGrant liveGrant(long id, String organisation) {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(id);
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        grant.setSelectedUaoUpi(organisation);
        grant.setIdleExpiresAt(NOW.plusSeconds(900));
        grant.setAbsoluteExpiresAt(NOW.plusSeconds(28800));
        grant.setBrokerExpiresAt(NOW.plusSeconds(3600));
        return grant;
    }

    private static OneIdUaoService.UaoOption option(String organisation) {
        return new OneIdUaoService.UaoOption(organisation, "Fake Clinic", "LOCAL", false);
    }

    private static String sha(String rawHandle) {
        return OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
    }
}
