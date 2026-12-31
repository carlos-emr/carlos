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

import org.springframework.stereotype.Controller;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * Finds a report of PathNet in British Columbia, and the patient to whom one belongs. Both pages send their form to
 * themselves and link the next part of a long list.
 *
 * @since 2026-04-13
 */
@Controller
public class PathNetReportController {

    /** The reports by provider and date. */
    @GetOrPostMapping("/lab/CA/BC/ViewSearchReports")
    @RequiresPrivilege("_lab")
    public String search() {
        return "lab/CA/BC/searchreports";
    }

    /** The window in which a report that came without a known patient gets one. */
    @GetOrPostMapping("/lab/CA/BC/ViewDemoSelect")
    @RequiresPrivilege("_lab")
    public String choosePatient() {
        return "lab/CA/BC/demo_select";
    }
}
