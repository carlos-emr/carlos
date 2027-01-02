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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link OntarioBillingModeStartupValidator}.
 *
 * @since 2027-01-02
 */
@DisplayName("OntarioBillingModeStartupValidator unit tests")
@Tag("unit")
@Tag("billing")
class OntarioBillingModeStartupValidatorUnitTest {

    private static final String BILL_REGION = "billregion";
    private static final String NEW_ON_BILLING = "isNewONbilling";

    private final CarlosProperties properties = CarlosProperties.getInstance();
    private final OntarioBillingModeStartupValidator validator = new OntarioBillingModeStartupValidator();
    private String originalBillRegion;
    private String originalNewOnBilling;

    @BeforeEach
    void captureOriginalProperties() {
        originalBillRegion = properties.getProperty(BILL_REGION);
        originalNewOnBilling = properties.getProperty(NEW_ON_BILLING);
    }

    @AfterEach
    void restoreOriginalProperties() {
        restore(BILL_REGION, originalBillRegion);
        restore(NEW_ON_BILLING, originalNewOnBilling);
    }

    private void restore(String key, String value) {
        if (value == null) {
            properties.remove(key);
        } else {
            properties.setProperty(key, value);
        }
    }

    @Test
    void shouldPass_whenOntarioAndIsNewOnBillingMissing() {
        properties.setProperty(BILL_REGION, "ON");
        properties.remove(NEW_ON_BILLING);

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", " true "})
    void shouldPass_whenOntarioAndIsNewOnBillingTrue(String value) {
        properties.setProperty(BILL_REGION, "ON");
        properties.setProperty(NEW_ON_BILLING, value);

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void shouldThrowIllegalStateException_whenOntarioAndIsNewOnBillingFalse() {
        properties.setProperty(BILL_REGION, "ON");
        properties.setProperty(NEW_ON_BILLING, "false");

        try (LogCapture logs = LogCapture.forLogger(OntarioBillingModeStartupValidator.class)) {
            assertThatThrownBy(validator::validate)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("isNewONbilling=false")
                    .hasMessageContaining("retired")
                    .hasMessageContaining("carlos.properties");
            assertThat(logs.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("isNewONbilling=false")
                        .contains("retired");
            });
        }
    }

    @Test
    void shouldThrowIllegalStateException_whenLowerCaseOntarioAndIsNewOnBillingFalse() {
        properties.setProperty(BILL_REGION, "on");
        properties.setProperty(NEW_ON_BILLING, "false");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("retired");
    }

    @ParameterizedTest
    @ValueSource(strings = {"no", ""})
    void shouldThrowIllegalStateException_whenOntarioAndIsNewOnBillingNotTrue(String value) {
        properties.setProperty(BILL_REGION, "ON");
        properties.setProperty(NEW_ON_BILLING, value);

        try (LogCapture logs = LogCapture.forLogger(OntarioBillingModeStartupValidator.class)) {
            assertThatThrownBy(validator::validate)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("isNewONbilling=true");
            assertThat(logs.events()).anySatisfy(event ->
                    assertThat(event.getLevel()).isEqualTo(Level.ERROR));
            if (!value.isEmpty()) {
                assertThat(logs.messages()).noneSatisfy(msg -> assertThat(msg).contains("=no"));
            }
        }
    }

    @Test
    void shouldPass_whenNonOntarioAndIsNewOnBillingFalse() {
        properties.setProperty(BILL_REGION, "BC");
        properties.setProperty(NEW_ON_BILLING, "false");

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }
}
