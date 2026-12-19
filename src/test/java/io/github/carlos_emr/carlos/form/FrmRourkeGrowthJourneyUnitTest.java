/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2009DAO;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2020Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Date;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("report")
class FrmRourkeGrowthJourneyUnitTest extends CarlosUnitTestBase {
    private MeasurementDao measures;
    private Rourke2009DAO historical;

    @BeforeEach
    void registerChart() {
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        measures = createAndRegisterMock(MeasurementDao.class);
        historical = createAndRegisterMock(Rourke2009DAO.class);
        var chart = new Demographic();
        chart.setDemographicNo(7);
        chart.setYearOfBirth("2020");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("15");
        when(charts.getDemographic(null, 7)).thenReturn(chart);
    }

    private static Measurement point(String date, String value) {
        var row = new Measurement();
        row.setDateObserved(Date.valueOf(date));
        row.setDataField(value);
        return row;
    }

    private FrmRecord recordFor(int edition) throws SQLException {
        return switch (edition) {
            case 2009 -> {
                when(historical.findGrowthMeasurements(7, 42)).thenReturn(Map.of("c_birthDate", "2020-01-15"));
                yield new FrmRourke2009Record();
            }
            case 2017 -> {
                var record = mock(FrmRourke2017Record.class, CALLS_REAL_METHODS);
                var fields = new Properties();
                fields.setProperty("c_birthDate", "15/01/2020");
                doReturn(fields).when(record).getFormRecord(null, 7, 42);
                yield record;
            }
            case 2020 -> {
                var row = new FormRourke2020();
                row.setC_birthDate(Date.valueOf("2020-01-15"));
                when(createAndRegisterMock(Rourke2020Dao.class).find(42)).thenReturn(row);
                yield new FrmRourke2020Record();
            }
            default -> throw new IllegalArgumentException("Unknown edition");
        };
    }

    @ParameterizedTest
    @ValueSource(ints = {2009, 2017, 2020})
    void plotsBothMeasurementSeriesOnTheirBirthdayPages(int edition) throws Exception {
        when(measures.findByType(7, "Ht")).thenReturn(List.of(point("2022-01-15", "88"),
                point("2022-01-16", "89"), point("2039-01-15", "177"), point("2039-01-16", "178")));
        when(measures.findByType(7, "Wt")).thenReturn(List.of(point("2022-01-15", "11"),
                point("2022-01-16", "12"), point("2039-01-15", "68"), point("2039-01-16", "69")));
        try (var forms = mockStatic(EctFormData.class)) {
            forms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", "formGrowth0_36"))
                    .thenReturn(new EctFormData.PatientForm[0]);
            var record = recordFor(edition);
            record.setGraphType("LENGTH");
            assertThat(record.getGraph(null, 7, 42)).containsEntry("__startDate", "15/01/2022")
                    .containsEntry("xVal_0_1_0", "15/01/2022").containsEntry("yVal_0_1_0", "88")
                    .containsEntry("xVal_1_1_1", "16/01/2022").containsEntry("yVal_1_1_1", "89")
                    .containsEntry("xVal_2_1_1", "15/01/2039").containsEntry("yVal_2_1_1", "177")
                    .containsEntry("xVal_3_0_0", "15/01/2022").containsEntry("yVal_3_0_0", "11")
                    .containsEntry("xVal_4_0_1", "16/01/2022").containsEntry("yVal_4_0_1", "12")
                    .containsEntry("xVal_5_0_1", "15/01/2039").containsEntry("yVal_5_0_1", "68")
                    .doesNotContainValue("16/01/2039");
        }
    }

    @Test
    void combinesRequestedRevisionWithPriorGrowthRecordAndPairedMeasurements() throws Exception {
        when(historical.findGrowthMeasurements(7, 42)).thenReturn(Map.of("c_birthDate", "2019-01-15",
                "p4_date48m", "2023-01-15", "p4_wt48m", "20", "p4_ht48m", "108"));
        var ht = point("2020-01-15", "72");
        ht.setDateObserved(null);
        ht.setCreateDate(Date.valueOf("2020-01-15"));
        when(measures.findByType(7, "Ht")).thenReturn(List.of(ht, point("2022-01-15", "93")));
        when(measures.findByType(7, "Wt")).thenReturn(List.of(point("2020-01-15", "10"), point("2022-01-15", "14")));
        var previous = new Properties();
        previous.setProperty("date_1", "2019/09/21");
        previous.setProperty("length_1", "69");
        previous.setProperty("weight_1", "8.2");
        previous.setProperty("headCirc_1", "43");
        var prior = mock(FrmRecord.class);
        when(prior.getFormRecord(null, 7, 20)).thenReturn(previous);
        try (var forms = mockStatic(EctFormData.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (instance, context) -> when(instance.factory("Growth0_36")).thenReturn(prior))) {
            forms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", "formGrowth0_36"))
                    .thenReturn(new EctFormData.PatientForm[]{
                            new EctFormData.PatientForm("formGrowth0_36", "Growth0_36", 20, 7)});
            var record = new FrmRourke2009Record();
            record.setGraphType("LENGTH");
            assertThat(record.getGraph(null, 7, 42))
                    .containsEntry("p4_date48m", "15/01/2023").containsEntry("p4_wt48m", "20")
                    .containsEntry("p4_ht48m", "108").containsEntry("c_birthDate", "15/01/2019")
                    .containsEntry("__startDate", "15/01/2021")
                    .containsEntry("xVal_0_1_0", "15/01/2020").containsEntry("yVal_0_1_0", "72")
                    .containsEntry("xVal_1_1_1", "15/01/2022").containsEntry("yVal_1_1_1", "93")
                    .containsEntry("xVal_2_0_0", "15/01/2020").containsEntry("yVal_2_0_0", "10")
                    .containsEntry("xVal_3_0_1", "15/01/2022").containsEntry("yVal_3_0_1", "14")
                    .containsEntry("date_1", "21/09/2019").containsEntry("length_1", "69")
                    .containsEntry("weight_1", "8.2").containsEntry("headCirc_1", "43");
            record.setGraphType("HEAD_CIRC");
            assertThat(record.getGraph(null, 7, 42))
                    .containsEntry("xVal_0_1_0", "72").containsEntry("yVal_0_1_0", "10")
                    .containsEntry("xVal_1_1_1", "93").containsEntry("yVal_1_1_1", "14");
        }
    }

    @Test
    void fallsBackOnlyForMissingBirthAndRejectsInvalidInput() {
        when(historical.findGrowthMeasurements(7, 43)).thenReturn(Map.of("p4_date48m", "2023-02-29"));
        when(historical.findGrowthMeasurements(7, 44)).thenReturn(Map.of());
        var record = new FrmRourke2009Record();
        record.setGraphType("LENGTH");
        assertThat(record.getGraph(null, 7, 0)).isEmpty();
        assertThatThrownBy(() -> record.getGraph(null, 7, 43)).isInstanceOf(IllegalStateException.class);
        try (var forms = mockStatic(EctFormData.class)) {
            forms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", "formGrowth0_36"))
                    .thenReturn(new EctFormData.PatientForm[0]);
            assertThat(record.getGraph(null, 7, 44)).containsEntry("c_birthDate", "15/01/2020")
                    .containsEntry("__startDate", "15/01/2022");
        }
        record.setGraphType("UNSUPPORTED");
        assertThatThrownBy(() -> record.getGraph(null, 7, 42)).isInstanceOf(IllegalArgumentException.class);
    }
}
