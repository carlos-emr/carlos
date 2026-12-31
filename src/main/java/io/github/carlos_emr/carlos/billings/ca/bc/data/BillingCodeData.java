/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.utility.SpringUtils;


/**
 * @author root
 */
public final class BillingCodeData {
    /**
     * DAO used for billing service persistence operations.
     */
    private final BillingServiceDao billingServiceDao;

    /**
     * Creates a new instance of BillingCodeData
     */
    public BillingCodeData() {
        this((BillingServiceDao) SpringUtils.getBean(BillingServiceDao.class));
    }

    /**
     * Creates a new instance backed by the supplied DAO. Package-private for testing.
     *
     * @param billingServiceDao BillingServiceDao the DAO to use for billing service persistence operations
     */
    BillingCodeData(BillingServiceDao billingServiceDao) {
        this.billingServiceDao = billingServiceDao;
    }

    public List<BillingService> search(String str, Date date) {
        return billingServiceDao.search(str, "BC", date);
    }

    /**
     * @param privateBill whether the patient pays the bill
     * @param serviceDay  the day of the service
     * @return the fee that a bill has for this code, or {@code null} if the clinic does not have the code
     */
    public BillingService feeOfBill(String code, boolean privateBill, Date serviceDay) {
        return new BcFeeResolver(billingServiceDao).feeOfBill(code, privateBill, BcFeeResolver.dayOf(serviceDay))
                .orElse(null);
    }
}
