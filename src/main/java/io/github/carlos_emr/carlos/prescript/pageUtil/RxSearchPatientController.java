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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Supports the legacy "Search Again" flow from the Rx print preview by
 * re-running a surname-only patient search and re-rendering Print.jsp with
 * results for explicit patient selection.
 *
 * @since 2026-04-19
 */
@PageController
public final class RxSearchPatientController extends PageSupport {

    static final String ATTR_SEARCH_PERFORMED = "searchPerformed";
    static final String ATTR_SEARCH_RESULTS = "searchResults";
    static final String ATTR_SEARCH_SURNAME = "searchSurname";

    private final HttpServletRequest request = CurrentRequest.getRequest();
    private final SecurityInfoManager securityInfoManager;

    public RxSearchPatientController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/carlosrx/searchPatient", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/Print.jsp")
    public String searchPatient() {
        return execute();
    }

    @RequestMapping(path = "/rx/searchPatient", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/Print.jsp")
    public String rxSearchPatient() {
        return execute();
    }

    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        String surname = StringUtils.trimToEmpty(request.getParameter("surname"));
        RxPatientData.Patient[] results = new RxPatientData.Patient[0];

        if (!surname.isEmpty()) {
            results = RxPatientData.PatientSearch(loggedInInfo, surname, "");
        }

        request.setAttribute(ATTR_SEARCH_PERFORMED, Boolean.TRUE);
        request.setAttribute(ATTR_SEARCH_SURNAME, surname);
        request.setAttribute(ATTR_SEARCH_RESULTS, results);

        return SUCCESS;
    }
}
