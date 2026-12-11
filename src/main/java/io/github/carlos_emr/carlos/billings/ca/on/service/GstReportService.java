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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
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
        ArrayList<Properties> list = new ArrayList<>();
        Date start;
        Date endExclusive;
        try {
            LocalDate firstDay = LocalDate.parse(BillingDates.normalizeIsoDateText(startDate, "report start date"));
            LocalDate lastDay = LocalDate.parse(BillingDates.normalizeIsoDateText(endDate, "report end date"));
            ZoneId zone = ZoneId.systemDefault();
            start = Date.from(firstDay.atStartOfDay(zone).toInstant());
            endExclusive = Date.from(lastDay.plusDays(1).atStartOfDay(zone).toInstant());
        } catch (IllegalArgumentException e) {
            // A report requires both dates. A missing or invalid date must never widen its scope.
            return list;
        }

        Set<Integer> billingNumbers = new LinkedHashSet<>();
        for (BillingONExt provider : dao.find("provider_no", providerNo)) {
            billingNumbers.add(provider.getBillingNo());
        }

        for (Integer billingNo : billingNumbers) {
            BillingONCHeader1 header = billingONCHeader1Dao.find(billingNo);
            if (header == null || header.isDeleted() || header.getPayProgram() == null
                    || !header.getPayProgram().matches(BillingOnConstants.BILLINGMATCHSTRING_3RDPARTY)) {
                continue;
            }
            Properties row = reportRow(loggedInInfo, billingNo, start, endExclusive);
            if (row != null) {
                list.add(row);
            }
        }
        return list;
    }

    private Properties reportRow(LoggedInInfo loggedInInfo, Integer billingNo, Date start, Date endExclusive) {
        BillingONExt gst = null;
        BillingONExt total = null;
        // Within the selected window, prefer invoice rows, then the highest ID.
        for (BillingONExt row : dao.getBillingExtItems(billingNo.toString())) {
            Date timestamp = row.getDateTime();
            if (timestamp == null || timestamp.before(start) || !timestamp.before(endExclusive)) {
                continue;
            }
            if ("gst".equals(row.getKeyVal())) {
                gst = row;
            } else if ("total".equals(row.getKeyVal())) {
                total = row;
            }
        }
        if (gst == null) {
            return null;
        }

        Properties props = new Properties();
        props.setProperty("gst", Objects.toString(gst.getValue(), ""));
        props.setProperty("date", ConversionUtils.toDateString(gst.getDateTime()));
        props.setProperty("demographic_no", String.valueOf(gst.getDemographicNo()));
        Demographic demo = demographicManager.getDemographic(loggedInInfo, gst.getDemographicNo());
        if (demo != null) {
            props.setProperty("name", demo.getFirstName() + " " + demo.getLastName());
        }
        if (total != null) {
            props.setProperty("total", Objects.toString(total.getValue(), ""));
        }
        return props;
    }

    public String getGstFlag(String code, String date) {
        for (BillingService bs : billingServiceDao.findGst(code, ConversionUtils.fromDateString(date))) {
            return ConversionUtils.toBoolString(bs.getGstFlag());
        }
        return "";
    }
}
