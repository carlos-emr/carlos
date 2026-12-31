/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.lab.ca.all.web.ManualLabSubmissionReceipt;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Shows the form for a lab report that is entered by hand, and the empty rows for a further test that its script asks
 * for.
 *
 * @since 2026-05-01
 */
@Controller
public class LabEntryController {

    /**
     * The empty form. After a report has been sent it says once what became of it.
     *
     * @param submission the receipt of the report, which the address behind the sent form names
     */
    @GetMapping("/oscarMDS/ViewCreateLab")
    @RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
    public String show(@RequestParam(required = false) String submission, HttpServletRequest request,
                       PageMessages messages) {
        // HEAD shows nothing, so it leaves the receipt to the GET that follows it.
        if ("GET".equals(request.getMethod())) {
            switch (ManualLabSubmissionReceipt.consume(request.getSession(false), submission)) {
                case STORED -> messages.addNote("oscarMDS.createLab.submitSuccess");
                case ALREADY_RECORDED -> messages.addError("oscarMDS.createLab.submitDuplicate");
                case UNKNOWN -> messages.addError("oscarMDS.createLab.submitUnknown");
                case null -> { /* the form was opened without sending a report */ }
            }
        }
        return "oscarMDS/CreateLab";
    }

    /** @param id the number of the test in the form, which the page writes into the names of its fields */
    @GetMapping("/oscarMDS/ViewCreateLabTest")
    @RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
    public String showTest(@RequestParam(required = false) String id) {
        if (id != null && !id.matches("[0-9]{1,9}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return "oscarMDS/CreateLabTest";
    }
}
