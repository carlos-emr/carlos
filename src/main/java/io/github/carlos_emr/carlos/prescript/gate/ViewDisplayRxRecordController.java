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
package io.github.carlos_emr.carlos.prescript.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Authorises the patient who owns the requested medication in either prescribing workspace.
 * The view receives the same record that passed both the global and patient checks.
 *
 * @since 2026-04-13
 */
@PageController
@RequiresPrivilege("_rx")
public final class ViewDisplayRxRecordController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;
    private final DrugDao drugDao;

    public ViewDisplayRxRecordController(SecurityInfoManager securityInfoManager, DrugDao drugDao) {
        this.securityInfoManager = securityInfoManager;
        this.drugDao = drugDao;
    }

    @GetOrPostMapping("/carlosrx/ViewDisplayRxRecord")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/DisplayRxRecord.jsp")
    public String viewDisplayRxRecord(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetOrPostMapping("/rx/ViewDisplayRxRecord")
    @Outcome(view = "/WEB-INF/jsp/rx/DisplayRxRecord.jsp")
    public String rxViewDisplayRxRecord(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String[] ids = request.getParameterValues("id");
        String value = ids != null && ids.length == 1 ? java.util.Objects.toString(ids[0], "") : "";
        // A positive database INT can have ten digits. Range-check before narrowing.
        long id = value.matches("[0-9]{1,10}") ? Long.parseLong(value) : 0;
        if (id < 1 || id > Integer.MAX_VALUE) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Drug drug = drugDao.find((int) id);
        if (drug == null || drug.getDemographicId() == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo, drug.getDemographicId(), "_rx", "r");
        request.setAttribute("reviewedDrug", drug);
        return SUCCESS;
    }
}
