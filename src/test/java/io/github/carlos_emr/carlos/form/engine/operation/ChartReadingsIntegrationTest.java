/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertRefused;
import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.said;
import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.told;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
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
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.Session;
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
    private static final String RESULT = "FAKELDL";
    private static final LocalDate VISIT = LocalDate.of(2026, 1, 15);

    private final OperationFixture fixture = new OperationFixture();

    /** The operations with the manager and the DAOs that the application uses. */
    private final class Clinic implements AutoCloseable {
        final MappedChart chart;
        final MeasurementDao readings;
        final FormOperation append;
        final FormOperation history;
        final FormOperation latest;

        Clinic(boolean isServer) throws Exception {
            var mapped = new Class<?>[] {Measurement.class, MeasurementsExt.class, MeasurementsDeleted.class, MeasurementType.class, Validations.class};
            chart = isServer ? new MappedChart(mapped) : MappedChart.inMemory(UUID.randomUUID().toString(), mapped);
            if (!isServer) chart.sql.execute("CREATE TABLE hl7TextMessage (lab_id INT AUTO_INCREMENT PRIMARY KEY, message TEXT, type VARCHAR(100), serviceName VARCHAR(100), created TIMESTAMP)");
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
            append = new MeasurementAppendOperation(fixture.security, manager, readings, types, rules, new ChartDetailLoader(OperationFixture.queries(chart.entities)), patients);
            history = new MeasurementHistoryOperation(fixture.security, manager, details, new ReportedLabResults(OperationFixture.queries(chart.entities)));
            latest = new MeasurementLatestOperation(fixture.security, manager, details, new ReportedLabResults(OperationFixture.queries(chart.entities)));
        }

        OperationResult save(LocalDate day) throws Exception {
            return fixture.write(append, Map.of("type", WEIGHT, "instruction", "in kg", "value", "7.5", "date", day));
        }

        List<Measurement> stored(String type) {
            chart.entities.flush();
            chart.entities.clear();
            return readings.findByType(OperationFixture.PATIENT, type);
        }

        Measurement reading(String type, String value, LocalDateTime observed) {
            var reading = new Measurement();
            reading.setType(type);
            reading.setDataField(value);
            reading.setMeasuringInstruction("");
            reading.setComments("");
            reading.setProviderNo(OperationFixture.USER);
            reading.setDemographicId(OperationFixture.PATIENT);
            reading.setAppointmentNo(0);
            reading.setDateObserved(observed == null ? null : Date.from(observed.atZone(ZoneId.systemDefault()).toInstant()));
            chart.entities.persist(reading);
            return reading;
        }

        /** Stores a report with the time at which its laboratory sent it, and returns its number. */
        int report(String sent) {
            var message = "MSH|^~\\&|FAKE|LAB|||" + sent + "||ORU^R01|1|P|2.3\rPID|1\r" + "OBX|1|ED|FAKE||x".repeat(400);
            chart.sql.update("INSERT INTO hl7TextMessage (message, type, serviceName, created) VALUES (?, 'FAKE', 'FAKE', NOW())", Base64.getEncoder().encodeToString(message.getBytes(StandardCharsets.UTF_8)));
            return chart.sql.queryForObject("SELECT MAX(lab_id) FROM hl7TextMessage", Integer.class);
        }

        /** As the filing of a report leaves it. */
        void result(String value, LocalDateTime observed, String status, int report) {
            var reading = reading(RESULT, value, observed);
            Map.of("lab_no", Integer.toString(report), "olis_status", status, "unit", "mmol/L").forEach((name, text) -> {
                var detail = new MeasurementsExt(reading.getId());
                detail.setKeyVal(name);
                detail.setVal(text);
                chart.entities.persist(detail);
            });
        }

        OperationResult latest() throws Exception {
            chart.entities.flush();
            chart.entities.clear();
            return latest.execute(fixture.reading(), Map.of("types", List.of(RESULT), "instructions", List.of("")));
        }

        /** Statements that one read of the history needs. */
        long statements() throws Exception {
            chart.entities.flush();
            var statistics = chart.entities.unwrap(Session.class).getSessionFactory().getStatistics();
            statistics.setStatisticsEnabled(true);
            statistics.clear();
            assertThat(read(RESULT)).allMatch(row -> row.get("unit").equals("mmol/L") && row.get("status").equals("final"));
            return statistics.getPrepareStatementCount();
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
            assertRefused(() -> clinic.save(OperationFixture.TODAY.plusDays(1)), "measurementFuture", "FAKE weight");
            assertRefused(() -> clinic.save(LocalDate.of(2025, 5, 31)), "measurementBeforeBirth", "FAKE weight");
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

    /** As CARLOS files a report whose time nobody can read: under the moment of its arrival. */
    @ParameterizedTest
    @MethodSource("databases")
    void shouldNotOfferAResult_whenItsReportHasNoTime(boolean isServer) throws Exception {
        try (var clinic = new Clinic(isServer); var audit = mockStatic(LogAction.class)) {
            clinic.result("6.8", VISIT.atTime(9, 31), "F", clinic.report("20260115090000"));
            var reading = clinic.stored(RESULT).getFirst();
            var time = new MeasurementsExt(reading.getId());
            time.setKeyVal("datetime");
            time.setVal("unknown");
            clinic.chart.entities.persist(time);

            assertThat(clinic.latest().rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("reading", "6.8 mmol/L").doesNotContainKeys("value", "date", "time"));
            assertThat(told(clinic.latest())).startsWith("FAKELDL 6.8 mmol/L: This result is not offered, because the report that arrived on ").endsWith(" has no readable date for it.");
        }
    }

    /** Reports that CARLOS did not recognise as versions of one, so that all results are in the chart. */
    @ParameterizedTest
    @MethodSource("databases")
    @DisplayName("COR-199: should let the last word of the laboratory count, in the order in which it sent its reports")
    void shouldFollowTheOrderOfTheReports_whenAResultIsCorrectedOrTakenBack(boolean isServer) throws Exception {
        try (var clinic = new Clinic(isServer); var audit = mockStatic(LogAction.class)) {
            var time = VISIT.atTime(8, 0);
            clinic.result("3.0", VISIT.minusDays(9).atTime(8, 0), "F", clinic.report("20260107090000"));
            clinic.result("4.1", time, "F", clinic.report("202601160900"));
            assertThat(clinic.latest().rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("value", "4.1").containsEntry("status", "final"));

            clinic.result("4.1", time, "W", clinic.report("20260118090000-0500"));
            assertThat(clinic.latest()).satisfies(newest -> {
                assertThat(newest.rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("value", "3.0"));
                assertThat(told(newest)).isEqualTo("FAKELDL 3.0 mmol/L from 2026-01-06: Also in the chart, but not offered: a result from 2026-01-15 (the laboratory marked it as \"wrong\"),"
                        + " 4.1 mmol/L from 2026-01-15 (the laboratory later marked it as \"wrong\").");
            });
            assertThat(clinic.read(RESULT)).extracting(row -> row.get("value"), row -> row.get("reading"), row -> row.get("status"), row -> said(row.get("remark"))).containsExactly(
                    tuple("3.0", "3.0 mmol/L", "final", null),
                    tuple(null, "4.1 mmol/L", "final", "This result is not offered, because the laboratory later marked it as \"wrong\"."),
                    tuple(null, "4.1 mmol/L", "withdrawn", "This result is not offered, because the laboratory marked it as \"wrong\"."));

            clinic.result("2.9", time, "C", clinic.report("20260120090000"));
            clinic.result("4.1", time, "F", clinic.report("20260116090500"));
            assertThat(clinic.latest().rows()).as("an older report arrived last").singleElement().satisfies(row -> assertThat(row).containsEntry("value", "2.9").containsEntry("status", "corrected"));

            clinic.result("clotted", time, "X", clinic.report("20260122090000"));
            assertThat(clinic.latest().rows()).as("taken back once more").singleElement().satisfies(row -> assertThat(row).containsEntry("value", "3.0"));
            clinic.result("3.3", time, "C", clinic.report("20260123090000"));
            clinic.result("3.1", time, "P", clinic.report("20260124090000"));
            assertThat(clinic.latest().rows()).as("a preliminary one gives way").singleElement().satisfies(row -> assertThat(row).containsEntry("value", "3.3"));

            clinic.result("2.7", time, "C", clinic.report("20260125"));
            assertThat(clinic.latest().rows()).as("a day alone does not tell the order").singleElement().satisfies(row -> assertThat(row).containsEntry("value", "3.0"));
        }
    }

    @ParameterizedTest
    @MethodSource("databases")
    void shouldListReadingsLast_whenTheChartHasNoDateForThem(boolean isServer) throws Exception {
        try (var clinic = new Clinic(isServer); var audit = mockStatic(LogAction.class)) {
            clinic.reading(WEIGHT, "9", null);
            clinic.reading(WEIGHT, "8", VISIT.atStartOfDay());
            var zero = clinic.reading(WEIGHT, "10", null);
            clinic.chart.entities.flush();
            if (isServer) clinic.chart.sql.update("UPDATE measurements SET dateObserved = '0000-00-00 00:00:00' WHERE id = ?", zero.getId());

            assertThat(clinic.read(WEIGHT)).extracting(row -> row.get("value"), row -> row.get("date"), row -> row.get("time"))
                    .containsExactlyInAnyOrder(tuple("8", VISIT, "00:00:00"), tuple("9", null, null), tuple("10", null, null)).first().isEqualTo(tuple("8", VISIT, "00:00:00"));
        }
    }

    @ParameterizedTest
    @MethodSource("databases")
    @DisplayName("should read what the laboratory says with the same number of statements, however many results there are")
    void shouldReadDetailsTogether_whateverTheNumberOfResults(boolean isServer) throws Exception {
        try (var clinic = new Clinic(isServer); var audit = mockStatic(LogAction.class)) {
            for (int i = 0; i < 3; i++) clinic.result("4." + i, VISIT.minusDays(i).atStartOfDay(), "F", 7000 + i);
            long few = clinic.statements();
            for (int i = 3; i < 60; i++) clinic.result("4", VISIT.minusDays(i).atStartOfDay(), "F", 7000 + i);

            assertThat(clinic.statements()).isEqualTo(few).isLessThanOrEqualTo(4);
            if (!isServer) return;
            // Without other patients the server would rather read the whole table.
            clinic.chart.sql.update("INSERT INTO measurementsExt (measurement_id, keyval, val) SELECT 900000000 + seq, 'olis_status', 'F' FROM seq_1_to_20000");
            var ids = clinic.stored(RESULT).stream().map(reading -> reading.getId().toString()).collect(Collectors.joining(","));
            assertThat(clinic.chart.sql.queryForList("EXPLAIN SELECT * FROM measurementsExt WHERE measurement_id IN (" + ids + ")")).singleElement()
                    .satisfies(plan -> assertThat(plan.get("key")).as("index").isNotNull()).satisfies(plan -> assertThat(Integer.parseInt(plan.get("rows").toString())).isLessThan(2000));
        }
    }
}
