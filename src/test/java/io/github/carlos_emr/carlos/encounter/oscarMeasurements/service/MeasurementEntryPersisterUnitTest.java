/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2027 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementEntryPersister.Entry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementEntryPersister.Reading;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Unit tests for {@link MeasurementEntryPersister} transaction boundaries and rollback behavior. */
@Tag("unit")
@Tag("measurement")
class MeasurementEntryPersisterUnitTest extends CarlosUnitTestBase {

    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final CaseManagementManager notes = mock(CaseManagementManager.class);
    private final MeasurementEntryPersister persister = new MeasurementEntryPersister(transactions, measurements, notes);

    @Test
    void shouldRollBackTransaction_whenDraftWriterReportsLostLock() {
        Entry entry = new Entry("123", "999998",
                List.of(new Reading("WT", "70", "NA", "", new Date())), "WT 70\n", "open ", null);

        assertThatThrownBy(() -> persister.store(entry, text -> false, null, "127.0.0.1"))
                .isInstanceOf(NoteLockLostException.class);

        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isEqualTo(1);
        verifyNoInteractions(measurements, notes);
    }

    @Test
    void shouldRollBackTransaction_whenMeasurementPersistFails() {
        Entry entry = new Entry("123", "999998",
                List.of(new Reading("WT", "70", "NA", "", new Date())), "WT 70\n", null, null);
        doThrow(new IllegalStateException("persist failed")).when(measurements).persist(any());

        assertThatIllegalStateException().isThrownBy(() -> persister.store(entry, null, null, "127.0.0.1"));

        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isEqualTo(1);
        logActionMock.verifyNoInteractions();
    }
}
