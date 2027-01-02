/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Renders the whole consultation form for a saved and for a new request, with the clinic's settings
 * and the records it reads given by each test. The scripts of the page are not run.
 */
@Tag("integration")
@Tag("consultation")
class ConsultationFormRequestJspIntegrationTest {
    private static final String PAGE =
            "/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp";
    private static final int PATIENT = 42;
    private static final int REQUEST = 9;
    private static final String SIGNED_IN = "900001";
    private static final String CLINIC = "FAKE Clinic";
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final ClinicDAO CLINICS = mock(ClinicDAO.class);
    private static final ProviderDao PROVIDERS = mock(ProviderDao.class);
    private static final DemographicManager PATIENTS = mock(DemographicManager.class);
    private static final DemographicContactDao TEAM_LINKS = mock(DemographicContactDao.class);
    private static final UserPropertyDAO PREFERENCES = mock(UserPropertyDAO.class);
    private static final ProgramDao PROGRAMS = mock(ProgramDao.class);
    private static final LookupListManager LISTS = mock(LookupListManager.class);
    private static final FaxConfigDao FAX_ACCOUNTS = mock(FaxConfigDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static ConsultationFormValuesLoader formValues;
    private static ConsultationRequestDetailsFactory detailsFactory;
    private static CarlosConsultationFormRequestViewModelAssembler assembler;
    /** What the snapshot loader finds; null for a new request. */
    private static ConsultationRequest stored;

    private final Map<String, Object> settingsBefore = new HashMap<>();

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        ConsultationManager consultations = mock(ConsultationManager.class);
        when(consultations.getExtValuesAsMap(any())).thenReturn(Map.of());
        formValues = new ConsultationFormValuesLoader(consultations, PATIENTS, PROVIDERS);
        ConsultationEditSnapshotLoader snapshots = mock(ConsultationEditSnapshotLoader.class);
        when(snapshots.load(any(), anyString(), nullable(String.class), nullable(EctConsultationFormRequest2Form.class), any()))
                .thenAnswer(call -> snapshot(call.getArgument(0)));
        ConsultationRequestDao consultationRequestDao = mock(ConsultationRequestDao.class);
        ConsultationRequestExtDao consultationRequestExtDao = mock(ConsultationRequestExtDao.class);
        ConsultationServiceDao consultationServiceDao = mock(ConsultationServiceDao.class);
        ContactDao contactDao = mock(ContactDao.class);
        ContactSpecialtyDao contactSpecialtyDao = mock(ContactSpecialtyDao.class);
        FaxClientLogDao faxClientLogDao = mock(FaxClientLogDao.class);
        ProfessionalSpecialistDao professionalSpecialistDao = mock(ProfessionalSpecialistDao.class);
        ConsultationSignatureService consultationSignatureService = mock(ConsultationSignatureService.class);
        detailsFactory = new ConsultationRequestDetailsFactory(
                consultationRequestDao,
                consultationRequestExtDao,
                consultationServiceDao,
                PATIENTS,
                contactDao,
                faxClientLogDao,
                PROVIDERS,
                mock(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class),
                LISTS,
                security,
                professionalSpecialistDao,
                CLINICS,
                contactSpecialtyDao);
        assembler = new CarlosConsultationFormRequestViewModelAssembler(
                snapshots,
                consultationRequestDao,
                security,
                PATIENTS,
                mock(SiteDao.class),
                PROVIDERS,
                PREFERENCES,
                CLINICS,
                consultationServiceDao,
                contactSpecialtyDao,
                new CarlosConsultationHealthCareTeamLinker(TEAM_LINKS),
                PROGRAMS,
                LISTS,
                FAX_ACCOUNTS,
                consultationSignatureService,
                mock(CaseManagementManager.class),
                mock(AllergyDao.class),
                mock(RxManager.class));
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("doctor", "x", security)
                .bean(ConsultationManager.class, consultations)
                .bean(ConsultationEditSnapshotLoader.class, snapshots)
                .bean(ClinicDAO.class, CLINICS)
                .bean(ProviderDao.class, PROVIDERS)
                .bean(DemographicManager.class, PATIENTS)
                .bean(DemographicContactDao.class, TEAM_LINKS)
                .bean(UserPropertyDAO.class, PREFERENCES)
                .bean(ProgramDao.class, PROGRAMS)
                .bean(LookupListManager.class, LISTS)
                .bean(ConsultationRequestDao.class, consultationRequestDao)
                .bean(ConsultationRequestExtDao.class, consultationRequestExtDao)
                .bean(ConsultationServiceDao.class, consultationServiceDao)
                .bean(ConsultationSignatureService.class, consultationSignatureService)
                .bean(ContactDao.class, contactDao)
                .bean(ContactSpecialtyDao.class, contactSpecialtyDao)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(FaxClientLogDao.class, faxClientLogDao)
                .bean(FaxConfigDao.class, FAX_ACCOUNTS)
                .bean(ProfessionalSpecialistDao.class, professionalSpecialistDao)
                .bean(ServiceSpecialistsDao.class, mock(ServiceSpecialistsDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static ConsultationEditSnapshotLoader.Snapshot snapshot(LoggedInInfo info) {
        var details = detailsFactory.create();
        details.loadStoredRequest(info, Integer.toString(REQUEST), stored, List.of());
        details.editVersion = "FAKE-version";
        var form = new EctConsultationFormRequest2Form();
        form.setFollowUpDate("");
        formValues.fillStoredValues(info, form, stored, List.of());
        return new ConsultationEditSnapshotLoader.Snapshot(PATIENT, details, form, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), new ArrayList<>(), "", Map.of(), Map.of());
    }

    @BeforeEach
    void prepareClinic() {
        reset(PROVIDERS, PATIENTS, TEAM_LINKS, PREFERENCES, PROGRAMS, LISTS, FAX_ACCOUNTS);
        Clinic clinic = new Clinic();
        clinic.setId(1);
        clinic.setClinicName(CLINIC);
        clinic.setClinicAddress("1 Clinic Way");
        clinic.setClinicCity("Faketown");
        clinic.setClinicProvince("ON");
        clinic.setClinicPostal("A1A 1A1");
        clinic.setClinicPhone("613-555-0100");
        clinic.setClinicFax("613-555-0101");
        when(CLINICS.getClinic()).thenReturn(clinic);
        when(PROVIDERS.getActiveProviders()).thenAnswer(call -> new ArrayList<>(List.of(
                provider("-1", "system"), provider("900000", "Aaron"), provider(SIGNED_IN, "Signed"),
                provider("900002", "Other"))));
        when(PROVIDERS.getProvider(anyString())).thenAnswer(call -> switch (call.<String>getArgument(0)) {
            case "-1" -> provider("-1", "system");
            case "900000" -> provider("900000", "Aaron");
            case SIGNED_IN -> provider(SIGNED_IN, "Signed");
            case "900002" -> provider("900002", "Other");
            case "900009" -> provider("900009", "Departed");
            default -> null;
        });
        patient(SIGNED_IN);
        setting("consultation_fax_enabled", "true");
        setting("consultation_dynamic_labelling_enabled", "true");
        stored = null;
    }

    @AfterEach
    void restoreSettings() {
        settingsBefore.forEach((name, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(name);
            } else {
                CarlosProperties.getInstance().put(name, value);
            }
        });
    }

    private void setting(String name, String value) {
        Object before = CarlosProperties.getInstance().setProperty(name, value);
        if (!settingsBefore.containsKey(name)) {
            settingsBefore.put(name, before);
        }
    }

    private static Provider provider(String number, String lastName) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setFirstName("FAKE");
        provider.setLastName(lastName);
        return provider;
    }

