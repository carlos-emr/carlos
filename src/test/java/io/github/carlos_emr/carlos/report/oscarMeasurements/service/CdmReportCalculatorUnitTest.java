/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.oscarMeasurements.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Frequency;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Guideline;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Range;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Whom the chronic disease reports count.
 *
 * @since 2026-10-05
 */
@Tag("unit")
@Tag("report")
@Tag("measurement")
@DisplayName("Counts of the chronic disease reports")
class CdmReportCalculatorUnitTest {
    private static final Timestamp ENTERED = Timestamp.valueOf("2025-06-01 14:30:12");
    private static final String INSTRUCTION = "FAKE instruction";
    private static final int FITS = 123;
    private static final int ONLY_THE_SECOND_FITS = 124;
    private static final int NO_READING = 125;

    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final FormsDao queries = mock(FormsDao.class);
    private final CdmReportDefinitionLoader definitions = mock(CdmReportDefinitionLoader.class);
    private final CdmReportCalculator reports = new CdmReportCalculator(measurements, queries, definitions);

    @BeforeEach
    void setUp() {
        when(definitions.isNumeric("WT")).thenReturn(true);
    }

    @Test
    void shouldCountThePatients_whenTheirNumbersAreRead() {
        when(measurements.findByCreateDate(any(Date.class), any(Date.class))).thenReturn(List.of(101, 4320));

        assertThat(reports.patientsSeen("2026-01-01", "2026-10-05")).isEqualTo(2);
    }

    @Test
    void shouldCountNobody_whenNothingWasEntered() {
        assertThat(reports.patientsSeen("2026-01-01", "2026-10-05")).isZero();
    }

    @Test
    void shouldCountTheWholeLastDay_whenPatientsAreRead() {
        reports.patientsSeen("2026-01-01", "2026-10-05");
        reports.frequency(row("WT", List.of(), new Frequency(1, 1, 1)));

        ArgumentCaptor<Date> to = ArgumentCaptor.forClass(Date.class);
        verify(measurements, times(2)).findByCreateDate(any(Date.class), to.capture());
        assertThat(to.getAllValues()).containsExactly(Timestamp.valueOf("2026-10-06 00:00:00"),
                Timestamp.valueOf("2026-01-02 00:00:00"));
    }

    @Test
    void shouldCountTheWholeLastDay_whenReadingsAreRead() {
        Date midnightAfter = Timestamp.valueOf("2026-01-02 00:00:00");
        when(measurements.findByCreateDate(any(Date.class), any(Date.class))).thenReturn(List.of(FITS));

        reports.metGuideline(row("WT", List.of(INSTRUCTION), new Guideline(">", "9")));
        reports.frequency(row("WT", List.of(INSTRUCTION), new Frequency(1, 1, 1)));

        verify(measurements).findLastEntered(any(Date.class), eq(midnightAfter), eq("WT"), eq(INSTRUCTION));
        verify(measurements).findLastEntered(any(Date.class), eq(midnightAfter), eq("WT"));
        verify(measurements).findByDemoNoTypeDateAndMeasuringInstruction(eq(FITS), any(Date.class), eq(midnightAfter),
                eq("WT"), eq(INSTRUCTION));
    }

    @Test
    void shouldUseAFixedOperatorAndABoundGuideline_inEveryStatement() {
        assertThat(List.of(CdmReportCalculator.SQL_MET_ABOVE, CdmReportCalculator.SQL_MET_ABOVE_WITH_INSTRUCTION))
                .allMatch(sql -> sql.endsWith(" AND dataField > :guideline"));
        assertThat(List.of(CdmReportCalculator.SQL_MET_BELOW, CdmReportCalculator.SQL_MET_BELOW_WITH_INSTRUCTION))
                .allMatch(sql -> sql.endsWith(" AND dataField < :guideline"));
        assertThat(List.of(CdmReportCalculator.SQL_MET_ABOVE_WITH_INSTRUCTION,
                CdmReportCalculator.SQL_MET_BELOW_WITH_INSTRUCTION))
                .allMatch(sql -> sql.contains(" AND measuringInstruction = :measuringInstruction "));
        assertThat(List.of(CdmReportCalculator.SQL_MET_ABOVE, CdmReportCalculator.SQL_MET_BELOW))
                .noneMatch(sql -> sql.contains("measuringInstruction"));
    }

