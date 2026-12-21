/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.commn.dao;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("dao")
class BillingServiceDaoRuleProjectionUnitTest {
    private final BillingServiceDaoImpl dao = new BillingServiceDaoImpl();
    private final Query query = mock(Query.class);

    @BeforeEach
    void setUp() {
        dao.entityManager = mock(EntityManager.class);
        when(dao.entityManager.createNativeQuery(anyString(), eq(Object[].class))).thenReturn(query);
    }

    @Test
    void shouldKeepNumericTimeFlagsWithTheirCodes_whenLoadingTimeRules() {
        when(query.getResultList()).thenReturn(List.of(
                new Object[]{" FAKE_START ", 0}, new Object[]{" FAKE_RANGE ", 1}));

        assertThat(dao.findTimeRules())
                .extracting(BillingServiceDao.TimeRule::serviceCode, BillingServiceDao.TimeRule::timeRange)
                .containsExactly(tuple("FAKE_START", "0"), tuple("FAKE_RANGE", "1"));
    }

    @Test
    void shouldKeepTheConditionAndServiceCodeDistinct_whenLoadingRulesForOneCode() {
        when(query.getResultList()).thenReturn(List.<Object[]>of(new Object[]{" FAKE_A ", " FAKE_C "}));

        assertThat(dao.findConditionRules("FAKE_A"))
                .extracting(BillingServiceDao.ConditionRule::serviceCode, BillingServiceDao.ConditionRule::conditionCode)
                .containsExactly(tuple("FAKE_A", "FAKE_C"));
        verify(query).setParameter(1, "FAKE_A");
    }

    @Test
    void shouldReturnTrimmedCodeAndDescription_whenSearchingByDescriptionPrefix() {
        when(query.setParameter(1, "Synthetic%")).thenReturn(query);
        when(query.getResultList()).thenReturn(List.<Object[]>of(new Object[]{" FAKE_B ", " Synthetic service "}));

        assertThat(dao.findCodeDescriptions("Synthetic"))
                .extracting(BillingServiceDao.CodeDescription::code, BillingServiceDao.CodeDescription::description)
                .containsExactly(tuple("FAKE_B", "Synthetic service"));
    }
}
