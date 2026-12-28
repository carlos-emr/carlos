/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxInteractionData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import java.util.List;
import java.util.Vector;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("prescript")
class RxSessionBeanInteractionsUnitTest {
    private static final int PATIENT = 41;

    private static RxSessionBean withOneStagedDrug() {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT);
        var staged = new RxPrescriptionData.Prescription(0, "990001", PATIENT);
        staged.setAtcCode("J01MA02");
        bean.getStashList().add(staged);
        return bean;
    }

    @Test
    void shouldReturnAnEmptyArrayWithoutALookup_whenThereIsNoPair() {
        RxSessionBean bean = withOneStagedDrug();
        RxInteractionData lookup = mock(RxInteractionData.class);
        try (var _ = mockConstruction(RxPrescriptionData.class, (data, context) ->
                when(data.getCurrentATCCodesByPatient(PATIENT)).thenReturn(new Vector<String>()));
             var interactions = mockStatic(RxInteractionData.class)) {
            interactions.when(RxInteractionData::getInstance).thenReturn(lookup);

            assertThat(bean.getInteractions()).isEmpty();
            verifyNoInteractions(lookup);
        }
    }

    @Test
    void shouldReportAnUncheckedPair_whenAStagedDrugHasNoAtcCode() {
        RxSessionBean bean = withOneStagedDrug();
        var custom = new RxPrescriptionData.Prescription(0, "990001", PATIENT);
        bean.getStashList().add(custom);
        try (var _ = mockConstruction(RxPrescriptionData.class, (data, context) ->
                when(data.getCurrentATCCodesByPatient(PATIENT)).thenReturn(new Vector<String>()));
             var interactions = mockStatic(RxInteractionData.class)) {
            assertThat(bean.getInteractions()).isNull();
            custom.setCustomNote(true);
            assertThat(bean.getInteractions()).isEmpty();
            interactions.verifyNoInteractions();
        }
    }

    @Test
    void shouldDistinguishAnOutageFromNoMatches_whenCheckingAStagedDrugAgainstACurrentDrug() {
        RxSessionBean bean = withOneStagedDrug();
        RxInteractionData lookup = mock(RxInteractionData.class);
        var pair = new Vector<>(List.of("R03DA04", "J01MA02"));
        when(lookup.getInteractions(pair)).thenReturn(null).thenReturn(new RxDrugData.Interaction[0]);
        try (var _ = mockConstruction(RxPrescriptionData.class, (data, context) ->
                when(data.getCurrentATCCodesByPatient(PATIENT)).thenReturn(new Vector<>(List.of("R03DA04"))));
             var interactions = mockStatic(RxInteractionData.class)) {
            interactions.when(RxInteractionData::getInstance).thenReturn(lookup);

            assertThat(bean.getInteractions()).isNull();
            assertThat(bean.getInteractions()).isEmpty();
            verify(lookup, times(2)).getInteractions(pair);
        }
    }
}
