/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */

package io.github.carlos_emr.carlos.tickler.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementNoteProgramResolver;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The tickler 77 of patient 1001, written into the chart. A new issue of the patient is stored in a real table.
 *
 * @since 2026-12-31
 */
@DisplayName("A tickler as a note in the chart")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = TicklerNoteServiceIntegrationTest.Config.class)
@Tag("integration")
@Tag("tickler")
class TicklerNoteServiceIntegrationTest {

    private static final String PATIENT = "1001";
    private static final String TEXT = "FAKE call about results";

    @Autowired private TicklerNoteService service;
    @Autowired private SecurityInfoManager rights;
    @Autowired private CaseManagementManager notes;
    @Autowired private IssueDAO issues;
    @Autowired private CaseManagementIssueDAO issuesOfPatients;
    @Autowired private CaseManagementNoteProgramResolver roles;
    @Autowired private JdbcTemplate jdbc;


    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final Tickler tickler = new Tickler();

    @BeforeEach
    void prepare() {
        reset(rights, notes, issues, issuesOfPatients, roles);
        jdbc.update("DELETE FROM stored");
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(rights.hasPrivilege(any(), anyString(), anyString(), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        tickler.setId(77);
        tickler.setDemographicNo(Integer.valueOf(PATIENT));
        tickler.setMessage(TEXT);
        Issue issue = new Issue();
        issue.setId(5L);
        issue.setRole("nurse");
        when(issues.findIssueByTypeAndCode("system", "TicklerNote")).thenReturn(issue);
        doAnswer(call -> jdbc.update("INSERT INTO stored VALUES (?)",
                ((CaseManagementIssue) call.getArgument(0)).getDemographic_no())).when(issuesOfPatients).saveIssue(any());
    }

    private CaseManagementNote written() {
        service.write(user, tickler, "Tickler");

        ArgumentCaptor<CaseManagementNote> note = ArgumentCaptor.captor();
        verify(notes).saveTicklerNote(note.capture(), eq(77L));
        return note.getValue();
    }

    private Integer storedIssues() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM stored", Integer.class);
    }

    @Test
    void shouldSignTheText_asANoteOfTheUser() {
        CaseManagementNote note = written();

        assertThat(note.getNote()).isEqualTo(TEXT).isEqualTo(note.getHistory());
        assertThat(note.getDemographic_no()).isEqualTo(PATIENT);
        assertThat(note.getEncounter_type()).isEqualTo("Tickler");
        assertThat(note.isSigned()).isTrue();
        assertThat(note.getProviderNo()).isEqualTo("999998").isEqualTo(note.getSigning_provider_no());
        assertThat(note.getRevision()).isEqualTo("1");
        assertThat(note.getProgram_no()).isEqualTo("0");
        assertThat(note.getAppointmentNo()).isZero();
        assertThat(note.isArchived()).isFalse();
        assertThat(note.getReporter_program_team()).isEqualTo("null");
        assertThat(note.getCreate_date()).isNotNull().isEqualTo(note.getUpdate_date()).isEqualTo(note.getObservation_date());
        verify(roles).determineNoteRole(note, "999998", PATIENT);
    }

    @Test
    void shouldGiveThePatientTheIssue_whenTheyDoNotHaveIt() {
        CaseManagementNote note = written();

        assertThat(storedIssues()).isEqualTo(1);
        assertThat(note.getIssues()).singleElement().satisfies(added -> {
            assertThat(added.getDemographic_no()).isEqualTo(Integer.valueOf(PATIENT));
            assertThat(added.getIssue_id()).isEqualTo(5L);
            assertThat(added.getType()).isEqualTo("nurse");
            assertThat(added.getProgram_id()).isZero();
            assertThat(added.isAcute()).isFalse();
            assertThat(added.isCertain()).isFalse();
            assertThat(added.isMajor()).isFalse();
            assertThat(added.isResolved()).isFalse();
            assertThat(added.getUpdate_date()).isBeforeOrEqualTo(new Date());
        });
    }

    @Test
    void shouldUseTheIssueOfThePatient_whenTheyHaveIt() {
        CaseManagementIssue known = new CaseManagementIssue();
        when(notes.getIssueById(PATIENT, "5")).thenReturn(known);

        assertThat(written().getIssues()).containsExactly(known);
        assertThat(storedIssues()).isZero();
    }

    @Test
    void shouldWriteTheNote_evenIfTheDatabaseHasNoSuchIssue() {
        when(issues.findIssueByTypeAndCode("system", "TicklerNote")).thenReturn(null);

        assertThat(written().getIssues()).isEmpty();
        assertThat(storedIssues()).isZero();
    }

    @Test
    void shouldTakeTheIssueBack_whenTheNoteCannotBeStored() {
        doThrow(new IllegalStateException("synthetic failure")).when(notes).saveTicklerNote(any(), anyLong());

        assertThatThrownBy(() -> service.write(user, tickler, "Tickler")).isInstanceOf(IllegalStateException.class);

        verify(issuesOfPatients).saveIssue(any());
        assertThat(storedIssues()).isZero();
    }

    @Test
    void shouldWriteNothing_whenTheUserMayNotSignNotesOfThePatient() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), eq(PATIENT))).thenReturn(false);

        assertThatThrownBy(() -> service.write(user, tickler, "Tickler")).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_casemgmt.notes)");

        verify(notes, never()).saveTicklerNote(any(), anyLong());
        verifyNoInteractions(issuesOfPatients);
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {

        @Bean(destroyMethod = "shutdown")
        EmbeddedDatabase dataSource() {
            return new EmbeddedDatabaseBuilder().generateUniqueName(true).setType(EmbeddedDatabaseType.H2).build();
        }

        @Bean
        JdbcTemplate jdbc(DataSource dataSource) {
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
            jdbc.execute("CREATE TABLE stored (patient INT)");
            return jdbc;
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        SecurityInfoManager rights() {
            return mock(SecurityInfoManager.class);
        }

        @Bean
        CaseManagementManager notes() {
            return mock(CaseManagementManager.class);
        }

        @Bean
        IssueDAO issues() {
            return mock(IssueDAO.class);
        }

        @Bean
        CaseManagementIssueDAO caseManagementIssueDAO() {
            return mock(CaseManagementIssueDAO.class);
        }

        @Bean
        CaseManagementNoteProgramResolver roles() {
            return mock(CaseManagementNoteProgramResolver.class);
        }

        @Bean
        EctProgramManager programs() {
            return mock(EctProgramManager.class);
        }

        @Bean
        TicklerNoteService service(SecurityInfoManager rights, CaseManagementManager notes, IssueDAO issues,
                CaseManagementIssueDAO issuesOfPatients, CaseManagementNoteProgramResolver roles, EctProgramManager programs) {
            return new TicklerNoteService(rights, notes, issues, issuesOfPatients, roles, programs);
        }
    }
}
