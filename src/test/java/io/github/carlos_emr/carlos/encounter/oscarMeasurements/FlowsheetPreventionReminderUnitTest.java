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
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.decisionSupport.model.DSDemographicAccess;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ImportMeasurementTypes;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * The reminders of a flowsheet's prevention items (Flu, PAP, Td and others) follow the patient's
 * preventions, the records the same row shows. The rules are those of the shipped flowsheets.
 */
@DisplayName("Flowsheet reminders for vaccines and screening")
@Tag("unit")
@Tag("drools")
@Tag("measurement")
@Tag("prevention")
class FlowsheetPreventionReminderUnitTest extends CarlosUnitTestBase {

    private static final Path SHIPPED_FLOWSHEETS =
            Path.of("src/main/resources/oscar/encounter/oscarMeasurements/flowsheets");

    private final Map<String, List<Map<String, Object>>> recorded = new HashMap<>();
    private final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
    private MeasurementTemplateFlowSheetConfig configuration;
    private MockedConstruction<ImportMeasurementTypes> importMeasurementTypes;
    private MockedConstruction<EctMeasurementTypeBeanHandler> measurementTypeLookups;
    private MockedConstruction<EctMeasurementsDataBeanHandler> readings;
    private MockedStatic<PreventionData> preventions;

    @BeforeEach
    void setUpFlowsheets() throws Exception {
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        configuration = constructor.newInstance();
        configuration.setMeasurementTypeImportService(mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(PreventionDao.class, mock(PreventionDao.class));
        registerMock(PreventionExtDao.class, mock(PreventionExtDao.class));
        registerMock(PartialDateDao.class, mock(PartialDateDao.class));
        Demographic patient = new Demographic();
        patient.setSex("F");
        Calendar birth = Calendar.getInstance();
        birth.add(Calendar.YEAR, -42);
        patient.setBirthDay(birth);
        DemographicDao patients = mock(DemographicDao.class);
        when(patients.getDemographic("1")).thenReturn(patient);
        registerMock(DemographicDao.class, patients);
        when(loggedInInfo.getLocale()).thenReturn(Locale.ENGLISH);
        importMeasurementTypes = mockConstruction(ImportMeasurementTypes.class);
        measurementTypeLookups = mockConstruction(EctMeasurementTypeBeanHandler.class);
        // The measurements table holds no reading for any item, prevention items included.
        readings = mockConstruction(EctMeasurementsDataBeanHandler.class,
                (handler, context) -> when(handler.getMeasurementsDataVector()).thenReturn(new ArrayList<>()));
        preventions = mockStatic(PreventionData.class);
        preventions.when(() -> PreventionData.getPreventionData(any(), anyString(), eq(1)))
                .thenAnswer(call -> new ArrayList<>(recorded.getOrDefault(call.<String>getArgument(1), List.of())));
    }

    @AfterEach
    void closeStandIns() {
        preventions.close();
        readings.close();
        measurementTypeLookups.close();
        importMeasurementTypes.close();
    }

    @Test
    void shouldShowNoReminder_whenThePreventionIsUpToDate() throws Exception {
        recorded.put("Flu", List.of(given(monthsAgo(30)), given(monthsAgo(1))));

        MeasurementInfo messages = messages("omdDiabetesFlowsheet.xml");

        assertThat(messages.hasWarning("Flu")).as("a flu shot recorded last month").isFalse();
        assertThat(messages.hasWarning("A1C")).as("measurement reminders are unchanged").isTrue();
        assertThat(messages.getWarning("A1C")).contains("has never been reviewed");
    }

    @Test
    void shouldGiveTheMonthsSinceTheLastDose_whenItIsOverdue() throws Exception {
        recorded.put("Flu", List.of(given(monthsAgo(40)), given(monthsAgo(14))));

        assertThat(messages("omdDiabetesFlowsheet.xml").getWarning("Flu"))
                .contains("was last recorded in Preventions 14 months ago");
    }

    @Test
    void shouldNotSayNeverReviewed_whenNoPreventionIsRecorded() throws Exception {
        MeasurementInfo messages = messages("hivFlowsheet.xml");

        for (String item : List.of("PAP", "Flu", "Td", "HepA", "HepB")) {
            assertThat(messages.getWarning(item)).as(item).contains("has no entry in Preventions")
                    .doesNotContain("reviewed");
        }
    }

    @Test
    void shouldKeepTheReminder_whenEveryEntryIsRefusedIneligibleOrNever() throws Exception {
        recorded.put("PAP", List.of(notGiven(monthsAgo(3))));
        recorded.put("Flu", List.of(given(monthsAgo(30)), notGiven(monthsAgo(3))));

        MeasurementInfo messages = messages("hivFlowsheet.xml");

        assertThat(messages.getWarning("PAP"))
                .contains("has only refused, ineligible or never-remind entries in Preventions");
        assertThat(messages.getWarning("Flu")).as("the refusal does not count as the last dose")
                .contains("was last recorded in Preventions 30 months ago");
    }

    @Test
    void shouldKeepTheReminder_whenTheOnlyDoseHasNoDate() throws Exception {
        recorded.put("Flu", List.of(given(PreventionDateDTO.from(null, null))));

        assertThat(messages("omdDiabetesFlowsheet.xml").getWarning("Flu"))
                .contains("is recorded in Preventions without a date");
    }

    @Test
    void shouldUseTheEarliestPossibleDay_forADoseKnownByYearOnly() throws Exception {
        Calendar twoYearsAgo = Calendar.getInstance();
        twoYearsAgo.add(Calendar.YEAR, -2);
        recorded.put("Flu", List.of(given(PreventionDateDTO.from(twoYearsAgo.getTime(), "YYYY"))));
        Calendar firstDay = Calendar.getInstance();
        int months = 24 + firstDay.get(Calendar.MONTH);

        assertThat(messages("omdDiabetesFlowsheet.xml").getWarning("Flu"))
                .contains("was last recorded in Preventions " + months + " months ago");
    }

    @Test
    void shouldSayPreventionsCouldNotBeRead_whenTheSourceIsUnavailable() throws Exception {
        preventions.when(() -> PreventionData.getPreventionData(any(), anyString(), eq(1)))
                .thenThrow(new PreventionSourceUnavailableException(new IllegalStateException("FAKE failure")));

        assertThat(messages("omdDiabetesFlowsheet.xml").getWarning("Flu"))
                .contains("could not be checked because Preventions could not be read")
                .doesNotContain("FAKE failure");
    }

    @Test
    void shouldCallTheFlowsheetUpToDate_whenThePreventionIsRecorded() {
        MeasurementFlowSheet sheet = configuration.validateFlowsheet("<flowsheet name='fake'>"
                + "<item prevention_type='Flu' display_name='Flu Vaccine'><rules><recommendation strength='warning'>"
                + "<condition type='monthrange' value='-1'/></recommendation></rules></item></flowsheet>");
        FlowSheetCustomizationDao customizations = mock(FlowSheetCustomizationDao.class);
        when(customizations.getFlowSheetCustomizations("fake", "999998", 1)).thenReturn(List.of());
        registerMock(FlowSheetCustomizationDao.class, customizations);
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowsheetsFromDxCodes(any())).thenReturn(new ArrayList<>(List.of("fake")));
        when(config.getFlowSheet("fake", "999998", 1, List.of())).thenReturn(sheet);

        try (var configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class);
                var _ = mockConstruction(dxResearchBeanHandler.class)) {
            configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            DSDemographicAccess guideline = new DSDemographicAccess(loggedInInfo, "1", "999998");

            assertThat(guideline.flowsheetUptoDateAny("fake")).as("no flu shot recorded").isFalse();
            recorded.put("Flu", List.of(given(monthsAgo(1))));
            assertThat(guideline.flowsheetUptoDateAny("fake")).as("flu shot recorded").isTrue();
        }
    }

    /** Runs a shipped flowsheet's rules as the flowsheet page, its print and the Health Tracker do. */
    private MeasurementInfo messages(String shippedFlowsheet) throws Exception {
        MeasurementFlowSheet sheet = configuration.validateFlowsheet(
                Files.readString(SHIPPED_FLOWSHEETS.resolve(shippedFlowsheet), StandardCharsets.UTF_8));
        MeasurementInfo info = new MeasurementInfo("1");
        info.getMeasurements(sheet.getMeasurementList());
        info.getPreventions(loggedInInfo, sheet);
        return sheet.getMessages(info);
    }

    private static PreventionDateDTO monthsAgo(int months) {
        Calendar day = Calendar.getInstance();
        day.add(Calendar.MONTH, -months);
        return PreventionDateDTO.from(day.getTime(), null);
    }

    private static Map<String, Object> given(PreventionDateDTO date) {
        return row(true, date);
    }

    /** A refusal, an ineligible patient or a "never remind" entry. */
    private static Map<String, Object> notGiven(PreventionDateDTO date) {
        return row(false, date);
    }

    private static Map<String, Object> row(boolean complete, PreventionDateDTO date) {
        Map<String, Object> row = new HashMap<>();
        row.put("complete", complete);
        row.put("prevention_date_info", date);
        return row;
    }
}
