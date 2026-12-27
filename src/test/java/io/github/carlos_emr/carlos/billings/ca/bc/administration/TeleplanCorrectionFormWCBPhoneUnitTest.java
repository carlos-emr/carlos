/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.administration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class TeleplanCorrectionFormWCBPhoneUnitTest {
    @Test
    void shouldUseExactTeleplanAreaAndSubscriberFields_whenChartPhoneHasAnExtension() {
        var patient = new Demographic(42, "Synthetic", "Worker");
        patient.setPhone2("416-555-0100 ext. 22");
        patient.setYearOfBirth("1990");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        var form = new TeleplanCorrectionFormWCB();
        form.setDemographicNumber("42");
        try (var construction = mockConstruction(DemographicData.class, (data, _) ->
                when(data.getDemographic(null, "42")).thenReturn(patient))) {
            var data = form.getWcb(null, "1.00");
            assertThat(data[10]).isEqualTo("416");
            assertThat(data[11]).isEqualTo("5550100");
        }
    }

    @Test
    void shouldGiveTheHealthNumberAlone_whenTheCardHasNoVersion() {
        var patient = new Demographic(42, "Synthetic", "Worker");
        patient.setHin("9000000001");
        patient.setVer(null);
        var form = new TeleplanCorrectionFormWCB();
        form.setDemographicNumber("42");
        try (var construction = mockConstruction(DemographicData.class, (data, _) ->
                when(data.getDemographic(null, "42")).thenReturn(patient))) {
            assertThat(form.getWcb(null, "1.00")[12]).isEqualTo("9000000001");
        }
    }
}
