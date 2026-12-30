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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingRaReportService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaSummaryViewModel;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for the OB and colposcopy code lists the RA summary looks up. */
@DisplayName("OnRaSummaryViewModelAssembler")
@Tag("unit")
@Tag("billing")
class OnRaSummaryViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    @Test
    @SuppressWarnings("unchecked")
    void shouldPassTheObAndColposcopyCodesAsSeparateElements_whenAssemblingASummary() {
        BillingRaReportService report = mock(BillingRaReportService.class);
        when(report.getProviderListFromRAReport("5")).thenReturn(List.of(provider("123456")));
        when(report.getRASummary(eq("5"), any(), anyList(), anyList(), any(Map.class))).thenReturn(List.of());
        OnRaSummaryViewModelAssembler assembler = new OnRaSummaryViewModelAssembler(report);

        assembler.assemble("5", "");

        ArgumentCaptor<List<String>> codes = ArgumentCaptor.forClass(List.class);
        verify(report, times(2)).getRABillingNo4Code(eq("5"), codes.capture());
        assertThat(codes.getAllValues().get(0)).containsExactly("P006A", "P020A", "P022A", "P028A", "P023A",
                "P007A", "P009A", "P011A", "P008B", "P018B", "E502A", "C989A", "E409A", "E410A", "E411A", "H001A");
        assertThat(codes.getAllValues().get(1)).containsExactly("A004A", "A005A", "Z731A", "Z666A", "Z730A", "Z720A");
        assertThat(codes.getAllValues()).flatExtracting(l -> l).noneMatch(c -> c.contains("'"));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void shouldShowTheObTotal_whenTheReportServiceFindsObClaims() {
        BillingRaReportService report = mock(BillingRaReportService.class);
        when(report.getProviderListFromRAReport("5")).thenReturn(List.of(provider("123456")));
        when(report.getRASummary(eq("5"), any(), anyList(), anyList(), any(Map.class))).thenAnswer(invocation -> {
            Map totals = invocation.getArgument(4);
            totals.put("xml_ob_total", new BigDecimal("12.50"));
            totals.put("xml_co_total", new BigDecimal("3.00"));
            return List.of();
        });
        OnRaSummaryViewModelAssembler assembler = new OnRaSummaryViewModelAssembler(report);

        OnRaSummaryViewModel model = assembler.assemble("5", "");

        assertThat(model.getObTotal()).isEqualByComparingTo("12.50");
        assertThat(model.getCoTotal()).isEqualByComparingTo("3.00");
    }

    private static Properties provider(String ohip) {
        Properties row = new Properties();
        row.setProperty("providerohip_no", ohip);
        return row;
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldQueryOnlyTheSelectedProvider_whenOpeningOrFilteringTheSummary() {
        BillingRaReportService report = mock(BillingRaReportService.class);
        when(report.getProviderListFromRAReport("5"))
                .thenReturn(List.of(provider(" "), provider("123456"), provider("234567")));
        OnRaSummaryViewModelAssembler assembler = new OnRaSummaryViewModelAssembler(report);

        for (String choice : new String[]{null, "", "  ", "all", " all "}) {
            OnRaSummaryViewModel model = assembler.assemble("5", choice);
            assertThat(model.getSelectedProviderOhip()).isEqualTo("123456");
            assertThat(model.getProviderOptions()).hasSize(2);
        }
        assertThat(assembler.assemble("5", "234567").getSelectedProviderOhip()).isEqualTo("234567");
        verify(report, times(5)).getRASummary(eq("5"), eq("123456"), anyList(), anyList(), any(Map.class));
        verify(report).getRASummary(eq("5"), eq("234567"), anyList(), anyList(), any(Map.class));
    }

    @Test
    void shouldReturnAnEmptySummary_whenNoProviderHasDetailRows() {
        BillingRaReportService report = mock(BillingRaReportService.class);
        OnRaSummaryViewModel model = new OnRaSummaryViewModelAssembler(report).assemble("5", null);
        assertThat(model.getProviderOptions()).isEmpty();
        assertThat(model.getSummaryRows()).isEmpty();
    }
}
