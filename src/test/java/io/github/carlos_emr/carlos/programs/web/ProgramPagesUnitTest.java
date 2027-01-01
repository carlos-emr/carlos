/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.programs.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramStaff;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.dto.ClinicalProgramFormDto;
import io.github.carlos_emr.carlos.programs.dto.ProgramReferralFormDto;
import io.github.carlos_emr.carlos.programs.service.ClinicalProgramManager;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The pages of the clinical programs: their addresses, rights and forms. */
@Tag("unit")
class ProgramPagesUnitTest {

    private static final String LIST = "/WEB-INF/jsp/programs/programAdminList.jsp";
    private static final String FORM = "/WEB-INF/jsp/programs/programAdminForm.jsp";
    private static final String REFERRAL = "/WEB-INF/jsp/programs/programReferralForm.jsp";
    private static final String WAITLIST = "/WEB-INF/jsp/programs/programWaitlist.jsp";

    private final ClinicalProgramManager programs = mock(ClinicalProgramManager.class);
    private final ProgramReferralManager referrals = mock(ProgramReferralManager.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ProgramAdminController admin = new ProgramAdminController(programs, providers, mock(SiteDao.class), rights);
    private final ProgramReferralController referral = new ProgramReferralController(referrals, programs);
    private final ProgramReportController report = new ProgramReportController(referrals);
    private final ProgramWaitlistController waitlist = new ProgramWaitlistController(referrals, rights);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (pages != null) {
            pages.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"list,r", "edit,w", "save,w", "activate,w", "deactivate,w", "addStaff,w", "removeStaff,w"})
    void shouldNeedAnAdministrationRight_forThePrograms(String handler, String level) {
        DeclaredRights.assertNeeds(admin, handler, level, "_admin", "_admin.programs");
    }

    @ParameterizedTest
    @CsvSource({"show,r", "enroll,w", "hold,w", "resume,w", "decline,w", "withdraw,w", "complete,w"})
    void shouldNeedTheProgramRight_forTheWaitingList(String handler, String level) {
        DeclaredRights.assertNeeds(waitlist, handler, level, "_program");
    }

    @Test
    void shouldNeedTheProgramRight_forAReferral() {
        DeclaredRights.assertNeeds(referral, "show", "w", "_program");
        DeclaredRights.assertNeeds(referral, "save", "w", "_program");
    }

