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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanNotSentException;
import io.github.carlos_emr.carlos.billings.ca.bc.data.TeleplanUnconfirmedSendDao;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.Outcome;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.SendResult;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.hibernate.Timeouts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A Teleplan batch is uploaded at most once (issue #7011).
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("billing")
@DisplayName("TeleplanBatchSendService")
class TeleplanBatchSendServiceUnitTest {

    private EntityManager entityManager;
    private InMemoryRecords records;
    private TeleplanBatchSendService service;
    private BillActivity batch;
    private AtomicInteger uploads;

    @BeforeEach
    void setUp() {
        entityManager = mock(EntityManager.class);
        records = new InMemoryRecords();
        service = new TeleplanBatchSendService(records);
        ReflectionTestUtils.setField(service, "entityManager", entityManager);
        batch = new BillActivity();
        batch.setStatus("A");
        when(entityManager.find(BillActivity.class, 7, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT)).thenReturn(batch);
        uploads = new AtomicInteger();
    }

    @Test
    @DisplayName("an accepted upload marks the batch sent, after locking its row without waiting")
    void shouldMarkTheBatchSent_whenTeleplanAcceptsTheUpload() {
        SendResult result = service.sendOnce(7, null, replying("SUCCESS", null));

        assertThat(result.outcome()).isEqualTo(Outcome.SENT);
        assertThat(uploads).hasValue(1);
        assertThat(batch.getStatus()).isEqualTo("S");
        assertThat(batch.getSentDate()).isNotNull();
        verify(entityManager).find(BillActivity.class, 7, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT);
    }

    @Test
    @DisplayName("a batch already sent is not uploaded again")
    void shouldNotUpload_whenTheBatchIsAlreadySent() {
        batch.setStatus("S");

        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.ALREADY_SENT);
        assertThat(uploads).hasValue(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"D", ""})
    @DisplayName("a deleted batch is not found and not uploaded")
    void shouldNotUpload_whenTheBatchIsNeitherUnsentNorSent(String status) {
        batch.setStatus(status);

        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.NOT_FOUND);
        assertThat(uploads).hasValue(0);
        assertThat(batch.getStatus()).isEqualTo(status);
    }

    @Test
    @DisplayName("a missing batch is not found and nothing is uploaded")
    void shouldNotUpload_whenTheBatchIsMissing() {
        assertThat(service.sendOnce(8, null, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.NOT_FOUND);
        assertThat(uploads).hasValue(0);
    }

    @Test
    @DisplayName("Teleplan's refusal leaves the batch unsent with its messages")
    void shouldLeaveTheBatchUnsent_whenTeleplanRefusesTheUpload() {
        SendResult result = service.sendOnce(7, null, replying("FAILURE", "Invalid file"));

        assertThat(result).isEqualTo(new SendResult(Outcome.REFUSED_BY_TELEPLAN, "Invalid file"));
        assertThat(batch.getStatus()).isEqualTo("A");
        assertThat(batch.getSentDate()).isNull();
    }

    @Test
    @DisplayName("no reply at all is an unknown outcome, never a refusal, and the batch stays unsent")
    void shouldReportUnknown_whenTeleplanGivesNoReply() {
        SendResult result = service.sendOnce(7, null, () -> {
            uploads.incrementAndGet();
            return null;
        });

        assertThat(result.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
        assertThat(batch.getStatus()).isEqualTo("A");
    }

    @Test
    @DisplayName("a reply without a result line is an unknown outcome")
    void shouldReportUnknown_whenTheReplyHasNoResult() {
        assertThat(service.sendOnce(7, null, replying(null, null)).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
        assertThat(batch.getStatus()).isEqualTo("A");
    }

    @Test
    @DisplayName("an upload that fails part way is an unknown outcome, reported rather than thrown")
    void shouldReportUnknown_whenTheUploadThrows() {
        SendResult result = service.sendOnce(7, null, () -> {
            uploads.incrementAndGet();
            throw new IOException("synthetic read timeout");
        });

        assertThat(result.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
        assertThat(uploads).hasValue(1);
        assertThat(batch.getStatus()).isEqualTo("A");
    }

    @Test
    @DisplayName("an upload that never reached Teleplan is reported as not sent, and the batch stays unsent")
    void shouldReportNotSent_whenTheUploadNeverReachedTeleplan() {
        SendResult result = service.sendOnce(7, null, () -> {
            uploads.incrementAndGet();
            throw new TeleplanNotSentException(new java.net.ConnectException("synthetic connection refused"));
        });

        assertThat(result).isEqualTo(new SendResult(Outcome.NOT_SENT, null));
        assertThat(uploads).hasValue(1);
        assertThat(batch.getStatus()).isEqualTo("A");
        assertThat(batch.getSentDate()).isNull();
    }

    @Test
    @DisplayName("after an upload of unknown outcome only a Send again naming it uploads, and sending clears it")
    void shouldUploadOnlyForTheSendAgainNamingIt_afterAnUploadOfUnknownOutcome() {
        assertThat(service.sendOnce(7, null, replying(null, null)).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
        TeleplanBatchSendService.UnconfirmedSend unconfirmed = service.unconfirmedSends().get(7);
        assertThat(unconfirmed).isNotNull();
        assertThat(unconfirmed.at()).isNotNull();

        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome())
                .isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
        assertThat(service.sendOnce(7, unconfirmed.attempt() - 1, replying("SUCCESS", null)).outcome())
                .isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
        assertThat(uploads).hasValue(1);
        assertThat(batch.getStatus()).isEqualTo("A");

        assertThat(service.sendOnce(7, unconfirmed.attempt(), replying("SUCCESS", null)).outcome())
                .isEqualTo(Outcome.SENT);
        assertThat(uploads).hasValue(2);
        assertThat(service.unconfirmedSends()).isEmpty();
    }

    @Test
    @DisplayName("a second unknown outcome gets a new number, so a Send again offered for the first is refused")
    void shouldRefuseASendAgainForAnOlderUpload_whenALaterOneIsAlsoUnconfirmed() {
        service.sendOnce(7, null, replying(null, null));
        long first = service.unconfirmedSends().get(7).attempt();
        assertThat(service.sendOnce(7, first, () -> {
            uploads.incrementAndGet();
            throw new IOException("synthetic read timeout");
        }).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
        long second = service.unconfirmedSends().get(7).attempt();

        assertThat(second).isNotEqualTo(first);
        assertThat(service.sendOnce(7, first, replying("SUCCESS", null)).outcome())
                .isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
        assertThat(uploads).hasValue(2);
    }

    @Test
    @DisplayName("an upload that reached nothing or that Teleplan refused leaves the earlier warning in place")
    void shouldKeepTheEarlierWarning_whenTheSendAgainDoesNotSendTheBatch() {
        service.sendOnce(7, null, replying(null, null));
        TeleplanBatchSendService.UnconfirmedSend unconfirmed = service.unconfirmedSends().get(7);

        assertThat(service.sendOnce(7, unconfirmed.attempt(), replying("FAILURE", "Invalid file")).outcome())
                .isEqualTo(Outcome.REFUSED_BY_TELEPLAN);
        assertThat(service.sendOnce(7, unconfirmed.attempt(), () -> {
            throw new TeleplanNotSentException(new java.net.ConnectException("synthetic connection refused"));
        }).outcome()).isEqualTo(Outcome.NOT_SENT);

        assertThat(service.unconfirmedSends()).containsEntry(7, unconfirmed);
    }

    @Test
    @DisplayName("a recorded upload of a batch blocks a plain Send of that batch only")
    void shouldBlockOnlyThatBatch_whenAnUploadOfItIsRecorded() {
        BillActivity other = new BillActivity();
        other.setStatus("A");
        when(entityManager.find(BillActivity.class, 8, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT))
                .thenReturn(other);

        records.addCommitted(7, 42L, new Date(1_000L));

        assertThat(service.unconfirmedSends()).containsOnlyKeys(7)
                .containsEntry(7, new TeleplanBatchSendService.UnconfirmedSend(42L, new Date(1_000L)));
        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome())
                .isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
        assertThat(service.sendOnce(8, null, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.SENT);
        assertThat(records.rows).extracting(TeleplanUnconfirmedSendDao.Row::batchId).containsExactly(7);
    }

    @Test
    @DisplayName("a batch found sent or gone drops its warning")
    void shouldDropTheWarning_whenTheBatchIsAlreadySentOrGone() {
        records.addCommitted(7, 42L, new Date());
        batch.setStatus("S");
        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.ALREADY_SENT);
        assertThat(service.unconfirmedSends()).isEmpty();

        records.addCommitted(7, 43L, new Date());
        batch.setStatus("D");
        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.NOT_FOUND);
        assertThat(service.unconfirmedSends()).isEmpty();
        assertThat(uploads).hasValue(0);
    }

    @Test
    @DisplayName("the upload is recorded before it starts, under a number the page can carry unchanged")
    void shouldRecordTheUpload_beforeItStarts() {
        List<TeleplanUnconfirmedSendDao.Row> seenByTheUpload = new ArrayList<>();
        SendResult result = service.sendOnce(7, null, () -> {
            seenByTheUpload.addAll(records.findByBatch(7));
            uploads.incrementAndGet();
            return null;
        });

        assertThat(result.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
        assertThat(seenByTheUpload).hasSize(1);
        long attempt = seenByTheUpload.getFirst().attempt();
        assertThat(attempt).isPositive().isLessThan(TeleplanBatchSendService.ATTEMPT_BOUND);
        assertThat(service.unconfirmedSends().get(7).attempt()).isEqualTo(attempt);
    }

    @Test
    @DisplayName("an upload settled by Teleplan or never sent leaves no record of its own")
    void shouldRemoveItsRecord_whenTheUploadIsSettledWithoutSending() {
        assertThat(service.sendOnce(7, null, replying("FAILURE", "Invalid file")).outcome())
                .isEqualTo(Outcome.REFUSED_BY_TELEPLAN);
        assertThat(records.rows).isEmpty();

        assertThat(service.sendOnce(7, null, () -> {
            throw new TeleplanNotSentException(new java.net.ConnectException("synthetic connection refused"));
        }).outcome()).isEqualTo(Outcome.NOT_SENT);
        assertThat(records.rows).isEmpty();
    }

    @Test
    @DisplayName("a second upload of unknown outcome replaces the first one's record")
    void shouldKeepOnlyTheNewestRecord_whenASendAgainIsAlsoUnconfirmed() {
        service.sendOnce(7, null, replying(null, null));
        long first = service.unconfirmedSends().get(7).attempt();

        service.sendOnce(7, first, replying(null, null));

        assertThat(records.rows).hasSize(1);
        assertThat(records.rows.getFirst().attempt()).isNotEqualTo(first);
    }

    @Test
    @DisplayName("when marking the batch sent fails, the upload's record stays and a plain Send is refused")
    void shouldKeepTheRecord_whenTheBatchCannotBeMarkedSent() {
        records.failDeletes = true;
        var upload = replying("SUCCESS", null);

        assertThatThrownBy(() -> service.sendOnce(7, null, upload))
                .isInstanceOf(IllegalStateException.class);
        assertThat(uploads).hasValue(1);
        assertThat(records.rows).hasSize(1);

        records.failDeletes = false;
        batch.setStatus("A");
        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome())
                .isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
        assertThat(uploads).hasValue(1);
    }

    @Test
    @DisplayName("an unconfirmed upload's time cannot be changed through the record")
    void shouldCopyTheTime_forAnUnconfirmedUpload() {
        java.util.Date at = new java.util.Date(1_000L);
        TeleplanBatchSendService.UnconfirmedSend unconfirmed = new TeleplanBatchSendService.UnconfirmedSend(5L, at);

        at.setTime(2_000L);
        unconfirmed.at().setTime(3_000L);

        assertThat(unconfirmed.at()).hasTime(1_000L);
    }

    @Test
    @DisplayName("the send runs in one transaction, so the lock is held until the batch is marked sent")
    void shouldRunInOneTransaction_forTheWholeSend() throws Exception {
        assertThat(TeleplanBatchSendService.class.getMethod("sendOnce", int.class, Long.class,
                TeleplanBatchSendService.BatchUpload.class).getAnnotation(Transactional.class)).isNotNull();
    }

    /**
     * The records, held in memory. Rows added are "committed" at once and stay whatever happens to the Send; a delete
     * can be made to fail, as the sending transaction's commit can.
     */
    static final class InMemoryRecords extends TeleplanUnconfirmedSendDao {
        final List<Row> rows = new ArrayList<>();
        boolean failDeletes;
        private int nextId = 1;

        @Override
        public List<Row> findByBatch(int batchId) {
            return rows.stream().filter(row -> row.batchId() == batchId).toList();
        }

        @Override
        public List<Row> findAll() {
            return List.copyOf(rows);
        }

        @Override
        public Row addCommitted(int batchId, long attempt, Date at) {
            Row row = new Row(nextId++, batchId, attempt, at);
            rows.add(row);
            return row;
        }

        @Override
        public void delete(Collection<Integer> ids) {
            if (failDeletes && !ids.isEmpty()) {
                throw new IllegalStateException("synthetic commit failure");
            }
            rows.removeIf(row -> ids.contains(row.id()));
        }
    }

    private TeleplanBatchSendService.BatchUpload replying(String result, String messages) {
        TeleplanResponse response = mock(TeleplanResponse.class);
        when(response.getResult()).thenReturn(result);
        when(response.getMsgs()).thenReturn(messages);
        return () -> {
            uploads.incrementAndGet();
            return response;
        };
    }
}
