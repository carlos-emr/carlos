/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementSearchBean;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionCriteria;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionResult;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Exercises the filter handoff through the real note-list action and selection criteria. The
 * handoff and the filters remembered for the chart print belong to one patient's chart (issue
 * #4673): another chart's note list neither consumes nor applies them, and a note list that names
 * no patient is refused instead of being served for the chart opened last.
 *
 * @since 2026-10-14
 */
@Tag("unit")
class CaseManagementViewFilterUnitTest extends CarlosUnitTestBase {
    private CaseManagementViewController action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private NoteService noteService;
    private LoggedInInfo user;

    @BeforeEach
    void prepare() {
        action = mock(CaseManagementViewController.class, CALLS_REAL_METHODS);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        action.request = request;
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        action.securityInfoManager = security;
        action.response = response;
        request.setParameter("demographicNo", "101");
        request.getSession().setAttribute("userrole", "doctor");
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4249");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        CaseManagementManager manager = mock(CaseManagementManager.class);
        action.caseManagementMgr = manager;
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        noteService = mock(NoteService.class);
        ReflectionTestUtils.setField(action, "noteService", noteService);
        when(noteService.findNotes(eq(user), any(NoteSelectionCriteria.class))).thenReturn(new NoteSelectionResult());
    }

    @Test
    @ResourceLock(Resources.LOCALE)
    void shouldKeepIssueFilterCodeTypeStable_whenServerUsesTurkishLocale() {
        var dao = mock(IssueDAO.class);
        when(dao.getIssue(7L)).thenReturn(new Issue());
        ReflectionTestUtils.setField(action, "issueDao", dao);
        var legacy = mock(CaseManagementViewAction.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(legacy, "issueDao", dao);
        var issue = new CaseManagementIssue();
        issue.setIssue_id(7L);
        var properties = mock(CarlosProperties.class);
        when(properties.getProperty("COMMUNITY_ISSUE_CODETYPE")).thenReturn("icd10");
        Locale previous = Locale.getDefault();
        Locale format = Locale.getDefault(Locale.Category.FORMAT);
        Locale display = Locale.getDefault(Locale.Category.DISPLAY);
        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertThat(action.getIssueDisplay("4249", null, issue).getCodeType()).isEqualTo("ICD10");
            assertThat(legacy.getIssueDisplay("4249", null, issue).getCodeType()).isEqualTo("ICD10");
        } finally {
            Locale.setDefault(previous);
            Locale.setDefault(Locale.Category.FORMAT, format);
            Locale.setDefault(Locale.Category.DISPLAY, display);
        }
    }

    private NoteSelectionCriteria loadNotes() {
        clearInvocations(noteService);
        assertThat(action.viewNotesOpt()).isEqualTo("ajaxDisplayNotes");
        ArgumentCaptor<NoteSelectionCriteria> criteria = ArgumentCaptor.forClass(NoteSelectionCriteria.class);
        verify(noteService).findNotes(eq(user), criteria.capture());
        return criteria.getValue();
    }

    @Test
    void shouldPassOnlyLiveNonblankRolesToTheNoteService() {
        var blank = new Secuserrole();
        blank.setRoleName("   ");
        var current = new Secuserrole();
        current.setRoleName(" intake ");
        when(action.securityInfoManager.getRoles(user)).thenReturn(List.of(blank, current)).thenReturn(List.of());

        assertThat(loadNotes().getUserRole()).isEqualTo("intake");
        assertThat(loadNotes().getUserRole()).isEmpty();
    }

    private void seedSessionFilters() {
        seedSessionFilters("101");
    }