    @ParameterizedTest
    @ValueSource(strings = {"show", "exportCsv"})
    void shouldNeedOneOfFourRights_forTheReport(String handler) {
        DeclaredRights.assertNeeds(report, handler, "r", "_program", "_admin", "_admin.programs", "_admin.reporting");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/programs/ProgramAdminSave", "/programs/ProgramAdminActivate", "/programs/ProgramAdminDeactivate",
            "/programs/ProgramAdminAddStaff", "/programs/ProgramAdminRemoveStaff", "/programs/ProgramReferralSave",
            "/programs/ProgramWaitlistEnroll", "/programs/ProgramWaitlistHold", "/programs/ProgramWaitlistResume",
            "/programs/ProgramWaitlistDecline", "/programs/ProgramWaitlistWithdraw", "/programs/ProgramWaitlistComplete"})
    void shouldChangeNothing_forGet(String address) throws Exception {
        MockHttpServletResponse response =
                send("GET", address, "id", "10", "referralId", "5", "staffProviderNo", "101", "name", "FAKE program");

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(programs, referrals);
    }

    @Test
    void shouldShowAnEmptyForm_forANewProgram() throws Exception {
        MockHttpServletRequest request = request("GET", "/programs/ProgramAdminEdit");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(FORM);

        assertThat(request.getAttribute("programForm"))
                .isEqualTo(new ProgramAdminForm(null, null, null, null, null, true, false, true, null, null));
        assertThat(request.getAttribute("programStaff")).isNull();
    }

    @Test
    void shouldNameTheStaff_ofTheProgram() throws Exception {
        when(programs.getProgramForEdit(any(), eq(10))).thenReturn(program(10, false));
        when(programs.getSelectableProviders(any())).thenReturn(List.of(provider("101", "FAKE-Active")));
        when(programs.getActiveStaff(any(), eq(10))).thenReturn(List.of(member("101"), member("102"), member("103")));
        when(providers.getProvider("102")).thenReturn(provider("102", "FAKE-Left"));
        MockHttpServletRequest request = request("GET", "/programs/ProgramAdminEdit", "id", "10");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(FORM);

        assertThat(request.getAttribute("providerNames")).isEqualTo(Map.of(
                "101", "FAKE-Active, FAKE", "102", "FAKE-Left, FAKE", "103", "103"));
    }

    @Test
    void shouldStoreEveryField_ofTheProgramForm() throws Exception {
        when(programs.saveProgram(any(), any())).thenReturn(program(10, false));
        MockHttpServletRequest request = request("POST", "/programs/ProgramAdminSave", "id", "10", "name", "FAKE program",
                "description", "FAKE text", "siteId", "2", "capacity", "30", "waitlistEnabled", "true", "confidential",
                "true", "active", "true", "defaultLeadProviderNo", "101", "version", "1798000000");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(FORM);

        ArgumentCaptor<ClinicalProgramFormDto> stored = ArgumentCaptor.forClass(ClinicalProgramFormDto.class);
        verify(programs).saveProgram(any(), stored.capture());
        ClinicalProgramFormDto expected = new ClinicalProgramFormDto();
        expected.setId(10);
        expected.setName("FAKE program");
        expected.setDescription("FAKE text");
        expected.setSiteId(2);
        expected.setCapacity(30);
        expected.setWaitlistEnabled(true);
        expected.setConfidential(true);
        expected.setActive(true);
        expected.setDefaultLeadProviderNo("101");
        expected.setVersion(1_798_000_000L);
        assertThat(stored.getValue()).usingRecursiveComparison().isEqualTo(expected);
        assertThat(request.getAttribute("actionMessages")).isEqualTo(List.of("Clinical program saved."));
        assertThat(request.getAttribute("programForm")).isEqualTo(ProgramAdminForm.of(program(10, false)));
        assertThat(ProgramAdminForm.of(program(10, false)).version()).isEqualTo(1_798_000_000L);
    }

    @Test
    void shouldKeepWhatWasTyped_whenAProgramIsRefused() throws Exception {
        when(programs.saveProgram(any(), any())).thenThrow(new IllegalArgumentException("Program name is required."));
        MockHttpServletRequest request = request("POST", "/programs/ProgramAdminSave", "id", "", "name", " ",
                "description", "FAKE text", "capacity", "");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(FORM);

        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("Program name is required."));
        assertThat(request.getAttribute("programForm"))
                .isEqualTo(new ProgramAdminForm(null, " ", "FAKE text", null, null, false, false, false, null, null));
    }

    @ParameterizedTest
    @CsvSource({"Activate,true,Clinical program activated.", "Deactivate,false,Clinical program deactivated."})
    void shouldAnswerWithTheList_whenTheStateChanges(String operation, boolean active, String note) throws Exception {
        MockHttpServletRequest request = request("POST", "/programs/ProgramAdmin" + operation, "id", "10");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST);

        verify(programs).setActive(any(), eq(10), eq(active));
        assertThat(request.getAttribute("actionMessages")).isEqualTo(List.of(note));
    }

    @Test
    void shouldAssignAndRemoveStaff_onTheFormOfTheProgram() throws Exception {
        when(programs.getProgramForEdit(any(), eq(10))).thenReturn(program(10, false));
        when(programs.removeStaff(any(), eq(10), eq("101"))).thenReturn(true);

        assertThat(send("POST", "/programs/ProgramAdminAddStaff", "id", "10", "staffProviderNo", "101", "staffIsLead", "true")
                .getForwardedUrl()).isEqualTo(FORM);
        verify(programs).addStaff(any(), eq(10), eq("101"), eq(true));

        assertThat(send("POST", "/programs/ProgramAdminRemoveStaff", "id", "10", "staffProviderNo", "101")
                .getForwardedUrl()).isEqualTo(FORM);
        verify(programs).removeStaff(any(), eq(10), eq("101"));
    }

    @Test
    void shouldNotSayHowManyPatients_aConfidentialProgramHas() throws Exception {
        when(programs.getProgramsForAdmin(any())).thenReturn(List.of(program(10, true), program(11, true), program(12, false)));
        when(programs.getActiveStaffProgramIds(any())).thenReturn(Set.of(11));
        when(programs.getEnrolledCounts(any(), any())).thenReturn(Map.of(10, 3L, 11, 4L));
        MockHttpServletRequest request = request("GET", "/programs/ProgramAdmin");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST);

        assertThat(request.getAttribute("enrolledDisplay")).isEqualTo(Map.of(10, "Restricted", 11, "4", 12, "0"));
        assertThat(request.getAttribute("canWriteProgramAdmin")).isEqualTo(true);
    }

    @Test
    void shouldOfferTheProgramsForThePatient_onTheReferral() throws Exception {
        when(referrals.getAvailableProgramsForReferral(any())).thenReturn(List.of(program(10, true), program(12, false)));
        when(programs.getEnrolledCounts(any(), any())).thenReturn(Map.of(10, 9L, 12, 2L));
        when(referrals.getPatientDisplayName(any(), eq(41))).thenReturn("FAKE-Smith, FAKE-Pat");
        MockHttpServletRequest request = request("GET", "/programs/ProgramReferral", "demographicNo", "41");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(REFERRAL);

        assertThat(request.getAttribute("referralForm")).isEqualTo(ProgramReferralForm.blank(41));
        assertThat(request.getAttribute("patientDisplayName")).isEqualTo("FAKE-Smith, FAKE-Pat");
        assertThat(request.getAttribute("atCapacityFlags")).isEqualTo(Map.of(10, false, 12, true));
        assertThat(request.getAttribute("visibleEnrolledCounts")).isEqualTo(Map.of(12, 2L));
        assertThat(request.getAttribute("visibleCapacities")).isEqualTo(Map.of(12, 2));
    }

    @Test
    void shouldReferWithEveryField_ofTheReferralForm() throws Exception {
        when(referrals.referPatient(any(), any())).thenReturn(created(12, ClinicalProgramReferral.STATUS_WAITLISTED));
        MockHttpServletRequest request = request("POST", "/programs/ProgramReferralSave", "demographicNo", "41", "programId",
                "12", "priority", "URGENT", "assignedProviderNo", "101", "reason", "FAKE reason", "notes", "FAKE notes",
                "createTickler", "true", "confirmOverCapacity", "true");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(REFERRAL);

        ArgumentCaptor<ProgramReferralFormDto> sent = ArgumentCaptor.forClass(ProgramReferralFormDto.class);
        verify(referrals).referPatient(any(), sent.capture());
        ProgramReferralFormDto expected = new ProgramReferralFormDto();
        expected.setDemographicNo(41);
        expected.setProgramId(12);
        expected.setPriority("URGENT");
        expected.setAssignedProviderNo("101");
        expected.setReason("FAKE reason");
        expected.setNotes("FAKE notes");
        expected.setCreateTickler(true);
        expected.setConfirmOverCapacity(true);
        assertThat(sent.getValue()).usingRecursiveComparison().isEqualTo(expected);
        assertThat(request.getAttribute("referralSaved")).isEqualTo(true);
        assertThat(request.getAttribute("referralForm")).isEqualTo(ProgramReferralForm.blank(41));
    }

    @ParameterizedTest
    @CsvSource({"10,ENROLLED,Referral request submitted for review.",
            "12,ENROLLED,Patient directly enrolled in the selected clinical program.",
            "12,WAITLISTED,Patient added to the clinical program waitlist."})
    void shouldNotSayWhatBecame_ofAConfidentialReferral(int programId, String status, String note) throws Exception {
        when(referrals.getAvailableProgramsForReferral(any())).thenReturn(List.of(program(10, true), program(12, false)));
        when(referrals.referPatient(any(), any())).thenReturn(created(programId, status));
        MockHttpServletRequest request = request("POST", "/programs/ProgramReferralSave", "demographicNo", "41",
                "programId", String.valueOf(programId));

        pages.send(request);

        assertThat(request.getAttribute("actionMessages")).isEqualTo(List.of(note));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Enroll", "Hold", "Resume", "Decline", "Withdraw", "Complete"})
    void shouldMoveTheReferral_andKeepTheFilters(String operation) throws Exception {
        MockHttpServletRequest request = request("POST", "/programs/ProgramWaitlist" + operation, "referralId", "5",
                "programId", "12", "status", "waitlisted", "assignedProviderNo", "ME", "confirmOverCapacity", "true");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(WAITLIST);

        verify(referrals).transitionReferral(any(), eq(5), eq(operation.toLowerCase(Locale.ROOT)), eq(true), eq(null));
        verify(referrals).getWaitlistRows(any(), eq(12), eq("WAITLISTED"), eq("ME"));
        assertThat(request.getAttribute("actionMessages")).isEqualTo(List.of("Referral status updated."));
    }

    @Test
    void shouldShowTheListWithTheReason_whenAMoveIsRefused() throws Exception {
        when(referrals.transitionReferral(any(), any(), any(), eq(false), any()))
                .thenThrow(new IllegalStateException("Only on-hold referrals can be resumed."));
        MockHttpServletRequest request = request("POST", "/programs/ProgramWaitlistResume", "referralId", "5");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(WAITLIST);

        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("Only on-hold referrals can be resumed."));
        assertThat(request.getAttribute("selectedStatus")).isEqualTo("ACTIVE");
        assertThat(request.getAttribute("canWriteProgram")).isEqualTo(true);
    }

    @Test
    void shouldRefuseWith403Before400_whenWaitlistReceivesUnreadableIdsWithoutPrivilege() throws Exception {
        reset(rights);

        assertThat(send("GET", "/programs/ProgramWaitlist", "programId", "not-a-number").getStatus()).isEqualTo(403);
        assertThat(send("POST", "/programs/ProgramWaitlistEnroll", "referralId", "not-a-number").getStatus()).isEqualTo(403);
        verifyNoInteractions(referrals);

        when(rights.hasPrivilege(any(), eq("_program"), eq("r"), (String) isNull())).thenReturn(true);
        assertThat(send("POST", "/programs/ProgramWaitlistEnroll", "referralId", "not-a-number").getStatus()).isEqualTo(403);
        verifyNoInteractions(referrals);
    }

    @Test
    void shouldReportTheSameDays_onThePageAndInTheFile() throws Exception {
        when(referrals.formatReportCsv(any())).thenReturn("FAKE csv");
        MockHttpServletRequest page =
                request("GET", "/programs/ProgramReport", "startDate", "2026-03-31", "endDate", "2026-01-01", "programId", "12");
        assertThat(pages.send(page).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/programs/programReport.jsp");
        assertThat(page.getAttribute("startDate")).isEqualTo("2026-01-01");
        assertThat(page.getAttribute("endDate")).isEqualTo("2026-03-31");

        MockHttpServletResponse file = send("GET", "/programs/ProgramReportExportCsv", "startDate", "2026-03-31", "endDate",
                "2026-01-01", "programId", "12");

        assertThat(file.getContentAsString()).isEqualTo("FAKE csv");
        assertThat(file.getContentType()).isEqualToIgnoringWhitespace("text/csv;charset=UTF-8");
        assertThat(file.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"clinical-program-report.csv\"");
        assertThat(file.getHeader("Cache-Control")).isEqualTo("no-store");
        ArgumentCaptor<Date> start = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> end = ArgumentCaptor.forClass(Date.class);
        verify(referrals, times(2)).buildReport(any(), start.capture(), end.capture(), eq(12));
        assertThat(Set.copyOf(start.getAllValues())).hasSize(1);
        assertThat(Set.copyOf(end.getAllValues())).hasSize(1);
        assertThat(start.getValue()).isBefore(end.getValue());
    }

    @Test
    void shouldReportTheLastNinetyDays_withoutReadableDates() throws Exception {
        MockHttpServletRequest page = request("GET", "/programs/ProgramReport", "startDate", "2026-13-01");
        LocalDate before = LocalDate.now();

        pages.send(page);

        LocalDate end = LocalDate.parse((String) page.getAttribute("endDate"));
        assertThat(end).isBetween(before, LocalDate.now());
        assertThat(page.getAttribute("startDate")).isEqualTo(end.minusDays(90).toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/programs/ProgramAdminActivate", "/programs/ProgramAdminRemoveStaff"})
    void shouldRefuseAChange_withoutTheProgram(String address) throws Exception {
        assertThat(send("POST", address, "staffProviderNo", "101").getStatus()).isEqualTo(400);

        verifyNoInteractions(programs);
    }

    @ParameterizedTest
    @CsvSource({"/programs/ProgramAdmin,edit", "/programs/ProgramReferral,refer", "/programs/ProgramReport,exportCsv",
            "/programs/ProgramWaitlist,enroll"})
    void shouldRefuseTheFormerParameter_onTheAddressOfThePage(String address, String method) throws Exception {
        assertThat(send("GET", address, "method", method, "id", "10", "demographicNo", "41").getStatus()).isEqualTo(400);
        assertThat(send("POST", address, "method", method).getStatus()).isEqualTo(405);

        verifyNoInteractions(programs, referrals);
    }

    /** A field whose name is no part of the record would be lost without a word. */
    @Test
    void shouldSendOnlyNames_thatTheFormsKnow() throws Exception {
        assertThat(namesIn("programAdminForm.jsp", "ProgramAdminSave")).isEqualTo(partsOf(ProgramAdminForm.class));
        assertThat(namesIn("programReferralForm.jsp", "ProgramReferralSave")).isEqualTo(partsOf(ProgramReferralForm.class));
        assertThat(partsOf(ProgramWaitlistForm.class)).containsAll(namesIn("programWaitlist.jsp", "ProgramWaitlistEnroll"));
    }

    private static Set<String> namesIn(String page, String address) throws Exception {
        String source = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/programs", page));
        int start = source.indexOf("/programs/" + address + "\"");
        assertThat(start).as(address).isPositive();
        Matcher names = Pattern.compile("\\sname=\"([^\"]+)\"").matcher(source.substring(start, source.indexOf("</form>", start)));
        Set<String> found = new TreeSet<>();
        while (names.find()) {
            found.add(names.group(1));
        }
        return found;
    }

    private static Set<String> partsOf(Class<? extends Record> form) {
        Set<String> parts = new TreeSet<>();
        Arrays.stream(form.getRecordComponents()).forEach(part -> parts.add(part.getName()));
        return parts;
    }

    private MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        return pages(address).send(request(method, address, parameters));
    }

    private MockHttpServletRequest request(String method, String address, String... parameters) {
        MockHttpServletRequest request = pages(address).signedIn(method, address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.setParameter(parameters[i], parameters[i + 1]);
        }
        return request;
    }

    private PageServletFixture pages(String address) {
        if (pages == null) {
            pages = address.startsWith("/programs/ProgramAdmin")
                    ? PageServletFixture.with(rights, ProgramAdminController.class, () -> admin)
                    : address.startsWith("/programs/ProgramReferral")
                    ? PageServletFixture.with(rights, ProgramReferralController.class, () -> referral)
                    : address.startsWith("/programs/ProgramReport")
                    ? PageServletFixture.with(rights, ProgramReportController.class, () -> report)
                    : PageServletFixture.with(rights, ProgramWaitlistController.class, () -> waitlist);
        }
        return pages;
    }

    private static ClinicalProgram program(int id, boolean confidential) {
        ClinicalProgram program = new ClinicalProgram();
        program.setId(id);
        program.setName("FAKE program " + id);
        program.setCapacity(2);
        program.setActive(true);
        program.setConfidential(confidential);
        program.setUpdatedAt(new Date(1_798_000_000_000L));
        return program;
    }

    private static ClinicalProgramReferral created(int programId, String status) {
        ClinicalProgramReferral referral = new ClinicalProgramReferral();
        referral.setProgramId(programId);
        referral.setStatus(status);
        return referral;
    }

    private static ClinicalProgramStaff member(String providerNo) {
        ClinicalProgramStaff member = new ClinicalProgramStaff();
        member.setProviderNo(providerNo);
        return member;
    }

    private static Provider provider(String number, String lastName) {
        Provider provider = new Provider(number);
        provider.setLastName(lastName);
        provider.setFirstName("FAKE");
        return provider;
    }
}
