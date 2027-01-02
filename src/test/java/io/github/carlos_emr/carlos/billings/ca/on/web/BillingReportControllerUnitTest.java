/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnNewReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnPaymentViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportControlViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportFragmentViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnNewReportViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnPaymentViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportCenterViewModel.ProviderRow;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportCenterViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportControlViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportFragmentViewModel;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The pages with the billing reports. Who gets which report centre is the subject of RoleAuthorizationHardeningUnitTest. */
@Tag("unit")
@Tag("billing")
class BillingReportControllerUnitTest {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final ReportProviderDao reportProviders = mock(ReportProviderDao.class);
    private final BillingOnNewReportViewModelAssembler newReports = mock(BillingOnNewReportViewModelAssembler.class);
    private final BillingReportControlViewModelAssembler choices = mock(BillingReportControlViewModelAssembler.class);
    private final BillingReportFragmentViewModelAssembler reports = mock(BillingReportFragmentViewModelAssembler.class);
    private final BillingOnPaymentViewModelAssembler payments = mock(BillingOnPaymentViewModelAssembler.class);
    private final BillingReportController controller =
            new BillingReportController(security, reportProviders, newReports, choices, reports, payments);
    private final LoggedInInfo user = new LoggedInInfo();
    private final ExtendedModelMap model = new ExtendedModelMap();

    @ParameterizedTest
    @CsvSource({"showCenter,_report", "show,_report", "showNewReport,_billing"})
    void shouldNeedTheRightToRead_forEveryPage(String handler, String right) {
        DeclaredRights.assertNeeds(controller, handler, "r", right);
    }

    @Test
    void shouldNeedARightToTheInvoices_forThePayments() {
        DeclaredRights.assertNeeds(controller, "showPayments", "r", "_admin", "_admin.billing", "_admin.invoices");
    }

    @Test
    void shouldOfferTheProvidersOfTheReport_withTheChoicesOfTheLink() {
        when(reportProviders.search_reportprovider("billingreport"))
                .thenReturn(List.of(new ReporterRow("999998", "FAKE-First", "FAKE-Last", "A")));

        assertThat(controller.showCenter("999998", "2026-04-01", "2026-04-30", user, model))
                .isEqualTo("billing/CA/ON/billingReportCenter");

        var center = (BillingReportCenterViewModel) model.getAttribute("reportCenterModel");
        assertThat(center.getProviderRows()).extracting(ProviderRow::getOhip, ProviderRow::getDisplayName)
                .containsExactly(tuple("999998", "FAKE-Last, FAKE-First"));
        assertThat(center.getSelectedProviderView()).isEqualTo("999998");
        assertThat(center.getXmlVdate()).isEqualTo("2026-04-01");
        assertThat(center.getXmlAppointmentDate()).isEqualTo("2026-04-30");
    }

    @Test
    void shouldShowTheChosenReport_withTheChoices() {
        var request = new MockHttpServletRequest();
        var chosen = BillingReportControlViewModel.builder().reportAction("billed").build();
        var report = BillingReportFragmentViewModel.builder().build();
        when(choices.assemble(request, user)).thenReturn(chosen);
        when(reports.assemble(request, user, "billed")).thenReturn(report);

        assertThat(controller.show(request, user, model)).isEqualTo("billing/CA/ON/billingReportControl");

        assertThat(model).containsEntry("billingReportControlModel", chosen)
                .containsEntry("billingReportFragmentModel", report);
    }

    @Test
    void shouldShowTheNewReport_withItsRows() {
        var request = new MockHttpServletRequest();
        var report = BillingOnNewReportViewModel.builder().build();
        when(newReports.assemble(request, user)).thenReturn(report);

        assertThat(controller.showNewReport(request, user, model)).isEqualTo("billing/CA/ON/billingONNewReport");

        assertThat(model).containsEntry("model", report);
    }

    @ParameterizedTest
    @CsvSource({"_admin.invoices,true,false", "_admin,false,false", "_admin.billing,false,false",
            "_admin.invoices _admin,false,false", "_admin.invoices _admin.billing,false,false",
            "_admin.billing _team_billing_only,false,true", "_admin.invoices _team_billing_only,true,true"})
    void shouldLimitThePayments_forThoseWhoMaySeeOnlyTheirOwnOrTheirTeams(String rights, boolean own, boolean team) {
        for (String right : rights.split(" ")) {
            when(security.hasPrivilege(user, right, "r", null)).thenReturn(true);
        }
        MockHttpServletRequest request = new MockHttpServletRequest();
        BillingOnPaymentViewModel shown = BillingOnPaymentViewModel.builder().build();
        when(payments.assemble(request, user, own, team)).thenReturn(shown);

        assertThat(controller.showPayments(request, user, model)).isEqualTo("billing/CA/ON/billingONPayment");

        assertThat(model.getAttribute("paymentModel")).isSameAs(shown);
    }

    @Test
    void shouldShowThePageOfAMissingRight_whenTheProviderHasNoInvoices() {
        when(payments.assemble(any(), any(), anyBoolean(), anyBoolean())).thenThrow(new SecurityException("FAKE"));

        assertThat(controller.showPayments(new MockHttpServletRequest(), user, model)).isEqualTo("redirect:/noRights.html");

        assertThat(model.getAttribute("paymentModel")).isNull();
    }
}
