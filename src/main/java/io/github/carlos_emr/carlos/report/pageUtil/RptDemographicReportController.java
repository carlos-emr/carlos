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


package io.github.carlos_emr.carlos.report.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.report.data.AgeMonthsParser;
import io.github.carlos_emr.carlos.report.data.DemographicReportColumns;
import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.report.data.RptDemographicQuery2Builder;
import io.github.carlos_emr.carlos.report.data.RptDemographicQuery2Loader;
import io.github.carlos_emr.carlos.report.data.RptDemographicQuery2Saver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class RptDemographicReportController extends PageSupport {
    private static final Set<String> QUERY_CRITERIA_INTENTS = Set.of(
            "Run Query", "Save Query", "Add to Study", "Run Query And Save to Patient Set");

    private final SecurityInfoManager securityInfoManager;

    public RptDemographicReportController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/report/DemographicReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/ReportDemographicReport.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }

        RptDemographicReport2Form form = submittedForm(request);
        String query = form.getQuery();
        if (("Save Query".equals(query) || "Run Query And Save to Patient Set".equals(query))
                && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (query != null && QUERY_CRITERIA_INTENTS.contains(query)) {
            try {
                DemographicReportColumns.requireKnown(form.getSelect());
                AgeMonthsParser.requireDemographicBounds(form.getAge(), form.getStartYear(), form.getEndYear());
            } catch (IllegalArgumentException invalidCriteria) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidCriteria.getMessage());
                return NONE;
            }
        }
        return executeQuery(request, loggedInInfo, form, query);
    }

    private static RptDemographicReport2Form submittedForm(HttpServletRequest request) {
        RptDemographicReport2Form form = new RptDemographicReport2Form();
        form.setAge(text(request, "age"));
        form.setAgeStyle(text(request, "ageStyle"));
        form.setAsofDate(text(request, "asofDate"));
        form.setDemoIds(text(request, "demoIds"));
        form.setEndYear(text(request, "endYear"));
        form.setFirstName(text(request, "firstName"));
        form.setLastName(text(request, "lastName"));
        form.setOrderBy(text(request, "orderBy"));
        form.setPatientStatus(request.getParameterValues("patientStatus"));
        form.setProviderNo(request.getParameterValues("providerNo"));
        form.setQuery(text(request, "query"));
        form.setQueryName(text(request, "queryName"));
        form.setResultNum(text(request, "resultNum"));
        form.setRosterStatus(request.getParameterValues("rosterStatus"));
        form.setSavedQuery(text(request, "savedQuery"));
        form.setSelect(request.getParameterValues("select"));
        form.setSetName(text(request, "setName"));
        form.setSex(text(request, "sex"));
        form.setStartYear(text(request, "startYear"));
        form.setStudyId(text(request, "studyId"));
        return form;
    }

    private static String text(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values == null ? null : String.join(", ", values);
    }

    private String executeQuery(HttpServletRequest request, LoggedInInfo loggedInInfo, RptDemographicReport2Form form, String query) {
        String[] select = form.getSelect();
        String studyId = form.getStudyId();

        // Always pass the form to the JSP for repopulating field values
        request.setAttribute("formBean", form);

        if ("Run Query".equals(query)) {
            MiscUtils.getLogger().debug("run query");
            RptDemographicQuery2Builder demoQ = new RptDemographicQuery2Builder();
            ArrayList searchedArray = demoQ.buildQuery(loggedInInfo, form);
            auditListing(loggedInInfo, form, query, searchedArray.size());
            MiscUtils.getLogger().debug("searchArray size " + searchedArray.size());
            request.setAttribute("searchedArray", searchedArray);
            request.setAttribute("selectArray", select);
            request.setAttribute("studyId", studyId);
        } else if ("Save Query".equals(query)) {
            RptDemographicQuery2Saver demoS = new RptDemographicQuery2Saver();
            demoS.saveQuery(form);
        } else if ("Load Query".equals(query)) {
            RptDemographicQuery2Loader demoL = new RptDemographicQuery2Loader();
            RptDemographicReport2Form dRF = demoL.queryLoader(form);
            request.setAttribute("formBean", dRF);
        } else if ("Add to Study".equals(query)) {
            RptDemographicQuery2Builder demoQ = new RptDemographicQuery2Builder();
            ArrayList searchedArray = demoQ.buildQuery(loggedInInfo, form);
            auditListing(loggedInInfo, form, query, searchedArray.size());
            request.setAttribute("searchedArray", searchedArray);
            request.setAttribute("selectArray", select);
            request.setAttribute("studyId", studyId);
            return "addToStudy";
        } else if ("Run Query And Save to Patient Set".equals(query)) {
            MiscUtils.getLogger().debug("run query and save to patient set");
            RptDemographicQuery2Builder demoQ = new RptDemographicQuery2Builder();
            ArrayList searchedArray = demoQ.buildQuery(loggedInInfo, form);
            auditListing(loggedInInfo, form, query, searchedArray.size());

            if (select != null && select.length > 0 && select[0].equals("demographic_no")) {
                DemographicSets demoSet = new DemographicSets();


                List<String> theDemos = new ArrayList<String>();
                for (int x = 0; x < searchedArray.size(); x++) {
                    ArrayList<String> row = (ArrayList<String>) searchedArray.get(x);
                    theDemos.add(row.get(0));
                }
                demoSet.addDemographicSet(form.getSetName(), theDemos);
            }

            MiscUtils.getLogger().debug("searchArray size " + searchedArray.size());
            request.setAttribute("searchedArray", searchedArray);
            request.setAttribute("selectArray", select);
            request.setAttribute("studyId", studyId);
        }

        return SUCCESS;
    }

    /** The most ids of the Demographic IDs criterion copied into one audit row. */
    private static final int MAX_AUDITED_IDS = 200;

    /** A report column key as the page's checkboxes post it; anything else is not copied into the audit row. */
    private static final java.util.regex.Pattern COLUMN_KEY = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,40}");

    /**
     * Audits one run of the report: a listing of patients (ids, names, whatever columns were
     * ticked) was produced for this user. One row per run, never one per listed patient; it is
     * therefore not filed under a patient, but names the Demographic IDs criterion when one was
     * given, the columns listed and the number of patients returned. Criteria that are patient
     * text (a first or last name) are not copied. Best effort, like the sibling export audit of
     * Patient List by Appointment Time: the listing is shown whether or not the row is stored.
     */
    private void auditListing(LoggedInInfo loggedInInfo, RptDemographicReport2Form form, String run, int rows) {
        StringBuilder data = new StringBuilder("run=").append(run).append("; columns=");
        String[] select = form.getSelect();
        boolean first = true;
        for (String column : select == null ? new String[0] : select) {
            if (column != null && COLUMN_KEY.matcher(column).matches()) {
                data.append(first ? "" : ",").append(column);
                first = false;
            }
        }
        // The form's parser turns an empty token (", " between two ids) into 0: not a patient.
        List<Integer> ids = new ArrayList<>();
        for (Integer id : form.getDemographicIds()) {
            if (id != null && id > 0) {
                ids.add(id);
            }
        }
        if (!ids.isEmpty()) {
            data.append("; demographicIds=");
            for (int i = 0; i < ids.size() && i < MAX_AUDITED_IDS; i++) {
                data.append(i == 0 ? "" : ",").append(ids.get(i));
            }
            if (ids.size() > MAX_AUDITED_IDS) {
                data.append(",(+").append(ids.size() - MAX_AUDITED_IDS).append(" more)");
            }
        }
        data.append("; rows=").append(rows);
        LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_DEMOGRAPHIC_REPORT, null, null, data.toString());
    }
}
