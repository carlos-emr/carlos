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
package io.github.carlos_emr.carlos.providers.gate;

import java.io.IOException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EncounterDao;
import io.github.carlos_emr.carlos.commn.model.Encounter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** Supplies the exact encounter whose stored patient passed the chart read checks. */
abstract class BaseProviderEncounterGateController extends PageSupport {

    private final EncounterDao encounterDao;
    private final SecurityInfoManager securityInfoManager;

    protected BaseProviderEncounterGateController(EncounterDao encounterDao, SecurityInfoManager securityInfoManager) {
        this.encounterDao = encounterDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Checks the stored patient before making this encounter available to the view.
     *
     * @param request encounter view request
     * @param response response receiving invalid or missing encounter errors
     * @return SUCCESS to render the authorized encounter or NONE after an error
     * @throws IOException if the error response cannot be sent
     * @throws SecurityException if the chart is restricted
     */
    protected final String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        String id = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter("encounter_no"));
        if (id == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Encounter encounter = encounterDao.find(Integer.parseInt(id));
        if (encounter == null || encounter.getDemographicNo() <= 0) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager, actor, String.valueOf(encounter.getDemographicNo()), "_eChart", "r");
        request.setAttribute("authorizedEncounter", encounter);
        return SUCCESS;
    }
}
