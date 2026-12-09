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
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.time.Instant;
import java.util.List;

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

import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;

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

    private int persist(String name, String value) {
        Property property = new Property(name);
        property.setValue(value);
        entityManager.persist(property);
        return property.getId();
    }
}
