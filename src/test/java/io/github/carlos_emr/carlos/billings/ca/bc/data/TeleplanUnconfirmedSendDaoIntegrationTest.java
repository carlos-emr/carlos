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
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    @Test
    @DisplayName("should skip rows it cannot read and still return the readable ones")
    void shouldSkipUnreadableRows_andReturnTheReadableOnes() {
        TeleplanUnconfirmedSendDao records =
                applicationContext.getAutowireCapableBeanFactory().createBean(TeleplanUnconfirmedSendDao.class);
        Instant at = Instant.ofEpochMilli(1_765_000_000_000L);
        int readable = persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, "41@" + at.toEpochMilli());
        List<Integer> unreadable = List.of(
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, null),
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, "synthetic-hand-edit"),
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, "@" + at.toEpochMilli()),
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + BATCH, "42@not-a-time"),
                persist(TeleplanUnconfirmedSendDao.NAME_PREFIX + "not-a-batch", "43@" + at.toEpochMilli()));
        entityManager.flush();
        entityManager.clear();

        try (LogCapture capture = LogCapture.forLogger(TeleplanUnconfirmedSendDao.class)) {
            assertThat(records.findByBatch(BATCH)).containsExactly(
                    new TeleplanUnconfirmedSendDao.Row(readable, BATCH, 41, at));
            assertThat(records.findAll())
                    .filteredOn(row -> row.id() == readable || unreadable.contains(row.id()))
                    .containsExactly(new TeleplanUnconfirmedSendDao.Row(readable, BATCH, 41, at));

            // Each unreadable row is named by id on each read, and its value never reaches the log.
            for (int id : unreadable) {
                assertThat(capture.messages()).contains(
                        "Ignoring an unreadable Teleplan upload record (property row " + id + ")");
            }
            assertThat(capture.messages()).noneMatch(message -> message.contains("synthetic-hand-edit")
                    || message.contains("not-a-time") || message.contains("not-a-batch"));
        }
    }

    private int persist(String name, String value) {
        Property property = new Property(name);
        property.setValue(value);
        entityManager.persist(property);
        return property.getId();
    }
}
