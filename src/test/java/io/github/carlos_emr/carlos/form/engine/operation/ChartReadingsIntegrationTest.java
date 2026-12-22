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
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Readings in a real chart: the day that a clinician has chosen, the moment of a reading, and the letters of its type. Every
 * test runs in memory, and also in MariaDB when {@link ChartLoadersIntegrationTest#PROPERTY} names a database. Nothing is
 * committed there.
 */
@DisplayName("Readings in the chart")
@Tag("integration")
class ChartReadingsIntegrationTest {
    private static final String WEIGHT = "FAKEWT";
    private static final String HEIGHT = "FAKEHT";
    private static final LocalDate VISIT = LocalDate.of(2026, 1, 15);

    private final OperationFixture fixture = new OperationFixture();

    /** The operations with the manager and the DAOs that the application uses. */
    private final class Clinic implements AutoCloseable {
        final MappedChart chart;
        final MeasurementDao readings;
        final FormOperation append;
        final FormOperation history;

        Clinic(boolean isServer) throws Exception {
            var mapped = new Class<?>[] {Measurement.class, MeasurementsExt.class, MeasurementsDeleted.class, MeasurementType.class, Validations.class};
            chart = isServer ? new MappedChart(mapped) : MappedChart.inMemory(UUID.randomUUID().toString(), mapped);
            readings = chart.connect(new MeasurementDaoImpl());
            var details = chart.connect(new MeasurementsExtDaoImpl());
            var manager = new MeasurementManagerImpl();
            ReflectionTestUtils.setField(manager, "securityInfoManager", fixture.security);
            ReflectionTestUtils.setField(manager, "measurementDao", readings);
            ReflectionTestUtils.setField(manager, "measurementsExtDao", details);
            var types = chart.connect(new MeasurementTypeDaoImpl(null));
            var rules = new MeasurementRules(types, chart.connect(new ValidationsDaoImpl()), () -> { });
            var patients = mock(DemographicDao.class);
            when(patients.getDemographicById(OperationFixture.PATIENT)).thenReturn(born(LocalDate.of(2025, 6, 1)));
            append = new MeasurementAppendOperation(fixture.security, manager, readings, types, rules, new ChartDetailLoader(chart.sql.getDataSource()), patients);
            history = new MeasurementHistoryOperation(fixture.security, manager, details);
        }

        OperationResult save(LocalDate day) throws Exception {
            return fixture.write(append, Map.of("type", WEIGHT, "instruction", "in kg", "value", "7.5", "date", day));
        }

        List<Measurement> stored(String type) {
            chart.entities.flush();
            chart.entities.clear();
            return readings.findByType(OperationFixture.PATIENT, type);
        }

        void reading(String type, String value, LocalDateTime observed) {
            var reading = new Measurement();
            reading.setType(type);
            reading.setDataField(value);
            reading.setMeasuringInstruction("");
            reading.setComments("");
            reading.setProviderNo(OperationFixture.USER);
            reading.setDemographicId(OperationFixture.PATIENT);
            reading.setAppointmentNo(0);
            reading.setDateObserved(Date.from(observed.atZone(ZoneId.systemDefault()).toInstant()));
            chart.entities.persist(reading);
        }

        List<Map<String, Object>> read(String... types) throws Exception {
            chart.entities.flush();
            chart.entities.clear();
            return history.execute(fixture.reading(), Map.of("types", List.of(types), "instructions", List.of(types).stream().map(_ -> "").toList(), "order", "oldest")).rows();
        }

        @Override
        public void close() throws Exception {
            chart.close();
        }
    }

    private static Demographic born(LocalDate day) {
        var patient = new Demographic();
        patient.setYearOfBirth(Integer.toString(day.getYear()));
        patient.setMonthOfBirth("%02d".formatted(day.getMonthValue()));
        patient.setDateOfBirth("%02d".formatted(day.getDayOfMonth()));
        return patient;
    }

    /** Whether the test runs in MariaDB. */
    private static List<Boolean> databases() {
        return System.getProperty(ChartLoadersIntegrationTest.PROPERTY, "").startsWith("jdbc:mariadb:") ? List.of(false, true) : List.of(false);
    }

    private static void addWeight(MappedChart chart) {
        var rule = new Validations();
        rule.setName("FAKE any number");
        rule.setNumeric(true);
        chart.entities.persist(rule);
        var type = new MeasurementType();
        type.setType(WEIGHT);
        type.setTypeDisplayName("FAKE weight");
        type.setTypeDescription("FAKE weight");
        type.setMeasuringInstruction("in kg");
        type.setValidation(rule.getId().toString());
        chart.entities.persist(type);
    }

    @ParameterizedTest
    @MethodSource("databases")
    void shouldKeepTheChosenDay_besideTheTimeOfEntry(boolean isServer) throws Exception {
        try (var clinic = new Clinic(isServer); var audit = mockStatic(LogAction.class)) {
            addWeight(clinic.chart);
            var before = new Date().toInstant().truncatedTo(ChronoUnit.SECONDS);
            assertThat(clinic.save(VISIT).rows()).hasSize(1);

            assertThat(clinic.stored(WEIGHT)).singleElement().satisfies(reading -> {
                assertThat(reading.getDateObserved().getTime()).isEqualTo(Row.stored(VISIT).getTime());
                assertThat(reading.getCreateDate().getTime()).isBetween(before.toEpochMilli(), System.currentTimeMillis());
            });
            assertThatThrownBy(() -> clinic.save(OperationFixture.TODAY.plusDays(1))).isInstanceOf(OperationFailure.class).hasMessageStartingWith("FAKE weight has a date in the future.");
            assertThatThrownBy(() -> clinic.save(LocalDate.of(2025, 5, 31))).isInstanceOf(OperationFailure.class).hasMessageStartingWith("FAKE weight has a date before the birth");
            assertThat(clinic.stored(WEIGHT)).as("nothing else was added").hasSize(1);
            assertThat(clinic.save(OperationFixture.TODAY).rows()).hasSize(1);
            assertThat(clinic.save(LocalDate.of(2025, 6, 1)).rows()).hasSize(1);
            assertThat(clinic.stored(WEIGHT)).hasSize(3);
        }
    }

    /** The forms before draw a point only for a height and a weight that the chart has at exactly the same moment. */
    @ParameterizedTest
    @MethodSource("databases")
    void shouldPairTheSameReadings_asTheFormsBefore(boolean isServer) throws Exception {
        try (var clinic = new Clinic(isServer); var audit = mockStatic(LogAction.class)) {
            clinic.reading(HEIGHT, "75", VISIT.atTime(9, 0, 5));
            clinic.reading(WEIGHT, "9.0", VISIT.atTime(9, 0, 5));
            clinic.reading(WEIGHT, "9.4", VISIT.atTime(14, 0));
            clinic.reading(HEIGHT, "80", VISIT.plusDays(20).atStartOfDay());
            clinic.reading(WEIGHT, "10.1", VISIT.plusDays(20).atTime(10, 30));
            clinic.reading(HEIGHT, "82", VISIT.plusDays(40).atStartOfDay());
            clinic.reading(WEIGHT, "10.6", VISIT.plusDays(40).atStartOfDay());

            var before = new ArrayList<String>();
            for (var height : clinic.stored(HEIGHT)) {
                for (var weight : clinic.readings.findByType(OperationFixture.PATIENT, WEIGHT)) {
                    if (height.getDateObserved().compareTo(weight.getDateObserved()) == 0) before.add(height.getDataField() + "/" + weight.getDataField());
                }
            }
            var rows = clinic.read(HEIGHT, WEIGHT);
            var now = new ArrayList<String>();
            for (var height : rows) {
                for (var weight : rows) {
                    if (height.get("type").equals(HEIGHT) && weight.get("type").equals(WEIGHT) && height.get("date").equals(weight.get("date")) && height.get("time").equals(weight.get("time"))) {
                        now.add(height.get("value") + "/" + weight.get("value"));
                    }
                }
            }
            assertThat(now).containsExactlyInAnyOrder("75/9.0", "82/10.6").containsExactlyInAnyOrderElementsOf(before);
            assertThat(rows).extracting(row -> row.get("time")).containsExactly("09:00:05", "09:00:05", "14:00:00", "00:00:00", "10:30:00", "00:00:00", "00:00:00");
        }
    }

    /** The forms before ask the database, which decides about the letters. In memory it tells them apart, in a clinic not. */
    @ParameterizedTest
    @MethodSource("databases")
    void shouldFindTheSameReadings_asTheFormsBefore(boolean isServer) throws Exception {
        try (var clinic = new Clinic(isServer); var audit = mockStatic(LogAction.class)) {
            for (var type : List.of("FAKEHT", "FakeHt", "fakeht", "Fak\u00e9Ht ", "FAKEHT2")) clinic.reading(type, type.strip(), VISIT.atStartOfDay());

            var before = clinic.stored("FakeHt").stream().map(Measurement::getDataField).toList();

            assertThat(before).hasSize(isServer ? 4 : 1);
            assertThat(clinic.read("FakeHt")).extracting(row -> row.get("value")).containsExactlyInAnyOrderElementsOf(before);
            assertThat(clinic.read("FakeHt")).allMatch(row -> row.get("type").equals("FakeHt"));
        }
    }
}
