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


package io.github.carlos_emr;

import java.time.LocalDate;

import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Database access class for billing service code information.
 * 
 * <p>This class provides methods to load billing service details from the database
 * based on service codes. It retrieves:</p>
 * <ul>
 *   <li>Service code</li>
 *   <li>Service description</li>
 *   <li>Service value/price</li>
 *   <li>Percentage information</li>
 * </ul>
 * 
 * <p><strong>Note:</strong> This class delegates to modern DAO access. Consider
 * using the DAO pattern directly in new code.</p>
 * 
 * @see BillingServiceDao
 * @deprecated Consider using BillingServiceDao directly for new code
 */
@Deprecated
public class dbBillingData {
    private final BillingServiceDao billingServiceDao = SpringUtils.getBean(BillingServiceDao.class);

    private String service_code = null;
    private LocalDate serviceDay = BcFeeResolver.dayOf("");
    private boolean privateBill;

    /**
     * Sets the service code to load.
     * 
     * @param value the billing service code
     */
    public void setService_code(String value) {
        service_code = value;
    }

    /**
     * Sets the day of the service, which decides the fee. Without a day that can be read, the fee of today counts.
     */
    public void setServiceDay(String value) {
        serviceDay = BcFeeResolver.dayOf(value);
    }

    /**
     * Sets whether the patient pays the bill, so that the private fee of the code counts.
     */
    public void setPrivateBill(boolean value) {
        privateBill = value;
    }

    /**
     * Loads billing service information from the database.
     * 
     * <p>Finds the fee that a bill has for the configured service code
     * and returns the service details as a string array.</p>
     * 
     * @return String array containing [service_code, description, value, percentage],
     *         or null if service code not found or doesn't match
     */
    public String[] ejbLoad() {
        return new BcFeeResolver(billingServiceDao).feeOfBill(service_code, privateBill, serviceDay)
                // The database also finds a code that is written in small letters.
                .filter(fee -> fee.getServiceCode().endsWith(service_code))
                .map(fee -> new String[] {service_code, fee.getDescription(), fee.getValue(), fee.getPercentage()})
                .orElse(null);
    }
}
