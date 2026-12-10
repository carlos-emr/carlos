/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Unit coverage for GST report bill selection and the inclusive end date in {@link GstReportService}.
 *
 * @since 2026-12-10
 */
@DisplayName("GstReportService")
@Tag("unit")
@Tag("billing")
class GstReportServiceUnitTest {

    private BillingONExtDao dao;
    private BillingONCHeader1Dao headerDao;
    private GstReportService service;

    @BeforeEach
    void setUp() {
        dao = mock(BillingONExtDao.class);
        headerDao = mock(BillingONCHeader1Dao.class);
        service = new GstReportService(dao, mock(DemographicManager.class), mock(BillingServiceDao.class), headerDao);
        stubBill(5, "O", "PAT");
    }

    private static BillingONExt ext(int billingNo, String key, String value) {
        BillingONExt e = new BillingONExt();
        e.setBillingNo(billingNo);
        e.setKeyVal(key);
        e.setValue(value);
        e.setDemographicNo(7);
        e.setDateTime(ConversionUtils.fromTimestampString("2026-02-28 14:30:00"));
        return e;
    }

    private void stubBill(int billingNo, String status, String payProgram) {
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setStatus(status);
        header.setPayProgram(payProgram);
        when(headerDao.find(Integer.valueOf(billingNo))).thenReturn(header);
        when(dao.find(eq(billingNo), eq("gst"), any(), any())).thenReturn(List.of(ext(billingNo, "gst", "1.30")));
        when(dao.find(eq(billingNo), eq("total"), any(), any())).thenReturn(List.of(ext(billingNo, "total", "11.30")));
    }

    private void providerHas(int... billingNos) {
        List<BillingONExt> rows = new java.util.ArrayList<>();
        for (int n : billingNos) {
            rows.add(ext(n, "provider_no", "100"));
        }
        when(dao.find("provider_no", "100")).thenReturn(rows);
    }

    @Test
    @DisplayName("should list each bill once when the provider has several provider_no rows")
    void shouldListEachBillOnce_whenProviderHasSeveralProviderNoRows() {
        providerHas(5, 5);

        List<Properties> result = service.getGST(null, "100", "2026-02-01", "2026-02-28");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getProperty("gst")).isEqualTo("1.30");
        assertThat(result.get(0).getProperty("total")).isEqualTo("11.30");
        verify(dao, times(1)).find(eq(5), eq("gst"), any(), any());
    }

    @Test
    @DisplayName("should skip a bill when its claim header is deleted")
    void shouldSkipBill_whenClaimHeaderIsDeleted() {
        stubBill(5, "D", "PAT");
        providerHas(5);

        assertThat(service.getGST(null, "100", "2026-02-01", "2026-02-28")).isEmpty();
        verify(dao, never()).find(any(), eq("gst"), any(), any());
    }

    @Test
    @DisplayName("should skip a bill when its pay program is not third party")
    void shouldSkipBill_whenPayProgramIsNotThirdParty() {
        stubBill(5, "O", "HCP");
        stubBill(6, "O", null);
        providerHas(5, 6);

        assertThat(service.getGST(null, "100", "2026-02-01", "2026-02-28")).isEmpty();
        verify(dao, never()).find(any(), eq("gst"), any(), any());
    }

    @Test
    @DisplayName("should skip a bill when its claim header is missing")
    void shouldSkipBill_whenClaimHeaderIsMissing() {
        when(headerDao.find(Integer.valueOf(5))).thenReturn(null);
        providerHas(5);

        assertThat(service.getGST(null, "100", "2026-02-01", "2026-02-28")).isEmpty();
        verify(dao, never()).find(any(), eq("gst"), any(), any());
    }

    @Test
    @DisplayName("should keep a settled bill and a bill of another non-deleted status")
    void shouldKeepBill_whenStatusIsNotDeleted() {
        stubBill(5, "S", "OCF");
        providerHas(5);

        assertThat(service.getGST(null, "100", "2026-02-01", "2026-02-28")).hasSize(1);
    }

    @Test
    @DisplayName("should query up to the day after the end date when an end date is given")
    void shouldQueryUpToDayAfterEndDate_whenEndDateGiven() {
        providerHas(5);

        service.getGST(null, "100", "2026-02-01", "2026-02-28");

        ArgumentCaptor<Date> starts = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> ends = ArgumentCaptor.forClass(Date.class);
        verify(dao).find(eq(5), eq("gst"), starts.capture(), ends.capture());
        verify(dao).find(eq(5), eq("total"), starts.capture(), ends.capture());
        assertThat(starts.getAllValues()).containsOnly(ConversionUtils.fromDateString("2026-02-01"));
        assertThat(ends.getAllValues()).containsOnly(ConversionUtils.fromDateString("2026-03-01"));
    }

    @Test
    @DisplayName("should pass a null end when the end date is blank")
    void shouldPassNullEnd_whenEndDateIsBlank() {
        providerHas(5);

        service.getGST(null, "100", "2026-02-01", "");

        ArgumentCaptor<Date> ends = ArgumentCaptor.forClass(Date.class);
        verify(dao).find(eq(5), eq("gst"), any(), ends.capture());
        assertThat(ends.getValue()).isNull();
    }
}