    private static void patient(String mostResponsibleProvider) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setFirstName("FAKE-Pat");
        patient.setLastName("FAKE-Consult");
        patient.setProviderNo(mostResponsibleProvider);
        when(PATIENTS.getDemographic(any(LoggedInInfo.class), eq(PATIENT))).thenReturn(patient);
        when(PATIENTS.getDemographic(any(LoggedInInfo.class), eq(Integer.toString(PATIENT)))).thenReturn(patient);
    }

    private static ConsultationRequest savedRequest() {
        stored = new ConsultationRequest();
        ReflectionTestUtils.setField(stored, "id", REQUEST);
        stored.setDemographicId(PATIENT);
        stored.setProviderNo(SIGNED_IN);
        stored.setReferralDate(Date.valueOf("2026-03-04"));
        stored.setServiceId(53);
        stored.setStatus("1");
        stored.setSendTo("-1");
        stored.setLetterheadName(CLINIC);
        return stored;
    }

    /** The page of the request {@link #savedRequest()} prepared, or of a new request without one. */
    private static Document page() throws Exception {
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(provider(SIGNED_IN, "Signed"));
        var page = server.request(PAGE).parameter("de", Integer.toString(PATIENT));
        if (stored != null) {
            page.parameter("requestId", Integer.toString(REQUEST));
        }
        return page.render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", SIGNED_IN);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
            String requestId = null;
            if (stored != null) {
                requestId = Integer.toString(REQUEST);
                request.setAttribute("id", requestId);
            } else {
                EctConsultationFormRequest2Form form = new EctConsultationFormRequest2Form();
                form.setFollowUpDate("");
                request.setAttribute("EctConsultationFormRequest2Form", form);
            }
            request.setAttribute("page", assembler.assemble(request, info, requestId));
        }).assertOk().document();
    }

    private static JsonNode settings(Document page) throws Exception {
        Element root = page.getElementById("consultationFormRoot");
        assertThat(root).as("consultationFormRoot").isNotNull();
        return JSON.readTree(root.attr("data-settings"));
    }

    private static String selected(Document page, String select) {
        Element list = page.getElementById(select);
        assertThat(list).as(select).isNotNull();
        // A browser shows, and posts, the first option of a list that marks none.
        Element option = list.selectFirst("option[selected]");
        return (option == null ? list.selectFirst("option") : option).val();
    }

    @Test
    void shouldOpenTheRequestAndLinkTheSpecialist_whenTheSpecialistIsNotOnTheCareTeam() throws Exception {
        setting("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", "true");
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        ReflectionTestUtils.setField(specialist, "id", 44);
        savedRequest().setProfessionalSpecialist(specialist);

        assertThat(page().getElementById("EctConsultationFormRequest2Form")).isNotNull();

        ArgumentCaptor<DemographicContact> link = ArgumentCaptor.forClass(DemographicContact.class);
        verify(TEAM_LINKS).persist(link.capture());
        assertThat(link.getValue().getContactId()).isEqualTo("44");
        assertThat(link.getValue().getRole()).isEqualTo("0");
    }

    /** What the page's script puts on the letterhead when the clinic is picked from the list. */
    private static List<String> clinicLetterhead(Document page) throws Exception {
        JsonNode clinic = settings(page).path("providerData").path(CLINIC);
        assertThat(clinic.isObject()).as("providerData[%s]", CLINIC).isTrue();
        return List.of(
                clinic.path("address").asText(),
                clinic.path("phone").asText(),
                clinic.path("fax").asText(),
                clinic.path("faxAccount").asText());
    }

    private static ConsultationRequest savedRequestOnLetterhead(String name) {
        ConsultationRequest request = savedRequest();
        request.setLetterheadName(name);
        request.setLetterheadAddress("2 Saved Street");
        request.setLetterheadPhone("613-555-0200");
        request.setLetterheadFax("613-555-0201");
        return request;
    }

    private static void faxAccounts(String... numbers) {
        List<FaxConfig> accounts = new ArrayList<>();
        for (String number : numbers) {
            FaxConfig account = new FaxConfig();
            account.setProviderType(FaxConfig.ProviderType.SRFAX);
            account.setActive(true);
            account.setFaxNumber(number);
            account.setAccountName("FAKE " + number);
            accounts.add(account);
        }
        when(FAX_ACCOUNTS.findAll(null, null)).thenReturn(accounts);
    }

    @ParameterizedTest
    @ValueSource(strings = {"900002", "prog_5", ""})
    void shouldOfferTheClinicsOwnContactDetails_whenAnotherLetterheadIsSaved(String saved) throws Exception {
        faxAccounts("6135550201", "6135550101");
        savedRequestOnLetterhead(saved);

        assertThat(clinicLetterhead(page())).containsExactly(
                "1 Clinic Way Faketown ON A1A 1A1", "613-555-0100", "613-555-0101", "6135550101");
    }

    @Test
    void shouldKeepTheSavedContactDetails_whenTheClinicLetterheadIsSaved() throws Exception {
        faxAccounts("6135550101", "6135550201");
        savedRequestOnLetterhead("fake clinic");

        assertThat(clinicLetterhead(page())).containsExactly(
                "2 Saved Street", "613-555-0200", "613-555-0201", "6135550201");
    }

    /** The preference to refer in the name of the chart's provider, as an OSCAR 19 import brings it. */
    private static void referInTheNameOfTheChartsProvider() {
        UserProperty preference = new UserProperty();
        preference.setValue("2");
        when(PREFERENCES.getProp(SIGNED_IN, UserProperty.DEFAULT_REF_PRACTITIONER)).thenReturn(preference);
    }

    /** 900009 is no longer active and -1 is the system's own entry: the list offers neither. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "900009", "-1"})
    void shouldReferInTheSignedInProvidersName_whenTheChartsProviderCannotBeChosen(String chartProvider) throws Exception {
        referInTheNameOfTheChartsProvider();
        patient(chartProvider);

        assertThat(selected(page(), "providerNoSelect")).isEqualTo(SIGNED_IN);
    }

    @Test
    void shouldReferInTheChartsProvidersName_whenThatIsPreferred() throws Exception {
        referInTheNameOfTheChartsProvider();
        patient("900002");

        assertThat(selected(page(), "providerNoSelect")).isEqualTo("900002");
    }

    @Test
    void shouldShowTheStoredReferralDate_whenTheDateIsLocked() throws Exception {
        setting("CONSULTATION_LOCK_REFERRAL_DATE", "true");
        savedRequest();

        Element date = page().getElementById("referalDate");

        assertThat(date.val()).isEqualTo("2026-03-04");
        assertThat(date.hasAttr("readonly")).isTrue();
    }

    @Test
    void shouldInventNoReferralDate_whenALockedRequestHasNone() throws Exception {
        setting("CONSULTATION_LOCK_REFERRAL_DATE", "true");
        savedRequest().setReferralDate(null);

        assertThat(page().getElementById("referalDate").val()).isEmpty();
    }

    @Test
    void shouldDateANewReferralToday_whenTheDateIsLocked() throws Exception {
        setting("CONSULTATION_LOCK_REFERRAL_DATE", "true");
        LocalDate before = LocalDate.now();

        Element date = page().getElementById("referalDate");

        assertThat(LocalDate.parse(date.val())).isBetween(before, LocalDate.now());
        assertThat(date.hasAttr("readonly")).isTrue();
    }

    @Test
    void shouldAskForTheConsultantsOfItsOwnService_forASavedRequest() throws Exception {
        savedRequest().setServiceId(53);

        assertThat(settings(page()).path("allSpecialistsUrl").asText())
                .endsWith("/ConsultationLookupAllSpecialists?savedServiceId=53");
    }

    @Test
    void shouldAskForTheConsultantsOfServicesInUse_forANewRequest() throws Exception {
        assertThat(settings(page()).path("allSpecialistsUrl").asText())
                .endsWith("/ConsultationLookupAllSpecialists")
                .doesNotContain("savedServiceId");
    }

    @Test
    void shouldAskForTheConsultantsOfServicesInUse_forASavedRequestWithoutAService() throws Exception {
        savedRequest().setServiceId(null);

        assertThat(settings(page()).path("allSpecialistsUrl").asText())
                .endsWith("/ConsultationLookupAllSpecialists")
                .doesNotContain("savedServiceId");
    }

    @Test
    void shouldKeepTheStoredTeamSelected_whenNoActiveProviderIsOnIt() throws Exception {
        when(PROVIDERS.getActiveTeams()).thenReturn(List.of("FAKE Current team"));
        savedRequest().setSendTo("FAKE Women's & <old> team");

        assertThat(selected(page(), "sendTo")).isEqualTo("FAKE Women's & <old> team");
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE Current team", "-1", ""})
    void shouldAddNoTeam_whenTheStoredOneIsOfferedOrThereIsNone(String team) throws Exception {
        when(PROVIDERS.getActiveTeams()).thenReturn(List.of("FAKE Current team"));
        savedRequest().setSendTo(team);

        Document page = page();

        assertThat(page.select("#sendTo option").eachAttr("value")).containsExactly("-1", "FAKE Current team");
        assertThat(selected(page, "sendTo")).isEqualTo(team.isEmpty() ? "-1" : team);
    }

    private static void instructions(LookupListItem... items) {
        LookupList list = new LookupList();
        list.setItems(List.of(items));
        when(LISTS.findLookupListByName(any(), eq("consultApptInst"))).thenReturn(list);
    }

    private static LookupListItem instruction(String value, String label, boolean active) {
        LookupListItem item = new LookupListItem();
        item.setValue(value);
        item.setLabel(label);
        item.setActive(active);
        return item;
    }

    @ParameterizedTest
    @CsvSource({"fake-retired, FAKE Retired instruction", "fake <gone>, fake <gone>", "fake-current, FAKE Current instruction"})
    void shouldKeepTheStoredInstructionSelected_whateverTheListOffers(String value, String shown) throws Exception {
        setting("CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP", "true");
        instructions(instruction("fake-current", "FAKE Current instruction", true),
                instruction("fake-retired", "FAKE Retired instruction", false));
        savedRequest().setAppointmentInstructions(value);

        Document page = page();

        assertThat(page.select("#appointmentInstructions option[selected]").eachAttr("value")).containsExactly(value);
        assertThat(page.select("#appointmentInstructions option[selected]").text()).isEqualTo(shown);
    }

    @Test
    void shouldOfferOnlyActiveInstructions_forANewRequest() throws Exception {
        setting("CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP", "true");
        instructions(instruction("fake-current", "FAKE Current instruction", true),
                instruction("fake-retired", "FAKE Retired instruction", false));

        assertThat(page().select("#appointmentInstructions option").eachAttr("value"))
                .containsExactly("", "fake-current");
    }

    @Test
    void shouldHtmlAttributeEncodeAppointmentInstructionValue_whenLookupValueContainsQuotes() throws Exception {
        setting("CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP", "true");
        String quotedValue = "FAKE \"quoted\" <tag>";
        instructions(instruction(quotedValue, "FAKE Quoted instruction", true));

        Document doc = page();
        assertThat(doc.select("#appointmentInstructions option").eachAttr("value"))
                .containsExactly("", quotedValue);
        assertThat(doc.select("#appointmentInstructions tag")).isEmpty();
    }

    @Test
    void shouldKeepTheStoredLetterhead_whenItsProviderIsNoLongerActive() throws Exception {
        savedRequestOnLetterhead("900009");

        Document page = page();

        assertThat(selected(page, "letterheadName")).isEqualTo("900009");
        assertThat(settings(page).path("providerData").has("prov_900009")).isTrue();
        assertThat(selected(page, "providerNoSelect")).isEqualTo(SIGNED_IN);
    }

    @Test
    void shouldListAnInactiveProviderOnce_whenReferralAndLetterheadNameTheSame() throws Exception {
        savedRequestOnLetterhead("900009").setProviderNo("900009");

        assertThat(page().select("#letterheadName option[value=900009]")).hasSize(1);
    }

    /** The clinic may have closed the program since, or stopped offering program letterheads. */
    @ParameterizedTest
    @ValueSource(strings = {"true", "false"})
    void shouldKeepTheStoredLetterhead_whenItsProgramIsNoLongerOffered(String offered) throws Exception {
        setting("consultation_program_letterhead_enabled", offered);
        when(PROGRAMS.getAllActivePrograms()).thenReturn(List.of(program(5, "FAKE Open program")));
        Program closed = program(77, "FAKE Closed program");
        when(PROGRAMS.getProgram(77)).thenReturn(closed);
        savedRequestOnLetterhead("prog_77");

        Document page = page();

        assertThat(selected(page, "letterheadName")).isEqualTo("prog_77");
        assertThat(settings(page).path("providerData").has("prog_77")).isTrue();
        assertThat(page.select("#letterheadName option[value=prog_5]")).hasSize("true".equals(offered) ? 1 : 0);
    }

    private static Program program(int id, String name) {
        Program program = new Program();
        program.setId(id);
        program.setName(name);
        return program;
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "", "FAKE Former clinic name", "prog_", "prog_x", "prog_99999999999", "900404"})
    void shouldOfferOnlyTheUsualLetterheads_whenTheStoredNameMeansNoOne(String stored) throws Exception {
        savedRequestOnLetterhead(stored);

        assertThat(page().select("#letterheadName option").eachAttr("value"))
                .containsExactly(CLINIC, "900000", SIGNED_IN, "900002");
    }
}
