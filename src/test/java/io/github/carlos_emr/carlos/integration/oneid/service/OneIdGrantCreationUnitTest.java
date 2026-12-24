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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What a new ONE ID grant records about the token it came from: the organisation the token
 * names and the launch parameters delivered with it. Both sign-in paths are driven with a real
 * {@link OneIdUaoService}, so the organisation on the grant is the one the resolution rules give.
 *
 * <p>With the gateway enabled, a grant made from a request that named its organisation must
 * carry the token's organisation as the selected one, with the token and its launch parameters:
 * the gateway refuses a grant where the two differ. A grant made from a request that named none
 * (every direct sign-in, and a connect whose user must still be asked) settles the organisation
 * the CARLOS way and keeps nothing of the token, whatever organisation the token names. With the
 * gateway off the grant holds none of this either.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID grant creation: token organisation and launch parameters")
class OneIdGrantCreationUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String DEPLOY_ID = "carlos-on-clinic-1";
    private static final String PROVIDER = "999998";
    private static final int SECURITY_NO = 101;
    private static final String SUBJECT = "sub-clinician-1";
    private static final String ORG_A = "2.16.840.1.113883.3.239.9:100000000001";
    private static final String ORG_B = "2.16.840.1.113883.3.239.9:100000000002";
    private static final String ORG_OTHER = "2.16.840.1.113883.3.239.9:100000000009";
    private static final OneIdLaunchParameters LAUNCH = new OneIdLaunchParameters(
            Map.of("hub.url", "https://cms.example.test/hub", "pcoi_url", "https://pcoi.example.test/viewlet"),
            "authz-session-1",
            List.of("rid-1", "rid-2"));

    private OneIdEnvelopeCipher cipher;
    private OneIdAccountLinkDao linkDao;
    private OneIdSecurityEpochDao epochDao;
    private OneIdBrowserGrantDao grantDao;
    private OneIdTokenCleanupQueueDao cleanupQueueDao;
    private OneIdTokenCleanupService cleanupService;
    private OneIdUaoAuthorityDao uaoDao;
    private OneIdUaoService uaoService;
    private OneIdSecurityAuditService auditService;
    private SecurityInfoManager securityInfoManager;
    private OneIdRegistrationProfile profile;
    private List<OneIdBrowserGrant> persisted;

    @BeforeEach
    void setUp() {
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) (i + 71);
        }
        cipher = new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key)));
        linkDao = mock(OneIdAccountLinkDao.class);
        epochDao = mock(OneIdSecurityEpochDao.class);
        grantDao = mock(OneIdBrowserGrantDao.class);
        cleanupQueueDao = mock(OneIdTokenCleanupQueueDao.class);
        cleanupService = mock(OneIdTokenCleanupService.class);
        uaoDao = mock(OneIdUaoAuthorityDao.class);
        auditService = mock(OneIdSecurityAuditService.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        uaoService = new OneIdUaoService(uaoDao, grantDao, cipher, auditService, CLOCK);

        when(auditService.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("ONEID-0123456789ABCDEF");
        when(epochDao.findBySecurityNo(any())).thenReturn(Optional.empty());
        when(uaoDao.findActiveByProviderNo(PROVIDER))
                .thenReturn(List.of(authority(ORG_A, "Clinic A"), authority(ORG_B, "Clinic B")));

        profile = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        profile.setClientId("carlos-pst-client");
        profile.setCallbackUri("https://emr.example/carlos/oneId/callback");
        profile.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");

        OneIdAccountLink link = new OneIdAccountLink();
        link.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID));
        link.setSecurityNo(SECURITY_NO);
        link.setExpectedProviderNo(PROVIDER);
        link.setIssuerExact(OneIdExactBytes.toUtf8Bytes(profile.getIssuer()));
        link.setSubjectExact(OneIdExactBytes.toUtf8Bytes(SUBJECT));
        link.setLinkGeneration(1L);
        when(linkDao.findByDeploymentAndSecurityNo(any(), eq(SECURITY_NO))).thenReturn(Optional.of(link));
        when(linkDao.findByDeploymentAndIdentity(any(), any(), any())).thenReturn(Optional.of(link));

        persisted = new ArrayList<>();
        doAnswer(inv -> {
            OneIdBrowserGrant grant = inv.getArgument(0);
            grant.setId(500L + persisted.size());
            persisted.add(grant);
            return null;
        }).when(grantDao).persist(any(OneIdBrowserGrant.class));
    }

    @Nested
    @DisplayName("step-up")
    class StepUp {

        @Test
        @DisplayName("should record the token's organisation as the selected one and seal the launch parameters when the request named the organisation")
        void shouldRecordTokenOrganisationAndLaunchParameters_whenRequestNamedTheOrganisation() {
            OneIdProfileConfig config = config(false, true, true);
            OneIdVerifiedTokens tokens = tokens(null, ORG_B, LAUNCH);

            // Two authorised organisations; the access token alone names the second.
            OneIdStepUpService.StepUpCompletionOutcome outcome = completeStepUp(config, tokens, true);

            assertThat(outcome.success()).isTrue();
            assertThat(outcome.pickerRequired()).as("no picker: the token confirmed the organisation asked for").isFalse();
            assertThat(outcome.selectedUaoUpi()).isEqualTo(ORG_B);
            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
            assertThat(grant.getSelectedUaoUpi()).isEqualTo(ORG_B);
            assertThat(grant.getSelectedUaoName()).isEqualTo("Clinic B");
            assertThat(grant.getTokenUaoUpi()).isEqualTo(ORG_B);
            assertThat(openAccessToken(grant)).isEqualTo("raw-access-token");
            assertThat(grant.getAccessTokenExpiresAt()).isEqualTo(NOW.plusSeconds(600));
            assertThat(grant.getEncryptedLaunchContext()).startsWith("{ONEID1}");
            assertThat(OneIdSealedLaunchContext.open(cipher, grant)).isEqualTo(LAUNCH);
            verifyTokensQuarantinedForGrant(config, tokens, grant, true);
        }

        @Test
        @DisplayName("should ask at the CARLOS picker and keep nothing from the token when the gateway is on and the request named no organisation")
        void shouldAskAtPickerAndKeepNoToken_whenGatewayIsOnAndRequestNamedNone() {
            OneIdProfileConfig config = config(false, true, true);
            // Both tokens name the second organisation. That must not make the choice for a user
            // who has two: OntarioMD SSO03.03 has CARLOS ask.
            OneIdVerifiedTokens tokens = tokens(ORG_B, ORG_B, LAUNCH);

            OneIdStepUpService.StepUpCompletionOutcome outcome = completeStepUp(config, tokens, false);

            assertThat(outcome.success()).isTrue();
            assertThat(outcome.pickerRequired()).isTrue();
            assertThat(outcome.selectedUaoUpi()).isNull();
            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getStatus()).isEqualTo(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
            assertThat(grant.getSelectedUaoUpi()).isNull();
            // Not a gateway token: none of it is kept, and it is queued for revocation at once.
            assertThat(grant.getTokenUaoUpi()).isNull();
            assertThat(grant.getEncryptedAccessToken()).isNull();
            assertThat(grant.getAccessTokenExpiresAt()).isNull();
            assertThat(grant.getEncryptedLaunchContext()).isNull();
            assertThat(grant.getGatewayGeneration()).isEqualTo(config.getGatewayModeGeneration());
            verifyTokensQuarantinedForGrant(config, tokens, grant, false);
        }

        @Test
        @DisplayName("should settle the user's only organisation, without a token, when the gateway is on and the request named none")
        void shouldSettleOnlyOrganisationWithoutToken_whenGatewayIsOnAndRequestNamedNone() {
            OneIdProfileConfig config = config(false, true, true);
            when(uaoDao.findActiveByProviderNo(PROVIDER)).thenReturn(List.of(authority(ORG_A, "Clinic A")));

            // The token names another organisation; it is not looked at.
            OneIdStepUpService.StepUpCompletionOutcome outcome =
                    completeStepUp(config, tokens(ORG_OTHER, ORG_OTHER, LAUNCH), false);

            assertThat(outcome.success()).isTrue();
            assertThat(outcome.pickerRequired()).isFalse();
            assertThat(outcome.selectedUaoUpi()).as("what the request for the gateway's token will name").isEqualTo(ORG_A);
            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
            assertThat(grant.getSelectedUaoUpi()).isEqualTo(ORG_A);
            assertThat(grant.getTokenUaoUpi()).isNull();
            assertThat(grant.getEncryptedAccessToken()).isNull();
            assertThat(grant.getEncryptedLaunchContext()).isNull();
        }

        @Test
        @DisplayName("should keep no access token, launch parameters or token organisation when the gateway is off")
        void shouldKeepNothingFromTheToken_whenGatewayIsOff() {
            OneIdProfileConfig config = config(false, true, false);

            // The access token names an organisation; with the gateway off nothing reads it, even
            // if a caller wrongly says the request asked for the gateway's token.
            for (boolean gatewayToken : new boolean[] {false, true}) {
                persisted.clear();
                OneIdStepUpService.StepUpCompletionOutcome outcome =
                        completeStepUp(config, tokens(null, ORG_B, LAUNCH), gatewayToken);

                assertThat(outcome.success()).isTrue();
                assertThat(outcome.pickerRequired()).as("two organisations, as before the gateway").isTrue();
                OneIdBrowserGrant grant = onlyGrant();
                assertThat(grant.getSelectedUaoUpi()).isNull();
                assertThat(grant.getTokenUaoUpi()).isNull();
                assertThat(grant.getEncryptedAccessToken()).isNull();
                assertThat(grant.getAccessTokenExpiresAt()).isNull();
                assertThat(grant.getEncryptedLaunchContext()).isNull();
                assertThat(grant.getGatewayGeneration()).isNull();
            }
            verify(cleanupService, never()).quarantineTokens(
                    any(), any(), any(), anyLong(), any(), any(), eq(true), any());
        }

        @Test
        @DisplayName("should store no launch context when the token response carried no launch parameters")
        void shouldStoreNoLaunchContext_whenTokenResponseCarriedNone() {
            OneIdProfileConfig config = config(false, true, true);

            completeStepUp(config, tokens(ORG_A, ORG_A, OneIdLaunchParameters.EMPTY), true);

            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getTokenUaoUpi()).isEqualTo(ORG_A);
            assertThat(grant.getEncryptedAccessToken()).startsWith("{ONEID1}");
            assertThat(grant.getEncryptedLaunchContext()).isNull();
            assertThat(OneIdSealedLaunchContext.open(cipher, grant)).isEqualTo(OneIdLaunchParameters.EMPTY);
        }

        @Test
        @DisplayName("should deny and create no grant when the token names an organisation the user is not authorised for")
        void shouldDenyWithoutGrant_whenTokenOrganisationIsNotAuthorised() {
            OneIdProfileConfig config = config(false, true, true);
            OneIdVerifiedTokens tokens = tokens(null, ORG_OTHER, LAUNCH);

            OneIdStepUpService.StepUpCompletionOutcome outcome = completeStepUp(config, tokens, true);

            assertThat(outcome.success()).isFalse();
            assertThat(outcome.reasonCode()).isEqualTo("UAO_NOT_AUTHORIZED");
            assertThat(outcome.selectedUaoUpi()).isNull();
            assertThat(persisted).isEmpty();
            verifyTokensQuarantinedWithoutGrant(config, tokens);
        }

        @Test
        @DisplayName("should deny and create no grant when the two tokens name different organisations")
        void shouldDenyWithoutGrant_whenTokensNameDifferentOrganisations() {
            OneIdProfileConfig config = config(false, true, true);
            OneIdVerifiedTokens tokens = tokens(ORG_A, ORG_B, LAUNCH);

            OneIdStepUpService.StepUpCompletionOutcome outcome = completeStepUp(config, tokens, true);

            assertThat(outcome.success()).isFalse();
            assertThat(outcome.reasonCode()).isEqualTo(OneIdUaoService.REASON_TOKEN_CLAIMS_DISAGREE);
            assertThat(persisted).isEmpty();
            verifyTokensQuarantinedWithoutGrant(config, tokens);
        }

        @Test
        @DisplayName("should deny and create no grant when the request named an organisation and the tokens name none")
        void shouldDenyWithoutGrant_whenRequestNamedAnOrganisationAndTokensNameNone() {
            OneIdProfileConfig config = config(false, true, true);
            OneIdVerifiedTokens tokens = tokens("Not Authorized", null, LAUNCH);

            OneIdStepUpService.StepUpCompletionOutcome outcome = completeStepUp(config, tokens, true);

            assertThat(outcome.success()).isFalse();
            assertThat(outcome.pickerRequired()).as("never the picker for a request that named its organisation").isFalse();
            assertThat(outcome.reasonCode()).isEqualTo(OneIdUaoService.REASON_TOKEN_NAMES_NO_ORGANISATION);
            assertThat(persisted).isEmpty();
            verifyTokensQuarantinedWithoutGrant(config, tokens);
        }

        private OneIdStepUpService.StepUpCompletionOutcome completeStepUp(
                OneIdProfileConfig config, OneIdVerifiedTokens tokens, boolean gatewayToken) {
            OneIdStepUpService service = new OneIdStepUpService(
                    linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService, uaoService,
                    cipher, auditService, securityInfoManager, CLOCK);

            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
            request.setContextPath("/carlos");
            MockHttpSession session = (MockHttpSession) request.getSession(true);
            Security security = security();
            Provider provider = provider();
            session.setAttribute("user", PROVIDER);
            session.setAttribute(SessionConstants.LOGGED_IN_SECURITY, security);
            session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER, provider);
            LoggedInInfo info = new LoggedInInfo();
            info.setLoggedInProvider(provider);
            info.setLoggedInSecurity(security);
            LoggedInInfo.setLoggedInInfoIntoSession(session, info);
            when(securityInfoManager.hasPrivilege(info, OneIdPrivileges.USE, "r", null)).thenReturn(true);

            return service.completeStepUp(
                    request, new MockHttpServletResponse(), config, profile, tokens, gatewayToken, "127.0.0.1");
        }
    }

    @Nested
    @DisplayName("direct sign-in")
    class DirectSignIn {

        private SecurityDao securityDao;
        private ProviderDao providerDao;
        private SecUserRoleDao secUserRoleDao;
        private MfaManager mfaManager;

        @BeforeEach
        void setUpAccount() throws Exception {
            securityDao = mock(SecurityDao.class);
            providerDao = mock(ProviderDao.class);
            secUserRoleDao = mock(SecUserRoleDao.class);
            mfaManager = mock(MfaManager.class);
            Security security = security();
            security.setUsingMfa(Boolean.TRUE);
            SecUserRole role = new SecUserRole();
            role.setRoleName("doctor");
            when(securityDao.find(SECURITY_NO)).thenReturn(security);
            when(providerDao.getProvider(PROVIDER)).thenReturn(provider());
            when(secUserRoleDao.getUserRoles(PROVIDER)).thenReturn(List.of(role));
            when(securityInfoManager.hasPrivilegeReadOnly(any(), eq(OneIdPrivileges.USE), eq("r"), eq(null)))
                    .thenReturn(true);
            when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        }

        @Test
        @DisplayName("should leave the choice to CARLOS and keep nothing from the token when the gateway is on and the user has two organisations")
        void shouldLeaveChoiceToCarlosAndKeepNoToken_whenGatewayIsOn() {
            OneIdProfileConfig config = config(true, false, true);
            // Both tokens name the first organisation; a sign-in never asks for the gateway's
            // token, so that is not a choice and nothing of the token is kept.
            OneIdVerifiedTokens tokens = tokens(ORG_A, ORG_A, LAUNCH);

            OneIdDirectLoginService.DirectLoginOutcome outcome = stage(config, tokens);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.CHALLENGE_REQUIRED);
            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getStatus()).isEqualTo(OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF);
            assertThat(grant.getSelectedUaoUpi()).as("two organisations: chosen at the CARLOS picker").isNull();
            assertThat(grant.getTokenUaoUpi()).isNull();
            assertThat(grant.getEncryptedAccessToken()).isNull();
            assertThat(grant.getAccessTokenExpiresAt()).isNull();
            assertThat(grant.getEncryptedLaunchContext()).isNull();
            assertThat(grant.getGatewayGeneration()).isEqualTo(config.getGatewayModeGeneration());
            verifyTokensQuarantinedForGrant(config, tokens, grant, false);
        }

        @Test
        @DisplayName("should take the user's only organisation, whatever the tokens name, when the gateway is on")
        void shouldTakeOnlyOrganisation_whenGatewayIsOnAndUserHasOne() {
            OneIdProfileConfig config = config(true, false, true);
            when(uaoDao.findActiveByProviderNo(PROVIDER)).thenReturn(List.of(authority(ORG_B, "Clinic B")));

            OneIdDirectLoginService.DirectLoginOutcome outcome = stage(config, tokens(ORG_OTHER, ORG_OTHER, LAUNCH));

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.CHALLENGE_REQUIRED);
            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getSelectedUaoUpi()).isEqualTo(ORG_B);
            assertThat(grant.getSelectedUaoName()).isEqualTo("Clinic B");
            assertThat(grant.getTokenUaoUpi()).isNull();
            assertThat(grant.getEncryptedAccessToken()).isNull();
        }

        @Test
        @DisplayName("should keep no access token, launch parameters or token organisation when the gateway is off")
        void shouldKeepNothingFromTheToken_whenGatewayIsOff() {
            OneIdProfileConfig config = config(true, false, false);

            OneIdDirectLoginService.DirectLoginOutcome outcome = stage(config, tokens(null, ORG_B, LAUNCH));

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.CHALLENGE_REQUIRED);
            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getSelectedUaoUpi()).as("two organisations: chosen after the local proof").isNull();
            assertThat(grant.getTokenUaoUpi()).isNull();
            assertThat(grant.getEncryptedAccessToken()).isNull();
            assertThat(grant.getEncryptedLaunchContext()).isNull();
            assertThat(grant.getGatewayGeneration()).isNull();
        }

        @Test
        @DisplayName("should deny and create no grant when the user has no organisation, even if a token names one")
        void shouldDenyWithoutGrant_whenUserHasNoOrganisation() {
            OneIdProfileConfig config = config(true, false, true);
            when(uaoDao.findActiveByProviderNo(PROVIDER)).thenReturn(List.of());
            OneIdVerifiedTokens tokens = tokens(ORG_A, ORG_A, LAUNCH);

            OneIdDirectLoginService.DirectLoginOutcome outcome = stage(config, tokens);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
            assertThat(outcome.reasonCode()).isEqualTo("NO_ACTIVE_UAO");
            assertThat(persisted).isEmpty();
            verifyTokensQuarantinedWithoutGrant(config, tokens);
        }

        @Test
        @DisplayName("should give the session the CARLOS inactivity limit and eight hours, not the ten minutes of its access token")
        void shouldOutliveTheAccessToken_forADirectSignIn() {
            OneIdVerifiedTokens tenMinuteTokens = tokens(ORG_A, ORG_A, LAUNCH);
            CarlosProperties properties = spy(CarlosProperties.getInstance());
            doReturn("45").when(properties).getProperty("INACTIVITY_LIMIT_MINS");

            try (MockedStatic<CarlosProperties> carlosProperties = mockStatic(CarlosProperties.class)) {
                carlosProperties.when(CarlosProperties::getInstance).thenReturn(properties);
                stage(config(true, false, false), tenMinuteTokens);
            }

            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getIdleExpiresAt()).isEqualTo(NOW.plusSeconds(45 * 60));
            assertThat(grant.getAbsoluteExpiresAt()).isEqualTo(NOW.plusSeconds(8 * 3600));
            assertThat(grant.getBrokerExpiresAt()).isEqualTo(NOW.plusSeconds(8 * 3600));
            // Signing out at any time in between can still hand ONE ID the ID token it issued.
            verify(cleanupService).quarantineTokens(any(), any(), any(), anyLong(), any(), eq(tenMinuteTokens),
                    eq(false), eq(NOW.plusSeconds(8 * 3600)));
        }

        private OneIdDirectLoginService.DirectLoginOutcome stage(
                OneIdProfileConfig config, OneIdVerifiedTokens tokens) {
            OneIdDirectLoginService service = new OneIdDirectLoginService(
                    linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService, uaoService,
                    new OneIdRateLimiter(), auditService, securityDao, providerDao, secUserRoleDao,
                    mock(SecurityManager.class), securityInfoManager, mfaManager,
                    mock(PrimarySessionCompletionService.class), mock(AccountAccessRevocationService.class),
                    (p, a, c, cid, ip, d) -> { }, CLOCK);
            return service.stageDirectLoginChallenge(
                    new MockHttpServletRequest("GET", "/carlos/oneId/callback"), config, profile, tokens,
                    "198.51.100.42");
        }
    }

    private OneIdBrowserGrant onlyGrant() {
        assertThat(persisted).as("grants created").hasSize(1);
        return persisted.get(0);
    }

    private String openAccessToken(OneIdBrowserGrant grant) {
        assertThat(grant.getEncryptedAccessToken()).startsWith("{ONEID1}");
        return cipher.open(
                new OneIdCryptoContext(DEPLOY_ID, "oneid_browser_grant", "encrypted_access_token",
                        grant.getGrantHandleSha256(), "grant_access_token"),
                grant.getEncryptedAccessToken());
    }

    /**
     * A grant's tokens go to the cleanup queue: held while the grant lives when they are the
     * gateway's, and queued for revocation at once when they are not.
     */
    private void verifyTokensQuarantinedForGrant(
            OneIdProfileConfig config, OneIdVerifiedTokens tokens, OneIdBrowserGrant grant, boolean heldForGateway) {
        verify(cleanupService).quarantineTokens(
                eq(DEPLOY_ID), eq(grant.getId()), eq(SECURITY_NO), eq(config.getProfileGeneration()), eq(profile),
                eq(tokens), eq(heldForGateway), any(Instant.class));
        verify(cleanupService, never()).quarantineTokens(
                any(), any(), any(), anyLong(), any(), any(), eq(!heldForGateway), any());
    }

    /** A refused sign-in hands its tokens to the cleanup queue for revocation, tied to no grant. */
    private void verifyTokensQuarantinedWithoutGrant(OneIdProfileConfig config, OneIdVerifiedTokens tokens) {
        verify(cleanupService).quarantineTokens(
                eq(DEPLOY_ID), eq(null), eq(SECURITY_NO), eq(config.getProfileGeneration()), eq(profile),
                eq(tokens), eq(false), any(Instant.class));
        verify(cleanupService, never()).quarantineTokens(
                any(), anyLong(), any(), anyLong(), any(), any(), eq(true), any());
    }

    private static OneIdProfileConfig config(boolean direct, boolean stepUp, boolean gateway) {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOY_ID);
        config.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        config.setActiveProfileJson("{\"clientId\":\"carlos-pst-client\"}");
        config.setProfileGeneration(1L);
        config.setDirectLoginEnabled(direct);
        config.setStepUpEnabled(stepUp);
        config.setGatewayEnabled(gateway);
        return config;
    }

    private static Security security() {
        Security security = new Security();
        security.setSecurityNo(SECURITY_NO);
        security.setProviderNo(PROVIDER);
        security.setUserName("clinician" + SECURITY_NO);
        security.setPassword("$2a$10$encoded");
        security.setBExpireset(0);
        security.setBLocallockset(0);
        security.setBRemotelockset(0);
        security.setUsingMfa(Boolean.FALSE);
        security.setForcePasswordReset(Boolean.FALSE);
        return security;
    }

    private static Provider provider() {
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER);
        provider.setFirstName("Jane");
        provider.setLastName("Clinician");
        provider.setStatus("1");
        return provider;
    }

    private static OneIdUaoAuthority authority(String upi, String name) {
        OneIdUaoAuthority row = new OneIdUaoAuthority();
        row.setProviderNo(PROVIDER);
        row.setUaoUpiFromString(upi);
        row.setFriendlyName(name);
        row.setActive(true);
        return row;
    }

    private OneIdVerifiedTokens tokens(
            String idTokenUao, String accessTokenUao, OneIdLaunchParameters launchParameters) {
        return new OneIdVerifiedTokens(
                OneIdExactBytes.toUtf8Bytes(profile.getIssuer()),
                OneIdExactBytes.toUtf8Bytes(SUBJECT),
                "fp-" + SUBJECT,
                OneIdExactBytes.toUtf8Bytes("sid-1"),
                "oneid",
                null,
                List.of(),
                NOW,
                NOW,
                NOW.plusSeconds(600),
                NOW.plusSeconds(600),
                NOW.plusSeconds(600),
                "jti-" + SUBJECT,
                "Not Authorized",
                idTokenUao,
                "outer-id-token",
                "raw-access-token",
                null,
                Set.of("openid"),
                accessTokenUao,
                launchParameters);
    }
}
