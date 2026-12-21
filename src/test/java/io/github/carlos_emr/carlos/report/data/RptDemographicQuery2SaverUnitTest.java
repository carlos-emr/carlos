/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.carlos_emr.carlos.commn.dao.DemographicQueryFavouritesDao;
import io.github.carlos_emr.carlos.commn.model.DemographicQueryFavourite;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

@Tag("unit")
@Tag("report")
class RptDemographicQuery2SaverUnitTest extends CarlosUnitTestBase {
    private DemographicQueryFavouritesDao favourites;

    @BeforeEach
    void setUp() {
        favourites = mock(DemographicQueryFavouritesDao.class);
        registerMock(DemographicQueryFavouritesDao.class, favourites);
    }

    @Test
    void shouldPersistWholeMonthCriteria_whenCriteriaAreValid() {
        new RptDemographicQuery2Saver().saveQuery(wholeMonthCriteria());

        var saved = ArgumentCaptor.forClass(DemographicQueryFavourite.class);
        verify(favourites).persist(saved.capture());
        assertThat(saved.getValue().getSelects()).contains("demographic_no");
        assertThat(saved.getValue().getStartYear()).isEqualTo("18m");
        assertThat(saved.getValue().getEndYear()).isEqualTo("24M");
    }

    @Test
    void shouldRejectAnUnknownColumn_beforePersisting() {
        var criteria = wholeMonthCriteria();
        criteria.setSelect(new String[]{"unlisted_column"});

        assertThatThrownBy(() -> new RptDemographicQuery2Saver().saveQuery(criteria))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(favourites);
    }

    @Test
    void shouldRejectAnIncompleteRange_beforePersisting() {
        var criteria = wholeMonthCriteria();
        criteria.setEndYear("");

        assertThatThrownBy(() -> new RptDemographicQuery2Saver().saveQuery(criteria))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(favourites);
    }

    private static RptDemographicReport2Form wholeMonthCriteria() {
        var criteria = new RptDemographicReport2Form();
        criteria.setSelect(new String[]{"demographic_no"});
        criteria.setAge("4");
        criteria.setStartYear("18m");
        criteria.setEndYear("24M");
        return criteria;
    }
}
