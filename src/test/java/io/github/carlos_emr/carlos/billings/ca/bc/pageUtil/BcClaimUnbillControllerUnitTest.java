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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcClaimUnbillService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcClaimUnbillService.Outcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

/**
 * "-B" of the flu report, the schedule and the day sheet. What was stored decides, not what the page sends (#6880).
 *
 * @since 2026-04-09
 */
@DisplayName("BC claims taken back")
@Tag("unit")
@Tag("billing")
@Tag("security")
class BcClaimUnbillControllerUnitTest {

    private static final String BILL = "/billing/CA/BC/BillingDeleteNoAppt";
    private static final String APPOINTMENT = "/billing/CA/BC/BillingDeleteWithoutNo";
    private static final String USER = "999998";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BcClaimUnbillService bills = mock(BcClaimUnbillService.class);
    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private final PageServletFixture pages = PageServletFixture.with(rights, BcClaimUnbillController.class,
            () -> new BcClaimUnbillController(bills));
    private MockHttpServletRequest request;

    @BeforeEach
    void allow() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
    }

    @AfterEach
    void close() {
        pages.close();
        settings.close();
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> values) throws Exception {
        request = pages.signedIn(method, address);
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    private void assertPage(MockHttpServletResponse answer, String page) {
        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/" + page + ".jsp");
    }

    @ParameterizedTest
    @CsvSource({BILL + ",billing_no", APPOINTMENT + ",appointment_no"})
    void shouldDeleteNothing_whenTheRoleMayNotWriteBills(String address, String number) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);

        assertThat(send("POST", address, Map.of(number, "42")).getStatus()).isEqualTo(403);
        verifyNoInteractions(bills);
    }

    @ParameterizedTest
    @CsvSource({"GET," + BILL + ",billing_no", "HEAD," + BILL + ",billing_no",
            "GET," + APPOINTMENT + ",appointment_no", "HEAD," + APPOINTMENT + ",appointment_no"})
    void shouldDeleteNothing_whenNotPosted(String method, String address, String number) throws Exception {
        assertThat(send(method, address, Map.of(number, "42")).getStatus()).isEqualTo(405);
        verifyNoInteractions(bills);
    }

    @ParameterizedTest
    @CsvSource({BILL + ",billing_no,FAKE", BILL + ",billing_no,''", BILL + ",other,42",
            APPOINTMENT + ",appointment_no,FAKE", APPOINTMENT + ",appointment_no,''", APPOINTMENT + ",other,42"})
    void shouldDeleteNothing_whenNoNumberIsSent(String address, String name, String number) throws Exception {
        assertThat(send("POST", address, Map.of(name, number)).getStatus()).isEqualTo(400);
        verifyNoInteractions(bills);
    }

    /** An old page says that the claim is open. The stored statuses decide. */
    @ParameterizedTest
    @CsvSource({"DELETED,billingDeleteNoAppt,,", "REFUSED_SUBMITTED_OR_SETTLED,billingCannotDelete,true,",
            "REFUSED_PAYMENT_RECORDED,billingCannotDelete,true,true", "NOT_FOUND,billingCannotDelete,,"})
    void shouldShowWhatBecameOfTheBill_whateverStatusThePageSends(Outcome outcome, String page, Boolean refused,
            Boolean paid) throws Exception {
        when(bills.unbillInvoice(42)).thenReturn(outcome);

        assertPage(send("POST", BILL, Map.of("billing_no", "42", "billCode", "O", "hotclick", "0")), page);

        assertThat(request.getAttribute("cannotDelete")).isEqualTo(refused);
        assertThat(request.getAttribute("paymentRecorded")).isEqualTo(paid);
        verify(bills).unbillInvoice(42);
    }

    @ParameterizedTest
    @CsvSource({"DELETED,billingDeleteWithoutNo,,", "REFUSED_SUBMITTED_OR_SETTLED,billingCannotDelete,true,",
            "REFUSED_PAYMENT_RECORDED,billingCannotDelete,true,true", "NOT_FOUND,billingCannotDelete,,"})
    void shouldShowWhatBecameOfTheBills_ofAnAppointment(Outcome outcome, String page, Boolean refused, Boolean paid)
            throws Exception {
        when(bills.unbillAppointment(100, "BS", USER)).thenReturn(outcome);

        assertPage(send("POST", APPOINTMENT, Map.of("appointment_no", "100", "status", "BS")), page);

        assertThat(request.getAttribute("cannotDelete")).isEqualTo(refused);
        assertThat(request.getAttribute("paymentRecorded")).isEqualTo(paid);
        verify(bills).unbillAppointment(100, "BS", USER);
    }

    @Test
    void shouldDeleteTheBillsOfAnAppointment_withoutAShownStatus() throws Exception {
        when(bills.unbillAppointment(100, null, USER)).thenReturn(Outcome.DELETED);

        assertPage(send("POST", APPOINTMENT, Map.of("appointment_no", "100")), "billingDeleteWithoutNo");
    }
}
