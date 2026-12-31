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
package io.github.carlos_emr.carlos.form.gate;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PagePath;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.web.FormPageViewModelAssembler;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import java.io.IOException;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Gated wildcard view action for legacy form pages moved under WEB-INF.
 *
 * @since 2026-04-15
 */
@PageController
public class ViewFormController extends PageSupport {
    private static final java.util.Set<String> PATIENT_FREE_VIEWS = java.util.Set.of(
            "form/formbcarpg1namepopup", "form/formRourke2006intro",
            "form/formlatelifedisabilityvisualAid1", "form/formlatelifedisabilityvisualAid2",
            "form/formlatelifefunctionvisualAid1", "form/formlatelifefunctionvisualAid2");

    private static final String RIGHT = "_form";
    private static final int MAX_CAUSE_DEPTH = 16;

    private final SecurityInfoManager securityInfoManager;
    private final FormViewVersionValidator versions;
    private final RemovedForms removedForms;
    private final FormPageViewModelAssembler pages;

    public ViewFormController(SecurityInfoManager securityInfoManager, FormViewVersionValidator versions,
            RemovedForms removedForms, FormPageViewModelAssembler pages) {
        this.securityInfoManager = securityInfoManager;
        this.versions = versions;
        this.removedForms = removedForms;
        this.pages = pages;
    }

    @GetOrPostMapping("/form/*")
    @RequiresSignIn("checks _form, for the patient when the request names one")
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = patientOf(request);
        String actionName = PagePath.of(request).substring(1);
        String internalView = FormViewRoutes.resolveInternalViewFromAction(
                actionName, request.getServletContext());
        if (internalView == null) {
            explainMissing(request, response, loggedInInfo, demographicNo, actionName);
            return NONE;
        }

        boolean patientFree = PATIENT_FREE_VIEWS.contains(actionName) && request.getParameter("demographic_no") == null
                && request.getParameter("demographicNo") == null;
        if (!patientFree && PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo) == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (!patientFree) {
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, RIGHT, SecurityInfoManager.READ);
        } else if (!securityInfoManager.hasPrivilege(loggedInInfo, RIGHT, SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_form)");
        }

        // A typed form page's record refusal is answered here, before the page renders.
        String view = actionName.substring(actionName.lastIndexOf('/') + 1);
        String formId = request.getParameter("formId");
        versions.requireReadable(view, loggedInInfo, demographicNo, formId);

        if (isNew(formId) && uninstalled(request, response, actionName)) return NONE;

        int patient = ConversionUtils.fromIntString(PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo));
        pages.assemble(loggedInInfo, view, patient, formId, "1".equals(request.getParameter("view")))
                .ifPresent(page -> request.setAttribute("page", page));
        dispatch(request, response, internalView);
        return NONE;
    }

    /** The patient, whom a request names in one of two ways. Two different patients are refused. */
    private static String patientOf(HttpServletRequest request) {
        String demographicNo = request.getParameter("demographic_no");
        String alternate = request.getParameter("demographicNo");
        if (demographicNo == null || demographicNo.isBlank()) {
            return alternate;
        }
        if (alternate != null && !alternate.isBlank() && !alternate.equals(demographicNo)) {
            throw new SecurityException("Conflicting patient identifiers");
        }
        return demographicNo;
    }

    private static boolean isNew(String formId) {
        return formId == null || formId.isBlank() || "0".equals(formId.trim());
    }

    /**
     * The page of a known form can be gone because an installed form replaced it. The records are not. The explanation
     * leads to the records of a chart, so it needs the same access as the page had.
     */
    private void explainMissing(HttpServletRequest request, HttpServletResponse response, LoggedInInfo loggedInInfo,
            String demographicNo, String actionName) throws ServletException, IOException {
        boolean chart = PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo) != null;
        if (chart) PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, RIGHT, SecurityInfoManager.READ);
        if (!chart || !removedForms.explainPage(request, response, "/" + actionName, FormViewRoutes.isOriginalView(actionName))) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    /** A form that was removed after it had saved records is no fault of the server, and says so. */
    private boolean uninstalled(HttpServletRequest request, HttpServletResponse response, String action) throws ServletException, IOException {
        return removedForms.explainUninstalled(request, response, "/" + action);
    }

    private static void dispatch(HttpServletRequest request, HttpServletResponse response, String internalView)
            throws ServletException, IOException {
        if (request.getDispatcherType() == DispatcherType.INCLUDE) {
            request.getRequestDispatcher(internalView).include(request, response);
        } else {
            try {
                request.getRequestDispatcher(internalView).forward(request, response);
            } catch (ServletException | RuntimeException failure) {
                // Backstop for a page whose record service refuses while it renders (issue
                // #5693) and that the check above does not know: the container would answer with
                // its generic 500 page, so hand the refusal to the package's SecurityException
                // mapping instead, which answers 403, as long as nothing has been sent yet.
                SecurityException refusal = securityRefusal(failure);
                if (refusal == null || response.isCommitted()) {
                    throw failure;
                }
                response.resetBuffer();
                throw refusal;
            }
        }
    }

    /** The SecurityException that caused a failed forward, or {@code null} for any other failure. */
    static SecurityException securityRefusal(Throwable failure) {
        // Bounded: a cause chain can be made cyclic, and the wrapping is only a few levels deep.
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < MAX_CAUSE_DEPTH; depth++, cause = cause.getCause()) {
            if (cause instanceof SecurityException refusal) {
                return refusal;
            }
        }
        return null;
    }
}
