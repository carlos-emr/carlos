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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.Demographic;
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
    private DemographicManager demographicManager;
    private GstReportService service;

    @BeforeEach
    void setUp() {
        dao = mock(BillingONExtDao.class);
        headerDao = mock(BillingONCHeader1Dao.class);
        demographicManager = mock(DemographicManager.class);
        service = new GstReportService(dao, demographicManager, mock(BillingServiceDao.class), headerDao);
        stubBill(5, "O", "PAT");
    }

    private static BillingONExt ext(int billingNo, String key, String value) {
        return ext(billingNo, key, value, "2026-02-28 14:30:00");
    }

    private static BillingONExt ext(int billingNo, String key, String value, String timestamp) {
        BillingONExt e = new BillingONExt();
        e.setBillingNo(billingNo);
        e.setKeyVal(key);
        e.setValue(value);
        e.setDemographicNo(7);
        e.setDateTime(ConversionUtils.fromTimestampString(timestamp));
        return e;
    }

    private void stubBill(int billingNo, String status, String payProgram) {
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setStatus(status);
        header.setPayProgram(payProgram);
        when(headerDao.find(Integer.valueOf(billingNo))).thenReturn(header);
        when(dao.getBillingExtItems(String.valueOf(billingNo))).thenReturn(
                List.of(ext(billingNo, "gst", "0.50"), ext(billingNo, "gst", "1.30"), ext(billingNo, "total", "11.30")));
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
        verify(dao, times(1)).getBillingExtItems("5");
    }

    @Test
    @DisplayName("should skip a bill when its claim header is deleted")
    void shouldSkipBill_whenClaimHeaderIsDeleted() {
        stubBill(5, "D", "PAT");
        providerHas(5);

        assertThat(service.getGST(null, "100", "2026-02-01", "2026-02-28")).isEmpty();
        verify(dao, never()).getBillingExtItems(any());
    }

    @Test
    @DisplayName("should skip a bill when its pay program is not third party")
    void shouldSkipBill_whenPayProgramIsNotThirdParty() {
        stubBill(5, "O", "HCP");
        stubBill(6, "O", null);
        providerHas(5, 6);

        assertThat(service.getGST(null, "100", "2026-02-01", "2026-02-28")).isEmpty();
        verify(dao, never()).getBillingExtItems(any());
    }

    @Test
    @DisplayName("should skip a bill when its claim header is missing")
    void shouldSkipBill_whenClaimHeaderIsMissing() {
        when(headerDao.find(Integer.valueOf(5))).thenReturn(null);
        providerHas(5);

        assertThat(service.getGST(null, "100", "2026-02-01", "2026-02-28")).isEmpty();
        verify(dao, never()).getBillingExtItems(any());
    }

    @Test
    @DisplayName("should keep a settled bill and a bill of another non-deleted status")
    void shouldKeepBill_whenStatusIsNotDeleted() {
        stubBill(5, "S", "OCF");
        providerHas(5);

        assertThat(service.getGST(null, "100", "2026-02-01", "2026-02-28")).hasSize(1);
    }

    @Test
    void shouldExcludeAnInvoice_whenItsEffectiveGstFallsAfterTheEndDate() {
        providerHas(5);
        assertThat(service.getGST(null, "100", "2026-02-01", "2026-02-27")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "invalid", "2026-02-31"})
    void shouldReturnNoRows_whenEitherReportBoundIsMissingOrInvalid(String invalidDate) {
        providerHas(5);
        assertThat(service.getGST(null, "100", "2026-02-01", invalidDate)).isEmpty();
        assertThat(service.getGST(null, "100", invalidDate, "2026-02-28")).isEmpty();
        verify(dao, never()).find("provider_no", "100");
    }

    @Test
    void shouldSelectGstAndTotalWithinTheWindow_whenAnInvoiceHasSeveralDatedVersions() {
        providerHas(5);
        when(dao.getBillingExtItems("5")).thenReturn(List.of(
                ext(5, "gst", "1.20", "2026-02-28 00:00:00"),
                ext(5, "gst", "1.30"),
                ext(5, "total", "11.30"),
                ext(5, "gst", "9.30", "2026-03-01 00:00:00"),
                ext(5, "total", "99.30", "2026-03-01 00:00:00")));

        assertThat(service.getGST(null, "100", "2026-02-28", "2026-02-28")).singleElement()
                .satisfies(row -> {
                    assertThat(row.getProperty("gst")).isEqualTo("1.30");
                    assertThat(row.getProperty("total")).isEqualTo("11.30");
                });
    }

    @Test
    void shouldRetainOnlyRelevantAmounts_whenTheInvoiceHasOlderOrUndatedExtensions() {
        providerHas(5);
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setLastName("GST");
        when(demographicManager.getDemographic(null, 7)).thenReturn(patient);
        when(dao.getBillingExtItems("5")).thenReturn(List.of(
                ext(5, "gst", "1.30"),
                ext(5, "gst", "83.00", null),
                ext(5, "gst", "37.00", "2026-02-27 23:59:59"),
                ext(5, "total", "96.00", "2026-02-27 23:59:59"),
                ext(5, "payment", "11.30")));

        assertThat(service.getGST(null, "100", "2026-02-28", "2026-02-28")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("gst", "1.30")
                        .containsEntry("date", "2026-02-28").containsEntry("name", "FAKE GST")
                        .doesNotContainKey("total"));
    }

    @Test
    void shouldReturnBlankAmounts_whenAnActiveLegacyExtensionHasNoValue() {
        providerHas(5);
        when(dao.getBillingExtItems("5")).thenReturn(List.of(ext(5, "gst", null), ext(5, "total", null)));

        assertThat(service.getGST(null, "100", "2026-02-01", "2026-02-28")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("gst", "").containsEntry("total", "")
                        .doesNotContainKey("name"));
    }
}
