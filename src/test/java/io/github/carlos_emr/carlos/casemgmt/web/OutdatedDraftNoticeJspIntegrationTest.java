/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders the text of a draft that can no longer be saved, as {@code CaseManagementEntryController.edit()}
 * hands it to the chart's note panel and to the classic note editor.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("casemgmt")
class OutdatedDraftNoticeJspIntegrationTest {
    private static final String CLASSIC_EDITOR = "/WEB-INF/jsp/casemgmt/CaseManagementEntry.jsp";
    private static final String CHART_NOTES = "/WEB-INF/jsp/casemgmt/ChartNotes.jsp";
    private static final String PATIENT = "1001";
    private static final String PROVIDER = "999998";
    private static final String PAGE = "6f0c7e1a-1111-4222-8333-00000000000a";
    private static final String DRAFT = "FAKE typed text\n</textarea><b id=injected>FAKE</b> & co";

    private static final DemographicManager DEMOGRAPHICS = mock(DemographicManager.class);
    private static final ProgramManager2 PROGRAMS = mock(ProgramManager2.class);
    private static final EchartDisplayPreferenceResolver PREFERENCES = mock(EchartDisplayPreferenceResolver.class);
    private static final SystemPreferencesDao SYSTEM_PREFERENCES = mock(SystemPreferencesDao.class);
    private static final EchartCalculatorResolver CALCULATORS = new EchartCalculatorResolver(SYSTEM_PREFERENCES);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        when(PREFERENCES.resolve(PROVIDER)).thenReturn(EchartDisplayPreferences.defaults());
        server = JspRenderServer.builder(directory)
                .jsp(CLASSIC_EDITOR, CHART_NOTES)
                .grantRole("doctor", "x")
                .bean(DemographicManager.class, DEMOGRAPHICS)
                .bean(ProgramManager2.class, PROGRAMS)
                .bean(EchartDisplayPreferenceResolver.class, PREFERENCES)
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                .bean(EchartCalculatorResolver.class, CALCULATORS)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldOfferTheTextForCopyingAndDiscarding_inTheChart() throws Exception {
        Document html = render(CHART_NOTES, true);

        Element notice = assertTextShown(html);
        Element discard = notice.selectFirst("button[data-note-action=discardDraft]");
        assertThat(discard.attr("type")).isEqualTo("button");
        assertThat(discard.attr("data-draft-id")).isEqualTo("42");
        assertThat(discard.text()).isEqualTo("Discard this text");
        assertThat(discard.attr("data-confirm")).startsWith("Discard this unsaved text?");
        assertThat(discard.attr("data-failed")).startsWith("The text could not be discarded");
        // The open note has no draft of its own yet: Exit must not name the outdated one.
        assertThat(html.selectFirst("form[name=caseManagementEntryForm] input[name=encounterDraftId]").val()).isEmpty();
        assertThat(html.select("button[data-note-action=collapse]")).as("the whole panel rendered").hasSize(1);
    }

