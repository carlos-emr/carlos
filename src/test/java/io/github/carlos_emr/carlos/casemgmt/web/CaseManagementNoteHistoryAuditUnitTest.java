/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.casemgmt.web.ChartNoteHistoryPages.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Pins the audit row written when a provider opens a note's history through
 * {@code /CaseManagementEntryHistory} (#4426): the patient goes in the demographic slot and a
 * description of the revision (never the note text) in the data slot.
 */
@Tag("unit")
@Tag("security")
class CaseManagementNoteHistoryAuditUnitTest extends CarlosUnitTestBase {
    private static final String NOTE_TEXT = "Jane Roe reports chest pain";

    private ChartNoteHistoryController action;
    private MockHttpServletRequest request;
    private CaseManagementNote note;
    private LoggedInInfo user;
    private CaseManagementManager manager;
    private SecurityInfoManager security;
    private MockHttpServletResponse response;

    @BeforeEach
    void prepare() throws Exception {
        request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.7");
        request.getSession().setAttribute("userrole", "doctor");
        request.setParameter("demographicNo", "101");
        request.setParameter("noteId", "501");
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4249");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);

        note = new CaseManagementNote();
        note.setId(501L);
        note.setNote(NOTE_TEXT);
        note.setDemographic_no("101");
        note.setHistory("earlier revision");
        manager = mock(CaseManagementManager.class);
        when(manager.getNote("501")).thenReturn(note);
        when(manager.getHistory("501")).thenReturn(java.util.List.of(note));
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        when(manager.filterNotes(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyCollection(), org.mockito.ArgumentMatchers.any())).thenAnswer(call ->
                new java.util.ArrayList<>(call.<java.util.Collection<CaseManagementNote>>getArgument(2)));
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(user), anyString(), eq("r"), eq("101"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        response = new MockHttpServletResponse();
        allowTheAddress(security);
        action = newController(ChartNoteHistoryController.class, manager, security);
    }

    private String open(String address) throws Exception {
        response = ChartNoteHistoryPages.open(address, request, security, action);
        return response.getForwardedUrl();
    }

    @Test
    void shouldAuditReadAgainstNotePatient_withoutNoteTextInData() throws Exception {
        note.setUuid("0b4c6f6e-7f1d-4c58-9a0e-2f1f5f2a9d11");

        assertThat(open(CLASSIC_HISTORY)).isEqualTo(CLASSIC_PAGE);

        // The patient in the demographic slot; the data slot describes the revision read and is
        // never empty (the audit-log-chart-note-history check reads it), but carries no note text.
        logActionMock.verify(() -> LogAction.addLog("4249", LogConst.READ, LogConst.CON_CME_NOTE, "501",
                "192.0.2.7", "101", "uuid=0b4c6f6e-7f1d-4c58-9a0e-2f1f5f2a9d11; signed=false; issues=0"));
        logActionMock.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString(),
                anyString(), org.mockito.ArgumentMatchers.argThat((String data) -> data.contains("chest pain")
                        || data.contains("Jane Roe") || data.contains("earlier revision"))), never());
        logActionMock.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString(),
                anyString()), never());
    }

    @Test
    void shouldRefuseHistory_whenRequestNamesAnotherPatient() throws Exception {
        // The requested chart is authorized before loading any note or considering a group link.
        request.setParameter("demographicNo", "999");

        assertThat(open(CLASSIC_HISTORY)).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("history")).isNull();
        assertThat(request.getAttribute("demoName")).isNull();
        assertThat(request.getAttribute("caseNote_history")).isNull();
        verify(security).hasPrivilege(user, "_demographic", "r", "999");
        verify(manager, never()).getNote(anyString());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseHistory_whenPatientContextIsAbsent() throws Exception {
        request.removeParameter("demographicNo");

        assertThat(open(CLASSIC_HISTORY)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("history")).isNull();
        assertThat(request.getAttribute("demoName")).isNull();
        verifyNoInteractions(manager);
        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
        logActionMock.verifyNoInteractions();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0", "-101", "x101"})
    void shouldRefuseHistory_whenNamedPatientIsNotAPatientNumber(String named) throws Exception {
        request.setParameter("demographicNo", named);

        assertThat(open(CLASSIC_HISTORY)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("history")).isNull();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldServeHistory_whenRequestNamesTheOwnerWithLeadingZeros() throws Exception {
        request.setParameter("demographicNo", "0101");

        assertThat(open(CLASSIC_HISTORY)).isEqualTo(CLASSIC_PAGE);
        assertThat(request.getAttribute("history")).isEqualTo("earlier revision");
        verify(security).hasPrivilege(user, "_demographic", "r", "101");
        verify(security).hasPrivilege(user, "_casemgmt.notes", "r", "101");
    }

    @Test
    void shouldRefuseHistory_whenCanonicalOwnerIsLocked() throws Exception {
        request.setParameter("demographicNo", "00101");
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);

        assertThat(open(CLASSIC_HISTORY)).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("history")).isNull();
        assertThat(request.getAttribute("demoName")).isNull();
        verifyNoInteractions(manager);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldShowOnlyTheLinkedRevision_whenRecipientContextHasLeadingZeros() throws Exception {
        request.setParameter("demographicNo", "00999");
        when(security.hasPrivilege(eq(user), anyString(), eq("r"), eq("999"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 999)).thenReturn(true);
        when(manager.isClientInProgramDomain("4249", "999")).thenReturn(true);
        SystemPreferencesDao sysPrefs = createAndRegisterMock(SystemPreferencesDao.class);
        when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        GroupNoteLink link = new GroupNoteLink();
        link.setNoteId(501);
        link.setDemographicNo(999);
        link.setActive(true);
        GroupNoteDao groups = createAndRegisterMock(GroupNoteDao.class);
        when(groups.findLinksByDemographic(999)).thenReturn(java.util.List.of(link));

        assertThat(open(CLASSIC_HISTORY)).isEqualTo(VERSIONS_PAGE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("showStoredNoteHistory")).isEqualTo(false);
        @SuppressWarnings("unchecked")
        java.util.List<CaseManagementNote> revisions =
                (java.util.List<CaseManagementNote>) request.getAttribute("history");
        assertThat(revisions).hasSize(1);
        assertThat(revisions.getFirst().getId()).isEqualTo(501L);
        assertThat(revisions.getFirst().getHistory()).isNull();
        assertThat(revisions.getFirst()).isNotSameAs(note);
        assertThat(note.getHistory()).isEqualTo("earlier revision");
        verify(security).hasPrivilege(user, "_casemgmt.notes", "r", "999");
        verify(security, never()).hasPrivilege(user, "_casemgmt.notes", "r", "101");
        verify(manager).getDemoName("999");
        logActionMock.verify(() -> LogAction.addLogStrict(user, LogConst.READ,
                LogConst.CON_CME_NOTE, "501", "999", null));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldRefuseHistoryWithoutAuditingClinicalRead_whenRequestNamesAnotherPatient() throws Exception {
        request.setParameter("demographicNo", "999");
        note.setDemographic_no("101");
        when(security.hasPrivilege(eq(user), anyString(), eq("r"), eq("999"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 999)).thenReturn(true);
        when(manager.isClientInProgramDomain("4249", "999")).thenReturn(true);
        SystemPreferencesDao sysPrefs = createAndRegisterMock(SystemPreferencesDao.class);
        when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        GroupNoteDao groups = createAndRegisterMock(GroupNoteDao.class);
        when(groups.findLinksByDemographic(999)).thenReturn(java.util.List.of());
        assertThat(open(CLASSIC_HISTORY)).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("history")).isNull();
        verify(manager).getNote("501");
        verify(groups).findLinksByDemographic(999);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseHistory_whenPatientIsOutsideProgramAndReferralDomain() throws Exception {
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(false);
        assertThat(open(CLASSIC_HISTORY)).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("history")).isNull();
        logActionMock.verifyNoInteractions();
    }


    @Test
    void shouldRefuseCumulativeHistory_whenEarlierRevisionsAreHidden() throws Exception {
        ChartProgramContext.remember(request, "7");
        CaseManagementNote old = new CaseManagementNote(); old.setDemographic_no("101");
        when(manager.getHistory("501")).thenReturn(java.util.List.of(old, note));
        when(manager.filterNotes(user, "4249", java.util.List.of(old, note), "7"))
                .thenReturn(java.util.List.of(note));
        assertThat(open(CLASSIC_HISTORY)).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("history")).isNull();
        logActionMock.verifyNoInteractions();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0", "-1", "2147483648", "not-a-patient"})
    void shouldRefuseHistory_whenStoredOwnerIsInvalid(String owner) throws Exception {
        note.setDemographic_no(owner);
        createAndRegisterMock(SystemPreferencesDao.class);
        assertThat(open(CLASSIC_HISTORY)).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("history")).isNull();
        logActionMock.verifyNoInteractions();
    }

}
