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

import com.nimbusds.jose.util.Base64URL;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdRevocationClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdRevocationClient.RevocationOutcome;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ONE ID is asked to revoke a token while no database transaction is open, and each answer is
 * stored before the next question. A transaction kept open over a slow answer keeps the rows it
 * has changed locked, and every password change and login edit waits for them. The service runs
 * behind the transactional proxy it has in the application, on the real table. FAKE data only.
 */
@Tag("integration")
@Tag("oneid")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Revoking ONE ID tokens without an open transaction")
class OneIdTokenCleanupServiceIntegrationTest extends CarlosTestBase {

    private static final String DEPLOYMENT = "synthetic-cleanup-deployment";
    private static final Instant NOW = Instant.parse("2026-12-01T15:00:00Z");

    @Autowired private OneIdTokenCleanupQueueDao queueDao;
    @Autowired private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(
            OneIdKeyring.generate(1, new SecureRandom()));
    private final OneIdRevocationClient oneId = mock(OneIdRevocationClient.class);
    /** What the table held, seen from another connection, each time ONE ID was asked. */
    private final List<List<String>> storedWhenAsked = new ArrayList<>();
    private final List<Boolean> transactionOpenWhenAsked = new ArrayList<>();
    private OneIdTokenCleanupService service;

    @BeforeEach
    void putTheServiceBehindItsProxy() {
        ProxyFactory transactional = new ProxyFactory(new OneIdTokenCleanupService(
                queueDao, cipher, oneId, Clock.fixed(NOW, ZoneOffset.UTC)));
        transactional.setProxyTargetClass(true);
        transactional.addAdvice(new TransactionInterceptor(
                transactionManager, new AnnotationTransactionAttributeSource()));
        service = (OneIdTokenCleanupService) transactional.getProxy();
    }

    @AfterEach
    void removeTheRowsAgain() {
        inOwnTransaction(() -> entityManager.createQuery(
                        "DELETE FROM OneIdTokenCleanupQueue q WHERE q.deploymentId = :deployment")
                .setParameter("deployment", OneIdExactBytes.toUtf8Bytes(DEPLOYMENT)).executeUpdate());
    }

    @Test
    @DisplayName("should store each answer of ONE ID before it asks about the next token")
    void shouldStoreEachAnswer_beforeTheNextTokenIsRevoked() {
        waitingToken(501L, "PENDING_REVOKE");
        waitingToken(502L, "PENDING_REVOKE");
        waitingToken(503L, "PENDING_REVOKE");
        oneIdAnswers("token-501", RevocationOutcome.ACKNOWLEDGED);
        oneIdAnswers("token-502", RevocationOutcome.RETRY_SCHEDULED);
        oneIdAnswers("token-503", RevocationOutcome.PERMANENT_FAILURE);

        assertThat(service.processDueRevocations(alias -> mock(RSAPrivateKey.class), 50, null)).isEqualTo(1);

        assertThat(transactionOpenWhenAsked).containsExactly(false, false, false);
        String second = "502 PENDING_REVOKE 1 2026-12-01T15:00:30Z sealed";
        assertThat(storedWhenAsked).containsExactly(
                List.of("501 PENDING_REVOKE 0 null sealed", "502 PENDING_REVOKE 0 null sealed",
                        "503 PENDING_REVOKE 0 null sealed"),
                List.of("501 ACKNOWLEDGED 0 null erased", "502 PENDING_REVOKE 0 null sealed",
                        "503 PENDING_REVOKE 0 null sealed"),
                List.of("501 ACKNOWLEDGED 0 null erased", second, "503 PENDING_REVOKE 0 null sealed"));
        assertThat(stored()).containsExactly(
                "501 ACKNOWLEDGED 0 null erased", second, "503 EXHAUSTED 1 null sealed");
    }

    @Test
    @DisplayName("should release the token of a user who logs out before ONE ID is asked, and store the answer")
    void shouldReleaseTheToken_beforeTheLogoutAsksOneId() {
        waitingToken(504L, "HELD_BY_ACTIVE_GRANT");
        oneIdAnswers("token-504", RevocationOutcome.ACKNOWLEDGED);

        assertThat(service.revokeGrantTokensNow(504L, alias -> mock(RSAPrivateKey.class), Duration.ofSeconds(3), null))
                .isEqualTo(RevocationOutcome.ACKNOWLEDGED);

        assertThat(transactionOpenWhenAsked).containsExactly(false);
        assertThat(storedWhenAsked).containsExactly(List.of("504 PENDING_REVOKE 0 " + NOW + " sealed"));
        assertThat(stored()).containsExactly("504 ACKNOWLEDGED 0 null erased");
    }

