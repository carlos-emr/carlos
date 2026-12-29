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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdAssuranceCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Which of a session's ONE ID grants a gateway call uses
 * ({@link OneIdGrantEnforcementService#resolveGatewayGrant}).
 *
 * <p>A session can hold a Direct ONE ID grant and a later step-up grant for different
 * organisations. These tests pin the rule that the step-up grant is used whenever the session
 * holds one and that a failed step-up grant never falls back to the direct grant, which would
 * send a call under the organisation the user has left.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID gateway grant choice")
class OneIdGatewayGrantChoiceUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String DEPLOY_ID = "carlos-on-clinic-1";
    private static final String DIRECT_HANDLE = "direct-grant-handle";
    private static final String STEP_UP_HANDLE = "step-up-grant-handle";
    private static final String DIRECT_UAO = "2.16.840.1.113883.3.239.9:100000000001";
    private static final String STEP_UP_UAO = "2.16.840.1.113883.3.239.9:100000000002";

    private OneIdProfileConfig config;
    private OneIdBrowserGrantDao grantDao;
    private OneIdUaoAuthorityDao uaoAuthorityDao;
    private CdsImportMaintenanceService cdsMaintenanceService;
    private OneIdFederatedDenyLatch denyLatch;
    private OneIdGrantEnforcementService enforcementService;
    private String assuranceCookieValue;

    @BeforeEach
    void setUp() {
        config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOY_ID);
        config.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        config.setProfileGeneration(1L);
        config.setDirectLoginEnabled(true);
        config.setDirectModeGeneration(1L);
        config.setStepUpEnabled(true);
        config.setStepUpModeGeneration(1L);
        config.setGatewayEnabled(true);
        config.setGatewayModeGeneration(1L);

        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));

        grantDao = mock(OneIdBrowserGrantDao.class);
        OneIdAccountLinkDao linkDao = mock(OneIdAccountLinkDao.class);
        OneIdSecurityEpochDao epochDao = mock(OneIdSecurityEpochDao.class);
        uaoAuthorityDao = mock(OneIdUaoAuthorityDao.class);
        SecurityDao securityDao = mock(SecurityDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        cdsMaintenanceService = mock(CdsImportMaintenanceService.class);
        denyLatch = new OneIdFederatedDenyLatch();

        OneIdAccountLink link = new OneIdAccountLink();
        link.setLinkGeneration(1L);
        when(linkDao.findByDeploymentAndSecurityNo(config.getDeploymentId(), 202)).thenReturn(Optional.of(link));
        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setAccountGeneration(2L);
        when(epochDao.findBySecurityNo(202)).thenReturn(Optional.of(epoch));
        Security security = new Security();
        security.setSecurityNo(202);
        security.setProviderNo("999998");
        security.setBExpireset(0);
        when(securityDao.find(202)).thenReturn(security);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setStatus("1");
        when(providerDao.getProvider("999998")).thenReturn(provider);
        when(securityInfoManager.hasPrivilegeReadOnly(any(), eq(OneIdPrivileges.USE), eq("r"), eq(null)))
                .thenReturn(true);
        OneIdUaoAuthority activeAuthority = new OneIdUaoAuthority();
        activeAuthority.setActive(true);
        when(uaoAuthorityDao.findByProviderNoAndUaoUpi(eq("999998"), any()))
                .thenReturn(Optional.of(activeAuthority));

        assuranceCookieValue = OneIdAssuranceCookie.mintValue();

        enforcementService = new OneIdGrantEnforcementService(
                profileLoader, grantDao, linkDao, epochDao, denyLatch,
                securityDao, providerDao, securityInfoManager, cdsMaintenanceService,
                uaoAuthorityDao, CLOCK);
    }

    @Test
    @DisplayName("should use the Direct ONE ID grant when the session holds no step-up handle")
    void shouldUseDirectGrant_whenSessionHoldsNoStepUpHandle() {
        OneIdBrowserGrant direct = storeGrant(directGrant());

        OneIdGrantEnforcementService.GatewayGrantDecision decision =
                enforcementService.resolveGatewayGrant(request(true, false, false));

        assertThat(decision.isVerified()).isTrue();
        assertThat(decision.refusalReason()).isNull();
        assertThat(decision.verified().grant()).isSameAs(direct);
        assertThat(decision.verified().config()).isSameAs(config);
    }

    @Test
    @DisplayName("should use the step-up grant when the session holds a direct and a step-up grant for different organisations")
    void shouldUseStepUpGrant_whenSessionHoldsBothGrants() {
        storeGrant(directGrant());
        OneIdBrowserGrant stepUp = storeGrant(stepUpGrant());

        OneIdGrantEnforcementService.GatewayGrantDecision decision =
                enforcementService.resolveGatewayGrant(request(true, true, true));

        assertThat(decision.isVerified()).isTrue();
        assertThat(decision.verified().grant()).isSameAs(stepUp);
        assertThat(decision.verified().grant().getSelectedUaoUpi()).isEqualTo(STEP_UP_UAO);
        assertThat(enforcementService.verifyActiveGrantForGateway(request(true, true, true)))
                .map(v -> v.grant().getId())
                .contains(77L);
    }

    @Test
    @DisplayName("should refuse and never fall back to the live direct grant when the step-up grant's token has expired")
    void shouldRefuseWithoutFallingBack_whenStepUpTokenHasExpired() {
        storeGrant(directGrant());
        OneIdBrowserGrant stepUp = stepUpGrant();
        stepUp.setAccessTokenExpiresAt(NOW.minusSeconds(1));
        storeGrant(stepUp);

        assertRefusedAsNoGrant(request(true, true, true));
    }

    @Test
    @DisplayName("should refuse and never fall back to the live direct grant when the step-up grant was revoked")
    void shouldRefuseWithoutFallingBack_whenStepUpGrantWasRevoked() {
        storeGrant(directGrant());
        OneIdBrowserGrant stepUp = stepUpGrant();
        stepUp.setStatus("REVOKED");
        stepUp.setEncryptedAccessToken(null);
        storeGrant(stepUp);

        assertRefusedAsNoGrant(request(true, true, true));
    }

    @Test
    @DisplayName("should refuse and never fall back to the live direct grant when the assurance cookie is missing")
    void shouldRefuseWithoutFallingBack_whenAssuranceCookieIsMissing() {
        storeGrant(directGrant());
        storeGrant(stepUpGrant());

        assertRefusedAsNoGrant(request(true, true, false));
    }

    @Test
    @DisplayName("should refuse and never fall back to the live direct grant when step-up mode has been switched off")
    void shouldRefuseWithoutFallingBack_whenStepUpModeIsDisabled() {
        storeGrant(directGrant());
        storeGrant(stepUpGrant());
        config.setStepUpEnabled(false);

        assertRefusedAsNoGrant(request(true, true, true));
    }

    @Test
    @DisplayName("should refuse and never fall back to the live direct grant when the step-up handle names no stored grant")
    void shouldRefuseWithoutFallingBack_whenStepUpHandleIsUnknown() {
        storeGrant(directGrant());

        assertRefusedAsNoGrant(request(true, true, true));
    }

    @Test
    @DisplayName("should refuse with the picker's own reason, with a live direct grant present, while the step-up grant awaits an authority")
    void shouldRefuseWithPickerReason_whenStepUpGrantAwaitsAuthoritySelection() {
        storeGrant(directGrant());
        OneIdBrowserGrant pending = stepUpGrant();
        pending.setStatus(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
        pending.setSelectedUaoUpi(null);
        // The sign-in that leads to the picker asked for identity only, so the grant holds no
        // gateway token yet: that is asked for once the organisation is chosen.
        pending.setTokenUaoUpi(null);
        pending.setEncryptedAccessToken(null);
        pending.setAccessTokenExpiresAt(null);
        storeGrant(pending);

        MockHttpServletRequest request = request(true, true, true);
        OneIdGrantEnforcementService.GatewayGrantDecision decision = enforcementService.resolveGatewayGrant(request);

        assertThat(decision.isVerified()).isFalse();
        assertThat(decision.verified()).isNull();
        assertThat(decision.isAuthoritySelectionPending()).isTrue();
        assertThat(decision.refusalReason())
                .isEqualTo(OneIdGrantEnforcementService.GATEWAY_REFUSAL_AUTHORITY_SELECTION_PENDING);
        assertThat(enforcementService.verifyActiveGrantForGateway(request)).isEmpty();
    }

    @Test
    @DisplayName("should refuse as no grant, not as a pending picker, when the pending grant fails another check")
    void shouldRefuseAsNoGrant_whenPendingPickerGrantFailsAnotherCheck() {
        OneIdBrowserGrant pending = stepUpGrant();
        pending.setStatus(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
        pending.setSelectedUaoUpi(null);
        pending.setTokenUaoUpi(null);
        pending.setEncryptedAccessToken(null);
        pending.setAccessTokenExpiresAt(null);
        storeGrant(pending);

        // Its idle time has run out: the picker would not lead anywhere.
        pending.setIdleExpiresAt(NOW.minusSeconds(1));
        assertRefusedAsNoGrant(request(false, true, true));

        // The ONE ID session behind it has ended.
        pending.setIdleExpiresAt(NOW.plusSeconds(300));
        pending.setBrokerExpiresAt(NOW.minusSeconds(1));
        assertRefusedAsNoGrant(request(false, true, true));

        // It was created under an earlier gateway setting.
        pending.setBrokerExpiresAt(NOW.plusSeconds(28_800));
        pending.setGatewayGeneration(0L);
        assertRefusedAsNoGrant(request(false, true, true));

        // Its assurance cookie is absent.
        pending.setGatewayGeneration(1L);
        assertRefusedAsNoGrant(request(false, true, false));

        // Its handle was refused on this node (a disconnect in progress).
        denyLatch.denyGrantHandle(pending.getGrantHandleSha256(), false);
        assertRefusedAsNoGrant(request(false, true, true));
    }

    @Test
    @DisplayName("should refuse as no grant an active grant that holds no gateway token, which a connect naming its organisation then asks for")
    void shouldRefuseAsNoGrant_whenActiveGrantHoldsNoGatewayToken() {
        // A direct sign-in never asks for the gateway's token.
        OneIdBrowserGrant direct = directGrant();
        direct.setTokenUaoUpi(null);
        direct.setEncryptedAccessToken(null);
        direct.setAccessTokenExpiresAt(null);
        storeGrant(direct);
        MockHttpServletRequest directRequest = signedIn(request(true, false, false), 202);
        assertRefusedAsNoGrant(directRequest);
        // The reconnect form can still name the organisation the user chose at sign-in.
        assertThat(enforcementService.findSessionGrantOrganisation(directRequest)).contains(DIRECT_UAO);

        // A step-up grant settled at the picker whose request for the gateway's token did not finish.
        OneIdBrowserGrant settled = stepUpGrant();
        settled.setTokenUaoUpi(null);
        settled.setEncryptedAccessToken(null);
        settled.setAccessTokenExpiresAt(null);
        storeGrant(settled);
        MockHttpServletRequest stepUpRequest = signedIn(request(false, true, true), 202);
        assertRefusedAsNoGrant(stepUpRequest);
        assertThat(enforcementService.findSessionGrantOrganisation(stepUpRequest)).contains(STEP_UP_UAO);
    }

    @Test
    @DisplayName("should refuse a direct grant that awaits an authority as no grant, since only step-up waits at the picker with a session")
    void shouldRefuseAsNoGrant_whenDirectGrantAwaitsAuthoritySelection() {
        OneIdBrowserGrant direct = directGrant();
        direct.setStatus(OneIdDirectLoginService.GRANT_STATUS_PENDING_UAO);
        direct.setSelectedUaoUpi(null);
        storeGrant(direct);

        assertRefusedAsNoGrant(request(true, false, false));
    }

    @Test
    @DisplayName("should refuse a verified-looking grant whose local authority has been deactivated")
    void shouldRefuseAsNoGrant_whenSelectedAuthorityIsNoLongerActive() {
        storeGrant(stepUpGrant());
        OneIdUaoAuthority inactive = new OneIdUaoAuthority();
        inactive.setActive(false);
        when(uaoAuthorityDao.findByProviderNoAndUaoUpi(eq("999998"), any())).thenReturn(Optional.of(inactive));

        assertRefusedAsNoGrant(request(false, true, true));
    }

    @Test
    @DisplayName("should refuse with the organisation reason when the grant's token named no organisation")
    void shouldRefuseWithOrganisationReason_whenTokenNamedNoOrganisation() {
        OneIdBrowserGrant stepUp = stepUpGrant();
        stepUp.setTokenUaoUpi(null);
        storeGrant(stepUp);

        assertRefusedAsOrganisationUnconfirmed(request(false, true, true));
    }

    @Test
    @DisplayName("should refuse with the organisation reason when the grant's token names another organisation than the one selected")
    void shouldRefuseWithOrganisationReason_whenTokenNamesAnotherOrganisation() {
        // The case the rule exists for: the user chose one organisation locally and ONE ID
        // issued the token for another. A call would run under the token's.
        OneIdBrowserGrant direct = directGrant();
        direct.setTokenUaoUpi(STEP_UP_UAO);
        storeGrant(direct);

        assertRefusedAsOrganisationUnconfirmed(request(true, false, false));
    }

    @Test
    @DisplayName("should refuse as no grant, not with the organisation reason, when an unconfirmed grant also fails another check")
    void shouldRefuseAsNoGrant_whenUnconfirmedGrantFailsAnotherCheck() {
        OneIdBrowserGrant stepUp = stepUpGrant();
        stepUp.setTokenUaoUpi(null);
        stepUp.setAccessTokenExpiresAt(NOW.minusSeconds(1));
        storeGrant(stepUp);

        assertRefusedAsNoGrant(request(false, true, true));
    }

    @Test
    @DisplayName("should refuse as no grant, not with the organisation reason, when an unconfirmed grant's authority is no longer active")
    void shouldRefuseAsNoGrant_whenUnconfirmedGrantAuthorityIsInactive() {
        OneIdBrowserGrant stepUp = stepUpGrant();
        stepUp.setTokenUaoUpi(DIRECT_UAO);
        storeGrant(stepUp);
        OneIdUaoAuthority inactive = new OneIdUaoAuthority();
        inactive.setActive(false);
        when(uaoAuthorityDao.findByProviderNoAndUaoUpi(eq("999998"), any())).thenReturn(Optional.of(inactive));

        assertRefusedAsNoGrant(request(false, true, true));
    }

    @Test
    @DisplayName("should use a grant whose token and selection write one organisation with and without the UPI namespace")
    void shouldUseGrant_whenTokenAndSelectionDifferOnlyInNotation() {
        OneIdBrowserGrant tokenBare = stepUpGrant();
        tokenBare.setTokenUaoUpi("100000000002");
        storeGrant(tokenBare);
        assertThat(enforcementService.resolveGatewayGrant(request(false, true, true)).isVerified()).isTrue();

        OneIdBrowserGrant selectionBare = directGrant();
        selectionBare.setSelectedUaoUpi("100000000001");
        storeGrant(selectionBare);
        assertThat(enforcementService.resolveGatewayGrant(request(true, false, false)).isVerified()).isTrue();
    }

    @Test
    @DisplayName("should still refuse a grant whose token names another organisation in the other notation")
    void shouldRefuseWithOrganisationReason_whenTokenNamesAnotherOrganisationInOtherNotation() {
        OneIdBrowserGrant direct = directGrant();
        direct.setTokenUaoUpi("100000000002");
        storeGrant(direct);

        assertRefusedAsOrganisationUnconfirmed(request(true, false, false));
    }

    // ---- the organisation a reconnect should ask for ----

    @Test
    @DisplayName("should give the step-up grant's organisation for a reconnect when the session holds both grants")
    void shouldGiveStepUpOrganisation_whenSessionHoldsBothGrants() {
        storeGrant(directGrant());
        storeGrant(stepUpGrant());

        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(true, true, true), 202)))
                .contains(STEP_UP_UAO);
    }

    @Test
    @DisplayName("should give the direct grant's organisation for a reconnect when the session holds no step-up handle")
    void shouldGiveDirectOrganisation_whenSessionHoldsNoStepUpHandle() {
        storeGrant(directGrant());

        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(true, false, false), 202)))
                .contains(DIRECT_UAO);
    }

    @Test
    @DisplayName("should still give the organisation when the grant's token has run out, which is why the user is reconnecting")
    void shouldGiveOrganisation_whenTokenHasExpired() {
        OneIdBrowserGrant stepUp = stepUpGrant();
        stepUp.setAccessTokenExpiresAt(NOW.minusSeconds(120));
        stepUp.setEncryptedAccessToken(null);
        storeGrant(stepUp);
        MockHttpServletRequest request = signedIn(request(false, true, false), 202);

        // The gateway refuses this grant; the reconnect form can still name its organisation.
        assertThat(enforcementService.resolveGatewayGrant(request).isVerified()).isFalse();
        assertThat(enforcementService.findSessionGrantOrganisation(request)).contains(STEP_UP_UAO);
    }

    @Test
    @DisplayName("should give the organisation in the notation stored on the grant")
    void shouldGiveStoredNotation_whenTokenWroteAnotherOne() {
        OneIdBrowserGrant stepUp = stepUpGrant();
        stepUp.setTokenUaoUpi("100000000002");
        storeGrant(stepUp);

        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(false, true, true), 202)))
                .contains(STEP_UP_UAO);
    }

    @Test
    @DisplayName("should give no organisation when the grant is not active, has none selected, or belongs to another user")
    void shouldGiveNoOrganisation_whenGrantCannotNameOne() {
        OneIdBrowserGrant pending = stepUpGrant();
        pending.setStatus(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
        storeGrant(pending);
        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(false, true, true), 202)))
                .isEmpty();

        OneIdBrowserGrant revoked = stepUpGrant();
        revoked.setStatus("REVOKED");
        storeGrant(revoked);
        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(false, true, true), 202)))
                .isEmpty();

        OneIdBrowserGrant unselected = stepUpGrant();
        unselected.setSelectedUaoUpi(" ");
        storeGrant(unselected);
        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(false, true, true), 202)))
                .isEmpty();

        storeGrant(stepUpGrant());
        // Another user's session holding this handle learns nothing from it.
        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(false, true, true), 303)))
                .isEmpty();
        // Nor does a session with no security record at all.
        assertThat(enforcementService.findSessionGrantOrganisation(request(false, true, true))).isEmpty();
    }

    @Test
    @DisplayName("should never fall back to the direct grant's organisation when the step-up grant cannot name one")
    void shouldNotFallBackToDirectOrganisation_whenStepUpGrantCannotNameOne() {
        storeGrant(directGrant());
        OneIdBrowserGrant revoked = stepUpGrant();
        revoked.setStatus("REVOKED");
        storeGrant(revoked);

        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(true, true, true), 202)))
                .isEmpty();
    }

    @Test
    @DisplayName("should give no organisation when the user's authority for it is no longer active")
    void shouldGiveNoOrganisation_whenAuthorityIsInactive() {
        storeGrant(stepUpGrant());
        OneIdUaoAuthority inactive = new OneIdUaoAuthority();
        inactive.setActive(false);
        when(uaoAuthorityDao.findByProviderNoAndUaoUpi(eq("999998"), any())).thenReturn(Optional.of(inactive));

        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(false, true, true), 202)))
                .isEmpty();

        when(uaoAuthorityDao.findByProviderNoAndUaoUpi(eq("999998"), any())).thenReturn(Optional.empty());
        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(false, true, true), 202)))
                .isEmpty();
    }

    @Test
    @DisplayName("should give no organisation while the gateway is off, when a connect asks for identity only")
    void shouldGiveNoOrganisation_whenGatewayIsOff() {
        storeGrant(stepUpGrant());
        MockHttpServletRequest request = signedIn(request(false, true, true), 202);
        assertThat(enforcementService.findSessionGrantOrganisation(request)).contains(STEP_UP_UAO);

        config.setGatewayEnabled(false);

        assertThat(enforcementService.findSessionGrantOrganisation(request)).isEmpty();
    }

    @Test
    @DisplayName("should give no organisation when there is no request, no signed-in session or no grant handle")
    void shouldGiveNoOrganisation_whenSessionHoldsNothingToGoBy() {
        storeGrant(directGrant());

        assertThat(enforcementService.findSessionGrantOrganisation(null)).isEmpty();
        assertThat(enforcementService.findSessionGrantOrganisation(
                new MockHttpServletRequest("GET", "/carlos/dhdr/search"))).isEmpty();

        MockHttpServletRequest notSignedIn = signedIn(request(true, false, false), 202);
        notSignedIn.getSession(false).removeAttribute("user");
        assertThat(enforcementService.findSessionGrantOrganisation(notSignedIn)).isEmpty();

        assertThat(enforcementService.findSessionGrantOrganisation(signedIn(request(false, false, false), 202)))
                .isEmpty();

        // A handle the store does not know.
        MockHttpServletRequest unknownHandle = signedIn(request(false, true, true), 202);
        assertThat(enforcementService.findSessionGrantOrganisation(unknownHandle)).isEmpty();
    }

    /** Adds the signed-in user's security record to the request's session. */
    private static MockHttpServletRequest signedIn(MockHttpServletRequest request, int securityNo) {
        Security security = new Security();
        security.setSecurityNo(securityNo);
        security.setProviderNo("999998");
        request.getSession(false).setAttribute(SessionConstants.LOGGED_IN_SECURITY, security);
        return request;
    }

    @Test
    @DisplayName("should refuse before reading any grant when there is no request, no signed-in session, or clinical access is held")
    void shouldRefuseAsNoGrant_whenSessionOrClinicalAccessIsUnavailable() {
        storeGrant(directGrant());

        assertThat(enforcementService.resolveGatewayGrant(null).refusalReason())
                .isEqualTo(OneIdGrantEnforcementService.GATEWAY_REFUSAL_NO_ACTIVE_GRANT);

        MockHttpServletRequest noSession = new MockHttpServletRequest("GET", "/carlos/dhdr/search");
        assertRefusedAsNoGrant(noSession);

        MockHttpServletRequest notSignedIn = request(true, false, false);
        notSignedIn.getSession(false).removeAttribute("user");
        assertRefusedAsNoGrant(notSignedIn);

        MockHttpServletRequest noHandle = request(false, false, false);
        assertRefusedAsNoGrant(noHandle);

        when(cdsMaintenanceService.isClinicalAccessBlocked()).thenReturn(true);
        assertRefusedAsNoGrant(request(true, false, false));
    }

    @Test
    @DisplayName("should require exactly one of the verified grant and the refusal reason in a decision")
    void shouldRejectDecision_withBothOrNeitherComponent() {
        OneIdGrantEnforcementService.VerifiedGatewayGrant verified =
                new OneIdGrantEnforcementService.VerifiedGatewayGrant(config, null, directGrant());

        assertThatThrownBy(() -> new OneIdGrantEnforcementService.GatewayGrantDecision(null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OneIdGrantEnforcementService.GatewayGrantDecision(
                verified, OneIdGrantEnforcementService.GATEWAY_REFUSAL_NO_ACTIVE_GRANT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void assertRefusedAsNoGrant(MockHttpServletRequest request) {
        OneIdGrantEnforcementService.GatewayGrantDecision decision = enforcementService.resolveGatewayGrant(request);
        assertThat(decision.isVerified()).isFalse();
        assertThat(decision.isAuthoritySelectionPending()).isFalse();
        assertThat(decision.isOrganisationUnconfirmed()).isFalse();
        assertThat(decision.refusalReason()).isEqualTo(OneIdGrantEnforcementService.GATEWAY_REFUSAL_NO_ACTIVE_GRANT);
        assertThat(enforcementService.verifyActiveGrantForGateway(request)).isEmpty();
    }

    private void assertRefusedAsOrganisationUnconfirmed(MockHttpServletRequest request) {
        OneIdGrantEnforcementService.GatewayGrantDecision decision = enforcementService.resolveGatewayGrant(request);
        assertThat(decision.isVerified()).isFalse();
        assertThat(decision.isOrganisationUnconfirmed()).isTrue();
        assertThat(decision.isAuthoritySelectionPending()).isFalse();
        assertThat(decision.refusalReason())
                .isEqualTo(OneIdGrantEnforcementService.GATEWAY_REFUSAL_ORGANISATION_UNCONFIRMED)
                .isEqualTo("ONEID_ORGANISATION_UNCONFIRMED");
        assertThat(enforcementService.verifyActiveGrantForGateway(request)).isEmpty();
    }

    /** A signed-in request holding the chosen handles and, optionally, the step-up assurance cookie. */
    private MockHttpServletRequest request(boolean directHandle, boolean stepUpHandle, boolean assuranceCookie) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/dhdr/search");
        request.setContextPath("/carlos");
        request.getSession(true).setAttribute("user", "999998");
        if (directHandle) {
            request.getSession(false).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, DIRECT_HANDLE);
        }
        if (stepUpHandle) {
            request.getSession(false).setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);
        }
        if (assuranceCookie) {
            request.setCookies(new Cookie(OneIdAssuranceCookie.cookieName(DEPLOY_ID), assuranceCookieValue));
        }
        return request;
    }

    private OneIdBrowserGrant directGrant() {
        OneIdBrowserGrant grant = baseGrant(55L, DIRECT_HANDLE);
        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        grant.setSelectedUaoUpi(DIRECT_UAO);
        grant.setTokenUaoUpi(DIRECT_UAO);
        return grant;
    }

    private OneIdBrowserGrant stepUpGrant() {
        OneIdBrowserGrant grant = baseGrant(77L, STEP_UP_HANDLE);
        grant.setFlowMode(OneIdStepUpService.FLOW_MODE_STEP_UP);
        grant.setSelectedUaoUpi(STEP_UP_UAO);
        grant.setTokenUaoUpi(STEP_UP_UAO);
        grant.setAssuranceCookieSha256(
                OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(assuranceCookieValue)));
        return grant;
    }

    private static OneIdBrowserGrant baseGrant(long id, String rawHandle) {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(id);
        grant.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID));
        grant.setGrantHandleSha256(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle)));
        grant.setSecurityNo(202);
        grant.setExpectedProviderNo("999998");
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        grant.setProfileGeneration(1L);
        grant.setModeGeneration(1L);
        grant.setGatewayGeneration(1L);
        grant.setAccountGeneration(2L);
        grant.setLinkGeneration(1L);
        // Any non-blank value: this service checks that a sealed token is present, never opens it.
        grant.setEncryptedAccessToken("{ONEID1}sealed-access-token");
        grant.setAccessTokenExpiresAt(NOW.plusSeconds(600));
        grant.setIdleExpiresAt(NOW.plusSeconds(300));
        grant.setAbsoluteExpiresAt(NOW.plusSeconds(28_800));
        grant.setBrokerExpiresAt(NOW.plusSeconds(28_800));
        return grant;
    }

    private OneIdBrowserGrant storeGrant(OneIdBrowserGrant grant) {
        when(grantDao.findByGrantHandleSha256(grant.getGrantHandleSha256())).thenReturn(Optional.of(grant));
        return grant;
    }
}
