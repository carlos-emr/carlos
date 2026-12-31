/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.service;

import java.time.LocalDate;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ReportByExamplesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.report.service.QueryByExampleHistoryService.PastQuery;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("report")
@DisplayName("Past queries of Query by Example")
@Transactional
class QueryByExampleHistoryServiceIntegrationTest extends CarlosTestBase {

    private static final String QUERY = "select 'FAKE history' from demographic";

    @Autowired
    private ReportByExamplesDao queries;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private QueryByExampleHistoryService history;

    @BeforeEach
    void setUp() {
        history = new QueryByExampleHistoryService(queries);
        Provider provider = new Provider();
        provider.setProviderNo("990103");
        provider.setLastName("FAKE-Last");
        provider.setFirstName("FAKE-First");
        provider.setProviderType("doctor");
        provider.setSex("");
        provider.setSpecialty("");
        provider.setStatus("1");
        entityManager.persist(provider);
    }

    @Test
    void shouldShowAQueryOfToday_withTheNameOfItsUser() {
        LocalDate today = LocalDate.now();
        history.add("990103", QUERY);
        entityManager.flush();

        assertThat(history.between(today.toString(), today.plusDays(1).toString()))
                .contains(new PastQuery(today.toString(), QUERY, "FAKE-Last", "FAKE-First"));
        assertThat(history.between(today.minusDays(9).toString(), today.minusDays(1).toString()))
                .extracting(PastQuery::query).doesNotContain(QUERY);
    }

    @Test
    void shouldShowNoQueries_withoutAReadableDay() {
        history.add("990103", QUERY);
        entityManager.flush();

        assertThat(history.between("", LocalDate.now().plusDays(1).toString())).isEmpty();
        assertThat(history.between("no day", "")).isEmpty();
    }
}
