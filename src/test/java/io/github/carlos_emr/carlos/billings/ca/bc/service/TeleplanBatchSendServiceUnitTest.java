/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanAPI;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanNotSentException;
import io.github.carlos_emr.carlos.billings.ca.bc.data.TeleplanUnconfirmedSendDao;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.Outcome;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.SendResult;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.PessimisticLockException;
import org.hibernate.Timeouts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
    private BillActivityDao batches;
    private InMemoryRecords records;
    private TeleplanBatchSendService service;
    private BillActivity batch;
    private AtomicInteger uploads;

    @BeforeEach
    void setUp() {
        entityManager = mock(EntityManager.class);
        batches = mock(BillActivityDao.class);
        records = new InMemoryRecords();
        service = new TeleplanBatchSendService(records, batches, mock(PlatformTransactionManager.class));
        ReflectionTestUtils.setField(service, "entityManager", entityManager);
        batch = lockable(7, "A");
        uploads = new AtomicInteger();
    }

    /** A batch the service finds, locked, under {@code id}. */
    private BillActivity lockable(int id, String status) {
        BillActivity found = new BillActivity();
        ReflectionTestUtils.setField(found, "id", id);
        found.setStatus(status);
        when(entityManager.find(BillActivity.class, id, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT))
                .thenReturn(found);
        when(entityManager.find(BillActivity.class, id, LockModeType.PESSIMISTIC_WRITE)).thenReturn(found);
        return found;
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

    /**
     * A trailer whose result is blank, or one Teleplan does not give for an upload, confirms nothing. Taken as a
     * refusal, the upload's record was deleted, and a plain Send could upload claims Teleplan may have accepted
     * (CodeRabbit on #7019): it is an unknown outcome, and the record stays.
     */
    @ParameterizedTest(name = "result \"{0}\"")
    @ValueSource(strings = {"", " ", "EXPIRED.PASSWORD", "failure"})
    @DisplayName("a result that neither accepts nor refuses the upload is an unknown outcome, and its record stays")
    void shouldReportUnknownAndKeepTheRecord_whenTheResultIsNeitherSuccessNorFailure(String result) {
        SendResult sent = service.sendOnce(7, null, replying(result, "Synthetic message"));

        assertThat(sent.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
        assertThat(batch.getStatus()).isEqualTo("A");
        assertThat(batch.getSentDate()).isNull();
        assertThat(records.rows).extracting(TeleplanUnconfirmedSendDao.Row::batchId).containsExactly(7);
    }

    @Test
    @DisplayName("Teleplan's refusal settles the upload: its record is removed")
    void shouldRemoveTheRecord_whenTeleplanRefusesTheUpload() {
        service.sendOnce(7, null, replying("FAILURE", "Invalid file"));

        assertThat(records.rows).isEmpty();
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
        lockable(8, "A");

        records.add(7, 42L, Instant.ofEpochMilli(1_000L));

        assertThat(service.unconfirmedSends()).containsOnlyKeys(7)
                .containsEntry(7, new TeleplanBatchSendService.UnconfirmedSend(42L, Instant.ofEpochMilli(1_000L), true));
        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome())
                .isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
        assertThat(service.sendOnce(8, null, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.SENT);
        assertThat(records.rows).extracting(TeleplanUnconfirmedSendDao.Row::batchId).containsExactly(7);
    }

    @Test
    @DisplayName("a batch found sent or gone drops its warning")
    void shouldDropTheWarning_whenTheBatchIsAlreadySentOrGone() {
        records.add(7, 42L, Instant.now());
        batch.setStatus("S");
        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.ALREADY_SENT);
        assertThat(service.unconfirmedSends()).isEmpty();

        records.add(7, 43L, Instant.now());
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
    @DisplayName("when marking the batch sent fails, the upload's record stays and every Send is refused")
    void shouldKeepTheRecord_whenTheBatchCannotBeMarkedSent() {
        records.failDeletes = true;
        var upload = replying("SUCCESS", null);

        assertThatThrownBy(() -> service.sendOnce(7, null, upload))
                .isInstanceOf(IllegalStateException.class);
        assertThat(uploads).hasValue(1);
        assertThat(records.rows).hasSize(1);
        long attempt = records.rows.getFirst().attempt();

        // Not marked ended: the page shows the upload as under way and every Send of the batch is refused.
        records.failDeletes = false;
        batch.setStatus("A");
        assertThat(service.unconfirmedSends().get(7).ended()).isFalse();
        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome())
                .isEqualTo(Outcome.UPLOAD_IN_PROGRESS);
        assertThat(service.sendOnce(7, attempt, replying("SUCCESS", null)).outcome())
                .isEqualTo(Outcome.UPLOAD_IN_PROGRESS);

        // The controller marks it ended, as it does when settling an upload failed: then only Send again uploads.
        service.settleFailedSend(7, attempt, true);
        assertThat(service.unconfirmedSends().get(7).ended()).isTrue();
        assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome())
                .isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
        assertThat(uploads).hasValue(1);
        assertThat(service.sendOnce(7, attempt, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.SENT);
        assertThat(uploads).hasValue(2);
    }

    @Test
    @DisplayName("an unconfirmed upload always has a time")
    void shouldRefuseARecord_withoutATime() {
        assertThatThrownBy(() -> new TeleplanBatchSendService.UnconfirmedSend(5L, null, true))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new TeleplanUnconfirmedSendDao.Row(1, 7, 5L, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("a batch another Send holds is refused as busy, before anything is recorded or uploaded")
    void shouldRefuseAsBusy_whenAnotherSendHoldsTheBatch() {
        when(entityManager.find(BillActivity.class, 7, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT))
                .thenThrow(new PessimisticLockException("synthetic lock held"));

        assertThatThrownBy(() -> service.sendOnce(7, null, replying("SUCCESS", null)))
                .isInstanceOf(TeleplanBatchSendService.BatchBusyException.class)
                .hasCauseInstanceOf(PessimisticLockException.class);
        assertThat(uploads).hasValue(0);
        assertThat(records.rows).isEmpty();
    }

    @Test
    @DisplayName("any other failure to read the batch is thrown as it is, not as busy")
    void shouldThrowTheFailureAsItIs_whenTheBatchCannotBeRead() {
        PersistenceException unavailable = new PersistenceException("synthetic: database unavailable");
        when(entityManager.find(BillActivity.class, 7, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT))
                .thenThrow(unavailable);

        assertThatThrownBy(() -> service.sendOnce(7, null, replying("SUCCESS", null))).isSameAs(unavailable);
        assertThat(uploads).hasValue(0);
        assertThat(records.rows).isEmpty();
    }

    static Stream<Arguments> lockFailures() {
        SQLException nowait = new SQLException("synthetic lock wait timeout", "HY000", 1205);
        return Stream.of(
                Arguments.of(new PessimisticLockException("synthetic"), true),
                Arguments.of(new LockTimeoutException("synthetic"), true),
                Arguments.of(new PersistenceException(
                        new org.hibernate.PessimisticLockException("synthetic", nowait, "select")), true),
                Arguments.of(new org.hibernate.exception.LockTimeoutException("synthetic", nowait, "select"), true),
                Arguments.of(new CannotAcquireLockException("synthetic"), true),
                Arguments.of(new PersistenceException("synthetic", nowait), false),
                Arguments.of(new IllegalStateException("synthetic"), false));
    }

    @ParameterizedTest
    @MethodSource("lockFailures")
    @DisplayName("only a lock failure, however it is wrapped, counts as another Send holding the batch")
    void shouldTellALockConflict_fromOtherFailures(RuntimeException failure, boolean conflict) {
        assertThat(TeleplanBatchSendService.isLockConflict(failure)).isEqualTo(conflict);
    }




    @ParameterizedTest
    @ValueSource(strings = {"missing", "deleted", "renamed"})
    @DisplayName("a late reply cannot settle a missing, deleted or reassigned batch")
    void shouldKeepTheWarning_whenTheBatchChangesDuringUpload(String change) {
        batch.setOhipFilename("original");
        var result = service.sendOnce(7, null, () -> {
            switch (change) {
                case "missing" -> when(entityManager.find(BillActivity.class, 7,
                        LockModeType.PESSIMISTIC_WRITE)).thenReturn(null);
                case "deleted" -> batch.setStatus("D");
                case "renamed" -> batch.setOhipFilename("new");
            }
            return replying("SUCCESS", null).upload();
        });
        assertThat(result.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
        assertThat(batch.getSentDate()).isNull();
        assertThat(records.rows).hasSize(1);
    }

    @Test
    @DisplayName("recovery of an expired attempt cannot invalidate a successful retry")
    void shouldSettleTheRetry_whenTheEarlierAttemptIsMarkedEndedDuringUpload() {
        records.add(7, 42L, Instant.now().minus(TeleplanBatchSendService.ENDED_AFTER));
        var result = service.sendOnce(7, 42L, () -> {
            service.settleFailedSend(7, 42L, true);
            assertThat(records.rows.getFirst().endedAt()).isNotNull();
            return replying("SUCCESS", null).upload();
        });
        assertThat(result.outcome()).isEqualTo(Outcome.SENT);
        assertThat(batch.getStatus()).isEqualTo("S");
        assertThat(records.rows).isEmpty();
    }

    @Nested
    @DisplayName("an upload that may still be on its way")
    class UploadUnderWay {

        @Test
        @DisplayName("refuses every Send of the batch, Send again for it included, until it has ended")
        void shouldRefuseEverySend_whileAnUploadMayStillBeOnItsWay() {
            records.add(7, 42L, Instant.now());

            assertThat(service.unconfirmedSends().get(7).ended()).isFalse();
            assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome())
                    .isEqualTo(Outcome.UPLOAD_IN_PROGRESS);
            assertThat(service.sendOnce(7, 42L, replying("SUCCESS", null)).outcome())
                    .isEqualTo(Outcome.UPLOAD_IN_PROGRESS);
            assertThat(uploads).hasValue(0);
            assertThat(records.rows).hasSize(1);
        }

        @Test
        @DisplayName("is taken to have ended once it started fifteen minutes ago, and not a minute before")
        void shouldTakeTheUploadAsEnded_onceItStartedFifteenMinutesAgo() {
            records.add(7, 42L, Instant.now().minus(TeleplanBatchSendService.ENDED_AFTER).plus(Duration.ofMinutes(1)));
            assertThat(service.unconfirmedSends().get(7).ended()).isFalse();
            assertThat(service.sendOnce(7, 42L, replying("SUCCESS", null)).outcome())
                    .isEqualTo(Outcome.UPLOAD_IN_PROGRESS);

            records.rows.clear();
            records.add(7, 43L, Instant.now().minus(TeleplanBatchSendService.ENDED_AFTER));
            assertThat(service.unconfirmedSends().get(7).ended()).isTrue();
            assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome())
                    .isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
            assertThat(service.sendOnce(7, 43L, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.SENT);
            assertThat(uploads).hasValue(1);
        }

        @Test
        @DisplayName("is marked ended as soon as its outcome is unknown, so its window offers Send again at once")
        void shouldMarkTheUploadEnded_whenItsOutcomeIsUnknown() {
            assertThat(service.sendOnce(7, null, replying(null, null)).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);

            assertThat(records.rows).singleElement()
                    .satisfies(row -> assertThat(row.endedAt()).isNotNull().isAfterOrEqualTo(row.at()));
            assertThat(service.unconfirmedSends().get(7).ended()).isTrue();
        }

        @Test
        @DisplayName("settling a failed Send's started upload marks only that upload's records, of every batch naming the file")
        void shouldMarkOnlyTheFailedSendsUpload_whenItsUploadStarted() {
            BillActivity stored = new BillActivity();
            ReflectionTestUtils.setField(stored, "id", 7);
            when(entityManager.find(BillActivity.class, 7)).thenReturn(stored);
            when(batches.findSameExportClaimFileIds(stored)).thenReturn(List.of(8));
            Instant earlierEnd = Instant.ofEpochMilli(5_000L);
            records.add(7, 42L, Instant.ofEpochMilli(1_000L));
            records.markEnded(List.of(1), earlierEnd);
            records.add(7, 42L, Instant.now());
            records.add(8, 42L, Instant.now());
            // Another Send's upload of the same file, not yet ended: this Send's failure says nothing about it.
            records.add(7, 43L, Instant.now());
            records.add(9, 42L, Instant.now());

            service.settleFailedSend(7, 42L, true);

            assertThat(records.rows).extracting(TeleplanUnconfirmedSendDao.Row::batchId,
                            TeleplanUnconfirmedSendDao.Row::attempt, row -> row.endedAt() != null)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple(7, 42L, true),
                            org.assertj.core.groups.Tuple.tuple(7, 42L, true),
                            org.assertj.core.groups.Tuple.tuple(8, 42L, true),
                            org.assertj.core.groups.Tuple.tuple(7, 43L, false),
                            org.assertj.core.groups.Tuple.tuple(9, 42L, false));
            assertThat(records.rows.getFirst().endedAt()).isEqualTo(earlierEnd);
        }

        @Test
        @DisplayName("settling a failed Send whose upload never started removes that upload's records only")
        void shouldRemoveOnlyTheFailedSendsRecords_whenItsUploadNeverStarted() {
            BillActivity stored = new BillActivity();
            ReflectionTestUtils.setField(stored, "id", 7);
            when(entityManager.find(BillActivity.class, 7)).thenReturn(stored);
            when(batches.findSameExportClaimFileIds(stored)).thenReturn(List.of(8));
            records.add(7, 42L, Instant.now());
            records.add(8, 42L, Instant.now());
            records.add(7, 43L, Instant.now());

            service.settleFailedSend(7, 42L, false);

            assertThat(records.rows).extracting(TeleplanUnconfirmedSendDao.Row::batchId,
                            TeleplanUnconfirmedSendDao.Row::attempt, row -> row.endedAt() != null)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple(7, 43L, false));
            assertThat(service.unconfirmedSends().get(7).attempt()).isEqualTo(43L);
        }

        @Test
        @DisplayName("settling a failed Send of a batch that is gone settles its own records only")
        void shouldMarkOnlyItsOwnRecords_whenTheBatchIsGone() {
            records.add(7, 42L, Instant.now());

            service.settleFailedSend(7, 42L, true);

            assertThat(records.rows.getFirst().endedAt()).isNotNull();
            verify(batches, never()).findSameExportClaimFileIds(org.mockito.ArgumentMatchers.any());
        }

        @Test
        @DisplayName("the page is told the upload number once its records are committed, before the upload starts")
        void shouldReportTheRecordedAttempt_beforeTheUploadStarts() {
            var reported = new java.util.concurrent.atomic.AtomicLong();
            var seenAtUpload = new java.util.concurrent.atomic.AtomicLong();
            var answer = replying("SUCCESS", null);

            SendResult result = service.sendOnce(7, null, () -> {
                seenAtUpload.set(reported.get());
                assertThat(records.rows).extracting(TeleplanUnconfirmedSendDao.Row::attempt)
                        .containsExactly(reported.get());
                return answer.upload();
            }, reported::set);

            assertThat(result.outcome()).isEqualTo(Outcome.SENT);
            assertThat(seenAtUpload.get()).isNotZero().isEqualTo(reported.get());
        }
    }

    @Nested
    @DisplayName("a claim file other batches also name")
    class SharedClaimFile {

        private BillActivity second;
        private BillActivity third;

        @BeforeEach
        void setUpTheGroupExport() {
            second = lockable(8, "A");
            third = lockable(9, "A");
            when(batches.findSameExportClaimFileIds(batch)).thenReturn(List.of(8, 9));
        }

        @Test
        @DisplayName("an accepted upload marks every batch naming the file sent, locked in order before the upload")
        void shouldMarkEveryBatchSent_whenTeleplanAcceptsTheSharedFile() {
            assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.SENT);

            assertThat(uploads).hasValue(1);
            assertThat(List.of(batch, second, third)).allSatisfy(each -> assertThat(each.getStatus()).isEqualTo("S"));
            Date sentDate = batch.getSentDate();
            assertThat(sentDate).isNotNull();
            assertThat(second.getSentDate()).isEqualTo(sentDate);
            assertThat(third.getSentDate()).isEqualTo(sentDate);
            var order = inOrder(entityManager, batches);
            order.verify(entityManager).find(BillActivity.class, 7, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT);
            order.verify(batches).findSameExportClaimFileIds(batch);
            order.verify(entityManager).find(BillActivity.class, 8, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT);
            order.verify(entityManager).find(BillActivity.class, 9, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT);
            assertThat(records.rows).isEmpty();
        }

        @Test
        @DisplayName("a missing sibling record prevents settlement of the entire file")
        void shouldPreserveTheRemainingRecords_whenPartOfTheClaimDisappears() {
            var result = service.sendOnce(7, null, () -> {
                records.rows.removeIf(row -> row.batchId() == 8);
                return replying("SUCCESS", null).upload();
            });
            assertThat(result.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
            assertThat(List.of(batch, second, third)).allSatisfy(each -> assertThat(each.getStatus()).isEqualTo("A"));
            assertThat(service.unconfirmedSends()).containsOnlyKeys(7, 9);
        }

        @Test
        @DisplayName("a file already sent with another batch is not uploaded again, and this batch is marked sent")
        void shouldNotUploadAgain_whenAnotherBatchNamingTheFileIsSent() {
            Date sentBefore = new Date(1_000_000L);
            third.setStatus("S");
            third.setSentDate(sentBefore);

            assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome())
                    .isEqualTo(Outcome.ALREADY_SENT);

            assertThat(uploads).hasValue(0);
            assertThat(batch.getStatus()).isEqualTo("S");
            assertThat(batch.getSentDate()).isEqualTo(sentBefore);
            assertThat(second.getSentDate()).isEqualTo(sentBefore);
            assertThat(third.getSentDate()).isEqualTo(sentBefore);
        }

        @Test
        @DisplayName("an upload of unknown outcome warns beside every batch naming the file, under one number")
        void shouldWarnBesideEveryBatch_whenTheSharedFilesOutcomeIsUnknown() {
            assertThat(service.sendOnce(7, null, replying(null, null)).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);

            var warnings = service.unconfirmedSends();
            assertThat(warnings).containsOnlyKeys(7, 8, 9);
            long attempt = warnings.get(7).attempt();
            assertThat(warnings.values()).allSatisfy(each -> {
                assertThat(each.attempt()).isEqualTo(attempt);
                assertThat(each.ended()).isTrue();
            });

            // A plain Send of another batch naming the file is refused because of the warnings beside the batches it
            // shares the file with, even with its own warning gone; Send again beside it uploads the file once.
            when(batches.findSameExportClaimFileIds(third)).thenReturn(List.of(7, 8));
            records.rows.removeIf(row -> row.batchId() == 9);
            assertThat(service.sendOnce(9, null, replying("SUCCESS", null)).outcome())
                    .isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
            assertThat(uploads).hasValue(1);
            assertThat(service.sendOnce(9, attempt, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.SENT);
            assertThat(uploads).hasValue(2);
            assertThat(List.of(batch, second, third)).allSatisfy(each -> assertThat(each.getStatus()).isEqualTo("S"));
            assertThat(records.rows).isEmpty();
        }

        @Test
        @DisplayName("a record on another batch naming the file blocks a Send of this one")
        void shouldRefuseTheSend_whenAnotherBatchNamingTheFileHasAnUnsettledUpload() {
            records.add(8, 42L, Instant.now());

            assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome())
                    .isEqualTo(Outcome.UPLOAD_IN_PROGRESS);
            assertThat(uploads).hasValue(0);
        }

        @Test
        @DisplayName("a batch naming the file that is deleted or gone by the time it is locked is left alone")
        void shouldLeaveAloneADeletedOrMissingBatch_namingTheSameFile() {
            second.setStatus("D");
            when(entityManager.find(BillActivity.class, 9, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT))
                    .thenReturn(null);

            assertThat(service.sendOnce(7, null, replying(null, null)).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
            assertThat(service.unconfirmedSends()).containsOnlyKeys(7);

            assertThat(service.sendOnce(7, service.unconfirmedSends().get(7).attempt(), replying("SUCCESS", null))
                    .outcome()).isEqualTo(Outcome.SENT);
            assertThat(second.getStatus()).isEqualTo("D");
            assertThat(second.getSentDate()).isNull();
        }

        @Test
        @DisplayName("a batch naming the file held by another Send is refused as busy before anything is recorded")
        void shouldUploadNothing_whenAnotherBatchNamingTheFileIsHeld() {
            when(entityManager.find(BillActivity.class, 9, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT))
                    .thenThrow(new PessimisticLockException("synthetic: held by another Send"));

            assertThatThrownBy(() -> service.sendOnce(7, null, replying("SUCCESS", null)))
                    .isInstanceOf(TeleplanBatchSendService.BatchBusyException.class)
                    .hasCauseInstanceOf(PessimisticLockException.class);
            assertThat(uploads).hasValue(0);
            assertThat(records.rows).isEmpty();
            assertThat(batch.getStatus()).isEqualTo("A");
        }

        @Test
        @DisplayName("a deleted batch is not found, whatever the other batches naming its file hold")
        void shouldNotLookForOtherBatches_whenTheBatchIsDeleted() {
            batch.setStatus("D");
            records.add(8, 42L, Instant.now());

            assertThat(service.sendOnce(7, null, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.NOT_FOUND);
            verify(batches, never()).findSameExportClaimFileIds(batch);
            verify(entityManager, never()).find(BillActivity.class, 8, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT);
            assertThat(records.rows).extracting(TeleplanUnconfirmedSendDao.Row::batchId).containsExactly(8);
        }
    }

    /**
     * A Send's two requests, its log on and its upload, are each cancelled after TeleplanAPI.SEND_EXCHANGE_DEADLINE, so
     * the upload is over before its record is taken as over and Send again is offered (CodeRabbit on #7019).
     */
    @Test
    @DisplayName("a Send's requests end before its upload record is taken as over")
    void shouldEndASendsRequests_beforeItsUploadRecordIsTakenAsOver() {
        assertThat(TeleplanAPI.SEND_EXCHANGE_DEADLINE.multipliedBy(2))
                .isLessThan(TeleplanBatchSendService.ENDED_AFTER);
    }

    /**
     * The Send's page is written only once its two requests are over, and the packaged nginx gives up waiting for a
     * page after its proxy_read_timeout. With five minutes a request, a slow Send showed the browser a gateway timeout
     * instead of its outcome (CodeRabbit on #7019): both requests and a minute to record the outcome and render the
     * page must fit within it.
     */
    @Test
    @DisplayName("a Send's requests, with a minute to finish its page, end before the packaged nginx stops waiting")
    void shouldEndASendsPage_beforeThePackagedProxyStopsWaiting() throws IOException {
        String proxyParams = java.nio.file.Files.readString(
                java.nio.file.Path.of("debian/assets/nginx/proxy-params.conf"));
        java.util.regex.Matcher readTimeout = java.util.regex.Pattern
                .compile("(?m)^\\s*proxy_read_timeout\\s+(\\d+)s\\s*;").matcher(proxyParams);
        assertThat(readTimeout.find()).as("proxy_read_timeout in proxy-params.conf").isTrue();

        assertThat(TeleplanAPI.SEND_EXCHANGE_DEADLINE.multipliedBy(2).plus(Duration.ofMinutes(1)))
                .isLessThanOrEqualTo(Duration.ofSeconds(Long.parseLong(readTimeout.group(1))));
    }

    @Test
    @DisplayName("a record is over when marked ended, or once it started fifteen minutes before")
    void shouldTakeARecordAsEnded_whenMarkedOrOld() {
        Instant now = Instant.ofEpochMilli(10_000_000L);
        Instant justUnder = now.minus(TeleplanBatchSendService.ENDED_AFTER).plusMillis(1);
        assertThat(TeleplanBatchSendService.ended(new TeleplanUnconfirmedSendDao.Row(1, 7, 1L, justUnder), now))
                .isFalse();
        assertThat(TeleplanBatchSendService.ended(new TeleplanUnconfirmedSendDao.Row(1, 7, 1L,
                now.minus(TeleplanBatchSendService.ENDED_AFTER)), now)).isTrue();
        assertThat(TeleplanBatchSendService.ended(new TeleplanUnconfirmedSendDao.Row(1, 7, 1L, now, now), now))
                .isTrue();
        assertThat(TeleplanBatchSendService.ENDED_AFTER.toMinutes()).isEqualTo(15);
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
        public List<Row> findByBatches(Collection<Integer> batchIds) {
            return rows.stream().filter(row -> batchIds.contains(row.batchId())).toList();
        }

        @Override
        public List<Row> findAll() {
            return List.copyOf(rows);
        }

        @Override
        public List<Row> add(Collection<Integer> batchIds, long attempt, Instant at) {
            List<Row> added = new ArrayList<>();
            for (Integer batchId : batchIds) {
                added.add(add(batchId, attempt, at));
            }
            return added;
        }

        @Override
        public void markEnded(Collection<Integer> ids, Instant endedAt) {
            rows.replaceAll(row -> ids.contains(row.id()) && row.endedAt() == null
                    ? new Row(row.id(), row.batchId(), row.attempt(), row.at(), endedAt) : row);
        }

        Row add(int batchId, long attempt, Instant at) {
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
