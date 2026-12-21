/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import jakarta.persistence.EntityManager;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;

final class MergedClinicHistoryFixture {
    private MergedClinicHistoryFixture() { }

    static void link(EntityManager em, int head, int child) {
        for (int id : new int[] {head, child}) {
            em.createNativeQuery("INSERT INTO demographic (demographic_no,first_name,last_name,sex,provider_no,patient_status) "
                    + "VALUES (:id,'Synthetic','Merge','F','999001','AC')").setParameter("id", id).executeUpdate();
        }
        var link = new DemographicMerged();
        link.setDemographicNo(child);
        link.setMergedTo(head);
        em.persist(link);
        em.flush();
    }
}
