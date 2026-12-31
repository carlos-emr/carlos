/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;

/**
 * The ways in which a private bill can be paid. Their names are unique, and one that a payment or a bill uses stays.
 *
 * @since 2026-12-29
 */
@Service
@Transactional
public class PaymentTypeService {

    private final BillingPaymentTypeDao paymentTypes;
    private final BillingONPaymentDao payments;
    private final BillingONExtDao billDetails;

    public PaymentTypeService(BillingPaymentTypeDao paymentTypes, BillingONPaymentDao payments,
                              BillingONExtDao billDetails) {
        this.paymentTypes = paymentTypes;
        this.payments = payments;
        this.billDetails = billDetails;
    }

    @Transactional(readOnly = true)
    public List<BillingPaymentType> all() {
        return paymentTypes.findAll();
    }

    /** @return why the type is not created, or {@code null} if it is */
    public String create(String name) {
        if (paymentTypes.getPaymentTypeByName(name) != null) {
            return "Payment type: " + name + " already exists!";
        }
        BillingPaymentType created = new BillingPaymentType();
        created.setPaymentType(name);
        paymentTypes.persist(created);
        return null;
    }

    /** @return why the type keeps its name, or {@code null} if it has the new one */
    public String rename(String oldName, String name) {
        BillingPaymentType renamed = paymentTypes.getPaymentTypeByName(oldName);
        if (renamed == null) {
            return "Old payment type: " + oldName + " doesn't exist!";
        }
        if (paymentTypes.getPaymentTypeByName(name) != null) {
            return "Payment type: " + name + " already exists!";
        }
        renamed.setPaymentType(name);
        paymentTypes.merge(renamed);
        return null;
    }

    /** @return why the type stays, or {@code null} if it is removed */
    public String remove(int id) {
        if (payments.getCountOfPaymentByPaymentTypeId(id) != 0) {
            return "This payment type has been used in some payment!";
        }
        // A bill keeps the number of the type as its way of payment, and its invoice needs the name.
        if (billDetails.existsByKeyAndValue(BillingONExtDao.KEY_PAY_METHOD, String.valueOf(id))) {
            return "This payment type is recorded on some bills!";
        }
        paymentTypes.remove(id);
        return null;
    }
}
