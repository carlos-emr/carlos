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


package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.LinkedList;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.util.Map;
import java.util.AbstractMap;
import java.util.Arrays;
import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.InvalidRuleDefinitionException;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.report.ClinicalReports.ClinicalReportManager;
import io.github.carlos_emr.carlos.report.ClinicalReports.Denominator;
import io.github.carlos_emr.carlos.report.ClinicalReports.Numerator;
import io.github.carlos_emr.carlos.report.ClinicalReports.ReportEvaluator;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.util.WebUtils;

@PageController
public class RunClinicalReportController extends PageSupport {

    /** Maximum number of {@code report_measurement*} columns accepted per clinical report run. */
    public static final int MAX_MEASUREMENT_FIELDS = 20;
    /** Maximum number of completed {@link ReportEvaluator} entries retained in the user's HTTP session. */
    public static final int MAX_SESSION_HISTORY_ENTRIES = 20;

    private final SecurityInfoManager securityInfoManager;

    public RunClinicalReportController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/RunClinicalReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/ClinicalReports.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_report", "r", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }

        String numeratorId = request.getParameter("numerator");
        String denominatorId = request.getParameter("denominator");

        String[] numeratorIds = new String[11];
        for (int x = 0; x < numeratorIds.length; x++) {
            numeratorIds[x] = request.getParameter("numerator" + x);
        }

        Numerator[] numerators = new Numerator[11];

        String includeNonPositiveResults = request.getParameter("includeNonPositiveResults");
        boolean inclNonPositiveResults = includeNonPositiveResults != null && "on".equals(includeNonPositiveResults);

        int maxNumerator = -1;

