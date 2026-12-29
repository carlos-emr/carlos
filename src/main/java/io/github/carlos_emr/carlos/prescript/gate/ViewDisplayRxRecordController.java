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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Authorises the patient who owns the requested medication in either prescribing workspace.
 * The view receives the same record that passed both the global and patient checks.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewDisplayRxRecordController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewDisplayRxRecordController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ViewDisplayRxRecordController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/carlosrx/ViewDisplayRxRecord", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/DisplayRxRecord.jsp")
    public String viewDisplayRxRecord() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/rx/ViewDisplayRxRecord", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/DisplayRxRecord.jsp")
    public String rxViewDisplayRxRecord() throws Exception {
        return execute();
    }

    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        String[] ids = request.getParameterValues("id");
        String value = ids != null && ids.length == 1 ? java.util.Objects.toString(ids[0], "") : "";
        // A positive database INT can have ten digits. Range-check before narrowing.
        long id = value.matches("[0-9]{1,10}") ? Long.parseLong(value) : 0;
        if (id < 1 || id > Integer.MAX_VALUE) {
            CurrentRequest.getResponse().sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Drug drug = SpringUtils.getBean(DrugDao.class).find((int) id);
        if (drug == null || drug.getDemographicId() == null) {
            CurrentRequest.getResponse().sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo, drug.getDemographicId(), "_rx", "r");
        request.setAttribute("reviewedDrug", drug);
        return SUCCESS;
    }
}
