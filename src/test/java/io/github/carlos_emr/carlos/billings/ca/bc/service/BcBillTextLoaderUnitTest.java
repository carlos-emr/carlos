/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.commn.model.Provider;

/**
 * @since 2026-12-31
 */
@DisplayName("Words for the numbers and codes of a BC bill")
@Tag("unit")
@Tag("billing")
class BcBillTextLoaderUnitTest {

    private final ProviderDao providers = mock(ProviderDao.class);
    private final DiagnosticCodeDao diagnoses = mock(DiagnosticCodeDao.class);
    private final BcBillTextLoader texts = new BcBillTextLoader(providers, diagnoses);

    private static DiagnosticCode diagnosis(String description) {
        DiagnosticCode diagnosis = new DiagnosticCode();
        diagnosis.setDescription(description);
        return diagnosis;
    }

    @Test
    void shouldNameAPractitioner_byTheLastNameFirst() {
        when(providers.getProvider("222222")).thenReturn(new Provider("222222", "FAKE-Last", null, null, null, "Given"));

        assertThat(texts.practitioner("222222")).isEqualTo("FAKE-Last, Given");
        assertThat(texts.practitioner("999999")).isEmpty();
    }

    /** The last of several entries counts, as on the other pages of a bill. */
    @Test
    void shouldNameADiagnosis_asBritishColumbiaCallsIt() {
        when(diagnoses.findByDiagnosticCodeAndRegion("250", "BC"))
                .thenReturn(List.of(diagnosis("FAKE former name"), diagnosis("FAKE DIABETES")));
        when(diagnoses.findByDiagnosticCodeAndRegion("401", "BC")).thenReturn(List.of(diagnosis(null)));

        assertThat(texts.diagnosis("250")).isEqualTo("FAKE DIABETES");
        assertThat(texts.diagnosis("401")).isEmpty();
        assertThat(texts.diagnosis("")).isEmpty();
    }
}
