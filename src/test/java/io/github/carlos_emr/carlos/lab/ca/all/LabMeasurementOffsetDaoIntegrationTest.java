/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Exercise the same filing and chart read in the H2 and native MariaDB DAO suites. */
@Tag("integration")
@Tag("lab")
@Isolated("Temporarily sets the default time zone for the repeated-hour filing test")
class LabMeasurementOffsetDaoIntegrationTest extends LabMeasurementFilingTestBase {
    private static final int PATIENT = 90_021;

    @Autowired
    private LabMeasurementFilingService filingService;
    @Autowired
    private MeasurementDao measurementDao;
    @Autowired
    private MeasurementsExtDao measurementsExtDao;

    @Override
    protected int fixturePatient() {
        return PATIENT;
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALPHA", "CDL"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldRankBeforePaging_whenTheLaterCollectionHasAnEarlierWallTime(String feed) {
        TimeZone previous = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
            String accession = "ACC-INT-ORDER";
            String lab = String.valueOf(storedReport(accession));
            MessageHandler report = Factory.getHandler(feed, String.join("\r",
                    "MSH|^~\\&|SYNTHETIC|LAB|CARLOS|TEST|20261101120000||ORU^R01|TIMES-4|P|2.3",
                    "PID|1|9999999999|9999999999||FAKE^RESULT||19800102|F",
                    "OBR|1|TEST1|ACC-INT-ORDER|CHEM^Synthetic panel|||20261101055000+0000",
                    "OBX|1|NM|QDST^Potassium||4.2|mmol/L|3.5-5.0|N|||F",
                    "OBR|2|TEST2|ACC-INT-ORDER|CHEM^Synthetic panel|||20261101061000+0000",
                    "OBX|1|NM|QDST^Potassium||4.4|mmol/L|3.5-5.0|N|||F") + "\r");
            assertThat(report.getTimeStamp(0, 0)).isEqualTo("2026-11-01 01:50:00");
            assertThat(report.getTimeStamp(1, 0)).isEqualTo("2026-11-01 01:10:00");

            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                // Roll back the synthetic catalogue entry and the readings together.
                registerPotassiumType();
                var results = Hl7textResultsData.buildFiledMeasurements(report, lab, String.valueOf(PATIENT));
                filingService.file(new LabMeasurementFilingDto(lab, PATIENT, false, accession, null, results));
                entityManager.flush();
                entityManager.clear();

                var latest = measurementDao.findLatestByDemographicId(PATIENT);
                assertThat(latest).containsKey("QDST");
                assertReading(latest.get("QDST"), "4.4", "2026-11-01T06:10:00Z");
                entityManager.clear();
                assertThat(measurementDao.findHistoryPage(PATIENT, "QDST", 0, 1)).singleElement()
                        .satisfies(row -> assertReading(row, "4.4", "2026-11-01T06:10:00Z"));
                entityManager.clear();
                assertThat(measurementDao.findHistoryPage(PATIENT, "QDST", 1, 1)).singleElement()
                        .satisfies(row -> assertReading(row, "4.2", "2026-11-01T05:50:00Z"));
                // Keep untagged readings inside and just outside the overlap, including a page
                // that starts before the clock change and ends in the middle of the interval.
                storeControl("4.6", "2026-11-01T07:00:00Z");
                storeControl("4.0", "2026-11-01T05:00:00Z");
                entityManager.flush();
                entityManager.clear();
                assertThat(measurementDao.findHistoryPage(PATIENT, "QDST", 0, 2))
                        .extracting(Measurement::getDataField).containsExactly("4.6", "4.4");
                assertThat(measurementDao.findHistoryPage(PATIENT, "QDST", 0, 4))
                        .extracting(Measurement::getDataField).containsExactlyInAnyOrder("4.6", "4.4", "4.2", "4.0");
                assertReading(measurementDao.findLatestByDemographicId(PATIENT).get("QDST"),
                        "4.6", "2026-11-01T07:00:00Z");
                status.setRollbackOnly();
            });
        } finally {
            TimeZone.setDefault(previous);
        }
    }

    private void storeControl(String value, String instant) {
        var row = new Measurement();
        row.setDemographicId(PATIENT);
        row.setType("QDST");
        row.setDataField(value);
        row.setProviderNo("999998");
        row.setDateObserved(Date.from(Instant.parse(instant)));
        entityManager.persist(row);
    }

    private void registerPotassiumType() {
        MeasurementType type = new MeasurementType();
        type.setType("QDST");
        type.setTypeDisplayName("Potassium");
        type.setTypeDescription("Synthetic potassium");
        type.setMeasuringInstruction("Lab");
        type.setValidation("1");
        entityManager.persist(type);

        MeasurementMap mapping = new MeasurementMap();
        mapping.setLabType("FLOWSHEET");
        mapping.setIdentCode("QDST");
        mapping.setName("Potassium");
        mapping.setLoincCode("FAKE-DST");
        entityManager.persist(mapping);
    }

    private static void assertReading(Measurement reading, String value, String instant) {
        assertThat(reading.getDataField()).isEqualTo(value);
        assertThat(reading.getDateObserved().toInstant()).isEqualTo(Instant.parse(instant));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALPHA", "CDL"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldReloadBothCollectionInstants_whenTheSameLocalHourOccursTwice(String feed) {
        TimeZone previous = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
            String accession = "ACC-INT-OVERLAP";
            String lab = String.valueOf(storedReport(accession));
            MessageHandler report = Factory.getHandler(feed, String.join("\r",
                    "MSH|^~\\&|SYNTHETIC|LAB|CARLOS|TEST|20261101120000||ORU^R01|TIMES-3|P|2.3",
                    "PID|1|9999999999|9999999999||FAKE^RESULT||19800102|F",
                    "OBR|1|TEST1|ACC-INT-OVERLAP|CHEM^Synthetic panel|||20261101053000+0000",
                    "OBX|1|NM|K^Potassium||4.2|mmol/L|3.5-5.0|N|||F",
                    "OBR|2|TEST2|ACC-INT-OVERLAP|CHEM^Synthetic panel|||20261101063000+0000",
                    "OBX|1|NM|K^Potassium||4.4|mmol/L|3.5-5.0|N|||F") + "\r");
            var results = Hl7textResultsData.buildFiledMeasurements(report, lab, String.valueOf(PATIENT));
            filingService.file(new LabMeasurementFilingDto(lab, PATIENT, false, accession, null, results));

            var manager = new MeasurementManagerImpl();
            applicationContext.getAutowireCapableBeanFactory().autowireBean(manager);
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                var ids = measurementDao.findByValue("lab_no", lab).stream()
                        .collect(Collectors.toMap(Measurement::getDataField, Measurement::getId));
                assertThat(ids).containsOnlyKeys("4.2", "4.4");
                // A connection pool opened before this test can retain UTC. Only an ambiguous
                // database wall time needs an offset. Check the reloaded instants in either case.
                var zone = measurementDao.getDatabaseTimeZone().toZoneId();
                var expected = Map.of(ids.get("4.2"), Instant.parse("2026-11-01T05:30:00Z"),
                        ids.get("4.4"), Instant.parse("2026-11-01T06:30:00Z"));
                var offsets = measurementsExtDao.findByMeasurementIdsAndKey(List.copyOf(ids.values()), "carlos.obsOffset");
                var saved = offsets.stream().collect(Collectors.toMap(MeasurementsExt::getMeasurementId, MeasurementsExt::getVal));
                expected.forEach((id, instant) -> {
                    var local = instant.atZone(zone);
                    if (zone.getRules().getValidOffsets(local.toLocalDateTime()).size() == 2) {
                        assertThat(saved).containsEntry(id, local.getOffset().getId());
                    } else {
                        assertThat(saved).doesNotContainKey(id);
                    }
                });

                entityManager.clear();
                try (var audit = mockStatic(LogAction.class)) {
                    var caller = new LoggedInInfo();
                    expected.forEach((id, instant) ->
                            assertThat(manager.getMeasurement(caller, id).getDateObserved().toInstant()).isEqualTo(instant));
                }
            });
        } finally {
            TimeZone.setDefault(previous);
        }
    }
}
