/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.oscarWorkflow;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link WorkFlowListViewModelAssembler} and static hygiene of {@code WorkFlowList.jsp}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("security")
@DisplayName("WorkFlow list view model assembler")
class WorkFlowListViewModelAssemblerUnitTest {

    private static final Path WORKFLOW_JSP = Path.of("src/main/webapp/WEB-INF/jsp/oscarWorkflow/WorkFlowList.jsp");
    private static final int LOCKED_PATIENT = 990901;

    private WorkFlowDao workFlowDao;
    private SecurityInfoManager securityInfoManager;
    private DemographicManager demographicManager;
    private AppointmentManager appointmentManager;
    private LoggedInInfo user;
    private WorkFlowListViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        workFlowDao = mock(WorkFlowDao.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        demographicManager = mock(DemographicManager.class);
        appointmentManager = mock(AppointmentManager.class);
        user = mock(LoggedInInfo.class);
        assembler = new WorkFlowListViewModelAssembler(
                workFlowDao, securityInfoManager, demographicManager, appointmentManager);
    }

    @Test
    void shouldReturnEmptyModel_whenNoActiveWorkflowsExist() {
        when(workFlowDao.findActiveByWorkflowType("RH")).thenReturn(List.of());

        WorkFlowListViewModel model = assembler.assemble(user, "/carlos", "Queue");

        assertThat(model.headerName()).isEqualTo("Queue");
        assertThat(model.hasActiveRows()).isFalse();
        assertThat(model.restrictedPatientsOmitted()).isFalse();
        assertThat(model.rows()).isEmpty();
        verify(securityInfoManager, never()).getReadableDemographicIds(any(), any());
    }

    @Test
    void shouldOmitRestrictedPatientAndPopulateUrlsAndSortKeys_forReadablePatients() {
        WorkFlow first = workflow(5, "11", "1", new Date(1700000000000L), new Date(1705000000000L));
        WorkFlow locked = workflow(6, String.valueOf(LOCKED_PATIENT), "1", new Date(), new Date());
        when(workFlowDao.findActiveByWorkflowType("RH")).thenReturn(List.of(first, locked));
        when(securityInfoManager.getReadableDemographicIds(eq(user), any())).thenAnswer(call -> {
            Set<Integer> readable = new LinkedHashSet<>(call.<Collection<Integer>>getArgument(1));
            readable.remove(LOCKED_PATIENT);
            return readable;
        });
        when(demographicManager.getDemographic(user, 11)).thenReturn(patient(11));
        when(workFlowDao.findLatestRhFormId(11, 5)).thenReturn(55);
        when(appointmentManager.getNextAppointmentDate(11)).thenReturn("2026-03-01");

        WorkFlowListViewModel model = assembler.assemble(user, "/carlos", "");

        assertThat(model.hasActiveRows()).isTrue();
        assertThat(model.restrictedPatientsOmitted()).isTrue();
        assertThat(model.rows()).singleElement().satisfies(row -> {
            assertThat(row.workflowType()).isEqualTo("RH");
            assertThat(row.workflowUrl()).isEqualTo("/carlos/form/formRhImmuneGlobulin?demographic_no=11&formId=55&workflowId=5");
            assertThat(row.masterFileUrl()).isEqualTo("/carlos/demographic/DemographicEdit?demographic_no=11");
            assertThat(row.lastName()).isEqualTo("FAKE-11");
            assertThat(row.firstName()).isEqualTo("Test");
            assertThat(row.stateName()).isEqualTo("No Appt made");
            assertThat(row.createDateSortValue()).isEqualTo("1700000000000");
            assertThat(row.completionDateSortValue()).isEqualTo("1705000000000");
            assertThat(row.nextAppointment()).isEqualTo("2026-03-01");
            assertThat(row.nextAppointmentSortValue()).isEqualTo("1772323200000");
            assertThat(row.gestationAge()).matches("-?\\d+");
        });
        verify(demographicManager, never()).getDemographic(user, LOCKED_PATIENT);
    }

