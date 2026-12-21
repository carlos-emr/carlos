/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billing.CA.BC.dao;

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanResponseLog;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A Teleplan reply is logged while a Send is still inside its batch transaction
 * ({@code TeleplanBatchSendService.sendOnce}). These tests run real commits and rollbacks
 * to show that the log is stored in a transaction of its own: a failed log insert leaves the Send
 * able to commit, and a Send that rolls back keeps the record of the reply. The test methods run
 * outside the base class's test transaction, so each transaction here commits or rolls back for real.
 */
@Tag("integration")
@Tag("dao")
@Tag("billing-bc")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TeleplanResponseLogOwnTransactionIntegrationTest extends CarlosTestBase {

    /** Longer than the {@code varchar(255)} result column, so the insert is refused. */
    private static final String OVERLONG_RESULT = "R".repeat(256);

    @Autowired private TeleplanResponseLogDao replies;
    @Autowired private PlatformTransactionManager transactionManager;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private String marker;

    @BeforeEach
    void markThisTestsRows() {
        marker = "own-tx-" + UUID.randomUUID();
    }

    @AfterEach
    void removeThisTestsRows() {
        tx().executeWithoutResult(status -> entityManager
                .createQuery("delete from TeleplanResponseLog l where l.transactionNo like :marker")
                .setParameter("marker", marker + "%").executeUpdate());
    }

    @Test
    void shouldPreserveTheWholeStatus_whenItExactlyFitsTheLogColumn() {
        String status = "R".repeat(255);
        replies.persistInOwnTransaction(reply("-limit", status));
        String saved = tx().execute(ignored -> entityManager.createQuery(
                        "select l.result from TeleplanResponseLog l where l.transactionNo = :key", String.class)
                .setParameter("key", marker + "-limit").getSingleResult());
        assertThat(saved).isEqualTo(status);
    }

    @Test
    void shouldLeaveTheSendCommittable_whenTheReplyLogInsertFails() {
        tx().executeWithoutResult(status -> {
            assertThatThrownBy(() -> replies.persistInOwnTransaction(reply("-refused", OVERLONG_RESULT)))
                    .isInstanceOf(RuntimeException.class);
            replies.persist(reply("-send", "SUCCESS"));
        });

        assertThat(storedTransactionNos()).containsExactly(marker + "-send");
    }

    @Test
    void shouldMarkTheSendRollbackOnly_whenAJoinedLogInsertFails() {
        // Why the log needs its own transaction: the inherited persist joins the Send's.
        assertThatThrownBy(() -> tx().executeWithoutResult(status -> {
            assertThatThrownBy(() -> replies.persist(reply("-joined", OVERLONG_RESULT)))
                    .isInstanceOf(RuntimeException.class);
        })).isInstanceOf(UnexpectedRollbackException.class);

        assertThat(storedTransactionNos()).isEmpty();
    }

    @Test
    void shouldKeepTheReplyLog_whenTheSendRollsBack() {
        tx().executeWithoutResult(status -> {
            replies.persistInOwnTransaction(reply("-reply", "SUCCESS"));
            replies.persist(reply("-send", "SUCCESS"));
            status.setRollbackOnly();
        });

        assertThat(storedTransactionNos()).containsExactly(marker + "-reply");
    }

    private TeleplanResponseLog reply(String suffix, String result) {
        TeleplanResponseLog reply = new TeleplanResponseLog();
        reply.setTransactionNo(marker + suffix);
        reply.setResult(result);
        reply.setFilename("teleplan-reply.txt");
        reply.setRealFilename("teleplan-reply.txt");
        reply.setMsgs("synthetic reply");
        return reply;
    }

    private List<String> storedTransactionNos() {
        return tx().execute(status -> entityManager
                .createQuery("select l.transactionNo from TeleplanResponseLog l where l.transactionNo like :marker"
                        + " order by l.id", String.class)
                .setParameter("marker", marker + "%").getResultList());
    }

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactionManager);
    }
}
