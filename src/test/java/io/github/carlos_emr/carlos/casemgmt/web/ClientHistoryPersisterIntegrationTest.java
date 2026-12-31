/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementCPPDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** What the tabs Client History and Reminders leave in the database, for FAKE patients. */
@Tag("integration")
@Tag("casemgmt")
@Transactional
class ClientHistoryPersisterIntegrationTest extends CarlosTestBase {
    private static final String PATIENT = "910101";
    private static final String OTHER = "910202";

    @Autowired
    private CaseManagementManager manager;
    @Autowired
    private CaseManagementCPPDAO histories;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;
    private ClientHistoryPersister persister;

    @BeforeEach
    void prepare() {
        persister = new ClientHistoryPersister(manager);
    }

    private static ClientHistoryForm form(String socialHistory, String reminders) {
        return new ClientHistoryForm(null, null, null, socialHistory, null, null, null, null, reminders, null);
    }

    private void save(String patient, String provider, ClientHistoryForm form) {
        persister.save(patient, provider, form);
        entityManager.flush();
        hibernateTemplate.flush();
        hibernateTemplate.clear();
        entityManager.clear();
    }

    private List<CaseManagementCPP> stored(String patient) {
        return entityManager.createQuery("select c from CaseManagementCPP c where c.demographic_no = :patient",
                CaseManagementCPP.class).setParameter("patient", patient).getResultList();
    }

    @Test
    void shouldWriteOverTheRowOfThePatient_andOfNoOther() {
        save(OTHER, "999998", form("FAKE other patient", "FAKE other reminder"));
        save(PATIENT, "999998", form("FAKE first text", "FAKE first reminder"));
        Long row = histories.getCPP(PATIENT).getId();

        save(PATIENT, "999997", form("FAKE second text", null));

        assertThat(stored(PATIENT)).singleElement().satisfies(history -> {
            assertThat(history.getId()).isEqualTo(row);
            assertThat(history.getProviderNo()).isEqualTo("999997");
            assertThat(history.getSocialHistory()).isEqualTo("FAKE second text");
            assertThat(history.getReminders()).isEmpty();
            assertThat(history.getPrimaryPhysician()).isEmpty();
            assertThat(history.getUpdate_date()).isNotNull();
        });
        assertThat(stored(OTHER)).singleElement()
                .extracting(CaseManagementCPP::getSocialHistory).isEqualTo("FAKE other patient");
    }
}
