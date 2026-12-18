/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

package io.github.carlos_emr.carlos.report.data;

import java.util.Arrays;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.util.ConversionUtils;

public class VisitReportData {

    private String dateBegin = null;
    private String dateEnd = null;
    private String providerNo = null;

    public VisitReportData() {
    }

    public void setDateBegin(String value) {
        dateBegin = value;
    }

    public void setDateEnd(String value) {
        dateEnd = value;
    }

    public void setProviderNo(String value) {
        providerNo = value;
    }

    public String[] getCreatorCount() {
        List<Object[]> billingCounts;
        boolean isNewBilling = CarlosProperties.getInstance().getBooleanProperty("isNewONbilling", "true");
        if (isNewBilling) {
            BillingONCHeader1Dao dao = SpringUtils.getBean(BillingONCHeader1Dao.class);
            billingCounts = dao.countBillingVisitsByCreator(providerNo, ConversionUtils.fromDateString(dateBegin), ConversionUtils.fromDateString(dateEnd));
        } else {
            BillingDao dao = SpringUtils.getBean(BillingDao.class);
            billingCounts = dao.countBillingVisitsByCreator(providerNo, ConversionUtils.fromDateString(dateBegin), ConversionUtils.fromDateString(dateEnd));
        }
        return toVisitCounts(billingCounts);
    }

    public String[] getApptProviderCount() {
        List<Object[]> billingCounts;
        boolean isNewBilling = CarlosProperties.getInstance().getBooleanProperty("isNewONbilling", "true");
        if (isNewBilling) {
            BillingONCHeader1Dao dao = SpringUtils.getBean(BillingONCHeader1Dao.class);
            billingCounts = dao.countBillingVisitsByProvider(providerNo, ConversionUtils.fromDateString(dateBegin), ConversionUtils.fromDateString(dateEnd));
        } else {
            BillingDao dao = SpringUtils.getBean(BillingDao.class);
            billingCounts = dao.countBillingVisitsByProvider(providerNo, ConversionUtils.fromDateString(dateBegin), ConversionUtils.fromDateString(dateEnd));
        }
        return toVisitCounts(billingCounts);
    }

    /**
     * Turns (visitType, count) rows into the six visit-type counters (index = last digit of the
     * visit type, 0-5). A null, blank or non-digit visit type, or a digit above 5, is skipped so
     * legacy rows cannot fail the page; of two groups that map to one index the later wins.
     */
    static String[] toVisitCounts(List<Object[]> rows) {
        String[] retVisit = new String[6];
        Arrays.fill(retVisit, "0");
        for (Object[] row : rows) {
            String visitType = row[0] == null ? "" : String.valueOf(row[0]).trim();
            if (visitType.isEmpty()) {
                continue;
            }
            char last = visitType.charAt(visitType.length() - 1);
            if (last < '0' || last > '5') {
                continue;
            }
            retVisit[last - '0'] = String.valueOf(row[1]);
        }
        return retVisit;
    }

}
