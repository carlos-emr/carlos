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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Calendar;
import java.util.GregorianCalendar;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Unit tests for {@link BcBillingCalendarPopupViewModelAssembler}. */
@Tag("unit")
@Tag("billing")
@DisplayName("BcBillingCalendarPopupViewModelAssembler")
class BcBillingCalendarPopupViewModelAssemblerUnitTest {

    @ParameterizedTest
    @CsvSource({"2026, 12, 1, 2027, 1", "2026, 1, -1, 2025, 12", "2028, 2, 0, 2028, 2"})
    void shouldResolveYearAndMonth_whenDeltaCrossesBoundary(int year, int month, int delta,
            int expectedYear, int expectedMonth) {
        BcBillingCalendarPopupViewModel model = BcBillingCalendarPopupViewModelAssembler.assemble(
                year, month, delta, "service", "serviceform", "xml_vdate");

        assertThat(model.year()).isEqualTo(expectedYear);
        assertThat(model.month()).isEqualTo(expectedMonth);
        assertThat(model.mode()).isEqualTo("service");
        assertThat(model.weeks()).allSatisfy(week -> assertThat(week).hasSize(7));
    }

    @Test
    void shouldFallbackToCurrentMonth_whenYearOrMonthInvalid() {
        GregorianCalendar now = new GregorianCalendar();
        BcBillingCalendarPopupViewModel model = BcBillingCalendarPopupViewModelAssembler.assemble(
                0, 0, 0, "", null, null);

        assertThat(model.year()).isEqualTo(now.get(Calendar.YEAR));
        assertThat(model.month()).isEqualTo(now.get(Calendar.MONTH) + 1);
        assertThat(model.mode()).isEqualTo("multi");
        assertThat(model.returnForm()).isEqualTo("anyThing");
        assertThat(model.returnItem()).isEqualTo("anyname");
    }
}
