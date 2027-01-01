/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.service.impl.DefaultNoteService;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Date;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class DefaultNoteServiceFormDatesUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldKeepFormsInTheTimeline_whenEditOrCreationDatesAreMissing() {
        var created = Date.valueOf("2026-03-09");
        var edited = Timestamp.valueOf("2026-03-10 11:45:00");
        var patientForms = List.of(
                new PatientForm("BPMH", 3, 101, null, null),
                new PatientForm("BPMH", 2, 101, Date.valueOf("2026-03-08"), edited),
                new PatientForm("BPMH", 1, 101, created, null));
        var service = new DefaultNoteService();
        var loggedIn = mock(LoggedInInfo.class);
        when(loggedIn.getLoggedInProviderNo()).thenReturn("test-provider");
        var security = mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        when(security.hasPrivilege(loggedIn, "_form", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(loggedIn, "_eform", "r", "101")).thenReturn(true);
        ReflectionTestUtils.setField(service, "securityInfoManager", security);
        var manager = mock(CaseManagementManager.class);
        when(manager.filterNotes1(eq(loggedIn), anyCollection(), eq("test-program")))
                .thenAnswer(invocation -> invocation.getArgument(1));
        ReflectionTestUtils.setField(service, "caseManagementManager", manager);
        ReflectionTestUtils.setField(service, "caseManagementNoteDao", mock(CaseManagementNoteDAO.class));
        ReflectionTestUtils.setField(service, "billingONCHeader1Dao", mock(BillingONCHeader1Dao.class));
        var providerDao = mock(ProviderDao.class);
        ReflectionTestUtils.setField(service, "providerDao", providerDao);
        registerMock(ProviderDao.class, providerDao);

        var criteria = new NoteSelectionCriteria();
        criteria.setDemographicId(101);
        criteria.setUserRole("doctor");
        criteria.setUserName("test-user");
        criteria.setProgramId("test-program");
        try (var forms = mockStatic(EctFormData.class); var eForms = mockStatic(EFormUtil.class)) {
            forms.when(() -> EctFormData.getGroupedPatientFormsFromAllTables(loggedIn, 101))
                    .thenAnswer(ignored -> new ArrayList<>(patientForms));
            eForms.when(() -> EFormUtil.listPatientEFormsNoData(loggedIn, "101"))
                    .thenReturn(new ArrayList<>());

            var allNotes = service.findNotes(loggedIn, criteria).getNotes();
            assertThat(allNotes).extracting(NoteDisplay::getNoteId).containsExactly(1, 2, 3);
            assertThat(allNotes).extracting(NoteDisplay::getObservationDate).containsExactly(created, edited, null);

            criteria.setStartDate(Date.valueOf("2026-03-08"));
            criteria.setEndDate(Date.valueOf("2026-03-11"));
            assertThat(service.findNotes(loggedIn, criteria).getNotes()).extracting(NoteDisplay::getNoteId)
                    .containsExactly(1, 2);

            criteria.setStartDate(created);
            criteria.setEndDate(null);
            assertThat(service.findNotes(loggedIn, criteria).getNotes()).extracting(NoteDisplay::getNoteId)
                    .containsExactly(2);

            criteria.setStartDate(null);
            criteria.setEndDate(edited);
            assertThat(service.findNotes(loggedIn, criteria).getNotes()).extracting(NoteDisplay::getNoteId)
                    .containsExactly(1);

            // The forms that could not be read may belong to any of these days.
            forms.when(() -> EctFormData.getGroupedPatientFormsFromAllTables(loggedIn, 101)).thenAnswer(ignored -> new ArrayList<>(
                    List.of(patientForms.get(2), new PatientForm("FAKE not read", -2, 101, null, new java.util.Date()))));
            var notes = service.findNotes(loggedIn, criteria).getNotes();
            assertThat(notes).extracting(NoteDisplay::getNoteId).containsExactly(1, -2);
            assertThat(notes.getLast().getNote()).isEqualTo("FAKE not read");
            // No form is shown for a provider, so nothing is missing there.
            criteria.setProviders(new ArrayList<>(List.of("101")));
            assertThat(service.findNotes(loggedIn, criteria).getNotes()).isEmpty();
        }
    }
}
