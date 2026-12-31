/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.List;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Conditional-POST gate for {@code lab/LinkReq.jsp}. The JSP's scriptlet
 * performs DB mutations (linkDao.merge/persist or LabRequestReportLink save/update/delete) when a submit/action parameter is present. Enforces
 * {@code _lab} w privilege always, plus POST-only when the mutation
 * trigger is supplied (CSRF hardening). GET without trigger params is
 * allowed so the initial form renders via popup/navigation.
 *
 * <p>A report that is filed under a patient is linked only with a requisition of that patient: the
 * window lists that patient's requisitions, whatever patient the request names, and a choice of
 * another patient's requisition is not saved. A report without a patient has nothing to compare
 * with, so its window keeps every requisition. Nothing is saved for a request that does not name a
 * report exactly.</p>
 *
 * @since 2026-04-13
 */
public final class ViewLinkReq2Action extends ActionSupport {

    /** Request attribute: the patient whose requisitions the window lists; absent for a report without a patient. */
    public static final String REQUISITION_PATIENT = "requisitionPatient";

    /**
     * Request attribute: the chosen requisition is not one of the report's patient, or the request names no
     * report, so nothing may be saved.
     */
    public static final String REQUISITION_UNAVAILABLE = "requisitionUnavailable";

    /** The value of the choice that removes the link. */
    private static final String NO_REQUISITION = "-1";

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        // Require POST when mutation-trigger params are present. LinkReq.jsp runs
        // LabRequestReportLink.save/update/delete whenever linkReqId is non-empty,
        // so linkReqId is the true mutation trigger — gate it alongside the
        // conventional submit/action names.
        String linkReqId = request.getParameter("linkReqId");
        boolean hasMutationTrigger = request.getParameter("submit") != null
                || request.getParameter("action") != null
                || request.getParameter("method") != null
                || request.getParameter("linkChoice") != null
                || request.getParameter("buttonAction") != null
                || (linkReqId != null && !linkReqId.isEmpty());
        if (hasMutationTrigger && !"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        String labType = labType(request.getParameter("table"));
        int labNo = ConversionUtils.fromIntString(request.getParameter("rptid"));
        if (labType == null || labNo <= 0) {
            // The page and the database read both values less strictly, so nothing may be saved for a report
            // whose patient has not been looked up here.
            if (linkReqId != null && !linkReqId.isEmpty()) {
                request.setAttribute(REQUISITION_UNAVAILABLE, true);
            }
            return SUCCESS;
        }

        List<Integer> patients = reportPatients(labNo, labType);
        if (!patients.isEmpty()) {
            int named = ConversionUtils.fromIntString(request.getParameter("demographicNo"));
            request.setAttribute(REQUISITION_PATIENT,
                    Integer.toString(patients.contains(named) ? named : patients.getFirst()));
            if (linkReqId != null && !linkReqId.isEmpty() && !NO_REQUISITION.equals(linkReqId)
                    && patients.stream().noneMatch(patient -> isRequisitionOf(patient, linkReqId))) {
                request.setAttribute(REQUISITION_UNAVAILABLE, true);
            }
        }

        return SUCCESS;
    }

    /** The type under which a report of {@code table} is filed; null for any other table. */
    private static String labType(String table) {
        return switch (table) {
            case "hl7TextMessage" -> "HL7";
            case "labPatientPhysicianInfo" -> "CML";
            case null, default -> null;
        };
    }

    /** The patients a report is filed under; empty while nobody has matched it. */
    private static List<Integer> reportPatients(int labNo, String labType) {
        return SpringUtils.getBean(PatientLabRoutingDao.class).findByLabNoAndLabType(labNo, labType).stream()
                .map(PatientLabRouting::getDemographicNo)
                .filter(patient -> patient != null && patient > 0)
                .distinct().toList();
    }

    /**
     * Tells whether a choice of the window ({@code form:<table>:<id>} or {@code eform:<fid>:<fdid>})
     * is one that the window lists for {@code patient}.
     */
    private static boolean isRequisitionOf(Integer patient, String choice) {
        String[] parts = choice.split(":");
        if (parts.length < 3) {
            return false;
        }
        int id = ConversionUtils.fromIntString(parts[2]);
        if ("eform".equals(parts[0])) {
            EFormData requisition = SpringUtils.getBean(EFormDataDao.class).find(id);
            return requisition != null && patient.equals(requisition.getDemographicId());
        }
        if (!CarlosProperties.getInstance().isOntarioBillingRegion()) {
            return false;
        }
        FormsDao forms = SpringUtils.getBean(FormsDao.class);
        List<Object[]> requisitions = switch (parts[1]) {
            case "formLabReq07" -> forms.findIdFormCreatedAndPatientNameFromFormLabReq07(patient.toString());
            case "formLabReq10" -> forms.findIdFormCreatedAndPatientNameFromFormLabReq10(patient.toString());
            default -> List.of();
        };
        return requisitions.stream().anyMatch(row -> Integer.valueOf(id).equals(row[0]));
    }
}
