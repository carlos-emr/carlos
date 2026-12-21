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
package io.github.carlos_emr.carlos.report.data;

import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.projection.FluReportDemographicRow;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mapping contract between the DAO projection and the fields the Flu Billing
 * Report JSP renders.
 *
 * <p>{@code RptFluReportData} resolves its DAOs through {@code SpringUtils},
 * so this extends {@link CarlosUnitTestBase} for the shared static mock and its
 * deterministic teardown rather than opening its own.</p>
 */
@DisplayName("Flu billing report demographic projection mapping")
class RptFluReportDataUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should map every demographic query column to its patient detail field")
    void shouldMapEveryQueryColumn_toItsPatientDetailField() {
        DemographicDao demographicDao = createAndRegisterMock(DemographicDao.class);
        when(demographicDao.findDemographicsForFluReport("-1"))
            .thenReturn(List.of(new FluReportDemographicRow(
                "714", "Patient,Flu", "416-555-0714", "RO", "AC", "1940-06-15", "85"
            )));

        RptFluReportData reportData = new RptFluReportData();
        reportData.fluReportGenerate("-1", "2026");

        assertThat(reportData.years).isEqualTo("2026");
        assertThat(reportData.demoList).singleElement().satisfies(patient -> {
            assertThat(patient.demoNo).isEqualTo("714");
            assertThat(patient.demoName).isEqualTo("Patient,Flu");
            assertThat(patient.demoPhone).isEqualTo("416-555-0714");
            assertThat(patient.demoRosterStatus).isEqualTo("RO");
            assertThat(patient.demoPatientStatus).isEqualTo("AC");
            assertThat(patient.demoDOB).isEqualTo("1940-06-15");
            assertThat(patient.demoAge).isEqualTo("85");
        });
        verify(demographicDao).findDemographicsForFluReport("-1");
    }

    @Test
    @DisplayName("should carry the projection's null-coalesced blanks through to the report struct")
    void shouldCarryCoalescedBlanks_throughToTheReportStruct() {
        // The null -> "" coalescing itself happens in the FluReportDemographicRow
        // compact constructor, so this pins the end-to-end guarantee the JSP relies
        // on — a NULL database column reaches the cell as a blank, never the literal
        // text "null" — rather than any null handling inside fluReportGenerate.
        DemographicDao demographicDao = createAndRegisterMock(DemographicDao.class);
        when(demographicDao.findDemographicsForFluReport("999998"))
            .thenReturn(List.of(new FluReportDemographicRow(null, null, null, null, null, null, null)));

        RptFluReportData reportData = new RptFluReportData();
        reportData.fluReportGenerate("999998", "2026");

        assertThat(reportData.demoList).singleElement().satisfies(patient -> {
            assertThat(patient.demoNo).isEmpty();
            assertThat(patient.demoName).isEmpty();
            assertThat(patient.demoPhone).isEmpty();
            assertThat(patient.demoRosterStatus).isEmpty();
            assertThat(patient.demoPatientStatus).isEmpty();
            assertThat(patient.demoDOB).isEmpty();
            assertThat(patient.demoAge).isEmpty();
        });
    }

    @Test
    @DisplayName("should leave the billing date cell blank when the patient has no flu claim that year")
    void shouldLeaveBillingDateBlank_whenNoClaimInReportYear() {
        // Regression guard for the "&nbsp;" sentinel: the JSP renders this value
        // through <carlos:encode context="html"/>, which escapes the ampersand and
        // printed the literal characters "&nbsp;" for every unvaccinated patient —
        // exactly the rows this recall report exists to surface.
        DemographicDao demographicDao = createAndRegisterMock(DemographicDao.class);
        when(demographicDao.findDemographicsForFluReport("-1"))
            .thenReturn(List.of(new FluReportDemographicRow(
                "714", "Patient,Flu", "416-555-0714", "RO", "AC", "1940-06-15", "85"
            )));
        BillingONCHeader1Dao billingDao = createAndRegisterMock(BillingONCHeader1Dao.class);
        when(billingDao.findBillingsByDemoNoCh1HeaderServiceCodeAndDate(
            any(), anyList(), any(), any())).thenReturn(List.of());

        RptFluReportData reportData = new RptFluReportData();
        reportData.fluReportGenerate("-1", "2026");

        assertThat(reportData.demoList).singleElement().satisfies(patient ->
            assertThat(patient.getBillingDate("2026")).isEmpty());
    }

    @Test
    @DisplayName("should scope the billing lookup to the report year and both flu service codes")
    void shouldScopeBillingLookup_toTheReportYearAndFluCodes() {
        // Pins the arguments, not just the outcome. With any() matchers a swapped
        // date range, the current year in place of the report year, or a dropped
        // G591A all still produced a plausible-looking blank cell -- and a blank
        // cell in this report means "this patient still needs a flu shot".
        DemographicDao demographicDao = createAndRegisterMock(DemographicDao.class);
        when(demographicDao.findDemographicsForFluReport("-1"))
            .thenReturn(List.of(new FluReportDemographicRow(
                "714", "Patient,Flu", "416-555-0714", "RO", "AC", "1940-06-15", "85"
            )));
        BillingONCHeader1 claim = new BillingONCHeader1();
        claim.setBillingDate(ConversionUtils.fromDateString("2025-10-20"));
        BillingONCHeader1Dao billingDao = createAndRegisterMock(BillingONCHeader1Dao.class);
        when(billingDao.findBillingsByDemoNoCh1HeaderServiceCodeAndDate(
            any(), anyList(), any(), any())).thenReturn(List.of(claim));

        RptFluReportData reportData = new RptFluReportData();
        reportData.fluReportGenerate("-1", "2025");

        assertThat(reportData.demoList).singleElement().satisfies(patient ->
            assertThat(patient.getBillingDate("2025")).isEqualTo("2025-10-20"));

        ArgumentCaptor<Integer> demographicNo = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<List<String>> serviceCodes = ArgumentCaptor.captor();
        ArgumentCaptor<Date> from = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> to = ArgumentCaptor.forClass(Date.class);
        verify(billingDao).findBillingsByDemoNoCh1HeaderServiceCodeAndDate(
            demographicNo.capture(), serviceCodes.capture(), from.capture(), to.capture());

        assertThat(demographicNo.getValue()).isEqualTo(714);
        assertThat(serviceCodes.getValue()).containsExactlyInAnyOrder("G590A", "G591A");
        assertThat(ConversionUtils.toDateString(from.getValue())).isEqualTo("2025-01-01");
        assertThat(ConversionUtils.toDateString(to.getValue())).isEqualTo("2025-12-31");
    }
}
