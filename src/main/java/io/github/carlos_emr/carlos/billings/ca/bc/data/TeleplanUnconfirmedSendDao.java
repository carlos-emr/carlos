/*
 * Copyright (c) 2026 CARLOS Contributors.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Teleplan uploads whose outcome is not settled, kept in the database (issue #7011).
 *
 * <p>{@code TeleplanBatchSendService} records an upload of a claim file before sending it and removes the record
 * once Teleplan's answer settles it, so an upload that never got an answer is still known after CARLOS restarts or
 * when the commit that marks the batch sent fails. No table was added for this: each record is one clinic-wide
 * {@code property} row (no provider) named {@value #NAME_PREFIX} plus a batch id, whose value is the upload's
 * number and the time it started, {@code <number>@<epoch milliseconds>}. Once the upload has ended without a
 * settled outcome, the time it ended is appended, {@code <number>@<started>@<ended>}. A claim file shared by
 * several batches gets one record per batch, all with the same number and times.</p>
 *
 * <p>Records are added in a transaction of their own, committed before the upload starts, marked ended in another,
 * and removed by row id in the sending transaction. A batch can hold more than one record for a moment; the newest
 * (highest id) is the one that counts. Every write is made by a Send holding the {@code billactivity} row lock of
 * every batch that names the claim file.</p>
 *
 * @since 2026-12-08
 */
@Repository
public class TeleplanUnconfirmedSendDao {

    private static final Logger log = MiscUtils.getLogger();

    /** A record's property name: this prefix and the batch id. Neither {@code %} nor {@code _} appears in it. */
    static final String NAME_PREFIX = "teleplan.unconfirmedSend.";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /**
     * One recorded upload.
     *
     * @param id the property row's id, by which the record is removed
     * @param batchId the batch's {@code billactivity} id
     * @param attempt the upload's number
     * @param at when the upload started
     * @param endedAt when the upload ended without a settled outcome; {@code null} while it may still be under way
     */
    public record Row(int id, int batchId, long attempt, Instant at, Instant endedAt) {
        public Row {
            Objects.requireNonNull(at, "at");
        }

        /** A record of an upload that has not been marked ended. */
        public Row(int id, int batchId, long attempt, Instant at) {
            this(id, batchId, attempt, at, null);
        }
    }

    /**
     * The batch's records, oldest first, as the caller's transaction sees them. Read it under the batch's lock: a
     * record another Send of the batch added is then already committed.
     *
     * @param batchId the batch's {@code billactivity} id
     * @return the records; empty when there are none
     */
    public List<Row> findByBatch(int batchId) {
        return findByBatches(List.of(batchId));
    }

    /**
     * The records of these batches, oldest first, as the caller's transaction sees them. Read it under the lock of
     * every one of them, as {@link #findByBatch} is.
     *
     * @param batchIds the batches' {@code billactivity} ids
     * @return the records; empty when there are none or no batch is given
     */
    public List<Row> findByBatches(Collection<Integer> batchIds) {
        if (batchIds.isEmpty()) {
            return List.of();
        }
        List<String> names = new ArrayList<>(batchIds.size());
        for (Integer batchId : batchIds) {
            names.add(NAME_PREFIX + batchId);
        }
        return rows(entityManager.createQuery(
                        "select p from Property p where p.name in :names order by p.id", Property.class)
                .setParameter("names", names)
                .getResultList());
    }

    /**
     * Every batch's records, oldest first, for the submission page.
     *
     * @return the records; empty when there are none
     */
    @Transactional(readOnly = true)
    public List<Row> findAll() {
        return rows(entityManager.createQuery(
                        "select p from Property p where p.name like :prefix order by p.id", Property.class)
                .setParameter("prefix", NAME_PREFIX + "%")
                .getResultList());
    }

