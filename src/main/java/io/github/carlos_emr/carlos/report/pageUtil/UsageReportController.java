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
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * Administration &gt; Reports &gt; Usage Report: how much a colleague did in CARLOS between two days.
 *
 * @since 2026-04-13
 */
@Controller
public class UsageReportController {

    @GetMapping("/admin/ViewUsageReport")
    @RequiresPrivilege({"_admin", "_admin.reporting"})
    public String show() {
        return "admin/UsageReport";
    }
}
