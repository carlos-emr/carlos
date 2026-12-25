/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link PartialDateDao#findFormatsByTableFieldAndIds}.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("dao")
@DisplayName("PartialDateDao batch format lookup integration tests")
@Transactional
class PartialDateDaoBatchIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private PartialDateDao partialDateDao;

    @Test
    void shouldReturnNewestFormatPerTableId_includingExplicitNullFormatOverride() {
        PartialDate olderFormat = new PartialDate(PartialDate.PREVENTION, 9001, PartialDate.PREVENTION_PREVENTIONDATE, PartialDate.YEARONLY);
        PartialDate newerFormat = new PartialDate(PartialDate.PREVENTION, 9001, PartialDate.PREVENTION_PREVENTIONDATE, PartialDate.YEARMONTH);
        PartialDate clearedOld = new PartialDate(PartialDate.PREVENTION, 9002, PartialDate.PREVENTION_PREVENTIONDATE, PartialDate.YEARONLY);
        PartialDate clearedNew = new PartialDate(PartialDate.PREVENTION, 9002, PartialDate.PREVENTION_PREVENTIONDATE, null);
        PartialDate otherField = new PartialDate(PartialDate.PREVENTION, 9003, PartialDate.PREVENTION_REFUSEDDATE, PartialDate.YEARONLY);

        partialDateDao.persist(olderFormat);
        partialDateDao.persist(newerFormat);
        partialDateDao.persist(clearedOld);
        partialDateDao.persist(clearedNew);
        partialDateDao.persist(otherField);
        entityManager.flush();

        Map<Integer, String> formats = partialDateDao.findFormatsByTableFieldAndIds(
                PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE, List.of(9001, 9002, 9003, 9004));

        assertThat(formats).containsEntry(9001, PartialDate.YEARMONTH);
        assertThat(formats).containsKey(9002);
        assertThat(formats.get(9002)).isNull();
        assertThat(formats).doesNotContainKeys(9003, 9004);
    }

    @Test
    void shouldReturnEmptyMap_whenTableIdsCollectionIsEmpty() {
        assertThat(partialDateDao.findFormatsByTableFieldAndIds(
                PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE, List.of())).isEmpty();
    }
}
