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

import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdNotificationOutboxDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdNotificationOutbox;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailSendException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The mail server is asked to take a notice while no database transaction is open. A slow mail
 * server then holds no connection and no locked row, and what happened to each notice is stored
 * before the next one is sent. The service runs behind the transactional proxy it has in the
 * application, on the real table. FAKE data only.
 */
@Tag("integration")
@Tag("oneid")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Sending ONE ID notices without an open transaction")
class OneIdNotificationOutboxServiceIntegrationTest extends CarlosTestBase {

    private static final String DEPLOYMENT = "synthetic-outbox-deployment";
    private static final Instant NOW = Instant.parse("2026-12-01T15:00:00Z");

    @Autowired private OneIdNotificationOutboxDao outboxDao;
    @Autowired private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final AtomicReference<Instant> time = new AtomicReference<>(NOW);
    /** What the table held, seen from another connection, each time the mail server was asked. */
    private final List<List<String>> storedWhenSent = new ArrayList<>();
    private final List<Boolean> transactionOpenWhenSent = new ArrayList<>();
    private OneIdNotificationOutboxService service;

    @BeforeEach
    void putTheServiceBehindItsProxy() {
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenAnswer(call -> time.get());
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        ProxyFactory transactional = new ProxyFactory(new OneIdNotificationOutboxService(
                outboxDao, new OneIdEnvelopeCipher(OneIdKeyring.generate(1, new SecureRandom())), clock));
        transactional.setProxyTargetClass(true);
        transactional.addAdvice(new TransactionInterceptor(
                transactionManager, new AnnotationTransactionAttributeSource()));
        service = (OneIdNotificationOutboxService) transactional.getProxy();
    }

    @AfterEach
    void removeTheRowsAgain() {
        inOwnTransaction(() -> entityManager.createQuery(
                        "DELETE FROM OneIdNotificationOutbox o WHERE o.deploymentId = :deployment")
                .setParameter("deployment", OneIdExactBytes.toUtf8Bytes(DEPLOYMENT)).executeUpdate());
    }

    @Test
    @DisplayName("should claim a notice, let the database go, and store the outcome before the next notice")
    void shouldStoreEachOutcome_beforeTheNextNoticeIsSent() {
        waitingNotice("FAKE-1");
        waitingNotice("FAKE-2");

        int delivered = service.processDueDeliveries((recipient, eventType, body) -> {
            mailServerIsAsked();
            if (body.contains("FAKE-1")) {
                throw new MailSendException("synthetic refusal");
            }
        }, 50);

        assertThat(delivered).isEqualTo(1);
        assertThat(transactionOpenWhenSent).containsExactly(false, false);
        assertThat(storedWhenSent).containsExactly(
                List.of("FAKE-1 DELIVERING 0 2026-12-01T15:05:00Z null", "FAKE-2 PENDING 0 2026-12-01T15:00:00Z null"),
                List.of("FAKE-1 PENDING 1 2026-12-01T15:02:00Z MailSendException",
                        "FAKE-2 DELIVERING 0 2026-12-01T15:05:00Z null"));
        assertThat(stored()).containsExactly(
                "FAKE-1 PENDING 1 2026-12-01T15:02:00Z MailSendException", "FAKE-2 SENT 1 null null");
    }

    @Test
    @DisplayName("should leave the other notices for the next cycle when the mail server takes long to fail")
    void shouldStopSending_whenTheMailServerIsSlow() {
        waitingNotice("FAKE-1");
        waitingNotice("FAKE-2");
        waitingNotice("FAKE-3");
        waitingNotice("FAKE-4");

        int delivered = service.processDueDeliveries((recipient, eventType, body) -> {
            mailServerIsAsked();
            time.updateAndGet(before -> before.plus(Duration.ofSeconds(40)));
            throw new MailSendException("synthetic time-out");
        }, 50);

        assertThat(delivered).isZero();
        assertThat(storedWhenSent).hasSize(2);
        // The claim and the waiting time count from the moment each notice was tried.
        assertThat(storedWhenSent.get(1)).contains("FAKE-2 DELIVERING 0 2026-12-01T15:05:40Z null");
        assertThat(stored()).containsExactly(
                "FAKE-1 PENDING 1 2026-12-01T15:02:40Z MailSendException",
                "FAKE-2 PENDING 1 2026-12-01T15:03:20Z MailSendException",
                "FAKE-3 PENDING 0 2026-12-01T15:00:00Z null",
                "FAKE-4 PENDING 0 2026-12-01T15:00:00Z null");
    }

    @Test
    void shouldRequireManualReview_whenRelayAcceptanceIsUnconfirmed() {
        waitingNotice("FAKE-1");
        service.processDueDeliveries((recipient, eventType, body) -> {
            throw new EmailSendingException(EmailSendingException.Reason.UNCONFIRMED, 0, "synthetic", null);
        }, 50);

        assertThat(stored()).containsExactly("FAKE-1 EXHAUSTED 1 null UNCONFIRMED");
        time.set(NOW.plus(Duration.ofDays(1)));
        service.processDueDeliveries((recipient, eventType, body) -> mailServerIsAsked(), 50);
        assertThat(storedWhenSent).isEmpty();

        var notices = service.findUnsentNotices(DEPLOYMENT);
        assertThat(notices).singleElement().matches(OneIdNotificationOutboxService.UnsentNotice::unconfirmed);
        assertThat(service.requeueExhaustedNotification(DEPLOYMENT, notices.getFirst().outboxId())).contains(990001);
        assertThat(service.processDueDeliveries((recipient, eventType, body) -> mailServerIsAsked(), 50)).isOne();
        assertThat(stored()).containsExactly("FAKE-1 SENT 1 null null");
    }

    @Test
    void shouldRetainBackoff_whenRelayExplicitlyRefusesOneIdNotice() {
        waitingNotice("FAKE-1");
        service.processDueDeliveries((recipient, eventType, body) -> {
            throw new EmailSendingException(EmailSendingException.Reason.REFUSED, 451, "synthetic", null);
        }, 50);
        assertThat(stored()).containsExactly("FAKE-1 PENDING 1 2026-12-01T15:02:00Z EmailSendingException");
    }

    private void mailServerIsAsked() {
        transactionOpenWhenSent.add(TransactionSynchronizationManager.isActualTransactionActive());
        storedWhenSent.add(stored());
    }

    private void waitingNotice(String key) {
        service.enqueueInTransaction(DEPLOYMENT, key, 990001, "ACCOUNT_LINKED",
                "fake.clinician@example.invalid", "FAKE notice " + key);
    }

    /** Each row as "key, status, attempts, next try, last error". */
    private List<String> stored() {
        return inOwnTransaction(() -> entityManager.createQuery(
                        "SELECT o FROM OneIdNotificationOutbox o WHERE o.deploymentId = :deployment "
                                + "ORDER BY o.idempotencyKey", OneIdNotificationOutbox.class)
                .setParameter("deployment", OneIdExactBytes.toUtf8Bytes(DEPLOYMENT)).getResultList().stream()
                .map(row -> row.getIdempotencyKey() + " " + row.getStatus() + " " + row.getAttemptCount() + " "
                        + row.getNextRetryAt() + " " + row.getLastErrorCode())
                .toList());
    }

    private <T> T inOwnTransaction(Supplier<T> work) {
        TransactionTemplate own = new TransactionTemplate(transactionManager);
        own.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        return own.execute(status -> work.get());
    }
}
