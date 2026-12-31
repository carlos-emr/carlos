/*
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
package io.github.carlos_emr.carlos.eform.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Administration &gt; EForm Report Tool: tables with the values of saved eForms, for reports. The script of the page makes,
 * fills and removes them through the REST service {@code /ws/rs/reporting/eformReportTool}.
 *
 * @since 2026-04-13
 */
@Controller
public class EFormReportToolController {

    @GetMapping("/admin/ViewEformReportTool")
    @RequiresPrivilege(value = {"_admin", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String show() {
        return "admin/eformReportTool/eformReportTool";
    }
}
