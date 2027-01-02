/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDxDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService;
import io.github.carlos_emr.carlos.commn.web.FlowSheetCustomController;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RecommendationCondition;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Update Flowsheet, opened for an item of a flowsheet and sent as the browser sends it: the rules
 * that are stored must be the rules the item had, whatever kind they are.
 */
@DisplayName("Update Flowsheet")
@Tag("integration")
@Tag("measurement")
class UpdateFlowsheetJspIntegrationTest {

    private static final String UPDATE = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/UpdateFlowsheet.jsp";
    private static final String EDIT = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp";
    private static final Path SHIPPED_FLOWSHEETS = Path.of("src/main/resources/oscar/encounter/oscarMeasurements/flowsheets");
    private static final String CHANGE = "/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomUpdateMeasurement";
    private static final String STORED = "/carlos/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomEditor";
    private static final String REFUSED = EDIT;
    private static final String PROVIDER = "999998";
    private static final String CUSTOM_ITEM = """
            <flowsheet name="fakesheet" display_name="FAKE sheet"><item measurement_type="WT" display_name="Weight" value_name="Weight">
            <rules><recommendation strength="%s" message="FAKE"><condition type="%s" value="5"/></recommendation></rules></item></flowsheet>""";

    @TempDir
    Path files;

    private final FlowSheetCustomizationDao stored = mock(FlowSheetCustomizationDao.class);
    private final FlowSheetCustomizationService customizationService = mock(FlowSheetCustomizationService.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final DemographicManager demographicManager = mock(DemographicManager.class);
    private final MeasurementTypeDao measurementTypeDao = mock(MeasurementTypeDao.class);
    private final ValidationsDao validationsDao = mock(ValidationsDao.class);
    private final MeasurementTypeLoader measurementTypeLoader = mock(MeasurementTypeLoader.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private MeasurementTemplateFlowSheetConfig previousConfiguration;
    private JspRenderServer server;

    @BeforeEach
    void startClinic() throws Exception {
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        FlowsheetDao settings = mock(FlowsheetDao.class);
        when(settings.findByName(anyString())).thenAnswer(call -> {
            Flowsheet setting = new Flowsheet();
            setting.setExternal(true);
            setting.setEnabled(true);
            return setting;
        });
        when(patients.getDemographic("1001")).thenReturn(new Demographic());
        server = JspRenderServer.builder(files)
                .jsp(UPDATE, EDIT)
                .grantRole("doctor", "x", security)
                .bean(FlowSheetCustomizationDao.class, stored)
                .bean(FlowSheetCustomizationService.class, customizationService)
                .bean(FlowSheetUserCreatedDao.class, mock(FlowSheetUserCreatedDao.class))
                .bean(FlowSheetDxDao.class, mock(FlowSheetDxDao.class))
                .bean(FlowsheetDao.class, settings)
                .bean(MeasurementTypeDao.class, measurementTypeDao)
                .bean(ValidationsDao.class, validationsDao)
                .bean(MeasurementTypeLoader.class, measurementTypeLoader)
                .bean(DemographicDao.class, patients)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(DemographicManager.class, demographicManager)
                .start();
        previousConfiguration = MeasurementTemplateFlowSheetConfig.INSTANCE.get();
    }

    @AfterEach
    void stopClinic() throws Exception {
        if (server != null) {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previousConfiguration);
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"BCTR", "FAS", "STIS", "POSK", "MCCS", "COGA", "FAHS", "ECHK", "BMI"})
    void shouldKeepTheShippedRules_whenTheyAreNotTouched(String item) throws Exception {
        use(periodicHealthVisit());

        assertThat(update("phv", item)).isEqualTo(STORED);

        assertThat(rules(storedItem().getRecommendations())).isNotEmpty()
                .isEqualTo(rules(shippedItem("phv", item).getRecommendations()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE<b>", "fakeKind"})
    void shouldRefuseTheUpdate_whenTheRuleIsOfAnUnknownKind(String kind) throws Exception {
        use(Files.writeString(files.resolve("fakesheet.xml"), CUSTOM_ITEM.formatted("warning", kind.replace("<", "&lt;"))));
        Document page = open("fakesheet", "WT");
        assertThat(page.select("select[name=type1c1] option[selected]").eachText()).containsExactly(kind);

        assertThat(send(page)).as("another kind of rule must not take its place").isEqualTo(REFUSED);
        verify(stored, never()).persist(any());
    }

    @Test
    void shouldRefuseTheUpdate_whenTheStrengthIsUnknown() throws Exception {
        use(Files.writeString(files.resolve("fakesheet.xml"), CUSTOM_ITEM.formatted("urgent", "monthrange")));

        assertThat(update("fakesheet", "WT")).isEqualTo(REFUSED);
        verify(stored, never()).persist(any());
    }

    @Test
    void shouldRemoveACondition_whenItIsNotSet() throws Exception {
        use(periodicHealthVisit());
        Document page = open("phv", "BCTR");

        choose(page, "type1c1", "-1");
        assertThat(send(page)).isEqualTo(STORED);

        assertThat(storedItem().getRecommendations()).isEmpty();
    }

    @Test
    void shouldStoreARuleForSex_whenItIsAddedOnTheBlankRow() throws Exception {
        use(periodicHealthVisit());
        Document page = open("phv", "BCTR");

        choose(page, "strength2", "hidden");
        choose(page, "type2c1", "isMale");
        assertThat(send(page)).isEqualTo(STORED);

        assertThat(rules(storedItem().getRecommendations())).containsExactly("hidden/: patientAge//>49", "hidden/: isMale//");
    }

    @Test
    void shouldNameEveryChoice_inTheLanguageOfTheUser() throws Exception {
        use(periodicHealthVisit());

        for (String language : List.of("en", "es", "fr", "pl", "pt-BR")) {
            Document page = render(server.request(UPDATE).header("Accept-Language", language), false, "phv", "BCTR");
            assertThat(page.select("select[name=type1c1] option").eachAttr("value")).contains("-1")
                    .containsAll(RecommendationCondition.TYPES).hasSize(RecommendationCondition.TYPES.size() + 1);
            assertThat(page.select("select[name=type1c1] option, select[name=strength1] option").eachText()).as(language)
                    .hasSize(10).doesNotHaveDuplicates().allSatisfy(label -> assertThat(label).isNotBlank().doesNotContain("???"));
            assertThat(page.html()).doesNotContain("???");
        }
    }

    @ParameterizedTest
    @CsvSource({"omdDiabetesFlowsheet.xml,diab2,BP,165/100", "omdChf.xml,chf,BP,165/100",
            "diabetesQueensFlowsheet.xml,diab3,BP,165/100", "inrFlowsheet.xml,inrFlow,INR,5.5"})
    void shouldKeepMarkingAHighValue_whenOnlyTheLabelIsChanged(String file, String flowsheet, String item, String high)
            throws Exception {
        use(shipped(file));
        assertThat(mark(MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(flowsheet), item, high)).isEqualTo("HIGH 1");
        Document page = open(flowsheet, item);

        page.expectFirst("input[name=display_name]").val("FAKE label");
        assertThat(send(page)).isEqualTo(STORED);

        MeasurementFlowSheet updated = updated(flowsheet);
        assertThat(updated.getFlowSheetItem(item).getDisplayName()).isEqualTo("FAKE label");
        assertThat(mark(updated, item, high)).as("the marks of the sheet's rules file").isEqualTo("HIGH 1");
    }

    /** Three colours overlap on purpose: a value gets the last one whose limit it has passed. */
    @Test
    void shouldKeepEveryMark_whenNothingIsChanged() throws Exception {
        use(shipped("painAssistant.xml"));
        MeasurementFlowSheet before = MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet("pain");
        assertThat(List.of(mark(before, "ORSK", "2"), mark(before, "ORSK", "5"), mark(before, "ORSK", "8")))
                .containsExactly("LOW", "HIGH", "HIGH 1");

        assertThat(update("pain", "ORSK")).isEqualTo(STORED);

        MeasurementFlowSheet after = updated("pain");
        assertThat(List.of(mark(after, "ORSK", "2"), mark(after, "ORSK", "5"), mark(after, "ORSK", "8")))
                .containsExactly("LOW", "HIGH", "HIGH 1");
    }

    @Test
    void shouldMarkByTheTargetOfTheUser_whenTheItemHasARulesFile() throws Exception {
        use(shipped("omdDiabetesFlowsheet.xml"));
        assertThat(open("diab2", "BMI").select("#shipped-marks")).as("an item without a rules file").isEmpty();
        Document page = open("diab2", "BP");
        assertThat(page.select("#shipped-marks").text()).as("the user must know that a target replaces the marks")
                .contains("replaces");

        choose(page, "targettype1c1", "getNumberFromSplit");
        page.expectFirst("input[name=targetvalue1c1]").val(">160/");
        page.expectFirst("input[name=col1][value=HIGH]").attr("checked", "checked");
        assertThat(send(page)).isEqualTo(STORED);

        MeasurementFlowSheet updated = updated("diab2");
        assertThat(mark(updated, "BP", "165/100")).isEqualTo("HIGH");
        assertThat(mark(updated, "BP", "150/100")).isNull();
    }

    @Test
    void shouldKeepTheGuidelineEmpty_whenTheItemHasNone() throws Exception {
        use(shipped("omdDiabetesFlowsheet.xml"));

        assertThat(update("diab2", "ECG")).isEqualTo(STORED);

        assertThat(storedItem().getGuideline()).isEmpty();
    }

    @Test
    void shouldNameTheBoxesOfTheItem_forAScreenReader() throws Exception {
        use(shipped("omdDiabetesFlowsheet.xml"));

        assertThat(FieldNames.of(open("diab2", "ECG"),
                "input[name=display_name], input[name=guideline], input[name=value_name]"))
                .containsExactly("Display Name:", "Guideline:", "Value Name:");
    }

    @Test
    void shouldNameTheListOfMeasurements_whenAnItemIsAddedToTheFlowsheet() throws Exception {
        use(shipped("omdDiabetesFlowsheet.xml"));

        Document page = render(server.request(EDIT), true, "diab2", "ECG");

        assertThat(FieldNames.of(page, "select[name=measurement]")).containsExactly("Select a Measurement");
    }

    @Test
    void shouldKeepVisitInLinksAndCustomizations_whenEditingFromTracker() throws Exception {
        use(shipped("omdDiabetesFlowsheet.xml"));
        Document page = render(server.request(EDIT).parameter("demographic", "1001")
                .parameter("htracker", "true").parameter("appointmentNo", "501"), true, "diab2", "ECG");

        assertThat(page.expectFirst("a[href*=ViewHealthTracker]").attr("href")).contains("&appointmentNo=501");
        assertThat(page.select("a[href*=ViewUpdateFlowsheet]").eachAttr("href"))
                .isNotEmpty().allSatisfy(link -> assertThat(link).contains("&htracker&appointmentNo=501"));
        assertThat(page.expectFirst("#editFlowsheetBody").attr("data-settings"))
                .contains("\"fromTracker\":true", "\"appointmentNo\":\"501\"");
        assertThat(page.expectFirst("#FlowSheetCustomActionForm input[type=hidden][name=appointmentNo]").val())
                .isEqualTo("501");
    }

    @Test
    void shouldRejectMalformedVisit_whenOpeningEditorFromTracker() throws Exception {
        use(shipped("omdDiabetesFlowsheet.xml"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> renderPage(
                        server.request(EDIT).parameter("demographic", "1001")
                                .parameter("htracker", "true").parameter("appointmentNo", "abc"), true, "diab2", "ECG"))
                .isInstanceOf(IllegalStateException.class)
                .hasCauseInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .satisfies(ex -> assertThat(((org.springframework.web.server.ResponseStatusException) ex.getCause())
                        .getStatusCode().value()).isEqualTo(400));
    }

    @Test
    void shouldKeepVisitOnSubmitAndCancel_whenEditingFromTracker() throws Exception {
        use(shipped("omdDiabetesFlowsheet.xml"));
        Document page = render(server.request(UPDATE).parameter("htracker", "true")
                .parameter("appointmentNo", "501"), false, "diab2", "ECG");

        assertThat(page.expectFirst("form input[name=appointmentNo]").val()).isEqualTo("501");
        assertThat(page.expectFirst("a:contains(Cancel)").attr("href")).contains("htracker", "appointmentNo=501");
    }

    private Path periodicHealthVisit() throws Exception {
        return shipped("periodicHealthVisit.xml");
    }

    /** A shipped sheet; its list of measurement types belongs in the clinic's database, which is not under test. */
    private Path shipped(String file) throws Exception {
        String sheet = Files.readString(SHIPPED_FLOWSHEETS.resolve(file)).replaceAll("(?s)<measurement .*?</measurement>", "");
        return Files.writeString(files.resolve(file), sheet);
    }

    private void use(Path flowsheet) throws Exception {
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        MeasurementTemplateFlowSheetConfig configuration = constructor.newInstance();
        FlowsheetDao settings = mock(FlowsheetDao.class);
        when(settings.findByName(anyString())).thenAnswer(call -> {
            Flowsheet setting = new Flowsheet();
            setting.setExternal(true);
            setting.setEnabled(true);
            return setting;
        });
        var importService = mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.class);
        when(importService.importMeasurementsIsolatingFailures(org.mockito.ArgumentMatchers.anyList(), any(Boolean.class)))
                .thenReturn(new io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.BatchImportResult(List.of(), false));
        configuration.setFlowsheetDao(settings);
        configuration.setFlowSheetUserCreatedDao(mock(FlowSheetUserCreatedDao.class));
        configuration.setMeasurementTypeImportService(importService);
        configuration.setFlowsheetConfigPersistenceService(
                new io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.FlowsheetConfigPersistenceService(settings, importService));
        configuration.setMeasurementTypeBeanHandler(
                new io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler(
                        measurementTypeDao, validationsDao));
        configuration.setValidationsDao(validationsDao);
        configuration.setFlowSheets(List.of(flowsheet.toFile()));
        MeasurementTemplateFlowSheetConfig.INSTANCE.set(configuration);
        // Loaded here and not by the first page: compiled rules are kept for the whole JVM, and rules compiled
        // during a request keep the class loader of a server that is closed when a later test runs them.
        MeasurementTemplateFlowSheetConfig.getInstance();
    }

    private static FlowSheetItem shippedItem(String flowsheet, String item) {
        return MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(flowsheet).getFlowSheetItem(item);
    }

    private String update(String flowsheet, String item) throws Exception {
        return send(open(flowsheet, item));
    }

    private Document open(String flowsheet, String item) throws Exception {
        return render(server.request(UPDATE), false, flowsheet, item);
    }

    private Document render(JspRenderServer.Request request, boolean edit, String flowsheet, String item)
            throws Exception {
        return renderPage(request, edit, flowsheet, item).assertOk().document();
    }

    private JspRenderServer.RenderedPage renderPage(JspRenderServer.Request request, boolean edit,
            String flowsheet, String item) throws Exception {
        var updateAssembler = new io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil
                .CarlosUpdateFlowsheetViewModelAssembler(demographicManager);
        var editAssembler = new io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil
                .CarlosEditFlowsheetViewModelAssembler(customizationService, patients, measurementTypeLoader);
        return request.parameter("flowsheet", flowsheet).parameter("measurement", item).render(page -> {
            page.getSession().setAttribute("user", PROVIDER);
            page.getSession().setAttribute("userrole", "doctor");
            LoggedInInfo.setLoggedInInfoIntoSession(page.getSession(), user);
            WebApplicationContext beans = mock(WebApplicationContext.class);
            when(beans.getBean(FlowSheetCustomizationDao.class)).thenReturn(stored);
            page.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, beans);
            var templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
            String scope = page.getParameter("scope");
            String demographic = io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil
                    .CarlosEditFlowsheetViewModelAssembler.resolveDemographic(page, null);
            Integer patientId = (demographic != null && !demographic.isEmpty() && demographic.matches("\\d+"))
                    ? Integer.valueOf(demographic) : null;
            List<FlowSheetCustomization> custList;
            if ("clinic".equals(scope)) {
                custList = stored.getFlowSheetCustomizations(flowsheet);
            } else if (patientId == null) {
                custList = stored.getFlowSheetCustomizations(flowsheet, PROVIDER);
            } else {
                custList = stored.getFlowSheetCustomizations(flowsheet, PROVIDER, patientId);
            }
            if (custList == null) {
                custList = List.of();
            }
            MeasurementFlowSheet mFlowsheet = templateConfig.getFlowSheet(flowsheet, PROVIDER, patientId, custList);
            if (edit) {
                MeasurementFlowSheet savedFlowsheet = templateConfig.getFlowSheet(flowsheet, PROVIDER, patientId);
                boolean forAllPatients = templateConfig.getFlowSheet(flowsheet) != null;
                boolean forProvider = patientId == null || templateConfig.getFlowSheet(flowsheet, PROVIDER, null) != null;
                page.setAttribute("page", editAssembler.assemble(page, user, flowsheet, null, null,
                        savedFlowsheet, mFlowsheet, custList, forAllPatients, forProvider, templateConfig));
            } else {
                page.setAttribute("page", updateAssembler.assemble(page, user, page.getLocale(), mFlowsheet));
            }
        });
    }

    private static void choose(Document page, String list, String value) {
        var options = page.expectFirst("select[name=" + list + "]").select("option");
        options.removeAttr("selected");
        assertThat(options.select("[value=" + value + "]").attr("selected", "selected")).as(list + " offers " + value).hasSize(1);
    }

    /** Sends the form of the page to its address, and says where the user is afterwards. */
    private String send(Document page) throws Exception {
        var editAssembler = mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil
                .CarlosEditFlowsheetViewModelAssembler.class);
        var service = new io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService(
                stored, mock(SecurityInfoManager.class));
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any(Integer.class))).thenReturn(true);
        var persister = new io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationPersister(stored, service);
        var patientHeaders = mock(io.github.carlos_emr.carlos.demographic.PatientHeaderViewModelAssembler.class);
        try (PageServletFixture pages = PageServletFixture.with(security, FlowSheetCustomController.class,
                () -> new FlowSheetCustomController(persister, stored, service, security, patientHeaders, editAssembler,
                        new io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler(
                                measurementTypeDao, validationsDao)))) {
            MockHttpServletRequest request = pages.signedIn("POST", CHANGE);
            for (var entry : page.expectForm("form[action$=" + CHANGE + "]").formData()) {
                request.addParameter(entry.key(), entry.value());
            }
            request.addPreferredLocale(Locale.ENGLISH);
            MockHttpServletResponse response = pages.send(request);
            return response.getForwardedUrl() == null ? StringUtils.substringBefore(response.getRedirectedUrl(), "?")
                    : response.getForwardedUrl();
        }
    }

