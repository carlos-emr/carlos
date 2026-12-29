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
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.PostMapping;

/** Authenticated lookup of public address data. Never query demographics or log search terms. */
@PageController
public class MasterRecordAddressController extends PageSupport {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MasterRecordAddressDirectory masterRecordAddressDirectory;

    public MasterRecordAddressController(MasterRecordAddressDirectory masterRecordAddressDirectory) {
        this.masterRecordAddressDirectory = masterRecordAddressDirectory;
    }

    @PostMapping("/demographic/MasterRecordAddress")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "private, no-store");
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
