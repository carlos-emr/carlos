/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.data;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Vector;

import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.model.EChart;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EctSplitChart}.
 */
@Tag("unit")
@Tag("encounter")
@DisplayName("EctSplitChart unit tests")
class EctSplitChartUnitTest {

    @Test
    @DisplayName("should return split chart revision ids and dates from injected DAO")
    void shouldReturnSplitCharts_whenMatchingRevisionsExist() {
        EChartDao dao = mock(EChartDao.class);
        EChart revision = new EChart();
        revision.setId(42);
        revision.setTimestamp(new GregorianCalendar(2026, Calendar.MARCH, 15).getTime());
        when(dao.findByDemoIdAndSubject(900001, "SPLIT CHART")).thenReturn(List.of(revision));

        Vector<String[]> charts = new EctSplitChart(dao).getSplitCharts("900001");

        assertThat(charts).hasSize(1);
        assertThat(charts.get(0)).containsExactly("42", "2026-03-15");
        verify(dao).findByDemoIdAndSubject(900001, "SPLIT CHART");
    }

    @Test
    @DisplayName("should return empty vector when patient has no split chart revisions")
    void shouldReturnEmptyVector_whenNoSplitChartsExist() {
        EChartDao dao = mock(EChartDao.class);
        when(dao.findByDemoIdAndSubject(900002, "SPLIT CHART")).thenReturn(List.of());

        Vector<String[]> charts = new EctSplitChart(dao).getSplitCharts("900002");

        assertThat(charts).isEmpty();
        verify(dao).findByDemoIdAndSubject(900002, "SPLIT CHART");
    }
}
