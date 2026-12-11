/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
/*
 * GstReportService.java
 *
 * Created on August 15, 2007, 5:20 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.util.ConversionUtils;
/**
 * CARLOS EMR component for {@code GstReportService}.
 *
 * <p>Keep this class focused on its Java-layer responsibility and avoid moving
 * request or rendering behavior back into JSP scriptlets.</p>
 */

@org.springframework.stereotype.Service
public class GstReportService {

    private final BillingONExtDao dao;
    private final DemographicManager demographicManager;
    private final BillingServiceDao billingServiceDao;
    private final BillingONCHeader1Dao billingONCHeader1Dao;

    public GstReportService(BillingONExtDao dao,
                     DemographicManager demographicManager,
                     BillingServiceDao billingServiceDao,
                     BillingONCHeader1Dao billingONCHeader1Dao) {
        this.dao = dao;
        this.demographicManager = demographicManager;
        this.billingServiceDao = billingServiceDao;
        this.billingONCHeader1Dao = billingONCHeader1Dao;
    }

    /**
     * Lists the GST charged on third-party bills of one provider. The end date is inclusive; each
     * bill is listed once even when it carries several {@code provider_no} ext rows; deleted bills
     * and bills whose pay program is not third party are left out.
     */
    public ArrayList<Properties> getGST(LoggedInInfo loggedInInfo, String providerNo, String startDate, String endDate) {
        Properties props;
        ArrayList<Properties> list = new ArrayList<Properties>();
        // First find all the billing_no referring to the selected provider_no, once each.
        Set<Integer> billno = new LinkedHashSet<Integer>();
        for (BillingONExt e : dao.find("provider_no", providerNo)) {
            billno.add(e.getBillingNo());
        }

        // The ext lookup treats its end as exclusive, so ask up to the day after the last reported day.
        Date start = ConversionUtils.fromDateString(startDate);
        Date endExclusive = ConversionUtils.fromDateString(endDate);
        if (endExclusive != null) {
            Calendar cal = Calendar.getInstance();
            cal.setTime(endExclusive);
            cal.add(Calendar.DAY_OF_MONTH, 1);
            endExclusive = cal.getTime();
        }

        // For every bill the providers is involved with, search the gst value, date, demo no within the chosen dates
        for (Integer billingNo : billno) {
            BillingONCHeader1 header = billingONCHeader1Dao.find(billingNo);
            if (header == null || header.isDeleted() || header.getPayProgram() == null
                    || !header.getPayProgram().matches(BillingOnConstants.BILLINGMATCHSTRING_3RDPARTY)) {
                continue;
            }
            BillingONExt gst = null;
            BillingONExt total = null;
            // Active rows are ordered by invoice precedence and then ID (newest last).
            for (BillingONExt row : dao.getBillingExtItems(billingNo.toString())) {
                if ("gst".equals(row.getKeyVal())) gst = row;
                if ("total".equals(row.getKeyVal())) total = row;
            }
            if (gst == null || gst.getDateTime() == null
                    || (start != null && gst.getDateTime().before(start))
                    || (endExclusive != null && !gst.getDateTime().before(endExclusive))) continue;

            props = new Properties();
            props.setProperty("gst", gst.getValue());
            props.setProperty("date", ConversionUtils.toDateString(gst.getDateTime()));
            props.setProperty("demographic_no", String.valueOf(gst.getDemographicNo()));
            Demographic demo = demographicManager.getDemographic(loggedInInfo, gst.getDemographicNo());
            if (demo != null) props.setProperty("name", demo.getFirstName() + " " + demo.getLastName());
            if (total != null) props.setProperty("total", total.getValue());
            list.add(props);
        }
        return list;
    }

    public String getGstFlag(String code, String date) {
        for (BillingService bs : billingServiceDao.findGst(code, ConversionUtils.fromDateString(date))) {
            return ConversionUtils.toBoolString(bs.getGstFlag());
        }
        return "";
    }
}
