/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteExtDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.WebApplicationContext;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Runs real full saves through the page servlet with its binding of form values.
 * Repeated native duration inputs must reach the atomic request parser, rather than
 * be refused as unreadable before the controller can preserve the editor draft.
 *
 * @since 2026-10-25
 */
@Tag("integration")
@Tag("casemgmt")
class CaseManagementDurationBindingIntegrationTest extends CarlosWebTestBase {
    private static final String ROUTE = "/CaseManagementEntry";
    private static final List<String> FIELDS = List.of("hourOfEncounterTime", "minuteOfEncounterTime");
    private static final String DRAFT = "Typed FAKE note\n  Exact Unicode café & spacing  ";
    private CaseManagementManager manager;
    private CasemgmtNoteLockDao locks;
    private CaseManagementNote note;
    private CaseManagementEntryFormBean form;
    private CasemgmtNoteLock lock;

    @BeforeEach
    void prepareFullSave() throws Exception {
        manager = mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        locks = mock(CasemgmtNoteLockDao.class);
        OwnedNoteLockSaves.runWhileHeld(manager, locks);
        // The controller looks these up when it is built.
        // Register all collaborators first; the full save itself uses only manager/locks.
        replaceSpringUtilsBean(CaseManagementNoteDAO.class, mock(CaseManagementNoteDAO.class));
        replaceSpringUtilsBean(CaseManagementIssueDAO.class, mock(CaseManagementIssueDAO.class));
        replaceSpringUtilsBean(CaseManagementNoteExtDAO.class, mock(CaseManagementNoteExtDAO.class));
        replaceSpringUtilsBean(IssueDAO.class, mock(IssueDAO.class));
        replaceSpringUtilsBean(CasemgmtNoteLockDao.class, locks);
        replaceSpringUtilsBean(TicklerManager.class, mock(TicklerManager.class));
        replaceSpringUtilsBean(CaseManagementManager.class, manager);
        replaceSpringUtilsBean(ClientImageManager.class, mock(ClientImageManager.class));
        replaceSpringUtilsBean(ProviderManager.class, mock(ProviderManager.class));
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(provider);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 101)).thenReturn(true);
        mockSession.setAttribute("userrole", "doctor");
        mockRequest.setMethod("POST");
        add("method", "save");
        add("demographicNo", "101");
        add("noteId", "501");
        add("caseNote_note", DRAFT);
        add("caseNote.encounter_type", "telephone");
        add("observation_date", "14-Oct-2026 10:00");
        add("chain", "list");
        add("ajaxview", "ajaxView");
        ChartProgramContext.remember(mockRequest, "7");
        add(ChartProgramContext.PARAMETER, ChartProgramContext.token(mockRequest));

        note = new CaseManagementNote();
        note.setId(501L);
        note.setDemographic_no("101");
        note.setProgram_no("7");
        when(manager.getNote("501")).thenReturn(note);
        when(manager.filterNotes(mockLoggedInInfo, "999998", java.util.List.of(note), "7"))
                .thenReturn(java.util.List.of(note));
        note.setNote("Original FAKE note");
        note.setHistory("Original history");
        note.setHourOfEncounterTime(5);
        note.setMinuteOfEncounterTime(6);
        form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        form.setIssueCheckList(new ArrayList<>());
        mockSession.setAttribute(ChartProgramContext.formKey(mockRequest, "101"), form);
        lock = new CasemgmtNoteLock();
        lock.setId(10L);
        lock.setNoteId(501L);
        lock.setDemographicNo(101);
        lock.setProviderNo("999998");
        lock.setSessionId(mockSession.getId());
        lock.setLockAcquired(new java.util.Date());
        mockSession.setAttribute("casemgmtNoteLock101", lock);
        when(locks.find(10L)).thenReturn(lock);
        when(manager.saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            CaseManagementNote revision = call.<CaseManagementNote>getArgument(1).copyForRevision();
            revision.setId(600L);
            return revision;
        });
    }

    static Stream<Arguments> acceptedDurations() {
        return FIELDS.stream().flatMap(field -> Stream.of(
                Arguments.of(field, new String[]{""}, null),
                Arguments.of(field, new String[]{"", ""}, null),
                Arguments.of(field, new String[]{"0"}, 0),
                Arguments.of(field, new String[]{"1", "1"}, 1),
                Arguments.of(field, new String[]{"01", "1"}, 1)));
    }

    @ParameterizedTest
    @MethodSource("acceptedDurations")
    void shouldSaveThroughThePageServlet_whenDurationValuesAgree(String field, String[] values, Integer expected) throws Exception {
        add(field, values);

        BoundSave result = executeFullSave();

        assertThat(result.page()).isEqualTo(target("list"));
        assertThat(result.action().getFieldErrors()).isEmpty();
        assertThat(result.action().hasActionErrors()).isFalse();
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(form.getCaseNote().getId()).isEqualTo(600L);
        assertThat(duration(form.getCaseNote(), field)).isEqualTo(expected);
        assertThat(form.getCaseNote().getNote()).isEqualTo(DRAFT.trim());
        verify(manager).saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldClearAllDurationsThroughThePageServlet_whenNativeSignatureAndEditorBothSubmitEmptyInputs() throws Exception {
        FIELDS.forEach(field -> add(field, "", ""));

        BoundSave result = executeFullSave();

        assertThat(result.page()).isEqualTo(target("list"));
        assertThat(result.action().getFieldErrors()).isEmpty();
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        FIELDS.forEach(field -> assertThat(duration(form.getCaseNote(), field)).isNull());
        assertThat(form.getCaseNote().getId()).isEqualTo(600L);
        verify(locks).pointAtRevision(lock.getId(), lock.getProviderNo(), lock.getSessionId(), 600L);
    }

    static Stream<Arguments> refusedDurations() {
        return FIELDS.stream().flatMap(field -> Stream.of(
                Arguments.of(field, new String[]{"bad"}),
                Arguments.of(field, new String[]{"1", "bad"}),
                Arguments.of(field, new String[]{"bad", "1"}),
                Arguments.of(field, new String[]{"1", "2"}),
                Arguments.of(field, new String[]{"", "1"}),
                Arguments.of(field, new String[]{"1", ""})));
    }

    @ParameterizedTest
    @MethodSource("refusedDurations")
    void shouldRefuseInTheActionAndKeepTheExactDraft_whenAnyDurationOccurrenceIsInvalid(String field, String[] values) throws Exception {
        add(field, values);

        BoundSave result = executeFullSave();

        assertThat(result.page()).isEqualTo(target("windowCloseError"));
        assertThat(result.action().getFieldErrors()).isEmpty();
        assertThat(result.action().hasActionErrors()).isFalse();
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getAttribute("noteInputRejected")).isEqualTo(Boolean.TRUE);
        assertThat(mockRequest.getAttribute("unsavedNoteText")).isEqualTo(DRAFT);
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(note.getNote()).isEqualTo("Original FAKE note");
        assertThat(note.getHistory()).isEqualTo("Original history");
        assertThat(FIELDS.stream().map(name -> duration(note, name)).toList()).containsExactly(5, 6);
        assertThat(lock.getNoteId()).isEqualTo(501L);
        verify(manager, never()).saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    static Stream<Arguments> equivalentPatientParameters() {
        return Stream.of(
                Arguments.of(new String[]{"101", "101"}, null),
                Arguments.of(new String[]{"00101", "101"}, null),
                Arguments.of(new String[]{"101"}, new String[]{"000101"}),
                Arguments.of(new String[]{"00101", "101"}, new String[]{"101", "000101"}),
                Arguments.of(null, new String[]{"00101", "101"}));
    }

    @ParameterizedTest
    @MethodSource("equivalentPatientParameters")
    void shouldRestoreTheCanonicalEditorThroughThePageServlet_whenEquivalentPatientParametersAreRepeated(
            String[] camelCase, String[] legacy) throws Exception {
        setPatientParameters(camelCase, legacy);
        var selectedIssues = form.getIssueCheckList();

        BoundSave result = executeFullSave();

        assertThat(result.page()).isEqualTo(target("list"));
        assertThat(result.action().getDemographicNo()).isEqualTo("101");
        assertThat(result.action().getIssueCheckList()).isSameAs(selectedIssues);
        assertThat(result.action().getFieldErrors()).isEmpty();
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(form.getCaseNote().getId()).isEqualTo(600L);
        assertThat(form.getCaseNote().getDemographic_no()).isEqualTo("101");
        assertThat(form.getCaseNote().getNote()).isEqualTo(DRAFT.trim());
        verify(manager).saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
    }

    static Stream<Arguments> conflictingPatientParameters() {
        return Stream.of(
                Arguments.of(new String[]{"101", "202"}, null),
                Arguments.of(new String[]{"101"}, new String[]{"202"}),
                Arguments.of(null, new String[]{"101", "202"}),
                Arguments.of(new String[]{"101", "bad"}, null));
    }

    @ParameterizedTest
    @MethodSource("conflictingPatientParameters")
    void shouldRefuseBeforeRestoringOrSavingThroughThePageServlet_whenPatientParametersConflict(
            String[] camelCase, String[] legacy) throws Exception {
        setPatientParameters(camelCase, legacy);

        BoundSave result = executeFullSave();

        assertThat(result.page()).isNull();
        assertThat(result.action().getFieldErrors()).isEmpty();
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getParameter("caseNote_note")).isEqualTo(DRAFT);
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(note.getNote()).isEqualTo("Original FAKE note");
        assertThat(note.getHistory()).isEqualTo("Original history");
        assertThat(FIELDS.stream().map(name -> duration(note, name)).toList()).containsExactly(5, 6);
        assertThat(lock.getNoteId()).isEqualTo(501L);
        verifyNoInteractions(manager);
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    private void setPatientParameters(String[] camelCase, String[] legacy) {
        mockRequest.removeParameter("demographicNo");
        if (camelCase != null) add("demographicNo", camelCase);
        if (legacy != null) add("demographic_no", legacy);
    }

    private void add(String field, String... values) {
        mockRequest.setParameter(field, values);
    }

    private BoundSave executeFullSave() throws Exception {
        mockRequest.getServletContext().setAttribute(
                WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);
        mockRequest.setContextPath(PageServletFixture.CONTEXT_PATH);
        mockRequest.setServletPath(ROUTE);
        mockRequest.setRequestURI(PageServletFixture.CONTEXT_PATH + ROUTE);
        List<CaseManagementEntryController> built = new ArrayList<>();
        try (PageServletFixture pages = PageServletFixture.with(CaseManagementEntryController.class, () -> {
            CaseManagementEntryController action = new CaseManagementEntryController();
            action.caseManagementMgr = manager;
            ReflectionTestUtils.setField(action, "securityInfoManager", mockSecurityInfoManager);
            ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", locks);
            built.add(action);
            return action;
        })) {
            mockResponse = pages.send(mockRequest);
        }
        assertThat(built).hasSize(1);
        return new BoundSave(built.getFirst(), mockResponse.getForwardedUrl());
    }

    /** The page or address to which the route forwards for an outcome; the route must declare it. */
    private static String target(String outcome) {
        String target = PageRoutes.of(ROUTE).outcomes().get(outcome);
        assertThat(target).as(outcome).isNotNull();
        return target.substring(target.indexOf(':') + 1);
    }

    private static Integer duration(CaseManagementNote value, String field) {
        return switch (field) {
            case "hourOfEncounterTime" -> value.getHourOfEncounterTime();
            case "minuteOfEncounterTime" -> value.getMinuteOfEncounterTime();
            default -> throw new IllegalArgumentException(field);
        };
    }

    /** The controller after the request and what the browser was shown; {@code null} if the controller answered itself. */
    private record BoundSave(CaseManagementEntryController action, String page) { }
}
