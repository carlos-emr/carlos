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

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Properties;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.gate.FormViewRoutes;
import io.github.carlos_emr.carlos.form.gate.FormViewVersionValidator;
import io.github.carlos_emr.carlos.form.web.FormPageAssemblerSupport;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.form.web.FormPageResolution;
import io.github.carlos_emr.carlos.form.web.FormPageViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SessionConstants;

/**
 * Replaces the legacy public {@code forwardname.jsp} helper with dedicated GET routes for
 * redisplaying a saved form ({@code /form/forwardname}) and confirming a completed save before
 * refreshing encounter panels ({@code /form/FormSaved}).
 *
 * @since 2026-04-15
 */
@Controller
public class FormForwardNamedController {

    private final SecurityInfoManager securityInfoManager;
    private final FormViewVersionValidator versions;
    private final RemovedForms removedForms;
    private final FormPageViewModelAssembler pages;

    private record AuthorizedTarget(LoggedInInfo loggedInInfo, String formLink,
                                    String demographicNo, String internalView) { }

    /**
     * Creates the form redisplay and saved-confirmation controller.
     *
     * @param securityInfoManager SecurityInfoManager manager enforcing form and patient record access
     * @param versions FormViewVersionValidator validator checking readable versions of typed forms
     * @param removedForms RemovedForms helper explaining forms replaced by removed packages
     * @param pages FormPageViewModelAssembler assembler populating form page models and dispatched targets
     */
    public FormForwardNamedController(SecurityInfoManager securityInfoManager, FormViewVersionValidator versions,
                                      RemovedForms removedForms, FormPageViewModelAssembler pages) {
        this.securityInfoManager = securityInfoManager;
        this.versions = versions;
        this.removedForms = removedForms;
        this.pages = pages;
    }

    /**
     * Redisplays a saved legacy form page through a FORWARD dispatch so CSRF script injection runs.
     *
     * @param request HttpServletRequest the incoming GET request
     * @param response HttpServletResponse the active servlet response
     * @return String always {@code null} because this handler forwards or writes an error directly
     * @throws ServletException if forwarding to the internal form view fails
     * @throws IOException if writing an error response or forwarding fails
     */
    @GetMapping(value = "/form/forwardname", params = "saved!=true")
    @RequiresPrivilege("_eChart")
    public String redisplay(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        AuthorizedTarget target = validateAndAuthorize(request, response);
        if (target == null) {
            return null;
        }
        // Redisplay through the same FORWARD filters as a newly opened form.
        // An INCLUDE bypasses CSRFGuard script injection, leaving the next Save
        // without its token. Keep the HTML media type explicit as well.
        response.setContentType("text/html;charset=UTF-8");
        return forwardToFormView(request, response, target.loggedInInfo(),
                target.internalView(), target.demographicNo());
    }