    @ParameterizedTest
    @CsvSource({">, " + CdmReportCalculator.SQL_MET_ABOVE + ", " + CdmReportCalculator.SQL_MET_ABOVE_WITH_INSTRUCTION,
            "<, " + CdmReportCalculator.SQL_MET_BELOW + ", " + CdmReportCalculator.SQL_MET_BELOW_WITH_INSTRUCTION})
    void shouldBindNumbersAndFullTimestamps_whenReadingsAreNumbers(String comparator, String all, String instructed) {
        latest("WT", FITS, ONLY_THE_SECOND_FITS);
        when(queries.runParameterizedNativeQuery(eq(all), eq(Map.of("dateEntered", ENTERED, "demographicNo", FITS,
                "measurementType", "WT", "guideline", new BigDecimal("9"))))).thenReturn(found("10"));
        when(queries.runParameterizedNativeQuery(eq(instructed), eq(Map.of("dateEntered", ENTERED, "demographicNo",
                ONLY_THE_SECOND_FITS, "measurementType", "WT", "measuringInstruction", INSTRUCTION, "guideline",
                new BigDecimal("9"))))).thenReturn(found("10"));

        assertThat(reports.metGuideline(row("WT", List.of(INSTRUCTION), new Guideline(comparator, " 9 "))))
                .containsExactly(new CdmReportShare(INSTRUCTION, 1, 2, false), new CdmReportShare("", 1, 2, false));

        verify(queries, times(4)).runParameterizedNativeQuery(anyString(), anyMap());
    }

    @Test
    void shouldAskForTheBounds_whenReadingsInTheRangeAreNumbers() {
        latest("WT", FITS, ONLY_THE_SECOND_FITS, NO_READING);
        when(measurements.findByDemoNoDateTypeMeasuringInstrAndDataField(FITS, ENTERED, "WT", INSTRUCTION, "9", "3"))
                .thenReturn(found("5"));
        when(measurements.findByDemoNoDateTypeAndDataField(any(), eq(ENTERED), eq("WT"), eq("9"), eq("3")))
                .thenAnswer(call -> call.<Integer>getArgument(0) == NO_READING ? List.of() : found("5"));

        assertThat(reports.inRange(row("WT", List.of(INSTRUCTION), new Range("3", "9"))))
                .containsExactly(new CdmReportShare(INSTRUCTION, 1, 3, false), new CdmReportShare("", 2, 3, false));
        verifyNoInteractions(queries);
    }

    /** One patient whose first value fits, one of whom only the second fits, and one without a value. */
    @Test
    void shouldCountOnlyTheFirstAnswer_whenSeveralWereEnteredAtTheSameTime() {
        threePatients("AACP", "Provided", "Reviewed");

        assertThat(reports.metGuideline(row("AACP", List.of(INSTRUCTION), new Guideline(">", "Provided"))))
                .containsExactly(new CdmReportShare(INSTRUCTION, 1, 3, true), new CdmReportShare("", 1, 3, true));
        assertThat(reports.inRange(row("AACP", List.of(INSTRUCTION), new Range("Provided", "Provided"))))
                .containsExactly(new CdmReportShare(INSTRUCTION, 1, 3, true), new CdmReportShare("", 1, 3, true));
    }

    @Test
    void shouldCountOnlyTheFirstBloodPressure_whenSeveralWereEnteredAtTheSameTime() {
        threePatients("BP", "150/95", "120/80");

        assertThat(reports.metGuideline(row("BP", List.of(INSTRUCTION), new Guideline(">", "140/90"))))
                .containsExactly(new CdmReportShare(INSTRUCTION, 1, 3, false), new CdmReportShare("", 1, 3, false));
        assertThat(reports.inRange(row("BP", List.of(INSTRUCTION), new Range("140/90", "160/100"))))
                .containsExactly(new CdmReportShare(INSTRUCTION, 1, 3, false), new CdmReportShare("", 1, 3, false));
    }

