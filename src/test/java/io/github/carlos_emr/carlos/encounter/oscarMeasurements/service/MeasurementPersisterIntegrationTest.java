/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

@Tag("integration")
@Tag("measurement")
class MeasurementPersisterIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 990042;

    private final LoggedInInfo user = new LoggedInInfo();
    @Autowired
    private MeasurementPersister persister;
    @Autowired
    private MeasurementDao measurements;

    @Test
    void shouldWriteAnAuditEntry_forEachReading() {
        List<Measurement> readings = List.of(reading(), reading());

        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            persister.add(user, readings);

            for (Measurement reading : readings) {
                audit.verify(() -> LogAction.addLogStrict(user, "add", "measurement", reading.getId().toString(),
                        String.valueOf(PATIENT), null));
            }
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldStoreNoReading_whenTheAuditEntryOfOneFails() {
        List<Measurement> readings = List.of(reading(), reading());

        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class, call -> {
            if (readings.getLast().getId() != null) {
                throw new IllegalStateException("FAKE failure of the audit log");
            }
            return null;
        })) {
            assertThatThrownBy(() -> persister.add(user, readings)).isInstanceOf(IllegalStateException.class);
        }

        assertThat(measurements.findByDemographicNo(PATIENT)).isEmpty();
    }

    private static Measurement reading() {
        Measurement reading = new Measurement();
        reading.setDemographicId(PATIENT);
        reading.setType("BP");
        reading.setDataField("120");
        reading.setProviderNo("999998");
        reading.setDateObserved(new Date());
        return reading;
    }
}
