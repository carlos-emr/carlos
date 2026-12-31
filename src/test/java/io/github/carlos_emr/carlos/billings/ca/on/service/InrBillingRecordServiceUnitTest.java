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

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBillingRecordService.Change;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * What a change of an INR row stores, and when it stores nothing.
 *
 * @since 2026-04-29
 */
@DisplayName("InrBillingRecordService")
@Tag("unit")
@Tag("billing")
class InrBillingRecordServiceUnitTest {

    private final BillingInrDao rows = mock(BillingInrDao.class);
    private final BillingServiceDao fees = mock(BillingServiceDao.class);
    private final InrBillingRecordService records = new InrBillingRecordService(rows, fees);
    private final BillingInr row = new BillingInr();

    @BeforeEach
    void setUp() {
        row.setId(7);
        row.setStatus("N");
        when(rows.findForUpdate(7)).thenReturn(row);
        when(fees.findGst(eq("A007A"), any())).thenReturn(List.of(fee("20.00"), fee("33.70")));
    }

    @Test
    void shouldStoreTheFeeOfToday_withTheCodes() {
        assertThat(records.update(7, new Change("9876543225", "19850615", " A007A | FAKE visit", "250 FAKE"))).isEmpty();

        assertThat(row).extracting(BillingInr::getServiceCode, BillingInr::getServiceDesc, BillingInr::getBillingAmount,
                BillingInr::getDiagnosticCode, BillingInr::getStatus).containsExactly("A007A", "FAKE visit", "33.70", "250", "N");
        InOrder order = inOrder(rows);
        order.verify(rows).findForUpdate(7);
        order.verify(rows).merge(row);
    }

    /** A form that was shown before #7154 (A11) still sends "1234567890 ". */
    @ParameterizedTest
    @CsvSource(value = {"'9876543225 ', '19850615 ', 9876543225, 19850615", "-, -, -, -"}, nullValues = "-")
    void shouldStoreHinAndDob_withoutTrailingSpace(String hin, String dob, String storedHin, String storedDob) {
        assertThat(records.update(7, new Change(hin, dob, "A007A", "250"))).isEmpty();

        assertThat(row.getHin()).isEqualTo(storedHin);
        assertThat(row.getDob()).isEqualTo(storedDob);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            '',    250, Please input a service code.
            ,      250, Please input a service code.
            Z999Z, 250, Service code not found in current fee schedule.
            K013A, 250, Service code not found in current fee schedule.
            A007A, '',  Please input a diagnostic code.
            A007A, ,    Please input a diagnostic code.
            A007A, 25,  Please input a diagnostic code.
            A007A, 2x5, Please input a diagnostic code.""")
    void shouldLeaveTheRow_whenACodeIsWrong(String code, String diagnosis, String problem) {
        when(fees.findGst(eq("K013A"), any())).thenReturn(List.of(fee("")));

        assertThat(records.update(7, new Change("9876543225", "19850615", code, diagnosis))).containsExactly(problem);

        verifyNoInteractions(rows);
    }

    @Test
    void shouldNameBothProblems_whenBothCodesAreWrong() {
        assertThat(records.update(7, new Change(null, null, "", ""))).hasSize(2);
    }

    @Test
    void shouldDeleteTheRow_whateverItsCodesAre() {
        Date before = new Date();
        row.setServiceCode("Z999Z");
        row.setDiagnosticCode("");

        assertThat(records.delete(7)).isEmpty();

        assertThat(row.getStatus()).isEqualTo("D");
        assertThat(row.getCreateDateTime()).isAfterOrEqualTo(before);
        verify(rows).merge(row);
        verifyNoInteractions(fees);
    }

    @ParameterizedTest
    @CsvSource({"7, Billing INR record has already been deleted.", "8, Billing INR record was not found."})
    void shouldStoreNothing_whenTheRowIsGone(int rowNo, String problem) {
        row.setStatus("D");

        assertThat(records.update(rowNo, new Change(null, null, "A007A", "250"))).containsExactly(problem);
        assertThat(records.delete(rowNo)).containsExactly(problem);

        verify(rows, never()).merge(any());
    }

    private static BillingService fee(String amount) {
        BillingService fee = new BillingService();
        fee.setServiceCode("A007A");
        fee.setDescription("FAKE visit");
        fee.setValue(amount);
        return fee;
    }
}
