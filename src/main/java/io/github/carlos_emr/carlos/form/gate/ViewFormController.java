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
import io.github.carlos_emr.carlos.app.mvc.PagePath;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

/**
 * The pages that CARLOS has for its forms, each at the name that it has in the list of forms of a clinic.
 *
 * @since 2026-04-15
 */
@Controller
public class ViewFormController {

    private static final String FORM = "_form";
    private static final String ADDRESS = "/form/";

    private final SecurityInfoManager rights;
    private final FormViewVersionValidator versions;
    private final RemovedForms removedForms;

    /**
     * Creates the form view controller.
     *
     * @param rights       SecurityInfoManager manager enforcing {@code _form} and patient-record access
     * @param versions     FormViewVersionValidator validator checking readable versions of clinical forms
     * @param removedForms RemovedForms helper explaining retired or uninstalled forms
     */
    public ViewFormController(SecurityInfoManager rights, FormViewVersionValidator versions,
            RemovedForms removedForms) {
        this.rights = rights;
        this.versions = versions;
        this.removedForms = removedForms;
    }

    /**
     * A clinic can have registered any name, also of a form that CARLOS does not have any more, so the names are not
     * declared one by one. A request that prints forms into a PDF includes their pages, with POST if it was a POST.
     *
     * @param request  HttpServletRequest the incoming GET or POST request
     * @param response HttpServletResponse the active servlet response
     * @param user     LoggedInInfo the authenticated caller
     * @param model    Model retained for Spring MVC view handler compatibility
     * @return String logical JSP view name, or {@code null} when an explanation response was sent
     * @throws ServletException if forwarding to the explanation page fails
     * @throws IOException      if writing the explanation response fails
     */
    @GetOrPostMapping("/form/*")
    @RequiresSignIn("checks _form, for the patient when the request names one")
    public String show(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model)
            throws ServletException, IOException {
        String view = StringUtils.removeStart(PagePath.of(request), ADDRESS);
        String patient = patient(request);
        String page = FormViewRoutes.pageOf(view, request.getServletContext());
        if (page == null) {
            explain(request, response, user, view, patient);
            return null;
        }
        if (PatientRecordAccess.canonicalizePositiveDemographicNo(patient) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        requireRead(user, patient);
        String formId = request.getParameter("formId");
        versions.requireReadable(view, user, patient, formId);
        // A new record would be written by the form that a clinic has removed, so an empty page must not ask for one.
        boolean isNew = StringUtils.isBlank(formId) || "0".equals(formId.trim());
        if (isNew && removedForms.explainUninstalled(request, response, ADDRESS + view)) {
            return null;
        }
        return page;
    }

    /**
     * The page of a known form can be gone because an installed form has replaced it or the legacy form was retired.
     * The records are not. The explanation leads to the records of a chart, so it needs the same access as the page had.
     * Retired save, workflow, and print POST actions receive a not-saved explanation instead of 404.
     */
    private void explain(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, String view,
            String patient) throws ServletException, IOException {
        if ("POST".equalsIgnoreCase(request.getMethod()) && FormViewRoutes.isRetiredSaveAction(view)) {
            String level = "createpdf".equals(view) || "BCAR2020Print".equals(view)
                    ? SecurityInfoManager.READ : SecurityInfoManager.WRITE;
            PatientRecordAccess.requireCanonicalOrGeneral(rights, user, patient, FORM, level);
            removedForms.explainRetiredSave(request, response, ADDRESS + view);
            return;
        }
        if (PatientRecordAccess.canonicalizePositiveDemographicNo(patient) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        requireRead(user, patient);
        boolean original = FormViewRoutes.isOriginalView(FormViewRoutes.FORM_ACTION_PREFIX + view);
        if (!removedForms.explainPage(request, response, ADDRESS + view, original)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private void requireRead(LoggedInInfo user, String patient) {
        PatientRecordAccess.require(rights, user, patient, FORM, SecurityInfoManager.READ);
    }

    /** The forms name the patient in two ways. Two different patients are refused. */
    private static String patient(HttpServletRequest request) {
        String patient = request.getParameter("demographic_no");
        String other = request.getParameter("demographicNo");
        if (StringUtils.isBlank(patient)) {
            return other;
        }
        if (StringUtils.isNotBlank(other) && !other.equals(patient)) {
            throw new SecurityException("Conflicting patient identifiers");
        }
        return patient;
    }
}
