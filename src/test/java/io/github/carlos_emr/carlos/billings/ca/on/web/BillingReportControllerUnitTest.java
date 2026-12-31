/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportControlViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportFragmentViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnNewReportViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportCenterViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportControlViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportFragmentViewModel;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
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
    private final BillingReportController controller =
            new BillingReportController(security, reportProviders, newReports, choices, reports);
    private final LoggedInInfo user = new LoggedInInfo();
    private final ExtendedModelMap model = new ExtendedModelMap();

    @ParameterizedTest
    @CsvSource({"showCenter,_report", "show,_report", "showNewReport,_billing"})
    void shouldNeedTheRightToRead_forEveryPage(String handler, String right) {
        DeclaredRights.assertNeeds(controller, handler, "r", right);
    }

    @Test
    void shouldOfferTheProvidersOfTheReport_withTheChoicesOfTheLink() {
        when(reportProviders.search_reportprovider("billingreport"))
                .thenReturn(List.of(new ReporterRow("999998", "FAKE-First", "FAKE-Last", "A")));

        assertThat(controller.showCenter("999998", "2026-04-01", "2026-04-30", user, model))
                .isEqualTo("billing/CA/ON/billingReportCenter");

        var center = (BillingReportCenterViewModel) model.getAttribute("reportCenterModel");
        assertThat(center.getProviderRows())
                .containsExactly(new BillingReportCenterViewModel.ProviderRow("999998", "FAKE-First", "FAKE-Last"));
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
}
