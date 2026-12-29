/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Verifies cancellation and competing delivery/admin writes against actual persisted rows. */
@Tag("integration")
@Tag("dao")
class EReferralMessageLogDaoIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 1, 12, 0);

    @Test
    void shouldCancelOnlyOlderReconciliations_andRejectStaleCompletionOrRequeue() {
        var cfg = new Configuration().addAnnotatedClass(EReferralMessageLog.class)
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:reconciliation_" + UUID.randomUUID() + ";MODE=MySQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");
        try (var factory = cfg.buildSessionFactory(); var session = factory.openSession()) {
            var dao = new EReferralMessageLogDao();
            ReflectionTestUtils.setField(dao, "entityManager", session);
            var tx = session.beginTransaction();
            var pending = row("mh-rec-pending", "RETRY_PENDING");
            var claimed = row("mh-rec-claimed", "IN_FLIGHT");
            var dead = row("mh-rec-dead", "DEAD_LETTER");
            var other = row("mh-rec-other", "DEAD_LETTER");
            other.setServiceRequestRef("FAKE-other");
            var inbound = row("mh-rec-inbound", "RETRY_PENDING");
            inbound.setDirection("INBOUND");
            var task = row("mh-rec-task", "RETRY_PENDING");
            task.setEventCode("notify-update-process-request");
            var update = row("mh-update", "RETRY_PENDING");
            var sent = row("mh-rec-sent", "SENT");
            List.of(pending, claimed, dead, other, inbound, task, update, sent).forEach(dao::persist);
            session.flush();
            session.clear();

            assertThat(dao.cancelSupersededReconciliations("FAKE-referral", "999998", NOW)).isEqualTo(3);
            assertThat(dao.claimForDelivery(pending.getId(), NOW, NOW.plusMinutes(5))).isZero();
            assertThat(dao.completeInFlightAttempt(claimed.getId(), NOW, 200, 1, "SENT",
                    false, null, null, NOW)).isZero();
            assertThat(dao.requeueDeadLetterIfCurrent(dead.getId(), "999997", NOW)).isZero();
            assertThat(dao.findDeadLettered(10)).extracting(EReferralMessageLog::getId).containsExactly(other.getId());
            assertThat(dao.requeueDeadLetterIfCurrent(other.getId(), "999997", NOW)).isOne();
            tx.commit();
            session.clear();

            for (var old : List.of(pending, claimed, dead)) {
                var cancelled = dao.find(old.getId());
                assertThat(cancelled.getOutcome()).isEqualTo("CANCELLED");
                assertThat(cancelled.getErrorCategory()).isEqualTo("RECONCILIATION_SUPERSEDED");
                assertThat(cancelled.getNextRetryAt()).isNull();
                assertThat(cancelled.isDeadLettered()).isFalse();
                assertThat(cancelled.getLastUpdateUser()).isEqualTo("999998");
            }
            for (var unchanged : List.of(inbound, task, update, sent)) {
                assertThat(dao.find(unchanged.getId()).getOutcome()).isEqualTo(unchanged.getOutcome());
            }
            var requeued = dao.find(other.getId());
            assertThat(requeued.getOutcome()).isEqualTo("RETRY_PENDING");
            assertThat(requeued.isDeadLettered()).isFalse();
            assertThat(requeued.getRetryCount()).isZero();
            assertThat(requeued.getNextRetryAt()).isEqualTo(NOW);
            assertThat(requeued.getErrorCategory()).isNull();
            assertThat(requeued.getLastUpdateUser()).isEqualTo("999997");
        }
    }

    private static EReferralMessageLog row(String header, String outcome) {
        var log = new EReferralMessageLog();
        log.setMessageHeaderId(header);
        log.setCorrelationId(header);
        log.setServiceRequestRef("FAKE-referral");
        log.setDirection("OUTBOUND");
        log.setEventCode("notify-update-service-request");
        log.setOutcome(outcome);
        log.setDeadLettered("DEAD_LETTER".equals(outcome));
        log.setRetryCount(2);
        if (log.isDeadLettered()) {
            log.setErrorCategory("UPSTREAM_503");
        } else if (!"SENT".equals(outcome)) {
            log.setNextRetryAt(NOW);
        }
        log.setCreatedAt(NOW.minusHours(1));
        log.setLastUpdateDate(log.getCreatedAt());
        return log;
    }
}
