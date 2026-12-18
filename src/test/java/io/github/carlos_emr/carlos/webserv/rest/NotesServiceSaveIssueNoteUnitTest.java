/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteIssueTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteTo1;

/**
 * Unit tests for {@link NotesService#saveIssueNote(Integer, NoteIssueTo1)}.
 *
 * <p>Regression coverage for issue #2839's IDOR class: this endpoint had no
 * privilege check and no ownership check at all, letting any authenticated
 * caller create/update case-management notes for an arbitrary demographicNo
 * path parameter.</p>
 *
 * @since 2026-07-06
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("NotesService.saveIssueNote unit tests")
@Tag("unit")
@Tag("fast")
class NotesServiceSaveIssueNoteUnitTest extends CarlosUnitTestBase {

    private static final Integer DEMOGRAPHIC_NO = 100;
    private static final String PROVIDER_NO = "provider1";

    @Mock
    private CaseManagementManager caseManagementMgr;

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private ProgramManager2 programManager2;

    private NotesService service;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER_NO);
        loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);

        service = new NotesService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return loggedInInfo;
            }
        };
        injectDependency(service, "caseManagementMgr", caseManagementMgr);
        injectDependency(service, "securityInfoManager", securityInfoManager);
        injectDependency(service, "programManager2", programManager2);

        lenient().when(securityInfoManager.hasPrivilege(any(), eq("_casemgmt.notes"), any(), any())).thenReturn(true);
        lenient().when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("w"), any()))
                .thenReturn(true);
        lenient().when(caseManagementMgr.isClientInProgramDomain(any(List.class), any(List.class)))
                .thenReturn(true);
        lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any()))
                .thenReturn(true);
    }

    private NoteIssueTo1 minimalNoteIssue() {
        NoteIssueTo1 noteIssue = new NoteIssueTo1();
        noteIssue.setEncounterNote(new NoteTo1());
        return noteIssue;
    }

    @Test
    @DisplayName("should deny access when caller lacks _eChart write privilege")
    void shouldDenyAccess_whenCallerLacksEChartPrivilege() {
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("w"), any())).thenReturn(false);

        NoteIssueTo1 noteIssue = minimalNoteIssue();

        assertThatThrownBy(() -> service.saveIssueNote(DEMOGRAPHIC_NO, noteIssue))
                .isInstanceOfSatisfying(jakarta.ws.rs.WebApplicationException.class, error ->
                        org.assertj.core.api.Assertions.assertThat(error.getResponse().getStatus()).isEqualTo(403));
    }

    @Test
    @DisplayName("should deny access when the demographicNo is outside the caller's program domain")
    void shouldDenyAccess_whenDemographicNoNotInCallerProgramDomain() {
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        NoteIssueTo1 noteIssue = minimalNoteIssue();

        assertThatThrownBy(() -> service.saveIssueNote(DEMOGRAPHIC_NO, noteIssue))
                .isInstanceOfSatisfying(jakarta.ws.rs.WebApplicationException.class, error ->
                        org.assertj.core.api.Assertions.assertThat(error.getResponse().getStatus()).isEqualTo(403));
    }

    @Test
    @DisplayName("should deny access when the patient has an eChart access opt-out override")
    void shouldDenyAccess_whenPatientHasOptOutOverride() {
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        NoteIssueTo1 noteIssue = minimalNoteIssue();

        assertThatThrownBy(() -> service.saveIssueNote(DEMOGRAPHIC_NO, noteIssue))
                .isInstanceOfSatisfying(jakarta.ws.rs.WebApplicationException.class, error ->
                        org.assertj.core.api.Assertions.assertThat(error.getResponse().getStatus()).isEqualTo(403));
    }

    @Test
    @DisplayName("should deny access when the payload's noteId belongs to another patient")
    void shouldDenyAccess_whenNoteIdBelongsToAnotherPatient() {
        // The caller is authorized for DEMOGRAPHIC_NO but the edit payload names another
        // patient's note; without the ownership check the new revision would be written into
        // that patient's UUID chain.

        var patients = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class);
        injectDependency(service, "demographicDao", patients);
        when(patients.lockForMerge(DEMOGRAPHIC_NO)).thenReturn(true);
        CaseManagementNote otherPatientsNote = new CaseManagementNote();
        otherPatientsNote.setDemographic_no("999");
        when(caseManagementMgr.getNote("4242")).thenReturn(otherPatientsNote);

        NoteIssueTo1 noteIssue = minimalNoteIssue();
        noteIssue.getEncounterNote().setNoteId(4242);

        assertThatThrownBy(() -> service.saveIssueNote(DEMOGRAPHIC_NO, noteIssue))
                .isInstanceOfSatisfying(jakarta.ws.rs.WebApplicationException.class, error ->
                        org.assertj.core.api.Assertions.assertThat(error.getResponse().getStatus()).isEqualTo(403));
    }
}
