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

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportControlViewModel;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code BillingReportControlViewModelAssembler} control-panel defaults and flags. */
@DisplayName("BillingReportControlViewModelAssembler")
@Tag("unit")
@Tag("billing")
class BillingReportControlViewModelAssemblerUnitTest {

    @Test
    void shouldTreatNullProviderDaoResult_asEmptyOptions() {
        ReportProviderDao reportProviderDao = mock(ReportProviderDao.class);
        when(reportProviderDao.search_reportprovider("billingreport")).thenReturn(null);

        BillingReportControlViewModel model =
                new BillingReportControlViewModelAssembler(reportProviderDao)
                        .assemble(new MockHttpServletRequest(), null);

        assertThat(model.getProviderOptions()).isEmpty();
    }

    @Test
    void shouldDefaultUnbilledStatusFilters_toExcluded() {
        BillingReportControlViewModel model =
                new BillingReportControlViewModelAssembler(mock(ReportProviderDao.class))
                        .assemble(new MockHttpServletRequest(), null);

        assertThat(model.isIncludeNoShow()).isFalse();
        assertThat(model.isIncludeCancelled()).isFalse();
    }

    @Test
    void shouldEchoUnbilledStatusFilters_whenCheckboxesSubmitted() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("reportAction", "unbilled");
        request.setParameter("includeNoShow", "true");
        request.setParameter("includeCancelled", "true");

        BillingReportControlViewModel model =
                new BillingReportControlViewModelAssembler(mock(ReportProviderDao.class))
                        .assemble(request, null);

        assertThat(model.isIncludeNoShow()).isTrue();
        assertThat(model.isIncludeCancelled()).isTrue();
    }
}