    /**
     * Adds a record for each of these batches and commits them before returning, in a transaction of its own: they
     * then outlive the caller's transaction, whether that commits, rolls back or never ends because CARLOS stopped.
     *
     * @param batchIds the {@code billactivity} ids of the batches that name the claim file being uploaded
     * @param attempt the upload's number
     * @param at when the upload starts; kept to the millisecond, as it is stored
     * @return the committed records, in the order of {@code batchIds}, equal to the ones a later read returns
     */
    @org.springframework.cache.annotation.CacheEvict(cacheNames = io.github.carlos_emr.carlos.config.CacheConfig.PROPERTIES, allEntries = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<Row> addCommitted(Collection<Integer> batchIds, long attempt, Instant at) {
        Instant stored = at.truncatedTo(ChronoUnit.MILLIS);
        List<Property> added = new ArrayList<>(batchIds.size());
        for (Integer batchId : batchIds) {
            Property property = new Property(NAME_PREFIX + batchId);
            property.setValue(attempt + "@" + stored.toEpochMilli());
            entityManager.persist(property);
            added.add(property);
        }
        entityManager.flush();
        List<Row> rows = new ArrayList<>(added.size());
        for (Property property : added) {
            rows.add(new Row(property.getId(), batchIdOf(property), attempt, stored));
        }
        return rows;
    }

    /**
     * Marks these records' uploads ended and commits before returning, in a transaction of its own, so the mark
     * stands whatever happens to the caller's transaction. A record already marked keeps its first end time.
     *
     * @param ids the records to mark, by row id; nothing is done when empty
     * @param endedAt when the upload ended; kept to the millisecond, as it is stored
     */
    // Read committed: a record changed between this read and its update is updated, not refused as changed since
    // the snapshot (MariaDB 11.8's innodb_snapshot_isolation, under repeatable read).
    @org.springframework.cache.annotation.CacheEvict(cacheNames = io.github.carlos_emr.carlos.config.CacheConfig.PROPERTIES, allEntries = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public void markEnded(Collection<Integer> ids, Instant endedAt) {
        if (ids.isEmpty()) {
            return;
        }
        long ended = endedAt.truncatedTo(ChronoUnit.MILLIS).toEpochMilli();
        for (Property property : entityManager.createQuery(
                        "select p from Property p where p.id in :ids", Property.class)
                .setParameter("ids", ids)
                .getResultList()) {
            Row row = parse(property);
            if (row != null && row.endedAt() == null) {
                property.setValue(row.attempt() + "@" + row.at().toEpochMilli() + "@" + ended);
            }
        }
        entityManager.flush();
    }

    /**
     * Removes the records with these row ids, in the caller's transaction. By id, and as a statement rather than
     * through loaded rows, so that a record committed after the caller's transaction first read the table is
     * removed too, and only those rows are locked. Such a caller's transaction runs at read committed: under
     * repeatable read, MariaDB 11.8 ({@code innodb_snapshot_isolation=ON}) refuses to remove a row committed after
     * its snapshot.
     *
     * @param ids the rows to remove; nothing is done when empty
     */
    @org.springframework.cache.annotation.CacheEvict(cacheNames = io.github.carlos_emr.carlos.config.CacheConfig.PROPERTIES, allEntries = true)
    public void delete(Collection<Integer> ids) {
        if (ids.isEmpty()) {
            return;
        }
        entityManager.createQuery("delete from Property p where p.id in :ids")
                .setParameter("ids", ids)
                .executeUpdate();
    }

    private static List<Row> rows(List<Property> properties) {
        List<Row> rows = new ArrayList<>(properties.size());
        for (Property property : properties) {
            Row row = parse(property);
            if (row != null) {
                rows.add(row);
            }
        }
        return rows;
    }

    private static int batchIdOf(Property property) {
        return Integer.parseInt(property.getName().substring(NAME_PREFIX.length()));
    }

    /**
     * The record a row holds, {@code <number>@<started>} or {@code <number>@<started>@<ended>}, or {@code null} for
     * one CARLOS did not write (logged without its value).
     */
    private static Row parse(Property property) {
        String value = property.getValue();
        String[] parts = value == null ? new String[0] : value.split("@", -1);
        try {
            if (parts.length == 2 || parts.length == 3) {
                return new Row(property.getId(), batchIdOf(property), Long.parseLong(parts[0]),
                        Instant.ofEpochMilli(Long.parseLong(parts[1])),
                        parts.length == 3 ? Instant.ofEpochMilli(Long.parseLong(parts[2])) : null);
            }
        } catch (NumberFormatException | IndexOutOfBoundsException _) {
            // Reported below.
        }
        log.warn("Ignoring an unreadable Teleplan upload record (property row {})", property.getId());
        return null;
    }
}
