/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The refusals of the chart and its notes for a patient outside the provider's programs, the program options of the
 * Search tab, the write access of the issue list and the clinic's switch for group notes: what the tests of the
 * patient isolation leave out.
 *
 * @since 2026-12-17
 */
@Tag("unit")
@Tag("casemgmt")
@DisplayName("Case management view chart paths")
class CaseManagementViewControllerChartPathsUnitTest extends CarlosUnitTestBase {

    private CaseManagementViewController action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockHttpSession session;
    private CaseManagementManager manager;
    private ClientImageManager images;
    private SecurityInfoManager security;
    private LoggedInInfo user;

    @BeforeEach
    void prepare() {
        registerMock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService.class,
                new io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService(
                        mock(io.github.carlos_emr.carlos.commn.dao.PartialDateDao.class)));
        createAndRegisterMock(SecObjPrivilegeDao.class);
        session = new MockHttpSession();
        request = new MockHttpServletRequest();
        request.setSession(session);
        response = new MockHttpServletResponse();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", "4249");
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4249");
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        manager = mock(CaseManagementManager.class);
        images = mock(ClientImageManager.class);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), nullable(String.class)))
                .thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt())).thenReturn(true);
        action = newController(CaseManagementViewController.class, manager, images, security);
    }

    @Test
    @DisplayName("should answer the domain error, reading no notes, when the patient is outside the provider's programs")
    void shouldAnswerDomainError_whenPatientOutsideProgramDomain() throws Exception {
        request.setParameter("demographicNo", "101");
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(false);

        ChartNotesPageController notesPage = newController(ChartNotesPageController.class, manager, security);
        assertThat(PageRequests.call(notesPage, "notesPage", request, response)).isEqualTo("casemgmt/domain-error");
        assertThat(PageRequests.call(action, "view", request, response)).isEqualTo("casemgmt/domain-error");
        assertThat(PageRequests.call(action, "previewClientHistory", request, response)).isEqualTo("casemgmt/domain-error");
        assertThatThrownBy(() -> PageRequests.call(action, "search", request, response)).isInstanceOf(SecurityException.class);

        verify(manager, times(4)).isClientInProgramDomain("4249", "101");
        verifyNoMoreInteractions(manager);
        assertThat(request.getAttribute("notesToDisplay")).isNull();
        verifyNoInteractions(images);
    }

    @Test
    @DisplayName("should offer the roles and the provider's program domain on the Search tab when programs are enabled")
    void shouldOfferProgramDomain_onSearchTabWhenProgramsEnabled() throws Exception {
        ProgramManager programs = searchTab();
        Program program = new Program();
        when(programs.getProgramDomain("4249")).thenReturn(List.of(program));

        assertThat(viewWithPrograms(true)).isEqualTo("casemgmt/encounterLayout");

        assertThat(request.getAttribute("program_domain")).isEqualTo(List.of(program));
        assertThat(request.getAttribute("roles")).isEqualTo(List.of());
        verify(programs).getProgramDomain("4249");
    }

    @Test
    @DisplayName("should offer no program options on the Search tab, without reading programs, when programs are disabled")
    void shouldOfferNoPrograms_onSearchTabWhenProgramsDisabled() throws Exception {
        ProgramManager programs = searchTab();

        assertThat(viewWithPrograms(false)).isEqualTo("casemgmt/encounterLayout");

        assertThat(request.getAttribute("program_domain")).isEqualTo(List.of());
        verifyNoInteractions(programs);
    }

    /** A chart view of patient 101 on the Search tab; returns the program manager it may read. */
    private ProgramManager searchTab() {
        request.setParameter("demographicNo", "101");
        request.setParameter("tab", "Search");
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(DemographicManager.class);
        RolesManager roles = mock(RolesManager.class);
        when(roles.getRoles()).thenReturn(List.of());
        registerMock(RolesManager.class, roles);
        ProgramManager programs = mock(ProgramManager.class);
        registerMock(ProgramManager.class, programs);
        return programs;
    }

    private String viewWithPrograms(boolean enabled) throws Exception {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        when(properties.isProgramsEnabled()).thenReturn(enabled);
        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            return PageRequests.call(action, "view", request, response);
        }
    }

    /** An issue display for an issue of the provider's patient, under program 3, for whoever is signed in. */
    private IssueDisplay display(LoggedInInfo actor, String providerNo, CaseManagementIssue cmi) {
        IssueDAO issues = mock(IssueDAO.class);
        Issue issue = new Issue();
        issue.setCode("FAKE-401");
        issue.setDescription("FAKE hypertension");
        when(issues.getIssue(7L)).thenReturn(issue);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("COMMUNITY_ISSUE_CODETYPE")).thenReturn("icd10");
        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            return newController(CaseManagementIssueListLoader.class, manager, issues).getIssueDisplay(actor, providerNo, 3, cmi);
        }
    }

    private static CaseManagementIssue issue() {
        CaseManagementIssue cmi = new CaseManagementIssue();
        cmi.setIssue_id(7L);
        return cmi;
    }

    @Test
    @DisplayName("should let the signed-in provider write an issue the case management rules allow")
    void shouldGrantIssueWrite_whenSignedInProviderMayWriteIt() {
        CaseManagementIssue cmi = issue();
        when(manager.canWriteIssue(user, cmi, 3)).thenReturn(true);

        IssueDisplay shown = display(user, "4249", cmi);

        assertThat(shown.writeAccess).isTrue();
        assertThat(shown.code).isEqualTo("FAKE-401");
        assertThat(shown.codeType).isEqualTo("ICD10");
        verify(manager).canWriteIssue(user, cmi, 3);
    }

    @Test
    @DisplayName("should refuse issue write when the case management rules refuse it")
    void shouldRefuseIssueWrite_whenRulesRefuseIt() {
        CaseManagementIssue cmi = issue();
        when(manager.canWriteIssue(user, cmi, 3)).thenReturn(false);

        assertThat(display(user, "4249", cmi).writeAccess).isFalse();
    }

    @Test
    @DisplayName("should refuse issue write, without asking the rules, for another provider or no login")
    void shouldRefuseIssueWrite_withoutMatchingSignedInProvider() {
        assertThat(display(user, "5000", issue()).writeAccess).as("another provider's list").isFalse();
        assertThat(display(null, "4249", issue()).writeAccess).as("signed out").isFalse();

        verify(manager, never()).canWriteIssue(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should offer group notes only when the clinic has turned them on")
    void shouldFollowTheClinicsSetting_forGroupNotes(boolean turnedOn) {
        SystemPreferencesDao settings = createAndRegisterMock(SystemPreferencesDao.class);
        when(settings.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(turnedOn);

        assertThat(newController(GroupNoteLoader.class).isEnabled()).isEqualTo(turnedOn);
    }
}
