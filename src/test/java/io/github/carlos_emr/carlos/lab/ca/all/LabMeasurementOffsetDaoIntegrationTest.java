/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.time.Instant;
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
