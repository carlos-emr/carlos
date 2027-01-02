/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PharmacyManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxChooseDrugViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPrescribeViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSearchDrugViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSideMenuViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.service.AllergenSearchService;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.prescript.web.InteractionDisplayViewModel;
import io.github.carlos_emr.carlos.prescript.web.MedHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.RxAllergyPageViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.RxPreviewViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.RxRecordDetailsViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.RxTopLinks2ViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.SelectReasonViewModelAssembler;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.WebApplicationContext;

/** Names and texts from the clinic's own tables and from DrugRef are shown as text on the prescription pages. */
@Tag("integration")
@Tag("prescript")
@Tag("security")
class RxPageOutputEncodingJspIntegrationTest {
    private static final String RX = "/WEB-INF/jsp/rx/";
    private static final int PATIENT = 41;
    private static final int LOCKED_PATIENT = 43;
    private static final String PROVIDER = "990001";
    /** What a browser would run if a page wrote it as it is stored. */
    private static final String SCRIPT = "<img src=x onerror=alert(1)>";

    /** The texts of a prescription that the record page shows; a form, REST or an import can fill each of them. */
    private static final List<String> DRUG_TEXTS = List.of("brandName", "customName", "atc", "regionalIdentifier",
            "special", "specialInstruction", "freqCode", "duration", "durUnit", "quantity", "dispenseInterval", "unit",
            "method", "route", "drugForm", "dosage", "unitName", "eTreatmentType", "rxStatus", "outsideProviderName",
            "outsideProviderOhip", "archivedReason", "protocol", "priorRxProtocol", "comment");

