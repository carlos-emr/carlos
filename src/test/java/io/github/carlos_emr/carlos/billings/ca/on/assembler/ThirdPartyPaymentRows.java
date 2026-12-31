/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.math.BigDecimal;

import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;

/** Rows of the third-party invoice 42 for tests. */
final class ThirdPartyPaymentRows {

    private ThirdPartyPaymentRows() {
    }

    static BillingONCHeader1 invoice(String total, String paid) {
        BillingONCHeader1 invoice = new BillingONCHeader1();
        invoice.setTotal(new BigDecimal(total));
        invoice.setPaid(new BigDecimal(paid));
        return invoice;
    }

    static BillingONPayment payment(int id, String paid) {
        BillingONPayment payment = new BillingONPayment();
        payment.setId(id);
        payment.setBillingNo(42);
        payment.setTotal_payment(new BigDecimal(paid));
        return payment;
    }

    /**
     * A payment as OSCAR 19's correction page recorded it: no totals, the amount on a linked row.
     *
     * @param kind {@code BillingONExtDao.KEY_PAYMENT} or {@code KEY_REFUND}
     */
    static BillingONPayment oscar19(int id, String kind, String amount) {
        BillingONPayment payment = payment(id, "0.00");
        BillingONExt linked = new BillingONExt();
        linked.setId(500 + id);
        linked.setBillingNo(42);
        linked.setPaymentId(id);
        linked.setKeyVal(kind);
        linked.setValue(amount);
        payment.getBillingONExtItems().add(linked);
        return payment;
    }
}
