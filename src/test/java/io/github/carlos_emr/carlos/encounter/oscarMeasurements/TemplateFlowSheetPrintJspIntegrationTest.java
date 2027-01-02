/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDrugDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDxDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.FlowSheetDrug;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Custom Print of a flowsheet: the page on which the items are chosen, and the sheet its Preview
 * opens. The form of the first page is read back and sent as the browser sends it, so the sheet
 * is the one a user gets from the view the user chose.
 */
@DisplayName("Custom Print of a flowsheet")
@Tag("integration")
@Tag("measurement")
class TemplateFlowSheetPrintJspIntegrationTest {

    private static final String PRINT = "/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPrint.jsp";
    private static final int PATIENT = 101;
    private static final String PROVIDER = "999998";
    private static final String ATC = "A10BA02";

    @TempDir
    Path files;

    private final PreventionDao preventions = mock(PreventionDao.class);
    private final PartialDateDao partialDates = mock(PartialDateDao.class);
    private final FlowSheetCustomizationDao sheetCustomizations = mock(FlowSheetCustomizationDao.class);
    private final FlowSheetDrugDao sheetDrugs = mock(FlowSheetDrugDao.class);
    private final MeasurementTypeDao types = mock(MeasurementTypeDao.class);
    private final ValidationsDao validations = mock(ValidationsDao.class);
    private DemographicManager patients;
    private MeasurementTemplateFlowSheetConfig previousConfiguration;
    private Object previousCatalogue;

    @SuppressWarnings("unchecked")
    private static java.util.concurrent.atomic.AtomicReference<Object> measurementCatalogue() {
        return (java.util.concurrent.atomic.AtomicReference<Object>)
                ReflectionTestUtils.getField(MeasurementTypes.getInstance(), "catalog");
    }

    private Object previousPreventions;
    private Object previousExtensions;
    private Object previousPartialDates;
    private Object previousPreventionItems;
    private JspRenderServer server;

