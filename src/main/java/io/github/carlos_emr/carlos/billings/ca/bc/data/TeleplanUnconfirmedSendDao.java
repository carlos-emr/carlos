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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Teleplan uploads whose outcome is not settled, kept in the database (issue #7011).
 *
 * <p>{@code TeleplanBatchSendService} records an upload of a claim batch before sending it and removes the record
 * once Teleplan's answer settles it, so an upload that never got an answer is still known after CARLOS restarts or
 * when the commit that marks the batch sent fails. No table was added for this: each record is one clinic-wide
 * {@code property} row (no provider) named {@value #NAME_PREFIX} plus the batch id, whose value is the upload's
 * number and the time it started, {@code <number>@<epoch milliseconds>}.</p>
 *
 * <p>Records are added in a transaction of their own, committed before the upload starts, and removed by row id in
 * the sending transaction. A batch can hold more than one record for a moment; the newest (highest id) is the one
 * that counts. Every write is made by a Send holding the batch's {@code billactivity} row lock.</p>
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
     */
    public record Row(int id, int batchId, long attempt, Date at) {
        public Row {
            at = new Date(at.getTime());
        }

        @Override
        public Date at() {
            return new Date(at.getTime());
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
        return rows(entityManager.createQuery(
                        "select p from Property p where p.name = :name order by p.id", Property.class)
                .setParameter("name", NAME_PREFIX + batchId)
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
     * Adds a record and commits it before returning, in a transaction of its own: it then outlives the caller's
     * transaction, whether that commits, rolls back or never ends because CARLOS stopped.
     *
     * @param batchId the batch's {@code billactivity} id
     * @param attempt the upload's number
     * @param at when the upload starts
     * @return the committed record
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Row addCommitted(int batchId, long attempt, Date at) {
        Property property = new Property(NAME_PREFIX + batchId);
        property.setValue(attempt + "@" + at.getTime());
        entityManager.persist(property);
        entityManager.flush();
        return new Row(property.getId(), batchId, attempt, at);
    }

    /**
     * Removes the records with these row ids, in the caller's transaction. By id, and as a statement rather than
     * through loaded rows, so that a record committed after the caller's transaction first read the table is
     * removed too, and only those rows are locked.
     *
     * @param ids the rows to remove; nothing is done when empty
     */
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

    /** The record a row holds, or {@code null} for one CARLOS did not write (logged without its value). */
    private static Row parse(Property property) {
        String value = property.getValue();
        int at = value == null ? -1 : value.indexOf('@');
        try {
            if (at > 0) {
                return new Row(property.getId(),
                        Integer.parseInt(property.getName().substring(NAME_PREFIX.length())),
                        Long.parseLong(value.substring(0, at)),
                        new Date(Long.parseLong(value.substring(at + 1))));
            }
        } catch (NumberFormatException | IndexOutOfBoundsException _) {
            // Reported below.
        }
        log.warn("Ignoring an unreadable Teleplan upload record (property row {})", property.getId());
        return null;
    }
}
