/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.managers.DemographicManager;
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
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.ErrorResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Exercises the filter handoff through the real note list and selection criteria. The
 * handoff and the filters remembered for the chart print belong to one patient's chart (issue
 * #4673): another chart's note list neither consumes nor applies them, and a note list that names
 * no patient is refused instead of being served for the chart opened last.
 *
 * @since 2026-10-14
 */
@Tag("unit")
class CaseManagementViewFilterUnitTest extends CarlosUnitTestBase {
    private ChartNotesPageController action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private NoteService noteService;
    private CaseManagementManager manager;
    private SecurityInfoManager security;
    private LoggedInInfo user;

    @BeforeEach
    void prepare() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(SecObjPrivilegeDao.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        createAndRegisterMock(UserPropertyDAO.class);
        EchartDisplayPreferenceResolver preferences = createAndRegisterMock(EchartDisplayPreferenceResolver.class);
        when(preferences.resolve(any())).thenReturn(EchartDisplayPreferences.defaults());
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        request.setParameter("demographicNo", "101");
        request.getSession().setAttribute("userrole", "doctor");
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4249");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        manager = mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        noteService = mock(NoteService.class);
        when(noteService.findNotes(eq(user), any(NoteSelectionCriteria.class))).thenReturn(new NoteSelectionResult());
        action = newController(ChartNotesPageController.class, manager, security, noteService);
    }

