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
package io.github.carlos_emr.carlos.prevention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * A lookup of one prevention type reads every code the type has been stored under
 * (issue #6987). Flowsheets and reports that name the retired {@code Flu} found nothing once
 * immunizations were recorded as {@code Inf}, and showed patients as never immunized.
 *
 * <p>{@code PreventionData} resolves its DAOs when the class loads, so the test swaps them through
 * reflection for its duration.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("prevention")
@DisplayName("Prevention lookups by a retired or current type code")
class PreventionDataRetiredCodeLookupUnitTest extends CarlosUnitTestBase {

    private static final Integer PATIENT = 7;

    private final DemographicManager demographicManager = mock(DemographicManager.class);
    private final PreventionDao preventionDao = mock(PreventionDao.class);
    private final PartialDateDao partialDateDao = mock(PartialDateDao.class);
    private final LoggedInInfo user = new LoggedInInfo();

    private MockedStatic<PreventionDisplayConfig> display;
    private PreventionDisplayConfig config;
    private Object savedPreventionDao;
    private Object savedPartialDateDao;

    @BeforeEach
    void setUp() throws Exception {
        // In case this test is the first to load PreventionData.
        registerMock(PreventionDao.class, preventionDao);
        registerMock(PreventionExtDao.class, mock(PreventionExtDao.class));
        registerMock(PartialDateDao.class, partialDateDao);
        registerMock(CVCImmunizationDao.class, mock(CVCImmunizationDao.class));
        registerMock(CanadianVaccineCatalogueManager.class, mock(CanadianVaccineCatalogueManager.class));
        registerMock(CVCMappingDao.class, mock(CVCMappingDao.class));
        registerMock(DemographicManager.class, demographicManager);
        registerMock(DemographicCustDao.class, mock(DemographicCustDao.class));
        registerMock(PreventionManager.class, mock(PreventionManager.class));
        display = mockStatic(PreventionDisplayConfig.class);
        config = mock(PreventionDisplayConfig.class);
        display.when(PreventionDisplayConfig::getInstance).thenReturn(config);
        savedPreventionDao = swapPreventionDataField("preventionDao", preventionDao);
        savedPartialDateDao = swapPreventionDataField("partialDateDao", partialDateDao);

        when(partialDateDao.getDatePartial(anyString(), anyInt(), anyInt(), anyInt()))
                .thenAnswer(call -> call.getArgument(0));
        Demographic patient = new Demographic();
        patient.setYearOfBirth("1950");
        patient.setMonthOfBirth("03");
        patient.setDateOfBirth("15");
        when(demographicManager.getDemographic(user, PATIENT)).thenReturn(patient);
    }

    @AfterEach
    void restore() throws Exception {
        display.close();
        swapPreventionDataField("preventionDao", savedPreventionDao);
        swapPreventionDataField("partialDateDao", savedPartialDateDao);
    }

    @Test
    @DisplayName("should find immunizations recorded as Inf when a flowsheet asks for Flu")
    void shouldFindRowsUnderCurrentCode_whenAskedForRetiredCode() {
        Prevention recorded2025 = prevention(11, "Inf", 2025);
        Prevention recorded2024 = prevention(10, "Inf", 2024);
        when(preventionDao.findByTypeAndDemoNo("Inf", PATIENT)).thenReturn(List.of(recorded2024, recorded2025));

        ArrayList<Map<String, Object>> rows = PreventionData.getPreventionData(user, "Flu", PATIENT);

        assertThat(rows).extracting(row -> row.get("id")).containsExactly("10", "11");
        assertThat(rows).extracting(row -> row.get("type")).containsExactly("Inf", "Inf");
    }

    @Test
    @DisplayName("should list rows stored under both codes together, oldest first")
    void shouldMergeRowsOldestFirst_whenStoredUnderBothCodes() {
        Prevention migrated2019 = prevention(3, "Flu", 2019);
        Prevention migrated2023 = prevention(4, "Flu", 2023);
        Prevention recorded2021 = prevention(8, "Inf", 2021);
        Prevention recorded2025 = prevention(9, "Inf", 2025);
        when(preventionDao.findByTypeAndDemoNo("Inf", PATIENT)).thenReturn(List.of(recorded2021, recorded2025));
        when(preventionDao.findByTypeAndDemoNo("Flu", PATIENT)).thenReturn(List.of(migrated2019, migrated2023));

        for (String asked : List.of("Flu", "Inf")) {
            assertThat(PreventionData.getPreventionData(user, asked, PATIENT))
                    .as("asked for %s", asked)
                    .extracting(row -> row.get("id")).containsExactly("3", "8", "4", "9");
            assertThat(PreventionData.getExactPreventionData(user, asked, PATIENT)).hasSize(4);
            assertThat(PreventionData.getPrevention(user, asked, PATIENT))
                    .containsExactly(migrated2019, recorded2021, migrated2023, recorded2025);
        }
    }

    @Test
    void shouldCountAConfirmedGenericOnceForRulesAndReports_withoutChangingTheChartOrStoredRow() {
        String label = "Generic influenza";
        when(config.hasConfirmedHistory("Inf")).thenReturn(true);
        when(config.confirmedType(label, "123")).thenReturn("Inf");
        Prevention current = prevention(30, "Inf", 2022);
        Prevention retired = prevention(11, "Flu", 2021);
        Prevention confirmed = prevention(21, label, 2024);
        when(confirmed.getSnomedId()).thenReturn("123");
        when(confirmed.getNextDate()).thenReturn(date(2025));
        Prevention wrongCode = prevention(31, label, 2025);
        when(wrongCode.getSnomedId()).thenReturn("456");
        Prevention missingCode = prevention(33, label, 2026);
        Prevention otherName = prevention(12, "Other vaccine", 2025);
        when(otherName.getSnomedId()).thenReturn("123");
        when(preventionDao.findNotDeletedByDemographicId(PATIENT)).thenReturn(
                List.of(retired, otherName, confirmed, current, wrongCode, missingCode));
        // The decision-support DAO returns name groups, not global date order.
        when(preventionDao.findActiveByDemoId(PATIENT)).thenReturn(
                List.of(retired, confirmed, wrongCode, missingCode, current, otherName));
        when(preventionDao.findByTypeAndDemoNo("Inf", PATIENT)).thenReturn(List.of(current));
        when(preventionDao.findByTypeAndDemoNo("Flu", PATIENT)).thenReturn(List.of(retired));
        when(preventionDao.findByTypeAndDemoNo(label, PATIENT)).thenReturn(List.of(confirmed, wrongCode, missingCode));

        assertThat(PreventionData.getPrevention(user, "Flu", PATIENT)).containsExactly(retired, current, confirmed);
        assertThat(PreventionData.getExactPreventionData(user, "Inf", PATIENT))
                .extracting(row -> row.get("type")).containsExactly("Flu", "Inf", label);
        var rules = PreventionData.getPrevention(user, PATIENT);
        assertThat(rules.getNumberOfPreventionType("Inf")).isEqualTo(2);
        assertThat(rules.getNumberOfPreventionType("Flu")).isEqualTo(1);
        assertThat(rules.getNumberOfPreventionType(label)).isEqualTo(2);
        assertThat(rules.getNumberOfPreventionType("Other vaccine")).isEqualTo(1);
        assertThat(rules.getNextPreventionDate("Inf")).isEqualTo(date(2025));
        assertThat(PreventionData.getPreventionData(user, "Inf", PATIENT))
                .extracting(row -> row.get("id")).containsExactly("11", "30");
        assertThat(PreventionData.getPreventionData(user, label, PATIENT))
                .extracting(row -> row.get("id")).containsExactly("21", "31", "33");
        verify(confirmed, never()).setPreventionType(anyString());
    }

    @Test
    void shouldRetainDateReview_whenConfirmedCatalogueHistoryHasPartialTiming() {
        Prevention imported = prevention(42, "Generic influenza", 2023);
        when(imported.isCdsImported()).thenReturn(true);
        when(imported.getSnomedId()).thenReturn("123");
        when(config.hasConfirmedHistory("Inf")).thenReturn(true);
        when(config.confirmedType("Generic influenza", "123")).thenReturn("Inf");
        when(partialDateDao.findFormatsByTableFieldAndIds(eq(4), eq(7), any())).thenReturn(Map.of(42, "YYYY"));
        when(preventionDao.findActiveByDemoId(PATIENT)).thenReturn(List.of(imported));
        when(preventionDao.findNotDeletedByDemographicId(PATIENT)).thenReturn(List.of(imported));

        assertThat(PreventionData.getPrevention(user, PATIENT).isDateReviewRequired("Inf")).isTrue();
        assertThatThrownBy(() -> PreventionData.getExactPrevention(user, "Flu", PATIENT))
                .isInstanceOf(PreventionDatePrecisionException.class);
        assertThatThrownBy(() -> PreventionData.getExactPreventionData(user, "Inf", PATIENT))
                .isInstanceOf(PreventionDatePrecisionException.class);
    }

    @Test
    @DisplayName("should order rows of the same date by their id, and a row without a date first")
    void shouldOrderByDateThenId_whenDatesAreEqualOrMissing() {
        Prevention undated = prevention(30, "Pneumovax", null);
        Prevention later = prevention(21, "Pneu-P-23", date(2024));
        Prevention earlier = prevention(20, "Pneumovax", date(2024));
        when(preventionDao.findByTypeAndDemoNo("Pneu-P-23", PATIENT)).thenReturn(List.of(later));
        when(preventionDao.findByTypeAndDemoNo("Pneumovax", PATIENT)).thenReturn(List.of(undated, earlier));

        assertThat(PreventionData.getPrevention(user, "Pneumovax", PATIENT)).containsExactly(undated, earlier, later);
    }

    @Test
    @DisplayName("should not count DTaP when the retired dTap is asked for, though the database matches them")
    void shouldMatchCodesExactly_whenDatabaseComparesWithoutCase() {
        Prevention tdap = prevention(40, "Tdap", 2022);
        Prevention childhood = prevention(41, "DTaP", 2012);
        when(preventionDao.findByTypeAndDemoNo("Tdap", PATIENT)).thenReturn(List.of(tdap));
        // What MariaDB's case-insensitive comparison returns for "dTap".
        when(preventionDao.findByTypeAndDemoNo("dTap", PATIENT)).thenReturn(List.of(childhood));

        assertThat(PreventionData.getPrevention(user, "dTap", PATIENT)).containsExactly(tdap);
        assertThat(PreventionData.getPreventionData(user, "dTap", PATIENT))
                .extracting(row -> row.get("id")).containsExactly("40");
    }

    @Test
    @DisplayName("should read a type that never had another code with the one query, as before")
    void shouldReadOnce_whenTypeHasNoRetiredCode() {
        Prevention mammogram = prevention(50, "MAM", 2024);
        when(preventionDao.findByTypeAndDemoNo("MAM", PATIENT)).thenReturn(List.of(mammogram));

        assertThat(PreventionData.getPrevention(user, "MAM", PATIENT)).containsExactly(mammogram);
        assertThat(PreventionData.getPreventionData(user, "MAM", PATIENT))
                .extracting(row -> row.get("id")).containsExactly("50");

        verify(preventionDao, never()).findNotDeletedByDemographicId(PATIENT);
    }

    @Test
    @DisplayName("should list only the exact code of a type that has one, though the database matches without case")
    void shouldListOnlyTheExactCode_whenTypeHasNoRetiredCode() {
        Prevention childhood = prevention(41, "DTaP", 2012);
        Prevention adult = prevention(42, "dTap", 2020);
        // What MariaDB's case-insensitive comparison returns for "DTaP".
        when(preventionDao.findByTypeAndDemoNo("DTaP", PATIENT)).thenReturn(List.of(childhood, adult));

        assertThat(PreventionData.getPreventionData(user, "DTaP", PATIENT))
                .extracting(row -> row.get("id")).containsExactly("41");
    }

    @Test
    @DisplayName("should answer no record for a missing type instead of failing")
    void shouldFindNothing_whenTypeIsNull() {
        // The typed lookup is public and takes whatever type its caller holds. A null one used
        // to reach the database and match nothing; it must not fail in the alias list.
        assertThat(PreventionData.getPrevention(user, null, PATIENT)).isEmpty();

        verify(preventionDao, never()).findByTypeAndDemoNo(anyString(), anyInt());
    }

    @Test
    @DisplayName("should still list every type when no type is asked for")
    void shouldListEveryType_whenNoTypeIsGiven() {
        Prevention flu = prevention(60, "Flu", 2020);
        Prevention pap = prevention(61, "PAP", 2021);
        when(preventionDao.findNotDeletedByDemographicId(PATIENT)).thenReturn(List.of(flu, pap));

        assertThat(PreventionData.getPreventionData(user, PATIENT))
                .extracting(row -> row.get("type")).containsExactly("Flu", "PAP");

        verify(preventionDao).findNotDeletedByDemographicId(PATIENT);
        verifyNoMoreInteractions(preventionDao);
    }

    private static Prevention prevention(int id, String type, int year) {
        return prevention(id, type, date(year));
    }

    private static Prevention prevention(int id, String type, Date date) {
        Prevention prevention = mock(Prevention.class);
        when(prevention.getId()).thenReturn(id);
        when(prevention.getPreventionType()).thenReturn(type);
        when(prevention.getPreventionDate()).thenReturn(date);
        return prevention;
    }

    private static Date date(int year) {
        return new GregorianCalendar(year, 9, 1).getTime();
    }

    private static Object swapPreventionDataField(String name, Object value) throws Exception {
        Field field = PreventionData.class.getDeclaredField(name);
        field.setAccessible(true);
        Object previous = field.get(null);
        field.set(null, value);
        return previous;
    }
}
