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
package io.github.carlos_emr.carlos.admin.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; System Management: the jobs that CARLOS runs at set times, and their types. The scripts of both pages
 * read and change them through the REST service {@code /ws/rs/jobs}.
 *
 * @since 2026-04-13
 */
@Controller
@RequiresPrivilege("_admin")
public class JobController {

    /**
     * Renders the Jobs Management administration page.
     *
     * @param user LoggedInInfo the signed-in provider
     * @param model Model the page model
     * @return String the view name {@code admin/jobs}
     */
    @GetMapping("/admin/ViewJobs")
    public String showJobs(LoggedInInfo user, Model model) {
        model.addAttribute("currentProviderNo", user == null ? "" : user.getLoggedInProviderNo());
        return "admin/jobs";
    }

    @GetMapping("/admin/ViewJobTypes")
    public String showTypes() {
        return "admin/jobTypes";
    }
}
