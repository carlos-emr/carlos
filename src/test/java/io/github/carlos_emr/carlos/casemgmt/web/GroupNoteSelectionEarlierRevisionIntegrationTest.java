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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDaoBaseIntegrationTest;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Every save of a chart note stores a new revision while the group links stay on the revision that was open when
 * the group was chosen. These tests drive the group page and its save against real rows for a note in that state.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("casemgmt")
class GroupNoteSelectionEarlierRevisionIntegrationTest extends CaseManagementNoteDaoBaseIntegrationTest {

    private static final String PROVIDER = "999998";
    private static final int RIGHT = 202;
    private static final int WRONG = 203;

    @Autowired
    private PlatformTransactionManager transactions;

    private final GroupNoteDaoImpl groups = new GroupNoteDaoImpl();
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final CaseManagementManager manager = mock(CaseManagementManager.class);
    private final DemographicDao demographics = mock(DemographicDao.class);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<SpringUtils> beans;
    private MockedStatic<CurrentRequest> servlet;
    private Object oldGroups;
    private Object oldDemographics;
    private CaseManagementNote shared;
    private CaseManagementNote signed;
    private CaseManagementNote unrelated;

    @BeforeEach
    void shareTheNoteAndSaveItAgain() {
        ReflectionTestUtils.setField(groups, "entityManager", entityManager);
        shared = createNote("1", "FAKE group visit, first version");
        signed = revisionOf(shared, "FAKE group visit, signed version");
        unrelated = createNote("1", "FAKE other note of the same patient");
        link(shared, RIGHT);
        link(shared, WRONG);
        link(unrelated, WRONG);

        when(login.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.hasPrivilege(eq(login), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(login), anyInt())).thenReturn(true);
        when(manager.isClientInProgramDomain(eq(PROVIDER), anyString())).thenReturn(true);
        when(manager.getNote(signed.getId().toString())).thenReturn(signed);
        when(manager.filterNotes(eq(login), eq(PROVIDER), anyCollection(), eq("7"))).thenReturn(List.of(signed));
        when(demographics.getDemographicNosByProvider(PROVIDER, true)).thenReturn(List.of(RIGHT, WRONG));
        for (int patient : new int[]{RIGHT, WRONG}) {
            Demographic client = new Demographic();
            client.setDemographicNo(patient);
            client.setLastName("FAKE-" + patient);
            when(demographics.getDemographic(String.valueOf(patient))).thenReturn(client);
        }
        SystemPreferencesDao preferences = mock(SystemPreferencesDao.class);
        when(preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setParameter("demographicNo", "1");
        request.setParameter("noteId", signed.getId().toString());
        ChartProgramContext.remember(request, "7");
        request.setParameter("chartContext", ChartProgramContext.token(request));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        CaseManagementEntryFormBean form = new CaseManagementEntryFormBean();
        form.setCaseNote(signed);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "1"), form);

