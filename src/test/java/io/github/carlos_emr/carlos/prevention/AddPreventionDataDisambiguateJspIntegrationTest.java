/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prevention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionsLotNrsDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.CVCMapping;
import io.github.carlos_emr.carlos.commn.model.CVCMedication;
import io.github.carlos_emr.carlos.commn.model.CVCMedicationLotNumber;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.drools.DroolsHelper;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.DHIRSubmissionManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.PreventionManagerImpl;
import io.github.carlos_emr.carlos.prevention.web.AddPreventionViewModelAssembler;
import io.github.carlos_emr.carlos.prevention.web.DhirReviewViewModelAssembler;
import io.github.carlos_emr.carlos.prevention.web.PreventionDisambiguateViewModelAssembler;
import io.github.carlos_emr.carlos.prevention.web.PreventionIndexViewModelAssembler;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import org.assertj.core.api.SoftAssertions;
import org.hl7.fhir.dstu3.model.Bundle;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.kie.api.KieBase;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Renders the vaccine-choice popup, the {@code success} result of
 * {@code prevention/ViewAddPreventionDataDisambiguate}, for a patient the page looks up itself.
 * 8872cdd32c67 (#6271) moved the heading of patient name, sex and age from a raw
 * {@code <%=nameage%>} to {@code <carlos:encode>}: a name holding markup must read back as the
 * literal text, with no element made from it, while an ordinary name with an apostrophe or accent
 * reads back unchanged. Before #6336 {@code AddPreventionDataDisambiguateEncodingUnitTest} only
 * read the JSP source and the packaged checks that open the popup never read its heading.
 *
 * <p>The page's scriptlet calls {@code PreventionData.getDemographicDateOfBirth}, so this render
 * can be the first use of {@link PreventionData} in its Surefire fork, whose static initializer
 * resolves {@link PreventionDao}, {@link PreventionExtDao} and {@link PartialDateDao} once. All
 * three are registered here so that initialization succeeds rather than leaving the class
 * unusable for later tests; the date-of-birth lookup itself reads {@link DemographicManager} on
 * each call. The tests that use those static DAOs with a real context
 * ({@code PreventionDataWriteIntegrationTest}, {@code PreventionLegacySqlIntegrationTest}) set
 * them from their own context and restore them, as {@code PreventionDataExtLookupUnitTest} does
 * with its mocks.</p>
 */
@Tag("integration")
@Tag("prevention")
@ExtendWith(MockInvocationReleaseExtension.class)
class AddPreventionDataDisambiguateJspIntegrationTest {
    private static final String INDEX = "/WEB-INF/jsp/prevention/index.jsp";
    private static final String PAGE = "/WEB-INF/jsp/prevention/AddPreventionDataDisambiguate.jsp";
    private static final String ADD = "/WEB-INF/jsp/prevention/AddPreventionData.jsp";
    private static final String REVIEW = "/WEB-INF/jsp/prevention/review.jsp";
    private static final String CLOSE = "/WEB-INF/jsp/prevention/close.jsp";
    private static final int MARKUP_PATIENT = 1001;
    private static final int ACCENTED_PATIENT = 1002;
    private static final int CHART_PATIENT = 1003;
    private static final String MARKUP_LAST_NAME = "FAKE<b>&amp;";
    private static final String ACCENTED_LAST_NAME = "FAKE O'Brien-L\u00E9vesque";
    private static final String FIRST_NAME = "FAKE-First";
    private static final String SNOMED_ID = "FAKE-SNOMED-1";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static Map<Integer, Demographic> patients;
    private static Object savedConfig;
    private static Object savedExtensions;
    private static Object savedPartialDates;

    @BeforeAll
    static void startServer() throws Exception {
        Demographic olderPatient = patient(CHART_PATIENT, "FAKE-Chart");
        olderPatient.setYearOfBirth(String.valueOf(LocalDate.now().minusYears(70).getYear()));
        olderPatient.setDateOfBirth("01");
        patients = Map.of(CHART_PATIENT, olderPatient, MARKUP_PATIENT, patient(MARKUP_PATIENT, MARKUP_LAST_NAME),
                ACCENTED_PATIENT, patient(ACCENTED_PATIENT, ACCENTED_LAST_NAME));
        // The index also uses the String overload for patient and age lookups.
        DemographicManager demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), any(Integer.class)))
                .thenAnswer(invocation -> patients.get(invocation.getArgument(1)));

        patients.forEach((id, person) ->
                when(demographics.getDemographic(any(), eq(id.toString()))).thenReturn(person));

        CVCMapping mapping = new CVCMapping();
        mapping.setOscarName("Tdap");
        mapping.setCvcSnomedId(SNOMED_ID);
        CVCMappingDao mappings = mock(CVCMappingDao.class);
        when(mappings.findMultipleByOscarName("Tdap")).thenReturn(List.of(mapping));
        CVCMapping missing = new CVCMapping();
        missing.setCvcSnomedId("FAKE-MISSING");
        CVCMapping duplicate = new CVCMapping();
        duplicate.setCvcSnomedId(SNOMED_ID);
        duplicate.setPreferCVC(true);
        when(mappings.findMultipleByOscarName("Td")).thenReturn(List.of(missing, mapping, duplicate));
        when(mappings.findMultipleByOscarName("MMR")).thenReturn(List.of(missing, new CVCMapping()));
        CVCImmunization vaccine = new CVCImmunization();
        vaccine.setSnomedConceptId(SNOMED_ID);
        vaccine.setPicklistName("FAKE Tdap vaccine");
        CVCImmunizationDao vaccines = mock(CVCImmunizationDao.class);
        when(vaccines.findBySnomedConceptId(SNOMED_ID)).thenReturn(vaccine);

        vaccine.setIspa(true);
        for (String code : List.of("123", "456")) {
            CVCImmunization item = new CVCImmunization();
            item.setSnomedConceptId(code);
            item.setPicklistName("Generic influenza");
            when(vaccines.findBySnomedConceptId(code)).thenReturn(item);
        }
        CVCMapping inf = new CVCMapping();
        inf.setOscarName("Inf");
        inf.setCvcSnomedId("123");
        inf.setPreferCVC(true);
        when(mappings.findMultipleByOscarName("Inf")).thenReturn(List.of(inf));
        CVCMapping flu = new CVCMapping();
        flu.setCvcSnomedId("456");
        when(mappings.findMultipleByOscarName("Flu")).thenReturn(List.of(inf, flu));
        CanadianVaccineCatalogueManager catalogue = mock(CanadianVaccineCatalogueManager.class);
        CVCImmunization generic = vaccines.findBySnomedConceptId("123");
        generic.setGeneric(true);
        when(catalogue.getGenericImmunizationList()).thenReturn(List.of(generic));
        when(catalogue.getBrandNameImmunizationBySnomedCode(any(), eq("123"))).thenReturn(generic);
        CVCMedication genericMedication = new CVCMedication();
        genericMedication.setSnomedCode("123");
        CVCMedicationLotNumber genericLot = new CVCMedicationLotNumber();
        genericLot.setMedication(genericMedication);
        genericLot.setExpiryDate(java.sql.Date.valueOf("2022-01-31"));
        when(catalogue.findByLotNumber(any(), eq("LOT-123"))).thenReturn(genericLot);
        when(mappings.findBySnomedId("123")).thenReturn(inf);
        CVCMedication medication = new CVCMedication();
        medication.setSnomedCode("200");
        CVCMedicationLotNumber lot = new CVCMedicationLotNumber();
        lot.setMedication(medication);
        CVCImmunization brand = new CVCImmunization();
        brand.setSnomedConceptId("200");
        brand.setParentConceptId("100");
        when(catalogue.findByLotNumber(any(), eq("LOT-7"))).thenReturn(lot);
        when(catalogue.getBrandNameImmunizationBySnomedCode(any(), eq("200"))).thenReturn(brand);
        ConsentDao consents = mock(ConsentDao.class);
        when(consents.findByDemographicAndConsentType(MARKUP_PATIENT, "dhir_ispa_consent")).thenReturn(new Consent());
        when(consents.findByDemographicAndConsentType(ACCENTED_PATIENT, "dhir_non_ispa_consent")).thenReturn(new Consent());

        PartialDateDao dates = mock(PartialDateDao.class);
        when(dates.getDatePartial(any(String.class), any(Integer.class), any(Integer.class), any(Integer.class)))
                .thenAnswer(call -> call.getArgument(0));
        // Exercise the page's bulk lookup and count the underlying clinic setting read as well.
        var settings = mock(PreventionManagerImpl.class);
        when(settings.getCustomPreventionItems()).thenReturn("");
        when(settings.getHiddenItems()).thenCallRealMethod();
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .jsp(ADD)
                .jsp(INDEX)
                .jsp(REVIEW, CLOSE)
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(DHIRSubmissionManager.class, mock(DHIRSubmissionManager.class))
                .bean(UserPropertyDAO.class, mock(UserPropertyDAO.class))
                .bean(PreventionManager.class, settings)
                .bean(PreventionDS.class, new PreventionDSImpl())
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                .bean(CaseManagementManager.class, mock(CaseManagementManager.class))
                .bean(CanadianVaccineCatalogueManager.class, catalogue)
                .bean(DemographicExtDao.class, mock(DemographicExtDao.class))
                .bean(ProviderDataDao.class, mock(ProviderDataDao.class))
                .bean(PreventionsLotNrsDao.class, mock(PreventionsLotNrsDao.class))
                .bean(ConsentDao.class, consents)
                .bean(PlatformTransactionManager.class, mock(PlatformTransactionManager.class))
                .grantRole("doctor", "x")
                .bean(DemographicManager.class, demographics)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(CVCMappingDao.class, mappings)
                .bean(CVCImmunizationDao.class, vaccines)
                .bean(PreventionDao.class, mock(PreventionDao.class))
                .bean(PreventionExtDao.class, mock(PreventionExtDao.class))
                .bean(PartialDateDao.class, dates)
                .start();

        // Another test in this fork may already have initialized the static lookups.
        savedConfig = ReflectionTestUtils.getField(PreventionDisplayConfig.class, "preventionDisplayConfig");
        savedExtensions = ReflectionTestUtils.getField(PreventionData.class, "preventionExtDao");
        savedPartialDates = ReflectionTestUtils.getField(PreventionData.class, "partialDateDao");
        ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", preferredConfig(mappings));
        ReflectionTestUtils.setField(PreventionData.class, "preventionExtDao", SpringUtils.getBean(PreventionExtDao.class));
        ReflectionTestUtils.setField(PreventionData.class, "partialDateDao", dates);
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", savedConfig);
            ReflectionTestUtils.setField(PreventionData.class, "preventionExtDao", savedExtensions);
            ReflectionTestUtils.setField(PreventionData.class, "partialDateDao", savedPartialDates);
            server.close();
        }
    }

    @Test
    void shouldShowThePatientHeadingAsText_whenTheNameHoldsMarkup() throws Exception {
        String ageBefore = age(MARKUP_PATIENT);
        JspRenderServer.RenderedPage page = openPicker(MARKUP_PATIENT);
        String ageAfter = age(MARKUP_PATIENT);

        Element heading = heading(page.document());
        assertThat(heading.text()).isIn(MARKUP_LAST_NAME + ", " + FIRST_NAME + " F " + ageBefore,
                MARKUP_LAST_NAME + ", " + FIRST_NAME + " F " + ageAfter);
        assertThat(heading.children()).isEmpty();
        assertThat(page.document().select("table.TopStatusBar b")).isEmpty();
        assertThat(page.body())
                .contains("FAKE&lt;b&gt;&amp;amp;, " + FIRST_NAME + " F ")
                .doesNotContain("FAKE<b>");
    }

    @Test
    void shouldShowAnOrdinaryNameUnchanged_inThePatientHeading() throws Exception {
        String ageBefore = age(ACCENTED_PATIENT);
        Document html = openPicker(ACCENTED_PATIENT).document();
        String ageAfter = age(ACCENTED_PATIENT);

        assertThat(heading(html).text()).isIn(ACCENTED_LAST_NAME + ", " + FIRST_NAME + " F " + ageBefore,
                ACCENTED_LAST_NAME + ", " + FIRST_NAME + " F " + ageAfter);
        // The rest of the popup still lists the vaccine to choose, linking on with the patient.
        Element choice = html.selectFirst("td.MainTableRightColumn li a");
        assertThat(choice.text()).isEqualTo("FAKE Tdap vaccine");
        assertThat(choice.attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH
                + "/prevention/ViewAddPreventionData?snomedId=" + SNOMED_ID + "&prevention=Tdap&demographic_no="
                + ACCENTED_PATIENT + "&prevResultDesc=");
    }

    @Test
    void shouldOfferEachUsableCodeOnce_whenConflictingMappingsIncludeAMissingVaccine() throws Exception {
        Document html = openPicker(ACCENTED_PATIENT, "Td").document();
        assertThat(html.select("p[role=alert]")).hasSize(1);
        var choices = html.select("td.MainTableRightColumn li a");
        assertThat(choices).hasSize(1);
        assertThat(choices.first().attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH
                + "/prevention/ViewAddPreventionData?snomedId=" + SNOMED_ID + "&prevention=Td&demographic_no="
                + ACCENTED_PATIENT + "&prevResultDesc=");
    }

    @Test
    void shouldOfferTheConfiguredPrevention_whenEveryMappedVaccineIsUnavailable() throws Exception {
        Document html = openPicker(ACCENTED_PATIENT, "MMR").document();
        assertThat(html.select("p[role=alert]")).hasSize(1);
        var choices = html.select("td.MainTableRightColumn li a");
        assertThat(choices).hasSize(1);
        assertThat(choices.first().text()).isNotBlank().doesNotContain("???");
        assertThat(choices.first().attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH
                + "/prevention/ViewAddPreventionData?prevention=MMR&demographic_no="
                + ACCENTED_PATIENT + "&prevResultDesc=");
    }

    @Test
    void shouldShowEachConceptId_whenTheDisplayedVaccineNamesMatch() throws Exception {
        var choices = openPicker(ACCENTED_PATIENT, "Flu").document().select("td.MainTableRightColumn li a");
        assertThat(choices.eachText()).containsExactly(
                "Generic influenza (SNOMED CT 123)", "Generic influenza (SNOMED CT 456)");
    }

    @Test
    void shouldRefuseTheLot_whenItsBrandHasNoParentVaccine() throws Exception {
        Document html = server.request(ADD).parameter("demographic_no", String.valueOf(ACCENTED_PATIENT))
                .parameter("lotNumber", "LOT-7").render(AddPreventionDataDisambiguateJspIntegrationTest::prepareAdd)
                .assertOk().document();
        assertThat(html.select("[role=alert]").text()).isNotBlank().doesNotContain("???");
        assertThat(html.select("form")).isEmpty();
    }

    @Test
    void shouldUseTheSelectedVaccinesConsent_whenTheConfiguredItemHasNoIspaChoice() throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        String old = (String) properties.setProperty("dhir.enabled", "true");
        try {
            for (int patient : List.of(MARKUP_PATIENT, ACCENTED_PATIENT)) {
                for (String language : List.of("en", "fr", "es", "pl", "pt-BR")) {
                    Document html = server.request(ADD).header("Accept-Language", language)
                            .parameter("demographic_no", String.valueOf(patient))
                            .parameter("prevention", "Tdap").parameter("snomedId", SNOMED_ID)
                            .render(AddPreventionDataDisambiguateJspIntegrationTest::prepareAdd)
                            .assertOk().document();
                    assertThat(html.select("input[name=snomedId]").val()).isEqualTo(SNOMED_ID);
                    assertThat(html.select("#savePrevention")).hasSize(1);
                    var submitButton = html.select("#savePreventionAndSubmit");
                    assertThat(submitButton).hasSize(patient == MARKUP_PATIENT ? 1 : 0);
                    if (patient == MARKUP_PATIENT) {
                        assertThat(submitButton.attr("formaction"))
                                .isEqualTo(JspRenderServer.CONTEXT_PATH + "/prevention/AddPreventionAndSubmit");
                        assertThat(submitButton.hasAttr("name")).isFalse();
                    }
                }
            }
        } finally {
            if (old == null) properties.remove("dhir.enabled");
            else properties.setProperty("dhir.enabled", old);
        }
    }

    @Test
    void shouldReportTheSameLocalCompletion_whenClosingOrReviewingForDhir() throws Exception {
        String patient = String.valueOf(ACCENTED_PATIENT);
        for (String page : List.of(CLOSE, REVIEW)) {
            Document html = server.request(page).header("Accept-Language", "en").render(request -> {
                signIn(request);
                if (REVIEW.equals(page)) {
                    prepareReview(request, patient);
                }
                request.setAttribute("completedPrevention", Map.of(
                        "patient", patient, "provider", "99", "type", "Inf", "date", "2026-10-03"));
            }).assertOk().document();
            assertThat(html.select("script[data-patient=" + patient + "][data-provider=99][data-type=Inf]"
                    + "[data-date=2026-10-03][data-completed=Completed]")).as(page).hasSize(1);
        }
    }

    @Test
    void shouldSayThatNothingCanBeSent_whenDhirIsSwitchedOn() throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        String old = (String) properties.setProperty("dhir.enabled", "true");
        SoftAssertions pages = new SoftAssertions();
        Set<String> messages = new HashSet<>();
        try {
            for (String language : List.of("en", "fr", "es", "pl", "pt-BR")) {
                String message = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language))
                        .getString("oscarprevention.addpreventiondata.dhirWarning");
                messages.add(message);
                pages.assertThat(message).as(language).contains("CARLOS EMR", "DHIR", "ONE ID").doesNotContain("OneId");
                for (String page : List.of(INDEX, ADD, REVIEW)) {
                    // The nurse has signed in to ONE ID, which fills none of the values the submission needs.
                    Document html = server.request(page).header("Accept-Language", language)
                            .parameter("demographic_no", String.valueOf(ACCENTED_PATIENT)).parameter("prevention", "Tdap")
                            .render(request -> {
                                signIn(request);
                                request.getSession().removeAttribute("oneIdEmail");
                                if (INDEX.equals(page)) {
                                    prepareIndex(request);
                                } else if (ADD.equals(page)) {
                                    prepareAdd(request);
                                } else {
                                    prepareReview(request, String.valueOf(ACCENTED_PATIENT));
                                }
                            }).assertOk().document();
                    pages.assertThat(html.text()).as(page + " in " + language)
                            .contains(message).doesNotContain("not logged into OneId");
                }
            }
        } finally {
            if (old == null) properties.remove("dhir.enabled");
            else properties.setProperty("dhir.enabled", old);
        }
        pages.assertThat(messages).as("one translation for each language").hasSize(5);
        pages.assertAll();
    }

    @Test
    void shouldReopenTheRecordedDose_whenTheFlowsheetNamesFluAndThePreferredPicklistDiffers() throws Exception {
        Object oldConfig = ReflectionTestUtils.getField(PreventionDisplayConfig.class, "preventionDisplayConfig");
        Object oldDao = ReflectionTestUtils.getField(PreventionData.class, "preventionDao");
        PreventionDisplayConfig config = mock(PreventionDisplayConfig.class);
        when(config.getPrevention("Inf")).thenReturn(new HashMap<>(Map.of("layout", "injection")));
        when(config.preferredName("Inf")).thenReturn("Generic influenza");
        when(config.getPrevention("Generic influenza")).thenReturn(
                new HashMap<>(Map.of("layout", "injection", "snomedConceptCode", "123")));
        PreventionDao dao = mock(PreventionDao.class);
        List<Prevention> saved = new ArrayList<>();
        doAnswer(call -> {
            Prevention dose = call.getArgument(0);
            ReflectionTestUtils.setField(dose, "id", 17);
            saved.add(dose);
            return null;
        }).when(dao).persist(any(Prevention.class));
        when(dao.findByTypeAndDemoNo("Inf", ACCENTED_PATIENT)).thenReturn(saved);
        try {
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", config);
            ReflectionTestUtils.setField(PreventionData.class, "preventionDao", dao);
            Document html = server.request(ADD).parameter("demographic_no", String.valueOf(ACCENTED_PATIENT))
                    .parameter("prevention", "Flu").render(AddPreventionDataDisambiguateJspIntegrationTest::prepareAdd)
                    .assertOk().document();
            String type = html.select("input[name=prevention]").val();
            String code = html.select("input[name=snomedId]").val();
            assertThat(type).isEqualTo("Inf");
            assertThat(code).isEqualTo("123");
            PreventionData.insertPreventionData("999998", String.valueOf(ACCENTED_PATIENT), "2026-01-15 12:00",
                    "999998", "", type, "0", "", "0", new ArrayList<>(), code, null);
            assertThat(PreventionData.getPrevention(new LoggedInInfo(), "Flu", ACCENTED_PATIENT))
                    .extracting(Prevention::getSnomedId).containsExactly("123");
        } finally {
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", oldConfig);
            ReflectionTestUtils.setField(PreventionData.class, "preventionDao", oldDao);
        }
    }

    @Nested
    class ChartVaccines {
        private static KieBase oldRules;
        private final List<Prevention> saved = new ArrayList<>();
        private final PreventionDao dao = SpringUtils.getBean(PreventionDao.class);
        private final PreventionExtDao extensions = SpringUtils.getBean(PreventionExtDao.class);
        private final Object oldDao = ReflectionTestUtils.getField(PreventionData.class, "preventionDao");
        private final PreventionDisplayConfig oldConfig = PreventionDisplayConfig.getInstance();

        @BeforeAll
        static void loadRules() throws Exception {
            oldRules = PreventionDSImpl.kieBase;
            PreventionDSImpl.kieBase = DroolsHelper.loadFromUrl(
                    ChartVaccines.class.getResource("/oscar/prevention/prevention.drl"));
        }

        @AfterAll
        static void restoreRules() {
            PreventionDSImpl.kieBase = oldRules;
        }

        @BeforeEach
        void useChartHistory() {
            doAnswer(call -> {
                Prevention dose = call.getArgument(0);
                ReflectionTestUtils.setField(dose, "id", 18 + saved.size());
                saved.add(dose);
                return null;
            }).when(dao).persist(any(Prevention.class));
            when(dao.findByTypeAndDemoNo(any(String.class), eq(CHART_PATIENT))).thenAnswer(call ->
                    saved.stream().filter(row -> row.getPreventionType().equals(call.getArgument(0))).toList());
            when(dao.findActiveByDemoId(CHART_PATIENT)).thenReturn(saved);
            when(dao.findNotDeletedByDemographicId(CHART_PATIENT)).thenReturn(saved);
            ReflectionTestUtils.setField(PreventionData.class, "preventionDao", dao);
        }

        @AfterEach
        void restoreChartHistory() {
            reset(dao, extensions);
            ReflectionTestUtils.setField(PreventionData.class, "preventionDao", oldDao);
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", oldConfig);
        }

        @Test
        void shouldRecognizeRecordedLot_onlyForTheOriginalVaccineLotAndDay() {
            Prevention dose = new Prevention();
            ReflectionTestUtils.setField(dose, "id", 18);
            dose.setSnomedId("123");
            dose.setPreventionDate(java.sql.Date.valueOf("2022-01-31"));
            when(dao.find(18)).thenReturn(dose);
            when(extensions.findByPreventionId(18)).thenReturn(List.of(
                    extension("brandSnomedId", "200"), extension("lot", "LOT-7")));

            assertThat(PreventionData.matchesRecordedLot("18", "123", "200", "LOT-7", "2022-01-31")).isTrue();
            assertThat(PreventionData.matchesRecordedLot("18", "123", "200", "LOT-7", "2022-02-01")).isFalse();
            assertThat(PreventionData.matchesRecordedLot("18", "123", "200", "LOT-8", "2022-01-31")).isFalse();
            assertThat(PreventionData.matchesRecordedLot("18", "123", "201", "LOT-7", "2022-01-31")).isFalse();
            assertThat(PreventionData.matchesRecordedLot("18", "456", "200", "LOT-7", "2022-01-31")).isFalse();
        }

        @Test
        void shouldFindTheChartDoseAsFluAndClearTheBundledReminder_whenInfPrefersAGenericLabel() throws Exception {
            Document chart = openChart();
            assertThat(chart.select(".recommendations").text()).contains("Needs Flu Shot");
            addFromChart(chart, "Generic influenza");
            assertThat(saved).extracting(Prevention::getPreventionType).containsExactly("Inf");
            assertThat(PreventionData.getPrevention(new LoggedInInfo(), "Flu", CHART_PATIENT))
                    .extracting(Prevention::getSnomedId).containsExactly("123");
            Document refreshed = openChart();
            assertThat(refreshed.select("input[name=printHP][value=Inf]")).isNotEmpty();
            assertThat(refreshed.text()).doesNotContain("Needs Flu Shot", "Decision Support Had Errors Running");
        }

        @Test
        void shouldKeepEitherSelectedLabelAndStoreBothDosesAsInf_whenTwoLabelsShareTheCode() throws Exception {
            var alternate = new CVCImmunization();
            alternate.setSnomedConceptId("123");
            alternate.setPicklistName("Influenza A & B");
            alternate.setGeneric(true);
            var catalogue = mock(CanadianVaccineCatalogueManager.class);
            var primary = SpringUtils.getBean(CVCImmunizationDao.class).findBySnomedConceptId("123");
            when(catalogue.getGenericImmunizationList()).thenReturn(List.of(primary, alternate));
            var config = preferredConfig(SpringUtils.getBean(CVCMappingDao.class), catalogue);
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", config);

            Document chart = openChart();
            addFromChart(chart, primary.getPicklistName());
            addFromChart(chart, alternate.getPicklistName());
            assertThat(saved).extracting(Prevention::getPreventionType).containsExactly("Inf", "Inf");
            assertThat(PreventionData.getPrevention(new LoggedInInfo(), "Flu", CHART_PATIENT))
                    .extracting(Prevention::getSnomedId).containsExactly("123", "123");
            assertThat(openChart().text()).doesNotContain("Needs Flu Shot", "Decision Support Had Errors Running");

            Document mismatch = server.request(ADD).parameter("demographic_no", String.valueOf(CHART_PATIENT))
                    .parameter("prevention", "Inf").parameter("snomedId", "456")
                    .parameter("vaccineLabel", alternate.getPicklistName())
                    .render(AddPreventionDataDisambiguateJspIntegrationTest::prepareAdd).assertOk().document();
            assertThat(mismatch.select("legend").text()).doesNotContain(alternate.getPicklistName());
            assertThat(mismatch.select("input[name=snomedId]").val()).isEqualTo("456");
        }

        @Test
        void shouldCountAPreviouslySavedGenericOnceOnlyWhenItsCodeMatches() throws Exception {
            saveDose("Generic influenza", "456");
            var user = new LoggedInInfo();
            assertThat(PreventionData.getPrevention(user, "Flu", CHART_PATIENT)).isEmpty();
            assertThat(openChart().select(".recommendations").text()).contains("Needs Flu Shot");

            saved.clear();
            saveDose("Generic influenza", "123");
            assertThat(PreventionData.getPrevention(user, "Flu", CHART_PATIENT)).containsExactly(saved.getFirst());
            assertThat(PreventionData.getPrevention(user, CHART_PATIENT).getNumberOfPreventionType("Inf")).isOne();
            Document chart = openChart();
            assertThat(chart.text()).doesNotContain("Needs Flu Shot", "Decision Support Had Errors Running");
            assertThat(chart.select("input[name=printHP][value='Generic influenza']")).isNotEmpty();
            assertThat(chart.select("input[name=printHP][value=Inf]")).isEmpty();
            assertThat(saved.getFirst().getPreventionType()).isEqualTo("Generic influenza");
            assertThat(saved.getFirst().getSnomedId()).isEqualTo("123");
        }

        @Test
        void shouldReusePageLookupsAndShowOnlyMatchingBadges_whenThereAreSeveralDoses() throws Exception {
            var mappings = SpringUtils.getBean(CVCMappingDao.class);
            var settings = SpringUtils.getBean(PreventionManager.class);
            var submissions = SpringUtils.getBean(DHIRSubmissionManager.class);
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", preferredConfig(mappings));
            saveDose("Td", null);
            saveDose("Td", null);
            when(submissions.findLatestStatuses(any())).thenReturn(Map.of(18, "Submitted"));
            clearInvocations(settings, submissions, mappings, extensions, dao);
            CarlosProperties properties = CarlosProperties.getInstance();
            String before = (String) properties.setProperty("PREVENTION_CLASSIC_VIEW", "no");
            try {
                Document chart = openChart();
                assertThat(entry(chart, 18).text()).contains("Submitted");
                assertThat(entry(chart, 19).text()).doesNotContain("Submitted");
                verify(settings).getHiddenItems();
                verify(settings).getCustomPreventionItems();
                verify(settings, never()).hideItem(any());
                verify(dao).findNotDeletedByDemographicId(CHART_PATIENT);
                verify(dao, never()).findByTypeAndDemoNo(any(), any());
                verify(mappings).findAmbiguousPreventionTypes();
                verify(submissions).findLatestStatuses(org.mockito.ArgumentMatchers.argThat(
                        ids -> ids.size() == 2 && ids.containsAll(List.of(18, 19))));
                verify(submissions, never()).findByPreventionId(any());
                verify(extensions, never()).findByPreventionId(any());
            } finally {
                reset(submissions);
                if (before == null) properties.remove("PREVENTION_CLASSIC_VIEW");
                else properties.setProperty("PREVENTION_CLASSIC_VIEW", before);
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"listed", "among the hidden types", "in the classic view"})
        void shouldNameTheVaccine_whenItsEntryIsFiledUnderTheCatchAllType(String place) throws Exception {
            var config = preferredConfig(SpringUtils.getBean(CVCMappingDao.class));
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", config);
            if ("among the hidden types".equals(place)) {
                fixtureItem(config, "OtherA").remove("showIfMinRecordNum");
            }
            saveDose("OtherA", null);
            saveDose("OtherA", null);
            // The import stores the name under cdsName only; the prevention form stores name.
            saved.getFirst().setPreventionExts(List.of(extension("cdsName", "FAKE Spikevax <b>[XBB]</b>")));
            saved.getLast().setPreventionExts(List.of(extension("name", "FAKE Clinic brand")));
            CarlosProperties properties = CarlosProperties.getInstance();
            String before = (String) properties.setProperty("PREVENTION_CLASSIC_VIEW",
                    "in the classic view".equals(place) ? "yes" : "no");
            try {
                Document chart = openChart();

                assertThat(chart.select("#otherElements .preventionProcedure"))
                        .hasSize("among the hidden types".equals(place) ? 2 : 0);
                assertThat(entry(chart, 18).text()).startsWith("Name: FAKE Spikevax <b>[XBB]</b> Age: ");
                assertThat(entry(chart, 18).select("b")).isEmpty();
                assertThat(entry(chart, 19).text()).startsWith("Name: FAKE Clinic brand Age: ");
            } finally {
                if (before == null) properties.remove("PREVENTION_CLASSIC_VIEW");
                else properties.setProperty("PREVENTION_CLASSIC_VIEW", before);
            }
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void shouldNameTheVaccineInTheHoverText_whenOnlyTheImportedNameIsStored(boolean hidden) throws Exception {
            var config = preferredConfig(SpringUtils.getBean(CVCMappingDao.class));
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", config);
            if (hidden) {
                fixtureItem(config, "Td").putAll(Map.of("minAge", "0", "maxAge", "1"));
                fixtureItem(config, "Td").remove("showIfMinRecordNum");
            }
            saveDose("Td", null);
            saveDose("Td", null);
            saved.getFirst().setPreventionExts(List.of(
                    extension("cdsName", "FAKE Td <b>[adsorbed]</b>"), extension("comments", "FAKE comment")));
            saved.getLast().setPreventionExts(List.of(extension("comments", "FAKE comment")));

            Document chart = openChart();

            assertThat(chart.select("#otherElements .preventionProcedure")).hasSize(hidden ? 2 : 0);
            // carlos-tooltip.js renders data-carlos-tooltip-body via text nodes and <br> splits, never innerHTML.
            assertThat(entry(chart, 18).hasAttr("data-boxover")).isFalse();
            assertThat(entry(chart, 18).attr("data-carlos-tooltip-body")).startsWith(
                    "Name: FAKE Td <b>[adsorbed]</b>\nFAKE comment\nAdministered By: ");
            assertThat(entry(chart, 18).select("b")).isEmpty();
            assertThat(entry(chart, 19).attr("data-carlos-tooltip-body")).startsWith("FAKE comment\nAdministered By: ");
            // The type already says what was given, so the entry itself stays as short as before.
            assertThat(entry(chart, 18).text()).startsWith("Age: ");
        }

        private Element entry(Document chart, int id) {
            var entries = chart.select(".preventionProcedure:has(button[data-url*='?id=" + id + "&'])");
            assertThat(entries).hasSize(1);
            return entries.first();
        }

        private void addFromChart(Document chart, String label) throws Exception {
            var links = chart.select("a[data-on-click='prevention.openPopup']").stream()
                    .filter(link -> label.equals(link.text())).toList();
            assertThat(links).hasSizeGreaterThan(1).allSatisfy(link -> assertThat(link.attr("href"))
                    .contains("/prevention/ViewAddPreventionData?", "snomedId=123&prevention=Inf&"));
            Element sidebar = links.stream().filter(link -> link.closest(".leftBox") != null).findFirst().orElseThrow();
            String url = sidebar.attr("href");
            var request = server.request(ADD);
            UriComponentsBuilder.fromUriString(url).build().getQueryParams().forEach((name, values) ->
                    request.parameter(name, URLDecoder.decode(values.getFirst(), StandardCharsets.UTF_8)));
            Document form = request.render(AddPreventionDataDisambiguateJspIntegrationTest::prepareAdd).assertOk().document();
            assertThat(form.select("legend").text()).contains(label);
            String type = form.select("input[name=prevention]").val();
            String code = form.select("input[name=snomedId]").val();
            assertThat(type).isEqualTo("Inf");
            assertThat(code).isEqualTo("123");
            saveDose(type, code);
        }

        private void saveDose(String type, String code) {
            PreventionData.insertPreventionData("999998", String.valueOf(CHART_PATIENT), LocalDate.now().minusMonths(2) + " 12:00",
                    "999998", "", type, "0", "", "0", new ArrayList<>(), code, null);
        }
    }

    @Test
    void shouldKeepTheRecordedTypeAndCode_whenOnlyNewMatchingDosesUseThePreferredType() throws Exception {
        Object oldDao = ReflectionTestUtils.getField(PreventionData.class, "preventionDao");
        PreventionDao dao = mock(PreventionDao.class);
        Prevention historical = new Prevention();
        ReflectionTestUtils.setField(historical, "id", 19);
        historical.setDemographicId(CHART_PATIENT);
        historical.setPreventionType("Generic influenza");
        historical.setSnomedId("123");
        historical.setProviderNo("999998");
        historical.setCreatorProviderNo("999998");
        historical.setPreventionDate(new Date());
        when(dao.find((Object) Integer.valueOf(19))).thenReturn(historical);
        try {
            ReflectionTestUtils.setField(PreventionData.class, "preventionDao", dao);
            Document direct = openForm("prevention", "Generic influenza", "123");
            assertThat(direct.select("input[name=prevention]").val()).isEqualTo("Inf");
            assertThat(direct.select("legend").text()).contains("Generic influenza");
            Document different = openForm("prevention", "Generic influenza", "456");
            assertThat(different.select("input[name=prevention]").val()).isEqualTo("Generic influenza");
            assertThat(different.select("input[name=snomedId]").val()).isEqualTo("456");
            Document edit = openForm("id", "19", "456");
            assertThat(edit.select("form")).as(edit.text()).isNotEmpty();
            assertThat(edit.select("input[name=prevention]").val()).isEqualTo("Generic influenza");
            assertThat(edit.select("input[name=snomedId]").val()).isEqualTo("123");
        } finally {
            ReflectionTestUtils.setField(PreventionData.class, "preventionDao", oldDao);
        }
    }

    @Test
    void shouldOpenTheEditFormWithTheImportedName_whenTheVaccineHasNoOtherName() throws Exception {
        Object oldDao = ReflectionTestUtils.getField(PreventionData.class, "preventionDao");
        PreventionExtDao extensions = SpringUtils.getBean(PreventionExtDao.class);
        PreventionDao dao = mock(PreventionDao.class);
        Prevention imported = new Prevention();
        ReflectionTestUtils.setField(imported, "id", 19);
        imported.setDemographicId(CHART_PATIENT);
        imported.setPreventionType("OtherA");
        imported.setProviderNo("999998");
        imported.setCreatorProviderNo("999998");
        imported.setPreventionDate(new Date());
        when(dao.find((Object) Integer.valueOf(19))).thenReturn(imported);
        when(extensions.findByPreventionId(19)).thenReturn(List.of(extension("cdsName", "FAKE \"Spikevax\" <XBB>")));
        try {
            ReflectionTestUtils.setField(PreventionData.class, "preventionDao", dao);
            Document edit = openForm("id", "19", "");
            assertThat(edit.select("input[name=name]").eachAttr("value")).containsExactly("FAKE \"Spikevax\" <XBB>");
        } finally {
            reset(extensions);
            ReflectionTestUtils.setField(PreventionData.class, "preventionDao", oldDao);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "Tdap, YYYY, 2019, Recorded date was year-only: 2019; the exact day is unknown.",
            "Tdap, YYYY-MM, 2019-05, Recorded date was year and month only: 2019-05; the exact day is unknown.",
            "H1N1, YYYY, 2019, Recorded date was year-only: 2019; the exact day is unknown.",
            "PAP, YYYY-MM, 2019-05, Recorded date was year and month only: 2019-05; the exact day is unknown.",
            "Smoking, YYYY, 2019, Recorded date was year-only: 2019; the exact day is unknown."})
    void shouldShowRecordedDateAndNoteItInComments_whenOnlyYearOrMonthIsKnown(
            String type, String format, String recorded, String note) throws Exception {
        for (String comment : new String[] {null, " ", "FAKE <b>comment</b>"}) {
            Document edit = openRecordedOn("2019-05-01", format, type, comment);

            assertThat(edit.select("textarea[name=comments]")).hasSize(1);
            assertThat(edit.selectFirst("textarea[name=comments]").wholeText())
                    .isEqualTo(comment == null || comment.isBlank() ? note : comment + "\n" + note);
            // The date box stays required: the exact day is the user's to type.
            Element date = edit.selectFirst("input[name=prevDate]");
            assertThat(date.attr("type")).isEqualTo("date");
            assertThat(date.hasAttr("required")).isTrue();
            assertThat(date.attr("aria-describedby")).startsWith("recordedDate");
            assertThat(edit.getElementById(date.attr("aria-describedby")).text()).contains("Recorded date: " + recorded + ".");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Tdap", "H1N1", "PAP", "Smoking"})
    void shouldLeaveCommentsAsStored_whenExactDayIsRecorded(String type) throws Exception {
        Document edit = openRecordedOn("2019-01-01", null, type, "FAKE comment");

        Element date = edit.selectFirst("input[name=prevDate]");
        assertThat(date.val()).isEqualTo("2019-01-01");
        assertThat(date.hasAttr("aria-describedby")).isFalse();
        assertThat(edit.selectFirst("textarea[name=comments]").wholeText()).isEqualTo("FAKE comment");
        assertThat(edit.text()).doesNotContain("Recorded date");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Tdap", "H1N1", "PAP", "Smoking"})
    void shouldNameTheCommentsAndExplainTheDateOnce_inEveryLayout(String type) throws Exception {
        Document edit = openRecordedOn("2019-01-01", "YYYY", type, null);

        assertThat(FieldNames.of(edit, "textarea[name=comments]")).containsExactly("Comments");
        assertThat(edit.select("[id^=recordedDate]")).hasSize(1);
    }

    /** The edit form of a saved prevention whose date is known to the precision {@code format} names. */
    private static Document openRecordedOn(String day, String format, String type, String comment) throws Exception {
        Object oldDao = ReflectionTestUtils.getField(PreventionData.class, "preventionDao");
        PreventionExtDao extensions = SpringUtils.getBean(PreventionExtDao.class);
        PartialDateDao dates = SpringUtils.getBean(PartialDateDao.class);
        PreventionDao dao = mock(PreventionDao.class);
        Prevention saved = new Prevention();
        ReflectionTestUtils.setField(saved, "id", 19);
        saved.setDemographicId(CHART_PATIENT);
        saved.setPreventionType(type);
        saved.setProviderNo("999998");
        saved.setCreatorProviderNo("999998");
        saved.setPreventionDate(java.sql.Timestamp.valueOf(day + " 00:00:00"));
        when(dao.find((Object) Integer.valueOf(19))).thenReturn(saved);
        when(dates.getFormat(PartialDate.PREVENTION, 19, PartialDate.PREVENTION_PREVENTIONDATE)).thenReturn(format);
        if (comment != null) {
            when(extensions.findByPreventionId(19)).thenReturn(List.of(extension("comments", comment)));
        }
        try {
            ReflectionTestUtils.setField(PreventionData.class, "preventionDao", dao);
            return openForm("id", "19", "");
        } finally {
            reset(extensions);
            when(dates.getFormat(PartialDate.PREVENTION, 19, PartialDate.PREVENTION_PREVENTIONDATE)).thenReturn(null);
            ReflectionTestUtils.setField(PreventionData.class, "preventionDao", oldDao);
        }
    }

    private static PreventionExt extension(String key, String value) {
        PreventionExt extension = new PreventionExt();
        extension.setKeyval(key);
        extension.setVal(value);
        return extension;
    }

    @Test
    void shouldKeepTheLookedUpLotForManualEntry_whenTheGenericHasNoBrands() throws Exception {
        Document fromLot = openForm("lotNumber", "LOT-123", "");
        assertThat(fromLot.select("#cvcName")).isEmpty();
        assertThat(fromLot.select("input[name=lot]")).hasSize(1);
        assertThat(fromLot.select("input[name=lot]").val()).isEqualTo("LOT-123");
        assertThat(fromLot.select("#expiryDate").val()).isEqualTo("2022-01-31");
        assertThat(fromLot.select("#cvcLotWarning")).hasSize(1);

        Document fromSearch = server.request(ADD).parameter("demographic_no", String.valueOf(CHART_PATIENT))
                .parameter("search", "1").parameter("snomedId", "123").parameter("brandSnomedId", "123")
                .render(AddPreventionDataDisambiguateJspIntegrationTest::prepareAdd).assertOk().document();
        assertThat(fromSearch.select("input[name=lot]")).hasSize(1);
        assertThat(fromSearch.select("input[name=lot]").val()).isEmpty();
    }

    @Test
    void shouldOfferOneLotFieldWithTheListOfItsLayout_forCatalogueAndOtherVaccines() throws Exception {
        Document catalogue = openForm("lotNumber", "LOT-123", "");
        assertThat(catalogue.select("#lot")).singleElement().satisfies(field -> {
            assertThat(field.attr("name")).isEqualTo("lot");
            assertThat(field.attr("aria-describedby")).isEqualTo("cvcLotWarning");
            assertThat(field.attr("data-on-input")).isEqualTo("prevention.manualLotInput");
        });
        assertThat(catalogue.select("select#cvcLot[name=cvcLot]")).hasSize(1);
        assertThat(FieldNames.of(catalogue, "[name=lot], [name=cvcLot]")).containsExactly("Lot:", "Lot:");
        assertThat(FieldNames.of(catalogue, "[name=doseUnit]")).singleElement().asString().isNotBlank();
        assertThat(catalogue.select("#lotDrop")).isEmpty();
        assertThat(catalogue.select("input#expiryDate[name=expiryDate]")).hasSize(1);

        Document other = openRecordedOn("2019-01-01", null, "Tdap", null);
        assertThat(other.select("#lot")).singleElement().satisfies(field -> {
            assertThat(field.attr("name")).isEqualTo("lot");
            assertThat(field.hasAttr("aria-describedby")).isFalse();
            assertThat(field.hasAttr("data-on-input")).isFalse();
        });
        assertThat(FieldNames.of(other, "#lot")).containsExactly("Lot:");
        assertThat(FieldNames.of(other, "#lotDrop")).containsExactly("Lot:");
        assertThat(other.select("select#lotDrop[name=lotItem] option").eachAttr("value")).containsExactly("-1");
        assertThat(other.select("#cvcLot, #cvcLotWarning, #expiryDate")).isEmpty();
    }

    @Test
    void shouldNeverPickAnArbitraryType_whenTwoConfiguredVaccinesPreferTheSameGeneric() throws Exception {
        Object oldConfig = ReflectionTestUtils.getField(PreventionDisplayConfig.class, "preventionDisplayConfig");
        var mappings = mock(CVCMappingDao.class);
        for (String type : List.of("Inf", "Td")) {
            var mapping = new CVCMapping();
            mapping.setOscarName(type);
            mapping.setPreferCVC(true);
            mapping.setCvcSnomedId("123");
            when(mappings.findMultipleByOscarName(type)).thenReturn(List.of(mapping));
        }
        try {
            var config = preferredConfig(mappings);
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", config);
            assertThat(config.getPrevention("Generic influenza")).containsEntry("addType", "Generic influenza");
            // The reverse lookup would otherwise return Inf simply because it was first.
            Document lot = openForm("lotNumber", "LOT-123", "");
            assertThat(lot.select("input[name=prevention]").val()).isEqualTo("Generic influenza");
            assertThat(lot.select("input[name=snomedId]").val()).isEqualTo("123");
        } finally {
            ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", oldConfig);
        }
    }

    private static Document openForm(String parameter, String value, String code) throws Exception {
        return server.request(ADD).parameter("demographic_no", String.valueOf(CHART_PATIENT))
                .parameter(parameter, value).parameter("snomedId", code)
                .render(AddPreventionDataDisambiguateJspIntegrationTest::prepareAdd).assertOk().document();
    }

    private static Document openChart() throws Exception {
        return server.request(INDEX).parameter("demographic_no", String.valueOf(CHART_PATIENT))
                .render(AddPreventionDataDisambiguateJspIntegrationTest::prepareIndex).assertOk().document();
    }

    /** Change only this test's private catalogue. Public lookups return detached copies. */
    @SuppressWarnings("unchecked")
    private static Map<String, String> fixtureItem(PreventionDisplayConfig config, String type) {
        var items = (Map<String, Map<String, String>>) ReflectionTestUtils.getField(config, "prevHash");
        return items.get(type);
    }

    private static PreventionDisplayConfig preferredConfig(CVCMappingDao mappings) {
        return preferredConfig(mappings, SpringUtils.getBean(CanadianVaccineCatalogueManager.class));
    }

    private static PreventionDisplayConfig preferredConfig(CVCMappingDao mappings,
                                                             CanadianVaccineCatalogueManager catalogue) {
        var oldMappings = PreventionDisplayConfig.cvcMapping;
        var oldVaccines = PreventionDisplayConfig.cvcImmunizationDao;
        var oldCatalogue = PreventionDisplayConfig.cvcManager;
        try {
            PreventionDisplayConfig.cvcMapping = mappings;
            PreventionDisplayConfig.cvcImmunizationDao = SpringUtils.getBean(CVCImmunizationDao.class);
            PreventionDisplayConfig.cvcManager = catalogue;
            var config = BeanUtils.instantiateClass(PreventionDisplayConfig.class);
            config.loadPreventions();
            return config;
        } finally {
            PreventionDisplayConfig.cvcMapping = oldMappings;
            PreventionDisplayConfig.cvcImmunizationDao = oldVaccines;
            PreventionDisplayConfig.cvcManager = oldCatalogue;
        }
    }

    /** What ViewAddPreventionDataDisambiguate forwards: the patient and the prevention type. */
    private static JspRenderServer.RenderedPage openPicker(int demographicNo) throws Exception {
        return openPicker(demographicNo, "Tdap");
    }

    private static JspRenderServer.RenderedPage openPicker(int demographicNo, String prevention) throws Exception {
        return server.request(PAGE)
                .parameter("demographic_no", String.valueOf(demographicNo))
                .parameter("prevention", prevention)
                .render(AddPreventionDataDisambiguateJspIntegrationTest::preparePicker)
                .assertOk();
    }

    /** The first cell of the status bar, where the page writes name, sex and age. */
    private static Element heading(Document html) {
        return html.selectFirst("table.TopStatusBar td");
    }

    /** The age the page computes, from the same birth date and the same utility. */
    private static String age(int demographicNo) {
        return UtilDateUtilities.calcAgeAtDate(patients.get(demographicNo).getBirthDay().getTime(), new Date());
    }

    private static Demographic patient(int demographicNo, String lastName) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(demographicNo);
        patient.setLastName(lastName);
        patient.setFirstName(FIRST_NAME);
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("15");
        return patient;
    }

    /** The session {@code <security:oscarSec>} reads; the bean grants the role read on _prevention. */
    private static LoggedInInfo signIn(HttpServletRequest request) {
        HttpSession session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("oneIdEmail", "test@example.invalid");
        session.setAttribute("user", "999998");
        LoggedInInfo clinician = new LoggedInInfo();
        clinician.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(session, clinician);
        return clinician;
    }

    private static void prepareIndex(HttpServletRequest request) {
        LoggedInInfo clinician = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (clinician == null) {
            clinician = signIn(request);
        }
        var assembler = new PreventionIndexViewModelAssembler(
                SpringUtils.getBean(DHIRSubmissionManager.class),
                SpringUtils.getBean(UserPropertyDAO.class),
                SpringUtils.getBean(PreventionManager.class),
                SpringUtils.getBean(PreventionDS.class),
                SpringUtils.getBean(CVCMappingDao.class),
                SpringUtils.getBean(ConsentDao.class));
        request.setAttribute("page", assembler.assemble(
                clinician,
                request.getParameter("demographic_no"),
                request.getSession(false),
                request.getContextPath(),
                false,
                false,
                request.getLocale()));
    }

    private static void prepareAdd(HttpServletRequest request) {
        LoggedInInfo clinician = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (clinician == null) {
            clinician = signIn(request);
        }
        var assembler = new AddPreventionViewModelAssembler(
                SpringUtils.getBean(CanadianVaccineCatalogueManager.class),
                SpringUtils.getBean(CVCMappingDao.class),
                SpringUtils.getBean(CVCImmunizationDao.class),
                SpringUtils.getBean(PartialDateDao.class),
                SpringUtils.getBean(PreventionsLotNrsDao.class),
                SpringUtils.getBean(ConsentDao.class));
        request.setAttribute("page", assembler.assemble(clinician, request, null));
    }

    private static void preparePicker(HttpServletRequest request) {
        LoggedInInfo clinician = signIn(request);
        var assembler = new PreventionDisambiguateViewModelAssembler(
                SpringUtils.getBean(CVCMappingDao.class),
                SpringUtils.getBean(CVCImmunizationDao.class));
        request.setAttribute("page", assembler.assemble(
                clinician,
                request.getParameter("prevention"),
                request.getParameter("demographic_no"),
                request.getParameter("prevResultDesc")));
    }

    private static void prepareReview(HttpServletRequest request, String demographicNo) {
        LoggedInInfo clinician = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (clinician == null) {
            clinician = signIn(request);
        }
        var assembler = new DhirReviewViewModelAssembler(SpringUtils.getBean(CanadianVaccineCatalogueManager.class));
        HttpSession session = request.getSession(false);
        request.setAttribute("page", assembler.assemble(
                clinician,
                new Bundle(),
                7,
                demographicNo,
                session != null && session.getAttribute("oneIdEmail") != null));
    }
}
