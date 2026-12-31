/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The deletion of FAKE readings in the database. */
@Tag("integration")
@Tag("measurement")
@Transactional
class MeasurementHistoryPersisterIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 990041;

    @Autowired
    private MeasurementHistoryPersister persister;
    @Autowired
    private MeasurementDao readings;
    @Autowired
    private MeasurementsDeletedDao copies;
    @Autowired
    private PlatformTransactionManager transactions;

    @Test
    void shouldKeepACopy_ofEachReadingThatIsDeleted() {
        Measurement deleted = store(PATIENT, new Date());
        Measurement kept = store(PATIENT, new Date());

        assertThat(persister.delete(PATIENT, List.of(deleted.getId(), 2147483647))).containsExactly(deleted.getId());

        assertThat(readings.find((Object) deleted.getId())).isNull();
        assertThat(readings.find((Object) kept.getId())).isNotNull();
        assertThat(copiesOf(deleted)).singleElement().satisfies(copy -> {
            assertThat(copy.getDemographicNo()).isEqualTo(PATIENT);
            assertThat(copy.getDataField()).isEqualTo("120");
        });
    }

    @Test
    void shouldDeleteNothing_whenAReadingIsAnotherPatients() {
        Measurement own = store(PATIENT, new Date());
        Measurement other = store(PATIENT + 1, new Date());

        assertThatThrownBy(() -> persister.delete(PATIENT, List.of(own.getId(), other.getId())))
                .isInstanceOf(ResponseStatusException.class);

        assertThat(readings.find((Object) own.getId())).isNotNull();
        assertThat(copiesOf(own)).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldKeepAllReadings_whenOneOfThemCannotBeCopied() {
        TransactionTemplate committed = new TransactionTemplate(transactions);
        Measurement first = committed.execute(status -> store(PATIENT, new Date()));
        // The copy needs the date of the entry, so this one cannot be copied.
        Measurement second = committed.execute(status -> store(PATIENT, null));
        try {
            assertThatThrownBy(() -> persister.delete(PATIENT, List.of(first.getId(), second.getId())))
                    .isInstanceOf(RuntimeException.class);

            committed.executeWithoutResult(status -> {
                assertThat(readings.find((Object) first.getId())).isNotNull();
                assertThat(copiesOf(first)).isEmpty();
            });
        } finally {
            committed.executeWithoutResult(status -> List.of(first, second).forEach(reading -> readings.remove(reading.getId())));
        }
    }

    private List<MeasurementsDeleted> copiesOf(Measurement reading) {
        return copies.findAll(0, 1000).stream().filter(copy -> reading.getId().equals(copy.getOriginalId())).toList();
    }

    private Measurement store(int patient, Date entered) {
        Measurement reading = new Measurement();
        reading.setDemographicId(patient);
        reading.setType("BP");
        reading.setDataField("120");
        reading.setProviderNo("999998");
        reading.setDateObserved(new Date());
        reading.setCreateDate(entered);
        readings.persist(reading);
        return reading;
    }
}
