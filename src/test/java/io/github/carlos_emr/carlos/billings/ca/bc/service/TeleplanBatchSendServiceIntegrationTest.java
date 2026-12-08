/*
 * Copyright (c) 2026 CARLOS Contributors.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.Date;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.Outcome;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Two Sends of one Teleplan batch upload it once (issue #7011), against a real database and real commits.
 *
 * <p>The first Send holds the batch's row while its upload is on its way. The second Send of the same batch waits
 * for it, then finds the batch sent and uploads nothing. Before the fix both read the batch as unsent and both
 * uploaded it.</p>
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("billing")
@DisplayName("TeleplanBatchSendService against the database")
class TeleplanBatchSendServiceIntegrationTest extends CarlosTestBase {

    @Autowired private ApplicationContext applicationContext;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a second Send of a batch waits for the first and then uploads nothing")
    void shouldUploadOnce_whenTwoSendsOfOneBatchOverlap() throws Exception {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var sender = applicationContext.getAutowireCapableBeanFactory().createBean(TeleplanBatchSendService.class);
        TeleplanResponse accepted = reply("SUCCESS");
        var firstUploading = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var teleplanAnswers = new CountDownLatch(1);
        var firstUploads = new AtomicInteger();
        var secondUploads = new AtomicInteger();
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(() -> sender.sendOnce(id, () -> {
                firstUploads.incrementAndGet();
                firstUploading.countDown();
                await(teleplanAnswers);
                return accepted;
            }));
            await(firstUploading);
            var second = threads.submit(() -> {
                secondStarted.countDown();
                return sender.sendOnce(id, () -> {
                    secondUploads.incrementAndGet();
                    return accepted;
                });
            });
            try {
                await(secondStarted);
                // The second Send is held on the batch's row while the first upload is still waiting for Teleplan.
                assertThatThrownBy(() -> second.get(250, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            } finally {
                teleplanAnswers.countDown();
            }

            assertThat(first.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(Outcome.SENT);
            assertThat(second.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(Outcome.ALREADY_SENT);
            assertThat(firstUploads).hasValue(1);
            assertThat(secondUploads).hasValue(0);

            BillActivity stored = tx.execute(status -> entityManager.find(BillActivity.class, id));
            assertThat(stored.getStatus()).isEqualTo("S");
            assertThat(stored.getSentDate()).isNotNull();
        } finally {
            teleplanAnswers.countDown();
            delete(tx, id);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a batch whose upload outcome is unknown is committed unsent and can be sent once later")
    void shouldLeaveTheBatchUnsent_whenTheUploadOutcomeIsUnknown() throws Exception {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var sender = applicationContext.getAutowireCapableBeanFactory().createBean(TeleplanBatchSendService.class);
        try {
            assertThat(sender.sendOnce(id, () -> null).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
            assertThat(sender.sendOnce(id, () -> reply("FAILURE")).outcome())
                    .isEqualTo(Outcome.REFUSED_BY_TELEPLAN);
            BillActivity unsent = tx.execute(status -> entityManager.find(BillActivity.class, id));
            assertThat(unsent.getStatus()).isEqualTo("A");
            assertThat(unsent.getSentDate()).isNull();

            assertThat(sender.sendOnce(id, () -> reply("SUCCESS")).outcome()).isEqualTo(Outcome.SENT);
            assertThat(sender.sendOnce(id, () -> reply("SUCCESS")).outcome()).isEqualTo(Outcome.ALREADY_SENT);
            assertThat(tx.execute(status -> entityManager.find(BillActivity.class, id)).getStatus()).isEqualTo("S");
        } finally {
            delete(tx, id);
        }
    }

    private int insertUnsentBatch(TransactionTemplate tx) {
        return tx.execute(status -> {
            BillActivity batch = new BillActivity();
            batch.setMonthCode("L");
            batch.setBatchCount(1);
            batch.setOhipFilename("H0000001_000000_001");
            batch.setHtmlFilename("H0000001_000000_001.html");
            batch.setProviderOhipNo("00001");
            batch.setGroupNo("0000");
            batch.setCreator("999998");
            batch.setUpdateDateTime(new Date());
            batch.setStatus("A");
            batch.setTotal("0.00");
            entityManager.persist(batch);
            return batch.getId();
        });
    }

    private void delete(TransactionTemplate tx, int id) {
        tx.executeWithoutResult(status -> {
            BillActivity batch = entityManager.find(BillActivity.class, id);
            if (batch != null) {
                entityManager.remove(batch);
            }
        });
    }

    private static TeleplanResponse reply(String result) {
        TeleplanResponse response = mock(TeleplanResponse.class);
        when(response.getResult()).thenReturn(result);
        return response;
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }
}
