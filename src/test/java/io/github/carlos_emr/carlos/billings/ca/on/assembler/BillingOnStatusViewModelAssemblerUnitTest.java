/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnErrorReportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnLookupService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingRaLookupService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingStatusLoader;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnStatusViewModel;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@Tag("unit")
@Tag("billing")
@DisplayName("The choice of invoices by status")
class BillingOnStatusViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final BillingOnStatusViewModelAssembler assembler = new BillingOnStatusViewModelAssembler(
            mock(SecurityInfoManager.class), mock(BillingOnLookupService.class), mock(BillingStatusLoader.class),
            mock(BillingOnErrorReportService.class), mock(SiteDao.class), mock(BillingRaLookupService.class));

    private BillingOnStatusViewModel assemble() {
        return assembler.assemble(request, mock(LoggedInInfo.class));
    }

    @Test
    void shouldOfferTheOpenBillsOfHalfAYear_whenNothingIsChosen() {
        BillingOnStatusViewModel choice = assemble();

        assertThat(choice.getStatusType()).isEqualTo("O");
        assertThat(LocalDate.parse(choice.getStartDate()).plusDays(180)).isEqualTo(LocalDate.parse(choice.getEndDate()));
        assertThat(choice.getBillTypes()).isEqualTo(BillingOnStatusViewModel.DEFAULT_BILL_TYPES);
        assertThat(choice.isSearch()).as("only a request with bill types is a search").isFalse();
    }

    @Test
    void shouldSearch_whenBillTypesAreChosen() {
        request.setParameter("billType", "HCP", "PAT");

        BillingOnStatusViewModel choice = assemble();

        assertThat(choice.getBillTypes()).containsExactly("HCP", "PAT");
        assertThat(choice.isSearch()).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldTakeEveryServiceCode_whenNoneIsChosen(String serviceCode) {
        request.setParameter("serviceCode", serviceCode);

        assertThat(assemble().getServiceCode()).isEqualTo("%");
    }

    @Test
    void shouldForgetThePatient_whenRejectedClaimsAreChosen() {
        request.setParameter("statusType", "_");
        request.setParameter("demographicNo", "23");

        assertThat(assemble().getDemoNo()).isEmpty();
    }

    @Test
    void shouldKeepWhatWasTyped_forTheNextSearch() {
        request.setParameter("providerview", "999998");
        request.setParameter("provider_ohipNo", "OHIP1");
        request.setParameter("demographicNo", "23");
        request.setParameter("dx", "401");
        request.setParameter("billing_form", "GP");
        request.setParameter("xml_location", "1234");

        assertThat(assemble()).extracting(BillingOnStatusViewModel::getProviderNo,
                BillingOnStatusViewModel::getProviderOhipNo, BillingOnStatusViewModel::getDemoNo,
                BillingOnStatusViewModel::getDx, BillingOnStatusViewModel::getBillingForm,
                BillingOnStatusViewModel::getVisitLocation)
                .containsExactly("999998", "OHIP1", "23", "401", "GP", "1234");
    }
}
