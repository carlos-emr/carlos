/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import java.util.List;
import org.hibernate.Hibernate;

/**
 * Prepares the embedded patient for detached consultation request and response search results.
 *
 * @since 2026-12-29
 */
final class ConsultationSearchPatients {
    private ConsultationSearchPatients() { }

    static List<Object[]> prepareForSnapshot(List<Object[]> rows) {
        // Both search projections end in the patient and its optional provider. Initialize the
        // batched sub-records after pagination so merged charts never multiply rows before LIMIT.
        for (Object[] row : rows) {
            Demographic patient = (Demographic) row[row.length - 2];
            patient.setProvider((Provider) row[row.length - 1]);
            Hibernate.initialize(patient.getSubRecord());
        }
        return rows;
    }
}
