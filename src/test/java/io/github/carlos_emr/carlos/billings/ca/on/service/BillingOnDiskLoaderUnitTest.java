/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONDiskNameDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFilenameDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONHeaderDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONDiskName;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFilename;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Direct unit tests for {@link BillingOnDiskLoader}. Exercises the {@code
 * getMRIList} happy and exception paths — the latter pins the Phase 2
 * silent-failure fix that improved the log context when DAO calls throw.
 *
 * @since 2026-04-29
 */
@DisplayName("BillingOnDiskLoader")
@Tag("unit")
@Tag("billing")
class BillingOnDiskLoaderUnitTest {

    private BillingONHeaderDao headerDao;
    private BillingONDiskNameDao diskNameDao;
    private BillingONFilenameDao filenameDao;
    private BillingOnDiskLoader loader;
    private BillingOnOutputFilenames outputFilenames;

    @BeforeEach
    void setUp() {
        headerDao = mock(BillingONHeaderDao.class);
        diskNameDao = mock(BillingONDiskNameDao.class);
        filenameDao = mock(BillingONFilenameDao.class);
        outputFilenames = mock(BillingOnOutputFilenames.class);
        loader = new BillingOnDiskLoader(headerDao, diskNameDao, filenameDao, outputFilenames);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnPopulatedDtos_whenGetMRIListHappyPath() {
        BillingONDiskName d = new BillingONDiskName();
        d.setMonthCode("202604");
        d.setBatchCount(1);
        d.setOhipFilename("A.B");
        d.setGroupNo("0");
        d.setClaimRecord("0");
        d.setCreateDateTime(new Date());
        d.setTimestamp(new Date());
        d.setStatus("0");
        d.setTotal("0.00");
        when(diskNameDao.findByCreateDateRangeAndStatus(any(), any(), anyString()))
                .thenReturn(List.of(d));
        when(filenameDao.findByDiskIdAndStatus(anyInt(), anyString()))
                .thenReturn(List.<BillingONFilename>of());

        List<Object> result = loader.getMRIList("2026-01-01", "2026-12-31", "0");

        // Pin every projection field so a future regression that re-maps the
        // entity → DTO assignment surfaces in this test.
        assertThat(result).hasSize(1);
        io.github.carlos_emr.carlos.billings.ca.on.dto.BillingDiskNameDto dto =
                (io.github.carlos_emr.carlos.billings.ca.on.dto.BillingDiskNameDto) result.get(0);
        assertThat(dto.getMonthCode()).isEqualTo("202604");
        assertThat(dto.getOhipfilename()).isEqualTo("A.B");
        assertThat(dto.getGroupno()).isEqualTo("0");
        assertThat(dto.getStatus()).isEqualTo("0");
        assertThat(dto.getTotal()).isEqualTo("0.00");
    }

    @Test
    void shouldThrowTyped_whenGetMRIListThrows() {
        // Updated contract: throw a typed BillingDataLoadException rather
        // than return null so the action's exception mapping renders an
        // explicit error instead of a silently empty MRI grid the operator
        // would interpret as "clean books". The original cause is preserved
        // for log inspection.
        RuntimeException cause = new RuntimeException("DB outage simulation");
        when(diskNameDao.findByCreateDateRangeAndStatus(any(), any(), anyString()))
                .thenThrow(cause);

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> loader.getMRIList("2026-01-01", "2026-12-31", "0"))
                .isInstanceOf(BillingDataLoadException.class)
                .hasMessageContaining("Failed to load MRI list")
                .hasCause(cause)
                .satisfies(t -> {
                    BillingDataLoadException d = (BillingDataLoadException) t;
                    org.assertj.core.api.Assertions.assertThat(d.phase())
                            .isEqualTo(BillingDataLoadException.Phase.DAO_QUERY);
                    org.assertj.core.api.Assertions.assertThat(d.context())
                            .containsEntry("startDate", "2026-01-01")
                            .containsEntry("endDate", "2026-12-31")
                            .containsEntry("status", "0");
                });
    }

