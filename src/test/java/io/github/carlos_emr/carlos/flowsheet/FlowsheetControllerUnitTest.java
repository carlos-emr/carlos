/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

import java.io.File;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument;
import io.github.carlos_emr.carlos.utility.LegacyXmlBeans;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("clinical")
class FlowsheetControllerUnitTest extends FlowsheetUnitTestBase {

    private static final Path SHIPPED = Path.of("src/main/resources/oscar/encounter/oscarMeasurements/flowsheets");
    private static final String TEMPLATE = "FAKE template";

    private final ProviderDao providers = mock(ProviderDao.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final Icd9Dao diagnoses = mock(Icd9Dao.class);
    private final MeasurementTemplateFlowSheetConfig config = mock(MeasurementTemplateFlowSheetConfig.class);
    private MockedStatic<MeasurementTemplateFlowSheetConfig> configLookup;

    @TempDir
    private Path files;

    @BeforeEach
    void setUp() {
        configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class);
        configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
        when(config.getFileMap()).thenReturn(new Hashtable<>());
        flowsheet.setName("ab12");
        flowsheet.setCreatedDate(new Date());
        open(FlowsheetController.class,
                () -> new FlowsheetController(flowsheets, definitions, providers, patients, diagnoses));
    }

    @AfterEach
    void closeConfiguration() {
        configLookup.close();
    }

    @Test
    void shouldListTheFlowsheetsOfCarlos_withoutThoseOfTheClinic() throws Exception {
        MeasurementFlowSheet shipped = mock(MeasurementFlowSheet.class);
        MeasurementFlowSheet own = mock(MeasurementFlowSheet.class);
        when(own.isCustom()).thenReturn(true);
        when(config.getFlowsheetDisplayNames())
                .thenReturn(new Hashtable<>(Map.of("diab", "Diabetes", "ab12", "FAKE own")));
        when(config.getFlowSheet("diab")).thenReturn(shipped);
        when(config.getFlowSheet("ab12")).thenReturn(own);

        JsonNode listed = read("FlowsheetListSystem").get("results");

        assertThat(listed).hasSize(1);
        assertThat(listed.at("/0/displayName").asText()).isEqualTo("Diabetes");
    }

