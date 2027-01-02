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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.billings.ca.on.service.ClaimUnbillService;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReplacedBillRemovalService;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReplacedBillRemovalService.Outcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The pages that take a bill back")
class ClaimUnbillControllerUnitTest {

    private static final String REFUSED = "billing/CA/ON/billingCannotDelete";

    private final ClaimUnbillService bills = mock(ClaimUnbillService.class);
    private final ReplacedBillRemovalService replacedBills = mock(ReplacedBillRemovalService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final ClaimUnbillController controller = new ClaimUnbillController(bills, replacedBills);

    @BeforeEach
    void signIn() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
    }

    @ParameterizedTest
    @ValueSource(strings = {"unbill", "unbillAppointment", "removeReplaced"})
    void shouldNeedTheRightToChangeBills_forEveryDeletion(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_billing");
    }

    @ParameterizedTest
    @CsvSource({"DELETED, billing/CA/ON/billingDeleteNoAppt,", "ALREADY_DELETED, billing/CA/ON/billingDeleteNoAppt,",
            "REFUSED_BILLED_OR_SETTLED, " + REFUSED + ", true", "NOT_FOUND, " + REFUSED + ","})
    void shouldShowThePage_forWhatBecameOfTheBill(UnbillOutcome outcome, String page, Boolean cannotDelete) {
        when(bills.unbill(42, 985_562, "999998")).thenReturn(outcome);

        assertThat(controller.unbill(42, 985_562, user, model)).isEqualTo(page);

        assertThat(model.getAttribute("cannotDelete")).isEqualTo(cannotDelete);
    }

    @ParameterizedTest
    @CsvSource({"DELETED, billing/CA/ON/billingDeleteWithoutNo,", "REFUSED_BILLED_OR_SETTLED, " + REFUSED + ", true",
            "NOT_FOUND, " + REFUSED + ","})
    void shouldShowThePage_forWhatBecameOfTheAppointment(UnbillOutcome outcome, String page, Boolean cannotDelete) {
        when(bills.unbillAppointment(456, "BS", "999998")).thenReturn(outcome);

        assertThat(controller.unbillAppointment(456, "BS", user, model)).isEqualTo(page);

        assertThat(model.getAttribute("cannotDelete")).isEqualTo(cannotDelete);
    }

    @ParameterizedTest
    @CsvSource({"GONE, billing/CA/ON/billingDeleteWithBillNo,", "REFUSED, " + REFUSED + ", true", "FAILED, " + REFUSED + ","})
    void shouldShowThePage_forWhatBecameOfTheReplacedBill(Outcome outcome, String page, Boolean cannotDelete) {
        when(replacedBills.remove("42", "880", "999998")).thenReturn(outcome);

        assertThat(controller.removeReplaced("42", "880", user, model)).isEqualTo(page);

        assertThat(model.getAttribute("cannotDelete")).isEqualTo(cannotDelete);
    }

    private MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, ClaimUnbillController.class, () -> controller)) {
            var request = pages.signedIn(method, "/billing/CA/ON/" + address);
            for (int i = 0; i < parameters.length; i += 2) {
                request.setParameter(parameters[i], parameters[i + 1]);
            }
            return pages.send(request);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "4 2", "42; DROP TABLE billing_on_cheader1", "42\r\nFORGED ENTRY"})
    void shouldAnswer400WithoutReadingAnyBill_whenTheNumberIsNone(String number) throws Exception {
        assertThat(send("POST", "BillingDeleteNoAppt", "billing_no", number, "demographic_no", "985562").getStatus()).isEqualTo(400);
        assertThat(send("POST", "BillingDeleteNoAppt", "billing_no", "42", "demographic_no", number).getStatus()).isEqualTo(400);
        assertThat(send("POST", "BillingDeleteWithoutNo", "appointment_no", number).getStatus()).isEqualTo(400);

        verifyNoInteractions(bills);
    }

    @Test
    void shouldAnswer400_whenTheNumberIsMissing() throws Exception {
        assertThat(send("POST", "BillingDeleteNoAppt", "demographic_no", "985562").getStatus()).isEqualTo(400);
        assertThat(send("POST", "BillingDeleteNoAppt", "billing_no", "42").getStatus()).isEqualTo(400);
        assertThat(send("POST", "BillingDeleteWithoutNo").getStatus()).isEqualTo(400);

        verifyNoInteractions(bills);
    }

    @ParameterizedTest
    @CsvSource({"GET, BillingDeleteNoAppt, billing_no", "HEAD, BillingDeleteNoAppt, billing_no",
            "GET, BillingDeleteWithoutNo, appointment_no", "HEAD, BillingDeleteWithoutNo, appointment_no",
            "GET, BillingDeleteWithBillNo, billNo_old"})
    void shouldDeleteNothing_whenTheRequestIsNoPost(String method, String address, String name) throws Exception {
        MockHttpServletResponse response = send(method, address, name, "123");

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(bills, replacedBills);
    }
}