        if (!chosen(numeratorId) && !chosen(denominatorId) && Arrays.stream(numeratorIds).noneMatch(RunClinicalReportController::chosen)) {
            return SUCCESS;
        }
        if (!"POST".equals(request.getMethod())) {
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            response.setHeader("Allow", "POST");
            return NONE;
        }
        int measurementFieldCount = 0;
        for (Object paramKey : request.getParameterMap().keySet()) {
            String requestParam = (String) paramKey;
            if (requestParam.startsWith("report_measurement") && !"-1".equals(request.getParameter(requestParam))) {
                measurementFieldCount++;
                if (measurementFieldCount > MAX_MEASUREMENT_FIELDS) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                            "At most " + MAX_MEASUREMENT_FIELDS + " measurement fields may be requested");
                    return NONE;
                }
            }
        }
        ClinicalReportManager reports = ClinicalReportManager.getInstance();

        Denominator d = reports.getDenominatorById(denominatorId);
        if (d == null) {
            return unknownReport(request, "denominator", denominatorId);
        }
        if (d.hasReplaceableValues()) {
            d.setReplaceableValues(readReplaceableValues(request, "denominator", d.getReplaceableKeys()));
        }


        // FP for SSRF scanners (CodeQL java/Ssrf): numeratorId is used only as a lookup
        // key into the preloaded clinicalReports.xml config (reports.getNumeratorById).
        // The downstream URL opened by DroolsHelper.loadFromUrl is built from a server-
        // configured file path under the numerator entry, not from numeratorId itself.
        // User-controlled input cannot influence the URL target, only which preconfigured
        // numerator is selected. // lgtm[java/ssrf]
        Numerator n = reports.getNumeratorById(numeratorId); // nosemgrep: java.lang.security.audit.ssrf.ssrf-java
        if (n == null) {
            return unknownReport(request, "numerator", numeratorId);
        }
        request.setAttribute("numeratorId", numeratorId);
        request.setAttribute("denominatorId", denominatorId);
        if (!setNumeratorValues(request, "numerator", n)) {
            return SUCCESS;
        }

        for (int x = 0; x < 11; x++) {
            numerators[x] = reports.getNumeratorById(numeratorIds[x]);
            // An extra numerator left at "Select Below" posts an empty id; any other id must be listed.
            if (numerators[x] == null && chosen(numeratorIds[x])) {
                return unknownReport(request, "numerator" + x, numeratorIds[x]);
            }
            if (numerators[x] != null) {
                maxNumerator = x;
                request.setAttribute("numerator" + x + "Id", numeratorIds[x]);
                request.setAttribute("max_numerator", maxNumerator);
                if (!setNumeratorValues(request, "numerator" + x, numerators[x])) {
                    return SUCCESS;
                }
            }

        }


        request.setAttribute("max_numerator", maxNumerator);

        List<Map.Entry<String, String>> extraVal = null;
        for (Object params : request.getParameterMap().keySet()) {
            String requestParam = (String) params;
            if (requestParam.startsWith("report_measurement") && !"-1".equals(request.getParameter(requestParam))) {
                if (extraVal == null) {
                    extraVal = new LinkedList<>();
                }
                if (extraVal.size() >= MAX_MEASUREMENT_FIELDS) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                            "At most " + MAX_MEASUREMENT_FIELDS + " measurement fields may be requested");
                    return NONE;
                }
                Map.Entry<String, String> kv = new AbstractMap.SimpleEntry<>(requestParam, request.getParameter(requestParam));
                extraVal.add(kv);
                request.setAttribute(requestParam, request.getParameter(requestParam));
            }
        }


        request.setAttribute("showfields", chosenFields(request.getParameterValues("showfields")));

        //Need to change the out put fields here On the JSP use an getDisplay MEthod that checks for instance of.


        ReportEvaluator re = new ReportEvaluator();
        try {
            re.evaluate(LoggedInInfo.getLoggedInInfoFromSession(request), d, n, numerators, extraVal, inclNonPositiveResults);
        } catch (IllegalStateException e) {
            var refusal = ReportLimitNotice.find(e);
            if (refusal == null) {
                // Any other failure is a defect: rethrown, so the exception mapping logs it as an error
                // with its trace and an incident id, and renders the error page with status 500. That is
                // the mapping's one entry; the numerator or denominator that failed has already logged its
                // own error line for the query, so an unexpected failure leaves two error entries.
                throw e;
            }
            // A configured_report.* limit stopped the report. That is the user's to fix (narrow the
            // report, or ask for the limit to be raised), not a defect, so it is logged once, as a
            // warning without the trace, and is not rethrown. The user gets what the exception mapping
            // would render: the same error page, status 500 and an incident reference, plus the notice
            // naming the limit. The incident id is created here and logged with the warning, so a
            // reported reference still finds its log line.
            String incidentId = UUID.randomUUID().toString();
            MiscUtils.getLogger().warn("Clinical report refused by its {} limit of {} [incident {}]",
                    refusal.limit().setting(), refusal.value(), incidentId);
            ReportLimitNotice.publish(request, refusal.limit(), refusal.value());
            request.setAttribute(IncidentLog.ATTRIBUTE, incidentId);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return ERROR;
        }

        int num = re.getNumeratorCount();
        int denom = re.getDenominatorCount();
        MiscUtils.getLogger().debug("num " + num + " denom " + denom);
        float percentage = re.getPercentage();


        appendToHistory(request.getSession(), re);

        request.setAttribute("extraValues", extraVal);
        request.setAttribute("name", re.getName());
        request.setAttribute("numerator", Integer.toString(num));
        request.setAttribute("denominator", Integer.toString(denom));
        request.setAttribute("percentage", Integer.toString(Float.valueOf(percentage).intValue()));
        request.setAttribute("csv", re.getCSV());
        request.setAttribute("list", re.getReportResultList());
        request.setAttribute("outputfields", n.getOutputFields());
        request.setAttribute("includeNonPositiveResults", inclNonPositiveResults);

        return SUCCESS;
    }

    private boolean setNumeratorValues(HttpServletRequest request, String prefix, Numerator numerator) {
        if (numerator.hasReplaceableValues()) {
            numerator.setReplaceableValues(readReplaceableValues(request, prefix, numerator.getReplaceableKeys()));
        }
        try {
            numerator.validateReplaceableValues();
            return true;
        } catch (InvalidRuleDefinitionException e) {
            request.setAttribute("clinicalReportInvalidValue", Boolean.TRUE);
            MiscUtils.getLogger().warn("Invalid value for clinical report numerator {}", LogSafe.sanitize(numerator.getId()));
            return false;
        }
    }

    private Hashtable<String, String> readReplaceableValues(HttpServletRequest request, String prefix, String[] keys) {
        Hashtable<String, String> values = new Hashtable<>();
        if (keys == null) {
            return values;
        }
        for (String key : keys) {
            String parameter = prefix + "_" + key;
            String[] posted = request.getParameterValues(parameter);
            if (posted == null) {
                continue;
            }
            if (posted.length == 1) {
                values.put(key, posted[0]);
                request.setAttribute(parameter, posted[0]);
            } else {
                for (int index = 0; index < posted.length; index++) {
                    values.put(key + index, posted[index]);
                }
            }
        }
        return values;
    }

    /** Appends the completed report without modifying any history a page is already reading, bounded to MAX_SESSION_HISTORY_ENTRIES. */
    static void appendToHistory(HttpSession session, ReportEvaluator report) {
        synchronized (WebUtils.getSessionMutex(session)) {
            List<?> previous = (List<?>) session.getAttribute("ClinicalReports");
            ArrayList<Object> history = previous == null ? new ArrayList<>() : new ArrayList<>(previous);
            history.add(report);
            while (history.size() > MAX_SESSION_HISTORY_ENTRIES) {
                history.remove(0);
            }
            session.setAttribute("ClinicalReports", history); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- completed report and previous entries are computed server-side
        }
    }

    /** Whether a numerator or denominator was posted; "Select Below" posts an empty value. */
    static boolean chosen(String id) {
        return id != null && !id.isEmpty();
    }

    /**
     * A numerator or denominator id that is not a usable entry of ClinicalReports.xml (a stale page, or a
     * report removed from the file): the report page says so instead of failing, and the log names the
     * entry so an administrator can find it. The id names a report definition, not a patient.
     */
    private String unknownReport(HttpServletRequest request, String parameter, String id) {
        MiscUtils.getLogger().warn("Clinical report {} is not a usable entry of ClinicalReports.xml: {}", parameter,
                LogSafe.sanitize(id));
        request.setAttribute("clinicalReportUnknown", Boolean.TRUE);
        return SUCCESS;
    }

    /**
     * The "Fields to include" boxes that were ticked. With none ticked the browser sends no
     * {@code showfields} at all; the results table then has no extra columns rather than failing.
     */
    static String[] chosenFields(String[] posted) {
        return posted == null ? new String[0] : posted;
    }
}
