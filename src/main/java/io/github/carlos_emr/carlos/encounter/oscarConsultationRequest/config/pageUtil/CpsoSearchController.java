/*
 * Copyright (c) 2026. CARLOS EMR Project.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Looks up Ontario physicians in the public register of their College for the page "Add specialist", which fills
 * in the address, phone and fax of the one that the user chooses. A browser may not ask the register itself.
 *
 * @since 2026-03-15
 */
@Controller
public class CpsoSearchController {

    private static final int MAX_NAME_LENGTH = 100;
    private static final String NOBODY = "{\"totalcount\":0,\"results\":[]}";
    private static final String UNAVAILABLE =
            "{\"totalcount\":0,\"results\":[],\"errorCode\":\"CPSO_SERVICE_UNAVAILABLE\"}";

    private static final Logger logger = MiscUtils.getLogger();

    private final CpsoPhysicianLoader physicians;

    public CpsoSearchController(CpsoPhysicianLoader physicians) {
        this.physicians = physicians;
    }

    @GetOrPostMapping("/encounter/CpsoSearch")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public void search(@RequestParam(defaultValue = "") String lastName, @RequestParam(defaultValue = "") String firstName,
                       LoggedInInfo user, HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, answer(lastName, firstName, user));
    }

    private Object answer(String lastName, String firstName, LoggedInInfo user) {
        if (lastName.isBlank() && firstName.isBlank()) {
            return NOBODY;
        }
        if (lastName.length() > MAX_NAME_LENGTH || firstName.length() > MAX_NAME_LENGTH) {
            logger.warn("CPSO search input exceeded max length");
            return NOBODY;
        }
        LogAction.addLogSynchronous(user, LogConst.READ, "CPSO physician search");
        try {
            JsonNode found = physicians.findByName(lastName, firstName);
            if (found == null) {
                logger.warn("CPSO physician search answered with more than a page of results");
                return NOBODY;
            }
            return found;
        } catch (IOException failure) {
            logger.error("CPSO physician search failed: {}", LogSafe.exceptionTrace(failure));
            return UNAVAILABLE;
        }
    }
}