    @Test
    void shouldThrowTyped_whenDateStringsAreUnparseable() {
        // SimpleDateFormat.parse throws ParseException; the catch wraps it
        // in BillingDataLoadException so callers see a real failure rather
        // than a phantom-empty list.
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> loader.getMRIList("not-a-date", "also-bad", "0"))
                .isInstanceOf(BillingDataLoadException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldQueryThroughEndOfLastDay_whenMriRangeCarriesTimestamps() throws Exception {
        // OSCAR 19 parsed the end bound as a timestamp; a date-only parse stopped the
        // range at 31 December 00:00:00 and hid every disk created that day.
        when(diskNameDao.findByCreateDateRangeAndStatus(any(), any(), anyString()))
                .thenReturn(List.of());

        loader.getMRIList("2026-01-01 00:00:01", "2026-12-31 23:59:59", "U");

        org.mockito.ArgumentCaptor<Date> end = org.mockito.ArgumentCaptor.forClass(Date.class);
        org.mockito.Mockito.verify(diskNameDao).findByCreateDateRangeAndStatus(any(), end.capture(), org.mockito.ArgumentMatchers.eq("U"));
        assertThat(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(end.getValue()))
                .isEqualTo("2026-12-31 23:59:59");
    }

    @Test
    void shouldHoldNoSharedDateFormat_forTypeContract() {
        // SimpleDateFormat is mutable and the loader is a singleton serving concurrent requests.
        assertThat(BillingOnDiskLoader.class.getDeclaredFields())
                .noneMatch(field -> java.text.Format.class.isAssignableFrom(field.getType()));
    }

    @Test
    void shouldFormatDiskDatesAsBefore_whenDiskHasSqlTimestamp() {
        BillingONDiskName d = new BillingONDiskName();
        d.setCreateDateTime(java.sql.Timestamp.valueOf("2026-04-01 13:05:09"));
        d.setTimestamp(java.sql.Timestamp.valueOf("2026-04-01 13:05:09"));
        // getDiskCreateDate reads find(int); getDisknameObj reads find(Object). Stub both.
        when(diskNameDao.find(12)).thenReturn(d);
        when(diskNameDao.find((Object) 12)).thenReturn(d);

        assertThat(loader.getDiskCreateDate("12")).isEqualTo("2026-04-01");
        assertThat(loader.getDisknameObj("12").getCreatedatetime()).isEqualTo("2026-04-01 13:05:09");
    }

    @Test
    void shouldFormatThePriorGroupDiskDate_whenTheDaoFindsAPreviousDisk() {
        var currentDate = Timestamp.valueOf("2026-04-04 09:02:07");
        var current = new BillingONDiskName();
        current.setGroupNo("8123");
        current.setCreateDateTime(currentDate);
        var previous = new BillingONDiskName();
        previous.setCreateDateTime(Timestamp.valueOf("2026-04-02 23:55:00"));
        when(diskNameDao.find((Object) 12)).thenReturn(current);
        when(diskNameDao.getPrevDiskCreateDate(currentDate, "8123")).thenReturn(previous);

        assertThat(loader.getPrevDiskCreateDate("12")).isEqualTo("2026-04-02");
        verify(diskNameDao).getPrevDiskCreateDate(currentDate, "8123");
    }

    @Test
    void shouldProjectTheBatchAndBothTimestamps_forTheChosenDiskAndProvider() {
        var provider = new BillingProviderDto();
        provider.setOhipNo("960123");
        var batch = new BillingONHeader();
        batch.setProviderRegNum("960123");
        batch.setBatchDate(Timestamp.valueOf("2026-04-02 23:55:00"));
        batch.setCreateDateTime(Timestamp.valueOf("2026-04-02 23:57:21"));
        batch.setUpdateDateTime(Timestamp.valueOf("2026-04-03 13:04:18"));
        when(headerDao.findByDiskIdAndProviderRegNum(12, "960123")).thenReturn(List.of(batch));

        var result = loader.getBatchHeaderObj(provider, "12");

        assertThat(result.getDiskId()).isEqualTo("12");
        assertThat(result.getProviderRegNum()).isEqualTo("960123");
        assertThat(result.getBatchDate()).isEqualTo("2026-04-02");
        assertThat(result.getCreatedatetime()).isEqualTo("2026-04-02 23:57:21");
        assertThat(result.getUpdatedatetime()).isEqualTo("2026-04-03 13:04:18");
    }

    @Test
    void shouldReportOhipFilenameInUse_fromAllOntarioOutputNames() {
        when(outputFilenames.isInUse("HJ054321.001")).thenReturn(true);

        assertThat(loader.isOhipFilenameInUse("HJ054321.001")).isTrue();
        assertThat(loader.isOhipFilenameInUse("HJ054321.002")).isFalse();
    }

    @Test
    void shouldReportHtmlFilenameInUse_fromAllOntarioOutputNames() {
        when(outputFilenames.isInUse("HJ054321_001.html")).thenReturn(true);

        assertThat(loader.isHtmlFilenameInUse("HJ054321_001.html")).isTrue();
        assertThat(loader.isHtmlFilenameInUse("HJ054321_002.html")).isFalse();
    }
}
