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

import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingInrReportViewModel;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Scope;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Verdict;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BillingInrReportViewModelAssembler}: the INR Batch Billing page carries a
 * submission token, and the page shown after a refused batch keeps the provider and the reason
 * (#7154 A8).
 *
 * @since 2026-12-10
 */
@DisplayName("BillingInrReportViewModelAssembler")
@Tag("unit")
@Tag("billing")
class BillingInrReportViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private static final String REFUSAL = "1 of the 1 selected INR rows were already billed on this service date.";

    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final BillingInrDao billingInrDao = mock(BillingInrDao.class);
    private final ClinicLocationDao clinicLocationDao = mock(ClinicLocationDao.class);
    private final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
    private MockHttpServletRequest request;
    private BillingInrReportViewModelAssembler assembler;

    @BeforeEach
    void setUpAssembler() {
        request = new MockHttpServletRequest("POST", "/billing/CA/ON/ViewInrOnGenINRbilling");
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(providerDao.getActiveProviders()).thenReturn(List.of());
        when(clinicLocationDao.findByClinicNo(1)).thenReturn(List.of());
        when(billingInrDao.findCurrentByProviderNo(org.mockito.ArgumentMatchers.anyString())).thenReturn(List.of());
        assembler = new BillingInrReportViewModelAssembler(providerDao, billingInrDao, clinicLocationDao);
    }

    @Test
    void shouldIssueASubmissionToken_whenAssemblingTheReport() {
        request.setParameter("provider_no", "all");

        BillingInrReportViewModel model = assembler.assemble(request, loggedInInfo);

        assertThat(model.getFormSubmissionToken()).isNotBlank();
        assertThat(FormSubmissionGuard.attempt(request.getSession(), model.getFormSubmissionToken(),
                Scope.INR_BATCH, null, 0).verdict()).isEqualTo(Verdict.PROCEED);
        assertThat(model.getRefusalMessage()).isEmpty();
    }

    @Test
    void shouldIssueADifferentToken_whenTheReportIsRenderedAgain() {
        request.setParameter("provider_no", "all");

        String first = assembler.assemble(request, loggedInInfo).getFormSubmissionToken();
        String second = assembler.assemble(request, loggedInInfo).getFormSubmissionToken();

        assertThat(second).isNotEqualTo(first);
    }

    @Test
    void shouldListEveryProvidersRows_whenAssemblingAfterARefusalWithoutAProvider() {
        BillingInrReportViewModel model = assembler.assembleAfterRefusal(request, loggedInInfo, REFUSAL);

        verify(billingInrDao).findCurrentByProviderNo("%");
        assertThat(model.getProviderView()).isEqualTo("all");
        assertThat(model.isAllProvidersSelected()).isTrue();
        assertThat(model.getRefusalMessage()).isEqualTo(REFUSAL);
    }

    @Test
    void shouldListEveryProvidersRows_whenAssemblingAfterARefusalWithABlankProvider() {
        request.setParameter("provider_no", "  ");

        BillingInrReportViewModel model = assembler.assembleAfterRefusal(request, loggedInInfo, REFUSAL);

        verify(billingInrDao).findCurrentByProviderNo("%");
        assertThat(model.getProviderView()).isEqualTo("all");
    }

    @Test
    void shouldKeepTheChosenProvider_whenAssemblingAfterARefusal() {
        request.setParameter("xml_location", "4321");
        request.setParameter("xml_appointment_date", "2026-05-07");
        request.setParameter("provider_no", "999998");

        BillingInrReportViewModel model = assembler.assembleAfterRefusal(request, loggedInInfo, REFUSAL);

        verify(billingInrDao).findCurrentByProviderNo("999998");
        assertThat(model.getProviderView()).isEqualTo("999998");
        assertThat(model.getClinicView()).isEqualTo("4321");
        assertThat(model.getDefaultServiceDate()).isEqualTo("2026-05-07");
        assertThat(model.getRefusalMessage()).isEqualTo(REFUSAL);
    }

    @Test
    void shouldIssueAFreshToken_whenAssemblingAfterARefusal() {
        BillingInrReportViewModel model = assembler.assembleAfterRefusal(request, loggedInInfo, REFUSAL);

        assertThat(FormSubmissionGuard.attempt(request.getSession(), model.getFormSubmissionToken(),
                Scope.INR_BATCH, null, 0).verdict()).isEqualTo(Verdict.PROCEED);
    }

    @Test
    void shouldListNoRows_whenNeitherTheProviderNorTheUserIsKnown() {
        BillingInrReportViewModel model = assembler.assemble(request, null);

        assertThat(model.getProviderView()).isEmpty();
        assertThat(model.getUserNo()).isEmpty();
        assertThat(model.getBillRows()).isEmpty();
        verify(billingInrDao, never()).findCurrentByProviderNo(org.mockito.ArgumentMatchers.anyString());
    }
}
