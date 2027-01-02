/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.utility.ProgramAccessCache;
import io.github.carlos_emr.carlos.PMmodule.utility.RoleCache;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDaoBaseIntegrationTest;
import io.github.carlos_emr.carlos.casemgmt.dao.RoleProgramAccessDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManagerImpl;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * A chart opened after a prescription was added to a note keeps that note's number in its address
 * for as long as the window is open, so every reload names it again. These tests load the editor with
 * the parameters {@code forward.jsp} puts into that address, and the real manager reads real notes and
 * drafts.
 *
 * @since 2026-12-25
 */
@DisplayName("Chart opened, or loaded again, at an address that names a note")
class ChartOpenedOnNoteIntegrationTest extends CaseManagementNoteDaoBaseIntegrationTest {
    private static final String FORWARD = "/casemgmt/ViewForward";
    private static final String PROVIDER = "999998";
    private static final String COLLEAGUE = "888888";
    private static final String PATIENT = "1001";
    private static final String OTHER_PATIENT = "1002";
    private static final String PROGRAM = "7";
    private static final String READABLE_ROLE = "801";
    private static final String HIDDEN_ROLE = "802";
    private static final String NAMED = "4711";

    @TempDir
    static Path directory;
    private static MultiValueMap<String, String> address;

    @Autowired
    @Qualifier("CaseManagementTmpSaveDao")
    private CaseManagementTmpSaveDao drafts;
    @Autowired
    private CasemgmtNoteLockDao locks;

    private MockHttpSession session;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CaseManagementManagerImpl manager;
    private SecurityInfoManager security;
    private LoggedInInfo login;
    private CarlosProperties properties;
    private String program;
    private MockedStatic<CarlosProperties> configuration;
    private RoleCache roles;
    private ProgramAccessCache access;

    /** The parameters of the chart's address, as the redirect after "Print &amp; Add to encounter note" writes them. */
    @BeforeAll
    static void readTheChartAddress() throws Exception {
        SecurityInfoManager chartSecurity = mock(SecurityInfoManager.class);
        when(chartSecurity.hasPrivilege(any(), eq("_eChart"), eq(SecurityInfoManager.READ), any())).thenReturn(true);
        when(chartSecurity.isAllowedAccessToPatientRecord(any(), eq(Integer.parseInt(PATIENT)))).thenReturn(true);
        try (JspRenderServer server = JspRenderServer.builder(directory)
                .controller(ChartWindowController.class, () -> new ChartWindowController(
                        new NamedPatientAccess(chartSecurity), chartSecurity, mock(NoteBrowserViewModelAssembler.class),
                        mock(SelectedRoleAccess.class), mock(DemographicManager.class), mock(ProgramManager2.class),
                        mock(EchartCalculatorResolver.class), mock(EchartDisplayPreferenceResolver.class),
                        mock(SystemPreferencesDao.class), mock(GroupNoteCopies.class)))
                .grantRole("doctor", "x", chartSecurity)
                .start()) {
            JspRenderServer.RenderedPage page = server.open(FORWARD)
                    .parameter("demographicNo", PATIENT)
                    .parameter("providerNo", PROVIDER)
                    .parameter("noteId", NAMED)
                    .render(forwarded -> forwarded.getSession().setAttribute("userrole", "doctor"));
            assertThat(page.status()).as(page.toString()).isEqualTo(302);
            address = UriComponentsBuilder.fromUri(URI.create(page.header("Location").orElseThrow())).build().getQueryParams();
        }
        assertThat(address.get("noteId")).containsExactly(NAMED);
    }

