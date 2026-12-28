/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantFixture;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedLogoutToken;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A logout notice of ONE ID on the real grant table. The notice ends what the user has opened with
 * that ONE ID session: also a sign-in that still waits for the local check, the organisation or the
 * facility, because each of these holds the session's id and becomes a CARLOS session without
 * asking ONE ID again. Only the check of the notice's signature is replaced. FAKE data only.
 */
@Tag("integration")
@Tag("oneid")
@Tag("security")
@Transactional
@DisplayName("ONE ID logout notices and unfinished sign-ins")
class OneIdBackchannelLogoutIntegrationTest extends CarlosTestBase {

    private static final Instant NOW = Instant.parse("2026-12-01T15:00:00Z");
    private static final byte[] SID = OneIdExactBytes.toUtf8Bytes("synthetic-sid");
    private static final byte[] ISSUER = OneIdExactBytes.toUtf8Bytes("https://issuer.example.invalid");
    private static final byte[] SUBJECT = OneIdExactBytes.toUtf8Bytes("synthetic-subject");
    private static final String HELD = "HELD_BY_ACTIVE_GRANT";
    private static final String SYNTHETIC_LOGOUT_JWT = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("{\"alg\":\"RS256\",\"kid\":\"k1\",\"typ\":\"logout+jwt\"}"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8))
            + ".e30.c2ln";

    @Autowired private OneIdBrowserGrantDao grantDao;
    @Autowired private OneIdTokenCleanupQueueDao queueDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final OneIdTokenValidator validator = mock(OneIdTokenValidator.class);
    private final OneIdSecurityAuditService auditService = mock(OneIdSecurityAuditService.class);
    private OneIdLogoutService service;

    @BeforeEach
    void switchLogoutNoticesOn() {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentId(OneIdBrowserGrantFixture.DEPLOYMENT);
        config.setProfileGeneration(1L);
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(
                config.getDeploymentIdAsString(), OneIdEnvironment.PST);
        profile.setInboundBackchannelLogoutEnabled(true);
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        when(loader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));
        when(loader.decryptSecrets(config)).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);
        service = new OneIdLogoutService(loader, grantDao, queueDao, mock(OneIdTokenCleanupService.class),
                mock(OneIdAccountLinkService.class), validator, mock(OneIdKeystoreAccess.class),
                new OneIdFederatedDenyLatch(), auditService, mock(SecurityDao.class), mock(SecurityManager.class),
                null, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"PENDING_LOCAL_PROOF", "PENDING_UAO", "PENDING_FACILITY", "ACTIVE"})
    @DisplayName("should end the sign-in the notice names by its session, whatever it still waits for")
    void shouldEndTheSignIn_whenTheNoticeNamesItsSession(String status) {
        OneIdBrowserGrant named = saved(status, 1, SID);
        OneIdBrowserGrant otherSession = saved(status, 2, OneIdExactBytes.toUtf8Bytes("synthetic-sid-2"));
        OneIdTokenCleanupQueue token = heldTokenOf(named);
        noticeNames(null, SID);

        assertThat(service.handleBackchannelLogout(SYNTHETIC_LOGOUT_JWT, "203.0.113.7").httpStatus()).isEqualTo(200);

        assertThat(stored(named).getStatus()).isEqualTo("REVOKED");
        assertThat(stored(named).getEncryptedAccessToken()).isNull();
        assertThat(queueDao.find(token.getId()).getAccessTokenStatus()).isEqualTo("PENDING_REVOKE");
        assertThat(stored(otherSession).getStatus()).isEqualTo(status);
        assertAuditedCount(1);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"PENDING_LOCAL_PROOF", "PENDING_UAO", "PENDING_FACILITY", "ACTIVE"})
    @DisplayName("should end every sign-in of the user when the notice names the user only")
    void shouldEndEverySignInOfTheUser_whenTheNoticeNamesTheUser(String status) {
        OneIdBrowserGrant first = saved(status, 1, SID);
        OneIdBrowserGrant withoutSession = saved(status, 2, null);
        OneIdBrowserGrant otherUser = OneIdBrowserGrantFixture.newGrant(status, 3, NOW);
        otherUser.setSubjectExact(OneIdExactBytes.toUtf8Bytes("synthetic-subject-2"));
        grantDao.persist(otherUser);
        noticeNames(SUBJECT, null);

        assertThat(service.handleBackchannelLogout(SYNTHETIC_LOGOUT_JWT, "203.0.113.7").httpStatus()).isEqualTo(200);

        assertThat(stored(first).getStatus()).isEqualTo("REVOKED");
        assertThat(stored(withoutSession).getStatus()).isEqualTo("REVOKED");
        assertThat(stored(otherUser).getStatus()).isEqualTo(status);
        assertAuditedCount(2);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"REVOKED", "DISCONNECTED"})
    @DisplayName("should leave a connection alone that had ended before the notice came")
    void shouldLeaveTheConnectionAlone_whenItHadEndedBefore(String status) {
        OneIdBrowserGrant ended = saved(status, 1, SID);
        noticeNames(SUBJECT, SID);

        assertThat(service.handleBackchannelLogout(SYNTHETIC_LOGOUT_JWT, "203.0.113.7").httpStatus()).isEqualTo(200);

        assertThat(stored(ended).getStatus()).isEqualTo(status);
        assertAuditedCount(0);
    }

    private void noticeNames(byte[] subject, byte[] sid) {
        entityManager.flush();
        entityManager.clear();
        when(validator.verifyLogoutTokenClaims(any(), anyLong(), eq(SYNTHETIC_LOGOUT_JWT), any(), any())).thenReturn(
                new OneIdVerifiedLogoutToken(ISSUER, subject, sid, "synthetic-jti", NOW, NOW.plusSeconds(300)));
    }

    private void assertAuditedCount(int ended) {
        verify(auditService).recordInTransaction(any(), eq("ONEID_BACKCHANNEL_LOGOUT"), eq("SUCCESS"),
                eq("REVOKED_" + ended), any(), any(), any(), any(), any(), any());
    }

    private OneIdBrowserGrant stored(OneIdBrowserGrant grant) {
        entityManager.flush();
        entityManager.clear();
        return grantDao.find(grant.getId());
    }

    private OneIdBrowserGrant saved(String status, int serial, byte[] sid) {
        OneIdBrowserGrant grant = OneIdBrowserGrantFixture.newGrant(status, serial, NOW);
        grant.setBrokerSidExact(sid);
        grantDao.persist(grant);
        return grant;
    }

    private OneIdTokenCleanupQueue heldTokenOf(OneIdBrowserGrant grant) {
        OneIdTokenCleanupQueue row = new OneIdTokenCleanupQueue();
        row.setDeploymentId(OneIdBrowserGrantFixture.DEPLOYMENT);
        row.setGrantId(grant.getId());
        row.setSecurityNo(OneIdBrowserGrantFixture.SECURITY_NO);
        row.setProfileGeneration(1L);
        row.setRevocationUrl("https://issuer.example.invalid/revoke");
        row.setClientId("synthetic-client");
        row.setRevocationAssertionAudience("https://issuer.example.invalid");
        row.setSigningKeyAlias("synthetic-alias");
        row.setAccessTokenStatus(HELD);
        row.setRefreshTokenStatus("NONE");
        row.setEncryptedAccessToken(OneIdBrowserGrantFixture.SEALED_TOKEN);
        row.setAttemptCount(0);
        row.setRetainUntil(NOW.plusSeconds(86_400));
        row.setCreatedAt(NOW);
        row.setUpdatedAt(NOW);
        queueDao.persist(row);
        return row;
    }
}
