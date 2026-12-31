/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReplacedBillRemovalService;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReplacedBillRemovalService.Outcome;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The address that deletes a bill by its number: its right, and its two pages.
 *
 * @since 2026-04-30
 */
@DisplayName("Deletion of a bill by its number")
@Tag("unit")
@Tag("billing")
class BillingDeleteWithBillNoControllerUnitTest {

    private final ReplacedBillRemovalService bills = mock(ReplacedBillRemovalService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final BillingDeleteWithBillNoController controller = new BillingDeleteWithBillNoController(bills);

    @BeforeEach
    void signIn() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
    }

    @Test
    void shouldNeedTheRightToChangeBills_forTheDeletion() {
        DeclaredRights.assertNeeds(controller, "delete", "w", "_billing");
    }

    @ParameterizedTest
    @CsvSource({"GONE, billing/CA/ON/billingDeleteWithBillNo", "REFUSED, billing/CA/ON/billingCannotDelete",
            "FAILED, billing/CA/ON/billingCannotDelete"})
    void shouldShowThePage_forWhatBecameOfTheBill(Outcome outcome, String page) {
        when(bills.remove("42", "O", "880", "999998")).thenReturn(outcome);

        assertThat(controller.delete("42", "O", "880", user)).isEqualTo(page);
    }
}