    @Test
    void shouldNameTheDiagnoses_thatOfferAFlowsheet() throws Exception {
        Icd9 diabetes = new Icd9();
        diabetes.setDescription("FAKE diabetes");
        when(diagnoses.findByCode("250")).thenReturn(diabetes);
        flowsheet.setDxcodeTriggers("icd9:250,icd9:333,icd10:F44,unclassified");
        when(flowsheets.findActiveByScope("clinic")).thenReturn(List.of(flowsheet));

        List<String> labels = List.of("FAKE diabetes(icd9:250)", "icd9:333", "icd10:F44", "unclassified");
        assertThat(texts(read("FlowsheetList", "scope", "clinic").at("/results/0/triggers"))).isEqualTo(labels);
        assertThat(texts(read("FlowsheetDetails", "id", "7").get("triggers"))).isEqualTo(labels);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "FAKE99"})
    void shouldShowAndListAFlowsheet_whenItsCreatorIsNotKnown(String creator) throws Exception {
        flowsheet.setCreatedBy(creator);
        when(flowsheets.findActiveByScope("clinic")).thenReturn(List.of(flowsheet));

        assertThat(read("FlowsheetDetails", "id", "7").get("createdBy").asText()).isEmpty();
        assertThat(read("FlowsheetList", "scope", "clinic").at("/results/0/createdBy").asText()).isEmpty();
    }

    @Test
    void shouldListTheFlowsheetsOfPatients_whenOneOfThemIsGone() throws Exception {
        Demographic patient = mock(Demographic.class);
        when(patient.getFormattedName()).thenReturn("FAKE, Patient");
        when(patients.getDemographicById(12)).thenReturn(patient);
        when(flowsheets.findActiveByScope("patient")).thenReturn(List.of(forPatient(12), forPatient(13)));

        assertThat(read("FlowsheetList", "scope", "patient").get("results").findValuesAsText("details"))
                .containsExactly("FAKE, Patient", "");
    }

    @Test
    void shouldShowTheItems_withMeasurementsAndPreventions() throws Exception {
        define("<item measurement_type=\"WT\" display_name=\"Weight\" graphable=\"no\"/>"
                + "<item prevention_type=\"Flu\" display_name=\"Flu vaccine\"/>",
                "<measurement type=\"WT\" measuringInstrc=\"in kg\"><validationRule name=\"FAKE range\"/>"
                + "</measurement>");

        JsonNode items = read("FlowsheetDetails", "id", "7").get("items");

        assertThat(items.findValuesAsText("type")).containsExactly("WT", "Flu");
        assertThat(items.findValuesAsText("kind")).containsExactly("MEASUREMENT", "PREVENTION");
        assertThat(items.at("/0/graphable").asText()).isEqualTo("no");
        assertThat(items.at("/0/measuringInstruction").asText()).isEqualTo("in kg");
        assertThat(items.at("/0/validation").asText()).isEqualTo("FAKE range");
        assertThat(items.at("/1/validation").isNull()).isTrue();
    }

    @Test
    void shouldShowAFlowsheetWithoutItems_untilTheFirstIsAdded() throws Exception {
        assertThat(read("FlowsheetDetails", "id", "7").get("items").isEmpty()).isTrue();
        assertThat(send("GET", "FlowsheetDetails", "id", "8").getStatus()).isEqualTo(404);
    }

    @Test
    void shouldOfferTheValuesOfATemplate_forTheNewFlowsheet() throws Exception {
        MeasurementFlowSheet template = mock(MeasurementFlowSheet.class);
        when(template.getWarningColour()).thenReturn("#E00000");
        when(template.getDxTriggersString()).thenReturn("icd9:250");
        when(config.getFlowSheet(TEMPLATE)).thenReturn(template);

        JsonNode values = read("FlowsheetTemplateDetails", "template", TEMPLATE);

        assertThat(values.get("warningColour").asText()).isEqualTo("#E00000");
        assertThat(values.get("dxTriggers").asText()).isEqualTo("icd9:250");
        assertThat(send("GET", "FlowsheetTemplateDetails", "template", "FAKE gone").getStatus()).isEqualTo(404);
    }

    @Test
    void shouldStoreAnEmptyFlowsheet_whenNoTemplateIsChosen() throws Exception {
        assertThat(add("scope", "providers", "providerNo", "101", "name", "FAKE sheet").getStatus()).isEqualTo(200);

        FlowSheetUserCreated added = added();
        assertThat(added.getXmlContent()).isNull();
        assertThat(added.getDisplayName()).isEqualTo("FAKE sheet");
        assertThat(added.getScope()).as("either spelling is stored as the present one").isEqualTo("provider");
        assertThat(added.getScopeProviderNo()).isEqualTo("101");
        assertThat(added.getCreatedBy()).isEqualTo("999998");
        verify(config).reloadFlowsheets();
    }

    @ParameterizedTest
    @CsvSource({"'',", "FAKE,", "patient,", "provider,", "provider,''"})
    void shouldRefuseAFlowsheet_thatDoesNotSayWhomItIsFor(String scope, String providerNo) throws Exception {
        assertThat(add("scope", scope, providerNo == null ? "name" : "providerNo", "").getStatus()).isEqualTo(400);

        verify(flowsheets, never()).persist(any());
    }

    static Stream<Path> shippedTemplates() throws Exception {
        try (var templates = Files.list(SHIPPED)) {
            return templates.filter(file -> file.toString().endsWith(".xml")).sorted().toList().stream();
        }
    }

    @ParameterizedTest
    @MethodSource("shippedTemplates")
    void shouldCopyEveryItemAndRule_fromTheChosenTemplate(Path template) throws Exception {
        XmlElement original = tree(Files.readString(template, StandardCharsets.UTF_8));
        when(config.getFileMap()).thenReturn(new Hashtable<>(Map.of(TEMPLATE, template.toFile())));

        assertThat(addFromTemplate().getStatus()).isEqualTo(200);

        String stored = added().getXmlContent();
        assertThat(stored).as("the lookups by scope remove exactly this namespace")
                .contains("<flowsheet xmlns=\"flowsheets.oscarehr.org\" ");
        XmlElement copy = tree(stored.replace(" xmlns=\"flowsheets.oscarehr.org\"", ""));
        assertThat(elements(copy, "item")).isEqualTo(elements(original, "item"));
        assertThat(elements(copy, "measurement")).isEqualTo(elements(original, "measurement"));
        assertThat(elements(copy, "indicator")).isEqualTo(elements(original, "indicator"));
        assertThat(copy.getAttributeValue("ds_rules")).isEqualTo(original.getAttributeValue("ds_rules"));
        assertThat(copy.getAttributeValue("display_name")).isEqualTo("FAKE sheet");
        assertThat(copy.getAttributeValue("dxcode_triggers")).isEqualTo("icd9:250");
        assertThat(copy.getAttributeValue("is_universal")).isNull();
        // The item editor reads the first header only.
        var editor = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, stored).getFlowsheet();
        assertThat(editor.getHeaderArray()).hasSize(1);
        assertThat(editor.getHeaderArray(0).getItemArray()).hasSameSizeAs(elements(original, "item"));
        assertThat(editor.getMeasurementArray()).hasSameSizeAs(elements(original, "measurement"));
    }

    @Test
    void shouldCopyFlowsheetThatIsNotAFile_fromItsLoadedDefinition() throws Exception {
        // Uploaded flowsheets and the clinic's own ones are in the template list too.
        MeasurementFlowSheet uploaded = mock(MeasurementFlowSheet.class);
        when(config.getFlowSheet(TEMPLATE)).thenReturn(uploaded);
        when(config.getExportFlowsheet(uploaded)).thenReturn(tree("<flowsheet name=\"uploaded\""
                + " display_name=\"Uploaded\" ds_rules=\"diab.drl\"><item measurement_type=\"WT\"/></flowsheet>"));

        assertThat(addFromTemplate().getStatus()).isEqualTo(200);

        assertThat(added().getXmlContent()).contains("measurement_type=\"WT\"").contains("ds_rules=\"diab.drl\"");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"<flowsheet", "<other/>"})
    void shouldRefuseToSave_whenTheTemplateCannotBeCopied(String content) throws Exception {
        if (content != null) {
            File unreadable = Files.writeString(files.resolve("FAKE.xml"), content).toFile();
            when(config.getFileMap()).thenReturn(new Hashtable<>(Map.of(TEMPLATE, unreadable)));
        }

        assertThat(addFromTemplate().getStatus()).isEqualTo(400);

        verify(flowsheets, never()).persist(any());
        verify(config, never()).reloadFlowsheets();
    }

    @Test
    void shouldForgetADeletedFlowsheet_atOnce() throws Exception {
        change("FlowsheetDelete", "id", "7");

        verify(flowsheets).remove(7);
        verify(config).evictDeletedCustomFlowsheet(7);
        verify(config).reloadFlowsheets();
    }

    @ParameterizedTest
    @CsvSource({"FlowsheetAdd,scope,clinic", "FlowsheetDelete,id,7"})
    void shouldReportTheStoredChange_whenTheFlowsheetsCannotBeReadAgain(String address, String name, String value)
            throws Exception {
        doThrow(new QueryTimeoutException("FAKE import timeout")).when(config).reloadFlowsheets();

        JsonNode answer = new ObjectMapper().readTree(send("POST", address, name, value).getContentAsString());

        assertThat(answer.get("success").asBoolean()).isTrue();
        assertThat(answer.get("refreshPending").asBoolean()).isTrue();
    }

    private MockHttpServletResponse add(String... parameters) throws Exception {
        return send("POST", "FlowsheetAdd", parameters);
    }

    private MockHttpServletResponse addFromTemplate() throws Exception {
        return add("scope", "clinic", "template", TEMPLATE, "name", "FAKE sheet", "triggers", "icd9:250",
                "recommendationColour", "yellow", "warningColour", "#E00000");
    }

    private FlowSheetUserCreated added() {
        ArgumentCaptor<FlowSheetUserCreated> stored = ArgumentCaptor.forClass(FlowSheetUserCreated.class);
        verify(flowsheets).persist(stored.capture());
        return stored.getValue();
    }

    private static FlowSheetUserCreated forPatient(int demographicNo) {
        FlowSheetUserCreated own = new FlowSheetUserCreated();
        own.setCreatedDate(new Date());
        own.setScope(FlowSheetUserCreated.SCOPE_PATIENT);
        own.setScopeDemographicNo(demographicNo);
        return own;
    }

    private static List<String> texts(JsonNode array) {
        return array.valueStream().map(JsonNode::asText).toList();
    }

    private static XmlElement tree(String xml) throws Exception {
        return XmlUtils.createSecureXmlTreeParser().parse(new StringReader(xml)).getRootElement();
    }

    private static List<String> elements(XmlElement root, String name) {
        return root.getDescendants(name).stream().map(element -> element.toXml(XmlFormat.raw())).toList();
    }
}
