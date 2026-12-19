/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.archive;

import java.sql.SQLException;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Writes originals on the same physical connection as the caller's JPA transaction. */
public class PhoneOriginalDao {
    private static final Logger LOG = LogManager.getLogger(PhoneOriginalDao.class);

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /**
     * Save rows with their explicit physical keys, supplying {@code rowKey} for an original
     * whose caller has just obtained its key. A key/value row uses its own primary key.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(List<PhoneOriginalRow> rows, String rowKey) {
        if (rows.isEmpty()) {
            return;
        }
        List<PhoneOriginalRow> originals = List.copyOf(rows);
        entityManager.unwrap(Session.class).doWork(connection -> {
            try {
                for (PhoneOriginalRow row : originals) {
                    PhoneOriginalRow keyed = row.rowKey() != null ? row : new PhoneOriginalRow(row.runId(),
                            row.route(), row.kind(), row.table(), row.field(), rowKey,
                            row.before(), row.after(), row.fix(), row.detailJson());
                    PhoneOriginalWriter.insert(connection, keyed);
                }
            } catch (SQLException failure) {
                // A driver's diagnostic can include bound values. Propagate failure without their contents.
                throw new DataAccessResourceFailureException("Phone archive insert failed (SQL state "
                        + failure.getSQLState() + ", code " + failure.getErrorCode() + ")");
            }
        });
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (PhoneOriginalRow row : originals) {
                    if ("text-moved".equals(row.kind()) || "text-not-kept".equals(row.kind())) {
                        LOG.info("Phone text moved in {}.{} ({})", row.table(), row.field(), row.kind());
                    }
                    if (row.fix() != null) {
                        LOG.info("Phone typo fixed in {}.{} (fix {})", row.table(), row.field(), row.fix());
                    }
                }
            }
        });
    }
}
