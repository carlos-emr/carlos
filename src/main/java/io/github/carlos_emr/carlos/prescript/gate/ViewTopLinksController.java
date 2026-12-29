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
package io.github.carlos_emr.carlos.prescript.gate;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * View gate for {@code rx/TopLinks.jsp} (formerly reachable at
 * {@code /rx/TopLinks.jsp}). Enforces {@code _newCasemgmt.doctorName} {@code r}
 * privilege before forwarding to the JSP at its {@code /WEB-INF/jsp/rx/}
 * location. Part of the oscarRx -> rx rebrand migration.
 *
 * @since 2026-04-13
 */
@PageController
@RequiresPrivilege("_newCasemgmt.doctorName")
public final class ViewTopLinksController extends PageSupport {

    @GetOrPostMapping("/carlosrx/ViewTopLinks")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/TopLinks.jsp")
    public String viewTopLinks() throws Exception {
        return execute();
    }

    @GetOrPostMapping("/rx/ViewTopLinks")
    @Outcome(view = "/WEB-INF/jsp/rx/TopLinks.jsp")
    public String rxViewTopLinks() throws Exception {
        return execute();
    }

    public String execute() throws Exception {
        return SUCCESS;
    }
}
