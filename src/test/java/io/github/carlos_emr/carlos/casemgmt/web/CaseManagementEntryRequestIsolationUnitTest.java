/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.context.WebApplicationContext;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Exercises the real edit action and its note creation branches with isolated patient metadata. */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementEntryRequestIsolationUnitTest extends CarlosUnitTestBase {
    private MockHttpSession session;
    private CaseManagementManager manager;
    private CasemgmtNoteLockDao locks;
    /** The issue list of the page has tests of its own. */
    private CaseManagementIssueListLoader issueLists;
    private OscarAppointmentDao appointments;
    private DemographicManager demographics;
    private SecurityInfoManager security;
    private LoggedInInfo login;
    private CarlosProperties properties;
    private EctSessionBean global;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        registerMock(PlatformTransactionManager.class, new RecordingTransactionManager());
        manager = createAndRegisterMock(CaseManagementManager.class);
        locks = createAndRegisterMock(CasemgmtNoteLockDao.class);
        issueLists = mock(CaseManagementIssueListLoader.class);
        appointments = createAndRegisterMock(OscarAppointmentDao.class);
        demographics = createAndRegisterMock(DemographicManager.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(SecObjPrivilegeDao.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        createAndRegisterMock(ProgramDao.class);
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(login, "_demographic", "r", null)).thenReturn(true);
        for (String patient : List.of("101", "202")) {
            when(security.hasPrivilege(login, "_demographic", "r", patient)).thenReturn(true);
            when(security.hasPrivilege(login, "_casemgmt.issues", "w", patient)).thenReturn(true);
            when(security.hasPrivilege(login, "_eChart", "w", patient)).thenReturn(true);
            when(security.hasPrivilege(login, "_casemgmt.notes", "w", patient)).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(login, Integer.valueOf(patient))).thenReturn(true);
        }
        session = new MockHttpSession();
        session.setAttribute("user", "999998");
        session.setAttribute("userrole", "doctor");
        session.setAttribute("case_program_id", "7");
        session.setAttribute("casemgmt_oscar_baseurl", "https://clinic.example");
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        EctProgramManager defaults = mock(EctProgramManager.class);
        when(defaults.getProgramBeans("999998", null)).thenReturn(List.of(new LabelValueBean("Default", "7")));
        when(defaults.getDefaultProgramId("999998")).thenReturn(7);
        WebApplicationContext context = mock(WebApplicationContext.class);
        when(context.getBean("ectProgramManager")).thenReturn(defaults);
        session.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
        properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        when(properties.getProperty("billregion", "")).thenReturn("ON");
        when(properties.isPropertyActive("encounter.empty_new_note")).thenReturn(true);

        MockHttpServletRequest entry = request("101");
        EncounterPatientContext.rememberEncounter(entry, metadata("101", "Alice", "Adams", "9001", "telephone"));
        global = metadata("202", "Bob", "Brown", "9002", "office");
        EncounterPatientContext.rememberEncounter(entry, global);
        session.setAttribute("EctSessionBean", global);
        session.setAttribute("eChartID", "202");
        registerAppointment(9001, 101, "2026-10-15");
        registerAppointment(9002, 202, "2025-02-20");
        registerAppointment(9003, 101, "2026-10-16");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldDefaultNewNotesAndBillingToEachPatientsOwnEntryAcrossInterleavedRequests(boolean explicitNew) throws Exception {
        List<EditedNote> opened = new ArrayList<>();
        List<String> originalUrls = new ArrayList<>();
        for (String patient : new String[]{"101", "202", "101"}) {
            EditedNote edited = edit(patient, explicitNew, null);
            opened.add(edited);
            originalUrls.add((String) edited.request().getAttribute("billing_url"));
            CaseManagementNote note = edited.note();
            assertThat(note.getDemographic_no()).isEqualTo(patient);
            assertThat(note.getProviderNo()).isEqualTo("999998");
            assertThat(note.getEncounter_type()).isEqualTo(patient.equals("101") ? "telephone" : "office");
            Map<String, String> billing = billingParameters(edited.request());
            assertThat(billing).containsEntry("demographic_no", patient)
                    .doesNotContainKey("demographic_name")
                    .containsEntry("appointment_no", patient.equals("101") ? "9001" : "9002")
                    .containsEntry("appointment_date", patient.equals("101") ? "2026-10-15" : "2025-02-20");
            assertThat(session.getAttribute("billing_url")).isNull();
        }
        // Render A after B has opened: each originating request must still own its URL.
        for (int i = 0; i < opened.size(); i++) {
            assertThat(opened.get(i).request().getAttribute("billing_url")).isEqualTo(originalUrls.get(i));
            assertThat(billingParameters(opened.get(i).request()))
                    .containsEntry("demographic_no", i == 1 ? "202" : "101")
                    .doesNotContainKey("demographic_name")
                    .containsEntry("appointment_no", i == 1 ? "9002" : "9001");
        }
        assertThat(openEditors()).contains("caseManagementEntryForm101", "caseManagementEntryForm202");
        assertThat(session.getAttribute("EctSessionBean")).isSameAs(global);
        assertThat(global.demographicNo).isEqualTo("202");
        assertThat(global.encType).isEqualTo("office");
        assertThat(session.getAttribute("eChartID")).isEqualTo("202");
        verifyNoInteractions(demographics);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPreferExplicitEncounterTypeForBothNewNoteBranches(boolean explicitNew) throws Exception {
        CaseManagementNote note = edit("101", explicitNew, "video").note();
        assertThat(note.getEncounter_type()).isEqualTo("video");
        assertThat(EncounterPatientContext.findEncounter(request("101"), "101").encType).isEqualTo("telephone");
        assertThat(EncounterPatientContext.findEncounter(request("202"), "202").encType).isEqualTo("office");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldUseRequestedPatientDemographicsAndEmptyNoteTypeWhenNoEntryIsCached(boolean explicitNew) throws Exception {
        Demographic third = new Demographic();
        third.setFirstName("Carol");
        third.setLastName("Clark");
        when(demographics.getDemographic(login, "303")).thenReturn(third);
        EditedNote edited = edit("303", explicitNew, null);
        CaseManagementNote note = edited.note();
        assertThat(note.getDemographic_no()).isEqualTo("303");
        assertThat(note.getEncounter_type()).isEmpty();
        assertThat(billingParameters(edited.request())).containsEntry("demographic_no", "303")
                .doesNotContainKey("demographic_name").containsEntry("appointment_no", "0");
        assertThat(EncounterPatientContext.findEncounter(request("303"), "303")).isNull();
        assertThat(EncounterPatientContext.findEncounter(request("202"), "202").patientFirstName).isEqualTo("Bob");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "9001, NULL, 9001, 2026-10-15",
            "9002, NULL, 0, TODAY",
            "9004, NULL, 0, TODAY",
            "9001, 9003, 9003, 2026-10-16",
            "9002, 9003, 9003, 2026-10-16",
            "9001, 9002, 0, TODAY",
            "9001, 9004, 0, TODAY"
    }, nullValues = "NULL")
    void shouldValidateBillingAppointmentOwnershipAndDateWithoutMutatingCachedMetadata(
            String cachedAppointment, String requestedAppointment, String expectedAppointment, String expectedDate) throws Exception {
        EctSessionBean original = metadata("101", "Alice", "Adams", cachedAppointment, "telephone");
        original.appointmentDate = "1900-01-01";
        EncounterPatientContext.rememberEncounter(request("101"), original);
        String before = java.time.LocalDate.now().toString();
        EditedNote edited = edit("101", true, null, requestedAppointment);
        String after = java.time.LocalDate.now().toString();
        Map<String, String> billing = billingParameters(edited.request());
        assertThat(billing).containsEntry("demographic_no", "101").doesNotContainKey("demographic_name")
                .containsEntry("appointment_no", expectedAppointment);
        if (expectedDate.equals("TODAY")) {
            assertThat(billing.get("appointment_date")).isIn(before, after);
            assertThat(billing.get("appointment_date")).isNotEqualTo("2025-02-20").isNotEqualTo("1900-01-01");
        } else {
            assertThat(billing).containsEntry("appointment_date", expectedDate);
        }
        assertThat(edited.note().getEncounter_type()).isEqualTo("telephone");
        EctSessionBean saved = EncounterPatientContext.findEncounter(edited.request(), "101");
        assertThat(saved.appointmentNo).isEqualTo(cachedAppointment);
        assertThat(saved.appointmentDate).isEqualTo("1900-01-01");
        assertThat(saved.patientFirstName).isEqualTo("Alice");
        assertThat(original.appointmentNo).isEqualTo(cachedAppointment);
        assertThat(original.appointmentDate).isEqualTo("1900-01-01");
        EctSessionBean b = EncounterPatientContext.findEncounter(edited.request(), "202");
        assertThat(b.appointmentNo).isEqualTo("9002");
        assertThat(b.patientFirstName).isEqualTo("Bob");
    }

    @Test
    void shouldSendTheAppointmentsStartTimeToBilling_whenTheEditorBelongsToAnAppointment() throws Exception {
        registerAppointment(9001, 101, "2026-10-15");
        appointments.find(9001).setStartTime(java.sql.Time.valueOf("14:05:00"));

        assertThat(billingParameters(edit("101", true, null).request()))
                .containsEntry("appointment_no", "9001").containsEntry("start_time", "14:05");
    }

    @Test
    void shouldSendTheTimeOfDayOnA24HourClockToBilling_whenThereIsNoAppointment() throws Exception {
        EncounterPatientContext.rememberEncounter(request("101"), metadata("101", "Alice", "Adams", "0", "telephone"));
        var clock = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
        String before = java.time.LocalTime.now().format(clock);
        Map<String, String> billing = billingParameters(edit("101", true, null).request());
        String after = java.time.LocalTime.now().format(clock);

        assertThat(billing).containsEntry("appointment_no", "0");
        assertThat(billing.get("start_time")).isIn(before, after);
    }

    @Test
    void shouldSendTheBillingLinkOfItsOwnPatient_whenAnIssueChangeShowsTheEditorAgain() throws Exception {
        CaseManagementIssueDAO patientIssues = createAndRegisterMock(CaseManagementIssueDAO.class);
        when(manager.canWriteIssue(any(), any(), anyInt())).thenReturn(true);
        List<MockHttpServletRequest> completed = new ArrayList<>();
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            for (String patient : new String[]{"101", "202"}) {
                MockHttpServletRequest request = request(patient);
                Issue catalogue = new Issue();
                catalogue.setId(51L);
                CaseManagementIssue issue = new CaseManagementIssue();
                issue.setId(Long.valueOf(patient));
                issue.setDemographic_no(Integer.valueOf(patient));
                issue.setIssue(catalogue);
                issue.setIssue_id(catalogue.getId());
                when(patientIssues.findById(issue.getId())).thenReturn(issue);
                CheckBoxBean listed = new CheckBoxBean();
                listed.setIssue(issue);
                CaseManagementEntryFormBean editor = new CaseManagementEntryFormBean();
                editor.setIssueCheckList(new ArrayList<>(List.of(listed)));
                session.setAttribute("caseManagementEntryForm" + patient, editor);
                request.setParameter("caseIssueId", patient + ":51");
                request.setParameter("issueResolved", "true");

                CaseManagementIssueController issueController = newController(
                        CaseManagementIssueController.class, manager, locks, security, issueLists);
                assertThat(issueController.issueChange(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

                assertThat(session.getAttribute("billing_url")).isNull();
                completed.add(request);
            }
        }
        assertThat(billingParameters(completed.get(0))).containsEntry("demographic_no", "101")
                .doesNotContainKey("demographic_name").containsEntry("appointment_no", "9001");
        assertThat(billingParameters(completed.get(1))).containsEntry("demographic_no", "202")
                .doesNotContainKey("demographic_name").containsEntry("appointment_no", "9002");
    }

    @Test
    void shouldBindANewNoteToOnlyItsOwnCachedAppointment() {
        for (String patient : new String[]{"101", "202", "101"}) {
            MockHttpServletRequest request = request(patient);
            CaseManagementNote note = new CaseManagementNote();
            note.setDemographic_no(patient);
            ReflectionTestUtils.invokeMethod(ReflectionTestUtils.getField(action(request), "support"), "bindNoteAppointment", request, note);
            assertThat(note.getAppointmentNo()).isEqualTo(patient.equals("101") ? 9001 : 9002);
        }
        verify(appointments, times(2)).find(9001);
        verify(appointments).find(9002);
    }

    @Test
    void shouldPreferAnExplicitOwnedAppointmentAndRejectAnExplicitForeignAppointment() {
        MockHttpServletRequest request = request("101");
        CaseManagementNote note = new CaseManagementNote();
        note.setDemographic_no("101");
        request.setParameter("appointmentNo", "9003");
        ReflectionTestUtils.invokeMethod(ReflectionTestUtils.getField(action(request), "support"), "bindNoteAppointment", request, note);
        assertThat(note.getAppointmentNo()).isEqualTo(9003);
        request.setParameter("appointmentNo", "9002");
        ReflectionTestUtils.invokeMethod(ReflectionTestUtils.getField(action(request), "support"), "bindNoteAppointment", request, note);
        assertThat(note.getAppointmentNo()).isZero();
        assertThat(EncounterPatientContext.findEncounter(request, "101").appointmentNo).isEqualTo("9001");
    }

    @Test
    void shouldKeepExistingNoteAppointmentWithoutQueryingOrUsingCachedVisit() {
        CaseManagementNote existing = new CaseManagementNote();
        existing.setId(501L);
        existing.setDemographic_no("101");
        existing.setAppointmentNo(42);
        MockHttpServletRequest request = request("101");
        request.setParameter("appointmentNo", "9003");
        ReflectionTestUtils.invokeMethod(ReflectionTestUtils.getField(action(request), "support"), "bindNoteAppointment", request, existing);
        assertThat(existing.getAppointmentNo()).isEqualTo(42);
        verifyNoInteractions(appointments);
    }

    @Test
    void shouldReleaseNothing_whenTheCleanupNamesNoPatient() {
        session.setAttribute(ChartSessionKeys.lastSavedNoteText("101"), "101's last eChart text");
        session.setAttribute(ChartSessionKeys.draftRestoring("101"), "true");

        // Missing, blank, zero, not a number, too long: no chart to release, and no 500.
        for (String patient : new String[]{null, "", "0", "abc", "99999999999"}) {
            action(request(patient)).cleanup(request(patient), response);
        }

        assertThat(session.getAttribute(ChartSessionKeys.lastSavedNoteText("101"))).isEqualTo("101's last eChart text");
        assertThat(session.getAttribute(ChartSessionKeys.draftRestoring("101"))).isEqualTo("true");
    }

    @Test
    void shouldCleanupOnlyTheClosingPatientsFormAndCachedMetadata_whenOnePatientIsNamed() {
        Object formA = new Object();
        Object formB = new Object();
        session.setAttribute("caseManagementEntryForm101", formA);
        session.setAttribute("caseManagementEntryForm202", formB);
        for (String patient : new String[]{"101", "202"}) {
            session.setAttribute(ChartSessionKeys.lastSavedNoteText(patient), patient + "'s last eChart text");
            session.setAttribute(ChartSessionKeys.draftRestoring(patient), "true");
        }
        MockHttpServletRequest request = request("101");
        action(request).cleanup(request, response);
        assertThat(session.getAttribute("caseManagementEntryForm101")).isNull();
        assertThat(session.getAttribute("caseManagementEntryForm202")).isSameAs(formB);
        // The closing chart's saved-note text and restore signal leave the session with it; the
        // other open chart keeps its own.
        assertThat(session.getAttribute(ChartSessionKeys.lastSavedNoteText("101"))).isNull();
        assertThat(session.getAttribute(ChartSessionKeys.draftRestoring("101"))).isNull();
        assertThat(session.getAttribute(ChartSessionKeys.lastSavedNoteText("202"))).isEqualTo("202's last eChart text");
        assertThat(session.getAttribute(ChartSessionKeys.draftRestoring("202"))).isEqualTo("true");
        assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
        EctSessionBean remaining = EncounterPatientContext.findEncounter(request, "202");
        assertThat(remaining.patientFirstName).isEqualTo("Bob");
        assertThat(remaining.encType).isEqualTo("office");
        assertThat(remaining.appointmentNo).isEqualTo("9002");
    }

    private static final String PAGE = "6f0c7e1a-1111-4222-8333-00000000000a";

    /** The editor a chart page rendered, after the page moved it on to its second note. */
    private CaseManagementEntryFormBean chartWindow(String patient) throws Exception {
        var request = request(patient);
        request.setParameter("encounterDraftEditor", PAGE + ".1");
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }
        return (CaseManagementEntryFormBean) session.getAttribute("caseManagementEntryForm" + patient);
    }

    private void closeWindow(String patient, String editor) {
        var request = request(patient);
        request.setParameter("encounterDraftEditor", editor);
        action(request).cleanup(request, response);
        // The other windows of this login may still show the chart.
        assertThat(EncounterPatientContext.findEncounter(request, patient)).isNotNull();
    }

    /** A window's farewell can arrive after the same window has loaded its chart again. */
    @ParameterizedTest
    @CsvSource({PAGE + ",true", PAGE + ".1,true", PAGE + ".7,true",
            "6f0c7e1a-1111-4222-8333-00000000000b,false", "6f0c7e1a,false", "'',false"})
    void shouldReleaseOnlyTheClosedPagesOwnEditor_whenItsWindowCloses(String editor, boolean released) throws Exception {
        var form = chartWindow("101");

        closeWindow("101", editor);

        assertThat(session.getAttribute("caseManagementEntryForm101")).isSameAs(released ? null : form);
    }

    @ParameterizedTest
    @ValueSource(strings = {"draft", "restored draft", "text of a refused save"})
    void shouldKeepTheEditor_whenItsWindowClosesWithUnsavedWork(String work) throws Exception {
        var form = chartWindow("101");
        switch (work) {
            case "draft" -> form.trackDraft(41);
            case "restored draft" -> form.setRestoredDraftPending(true);
            default -> form.retainFailedSaveText(form.getCaseNote(), null, "FAKE words that were not saved");
        }

        closeWindow("101", PAGE + ".1");

        assertThat(session.getAttribute("caseManagementEntryForm101")).isSameAs(form);
    }

    @Test
    void shouldNameEachRenderedPageAnew_whenTheChartIsLoadedAgain() throws Exception {
        edit("101", false, null);
        String first = ((CaseManagementEntryFormBean) session.getAttribute("caseManagementEntryForm101")).getPageId();
        edit("101", false, null);
        String second = ((CaseManagementEntryFormBean) session.getAttribute("caseManagementEntryForm101")).getPageId();

        assertThat(first).matches("[0-9a-f-]{36}");
        assertThat(second).matches("[0-9a-f-]{36}").isNotEqualTo(first);
        assertThat(chartWindow("101").getPageId()).as("another note in the same page").isEqualTo(PAGE);
    }

    /** A crashed browser says no farewell. Only an editor that never held anything can be let go of then. */
    @Test
    void shouldForgetLongUnusedEditorsWithNothingInThem_whenAnotherChartIsOpened() throws Exception {
        session.setMaxInactiveInterval(7200);
        long idle = System.currentTimeMillis() - 7_260_000L;
        List<String> names = List.of("Idle", "Used", "SavedNote", "Draft", "Text", "Group");
        for (String name : names) {
            var form = new CaseManagementEntryFormBean();
            ReflectionTestUtils.setField(form, "lastUsed", "Used".equals(name) ? idle + 120_000 : idle);
            if ("SavedNote".equals(name)) form.getCaseNote().setId(501L);
            if ("Draft".equals(name)) form.trackDraft(41);
            if ("Text".equals(name)) form.setCaseNote_note("FAKE words that were not saved");
            if ("Group".equals(name)) form.setGroupNote(true);
            session.setAttribute("caseManagementEntryForm303." + name, form);
        }

        edit("101", false, null);

        assertThat(names).filteredOn(name -> session.getAttribute("caseManagementEntryForm303." + name) != null)
                .containsExactly("Used", "SavedNote", "Draft", "Text", "Group");
    }

    @Test
    void shouldReleaseNeitherPatientsSession_whenCleanupNamesConflictingPatients() {
        Object formA = new Object();
        Object formB = new Object();
        session.setAttribute("caseManagementEntryForm101", formA);
        session.setAttribute("caseManagementEntryForm202", formB);
        MockHttpServletRequest request = request("101");
        request.setParameter("demographic_no", "202");

        action(request).cleanup(request, response);
        assertThat(session.getAttribute("caseManagementEntryForm101")).isSameAs(formA);
        assertThat(session.getAttribute("caseManagementEntryForm202")).isSameAs(formB);
        assertThat(EncounterPatientContext.findEncounter(request, "101")).isNotNull();
        assertThat(EncounterPatientContext.findEncounter(request, "202")).isNotNull();
    }

    @Test
    void shouldForgetOnlyItsOwnPatientsEChartText_whenItsChartIsEdited() throws Exception {
        session.setAttribute(ChartSessionKeys.lastSavedNoteText("101"), "A's last eChart text");
        session.setAttribute(ChartSessionKeys.lastSavedNoteText("202"), "B's last eChart text");

        edit("202", true, null);

        assertThat(session.getAttribute(ChartSessionKeys.lastSavedNoteText("202"))).isNull();
        // A's next save still removes A's own previous text from A's eChart record (issue #4673).
        assertThat(session.getAttribute(ChartSessionKeys.lastSavedNoteText("101"))).isEqualTo("A's last eChart text");
    }

    @Test
    void shouldHandFiltersOnlyToItsOwnPatientsNoteList_whenItsEditorForwards() throws Exception {
        MockHttpServletRequest request = request("202");
        request.setParameter("note_edit", "new");
        request.setParameter("note_sort", "observation_date_desc");
        request.setParameter("filter_roles", "7");
        request.setParameter("filter_providers", "200");
        request.setParameter("issues", "73");
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        assertThat(session.getAttribute(ChartSessionKeys.noteFilterHandoff("note_sort", "202"))).isEqualTo("observation_date_desc");
        assertThat((String[]) session.getAttribute(ChartSessionKeys.noteFilterHandoff("filter_roles", "202"))).containsExactly("7");
        assertThat((String[]) session.getAttribute(ChartSessionKeys.noteFilterHandoff("filter_provider", "202"))).containsExactly("200");
        assertThat((String[]) session.getAttribute(ChartSessionKeys.noteFilterHandoff("issues", "202"))).containsExactly("73");
        for (String name : new String[]{"note_sort", "filter_roles", "filter_provider", "issues"}) {
            assertThat(session.getAttribute(name)).as("login-wide %s", name).isNull();
            assertThat(session.getAttribute(ChartSessionKeys.noteFilterHandoff(name, "101"))).as("A's %s", name).isNull();
        }
    }

    @Test
    void shouldSignalTheRestoreOnlyForItsOwnPatient_whenADraftIsRestored() throws Exception {
        CaseManagementEntryController action = spy(action(request("101")));
        doReturn("casemgmt/CaseManagementEntry").when(action).edit(any(), any());

        assertThat(action.restore(request("101"), response)).isEqualTo("casemgmt/CaseManagementEntry");

        assertThat(session.getAttribute(ChartSessionKeys.draftRestoring("101"))).isEqualTo("true");
        assertThat(session.getAttribute(ChartSessionKeys.draftRestoring("202"))).isNull();
        assertThat(session.getAttribute("restoring")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"discarded", "replaced", "failed", "no-id", "no-editor"})
    void shouldDetachOnlyTheDiscardedDraft_whenCancellingAClinicEditor(String state) {
        var request = request("101");
        ChartProgramContext.remember(request, "0");
        request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
        var entry = action(request);
        var form = new CaseManagementEntryFormBean();
        form.trackDraft(42);
        form.setRestoredDraftPending(true);
        if (!"no-editor".equals(state)) session.setAttribute(ChartProgramContext.formKey(request, "101"), form);
        if (!"no-id".equals(state)) {
            request.setParameter("encounterDraftId", "42");
            when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        }
        if ("failed".equals(state)) {
            doThrow(new IllegalStateException("discard failed")).when(manager).discardTmpSave("999998", "101", "0", 42);
        }
        if ("replaced".equals(state)) {
            doAnswer(call -> {
                form.trackDraft(43);
                return null;
            }).when(manager).discardTmpSave("999998", "101", "0", 42);
        }

        assertThat(entry.cancel(request, response)).isEqualTo("casemgmt/close");

        // An editor that names no draft has none, and leaves those of other editors alone.
        verify(manager, never()).deleteTmpSave(any(), any(), any());
        if ("no-id".equals(state)) verify(manager, never()).discardTmpSave(any(), any(), any(), anyInt());
        else verify(manager).discardTmpSave("999998", "101", "0", 42);
        if ("discarded".equals(state)) assertThat(form.selectedDraftId()).isNull();
        else assertThat(form.selectedDraftId()).isEqualTo("replaced".equals(state) ? 43 : 42);
        assertThat(form.isRestoredDraftPending()).isEqualTo(!"discarded".equals(state));
    }

    /** Leaving an editor removes the draft it stored last, also when the page never heard of that draft. */
    @ParameterizedTest
    @CsvSource({"'',0,0", "'',43,43", "42,43,43", "42,0,42"})
    void shouldRemoveOnlyTheDraftOfItsOwnEditor_whenCancelling(String posted, int stored, int removed) {
        var request = request("101");
        ChartProgramContext.remember(request, "0");
        request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
        request.setParameter("encounterDraftId", posted);
        request.setParameter("encounterDraftEditor", "6f0c7e1a-1111-4222-8333-000000000001");
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        if (stored > 0) EncounterEditorDraft.of(request, "101").replace("", _ -> stored);
        var entry = action(request);

        assertThat(entry.cancel(request, response)).isEqualTo("casemgmt/close");

        if (removed > 0) verify(manager).discardTmpSave("999998", "101", "0", removed);
        else verify(manager, never()).discardTmpSave(any(), any(), any(), anyInt());
        verify(manager, never()).deleteTmpSave(any(), any(), any());
    }

    @Test
    void shouldKeepTheDraft_whenCancellingOutsideThePatientProgramDomain() {
        var request = request("101");
        ChartProgramContext.remember(request, "0");
        request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
        request.setParameter("encounterDraftId", "42");
        var entry = action(request);
        var form = new CaseManagementEntryFormBean();
        form.trackDraft(42);
        form.setRestoredDraftPending(true);
        String key = ChartProgramContext.formKey(request, "101");
        session.setAttribute(key, form);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(false);

        assertThat(entry.cancel(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(403);
        verify(manager).isClientInProgramDomain("999998", "101");
        verifyNoMoreInteractions(manager);
        assertThat(session.getAttribute(key)).isSameAs(form);
        assertThat(form.selectedDraftId()).isEqualTo(42);
        assertThat(form.isRestoredDraftPending()).isTrue();
    }

    private record EditedNote(CaseManagementNote note, MockHttpServletRequest request) { }

    @Test
    void shouldRetainEachProgramsUnsavedForm_whenTheSamePatientOpensInTwoPrograms() throws Exception {
        MockHttpServletRequest first = request("101");
        io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.remember(first, "11");
        first.setParameter("note_edit", "new");
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(first).edit(first, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }
        String firstKey = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(first, "101");
        CaseManagementEntryFormBean firstForm = (CaseManagementEntryFormBean) session.getAttribute(firstKey);
        firstForm.getCaseNote().setNote("Unsaved first-program draft");

        MockHttpServletRequest second = request("101");
        io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.remember(second, "22");
        second.setParameter("note_edit", "new");
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(second).edit(second, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }
        String secondKey = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(second, "101");
        CaseManagementEntryFormBean secondForm = (CaseManagementEntryFormBean) session.getAttribute(secondKey);
        secondForm.getCaseNote().setNote("Unsaved second-program draft");

        assertThat(secondKey).isNotEqualTo(firstKey);
        assertThat(firstForm).isNotSameAs(secondForm);
        assertThat(firstForm.getCaseNote().getNote()).isEqualTo("Unsaved first-program draft");
        assertThat(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.resolve(first)).isEqualTo("11");
        assertThat(secondForm.getCaseNote().getNote()).isEqualTo("Unsaved second-program draft");
        assertThat(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.resolve(second)).isEqualTo("22");
        assertThat(session.getAttribute(firstKey)).isSameAs(firstForm);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRestorePopulatedChartDraftsWithoutLosingTheirDataOrMixingWindowState_afterSessionSerialization(
            boolean samePatient) throws Exception {
        var linkDao = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        MockHttpServletRequest firstRequest = request("101");
        MockHttpServletRequest secondRequest = request(samePatient ? "101" : "202");
        ChartProgramContext.remember(firstRequest, "11");
        ChartProgramContext.remember(secondRequest, "22");
        String firstKey = ChartProgramContext.formKey(firstRequest, "101");
        String secondKey = ChartProgramContext.formKey(secondRequest, samePatient ? "101" : "202");
        CaseManagementEntryFormBean first = populatedSessionForm("101", "11", 501L, linkDao);
        CaseManagementEntryFormBean second = populatedSessionForm(samePatient ? "101" : "202", "22", 602L, linkDao);
        Map<String, CaseManagementEntryFormBean> windows = new LinkedHashMap<>();
        windows.put(firstKey, first);
        windows.put(secondKey, second);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(windows);
        }

        Map<?, ?> restored;
        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = (Map<?, ?>) input.readObject();
        }

        assertThat(restored.keySet()).isEqualTo(windows.keySet());
        CaseManagementEntryFormBean restoredFirst = (CaseManagementEntryFormBean) restored.get(firstKey);
        CaseManagementEntryFormBean restoredSecond = (CaseManagementEntryFormBean) restored.get(secondKey);
        assertRestoredSessionForm(restoredFirst, first);
        assertRestoredSessionForm(restoredSecond, second);
        assertThat(restoredFirst).isNotSameAs(restoredSecond);
        restoredFirst.getCaseNote().setNote("Changed only in the restored first window");
        restoredFirst.getCpp().setReminders("Changed first-window reminder");
        restoredFirst.getGroupNoteClientIds()[0] = "303";
        restoredFirst.getIssueCheckList().getFirst().getIssueDisplay().certain = "uncertain";
        assertThat(restoredSecond).usingRecursiveComparison()
                .ignoringFieldsMatchingRegexes("(^|.*\\.)caseManagementNoteLinkDao$").isEqualTo(second);
        assertThat(first.getCaseNote().getNote()).contains("11").contains("\r\n").endsWith("  ");
        assertThat(first.getCpp().getReminders()).isEqualTo("Reminder 11");
        assertThat(first.getGroupNoteClientIds()).containsExactly("101", "202");
        verify(linkDao).getLastLinkByNote(501L);
        verify(linkDao).getLastLinkByNote(602L);
        verifyNoMoreInteractions(linkDao);
    }

    private CaseManagementEntryFormBean populatedSessionForm(String patient, String program, long noteId,
                                                              CaseManagementNoteLinkDAO linkDao) {
        String raw = "  FAKE unsaved " + patient + "/" + program + "\r\n<literal>& Ω  ";
        CaseManagementNote note = new CaseManagementNote();
        note.setId(noteId);
        note.setUuid("session-" + patient + "-" + program);
        note.setDemographic_no(patient);
        note.setProviderNo("999998");
        note.setProgram_no(program);
        note.setNote(raw);
        note.setHistory("Saved history " + program);
        note.setObservation_date(new Date(1_700_000_000_000L + noteId));
        note.setUpdate_date(new Date(1_700_000_001_000L + noteId));
        note.setCreate_date(new Date(1_699_999_000_000L + noteId));
        note.setRevision("2");
        note.setReporter_caisi_role("701");
        note.setReporter_program_team("73");
        note.setBilling_code("A001");
        note.setIncludeissue(false);
        note.setPosition(3);
        note.setEncounter_type("telephone");
        note.setAppointmentNo((int) noteId + 9000);
        note.setHourOfEncounterTime(2);
        note.setMinuteOfEncounterTime(17);
        note.setHourOfEncTransportationTime(null);
        note.setMinuteOfEncTransportationTime(29);
        Provider provider = new Provider("999998", "Session", "doctor", "F", "GP", "Fixture");
        note.setProvider(provider);
        note.setEditors(new ArrayList<>(List.of(provider)));
        Issue catalog = new Issue();
        catalog.setId(noteId + 100);
        catalog.setCode("SESSION" + program);
        catalog.setDescription("Existing issue " + program);
        catalog.setRole("doctor");
        CaseManagementIssue existing = new CaseManagementIssue();
        existing.setId(noteId + 200);
        existing.setDemographic_no(Integer.valueOf(patient));
        existing.setIssue_id(catalog.getId());
        existing.setIssue(catalog);
        existing.setProgram_id(Integer.valueOf(program));
        existing.setCertain(true);
        existing.setMajor(true);
        note.getIssues().add(existing);
        existing.getNotes().add(note);
        CheckBoxBean selected = new CheckBoxBean();
        selected.setIssue(existing);
        selected.setChecked("on");
        selected.setUsed(true);
        var display = selected.getIssueDisplay();
        display.codeType = "system";
        display.code = catalog.getCode();
        display.description = catalog.getDescription();
        display.location = "local";
        display.acute = "chronic";
        display.certain = "certain";
        display.major = "major";
        display.resolved = "unresolved";
        display.role = "doctor";
        display.priority = "high";
        display.sortOrderId = 3;
        display.setWriteAccess(false);
        Issue pendingCatalog = new Issue();
        pendingCatalog.setId(noteId + 300);
        pendingCatalog.setCode("PENDING" + program);
        pendingCatalog.setDescription("New issue " + program);
        CheckIssueBoxBean pending = new CheckIssueBoxBean();
        pending.setIssue(pendingCatalog);
        pending.setCommunity(true);
        CaseManagementNoteExt extension = new CaseManagementNoteExt();
        extension.setId(noteId + 400);
        extension.setNoteId(noteId);
        extension.setKeyVal(CaseManagementNoteExt.TREATMENT);
        extension.setValue("Treatment <literal> " + program);
        extension.setDateValue(new Date(1_700_000_000_000L));
        note.getExtend().add(extension);
        CaseManagementNoteLink link = new CaseManagementNoteLink(CaseManagementNoteLink.DOCUMENT, noteId + 500, noteId);
        link.setId(noteId + 600);
        link.setOtherId("Document " + program);
        when(linkDao.getLastLinkByNote(noteId)).thenReturn(link);
        assertThat(note.isDocumentNote()).isTrue(); // Populate the real nontransient link cache before passivation.
        CaseManagementCPP cpp = new CaseManagementCPP();
        cpp.setId(noteId + 700);
        cpp.setDemographic_no(patient);
        cpp.setProviderNo("999998");
        cpp.setSocialHistory("Social " + program);
        cpp.setFamilyHistory("Family " + program);
        cpp.setMedicalHistory("Medical " + program);
        cpp.setOngoingConcerns("Concern " + program);
        cpp.setReminders("Reminder " + program);
        cpp.setRiskFactors("Risk " + program);
        cpp.setOtherSupportSystems("Support " + program);
        cpp.setPrimaryPhysician("Physician " + program);
        cpp.setPrimaryCounsellor("Counsellor " + program);
        cpp.setPastMedications("Medication " + program);
        cpp.setOtherFileNumber("File " + program);
        cpp.setUpdate_date(new Date(1_700_000_000_000L));
        CaseManagementEntryFormBean form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        form.setCaseNote_note(raw);
        form.setCaseNote_history(note.getHistory());
        form.setCpp(cpp);
        form.setIssueCheckList(new ArrayList<>(List.of(selected)));
        form.setNewIssueCheckList(new CheckIssueBoxBean[]{pending});
        form.setNewIssueList(new ArrayList<>(List.of(pendingCatalog)));
        form.setDemoNo(patient);
        form.setDemographicNo(patient);
        form.setDemoName("FAKE patient " + patient);
        form.setProviderNo("999998");
        form.setProgramNo(program);
        form.setNoteId(Long.toString(noteId));
        form.setObservation_date("14-Oct-2026 10:00");
        form.setAppointmentNo(Integer.toString(note.getAppointmentNo()));
        form.setAppointmentDate("2026-10-14");
        form.setStart_time("10:00");
        form.setApptProvider("999998");
        form.setProviderview("999998");
        form.setBillRegion("ON");
        form.setGroupNote(true);
        form.setGroupNoteClientIds(new String[]{"101", "202"});
        form.setGroupNoteTotalAnonymous(3);
        form.setHourOfEncounterTime(2);
        form.setMinuteOfEncounterTime(17);
        form.setHourOfEncTransportationTime(null);
        form.setMinuteOfEncTransportationTime(29);
        form.setSign("persist");
        form.setIncludeIssue("on");
        form.setMethod("save");
        form.setChain("list");
        form.setShowList("all");
        form.setSearString("Issue search " + program);
        form.setDeleteId("1");
        form.setLineId("0");
        return form;
    }

    private void assertRestoredSessionForm(CaseManagementEntryFormBean restored, CaseManagementEntryFormBean original) {
        assertThat(restored).isNotSameAs(original).usingRecursiveComparison()
                .ignoringFieldsMatchingRegexes("(^|.*\\.)caseManagementNoteLinkDao$").isEqualTo(original);
        CaseManagementNote note = restored.getCaseNote();
        CaseManagementIssue issue = restored.getIssueCheckList().getFirst().getIssue();
        assertThat(note.getIssues()).singleElement().isSameAs(issue);
        assertThat(issue.getNotes()).singleElement().isSameAs(note);
        assertThat(note.getEditors()).singleElement().isSameAs(note.getProvider());
        assertThat(restored.getNewIssueList()).singleElement().isSameAs(restored.getNewIssueCheckList()[0].getIssue());
        assertThat(note.getExtend()).singleElement().satisfies(extension -> {
            assertThat(extension.getNoteId()).isEqualTo(note.getId());
            assertThat(extension.getValue()).contains(restored.getProgramNo());
        });
        assertThat(note.isDocumentNote()).isTrue(); // A restored cache must not call the transient DAO again.
        assertThat(ReflectionTestUtils.getField(note, "caseManagementNoteLinkDao")).isNull();
        assertThat(restored.getHourOfEncTransportationTime()).isNull();
        assertThat(note.getHourOfEncTransportationTime()).isNull();
    }

    private EditedNote edit(String patient, boolean explicitNew, String encounterType) throws Exception {
        return edit(patient, explicitNew, encounterType, null);
    }

    @Test
    void shouldNotAuditANote_whenTheChartOpensOnANewUnsavedNote() throws Exception {
        MockHttpServletRequest request = request("202");
        request.setParameter("note_edit", "new");
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        // Nothing was read or changed: there is no note yet. The row used to be written as
        // edit/CME note with the text "null" as its note id and the generated note text as data.
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(
                org.mockito.ArgumentMatchers.nullable(String.class), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq(io.github.carlos_emr.carlos.log.LogConst.CON_CME_NOTE),
                org.mockito.ArgumentMatchers.nullable(String.class), org.mockito.ArgumentMatchers.nullable(String.class),
                org.mockito.ArgumentMatchers.nullable(String.class), org.mockito.ArgumentMatchers.nullable(String.class)),
                never());
    }

    @Test
    void shouldAuditOpeningASavedNoteForEditingWithoutItsText_whenTheChartLoadsTheLastUnsignedNote() throws Exception {
        MockHttpServletRequest request = request("101");
        request.setRemoteAddr("192.0.2.7");
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setUuid("0b4c6f6e-7f1d-4c58-9a0e-2f1f5f2a9d11");
        original.setDemographic_no("101");
        original.setProgram_no("7");
        original.setNote("Existing unsigned clinical note");
        original.setHistory("Existing clinical history");
        when(manager.getLastSaved(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("101"),
                org.mockito.ArgumentMatchers.eq("999998"))).thenReturn(original);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(manager.filterNotes(org.mockito.ArgumentMatchers.eq(login), org.mockito.ArgumentMatchers.eq("999998"),
                org.mockito.ArgumentMatchers.eq(List.of(original)), org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(original));

        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        // The saved note that was loaded into the editor, its patient and the client address.
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog("999998",
                io.github.carlos_emr.carlos.log.LogConst.EDIT, io.github.carlos_emr.carlos.log.LogConst.CON_CME_NOTE,
                "501", "192.0.2.7", "101", "uuid=0b4c6f6e-7f1d-4c58-9a0e-2f1f5f2a9d11; signed=false; issues=0"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSelectTheCorrectUnsignedNoteWithoutRestoringUncapturedDrafts_whenTheEditorHasNoExplicitNote(
            boolean captured) throws Exception {
        MockHttpServletRequest request = request("101");
        String expectedProgram = captured ? "22" : "0";
        if (captured) ChartProgramContext.remember(request, "22");
        String formKey = ChartProgramContext.formKey(request, "101");
        request.setParameter("programId", "7");
        request.setParameter("providerNo", "888888");
        EctProgramManager programs = mock(EctProgramManager.class);
        when(programs.getProgramBeans("999998", null)).thenReturn(List.of(
                new LabelValueBean("Authenticated default", "11"), new LabelValueBean("Captured program", "22")));
        when(programs.getDefaultProgramId("999998")).thenReturn(11);
        WebApplicationContext context = mock(WebApplicationContext.class);
        when(context.getBean("ectProgramManager")).thenReturn(programs);
        session.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("101");
        original.setProgram_no(expectedProgram);
        original.setNote("Existing unsigned clinical note");
        original.setHistory("Existing clinical history");
        when(manager.getLastSaved(expectedProgram, "101", "999998")).thenReturn(original);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(manager.filterNotes(login, "999998", List.of(original), captured ? expectedProgram : null)).thenReturn(List.of(original));

        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        verify(manager).getLastSaved(expectedProgram, "101", "999998");
        assertThat(ChartProgramContext.formKey(request, "101")).isEqualTo(formKey);
        CaseManagementEntryFormBean rendered = (CaseManagementEntryFormBean) session.getAttribute(formKey);
        assertThat(rendered.getCaseNote().getId()).isEqualTo(501L);
        assertThat(rendered.getCaseNote().getProgram_no()).isEqualTo(expectedProgram);
        assertThat(rendered.isRestoredDraftPending()).isFalse();
        assertThat(request.getAttribute("noteId")).isEqualTo("501");
        if (captured) {
            verifyNoInteractions(programs);
        } else {
            assertThat(ChartProgramContext.resolve(request)).isNull();
            verify(manager).getTmpSave("999998", "101", null);
            verify(manager, never()).getTmpSave("999998", "101", "11");
        }
    }

    @ParameterizedTest
    @CsvSource({"false,false,false", "true,false,false", "false,true,false", "true,true,false",
            "false,false,true", "true,false,true", "false,true,true", "true,true,true"})
    void shouldPublishFinalEditorNoteIdentity_whenSelectingUnsignedFallbackOrReplacingALockedNote(
            boolean explicit, boolean locked, boolean refresh) throws Exception {
        MockHttpServletRequest request = request("101");
        io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.remember(request, "11");
        if (explicit) {
            request.setParameter("noteId", "501");
            var sibling = new io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave();
            if (refresh) request.setParameter("forceNote", "true");
            sibling.setNoteId(refresh ? 501 : 502);
            sibling.setNote("Other window");
            when(manager.getTmpSave("999998", "101", "11")).thenReturn(sibling);
        }
        if (refresh) request.setParameter("previousNoteId", "501");
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("101");
        original.setProgram_no("11");
        original.setNote("Existing unsigned clinical note");
        original.setHistory("Existing history");
        when(manager.getNote("501")).thenReturn(original);
        when(manager.getLastSaved("11", "101", "999998")).thenReturn(original);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(manager.filterNotes(login, "999998", List.of(original), "11")).thenReturn(List.of(original));
        if (locked) {
            io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock otherLock =
                    new io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock();
            otherLock.setId(55L);
            otherLock.setNoteId(501L);
            otherLock.setProviderNo("888888");
            otherLock.setSessionId("another-session");
            // The other provider's editor is open: it renewed its lock a moment ago.
            otherLock.setLockAcquired(new java.util.Date());
            when(locks.findByNoteDemo(101, 501L)).thenReturn(otherLock);
        }
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            var entry = action(request);
            assertThat(entry.edit(request, response))
                    .isEqualTo(refresh && locked ? null : "casemgmt/CaseManagementEntry");
            if (refresh && locked) assertThat(response.getStatus()).isEqualTo(409);
        }
        if (refresh && locked) {
            verify(locks, never()).removeForSession(any(), any(), any(), any());
            assertThat(openEditors()).isEmpty();
            return;
        }
        CaseManagementEntryFormBean rendered = (CaseManagementEntryFormBean) session.getAttribute(
                io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(request, "101"));
        String expected = locked ? "0" : "501";
        assertThat(request.getAttribute("noteId")).isEqualTo(expected);
        assertThat(rendered.getCaseNote().getId()).isEqualTo(locked ? null : 501L);
        if (!explicit) assertThat(request.getParameter("noteId")).isNull();
        verify(locks, never()).removeForSession(any(), any(), any(), any());
        var cached = (io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock101");
        String marker = io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys.noteLockedElsewhere("101");
        if (locked) {
            // The new note opened in its place is this provider's own editor, with its own lock
            // (#6992): the other provider's lock is neither cached nor changed.
            assertThat(cached.getNoteId()).isZero();
            assertThat(cached.getProviderNo()).isEqualTo("999998");
            assertThat(cached.getSessionId()).isEqualTo(session.getId());
            assertThat(cached.isLocked()).isFalse();
            verify(locks).persist(cached);
            verify(locks, never()).claimIdle(any(), any(), any(), any(), any(), any(), any(), any());
            assertThat(session.getAttribute(marker)).isEqualTo(Boolean.TRUE);
        } else {
            assertThat(cached.getNoteId()).isEqualTo(501L);
            assertThat(session.getAttribute(marker)).isNull();
        }
    }

    /** The classic editor's "Edit" is a link: reading a note there must not keep colleagues out of it. */
    @ParameterizedTest
    @CsvSource({"GET,free", "GET,idle", "GET,otherWindow", "POST,free", "GET,own"})
    void shouldOnlyLookAtTheLock_whenASavedNoteIsOpenedByLink(String verb, String state) throws Exception {
        MockHttpServletRequest request = request("101");
        request.setMethod(verb);
        ChartProgramContext.remember(request, "11");
        request.setParameter("noteId", "501");
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("101");
        original.setProgram_no("11");
        original.setNote("Text saved before histories were kept");
        when(manager.getNote("501")).thenReturn(original);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(manager.filterNotes(login, "999998", List.of(original), "11")).thenReturn(List.of(original));
        var stored = new io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock();
        stored.setId(55L);
        stored.setNoteId(501L);
        stored.setProviderNo("idle".equals(state) ? "888888" : "999998");
        stored.setSessionId("own".equals(state) ? session.getId() : "another-session");
        stored.setLockAcquired(new java.util.Date(System.currentTimeMillis() - ("idle".equals(state) ? 3_600_000L : 0L)));
        if (!"free".equals(state)) when(locks.findByNoteDemo(101, 501L)).thenReturn(stored);
        var otherEditorsLock = new io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock();
        session.setAttribute("casemgmtNoteLock101", otherEditorsLock);

        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        boolean link = "GET".equals(verb);
        CaseManagementEntryFormBean rendered = (CaseManagementEntryFormBean) session.getAttribute(
                ChartProgramContext.formKey(request, "101"));
        assertThat(rendered.getCaseNote().getId()).isEqualTo(501L);
        // The first save still carries the original text into the note's history.
        assertThat(rendered.getCaseNote().getHistory()).isEqualTo("Text saved before histories were kept");
        verify(manager, times(link ? 0 : 1)).saveNoteSimple(any());
        verify(manager, times(link ? 0 : 1)).addNewNoteLink(501L);
        verify(locks, times(link ? 0 : 1)).persist(any());
        verify(locks, never()).claimIdle(any(), any(), any(), any(), any(), any(), any(), any());
        verify(locks, never()).renewForSession(any(), any(), any(), any());
        assertThat(rendered.isLockPending()).isEqualTo(link && !"own".equals(state));
        Object cached = session.getAttribute("casemgmtNoteLock101");
        if ("own".equals(state)) assertThat(cached).isSameAs(stored);
        else if (link) assertThat(cached).as("another window's lock stays the one its saves use").isSameAs(otherEditorsLock);
        assertThat(session.getAttribute(ChartSessionKeys.noteLockedElsewhere("101"))).isNull();
    }

    @Test
    void shouldOpenANewNoteInstead_whenTheNoteOpenedByLinkIsBeingEditedElsewhere() throws Exception {
        MockHttpServletRequest request = request("101");
        request.setMethod("GET");
        ChartProgramContext.remember(request, "11");
        request.setParameter("noteId", "501");
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("101");
        original.setProgram_no("11");
        original.setNote("Existing unsigned clinical note");
        original.setHistory("Existing history");
        when(manager.getNote("501")).thenReturn(original);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(manager.filterNotes(login, "999998", List.of(original), "11")).thenReturn(List.of(original));
        var otherLock = new io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock();
        otherLock.setId(55L);
        otherLock.setNoteId(501L);
        otherLock.setProviderNo("888888");
        otherLock.setSessionId("another-session");
        otherLock.setLockAcquired(new java.util.Date());
        when(locks.findByNoteDemo(101, 501L)).thenReturn(otherLock);

        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        CaseManagementEntryFormBean rendered = (CaseManagementEntryFormBean) session.getAttribute(
                ChartProgramContext.formKey(request, "101"));
        assertThat(rendered.getCaseNote().getId()).isNull();
        assertThat(rendered.isLockPending()).isFalse();
        assertThat(session.getAttribute(ChartSessionKeys.noteLockedElsewhere("101"))).isEqualTo(Boolean.TRUE);
        assertThat(((io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock101"))
                .getNoteId()).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldOpenTheChartOnTheRestoredDraft_whenItsNoteIsFreeOrBeingEditedElsewhere(boolean locked) throws Exception {
        MockHttpServletRequest request = request("101");
        ChartProgramContext.remember(request, "11");
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("101");
        original.setProgram_no("11");
        original.setNote("Saved text of the note");
        original.setHistory("Existing history");
        if (!locked) request.setParameter("noteId", "501");
        // This provider closed the chart with an unsaved edit of note 501.
        io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave draft =
                new io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave();
        if (!locked) draft.setId(42);
        draft.setNoteId(501);
        draft.setNote("Unsaved edit of the note");
        when(manager.getTmpSave("999998", "101", "11")).thenReturn(draft);
        when(manager.getNote("501")).thenReturn(original);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(manager.filterNotes(login, "999998", List.of(original), "11")).thenReturn(List.of(original));
        if (locked) {
            io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock otherLock =
                    new io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock();
            otherLock.setId(55L);
            otherLock.setNoteId(501L);
            otherLock.setProviderNo("888888");
            otherLock.setSessionId("another-session");
            otherLock.setLockAcquired(new java.util.Date());
            when(locks.findByNoteDemo(101, 501L)).thenReturn(otherLock);
        }
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            var entry = action(request);
            assertThat(entry.edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
            assertThat(request.getAttribute("encounterDraftId")).isEqualTo(draft.getId());
            assertThat(response.getHeader("X-Carlos-Encounter-Draft-Id")).isEqualTo(locked ? null : "42");
        }

        CaseManagementEntryFormBean rendered = (CaseManagementEntryFormBean) session.getAttribute(
                ChartProgramContext.formKey(request, "101"));
        assertThat(rendered.selectedDraftId()).isEqualTo(draft.getId());
        // Either way the typed text is in the editor. With the note being edited elsewhere it is
        // carried into the new note opened in its place: a blank one would have its first
        // autosave replace the stored draft (#6992).
        assertThat(rendered.getCaseNote().getNote()).isEqualTo("Unsaved edit of the note");
        assertThat(rendered.isRestoredDraftPending()).isTrue();
        assertThat(rendered.getCaseNote().getId()).isEqualTo(locked ? null : 501L);
        assertThat(request.getAttribute("noteId")).isEqualTo(locked ? "0" : "501");
        assertThat(original.getNote()).as("the stored note is not edited in place").isEqualTo("Saved text of the note");
        var cached = (io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock101");
        assertThat(cached.getNoteId()).isEqualTo(locked ? 0L : 501L);
        assertThat(cached.getProviderNo()).isEqualTo("999998");
        assertThat(session.getAttribute(ChartSessionKeys.noteLockedElsewhere("101")))
                .isEqualTo(locked ? Boolean.TRUE : null);
        verify(manager, never()).getLastSaved(any(), any(), any());
    }

    /**
     * The new note opened in place of a note another provider is editing can be saved (#6992), so
     * it must not carry that note's ticked issues or its include-issues setting, and the page has
     * to be told it is a new note. The form is filled from the requested note before the lock is
     * checked; everything that described that note has to be replaced.
     */
    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void shouldTickTheIssuesOfTheNoteInTheEditor_whenTheRequestedNoteIsFreeOrBeingEditedElsewhere(
            boolean locked, boolean currentChart) throws Exception {
        MockHttpServletRequest request = request("101");
        ChartProgramContext.remember(request, "11");
        request.setParameter("noteId", "501");
        session.setAttribute("newCaseManagement", String.valueOf(currentChart));
        Issue hypertension = new Issue();
        hypertension.setId(9L);
        hypertension.setCode("HTN");
        CaseManagementIssue patientIssue = new CaseManagementIssue();
        patientIssue.setId(7L);
        patientIssue.setIssue(hypertension);
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("101");
        original.setProgram_no("11");
        original.setNote("Existing unsigned clinical note");
        original.setHistory("Existing history");
        original.setIncludeissue(true);
        original.getIssues().add(patientIssue);
        when(manager.getNote("501")).thenReturn(original);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(manager.filterNotes(login, "999998", List.of(original), "11")).thenReturn(List.of(original));
        if (locked) {
            io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock otherLock =
                    new io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock();
            otherLock.setId(55L);
            otherLock.setNoteId(501L);
            otherLock.setProviderNo("888888");
            otherLock.setSessionId("another-session");
            otherLock.setLockAcquired(new java.util.Date());
            when(locks.findByNoteDemo(101, 501L)).thenReturn(otherLock);
        }
        // The patient's issue list, as the chart's issue query answers it: one check box per
        // issue, none ticked, a new list on every call.
        doAnswer(call -> {
            List<CheckBoxBean> issues = call.getArgument(2);
            CheckBoxBean box = new CheckBoxBean();
            box.setIssue(patientIssue);
            box.getIssueDisplay().code = "HTN";
            issues.add(box);
            return null;
        }).when(issueLists).addLocalIssues(any(), any(), any(), any(), anyBoolean(), any());
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        CaseManagementEntryFormBean rendered = (CaseManagementEntryFormBean) session.getAttribute(
                ChartProgramContext.formKey(request, "101"));
        assertThat(rendered.getIssueCheckList()).singleElement()
                .satisfies(box -> assertThat(box.getChecked()).isEqualTo(locked ? "off" : "on"));
        assertThat(rendered.getCaseNote().getIssues()).hasSize(locked ? 0 : 1);
        // A new note includes its issues by default; nothing of the locked note decides this.
        assertThat(rendered.getIncludeIssue()).isEqualTo("on");
        assertThat(request.getAttribute("newNote")).isEqualTo(locked ? "true" : "false");
        if (locked) {
            assertThat(request.getAttribute("issueStatusChanged")).isEqualTo("false");
            assertThat(request.getAttribute("noteId")).isEqualTo("0");
            // The new note lists its author as the normal new-note path does.
            verify(manager).getEditors(rendered.getCaseNote());
        }
        assertThat(original.getIssues()).as("the note being edited elsewhere keeps its issues").containsExactly(patientIssue);
    }

    /** Two diagnoses of different coding systems can have the same code. */
    @Test
    void shouldTickTheIssueOfTheNote_whenAnotherDiagnosisHasTheSameCode() throws Exception {
        MockHttpServletRequest request = request("101");
        ChartProgramContext.remember(request, "11");
        request.setParameter("noteId", "501");
        session.setAttribute("newCaseManagement", "false");
        List<CaseManagementIssue> issues = java.util.stream.LongStream.of(8, 9).mapToObj(diagnosis -> {
            Issue catalogue = new Issue();
            catalogue.setId(diagnosis);
            catalogue.setCode("250");
            CaseManagementIssue issue = new CaseManagementIssue();
            issue.setId(diagnosis + 70);
            issue.setIssue_id(diagnosis);
            issue.setIssue(catalogue);
            return issue;
        }).toList();
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("101");
        original.setProgram_no("11");
        original.setNote("FAKE note about the second diagnosis");
        original.setHistory("FAKE history");
        original.getIssues().add(issues.getLast());
        when(manager.getNote("501")).thenReturn(original);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(manager.filterNotes(login, "999998", List.of(original), "11")).thenReturn(List.of(original));
        doAnswer(call -> {
            for (CaseManagementIssue issue : issues) {
                CheckBoxBean box = new CheckBoxBean();
                box.setIssue(issue);
                box.getIssueDisplay().code = "250";
                call.<List<CheckBoxBean>>getArgument(2).add(box);
            }
            return null;
        }).when(issueLists).addLocalIssues(any(), any(), any(), any(), anyBoolean(), any());

        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        CaseManagementEntryFormBean rendered = (CaseManagementEntryFormBean) session.getAttribute(
                ChartProgramContext.formKey(request, "101"));
        assertThat(rendered.getIssueCheckList()).extracting(box -> box.getIssue().getIssue_id() + " " + box.getChecked())
                .containsExactly("8 off", "9 on");
    }

    /** The include-issues setting of the locked note does not follow into the new note. */
    @Test
    void shouldResetIncludeIssues_whenANewNoteReplacesANoteBeingEditedElsewhere() throws Exception {
        MockHttpServletRequest request = request("101");
        ChartProgramContext.remember(request, "11");
        request.setParameter("noteId", "501");
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("101");
        original.setProgram_no("11");
        original.setNote("Existing unsigned clinical note");
        original.setHistory("Existing history");
        original.setIncludeissue(false);
        when(manager.getNote("501")).thenReturn(original);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(manager.filterNotes(login, "999998", List.of(original), "11")).thenReturn(List.of(original));
        io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock otherLock =
                new io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock();
        otherLock.setId(55L);
        otherLock.setNoteId(501L);
        otherLock.setProviderNo("888888");
        otherLock.setSessionId("another-session");
        otherLock.setLockAcquired(new java.util.Date());
        when(locks.findByNoteDemo(101, 501L)).thenReturn(otherLock);
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        CaseManagementEntryFormBean rendered = (CaseManagementEntryFormBean) session.getAttribute(
                ChartProgramContext.formKey(request, "101"));
        assertThat(rendered.getCaseNote().getId()).isNull();
        assertThat(rendered.getIncludeIssue()).isEqualTo("on");
    }

    @ParameterizedTest
    @ValueSource(strings = {"foreign", "missing", "module", "hidden"})
    void shouldRefuseExplicitNoteBeforeInitializingItsHistory_whenItIsOutsideTheChartReadBoundary(String boundary) throws Exception {
        MockHttpServletRequest request = request("101");
        request.setParameter("noteId", "501");
        request.setParameter("forceNote", "true");
        io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.remember(request, "11");
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("foreign".equals(boundary) ? "202" : "101");
        original.setProgram_no("22");
        original.setNote("Original clinical text");
        when(manager.getNote("501")).thenReturn("missing".equals(boundary) ? null : original);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(!"module".equals(boundary));
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(manager.filterNotes(login, "999998", List.of(original), "11"))
                .thenReturn("hidden".equals(boundary) ? List.of() : List.of(original));
        CaseManagementEntryController entry = action(request);

        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(entry.edit(request, response)).isNull();
        }

        assertThat(response.getStatus()).isEqualTo("missing".equals(boundary) ? 404 : 403);
        assertThat(original.getHistory()).isNull();
        assertThat(original.getNote()).isEqualTo("Original clinical text");
        verify(manager, never()).saveNoteSimple(any());
        verify(manager, never()).addNewNoteLink(anyLong());
        assertThat(openEditors()).isEmpty();
    }

    @Test
    void shouldRetainExplicitCrossProgramEditing_whenTheSourceNoteIsVisibleAndOwnedByThisPatient() throws Exception {
        MockHttpServletRequest request = request("101");
        request.setParameter("noteId", "501");
        request.setParameter("forceNote", "true");
        io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.remember(request, "11");
        CaseManagementNote original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("101");
        original.setProgram_no("22");
        original.setHistory("Existing clinical history");
        original.setNote("Existing clinical text");
        when(manager.getNote("501")).thenReturn(original);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(manager.filterNotes(login, "999998", List.of(original), "11")).thenReturn(List.of(original));

        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        CaseManagementEntryFormBean form = (CaseManagementEntryFormBean) session.getAttribute(
                io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(request, "101"));
        assertThat(form.getCaseNote().getId()).isEqualTo(501L);
        assertThat(form.getCaseNote().getProgram_no()).isEqualTo("22");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldPreserveDraftOnlyForCurrentEditorReconciliation_whenRefreshingNewNoteIssues(boolean preserve) throws Exception {
        var request = request("101");
        request.setParameter("note_edit", "new");
        request.setParameter("preserveIssueEditor", Boolean.toString(preserve));
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }
        if (preserve) verify(manager, never()).deleteTmpSave(any(), any(), any());
        else verify(manager).deleteTmpSave(eq("999998"), eq("101"), any());
    }

    @Test
    void shouldRetireOnlyThePreviousSessionOwnedLock_whenChartRefreshOpensAnotherEditor() throws Exception {
        var request = request("101");
        request.setParameter("previousNoteId", "501");
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }
        var order = inOrder(locks);
        order.verify(locks).persist(isA(io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock.class));
        order.verify(locks).removeForSession("999998", 101, 501L, session.getId());
        assertThat(request.getAttribute("noteId")).isEqualTo("0");
        var current = (io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock101");
        assertThat(current.getNoteId()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "absent"})
    void shouldKeepCurrentLock_whenTheChartRefreshKeepsItsEditorOrDoesNotRequestARelease(String previous) throws Exception {
        var request = request("101");
        if (!"absent".equals(previous)) request.setParameter("previousNoteId", previous);
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }
        verify(locks, never()).removeForSession(any(), any(), any(), any());
    }

    @Test
    void shouldRetainPreviousEditor_whenAnotherSessionOfTheSameProviderOwnsTheReplacementLock() throws Exception {
        var request = request("101");
        request.setParameter("previousNoteId", "501");
        var other = new io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock();
        other.setId(55L);
        other.setNoteId(0L);
        other.setProviderNo("999998");
        other.setSessionId("another-session");
        // That other window is open: it renewed its lock a moment ago.
        other.setLockAcquired(new java.util.Date());
        when(locks.findNewNoteLocks(101, "999998")).thenReturn(List.of(other));
        var entry = action(request);
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(entry.edit(request, response)).isNull();
        }
        assertThat(response.getStatus()).isEqualTo(409);
        verify(locks, never()).persist(any());
        verify(locks, never()).claimIdle(any(), any(), any(), any(), any(), any(), any(), any());
        verify(locks, never()).removeForSession(any(), any(), any(), any());
        assertThat(openEditors()).isEmpty();
    }

    @Test
    void shouldTakeOverItsOwnNewNoteLock_whenTheOtherSessionStoppedRenewingIt() throws Exception {
        var request = request("101");
        request.setParameter("previousNoteId", "501");
        var abandoned = new io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock();
        abandoned.setId(55L);
        abandoned.setNoteId(0L);
        abandoned.setDemographicNo(101);
        abandoned.setProviderNo("999998");
        abandoned.setSessionId("a-session-whose-window-is-gone");
        abandoned.setLockAcquired(new java.util.Date(System.currentTimeMillis() - 3_600_000L));
        when(locks.findNewNoteLocks(101, "999998")).thenReturn(List.of(abandoned));
        when(locks.claimIdle(eq(55L), any(), any(), any(), eq("999998"), any(), eq(session.getId()), any())).thenReturn(1);
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }
        // No second row and no "continue in this window?": the lock simply becomes this window's.
        verify(locks, never()).persist(any());
        assertThat(abandoned.getSessionId()).isEqualTo(session.getId());
        assertThat(abandoned.isLockedBySameUser()).isFalse();
        assertThat(session.getAttribute("casemgmtNoteLock101")).isSameAs(abandoned);
        verify(locks).removeForSession("999998", 101, 501L, session.getId());
    }

    @Test
    void shouldPreserveOtherProvidersNewNoteLock_whenOpeningAnIndependentNewNote() throws Exception {
        var request = request("101");
        request.setParameter("previousNoteId", "501");
        var other = new io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock();
        other.setId(55L);
        other.setNoteId(0L);
        other.setProviderNo("888888");
        other.setSessionId("another-session");
        other.setLockAcquired(new java.util.Date());
        // A lookup by patient and note 0 alone used to return whichever provider's row came
        // first. New-note locks are now read per provider, so this one is never consulted.
        when(locks.findByNoteDemo(101, 0L)).thenReturn(other);
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }
        verify(locks).findNewNoteLocks(101, "999998");
        verify(locks, never()).findByNoteDemo(101, 0L);
        verify(locks).persist(argThat((io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock lock) ->
                lock.getNoteId() == 0L && "999998".equals(lock.getProviderNo()) && session.getId().equals(lock.getSessionId())));
        verify(locks).removeForSession("999998", 101, 501L, session.getId());
        verify(locks, times(1)).removeForSession(any(), any(), any(), any());
        assertThat(other.getProviderNo()).isEqualTo("888888");
        assertThat(other.getSessionId()).isEqualTo("another-session");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "bad", "", "9223372036854775808"})
    void shouldRefuseMalformedPreviousEditorIdentity_beforeAnyLockOrNoteMutation(String previous) throws Exception {
        var request = request("101");
        request.setParameter("previousNoteId", previous);
        var entry = action(request);
        assertThat(entry.edit(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(locks, manager);
        assertThat(openEditors()).isEmpty();
    }

    @Test
    void shouldSurfaceLockRetirementFailure_insteadOfAcknowledgingTheChartReplacement() {
        var request = request("101");
        request.setParameter("previousNoteId", "501");
        when(locks.removeForSession("999998", 101, 501L, session.getId()))
                .thenThrow(new IllegalStateException("lock database unavailable"));
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            var entry = action(request);
            assertThatThrownBy(() -> entry.edit(request, response))
                    .isInstanceOf(IllegalStateException.class).hasMessage("lock database unavailable");
        }
        assertThat(openEditors()).isEmpty();
    }

    /** The names under which the session holds the editors of open charts. */
    private List<String> openEditors() {
        return Collections.list(session.getAttributeNames()).stream()
                .filter(name -> name.startsWith("caseManagementEntryForm")).toList();
    }

    private EditedNote edit(String patient, boolean explicitNew, String encounterType, String appointment) throws Exception {
        MockHttpServletRequest request = request(patient);
        if (explicitNew) request.setParameter("note_edit", "new");
        if (encounterType != null) request.setParameter("encType", encounterType);
        if (appointment != null) request.setParameter("appointmentNo", appointment);
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action(request).edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }
        assertThat(session.getAttribute("billing_url")).isNull();
        return new EditedNote(((CaseManagementEntryFormBean) session.getAttribute("caseManagementEntryForm" + patient)).getCaseNote(), request);
    }

    private CaseManagementEntryController action(MockHttpServletRequest request) {
        response = new MockHttpServletResponse();
        when(manager.getDemoName(anyString())).thenReturn("Patient " + request.getParameter("demographicNo"));
        when(manager.getDemoAge(anyString())).thenReturn("40");
        when(manager.getDemoDOB(anyString())).thenReturn("1986-01-01");
        return newController(CaseManagementEntryController.class, manager, locks, security, issueLists);
    }

    private MockHttpServletRequest request(String patient) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/CaseManagementEntry");
        request.setContextPath("/carlos");
        request.setSession(session);
        request.setParameter("demographicNo", patient);
        request.setParameter("from", "casemgmt");
        return request;
    }

    private static EctSessionBean metadata(String patient, String first, String last, String appointment, String type) {
        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = patient;
        bean.patientFirstName = first;
        bean.patientLastName = last;
        bean.providerNo = "999998";
        bean.curProviderNo = "999998";
        bean.appointmentNo = appointment;
        bean.appointmentDate = "2026-10-15";
        bean.encType = type;
        return bean;
    }

    private void registerAppointment(int id, int patient, String date) {
        Appointment appointment = new Appointment();
        appointment.setDemographicNo(patient);
        appointment.setAppointmentDate(java.sql.Date.valueOf(date));
        when(appointments.find(id)).thenReturn(appointment);
        when(appointments.find(Integer.valueOf(id))).thenReturn(appointment);
    }

    private Map<String, String> billingParameters(MockHttpServletRequest request) {
        Map<String, String> values = new HashMap<>();
        String url = (String) request.getAttribute("billing_url");
        assertThat(url).isNotNull();
        String query = URI.create(url).getRawQuery();
        for (String parameter : query.split("&")) {
            String[] parts = parameter.split("=", 2);
            values.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                    URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        return values;
    }
}
