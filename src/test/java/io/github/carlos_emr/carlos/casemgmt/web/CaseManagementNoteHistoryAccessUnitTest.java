/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.List;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.casemgmt.web.ChartNoteHistoryPages.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Exercises history authorization before the action exposes clinical text to its JSP. */
@Tag("unit")
@Tag("security")
class CaseManagementNoteHistoryAccessUnitTest extends CarlosUnitTestBase {
    private ChartNoteHistoryController action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CaseManagementManager manager;
    private SecurityInfoManager security;
    private LoggedInInfo user;
    private CaseManagementNote note;

    @BeforeEach
    void prepare() throws Exception {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.getSession().setAttribute("userrole", "doctor");
        request.setParameter("demographicNo", "101");
        request.setParameter("noteId", "501");
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4249");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        manager = mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        when(manager.filterNotes(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyCollection(), org.mockito.ArgumentMatchers.any())).thenAnswer(call ->
                new java.util.ArrayList<>(call.<java.util.Collection<CaseManagementNote>>getArgument(2)));
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(user), anyString(), eq("r"), eq("101"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        note = new CaseManagementNote();
        note.setDemographic_no("101");
        when(manager.getNote("501")).thenReturn(note);
        when(manager.getHistory("501")).thenReturn(List.of(note));
        allowTheAddress(security);
        action = newController(ChartNoteHistoryController.class, manager, security);
    }

    private String open(String address) throws Exception {
        response = ChartNoteHistoryPages.open(address, request, security, action);
        return response.getForwardedUrl();
    }

    private void assertRefused() throws Exception {
        assertRefused(403);
    }

    private void assertRefused(int status) throws Exception {
        assertThat(open(NOTE_HISTORY)).isNull();
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(request.getAttribute("history")).isNull();
        assertThat(request.getAttribute("showStoredNoteHistory")).isNull();
        assertThat(request.getAttribute("demoName")).isNull();
    }

