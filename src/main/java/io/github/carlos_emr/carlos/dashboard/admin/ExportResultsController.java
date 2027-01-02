/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.dashboard.admin;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** The rows behind an indicator of a dashboard as a CSV file. */
@Controller
public class ExportResultsController {

    private final SecurityInfoManager rights;
    private final DashboardManager dashboards;

    public ExportResultsController(SecurityInfoManager rights, DashboardManager dashboards) {
        this.rights = rights;
        this.dashboards = dashboards;
    }

    @PostMapping("/web/dashboard/display/ExportResults")
    @RequiresPrivilege("_demographic")
    public void export(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam Integer indicatorId, @RequestParam(required = false) String sharedMetricLabel)
            throws IOException {
        if (!rights.hasPrivilege(user, "_tickler", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_tickler)");
        }
        String provider = provider(user);
        String csv;
        try {
            // The page writes "null" for an indicator without slices.
            csv = StringUtils.isBlank(sharedMetricLabel) || "null".equals(sharedMetricLabel)
                    ? dashboards.exportDrilldownQueryResultsToCSV(user, provider, indicatorId)
                    : dashboards.exportDrilldownQueryResultsToCSV(user, provider, indicatorId, sharedMetricLabel);
        } catch (RuntimeException failure) {
            // Where a limit of the reports stopped the query, the error page names it and the setting that raises it.
            if (!ReportLimitNotice.publish(request, failure)) {
                throw failure;
            }
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Dashboard export stopped by a report limit");
            return;
        }
        if (csv == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename=\"indicator_data-" + System.currentTimeMillis() + ".csv\"");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- UTF-8 CSV attachment with nosniff; not an HTML response
    }

    private String provider(LoggedInInfo user) {
        try {
            return dashboards.getRequestedProviderNo(user);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }
}