    @Test
    @ResourceLock(Resources.LOCALE)
    void shouldKeepIssueFilterCodeTypeStable_whenServerUsesTurkishLocale() throws Exception {
        when(createAndRegisterMock(IssueDAO.class).getIssue(7L)).thenReturn(new Issue());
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
            assertThat(newController(CaseManagementIssueListLoader.class, manager).getIssueDisplay(user, "4249", null, issue).getCodeType())
                    .isEqualTo("ICD10");
        } finally {
            Locale.setDefault(previous);
            Locale.setDefault(Locale.Category.FORMAT, format);
            Locale.setDefault(Locale.Category.DISPLAY, display);
        }
    }

    private NoteSelectionCriteria loadNotes() throws Exception {
        clearInvocations(noteService);
        assertThat(PageRequests.call(action, "notesPage", request, response)).isEqualTo("casemgmt/ChartNotesAjax");
        ArgumentCaptor<NoteSelectionCriteria> criteria = ArgumentCaptor.forClass(NoteSelectionCriteria.class);
        verify(noteService).findNotes(eq(user), criteria.capture());
        return criteria.getValue();
    }

    @Test
    void shouldPassOnlyLiveNonblankRolesToTheNoteService() throws Exception {
        var blank = new Secuserrole();
        blank.setRoleName("   ");
        var current = new Secuserrole();
        current.setRoleName(" intake ");
        when(security.getRoles(user)).thenReturn(List.of(blank, current)).thenReturn(List.of());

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
    void shouldDiscardOverriddenSessionFilters_whenTheFollowingRequestClearsSelections() throws Exception {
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
    void shouldUseSessionFiltersOnlyOnce_whenTheRequestHasNoSelections() throws Exception {
        seedSessionFilters();
        NoteSelectionCriteria applied = loadNotes();
        assertThat(applied.getNoteSort()).isEqualTo("observation_date_desc");
        assertThat(applied.getRoles()).containsExactly("7");
        assertThat(applied.getProviders()).containsExactly("200");
        assertThat(applied.getIssues()).containsExactly("73");
        assertUnfiltered(loadNotes());
    }

    @Test
    void shouldPreferFormProviderSelection_whenLegacyProviderHandoffsArePending() throws Exception {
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
    void shouldClearLegacyProviderHandoff_whenFormExplicitlySelectsNoProviders() throws Exception {
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("filter_provider", "101"),
                new String[]{"200"});
        request.setParameter("filter_providers", new String[0]);

        assertThat(loadNotes().getProviders()).isEmpty();
        request.removeParameter("filter_providers");
        assertUnfiltered(loadNotes());
    }

    @Test
    void shouldConsumeLegacySingleIssue_whenSessionStoresAString() throws Exception {
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("issues", "101"), "73");
        assertThat(loadNotes().getIssues()).containsExactly("73");
        assertUnfiltered(loadNotes());
    }

    @Test
    void shouldDiscardPreviousSort_whenAnExplicitEmptySortOverridesIt() throws Exception {
        request.getSession().setAttribute(ChartSessionKeys.noteFilterHandoff("note_sort", "101"), "observation_date_desc");
        request.setParameter("note_sort", "");
        assertUnfiltered(loadNotes());
        request.removeParameter("note_sort");
        assertUnfiltered(loadNotes());
    }

    @Test
    void shouldLeaveAnotherChartsHandoffUntouched_whenThisChartLoadsItsNotes() throws Exception {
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
    void shouldKeepNoCopyOfTheAppliedFilters_whenTheNoteListIsFiltered() throws Exception {
        request.setParameter("filter_roles", "8");
        request.setParameter("filter_provider", "201");
        request.setParameter("issues", "74");

        loadNotes();

        // A copy in the session would reach the other chart windows of the login (issue #4673).
        assertThat(Collections.list(request.getSession().getAttributeNames()))
                .noneMatch(name -> name.contains("filter_") || name.contains("issues"));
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

    /** The chart itself, for what the tabs choose by role. Its other services answer with nothing. */
    private CaseManagementViewController chart() {
        createAndRegisterMock(ClientImageManager.class);
        createAndRegisterMock(CdsTemporalReadService.class);
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(ProgramManager.class);
        createAndRegisterMock(ProgramManager2.class);
        createAndRegisterMock(EchartHeaderViewModelAssembler.class);
        when(createAndRegisterMock(RolesManager.class).getRoles()).thenReturn(List.of(new Secrole()));
        return newController(CaseManagementViewController.class, manager, security);
    }

    private static CarlosProperties shippedProperties(boolean programs) {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(any(), any())).thenAnswer(call -> call.getArgument(1));
        when(properties.isProgramsEnabled()).thenReturn(programs);
        return properties;
    }

    @Test
    void shouldReadTheIssuesOfAllNotesAtOnce_forTheProgressNotes() {
        CaseManagementNoteDAO noteDao = mock(CaseManagementNoteDAO.class);
        List<CaseManagementNote> stored = List.of(note(11, "2", "doctor"), note(12, "2", "doctor"));
        when(noteDao.findNotesByDemographicAndIssueCode(101, new String[]{"73"})).thenReturn(stored);
        when(manager.filterNotes(user, "4249", stored, "0")).thenReturn(stored);
        createAndRegisterMock(SystemPreferencesDao.class);
        ChartViewForm chosen = new ChartViewForm(null, null, null, null, null,
                new String[]{"12.73", "not a check box"}, null, null, null, null);

        List<NoteDisplay> shown = newController(ProgressNoteListLoader.class, noteDao, manager)
                .load(user, 101, "0", chosen, false);

        assertThat(shown).extracting(NoteDisplay::getNoteId).containsExactlyInAnyOrder(11, 12);
        verify(noteDao).findNotesByDemographicAndIssueCode(101, new String[]{"73"});
        verify(noteDao).getTimelineIssues(List.of(11L, 12L));
        verifyNoMoreInteractions(noteDao);
    }

    @ParameterizedTest
    @CsvSource({"programName, 12, 11", "roleName, 11, 12"})
    void shouldSortTheProgressNotes_byTheChosenColumn(String order, int first, int second) {
        CaseManagementNote one = note(11, "2", "FAKE a role");
        one.setProgramName("FAKE b program");
        CaseManagementNote other = note(12, "2", "FAKE b role");
        other.setProgramName("FAKE a program");
        CaseManagementNoteDAO noteDao = mock(CaseManagementNoteDAO.class);
        when(noteDao.findNotesByDemographicAndIssueCode(eq(101), any())).thenReturn(List.of(one, other));
        // Neither order is the one in which the notes were read.
        List<CaseManagementNote> read = first == 11 ? List.of(other, one) : List.of(one, other);
        when(manager.filterNotes(eq(user), eq("4249"), any(), eq("0"))).thenReturn(read);
        createAndRegisterMock(SystemPreferencesDao.class);
        ChartViewForm chosen = new ChartViewForm(null, null, null, null, null, null, null, null, order, null);

        List<NoteDisplay> shown = newController(ProgressNoteListLoader.class, noteDao, manager)
                .load(user, 101, "0", chosen, false);

        assertThat(shown).extracting(NoteDisplay::getNoteId).containsExactly(first, second);
    }

    /** The scripts of the tab send the form, which they cannot while one of its controls has the name of the function. */
    @Test
    void shouldLeaveTheSubmitFunctionOfTheForm_inTheTabOfTheSearch() throws Exception {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/search.jsp"));
        String script = Files.readString(Path.of("src/main/webapp/js/casemgmt/classicChart.js"));

        assertThat(page).doesNotContain("name=\"submit\"").contains("/js/casemgmt/classicChart.js");
        assertThat(script).contains("document.caseManagementViewForm.submit()");
    }

    /**
     * While programs are off the note editor records no role, so a chosen role must not hide the
     * notes typed since. With programs on the older lists and the search filter as before.
     */
    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void shouldOfferAndUseRolesForTheProgressNotes_onlyWhileProgramsAreOn(boolean programs, boolean newLayout) throws Exception {
        List<CaseManagementNote> stored = List.of(note(11, "2", "doctor"), note(12, "0", ""));
        when(createAndRegisterMock(CaseManagementNoteDAO.class).findNotesByDemographicAndIssueCode(eq(101), any()))
                .thenReturn(stored);
        when(manager.filterNotes(eq(user), eq("4249"), any(), any())).thenAnswer(call -> new ArrayList<>(stored));
        createAndRegisterMock(CaseManagementIssueNotesDao.class);
        createAndRegisterMock(SecUserRoleDao.class);
        Demographic header = new Demographic();
        header.setDemographicNo(101);
        when(createAndRegisterMock(DemographicManager.class).getDemographicWithExt(user, 101)).thenReturn(header);
        CaseManagementViewController chart = chart();
        request.getSession().setAttribute("newCaseManagement", String.valueOf(newLayout));
        request.setParameter("tab", "Current Issues");
        request.setParameter("filter_roles", "doctor");
        CarlosProperties properties = shippedProperties(programs);

        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(PageRequests.call(chart, "view", request, response))
                    .isEqualTo(newLayout ? "casemgmt/newEncounterLayout" : "casemgmt/encounterLayout");
        }

        // The pages offer the choice only if they get roles to choose from.
        assertThat(request.getAttribute("roles") != null).isEqualTo(programs);
        if (!newLayout) {
            assertThat((List<NoteDisplay>) request.getAttribute("Notes")).extracting(NoteDisplay::getNoteId)
                    .containsExactlyInAnyOrder(programs ? new Integer[]{11} : new Integer[]{11, 12});
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSearchByRole_onlyWhileProgramsAreOn(boolean programs) throws Exception {
        createAndRegisterMock(DemographicManager.class);
        CaseManagementViewController chart = chart();
        request.setParameter("tab", "Search");
        request.setParameter("searchRoleId", "2");
        request.setParameter("searchText", "FAKE text");
        CarlosProperties properties = shippedProperties(programs);

        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(PageRequests.call(chart, "search", request, response)).isEqualTo("casemgmt/encounterLayout");
        }

        ArgumentCaptor<CaseManagementSearchBean> search = ArgumentCaptor.forClass(CaseManagementSearchBean.class);
        verify(manager).search(search.capture());
        assertThat(search.getValue().getSearchRoleId()).isEqualTo(programs ? 2 : 0);
        assertThat(search.getValue().getSearchText()).isEqualTo("FAKE text");
        assertThat(search.getValue().getSearchStartDate()).as("the search asks for its length").isEmpty();
        assertThat(search.getValue().getSearchEndDate()).isEmpty();
        assertThat(request.getAttribute("search_results")).isEqualTo(List.of());
        assertThat(request.getAttribute("program_domain")).as("the Search tab was prepared").isNotNull();
        assertThat(request.getAttribute("roles") != null).isEqualTo(programs);
    }

    @Test
    void shouldRefuseWithoutReadingNotes_whenTheRequestNamesNoPatient() {
        request.removeParameter("demographicNo");
        // The chart that another window opened last must not take its place.
        request.getSession().setAttribute("casemgmt_DemoNo", "202");

        assertRefusedAsUnreadable();
    }

    @Test
    void shouldRefuseWithoutReadingNotes_whenTheRequestNamesTwoPatients() {
        request.setParameter("demographic_no", "202");

        assertRefusedAsUnreadable();
    }

    private void assertRefusedAsUnreadable() {
        assertThatThrownBy(() -> PageRequests.call(action, "notesPage", request, response))
                .asInstanceOf(InstanceOfAssertFactories.type(ErrorResponse.class))
                .extracting(ErrorResponse::getStatusCode).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(noteService);
    }

    @Test
    void shouldNotPublishItsPatientToTheSession_whenNotesLoad() throws Exception {
        loadNotes();

        assertThat(request.getSession().getAttribute("casemgmt_DemoNo")).isNull();
    }
}
