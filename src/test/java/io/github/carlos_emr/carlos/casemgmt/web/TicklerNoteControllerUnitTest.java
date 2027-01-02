/* SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Who gets to read the note of a tickler, at the address of the dialog. */
@Tag("unit")
@Tag("security")
@Tag("casemgmt")
class TicklerNoteControllerUnitTest extends CarlosUnitTestBase {
    private static final String NOTE = "/CaseManagementEntryTicklerNote";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final CaseManagementManager manager = mock(CaseManagementManager.class);
    private final CaseManagementNoteDAO notes = mock(CaseManagementNoteDAO.class);
    private final CaseManagementNoteLinkDAO links = mock(CaseManagementNoteLinkDAO.class);
    private final TicklerManager ticklers = mock(TicklerManager.class);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", NOTE);
    private MockHttpServletResponse response;

    @BeforeEach
    void openOwnChart() {
        when(login.getLoggedInProviderNo()).thenReturn("4249");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.setParameter("demographicNo", "101");
        ChartProgramContext.remember(request, "11");
        when(security.hasPrivilege(login, "_demographic", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_tickler", "r", null)).thenReturn(true);
        for (String object : List.of("_tickler", "_eChart", "_casemgmt.notes")) {
            when(security.hasPrivilege(login, object, "r", "101")).thenReturn(true);
        }
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(true);
    }

    private void tickler(int patient) {
        request.setParameter("ticklerNo", "17");
        when(ticklers.getTicklerDemographicNo(login, 17)).thenReturn(patient);
    }

    private MockHttpServletResponse open() throws Exception {
        request.setContextPath(PageServletFixture.CONTEXT_PATH);
        request.setServletPath(NOTE);
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + NOTE);
        TicklerNoteController controller = newController(TicklerNoteController.class, security, manager, notes, links, ticklers);
        try (PageServletFixture pages = PageServletFixture.with(security, TicklerNoteController.class, () -> controller)) {
            response = pages.send(request);
        }
        return response;
    }

    @Test
    void shouldAnswerWithWhatTheDialogShows_forTheNoteOfTheTickler() throws Exception {
        tickler(101);
        var link = new CaseManagementNoteLink();
        link.setNoteId(77L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(link);
        var note = mock(CaseManagementNote.class);
        when(note.getId()).thenReturn(77L);
        when(note.getDemographic_no()).thenReturn("101");
        when(note.getNote()).thenReturn("FAKE \"quoted\" <b> café 中文");
        when(note.getRevision()).thenReturn("3");
        when(note.getProviderName()).thenReturn("FAKE-Author");
        when(note.getObservation_date()).thenReturn(Date.from(Instant.parse("2026-02-03T12:00:00Z")));
        when(notes.getNote(77L)).thenReturn(note);
        when(manager.filterNotes(login, "4249", List.of(note), "11")).thenReturn(List.of(note));

        assertThat(open().getStatus()).isEqualTo(200);

        assertThat(response.getContentType()).startsWith("application/json");
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(json.properties().stream().map(java.util.Map.Entry::getKey).toList())
                .containsExactlyInAnyOrder("noteId", "note", "revision", "obsDate", "editor");
        assertThat(json.get("noteId").asText()).isEqualTo("77");
        assertThat(json.get("note").asText()).isEqualTo("FAKE \"quoted\" <b> café 中文");
        assertThat(json.get("revision").asText()).isEqualTo("3");
        assertThat(json.get("editor").asText()).isEqualTo("FAKE-Author");
        assertThat(json.get("obsDate").asText()).matches("2026-02-0[34] \\d\\d:\\d\\d");
    }

    @Test
    void shouldRefuseBeforeTheTicklerIsLookedUp_whenTheRoleMayNotReadDemographics() throws Exception {
        tickler(101);
        when(security.hasPrivilege(login, "_demographic", "r", null)).thenReturn(false);
        assertThat(open().getStatus()).isEqualTo(403);
        verifyNoInteractions(ticklers, links, notes);
    }

    @Test
    void shouldRefuseTicklerReadBeforeLoadingLinks_whenPatientRecordAccessIsDenied() throws Exception {
        tickler(101);
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);
        assertThat(open().getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).isEmpty();
        verifyNoInteractions(links, notes);
    }

    @Test
    void shouldRefuseTicklerRead_whenItsStoredLinkPointsToAnotherPatientsNote() throws Exception {
        tickler(101);
        var link = new CaseManagementNoteLink();
        link.setNoteId(77L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(link);
        var foreign = new CaseManagementNote();
        foreign.setDemographic_no("202");
        foreign.setNote("Foreign private note");
        when(notes.getNote(77L)).thenReturn(foreign);
        assertThat(open().getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).doesNotContain("Foreign private note");
    }

    @Test
    void shouldRefuseTicklerRead_whenItsLinkedNoteIsHiddenByTheChartProgram() throws Exception {
        tickler(101);
        var link = new CaseManagementNoteLink();
        link.setNoteId(77L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(link);
        var hidden = new CaseManagementNote();
        hidden.setDemographic_no("101");
        hidden.setNote("Hidden clinical note");
        when(notes.getNote(77L)).thenReturn(hidden);
        assertThat(open().getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @Test
    void shouldReadTheTicklerNoteInTheCapturedProgram_whenTheRequestOnlyNamesTheTickler() throws Exception {
        tickler(101);
        request.removeParameter("demographicNo");
        request.removeAttribute(ChartProgramContext.class.getName() + ".requestContext");
        var link = new CaseManagementNoteLink();
        link.setNoteId(77L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(link);
        var note = new CaseManagementNote();
        note.setId(77L);
        note.setDemographic_no("101");
        note.setProgram_no("11");
        note.setNote("Visible tickler note");
        when(notes.getNote(77L)).thenReturn(note);
        when(manager.filterNotes(login, "4249", List.of(note), "11")).thenReturn(List.of(note));

        assertThat(open().getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("Visible tickler note");
    }

    @Test
    void shouldRejectTheTicklerRead_whenTheSuppliedProgramTokenNamesAnotherPatient() throws Exception {
        tickler(101);
        var link = new CaseManagementNoteLink();
        link.setNoteId(77L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(link);
        request.removeAttribute(ChartProgramContext.class.getName() + ".requestContext");
        request.setParameter("demographicNo", "202");
        ChartProgramContext.remember(request, "22");
        request.removeParameter("demographicNo");

        assertThat(open().getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "bad", "2147483648"})
    void shouldRefuseTicklerReadBeforeLookup_whenTicklerIdentityIsMalformed(String raw) throws Exception {
        request.setParameter("ticklerNo", raw);
        assertThat(open().getStatus()).isEqualTo(400);
        verifyNoInteractions(ticklers, notes);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void shouldKeepMissingTicklerStatus_whenNoPatientIsStored(Integer patient) throws Exception {
        request.setParameter("ticklerNo", "17");
        when(ticklers.getTicklerDemographicNo(login, 17)).thenReturn(patient);
        assertThat(open().getStatus()).isEqualTo(404);
        verify(ticklers).getTicklerDemographicNo(login, 17);
        verifyNoMoreInteractions(ticklers);
        verifyNoInteractions(notes);
    }

    @Test
    void shouldRefuseScalarTicklerLookupBeforeDisclosure_whenTicklerReadIsDenied() throws Exception {
        request.setParameter("ticklerNo", "17");
        when(security.hasPrivilege(login, "_tickler", "r", null)).thenReturn(false);
        assertThat(open().getStatus()).isEqualTo(403);
        verifyNoInteractions(ticklers, notes);
    }

    @Test
    void shouldDeriveReadScopeFromStoredTickler_whenNoPatientParameterIsPresent() throws Exception {
        tickler(101);
        request.removeParameter("demographicNo");
        assertThat(open().getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{}");
        verify(security).isAllowedAccessToPatientRecord(login, 101);
        verify(ticklers).getTicklerDemographicNo(login, 17);
        verifyNoMoreInteractions(ticklers);
        verify(links).getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L);
        verifyNoInteractions(notes);
    }
}
