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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.io.IOException;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Authenticated lookup of public address data. Never query demographics or log search terms. */
@PageController
public class MasterRecordAddressController extends PageSupport {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final SecurityInfoManager securityInfoManager;
    private final MasterRecordAddressDirectory masterRecordAddressDirectory;

    public MasterRecordAddressController(SecurityInfoManager securityInfoManager,
            MasterRecordAddressDirectory masterRecordAddressDirectory) {
        this.securityInfoManager = securityInfoManager;
        this.masterRecordAddressDirectory = masterRecordAddressDirectory;
    }

    @RequestMapping(path = "/demographic/MasterRecordAddress", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        var request = CurrentRequest.getRequest();
        var response = CurrentRequest.getResponse();
        response.setHeader("Cache-Control", "private, no-store");
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        var user = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (user == null || !securityInfoManager.hasPrivilege(user, "_demographic", "w", null)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        List<MasterRecordAddressDirectory.Address> results;
        try {
            results = masterRecordAddressDirectory.search(request.getParameter("term"), request.getParameter("region"));
        } catch (IllegalArgumentException invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        } catch (IOException unavailable) {
            MiscUtils.getLogger().error("Cannot read the installed CARLOS address index", unavailable);
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return NONE;
        }
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        JSON.writer().without(com.fasterxml.jackson.core.JsonGenerator.Feature.AUTO_CLOSE_TARGET)
                .writeValue(response.getOutputStream(), results);
        return NONE;
    }
}
