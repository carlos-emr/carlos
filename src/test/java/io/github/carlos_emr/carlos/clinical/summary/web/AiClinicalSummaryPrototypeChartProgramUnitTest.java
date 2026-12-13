/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryArtifactProvider;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryRequest;
import io.github.carlos_emr.carlos.clinical.summary.SyntheticClinicalSummaryProvider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The overview takes its CAISI program from the chart window the way the other eChart modules do (#3630 reviewer 2):
 * after the eChart opens, the session holds the window's signed context and the program captured for that patient, and
 * no session-wide {@code case_program_id}. The requests here are built that way, with the real
 * {@link ChartProgramContext}.
 */
@Tag("unit")
class AiClinicalSummaryPrototypeChartProgramUnitTest {
    private final HttpServletResponse response = mock(HttpServletResponse.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final CarlosProperties properties = mock(CarlosProperties.class);
    private final ClinicalSummaryArtifactProvider chart = mock(ClinicalSummaryArtifactProvider.class);
    private final MockHttpSession session = new MockHttpSession();
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> sessions;
    private MockedStatic<CarlosProperties> settings;

    @BeforeEach
    void setUp() {
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(user);
        settings = mockStatic(CarlosProperties.class);
        settings.when(CarlosProperties::getInstance).thenReturn(properties);
        when(properties.getProperty(AiClinicalSummaryPrototype2Action.ENABLED_PROPERTY, "false")).thenReturn("true");
        when(security.hasPrivilege(user, "_eChart", "r", null)).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        settings.close();
        sessions.close();
        servlet.close();
    }

    /** What opening the eChart of this patient leaves in the session: the window's context and the patient's program. */
    private MockHttpServletRequest openEChart(String patient, String program) {
        MockHttpServletRequest eChart = new MockHttpServletRequest();
        eChart.setSession(session);
        eChart.setParameter("demographicNo", patient);
        ChartProgramContext.remember(eChart, program);
        return eChart;
    }

    private MockHttpServletRequest overview(String patient) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/clinical/AiSummaryPrototype");
        request.setSession(session);
        request.setParameter("demographicNo", patient);
        return request;
    }

    private String execute(MockHttpServletRequest request) throws Exception {
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        when(chart.load(any(), any())).thenReturn(new SyntheticClinicalSummaryProvider().load(user, ClinicalSummaryRequest.synthetic()));
        return new AiClinicalSummaryPrototype2Action(security, chart, null).execute();
    }

    @Test
    void shouldPassTheProgramCapturedForThePatient_whenTheEChartWasOpenedAndNoLegacyAttributeIsSet() throws Exception {
        openEChart("42", "12");
        assertThat(session.getAttribute("case_program_id")).isNull();
        assertThat(execute(overview("42"))).isEqualTo(ActionSupport.SUCCESS);
        verify(chart).load(user, ClinicalSummaryRequest.chart(42, "12"));
    }

    @Test
    void shouldPassTheProgramOfTheWindow_whenTheLinkCarriesItsSignedContext() throws Exception {
        MockHttpServletRequest eChart = openEChart("42", "12");
        MockHttpServletRequest request = overview("42");
        request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(eChart));
        assertThat(execute(request)).isEqualTo(ActionSupport.SUCCESS);
        verify(chart).load(user, ClinicalSummaryRequest.chart(42, "12"));
    }

    @Test
    void shouldNotUseAnotherPatientsProgram_orTheSessionWideAttribute() throws Exception {
        openEChart("42", "12");
        session.setAttribute("case_program_id", "99");
        assertThat(execute(overview("43"))).isEqualTo(ActionSupport.SUCCESS);
        verify(chart).load(user, ClinicalSummaryRequest.chart(43, null));
    }
}