    @Test
    void shouldOmitRowAndFlagNotice_whenDemographicLookupThrowsSecurityException() {
        WorkFlow row = workflow(7, String.valueOf(LOCKED_PATIENT), "1", new Date(), null);
        when(workFlowDao.findActiveByWorkflowType("RH")).thenReturn(List.of(row));
        when(securityInfoManager.getReadableDemographicIds(eq(user), any())).thenReturn(Set.of(LOCKED_PATIENT));
        when(demographicManager.getDemographic(user, LOCKED_PATIENT))
                .thenThrow(new SecurityException("missing required sec object (_demographic)"));

        WorkFlowListViewModel model = assembler.assemble(user, "/carlos", null);

        assertThat(model.hasActiveRows()).isTrue();
        assertThat(model.restrictedPatientsOmitted()).isTrue();
        assertThat(model.rows()).isEmpty();
    }

    @Test
    void shouldFallbackToZeroFormId_whenRhFormLookupFails() {
        WorkFlow row = workflow(7, "42", "1", new Date(), null);
        when(workFlowDao.findActiveByWorkflowType("RH")).thenReturn(List.of(row));
        when(securityInfoManager.getReadableDemographicIds(eq(user), any())).thenReturn(Set.of(42));
        when(demographicManager.getDemographic(user, 42)).thenReturn(patient(42));
        when(workFlowDao.findLatestRhFormId(42, 7)).thenThrow(new DataAccessResourceFailureException("FAKE db down"));
        when(appointmentManager.getNextAppointmentDate(42)).thenReturn("");

        WorkFlowListViewModel model = assembler.assemble(user, "/carlos", "");

        assertThat(model.restrictedPatientsOmitted()).isFalse();
        assertThat(model.rows()).singleElement().satisfies(item -> {
            assertThat(item.workflowUrl()).isEqualTo("/carlos/form/formRhImmuneGlobulin?demographic_no=42&formId=0&workflowId=7");
            assertThat(item.gestationAge()).isEmpty();
            assertThat(item.completionDateText()).isEmpty();
            assertThat(item.completionDateSortValue()).isEmpty();
        });
    }

    @Test
    void shouldSkipFormAndMasterLinkLookups_whenPatientIdIsNotNumeric() {
        WorkFlow row = workflow(7, "invalid", "1", new Date(), null);
        when(workFlowDao.findActiveByWorkflowType("RH")).thenReturn(List.of(row));

        WorkFlowListViewModel model = assembler.assemble(user, "/carlos", "");

        assertThat(model.hasActiveRows()).isTrue();
        assertThat(model.restrictedPatientsOmitted()).isFalse();
        assertThat(model.rows()).singleElement().satisfies(item -> {
            assertThat(item.masterFileUrl()).isEmpty();
            assertThat(item.workflowUrl()).isEqualTo("/carlos/form/formRhImmuneGlobulin?demographic_no=0&formId=0&workflowId=7");
        });
        verify(workFlowDao, never()).findLatestRhFormId(anyInt(), anyInt());
        verify(appointmentManager, never()).getNextAppointmentDate(anyInt());
    }

    @Test
    void shouldContainNoScriptletsOrInlineHandlers_inWorkFlowListJsp() throws IOException {
        String content = Files.readString(WORKFLOW_JSP, StandardCharsets.UTF_8);

        assertThat(content)
                .contains("<carlos:scriptPolicy/>")
                .contains("data-on-click=\"open-window\"")
                .contains("data-window-size=\"1000x700\"")
                .doesNotContain("<%=")
                .doesNotContain("<% ")
                .doesNotContain("<%!")
                .doesNotContain("import=")
                .doesNotContain("oscar:nextAppt")
                .doesNotContain("javascript:")
                .doesNotContain("onclick=");
    }

    private static WorkFlow workflow(int id, String demographicNo, String state, Date created, Date due) {
        WorkFlow wf = new WorkFlow();
        wf.setId(id);
        wf.setWorkflowType("RH");
        wf.setDemographicNo(demographicNo);
        wf.setCurrentState(state);
        wf.setCreateDateTime(created);
        wf.setCompletionDate(due);
        return wf;
    }

    private static Demographic patient(int number) {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(number);
        demographic.setLastName("FAKE-" + number);
        demographic.setFirstName("Test");
        demographic.setSex("F");
        return demographic;
    }
}
