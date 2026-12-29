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


/*
 * PreventionReportController.java
 *
 * Created on May 30, 2005, 7:52 PM
 */

package io.github.carlos_emr.carlos.prevention.pageUtil;


import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Hashtable;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.time.DateUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.prevention.reports.PreventionReport;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReportFactory;
import io.github.carlos_emr.carlos.report.data.RptDemographicQueryBuilder;
import io.github.carlos_emr.carlos.report.data.RptDemographicQueryLoader;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * @author Jay Gallagher
 */

@PageController
public class PreventionReportController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static Logger log = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public PreventionReportController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public PreventionReportController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/prevention/PreventionReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/prevention/PreventionReporting.jsp")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }

        if (patientSet == null) patientSet = request.getParameter("patientSet");
        if (prevention == null) prevention = request.getParameter("prevention");
        if (asofDate == null) asofDate = request.getParameter("asofDate");

        // This action is both the GET view for the Ontario prevention-report page and the
        // report runner. The initial navigation has no selections, and the form uses "-1"
        // for its two placeholder options. Do not send either case through the saved-query
        // loader, which requires a numeric database id and otherwise turns the page load into
        // the generic HTTP-200 "CARLOS Error: 0" response.
        if (!hasValidPatientSet(patientSet) || prevention == null || "-1".equals(prevention)) {
            return SUCCESS;
        }

        PreventionReport report = PreventionReportFactory.getPreventionReport(prevention);
        if (report == null) {
            return SUCCESS;
        }

        Date asDate = UtilDateUtilities.getDateFromString(asofDate, "yyyy-MM-dd");

        RptDemographicReport2Form frm = new RptDemographicReport2Form();
        frm.setSavedQuery(patientSet);
        RptDemographicQueryLoader demoL = new RptDemographicQueryLoader();
        frm = demoL.queryLoader(frm);
        frm.addDemoIfNotPresent();
        frm.setAsofDate(asofDate);
        RptDemographicQueryBuilder demoQ = new RptDemographicQueryBuilder();
        // Use the overload without asofRosterDate so results are based on the demographic query and
        // asofDate only. The overload that accepts an asofRosterDate may additionally apply a post-query
        // rostering filter (skipping non-rostered patients) when an as-of roster date is provided and at
        // least one provider filter is specified.
        ArrayList<ArrayList<String>> list = demoQ.buildQuery(loggedInInfo, frm);

        // only a collection size is logged; it cannot contain control characters.
        // nosemgrep: carlos.crlf-injection-logs
        log.debug("set size " + list.size());

        if (asDate == null) {
            // An empty as-of field means today, as a calendar date like a typed one. The reports derive
            // their due and cutoff days from it and compare them with prevention dates read at midnight,
            // so this moment's time of day would turn a test on the cutoff day into "Overdue".
            asDate = DateUtils.truncate(new Date(), Calendar.DAY_OF_MONTH);
        }
        request.setAttribute("asDate", asDate);

        if ("ChildImmunizations".equals(prevention)) {
            request.setAttribute("ReportType", prevention);
        }

        Hashtable h;
        try {
            h = report.runReport(loggedInInfo, list, asDate);
        } catch (io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException review) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            request.setAttribute("preventionDateReview", true);
            return SUCCESS;
        }
        request.setAttribute("preventionEligibilityReview",
                parseCount(h.get(PreventionReport.ELIGIBILITY_REVIEW_COUNT)) > 0);
        request.setAttribute("up2date", h.get("up2date"));
        request.setAttribute("percent", h.get("percent"));
        request.setAttribute("percentWithGrace", h.get("percentWithGrace"));
        request.setAttribute("returnReport", h.get("returnReport"));
        request.setAttribute("inEligible", h.get("inEligible"));
        // The page lists each row with its patient's record. The records are looked up here, once
        // per row as the page did, so that a row whose patient record is not found can be counted
        // before the page writes its notice: the page used to skip such a row with a log line.
        java.util.Map<Integer, Demographic> reportDemographics = new java.util.HashMap<>();
        int unreadablePatients = parseCount(h.get(PreventionReport.UNREADABLE_COUNT));
        Object returnReport = h.get("returnReport");
        if (returnReport instanceof java.util.List<?> rows) {
            DemographicData demographicData = new DemographicData();
            for (Object row : rows) {
                if (!(row instanceof PreventionReportDisplay display) || display.demographicNo == null) {
                    continue;
                }
                Demographic demographic = demographicData.getDemographic(loggedInInfo, display.demographicNo.toString());
                if (demographic != null) {
                    reportDemographics.put(display.demographicNo, demographic);
                } else {
                    log.warn("Prevention report: no patient record for demographicNo={}",
                            LogSafe.sanitize(display.demographicNo.toString()));
                    if (!display.isUnreadable()) {
                        unreadablePatients++;
                    }
                }
            }
        }
        request.setAttribute("reportDemographics", reportDemographics);
        // Above zero when some charts could not be read: the page then says, above the totals,
        // that the report is incomplete and for how many patients.
        request.setAttribute("unreadablePatients", String.valueOf(unreadablePatients));
        request.setAttribute("eformSearch", h.get("eformSearch"));
        request.setAttribute("followUpType", h.get("followUpType"));
        request.setAttribute("BillCode", h.get("BillCode"));

        request.setAttribute("prevType", prevention);
        request.setAttribute("patientSet", patientSet);
        request.setAttribute("prevention", prevention);

        log.debug("setting prevention type to {}", LogSafe.sanitize(prevention));

        return SUCCESS;
    }

    private static int parseCount(Object count) {
        try {
            return count == null ? 0 : Integer.parseInt(count.toString());
        } catch (NumberFormatException _) {
            return 0;
        }
    }

    private static boolean hasValidPatientSet(String patientSet) {
        try {
            return Integer.parseInt(patientSet) > 0;
        } catch (NumberFormatException _) {
            return false;
        }
    }

    @FormField
    private String patientSet;
    @FormField
    private String prevention;
    @FormField
    private String asofDate;

    public String getPatientSet() {
        return patientSet;
    }

    public void setPatientSet(String patientSet) {
        this.patientSet = patientSet;
    }

    public String getPrevention() {
        return prevention;
    }

    public void setPrevention(String prevention) {
        this.prevention = prevention;
    }

    public String getAsofDate() {
        return asofDate;
    }

    public void setAsofDate(String asofDate) {
        this.asofDate = asofDate;
    }
}
