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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationDose;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

@Tag("unit")
class CdsMedicationDoseUnitTest {
    @Test
    void shouldBridgeExactDoseRange_whenLegacyFloatCanRepresentEveryEndpoint() {
        var dose = CdsMedicationDose.parse("0.5-1.25").orElseThrow();
        assertThat(dose.minimum()).isEqualTo(.5f);
        assertThat(dose.maximum()).isEqualTo(1.25f);
    }

    @Test
    void shouldKeepUnrepresentableLongNumericText_whenItEndsInAnInvalidCharacter() {
        String text = "9".repeat(100_000) + "!";
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(5),
                () -> assertThat(CdsMedicationDose.parse(text)).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1/2", "1–2", "1 tablet", "2-1", "0.1", "0.10000000149011612", "99999999999999999999999999999999999999999999999"})
    void shouldRequireTextAwareConsumer_whenLegacyFloatCannotRepresentSourceExactly(String text) {
        assertThat(CdsMedicationDose.parse(text)).isEmpty();
    }
}
