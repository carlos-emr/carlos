/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class DemographicContactFewConverterUnitTest {
    @ParameterizedTest
    @ValueSource(strings = {"*416-555-0101", "416-555-0101*"})
    void shouldUseAnUnmarkedDisplayNumber_forEitherLegacyPreferenceSpelling(String marked) throws Exception {
        var patient = new Demographic();
        patient.setPhone("416-555-0100");
        patient.setPhone2(marked);
        var contact = new DemographicContact();
        contact.setType(DemographicContact.TYPE_DEMOGRAPHIC);
        var converter = new DemographicContactFewConverter();
        assertThat(converter.getAsTransferObject(contact, patient).getPhone()).isEqualTo("416-555-0101");
        assertThat(converter.getAsTransferObject(contact, patient, "home", null).getPhone()).isEqualTo("416-555-0100");
        assertThat(converter.getAsTransferObject(contact, patient, "", null).getPhone()).isEqualTo("416-555-0100");
    }
}