    /** One patient with an unreadable text does not take the numbers of all others away. */
    @Test
    void shouldCountTheOthers_whenABloodPressureIsUnreadable() {
        threePatients("BP", "150/95", "not taken");

        assertThat(reports.metGuideline(row("BP", List.of(INSTRUCTION), new Guideline(">", "140/90"))))
                .containsExactly(new CdmReportShare(INSTRUCTION, 1, 3, false), new CdmReportShare("", 1, 3, false));
        assertThat(reports.inRange(row("BP", List.of(INSTRUCTION), new Range("140/90", "160/100"))))
                .containsExactly(new CdmReportShare(INSTRUCTION, 1, 3, false), new CdmReportShare("", 1, 3, false));
    }

    @Test
    void shouldCompareTheTestsOfEachPatient_whenTheFrequencyIsAsked() {
        when(measurements.findByCreateDate(any(Date.class), any(Date.class))).thenReturn(List.of(1, 2, 3, 4));
        when(measurements.findByDemoNoTypeDateAndMeasuringInstruction(any(), any(), any(), eq("WT"), eq(INSTRUCTION)))
                .thenAnswer(call -> List.of(reading("1"), reading("2"), reading("3"), reading("4"))
                        .subList(0, call.<Integer>getArgument(0) - 1));

        var frequency = reports.frequency(row("WT", List.of(INSTRUCTION), new Frequency(2, 0, 2)));

        assertThat(frequency).containsExactly(new CdmTestFrequency(INSTRUCTION, 4, 1, 3, 2));
        assertThat(frequency.getFirst().percentage(3)).isEqualTo(75.0);
    }

    @Test
    void shouldGiveZeroPercent_whenThereIsNoPatient() {
        assertThat(new CdmReportShare("", 0, 0, false).percentage()).isZero();
        assertThat(new CdmTestFrequency("", 0, 0, 0, 0).percentage(0)).isZero();
        assertThat(new CdmReportShare("", 1, 3, false).percentage()).isEqualTo(33.0);
    }

    @Test
    void shouldFail_whenTheDatabaseFails() {
        when(measurements.findLastEntered(any(Date.class), any(Date.class), eq("AACP")))
                .thenThrow(new IllegalStateException("FAKE database fault"));
        var row = row("AACP", List.of(), new Range("No", "Yes"));

        assertThatThrownBy(() -> reports.inRange(row)).hasMessage("FAKE database fault");
    }

    private static <T> CdmReportRow<T> row(String type, List<String> instructions, T asked) {
        return new CdmReportRow<>(type, instructions, "2025-01-01", "2026-01-01", asked);
    }

    private static List<Object[]> found(String value) {
        return List.<Object[]>of(new Object[] {value});
    }

    private void latest(String type, Integer... patients) {
        List<Object[]> latest = java.util.Arrays.stream(patients)
                .map(patient -> new Object[] {patient, ENTERED}).toList();
        when(measurements.findLastEntered(any(Date.class), any(Date.class), eq(type), eq(INSTRUCTION)))
                .thenReturn(latest);
        when(measurements.findLastEntered(any(Date.class), any(Date.class), eq(type))).thenReturn(latest);
    }

    private void threePatients(String type, String fits, String doesNotFit) {
        latest(type, FITS, ONLY_THE_SECOND_FITS, NO_READING);
        Map<Integer, List<Measurement>> values = Map.of(FITS, List.of(reading(fits), reading(fits)),
                ONLY_THE_SECOND_FITS, List.of(reading(doesNotFit), reading(fits)), NO_READING, List.of());
        when(measurements.findByDemographicNoTypeAndDate(any(), eq(ENTERED), eq(type), eq(INSTRUCTION)))
                .thenAnswer(call -> values.get(call.<Integer>getArgument(0)));
        when(measurements.findByDemoNoDateAndType(any(), eq(ENTERED), eq(type)))
                .thenAnswer(call -> values.get(call.<Integer>getArgument(0)));
    }

    private static Measurement reading(String value) {
        Measurement reading = new Measurement();
        reading.setDataField(value);
        return reading;
    }
}
