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
 * View gate for {@code rx/LimitedUseCode.jsp} (formerly reachable at
 * {@code /rx/LimitedUseCode.jsp}). Enforces {@code _rx} {@code r}
 * privilege before forwarding to the JSP at its {@code /WEB-INF/jsp/rx/}
 * location. Part of the oscarRx -> rx rebrand migration.
 *
 * @since 2026-04-13
 */
@PageController
@RequiresPrivilege("_rx")
public final class ViewLimitedUseCodeController extends PageSupport {

    @GetOrPostMapping("/carlosrx/ViewLimitedUseCode")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/LimitedUseCode.jsp")
    public String viewLimitedUseCode() throws Exception {
        return execute();
    }

    @GetOrPostMapping("/rx/ViewLimitedUseCode")
    @Outcome(view = "/WEB-INF/jsp/rx/LimitedUseCode.jsp")
    public String rxViewLimitedUseCode() throws Exception {
        return execute();
    }

    public String execute() throws Exception {
        return SUCCESS;
    }
}
