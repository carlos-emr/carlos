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
package io.github.carlos_emr.carlos.billings.ca.pageUtil;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("billing")
@DisplayName("The billing page of the province")
class BillingControllerUnitTest {

    private static final String ONTARIO = "forward:/billing/CA/ON/billingView";
    private static final String BRITISH_COLUMBIA = "forward:/billing/CA/BC/billingSetup";

    private final BillingController controller = new BillingController();
    private Object configured;

    @BeforeEach
    void rememberTheSetting() {
        configured = CarlosProperties.getInstance().remove("billregion");
    }

    @AfterEach
    void restoreTheSetting() {
        CarlosProperties.getInstance().remove("billregion");
        if (configured != null) {
            CarlosProperties.getInstance().put("billregion", configured);
        }
    }

    @Test
    void shouldNeedTheRightToReadBills_forBothProvinces() {
        DeclaredRights.assertNeeds(controller, "open", "r", "_billing");
    }

    @ParameterizedTest
    @CsvSource({"ON, " + ONTARIO, "on, " + ONTARIO, "BC, " + BRITISH_COLUMBIA, "AB, " + BRITISH_COLUMBIA})
    void shouldOpenThePageOfTheProvince_whateverIsConfigured(String region, String page) {
        CarlosProperties.getInstance().setProperty("billregion", ONTARIO.equals(page) ? "BC" : "ON");

        assertThat(controller.open(region)).isEqualTo(page);
    }

    /**
     * A page of Ontario may leave the region out. If the setting did not decide then, an Ontario installation would get
     * the page of British Columbia, which reads tables that Ontario does not have.
     */
    @ParameterizedTest
    @NullAndEmptySource
    void shouldOpenThePageOfTheInstallation_whenNoProvinceIsSent(String region) {
        CarlosProperties.getInstance().setProperty("billregion", "ON");

        assertThat(controller.open(region)).isEqualTo(ONTARIO);
    }

    @Test
    void shouldOpenBritishColumbiaWithoutAWarning_whenNothingIsConfigured() {
        try (LogCapture log = LogCapture.forLogger(CarlosProperties.class)) {
            assertThat(controller.open(null)).isEqualTo(BRITISH_COLUMBIA);

            assertThat(log.messages()).isEmpty();
        }
    }
}
