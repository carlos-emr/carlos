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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Facility;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What a new ONE ID grant records about the token it came from: the organisation the token
 * names and the launch parameters delivered with it. Both sign-in paths are driven with a real
 * {@link OneIdUaoService}, so the organisation on the grant is the one the resolution rules give.
 *
 * <p>With the gateway enabled the grant must carry the token's organisation, and that must be
 * the selected one whenever the token names an organisation, because the gateway refuses a grant
 * where the two differ. With the gateway off the grant must hold none of this: no access token,
 * no launch parameters, no token organisation.</p>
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
        @DisplayName("should record the token's organisation as the selected one and seal the launch parameters when the gateway is on")
        void shouldRecordTokenOrganisationAndLaunchParameters_whenGatewayIsOn() {
            OneIdProfileConfig config = config(false, true, true);

            // Two authorised organisations; the access token alone names the second.
            OneIdStepUpService.StepUpCompletionOutcome outcome = completeStepUp(config, tokens(null, ORG_B, LAUNCH));

            assertThat(outcome.success()).isTrue();
            assertThat(outcome.pickerRequired()).as("no picker: the token decided").isFalse();
            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
            assertThat(grant.getSelectedUaoUpi()).isEqualTo(ORG_B);
            assertThat(grant.getSelectedUaoName()).isEqualTo("Clinic B");
            assertThat(grant.getTokenUaoUpi()).isEqualTo(ORG_B);
            assertThat(openAccessToken(grant)).isEqualTo("raw-access-token");
            assertThat(grant.getAccessTokenExpiresAt()).isEqualTo(NOW.plusSeconds(600));
            assertThat(grant.getEncryptedLaunchContext()).startsWith("{ONEID1}");
            assertThat(OneIdSealedLaunchContext.open(cipher, grant)).isEqualTo(LAUNCH);
        }

        @Test
        @DisplayName("should ask for a choice and record no token organisation when the token names none and the gateway is on")
        void shouldRecordNoTokenOrganisation_whenTokenNamesNoneAndGatewayIsOn() {
            OneIdProfileConfig config = config(false, true, true);

            OneIdStepUpService.StepUpCompletionOutcome outcome =
                    completeStepUp(config, tokens("Not Authorized", null, LAUNCH));

            assertThat(outcome.success()).isTrue();
            assertThat(outcome.pickerRequired()).isTrue();
            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getStatus()).isEqualTo(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
            assertThat(grant.getSelectedUaoUpi()).isNull();
            // Nothing to confirm a later choice against: the gateway refuses this grant.
            assertThat(grant.getTokenUaoUpi()).isNull();
            assertThat(OneIdSealedLaunchContext.open(cipher, grant)).isEqualTo(LAUNCH);
        }

        @Test
        @DisplayName("should keep no access token, launch parameters or token organisation when the gateway is off")
        void shouldKeepNothingFromTheToken_whenGatewayIsOff() {
            OneIdProfileConfig config = config(false, true, false);

            // The access token names an organisation; with the gateway off nothing reads it.
            OneIdStepUpService.StepUpCompletionOutcome outcome = completeStepUp(config, tokens(null, ORG_B, LAUNCH));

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

        @Test
        @DisplayName("should store no launch context when the token response carried no launch parameters")
        void shouldStoreNoLaunchContext_whenTokenResponseCarriedNone() {
            OneIdProfileConfig config = config(false, true, true);

            completeStepUp(config, tokens(ORG_A, ORG_A, OneIdLaunchParameters.EMPTY));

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

            OneIdStepUpService.StepUpCompletionOutcome outcome = completeStepUp(config, tokens);

            assertThat(outcome.success()).isFalse();
            assertThat(outcome.reasonCode()).isEqualTo("UAO_NOT_AUTHORIZED");
            assertThat(persisted).isEmpty();
            verifyTokensQuarantinedWithoutGrant(config, tokens);
        }

        @Test
        @DisplayName("should deny and create no grant when the two tokens name different organisations")
        void shouldDenyWithoutGrant_whenTokensNameDifferentOrganisations() {
            OneIdProfileConfig config = config(false, true, true);
            OneIdVerifiedTokens tokens = tokens(ORG_A, ORG_B, LAUNCH);

            OneIdStepUpService.StepUpCompletionOutcome outcome = completeStepUp(config, tokens);

            assertThat(outcome.success()).isFalse();
            assertThat(outcome.reasonCode()).isEqualTo(OneIdUaoService.REASON_TOKEN_CLAIMS_DISAGREE);
            assertThat(persisted).isEmpty();
            verifyTokensQuarantinedWithoutGrant(config, tokens);
        }

        private OneIdStepUpService.StepUpCompletionOutcome completeStepUp(
                OneIdProfileConfig config, OneIdVerifiedTokens tokens) {
            OneIdStepUpService service = new OneIdStepUpService(
                    linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService, uaoService,
                    cipher, auditService, securityInfoManager, CLOCK);

            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
            request.setContextPath("/carlos");
            MockHttpSession session = (MockHttpSession) request.getSession(true);
            Security security = security();
            Provider provider = provider();
            Facility facility = new Facility();
            facility.setId(10);
            session.setAttribute("user", PROVIDER);
            session.setAttribute(SessionConstants.LOGGED_IN_SECURITY, security);
            session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER, provider);
            session.setAttribute(SessionConstants.CURRENT_FACILITY, facility);
            LoggedInInfo info = new LoggedInInfo();
            info.setLoggedInProvider(provider);
            info.setLoggedInSecurity(security);
            LoggedInInfo.setLoggedInInfoIntoSession(session, info);
            when(securityInfoManager.hasPrivilege(info, OneIdPrivileges.USE, "r", null)).thenReturn(true);

            return service.completeStepUp(
                    request, new MockHttpServletResponse(), config, profile, tokens, "127.0.0.1");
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
        @DisplayName("should record the token's organisation as the selected one and seal the launch parameters when the gateway is on")
        void shouldRecordTokenOrganisationAndLaunchParameters_whenGatewayIsOn() {
            OneIdProfileConfig config = config(true, false, true);

            OneIdDirectLoginService.DirectLoginOutcome outcome = stage(config, tokens(ORG_A, ORG_A, LAUNCH));

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.CHALLENGE_REQUIRED);
            OneIdBrowserGrant grant = onlyGrant();
            assertThat(grant.getStatus()).isEqualTo(OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF);
            assertThat(grant.getSelectedUaoUpi()).isEqualTo(ORG_A);
            assertThat(grant.getTokenUaoUpi()).isEqualTo(ORG_A);
            assertThat(openAccessToken(grant)).isEqualTo("raw-access-token");
            assertThat(OneIdSealedLaunchContext.open(cipher, grant)).isEqualTo(LAUNCH);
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
        }

        @Test
        @DisplayName("should deny and create no grant when the token names an organisation the user is not authorised for")
        void shouldDenyWithoutGrant_whenTokenOrganisationIsNotAuthorised() {
            OneIdProfileConfig config = config(true, false, true);
            OneIdVerifiedTokens tokens = tokens(ORG_OTHER, null, LAUNCH);

            OneIdDirectLoginService.DirectLoginOutcome outcome = stage(config, tokens);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
            assertThat(outcome.reasonCode()).isEqualTo("UAO_NOT_AUTHORIZED");
            assertThat(persisted).isEmpty();
            verifyTokensQuarantinedWithoutGrant(config, tokens);
        }

        private OneIdDirectLoginService.DirectLoginOutcome stage(
                OneIdProfileConfig config, OneIdVerifiedTokens tokens) {
            OneIdDirectLoginService service = new OneIdDirectLoginService(
                    linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService, uaoService,
                    new OneIdRateLimiter(), cipher, auditService, securityDao, providerDao, secUserRoleDao,
                    mock(SecurityManager.class), securityInfoManager, mfaManager,
                    mock(PrimarySessionCompletionService.class), (p, a, c, cid, ip, d) -> { }, CLOCK);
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