    @BeforeEach
    void startClinic() throws Exception {
        when(types.findAll()).thenReturn(List.of(type(1, "A1C")));
        MeasurementDao measurements = mock(MeasurementDao.class);
        when(measurements.findByType(PATIENT, "A1C")).thenReturn(List.of(
                reading(1, "6.5", "2026-01-05"), reading(2, "9.4", "2026-02-05"), reading(3, "8.8", "2026-03-05"),
                reading(4, "6.1", "2026-04-05")));
        when(preventions.findByTypeAndDemoNo("Flu", PATIENT)).thenReturn(List.of(
                dose(11, "2023-10-03"), dose(12, "2024-10-04"), dose(13, "2025-10-05")));
        // The list a clinic keeps in the order of the medication page, where an older one can stand first.
        DrugDao drugs = mock(DrugDao.class);
        when(drugs.findByDemographicIdAndAtc(PATIENT, ATC)).thenReturn(List.of(
                drug(21, "2024-01-02"), drug(23, "2026-03-04"), drug(22, "2025-02-03")));
        FlowSheetDrug drug = new FlowSheetDrug();
        drug.setAtcCode(ATC);
        when(sheetDrugs.getFlowSheetDrugs("fakeprint", PATIENT)).thenReturn(List.of(drug));
        FlowsheetDao settings = mock(FlowsheetDao.class);
        when(settings.findByName(anyString())).thenAnswer(call -> {
            Flowsheet setting = new Flowsheet();
            setting.setExternal(true);
            setting.setEnabled(true);
            return setting;
        });
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setFirstName("FAKE");
        patient.setLastName("FAKE-Patient");
        patient.setYearOfBirth("1960");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        patient.setSex("F");
        DemographicDao records = mock(DemographicDao.class);
        when(records.getDemographic(String.valueOf(PATIENT))).thenReturn(patient);
        patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(), any(Integer.class))).thenReturn(patient);
        when(patients.getDemographic(any(), anyString())).thenReturn(patient);

        server = JspRenderServer.builder(files)
                .jsp(PRINT)
                .grantRole("doctor", "x")
                .bean(MeasurementTypeDao.class, types)
                .bean(MeasurementDao.class, measurements)
                .bean(MeasurementsExtDao.class, mock(MeasurementsExtDao.class))
                .bean(ValidationsDao.class, validations)
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(PreventionDao.class, preventions)
                .bean(PreventionExtDao.class, mock(PreventionExtDao.class))
                .bean(PartialDateDao.class, partialDates)
                .bean(PreventionManager.class, mock(PreventionManager.class))
                .bean(CVCImmunizationDao.class, mock(CVCImmunizationDao.class))
                .bean(CVCMappingDao.class, mock(CVCMappingDao.class))
                .bean(CanadianVaccineCatalogueManager.class, mock(CanadianVaccineCatalogueManager.class))
                .bean(DrugDao.class, drugs)
                .bean(FlowSheetDrugDao.class, sheetDrugs)
                .bean(FlowSheetDxDao.class, mock(FlowSheetDxDao.class))
                .bean(FlowSheetCustomizationDao.class, sheetCustomizations)
                .bean(FlowSheetUserCreatedDao.class, mock(FlowSheetUserCreatedDao.class))
                .bean(FlowsheetDao.class, settings)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(DemographicDao.class, records)
                .bean(DemographicManager.class, patients)
                .start();

        previousCatalogue = measurementCatalogue().getAndSet(null);
        previousPreventionItems = ReflectionTestUtils.getField(PreventionDisplayConfig.class, "preventionDisplayConfig");
        previousPreventions = ReflectionTestUtils.getField(PreventionData.class, "preventionDao");
        previousExtensions = ReflectionTestUtils.getField(PreventionData.class, "preventionExtDao");
        previousPartialDates = ReflectionTestUtils.getField(PreventionData.class, "partialDateDao");
        ReflectionTestUtils.setField(PreventionData.class, "preventionDao", preventions);
        ReflectionTestUtils.setField(PreventionData.class, "preventionExtDao", mock(PreventionExtDao.class));
        ReflectionTestUtils.setField(PreventionData.class, "partialDateDao", partialDates);

        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        MeasurementTemplateFlowSheetConfig configuration = constructor.newInstance();
        var importService = mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.class);
        when(importService.importMeasurementsIsolatingFailures(org.mockito.ArgumentMatchers.anyList(), any(Boolean.class)))
                .thenReturn(new io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.BatchImportResult(List.of(), false));
        configuration.setFlowsheetDao(settings);
        configuration.setFlowSheetUserCreatedDao(mock(FlowSheetUserCreatedDao.class));
        configuration.setMeasurementTypeImportService(importService);
        configuration.setFlowsheetConfigPersistenceService(
                new io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.FlowsheetConfigPersistenceService(settings, importService));
        configuration.setFlowSheets(List.of(Files.writeString(files.resolve("fakeprint.xml"), """
                <flowsheet name="fakeprint" display_name="FAKE print sheet">
                  <indicator key="HIGH" colour="orange"/>
                  <item measurement_type="A1C" display_name="A1C" value_name="A1C">
                    <ruleset>
                      <rule indicationColor="HIGH"><condition type="getDataAsDouble" value="7-9"/></rule>
                      <rule indicationColor="LOW"><condition type="getDataAsDouble" value="&gt; 9"/></rule>
                    </ruleset>
                  </item>
                  <item prevention_type="Flu" display_name="Flu vaccine" guideline="FAKE"/>
                </flowsheet>""").toFile(),
                Files.writeString(files.resolve("periodicHealthVisit.xml"), preventionItemsOf("periodicHealthVisit.xml")).toFile()));
        previousConfiguration = MeasurementTemplateFlowSheetConfig.INSTANCE.get();
        MeasurementTemplateFlowSheetConfig.INSTANCE.set(configuration);
        // Loaded here and not by the first page: compiled rules are kept for the whole JVM, and rules compiled
        // during a request keep the class loader of a server that is closed when a later test runs them.
        MeasurementTemplateFlowSheetConfig.getInstance();
    }

    @AfterEach
    void stopClinic() throws Exception {
        if (server == null) {
            return;
        }
        MeasurementTemplateFlowSheetConfig.INSTANCE.set(previousConfiguration);
        measurementCatalogue().set(previousCatalogue);
        ReflectionTestUtils.setField(PreventionData.class, "preventionDao", previousPreventions);
        ReflectionTestUtils.setField(PreventionData.class, "preventionExtDao", previousExtensions);
        ReflectionTestUtils.setField(PreventionData.class, "partialDateDao", previousPartialDates);
        ReflectionTestUtils.setField(PreventionDisplayConfig.class, "preventionDisplayConfig", previousPreventionItems);
        server.close();
    }

    @Test
    void shouldPrintEveryValue_whenNoViewIsChosen() throws Exception {
        Document sheet = preview(selection(null));

        assertThat(a1c(sheet)).containsExactly("6.1", "8.8", "9.4", "6.5");
        assertThat(sheet.select("#print-view")).as("nothing is left out, so nothing is announced").isEmpty();
    }

    @Test
    void shouldPrintOnlyTheMarkedValues_whenOutOfRangeIsChosen() throws Exception {
        Document chosen = selection("outOfRange");
        assertThat(a1c(chosen)).containsExactly("8.8", "9.4");

        Document sheet = preview(chosen);

        assertThat(a1c(sheet)).containsExactly("8.8", "9.4");
        assertThat(sheet.select("#print-view").text()).startsWith("Out of Range:").doesNotContain("number of values");
        assertThat(sheet.select("#print-view").parents().is(".DoNotPrint")).isFalse();
        assertThat(sheet.select(".preventionProcedure:contains(8.8) p").attr("style")).contains("orange");
        assertThat(sheet.select(".preventionProcedure:contains(9.4) p").attr("style"))
                .as("a marked value is kept when the sheet has no colour for its mark").doesNotContain("background-color");
    }

    @Test
    void shouldPrintTheLatestValueOnly_whenLastOnlyIsChosen() throws Exception {
        Document sheet = preview(selection("lastOnly"));

        assertThat(a1c(sheet)).containsExactly("6.1");
        assertThat(doses(sheet)).containsExactly("2025-10-05");
        assertThat(prescriptions(sheet)).containsExactly("2026-03-04");
        assertThat(sheet.select("#print-view").text()).startsWith("Last Only:").doesNotContain("number of values");
    }

    @Test
    void shouldListOneDoseAndOnePrescription_whenLastOnlyIsChosen() throws Exception {
        Document chosen = selection("lastOnly");

        assertThat(a1c(chosen)).containsExactly("6.1");
        assertThat(doses(chosen)).containsExactly("2025-10-05");
        assertThat(prescriptions(chosen)).as("the newest, not the first on the medication page").containsExactly("2026-03-04");
    }

    @Test
    void shouldKeepTheOrderOfTheMedicationPage_whenAllAreShown() throws Exception {
        assertThat(prescriptions(selection(null))).containsExactly("2024-01-02", "2026-03-04", "2025-02-03");
    }

    @Test
    void shouldKeepADoseWithAnUncertainDate_whenLastOnlyIsChosen() throws Exception {
        when(partialDates.findFormatsByTableFieldAndIds(
                PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE, List.of(11, 12, 13)))
                .thenReturn(Map.of(11, PartialDate.YEARONLY));

        assertThat(doses(selection("lastOnly"))).containsExactly("2025-10-05", "2023");
    }

    @Test
    void shouldPrintTheChosenNumberOfMarkedValues_whenOutOfRangeIsChosen() throws Exception {
        Document sheet = preview(selection("outOfRange"), "printStyleA1C", "num", "numEleA1C", "1");

        assertThat(a1c(sheet)).as("the latest value is in range and does not use up the number").containsExactly("8.8");
        assertThat(sheet.select("#print-view").text()).as("9.4 is marked too, and is left out").contains("number of values");
    }

    @Test
    void shouldPrintTheChosenNumber_whenLastOnlyIsChosen() throws Exception {
        Document sheet = preview(selection("lastOnly"), "printStyleA1C", "num", "numEleA1C", "2");

        assertThat(a1c(sheet)).containsExactly("6.1", "8.8");
        assertThat(sheet.select("#print-view").text()).contains("number of values");
    }

    @Test
    void shouldPrintTheChosenPeriod_whenLastOnlyIsChosen() throws Exception {
        Document sheet = preview(selection("lastOnly"),
                "printStyleA1C", "range", "sDateA1C", "2026-01-01", "eDateA1C", "2026-02-28");

        assertThat(a1c(sheet)).containsExactly("9.4", "6.5");
        assertThat(sheet.select("#print-view").text()).contains("date range");
    }

    @ParameterizedTest
    @ValueSource(strings = {"all", "LASTONLY", "\"><b>FAKE</b>"})
    void shouldPrintEveryValue_whenTheViewIsUnknown(String view) throws Exception {
        Document chosen = selection(view);

        assertThat(chosen.select("#flowsheetPrintForm input[name=show]")).isEmpty();
        assertThat(a1c(preview(chosen))).containsExactly("6.1", "8.8", "9.4", "6.5");
    }

    @Test
    void shouldListShinglesVaccines_onThePeriodicHealthVisitSheet() throws Exception {
        Document page = periodicHealthVisit(Map.of("Var", "2001-01-01", "VZ", "2002-02-02", "Zostavax", "2011-01-11",
                "LZV", "2012-02-12", "RZV", "2023-03-23"));

        assertThat(vaccineLines(page, "Zoster")).containsExactly(
                Map.entry("Zoster vaccine (Shingrix)", List.of("2023-03-23")),
                Map.entry("Zoster vaccine (Zostavax)", List.of("2012-02-12", "2011-01-11")));
        assertThat(doses(page)).as("chickenpox vaccine").doesNotContain("2001-01-01", "2002-02-02");
    }

    @Test
    void shouldListTheAdultVaccine_onTheAdacelLineOfThePeriodicHealthVisitSheet() throws Exception {
        Document page = periodicHealthVisit(Map.of("DTaP", "1961-01-11", "dTap", "2012-02-12", "Tdap", "2023-03-23"));

        assertThat(vaccineLines(page, "Adacel")).containsExactly(
                Map.entry("Adacel (tdaP)", List.of("2023-03-23", "2012-02-12")));
        assertThat(doses(page)).as("the children's vaccine").doesNotContain("1961-01-11");
    }

    /** The print of the Periodic Health Visit sheet for a patient with one dose of each of these types. */
    private Document periodicHealthVisit(Map<String, String> given) throws Exception {
        int id = 30;
        for (var one : given.entrySet()) {
            when(preventions.findByTypeAndDemoNo(one.getKey(), PATIENT)).thenReturn(List.of(
                    dose(++id, one.getKey(), one.getValue())));
        }
        return open(server.request(PRINT).parameter("demographic_no", String.valueOf(PATIENT)).parameter("template", "phv"));
    }

    /** The vaccine lines whose heading holds the name, each with the dates of the doses it lists. */
    private static Map<String, List<String>> vaccineLines(Document page, String name) {
        Map<String, List<String>> lines = new TreeMap<>();
        for (var line : page.select("div.preventionSection:has(div.headPrevention:contains(" + name + "))")) {
            lines.put(line.select("div.headPrevention").text(), line.select("div.preventionProcedure").eachText().stream()
                    .map(text -> text.replaceFirst(".*Date: ([0-9-]+).*", "$1")).toList());
        }
        return lines;
    }

    @Test
    void shouldKeepVisitOnFilterAndBackLinks_whenPrintingFromTracker() throws Exception {
        var page = open(server.request(PRINT).parameter("demographic_no", String.valueOf(PATIENT))
                .parameter("template", "fakeprint").parameter("htracker", "true").parameter("appointmentNo", "501"));

        assertThat(page.expectFirst("a[href*=ViewHealthTracker]").attr("href")).contains("appointmentNo=501");
        assertThat(page.expectFirst("#lastOnly-btn").attr("href")).contains("htracker", "appointmentNo=501");
        assertThat(page.expectFirst("#flowsheetPrintForm input[name=appointmentNo]").val()).isEqualTo("501");
    }

    /** The page on which the items are chosen, in one of its views. */
    private Document selection(String view) throws Exception {
        var request = server.request(PRINT).parameter("demographic_no", String.valueOf(PATIENT)).parameter("template", "fakeprint");
        return open(view == null ? request : request.parameter("show", view));
    }

    /** The sheet that Preview opens after every item was ticked and the given fields were changed. */
    private Document preview(Document chosen, String... changes) throws Exception {
        var form = chosen.expectForm("#flowsheetPrintForm");
        form.select("input[name=printHP]").attr("checked", "checked");
        for (int i = 0; i < changes.length; i += 2) {
            var field = form.expectFirst("[name=" + changes[i] + "]");
            field.select("option").removeAttr("selected");
            field.select("option[value=" + changes[i + 1] + "]").attr("selected", "selected");
            field.val(changes[i + 1]);
        }
        var request = server.request(PRINT).post();
        for (var entry : form.formData()) {
            request.parameter(entry.key(), entry.value());
        }
        return open(request);
    }

    private Document open(JspRenderServer.Request request) throws Exception {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        var assembler = new io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil
                .CarlosTemplateFlowsheetPrintViewModelAssembler(sheetDrugs, patients,
                        new io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler(
                                types, validations));
        return request.render(page -> {
            page.getSession().setAttribute("user", PROVIDER);
            page.getSession().setAttribute("userrole", "doctor");
            LoggedInInfo.setLoggedInInfoIntoSession(page.getSession(), user);
            String demographicNo = page.getParameter("demographic_no");
            String templateName = page.getParameter("template");
            var customizations = sheetCustomizations.getFlowSheetCustomizations(
                    templateName, PROVIDER, Integer.parseInt(demographicNo));
            var flowsheet = MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(
                    templateName, PROVIDER, Integer.parseInt(demographicNo),
                    customizations == null ? List.of() : customizations);
            page.setAttribute("page", assembler.assemble(page, user, demographicNo, flowsheet));
        }).assertOk().document();
    }

    private static List<String> a1c(Document page) {
        return shown(page, "A1C: (\\S+) .*");
    }

    private static List<String> doses(Document page) {
        return shown(page, "Age: .* Date: ([0-9-]+).*");
    }

    private static List<String> prescriptions(Document page) {
        return shown(page, "FAKE metformin Date: ([0-9-]+).*");
    }

    /** A shipped sheet without its measurements, whose types would have to be imported into a database. */
    private static String preventionItemsOf(String shippedSheet) throws Exception {
        String sheet = Files.readString(
                Path.of("src/main/resources/oscar/encounter/oscarMeasurements/flowsheets").resolve(shippedSheet));
        String items = Pattern.compile("<item prevention_type=.*?</item>", Pattern.DOTALL).matcher(sheet).results()
                .map(MatchResult::group).collect(Collectors.joining());
        return sheet.substring(sheet.indexOf("<flowsheet"), sheet.indexOf('>', sheet.indexOf("<flowsheet")) + 1)
                + items + "</flowsheet>";
    }

    /** The values of the rows that are neither hidden themselves nor in a hidden section. */
    private static List<String> shown(Document page, String pattern) {
        return page.select(".preventionProcedure").stream()
                .filter(row -> !row.attr("style").contains("display:none") && !row.parents().is("[style*=display:none]"))
                .map(row -> row.text()).filter(text -> text.matches(pattern))
                .map(text -> text.replaceFirst(pattern, "$1")).toList();
    }

    private static MeasurementType type(int id, String name) {
        MeasurementType type = new MeasurementType();
        ReflectionTestUtils.setField(type, "id", id);
        type.setType(name);
        type.setTypeDisplayName(name);
        type.setTypeDescription(name);
        type.setMeasuringInstruction("%");
        type.setValidation("0");
        return type;
    }

    private static Measurement reading(int id, String value, String date) {
        Measurement reading = new Measurement();
        ReflectionTestUtils.setField(reading, "id", id);
        reading.setType("A1C");
        reading.setDemographicId(PATIENT);
        reading.setProviderNo(PROVIDER);
        reading.setDataField(value);
        reading.setMeasuringInstruction("%");
        reading.setComments("");
        reading.setDateObserved(day(date));
        return reading;
    }

    private static Prevention dose(int id, String date) {
        return dose(id, "Flu", date);
    }

    private static Prevention dose(int id, String type, String date) {
        Prevention dose = new Prevention();
        ReflectionTestUtils.setField(dose, "id", id);
        dose.setPreventionType(type);
        dose.setDemographicId(PATIENT);
        dose.setPreventionDate(day(date));
        return dose;
    }

    private static Drug drug(int id, String date) {
        Drug drug = new Drug();
        ReflectionTestUtils.setField(drug, "id", id);
        drug.setDemographicId(PATIENT);
        drug.setAtc(ATC);
        drug.setBrandName("FAKE metformin");
        drug.setGenericName("FAKE metformin");
        drug.setRxDate(java.sql.Date.valueOf(date));
        return drug;
    }

    private static Date day(String date) {
        return Date.from(LocalDate.parse(date).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
