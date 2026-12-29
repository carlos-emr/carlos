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
package io.github.carlos_emr.carlos.administration.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmPageNoticeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code administration/index} — the admin dashboard home
 * page. Mirrors the JSP's internal {@code <security:oscarSec>} OR-list:
 * passes if the caller holds any ONE of the admin sub-privileges, since the
 * page itself hides / shows each card based on individual taglib checks.
 * GET/HEAD only.
 */
@PageController
public final class ViewAdministrationIndexController extends PageSupport {

    private static final String[] ADMIN_PRIVS = {
            "_admin",
            "_admin.userAdmin",
            "_admin.schedule",
            "_admin.billing",
            "_admin.resource",
            "_admin.reporting",
            "_admin.misc",
            "_admin.flowsheet",
            "_admin.systemMessage",
            "_admin.issueEditor",
            "_admin.programs",
            // The page where another person confirms a ONE ID link has its only menu entry in this shell.
            "_admin.oneid.recovery",
    };

    private final SecurityInfoManager securityInfoManager;

    public ViewAdministrationIndexController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = {"/administration/index", "/administration", "/administration/"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/administration/index.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            MiscUtils.getLogger().warn("Denied administration index: no session");
            throw new SecurityException("missing session");
        }
        boolean authorized = false;
        for (String p : ADMIN_PRIVS) {
            if (securityInfoManager.hasPrivilege(loggedInInfo, p, "r", null)) {
                authorized = true;
                break;
            }
        }
        if (!authorized) {
            MiscUtils.getLogger().warn("Denied administration index: provider={} holds none of {}",
                    loggedInInfo.getLoggedInProviderNo(), String.join(",", ADMIN_PRIVS));
            throw new SecurityException("missing required sec object (any of _admin*)");
        }

        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        new HrmPageNoticeLoader(securityInfoManager).loadOpenAlerts(request, loggedInInfo);
        return SUCCESS;
    }
}
