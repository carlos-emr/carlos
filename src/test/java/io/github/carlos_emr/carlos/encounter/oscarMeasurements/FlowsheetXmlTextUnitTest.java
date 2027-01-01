/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ExportMeasurementType;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ImportMeasurementTypes;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RecommendationCondition;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetCondition;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.xml.XmlGoldens;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import java.io.StringReader;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedConstruction;

/**
 * Freezes the XML text that flowsheet and measurement-type export produce (indented form) and how
 * flowsheet XML is read back, ahead of the replacement of its XML library (#5482).
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("measurement")
class FlowsheetXmlTextUnitTest extends CarlosUnitTestBase {

    private static final String SHIPPED_DIRECTORY = "/oscar/encounter/oscarMeasurements/flowsheets/";

    private static final String ITEM_PAYLOAD = "<item measurement_type=\"A1C\" display_name=\"FAKE A1C\""
            + " graphable=\"yes\" value_name=\"A1C\"><rules>"
            + "<recommendation strength=\"warning\" message=\"FAKE A1C overdue &amp; unreviewed\">"
            + "<condition type=\"monthrange\" param=\"\" value=\"&gt;6\"/>"
            + "<condition type=\"getDataAsDouble\" param=\"\" value=\"&lt;7\"/></recommendation></rules>"
            + "<ruleset><rule indicationColor=\"HIGH\"><condition type=\"getDataAsDouble\" value=\"&gt;7\"/>"
            + "<condition type=\"isMale\"/></rule></ruleset></item>";

    private MeasurementTemplateFlowSheetConfig config;
    private MockedConstruction<ImportMeasurementTypes> importMeasurementTypes;
    private MockedConstruction<EctMeasurementTypeBeanHandler> measurementTypeLookups;

    @BeforeEach
    void createUnregisteredConfiguration() throws Exception {
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        config = constructor.newInstance();
        config.setMeasurementTypeImportService(mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        importMeasurementTypes = mockConstruction(ImportMeasurementTypes.class);
        measurementTypeLookups = mockConstruction(EctMeasurementTypeBeanHandler.class);
    }

    @AfterEach
    void closeConstructionMocks() {
        try {
            if (measurementTypeLookups != null) {
                measurementTypeLookups.close();
            }
        } finally {
            if (importMeasurementTypes != null) {
                importMeasurementTypes.close();
            }
        }
    }

    /** Adapter from the tree element a test receives as {@code Object} to its indented text. */
    private static String pretty(Object element) {
        return ((XmlElement) element).toXml(XmlFormat.pretty());
    }

    /** Parses one rule element and builds its target colour. */
    private static TargetColour targetColourFrom(String xml) throws Exception {
        return new TargetColour(XmlUtils.createSecureXmlTreeParser().parse(new StringReader(xml)).getRootElement());
    }

    private static EctMeasurementTypesBean measurementType(String validationName) {
        var bean = new EctMeasurementTypesBean();
        bean.setType("FAKEM");
        bean.setTypeDesc("FAKE measurement & description");
        bean.setTypeDisplayName("FAKE <display> name");
        bean.setMeasuringInstrc("FAKE instruction");
        bean.setValidationName(validationName);
        return bean;
    }

    private void registerValidations() {
        var validations = createAndRegisterMock(ValidationsDao.class);
        var full = new Validations();
        full.setName("FAKE full rule");
        full.setMaxValue(300.0);
        full.setMinValue(0.0);
        full.setMaxLength(12);
        full.setMinLength(1);
        full.setRegularExp("^[0-9]+$");
        full.setNumeric(true);
        full.setDate(false);
        when(validations.findByName("FAKE full rule")).thenReturn(List.of(full));
        when(validations.findByName("FAKE absent rule")).thenReturn(List.of());
    }

    @Test
    void shouldExportMeasurementType_asIndentedXml() {
        registerValidations();

        XmlGoldens.assertMatches("measurement-export-full.xml",
                new ExportMeasurementType().export(measurementType("FAKE full rule")));
    }

    @Test
    void shouldExportMinimalMeasurementType_asIndentedXml() {
        registerValidations();

        XmlGoldens.assertMatches("measurement-export-minimal.xml",
                new ExportMeasurementType().export(measurementType("FAKE absent rule")));
    }

    @Test
    void shouldWriteItemPayload_asIndentedXml() {
        var item = config.getItemFromString(ITEM_PAYLOAD);
        assertThat(item).isNotNull();

        XmlGoldens.assertMatches("flowsheet-item-payload.xml", pretty(config.getItemFromObject(item)));
    }

    static Stream<String> bundledFlowsheets() throws URISyntaxException, java.io.IOException {
        Path directory = Path.of(FlowsheetXmlTextUnitTest.class.getResource(SHIPPED_DIRECTORY).toURI());
        try (Stream<Path> files = Files.list(directory)) {
            return files.filter(Files::isRegularFile)
                    .map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".xml"))
                    .sorted()
                    .toList().stream();
        }
    }

    @ParameterizedTest
    @MethodSource("bundledFlowsheets")
    void shouldExportBundledFlowsheet_asIndentedXml(String resource) throws Exception {
        String xml;
        try (var stream = getClass().getResourceAsStream(SHIPPED_DIRECTORY + resource)) {
            assertThat(stream).as("bundled flowsheet resource %s", resource).isNotNull();
            xml = new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        MeasurementFlowSheet flowsheet = config.validateFlowsheet(xml);
        assertThat(flowsheet).as("bundled flowsheet %s must load", resource).isNotNull();

        String name = resource.substring(0, resource.length() - ".xml".length());
        XmlGoldens.assertMatches("flowsheet-export-" + name + ".xml", pretty(config.getExportFlowsheet(flowsheet)));
    }

    @Test
    void shouldReadItemBack_fromStoredPayload() {
        String payload = pretty(config.getItemFromObject(config.getItemFromString(ITEM_PAYLOAD)));

        var reread = config.getItemFromString(payload);

        assertThat(reread).isNotNull();
        assertThat(pretty(config.getItemFromObject(reread))).isEqualTo(payload);
    }

    @Test
    void shouldReturnNull_whenStoredPayloadIsMalformed() {
        assertThat(config.getItemFromString("<item")).isNull();
    }

    @Test
    void shouldReportLineAndColumn_whenFlowsheetXmlIsMalformed() {
        try (LogCapture capture = LogCapture.forLogger(MeasurementTemplateFlowSheetConfig.class)) {
            assertThat(config.validateFlowsheet("<flowsheet>\n<item></flowsheet>")).isNull();

            assertThat(capture.messages())
                    .anyMatch(message -> message.startsWith("Unable to parse uploaded flowsheet XML at line 2 column "));
        }
    }

    @Test
    void shouldThrowNullPointer_whenConditionTypeIsNull() {
        assertThatThrownBy(() -> new RecommendationCondition().getFlowsheetXML())
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new TargetCondition().getFlowsheetXML())
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldFindConditions_whenRuleElementIsNamespaced() throws Exception {
        TargetColour colour = targetColourFrom("<rule xmlns=\"flowsheets.oscarehr.org\" indicationColor=\"HIGH\">"
                + "<condition type=\"getDataAsDouble\" value=\"&gt;7\"/></rule>");

        assertThat(colour.getIndicationColor()).isEqualTo("HIGH");
        assertThat(colour.getTargetConditions()).singleElement()
                .satisfies(condition -> assertThat(condition.getType()).isEqualTo("getDataAsDouble"));
    }
}
