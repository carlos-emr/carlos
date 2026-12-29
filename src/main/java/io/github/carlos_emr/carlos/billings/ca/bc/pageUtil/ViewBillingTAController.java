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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * View gate for {@code billing/CA/BC/billingTA.jsp}. Enforces
 * {@code _report} {@code r} privilege (matching the JSP's original
 * {@code security:oscarSec} taglib, which accepts {@code _report},
 * {@code _admin.reporting}, or {@code _admin} at read level) before
 * forwarding to the JSP at its {@code /WEB-INF/jsp/} location. Created
 * as part of the BC billing migration to gate direct-access paths
 * behind Struts2 actions.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewBillingTAController extends PageSupport {

    /**
     * Enforces the gate contract (privilege and POST-only where applicable) and
     * forwards to the JSP configured as the Struts {@code success} result. See the
     * class-level Javadoc for the exact privilege requirement.
     *
     * @return the Struts result string
     * @throws Exception if the underlying Struts framework signals an error
     * @since 2026-04-13
     */
    @GetOrPostMapping("/billing/CA/BC/ViewBillingTA")
    @RequiresPrivilege({"_report", "_admin.reporting", "_admin"})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingTA.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
