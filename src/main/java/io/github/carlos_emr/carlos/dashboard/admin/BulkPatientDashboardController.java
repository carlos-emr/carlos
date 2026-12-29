/**
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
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
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.dashboard.admin;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

import io.github.carlos_emr.carlos.dashboard.handler.DemographicPatientStatusRosterStatusHandler;
import io.github.carlos_emr.carlos.dashboard.handler.DiseaseRegistryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.ExcludeDemographicHandler;
import io.github.carlos_emr.carlos.dashboard.handler.MessageHandler;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;

import io.github.carlos_emr.carlos.utility.LogSafe;

@PageController
public class BulkPatientDashboardController extends PageSupport {
    private static Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;

    private final DashboardManager dashboardManager;

    private ExcludeDemographicHandler excludeDemographicHandler = new ExcludeDemographicHandler();

    private DiseaseRegistryHandler diseaseRegistryHandler = new DiseaseRegistryHandler();

    private DemographicPatientStatusRosterStatusHandler demographicPatientStatusRosterStatusHandler = new DemographicPatientStatusRosterStatusHandler();

    private MessageHandler messageHandler = new MessageHandler();

    
    private static final ObjectMapper objectMapper = new ObjectMapper();

    public BulkPatientDashboardController(SecurityInfoManager securityInfoManager, DashboardManager dashboardManager) {
        this.securityInfoManager = securityInfoManager;
        this.dashboardManager = dashboardManager;
    }

    @RequestMapping(path = "/web/dashboard/display/BulkPatientAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "unauthorized", view = "/WEB-INF/jsp/error/securityError.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/failure.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        String method = request.getParameter("method");
        if ("addToDiseaseRegistry".equals(method)) {
            return addToDiseaseRegistry(request, response);
        } else if ("getICD9Description".equals(method)) {
            return getICD9Description(request, response);
        } else if ("setPatientsInactive".equals(method)) {
            return setPatientsInactive(request, response);
        }
        return excludePatients(request, response);
    }

    public String excludePatients(HttpServletRequest request, HttpServletResponse response) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.WRITE, null)) {
            logger.info("Provider {} does not have write permission on _demographic sec object", getProviderNo(loggedInInfo));
            return "unauthorized";
        }

        if (!isPostRequest(request, response)) return NONE;

        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String patientIdsParam = request.getParameter("patientIds");
        String indicatorIdString = request.getParameter("indicatorId");

        int indicatorId;
        try {
            indicatorId = Integer.parseInt(indicatorIdString);
        } catch (NumberFormatException exception) {
            logger.error("Could not parse indicator id from: {}", LogSafe.sanitize(indicatorIdString), exception);
            return null;
        }

        List<Integer> patientIdList = parsePatientIds(patientIdsParam);
        List<Integer> authorizedPatientIds = filterAuthorizedPatients(
                loggedInInfo, patientIdList, "_demographic", SecurityInfoManager.WRITE);
        if (authorizedPatientIds.size() < patientIdList.size()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }

        excludeDemographicHandler.setLoggedinInfo(loggedInInfo);
        String indicatorName = excludeDemographicHandler.getDrilldownIdentifier(
                indicatorId);
        List<Integer> excludedPatientIds = excludeDemographicHandler.excludeDemoIds(authorizedPatientIds, indicatorName);
        if (excludedPatientIds.isEmpty()) return null;

        String subject = "Patient exclusion report.";
        String message = "Excluded patient demographic_no {" + excludedPatientIds +
                "} from indicator {" + indicatorName + "}";

        ReportDelivery delivery = reportBulkChange(loggedInInfo, providerNo, subject, message);
        // The indicator name is sanitized. The two counts are ints, never request text: the rule follows
        // the request's patient ids through the report's message into the delivery that counts it.
        // nosemgrep: carlos.crlf-injection-logs
        logger.info("Bulk exclusion notification for indicator {} reached {} of {} provider(s)",
                LogSafe.sanitize(indicatorName), delivery.reached(), delivery.addressed());

        return null;
    }

    private String getICD9Code(HttpServletRequest request) {
        return request.getParameter("dxUpdateICD9Code");
    }

    public String addToDiseaseRegistry(HttpServletRequest request, HttpServletResponse response) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo,
                "_dxresearch", SecurityInfoManager.WRITE, null)) {
            if (loggedInInfo != null && loggedInInfo.getLoggedInProvider() != null) {
                logger.info("Provider " + loggedInInfo.getLoggedInProvider().getProviderNo() + " does not have write permission on _dxresearch sec object");
            }
            return "unauthorized";
        }

        if (!isPostRequest(request, response)) return NONE;

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String icd9code = getICD9Code(request);

        String patientIdsParam = request.getParameter("patientIds");
        List<Integer> patientIdList = parsePatientIds(patientIdsParam);
        List<Integer> authorizedPatientIds = filterAuthorizedPatients(
                loggedInInfo, patientIdList, "_dxresearch", SecurityInfoManager.WRITE);
        if (authorizedPatientIds.size() < patientIdList.size()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }

        String ip = request.getRemoteAddr();
        List<Integer> addedPatientIds = new ArrayList<>();
        for (int patientId : authorizedPatientIds) {

            Integer drId = diseaseRegistryHandler.addToDiseaseRegistry(
                    patientId,
                    icd9code,
                    providerNo
            );
            if (drId != null) {
                addedPatientIds.add(patientId);
                LogAction.addLog(providerNo, LogConst.ADD, "DX", drId.toString(), ip, Integer.toString(patientId));
            }
        }

        if (addedPatientIds.isEmpty()) return null;

        String subject = "Bulk addition to disease registry report.";
        String message = "Added ICD9 code {" + icd9code +
                "} to disease registry for patient demographic_no {" + addedPatientIds + "}" +
                " with provider no {" + providerNo + "}";

        ReportDelivery delivery = reportBulkChange(loggedInInfo, providerNo, subject, message);
        logger.info("Bulk disease registry addition notification for ICD9 code {} reached {} of {} provider(s)", LogSafe.sanitize(icd9code), delivery.reached(), delivery.addressed()); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

        return null;
    }

    public String getICD9Description(HttpServletRequest request, HttpServletResponse response) {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_dxresearch", SecurityInfoManager.READ, null)) {
            logger.warn("Provider does not have read permission on _dxresearch sec object");
            return "unauthorized";
        }
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        String icd9code = getICD9Code(request);
        String description = diseaseRegistryHandler.getDescription(icd9code);

        ObjectNode jsonObject = objectMapper.createObjectNode();
        jsonObject.put("icd9code", icd9code);
        jsonObject.put("description", description);

        try {
            objectMapper.writeValue(response.getWriter(), jsonObject);
            response.setStatus(HttpServletResponse.SC_OK);
        } catch (IOException e) {
            logger.error("Error generating JSON response", e);
            return "error";
        }

        return null;
    }

    public String setPatientsInactive(HttpServletRequest request, HttpServletResponse response) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = getProviderNo(loggedInInfo);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.WRITE, null)) {
            logger.info("Provider " + providerNo + " does not have write permission on _demographic sec object");
            return "unauthorized";
        }

        if (!isPostRequest(request, response)) return NONE;

        String patientIdsParam = request.getParameter("patientIds");
        List<Integer> patientIdList = parsePatientIds(patientIdsParam);
        List<Integer> authorizedPatientIds = filterAuthorizedPatients(
                loggedInInfo, patientIdList, "_demographic", SecurityInfoManager.WRITE);
        if (authorizedPatientIds.size() < patientIdList.size()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }

        demographicPatientStatusRosterStatusHandler.setLoggedinInfo(loggedInInfo);

        String ip = request.getRemoteAddr();
        List<Integer> inactivePatientIds = new ArrayList<>();
        boolean allUpdated = true;
        for (int patientId : authorizedPatientIds) {
            if (!Boolean.TRUE.equals(demographicPatientStatusRosterStatusHandler.setPatientStatusInactive("" + patientId))) {
                allUpdated = false;
                continue;
            }
            inactivePatientIds.add(patientId);
            LogAction.addLog(providerNo, LogConst.UPDATE, LogConst.CON_DEMOGRAPHIC, "" + patientId, ip, "" + patientId, "patient_status: IN");
        }

        if (!inactivePatientIds.isEmpty()) {
            String subject = "Report on bulk setting of patients to inactive.";
            String message = "Patient charts with demographic_no(s) {" + inactivePatientIds +
                    "} have been set inactive by: " + loggedInInfo.getLoggedInProvider().getFormattedName();
            ReportDelivery delivery = reportBulkChange(loggedInInfo, providerNo, subject, message);
            logger.info("Bulk patient status change notification for {} patient(s) reached {} of {} provider(s)",
                    inactivePatientIds.size(), delivery.reached(), delivery.addressed());
        }
        if (!allUpdated) response.setStatus(HttpServletResponse.SC_BAD_REQUEST);

        return null;
    }

    /** Refuses unsupported methods before any selected-patient mutation. */
    private boolean isPostRequest(HttpServletRequest request, HttpServletResponse response) {
        if ("POST".equals(request.getMethod())) return true;
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return false;
    }

    /**
     * Parses a comma-separated string of patient IDs into a list of integers.
     * Accepts both bare comma-separated values (e.g. "1,2,3") and bracket-wrapped
     * JSON-style arrays (e.g. "[1,2,3]"). Invalid (non-integer) entries are skipped.
     *
     * @param input the raw patient IDs string from the request parameter
     * @return List of parsed patient IDs; empty list if input is null, empty, or unparseable
     */
    private static List<Integer> parsePatientIds(String input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }

        String stripped = input.strip();
        if (stripped.startsWith("[")) {
            stripped = stripped.substring(1);
        }
        if (stripped.endsWith("]")) {
            stripped = stripped.substring(0, stripped.length() - 1);
        }

        List<Integer> ids = new ArrayList<>();
        for (String token : stripped.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                ids.add(Integer.parseInt(trimmed));
            } catch (NumberFormatException _) {
                logger.warn("Skipping non-integer patient ID: {}", LogSafe.sanitize(trimmed));
            }
        }
        return ids;
    }

    private List<Integer> filterAuthorizedPatients(LoggedInInfo loggedInInfo,
                                                   List<Integer> requestedIds,
                                                   String securityObject,
                                                   String privilege) {
        if (requestedIds.isEmpty()) {
            return requestedIds;
        }
        Set<Integer> allowed = ReportCohortAccessResolver.withSecurityManager(securityInfoManager)
                .filterAllowedDemographics(loggedInInfo, requestedIds, securityObject, privilege);
        List<Integer> filtered = new ArrayList<>(allowed.size());
        for (Integer id : requestedIds) {
            if (allowed.contains(id)) {
                filtered.add(id);
            }
        }
        return filtered;
    }

    private String getProviderNo(LoggedInInfo loggedInInfo) {
        String providerNo = null;
        if (loggedInInfo != null) {
            providerNo = loggedInInfo.getLoggedInProviderNo();
        }
        return providerNo;
    }

    private String getMRP(LoggedInInfo loggedInInfo) {
        return dashboardManager.getRequestedProviderNo(loggedInInfo);
    }

    /**
     * Sends the report of a bulk change to the provider who made it and, when it is someone else
     * (an MOA working a doctor's dashboard), to the provider whose dashboard it is. The report names
     * the patients by demographic number and links none of them.
     *
     * <p>A provider who is no longer active cannot receive a message and is left out (#6934), so the
     * result counts the providers the report actually reached: the log reports that, never that a
     * report was sent because one was asked for.</p>
     */
    private ReportDelivery reportBulkChange(LoggedInInfo loggedInInfo, String providerNo, String subject,
                                            String message) {
        int addressed = 1;
        int reached = messageHandler.notifyProvider(subject, message, providerNo, null) ? 1 : 0;
        String mrp = getMRP(loggedInInfo);
        if (mrp != null && !mrp.equals(providerNo)) {
            addressed++;
            if (messageHandler.notifyProvider(subject, message, mrp, null)) {
                reached++;
            }
        }
        return new ReportDelivery(reached, addressed);
    }

    /** How many of the providers a bulk change report was addressed to received it. */
    private record ReportDelivery(int reached, int addressed) {
    }

}
