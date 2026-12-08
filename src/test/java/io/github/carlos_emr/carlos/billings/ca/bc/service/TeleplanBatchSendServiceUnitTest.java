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
import java.util.concurrent.atomic.AtomicInteger;

import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanNotSentException;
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
    private TeleplanBatchSendService service;
    private BillActivity batch;
    private AtomicInteger uploads;

    @BeforeEach
    void setUp() {
        entityManager = mock(EntityManager.class);
        service = new TeleplanBatchSendService();
        ReflectionTestUtils.setField(service, "entityManager", entityManager);
        batch = new BillActivity();
        batch.setStatus("A");
        when(entityManager.find(BillActivity.class, 7, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT)).thenReturn(batch);
        uploads = new AtomicInteger();
    }

    @Test
    @DisplayName("an accepted upload marks the batch sent, after locking its row without waiting")
    void shouldMarkTheBatchSent_whenTeleplanAcceptsTheUpload() {
        SendResult result = service.sendOnce(7, replying("SUCCESS", null));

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

        assertThat(service.sendOnce(7, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.ALREADY_SENT);
        assertThat(uploads).hasValue(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"D", ""})
    @DisplayName("a deleted batch is not found and not uploaded")
    void shouldNotUpload_whenTheBatchIsNeitherUnsentNorSent(String status) {
        batch.setStatus(status);

        assertThat(service.sendOnce(7, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.NOT_FOUND);
        assertThat(uploads).hasValue(0);
        assertThat(batch.getStatus()).isEqualTo(status);
    }

    @Test
    @DisplayName("a missing batch is not found and nothing is uploaded")
    void shouldNotUpload_whenTheBatchIsMissing() {
        assertThat(service.sendOnce(8, replying("SUCCESS", null)).outcome()).isEqualTo(Outcome.NOT_FOUND);
        assertThat(uploads).hasValue(0);
    }

    @Test
    @DisplayName("Teleplan's refusal leaves the batch unsent with its messages")
    void shouldLeaveTheBatchUnsent_whenTeleplanRefusesTheUpload() {
        SendResult result = service.sendOnce(7, replying("FAILURE", "Invalid file"));

        assertThat(result).isEqualTo(new SendResult(Outcome.REFUSED_BY_TELEPLAN, "Invalid file"));
        assertThat(batch.getStatus()).isEqualTo("A");
        assertThat(batch.getSentDate()).isNull();
    }

    @Test
    @DisplayName("no reply at all is an unknown outcome, never a refusal, and the batch stays unsent")
    void shouldReportUnknown_whenTeleplanGivesNoReply() {
        SendResult result = service.sendOnce(7, () -> {
            uploads.incrementAndGet();
            return null;
        });

        assertThat(result.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
        assertThat(batch.getStatus()).isEqualTo("A");
    }

    @Test
    @DisplayName("a reply without a result line is an unknown outcome")
    void shouldReportUnknown_whenTheReplyHasNoResult() {
        assertThat(service.sendOnce(7, replying(null, null)).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
        assertThat(batch.getStatus()).isEqualTo("A");
    }

    @Test
    @DisplayName("an upload that fails part way is an unknown outcome, reported rather than thrown")
    void shouldReportUnknown_whenTheUploadThrows() {
        SendResult result = service.sendOnce(7, () -> {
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
        SendResult result = service.sendOnce(7, () -> {
            uploads.incrementAndGet();
            throw new TeleplanNotSentException(new java.net.ConnectException("synthetic connection refused"));
        });

        assertThat(result).isEqualTo(new SendResult(Outcome.NOT_SENT, null));
        assertThat(uploads).hasValue(1);
        assertThat(batch.getStatus()).isEqualTo("A");
        assertThat(batch.getSentDate()).isNull();
    }

    @Test
    @DisplayName("the send runs in one transaction, so the lock is held until the batch is marked sent")
    void shouldRunInOneTransaction_forTheWholeSend() throws Exception {
        assertThat(TeleplanBatchSendService.class.getMethod("sendOnce", int.class,
                TeleplanBatchSendService.BatchUpload.class).getAnnotation(Transactional.class)).isNotNull();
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