    private static final Drug DRUG = new Drug();
    private static final DrugReasonDao REASONS = mock(DrugReasonDao.class);
    private static final Clinic CLINIC = new Clinic();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static WebApplicationContext spring;
    private static RxRecordDetailsViewModelAssembler recordDetailsAssembler;
    private static RxPrescribeViewModelAssembler prescribeAssembler;
    private static MedHistoryViewModelAssembler medHistoryAssembler;
    private static SelectReasonViewModelAssembler selectReasonAssembler;
    private static RxPreviewViewModelAssembler previewAssembler;
    private static RxAllergyPageViewModelAssembler allergyAssembler;
    private static RxSearchDrugViewModelAssembler searchDrugAssembler;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), eq(LOCKED_PATIENT))).thenReturn(false);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        Secuserrole role = new Secuserrole();
        role.setRoleName("doctor");
        when(security.getRoles(any())).thenReturn(List.of(role));

        DRUG.setId(7);
        DRUG.setDemographicId(PATIENT);
        DRUG.setCreateDate(new Date());
        DRUG.setPharmacyId(3);
        DRUG.setNonAuthoritative(false);
        DrugDao drugs = mock(DrugDao.class);
        when(drugs.find(Integer.valueOf(7))).thenReturn(DRUG);
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setFirstName("FAKE-First");
        patient.setLastName("FAKE-Last");
        DemographicDao demographics = mock(DemographicDao.class);
        when(demographics.getDemographic(anyString())).thenReturn(patient);
        DemographicManager demographicManager = mock(DemographicManager.class);
        when(demographicManager.getDemographic(any(), org.mockito.ArgumentMatchers.eq(PATIENT))).thenReturn(patient);
        when(demographicManager.getDemographic(any(), org.mockito.ArgumentMatchers.eq(LOCKED_PATIENT))).thenReturn(patient);
        when(demographicManager.getDemographic(any(), anyString())).thenReturn(patient);
        PharmacyInfo pharmacy = new PharmacyInfo();
        pharmacy.setName("FAKE Pharmacy " + SCRIPT);
        PharmacyManager pharmacies = mock(PharmacyManager.class);
        when(pharmacies.getPharmacy(any(), any())).thenReturn(pharmacy);

        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER);
        provider.setFirstName("FAKE-First");
        provider.setLastName("FAKE-Doctor");
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getProvider(PROVIDER)).thenReturn(provider);
        ClinicDAO clinics = mock(ClinicDAO.class);
        when(clinics.getClinic()).thenReturn(CLINIC);
        CLINIC.setClinicName("FAKE Clinic (123456) " + SCRIPT);
        CLINIC.setClinicAddress("1 FAKE St " + SCRIPT);
        CLINIC.setClinicCity("FAKE City " + SCRIPT);
        CLINIC.setClinicProvince("ON" + SCRIPT);
        CLINIC.setClinicPostal("A1A1A1" + SCRIPT);
        CLINIC.setClinicPhone("555-0100 " + SCRIPT);
        CLINIC.setClinicFax("555-0101 " + SCRIPT);

        PartialDateDao partialDates = mock(PartialDateDao.class);
        CodingSystemManager codingSystems = mock(CodingSystemManager.class);
        DxresearchDAO dxResearchDao = mock(DxresearchDAO.class);
        Icd9Dao icd9Dao = mock(Icd9Dao.class);
        RxPharmacyService pharmacyService = mock(RxPharmacyService.class);
        recordDetailsAssembler = new RxRecordDetailsViewModelAssembler(
                partialDates, REASONS, codingSystems, pharmacies, providers, demographics);
        UserPropertyDAO properties = mock(UserPropertyDAO.class);
        prescribeAssembler = new RxPrescribeViewModelAssembler(partialDates);
        medHistoryAssembler = new MedHistoryViewModelAssembler(security);
        selectReasonAssembler = new SelectReasonViewModelAssembler(dxResearchDao, icd9Dao, REASONS, codingSystems);
        previewAssembler = new RxPreviewViewModelAssembler(demographicManager, pharmacyService, properties);
        allergyAssembler = new RxAllergyPageViewModelAssembler(security, partialDates);
        searchDrugAssembler = new RxSearchDrugViewModelAssembler(
                security,
                pharmacyService,
                mock(CaseManagementManager.class),
                mock(RxTopLinks2ViewModelAssembler.class),
                mock(RxSideMenuViewModelAssembler.class));
        spring = mock(WebApplicationContext.class);
        when(spring.getBean(UserPropertyDAO.class)).thenReturn(properties);
        server = JspRenderServer.builder(directory)
                .jsp(RX + "SearchDrug3.jsp", "/WEB-INF/jsp/carlosrx/SearchDrug.jsp", RX + "PatientUnavailable.jsp",
                        RX + "DisplayRxRecord.jsp", RX + "ChooseAllergy2.jsp", RX + "ChooseDrug.jsp",
                        RX + "Preview2.jsp", RX + "SelectReason.jsp", RX + "InteractionDisplay.jsp",
                        RX + "prescribe.jsp", "/WEB-INF/jsp/carlosrx/prescribe.jsp",
                        "/WEB-INF/jsp/carlosrx/displayMedHistory.jsp")
                .servlet("/rx/TopLinksFragment", new HttpServlet() {
                    @Override
                    protected void service(HttpServletRequest req, HttpServletResponse resp) {
                        // Stubbed navigation bar for isolated JSP output-encoding checks.
                    }
                })
                .servlet("/rx/ViewSideLinksNoEditFavorites2", sideLinksStub())
                .servlet("/rx/ViewSideLinksNoEditFavorites", sideLinksStub())
                .file("WEB-INF/jsp/rx/SideLinksNoEditFavorites2.jsp", "<td></td>")
                .file("WEB-INF/jsp/rx/SideLinksNoEditFavorites.jsp", "<td></td>")
                .file("WEB-INF/jsp/oscarResearch/oscarDxResearch/dxJSONCodeSearch.jsp", "")
                .isolateClass(PrescriptionQrCodeUIBean.class)
                .isolateClass(RxPatientData.class)
                .bean(SecurityInfoManager.class, security)
                .bean(SecObjPrivilegeDao.class, privileges())
                .bean(DrugDao.class, drugs)
                .bean(ProviderDao.class, providers)
                .bean(ProviderDataDao.class, mock(ProviderDataDao.class))
                .bean(ProviderExtDao.class, mock(ProviderExtDao.class))
                .bean(ProviderPreferenceDao.class, mock(ProviderPreferenceDao.class))
                .bean(EFormDao.class, mock(EFormDao.class))
                .bean(EncounterFormDao.class, mock(EncounterFormDao.class))
                .bean(DemographicDao.class, demographics)
                .bean(DemographicManager.class, demographicManager)
                .bean(PartialDateDao.class, partialDates)
                .bean(DrugReasonDao.class, REASONS)
                .bean(CodingSystemManager.class, codingSystems)
                .bean(PharmacyManager.class, pharmacies)
                .bean(RxPharmacyService.class, pharmacyService)
                .bean(PrescriptionDao.class, mock(PrescriptionDao.class))
                .bean(ClinicDAO.class, clinics)
                .bean(UserPropertyDAO.class, properties)
                .bean(AllergyDao.class, mock(AllergyDao.class))
                .bean(DxresearchDAO.class, dxResearchDao)
                .bean(Icd9Dao.class, icd9Dao)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** The role may do everything, except that the prescriptions of one patient are locked. */
    private static SecObjPrivilegeDao privileges() {
        SecObjPrivilegeDao all = JspRenderServer.privilegeDaoGranting("doctor", "x");
        SecObjPrivilegeDao privileges = mock(SecObjPrivilegeDao.class);
        when(privileges.findByObjectNames(any())).thenAnswer(invocation -> {
            var rows = all.findByObjectNames(invocation.getArgument(0));
            rows.stream().filter(row -> ("_rx$" + LOCKED_PATIENT).equals(row.getId().getObjectName()))
                    .forEach(row -> row.setPrivilege("o"));
            return rows;
        });
        return privileges;
    }

    /** Renders a page for the patient; {@code before} puts what the page's controller would have left. */
    private static Document render(String page, RxSessionBean bean, JspRenderServer.RequestSetup before) throws Exception {
        return render(page, bean, before, server.request(page.startsWith("/") ? page : RX + page)
                .parameter("id", "7").parameter("drugId", "7"));
    }

    private static Document render(String page, RxSessionBean bean, JspRenderServer.RequestSetup before,
            JspRenderServer.Request view) throws Exception {
        return render(page, bean, before, view, PATIENT);
    }

    private static Document render(String page, RxSessionBean bean, JspRenderServer.RequestSetup before,
            JspRenderServer.Request view, int patientNo) throws Exception {
        return open(page, bean, before, view, patientNo).assertOk().document();
    }

    private static HttpServlet sideLinksStub() {
        return new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse resp) throws IOException {
                resp.getWriter().write("<td></td>");
            }
        };
    }

    private static LoggedInInfo signedInUser(HttpServletRequest request) {
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER);
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        return user;
    }

    private static void populateViewModel(String page, LoggedInInfo user, RxSessionBean bean,
            HttpServletRequest request, int patientNo) {
        switch (page) {
            case "/WEB-INF/jsp/carlosrx/displayMedHistory.jsp" ->
                request.setAttribute("page", medHistoryAssembler.assemble(user, request, true));
            case RX + "prescribe.jsp" -> prescribeAssembler.populate(request, false);
            case "/WEB-INF/jsp/carlosrx/prescribe.jsp" -> prescribeAssembler.populate(request, true);
            case "SelectReason.jsp" -> request.setAttribute("page",
                    selectReasonAssembler.assemble(7, patientNo, (String) request.getAttribute("message"),
                            request.getContextPath()));
            case "Preview2.jsp" -> request.setAttribute("preview",
                    previewAssembler.assemble(request, user, bean, null, false).viewModel());
            case "ChooseAllergy2.jsp" -> request.setAttribute("page",
                    allergyAssembler.assembleSearch(user, patientNo,
                            (AllergenSearchService.Allergens) request.getAttribute("allergens"),
                            Boolean.TRUE.equals(request.getAttribute("flatResults")), request, false));
            case "ChooseDrug.jsp" -> request.setAttribute("chooseDrugView",
                    RxChooseDrugViewModelAssembler.assemble(request, bean,
                            (RxDrugData.DrugSearch) request.getAttribute("drugSearch"),
                            (String) request.getAttribute("demoNo"), false, false));
            case "InteractionDisplay.jsp" ->
                request.setAttribute("page", InteractionDisplayViewModel.fromCheck(bean.checkInteractions()));
            default -> {
                // Pages already populated before before.prepare(request) or without a view model.
            }
        }
    }

    private static JspRenderServer.RenderedPage open(String page, RxSessionBean bean, JspRenderServer.RequestSetup before,
            JspRenderServer.Request view, int patientNo) throws Exception {
        return view.parameter("demographicNo", String.valueOf(patientNo)).render(request -> {
                    request.getServletContext()
                            .setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, spring);
                    LoggedInInfo user = signedInUser(request);
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", PROVIDER);
                    bean.setDemographicNo(patientNo);
                    bean.setProviderNo(PROVIDER);
                    RxSessionBeanResolver.register(request.getSession(), bean);
                    if ("DisplayRxRecord.jsp".equals(page)) {
                        request.setAttribute("reviewedDrug", DRUG);
                        request.setAttribute("rxRecordDetails", recordDetailsAssembler.assemble(user, DRUG));
                    }
                    before.prepare(request);
                    populateViewModel(page, user, bean, request, patientNo);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {RX + "SearchDrug3.jsp", "/WEB-INF/jsp/carlosrx/SearchDrug.jsp"})
    void shouldOfferOnlyPatientSearch_whenChartDisappearsBeforePickerRenders(String picker) throws Exception {
        boolean carlosRx = picker.contains("/carlosrx/");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", picker);
        request.setContextPath(JspRenderServer.CONTEXT_PATH);
        request.setParameter("demographicNo", String.valueOf(PATIENT + 1));
        LoggedInInfo user = signedInUser(request);
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT + 1);
        bean.setProviderNo(PROVIDER);
        RxSessionBeanResolver.register(request.getSession(), bean);

        assertThat(searchDrugAssembler.prepareView(user, request, carlosRx)).isEqualTo("rx/PatientUnavailable");

        Document page = render(RX + "PatientUnavailable.jsp", bean, setup -> { },
                server.request(RX + "PatientUnavailable.jsp"), PATIENT + 1);
        assertThat(page.select("#rx-patient-unavailable a").attr("href"))
                .isEqualTo("/carlos/demographic/ViewSearch");
        assertThat(page.text()).contains("Patient chart unavailable", "Patient Search");
        assertThat(page.select("form, #searchString, #searchDrug3Wrapper")).isEmpty();
    }

    /** Whoever may not see these prescriptions is sent away before the assembler reads anything for the list. */
    @ParameterizedTest
    @CsvSource({RX + "SearchDrug3.jsp, true, redirect:/rx/error.html",
            "/WEB-INF/jsp/carlosrx/SearchDrug.jsp, true, redirect:/carlosrx/error.html",
            RX + "SearchDrug3.jsp, false, redirect:/rx/error.html",
            "/WEB-INF/jsp/carlosrx/SearchDrug.jsp, false, redirect:/carlosrx/error.html"})
    void shouldEndThePicker_afterSendingTheUserAway(String picker, boolean locked, String target) {
        List<Object> read = new ArrayList<>();
        var listSettings = new HashMap<String, Object>() {
            @Override
            public Object get(Object key) {
                read.add(key);
                return super.get(key);
            }
        };

        boolean carlosRx = picker.contains("/carlosrx/");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", picker);
        request.setContextPath(JspRenderServer.CONTEXT_PATH);
        request.setParameter("demographicNo", String.valueOf(LOCKED_PATIENT));
        LoggedInInfo user = signedInUser(request);
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(LOCKED_PATIENT);
        bean.setProviderNo(locked ? PROVIDER : null);
        RxSessionBeanResolver.register(request.getSession(), bean);
        request.getSession().setAttribute("profileViewSpec", listSettings);

        String outcome = searchDrugAssembler.prepareView(user, request, carlosRx);

        assertThat(outcome).isEqualTo(target);
        assertThat(read).isEmpty();
    }

    private static Document render(String page, JspRenderServer.RequestSetup before) throws Exception {
        return render(page, new RxSessionBean(), before);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldCheckTheMedicationSequence_whenRequestingPreviousDirections(boolean stale) throws Exception {
        var card = new RxPrescriptionData.Prescription(0, PROVIDER, PATIENT);
        card.setRandomId(71);
        card.setCustomName("FAKE product A");
        String revision = card.getDraftRevision();
        String sequence = Integer.toString(card.getCalculationSequence());
        if (stale) {
            card.setCustomName("FAKE product B");
            card.advanceCalculationSequence();
        }
        var bean = new RxSessionBean() {
            @Override
            public RxPrescriptionData.Prescription getStashItem2(int key) {
                return key == 71 ? card : null;
            }
        };
        String history = "/WEB-INF/jsp/carlosrx/displayMedHistory.jsp";
        Document page = render(history, bean, request -> { }, server.request(history)
                .parameter("randomId", "71").parameter("draftRevision", revision).parameter("calculationAck", sequence));
        if (stale) {
            assertThat(page.text()).contains("Medication history is unavailable").doesNotContain("FAKE product B");
        } else {
            assertThat(page.text()).contains("FAKE product A", "No previous instructions recorded");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {RX + "prescribe.jsp", "/WEB-INF/jsp/carlosrx/prescribe.jsp"})
    void shouldRestoreWarningsOnlyOnTheAffectedCard_whenRenderingCarriedDirections(String editor) throws Exception {
        var flagged = new RxPrescriptionData.Prescription(0, PROVIDER, PATIENT);
        flagged.setRandomId(71);
        flagged.setBrandName("FAKE drug");
        flagged.setSpecial("Take 1 tablet q.d.");
        flagged.setQuantity("21");
        flagged.retainStructuredDirections();
        flagged.setPolicyViolations(List.of("Review 'q.d.'", "Use daily </script>" + SCRIPT));
        var other = flagged.copyForCalculation();
        other.setRandomId(72);
        other.setSpecial("Take 1 tablet daily");
        other.setPolicyViolations(List.of());

        Document page = render(editor, request -> request.setAttribute("listRxDrugs", List.of(flagged, other)));

        assertThat(page.select("[onerror]")).isEmpty();
        assertThat(page.select("#quantity_71").val()).isEqualTo("21");
        assertThat(page.select("#set_71").attr("data-start")).isEqualTo("rx.prescribe-card");
        assertThat(page.select("#set_71").attr("data-restored-policy"))
                .isEqualTo("Review 'q.d.' Use daily </script>" + SCRIPT);
        assertThat(page.select("#set_72").attr("data-start")).isEqualTo("rx.prescribe-card");
        assertThat(page.select("#set_72").attr("data-restored-policy")).isEmpty();
        assertThat(page.select("script")).isEmpty();
        String prescribeCardsJs = Files.readString(
                Path.of("src/main/webapp/js/rx/prescribeCards.js"), StandardCharsets.UTF_8);
        assertThat(prescribeCardsJs)
                .contains("window.carlosPage.start('rx.prescribe-card', initCard);")
                .contains("window.restoreRxCardPolicy(rxNameEl.closest('fieldset'));")
                .doesNotContain(SCRIPT);
    }

    /** No stored tag became an element, and every stored text can still be read as it was typed. */
    private static void assertShownAsText(Document page, String... texts) {
        assertThat(page.select("[onerror]")).isEmpty();
        assertThat(page.body().text()).contains(texts);
    }

    private static DrugReason reason(String comment) {
        DrugReason reason = new DrugReason();
        reason.setCodingSystem("icd10");
        reason.setCode("0010");
        reason.setComments(comment);
        reason.setProviderNo(PROVIDER);
        reason.setPrimaryReasonFlag(false);
        reason.setDateCoded(new Date());
        return reason;
    }

    @Test
    void shouldShowPharmacyAndIndicationsAsText_onTheDrugRecord() throws Exception {
        when(REASONS.getReasonsForDrugID(7, true))
                .thenReturn(List.of(reason("FAKE first " + SCRIPT), reason("FAKE second")));

        Document page = render("DisplayRxRecord.jsp", request -> { });

        assertShownAsText(page, "FAKE Pharmacy " + SCRIPT, "FAKE first " + SCRIPT + " (icd10:0010)");
        assertThat(page.select("td:containsOwn(FAKE second) br")).as("a line for each indication").hasSize(2);
    }

    @Test
    void shouldShowEveryTextOfThePrescriptionAsText_onTheDrugRecord() throws Exception {
        BeanWrapper texts = PropertyAccessorFactory.forBeanPropertyAccess(DRUG);
        DRUG_TEXTS.forEach(name -> texts.setPropertyValue(name, "FAKE " + name + " " + SCRIPT));
        try {
            assertShownAsText(render("DisplayRxRecord.jsp", request -> { }),
                    DRUG_TEXTS.stream().map(name -> "FAKE " + name + " " + SCRIPT).toArray(String[]::new));
        } finally {
            DRUG_TEXTS.forEach(name -> texts.setPropertyValue(name, null));
        }
    }

    @Test
    void shouldLeaveTheDispenseIntervalEmpty_whenNoneIsStored() throws Exception {
        Elements interval = render("DisplayRxRecord.jsp", request -> { })
                .select("td:containsOwn(Dispense Interval) + td");

        assertThat(interval).hasSize(1);
        assertThat(interval.text()).isEmpty();
    }

    @Test
    void shouldShowReasonFieldsAsText_onTheIndicationPage() throws Exception {
        DrugReason stored = reason("FAKE");
        stored.setCodingSystem("FAKE system " + SCRIPT);
        stored.setCode("FAKE code " + SCRIPT);
        when(REASONS.getReasonsForDrugID(7, true)).thenReturn(List.of(stored));

        Document page = render("SelectReason.jsp", request -> request.setAttribute("message", "FAKE message " + SCRIPT));

        assertShownAsText(page, "FAKE message " + SCRIPT, "FAKE system " + SCRIPT, "FAKE code " + SCRIPT);
    }

    @Test
    void shouldShowClinicHeaderAsText_onThePrescriptionPreview() throws Exception {
        Document page = render("Preview2.jsp", request -> { });

        assertShownAsText(page, "FAKE Clinic " + SCRIPT, "1 FAKE St " + SCRIPT, "FAKE City " + SCRIPT, "ON" + SCRIPT,
                "A1A1A1" + SCRIPT, "555-0100 " + SCRIPT, "555-0101 " + SCRIPT);
        assertThat(page.select("[name=clinicPhone]").val()).isEqualTo("555-0100 " + SCRIPT);
    }

    @Test
    void shouldShowProgramHeaderAsText_onThePrescriptionPreview() throws Exception {
        Document page = render("Preview2.jsp", request -> {
            request.getSession().setAttribute("infirmaryView_programAddress", "2 FAKE St " + SCRIPT);
            request.getSession().setAttribute("infirmaryView_programTel", "555-0102 \"" + SCRIPT);
            request.getSession().setAttribute("infirmaryView_programFax", "555-0103 " + SCRIPT);
        });

        assertShownAsText(page, "2 FAKE St " + SCRIPT, "555-0102 \"" + SCRIPT, "555-0103 " + SCRIPT);
        assertThat(page.select("[name=clinicPhone]").val()).isEqualTo("555-0102 \"" + SCRIPT);
    }

    @Test
    void shouldDistinguishAnUnavailableAllergySearchFromNoMatches() throws Exception {
        Document unavailable = render("ChooseAllergy2.jsp", request -> {});
        assertThat(unavailable.select("#searchResultsContainer [role=alert]").text()).contains("Try a more specific search term or try again later");
        assertThat(unavailable.text()).doesNotContain("Search returned no results");

        Document empty = render("ChooseAllergy2.jsp", request -> request.setAttribute("allergens",
                new AllergenSearchService.Allergens(Map.of(), Map.of(), new AllergenSearchService.DrugClasses(Map.of(), true))));
        assertThat(empty.select("#searchResultsContainer").text()).contains("Search returned no results");
        assertThat(empty.select("#searchResultsContainer [role=alert]")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldShowDrugRefNamesAsText_inTheAllergySearch(boolean flat) throws Exception {
        Allergy found = new Allergy();
        found.setDrugrefId("9");
        found.setTypeCode(13);
        found.setDescription("FAKE allergy " + SCRIPT);

        Document page = render("ChooseAllergy2.jsp", request -> {
            request.setAttribute("flatResults", flat);
            request.setAttribute("allergens", new AllergenSearchService.Allergens(Map.of("13", List.of(found)),
                    Map.of("FAKE", found), new AllergenSearchService.DrugClasses(
                            Map.of("9", List.of(new AllergenSearchService.DrugClass("77", "FAKE class " + SCRIPT))), false)));
        });

        assertShownAsText(page, "FAKE allergy " + SCRIPT, "FAKE class " + SCRIPT);
        assertThat(page.select("#searchResultsContainer [role=alert]").text()).contains("Drug classes");
        assertThat(page.select("#searchResultsContainer button[data-id=9]").text()).contains("FAKE allergy");
        // Only the grouped list has a heading for each kind.
        assertThat(page.select("#searchResultsContainer").text().contains("Brand Name")).isNotEqualTo(flat);
    }

    @Test
    void shouldShowDrugRefNamesAsText_inTheDrugSearch() throws Exception {
        RxDrugData.MinDrug drug = mock(RxDrugData.MinDrug.class);
        drug.pKey = "9";
        drug.name = "FAKE \"" + SCRIPT;
        RxDrugData.DrugSearch search = mock(RxDrugData.DrugSearch.class);
        search.failed = true;
        search.errorMessage = "FAKE error " + SCRIPT;
        when(search.getGen()).thenReturn(new ArrayList<>(List.of(drug)));
        when(search.getBrand()).thenReturn(new ArrayList<>());
        when(search.getAfhcClass()).thenReturn(new ArrayList<>(List.of(drug)));

        Document page = render("ChooseDrug.jsp", request -> {
            request.setAttribute("drugSearch", search);
            request.setAttribute("demoNo", String.valueOf(PATIENT));
        });

        assertShownAsText(page, "FAKE error " + SCRIPT, "FAKE \"" + SCRIPT);
        assertThat(page.select("a").eachText()).filteredOn(text -> text.startsWith("FAKE"))
                .containsExactly("FAKE \"" + SCRIPT, "FAKE \"" + SCRIPT);
        assertThat(page.select("a[title^=FAKE]").attr("title")).isEqualTo("FAKE \"" + SCRIPT);
    }

    @Test
    void shouldWarnWhenTheInteractionCheckFailsWithOneStagedDrug() throws Exception {
        Document unavailable = renderInteractions(new RxSessionBean.InteractionCheck(List.of(), true));
        assertThat(unavailable.select("[role=alert]").text())
                .isEqualTo("Not all drug interactions could be checked. Review the medications.");

        Document empty = renderInteractions(new RxSessionBean.InteractionCheck(List.of(), false));
        assertThat(empty.select("[role=alert]")).isEmpty();
        assertThat(empty.body().text()).isEmpty();
    }

    @Test
    void shouldShowAtcCodesAndUnknownGrades_whenInteractionDetailsAreMissing() throws Exception {
        var interaction = mock(RxDrugData.Interaction.class);
        interaction.affectingatc = "J01MA02";
        interaction.affectedatc = "R03DA04";
        interaction.affecteddrug = "  ";
        Document page = renderInteractions(new RxSessionBean.InteractionCheck(List.of(interaction), true));
        assertThat(page.select("[role=alert]")).hasSize(1);
        assertThat(page.body().text()).contains("J01MA02 unknown effect on R03DA04",
                "SIGNIFICANCE = unknown", "EVIDENCE = unknown");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldShowDrugRefTextsAsText_evenWhenTheInteractionCheckIsIncomplete(boolean incomplete) throws Exception {
        RxDrugData.Interaction interaction = mock(RxDrugData.Interaction.class);
        interaction.affectingdrug = "FAKE one " + SCRIPT;
        interaction.affecteddrug = "FAKE two " + SCRIPT;
        interaction.comment = "FAKE comment " + SCRIPT;
        interaction.effect = "A";
        interaction.significance = "3";
        interaction.evidence = "G";

        Document page = renderInteractions(new RxSessionBean.InteractionCheck(List.of(interaction), incomplete));
        assertThat(page.select("[role=alert]")).hasSize(incomplete ? 1 : 0);
        assertShownAsText(page,
                "FAKE one " + SCRIPT + " augments FAKE two " + SCRIPT, "FAKE comment " + SCRIPT);
    }

    private static Document renderInteractions(RxSessionBean.InteractionCheck check) throws Exception {
        RxSessionBean bean = new RxSessionBean() {
            @Override
            public InteractionCheck checkInteractions() {
                return check;
            }
        };
        bean.getStashList().add(new RxPrescriptionData.Prescription(0, PROVIDER, PATIENT));
        return render("InteractionDisplay.jsp", bean, request -> { });
    }
}
