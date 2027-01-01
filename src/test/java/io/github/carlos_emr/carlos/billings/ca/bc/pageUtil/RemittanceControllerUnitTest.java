/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.ClaimHistoryView;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.ClaimListView;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.ReconcileReportListView;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.SummaryView;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

@DisplayName("RemittanceController")
@Tag("unit")
@Tag("billing")
class RemittanceControllerUnitTest {

    private static final String BC = "/billing/CA/BC/";

    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    /** The rights of the user, each as object and level. */
    private final Set<String> held = new HashSet<>();
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RemittanceViewModelAssembler views = mock(RemittanceViewModelAssembler.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, RemittanceController.class,
            () -> new RemittanceController(rights, views));

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), isNull())).thenAnswer(
                asked -> held.contains(asked.getArgument(1) + ":" + asked.getArgument(2)));
        when(views.reconcileReports()).thenReturn(new ReconcileReportListView(List.of()));
        when(views.explainedClaims(9, "")).thenReturn(new ClaimListView("9", "", false, List.of(), List.of()));
        when(views.explainedClaims(9, "FAKE1")).thenReturn(new ClaimListView("9", "FAKE1", false, List.of(), List.of()));
        when(views.paidAsBilledClaims(9, "")).thenReturn(new ClaimListView("9", "", false, List.of(), List.of()));
        when(views.paidAsBilledClaims(9, "FAKE1")).thenReturn(new ClaimListView("9", "FAKE1", false, List.of(), List.of()));
        when(views.summary(9, "")).thenReturn(new SummaryView("9", "", false, List.of(), List.of(), List.of(), List.of()));
        when(views.summary(9, "FAKE1")).thenReturn(new SummaryView("9", "FAKE1", false, List.of(), List.of(), List.of(), List.of()));
        when(views.claimHistory("0000041")).thenReturn(new ClaimHistoryView("0000041", List.of(), 0));
    }

    @AfterEach
    void tearDown() {
        pages.close();
        settings.close();
    }

    @ParameterizedTest
    @CsvSource({"S00, _admin.billing:w", "S00, _admin:w", "S01, _admin.billing:w", "S01, _admin:w", "S22, _admin.billing:w", "S22, _admin:w"})
    void shouldHandTheRemittanceToThePage_forOneOrEveryPractitioner(String records, String right) throws Exception {
        held.add(right);
        MockHttpServletRequest every = pages.signedIn("GET", BC + "ViewGenTA" + records);
        every.addParameter("rano", "9");
        MockHttpServletRequest one = pages.signedIn("GET", BC + "ViewGenTA" + records);
        one.addParameter("rano", "9");
        one.addParameter("proNo", "FAKE1");

        assertThat(pages.send(every).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/genTA" + records + ".jsp");
        assertThat(pages.send(one).getStatus()).isEqualTo(200);

        assertThat(List.of(every.getAttribute("rano"), every.getAttribute("proNo"))).isEqualTo(List.of(9, ""));
        assertThat(List.of(one.getAttribute("rano"), one.getAttribute("proNo"))).isEqualTo(List.of(9, "FAKE1"));

        held.clear();
        held.addAll(Set.of("_admin.billing:r", "_admin:r", "_billing:w", "_report:w"));
        assertThat(pages.send(every).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @CsvSource({"ViewGenTAS00, ''", "ViewGenTAS01, ''", "ViewGenTAS22, ''", "ViewGenTAS00, FAKE", "ViewGenTAS00ByOfficeNo, 9"})
    void shouldRefuse_withoutARemittanceOrClaim(String address, String rano) throws Exception {
        held.add("_admin.billing:w");
        MockHttpServletRequest request = pages.signedIn("GET", BC + address);
        request.addParameter("rano", rano);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
    }

    @Test
    void shouldHandTheClaimToThePage_ofItsRemittanceLines() throws Exception {
        held.add("_admin.billing:w");
        MockHttpServletRequest request = pages.signedIn("GET", BC + "ViewGenTAS00ByOfficeNo");
        request.addParameter("officeNo", "0000041");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/genTAS00ByOfficeNo.jsp");
        assertThat(request.getAttribute("officeNo")).isEqualTo("0000041");
    }

    /** The list needs both a right to billing administration and one to reports. */
    @ParameterizedTest
    @CsvSource({"_admin.billing:r _report:r, 200", "_admin.billing:r _admin.reporting:r, 200", "_admin.billing:r _admin:r, 200",
        "_admin.billing:r, 403", "_report:r _admin.reporting:r _admin:r, 403"})
    void shouldShowTheList_withBothRights(String given, int status) throws Exception {
        held.addAll(Set.of(given.split(" ")));

        assertThat(pages.send(pages.signedIn("GET", BC + "ViewReconcileReports")).getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource({"_report:r, 200", "_admin.reporting:r, 200", "_admin:r, 200", "_admin.billing:w, 403"})
    void shouldShowTheUploadForm_withARightToReports(String given, int status) throws Exception {
        held.add(given);

        assertThat(pages.send(pages.signedIn("GET", BC + "ViewBillingTA")).getStatus()).isEqualTo(status);
    }

    @Test
    void shouldAnswerNothing_inAnotherProvince() throws Exception {
        settings.set("billregion", "ON");
        held.addAll(Set.of("_admin.billing:r", "_report:r"));

        assertThat(pages.send(pages.signedIn("GET", BC + "ViewReconcileReports")).getStatus()).isEqualTo(404);
    }
}
