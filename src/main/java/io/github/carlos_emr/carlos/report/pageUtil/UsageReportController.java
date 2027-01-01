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
package io.github.carlos_emr.carlos.report.pageUtil;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; Reports &gt; Usage Report: how much a colleague did in CARLOS between two days.
 *
 * @since 2026-04-13
 */
@Controller
public class UsageReportController {

    private final UsageReportViewModelAssembler assembler;

    /**
     * Creates the controller.
     *
     * @param assembler UsageReportViewModelAssembler builds the report view model
     */
    public UsageReportController(UsageReportViewModelAssembler assembler) {
        this.assembler = assembler;
    }

    @GetMapping("/admin/ViewUsageReport")
    @RequiresPrivilege({"_admin", "_admin.reporting"})
    public String show(
            @RequestParam(name = "providerNo", required = false) String providerNo,
            @RequestParam(name = "startDate", required = false) String startDate,
            @RequestParam(name = "endDate", required = false) String endDate,
            LoggedInInfo loggedInInfo,
            Model model) {
        model.addAttribute("page", assembler.assemble(loggedInInfo, providerNo, startDate, endDate));
        return "admin/UsageReport";
    }
}
