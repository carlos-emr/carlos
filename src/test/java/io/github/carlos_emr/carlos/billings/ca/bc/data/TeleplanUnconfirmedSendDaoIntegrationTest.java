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
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.net.ConnectException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanNotSentException;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.Outcome;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.SendResult;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Reading the records of Teleplan uploads whose outcome CARLOS could not confirm (issue #7011).
 *
 * <p>The records share the {@code property} table with every other setting. A row under the record's name that
 * CARLOS did not write, or whose value was edited by hand, must not stop the submission page or a Send from reading
 * the others: it is skipped and logged by row id, never by value.</p>
 *
 * @since 2026-12-09
 */
@Tag("integration")
@Tag("dao")
@Tag("billing")
@DisplayName("Teleplan unconfirmed upload records")
class TeleplanUnconfirmedSendDaoIntegrationTest extends CarlosTestBase {

    private static final int BATCH = 987_654;

    @Autowired private ApplicationContext applicationContext;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    @Test
    @DisplayName("should skip rows it cannot read and still return the readable ones")
    void shouldSkipUnreadableRows_andReturnTheReadableOnes() {
        TeleplanUnconfirmedSendDao records =
                applicationContext.getAutowireCapableBeanFactory().createBean(TeleplanUnconfirmedSendDao.class);
        Instant at = Instant.ofEpochMilli(1_765_000_000_000L);
        Instant end = Instant.ofEpochMilli(1_765_000_060_000L);
        int readable = persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, "41@" + at.toEpochMilli());
        int readableEnded = persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH,
                "44@" + at.toEpochMilli() + "@" + end.toEpochMilli());
        List<Integer> unreadable = List.of(
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, "45@1@2@3"),
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, "46@" + at.toEpochMilli() + "@"),
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, null),
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, "synthetic-hand-edit"),
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, "@" + at.toEpochMilli()),
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, "42@not-a-time"),
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + "not-a-batch", "43@" + at.toEpochMilli()));
        entityManager.flush();
        entityManager.clear();

        try (LogCapture capture = LogCapture.forLogger(TeleplanUnconfirmedSendDao.class)) {
            var expected = List.of(new TeleplanUnconfirmedSendDao.Row(readable, BATCH, 41, at),
                    new TeleplanUnconfirmedSendDao.Row(readableEnded, BATCH, 44, at, end));
            assertThat(records.findByBatch(BATCH)).isEqualTo(expected);
            assertThat(records.findAll())
                    .filteredOn(row -> row.id() == readable || row.id() == readableEnded
                            || unreadable.contains(row.id()))
                    .isEqualTo(expected);

            // Each unreadable row is named by id on each read, and its value never reaches the log.
            for (int id : unreadable) {
                assertThat(capture.messages()).contains(
                        "Ignoring an unreadable Teleplan upload record (property row " + id + ")");
            }
            assertThat(capture.messages()).noneMatch(message -> message.contains("synthetic-hand-edit")
                    || message.contains("not-a-time") || message.contains("not-a-batch"));
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should commit one record per batch naming the file, and mark them ended once, keeping the first end")
    void shouldCommitOneRecordPerBatch_andMarkThemEndedOnce() {
        TeleplanUnconfirmedSendDao records =
                applicationContext.getAutowireCapableBeanFactory().createBean(TeleplanUnconfirmedSendDao.class);
        var tx = new TransactionTemplate(transactions);
        Instant at = Instant.parse("2026-12-09T10:15:30.123456Z");
        List<TeleplanUnconfirmedSendDao.Row> added = records.addCommitted(List.of(BATCH + 1, BATCH + 2), 77L, at);
        try {
            Instant stored = Instant.parse("2026-12-09T10:15:30.123Z");
            assertThat(added).extracting(TeleplanUnconfirmedSendDao.Row::batchId).containsExactly(BATCH + 1, BATCH + 2);
            assertThat(added).allSatisfy(row -> {
                assertThat(row.attempt()).isEqualTo(77L);
                assertThat(row.at()).isEqualTo(stored);
                assertThat(row.endedAt()).isNull();
            });
            // Committed on its own: another transaction reads both, and only those of the batches asked for.
            List<TeleplanUnconfirmedSendDao.Row> all =
                    tx.execute(status -> records.findByBatches(List.of(BATCH + 1, BATCH + 2, BATCH + 3)));
            assertThat(all).isEqualTo(added);
            List<TeleplanUnconfirmedSendDao.Row> second =
                    tx.execute(status -> records.findByBatches(List.of(BATCH + 2)));
            assertThat(second).containsExactly(added.get(1));
            assertThat(records.findByBatches(List.of())).isEmpty();

            Instant end = Instant.parse("2026-12-09T10:16:00.987654Z");
            records.markEnded(List.of(added.getFirst().id()), end);
            records.markEnded(List.of(added.getFirst().id(), added.get(1).id()), end.plusSeconds(60));
            records.markEnded(List.of(), end);

            List<TeleplanUnconfirmedSendDao.Row> read =
                    tx.execute(status -> records.findByBatches(List.of(BATCH + 1, BATCH + 2)));
            assertThat(read).extracting(TeleplanUnconfirmedSendDao.Row::endedAt).containsExactly(
                    Instant.parse("2026-12-09T10:16:00.987Z"), Instant.parse("2026-12-09T10:17:00.987Z"));
            assertThat(read).extracting(TeleplanUnconfirmedSendDao.Row::attempt).containsOnly(77L);
            assertThat(read).extracting(TeleplanUnconfirmedSendDao.Row::at).containsOnly(stored);
        } finally {
            tx.executeWithoutResult(status -> records.delete(
                    added.stream().map(TeleplanUnconfirmedSendDao.Row::id).toList()));
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should leave a record it cannot read as it is when asked to mark it ended")
    void shouldLeaveUnreadableRecordUnchanged_whenMarkedEnded() {
        TeleplanUnconfirmedSendDao records =
                applicationContext.getAutowireCapableBeanFactory().createBean(TeleplanUnconfirmedSendDao.class);
        var tx = new TransactionTemplate(transactions);
        int id = tx.execute(status -> persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + (BATCH + 4),
                "synthetic-hand-edit"));
        try (LogCapture capture = LogCapture.forLogger(TeleplanUnconfirmedSendDao.class)) {
            records.markEnded(List.of(id), Instant.parse("2026-12-09T10:16:00Z"));

            // markEnded commits on its own; another transaction reads the value it left, unchanged.
            String value = tx.execute(status -> entityManager.find(Property.class, id).getValue());
            assertThat(value).isEqualTo("synthetic-hand-edit");
            assertThat(capture.messages()).contains(
                    "Ignoring an unreadable Teleplan upload record (property row " + id + ")");
            assertThat(capture.messages()).noneMatch(message -> message.contains("synthetic-hand-edit"));
        } finally {
            tx.executeWithoutResult(status -> records.delete(List.of(id)));
        }
    }

    /**
     * A Send reads the claim file's records, commits its own upload's record in a transaction of its own, uploads,
     * then removes that record once the outcome is settled. On MariaDB 11.8 ({@code innodb_snapshot_isolation=ON},
     * as in the CI MariaDB lane and on an installed server), a Send at repeatable read was refused that removal with
     * error 1020, "Record has changed since last read": an accepted upload then read as one of unknown outcome and
     * left the batch unsent, and a refused login read as a Send that could not start. The Send runs at read
     * committed; on H2 this passes either way.
     */
    @ParameterizedTest
    @EnumSource(value = Outcome.class, names = {"SENT", "REFUSED_BY_TELEPLAN", "NOT_SENT"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should remove a Send's own record, committed after its first read, once the upload is settled")
    void shouldRemoveTheSendsOwnRecord_whenTheUploadIsSettled(Outcome outcome) {
        var factory = applicationContext.getAutowireCapableBeanFactory();
        TeleplanUnconfirmedSendDao records = factory.createBean(TeleplanUnconfirmedSendDao.class);
        var sender = new TeleplanBatchSendService(records, applicationContext.getBean(BillActivityDao.class));
        factory.autowireBean(sender);
        sender = (TeleplanBatchSendService) factory.initializeBean(sender,
                "teleplanBatchSendServiceSettling" + outcome.name());
        var tx = new TransactionTemplate(transactions);
        String claimFile = "H0000007_000000_" + (100 + outcome.ordinal());
        int batch = tx.execute(status -> {
            BillActivity created = new BillActivity();
            created.setMonthCode("L");
            created.setBatchCount(1);
            created.setOhipFilename(claimFile);
            created.setHtmlFilename(claimFile + ".html");
            created.setProviderOhipNo("00001");
            created.setGroupNo("0000");
            created.setCreator("999998");
            created.setUpdateDateTime(new Date());
            created.setStatus("A");
            created.setTotal("0.00");
            entityManager.persist(created);
            return created.getId();
        });
        // A transaction of its own: the default template would join the Send's, and could see a row that Send wrote
        // but has not committed.
        var separate = new TransactionTemplate(transactions);
        separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        List<Integer> seenDuringUpload = new ArrayList<>();
        List<Long> recorded = new ArrayList<>();
        try {
            // The overload ManageTeleplanController calls, with its own read committed transaction: through the other
            // overload, a lost isolation setting here would be hidden by the one that overload starts.
            SendResult result = sender.sendOnce(batch, null, () -> {
                // The upload's record is committed before the upload: another transaction reads it.
                seenDuringUpload.addAll(separate.execute(status -> records.findByBatch(batch)).stream()
                        .map(TeleplanUnconfirmedSendDao.Row::id).toList());
                return switch (outcome) {
                    case SENT -> reply("SUCCESS");
                    case REFUSED_BY_TELEPLAN -> reply("FAILURE");
                    default -> throw new TeleplanNotSentException(new ConnectException("synthetic refusal"));
                };
            }, recorded::add);

            assertThat(result.outcome()).isEqualTo(outcome);
            assertThat(seenDuringUpload).hasSize(1);
            assertThat(recorded).hasSize(1);
            List<TeleplanUnconfirmedSendDao.Row> left = tx.execute(status -> records.findByBatch(batch));
            assertThat(left).isEmpty();
            BillActivity stored = tx.execute(status -> entityManager.find(BillActivity.class, batch));
            assertThat(stored.getStatus()).isEqualTo(outcome == Outcome.SENT ? "S" : "A");
        } finally {
            tx.executeWithoutResult(status -> {
                records.delete(records.findByBatch(batch).stream().map(TeleplanUnconfirmedSendDao.Row::id).toList());
                BillActivity created = entityManager.find(BillActivity.class, batch);
                if (created != null) {
                    entityManager.remove(created);
                }
            });
        }
    }

    private static TeleplanResponse reply(String result) {
        TeleplanResponse response = mock(TeleplanResponse.class);
        when(response.getResult()).thenReturn(result);
        return response;
    }

    private int persist(String name, String value) {
        Property property = new Property(name);
        property.setValue(value);
        entityManager.persist(property);
        return property.getId();
    }
}
