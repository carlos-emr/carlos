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

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ImportMeasurementTypes;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Calendar;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedConstruction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

/**
 * Which rows and reminders a flowsheet shows for one patient: the flowsheet page and its print
 * read both from {@link MeasurementFlowSheet} and {@link MeasurementInfo}. The rules are the real
 * shipped definitions; only the measurement type table and the patient are stand-ins.
 */
@DisplayName("Rows and reminders a flowsheet shows for one patient")
@Tag("unit")
@Tag("drools")
@Tag("measurement")
class FlowsheetDisplayedItemsUnitTest extends CarlosUnitTestBase {

    private static final Path SHIPPED_FLOWSHEETS =
            Path.of("src/main/resources/oscar/encounter/oscarMeasurements/flowsheets");

    private final Set<String> knownTypes = Set.of("A1C", "WT");
    private MeasurementTemplateFlowSheetConfig configuration;
    private MockedConstruction<ImportMeasurementTypes> importMeasurementTypes;
    private MockedConstruction<EctMeasurementTypeBeanHandler> measurementTypeLookups;

    @BeforeEach
    void createUnregisteredConfiguration() throws Exception {
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        configuration = constructor.newInstance();
        configuration.setMeasurementTypeImportService(mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        importMeasurementTypes = mockConstruction(ImportMeasurementTypes.class);
        measurementTypeLookups = mockConstruction(EctMeasurementTypeBeanHandler.class, (types, context) ->
                when(types.getMeasurementDisplayName(anyString())).thenAnswer(call -> knownTypes.contains(call.<String>getArgument(0))
                        ? "FAKE" : null));
    }

    @AfterEach
    void closeConstructionMocks() {
        measurementTypeLookups.close();
        importMeasurementTypes.close();
    }

    @Test
    void shouldLeaveOutMeasurement_whenItsTypeDoesNotExist() {
        MeasurementFlowSheet sheet = parse("<flowsheet name='fake'>"
                + "<item measurement_type='A1C' display_name='A1C'/>"
                + "<item measurement_type='0' display_name='No measurement chosen'/>"
                + "<item prevention_type='Flu' display_name='Flu Vaccine'/>"
                + "<item measurement_type='WT' display_name='Weight'/>"
                + "</flowsheet>");
        sheet.setToHidden("WT");

        assertThat(sheet.getDisplayedMeasurementList(new MeasurementInfo("1")))
                .as("a row needs its measurement type; preventions have none, hidden items stay out")
                .containsExactly("A1C", "Flu");
    }

    @ParameterizedTest
    @CsvSource({", FAKE", "'', FAKE", "'   ', FAKE", "Patient weight, Patient weight"})
    void shouldUseCatalogLabelForHeading_unlessTheFlowsheetNamesTheRow(String title, String expected) {
        String attribute = title == null ? "" : " display_name='" + title + "'";
        MeasurementFlowSheet sheet = parse("<flowsheet name='fake'><item measurement_type='WT'" + attribute + "/></flowsheet>");

        MeasurementFlowSheet.DisplayedItem displayed = sheet.getDisplayedItems(new MeasurementInfo("1")).get(0);

        assertThat(displayed.rowHeading(sheet.getFlowSheetItem("WT"))).isEqualTo(expected);
        assertThat(displayed.displayName()).as("catalog label for selection and popups").isEqualTo("FAKE");
    }

    @Test
    void shouldLeaveOutRowsAndReminders_whenARuleHidesThemForThePatient() throws Exception {
        MeasurementFlowSheet sheet = parse(Files.readString(
                SHIPPED_FLOWSHEETS.resolve("periodicHealthVisit.xml"), StandardCharsets.UTF_8));

        MeasurementInfo man = messagesFor(sheet, "M", 65);
        MeasurementInfo woman = messagesFor(sheet, "F", 65);

        assertThat(sheet.getDisplayedMeasurementList(man)).contains("Flu").doesNotContain("PAP", "MAM");
        assertThat(sheet.getDisplayedMeasurementList(woman)).contains("Flu", "PAP", "MAM");
        assertThat(texts(man.getWarnings())).anyMatch(text -> text.startsWith("Flu "))
                .noneMatch(text -> text.startsWith("PAP ") || text.startsWith("MAM "));
        assertThat(texts(woman.getWarnings())).anyMatch(text -> text.startsWith("PAP "))
                .anyMatch(text -> text.startsWith("MAM "));
        assertThat(texts(man.getList())).as("the items Add overdue offers").contains("Flu").doesNotContain("PAP", "MAM");
        assertThat(texts(woman.getList())).contains("Flu", "PAP", "MAM");
    }

    @Test
    void shouldLeaveOutRecommendations_whenARuleHidesTheItem() throws Exception {
        MeasurementFlowSheet sheet = parse("<flowsheet name='fake'><item measurement_type='A1C' display_name='A1C'><rules>"
                + "<recommendation strength='recommendation' message='FAKE A1C due'><condition type='monthrange' value='-1'/></recommendation>"
                + "<recommendation strength='hidden'><condition type='isMale'/></recommendation></rules></item></flowsheet>");

        MeasurementInfo man = messagesFor(sheet, "M", 40);
        MeasurementInfo woman = messagesFor(sheet, "F", 40);

        assertThat(texts(man.getRecommendations())).isEmpty();
        assertThat(texts(man.getList())).isEmpty();
        assertThat(texts(woman.getRecommendations())).containsExactly("FAKE A1C due");
        assertThat(texts(woman.getList())).containsExactly("A1C");
    }

    @Test
    void shouldKeepHpvVaccine_forYoungMen() throws Exception {
        // The Canadian Immunization Guide recommends HPV vaccine for everyone aged 9 to 26.
        MeasurementFlowSheet sheet = parse(Files.readString(
                SHIPPED_FLOWSHEETS.resolve("periodicHealthVisit.xml"), StandardCharsets.UTF_8));

        assertThat(sheet.getDisplayedMeasurementList(messagesFor(sheet, "M", 20))).contains("HPV Vaccine");
        assertThat(sheet.getDisplayedMeasurementList(messagesFor(sheet, "F", 20))).contains("HPV Vaccine");
        assertThat(sheet.getDisplayedMeasurementList(messagesFor(sheet, "M", 40))).doesNotContain("HPV Vaccine");
    }

    @ParameterizedTest
    @CsvSource({"MAM, 50, true", "COLONOSCOPY, 50, true", "FOBT, 50, true", "RZV, 60, false", "LZV, 60, false",
            "HPV Vaccine, 9, true"})
    void shouldShowItem_fromTheAgeItsGuidelineNames(String item, int age, boolean remindsWhenNeverGiven) throws Exception {
        MeasurementFlowSheet sheet = parse(Files.readString(
                SHIPPED_FLOWSHEETS.resolve("periodicHealthVisit.xml"), StandardCharsets.UTF_8));

        MeasurementInfo due = messagesFor(sheet, "F", age);

        assertThat(sheet.getDisplayedMeasurementList(due)).contains(item);
        assertThat(texts(due.getList()).contains(item)).as("Add overdue offers it").isEqualTo(remindsWhenNeverGiven);
        assertThat(sheet.getDisplayedMeasurementList(messagesFor(sheet, "F", age - 1))).doesNotContain(item);
    }

    private MeasurementInfo messagesFor(MeasurementFlowSheet sheet, String sex, int age) throws Exception {
        Calendar birth = Calendar.getInstance();
        birth.add(Calendar.YEAR, -age);
        birth.add(Calendar.DATE, -30);
        Demographic patient = new Demographic();
        patient.setSex(sex);
        patient.setBirthDay(birth);
        DemographicDao patients = mock(DemographicDao.class);
        when(patients.getDemographic("1")).thenReturn(patient);
        registerMock(DemographicDao.class, patients);
        return sheet.getMessages(new MeasurementInfo("1"));
    }

    @SuppressWarnings("unchecked")
    private static List<String> texts(List<?> reminders) {
        return (List<String>) reminders;
    }

    private MeasurementFlowSheet parse(String xml) {
        MeasurementFlowSheet flowsheet = configuration.validateFlowsheet(xml);
        assertThat(flowsheet).as("fixture flowsheet must parse").isNotNull();
        return flowsheet;
    }
}
