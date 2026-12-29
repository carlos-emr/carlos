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

import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkHistoryDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdNotificationOutboxDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityAuditDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdNotificationOutbox;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdRevocationClient;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OneIdAccountLinkService}, {@link OneIdNotificationOutboxService}, and
 * {@link OneIdTokenCleanupService}.
 *
 * @since 2026-12-05
 */
@Tag("unit")
class OneIdAccountLinkAndOutboxUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-05T15:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private SecurityDao securityDao;
    private OneIdSecurityEpochDao epochDao;
    private OneIdAccountLinkDao linkDao;
    private OneIdAccountLinkHistoryDao historyDao;
    private OneIdBrowserGrantDao grantDao;
    private OneIdTokenCleanupQueueDao cleanupDao;
    private OneIdSecurityAuditDao auditDao;
    private OneIdNotificationOutboxDao outboxDao;
    private OneIdEnvelopeCipher cipher;
    private OneIdNotificationOutboxService outboxService;
    private OneIdAccountLinkService linkService;
    private OneIdAccountLinkService.StrictLogWriter strictLogWriter;

    @BeforeEach
    void setUp() {
        securityDao = mock(SecurityDao.class);
        epochDao = mock(OneIdSecurityEpochDao.class);
        linkDao = mock(OneIdAccountLinkDao.class);
        historyDao = mock(OneIdAccountLinkHistoryDao.class);
        grantDao = mock(OneIdBrowserGrantDao.class);
        cleanupDao = mock(OneIdTokenCleanupQueueDao.class);
        auditDao = mock(OneIdSecurityAuditDao.class);
        outboxDao = mock(OneIdNotificationOutboxDao.class);
        strictLogWriter = mock(OneIdAccountLinkService.StrictLogWriter.class);
        cipher = new OneIdEnvelopeCipher(OneIdKeyring.generate(1, new SecureRandom()));
        outboxService = new OneIdNotificationOutboxService(outboxDao, cipher, FIXED_CLOCK);
        OneIdSecurityAuditService auditService = new OneIdSecurityAuditService(auditDao, FIXED_CLOCK);
        linkService = new OneIdAccountLinkService(
                securityDao, epochDao, linkDao, historyDao, grantDao, cleanupDao,
                auditService, outboxService, strictLogWriter, FIXED_CLOCK);
    }

    private static OneIdVerifiedTokens sampleTokens(Instant authTime) {
        return new OneIdVerifiedTokens(
                OneIdExactBytes.toUtf8Bytes("https://login.pst.oneidfederation.ehealthontario.ca"),
                OneIdExactBytes.toUtf8Bytes("oneid-sub-42"),
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                OneIdExactBytes.toUtf8Bytes("sid-42"),
                "ONEID",
                "loa-3",
                List.of("mfa"),
                NOW.minusSeconds(10),
                authTime,
                NOW.plusSeconds(3600),
                NOW.plusSeconds(600),
                NOW.plusSeconds(600),
                "jti-42",
                null,
                null,
                "wire-id-token",
                "wire-access-token",
                "unsolicited-refresh-token",
                Set.of("openid"));
    }

    private static OneIdRegistrationProfile profileWithAuthTimeTrusted(boolean trusted) {
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft("clinic-on-1", OneIdEnvironment.PST);
        profile.setClientId("client-1");
        profile.setActiveSigningKeyAlias("sign-1");
        profile.setAuthTimeTrusted(trusted);
        profile.setMaxFreshAuthAgeSeconds(300);
        if (trusted) {
            profile.setPermittedAcrValues(List.of("loa-3"));
        }
        return profile;
    }

    @Test
    @DisplayName("should refuse linking on cross-account actor, stale/future reauth, or unverified ambient SSO")
    void shouldRefuseLinking_whenReauthStaleOrAmbientSsoUnverified() {
        // Cross-account self-link attempt MUST be rejected
        OneIdAccountLinkService.LinkConfirmationRequest crossAccount =
                new OneIdAccountLinkService.LinkConfirmationRequest(
                        "clinic-on-1", 42, 99, NOW.minusSeconds(10), false, null,
                        profileWithAuthTimeTrusted(true), sampleTokens(NOW.minusSeconds(10)), "10.0.0.1");
        assertThatThrownBy(() -> linkService.confirmAndCreateLink(crossAccount))
                .isInstanceOf(OneIdAccountLinkException.class)
                .extracting("reason")
                .isEqualTo(OneIdAccountLinkException.Reason.SECURITY_ACCOUNT_INELIGIBLE);

        OneIdAccountLinkService.LinkConfirmationRequest staleReauth =
                new OneIdAccountLinkService.LinkConfirmationRequest(
                        "clinic-on-1", 42, NOW.minusSeconds(301), false, null,
                        profileWithAuthTimeTrusted(true), sampleTokens(NOW.minusSeconds(30)), "10.0.0.1");

        assertThatThrownBy(() -> linkService.confirmAndCreateLink(staleReauth))
                .isInstanceOf(OneIdAccountLinkException.class)
                .extracting("reason")
                .isEqualTo(OneIdAccountLinkException.Reason.RECENT_LOCAL_REAUTH_REQUIRED);

        // authTimeTrusted=false and not supervised -> ambient SSO blocked
        OneIdAccountLinkService.LinkConfirmationRequest ambientSso =
                new OneIdAccountLinkService.LinkConfirmationRequest(
                        "clinic-on-1", 42, NOW.minusSeconds(60), false, null,
                        profileWithAuthTimeTrusted(false), sampleTokens(NOW.minusSeconds(10)), "10.0.0.1");

        assertThatThrownBy(() -> linkService.confirmAndCreateLink(ambientSso))
                .isInstanceOf(OneIdAccountLinkException.class)
                .extracting("reason")
                .isEqualTo(OneIdAccountLinkException.Reason.AMBIENT_SSO_VERIFICATION_REQUIRED);

        // Recording a contact without verification evidence MUST fail closed
        assertThatThrownBy(() -> linkService.recordVerifiedNotificationContact(42, "a@b.ca", null, " "))
                .isInstanceOf(OneIdAccountLinkException.class)
                .extracting("reason")
                .isEqualTo(OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED);
    }

    @Test
    @DisplayName("should commit link, epoch increment, history, strict audit, and encrypted outbox with @Transactional")
    void shouldCommitLinkAtomically_whenSupervisedOrFreshAuthTimeVerified() throws Exception {
        Method linkMethod = OneIdAccountLinkService.class.getMethod(
                "confirmAndCreateLink", OneIdAccountLinkService.LinkConfirmationRequest.class);
        assertThat(linkMethod.isAnnotationPresent(Transactional.class)).isTrue();
        Method unlinkMethod = OneIdAccountLinkService.class.getMethod(
                "unlinkAccount", OneIdAccountLinkService.UnlinkRequest.class);
        assertThat(unlinkMethod.isAnnotationPresent(Transactional.class)).isTrue();

        Security security = new Security();
        security.setSecurityNo(42);
        security.setProviderNo("999998");
        when(securityDao.findForUpdate(42)).thenReturn(security);

        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setSecurityNo(42);
        epoch.setAccountGeneration(3L);
        epoch.setVerifiedNotificationEmail("clinician@clinic.example.ca");
        when(epochDao.findBySecurityNoForUpdate(42)).thenReturn(Optional.of(epoch));
        when(linkDao.findByDeploymentAndSecurityNo(any(), eq(42))).thenReturn(Optional.empty());
        when(linkDao.findByDeploymentAndIdentity(any(), any(), any())).thenReturn(Optional.empty());
        when(outboxDao.findByIdempotencyKey(any())).thenReturn(Optional.empty());

        OneIdAccountLinkService.LinkConfirmationRequest req = new OneIdAccountLinkService.LinkConfirmationRequest(
                "clinic-on-1", 42, NOW.minusSeconds(30), true, 100,
                profileWithAuthTimeTrusted(false), sampleTokens(null), "192.0.2.10");

        OneIdAccountLink created = linkService.confirmAndCreateLink(req);

        assertThat(created.getSecurityNo()).isEqualTo(42);
        assertThat(created.getExpectedProviderNo()).isEqualTo("999998");
        assertThat(created.getLinkGeneration()).isEqualTo(4L);
        assertThat(epoch.getAccountGeneration()).isEqualTo(4L);

        verify(linkDao).persist(any(OneIdAccountLink.class));
        verify(historyDao).persist(any());
        verify(auditDao).persist(any());
        verify(strictLogWriter).writeStrict(eq("999998"), eq("oneid.link"), eq("oneid_account_link"),
                eq("42"), eq("192.0.2.10"), any());

        ArgumentCaptor<OneIdNotificationOutbox> outboxCaptor = ArgumentCaptor.forClass(OneIdNotificationOutbox.class);
        verify(outboxDao).persist(outboxCaptor.capture());
        assertThat(outboxCaptor.getValue().getEncryptedRecipient()).startsWith(OneIdEnvelopeCipher.PREFIX);
        assertThat(outboxCaptor.getValue().getEncryptedPayload()).startsWith(OneIdEnvelopeCipher.PREFIX);
    }

    @Test
    @DisplayName("should link the clinician who finishes the link after another person confirmed them")
    void shouldLinkTheClinician_whenAnotherPersonConfirmedThem() {
        arrangeLinkableAccount();

        OneIdAccountLink created = linkService.confirmAndCreateLink(supervised(42, 100));

        assertThat(created.getSecurityNo()).isEqualTo(42);
        assertThat(created.getVerifiedBySecurityNo()).isEqualTo(100);
        assertThat(created.getEnrollmentVerificationMode())
                .isEqualTo(OneIdAccountLinkService.VERIFICATION_SUPERVISED_RECOVERY);
    }

    @Test
    @DisplayName("should refuse the link when the person who confirms it is the account holder, unknown or a stranger to it")
    void shouldRefuseTheLink_whenNoOtherPersonConfirmedIt() {
        arrangeLinkableAccount();

        for (OneIdAccountLinkService.LinkConfirmationRequest request :
                List.of(supervised(42, 42), supervised(42, null), supervised(7, 100))) {
            assertThatThrownBy(() -> linkService.confirmAndCreateLink(request))
                    .isInstanceOf(OneIdAccountLinkException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdAccountLinkException.Reason.AMBIENT_SSO_VERIFICATION_REQUIRED);
        }
        verify(linkDao, never()).persist(any());
    }

    @Test
    @DisplayName("should name what the link still needs before the clinician confirms it")
    void shouldNameWhatIsMissing_beforeTheLinkIsConfirmed() {
        when(epochDao.findBySecurityNo(42)).thenReturn(Optional.empty());
        OneIdAccountLinkService.LinkConfirmationRequest alone = new OneIdAccountLinkService.LinkConfirmationRequest(
                "clinic-on-1", 42, NOW.minusSeconds(30), false, null,
                profileWithAuthTimeTrusted(false), sampleTokens(NOW.minusSeconds(10)), "192.0.2.10");
        OneIdAccountLinkService.LinkConfirmationRequest freshSignIn =
                new OneIdAccountLinkService.LinkConfirmationRequest(
                        "clinic-on-1", 42, NOW.minusSeconds(30), false, null,
                        profileWithAuthTimeTrusted(true), sampleTokens(NOW.minusSeconds(10)), "192.0.2.10");

        assertThat(linkService.findMissingVerification(alone))
                .contains(OneIdAccountLinkException.Reason.AMBIENT_SSO_VERIFICATION_REQUIRED);
        assertThat(linkService.findMissingVerification(supervised(42, 100)))
                .contains(OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED);
        assertThat(linkService.findMissingVerification(freshSignIn))
                .contains(OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED);

        when(epochDao.findBySecurityNo(42)).thenReturn(Optional.of(epochWithContact()));

        assertThat(linkService.findMissingVerification(supervised(42, 100))).isEmpty();
        assertThat(linkService.findMissingVerification(freshSignIn)).isEmpty();
    }

    @Test
    @DisplayName("should fail closed when both ACR and AMR allowlists are empty and honor clockSkewSeconds on fresh link auth")
    void shouldEnforceAssurancePolicyAndClockSkew_whenEvaluatingFreshAuthLinkVerification() {
        when(epochDao.findBySecurityNo(42)).thenReturn(Optional.of(epochWithContact()));

        // Both permittedAcrValues and permittedAmrValues empty -> fail closed even with authTimeTrusted=true.
        OneIdRegistrationProfile emptyAllowlists = profileWithAuthTimeTrusted(true);
        emptyAllowlists.setPermittedAcrValues(List.of());
        emptyAllowlists.setPermittedAmrValues(List.of());
        OneIdAccountLinkService.LinkConfirmationRequest emptyPolicyReq =
                new OneIdAccountLinkService.LinkConfirmationRequest(
                        "clinic-on-1", 42, NOW.minusSeconds(30), false, null,
                        emptyAllowlists, sampleTokens(NOW.minusSeconds(10)), "192.0.2.10");
        assertThat(linkService.findMissingVerification(emptyPolicyReq))
                .contains(OneIdAccountLinkException.Reason.AMBIENT_SSO_VERIFICATION_REQUIRED);

        // Broker auth_time slightly ahead within clockSkewSeconds passes; beyond clockSkewSeconds fails closed.
        OneIdRegistrationProfile skewProfile = profileWithAuthTimeTrusted(true);
        skewProfile.setClockSkewSeconds(60);
        OneIdAccountLinkService.LinkConfirmationRequest withinSkew =
                new OneIdAccountLinkService.LinkConfirmationRequest(
                        "clinic-on-1", 42, NOW.minusSeconds(30), false, null,
                        skewProfile, sampleTokens(NOW.plusSeconds(45)), "192.0.2.10");
        assertThat(linkService.findMissingVerification(withinSkew)).isEmpty();

        OneIdAccountLinkService.LinkConfirmationRequest beyondSkew =
                new OneIdAccountLinkService.LinkConfirmationRequest(
                        "clinic-on-1", 42, NOW.minusSeconds(30), false, null,
                        skewProfile, sampleTokens(NOW.plusSeconds(61)), "192.0.2.10");
        assertThat(linkService.findMissingVerification(beyondSkew))
                .contains(OneIdAccountLinkException.Reason.AMBIENT_SSO_VERIFICATION_REQUIRED);
    }

    private void arrangeLinkableAccount() {
        Security security = new Security();
        security.setSecurityNo(42);
        security.setProviderNo("999998");
        when(securityDao.findForUpdate(42)).thenReturn(security);
        when(epochDao.findBySecurityNoForUpdate(42)).thenReturn(Optional.of(epochWithContact()));
        when(linkDao.findByDeploymentAndSecurityNo(any(), eq(42))).thenReturn(Optional.empty());
        when(linkDao.findByDeploymentAndIdentity(any(), any(), any())).thenReturn(Optional.empty());
        when(outboxDao.findByIdempotencyKey(any())).thenReturn(Optional.empty());
    }

    private static OneIdSecurityEpoch epochWithContact() {
        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setSecurityNo(42);
        epoch.setVerifiedNotificationEmail("clinician@clinic.example.ca");
        return epoch;
    }

    /** The link of account 42, finished by {@code actor} after {@code operator} confirmed it. */
    private static OneIdAccountLinkService.LinkConfirmationRequest supervised(Integer actor, Integer operator) {
        return new OneIdAccountLinkService.LinkConfirmationRequest(
                "clinic-on-1", 42, actor, NOW.minusSeconds(30), true, operator,
                profileWithAuthTimeTrusted(false), sampleTokens(null), "192.0.2.10");
    }

    @Test
    @DisplayName("should return 409 LINK_CONFLICT when account or ONE ID subject is already linked")
    void shouldReturn409Conflict_whenAlreadyLinked() {
        Security security = new Security();
        security.setSecurityNo(42);
        security.setProviderNo("999998");
        when(securityDao.findForUpdate(42)).thenReturn(security);

        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setSecurityNo(42);
        epoch.setVerifiedNotificationEmail("clinician@clinic.example.ca");
        when(epochDao.findBySecurityNoForUpdate(42)).thenReturn(Optional.of(epoch));
        when(linkDao.findByDeploymentAndSecurityNo(any(), eq(42))).thenReturn(Optional.of(new OneIdAccountLink()));

        OneIdAccountLinkService.LinkConfirmationRequest req = new OneIdAccountLinkService.LinkConfirmationRequest(
                "clinic-on-1", 42, NOW.minusSeconds(10), true, 100,
                profileWithAuthTimeTrusted(false), sampleTokens(null), "192.0.2.10");

        assertThatThrownBy(() -> linkService.confirmAndCreateLink(req))
                .isInstanceOf(OneIdAccountLinkException.class)
                .satisfies(ex -> {
                    OneIdAccountLinkException linkEx = (OneIdAccountLinkException) ex;
                    assertThat(linkEx.getReason()).isEqualTo(OneIdAccountLinkException.Reason.LINK_CONFLICT);
                    assertThat(linkEx.getHttpStatus()).isEqualTo(409);
                });
    }

    @Test
    @DisplayName("should revoke deployment-scoped grants, reject future reauth/forged reasons, and advance epoch on unlink")
    void shouldRevokeGrantsAndAdvanceEpoch_whenEmergencyUnlinkExecuted() {
        // Cross-account self-unlink rejected
        OneIdAccountLinkService.UnlinkRequest crossUnlink = new OneIdAccountLinkService.UnlinkRequest(
                "clinic-on-1", 42, 99, "999990", false, NOW.minusSeconds(10),
                "SELF_UNLINK", null, "192.0.2.50");
        assertThatThrownBy(() -> linkService.unlinkAccount(crossUnlink))
                .isInstanceOf(OneIdAccountLinkException.class)
                .extracting("reason")
                .isEqualTo(OneIdAccountLinkException.Reason.SECURITY_ACCOUNT_INELIGIBLE);

        // Future localReauthCompletedAt rejected
        OneIdAccountLinkService.UnlinkRequest futureReauth = new OneIdAccountLinkService.UnlinkRequest(
                "clinic-on-1", 42, 42, "999998", false, NOW.plusSeconds(60),
                "SELF_UNLINK", null, "192.0.2.50");
        assertThatThrownBy(() -> linkService.unlinkAccount(futureReauth))
                .isInstanceOf(OneIdAccountLinkException.class)
                .extracting("reason")
                .isEqualTo(OneIdAccountLinkException.Reason.RECENT_LOCAL_REAUTH_REQUIRED);

        // CRLF injection in reasonCode rejected
        OneIdAccountLinkService.UnlinkRequest crlfReason = new OneIdAccountLinkService.UnlinkRequest(
                "clinic-on-1", 42, 100, "999990", true, null,
                "LOST\nFORGED=1", null, "192.0.2.50");
        assertThatThrownBy(() -> linkService.unlinkAccount(crlfReason))
                .isInstanceOf(OneIdAccountLinkException.class)
                .extracting("reason")
                .isEqualTo(OneIdAccountLinkException.Reason.MANDATORY_REASON_REQUIRED);

        byte[] deploymentBytes = OneIdExactBytes.toUtf8Bytes("clinic-on-1");
        OneIdAccountLink existing = new OneIdAccountLink();
        existing.setSecurityNo(42);
        existing.setExpectedProviderNo("999998");
        existing.setLinkGeneration(5L);
        existing.setDeploymentId(deploymentBytes);
        existing.setIssuerExact(OneIdExactBytes.toUtf8Bytes("https://login.pst.oneidfederation.ehealthontario.ca"));
        existing.setSubjectExact(OneIdExactBytes.toUtf8Bytes("oneid-sub-42"));
        existing.setSubjectFingerprint("fp-42");

        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setSecurityNo(42);
        epoch.setAccountGeneration(5L);
        epoch.setVerifiedNotificationEmail("clinician@clinic.example.ca");

        when(linkDao.findByDeploymentAndSecurityNo(any(), eq(42))).thenReturn(Optional.of(existing));
        when(epochDao.findBySecurityNoForUpdate(42)).thenReturn(Optional.of(epoch));
        when(outboxDao.findByIdempotencyKey(any())).thenReturn(Optional.empty());

        OneIdAccountLinkService.UnlinkRequest req = new OneIdAccountLinkService.UnlinkRequest(
                "clinic-on-1", 42, 100, "999990", true, null,
                "LOST_CREDENTIAL", "Clinician lost Ontario credential token", "192.0.2.50");

        String supportRef = linkService.unlinkAccount(req);

        assertThat(supportRef).startsWith("ONEID-");
        assertThat(epoch.getAccountGeneration()).isEqualTo(6L);
        verify(linkDao).remove(existing);
        verify(grantDao).revokeByDeploymentAndSecurityNo(eq(deploymentBytes), eq(42), eq(NOW));
        verify(cleanupDao).transitionHeldToPendingByDeploymentAndSecurityNo(eq(deploymentBytes), eq(42), eq(NOW));
        verify(historyDao).persist(any());
        verify(strictLogWriter).writeStrict(eq("999990"), eq("oneid.unlink"), eq("oneid_account_link"),
                eq("42"), eq("192.0.2.50"), any());
    }

    @Test
    @DisplayName("should atomically claim and deliver encrypted outbox notice and exhaust/requeue on repeated failures")
    void shouldDecryptAndDeliverOutboxAndHandleExhaustion_whenProcessingQueue() {
        when(outboxDao.findByIdempotencyKey("idem-1")).thenReturn(Optional.empty());
        OneIdNotificationOutbox row = outboxService.enqueueInTransaction(
                "clinic-on-1", "idem-1", 42, "ACCOUNT_LINKED",
                "clinician@clinic.example.ca", "Your account was linked.");
        row.setId(7L);

        when(outboxDao.findDueForDelivery(NOW, 10)).thenReturn(List.of(row));
        when(outboxDao.claimForDelivery(eq(7L), eq(NOW), any())).thenReturn(1);
        AtomicReference<String> deliveredRecipient = new AtomicReference<>();
        AtomicReference<String> deliveredBody = new AtomicReference<>();

        int sent = outboxService.processDueDeliveries((to, ev, body) -> {
            deliveredRecipient.set(to);
            deliveredBody.set(body);
        }, 10);

        assertThat(sent).isEqualTo(1);
        assertThat(row.getStatus()).isEqualTo(OneIdNotificationOutboxService.STATUS_SENT);
        assertThat(deliveredRecipient.get()).isEqualTo("clinician@clinic.example.ca");
        assertThat(deliveredBody.get()).isEqualTo("Your account was linked.");

        // If another worker already claimed the row (claimForDelivery == 0), sender is never invoked
        when(outboxDao.claimForDelivery(eq(7L), eq(NOW), any())).thenReturn(0);
        int skipped = outboxService.processDueDeliveries((to, ev, body) -> {
            throw new AssertionError("Should not dispatch unclaimed row");
        }, 10);
        assertThat(skipped).isZero();

        // Exhaustion & recovery requeue check
        when(outboxDao.claimForDelivery(eq(7L), eq(NOW), any())).thenReturn(1);
        row.setStatus(OneIdNotificationOutboxService.STATUS_PENDING);
        row.setAttemptCount(OneIdNotificationOutboxService.MAX_AUTOMATIC_ATTEMPTS - 1);
        int failed = outboxService.processDueDeliveries((to, ev, body) -> {
            throw new IllegalStateException("SMTP unavailable");
        }, 10);
        assertThat(failed).isZero();
        assertThat(row.getStatus()).isEqualTo(OneIdNotificationOutboxService.STATUS_EXHAUSTED);

        when(outboxDao.find(7L)).thenReturn(row);
        assertThat(outboxService.requeueExhaustedNotification("clinic-on-1", 7L)).contains(42);
        assertThat(row.getStatus()).isEqualTo(OneIdNotificationOutboxService.STATUS_PENDING);
        assertThat(row.getAttemptCount()).isZero();
    }

    @Test
    @DisplayName("should quarantine orphan and grant tokens with recoverable scope, stop retries on permanent failure, and update conditionally")
    void shouldQuarantineTokensWithProperStatus_whenGatewayDisabledVsEnabled() throws Exception {
        OneIdRevocationClient revClient = mock(OneIdRevocationClient.class);
        OneIdTokenCleanupService cleanupService = new OneIdTokenCleanupService(
                cleanupDao, cipher, revClient, FIXED_CLOCK);
        OneIdRegistrationProfile profile = profileWithAuthTimeTrusted(false);
        OneIdVerifiedTokens tokens = sampleTokens(null);

        OneIdTokenCleanupQueue noGateway = cleanupService.quarantineTokens(
                "clinic-on-1", 10L, 42, 1L, profile, tokens, false, NOW.plusSeconds(3600));
        assertThat(noGateway.getAccessTokenStatus()).isEqualTo(OneIdTokenCleanupService.STATUS_PENDING_REVOKE);
        assertThat(noGateway.getRefreshTokenStatus()).isEqualTo(OneIdTokenCleanupService.STATUS_PENDING_REVOKE);
        assertThat(noGateway.getEncryptedIdTokenHint()).startsWith(OneIdEnvelopeCipher.PREFIX);
        assertThat(cleanupService.decryptIdTokenHint(noGateway)).contains("wire-id-token");

        OneIdTokenCleanupQueue withGateway = cleanupService.quarantineTokens(
                "clinic-on-1", 11L, 42, 1L, profile, tokens, true, NOW.plusSeconds(3600));
        assertThat(withGateway.getAccessTokenStatus()).isEqualTo(OneIdTokenCleanupService.STATUS_HELD_BY_ACTIVE_GRANT);
        assertThat(withGateway.getRefreshTokenStatus()).isEqualTo(OneIdTokenCleanupService.STATUS_PENDING_REVOKE);

        // Orphan row (grantId == null): persist assigns id=77 BEFORE sealing so decrypt + revocation match!
        doAnswer(inv -> {
            OneIdTokenCleanupQueue q = inv.getArgument(0);
            if (q.getId() == null) {
                q.setId(77L);
            }
            return null;
        }).when(cleanupDao).persist(any(OneIdTokenCleanupQueue.class));

        OneIdTokenCleanupQueue orphan = cleanupService.quarantineTokens(
                "clinic-on-1", null, 42, 1L, profile, tokens, false, NOW.plusSeconds(3600));
        assertThat(orphan.getId()).isEqualTo(77L);
        assertThat(cleanupService.decryptIdTokenHint(orphan)).contains("wire-id-token");

        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        RSAPrivateKey signKey = (RSAPrivateKey) kp.getPrivate();

        when(cleanupDao.findDueForRevocation(eq(NOW), anyInt())).thenReturn(List.of(orphan));
        when(revClient.revokeToken(any(), any(), any(), any(), any(), eq("wire-access-token"), eq("access_token"), any(), any()))
                .thenReturn(OneIdRevocationClient.RevocationOutcome.ACKNOWLEDGED);
        when(revClient.revokeToken(any(), any(), any(), any(), any(), eq("unsolicited-refresh-token"), eq("refresh_token"), any(), any()))
                .thenReturn(OneIdRevocationClient.RevocationOutcome.PERMANENT_FAILURE);

        int acked = cleanupService.processDueRevocations(alias -> signKey, 10, null);
        assertThat(acked).isZero();
        assertThat(orphan.getAccessTokenStatus()).isEqualTo(OneIdTokenCleanupService.STATUS_ACKNOWLEDGED);
        assertThat(orphan.getRefreshTokenStatus()).isEqualTo(OneIdTokenCleanupService.STATUS_EXHAUSTED);
        assertThat(orphan.getNextRetryAt()).isNull();
        verify(cleanupDao).updateAccessTokenOutcomeConditionally(
                eq(77L), eq(OneIdTokenCleanupService.STATUS_PENDING_REVOKE),
                eq(OneIdTokenCleanupService.STATUS_ACKNOWLEDGED), eq(1), eq(null), eq(NOW));
        verify(cleanupDao).updateRefreshTokenOutcomeConditionally(
                eq(77L), eq(OneIdTokenCleanupService.STATUS_PENDING_REVOKE),
                eq(OneIdTokenCleanupService.STATUS_EXHAUSTED), eq(1), eq(null), eq(NOW));
        // Exhausted row MUST NOT be reported as ACKNOWLEDGED on subsequent revokeGrantTokensNow!
        when(cleanupDao.findByGrantId(99L)).thenReturn(Optional.of(orphan));
        assertThat(cleanupService.revokeGrantTokensNow(99L, alias -> signKey,
                OneIdRevocationClient.INTERACTIVE_LOGOUT_TIMEOUT, null))
                .isEqualTo(OneIdRevocationClient.RevocationOutcome.PERMANENT_FAILURE);
        verify(cleanupDao, never()).merge(org.mockito.ArgumentMatchers.same(withGateway));
    }
}
