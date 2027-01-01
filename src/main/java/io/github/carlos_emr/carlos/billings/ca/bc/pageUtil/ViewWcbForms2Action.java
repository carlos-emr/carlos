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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * View gate for {@code billing/CA/BC/wcbForms.jsp}. Enforces
 * billing read privilege and patient record access before forwarding to the
 * JSP at its {@code /WEB-INF/jsp/} location. Created as part of the BC
 * billing migration to gate direct-access paths behind Struts2 actions.
 * Returns 404 on non-BC deployments before the view queries the BC-only {@code wcb} table.
 *
 * @since 2026-04-13
 */
public final class ViewWcbForms2Action extends ActionSupport {

    public static final String PATIENT_ATTRIBUTE = "wcbPatientNo";

    private final SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    /**
     * Enforces the gate contract (privilege and POST-only where applicable) and
     * forwards to the JSP configured as the Struts {@code success} result. See the
     * class-level Javadoc for the exact privilege requirement.
     *
     * @return the Struts result string
     * @throws Exception if the underlying Struts framework signals an error
     * @since 2026-04-13
     */
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        if (!BcBillingRequestGuards.requireBcProvince(ServletActionContext.getResponse())) {
            return NONE;
        }

        // The list displays the patient's diagnoses and fee codes before a report is opened.
        String[] ids = request.getParameterValues("demographicNo");
        String raw = ids != null && ids.length == 1 ? ids[0] : null;
        // BC billing also accepts short, zero-padded legacy numbers when opening a bill.
        int patient = raw != null && raw.matches("[0-9]{1,9}")
                ? Integer.parseInt(raw) : BillingCreateBilling2Action.positiveId(raw);
        if (patient <= 0) {
            ServletActionContext.getResponse().sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String patientNo = Integer.toString(patient);
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, patientNo, "_billing", "r");
        request.setAttribute(PATIENT_ATTRIBUTE, patientNo);
        return SUCCESS;
    }
}