    @Test
    void shouldAuditOnlyThePatientAndNoteIdentity_whenRevisionHistoryIsRead() throws Exception {
        assertThat(open(NOTE_HISTORY)).isEqualTo(VERSIONS_PAGE);
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(user,
                "read", "CME note", "501", "101", null));
    }

    @Test
    void shouldAuditTheNumberOfTheShownNote_whenItIsSentWithLeadingZeros() throws Exception {
        request.setParameter("noteId", "00501");

        assertThat(open(NOTE_HISTORY)).isEqualTo(VERSIONS_PAGE);

        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(user,
                "read", "CME note", "501", "101", null));
    }

    @Test
    void shouldWithholdClinicalHistory_whenAuditPersistenceFails() throws Exception {
        RuntimeException failure = new IllegalStateException("audit unavailable");
        logActionMock.when(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(user,
                "read", "CME note", "501", "101", null)).thenThrow(failure);
        assertThat(open(NOTE_HISTORY)).isEqualTo(ERROR_PAGE);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(request.getAttribute("history")).isNull();
        assertThat(request.getAttribute("demoName")).isNull();
    }

    @Test
    void shouldNotAuditARevisionRead_whenPatientReadIsRefused() throws Exception {
        when(security.hasPrivilege(user, "_demographic", "r", "101")).thenReturn(false);
        assertRefused();
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"_demographic", "_eChart", "_casemgmt.notes"})
    void shouldRefuseHistory_whenPatientReadPrivilegeIsDenied(String object) throws Exception {
        when(security.hasPrivilege(user, object, "r", "101")).thenReturn(false);
        assertRefused();
        verifyNoInteractions(manager);
    }

    @Test
    void shouldRefuseHistory_whenPatientIsOutsideDomainAndHasNoReferral() throws Exception {
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(false);
        assertRefused();
        verify(manager, never()).getNote(anyString());
        verify(manager, never()).getHistory(anyString());
    }


    @Test
    void shouldRefuseHistory_whenSelectedNoteBelongsToAnotherPatient() throws Exception {
        note.setDemographic_no("102");
        assertRefused();
        verify(manager, never()).getHistory(anyString());
    }

    @Test
    void shouldRefuseHistory_whenSelectedNoteDoesNotExist() throws Exception {
        when(manager.getNote("501")).thenReturn(null);
        assertRefused();
        verify(manager, never()).getHistory(anyString());
    }

    @Test
    void shouldRefuseHistory_whenUuidGroupContainsAnotherPatient() throws Exception {
        CaseManagementNote other = new CaseManagementNote();
        other.setDemographic_no("102");
        when(manager.getHistory("501")).thenReturn(List.of(note, other));
        assertRefused();
    }

    @Test
    void shouldRefuseCumulativeHistory_whenProgramOrFacilityFilterHidesARow() throws Exception {
        io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.remember(request, "7");
        when(manager.filterNotes(user, "4249", List.of(note), "7")).thenReturn(List.of());
        assertRefused();
        verify(manager).filterNotes(user, "4249", List.of(note), "7");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "7"})
    void shouldRenderHistory_whenPatientAndChartFiltersAllowIt(String program) throws Exception {
        io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.remember(request, program);
        when(manager.filterNotes(user, "4249", List.of(note), "7")).thenReturn(List.of(note));
        assertThat(open(NOTE_HISTORY)).isEqualTo(VERSIONS_PAGE);
        assertThat(request.getAttribute("history")).isEqualTo(List.of(note));
        assertThat(request.getAttribute("showStoredNoteHistory")).isEqualTo(true);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(security).hasPrivilege(user, "_demographic", "r", "101");
        verify(security).hasPrivilege(user, "_casemgmt.notes", "r", "101");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "0", "-1", "undefined", "999999999999999999999"})
    void shouldRefuseHistory_whenNoteIdentifierIsInvalid(String id) throws Exception {
        if (id == null) request.removeParameter("noteId");
        else request.setParameter("noteId", id);
        assertRefused(400);
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "undefined", "2147483648", "999999999999999999999"})
    void shouldRefuseHistory_whenPatientIdentifierIsInvalid(String id) throws Exception {
        request.setParameter("demographicNo", id);
        assertRefused(400);
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"module", "record lock", "another patient", "missing note", "hidden revision", "empty history"})
    void shouldRefuseLegacyHistoryBeforeRenderingClinicalText_whenItsReadBoundaryFails(String boundary) throws Exception {
        switch (boundary) {
            case "module" -> when(security.hasPrivilege(user, "_casemgmt.notes", "r", "101")).thenReturn(false);
            case "record lock" -> when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
            case "another patient" -> note.setDemographic_no("102");
            case "missing note" -> when(manager.getNote("501")).thenReturn(null);
            case "hidden revision" -> {
                io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.remember(request, "7");
                when(manager.filterNotes(user, "4249", List.of(note), "7")).thenReturn(List.of());
            }
            case "empty history" -> when(manager.getHistory("501")).thenReturn(List.of());
            default -> throw new IllegalArgumentException("Unknown boundary");
        }

        assertThat(open(CLASSIC_HISTORY)).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("history")).isNull();
        assertThat(request.getAttribute("demoName")).isNull();
        logActionMock.verifyNoInteractions();
    }

    private void prepareIssueHistory() {
        request.setParameter("issueIds", "73");
        note.setId(501L);
        note.setUuid("owned-issue-history-chain");
        note.setNote("Owned issue history café 患者");
        note.setProgram_no("8");
        note.setUpdate_date(new java.util.Date(1000));
        when(manager.getIssueHistory("73", "101")).thenReturn(List.of(note));
        when(manager.getMostRecentNote(note.getUuid())).thenReturn(note);
        Issue issue = new Issue();
        issue.setDescription("Owned issue");
        when(manager.getIssue("73")).thenReturn(issue);
        when(manager.getDemoName("101")).thenReturn("Owned patient");
    }

    @ParameterizedTest
    @ValueSource(strings = {"_demographic", "_eChart", "_casemgmt.notes", "record", "domain"})
    void shouldRefuseIssueHistory_beforeAnyClinicalLookupWhenPatientReadAccessIsMissing(String boundary) throws Exception {
        prepareIssueHistory();
        if ("record".equals(boundary)) when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
        else if ("domain".equals(boundary)) when(manager.isClientInProgramDomain("4249", "101")).thenReturn(false);
        else when(security.hasPrivilege(user, boundary, "r", "101")).thenReturn(false);
        clearInvocations(manager);

        assertThat(open(ISSUE_HISTORY)).isNull();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("history")).isNull();
        assertThat(request.getAttribute("demoName")).isNull();
        verify(manager, never()).getIssueHistory(anyString(), anyString());
        verify(manager, never()).getMostRecentNote(anyString());
        verify(manager, never()).getIssue(anyString());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseIssueHistoryWithoutPublishingAnyRow_whenCapturedProgramHidesARequestedNote() throws Exception {
        prepareIssueHistory();
        ChartProgramContext.remember(request, "7");
        request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
        MockHttpServletRequest later = new MockHttpServletRequest();
        later.setSession(request.getSession());
        later.setParameter("demographicNo", "101");
        ChartProgramContext.remember(later, "9");
        when(manager.filterNotes(user, "4249", List.of(note), "7")).thenReturn(List.of());

        assertThat(open(ISSUE_HISTORY)).isNull();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("history")).isNull();
        assertThat(request.getAttribute("demoName")).isNull();
        verify(manager).filterNotes(user, "4249", List.of(note), "7");
        verify(manager, never()).getMostRecentNote(anyString());
        assertThat(note.getNote()).isEqualTo("Owned issue history café 患者");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"0", "7"})
    void shouldPreserveAuthorizedIssueHistory_whenLegacyOrCapturedProgramCanReadTheCrossProgramNote(String program)
            throws Exception {
        prepareIssueHistory();
        if ("0".equals(program)) {
            // A genuine programless chart entry, rather than a configured reader selecting zero.
            EctProgram programs = mock(EctProgram.class);
            EctProgramManager available = mock(EctProgramManager.class);
            when(programs.getProgram("4249")).thenReturn("0");
            when(programs.getEctProgramManager()).thenReturn(available);
            when(available.getProgramBeans("4249", null)).thenReturn(List.of());
            ChartProgramContext.initialize(request, programs, "4249");
            request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
        } else if (program != null) {
            ChartProgramContext.remember(request, program);
        }
        if ("7".equals(program)) when(manager.filterNotes(user, "4249", List.of(note), "7")).thenReturn(List.of(note));

        assertThat(open(ISSUE_HISTORY)).isEqualTo(VERSIONS_PAGE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("history")).isEqualTo(List.of(note));
        assertThat(request.getAttribute("demoName")).isEqualTo("Owned patient");
        assertThat(note.getDemographic_no()).isEqualTo("101");
        assertThat(note.getProgram_no()).isEqualTo("8");
        verify(manager).filterNotes(user, "4249", List.of(note), program);
    }
}
