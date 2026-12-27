/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao.forms;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Date;
import java.util.List;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Allocates form version times against committed and pending saves in the same transaction. */
final class FormVersionEdits {
    private FormVersionEdits() { }

    /** Keep the mapped key type. A Long/Integer conditional expression promotes both arms to long. */
    static Number keyFor(Class<?> mappedType, int value) {
        if (Long.class.equals(mappedType)) {
            return (long) value;
        }
        return value;
    }

    static List<Date> lockAndFindEditsSince(EntityManager entityManager, Class<?> entity, int patient, Date from) {
        // The patient row serializes saves even before this patient has a version of the form.
        var lockedPatient = entityManager.createNativeQuery(
                "SELECT demographic_no FROM demographic WHERE demographic_no = ?1 FOR UPDATE", Integer.class)
                .setParameter(1, patient).getResultList();
        if (lockedPatient.isEmpty()) throw new SecurityException("Patient record access denied");

        var builder = entityManager.getCriteriaBuilder();
        var query = builder.createQuery(Date.class);
        var form = query.from(entity);
        var edited = form.<Date>get("formEdited");
        var demographicNo = form.get("demographicNo");
        Number patientKey = keyFor(demographicNo.getJavaType(), patient);
        query.select(edited).where(builder.equal(demographicNo, patientKey),
                builder.greaterThanOrEqualTo(edited, from));
        // Typed JPA CriteriaQuery (not a SQL string); patient and from are Criteria bind parameters.
        // nosemgrep: java.lang.security.audit.formatted-sql-string-deepsemgrep.formatted-sql-string-deepsemgrep
        var edits = entityManager.createQuery(query);
        // The ordinary save uses READ COMMITTED. A locking read in an enclosing transaction
        // sees current rows or raises a snapshot conflict that rolls back the save.
        if (!Integer.valueOf(Isolation.READ_COMMITTED.value())
                .equals(TransactionSynchronizationManager.getCurrentTransactionIsolationLevel())) {
            edits.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        }
        return edits.getResultList();
    }
}
