/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.decisionSupport.model.DSDemographicAccess;
import io.github.carlos_emr.carlos.drools.DroolsHelper;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ImportMeasurementTypes;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDSHelper;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RuleBaseCreator;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.XmlUtils;

import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlNamespace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.kie.api.KieBase;
import org.kie.api.runtime.KieSession;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A customized flowsheet is an XML copy of its base definition (issue #4433).
 *
 * <p>{@code MeasurementTemplateFlowSheetConfig.makeNewFlowsheet} serializes the base flowsheet
 * with {@code getExportFlowsheet} and re-parses it. Every root attribute the export leaves out is
 * silently missing from the copy, and the flowsheet-level {@code ds_rules} file is the one that
 * matters clinically: without it the copy has no decision support at all, so a provider or patient
 * customization removes the flowsheet's warnings and recommendations without telling anyone.</p>
 *
 * <p>The measurement-type import and lookup that parsing and export perform against the database
 * are replaced with construction mocks; the rules themselves are the real shipped DRL files.</p>
 */
@Tag("unit")
@Tag("drools")
@Tag("measurement")
class FlowsheetCopyRuleRetentionUnitTest extends CarlosUnitTestBase {

    private static final String SHIPPED_FLOWSHEETS = "/oscar/encounter/oscarMeasurements/flowsheets/";

    private MeasurementTemplateFlowSheetConfig configuration;
    private MockedConstruction<ImportMeasurementTypes> importMeasurementTypes;
    private MockedConstruction<EctMeasurementTypeBeanHandler> measurementTypeLookups;

    @BeforeEach
    void createUnregisteredConfiguration() throws Exception {
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        configuration = constructor.newInstance();
        var importService = mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.class);
        when(importService.importMeasurementsIsolatingFailures(org.mockito.ArgumentMatchers.anyList(), any(Boolean.class)))
                .thenReturn(new io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.BatchImportResult(List.of(), false));
        configuration.setMeasurementTypeImportService(importService);
        configuration.setFlowsheetDao(mock(FlowsheetDao.class));
        configuration.setFlowSheetUserCreatedDao(mock(FlowSheetUserCreatedDao.class));
        // MeasurementInfo looks the manager up when it is constructed; the rules under test only
        // ask it about recorded measurements, never about the patient.
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        importMeasurementTypes = mockConstruction(ImportMeasurementTypes.class);
        measurementTypeLookups = mockConstruction(EctMeasurementTypeBeanHandler.class);
    }

    @AfterEach
    void closeConstructionMocks() {
        measurementTypeLookups.close();
        importMeasurementTypes.close();
    }

    @Test
    void shouldFlagEitherElevatedBloodPressureComponent_onTheShippedHypertensionFlowsheet() throws Exception {
        createAndRegisterMock(DemographicCustDao.class);
        var sheet = parse(readShippedFlowsheet("omdHypertensionFlowsheet.xml"));
        assertThat(sheet.getFlowSheetItem("BP").getRuleBase()).isNotNull();
        assertThat(sheet.getIndicatorColour("HIGH")).isEqualTo("orange");
        for (String value : new String[]{"141/80", "120/91", "141/91", "141/90", "140/91", "170/", "/105"}) {
            assertThat(indicationFor(sheet, value)).as(value).isEqualTo("HIGH");
        }
        for (String value : new String[]{"139/89", "140/90", "140/80", "120/90", "120/", "/80", "", null}) {
            assertThat(indicationFor(sheet, value)).as(value).isNull();
        }
    }

    @Test
    void shouldColourTheWorstBloodPressures_onTheShippedCdmIndicatorsFlowsheet() throws Exception {
        createAndRegisterMock(DemographicCustDao.class);
        var sheet = parse(readShippedFlowsheet("diabetesQueensFlowsheet.xml"));

        assertThat(sheet.getIndicatorColour(indicationFor(sheet, "135/75"))).as("135/75").isEqualTo("#800517");
        assertThat(sheet.getIndicatorColour(indicationFor(sheet, "165/100"))).as("165/100").isEqualTo("#E00000");
        assertThat(indicationFor(sheet, "125/75")).as("125/75").isNull();
    }

    @Test
    void shouldMarkTheWorstBloodPressures_onAStoredCopyWithoutTheirColour() {
        createAndRegisterMock(DemographicCustDao.class);
        var copy = parseStored("<flowsheet name='copied'><indicator key='HIGH' colour='#800517'/>"
                + "<item measurement_type='BP' ds_rules='diab-BP.drl'/></flowsheet>");

        assertThat(copy.getIndicatorColour(indicationFor(copy, "165/100"))).isEqualTo("#800517");
        assertThat(copy.getIndicatorColour("LOW")).as("a strength of another kind").isNull();
        assertThat(copy.getIndicatorColour(null)).isNull();
    }

    /** A strength without a colour leaves the value unmarked, as if it were in range. */
    @ParameterizedTest
    @MethodSource("shippedFlowsheets")
    void shouldDeclareAColour_forEveryStrengthTheRulesOfAShippedFlowsheetSet(String file) throws Exception {
        XmlElement root = XmlUtils.createSecureXmlTreeParser()
                .parse(new StringReader(readShippedFlowsheet(file))).getRootElement();
        List<String> declared = root.getChildren("indicator").stream()
                .map(indicator -> indicator.getAttributeValue("key")).toList();

        for (XmlElement item : root.getDescendants("item", XmlNamespace.NONE)) {
            List<String> strengths = new ArrayList<>();
            item.getDescendants("rule", XmlNamespace.NONE)
                    .forEach(rule -> strengths.add(rule.getAttributeValue("indicationColor")));
            String rulesFile = item.getAttributeValue("ds_rules");
            if (StringUtils.isNotBlank(rulesFile)) {
                Matcher set = Pattern.compile("setIndicationColor\\(\"([^\"]+)\"\\)")
                        .matcher(readShippedFlowsheet("decisionSupport/" + rulesFile));
                int before = strengths.size();
                while (set.find()) {
                    strengths.add(set.group(1));
                }
                assertThat(strengths).as("strengths set by %s", rulesFile).hasSizeGreaterThan(before);
            }
            assertThat(declared).as("%s of %s", item.getAttributeValue("measurement_type"), file)
                    .containsAll(strengths);
        }
    }

    private static String indicationFor(MeasurementFlowSheet sheet, String value) {
        var measurement = new EctMeasurementsDataBean();
        measurement.setDemo("1001");
        measurement.setType("BP");
        measurement.setDataField(value);
        sheet.runRulesForMeasurement(null, measurement);
        return measurement.getIndicationColour();
    }

    @Test
    @DisplayName("should declare the flowsheet-level rules file when exporting a flowsheet")
    void shouldWriteRulesFileName_whenExportingFlowsheet() {
        MeasurementFlowSheet base = parse(diabetesDefinition());

        XmlElement exported = configuration.getExportFlowsheet(base);

        assertThat(exported.getAttributeValue("ds_rules")).isEqualTo("diab.drl");
    }

    @Test
    @DisplayName("should keep the flowsheet-level rules file on the copy made for a customization")
    void shouldKeepFlowsheetRulesFile_whenCopyingForCustomization() throws Exception {
        MeasurementFlowSheet base = parse(diabetesDefinition());

        MeasurementFlowSheet copy = configuration.makeNewFlowsheet(base);

        assertThat(copy.getDsRulesFileName()).isEqualTo("diab.drl");
        assertThat(copy.ruleBase)
                .as("a copy is re-parsed on every request, so it must reuse the compiled rules, not recompile them")
                .isSameAs(base.ruleBase);
        MeasurementInfo copyMessages = copy.getMessages(new MeasurementInfo("1"));
        MeasurementInfo baseMessages = base.getMessages(new MeasurementInfo("1"));
        assertThat(copyMessages.getWarnings())
                .as("the copy must fire the same diab.drl rules as its base")
                .isNotEmpty()
                .containsExactlyInAnyOrderElementsOf(baseMessages.getWarnings());
    }

    @Test
    @DisplayName("should still show the flowsheet rules after a customization hides one of its items")
    void shouldFireFlowsheetRules_whenCustomizedFlowsheetIsEvaluated() throws Exception {
        MeasurementFlowSheet base = parse(diabetesDefinition());
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("issue4433");

        MeasurementFlowSheet customized = spied.getFlowSheet("issue4433",
                List.of(change(FlowSheetCustomization.DELETE, "BP")));

        assertThat(customized).isNotSameAs(base);
        assertThat(customized.getVisibleMeasurementList()).containsExactly("A1C", "WAIS");
        MeasurementInfo messages = customized.getMessages(new MeasurementInfo("1"));
        assertThat(messages.hasWarning("A1C"))
                .as("diab.drl warns about an A1C that was never recorded")
                .isTrue();
    }

    @Test
    @DisplayName("should run the flowsheet rules alongside a recommendation a customization adds")
    void shouldRunFlowsheetRulesAlongsideCustomization_whenCustomizationAddsRecommendation() throws Exception {
        MeasurementFlowSheet base = parse(diabetesDefinition());
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("issue4433");

        MeasurementFlowSheet customized = spied.getFlowSheet("issue4433", List.of(
                change(FlowSheetCustomization.UPDATE, "WAIS", customWarning("WAIS", "issue4433 custom waist warning"))));

        MeasurementInfo messages = customized.getMessages(new MeasurementInfo("1"));
        assertThat(messages.getWarnings())
                .as("the customization's own rule fires")
                .contains("issue4433 custom waist warning");
        assertThat(messages.hasWarning("A1C"))
                .as("diab.drl still fires: adding one rule must not silently remove the flowsheet's rules")
                .isTrue();
        assertThat(base.getMessages(new MeasurementInfo("1")).getWarnings())
                .as("the shared base definition is not changed by the customization")
                .doesNotContain("issue4433 custom waist warning");
    }

    @Test
    @DisplayName("should keep a flowsheet's own item recommendations as its rules, as the base definition does")
    void shouldKeepItemRecommendationsOnly_whenBaseFlowsheetCarriesThem() throws Exception {
        // Parity with createflowsheet: item recommendations replace the ds_rules file, so a
        // customized copy of such a flowsheet must not start firing diab.drl either.
        MeasurementFlowSheet base = parse("<flowsheet name='issue4433' ds_rules='diab.drl'>"
                + "<item measurement_type='A1C' display_name='A1C'><rules>"
                + "<recommendation strength='warning' message='issue4433 item A1C rule'>"
                + "<condition type='monthrange' param='' value='-1'/></recommendation></rules></item>"
                + "<item measurement_type='BP' display_name='BP'/><item measurement_type='WAIS' display_name='Waist'/>"
                + "</flowsheet>");
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("issue4433");

        MeasurementFlowSheet customized = spied.getFlowSheet("issue4433", List.of(
                change(FlowSheetCustomization.UPDATE, "WAIS", customWarning("WAIS", "issue4433 custom waist warning"))));

        @SuppressWarnings("unchecked")
        List<String> warnings = customized.getMessages(new MeasurementInfo("1")).getWarnings();
        assertThat(warnings)
                .contains("issue4433 item A1C rule", "issue4433 custom waist warning")
                .as("diab.drl is not this flowsheet's rule set")
                .doesNotContain("no BP has been recorded");
        assertThat(base.getMessages(new MeasurementInfo("1")).getWarnings())
                .containsExactly("issue4433 item A1C rule");
    }

    @Test
    @DisplayName("should keep the recommendations of prevention items on the copy made for a customization")
    void shouldKeepPreventionItemRecommendations_whenCopyingForCustomization() throws Exception {
        // diab2, hiv and the Periodic Health Visit put overdue-immunization and screening rules on
        // prevention items; a copy that drops them loses those warnings for the customized patients.
        MeasurementFlowSheet base = parse("<flowsheet name='issue4433'>"
                + "<item prevention_type='Flu' display_name='Flu'><rules>"
                + "<recommendation strength='warning' message='issue4433 Flu never given'>"
                + "<condition type='monthrange' param='' value='-1'/></recommendation></rules></item>"
                + "<item measurement_type='A1C' display_name='A1C'><rules>"
                + "<recommendation strength='warning' message='issue4433 A1C never recorded'>"
                + "<condition type='monthrange' param='' value='-1'/></recommendation></rules></item>"
                + "</flowsheet>");

        XmlElement exported = configuration.getExportFlowsheet(base);
        MeasurementFlowSheet copy = configuration.makeNewFlowsheet(base);

        XmlElement flu = exported.getChildren("item").stream()
                .filter(e -> "Flu".equals(e.getAttributeValue("prevention_type"))).findFirst().orElseThrow();
        assertThat(flu.getChild("rules")).as("the prevention item's rules are exported").isNotNull();
        assertThat(copy.getMessages(new MeasurementInfo("1")).getWarnings())
                .containsExactlyInAnyOrderElementsOf(base.getMessages(new MeasurementInfo("1")).getWarnings())
                .contains("issue4433 Flu never given", "issue4433 A1C never recorded");
    }

    @Test
    @DisplayName("should reuse the base flowsheet's compiled rules instead of reloading the rules file")
    void shouldNotReloadRulesFile_whenCopyingForCustomization() throws Exception {
        MeasurementFlowSheet base = parse(diabetesDefinition());

        try (MockedStatic<DroolsHelper> drools = mockStatic(DroolsHelper.class, Mockito.CALLS_REAL_METHODS)) {
            MeasurementFlowSheet copy = configuration.makeNewFlowsheet(base);

            assertThat(copy.ruleBase).isSameAs(base.ruleBase);
            drools.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should keep the missing rules file on a copy of a flowsheet whose file did not load")
    void shouldKeepMissingRulesFile_whenCopyingFlowsheetWhoseFileDidNotLoad() throws Exception {
        MeasurementFlowSheet base = parseStored("<flowsheet name='issue4433' ds_rules='issue4433-absent.drl'>"
                + "<item measurement_type='WT' display_name='Weight'/></flowsheet>");

        MeasurementFlowSheet copy = configuration.makeNewFlowsheet(base);

        assertThat(copy.getDsRulesFileName()).isEqualTo("issue4433-absent.drl");
        MeasurementInfo noReadings = new MeasurementInfo("1");
        assertThatThrownBy(() -> copy.getMessages(noReadings))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("issue4433-absent.drl");
    }

    @Test
    @DisplayName("should not invent a rules file for a flowsheet that names none")
    void shouldOmitRulesFile_whenFlowsheetDeclaresNone() throws Exception {
        MeasurementFlowSheet base = parse("<flowsheet name='issue4433' display_name='No rules'>"
                + "<item measurement_type='WT' display_name='Weight'/></flowsheet>");

        XmlElement exported = configuration.getExportFlowsheet(base);

        assertThat(exported.getAttribute("ds_rules")).isNull();
        assertThat(configuration.makeNewFlowsheet(base).getDsRulesFileName()).isNull();
    }

    @Test
    @DisplayName("should treat an empty ds_rules attribute as no rules file")
    void shouldIgnoreBlankRulesFile_whenFlowsheetDeclaresEmptyDsRules() {
        try (MockedStatic<DroolsHelper> drools = mockStatic(DroolsHelper.class, Mockito.CALLS_REAL_METHODS)) {
            MeasurementFlowSheet base = configuration.validateFlowsheet(
                    "<flowsheet name='issue4433' ds_rules=''><item measurement_type='WT' display_name='Weight'/></flowsheet>");

            assertThat(base.getDsRulesFileName()).isNull();
            assertThat(configuration.getExportFlowsheet(base).getAttribute("ds_rules")).isNull();
            drools.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should copy the header file name, not its rendered HTML, and the root flags")
    void shouldRoundTripHeaderFileAndFlags_whenCopyingFlowsheet() throws Exception {
        MeasurementFlowSheet base = parse("<flowsheet name='issue4433' display_name='INR'"
                + " top_HTML='inr.html' is_universal='true' is_medical='false'>"
                + "<item measurement_type='INR' display_name='INR'/></flowsheet>");
        assertThat(base.getTopHTMLStream()).as("fixture: inr.html ships on the classpath").isNotEmpty();

        XmlElement exported = configuration.getExportFlowsheet(base);
        MeasurementFlowSheet copy = configuration.makeNewFlowsheet(base);

        assertThat(exported.getAttributeValue("top_HTML")).isEqualTo("inr.html");
        assertThat(copy.getTopHTMLFileName()).isEqualTo("inr.html");
        assertThat(copy.getTopHTMLStream()).isEqualTo(base.getTopHTMLStream());
        assertThat(copy.isUniversal()).isTrue();
        assertThat(copy.isMedical()).isFalse();
    }

    @Test
    @DisplayName("should keep the parser defaults for a flowsheet that sets no root flags")
    void shouldKeepDefaultFlags_whenFlowsheetSetsNone() throws Exception {
        MeasurementFlowSheet base = parse(diabetesDefinition());

        XmlElement exported = configuration.getExportFlowsheet(base);
        MeasurementFlowSheet copy = configuration.makeNewFlowsheet(base);

        assertThat(exported.getAttribute("is_universal")).isNull();
        assertThat(exported.getAttribute("is_medical")).isNull();
        assertThat(exported.getAttribute("top_HTML")).isNull();
        assertThat(copy.isUniversal()).isFalse();
        assertThat(copy.isMedical()).isTrue();
    }

    @Test
    @DisplayName("should name the rules file that did not load instead of blaming compilation")
    void shouldNameMissingRulesFile_whenDeclaredRulesFailToLoad() {
        MeasurementFlowSheet flowsheet = parseStored("<flowsheet name='issue4433' ds_rules='issue4433-absent.drl'>"
                + "<item measurement_type='WT' display_name='Weight'/></flowsheet>");

        assertThat(flowsheet.getDsRulesFileName()).isEqualTo("issue4433-absent.drl");
        MeasurementInfo noReadings = new MeasurementInfo("1");
        assertThatThrownBy(() -> flowsheet.getMessages(noReadings))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("issue4433")
                .hasMessageContaining("issue4433-absent.drl")
                .hasMessageContaining("was not loaded")
                .hasMessageNotContaining("compilation");
    }

    @Test
    @DisplayName("should name both missing sources when the rules file and the item recommendations fail")
    void shouldNameBothCauses_whenRulesFileAndItemRecommendationsFailToLoad() {
        try (var _ = mockConstruction(RuleBaseCreator.class,
                (creator, context) -> when(creator.getRuleBase(anyString(), anyList()))
                        .thenThrow(new IllegalStateException("simulated item rule compilation failure")))) {
            MeasurementFlowSheet flowsheet = parseStored("<flowsheet name='issue4433' ds_rules='issue4433-absent.drl'>"
                    + "<item measurement_type='A1C' display_name='A1C'><rules>"
                    + "<recommendation strength='warning' message='issue4433 item A1C rule'>"
                    + "<condition type='monthrange' param='' value='-1'/></recommendation></rules></item></flowsheet>");

            MeasurementInfo noReadings = new MeasurementInfo("1");

            assertThatThrownBy(() -> flowsheet.getMessages(noReadings))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("issue4433-absent.drl")
                    .hasMessageContaining("its item recommendations did not compile");
        }
    }

    @Test
    @DisplayName("should say that item recommendations did not compile when they are the only rules")
    void shouldNameItemRecommendations_whenTheyFailToCompile() {
        try (var _ = mockConstruction(RuleBaseCreator.class,
                (creator, context) -> when(creator.getRuleBase(anyString(), anyList()))
                        .thenThrow(new IllegalStateException("simulated item rule compilation failure")))) {
            MeasurementFlowSheet flowsheet = parseStored("<flowsheet name='issue4433'>"
                    + "<item measurement_type='A1C' display_name='A1C'><rules>"
                    + "<recommendation strength='warning' message='issue4433 item A1C rule'>"
                    + "<condition type='monthrange' param='' value='-1'/></recommendation></rules></item></flowsheet>");

            MeasurementInfo noReadings = new MeasurementInfo("1");

            assertThatThrownBy(() -> flowsheet.getMessages(noReadings))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("its item recommendations did not compile")
                    .hasMessageNotContaining("rules file");
        }
    }

    @Test
    @DisplayName("should drop the previous rules when a later rules file does not load")
    void shouldDropPreviousRules_whenReloadedRulesFileDoesNotLoad() {
        MeasurementFlowSheet flowsheet = parse(diabetesDefinition());
        assertThat(flowsheet.ruleBase).as("fixture: diab.drl loaded").isNotNull();

        flowsheet.loadRuleBase("issue4433-absent.drl");

        assertThat(flowsheet.ruleBase).isNull();
        MeasurementInfo noReadings = new MeasurementInfo("1");
        assertThatThrownBy(() -> flowsheet.getMessages(noReadings))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("issue4433-absent.drl");
    }

    @Test
    void shouldStayUnavailable_whenAConfiguredRulesFileCannotCompile(@TempDir Path directory) throws Exception {
        writeRules(directory, "clinic-rules.drl", uniqueRules("WT"));
        MeasurementFlowSheet flowsheet = parse(diabetesDefinition());
        assertThat(flowsheet.ruleBase).isNotNull();

        try (var _ = measurementRulesDirectory(directory); var drools = mockStatic(DroolsHelper.class)) {
            drools.when(() -> DroolsHelper.createKieBaseFromDrl(anyString()))
                    .thenThrow(new IllegalStateException("Rule compiler unavailable"));
            flowsheet.loadRuleBase("clinic-rules.drl");
        }

        assertThat(flowsheet.itemRulesLoaded()).isFalse();
        assertThatThrownBy(() -> flowsheet.getMessages(new MeasurementInfo("1")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("clinic-rules.drl");
    }

    @Test
    void shouldLoadConfiguredHtml_forBothDisplays(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("clinic.html"), "<p>Clinic measurement guidance</p>");
        MeasurementFlowSheet flowsheet = new MeasurementFlowSheet();
        flowsheet.setTopHTMLFileName("clinic.html");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("MEASUREMENT_DS_HTML_DIRECTORY")).thenReturn(directory.toString());

        try (var settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(flowsheet.getTopHTMLStream()).isEqualTo("<p>Clinic measurement guidance</p>");
            assertThat(MeasurementFlowSheet.getDSHTMLStream("clinic.html")).isEqualTo("<p>Clinic measurement guidance</p>");
        }
    }

    @Test
    void shouldReturnEmptyOptionalHtml_whenDisplayConfigurationIsUnavailable() {
        MeasurementFlowSheet flowsheet = new MeasurementFlowSheet();
        flowsheet.setTopHTMLFileName("clinic.html");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("MEASUREMENT_DS_HTML_DIRECTORY"))
                .thenThrow(new IllegalStateException("Display configuration unavailable"));

        try (var settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(flowsheet.getTopHTMLStream()).isEmpty();
            assertThat(MeasurementFlowSheet.getDSHTMLStream("clinic.html")).isEmpty();
        }
    }

    @Test
    void shouldAcceptAnItemWithNoTargets() {
        MeasurementFlowSheet flowsheet = parse("<flowsheet name='synthetic'><item measurement_type='WT'/></flowsheet>");
        flowsheet.getFlowSheetItem("WT").setTargetColour(List.of());

        assertThat(flowsheet.itemRulesLoaded()).isTrue();
    }

    @Test
    void shouldDisposeTheItemSession_whenItsRulesFail() {
        MeasurementFlowSheet flowsheet = parse("<flowsheet name='synthetic'><item measurement_type='WT'/></flowsheet>");
        KieSession session = mock(KieSession.class);
        KieBase base = mock(KieBase.class);
        when(base.newKieSession()).thenReturn(session);
        when(session.fireAllRules()).thenThrow(new IllegalStateException("Rule engine unavailable"));
        flowsheet.getFlowSheetItem("WT").setRuleBase(base);
        EctMeasurementsDataBean reading = new EctMeasurementsDataBean();
        reading.setType("WT");

        try (var _ = mockConstruction(MeasurementDSHelper.class)) {
            flowsheet.runRulesForMeasurement(null, reading);
        }

        verify(session).fireAllRules();
        verify(session).dispose();
    }

    @Test
    void shouldCloseTheFlowsheetSessionAndReportTheRuleFailure() {
        MeasurementFlowSheet flowsheet = new MeasurementFlowSheet();
        KieSession session = mock(KieSession.class);
        flowsheet.ruleBase = mock(KieBase.class);
        flowsheet.rulesLoaded = true;
        when(flowsheet.ruleBase.newKieSession()).thenReturn(session);
        var failure = new IllegalStateException("Rule engine unavailable");
        when(session.fireAllRules()).thenThrow(failure);

        assertThatThrownBy(() -> flowsheet.getMessages(new MeasurementInfo("1"))).isSameAs(failure);
        verify(session).close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ds_rules=''", " ds_rules='   '"})
    @DisplayName("should leave patient messages unchanged when a flowsheet declares no rules")
    void shouldLeaveMessagesUnchanged_whenFlowsheetDeclaresNoRules(String rulesAttribute) throws Exception {
        MeasurementFlowSheet flowsheet = parse("<flowsheet name='issue5187'" + rulesAttribute + ">"
                + "<item measurement_type='WT' display_name='Weight'/></flowsheet>");
        MeasurementInfo messages = new MeasurementInfo("1");
        messages.addWarning("WT", "Existing warning");
        messages.addRecommendation("WT", "Existing recommendation");

        assertThat(flowsheet.getMessages(messages)).isSameAs(messages);
        assertThat(configuration.makeNewFlowsheet(flowsheet).getMessages(messages)).isSameAs(messages);
        assertThat(messages.getWarnings()).containsExactly("Existing warning");
        assertThat(messages.getRecommendations()).containsExactly("Existing recommendation");
    }

    @Test
    @DisplayName("should return no clinical messages for a scoped customization without rules")
    void shouldReturnNoMessages_whenCustomizedFlowsheetDeclaresNoRules() throws Exception {
        MeasurementFlowSheet base = parse("<flowsheet name='issue5187'>"
                + "<item measurement_type='WT' display_name='Weight'/></flowsheet>");
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("issue5187");
        MeasurementFlowSheet customized = spied.getFlowSheet("issue5187",
                List.of(change(FlowSheetCustomization.DELETE, "WT")));
        MeasurementInfo messages = new MeasurementInfo("1");

        assertThat(customized.getMessages(messages)).isSameAs(messages);
        assertThat(messages.getWarnings()).isEmpty();
        assertThat(messages.getRecommendations()).isEmpty();
    }

    @Test
    @DisplayName("should compile a flowsheet rules file once and reuse it for every copy")
    void shouldReuseCompiledRules_whenSameRulesFileIsLoadedAgain(@TempDir Path rulesDirectory) throws Exception {
        writeRules(rulesDirectory, "issue4433.drl", uniqueRules("A1C"));

        try (var _ = measurementRulesDirectory(rulesDirectory);
                MockedStatic<DroolsHelper> drools = mockStatic(DroolsHelper.class, Mockito.CALLS_REAL_METHODS)) {
            MeasurementFlowSheet first = new MeasurementFlowSheet();
            first.loadRuleBase("issue4433.drl");
            MeasurementFlowSheet second = new MeasurementFlowSheet();
            second.loadRuleBase("issue4433.drl");

            assertThat(first.ruleBase).isNotNull();
            assertThat(second.ruleBase).isSameAs(first.ruleBase);
            drools.verify(() -> DroolsHelper.createKieBaseFromDrl(anyString()), times(1));
        }
    }

    @Test
    @DisplayName("should recompile a flowsheet rules file whose content changed on disk")
    void shouldRecompileRules_whenRulesFileContentChanges(@TempDir Path rulesDirectory) throws Exception {
        writeRules(rulesDirectory, "issue4433.drl", uniqueRules("A1C"));

        try (var _ = measurementRulesDirectory(rulesDirectory)) {
            MeasurementFlowSheet before = new MeasurementFlowSheet();
            before.loadRuleBase("issue4433.drl");
            writeRules(rulesDirectory, "issue4433.drl", uniqueRules("LDL"));
            MeasurementFlowSheet after = new MeasurementFlowSheet();
            after.loadRuleBase("issue4433.drl");

            KieBase edited = after.ruleBase;
            assertThat(edited).isNotNull().isNotSameAs(before.ruleBase);
            MeasurementInfo messages = after.getMessages(new MeasurementInfo("1"));
            assertThat(messages.hasWarning("LDL")).isTrue();
            assertThat(messages.hasWarning("A1C")).isFalse();
        }
    }

    @Test
    @DisplayName("should list both the rules file's message and a customization's message for one measurement")
    void shouldListFileAndCustomizationMessages_whenBothCoverOneMeasurement() throws Exception {
        // A customization adds rules beside the file; it cannot switch a file rule off. The item's
        // own tooltip shows the customization's message because those rules fire after the file's.
        MeasurementFlowSheet base = parse(diabetesDefinition());
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("issue4433");

        MeasurementFlowSheet customized = spied.getFlowSheet("issue4433", List.of(
                change(FlowSheetCustomization.UPDATE, "A1C", customWarning("A1C", "issue4433 custom A1C warning"))));

        MeasurementInfo messages = customized.getMessages(new MeasurementInfo("1"));
        assertThat(base.getMessages(new MeasurementInfo("1")).getWarnings())
                .as("fixture: diab.drl warns about an A1C that was never recorded")
                .contains("no A1C values has been recorded");
        assertThat(messages.getWarnings())
                .contains("no A1C values has been recorded", "issue4433 custom A1C warning");
        assertThat(messages.getWarning("A1C")).isEqualTo("issue4433 custom A1C warning");
    }

    @Test
    @DisplayName("should keep the rules file running when a customization's recommendation does not compile")
    void shouldKeepFlowsheetRules_whenCustomizationRulesFailToCompile() throws Exception {
        MeasurementFlowSheet base = parse(diabetesDefinition());
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("issue4433");
        List<String> fileWarnings = base.getMessages(new MeasurementInfo("1")).getWarnings();

        try (var _ = mockConstruction(RuleBaseCreator.class,
                (creator, context) -> when(creator.getRuleBase(anyString(), anyList()))
                        .thenThrow(new IllegalStateException("simulated customization compilation failure")))) {
            MeasurementFlowSheet customized = spied.getFlowSheet("issue4433", List.of(
                    change(FlowSheetCustomization.UPDATE, "WAIS", customWarning("WAIS", "issue4433 custom waist warning"))));

            assertThat(customized.getMessages(new MeasurementInfo("1")).getWarnings())
                    .as("a bad customization must not take the flowsheet's own rules with it")
                    .isNotEmpty()
                    .containsExactlyInAnyOrderElementsOf(fileWarnings);
        }
    }

    @Test
    @DisplayName("should mark by an update's own targets, and by the item's rules file again after an update without any")
    void shouldMarkByTheRulesFile_unlessTheLastUpdateHasTargets() throws Exception {
        createAndRegisterMock(DemographicCustDao.class);
        MeasurementFlowSheet base = parse("<flowsheet name='marks'><item measurement_type='BP' ds_rules='diab-BP.drl'/></flowsheet>");
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("marks");
        var withTarget = change(FlowSheetCustomization.UPDATE, "BP", "<item measurement_type='BP'><ruleset>"
                + "<rule indicationColor='LOW'><condition type='getNumberFromSplit' value='&gt;160/'/></rule></ruleset></item>");
        var withoutTarget = change(FlowSheetCustomization.UPDATE, "BP", "<item measurement_type='BP'><ruleset/></item>");

        assertThat(indicationFor(base, "165/100")).isEqualTo("HIGH 1");
        assertThat(indicationFor(spied.getFlowSheet("marks", List.of(withTarget)), "165/100")).isEqualTo("LOW");
        MeasurementFlowSheet updatedAgain = spied.getFlowSheet("marks", List.of(withTarget, withoutTarget));
        assertThat(indicationFor(updatedAgain, "165/100")).isEqualTo("HIGH 1");
        assertThat(indicationFor(configuration.makeNewFlowsheet(updatedAgain), "165/100"))
                .as("a copy of the updated flowsheet").isEqualTo("HIGH 1");
    }

    @Test
    void shouldKeepValidRecommendations_whenOneStoredCustomizationRuleIsInvalid() throws Exception {
        MeasurementFlowSheet base = parse("<flowsheet name='customized'><item measurement_type='WT'/></flowsheet>");
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("customized");
        String item = """
                <item measurement_type="WT">
                    <rules>
                        <recommendation strength="invalid" message="Never shown">
                            <condition type="monthrange" value="-1"/>
                        </recommendation>
                        <recommendation strength="warning" message="Record weight">
                            <condition type="monthrange" value="-1"/>
                        </recommendation>
                    </rules>
                </item>
                """;
        MeasurementFlowSheet customized = spied.getFlowSheet("customized",
                List.of(change(FlowSheetCustomization.UPDATE, "WT", item)));

        assertThat(customized.getMessages(new MeasurementInfo("1")).getWarnings())
                .containsExactly("Record weight");
    }

    @Test
    @DisplayName("should run a customization's recommendations on a flowsheet whose rules file did not load")
    void shouldRunCustomizationRules_whenBaseRulesFileDidNotLoad() throws Exception {
        MeasurementFlowSheet base = parseStored("<flowsheet name='issue4433' ds_rules='issue4433-absent.drl'>"
                + "<item measurement_type='WT' display_name='Weight'/></flowsheet>");
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("issue4433");

        MeasurementFlowSheet customized = spied.getFlowSheet("issue4433", List.of(
                change(FlowSheetCustomization.UPDATE, "WT", customWarning("WT", "issue4433 custom weight warning"))));

        assertThat(customized.getMessages(new MeasurementInfo("1")).getWarnings())
                .containsExactly("issue4433 custom weight warning");
    }

    @Test
    @DisplayName("should fire a clinician's own Health Tracker rule beside the empty tracker rules file")
    void shouldFireAddedRule_whenHealthTrackerIsCustomized() throws Exception {
        // The shipped Health Tracker has no items and an empty tracker.drl; every reminder it shows
        // comes from items clinicians add, so losing those rules empties the tracker.
        MeasurementFlowSheet base = parse(readShippedFlowsheet("healthTracker.xml"));
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("tracker");

        MeasurementFlowSheet customized = spied.getFlowSheet("tracker", List.of(
                change(FlowSheetCustomization.ADD, "", customWarning("WT", "issue4433 tracker weight warning"))));

        assertThat(base.getMessages(new MeasurementInfo("1")).getWarnings()).isEmpty();
        assertThat(customized.getVisibleMeasurementList()).containsExactly("WT");
        assertThat(customized.getMessages(new MeasurementInfo("1")).getWarnings())
                .containsExactly("issue4433 tracker weight warning");
    }

    @Test
    @DisplayName("should report a customized flowsheet as not up to date to decision support when its rules warn")
    void shouldReportNotUpToDate_whenCustomizedFlowsheetRulesWarn() {
        // Guidelines read flowsheet currency through DSDemographicAccess; a customized copy without
        // its rules counted every customized patient as up to date.
        MeasurementFlowSheet base = parse(diabetesDefinition());
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        spied.addFlowsheet(base);
        doReturn(base).when(spied).getFlowSheet("issue4433");
        doReturn(new ArrayList<>(List.of("issue4433"))).when(spied).getFlowsheetsFromDxCodes(any());
        FlowSheetCustomizationDao customizations = mock(FlowSheetCustomizationDao.class);
        when(customizations.getFlowSheetCustomizations("issue4433", "999998", 1))
                .thenReturn(List.of(change(FlowSheetCustomization.DELETE, "BP")));
        registerMock(FlowSheetCustomizationDao.class, customizations);
        FlowSheetUserCreatedDao customRows = mock(FlowSheetUserCreatedDao.class);
        registerMock(FlowSheetUserCreatedDao.class, customRows);
        configuration.setFlowSheetUserCreatedDao(customRows);
        MeasurementTemplateFlowSheetConfig previousInstance = MeasurementTemplateFlowSheetConfig.INSTANCE.get();
        MeasurementTemplateFlowSheetConfig.INSTANCE.set(spied);

        try (var _ = mockConstruction(dxResearchBeanHandler.class);
                var _ = mockConstruction(EctMeasurementsDataBeanHandler.class)) {
            DSDemographicAccess access = new DSDemographicAccess(null, "1", "999998");

            assertThat(access.flowsheetUptoDateAny("issue4433"))
                    .as("diab.drl warns about the missing A1C, so the flowsheet is not up to date")
                    .isFalse();
        } finally {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previousInstance);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("shippedFlowsheets")
    @DisplayName("should export every rule a shipped flowsheet declares, so its customized copies keep them")
    void shouldExportEveryDeclaredRule_forShippedFlowsheet(String resource) throws Exception {
        String xml = readShippedFlowsheet(resource);
        XmlElement declared = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(xml)).getRootElement();
        MeasurementFlowSheet base = parse(xml);

        XmlElement exported = configuration.getExportFlowsheet(base);

        assertThat(exported.getAttributeValue("ds_rules"))
                .isEqualTo(StringUtils.trimToNull(declared.getAttributeValue("ds_rules")));
        assertThat(itemRules(exported)).containsExactlyInAnyOrderEntriesOf(itemRules(declared));
    }

    static Stream<String> shippedFlowsheets() throws Exception {
        Path directory = Path.of(FlowsheetCopyRuleRetentionUnitTest.class.getResource(SHIPPED_FLOWSHEETS).toURI());
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".xml"))
                    .sorted()
                    .toList()
                    .stream();
        }
    }

    @Test
    void shouldRefuseUpload_beforeImportingMeasurementsWhenRuleIsInvalid() {
        assertThat(configuration.validateFlowsheet(invalidRecommendation())).isNull();
        assertThat(importMeasurementTypes.constructed()).isEmpty();
    }

    @Test
    void shouldRetainFileWarnings_whenStoredRecommendationsFailBeforeCustomization() throws Exception {
        String xml = diabetesDefinition().replace("</flowsheet>", """
                <item measurement_type="WT" display_name="Weight">
                    <rules><recommendation strength="warning" message="Record weight">
                        <condition type="monthrange" value="invalid range"/>
                    </recommendation></rules>
                </item></flowsheet>""");
        MeasurementFlowSheet base = parseStored(xml);
        assertThat(base.itemRulesLoaded()).isFalse();
        MeasurementTemplateFlowSheetConfig spied = spy(configuration);
        doReturn(base).when(spied).getFlowSheet("issue4433");

        MeasurementFlowSheet customized = spied.getFlowSheet("issue4433", List.of(
                change(FlowSheetCustomization.UPDATE, "WAIS", customWarning("WAIS", "Custom waist warning"))));

        MeasurementInfo messages = customized.getMessages(new MeasurementInfo("1"));
        assertThat(messages.getWarnings()).contains("Custom waist warning");
        assertThat(messages.hasWarning("A1C")).isTrue();
        assertThat(customized.itemRulesLoaded()).isFalse();
    }

    @Test
    void shouldLoadOtherDefinitions_whenStoredSheetsLackDisplayNamesOrContent() {
        FlowsheetDao dao = createAndRegisterMock(FlowsheetDao.class);
        FlowSheetUserCreatedDao customRows = createAndRegisterMock(FlowSheetUserCreatedDao.class);
        configuration.setFlowsheetDao(dao);
        configuration.setFlowSheetUserCreatedDao(customRows);
        var unnamed = new Flowsheet();
        unnamed.setName("Test");
        unnamed.setContent("<flowsheet name='Test'/>");
        unnamed.setEnabled(true);
        assertThat(configuration.validateFlowsheet(unnamed.getContent())).isNotNull();
        var missing = new Flowsheet();
        missing.setName("Missing");
        missing.setEnabled(true);
        var malformed = new Flowsheet();
        malformed.setName("Malformed");
        malformed.setContent("<flowsheet/>");
        malformed.setEnabled(true);
        var valid = new Flowsheet();
        valid.setName("Valid");
        valid.setContent("<flowsheet name='Valid' display_name='Valid sheet'/>");
        valid.setEnabled(true);
        when(dao.findAll()).thenReturn(List.of(unnamed, missing, malformed, valid));

        configuration.loadFlowsheets();

        assertThat(configuration.getDisplayName("Test")).isEqualTo("Test");
        assertThat(configuration.getFlowSheet("Test").getDisplayName()).isEqualTo("Test");
        assertThat(configuration.getDisplayName("Valid")).isEqualTo("Valid sheet");
        assertThat(configuration.getFlowsheetSettings()).containsOnlyKeys("Test", "Valid");
    }

    @Test
    void shouldFailClosed_whenStoredRecommendationIsInvalid() {
        try (var capture = LogCapture.forLogger(MeasurementTemplateFlowSheetConfig.class)) {
            MeasurementFlowSheet flowsheet = parseStored(invalidRecommendation());
            assertThat(flowsheet.itemRulesLoaded()).isFalse();
            assertThatThrownBy(() -> flowsheet.getMessages(new MeasurementInfo("1")))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("item recommendations did not compile");
            assertThat(capture.events()).filteredOn(event -> event.getLevel() == org.apache.logging.log4j.Level.WARN)
                    .extracting(event -> event.getMessage().getFormattedMessage())
                    .containsExactly("Stored flowsheet rule rejected: source=FlowSheetUserCreated id=42");
        }
    }

    @Test
    void shouldKeepOtherItems_whenStoredTargetIsInvalid() {
        String xml = """
                <flowsheet name="synthetic">
                    <item measurement_type="A1C">
                        <ruleset><rule indicationColor="HIGH">
                            <condition type="getDataAsDouble" value="invalid"/>
                        </rule></ruleset>
                    </item>
                    <item measurement_type="WT">
                        <ruleset><rule indicationColor="HIGH">
                            <condition type="getDataAsDouble" value="80"/>
                        </rule></ruleset>
                    </item>
                </flowsheet>
                """;
        MeasurementFlowSheet flowsheet = parseStored(xml);
        assertThat(flowsheet.itemRulesLoaded()).isFalse();
        assertThat(flowsheet.getFlowSheetItem("A1C").getRuleBase()).isNull();
        assertThat(flowsheet.getFlowSheetItem("WT").getRuleBase()).isNotNull();
        assertThat(configuration.validateFlowsheet(xml)).isNull();
    }

    @Test
    void shouldRoundTripClinicianText_whenRecommendationRunsInDrools() throws Exception {
        String measurement = "Clinic$\\A1C";
        String message = "Patient's A1C \"high\" — recheck (≥ 9%)\r\n\tPath: C:\\results. Last: $NUMMONTHS.";
        XmlElement item = new XmlElement("item").setAttribute("measurement_type", measurement);
        item.addContent(new XmlElement("rules").addContent(new XmlElement("recommendation")
                .setAttribute("strength", "warning").setAttribute("message", message)
                .addContent(new XmlElement("condition").setAttribute("type", "monthrange").setAttribute("value", "-1"))));
        XmlElement root = new XmlElement("flowsheet").setAttribute("name", "synthetic").addContent(item);
        MeasurementFlowSheet flowsheet = parse(root.toXml(XmlFormat.raw()));

        assertThat(flowsheet.getMessages(new MeasurementInfo("1")).getWarnings())
                .containsExactly(message.replace("$NUMMONTHS", "-1"));
    }

    @Test
    void shouldFireRecommendation_whenLastIntegerValueMatches() throws Exception {
        MeasurementFlowSheet flowsheet = parse("""
                <flowsheet name="synthetic">
                    <item measurement_type="WT">
                        <rules><recommendation strength="warning" message="Record weight">
                            <condition type="lastValueAsInt" value="-1"/>
                        </recommendation></rules>
                    </item>
                </flowsheet>
                """);

        assertThat(flowsheet.getMessages(new MeasurementInfo("1")).getWarnings()).containsExactly("Record weight");
    }

    @Test
    void shouldKeepOtherRecommendations_whenOneStoredRuleIsInvalid() throws Exception {
        String xml = """
                <flowsheet name="synthetic">
                    <item measurement_type="WT">
                        <rules>
                            <recommendation strength="invalid"><condition type="monthrange" value="-1"/></recommendation>
                            <recommendation strength="warning" message="Record weight">
                                <condition type="monthrange" value="-1"/>
                            </recommendation>
                        </rules>
                    </item>
                </flowsheet>
                """;
        MeasurementFlowSheet flowsheet = parseStored(xml);

        assertThat(flowsheet.itemRulesLoaded()).isFalse();
        assertThat(flowsheet.getMessages(new MeasurementInfo("1")).getWarnings()).containsExactly("Record weight");
        assertThat(configuration.validateFlowsheet(xml)).isNull();
    }

    @Test
    void shouldRejectUpload_whenADeclaredRuleFileIsMissing() {
        assertThat(configuration.validateFlowsheet("""
                <flowsheet name="synthetic">
                    <item measurement_type="WT" ds_rules="missing-item-rules.drl"/>
                </flowsheet>
                """)).isNull();
        assertThat(configuration.validateFlowsheet("""
                <flowsheet name="synthetic" ds_rules="missing-flowsheet-rules.drl"/>
                """)).isNull();
    }

    private static String invalidRecommendation() {
        return """
                <flowsheet name="synthetic">
                    <item measurement_type="WT">
                        <rules><recommendation strength="warning">
                            <condition type="monthrange" value="invalid range"/>
                        </recommendation></rules>
                    </item>
                </flowsheet>
                """;
    }

    private MeasurementFlowSheet parseStored(String xml) {
        configuration.setFlowsheetDao(createAndRegisterMock(FlowsheetDao.class)); // no record: the flowsheet is switched on
        var dao = createAndRegisterMock(FlowSheetUserCreatedDao.class);
        configuration.setFlowSheetUserCreatedDao(dao);
        var stored = mock(FlowSheetUserCreated.class);
        when(stored.getId()).thenReturn(42);
        when(stored.getXmlContent()).thenReturn(xml);
        when(dao.findByPatientScope("stored-test", 1)).thenReturn(stored);
        return configuration.getFlowSheet("stored-test", "999998", 1);
    }

    private MeasurementFlowSheet parse(String xml) {
        MeasurementFlowSheet flowsheet = configuration.validateFlowsheet(xml);
        assertThat(flowsheet).as("fixture flowsheet must parse").isNotNull();
        return flowsheet;
    }

    /** A DRL-backed flowsheet: three items, no item recommendations, rules from diab.drl (which ignores WAIS). */
    private static String diabetesDefinition() {
        return "<flowsheet name='issue4433' display_name='Diabetes' ds_rules='diab.drl'"
                + " warning_colour='#E00000' recommendation_colour='yellow'>"
                + "<item measurement_type='A1C' display_name='A1C'/>"
                + "<item measurement_type='BP' display_name='BP'/>"
                + "<item measurement_type='WAIS' display_name='Waist'/>"
                + "</flowsheet>";
    }

    private static String readShippedFlowsheet(String resource) throws Exception {
        try (InputStream in = FlowsheetCopyRuleRetentionUnitTest.class.getResourceAsStream(SHIPPED_FLOWSHEETS + resource)) {
            assertThat(in).as("shipped flowsheet %s", resource).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Each item's recommendations and colour rules keyed by its measurement or prevention type, as
     * the DRL they compile to. Compiling fills in a blank {@code param}, so the export spells some
     * conditions differently from the shipped file; comparing the DRL compares what actually runs.
     */
    private static Map<String, List<String>> itemRules(XmlElement flowsheet) {
        Map<String, List<String>> rules = new HashMap<>();
        for (XmlElement item : flowsheet.getDescendants("item", XmlNamespace.NONE)) {
            String type = item.getAttributeValue("measurement_type", item.getAttributeValue("prevention_type"));
            List<String> itemRules = new ArrayList<>();
            XmlElement recommendations = item.getChild("rules");
            if (recommendations != null) {
                for (XmlElement recommendation : recommendations.getChildren("recommendation")) {
                    itemRules.add(new Recommendation(recommendation, "rule", type).getRuleBaseElement());
                }
            }
            XmlElement colours = item.getChild("ruleset");
            if (colours != null) {
                for (XmlElement colour : colours.getChildren("rule")) {
                    itemRules.add(new TargetColour(colour).getRuleBaseElement("rule"));
                }
            }
            rules.put(type, itemRules);
        }
        return rules;
    }

    private static FlowSheetCustomization change(String action, String measurement) {
        return change(action, measurement, null);
    }

    private static FlowSheetCustomization change(String action, String measurement, String payload) {
        FlowSheetCustomization customization = new FlowSheetCustomization();
        customization.setAction(action);
        customization.setMeasurement(measurement);
        customization.setPayload(payload);
        return customization;
    }

    /** An Update Flowsheet payload: the item with one "never recorded" warning rule, as the editor saves it. */
    private static String customWarning(String measurement, String message) {
        return "<item measurement_type=\"" + measurement + "\" display_name=\"" + measurement + "\"><rules>"
                + "<recommendation strength=\"warning\" message=\"" + message + "\">"
                + "<condition type=\"monthrange\" param=\"\" value=\"-1\" /></recommendation></rules></item>";
    }

    /** DRL whose package name is unique, so no earlier test can have cached its compiled form. */
    private static String uniqueRules(String measurement) {
        String packageName = "issue4433_" + UUID.randomUUID().toString().replace('-', '_');
        return "package " + packageName + ";\n"
                + "import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementInfo;\n"
                + "rule \"" + measurement + " never recorded\"\n"
                + "    when\n"
                + "        m : MeasurementInfo()\n"
                + "        eval( m.getLastDateRecordedInMonths(\"" + measurement + "\") == -1 )\n"
                + "    then\n"
                + "        m.addWarning(\"" + measurement + "\", \"" + measurement + " has never been recorded\");\n"
                + "end\n";
    }

    private static void writeRules(Path directory, String fileName, String drl) throws Exception {
        Files.writeString(directory.resolve(fileName), drl, StandardCharsets.UTF_8);
    }

    /** Points MEASUREMENT_DS_DIRECTORY at the test's directory for this thread only. */
    private static MockedStatic<CarlosProperties> measurementRulesDirectory(Path directory) {
        CarlosProperties carlosProperties = mock(CarlosProperties.class);
        when(carlosProperties.getProperty("MEASUREMENT_DS_DIRECTORY")).thenReturn(directory.toString());
        MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(carlosProperties);
        return properties;
    }

    @Test
    @DisplayName("should skip measurement-type import and rule recompilation when cloning a flowsheet")
    void shouldSkipImportAndRuleRecompilation_whenCopyingFlowsheet() throws Exception {
        MeasurementFlowSheet base = parse("<flowsheet name='cloneperf'>"
                + "<item measurement_type='A1C' display_name='A1C'>"
                + "<rules><recommendation strength='warning' message='cloneperf A1C warning'>"
                + "<condition type='monthrange' param='' value='-1'/></recommendation></rules>"
                + "<ruleset><rule indicationColor='HIGH'>"
                + "<condition type='getDataAsDouble' value='&gt;= 7'/></rule></ruleset>"
                + "</item></flowsheet>");
        int importsBeforeCopy = importMeasurementTypes.constructed().size();
        int handlerLookupsBeforeCopy = measurementTypeLookups.constructed().size();

        try (var ruleCreators = mockConstruction(RuleBaseCreator.class);
                MockedStatic<DroolsHelper> drools = mockStatic(DroolsHelper.class, Mockito.CALLS_REAL_METHODS)) {
            MeasurementFlowSheet copy = configuration.makeNewFlowsheet(base);

            assertThat(importMeasurementTypes.constructed()).hasSize(importsBeforeCopy);
            assertThat(measurementTypeLookups.constructed()).hasSize(handlerLookupsBeforeCopy);
            assertThat(ruleCreators.constructed()).isEmpty();
            drools.verifyNoInteractions();
            assertThat(copy.ruleBase).isSameAs(base.ruleBase);
            assertThat(copy.getFlowSheetItem("A1C").getRuleBase())
                    .isNotNull()
                    .isSameAs(base.getFlowSheetItem("A1C").getRuleBase());
            assertThat(copy.getMessages(new MeasurementInfo("1")).getWarnings())
                    .containsExactly("cloneperf A1C warning");
        }
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,true", "true,false"})
    void shouldUseFirstMatchingSettings_whenDatabaseCollationMatchesOtherSpellings(
            boolean firstEnabled, boolean exactDuplicate, @TempDir Path directory) throws Exception {
        Path file = Files.writeString(directory.resolve("alias.xml"), "<flowsheet name='DM' display_name='Diabetes'/>");
        configuration.setFlowSheets(List.of(file.toFile()));
        var settings = mock(io.github.carlos_emr.carlos.commn.dao.FlowsheetDao.class);
        var first = spy(new Flowsheet());
        when(first.getId()).thenReturn(1);
        first.setName("dm ");
        first.setExternal(true);
        first.setEnabled(firstEnabled);
        var exact = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        exact.setName("DM");
        exact.setExternal(true);
        exact.setEnabled(!firstEnabled);
        when(settings.findAll()).thenReturn(exactDuplicate ? List.of(first, exact) : List.of(first));
        when(settings.findSettingIds(List.of("DM"))).thenReturn(Map.of("DM", 1));
        FlowSheetUserCreatedDao customRows = mock(FlowSheetUserCreatedDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.FlowsheetDao.class, settings);
        registerMock(FlowSheetUserCreatedDao.class, customRows);
        configuration.setFlowsheetDao(settings);
        configuration.setFlowSheetUserCreatedDao(customRows);

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowsheetSettings()).containsEntry("DM", first);
        assertThat(configuration.getFileMap()).containsEntry("DM", file.toFile());
    }

    @Test
    @DisplayName("should preload flowsheet settings once via findAll and swap snapshot atomically on reload")
    void shouldPreloadFlowsheetSettingsOnceAndSwapAtomically_whenReloadingFlowsheets(@TempDir Path tempDir) throws Exception {
        Path xmlFile = tempDir.resolve("atomic-test.xml");
        Files.writeString(xmlFile, "<flowsheet name='atomicfs' display_name='Atomic FS' dxcode_triggers='icd9:250'>"
                + "<item measurement_type='WT' display_name='Weight'/></flowsheet>", StandardCharsets.UTF_8);
        configuration.setFlowSheets(List.of(xmlFile.toFile()));

        io.github.carlos_emr.carlos.commn.dao.FlowsheetDao flowsheetDao =
                mock(io.github.carlos_emr.carlos.commn.dao.FlowsheetDao.class);
        FlowSheetUserCreatedDao userCreatedDao = mock(FlowSheetUserCreatedDao.class);
        io.github.carlos_emr.carlos.commn.model.Flowsheet externalSettings =
                new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        externalSettings.setName("atomicfs");
        externalSettings.setExternal(true);
        externalSettings.setEnabled(true);
        when(flowsheetDao.findAll()).thenReturn(List.of(externalSettings));
        when(userCreatedDao.getAllUserCreatedFlowSheets()).thenReturn(List.of());
        registerMock(io.github.carlos_emr.carlos.commn.dao.FlowsheetDao.class, flowsheetDao);
        registerMock(FlowSheetUserCreatedDao.class, userCreatedDao);
        configuration.setFlowsheetDao(flowsheetDao);
        configuration.setFlowSheetUserCreatedDao(userCreatedDao);

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("atomicfs")).isNotNull();
        assertThat(configuration.getDisplayName("atomicfs")).isEqualTo("Atomic FS");
        assertThat(configuration.getFlowsheetSettings()).containsEntry("atomicfs", externalSettings);
        assertThat(configuration.getFlowSheet("atomicfs").isTriggeredBy(List.of("icd9:250"))).isTrue();
        assertThat(configuration.getFlowSheet("atomicfs").isTriggeredBy(List.of("icd9:999"))).isFalse();
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of("icd9:250"))).containsExactly("atomicfs");
        verify(flowsheetDao, times(1)).findAll();
        verify(flowsheetDao, never()).findByName(anyString());

        // While reloadFlowsheets is mid-flight on the JUnit thread (which owns Mockito's
        // thread-local SpringUtils mock), verify a concurrent reader thread still observes the
        // complete previous snapshot before the replacement snapshot is published.
        java.util.concurrent.atomic.AtomicReference<Throwable> readerFailure = new java.util.concurrent.atomic.AtomicReference<>();
        when(flowsheetDao.findAll()).thenAnswer(invocation -> {
            Thread readerThread = new Thread(() -> {
                try {
                    assertThat(configuration.getFlowSheet("atomicfs")).isNotNull();
                    assertThat(configuration.getDisplayName("atomicfs")).isEqualTo("Atomic FS");
                    assertThat(configuration.getFlowsheetsFromDxCodes(List.of("icd9:250")))
                            .containsExactly("atomicfs");
                } catch (Throwable t) {
                    readerFailure.set(t);
                }
            });
            readerThread.start();
            readerThread.join(5000);
            assertThat(readerThread.isAlive()).isFalse();
            return List.of(externalSettings);
        });

        configuration.reloadFlowsheets();
        if (readerFailure.get() != null) {
            throw new AssertionError("Concurrent reader observed incomplete state during reloadFlowsheets",
                    readerFailure.get());
        }
        assertThat(configuration.getFlowSheet("atomicfs")).isNotNull();
    }
}
