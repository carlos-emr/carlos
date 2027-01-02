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

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Suggests addresses while one is typed. They come from the public address index that is installed with CARLOS, never from
 * the patients, and what is searched for is not logged: it is the address of a patient.
 */
@Controller
public class MasterRecordAddressController {

    private static final Logger logger = MiscUtils.getLogger();

    private final MasterRecordAddressDirectory addresses;

    public MasterRecordAddressController(MasterRecordAddressDirectory addresses) {
        this.addresses = addresses;
    }

    /** Writes the addresses as JSON. The search is a POST, so that no server on the way logs it with the address. */
    @PostMapping("/demographic/MasterRecordAddress")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public void suggest(@RequestParam(required = false) String term, @RequestParam(required = false) String region,
            HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "private, no-store");
        List<MasterRecordAddressDirectory.Address> found;
        try {
            found = addresses.search(term, region);
        } catch (IllegalArgumentException _) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        } catch (IOException unavailable) {
            logger.error("Cannot read the installed CARLOS address index: {}", LogSafe.exceptionTrace(unavailable));
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return;
        }
        JsonResponseWriter.write(response, found);
    }
}
