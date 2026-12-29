/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.gate;

import java.io.IOException;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportTemplateAuthoring;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * What every page of the reports asks for: GET, HEAD or a filter POST, and the right to read reports.
 *
 * @since 2026-12-29
 */
final class ReportPageAccess {

    private ReportPageAccess() {
    }

    /**
     * Whether the page may be shown.
     *
     * @param allowTemplateAuthor whether the right to write report templates is enough
     * @return {@code false} when another HTTP method was used; the answer 405 is then written
     * @throws SecurityException without the right
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    static boolean granted(SecurityInfoManager securityInfoManager, boolean allowTemplateAuthor,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method)
                && !"HEAD".equalsIgnoreCase(method)
                && !"POST".equalsIgnoreCase(method)) {
            response.setHeader("Allow", "GET, HEAD, POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                    "GET, HEAD, or POST required");
            return false;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)
                || (allowTemplateAuthor && ReportTemplateAuthoring.isAllowed(securityInfoManager, loggedInInfo)))) {
            throw new SecurityException("missing required sec object (_report r)");
        }
        return true;
    }
}