    @Test
    @DisplayName("should finish a token that has expired without asking ONE ID, and ask about one that may still count")
    void shouldFinishWithoutAskingOneId_whenTheTokenHasExpired() {
        String expired = tokenThatEnds(NOW.minusSeconds(61));
        String atTheClockTolerance = tokenThatEnds(NOW.minusSeconds(60));
        waitingToken(505L, "PENDING_REVOKE", expired);
        waitingToken(506L, "PENDING_REVOKE", atTheClockTolerance);
        waitingToken(507L, "PENDING_REVOKE", tokenThatEnds(null));
        when(oneId.revokeToken(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(RevocationOutcome.RETRY_SCHEDULED);

        assertThat(service.processDueRevocations(alias -> mock(RSAPrivateKey.class), 50, null)).isEqualTo(1);

        assertThat(stored()).containsExactly("505 NONE 0 null erased",
                "506 PENDING_REVOKE 1 2026-12-01T15:00:30Z sealed", "507 PENDING_REVOKE 1 2026-12-01T15:00:30Z sealed");
        verify(oneId, times(2)).revokeToken(any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(oneId, never()).revokeToken(any(), any(), any(), any(), any(), eq(expired), any(), any(), any());
    }

    @Test
    @DisplayName("should still revoke the refresh token that came with an expired access token")
    void shouldRevokeTheRefreshToken_whenOnlyTheAccessTokenHasExpired() {
        waitingToken(508L, "PENDING_REVOKE", tokenThatEnds(NOW.minusSeconds(3600)), "refresh-508");
        when(oneId.revokeToken(any(), any(), any(), any(), any(), eq("refresh-508"), eq("refresh_token"), any(), any()))
                .thenReturn(RevocationOutcome.PERMANENT_FAILURE);

        assertThat(service.processDueRevocations(alias -> mock(RSAPrivateKey.class), 50, null)).isZero();

        assertThat(stored()).containsExactly("508 NONE 1 null erased");
        OneIdTokenCleanupQueue row = inOwnTransaction(() -> queueDao.findByGrantId(508L).orElseThrow());
        assertThat(row.getRefreshTokenStatus()).isEqualTo("EXHAUSTED");
        verify(oneId).revokeToken(any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("should ask ONE ID when the user logs out, also when the access token has expired")
    void shouldAskOneId_whenTheUserLogsOutAfterTheTokenExpired() {
        String expired = tokenThatEnds(NOW.minusSeconds(3600));
        waitingToken(509L, "HELD_BY_ACTIVE_GRANT", expired);
        oneIdAnswers(expired, RevocationOutcome.ACKNOWLEDGED);

        assertThat(service.revokeGrantTokensNow(509L, alias -> mock(RSAPrivateKey.class), Duration.ofSeconds(3), null))
                .isEqualTo(RevocationOutcome.ACKNOWLEDGED);

        assertThat(storedWhenAsked).hasSize(1);
        assertThat(stored()).containsExactly("509 ACKNOWLEDGED 0 null erased");
    }

    /** An access token as ONE ID issues it, a signed JWT; its signature plays no part here. */
    private static String tokenThatEnds(Instant expiry) {
        String claims = expiry == null ? "{}" : "{\"exp\":" + expiry.getEpochSecond() + "}";
        return Base64URL.encode("{\"alg\":\"RS256\",\"kid\":\"synthetic\"}") + "." + Base64URL.encode(claims)
                + "." + Base64URL.encode("synthetic-signature");
    }

    private void oneIdAnswers(String token, RevocationOutcome answer) {
        when(oneId.revokeToken(any(), any(), any(), any(), any(), eq(token), eq("access_token"), any(), any()))
                .thenAnswer(call -> {
                    transactionOpenWhenAsked.add(TransactionSynchronizationManager.isActualTransactionActive());
                    storedWhenAsked.add(stored());
                    return answer;
                });
    }

    /** Each row as "grant, status, attempts, next retry, token". */
    private List<String> stored() {
        return inOwnTransaction(() -> entityManager.createQuery(
                        "SELECT q FROM OneIdTokenCleanupQueue q WHERE q.deploymentId = :deployment ORDER BY q.grantId",
                        OneIdTokenCleanupQueue.class)
                .setParameter("deployment", OneIdExactBytes.toUtf8Bytes(DEPLOYMENT)).getResultList().stream()
                .map(row -> row.getGrantId() + " " + row.getAccessTokenStatus() + " " + row.getAttemptCount() + " "
                        + row.getNextRetryAt() + (row.getEncryptedAccessToken() == null ? " erased" : " sealed"))
                .toList());
    }

    private void waitingToken(long grantId, String status) {
        waitingToken(grantId, status, "token-" + grantId);
    }

    private void waitingToken(long grantId, String status, String token) {
        waitingToken(grantId, status, token, null);
    }

    private void waitingToken(long grantId, String status, String token, String refreshToken) {
        inOwnTransaction(() -> {
            OneIdTokenCleanupQueue row = new OneIdTokenCleanupQueue();
            row.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOYMENT));
            row.setGrantId(grantId);
            row.setSecurityNo(990001);
            row.setProfileGeneration(1L);
            row.setRevocationUrl("https://issuer.example.invalid/revoke");
            row.setClientId("synthetic-client");
            row.setRevocationAssertionAudience("https://issuer.example.invalid");
            row.setSigningKeyAlias("synthetic-alias");
            row.setAccessTokenStatus(status);
            row.setRefreshTokenStatus(refreshToken == null ? "NONE" : "PENDING_REVOKE");
            row.setEncryptedAccessToken(cipher.seal(new OneIdCryptoContext(DEPLOYMENT, "oneid_token_cleanup_queue",
                    "grant:" + grantId, "encrypted_access_token", "cleanup_access_token"), token));
            if (refreshToken != null) {
                row.setEncryptedRefreshToken(cipher.seal(new OneIdCryptoContext(DEPLOYMENT, "oneid_token_cleanup_queue",
                        "grant:" + grantId, "encrypted_refresh_token", "cleanup_refresh_token"), refreshToken));
            }
            row.setAttemptCount(0);
            row.setRetainUntil(NOW.plusSeconds(3600));
            row.setCreatedAt(NOW.minusSeconds(60));
            row.setUpdatedAt(NOW.minusSeconds(60));
            entityManager.persist(row);
            return row;
        });
    }

    private <T> T inOwnTransaction(Supplier<T> work) {
        TransactionTemplate own = new TransactionTemplate(transactionManager);
        own.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        return own.execute(status -> work.get());
    }
}
