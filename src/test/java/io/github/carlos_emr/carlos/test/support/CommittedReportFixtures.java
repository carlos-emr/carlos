/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.test.support;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.EntityManager;
import org.springframework.test.context.transaction.TestTransaction;

/** Report readers use independent connections and cannot see the enclosing test transaction. */
public final class CommittedReportFixtures {
    private CommittedReportFixtures() { }

    /** Use only for newly inserted rows, listed in deletion order (children first). */
    public static void verify(EntityManager em, Runnable assertions, AbstractModel<?>... fixtures) {
        TestTransaction.flagForCommit();
        TestTransaction.end();
        try {
            assertions.run();
        } finally {
            TestTransaction.start();
            try {
                for (var row : fixtures) {
                    em.remove(em.getReference(row.getClass(), row.getId()));
                }
                TestTransaction.flagForCommit();
            } finally {
                TestTransaction.end();
            }
        }
    }
}
