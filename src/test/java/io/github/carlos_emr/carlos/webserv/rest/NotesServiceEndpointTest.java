/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Calendar;
import java.util.Collections;
import java.util.Date;

import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionCriteria;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionResult;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteSelectionTo1;

/**
 * CXF local-transport endpoint tests for {@link NotesService} using CXF local transport.
 *
 * <p>These tests verify path routing, JSON serialization, and HTTP status codes
 * for the clinical notes REST endpoints. All dependencies are mocked.</p>
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("NotesService REST endpoint tests")
class NotesServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private NoteService mockNoteService;

    @Mock
    private ProgramManager2 mockProgramManager2;

    @Mock
    private ProgramManager mockProgramMgr;

    @Mock
    private CaseManagementManager mockCaseManagementMgr;

    @Mock
    private ProviderManager mockProviderMgr;

    @Mock
    private IssueDAO mockIssueDao;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private SecUserRoleDao mockSecUserRoleDao;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    protected Object getServiceBean() {
        NotesService service = new NotesService();
        injectDependency(service, "noteService", mockNoteService);
        injectDependency(service, "programManager2", mockProgramManager2);
        injectDependency(service, "programMgr", mockProgramMgr);
        injectDependency(service, "caseManagementMgr", mockCaseManagementMgr);
        injectDependency(service, "providerMgr", mockProviderMgr);
        injectDependency(service, "issueDao", mockIssueDao);
        injectDependency(service, "securityInfoManager", mockSecurityInfoManager);
        injectDependency(service, "secUserRoleDao", mockSecUserRoleDao);
        return service;
    }

    @org.junit.jupiter.api.BeforeEach
    void grantFixturePatients() {
        var provider = new Provider();
        provider.setProviderNo("100");
        org.mockito.Mockito.lenient().when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(provider);
        for (String patient : java.util.List.of("123", "456")) {
            org.mockito.Mockito.lenient().when(mockSecurityInfoManager.hasPrivilege(
                    mockLoggedInInfo, "_eChart", "r", patient)).thenReturn(true);
            org.mockito.Mockito.lenient().when(mockSecurityInfoManager.hasPrivilege(
                    mockLoggedInInfo, "_casemgmt.notes", "r", patient)).thenReturn(true);
            org.mockito.Mockito.lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(
                    mockLoggedInInfo, Integer.valueOf(patient))).thenReturn(true);
        }
    }

    /** Tests for POST /notes/{demographicNo}/all endpoint. */
    @Nested
    @DisplayName("POST /notes/{demographicNo}/all")
    class GetNotesWithFilter {

        @Test
        @DisplayName("should return 200 with empty result when client not in program domain")
        void shouldReturn200WithEmptyResult_whenClientNotInProgramDomain() {
            Provider testProvider = new Provider();
            testProvider.setProviderNo("100");
            when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(testProvider);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("100");
            when(mockLoggedInInfo.getSession()).thenReturn(null);

            var role = new io.github.carlos_emr.carlos.PMmodule.model.SecUserRole();
            role.setRoleName("doctor");
            when(mockSecUserRoleDao.getUserRoles("100")).thenReturn(java.util.List.of(role));

            // Client is NOT in the program domain
            when(mockCaseManagementMgr.isClientInProgramDomain("100", "123"))
                .thenReturn(false);
            when(mockCaseManagementMgr.isClientReferredInProgramDomain("100", "123"))
                .thenReturn(false);

            ObjectNode body = objectMapper.createObjectNode();

            Response response = request().path("/notes/123/all")
                .query("numToReturn", 20)
                .query("offset", 0)
                .post(body);

            assertThat(response.getStatus()).isEqualTo(200);
            NoteSelectionTo1 result = response.readEntity(NoteSelectionTo1.class);
            assertThat(result.getNotelist()).isEmpty();
            org.mockito.Mockito.verifyNoInteractions(mockNoteService);
        }

        @Test
        @DisplayName("should return 200 when client is in program domain")
        void shouldReturn200_whenClientInProgramDomain() {
            Provider testProvider = new Provider();
            testProvider.setProviderNo("100");
            when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(testProvider);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("100");
            when(mockLoggedInInfo.getSession()).thenReturn(null);

            var role = new io.github.carlos_emr.carlos.PMmodule.model.SecUserRole();
            role.setRoleName("doctor");
            when(mockSecUserRoleDao.getUserRoles("100")).thenReturn(java.util.List.of(role));

            // A role and program membership allow the note query.
            when(mockCaseManagementMgr.isClientInProgramDomain("100", "456"))
                .thenReturn(true);

            ProgramProvider pp = new ProgramProvider();
            pp.setProgramId(1L);
            when(mockProgramManager2.getCurrentProgramInDomain(any(LoggedInInfo.class), eq("100")))
                .thenReturn(pp);

            var note = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay.class);
            when(note.getNoteId()).thenReturn(17);
            when(note.getNote()).thenReturn("Synthetic follow-up note");
            var selection = new NoteSelectionResult();
            selection.getNotes().add(note);
            when(mockNoteService.findNotes(any(LoggedInInfo.class), any(NoteSelectionCriteria.class)))
                .thenReturn(selection);

            ObjectNode body = objectMapper.createObjectNode();

            Response response = request().path("/notes/456/all")
                .query("numToReturn", 20)
                .query("offset", 0)
                .post(body);

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/notelist").isArray()).isTrue();
            assertThat(wireJson.at("/notelist")).hasSize(1);
            assertThat(wireJson.at("/notelist/0/noteId").intValue()).isEqualTo(17);
            assertThat(wireJson.at("/notelist/0/note").textValue()).isEqualTo("Synthetic follow-up note");
        }

        @Test
        @DisplayName("should ignore stale session userrole when active DB roles have been revoked")
        void shouldReturnEmptyNotes_whenSessionUserRoleIsStaleAndDbRolesRevoked() {
            Provider testProvider = new Provider();
            testProvider.setProviderNo("100");
            var staleSession = new org.springframework.mock.web.MockHttpSession();
            staleSession.setAttribute("userrole", "doctor,admin");
            staleSession.setAttribute("user", "100");
            when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(testProvider);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("100");
            when(mockLoggedInInfo.getSession()).thenReturn(staleSession);
            // Active DB roles are now empty after revocation.
            when(mockSecUserRoleDao.getUserRoles("100")).thenReturn(java.util.List.of());
            // Everything else would let the note query run, so only the revoked roles can stop it.
            org.mockito.Mockito.lenient().when(mockCaseManagementMgr.isClientInProgramDomain("100", "456")).thenReturn(true);
            ProgramProvider pp = new ProgramProvider();
            pp.setProgramId(1L);
            org.mockito.Mockito.lenient().when(mockProgramManager2.getCurrentProgramInDomain(any(LoggedInInfo.class), eq("100")))
                .thenReturn(pp);
            var note = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay.class);
            org.mockito.Mockito.lenient().when(note.getNoteId()).thenReturn(17);
            var selection = new NoteSelectionResult();
            selection.getNotes().add(note);
            org.mockito.Mockito.lenient().when(mockNoteService.findNotes(any(LoggedInInfo.class), any(NoteSelectionCriteria.class)))
                .thenReturn(selection);

            ObjectNode body = objectMapper.createObjectNode();

            Response response = request().path("/notes/456/all")
                .query("numToReturn", 20)
                .query("offset", 0)
                .post(body);

            assertThat(response.getStatus()).isEqualTo(200);
            NoteSelectionTo1 result = response.readEntity(NoteSelectionTo1.class);
            assertThat(result.getNotelist()).isEmpty();
            org.mockito.Mockito.verifyNoInteractions(mockNoteService);
        }

        @Test
        @DisplayName("should return empty notes without querying roles when provider number is null or blank, or when role list is null")
        void shouldReturnEmptyNotes_whenLoggedInProviderNoIsNullOrBlank() {
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(null).thenReturn("   ").thenReturn("100");
            when(mockSecUserRoleDao.getUserRoles("100")).thenReturn(null);

            for (int i = 0; i < 3; i++) {
                Response response = request().path("/notes/456/all")
                    .query("numToReturn", 20)
                    .query("offset", 0)
                    .post(objectMapper.createObjectNode());

                assertThat(response.getStatus()).isEqualTo(200);
                NoteSelectionTo1 result = response.readEntity(NoteSelectionTo1.class);
                assertThat(result.getNotelist()).isEmpty();
            }
            org.mockito.Mockito.verifyNoInteractions(mockNoteService);
        }

        @Test
        @DisplayName("should write midnight and epoch-day note timestamps as epoch milliseconds")
        void shouldWriteNoteTimestampsAsEpochMillis_whenTheyFallOnMidnightOrEpochDay() {
            // Issue #3877: an observation date picked as a bare date is stored at midnight and used
            // to leave /ws/services as "yyyy-MM-dd"; a 1970-01-01 value left as "HH:mm:ss".
            Calendar calendar = Calendar.getInstance();
            calendar.clear();
            calendar.set(2026, Calendar.MARCH, 11);
            Date midnight = calendar.getTime();
            calendar.clear();
            calendar.set(1970, Calendar.JANUARY, 1, 9, 30);
            Date epochDay = calendar.getTime();
            Provider testProvider = new Provider();
            testProvider.setProviderNo("100");
            when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(testProvider);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("100");
            when(mockLoggedInInfo.getSession()).thenReturn(null);
            var role = new io.github.carlos_emr.carlos.PMmodule.model.SecUserRole();
            role.setRoleName("doctor");
            when(mockSecUserRoleDao.getUserRoles("100")).thenReturn(java.util.List.of(role));
            when(mockCaseManagementMgr.isClientInProgramDomain("100", "456")).thenReturn(true);
            ProgramProvider pp = new ProgramProvider();
            pp.setProgramId(1L);
            when(mockProgramManager2.getCurrentProgramInDomain(any(LoggedInInfo.class), eq("100"))).thenReturn(pp);
            var note = mock(io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay.class);
            when(note.getNoteId()).thenReturn(17);
            when(note.getObservationDate()).thenReturn(midnight);
            when(note.getUpdateDate()).thenReturn(epochDay);
            var selection = new NoteSelectionResult();
            selection.getNotes().add(note);
            when(mockNoteService.findNotes(any(LoggedInInfo.class), any(NoteSelectionCriteria.class)))
                .thenReturn(selection);

            Response response = request().path("/notes/456/all")
                .query("numToReturn", 20)
                .query("offset", 0)
                .post(objectMapper.createObjectNode());

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/notelist/0/observationDate").isIntegralNumber()).isTrue();
            assertThat(wireJson.at("/notelist/0/observationDate").longValue()).isEqualTo(midnight.getTime());
            assertThat(wireJson.at("/notelist/0/updateDate").isIntegralNumber()).isTrue();
            assertThat(wireJson.at("/notelist/0/updateDate").longValue()).isEqualTo(epochDay.getTime());
        }
    }
}
