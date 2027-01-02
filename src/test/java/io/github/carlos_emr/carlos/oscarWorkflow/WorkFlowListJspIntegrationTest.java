/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.oscarWorkflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the RH workflow list for a user who may not open one of the listed patients. Patient 990901
 * is that patient: every lookup of it is refused, as {@code DemographicManagerImpl} refuses it.
 */
@Tag("integration")
@Tag("report")
class WorkFlowListJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/oscarWorkflow/WorkFlowList.jsp";
    private static final int LOCKED = 990901;

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final WorkFlowDao workflows = mock(WorkFlowDao.class);

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.READ), isNull())).thenReturn(true);
        when(security.getReadableDemographicIds(any(), any())).thenAnswer(call -> {
            Collection<Integer> readable = new LinkedHashSet<>(call.<Collection<Integer>>getArgument(1));
            readable.remove(LOCKED);
            return readable;
        });
        DemographicManager patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(), anyInt())).thenAnswer(call -> patient(call.getArgument(1)));
        when(patients.getDemographic(any(), eq(LOCKED)))
                .thenThrow(new SecurityException("missing required sec object (_demographic)"));
        AppointmentManager appointments = mock(AppointmentManager.class);
        when(appointments.getNextAppointmentDate(anyInt())).thenReturn("");
        when(appointments.getNextAppointmentDate(11)).thenReturn("2026-03-01");
        WorkFlowListViewModelAssembler assembler =
                new WorkFlowListViewModelAssembler(workflows, security, patients, appointments);
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .controller(WorkFlowListController.class, () -> new WorkFlowListController(assembler))
                .grantRole("doctor", "r", security)
                .bean(DemographicManager.class, patients)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(AppointmentManager.class, appointments)
                .bean(WorkFlowDao.class, workflows)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    @DisplayName("should leave out the patient the user may not open and say so")
    void shouldLeaveOutThePatient_whenUserMayNotOpenTheRecord() throws Exception {
        Document html = render(11, LOCKED, 12);

        assertThat(names(html)).containsExactly("FAKE-11, Test", "FAKE-12, Test");
        assertThat(html.text()).contains("FAKE-12, Test").doesNotContain("" + LOCKED);
        assertThat(html.html()).doesNotContain("" + LOCKED);
        assertThat(html.select("#restrictedPatientsOmitted[role=status]").text()).isEqualTo(notice());
    }

    @Test
    @DisplayName("should say that patients are left out when the user may open none of them")
    void shouldShowTheNotice_whenUserMayOpenNoPatient() throws Exception {
        Document html = render(LOCKED);

        assertThat(names(html)).isEmpty();
        assertThat(html.select("#restrictedPatientsOmitted").text()).isEqualTo(notice());
        assertThat(html.text()).doesNotContain("None in List");
    }

    @Test
    @DisplayName("should list every patient without a notice when the user may open all of them")
    void shouldShowNoNotice_whenUserMayOpenEveryPatient() throws Exception {
        Document html = render(11, 12);

        assertThat(names(html)).containsExactly("FAKE-11, Test", "FAKE-12, Test");
        assertThat(html.select("#restrictedPatientsOmitted")).isEmpty();
    }

    @Test
    void shouldExposeDateAndWeekKeys_withoutChangingAppointmentsOrEmptyLists() throws Exception {
        Document html = render(11, 12);
        var table = html.selectFirst("#results_table[data-carlos-table]");
        assertThat(table.select("thead th[scope=col] span[data-table-sort]")).hasSize(7);
        assertThat(table.select("tbody td[data-sort-type=date]")).hasSize(6);
        assertThat(table.select("tbody td[data-sort-type=number]")).hasSize(2);
        assertThat(table.select("tbody td:last-child").eachAttr("data-sort-value")).containsExactly("1772323200000", "");
        assertThat(table.select("tbody td:last-child")).extracting(Element::text).containsExactly("2026-03-01", "");
        assertThat(render().text()).contains("None in List");
    }

    private static Document render(int... patients) throws Exception {
        List<WorkFlow> active = new ArrayList<>();
        for (int patient : patients) {
            WorkFlow workflow = mock(WorkFlow.class);
            when(workflow.getId()).thenReturn(patient);
            when(workflow.getWorkflowType()).thenReturn("RH");
            when(workflow.getCreateDateTime()).thenReturn(new Date());
            when(workflow.getDemographicNo()).thenReturn("" + patient);
            when(workflow.getCompletionDate()).thenReturn(new Date());
            when(workflow.getCurrentState()).thenReturn("1");
            active.add(workflow);
        }
        when(workflows.findActiveByWorkflowType("RH")).thenReturn(active);
        return server.open("/oscarWorkflow/WorkFlowList").render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    private static List<String> names(Document html) {
        return html.select("#results_table a[title=Master File]").eachText();
    }

    private static Demographic patient(int number) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(number);
        patient.setLastName("FAKE-" + number);
        patient.setFirstName("Test");
        patient.setSex("F");
        return patient;
    }

    private static String notice() {
        return ResourceBundle.getBundle("oscarResources", Locale.ENGLISH).getString("report.msgRestrictedPatientsOmitted");
    }
}