    /** The classic editor does not load the chart's click handler, so it only shows the text. */
    @Test
    void shouldOfferTheTextForCopyingOnly_inTheClassicEditor() throws Exception {
        Element notice = assertTextShown(render(CLASSIC_EDITOR, true));

        assertThat(notice.select("button")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {CHART_NOTES, CLASSIC_EDITOR})
    void shouldShowNoNotice_withoutAnOutdatedDraft(String page) throws Exception {
        Document html = render(page, false);

        assertThat(html.select("form[name=caseManagementEntryForm]")).hasSize(1);
        assertThat(html.select("[data-outdated-draft], [data-note-action=discardDraft]")).isEmpty();
    }

    /** The page names its editor when it autosaves and when it closes; the server knows it by that name. */
    @Test
    void shouldNameTheEditorTheServerKeeps_inTheChart() throws Exception {
        Document html = render(CHART_NOTES, false);

        assertThat(html.select("form[name=caseManagementEntryForm] input[name=encounterDraftEditor]"))
                .extracting(Element::val).containsExactly(PAGE);
        assertThat(html.select("form[name=caseManagementEntryForm] input[name=releaseEditor]"))
                .extracting(Element::val).containsExactly("false");
    }

    /** Without it, a second click on Sign & Save cannot be recognized and reads that the note was not saved. */
    @ParameterizedTest
    @ValueSource(strings = {CHART_NOTES, CLASSIC_EDITOR})
    void shouldPostTheTokenOfThisPatientsForm_inEveryNoteEditor(String page) throws Exception {
        AtomicReference<HttpSession> session = new AtomicReference<>();
        Document html = server.request(page)
                .parameter("from", "casemgmt")
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .render(request -> {
                    openChart(request, page, false);
                    session.set(request.getSession());
                })
                .assertOk()
                .document();

        var fields = html.select("form[name=caseManagementEntryForm] input[type=hidden][name="
                + FormSubmissionGuard.PARAMETER + "]");
        assertThat(fields).hasSize(1);
        assertThat(FormSubmissionGuard.attempt(session.get(), fields.first().val(),
                FormSubmissionGuard.Scope.CHART_NOTE_EXIT, PATIENT, 0).verdict())
                .isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
    }

    private static Element assertTextShown(Document html) {
        assertThat(html.select("[data-outdated-draft]")).hasSize(1);
        Element notice = html.selectFirst("[data-outdated-draft]");
        assertThat(notice.closest("form")).as("the text is never posted with the note").isNull();
        assertThat(notice.text()).contains("Unsaved text for an older version of a note", "can no longer be saved there");
        Element text = notice.selectFirst("textarea");
        assertThat(text.val()).isEqualTo(DRAFT);
        assertThat(text.hasAttr("readonly")).isTrue();
        assertThat(text.hasAttr("name")).isFalse();
        assertThat(html.getElementById("injected")).isNull();
        return notice;
    }

    private static Document render(String page, boolean outdatedDraft) throws Exception {
        return server.request(page)
                .parameter("from", "casemgmt")
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .render(request -> openChart(request, page, outdatedDraft))
                .assertOk()
                .document();
    }

    /** The session and request state CaseManagementEntryController.edit() leaves for both pages. */
    private static void openChart(HttpServletRequest request, String page, boolean outdatedDraft) {
        HttpSession session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", PROVIDER);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider(PROVIDER));
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        CaseManagementEntryFormBean form = new CaseManagementEntryFormBean();
        form.setIssueCheckList(new ArrayList<>());
        form.setPageId(PAGE);
        session.setAttribute("caseManagementEntryForm" + PATIENT, form);
        request.setAttribute("change_flag", "false");
        request.setAttribute("from", "casemgmt");
        request.setAttribute("demoName", "FAKE, Patient");
        request.setAttribute("newNote", "false");
        request.setAttribute("noteId", "502");
        if (outdatedDraft) {
            request.setAttribute("outdatedDraftId", 42);
            request.setAttribute("outdatedDraftText", DRAFT);
        }
        WebApplicationContext web = mock(WebApplicationContext.class);
        when(web.getBean(CaseManagementManager.class)).thenReturn(mock(CaseManagementManager.class));
        request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, web);
        if (CLASSIC_EDITOR.equals(page)) {
            SelectedRoleAccess selectedRoles = mock(SelectedRoleAccess.class);
            when(selectedRoles.allows(any(), eq("doctor"), any(), eq("_casemgmt.notes"),
                    eq(SecurityInfoManager.UPDATE))).thenReturn(true);
            request.setAttribute("page", CaseManagementEntryViewModel.assemble(request, login, selectedRoles, null));
        } else {
            ChartNotesPatient patient = new ChartNotesPatient(Integer.parseInt(PATIENT), null, null);
            request.setAttribute("page", ChartNotesViewModel.assemble(
                    request, login, PATIENT, patient,
                    DEMOGRAPHICS, PROGRAMS, CALCULATORS, PREFERENCES, SYSTEM_PREFERENCES));
        }
    }
}
