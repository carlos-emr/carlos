/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.prescript.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.LabPatientPhysicianInfo;
import io.github.carlos_emr.carlos.commn.model.LabTestResults;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.support.MeasurementReadHistory;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Legacy panel behaviour when an undated measurement actually reaches the one-row lookup. */
@Tag("integration")
@Tag("prescription")
class RenalDosingObservationJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/rx/RenalDosing.jsp";

    @Test
    void shouldWithholdAutomaticDosing_whenTheSelectedWeightOrCreatinineIsUndated(@TempDir Path directory)
            throws Exception {
        var history = new MeasurementReadHistory();
        var patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setYearOfBirth("1970");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        patient.setSex("F");
        var demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(LoggedInInfo.class), eq("42"))).thenReturn(patient);

        var labs = mock(PatientLabRoutingDao.class);
        var route = new PatientLabRouting();
        route.setLabNo(210);
        var result = new LabTestResults();
        result.setTestName("CREATININE");
        result.setResult("260");
        result.setUnits("umol/L");
        var report = new LabPatientPhysicianInfo();
        report.setAccessionNum("SYNTHETIC-CML");
        report.setCollectionDate(new SimpleDateFormat("dd-MMM-yy").format(history.first.getDateObserved()));
        when(labs.findRoutingsAndTests(42, "CML", "CREATININE"))
                .thenReturn(List.<Object[]>of(new Object[]{route, result, report}));

        var measurements = mock(MeasurementDao.class);
        when(measurements.findMeasurementsAndProvidersByDemoAndType(42, "WT")).thenReturn(reading(history.second));
        try (var server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x")
                .bean(DemographicManager.class, demographics)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(PatientLabRoutingDao.class, labs)
                .bean(MeasurementDao.class, measurements).start()) {
            // A usable CML result on its own qualifies for one highlight.
            var baseline = panel(server);
            assertThat(baseline.header("X-Carlos-Renal-State")).isEmpty();
            assertThat(baseline.document().select("tr.selected")).hasSize(1);
            assertThat(baseline.document().select("table.equation").text()).contains("260 sCr");

            // A fresh entry time cannot make either observation usable.
            var creatinine = new Measurement(810);
            creatinine.setDemographicId(42);
            creatinine.setType("sCr");
            creatinine.setDataField("200");
            creatinine.setMeasuringInstruction("in umol/L");
            creatinine.setDateObserved(null);
            creatinine.setCreateDate(history.undated.getCreateDate());
            when(measurements.findMeasurementsAndProvidersByDemoAndType(42, "sCr")).thenReturn(reading(creatinine));
            assertRefusal(panel(server));

            when(measurements.findMeasurementsAndProvidersByDemoAndType(42, "sCr")).thenReturn(null);
            when(measurements.findMeasurementsAndProvidersByDemoAndType(42, "WT")).thenReturn(reading(history.undated));
            assertRefusal(panel(server));
        }
    }

    private static Object[] reading(Measurement measurement) {
        return new Object[]{measurement, new Provider("999998"), new MeasurementType()};
    }

    private static JspRenderServer.RenderedPage panel(JspRenderServer server) throws Exception {
        return server.request(PAGE).parameter("atcCode", "A10BA02").parameter("demographicNo", "42")
                .render(request -> {
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", "999998");
                    var login = new LoggedInInfo();
                    login.setLoggedInProvider(new Provider("999998"));
                    login.setLocale(Locale.ENGLISH);
                    LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
                }).assertOk();
    }

    private static void assertRefusal(JspRenderServer.RenderedPage page) {
        assertThat(page.header("X-Carlos-Renal-State")).contains("unusable-observations");
        var panel = page.document().select("[data-renal-dosing-panel]");
        assertThat(panel.select("button").text()).isEqualTo("Refresh");
        assertThat(panel.select("table.equation").text()).contains("Clcr N/A");
        assertThat(panel.select("tr.selected")).isEmpty();
    }
}
