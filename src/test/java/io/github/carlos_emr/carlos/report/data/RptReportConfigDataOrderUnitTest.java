/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.data;

import java.sql.SQLException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.ReportConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTableFieldCaptionDao;
import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.commn.service.ReportConfigurationService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RptReportConfigData#updateRecordOrder} and
 * {@link ReportConfigurationService#moveBefore} / {@link ReportConfigurationService#shiftAndRemove}.
 *
 * @since 2026-12-03
 */
@DisplayName("RptReportConfigData and ReportConfigurationService ordering")
@Tag("unit")
@Tag("report")
class RptReportConfigDataOrderUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldDelegateFiveArgumentUpdateRecordOrder_toMoveBefore() {
        createAndRegisterMock(ReportConfigDao.class);
        ReportConfigurationService service = createAndRegisterMock(ReportConfigurationService.class);

        RptReportConfigData data = new RptReportConfigData();
        boolean result = data.updateRecordOrder("savedA", "12", "34", "2", "56");

        assertThat(result).isTrue();
        verify(service).moveBefore(12, "savedA", 34, 56);
    }

    @Test
    void shouldDelegateFourArgumentUpdateRecordOrder_toShiftAndRemove() {
        createAndRegisterMock(ReportConfigDao.class);
        ReportConfigurationService service = createAndRegisterMock(ReportConfigurationService.class);

        RptReportConfigData data = new RptReportConfigData();
        boolean result = data.updateRecordOrder("savedA", "12", "34", "2");

        assertThat(result).isTrue();
        verify(service).shiftAndRemove(12, "savedA", 34, 2);
    }

    @Test
    void shouldThrowSqlExceptionAndTrimText_whenParsingReportIdentifiersAndValues() throws Exception {
        assertThat(RptReportConfigData.parseReportId("42")).isEqualTo(42);
        assertThatThrownBy(() -> RptReportConfigData.parseReportId("not-an-id"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("Invalid report identifier");
        assertThat(RptReportConfigData.text(null)).isEmpty();
        assertThat(RptReportConfigData.text("  caption  ")).isEqualTo("caption");
    }

    @Test
    void shouldTreatMovingRowBeforeItself_asNoOp() {
        ReportConfigDao configDao = mock(ReportConfigDao.class);
        ReportTableFieldCaptionDao captionDao = mock(ReportTableFieldCaptionDao.class);
        ReportConfig row = configRow(1, 10, "v1", 1);
        when(configDao.findByReportIdAndSaveForUpdate(10, "v1")).thenReturn(List.of(row));

        new ReportConfigurationService(configDao, captionDao).moveBefore(10, "v1", 1, 1);

        assertThat(row.getOrderNo()).isEqualTo(1);
        verify(configDao, never()).merge(any());
    }

    @Test
    void shouldThrowIllegalArgumentException_whenOriginalOrTargetMissingInMoveBefore() {
        ReportConfigDao configDao = mock(ReportConfigDao.class);
        ReportTableFieldCaptionDao captionDao = mock(ReportTableFieldCaptionDao.class);
        ReportConfig row = configRow(1, 10, "v1", 1);
        when(configDao.findByReportIdAndSaveForUpdate(10, "v1")).thenReturn(List.of(row));

        ReportConfigurationService service = new ReportConfigurationService(configDao, captionDao);

        assertThatThrownBy(() -> service.moveBefore(10, "v1", 99, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Report configuration");
        assertThatThrownBy(() -> service.moveBefore(10, "v1", 1, 99))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Target configuration");
    }

    @Test
    void shouldRenumberTiedOrderPositions_whenMovingRowBeforeFirstRow() {
        ReportConfigDao configDao = mock(ReportConfigDao.class);
        ReportTableFieldCaptionDao captionDao = mock(ReportTableFieldCaptionDao.class);
        ReportConfig first = configRow(1, 10, "v1", 1);
        ReportConfig second = configRow(2, 10, "v1", 1);
        ReportConfig third = configRow(3, 10, "v1", 2);
        when(configDao.findByReportIdAndSaveForUpdate(10, "v1")).thenReturn(List.of(first, second, third));

        new ReportConfigurationService(configDao, captionDao).moveBefore(10, "v1", 3, 1);

        assertThat(third.getOrderNo()).isEqualTo(1);
        assertThat(first.getOrderNo()).isEqualTo(2);
        assertThat(second.getOrderNo()).isEqualTo(3);
        verify(configDao).merge(third);
        verify(configDao).merge(first);
        verify(configDao).merge(second);
    }

    @Test
    void shouldThrowOrSkipMerge_forInvalidOrUnchangedShiftAndRemove() {
        ReportConfigDao configDao = mock(ReportConfigDao.class);
        ReportTableFieldCaptionDao captionDao = mock(ReportTableFieldCaptionDao.class);
        ReportConfig row = configRow(5, 10, "v1", 3);
        when(configDao.findByReportIdAndSaveForUpdate(10, "v1")).thenReturn(List.of(row));

        ReportConfigurationService service = new ReportConfigurationService(configDao, captionDao);

        assertThatThrownBy(() -> service.shiftAndRemove(10, "v1", 999, 1))
                .isInstanceOf(IllegalArgumentException.class);
        service.shiftAndRemove(10, "v1", 5, 3);
        verify(configDao, never()).merge(any());
    }

    private static ReportConfig configRow(int id, int reportId, String save, int orderNo) {
        ReportConfig r = new ReportConfig();
        r.setId(id);
        r.setReportId(reportId);
        r.setSave(save);
        r.setOrderNo(orderNo);
        return r;
    }
}
