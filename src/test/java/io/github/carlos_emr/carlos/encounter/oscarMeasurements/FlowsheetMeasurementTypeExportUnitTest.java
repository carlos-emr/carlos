/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ImportMeasurementTypes;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

/**
 * A flowsheet export embeds the definition of each measurement type it can load, so that the
 * export is self-contained; a type that cannot be loaded is left out.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("measurement")
class FlowsheetMeasurementTypeExportUnitTest extends CarlosUnitTestBase {

    private static final String FLOWSHEET = "<flowsheet name=\"fakeFlow\" display_name=\"FAKE Flowsheet\">"
            + "<indicator key=\"LOW\" colour=\"blue\"/>"
            + "<item measurement_type=\"FAKEM\" display_name=\"FAKE item\" graphable=\"no\" value_name=\"FAKEM\"/>"
            + "</flowsheet>";

    private static final String NL = "\r\n";
    private static final String VALIDATION = "<validationRule name=\"FAKE full rule\" maxValue=\"300.0\" minValue=\"0.0\""
            + " isDate=\"false\" isNumeric=\"true\" regularExp=\"^[0-9]+$\" maxLength=\"12\" minLength=\"1\" />";

    private MeasurementTemplateFlowSheetConfig config;
    private MockedConstruction<ImportMeasurementTypes> importMeasurementTypes;
    private MockedConstruction<EctMeasurementTypeBeanHandler> lookups;
    private EctMeasurementTypesBean loaded;

    @BeforeEach
    void createConfiguration() throws Exception {
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        config = constructor.newInstance();
        config.setMeasurementTypeImportService(mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        var validations = createAndRegisterMock(ValidationsDao.class);
        var rule = new Validations();
        rule.setName("FAKE full rule");
        rule.setMaxValue(300.0);
        rule.setMinValue(0.0);
        rule.setMaxLength(12);
        rule.setMinLength(1);
        rule.setRegularExp("^[0-9]+$");
        rule.setNumeric(true);
        rule.setDate(false);
        when(validations.findByName("FAKE full rule")).thenReturn(List.of(rule));
        loaded = new EctMeasurementTypesBean();
        loaded.setType("FAKEM");
        loaded.setTypeDesc("FAKE measurement & description");
        loaded.setTypeDisplayName("FAKE <display> name");
        loaded.setMeasuringInstrc("FAKE instruction");
        loaded.setValidationName("FAKE full rule");
        importMeasurementTypes = mockConstruction(ImportMeasurementTypes.class);
        lookups = mockConstruction(EctMeasurementTypeBeanHandler.class,
                (handler, context) -> when(handler.getMeasurementType(any())).thenReturn(loaded));
    }

    @AfterEach
    void closeConstructionMocks() {
        try {
            if (lookups != null) {
                lookups.close();
            }
        } finally {
            if (importMeasurementTypes != null) {
                importMeasurementTypes.close();
            }
        }
    }

    @Test
    void shouldEmbedMeasurementTypeDefinition_whenTheTypeIsLoaded() {
        MeasurementFlowSheet flowsheet = config.validateFlowsheet(FLOWSHEET);
        assertThat(flowsheet).isNotNull();

        XmlElement exported = config.getExportFlowsheet(flowsheet);

        assertThat(exported.toXml(XmlFormat.pretty())).isEqualTo(
                "<flowsheet name=\"fakeFlow\" display_name=\"FAKE Flowsheet\" dxcode_triggers=\"\" program_triggers=\"\">" + NL
                + "  <indicator key=\"LOW\" colour=\"blue\" />" + NL
                + "  <item measurement_type=\"FAKEM\" display_name=\"FAKE item\" graphable=\"no\" value_name=\"FAKEM\" />" + NL
                + "  <measurement type=\"FAKEM\" typeDesc=\"FAKE measurement &amp; description\" typeDisplayName=\"FAKE &lt;display&gt; name\" measuringInstrc=\"FAKE instruction\">" + NL
                + "    " + VALIDATION + NL
                + "  </measurement>" + NL
                + "</flowsheet>");
    }
}
