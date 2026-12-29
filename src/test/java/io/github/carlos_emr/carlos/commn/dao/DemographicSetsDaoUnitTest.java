/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Report adapter and fallback contracts, independent of the database provider. */
@Tag("unit")
class DemographicSetsDaoUnitTest {
    @Test
    void legacyDaoWithoutPagingFailsExplicitlyInsteadOfReturningAnIncompleteSet() {
        var dao = mock(DemographicSetsDao.class, CALLS_REAL_METHODS);
        assertThatThrownBy(() -> dao.findBySetNamePage("FollowUp", 1, 10))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void reportSendsOneCompleteBatchOnlyAfterValidatingAllIds() {
        var dao = mock(DemographicSetsDao.class);
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(DemographicSetsDao.class)).thenReturn(dao);
            var report = new DemographicSets();
            var invalidReport = List.of("3", "bad");
            assertThatThrownBy(() -> report.addDemographicSet("FollowUp", invalidReport))
                    .isInstanceOf(NumberFormatException.class);
            verifyNoInteractions(dao);
            report.addDemographicSet("FollowUp", List.of("3", "5"));
            verify(dao).addActiveMembers("FollowUp", List.of(3, 5));
        }
    }
}
