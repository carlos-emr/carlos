/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.fhir.builder;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Date;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.integration.fhir.model.Destination;
import io.github.carlos_emr.carlos.integration.fhir.model.Sender;

@Tag("unit")
@Tag("prevention")
class FhirMessageHeaderTimeUnitTest {
    @Test
    void shouldSupplyAnInstant_whenBuildingTheImmunizationMessage() {
        Sender sender = new Sender("FAKE", "FAKE", "1");
        Destination destination = new Destination("FAKE", "https://fixture.invalid");
        FhirBundleBuilder builder = new FhirBundleBuilder(sender, destination);

        Date timestamp = builder.getMessageHeader().getTimestamp();

        assertThat(timestamp).isNotNull();
        assertThat(timestamp.toInstant().toEpochMilli()).isEqualTo(timestamp.getTime());
    }
}
