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
package io.github.carlos_emr.carlos.billings.ca.bc.administration;

import java.util.List;
import java.util.Properties;
import java.util.Vector;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.DateRange;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Retrieves BC billing GST report rows and service-code GST applicability flags.
 *
 * @since 2026-12-19
 */
public class GstReport {

    /**
     * Constructs a new BC GST report helper.
     */
    public GstReport() {
    }

    /**
     * Finds BC billing records with GST charged for the specified providers and date window.
     *
     * @param loggedInInfo session context for patient demographic resolution
     * @param providerNos provider numbers to query; null or empty returns an empty vector
     * @param startDate inclusive range start date string
     * @param endDate inclusive range end date string
     * @return initialized {@link Vector} of {@link Properties} rows containing {@code billNo},
     *         {@code date}, {@code demographic_no}, {@code name}, {@code providerName}, and {@code total}
     */
    public Vector<Properties> getGST(LoggedInInfo loggedInInfo, String[] providerNos,
                                     String startDate, String endDate) {
        Vector<Properties> rows = new Vector<>();
        if (providerNos == null || providerNos.length == 0) {
            return rows;
        }

        BillingDao billingDao = SpringUtils.getBean(BillingDao.class);
        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
        ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
        io.github.carlos_emr.carlos.managers.SecurityInfoManager securityInfoManager =
                SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);

        DateRange dateRange = new DateRange(
                ConversionUtils.fromDateString(startDate),
                ConversionUtils.fromDateString(endDate));

        List<Object[]> results = billingDao.findProviderBillingsWithGst(providerNos, dateRange);
        if (results == null) {
            return rows;
        }

        for (Object[] pair : results) {
            if (pair == null || pair.length < 2) {
                continue;
            }
            Billingmaster billingmaster = (Billingmaster) pair[0];
            Billing billing = (Billing) pair[1];
            if (billingmaster == null || billing == null) {
                continue;
            }

            int demographicNo = billingmaster.getDemographicNo() > 0
                    ? billingmaster.getDemographicNo()
                    : billing.getDemographicNo();
            if (securityInfoManager != null
                    && loggedInInfo != null
                    && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
                continue;
            }

            Properties props = new Properties();
            if (billing.getId() != null) {
                props.setProperty("billNo", String.valueOf(billing.getId()));
            }
            if (billing.getBillingDate() != null) {
                props.setProperty("date", ConversionUtils.toDateString(billing.getBillingDate()));
            }
            props.setProperty("demographic_no", String.valueOf(demographicNo));

            Demographic demographic = demographicManager.getDemographic(loggedInInfo, demographicNo);
            if (demographic != null) {
                String firstName = demographic.getFirstName() != null ? demographic.getFirstName() : "";
                String lastName = demographic.getLastName() != null ? demographic.getLastName() : "";
                props.setProperty("name", firstName + " " + lastName);
            }

            Provider provider = providerDao.getProvider(billing.getProviderNo());
            if (provider != null && provider.getFullName() != null) {
                props.setProperty("providerName", provider.getFullName());
            }

            if (billingmaster.getBillAmount() != null) {
                props.setProperty("total", billingmaster.getBillAmount());
            }

            rows.add(props);
        }

        return rows;
    }

    /**
     * Looks up the GST flag string for a BC billing service code on the specified date.
     *
     * @param code service code to inspect
     * @param date effective service date string
     * @return boolean flag string from {@link ConversionUtils#toBoolString(Boolean)}, or {@code ""} if absent
     */
    public String getGstFlag(String code, String date) {
        BillingServiceDao billingServiceDao = SpringUtils.getBean(BillingServiceDao.class);
        List<BillingService> services = billingServiceDao.findGst(code, ConversionUtils.fromDateString(date));
        if (services == null || services.isEmpty()) {
            return "";
        }
        String flag = ConversionUtils.toBoolString(services.get(0).getGstFlag());
        return flag != null ? flag : "";
    }
}
