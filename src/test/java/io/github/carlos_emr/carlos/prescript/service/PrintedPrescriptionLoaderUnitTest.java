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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** Loading a saved prescription as it is printed. */
@Tag("unit")
@Tag("prescription")
@DisplayName("Loading a printed prescription")
class PrintedPrescriptionLoaderUnitTest extends CarlosUnitTestBase {

    private PrescriptionDao dao;
    private PrintedPrescriptionLoader loader;

    @BeforeEach
    void setUp() {
        dao = createAndRegisterMock(PrescriptionDao.class);
        loader = new PrintedPrescriptionLoader(dao);
    }

    @Test
    void shouldFindNothing_andNotReadTheDrugsOfAnotherPatient() {
        Prescription foreign = prescription(43);
        foreign.setComments("private foreign notes");
        when(dao.find(7)).thenReturn(foreign);
        when(dao.find(9)).thenReturn(new Prescription());

        try (MockedConstruction<RxPrescriptionData> drugs = mockConstruction(RxPrescriptionData.class)) {
            assertThat(loader.load(42, 7)).isEmpty();
            assertThat(loader.load(42, 8)).isEmpty();
            assertThat(loader.load(42, 9)).isEmpty();
            assertThat(drugs.constructed()).isEmpty();
        }
    }

    @Test
    void shouldFindEveryLineAndTheNotes_eachTimeInItsOwnObject() {
        Prescription stored = prescription(42);
        stored.setProviderNo("doctor");
        stored.setComments("saved notes");
        when(dao.find(7)).thenReturn(stored);
        RxPrescriptionData.Prescription first = mock(RxPrescriptionData.Prescription.class);
        RxPrescriptionData.Prescription second = mock(RxPrescriptionData.Prescription.class);

        try (MockedConstruction<RxPrescriptionData> _ = mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getPrescriptionsByScriptNo(7, 42)).thenReturn(List.of(first, second)))) {
            RxPreviewSnapshot printed = loader.load(42, 7).orElseThrow();

            assertThat(printed.scriptId()).isEqualTo("7");
            assertThat(printed.comment()).isEqualTo("saved notes");
            assertThat(printed.bean().getDemographicNo()).isEqualTo(42);
            assertThat(printed.bean().getProviderNo()).isEqualTo("doctor");
            assertThat(printed.bean().getStash()).containsExactly(first, second);

            RxPreviewSnapshot other = loader.load(42, 7).orElseThrow();
            printed.bean().getStashList().clear();
            assertThat(other.bean().getStash()).containsExactly(first, second);
        }
        verifyNoInteractions(first, second);
    }

    @Test
    void shouldFindNothing_whenNoDrugIsLeftOnThePrescription() {
        when(dao.find(7)).thenReturn(prescription(42));

        try (MockedConstruction<RxPrescriptionData> _ = mockConstruction(RxPrescriptionData.class)) {
            assertThat(loader.load(42, 7)).isEmpty();
        }
    }

    private static Prescription prescription(int demographicNo) {
        Prescription prescription = new Prescription();
        prescription.setDemographicId(demographicNo);
        return prescription;
    }
}
