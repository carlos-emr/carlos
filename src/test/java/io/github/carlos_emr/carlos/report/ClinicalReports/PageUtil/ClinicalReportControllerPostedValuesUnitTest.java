/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.ClinicalReports.ClinicalReportManager;
import io.github.carlos_emr.carlos.report.ClinicalReports.Denominator;
import io.github.carlos_emr.carlos.report.ClinicalReports.Numerator;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * What the report page gets back for posted values it cannot run as they are: nothing posted yet, a
 * numerator or denominator id that is not in ClinicalReports.xml, and no "Fields to include" box ticked.
 *
 * @since 2026-11-12
 */
@Tag("unit")
@Tag("report")
@DisplayName("Running a clinical report with unusual posted values")
class ClinicalReportControllerPostedValuesUnitTest extends CarlosUnitTestBase {

    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        pages = PageServletFixture.with(security, ClinicalReportController.class,
                () -> new ClinicalReportController(mock(ClinicalReportsViewModelAssembler.class),
                        mock(io.github.carlos_emr.carlos.report.data.DemographicSets.class)));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should show the empty form, with no message, when nothing has been chosen")
    void shouldShowTheEmptyForm_whenNothingIsChosen(boolean sentEmpty) throws Exception {
        var request = pages.signedIn("POST", "/RunClinicalReport");
        if (sentEmpty) {
            for (String field : List.of("numerator", "denominator", "numerator0", "numerator10")) {
                request.setParameter(field, "");
            }
        }
        var reports = mock(ClinicalReportManager.class);

        run(request, reports);

        assertThat(request.getAttribute("clinicalReportUnknown")).isNull();
        assertThat(request.getSession().getAttribute("ClinicalReports")).isNull();
        verifyNoInteractions(reports);
    }

    @Test
    @DisplayName("should say the report is not in the list when the denominator is not listed")
    void shouldShowUnknownReport_whenTheDenominatorIsNotListed() throws Exception {
        var request = runnableRequest();
        var reports = mock(ClinicalReportManager.class);

        run(request, reports);

        assertThat(request.getAttribute("clinicalReportUnknown")).isEqualTo(Boolean.TRUE);
        assertThat(request.getSession().getAttribute("ClinicalReports")).isNull();
    }

    @Test
    @DisplayName("should say the report is not in the list when the numerator is not listed")
    void shouldShowUnknownReport_whenTheNumeratorIsNotListed() throws Exception {
        var request = runnableRequest();
        var reports = mock(ClinicalReportManager.class);
        when(reports.getDenominatorById("d")).thenReturn(mock(Denominator.class));

        run(request, reports);

        assertThat(request.getAttribute("clinicalReportUnknown")).isEqualTo(Boolean.TRUE);
        assertThat(request.getSession().getAttribute("ClinicalReports")).isNull();
    }

    @Test
    @DisplayName("should say the report is not in the list when only a denominator is chosen")
    void shouldShowUnknownReport_whenOnlyTheDenominatorIsChosen() throws Exception {
        var request = runnableRequest();
        request.setParameter("numerator", "");
        var reports = mock(ClinicalReportManager.class);
        when(reports.getDenominatorById("d")).thenReturn(mock(Denominator.class));

        run(request, reports);

        assertThat(request.getAttribute("clinicalReportUnknown")).isEqualTo(Boolean.TRUE);
    }

    @Test
    @DisplayName("should say the report is not in the list, and run nothing, when an extra numerator is not listed")
    void shouldShowUnknownReport_whenAnExtraNumeratorIsNotListed() throws Exception {
        var request = runnableRequest();
        request.setParameter("numerator3", "FAKE-gone");
        var reports = mock(ClinicalReportManager.class);
        var denominator = mock(Denominator.class);
        when(reports.getDenominatorById("d")).thenReturn(denominator);
        when(reports.getNumeratorById("n")).thenReturn(mock(Numerator.class));

        run(request, reports);

        assertThat(request.getAttribute("clinicalReportUnknown")).isEqualTo(Boolean.TRUE);
        verify(denominator, never()).getDenominatorList();
    }

    @Test
    @DisplayName("should give the page an empty field list when no field is ticked, skipping an unchosen extra numerator")
    void shouldGiveAnEmptyFieldList_whenNoFieldIsTicked() throws Exception {
        var request = runnableRequest();
        request.setParameter("numerator1", ""); // an extra numerator left at "Select Below"

        run(request, listedReports());

        assertThat((String[]) request.getAttribute("showfields")).isEmpty();
        assertThat(request.getAttribute("clinicalReportUnknown")).isNull();
    }

