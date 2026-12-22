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
package io.github.carlos_emr.carlos.form.pageUtil;

import io.github.carlos_emr.carlos.form.structured.specialized.RhForm;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.gate.FormViewRoutes;
import io.github.carlos_emr.carlos.form.gate.FormViewVersionValidator;
import io.github.carlos_emr.carlos.form.structured.controller.NativeFormController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Replaces the legacy public {@code forwardname.jsp} helper.
 *
 * @since 2026-04-15
 */
public class FormForwardNamed2Action extends ActionSupport {

    private SecurityInfoManager securityInfoManager =
            SpringUtils.getBean(SecurityInfoManager.class);
    private final FormViewVersionValidator versions = new FormViewVersionValidator();

    @Override
    public String execute() throws ServletException, IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(
                loggedInInfo, "_eChart", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }

        String formLink = request.getParameter("form_link");
        String demographicNo = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter("demographic_no"));
        String internalView = FormViewRoutes.resolveInternalViewFromFormLink(formLink);
        if (internalView == null) {
            MiscUtils.getLogger().warn( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    "form/forwardname: blocked invalid form_link parameter: {}",
                    LogSafe.sanitize(formLink));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form link");
            return NONE;
        }
        if (demographicNo == null) {
            MiscUtils.getLogger().warn( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    "form/forwardname: blocked invalid demographic_no parameter: {}",
                    LogSafe.sanitize(request.getParameter("demographic_no")));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic number");
            return NONE;
        }
        // Many of the original pages read the chart and the saved row by plain SQL and ask only for the general form
        // right. A chart that is closed for this clinician has to be refused here, before any of them runs.
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_form", SecurityInfoManager.READ);

        // Redisplay through the same FORWARD filters as a newly opened form.
        // An INCLUDE bypasses CSRFGuard script injection, leaving the next Save
        // without its token. Keep the HTML media type explicit as well.
        response.setContentType("text/html;charset=UTF-8");
        if ("true".equals(request.getParameter("saved"))) {
            forwardSaved(request, response, formLink, demographicNo);
            return NONE;
        }

        return redisplay(request, response, loggedInInfo, internalView, demographicNo);
    }

    private static void forwardSaved(HttpServletRequest request, HttpServletResponse response, String formLink,
                                     String demographicNo) throws ServletException, IOException {
        String formId = request.getParameter("formId");
        if (formId == null || !formId.matches("[1-9]\\d{0,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        // The successful POST redirects here. Refresh its own chart before redisplaying
        // the saved record, without another POST or a full chart reload that loses drafts.
        String appointment = request.getParameter("appointmentNo");
        String context = appointment != null && appointment.matches("[1-9]\\d{0,8}")
                ? "&appointmentNo=" + appointment : "";
        request.setAttribute("savedFormUrl", request.getContextPath() + "/form/forwardname?form_link="
                + URLEncoder.encode(formLink, StandardCharsets.UTF_8)
                + "&demographic_no=" + demographicNo + "&formId=" + formId + context);
        request.getRequestDispatcher("/WEB-INF/jsp/form/formSaved.jsp").forward(request, response);
    }

    private String redisplay(HttpServletRequest request, HttpServletResponse response, LoggedInInfo loggedInInfo,
                             String internalView, String demographicNo) throws ServletException, IOException {
        // The post-save redisplay dispatches straight to the JSP. Check typed forms before rendering.
        if (internalView.endsWith(".jsp")) {
            String view = internalView.substring(internalView.lastIndexOf('/') + 1, internalView.lastIndexOf('.'));
            versions.requireReadable(view, loggedInInfo, demographicNo, request.getParameter("formId"));
            boolean nativeView;
            try {
                var result = RhForm.open(request, response, loggedInInfo, view, demographicNo);
                if (result == RhForm.Response.JSON) return NONE;
                if (result == RhForm.Response.VIEW) {
                    request.getRequestDispatcher(SpecializedForms.VIEW).forward(request, response);
                    return NONE;
                }
                nativeView = NativeFormController.open(request, response, loggedInInfo, view, demographicNo);
            } catch (SecurityException denied) {
                throw denied;
            } catch (IOException | RuntimeException failure) {
                if (!(failure instanceof IOException)
                        || !SpringUtils.getBean(RemovedForms.class).explainUninstalled(request, response, "/form/" + view)) {
                    NativeFormController.reject(request, response, failure);
                }
                return NONE;
            }
            if (nativeView) {
                // Keep the chart-refresh interstitial and the FORWARD CSRFGuard filters. The
                // original request already has the patient parameter, so do not duplicate it.
                if (response.isCommitted()) return NONE;
                request.getRequestDispatcher(NativeFormController.VIEW).forward(request, response);
                return NONE;
            }
        }
        if (request.getServletContext().getResource(internalView) == null) {
            // The page can be gone because an installed form replaced it. The records are not.
            String action = "form/" + internalView.substring(internalView.lastIndexOf('/') + 1, internalView.lastIndexOf('.'));
            if (!SpringUtils.getBean(RemovedForms.class).explainPage(request, response, "/" + action, FormViewRoutes.isOriginalView(action))) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
            return NONE;
        }
        request.getRequestDispatcher(internalView + "?demographic_no=" + demographicNo)
                .forward(request, response);
        return NONE;
    }
}
