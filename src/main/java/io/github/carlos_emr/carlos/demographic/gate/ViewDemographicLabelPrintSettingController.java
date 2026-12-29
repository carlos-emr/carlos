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
package io.github.carlos_emr.carlos.demographic.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code demographic/demographiclabelprintsetting.jsp}. Enforces {@code _demographic}
 * {@code r} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/demographic/} location. Part of the demographic
 * module security-hardening migration (2Action gate pattern from #1109,
 * #1629, #1632, #1644, #1662, #1663, #1665, #1666, #1667).
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewDemographicLabelPrintSettingController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewDemographicLabelPrintSettingController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/demographic/ViewDemographicLabelPrintSetting",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/demographic/demographiclabelprintsetting.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        final int patient;
        try {
            patient = PatientReadAccess.requestedPatient(request, true);
        } catch (IllegalArgumentException invalid) {
            CurrentRequest.getResponse().setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (patient > 0) {
            PatientReadAccess.requirePatient(securityInfoManager, loggedInInfo, patient, "_demographic", SecurityInfoManager.READ);
            request.setAttribute(PatientReadAccess.AUTHORIZED_PATIENT_ATTRIBUTE, Integer.toString(patient));
        }
        return SUCCESS;
    }
}
