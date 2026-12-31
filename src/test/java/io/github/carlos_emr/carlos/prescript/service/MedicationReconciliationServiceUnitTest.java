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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.Date;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

@Tag("unit")
@Tag("prescript")
class MedicationReconciliationServiceUnitTest {

    @Test
    void shouldStoreAMeasurementOfTheSignedInProvider_forACompletedReconciliation() {
        MeasurementManager measurements = mock(MeasurementManager.class);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        Date before = new Date();

        new MedicationReconciliationService(measurements).recordCompletion(user, 42);

        ArgumentCaptor<Measurement> stored = ArgumentCaptor.forClass(Measurement.class);
        verify(measurements).addMeasurement(eq(user), stored.capture());
        Measurement completed = stored.getValue();
        assertThat(completed.getDemographicId()).isEqualTo(42);
        assertThat(completed.getProviderNo()).isEqualTo("999998");
        assertThat(completed.getType()).isEqualTo("medr");
        assertThat(completed.getDataField()).isEqualTo("Yes");
        assertThat(completed.getMeasuringInstruction()).isEmpty();
        assertThat(completed.getComments()).isEmpty();
        assertThat(completed.getAppointmentNo()).isZero();
        assertThat(completed.getDateObserved()).isBetween(before, new Date(), true, true);
        assertThat(completed.getCreateDate()).isEqualTo(completed.getDateObserved());
    }
}