    /** The editor's one-use handoff to the next note list of {@code patient}'s chart. */
    private void seedSessionFilters(String patient) {
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("note_sort", patient), "observation_date_desc");
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("filter_roles", patient), new String[]{"7"});
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("filter_provider", patient), new String[]{"200"});
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("issues", patient), new String[]{"73"});
    }

    private void assertUnfiltered(NoteSelectionCriteria criteria) {
        assertThat(criteria.getNoteSort()).isNull();
        assertThat(criteria.getRoles()).isEmpty();
        assertThat(criteria.getProviders()).isEmpty();
        assertThat(criteria.getIssues()).isEmpty();
    }

    @Test
    void shouldDiscardOverriddenSessionFilters_whenTheFollowingRequestClearsSelections() {
        seedSessionFilters();
        request.setParameter("note_sort", "observation_date_asc");
        request.setParameter("filter_roles", "8");
        request.setParameter("filter_provider", "201");
        request.setParameter("issues", "74", "75");
        NoteSelectionCriteria applied = loadNotes();
        assertThat(applied.getNoteSort()).isEqualTo("observation_date_asc");
        assertThat(applied.getRoles()).containsExactly("8");
        assertThat(applied.getProviders()).containsExactly("201");
        assertThat(applied.getIssues()).containsExactly("74", "75");
        for (String name : new String[]{"note_sort", "filter_roles", "filter_provider", "issues"}) {
            assertThat(request.getSession().getAttribute(ChartSessionKeys.noteFilterHandoff(name, "101"))).isNull();
            request.removeParameter(name);
        }
        assertUnfiltered(loadNotes());
    }

    @Test
    void shouldUseSessionFiltersOnlyOnce_whenTheRequestHasNoSelections() {
        seedSessionFilters();
        NoteSelectionCriteria applied = loadNotes();
        assertThat(applied.getNoteSort()).isEqualTo("observation_date_desc");
        assertThat(applied.getRoles()).containsExactly("7");
        assertThat(applied.getProviders()).containsExactly("200");
        assertThat(applied.getIssues()).containsExactly("73");
        assertUnfiltered(loadNotes());
    }

    @Test
    void shouldPreferFormProviderSelection_whenLegacyProviderHandoffsArePending() {
        seedSessionFilters();
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("filter_providers", "101"),
                new String[]{"202"});
        request.setParameter("filter_providers", "203", "204");
        request.setParameter("filter_provider", "205");

        assertThat(loadNotes().getProviders()).containsExactly("203", "204");
        assertThat(request.getSession().getAttribute(ChartSessionKeys.noteFilterHandoff("filter_providers", "101")))
                .isNull();
        assertThat(request.getSession().getAttribute(ChartSessionKeys.noteFilterHandoff("filter_provider", "101")))
                .isNull();
        request.removeParameter("filter_providers");
        request.removeParameter("filter_provider");
        assertUnfiltered(loadNotes());
    }

    @Test
    void shouldClearLegacyProviderHandoff_whenFormExplicitlySelectsNoProviders() {
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("filter_provider", "101"),
                new String[]{"200"});
        request.setParameter("filter_providers", new String[0]);

        assertThat(loadNotes().getProviders()).isEmpty();
        request.removeParameter("filter_providers");
        assertUnfiltered(loadNotes());
    }

    @Test
    void shouldConsumeLegacySingleIssue_whenSessionStoresAString() {
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("issues", "101"), "73");
        assertThat(loadNotes().getIssues()).containsExactly("73");
        assertUnfiltered(loadNotes());
    }

    @Test
    void shouldDiscardPreviousSort_whenAnExplicitEmptySortOverridesIt() {
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("note_sort", "101"), "observation_date_desc");
        request.setParameter("note_sort", "");
        assertUnfiltered(loadNotes());
        request.removeParameter("note_sort");
        assertUnfiltered(loadNotes());
    }
    @Test
    void shouldLeaveAnotherChartsHandoffUntouched_whenThisChartLoadsItsNotes() {
        seedSessionFilters("202");
        request.getSession().setAttribute("issues", new String[]{"99"});

        assertUnfiltered(loadNotes());

        // B's editor handed its filters to B's next note list; A's note list must not take them.
        assertThat((String[]) request.getSession().getAttribute(ChartSessionKeys.noteFilterHandoff("issues", "202")))
                .containsExactly("73");
        assertThat(request.getSession().getAttribute(ChartSessionKeys.noteFilterHandoff("note_sort", "202")))
                .isEqualTo("observation_date_desc");
    }

    @Test
    void shouldKeepNoCopyOfTheAppliedFilters_whenTheNoteListIsFiltered() {
        request.setParameter("filter_roles", "8");
        request.setParameter("filter_provider", "201");
        request.setParameter("issues", "74");

        loadNotes();

        // The applied filters used to be copied into login-wide session attributes for chart-print
        // helpers that nothing called (issue #4673); no copy is kept, keyed or not.
        assertThat(java.util.Collections.list(request.getSession().getAttributeNames()))
                .noneMatch(name -> name.startsWith("CaseManagementViewAction_filter_"));
    }

    private static CaseManagementNote note(long id, String role, String roleName) {
        CaseManagementNote note = new CaseManagementNote();
        note.setId(id);
        note.setDemographic_no("101");
        note.setProviderNo("4249");
        note.setNote("FAKE note " + id);
        note.setReporter_caisi_role(role);
        note.setRoleName(roleName);
        return note;
    }

    @Test
    void shouldFilterAndDisplayOneIssueSnapshot_whenSelectionsAreUnsorted() throws Exception {
        List<CaseManagementNote> stored = List.of(note(11, "2", "doctor"), note(12, "2", "doctor"));
        CaseManagementNoteDAO noteDao = mock(CaseManagementNoteDAO.class);
        ReflectionTestUtils.setField(action, "caseManagementNoteDao", noteDao);
        Issue definition = new Issue();
        definition.setCode("TL12");
        CaseManagementIssue link = new CaseManagementIssue();
        link.setId(12L);
        link.setIssue(definition);
        when(noteDao.getTimelineIssues(List.of(11L, 12L))).thenReturn(Map.of(11L, List.of(link)));
        when(action.caseManagementMgr.getNotesWithLimit("101", 20, 20)).thenReturn(stored);
        when(action.caseManagementMgr.filterNotes(eq(user), eq("4249"), any(), any())).thenReturn(stored);
        request.setParameter("offset", "20");
        request.setParameter("numToReturn", "20");
        request.setParameter("check_issue", "99", "12");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(any(), any())).thenAnswer(call -> call.getArgument(1));
        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action.viewNotes()).isEqualTo("ajaxDisplayNotes");
        }
        assertThat((List<NoteDisplay>) request.getAttribute("notesToDisplay"))
                .extracting(NoteDisplay::getNoteId).containsExactly(11);
        verify(noteDao).getTimelineIssues(List.of(11L, 12L));
        verifyNoMoreInteractions(noteDao);
    }

    /**
     * While programs are off the note editor records no role, so a chosen role must not hide the
     * notes typed since. With programs on the older lists and the search filter as before.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldFilterTheOlderListsByRole_onlyWhileProgramsAreOn(boolean programs) throws Exception {
        List<CaseManagementNote> stored = List.of(note(11, "2", "doctor"), note(12, "0", ""));
        CaseManagementManager manager = action.caseManagementMgr;
        CaseManagementNoteDAO noteDao = mock(CaseManagementNoteDAO.class);
        ReflectionTestUtils.setField(action, "caseManagementNoteDao", noteDao);
        RolesManager roles = mock(RolesManager.class);
        when(roles.getRoles()).thenReturn(List.of(new Secrole()));
        ReflectionTestUtils.setField(action, "roleMgr", roles);
        ReflectionTestUtils.setField(action, "secUserRoleDao", mock(SecUserRoleDao.class));
        createAndRegisterMock(CaseManagementIssueNotesDao.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        when(manager.getNotesWithLimit("101", 20, 20)).thenReturn(stored);
        when(noteDao.findNotesByDemographicAndIssueCode(eq(101), any())).thenReturn(stored);
        when(manager.filterNotes(eq(user), eq("4249"), any(), any()))
                .thenAnswer(call -> new ArrayList<>(call.<java.util.Collection<CaseManagementNote>>getArgument(2)));
        doReturn("the chart").when(action).view();
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(any(), any())).thenAnswer(call -> call.getArgument(1));
        when(properties.isProgramsEnabled()).thenReturn(programs);
        Integer[] listed = programs ? new Integer[]{11} : new Integer[]{11, 12};

        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);

            request.setParameter("offset", "20");
            request.setParameter("numToReturn", "20");
            action.setFilter_roles(new String[]{"2"});
            assertThat(action.viewNotes()).isEqualTo("ajaxDisplayNotes");
            assertThat((List<NoteDisplay>) request.getAttribute("notesToDisplay"))
                    .extracting(NoteDisplay::getNoteId).containsExactlyInAnyOrder(listed);

            action.setFilter_roles(new String[]{"doctor"}); // this list compares the role's name
            action.viewCurrentIssuesTab_oldCme(user, "101", "0");
            assertThat((List<NoteDisplay>) request.getAttribute("Notes"))
                    .extracting(NoteDisplay::getNoteId).containsExactlyInAnyOrder(listed);
            // The pages offer the filter only when the action hands them roles to choose from.
            assertThat(request.getAttribute("roles") != null).isEqualTo(programs);
            request.removeAttribute("roles");
            action.viewCurrentIssuesTab_newCme(user, "101", "0");
            assertThat(request.getAttribute("roles") != null).isEqualTo(programs);

            action.setSearchRoleId(2);
            assertThat(action.search()).isEqualTo("the chart");
            ArgumentCaptor<CaseManagementSearchBean> search = ArgumentCaptor.forClass(CaseManagementSearchBean.class);
            verify(manager).search(search.capture());
            assertThat(search.getValue().getSearchRoleId()).isEqualTo(programs ? 2 : 0);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldOfferRolesOnTheSearchTab_onlyWhileProgramsAreOn(boolean programs) throws Exception {
        RolesManager roles = mock(RolesManager.class);
        when(roles.getRoles()).thenReturn(List.of(new Secrole()));
        ReflectionTestUtils.setField(action, "roleMgr", roles);
        ReflectionTestUtils.setField(action, "programMgr", mock(ProgramManager.class));
        ReflectionTestUtils.setField(action, "clientImageMgr", mock(ClientImageManager.class));
        createAndRegisterMock(CdsTemporalReadService.class);
        doReturn("FAKE patient").when(action).getDemoName("101");
        doReturn("46").when(action).getDemoAge("101");
        doReturn("1980-01-02").when(action).getDemoDOB("101");
        request.setParameter("tab", "Search");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(any(), any())).thenAnswer(call -> call.getArgument(1));
        when(properties.isProgramsEnabled()).thenReturn(programs);

        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            action.view();
        }

        assertThat(request.getAttribute("program_domain")).as("the Search tab was prepared").isNotNull();
        assertThat(request.getAttribute("roles") != null).isEqualTo(programs);
    }

    @Test
    void shouldRefuseWithoutReadingNotes_whenTheRequestNamesNoPatient() {
        request.removeParameter("demographicNo");
        // What the action used to fall back to: the chart opened last in any window.
        request.getSession().setAttribute("casemgmt_DemoNo", "202");

        assertThat(action.viewNotesOpt()).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(noteService);
    }

    @Test
    void shouldRefuseWithoutReadingNotes_whenTheRequestNamesTwoPatients() {
        request.setParameter("demographic_no", "202");

        assertThat(action.viewNotesOpt()).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(noteService);
    }

    @Test
    void shouldNotPublishItsPatientToTheSession_whenNotesLoad() {
        loadNotes();

        assertThat(request.getSession().getAttribute("casemgmt_DemoNo")).isNull();
    }
}
