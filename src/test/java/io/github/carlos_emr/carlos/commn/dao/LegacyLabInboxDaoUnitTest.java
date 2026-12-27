/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.DateSearchType;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Filter;
import io.github.carlos_emr.carlos.commn.dao.LegacyLabInboxDao.Source;

/**
 * Unit tests for {@link LegacyLabInboxDao} SQL abnormal-flag predicates.
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("lab")
@DisplayName("LegacyLabInboxDao unit tests")
class LegacyLabInboxDaoUnitTest {

    @Test
    void shouldIncludeCriticalLowAndDirectionalAbnormalFlags_inPathnetSqlPredicate() {
        EntityManager entityManager = mock(EntityManager.class);
        List<String> executedSql = new ArrayList<>();

        when(entityManager.createNativeQuery(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            executedSql.add(sql);
            Query query = mock(Query.class);
            when(query.setParameter(anyString(), any())).thenReturn(query);
            when(query.setFirstResult(anyInt())).thenReturn(query);
            when(query.setMaxResults(anyInt())).thenReturn(query);
            if (sql.contains("information_schema.TABLES")) {
                when(query.getResultList()).thenReturn(List.of("hl7_msh"));
            } else {
                when(query.getResultList()).thenReturn(List.of());
            }
            return query;
        });

        LegacyLabInboxDao dao = new LegacyLabInboxDao();
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        Filter filter = new Filter("", "", "", false, true, "999998", "N", "abnormalOnly",
                "", "", DateSearchType.SERVICE_OBSERVATION);

        dao.findPage(Source.PATHNET, filter, null, null, 0, 20);

        assertThat(executedSql)
                .anySatisfy(sql -> assertThat(sql)
                        .contains("obx.abnormal_flags IN ('A', 'AA', 'H', 'HH', 'L', 'LL', '<', '>')"));
    }
}