        beans = mockStatic(SpringUtils.class);
        beans.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(transactions);
        beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
        beans.when(() -> SpringUtils.getBean(CaseManagementManager.class)).thenReturn(manager);
        beans.when(() -> SpringUtils.getBean(DemographicDao.class)).thenReturn(demographics);
        beans.when(() -> SpringUtils.getBean(SystemPreferencesDao.class)).thenReturn(preferences);
        beans.when(() -> SpringUtils.getBean(GroupNoteDao.class)).thenReturn(groups);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);
        // The save's static collaborators may already hold another test's beans; they are put back afterwards.
        oldGroups = ReflectionTestUtils.getField(GroupNoteAction.class, "groupNoteDao");
        oldDemographics = ReflectionTestUtils.getField(GroupNoteAction.class, "demographicDao");
        ReflectionTestUtils.setField(GroupNoteAction.class, "groupNoteDao", groups);
        ReflectionTestUtils.setField(GroupNoteAction.class, "demographicDao", demographics);
    }

    @AfterEach
    void restoreStatics() {
        if (servlet != null) {
            ReflectionTestUtils.setField(GroupNoteAction.class, "groupNoteDao", oldGroups);
            ReflectionTestUtils.setField(GroupNoteAction.class, "demographicDao", oldDemographics);
            servlet.close();
        }
        if (beans != null) {
            beans.close();
        }
    }

    @Test
    void shouldListTheRecipientsOfEveryRevision_whenTheSharedNoteWasSavedAgain() throws Exception {
        // Ticking the right patient again after the save added a second link for that patient.
        link(signed, RIGHT);
        request.setMethod("GET");

        assertThat(newController(GroupNoteSelectController.class).execute()).isEqualTo("success");

        assertThat(currentMembers()).extracting(GroupNoteSelectController.Member::id).containsExactlyInAnyOrder("202", "203");
    }

    @Test
    void shouldMarkOnlyChartsThatShowAnEarlierVersion_whenTheGroupWindowOpens() throws Exception {
        link(signed, RIGHT);
        request.setMethod("GET");

        assertThat(newController(GroupNoteSelectController.class).execute()).isEqualTo("success");

        assertThat(currentMembers()).filteredOn(GroupNoteSelectController.Member::earlierVersion)
                .extracting(GroupNoteSelectController.Member::id).containsExactly("203");
    }

    /** The chart window asks about these charts when its note is saved again. */
    @Test
    void shouldReportHowManyChartsHoldTheNote_whenTheSelectionIsSaved() throws Exception {
        request.setMethod("POST");
        request.setParameter("group_client_id", String.valueOf(RIGHT));
        GroupNoteSelectController action = newController(GroupNoteSelectController.class);

        assertThat(action.save()).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).contains("/casemgmt/ViewGroupNoteSelectAction?")
                .endsWith("&groupNoteId=" + signed.getId() + "&groupNoteCharts=1");
        assertThat(action.getGroupNoteCharts()).isEqualTo(1);
        assertThat(action.getGroupNoteId()).isEqualTo(signed.getId().toString());
    }

    @Test
    void shouldWithdrawEveryRecipient_whenTheGroupIsClearedAfterTheNoteWasSavedAgain() throws Exception {
        request.setMethod("POST");

        assertThat(newController(GroupNoteSelectController.class).save()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(303);

        assertThat(activeRecipients(shared)).isEmpty();
        assertThat(activeRecipients(signed)).isEmpty();
        assertThat(activeRecipients(unrelated)).containsExactly(WRONG);
    }

    @Test
    void shouldLeaveOnlyTheTickedPatient_whenOneWasAddedByMistakeBeforeTheNoteWasSavedAgain() throws Exception {
        request.setMethod("POST");
        request.setParameter("group_client_id", String.valueOf(RIGHT));

        assertThat(newController(GroupNoteSelectController.class).save()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(303);

        assertThat(activeRecipients(shared)).isEmpty();
        assertThat(activeRecipients(signed)).containsExactly(RIGHT);
        assertThat(activeRecipients(unrelated)).containsExactly(WRONG);
    }

    @Test
    void shouldChangeNoLink_whenARecipientOfAnEarlierRevisionMayNotBeWritten() throws Exception {
        when(security.hasPrivilege(login, "_casemgmt.notes", "w", String.valueOf(WRONG))).thenReturn(false);
        request.setMethod("POST");
        request.setParameter("group_client_id", String.valueOf(RIGHT));

        assertThat(newController(GroupNoteSelectController.class).save()).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(activeRecipients(shared)).containsExactlyInAnyOrder(RIGHT, WRONG);
        assertThat(activeRecipients(signed)).isEmpty();
    }

    @SuppressWarnings("unchecked")
    private List<GroupNoteSelectController.Member> currentMembers() {
        return (List<GroupNoteSelectController.Member>) request.getAttribute("groupNoteCurrentMembers");
    }

    private CaseManagementNote revisionOf(CaseManagementNote note, String text) {
        CaseManagementNote revision = note.copyForRevision();
        revision.setNote(text);
        caseManagementNoteDAO.saveNote(revision);
        assertThat(revision.getId()).isNotEqualTo(note.getId());
        assertThat(revision.getUuid()).isEqualTo(note.getUuid());
        return revision;
    }

    private void link(CaseManagementNote note, int patient) {
        GroupNoteLink link = new GroupNoteLink();
        link.setNoteId(note.getId().intValue());
        link.setDemographicNo(patient);
        link.setActive(true);
        groups.persist(link);
        entityManager.flush();
    }

    private List<Integer> activeRecipients(CaseManagementNote note) {
        entityManager.flush();
        entityManager.clear();
        return groups.findLinksByNoteId(note.getId().intValue()).stream().map(GroupNoteLink::getDemographicNo).toList();
    }
}