    @BeforeEach
    void prepareTheChart() {
        if (entityManager.find(Provider.class, PROVIDER) == null) persistProvider(PROVIDER);
        if (entityManager.find(Provider.class, COLLEAGUE) == null) persistProvider(COLLEAGUE);
        ProgramProvider member = new ProgramProvider();
        member.setRole(role(701L, "FAKE own role"));
        member.setProgramId(Long.valueOf(PROGRAM));
        ProgramProviderDAO memberships = mock(ProgramProviderDAO.class);
        when(memberships.getProgramProviderByProviderProgramId(PROVIDER, Long.valueOf(PROGRAM))).thenReturn(List.of(member));
        manager = org.mockito.Mockito.spy(new CaseManagementManagerImpl());
        manager.setCaseManagementNoteDAO(caseManagementNoteDAO);
        manager.setCaseManagementTmpSaveDao(drafts);
        manager.setProgramProviderDao(memberships);
        manager.setRoleProgramAccessDAO(mock(RoleProgramAccessDAO.class)); // a role opens only what the program allows it
        manager.setAdmissionManager(mock(AdmissionManager.class));
        ReflectionTestUtils.setField(manager, "casemgmtNoteLockDao", locks);

        properties = org.mockito.Mockito.spy(CarlosProperties.getInstance());
        doReturn(false).when(properties).isFacilityFilteringEnabled();
        doReturn(true).when(properties).isPropertyActive("encounter.empty_new_note");
        configuration = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS);
        configuration.when(CarlosProperties::getInstance).thenReturn(properties);
        roles = mock(RoleCache.class);
        when(roles.getRole(Long.parseLong(READABLE_ROLE))).thenReturn(role(801L, "FAKE readable"));
        when(roles.getRole(Long.parseLong(HIDDEN_ROLE))).thenReturn(role(802L, "FAKE hidden"));
        ProgramAccess allowed = new ProgramAccess();
        allowed.setAllRoles(true);
        access = mock(ProgramAccessCache.class);
        when(access.getAccessMap(Long.valueOf(PROGRAM)))
                .thenReturn(Map.of("read fake readable notes", allowed));
        manager.setRoleCache(roles);
        manager.setProgramAccessCache(access);

        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn(PROVIDER);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(login), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(login), anyInt())).thenReturn(true);
        session = new MockHttpSession();
        session.setAttribute("user", PROVIDER);
        session.setAttribute("userrole", "doctor");
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        useProgram(PROGRAM);
    }

    @AfterEach
    void restoreTheConfiguration() {
        if (configuration != null) configuration.close();
    }

    /** With the clinic's programs on, and without them (program 0). */
    @ParameterizedTest
    @ValueSource(strings = {PROGRAM, "0"})
    void shouldOpenTheNamedNote_whenItIsStillCurrent(String program) throws Exception {
        useProgram(program);
        CaseManagementNote named = store(note("FAKE visit with prescription"));

        assertOpened(openChartOn(named), named);
        assertNoDraft();
    }

    @ParameterizedTest
    @CsvSource({PROGRAM + ",1", PROGRAM + ",2", "0,1", "0,2"})
    void shouldOpenTheNewestVersion_whenTheNamedNoteWasReplaced(String program, int laterVersions) throws Exception {
        useProgram(program);
        CaseManagementNote named = store(note("FAKE visit with prescription"));
        CaseManagementNote newest = named;
        for (int version = 1; version <= laterVersions; version++) {
            newest = store(revisionOf(newest, "FAKE visit with prescription, saved again " + version));
        }

        assertOpened(openChartOn(named), newest);
        assertNoDraft();
    }

    @Test
    void shouldOpenTheNewestVersion_whenItIsSigned() throws Exception {
        CaseManagementNote named = store(note("FAKE visit with prescription"));
        CaseManagementNote signed = revisionOf(named, "FAKE visit with prescription\nFAKE signature line");
        signed.setSigned(true);
        signed.setSigning_provider_no(PROVIDER);
        store(signed);

        assertOpened(openChartOn(named), signed);
    }

    /** The provider typed, the page stored the draft, and the chart was loaded again without a save. */
    @ParameterizedTest
    @CsvSource({PROGRAM + ",false", PROGRAM + ",true", "0,false", "0,true"})
    void shouldOpenOnTheProvidersDraft_whenItBelongsToTheNamedNoteOrItsNewestVersion(String program, boolean replaced)
            throws Exception {
        useProgram(program);
        CaseManagementNote named = store(note("FAKE visit with prescription"));
        CaseManagementNote current = replaced ? store(revisionOf(named, "FAKE visit, saved again")) : named;
        CaseManagementTmpSave draft = storeDraft(current, "FAKE visit, saved again\nFAKE unsaved words");

        assertOpenedOnDraft(openChartOn(named), current, draft);
    }

    /** Without programs every open chart window keeps its own draft, and any of them can be the last one stored. */
    @ParameterizedTest
    @CsvSource({"0,a new note", "0,another note", "0,the replaced version", PROGRAM + ",another note"})
    void shouldOpenOnTheDraftOfTheNamedNote_whenAnotherWindowStoredADraftLater(String program, String later)
            throws Exception {
        useProgram(program);
        CaseManagementNote named = store(note("FAKE visit with prescription"));
        CaseManagementNote current = store(revisionOf(named, "FAKE visit, saved again"));
        storeDraft(current, "FAKE earlier words", minutesAgo(9));
        CaseManagementTmpSave draft = storeDraft(current, "FAKE visit, saved again\nFAKE unsaved words", minutesAgo(5));
        CaseManagementNote typedIn = switch (later) {
            case "a new note" -> null;
            case "another note" -> store(note("FAKE other visit"));
            default -> named;
        };
        CaseManagementTmpSave sibling = storeDraft(typedIn, "FAKE words in the other window", minutesAgo(1));

        assertOpenedOnDraft(openChartOn(named), current, draft);

        assertThat(drafts.find((Object) sibling.getId()).getNote()).isEqualTo("FAKE words in the other window");
    }

    /** No save is accepted on the version it was typed for, so its text is shown for copying. */
    @Test
    void shouldOpenTheNewestVersionBesideTheDraftText_whenTheDraftBelongsToAReplacedVersion() throws Exception {
        CaseManagementNote named = store(note("FAKE visit with prescription"));
        CaseManagementTmpSave draft = storeDraft(named, "FAKE visit with prescription\nFAKE unsaved words");
        CaseManagementNote newest = store(revisionOf(named, "FAKE visit, saved in another window"));

        assertOpened(openChartOn(named), newest);

        assertTextBeside(draft);
    }

    /** A later draft that only repeats the newest version is removed; it must not hide the words before it. */
    @ParameterizedTest
    @ValueSource(strings = {PROGRAM, "0"})
    void shouldShowTheDraftTextOfTheNamedNote_whenAnotherWindowStoredADraftLater(String program) throws Exception {
        useProgram(program);
        CaseManagementNote named = store(note("FAKE visit with prescription"));
        CaseManagementTmpSave draft = storeDraft(named, "FAKE visit with prescription\nFAKE unsaved words", minutesAgo(9));
        CaseManagementTmpSave repeated = storeDraft(named, "FAKE visit, saved in another window", minutesAgo(5));
        CaseManagementNote newest = store(revisionOf(named, "FAKE visit, saved in another window"));
        CaseManagementTmpSave sibling = storeDraft(null, "FAKE words in the other window", minutesAgo(1));

        assertOpened(openChartOn(named), newest);

        entityManager.clear(); // a bulk delete leaves the loaded row in the persistence context
        assertTextBeside(draft);
        assertThat(drafts.find((Object) repeated.getId())).isNull();
        assertThat(drafts.find((Object) sibling.getId()).getNote()).isEqualTo("FAKE words in the other window");
    }

    /** What an ordinary opening does not restore, this one does not restore either. */
    @ParameterizedTest
    @CsvSource({PROGRAM + ",a colleague's", "0,a colleague's", PROGRAM + ",of another patient", "0,of another patient",
            PROGRAM + ",older than two weeks", "0,older than two weeks", PROGRAM + ",of another program"})
    void shouldOpenTheNamedNote_whenItsDraftIsNoneToRestore(String program, String reason) throws Exception {
        useProgram(program);
        CaseManagementNote named = store(note("FAKE visit with prescription"));
        doReturn(true).when(properties).isPropertyActive("maxTmpSave"); // two weeks
        CaseManagementTmpSave draft = storeDraft(named, "FAKE unsaved words",
                minutesAgo("older than two weeks".equals(reason) ? 15 * 24 * 60 : 5));
        if ("a colleague's".equals(reason)) draft.setProviderNo(COLLEAGUE);
        if ("of another patient".equals(reason)) draft.setDemographicNo(Integer.valueOf(OTHER_PATIENT));
        if ("of another program".equals(reason)) draft.setProgramId(8);
        entityManager.flush();

        assertOpened(openChartOn(named), named);

        assertNoDraft();
        assertThat(drafts.find((Object) draft.getId())).isNotNull();
    }

    /** The draft belongs to another editor of this provider. Opening the named note must not delete it. */
    @ParameterizedTest
    @CsvSource({PROGRAM + ",true,false", PROGRAM + ",false,false", PROGRAM + ",true,true", "0,true,false", "0,false,true"})
    void shouldOpenTheNamedNoteAndKeepTheDraft_whenTheDraftBelongsToAnotherNote(
            String program, boolean ofANewNote, boolean replaced) throws Exception {
        useProgram(program);
        CaseManagementTmpSave sibling = storeDraft(ofANewNote ? null : store(note("FAKE other visit")), "FAKE other words");
        CaseManagementNote named = store(note("FAKE visit with prescription"));
        CaseManagementNote current = replaced ? store(revisionOf(named, "FAKE visit, saved again")) : named;

        assertOpened(openChartOn(named), current);

        assertNoDraft();
        assertThat(drafts.find((Object) sibling.getId()).getNote()).isEqualTo("FAKE other words");
    }

    /** The version the address names accepts no save any more, so the chart opens as it does without one. */
    @ParameterizedTest
    @CsvSource({"hidden,false", "hidden,true", "unsigned,false", "unsigned,true"})
    void shouldOpenAsWithoutANote_whenTheNewestVersionMayNotBeOpened(String reason, boolean ownUnsignedNote) throws Exception {
        CaseManagementNote named = store(note("FAKE visit with prescription"));
        CaseManagementNote colleagues = revisionOf(named, "FAKE colleague's version");
        colleagues.setProviderNo(COLLEAGUE);
        if ("hidden".equals(reason)) {
            colleagues.setSigned(true);
            colleagues.setReporter_caisi_role(HIDDEN_ROLE);
        }
        store(colleagues);
        CaseManagementNote unsigned = ownUnsignedNote ? store(note("FAKE own unsigned visit")) : null;

        CaseManagementEntryFormBean editor = openChartOn(named);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(editor.getCaseNote().getId()).isEqualTo(ownUnsignedNote ? unsigned.getId() : null);
        assertThat(editor.getCaseNote_note()).isEqualTo(ownUnsignedNote ? "FAKE own unsigned visit" : "");
        assertNoDraft();
    }

    @ParameterizedTest
    @CsvSource({"another patient's,403", "hidden,403", "missing,404"})
    void shouldRefuseTheChartNotes_whenTheNamedNoteIsNotThisProvidersToOpen(String named, int status) throws Exception {
        CaseManagementNote refused = note("FAKE text");
        if ("another patient's".equals(named)) refused.setDemographic_no(OTHER_PATIENT);
        if ("hidden".equals(named)) refused.setReporter_caisi_role(HIDDEN_ROLE);
        store(refused);
        // Neither the newer version nor the provider's draft of this patient may answer instead.
        CaseManagementNote newer = revisionOf(refused, "FAKE newer text");
        newer.setReporter_caisi_role(READABLE_ROLE);
        store(newer);
        storeDraft(null, "FAKE words");
        String noteId = "missing".equals(named) ? "2147483000" : refused.getId().toString();

        assertThat(edit(chartRequest(noteId))).isNull();

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(Collections.list(session.getAttributeNames()))
                .noneMatch(name -> name.startsWith("caseManagementEntryForm"));
    }

    /** What the open chart sends for a note chosen in it names that very version, whatever is newer or unsaved. */
    @Test
    void shouldOpenExactlyTheRequestedVersion_whenTheChartAsksForIt() throws Exception {
        CaseManagementNote older = store(note("FAKE visit with prescription"));
        CaseManagementNote newest = store(revisionOf(older, "FAKE visit, saved again"));
        storeDraft(newest, "FAKE unsaved words");
        MockHttpServletRequest chosen = request(older.getId().toString());
        chosen.setParameter("forceNote", "true");

        assertThat(edit(chosen)).isEqualTo("casemgmt/CaseManagementEntry");

        assertOpened(openedEditor(), older);
        assertNoDraft();
    }

    private void assertOpened(CaseManagementEntryFormBean editor, CaseManagementNote expected) {
        assertThat(editor.getCaseNote().getId()).isEqualTo(expected.getId());
        assertThat(editor.getCaseNote_note()).isEqualTo(expected.getNote());
        assertThat(request.getAttribute("noteId")).isEqualTo(expected.getId().toString());
        assertThat(request.getAttribute("newNote")).isEqualTo("false");
        assertThat(editor.isRestoredDraftPending()).isFalse();
        assertThat(editor.selectedDraftId()).isNull();
    }

    private void assertOpenedOnDraft(CaseManagementEntryFormBean editor, CaseManagementNote note, CaseManagementTmpSave draft) {
        assertThat(editor.getCaseNote_note()).isEqualTo(draft.getNote());
        assertThat(editor.getCaseNote().getId()).isEqualTo(note.getId());
        assertThat(request.getAttribute("noteId")).isEqualTo(note.getId().toString());
        assertThat(editor.isRestoredDraftPending()).isTrue();
        assertThat(editor.selectedDraftId()).isEqualTo(draft.getId());
        assertThat(request.getAttribute("encounterDraftId")).isEqualTo(draft.getId());
        assertThat(response.getHeader("X-Carlos-Encounter-Draft-Id")).isEqualTo(draft.getId().toString());
        assertThat(request.getAttribute("outdatedDraftId")).isNull();
    }

    private void assertTextBeside(CaseManagementTmpSave draft) {
        assertThat(request.getAttribute("encounterDraftId")).isNull();
        assertThat(request.getAttribute("outdatedDraftId")).isEqualTo(draft.getId());
        assertThat(request.getAttribute("outdatedDraftText")).isEqualTo("FAKE visit with prescription\nFAKE unsaved words");
        assertThat(drafts.find((Object) draft.getId())).isNotNull();
    }

    private void assertNoDraft() {
        assertThat(request.getAttribute("encounterDraftId")).isNull();
        assertThat(response.getHeader("X-Carlos-Encounter-Draft-Id")).isNull();
        assertThat(request.getAttribute("outdatedDraftId")).isNull();
        assertThat(request.getAttribute("outdatedDraftText")).isNull();
    }

    /** The request encounterLayout.js posts when the page is loaded: the parameters of its address, and the note. */
    private MockHttpServletRequest chartRequest(String noteId) {
        MockHttpServletRequest chart = request(noteId);
        address.forEach((name, values) -> {
            if (values.getFirst() != null) chart.setParameter(name, values.toArray(String[]::new));
        });
        chart.setParameter("noteId", noteId);
        return chart;
    }

    private MockHttpServletRequest request(String noteId) {
        MockHttpServletRequest chart = new MockHttpServletRequest("POST", "/carlos/CaseManagementEntry");
        chart.setContextPath("/carlos");
        chart.setSession(session);
        chart.setParameter("demographicNo", PATIENT);
        chart.setParameter("from", "casemgmt");
        chart.setParameter("noteId", noteId);
        ChartProgramContext.remember(chart, program);
        EctSessionBean encounter = new EctSessionBean();
        encounter.demographicNo = PATIENT;
        encounter.patientFirstName = "FAKE-First";
        encounter.patientLastName = "FAKE-Last";
        encounter.providerNo = PROVIDER;
        encounter.curProviderNo = PROVIDER;
        encounter.appointmentNo = "0";
        EncounterPatientContext.rememberEncounter(chart, encounter);
        return chart;
    }

    private CaseManagementEntryFormBean openChartOn(CaseManagementNote named) throws Exception {
        assertThat(edit(chartRequest(named.getId().toString()))).isEqualTo("forward:/CaseManagementView");
        return openedEditor();
    }

    private CaseManagementEntryFormBean openedEditor() {
        return (CaseManagementEntryFormBean) session.getAttribute(ChartProgramContext.formKey(request, PATIENT));
    }

    private String edit(MockHttpServletRequest chart) throws Exception {
        request = chart;
        response = new MockHttpServletResponse();
        // The issue list of the page has tests of its own; the note and its text are not built there.
        doReturn("FAKE-Last, FAKE-First").when(manager).getDemoName(anyString());
        doReturn("40").when(manager).getDemoAge(anyString());
        doReturn("1986-01-01").when(manager).getDemoDOB(anyString());
        CaseManagementEntryController action = newController(CaseManagementEntryController.class, manager, locks, security,
                mock(CaseManagementIssueListLoader.class));
        return action.edit(request, response);
    }

    private void useProgram(String program) {
        this.program = program;
        doReturn(!"0".equals(program)).when(properties).isProgramsEnabled();
    }

    private CaseManagementNote note(String text) {
        CaseManagementNote note = new CaseManagementNote();
        note.setDemographic_no(PATIENT);
        note.setProviderNo(PROVIDER);
        note.setProgram_no(program);
        note.setReporter_caisi_role(READABLE_ROLE);
        note.setReporter_program_team("0");
        note.setUuid(UUID.randomUUID().toString());
        note.setNote(text);
        note.setHistory(text);
        note.setObservation_date(new Date());
        note.setUpdate_date(new Date());
        return note;
    }

    private static CaseManagementNote revisionOf(CaseManagementNote earlier, String text) {
        CaseManagementNote revision = earlier.copyForRevision();
        revision.setNote(text);
        revision.setHistory(text);
        return revision;
    }

    private CaseManagementNote store(CaseManagementNote note) {
        caseManagementNoteDAO.saveNote(note);
        entityManager.flush();
        return note;
    }

    /** @param note the note the provider was typing in; null for a new note */
    private CaseManagementTmpSave storeDraft(CaseManagementNote note, String text) {
        return storeDraft(note, text, new Date());
    }

    private CaseManagementTmpSave storeDraft(CaseManagementNote note, String text, Date stored) {
        CaseManagementTmpSave draft = new CaseManagementTmpSave();
        draft.setProviderNo(PROVIDER);
        draft.setDemographicNo(Integer.valueOf(PATIENT));
        draft.setProgramId(Integer.valueOf(program));
        draft.setNoteId(note == null ? 0 : Math.toIntExact(note.getId()));
        draft.setNote(text);
        draft.setUpdateDate(stored);
        drafts.persist(draft);
        entityManager.flush();
        return draft;
    }

    private static Date minutesAgo(long minutes) {
        return Date.from(Instant.now().minus(Duration.ofMinutes(minutes)));
    }

    private void persistProvider(String number) {
        Provider provider = new Provider(number, "FAKE-Provider", "doctor", "M", "GP", "Test");
        provider.setStatus("1");
        entityManager.persist(provider);
        entityManager.flush();
    }

    private static Secrole role(long id, String name) {
        Secrole role = new Secrole();
        role.setId(id);
        role.setName(name);
        return role;
    }
}
