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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

/**
 * Serves retired top-level BPMH form endpoints through {@link RemovedForms} so legacy bookmarks
 * and open form windows receive an audited HTTP 503 explanation instead of 404 when no native
 * package is installed.
 *
 * @since 2027-01-02
 */
@Controller
public class RetiredFormController {

    private static final String FORM = "_form";
    private static final String BPMH_PATH = "/formBPMH";
    private static final String BPMH_IDENTIFIER = "BPMH";

    private final SecurityInfoManager rights;
    private final RemovedForms removedForms;

    /**
     * Creates the retired BPMH fallback controller.
     *
     * @param rights       SecurityInfoManager manager enforcing {@code _form} and patient-record access
     * @param removedForms RemovedForms helper rendering audited unavailable and not-saved explanations
     */
    public RetiredFormController(SecurityInfoManager rights, RemovedForms removedForms) {
        this.rights = rights;
        this.removedForms = removedForms;
    }

    /**
     * Explains that the retired BPMH page is unavailable while saved records remain preserved.
     *
     * @param request  HttpServletRequest the incoming GET request
     * @param response HttpServletResponse response receiving the HTTP 503 explanation page
     * @param user     LoggedInInfo the authenticated caller
     * @return String always {@code null} because the explanation response is written directly
     * @throws ServletException  if forwarding to the explanation JSP fails
     * @throws IOException       if writing the explanation response fails
     * @throws SecurityException if conflicting patient identifiers are supplied or access is denied
     */
    @GetMapping(BPMH_PATH)
    @RequiresSignIn("checks _form for the patient")
    public String openBpmh(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws ServletException, IOException {
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(patient(request));
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        PatientRecordAccess.require(rights, user, patient, FORM, SecurityInfoManager.READ);
        removedForms.explainPage(request, response, BPMH_PATH, true);
        return null;
    }

    /**
     * Explains that a save or review POST to a retired BPMH endpoint was not saved.
     *
     * @param request  HttpServletRequest the incoming POST request
     * @param response HttpServletResponse response receiving the HTTP 503 not-saved explanation
     * @param user     LoggedInInfo the authenticated caller
     * @return String always {@code null} because the explanation response is written directly
     * @throws ServletException  if forwarding to the explanation JSP fails
     * @throws IOException       if writing the explanation response fails
     * @throws SecurityException if conflicting or non-canonical patient identifiers are supplied or access is denied
     */
    @PostMapping({"/formBPMHSave", "/formBPMHReview"})
    @RequiresSignIn("checks _form write for the patient or in general")
    public String explainBpmhSave(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws ServletException, IOException {
        PatientRecordAccess.requireCanonicalOrGeneral(rights, user, patient(request), FORM, SecurityInfoManager.WRITE);
        removedForms.explainRetiredSave(request, response, BPMH_IDENTIFIER);
        return null;
    }

    /**
     * Explains that a print POST to the retired BPMH endpoint was not processed.
     *
     * @param request  HttpServletRequest the incoming POST request
     * @param response HttpServletResponse response receiving the HTTP 503 not-saved explanation
     * @param user     LoggedInInfo the authenticated caller
     * @return String always {@code null} because the explanation response is written directly
     * @throws ServletException  if forwarding to the explanation JSP fails
     * @throws IOException       if writing the explanation response fails
     * @throws SecurityException if conflicting or non-canonical patient identifiers are supplied or access is denied
     */
    @PostMapping("/formBPMHPrint")
    @RequiresSignIn("checks _form read for the patient or in general")
    public String explainBpmhPrint(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws ServletException, IOException {
        PatientRecordAccess.requireCanonicalOrGeneral(rights, user, patient(request), FORM, SecurityInfoManager.READ);
        removedForms.explainRetiredSave(request, response, BPMH_IDENTIFIER);
        return null;
    }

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
