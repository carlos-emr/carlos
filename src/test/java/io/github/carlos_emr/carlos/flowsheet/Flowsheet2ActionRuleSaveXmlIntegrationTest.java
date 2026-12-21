/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ImportMeasurementTypes;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.test.xml.XmlGoldens;
import java.util.Map;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.Mock;

/**
 * Freezes the XML text that {@link Flowsheet2Action} stores when a rule is saved into a clinic's
 * own flowsheet, and what the flowsheet loader makes of that text (#5482).
 *
 * <p>The stored text keeps the {@code xmlns="flowsheets.oscarehr.org"} declaration on the root
 * element exactly as written, because {@code MeasurementTemplateFlowSheetConfig} later strips that
 * literal text to read the flowsheet. A writer that reordered or rewrote the declaration would make
 * the flowsheet load empty without an error.
 *
 * @since 2026-12-21
 */
@Tag("integration")
@Tag("clinical")
class Flowsheet2ActionRuleSaveXmlIntegrationTest extends CarlosWebTestBase {

    private static final String STORED = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!-- FAKE clinic flowsheet -->
            <flowsheet xmlns="flowsheets.oscarehr.org" name="FAKE1" display_name="FAKE one" zeta="1" alpha="2">
              <item measurement_type="A1C" display_name="A1C &gt;= 7" value_name="A1C" graphable="yes"><rules/></item>
              <item value_name="BP" measurement_type="BP" display_name="BP"/>
            </flowsheet>
            """;

    @Mock
    private FlowSheetUserCreatedDao flowsheetUserCreatedDao;
    @Mock
    private ValidationsDao validationsDao;

    private FlowSheetUserCreated flowsheet;

    @BeforeEach
    void setUpAction() {
        replaceSpringUtilsBean(FlowSheetUserCreatedDao.class, flowsheetUserCreatedDao);
        replaceSpringUtilsBean(ValidationsDao.class, validationsDao);
        mockRequest.setMethod("POST");
        denyPrivilege("_admin", "r");
        denyPrivilege("_admin", "w");
        allowPrivilege("_admin.flowsheet", "r");
        allowPrivilege("_admin.flowsheet", "w");
        flowsheet = new FlowSheetUserCreated();
        flowsheet.setXmlContent(STORED);
        when(flowsheetUserCreatedDao.find(1)).thenReturn(flowsheet);
    }

    private void saveWarning(String value) throws Exception {
        mockResponse.reset();
        addRequestParameters(Map.of("method", "saveFlowsheetItemWarning", "flowsheetId", "1",
                "measurementType", "A1C", "strength", "warning", "condition", "monthrange",
                "value", value, "message", "FAKE review A1C"));
        assertThat(executeAction(new Flowsheet2Action())).isEqualTo(ActionSupport.NONE);
    }

    private void saveTarget(String type, String value) throws Exception {
        mockResponse.reset();
        addRequestParameters(Map.of("method", "saveFlowsheetItemTarget", "flowsheetId", "1",
                "measurementType", "BP", "indicator", "HIGH", "type", type, "value", value));
        assertThat(executeAction(new Flowsheet2Action())).isEqualTo(ActionSupport.NONE);
    }

    @Test
    void shouldKeepNamespaceTextTheLoaderStrips_afterRuleSave() throws Exception {
        saveWarning("3 - 6");

        assertThat(mockResponse.getStatus()).isEqualTo(200);
        String saved = flowsheet.getXmlContent();
        assertThat(saved).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n<!-- FAKE clinic flowsheet -->"
                + "<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"FAKE1\" display_name=\"FAKE one\" zeta=\"1\" alpha=\"2\">");
        assertThat(saved).endsWith("</flowsheet>\r\n");
        XmlGoldens.assertMatches("flowsheet-warning-saved.xml", saved);
    }

    @Test
    void shouldAddTargetUnderExistingIndicator_whenTargetIsSavedTwice() throws Exception {
        saveTarget("getDataAsDouble", ">7");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        saveTarget("isMale", "");
        assertThat(mockResponse.getStatus()).isEqualTo(200);

        XmlGoldens.assertMatches("flowsheet-target-saved-twice.xml", flowsheet.getXmlContent());
    }

    @Test
    void shouldLoadEveryItem_whenSavedFlowsheetIsReadBack() throws Exception {
        saveWarning("3 - 6");
        String saved = flowsheet.getXmlContent();

        // The literal below is the one at MeasurementTemplateFlowSheetConfig lines 1282 and 1334.
        String stripped = saved.replaceAll("<flowsheet xmlns=\"flowsheets.oscarehr.org\"", "<flowsheet");
        assertThat(stripped).doesNotContain("xmlns");

        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        MeasurementTemplateFlowSheetConfig config = constructor.newInstance();
        try (MockedConstruction<ImportMeasurementTypes> imports = mockConstruction(ImportMeasurementTypes.class);
                MockedConstruction<EctMeasurementTypeBeanHandler> lookups =
                        mockConstruction(EctMeasurementTypeBeanHandler.class)) {
            // Still namespaced: isNamedFlowsheet refuses a root in a namespace.
            assertThat(config.validateFlowsheet(saved)).isNull();
            MeasurementFlowSheet loaded = config.validateFlowsheet(stripped);
            assertThat(loaded).isNotNull();
            assertThat(loaded.getMeasurementList()).containsExactly("A1C", "BP");
            assertThat(loaded.getDSElements("A1C")).hasSize(1);
        }
    }

    @Test
    void shouldAnswerBadRequest_whenRuleValueHoldsAControlCharacter() throws Exception {
        saveWarning("1\u0001");

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(flowsheetUserCreatedDao, never()).merge(any());
    }

    @Test
    void shouldAnswerBadRequest_whenStoredXmlIsMalformed() throws Exception {
        flowsheet.setXmlContent("<flowsheet>");

        saveWarning("3 - 6");

        assertThat(mockResponse.getStatus()).isEqualTo(400);
    }
}
