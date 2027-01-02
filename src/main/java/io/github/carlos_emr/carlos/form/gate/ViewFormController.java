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
import io.github.carlos_emr.carlos.form.web.FormPageAssemblerSupport;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.form.web.FormPageResolution;
import io.github.carlos_emr.carlos.form.web.FormPageViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

/**
 * The pages that CARLOS has for its forms, each at the name that it has in the list of forms of a clinic.
 *
 * @since 2026-04-15
 */
@Controller
public class ViewFormController {

    private static final String FORM = "_form";
    private static final String ADDRESS = "/form/";
    /** Help that a form opens beside itself. These pages show nothing of a patient. */
    private static final Set<String> WITHOUT_PATIENT = Set.of("formbcarpg1namepopup", "formRourke2006intro",
            "formlatelifedisabilityvisualAid1", "formlatelifedisabilityvisualAid2",
            "formlatelifefunctionvisualAid1", "formlatelifefunctionvisualAid2");

    private final SecurityInfoManager rights;
    private final FormViewVersionValidator versions;
    private final RemovedForms removedForms;
    private final FormPageViewModelAssembler pages;

    public ViewFormController(SecurityInfoManager rights, FormViewVersionValidator versions, RemovedForms removedForms,
            FormPageViewModelAssembler pages) {
        this.rights = rights;
        this.versions = versions;
        this.removedForms = removedForms;
        this.pages = pages;
    }

    /**
     * A clinic can have registered any name, also of a form that CARLOS does not have any more, so the names are not
     * declared one by one. A request that prints forms into a PDF includes their pages, with POST if it was a POST.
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
        if (WITHOUT_PATIENT.contains(view) && !namesPatient(request)) {
            if (!rights.hasPrivilege(user, FORM, SecurityInfoManager.READ, null)) {
                throw new SecurityException("missing required sec object (_form)");
            }
        } else if (PatientRecordAccess.canonicalizePositiveDemographicNo(patient) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        } else {
            requireRead(user, patient);
        }
        String formId = request.getParameter("formId");
        versions.requireReadable(view, user, patient, formId);
        // A new record would be written by the form that a clinic has removed, so an empty page must not ask for one.
        boolean isNew = StringUtils.isBlank(formId) || "0".equals(formId.trim());
        if (isNew && removedForms.explainUninstalled(request, response, ADDRESS + view)) {
            return null;
        }
        int demographicNo = ConversionUtils.fromIntString(PatientRecordAccess.canonicalizePositiveDemographicNo(patient));
        int parsedFormId = FormPageAssemblerSupport.parseFormId(formId);
        HttpSession session = request.getSession(false);
        String currentProgramId = session != null && session.getAttribute(SessionConstants.CURRENT_PROGRAM_ID) instanceof String s ? s : null;
        String userRole = session != null && session.getAttribute("userrole") instanceof String r ? r : null;
        Properties sessionDraft = readLabReqSessionDraft(session, view, demographicNo, parsedFormId, request.getParameter("fromSession"));
        FormPageRequest formPageRequest = new FormPageRequest(
                user,
                view,
                demographicNo,
                parsedFormId,
                "1".equals(request.getParameter("view")),
                request.getContextPath(),
                LocaleUtils.resolveBundleLocale(request),
                FormPageAssemblerSupport.extractRequestParameters(request),
                currentProgramId,
                userRole);
        Optional<FormPageResolution> resolved = pages.resolve(formPageRequest, sessionDraft);
        resolved.ifPresent(prepared -> model.addAttribute("page", prepared.pageModel()));
        return resolved.map(FormPageResolution::resolvedView).orElse(page);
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

    /**
     * The page of a known form can be gone because an installed form has replaced it. The records are not. The explanation
     * leads to the records of a chart, so it needs the same access as the page had.
     */
    private void explain(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, String view,
            String patient) throws ServletException, IOException {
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

    private static boolean namesPatient(HttpServletRequest request) {
        return request.getParameter("demographic_no") != null || request.getParameter("demographicNo") != null;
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
