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
package io.github.carlos_emr.carlos.billings.ca.on.validator;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link InrBillingServiceDateValidator}: which locked INR rows were already billed
 * on the service date a batch would bill them for (#7154 A8).
 *
 * @since 2026-12-10
 */
@DisplayName("InrBillingServiceDateValidator")
@Tag("unit")
@Tag("billing")
class InrBillingServiceDateValidatorUnitTest {

    private static final Date SERVICE_DAY = ConversionUtils.fromDateString("2026-04-26");

    private static BillingInr row(int id, String status, String lastBilled) {
        BillingInr inr = new BillingInr();
        inr.setId(id);
        inr.setStatus(status);
        inr.setCreateDateTime(lastBilled == null ? null : ConversionUtils.fromTimestampString(lastBilled));
        return inr;
    }

    @Test
    void shouldFlagTheRow_whenItWasBilledOnTheSameDay() {
        List<Integer> billed = InrBillingServiceDateValidator.alreadyBilled(
                List.of(row(7, "A", "2026-04-26 00:00:00")), SERVICE_DAY);

        assertThat(billed).containsExactly(7);
    }

    @Test
    void shouldFlagTheRow_whenItWasBilledLaterOnTheSameDay() {
        List<Integer> billed = InrBillingServiceDateValidator.alreadyBilled(
                List.of(row(7, "A", "2026-04-26 23:59:59")), SERVICE_DAY);

        assertThat(billed).containsExactly(7);
    }

    @Test
    void shouldIgnoreTheRow_whenItWasBilledOnAnotherDay() {
        List<Integer> billed = InrBillingServiceDateValidator.alreadyBilled(
                List.of(row(7, "A", "2026-03-26 00:00:00")), SERVICE_DAY);

        assertThat(billed).isEmpty();
    }

    @Test
    void shouldIgnoreTheRow_whenItIsNotAccepted() {
        List<Integer> billed = InrBillingServiceDateValidator.alreadyBilled(
                List.of(row(7, "O", "2026-04-26 00:00:00")), SERVICE_DAY);

        assertThat(billed).isEmpty();
    }

    @Test
    void shouldIgnoreTheRow_whenItWasNeverBilled() {
        List<Integer> billed = InrBillingServiceDateValidator.alreadyBilled(
                List.of(row(7, "A", null)), SERVICE_DAY);

        assertThat(billed).isEmpty();
    }

    @Test
    void shouldIgnoreTheRow_whenItsStatusIsNull() {
        List<Integer> billed = InrBillingServiceDateValidator.alreadyBilled(
                List.of(row(7, null, "2026-04-26 00:00:00")), SERVICE_DAY);

        assertThat(billed).isEmpty();
    }

    @Test
    void shouldReturnTheBilledIdsInInputOrder_whenSeveralRowsAreChecked() {
        List<Integer> billed = InrBillingServiceDateValidator.alreadyBilled(List.of(
                row(9, "A", "2026-04-26 10:00:00"),
                row(3, "A", "2026-03-26 10:00:00"),
                row(5, "A", "2026-04-26 08:00:00")), SERVICE_DAY);

        assertThat(billed).containsExactly(9, 5);
    }

    @Test
    void shouldFlagNothing_whenNoServiceDateIsGiven() {
        List<Integer> billed = InrBillingServiceDateValidator.alreadyBilled(
                List.of(row(7, "A", "2026-04-26 00:00:00")), null);

        assertThat(billed).isEmpty();
    }

    @Test
    void shouldFlagNothing_whenNoRowsAreGiven() {
        assertThat(InrBillingServiceDateValidator.alreadyBilled(List.of(), SERVICE_DAY)).isEmpty();
        assertThat(InrBillingServiceDateValidator.alreadyBilled(null, SERVICE_DAY)).isEmpty();
    }
}
