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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletResponse;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnStatusViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnErrorReportService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnStatusViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The invoices by status")
class InvoiceStatusControllerUnitTest {

    private final BillingOnStatusViewModelAssembler invoices = mock(BillingOnStatusViewModelAssembler.class);
    private final BillingOnErrorReportService rejectedClaims = mock(BillingOnErrorReportService.class);
    private final InvoiceStatusController controller = new InvoiceStatusController(invoices, rejectedClaims);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @ParameterizedTest
    @CsvSource({"show,r", "updateRejectedClaim,w"})
    void shouldNeedTheRightForBills_forEveryPage(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_billing");
    }

    @Test
    void shouldShowTheList_withItsModel() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo user = new LoggedInInfo();
        BillingOnStatusViewModel shown = mock(BillingOnStatusViewModel.class);
        when(invoices.assemble(request, user)).thenReturn(shown);
        Model model = new ExtendedModelMap();

        assertThat(controller.show(request, user, model)).isEqualTo("billing/CA/ON/billingONStatus");

        assertThat(model.getAttribute("statusModel")).isSameAs(shown);
    }

    @Test
    void shouldKeepTheCacheHeaders_thatEveryPageGets() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, InvoiceStatusController.class, () -> controller)) {
            MockHttpServletResponse list = pages.send(pages.signedIn("GET", "/billing/CA/ON/ViewBillingONStatus"));

            assertThat(list.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/billingONStatus.jsp");
            assertThat(list.getHeaderNames()).doesNotContain("Cache-Control", "Pragma", "Expires");
        }
    }

    @ParameterizedTest
    @CsvSource({"Y,checked", "N,uncheck"})
    void shouldAnswerWhichTheClaimIsNow_afterTheChange(String val, String answer) throws Exception {
        when(rejectedClaims.updateErrorReportStatus(42, val)).thenReturn(true);

        controller.updateRejectedClaim(new RejectedClaimForm(42, val), response);

        assertThat(response.getContentAsString()).isEqualTo(answer);
        assertThat(response.getContentType()).startsWith("text/plain");
    }

    @Test
    void shouldAnswerNotFound_whenThereIsNoSuchClaim() throws Exception {
        controller.updateRejectedClaim(new RejectedClaimForm(42, "Y"), response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @ParameterizedTest
    @CsvSource({",Y", "'',Y", "abc,Y", "99999999999,Y", "42,", "42,''"})
    void shouldAnswerBadRequest_whenTheNumberOrTheValueIsMissing(String id, String val) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, InvoiceStatusController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("POST", "/billing/CA/ON/BillingONStatusERUpdateStatus");
            Optional.ofNullable(id).ifPresent(sent -> request.setParameter("id", sent));
            Optional.ofNullable(val).ifPresent(sent -> request.setParameter("val", sent));

            assertThat(pages.send(request).getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
        verifyNoInteractions(rejectedClaims);
    }
}
