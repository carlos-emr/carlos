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
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdAssuranceCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionRequest;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.integration.oneid.web.OneIdDirectChallengeController;
import io.github.carlos_emr.carlos.integration.oneid.web.OneIdLinkConfirmController;
import io.github.carlos_emr.carlos.integration.oneid.web.OneIdUaoSelectController;
import io.github.carlos_emr.carlos.login.NativeLocalAuthBridge;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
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

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Tier 2 native-vs-ONE-ID parity tests for Direct ONE ID Login, post-login Step-Up dual-proof
 * assurance cookies, and conditional GET-rejection on Slice D browser actions.
 *
 * @since 2026-12-05
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID Direct Login parity and Step-Up dual proof")
class OneIdDirectLoginAndStepUpParityUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-05T06:00:00Z");
    // One synthetic enrollment key per test: the process-wide used-code cache refuses a code a login has
    // already used, and these tests share login 404 and the fixed clock.
    private static final String ENROLL_SECRET_A = syntheticBase32Key(0);
    private static final String ENROLL_SECRET_B = syntheticBase32Key(7);
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String CLIENT_ADDRESS = "127.0.0.1";
    private static final String DEPLOY_ID = "carlos-on-clinic-1";
    private static final String STORED_PASSWORD = UUID.randomUUID().toString();
    private static final String CURRENT_PASSWORD = testPassword();
    private static final String NEW_PASSWORD = testPassword();

    private static String testPassword() {
        // Exercise the configured character groups with distinct values for this test run.
        return "Aa1!" + UUID.randomUUID();
    }

    private static String syntheticBase32Key(int offset) {
        final String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        StringBuilder out = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            out.append(alphabet.charAt((offset + i * 3) % alphabet.length()));
        }
        return out.toString();
    }

    private OneIdEnvelopeCipher cipher;
    private OneIdAccountLinkDao linkDao;
    private OneIdSecurityEpochDao epochDao;
    private OneIdBrowserGrantDao grantDao;
    private OneIdTokenCleanupQueueDao cleanupQueueDao;
    private OneIdTokenCleanupService cleanupService;
    private OneIdUaoService uaoService;
    private OneIdSecurityAuditService auditService;
    private SecurityInfoManager securityInfoManager;
    private SecurityDao securityDao;
    private ProviderDao providerDao;
    private SecUserRoleDao secUserRoleDao;
    private SecurityManager securityManager;
    private MfaManager mfaManager;
    private PrimarySessionCompletionService completionService;
    private AccountAccessRevocationService revocationService;

    @BeforeEach
    void setUp() {
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) (i + 33);
        }
        cipher = new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key)));
        linkDao = mock(OneIdAccountLinkDao.class);
        epochDao = mock(OneIdSecurityEpochDao.class);
        grantDao = mock(OneIdBrowserGrantDao.class);
        cleanupQueueDao = mock(OneIdTokenCleanupQueueDao.class);
        cleanupService = mock(OneIdTokenCleanupService.class);
        uaoService = mock(OneIdUaoService.class);
        auditService = mock(OneIdSecurityAuditService.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        securityDao = mock(SecurityDao.class);
        providerDao = mock(ProviderDao.class);
        secUserRoleDao = mock(SecUserRoleDao.class);
        securityManager = mock(SecurityManager.class);
        mfaManager = mock(MfaManager.class);
        completionService = mock(PrimarySessionCompletionService.class);
        revocationService = mock(AccountAccessRevocationService.class);

        when(auditService.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("ONEID-FEDCBA9876543210");
        when(epochDao.findBySecurityNo(any())).thenReturn(Optional.empty());
        when(securityDao.recordMfaAttempt(any(), any())).thenAnswer(invocation ->
                invocation.getArgument(1) != null ? SecurityDao.MfaAttempt.ACCEPTED : SecurityDao.MfaAttempt.INVALID);
        when(securityDao.recordMfaAttemptBeforeForcedReset(any(), any())).thenAnswer(invocation ->
                invocation.getArgument(1) != null ? SecurityDao.MfaAttempt.ACCEPTED : SecurityDao.MfaAttempt.INVALID);
    }

    @Test
    @DisplayName("should preserve JSESSIONID and enforce dual-proof hex assurance cookie during Step-Up")
    void shouldPreserveJsessionIdAndEnforceDualProof_onStepUp() {
        OneIdStepUpService stepUpService = new OneIdStepUpService(
                linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService, uaoService,
                cipher, auditService, securityInfoManager, CLOCK);

        OneIdProfileConfig config = activeConfig(true, true, true);
        OneIdRegistrationProfile profile = sampleProfile();
        profile.setAuthTimeTrusted(false);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
        req.setContextPath("/carlos");
        MockHttpSession existingSession = (MockHttpSession) req.getSession(true);
        String originalSessionId = existingSession.getId();

        Security sec = activeSecurity(101, "999998");
        Provider prov = activeProvider("999998");
        existingSession.setAttribute("user", "999998");
        existingSession.setAttribute(SessionConstants.LOGGED_IN_SECURITY, sec);
        existingSession.setAttribute(SessionConstants.LOGGED_IN_PROVIDER, prov);
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(prov);
        info.setLoggedInSecurity(sec);
        LoggedInInfo.setLoggedInInfoIntoSession(existingSession, info);

        when(securityInfoManager.hasPrivilege(info, OneIdPrivileges.USE, "r", null)).thenReturn(true);

        OneIdAccountLink link = activeLink(101, "999998", profile.getIssuer(), "sub-clinician-1");
        when(linkDao.findByDeploymentAndSecurityNo(config.getDeploymentId(), 101)).thenReturn(Optional.of(link));
        // The gateway is on and the request named its organisation, and the service must say so
        // when it resolves: the token confirms the organisation.
        when(uaoService.resolveInitialUao(
                eq(profile), any(), eq("999998"), eq(OneIdUaoService.OrganisationChoice.TOKEN_CONFIRMS)))
                .thenReturn(new OneIdUaoService.ResolutionResult(
                        OneIdUaoService.ResolutionStatus.RESOLVED,
                        new OneIdUaoService.UaoOption("2.16.840.1:CLINIC-A", "Clinic A", "LOCAL", true),
                        List.of(),
                        null));

        final OneIdBrowserGrant[] persistedGrant = new OneIdBrowserGrant[1];
        doAnswer(inv -> {
            OneIdBrowserGrant g = inv.getArgument(0);
            g.setId(501L);
            persistedGrant[0] = g;
            return null;
        }).when(grantDao).persist(any(OneIdBrowserGrant.class));

        MockHttpServletResponse resp = new MockHttpServletResponse();
        OneIdVerifiedTokens tokens = sampleTokens(profile.getIssuer(), "sub-clinician-1");

        OneIdStepUpService.StepUpCompletionOutcome outcome =
                stepUpService.completeStepUp(req, resp, config, profile, tokens, true, CLIENT_ADDRESS);

        assertThat(outcome.success()).isTrue();
        assertThat(req.getSession(false)).isSameAs(existingSession);
        assertThat(req.getSession(false).getId()).isEqualTo(originalSessionId);
        String setCookie = resp.getHeader("Set-Cookie");
        assertThat(setCookie).contains("CARLOS_ONEID_ASSURANCE_").contains("SameSite=Lax");
        assertThat(persistedGrant[0].getEncryptedAccessToken()).startsWith("{ONEID1}");

        // Verify dual proof: fails WITHOUT assurance cookie, succeeds WITH matching assurance cookie.
        when(grantDao.findByGrantHandleSha256(persistedGrant[0].getGrantHandleSha256()))
                .thenReturn(Optional.of(persistedGrant[0]));
        assertThat(stepUpService.verifyDualProofGrant(req, config, profile, false)).isEmpty();

        String cookieVal = setCookie.substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
        String cookieName = setCookie.substring(0, setCookie.indexOf('='));
        req.setCookies(new Cookie(cookieName, cookieVal));
        Optional<OneIdStepUpService.VerifiedStepUpGrant> verified =
                stepUpService.verifyDualProofGrant(req, config, profile, false);
        assertThat(verified).isPresent();
        assertThat(verified.get().freshAuthVerified()).isFalse();

        // When authTimeTrusted == false, requests demanding fresh auth MUST be denied.
        assertThat(stepUpService.verifyDualProofGrant(req, config, profile, true)).isEmpty();

        // Mismatched clinician's ONE ID MUST be rejected WITHOUT disturbing the existing local session.
        OneIdVerifiedTokens wrongClinicianTokens = sampleTokens(profile.getIssuer(), "sub-other-clinician");
        OneIdStepUpService.StepUpCompletionOutcome mismatch =
                stepUpService.completeStepUp(req, new MockHttpServletResponse(), config, profile,
                        wrongClinicianTokens, true, CLIENT_ADDRESS);
        assertThat(mismatch.success()).isFalse();
        assertThat(mismatch.reasonCode()).isEqualTo("SUBJECT_MISMATCH");
        assertThat(existingSession.isInvalid()).isFalse();
        assertThat(existingSession.getAttribute("user")).isEqualTo("999998");
    }

    @Test
    @DisplayName("should stage Direct ONE ID pre-auth session with NO user attribute and enforce expired/inactive/5-attempt lockout parity")
    void shouldEnforceDirectLoginParity_forUnlinkedExpiredInactiveAndFiveAttemptLockout() {
        OneIdRateLimiter rateLimiter = new OneIdRateLimiter();
        OneIdDirectLoginService directService = new OneIdDirectLoginService(
                linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService, uaoService, rateLimiter,
                auditService, securityDao, providerDao, secUserRoleDao, securityManager,
                securityInfoManager, mfaManager, completionService, revocationService,
                (p, a, c, cid, ip, d) -> { }, CLOCK);

        OneIdProfileConfig config = activeConfig(true, false, false);
        OneIdRegistrationProfile profile = sampleProfile();
        OneIdVerifiedTokens tokens = sampleTokens(profile.getIssuer(), "sub-direct-1");

        // 1. Unlinked subject denied cleanly (never auto-created).
        when(linkDao.findByDeploymentAndIdentity(any(), any(), any())).thenReturn(Optional.empty());
        OneIdDirectLoginService.DirectLoginOutcome unlinked = directService.stageDirectLoginChallenge(
                new MockHttpServletRequest(), config, profile, tokens, CLIENT_ADDRESS);
        assertThat(unlinked.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
        assertThat(unlinked.reasonCode()).isEqualTo("ACCOUNT_NOT_LINKED");

        // 2. Expired local account denied.
        OneIdAccountLink link = activeLink(202, "999998", profile.getIssuer(), "sub-direct-1");
        Security expiredSec = activeSecurity(202, "999998");
        expiredSec.setBExpireset(1);
        expiredSec.setDateExpiredate(Date.from(NOW.minusSeconds(3600)));
        when(linkDao.findByDeploymentAndIdentity(any(), any(), any())).thenReturn(Optional.of(link));
        when(securityDao.find(202)).thenReturn(expiredSec);
        OneIdDirectLoginService.DirectLoginOutcome expiredOut = directService.stageDirectLoginChallenge(
                new MockHttpServletRequest(), config, profile, tokens, CLIENT_ADDRESS);
        assertThat(expiredOut.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
        assertThat(expiredOut.reasonCode()).isEqualTo("ACCOUNT_EXPIRED");

        // 3. Valid MFA-enrolled account stages 300s pre-auth session with NO "user" attribute,
        // enforces AUA acceptance when enabled, and enforces exact 5-attempt MFA lockout.
        Security validSec = activeSecurity(202, "999998");
        validSec.setUsingMfa(Boolean.TRUE);
        Provider prov = activeProvider("999998");
        SecUserRole role = new SecUserRole();
        role.setRoleName("doctor");
        when(securityDao.find(202)).thenReturn(validSec);
        when(providerDao.getProvider("999998")).thenReturn(prov);
        when(secUserRoleDao.getUserRoles("999998")).thenReturn(List.of(role));
        when(securityInfoManager.hasPrivilegeReadOnly(any(), eq(OneIdPrivileges.USE), eq("r"), eq(null)))
                .thenReturn(true);
        when(linkDao.findByDeploymentAndSecurityNo(config.getDeploymentId(), 202)).thenReturn(Optional.of(link));
        // The gateway is off in this configuration.
        when(uaoService.resolveInitialUao(
                eq(profile), any(), eq("999998"), eq(OneIdUaoService.OrganisationChoice.REGISTERED_SOURCE)))
                .thenReturn(new OneIdUaoService.ResolutionResult(
                        OneIdUaoService.ResolutionStatus.RESOLVED,
                        new OneIdUaoService.UaoOption("2.16.840.1:CLINIC-A", "Clinic A", "LOCAL", true),
                        List.of(), null));
        try {
            when(mfaManager.getMfaSecret(validSec)).thenReturn("JBSWY3DPEHPK3PXP");
        } catch (Exception e) {
            throw new AssertionError(e);
        }

        final OneIdBrowserGrant[] stagedGrant = new OneIdBrowserGrant[1];
        doAnswer(inv -> {
            OneIdBrowserGrant g = inv.getArgument(0);
            g.setId(601L);
            stagedGrant[0] = g;
            return null;
        }).when(grantDao).persist(any(OneIdBrowserGrant.class));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
        OneIdDirectLoginService.DirectLoginOutcome staged = directService.stageDirectLoginChallenge(
                req, config, profile, tokens, "198.51.100.42");

        assertThat(staged.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.CHALLENGE_REQUIRED);
        HttpSession preAuth = req.getSession(false);
        assertThat(preAuth).isNotNull();
        assertThat(preAuth.getMaxInactiveInterval()).isEqualTo(300);
        assertThat(preAuth.getAttribute("user")).isNull();
        assertThat(preAuth.getAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE)).isNotNull();

        when(grantDao.findByGrantHandleSha256(stagedGrant[0].getGrantHandleSha256()))
                .thenReturn(Optional.of(stagedGrant[0]));

        // Verify AUA acceptance parity when AUA is active.
        OneIdDirectLoginService auaDirectService = new OneIdDirectLoginService(
                linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService, uaoService, rateLimiter,
                auditService, securityDao, providerDao, secUserRoleDao, securityManager,
                securityInfoManager, mfaManager, completionService, revocationService,
                (p, a, c, cid, ip, d) -> { }, () -> true, CLOCK);
        try (MockedStatic<MfaManager> mfaStatic = mockStatic(MfaManager.class)) {
            mfaStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            mfaStatic.when(MfaManager::isOscarLegacyPinEnabled).thenReturn(false);

            OneIdDirectLoginService.DirectLoginOutcome auaUnchecked = submitProof(auaDirectService,
                    req, new MockHttpServletResponse(), config, profile,
                    new OneIdDirectLoginService.ChallengeSubmission(
                            null, null, null, null, "000000", false, false, null),
                    "198.51.100.42");
            assertThat(auaUnchecked.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.RETRYABLE_PROOF_ERROR);
            assertThat(auaUnchecked.reasonCode()).isEqualTo("AUA_REQUIRED");

            for (int attempt = 1; attempt <= 4; attempt++) {
                OneIdDirectLoginService.DirectLoginOutcome retry = submitProof(directService,
                        req, new MockHttpServletResponse(), config, profile,
                        new OneIdDirectLoginService.ChallengeSubmission(
                                null, null, null, null, "000000", true, false, null),
                        "198.51.100.42");
                assertThat(retry.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.RETRYABLE_PROOF_ERROR);
                assertThat(retry.reasonCode()).isEqualTo("INVALID_MFA_CODE");
            }
            // 5th wrong MFA attempt locks out and revokes the staged grant + queues token cleanup.
            OneIdDirectLoginService.DirectLoginOutcome lockedOut = submitProof(directService,
                    req, new MockHttpServletResponse(), config, profile,
                    new OneIdDirectLoginService.ChallengeSubmission(
                            null, null, null, null, "000000", true, false, null),
                    "198.51.100.42");
            assertThat(lockedOut.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
            assertThat(lockedOut.reasonCode()).isEqualTo("PROOF_ATTEMPTS_EXCEEDED");
            assertThat(stagedGrant[0].getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
            verify(cleanupQueueDao).transitionHeldToPendingByGrantId(601L, NOW);
        }
    }

    @Test
    @DisplayName("should reject GET with mutation-intent parameters on conditional Slice D actions")
    void shouldRejectGetWithMutationIntentParams_onConditionalSliceDActions() throws Exception {
        MockHttpServletRequest linkReq = new MockHttpServletRequest("GET", "/carlos/oneId/linkConfirm");
        linkReq.setParameter("decision", "confirm");
        MockHttpServletResponse linkResp = new MockHttpServletResponse();

        MockHttpServletRequest challengeReq = new MockHttpServletRequest("GET", "/carlos/oneId/directChallenge");
        challengeReq.setParameter("mfaCode", "123456");
        MockHttpServletResponse challengeResp = new MockHttpServletResponse();

        MockHttpServletRequest uaoReq = new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect");
        uaoReq.setParameter("selectedUaoUpi", "2.16.840.1:CLINIC-A");
        MockHttpServletResponse uaoResp = new MockHttpServletResponse();

        try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
            sac.when(CurrentRequest::getRequest).thenReturn(linkReq);
            sac.when(CurrentRequest::getResponse).thenReturn(linkResp);
            newController(OneIdLinkConfirmController.class).execute();
            assertThat(linkResp.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);

            sac.when(CurrentRequest::getRequest).thenReturn(challengeReq);
            sac.when(CurrentRequest::getResponse).thenReturn(challengeResp);
            newController(OneIdDirectChallengeController.class).execute();
            assertThat(challengeResp.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);

            sac.when(CurrentRequest::getRequest).thenReturn(uaoReq);
            sac.when(CurrentRequest::getResponse).thenReturn(uaoResp);
            newController(OneIdUaoSelectController.class).execute();
            assertThat(uaoResp.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }
    }

    @Test
    @DisplayName("should fail closed when authTimeTrusted has empty ACR/AMR policy and preserve comma-bearing AMR boundaries via JSON")
    void shouldEnforceAssurancePolicyAndJsonAmrBoundaries_whenEvaluatingFreshAuthEvidence() {
        OneIdRegistrationProfile emptyPolicy = sampleProfile();
        emptyPolicy.setAuthTimeTrusted(true);
        emptyPolicy.setPermittedAcrValues(List.of());
        emptyPolicy.setPermittedAmrValues(List.of());

        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setBrokerAuthTime(NOW.minusSeconds(30));
        grant.setAcrValue("urn:ontario:loa3");
        grant.setAmrValues(OneIdStepUpService.serializeAmrValues(List.of("hwk")));

        // Empty ACR & AMR lists MUST fail closed even when authTimeTrusted=true.
        assertThat(OneIdStepUpService.evaluateFreshAuthEvidence(emptyPolicy, grant, NOW)).isFalse();

        // Single AMR containing comma must NOT be split into separate entries matching "hwk".
        OneIdRegistrationProfile amrPolicy = sampleProfile();
        amrPolicy.setAuthTimeTrusted(true);
        amrPolicy.setPermittedAmrValues(List.of("hwk"));
        grant.setAmrValues(OneIdStepUpService.serializeAmrValues(List.of("weak,hwk")));
        assertThat(OneIdStepUpService.evaluateFreshAuthEvidence(amrPolicy, grant, NOW)).isFalse();

        // Exact AMR match passes.
        grant.setAmrValues(OneIdStepUpService.serializeAmrValues(List.of("pwd", "hwk")));
        assertThat(OneIdStepUpService.evaluateFreshAuthEvidence(amrPolicy, grant, NOW)).isTrue();
    }

    @Test
    @DisplayName("should verify the Direct grant on its own when the session also holds a step-up grant that has ended")
    void shouldVerifyDirectGrantAlone_whenSessionAlsoHoldsEndedStepUpGrant() {
        OneIdProfileConfig config = activeConfig(true, true, false);
        OneIdRegistrationProfile profile = sampleProfile();
        OneIdStepUpService stepUpService = new OneIdStepUpService(
                linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService,
                uaoService, cipher, auditService, securityInfoManager, CLOCK);

        String directHandle = "direct-handle-live";
        String directSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(directHandle));
        OneIdBrowserGrant directGrant = new OneIdBrowserGrant();
        directGrant.setId(811L);
        directGrant.setDeploymentId(config.getDeploymentId());
        directGrant.setGrantHandleSha256(directSha);
        directGrant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        directGrant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        directGrant.setSecurityNo(101);
        directGrant.setExpectedProviderNo("999998");
        directGrant.setLinkGeneration(2L);
        directGrant.setAccountGeneration(2L);
        directGrant.setProfileGeneration(1L);
        directGrant.setModeGeneration(config.getDirectModeGeneration());
        directGrant.setIdleExpiresAt(NOW.plusSeconds(600));
        directGrant.setAbsoluteExpiresAt(NOW.plusSeconds(3600));
        directGrant.setBrokerExpiresAt(NOW.plusSeconds(1800));
        when(grantDao.findByGrantHandleSha256(directSha)).thenReturn(Optional.of(directGrant));

        String stepUpHandle = "stepup-handle-ended";
        String stepUpSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(stepUpHandle));
        OneIdBrowserGrant endedStepUp = new OneIdBrowserGrant();
        endedStepUp.setId(812L);
        endedStepUp.setDeploymentId(config.getDeploymentId());
        endedStepUp.setGrantHandleSha256(stepUpSha);
        endedStepUp.setFlowMode(OneIdStepUpService.FLOW_MODE_STEP_UP);
        endedStepUp.setStatus("REVOKED");
        when(grantDao.findByGrantHandleSha256(stepUpSha)).thenReturn(Optional.of(endedStepUp));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        session.setAttribute(SessionConstants.LOGGED_IN_SECURITY, activeSecurity(101, "999998"));
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, directHandle);
        session.setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, stepUpHandle);
        req.setSession(session);

        OneIdAccountLink link = activeLink(101, "999998", profile.getIssuer(), "sub-1");
        link.setLinkGeneration(2L);
        when(linkDao.findByDeploymentAndSecurityNo(config.getDeploymentId(), 101)).thenReturn(Optional.of(link));
        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setSecurityNo(101);
        epoch.setAccountGeneration(2L);
        when(epochDao.findBySecurityNo(101)).thenReturn(Optional.of(epoch));

        // The step-up handle is looked at first and its grant has ended: nothing is verified.
        assertThat(stepUpService.verifyDualProofGrant(req, config, profile, false)).isEmpty();
        // The Direct grant, asked for by itself, passes the same checks.
        Optional<OneIdStepUpService.VerifiedStepUpGrant> direct =
                stepUpService.verifyPrimaryGrant(req, config, profile, false);
        assertThat(direct).isPresent();
        assertThat(direct.get().grant()).isSameAs(directGrant);

        // The same checks: a Direct grant past a limit, or of another account generation, is refused.
        directGrant.setBrokerExpiresAt(NOW);
        assertThat(stepUpService.verifyPrimaryGrant(req, config, profile, false)).isEmpty();
        directGrant.setBrokerExpiresAt(NOW.plusSeconds(1800));
        epoch.setAccountGeneration(3L);
        assertThat(stepUpService.verifyPrimaryGrant(req, config, profile, false)).isEmpty();
        epoch.setAccountGeneration(2L);

        // A password session has no Direct grant to fall back to.
        session.removeAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
        assertThat(stepUpService.verifyPrimaryGrant(req, config, profile, false)).isEmpty();
        assertThat(stepUpService.verifyPrimaryGrant(null, config, profile, false)).isEmpty();
    }

    @Test
    @DisplayName("should say a grant is inside its limits only before its idle, absolute and ONE ID session limits")
    void shouldSayGrantIsInsideLimits_onlyBeforeEveryLimit() {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        assertThat(OneIdStepUpService.isInsideLimits(null, NOW)).isFalse();
        assertThat(OneIdStepUpService.isInsideLimits(grant, NOW)).isFalse();

        grant.setIdleExpiresAt(NOW.plusSeconds(1));
        grant.setAbsoluteExpiresAt(NOW.plusSeconds(1));
        assertThat(OneIdStepUpService.isInsideLimits(grant, NOW)).isTrue();
        assertThat(OneIdStepUpService.isInsideLimits(grant, null)).isFalse();

        grant.setBrokerExpiresAt(NOW);
        assertThat(OneIdStepUpService.isInsideLimits(grant, NOW)).isFalse();
        grant.setBrokerExpiresAt(NOW.plusSeconds(1));
        grant.setIdleExpiresAt(NOW);
        assertThat(OneIdStepUpService.isInsideLimits(grant, NOW)).isFalse();
        grant.setIdleExpiresAt(NOW.plusSeconds(1));
        grant.setAbsoluteExpiresAt(NOW);
        assertThat(OneIdStepUpService.isInsideLimits(grant, NOW)).isFalse();
    }

    @Test
    @DisplayName("should reject verifyDualProofGrant when link or security epoch changed and reject completeAfterUaoSelection after unlink")
    void shouldRejectStaleGrant_whenAccountUnlinkedOrEpochAdvanced() {
        OneIdProfileConfig config = activeConfig(true, true, false);
        OneIdRegistrationProfile profile = sampleProfile();
        OneIdStepUpService stepUpService = new OneIdStepUpService(
                linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService,
                uaoService, cipher, auditService, securityInfoManager, CLOCK);

        String handle = "stepup-handle-valid";
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(handle));
        String cookieVal = OneIdAssuranceCookie.mintValue();
        String cookieSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(cookieVal));

        OneIdBrowserGrant stepUpGrant = new OneIdBrowserGrant();
        stepUpGrant.setId(801L);
        stepUpGrant.setDeploymentId(config.getDeploymentId());
        stepUpGrant.setGrantHandleSha256(handleSha);
        stepUpGrant.setAssuranceCookieSha256(cookieSha);
        stepUpGrant.setFlowMode(OneIdStepUpService.FLOW_MODE_STEP_UP);
        stepUpGrant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        stepUpGrant.setSecurityNo(101);
        stepUpGrant.setExpectedProviderNo("999998");
        stepUpGrant.setLinkGeneration(2L);
        stepUpGrant.setAccountGeneration(2L);
        stepUpGrant.setProfileGeneration(1L);
        stepUpGrant.setModeGeneration(config.getStepUpModeGeneration());
        stepUpGrant.setIdleExpiresAt(NOW.plusSeconds(600));
        stepUpGrant.setAbsoluteExpiresAt(NOW.plusSeconds(3600));
        stepUpGrant.setBrokerExpiresAt(NOW.plusSeconds(1800));
        when(grantDao.findByGrantHandleSha256(handleSha)).thenReturn(Optional.of(stepUpGrant));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect");
        MockHttpSession session = new MockHttpSession();
        Security sec = activeSecurity(101, "999998");
        session.setAttribute("user", "999998");
        session.setAttribute(SessionConstants.LOGGED_IN_SECURITY, sec);
        session.setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, handle);
        req.setSession(session);
        req.setCookies(new Cookie(OneIdAssuranceCookie.cookieName(DEPLOY_ID), cookieVal));

        // Missing link (unlinked) -> verifyDualProofGrant returns empty!
        when(linkDao.findByDeploymentAndSecurityNo(config.getDeploymentId(), 101)).thenReturn(Optional.empty());
        assertThat(stepUpService.verifyDualProofGrant(req, config, profile, false)).isEmpty();

        // Matching link but advanced security epoch -> verifyDualProofGrant returns empty!
        OneIdAccountLink link = activeLink(101, "999998", profile.getIssuer(), "sub-1");
        link.setLinkGeneration(2L);
        when(linkDao.findByDeploymentAndSecurityNo(config.getDeploymentId(), 101)).thenReturn(Optional.of(link));
        OneIdSecurityEpoch bumpedEpoch = new OneIdSecurityEpoch();
        bumpedEpoch.setSecurityNo(101);
        bumpedEpoch.setAccountGeneration(3L);
        when(epochDao.findBySecurityNo(101)).thenReturn(Optional.of(bumpedEpoch));
        assertThat(stepUpService.verifyDualProofGrant(req, config, profile, false)).isEmpty();

        // Matching link AND matching epoch -> verified!
        bumpedEpoch.setAccountGeneration(2L);
        assertThat(stepUpService.verifyDualProofGrant(req, config, profile, false)).isPresent();

        // Direct Login completeAfterUaoSelection MUST deny when account was unlinked during UAO picker!
        OneIdDirectLoginService directService = new OneIdDirectLoginService(
                linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService, uaoService, new OneIdRateLimiter(),
                auditService, securityDao, providerDao, secUserRoleDao, securityManager,
                securityInfoManager, mfaManager, completionService, revocationService,
                (p, a, c, cid, ip, d) -> { }, CLOCK);
        String directHandle = "pending-uao-handle";
        String directSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(directHandle));
        OneIdBrowserGrant pendingUao = new OneIdBrowserGrant();
        pendingUao.setId(802L);
        pendingUao.setDeploymentId(config.getDeploymentId());
        pendingUao.setGrantHandleSha256(directSha);
        pendingUao.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        pendingUao.setStatus(OneIdDirectLoginService.GRANT_STATUS_PENDING_UAO);
        pendingUao.setSecurityNo(101);
        pendingUao.setExpectedProviderNo("999998");
        pendingUao.setSelectedUaoUpi("2.16.840.1:CLINIC-A");
        pendingUao.setLinkGeneration(2L);
        pendingUao.setAccountGeneration(2L);
        pendingUao.setProfileGeneration(1L);
        pendingUao.setModeGeneration(config.getDirectModeGeneration());
        pendingUao.setIdleExpiresAt(NOW.plusSeconds(600));
        pendingUao.setAbsoluteExpiresAt(NOW.plusSeconds(3600));
        pendingUao.setBrokerExpiresAt(NOW.plusSeconds(1800));
        when(grantDao.findByGrantHandleSha256(directSha)).thenReturn(Optional.of(pendingUao));
        when(linkDao.findByDeploymentAndSecurityNo(config.getDeploymentId(), 101)).thenReturn(Optional.empty());

        MockHttpServletRequest uaoReq = new MockHttpServletRequest("POST", "/carlos/oneId/uaoSelect");
        MockHttpSession uaoSession = new MockHttpSession();
        uaoSession.setAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE, directHandle);
        // submitLocalProof records the revocation sequence its proof was checked under; with none
        // revoked since, only the unlink below can deny this completion.
        uaoSession.setAttribute(OneIdDirectLoginService.SESSION_DIRECT_AUTH_START_EPOCH, 0L);
        uaoReq.setSession(uaoSession);

        OneIdDirectLoginService.DirectLoginOutcome afterUnlink = directService.completeAfterUaoSelection(
                uaoReq, new MockHttpServletResponse(), config, false, null, CLIENT_ADDRESS);
        assertThat(afterUnlink.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
        assertThat(afterUnlink.reasonCode()).isEqualTo("LINK_CHANGED");
        assertThat(pendingUao.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
    }

    @Test
    @DisplayName("should suppress legacy PIN when MFA is enabled and support in-flow MFA QR enrollment in Direct Login")
    void shouldSuppressPinWhenMfaEnabled_andSupportDirectLoginMfaQrEnrollment() throws Exception {
        Security mfaAndPinSec = activeSecurity(303, "999997");
        mfaAndPinSec.setUsingMfa(Boolean.TRUE);
        mfaAndPinSec.setBLocallockset(1);
        mfaAndPinSec.setBRemotelockset(1);

        try (MockedStatic<MfaManager> mfaStatic = mockStatic(MfaManager.class)) {
            mfaStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            mfaStatic.when(MfaManager::isOscarLegacyPinEnabled).thenReturn(true);
            mfaStatic.when(MfaManager::generateMfaSecret).thenReturn("JBSWY3DPEHPK3PXP");

            // Native parity: when MFA is enabled on account, requiresPin MUST return false!
            assertThat(NativeLocalAuthBridge.requiresPin(mfaAndPinSec, CLIENT_ADDRESS)).isFalse();

            // Unenrolled MFA account renders QR image in inspectPendingChallenge and persists secret on valid OTP.
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdRegistrationProfile profile = sampleProfile();
            OneIdAccountLink link = activeLink(303, "999997", profile.getIssuer(), "sub-enroll");
            Provider prov = activeProvider("999997");
            SecUserRole role = new SecUserRole();
            role.setRoleName("doctor");
            when(securityDao.find(303)).thenReturn(mfaAndPinSec);
            when(providerDao.getProvider("999997")).thenReturn(prov);
            when(secUserRoleDao.getUserRoles("999997")).thenReturn(List.of(role));
            when(securityInfoManager.hasPrivilegeReadOnly(any(), eq(OneIdPrivileges.USE), eq("r"), eq(null)))
                    .thenReturn(true);
            when(linkDao.findByDeploymentAndSecurityNo(config.getDeploymentId(), 303)).thenReturn(Optional.of(link));
            when(mfaManager.getMfaSecret(mfaAndPinSec)).thenReturn(null);
            when(mfaManager.getQRCodeImageData(303, "JBSWY3DPEHPK3PXP")).thenReturn("data:image/png;base64,QRDATA");
            when(securityManager.matchesPassword(CURRENT_PASSWORD, mfaAndPinSec.getPassword())).thenReturn(true);

            String handle = "enroll-handle";
            String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(handle));
            OneIdBrowserGrant pendingGrant = new OneIdBrowserGrant();
            pendingGrant.setId(803L);
            pendingGrant.setDeploymentId(config.getDeploymentId());
            pendingGrant.setGrantHandleSha256(handleSha);
            pendingGrant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
            pendingGrant.setStatus(OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF);
            pendingGrant.setSecurityNo(303);
            pendingGrant.setExpectedProviderNo("999997");
            pendingGrant.setLinkGeneration(1L);
            pendingGrant.setAccountGeneration(1L);
            pendingGrant.setProfileGeneration(1L);
            pendingGrant.setModeGeneration(config.getDirectModeGeneration());
            pendingGrant.setIdleExpiresAt(NOW.plusSeconds(600));
            pendingGrant.setAbsoluteExpiresAt(NOW.plusSeconds(3600));
            pendingGrant.setBrokerExpiresAt(NOW.plusSeconds(1800));
            when(grantDao.findByGrantHandleSha256(handleSha)).thenReturn(Optional.of(pendingGrant));
            when(grantDao.transitionStatusConditionally(
                    803L, OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF,
                    OneIdDirectLoginService.GRANT_STATUS_PENDING_UAO, NOW))
                    .thenReturn(1);

            OneIdDirectLoginService directService = new OneIdDirectLoginService(
                    linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService, uaoService, new OneIdRateLimiter(),
                    auditService, securityDao, providerDao, secUserRoleDao, securityManager,
                    securityInfoManager, mfaManager, completionService, revocationService,
                    (p, a, c, cid, ip, d) -> { }, CLOCK);

            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/directChallenge");
            MockHttpSession preAuthSession = new MockHttpSession();
            preAuthSession.setAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE, handle);
            req.setSession(preAuthSession);

            OneIdDirectLoginService.ChallengeViewState view =
                    directService.inspectPendingChallenge(req, config, profile, CLIENT_ADDRESS);
            assertThat(view.valid()).isTrue();
            assertThat(view.requiresMfaEnrollment()).isTrue();
            assertThat(view.mfaQrImageData()).isEqualTo("data:image/png;base64,QRDATA");
            assertThat(preAuthSession.getAttribute(OneIdDirectLoginService.SESSION_PENDING_MFA_ENROLL_SECRET))
                    .isEqualTo("JBSWY3DPEHPK3PXP");

            String validOtp = computeTestTotp("JBSWY3DPEHPK3PXP", NOW);
            OneIdDirectLoginService.DirectLoginOutcome enrolled = submitProof(directService,
                    req, new MockHttpServletResponse(), config, profile,
                    new OneIdDirectLoginService.ChallengeSubmission(
                            CURRENT_PASSWORD, null, null, null, validOtp, true, false, null),
                    CLIENT_ADDRESS);
            assertThat(enrolled.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.UAO_PICKER_REQUIRED);
            verify(mfaManager).saveMfaSecret(any(LoggedInInfo.class), eq(mfaAndPinSec), eq("JBSWY3DPEHPK3PXP"));
            assertThat(preAuthSession.getAttribute(OneIdDirectLoginService.SESSION_PENDING_MFA_ENROLL_SECRET)).isNull();
        }
    }

    @Test
    @DisplayName("should still require local password for first-time MFA enrollment even with fresh phishing-resistant auth")
    void shouldRequireLocalPasswordForMfaEnrollment_evenWithFreshPhishingResistantAuth() throws Exception {
        try (MockedStatic<MfaManager> mfaStatic = mfaEnrollmentPolicy()) {
            mfaStatic.when(MfaManager::generateMfaSecret).thenReturn(ENROLL_SECRET_A);
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdRegistrationProfile profile = sampleProfile();
            profile.setAuthTimeTrusted(true);
            profile.setPermittedAmrValues(List.of("hwk"));

            OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            Security security = securityDao.find(404);
            security.setUsingMfa(Boolean.TRUE);
            grant.setBrokerAuthTime(NOW.minusSeconds(10));
            grant.setAmrValues(OneIdStepUpService.serializeAmrValues(List.of("hwk")));
            when(mfaManager.getQRCodeImageData(404, ENROLL_SECRET_A)).thenReturn("data:image/png;base64,QRDATA");

            OneIdDirectLoginService directService = revocationAwareService();
            MockHttpServletRequest req = preAuthRequest("revoked-handle");
            OneIdDirectLoginService.ChallengeViewState view =
                    directService.inspectPendingChallenge(req, config, profile, CLIENT_ADDRESS);
            assertThat(view.valid()).isTrue();
            assertThat(view.requiresMfaEnrollment()).isTrue();
            assertThat(view.requiresLocalPassword()).isTrue();

            String validOtp = computeTestTotp(ENROLL_SECRET_A, NOW);
            OneIdDirectLoginService.DirectLoginOutcome withoutPassword = submitProof(directService,
                    req, new MockHttpServletResponse(), config, profile,
                    new OneIdDirectLoginService.ChallengeSubmission(
                            null, null, null, null, validOtp, true, false, null),
                    CLIENT_ADDRESS);
            assertThat(withoutPassword.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.RETRYABLE_PROOF_ERROR);
            assertThat(withoutPassword.reasonCode()).isEqualTo("INVALID_LOCAL_PASSWORD");
            verify(mfaManager, never()).saveMfaSecret(any(), any(), any());
        }
    }

    @Test
    @DisplayName("should refuse the session without activating it when the login was revoked after the local proof began")
    void shouldRefuseDirectSignIn_whenTheLoginWasRevokedBeforeActivation() {
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);
            when(revocationService.wasRevokedSince(404, "999996", 41L)).thenReturn(true);

            OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(),
                    preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config, sampleProfile(),
                    passwordProof(), CLIENT_ADDRESS);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
            assertThat(outcome.reasonCode()).isEqualTo("REAUTH_REQUIRED");
            assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
            verify(completionService, never()).completePrimarySession(any());
            verify(auditService).record(eq(DEPLOY_ID), eq("ONEID_DIRECT_LOGIN_REVOKED"), eq("DENIED"),
                    eq("REAUTH_REQUIRED"), eq(404), any(), eq(905L), eq(CLIENT_ADDRESS), any(), any());
        }
    }

    @Test
    @DisplayName("should ask for a new ONE ID sign-in when the local proof comes ten minutes after it")
    void shouldRefuseTheLocalProof_whenTheSignInIsTenMinutesOld() {
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            grant.setCreatedAt(NOW.minusSeconds(600));

            OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(),
                    preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config, sampleProfile(),
                    passwordProof(), CLIENT_ADDRESS);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
            verify(completionService, never()).completePrimarySession(any());
        }
    }

    @Test
    @DisplayName("should start the CARLOS inactivity limit when the session opens, not when ONE ID answered")
    void shouldStartTheIdleLimit_whenTheSessionOpens() {
        CarlosProperties properties = spy(CarlosProperties.getInstance());
        doReturn("45").when(properties).getProperty("INACTIVITY_LIMIT_MINS");
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy();
             MockedStatic<CarlosProperties> carlosProperties = mockStatic(CarlosProperties.class)) {
            carlosProperties.when(CarlosProperties::getInstance).thenReturn(properties);
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            grant.setCreatedAt(NOW.minusSeconds(300));
            when(grantDao.transitionStatusConditionally(eq(905L), any(), any(), any())).thenReturn(1);
            when(completionService.completePrimarySession(any())).thenAnswer(invocation -> {
                PrimarySessionCompletionRequest request = invocation.getArgument(0);
                request.getOneIdGrantCommitCallback().commitGrant(false, null);
                return PrimarySessionCompletionOutcome.missingProvider();
            });

            submitProof(revocationAwareService(),
                    preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config, sampleProfile(),
                    passwordProof(), CLIENT_ADDRESS);

            assertThat(grant.getIdleExpiresAt()).isEqualTo(NOW.plusSeconds(45 * 60));

            // Never past the end of the session itself.
            grant.setStatus(OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF);
            grant.setAbsoluteExpiresAt(NOW.plusSeconds(60));
            submitProof(revocationAwareService(),
                    preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config, sampleProfile(),
                    passwordProof(), CLIENT_ADDRESS);
            assertThat(grant.getIdleExpiresAt()).isEqualTo(NOW.plusSeconds(60));
        }
    }

    @Test
    @DisplayName("should hand session completion the revocation check and deny a sign-in it reports revoked")
    void shouldDenyDirectSignIn_whenCompletionReportsARevocationDuringActivation() {
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);
            when(completionService.completePrimarySession(any()))
                    .thenReturn(PrimarySessionCompletionOutcome.revoked());

            OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(),
                    preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config, sampleProfile(),
                    passwordProof(), CLIENT_ADDRESS);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
            assertThat(outcome.reasonCode()).isEqualTo("REAUTH_REQUIRED");
            ArgumentCaptor<PrimarySessionCompletionRequest> sent =
                    ArgumentCaptor.forClass(PrimarySessionCompletionRequest.class);
            verify(completionService).completePrimarySession(sent.capture());
            BooleanSupplier check = sent.getValue().getRevokedSinceAuthentication();
            assertThat(check).isNotNull();
            assertThat(check.getAsBoolean()).isFalse();
            when(revocationService.wasRevokedSince(404, "999996", 41L)).thenReturn(true);
            assertThat(check.getAsBoolean()).isTrue();
        }
    }

    @Test
    @DisplayName("should judge a sign-in finished at the UAO picker by the revocation sequence its proof was checked under")
    void shouldUseTheProofRevocationSequence_whenSignInCompletesAfterTheUaoPicker() {
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdBrowserGrant grant = stageRevocationFixture(config, null);
            when(grantDao.transitionStatusConditionally(905L, OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF,
                    OneIdDirectLoginService.GRANT_STATUS_PENDING_UAO, NOW)).thenReturn(1);
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);
            OneIdDirectLoginService service = revocationAwareService();
            MockHttpServletRequest proofRequest = preAuthRequest("revoked-handle");

            OneIdDirectLoginService.DirectLoginOutcome picker = submitProof(service,
                    proofRequest, new MockHttpServletResponse(), config, sampleProfile(), passwordProof(), CLIENT_ADDRESS);
            assertThat(picker.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.UAO_PICKER_REQUIRED);
            assertThat(proofRequest.getSession().getAttribute(OneIdDirectLoginService.SESSION_DIRECT_AUTH_START_EPOCH))
                    .isEqualTo(41L);

            // The login is revoked while the picker is open; later revocations of others move the sequence on.
            grant.setSelectedUaoUpi("2.16.840.1:CLINIC-A");
            when(revocationService.currentRevocationEpoch()).thenReturn(57L);
            when(revocationService.wasRevokedSince(404, "999996", 41L)).thenReturn(true);
            MockHttpServletRequest pickerRequest = new MockHttpServletRequest("POST", "/carlos/oneId/uaoSelect");
            pickerRequest.setSession(proofRequest.getSession());

            OneIdDirectLoginService.DirectLoginOutcome finished = service.completeAfterUaoSelection(
                    pickerRequest, new MockHttpServletResponse(), config, false, null, CLIENT_ADDRESS);

            assertThat(finished.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
            assertThat(finished.reasonCode()).isEqualTo("REAUTH_REQUIRED");
            verify(completionService, never()).completePrimarySession(any());
        }
    }

    @Test
    @DisplayName("should ask for a new sign-in after the UAO picker when the proof's revocation sequence is missing")
    void shouldRequireANewSignIn_whenTheUaoPickerSessionHasNoProofSequence() {
        OneIdProfileConfig config = activeConfig(true, false, false);
        OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
        grant.setStatus(OneIdDirectLoginService.GRANT_STATUS_PENDING_UAO);

        OneIdDirectLoginService.DirectLoginOutcome outcome = revocationAwareService().completeAfterUaoSelection(
                preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config, false, null, CLIENT_ADDRESS);

        assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
        assertThat(outcome.reasonCode()).isEqualTo("REAUTH_REQUIRED");
        assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
        verify(completionService, never()).completePrimarySession(any());
    }

    @Test
    @DisplayName("should write the strict sign-in audit only through completion's activation recorder, never on a revoked sign-in")
    void shouldWriteSignInAuditOnlyAfterRevocationCheck_whenDirectSignInActivates() {
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);
            when(grantDao.transitionStatusConditionally(905L, OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF,
                    PrimarySessionCompletionService.GRANT_STATUS_ACTIVE, NOW)).thenReturn(1);
            when(completionService.completePrimarySession(any()))
                    .thenReturn(PrimarySessionCompletionOutcome.revoked());
            List<String> strictRows = new ArrayList<>();

            OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(
                    (p, a, c, cid, ip, d) -> strictRows.add(String.join("|", p, a, c, cid, ip, d))),
                    preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config,
                    sampleProfile(), passwordProof(), CLIENT_ADDRESS);

            assertThat(outcome.reasonCode()).isEqualTo("REAUTH_REQUIRED");
            assertThat(strictRows).isEmpty();
            ArgumentCaptor<PrimarySessionCompletionRequest> sent =
                    ArgumentCaptor.forClass(PrimarySessionCompletionRequest.class);
            verify(completionService).completePrimarySession(sent.capture());
            // Committing the grant writes no audit row; the activation recorder writes it.
            sent.getValue().getOneIdGrantCommitCallback().commitGrant(false, 7);
            assertThat(strictRows).isEmpty();
            sent.getValue().getOneIdActivationAuditRecorder().run();
            assertThat(strictRows).containsExactly(
                    "999996|oneid_direct_login|oneid|905|127.0.0.1|grantId=905,facilityId=7");
        }
    }

    @Test
    @DisplayName("should save a forced reset through the revocation service and end the sign-in for a fresh one")
    void shouldSaveForcedResetAndEndSignIn_whenEveryProofPasses() {
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            Security security = forcedResetSecurity();
            String version = SecurityEditVersion.forPasswordReset(security);
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);
            when(securityManager.encodePassword(NEW_PASSWORD)).thenReturn("$2a$10$newhash");
            when(revocationService.resetPasswordAndRevoke(404, version, "$2a$10$newhash")).thenReturn(true);
            MockHttpServletRequest request = preAuthRequest("revoked-handle");
            MockHttpSession preAuthSession = (MockHttpSession) request.getSession();

            OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(),
                    request, new MockHttpServletResponse(), config, sampleProfile(), resetProof(NEW_PASSWORD),
                    CLIENT_ADDRESS);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.PASSWORD_UPDATED);
            assertThat(outcome.reasonCode()).isEqualTo("PASSWORD_UPDATED");
            verify(revocationService).resetPasswordAndRevoke(404, version, "$2a$10$newhash");
            // Nothing else changed the row in this transaction, so nothing needs writing out first.
            verify(securityDao, never()).flush();
            verify(securityDao, never()).merge(any());
            // The service never changes the login copy itself; only the conditional reset writes.
            assertThat(security.getPassword()).isEqualTo(STORED_PASSWORD);
            assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
            assertThat(preAuthSession.isInvalid()).isTrue();
            verify(completionService, never()).completePrimarySession(any());
            verify(auditService).recordInTransaction(eq(DEPLOY_ID), eq("ONEID_DIRECT_PASSWORD_RESET"), eq("SUCCESS"),
                    eq("PASSWORD_UPDATED"), eq(404), any(), eq(905L), eq(CLIENT_ADDRESS), any(), any());
        }
    }

    @Test
    @DisplayName("should save an MFA enrollment before the forced reset and bind the reset to the row it left")
    void shouldEnrollMfaBeforeTheForcedReset_whenTheChallengeAsksForBoth() throws Exception {
        try (MockedStatic<MfaManager> mfaStatic = mfaEnrollmentPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            Security security = forcedResetSecurity();
            security.setUsingMfa(Boolean.TRUE);
            String proofVersion = SecurityEditVersion.forPasswordReset(security);
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);
            when(securityManager.encodePassword(NEW_PASSWORD)).thenReturn("$2a$10$newhash");
            when(revocationService.resetPasswordAndRevoke(eq(404), any(), eq("$2a$10$newhash"))).thenReturn(true);
            // Enrollment stamps the locked row, which this transaction's copy of the login shares.
            org.mockito.Mockito.doAnswer(invocation -> {
                security.setLastUpdateDate(Date.from(NOW.plusMillis(1_640)));
                return null;
            }).when(mfaManager).saveMfaSecret(any(LoggedInInfo.class), eq(security), eq(ENROLL_SECRET_A));
            // Reading the row again brings back what the database kept of that time: whole seconds.
            when(securityDao.findForUpdate(404)).thenAnswer(invocation -> {
                security.setLastUpdateDate(Date.from(NOW.plusSeconds(1)));
                return security;
            });
            MockHttpServletRequest request = preAuthRequest("revoked-handle");
            request.getSession().setAttribute(OneIdDirectLoginService.SESSION_PENDING_MFA_ENROLL_SECRET, ENROLL_SECRET_A);

            OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(),
                    request, new MockHttpServletResponse(), config, sampleProfile(),
                    resetAndEnrollProof(NEW_PASSWORD, computeTestTotp(ENROLL_SECRET_A, NOW)), CLIENT_ADDRESS);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.PASSWORD_UPDATED);
            InOrder order = org.mockito.Mockito.inOrder(mfaManager, securityDao, revocationService);
            order.verify(mfaManager).saveMfaSecret(any(LoggedInInfo.class), eq(security), eq(ENROLL_SECRET_A));
            order.verify(securityDao).flush();
            ArgumentCaptor<String> resetVersion = ArgumentCaptor.forClass(String.class);
            order.verify(revocationService).resetPasswordAndRevoke(eq(404), resetVersion.capture(), eq("$2a$10$newhash"));
            // The reset is bound to the row as the enrollment left it, not to the proof-time row.
            security.setLastUpdateDate(Date.from(NOW.plusSeconds(1)));
            assertThat(resetVersion.getValue())
                    .isEqualTo(SecurityEditVersion.forPasswordReset(security))
                    .isNotEqualTo(proofVersion);
            assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
        }
    }

    @Test
    @DisplayName("should deny the sign-in and leave the password alone when its MFA enrollment is refused")
    void shouldLeaveThePasswordAlone_whenTheMfaEnrollmentIsRefused() throws Exception {
        try (MockedStatic<MfaManager> mfaStatic = mfaEnrollmentPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            Security security = forcedResetSecurity();
            security.setUsingMfa(Boolean.TRUE);
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);
            // Another window finished MFA setup for this login while this challenge was open.
            org.mockito.Mockito.doThrow(new IllegalStateException("Login already completed MFA enrollment"))
                    .when(mfaManager).saveMfaSecret(any(LoggedInInfo.class), eq(security), eq(ENROLL_SECRET_B));
            MockHttpServletRequest request = preAuthRequest("revoked-handle");
            request.getSession().setAttribute(OneIdDirectLoginService.SESSION_PENDING_MFA_ENROLL_SECRET, ENROLL_SECRET_B);

            OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(),
                    request, new MockHttpServletResponse(), config, sampleProfile(),
                    resetAndEnrollProof(NEW_PASSWORD, computeTestTotp(ENROLL_SECRET_B, NOW)), CLIENT_ADDRESS);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
            assertThat(outcome.reasonCode()).isEqualTo("MFA_ENROLLMENT_FAILED");
            verify(revocationService, never()).resetPasswordAndRevoke(any(), any(), any());
            verify(securityDao, never()).flush();
            assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
            verify(auditService).record(eq(DEPLOY_ID), eq("ONEID_DIRECT_MFA_ENROLLMENT_FAILED"), eq("DENIED"),
                    eq("MFA_ENROLLMENT_FAILED"), eq(404), any(), eq(905L), eq(CLIENT_ADDRESS), any(), any());
        }
    }

    @Test
    @DisplayName("should save nothing and deny the sign-in when the login changed after its forced reset was checked")
    void shouldDenyForcedReset_whenTheLoginChangedAfterItWasChecked() {
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            forcedResetSecurity();
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);
            when(securityManager.encodePassword(NEW_PASSWORD)).thenReturn("$2a$10$newhash");
            when(revocationService.resetPasswordAndRevoke(any(), any(), any())).thenReturn(false);

            OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(),
                    preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config, sampleProfile(),
                    resetProof(NEW_PASSWORD), CLIENT_ADDRESS);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
            assertThat(outcome.reasonCode()).isEqualTo("ACCOUNT_CHANGED");
            assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
            verify(securityDao, never()).flush();
            verify(completionService, never()).completePrimarySession(any());
            verify(auditService).record(eq(DEPLOY_ID), eq("ONEID_DIRECT_PASSWORD_RESET_STALE"), eq("DENIED"),
                    eq("ACCOUNT_CHANGED"), eq(404), any(), eq(905L), eq(CLIENT_ADDRESS), any(), any());
        }
    }

    @Test
    @DisplayName("should not give a new password to a login revoked while its forced reset was checked")
    void shouldRefuseForcedReset_whenTheLoginWasRevokedDuringTheProof() {
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            forcedResetSecurity();
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);
            when(revocationService.wasRevokedSince(404, "999996", 41L)).thenReturn(true);

            OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(),
                    preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config, sampleProfile(),
                    resetProof(NEW_PASSWORD), CLIENT_ADDRESS);

            assertThat(outcome.reasonCode()).isEqualTo("REAUTH_REQUIRED");
            verify(revocationService, never()).resetPasswordAndRevoke(any(), any(), any());
            verify(completionService, never()).completePrimarySession(any());
        }
    }

    @Test
    @DisplayName("should keep the challenge open and save nothing when the new password is not confirmed")
    void shouldKeepChallengeOpen_whenTheNewPasswordIsNotConfirmed() {
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            forcedResetSecurity();
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);

            OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(),
                    preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config, sampleProfile(),
                    new OneIdDirectLoginService.ChallengeSubmission(
                            CURRENT_PASSWORD, NEW_PASSWORD, NEW_PASSWORD + "x", null, null, true, false, null),
                    CLIENT_ADDRESS);

            assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.RETRYABLE_PROOF_ERROR);
            assertThat(outcome.reasonCode()).isEqualTo("PASSWORD_POLICY_VIOLATION");
            assertThat(grant.getStatus()).isEqualTo(OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF);
            verify(revocationService, never()).resetPasswordAndRevoke(any(), any(), any());
            verify(securityDao, never()).merge(any());
        }
    }

    @Test
    @DisplayName("should keep the challenge open and save nothing when the new password was used before")
    void shouldKeepChallengeOpen_whenTheNewPasswordWasUsedBefore() {
        try (MockedStatic<MfaManager> mfaStatic = passwordOnlyMfaPolicy()) {
            OneIdProfileConfig config = activeConfig(true, false, false);
            OneIdBrowserGrant grant = stageRevocationFixture(config, "2.16.840.1:CLINIC-A");
            forcedResetSecurity();
            when(revocationService.currentRevocationEpoch()).thenReturn(41L);
            when(securityManager.checkPasswordAgainstPrevious(NEW_PASSWORD, "999996")).thenReturn(true);
            // The current password again: the history check leaves that comparison to its callers.
            for (String refused : List.of(NEW_PASSWORD, CURRENT_PASSWORD)) {
                OneIdDirectLoginService.DirectLoginOutcome outcome = submitProof(revocationAwareService(),
                        preAuthRequest("revoked-handle"), new MockHttpServletResponse(), config, sampleProfile(),
                        resetProof(refused), CLIENT_ADDRESS);

                assertThat(outcome.status()).as(refused)
                        .isEqualTo(OneIdDirectLoginService.OutcomeStatus.RETRYABLE_PROOF_ERROR);
                assertThat(outcome.reasonCode()).isEqualTo("NEW_PASSWORD_USED_BEFORE");
            }
            assertThat(grant.getStatus()).isEqualTo(OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF);
            verify(revocationService, never()).resetPasswordAndRevoke(any(), any(), any());
        }
    }

    /** Marks the fixture login 404 for a forced password reset and returns it. */
    /** As the challenge page's action does it: reserve the check, submit the answer, release. */
    private static OneIdDirectLoginService.DirectLoginOutcome submitProof(
            OneIdDirectLoginService service, MockHttpServletRequest request, MockHttpServletResponse response,
            OneIdProfileConfig config, OneIdRegistrationProfile profile,
            OneIdDirectLoginService.ChallengeSubmission submission, String remoteIp) {
        try (OneIdLocalProofReservation reservation = service.reserveLocalProof(request, config, remoteIp)) {
            return service.submitLocalProof(request, response, config, profile, submission, remoteIp, reservation);
        }
    }

    private Security forcedResetSecurity() {
        Security security = securityDao.find(404);
        security.setForcePasswordReset(Boolean.TRUE);
        return security;
    }

    private static OneIdDirectLoginService.ChallengeSubmission resetProof(String newPassword) {
        return new OneIdDirectLoginService.ChallengeSubmission(
                CURRENT_PASSWORD, newPassword, newPassword, null, null, true, false, null);
    }

    private static OneIdDirectLoginService.ChallengeSubmission resetAndEnrollProof(String newPassword, String mfaCode) {
        return new OneIdDirectLoginService.ChallengeSubmission(
                CURRENT_PASSWORD, newPassword, newPassword, null, mfaCode, true, false, null);
    }

    /**
     * MFA on and not yet set up for the login, the legacy PIN off: a direct sign-in asks for a
     * first-time MFA enrollment. The stored secret reads as absent.
     */
    private MockedStatic<MfaManager> mfaEnrollmentPolicy() throws Exception {
        MockedStatic<MfaManager> mfaStatic = mockStatic(MfaManager.class);
        mfaStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
        mfaStatic.when(MfaManager::isOscarLegacyPinEnabled).thenReturn(false);
        when(mfaManager.getMfaSecret(any())).thenReturn(null);
        return mfaStatic;
    }

    /** MFA and the legacy PIN off, so a direct sign-in asks for the local password only. */
    private static MockedStatic<MfaManager> passwordOnlyMfaPolicy() {
        MockedStatic<MfaManager> mfaStatic = mockStatic(MfaManager.class);
        mfaStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(false);
        mfaStatic.when(MfaManager::isOscarLegacyPinEnabled).thenReturn(false);
        return mfaStatic;
    }

    /**
     * An eligible linked login 404 / provider 999996 with a direct grant 905 awaiting its local
     * proof under the handle {@code revoked-handle}.
     */
    private OneIdBrowserGrant stageRevocationFixture(OneIdProfileConfig config, String selectedUao) {
        OneIdRegistrationProfile profile = sampleProfile();
        Security security = activeSecurity(404, "999996");
        SecUserRole role = new SecUserRole();
        role.setRoleName("doctor");
        when(securityDao.find(404)).thenReturn(security);
        when(providerDao.getProvider("999996")).thenReturn(activeProvider("999996"));
        when(secUserRoleDao.getUserRoles("999996")).thenReturn(List.of(role));
        when(securityInfoManager.hasPrivilegeReadOnly(any(), eq(OneIdPrivileges.USE), eq("r"), eq(null)))
                .thenReturn(true);
        when(linkDao.findByDeploymentAndSecurityNo(config.getDeploymentId(), 404))
                .thenReturn(Optional.of(activeLink(404, "999996", profile.getIssuer(), "sub-revoked")));
        when(securityManager.matchesPassword(CURRENT_PASSWORD, security.getPassword())).thenReturn(true);

        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes("revoked-handle"));
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(905L);
        grant.setDeploymentId(config.getDeploymentId());
        grant.setGrantHandleSha256(handleSha);
        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        grant.setStatus(OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF);
        grant.setSecurityNo(404);
        grant.setExpectedProviderNo("999996");
        grant.setSelectedUaoUpi(selectedUao);
        grant.setLinkGeneration(1L);
        grant.setAccountGeneration(1L);
        grant.setProfileGeneration(1L);
        grant.setModeGeneration(config.getDirectModeGeneration());
        grant.setIdleExpiresAt(NOW.plusSeconds(600));
        grant.setAbsoluteExpiresAt(NOW.plusSeconds(3600));
        grant.setBrokerExpiresAt(NOW.plusSeconds(1800));
        when(grantDao.findByGrantHandleSha256(handleSha)).thenReturn(Optional.of(grant));
        return grant;
    }

    private OneIdDirectLoginService revocationAwareService() {
        return revocationAwareService((p, a, c, cid, ip, d) -> { });
    }

    private OneIdDirectLoginService revocationAwareService(OneIdDirectLoginService.StrictAuditWriter strictAuditWriter) {
        return new OneIdDirectLoginService(
                linkDao, epochDao, grantDao, cleanupQueueDao, cleanupService, uaoService, new OneIdRateLimiter(),
                auditService, securityDao, providerDao, secUserRoleDao, securityManager,
                securityInfoManager, mfaManager, completionService, revocationService,
                strictAuditWriter, CLOCK);
    }

    private static MockHttpServletRequest preAuthRequest(String handle) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/directChallenge");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE, handle);
        req.setSession(session);
        return req;
    }

    private static OneIdDirectLoginService.ChallengeSubmission passwordProof() {
        return new OneIdDirectLoginService.ChallengeSubmission(
                CURRENT_PASSWORD, null, null, null, null, true, false, null);
    }

    private static String computeTestTotp(String base32Secret, Instant at) throws Exception {
        byte[] keyBytes = new Base32().decode(base32Secret);
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(keyBytes, "HmacSHA1"));
        long counter = at.toEpochMilli() / 30_000L;
        byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(counter).array());
        int offset = hash[hash.length - 1] & 0x0F;
        int truncated = ByteBuffer.wrap(hash, offset, Integer.BYTES).getInt() & 0x7FFFFFFF;
        return String.format(Locale.ROOT, "%06d", truncated % 1_000_000);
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

    private static OneIdRegistrationProfile sampleProfile() {
        OneIdRegistrationProfile p = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        p.setClientId("carlos-pst-client");
        p.setCallbackUri("https://emr.example/carlos/oneId/callback");
        p.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        return p;
    }

    private static Security activeSecurity(int secNo, String providerNo) {
        Security s = new Security();
        s.setSecurityNo(secNo);
        s.setProviderNo(providerNo);
        s.setUserName("clinician" + secNo);
        s.setPassword(STORED_PASSWORD);
        s.setBExpireset(0);
        s.setBLocallockset(0);
        s.setBRemotelockset(0);
        s.setUsingMfa(Boolean.FALSE);
        s.setForcePasswordReset(Boolean.FALSE);
        return s;
    }

    private static Provider activeProvider(String providerNo) {
        Provider p = new Provider();
        p.setProviderNo(providerNo);
        p.setFirstName("Jane");
        p.setLastName("Clinician");
        p.setStatus("1");
        return p;
    }

    private static OneIdAccountLink activeLink(int secNo, String providerNo, String issuer, String sub) {
        OneIdAccountLink l = new OneIdAccountLink();
        l.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID));
        l.setSecurityNo(secNo);
        l.setExpectedProviderNo(providerNo);
        l.setIssuerExact(OneIdExactBytes.toUtf8Bytes(issuer));
        l.setSubjectExact(OneIdExactBytes.toUtf8Bytes(sub));
        l.setLinkGeneration(1L);
        return l;
    }

    private static OneIdVerifiedTokens sampleTokens(String issuer, String sub) {
        return new OneIdVerifiedTokens(
                OneIdExactBytes.toUtf8Bytes(issuer),
                OneIdExactBytes.toUtf8Bytes(sub),
                "fp-" + sub,
                OneIdExactBytes.toUtf8Bytes("sid-1"),
                "oneid",
                null,
                List.of(),
                NOW,
                NOW,
                NOW.plusSeconds(600),
                NOW.plusSeconds(600),
                NOW.plusSeconds(600),
                "jti-" + sub,
                "Not Authorized",
                null,
                "outer-id-token",
                "raw-access-token",
                null,
                Set.of("openid"));
    }
}