    /**
     * Renders the post-save confirmation page that refreshes the owning chart's panels before
     * navigating to {@code /form/forwardname} without any {@code saved=true} parameter.
     *
     * @param request HttpServletRequest the incoming GET request
     * @param response HttpServletResponse the active servlet response
     * @return String always {@code null} because this handler forwards or writes an error directly
     * @throws ServletException if forwarding to {@code formSaved.jsp} fails
     * @throws IOException if writing an error response or forwarding fails
     */
    @GetMapping("/form/FormSaved")
    @RequiresPrivilege("_eChart")
    public String formSaved(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        AuthorizedTarget target = validateAndAuthorize(request, response);
        if (target == null) {
            return null;
        }
        response.setContentType("text/html;charset=UTF-8");
        String formId = request.getParameter("formId");
        if (formId == null || !formId.matches("[1-9]\\d{0,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        // The successful POST redirects here. Refresh its own chart before redisplaying
        // the saved record, without another POST or a full chart reload that loses drafts.
        String appointment = request.getParameter("appointmentNo");
        String context = appointment != null && appointment.matches("[1-9]\\d{0,8}")
                ? "&appointmentNo=" + appointment : "";
        request.setAttribute("savedDemographicNo", target.demographicNo());
        request.setAttribute("savedFormUrl", request.getContextPath() + "/form/forwardname?form_link="
                + URLEncoder.encode(target.formLink(), StandardCharsets.UTF_8)
                + "&demographic_no=" + target.demographicNo() + "&formId=" + formId + context);
        request.getRequestDispatcher("/WEB-INF/jsp/form/formSaved.jsp").forward(request, response);
        return null;
    }

    private AuthorizedTarget validateAndAuthorize(HttpServletRequest request,
                                                  HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String formLink = request.getParameter("form_link");
        String rawDemo = request.getParameter("demographic_no");
        String altDemo = request.getParameter("demographicNo");
        if (rawDemo != null && !rawDemo.isBlank() && altDemo != null && !altDemo.isBlank() && !rawDemo.equals(altDemo)) {
            throw new SecurityException("Conflicting patient identifiers");
        }
        String demographicNo = PatientRecordAccess.canonicalizePositiveDemographicNo(
                (rawDemo == null || rawDemo.isBlank()) ? altDemo : rawDemo);
        String internalView = FormViewRoutes.resolveInternalViewFromFormLink(formLink);
        if (internalView == null) {
            MiscUtils.getLogger().warn( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    "form/forwardname: blocked invalid form_link parameter: {}",
                    LogSafe.sanitize(formLink));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form link");
            return null;
        }
        if (demographicNo == null) {
            MiscUtils.getLogger().warn( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    "form/forwardname: blocked invalid demographic_no parameter: {}",
                    LogSafe.sanitize(request.getParameter("demographic_no")));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic number");
            return null;
        }
        // Original pages read the chart and saved row directly, so enforce per-patient _form read here.
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo,
                "_form", SecurityInfoManager.READ);
        return new AuthorizedTarget(loggedInInfo, formLink, demographicNo, internalView);
    }

    private String forwardToFormView(HttpServletRequest request, HttpServletResponse response,
                                     LoggedInInfo loggedInInfo, String internalView,
                                     String demographicNo) throws ServletException, IOException {
        // The post-save redisplay dispatches straight to the JSP. Check typed forms before rendering.
        String view = null;
        if (internalView.endsWith(".jsp")) {
            view = internalView.substring(internalView.lastIndexOf('/') + 1, internalView.lastIndexOf('.'));
            versions.requireReadable(view, loggedInInfo, demographicNo, request.getParameter("formId"));
        }
        if (request.getServletContext().getResource(internalView) == null) {
            // The page can be gone because an installed form replaced it. The records are not.
            String action = "form/" + internalView.substring(internalView.lastIndexOf('/') + 1, internalView.lastIndexOf('.'));
            if (!removedForms.explainPage(request, response, "/" + action, FormViewRoutes.isOriginalView(action))) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
            return null;
        }
        String targetView = internalView;
        if (view != null) {
            int parsedFormId;
            try {
                parsedFormId = FormPageAssemblerSupport.parseFormId(request.getParameter("formId"));
            } catch (NumberFormatException invalidFormId) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form ID");
                return null;
            }
            int demoInt = Integer.parseInt(demographicNo);
            HttpSession session = request.getSession(false);
            String currentProgramId = session != null && session.getAttribute(SessionConstants.CURRENT_PROGRAM_ID) instanceof String s ? s : null;
            String userRole = session != null && session.getAttribute("userrole") instanceof String r ? r : null;
            Properties sessionDraft = readLabReqSessionDraft(session, view, demoInt, parsedFormId, request.getParameter("fromSession"));
            FormPageRequest pageRequest = new FormPageRequest(
                    loggedInInfo,
                    view,
                    demoInt,
                    parsedFormId,
                    "1".equals(request.getParameter("view")),
                    request.getContextPath(),
                    LocaleUtils.resolveBundleLocale(request),
                    FormPageAssemblerSupport.extractRequestParameters(request),
                    currentProgramId,
                    userRole);
            Optional<FormPageResolution> resolved = pages.resolve(pageRequest, sessionDraft);
            if (resolved.isPresent()) {
                FormPageResolution resolution = resolved.get();
                request.setAttribute("page", resolution.pageModel());
                if (resolution.resolvedView() != null) {
                    targetView = "/WEB-INF/jsp/" + resolution.resolvedView() + ".jsp";
                }
            }
        }
        request.getRequestDispatcher(targetView + "?demographic_no=" + demographicNo)
                .forward(request, response);
        return null;
    }

    private static Properties readLabReqSessionDraft(HttpSession session, String view, int demographicNo,
            int formId, String fromSession) {
        if (session == null || formId != 0 || !"true".equals(fromSession)) {
            return null;
        }
        String key;
        if ("formlabreq07".equals(view)) {
            key = "labReq07" + demographicNo;
        } else if ("formlabreq10".equals(view)) {
            key = "labReq10" + demographicNo;
        } else {
            return null;
        }
        return session.getAttribute(key) instanceof Properties draft ? draft : null;
    }
}
