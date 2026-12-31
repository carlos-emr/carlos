/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.data;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * @since 2026-12-31
 */
@DisplayName("Amounts of BC bills as text")
@Tag("unit")
@Tag("billing")
class BcBillAmountsUnitTest {

    /** 0.125 is exactly between two cents; 1.005 and 2.675 are stored a little smaller than they look. */
    @ParameterizedTest
    @CsvSource({"0, 0.00", "12.5, 12.50", "0.125, 0.13", "-0.125, -0.13", "1.005, 1.00", "2.675, 2.67",
            "17.499999999999996, 17.50", "1234567.891, 1234567.89"})
    void shouldGiveTwoDecimals_forAnyAmount(double amount, String shown) {
        assertThat(BcBillAmounts.cents(amount)).isEqualTo(shown);
    }
}
