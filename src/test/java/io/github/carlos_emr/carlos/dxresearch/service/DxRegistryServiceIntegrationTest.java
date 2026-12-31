/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.dxresearch.service;

import java.time.LocalDate;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/**
 * A change to a diagnosis keeps what somebody else has stored about it since this transaction read it. H2 has no
 * snapshot like the one of MariaDB, so the entry is loaded first and then changed behind the persistence context.
 */
@Tag("integration")
@Tag("update")
@DisplayName("Changes to the diagnosis registry")
@Transactional
class DxRegistryServiceIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 88123;
    private static final java.sql.Date FIRST = java.sql.Date.valueOf(LocalDate.of(2001, 2, 3));
    private static final java.sql.Date CORRECTED = java.sql.Date.valueOf(LocalDate.of(2011, 12, 13));

    @Autowired
    private DxresearchDAO diagnoses;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private DxRegistryService registry;
    private Integer entry;

    @BeforeEach
    void storeADiagnosisThatAColleagueCorrects() {
        registry = new DxRegistryService(diagnoses, mock(CodeSystemDaoResolver.class), mock(PartialDateDao.class));
        Dxresearch diagnosis = new Dxresearch(PATIENT, FIRST, FIRST, 'C', "250", "icd9", (byte) 0, "999998");
        diagnoses.persist(diagnosis);
        entityManager.flush();
        entry = diagnosis.getId();
        entityManager.createQuery("update Dxresearch d set d.startDate = :began where d.dxresearchNo = :entry")
                .setParameter("began", CORRECTED).setParameter("entry", entry).executeUpdate();
    }

    @Test
    void shouldKeepTheCorrectedBeginning_whenTheDiagnosisIsDeleted() {
        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            assertThat(registry.change(user, PATIENT, entry, "D", "")).isEqualTo(DxRegistryService.Result.SAVED);
        }

        assertThat(stored()).containsExactly('D', LocalDate.of(2011, 12, 13));
    }

    @Test
    void shouldKeepTheCorrectedBeginning_whenTheDiagnosisIsAddedAgain() {
        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            assertThat(registry.add(user, PATIENT, "icd9", "250")).isTrue();
        }

        assertThat(stored()).containsExactly('A', LocalDate.of(2011, 12, 13));
    }

    private List<Object> stored() {
        entityManager.flush();
        entityManager.clear();
        Dxresearch now = diagnoses.find(entry);
        return List.of(now.getStatus(), new java.sql.Date(now.getStartDate().getTime()).toLocalDate());
    }
}
