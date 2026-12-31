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

import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * View gate for {@code billing/CA/BC/billingCorrectionValid.jsp}. Enforces
 * {@code _billing} {@code w} privilege before forwarding to the
 * JSP at its {@code /WEB-INF/jsp/} location. Created as part of the BC
 * billing migration to gate direct-access paths behind Struts2 actions.
 *
 * <p>Hands the page the state of the invoice the correction started from (issue #7114), as
 * {@value #ROW_STATE_ATTRIBUTE}: the state the entry page posted. Missing or malformed state is refused. The page stages it with the correction, and the submit refuses the correction if
 * the invoice no longer has it. Accepts only POST, which is how the entry page sends it.</p>
 *
 * @since 2026-04-13
 */
public final class ViewBillingCorrectionValid2Action extends ActionSupport {

    /** Form field and request attribute carrying the invoice's state from the entry page. */
    public static final String ROW_STATE_ATTRIBUTE = "correctionRowState";

    private static final Pattern ROW_STATE = Pattern.compile("[0-9a-f]{64}");

    /** At most the ten digits of {@link Integer#MAX_VALUE}, the largest invoice number. */
    private static final Pattern INVOICE_NUMBER = Pattern.compile("[0-9]{1,10}");

    private final SecurityInfoManager securityInfoManager;
    private final BillingCorrectionSubmitService submitService;

    /**
     * Built by Struts' Spring object factory, which wires this constructor.
     *
     * @param securityInfoManager the privilege check
     * @param submitService resolves the stored patient of the invoice
     */
    public ViewBillingCorrectionValid2Action(SecurityInfoManager securityInfoManager,
                                             BillingCorrectionSubmitService submitService) {
        this.securityInfoManager = securityInfoManager;
        this.submitService = submitService;
    }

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
        if (!"POST".equals(request.getMethod())) {
            HttpServletResponse response = ServletActionContext.getResponse();
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        String rowState = request.getParameter(ROW_STATE_ATTRIBUTE);
        Integer invoice = invoiceNumber(request.getParameter("xml_billing_no"));
        if (invoice == null || rowState == null || !ROW_STATE.matcher(rowState).matches()) {
            ServletActionContext.getResponse().setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Integer patient = submitService.invoicePatient(invoice);
        if (patient == null || patient <= 0) {
            ServletActionContext.getResponse().setStatus(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, patient.toString(), "_billing", "w");
        request.setAttribute(ROW_STATE_ATTRIBUTE, rowState);
        return SUCCESS;
    }

    /**
     * Reads an invoice number as the correction pages send it.
     *
     * @param text the posted number
     * @return the number, or null when the text is not one (blank, not digits, or past
     *         {@link Integer#MAX_VALUE})
     */
    static Integer invoiceNumber(String text) {
        String trimmed = text == null ? "" : text.trim();
        if (!INVOICE_NUMBER.matcher(trimmed).matches()) {
            return null;
        }
        long number = Long.parseLong(trimmed);
        return number > Integer.MAX_VALUE ? null : (int) number;
    }
}