    @Test
    @DisplayName("should run a listed extra numerator beside the main one")
    void shouldRunTheReport_whenAnExtraNumeratorIsListed() throws Exception {
        var request = runnableRequest();
        request.setParameter("numerator2", "n");

        run(request, listedReports());

        assertThat(request.getAttribute("clinicalReportUnknown")).isNull();
        assertThat(request.getAttribute("max_numerator")).isEqualTo(2);
    }

    @Test
    @DisplayName("should bind the posted report criteria and preserve selected measurement fields")
    void shouldBindThePostedReportCriteria_andPreserveSelectedMeasurements() throws Exception {
        var request = runnableRequest();
        request.setParameter("denominator_provider_no", "FAKE-provider");
        request.setParameter("denominator_patientSet", "FAKE-set-a", "FAKE-set-b");
        request.setParameter("report_measurement0", "BP");
        request.setParameter("report_measurement1", "-1");
        var reports = listedReports();
        var denominator = reports.getDenominatorById("d");
        var criteria = new Hashtable<>(Map.of(
                "provider_no", "FAKE-provider",
                "patientSet0", "FAKE-set-a",
                "patientSet1", "FAKE-set-b"));
        when(denominator.hasReplaceableValues()).thenReturn(true);
        when(denominator.getReplaceableKeys()).thenReturn(new String[]{"provider_no", "patientSet", "optional"});
        when(denominator.getReplaceableValues()).thenReturn(criteria);
        when(denominator.getDenominatorList()).thenReturn(List.of());
        createAndRegisterMock(ProviderDao.class);

        run(request, reports);

        verify(denominator).setReplaceableValues(criteria);
        assertThat(request.getAttribute("denominator_provider_no")).isEqualTo("FAKE-provider");
        assertThat(request.getAttribute("denominator_optional")).isNull();
        assertThat(request.getAttribute("extraValues")).isEqualTo(List.of(Map.entry("report_measurement0", "BP")));
        assertThat(request.getAttribute("report_measurement0")).isEqualTo("BP");
        assertThat(request.getAttribute("report_measurement1")).isNull();
    }

    @Test
    @DisplayName("should pass empty criteria when a numerator supplies no replaceable keys")
    void shouldPassEmptyCriteria_whenTheNumeratorSuppliesNoKeys() throws Exception {
        var request = runnableRequest();
        var reports = listedReports();
        var numerator = reports.getNumeratorById("n");
        when(numerator.hasReplaceableValues()).thenReturn(true);
        when(numerator.getReplaceableKeys()).thenReturn(null);

        run(request, reports);

        verify(numerator).setReplaceableValues(new Hashtable<>());
    }

    @Test
    @DisplayName("should keep the ticked fields as they were posted")
    void shouldKeepTheTickedFields_whenSomeAreTicked() throws Exception {
        var request = runnableRequest();
        request.setParameter("showfields", "lastName", "sex");

        run(request, listedReports());

        assertThat((String[]) request.getAttribute("showfields")).containsExactly("lastName", "sex");
    }

    private MockHttpServletRequest runnableRequest() {
        var request = pages.signedIn("POST", "/RunClinicalReport");
        request.setParameter("numerator", "n");
        request.setParameter("denominator", "d");
        return request;
    }

    /** A report manager that lists denominator "d" (one FAKE patient) and numerator "n". */
    private static ClinicalReportManager listedReports() {
        var reports = mock(ClinicalReportManager.class);
        var denominator = mock(Denominator.class);
        when(denominator.getDenominatorList()).thenReturn(List.of("101"));
        when(denominator.getDenominatorName()).thenReturn("FAKE-denominator");
        var numerator = mock(Numerator.class);
        when(numerator.getOutputFields()).thenReturn(new String[0]);
        when(numerator.getNumeratorName()).thenReturn("FAKE-numerator");
        when(reports.getDenominatorById("d")).thenReturn(denominator);
        when(reports.getNumeratorById("n")).thenReturn(numerator);
        return reports;
    }

    private void run(MockHttpServletRequest request, ClinicalReportManager reports) throws Exception {
        MockHttpServletResponse response;
        try (var manager = mockStatic(ClinicalReportManager.class)) {
            manager.when(ClinicalReportManager::getInstance).thenReturn(reports);
            response = pages.send(request);
        }
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/report/ClinicalReports.jsp");
    }
}
