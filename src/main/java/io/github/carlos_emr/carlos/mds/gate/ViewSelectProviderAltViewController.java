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
package io.github.carlos_emr.carlos.mds.gate;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * View gate for {@code oscarMDS/SelectProviderAltView.jsp}. Enforces {@code _lab}
 * {@code r} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/oscarMDS/} location. Part of the oscarMDS (multi-
 * vendor lab inbox) security-hardening migration (2Action gate pattern
 * from #1109, #1629, #1632, #1644, #1662, #1663, #1665, #1666, #1667, #1668).
 *
 * <p>HTTP method is not enforced; only {@code _lab} read privilege is required.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewSelectProviderAltViewController extends PageSupport {

    @GetOrPostMapping("/oscarMDS/ViewSelectProviderAltView")
    @RequiresPrivilege("_lab")
    @Outcome(view = "/WEB-INF/jsp/oscarMDS/SelectProviderAltView.jsp")
    public String execute() {
        return SUCCESS;
    }
}
