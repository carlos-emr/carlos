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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingBillingManagerUnitTest.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Line;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;

/**
 * Invoice 202 with its claim lines, and a fee list with 00110 and 00120.
 *
 * @since 2026-12-31
 */
@DisplayName("Lines of a stored BC bill")
@Tag("unit")
@Tag("billing")
class BcBillLineLoaderUnitTest {

    private static final int INVOICE = 202;

    private final BillingDao invoices = mock(BillingDao.class);
    private final BillingmasterDAO claims = mock(BillingmasterDAO.class);
    private final BillingServiceDao feeList = mock(BillingServiceDao.class);
    private final BcBillLineLoader loader = new BcBillLineLoader(invoices, claims, feeList);

    @BeforeEach
    void fillFeeList() {
        list("00110", "FAKE CONSULTATION", "50.00");
        list("00120", "FAKE COUNSELLING", "17.00");
    }

    private void list(String code, String description, String price) {
        BillingService service = new BillingService();
        service.setServiceCode(code);
        service.setDescription(description);
        service.setValue(price);
        service.setPercentage("not-a-percent");
        when(feeList.findByServiceCode(code)).thenReturn(List.of(service));
    }

    private void store(String type, Billingmaster... lines) {
        Billing invoice = new Billing();
        invoice.setBillingtype(type);
        when(invoices.find(INVOICE)).thenReturn(invoice);
        when(claims.getBillingmasterByBillingNo(INVOICE)).thenReturn(List.of(lines));
    }

    private static Billingmaster claim(int number, String code, String units, String amount) {
        Billingmaster claim = new Billingmaster();
        claim.setBillingmasterNo(number);
        claim.setBillingNo(INVOICE);
        claim.setBillingCode(code);
        claim.setBillingUnit(units);
        claim.setBillAmount(amount);
        return claim;
    }

    /** Older and imported bills hold several services under one number. */
    @Test
    void shouldGiveEachLineItsOwnService_whenABillHasSeveral() {
        store("Pri", claim(9002, "00110", "1", "55.00"), claim(9003, "00120", "2", "35.00"));

        assertThat(loader.ofInvoice(INVOICE))
                .extracting(Line::claim, Line::invoice, Line::serviceCode, Line::description, Line::units,
                        Line::shownPrice, Line::shownAmount)
                .containsExactly(tuple(9002, INVOICE, "00110", "FAKE CONSULTATION", 1.0, "55.00", "55.00"),
                        tuple(9003, INVOICE, "00120", "FAKE COUNSELLING", 2.0, "17.50", "35.00"));
    }

    /** The column can be empty, and it is 000 where nobody set it; the bill still charges the amount of the line. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "000")
    void shouldKeepTheAmount_whenALineHasNoQuantity(String units) {
        store("Pri", claim(9003, "00120", units, "35.00"));

        assertThat(loader.ofInvoice(INVOICE)).extracting(Line::units, Line::shownPrice, Line::amount, Line::shownAmount)
                .containsExactly(tuple(0.0, "0.00", 35.0, "35.00"));
    }

    @Test
    void shouldTakeTheFeeItemOfTheReport_forEveryLineOfAWorkSafeBill() {
        store("WCB", claim(9002, "00100", "3", "55.00"), claim(9003, "00120", "2", "35.00"));
        WCB report = new WCB();
        report.setW_feeitem("00110");
        when(claims.getWcbByBillingNo(INVOICE)).thenReturn(report);

        assertThat(loader.ofInvoice(INVOICE)).extracting(Line::serviceCode, Line::units, Line::shownAmount)
                .containsExactly(tuple("00110", 1.0, "55.00"), tuple("00110", 1.0, "35.00"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldTakeTheCodeOfTheLine_whenTheReportNamesNoFeeItem(String feeItem) {
        store("WCB", claim(9002, "00110", "2", "55.00"));
        WCB report = new WCB();
        report.setW_feeitem(feeItem);
        when(claims.getWcbByBillingNo(INVOICE)).thenReturn(report);

        assertThat(loader.ofInvoice(INVOICE)).extracting(Line::serviceCode, Line::units).containsExactly(tuple("00110", 2.0));
    }

    /** A stored bill has its own amount: a price that somebody mistyped since then must not close it. */
    @Test
    void shouldShowTheStoredAmount_whenTheFeeListHasNoReadablePrice() {
        list("00110", "FAKE CONSULTATION", "12,50");
        store("Pri", claim(9002, "00110", "1", "55.00"));

        assertThat(loader.ofInvoice(INVOICE)).extracting(Line::description, Line::shownPrice, Line::shownAmount)
                .containsExactly(tuple("FAKE CONSULTATION", "55.00", "55.00"));
    }

    @Test
    void shouldNameNothing_forACodeThatLeftTheFeeList() {
        store("Pri", claim(9002, "99999", "1", "55.00"));

        assertThat(loader.ofInvoice(INVOICE)).extracting(Line::serviceCode, Line::description)
                .containsExactly(tuple("99999", ""));
    }

    @Test
    void shouldGiveNoLines_forAnUnknownInvoice() {
        assertThat(loader.ofInvoice(INVOICE)).isEmpty();
    }
}
