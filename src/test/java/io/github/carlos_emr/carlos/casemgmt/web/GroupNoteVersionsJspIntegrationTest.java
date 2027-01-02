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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.context.WebApplicationContext;

/**
 * What the pages say about a group note that was saved again after it was entered in other charts: the question the
 * editor asks before its next save, the notice in a chart with an earlier version, and the group window.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("casemgmt")
class GroupNoteVersionsJspIntegrationTest {
    private static final String CLASSIC_EDITOR = "/WEB-INF/jsp/casemgmt/CaseManagementEntry.jsp";
    private static final String NOTES = "/WEB-INF/jsp/casemgmt/ChartNotesAjax.jsp";
    private static final String GROUP_WINDOW = "/WEB-INF/jsp/casemgmt/groupNoteSelect.jsp";
    private static final String GROUP_SAVED = "/WEB-INF/jsp/casemgmt/groupNoteSelectAction.jsp";
    private static final String PATIENT = "1001";
    private static final String PROVIDER = "999998";
    private static final int OPEN_NOTE = 502;

    private static final CaseManagementNoteLinkDAO NOTE_LINKS = mock(CaseManagementNoteLinkDAO.class);
    private static final EmailManager EMAILS = mock(EmailManager.class);
    private static final DocumentDao DOCUMENTS = mock(DocumentDao.class);
    private static final SystemPreferencesDao PREFERENCES = mock(SystemPreferencesDao.class);
    private static final SecurityInfoManager SECURITY = mock(SecurityInfoManager.class);
    private static final ProgramDao PROGRAMS = mock(ProgramDao.class);
    private static final ChartNoteLinkLoader LINK_LOADER = new ChartNoteLinkLoader(NOTE_LINKS, EMAILS, DOCUMENTS);
    private static final EchartDisplayPreferenceResolver DISPLAY_PREFERENCES = mock(EchartDisplayPreferenceResolver.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static GroupNoteCopies groupNoteCopies;

    @BeforeAll
    static void startServer() throws Exception {
        GroupNoteDao links = mock(GroupNoteDao.class);
        when(links.findLinksOfEveryRevision(OPEN_NOTE)).thenReturn(List.of(
                link(501, 2002), link(OPEN_NOTE, 2002), link(501, 2003), link(501, 2004)));
        when(SECURITY.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(SECURITY.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(SECURITY.isAllowedAccessToPatientRecord(any(), eq(2004))).thenReturn(false);
        CaseManagementManager notes = mock(CaseManagementManager.class);
        when(notes.isClientInProgramDomain(anyString(), anyString())).thenReturn(true);
        groupNoteCopies = new GroupNoteCopies(links, SECURITY, notes, PREFERENCES);
        server = JspRenderServer.builder(directory)
                .jsp(CLASSIC_EDITOR, NOTES, GROUP_WINDOW, GROUP_SAVED)
                .grantRole("doctor", "x", SECURITY)
                .bean(CaseManagementManager.class, notes)
                .bean(GroupNoteDao.class, links)
                .bean(SystemPreferencesDao.class, PREFERENCES)
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(ProgramManager2.class, mock(ProgramManager2.class))
                .bean(ProgramDao.class, PROGRAMS)
                .bean(ChartNoteLinkLoader.class, LINK_LOADER)
                .bean(EchartDisplayPreferenceResolver.class, DISPLAY_PREFERENCES)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void switchGroupNotesOn() {
        groupNotes(true);
    }

    /** Three charts hold the note; this user may write in two of them. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldNameHowManyChartsASaveCanUpdate_inTheChartEditor(boolean enabled) throws Exception {
        groupNotes(enabled);

        Document html = render(NOTES, List.of());

        assertThat(html.getElementById("noteIssues").attr("data-group-note-charts")).isEqualTo(enabled ? "2" : "0");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPutTheQuestionOnTheForm_inTheClassicEditor(boolean enabled) throws Exception {
        groupNotes(enabled);

        Element answer = render(CLASSIC_EDITOR, List.of())
                .selectFirst("form[name=caseManagementEntryForm] input[type=hidden][name=replaceGroupNote]");

        assertThat(answer.val()).isEqualTo("false");
        assertThat(answer.attr("data-group-note-charts")).isEqualTo(enabled ? "2" : "0");
        assertThat(answer.attr("data-question")).startsWith("Other charts that hold this group note: {0}.\n");
    }

    @Test
    void shouldSayThatANewerVersionExists_onlyOnTheOutdatedGroupNote() throws Exception {
        Document html = render(NOTES, List.of(groupNote(601, true), groupNote(602, false)));

        assertThat(html.select(".group-note-newer-version")).hasSize(1);
        assertThat(html.getElementById("n601").select(".group-note-newer-version").text())
                .startsWith("A newer version of this note was saved in the chart it came from.");
    }

    @Test
    void shouldKeepGroupHistoryAndOrderedLinksAndHideUnreadableMailOnRetry() throws Exception {
        NoteDisplayLocal earlier = local(701, "earlier group text");
        earlier.setGroupNote(true);
        earlier.setLocation("2001");
        earlier.setNewerRevision(true);
        earlier.setReadOnly(true);
        List<NoteDisplay> page = List.of(earlier, local(702, "mail text"), local(703, "document text"),
                local(704, "missing mail"), local(705, "encounter text"), local(706, "form text"));
        when(NOTE_LINKS.getLastLinksByNote(List.of(701L, 702L, 703L, 704L, 705L, 706L))).thenReturn(Map.of(
                702L, new CaseManagementNoteLink(CaseManagementNoteLink.EMAIL, 42L, 702L),
                703L, new CaseManagementNoteLink(CaseManagementNoteLink.DOCUMENT, 42L, 703L),
                704L, new CaseManagementNoteLink(CaseManagementNoteLink.EMAIL, 43L, 704L),
                706L, new CaseManagementNoteLink(CaseManagementNoteLink.EFORMDATA, 44L, 706L)));
        when(EMAILS.findReadableEmailLogIds(any(), eq(Set.of(42, 43)))).thenReturn(Set.of(42)).thenReturn(Set.of());
        when(DOCUMENTS.findExistingDocumentNos(Set.of(42))).thenReturn(Set.of(42));

        Document html = render(NOTES, page);
        assertThat(html.select(".note-contents").eachAttr("id"))
                .containsExactly("n701", "n702", "nDOC703", "n705", "nEFORM706");
        assertThat(html.text()).contains("earlier group text", "encounter text", "mail text").doesNotContain("missing mail");
        assertThat(html.select("#n701 .group-note-newer-version")).hasSize(1);
        assertThat(html.select("#edit701, #edit702, #editDOC703, #edit705").eachAttr("id")).containsExactly("edit705");
        assertThat(html.select("#n702 [data-note-action=email]").attr("data-url")).endsWith("logId=42");
        assertThat(html.select("#nDOC703 [data-note-action=document]").attr("data-url")).endsWith("segmentID=42");
        assertThat(html.select("#nEFORM706 [data-note-action=eform]").attr("data-url")).endsWith("fdid=44");

        Document retry = render(NOTES, page);
        assertThat(retry.select(".note-contents").eachAttr("id")).containsExactly("n701", "nDOC703", "n705", "nEFORM706");
        assertThat(retry.html()).doesNotContain("mail text", "missing mail", "logId=42");
    }

    @Test
    void shouldKeepTheNextStaleNoteCollapsedWhenAnEmailIsHidden() throws Exception {
        String preview = "0123456789".repeat(5);
        List<NoteDisplay> page = List.of(local(711, "hidden mail"),
                local(712, preview + " older details", new Date(0)), local(713, preview + " recent details"));
        when(NOTE_LINKS.getLastLinksByNote(List.of(711L, 712L, 713L))).thenReturn(Map.of(
                711L, new CaseManagementNoteLink(CaseManagementNoteLink.EMAIL, 45L, 711L)));
        when(EMAILS.findReadableEmailLogIds(any(), eq(Set.of(45)))).thenReturn(Set.of());

        Document html = render(NOTES, page);

        assertThat(html.select(".note-contents").eachAttr("id")).containsExactly("n712", "n713");
        assertThat(html.getElementById("full712").val()).isEqualTo("false");
        assertThat(html.getElementById("txt712").text()).isEqualTo(preview);
        assertThat(html.getElementById("full713").val()).isEqualTo("true");
        assertThat(html.getElementById("txt713").text()).isEqualTo(preview + " recent details");
    }

    /** A preference can be stored without a value. The chart then shows the notes of one year in full, as without a row. */
    @ParameterizedTest
    @NullAndEmptySource
    void shouldShowTheNotesOfOneYearInFull_whenTheStoredAgeHasNoValue(String age) throws Exception {
        Date lastMonth = Date.from(Instant.now().minus(30, ChronoUnit.DAYS));
        UserProperty stored = new UserProperty();
        stored.setName(UserProperty.STALE_NOTEDATE);
        stored.setValue(age);

        Document html = server.request(NOTES)
                .parameter("from", "casemgmt")
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .parameter("offset", "0")
                .render(request -> {
                    request.setAttribute(UserProperty.STALE_NOTEDATE, stored);
                    openChart(request, NOTES,
                            List.of(local(731, "FAKE old text", new Date(0)), local(732, "FAKE new text", lastMonth)),
                            false, stored);
                })
                .assertOk()
                .document();

        assertThat(html.getElementById("full731").val()).isEqualTo("false");
        assertThat(html.getElementById("full732").val()).isEqualTo("true");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRenderOneProfileNoteOnTheSecondPage_withOrWithoutAnObservationDate(boolean dated) throws Exception {
        Issue history = new Issue();
        history.setCode("MedHistory");
        history.setDescription("FAKE medical history");
        CaseManagementIssue assignment = new CaseManagementIssue();
        assignment.setIssue(history);
        CaseManagementNote note = new CaseManagementNote();
        note.setId(721L);
        note.setDemographic_no(PATIENT);
        note.setProviderNo(PROVIDER);
        note.setNote("FAKE profile text");
        note.setSigned(true);
        note.setRevision("2");
        note.setObservation_date(dated ? new Date() : null);
        NoteDisplayLocal display = new NoteDisplayLocal(null, note, List.of(assignment));

        Document html = renderNextBatch(1, List.of(display));

        assertThat(html.select(".note-contents").eachAttr("id")).containsExactly("n721");
        Element text = html.expectFirst("#nc11 #n721 #txt721");
        assertThat(text.attr("name")).isEqualTo("expandableReadonlyNoteText");
        assertThat(text.text()).isEqualTo("FAKE profile text");
        Element historyLink = html.expectFirst("#n721 [data-note-action=history]");
        assertThat(historyLink.attr("data-note-id")).isEqualTo("721");
        assertThat(historyLink.text()).isEqualTo("2");
        String date = html.expectFirst("#obs721").text();
        if (dated) {
            assertThat(date).isNotBlank().isNotEqualTo("N/A");
        } else {
            assertThat(date).isEqualTo("N/A");
        }
    }

    @Test
    void shouldRenderTheLinkedFormOnItsOwnPage_withoutReopeningTheEditor() throws Exception {
        when(NOTE_LINKS.getLastLinksByNote(List.of(722L))).thenReturn(Map.of(
                722L, new CaseManagementNoteLink(CaseManagementNoteLink.EFORMDATA, 46L, 722L)));

        Document html = renderNextBatch(1, List.of(local(722, "FAKE linked form")));

        assertThat(html.select(".note-contents").eachAttr("id")).containsExactly("nEFORM722");
        assertThat(html.expectFirst("#nc11 #txtEFORM722").text()).isEqualTo("FAKE linked form");
        assertThat(html.expectFirst("#nEFORM722 [data-note-action=eform]").attr("data-url"))
                .endsWith("/eform/efmshowform_data?fdid=46");
    }

    @Test
    void shouldFinishTheBatch_whenTheNextPageIsEmpty() throws Exception {
        Document html = renderNextBatch(2, List.of());

        assertThat(html.select(".note, .note-contents")).isEmpty();
    }

    /** The controller supplies the selected slice and marks a subsequent page with moreNotes. */
    private static Document renderNextBatch(int offset, List<NoteDisplay> selected) throws Exception {
        var response = server.request(NOTES)
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .parameter("offset", String.valueOf(offset))
                .parameter("numToReturn", "1")
                .render(request -> {
                    request.setAttribute("moreNotes", true);
                    openChart(request, NOTES, selected, true, null);
                }).assertOk();

        assertThat(response.body().stripTrailing()).endsWith("<!--carlos-note-batch-end-->");
        Document html = response.document();
        assertThat(html.select("[data-note-batch]")).hasSize(1);
        Element batch = html.expectFirst("[data-note-batch]");
        assertThat(batch.attr("data-offset")).isEqualTo(String.valueOf(offset));
        assertThat(batch.attr("data-size")).isEqualTo(String.valueOf(selected.size()));
        assertThat(batch.attr("data-max-id")).isEqualTo(selected.isEmpty() ? "0" : "11");
        assertThat(batch.attr("data-initial")).isEqualTo("false");
        assertThat(batch.attr("data-found")).isEqualTo("false");
        assertThat(html.select("textarea[name=caseNote_note], #noteIssues, [role=alert]")).isEmpty();
        return html;
    }

    private static NoteDisplayLocal local(long id, String text) {
        return local(id, text, new Date());
    }

    private static NoteDisplayLocal local(long id, String text, Date observed) {
        CaseManagementNote note = new CaseManagementNote();
        note.setId(id);
        note.setNote(text);
        note.setProviderNo(PROVIDER);
        note.setObservation_date(observed);
        note.setEncounter_type("");
        note.setSigned(true);
        note.setUuid("synthetic-" + id);
        return new NoteDisplayLocal(null, note, List.of());
    }

    @Test
    void shouldTellToSignFirstAndMarkEarlierVersions_inTheGroupWindow() throws Exception {
        Document html = server.request(GROUP_WINDOW).parameter("demographicNo", PATIENT).render(request -> {
            signIn(request);
            request.setAttribute("groupNoteMembers", List.of());
            request.setAttribute("groupNoteCurrentMembers", List.of(
                    new GroupNoteMember("2002", "FAKE-CURRENT, One", false, false),
                    new GroupNoteMember("2003", "FAKE-EARLIER, Two", false, true)));
            request.setAttribute("groupNotePatient", PATIENT);
            request.setAttribute("groupNoteProgram", "7");
            request.setAttribute("groupNoteId", String.valueOf(OPEN_NOTE));
        }).assertOk().document();

        assertThat(html.text()).contains("Later changes and a later signature are not carried over by themselves",
                "sign the note first", "FAKE-EARLIER, Two (earlier version)");
        assertThat(html.text()).doesNotContain("FAKE-CURRENT, One (");
    }

    @Test
    void shouldEncodeTheSavedSelection_forTheChartWindow() throws Exception {
        String hostile = "1');</script><b id=injected>FAKE</b>";
        Document html = server.request(GROUP_SAVED).parameter("groupNoteId", hostile).parameter("groupNoteCharts", hostile)
                .render(GroupNoteVersionsJspIntegrationTest::signIn).assertOk().document();

        assertThat(html.getElementById("injected")).isNull();
        assertThat(html.body().attr("data-group-note-id")).isEqualTo(hostile);
        assertThat(html.body().attr("data-group-note-charts")).isEqualTo(hostile);
        assertThat(html.select("script[src*='/js/casemgmt/groupNoteSelectAction.js']")).hasSize(1);
    }

    private static void groupNotes(boolean enabled) {
        when(PREFERENCES.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(enabled);
    }

    private static Document render(String page, List<NoteDisplay> shown) throws Exception {
        return server.request(page)
                .parameter("from", "casemgmt")
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .parameter("offset", "0")
                .render(request -> openChart(request, page, shown, false, null))
                .assertOk()
                .document();
    }

    /** The session and request state the chart's controllers leave for both pages, with a stored note open. */
    private static void openChart(HttpServletRequest request, String page, List<NoteDisplay> shown,
            boolean moreNotes, UserProperty staleDate) {
        signIn(request);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider(PROVIDER));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        ChartProgramContext.remember(request, "7");
        CaseManagementNote open = new CaseManagementNote();
        open.setId((long) OPEN_NOTE);
        open.setDemographic_no(PATIENT);
        open.setNote("FAKE group visit");
        CaseManagementEntryFormBean form = new CaseManagementEntryFormBean();
        form.setCaseNote(open);
        form.setIssueCheckList(new ArrayList<>());
        request.getSession().setAttribute(ChartProgramContext.formKey(request, PATIENT), form);
        request.setAttribute("notesToDisplay", new ArrayList<>(shown));
        request.setAttribute("change_flag", "false");
        request.setAttribute("from", "casemgmt");
        request.setAttribute("demoName", "FAKE, Patient");
        request.setAttribute("newNote", "false");
        request.setAttribute("noteId", String.valueOf(OPEN_NOTE));
        WebApplicationContext web = mock(WebApplicationContext.class);
        when(web.getBean(CaseManagementManager.class)).thenReturn(mock(CaseManagementManager.class));
        request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, web);
        if (CLASSIC_EDITOR.equals(page)) {
            SelectedRoleAccess selectedRoles = mock(SelectedRoleAccess.class);
            when(selectedRoles.allows(any(), eq("doctor"), any(), eq("_casemgmt.notes"),
                    eq(SecurityInfoManager.UPDATE))).thenReturn(true);
            request.setAttribute("page", CaseManagementEntryViewModel.assemble(request, login, selectedRoles, groupNoteCopies));
        } else {
            request.setAttribute("page", ChartNotesAjaxViewModel.assemble(
                    request, login, PATIENT, shown, moreNotes,
                    staleDate, null, PREFERENCES, PROGRAMS, LINK_LOADER, DISPLAY_PREFERENCES, groupNoteCopies));
        }
    }

    private static void signIn(HttpServletRequest request) {
        HttpSession session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", PROVIDER);
    }

    private static NoteDisplay groupNote(int id, boolean newerRevision) {
        NoteDisplay note = mock(NoteDisplay.class);
        when(note.getNoteId()).thenReturn(id);
        when(note.getNote()).thenReturn("FAKE group text");
        when(note.getProviderNo()).thenReturn(PROVIDER);
        when(note.getObservationDate()).thenReturn(new Date());
        when(note.getEncounterType()).thenReturn("");
        when(note.isSigned()).thenReturn(true);
        when(note.isReadOnly()).thenReturn(true);
        when(note.isGroupNote()).thenReturn(true);
        when(note.getLocation()).thenReturn("2001");
        when(note.hasNewerRevision()).thenReturn(newerRevision);
        return note;
    }

    private static GroupNoteLink link(int noteId, int patient) {
        GroupNoteLink link = new GroupNoteLink();
        link.setNoteId(noteId);
        link.setDemographicNo(patient);
        link.setActive(true);
        return link;
    }
}