    private FlowSheetItem storedItem() {
        return MeasurementTemplateFlowSheetConfig.getInstance().getItemFromString(storedUpdate().getPayload());
    }

    private FlowSheetCustomization storedUpdate() {
        var saved = ArgumentCaptor.forClass(FlowSheetCustomization.class);
        verify(stored).persist(saved.capture());
        return saved.getValue();
    }

    /** The flowsheet as the chart opens it after the update. */
    private MeasurementFlowSheet updated(String flowsheet) {
        return MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(flowsheet, List.of(storedUpdate()));
    }

    /** The indicator the flowsheet gives a reading, or {@code null} for a reading it does not mark. */
    private static String mark(MeasurementFlowSheet flowsheet, String item, String value) {
        var reading = new EctMeasurementsDataBean();
        reading.setDemo("1001");
        reading.setType(item);
        reading.setDataField(value);
        flowsheet.runRulesForMeasurement(null, reading);
        return reading.getIndicationColour();
    }

    /** What a rule means: strength, text and conditions; a missing attribute means the same as an empty one. */
    private static List<String> rules(List<Recommendation> recommendations) {
        List<String> rules = new ArrayList<>();
        for (Recommendation rule : recommendations) {
            StringBuilder text = new StringBuilder(rule.getStrength() + "/" + Objects.toString(rule.getText(), "") + ":");
            for (var condition : rule.getRecommendationCondition()) {
                text.append(' ').append(condition.getType()).append('/').append(Objects.toString(condition.getParam(), ""))
                        .append('/').append(Objects.toString(condition.getValue(), ""));
            }
            rules.add(text.toString());
        }
        return rules;
    }
}
